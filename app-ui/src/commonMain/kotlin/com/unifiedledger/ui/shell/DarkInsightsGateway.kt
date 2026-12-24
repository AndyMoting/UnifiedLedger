package com.unifiedledger.ui.shell

import com.unifiedledger.application.BudgetCommandResult
import com.unifiedledger.application.BudgetMonthViewResult
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.MonthlyActivityResult
import com.unifiedledger.application.P806Period
import com.unifiedledger.application.P806ReportView
import com.unifiedledger.application.P806SnapshotResult
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.ui.Generation
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.P806ReportRequestIdentity
import com.unifiedledger.ui.p806ReportPayloadAccepts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.YearMonth

/**
 * The dark shell's insights read seam. Implementations answer only honest typed states: an
 * unwired surface answers [DarkInsightsReportResult.Unavailable] / [DarkInsightsTrendResult.Unavailable]
 * / `null` and never fabricates a zero.
 */
interface DarkInsightsGateway {
    val available: Boolean get() = false

    /** Whether the monthly-trend surface is wired; a false value renders a permanent hint. */
    val trendAvailable: Boolean get() = available

    /** Whether the budget editor (month read + configuration write) is wired. */
    val budgetAvailable: Boolean get() = false

    suspend fun loadReport(period: P806Period): DarkInsightsReportResult

    suspend fun loadMonthlyTrend(months: List<YearMonth>): DarkInsightsTrendResult = DarkInsightsTrendResult.Unavailable

    suspend fun loadMonthBudget(month: YearMonth): DarkBudgetProgress? = null

    suspend fun loadBudgetEditorState(month: YearMonth): DarkBudgetEditorStateResult = DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)

    suspend fun setBudgetLimit(
        month: YearMonth,
        scope: BudgetScope,
        limitMinorUnits: Long,
        expectedRevision: Long,
    ): DarkBudgetWriteResult = DarkBudgetWriteResult.Unavailable(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)

    suspend fun closeBudget(
        month: YearMonth,
        scope: BudgetScope,
        expectedRevision: Long,
    ): DarkBudgetWriteResult = DarkBudgetWriteResult.Unavailable(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)
}

internal fun <T> landInsightsAuxiliaryOutcome(
    outcome: LeaseOutcome<T>,
    isCurrentGeneration: (Generation) -> Boolean,
    notReady: () -> T,
    stale: () -> T,
): T =
    when (outcome) {
        LeaseOutcome.NotReady -> notReady()
        is LeaseOutcome.Completed ->
            if (isCurrentGeneration(outcome.generation)) {
                outcome.value
            } else {
                stale()
            }
    }

class LedgerLeaseDarkInsightsGateway(
    private val leaseScope: LedgerLeaseScope,
    private val onWriteSuccess: () -> Unit = {},
) : DarkInsightsGateway {
    override val available: Boolean
        get() = leaseScope.surfaces.p806Report

    override val trendAvailable: Boolean
        get() = leaseScope.surfaces.monthlyActivity

    override val budgetAvailable: Boolean
        get() = leaseScope.surfaces.budget

    /**
     * Reads one report snapshot through the acquire-first report lease order (D-343 section 3.7).
     * The requested period, generation, query-instance catalog version and payload identity are
     * verified around the read; a stale graph, an advanced catalog or a payload from another
     * ledger / a duplicated currency axis is a typed failure, never a displayed value.
     */
    override suspend fun loadReport(period: P806Period): DarkInsightsReportResult {
        if (!available) return DarkInsightsReportResult.Unavailable
        return withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedReportRead { facade, generation ->
                            loadReportInLease(facade, generation, period)
                        }
                ) {
                    LeaseOutcome.NotReady -> DarkInsightsReportResult.Unavailable
                    is LeaseOutcome.Completed -> finishReport(outcome.value)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkInsightsReportResult.Failed(DARK_INSIGHTS_REPORT_FAILED_MESSAGE)
            }
        }
    }

    /**
     * Reads the requested months through the monthly-activity use case through the acquire-first
     * lease order. An unwired port is `Unavailable`; a failed or inconsistent read is `Failed`; a
     * result whose generation was superseded while landing is discarded as a typed failure.
     */
    override suspend fun loadMonthlyTrend(months: List<YearMonth>): DarkInsightsTrendResult {
        val requestedMonths = months.distinct()
        if (requestedMonths.isEmpty()) return DarkInsightsTrendResult.Unavailable
        return leasedOnIo<DarkInsightsTrendResult>(
            notReady = { DarkInsightsTrendResult.Unavailable },
            failed = { DarkInsightsTrendResult.Failed(DARK_INSIGHTS_TREND_FAILED_MESSAGE) },
            stale = { DarkInsightsTrendResult.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE) },
        ) { facade, _ ->
            val query = facade.queryMonthlyActivity ?: return@leasedOnIo DarkInsightsTrendResult.Unavailable
            val activities = ArrayList<MonthlyActivity>(requestedMonths.size)
            for (month in requestedMonths) {
                when (val result = query.query(month)) {
                    is MonthlyActivityResult.Success -> activities += result.activity
                    MonthlyActivityResult.InvalidState,
                    MonthlyActivityResult.Unavailable,
                    -> return@leasedOnIo DarkInsightsTrendResult.Failed(DARK_INSIGHTS_TREND_FAILED_MESSAGE)
                }
            }
            DarkInsightsTrendResult.Ready(darkInsightsTrendDataFrom(activities))
        }
    }

    /**
     * Reads one month's budget progress through the acquire-first lease order. Returns `null` when
     * the budget port is unwired, the catalog version is unavailable, the read fails, or the
     * generation was superseded while landing — the screen omits the card instead of fabricating.
     */
    override suspend fun loadMonthBudget(month: YearMonth): DarkBudgetProgress? =
        leasedOnIo<DarkBudgetProgress?>(
            notReady = { null },
            failed = { null },
            stale = { null },
        ) { facade, _ ->
            val query = facade.queryBudgetMonth ?: return@leasedOnIo null
            val expectedCatalogVersion = facade.budgetExpectedCatalogVersion() ?: return@leasedOnIo null
            when (val result = query.queryView(facade.ledgerId, month, expectedCatalogVersion)) {
                is BudgetMonthViewResult.Success -> darkBudgetProgressFrom(result.view)
                BudgetMonthViewResult.InvalidState,
                BudgetMonthViewResult.Unavailable,
                -> null
            }
        }

    /**
     * Reads the whole budget editor state for [month] through the acquire-first lease order. A
     * missing surface, unresolvable catalog version, invalid-month read or superseded generation is
     * a typed [DarkBudgetEditorStateResult.Unavailable] — never an empty or zero editor.
     */
    override suspend fun loadBudgetEditorState(month: YearMonth): DarkBudgetEditorStateResult {
        if (!budgetAvailable) return DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)
        return leasedOnIo<DarkBudgetEditorStateResult>(
            notReady = { DarkBudgetEditorStateResult.Unavailable(DARK_LEDGER_NOT_READY_MESSAGE) },
            failed = { DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_EDITOR_READ_FAILED_MESSAGE) },
            stale = { DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_GENERATION_CHANGED_MESSAGE) },
        ) { facade, _ ->
            val query =
                facade.queryBudgetMonth
                    ?: return@leasedOnIo DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)
            val authorityReader =
                facade.budgetAuthorityReader
                    ?: return@leasedOnIo DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)
            val expectedCatalogVersion =
                facade.budgetExpectedCatalogVersion()
                    ?: return@leasedOnIo DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_EDITOR_READ_FAILED_MESSAGE)
            val catalog = facade.currentAuthoritativeCatalog()
            when (val viewResult = query.queryView(facade.ledgerId, month, expectedCatalogVersion)) {
                BudgetMonthViewResult.Unavailable ->
                    DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_EDITOR_READ_FAILED_MESSAGE)
                BudgetMonthViewResult.InvalidState ->
                    DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_EDITOR_INVALID_MESSAGE)
                is BudgetMonthViewResult.Success ->
                    (
                        darkBudgetEditorStateFrom(
                            ledgerId = facade.ledgerId,
                            month = month,
                            view = viewResult.view,
                            catalog = catalog,
                            authorityReader = authorityReader,
                        )?.let { state -> DarkBudgetEditorStateResult.Loaded(state) }
                            ?: DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_EDITOR_INVALID_MESSAGE)
                    )
            }
        }
    }

    override suspend fun setBudgetLimit(
        month: YearMonth,
        scope: BudgetScope,
        limitMinorUnits: Long,
        expectedRevision: Long,
    ): DarkBudgetWriteResult =
        runBudgetWrite { facade ->
            val save =
                facade.saveBudgetConfiguration
                    ?: return@runBudgetWrite null
            save.setLimit(
                ledgerId = facade.ledgerId,
                month = month,
                scope = scope,
                limitMinorUnits = limitMinorUnits,
                expectedRevision = expectedRevision,
            )
        }

    override suspend fun closeBudget(
        month: YearMonth,
        scope: BudgetScope,
        expectedRevision: Long,
    ): DarkBudgetWriteResult =
        runBudgetWrite { facade ->
            val save =
                facade.saveBudgetConfiguration
                    ?: return@runBudgetWrite null
            save.close(
                ledgerId = facade.ledgerId,
                month = month,
                scope = scope,
                expectedRevision = expectedRevision,
            )
        }

    /**
     * One budget configuration write inside the acquire-first lease order. A stale graph discards
     * the landing WITHOUT invoking [onWriteSuccess]; an accepted or replayed write invokes it once
     * on the current generation. Cancellation is always rethrown (never an unknown result).
     */
    private suspend fun runBudgetWrite(
        block: (P503LedgerFacade) -> BudgetCommandResult?,
    ): DarkBudgetWriteResult {
        if (!budgetAvailable) return DarkBudgetWriteResult.Unavailable(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)
        return withContext(Dispatchers.IO) {
            try {
                var writeSucceeded = false
                val outcome =
                    leaseScope.leasedCurrentGraph<DarkBudgetWriteResult> { facade, generation ->
                        val result =
                            block(facade)
                                ?: return@leasedCurrentGraph DarkBudgetWriteResult.Unavailable(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)
                        val currentGeneration = leaseScope.isCurrentGeneration(generation)
                        val converted =
                            when (result) {
                                is BudgetCommandResult.Accepted ->
                                    DarkBudgetWriteResult.Accepted(result.receipt.newRevision)
                                is BudgetCommandResult.NoChange ->
                                    DarkBudgetWriteResult.NoChange(result.receipt.newRevision)
                                is BudgetCommandResult.Conflict ->
                                    DarkBudgetWriteResult.Conflict(result.failureCode)
                                is BudgetCommandResult.Rejected ->
                                    DarkBudgetWriteResult.Rejected(result.failureCode)
                            }
                        if (currentGeneration && (converted is DarkBudgetWriteResult.Accepted || converted is DarkBudgetWriteResult.NoChange)) {
                            writeSucceeded = true
                        }
                        converted
                    }
                when (outcome) {
                    LeaseOutcome.NotReady ->
                        DarkBudgetWriteResult.Unavailable(DARK_LEDGER_NOT_READY_MESSAGE)
                    is LeaseOutcome.Completed ->
                        if (!leaseScope.isCurrentGeneration(outcome.generation)) {
                            DarkBudgetWriteResult.Unavailable(DARK_BUDGET_GENERATION_CHANGED_MESSAGE)
                        } else {
                            if (writeSucceeded) onWriteSuccess()
                            outcome.value
                        }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkBudgetWriteResult.Unavailable(DARK_BUDGET_WRITE_UNKNOWN_MESSAGE)
            }
        }
    }

    private sealed interface ReportLeaseOutcome {
        data object Unavailable : ReportLeaseOutcome

        data class Failed(
            val message: String,
        ) : ReportLeaseOutcome

        data class Captured(
            val generation: Generation,
            val catalogVersion: Long,
            val request: P806ReportRequestIdentity,
            val result: P806SnapshotResult<P806ReportView>,
        ) : ReportLeaseOutcome
    }

    private fun loadReportInLease(
        facade: P503LedgerFacade,
        generation: Generation,
        period: P806Period,
    ): ReportLeaseOutcome {
        val query = facade.p806ReportQuery ?: return ReportLeaseOutcome.Unavailable
        val catalogVersion = query.catalogVersion
        if (facade.currentCatalogVersion != catalogVersion) {
            return ReportLeaseOutcome.Failed(DARK_INSIGHTS_CATALOG_UPDATED_MESSAGE)
        }
        val request =
            P806ReportRequestIdentity(
                token = 0L,
                ledgerId = facade.ledgerId,
                period = period,
            )
        val result = query.query(period)
        // Re-check both the catalog generation and the lease generation after the read: a graph
        // swap or catalog advance while the read ran must not land as this screen's snapshot.
        if (facade.currentCatalogVersion != catalogVersion) {
            return ReportLeaseOutcome.Failed(DARK_INSIGHTS_CATALOG_UPDATED_MESSAGE)
        }
        if (result is P806SnapshotResult.Success && !p806ReportPayloadAccepts(result.snapshot, request)) {
            return ReportLeaseOutcome.Failed(DARK_INSIGHTS_REPORT_INVALID_MESSAGE)
        }
        if (!leaseScope.isCurrentGeneration(generation)) {
            return ReportLeaseOutcome.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE)
        }
        return ReportLeaseOutcome.Captured(
            generation = generation,
            catalogVersion = catalogVersion,
            request = request,
            result = result,
        )
    }

    private fun finishReport(outcome: ReportLeaseOutcome): DarkInsightsReportResult =
        when (outcome) {
            ReportLeaseOutcome.Unavailable -> DarkInsightsReportResult.Unavailable
            is ReportLeaseOutcome.Failed -> DarkInsightsReportResult.Failed(outcome.message)
            is ReportLeaseOutcome.Captured ->
                when {
                    !leaseScope.isCurrentGeneration(outcome.generation) ->
                        DarkInsightsReportResult.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE)
                    leaseScope.currentCatalogVersion != outcome.catalogVersion ->
                        DarkInsightsReportResult.Failed(DARK_INSIGHTS_CATALOG_UPDATED_MESSAGE)
                    else ->
                        when (val result = outcome.result) {
                            is P806SnapshotResult.Success ->
                                if (!p806ReportPayloadAccepts(result.snapshot, outcome.request)) {
                                    DarkInsightsReportResult.Failed(DARK_INSIGHTS_REPORT_INVALID_MESSAGE)
                                } else {
                                    darkInsightsReportResultFrom(result.snapshot, outcome.request.period)
                                }
                            is P806SnapshotResult.Failed ->
                                DarkInsightsReportResult.Failed(darkInsightsFailureText(result.failure))
                        }
                }
        }

    private suspend fun <T> leasedOnIo(
        notReady: () -> T,
        failed: () -> T,
        stale: () -> T,
        block: (P503LedgerFacade, Generation) -> T,
    ): T =
        withContext(Dispatchers.IO) {
            try {
                val outcome = leaseScope.leasedCurrentGraph(block)
                landInsightsAuxiliaryOutcome(
                    outcome = outcome,
                    isCurrentGeneration = leaseScope::isCurrentGeneration,
                    notReady = notReady,
                    stale = stale,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                failed()
            }
        }
}
