package io.github.kolyakorruptis.vinodon.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AlternateEmail
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.kolyakorruptis.vinodon.VinodonApp
import io.github.kolyakorruptis.vinodon.library.VideoItem
import io.github.kolyakorruptis.vinodon.mastodon.InstanceLimits
import io.github.kolyakorruptis.vinodon.mastodon.Visibility
import io.github.kolyakorruptis.vinodon.mastodon.openPost
import io.github.kolyakorruptis.vinodon.upload.PostRequest
import io.github.kolyakorruptis.vinodon.upload.UploadState
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostScreen(item: VideoItem, app: VinodonApp, onHome: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val account by app.accounts.account.collectAsState()
    val status by app.uploader.status.collectAsState()
    // The upload state belongs to this video only if it was started for it.
    val state = if (status.videoId == item.id) status.state else UploadState.Idle

    val text = rememberTextFieldState()
    val altText = rememberTextFieldState()
    var cwOn by rememberSaveable { mutableStateOf(false) }
    val cw = rememberTextFieldState()
    var visibility by rememberSaveable { mutableStateOf(app.settings.lastVisibility) }
    var muted by rememberSaveable { mutableStateOf(false) }
    val idempotencyKey = rememberSaveable { UUID.randomUUID().toString() }

    val limits by produceState(InstanceLimits.DEFAULT, account) {
        account?.let { value = app.mastodon.instanceLimits(it.instance) }
    }
    val editable = state is UploadState.Idle || state is UploadState.Failed
    val length = text.text.length + (if (cwOn) cw.text.length else 0)
    val tooLong = length > limits.maxCharacters

    // Leaving loses what was typed, so ask first; not once it is being posted.
    val hasDraft = editable && listOf(text, altText, cw).any { it.text.isNotBlank() }
    var confirmLeave by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun leave(action: () -> Unit) {
        if (hasDraft) confirmLeave = action else action()
    }
    BackHandler { leave(onBack) }
    confirmLeave?.let { action ->
        AlertDialog(
            onDismissRequest = { confirmLeave = null },
            title = { Text("Discard this post?") },
            text = { Text("What you typed is lost. The video stays in Vinodon.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmLeave = null
                    action()
                }) { Text("Discard") }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = null }) { Text("Keep writing") } },
        )
    }

    Scaffold(
        topBar = {
            BackTopBar("Post to Mastodon", onHome = { leave(onHome) }, onBack = { leave(onBack) })
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val connected = account
            if (connected == null) {
                Text("Connect your Mastodon account to post.", style = MaterialTheme.typography.bodyLarge)
                ConnectMastodon(app.login, Modifier.fillMaxWidth())
                return@Column
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                val thumb = rememberThumbnail(item.thumbnail)
                Box(Modifier.size(88.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                    if (thumb != null) Image(thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.size(16.dp))
                Column {
                    Text(formatDuration(item.durationMs), style = MaterialTheme.typography.titleMedium)
                    Text("Posting as ${connected.handle}", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            ScrollingTextField(
                state = text,
                label = "Text",
                minLines = 3,
                maxLines = 8,
                enabled = editable,
                isError = tooLong,
                supportingText = {
                    Text("$length / ${limits.maxCharacters}", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End)
                },
                modifier = Modifier.fillMaxWidth(),
            )
            ScrollingTextField(
                state = altText,
                label = "Alt text",
                placeholder = "Describe the video for people who can't see it",
                minLines = 2,
                maxLines = 5,
                enabled = editable,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Content warning", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = cwOn, onCheckedChange = { cwOn = it }, enabled = editable)
            }
            if (cwOn) {
                ScrollingTextField(
                    state = cw,
                    label = "Warning text",
                    // Mastodon's content warning is a single line.
                    singleLine = true,
                    enabled = editable,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            VisibilityPicker(visibility, enabled = editable, onChange = { visibility = it })

            Text("Sound", style = MaterialTheme.typography.labelLarge)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !muted, onClick = { muted = false }, enabled = editable,
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                ) { Text("With sound") }
                SegmentedButton(
                    selected = muted, onClick = { muted = true }, enabled = editable,
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                ) { Text("Muted") }
            }
            Text(
                if (muted) "No sound. Mastodon plays it in a loop, like a GIF."
                else "Clip volume is aligned.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            when (val s = state) {
                is UploadState.Done -> PostedBox(s.url) {
                    openPost(context, s.url, s.needsLogin)
                }
                UploadState.Idle, is UploadState.Failed -> {
                    if (s is UploadState.Failed) {
                        Text(s.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                        s.detail?.let { detail ->
                            // Selectable, so it can be copied into a bug report.
                            SelectionContainer {
                                Text(
                                    detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    Button(
                        onClick = {
                            app.settings.lastVisibility = visibility
                            app.uploader.post(
                                item,
                                PostRequest(
                                    text.text.toString().trim(),
                                    altText.text.toString().trim(),
                                    cw.text.toString().trim().takeIf { cwOn && it.isNotEmpty() },
                                    visibility, muted, idempotencyKey,
                                ),
                            )
                        },
                        enabled = !tooLong,
                        modifier = Modifier.align(Alignment.End),
                    ) { Text(if (s is UploadState.Failed) "Try again" else "Post") }
                }
                else -> ProgressBox(s)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VisibilityPicker(selected: Visibility, enabled: Boolean, onChange: (Visibility) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { if (enabled) open = it }) {
        OutlinedTextField(
            value = selected.label,
            onValueChange = {},
            readOnly = true,
            enabled = enabled,
            label = { Text("Visibility") },
            leadingIcon = { Icon(visibilityIcon(selected), null) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            supportingText = { Text(selected.description) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, enabled),
        )
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Visibility.entries.forEach { v ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(v.label)
                            Text(v.description, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    leadingIcon = { Icon(visibilityIcon(v), null) },
                    onClick = {
                        onChange(v)
                        open = false
                    },
                )
            }
        }
    }
}

private fun visibilityIcon(v: Visibility) = when (v) {
    Visibility.PUBLIC -> Icons.Filled.Public
    Visibility.UNLISTED -> Icons.Filled.NightsStay
    Visibility.PRIVATE -> Icons.Filled.Lock
    Visibility.DIRECT -> Icons.Filled.AlternateEmail
}

@Composable
private fun ProgressBox(state: UploadState) {
    val (label, progress) = when (state) {
        is UploadState.Preparing -> "Preparing the video… ${(state.progress * 100).toInt()} %" to state.progress
        is UploadState.Uploading -> "Uploading… ${(state.progress * 100).toInt()} %" to state.progress
        UploadState.Processing -> "Your server is processing the video…" to null
        UploadState.Posting -> "Posting…" to null
        else -> "" to null
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        if (progress != null) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        Text("You can leave this screen; posting continues.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PostedBox(url: String, onOpen: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(12.dp))
        Text("Posted", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = onOpen) { Text("Open post") }
    }
}
