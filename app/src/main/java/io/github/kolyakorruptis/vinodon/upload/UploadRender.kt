package io.github.kolyakorruptis.vinodon.upload

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.ToInt16PcmAudioProcessor
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import io.github.kolyakorruptis.vinodon.library.Sound
import io.github.kolyakorruptis.vinodon.library.VideoItem
import io.github.kolyakorruptis.vinodon.media.AudioAnalysis
import io.github.kolyakorruptis.vinodon.media.LevellingAudioProcessor
import io.github.kolyakorruptis.vinodon.media.cutMusic
import io.github.kolyakorruptis.vinodon.media.videoEncoderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Makes the version of a stitched video that leaves the app: no sound track at all when muted
 * (Mastodon then shows it as a looping GIF-style video), otherwise its own sound or its music, at
 * an even volume. The picture is encoded at [videoBitrate], or copied unchanged if that is null.
 */
suspend fun renderUpload(
    context: Context,
    item: VideoItem,
    output: File,
    videoBitrate: Int?,
    onProgress: (Float) -> Unit,
) = withContext(Dispatchers.Main) {
    val music = item.musicClip.takeIf { item.sound == Sound.MUSIC }?.let { cutMusic(context, it) }
    val gain = if (item.sound != Sound.ORIGINAL) 1f else withContext(Dispatchers.IO) { AudioAnalysis.levellingGain(item.video) }
    Log.i("UploadRender", "Rendering: ${item.sound}, gain %.2f, ${videoBitrate ?: "same"} bit/s".format(gain))

    val levelling = if (gain != 1f) listOf(ToInt16PcmAudioProcessor(), LevellingAudioProcessor(gain)) else emptyList()
    val video = listOf(
        EditedMediaItem.Builder(MediaItem.fromUri(item.video.toURI().toString()))
            .setRemoveAudio(item.sound != Sound.ORIGINAL)
            .setEffects(Effects(levelling, emptyList()))
            .build()
    )
    val sequences = when {
        item.sound == Sound.ORIGINAL -> listOf(EditedMediaItemSequence.withAudioAndVideoFrom(video))
        music == null -> listOf(EditedMediaItemSequence.withVideoFrom(video))
        else -> listOf(
            EditedMediaItemSequence.withVideoFrom(video),
            EditedMediaItemSequence.withAudioFrom(
                listOf(EditedMediaItem.Builder(MediaItem.fromUri(music.toURI().toString())).build())
            ),
        )
    }
    val composition = Composition.Builder(sequences).setTransmuxVideo(videoBitrate == null).build()
    val handler = Handler(Looper.getMainLooper())

    suspendCancellableCoroutine { cont ->
        lateinit var transformer: Transformer
        val progress = ProgressHolder()
        val poller = object : Runnable {
            override fun run() {
                if (transformer.getProgress(progress) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onProgress(progress.progress / 100f)
                }
                handler.postDelayed(this, 200)
            }
        }
        transformer = Transformer.Builder(context)
            // No export statistics for Android's media metrics
            .setUsePlatformDiagnostics(false)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .apply { if (videoBitrate != null) setEncoderFactory(videoEncoderFactory(context, videoBitrate)) }
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    handler.removeCallbacks(poller)
                    cont.resume(Unit)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    handler.removeCallbacks(poller)
                    cont.resumeWithException(exportException)
                }
            })
            .build()
        cont.invokeOnCancellation {
            handler.post {
                handler.removeCallbacks(poller)
                transformer.cancel()
            }
        }
        transformer.start(composition, output.absolutePath)
        handler.post(poller)
    }
}
