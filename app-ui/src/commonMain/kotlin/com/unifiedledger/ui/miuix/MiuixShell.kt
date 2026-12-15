package com.unifiedledger.ui.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DrawerState
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.P503Tab
import com.unifiedledger.ui.components.hig.HigComposeFab
import com.unifiedledger.ui.components.hig.HigPendingAccessory
import com.unifiedledger.ui.components.hig.HigTransitionHost
import com.unifiedledger.ui.miuix.liquid.MiuixDock
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.blur.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.BankCards
import top.yukonga.miuix.kmp.icon.extended.Home
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 抽屉打开时底层页面压暗到 90%，避免底层文字透出干扰菜单阅读。 */
private const val MIUIX_DRAWER_SCRIM_ALPHA = 0.90f

/** 悬浮圆钮离屏幕边的距离。 */
private val MIUIX_BUTTON_MARGIN = 12.dp
private val MIUIX_BUTTON_TOP_MARGIN = 8.dp

/** dock 高 64、离底 12，悬浮件再留 12 的间隙；主页面用它留出底部内容内边距。 */
internal val MIUIX_SHELL_BOTTOM_INSET = 88.dp

/**
 * 主页面内容的顶部留白：汉堡圆钮 44 高、离顶 8，再留 4 的间隙。静止时大标题在圆钮下方；
 * 滚动时内容从圆钮下面穿过，圆钮是玻璃的，图标仍可读。
 */
internal val MIUIX_SHELL_TOP_INSET = 56.dp

/** shell content 上方有悬浮「≡」时的顶部留白（与 MIUIX_SHELL_TOP_INSET 同源，避免两处漂移）。 */
internal val MIUIX_DRAWER_BUTTON_TOP_INSET = MIUIX_SHELL_TOP_INSET

/** 分组标题的左缩进（对齐 Miuix 的 `SmallTitle` 惯例）与卡片的内外侧留白、圆角。 */
internal val MIUIX_SECTION_INSET = 28.dp
internal val MIUIX_CARD_INSET = 12.dp
internal val MIUIX_CARD_RADIUS = 16.dp

private val MIUIX_DOCK_TABS = listOf(P503Tab.HOME, P503Tab.ACCOUNTS, P503Tab.ANALYSIS)

private val MIUIX_DOCK_ITEMS =
    listOf(
        NavigationItem("首页", MiuixIcons.Home),
        NavigationItem("账户", MiuixIcons.BankCards),
        NavigationItem("分析", MiuixShellIcons.Chart),
    )

/** dock 的选中下标；导入面（`null`）没有选中项，返回 -1。 */
internal fun miuixDockIndex(selectedTab: P503Tab?): Int = MIUIX_DOCK_TABS.indexOf(selectedTab)

/** 账户页的「＋」只在账户 Tab 且宿主接线时出现。 */
internal fun miuixShowsAddAccount(
    selectedTab: P503Tab?,
    onAddAccount: (() -> Unit)?,
): Boolean = selectedTab == P503Tab.ACCOUNTS && onAddAccount != null

/**
 * Miuix 风格的外壳：没有顶栏，内容整屏铺开并被录进玻璃采样层；上面浮着汉堡、账户页的「＋」和 dock。
 * dock 常驻展开，滚动时不收起；推入的壳页面（设置、关于）打开时三件悬浮件一起隐藏。
 * 记一笔按钮和待核对条只在首页，停在 dock 上方。
 */
@Composable
internal fun MiuixShell(
    selectedTab: P503Tab?,
    onSelectTab: (P503Tab) -> Unit,
    onStartNewExpense: () -> Unit,
    shellPage: (@Composable () -> Unit)?,
    pendingReconciliationCount: Int?,
    onAddAccount: (() -> Unit)? = null,
    drawerState: DrawerState?,
    drawerContent: (@Composable () -> Unit)?,
    content: @Composable () -> Unit,
) {
    val drawerScope = rememberCoroutineScope()
    val backdrop = rememberLayerBackdrop()
    val chromeVisible = shellPage == null
    val navigationBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val shellBody: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxSize()) {
            // 页面底色画在采样层里面：玻璃要采到真实底色，采样层里不能是透明。
            // 用 surface（浅色 #F7F7F7／深色黑）而不是 background（浅色纯白），卡片才有对比。
            Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface).layerBackdrop(backdrop)) {
                content()
            }
            if (chromeVisible) {
                if (drawerState != null) {
                    MiuixFloatingButton(
                        icon = MiuixShellIcons.Menu,
                        description = "打开菜单",
                        onClick = { drawerScope.launch { drawerState.open() } },
                        backdrop = backdrop,
                        modifier = Modifier.align(Alignment.TopStart).padding(start = MIUIX_BUTTON_MARGIN, top = MIUIX_BUTTON_TOP_MARGIN),
                    )
                }
                if (miuixShowsAddAccount(selectedTab, onAddAccount)) {
                    MiuixFloatingButton(
                        icon = MiuixIcons.Add,
                        description = "新增账户",
                        onClick = { onAddAccount?.invoke() },
                        backdrop = backdrop,
                        modifier = Modifier.align(Alignment.TopEnd).padding(end = MIUIX_BUTTON_MARGIN, top = MIUIX_BUTTON_TOP_MARGIN),
                    )
                }
                if (selectedTab != null) {
                    MiuixDock(
                        items = MIUIX_DOCK_ITEMS,
                        selectedIndex = miuixDockIndex(selectedTab),
                        onItemClick = { index -> onSelectTab(MIUIX_DOCK_TABS[index]) },
                        backdrop = backdrop,
                        // 设备支持运行时着色器（API 33+）时开玻璃，否则退回实色面（D-375 第 14 条）。
                        isBlurActive = isRuntimeShaderSupported(),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
                if (selectedTab == P503Tab.HOME) {
                    HigComposeFab(
                        onClick = onStartNewExpense,
                        bottomMargin = MIUIX_SHELL_BOTTOM_INSET + navigationBarBottom,
                        modifier = Modifier.align(Alignment.BottomEnd),
                    )
                    pendingReconciliationCount?.let { count ->
                        if (count > 0) {
                            HigPendingAccessory(
                                count = count,
                                bottomMargin = MIUIX_SHELL_BOTTOM_INSET + navigationBarBottom,
                                modifier = Modifier.align(Alignment.BottomStart),
                            )
                        }
                    }
                }
            }
        }
    }
    val shellSurface: @Composable () -> Unit = {
        HigTransitionHost(
            pushed = shellPage != null,
            parent = shellBody,
            page = shellPage ?: {},
        )
    }
    if (drawerState != null && drawerContent != null) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            // 关掉横向拖动打开：M3 默认在任何位置横滑都会拉出抽屉，在悬浮 dock 上左右滑就会误开。
            // 抽屉只从汉堡打开；关掉手势后 M3 的遮罩可点关闭，与「关闭菜单」行一致。
            gesturesEnabled = false,
            scrimColor = Color.Black.copy(alpha = MIUIX_DRAWER_SCRIM_ALPHA),
            drawerContent = drawerContent,
        ) {
            shellSurface()
        }
    } else {
        shellSurface()
    }
}
