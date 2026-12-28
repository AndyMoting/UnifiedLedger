package com.unifiedledger.application

import com.unifiedledger.domain.LedgerId
import kotlin.concurrent.Volatile

/**
 * Fail-closed signal raised by a composition root when the authoritative catalog cannot be
 * bootstrapped or loaded (an unresolved existing reference, or an unloadable catalog). Hosts
 * map it to their existing startup-error surface (Retry/Exit) and never fall back to a static
 * catalog.
 */
class CatalogBootstrapFailedException(
    ledgerId: LedgerId,
    cause: Throwable? = null,
) : RuntimeException(
        "authoritative catalog bootstrap failed closed for ledger ${ledgerId.value}",
        cause,
    )

/**
 * Host-layer authoritative catalog session (P7-01.C spec section 6.2, D-143).
 *
 * Options, writes, reads and summaries must all come from one authoritative catalog version.
 * This session holds the freshly loaded [CatalogAuthority] and the read models derived from it,
 * and exposes [refresh] as the no-restart entry a host (P7-01.D UI) calls after a successful
 * management command: refresh reloads the current authority from the [CatalogAuthorityReader]
 * and rebuilds [optionsProvider] / [queryCurrentState] / [summarizeActivity] against the new
 * catalog, so the very same version serves every consumer again.
 *
 * The write path is not held here: it re-reads the authoritative catalog inside its own write
 * transaction through [CatalogAdmissionReader] (V-2) and therefore never relies on a preview of
 * this session.
 *
 * P7-03.C/D (D-145) adds the ledger-view read models on the same discipline: [queryLedgerEntryRows]
 * (flow-list rows in the frozen display order), [queryTransactionDetail] (read-only detail) and
 * [queryMonthlyActivity] (unified monthly projection, built only when the host injects the
 * reporting [clock] — R-Q06-2 本月 resolution). [queryTransactionDetail] and
 * [queryMonthlyActivity] carry a catalog projection and are rebuilt from the reloaded catalog by
 * [refresh], so renames/deactivations show current names without a restart.
 * [queryLedgerEntryRows] has no catalog dependency (it is pure row ordering), so it is constructed
 * once from the read port and is deliberately not rebuilt by [refresh].
 */
class CatalogConsumerSession(
    private val reader: CatalogAuthorityReader,
    val ledgerId: LedgerId,
    initialAuthority: CatalogAuthority,
    private val readPort: LedgerCurrentStateReadPort,
    // P7-02.C: the counterparty directory is a different persistence surface from the catalog, so
    // the lending options provider receives it explicitly (null keeps pre-C constructions valid).
    private val counterpartyReader: CounterpartyDirectoryReader? = null,
    // P7-03.C/D: the reporting clock for the unified monthly projection (R-Q06-2); null keeps
    // pre-P7-03 constructions valid (the monthly surface stays absent).
    private val clock: LedgerClock? = null,
) {
    /**
     * P8-06 foundation: single-field safe publication. Readers on other threads see one fully
     * constructed authority or the previous one; this says nothing about atomicity across the
     * whole refreshed field group, and the rest of the session stays unchanged.
     */
    @Volatile
    var authority: CatalogAuthority = initialAuthority
        private set

    var optionsProvider: ManualExpenseOptionsProvider = QueryAuthoritativeManualExpenseOptions(reader, ledgerId)
        private set

    /** P7-02.A S-1: the authoritative income option projection on the same catalog version. */
    var incomeOptionsProvider: ManualIncomeOptionsProvider = QueryAuthoritativeManualIncomeOptions(reader, ledgerId)
        private set

    /** P7-02.B: the authoritative transfer option projection on the same catalog version. */
    var transferOptionsProvider: ManualTransferOptionsProvider = QueryAuthoritativeManualTransferOptions(reader, ledgerId)
        private set

    /** P7-02.C: the authoritative lending option projection on the same catalog version. */
    var lendingOptionsProvider: ManualLendingOptionsProvider = QueryAuthoritativeManualLendingOptions(reader, ledgerId, counterpartyReader)
        private set

    var queryCurrentState: QueryLedgerCurrentState = QueryLedgerCurrentState(readPort, ledgerId, authority.catalog)
        private set

    var summarizeActivity: SummarizeLedgerActivity = SummarizeLedgerActivity(authority.catalog)
        private set

    /** P7-03.C: display-ordered ledger entry rows for the HOME flow list (spec section 4.2.5). */
    var queryLedgerEntryRows: QueryLedgerEntryRows = QueryLedgerEntryRows(readPort, ledgerId)
        private set

    /** DEF-B (D-268): the bounded keyset page source for the HOME flow list. */
    var queryLedgerFlowPage: QueryLedgerFlowPage = QueryLedgerFlowPage(readPort, ledgerId)
        private set

    /**
     * B10-T16 (B10-16-02): the bounded annual active-day presence query. It has no catalog
     * dependency, so it is built once from the session's read port and ledger id.
     */
    val queryYearActiveDays: QueryYearActiveDays = QueryYearActiveDays(readPort, ledgerId)

    /** P7-03.C/D: the read-only transaction detail projection on the same catalog version. */
    var queryTransactionDetail: QueryTransactionDetail = QueryTransactionDetail(readPort, ledgerId, authority.catalog)
        private set

    /**
     * P8-00 b3 (V-6): the read-only financial version chain of one transaction. No catalog
     * dependency (the chain is an audit projection of the version table), so — like
     * [queryLedgerEntryRows] — it is constructed once from the read port and deliberately not
     * rebuilt by [refresh].
     */
    var queryTransactionVersionHistory: QueryTransactionVersionHistory = QueryTransactionVersionHistory(readPort, ledgerId)
        private set

    /** P7-03.B/C: the unified monthly projection; `null` without an injected reporting clock. */
    var queryMonthlyActivity: QueryMonthlyActivity? = clock?.let { QueryMonthlyActivity(readPort, ledgerId, authority.catalog, it) }
        private set

    /**
     * P8-06 batch a (D-343): the report read surface. Built from the same loaded authority the
     * catalog already serves, so the request's expected catalog version is the session's. `null`
     * without an injected reporting clock (relative periods and the future marker need "today").
     */
    @Volatile
    var p806ReportQuery: P806ReportQuery? = clock?.let { P806ReportQuery(readPort, ledgerId, authority, it) }
        private set

    /** P8-06 batch a (D-343): the calendar read surface; `null` without a reporting clock. */
    @Volatile
    var p806CalendarQuery: P806CalendarQuery? = clock?.let { P806CalendarQuery(readPort, ledgerId, authority, it) }
        private set

    /** P8-06 batch a (D-343): the detail-list surface (period/category come from the caller). */
    @Volatile
    var p806DrilldownQuery: P806DrilldownQuery = P806DrilldownQuery(readPort, ledgerId, authority)
        private set

    /** P8-06 batch a (D-343): the account postings surface. */
    @Volatile
    var p806AccountPostingsQuery: P806AccountPostingsQuery = P806AccountPostingsQuery(readPort, ledgerId, authority)
        private set

    /** B15 (T20): the single-snapshot cashflow forecast surface; `null` without a reporting clock. */
    @Volatile
    var p806CashflowForecastQuery: P806CashflowForecastQuery? =
        clock?.let { P806CashflowForecastQuery(readPort, ledgerId, authority, it) }
        private set

    /**
     * P7-05.C (D-156/D-158 slice 1b): the read-only recycle-bin projection, rebuilt from the
     * reloaded catalog by [refresh] exactly like [queryTransactionDetail], so the restore
     * revalidation and the dependency names always reflect the current authoritative version.
     */
    var queryRecycleBin: QueryRecycleBin = QueryRecycleBin(readPort, ledgerId, authority.catalog)
        private set

    /**
     * Reloads the authoritative catalog from persistence and rebuilds every read model so they
     * share the reloaded version. Returns the reloaded authority (non-null after bootstrap; a
     * null reload is a programming error and throws instead of exposing a stale or empty view).
     */
    fun refresh(): CatalogAuthority {
        val reloaded =
            checkNotNull(reader.load(ledgerId)) {
                "authoritative catalog for ${ledgerId.value} must load after bootstrap"
            }
        authority = reloaded
        optionsProvider = QueryAuthoritativeManualExpenseOptions(reader, ledgerId)
        incomeOptionsProvider = QueryAuthoritativeManualIncomeOptions(reader, ledgerId)
        transferOptionsProvider = QueryAuthoritativeManualTransferOptions(reader, ledgerId)
        lendingOptionsProvider = QueryAuthoritativeManualLendingOptions(reader, ledgerId, counterpartyReader)
        queryCurrentState = QueryLedgerCurrentState(readPort, ledgerId, reloaded.catalog)
        summarizeActivity = SummarizeLedgerActivity(reloaded.catalog)
        queryTransactionDetail = QueryTransactionDetail(readPort, ledgerId, reloaded.catalog)
        queryMonthlyActivity = clock?.let { QueryMonthlyActivity(readPort, ledgerId, reloaded.catalog, it) }
        p806ReportQuery = clock?.let { P806ReportQuery(readPort, ledgerId, reloaded, it) }
        p806CalendarQuery = clock?.let { P806CalendarQuery(readPort, ledgerId, reloaded, it) }
        p806DrilldownQuery = P806DrilldownQuery(readPort, ledgerId, reloaded)
        p806AccountPostingsQuery = P806AccountPostingsQuery(readPort, ledgerId, reloaded)
        p806CashflowForecastQuery = clock?.let { P806CashflowForecastQuery(readPort, ledgerId, reloaded, it) }
        queryRecycleBin = QueryRecycleBin(readPort, ledgerId, reloaded.catalog)
        return reloaded
    }
}
