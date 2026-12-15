package com.unifiedledger.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.CurrentVersionRow
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.presentationAmountText
import com.unifiedledger.application.presentationWallClockText
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.hig.screens.HigHomeScreen
import com.unifiedledger.ui.theme.LocalUiDesignFamily
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.UiDesignFamily
import kotlinx.datetime.YearMonth

/**
 * Home tab content (D-122): the authoritative current state rendered as-is. An empty
 * ledger shows the empty state; a non-empty ledger shows the current transaction list and
 * per-account per-currency balances with display signs. The new-expense entry point lives
 * in the shell's floating action button, not in this content.
 *
 * P7-03.C (D-145): when the composition root wires the ledger-view surface
 * ([showMonthlyRegion]) the home tab gains the unified month card (普通收入/净支出/结余 per
 * currency plus the month's transaction count; 结余 is never an account balance or cash flow),
 * the month selector over the frozen SelectMonth domain and the display-ordered flow list
 * (spec 4.2.5: statistics_at DESC → occurred_at DESC → transaction_id ASC) whose rows open the
 * read-only detail. `entryRows == null` keeps the pre-P7-03 row rendering for legacy facades.
 * Transactions whose statistics time lies after 本月 stay visible in the flow list (spec 6.2
 * residual boundary (c)).
 *
 * P7-03.D (F2) adds [monthlyReloadRequired]: the monthly payload is known to be absent after a
 * READ retry recovered a monthly failure, so the month region presents the explicit
 * 月度数据未加载——请重新选择月份 affordance instead of an empty month. [interactionsEnabled] is
 * `false` only for the retained read-failure surface (F1), which renders the same regions without
 * live clicks the reducer would absorb. G1: with [monthlyReloadRequired] the flow list falls back
 * to the fresh [LedgerCurrentState.transactions] projection instead of presenting the previous
 * cycle's [entryRows] as the current list (R-Q06-4).
 *
 * P7-05.C (D-156; spec sections 3.4/4.4): the recycle bin stayed ledger-scoped, so its entry is the
 * side drawer's 回收站 row (P8-00 b4b moved it there with 导出备份 under the 2026-11-06 hierarchy
 * ruling); this content no longer owns either affordance, and the flows behind them are unchanged.
 */
@Composable
fun P503OverviewScreen(
    state: LedgerCurrentState,
    showMonthlyRegion: Boolean = false,
    selectedMonth: YearMonth? = null,
    resolvedCurrentMonth: YearMonth? = null,
    selectableMonths: List<YearMonth> = emptyList(),
    monthlyActivity: MonthlyActivity? = null,
    monthlyReloadRequired: Boolean = false,
    /**
     * DEF-B (D-268): the bounded page state of the HOME flow list. `null` renders the bounded
     * current-state fallback (the same branch a not-loaded monthly cycle uses, G1).
     */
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
    // P8-00 b4b: search behaviour belongs to P8-02 and the calendar page to a later slice, so both
    // affordances render only when the host wires a destination (no dead region).
    onOpenSearch: (() -> Unit)? = null,
    onOpenCalendar: (() -> Unit)? = null,
    // S4-5c (spec §10.1 item 6/§12.4): the HIG home's two small gray browse keys (标签 / 商家). Null
    // renders no key, so an unwired graph offers neither a dead key nor a page it could never read. The
    // P8 body below never reads these parameters, so its output is unchanged.
    onOpenTags: (() -> Unit)? = null,
    onOpenMerchants: (() -> Unit)? = null,
    // P8-00 b3 (V-5 返回保滚动位): the position to restore (the state's sampled capture, consumed
    // by the reducer once applied) and the sampling callback the rows pass at click time. Null
    // restore / null sampler keep every pre-b3 call site compiling (no capture, no restore).
    restoreScrollTo: ListScrollPosition? = null,
    onScrollRestored: () -> Unit = {},
    onSampleScroll: (() -> ListScrollPosition?)? = null,
    // P8-00 b3: registers this screen's live LazyListState with the host (the sampler's source).
    // Null keeps every pre-b3 call site compiling (the host samples nothing).
    onRegisterListState: ((androidx.compose.foundation.lazy.LazyListState) -> Unit)? = null,
    // D-369 B (spec section 7.1): the authoritative catalog projection and the domain catalog the
    // Android row consumes through A's pure `projectHomeRow`. Both default to null, so every pre-B
    // call site keeps the legacy row byte-for-byte; a host that passes them gets the Android face
    // (note/single-category/business-type title, three badges plus the remaining count, one exact
    // line per real asset/liability leg). The domain catalog is the fallback name/kind authority —
    // without it the row states 未加载 instead of inventing amounts.
    catalogSnapshot: CatalogSnapshotView? = null,
    ledgerCatalog: LedgerCatalog? = null,
    // D-S3-2-9 (spec §10.1 item 2): the HIG large title's 「{账本} · {期间}」 line is the ledger-picker
    // entry. The host passes the SAME lambda the P8 ledger chip dispatches, and a null value renders no
    // live region on the HIG subtitle (the P8 body never reads this parameter, so its output is unchanged).
    onOpenLedgerPicker: (() -> Unit)? = null,
    // D-S3-2-3 / r1 P2-12: the ledger's configured currency, used by the HIG day totals as the preferred
    // currency (the "优先账本配置币种" half of the multi-currency rule). Null keeps the frozen fallback —
    // one currency as-is, several joined by ` · `. The P8 body never reads this parameter.
    targetCurrency: CurrencyUnit? = null,
    // D-376 batch 3B: the empty-month import hint's source month (the HIG home only). Null keeps the
    // P8 body and every pre-batch call site byte-identical.
    latestImportMonth: String? = null,
) {
    // D-S3-2-1 (spec §3.2): the design family dispatches INSIDE this screen, and the P8 body below is the
    // untouched original — the guard only wraps it (the `P503TabShell` guard's shape), so every P8 size,
    // order and presentation assertion stays byte-identical while the HIG family renders the §10.1 layout
    // from the SAME projections (D-S3-2-2).
    if (LocalUiDesignFamily.current == UiDesignFamily.HIG) {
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
            onOpenTags = onOpenTags,
            onOpenMerchants = onOpenMerchants,
            restoreScrollTo = restoreScrollTo,
            onScrollRestored = onScrollRestored,
            onSampleScroll = onSampleScroll,
            onRegisterListState = onRegisterListState,
            catalogSnapshot = catalogSnapshot,
            ledgerCatalog = ledgerCatalog,
            onOpenLedgerPicker = onOpenLedgerPicker,
            targetCurrency = targetCurrency,
            latestImportMonth = latestImportMonth,
        )
        return
    }
    val profile = LocalUiPresentationProfile.current
    // P8-00 b3 (V-5 返回保滚动位): the list state is HOISTED to the screen so the sampled
    // position and the restored one refer to the same state object. The restore fires once per
    // arriving position and immediately consumes it (the one-shot consume — a later unrelated
    // re-entry never replays a stale position).
    val listState = rememberLazyListState()
    LaunchedEffect(onRegisterListState) { onRegisterListState?.invoke(listState) }
    val pendingRestore = restoreScrollTo
    LaunchedEffect(pendingRestore) {
        if (pendingRestore != null) {
            runCatching { listState.scrollToItem(pendingRestore.firstVisibleItemIndex, pendingRestore.firstVisibleItemScrollOffset) }
            onScrollRestored()
        }
    }
    // G1 (R-Q06-4): a not-loaded monthly cycle must not present the previous cycle's flow rows as
    // the current list, so the fresh authoritative current-state projection is rendered instead.
    val flow = flowRowsForDisplay(flowRows, monthlyReloadRequired)
    // P8-00 b4b: the flow is presented per reporting day (spec section 2 首页). Grouping preserves
    // the port's display order. The header states the day's count only: the money fold needs the
    // ledger catalog on the presentation state, which it does not carry yet (registered residual).
    val dayGroups =
        remember(flow) {
            flow
                ?.let { p8GroupByDay(it.rows) }
                .orEmpty()
        }
    // Collapse state is a per-day view preference, not ledger state: absent = expanded. Keyed on the
    // ledger so a day collapsed in one ledger never arrives collapsed in another.
    val collapsedDays = remember(state.ledgerId) { mutableStateMapOf<kotlinx.datetime.LocalDate, Boolean>() }
    // Hoisted so the summary card keeps its page when it scrolls out of the lazy list and back.
    val summaryPagerState = rememberPagerState { P8SummaryPage.entries.size }
    // P8-00 b4f (D-307): the ledger-wide empty voice is keyed on the LEDGER transaction total,
    // not on the loaded flow page — a wired flow surface is never null, so keying on it made the
    // empty branch unreachable and a brand-new ledger showed the month card plus 流水 · 共 0 笔
    // instead of the empty state the baseline canvas documents.
    val emptyLedger = p8ShowsEmptyLedger(state.transactionTotal)
    // DEF-B (D-268): virtualization is the DEF-B fix — only visible rows compose. The header
    // (search, summary card, month row), the day groups, the page footer and the balances tail are
    // items of one LazyColumn, so a ledger of any size never materialises its rows as layout nodes.
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().padding(16.dp),
    ) {
        item {
            // P8-00 b4b (2026-11-06 hierarchy ruling): the ledger id and the low-frequency
            // 回收站/导出备份 entries LEFT this surface — the side drawer's 数据 group carries them.
            // P8-02 i2a (D7-4): the capsule is a LIVE affordance only when the host wired the
            // search surface AND this surface is interactive — the retained read-failure face (whose
            // reducer absorbs every interaction) renders neither the capsule nor a dead entry.
            if (p8SearchCapsuleVisible(onOpenSearch != null, interactionsEnabled)) {
                onOpenSearch?.let { open ->
                    P8SearchCapsule(onClick = open)
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
        // P8-00 b4g (D-307 follow-up): an empty ledger has nothing to summarise, so the summary card
        // is absent — the ledger-wide empty voice below is the only voice. This is what the E1s/01a#E1s
        // canvases draw; before it the device stacked "支出 — / 该月无交易" above
        // "账本为空，还没有任何交易。" and two screens' worth of nothing-to-report.
        if (showMonthlyRegion && !emptyLedger) {
            item {
                P8SummaryCard(
                    activity = monthlyActivity,
                    reloadRequired = monthlyReloadRequired,
                    pagerState = summaryPagerState,
                    onReloadMonth =
                        if (monthlyReloadRequired) {
                            (selectedMonth ?: resolvedCurrentMonth)?.let { month -> { onSelectMonth(month) } }
                        } else {
                            null
                        },
                )
                Spacer(Modifier.height(8.dp))
            }
        }
        // The month row owns the steps whether or not the monthly payload loaded: the steppers
        // follow the frozen SelectMonth domain edges (empty domain = both disabled).
        item {
            val edges = monthStepEdges(selectedMonth, resolvedCurrentMonth, selectableMonths)
            P8HomeMonthRow(
                monthLabel = (selectedMonth ?: resolvedCurrentMonth)?.toString() ?: "本月",
                onPrevious = edges.previous?.let { month -> { onSelectMonth(month) } }?.takeIf { interactionsEnabled },
                onNext = edges.next?.let { month -> { onSelectMonth(month) } }?.takeIf { interactionsEnabled },
                onOpenCalendar = onOpenCalendar?.takeIf { interactionsEnabled },
            )
            Spacer(Modifier.height(4.dp))
        }
        if (emptyLedger) {
            item {
                Text("账本为空，还没有任何交易。", style = MaterialTheme.typography.bodyLarge)
                Spacer(Modifier.height(4.dp))
                Text("点右下角 ＋ 记第一笔", style = MaterialTheme.typography.bodySmall)
            }
        } else if (flow != null) {
            item {
                Text("流水 · 共 ${flow.total} 笔", style = MaterialTheme.typography.titleMedium)
            }
            dayGroups.forEach { group ->
                item(key = "day-${group.date}") {
                    P8DayGroupHeader(
                        group = group,
                        expanded = collapsedDays[group.date] != true,
                        interactionsEnabled = interactionsEnabled,
                        onToggle = {
                            if (interactionsEnabled) {
                                collapsedDays[group.date] = collapsedDays[group.date] != true
                            }
                        },
                    )
                }
                if (collapsedDays[group.date] != true) {
                    items(group.rows, key = { it.transactionId.value }) { row ->
                        // D-369 B: the Android profile renders EVERY row through A's projection —
                        // with no catalog loaded it shows the projection's honest 未加载/读取失败
                        // state, never the legacy enum/UTC line. Only the LEGACY profile keeps the
                        // pre-B row (the helper decides on the profile alone).
                        val androidRow = homeRowAndroidPresentationFor(profile, row, catalogSnapshot, ledgerCatalog)
                        if (androidRow != null) {
                            LedgerEntryFlowRowAndroid(
                                androidRow = androidRow,
                                transactionId = row.transactionId,
                                onSelectTransaction = onSelectTransaction,
                                interactionsEnabled = interactionsEnabled,
                                onSampleScroll = onSampleScroll,
                            )
                        } else {
                            LedgerEntryFlowRow(row, state.accountNames, onSelectTransaction, interactionsEnabled, onSampleScroll)
                        }
                        HorizontalDivider()
                    }
                }
            }
            item(key = "flow-footer") {
                FlowFooter(flow, onLoadMore, onRetryLoadMore, profile)
                // D-369 B: the ACCOUNTS tab owns the balances; the Android first screen does not
                // repeat them under the flow list (LEGACY keeps the tail).
                if (homeShowsAccountBalancesTail(profile)) OverviewBalances(state)
            }
        } else if (showMonthlyRegion && flowLoadFailed) {
            item(key = "monthly-flow-failure") {
                Text("流水读取失败，请重试。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                if (onRetryMonthlyFlow != null) {
                    TextButton(onClick = onRetryMonthlyFlow) { Text("重试") }
                }
            }
        } else {
            item {
                Text("当前交易（最近 ${state.transactions.size} 笔，共 ${state.transactionTotal} 笔）", style = MaterialTheme.typography.titleMedium)
            }
            items(state.transactions, key = { it.transactionId.value }) { row ->
                if (androidTabPresentation(profile)) {
                    CurrentTransactionRowAndroid(row, state.accountNames)
                } else {
                    CurrentTransactionRow(row, state.accountNames)
                }
            }
            if (homeShowsAccountBalancesTail(profile)) {
                item {
                    OverviewBalances(state)
                }
            }
        }
    }
}

/** The balances tail shared by both list branches (DEF-B keeps it an item, never a header). */
@Composable
private fun OverviewBalances(state: LedgerCurrentState) {
    Spacer(Modifier.height(8.dp))
    HorizontalDivider()
    Spacer(Modifier.height(8.dp))
    Text("账户余额", style = MaterialTheme.typography.titleMedium)
    state.balances.forEach { balance ->
        Text(
            "${state.accountNames[balance.accountId] ?: balance.accountId.value}（${balance.currency.code}）：" +
                formatMinorUnits(balance.displayMinorUnits, balance.currency.precision),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/**
 * DEF-B (D-268): the page footer. It composes only when the user reaches the end of the loaded
 * rows, so [onLoadMore] is a scroll-end trigger; the host keeps the single-flight guard. A failed
 * page keeps the loaded rows and offers an explicit retry (R-Q06-4: never an empty list).
 */
@Composable
private fun FlowFooter(
    view: FlowRowsView,
    onLoadMore: () -> Unit,
    onRetryLoadMore: () -> Unit,
    profile: UiPresentationProfile = UiPresentationProfile.LEGACY,
) {
    when (flowFooterForProfile(view, profile)) {
        null -> Unit
        FlowFooterState.LOADING -> Text("正在加载更多…", style = MaterialTheme.typography.bodySmall)
        FlowFooterState.RETRY -> TextButton(onClick = onRetryLoadMore) { Text("加载失败，点击重试") }
        FlowFooterState.FETCH_MORE -> {
            LaunchedEffect(view.rows.size, view.nextCursor) { onLoadMore() }
            Text("正在加载更多…", style = MaterialTheme.typography.bodySmall)
        }
        FlowFooterState.END -> Text("已到末页", style = MaterialTheme.typography.bodySmall)
    }
}

/**
 * One clickable flow row (P7-03.C): effective kind, statistics time (the R-Q06-2 bucket key)
 * and the current note, followed by the exact posting lines. The click opens the read-only
 * detail; TalkBack announces the affordance via the click label while the exact values stay
 * in the visible texts. [interactionsEnabled] is `false` only on the retained read-failure
 * surface, where the reducer absorbs the open-detail event: the row then renders without a dead
 * click affordance (F1).
 *
 * `internal` since P8-02 i2a: the search result surface renders the SAME row (D7-1 — the row is
 * reused as-is, with no merchant/tag badge projection), so one row implementation serves both
 * lists.
 */
@Composable
internal fun LedgerEntryFlowRow(
    row: LedgerEntryRow,
    accountNames: Map<AccountId, String>,
    onSelectTransaction: (TransactionId) -> Unit,
    interactionsEnabled: Boolean,
    onSampleScroll: (() -> ListScrollPosition?)? = null,
    // The exact-amount formatter for BOTH the visible posting lines and the TalkBack label. The
    // default is the legacy [formatMinorUnits] (callers outside the P806 drilldown render exactly
    // as before); the drilldown passes [p806MinorUnitsText], which is exact at Long.MIN_VALUE.
    amountText: (Long, Int) -> String = ::formatMinorUnits,
) {
    // D-369 B / 规格 §7.1 共享流水行契约: this row is shared by HOME, the search result list and
    // the report drilldown. Reading the profile HERE gives every caller the right copy without
    // touching those surfaces: LEGACY keeps the pre-B text byte-for-byte, ANDROID shows the Chinese
    // business name and the local statistics time with each posting's own account, exact signed
    // amount and currency code (the caller's amountText still formats the numbers).
    val profile = LocalUiPresentationProfile.current
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(enabled = interactionsEnabled, onClickLabel = "查看交易详情") {
                    // P8-00 b3 (V-5): the HOME list position is sampled synchronously at click
                    // time and rides the open-detail event; no async write-back hop exists.
                    onSampleScroll?.invoke()
                    onSelectTransaction(row.transactionId)
                }
                // C04 (spec 6.4): the flow row announces as one node carrying the effective
                // kind, the statistics time and every exact posting value with sign, account
                // name and currency code — the ordered list's values stay TalkBack-reachable.
                .semantics { contentDescription = flowRowContentDescriptionFor(profile, row, accountNames, amountText) }
                .padding(vertical = 4.dp),
    ) {
        Text(
            flowRowHeaderText(profile, row),
            style = MaterialTheme.typography.bodyMedium,
        )
        row.postings.forEach { posting ->
            Text(
                // The same line builder the TalkBack label uses, so the visible value and the
                // announced value can never diverge.
                flowRowPostingLineText(
                    accountNames[posting.accountId] ?: posting.accountId.value,
                    posting.amount.minorUnits,
                    posting.amount.currency.precision,
                    posting.amount.currency.code,
                    amountText,
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/**
 * D-369 B (spec section 7.1): one HOME flow row as the Android profile renders it. The visible
 * texts and the TalkBack sentence come from the same [HomeRowAndroidPresentation], so the announced
 * and the displayed values cannot diverge:
 *
 * - the main title follows §4.7 (note → single resolved category → Chinese business type);
 * - each category badge is `#` + its path-aware display name, capped at three with 「其余 N 个」;
 * - every real asset/liability leg is its own exact `account ±amount CODE` line — a transfer or a
 *   mixed payment is never folded into one net figure and currencies never combine;
 * - the statistics time is the day-group key and stays visible; the full posting detail (including
 *   the hidden counterparty legs) remains on the detail page, which this row still opens.
 *
 * The badge colour is A's stable `CategoryId` slot over `P8Palette.categoryTints` for recognition
 * only: the badge text carries the category fact, so colour is never the only signal.
 */
@Composable
internal fun LedgerEntryFlowRowAndroid(
    androidRow: HomeRowAndroidPresentation,
    transactionId: TransactionId,
    onSelectTransaction: (TransactionId) -> Unit,
    interactionsEnabled: Boolean,
    onSampleScroll: (() -> ListScrollPosition?)? = null,
) {
    val palette = LocalUiTokens.current
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(enabled = interactionsEnabled, onClickLabel = "查看交易详情") {
                    onSampleScroll?.invoke()
                    onSelectTransaction(transactionId)
                }.semantics { contentDescription = homeRowAndroidContentDescription(androidRow) }
                .padding(vertical = 6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                androidRow.title,
                style = MaterialTheme.typography.bodyLarge,
                color = palette.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                androidRow.statisticsText,
                style = MaterialTheme.typography.labelSmall,
                color = palette.onSurfaceVariant,
            )
        }
        if (androidRow.categoryBadges.isNotEmpty() || androidRow.remainingBadgesText != null || androidRow.hasUnclassified) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                androidRow.categoryBadges.forEach { badge ->
                    val tint = palette.categoryTints[homeBadgeTintSlot(badge.categoryId, palette.categoryTints.size)]
                    Surface(color = tint, shape = RoundedCornerShape(percent = 50)) {
                        Text(
                            homeBadgeText(badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.categoryGlyph,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                androidRow.remainingBadgesText?.let { remaining ->
                    Text(remaining, style = MaterialTheme.typography.labelSmall, color = palette.onSurfaceVariant)
                }
                if (androidRow.hasUnclassified) {
                    Text("未分类", style = MaterialTheme.typography.labelSmall, color = palette.onSurfaceVariant)
                }
            }
        }
        if (androidRow.amountLines.isNotEmpty()) {
            androidRow.amountLines.forEach { line ->
                Text(
                    "${line.accountName} ${line.amount.text}",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onSurface,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        } else {
            androidRow.amountAbsenceText?.let { absence ->
                Text(absence, style = MaterialTheme.typography.bodySmall, color = palette.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun CurrentTransactionRowAndroid(
    row: CurrentVersionRow,
    accountNames: Map<AccountId, String>,
) {
    val header = currentRowAndroidHeader(row.kind, row.occurredAt)
    val amountLines =
        row.postings.map { posting ->
            currentRowAndroidAmountLine(
                accountNames[posting.accountId] ?: posting.accountId.value,
                posting.amount.minorUnits,
                posting.amount.currency,
            )
        }
    val palette = LocalUiTokens.current
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                // D-369 B: the same values the row shows are the announced sentence; no enum
                // constant, no bare UTC instant, and no currency-less number.
                .semantics { contentDescription = currentRowAndroidContentDescription(header, amountLines) },
    ) {
        Text(header, style = MaterialTheme.typography.bodyMedium, color = palette.onSurface)
        amountLines.forEach { line ->
            Text(line, style = MaterialTheme.typography.bodySmall, color = palette.onSurface)
        }
    }
}

@Composable
private fun CurrentTransactionRow(
    row: CurrentVersionRow,
    accountNames: Map<AccountId, String>,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Text(
            "${row.kind} · ${presentationWallClockText(row.occurredAt)}",
            style = MaterialTheme.typography.bodyMedium,
        )
        row.postings.forEach { posting ->
            Text(
                "${accountNames[posting.accountId] ?: posting.accountId.value} " +
                    presentationAmountText(posting.amount.minorUnits, posting.amount.currency),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
