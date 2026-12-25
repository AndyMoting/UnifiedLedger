package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.DarkLedgerTheme

private val AVATAR_SIZE = 36.dp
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
internal fun DarkMineAvatarButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            modifier
                .size(AVATAR_SIZE)
                .clip(CircleShape)
                .background(colors.surface2)
                .border(BORDER_STROKE, colors.line2, CircleShape)
                .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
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
    Box(
        modifier =
            modifier
                .size(AVATAR_SIZE)
                .clip(CircleShape)
                .background(colors.accent)
                .clickable(role = Role.Button, onClickLabel = QUIET_DOCK_QUICK_ENTRY_LABEL, onClick = onClick),
        contentAlignment = Alignment.Center,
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
    Box(
        modifier =
            modifier
                .size(AVATAR_SIZE)
                .clip(CircleShape)
                .background(colors.surface2)
                .border(BORDER_STROKE, colors.line2, CircleShape)
                .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = DarkShellIcons.Back,
            contentDescription = "返回",
            tint = colors.ink,
            modifier = Modifier.size(AVATAR_ICON_SIZE),
        )
    }
}
