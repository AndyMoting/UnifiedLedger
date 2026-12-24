package com.unifiedledger.ui

import com.unifiedledger.application.BudgetAuthorityReader
import com.unifiedledger.application.BudgetMonthConfigReader
import com.unifiedledger.application.BudgetMonthConfigRow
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
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.ManualExpenseCommitRecord
import com.unifiedledger.application.ManualExpenseRequestIdSource
import com.unifiedledger.application.ManualIncomeCommitRecord
import com.unifiedledger.application.ManualTransferCommitRecord
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.MonthlyContributionReadFailure
import com.unifiedledger.application.MonthlyContributionReadPort
import com.unifiedledger.application.MonthlyContributionReadResult
import com.unifiedledger.application.MonthlyCurrencyActivity
import com.unifiedledger.application.P806AccountCurrencyTotal
import com.unifiedledger.application.P806CategoryCurrencyTotal
import com.unifiedledger.application.P806CategoryView
import com.unifiedledger.application.P806CurrencyTransactionCount
import com.unifiedledger.application.P806CurrencyView
import com.unifiedledger.application.P806Period
import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.application.P806PeriodResolution
import com.unifiedledger.application.P806Periods
import com.unifiedledger.application.P806ReportRequest
import com.unifiedledger.application.P806ReportSnapshot
import com.unifiedledger.application.P806ReportView
import com.unifiedledger.application.P806ResolvedPeriod
import com.unifiedledger.application.P806SnapshotFailure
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
import com.unifiedledger.application.SummarizeLedgerActivity
import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.BudgetId
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.CategoryId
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
import com.unifiedledger.ui.shell.DARK_INSIGHTS_CATALOG_UPDATED_MESSAGE
import com.unifiedledger.ui.shell.DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DARK_INSIGHTS_REPORT_INVALID_MESSAGE
import com.unifiedledger.ui.shell.DARK_INSIGHTS_TREND_FAILED_MESSAGE
import com.unifiedledger.ui.shell.DarkBudgetProgress
import com.unifiedledger.ui.shell.DarkInsightsCategoryAmount
import com.unifiedledger.ui.shell.DarkInsightsCategoryNode
import com.unifiedledger.ui.shell.DarkInsightsController
import com.unifiedledger.ui.shell.DarkInsightsGateway
import com.unifiedledger.ui.shell.DarkInsightsReportResult
import com.unifiedledger.ui.shell.DarkInsightsTrendData
import com.unifiedledger.ui.shell.DarkInsightsTrendResult
import com.unifiedledger.ui.shell.DarkInsightsTrendSeries
import com.unifiedledger.ui.shell.LedgerLeaseDarkInsightsGateway
import com.unifiedledger.ui.shell.darkInsightsAbsMinorUnits
import com.unifiedledger.ui.shell.darkInsightsAlphaTier
import com.unifiedledger.ui.shell.darkInsightsBudgetStatusText
import com.unifiedledger.ui.shell.darkInsightsBudgetUsedText
import com.unifiedledger.ui.shell.darkInsightsBudgetUsedWeight
import com.unifiedledger.ui.shell.darkInsightsCategoryAccessibilityText
import com.unifiedledger.ui.shell.darkInsightsCategoryExpandActionLabel
import com.unifiedledger.ui.shell.darkInsightsCategoryExpansionMarker
import com.unifiedledger.ui.shell.darkInsightsCategoryInitialExpansion
import com.unifiedledger.ui.shell.darkInsightsCategoryIsExpanded
import com.unifiedledger.ui.shell.darkInsightsCategoryRowText
import com.unifiedledger.ui.shell.darkInsightsCategoryToggled
import com.unifiedledger.ui.shell.darkInsightsCategoryVisibleChildren
import com.unifiedledger.ui.shell.darkInsightsCurrencySummaryFrom
import com.unifiedledger.ui.shell.darkInsightsEmptyText
import com.unifiedledger.ui.shell.darkInsightsFailureText
import com.unifiedledger.ui.shell.darkInsightsPeriodForKind
import com.unifiedledger.ui.shell.darkInsightsPeriodLabel
import com.unifiedledger.ui.shell.darkInsightsRatioWeight
import com.unifiedledger.ui.shell.darkInsightsReportDataFrom
import com.unifiedledger.ui.shell.darkInsightsReportResultFrom
import com.unifiedledger.ui.shell.darkInsightsSectionScale
import com.unifiedledger.ui.shell.darkInsightsSummaryWarning
import com.unifiedledger.ui.shell.darkInsightsTransactionCountText
import com.unifiedledger.ui.shell.darkInsightsTrendDataFrom
import com.unifiedledger.ui.shell.darkInsightsTrendMonthLabel
import com.unifiedledger.ui.shell.darkInsightsTrendMonths
import com.unifiedledger.ui.shell.darkInsightsUncategorizedRowText
import com.unifiedledger.ui.shell.landInsightsAuxiliaryOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkInsightsTabScreenTest {
    private val ledgerId = LedgerId("ledger-local-test")
    private val otherLedgerId = LedgerId("ledger-other")
    private val cny = CurrencyUnit("CNY", 2)
    private val usd = CurrencyUnit("USD", 2)

    private val expenseCnyId = AccountId("expense-cny")
    private val expenseUsdId = AccountId("expense-usd")
    private val assetCnyId = AccountId("asset-cny")

    private val readInstant = Instant.parse("2026-11-18T02:00:00Z")
    private val today = LocalDate(2026, 11, 18)
    private val clock = LedgerClock { readInstant }

    // ---------------------------------------------------------------- pure fixtures

    private fun monthPeriod(): P806ResolvedPeriod =
        P806ResolvedPeriod(
            window = P806Window(startEpochNanos = 1_000L, endEpochNanos = 2_000L),
            startDate = LocalDate(2026, 11, 1),
            endDateInclusive = LocalDate(2026, 11, 30),
            dayCount = 30,
        )

    private fun span(
        earliest: String = "2026-11-01T00:00:00Z",
        latest: String = "2026-11-03T02:00:00Z",
    ): P806Span = P806Span(earliest = Instant.parse(earliest), latest = Instant.parse(latest))

    private fun currencyView(
        currency: CurrencyUnit = cny,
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

    private fun reportView(
        period: P806ResolvedPeriod? = monthPeriod(),
        currencies: List<P806CurrencyView> = listOf(currencyView()),
        expenseCategories: List<P806CategoryView> = emptyList(),
        incomeCategories: List<P806CategoryView> = emptyList(),
        uncategorizedExpense: List<P806CategoryCurrencyTotal> = emptyList(),
        uncategorizedIncome: List<P806CategoryCurrencyTotal> = emptyList(),
        transactionCount: Int = 4,
        futureCount: Int = 0,
        span: P806Span? = span(),
    ): P806ReportView =
        P806ReportView(
            ledgerId = ledgerId,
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

    private fun monthlyCurrency(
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

    private fun monthlyActivity(
        month: YearMonth,
        currencies: List<MonthlyCurrencyActivity>,
    ): MonthlyActivity =
        MonthlyActivity(
            ledgerId = ledgerId,
            month = month,
            currencies = currencies,
            expenseCategories = emptyList(),
            incomeCategories = emptyList(),
        )

    // ---------------------------------------------------------------- gateway fixtures

    private fun catalogFor(targetLedgerId: LedgerId = ledgerId): LedgerCatalog =
        (
            LedgerCatalog.create(
                accounts =
                    listOf(
                        Account(
                            id = expenseCnyId,
                            ledgerId = targetLedgerId,
                            kind = AccountKind.EXPENSE,
                            currency = cny,
                            ownedByUser = false,
                            realAccount = false,
                            name = "餐饮",
                        ),
                        Account(
                            id = expenseUsdId,
                            ledgerId = targetLedgerId,
                            kind = AccountKind.EXPENSE,
                            currency = usd,
                            ownedByUser = false,
                            realAccount = false,
                            name = "餐饮美元",
                        ),
                        Account(
                            id = assetCnyId,
                            ledgerId = targetLedgerId,
                            kind = AccountKind.ASSET,
                            currency = cny,
                            ownedByUser = true,
                            realAccount = true,
                            name = "现金",
                        ),
                    ),
                categories = emptyList(),
            ) as DomainResult.Success
        ).value

    private fun expenseTotal(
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

    private fun windowFor(
        period: P806Period,
        ledgerSpan: P806Span?,
    ): P806Window? =
        when (val resolution = P806Periods.resolve(period, today, ledgerSpan)) {
            is P806PeriodResolution.Resolved -> resolution.period.window
            P806PeriodResolution.InvalidWindow,
            P806PeriodResolution.NotApplicable,
            -> null
        }

    private fun reportSnapshot(
        period: P806Period,
        catalogVersion: Long = 7L,
        axis: List<CurrencyUnit> = listOf(cny),
        totals: List<P806AccountCurrencyTotal> = listOf(expenseTotal(cny, expenseCnyId, 3_000L)),
        transactionCount: Int = 4,
        currencyCounts: List<P806CurrencyTransactionCount> = axis.map { currency -> P806CurrencyTransactionCount(currency, transactionCount) },
        ledgerSpan: P806Span? = span(),
        window: P806Window? = windowFor(period, ledgerSpan),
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

    private fun expenseRow(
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
                        accountId = expenseCnyId,
                        amount = Money.ofMinor(amountMinor, cny),
                    ),
                    Posting(
                        id = PostingId("p-asset-$id"),
                        accountId = assetCnyId,
                        amount = Money.ofMinor(-amountMinor, cny),
                    ),
                ),
        )

    private class FakeInsightsReadPort : LedgerCurrentStateReadPort {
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

    private class MutableAuthorityReader(
        var current: CatalogAuthority,
    ) : CatalogAuthorityReader {
        override fun load(ledgerId: LedgerId): CatalogAuthority? = current
    }

    private class Setup(
        val reader: MutableAuthorityReader,
        val port: FakeInsightsReadPort,
        val session: CatalogConsumerSession,
        val facade: P503LedgerFacade,
    )

    private fun buildFacade(
        ledger: LedgerId,
        catalog: LedgerCatalog,
        readPort: LedgerCurrentStateReadPort,
        catalogSession: CatalogConsumerSession? = null,
        queryBudgetMonth: QueryBudgetMonth? = null,
        budgetExpectedCatalogVersion: () -> Long? = { null },
        queryLedgerEntryRows: QueryLedgerEntryRows? = null,
    ): P503LedgerFacade {
        val resolver = ResolveManualExpenseCommitStatus(readPort)
        val commitPort =
            ConfirmedManualExpenseCommitPort { _, _, _, _ ->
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
            currency = cny,
            catalog = catalog,
            parseAmount = ParseManualExpenseAmount(),
            baseOptionsProvider = QueryManualExpenseOptions(ledger, catalog),
            baseQueryCurrentState = QueryLedgerCurrentState(readPort, ledger, catalog),
            resolveCommitStatus = resolver,
            submitExpense = submission,
            requestIdSource = ManualExpenseRequestIdSource { RequestId("req-insights-test") },
            ledgerClock = clock,
            baseSummarizeActivity = SummarizeLedgerActivity(catalog),
            baseQueryLedgerEntryRows = queryLedgerEntryRows,
            catalogSession = catalogSession,
            queryBudgetMonth = queryBudgetMonth,
            budgetExpectedCatalogVersion = budgetExpectedCatalogVersion,
        )
    }

    private fun sessionSetup(
        port: FakeInsightsReadPort = FakeInsightsReadPort(),
        authorityVersion: Long = 7L,
        withClock: Boolean = true,
        targetLedgerId: LedgerId = ledgerId,
        catalog: LedgerCatalog = catalogFor(targetLedgerId),
        answer: (P806ReportRequest) -> P806SnapshotResult<P806ReportSnapshot> = { request ->
            P806SnapshotResult.Success(reportSnapshot(period = request.period, catalogVersion = authorityVersion))
        },
    ): Setup {
        port.reportAnswer = answer
        val reader = MutableAuthorityReader(CatalogAuthority(targetLedgerId, catalog, authorityVersion))
        val session =
            CatalogConsumerSession(
                reader = reader,
                ledgerId = targetLedgerId,
                initialAuthority = reader.current,
                readPort = port,
                clock = if (withClock) clock else null,
            )
        val facade = buildFacade(ledger = ledgerId, catalog = catalog, readPort = port, catalogSession = session)
        return Setup(reader, port, session, facade)
    }

    private class Graph(
        val facade: P503LedgerFacade,
    )

    private fun scopeFor(facade: P503LedgerFacade): LedgerLeaseScope {
        val owner =
            LedgerRuntimeOwner(
                openGeneration = { Graph(facade) },
                closeGraph = {},
                facadeOf = { graph -> graph.facade },
            )
        owner.startup()
        return LedgerLeaseScope(owner)
    }

    private fun ownerWithRecordedLeaseDepths(
        facade: P503LedgerFacade,
        depths: MutableList<Int>,
    ): Pair<LedgerLeaseScope, LedgerRuntimeOwner<Graph>> {
        val ownerHolder = arrayOfNulls<LedgerRuntimeOwner<Graph>>(1)
        val owner =
            LedgerRuntimeOwner(
                openGeneration = { Graph(facade) },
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

    private class FakeInsightsGateway(
        var isAvailable: Boolean = true,
        var isTrendAvailable: Boolean? = null,
    ) : DarkInsightsGateway {
        override val available: Boolean get() = isAvailable

        override val trendAvailable: Boolean get() = isTrendAvailable ?: isAvailable

        val reportPeriods = mutableListOf<P806Period>()
        val reportResults = ArrayDeque<DarkInsightsReportResult>()
        val trendMonthsCalls = mutableListOf<List<YearMonth>>()
        val budgetMonths = mutableListOf<YearMonth>()
        var trendResult: DarkInsightsTrendResult = DarkInsightsTrendResult.Ready(DarkInsightsTrendData(emptyList()))
        var budgetResult: DarkBudgetProgress? = null
        var reportFailure: Throwable? = null
        var trendFailure: Throwable? = null
        var budgetFailure: Throwable? = null
        var reportHandler: (suspend (P806Period) -> DarkInsightsReportResult)? = null
        var trendHandler: (suspend (List<YearMonth>) -> DarkInsightsTrendResult)? = null
        var budgetHandler: (suspend (YearMonth) -> DarkBudgetProgress?)? = null

        override suspend fun loadReport(period: P806Period): DarkInsightsReportResult {
            reportPeriods += period
            reportHandler?.let { return it(period) }
            reportFailure?.let { throw it }
            return if (reportResults.isNotEmpty()) reportResults.removeFirst() else DarkInsightsReportResult.Unavailable
        }

        override suspend fun loadMonthlyTrend(months: List<YearMonth>): DarkInsightsTrendResult {
            trendMonthsCalls += months
            trendHandler?.let { return it(months) }
            trendFailure?.let { throw it }
            return trendResult
        }

        override suspend fun loadMonthBudget(month: YearMonth): DarkBudgetProgress? {
            budgetMonths += month
            budgetHandler?.let { return it(month) }
            budgetFailure?.let { throw it }
            return budgetResult
        }
    }

    // ---------------------------------------------------------------- pure model tests

    @Test
    fun reportMappingKeepsCurrenciesSeparateAndBuildsReadySummaryTexts() {
        val view =
            reportView(
                currencies =
                    listOf(
                        currencyView(cny, income = 5_000L, netExpense = 3_500L, dailyAverage = 117L, count = 4),
                        currencyView(usd, income = 1_000L, netExpense = 200L, dailyAverage = 7L, count = 2),
                    ),
                transactionCount = 6,
            )
        val result = darkInsightsReportResultFrom(view, P806Period(P806PeriodKind.MONTH))
        val ready = assertIs<DarkInsightsReportResult.Ready>(result)
        assertEquals(P806PeriodKind.MONTH, ready.data.periodKind)
        assertEquals(monthPeriod(), ready.data.resolvedPeriod)
        assertEquals(2, ready.data.currencies.size)
        val cnyRow = ready.data.currencies.first { row -> row.currency == cny }
        val usdRow = ready.data.currencies.first { row -> row.currency == usd }
        assertEquals("常规收入 50.00 CNY", cnyRow.incomeLineText)
        assertEquals("净支出 35.00 CNY", cnyRow.netExpenseLineText)
        assertEquals("结余 15.00 CNY", cnyRow.balanceLineText)
        assertEquals("日均 1.17 CNY", cnyRow.dailyAverageLineText)
        assertEquals("15.00 CNY", cnyRow.balanceValueText)
        assertFalse(cnyRow.isNegativeBalance)
        assertEquals("常规收入 10.00 USD", usdRow.incomeLineText)
        assertEquals("净支出 2.00 USD", usdRow.netExpenseLineText)
        assertEquals("结余 8.00 USD", usdRow.balanceLineText)
        assertEquals("日均 0.07 USD", usdRow.dailyAverageLineText)
        assertEquals(listOf(1_500L, 800L), ready.data.currencies.map { row -> row.balanceMinorUnits })
        assertEquals("普通收支笔数：6", darkInsightsTransactionCountText(ready.data))
        assertEquals("月：2026-11-01 至 2026-11-30（30 天）", darkInsightsPeriodLabel(P806PeriodKind.MONTH, ready.data.resolvedPeriod))
        assertFalse(darkInsightsSummaryWarning(ready.data, null))
    }

    @Test
    fun noPeriodAndZeroContributionAreDistinctHonestEmptyStates() {
        val noPeriodView =
            reportView(
                period = null,
                currencies = emptyList(),
                transactionCount = 0,
                span = null,
            )
        val noPeriod = assertIs<DarkInsightsReportResult.Empty>(darkInsightsReportResultFrom(noPeriodView, P806Period(P806PeriodKind.ALL)))
        assertTrue(noPeriod.data.hasNoPeriod)
        assertTrue(noPeriod.data.isEmpty)
        assertTrue(noPeriod.data.currencies.isEmpty())
        assertEquals("普通收支笔数：暂无", darkInsightsTransactionCountText(noPeriod.data))
        assertEquals("全部：暂无统计期间", darkInsightsPeriodLabel(P806PeriodKind.ALL, noPeriod.data.resolvedPeriod))
        assertEquals("该账本还没有可归属的统计期间，暂不呈现金额与日均。", darkInsightsEmptyText(noPeriod.data))

        val zeroView =
            reportView(
                currencies = listOf(currencyView(cny, income = 0L, netExpense = 0L, dailyAverage = 0L, count = 0)),
                transactionCount = 0,
            )
        val zero = assertIs<DarkInsightsReportResult.Empty>(darkInsightsReportResultFrom(zeroView, P806Period(P806PeriodKind.MONTH)))
        assertFalse(zero.data.hasNoPeriod)
        assertEquals(monthPeriod(), zero.data.resolvedPeriod)
        assertEquals("该期间暂无普通收支记录。", darkInsightsEmptyText(zero.data))
        assertEquals("普通收支笔数：0", darkInsightsTransactionCountText(zero.data))
        assertEquals(
            "净支出 0.00 CNY",
            zero.data.currencies
                .single()
                .netExpenseLineText,
        )
    }

    @Test
    fun dailyAverageIsAnEmDashWhenNotApplicable() {
        val row = darkInsightsCurrencySummaryFrom(currencyView(dailyAverage = null))
        assertEquals("日均 —", row.dailyAverageLineText)
        assertEquals("结余 15.00 CNY", row.balanceLineText)
        val negative = darkInsightsCurrencySummaryFrom(currencyView(income = 1_000L, netExpense = 3_500L))
        assertTrue(negative.isNegativeBalance)
        assertEquals("结余 -25.00 CNY", negative.balanceLineText)
    }

    @Test
    fun periodHelpersCoverAllFourSelectorKindsAndLoadingPlaceholders() {
        assertEquals(P806Period(P806PeriodKind.WEEK), darkInsightsPeriodForKind(P806PeriodKind.WEEK))
        assertEquals(P806Period(P806PeriodKind.MONTH), darkInsightsPeriodForKind(P806PeriodKind.MONTH))
        assertEquals(P806Period(P806PeriodKind.YEAR), darkInsightsPeriodForKind(P806PeriodKind.YEAR))
        assertEquals(P806Period(P806PeriodKind.ALL), darkInsightsPeriodForKind(P806PeriodKind.ALL))
        assertEquals("月：读取中", darkInsightsPeriodLabel(P806PeriodKind.MONTH, null, loading = true))
        assertEquals("周：暂无统计期间", darkInsightsPeriodLabel(P806PeriodKind.WEEK, null))
        assertEquals("月：2026-11-01 至 2026-11-30（30 天）", darkInsightsPeriodLabel(P806PeriodKind.MONTH, monthPeriod()))
        assertEquals("年：2026-11-01 至 2026-11-30（30 天）", darkInsightsPeriodLabel(P806PeriodKind.YEAR, monthPeriod()))
    }

    @Test
    fun categoryMappingPreservesTreeAndRendersExactPerCurrencyTotalsAndUncategorized() {
        val breakfast =
            P806CategoryView(
                CategoryId("c-breakfast"),
                "早餐",
                listOf(P806CategoryCurrencyTotal(cny, 800L, 0L)),
                emptyList(),
            )
        val dinner =
            P806CategoryView(
                CategoryId("c-dinner"),
                "晚餐",
                listOf(P806CategoryCurrencyTotal(cny, 1_200L, -200L), P806CategoryCurrencyTotal(usd, 500L, 0L)),
                emptyList(),
            )
        val food =
            P806CategoryView(
                CategoryId("c-food"),
                "餐饮",
                listOf(P806CategoryCurrencyTotal(cny, 2_000L, -200L), P806CategoryCurrencyTotal(usd, 500L, 0L)),
                listOf(breakfast, dinner),
            )
        val view =
            reportView(
                expenseCategories = listOf(food),
                uncategorizedExpense = listOf(P806CategoryCurrencyTotal(cny, 400L, 0L)),
            )
        val data = darkInsightsReportDataFrom(view, P806Period(P806PeriodKind.MONTH))
        val mapped = data.expenseCategories.single()
        assertEquals("餐饮", mapped.name)
        assertEquals(listOf("早餐", "晚餐"), mapped.children.map { child -> child.name })
        assertEquals(listOf(cny, usd), mapped.totals.map { total -> total.currency })
        assertEquals(1_800L, mapped.totals.first { total -> total.currency == cny }.netMinorUnits)
        assertEquals(500L, mapped.totals.first { total -> total.currency == usd }.netMinorUnits)
        assertEquals(
            1_000L,
            mapped.children
                .last()
                .totals
                .first { total -> total.currency == cny }
                .netMinorUnits,
        )
        assertEquals("餐饮：18.00 CNY，5.00 USD", darkInsightsCategoryRowText(mapped))
        assertEquals("一级分类 餐饮，合计 18.00 CNY，5.00 USD", darkInsightsCategoryAccessibilityText(mapped, 1))
        assertEquals("二级分类 早餐，合计 8.00 CNY", darkInsightsCategoryAccessibilityText(mapped.children.first(), 2))
        assertEquals("无分类：4.00 CNY", darkInsightsUncategorizedRowText(data.uncategorizedExpenseTotals))
        assertNull(darkInsightsUncategorizedRowText(emptyList()))

        val scale = darkInsightsSectionScale(listOf(mapped), data.uncategorizedExpenseTotals)
        assertEquals(1_800L, scale.maxByCurrency[cny])
        assertEquals(500L, scale.maxByCurrency[usd])
        val breakfastWeight =
            scale.weightFor(
                mapped.children
                    .first()
                    .totals
                    .single(),
            )
        assertTrue(breakfastWeight > 0f && breakfastWeight < 1f)
        assertEquals(0.45f, darkInsightsAlphaTier(breakfastWeight))

        val initial = darkInsightsCategoryInitialExpansion()
        assertTrue(initial.isEmpty())
        assertTrue(!darkInsightsCategoryIsExpanded(initial, mapped.categoryId))
        assertTrue(darkInsightsCategoryVisibleChildren(mapped, expanded = false).isEmpty())
        assertEquals("▸", darkInsightsCategoryExpansionMarker(false))
        val opened = darkInsightsCategoryToggled(initial, mapped.categoryId)
        assertTrue(darkInsightsCategoryIsExpanded(opened, mapped.categoryId))
        assertEquals(mapped.children, darkInsightsCategoryVisibleChildren(mapped, expanded = true))
        assertEquals("▾", darkInsightsCategoryExpansionMarker(true))
        assertEquals("展开或收起餐饮", darkInsightsCategoryExpandActionLabel("餐饮"))
        assertTrue(darkInsightsCategoryToggled(opened, mapped.categoryId).isEmpty())
    }

    @Test
    fun sectionScaleNeverMixesCurrencies() {
        val cnyNode =
            DarkInsightsCategoryNode(
                CategoryId("c1"),
                "A",
                listOf(DarkInsightsCategoryAmount(cny, 5_000L, 0L)),
                emptyList(),
            )
        val usdNode =
            DarkInsightsCategoryNode(
                CategoryId("c2"),
                "B",
                listOf(DarkInsightsCategoryAmount(usd, 50_000L, 0L)),
                emptyList(),
            )
        val scale = darkInsightsSectionScale(listOf(cnyNode, usdNode), emptyList())
        assertEquals(5_000L, scale.maxByCurrency[cny])
        assertEquals(50_000L, scale.maxByCurrency[usd])
        assertEquals(1f, scale.weightFor(cnyNode.totals.single()))
        assertEquals(1f, scale.weightFor(usdNode.totals.single()))
        val cnyHalf =
            DarkInsightsCategoryNode(
                CategoryId("c3"),
                "C",
                listOf(DarkInsightsCategoryAmount(cny, 2_500L, 0L)),
                emptyList(),
            )
        val scaleWithHalf = darkInsightsSectionScale(listOf(cnyNode, usdNode, cnyHalf), emptyList())
        assertEquals(0.5f, scaleWithHalf.weightFor(cnyHalf.totals.single()))
    }

    @Test
    fun visualWeightsStayInZeroToOneAndGuardZeroNegativeAndExtremeValues() {
        assertEquals(0f, darkInsightsRatioWeight(100L, 0L))
        assertEquals(0f, darkInsightsRatioWeight(100L, -50L))
        assertEquals(0f, darkInsightsRatioWeight(0L, 100L))
        assertEquals(1f, darkInsightsRatioWeight(150L, 100L))
        assertEquals(1f, darkInsightsRatioWeight(-100L, 100L))
        assertEquals(0.5f, darkInsightsRatioWeight(50L, 100L))
        assertEquals(1f, darkInsightsRatioWeight(Long.MIN_VALUE, Long.MAX_VALUE))
        assertEquals(Long.MAX_VALUE, darkInsightsAbsMinorUnits(Long.MIN_VALUE))
        assertEquals(1f, darkInsightsAlphaTier(1f))
        assertEquals(0.7f, darkInsightsAlphaTier(0.6f))
        assertEquals(0.45f, darkInsightsAlphaTier(0.44f))
        assertEquals(0.25f, darkInsightsAlphaTier(0.2f))
        assertEquals(0.12f, darkInsightsAlphaTier(0.01f))
        assertEquals(0f, darkInsightsBudgetUsedWeight(100L, 0L))
        assertEquals(0f, darkInsightsBudgetUsedWeight(-100L, 100L))
        assertEquals(0.5f, darkInsightsBudgetUsedWeight(50L, 100L))
        assertEquals(1f, darkInsightsBudgetUsedWeight(150L, 100L))
    }

    @Test
    fun trendMappingGroupsByCurrencyAndKeepsMonthOrder() {
        val october = monthlyActivity(YearMonth(2026, 10), listOf(monthlyCurrency(cny, income = 0L, netExpense = 0L, count = 0)))
        val november =
            monthlyActivity(
                YearMonth(2026, 11),
                listOf(
                    monthlyCurrency(cny, income = 5_000L, netExpense = 3_000L, count = 4),
                    monthlyCurrency(usd, income = 1_000L, netExpense = 200L, count = 2),
                ),
            )
        val data = darkInsightsTrendDataFrom(listOf(october, november))
        assertEquals(2, data.series.size)
        val cnySeries = data.series.first { series -> series.currency == cny }
        assertEquals(listOf(YearMonth(2026, 10), YearMonth(2026, 11)), cnySeries.points.map { point -> point.month })
        assertEquals(0L, cnySeries.points[0].netExpenseMinorUnits)
        assertEquals(3_000L, cnySeries.points[1].netExpenseMinorUnits)
        assertEquals(4, cnySeries.points[1].transactionCount)
        assertEquals(3_000L, cnySeries.maxNetExpenseMagnitude)
        assertEquals("30.00 CNY", cnySeries.points[1].netExpenseText)
        val usdSeries = data.series.first { series -> series.currency == usd }
        assertEquals(1, usdSeries.points.size)
        assertEquals(YearMonth(2026, 11), usdSeries.points.single().month)
        assertEquals(200L, usdSeries.points.single().netExpenseMinorUnits)
        assertFalse(data.isEmpty)
        assertTrue(DarkInsightsTrendData(emptyList()).isEmpty)
        assertTrue(DarkInsightsTrendData(listOf(DarkInsightsTrendSeries(cny, emptyList()))).isEmpty)
        assertEquals(
            listOf(YearMonth(2026, 8), YearMonth(2026, 9), YearMonth(2026, 10), YearMonth(2026, 11)),
            darkInsightsTrendMonths(YearMonth(2026, 11)),
        )
        assertTrue(darkInsightsTrendMonths(YearMonth(2026, 11), count = 0).isEmpty())
        assertEquals("2026年11月", darkInsightsTrendMonthLabel(YearMonth(2026, 11)))
    }

    @Test
    fun budgetAndFailureCopyStayExactAndHonest() {
        val budget =
            DarkBudgetProgress(
                currency = cny,
                netExpenseMinorUnits = 3_000L,
                limitMinorUnits = 5_000L,
                remainingMinorUnits = 2_000L,
                overspentMinorUnits = 0L,
            )
        assertEquals("已用 30.00 CNY / 额度 50.00 CNY", darkInsightsBudgetUsedText(budget))
        assertEquals("剩余 20.00 CNY", darkInsightsBudgetStatusText(budget))
        assertFalse(budget.isOverspent)
        val overspent = budget.copy(remainingMinorUnits = null, overspentMinorUnits = 1_000L)
        assertTrue(overspent.isOverspent)
        assertEquals("已超支 10.00 CNY", darkInsightsBudgetStatusText(overspent))
        assertNull(darkInsightsBudgetStatusText(budget.copy(remainingMinorUnits = null, overspentMinorUnits = null)))

        val negativeData = darkInsightsReportDataFrom(reportView(currencies = listOf(currencyView(income = 1_000L, netExpense = 3_500L))), P806Period(P806PeriodKind.MONTH))
        assertTrue(darkInsightsSummaryWarning(negativeData, null))
        assertTrue(darkInsightsSummaryWarning(darkInsightsReportDataFrom(reportView(), P806Period(P806PeriodKind.MONTH)), overspent))
        assertEquals(DARK_INSIGHTS_CATALOG_UPDATED_MESSAGE, darkInsightsFailureText(P806SnapshotFailure.CatalogVersionMismatch))
        assertEquals(DARK_INSIGHTS_REPORT_INVALID_MESSAGE, darkInsightsFailureText(P806SnapshotFailure.InvalidState))
        assertTrue(darkInsightsFailureText(P806SnapshotFailure.Unavailable).isNotEmpty())
    }

    // ---------------------------------------------------------------- gateway report tests

    @Test
    fun loadReportReadsThroughReportSurfaceAndKeepsCurrenciesSeparate() =
        runBlocking {
            val setup =
                sessionSetup(
                    answer = { request ->
                        P806SnapshotResult.Success(
                            reportSnapshot(
                                period = request.period,
                                catalogVersion = 7L,
                                axis = listOf(cny, usd),
                                totals =
                                    listOf(
                                        expenseTotal(cny, expenseCnyId, 3_000L),
                                        expenseTotal(usd, expenseUsdId, 1_000L),
                                    ),
                                transactionCount = 5,
                                currencyCounts =
                                    listOf(
                                        P806CurrencyTransactionCount(cny, 4),
                                        P806CurrencyTransactionCount(usd, 2),
                                    ),
                            ),
                        )
                    },
                )
            val gateway = LedgerLeaseDarkInsightsGateway(scopeFor(setup.facade))
            assertTrue(gateway.available)

            val ready = assertIs<DarkInsightsReportResult.Ready>(gateway.loadReport(P806Period(P806PeriodKind.MONTH)))
            assertEquals(2, ready.data.currencies.size)
            val cnyRow = ready.data.currencies.first { row -> row.currency == cny }
            val usdRow = ready.data.currencies.first { row -> row.currency == usd }
            assertEquals(3_000L, cnyRow.netExpenseMinorUnits)
            assertEquals(1_000L, usdRow.netExpenseMinorUnits)
            assertEquals(4, cnyRow.transactionCount)
            assertEquals(2, usdRow.transactionCount)
            assertEquals(100L, cnyRow.dailyAverageMinorUnits)
            assertEquals("净支出 30.00 CNY", cnyRow.netExpenseLineText)
            assertEquals("净支出 10.00 USD", usdRow.netExpenseLineText)
            assertEquals(1, setup.port.reportRequests.size)
            val asked = setup.port.reportRequests.single()
            assertEquals(P806Period(P806PeriodKind.MONTH), asked.period)
            assertEquals(7L, asked.expectedCatalogVersion)
        }

    @Test
    fun unwiredSurfaceReportsUnavailableAndNeverFabricatesZero() =
        runBlocking {
            val facade = minimalP503LedgerFacade()
            val gateway = LedgerLeaseDarkInsightsGateway(scopeFor(facade))
            assertFalse(gateway.available)
            assertEquals(DarkInsightsReportResult.Unavailable, gateway.loadReport(P806Period(P806PeriodKind.MONTH)))
            assertEquals(DarkInsightsTrendResult.Unavailable, gateway.loadMonthlyTrend(listOf(YearMonth(2026, 11))))
            assertNull(gateway.loadMonthBudget(YearMonth(2026, 11)))
        }

    @Test
    fun loadReportReturnsHonestEmptyForNoPeriodAndZeroContribution() =
        runBlocking {
            val noPeriodSetup =
                sessionSetup(
                    answer = { request ->
                        P806SnapshotResult.Success(
                            reportSnapshot(
                                period = request.period,
                                catalogVersion = 7L,
                                axis = emptyList(),
                                totals = emptyList(),
                                transactionCount = 0,
                                currencyCounts = emptyList(),
                                ledgerSpan = null,
                                window = null,
                            ),
                        )
                    },
                )
            val noPeriod =
                assertIs<DarkInsightsReportResult.Empty>(
                    LedgerLeaseDarkInsightsGateway(scopeFor(noPeriodSetup.facade))
                        .loadReport(P806Period(P806PeriodKind.ALL)),
                )
            assertTrue(noPeriod.data.hasNoPeriod)
            assertTrue(noPeriod.data.currencies.isEmpty())

            val zeroSetup =
                sessionSetup(
                    answer = { request ->
                        P806SnapshotResult.Success(
                            reportSnapshot(
                                period = request.period,
                                catalogVersion = 7L,
                                axis = listOf(cny),
                                totals = emptyList(),
                                transactionCount = 0,
                                currencyCounts = listOf(P806CurrencyTransactionCount(cny, 0)),
                            ),
                        )
                    },
                )
            val zero =
                assertIs<DarkInsightsReportResult.Empty>(
                    LedgerLeaseDarkInsightsGateway(scopeFor(zeroSetup.facade))
                        .loadReport(P806Period(P806PeriodKind.MONTH)),
                )
            assertFalse(zero.data.hasNoPeriod)
            assertEquals(0, zero.data.transactionCount)
            assertEquals(
                0L,
                zero.data.currencies
                    .single()
                    .netExpenseMinorUnits,
            )
        }

    @Test
    fun reportPayloadValidationRejectsDuplicatedAxisAndAnotherLedger() =
        runBlocking {
            val duplicatedSetup =
                sessionSetup(
                    answer = { request ->
                        P806SnapshotResult.Success(
                            reportSnapshot(
                                period = request.period,
                                catalogVersion = 7L,
                                axis = listOf(cny, cny),
                                totals = listOf(expenseTotal(cny, expenseCnyId, 3_000L)),
                                currencyCounts = listOf(P806CurrencyTransactionCount(cny, 4)),
                            ),
                        )
                    },
                )
            val duplicatedFailure =
                assertIs<DarkInsightsReportResult.Failed>(
                    LedgerLeaseDarkInsightsGateway(scopeFor(duplicatedSetup.facade))
                        .loadReport(P806Period(P806PeriodKind.MONTH)),
                )
            assertEquals(DARK_INSIGHTS_REPORT_INVALID_MESSAGE, duplicatedFailure.message)

            // The session answers another ledger's report while the facade is bound to this ledger.
            val otherLedgerSetup = sessionSetup(targetLedgerId = otherLedgerId, catalog = catalogFor(otherLedgerId))
            val otherLedgerFailure =
                assertIs<DarkInsightsReportResult.Failed>(
                    LedgerLeaseDarkInsightsGateway(scopeFor(otherLedgerSetup.facade))
                        .loadReport(P806Period(P806PeriodKind.MONTH)),
                )
            assertEquals(DARK_INSIGHTS_REPORT_INVALID_MESSAGE, otherLedgerFailure.message)
        }

    @Test
    fun reportReadFailureIsTypedAndCatalogAdvanceDuringReadFailsClosed() =
        runBlocking {
            val failedSetup =
                sessionSetup(
                    answer = { P806SnapshotResult.Failed(P806SnapshotFailure.Unavailable) },
                )
            val failed =
                assertIs<DarkInsightsReportResult.Failed>(
                    LedgerLeaseDarkInsightsGateway(scopeFor(failedSetup.facade))
                        .loadReport(P806Period(P806PeriodKind.MONTH)),
                )
            assertEquals(darkInsightsFailureText(P806SnapshotFailure.Unavailable), failed.message)

            val sessionHolder = arrayOfNulls<CatalogConsumerSession>(1)
            val readerHolder = arrayOfNulls<MutableAuthorityReader>(1)
            val advanceSetup =
                sessionSetup(
                    answer = { request ->
                        val reader = readerHolder[0] ?: error("reader not initialized")
                        val session = sessionHolder[0] ?: error("session not initialized")
                        reader.current = CatalogAuthority(ledgerId, catalogFor(), 8L)
                        session.refresh()
                        P806SnapshotResult.Success(reportSnapshot(period = request.period, catalogVersion = 7L))
                    },
                )
            sessionHolder[0] = advanceSetup.session
            readerHolder[0] = advanceSetup.reader
            val advanced =
                assertIs<DarkInsightsReportResult.Failed>(
                    LedgerLeaseDarkInsightsGateway(scopeFor(advanceSetup.facade))
                        .loadReport(P806Period(P806PeriodKind.MONTH)),
                )
            assertEquals(DARK_INSIGHTS_CATALOG_UPDATED_MESSAGE, advanced.message)
        }

    @Test
    fun reportReadUsesAcquireFirstLeasedReportReadAndReleasesTheLease() =
        runBlocking {
            val setup = sessionSetup()
            val depths = mutableListOf<Int>()
            val (scope, owner) = ownerWithRecordedLeaseDepths(setup.facade, depths)
            val gateway = LedgerLeaseDarkInsightsGateway(scope)

            assertIs<DarkInsightsReportResult.Ready>(gateway.loadReport(P806Period(P806PeriodKind.MONTH)))

            assertTrue(depths.contains(1), "the report read must resolve the facade while the operation lease is held")
            assertEquals(0, owner.inFlightLeaseCount)
            assertEquals(1, setup.port.reportRequests.size)
        }

    @Test
    fun reportReadRethrowsCancellationExceptionAndReleasesTheLease() =
        runBlocking {
            val setup = sessionSetup()
            val ownerHolder = arrayOfNulls<LedgerRuntimeOwner<Graph>>(1)
            val owner =
                LedgerRuntimeOwner(
                    openGeneration = { Graph(setup.facade) },
                    closeGraph = {},
                    facadeOf = { graph ->
                        val current = ownerHolder[0] ?: error("owner not initialized")
                        if (current.inFlightLeaseCount > 0) throw CancellationException("cancelled")
                        graph.facade
                    },
                )
            ownerHolder[0] = owner
            owner.startup()
            val gateway = LedgerLeaseDarkInsightsGateway(LedgerLeaseScope(owner))

            assertFailsWith<CancellationException> {
                gateway.loadReport(P806Period(P806PeriodKind.MONTH))
            }
            assertEquals(0, owner.inFlightLeaseCount)
            assertTrue(setup.port.reportRequests.isEmpty())
        }

    // ---------------------------------------------------------------- gateway trend and budget tests

    @Test
    fun loadMonthlyTrendUsesMonthlyActivityWhenWiredAndFailsHonestlyOnReadFailure() =
        runBlocking {
            val port = FakeInsightsReadPort()
            port.rows = listOf(expenseRow("t-nov", Instant.parse("2026-11-10T02:00:00Z"), 3_000L))
            port.activityCurrencies = listOf(cny)
            val setup = sessionSetup(port = port)
            val gateway = LedgerLeaseDarkInsightsGateway(scopeFor(setup.facade))

            val ready =
                assertIs<DarkInsightsTrendResult.Ready>(
                    gateway.loadMonthlyTrend(listOf(YearMonth(2026, 10), YearMonth(2026, 11), YearMonth(2026, 11))),
                )
            val cnySeries = ready.data.series.single()
            assertEquals(cny, cnySeries.currency)
            assertEquals(listOf(YearMonth(2026, 10), YearMonth(2026, 11)), cnySeries.points.map { point -> point.month })
            assertEquals(0L, cnySeries.points[0].netExpenseMinorUnits)
            assertEquals(3_000L, cnySeries.points[1].netExpenseMinorUnits)
            assertEquals(1, cnySeries.points[1].transactionCount)

            port.failMonthlyRows = true
            val failed =
                assertIs<DarkInsightsTrendResult.Failed>(
                    gateway.loadMonthlyTrend(listOf(YearMonth(2026, 11))),
                )
            assertEquals(DARK_INSIGHTS_TREND_FAILED_MESSAGE, failed.message)
        }

    @Test
    fun trendUnavailableWhenLedgerRowsAreWiredButMonthlyActivityIsUnwired() =
        runBlocking {
            val readPort = FakeInsightsReadPort()
            val facade =
                buildFacade(
                    ledger = ledgerId,
                    catalog = catalogFor(),
                    readPort = readPort,
                    queryLedgerEntryRows = QueryLedgerEntryRows(readPort, ledgerId),
                )
            val gateway = LedgerLeaseDarkInsightsGateway(scopeFor(facade))
            assertNotNull(facade.queryLedgerEntryRows)
            assertNull(facade.queryMonthlyActivity)
            assertFalse(gateway.trendAvailable)
            assertEquals(
                DarkInsightsTrendResult.Unavailable,
                gateway.loadMonthlyTrend(listOf(YearMonth(2026, 11))),
            )
        }

    @Test
    fun loadMonthBudgetReturnsNullWhenUnwiredAndProgressWhenWired() =
        runBlocking {
            val unwired = LedgerLeaseDarkInsightsGateway(scopeFor(minimalP503LedgerFacade()))
            assertNull(unwired.loadMonthBudget(YearMonth(2026, 11)))

            val catalog = catalogFor()
            val row = expenseRow("t-nov-budget", Instant.parse("2026-11-10T02:00:00Z"), 3_000L)
            val budgetQuery =
                QueryBudgetMonth(
                    readPort =
                        MonthlyContributionReadPort { _, _, _, _ ->
                            MonthlyContributionReadResult.Success(
                                catalogVersion = 7L,
                                catalog = catalog,
                                rows = listOf(row),
                            )
                        },
                    authorityReader = BudgetAuthorityReader { null },
                    configReader =
                        BudgetMonthConfigReader { _, _ ->
                            listOf(
                                BudgetMonthConfigRow(
                                    budgetId = BudgetId("budget-1"),
                                    scope = BudgetScope.Total,
                                    revision = 1L,
                                    closed = false,
                                    limitMinorUnits = 5_000L,
                                ),
                            )
                        },
                )
            val facade =
                buildFacade(
                    ledger = ledgerId,
                    catalog = catalog,
                    readPort = FakeInsightsReadPort(),
                    queryBudgetMonth = budgetQuery,
                    budgetExpectedCatalogVersion = { 7L },
                )
            val progress = assertNotNull(LedgerLeaseDarkInsightsGateway(scopeFor(facade)).loadMonthBudget(YearMonth(2026, 11)))
            assertEquals(cny, progress.currency)
            assertEquals(3_000L, progress.netExpenseMinorUnits)
            assertEquals(5_000L, progress.limitMinorUnits)
            assertEquals(2_000L, progress.remainingMinorUnits)
            assertFalse(progress.isOverspent)
            assertEquals("30.00 CNY", progress.usedText)

            val failingFacade =
                buildFacade(
                    ledger = ledgerId,
                    catalog = catalog,
                    readPort = FakeInsightsReadPort(),
                    queryBudgetMonth =
                        QueryBudgetMonth(
                            readPort =
                                MonthlyContributionReadPort { _, _, _, _ ->
                                    MonthlyContributionReadResult.Failed(MonthlyContributionReadFailure.Unavailable)
                                },
                            authorityReader = BudgetAuthorityReader { null },
                            configReader = BudgetMonthConfigReader { _, _ -> emptyList() },
                        ),
                    budgetExpectedCatalogVersion = { 7L },
                )
            assertNull(LedgerLeaseDarkInsightsGateway(scopeFor(failingFacade)).loadMonthBudget(YearMonth(2026, 11)))
        }

    @Test
    fun loadMonthBudgetRethrowsCancellationExceptionAndReleasesTheLease() =
        runBlocking {
            val catalog = catalogFor()
            val budgetQuery =
                QueryBudgetMonth(
                    readPort =
                        MonthlyContributionReadPort { _, _, _, _ ->
                            MonthlyContributionReadResult.Failed(MonthlyContributionReadFailure.Unavailable)
                        },
                    authorityReader = BudgetAuthorityReader { null },
                    configReader = BudgetMonthConfigReader { _, _ -> emptyList() },
                )
            val facade =
                buildFacade(
                    ledger = ledgerId,
                    catalog = catalog,
                    readPort = FakeInsightsReadPort(),
                    queryBudgetMonth = budgetQuery,
                    budgetExpectedCatalogVersion = { throw CancellationException("cancelled") },
                )
            val depths = mutableListOf<Int>()
            val (scope, owner) = ownerWithRecordedLeaseDepths(facade, depths)
            val gateway = LedgerLeaseDarkInsightsGateway(scope)

            assertFailsWith<CancellationException> {
                gateway.loadMonthBudget(YearMonth(2026, 11))
            }
            assertEquals(0, owner.inFlightLeaseCount)
        }

    // ---------------------------------------------------------------- screen controller tests

    @Test
    fun controllerDefaultsToMonthAndSwitchesPeriodResettingTheSurface() =
        runBlocking {
            val gateway = FakeInsightsGateway()
            val controller = DarkInsightsController(gateway)
            assertEquals(P806PeriodKind.MONTH, controller.selectedKind)
            assertEquals(P806Period(P806PeriodKind.MONTH), controller.period)
            controller.loadReport()
            assertEquals(listOf(P806Period(P806PeriodKind.MONTH)), gateway.reportPeriods)
            assertEquals(DarkInsightsReportResult.Unavailable, controller.reportResult)

            controller.selectKind(P806PeriodKind.WEEK)
            assertEquals(P806PeriodKind.WEEK, controller.selectedKind)
            assertEquals(P806Period(P806PeriodKind.WEEK), controller.period)
            assertNull(controller.reportResult)
            assertFalse(controller.reportLoading)
            controller.loadReport()
            assertEquals(
                listOf(P806Period(P806PeriodKind.MONTH), P806Period(P806PeriodKind.WEEK)),
                gateway.reportPeriods,
            )

            controller.selectKind(P806PeriodKind.ALL)
            assertEquals(P806Period(P806PeriodKind.ALL), controller.period)
            controller.selectKind(P806PeriodKind.YEAR)
            assertEquals(P806Period(P806PeriodKind.YEAR), controller.period)
        }

    @Test
    fun controllerFailureCanBeRetriedForTheSamePeriod() =
        runBlocking {
            val gateway = FakeInsightsGateway()
            val readyData = darkInsightsReportDataFrom(reportView(), P806Period(P806PeriodKind.MONTH))
            gateway.reportResults.add(DarkInsightsReportResult.Failed("读取失败"))
            gateway.reportResults.add(DarkInsightsReportResult.Ready(readyData))
            val controller = DarkInsightsController(gateway)

            controller.loadReport()
            val failed = assertIs<DarkInsightsReportResult.Failed>(controller.reportResult)
            assertEquals("读取失败", failed.message)
            assertFalse(controller.reportLoading)

            controller.retry()
            assertEquals(1, controller.reloadNonce)
            assertTrue(controller.reportLoading)
            assertNull(controller.reportResult)

            controller.loadReport()
            assertIs<DarkInsightsReportResult.Ready>(controller.reportResult)
            assertFalse(controller.reportLoading)
            assertEquals(
                listOf(P806Period(P806PeriodKind.MONTH), P806Period(P806PeriodKind.MONTH)),
                gateway.reportPeriods,
            )
        }

    @Test
    fun controllerLoadsTrendAndBudgetOnlyForMonthWhenWired() =
        runBlocking {
            val gateway = FakeInsightsGateway()
            val budget =
                DarkBudgetProgress(
                    currency = cny,
                    netExpenseMinorUnits = 3_000L,
                    limitMinorUnits = 5_000L,
                    remainingMinorUnits = 2_000L,
                    overspentMinorUnits = 0L,
                )
            gateway.budgetResult = budget
            val readyData = darkInsightsReportDataFrom(reportView(), P806Period(P806PeriodKind.MONTH))
            gateway.reportResults.add(DarkInsightsReportResult.Ready(readyData))
            val controller = DarkInsightsController(gateway)

            controller.loadReport()
            assertEquals(YearMonth(2026, 11), controller.resolvedMonth)
            assertEquals(darkInsightsTrendMonths(YearMonth(2026, 11)), controller.trendMonths)

            controller.loadTrend()
            assertEquals(listOf(darkInsightsTrendMonths(YearMonth(2026, 11))), gateway.trendMonthsCalls)
            assertIs<DarkInsightsTrendResult.Ready>(controller.trendResult)
            controller.loadBudget()
            assertEquals(listOf(YearMonth(2026, 11)), gateway.budgetMonths)
            assertEquals(budget, controller.budgetProgress)

            controller.selectKind(P806PeriodKind.YEAR)
            assertNull(controller.resolvedMonth)
            assertTrue(controller.trendMonths.isEmpty())
            assertNull(controller.trendResult)
            assertNull(controller.budgetProgress)
            controller.loadTrend()
            controller.loadBudget()
            assertEquals(1, gateway.trendMonthsCalls.size)
            assertEquals(1, gateway.budgetMonths.size)
        }

    @Test
    fun controllerRethrowsCancellationFromGatewayAndClearsLoading() =
        runBlocking {
            val gateway = FakeInsightsGateway()
            val readyData = darkInsightsReportDataFrom(reportView(), P806Period(P806PeriodKind.MONTH))
            gateway.reportResults.add(DarkInsightsReportResult.Ready(readyData))
            val controller = DarkInsightsController(gateway)
            controller.loadReport()

            gateway.trendFailure = CancellationException("cancel trend")
            assertFailsWith<CancellationException> { controller.loadTrend() }
            assertFalse(controller.trendLoading)

            gateway.reportFailure = CancellationException("cancel report")
            assertFailsWith<CancellationException> { controller.loadReport() }
            assertFalse(controller.reportLoading)

            gateway.reportFailure = null
            gateway.reportResults.add(DarkInsightsReportResult.Ready(readyData))
            controller.loadReport()
            gateway.budgetFailure = CancellationException("cancel budget")
            assertFailsWith<CancellationException> { controller.loadBudget() }
            assertFalse(controller.budgetLoading)
        }

    @Test
    fun controllerHonoursAnUnavailableGatewayAndTheGatewayDefaults() =
        runBlocking {
            val unavailableGateway = FakeInsightsGateway(isAvailable = false)
            val controller = DarkInsightsController(unavailableGateway)
            controller.loadReport()
            assertEquals(DarkInsightsReportResult.Unavailable, controller.reportResult)
            controller.loadTrend()
            assertNull(controller.trendResult)
            controller.loadBudget()
            assertNull(controller.budgetProgress)

            val nullController = DarkInsightsController(null)
            nullController.loadReport()
            assertEquals(DarkInsightsReportResult.Unavailable, nullController.reportResult)

            val defaultGateway =
                object : DarkInsightsGateway {
                    override suspend fun loadReport(period: P806Period): DarkInsightsReportResult = DarkInsightsReportResult.Failed("failed")

                    override val available: Boolean get() = true
                }
            assertEquals(
                DarkInsightsTrendResult.Unavailable,
                defaultGateway.loadMonthlyTrend(listOf(YearMonth(2026, 11))),
            )
            assertNull(defaultGateway.loadMonthBudget(YearMonth(2026, 11)))
            assertEquals("failed", assertIs<DarkInsightsReportResult.Failed>(defaultGateway.loadReport(P806Period(P806PeriodKind.MONTH))).message)
        }

    @Test
    fun controllerDiscardsOutOfOrderReportResponsesAcrossReversePeriodCompletion() =
        runBlocking {
            val kinds =
                listOf(
                    P806PeriodKind.WEEK,
                    P806PeriodKind.MONTH,
                    P806PeriodKind.YEAR,
                    P806PeriodKind.ALL,
                )
            val started = kinds.associateWith { CompletableDeferred<Unit>() }
            val gates = kinds.associateWith { CompletableDeferred<DarkInsightsReportResult>() }
            val gateway = FakeInsightsGateway()
            gateway.reportHandler = { period ->
                started.getValue(period.kind).complete(Unit)
                gates.getValue(period.kind).await()
            }

            fun readyFor(kind: P806PeriodKind): DarkInsightsReportResult =
                DarkInsightsReportResult.Ready(
                    darkInsightsReportDataFrom(reportView(), P806Period(kind)),
                )

            val controller = DarkInsightsController(gateway)
            val monthJob = async { controller.loadReport() }
            started.getValue(P806PeriodKind.MONTH).await()
            controller.selectKind(P806PeriodKind.WEEK)
            val weekJob = async { controller.loadReport() }
            started.getValue(P806PeriodKind.WEEK).await()
            controller.selectKind(P806PeriodKind.YEAR)
            val yearJob = async { controller.loadReport() }
            started.getValue(P806PeriodKind.YEAR).await()
            controller.selectKind(P806PeriodKind.ALL)
            val allJob = async { controller.loadReport() }
            started.getValue(P806PeriodKind.ALL).await()

            gates.getValue(P806PeriodKind.ALL).complete(readyFor(P806PeriodKind.ALL))
            allJob.await()
            assertEquals(P806PeriodKind.ALL, controller.selectedKind)
            assertEquals(P806PeriodKind.ALL, controller.reportData?.periodKind)
            assertFalse(controller.reportLoading)

            gates.getValue(P806PeriodKind.YEAR).complete(readyFor(P806PeriodKind.YEAR))
            gates.getValue(P806PeriodKind.WEEK).complete(readyFor(P806PeriodKind.WEEK))
            gates.getValue(P806PeriodKind.MONTH).complete(readyFor(P806PeriodKind.MONTH))
            yearJob.await()
            weekJob.await()
            monthJob.await()
            assertEquals(P806PeriodKind.ALL, controller.selectedKind)
            assertEquals(P806PeriodKind.ALL, controller.reportData?.periodKind)
            assertFalse(controller.reportLoading)
        }

    @Test
    fun controllerDiscardsOutOfOrderTrendAndBudgetResponsesAfterPeriodSwitch() =
        runBlocking {
            val trendStarted = CompletableDeferred<Unit>()
            val trendGate = CompletableDeferred<DarkInsightsTrendResult>()
            val budgetStarted = CompletableDeferred<Unit>()
            val budgetGate = CompletableDeferred<DarkBudgetProgress?>()
            val gateway = FakeInsightsGateway()
            val readyData = darkInsightsReportDataFrom(reportView(), P806Period(P806PeriodKind.MONTH))
            gateway.reportHandler = { DarkInsightsReportResult.Ready(readyData) }
            gateway.trendHandler = {
                trendStarted.complete(Unit)
                trendGate.await()
            }
            gateway.budgetHandler = {
                budgetStarted.complete(Unit)
                budgetGate.await()
            }
            val controller = DarkInsightsController(gateway)
            controller.loadReport()
            assertEquals(YearMonth(2026, 11), controller.resolvedMonth)
            val trendJob = async { controller.loadTrend() }
            val budgetJob = async { controller.loadBudget() }
            trendStarted.await()
            budgetStarted.await()
            controller.selectKind(P806PeriodKind.WEEK)
            controller.selectKind(P806PeriodKind.YEAR)
            controller.selectKind(P806PeriodKind.ALL)
            assertEquals(P806PeriodKind.ALL, controller.selectedKind)

            trendGate.complete(DarkInsightsTrendResult.Ready(darkInsightsTrendDataFrom(emptyList())))
            budgetGate.complete(
                DarkBudgetProgress(
                    currency = cny,
                    netExpenseMinorUnits = 3_000L,
                    limitMinorUnits = 5_000L,
                    remainingMinorUnits = 2_000L,
                    overspentMinorUnits = 0L,
                ),
            )
            trendJob.await()
            budgetJob.await()
            assertNull(controller.trendResult)
            assertNull(controller.budgetProgress)
            assertFalse(controller.trendLoading)
            assertFalse(controller.budgetLoading)
        }

    @Test
    fun controllerRetriesTemporaryReportUnavailableEvenForSamePeriod() =
        runBlocking {
            val readyData = darkInsightsReportDataFrom(reportView(), P806Period(P806PeriodKind.MONTH))
            val gateway = FakeInsightsGateway()
            var reportCalls = 0
            gateway.reportHandler = {
                reportCalls += 1
                if (reportCalls == 1) {
                    DarkInsightsReportResult.Unavailable
                } else {
                    DarkInsightsReportResult.Ready(readyData)
                }
            }
            val controller = DarkInsightsController(gateway)
            controller.loadReport()
            assertEquals(DarkInsightsReportResult.Unavailable, controller.reportResult)
            assertTrue(controller.reportSurfaceAvailable)
            assertFalse(controller.reportLoading)

            controller.selectKind(P806PeriodKind.MONTH)
            assertEquals(1, controller.reloadNonce)
            assertTrue(controller.reportLoading)
            assertNull(controller.reportResult)
            controller.loadReport()
            assertIs<DarkInsightsReportResult.Ready>(controller.reportResult)
            assertFalse(controller.reportLoading)
            assertEquals(
                listOf(P806Period(P806PeriodKind.MONTH), P806Period(P806PeriodKind.MONTH)),
                gateway.reportPeriods,
            )

            val permanent = DarkInsightsController(FakeInsightsGateway(isAvailable = false))
            permanent.loadReport()
            assertEquals(DarkInsightsReportResult.Unavailable, permanent.reportResult)
            assertFalse(permanent.reportSurfaceAvailable)
        }

    @Test
    fun controllerRetriesTrendFailureAndTemporaryUnavailableDirectly() =
        runBlocking {
            val readyData = darkInsightsReportDataFrom(reportView(), P806Period(P806PeriodKind.MONTH))
            val gateway = FakeInsightsGateway()
            gateway.reportHandler = { DarkInsightsReportResult.Ready(readyData) }
            var trendCalls = 0
            gateway.trendHandler = {
                trendCalls += 1
                when (trendCalls) {
                    1 -> DarkInsightsTrendResult.Failed("趋势读取失败")
                    2 -> DarkInsightsTrendResult.Unavailable
                    else -> DarkInsightsTrendResult.Ready(darkInsightsTrendDataFrom(emptyList()))
                }
            }
            val controller = DarkInsightsController(gateway)
            assertTrue(controller.trendSurfaceAvailable)
            controller.loadReport()
            controller.loadTrend()
            assertEquals("趋势读取失败", assertIs<DarkInsightsTrendResult.Failed>(controller.trendResult).message)
            assertFalse(controller.trendLoading)

            controller.retryTrend()
            assertEquals(1, controller.trendReloadNonce)
            assertTrue(controller.trendLoading)
            assertNull(controller.trendResult)
            controller.loadTrend()
            assertEquals(DarkInsightsTrendResult.Unavailable, controller.trendResult)
            assertFalse(controller.trendLoading)

            controller.retryTrend()
            assertEquals(2, controller.trendReloadNonce)
            controller.loadTrend()
            assertIs<DarkInsightsTrendResult.Ready>(controller.trendResult)
            assertEquals(3, trendCalls)
            assertEquals(3, gateway.trendMonthsCalls.size)

            val unwired = DarkInsightsController(FakeInsightsGateway(isAvailable = true, isTrendAvailable = false))
            assertFalse(unwired.trendSurfaceAvailable)
        }

    @Test
    fun trendAndBudgetReadsUseAcquireFirstLeaseAndReleaseIt() =
        runBlocking {
            val port = FakeInsightsReadPort()
            port.rows = listOf(expenseRow("t-nov-a", Instant.parse("2026-11-10T02:00:00Z"), 3_000L))
            port.activityCurrencies = listOf(cny)
            val setup = sessionSetup(port = port)
            val trendDepths = mutableListOf<Int>()
            val (trendScope, trendOwner) = ownerWithRecordedLeaseDepths(setup.facade, trendDepths)
            val trendGateway = LedgerLeaseDarkInsightsGateway(trendScope)

            assertIs<DarkInsightsTrendResult.Ready>(
                trendGateway.loadMonthlyTrend(listOf(YearMonth(2026, 11))),
            )
            assertTrue(trendDepths.contains(1), "the trend read must resolve the facade while the lease is held")
            assertEquals(0, trendOwner.inFlightLeaseCount)
            assertTrue(trendGateway.trendAvailable)

            val catalog = catalogFor()
            val row = expenseRow("t-nov-b", Instant.parse("2026-11-10T02:00:00Z"), 3_000L)
            val budgetFacade =
                buildFacade(
                    ledger = ledgerId,
                    catalog = catalog,
                    readPort = FakeInsightsReadPort(),
                    queryBudgetMonth =
                        QueryBudgetMonth(
                            readPort =
                                MonthlyContributionReadPort { _, _, _, _ ->
                                    MonthlyContributionReadResult.Success(
                                        catalogVersion = 7L,
                                        catalog = catalog,
                                        rows = listOf(row),
                                    )
                                },
                            authorityReader = BudgetAuthorityReader { null },
                            configReader =
                                BudgetMonthConfigReader { _, _ ->
                                    listOf(
                                        BudgetMonthConfigRow(
                                            budgetId = BudgetId("budget-1"),
                                            scope = BudgetScope.Total,
                                            revision = 1L,
                                            closed = false,
                                            limitMinorUnits = 5_000L,
                                        ),
                                    )
                                },
                        ),
                    budgetExpectedCatalogVersion = { 7L },
                )
            val budgetDepths = mutableListOf<Int>()
            val (budgetScope, budgetOwner) = ownerWithRecordedLeaseDepths(budgetFacade, budgetDepths)
            val budgetGateway = LedgerLeaseDarkInsightsGateway(budgetScope)

            assertNotNull(budgetGateway.loadMonthBudget(YearMonth(2026, 11)))
            assertTrue(budgetDepths.contains(1), "the budget read must resolve the facade while the lease is held")
            assertEquals(0, budgetOwner.inFlightLeaseCount)
        }

    @Test
    fun auxiliaryLandingDiscardsSupersededGenerationResults() =
        runBlocking {
            val facade = minimalP503LedgerFacade()
            val owner =
                LedgerRuntimeOwner(
                    openGeneration = { facade },
                    closeGraph = {},
                    facadeOf = { it },
                )
            assertIs<LedgerStartupResult.Started>(owner.startup())
            assertIs<ReopenResult.Reopened>(owner.reopen())
            val scope = LedgerLeaseScope(owner)
            assertEquals(2, owner.activeGeneration)

            val readyTrend = DarkInsightsTrendResult.Ready(darkInsightsTrendDataFrom(emptyList()))
            val staleTrend =
                landInsightsAuxiliaryOutcome(
                    outcome = LeaseOutcome.Completed(1, readyTrend),
                    isCurrentGeneration = scope::isCurrentGeneration,
                    notReady = { DarkInsightsTrendResult.Unavailable },
                    stale = { DarkInsightsTrendResult.Failed(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE) },
                )
            assertEquals(
                DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE,
                assertIs<DarkInsightsTrendResult.Failed>(staleTrend).message,
            )
            val currentTrend =
                landInsightsAuxiliaryOutcome(
                    outcome = LeaseOutcome.Completed(2, readyTrend),
                    isCurrentGeneration = scope::isCurrentGeneration,
                    notReady = { DarkInsightsTrendResult.Unavailable },
                    stale = { DarkInsightsTrendResult.Failed("stale") },
                )
            assertIs<DarkInsightsTrendResult.Ready>(currentTrend)

            val budget =
                DarkBudgetProgress(
                    currency = cny,
                    netExpenseMinorUnits = 3_000L,
                    limitMinorUnits = 5_000L,
                    remainingMinorUnits = 2_000L,
                    overspentMinorUnits = 0L,
                )
            assertNull(
                landInsightsAuxiliaryOutcome<DarkBudgetProgress?>(
                    outcome = LeaseOutcome.Completed(1, budget),
                    isCurrentGeneration = scope::isCurrentGeneration,
                    notReady = { null },
                    stale = { null },
                ),
            )
            assertEquals(
                budget,
                landInsightsAuxiliaryOutcome<DarkBudgetProgress?>(
                    outcome = LeaseOutcome.Completed(2, budget),
                    isCurrentGeneration = scope::isCurrentGeneration,
                    notReady = { null },
                    stale = { null },
                ),
            )
        }
}
