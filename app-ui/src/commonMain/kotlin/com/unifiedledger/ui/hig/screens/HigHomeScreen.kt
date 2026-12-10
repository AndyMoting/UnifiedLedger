package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.CurrentVersionRow
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.presentationAmountText
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.FlowFooterState
import com.unifiedledger.ui.FlowRowsView
import com.unifiedledger.ui.ListScrollPosition
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalUiPresentationProfile
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigDayHeader
import com.unifiedledger.ui.components.hig.HigEntryRow
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.components.hig.HigPeriodSwitch
import com.unifiedledger.ui.components.hig.HigSearchField
import com.unifiedledger.ui.components.hig.HigSummaryCard
import com.unifiedledger.ui.components.hig.higDayHeaderText
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.components.hig.higSummaryPresentation
import com.unifiedledger.ui.components.hig.icons.HigIcons
import com.unifiedledger.ui.currentRowAndroidAmountLine
import com.unifiedledger.ui.currentRowAndroidContentDescription
import com.unifiedledger.ui.currentRowAndroidHeader
import com.unifiedledger.ui.flowFooterState
import com.unifiedledger.ui.flowRowsForDisplay
import com.unifiedledger.ui.homeRowAndroidPresentationFor
import com.unifiedledger.ui.monthStepEdges
import com.unifiedledger.ui.p8GroupByDay
import com.unifiedledger.ui.p8SearchCapsuleVisible
import com.unifiedledger.ui.p8ShowsEmptyLedger
import com.unifiedledger.ui.theme.LocalUiTokens
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

/** The frozen first-tab word (D-374 item 7): the large title, the toolbar title and the push back label. */
internal const val HIG_HOME_TITLE: String = "首页"

/**
 * §6.3's navigation segment of the 125 total: the home list pads its first item by this much so the
 * content starts under the toolbar and scrolls THROUGH it (D-S3-2-6).
 */
private val HIG_HOME_TOOLBAR_INSET = 54.dp

/** §6.1 页面边距 16 on both sides; the day-collapse words are the existing P8 day-header labels. */
private val HIG_DAY_COLLAPSE_LABEL = "折叠当天的流水"
private val HIG_DAY_EXPAND_LABEL = "展开当天的流水"

/** The existing flow-footer copy (`FlowFooter`'s two lines); the HIG footer states the same two facts. */
internal const val HIG_FLOW_LOADING_TEXT: String = "正在加载更多…"
internal const val HIG_FLOW_RETRY_TEXT: String = "加载失败，点击重试"

/** The existing empty-ledger copy of the home surface (P8's two lines, byte for byte). */
internal const val HIG_EMPTY_LEDGER_TITLE: String = "账本为空，还没有任何交易。"
internal const val HIG_EMPTY_LEDGER_BODY: String = "点右下角 ＋ 记第一笔"

/** §9.22 空态：padding `36 24`、图标 56 圆角 28 `fill3` 底 `label2` 图标. */
private val HIG_EMPTY_STATE_VERTICAL_PADDING = 36.dp
private val HIG_EMPTY_STATE_ICON_BOX = 56.dp
private val HIG_EMPTY_STATE_ICON_RADIUS = 28.dp
private val HIG_EMPTY_STATE_ICON = 28.dp

/** The footer decision of the HIG home flow: the existing four states with 已到末页 rendered as nothing. */
internal enum class HigFlowFooter {
    NONE,
    LOADING,
    FETCH_MORE,
    RETRY,
}

/**
 * The HIG home flow's footer. The P8/Android profile hides the 已到末页 line (the list simply ends), so
 * the HIG surface does the same while keeping loading, the scroll-end trigger and the explicit retry —
 * the three states that change what the user must do.
 */
internal fun higFlowFooter(view: FlowRowsView): HigFlowFooter =
    when (flowFooterState(view)) {
        FlowFooterState.END -> HigFlowFooter.NONE
        FlowFooterState.LOADING -> HigFlowFooter.LOADING
        FlowFooterState.FETCH_MORE -> HigFlowFooter.FETCH_MORE
        FlowFooterState.RETRY -> HigFlowFooter.RETRY
    }

/** One currency's day total: the exact minor units stay exact (no display text is stored here). */
internal data class HigDayNetExpense(
    val currencyCode: String,
    val precision: Int,
    val netExpenseMinorUnits: Long,
)

/**
 * D-S3-2-3: one reporting day's net expense per currency, folded from the day's OWN rows.
 *
 * The sign convention is the ledger's, verified against the two existing folds that own it:
 * `MonthlyBuckets.aggregate` and `P806Folds.calendar` take an `EXPENSE`-account leg's stored sign as
 * ordinary expense (a spend is positive, a refund is negative) and add the non-negative part to
 * `positiveExpense` and the negative part to `refundExpense`, then state `checkedAdd(positive, refund)`.
 * Summing the stored `minorUnits` of exactly those legs reproduces that value, so this fold adds the raw
 * leg amounts and NOTHING else: `ASSET`/`LIABILITY` legs (a transfer's two legs) and `INCOME` legs never
 * enter, and currencies never combine (D-120).
 *
 * Fail-closed in three ways, all stated rather than guessed: a null [catalog] states nothing (the kind is
 * unknowable), a leg whose account is missing from [catalog] states nothing for the whole day (an
 * incomplete sum is not a sum), and an overflow states nothing. [currency], when given, keeps only that
 * currency — the caller's "target currency"; a day with no matching leg returns an empty list instead of
 * a fabricated `0`.
 */
internal fun higDayNetExpenses(
    rows: List<LedgerEntryRow>,
    catalog: LedgerCatalog?,
    currency: CurrencyUnit? = null,
): List<HigDayNetExpense> {
    if (catalog == null) return emptyList()
    val accounts = catalog.accounts.associateBy { account -> account.id }
    val totals = LinkedHashMap<CurrencyUnit, Long>()
    for (row in rows) {
        for (posting in row.postings) {
            val account = accounts[posting.accountId] ?: return emptyList()
            if (account.kind != AccountKind.EXPENSE) continue
            val legCurrency = posting.amount.currency
            if (currency != null && legCurrency != currency) continue
            val sum = higCheckedAdd(totals[legCurrency] ?: 0L, posting.amount.minorUnits) ?: return emptyList()
            totals[legCurrency] = sum
        }
    }
    return totals
        .map { (legCurrency, sum) -> HigDayNetExpense(legCurrency.code, legCurrency.precision, sum) }
        .sortedWith(compareBy({ total -> total.currencyCode }, { total -> total.precision }))
}

/**
 * The day header's right text: each currency's exact net expense, §12.5's `{金额} {币种}` with spend
 * negative, joined by ` · ` when several currencies meet. `null` when nothing may be stated.
 */
internal fun higDayNetExpenseText(
    rows: List<LedgerEntryRow>,
    catalog: LedgerCatalog?,
    target: CurrencyUnit? = null,
): String? {
    val totals = higDayNetExpenses(rows, catalog, target)
    if (totals.isEmpty()) return null
    return totals.joinToString(" · ") { total ->
        presentationAmountText(higDisplayedSpend(total.netExpenseMinorUnits), CurrencyUnit(total.currencyCode, total.precision))
    }
}

/**
 * §12.5 「支出为负」: the fold's spend-positive net is displayed with the opposite sign. `Long.MIN_VALUE`
 * keeps its own magnitude instead of overflowing into an unchanged (and wrongly signed) value.
 */
internal fun higDisplayedSpend(netExpenseMinorUnits: Long): Long = if (netExpenseMinorUnits == Long.MIN_VALUE) Long.MAX_VALUE else -netExpenseMinorUnits

/** The checked add the fold needs; a `null` result is the fail-closed signal, never a wrapped value. */
private fun higCheckedAdd(
    left: Long,
    right: Long,
): Long? {
    if (right > 0 && left > Long.MAX_VALUE - right) return null
    if (right < 0 && left < Long.MIN_VALUE - right) return null
    return left + right
}

/**
 * The HIG home tab (spec §10.1 items 1–5 and 7–9; D-S3-2-2, D-S3-2-6): the large title with the
 * 「{账本} · {期间}」 subtitle, the period switch, the summary card, the search field, then the flow
 * grouped per reporting day with each day's net expense, the empty state and the page footer.
 *
 * Data comes from the SAME projections the P8 home consumes — `MonthlyActivity.currencies[]` through
 * [higSummaryPresentation], `homeRowAndroidPresentationFor` for the rows, `p8GroupByDay` for the day
 * buckets, `p8ShowsEmptyLedger` for the empty voice — so the two design families cannot disagree about
 * the ledger. No new read, no new fold of a summary figure, no DDL (D-S3-2-3/D-S3-2-11).
 *
 * D-S3-2-6: this list is the one surface that scrolls THROUGH the shell's chrome. It is composed inside
 * `HigShell`'s uninset content slot (`contentChromeInset = false`) and pads its own first and last item
 * by the toolbar height and the Tab-bar/FAB clearance, so the rows are sampled by the glass layer while
 * scrolling and still start clear of the toolbar at rest.
 *
 * The list state is hoisted here exactly like the P8 screen's: the host registers it (the sampler source)
 * and a returning push consumes its one-shot restore.
 */
@Composable
internal fun HigHomeScreen(
    state: LedgerCurrentState,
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
    onRegisterListState: ((LazyListState) -> Unit)? = null,
    catalogSnapshot: CatalogSnapshotView? = null,
    ledgerCatalog: LedgerCatalog? = null,
    onOpenLedgerPicker: (() -> Unit)? = null,
) {
    val tokens = LocalUiTokens.current
    val masked = LocalAmountMask.current
    val profile = LocalUiPresentationProfile.current
    val listState = rememberLazyListState()
    LaunchedEffect(onRegisterListState) { onRegisterListState?.invoke(listState) }
    val pendingRestore = restoreScrollTo
    LaunchedEffect(pendingRestore) {
        if (pendingRestore != null) {
            runCatching { listState.scrollToItem(pendingRestore.firstVisibleItemIndex, pendingRestore.firstVisibleItemScrollOffset) }
            onScrollRestored()
        }
    }
    val flow = flowRowsForDisplay(flowRows, monthlyReloadRequired)
    val dayGroups = remember(flow) { flow?.let { view -> p8GroupByDay(view.rows) }.orEmpty() }
    val collapsedDays = remember(state.ledgerId) { mutableStateMapOf<LocalDate, Boolean>() }
    val emptyLedger = p8ShowsEmptyLedger(state.transactionTotal)
    val monthLabel = (selectedMonth ?: resolvedCurrentMonth)?.toString() ?: "本月"
    val navigationBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding =
            PaddingValues(
                start = tokens.spacing.s16,
                end = tokens.spacing.s16,
                top = HIG_HOME_TOOLBAR_INSET,
                bottom = tokens.sizes.contentBottomInset + navigationBarBottom,
            ),
    ) {
        item(key = "large-title") {
            HigLargeTitle(
                title = HIG_HOME_TITLE,
                subtitle = "${state.ledgerId.value} · $monthLabel",
                onSubtitleClick = onOpenLedgerPicker,
            )
        }
        item(key = "period-switch") {
            val edges = monthStepEdges(selectedMonth, resolvedCurrentMonth, selectableMonths)
            HigPeriodSwitch(
                label = monthLabel,
                onPrevious = edges.previous?.let { month -> { onSelectMonth(month) } }?.takeIf { interactionsEnabled },
                onNext = edges.next?.let { month -> { onSelectMonth(month) } }?.takeIf { interactionsEnabled },
                onOpenCalendar = onOpenCalendar?.takeIf { interactionsEnabled },
            )
        }
        if (showMonthlyRegion && !emptyLedger) {
            item(key = "summary") {
                HigSummaryCard(
                    presentation = higSummaryPresentation(monthlyActivity, monthlyReloadRequired),
                    onReloadMonth =
                        if (monthlyReloadRequired) {
                            (selectedMonth ?: resolvedCurrentMonth)?.let { month -> { onSelectMonth(month) } }
                        } else {
                            null
                        },
                )
            }
        }
        if (p8SearchCapsuleVisible(onOpenSearch != null, interactionsEnabled)) {
            item(key = "search") {
                onOpenSearch?.let { open ->
                    HigSearchField(onClick = open, modifier = Modifier.padding(top = tokens.spacing.s12))
                }
            }
        }
        if (emptyLedger) {
            item(key = "empty") { HigEmptyLedger() }
        } else if (flow != null) {
            dayGroups.forEach { group ->
                item(key = "day-${group.date}") {
                    val expanded = collapsedDays[group.date] != true
                    HigDayHeader(
                        leftText = higDayHeaderText(group.date, group.count),
                        trailingText = higMaskedAmountNullable(higDayNetExpenseText(group.rows, ledgerCatalog), masked),
                        onToggle =
                            if (interactionsEnabled) {
                                {
                                    collapsedDays[group.date] = !expanded
                                }
                            } else {
                                null
                            },
                        toggleLabel = if (expanded) HIG_DAY_COLLAPSE_LABEL else HIG_DAY_EXPAND_LABEL,
                    )
                }
                if (collapsedDays[group.date] != true) {
                    items(group.rows, key = { row -> row.transactionId.value }) { row ->
                        val androidRow = homeRowAndroidPresentationFor(profile, row, catalogSnapshot, ledgerCatalog)
                        if (androidRow != null) {
                            HigEntryRow(
                                row = row,
                                presentation = androidRow,
                                onSelectTransaction = onSelectTransaction,
                                interactionsEnabled = interactionsEnabled,
                                onSampleScroll = onSampleScroll,
                            )
                        } else {
                            HigCurrentVersionRow(row = row, accountNames = state.accountNames, masked = masked)
                        }
                    }
                }
            }
            item(key = "flow-footer") {
                HigFlowFooterRow(flow = flow, onLoadMore = onLoadMore, onRetryLoadMore = onRetryLoadMore)
            }
        } else {
            items(state.transactions, key = { row -> row.transactionId.value }) { row ->
                HigCurrentVersionRow(row = row, accountNames = state.accountNames, masked = masked)
            }
        }
    }
}

/**
 * The one-shot restore slot's text: a `null` day total and the masked projection pass straight through, so
 * the header either states a real masked amount or states nothing at all.
 */
internal fun higMaskedAmountNullable(
    text: String?,
    masked: Boolean,
): String? = text?.let { value -> higMaskedAmount(value, masked) }

/** The empty-ledger voice of §9.22, reusing the frozen P8 copy word for word. */
@Composable
private fun HigEmptyLedger() {
    val tokens = LocalUiTokens.current
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = tokens.spacing.s24, vertical = HIG_EMPTY_STATE_VERTICAL_PADDING),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier =
                Modifier
                    .size(HIG_EMPTY_STATE_ICON_BOX)
                    .clip(RoundedCornerShape(HIG_EMPTY_STATE_ICON_RADIUS))
                    .background(tokens.fill3),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = HigIcons.inbox,
                contentDescription = null,
                tint = tokens.label2,
                modifier = Modifier.size(HIG_EMPTY_STATE_ICON),
            )
        }
        Spacer(Modifier.height(tokens.spacing.s16))
        Text(text = HIG_EMPTY_LEDGER_TITLE, style = tokens.type.headline, color = tokens.label)
        Spacer(Modifier.height(tokens.spacing.s4))
        Text(text = HIG_EMPTY_LEDGER_BODY, style = tokens.type.subhead, color = tokens.label2)
    }
}

/** The flow footer row: loading, the scroll-end trigger or the explicit retry. */
@Composable
private fun HigFlowFooterRow(
    flow: FlowRowsView,
    onLoadMore: () -> Unit,
    onRetryLoadMore: () -> Unit,
) {
    val tokens = LocalUiTokens.current
    Column(Modifier.fillMaxWidth().padding(top = tokens.spacing.s12)) {
        when (higFlowFooter(flow)) {
            HigFlowFooter.NONE -> Unit
            HigFlowFooter.LOADING -> Text(text = HIG_FLOW_LOADING_TEXT, style = tokens.type.footnote, color = tokens.label2)
            HigFlowFooter.FETCH_MORE -> {
                LaunchedEffect(flow.rows.size, flow.nextCursor) { onLoadMore() }
                Text(text = HIG_FLOW_LOADING_TEXT, style = tokens.type.footnote, color = tokens.label2)
            }
            HigFlowFooter.RETRY ->
                HigButton(
                    text = HIG_FLOW_RETRY_TEXT,
                    onClick = onRetryLoadMore,
                    variant = HigButtonVariant.Gray,
                    size = HigButtonSize.Medium,
                )
        }
    }
}

/**
 * The bounded current-state fallback row (the branch a not-loaded monthly cycle renders, G1/R-Q06-4).
 * It reuses the existing P8 projections for the header and the exact amount lines, so the fallback states
 * the same values the P8 surface would; only the material is HIG.
 */
@Composable
private fun HigCurrentVersionRow(
    row: CurrentVersionRow,
    accountNames: Map<AccountId, String>,
    masked: Boolean,
) {
    val tokens = LocalUiTokens.current
    val header = currentRowAndroidHeader(row.kind, row.occurredAt)
    val amountLines =
        row.postings.map { posting ->
            currentRowAndroidAmountLine(
                accountNames[posting.accountId] ?: posting.accountId.value,
                posting.amount.minorUnits,
                posting.amount.currency,
            )
        }
    val maskedLines = amountLines.map { line -> higMaskedAmount(line, masked) }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = tokens.spacing.s8)
                .semantics { contentDescription = currentRowAndroidContentDescription(header, maskedLines) },
    ) {
        Text(text = header, style = tokens.type.body, color = tokens.label, maxLines = 2)
        maskedLines.forEach { line ->
            Text(text = line, style = tokens.type.footnote, color = tokens.label2)
        }
    }
}
