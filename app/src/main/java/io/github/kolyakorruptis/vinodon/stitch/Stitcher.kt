package io.github.kolyakorruptis.vinodon.stitch

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.audio.ToInt16PcmAudioProcessor
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import io.github.kolyakorruptis.vinodon.Config
import io.github.kolyakorruptis.vinodon.filter.VideoFilter
import io.github.kolyakorruptis.vinodon.library.VideoItem
import io.github.kolyakorruptis.vinodon.library.VideoLibrary
import io.github.kolyakorruptis.vinodon.media.AudioAnalysis
import io.github.kolyakorruptis.vinodon.media.HissAudioProcessor
import io.github.kolyakorruptis.vinodon.media.LevellingAudioProcessor
import io.github.kolyakorruptis.vinodon.media.videoEncoderFactory
import io.github.kolyakorruptis.vinodon.session.Snippet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
 * Output: H.264 High in standard colour range + AAC, which Mastodon accepts without converting it again.
 *
 * Each snippet gets the filters that were on while it was recorded. Some end in a moment
 * of TV static, with its hiss.
 *
 * The sound of each snippet is levelled on its own first (measured, then brought to the same
 * loudness with a limiter guarding the peaks), so the volume doesn't jump between snippets.
 */
class Stitcher(
    private val context: Context,
    private val library: VideoLibrary,
    private val scope: CoroutineScope,
) {

    private val _state = MutableStateFlow<StitchState>(StitchState.Idle)
    val state: StateFlow<StitchState> = _state.asStateFlow()

    private val handler = Handler(Looper.getMainLooper())
    private var transformer: Transformer? = null

    /** Must be called on the main thread. [onSuccess] runs once the video is in the library. */
    fun start(snippets: List<Snippet>, onSuccess: () -> Unit) {
        if (_state.value is StitchState.Running || snippets.isEmpty()) return
        _state.value = StitchState.Running(0f)
        scope.launch {
            val gains = withContext(Dispatchers.IO) { snippets.map { AudioAnalysis.levellingGain(it.file) } }
            val statics = withContext(Dispatchers.IO) {
                snippets.map { if (it.filters.any { f -> f.endsInStatic }) staticAfterUs(it.file, it.recordedMs, it.speed) else null }
            }
            Log.i(TAG, "Snippet gains: " + gains.joinToString { "%.2f".format(it) })
            export(snippets, gains, statics, onSuccess)
        }
    }

    private fun export(snippets: List<Snippet>, gains: List<Float>, statics: List<Long?>, onSuccess: () -> Unit) {
        val square = Presentation.createForWidthAndHeight(
            Config.OUTPUT_SIZE, Config.OUTPUT_SIZE, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP,
        )
        val items = snippets.mapIndexed { i, snippet ->
            val gain = gains[i]
            // The first filter also cuts out the square.
            val picture = snippet.filters
                .map { VideoFilter(it, Config.OUTPUT_SIZE, snippet.startMs, if (it.endsInStatic) statics[i] else null) }
                .ifEmpty { listOf(square) }
            val sound = listOfNotNull(
                if (gain != 1f) LevellingAudioProcessor(gain) else null,
                statics[i]?.let { HissAudioProcessor(it) },
            )
            val audio = if (sound.isEmpty()) sound else listOf(ToInt16PcmAudioProcessor()) + sound
            EditedMediaItem.Builder(MediaItem.fromUri(snippet.file.toURI().toString()))
                .setEffects(Effects(audio, picture))
                .apply { if (snippet.speed > 1) fastForward(snippet.speed) }
                .build()
        }
        // Declaring both track types makes Transformer fill snippets without sound (recorded
        // without microphone permission) with silence, so the sequence stays joinable.
        val sequence = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO))
            .addItems(items)
            .build()
        val composition = Composition.Builder(sequence).build()

        val folder = library.newFolder()
        val output = File(folder, VideoItem.VIDEO + ".part")

        val t = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(videoEncoderFactory(context, Config.STITCH_BITRATE))
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    handler.removeCallbacks(progressPoller)
                    transformer = null
                    val item = if (output.renameTo(File(folder, VideoItem.VIDEO))) library.add(folder) else null
                    if (item == null) {
                        folder.deleteRecursively()
                        _state.value = StitchState.Failed("The stitched video could not be read.")
                    } else {
                        Log.i(TAG, "Stitched ${snippets.size} snippets: ${item.durationMs} ms, " +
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
        t.start(composition, output.absolutePath)
        handler.post(progressPoller)
    }

    /** Speeds up picture and sound, voices get high; filters and hiss come after that and keep their pace. */
    private fun EditedMediaItem.Builder.fastForward(speed: Int) {
        setSpeed(object : SpeedProvider {
            override fun getSpeed(timeUs: Long) = speed.toFloat()
            override fun getNextSpeedChangeTimeUs(timeUs: Long) = C.TIME_UNSET
        })
        setFrameRate(FRAME_RATE) // The most, by leaving out frames.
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
        const val FRAME_RATE = 30
    }
}
