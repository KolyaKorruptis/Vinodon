package io.github.kolyakorruptis.vinodon.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.kolyakorruptis.vinodon.library.VideoLibrary
import io.github.kolyakorruptis.vinodon.stitch.StitchState
import io.github.kolyakorruptis.vinodon.stitch.Stitcher

/** Shows the stitching progress, then the finished video. */
@Composable
fun StitchScreen(
    stitcher: Stitcher,
    library: VideoLibrary,
    onRecordNew: () -> Unit,
    onOpenVideos: () -> Unit,
    onPost: (String) -> Unit,
) {
    val state by stitcher.state.collectAsState()

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(56.dp))
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            when (val s = state) {
                is StitchState.Done -> LoopingVideo(s.item.video, Modifier.fillMaxSize())
                is StitchState.Running -> CircularProgressIndicator(
                    progress = { s.progress },
                    modifier = Modifier.size(72.dp),
                )
                else -> Unit
            }
        }

        Column(
            Modifier.fillMaxWidth().weight(1f).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (val s = state) {
                is StitchState.Running -> Text(
                    "Putting your video together… ${(s.progress * 100).toInt()} %",
                    style = MaterialTheme.typography.bodyLarge,
                )
                is StitchState.Done -> {
                    Text(
                        "Saved to Videos · ${formatDuration(s.item.durationMs)}",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = { onPost(s.item.id) }) { Text("Post to Mastodon") }
                        OutlinedButton(onClick = onRecordNew) { Text("Record new") }
                    }
                    VideoActions(
                        item = s.item,
                        library = library,
                        onOpenVideos = onOpenVideos,
                        onDeleted = onRecordNew,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                is StitchState.Failed -> {
                    Text(
                        "Couldn't put the video together.\nYour snippets are still there.",
                        textAlign = TextAlign.Center,
                    )
                    Text(s.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = onRecordNew) { Text("Back to recording") }
                }
                StitchState.Idle -> Button(onClick = onRecordNew) { Text("Back to recording") }
            }
        }
    }
}
