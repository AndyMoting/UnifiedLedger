package com.unifiedledger.ui

import com.unifiedledger.application.BudgetAuthorityReader
import com.unifiedledger.application.CatalogAuthority
import com.unifiedledger.application.CatalogAuthorityReader
import com.unifiedledger.application.CatalogConsumerSession
import com.unifiedledger.application.CommitOnceInvocationTracker
import com.unifiedledger.application.ConfirmedExpenseReceipt
import com.unifiedledger.application.ConfirmedExpenseTransactionFactory
import com.unifiedledger.application.ConfirmedIncomeReceipt
import com.unifiedledger.application.ConfirmedManualExpenseCommitPort
import com.unifiedledger.application.ConfirmedManualExpenseIdSource
import com.unifiedledger.application.ConfirmedManualExpenseResult
import com.unifiedledger.application.ConfirmedTransferReceipt
import com.unifiedledger.application.CurrentVersionRow
import com.unifiedledger.application.ExecuteConfirmedManualExpense
import com.unifiedledger.application.ExecuteManualExpenseSave
import com.unifiedledger.application.ExecuteManualExpenseSubmission
import com.unifiedledger.application.ForecastHorizon
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.ManualExpenseCommitRecord
import com.unifiedledger.application.ManualExpenseRequestIdSource
import com.unifiedledger.application.ManualIncomeCommitRecord
import com.unifiedledger.application.ManualTransferCommitRecord
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.MonthlyCurrencyActivity
import com.unifiedledger.application.P806AccountCurrencyTotal
import com.unifiedledger.application.P806CashflowForecastRequest
import com.unifiedledger.application.P806CashflowForecastSnapshot
import com.unifiedledger.application.P806CategoryCurrencyTotal
import com.unifiedledger.application.P806CategoryView
import com.unifiedledger.application.P806CurrencyTransactionCount
import com.unifiedledger.application.P806CurrencyView
import com.unifiedledger.application.P806Period
import com.unifiedledger.application.P806PeriodResolution
import com.unifiedledger.application.P806Periods
import com.unifiedledger.application.P806ReportRequest
import com.unifiedledger.application.P806ReportSnapshot
import com.unifiedledger.application.P806ReportView
import com.unifiedledger.application.P806ResolvedPeriod
import com.unifiedledger.application.P806SnapshotResult
import com.unifiedledger.application.P806Span
import com.unifiedledger.application.P806TransactionPage
import com.unifiedledger.application.P806Window
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.QueryBudgetMonth
import com.unifiedledger.application.QueryLedgerCurrentState
import com.unifiedledger.application.QueryLedgerEntryRows
import com.unifiedledger.application.QueryManualExpenseOptions
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.ResolveManualExpenseCommitStatus
import com.unifiedledger.application.SaveBudgetConfiguration
import com.unifiedledger.application.SuggestionDismissState
import com.unifiedledger.application.SummarizeLedgerActivity
import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.DomainViolation
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.shell.DarkBudgetReadState
import com.unifiedledger.ui.shell.DarkInsightsAssetsResult
import com.unifiedledger.ui.shell.DarkInsightsForecastResult
import com.unifiedledger.ui.shell.DarkInsightsGateway
import com.unifiedledger.ui.shell.DarkInsightsReadEnvelope
import com.unifiedledger.ui.shell.DarkInsightsReportResult
import com.unifiedledger.ui.shell.DarkInsightsTrendData
import com.unifiedledger.ui.shell.DarkInsightsTrendResult
import com.unifiedledger.ui.shell.DarkSuggestionInputsRead
import com.unifiedledger.ui.shell.DarkSuggestionStateRead
import kotlinx.coroutines.CompletableDeferred
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.time.Instant

internal val darkInsightsLedgerId = LedgerId("ledger-local-test")
internal val darkInsightsOtherLedgerId = LedgerId("ledger-other")
internal val darkInsightsCny = CurrencyUnit("CNY", 2)
internal val darkInsightsUsd = CurrencyUnit("USD", 2)

internal val darkInsightsExpenseCnyId = AccountId("expense-cny")
internal val darkInsightsExpenseUsdId = AccountId("expense-usd")
internal val darkInsightsAssetCnyId = AccountId("asset-cny")

internal val darkInsightsReadInstant = Instant.parse("2026-11-18T02:00:00Z")
internal val darkInsightsToday = LocalDate(2026, 11, 18)
internal val darkInsightsClock = LedgerClock { darkInsightsReadInstant }

// ---------------------------------------------------------------- pure fixtures

internal fun darkInsightsMonthPeriod(): P806ResolvedPeriod =
    P806ResolvedPeriod(
        window = P806Window(startEpochNanos = 1_000L, endEpochNanos = 2_000L),
        startDate = LocalDate(2026, 11, 1),
        endDateInclusive = LocalDate(2026, 11, 30),
        dayCount = 30,
    )

internal fun darkInsightsSpan(
    earliest: String = "2026-11-01T00:00:00Z",
    latest: String = "2026-11-03T02:00:00Z",
): P806Span = P806Span(earliest = Instant.parse(earliest), latest = Instant.parse(latest))

internal fun darkInsightsCurrencyView(
    currency: CurrencyUnit = darkInsightsCny,
    income: Long = 5_000L,
    netExpense: Long = 3_500L,
    dailyAverage: Long? = 117L,
    count: Int = 4,
): P806CurrencyView =
    P806CurrencyView(
        currency = currency,
        ordinaryIncomeMinorUnits = income,
        netExpenseMinorUnits = netExpense,
        balanceMinorUnits = income - netExpense,
        positiveExpenseMinorUnits = if (netExpense >= 0L) netExpense else 0L,
        refundMinorUnits = if (netExpense >= 0L) 0L else netExpense,
        dailyAverageMinorUnits = dailyAverage,
        transactionCount = count,
    )

internal fun darkInsightsReportView(
    period: P806ResolvedPeriod? = darkInsightsMonthPeriod(),
    currencies: List<P806CurrencyView> = listOf(darkInsightsCurrencyView()),
    expenseCategories: List<P806CategoryView> = emptyList(),
    incomeCategories: List<P806CategoryView> = emptyList(),
    uncategorizedExpense: List<P806CategoryCurrencyTotal> = emptyList(),
    uncategorizedIncome: List<P806CategoryCurrencyTotal> = emptyList(),
    transactionCount: Int = 4,
    futureCount: Int = 0,
    span: P806Span? = darkInsightsSpan(),
): P806ReportView =
    P806ReportView(
        ledgerId = darkInsightsLedgerId,
        period = period,
        currencies = currencies,
        expenseCategories = expenseCategories,
        incomeCategories = incomeCategories,
        uncategorizedExpenseTotals = uncategorizedExpense,
        uncategorizedIncomeTotals = uncategorizedIncome,
        transactionCount = transactionCount,
        futureTransactionCount = futureCount,
        detailPage = P806TransactionPage(rows = emptyList(), nextCursor = null),
        detailCount = transactionCount,
        span = span,
    )

internal fun darkInsightsMonthlyCurrency(
    currency: CurrencyUnit,
    income: Long,
    netExpense: Long,
    count: Int,
): MonthlyCurrencyActivity =
    MonthlyCurrencyActivity(
        currency = currency,
        ordinaryIncomeMinorUnits = income,
        netExpenseMinorUnits = netExpense,
        balanceMinorUnits = income - netExpense,
        positiveExpenseMinorUnits = if (netExpense >= 0L) netExpense else 0L,
        refundMinorUnits = if (netExpense >= 0L) 0L else netExpense,
        transactionCount = count,
        countByKind = emptyMap(),
    )

internal fun darkInsightsMonthlyActivity(
    month: YearMonth,
    currencies: List<MonthlyCurrencyActivity>,
): MonthlyActivity =
    MonthlyActivity(
        ledgerId = darkInsightsLedgerId,
        month = month,
        currencies = currencies,
        expenseCategories = emptyList(),
        incomeCategories = emptyList(),
    )

// ---------------------------------------------------------------- gateway fixtures

internal fun darkInsightsCatalogFor(targetLedgerId: LedgerId = darkInsightsLedgerId): LedgerCatalog =
    (
        LedgerCatalog.create(
            accounts =
                listOf(
                    Account(
                        id = darkInsightsExpenseCnyId,
                        ledgerId = targetLedgerId,
                        kind = AccountKind.EXPENSE,
                        currency = darkInsightsCny,
                        ownedByUser = false,
                        realAccount = false,
                        name = "餐饮",
                    ),
                    Account(
                        id = darkInsightsExpenseUsdId,
                        ledgerId = targetLedgerId,
                        kind = AccountKind.EXPENSE,
                        currency = darkInsightsUsd,
                        ownedByUser = false,
                        realAccount = false,
                        name = "餐饮美元",
                    ),
                    Account(
                        id = darkInsightsAssetCnyId,
                        ledgerId = targetLedgerId,
                        kind = AccountKind.ASSET,
                        currency = darkInsightsCny,
                        ownedByUser = true,
                        realAccount = true,
                        name = "现金",
                    ),
                ),
            categories = emptyList(),
        ) as DomainResult.Success
    ).value

internal fun darkInsightsExpenseTotal(
    currency: CurrencyUnit,
    accountId: AccountId,
    positive: Long,
    refund: Long = 0L,
): P806AccountCurrencyTotal =
    P806AccountCurrencyTotal(
        accountId = accountId,
        currency = currency,
        positiveMinorUnits = positive,
        refundMinorUnits = refund,
        totalMinorUnits = positive + refund,
    )

internal fun darkInsightsWindowFor(
    period: P806Period,
    ledgerSpan: P806Span?,
): P806Window? =
    when (val resolution = P806Periods.resolve(period, darkInsightsToday, ledgerSpan)) {
        is P806PeriodResolution.Resolved -> resolution.period.window
        P806PeriodResolution.InvalidWindow,
        P806PeriodResolution.NotApplicable,
        -> null
    }

internal fun darkInsightsReportSnapshot(
    period: P806Period,
    catalogVersion: Long = 7L,
    axis: List<CurrencyUnit> = listOf(darkInsightsCny),
    totals: List<P806AccountCurrencyTotal> = listOf(darkInsightsExpenseTotal(darkInsightsCny, darkInsightsExpenseCnyId, 3_000L)),
    transactionCount: Int = 4,
    currencyCounts: List<P806CurrencyTransactionCount> = axis.map { currency -> P806CurrencyTransactionCount(currency, transactionCount) },
    ledgerSpan: P806Span? = darkInsightsSpan(),
    window: P806Window? = darkInsightsWindowFor(period, ledgerSpan),
): P806ReportSnapshot =
    P806ReportSnapshot(
        catalogVersion = catalogVersion,
        window = window,
        span = ledgerSpan,
        currencyAxis = axis,
        postingTotals = totals,
        transactionCount = transactionCount,
        currencyCounts = currencyCounts,
        futureTransactionCount = 0,
        firstPage = P806TransactionPage(rows = emptyList(), nextCursor = null),
        detailCount = transactionCount,
    )

internal fun darkInsightsExpenseRow(
    id: String,
    statisticsAt: Instant,
    amountMinor: Long,
): LedgerEntryRow =
    LedgerEntryRow(
        transactionId = TransactionId(id),
        currentVersionId = TransactionVersionId("v-$id"),
        kind = TransactionKind.EXPENSE,
        occurredAt = statisticsAt,
        statisticsAt = statisticsAt,
        note = "测试",
        postings =
            listOf(
                Posting(
                    id = PostingId("p-expense-$id"),
                    accountId = darkInsightsExpenseCnyId,
                    amount = Money.ofMinor(amountMinor, darkInsightsCny),
                ),
                Posting(
                    id = PostingId("p-asset-$id"),
                    accountId = darkInsightsAssetCnyId,
                    amount = Money.ofMinor(-amountMinor, darkInsightsCny),
                ),
            ),
    )

internal open class DarkInsightsFakeReadPort : LedgerCurrentStateReadPort {
    var reportAnswer: (P806ReportRequest) -> P806SnapshotResult<P806ReportSnapshot> = {
        error("report answer not configured")
    }
    val reportRequests = mutableListOf<P806ReportRequest>()
    var rows: List<LedgerEntryRow> = emptyList()
    var activityCurrencies: List<CurrencyUnit> = listOf(CurrencyUnit("CNY", 2))
    var failMonthlyRows: Boolean = false

    override fun readReportSnapshot(request: P806ReportRequest): P806SnapshotResult<P806ReportSnapshot> {
        reportRequests += request
        return reportAnswer(request)
    }

    var forecastAnswer: (P806CashflowForecastRequest) -> P806SnapshotResult<P806CashflowForecastSnapshot> = {
        error("forecast answer not configured")
    }
    val forecastRequests = mutableListOf<P806CashflowForecastRequest>()

    override fun readCashflowForecastSnapshot(
        request: P806CashflowForecastRequest,
    ): P806SnapshotResult<P806CashflowForecastSnapshot> {
        forecastRequests += request
        return forecastAnswer(request)
    }

    override fun loadLedgerEntryRows(ledgerId: LedgerId): List<LedgerEntryRow> = rows

    override fun loadLedgerActivityCurrencies(ledgerId: LedgerId): List<CurrencyUnit> = activityCurrencies

    override fun loadLedgerEntryRowsInWindow(
        ledgerId: LedgerId,
        startEpochNanosInclusive: Long,
        endEpochNanosExclusive: Long,
    ): List<LedgerEntryRow> {
        if (failMonthlyRows) error("monthly rows unavailable")
        return rows.filter { row ->
            val nanos = row.statisticsAt.toEpochMilliseconds() * 1_000_000L
            nanos >= startEpochNanosInclusive && nanos < endEpochNanosExclusive
        }
    }

    override fun loadCurrentRows(ledgerId: LedgerId): List<CurrentVersionRow> = emptyList()

    override fun findManualExpenseByRequest(
        ledgerId: LedgerId,
        requestId: RequestId,
    ): ManualExpenseCommitRecord? = null

    override fun findManualExpenseByReceipt(
        ledgerId: LedgerId,
        receipt: ConfirmedExpenseReceipt,
    ): ManualExpenseCommitRecord? = null

    override fun findManualIncomeByRequest(
        ledgerId: LedgerId,
        requestId: RequestId,
    ): ManualIncomeCommitRecord? = null

    override fun findManualIncomeByReceipt(
        ledgerId: LedgerId,
        receipt: ConfirmedIncomeReceipt,
    ): ManualIncomeCommitRecord? = null

    override fun findManualTransferByRequest(
        ledgerId: LedgerId,
        requestId: RequestId,
    ): ManualTransferCommitRecord? = null

    override fun findManualTransferByReceipt(
        ledgerId: LedgerId,
        receipt: ConfirmedTransferReceipt,
    ): ManualTransferCommitRecord? = null
}

internal class DarkInsightsAuthorityReader(
    var current: CatalogAuthority,
) : CatalogAuthorityReader {
    override fun load(ledgerId: LedgerId): CatalogAuthority? = current
}

internal class DarkInsightsSetup(
    val reader: DarkInsightsAuthorityReader,
    val port: DarkInsightsFakeReadPort,
    val session: CatalogConsumerSession,
    val facade: P503LedgerFacade,
)

internal fun darkInsightsBuildFacade(
    ledger: LedgerId,
    catalog: LedgerCatalog,
    readPort: LedgerCurrentStateReadPort,
    catalogSession: CatalogConsumerSession? = null,
    queryBudgetMonth: QueryBudgetMonth? = null,
    budgetExpectedCatalogVersion: () -> Long? = { null },
    queryLedgerEntryRows: QueryLedgerEntryRows? = null,
    budgetAuthorityReader: BudgetAuthorityReader? = null,
    saveBudgetConfiguration: SaveBudgetConfiguration? = null,
): P503LedgerFacade {
    val resolver = ResolveManualExpenseCommitStatus(readPort)
    val commitPort =
        ConfirmedManualExpenseCommitPort { _, _, _, _, _ ->
            ConfirmedManualExpenseResult.Rejected(DomainViolation.InvalidOrdinaryExpense)
        }
    val tracker = CommitOnceInvocationTracker(commitPort)
    val executeConfirmed =
        ExecuteConfirmedManualExpense(
            tracker,
            ConfirmedManualExpenseIdSource { error("unused id source") },
            ConfirmedExpenseTransactionFactory { _, _ -> error("unused factory") },
        )
    val submission = ExecuteManualExpenseSubmission(ExecuteManualExpenseSave(executeConfirmed), tracker, resolver)
    return P503LedgerFacade(
        ledgerId = ledger,
        currency = darkInsightsCny,
        catalog = catalog,
        parseAmount = ParseManualExpenseAmount(),
        baseOptionsProvider = QueryManualExpenseOptions(ledger, catalog),
        baseQueryCurrentState = QueryLedgerCurrentState(readPort, ledger, catalog),
        resolveCommitStatus = resolver,
        submitExpense = submission,
        requestIdSource = ManualExpenseRequestIdSource { RequestId("req-insights-test") },
        ledgerClock = darkInsightsClock,
        baseSummarizeActivity = SummarizeLedgerActivity(catalog),
        baseQueryLedgerEntryRows = queryLedgerEntryRows,
        catalogSession = catalogSession,
        queryBudgetMonth = queryBudgetMonth,
        saveBudgetConfiguration = saveBudgetConfiguration,
        budgetAuthorityReader = budgetAuthorityReader,
        budgetExpectedCatalogVersion = budgetExpectedCatalogVersion,
    )
}

internal fun darkInsightsSessionSetup(
    port: DarkInsightsFakeReadPort = DarkInsightsFakeReadPort(),
    authorityVersion: Long = 7L,
    withClock: Boolean = true,
    targetLedgerId: LedgerId = darkInsightsLedgerId,
    catalog: LedgerCatalog = darkInsightsCatalogFor(targetLedgerId),
    answer: (P806ReportRequest) -> P806SnapshotResult<P806ReportSnapshot> = { request ->
        P806SnapshotResult.Success(
            darkInsightsReportSnapshot(period = request.period, catalogVersion = authorityVersion),
        )
    },
): DarkInsightsSetup {
    port.reportAnswer = answer
    val reader = DarkInsightsAuthorityReader(CatalogAuthority(targetLedgerId, catalog, authorityVersion))
    val session =
        CatalogConsumerSession(
            reader = reader,
            ledgerId = targetLedgerId,
            initialAuthority = reader.current,
            readPort = port,
            clock = if (withClock) darkInsightsClock else null,
        )
    val facade =
        darkInsightsBuildFacade(
            ledger = darkInsightsLedgerId,
            catalog = catalog,
            readPort = port,
            catalogSession = session,
        )
    return DarkInsightsSetup(reader, port, session, facade)
}

internal class DarkInsightsGraph(
    val facade: P503LedgerFacade,
)

internal fun darkInsightsScopeFor(facade: P503LedgerFacade): LedgerLeaseScope {
    val owner =
        LedgerRuntimeOwner(
            openGeneration = { DarkInsightsGraph(facade) },
            closeGraph = {},
            facadeOf = { graph -> graph.facade },
        )
    owner.startup()
    return LedgerLeaseScope(owner)
}

internal fun darkInsightsOwnerWithRecordedLeaseDepths(
    facade: P503LedgerFacade,
    depths: MutableList<Int>,
): Pair<LedgerLeaseScope, LedgerRuntimeOwner<DarkInsightsGraph>> {
    val ownerHolder = arrayOfNulls<LedgerRuntimeOwner<DarkInsightsGraph>>(1)
    val owner =
        LedgerRuntimeOwner(
            openGeneration = { DarkInsightsGraph(facade) },
            closeGraph = {},
            facadeOf = { graph ->
                val current = ownerHolder[0] ?: error("owner not initialized")
                depths += current.inFlightLeaseCount
                graph.facade
            },
        )
    ownerHolder[0] = owner
    owner.startup()
    return LedgerLeaseScope(owner) to owner
}

internal class DarkInsightsFakeGateway(
    var isAvailable: Boolean = true,
    var isTrendAvailable: Boolean? = null,
    var isAssetsAvailable: Boolean? = null,
    var isForecastAvailable: Boolean? = null,
) : DarkInsightsGateway {
    override val available: Boolean get() = isAvailable

    override val trendAvailable: Boolean get() = isTrendAvailable ?: isAvailable

    override val assetsAvailable: Boolean get() = isAssetsAvailable ?: isAvailable

    override val forecastAvailable: Boolean get() = isForecastAvailable ?: isAvailable

    override var ledgerId: LedgerId? = null

    override var ledgerCurrency: CurrencyUnit? = null

    val reportPeriods = mutableListOf<P806Period>()
    val reportResults = ArrayDeque<DarkInsightsReportResult>()
    val trendMonthsCalls = mutableListOf<List<YearMonth>>()
    val budgetMonths = mutableListOf<YearMonth>()
    var trendResult: DarkInsightsTrendResult = DarkInsightsTrendResult.Ready(DarkInsightsTrendData(emptyList()))
    var budgetResult: DarkBudgetReadState = DarkBudgetReadState.Unset
    var reportFailure: Throwable? = null
    var trendFailure: Throwable? = null
    var budgetFailure: Throwable? = null
    var readGeneration: Int? = null
    var currentGeneration: Int? = null
    var assetsReadGeneration: Int? = null
    var reportHandler: (suspend (P806Period) -> DarkInsightsReportResult)? = null
    var trendHandler: (suspend (List<YearMonth>) -> DarkInsightsTrendResult)? = null
    var budgetHandler: (suspend (YearMonth) -> DarkBudgetReadState)? = null
    var assetsHandler: (suspend () -> DarkInsightsAssetsResult)? = null
    var assetsFailure: Throwable? = null
    var assetsResult: DarkInsightsAssetsResult = DarkInsightsAssetsResult.Unavailable
    var assetsCallCount: Int = 0
        private set
    var forecastReadGeneration: Int? = null
    var forecastFailure: Throwable? = null
    var forecastResult: DarkInsightsForecastResult = DarkInsightsForecastResult.Unavailable
    var forecastHandler: (suspend (ForecastHorizon, Set<AccountId>) -> DarkInsightsForecastResult)? = null
    val forecastRequests = mutableListOf<Pair<ForecastHorizon, Set<AccountId>>>()
    val forecastCallCount: Int get() = forecastRequests.size

    override val runtimeGeneration: Int? get() = currentGeneration

    override fun isCurrentGeneration(generation: Int?): Boolean = generation == null || currentGeneration == null || generation == currentGeneration

    override suspend fun loadReport(period: P806Period): DarkInsightsReportResult {
        reportPeriods += period
        reportHandler?.let { return it(period) }
        reportFailure?.let { throw it }
        return if (reportResults.isNotEmpty()) reportResults.removeFirst() else DarkInsightsReportResult.Unavailable
    }

    override suspend fun loadReportForLanding(period: P806Period): DarkInsightsReadEnvelope<DarkInsightsReportResult> =
        DarkInsightsReadEnvelope(
            generation = readGeneration ?: currentGeneration,
            value = loadReport(period),
        )

    override suspend fun loadMonthlyTrend(months: List<YearMonth>): DarkInsightsTrendResult {
        trendMonthsCalls += months
        trendHandler?.let { return it(months) }
        trendFailure?.let { throw it }
        return trendResult
    }

    override suspend fun loadMonthlyTrendForLanding(months: List<YearMonth>): DarkInsightsReadEnvelope<DarkInsightsTrendResult> =
        DarkInsightsReadEnvelope(
            generation = readGeneration ?: currentGeneration,
            value = loadMonthlyTrend(months),
        )

    override suspend fun loadMonthBudget(month: YearMonth): DarkBudgetReadState {
        budgetMonths += month
        budgetHandler?.let { return it(month) }
        budgetFailure?.let { throw it }
        return budgetResult
    }

    override suspend fun loadMonthBudgetForLanding(month: YearMonth): DarkInsightsReadEnvelope<DarkBudgetReadState> =
        DarkInsightsReadEnvelope(
            generation = readGeneration ?: currentGeneration,
            value = loadMonthBudget(month),
        )

    override suspend fun loadAssets(): DarkInsightsAssetsResult {
        assetsCallCount += 1
        assetsHandler?.let { return it() }
        assetsFailure?.let { throw it }
        return assetsResult
    }

    override suspend fun loadAssetsForLanding(): DarkInsightsReadEnvelope<DarkInsightsAssetsResult> =
        DarkInsightsReadEnvelope(
            generation = assetsReadGeneration ?: readGeneration ?: currentGeneration,
            value = loadAssets(),
        )

    override suspend fun loadForecast(
        horizon: ForecastHorizon,
        selectedAccountIds: Set<AccountId>,
    ): DarkInsightsForecastResult {
        forecastRequests += horizon to selectedAccountIds
        forecastHandler?.let { return it(horizon, selectedAccountIds) }
        forecastFailure?.let { throw it }
        return forecastResult
    }

    override suspend fun loadForecastForLanding(
        horizon: ForecastHorizon,
        selectedAccountIds: Set<AccountId>,
    ): DarkInsightsReadEnvelope<DarkInsightsForecastResult> =
        DarkInsightsReadEnvelope(
            generation = forecastReadGeneration ?: readGeneration ?: currentGeneration,
            value = loadForecast(horizon, selectedAccountIds),
        )

    var isSuggestionInputsAvailable: Boolean? = null

    override val suggestionInputsAvailable: Boolean get() = isSuggestionInputsAvailable ?: isAvailable

    val suggestionInputsRequests = mutableListOf<Pair<YearMonth, CurrencyUnit>>()
    var suggestionInputsResult: DarkSuggestionInputsRead = DarkSuggestionInputsRead.Unavailable
    var suggestionInputsFailure: Throwable? = null
    var suggestionInputsReadGeneration: Int? = null
    var suggestionInputsHandler: (suspend (YearMonth, CurrencyUnit) -> DarkSuggestionInputsRead)? = null

    override suspend fun loadSuggestionInputs(
        month: YearMonth,
        currency: CurrencyUnit,
    ): DarkSuggestionInputsRead {
        suggestionInputsRequests += month to currency
        suggestionInputsHandler?.let { return it(month, currency) }
        suggestionInputsFailure?.let { throw it }
        return suggestionInputsResult
    }

    override suspend fun loadSuggestionInputsForLanding(
        month: YearMonth,
        currency: CurrencyUnit,
    ): DarkInsightsReadEnvelope<DarkSuggestionInputsRead> =
        DarkInsightsReadEnvelope(
            generation = suggestionInputsReadGeneration ?: readGeneration ?: currentGeneration,
            value = loadSuggestionInputs(month, currency),
        )

    var suggestionStateRead: DarkSuggestionStateRead = DarkSuggestionStateRead.Ready(SuggestionDismissState())
    var suggestionStateFailure: Throwable? = null
    val savedSuggestionStates = mutableListOf<SuggestionDismissState>()
    val saveStartedSuggestionStates = mutableListOf<SuggestionDismissState>()
    var saveSuggestionStateResult: Boolean = true
    var saveSuggestionStateGate: CompletableDeferred<Unit>? = null

    override suspend fun loadSuggestionState(): DarkSuggestionStateRead {
        suggestionStateFailure?.let { throw it }
        return suggestionStateRead
    }

    override suspend fun saveSuggestionState(
        state: SuggestionDismissState,
        emittedAtEpochMs: Long,
    ): Boolean {
        saveStartedSuggestionStates += state
        saveSuggestionStateGate?.await()
        if (!saveSuggestionStateResult) return false
        savedSuggestionStates += state
        return true
    }
}
