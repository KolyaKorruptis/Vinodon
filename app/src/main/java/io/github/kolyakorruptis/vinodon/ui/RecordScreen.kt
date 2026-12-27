package io.github.kolyakorruptis.vinodon.ui

import android.view.OrientationEventListener
import android.view.Surface
import androidx.camera.compose.CameraXViewfinder
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Cyclone
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PhotoFilter
import androidx.compose.material.icons.filled.Pinch
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.VideogameAsset
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Voicemail
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.kolyakorruptis.vinodon.BuildConfig
import io.github.kolyakorruptis.vinodon.RecordingLimit
import io.github.kolyakorruptis.vinodon.filter.Filter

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

    val filters by vm.camera.filters.collectAsState()
    LaunchedEffect(lensFacing, filters.isNotEmpty()) { vm.camera.bind(owner) }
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
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        MainTopBar(onHome = null, enabled = !isRecording, onOpenVideos = onOpenVideos, onOpenSettings = onOpenSettings) {
            FilterButton(filters, enabled = !isRecording, onChange = vm.camera::setFilters)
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
                            detectTransformGestures { _, _, zoom, _ -> vm.pinch(zoom) }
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
            val hasPinched by vm.hasPinched.collectAsState()
            val shownZoom by vm.shownZoom.collectAsState()
            ZoomLabel(
                text = shownZoom?.let { "%.1f×".format(it) } ?: PINCH_HINT.takeIf { !hasPinched && !isRecording },
                Modifier.align(Alignment.TopCenter).padding(12.dp),
            )
            // It changes the picture, so it sits on the picture; gone while recording.
            if (!isRecording) {
                FilledIconButton(
                    onClick = vm.camera::flip,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp).size(44.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.5f),
                        contentColor = Color.White,
                    ),
                ) { Icon(Icons.Filled.Cameraswitch, "Switch camera", Modifier.rotate(iconAngle)) }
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

        Row(
            Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val hasSnippets = snippets.isNotEmpty() && !isRecording
            ControlButton(Icons.AutoMirrored.Filled.Undo, "Undo", iconAngle, hasSnippets, vm::undo)
            RecordButton(
                isRecording,
                full = snippets.sumOf { it.durationMs } >= maxMs,
                onPress = vm::press,
                onRelease = vm::release,
            )
            ControlButton(Icons.Filled.Check, "Finish", iconAngle, hasSnippets) { confirmFinish = true }
        }
    }
}

private const val PINCH_HINT = "Pinch to zoom"

/** On the preview: the zoom while pinching, or the hint that pinching zooms until it has been done once. */
@Composable
private fun ZoomLabel(text: String?, modifier: Modifier) {
    // Kept while fading out.
    var lastText by remember { mutableStateOf("") }
    if (text != null) lastText = text
    AnimatedVisibility(text != null, modifier, enter = fadeIn(), exit = fadeOut(tween(150))) {
        Row(
            Modifier.background(Color.Black.copy(alpha = 0.5f), CircleShape).padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (lastText == PINCH_HINT) Icon(Icons.Filled.Pinch, null, Modifier.size(18.dp), tint = Color.White)
            // Equally wide digits, so the label doesn't jitter.
            Text(lastText, color = Color.White, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
        }
    }
}

/** Opens the list of filters; while some are on, it shows their icons side by side, coloured. */
@Composable
private fun FilterButton(active: List<Filter>, enabled: Boolean, onChange: (List<Filter>) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { open = true },
            // Wider for a second icon, with the same space around them.
            modifier = if (active.size > 1) Modifier.width(68.dp) else Modifier,
            enabled = enabled,
        ) {
            if (active.isEmpty()) {
                Icon(Icons.Filled.PhotoFilter, "Filters")
            } else {
                val description = "Filters, on: " + active.joinToString { it.label }
                Row(
                    Modifier.semantics { contentDescription = description },
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    active.forEach {
                        Icon(it.icon, null, tint = if (enabled) MaterialTheme.colorScheme.primary else LocalContentColor.current)
                    }
                }
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            FilterItem("None", Icons.Filled.Block, active.isEmpty()) {
                open = false
                onChange(emptyList())
            }
            Filter.entries.forEach { filter ->
                // With two, their order changes the picture.
                val number = if (active.size > 1 && filter in active) active.indexOf(filter) + 1 else null
                FilterItem(filter.label, filter.icon, filter in active, number) {
                    open = false
                    onChange(Filter.afterTap(active, filter))
                }
            }
        }
    }
}

/** An active one has a coloured background; [number] is its place in the order, if that matters. */
@Composable
private fun FilterItem(label: String, icon: ImageVector, active: Boolean, number: Int? = null, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val color = if (active) scheme.onPrimary else scheme.onSurface
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(icon, null) },
        trailingIcon = number?.let { { Text("$it", style = MaterialTheme.typography.labelLarge) } },
        modifier = Modifier
            .background(if (active) scheme.primary else Color.Transparent)
            .semantics { selected = active },
        colors = MenuDefaults.itemColors(textColor = color, leadingIconColor = color, trailingIconColor = color),
        onClick = onClick,
    )
}

/** A picture to remember the filter by. */
private val Filter.icon: ImageVector
    get() = when (this) {
        Filter.VHS_GLITCH -> Icons.Filled.Voicemail // looks like the two reels of a cassette
        Filter.SUNBURN -> Icons.Filled.WbSunny
        Filter.TV_WALL -> Icons.Filled.LiveTv
        Filter.PHOTOCOPY -> Icons.Filled.Print
        Filter.PSYCHEDELIC -> Icons.Filled.Cyclone
        Filter.PIXEL -> Icons.Filled.VideogameAsset
        Filter.BLACK_AND_WHITE -> Icons.Filled.Contrast
        Filter.MIRROR -> Icons.Filled.Flip
        Filter.FISH_EYE -> Icons.Filled.Visibility
    }

/** Undo and Finish: small round buttons with a label; the icon turns with the phone. */
@Composable
private fun ControlButton(
    icon: ImageVector,
    label: String,
    iconAngle: Float,
    enabled: Boolean,
    onClick: () -> Unit,
) = ActionItem(
    icon,
    label,
    // As much space above as the label takes below, so the circle lines up with the record button.
    Modifier.padding(top = 22.dp),
    enabled,
    Modifier.rotate(iconAngle),
    size = 44.dp,
    onClick = onClick,
)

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
            .border(4.dp, MaterialTheme.colorScheme.onBackground, CircleShape)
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
    val background = MaterialTheme.colorScheme.background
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
                if (!isCurrent) drawRect(background, Offset(x - gap, 0f), Size(gap, size.height))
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
