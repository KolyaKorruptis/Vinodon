package io.github.kolyakorruptis.vinodon.stitch

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.audio.ToInt16PcmAudioProcessor
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import io.github.kolyakorruptis.vinodon.Config
import io.github.kolyakorruptis.vinodon.filter.VideoFilter
import io.github.kolyakorruptis.vinodon.media.HissAudioProcessor
import io.github.kolyakorruptis.vinodon.media.LevellingAudioProcessor
import io.github.kolyakorruptis.vinodon.session.Snippet

/**
 * The [snippets] one after the other, each with its filters, its speed and its sound at an even
 * volume: [gains] and [statics] (see [staticAfterUs]) hold one value per snippet. Without [gains]
 * there is no sound.
 */
fun snippetComposition(snippets: List<Snippet>, gains: List<Float>?, statics: List<Long?>): Composition {
    val square = Presentation.createForWidthAndHeight(
        Config.OUTPUT_SIZE, Config.OUTPUT_SIZE, Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP,
    )
    val items = snippets.mapIndexed { i, snippet ->
        // The first filter also cuts out the square.
        val picture = snippet.filters
            .map { VideoFilter(it, Config.OUTPUT_SIZE, snippet.startMs, if (it.endsInStatic) statics[i] else null) }
            .ifEmpty { listOf(square) }
        val sound = if (gains == null) emptyList() else listOfNotNull(
            if (gains[i] != 1f) LevellingAudioProcessor(gains[i]) else null,
            statics[i]?.let { HissAudioProcessor(it) },
        )
        val audio = if (sound.isEmpty()) sound else listOf(ToInt16PcmAudioProcessor()) + sound
        EditedMediaItem.Builder(MediaItem.fromUri(snippet.file.toURI().toString()))
            .setEffects(Effects(audio, picture))
            .setRemoveAudio(gains == null)
            .apply {
                if (gains == null) setDurationUs(snippet.recordedMs * 1000) // The player needs it.
                if (snippet.speed > 1) fastForward(snippet.speed)
            }
            .build()
    }
    // Declaring both track types makes Transformer fill snippets without sound (recorded
    // without microphone permission) with silence, so the sequence stays joinable.
    val tracks = if (gains == null) setOf(C.TRACK_TYPE_VIDEO) else setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO)
    return Composition.Builder(EditedMediaItemSequence.Builder(tracks).addItems(items).build()).build()
}

/** Speeds up picture and sound, voices get high; filters and hiss come after that and keep their pace. */
private fun EditedMediaItem.Builder.fastForward(speed: Int) {
    setSpeed(object : SpeedProvider {
        override fun getSpeed(timeUs: Long) = speed.toFloat()
        override fun getNextSpeedChangeTimeUs(timeUs: Long) = C.TIME_UNSET
    })
    setFrameRate(30) // The most, by leaving out frames.
}
