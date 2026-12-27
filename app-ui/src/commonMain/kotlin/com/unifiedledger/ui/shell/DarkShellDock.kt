package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val DOCK_MIN_BOTTOM_MARGIN = 13.dp
internal val DOCK_HEIGHT = 64.dp

/** Bottom inset reserved for content beneath the floating dock (above the navigation bar inset). */
internal val DOCK_CONTENT_CLEARANCE = 92.dp
internal val LocalDockClearance = staticCompositionLocalOf { 112.dp }

/** Bottom margin of the floating dock above the navigation bar inset. */
internal fun quietDockBottomPadding(navBarBottom: Dp): Dp = maxOf(DOCK_MIN_BOTTOM_MARGIN, navBarBottom)

/**
 * Bottom content padding every tab list uses so its last item scrolls completely clear of the
 * floating dock, including when the navigation bar inset is larger than the minimum margin.
 */
internal fun quietContentBottomClearance(navBarBottom: Dp): Dp = quietDockBottomPadding(navBarBottom) + maxOf(DOCK_CONTENT_CLEARANCE, DOCK_HEIGHT + DOCK_MIN_BOTTOM_MARGIN)

/**
 * Effective bottom clearance for tab lists and banners: clears whichever bottom inset is taller,
 * the IME (whose bottom inset already includes the navigation bar) or the floating dock plus the
 * navigation bar. Uses `maxOf` instead of stacking so `navBarBottom` is never applied twice while
 * the keyboard is open.
 */
internal fun quietEffectiveContentBottomClearance(
    imeBottom: Dp,
    contentBottomClearance: Dp,
): Dp = maxOf(imeBottom.coerceAtLeast(0.dp), contentBottomClearance.coerceAtLeast(0.dp))

/** True when the soft keyboard occupies bottom inset space and the floating dock yields to it. */
internal fun quietImeVisible(imeBottom: Dp): Boolean = imeBottom > 0.dp

internal fun darkShellDockVisible(
    showMine: Boolean,
    showSearch: Boolean,
    showRecycleBin: Boolean,
    annotationEditActive: Boolean,
    routeReplacementActive: Boolean,
    showLendingPositions: Boolean,
    detailActive: Boolean,
    accountActive: Boolean,
    imeVisible: Boolean = false,
): Boolean =
    !imeVisible &&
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
 * [QuietFloatingDock] (a floating liquid-glass Mochi dock with four core tabs and a standalone
 * circular search orb), while this wrapper preserves the existing visibility helper and
 * call-site signature.
 */
@Composable
internal fun DarkShellDockOverlay(
    visible: Boolean,
    selectedTab: DarkShellTab,
    bottomPadding: Dp,
    onSelectTab: (DarkShellTab) -> Unit,
    modifier: Modifier = Modifier,
    onOpenSearch: (() -> Unit)? = null,
) {
    if (!visible) return
    QuietFloatingDock(
        selectedTab = selectedTab,
        onSelectTab = onSelectTab,
        modifier = modifier,
        bottomPadding = bottomPadding,
        onOpenSearch = onOpenSearch,
    )
}
