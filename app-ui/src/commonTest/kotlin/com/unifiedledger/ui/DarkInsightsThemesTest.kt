package com.unifiedledger.ui

import com.unifiedledger.application.P806Period
import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.application.P806ResolvedPeriod
import com.unifiedledger.application.P806Window
import com.unifiedledger.ui.shell.DARK_BUDGET_GENERATION_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DarkAssetCurrencyBlock
import com.unifiedledger.ui.shell.DarkBudgetProgress
import com.unifiedledger.ui.shell.DarkBudgetReadState
import com.unifiedledger.ui.shell.DarkInsightsAssetsData
import com.unifiedledger.ui.shell.DarkInsightsAssetsResult
import com.unifiedledger.ui.shell.DarkInsightsController
import com.unifiedledger.ui.shell.DarkInsightsReportData
import com.unifiedledger.ui.shell.DarkInsightsReportResult
import com.unifiedledger.ui.shell.DarkInsightsRequestedMonthEcho
import com.unifiedledger.ui.shell.DarkInsightsTrendResult
import com.unifiedledger.ui.shell.DashboardLayout
import com.unifiedledger.ui.shell.DashboardModule
import com.unifiedledger.ui.shell.DashboardModulePreference
import com.unifiedledger.ui.shell.DashboardTheme
import com.unifiedledger.ui.shell.darkInsightsBudgetMonthFor
import com.unifiedledger.ui.shell.darkInsightsReportDataFrom
import com.unifiedledger.ui.shell.darkInsightsTrendDataFrom
import com.unifiedledger.ui.shell.dashboardModuleSupportsPeriod
import com.unifiedledger.ui.shell.dashboardPeriodVisibleModules
import com.unifiedledger.ui.shell.dashboardThemeModules
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkInsightsThemesTest {
    private fun monthReportData(): DarkInsightsReportData = darkInsightsReportDataFrom(darkInsightsReportView(), P806Period(P806PeriodKind.MONTH))

    private fun yearReportData(): DarkInsightsReportData =
        darkInsightsReportDataFrom(
            darkInsightsReportView(
                period =
                    P806ResolvedPeriod(
                        window = P806Window(startEpochNanos = 1_000L, endEpochNanos = 2_000L),
                        startDate = LocalDate(2026, 1, 1),
                        endDateInclusive = LocalDate(2026, 12, 31),
                        dayCount = 365,
                    ),
            ),
            P806Period(P806PeriodKind.YEAR),
        )

    private fun budgetProgress(netExpense: Long = 3_000L): DarkBudgetProgress =
        DarkBudgetProgress(
            currency = darkInsightsCny,
            netExpenseMinorUnits = netExpense,
            limitMinorUnits = 5_000L,
            remainingMinorUnits = 2_000L,
            overspentMinorUnits = 0L,
        )

    private fun trendReady(): DarkInsightsTrendResult.Ready =
        DarkInsightsTrendResult.Ready(
            darkInsightsTrendDataFrom(
                listOf(
                    darkInsightsMonthlyActivity(
                        YearMonth(2026, 11),
                        listOf(darkInsightsMonthlyCurrency(darkInsightsCny, income = 5_000L, netExpense = 3_500L, count = 4)),
                    ),
                ),
            ),
        )

    private fun assetsData(snapshotAt: Instant = Instant.parse("2026-11-18T02:00:00Z")): DarkInsightsAssetsData =
        DarkInsightsAssetsData(
            currencyBlocks =
                listOf(
                    DarkAssetCurrencyBlock(
                        currency = darkInsightsCny,
                        assetMinorUnits = 500_000L,
                        liabilityMinorUnits = 200_000L,
                        netMinorUnits = 300_000L,
                    ),
                    DarkAssetCurrencyBlock(
                        currency = darkInsightsUsd,
                        assetMinorUnits = 100_000L,
                        liabilityMinorUnits = 20_000L,
                        netMinorUnits = 80_000L,
                    ),
                ),
            snapshotAt = snapshotAt,
        )

    @Test
    fun themeSelectorOffersExactlyTheFiveRequiredThemesInOrder() {
        assertEquals(listOf("总览", "消费", "收入", "资产", "预算"), DashboardTheme.selectorLabels)
        assertEquals(5, DashboardTheme.entries.size)
        assertEquals(DashboardTheme.OVERVIEW, DashboardTheme.default)
        assertEquals(listOf(DashboardModule.SUMMARY, DashboardModule.TREND), dashboardThemeModules(DashboardTheme.OVERVIEW))
        assertEquals(listOf(DashboardModule.CATEGORY), dashboardThemeModules(DashboardTheme.EXPENSE))
        assertEquals(listOf(DashboardModule.CATEGORY), dashboardThemeModules(DashboardTheme.INCOME))
        assertTrue(dashboardThemeModules(DashboardTheme.ASSETS).isEmpty())
        assertEquals(listOf(DashboardModule.BUDGET), dashboardThemeModules(DashboardTheme.BUDGET))
    }

    @Test
    fun budgetThemeForcesNaturalMonthAndNeverUsesFullYearTotalsAgainstMonthlyLimit() =
        runBlocking {
            val fallback = YearMonth(2026, 12)
            val gateway = DarkInsightsFakeGateway()
            val yearData = yearReportData()
            gateway.reportHandler = { DarkInsightsReportResult.Ready(yearData) }
            val budgetState = DarkBudgetReadState.Ready(budgetProgress())
            gateway.budgetResult = budgetState
            val controller = DarkInsightsController(gateway, fallbackMonth = fallback)

            controller.selectKind(P806PeriodKind.YEAR)
            controller.loadReport()
            assertEquals(P806PeriodKind.YEAR, controller.reportData?.periodKind)
            assertNull(controller.budgetMonth)
            assertNull(darkInsightsBudgetMonthFor(P806PeriodKind.YEAR, selectedMonth = null, reportData = yearData, fallbackMonth = fallback))
            controller.loadBudget()
            assertTrue(gateway.budgetMonths.isEmpty())
            assertNull(controller.budgetProgress)

            controller.selectTheme(DashboardTheme.BUDGET)
            assertEquals(DashboardTheme.BUDGET, controller.selectedTheme)
            assertEquals(P806PeriodKind.MONTH, controller.selectedKind)
            assertEquals(fallback, controller.budgetMonth)
            assertEquals(fallback, controller.resolvedMonth)
            assertEquals(fallback, darkInsightsBudgetMonthFor(P806PeriodKind.MONTH, selectedMonth = null, reportData = yearData, fallbackMonth = fallback))

            // The budget theme refuses a year selection even if asked directly.
            controller.selectKind(P806PeriodKind.YEAR)
            assertEquals(P806PeriodKind.MONTH, controller.selectedKind)
            assertEquals(P806Period(P806PeriodKind.MONTH, month = null), controller.period)

            controller.loadVisibleData(dataVersion = 0)
            assertEquals(listOf(fallback), gateway.budgetMonths)
            assertEquals(budgetState, controller.budgetState)
            assertEquals(5_000L, controller.budgetProgress?.limitMinorUnits)
            assertEquals(1, gateway.reportPeriods.size)
            assertEquals(P806Period(P806PeriodKind.YEAR), gateway.reportPeriods.single())

            // Returning to Overview restores that theme's own year selection.
            controller.selectTheme(DashboardTheme.OVERVIEW)
            assertEquals(P806PeriodKind.YEAR, controller.selectedKind)
            assertNull(controller.resolvedMonth)
        }

    @Test
    fun yearModeKeepsMonthlyOnlyModulesOutOfRenderAndShowsPeriodHint() {
        assertFalse(dashboardModuleSupportsPeriod(DashboardModule.TREND, P806PeriodKind.YEAR))
        assertFalse(dashboardModuleSupportsPeriod(DashboardModule.BUDGET, P806PeriodKind.YEAR))
        assertTrue(dashboardModuleSupportsPeriod(DashboardModule.SUMMARY, P806PeriodKind.YEAR))
        assertTrue(dashboardModuleSupportsPeriod(DashboardModule.CATEGORY, P806PeriodKind.YEAR))
        assertEquals(
            listOf(DashboardModule.SUMMARY),
            dashboardPeriodVisibleModules(listOf(DashboardModule.SUMMARY, DashboardModule.TREND), P806PeriodKind.YEAR),
        )

        val fallback = YearMonth(2026, 12)
        val trendOnly =
            DarkInsightsController(
                DarkInsightsFakeGateway(),
                fallbackMonth = fallback,
                initialLayout = DashboardLayout.defaults().setVisible(DashboardModule.SUMMARY, false),
            )
        assertEquals(listOf(DashboardModule.TREND), trendOnly.visibleModules)
        assertEquals(listOf(DashboardModule.TREND), trendOnly.periodVisibleModules)
        assertFalse(trendOnly.periodHintNeeded)
        assertTrue(trendOnly.trendReadNeeded)

        trendOnly.selectKind(P806PeriodKind.YEAR)
        assertEquals(listOf(DashboardModule.TREND), trendOnly.visibleModules)
        assertTrue(trendOnly.periodVisibleModules.isEmpty())
        assertTrue(trendOnly.periodHintNeeded)
        assertFalse(trendOnly.trendReadNeeded)

        trendOnly.selectKind(P806PeriodKind.MONTH)
        assertFalse(trendOnly.periodHintNeeded)
        assertEquals(listOf(DashboardModule.TREND), trendOnly.periodVisibleModules)
        assertTrue(trendOnly.trendReadNeeded)

        val withSummary = DarkInsightsController(DarkInsightsFakeGateway(), fallbackMonth = fallback)
        withSummary.selectKind(P806PeriodKind.YEAR)
        assertEquals(listOf(DashboardModule.SUMMARY), withSummary.periodVisibleModules)
        assertFalse(withSummary.periodHintNeeded)
        assertTrue(withSummary.reportReadNeeded)
        withSummary.selectTheme(DashboardTheme.EXPENSE)
        assertEquals(listOf(DashboardModule.CATEGORY), withSummary.periodVisibleModules)
        assertFalse(withSummary.periodHintNeeded)
        assertTrue(withSummary.reportReadNeeded)

        val allHidden =
            DarkInsightsController(
                DarkInsightsFakeGateway(),
                fallbackMonth = fallback,
                initialLayout =
                    DashboardLayout.reconcile(
                        DashboardModule.entries.map { module -> DashboardModulePreference(module.key, visible = false) },
                    ),
            )
        assertTrue(allHidden.visibleModules.isEmpty())
        assertFalse(allHidden.periodHintNeeded)
    }

    @Test
    fun themeSwitchReusesLoadedIdenticalQueriesAndRefreshesOnDataVersion() =
        runBlocking {
            val fallback = YearMonth(2026, 11)
            val gateway = DarkInsightsFakeGateway()
            val readyReport = monthReportData()
            gateway.reportHandler = { DarkInsightsReportResult.Ready(readyReport) }
            gateway.trendResult = trendReady()
            gateway.budgetResult = DarkBudgetReadState.Ready(budgetProgress())
            gateway.assetsResult = DarkInsightsAssetsResult.Ready(assetsData())
            val controller = DarkInsightsController(gateway, fallbackMonth = fallback)

            controller.loadVisibleData(dataVersion = 0)
            assertEquals(1, gateway.reportPeriods.size)
            assertEquals(1, gateway.trendMonthsCalls.size)
            assertTrue(gateway.budgetMonths.isEmpty())
            assertEquals(0, gateway.assetsCallCount)

            controller.selectTheme(DashboardTheme.EXPENSE)
            controller.loadVisibleData(dataVersion = 0)
            controller.selectTheme(DashboardTheme.INCOME)
            controller.loadVisibleData(dataVersion = 0)
            assertEquals(1, gateway.reportPeriods.size)
            assertEquals(1, gateway.trendMonthsCalls.size)
            assertTrue(gateway.budgetMonths.isEmpty())
            assertEquals(0, gateway.assetsCallCount)
            assertIs<DarkInsightsReportResult.Ready>(controller.reportResult)

            controller.selectTheme(DashboardTheme.ASSETS)
            controller.loadVisibleData(dataVersion = 0)
            assertEquals(1, gateway.assetsCallCount)
            assertEquals(1, gateway.reportPeriods.size)
            assertEquals(1, gateway.trendMonthsCalls.size)
            assertTrue(gateway.budgetMonths.isEmpty())
            assertIs<DarkInsightsAssetsResult.Ready>(controller.assetsResult)

            controller.selectTheme(DashboardTheme.OVERVIEW)
            controller.loadVisibleData(dataVersion = 0)
            assertEquals(1, gateway.reportPeriods.size)
            assertEquals(1, gateway.trendMonthsCalls.size)
            assertEquals(1, gateway.assetsCallCount)

            controller.updateLayout(controller.layout.setVisible(DashboardModule.TREND, false))
            assertFalse(controller.trendReadNeeded)
            controller.loadVisibleData(dataVersion = 0)
            assertEquals(1, gateway.trendMonthsCalls.size)
            controller.updateLayout(controller.layout.setVisible(DashboardModule.TREND, true))
            assertTrue(controller.trendReadNeeded)
            controller.loadVisibleData(dataVersion = 0)
            assertEquals(1, gateway.trendMonthsCalls.size)

            controller.selectTheme(DashboardTheme.BUDGET)
            controller.loadVisibleData(dataVersion = 0)
            assertEquals(listOf(fallback), gateway.budgetMonths)
            controller.selectTheme(DashboardTheme.OVERVIEW)
            controller.selectTheme(DashboardTheme.BUDGET)
            controller.loadVisibleData(dataVersion = 0)
            assertEquals(1, gateway.budgetMonths.size)

            // A new data version invalidates identical-query reuse for the visible modules only.
            controller.loadVisibleData(dataVersion = 1)
            assertEquals(2, gateway.budgetMonths.size)
            controller.selectTheme(DashboardTheme.OVERVIEW)
            controller.loadVisibleData(dataVersion = 1)
            assertEquals(2, gateway.reportPeriods.size)
            assertEquals(2, gateway.trendMonthsCalls.size)
            controller.selectTheme(DashboardTheme.ASSETS)
            controller.loadVisibleData(dataVersion = 1)
            assertEquals(2, gateway.assetsCallCount)
            assertEquals(2, gateway.reportPeriods.size)
        }

    @Test
    fun hiddenModulesNeverTriggerModuleExclusiveReads() =
        runBlocking {
            val fallback = YearMonth(2026, 11)
            val allHidden =
                DashboardLayout.reconcile(
                    DashboardModule.entries.map { module -> DashboardModulePreference(module.key, visible = false) },
                )
            val hiddenGateway = DarkInsightsFakeGateway()
            hiddenGateway.reportHandler = { DarkInsightsReportResult.Ready(monthReportData()) }
            hiddenGateway.trendResult = trendReady()
            hiddenGateway.budgetResult = DarkBudgetReadState.Ready(budgetProgress())
            hiddenGateway.assetsResult = DarkInsightsAssetsResult.Ready(assetsData())
            val hiddenController = DarkInsightsController(hiddenGateway, fallbackMonth = fallback, initialLayout = allHidden)
            for (theme in listOf(DashboardTheme.OVERVIEW, DashboardTheme.EXPENSE, DashboardTheme.INCOME, DashboardTheme.BUDGET)) {
                hiddenController.selectTheme(theme)
                assertFalse(hiddenController.reportReadNeeded)
                assertFalse(hiddenController.trendReadNeeded)
                assertFalse(hiddenController.budgetReadNeeded)
                hiddenController.loadVisibleData(dataVersion = 0)
            }
            assertTrue(hiddenGateway.reportPeriods.isEmpty())
            assertTrue(hiddenGateway.trendMonthsCalls.isEmpty())
            assertTrue(hiddenGateway.budgetMonths.isEmpty())
            assertEquals(0, hiddenGateway.assetsCallCount)
            assertTrue(hiddenController.reportResult == null)
            assertNull(hiddenController.trendResult)
            assertEquals(0, hiddenGateway.assetsCallCount)

            // Summary hidden: only the trend read runs; no shared report read.
            val trendGateway = DarkInsightsFakeGateway()
            trendGateway.reportHandler = { DarkInsightsReportResult.Ready(monthReportData()) }
            trendGateway.trendResult = trendReady()
            val trendOnly =
                DarkInsightsController(
                    trendGateway,
                    fallbackMonth = fallback,
                    initialLayout = DashboardLayout.defaults().setVisible(DashboardModule.SUMMARY, false),
                )
            assertTrue(trendOnly.trendReadNeeded)
            assertFalse(trendOnly.reportReadNeeded)
            trendOnly.loadVisibleData(dataVersion = 0)
            assertTrue(trendGateway.reportPeriods.isEmpty())
            assertEquals(1, trendGateway.trendMonthsCalls.size)
            assertTrue(trendGateway.budgetMonths.isEmpty())

            // Trend hidden: only the shared report read serves the visible summary.
            val summaryGateway = DarkInsightsFakeGateway()
            summaryGateway.reportHandler = { DarkInsightsReportResult.Ready(monthReportData()) }
            summaryGateway.trendResult = trendReady()
            val summaryOnly =
                DarkInsightsController(
                    summaryGateway,
                    fallbackMonth = fallback,
                    initialLayout = DashboardLayout.defaults().setVisible(DashboardModule.TREND, false),
                )
            assertTrue(summaryOnly.reportReadNeeded)
            assertFalse(summaryOnly.trendReadNeeded)
            summaryOnly.loadVisibleData(dataVersion = 0)
            assertEquals(1, summaryGateway.reportPeriods.size)
            assertTrue(summaryGateway.trendMonthsCalls.isEmpty())

            // Budget hidden in the budget theme: no monthly budget read.
            val budgetGateway = DarkInsightsFakeGateway()
            budgetGateway.budgetResult = DarkBudgetReadState.Ready(budgetProgress())
            val budgetHidden =
                DarkInsightsController(
                    budgetGateway,
                    fallbackMonth = fallback,
                    initialLayout = DashboardLayout.defaults().setVisible(DashboardModule.BUDGET, false),
                )
            budgetHidden.selectTheme(DashboardTheme.BUDGET)
            assertFalse(budgetHidden.budgetReadNeeded)
            budgetHidden.loadVisibleData(dataVersion = 0)
            assertTrue(budgetGateway.budgetMonths.isEmpty())
            assertTrue(budgetGateway.reportPeriods.isEmpty())
            assertTrue(budgetGateway.trendMonthsCalls.isEmpty())

            // Category hidden in expense/income themes: no shared report read either.
            val categoryGateway = DarkInsightsFakeGateway()
            categoryGateway.reportHandler = { DarkInsightsReportResult.Ready(monthReportData()) }
            val categoryHidden =
                DarkInsightsController(
                    categoryGateway,
                    fallbackMonth = fallback,
                    initialLayout = DashboardLayout.defaults().setVisible(DashboardModule.CATEGORY, false),
                )
            categoryHidden.selectTheme(DashboardTheme.EXPENSE)
            assertFalse(categoryHidden.reportReadNeeded)
            categoryHidden.loadVisibleData(dataVersion = 0)
            categoryHidden.selectTheme(DashboardTheme.INCOME)
            categoryHidden.loadVisibleData(dataVersion = 0)
            assertTrue(categoryGateway.reportPeriods.isEmpty())

            // Visible modules follow the saved layout order.
            val reordered =
                DarkInsightsController(
                    DarkInsightsFakeGateway(),
                    initialLayout = DashboardLayout.defaults().moveUp(DashboardModule.TREND),
                )
            assertEquals(listOf(DashboardModule.TREND, DashboardModule.SUMMARY), reordered.visibleModules)
        }

    @Test
    fun staleAssetsResponsesAreRejectedOnThemeSwitchGenerationChangeAndLedgerSwitch() =
        runBlocking {
            val fallback = YearMonth(2026, 11)
            val firstStarted = CompletableDeferred<Unit>()
            val firstGate = CompletableDeferred<DarkInsightsAssetsResult>()
            val secondStarted = CompletableDeferred<Unit>()
            val secondGate = CompletableDeferred<DarkInsightsAssetsResult>()
            var calls = 0
            val gateway = DarkInsightsFakeGateway()
            gateway.assetsHandler = {
                calls += 1
                if (calls == 1) {
                    firstStarted.complete(Unit)
                    firstGate.await()
                } else {
                    secondStarted.complete(Unit)
                    secondGate.await()
                }
            }
            val controller = DarkInsightsController(gateway, fallbackMonth = fallback)
            controller.selectTheme(DashboardTheme.ASSETS)
            val firstJob = async { controller.loadAssets(dataVersion = 0) }
            firstStarted.await()
            controller.selectTheme(DashboardTheme.OVERVIEW)
            assertFalse(controller.assetsLoading)
            firstGate.complete(DarkInsightsAssetsResult.Ready(assetsData()))
            firstJob.await()
            assertNull(controller.assetsResult)
            assertFalse(controller.assetsLoading)

            controller.selectTheme(DashboardTheme.ASSETS)
            val secondJob = async { controller.loadAssets(dataVersion = 0) }
            secondStarted.await()
            val fresh = DarkInsightsAssetsResult.Ready(assetsData(Instant.parse("2026-11-18T03:00:00Z")))
            secondGate.complete(fresh)
            secondJob.await()
            assertEquals(fresh, controller.assetsResult)
            assertFalse(controller.assetsLoading)

            val generationGateway = DarkInsightsFakeGateway()
            generationGateway.assetsReadGeneration = 5
            generationGateway.currentGeneration = 5
            generationGateway.assetsHandler = {
                generationGateway.currentGeneration = 6
                DarkInsightsAssetsResult.Ready(assetsData())
            }
            val generationController = DarkInsightsController(generationGateway, fallbackMonth = fallback)
            generationController.loadAssets(dataVersion = 0)
            assertEquals(
                DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE,
                assertIs<DarkInsightsAssetsResult.Failed>(generationController.assetsResult).message,
            )
            assertFalse(generationController.assetsLoading)

            val ledgerGate = CompletableDeferred<DarkInsightsAssetsResult>()
            val ledgerStarted = CompletableDeferred<Unit>()
            val ledgerGateway = DarkInsightsFakeGateway()
            ledgerGateway.ledgerId = darkInsightsLedgerId
            ledgerGateway.assetsHandler = {
                ledgerStarted.complete(Unit)
                ledgerGate.await()
            }
            val ledgerController = DarkInsightsController(ledgerGateway, fallbackMonth = fallback)
            val ledgerJob = async { ledgerController.loadAssets(dataVersion = 0) }
            ledgerStarted.await()
            ledgerGateway.ledgerId = darkInsightsOtherLedgerId
            ledgerGate.complete(DarkInsightsAssetsResult.Ready(assetsData()))
            ledgerJob.await()
            assertEquals(
                DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE,
                assertIs<DarkInsightsAssetsResult.Failed>(ledgerController.assetsResult).message,
            )
            assertFalse(ledgerController.assetsLoading)
        }

    @Test
    fun emptyStateAndSingleModuleFailureStayIndependent() =
        runBlocking {
            val fallback = YearMonth(2026, 11)
            val failedGateway = DarkInsightsFakeGateway()
            failedGateway.reportHandler = { DarkInsightsReportResult.Failed("报表失败") }
            failedGateway.trendResult = trendReady()
            val failedController = DarkInsightsController(failedGateway, fallbackMonth = fallback)
            failedController.loadVisibleData(dataVersion = 0)
            assertEquals("报表失败", assertIs<DarkInsightsReportResult.Failed>(failedController.reportResult).message)
            assertIs<DarkInsightsTrendResult.Ready>(failedController.trendResult)
            assertEquals(1, failedGateway.reportPeriods.size)
            assertEquals(1, failedGateway.trendMonthsCalls.size)
            assertFalse(failedController.reportLoading)
            assertFalse(failedController.trendLoading)

            val emptyGateway = DarkInsightsFakeGateway()
            val noPeriodData =
                darkInsightsReportDataFrom(
                    darkInsightsReportView(period = null, currencies = emptyList(), transactionCount = 0, span = null),
                    P806Period(P806PeriodKind.MONTH),
                )
            emptyGateway.reportHandler = { DarkInsightsReportResult.Empty(noPeriodData) }
            emptyGateway.trendResult = trendReady()
            val emptyController = DarkInsightsController(emptyGateway, fallbackMonth = fallback)
            emptyController.loadVisibleData(dataVersion = 0)
            assertIs<DarkInsightsReportResult.Empty>(emptyController.reportResult)
            assertTrue(emptyController.reportData?.isEmpty == true)
            assertEquals(fallback, emptyController.resolvedMonth)
            assertTrue(emptyController.trendResult is DarkInsightsTrendResult.Ready)
        }

    @Test
    fun requestedMonthEchoGuardPreservesRememberedYearModeWhenReturningFromBudget() =
        runBlocking {
            val fallback = YearMonth(2026, 12)
            val gateway = DarkInsightsFakeGateway()
            val controller =
                DarkInsightsController(
                    gateway,
                    fallbackMonth = fallback,
                    initialSelectedMonth = YearMonth(2026, 10),
                )
            val echo = DarkInsightsRequestedMonthEcho()
            echo.onReported(controller.selectedMonth)
            assertNull(echo.consumeExternal(controller.selectedMonth))

            controller.selectKind(P806PeriodKind.YEAR)
            assertEquals(P806PeriodKind.YEAR, controller.selectedKind)
            assertEquals(2026, controller.selectedYear)

            controller.selectTheme(DashboardTheme.BUDGET)
            controller.stepPeriod(-1)
            assertEquals(P806PeriodKind.MONTH, controller.selectedKind)
            assertEquals(YearMonth(2026, 9), controller.selectedMonth)
            echo.onReported(controller.selectedMonth)
            assertNull(echo.consumeExternal(controller.selectedMonth))

            // Returning to Overview restores (YEAR, 2026-10, 2026); the screen reports that month,
            // and the parent echo of it must not force MONTH mode back.
            controller.selectTheme(DashboardTheme.OVERVIEW)
            assertEquals(P806PeriodKind.YEAR, controller.selectedKind)
            assertEquals(YearMonth(2026, 10), controller.selectedMonth)
            assertEquals(2026, controller.selectedYear)
            echo.onReported(controller.selectedMonth)
            echo.consumeExternal(controller.selectedMonth)?.let(controller::restoreSelectedMonth)
            assertEquals(P806PeriodKind.YEAR, controller.selectedKind)
            assertEquals(YearMonth(2026, 10), controller.selectedMonth)
            assertEquals(2026, controller.selectedYear)

            // A genuine external request for another month still restores month mode.
            val external = YearMonth(2026, 8)
            echo.consumeExternal(external)?.let(controller::restoreSelectedMonth)
            assertEquals(P806PeriodKind.MONTH, controller.selectedKind)
            assertEquals(external, controller.selectedMonth)
        }

    @Test
    fun stepperStaysAvailableInBudgetAndWithSummaryHiddenButNotInAssets() =
        runBlocking {
            val fallback = YearMonth(2026, 11)

            // Budget theme before any report lands: reportData stays null while resolvedMonth resolves.
            val budgetGateway = DarkInsightsFakeGateway()
            budgetGateway.budgetResult = DarkBudgetReadState.Ready(budgetProgress())
            val budgetController = DarkInsightsController(budgetGateway, fallbackMonth = fallback)
            budgetController.selectTheme(DashboardTheme.BUDGET)
            assertNull(budgetController.selectedMonth)
            assertNull(budgetController.reportData)
            assertTrue(budgetController.stepperAvailable)
            budgetController.stepPeriod(-1)
            assertEquals(YearMonth(2026, 10), budgetController.selectedMonth)
            assertEquals(YearMonth(2026, 10), budgetController.resolvedMonth)
            budgetController.loadVisibleData(dataVersion = 0)
            assertEquals(listOf(YearMonth(2026, 10)), budgetGateway.budgetMonths)
            assertTrue(budgetGateway.reportPeriods.isEmpty())

            // Summary hidden in Overview: only Trend is visible, the report stays unloaded, and the
            // stepper still steps from the resolved fallback month.
            val trendGateway = DarkInsightsFakeGateway()
            trendGateway.trendResult = trendReady()
            val trendOnly =
                DarkInsightsController(
                    trendGateway,
                    fallbackMonth = fallback,
                    initialLayout = DashboardLayout.defaults().setVisible(DashboardModule.SUMMARY, false),
                )
            assertNull(trendOnly.selectedMonth)
            assertNull(trendOnly.reportData)
            assertTrue(trendOnly.stepperAvailable)
            trendOnly.stepPeriod(1)
            assertEquals(YearMonth(2026, 12), trendOnly.selectedMonth)
            assertEquals(YearMonth(2026, 12), trendOnly.resolvedMonth)
            trendOnly.loadVisibleData(dataVersion = 0)
            assertTrue(trendGateway.reportPeriods.isEmpty())
            assertEquals(1, trendGateway.trendMonthsCalls.size)

            // Year mode with Summary hidden resolves the year from the fallback and steps.
            val yearController =
                DarkInsightsController(
                    DarkInsightsFakeGateway(),
                    fallbackMonth = fallback,
                    initialLayout = DashboardLayout.defaults().setVisible(DashboardModule.SUMMARY, false),
                )
            yearController.selectKind(P806PeriodKind.YEAR)
            assertNull(yearController.selectedYear)
            assertNull(yearController.reportData)
            assertEquals(2026, yearController.resolvedYear)
            assertTrue(yearController.stepperAvailable)
            yearController.stepPeriod(1)
            assertEquals(2027, yearController.selectedYear)
            assertTrue(yearController.stepperAvailable)

            // Year mode with Summary hidden and Category visible still resolves the loaded report year.
            val categoryGateway = DarkInsightsFakeGateway()
            categoryGateway.reportHandler = { DarkInsightsReportResult.Ready(yearReportData()) }
            val categoryController =
                DarkInsightsController(
                    categoryGateway,
                    fallbackMonth = fallback,
                    initialLayout = DashboardLayout.defaults().setVisible(DashboardModule.SUMMARY, false),
                )
            categoryController.selectTheme(DashboardTheme.EXPENSE)
            categoryController.selectKind(P806PeriodKind.YEAR)
            categoryController.loadVisibleData(dataVersion = 0)
            assertEquals(1, categoryGateway.reportPeriods.size)
            assertTrue(categoryGateway.trendMonthsCalls.isEmpty())
            assertNull(categoryController.selectedYear)
            assertEquals(2026, categoryController.resolvedYear)
            assertTrue(categoryController.stepperAvailable)
            categoryController.stepPeriod(-1)
            assertEquals(2025, categoryController.selectedYear)

            // Assets is a current-only snapshot: hidden and inert.
            val assetsGateway = DarkInsightsFakeGateway()
            assetsGateway.assetsResult = DarkInsightsAssetsResult.Ready(assetsData())
            val assetsController = DarkInsightsController(assetsGateway, fallbackMonth = fallback)
            assetsController.selectTheme(DashboardTheme.ASSETS)
            assertFalse(assetsController.stepperAvailable)
            val reloadNonceBefore = assetsController.reloadNonce
            assetsController.stepPeriod(1)
            assetsController.selectKind(P806PeriodKind.YEAR)
            assetsController.selectKind(P806PeriodKind.MONTH)
            assertEquals(P806PeriodKind.MONTH, assetsController.selectedKind)
            assertNull(assetsController.selectedMonth)
            assertEquals(reloadNonceBefore, assetsController.reloadNonce)
            assertFalse(assetsController.reportLoading)
            assertNull(assetsController.reportResult)
            assetsController.loadVisibleData(dataVersion = 0)
            assertTrue(assetsGateway.reportPeriods.isEmpty())
            assertTrue(assetsGateway.trendMonthsCalls.isEmpty())
            assertTrue(assetsGateway.budgetMonths.isEmpty())
            assertEquals(1, assetsGateway.assetsCallCount)
            assertTrue(assetsController.assetsResult is DarkInsightsAssetsResult.Ready)
        }

    @Test
    fun failedAndUnavailableReadsAreNotCachedByReuseLoaded() =
        runBlocking {
            val fallback = YearMonth(2026, 11)
            val readyReport = monthReportData()

            val reportGateway = DarkInsightsFakeGateway()
            var reportCalls = 0
            reportGateway.reportHandler = {
                reportCalls += 1
                when (reportCalls) {
                    1 -> DarkInsightsReportResult.Failed("报表失败")
                    2 -> DarkInsightsReportResult.Unavailable
                    else -> DarkInsightsReportResult.Ready(readyReport)
                }
            }
            val reportController = DarkInsightsController(reportGateway, fallbackMonth = fallback)
            reportController.loadReport(dataVersion = 0, reuseLoaded = true)
            assertEquals("报表失败", assertIs<DarkInsightsReportResult.Failed>(reportController.reportResult).message)
            reportController.loadReport(dataVersion = 0, reuseLoaded = true)
            assertEquals(DarkInsightsReportResult.Unavailable, reportController.reportResult)
            reportController.loadReport(dataVersion = 0, reuseLoaded = true)
            assertIs<DarkInsightsReportResult.Ready>(reportController.reportResult)
            reportController.loadReport(dataVersion = 0, reuseLoaded = true)
            assertEquals(3, reportGateway.reportPeriods.size)

            val emptyGateway = DarkInsightsFakeGateway()
            emptyGateway.reportHandler = { DarkInsightsReportResult.Empty(readyReport) }
            val emptyController = DarkInsightsController(emptyGateway, fallbackMonth = fallback)
            emptyController.loadReport(dataVersion = 0, reuseLoaded = true)
            emptyController.loadReport(dataVersion = 0, reuseLoaded = true)
            assertIs<DarkInsightsReportResult.Empty>(emptyController.reportResult)
            assertEquals(1, emptyGateway.reportPeriods.size)

            val trendGateway = DarkInsightsFakeGateway()
            var trendCalls = 0
            trendGateway.trendHandler = {
                trendCalls += 1
                when (trendCalls) {
                    1 -> DarkInsightsTrendResult.Failed("趋势失败")
                    2 -> DarkInsightsTrendResult.Unavailable
                    else -> trendReady()
                }
            }
            val trendController = DarkInsightsController(trendGateway, fallbackMonth = fallback)
            trendController.loadTrend(dataVersion = 0, reuseLoaded = true)
            assertEquals("趋势失败", assertIs<DarkInsightsTrendResult.Failed>(trendController.trendResult).message)
            trendController.loadTrend(dataVersion = 0, reuseLoaded = true)
            assertEquals(DarkInsightsTrendResult.Unavailable, trendController.trendResult)
            trendController.loadTrend(dataVersion = 0, reuseLoaded = true)
            assertIs<DarkInsightsTrendResult.Ready>(trendController.trendResult)
            trendController.loadTrend(dataVersion = 0, reuseLoaded = true)
            assertEquals(3, trendGateway.trendMonthsCalls.size)

            val budgetGateway = DarkInsightsFakeGateway()
            var budgetCalls = 0
            val budgetReady = DarkBudgetReadState.Ready(budgetProgress())
            budgetGateway.budgetHandler = {
                budgetCalls += 1
                if (budgetCalls == 1) DarkBudgetReadState.Failed("预算失败") else budgetReady
            }
            val budgetController = DarkInsightsController(budgetGateway, fallbackMonth = fallback)
            budgetController.loadBudget(dataVersion = 0, reuseLoaded = true)
            assertEquals("预算失败", assertIs<DarkBudgetReadState.Failed>(budgetController.budgetState).reason)
            budgetController.loadBudget(dataVersion = 0, reuseLoaded = true)
            assertEquals(budgetReady, budgetController.budgetState)
            budgetController.loadBudget(dataVersion = 0, reuseLoaded = true)
            assertEquals(budgetReady, budgetController.budgetState)
            assertEquals(2, budgetGateway.budgetMonths.size)

            val unsetGateway = DarkInsightsFakeGateway()
            unsetGateway.budgetResult = DarkBudgetReadState.Unset
            val unsetController = DarkInsightsController(unsetGateway, fallbackMonth = fallback)
            unsetController.loadBudget(dataVersion = 0, reuseLoaded = true)
            unsetController.loadBudget(dataVersion = 0, reuseLoaded = true)
            assertEquals(DarkBudgetReadState.Unset, unsetController.budgetState)
            assertEquals(1, unsetGateway.budgetMonths.size)

            val assetsGateway = DarkInsightsFakeGateway()
            var assetsCalls = 0
            assetsGateway.assetsHandler = {
                assetsCalls += 1
                if (assetsCalls == 1) {
                    DarkInsightsAssetsResult.Failed("资产失败")
                } else {
                    DarkInsightsAssetsResult.Ready(assetsData())
                }
            }
            val assetsController = DarkInsightsController(assetsGateway, fallbackMonth = fallback)
            assetsController.selectTheme(DashboardTheme.ASSETS)
            assetsController.loadAssets(dataVersion = 0, reuseLoaded = true)
            assertEquals("资产失败", assertIs<DarkInsightsAssetsResult.Failed>(assetsController.assetsResult).message)
            assetsController.loadAssets(dataVersion = 0, reuseLoaded = true)
            assertIs<DarkInsightsAssetsResult.Ready>(assetsController.assetsResult)
            assetsController.loadAssets(dataVersion = 0, reuseLoaded = true)
            assertEquals(2, assetsGateway.assetsCallCount)
        }

    @Test
    fun reuseKeysInvalidateOnLedgerAndRuntimeGenerationChangeForReportTrendAndBudget() =
        runBlocking {
            val fallback = YearMonth(2026, 11)
            val gateway = DarkInsightsFakeGateway()
            gateway.ledgerId = darkInsightsLedgerId
            gateway.currentGeneration = 1
            gateway.reportHandler = { DarkInsightsReportResult.Ready(monthReportData()) }
            gateway.trendResult = trendReady()
            gateway.budgetResult = DarkBudgetReadState.Ready(budgetProgress())
            val controller = DarkInsightsController(gateway, fallbackMonth = fallback)
            val loadAll: suspend () -> Unit = {
                controller.loadReport(dataVersion = 0, reuseLoaded = true)
                controller.loadTrend(dataVersion = 0, reuseLoaded = true)
                controller.loadBudget(dataVersion = 0, reuseLoaded = true)
            }

            loadAll()
            assertEquals(1, gateway.reportPeriods.size)
            assertEquals(1, gateway.trendMonthsCalls.size)
            assertEquals(1, gateway.budgetMonths.size)

            loadAll()
            assertEquals(1, gateway.reportPeriods.size)
            assertEquals(1, gateway.trendMonthsCalls.size)
            assertEquals(1, gateway.budgetMonths.size)

            gateway.currentGeneration = 2
            loadAll()
            assertEquals(2, gateway.reportPeriods.size)
            assertEquals(2, gateway.trendMonthsCalls.size)
            assertEquals(2, gateway.budgetMonths.size)

            gateway.ledgerId = darkInsightsOtherLedgerId
            loadAll()
            assertEquals(3, gateway.reportPeriods.size)
            assertEquals(3, gateway.trendMonthsCalls.size)
            assertEquals(3, gateway.budgetMonths.size)
        }

    @Test
    fun ledgerSwitchDuringReadIsRejectedForReportTrendAndBudget() =
        runBlocking {
            val fallback = YearMonth(2026, 11)

            val reportStarted = CompletableDeferred<Unit>()
            val reportGate = CompletableDeferred<Unit>()
            val reportGateway = DarkInsightsFakeGateway()
            reportGateway.ledgerId = darkInsightsLedgerId
            reportGateway.reportHandler = {
                reportStarted.complete(Unit)
                reportGate.await()
                DarkInsightsReportResult.Ready(monthReportData())
            }
            val reportController = DarkInsightsController(reportGateway, fallbackMonth = fallback)
            val reportJob = async { reportController.loadReport(dataVersion = 0, reuseLoaded = true) }
            reportStarted.await()
            reportGateway.ledgerId = darkInsightsOtherLedgerId
            reportGate.complete(Unit)
            reportJob.await()
            assertEquals(
                DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE,
                assertIs<DarkInsightsReportResult.Failed>(reportController.reportResult).message,
            )
            assertFalse(reportController.reportLoading)
            reportGateway.reportHandler = { DarkInsightsReportResult.Ready(monthReportData()) }
            reportController.loadReport(dataVersion = 0, reuseLoaded = true)
            assertIs<DarkInsightsReportResult.Ready>(reportController.reportResult)
            assertEquals(2, reportGateway.reportPeriods.size)

            val trendStarted = CompletableDeferred<Unit>()
            val trendGate = CompletableDeferred<Unit>()
            val trendGateway = DarkInsightsFakeGateway()
            trendGateway.ledgerId = darkInsightsLedgerId
            trendGateway.trendHandler = {
                trendStarted.complete(Unit)
                trendGate.await()
                trendReady()
            }
            val trendController = DarkInsightsController(trendGateway, fallbackMonth = fallback)
            val trendJob = async { trendController.loadTrend(dataVersion = 0, reuseLoaded = true) }
            trendStarted.await()
            trendGateway.ledgerId = darkInsightsOtherLedgerId
            trendGate.complete(Unit)
            trendJob.await()
            assertEquals(
                DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE,
                assertIs<DarkInsightsTrendResult.Failed>(trendController.trendResult).message,
            )
            assertFalse(trendController.trendLoading)
            trendGateway.trendHandler = { trendReady() }
            trendController.loadTrend(dataVersion = 0, reuseLoaded = true)
            assertIs<DarkInsightsTrendResult.Ready>(trendController.trendResult)
            assertEquals(2, trendGateway.trendMonthsCalls.size)

            val budgetStarted = CompletableDeferred<Unit>()
            val budgetGate = CompletableDeferred<Unit>()
            val budgetGateway = DarkInsightsFakeGateway()
            budgetGateway.ledgerId = darkInsightsLedgerId
            budgetGateway.budgetHandler = {
                budgetStarted.complete(Unit)
                budgetGate.await()
                DarkBudgetReadState.Ready(budgetProgress())
            }
            val budgetController = DarkInsightsController(budgetGateway, fallbackMonth = fallback)
            val budgetJob = async { budgetController.loadBudget(dataVersion = 0, reuseLoaded = true) }
            budgetStarted.await()
            budgetGateway.ledgerId = darkInsightsOtherLedgerId
            budgetGate.complete(Unit)
            budgetJob.await()
            assertEquals(
                DARK_BUDGET_GENERATION_CHANGED_MESSAGE,
                assertIs<DarkBudgetReadState.Failed>(budgetController.budgetState).reason,
            )
            assertFalse(budgetController.budgetLoading)
            budgetGateway.budgetHandler = { DarkBudgetReadState.Ready(budgetProgress()) }
            budgetController.loadBudget(dataVersion = 0, reuseLoaded = true)
            assertIs<DarkBudgetReadState.Ready>(budgetController.budgetState)
            assertEquals(2, budgetGateway.budgetMonths.size)
        }
}
