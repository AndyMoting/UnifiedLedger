package com.unifiedledger.ui.shell

import com.unifiedledger.application.BudgetMonthViewResult
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.LedgerFlowPageResult
import com.unifiedledger.application.LedgerFlowTotalResult
import com.unifiedledger.application.MonthlyActivityResult
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.application.SelectableMonthsResult
import com.unifiedledger.application.sortLedgerEntryRowsForDisplay
import com.unifiedledger.ui.P503LedgerFacade
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.time.Instant

/**
 * B06-T08: milliseconds until the next Asia/Shanghai local midnight for [now]. The ledger screen
 * sleeps for this duration to refresh Today across midnight without polling.
 */
internal fun darkLedgerMillisUntilNextReportingDay(now: Instant): Long {
    val today = MonthlyBuckets.localDate(now)
    val nextMidnight = MonthlyBuckets.dayEndExclusive(today)
    return (nextMidnight - now).inWholeMilliseconds.coerceAtLeast(1L)
}

internal fun loadLedgerMonthInLease(
    facade: P503LedgerFacade,
    requestedMonth: YearMonth?,
): DarkLedgerMonthResult {
    val now =
        try {
            facade.ledgerClock.now()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            return DarkLedgerMonthResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)
        }
    val currentMonth = MonthlyBuckets.bucketKey(now)
    val today = MonthlyBuckets.localDate(now)
    val target = requestedMonth ?: currentMonth
    val monthlyQuery =
        facade.queryMonthlyActivity
            ?: return DarkLedgerMonthResult.Unavailable(DARK_LEDGER_UNWIRED_MESSAGE)
    val activity =
        when (val result = monthlyQuery.query(target)) {
            is MonthlyActivityResult.Success -> result.activity
            MonthlyActivityResult.InvalidState,
            MonthlyActivityResult.Unavailable,
            -> return DarkLedgerMonthResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)
        }
    val selectableMonths =
        when (val result = monthlyQuery.selectableMonths()) {
            is SelectableMonthsResult.Success -> result.months
            SelectableMonthsResult.Unavailable ->
                return DarkLedgerMonthResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)
        }
    val flowQuery =
        facade.queryLedgerFlowPage
            ?: return DarkLedgerMonthResult.Unavailable(DARK_LEDGER_UNWIRED_MESSAGE)
    val page =
        when (val result = flowQuery.firstPage(target)) {
            is LedgerFlowPageResult.Success -> result.page
            LedgerFlowPageResult.Unavailable ->
                return DarkLedgerMonthResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)
        }
    val total =
        when (val result = flowQuery.total(target)) {
            is LedgerFlowTotalResult.Success -> result.total
            LedgerFlowTotalResult.Unavailable ->
                return DarkLedgerMonthResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)
        }
    val latestActivityMonth =
        try {
            when (val latest = flowQuery.firstPage(pageSize = 1)) {
                is LedgerFlowPageResult.Success ->
                    latest.page.rows
                        .firstOrNull()
                        ?.statisticsAt
                        ?.let(MonthlyBuckets::bucketKey)
                LedgerFlowPageResult.Unavailable -> null
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }
    val snapshot = facade.catalogSnapshot()
    val catalog = facade.currentAuthoritativeCatalog()
    val orderedRows = sortLedgerEntryRowsForDisplay(page.rows)
    return DarkLedgerMonthResult.Loaded(
        DarkLedgerMonthData(
            month = target,
            currentMonth = currentMonth,
            selectableMonths = selectableMonths,
            summaries = darkMonthlySummaries(activity),
            budgetProgress = readBudgetProgress(facade, target),
            dayGroups = darkLedgerDayGroups(orderedRows, snapshot, catalog),
            daySummaries = darkLedgerDaySummaries(activity),
            daySummariesKnown = true,
            today = today,
            total = total,
            nextCursor = page.nextCursor,
            latestActivityMonth = latestActivityMonth,
        ),
    )
}

internal fun loadNextLedgerPageInLease(
    facade: P503LedgerFacade,
    month: YearMonth,
    cursor: LedgerCurrentStateReadPort.LedgerFlowCursor,
): DarkLedgerPageResult {
    val flowQuery =
        facade.queryLedgerFlowPage
            ?: return DarkLedgerPageResult.Unavailable(DARK_LEDGER_UNWIRED_MESSAGE)
    val page =
        when (val result = flowQuery.pageAfter(month, cursor)) {
            is LedgerFlowPageResult.Success -> result.page
            LedgerFlowPageResult.Unavailable ->
                return DarkLedgerPageResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)
        }
    val snapshot = facade.catalogSnapshot()
    val catalog = facade.currentAuthoritativeCatalog()
    val orderedRows = sortLedgerEntryRowsForDisplay(page.rows)
    return DarkLedgerPageResult.Loaded(
        items = orderedRows.map { row -> darkLedgerEntryItem(row, snapshot, catalog) },
        nextCursor = page.nextCursor,
    )
}

/**
 * B06-12-03: one bounded Asia/Shanghai natural-day page for a target date that is not loaded in
 * the month flow pages. Reuses the monthly page shape, display sort and entry projection.
 */
internal fun loadLedgerDayPageInLease(
    facade: P503LedgerFacade,
    date: LocalDate,
    cursor: LedgerCurrentStateReadPort.LedgerFlowCursor?,
): DarkLedgerPageResult {
    val flowQuery =
        facade.queryLedgerFlowPage
            ?: return DarkLedgerPageResult.Unavailable(DARK_LEDGER_UNWIRED_MESSAGE)
    val page =
        when (
            val result =
                if (cursor == null) {
                    flowQuery.firstPageOnDay(date)
                } else {
                    flowQuery.pageAfterOnDay(date, cursor)
                }
        ) {
            is LedgerFlowPageResult.Success -> result.page
            LedgerFlowPageResult.Unavailable ->
                return DarkLedgerPageResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)
        }
    val snapshot = facade.catalogSnapshot()
    val catalog = facade.currentAuthoritativeCatalog()
    val orderedRows = sortLedgerEntryRowsForDisplay(page.rows)
    return DarkLedgerPageResult.Loaded(
        items = orderedRows.map { row -> darkLedgerEntryItem(row, snapshot, catalog) },
        nextCursor = page.nextCursor,
    )
}

internal fun readBudgetProgress(
    facade: P503LedgerFacade,
    month: YearMonth,
): DarkBudgetReadState {
    val query = facade.queryBudgetMonth ?: return DarkBudgetReadState.Failed(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)
    val expectedCatalogVersion =
        try {
            facade.budgetExpectedCatalogVersion()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        } ?: return DarkBudgetReadState.Failed(DARK_BUDGET_EDITOR_READ_FAILED_MESSAGE)
    return try {
        when (val result = query.queryView(facade.ledgerId, month, expectedCatalogVersion)) {
            is BudgetMonthViewResult.Success -> darkBudgetReadFrom(result.view)
            BudgetMonthViewResult.InvalidState -> DarkBudgetReadState.Failed(DARK_BUDGET_EDITOR_INVALID_MESSAGE)
            BudgetMonthViewResult.Unavailable -> DarkBudgetReadState.Failed(DARK_BUDGET_EDITOR_READ_FAILED_MESSAGE)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        DarkBudgetReadState.Failed(DARK_BUDGET_EDITOR_READ_FAILED_MESSAGE)
    }
}
