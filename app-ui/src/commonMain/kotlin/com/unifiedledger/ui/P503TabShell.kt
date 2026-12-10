package com.unifiedledger.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.SummarizeLedgerActivity
import com.unifiedledger.ui.components.hig.HigComposeFab
import com.unifiedledger.ui.components.hig.HigPendingAccessory
import com.unifiedledger.ui.components.hig.HigTabBar
import com.unifiedledger.ui.components.hig.HigTabBarForm
import com.unifiedledger.ui.components.hig.HigTopBar
import com.unifiedledger.ui.components.hig.HigTransitionHost
import com.unifiedledger.ui.components.hig.higTabBarForm
import com.unifiedledger.ui.hig.screens.HigAnalysisScreen
import com.unifiedledger.ui.theme.HigMotion
import com.unifiedledger.ui.theme.LocalUiDesignFamily
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.UiDesignFamily
import com.unifiedledger.ui.theme.glass.GlassBackdropSource
import com.unifiedledger.ui.theme.glass.HigGlassBackdrop
import com.unifiedledger.ui.theme.glass.HigGlassBackdropProvider
import com.unifiedledger.ui.theme.glass.HigGlassLayer
import com.unifiedledger.ui.theme.glass.rememberGlassBackdrop
import com.unifiedledger.ui.theme.glass.rememberHigGlassBackdrop
import kotlinx.coroutines.launch

/**
 * P8-00 shell (D-301; spec sections 1.1/2.1/3): the overview scaffold whose bottom bar is the
 * canvas's capsule dock with THREE tab items (HOME/ACCOUNTS/ANALYSIS — the D-146 fourth IMPORT
 * tab left the bottom bar; the import surface is the state-internal
 * [P503AppState.OverviewEmpty.importSurface] route) plus the independent circular record-plus
 * button to the right of the dock. The plus button shares the dock color family (dock fill +
 * stroke outline, white cross) and never upgrades to the accent color — the blend with the dock
 * is the frozen deliberate choice that covers the iCost blue-plus scheme. Selection lives in the
 * shared reducer state ([P503AppState.OverviewEmpty.selectedTab]); [selectedTab] is `null` while
 * the import surface renders (no bottom-bar item claims selection). P7-02.D E-2: when the host
 * passes [onSaveAndRecordAgain] (HOME tab with a retained determinate-success intent) a "record
 * again" button joins the row. P8-00: the optional [drawerState]/[drawerContent] pair wraps the
 * scaffold in the left ☰ drawer (spec section 2.5) and the optional [topBar] slot hosts the
 * screen header (the ☰ affordance and the HOME ledger picker).
 */
@Composable
fun P503TabShell(
    selectedTab: P503Tab?,
    onSelectTab: (P503Tab) -> Unit,
    onStartNewExpense: () -> Unit,
    onSaveAndRecordAgain: (() -> Unit)? = null,
    topBar: (@Composable () -> Unit)? = null,
    drawerState: DrawerState? = null,
    drawerContent: (@Composable () -> Unit)? = null,
    // D-S2-1 (D-374 section 3.2): the HIG shell's own route intents and slots, added as optional
    // parameters with defaults so the P8 call site — every existing construction, including the tests —
    // keeps compiling unchanged. They sit BEFORE [content] so the existing trailing-lambda call form
    // still binds to [content].
    //
    // [onOpenSettings] / [onOpenAbout] are the host's drawer route intents: the drawer is the host's
    // composition ([drawerContent]), so these two are what that composition's 设置/关于 rows dispatch.
    // They are declared on the shell because D-S2-1 makes the shell the one place a host wires the HIG
    // chrome; the HIG branch below never reads them itself (the drawer it hosts is the host's content).
    onOpenSettings: (() -> Unit)? = null,
    onOpenAbout: (() -> Unit)? = null,
    // D-S2-1/D-S2-3: the pushed shell page's slot. Non-null renders it through `HigTransitionHost`
    // above the shell, so the page owns the whole surface; `null` is the plain shell.
    shellPage: (@Composable () -> Unit)? = null,
    // D-S2-9: the count the bottom accessory states. `null` and `0` both render no accessory; the real
    // count comes from the reconciliation queue's read surface (S3), so this slice passes nothing.
    pendingReconciliationCount: Int? = null,
    // D-S3-3-3 (spec §10.2 item 1): the ACCOUNTS toolbar's trailing ＋, wired by the host to the existing
    // `OpenAccountCreateDialog` event. Additive with a `null` default, so every P8 composition and every
    // existing call site keeps compiling and renders no ＋; the HIG branch hands it to `HigTopBar` on the
    // accounts tab only (higShellAddAccountAction).
    onAddAccount: (() -> Unit)? = null,
    // D-S3-2-6 (spec §10.1 item 1 / §9.2): whether the CONTENT slot keeps the shell's own chrome
    // avoidance. `true` (the default, and every P8 composition) reserves 54 at the top and
    // `contentBottomInset` + the navigation-bar inset at the bottom exactly as before. The HOME tab
    // passes `false` so its list scrolls THROUGH the toolbar and the Tab bar and can be sampled by the
    // glass layer; the screen then carries those two paddings itself.
    contentChromeInset: Boolean = true,
    content: @Composable () -> Unit,
) {
    // D-S2-1 (spec §3.2): the shell dispatches on the design family INSIDE itself and keeps its
    // signature and its call site. The P8 branch below is the untouched body — the guard only wraps it,
    // so every P8 pixel, size, shape and motion is byte-identical (D-S2-2); the HIG branch renders
    // `HigShell`, which is the new material. A guard (instead of an if/else around the body) is what
    // keeps the P8 body's bytes, indentation and reviewability intact.
    if (LocalUiDesignFamily.current == UiDesignFamily.HIG) {
        // F1 (spec §7.3/§7.4; D-S2-7): the backdrop handle is created HERE and published for the WHOLE
        // shell body. The toolbar and the Tab bar are SIBLINGS of the content they sample, so a handle
        // published only inside the content (the S1/S2 shape) never reached them: both mounts read the
        // inert handle and painted the flat token face, i.e. neither of S2's two glass mounts was ever
        // real glass. The provider is above the body, the sampling layer stays around the content slot.
        val higBackdrop = rememberHigGlassBackdrop()
        HigGlassBackdropProvider(backdrop = higBackdrop) {
            HigShell(
                selectedTab = selectedTab,
                onSelectTab = onSelectTab,
                onStartNewExpense = onStartNewExpense,
                shellPage = shellPage,
                pendingReconciliationCount = pendingReconciliationCount,
                onAddAccount = onAddAccount,
                contentChromeInset = contentChromeInset,
                drawerState = drawerState,
                drawerContent = drawerContent,
                backdrop = higBackdrop,
                content = content,
            )
        }
        return
    }
    val glassBackdrop = rememberGlassBackdrop()
    val palette = LocalUiTokens.current
    val scaffold: @Composable () -> Unit = {
        Scaffold(
            containerColor = palette.page,
            topBar = { topBar?.invoke() },
            bottomBar = {
                Row(
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // P8-00 b4e (OBS-P8-DOCK-GHOST-01): the dock paints the frozen dock/stroke
                    // tokens instead of sampling the glass backdrop. The backdrop layer is
                    // registered by GlassBackdropSource around the page CONTENT, yet the dock's
                    // sampling reproduced its own label row as a soft ghost strip at both font
                    // scales (runs 42796718536 and 42798902158, ~1 px + ~35 px light bands exactly
                    // at the label baseline). The dock sits over a flat page region, so the blur
                    // contributed nothing but that ghost; this is the F-Q2 fallback shape, which
                    // already carried the identical token fill, border and shadow parity.
                    Surface(
                        color = palette.dock,
                        border = BorderStroke(1.dp, palette.stroke),
                        shadowElevation = 6.dp,
                        shape = RoundedCornerShape(palette.dockRadius),
                        modifier = Modifier.weight(1f),
                    ) {
                        // P8-00 b4d (V-8): Material3's NavigationBar pins a fixed 80 dp container,
                        // so at 1.3x font scale the glyph and its label were squeezed into the same
                        // band and overlapped (run 42711693486). The dock is therefore a plain row
                        // of minimum-height items: it keeps the glyph-above-label shape but grows
                        // with the scaled text instead of clipping it.
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            P8TabItem(selectedTab, P503Tab.HOME, "首", "首页", onSelectTab)
                            P8TabItem(selectedTab, P503Tab.ACCOUNTS, "账", "账户", onSelectTab)
                            P8TabItem(selectedTab, P503Tab.ANALYSIS, "析", "分析", onSelectTab)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    // The independent record-plus: dock fill + stroke, white cross; never the accent
                    // color (spec section 3 — the deliberate blend with the dock covers the iCost
                    // blue-plus scheme). F-Q2 fix round: the capsule beside this button consumes the
                    // same dock/stroke tokens (the stroke on both render paths, the dock fill on the
                    // glass-fallback path), so the family blend holds token-wise on either path.
                    Surface(
                        onClick = onStartNewExpense,
                        shape = RoundedCornerShape(percent = 50),
                        color = palette.dock,
                        border = BorderStroke(1.dp, palette.stroke),
                        shadowElevation = 4.dp,
                        modifier =
                            Modifier
                                .size(56.dp)
                                .semantics { contentDescription = "新增支出" },
                    ) {
                        Box(Modifier.fillMaxSize()) {
                            Canvas(Modifier.size(20.dp).align(Alignment.Center)) {
                                val stroke = 2.dp.toPx()
                                val half = size.minDimension / 2
                                drawLine(
                                    color = palette.onSurface,
                                    start = Offset(half, stroke),
                                    end = Offset(half, size.height - stroke),
                                    strokeWidth = stroke,
                                    cap = StrokeCap.Round,
                                )
                                drawLine(
                                    color = palette.onSurface,
                                    start = Offset(stroke, half),
                                    end = Offset(size.width - stroke, half),
                                    strokeWidth = stroke,
                                    cap = StrokeCap.Round,
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            GlassBackdropSource(
                backdrop = glassBackdrop,
                modifier = Modifier.fillMaxSize().padding(innerPadding),
            ) {
                content()
            }
        }
    }
    if (drawerState != null && drawerContent != null) {
        ModalNavigationDrawer(drawerState = drawerState, drawerContent = drawerContent) {
            scaffold()
        }
    } else {
        scaffold()
    }
}

/**
 * §6.3 大标题工具栏总高 125 的导航段：内容区顶部避让的 54.
 *
 * `internal` since r1 P2-14: the HOME screen's own list `contentPadding` (D-S3-2-6, the content that
 * scrolls THROUGH the toolbar) reads this SAME value instead of holding a second `54.dp` literal, so the
 * shell's avoidance and the screen's inset can never drift.
 */
internal val HIG_SHELL_TOP_INSET = 54.dp

/**
 * D-S3-2-8 (§9.2 「淡出 + scale(.8)」): the spec gives the end value, not the duration, so the FAB and the
 * accessory use the same 180ms as the Tab bar's own form change. Opacity follows §8.1's linear curve, the
 * scale the unified `HigMotion.standard` curve.
 */
private const val HIG_CHROME_TRANSITION_MS = 180
private const val HIG_CHROME_SCALE = 0.8f

/** The FAB/accessory arrival: fade plus a `scale(.8) → 1` growth. */
internal fun higChromeEnter(): EnterTransition =
    fadeIn(animationSpec = tween(durationMillis = HIG_CHROME_TRANSITION_MS, easing = HigMotion.linear)) +
        scaleIn(
            initialScale = HIG_CHROME_SCALE,
            animationSpec = tween(durationMillis = HIG_CHROME_TRANSITION_MS, easing = HigMotion.standard),
        )

/** The FAB/accessory departure: the same pair reversed (`1 → scale(.8)` plus the fade out). */
internal fun higChromeExit(): ExitTransition =
    fadeOut(animationSpec = tween(durationMillis = HIG_CHROME_TRANSITION_MS, easing = HigMotion.linear)) +
        scaleOut(
            targetScale = HIG_CHROME_SCALE,
            animationSpec = tween(durationMillis = HIG_CHROME_TRANSITION_MS, easing = HigMotion.standard),
        )

/**
 * The HIG shell (spec §9.1/§9.2/§9.3/§9.4; D-S2-1, D-S2-6, D-S2-7, D-S2-9, D-S2-11): the material
 * `P503TabShell` renders when [LocalUiDesignFamily] is [UiDesignFamily.HIG].
 *
 * Composition: one Box that installs the [HigShellNestedScrollConnection] (D-S2-6 — the shell folds the
 * CONTENT's consumed scrolling into a [HigShellScroll] and never intercepts a gesture itself), the
 * [HigGlassLayer] around the CONTENT slot only (so the two glass mounts sample what is behind
 * them and never their own labels, §7.3/D-306), and then the chrome above it — [HigTopBar] at the top,
 * [HigTabBar] at the bottom, [HigComposeFab] and [HigPendingAccessory] over it. Content is inset 54 at
 * the top (the toolbar) and [com.unifiedledger.ui.theme.UiSizes.contentBottomInset] plus the
 * `navigationBars` bottom inset at the bottom (D-S2-6's Tab-bar/FAB clearance, raised by the same inset
 * that lifts the chrome — N-2).
 *
 * Forms: the toolbar turns inline once the content has scrolled 36dp (§9.1) and the Tab bar minimizes
 * past 120dp (§9.2), both derived from the same pixel accumulator whose thresholds are the spec's dp
 * values converted through [LocalDensity] (P1-2) — never the raw `36`/`120`. A pushed shell page
 * ([shellPage]) hides the Tab bar and is rendered by [HigTransitionHost] above the whole shell, so the
 * page's own back-state [HigTopBar] is the exit and the shell's chrome is what gets shifted and dimmed
 * behind it (§8.2). The host is called even with no page, which keeps the shell body at one composition
 * position (P1-4). The FAB and the accessory exist on the HOME tab only (§9.2/§9.3), the accessory
 * additionally needs a positive count (D-S2-9) and fades with the minimized Tab bar (§9.4, P2-6). The
 * bottom chrome sits in one navigation-bar-inset container (P1-3). No tab switch fade is applied
 * (D-S2-11): the content slot is composed once by the host, so a cross-fade would rebuild it and lose
 * its scroll position.
 */
@Composable
internal fun HigShell(
    selectedTab: P503Tab?,
    onSelectTab: (P503Tab) -> Unit,
    onStartNewExpense: () -> Unit,
    shellPage: (@Composable () -> Unit)?,
    pendingReconciliationCount: Int?,
    // D-S3-3-3 (§10.2 item 1): the host's ＋ intent; the shell paints it on the accounts tab only
    // (higShellAddAccountAction), so no other tab and no unwired composition renders a dead control.
    onAddAccount: (() -> Unit)? = null,
    contentChromeInset: Boolean = true,
    drawerState: DrawerState?,
    drawerContent: (@Composable () -> Unit)?,
    // F1: the handle is owned (and published) by [P503TabShell] one level above this body, because the
    // two glass mounts are its siblings — see the provider at the call site.
    backdrop: HigGlassBackdrop,
    content: @Composable () -> Unit,
) {
    val tokens = LocalUiTokens.current
    val drawerScope = rememberCoroutineScope()
    // P1-2: `HigShellScroll` compares PIXELS, so the spec's dp thresholds are converted with THIS
    // composition's density before they are handed over. Defaults on the class are density-1.0 stand-ins
    // for pure tests only; a shell that used them at 420dpi would flip both forms ≈2.6× too early.
    val density = LocalDensity.current
    val scroll =
        remember(density) {
            HigShellScroll(
                toolbarInlineThresholdPx = with(density) { HigShellScroll.TOOLBAR_INLINE_DP.toPx() },
                tabMinimizedThresholdPx = with(density) { HigShellScroll.TAB_MINIMIZED_DP.toPx() },
            )
        }
    val scrollConnection = remember(scroll) { HigShellNestedScrollConnection(scroll) }
    // N-2: the content must clear the SAME navigation-bar inset the chrome is raised by (P1-3). With a
    // 3-button bar (~48dp) the Tab bar's top edge sits at 25 + 62 + 48 = 135dp while the old fixed
    // `contentBottomInset` is 120dp, so the last row was covered by ~15dp. Reading the inset here (the
    // same `WindowInsets.navigationBars` source the chrome's `navigationBarsPadding()` uses) and adding
    // it to the content's bottom padding keeps the reserved strip exactly as tall as the raised chrome.
    // The glass backdrop source stays `fillMaxSize()`, so its sampling range is unchanged.
    val navigationBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // D-S3-2-6: `contentChromeInset = false` (the HOME tab) hands the two paddings to the screen, so the
    // content slot itself reserves nothing, scrolls under the toolbar and the Tab bar, and is what the
    // glass layer samples while it does. Every other tab keeps the full avoidance.
    val contentTopInset = if (contentChromeInset) HIG_SHELL_TOP_INSET else 0.dp
    val contentBottomInset = if (contentChromeInset) tokens.sizes.contentBottomInset + navigationBarBottom else 0.dp
    val tabForm = higTabBarForm(shellPageOpen = shellPage != null, minimized = scroll.tabMinimized)
    val shellBody: @Composable () -> Unit = {
        Box(modifier = Modifier.fillMaxSize().nestedScroll(scrollConnection)) {
            // Source side of the two glass mounts: the content slot and nothing else. The bars are
            // composed as siblings BELOW this call, so a bar's own labels can never enter the layer it
            // samples (the D-306 self-sampling hazard); the handle itself is published one level up by
            // [P503TabShell] so those sibling bars can actually read it (F1).
            HigGlassLayer(backdrop = backdrop, modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .padding(
                                top = contentTopInset,
                                bottom = contentBottomInset,
                            ),
                ) {
                    content()
                }
            }
            HigTopBar(
                title = higShellTitle(selectedTab),
                inline = scroll.toolbarInline,
                // D-S3-3-3 (§10.2 item 1): the accounts tab's trailing ＋. The gate keeps every other tab
                // (and every unwired host) at `null`, i.e. no trailing control at all.
                onAdd = higShellAddAccountAction(selectedTab, onAddAccount),
                onOpenDrawer =
                    if (drawerState != null) {
                        { drawerScope.launch { drawerState.open() } }
                    } else {
                        null
                    },
                modifier = Modifier.align(Alignment.TopCenter),
            )
            // P1-3: the ONE bottom container that consumes the navigation-bar inset for the whole HIG
            // chrome. `HigTabBar`, `HigComposeFab` and `HigPendingAccessory` measure their §6.3 bottom
            // margins (25/32/100/101) from their own container, so the inset is applied HERE, outside
            // them and exactly once — never again on a component's own modifier (that would double it).
            // The bars overlay the content instead of reserving layout, so this paddings the three
            // bottom affordances above the system bar without touching the content slot.
            Box(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
                HigTabBar(
                    selectedTab = selectedTab,
                    form = tabForm,
                    onSelectTab = onSelectTab,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
                // D-S3-2-8 (§9.2): the FAB and the accessory fade and scale `(.8)` instead of appearing and
                // vanishing. The condition rides `visible` (never a surrounding `if`), otherwise the node
                // would leave the composition in the same frame and no exit could play. Only these two
                // affordances are animated — the CONTENT slot is composed once (D-S2-11), so a tab switch
                // can never rebuild it and lose its scroll.
                //
                // r1 P2-6: §9.2 also says a hidden affordance is NOT clickable. The exit transition keeps the
                // subtree composed for 180ms, so the click callback is short-circuited by the same `visible`
                // fact — a tap during the fade dispatches nothing.
                val fabVisible = tabForm != HigTabBarForm.HIDDEN && higShowsComposeFab(selectedTab)
                AnimatedVisibility(
                    visible = fabVisible,
                    modifier = Modifier.align(Alignment.BottomEnd),
                    enter = higChromeEnter(),
                    exit = higChromeExit(),
                ) {
                    HigComposeFab(
                        onClick = {
                            // A tap during the exit fade dispatches nothing (the affordance is no longer live).
                            if (fabVisible) onStartNewExpense()
                        },
                    )
                }
                AnimatedVisibility(
                    visible =
                        tabForm != HigTabBarForm.HIDDEN &&
                            higShowsPendingAccessory(selectedTab, pendingReconciliationCount, minimized = scroll.tabMinimized) &&
                            pendingReconciliationCount != null,
                    modifier = Modifier.align(Alignment.BottomStart),
                    enter = higChromeEnter(),
                    exit = higChromeExit(),
                ) {
                    pendingReconciliationCount?.let { count -> HigPendingAccessory(count = count) }
                }
            }
        }
    }
    // P1-4: the host is ALWAYS called, so `shellBody` keeps ONE composition position (inside the host's
    // stable parent slot) whether a page is open or not. Toggling `pushed` no longer moves the home
    // content between "direct child of HigShell" and "child of HigTransitionHost", which is what used to
    // remount the content and drop its scroll position. `page` renders only while pushed.
    val shellSurface: @Composable () -> Unit = {
        HigTransitionHost(
            pushed = shellPage != null,
            parent = shellBody,
            page = shellPage ?: {},
        )
    }
    if (drawerState != null && drawerContent != null) {
        ModalNavigationDrawer(drawerState = drawerState, drawerContent = drawerContent) {
            shellSurface()
        }
    } else {
        shellSurface()
    }
}

/**
 * The §10.1/§10.2/§10.5 toolbar title of one shell tab. The three strings are the frozen tab copy
 * (§9.2: 首页 / 账户 / 分析) and the import surface — the one state-internal route whose tab cursor is
 * `null` — states its own name instead of going blank. Pure, so the shell's title projection is
 * asserted without a composition.
 */
internal fun higShellTitle(selectedTab: P503Tab?): String =
    when (selectedTab) {
        P503Tab.HOME -> "首页"
        P503Tab.ACCOUNTS -> "账户"
        P503Tab.ANALYSIS -> "分析"
        null -> "导入账单"
    }

/**
 * D-S3-3-3 (§10.2 item 1): the HIG toolbar's trailing ＋, and the only place that decides whether it
 * exists. It exists on the ACCOUNTS tab and only when the host wired the existing
 * `OpenAccountCreateDialog` event — a null host callback paints no control, and every other tab (the
 * home and analysis tabs, the import surface's null cursor) paints the plain trailing placeholder.
 * Pure, so both halves of "no dead ＋" are asserted without a composition.
 */
internal fun higShellAddAccountAction(
    selectedTab: P503Tab?,
    onAddAccount: (() -> Unit)?,
): (() -> Unit)? = if (selectedTab == P503Tab.ACCOUNTS) onAddAccount else null

/**
 * §9.1's back label of a pushed shell page: the page returns to the tab it was pushed from, so the
 * label is that tab's §10.1 title ([higShellTitle]) — `‹ 账户` from the accounts tab, never a hard-coded
 * `首页` (the S2 review's P2-5). Pure, so the host's argument and the projection are asserted together.
 */
internal fun higShellBackLabel(selectedTab: P503Tab?): String = higShellTitle(selectedTab)

/**
 * §9.2/§9.3: the compose FAB exists on the HOME tab only. Pure, so the shell's FAB projection is
 * asserted without a composition.
 */
internal fun higShowsComposeFab(selectedTab: P503Tab?): Boolean = selectedTab == P503Tab.HOME

/**
 * D-S2-9/§9.4: the bottom accessory renders only on the HOME tab, only for a positive count — `null`
 * and `0` both mean "nothing to reconcile", which §9.4 expresses as `opacity 0` and this slice
 * expresses as not painting the bar at all — and only while the Tab bar is NOT minimized: §9.4's
 * 「Tab 最小化时同步淡出」 retires the accessory together with the expanded bar (P2-6). Pure, for the
 * same reason as the two projections above.
 */
internal fun higShowsPendingAccessory(
    selectedTab: P503Tab?,
    pendingReconciliationCount: Int?,
    minimized: Boolean,
): Boolean = selectedTab == P503Tab.HOME && !minimized && (pendingReconciliationCount ?: 0) > 0

/** One dock tab item: the frozen character-glyph icon family with the canvas selection pill. */
@Composable
private fun RowScope.P8TabItem(
    selectedTab: P503Tab?,
    tab: P503Tab,
    glyph: String,
    label: String,
    onSelectTab: (P503Tab) -> Unit,
) {
    val palette = LocalUiTokens.current
    val selected = selectedTab == tab
    Column(
        modifier =
            Modifier
                .weight(1f)
                .heightIn(min = 56.dp)
                .clickable(onClickLabel = label) { onSelectTab(tab) }
                .padding(vertical = 6.dp)
                .semantics { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            color = if (selected) palette.accentSelectedBackground else Color.Transparent,
            shape = RoundedCornerShape(percent = 50),
            modifier = Modifier.size(width = 40.dp, height = 28.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    glyph,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (selected) palette.accent else palette.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) palette.accent else palette.onSurfaceVariant,
        )
    }
}

/**
 * P8-00 shell (D-301; spec sections 1.3/2.1): the HOME header — the left ☰ drawer affordance and
 * the frozen ledger-picker form: the current ledger name with the ⌄ indicator as ONE clickable
 * title that routes to the target page. No in-place DropdownMenu is rendered anywhere (the frozen
 * V-3 shape: 顶栏账本名＋⌄点击进独立选择页，原地无下拉). The minimal target the shell batch wires is
 * the existing ACCOUNTS management surface (registered in the batch report; the standalone picker
 * page belongs to the ledger program). The ☰ and ⌄ marks are Canvas vectors — no emoji, no bitmap.
 */
@Composable
internal fun P8HomeTopBar(
    ledgerName: String,
    onOpenDrawer: () -> Unit,
    onOpenLedgerPicker: () -> Unit,
) {
    val palette = LocalUiTokens.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            onClick = onOpenDrawer,
            color = Color.Transparent,
            shape = RoundedCornerShape(percent = 50),
            modifier = Modifier.size(48.dp).semantics { contentDescription = "打开菜单" },
        ) {
            Box(Modifier.fillMaxSize()) {
                Canvas(Modifier.size(20.dp).align(Alignment.Center)) {
                    val stroke = 2.dp.toPx()
                    val rows = listOf(0.5f, 1.5f, 2.5f)
                    rows.forEach { row ->
                        val y = stroke + (size.height - 2 * stroke) * (row / 3f)
                        drawLine(
                            color = palette.onSurface,
                            start = Offset(stroke, y),
                            end = Offset(size.width - stroke, y),
                            strokeWidth = stroke,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }
        Surface(
            onClick = onOpenLedgerPicker,
            color = Color.Transparent,
            shape = RoundedCornerShape(percent = 50),
            modifier =
                Modifier
                    .weight(1f)
                    // V-8 (1.3x font): a minimum height, never a fixed one, so the chip grows with
                    // the scaled title instead of clipping it.
                    .heightIn(min = 48.dp)
                    .semantics { contentDescription = "当前账本 $ledgerName，点按切换" },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    ledgerName,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Canvas(Modifier.size(width = 12.dp, height = 6.dp).padding(start = 4.dp)) {
                    val stroke = 1.5.dp.toPx()
                    drawLine(
                        color = palette.onSurfaceVariant,
                        start = Offset(stroke, stroke),
                        end = Offset(size.width - stroke, stroke),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = palette.onSurfaceVariant,
                        start = Offset(stroke, stroke),
                        end = Offset(size.width / 2, size.height - stroke),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = palette.onSurfaceVariant,
                        start = Offset(size.width / 2, size.height - stroke),
                        end = Offset(size.width - stroke, stroke),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        Spacer(Modifier.width(48.dp))
    }
}

/**
 * P8-00 shell (D-301; spec section 2.5): the left drawer's 「账本与数据」 sheet — the 「账本」
 * group (账本管理 → the existing ACCOUNTS management surface; 新建账本 as the frozen placeholder
 * entry whose behavior belongs to the ledger program) and the 「数据」 group (备份与恢复 → the
 * existing backup/restore surfaces when wired; 回收站 → the existing bin when wired; 导入账单 →
 * the state-internal import surface, V-2). Unwired optional surfaces render the honest disabled row
 * with the 暂未开放 suffix (the D-146 entry 12 disabled-trigger precedent) instead of a dead
 * button. Rows are plain text rows (no icon glyphs — no emoji, no bitmap; the Material Symbols
 * artifact is not among the current dependencies, registered in the batch report). [onClose]
 * runs the sheet-close action (the ✕ row / the header close button's host channel).
 *
 * P8-00 b2 (2026-11-08 user ruling): the 备份与恢复 row is the restore entry's CARRIER — its
 * target surface is the existing backup/export face whose restore affordance issues
 * [P503UiEvent.OpenBackupRestore], the route the reducer also accepts. [restoreWired] gates the
 * restore leg; when it is wired the row carries the 导出 · 恢复备份 suffix (the ruling's行尾标注)
 * and the click opens the carrier face; when unwired the row renders the 暂未开放 disabled shape —
 * or, with a wired carrier but an unwired restore, degrades to the plain 导出 suffix. The restore
 * flow itself (preflight/confirm switch) is untouched — this is a pure entry
 * migration off the HOME overview.
 */
@Composable
internal fun P8LedgerDataDrawer(
    ledgerTitle: String,
    onOpenLedgerManagement: () -> Unit,
    ledgerManagementWired: Boolean,
    onOpenNewLedger: (() -> Unit)?,
    onOpenBackupRestore: () -> Unit,
    backupRestoreWired: Boolean,
    restoreWired: Boolean = false,
    onOpenRecycleBin: () -> Unit,
    recycleBinWired: Boolean,
    // P8-05 批 b (D-331 spec D-E8; U8): the 导出账目 row between 备份与恢复 and 回收站 — the two
    // entries are siblings (用途相邻). Same three-state wiring discipline as the rows above: a
    // wired composition renders the clickable row, an unwired one the honest disabled 暂未开放
    // shape (never a dead row).
    onOpenReadableExport: () -> Unit,
    readableExportWired: Boolean = false,
    onOpenImportBills: () -> Unit,
    onClose: () -> Unit,
) {
    val palette = LocalUiTokens.current
    ModalDrawerSheet(drawerContainerColor = palette.card) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(16.dp))
            Text("账本与数据", style = MaterialTheme.typography.titleLarge, color = palette.onSurface)
            Spacer(Modifier.height(4.dp))
            Text(ledgerTitle, style = MaterialTheme.typography.bodySmall, color = palette.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            P8DrawerGroupHeader("账本")
            P8DrawerRow("账本管理", enabled = ledgerManagementWired, onClick = onOpenLedgerManagement)
            // F-Q7 fix round: the disabled placeholder row can never receive a click, so its onClick
            // is a no-op instead of the dead onClose wiring; the callback param stays for the ledger
            // batch that will wire 新建账本 (enabled = true + the real callback).
            P8DrawerRow("新建账本", enabled = false, suffix = "专项另行设计", onClick = {})
            P8DrawerGroupHeader("数据")
            // P8-00 b2: the carrier row. Wired = clickable, suffix 导出 · 恢复备份 (the ruling's
            // end-of-row annotation); wired carrier + unwired restore degrades to 导出 (the carrier
            // face's own restore affordance then renders the honest disabled 暂未开放 shape);
            // unwired carrier = the honest disabled 暂未开放 shape (the shell batch precedent).
            // The suffix rides the disabledFaint/variant colors of the row.
            P8DrawerRow(
                "备份与恢复",
                enabled = backupRestoreWired,
                suffix =
                    when {
                        backupRestoreWired && restoreWired -> "导出 · 恢复备份"
                        backupRestoreWired -> "导出"
                        else -> "暂未开放"
                    },
                onClick = onOpenBackupRestore,
            )
            // P8-05 批 b (D-331 spec D-E8): the 导出账目 row — BELOW 备份与恢复, ABOVE 回收站 (the
            // frozen row position; the 用途相邻 sibling of the backup entry). No suffix row (the
            // 导入账单 row shape); the wired/unwired split mirrors the 回收站 row below.
            P8DrawerRow(
                "导出账目",
                enabled = readableExportWired,
                suffix = if (readableExportWired) null else "暂未开放",
                onClick = onOpenReadableExport,
            )
            P8DrawerRow("回收站", enabled = recycleBinWired, suffix = if (recycleBinWired) null else "暂未开放", onClick = onOpenRecycleBin)
            P8DrawerRow("导入账单", enabled = true, onClick = onOpenImportBills)
            Spacer(Modifier.height(16.dp))
            P8DrawerRow("关闭菜单", enabled = true, onClick = onClose)
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** A drawer group heading. */
@Composable
private fun P8DrawerGroupHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.labelLarge,
        color = LocalUiTokens.current.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 8.dp),
    )
}

/**
 * One drawer row: a 48dp+ touch target (the minimumInteractiveComponentSize semantics via the
 * height floor), the frozen label, and the honest disabled state with its suffix.
 */
@Composable
private fun P8DrawerRow(
    label: String,
    enabled: Boolean,
    suffix: String? = null,
    onClick: () -> Unit,
) {
    val palette = LocalUiTokens.current
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = Color.Transparent,
        // V-8 (1.3x font): minimum height so a wrapped drawer label grows the row instead of
        // clipping inside a fixed 48 dp band.
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) palette.onSurface else palette.disabledFaint,
                modifier = Modifier.weight(1f),
            )
            suffix?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = palette.onSurfaceVariant)
            }
        }
    }
    HorizontalDivider(color = LocalUiTokens.current.divider)
}

/**
 * Accounts tab content is now the P7-01.D management surface ([P503CatalogManagementScreen] on
 * the shared [P503AppState.OverviewEmpty] management fields): manageable accounts with display
 * names, kind, balance and active flag, plus the shared two-level category tree. The former
 * read-only `P503AccountsScreen` (bare `accountId` rows) is superseded and removed.
 *
 * Analysis tab content (D-122): the pure [SummarizeLedgerActivity] derivation over the
 * authoritative current state, rendered as-is. The UI never accumulates amounts itself;
 * signed totals (which can be negative) go through [formatMinorUnits] unchanged.
 *
 * P7-03.D (D-145): when the composition root wires the ledger-view surface ([showMonthlyRegion])
 * the whole-period summary keeps its frozen D-122 face and the monthly region renders below it
 * (spec 6.1 layering): the month card and category drilldown for the shared month cursor, plus
 * the twelve-month trend (R-Q07-1) with the AnalysisMonthShift affordance. Both tabs consume the
 * same [com.unifiedledger.application.QueryMonthlyActivity] result (plan section 5.1).
 *
 * F4 (spec section 8 R-5): the special-kind divergence between the whole-period summary above and
 * the monthly ordinary totals is disclosed as a single special-kind count line next to the
 * category region, never mixed into the ordinary rows. F10 (P703SPEC-09): ordinary postings
 * without a category mapping appear as the explicit 无分类 row, so Σ分类 reconciles with the month
 * card. F2: [monthlyReloadRequired] swaps the empty-month copy for the explicit re-select
 * affordance after a READ-retry recovery. [interactionsEnabled] is `false` only on the retained
 * read-failure surface, where the analysis shift is absorbed (F1). G1: while
 * [monthlyReloadRequired] the category region and the trend region say explicitly that the monthly
 * data is not loaded instead of rendering an empty or stale surface (R-Q06-4).
 */
@Composable
fun P503AnalysisScreen(
    state: LedgerCurrentState,
    summarizeActivity: SummarizeLedgerActivity,
    showMonthlyRegion: Boolean = false,
    selectedMonth: kotlinx.datetime.YearMonth? = null,
    resolvedCurrentMonth: kotlinx.datetime.YearMonth? = null,
    selectableMonths: List<kotlinx.datetime.YearMonth> = emptyList(),
    monthlyActivity: com.unifiedledger.application.MonthlyActivity? = null,
    monthlyReloadRequired: Boolean = false,
    trend: com.unifiedledger.application.MonthlyTrend? = null,
    onSelectMonth: (kotlinx.datetime.YearMonth) -> Unit = {},
    onAnalysisMonthShift: (Int) -> Unit = {},
    interactionsEnabled: Boolean = true,
    // P7-07 07.D (D-184; spec section 5): the budget region slot. The host passes a non-null
    // slot only when the budget surface is wired (no dead region); the region owns its own
    // loading/failure copy, so a monthly not-loaded state does not mask it. Null keeps every
    // pre-P7-07 call site compiling.
    budgetRegion: (@Composable () -> Unit)? = null,
    // D-S3-3-5 (spec §10.5 items 6/7): the HIG analysis page's two read-only inputs — the landed budget
    // month view (for the progress card's used/total/percent) and the ledger's configured currency (the
    // trend's ONE currency axis). Additive with `null` defaults, so every pre-existing call site keeps
    // compiling; the P8 body below reads neither, so no P8 pixel or assertion moves. `null` renders no
    // progress card and no bars (fail-closed) instead of guessing a limit or a currency.
    budgetView: com.unifiedledger.application.BudgetMonthViewResult? = null,
    targetCurrency: com.unifiedledger.domain.CurrencyUnit? = null,
    // r1 P1-3 (spec §10.5 item 8): the HIG page's 更多分析 rows open the SAME existing host routes the P8
    // surfaces use — the period report drilldown, the monthly calendar and the budget configuration. The
    // HIG branch never composes the P8 budget region / trend region / report slot (they read no mask
    // switch), so these three callbacks are how their affordances survive. Null renders no row.
    onOpenReportDrilldown: (() -> Unit)? = null,
    onOpenCalendar: (() -> Unit)? = null,
    onOpenBudgetConfig: (() -> Unit)? = null,
    // S4-5b (spec §12.3): the HIG page's 更多分析 「商家」 row opens the merchant-accumulation page. Null
    // renders no row (the same no-dead-affordance convention as the three callbacks above), so every
    // pre-existing call site keeps compiling and the P8 body below reads none of the four.
    onOpenMerchantAccumulation: (() -> Unit)? = null,
    // P8-06 batch b (D-343 sections 3.1.3/3.7): the INDEPENDENT report region slot, rendered below
    // the whole monthly region with its own period cursor and its own payload — never derived from
    // [monthlyActivity]. The host passes it only when the graph wires the P806 report read; null
    // keeps every pre-batch call site compiling and renders no dead region.
    reportRegion: (@Composable () -> Unit)? = null,
    // P8-06 batch 3 (D-362 1/2; spec section 3.7): the analysis page's scroll state, HOISTED by the
    // host so opening and closing the full-screen report drilldown loses neither the analysis page's
    // position nor (on a READ failure) the retained page's position. The shell and every other page
    // keep their own internal `rememberScrollState`.
    scrollState: ScrollState,
) {
    // D-S3-3-1 (spec §3.2): the design family dispatches INSIDE this screen, and the P8 body below is
    // the untouched original — the guard only wraps it (the `P503TabShell`/`P503OverviewScreen` shape),
    // so every P8 size, order and assertion stays byte-identical while the HIG family renders the §10.5
    // layout from the SAME projections (D-S3-3-5).
    if (LocalUiDesignFamily.current == UiDesignFamily.HIG) {
        HigAnalysisScreen(
            state = state,
            summarizeActivity = summarizeActivity,
            showMonthlyRegion = showMonthlyRegion,
            selectedMonth = selectedMonth,
            resolvedCurrentMonth = resolvedCurrentMonth,
            selectableMonths = selectableMonths,
            monthlyActivity = monthlyActivity,
            monthlyReloadRequired = monthlyReloadRequired,
            trend = trend,
            onSelectMonth = onSelectMonth,
            onAnalysisMonthShift = onAnalysisMonthShift,
            interactionsEnabled = interactionsEnabled,
            budgetRegion = budgetRegion,
            budgetView = budgetView,
            targetCurrency = targetCurrency,
            onOpenReportDrilldown = onOpenReportDrilldown,
            onOpenCalendar = onOpenCalendar,
            onOpenBudgetConfig = onOpenBudgetConfig,
            onOpenMerchantAccumulation = onOpenMerchantAccumulation,
            scrollState = scrollState,
        )
        return
    }
    // DEF-B (D-268): the Analysis tab summarizes the exact SQL aggregates carried by [state];
    // the bounded `state.transactions` projection is never summarized as if it were the ledger.
    val summary = remember(state, summarizeActivity) { summarizeActivity.summarizeAggregate(state) }
    // D-369 B (spec section 7.1): the Android analysis page leads with the month summary, the
    // category ranking and the budget. The raw per-kind enumeration and the per-currency
    // income/expense stack leave the top (LEGACY keeps them), a LOADED month with no income does
    // not render the income section (an absent month keeps it and states the not-loaded copy), and
    // the trend plus the independent report move behind 更多分析 — the existing regions and their
    // query/period semantics are unchanged, only their position.
    val profile = LocalUiPresentationProfile.current
    val layout = androidAnalysisLayout(profile, monthlyActivity, monthlyReloadRequired)
    var moreAnalysisOpen by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(scrollState),
    ) {
        if (summary.totalTransactionCount == 0) {
            Text("账本为空，还没有任何交易。", style = MaterialTheme.typography.bodyLarge)
        }
        if (layout.showsRawSummary && summary.totalTransactionCount != 0) {
            Text("交易总笔数：${summary.totalTransactionCount}", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text("按交易类型", style = MaterialTheme.typography.bodyMedium)
            summary.countByKind.forEach { (kind, count) ->
                Text(
                    "$kind：$count",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text("按币种收支", style = MaterialTheme.typography.bodyMedium)
            summary.totalsByCurrency.forEach { total ->
                Text(
                    "${total.currency.code}：" +
                        "支出 " + formatMinorUnits(total.expenseMinorUnits, total.currency.precision) +
                        "，收入 " + formatMinorUnits(total.incomeMinorUnits, total.currency.precision),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (showMonthlyRegion) {
            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))
            P503MonthCard(
                activity = monthlyActivity,
                reloadRequired = monthlyReloadRequired,
                onReloadMonth =
                    if (monthlyReloadRequired) {
                        (selectedMonth ?: resolvedCurrentMonth)?.let { month -> { onSelectMonth(month) } }
                    } else {
                        null
                    },
            )
            Spacer(Modifier.height(4.dp))
            P503MonthSelector(selectedMonth, resolvedCurrentMonth, selectableMonths, onSelectMonth)
            // R-5 disclosure: the special-kind count line explains why this month's ordinary
            // totals need not equal the whole-period figures above.
            specialKindDisclosure(monthlyActivity)?.let { disclosure ->
                Spacer(Modifier.height(8.dp))
                Text(disclosure, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(8.dp))
            if (layout.showsExpenseRanking) {
                // D-369 B: Android ranks the expense categories as horizontal proportion rows
                // (name + exact amount + share + bar); the exact table and the drilldown stay
                // reachable inside the same region.
                P503CategoryShareRanking(
                    title = "支出分类",
                    categories = monthlyActivity?.expenseCategories ?: emptyList(),
                    uncategorized = monthlyActivity?.uncategorizedExpenseTotals ?: emptyList(),
                    reloadRequired = monthlyReloadRequired,
                )
            } else {
                // The LEGACY profile keeps the pre-B expense region byte-for-byte: the pie chart
                // (R-Q07-3) above the same exact table and drilldown.
                P503CategoryRegion(
                    title = "支出分类",
                    categories = monthlyActivity?.expenseCategories ?: emptyList(),
                    withPie = true,
                    uncategorized = monthlyActivity?.uncategorizedExpenseTotals ?: emptyList(),
                    reloadRequired = monthlyReloadRequired,
                )
            }
            if (layout.showsIncomeRegion) {
                Spacer(Modifier.height(8.dp))
                P503CategoryRegion(
                    title = "收入分类",
                    categories = monthlyActivity?.incomeCategories ?: emptyList(),
                    withPie = false,
                    uncategorized = monthlyActivity?.uncategorizedIncomeTotals ?: emptyList(),
                    // D-369 B: Android keeps the income region present while the month is absent
                    // (no payload yet, or a reload-required recovery) and states the not-loaded
                    // copy there. LEGACY keeps the pre-B behaviour exactly.
                    reloadRequired = monthlyReloadRequired || (androidTabPresentation(profile) && monthlyActivity == null),
                )
            }
            // P7-07 07.D: the additive budget region rides between the category regions and the
            // trend; it owns its own state copy (loaded/failure/unconfigured) independently of
            // the monthly cycle's state.
            budgetRegion?.invoke()
            if (layout.keepsTrendInline) {
                Spacer(Modifier.height(8.dp))
                P503MonthlyTrendRegion(
                    trend = trend,
                    onAnalysisMonthShift = onAnalysisMonthShift,
                    interactionsEnabled = interactionsEnabled,
                    reloadRequired = monthlyReloadRequired,
                    selectedMonth = selectedMonth,
                    resolvedCurrentMonth = resolvedCurrentMonth,
                    selectableMonths = selectableMonths,
                )
            }
        }
        // P8-06 batch b: the independent report region renders whether or not the monthly region
        // does (it is not the month card), and only when the composition wired it.
        if (layout.keepsReportInline) reportRegion?.invoke()
        // D-369 B: 更多分析 carries the trend and the independent report on Android. The entry is
        // a labelled toggle (TalkBack reads 展开/收起), and both regions keep their own state and
        // their own cursors — opening the section starts no read.
        if (layout.showsMoreAnalysis && (trend != null || reportRegion != null)) {
            Spacer(Modifier.height(8.dp))
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { moreAnalysisOpen = toggledMoreAnalysis(moreAnalysisOpen) }) {
                Text(moreAnalysisOpenLabel(moreAnalysisOpen))
            }
            if (moreAnalysisOpen) {
                P503MonthlyTrendRegion(
                    trend = trend,
                    onAnalysisMonthShift = onAnalysisMonthShift,
                    interactionsEnabled = interactionsEnabled,
                    reloadRequired = monthlyReloadRequired,
                    selectedMonth = selectedMonth,
                    resolvedCurrentMonth = resolvedCurrentMonth,
                    selectableMonths = selectableMonths,
                )
                reportRegion?.invoke()
            }
        }
    }
}
