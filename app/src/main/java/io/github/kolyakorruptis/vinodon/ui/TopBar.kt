package io.github.kolyakorruptis.vinodon.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * The bar at the top of every screen: the logo at the left, always in the same place, and [end] at
 * the right. Tapping the logo leads to the recording screen; there itself, [onHome] is null.
 */
@Composable
fun TopBar(onHome: (() -> Unit)?, end: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .height(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .then(if (onHome == null) Modifier else Modifier.clickable(onClickLabel = "Record", role = Role.Button, onClick = onHome))
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) { Wordmark(Modifier.height(34.dp)) }
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
            content = end,
        )
    }
}

/** [TopBar] with Videos and Settings at the right: on the recording screen and on its result. */
@Composable
fun MainTopBar(
    onHome: (() -> Unit)?,
    enabled: Boolean,
    onOpenVideos: () -> Unit,
    onOpenSettings: () -> Unit,
) =
    TopBar(onHome) {
        IconButton(onClick = onOpenVideos, enabled = enabled) { Icon(Icons.Filled.VideoLibrary, "Videos") }
        IconButton(onClick = onOpenSettings, enabled = enabled) { Icon(Icons.Filled.Settings, "Settings") }
    }

/** [TopBar] with "← title" at the right; arrow and title together are the back button. */
@Composable
fun BackTopBar(title: String, onHome: () -> Unit, onBack: () -> Unit) =
    TitleTopBar(title, Icons.AutoMirrored.Filled.ArrowBack, "Back", onHome, onBack)

/** [TopBar] with "✕ 3 selected" at the right, which ends the selection. */
@Composable
fun SelectionTopBar(count: Int, onHome: () -> Unit, onClear: () -> Unit) =
    TitleTopBar("$count selected", Icons.Filled.Close, "Clear selection", onHome, onClear)

@Composable
private fun TitleTopBar(
    title: String,
    icon: ImageVector,
    iconLabel: String,
    onHome: () -> Unit,
    onClick: () -> Unit,
) = TopBar(onHome) {
    Row(
        Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, iconLabel)
        Spacer(Modifier.width(8.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
