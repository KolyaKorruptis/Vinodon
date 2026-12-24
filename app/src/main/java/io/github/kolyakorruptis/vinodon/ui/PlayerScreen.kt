package io.github.kolyakorruptis.vinodon.ui

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.kolyakorruptis.vinodon.library.VideoItem
import io.github.kolyakorruptis.vinodon.library.VideoLibrary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    item: VideoItem,
    library: VideoLibrary,
    onBack: () -> Unit,
    onOpenVideos: () -> Unit,
    onPost: () -> Unit,
) {
    val context = LocalContext.current
    val title = DateUtils.formatDateTime(
        context, item.createdAt,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL,
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            LoopingVideo(item.video, Modifier.fillMaxWidth().aspectRatio(1f))
            Text(
                formatDuration(item.durationMs) + if (item.postUrl != null) " · Posted" else "",
                Modifier.padding(16.dp),
            )
            Row(
                Modifier.fillMaxWidth().padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            ) {
                val posted = item.postUrl
                Button(onClick = onPost) { Text(if (posted == null) "Post to Mastodon" else "Post again") }
                if (posted != null) {
                    OutlinedButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(posted))) }) {
                        Text("Open post")
                    }
                }
            }
            VideoActions(
                item = item,
                library = library,
                onOpenVideos = onOpenVideos,
                onDeleted = onBack,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
        }
    }
}
