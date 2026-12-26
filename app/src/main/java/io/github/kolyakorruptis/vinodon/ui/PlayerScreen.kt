package io.github.kolyakorruptis.vinodon.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import io.github.kolyakorruptis.vinodon.library.VideoItem
import io.github.kolyakorruptis.vinodon.library.VideoLibrary

@Composable
fun PlayerScreen(
    video: VideoItem,
    library: VideoLibrary,
    onHome: () -> Unit,
    onBack: () -> Unit,
    onPost: () -> Unit,
    onMusic: () -> Unit,
) {
    val context = LocalContext.current
    val item = library.current(video)
    val title = DateUtils.formatDateTime(
        context, item.createdAt,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL,
    )

    Scaffold(
        topBar = {
            BackTopBar(title, onHome, onBack)
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            LoopingVideo(item.video, item.sound, item.musicClip, Modifier.fillMaxWidth().aspectRatio(1f))
            VideoActions(
                info = formatDuration(item.durationMs) + if (item.postUrl != null) " · Posted" else "",
                item = item,
                library = library,
                onPost = onPost,
                onMusic = onMusic,
                onDeleted = onBack,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
    }
}
