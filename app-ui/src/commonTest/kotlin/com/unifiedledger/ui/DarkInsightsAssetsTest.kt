package com.unifiedledger.ui

import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.P806Period
import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.ui.shell.DARK_INSIGHTS_ASSETS_MASKED_DESCRIPTION
import com.unifiedledger.ui.shell.DARK_INSIGHTS_ASSETS_MASKED_TEXT
import com.unifiedledger.ui.shell.DarkAssetCurrencyBlock
import com.unifiedledger.ui.shell.DarkAssetsResult
import com.unifiedledger.ui.shell.DarkInsightsAssetsData
import com.unifiedledger.ui.shell.DarkInsightsAssetsResult
import com.unifiedledger.ui.shell.DarkInsightsController
import com.unifiedledger.ui.shell.DarkInsightsReportResult
import com.unifiedledger.ui.shell.DarkInsightsTrendResult
import com.unifiedledger.ui.shell.DashboardTheme
import com.unifiedledger.ui.shell.LedgerLeaseDarkInsightsGateway
import com.unifiedledger.ui.shell.LedgerLeaseDarkLedgerReadGateway
import com.unifiedledger.ui.shell.darkInsightsAssetBlockView
import com.unifiedledger.ui.shell.darkInsightsAssetSnapshotLabel
import com.unifiedledger.ui.shell.darkInsightsReportDataFrom
import com.unifiedledger.ui.shell.darkInsightsTrendDataFrom
import com.unifiedledger.ui.shell.darkShouldRenderChartData
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkInsightsAssetsTest {
    @Test
    fun assetSnapshotLabelUsesShanghaiWallClockAndPrimaryAmountIsTheAssetBalance() {
        val snapshotAt = Instant.parse("2026-11-18T02:00:00Z")
        assertEquals("快照时间：2026-11-18 10:00", darkInsightsAssetSnapshotLabel(snapshotAt))

        val block =
            DarkAssetCurrencyBlock(
                currency = darkInsightsCny,
                assetMinorUnits = 500_000L,
                liabilityMinorUnits = 200_000L,
                netMinorUnits = 300_000L,
            )
        val view = darkInsightsAssetBlockView(block, snapshotAt, masked = false)
        assertEquals("当前资产余额", view.headlineLabel)
        assertEquals("CNY", view.currencyCode)
        assertEquals("5000.00 CNY", view.assetAmountText)
        assertEquals(block.assetText, view.assetAmountText)
        assertFalse(view.assetAmountText == block.netText)
        assertFalse(view.assetAmountText == block.liabilityText)
        assertEquals("总负债 2000.00 CNY · 净资产 3000.00 CNY", view.detailText)
        assertEquals(714, view.compositionPermille)
        assertTrue(view.accessibilityText.contains("当前资产余额 5000.00 CNY"))
        assertTrue(view.accessibilityText.contains("总负债 2000.00 CNY"))
        assertTrue(view.accessibilityText.contains("净资产 3000.00 CNY"))
        assertTrue(view.accessibilityText.contains("快照时间：2026-11-18 10:00"))
    }

    @Test
    fun assetsThemeLoadsOnlyCurrentBalancesAndNeverSubstitutesReportBalanceOrHistory() =
        runBlocking {
            val fallback = YearMonth(2026, 11)
            val gateway = DarkInsightsFakeGateway()
            val reportData =
                darkInsightsReportDataFrom(
                    darkInsightsReportView(currencies = listOf(darkInsightsCurrencyView())),
                    P806Period(P806PeriodKind.MONTH),
                )
            gateway.reportHandler = { DarkInsightsReportResult.Ready(reportData) }
            gateway.trendResult = DarkInsightsTrendResult.Ready(darkInsightsTrendDataFrom(emptyList()))
            val blocks =
                listOf(
                    DarkAssetCurrencyBlock(darkInsightsCny, 500_000L, 200_000L, 300_000L),
                    DarkAssetCurrencyBlock(darkInsightsUsd, 100_000L, 20_000L, 80_000L),
                )
            val snapshotAt = Instant.parse("2026-11-18T02:00:00Z")
            gateway.assetsResult = DarkInsightsAssetsResult.Ready(DarkInsightsAssetsData(blocks, snapshotAt))
            val controller = DarkInsightsController(gateway, fallbackMonth = fallback)

            controller.selectTheme(DashboardTheme.ASSETS)
            controller.loadVisibleData(dataVersion = 0)

            assertTrue(gateway.reportPeriods.isEmpty())
            assertTrue(gateway.trendMonthsCalls.isEmpty())
            assertTrue(gateway.budgetMonths.isEmpty())
            assertEquals(1, gateway.assetsCallCount)
            assertNull(controller.reportResult)
            assertNull(controller.trendResult)
            assertFalse(controller.reportReadNeeded)
            assertFalse(controller.trendReadNeeded)
            assertFalse(controller.budgetReadNeeded)
            assertTrue(controller.assetsReadNeeded)

            val ready = assertIs<DarkInsightsAssetsResult.Ready>(controller.assetsResult)
            assertEquals(blocks, ready.data.currencyBlocks)
            assertEquals(snapshotAt, ready.data.snapshotAt)
            assertFalse(ready.data.isEmpty)
            val cnyBlock = ready.data.currencyBlocks.first { block -> block.currency == darkInsightsCny }
            val cnyView = darkInsightsAssetBlockView(cnyBlock, ready.data.snapshotAt, masked = false)
            assertEquals("5000.00 CNY", cnyView.assetAmountText)
            // The month report's surplus/balance is 15.00 CNY from the fixture and must not replace the asset balance.
            assertFalse(cnyView.assetAmountText.contains("15.00"))
            val usdBlock = ready.data.currencyBlocks.first { block -> block.currency == darkInsightsUsd }
            val usdView = darkInsightsAssetBlockView(usdBlock, ready.data.snapshotAt, masked = false)
            assertEquals("1000.00 USD", usdView.assetAmountText)
            // Each currency stays separate; no cross-currency sum is formed.
            assertFalse(cnyView.assetAmountText.contains("USD"))
            assertFalse(usdView.assetAmountText.contains("CNY"))
        }

    @Test
    fun gatewayReusesAssetsReaderBalancesAndStampsTheReadInstant() =
        runBlocking {
            val port = DarkLedgerReadFakeReadPort(emptyList())
            port.balanceSums =
                listOf(
                    LedgerCurrentStateReadPort.AccountBalanceSum(darkLedgerReadBankId, darkLedgerReadCny, 500_000L),
                    LedgerCurrentStateReadPort.AccountBalanceSum(darkLedgerReadUsdAccountId, darkLedgerReadUsd, 100_000L),
                    LedgerCurrentStateReadPort.AccountBalanceSum(darkLedgerReadCardId, darkLedgerReadCny, -200_000L),
                    LedgerCurrentStateReadPort.AccountBalanceSum(darkLedgerReadUsdCardId, darkLedgerReadUsd, -20_000L),
                    LedgerCurrentStateReadPort.AccountBalanceSum(darkLedgerReadHiddenEquityId, darkLedgerReadCny, 999_999L),
                )
            val scope = darkLedgerReadScopeFor(darkLedgerReadFacadeFor(port))
            val gateway = LedgerLeaseDarkInsightsGateway(scope)
            assertTrue(gateway.assetsAvailable)

            val envelope = gateway.loadAssetsForLanding()
            assertNotNull(envelope.generation)
            val ready = assertIs<DarkInsightsAssetsResult.Ready>(envelope.value)
            assertEquals(darkLedgerReadFixedNow, ready.data.snapshotAt)
            assertEquals("快照时间：2026-12-17 12:00", darkInsightsAssetSnapshotLabel(ready.data.snapshotAt))
            assertEquals(2, ready.data.currencyBlocks.size)
            val cnyBlock = ready.data.currencyBlocks.first { block -> block.currency == darkLedgerReadCny }
            assertEquals(500_000L, cnyBlock.assetMinorUnits)
            assertEquals(200_000L, cnyBlock.liabilityMinorUnits)
            assertEquals(300_000L, cnyBlock.netMinorUnits)
            val usdBlock = ready.data.currencyBlocks.first { block -> block.currency == darkLedgerReadUsd }
            assertEquals(100_000L, usdBlock.assetMinorUnits)
            assertEquals(20_000L, usdBlock.liabilityMinorUnits)
            assertEquals(80_000L, usdBlock.netMinorUnits)

            val assetsPage = assertIs<DarkAssetsResult.Loaded>(LedgerLeaseDarkLedgerReadGateway(scope).loadAssets()).data
            assertEquals(assetsPage.currencyBlocks, ready.data.currencyBlocks)
            val legacy = assertIs<DarkInsightsAssetsResult.Ready>(gateway.loadAssets())
            assertEquals(ready.data.currencyBlocks, legacy.data.currencyBlocks)
            assertEquals(darkLedgerReadFixedNow, legacy.data.snapshotAt)
        }

    @Test
    fun maskedAssetViewHidesAmountsProportionsAndAccessibilityAmounts() {
        val snapshotAt = Instant.parse("2026-11-18T02:00:00Z")
        val block =
            DarkAssetCurrencyBlock(
                currency = darkInsightsCny,
                assetMinorUnits = 500_000L,
                liabilityMinorUnits = 200_000L,
                netMinorUnits = 300_000L,
            )
        val masked = darkInsightsAssetBlockView(block, snapshotAt, masked = true)
        assertEquals("•••• CNY", masked.assetAmountText)
        assertTrue(masked.assetAmountText.none { character -> character in '0'..'9' })
        assertEquals(DARK_INSIGHTS_ASSETS_MASKED_TEXT, masked.detailText)
        assertEquals(0, masked.compositionPermille)
        assertFalse(masked.accessibilityText.contains("5000.00"))
        assertFalse(masked.accessibilityText.contains("2000.00"))
        assertFalse(masked.accessibilityText.contains("3000.00"))
        assertTrue(masked.accessibilityText.contains(DARK_INSIGHTS_ASSETS_MASKED_DESCRIPTION))
        assertTrue(masked.accessibilityText.contains("快照时间：2026-11-18 10:00"))
        assertFalse(darkShouldRenderChartData(masked = true))
        assertEquals(masked, darkInsightsAssetBlockView(block, snapshotAt, masked = true))

        val otherMasked =
            darkInsightsAssetBlockView(
                DarkAssetCurrencyBlock(darkInsightsCny, 999_999_999L, 1L, 999_999_998L),
                snapshotAt,
                masked = true,
            )
        assertEquals(masked.assetAmountText, otherMasked.assetAmountText)
        assertEquals(masked.detailText, otherMasked.detailText)
        assertEquals(masked.compositionPermille, otherMasked.compositionPermille)
    }

    @Test
    fun zeroAssetAndLiabilityBlockHasNoCompositionFill() {
        val snapshotAt = Instant.parse("2026-11-18T02:00:00Z")
        val emptyBlock =
            DarkAssetCurrencyBlock(
                currency = darkInsightsCny,
                assetMinorUnits = 0L,
                liabilityMinorUnits = 0L,
                netMinorUnits = 0L,
            )
        val empty = darkInsightsAssetBlockView(emptyBlock, snapshotAt, masked = false)
        assertEquals(0, empty.compositionPermille)
        assertFalse(empty.hasComposition)

        val maskedEmpty = darkInsightsAssetBlockView(emptyBlock, snapshotAt, masked = true)
        assertFalse(maskedEmpty.hasComposition)

        val liabilityOnly =
            darkInsightsAssetBlockView(
                emptyBlock.copy(liabilityMinorUnits = 200_000L, netMinorUnits = -200_000L),
                snapshotAt,
                masked = false,
            )
        assertEquals(0, liabilityOnly.compositionPermille)
        assertTrue(liabilityOnly.hasComposition)

        val assetOnly =
            darkInsightsAssetBlockView(
                emptyBlock.copy(assetMinorUnits = 500_000L, netMinorUnits = 500_000L),
                snapshotAt,
                masked = false,
            )
        assertEquals(1000, assetOnly.compositionPermille)
        assertTrue(assetOnly.hasComposition)
    }
}
