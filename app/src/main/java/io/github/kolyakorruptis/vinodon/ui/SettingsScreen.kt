package io.github.kolyakorruptis.vinodon.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.kolyakorruptis.vinodon.RecordingLimit
import io.github.kolyakorruptis.vinodon.ThemeChoice
import io.github.kolyakorruptis.vinodon.VinodonApp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(app: VinodonApp, onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(32.dp),
        ) {
            MaxLengthSetting(app)
            ThemeSetting(app)
            AccountSetting(app)
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.titleMedium)

@Composable
private fun MaxLengthSetting(app: VinodonApp) {
    val limit by app.settings.maxTotalMs.collectAsState()
    val stops = RecordingLimit.STOPS_MS
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Maximum video length", Modifier.weight(1f))
            Text(RecordingLimit.label(limit), style = MaterialTheme.typography.titleMedium)
        }
        Slider(
            value = RecordingLimit.indexOf(limit).toFloat(),
            onValueChange = { app.settings.setMaxTotalMs(stops[it.roundToInt()]) },
            valueRange = 0f..stops.lastIndex.toFloat(),
            steps = stops.size - 2,
            modifier = Modifier.semantics {
                contentDescription = "Maximum video length"
                stateDescription = RecordingLimit.label(limit)
            },
        )
        Text(
            "Recording finishes by itself at this length.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeSetting(app: VinodonApp) {
    val theme by app.settings.theme.collectAsState()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle("Theme")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ThemeChoice.entries.forEachIndexed { i, choice ->
                SegmentedButton(
                    selected = theme == choice,
                    onClick = { app.settings.setTheme(choice) },
                    shape = SegmentedButtonDefaults.itemShape(i, ThemeChoice.entries.size),
                ) { Text(choice.label) }
            }
        }
        Text(
            "The recording screen is always dark.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AccountSetting(app: VinodonApp) {
    val account by app.accounts.account.collectAsState()
    val scope = rememberCoroutineScope()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("Mastodon account")
        val connected = account
        if (connected != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(connected.displayName, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        connected.handle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = { scope.launch { app.login.logout() } }) { Text("Log out") }
            }
        } else {
            ConnectMastodon(app.login, Modifier.fillMaxWidth())
        }
    }
}
