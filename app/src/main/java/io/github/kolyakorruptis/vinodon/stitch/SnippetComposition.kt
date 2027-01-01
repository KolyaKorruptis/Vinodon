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
    val items = mutableListOf<EditedMediaItem>()
    var startUs = 0L
    var i = 0
    while (i < snippets.size) {
        val snippet = snippets[i]
        // Pictures in a row are one piece; their filters move on evenly, however long it took to take them.
        val pictures = if (snippet.isPicture) picturesFrom(snippets, i) else emptyList()
        val filters = snippet.filters
            .map { VideoFilter(it, Config.OUTPUT_SIZE, snippet.startMs, if (it.endsInStatic) statics[i] else null) }
        val item = if (snippet.isPicture) {
            val lengthMs = pictures.size * Config.PICTURE_MS
            val show = PictureShow(pictures.map { it.file }, Config.PICTURE_MS * 1000, startUs, Config.OUTPUT_SIZE)
            EditedMediaItem.Builder(MediaItem.Builder().setUri(snippet.uri).setImageDurationMs(lengthMs).build())
                .setDurationUs(lengthMs * 1000)
                .setFrameRate(FRAME_RATE)
                .setEffects(Effects(emptyList(), listOf(show) + filters))
        } else {
            val sound = if (gains == null) emptyList() else listOfNotNull(
                if (gains[i] != 1f) LevellingAudioProcessor(gains[i]) else null,
                statics[i]?.let { HissAudioProcessor(it) },
            )
            val audio = if (sound.isEmpty()) sound else listOf(ToInt16PcmAudioProcessor()) + sound
            EditedMediaItem.Builder(MediaItem.fromUri(snippet.uri))
                // The first filter also cuts out the square.
                .setEffects(Effects(audio, filters.ifEmpty { listOf(square) }))
                .setRemoveAudio(gains == null)
                .apply {
                    if (gains == null) setDurationUs(snippet.recordedMs * 1000) // The player needs it.
                    if (snippet.speed != 1.0) changeSpeed(snippet.speed)
                }
        }.build()
        items += item
        val used = maxOf(1, pictures.size)
        startUs += (snippet.recordedMs * 1000 / snippet.speed).toLong() * used
        i += used
    }
    // Declaring both track types makes Transformer fill snippets without sound (recorded
    // without microphone permission) with silence, so the sequence stays joinable.
    val tracks = if (gains == null) setOf(C.TRACK_TYPE_VIDEO) else setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO)
    return Composition.Builder(EditedMediaItemSequence.Builder(tracks).addItems(items).build()).build()
}

/** The single pictures in a row, from the one at [index] on, that have the same filters. */
internal fun picturesFrom(snippets: List<Snippet>, index: Int): List<Snippet> =
    snippets.drop(index).takeWhile { it.isPicture && it.filters == snippets[index].filters }

private val Snippet.uri get() = file.toURI().toString()

private const val FRAME_RATE = 30

/** Changes the speed of picture and sound, voices get high or deep; filters and hiss come after that and keep their pace. */
private fun EditedMediaItem.Builder.changeSpeed(speed: Double) {
    setSpeed(object : SpeedProvider {
        override fun getSpeed(timeUs: Long) = speed.toFloat()
        override fun getNextSpeedChangeTimeUs(timeUs: Long) = C.TIME_UNSET
    })
    setFrameRate(FRAME_RATE) // The most, by leaving out frames.
}
