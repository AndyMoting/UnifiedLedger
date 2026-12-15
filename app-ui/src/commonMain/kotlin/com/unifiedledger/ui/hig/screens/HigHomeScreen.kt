package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.CurrentVersionRow
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.OrdinaryFlowClassification
import com.unifiedledger.application.presentationAmountText
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.FlowFooterState
import com.unifiedledger.ui.FlowRowsView
import com.unifiedledger.ui.LedgerEntryFlowRow
import com.unifiedledger.ui.ListScrollPosition
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalUiPresentationProfile
import com.unifiedledger.ui.MonthlyRegionState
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
import com.unifiedledger.ui.miuix.MIUIX_SHELL_BOTTOM_INSET
import com.unifiedledger.ui.miuix.MIUIX_SHELL_TOP_INSET
import com.unifiedledger.ui.miuix.MiuixTextKey
import com.unifiedledger.ui.monthStepEdges
import com.unifiedledger.ui.monthlyRegionState
import com.unifiedledger.ui.p8GroupByDay
import com.unifiedledger.ui.p8SearchCapsuleVisible
import com.unifiedledger.ui.p8ShowsEmptyLedger
import com.unifiedledger.ui.theme.LocalUiTokens
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The frozen first-tab word (D-374 item 7): the large title, the toolbar title and the push back label. */
internal const val HIG_HOME_TITLE: String = "首页"

/** §6.1 页面边距 16 on both sides; the day-collapse words are the existing P8 day-header labels. */
private val HIG_DAY_COLLAPSE_LABEL = "折叠当天的流水"
private val HIG_DAY_EXPAND_LABEL = "展开当天的流水"

/** The existing flow-footer copy (`FlowFooter`'s two lines); the HIG footer states the same two facts. */
internal const val HIG_FLOW_LOADING_TEXT: String = "正在加载更多…"
internal const val HIG_FLOW_RETRY_TEXT: String = "加载失败"
internal const val HIG_FLOW_MONTH_FAILED_TEXT: String = "流水读取失败，请重试。"
internal const val HIG_FLOW_RETRY_KEY_TEXT: String = "重试"

/** The existing empty-ledger copy of the home surface (P8's two lines, byte for byte). */
internal const val HIG_EMPTY_LEDGER_TITLE: String = "账本为空，还没有任何交易。"
internal const val HIG_EMPTY_LEDGER_BODY: String = "点右下角 ＋ 记第一笔"

/** D-376 batch 3B: the empty-month import hint's one line. */
internal fun higLatestImportHintText(month: YearMonth): String = "最近导入在 $month"

/**
 * D-376 batch 3B: the clickable hint month, or null when the hint must not render. The hint only
 * exists on an EMPTY monthly region, only when the latest import month is a real member of the
 * selectable domain, and never when that month IS the current month (the period switch already
 * points there).
 */
internal fun higLatestImportHintMonth(
    latestImportMonth: String?,
    selectableMonths: List<YearMonth>,
    currentMonth: YearMonth?,
    monthlyRegionEmpty: Boolean,
): YearMonth? {
    if (!monthlyRegionEmpty) return null
    val parsed = higYearMonthKeyOrNull(latestImportMonth) ?: return null
    if (parsed !in selectableMonths) return null
    if (parsed == currentMonth) return null
    return parsed
}

/** The `YYYY-MM` key as a [YearMonth]; null for a missing or malformed key (never a guess). */
internal fun higYearMonthKeyOrNull(value: String?): YearMonth? {
    val parts = value?.trim()?.split('-') ?: return null
    if (parts.size != 2) return null
    val year = parts[0].toIntOrNull() ?: return null
    val monthNumber = parts[1].toIntOrNull() ?: return null
    if (monthNumber !in 1..12) return null
    return YearMonth(year, monthNumber)
}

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
 * The INPUT SET is the other half of that equivalence (r1 P1-3): the calendar's SQL only binds the
 * ordinary flow kinds (`SqlDelightP806SnapshotReader` `p806OrdinaryPostingTotals`), and
 * `MonthlyBuckets.aggregate` skips a non-ordinary row before touching its legs
 * (`if (!OrdinaryFlowClassification.isOrdinary(row.kind)) continue`). A stored-value spend or a prepaid
 * recognition may carry an `EXPENSE` leg, but it never reaches those ordinary totals, so it must not
 * reach this one either — otherwise the day header and the calendar page state different numbers for the
 * same day.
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
        // The ordinary-flow gate of MonthlyBuckets.aggregate: an adjustment / stored-value / prepaid row
        // contributes nothing even when one of its legs sits on an EXPENSE account.
        if (!OrdinaryFlowClassification.isOrdinary(row.kind)) continue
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
 * Whether the day at [isOldestGroup] may state its net expense, given the loaded page set (r1 P2-6).
 *
 * The flow pages arrive newest-first, so while [hasMorePages] holds the OLDEST loaded day group may still
 * be extended by the next page: its sum is a partial sum that would change under the reader and would
 * read as a final figure. That one group states only its `N 笔` count until the list is complete; every
 * other group is final because all its rows were loaded together with the page that starts it.
 */
internal fun higDayShowsTotal(
    hasMorePages: Boolean,
    isOldestGroup: Boolean,
): Boolean = !(hasMorePages && isOldestGroup)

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
 * `HigShell`'s uninset content slot (`contentChromeInset = false`) and pads its own last item by the
 * Tab-bar/FAB clearance. B3: the top inset is a root padding + `clipToBounds()` (the HigAccountsScreen /
 * HigAnalysisScreen shape) so scrolled content never paints through the floating menu button.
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
    /** B1: the monthly flow read failed; show an explicit failure + retry, never the whole ledger. */
    flowLoadFailed: Boolean = false,
    /** B1: retry the monthly flow read. */
    onRetryMonthlyFlow: (() -> Unit)? = null,
    onLoadMore: () -> Unit = {},
    onRetryLoadMore: () -> Unit = {},
    onSelectTransaction: (TransactionId) -> Unit = {},
    onSelectMonth: (YearMonth) -> Unit = {},
    interactionsEnabled: Boolean = true,
    onOpenSearch: (() -> Unit)? = null,
    onOpenCalendar: (() -> Unit)? = null,
    // S4-5c (spec §10.1 item 6/§12.4; D-S4-5c-3): the two small gray keys under the search field. Each
    // one opens the read-only browse page of its own catalog namespace; null renders no key, so an
    // unwired graph offers neither a dead key nor a page it could never read.
    onOpenTags: (() -> Unit)? = null,
    onOpenMerchants: (() -> Unit)? = null,
    restoreScrollTo: ListScrollPosition? = null,
    onScrollRestored: () -> Unit = {},
    onSampleScroll: (() -> ListScrollPosition?)? = null,
    onRegisterListState: ((LazyListState) -> Unit)? = null,
    catalogSnapshot: CatalogSnapshotView? = null,
    ledgerCatalog: LedgerCatalog? = null,
    onOpenLedgerPicker: (() -> Unit)? = null,
    /**
     * D-S3-2-3's 「优先账本配置币种」 (r1 P2-12): the ledger's configured currency, taken from the host's
     * `P503LedgerFacade.currency`. Non-null restricts every day total to that currency; null (an unwired
     * composition) falls back to the frozen rule — one currency as-is, several joined by ` · `.
     */
    targetCurrency: CurrencyUnit? = null,
    /**
     * D-376 batch 3B: the latest import-created transaction's `YYYY-MM`. When the current month is
     * empty and this month is selectable (and not the current month), a subtle clickable hint next
     * to the summary card offers the jump. Null renders nothing.
     */
    latestImportMonth: String? = null,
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
    // r1 P2-5: the reload affordance and its copy are decided from ONE fact — a resolvable month cursor —
    // so the card never instructs a re-selection the screen does not offer.
    val reloadMonth = selectedMonth ?: resolvedCurrentMonth
    // D-376 batch 3B: the hint is conditioned on the SAME empty-month projection the summary card
    // reads, and only exists inside the monthly region the card occupies.
    val latestImportHintMonth =
        higLatestImportHintMonth(
            latestImportMonth = latestImportMonth,
            selectableMonths = selectableMonths,
            currentMonth = resolvedCurrentMonth,
            monthlyRegionEmpty =
                showMonthlyRegion &&
                    !emptyLedger &&
                    monthlyRegionState(monthlyActivity, reloadRequired = monthlyReloadRequired) == MonthlyRegionState.EMPTY_MONTH,
        )
    val navigationBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        state = listState,
        modifier =
            Modifier
                .fillMaxSize()
                .padding(top = MIUIX_SHELL_TOP_INSET)
                .clipToBounds(),
        // §6.1 page edge 16 is owned ONCE, by each element (r1 P2-2): the list reserves only the vertical
        // chrome (the Tab-bar/FAB clearance at the bottom; the top inset is the clipped root padding
        // above), and every row/card/header applies its own §9/§10 side margin, so a page edge stays 16
        // instead of stacking to 32/40.
        contentPadding =
            PaddingValues(
                bottom = MIUIX_SHELL_BOTTOM_INSET + navigationBarBottom,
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
                    presentation =
                        higSummaryPresentation(
                            activity = monthlyActivity,
                            reloadRequired = monthlyReloadRequired,
                            reloadPossible = reloadMonth != null,
                        ),
                    onReloadMonth = if (monthlyReloadRequired) reloadMonth?.let { month -> { onSelectMonth(month) } } else null,
                )
            }
        }
        val hintMonth = latestImportHintMonth
        if (hintMonth != null && interactionsEnabled) {
            item(key = "latest-import-hint") {
                MiuixTextKey(
                    text = higLatestImportHintText(hintMonth),
                    onClick = { onSelectMonth(hintMonth) },
                    modifier = Modifier.padding(horizontal = tokens.spacing.s16),
                )
            }
        }
        if (p8SearchCapsuleVisible(onOpenSearch != null, interactionsEnabled)) {
            item(key = "search") {
                onOpenSearch?.let { open ->
                    HigSearchField(
                        onClick = open,
                        modifier = Modifier.padding(start = tokens.spacing.s16, end = tokens.spacing.s16, top = tokens.spacing.s12),
                    )
                }
            }
        }
        // S4-5c (spec §10.1 item 6/§12.4; D-S4-5c-3): the two small browse keys sit AFTER the
        // search field and BEFORE the day groups. 2026-12-12 外观迁移（D-375）：两枚键从旧族灰色胶囊
        // 换成组件库的文字键（无底色、主色字），文案与「只有接了线的入口才显示」的门都不变。
        if (higBrowseKeysVisible(onOpenTags, onOpenMerchants, interactionsEnabled)) {
            item(key = "browse-entries") {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(start = tokens.spacing.s16, end = tokens.spacing.s16, top = tokens.spacing.s12),
                    horizontalArrangement = Arrangement.spacedBy(tokens.spacing.s8),
                ) {
                    onOpenTags
                        ?.takeIf { interactionsEnabled }
                        ?.let { open ->
                            MiuixTextKey(
                                text = HIG_BROWSE_TAGS_TITLE,
                                onClick = open,
                            )
                        }
                    onOpenMerchants
                        ?.takeIf { interactionsEnabled }
                        ?.let { open ->
                            MiuixTextKey(
                                text = HIG_BROWSE_MERCHANTS_TITLE,
                                onClick = open,
                            )
                        }
                }
            }
        }
        if (emptyLedger) {
            item(key = "empty") { HigEmptyLedger() }
        } else if (flow != null) {
            // B1: an empty month already states 该月无交易 in the summary card; do not repeat a
            // 「流水 · 共 0 笔」 heading under it.
            if (flow.rows.isNotEmpty()) {
                // §10.1 does not list a 「流水 · 共 N 笔」 row, but the device ready contract does: the
                // instrumentation suite proves the home rendered with `LedgerReadyCopy.PREFIXES`
                // (账本为空 / 流水 · 共  / 当前交易（最近), which mirrors the Python guard's READY_MARKERS. The
                // existing P8 line is therefore kept verbatim from `P503OverviewScreen` — no new copy — so a
                // non-empty HIG home still satisfies the readiness probe instead of timing out. Registered as a
                // deliberate deviation from §10.1's list.
                item(key = "flow-header") {
                    HigFlowSectionHeader(text = "流水 · 共 ${flow.total} 笔")
                }
                val hasMorePages = flow.nextCursor != null
                dayGroups.forEachIndexed { index, group ->
                    item(key = "day-${group.date}") {
                        val expanded = collapsedDays[group.date] != true
                        val showTotal = higDayShowsTotal(hasMorePages = hasMorePages, isOldestGroup = index == dayGroups.lastIndex)
                        HigDayHeader(
                            leftText = higDayHeaderText(group.date, group.count),
                            trailingText =
                                if (showTotal) {
                                    higMaskedAmountNullable(higDayNetExpenseText(group.rows, ledgerCatalog, targetCurrency), masked)
                                } else {
                                    null
                                },
                            modifier = Modifier.padding(horizontal = tokens.spacing.s16),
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
                                // The HIG family is paired with the ANDROID display profile; a composition that
                                // pairs it with LEGACY (no production root does) has no Android row projection,
                                // so it falls back to the existing legacy row for the SAME LedgerEntryRow. The
                                // bounded current-state row below is a different data type and is never fed one
                                // of these rows (r1 P1-1).
                                LedgerEntryFlowRow(
                                    row = row,
                                    accountNames = state.accountNames,
                                    onSelectTransaction = onSelectTransaction,
                                    interactionsEnabled = interactionsEnabled,
                                    onSampleScroll = onSampleScroll,
                                )
                            }
                        }
                    }
                }
                item(key = "flow-footer") {
                    HigFlowFooterRow(
                        flow = flow,
                        onLoadMore = onLoadMore,
                        onRetryLoadMore = onRetryLoadMore,
                        modifier = Modifier.padding(horizontal = tokens.spacing.s16),
                    )
                }
            }
        } else if (showMonthlyRegion && flowLoadFailed) {
            // B1: a failed monthly flow read is explicit and retryable; it never falls back to the
            // whole-ledger current-state list.
            item(key = "flow-failure") {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s12)) {
                    Text(
                        text = HIG_FLOW_MONTH_FAILED_TEXT,
                        style = tokens.type.footnote,
                        color = MiuixTheme.colorScheme.error,
                    )
                    onRetryMonthlyFlow?.let { retry ->
                        MiuixTextKey(
                            text = HIG_FLOW_RETRY_KEY_TEXT,
                            onClick = retry,
                        )
                    }
                }
            }
        } else {
            // The bounded current-state branch states the same P8 line verbatim, so the readiness probe
            // (「当前交易（最近 」) also matches when the monthly payload has not been loaded (R-Q06-4).
            item(key = "current-header") {
                HigFlowSectionHeader(
                    text = "当前交易（最近 ${state.transactions.size} 笔，共 ${state.transactionTotal} 笔）",
                )
            }
            items(state.transactions, key = { row -> row.transactionId.value }) { row ->
                HigCurrentVersionRow(
                    row = row,
                    accountNames = state.accountNames,
                    masked = masked,
                    modifier = Modifier.padding(horizontal = tokens.spacing.s16),
                )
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

/**
 * The flow section header: the existing P8 section line, rendered in the HIG `headline` role (the token
 * layer's section-title role) with the §6.1 page edge the list no longer carries. No new copy.
 */
@Composable
private fun HigFlowSectionHeader(text: String) {
    val tokens = LocalUiTokens.current
    Text(
        text = text,
        style = tokens.type.headline,
        color = tokens.label,
        modifier = Modifier.fillMaxWidth().padding(start = tokens.spacing.s16, end = tokens.spacing.s16, top = tokens.spacing.s12),
    )
}

/** The flow footer row: loading, the scroll-end trigger or the explicit retry. */
@Composable
private fun HigFlowFooterRow(
    flow: FlowRowsView,
    onLoadMore: () -> Unit,
    onRetryLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUiTokens.current
    Column(modifier.fillMaxWidth().padding(top = tokens.spacing.s12)) {
        when (higFlowFooter(flow)) {
            HigFlowFooter.NONE -> Unit
            HigFlowFooter.LOADING -> Text(text = HIG_FLOW_LOADING_TEXT, style = tokens.type.footnote, color = tokens.label2)
            HigFlowFooter.FETCH_MORE -> {
                LaunchedEffect(flow.rows.size, flow.nextCursor) { onLoadMore() }
                Text(text = HIG_FLOW_LOADING_TEXT, style = tokens.type.footnote, color = tokens.label2)
            }
            HigFlowFooter.RETRY ->
                // 2026-12-12 外观迁移（D-375）：手动续页的失败重试从旧族灰键换成组件库文字键，
                // D-375 第 13 条：加载失败文案只陈述状态，重试入口由下面那枚「重试」键承担。
                MiuixTextKey(
                    text = HIG_FLOW_RETRY_TEXT,
                    onClick = onRetryLoadMore,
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
    modifier: Modifier = Modifier,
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
            modifier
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
