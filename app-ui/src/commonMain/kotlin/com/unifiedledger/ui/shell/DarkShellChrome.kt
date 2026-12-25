package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.theme.DarkLedgerTheme
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiIconButton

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
private fun chromeCornerRadius(): Dp =
    if (LocalUiStylePreset.current == UiStylePreset.NOTHING) 10.dp else 19.dp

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
    val colors = DarkLedgerTheme.colors
    MochiIconButton(
        onClick = onClick,
        modifier = modifier,
        style = chromeButtonStyle(),
        size = AVATAR_SIZE,
        cornerRadius = chromeCornerRadius(),
    ) {
        Icon(
            imageVector = DarkShellIcons.Mine,
            contentDescription = DARK_MINE_LABEL,
            tint = colors.ink,
            modifier = Modifier.size(AVATAR_ICON_SIZE),
        )
    }
}

/** Clean circular top-right quick-entry button paired beside [DarkMineAvatarButton]. */
@Composable
internal fun DarkQuickEntryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    MochiIconButton(
        onClick = onClick,
        modifier = modifier,
        style = MochiButtonStyle.Filled,
        size = AVATAR_SIZE,
        cornerRadius = chromeCornerRadius(),
    ) {
        Icon(
            imageVector = DarkShellIcons.Add,
            contentDescription = QUIET_DOCK_QUICK_ENTRY_LABEL,
            tint = colors.accentOn,
            modifier = Modifier.size(AVATAR_ICON_SIZE),
        )
    }
}

@Composable
internal fun DarkBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    MochiIconButton(
        onClick = onClick,
        modifier = modifier,
        style = chromeButtonStyle(),
        size = AVATAR_SIZE,
        cornerRadius = chromeCornerRadius(),
    ) {
        Icon(
            imageVector = DarkShellIcons.Back,
            contentDescription = "返回",
            tint = colors.ink,
            modifier = Modifier.size(AVATAR_ICON_SIZE),
        )
    }
}
