package io.github.kolyakorruptis.vinodon.ui

import androidx.compose.foundation.Image
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import io.github.kolyakorruptis.vinodon.R

/** The logo with the name, readable on the theme's background. The theme is the app's own choice, so not values-night. */
@Composable
fun Wordmark(modifier: Modifier = Modifier) {
    val light = MaterialTheme.colorScheme.background.luminance() > 0.5f
    Image(painterResource(if (light) R.drawable.wordmark_light else R.drawable.wordmark), "Vinodon", modifier)
}
