package io.github.kolyakorruptis.vinodon.ui

import android.content.Context
import android.graphics.SurfaceTexture
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.Size
import androidx.media3.transformer.CompositionPlayer
import io.github.kolyakorruptis.vinodon.BuildConfig
import io.github.kolyakorruptis.vinodon.session.Snippet
import io.github.kolyakorruptis.vinodon.stitch.snippetComposition
import io.github.kolyakorruptis.vinodon.stitch.staticAfterUs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Watching the unfinished recording: whether that is going on, and where in the video it is. */
@Stable
class ReviewState {
    var isOpen by mutableStateOf(false)
        private set
    var positionMs by mutableLongStateOf(0L)
        internal set
    internal var player: Player? = null

    /** Starts watching at [atMs], or jumps there. */
    fun open(atMs: Long = 0) {
        positionMs = atMs
        if (isOpen) player?.seekTo(atMs) else isOpen = true
    }

    fun close() {
        isOpen = false
    }
}

/**
 * Plays the [snippets] in a loop as they will be in the video, but without sound. Lies on top of
 * the camera preview, which goes on underneath, so recording can start at any moment.
 */
@Composable
fun Review(state: ReviewState, snippets: List<Snippet>, modifier: Modifier) {
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(1) }
    key(attempt) {
        ReviewPlayer(state, snippets, modifier) { problem ->
            Log.w(TAG, "No picture in attempt $attempt", problem)
            if (attempt < MAX_ATTEMPTS) {
                attempt++
            } else {
                Toast.makeText(context, "Couldn't play your snippets.", Toast.LENGTH_LONG).show()
                state.close()
            }
        }
    }
}

@Composable
private fun ReviewPlayer(state: ReviewState, snippets: List<Snippet>, modifier: Modifier, onFailed: (Throwable?) -> Unit) {
    val context = LocalContext.current
    var hasPicture by remember { mutableStateOf(false) }
    var hasSurface by remember { mutableStateOf(false) }
    val player = remember {
        CompositionPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ALL
            addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    if (BuildConfig.DEBUG) Log.i(TAG, "first frame")
                    hasPicture = true
                }
                override fun onPlayerError(error: PlaybackException) = onFailed(error)
            })
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    // Again when a snippet is undone.
    LaunchedEffect(snippets, hasSurface) {
        if (!hasSurface) return@LaunchedEffect
        hasPicture = false
        val statics = withContext(Dispatchers.IO) {
            snippets.map { if (it.filters.any { f -> f.endsInStatic }) staticAfterUs(it.file, it.recordedMs, it.speed) else null }
        }
        if (state.positionMs >= snippets.sumOf { it.durationMs }) state.positionMs = 0
        player.setComposition(snippetComposition(snippets, null, statics), state.positionMs)
        player.prepare()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) player.play()
        state.player = player
        while (true) {
            withFrameNanos { state.positionMs = player.currentPosition }
        }
    }
    // A new view sometimes isn't laid out before the next redraw, and if nothing on the screen
    // moves, there is none: so ask for it until the view is ready.
    var view by remember { mutableStateOf<View?>(null) }
    LaunchedEffect(view, hasSurface) {
        while (!hasSurface) {
            view?.run {
                requestLayout()
                invalidate()
            }
            delay(50)
        }
    }
    // In case the picture stays away all the same.
    LaunchedEffect(snippets, hasPicture) {
        if (hasPicture) return@LaunchedEffect
        delay(FIRST_PICTURE_MS)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) onFailed(null)
    }
    DisposableEffect(player, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> player.pause()
                Lifecycle.Event.ON_RESUME -> player.play()
                Lifecycle.Event.ON_STOP -> state.close()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            state.player = null
            player.release()
        }
    }
    AndroidView(
        factory = { reviewView(it, player) { ready -> hasSurface = ready }.also { v -> view = v } },
        modifier = modifier,
        // See-through until there is a picture, so that the camera stays visible until then.
        update = { if (hasPicture) it.isOpaque = true },
    )
}

private fun reviewView(context: Context, player: CompositionPlayer, onSurface: (Boolean) -> Unit) = TextureView(context).apply {
    isOpaque = false
    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
        private var surface: Surface? = null

        override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
            surface = Surface(texture).also { player.setVideoSurface(it, Size(width, height)) }
            onSurface(true)
        }

        override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
            surface?.let { player.setVideoSurface(it, Size(width, height)) }
        }

        override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
            onSurface(false)
            player.clearVideoSurface(surface)
            surface?.release()
            surface = null
            return true
        }

        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
    }
}

private const val TAG = "Review"
private const val MAX_ATTEMPTS = 3
private const val FIRST_PICTURE_MS = 2_000L
