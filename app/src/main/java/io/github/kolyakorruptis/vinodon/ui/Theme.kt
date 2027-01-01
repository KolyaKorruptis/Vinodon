package io.github.kolyakorruptis.vinodon.ui

import android.app.Activity
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** Record red, the one fixed colour; everything else follows Material You. */
val RecordRed = Color(0xFFE53935)

/** The snippet being recorded right now, in the progress bar. */
val RecordRedBright = Color(0xFFFF8A80)

/** Fast Forward while it is on: it isn't a filter, so it has its own colour. */
val FastOrange = Color(0xFFFF9800)

/** [FastOrange] for text on the background. */
@Composable
fun fastOrangeText() = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) FastOrange else Color(0xFFB84A00)

/** The dark theme's background; the launch screen has the same, see colors.xml. */
private val DarkGrey = Color(0xFF161616)

/** Theme, background and matching system bar icons. */
@Composable
fun VinodonTheme(dark: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val scheme = if (dark) {
        (if (dynamic) dynamicDarkColorScheme(context) else darkColorScheme())
            .copy(background = DarkGrey, surface = DarkGrey)
    } else {
        if (dynamic) dynamicLightColorScheme(context) else lightColorScheme()
    }
    val view = LocalView.current
    SideEffect {
        val window = (context as? Activity)?.window ?: return@SideEffect
        // Android would shade the area behind the navigation buttons.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = false
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(colorScheme = scheme) {
        Surface(color = MaterialTheme.colorScheme.background, content = content)
    }
}
