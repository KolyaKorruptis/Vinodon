package io.github.kolyakorruptis.vinodon

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import io.github.kolyakorruptis.vinodon.ui.SettingsScreen
import io.github.kolyakorruptis.vinodon.ui.MusicScreen
import io.github.kolyakorruptis.vinodon.ui.OnboardingScreen
import io.github.kolyakorruptis.vinodon.ui.PlayerScreen
import io.github.kolyakorruptis.vinodon.ui.PostScreen
import io.github.kolyakorruptis.vinodon.ui.RecordScreen
import io.github.kolyakorruptis.vinodon.ui.StitchScreen
import io.github.kolyakorruptis.vinodon.ui.VideosScreen
import io.github.kolyakorruptis.vinodon.ui.VinodonTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val app get() = application as VinodonApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Also after Android killed the app while the login page was open.
        if (savedInstanceState == null) handleLoginRedirect(intent)
        setContent {
            val theme by app.settings.theme.collectAsState()
            val dark = when (theme) {
                ThemeChoice.SYSTEM -> isSystemInDarkTheme()
                ThemeChoice.LIGHT -> false
                ThemeChoice.DARK -> true
            }
            val onboardingDone by app.settings.onboardingDone.collectAsState()
            if (onboardingDone) {
                CameraPermissionGate(dark) { VinodonNavigation(app, dark) }
            } else {
                VinodonTheme(dark) { OnboardingScreen(app, onDone = app.settings::setOnboardingDone) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLoginRedirect(intent)
    }

    override fun onResume() {
        super.onResume()
        // Back from the login page without an answer (e.g. the tab was closed).
        app.login.abandoned()
    }

    private fun handleLoginRedirect(intent: Intent?) {
        val uri = intent?.data
        if (app.login.isRedirect(uri)) lifecycleScope.launch { app.login.complete(uri!!) }
    }
}

private sealed interface Screen {
    data object Record : Screen
    data object Stitch : Screen
    /** Keeps its scroll position while a video is open on top of it. */
    class Videos(val grid: LazyGridState = LazyGridState()) : Screen
    data class Player(val id: String) : Screen
    data object Settings : Screen
    data class Post(val id: String) : Screen
    data class Music(val id: String) : Screen
}

/** A tiny back stack; Record is always at the bottom. */
@Composable
private fun VinodonNavigation(app: VinodonApp, dark: Boolean) {
    var stack by remember { mutableStateOf(listOf<Screen>(Screen.Record)) }
    fun push(screen: Screen) { stack = stack + screen }
    fun pop() { stack = stack.dropLast(1) }
    fun home() {
        app.stitcher.reset()
        stack = listOf(Screen.Record)
    }
    fun videos() {
        app.stitcher.reset()
        stack = listOf(Screen.Record, Screen.Videos())
    }

    BackHandler(enabled = stack.size > 1) {
        if (stack.last() == Screen.Stitch) home() else pop()
    }

    VinodonTheme(dark) {
        when (val screen = stack.last()) {
            Screen.Record -> RecordScreen(
                onFinished = { push(Screen.Stitch) },
                onOpenVideos = { push(Screen.Videos()) },
                onOpenSettings = { push(Screen.Settings) },
            )
            Screen.Settings -> SettingsScreen(app, onHome = ::home, onBack = ::pop)
            Screen.Stitch -> StitchScreen(
                app.stitcher, app.library,
                onRecordNew = ::home,
                onOpenVideos = ::videos,
                onOpenSettings = { push(Screen.Settings) },
                onPost = { push(Screen.Post(it)) },
                onMusic = { push(Screen.Music(it)) },
            )
            is Screen.Music -> {
                val item = app.library.find(screen.id)
                if (item == null) pop() else MusicScreen(item, app.library, onHome = ::home, onBack = ::pop)
            }
            is Screen.Post -> {
                val item = app.library.find(screen.id)
                if (item == null) pop() else PostScreen(
                    item, app,
                    onHome = {
                        app.uploader.reset()
                        home()
                    },
                    onBack = {
                        app.uploader.reset()
                        pop()
                    },
                )
            }
            is Screen.Videos -> VideosScreen(app.library, screen.grid, onHome = ::home, onBack = ::pop, onOpen = { push(Screen.Player(it.id)) })
            is Screen.Player -> {
                val item = app.library.find(screen.id)
                if (item == null) {
                    pop()
                } else {
                    PlayerScreen(
                        item, app.library,
                        onHome = ::home,
                        onBack = ::pop,
                        onPost = { push(Screen.Post(item.id)) },
                        onMusic = { push(Screen.Music(item.id)) },
                    )
                }
            }
        }
    }
}

/** Asks for camera and microphone; the microphone is optional (videos are then silent). */
@Composable
private fun CameraPermissionGate(dark: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    fun cameraGranted() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    var granted by remember { mutableStateOf(cameraGranted()) }
    var asked by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = cameraGranted()
        asked = true
    }
    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
    }

    if (granted) {
        content()
    } else if (asked) VinodonTheme(dark) {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Vinodon needs the camera to record videos.", textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            Button(onClick = {
                launcher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
            }) { Text("Allow camera") }
        }
    }
}
