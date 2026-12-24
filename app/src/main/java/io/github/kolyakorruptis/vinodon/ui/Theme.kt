package io.github.kolyakorruptis.vinodon.ui

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** Record red, the one fixed colour; everything else follows Material You. */
val RecordRed = Color(0xFFE53935)

@Composable
fun VinodonTheme(content: @Composable () -> Unit) {
    // Always dark: a camera screen looks best on black, and so does video.
    val scheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(LocalContext.current)
    } else {
        darkColorScheme()
    }
    MaterialTheme(colorScheme = scheme.copy(background = Color.Black, surface = Color.Black), content = content)
}
