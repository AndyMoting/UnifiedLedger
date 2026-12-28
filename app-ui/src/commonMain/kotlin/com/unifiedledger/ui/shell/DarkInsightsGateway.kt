package com.unifiedledger.ui.shell

import com.unifiedledger.application.BudgetCommandResult
import com.unifiedledger.application.BudgetMonthViewResult
import com.unifiedledger.application.ForecastHorizon
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.MonthlyActivityResult
import com.unifiedledger.application.P806Period
import com.unifiedledger.application.P806ReportView
import com.unifiedledger.application.P806SnapshotFailure
import com.unifiedledger.application.P806SnapshotResult
import com.unifiedledger.application.SuggestionCategorySpending
import com.unifiedledger.application.SuggestionDismissState
import com.unifiedledger.application.SuggestionInputsResult
import com.unifiedledger.application.SuggestionRecurringItem
import com.unifiedledger.application.buildSuggestionInputs
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.Generation
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.P806ReportRequestIdentity
import com.unifiedledger.ui.p806ReportPayloadAccepts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.YearMonth
import kotlinx.datetime.minus

/**
 * The dark shell's insights read seam. Implementations answer only honest typed states: an
 * unwired surface answers [DarkInsightsReportResult.Unavailable] / [DarkInsightsTrendResult.Unavailable]
 * / `null` and never fabricates a zero.
 */
interface DarkInsightsGateway {
    val available: Boolean get() = false
    val ledgerId: LedgerId? get() = null

    /**
     * The confirmed ledger currency, available even when the ledger has no budget and no report
     * rows (an empty ledger), so local suggestions can still resolve their one scope currency.
     * Unwired test doubles keep null and fall back to the budget/report currency.
     */
    val ledgerCurrency: CurrencyUnit? get() = null
    val recoveryGeneration: Int? get() = null

    /** The active graph generation at the moment a caller lands a read result (null when unknown). */
    val runtimeGeneration: Generation? get() = null

    /** Whether [generation] still belongs to the active graph; legacy fakes accept every capture. */
    fun isCurrentGeneration(generation: Generation?): Boolean = true

    /** Whether the monthly-trend surface is wired; a false value renders a permanent hint. */
    val trendAvailable: Boolean get() = available

    /** Whether the budget editor (month read + configuration write) is wired. */
    val budgetAvailable: Boolean get() = false

    suspend fun loadReport(period: P806Period): DarkInsightsReportResult

    suspend fun loadReportForLanding(period: P806Period): DarkInsightsReadEnvelope<DarkInsightsReportResult> = DarkInsightsReadEnvelope(generation = null, value = loadReport(period))

    suspend fun loadMonthlyTrend(months: List<YearMonth>): DarkInsightsTrendResult = DarkInsightsTrendResult.Unavailable

    suspend fun loadMonthlyTrendForLanding(months: List<YearMonth>): DarkInsightsReadEnvelope<DarkInsightsTrendResult> = DarkInsightsReadEnvelope(generation = null, value = loadMonthlyTrend(months))

    suspend fun loadMonthBudget(month: YearMonth): DarkBudgetReadState = DarkBudgetReadState.Failed(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)

    suspend fun loadMonthBudgetForLanding(month: YearMonth): DarkInsightsReadEnvelope<DarkBudgetReadState> = DarkInsightsReadEnvelope(generation = null, value = loadMonthBudget(month))

    /** Whether the current asset-balance read used by the Assets theme is wired. */
    val assetsAvailable: Boolean get() = false

    suspend fun loadAssets(): DarkInsightsAssetsResult = DarkInsightsAssetsResult.Unavailable

    suspend fun loadAssetsForLanding(): DarkInsightsReadEnvelope<DarkInsightsAssetsResult> = DarkInsightsReadEnvelope(generation = null, value = loadAssets())

    /** Whether the single-snapshot cashflow forecast read used by the Assets theme is wired. */
    val forecastAvailable: Boolean get() = false

    suspend fun loadForecast(
        horizon: ForecastHorizon,
        selectedAccountIds: Set<AccountId> = emptySet(),
    ): DarkInsightsForecastResult = DarkInsightsForecastResult.Unavailable

    suspend fun loadForecastForLanding(
        horizon: ForecastHorizon,
        selectedAccountIds: Set<AccountId> = emptySet(),
    ): DarkInsightsReadEnvelope<DarkInsightsForecastResult> = DarkInsightsReadEnvelope(generation = null, value = loadForecast(horizon, selectedAccountIds))

    suspend fun loadBudgetEditorState(month: YearMonth): DarkBudgetEditorStateResult = DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)

    suspend fun loadBudgetEditorStateForLanding(month: YearMonth): DarkInsightsReadEnvelope<DarkBudgetEditorStateResult> = DarkInsightsReadEnvelope(generation = null, value = loadBudgetEditorState(month))

    suspend fun loadBudgetEditorState(target: BudgetEditTarget): DarkBudgetEditorStateResult = loadBudgetEditorState(target.month)

    suspend fun loadBudgetEditorStateForLanding(target: BudgetEditTarget): DarkInsightsReadEnvelope<DarkBudgetEditorStateResult> = DarkInsightsReadEnvelope(generation = null, value = loadBudgetEditorState(target))

    suspend fun setBudgetLimit(
        target: BudgetEditTarget,
        scope: BudgetScope,
        limitMinorUnits: Long,
        expectedRevision: Long,
    ): DarkBudgetWriteResult = DarkBudgetWriteResult.Unavailable(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)

    suspend fun closeBudget(
        target: BudgetEditTarget,
        scope: BudgetScope,
        expectedRevision: Long,
    ): DarkBudgetWriteResult = DarkBudgetWriteResult.Unavailable(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)

    /**
     * Cancellation-safe write entry point: [onDispatchUncertain] is called once when the commit
     * may have reached the ledger but the caller never received an outcome (including coroutine
     * cancellation after dispatch). The CancellationException is still rethrown.
     */
    suspend fun setBudgetLimitWithDispatch(
        target: BudgetEditTarget,
        scope: BudgetScope,
        limitMinorUnits: Long,
        expectedRevision: Long,
        onDispatchUncertain: () -> Unit,
    ): DarkBudgetWriteResult = setBudgetLimit(target, scope, limitMinorUnits, expectedRevision)

    suspend fun closeBudgetWithDispatch(
        target: BudgetEditTarget,
        scope: BudgetScope,
        expectedRevision: Long,
        onDispatchUncertain: () -> Unit,
    ): DarkBudgetWriteResult = closeBudget(target, scope, expectedRevision)

    /** B16: reads the ledger-scoped local suggestion dismiss/snooze/dedupe state. */
    suspend fun loadSuggestionState(): DarkSuggestionStateRead = DarkSuggestionStateRead.Unavailable

    /** B16: persists the ledger-scoped local suggestion dismiss/snooze/dedupe state. */
    suspend fun saveSuggestionState(
        state: SuggestionDismissState,
        emittedAtEpochMs: Long,
    ): Boolean = false

    /** Whether the ledger-scoped suggestion inputs read (recurring bills + category spending) is wired. */
    val suggestionInputsAvailable: Boolean get() = false

    /** Reads the ledger-scoped recurring items and two-month category spending for [month] in [currency]. */
    suspend fun loadSuggestionInputs(
        month: YearMonth,
        currency: CurrencyUnit,
    ): DarkSuggestionInputsRead = DarkSuggestionInputsRead.Unavailable

    suspend fun loadSuggestionInputsForLanding(
        month: YearMonth,
        currency: CurrencyUnit,
    ): DarkInsightsReadEnvelope<DarkSuggestionInputsRead> = DarkInsightsReadEnvelope(generation = null, value = loadSuggestionInputs(month, currency))
}

/** Result of one ledger-scoped local suggestion state read; unwired never fabricates state. */
sealed interface DarkSuggestionStateRead {
    data class Ready(
        val state: SuggestionDismissState,
    ) : DarkSuggestionStateRead

    data object Unavailable : DarkSuggestionStateRead
}

/** Suggestion inputs read from the ledger: recurring due items and two-month category spending. */
data class DarkSuggestionInputs(
    val recurringItems: List<SuggestionRecurringItem> = emptyList(),
    val categorySpending: List<SuggestionCategorySpending> = emptyList(),
)

/** Result of one ledger-scoped suggestion inputs read; a failure is typed, never an empty read. */
sealed interface DarkSuggestionInputsRead {
    data class Ready(
        val inputs: DarkSuggestionInputs,
    ) : DarkSuggestionInputsRead

    /** The recurring-bill or monthly-activity surface is not wired or the runtime is not ready. */
    data object Unavailable : DarkSuggestionInputsRead

    data class Failed(
        val message: String,
    ) : DarkSuggestionInputsRead
}

/** One leased read value together with the generation captured while its lease was held. */
data class DarkInsightsReadEnvelope<T>(
    val generation: Generation?,
    val value: T,
)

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

    override val ledgerId: LedgerId?
        get() = runCatching { leaseScope.ledgerId }.getOrNull()

    override val recoveryGeneration: Int?
        get() = leaseScope.activeGenerationForLanding()

    override val runtimeGeneration: Generation?
        get() = runCatching { leaseScope.activeGenerationForLanding() }.getOrNull()

    override fun isCurrentGeneration(generation: Generation?): Boolean =
        generation == null ||
            runCatching { leaseScope.isCurrentGeneration(generation) }.getOrDefault(false)

    /**
     * Reads one report snapshot through the acquire-first report lease order (D-343 section 3.7).
     * The requested period, generation, query-instance catalog version and payload identity are
     * verified around the read; a stale graph, an advanced catalog or a payload from another
     * ledger / a duplicated currency axis is a typed failure, never a displayed value.
     */
    override suspend fun loadReport(period: P806Period): DarkInsightsReportResult =
        landLegacyRead(
            envelope = loadReportForLanding(period),
            stale = { DarkInsightsReportResult.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE) },
        )

    override suspend fun loadReportForLanding(period: P806Period): DarkInsightsReadEnvelope<DarkInsightsReportResult> {
        if (!available) return DarkInsightsReadEnvelope(generation = null, value = DarkInsightsReportResult.Unavailable)
        return withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedReportRead { facade, _ ->
                            loadReportInLease(facade, period)
                        }
                ) {
                    LeaseOutcome.NotReady ->
                        DarkInsightsReadEnvelope(generation = null, value = DarkInsightsReportResult.Unavailable)
                    is LeaseOutcome.Completed ->
                        DarkInsightsReadEnvelope(
                            generation = outcome.generation,
                            value = finishReport(outcome.value),
                        )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkInsightsReadEnvelope(
                    generation = null,
                    value = DarkInsightsReportResult.Failed(DARK_INSIGHTS_REPORT_FAILED_MESSAGE),
                )
            }
        }
    }

    /**
     * Reads the requested months through the monthly-activity use case through the acquire-first
     * lease order. An unwired port is `Unavailable`; a failed or inconsistent read is `Failed`; a
     * result whose generation was superseded while landing is discarded as a typed failure.
     */
    override suspend fun loadMonthlyTrend(months: List<YearMonth>): DarkInsightsTrendResult =
        landLegacyRead(
            envelope = loadMonthlyTrendForLanding(months),
            stale = { DarkInsightsTrendResult.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE) },
        )

    override suspend fun loadMonthlyTrendForLanding(months: List<YearMonth>): DarkInsightsReadEnvelope<DarkInsightsTrendResult> {
        val requestedMonths = months.distinct()
        if (requestedMonths.isEmpty()) {
            return DarkInsightsReadEnvelope(generation = null, value = DarkInsightsTrendResult.Unavailable)
        }
        return leasedOnIoWithGeneration<DarkInsightsTrendResult>(
            notReady = { DarkInsightsTrendResult.Unavailable },
            failed = { DarkInsightsTrendResult.Failed(DARK_INSIGHTS_TREND_FAILED_MESSAGE) },
        ) { facade, _ ->
            val query = facade.queryMonthlyActivity ?: return@leasedOnIoWithGeneration DarkInsightsTrendResult.Unavailable
            val activities = ArrayList<MonthlyActivity>(requestedMonths.size)
            for (month in requestedMonths) {
                when (val result = query.query(month)) {
                    is MonthlyActivityResult.Success -> activities += result.activity
                    MonthlyActivityResult.InvalidState,
                    MonthlyActivityResult.Unavailable,
                    -> return@leasedOnIoWithGeneration DarkInsightsTrendResult.Failed(DARK_INSIGHTS_TREND_FAILED_MESSAGE)
                }
            }
            DarkInsightsTrendResult.Ready(darkInsightsTrendDataFrom(activities))
        }
    }

    /**
     * Reads one month's typed budget state through the acquire-first lease order. Unwired or
     * unavailable ports and InvalidState are typed failures (never disguised as unset); a
     * superseded generation is discarded as a generation-changed failure.
     */
    override suspend fun loadMonthBudget(month: YearMonth): DarkBudgetReadState =
        landLegacyRead(
            envelope = loadMonthBudgetForLanding(month),
            stale = { DarkBudgetReadState.Failed(DARK_BUDGET_GENERATION_CHANGED_MESSAGE) },
        )

    override suspend fun loadMonthBudgetForLanding(month: YearMonth): DarkInsightsReadEnvelope<DarkBudgetReadState> =
        leasedOnIoWithGeneration<DarkBudgetReadState>(
            notReady = { DarkBudgetReadState.Failed(DARK_LEDGER_NOT_READY_MESSAGE) },
            failed = { DarkBudgetReadState.Failed(DARK_BUDGET_EDITOR_READ_FAILED_MESSAGE) },
        ) { facade, _ ->
            readBudgetStateInLease(facade, month)
        }

    override val assetsAvailable: Boolean
        get() = true

    override val forecastAvailable: Boolean
        get() = leaseScope.surfaces.p806CashflowForecast

    /**
     * Reads the same per-currency current balances the Assets page uses, stamped with the read
     * instant. It never derives asset balances from the report surplus and never synthesizes a
     * historical series.
     */
    override suspend fun loadAssets(): DarkInsightsAssetsResult =
        landLegacyRead(
            envelope = loadAssetsForLanding(),
            stale = { DarkInsightsAssetsResult.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE) },
        )

    override suspend fun loadAssetsForLanding(): DarkInsightsReadEnvelope<DarkInsightsAssetsResult> =
        leasedOnIoWithGeneration<DarkInsightsAssetsResult>(
            notReady = { DarkInsightsAssetsResult.Unavailable },
            failed = { DarkInsightsAssetsResult.Failed(DARK_INSIGHTS_ASSETS_FAILED_MESSAGE) },
        ) { facade, _ ->
            when (val result = loadAssetsInLease(facade)) {
                is DarkAssetsResult.Loaded ->
                    DarkInsightsAssetsResult.Ready(
                        DarkInsightsAssetsData(
                            currencyBlocks = result.data.currencyBlocks,
                            snapshotAt = facade.ledgerClock.now(),
                        ),
                    )
                is DarkAssetsResult.Unavailable -> DarkInsightsAssetsResult.Unavailable
            }
        }

    /**
     * Reads the single-snapshot cashflow forecast through the acquire-first lease order. An
     * unwired surface is Unavailable; a stale catalog/generation is a typed failure; the single
     * query call inside the lease is the only same-snapshot proof.
     */
    override suspend fun loadForecast(
        horizon: ForecastHorizon,
        selectedAccountIds: Set<AccountId>,
    ): DarkInsightsForecastResult =
        landLegacyRead(
            envelope = loadForecastForLanding(horizon, selectedAccountIds),
            stale = { DarkInsightsForecastResult.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE) },
        )

    override suspend fun loadForecastForLanding(
        horizon: ForecastHorizon,
        selectedAccountIds: Set<AccountId>,
    ): DarkInsightsReadEnvelope<DarkInsightsForecastResult> {
        if (!forecastAvailable) {
            return DarkInsightsReadEnvelope(generation = null, value = DarkInsightsForecastResult.Unavailable)
        }
        return leasedOnIoWithGeneration<DarkInsightsForecastResult>(
            notReady = { DarkInsightsForecastResult.Unavailable },
            failed = { DarkInsightsForecastResult.Failed(DARK_INSIGHTS_FORECAST_FAILED_MESSAGE) },
        ) { facade, _ ->
            loadForecastInLease(facade, horizon, selectedAccountIds)
        }
    }

    private fun loadForecastInLease(
        facade: P503LedgerFacade,
        horizon: ForecastHorizon,
        selectedAccountIds: Set<AccountId>,
    ): DarkInsightsForecastResult {
        val query = facade.p806CashflowForecastQuery ?: return DarkInsightsForecastResult.Unavailable
        val catalogVersion = query.catalogVersion
        if (facade.currentCatalogVersion != catalogVersion) {
            return DarkInsightsForecastResult.Failed(DARK_INSIGHTS_CATALOG_UPDATED_MESSAGE)
        }
        val result = query.query(facade.currency, horizon, selectedAccountIds)
        if (facade.currentCatalogVersion != catalogVersion) {
            return DarkInsightsForecastResult.Failed(DARK_INSIGHTS_CATALOG_UPDATED_MESSAGE)
        }
        return when (result) {
            is P806SnapshotResult.Success -> {
                val results = result.snapshot.results
                when (results.size) {
                    0 -> DarkInsightsForecastResult.Empty
                    1 -> DarkInsightsForecastResult.Ready(results.single())
                    else -> DarkInsightsForecastResult.Failed(DARK_INSIGHTS_FORECAST_INVALID_MESSAGE)
                }
            }
            is P806SnapshotResult.Failed ->
                when (result.failure) {
                    P806SnapshotFailure.CatalogVersionMismatch ->
                        DarkInsightsForecastResult.Failed(DARK_INSIGHTS_CATALOG_UPDATED_MESSAGE)
                    P806SnapshotFailure.InvalidState,
                    is P806SnapshotFailure.CatalogReference,
                    P806SnapshotFailure.MissingProjection,
                    P806SnapshotFailure.OccurredAtUnparseable,
                    P806SnapshotFailure.InvalidWindow,
                    -> DarkInsightsForecastResult.Failed(DARK_INSIGHTS_FORECAST_INVALID_MESSAGE)
                    P806SnapshotFailure.Unavailable ->
                        DarkInsightsForecastResult.Failed(DARK_INSIGHTS_FORECAST_FAILED_MESSAGE)
                }
        }
    }

    /**
     * Reads the whole budget editor state for [month] through the acquire-first lease order. A
     * missing surface, unresolvable catalog version, invalid-month read or superseded generation is
     * a typed [DarkBudgetEditorStateResult.Unavailable] — never an empty or zero editor.
     */
    override suspend fun loadBudgetEditorState(month: YearMonth): DarkBudgetEditorStateResult =
        landLegacyRead(
            envelope = loadBudgetEditorStateForLanding(month),
            stale = { DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_GENERATION_CHANGED_MESSAGE) },
        )

    override suspend fun loadBudgetEditorStateForLanding(month: YearMonth): DarkInsightsReadEnvelope<DarkBudgetEditorStateResult> {
        if (!budgetAvailable) {
            return DarkInsightsReadEnvelope(
                generation = null,
                value = DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE),
            )
        }
        return leasedOnIoWithGeneration<DarkBudgetEditorStateResult>(
            notReady = { DarkBudgetEditorStateResult.Unavailable(DARK_LEDGER_NOT_READY_MESSAGE) },
            failed = { DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_EDITOR_READ_FAILED_MESSAGE) },
        ) { facade, _ -> loadBudgetEditorStateInLease(facade, month) }
    }

    /**
     * Re-reads the editor state only while the frozen target's ledger identity and recovery
     * generation still match the lease this read runs under. A restored ledger that happens to
     * reuse the same ledger id cannot rebase an old editor.
     */
    override suspend fun loadBudgetEditorState(target: BudgetEditTarget): DarkBudgetEditorStateResult =
        landLegacyRead(
            envelope = loadBudgetEditorStateForLanding(target),
            stale = { DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_GENERATION_CHANGED_MESSAGE) },
        )

    override suspend fun loadBudgetEditorStateForLanding(target: BudgetEditTarget): DarkInsightsReadEnvelope<DarkBudgetEditorStateResult> {
        if (!budgetAvailable) {
            return DarkInsightsReadEnvelope(
                generation = null,
                value = DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE),
            )
        }
        return leasedOnIoWithGeneration<DarkBudgetEditorStateResult>(
            notReady = { DarkBudgetEditorStateResult.Unavailable(DARK_LEDGER_NOT_READY_MESSAGE) },
            failed = { DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_EDITOR_READ_FAILED_MESSAGE) },
        ) { facade, generation ->
            if (!budgetTargetIdentityMatches(target, facade.ledgerId, generation)) {
                return@leasedOnIoWithGeneration DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_GENERATION_CHANGED_MESSAGE)
            }
            loadBudgetEditorStateInLease(facade, target.month)
        }
    }

    override suspend fun setBudgetLimit(
        target: BudgetEditTarget,
        scope: BudgetScope,
        limitMinorUnits: Long,
        expectedRevision: Long,
    ): DarkBudgetWriteResult = setBudgetLimitWithDispatch(target, scope, limitMinorUnits, expectedRevision) {}

    override suspend fun setBudgetLimitWithDispatch(
        target: BudgetEditTarget,
        scope: BudgetScope,
        limitMinorUnits: Long,
        expectedRevision: Long,
        onDispatchUncertain: () -> Unit,
    ): DarkBudgetWriteResult =
        runBudgetWrite(target = target, onDispatchUncertain = onDispatchUncertain) { facade, markDispatched ->
            val save =
                facade.saveBudgetConfiguration
                    ?: return@runBudgetWrite null
            save.setLimit(
                ledgerId = facade.ledgerId,
                month = target.month,
                scope = scope,
                limitMinorUnits = limitMinorUnits,
                expectedRevision = expectedRevision,
                onCommitDispatch = markDispatched,
            )
        }

    override suspend fun closeBudget(
        target: BudgetEditTarget,
        scope: BudgetScope,
        expectedRevision: Long,
    ): DarkBudgetWriteResult = closeBudgetWithDispatch(target, scope, expectedRevision) {}

    override suspend fun closeBudgetWithDispatch(
        target: BudgetEditTarget,
        scope: BudgetScope,
        expectedRevision: Long,
        onDispatchUncertain: () -> Unit,
    ): DarkBudgetWriteResult =
        runBudgetWrite(target = target, onDispatchUncertain = onDispatchUncertain) { facade, markDispatched ->
            val save =
                facade.saveBudgetConfiguration
                    ?: return@runBudgetWrite null
            save.close(
                ledgerId = facade.ledgerId,
                month = target.month,
                scope = scope,
                expectedRevision = expectedRevision,
                onCommitDispatch = markDispatched,
            )
        }

    override suspend fun loadSuggestionState(): DarkSuggestionStateRead =
        landLegacyRead(
            envelope =
                leasedOnIoWithGeneration<DarkSuggestionStateRead>(
                    notReady = { DarkSuggestionStateRead.Unavailable },
                    failed = { DarkSuggestionStateRead.Unavailable },
                ) { facade, _ ->
                    val store =
                        facade.suggestionStateStore
                            ?: return@leasedOnIoWithGeneration DarkSuggestionStateRead.Unavailable
                    DarkSuggestionStateRead.Ready(store.loadState(facade.ledgerId))
                },
            stale = { DarkSuggestionStateRead.Unavailable },
        )

    override val ledgerCurrency: CurrencyUnit?
        get() = leaseScope.probe { facade -> facade.currency }

    override val suggestionInputsAvailable: Boolean
        get() = leaseScope.probe { facade -> facade.recurringBills != null && facade.queryMonthlyActivity != null } == true

    /**
     * Reads the recurring overview, the real today/now and the requested + previous natural
     * month's monthly activity inside ONE acquire-first lease; recurring items are scoped to the
     * requested month and the date-level today..today+3 window. An unwired port is
     * [DarkSuggestionInputsRead.Unavailable]; an invalid/failed monthly read, a mixed ledger or a
     * catalog advance while reading is a typed failure, never a zero/empty observation. A stale
     * generation lands as a failure.
     */
    override suspend fun loadSuggestionInputs(
        month: YearMonth,
        currency: CurrencyUnit,
    ): DarkSuggestionInputsRead =
        landLegacyRead(
            envelope = loadSuggestionInputsForLanding(month, currency),
            stale = { DarkSuggestionInputsRead.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE) },
        )

    override suspend fun loadSuggestionInputsForLanding(
        month: YearMonth,
        currency: CurrencyUnit,
    ): DarkInsightsReadEnvelope<DarkSuggestionInputsRead> =
        leasedOnIoWithGeneration<DarkSuggestionInputsRead>(
            notReady = { DarkSuggestionInputsRead.Unavailable },
            failed = { DarkSuggestionInputsRead.Failed(DARK_SUGGESTIONS_INPUTS_FAILED_MESSAGE) },
        ) { facade, _ ->
            loadSuggestionInputsInLease(facade, month, currency)
        }

    private fun loadSuggestionInputsInLease(
        facade: P503LedgerFacade,
        month: YearMonth,
        currency: CurrencyUnit,
    ): DarkSuggestionInputsRead {
        val recurringBills = facade.recurringBills ?: return DarkSuggestionInputsRead.Unavailable
        val activityQuery = facade.queryMonthlyActivity ?: return DarkSuggestionInputsRead.Unavailable
        val catalogVersion = facade.currentCatalogVersion
        val previousMonth = month.minus(1, DateTimeUnit.MONTH)
        val overview = recurringBills.overview(facade.ledgerId)
        val today = recurringBills.today()
        val nowEpochMs = recurringBills.now().toEpochMilliseconds()
        val currentMonthActivity =
            when (val result = activityQuery.query(month)) {
                is MonthlyActivityResult.Success -> result.activity
                MonthlyActivityResult.InvalidState,
                MonthlyActivityResult.Unavailable,
                -> return DarkSuggestionInputsRead.Failed(DARK_SUGGESTIONS_INPUTS_FAILED_MESSAGE)
            }
        val previousMonthActivity =
            when (val result = activityQuery.query(previousMonth)) {
                is MonthlyActivityResult.Success -> result.activity
                MonthlyActivityResult.InvalidState,
                MonthlyActivityResult.Unavailable,
                -> return DarkSuggestionInputsRead.Failed(DARK_SUGGESTIONS_INPUTS_FAILED_MESSAGE)
            }
        if (facade.currentCatalogVersion != catalogVersion) {
            return DarkSuggestionInputsRead.Failed(DARK_INSIGHTS_CATALOG_UPDATED_MESSAGE)
        }
        if (
            overview.ledgerId != facade.ledgerId ||
            currentMonthActivity.ledgerId != facade.ledgerId ||
            previousMonthActivity.ledgerId != facade.ledgerId ||
            currentMonthActivity.month != month ||
            previousMonthActivity.month != previousMonth
        ) {
            return DarkSuggestionInputsRead.Failed(DARK_SUGGESTIONS_INPUTS_INVALID_MESSAGE)
        }
        return when (
            val mapped =
                buildSuggestionInputs(
                    overview = overview,
                    currentMonthActivity = currentMonthActivity,
                    previousMonthActivity = previousMonthActivity,
                    currency = currency,
                    selectedMonth = month,
                    today = today,
                    nowEpochMs = nowEpochMs,
                )
        ) {
            SuggestionInputsResult.InvalidState ->
                DarkSuggestionInputsRead.Failed(DARK_SUGGESTIONS_INPUTS_INVALID_MESSAGE)
            is SuggestionInputsResult.Ready ->
                DarkSuggestionInputsRead.Ready(
                    DarkSuggestionInputs(
                        recurringItems = mapped.inputs.recurringItems,
                        categorySpending = mapped.inputs.categorySpending,
                    ),
                )
        }
    }

    override suspend fun saveSuggestionState(
        state: SuggestionDismissState,
        emittedAtEpochMs: Long,
    ): Boolean =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedCurrentGraph<Boolean> { facade, _ ->
                            val store =
                                facade.suggestionStateStore
                                    ?: return@leasedCurrentGraph false
                            store.saveState(facade.ledgerId, state, emittedAtEpochMs)
                            true
                        }
                ) {
                    LeaseOutcome.NotReady -> false
                    is LeaseOutcome.Completed ->
                        leaseScope.isCurrentGeneration(outcome.generation) && outcome.value
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                false
            }
        }

    /**
     * One budget configuration write inside the acquire-first lease order. A stale graph discards
     * the landing WITHOUT invoking [onWriteSuccess]; an accepted or replayed write invokes it once
     * on the current generation. Cancellation is always rethrown (never an unknown result).
     */
    private suspend fun runBudgetWrite(
        target: BudgetEditTarget,
        onDispatchUncertain: () -> Unit,
        block: (P503LedgerFacade, markDispatched: () -> Unit) -> BudgetCommandResult?,
    ): DarkBudgetWriteResult {
        if (!budgetAvailable) return DarkBudgetWriteResult.Unavailable(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)
        var writeDispatched = false
        return try {
            withContext(Dispatchers.IO) {
                try {
                    var writeSucceeded = false
                    val outcome =
                        leaseScope.leasedCurrentGraph<DarkBudgetWriteResult> { facade, generation ->
                            if (!budgetTargetIdentityMatches(target, facade.ledgerId, generation)) {
                                return@leasedCurrentGraph DarkBudgetWriteResult.Unavailable(DARK_BUDGET_TARGET_MISMATCH_MESSAGE)
                            }
                            val result =
                                block(facade) { writeDispatched = true }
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
                                if (writeSucceeded) {
                                    // A UI refresh callback can never reclassify a confirmed write as
                                    // Unknown: isolate every callback failure from the write result.
                                    runCatching { onWriteSuccess() }
                                }
                                outcome.value
                            }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    if (writeDispatched) {
                        DarkBudgetWriteResult.Unknown(DARK_BUDGET_WRITE_UNKNOWN_MESSAGE)
                    } else {
                        DarkBudgetWriteResult.Unavailable(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            if (writeDispatched) {
                // The caller may never learn whether the commit landed; preserve the frozen
                // uncertainty synchronously before rethrowing cancellation.
                runCatching { onDispatchUncertain() }
            }
            throw cancelled
        }
    }

    private fun budgetTargetIdentityMatches(
        target: BudgetEditTarget,
        facadeLedgerId: LedgerId,
        generation: Int,
    ): Boolean = target.ledgerId == facadeLedgerId && target.recoveryGeneration == generation

    private fun readBudgetStateInLease(
        facade: P503LedgerFacade,
        month: YearMonth,
    ): DarkBudgetReadState {
        val query =
            facade.queryBudgetMonth
                ?: return DarkBudgetReadState.Failed(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)
        val expectedCatalogVersion =
            facade.budgetExpectedCatalogVersion()
                ?: return DarkBudgetReadState.Failed(DARK_BUDGET_EDITOR_READ_FAILED_MESSAGE)
        return when (val result = query.queryView(facade.ledgerId, month, expectedCatalogVersion)) {
            is BudgetMonthViewResult.Success -> darkBudgetReadFrom(result.view)
            BudgetMonthViewResult.InvalidState -> DarkBudgetReadState.Failed(DARK_BUDGET_EDITOR_INVALID_MESSAGE)
            BudgetMonthViewResult.Unavailable -> DarkBudgetReadState.Failed(DARK_BUDGET_EDITOR_READ_FAILED_MESSAGE)
        }
    }

    private fun loadBudgetEditorStateInLease(
        facade: P503LedgerFacade,
        month: YearMonth,
    ): DarkBudgetEditorStateResult {
        val query =
            facade.queryBudgetMonth
                ?: return DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)
        val authorityReader =
            facade.budgetAuthorityReader
                ?: return DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE)
        val expectedCatalogVersion =
            facade.budgetExpectedCatalogVersion()
                ?: return DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_EDITOR_READ_FAILED_MESSAGE)
        val catalog = facade.currentAuthoritativeCatalog()
        return when (val viewResult = query.queryView(facade.ledgerId, month, expectedCatalogVersion)) {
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

    private sealed interface ReportLeaseOutcome {
        data object Unavailable : ReportLeaseOutcome

        data class Failed(
            val message: String,
        ) : ReportLeaseOutcome

        data class Captured(
            val catalogVersion: Long,
            val request: P806ReportRequestIdentity,
            val result: P806SnapshotResult<P806ReportView>,
        ) : ReportLeaseOutcome
    }

    private fun loadReportInLease(
        facade: P503LedgerFacade,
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
        // Re-check the catalog generation after the read: a catalog advance while the read ran
        // must not land as this screen's snapshot. The lease generation is validated by the
        // caller at its landing check.
        if (facade.currentCatalogVersion != catalogVersion) {
            return ReportLeaseOutcome.Failed(DARK_INSIGHTS_CATALOG_UPDATED_MESSAGE)
        }
        if (result is P806SnapshotResult.Success && !p806ReportPayloadAccepts(result.snapshot, request)) {
            return ReportLeaseOutcome.Failed(DARK_INSIGHTS_REPORT_INVALID_MESSAGE)
        }
        return ReportLeaseOutcome.Captured(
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

    private suspend fun <T> leasedOnIoWithGeneration(
        notReady: () -> T,
        failed: () -> T,
        block: (P503LedgerFacade, Generation) -> T,
    ): DarkInsightsReadEnvelope<T> =
        withContext(Dispatchers.IO) {
            try {
                when (val outcome = leaseScope.leasedCurrentGraph(block)) {
                    LeaseOutcome.NotReady ->
                        DarkInsightsReadEnvelope(generation = null, value = notReady())
                    is LeaseOutcome.Completed ->
                        DarkInsightsReadEnvelope(generation = outcome.generation, value = outcome.value)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkInsightsReadEnvelope(generation = null, value = failed())
            }
        }

    private fun <T> landLegacyRead(
        envelope: DarkInsightsReadEnvelope<T>,
        stale: () -> T,
    ): T =
        if (envelope.generation == null || leaseScope.isCurrentGeneration(envelope.generation)) {
            envelope.value
        } else {
            stale()
        }
}
