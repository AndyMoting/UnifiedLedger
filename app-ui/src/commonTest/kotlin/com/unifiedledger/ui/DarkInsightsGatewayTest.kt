package com.unifiedledger.ui

import com.unifiedledger.application.BudgetAuthorityReader
import com.unifiedledger.application.BudgetMonthConfigReader
import com.unifiedledger.application.BudgetMonthConfigRow
import com.unifiedledger.application.CatalogAuthority
import com.unifiedledger.application.CatalogConsumerSession
import com.unifiedledger.application.MonthlyContributionReadFailure
import com.unifiedledger.application.MonthlyContributionReadPort
import com.unifiedledger.application.MonthlyContributionReadResult
import com.unifiedledger.application.P806CurrencyTransactionCount
import com.unifiedledger.application.P806Period
import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.application.P806SnapshotFailure
import com.unifiedledger.application.P806SnapshotResult
import com.unifiedledger.application.QueryBudgetMonth
import com.unifiedledger.application.QueryLedgerEntryRows
import com.unifiedledger.domain.BudgetId
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.ui.shell.DARK_INSIGHTS_CATALOG_UPDATED_MESSAGE
import com.unifiedledger.ui.shell.DARK_INSIGHTS_REPORT_INVALID_MESSAGE
import com.unifiedledger.ui.shell.DARK_INSIGHTS_TREND_FAILED_MESSAGE
import com.unifiedledger.ui.shell.DarkInsightsReportResult
import com.unifiedledger.ui.shell.DarkInsightsTrendResult
import com.unifiedledger.ui.shell.LedgerLeaseDarkInsightsGateway
import com.unifiedledger.ui.shell.darkInsightsFailureText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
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

class DarkInsightsGatewayTest {
    @Test
    fun loadReportReadsThroughReportSurfaceAndKeepsCurrenciesSeparate() =
        runBlocking {
            val setup =
                darkInsightsSessionSetup(
                    answer = { request ->
                        P806SnapshotResult.Success(
                            darkInsightsReportSnapshot(
                                period = request.period,
                                catalogVersion = 7L,
                                axis = listOf(darkInsightsCny, darkInsightsUsd),
                                totals =
                                    listOf(
                                        darkInsightsExpenseTotal(darkInsightsCny, darkInsightsExpenseCnyId, 3_000L),
                                        darkInsightsExpenseTotal(darkInsightsUsd, darkInsightsExpenseUsdId, 1_000L),
                                    ),
                                transactionCount = 5,
                                currencyCounts =
                                    listOf(
                                        P806CurrencyTransactionCount(darkInsightsCny, 4),
                                        P806CurrencyTransactionCount(darkInsightsUsd, 2),
                                    ),
                            ),
                        )
                    },
                )
            val gateway = LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(setup.facade))
            assertTrue(gateway.available)

            val ready = assertIs<DarkInsightsReportResult.Ready>(gateway.loadReport(P806Period(P806PeriodKind.MONTH)))
            assertEquals(2, ready.data.currencies.size)
            val cnyRow = ready.data.currencies.first { row -> row.currency == darkInsightsCny }
            val usdRow = ready.data.currencies.first { row -> row.currency == darkInsightsUsd }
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
            val gateway = LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(facade))
            assertFalse(gateway.available)
            assertEquals(DarkInsightsReportResult.Unavailable, gateway.loadReport(P806Period(P806PeriodKind.MONTH)))
            assertEquals(DarkInsightsTrendResult.Unavailable, gateway.loadMonthlyTrend(listOf(YearMonth(2026, 11))))
            assertNull(gateway.loadMonthBudget(YearMonth(2026, 11)))
        }

    @Test
    fun loadReportReturnsHonestEmptyForNoPeriodAndZeroContribution() =
        runBlocking {
            val noPeriodSetup =
                darkInsightsSessionSetup(
                    answer = { request ->
                        P806SnapshotResult.Success(
                            darkInsightsReportSnapshot(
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
                    LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(noPeriodSetup.facade))
                        .loadReport(P806Period(P806PeriodKind.ALL)),
                )
            assertTrue(noPeriod.data.hasNoPeriod)
            assertTrue(noPeriod.data.currencies.isEmpty())

            val zeroSetup =
                darkInsightsSessionSetup(
                    answer = { request ->
                        P806SnapshotResult.Success(
                            darkInsightsReportSnapshot(
                                period = request.period,
                                catalogVersion = 7L,
                                axis = listOf(darkInsightsCny),
                                totals = emptyList(),
                                transactionCount = 0,
                                currencyCounts = listOf(P806CurrencyTransactionCount(darkInsightsCny, 0)),
                            ),
                        )
                    },
                )
            val zero =
                assertIs<DarkInsightsReportResult.Empty>(
                    LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(zeroSetup.facade))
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
                darkInsightsSessionSetup(
                    answer = { request ->
                        P806SnapshotResult.Success(
                            darkInsightsReportSnapshot(
                                period = request.period,
                                catalogVersion = 7L,
                                axis = listOf(darkInsightsCny, darkInsightsCny),
                                totals = listOf(darkInsightsExpenseTotal(darkInsightsCny, darkInsightsExpenseCnyId, 3_000L)),
                                currencyCounts = listOf(P806CurrencyTransactionCount(darkInsightsCny, 4)),
                            ),
                        )
                    },
                )
            val duplicatedFailure =
                assertIs<DarkInsightsReportResult.Failed>(
                    LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(duplicatedSetup.facade))
                        .loadReport(P806Period(P806PeriodKind.MONTH)),
                )
            assertEquals(DARK_INSIGHTS_REPORT_INVALID_MESSAGE, duplicatedFailure.message)

            // The session answers another ledger's report while the facade is bound to this ledger.
            val otherLedgerSetup =
                darkInsightsSessionSetup(
                    targetLedgerId = darkInsightsOtherLedgerId,
                    catalog = darkInsightsCatalogFor(darkInsightsOtherLedgerId),
                )
            val otherLedgerFailure =
                assertIs<DarkInsightsReportResult.Failed>(
                    LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(otherLedgerSetup.facade))
                        .loadReport(P806Period(P806PeriodKind.MONTH)),
                )
            assertEquals(DARK_INSIGHTS_REPORT_INVALID_MESSAGE, otherLedgerFailure.message)
        }

    @Test
    fun reportReadFailureIsTypedAndCatalogAdvanceDuringReadFailsClosed() =
        runBlocking {
            val failedSetup =
                darkInsightsSessionSetup(
                    answer = { P806SnapshotResult.Failed(P806SnapshotFailure.Unavailable) },
                )
            val failed =
                assertIs<DarkInsightsReportResult.Failed>(
                    LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(failedSetup.facade))
                        .loadReport(P806Period(P806PeriodKind.MONTH)),
                )
            assertEquals(darkInsightsFailureText(P806SnapshotFailure.Unavailable), failed.message)

            val sessionHolder = arrayOfNulls<CatalogConsumerSession>(1)
            val readerHolder = arrayOfNulls<DarkInsightsAuthorityReader>(1)
            val advanceSetup =
                darkInsightsSessionSetup(
                    answer = { request ->
                        val reader = readerHolder[0] ?: error("reader not initialized")
                        val session = sessionHolder[0] ?: error("session not initialized")
                        reader.current = CatalogAuthority(darkInsightsLedgerId, darkInsightsCatalogFor(), 8L)
                        session.refresh()
                        P806SnapshotResult.Success(
                            darkInsightsReportSnapshot(period = request.period, catalogVersion = 7L),
                        )
                    },
                )
            sessionHolder[0] = advanceSetup.session
            readerHolder[0] = advanceSetup.reader
            val advanced =
                assertIs<DarkInsightsReportResult.Failed>(
                    LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(advanceSetup.facade))
                        .loadReport(P806Period(P806PeriodKind.MONTH)),
                )
            assertEquals(DARK_INSIGHTS_CATALOG_UPDATED_MESSAGE, advanced.message)
        }

    @Test
    fun reportReadUsesAcquireFirstLeasedReportReadAndReleasesTheLease() =
        runBlocking {
            val setup = darkInsightsSessionSetup()
            val depths = mutableListOf<Int>()
            val (scope, owner) = darkInsightsOwnerWithRecordedLeaseDepths(setup.facade, depths)
            val gateway = LedgerLeaseDarkInsightsGateway(scope)

            assertIs<DarkInsightsReportResult.Ready>(gateway.loadReport(P806Period(P806PeriodKind.MONTH)))

            assertTrue(depths.contains(1), "the report read must resolve the facade while the operation lease is held")
            assertEquals(0, owner.inFlightLeaseCount)
            assertEquals(1, setup.port.reportRequests.size)
        }

    @Test
    fun reportReadRethrowsCancellationExceptionAndReleasesTheLease() =
        runBlocking {
            val setup = darkInsightsSessionSetup()
            val ownerHolder = arrayOfNulls<LedgerRuntimeOwner<DarkInsightsGraph>>(1)
            val owner =
                LedgerRuntimeOwner(
                    openGeneration = { DarkInsightsGraph(setup.facade) },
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

    @Test
    fun loadMonthlyTrendUsesMonthlyActivityWhenWiredAndFailsHonestlyOnReadFailure() =
        runBlocking {
            val port = DarkInsightsFakeReadPort()
            port.rows = listOf(darkInsightsExpenseRow("t-nov", Instant.parse("2026-11-10T02:00:00Z"), 3_000L))
            port.activityCurrencies = listOf(darkInsightsCny)
            val setup = darkInsightsSessionSetup(port = port)
            val gateway = LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(setup.facade))

            val ready =
                assertIs<DarkInsightsTrendResult.Ready>(
                    gateway.loadMonthlyTrend(listOf(YearMonth(2026, 10), YearMonth(2026, 11), YearMonth(2026, 11))),
                )
            val cnySeries = ready.data.series.single()
            assertEquals(darkInsightsCny, cnySeries.currency)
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
            val readPort = DarkInsightsFakeReadPort()
            val facade =
                darkInsightsBuildFacade(
                    ledger = darkInsightsLedgerId,
                    catalog = darkInsightsCatalogFor(),
                    readPort = readPort,
                    queryLedgerEntryRows = QueryLedgerEntryRows(readPort, darkInsightsLedgerId),
                )
            val gateway = LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(facade))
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
            val unwired = LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(minimalP503LedgerFacade()))
            assertNull(unwired.loadMonthBudget(YearMonth(2026, 11)))

            val catalog = darkInsightsCatalogFor()
            val row = darkInsightsExpenseRow("t-nov-budget", Instant.parse("2026-11-10T02:00:00Z"), 3_000L)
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
                darkInsightsBuildFacade(
                    ledger = darkInsightsLedgerId,
                    catalog = catalog,
                    readPort = DarkInsightsFakeReadPort(),
                    queryBudgetMonth = budgetQuery,
                    budgetExpectedCatalogVersion = { 7L },
                )
            val progress =
                assertNotNull(
                    LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(facade)).loadMonthBudget(YearMonth(2026, 11)),
                )
            assertEquals(darkInsightsCny, progress.currency)
            assertEquals(3_000L, progress.netExpenseMinorUnits)
            assertEquals(5_000L, progress.limitMinorUnits)
            assertEquals(2_000L, progress.remainingMinorUnits)
            assertFalse(progress.isOverspent)
            assertEquals("30.00 CNY", progress.usedText)

            val failingFacade =
                darkInsightsBuildFacade(
                    ledger = darkInsightsLedgerId,
                    catalog = catalog,
                    readPort = DarkInsightsFakeReadPort(),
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
            assertNull(LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(failingFacade)).loadMonthBudget(YearMonth(2026, 11)))
        }

    @Test
    fun loadMonthBudgetRethrowsCancellationExceptionAndReleasesTheLease() =
        runBlocking {
            val catalog = darkInsightsCatalogFor()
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
                darkInsightsBuildFacade(
                    ledger = darkInsightsLedgerId,
                    catalog = catalog,
                    readPort = DarkInsightsFakeReadPort(),
                    queryBudgetMonth = budgetQuery,
                    budgetExpectedCatalogVersion = { throw CancellationException("cancelled") },
                )
            val depths = mutableListOf<Int>()
            val (scope, owner) = darkInsightsOwnerWithRecordedLeaseDepths(facade, depths)
            val gateway = LedgerLeaseDarkInsightsGateway(scope)

            assertFailsWith<CancellationException> {
                gateway.loadMonthBudget(YearMonth(2026, 11))
            }
            assertEquals(0, owner.inFlightLeaseCount)
        }

    @Test
    fun trendAndBudgetReadsUseAcquireFirstLeaseAndReleaseIt() =
        runBlocking {
            val port = DarkInsightsFakeReadPort()
            port.rows = listOf(darkInsightsExpenseRow("t-nov-a", Instant.parse("2026-11-10T02:00:00Z"), 3_000L))
            port.activityCurrencies = listOf(darkInsightsCny)
            val setup = darkInsightsSessionSetup(port = port)
            val trendDepths = mutableListOf<Int>()
            val (trendScope, trendOwner) = darkInsightsOwnerWithRecordedLeaseDepths(setup.facade, trendDepths)
            val trendGateway = LedgerLeaseDarkInsightsGateway(trendScope)

            assertIs<DarkInsightsTrendResult.Ready>(
                trendGateway.loadMonthlyTrend(listOf(YearMonth(2026, 11))),
            )
            assertTrue(trendDepths.contains(1), "the trend read must resolve the facade while the lease is held")
            assertEquals(0, trendOwner.inFlightLeaseCount)
            assertTrue(trendGateway.trendAvailable)

            val catalog = darkInsightsCatalogFor()
            val row = darkInsightsExpenseRow("t-nov-b", Instant.parse("2026-11-10T02:00:00Z"), 3_000L)
            val budgetFacade =
                darkInsightsBuildFacade(
                    ledger = darkInsightsLedgerId,
                    catalog = catalog,
                    readPort = DarkInsightsFakeReadPort(),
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
            val (budgetScope, budgetOwner) = darkInsightsOwnerWithRecordedLeaseDepths(budgetFacade, budgetDepths)
            val budgetGateway = LedgerLeaseDarkInsightsGateway(budgetScope)

            assertNotNull(budgetGateway.loadMonthBudget(YearMonth(2026, 11)))
            assertTrue(budgetDepths.contains(1), "the budget read must resolve the facade while the lease is held")
            assertEquals(0, budgetOwner.inFlightLeaseCount)
        }
}
