package io.github.kolyakorruptis.vinodon.ui

import android.view.OrientationEventListener
import android.view.Surface
import androidx.camera.compose.CameraXViewfinder
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.kolyakorruptis.vinodon.BuildConfig
import io.github.kolyakorruptis.vinodon.R
import io.github.kolyakorruptis.vinodon.RecordingLimit

@Composable
fun RecordScreen(
    onFinished: () -> Unit,
    onOpenVideos: () -> Unit,
    onOpenSettings: () -> Unit,
    vm: RecordViewModel = viewModel(),
) {
    val owner = LocalLifecycleOwner.current
    val lensFacing by vm.camera.lensFacing.collectAsState()
    val surfaceRequest by vm.camera.surfaceRequest.collectAsState()
    val isRecording by vm.camera.isRecording.collectAsState()
    val currentMs by vm.camera.currentMs.collectAsState()
    val snippets by vm.session.snippets.collectAsState()
    val maxMs by vm.maxTotalMs.collectAsState()
    val diagnostics by vm.camera.diagnostics.collectAsState()

    LaunchedEffect(lensFacing) { vm.camera.bind(owner) }
    LaunchedEffect(Unit) { vm.finished.collect { onFinished() } }

    // The screen stays portrait; icons turn with the phone, and so does each recording.
    val deviceRotation = rememberDeviceRotation()
    LaunchedEffect(deviceRotation) { vm.camera.setDeviceRotation(deviceRotation) }
    val iconAngle by animateFloatAsState(iconAngleFor(deviceRotation), label = "iconAngle")

    // Only for the button: at the maximum length there is nothing left to add, so it just finishes.
    var confirmFinish by rememberSaveable { mutableStateOf(false) }
    if (confirmFinish) {
        AlertDialog(
            onDismissRequest = { confirmFinish = false },
            title = { Text("Finish this video?") },
            text = { Text("Your snippets are put together into one video. You can't add more to it afterwards.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmFinish = false
                    vm.finish()
                }) { Text("Finish") }
            },
            dismissButton = { TextButton(onClick = { confirmFinish = false }) { Text("Keep recording") } },
        )
    }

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
            Image(painterResource(R.drawable.wordmark), "Vinodon", Modifier.padding(start = 8.dp).height(44.dp))
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onOpenVideos, enabled = !isRecording) {
                Icon(Icons.Filled.VideoLibrary, "Videos")
            }
            IconButton(onClick = onOpenSettings, enabled = !isRecording) {
                Icon(Icons.Filled.Settings, "Settings")
            }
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
            if (BuildConfig.DEBUG && diagnostics.isNotEmpty()) {
                Text(
                    diagnostics,
                    color = Color.White.copy(alpha = 0.6f),
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                )
            }
            // On top of the preview, so it neither resizes it nor ends up in the video.
            if (isRecording) Box(Modifier.fillMaxSize().border(5.dp, RecordRed))
        }

        SnippetProgress(
            snippetMs = snippets.map { it.durationMs },
            currentMs = if (isRecording) currentMs else 0,
            maxMs = maxMs,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
        )

        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            // Room for Finish in the corner below the other controls; short screens put it in their row.
            val roomy = maxHeight >= 220.dp
            // As much space above as the label takes below, so the circles line up with the record button.
            val besideRecord = Modifier.padding(top = 22.dp)
            val canFinish = snippets.isNotEmpty() && !isRecording
            Row(
                Modifier.fillMaxWidth().align(if (roomy) BiasAlignment(0f, -0.35f) else Alignment.Center),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!roomy) {
                    ControlButton(Icons.Filled.Check, "Finish", iconAngle, canFinish, besideRecord, { confirmFinish = true })
                }
                ControlButton(Icons.AutoMirrored.Filled.Undo, "Undo", iconAngle, canFinish, besideRecord, vm::undo)
                RecordButton(
                    isRecording,
                    full = snippets.sumOf { it.durationMs } >= maxMs,
                    onPress = vm::press,
                    onRelease = vm::release,
                )
                ControlButton(
                    Icons.Filled.Cameraswitch, "Camera", iconAngle, !isRecording, besideRecord, vm.camera::flip,
                )
            }
            if (roomy) {
                // Away from the record button, so it isn't pressed by accident.
                ControlButton(
                    Icons.Filled.Check, "Finish", iconAngle, canFinish,
                    Modifier.align(Alignment.BottomStart).padding(start = 20.dp, bottom = 12.dp), { confirmFinish = true },
                )
            }
        }
    }
}

/** Undo, Camera and Finish: small round buttons with a label; the icon turns with the phone. */
@Composable
private fun ControlButton(
    icon: ImageVector,
    label: String,
    iconAngle: Float,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) = ActionItem(icon, label, modifier, enabled, Modifier.rotate(iconAngle), size = 44.dp, onClick = onClick)

/** The big red button: records while it is held down. */
@Composable
private fun RecordButton(isRecording: Boolean, full: Boolean, onPress: () -> Unit, onRelease: () -> Unit) {
    val inner by animateDpAsState(if (isRecording) 40.dp else 72.dp, label = "recordInner")
    val corner by animateDpAsState(if (isRecording) 10.dp else 36.dp, label = "recordCorner")
    Box(
        Modifier
            .size(96.dp)
            // Dimmed when nothing more fits, e.g. after the maximum length was lowered.
            .alpha(if (full && !isRecording) 0.4f else 1f)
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

/** Recorded share of the maximum length: one segment per snippet, and the time next to it. */
@Composable
private fun SnippetProgress(snippetMs: List<Long>, currentMs: Long, maxMs: Long, modifier: Modifier) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val usedMs = snippetMs.sum() + currentMs
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.weight(1f).height(10.dp).clip(CircleShape)) {
            drawRect(track)
            val pxPerMs = size.width / maxMs
            val gap = 2.dp.toPx()
            var x = 0f
            for ((index, ms) in (snippetMs + currentMs).withIndex()) {
                val w = ms * pxPerMs
                if (w <= 0f) continue
                val isCurrent = index == snippetMs.size
                drawRect(
                    color = if (isCurrent) RecordRedBright else RecordRed,
                    topLeft = Offset(x, 0f),
                    size = Size(w, size.height),
                )
                x += w
                // The mark after a finished snippet, where the next one starts.
                if (!isCurrent) drawRect(Color.Black, Offset(x - gap, 0f), Size(gap, size.height))
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            RecordingLimit.progressLabel(usedMs, maxMs),
            // Equally wide digits, so the text doesn't jitter while counting.
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
        )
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
