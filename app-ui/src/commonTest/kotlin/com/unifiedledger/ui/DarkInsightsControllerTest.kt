package com.unifiedledger.ui

import com.unifiedledger.application.P806Period
import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.ui.shell.DarkBudgetProgress
import com.unifiedledger.ui.shell.DarkInsightsController
import com.unifiedledger.ui.shell.DarkInsightsGateway
import com.unifiedledger.ui.shell.DarkInsightsReportResult
import com.unifiedledger.ui.shell.DarkInsightsTrendResult
import com.unifiedledger.ui.shell.darkInsightsReportDataFrom
import com.unifiedledger.ui.shell.darkInsightsTrendDataFrom
import com.unifiedledger.ui.shell.darkInsightsTrendMonths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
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
            gateway.budgetResult = budget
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
            val budgetGate = CompletableDeferred<DarkBudgetProgress?>()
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
                DarkBudgetProgress(
                    currency = darkInsightsCny,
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
}
