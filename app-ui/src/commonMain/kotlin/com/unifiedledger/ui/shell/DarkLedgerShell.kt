package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

enum class DarkShellTab(
    val label: String,
    val placeholderText: String,
) {
    LEDGER("账本", "账本（占位）"),
    ASSETS("资产", "资产（占位）"),
    MINE("我的", "我的（占位）"),
}

private val DOCK_MIN_BOTTOM_MARGIN = 13.dp
private val DOCK_HORIZONTAL_PADDING = 16.dp
private val DOCK_CONTROL_SPACING = 10.dp
private val DOCK_HEIGHT = 62.dp
private val DOCK_INNER_PADDING = 4.dp
private val DOCK_RADIUS = 19.dp
private val DOCK_ITEM_RADIUS = 13.dp
private val DOCK_ICON_SIZE = 20.dp
private val DOCK_ITEM_SPACING = 3.dp
private val FAB_SIZE = 58.dp
private val FAB_ICON_SIZE = 24.dp
private val BORDER_STROKE = 1.dp

@Composable
fun DarkLedgerShell(
    modifier: Modifier = Modifier,
    initialTab: DarkShellTab = DarkShellTab.LEDGER,
    onAddClick: () -> Unit = {},
    tabContent: @Composable (DarkShellTab) -> Unit = { tab -> DarkTabPlaceholder(tab) },
) {
    var selectedTab by rememberSaveable { mutableStateOf(initialTab) }
    DarkLedgerTheme {
        val colors = DarkLedgerTheme.colors
        val density = LocalDensity.current
        val navBarBottom = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
        val dockBottomPadding = maxOf(DOCK_MIN_BOTTOM_MARGIN, navBarBottom)
        val contentBottomClearance = dockBottomPadding + DOCK_HEIGHT + DOCK_MIN_BOTTOM_MARGIN

        Box(
            modifier =
                modifier
                    .fillMaxSize()
                    .background(colors.bg),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(bottom = contentBottomClearance),
            ) {
                tabContent(selectedTab)
            }

            DarkFloatingDockBar(
                selectedTab = selectedTab,
                onSelectTab = { selectedTab = it },
                onAddClick = onAddClick,
                bottomPadding = dockBottomPadding,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun DarkTabPlaceholder(tab: DarkShellTab) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = tab.placeholderText,
            color = colors.ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkFloatingDockBar(
    selectedTab: DarkShellTab,
    onSelectTab: (DarkShellTab) -> Unit,
    onAddClick: () -> Unit,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(
                    start = DOCK_HORIZONTAL_PADDING,
                    end = DOCK_HORIZONTAL_PADDING,
                    bottom = bottomPadding,
                ),
        horizontalArrangement = Arrangement.spacedBy(DOCK_CONTROL_SPACING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkCapsuleDock(
            selectedTab = selectedTab,
            onSelectTab = onSelectTab,
            modifier = Modifier.weight(1f),
        )
        DarkAddFab(onClick = onAddClick)
    }
}

@Composable
private fun DarkCapsuleDock(
    selectedTab: DarkShellTab,
    onSelectTab: (DarkShellTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val dockShape = RoundedCornerShape(DOCK_RADIUS)
    Row(
        modifier =
            modifier
                .height(DOCK_HEIGHT)
                .clip(dockShape)
                .background(colors.surface)
                .border(BORDER_STROKE, colors.line2, dockShape)
                .padding(DOCK_INNER_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkShellTab.entries.forEach { tab ->
            DarkDockTabItem(
                tab = tab,
                icon = tab.icon(),
                isSelected = tab == selectedTab,
                onClick = { onSelectTab(tab) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DarkDockTabItem(
    tab: DarkShellTab,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val itemShape = RoundedCornerShape(DOCK_ITEM_RADIUS)
    val contentColor = if (isSelected) colors.ink else colors.muted
    val backgroundColor = if (isSelected) colors.surface2 else Color.Transparent

    Column(
        modifier =
            modifier
                .fillMaxHeight()
                .clip(itemShape)
                .background(backgroundColor)
                .semantics { selected = isSelected }
                .clickable(role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(DOCK_ITEM_SPACING, Alignment.CenterVertically),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(DOCK_ICON_SIZE),
        )
        Text(
            text = tab.label,
            color = contentColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun DarkAddFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            modifier
                .size(FAB_SIZE)
                .clip(CircleShape)
                .background(colors.ink)
                .border(BORDER_STROKE, colors.ink, CircleShape)
                .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = DarkShellIcons.Add,
            contentDescription = "记一笔",
            tint = colors.bg,
            modifier = Modifier.size(FAB_ICON_SIZE),
        )
    }
}

private fun DarkShellTab.icon(): ImageVector =
    when (this) {
        DarkShellTab.LEDGER -> DarkShellIcons.Ledger
        DarkShellTab.ASSETS -> DarkShellIcons.Assets
        DarkShellTab.MINE -> DarkShellIcons.Mine
    }
