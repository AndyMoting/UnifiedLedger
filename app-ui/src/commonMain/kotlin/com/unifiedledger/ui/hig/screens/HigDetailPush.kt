package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.FlowRowsView
import com.unifiedledger.ui.ListScrollPosition
import com.unifiedledger.ui.components.hig.HigTransitionHost
import kotlinx.datetime.YearMonth

/**
 * D-S3-2-5: the HOME-entered transaction detail as a §8.1/§8.2 pushed page.
 *
 * The parent slot is the home surface REBUILT from the state the detail carries
 * (`TransactionDetail.overview`), not a second read and not a snapshot of the old composition: the rows,
 * month cursor and monthly payload are the same values the detail's close returns to, and the sampled
 * [restoreScrollTo] slot is the screen's own one-shot restore (the host consumes it through
 * `ListScrollRestored`), so the returning home lands on the scroll position it was left at. The parent
 * carries NO toolbar: under the component-library shell (D-375) the home surface's own large title is
 * its whole header, so the pushed page is the only one that owns a back affordance. The shell's Tab
 * bar and FAB are absent because the detail state owns the whole surface — unchanged from today's
 * full-screen detail.
 *
 * **Glass (r1 P2-8, r2 P1-②; 2026-12-12 D-375)：** 这一对采样层在本批已经没有要采样的 surface 了——
 * 新的外壳与页面都不再画玻璃表面的流动高光（旧玻璃栈已退役），采样层只剩空壳，所以推入页不再挂
 * provider / layer，父视图直接是重建出来的首页。布局（整屏父视图、压暗与位移由
 * [HigTransitionHost] 负责）与父视图的语义（下面那条 [clearAndSetSemantics]）都不变。
 *
 * **Accessibility (r1 P2-9).** The dim layer is a pointer barrier, not a semantics one, so the parent's own
 * nodes are cleared ([clearAndSetSemantics]) while the page is up: TalkBack reads the pushed page only.
 * The parent is always in the "under" state here (`pushed = true`), so the clearing is unconditional.
 *
 * [HigTransitionHost] performs the 460ms entrance, the parent's `-28%` shift and its `.12` dim. The
 * predictive-back progress needs no argument here: the host reads
 * [com.unifiedledger.ui.components.hig.LocalHigBackProgress] by default, which is the very holder the
 * Android root's bridge reports into (its `progress` parameter is a `Float?`, so the holder itself is not
 * what a caller passes — the intent of "driven by the one holder" is met by that default).
 *
 * Only a HOME-entered detail wraps itself this way (the caller gates on `returnTo == null`); an
 * account-flow, search or report-detail stays a whole-page HIG surface without a rebuilt parent.
 */
@Composable
internal fun HigDetailPush(
    state: LedgerCurrentState,
    page: @Composable () -> Unit,
    showMonthlyRegion: Boolean = false,
    selectedMonth: YearMonth? = null,
    resolvedCurrentMonth: YearMonth? = null,
    selectableMonths: List<YearMonth> = emptyList(),
    monthlyActivity: MonthlyActivity? = null,
    monthlyReloadRequired: Boolean = false,
    flowRows: FlowRowsView? = null,
    flowLoadFailed: Boolean = false,
    onRetryMonthlyFlow: (() -> Unit)? = null,
    onLoadMore: () -> Unit = {},
    onRetryLoadMore: () -> Unit = {},
    onSelectTransaction: (TransactionId) -> Unit = {},
    onSelectMonth: (YearMonth) -> Unit = {},
    interactionsEnabled: Boolean = true,
    onOpenSearch: (() -> Unit)? = null,
    onOpenCalendar: (() -> Unit)? = null,
    restoreScrollTo: ListScrollPosition? = null,
    onScrollRestored: () -> Unit = {},
    onSampleScroll: (() -> ListScrollPosition?)? = null,
    catalogSnapshot: CatalogSnapshotView? = null,
    ledgerCatalog: LedgerCatalog? = null,
    onOpenLedgerPicker: (() -> Unit)? = null,
    targetCurrency: CurrencyUnit? = null,
    latestImportMonth: String? = null,
) {
    HigTransitionHost(
        pushed = true,
        parent = {
            // D-375: 采样层已无 surface 可采，父视图就是重建的首页整屏；语义仍整体清空（见类注释的
            // P2-9 段），压暗与位移由转场宿主自己画。
            Box(Modifier.fillMaxSize().clearAndSetSemantics {}) {
                HigHomeScreen(
                    state = state,
                    showMonthlyRegion = showMonthlyRegion,
                    selectedMonth = selectedMonth,
                    resolvedCurrentMonth = resolvedCurrentMonth,
                    selectableMonths = selectableMonths,
                    monthlyActivity = monthlyActivity,
                    monthlyReloadRequired = monthlyReloadRequired,
                    flowRows = flowRows,
                    flowLoadFailed = flowLoadFailed,
                    onRetryMonthlyFlow = onRetryMonthlyFlow,
                    onLoadMore = onLoadMore,
                    onRetryLoadMore = onRetryLoadMore,
                    onSelectTransaction = onSelectTransaction,
                    onSelectMonth = onSelectMonth,
                    interactionsEnabled = interactionsEnabled,
                    onOpenSearch = onOpenSearch,
                    onOpenCalendar = onOpenCalendar,
                    restoreScrollTo = restoreScrollTo,
                    onScrollRestored = onScrollRestored,
                    onSampleScroll = onSampleScroll,
                    catalogSnapshot = catalogSnapshot,
                    ledgerCatalog = ledgerCatalog,
                    onOpenLedgerPicker = onOpenLedgerPicker,
                    targetCurrency = targetCurrency,
                    latestImportMonth = latestImportMonth,
                )
            }
        },
        page = page,
    )
}
