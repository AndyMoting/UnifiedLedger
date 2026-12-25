package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiTabBar
import ui.feice.mochi.basic.MochiTabBarAction
import ui.feice.mochi.basic.MochiTabBarDefaults
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.effect.glass.LocalMochiBackdrop

internal const val QUIET_DOCK_QUICK_ENTRY_LABEL: String = "记一笔"
internal const val QUIET_DOCK_SEARCH_LABEL: String = "搜索"

private val QUIET_DOCK_HORIZONTAL_PADDING = 16.dp
private val QUIET_DOCK_ACTION_ICON_SIZE = 22.dp
private const val QUIET_DOCK_MINE_INDEX = 3

/**
 * Floating liquid-glass bottom navigation dock built on Mochi's [MochiTabBar]. It renders the four
 * core destinations (`账本`, `资产`, `洞察`, `我的`) plus a standalone circular quick-entry `+`
 * action, and an optional circular search action when [onOpenSearch] is supplied.
 *
 * Mochi automatically picks its liquid-glass or solid capsule presentation from the ambient
 * [ui.feice.mochi.theme.MochiTheme.materials] supplied by the theme wrapper, so this dock never
 * branches on appearance style. The vertical [bottomPadding] keeps the capsule clear of the system
 * navigation bar while the [modifier] position is owned by the call site.
 */
@Composable
internal fun QuietFloatingDock(
    selectedTab: DarkShellTab,
    onSelectTab: (DarkShellTab) -> Unit,
    onOpenQuickEntry: () -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = DOCK_MIN_BOTTOM_MARGIN,
    onOpenMine: () -> Unit = {},
    mineSelected: Boolean = false,
    onOpenSearch: (() -> Unit)? = null,
) {
    val colors = DarkLedgerTheme.colors
    val items =
        remember {
            persistentListOf(
                MochiTabItem(label = DarkShellTab.LEDGER.label, icon = DarkShellIcons.Ledger),
                MochiTabItem(label = DarkShellTab.ASSETS.label, icon = DarkShellIcons.Assets),
                MochiTabItem(label = DarkShellTab.INSIGHTS.label, icon = DarkShellIcons.Insights),
                MochiTabItem(label = DARK_MINE_LABEL, icon = DarkShellIcons.Mine),
            )
        }
    val selectedIndex =
        if (mineSelected) {
            QUIET_DOCK_MINE_INDEX
        } else {
            DarkShellTab.entries.indexOf(selectedTab).coerceAtLeast(0)
        }
    val tabColors =
        MochiTabBarDefaults.colors(
            selectedContent = colors.accent,
            content = colors.muted,
            container = colors.surface.copy(alpha = 0.88f),
        )
    MochiTabBar(
        selectedIndex = selectedIndex,
        onSelect = { index ->
            when (index) {
                0 -> onSelectTab(DarkShellTab.LEDGER)
                1 -> onSelectTab(DarkShellTab.ASSETS)
                2 -> onSelectTab(DarkShellTab.INSIGHTS)
                QUIET_DOCK_MINE_INDEX -> onOpenMine()
                else -> Unit
            }
        },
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
        backdrop = LocalMochiBackdrop.current,
        leadingAction =
            onOpenSearch?.let { openSearch ->
                MochiTabBarAction(
                    onClick = openSearch,
                    contentDescription = QUIET_DOCK_SEARCH_LABEL,
                    icon = { tint ->
                        Icon(
                            imageVector = QuietDockSearchIcon,
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(QUIET_DOCK_ACTION_ICON_SIZE),
                        )
                    },
                )
            },
        trailingAction =
            MochiTabBarAction(
                onClick = onOpenQuickEntry,
                contentDescription = QUIET_DOCK_QUICK_ENTRY_LABEL,
                icon = { tint ->
                    Icon(
                        imageVector = DarkShellIcons.Add,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(QUIET_DOCK_ACTION_ICON_SIZE),
                    )
                },
            ),
    )
}

private val QuietDockSearchIcon: ImageVector by lazy {
    ImageVector
        .Builder(
            name = "QuietDock.Search",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            addPath(
                pathData = addPathNodes("M10.5 4.5a6 6 0 1 0 0 12a6 6 0 0 0 0-12ZM15 15l4.5 4.5"),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
}
