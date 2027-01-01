package io.github.kolyakorruptis.vinodon.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.kolyakorruptis.vinodon.library.VideoItem
import io.github.kolyakorruptis.vinodon.library.VideoLibrary
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** All videos in a grid. Holding one starts a selection, to share or delete several at once. */
@Composable
fun VideosScreen(library: VideoLibrary, onHome: () -> Unit, onBack: () -> Unit, onOpen: (VideoItem) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()
    val videos by library.videos.collectAsState()
    var selectedIds by remember { mutableStateOf(emptySet<String>()) }
    val selected = videos.filter { it.id in selectedIds }
    val selecting = selected.isNotEmpty()
    var sharing by remember { mutableStateOf<Job?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun toggle(item: VideoItem) {
        if (sharing != null) return // The selection is being prepared.
        selectedIds = if (item.id in selectedIds) selectedIds - item.id else selectedIds + item.id
    }
    fun clear() {
        sharing?.cancel()
        selectedIds = emptySet()
    }
    BackHandler(enabled = selecting, onBack = ::clear)

    // The actions appear below the grid and may cover the video that was held.
    LaunchedEffect(selecting) {
        val id = selectedIds.firstOrNull() ?: return@LaunchedEffect
        withFrameNanos {} // The grid has its new height after this frame.
        val tile = grid.layoutInfo.visibleItemsInfo.find { it.key == id }
        if (tile == null) {
            grid.animateScrollToItem(videos.indexOfFirst { it.id == id }.coerceAtLeast(0))
        } else {
            val hidden = tile.offset.y + tile.size.height - grid.layoutInfo.viewportEndOffset
            if (hidden > 0) grid.animateScrollBy(hidden.toFloat())
        }
    }

    Scaffold(
        topBar = {
            if (selecting) SelectionTopBar(selected.size, onHome, ::clear) else BackTopBar("Videos", onHome, onBack)
        },
        bottomBar = {
            if (selecting) {
                Row(
                    Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                ) {
                    val idle = sharing == null
                    // Easy to find for those who held a video by accident.
                    ActionItem(Icons.Filled.Close, "Cancel", onClick = ::clear)
                    ActionItem(Icons.Filled.Share, if (idle) "Share" else "Preparing…", enabled = idle) {
                        sharing = scope.launch {
                            try {
                                shareVideos(context, selected)
                            } finally {
                                sharing = null
                            }
                        }
                    }
                    ActionItem(Icons.Filled.Delete, "Delete", enabled = idle) { confirmDelete = true }
                }
            }
        },
    ) { padding ->
        if (videos.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("No videos yet.\nRecord some snippets and tap Finish.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                state = grid,
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(videos, key = { it.id }) { item ->
                    VideoTile(
                        item,
                        selected = if (selecting) item.id in selectedIds else null,
                        onClick = { if (selecting) toggle(item) else onOpen(item) },
                        onHold = { toggle(item) },
                    )
                }
            }
        }
    }

    if (confirmDelete) {
        DeleteDialog(selected, library, onDismiss = { confirmDelete = false }, onDeleted = ::clear)
    }
}

/** [selected] is null while nothing is being selected. */
@Composable
private fun VideoTile(item: VideoItem, selected: Boolean?, onClick: () -> Unit, onHold: () -> Unit) {
    val thumb = rememberThumbnail(item.thumbnail)
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(onLongClickLabel = "Select", onLongClick = onHold, onClick = onClick)
            .then(if (selected == null) Modifier else Modifier.semantics { this.selected = selected }),
    ) {
        if (thumb != null) {
            Image(thumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        if (selected == true) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.3f))
                    .border(4.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp)),
            )
        }
        if (selected != null) {
            Icon(
                if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                contentDescription = null, // The tile itself says whether it is selected.
                tint = if (selected) MaterialTheme.colorScheme.primary else Color.White,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .background(if (selected) MaterialTheme.colorScheme.onPrimary else Color.Black.copy(alpha = 0.3f), CircleShape)
                    .size(24.dp),
            )
        }
        if (item.postUrl != null) {
            Icon(
                Icons.Filled.CloudDone,
                contentDescription = "Posted",
                tint = Color.White,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                    .padding(2.dp)
                    .size(16.dp),
            )
        }
        Text(
            formatDuration(item.durationMs),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(4.dp)
                .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp, vertical = 1.dp),
        )
    }
}
