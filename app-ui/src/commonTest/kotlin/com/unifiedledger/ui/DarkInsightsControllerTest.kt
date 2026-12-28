package com.unifiedledger.ui

import com.unifiedledger.application.P806Period
import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.application.P806ResolvedPeriod
import com.unifiedledger.application.P806Window
import com.unifiedledger.application.SuggestionCategorySpending
import com.unifiedledger.application.SuggestionRecurringItem
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.shell.BudgetEditSource
import com.unifiedledger.ui.shell.BudgetEditTarget
import com.unifiedledger.ui.shell.DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE
import com.unifiedledger.ui.shell.DARK_BUDGET_GENERATION_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DarkBudgetProgress
import com.unifiedledger.ui.shell.DarkBudgetReadState
import com.unifiedledger.ui.shell.DarkInsightsController
import com.unifiedledger.ui.shell.DarkInsightsGateway
import com.unifiedledger.ui.shell.DarkInsightsReportResult
import com.unifiedledger.ui.shell.DarkInsightsTrendResult
import com.unifiedledger.ui.shell.DarkShellTab
import com.unifiedledger.ui.shell.DarkSuggestionInputs
import com.unifiedledger.ui.shell.DarkSuggestionInputsRead
import com.unifiedledger.ui.shell.darkInsightsReportDataFrom
import com.unifiedledger.ui.shell.darkInsightsTrendDataFrom
import com.unifiedledger.ui.shell.darkInsightsTrendMonths
import com.unifiedledger.ui.shell.darkShellBudgetSheetDismissal
import com.unifiedledger.ui.shell.darkSuggestionInputsLoadNeeded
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkInsightsControllerTest {
    @Test
    fun controllerDefaultsToMonthAndSwitchesPeriodResettingTheSurface() =
        runBlocking {
            val gateway = DarkInsightsFakeGateway()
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
            val gateway = DarkInsightsFakeGateway()
            val readyData = darkInsightsReportDataFrom(darkInsightsReportView(), P806Period(P806PeriodKind.MONTH))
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
            val gateway = DarkInsightsFakeGateway()
            val budget =
                DarkBudgetProgress(
                    currency = darkInsightsCny,
                    netExpenseMinorUnits = 3_000L,
                    limitMinorUnits = 5_000L,
                    remainingMinorUnits = 2_000L,
                    overspentMinorUnits = 0L,
                )
            gateway.budgetResult = DarkBudgetReadState.Ready(budget)
            val readyData = darkInsightsReportDataFrom(darkInsightsReportView(), P806Period(P806PeriodKind.MONTH))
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
            assertEquals(DarkBudgetReadState.Ready(budget), controller.budgetState)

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
            val gateway = DarkInsightsFakeGateway()
            val readyData = darkInsightsReportDataFrom(darkInsightsReportView(), P806Period(P806PeriodKind.MONTH))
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
    fun controllerRejectsGenerationChangedBeforeUiLandingForReportTrendAndBudget() =
        runBlocking {
            val readyData =
                darkInsightsReportDataFrom(
                    darkInsightsReportView(),
                    P806Period(P806PeriodKind.MONTH),
                )

            val reportGateway = DarkInsightsFakeGateway()
            reportGateway.readGeneration = 5
            reportGateway.currentGeneration = 5
            reportGateway.reportHandler = {
                reportGateway.currentGeneration = 6
                DarkInsightsReportResult.Ready(readyData)
            }
            val reportController = DarkInsightsController(reportGateway)
            reportController.loadReport()
            assertEquals(
                DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE,
                assertIs<DarkInsightsReportResult.Failed>(reportController.reportResult).message,
            )
            assertFalse(reportController.reportLoading)

            val trendGateway = DarkInsightsFakeGateway()
            trendGateway.readGeneration = 5
            trendGateway.currentGeneration = 5
            trendGateway.trendHandler = {
                trendGateway.currentGeneration = 6
                trendGateway.trendResult
            }
            val trendController = DarkInsightsController(trendGateway)
            trendController.loadTrend()
            assertEquals(
                DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE,
                assertIs<DarkInsightsTrendResult.Failed>(trendController.trendResult).message,
            )
            assertFalse(trendController.trendLoading)

            val budgetGateway = DarkInsightsFakeGateway()
            budgetGateway.readGeneration = 5
            budgetGateway.currentGeneration = 5
            budgetGateway.budgetHandler = {
                budgetGateway.currentGeneration = 6
                DarkBudgetReadState.Unset
            }
            val budgetController = DarkInsightsController(budgetGateway)
            budgetController.loadBudget()
            assertEquals(
                DARK_BUDGET_GENERATION_CHANGED_MESSAGE,
                assertIs<DarkBudgetReadState.Failed>(budgetController.budgetState).reason,
            )
            assertFalse(budgetController.budgetLoading)
        }

    @Test
    fun insightsBudgetSheetDismissalRestoresItsHistoricalMonthOnAFreshController() =
        runBlocking {
            val historical = YearMonth(2026, 8)
            val ledgerMonth = YearMonth(2026, 12)
            val insightsMonth = YearMonth(2026, 11)
            val closing =
                BudgetEditTarget(
                    source = BudgetEditSource.Insights,
                    month = historical,
                    ledgerId = null,
                    recoveryGeneration = 4,
                    openSequence = 3L,
                )

            val dismissal =
                darkShellBudgetSheetDismissal(
                    closing = closing,
                    ledgerRequestedMonth = ledgerMonth,
                    insightsRequestedMonth = insightsMonth,
                )
            assertEquals(DarkShellTab.INSIGHTS, dismissal.originTab)
            assertEquals(ledgerMonth, dismissal.ledgerRequestedMonth)
            assertEquals(historical, dismissal.insightsRequestedMonth)

            val ledgerDismissal =
                darkShellBudgetSheetDismissal(
                    closing = closing.copy(source = BudgetEditSource.Ledger, month = ledgerMonth),
                    ledgerRequestedMonth = YearMonth(2026, 7),
                    insightsRequestedMonth = insightsMonth,
                )
            assertEquals(DarkShellTab.LEDGER, ledgerDismissal.originTab)
            assertEquals(ledgerMonth, ledgerDismissal.ledgerRequestedMonth)
            assertEquals(insightsMonth, ledgerDismissal.insightsRequestedMonth)

            val gateway = DarkInsightsFakeGateway()
            val restored =
                DarkInsightsController(
                    gateway,
                    initialSelectedMonth = dismissal.insightsRequestedMonth,
                )
            assertEquals(historical, restored.resolvedMonth)
            restored.loadReport()
            assertEquals(
                listOf(P806Period(P806PeriodKind.MONTH, month = historical)),
                gateway.reportPeriods,
            )

            val explicitRestoreGateway = DarkInsightsFakeGateway()
            val explicitlyRestored = DarkInsightsController(explicitRestoreGateway)
            explicitlyRestored.restoreSelectedMonth(dismissal.insightsRequestedMonth)
            assertEquals(historical, explicitlyRestored.resolvedMonth)
            explicitlyRestored.loadReport()
            assertEquals(
                listOf(P806Period(P806PeriodKind.MONTH, month = historical)),
                explicitRestoreGateway.reportPeriods,
            )
        }

    @Test
    fun controllerHonoursAnUnavailableGatewayAndTheGatewayDefaults() =
        runBlocking {
            val unavailableGateway = DarkInsightsFakeGateway(isAvailable = false)
            val controller = DarkInsightsController(unavailableGateway)
            controller.loadReport()
            assertEquals(DarkInsightsReportResult.Unavailable, controller.reportResult)
            controller.loadTrend()
            assertNull(controller.trendResult)
            controller.loadBudget()
            assertNull(controller.budgetProgress)
            val unavailableBudget = assertIs<DarkBudgetReadState.Failed>(controller.budgetState)
            assertEquals(DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE, unavailableBudget.reason)

            val nullController = DarkInsightsController(null)
            nullController.loadReport()
            assertEquals(DarkInsightsReportResult.Unavailable, nullController.reportResult)
            nullController.loadBudget()
            assertIs<DarkBudgetReadState.Failed>(nullController.budgetState)

            val defaultGateway =
                object : DarkInsightsGateway {
                    override suspend fun loadReport(period: P806Period): DarkInsightsReportResult = DarkInsightsReportResult.Failed("failed")

                    override val available: Boolean get() = true
                }
            assertEquals(
                DarkInsightsTrendResult.Unavailable,
                defaultGateway.loadMonthlyTrend(listOf(YearMonth(2026, 11))),
            )
            assertIs<DarkBudgetReadState.Failed>(defaultGateway.loadMonthBudget(YearMonth(2026, 11)))
            assertEquals(
                "failed",
                assertIs<DarkInsightsReportResult.Failed>(
                    defaultGateway.loadReport(P806Period(P806PeriodKind.MONTH)),
                ).message,
            )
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
            val gateway = DarkInsightsFakeGateway()
            gateway.reportHandler = { period ->
                started.getValue(period.kind).complete(Unit)
                gates.getValue(period.kind).await()
            }

            fun readyFor(kind: P806PeriodKind): DarkInsightsReportResult =
                DarkInsightsReportResult.Ready(
                    darkInsightsReportDataFrom(darkInsightsReportView(), P806Period(kind)),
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
            val budgetGate = CompletableDeferred<DarkBudgetReadState>()
            val gateway = DarkInsightsFakeGateway()
            val readyData = darkInsightsReportDataFrom(darkInsightsReportView(), P806Period(P806PeriodKind.MONTH))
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
                DarkBudgetReadState.Ready(
                    DarkBudgetProgress(
                        currency = darkInsightsCny,
                        netExpenseMinorUnits = 3_000L,
                        limitMinorUnits = 5_000L,
                        remainingMinorUnits = 2_000L,
                        overspentMinorUnits = 0L,
                    ),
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
            val readyData = darkInsightsReportDataFrom(darkInsightsReportView(), P806Period(P806PeriodKind.MONTH))
            val gateway = DarkInsightsFakeGateway()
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

            val permanent = DarkInsightsController(DarkInsightsFakeGateway(isAvailable = false))
            permanent.loadReport()
            assertEquals(DarkInsightsReportResult.Unavailable, permanent.reportResult)
            assertFalse(permanent.reportSurfaceAvailable)
        }

    @Test
    fun controllerRetriesTrendFailureAndTemporaryUnavailableDirectly() =
        runBlocking {
            val readyData = darkInsightsReportDataFrom(darkInsightsReportView(), P806Period(P806PeriodKind.MONTH))
            val gateway = DarkInsightsFakeGateway()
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

            val unwired = DarkInsightsController(DarkInsightsFakeGateway(isAvailable = true, isTrendAvailable = false))
            assertFalse(unwired.trendSurfaceAvailable)
        }

    @Test
    fun latePreviousMonthBudgetResponseNeverOverwritesTheCurrentMonth(): Unit =
        runBlocking {
            val firstStarted = CompletableDeferred<Unit>()
            val firstGate = CompletableDeferred<DarkBudgetReadState>()
            val secondStarted = CompletableDeferred<Unit>()
            val secondGate = CompletableDeferred<DarkBudgetReadState>()
            val gateway = DarkInsightsFakeGateway()
            val readyData = darkInsightsReportDataFrom(darkInsightsReportView(), P806Period(P806PeriodKind.MONTH))
            val decemberData =
                darkInsightsReportDataFrom(
                    darkInsightsReportView(
                        period =
                            P806ResolvedPeriod(
                                window = P806Window(startEpochNanos = 1_000L, endEpochNanos = 2_000L),
                                startDate = LocalDate(2026, 12, 1),
                                endDateInclusive = LocalDate(2026, 12, 31),
                                dayCount = 31,
                            ),
                    ),
                    P806Period(P806PeriodKind.MONTH),
                )
            var reportCalls = 0
            gateway.reportHandler = {
                reportCalls += 1
                DarkInsightsReportResult.Ready(if (reportCalls == 1) readyData else decemberData)
            }
            var calls = 0
            gateway.budgetHandler = {
                calls += 1
                if (calls == 1) {
                    firstStarted.complete(Unit)
                    firstGate.await()
                } else {
                    secondStarted.complete(Unit)
                    secondGate.await()
                }
            }
            val controller = DarkInsightsController(gateway)
            controller.loadReport()

            val firstJob = async { controller.loadBudget() }
            firstStarted.await()
            controller.stepPeriod(1)
            controller.loadReport()
            assertEquals(YearMonth(2026, 12), controller.resolvedMonth)
            val secondJob = async { controller.loadBudget() }
            secondStarted.await()
            val currentState =
                DarkBudgetReadState.Ready(
                    DarkBudgetProgress(
                        currency = darkInsightsCny,
                        netExpenseMinorUnits = 1_000L,
                        limitMinorUnits = 10_000L,
                        remainingMinorUnits = 9_000L,
                        overspentMinorUnits = 0L,
                    ),
                )
            secondGate.complete(currentState)
            secondJob.await()
            assertEquals(currentState, controller.budgetState)

            firstGate.complete(
                DarkBudgetReadState.Ready(
                    DarkBudgetProgress(
                        currency = darkInsightsCny,
                        netExpenseMinorUnits = 9_999L,
                        limitMinorUnits = 1L,
                        remainingMinorUnits = -9_998L,
                        overspentMinorUnits = 9_998L,
                    ),
                ),
            )
            firstJob.await()
            assertEquals(currentState, controller.budgetState)
            assertFalse(controller.budgetLoading)
        }

    @Test
    fun emptyLedgerNoPeriodInsightsStillResolvesMonthAndLoadsBudget() =
        runBlocking {
            val fallbackMonth = YearMonth(2026, 12)
            val gateway = DarkInsightsFakeGateway()
            val noPeriodData =
                darkInsightsReportDataFrom(
                    darkInsightsReportView(
                        period = null,
                        currencies = emptyList(),
                        transactionCount = 0,
                        span = null,
                    ),
                    P806Period(P806PeriodKind.MONTH),
                )
            assertTrue(noPeriodData.hasNoPeriod)
            gateway.reportResults.add(DarkInsightsReportResult.Empty(noPeriodData))
            val budget =
                DarkBudgetReadState.Ready(
                    DarkBudgetProgress(
                        currency = darkInsightsCny,
                        netExpenseMinorUnits = 0L,
                        limitMinorUnits = 10_000L,
                        remainingMinorUnits = 10_000L,
                        overspentMinorUnits = 0L,
                    ),
                )
            gateway.budgetResult = budget
            val controller = DarkInsightsController(gateway, fallbackMonth = fallbackMonth)

            controller.loadReport()
            assertIs<DarkInsightsReportResult.Empty>(controller.reportResult)
            assertEquals(fallbackMonth, controller.resolvedMonth)
            assertEquals(darkInsightsTrendMonths(fallbackMonth), controller.trendMonths)
            assertTrue(controller.stepperAvailable)

            controller.loadBudget()
            assertEquals(listOf(fallbackMonth), gateway.budgetMonths)
            assertEquals(budget, controller.budgetState)
            assertEquals(10_000L, controller.budgetProgress?.limitMinorUnits)
        }

    @Test
    fun emptyLedgerSelectedMonthOverridesFallbackAndLoadsThatMonthsBudget() =
        runBlocking {
            val selected = YearMonth(2027, 1)
            val fallback = YearMonth(2026, 12)
            val gateway = DarkInsightsFakeGateway()
            val noPeriodData =
                darkInsightsReportDataFrom(
                    darkInsightsReportView(
                        period = null,
                        currencies = emptyList(),
                        transactionCount = 0,
                        span = null,
                    ),
                    P806Period(P806PeriodKind.MONTH),
                )
            gateway.reportResults.add(DarkInsightsReportResult.Empty(noPeriodData))
            val controller = DarkInsightsController(gateway, fallbackMonth = fallback)
            controller.loadReport()
            assertEquals(fallback, controller.resolvedMonth)
            controller.stepPeriod(1)
            assertEquals(selected, controller.selectedMonth)
            assertEquals(selected, controller.resolvedMonth)
            controller.loadReport()
            controller.loadBudget()
            assertEquals(listOf(selected), gateway.budgetMonths)
        }

    @Test
    fun suggestionInputsUseBudgetMonthAndScopeCurrencyAndReuseTheReadyKey() =
        runBlocking {
            val gateway = DarkInsightsFakeGateway()
            gateway.budgetResult =
                DarkBudgetReadState.Ready(
                    DarkBudgetProgress(
                        currency = darkInsightsCny,
                        netExpenseMinorUnits = 1_000L,
                        limitMinorUnits = 5_000L,
                        remainingMinorUnits = 4_000L,
                        overspentMinorUnits = 0L,
                    ),
                )
            val inputs =
                DarkSuggestionInputs(
                    recurringItems =
                        listOf(
                            SuggestionRecurringItem(
                                recurringId = "rec-1",
                                categoryId = CategoryId("cat-food"),
                                expectedAmountMinor = 4_200L,
                                dueAtEpochMs = 1_000L,
                                active = true,
                            ),
                        ),
                    categorySpending =
                        listOf(
                            SuggestionCategorySpending(
                                categoryId = CategoryId("cat-food"),
                                currentPeriodExpenseMinorUnits = 15_000L,
                                previousPeriodExpenseMinorUnits = 10_000L,
                            ),
                        ),
                )
            gateway.suggestionInputsResult = DarkSuggestionInputsRead.Ready(inputs)
            val controller = DarkInsightsController(gateway, fallbackMonth = YearMonth(2026, 3))

            controller.loadBudget()
            controller.loadSuggestionInputs(dataVersion = 0)
            assertEquals(listOf(YearMonth(2026, 3) to darkInsightsCny), gateway.suggestionInputsRequests)
            assertFalse(controller.suggestionInputsLoading)
            assertEquals(DarkSuggestionInputsRead.Ready(inputs), controller.suggestionInputs)
            assertEquals(DarkSuggestionInputsRead.Ready(inputs), controller.suggestionInputsForScope(0))
            assertNull(controller.suggestionInputsForScope(1), "another dataVersion is not this result")

            controller.loadSuggestionInputs(dataVersion = 0, reuseLoaded = true)
            assertEquals(1, gateway.suggestionInputsRequests.size, "a cached Ready answer is reused")
            controller.loadSuggestionInputs(dataVersion = 1, reuseLoaded = true)
            assertEquals(2, gateway.suggestionInputsRequests.size, "a new dataVersion reloads")
            assertEquals(DarkSuggestionInputsRead.Ready(inputs), controller.suggestionInputsForScope(1))
            assertNull(controller.suggestionInputsForScope(0))

            controller.retry()
            assertNull(controller.suggestionInputs)
            assertFalse(controller.suggestionInputsLoading)
            assertEquals(1, controller.suggestionInputsReloadNonce)
        }

    @Test
    fun suggestionInputsDiscardLateMonthResponseAndClearOnStep() =
        runBlocking {
            val firstStarted = CompletableDeferred<Unit>()
            val firstGate = CompletableDeferred<DarkSuggestionInputsRead>()
            val secondStarted = CompletableDeferred<Unit>()
            val secondGate = CompletableDeferred<DarkSuggestionInputsRead>()
            val gateway = DarkInsightsFakeGateway()
            val novemberData = darkInsightsReportDataFrom(darkInsightsReportView(), P806Period(P806PeriodKind.MONTH))
            val decemberData =
                darkInsightsReportDataFrom(
                    darkInsightsReportView(
                        period =
                            P806ResolvedPeriod(
                                window = P806Window(startEpochNanos = 1_000L, endEpochNanos = 2_000L),
                                startDate = LocalDate(2026, 12, 1),
                                endDateInclusive = LocalDate(2026, 12, 31),
                                dayCount = 31,
                            ),
                    ),
                    P806Period(P806PeriodKind.MONTH),
                )
            var reportCalls = 0
            gateway.reportHandler = {
                reportCalls += 1
                DarkInsightsReportResult.Ready(if (reportCalls == 1) novemberData else decemberData)
            }
            gateway.budgetResult =
                DarkBudgetReadState.Ready(
                    DarkBudgetProgress(
                        currency = darkInsightsCny,
                        netExpenseMinorUnits = 0L,
                        limitMinorUnits = 10_000L,
                        remainingMinorUnits = 10_000L,
                        overspentMinorUnits = 0L,
                    ),
                )
            var inputCalls = 0
            gateway.suggestionInputsHandler = { _, _ ->
                inputCalls += 1
                if (inputCalls == 1) {
                    firstStarted.complete(Unit)
                    firstGate.await()
                } else {
                    secondStarted.complete(Unit)
                    secondGate.await()
                }
            }
            val controller = DarkInsightsController(gateway)
            controller.loadReport()
            controller.loadBudget()
            val november =
                DarkSuggestionInputs(
                    categorySpending =
                        listOf(SuggestionCategorySpending(CategoryId("cat-nov"), 10_000L, 1_000L)),
                )
            val december =
                DarkSuggestionInputs(
                    categorySpending =
                        listOf(SuggestionCategorySpending(CategoryId("cat-dec"), 20_000L, 2_000L)),
                )

            val firstJob = async { controller.loadSuggestionInputs(dataVersion = 0) }
            firstStarted.await()
            controller.stepPeriod(1)
            assertNull(controller.suggestionInputs)
            assertFalse(controller.suggestionInputsLoading)
            assertNull(controller.suggestionInputsForScope(0))
            controller.loadReport()
            controller.loadBudget()
            assertEquals(YearMonth(2026, 12), controller.budgetMonth)

            val secondJob = async { controller.loadSuggestionInputs(dataVersion = 0) }
            secondStarted.await()
            secondGate.complete(DarkSuggestionInputsRead.Ready(december))
            secondJob.await()
            assertEquals(DarkSuggestionInputsRead.Ready(december), controller.suggestionInputsForScope(0))
            firstGate.complete(DarkSuggestionInputsRead.Ready(november))
            firstJob.await()
            assertEquals(
                DarkSuggestionInputsRead.Ready(december),
                controller.suggestionInputsForScope(0),
                "the late response for the previous month never lands",
            )
            assertEquals(
                listOf(YearMonth(2026, 11) to darkInsightsCny, YearMonth(2026, 12) to darkInsightsCny),
                gateway.suggestionInputsRequests,
            )
        }

    @Test
    fun suggestionInputsClearOldCurrencyAndLedgerResultsAndFailTypedOnGenerationChange() =
        runBlocking {
            val gateway = DarkInsightsFakeGateway()
            val cnyData = darkInsightsReportDataFrom(darkInsightsReportView(), P806Period(P806PeriodKind.MONTH))
            val usdData =
                darkInsightsReportDataFrom(
                    darkInsightsReportView(
                        currencies = listOf(darkInsightsCurrencyView(currency = darkInsightsUsd)),
                    ),
                    P806Period(P806PeriodKind.MONTH),
                )
            var reportCalls = 0
            gateway.reportHandler = {
                reportCalls += 1
                DarkInsightsReportResult.Ready(if (reportCalls == 1) cnyData else usdData)
            }
            val cnyInputs =
                DarkSuggestionInputs(
                    categorySpending =
                        listOf(SuggestionCategorySpending(CategoryId("cat-food"), 15_000L, 10_000L)),
                )
            val usdInputs =
                DarkSuggestionInputs(
                    categorySpending =
                        listOf(SuggestionCategorySpending(CategoryId("cat-usd"), 500L, 100L)),
                )
            gateway.suggestionInputsHandler = { _, currency ->
                DarkSuggestionInputsRead.Ready(if (currency == darkInsightsUsd) usdInputs else cnyInputs)
            }
            val controller = DarkInsightsController(gateway, fallbackMonth = YearMonth(2026, 11))
            controller.loadReport()
            controller.loadSuggestionInputs(dataVersion = 0)
            assertEquals(DarkSuggestionInputsRead.Ready(cnyInputs), controller.suggestionInputsForScope(0))
            assertEquals(darkInsightsCny, gateway.suggestionInputsRequests.single().second)

            controller.loadReport()
            assertNull(
                controller.suggestionInputsForScope(0),
                "the previous currency's rows are not served for the current scope",
            )
            controller.loadSuggestionInputs(dataVersion = 0, reuseLoaded = true)
            assertEquals(
                listOf(darkInsightsCny, darkInsightsUsd),
                gateway.suggestionInputsRequests.map { request -> request.second },
            )
            assertEquals(DarkSuggestionInputsRead.Ready(usdInputs), controller.suggestionInputsForScope(0))

            gateway.ledgerId = darkInsightsOtherLedgerId
            assertNull(controller.suggestionInputsForScope(0), "the previous ledger's rows are not served")
            controller.loadSuggestionInputs(dataVersion = 0, reuseLoaded = true)
            assertEquals(3, gateway.suggestionInputsRequests.size)
            assertEquals(DarkSuggestionInputsRead.Ready(usdInputs), controller.suggestionInputsForScope(0))

            gateway.currentGeneration = 5
            gateway.readGeneration = 5
            gateway.suggestionInputsHandler = { _, _ ->
                gateway.currentGeneration = 6
                DarkSuggestionInputsRead.Ready(usdInputs)
            }
            controller.loadSuggestionInputs(dataVersion = 0, reuseLoaded = false)
            val failed = assertIs<DarkSuggestionInputsRead.Failed>(controller.suggestionInputs)
            assertEquals(DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE, failed.message)
            assertEquals(
                failed,
                controller.suggestionInputsForScope(0),
                "a generation change lands as a retryable failure, never old data",
            )
            assertFalse(controller.suggestionInputsLoading)

            gateway.readGeneration = 6
            gateway.suggestionInputsHandler = { _, _ -> DarkSuggestionInputsRead.Ready(usdInputs) }
            controller.retrySuggestionInputs()
            assertEquals(1, controller.suggestionInputsReloadNonce)
            controller.loadSuggestionInputs(dataVersion = 0, reuseLoaded = true)
            assertEquals(DarkSuggestionInputsRead.Ready(usdInputs), controller.suggestionInputsForScope(0))
        }

    @Test
    fun suggestionInputsFailureIsRetryableAndCancellationIsRethrown() =
        runBlocking {
            val gateway = DarkInsightsFakeGateway()
            gateway.budgetResult =
                DarkBudgetReadState.Ready(
                    DarkBudgetProgress(
                        currency = darkInsightsCny,
                        netExpenseMinorUnits = 0L,
                        limitMinorUnits = 10_000L,
                        remainingMinorUnits = 10_000L,
                        overspentMinorUnits = 0L,
                    ),
                )
            val inputs = DarkSuggestionInputs(recurringItems = listOf(SuggestionRecurringItem(recurringId = "rec-retry")))
            var calls = 0
            gateway.suggestionInputsHandler = { _, _ ->
                calls += 1
                if (calls == 1) {
                    DarkSuggestionInputsRead.Failed("本地建议数据读取失败，请稍后再试")
                } else {
                    DarkSuggestionInputsRead.Ready(inputs)
                }
            }
            val controller = DarkInsightsController(gateway, fallbackMonth = YearMonth(2026, 3))
            controller.loadBudget()
            controller.loadSuggestionInputs(dataVersion = 0)
            val failed = assertIs<DarkSuggestionInputsRead.Failed>(controller.suggestionInputsForScope(0))
            assertEquals("本地建议数据读取失败，请稍后再试", failed.message)
            assertFalse(controller.suggestionInputsLoading)

            controller.retrySuggestionInputs()
            assertNull(controller.suggestionInputs)
            assertNull(controller.suggestionInputsForScope(0))
            controller.loadSuggestionInputs(dataVersion = 0, reuseLoaded = true)
            assertEquals(DarkSuggestionInputsRead.Ready(inputs), controller.suggestionInputsForScope(0))
            assertEquals(2, gateway.suggestionInputsRequests.size)

            gateway.suggestionInputsHandler = { _, _ -> throw CancellationException("cancel suggestion inputs") }
            controller.retrySuggestionInputs()
            assertFailsWith<CancellationException> { controller.loadSuggestionInputs(dataVersion = 0) }
            assertFalse(controller.suggestionInputsLoading)
        }

    @Test
    fun suggestionInputsLoadGateSkipsCollapsedDisabledAndUnpreparedScopes() =
        runBlocking {
            val month = YearMonth(2026, 3)
            assertTrue(darkSuggestionInputsLoadNeeded(expanded = true, suggestionsEnabled = true, month = month, currency = darkInsightsCny))
            assertFalse(darkSuggestionInputsLoadNeeded(expanded = false, suggestionsEnabled = true, month = month, currency = darkInsightsCny))
            assertFalse(darkSuggestionInputsLoadNeeded(expanded = true, suggestionsEnabled = false, month = month, currency = darkInsightsCny))
            assertFalse(darkSuggestionInputsLoadNeeded(expanded = true, suggestionsEnabled = true, month = null, currency = darkInsightsCny))
            assertFalse(darkSuggestionInputsLoadNeeded(expanded = true, suggestionsEnabled = true, month = month, currency = null))

            val gateway = DarkInsightsFakeGateway()
            val controller = DarkInsightsController(gateway, fallbackMonth = month)
            controller.loadSuggestionInputs(dataVersion = 0)
            assertTrue(gateway.suggestionInputsRequests.isEmpty(), "no report/budget currency means no read")
            assertNull(controller.suggestionInputs)
            assertFalse(controller.suggestionInputsLoading)
        }
}
