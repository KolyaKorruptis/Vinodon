package io.github.kolyakorruptis.vinodon.ui

import android.text.format.DateUtils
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
fun PlayerScreen(item: VideoItem, library: VideoLibrary, onBack: () -> Unit, onOpenVideos: () -> Unit) {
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
            Text(formatDuration(item.durationMs), Modifier.padding(16.dp))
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
