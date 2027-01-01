package io.github.kolyakorruptis.vinodon.ui

import android.view.OrientationEventListener
import android.view.Surface
import androidx.activity.compose.BackHandler
import androidx.camera.compose.CameraXViewfinder
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.AndroidExternalSurface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pinch
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import io.github.kolyakorruptis.vinodon.RecordingLimit
import io.github.kolyakorruptis.vinodon.session.Snippet
import kotlin.math.roundToInt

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
    val filteredPreview by vm.camera.filteredPreview.collectAsState()
    val isRecording by vm.camera.isRecording.collectAsState()
    val currentMs by vm.camera.currentMs.collectAsState()
    val snippets by vm.session.snippets.collectAsState()
    val maxMs by vm.maxTotalMs.collectAsState()
    val diagnostics by vm.camera.diagnostics.collectAsState()

    val filters by vm.camera.filters.collectAsState()
    val speed by vm.speed.collectAsState()
    val slowdown by vm.camera.slowdown.collectAsState()
    val slowdowns by vm.camera.slowdowns.collectAsState()
    val showFilters by vm.showFilters.collectAsState()
    LaunchedEffect(lensFacing, filters.isNotEmpty(), slowdown) { vm.camera.bind(owner) }
    LaunchedEffect(Unit) { vm.finished.collect { onFinished() } }

    val review = remember { ReviewState() }
    val reviewing = review.isOpen && snippets.isNotEmpty() && !isRecording
    LaunchedEffect(snippets.isEmpty(), isRecording) { if (snippets.isEmpty() || isRecording) review.close() }
    BackHandler(enabled = reviewing, onBack = review::close)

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

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
    ) {
        // On short screens the filters go without their names, and if that isn't enough, the
        // preview gets smaller, so that the record button always fits.
        val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val spare = maxHeight - statusBar - TOP_BAR_HEIGHT - maxWidth - PROGRESS_HEIGHT - RECORD_ROW_HEIGHT
        val filterNames = spare >= STRIP_HEIGHT
        val stripMinimum = if (showFilters) STRIP_HEIGHT_NO_NAMES else 0.dp
        val previewSize = maxWidth - (stripMinimum - spare).coerceAtLeast(0.dp)
        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            MainTopBar(onHome = null, enabled = !isRecording, onOpenVideos = onOpenVideos, onOpenSettings = onOpenSettings)

            Box(
                Modifier
                    .size(previewSize)
                    .clipToBounds()
                    .background(Color.DarkGray)
            ) {
                val pinching = Modifier.fillMaxSize().pointerInput(Unit) {
                    detectTransformGestures { _, _, zoom, _ -> vm.pinch(zoom) }
                }
                surfaceRequest?.let { request ->
                    CameraXViewfinder(surfaceRequest = request, modifier = pinching, contentScale = ContentScale.Crop)
                }
                filteredPreview?.let { preview ->
                    AndroidExternalSurface(pinching) {
                        onSurface { surface, width, height ->
                            preview.setScreen(surface, width, height)
                            surface.onChanged { w, h -> preview.setScreen(this, w, h) }
                            surface.onDestroyed { preview.removeScreen(this) }
                        }
                    }
                }
                if (BuildConfig.DEBUG && diagnostics.isNotEmpty()) {
                    Text(
                        diagnostics,
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 64.dp),
                    )
                }
                val hasPinched by vm.hasPinched.collectAsState()
                val shownZoom by vm.shownZoom.collectAsState()
                ZoomLabel(
                    text = shownZoom?.let { "%.1f×".format(it) } ?: PINCH_HINT.takeIf { !hasPinched && !isRecording && !reviewing },
                    Modifier.align(Alignment.TopCenter).padding(12.dp),
                )
                if (reviewing) Review(review, snippets, Modifier.fillMaxSize())
                // These change the picture, so they sit on the picture; gone while recording.
                if (!isRecording && snippets.isNotEmpty()) {
                    PreviewButton(
                        if (reviewing) Icons.Filled.Close else Icons.Filled.PlayArrow,
                        if (reviewing) "Back to the camera" else "Play your snippets",
                        iconAngle,
                        Modifier.align(Alignment.BottomStart),
                    ) { if (reviewing) review.close() else review.open() }
                }
                if (!isRecording && !reviewing) {
                    PreviewButton(Icons.Filled.Cameraswitch, "Switch camera", iconAngle, Modifier.align(Alignment.BottomEnd), vm.camera::flip)
                }
                // On top of the preview, so it neither resizes it nor ends up in the video.
                if (isRecording) Box(Modifier.fillMaxSize().border(5.dp, RecordRed))
            }

            SnippetProgress(
                snippets = snippets,
                currentMs = if (isRecording) (currentMs / speed).toLong() else 0,
                maxMs = maxMs,
                speed = speed,
                playedMs = { if (reviewing) review.positionMs else null },
                onSnippetTap = { index -> if (!isRecording) review.open(startOfSnippet(snippets, index)) },
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
            )

            if (showFilters) {
                FilterStrip(
                    filters,
                    enabled = !isRecording,
                    iconAngle = iconAngle,
                    labels = filterNames,
                    // Only the camera shows what a filter does.
                    onChange = {
                        review.close()
                        vm.camera.setFilters(it)
                    },
                    speed = speed,
                    slowdowns = slowdowns,
                    onSpeed = {
                        review.close()
                        vm.setSpeed(it)
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
            }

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
                    onPress = {
                        review.close()
                        vm.press()
                    },
                    onRelease = vm::release,
                )
                ControlButton(Icons.Filled.Check, "Finish", iconAngle, hasSnippets) { confirmFinish = true }
            }
        }
    }
}

// About how much height the parts of the screen need.
private val TOP_BAR_HEIGHT = 56.dp
private val PROGRESS_HEIGHT = 36.dp
private val STRIP_HEIGHT = 104.dp
private val STRIP_HEIGHT_NO_NAMES = 64.dp
private val RECORD_ROW_HEIGHT = 112.dp

/** Where the snippet begins in the video, in ms: rounded up, so that nothing of the one before is seen. */
private fun startOfSnippet(snippets: List<Snippet>, index: Int): Long =
    if (index == 0) 0 else snippets.take(index).sumOf { (it.recordedMs * 1000 / it.speed).toLong() } / 1000 + 1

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

/** A see-through button in a corner of the preview. */
@Composable
private fun PreviewButton(icon: ImageVector, label: String, iconAngle: Float, modifier: Modifier, onClick: () -> Unit) {
    FilledIconButton(
        onClick = onClick,
        modifier = modifier.padding(12.dp).size(44.dp),
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = Color.Black.copy(alpha = 0.5f),
            contentColor = Color.White,
        ),
    ) { Icon(icon, label, Modifier.rotate(iconAngle)) }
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

/**
 * Recorded share of the maximum length: one segment per snippet, and the time next to it. Single
 * pictures in a row are columns with only a fine line between them. With
 * Fast Forward or Slow Motion, the [speed] is in front: the preview looks as always, but the bar
 * fills more slowly or faster.
 * While the snippets are played, a mark shows where in the video that is ([playedMs]).
 */
@Composable
private fun SnippetProgress(
    snippets: List<Snippet>,
    currentMs: Long,
    maxMs: Long,
    speed: Double,
    playedMs: () -> Long?,
    onSnippetTap: (Int) -> Unit,
    modifier: Modifier,
) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val background = MaterialTheme.colorScheme.background
    val usedMs = snippets.sumOf { it.durationMs } + currentMs
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (speed != 1.0) {
            val label = when (speed) {
                0.5 -> "½"
                0.25 -> "¼"
                else -> "${speed.roundToInt()}"
            }
            Text("$label×", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(12.dp))
        }
        val mark = MaterialTheme.colorScheme.onBackground
        val tappable by rememberUpdatedState(snippets)
        val onTap by rememberUpdatedState(onSnippetTap)
        Canvas(
            Modifier
                .weight(1f)
                .height(10.dp)
                .pointerInput(maxMs) {
                    detectTapGestures { tap ->
                        val tappedMs = tap.x / size.width * maxMs
                        var end = 0L
                        val index = tappable.indexOfFirst { end += it.durationMs; tappedMs < end }
                        if (index >= 0) onTap(index)
                    }
                }
                // Above and below the bar, and not cut off by its round ends.
                .drawWithContent {
                    drawContent()
                    val at = playedMs() ?: return@drawWithContent
                    val width = 4.dp.toPx()
                    val over = 4.dp.toPx()
                    val x = (size.width * at / maxMs - width / 2).coerceIn(0f, size.width - width)
                    val corner = CornerRadius(width / 2)
                    val edge = 2.dp.toPx()
                    drawRoundRect(
                        background, Offset(x - edge, -over - edge), Size(width + 2 * edge, size.height + 2 * (over + edge)), CornerRadius(width / 2 + edge),
                    )
                    drawRoundRect(mark, Offset(x, -over), Size(width, size.height + 2 * over), corner)
                }
                .clip(CircleShape)
        ) {
            drawRect(track)
            val pxPerMs = size.width / maxMs
            val gap = 2.dp.toPx()
            var endMs = 0L
            var x = 0f
            for ((index, ms) in (snippets.map { it.durationMs } + currentMs).withIndex()) {
                endMs += ms
                // On whole pixels, otherwise the fine lines get blurred and look unequal.
                val end = (endMs * pxPerMs).roundToInt().toFloat()
                val w = end - x
                if (w <= 0f) continue
                val isCurrent = index == snippets.size
                drawRect(
                    color = if (isCurrent) RecordRedBright else RecordRed,
                    topLeft = Offset(x, 0f),
                    size = Size(w, size.height),
                )
                x = end
                // The mark after a finished snippet, where the next one starts.
                if (isCurrent) continue
                val fine = snippets[index].isPicture && snippets.getOrNull(index + 1)?.isPicture != false
                val mark = if (!fine) gap else if (ms * pxPerMs >= 6f) 2f else 0f
                drawRect(background, Offset(x - mark, 0f), Size(mark, size.height))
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
