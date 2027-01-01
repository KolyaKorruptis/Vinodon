package io.github.kolyakorruptis.vinodon.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.Cyclone
import androidx.compose.material.icons.filled.FilterVintage
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.SlowMotionVideo
import androidx.compose.material.icons.filled.VideogameAsset
import androidx.compose.material.icons.filled.Vignette
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Voicemail
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.kolyakorruptis.vinodon.Config
import io.github.kolyakorruptis.vinodon.filter.Filter
import kotlin.math.roundToInt

/**
 * All filters in a row that scrolls sideways, the active ones first, so that they're always in
 * sight. A tap turns a filter on or off. Fast Forward and Slow Motion are among them too: last while they're
 * off and in front of everything while one is on. Slow Motion needs a camera that can do [slowdowns]. Each tap makes them faster or slower, with one more triangle, and the
 * last one turns them off. They don't count as one of the two filters. Dimmed while recording, because the
 * filters belong to the whole snippet.
 */
@Composable
fun FilterStrip(
    active: List<Filter>,
    enabled: Boolean,
    iconAngle: Float,
    labels: Boolean,
    onChange: (List<Filter>) -> Unit,
    speed: Double,
    slowdowns: List<Int>,
    onSpeed: (Double) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberLazyListState()
    LazyRow(
        modifier.alpha(if (enabled) 1f else 0.4f),
        state,
        contentPadding = PaddingValues(horizontal = 4.dp),
    ) {
        fun speedItem(name: String, icon: ImageVector, steps: List<Double>) = item(key = name) {
            FilterItem(
                name, icon, speed in steps, null, enabled, iconAngle, labels, Modifier.animateItem(),
                activeColors = Triple(FastOrange, Color.Black, MaterialTheme.colorScheme.onBackground),
            ) {
                state.requestScrollToItem(0)
                onSpeed(Config.speedAfterTap(speed, steps))
            }
        }
        val fast = { speedItem("Fast Forward", fastForwardIcon(speed.roundToInt()), Config.FAST_FORWARD) }
        val slow = { speedItem("Slow Motion", Icons.Filled.SlowMotionVideo, slowdowns.map { 1.0 / it }) }
        if (speed > 1) fast()
        if (speed < 1) slow()
        items(active + (Filter.entries - active.toSet()), key = { it.id }) { filter ->
            // With two, their order changes the picture.
            val number = if (active.size > 1 && filter in active) active.indexOf(filter) + 1 else null
            FilterItem(filter.label, filter.icon, filter in active, number, enabled, iconAngle, labels, Modifier.animateItem()) {
                // Back to the start, where the active ones are; otherwise the list would stay at
                // the filter that was the first one in sight.
                state.requestScrollToItem(0)
                onChange(Filter.afterTap(active, filter))
            }
        }
        if (speed <= 1) fast()
        if (speed >= 1 && slowdowns.isNotEmpty()) slow()
    }
}

/**
 * An active one has a coloured circle; [number] is its place in the order, if that matters.
 * [activeColors] are those of the circle, the icon and the name.
 */
@Composable
private fun FilterItem(
    name: String,
    icon: ImageVector,
    active: Boolean,
    number: Int?,
    enabled: Boolean,
    iconAngle: Float,
    showName: Boolean,
    modifier: Modifier,
    activeColors: Triple<Color, Color, Color> =
        MaterialTheme.colorScheme.run { Triple(primary, onPrimary, primary) },
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val (activeCircle, activeIcon, activeName) = activeColors
    val circle by animateColorAsState(if (active) activeCircle else scheme.secondaryContainer, label = "filterCircle")
    val content by animateColorAsState(if (active) activeIcon else scheme.onSecondaryContainer, label = "filterIcon")
    Column(
        // Narrow enough that the last visible filter is cut off, which shows that there are more.
        modifier
            .width(68.dp)
            .clip(RoundedCornerShape(12.dp))
            .toggleable(active, enabled = enabled, role = Role.Checkbox) { onClick() }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            Box(Modifier.size(44.dp).background(circle, CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, if (showName) null else name, Modifier.rotate(iconAngle), tint = content)
            }
            if (number != null) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(18.dp)
                        .background(scheme.onBackground, CircleShape)
                        .border(1.5.dp, scheme.background, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text("$number", color = scheme.background, fontSize = 10.sp, lineHeight = 10.sp) }
            }
        }
        if (showName) {
            Spacer(Modifier.height(4.dp))
            Text(
                name,
                color = if (active) activeName else scheme.onBackground,
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp),
                textAlign = TextAlign.Center,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** As many triangles as the [speed], but at least two; narrower if there are more, so that they fit. */
private fun fastForwardIcon(speed: Int): ImageVector {
    val triangles = speed.coerceAtLeast(2)
    val width = when (triangles) {
        2 -> 8.5f
        3 -> 7.25f
        else -> 6.25f
    }
    val step = width + 0.5f
    val frame = 28f
    val start = (frame - (triangles - 1) * step - width) / 2
    return ImageVector.Builder("FastForward$triangles", frame.dp, 24.dp, frame, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            repeat(triangles) {
                moveTo(start + it * step, 6f)
                lineToRelative(width, 6f)
                lineToRelative(-width, 6f)
                close()
            }
        }
    }.build()
}

/** A picture to remember the filter by. */
private val Filter.icon: ImageVector
    get() = when (this) {
        Filter.VHS_GLITCH -> Icons.Filled.Voicemail // looks like the two reels of a cassette
        Filter.SUNBURN -> Icons.Filled.WbSunny
        Filter.TV_WALL -> Icons.Filled.LiveTv
        Filter.CUT_UP -> Icons.Filled.ContentCut
        Filter.KALEIDOSCOPE -> Icons.Filled.FilterVintage // a flower, like the patterns
        Filter.DISCO_BALL -> Icons.Filled.Language // a globe with a grid
        Filter.PHOTOCOPY -> Icons.Filled.Print
        Filter.PSYCHEDELIC -> Icons.Filled.Cyclone
        Filter.PIXEL -> Icons.Filled.VideogameAsset
        Filter.BLACK_AND_WHITE -> Icons.Filled.Contrast
        Filter.VIGNETTE -> Icons.Filled.Vignette
        Filter.MIRROR -> Icons.Filled.Flip
        Filter.FISH_EYE -> Icons.Filled.Visibility
    }
