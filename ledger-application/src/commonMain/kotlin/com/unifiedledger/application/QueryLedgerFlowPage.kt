package com.unifiedledger.application

import com.unifiedledger.domain.LedgerId
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

/** DEF-B (D-268): the fixed HOME flow page size (spec §4.1, ruling R-268-5). */
const val HOME_FLOW_PAGE_SIZE: Int = 200

/** DEF-B (D-268): the bounded fallback list size for a not-loaded monthly cycle (spec §4.2). */
const val HOME_FALLBACK_ROW_LIMIT: Int = 200

sealed interface LedgerFlowPageResult {
    data class Success(
        val page: LedgerCurrentStateReadPort.LedgerFlowPage,
    ) : LedgerFlowPageResult

    /** Read failure (R-Q06-4): never an empty page and never a silently shortened one. */
    data object Unavailable : LedgerFlowPageResult
}

sealed interface LedgerFlowTotalResult {
    data class Success(
        val total: Int,
    ) : LedgerFlowTotalResult

    data object Unavailable : LedgerFlowTotalResult
}

/**
 * DEF-B (D-268, spec §4.1/§4.2): the HOME flow list's page source.
 *
 * One page per request in the frozen PAGE-KEY order `(statistics_at_epoch_nanos DESC,
 * transaction_id DESC)`; the caller re-sorts the accumulated pages with
 * [sortLedgerEntryRowsForDisplay] so P703SPEC-03's display order stays frozen (ruling R-268-1).
 * A read failure is [LedgerFlowPageResult.Unavailable] — never an empty page, and never a page
 * that silently skipped rows whose statistics projection is missing (the adapter's fail-loud
 * probe, spec §4.1).
 */
class QueryLedgerFlowPage(
    private val readPort: LedgerCurrentStateReadPort,
    private val ledgerId: LedgerId,
) {
    fun firstPage(pageSize: Int = HOME_FLOW_PAGE_SIZE): LedgerFlowPageResult = page(null, pageSize)

    fun pageAfter(
        cursor: LedgerCurrentStateReadPort.LedgerFlowCursor,
        pageSize: Int = HOME_FLOW_PAGE_SIZE,
    ): LedgerFlowPageResult = page(cursor, pageSize)

    /** B1: first page of one reporting month (`Asia/Shanghai`, keyed by statistics time). */
    fun firstPage(
        month: YearMonth,
        pageSize: Int = HOME_FLOW_PAGE_SIZE,
    ): LedgerFlowPageResult = pageInMonth(month, null, pageSize)

    /** B1: continuation page inside the same reporting month. */
    fun pageAfter(
        month: YearMonth,
        cursor: LedgerCurrentStateReadPort.LedgerFlowCursor,
        pageSize: Int = HOME_FLOW_PAGE_SIZE,
    ): LedgerFlowPageResult = pageInMonth(month, cursor, pageSize)

    /**
     * B06-12-03: first page of one Asia/Shanghai natural day (bounded whole-day read). The window
     * predicate and cursor rule are the ones [LedgerCurrentStateReadPort.loadLedgerFlowPageInWindow]
     * already uses, so a day target that is not loaded in the current month page can be read
     * without paging through the whole month.
     */
    fun firstPageOnDay(
        date: LocalDate,
        pageSize: Int = HOME_FLOW_PAGE_SIZE,
    ): LedgerFlowPageResult = pageInDay(date, null, pageSize)

    /** B06-12-03: continuation page inside the same Asia/Shanghai natural day. */
    fun pageAfterOnDay(
        date: LocalDate,
        cursor: LedgerCurrentStateReadPort.LedgerFlowCursor,
        pageSize: Int = HOME_FLOW_PAGE_SIZE,
    ): LedgerFlowPageResult = pageInDay(date, cursor, pageSize)

    /** B06-12-03: exact transaction count of one Asia/Shanghai natural day. */
    fun totalOnDay(date: LocalDate): LedgerFlowTotalResult =
        try {
            val (start, end) = dayWindowNanos(date)
            LedgerFlowTotalResult.Success(readPort.effectiveTransactionCountInWindow(ledgerId, start, end))
        } catch (failure: Exception) {
            LedgerFlowTotalResult.Unavailable
        }

    /** The exact total ("共 N 笔"), read independently of the loaded pages. */
    fun total(): LedgerFlowTotalResult =
        try {
            LedgerFlowTotalResult.Success(readPort.effectiveTransactionCount(ledgerId))
        } catch (failure: Exception) {
            LedgerFlowTotalResult.Unavailable
        }

    /** B1: the exact total of one reporting month. */
    fun total(month: YearMonth): LedgerFlowTotalResult =
        try {
            val (start, end) = monthWindowNanos(month)
            LedgerFlowTotalResult.Success(readPort.effectiveTransactionCountInWindow(ledgerId, start, end))
        } catch (failure: Exception) {
            LedgerFlowTotalResult.Unavailable
        }

    private fun page(
        cursor: LedgerCurrentStateReadPort.LedgerFlowCursor?,
        pageSize: Int,
    ): LedgerFlowPageResult {
        require(pageSize > 0) { "page size must be positive" }
        return try {
            LedgerFlowPageResult.Success(readPort.loadLedgerFlowPage(ledgerId, cursor, pageSize))
        } catch (failure: Exception) {
            LedgerFlowPageResult.Unavailable
        }
    }

    private fun pageInMonth(
        month: YearMonth,
        cursor: LedgerCurrentStateReadPort.LedgerFlowCursor?,
        pageSize: Int,
    ): LedgerFlowPageResult {
        require(pageSize > 0) { "page size must be positive" }
        return try {
            val (start, end) = monthWindowNanos(month)
            LedgerFlowPageResult.Success(
                readPort.loadLedgerFlowPageInWindow(ledgerId, cursor, pageSize, start, end),
            )
        } catch (failure: Exception) {
            LedgerFlowPageResult.Unavailable
        }
    }

    private fun pageInDay(
        date: LocalDate,
        cursor: LedgerCurrentStateReadPort.LedgerFlowCursor?,
        pageSize: Int,
    ): LedgerFlowPageResult {
        require(pageSize > 0) { "page size must be positive" }
        return try {
            val (start, end) = dayWindowNanos(date)
            LedgerFlowPageResult.Success(
                readPort.loadLedgerFlowPageInWindow(ledgerId, cursor, pageSize, start, end),
            )
        } catch (failure: Exception) {
            LedgerFlowPageResult.Unavailable
        }
    }

    // Checked epoch-nanosecond conversion: an out-of-range date (for example year 2300) must fail
    // the read with Unavailable instead of wrapping the millisecond product into a bogus window.
    private fun monthWindowNanos(month: YearMonth): Pair<Long, Long> =
        p806EpochNanos(MonthlyBuckets.monthStart(month)) to
            p806EpochNanos(MonthlyBuckets.monthEndExclusive(month))

    private fun dayWindowNanos(date: LocalDate): Pair<Long, Long> =
        p806EpochNanos(MonthlyBuckets.dayStart(date)) to
            p806EpochNanos(MonthlyBuckets.dayEndExclusive(date))
}
