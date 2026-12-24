package io.github.kolyakorruptis.vinodon.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * A multi-line text field that grows from [minLines] up to [maxLines], then scrolls and shows a
 * thin scrollbar. With [singleLine] it is one line that scrolls sideways (no line breaks).
 */
@Composable
fun ScrollingTextField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    minLines: Int = 1,
    maxLines: Int = 5,
    enabled: Boolean = true,
    isError: Boolean = false,
    supportingText: (@Composable () -> Unit)? = null,
    singleLine: Boolean = false,
) {
    val scroll = rememberScrollState()
    val barColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    OutlinedTextField(
        state = state,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        lineLimits = if (singleLine) TextFieldLineLimits.SingleLine
            else TextFieldLineLimits.MultiLine(minHeightInLines = minLines, maxHeightInLines = maxLines),
        scrollState = scroll,
        enabled = enabled,
        isError = isError,
        supportingText = supportingText,
        modifier = if (singleLine) modifier else modifier.drawWithContent {
            drawContent()
            drawScrollbar(scroll, barColor)
        },
    )
}

/** Thumb on the right edge of the field's outline, sized to the visible share of the text. */
private fun androidx.compose.ui.graphics.drawscope.ContentDrawScope.drawScrollbar(scroll: ScrollState, color: Color) {
    if (scroll.maxValue <= 0 || scroll.maxValue == Int.MAX_VALUE) return
    val inset = 10.dp.toPx()
    val width = 3.dp.toPx()
    // The outline starts below the floating label; the supporting text sits below it.
    val top = 8.dp.toPx() + inset
    val trackHeight = scroll.viewportSize.toFloat() - 2 * inset
    if (trackHeight <= 0f) return
    val total = scroll.viewportSize + scroll.maxValue.toFloat()
    val thumb = (trackHeight * scroll.viewportSize / total).coerceAtLeast(16.dp.toPx())
    val y = top + (trackHeight - thumb) * scroll.value / scroll.maxValue
    drawRoundRect(
        color = color,
        topLeft = Offset(size.width - inset / 2 - width, y),
        size = Size(width, thumb),
        cornerRadius = CornerRadius(width / 2),
    )
}
