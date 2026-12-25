package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val DOCK_MIN_BOTTOM_MARGIN = 13.dp
internal val DOCK_HEIGHT = 62.dp

/** Bottom inset reserved for content beneath the floating dock (above the navigation bar inset). */
internal val DOCK_CONTENT_CLEARANCE = 92.dp

internal fun darkShellDockVisible(
    showMine: Boolean,
    showSearch: Boolean,
    showRecycleBin: Boolean,
    annotationEditActive: Boolean,
    routeReplacementActive: Boolean,
    showLendingPositions: Boolean,
    detailActive: Boolean,
    accountActive: Boolean,
): Boolean =
    !showMine &&
        !showSearch &&
        !showRecycleBin &&
        !annotationEditActive &&
        !routeReplacementActive &&
        !showLendingPositions &&
        !detailActive &&
        !accountActive

/**
 * Bottom-bar overlay retained as the shell's stable seam. The presentation now lives in
 * [QuietFloatingDock] (a floating liquid-glass Mochi dock with a standalone circular quick-entry
 * action), while this wrapper preserves the existing visibility helper and call-site signature.
 */
@Composable
internal fun DarkShellDockOverlay(
    visible: Boolean,
    selectedTab: DarkShellTab,
    bottomPadding: Dp,
    onSelectTab: (DarkShellTab) -> Unit,
    onAddClick: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenMine: () -> Unit = {},
    mineSelected: Boolean = false,
    onOpenSearch: (() -> Unit)? = null,
) {
    if (!visible) return
    QuietFloatingDock(
        selectedTab = selectedTab,
        onSelectTab = onSelectTab,
        onOpenQuickEntry = onAddClick,
        modifier = modifier,
        bottomPadding = bottomPadding,
        onOpenMine = onOpenMine,
        mineSelected = mineSelected,
        onOpenSearch = onOpenSearch,
    )
}
