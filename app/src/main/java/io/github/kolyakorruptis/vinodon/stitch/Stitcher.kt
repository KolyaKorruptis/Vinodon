package io.github.kolyakorruptis.vinodon.stitch

import android.content.Context
import android.media.MediaCodecInfo.CodecProfileLevel
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import io.github.kolyakorruptis.vinodon.Config
import io.github.kolyakorruptis.vinodon.library.VideoItem
import io.github.kolyakorruptis.vinodon.library.VideoLibrary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

sealed interface StitchState {
    data object Idle : StitchState
    data class Running(val progress: Float) : StitchState
    data class Done(val item: VideoItem) : StitchState
    data class Failed(val message: String) : StitchState
}

/**
 * Joins the snippets into one square video with Media3 Transformer.
 *
 * Every snippet is cropped to the centre square on its own (after its rotation is applied), so
 * portrait, landscape and selfie snippets all reach the encoder as identical squares. Always
 * re-encodes: snippets from different cameras and orientations can't be joined losslessly.
 * Output: H.264 High + AAC, which Mastodon accepts without converting it again.
 */
class Stitcher(private val context: Context, private val library: VideoLibrary) {

    private val _state = MutableStateFlow<StitchState>(StitchState.Idle)
    val state: StateFlow<StitchState> = _state.asStateFlow()

    private val handler = Handler(Looper.getMainLooper())
    private var transformer: Transformer? = null

    /** Must be called on the main thread. [onSuccess] runs once the video is in the library. */
    fun start(snippets: List<File>, onSuccess: () -> Unit) {
        if (_state.value is StitchState.Running || snippets.isEmpty()) return

        val square = Presentation.createForWidthAndHeight(
            Config.OUTPUT_SIZE, Config.OUTPUT_SIZE, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP,
        )
        val items = snippets.map { file ->
            EditedMediaItem.Builder(MediaItem.fromUri(file.toURI().toString()))
                .setEffects(Effects(emptyList(), listOf(square)))
                .build()
        }
        val sequence = EditedMediaItemSequence.Builder(items)
            // Snippets recorded without microphone permission have no sound; this fills them
            // with silence so the sequence stays joinable.
            .experimentalSetForceAudioTrack(true)
            .build()
        val composition = Composition.Builder(sequence).build()

        val folder = library.newFolder()
        val output = File(folder, VideoItem.VIDEO + ".part")

        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(Config.STITCH_BITRATE)
                    .setEncodingProfileLevel(CodecProfileLevel.AVCProfileHigh, CodecProfileLevel.AVCLevel41)
                    .build()
            )
            .setEnableFallback(true)
            .build()

        val t = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoderFactory)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    handler.removeCallbacks(progressPoller)
                    transformer = null
                    val item = if (output.renameTo(File(folder, VideoItem.VIDEO))) library.add(folder) else null
                    if (item == null) {
                        folder.deleteRecursively()
                        _state.value = StitchState.Failed("The stitched video could not be read.")
                    } else {
                        Log.i(TAG, "Stitched ${snippets.size} snippets: ${exportResult.durationMs} ms, " +
                            "${exportResult.fileSizeBytes / 1024} KiB, ${exportResult.averageVideoBitrate} bit/s")
                        _state.value = StitchState.Done(item)
                        onSuccess()
                    }
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    handler.removeCallbacks(progressPoller)
                    transformer = null
                    folder.deleteRecursively()
                    Log.e(TAG, "Stitching failed", exportException)
                    _state.value = StitchState.Failed(exportException.message ?: "Stitching failed.")
                }
            })
            .build()

        transformer = t
        _state.value = StitchState.Running(0f)
        t.start(composition, output.absolutePath)
        handler.post(progressPoller)
    }

    /** Forget a finished or failed result (after the screen showing it is left). */
    fun reset() {
        if (_state.value !is StitchState.Running) _state.value = StitchState.Idle
    }

    private val progressHolder = ProgressHolder()
    private val progressPoller = object : Runnable {
        override fun run() {
            val t = transformer ?: return
            if (t.getProgress(progressHolder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                _state.value = StitchState.Running(progressHolder.progress / 100f)
            }
            handler.postDelayed(this, 200)
        }
    }

    private companion object {
        const val TAG = "Stitcher"
    }
}
