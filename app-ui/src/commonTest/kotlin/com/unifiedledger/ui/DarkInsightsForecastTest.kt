package com.unifiedledger.ui

import com.unifiedledger.application.ForecastAccountBalance
import com.unifiedledger.application.ForecastExclusionReason
import com.unifiedledger.application.ForecastHorizon
import com.unifiedledger.application.ForecastItemKind
import com.unifiedledger.application.ForecastItemStatus
import com.unifiedledger.application.ForecastProjectionResult
import com.unifiedledger.application.ForecastSeriesPoint
import com.unifiedledger.application.ForecastSourceItem
import com.unifiedledger.application.P806CashflowForecastSnapshot
import com.unifiedledger.application.P806Period
import com.unifiedledger.application.P806SnapshotFailure
import com.unifiedledger.application.P806SnapshotResult
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.shell.DARK_INSIGHTS_ASSETS_ITEM_KEY
import com.unifiedledger.ui.shell.DARK_INSIGHTS_FORECAST_INVALID_MESSAGE
import com.unifiedledger.ui.shell.DARK_INSIGHTS_FORECAST_ITEM_KEY
import com.unifiedledger.ui.shell.DARK_INSIGHTS_FORECAST_MASKED_TEXT
import com.unifiedledger.ui.shell.DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DarkBudgetWriteResult
import com.unifiedledger.ui.shell.DarkInsightsController
import com.unifiedledger.ui.shell.DarkInsightsForecastDetailState
import com.unifiedledger.ui.shell.DarkInsightsForecastResult
import com.unifiedledger.ui.shell.DarkInsightsGateway
import com.unifiedledger.ui.shell.DarkInsightsReportResult
import com.unifiedledger.ui.shell.DashboardTheme
import com.unifiedledger.ui.shell.FORECAST_CHART_HIDDEN_ACCESSIBILITY_TEXT
import com.unifiedledger.ui.shell.FORECAST_HORIZON_30_LABEL
import com.unifiedledger.ui.shell.FORECAST_HORIZON_90_LABEL
import com.unifiedledger.ui.shell.FORECAST_SOURCE_DETAIL_EXCLUDED_STATUS
import com.unifiedledger.ui.shell.FORECAST_SOURCE_DETAIL_INCLUDED_STATUS
import com.unifiedledger.ui.shell.FORECAST_SOURCE_DETAIL_MASKED_ACCESSIBILITY_TEXT
import com.unifiedledger.ui.shell.LedgerLeaseDarkInsightsGateway
import com.unifiedledger.ui.shell.darkInsightsForecastItemKey
import com.unifiedledger.ui.shell.darkInsightsForecastSourceDetail
import com.unifiedledger.ui.shell.forecastChartAccessibilityText
import com.unifiedledger.ui.shell.forecastExclusionReasonLabel
import com.unifiedledger.ui.shell.forecastPointAccessibilityText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** B15 (T20): Insights ASSETS forecast controller, theme wiring, privacy and read-only detail tests. */
class DarkInsightsForecastTest {
    private val day = LocalDate(2026, 11, 18)
    private val fixedItem =
        ForecastSourceItem(
            occurrenceKey = "occ-fixed",
            planId = "plan-fixed",
            accountId = "asset-cash",
            date = LocalDate(2026, 11, 20),
            amountMinor = 300L,
            currencyCode = "CNY",
            kind = ForecastItemKind.FIXED_EXPENSE,
            status = ForecastItemStatus.OPEN,
            selectedForExpected = false,
            label = "房租 2026",
            linkedTransactionId = null,
        )
    private val incomeItem =
        ForecastSourceItem(
            occurrenceKey = "occ-income",
            planId = "plan-income",
            accountId = "asset-cash",
            date = LocalDate(2026, 11, 21),
            amountMinor = 200L,
            currencyCode = "CNY",
            kind = ForecastItemKind.EXPECTED_INCOME,
            status = ForecastItemStatus.OPEN,
            selectedForExpected = true,
            label = "奖金",
            linkedTransactionId = null,
        )
    private val linkedItem =
        ForecastSourceItem(
            occurrenceKey = "occ-linked",
            planId = "plan-linked",
            accountId = "asset-cash",
            date = LocalDate(2026, 11, 22),
            amountMinor = 150L,
            currencyCode = "CNY",
            kind = ForecastItemKind.FIXED_EXPENSE,
            status = ForecastItemStatus.LINKED_CONFIRMED,
            selectedForExpected = false,
            label = "已入账账单",
            linkedTransactionId = "tx-123456",
        )

    private fun readyResult(): ForecastProjectionResult.Ready =
        ForecastProjectionResult.Ready(
            currencyCode = "CNY",
            startingBalanceMinor = 1_000L,
            horizonDays = 30,
            asOfDate = day,
            calculatedAt = Instant.parse("2026-11-18T02:00:00Z"),
            includedAccountIds = listOf("asset-cash"),
            points =
                listOf(
                    ForecastSeriesPoint(
                        date = day,
                        conservativeMinor = 1_000L,
                        expectedMinor = 1_000L,
                    ),
                    ForecastSeriesPoint(
                        date = LocalDate(2026, 11, 20),
                        conservativeMinor = 700L,
                        expectedMinor = 900L,
                        contributingKeys = listOf("occ-fixed"),
                    ),
                ),
            excludedItems =
                listOf(
                    com.unifiedledger.application.ForecastExcludedItem(
                        item = linkedItem,
                        reason = ForecastExclusionReason.ALREADY_LINKED_CONFIRMED,
                    ),
                ),
            hasUpcomingItems = true,
            endConservativeMinor = 700L,
            endExpectedMinor = 900L,
            includedItems = listOf(fixedItem, incomeItem),
        )

    @Test
    fun singleAccountForecastExcludesOtherAccountsBillsAndKeepsDetailsInSync() =
        runBlocking {
            val accountA = AccountId("asset-cash")
            val bExpense =
                ForecastSourceItem(
                    occurrenceKey = "occ-b-open",
                    planId = "plan-b-open",
                    accountId = "asset-b",
                    date = LocalDate(2026, 11, 20),
                    amountMinor = 300L,
                    currencyCode = "CNY",
                    kind = ForecastItemKind.FIXED_EXPENSE,
                    status = ForecastItemStatus.OPEN,
                    label = "B房租",
                )
            val bOverdue =
                ForecastSourceItem(
                    occurrenceKey = "occ-b-overdue",
                    planId = "plan-b-overdue",
                    accountId = "asset-b",
                    date = LocalDate(2026, 11, 10),
                    amountMinor = 80L,
                    currencyCode = "CNY",
                    kind = ForecastItemKind.FIXED_EXPENSE,
                    status = ForecastItemStatus.OVERDUE_UNCONFIRMED,
                    label = "B逾期账单",
                )
            val snapshot =
                P806CashflowForecastSnapshot(
                    catalogVersion = 7L,
                    calculatedAtEpochMs = 1234L,
                    accountBalances =
                        listOf(
                            ForecastAccountBalance(
                                accountId = "asset-cash",
                                currencyCode = "CNY",
                                balanceMinor = 1_000L,
                            ),
                            ForecastAccountBalance(
                                accountId = "asset-b",
                                currencyCode = "CNY",
                                balanceMinor = 500L,
                            ),
                        ),
                    occurrences = listOf(bOverdue, bExpense),
                    formalLinks = emptyList(),
                )
            val setup = darkInsightsSessionSetup()
            setup.port.forecastAnswer = { P806SnapshotResult.Success(snapshot) }
            val gateway = LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(setup.facade))

            val aOnly =
                assertIs<DarkInsightsForecastResult.Ready>(
                    gateway.loadForecast(ForecastHorizon.DAYS_30, setOf(accountA)),
                ).result
            assertEquals(1_000L, aOnly.startingBalanceMinor)
            assertEquals(1_000L, aOnly.endConservativeMinor)
            assertEquals(1_000L, aOnly.endExpectedMinor)
            assertEquals(listOf("asset-cash"), aOnly.includedAccountIds)
            assertTrue(aOnly.includedItems.isEmpty())
            assertTrue(aOnly.pendingReviewItems.isEmpty())
            val aReasons = aOnly.excludedItems.associate { item -> item.occurrenceKey to item.exclusionReason }
            assertEquals(ForecastExclusionReason.OUTSIDE_ACCOUNT_SCOPE, aReasons["occ-b-open"])
            assertEquals(ForecastExclusionReason.OUTSIDE_ACCOUNT_SCOPE, aReasons["occ-b-overdue"])

            val outOfScopeDetail = darkInsightsForecastSourceDetail(bOverdue, aOnly, masked = false)
            assertFalse(outOfScopeDetail.included)
            assertEquals(FORECAST_SOURCE_DETAIL_EXCLUDED_STATUS, outOfScopeDetail.statusText)
            assertEquals(
                forecastExclusionReasonLabel(ForecastExclusionReason.OUTSIDE_ACCOUNT_SCOPE),
                outOfScopeDetail.exclusionReasonLabel,
            )
            assertEquals("账户不在预测范围", outOfScopeDetail.exclusionReasonLabel)
            assertTrue(outOfScopeDetail.accessibilityText.contains("账户不在预测范围"))
            val maskedDetail = darkInsightsForecastSourceDetail(bOverdue, aOnly, masked = true)
            assertEquals(FORECAST_SOURCE_DETAIL_MASKED_ACCESSIBILITY_TEXT, maskedDetail.accessibilityText)
            assertTrue(maskedDetail.accessibilityText.none { character -> character in '0'..'9' })
            assertTrue(maskedDetail.amountText.none { character -> character in '0'..'9' })

            val all =
                assertIs<DarkInsightsForecastResult.Ready>(
                    gateway.loadForecast(ForecastHorizon.DAYS_30, emptySet()),
                ).result
            assertEquals(1_500L, all.startingBalanceMinor)
            assertEquals(1_200L, all.endConservativeMinor)
            assertEquals(1_200L, all.endExpectedMinor)
            assertEquals(listOf("occ-b-open"), all.includedItems.map { it.occurrenceKey })
            assertEquals(listOf("occ-b-overdue"), all.pendingReviewItems.map { it.occurrenceKey })
            val allReasons = all.excludedItems.associate { item -> item.occurrenceKey to item.exclusionReason }
            assertEquals(ForecastExclusionReason.OVERDUE_PENDING_CONFIRMATION, allReasons["occ-b-overdue"])
            assertEquals(
                setOf(accountA),
                setup.port.forecastRequests
                    .first()
                    .selectedAccountIds,
            )
            assertEquals(
                emptySet(),
                setup.port.forecastRequests
                    .last()
                    .selectedAccountIds,
            )
            assertEquals(2, setup.port.forecastRequests.size)
        }

    @Test
    fun forecastReadIsNeededOnlyOnTheAssetsTheme() {
        val controller = DarkInsightsController(DarkInsightsFakeGateway())
        assertFalse(controller.forecastReadNeeded)
        assertTrue(controller.forecastSurfaceAvailable)
        for (theme in listOf(DashboardTheme.OVERVIEW, DashboardTheme.EXPENSE, DashboardTheme.INCOME, DashboardTheme.BUDGET)) {
            controller.selectTheme(theme)
            assertFalse(controller.forecastReadNeeded, "theme $theme must not read the forecast")
        }
        controller.selectTheme(DashboardTheme.ASSETS)
        assertTrue(controller.forecastReadNeeded)
    }

    @Test
    fun forecastDefaultsTo30DaysAndSwitchesTo90DaysAndAccountFilters() =
        runBlocking {
            val gateway = DarkInsightsFakeGateway()
            gateway.forecastResult = DarkInsightsForecastResult.Ready(readyResult())
            val controller = DarkInsightsController(gateway)
            controller.selectTheme(DashboardTheme.ASSETS)
            assertEquals(ForecastHorizon.DAYS_30, controller.selectedForecastHorizon)
            assertEquals("30天", FORECAST_HORIZON_30_LABEL)
            assertEquals("90天", FORECAST_HORIZON_90_LABEL)

            controller.loadForecast(dataVersion = 0)
            assertEquals(listOf(ForecastHorizon.DAYS_30 to emptySet<AccountId>()), gateway.forecastRequests)
            assertIs<DarkInsightsForecastResult.Ready>(controller.forecastResult)
            assertEquals(listOf("asset-cash"), controller.forecastAccountIds)
            assertFalse(controller.forecastLoading)

            controller.selectForecastHorizon(ForecastHorizon.DAYS_90)
            assertEquals(ForecastHorizon.DAYS_90, controller.selectedForecastHorizon)
            assertNull(controller.forecastResult)
            assertTrue(controller.forecastReloadNonce >= 1)
            controller.loadForecast(dataVersion = 0)
            assertEquals(
                listOf(
                    ForecastHorizon.DAYS_30 to emptySet<AccountId>(),
                    ForecastHorizon.DAYS_90 to emptySet<AccountId>(),
                ),
                gateway.forecastRequests,
            )

            val filter = AccountId("asset-cash")
            controller.toggleForecastAccount(filter)
            assertEquals(setOf(filter), controller.selectedForecastAccountIds)
            controller.loadForecast(dataVersion = 0)
            assertEquals(setOf(filter), gateway.forecastRequests.last().second)

            controller.clearForecastAccountFilter()
            assertTrue(controller.selectedForecastAccountIds.isEmpty())
            controller.loadForecast(dataVersion = 0)
            assertEquals(emptySet<AccountId>(), gateway.forecastRequests.last().second)
        }

    @Test
    fun unwiredForecastSurfaceAnswersUnavailableWithoutCallingTheGateway() =
        runBlocking {
            val gateway = DarkInsightsFakeGateway(isForecastAvailable = false)
            val controller = DarkInsightsController(gateway)
            controller.selectTheme(DashboardTheme.ASSETS)
            controller.loadForecast(dataVersion = 0)
            assertEquals(0, gateway.forecastCallCount)
            assertEquals(DarkInsightsForecastResult.Unavailable, controller.forecastResult)
            assertFalse(controller.forecastLoading)
        }

    @Test
    fun staleGenerationThemeLeaveAndLedgerSwitchAreRejected() =
        runBlocking {
            val gateway = DarkInsightsFakeGateway()
            gateway.forecastReadGeneration = 5
            gateway.currentGeneration = 5
            gateway.forecastHandler = { _, _ ->
                gateway.currentGeneration = 6
                DarkInsightsForecastResult.Ready(readyResult())
            }
            val controller = DarkInsightsController(gateway)
            controller.selectTheme(DashboardTheme.ASSETS)
            controller.loadForecast(dataVersion = 0)
            assertEquals(
                DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE,
                assertIs<DarkInsightsForecastResult.Failed>(controller.forecastResult).message,
            )
            assertFalse(controller.forecastLoading)

            // Leaving the Assets theme cancels an in-flight forecast read: the late result is dropped.
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<DarkInsightsForecastResult>()
            val leaveGateway = DarkInsightsFakeGateway()
            leaveGateway.forecastHandler = { _, _ ->
                started.complete(Unit)
                gate.await()
            }
            val leaveController = DarkInsightsController(leaveGateway)
            leaveController.selectTheme(DashboardTheme.ASSETS)
            val firstJob = async { leaveController.loadForecast(dataVersion = 0) }
            started.await()
            leaveController.selectTheme(DashboardTheme.OVERVIEW)
            assertFalse(leaveController.forecastLoading)
            gate.complete(DarkInsightsForecastResult.Ready(readyResult()))
            firstJob.await()
            assertNull(leaveController.forecastResult)
            assertFalse(leaveController.forecastLoading)

            // A ledger switch during the read rejects the late payload.
            val ledgerStarted = CompletableDeferred<Unit>()
            val ledgerGate = CompletableDeferred<DarkInsightsForecastResult>()
            val ledgerGateway = DarkInsightsFakeGateway()
            ledgerGateway.ledgerId = darkInsightsLedgerId
            ledgerGateway.forecastHandler = { _, _ ->
                ledgerStarted.complete(Unit)
                ledgerGate.await()
            }
            val ledgerController = DarkInsightsController(ledgerGateway)
            ledgerController.selectTheme(DashboardTheme.ASSETS)
            val ledgerJob = async { ledgerController.loadForecast(dataVersion = 0) }
            ledgerStarted.await()
            ledgerGateway.ledgerId = darkInsightsOtherLedgerId
            ledgerGate.complete(DarkInsightsForecastResult.Ready(readyResult()))
            ledgerJob.await()
            assertEquals(
                DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE,
                assertIs<DarkInsightsForecastResult.Failed>(ledgerController.forecastResult).message,
            )
            assertFalse(ledgerController.forecastLoading)
        }

    @Test
    fun forecastItemKeyExistsOnlyOnTheAssetsTheme() {
        assertEquals(DARK_INSIGHTS_ASSETS_ITEM_KEY, "insights-assets")
        assertEquals(DARK_INSIGHTS_FORECAST_ITEM_KEY, "insights-forecast")
        assertEquals("insights-forecast", darkInsightsForecastItemKey(DashboardTheme.ASSETS))
        for (theme in listOf(DashboardTheme.OVERVIEW, DashboardTheme.EXPENSE, DashboardTheme.INCOME, DashboardTheme.BUDGET)) {
            assertNull(darkInsightsForecastItemKey(theme))
        }
    }

    @Test
    fun sourceDetailShowsReadOnlyFieldsAndMasksEveryDigitUnderPrivacy() {
        val ready = readyResult()
        val includedDetail = darkInsightsForecastSourceDetail(fixedItem, ready, masked = false)
        assertTrue(includedDetail.included)
        assertEquals(FORECAST_SOURCE_DETAIL_INCLUDED_STATUS, includedDetail.statusText)
        assertEquals("2026-11-20", includedDetail.dateText)
        assertEquals("房租 2026", includedDetail.labelText)
        assertEquals("300 分", includedDetail.amountText)
        assertNull(includedDetail.exclusionReasonLabel)
        assertNull(includedDetail.linkedTransactionReference)
        assertTrue(includedDetail.accessibilityText.contains("2026-11-20"))
        assertTrue(includedDetail.accessibilityText.contains("房租 2026"))

        val excludedDetail = darkInsightsForecastSourceDetail(linkedItem, ready, masked = false)
        assertFalse(excludedDetail.included)
        assertEquals(FORECAST_SOURCE_DETAIL_EXCLUDED_STATUS, excludedDetail.statusText)
        assertEquals(
            forecastExclusionReasonLabel(ForecastExclusionReason.ALREADY_LINKED_CONFIRMED),
            excludedDetail.exclusionReasonLabel,
        )
        assertEquals("tx-123456", excludedDetail.linkedTransactionReference)
        assertTrue(excludedDetail.accessibilityText.contains("已入账匹配"))
        assertTrue(excludedDetail.accessibilityText.contains("tx-123456"))

        val maskedDetail = darkInsightsForecastSourceDetail(linkedItem, ready, masked = true)
        assertTrue(maskedDetail.masked)
        assertEquals(FORECAST_SOURCE_DETAIL_MASKED_ACCESSIBILITY_TEXT, maskedDetail.accessibilityText)
        assertTrue(maskedDetail.accessibilityText.none { character -> character in '0'..'9' })
        assertTrue(maskedDetail.amountText.none { character -> character in '0'..'9' })
        assertTrue(maskedDetail.dateText.none { character -> character in '0'..'9' })
        assertTrue(maskedDetail.labelText.none { character -> character in '0'..'9' })
        assertTrue(maskedDetail.linkedTransactionReference?.none { character -> character in '0'..'9' } != false)
        assertTrue(maskedDetail.amountText.contains("分"))
        assertTrue(DARK_INSIGHTS_FORECAST_MASKED_TEXT.none { character -> character in '0'..'9' })

        // The untouched chart helpers also emit zero digits while masked.
        val chartHidden = forecastChartAccessibilityText(ready, masked = true, showConservative = true, showExpected = true)
        assertEquals(FORECAST_CHART_HIDDEN_ACCESSIBILITY_TEXT, chartHidden)
        assertTrue(chartHidden.none { character -> character in '0'..'9' })
        val pointHidden =
            forecastPointAccessibilityText(
                ready.points.last(),
                masked = true,
                showConservative = true,
                showExpected = true,
            )
        assertEquals(FORECAST_CHART_HIDDEN_ACCESSIBILITY_TEXT, pointHidden)
        assertTrue(pointHidden.none { character -> character in '0'..'9' })
    }

    @Test
    fun openingSourceDetailIsReadOnlyAndNeverCallsAWriteGateway() =
        runBlocking {
            val gateway = NoWriteInsightsGateway()
            val controller = DarkInsightsController(gateway)
            controller.selectTheme(DashboardTheme.ASSETS)
            val detailState = DarkInsightsForecastDetailState()
            detailState.openSource(fixedItem)
            assertEquals(fixedItem, detailState.selectedItem)
            val detail = assertNotNull(detailState.detailFor(readyResult(), masked = false))
            assertEquals(FORECAST_SOURCE_DETAIL_INCLUDED_STATUS, detail.statusText)
            assertEquals("只读查看，不会修改账目或生成记账", detail.readOnlyNote)
            detailState.dismiss()
            assertNull(detailState.selectedItem)
            assertNull(detailState.detailFor(readyResult(), masked = false))
            assertEquals(0, gateway.writeCalls)
            assertNull(controller.forecastResult)
            assertFalse(controller.forecastLoading)
        }

    @Test
    fun gatewayReadsForecastThroughTheSingleSnapshotSurfaceAndMapsFailures() =
        runBlocking {
            val snapshot =
                P806CashflowForecastSnapshot(
                    catalogVersion = 7L,
                    calculatedAtEpochMs = 1234L,
                    accountBalances =
                        listOf(
                            ForecastAccountBalance(
                                accountId = "asset-cash",
                                currencyCode = "CNY",
                                balanceMinor = 1_000L,
                                archived = false,
                                kind = AccountKind.ASSET,
                            ),
                        ),
                    occurrences = listOf(fixedItem, incomeItem),
                    formalLinks = emptyList(),
                )
            val setup = darkInsightsSessionSetup()
            setup.port.forecastAnswer = { P806SnapshotResult.Success(snapshot) }
            val gateway = LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(setup.facade))
            assertTrue(gateway.forecastAvailable)
            val result =
                gateway.loadForecast(
                    horizon = ForecastHorizon.DAYS_30,
                    selectedAccountIds = setOf(AccountId("asset-cash")),
                )
            val ready = assertIs<DarkInsightsForecastResult.Ready>(result).result
            assertEquals(1_000L, ready.startingBalanceMinor)
            assertEquals(700L, ready.endConservativeMinor)
            assertEquals(900L, ready.endExpectedMinor)
            val request = setup.port.forecastRequests.single()
            assertEquals(CurrencyUnit("CNY", 2), request.currencyCode)
            assertEquals(LocalDate(2026, 11, 18), request.asOfDate)
            assertEquals(ForecastHorizon.DAYS_30, request.horizon)
            assertEquals(setOf(AccountId("asset-cash")), request.selectedAccountIds)
            assertEquals(7L, request.expectedCatalogVersion)

            setup.port.forecastAnswer = { P806SnapshotResult.Failed(P806SnapshotFailure.InvalidState) }
            val invalid = gateway.loadForecast(ForecastHorizon.DAYS_30, emptySet())
            assertEquals(
                DARK_INSIGHTS_FORECAST_INVALID_MESSAGE,
                assertIs<DarkInsightsForecastResult.Failed>(invalid).message,
            )

            val unwiredFacade =
                darkInsightsBuildFacade(
                    ledger = darkInsightsLedgerId,
                    catalog = darkInsightsCatalogFor(),
                    readPort = DarkInsightsFakeReadPort(),
                    catalogSession = null,
                )
            val unwired = LedgerLeaseDarkInsightsGateway(darkInsightsScopeFor(unwiredFacade))
            assertFalse(unwired.forecastAvailable)
            assertEquals(
                DarkInsightsForecastResult.Unavailable,
                unwired.loadForecast(ForecastHorizon.DAYS_30, emptySet()),
            )
        }

    private class NoWriteInsightsGateway : DarkInsightsGateway {
        var writeCalls = 0

        override suspend fun loadReport(period: P806Period): DarkInsightsReportResult = DarkInsightsReportResult.Unavailable

        override suspend fun setBudgetLimit(
            target: com.unifiedledger.ui.shell.BudgetEditTarget,
            scope: BudgetScope,
            limitMinorUnits: Long,
            expectedRevision: Long,
        ): DarkBudgetWriteResult {
            writeCalls += 1
            return DarkBudgetWriteResult.Unavailable("read-only test gateway")
        }

        override suspend fun closeBudget(
            target: com.unifiedledger.ui.shell.BudgetEditTarget,
            scope: BudgetScope,
            expectedRevision: Long,
        ): DarkBudgetWriteResult {
            writeCalls += 1
            return DarkBudgetWriteResult.Unavailable("read-only test gateway")
        }
    }
}
