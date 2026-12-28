package com.unifiedledger.ui.shell

import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.presentationAmountText
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.Generation
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

internal const val DARK_LEDGER_DAY_COUNT_MASKED_TEXT: String = "笔数已隐藏"

/** Geometry of one row inside its statistics-day rounded container. */
internal enum class DarkLedgerFlowCardEdge {
    SINGLE,
    FIRST,
    MIDDLE,
    LAST,
}

/** Visible day header inside the single daily flow list; amounts come from the monthly snapshot. */
internal data class DarkLedgerDayHeader(
    val date: LocalDate,
    val label: String,
    val netExpenseText: String?,
    val countText: String?,
)

/** One lazy item of the single daily flow list; every row keeps its own stable key. */
internal sealed interface DarkLedgerFlowItem {
    val key: String

    data class DayHeader(
        val header: DarkLedgerDayHeader,
    ) : DarkLedgerFlowItem {
        override val key: String get() = "day-${header.date}"
    }

    data class Entry(
        val item: DarkLedgerEntryItem,
        val edge: DarkLedgerFlowCardEdge,
    ) : DarkLedgerFlowItem {
        override val key: String get() = item.transactionId.value
    }
}

/**
 * Projects one day header from the whole-day ordinary snapshot. The net expense is never summed
 * from loaded rows, and the whole-day count is only shown once every row of that day is loaded.
 */
internal fun darkLedgerDayHeaderModel(
    date: LocalDate,
    summary: DarkLedgerDaySummary?,
    loadedCount: Int,
    masked: Boolean,
): DarkLedgerDayHeader {
    val label = "${date.monthNumber}月${date.dayOfMonth}日"
    val currencies = summary?.currencies.orEmpty()
    val netExpenseText =
        if (currencies.isEmpty()) {
            null
        } else {
            currencies.joinToString(" · ") { row ->
                val amount = darkDisplayAmount(presentationAmountText(row.netExpenseMinorUnits, row.currency), masked)
                "净支出 $amount"
            }
        }
    val countText =
        if (summary != null && loadedCount == summary.transactionCount) {
            if (masked) DARK_LEDGER_DAY_COUNT_MASKED_TEXT else "${summary.transactionCount} 笔"
        } else {
            null
        }
    return DarkLedgerDayHeader(
        date = date,
        label = label,
        netExpenseText = netExpenseText,
        countText = countText,
    )
}

internal fun darkLedgerDayHeaderText(header: DarkLedgerDayHeader): String = listOfNotNull(header.label, header.netExpenseText, header.countText).joinToString(" · ")

/** Merges pages by transaction id (never duplicating a row) and re-applies display order. */
internal fun darkMergeLedgerFlowItems(
    existing: List<DarkLedgerEntryItem>,
    incoming: List<DarkLedgerEntryItem>,
): List<DarkLedgerEntryItem> {
    val byId = LinkedHashMap<TransactionId, DarkLedgerEntryItem>()
    for (item in existing) byId.putIfAbsent(item.transactionId, item)
    for (item in incoming) byId.putIfAbsent(item.transactionId, item)
    return darkSortEntryItemsForDisplay(byId.values.toList())
}

/**
 * Builds the single lazy list: one day header per statistics day followed by that day's rows,
 * each row telling the card renderer whether it is a single/first/middle/last row of the group.
 */
internal fun darkBuildLedgerFlowItems(
    items: List<DarkLedgerEntryItem>,
    daySummaries: List<DarkLedgerDaySummary>,
    masked: Boolean,
): List<DarkLedgerFlowItem> {
    val ordered = darkMergeLedgerFlowItems(emptyList(), items)
    if (ordered.isEmpty()) return emptyList()
    val summariesByDate = daySummaries.associateBy { it.date }
    val groups = LinkedHashMap<LocalDate, MutableList<DarkLedgerEntryItem>>()
    for (item in ordered) groups.getOrPut(item.statisticsDate) { ArrayList() }.add(item)
    val result = ArrayList<DarkLedgerFlowItem>()
    for ((date, dayItems) in groups) {
        result +=
            DarkLedgerFlowItem.DayHeader(
                darkLedgerDayHeaderModel(
                    date = date,
                    summary = summariesByDate[date],
                    loadedCount = dayItems.size,
                    masked = masked,
                ),
            )
        dayItems.forEachIndexed { index, item ->
            val edge =
                when {
                    dayItems.size == 1 -> DarkLedgerFlowCardEdge.SINGLE
                    index == 0 -> DarkLedgerFlowCardEdge.FIRST
                    index == dayItems.lastIndex -> DarkLedgerFlowCardEdge.LAST
                    else -> DarkLedgerFlowCardEdge.MIDDLE
                }
            result += DarkLedgerFlowItem.Entry(item = item, edge = edge)
        }
    }
    return result
}

// ---------------------------------------------------------------- page append guards

/** Identity captured when a month page request starts. */
internal data class DarkLedgerPageRequestToken(
    val loadSequence: Long,
    val dataVersion: Int,
    val ledgerGenerationKey: Int,
    val ledgerId: String,
    val month: YearMonth,
    val cursor: LedgerCurrentStateReadPort.LedgerFlowCursor,
    val runtimeGeneration: Generation?,
)

/** Identity observed when a page response lands; any divergence discards the stale response. */
internal data class DarkLedgerPageLandingState(
    val loadSequence: Long,
    val dataVersion: Int,
    val ledgerGenerationKey: Int,
    val ledgerId: String,
    val month: YearMonth?,
    val nextCursor: LedgerCurrentStateReadPort.LedgerFlowCursor?,
    val runtimeGeneration: Generation?,
    val runtimeGenerationCurrent: Boolean,
)

internal enum class DarkLedgerPageRejectReason {
    LOAD_SEQUENCE_CHANGED,
    DATA_VERSION_CHANGED,
    LEDGER_GENERATION_CHANGED,
    LEDGER_CHANGED,
    RUNTIME_GENERATION_CHANGED,
    MONTH_CHANGED,
    CURSOR_CHANGED,
}

internal sealed interface DarkLedgerPageAppendDecision {
    data object Apply : DarkLedgerPageAppendDecision

    data class Reject(
        val reason: DarkLedgerPageRejectReason,
    ) : DarkLedgerPageAppendDecision
}

internal fun darkLedgerPageAppendDecision(
    token: DarkLedgerPageRequestToken,
    landing: DarkLedgerPageLandingState,
): DarkLedgerPageAppendDecision =
    when {
        token.loadSequence != landing.loadSequence -> DarkLedgerPageAppendDecision.Reject(DarkLedgerPageRejectReason.LOAD_SEQUENCE_CHANGED)
        token.dataVersion != landing.dataVersion -> DarkLedgerPageAppendDecision.Reject(DarkLedgerPageRejectReason.DATA_VERSION_CHANGED)
        token.ledgerGenerationKey != landing.ledgerGenerationKey ->
            DarkLedgerPageAppendDecision.Reject(DarkLedgerPageRejectReason.LEDGER_GENERATION_CHANGED)
        token.ledgerId != landing.ledgerId -> DarkLedgerPageAppendDecision.Reject(DarkLedgerPageRejectReason.LEDGER_CHANGED)
        token.runtimeGeneration != landing.runtimeGeneration || !landing.runtimeGenerationCurrent ->
            DarkLedgerPageAppendDecision.Reject(DarkLedgerPageRejectReason.RUNTIME_GENERATION_CHANGED)
        token.month != landing.month -> DarkLedgerPageAppendDecision.Reject(DarkLedgerPageRejectReason.MONTH_CHANGED)
        token.cursor != landing.nextCursor -> DarkLedgerPageAppendDecision.Reject(DarkLedgerPageRejectReason.CURSOR_CHANGED)
        else -> DarkLedgerPageAppendDecision.Apply
    }

internal data class DarkLedgerPageFlowState(
    val items: List<DarkLedgerEntryItem>,
    val nextCursor: LedgerCurrentStateReadPort.LedgerFlowCursor?,
)

internal data class DarkLedgerPageApplyResult(
    val state: DarkLedgerPageFlowState,
    val accepted: Boolean,
    val errorMessage: String? = null,
)

/**
 * Pure page landing reducer: a stale response and a failed read both retain the already-loaded
 * pages (never an empty/partial list), while an accepted page is merged by transaction id.
 */
internal fun darkApplyLedgerPageResult(
    current: DarkLedgerPageFlowState,
    token: DarkLedgerPageRequestToken,
    landing: DarkLedgerPageLandingState,
    result: DarkLedgerPageResult,
): DarkLedgerPageApplyResult {
    if (darkLedgerPageAppendDecision(token, landing) != DarkLedgerPageAppendDecision.Apply) {
        return DarkLedgerPageApplyResult(state = current, accepted = false)
    }
    return when (result) {
        is DarkLedgerPageResult.Loaded ->
            DarkLedgerPageApplyResult(
                state =
                    DarkLedgerPageFlowState(
                        items = darkMergeLedgerFlowItems(current.items, result.items),
                        nextCursor = result.nextCursor,
                    ),
                accepted = true,
            )
        is DarkLedgerPageResult.Unavailable ->
            DarkLedgerPageApplyResult(state = current, accepted = true, errorMessage = result.message)
    }
}

/** Identity of the month data currently shown; background refreshes may keep it mounted. */
internal data class DarkLedgerLoadedScope(
    val ledgerId: String,
    val ledgerGenerationKey: Int,
    val runtimeGeneration: Generation?,
    val month: YearMonth,
)

/**
 * Keeps loaded ledger content mounted while a dataVersion/reload request re-reads the same
 * ledger, generation, runtime lease and month, so focused-day and scroll state survive the
 * refresh; any identity change falls back to the loading state instead of stale rows.
 */
internal fun darkLedgerKeepLoadedDuringRefresh(
    loaded: DarkLedgerLoadedScope?,
    ledgerId: String,
    ledgerGenerationKey: Int,
    runtimeGeneration: Generation?,
    requestedMonth: YearMonth?,
): Boolean =
    loaded != null &&
        loaded.ledgerId == ledgerId &&
        loaded.ledgerGenerationKey == ledgerGenerationKey &&
        loaded.runtimeGeneration == runtimeGeneration &&
        (requestedMonth == null || requestedMonth == loaded.month)

// ---------------------------------------------------------------- Today locate and focused day

/** One-shot Today locate request carried across a month switch until the target month lands. */
internal data class DarkTodayLocateRequest(
    val targetDate: LocalDate,
    val sequence: Long,
)

/** B06-T08: live clock resolution for a Today invocation and what the loaded month must do. */
internal data class DarkTodayLocateIntent(
    val targetDate: LocalDate,
    val targetMonth: YearMonth,
    val monthSwitchRequired: Boolean,
    val refreshRequired: Boolean,
)

internal fun darkLedgerResolveLiveToday(
    clockToday: LocalDate?,
    snapshotToday: LocalDate,
): LocalDate = clockToday ?: snapshotToday

internal fun darkLedgerTodayLocateIntent(
    clockToday: LocalDate?,
    data: DarkLedgerMonthData,
): DarkTodayLocateIntent {
    val targetDate = darkLedgerResolveLiveToday(clockToday, data.today)
    val targetMonth = YearMonth(targetDate.year, targetDate.month)
    return DarkTodayLocateIntent(
        targetDate = targetDate,
        targetMonth = targetMonth,
        monthSwitchRequired = data.month != targetMonth,
        refreshRequired = data.today != targetDate,
    )
}

/**
 * B10-T16 focused-day request sync with the shell's requested month. A newer month-only
 * navigation (requestedMonth differs from the focused day's month) supersedes the pending focus
 * instead of yanking the user back to the target month; a missing month lets the request seed it.
 */
internal sealed interface DarkLedgerFocusMonthSync {
    data object None : DarkLedgerFocusMonthSync

    data class RequestMonth(
        val month: YearMonth,
    ) : DarkLedgerFocusMonthSync

    data object ClearStaleFocus : DarkLedgerFocusMonthSync
}

internal fun darkLedgerFocusMonthSync(
    requestedFocusDate: LocalDate?,
    requestedMonth: YearMonth?,
): DarkLedgerFocusMonthSync {
    val targetDate = requestedFocusDate ?: return DarkLedgerFocusMonthSync.None
    val targetMonth = YearMonth(targetDate.year, targetDate.month)
    return when {
        requestedMonth == null -> DarkLedgerFocusMonthSync.RequestMonth(targetMonth)
        requestedMonth != targetMonth -> DarkLedgerFocusMonthSync.ClearStaleFocus
        else -> DarkLedgerFocusMonthSync.None
    }
}

/**
 * A terminal month-load failure clears the pending focused-day request only when that request
 * belongs to the failed month (or had no month constraint yet). A different month's failure must
 * not discard a still-valid request that is about to seed its own month.
 */
internal fun darkLedgerShouldClearFocusOnMonthFailure(
    requestedFocusDate: LocalDate?,
    requestedMonth: YearMonth?,
): Boolean {
    val targetDate = requestedFocusDate ?: return false
    val targetMonth = YearMonth(targetDate.year, targetDate.month)
    return requestedMonth == null || requestedMonth == targetMonth
}

/**
 * B06-T08: Today empty card quick-entry target retained until the refreshed month snapshot lands.
 * It survives the sheet closing after a successful write (dataVersion advanced) and is discarded
 * when the sheet closes without a write (cancel) or when dataVersion/midnight changes stale it.
 */
internal data class DarkTodayEmptyQuickEntryTarget(
    val date: LocalDate,
    val dataVersionAtLaunch: Int,
)

internal fun darkTodayEmptyQuickEntryTargetAfterSheet(
    target: DarkTodayEmptyQuickEntryTarget?,
    quickEntryActive: Boolean,
    dataVersion: Int,
): DarkTodayEmptyQuickEntryTarget? =
    when {
        target == null -> null
        quickEntryActive -> target
        dataVersion == target.dataVersionAtLaunch -> null
        else -> target
    }

internal fun darkTodayEmptyQuickEntryTargetReady(
    target: DarkTodayEmptyQuickEntryTarget?,
    quickEntryActive: Boolean,
    dataVersion: Int,
    snapshotFresh: Boolean,
    loadedToday: LocalDate,
): DarkTodayEmptyQuickEntryTarget? =
    target?.takeIf { candidate ->
        !quickEntryActive &&
            dataVersion != candidate.dataVersionAtLaunch &&
            snapshotFresh &&
            candidate.date == loadedToday
    }

/**
 * B06-T08/T12: a retained Today quick-entry target survives retryable month-refresh failures
 * (no gateway yet, transient read error, or a rejected generation landing) so retrying the load
 * still locates the saved transaction. A fresh landing keeps it only for its target month so the
 * loaded content can locate and clear it; a different month drops it. Ledger switches reset the
 * hoisted state, cancellation clears it via [darkTodayEmptyQuickEntryTargetAfterSheet].
 */
internal fun darkTodayEmptyQuickEntryTargetAfterMonthLoad(
    target: DarkTodayEmptyQuickEntryTarget?,
    outcome: DarkLedgerMonthLandingOutcome?,
    result: DarkLedgerMonthResult?,
): DarkTodayEmptyQuickEntryTarget? {
    if (target == null) return null
    return when (outcome) {
        null,
        DarkLedgerMonthLandingOutcome.Superseded,
        is DarkLedgerMonthLandingOutcome.Retryable,
        -> target
        DarkLedgerMonthLandingOutcome.Land ->
            when (result) {
                is DarkLedgerMonthResult.Loaded -> {
                    val targetMonth = YearMonth(target.date.year, target.date.month)
                    target.takeIf { result.data.month == targetMonth }
                }
                is DarkLedgerMonthResult.Unavailable,
                null,
                -> target
            }
    }
}

/**
 * One-shot Today locate survives only a matching month landing; gateway absence, transient errors
 * and mismatched months clear it so a stale locate can never fire later.
 */
internal fun darkLedgerPendingTodayLocateAfterMonthLoad(
    pending: DarkTodayLocateRequest?,
    result: DarkLedgerMonthResult?,
): DarkTodayLocateRequest? =
    when (result) {
        null -> null
        is DarkLedgerMonthResult.Unavailable -> null
        is DarkLedgerMonthResult.Loaded -> {
            if (pending == null) {
                null
            } else {
                val targetMonth = YearMonth(pending.targetDate.year, pending.targetDate.month)
                if (result.data.month == targetMonth) pending else null
            }
        }
    }

internal sealed interface DarkLedgerTodayPlan {
    val date: LocalDate

    /** The loaded month is not today's month: switch the ledger month first, then locate again. */
    data class SwitchMonth(
        override val date: LocalDate,
    ) : DarkLedgerTodayPlan

    /** Today's header is already in the loaded pages: scroll to it once. */
    data class ScrollToLoadedDay(
        override val date: LocalDate,
    ) : DarkLedgerTodayPlan

    /** Today has transactions but none are loaded: read the bounded day window. */
    data class ReadDayWindow(
        override val date: LocalDate,
    ) : DarkLedgerTodayPlan

    /** Today is definitely empty (authoritative snapshot says zero rows): show the empty state. */
    data class EmptyDay(
        override val date: LocalDate,
    ) : DarkLedgerTodayPlan
}

/**
 * Decides how Today locates without confusing an unloaded day with an empty day: when the
 * whole-day snapshot is unknown a bounded day read is required instead of claiming emptiness.
 */
internal fun darkLedgerTodayPlan(
    data: DarkLedgerMonthData,
    loadedItems: List<DarkLedgerEntryItem> = data.items,
    today: LocalDate = data.today,
): DarkLedgerTodayPlan {
    val todayMonth = YearMonth(today.year, today.month)
    if (data.month != todayMonth) return DarkLedgerTodayPlan.SwitchMonth(today)
    if (loadedItems.any { item -> item.statisticsDate == today }) return DarkLedgerTodayPlan.ScrollToLoadedDay(today)
    val snapshotCount = data.daySummaries.firstOrNull { summary -> summary.date == today }?.transactionCount ?: 0
    if (!data.daySummariesKnown) return DarkLedgerTodayPlan.ReadDayWindow(today)
    return if (snapshotCount > 0) {
        DarkLedgerTodayPlan.ReadDayWindow(today)
    } else {
        DarkLedgerTodayPlan.EmptyDay(today)
    }
}

internal fun darkLedgerFlowPrefixKeys(
    collapsed: Boolean,
    showTodayEmpty: Boolean,
    isEmptyMonth: Boolean,
    showQuickTemplates: Boolean = false,
): List<String> =
    buildList {
        add("month-bar")
        add("mountain")
        if (!collapsed) add("date-ruler")
        add("summary")
        if (showQuickTemplates) add("quick-templates")
        if (showTodayEmpty) add("today-empty")
        if (isEmptyMonth) add("empty")
    }

internal fun darkLedgerScrollIndexForDate(
    prefixKeys: List<String>,
    flowItems: List<DarkLedgerFlowItem>,
    date: LocalDate,
): Int? {
    val flowIndex = flowItems.indexOfFirst { item -> item is DarkLedgerFlowItem.DayHeader && item.header.date == date }
    return if (flowIndex < 0) null else prefixKeys.size + flowIndex
}

/**
 * B06-T12-03: the Today empty card is only shown for an explicit Today locate, when no row of
 * today is loaded and the authoritative whole-day snapshot confirms today has no transaction.
 * A reload after recording one (snapshot count > 0) hides any stale card.
 */
internal fun darkLedgerShowTodayEmptyCard(
    todayEmptyDate: LocalDate?,
    today: LocalDate,
    loadedTodayCount: Int,
    daySummariesKnown: Boolean,
    todaySnapshotCount: Int?,
): Boolean =
    todayEmptyDate == today &&
        loadedTodayCount == 0 &&
        daySummariesKnown &&
        (todaySnapshotCount == null || todaySnapshotCount == 0)

internal sealed interface DarkFocusedDayState {
    val date: LocalDate? get() = null

    data object None : DarkFocusedDayState

    data class Loading(
        override val date: LocalDate,
    ) : DarkFocusedDayState

    data class Empty(
        override val date: LocalDate,
    ) : DarkFocusedDayState

    data class Loaded(
        override val date: LocalDate,
        val items: List<DarkLedgerEntryItem>,
        val nextCursor: LedgerCurrentStateReadPort.LedgerFlowCursor?,
        val loadingMore: Boolean = false,
        val loadMoreError: String? = null,
    ) : DarkFocusedDayState

    data class Failed(
        override val date: LocalDate,
        val message: String,
    ) : DarkFocusedDayState
}

/** One focused-day pagination request identity; any session generation change invalidates it. */
internal data class DarkFocusedDayPaginationToken(
    val date: LocalDate,
    val generation: Long,
)

/**
 * B06-T12: focused-day session generation. Entry, dismissal and retry each advance [generation],
 * so a pagination success or failure from a dismissed/retried session can never land.
 */
internal data class DarkFocusedDayPaginationSession(
    val focusedDate: LocalDate? = null,
    val generation: Long = 0L,
) {
    fun enter(date: LocalDate): DarkFocusedDayPaginationSession = DarkFocusedDayPaginationSession(focusedDate = date, generation = generation + 1L)

    fun dismiss(): DarkFocusedDayPaginationSession = if (focusedDate == null) this else DarkFocusedDayPaginationSession(focusedDate = null, generation = generation + 1L)

    fun retry(): DarkFocusedDayPaginationSession = if (focusedDate == null) this else DarkFocusedDayPaginationSession(focusedDate = focusedDate, generation = generation + 1L)

    fun beginPagination(): DarkFocusedDayPaginationToken? = focusedDate?.let { date -> DarkFocusedDayPaginationToken(date = date, generation = generation) }

    fun accepts(token: DarkFocusedDayPaginationToken): Boolean = focusedDate != null && focusedDate == token.date && generation == token.generation
}

internal fun darkFocusedDayStateFrom(
    date: LocalDate,
    result: DarkLedgerPageResult,
): DarkFocusedDayState =
    when (result) {
        is DarkLedgerPageResult.Loaded ->
            if (result.items.isEmpty() && result.nextCursor == null) {
                DarkFocusedDayState.Empty(date)
            } else {
                DarkFocusedDayState.Loaded(
                    date = date,
                    items = darkMergeLedgerFlowItems(emptyList(), result.items),
                    nextCursor = result.nextCursor,
                )
            }
        is DarkLedgerPageResult.Unavailable -> DarkFocusedDayState.Failed(date, result.message)
    }

internal fun darkFocusedDayEmptyTitle(
    date: LocalDate,
    today: LocalDate,
): String = if (date == today) "今天还没记账" else "这一天还没有记账"

/** Nested system Back handler for the focused-day flow: null while no day is focused. */
internal fun darkLedgerFocusedDayBackHandler(
    focusedDay: LocalDate?,
    onBack: () -> Unit,
): (() -> Boolean)? {
    if (focusedDay == null) return null
    return {
        onBack()
        true
    }
}
