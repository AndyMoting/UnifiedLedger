package com.unifiedledger.ui.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.DrawerState
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.P503Tab
import com.unifiedledger.ui.components.hig.HigComposeFab
import com.unifiedledger.ui.components.hig.HigPendingAccessory
import com.unifiedledger.ui.components.hig.HigTransitionHost
import com.unifiedledger.ui.miuix.liquid.MiuixDock
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.BankCards
import top.yukonga.miuix.kmp.icon.extended.Home
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 抽屉打开时底层页面压暗到 90%，避免底层文字透出干扰菜单阅读。 */
private const val MIUIX_DRAWER_SCRIM_ALPHA = 0.90f

/** 悬浮圆钮离屏幕边的距离。 */
private val MIUIX_BUTTON_MARGIN = 12.dp

/** 顶部不透明页头在状态栏下方的高度（汉堡与「＋」都放在这一条里）。 */
private val MIUIX_SHELL_HEADER_HEIGHT = 56.dp

/** 首页记一笔圆钮（56）与底栏上沿的 12dp 间隙：内容视口提前让出这一段，保证末项不被圆钮遮挡。 */
private val MIUIX_HOME_ACTION_CLEARANCE = 68.dp
private val MIUIX_HOME_ACTION_BOTTOM_MARGIN = 12.dp

/** dock 高 64、离底 12，悬浮件再留 12 的间隙；主页面用它留出底部内容内边距。 */
internal val MIUIX_SHELL_BOTTOM_INSET = 88.dp

/**
 * 主页面内容的顶部留白：汉堡圆钮 44 高、离顶 8，再留 4 的间隙。静止时大标题在圆钮下方。
 * 新壳层的页头已经独立占位，这个常量仅保留给仍在使用旧留白的推入页。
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
 * Miuix 风格的外壳：顶部是独立、不透明的页头区域（状态栏 + 56dp，铺页面底色，汉堡与账户页「＋」
 * 放在状态栏下方），正文视口从页头下沿开始；底部是独立、不透明的底栏区域（铺页面底色 + dock +
 * 系统导航栏留白），正文在底栏上沿结束。页头与底栏都不再覆盖在正文上做玻璃采样，滚动到边界时整行
 * 自然被实底区域遮住，不再腰斩文字或产生透明糊斑。
 *
 * dock 常驻展开，滚动时不收起；推入的壳页面（设置、关于）打开时整块 chrome 一起隐藏。
 * 记一笔按钮和待核对条只在首页，停在 dock 上方的独立留白带里（内容视口提前让出），绝不遮挡末项。
 */
@Composable
internal fun MiuixShell(
    selectedTab: P503Tab?,
    onSelectTab: (P503Tab) -> Unit,
    onStartNewExpense: () -> Unit,
    shellPage: (@Composable () -> Unit)?,
    pendingReconciliationCount: Int?,
    onAddAccount: (() -> Unit)? = null,
    showDrawerButton: Boolean = true,
    drawerState: DrawerState?,
    drawerContent: (@Composable () -> Unit)?,
    content: @Composable () -> Unit,
) {
    val drawerScope = rememberCoroutineScope()
    val chromeVisible = shellPage == null
    val shellBody: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface)) {
            if (!chromeVisible) {
                content()
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    // 顶部不透明页头：状态栏 + 56dp，汉堡/＋ 放在状态栏下方。
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(MiuixTheme.colorScheme.surface)
                                .windowInsetsPadding(WindowInsets.statusBars)
                                .height(MIUIX_SHELL_HEADER_HEIGHT),
                    ) {
                        if (drawerState != null && showDrawerButton) {
                            MiuixFloatingButton(
                                icon = MiuixShellIcons.Menu,
                                description = "打开菜单",
                                onClick = { drawerScope.launch { drawerState.open() } },
                                backdrop = null,
                                modifier = Modifier.align(Alignment.CenterStart).padding(start = MIUIX_BUTTON_MARGIN),
                            )
                        }
                        if (miuixShowsAddAccount(selectedTab, onAddAccount)) {
                            MiuixFloatingButton(
                                icon = MiuixIcons.Add,
                                description = "新增账户",
                                onClick = { onAddAccount?.invoke() },
                                backdrop = null,
                                modifier = Modifier.align(Alignment.CenterEnd).padding(end = MIUIX_BUTTON_MARGIN),
                            )
                        }
                    }
                    val homeActions = selectedTab == P503Tab.HOME
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .clipToBounds(),
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (homeActions) {
                                            Modifier.padding(bottom = MIUIX_HOME_ACTION_CLEARANCE)
                                        } else {
                                            Modifier
                                        },
                                    ),
                        ) {
                            content()
                        }
                        if (homeActions) {
                            HigComposeFab(
                                onClick = onStartNewExpense,
                                bottomMargin = MIUIX_HOME_ACTION_BOTTOM_MARGIN,
                                modifier = Modifier.align(Alignment.BottomEnd),
                            )
                            pendingReconciliationCount?.let { count ->
                                if (count > 0) {
                                    HigPendingAccessory(
                                        count = count,
                                        bottomMargin = MIUIX_HOME_ACTION_BOTTOM_MARGIN,
                                        modifier = Modifier.align(Alignment.BottomStart),
                                    )
                                }
                            }
                        }
                    }
                    if (selectedTab != null) {
                        // 底栏区域用页面底色实底铺满，统一吃掉系统导航栏留白；dock 只保留圆角、细边和投影。
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .background(MiuixTheme.colorScheme.surface)
                                    .navigationBarsPadding(),
                        ) {
                            MiuixDock(
                                items = MIUIX_DOCK_ITEMS,
                                selectedIndex = miuixDockIndex(selectedTab),
                                onItemClick = { index -> onSelectTab(MIUIX_DOCK_TABS[index]) },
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
