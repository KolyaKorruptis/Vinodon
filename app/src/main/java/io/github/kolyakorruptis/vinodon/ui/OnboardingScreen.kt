package io.github.kolyakorruptis.vinodon.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.kolyakorruptis.vinodon.R
import io.github.kolyakorruptis.vinodon.VinodonApp

private const val PAGES = 3

/** First start only: welcome, camera + microphone, connect Mastodon (skippable). */
@Composable
fun OnboardingScreen(app: VinodonApp, onDone: () -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val account by app.accounts.account.collectAsState()
    BackHandler(enabled = page > 0) { page-- }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 32.dp, vertical = 24.dp),
    ) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            when (page) {
                0 -> WelcomePage()
                1 -> PermissionsPage()
                else -> MastodonPage(app)
            }
        }
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            PageDots(page)
            Spacer(Modifier.weight(1f))
            when {
                page < PAGES - 1 -> Button(onClick = { page++ }) { Text("Next") }
                account != null -> Button(onClick = onDone) { Text("Start recording") }
                else -> TextButton(onClick = onDone) { Text("Skip for now") }
            }
        }
    }
}

@Composable
private fun WelcomePage() {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Image(painterResource(R.drawable.wordmark), "Vinodon", Modifier.height(96.dp))
        Spacer(Modifier.height(8.dp))
        Text(
            "Hold the red button to record, let go to pause.\nRecord as many snippets as you like.",
            style = MaterialTheme.typography.bodyLarge.copy(lineBreak = LineBreak.Heading), // lines of similar length
            textAlign = TextAlign.Center,
        )
        Text(
            "Vinodon puts them together into one square video, ready to post on Mastodon.",
            style = MaterialTheme.typography.bodyLarge.copy(lineBreak = LineBreak.Heading),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PermissionsPage() {
    val context = LocalContext.current
    fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    var camera by remember { mutableStateOf(granted(Manifest.permission.CAMERA)) }
    var microphone by remember { mutableStateOf(granted(Manifest.permission.RECORD_AUDIO)) }
    var asked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        camera = granted(Manifest.permission.CAMERA)
        microphone = granted(Manifest.permission.RECORD_AUDIO)
        asked = true
    }
    // Pick up changes made in Android's settings.
    LifecycleResumeEffect(Unit) {
        camera = granted(Manifest.permission.CAMERA)
        microphone = granted(Manifest.permission.RECORD_AUDIO)
        onPauseOrDispose { }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Camera and microphone", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Vinodon needs the camera to record. The microphone is optional: without it, your videos are silent.",
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PermissionRow("Camera", camera)
            PermissionRow("Microphone", microphone)
        }
        Spacer(Modifier.height(8.dp))
        if (!camera || !microphone) {
            FilledTonalButton(onClick = {
                launcher.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO))
            }) { Text("Allow") }
            // After a second "Don't allow", Android stops asking; only its settings can change it.
            if (asked) {
                TextButton(onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    )
                }) { Text("Open Android settings") }
            }
        }
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (granted) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Text(label + if (granted) ": allowed" else ": not allowed", style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun MastodonPage(app: VinodonApp) {
    val account by app.accounts.account.collectAsState()
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Post to Mastodon", style = MaterialTheme.typography.headlineSmall)
        val connected = account
        if (connected != null) {
            ConnectedAccount(connected.displayName, connected.handle)
        } else {
            Text(
                "Connect your account to post your videos. You can also do this later.",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            ConnectMastodon(app.login, Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun ConnectedAccount(displayName: String, handle: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(Icons.Filled.CheckCircle, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(4.dp))
        Text("Connected as", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(displayName, style = MaterialTheme.typography.titleLarge)
        Text(handle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PageDots(page: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(PAGES) { i ->
            Box(
                Modifier.size(8.dp).clip(CircleShape).background(
                    if (i == page) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                )
            )
        }
    }
}
