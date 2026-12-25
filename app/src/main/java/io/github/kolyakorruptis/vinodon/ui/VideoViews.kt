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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.ContentFrame
import io.github.kolyakorruptis.vinodon.library.VideoItem
import io.github.kolyakorruptis.vinodon.library.VideoLibrary
import io.github.kolyakorruptis.vinodon.mastodon.openPost
import io.github.kolyakorruptis.vinodon.upload.ShareCopy
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Plays [file] in a loop, Vine style, silently if [muted]. Tap to pause or resume; pauses while the
 * app is in the background.
 */
@Composable
fun LoopingVideo(file: File, muted: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val player = remember(file) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            volume = if (muted) 0f else 1f
            repeatMode = Player.REPEAT_MODE_ONE
            playWhenReady = true
            prepare()
        }
    }
    LaunchedEffect(player, muted) { player.volume = if (muted) 0f else 1f }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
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

fun shareVideo(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "video/mp4"
        putExtra(Intent.EXTRA_STREAM, uri)
        // Lets the share sheet itself read the video, for its preview.
        clipData = ClipData.newRawUri(null, uri)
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
        SingleChoiceSegmentedButtonRow(Modifier.width(300.dp)) {
            SegmentedButton(
                selected = item.muted, onClick = { library.setMuted(item, true) }, enabled = !sharing,
                shape = SegmentedButtonDefaults.itemShape(0, 2),
            ) { Text("Muted", maxLines = 1) }
            SegmentedButton(
                selected = !item.muted, onClick = { library.setMuted(item, false) }, enabled = !sharing,
                shape = SegmentedButtonDefaults.itemShape(1, 2),
            ) { Text("With sound", maxLines = 1) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(if (posted == null) 24.dp else 20.dp)) {
            ActionItem(Icons.Filled.Share, if (sharing) "Preparing…" else "Share", enabled = !sharing) {
                sharing = true
                scope.launch {
                    try {
                        shareVideo(context, ShareCopy.create(context, item))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e("ShareCopy", "Preparing the shared video failed", e)
                        Toast.makeText(context, "Couldn't prepare the video for sharing.", Toast.LENGTH_LONG).show()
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
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this video?") },
            text = { Text("It is removed from Vinodon. Posts already on Mastodon stay.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    ShareCopy.delete(context, item)
                    library.delete(item)
                    onDeleted()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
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
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        FilledTonalIconButton(onClick = onClick, modifier = Modifier.size(size), enabled = enabled, colors = colors) {
            Icon(icon, contentDescription = label, modifier = iconModifier)
        }
        Spacer(Modifier.height(6.dp))
        Text(label, Modifier.alpha(if (enabled) 1f else 0.38f), style = MaterialTheme.typography.labelMedium)
    }
}
