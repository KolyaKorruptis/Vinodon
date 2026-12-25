package io.github.kolyakorruptis.vinodon.ui

import android.view.OrientationEventListener
import android.view.Surface
import androidx.camera.compose.CameraXViewfinder
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.kolyakorruptis.vinodon.BuildConfig
import io.github.kolyakorruptis.vinodon.Config

@Composable
fun RecordScreen(
    onFinished: () -> Unit,
    onOpenVideos: () -> Unit,
    onOpenAccount: () -> Unit,
    vm: RecordViewModel = viewModel(),
) {
    val owner = LocalLifecycleOwner.current
    val lensFacing by vm.camera.lensFacing.collectAsState()
    val surfaceRequest by vm.camera.surfaceRequest.collectAsState()
    val isRecording by vm.camera.isRecording.collectAsState()
    val currentMs by vm.camera.currentMs.collectAsState()
    val snippets by vm.session.snippets.collectAsState()
    val diagnostics by vm.camera.diagnostics.collectAsState()

    LaunchedEffect(lensFacing) { vm.camera.bind(owner) }
    LaunchedEffect(Unit) { vm.finished.collect { onFinished() } }

    // The screen stays portrait; icons turn with the phone, and so does each recording.
    val deviceRotation = rememberDeviceRotation()
    LaunchedEffect(deviceRotation) { vm.camera.setDeviceRotation(deviceRotation) }
    val iconAngle by animateFloatAsState(iconAngleFor(deviceRotation), label = "iconAngle")

    Column(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Vinodon",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 8.dp).weight(1f),
            )
            IconButton(onClick = onOpenAccount, enabled = !isRecording) {
                Icon(Icons.Filled.AccountCircle, "Mastodon account")
            }
            IconButton(onClick = onOpenVideos, enabled = !isRecording) {
                Icon(Icons.Filled.VideoLibrary, "Videos")
            }
            TextButton(
                onClick = vm::finish,
                enabled = snippets.isNotEmpty() && !isRecording,
            ) { Text("Finish") }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clipToBounds()
                .background(Color.DarkGray)
        ) {
            surfaceRequest?.let { request ->
                CameraXViewfinder(
                    surfaceRequest = request,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectTransformGestures { _, _, zoom, _ -> vm.camera.zoomBy(zoom) }
                        },
                    contentScale = ContentScale.Crop,
                )
            }
            // On top of the preview, so it neither resizes it nor ends up in the video.
            if (isRecording) Box(Modifier.fillMaxSize().border(5.dp, RecordRed))
        }

        SnippetProgress(
            snippetMs = snippets.map { it.durationMs },
            currentMs = if (isRecording) currentMs else 0,
            modifier = Modifier.fillMaxWidth().height(6.dp),
        )

        Row(
            Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = vm::undo, enabled = snippets.isNotEmpty() && !isRecording) {
                Icon(Icons.AutoMirrored.Filled.Undo, "Undo last snippet", Modifier.rotate(iconAngle))
            }
            RecordButton(isRecording, onPress = vm::press, onRelease = vm::release)
            IconButton(onClick = vm.camera::flip, enabled = !isRecording) {
                Icon(Icons.Filled.Cameraswitch, "Switch camera", Modifier.rotate(iconAngle))
            }
        }

        if (BuildConfig.DEBUG && diagnostics.isNotEmpty()) {
            Text(
                diagnostics,
                color = Color.Gray,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(8.dp),
            )
        }
    }
}

/** The big red button: records while it is held down. */
@Composable
private fun RecordButton(isRecording: Boolean, onPress: () -> Unit, onRelease: () -> Unit) {
    val inner by animateDpAsState(if (isRecording) 40.dp else 72.dp, label = "recordInner")
    val corner by animateDpAsState(if (isRecording) 10.dp else 36.dp, label = "recordCorner")
    Box(
        Modifier
            .size(96.dp)
            .border(4.dp, Color.White, CircleShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    onPress()
                    waitForUpOrCancellation()
                    onRelease()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(inner).clip(RoundedCornerShape(corner)).background(RecordRed))
    }
}

/** Used share of the maximum length, one segment per snippet, with gaps as snippet marks. */
@Composable
private fun SnippetProgress(snippetMs: List<Long>, currentMs: Long, modifier: Modifier) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier) {
        drawRect(track)
        val pxPerMs = size.width / Config.MAX_TOTAL_MS
        val gap = 2.dp.toPx()
        var x = 0f
        for ((index, ms) in (snippetMs + currentMs).withIndex()) {
            val w = ms * pxPerMs
            if (w <= 0f) continue
            val isCurrent = index == snippetMs.size
            drawRoundRect(
                color = if (isCurrent) RecordRed.copy(alpha = 0.6f) else RecordRed,
                topLeft = Offset(x, 0f),
                size = Size((w - gap).coerceAtLeast(1f), size.height),
                cornerRadius = CornerRadius(1.dp.toPx()),
            )
            x += w
        }
    }
}

/** The phone's physical orientation as a Surface.ROTATION_* value, while the UI stays portrait. */
@Composable
private fun rememberDeviceRotation(): Int {
    val context = LocalContext.current
    var rotation by remember { mutableIntStateOf(Surface.ROTATION_0) }
    DisposableEffect(context) {
        val listener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                rotation = when (orientation) {
                    in 45 until 135 -> Surface.ROTATION_270
                    in 135 until 225 -> Surface.ROTATION_180
                    in 225 until 315 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
            }
        }
        listener.enable()
        onDispose { listener.disable() }
    }
    return rotation
}

private fun iconAngleFor(rotation: Int): Float = when (rotation) {
    Surface.ROTATION_90 -> 90f
    Surface.ROTATION_180 -> 180f
    Surface.ROTATION_270 -> -90f
    else -> 0f
}
