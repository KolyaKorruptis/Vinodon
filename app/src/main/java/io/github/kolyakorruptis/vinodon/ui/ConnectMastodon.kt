package io.github.kolyakorruptis.vinodon.ui

import android.content.ActivityNotFoundException
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.kolyakorruptis.vinodon.mastodon.LoginFlow
import io.github.kolyakorruptis.vinodon.mastodon.LoginState
import kotlinx.coroutines.launch

/**
 * Server field + Connect. Connect opens the server's own login and permission page in a
 * browser tab; Vinodon never sees the password.
 */
@Composable
fun ConnectMastodon(login: LoginFlow, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by login.state.collectAsState()
    var server by rememberSaveable { mutableStateOf("") }
    val working = state == LoginState.Working || state is LoginState.OpenBrowser

    LaunchedEffect(state) {
        val s = state
        if (s is LoginState.OpenBrowser) {
            try {
                CustomTabsIntent.Builder().build().launchUrl(context, s.url)
                login.browserOpened()
            } catch (e: ActivityNotFoundException) {
                login.dismissError()
            }
        }
    }

    fun connect() {
        if (!working && server.isNotBlank()) scope.launch { login.start(server) }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        OutlinedTextField(
            value = server,
            onValueChange = {
                server = it
                login.dismissError()
            },
            label = { Text("Your Mastodon server") },
            placeholder = { Text("mastodon.social") },
            singleLine = true,
            enabled = !working,
            isError = state is LoginState.Failed,
            supportingText = (state as? LoginState.Failed)?.let { failed -> { Text(failed.message) } },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Go,
            ),
            keyboardActions = KeyboardActions(onGo = { connect() }),
            modifier = Modifier.fillMaxWidth(),
        )
        if (working) {
            CircularProgressIndicator(Modifier.size(40.dp))
        } else {
            Button(onClick = ::connect, enabled = server.isNotBlank()) { Text("Connect") }
        }
        Text(
            "You log in on your server's own page and allow Vinodon to upload videos and post for you.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
