package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.LocalFeedbackPolicy
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiTabBar
import ui.feice.mochi.basic.MochiTabBarAction
import ui.feice.mochi.basic.MochiTabBarDefaults
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.effect.glass.LocalMochiBackdrop
import ui.feice.mochi.theme.MochiGlass
import ui.feice.mochi.theme.MochiGlassStyle

internal const val QUIET_DOCK_SEARCH_LABEL: String = "搜索"

private val QUIET_DOCK_HORIZONTAL_PADDING = 16.dp
private val QUIET_DOCK_ACTION_ICON_SIZE = 22.dp

/**
 * Floating liquid-glass bottom navigation dock: a translucent three-tab capsule (`账本`, `资产`,
 * `洞察`) plus Mochi's built-in circular `trailingAction` search orb on the exact same horizontal
 * axis and glass surface, matching Cungen's floating-dock silhouette.
 */
@Composable
internal fun QuietFloatingDock(
    selectedTab: DarkShellTab,
    onSelectTab: (DarkShellTab) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = DOCK_MIN_BOTTOM_MARGIN,
    onOpenSearch: (() -> Unit)? = null,
) {
    val colors = DarkLedgerTheme.colors
    val darkTheme = colors.bg.luminance() < 0.5f
    val dockMaterial =
        MochiGlass(
            style = MochiGlassStyle.Regular,
            tint = Color.White.copy(alpha = if (darkTheme) 0.07f else 0.14f),
        )
    val ledgerIcon = DarkShellIcons.Ledger
    val assetsIcon = DarkShellIcons.Assets
    val insightsIcon = DarkShellIcons.Insights
    val searchIcon = DarkShellIcons.Search
    val items =
        remember(ledgerIcon, assetsIcon, insightsIcon) {
            persistentListOf(
                MochiTabItem(label = DarkShellTab.LEDGER.label, icon = ledgerIcon),
                MochiTabItem(label = DarkShellTab.ASSETS.label, icon = assetsIcon),
                MochiTabItem(label = DarkShellTab.INSIGHTS.label, icon = insightsIcon),
            )
        }
    val selectedIndex = DarkShellTab.entries.indexOf(selectedTab).coerceAtLeast(0)
    val hapticProfile = quietMochiHapticProfile(LocalFeedbackPolicy.current.hapticsEnabled)
    val tabBehavior = remember(hapticProfile) { MochiTabBarDefaults.behavior(hapticProfile = hapticProfile) }
    val tabColors =
        MochiTabBarDefaults.colors(
            selectedContent = colors.accentText,
            content = colors.ink2,
        )
    val searchAction =
        onOpenSearch?.let { openSearch ->
            MochiTabBarAction(
                onClick = openSearch,
                contentDescription = QUIET_DOCK_SEARCH_LABEL,
                icon = { tint ->
                    Icon(
                        imageVector = searchIcon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(QUIET_DOCK_ACTION_ICON_SIZE),
                    )
                },
            )
        }
    MochiTabBar(
        selectedIndex = selectedIndex,
        onSelect = { index -> DarkShellTab.entries.getOrNull(index)?.let(onSelectTab) },
        items = items,
        textOnly = false,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(
                    start = QUIET_DOCK_HORIZONTAL_PADDING,
                    end = QUIET_DOCK_HORIZONTAL_PADDING,
                    bottom = bottomPadding,
                ),
        colors = tabColors,
        behavior = tabBehavior,
        material = dockMaterial,
        windowInsets = WindowInsets(0, 0, 0, 0),
        backdrop = LocalMochiBackdrop.current,
        trailingAction = searchAction,
    )
}
