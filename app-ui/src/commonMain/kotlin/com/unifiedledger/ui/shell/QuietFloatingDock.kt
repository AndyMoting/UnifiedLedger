package com.unifiedledger.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiTabBar
import ui.feice.mochi.basic.MochiTabBarDefaults
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.effect.glass.LocalMochiBackdrop
import ui.feice.mochi.effect.glass.MochiGlassSurface

internal const val QUIET_DOCK_SEARCH_LABEL: String = "搜索"

private val QUIET_DOCK_HORIZONTAL_PADDING = 16.dp
private val QUIET_DOCK_ORB_SIZE = 56.dp
private val QUIET_DOCK_ACTION_ICON_SIZE = 22.dp

/**
 * Floating liquid-glass bottom navigation dock: a translucent three-tab capsule (`账本`, `资产`,
 * `洞察`) plus a standalone circular glass search orb, matching Cungen's floating-dock silhouette.
 *
 * Mochi automatically picks its liquid-glass or solid capsule presentation from the ambient theme
 * materials supplied by `QuietLedgerTheme`, so this dock never branches on appearance style. The
 * capsule's container color is left to Mochi's defaults so content scrolling behind the dock shows
 * through the glass; the vertical [bottomPadding] keeps it clear of the system navigation bar.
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
    val items =
        remember {
            persistentListOf(
                MochiTabItem(label = DarkShellTab.LEDGER.label, icon = DarkShellIcons.Ledger),
                MochiTabItem(label = DarkShellTab.ASSETS.label, icon = DarkShellIcons.Assets),
                MochiTabItem(label = DarkShellTab.INSIGHTS.label, icon = DarkShellIcons.Insights),
            )
        }
    val selectedIndex = DarkShellTab.entries.indexOf(selectedTab).coerceAtLeast(0)
    val tabColors =
        MochiTabBarDefaults.colors(
            selectedContent = colors.accent,
            content = colors.muted,
        )
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(
                    start = QUIET_DOCK_HORIZONTAL_PADDING,
                    end = QUIET_DOCK_HORIZONTAL_PADDING,
                    bottom = bottomPadding,
                ),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MochiTabBar(
            selectedIndex = selectedIndex,
            onSelect = { index -> DarkShellTab.entries.getOrNull(index)?.let(onSelectTab) },
            items = items,
            textOnly = false,
            modifier = Modifier.weight(1f),
            colors = tabColors,
            backdrop = LocalMochiBackdrop.current,
        )
        if (onOpenSearch != null) {
            QuietDockSearchOrb(onClick = onOpenSearch)
        }
    }
}

@Composable
private fun QuietDockSearchOrb(onClick: () -> Unit) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            Modifier
                .size(QUIET_DOCK_ORB_SIZE)
                .clip(CircleShape)
                .clickable(
                    role = Role.Button,
                    onClickLabel = QUIET_DOCK_SEARCH_LABEL,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        MochiGlassSurface(
            modifier = Modifier.fillMaxSize(),
            shape = CircleShape,
            backdrop = LocalMochiBackdrop.current,
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = QuietDockSearchIcon,
                    contentDescription = QUIET_DOCK_SEARCH_LABEL,
                    tint = colors.ink,
                    modifier = Modifier.size(QUIET_DOCK_ACTION_ICON_SIZE),
                )
            }
        }
    }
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
