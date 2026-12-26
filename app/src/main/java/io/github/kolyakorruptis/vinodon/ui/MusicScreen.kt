package io.github.kolyakorruptis.vinodon.ui

import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.kolyakorruptis.vinodon.library.Sound
import io.github.kolyakorruptis.vinodon.library.VideoItem
import io.github.kolyakorruptis.vinodon.library.VideoLibrary
import io.github.kolyakorruptis.vinodon.media.MusicClip
import io.github.kolyakorruptis.vinodon.media.Song
import io.github.kolyakorruptis.vinodon.media.importSong
import io.github.kolyakorruptis.vinodon.media.loadWaveform
import io.github.kolyakorruptis.vinodon.upload.ShareCopy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val BARS = 120

/** Choose a song for a video and where in it the music starts, with the video as a preview. */
@Composable
fun MusicScreen(item: VideoItem, library: VideoLibrary, onHome: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var song by remember { mutableStateOf(item.song) }
    var startMs by remember { mutableLongStateOf(item.music?.startMs ?: 0) }
    var loading by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            if (song == null) onBack()
            return@rememberLauncherForActivityResult
        }
        loading = true
        scope.launch {
            try {
                val picked = importSong(context, uri)
                song?.let { if (it.file != item.musicFile) it.file.delete() }
                song = picked
                startMs = 0
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("MusicScreen", "Importing the song failed", e)
                Toast.makeText(context, "This file can't be used as music.", Toast.LENGTH_LONG).show()
            } finally {
                loading = false
            }
        }
    }
    fun pick() = picker.launch(arrayOf("audio/*", "application/ogg"))
    LaunchedEffect(Unit) { if (song == null) pick() }

    // A song that was picked but not used; a used one has been moved to the video by then.
    val latestSong by rememberUpdatedState(song)
    DisposableEffect(Unit) {
        onDispose { latestSong?.let { if (it.file != item.musicFile) it.file.delete() } }
    }

    val current = song
    val clip = current?.let { MusicClip(it.file, startMs, minOf(item.durationMs, it.durationMs - startMs), item.durationMs) }

    Scaffold(topBar = { BackTopBar("Music", onHome, onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LoopingVideo(
                item.video, if (clip == null) Sound.MUTED else Sound.MUSIC, clip,
                Modifier.fillMaxWidth().aspectRatio(1f),
            )
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (loading) {
                    CircularProgressIndicator(Modifier.padding(16.dp))
                } else if (current == null) {
                    TextButton(onClick = ::pick) { Text("Choose a song") }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            current.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(onClick = ::pick) { Text("Other song") }
                    }
                    if (current.durationMs > item.durationMs) {
                        StartPicker(current, item.durationMs, startMs, onChange = { startMs = it })
                    } else {
                        Text(
                            "The song is shorter than the video, so it plays from its beginning.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(onClick = {
                        ShareCopy.delete(context, item)
                        if (library.setMusic(item, current, startMs)) {
                            onBack()
                        } else {
                            Toast.makeText(context, "Couldn't save the music.", Toast.LENGTH_LONG).show()
                        }
                    }) { Text("Use this music") }
                }
            }
        }
    }
}

/** The whole song as a waveform with the used part marked: tap or drag to move it, buttons for fine steps. */
@Composable
private fun StartPicker(song: Song, videoMs: Long, startMs: Long, onChange: (Long) -> Unit) {
    val lastStart = song.durationMs - videoMs
    var bars by remember(song) { mutableStateOf(List(BARS) { 0f }) }
    LaunchedEffect(song) {
        try {
            loadWaveform(song, BARS) { bars = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("MusicScreen", "No waveform", e) // The start can be chosen without it.
        }
    }

    // While dragging; the preview follows when the finger is lifted.
    var dragMs by remember(song) { mutableStateOf<Long?>(null) }
    val shownMs = dragMs ?: startMs
    val latestStart by rememberUpdatedState(startMs)
    val latestOnChange by rememberUpdatedState(onChange)

    val used = MaterialTheme.colorScheme.primary
    val unused = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    val frame = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .semantics { contentDescription = "Where the music starts" }
            .pointerInput(song, videoMs) {
                val msPerPx = song.durationMs.toFloat() / size.width
                val windowPx = videoMs / msPerPx
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    // Grabbing the marked part moves it from where it is; elsewhere it jumps there.
                    val left = latestStart / msPerPx
                    val slack = 16.dp.toPx()
                    val grab = if (down.position.x in left - slack..left + windowPx + slack) down.position.x - left else windowPx / 2
                    fun at(x: Float) = ((x - grab) * msPerPx).toLong().coerceIn(0, lastStart)
                    dragMs = at(down.position.x)
                    var finished = false
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            finished = true
                            break
                        }
                        change.consume()
                        dragMs = at(change.position.x)
                    }
                    if (finished) dragMs?.let(latestOnChange)
                    dragMs = null
                }
            },
    ) {
        val left = size.width * shownMs / song.durationMs
        val width = maxOf(size.width * videoMs / song.durationMs, 3.dp.toPx())
        drawRoundRect(frame, Offset(left, 0f), Size(width, size.height), CornerRadius(4.dp.toPx()))
        val step = size.width / BARS
        bars.forEachIndexed { i, level ->
            val x = (i + 0.5f) * step
            val h = maxOf(level * size.height * 0.85f, 2.dp.toPx())
            val inside = x in left..left + width
            drawRoundRect(
                if (inside) used else unused, Offset(x - step * 0.3f, (size.height - h) / 2), Size(step * 0.6f, h),
                CornerRadius(step * 0.3f),
            )
        }
        drawRect(used, Offset(left, 0f), Size(2.dp.toPx(), size.height))
    }

    fun nudge(ms: Long) = onChange((startMs + ms).coerceIn(0, lastStart))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
        TextButton(onClick = { nudge(-1000) }) { Text("−1 s") }
        TextButton(onClick = { nudge(-100) }) { Text("−0.1 s") }
        Text(formatTenths(shownMs), style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = { nudge(100) }) { Text("+0.1 s") }
        TextButton(onClick = { nudge(1000) }) { Text("+1 s") }
    }
}

/** A position in a song, like 1:02.5. */
private fun formatTenths(ms: Long): String {
    val tenths = (ms + 50) / 100
    return "%d:%02d.%d".format(tenths / 600, tenths / 10 % 60, tenths % 10)
}
