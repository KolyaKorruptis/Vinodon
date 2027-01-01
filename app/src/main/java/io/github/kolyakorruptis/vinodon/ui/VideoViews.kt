package io.github.kolyakorruptis.vinodon.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.FilteringMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.ui.compose.ContentFrame
import io.github.kolyakorruptis.vinodon.library.Sound
import io.github.kolyakorruptis.vinodon.library.VideoItem
import io.github.kolyakorruptis.vinodon.library.VideoLibrary
import io.github.kolyakorruptis.vinodon.mastodon.openPost
import io.github.kolyakorruptis.vinodon.media.MusicClip
import io.github.kolyakorruptis.vinodon.media.cutMusic
import io.github.kolyakorruptis.vinodon.upload.ShareCopy
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Plays [file] in a loop, Vine style, with the chosen [sound]; [music] is the song, if there is
 * one. Tap to pause or resume; pauses while the app is in the background.
 */
@Composable
fun LoopingVideo(file: File, sound: Sound, music: MusicClip?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val player = remember(file) {
        // No playback statistics for Android's media metrics
        ExoPlayer.Builder(context).setUsePlatformDiagnostics(false).build().apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val clip = music.takeIf { sound == Sound.MUSIC }
    var loaded by remember(player) { mutableStateOf(false) }
    var loadedClip by remember(player) { mutableStateOf<MusicClip?>(null) }
    LaunchedEffect(player, sound, clip) {
        if (sound == Sound.MUTED) player.volume = 0f
        if (!loaded || loadedClip != clip) {
            if (loadedClip != null && clip != null) delay(200) // Several quick steps of the start point count as one.
            val cut = try {
                clip?.let { cutMusic(context, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("LoopingVideo", "Preparing the music failed", e)
                Toast.makeText(context, "This song can't be played.", Toast.LENGTH_LONG).show()
                player.volume = 0f
                if (loaded) return@LaunchedEffect
                null
            }
            player.setMediaSource(playbackSource(context, file, cut))
            player.prepare()
            // A new sound is there to be heard, even if the video was paused.
            if (loaded && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) player.play()
            loaded = true
            loadedClip = clip
            if (clip != null && cut == null) return@LaunchedEffect
        }
        player.volume = if (sound == Sound.MUTED) 0f else 1f
    }
    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> player.pause()
                Lifecycle.Event.ON_RESUME -> player.play()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            player.release()
        }
    }
    ContentFrame(
        player = player,
        modifier = modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
        ) { if (player.isPlaying) player.pause() else player.play() },
        contentScale = ContentScale.Fit,
        keepContentOnReset = true,
    )
}

/** A video to play with its own sound or, if [music] is given, with that instead. */
private fun playbackSource(context: Context, video: File, music: File?): MediaSource {
    val factory = DefaultMediaSourceFactory(context)
    val source = factory.createMediaSource(MediaItem.fromUri(Uri.fromFile(video)))
    if (music == null) return source
    return MergingMediaSource(
        FilteringMediaSource(source, C.TRACK_TYPE_VIDEO),
        factory.createMediaSource(MediaItem.fromUri(Uri.fromFile(music))),
    )
}

/** The library's latest entry for [item], which knows its sound choice and whether it has been posted. */
@Composable
fun VideoLibrary.current(item: VideoItem): VideoItem {
    val list by videos.collectAsState()
    return list.find { it.id == item.id } ?: item
}

/** Loads a thumbnail off the main thread; null while loading or if there is none. */
@Composable
fun rememberThumbnail(file: File): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }
    }
    return bitmap
}

/** Prepares the copies of [items] for other apps and opens the share sheet; a toast tells if that fails. */
suspend fun shareVideos(context: Context, items: List<VideoItem>) {
    try {
        openShareSheet(context, items.map { ShareCopy.create(context, it) })
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e("ShareCopy", "Preparing the shared videos failed", e)
        val what = if (items.size == 1) "video" else "videos"
        Toast.makeText(context, "Couldn't prepare the $what for sharing.", Toast.LENGTH_LONG).show()
    }
}

private fun openShareSheet(context: Context, files: List<File>) {
    val uris = files.map { FileProvider.getUriForFile(context, context.packageName + ".files", it) }
    // Many apps only accept a single video, so they must not be asked for "multiple" ones without need.
    val send = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.first())
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
    }
    send.apply {
        type = "video/mp4"
        // Lets the share sheet itself read the videos, for its preview.
        clipData = ClipData.newRawUri(null, uris.first()).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, null))
}

fun formatDuration(ms: Long): String {
    val s = (ms + 500) / 1000
    return "%d:%02d".format(s / 60, s % 60)
}

/**
 * What is below a single video, after stitching and in the player: a line about it, its sound, and
 * one row of actions. The sound choice applies to sharing and posting alike. A posted video can
 * also be opened on Mastodon.
 */
@Composable
fun VideoActions(
    info: String,
    item: VideoItem,
    library: VideoLibrary,
    onPost: () -> Unit,
    onMusic: () -> Unit,
    onDeleted: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sharing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val posted = item.postUrl
    // The main action stands out: posting the video or, once posted, opening the post.
    val main = IconButtonDefaults.filledIconButtonColors()
    val other = IconButtonDefaults.filledTonalIconButtonColors()

    Column(
        modifier.padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(info, style = MaterialTheme.typography.bodyLarge)
        SingleChoiceSegmentedButtonRow(Modifier.width(336.dp)) {
            Sound.entries.forEachIndexed { i, sound ->
                SegmentedButton(
                    selected = item.sound == sound,
                    onClick = {
                        // Music needs a song first; tapped again, it can be changed.
                        if (sound == Sound.MUSIC && (item.music == null || item.sound == sound)) onMusic()
                        else library.setSound(item, sound)
                    },
                    enabled = !sharing,
                    shape = SegmentedButtonDefaults.itemShape(i, Sound.entries.size),
                ) {
                    Text(
                        when (sound) {
                            Sound.MUTED -> "Muted"
                            Sound.ORIGINAL -> "Original"
                            Sound.MUSIC -> "Music"
                        },
                        maxLines = 1,
                    )
                }
            }
        }
        val music = item.music
        if (item.sound == Sound.MUSIC && music != null) {
            TextButton(onClick = onMusic, enabled = !sharing) {
                Icon(Icons.Filled.MusicNote, null, Modifier.size(18.dp))
                Text(
                    music.title, Modifier.weight(1f, fill = false).padding(horizontal = 8.dp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Text("Change", fontWeight = FontWeight.Bold)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(if (posted == null) 24.dp else 20.dp)) {
            ActionItem(Icons.Filled.Share, if (sharing) "Preparing…" else "Share", enabled = !sharing) {
                sharing = true
                scope.launch {
                    try {
                        shareVideos(context, listOf(item))
                    } finally {
                        sharing = false
                    }
                }
            }
            ActionItem(
                Icons.Filled.CloudUpload,
                if (posted == null) "Post to Mastodon" else "Post again",
                colors = if (posted == null) main else other,
                onClick = onPost,
            )
            if (posted != null) {
                ActionItem(Icons.AutoMirrored.Filled.OpenInNew, "Open post", colors = main) {
                    openPost(context, posted, item.postNeedsLogin)
                }
            }
            ActionItem(Icons.Filled.Delete, "Delete") { confirmDelete = true }
        }
    }

    if (confirmDelete) {
        DeleteDialog(listOf(item), library, onDismiss = { confirmDelete = false }, onDeleted = onDeleted)
    }
}

/** Asks before deleting [items], and deletes them. */
@Composable
fun DeleteDialog(items: List<VideoItem>, library: VideoLibrary, onDismiss: () -> Unit, onDeleted: () -> Unit) {
    val context = LocalContext.current
    val one = items.size == 1
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (one) "Delete this video?" else "Delete ${items.size} videos?") },
        text = { Text((if (one) "It is" else "They are") + " removed from Vinodon. Posts already on Mastodon stay.") },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                items.forEach {
                    ShareCopy.delete(context, it)
                    library.delete(it)
                }
                onDeleted()
            }) { Text("Delete") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A round icon button with a short label underneath. */
@Composable
fun ActionItem(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconModifier: Modifier = Modifier,
    size: Dp = 56.dp,
    colors: IconButtonColors = IconButtonDefaults.filledTonalIconButtonColors(),
    onClick: () -> Unit,
) {
    // On dark grey, Material's switched-off buttons are hard to see.
    val onSurface = MaterialTheme.colorScheme.onSurface
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val offAlpha = if (dark) 0.55f else 0.38f
    val allColors = if (!dark) colors else colors.copy(
        disabledContainerColor = onSurface.copy(alpha = 0.16f),
        disabledContentColor = onSurface.copy(alpha = offAlpha),
    )
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        FilledTonalIconButton(onClick = onClick, modifier = Modifier.size(size), enabled = enabled, colors = allColors) {
            Icon(icon, contentDescription = label, modifier = iconModifier)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, Modifier.alpha(if (enabled) 1f else offAlpha), style = MaterialTheme.typography.labelMedium)
    }
}
