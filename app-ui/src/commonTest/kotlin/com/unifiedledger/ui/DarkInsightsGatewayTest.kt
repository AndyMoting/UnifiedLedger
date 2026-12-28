package com.unifiedledger.ui

import com.unifiedledger.application.BUDGET_CONFIGURED_CURRENCY
import com.unifiedledger.application.BudgetAuthority
import com.unifiedledger.application.BudgetAuthorityReader
import com.unifiedledger.application.BudgetCommandReceipt
import com.unifiedledger.application.BudgetCommandResult
import com.unifiedledger.application.BudgetConfigurationCommitPort
import com.unifiedledger.application.BudgetIdSource
import com.unifiedledger.application.BudgetMonthConfigReader
import com.unifiedledger.application.BudgetMonthConfigRow
import com.unifiedledger.application.BudgetReceiptOutcome
import com.unifiedledger.application.BudgetRequestId
import com.unifiedledger.application.BudgetRequestIdSource
import com.unifiedledger.application.BudgetTarget
import com.unifiedledger.application.CatalogAuthority
import com.unifiedledger.application.CatalogAuthorityReader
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
import com.unifiedledger.application.SaveBudgetConfiguration
import com.unifiedledger.application.budgetMonthKey
import com.unifiedledger.application.budgetScopeKey
import com.unifiedledger.domain.BudgetId
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.Category
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.ui.shell.BudgetEditSource
import com.unifiedledger.ui.shell.BudgetEditTarget
import com.unifiedledger.ui.shell.DARK_INSIGHTS_CATALOG_UPDATED_MESSAGE
import com.unifiedledger.ui.shell.DARK_INSIGHTS_REPORT_INVALID_MESSAGE
import com.unifiedledger.ui.shell.DARK_INSIGHTS_TREND_FAILED_MESSAGE
import com.unifiedledger.ui.shell.DarkBudgetEditorStateResult
import com.unifiedledger.ui.shell.DarkBudgetReadState
import com.unifiedledger.ui.shell.DarkBudgetWriteResult
import com.unifiedledger.ui.shell.DarkInsightsGateway
import com.unifiedledger.ui.shell.DarkInsightsReportResult
import com.unifiedledger.ui.shell.DarkInsightsTrendResult
import com.unifiedledger.ui.shell.DarkSuggestionInputsRead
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
    fun unwiredSurfaceReportsUnavailableAndNeverFabricatesZero(): Unit =
        runBlocking {
            val facade = minimalP503LedgerFacade()
            val gateway = LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(facade))
            assertFalse(gateway.available)
            assertEquals(DarkInsightsReportResult.Unavailable, gateway.loadReport(P806Period(P806PeriodKind.MONTH)))
            assertEquals(DarkInsightsTrendResult.Unavailable, gateway.loadMonthlyTrend(listOf(YearMonth(2026, 11))))
            assertIs<DarkBudgetReadState.Failed>(gateway.loadMonthBudget(YearMonth(2026, 11)))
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
    fun loadMonthBudgetReturnsNullWhenUnwiredAndProgressWhenWired(): Unit =
        runBlocking {
            val unwired = LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(minimalP503LedgerFacade()))
            assertIs<DarkBudgetReadState.Failed>(unwired.loadMonthBudget(YearMonth(2026, 11)))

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
                assertIs<DarkBudgetReadState.Ready>(
                    LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(facade)).loadMonthBudget(YearMonth(2026, 11)),
                ).progress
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
            assertIs<DarkBudgetReadState.Failed>(
                LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(failingFacade)).loadMonthBudget(YearMonth(2026, 11)),
            )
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

    @Test
    fun budgetReadMatrixDistinguishesUnsetClosedZeroReadyAndFailure(): Unit =
        runBlocking {
            val month = YearMonth(2026, 11)
            val foodId = CategoryId("cat-food-insights")
            val baseCatalog = darkInsightsCatalogFor()
            val catalog =
                (
                    LedgerCatalog.create(
                        accounts = baseCatalog.accounts,
                        categories =
                            listOf(
                                Category(
                                    id = foodId,
                                    ledgerId = darkInsightsLedgerId,
                                    parentId = null,
                                    postingAccountId = darkInsightsExpenseCnyId,
                                    active = true,
                                    kind = CategoryKind.EXPENSE,
                                    name = "餐饮",
                                ),
                            ),
                    ) as DomainResult.Success
                ).value
            val row = darkInsightsExpenseRow("t-budget", Instant.parse("2026-11-10T02:00:00Z"), 1L)
            val saveConfiguration =
                SaveBudgetConfiguration(
                    commitPort = BudgetConfigurationCommitPort { _, _ -> error("unused budget commit") },
                    requestIdSource = BudgetRequestIdSource { BudgetRequestId("unused-budget-request") },
                    budgetIdSource = BudgetIdSource { BudgetId("unused-budget") },
                    catalogReader = CatalogAuthorityReader { ledgerId -> CatalogAuthority(ledgerId, catalog, 7L) },
                    clock = darkInsightsClock,
                )

            fun authority(
                scope: BudgetScope,
                revision: Long,
                limit: Long?,
            ): BudgetAuthority =
                BudgetAuthority(
                    budgetId = BudgetId("budget-${budgetScopeKey(scope)}"),
                    target =
                        BudgetTarget(
                            ledgerId = darkInsightsLedgerId,
                            monthKey = budgetMonthKey(month),
                            currency = BUDGET_CONFIGURED_CURRENCY,
                            scopeKey = budgetScopeKey(scope),
                            scopeCategoryId = (scope as? BudgetScope.Category)?.categoryId,
                        ),
                    revision = revision,
                    limitMinorUnits = limit,
                )

            fun gatewayFor(
                configs: List<BudgetMonthConfigRow>,
                authorities: Map<String, BudgetAuthority> = emptyMap(),
                failed: MonthlyContributionReadFailure? = null,
            ): LedgerLeaseDarkInsightsGateway {
                val query =
                    QueryBudgetMonth(
                        readPort =
                            MonthlyContributionReadPort { _, _, _, _ ->
                                if (failed != null) {
                                    MonthlyContributionReadResult.Failed(failed)
                                } else {
                                    MonthlyContributionReadResult.Success(7L, catalog, listOf(row))
                                }
                            },
                        authorityReader = BudgetAuthorityReader { target -> authorities[target.scopeKey] },
                        configReader = BudgetMonthConfigReader { _, _ -> configs },
                    )
                val facade =
                    darkInsightsBuildFacade(
                        ledger = darkInsightsLedgerId,
                        catalog = catalog,
                        readPort = DarkInsightsFakeReadPort(),
                        queryBudgetMonth = query,
                        budgetAuthorityReader = BudgetAuthorityReader { target -> authorities[target.scopeKey] },
                        saveBudgetConfiguration = saveConfiguration,
                        budgetExpectedCatalogVersion = { 7L },
                    )
                return LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(facade))
            }

            // 1. Unconfigured total with an existing category budget: total stays unset and the
            // category budget survives in the editor state.
            val categoryConfig =
                BudgetMonthConfigRow(BudgetId("budget-cat"), BudgetScope.Category(foodId), revision = 2L, closed = false, limitMinorUnits = 5_000L)
            val categoryAuthorities = mapOf(budgetScopeKey(BudgetScope.Category(foodId)) to authority(BudgetScope.Category(foodId), 2L, 5_000L))
            val categoryGateway = gatewayFor(listOf(categoryConfig), categoryAuthorities)
            assertEquals(DarkBudgetReadState.Unset, categoryGateway.loadMonthBudget(month))
            val loadedEditor = assertIs<DarkBudgetEditorStateResult.Loaded>(categoryGateway.loadBudgetEditorState(month)).state
            assertTrue(loadedEditor.total.isUnconfigured)
            assertTrue(loadedEditor.categories.single().isMonitored)
            assertEquals(5_000L, loadedEditor.categories.single().limitMinorUnits)

            // 2. Closed total keeps its configuration row and revision, but reads unset/configurable.
            val closedConfig =
                BudgetMonthConfigRow(BudgetId("budget-total"), BudgetScope.Total, revision = 3L, closed = true, limitMinorUnits = null)
            val closedAuthorities = mapOf(budgetScopeKey(BudgetScope.Total) to authority(BudgetScope.Total, 3L, null))
            val closedGateway = gatewayFor(listOf(closedConfig), closedAuthorities)
            assertEquals(DarkBudgetReadState.Unset, closedGateway.loadMonthBudget(month))
            val closedEditor = assertIs<DarkBudgetEditorStateResult.Loaded>(closedGateway.loadBudgetEditorState(month)).state
            assertTrue(closedEditor.total.isClosed)
            assertEquals(3L, closedEditor.total.revision)

            // 3. Zero limit is a valid configured Ready budget.
            val zeroConfig =
                BudgetMonthConfigRow(BudgetId("budget-total"), BudgetScope.Total, revision = 1L, closed = false, limitMinorUnits = 0L)
            val zero = assertIs<DarkBudgetReadState.Ready>(gatewayFor(listOf(zeroConfig)).loadMonthBudget(month))
            assertEquals(0L, zero.progress.limitMinorUnits)
            assertEquals(1L, zero.progress.netExpenseMinorUnits)
            assertEquals(-1L, zero.progress.remainingMinorUnits)
            assertEquals(1L, zero.progress.overspentMinorUnits)

            // 4/5. Unavailable and InvalidState are failures, never unset.
            assertIs<DarkBudgetReadState.Failed>(
                gatewayFor(emptyList(), failed = MonthlyContributionReadFailure.Unavailable).loadMonthBudget(month),
            )
            assertIs<DarkBudgetReadState.Failed>(
                gatewayFor(emptyList(), failed = MonthlyContributionReadFailure.CatalogVersionMismatch).loadMonthBudget(month),
            )
        }

    @Test
    fun budgetWriteRejectsStaleLedgerIdentityAndRecoveryGenerationAfterLeaseAcquisition(): Unit =
        runBlocking {
            val month = YearMonth(2026, 11)
            val catalog = darkInsightsCatalogFor()
            val query =
                QueryBudgetMonth(
                    readPort =
                        MonthlyContributionReadPort { _, _, _, _ ->
                            MonthlyContributionReadResult.Success(7L, catalog, emptyList())
                        },
                    authorityReader = BudgetAuthorityReader { null },
                    configReader = BudgetMonthConfigReader { _, _ -> emptyList() },
                )
            var commitCalls = 0
            var failCommit: Boolean = false
            val save =
                SaveBudgetConfiguration(
                    commitPort =
                        BudgetConfigurationCommitPort { request, _ ->
                            commitCalls += 1
                            if (failCommit) error("commit outcome unknown")
                            BudgetCommandResult.Accepted(
                                BudgetCommandReceipt(
                                    requestId = request.requestId,
                                    outcome = BudgetReceiptOutcome.ACCEPTED,
                                    budgetId = BudgetId("budget-total"),
                                    newRevision = request.expectedRevision + 1L,
                                ),
                            )
                        },
                    requestIdSource = BudgetRequestIdSource { BudgetRequestId("budget-req-$commitCalls") },
                    budgetIdSource = BudgetIdSource { BudgetId("budget-total") },
                    catalogReader =
                        CatalogAuthorityReader { ledgerId ->
                            CatalogAuthority(ledgerId, catalog, 7L)
                        },
                    clock = darkInsightsClock,
                )
            val facade =
                darkInsightsBuildFacade(
                    ledger = darkInsightsLedgerId,
                    catalog = catalog,
                    readPort = DarkInsightsFakeReadPort(),
                    queryBudgetMonth = query,
                    budgetAuthorityReader = BudgetAuthorityReader { null },
                    saveBudgetConfiguration = save,
                    budgetExpectedCatalogVersion = { 7L },
                )
            val owner =
                LedgerRuntimeOwner(
                    openGeneration = { DarkInsightsGraph(facade) },
                    closeGraph = {},
                    facadeOf = { it.facade },
                )
            assertIs<LedgerStartupResult.Started>(owner.startup())
            val firstGeneration = assertNotNull(owner.activeGeneration)
            val gateway = LedgerLeaseDarkInsightsGateway(LedgerLeaseScope(owner))

            // Restoring/reopening advances the recovery generation even though ledger id, month
            // and revision are unchanged.
            assertIs<ReopenResult.Reopened>(owner.reopen())
            val secondGeneration = assertNotNull(owner.activeGeneration)
            assertTrue(secondGeneration != firstGeneration)
            val staleTarget =
                BudgetEditTarget(
                    source = BudgetEditSource.Ledger,
                    month = month,
                    ledgerId = darkInsightsLedgerId,
                    recoveryGeneration = firstGeneration,
                    openSequence = 1L,
                )
            val staleResult = gateway.setBudgetLimit(staleTarget, BudgetScope.Total, 1_000L, expectedRevision = 1L)
            assertIs<DarkBudgetWriteResult.Unavailable>(staleResult)
            assertEquals(0, commitCalls)

            val foreignTarget = staleTarget.copy(ledgerId = darkInsightsOtherLedgerId, recoveryGeneration = secondGeneration)
            assertIs<DarkBudgetWriteResult.Unavailable>(
                gateway.setBudgetLimit(foreignTarget, BudgetScope.Total, 1_000L, expectedRevision = 1L),
            )
            assertEquals(0, commitCalls)

            val currentTarget = staleTarget.copy(recoveryGeneration = secondGeneration)
            val accepted = gateway.setBudgetLimit(currentTarget, BudgetScope.Total, 1_000L, expectedRevision = 1L)
            assertIs<DarkBudgetWriteResult.Accepted>(accepted)
            assertEquals(1, commitCalls)

            // A stale/foreign target can never close a budget either.
            assertIs<DarkBudgetWriteResult.Unavailable>(
                gateway.closeBudget(staleTarget, BudgetScope.Total, expectedRevision = 1L),
            )
            assertEquals(1, commitCalls)
            assertIs<DarkBudgetWriteResult.Unavailable>(
                gateway.closeBudget(foreignTarget, BudgetScope.Total, expectedRevision = 1L),
            )
            assertEquals(1, commitCalls)

            // A post-dispatch failure is Unknown, not a pre-submit Unavailable.
            failCommit = true
            val unknown = gateway.setBudgetLimit(currentTarget, BudgetScope.Total, 2_000L, expectedRevision = 2L)
            assertIs<DarkBudgetWriteResult.Unknown>(unknown)
            assertEquals(2, commitCalls)
        }

    @Test
    fun budgetWriteOnlyMarksDispatchedAtCommitAndIsolatesSuccessCallback() =
        runBlocking {
            val month = YearMonth(2026, 11)
            val catalog = darkInsightsCatalogFor()
            val query =
                QueryBudgetMonth(
                    readPort =
                        MonthlyContributionReadPort { _, _, _, _ ->
                            MonthlyContributionReadResult.Success(7L, catalog, emptyList())
                        },
                    authorityReader = BudgetAuthorityReader { null },
                    configReader = BudgetMonthConfigReader { _, _ -> emptyList() },
                )
            var commitCalls = 0
            var failRequestId = false
            var commitFailure: Exception? = null
            val save =
                SaveBudgetConfiguration(
                    commitPort =
                        BudgetConfigurationCommitPort { request, _ ->
                            commitCalls += 1
                            commitFailure?.let { throw it }
                            BudgetCommandResult.Accepted(
                                BudgetCommandReceipt(
                                    requestId = request.requestId,
                                    outcome = BudgetReceiptOutcome.ACCEPTED,
                                    budgetId = BudgetId("budget-total"),
                                    newRevision = request.expectedRevision + 1L,
                                ),
                            )
                        },
                    requestIdSource =
                        BudgetRequestIdSource {
                            if (failRequestId) error("request id source failed")
                            BudgetRequestId("budget-req-$commitCalls")
                        },
                    budgetIdSource = BudgetIdSource { BudgetId("budget-total") },
                    catalogReader = CatalogAuthorityReader { ledgerId -> CatalogAuthority(ledgerId, catalog, 7L) },
                    clock = darkInsightsClock,
                )
            val facade =
                darkInsightsBuildFacade(
                    ledger = darkInsightsLedgerId,
                    catalog = catalog,
                    readPort = DarkInsightsFakeReadPort(),
                    queryBudgetMonth = query,
                    budgetAuthorityReader = BudgetAuthorityReader { null },
                    saveBudgetConfiguration = save,
                    budgetExpectedCatalogVersion = { 7L },
                )
            val owner =
                LedgerRuntimeOwner(
                    openGeneration = { DarkInsightsGraph(facade) },
                    closeGraph = {},
                    facadeOf = { it.facade },
                )
            assertIs<LedgerStartupResult.Started>(owner.startup())
            val scope = LedgerLeaseScope(owner)
            val target =
                BudgetEditTarget(
                    source = BudgetEditSource.Insights,
                    month = month,
                    ledgerId = darkInsightsLedgerId,
                    recoveryGeneration = assertNotNull(owner.activeGeneration),
                    openSequence = 1L,
                )

            // Failure during validation / request-id allocation / clock capture happens BEFORE
            // the persistence commit, so it is a pre-submit Unavailable, never Unknown.
            failRequestId = true
            val gateway = LedgerLeaseDarkInsightsGateway(scope)
            val preCommit =
                assertIs<DarkBudgetWriteResult.Unavailable>(
                    gateway.setBudgetLimit(target, BudgetScope.Total, 1_000L, expectedRevision = 1L),
                )
            assertEquals(0, commitCalls)
            assertEquals("当前暂不支持设置预算", preCommit.message)
            failRequestId = false

            // A commit-port exception after dispatch is Unknown.
            commitFailure = IllegalStateException("commit outcome unknown")
            assertIs<DarkBudgetWriteResult.Unknown>(
                gateway.setBudgetLimit(target, BudgetScope.Total, 1_000L, expectedRevision = 1L),
            )
            assertEquals(1, commitCalls)
            commitFailure = null

            // A throwing success callback cannot reclassify a confirmed Accepted write as Unknown.
            val throwingGateway =
                LedgerLeaseDarkInsightsGateway(
                    leaseScope = scope,
                    onWriteSuccess = { error("shared refresh callback failed") },
                )
            val accepted =
                throwingGateway.setBudgetLimit(target, BudgetScope.Total, 1_000L, expectedRevision = 1L)
            assertIs<DarkBudgetWriteResult.Accepted>(accepted)
            assertEquals(2, commitCalls)
            val closed = throwingGateway.closeBudget(target, BudgetScope.Total, expectedRevision = 2L)
            assertIs<DarkBudgetWriteResult.Accepted>(closed)
            assertEquals(3, commitCalls)
        }

    @Test
    fun budgetWriteCancellationAfterCommitDispatchInvokesUncertainCallbackAndRethrows() =
        runBlocking {
            val month = YearMonth(2026, 11)
            val catalog = darkInsightsCatalogFor()
            val query =
                QueryBudgetMonth(
                    readPort =
                        MonthlyContributionReadPort { _, _, _, _ ->
                            MonthlyContributionReadResult.Success(7L, catalog, emptyList())
                        },
                    authorityReader = BudgetAuthorityReader { null },
                    configReader = BudgetMonthConfigReader { _, _ -> emptyList() },
                )
            var commitCalls = 0
            var commitFailure: Throwable? = null
            var requestIdCancellation: CancellationException? = null
            val save =
                SaveBudgetConfiguration(
                    commitPort =
                        BudgetConfigurationCommitPort { request, _ ->
                            commitCalls += 1
                            commitFailure?.let { throw it }
                            BudgetCommandResult.Accepted(
                                BudgetCommandReceipt(
                                    requestId = request.requestId,
                                    outcome = BudgetReceiptOutcome.ACCEPTED,
                                    budgetId = BudgetId("budget-total"),
                                    newRevision = request.expectedRevision + 1L,
                                ),
                            )
                        },
                    requestIdSource =
                        BudgetRequestIdSource {
                            requestIdCancellation?.let { throw it }
                            BudgetRequestId("budget-req-$commitCalls")
                        },
                    budgetIdSource = BudgetIdSource { BudgetId("budget-total") },
                    catalogReader = CatalogAuthorityReader { ledgerId -> CatalogAuthority(ledgerId, catalog, 7L) },
                    clock = darkInsightsClock,
                )
            val facade =
                darkInsightsBuildFacade(
                    ledger = darkInsightsLedgerId,
                    catalog = catalog,
                    readPort = DarkInsightsFakeReadPort(),
                    queryBudgetMonth = query,
                    budgetAuthorityReader = BudgetAuthorityReader { null },
                    saveBudgetConfiguration = save,
                    budgetExpectedCatalogVersion = { 7L },
                )
            val owner =
                LedgerRuntimeOwner(
                    openGeneration = { DarkInsightsGraph(facade) },
                    closeGraph = {},
                    facadeOf = { it.facade },
                )
            assertIs<LedgerStartupResult.Started>(owner.startup())
            val target =
                BudgetEditTarget(
                    source = BudgetEditSource.Insights,
                    month = month,
                    ledgerId = darkInsightsLedgerId,
                    recoveryGeneration = assertNotNull(owner.activeGeneration),
                    openSequence = 1L,
                )
            val gateway = LedgerLeaseDarkInsightsGateway(LedgerLeaseScope(owner))
            var uncertainCalls = 0

            commitFailure = CancellationException("cancelled after dispatch")
            val cancelled =
                assertFailsWith<CancellationException> {
                    gateway.setBudgetLimitWithDispatch(
                        target = target,
                        scope = BudgetScope.Total,
                        limitMinorUnits = 1_000L,
                        expectedRevision = 1L,
                        onDispatchUncertain = { uncertainCalls += 1 },
                    )
                }
            assertEquals("cancelled after dispatch", cancelled.message)
            assertEquals(1, commitCalls)
            assertEquals(1, uncertainCalls)

            // Cancellation before the commit dispatch must rethrow without freezing the target.
            commitFailure = null
            requestIdCancellation = CancellationException("cancelled before dispatch")
            val preDispatch =
                assertFailsWith<CancellationException> {
                    gateway.setBudgetLimitWithDispatch(
                        target = target,
                        scope = BudgetScope.Total,
                        limitMinorUnits = 1_000L,
                        expectedRevision = 1L,
                        onDispatchUncertain = { uncertainCalls += 1 },
                    )
                }
            assertEquals("cancelled before dispatch", preDispatch.message)
            assertEquals(1, commitCalls)
            assertEquals(1, uncertainCalls)
        }

    @Test
    fun suggestionInputsAreUnavailableWhenTheRecurringSurfaceIsUnwiredAndTheDefaultIsTyped() =
        runBlocking {
            val defaultGateway =
                object : DarkInsightsGateway {
                    override val available: Boolean get() = true

                    override suspend fun loadReport(period: P806Period): DarkInsightsReportResult = DarkInsightsReportResult.Unavailable
                }
            assertFalse(defaultGateway.suggestionInputsAvailable)
            assertNull(defaultGateway.ledgerCurrency, "an unwired gateway exposes no confirmed currency")
            assertEquals(
                DarkSuggestionInputsRead.Unavailable,
                defaultGateway.loadSuggestionInputs(YearMonth(2026, 11), darkInsightsCny),
            )
            assertEquals(
                DarkSuggestionInputsRead.Unavailable,
                defaultGateway.loadSuggestionInputsForLanding(YearMonth(2026, 11), darkInsightsCny).value,
            )

            val setup = darkInsightsSessionSetup()
            val depths = mutableListOf<Int>()
            val (scope, owner) = darkInsightsOwnerWithRecordedLeaseDepths(setup.facade, depths)
            val gateway = LedgerLeaseDarkInsightsGateway(scope)
            assertNull(setup.facade.recurringBills)
            assertFalse(gateway.suggestionInputsAvailable)
            assertEquals(setup.facade.currency, gateway.ledgerCurrency, "the confirmed ledger currency is exposed while leased")
            assertEquals(0, owner.inFlightLeaseCount)
            assertEquals(
                DarkSuggestionInputsRead.Unavailable,
                gateway.loadSuggestionInputs(YearMonth(2026, 11), darkInsightsCny),
            )
            assertTrue(depths.contains(1), "the leased read resolves the facade while the lease is held")
            assertEquals(0, owner.inFlightLeaseCount)

            val unwiredMinimal = LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(minimalP503LedgerFacade()))
            assertEquals(
                DarkSuggestionInputsRead.Unavailable,
                unwiredMinimal.loadSuggestionInputs(YearMonth(2026, 11), darkInsightsCny),
            )
        }

    @Test
    fun suggestionInputsReadRethrowsCancellationExceptionAndReleasesTheLease() =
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
                gateway.loadSuggestionInputs(YearMonth(2026, 11), darkInsightsCny)
            }
            assertEquals(0, owner.inFlightLeaseCount)
        }
}
