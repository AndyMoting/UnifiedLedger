package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.FlowRowsView
import com.unifiedledger.ui.ListScrollPosition
import com.unifiedledger.ui.components.hig.HigTopBar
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
 * carries the static resting `HigTopBar(首页)`, which is the chrome already above the home content; the
 * shell's Tab bar and FAB are absent because the detail state owns the whole surface — unchanged from
 * today's full-screen detail.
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
) {
    HigTransitionHost(
        pushed = true,
        parent = {
            Box(Modifier.fillMaxSize()) {
                HigHomeScreen(
                    state = state,
                    showMonthlyRegion = showMonthlyRegion,
                    selectedMonth = selectedMonth,
                    resolvedCurrentMonth = resolvedCurrentMonth,
                    selectableMonths = selectableMonths,
                    monthlyActivity = monthlyActivity,
                    monthlyReloadRequired = monthlyReloadRequired,
                    flowRows = flowRows,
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
                )
                HigTopBar(title = HIG_HOME_TITLE, modifier = Modifier.align(Alignment.TopCenter))
            }
        },
        page = page,
    )
}
