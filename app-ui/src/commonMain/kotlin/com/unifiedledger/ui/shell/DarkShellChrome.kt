package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.UiStylePreset
import ui.feice.mochi.basic.MochiButtonStyle

private val AVATAR_SIZE = 38.dp
private val AVATAR_ICON_SIZE = 18.dp
internal val AVATAR_MARGIN = 16.dp
internal val BORDER_STROKE = 1.dp

internal const val QUIET_DOCK_QUICK_ENTRY_LABEL: String = "记一笔"

internal fun darkShellShowMineAvatar(
    detailActive: Boolean,
    accountActive: Boolean,
    annotationEditActive: Boolean,
    routeReplacementActive: Boolean,
    showLendingPositions: Boolean,
    showEntrySheet: Boolean,
    showSearch: Boolean,
    showRecycleBin: Boolean,
): Boolean =
    !detailActive &&
        !accountActive &&
        !annotationEditActive &&
        !routeReplacementActive &&
        !showLendingPositions &&
        !showEntrySheet &&
        !showSearch &&
        !showRecycleBin

@Composable
private fun chromeButtonStyle(): MochiButtonStyle =
    if (LocalUiStylePreset.current == UiStylePreset.NOTHING) {
        MochiButtonStyle.Outlined
    } else {
        MochiButtonStyle.Tonal
    }

@Composable
internal fun DarkMineAvatarButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    QuietGlassIconButton(
        onClick = onClick,
        contentDescription = DARK_MINE_LABEL,
        modifier = modifier,
        size = AVATAR_SIZE,
        fallbackStyle = chromeButtonStyle(),
    ) { tint ->
        Icon(
            imageVector = DarkShellIcons.Mine,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(AVATAR_ICON_SIZE),
        )
    }
}

/** Clean circular top-right quick-entry button paired beside [DarkMineAvatarButton]. */
@Composable
internal fun DarkQuickEntryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = QUIET_DOCK_QUICK_ENTRY_LABEL,
) {
    QuietGlassIconButton(
        onClick = onClick,
        contentDescription = contentDescription,
        modifier = modifier,
        prominent = true,
        size = AVATAR_SIZE,
        fallbackStyle = MochiButtonStyle.Filled,
    ) { tint ->
        Icon(
            imageVector = DarkShellIcons.Add,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(AVATAR_ICON_SIZE),
        )
    }
}

@Composable
internal fun DarkBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    QuietGlassIconButton(
        onClick = onClick,
        contentDescription = "返回",
        modifier = modifier,
        size = AVATAR_SIZE,
        fallbackStyle = chromeButtonStyle(),
    ) { tint ->
        Icon(
            imageVector = DarkShellIcons.Back,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(AVATAR_ICON_SIZE),
        )
    }
}
