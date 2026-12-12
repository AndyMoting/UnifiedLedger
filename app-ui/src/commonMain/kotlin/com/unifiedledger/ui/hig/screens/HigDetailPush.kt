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
import com.unifiedledger.ui.theme.glass.HigGlassBackdropProvider
import com.unifiedledger.ui.theme.glass.HigGlassLayer
import com.unifiedledger.ui.theme.glass.rememberHigGlassBackdrop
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
 * **Glass (r1 P2-8, r2 P1-②).** The parent gets the same two-piece mount the shell uses: a handle created
 * here, published with [HigGlassBackdropProvider], and the HOME CONTENT registered as the sampling layer with
 * [HigGlassLayer]. With no resting toolbar above the home content there is no sibling bar to keep outside
 * the layer, so the layer wraps the home content whole. Without the mount the parent's own glass surfaces
 * (the home's controls) fell back to the flat token face while the resting home surface was real glass —
 * the same surface would have changed material purely because a detail was pushed over it. No new §7.4
 * mount point is introduced: the home content keeps the glass mount it already had.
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
) {
    val backdrop = rememberHigGlassBackdrop()
    HigGlassBackdropProvider(backdrop = backdrop) {
        HigTransitionHost(
            pushed = true,
            parent = {
                // D-375: no resting toolbar sits above the home content any more, so the sampling layer
                // wraps the whole rebuilt home surface and there is no sibling bar to keep outside it.
                Box(Modifier.fillMaxSize().clearAndSetSemantics {}) {
                    HigGlassLayer(backdrop = backdrop, modifier = Modifier.fillMaxSize()) {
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
                            targetCurrency = targetCurrency,
                        )
                    }
                }
            },
            page = page,
        )
    }
}
