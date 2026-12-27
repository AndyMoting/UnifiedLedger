package com.unifiedledger.ui

import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.shell.DarkAssetsData
import com.unifiedledger.ui.shell.DarkAssetsResult
import com.unifiedledger.ui.shell.DarkBudgetReadState
import com.unifiedledger.ui.shell.DarkLedgerMonthData
import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkTransactionDetailResult
import com.unifiedledger.ui.shell.LedgerLeaseDarkLedgerReadGateway
import com.unifiedledger.ui.shell.darkCheckedAdd
import com.unifiedledger.ui.shell.darkCheckedSubtract
import com.unifiedledger.ui.shell.darkGroupEntryItemsByDay
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkLedgerAssetsReaderTest {
    @Test
    fun loadAssetsKeepsCurrenciesSeparateAndComputesNetWorthInExactMinorUnits() =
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
            val gateway = LedgerLeaseDarkLedgerReadGateway(darkLedgerReadScopeFor(darkLedgerReadFacadeFor(port)))

            val data = assertIs<DarkAssetsResult.Loaded>(gateway.loadAssets()).data
            assertEquals(2, data.currencyBlocks.size)
            assertTrue(data.currencyBlocks.none { it.currency == darkLedgerReadUsd && it.netMinorUnits == 500_000L - 200_000L })
            val cnyBlock = data.currencyBlocks.first { it.currency == darkLedgerReadCny }
            assertEquals(500_000L, cnyBlock.assetMinorUnits)
            assertEquals(200_000L, cnyBlock.liabilityMinorUnits)
            assertEquals(300_000L, cnyBlock.netMinorUnits)
            assertEquals("3000.00 CNY", cnyBlock.netText)
            val usdBlock = data.currencyBlocks.first { it.currency == darkLedgerReadUsd }
            assertEquals(100_000L, usdBlock.assetMinorUnits)
            assertEquals(20_000L, usdBlock.liabilityMinorUnits)
            assertEquals(80_000L, usdBlock.netMinorUnits)
            assertEquals("800.00 USD", usdBlock.netText)

            assertEquals(listOf(darkLedgerReadBankId, darkLedgerReadUsdAccountId), data.assetAccounts.map { it.accountId })
            assertEquals("5000.00 CNY", data.assetAccounts.first().balanceText)
            assertEquals("1000.00 USD", data.assetAccounts.last().balanceText)
            assertEquals(listOf(darkLedgerReadCardId, darkLedgerReadUsdCardId, darkLedgerReadInactiveCardId), data.liabilityAccounts.map { it.accountId })
            assertEquals("2000.00 CNY", data.liabilityAccounts.first().balanceText)
            assertEquals("旧卡（已停用）", data.liabilityAccounts.last().displayName)
            assertFalse(data.liabilityAccounts.last().active)
            assertEquals("0.00 CNY", data.liabilityAccounts.last().balanceText)
            assertFalse(data.isEmpty)

            assertNull(darkCheckedAdd(Long.MAX_VALUE, 1L))
            assertNull(darkCheckedAdd(Long.MIN_VALUE, -1L))
            assertNull(darkCheckedSubtract(Long.MAX_VALUE, -1L))
            assertNull(darkCheckedSubtract(Long.MIN_VALUE, 1L))
            assertEquals(30L, darkCheckedAdd(10L, 20L))
            assertEquals(10L, darkCheckedSubtract(30L, 20L))
        }

    @Test
    fun fakeGatewaySeamCarriesTheSameModelsWithoutAnyLease() =
        runBlocking {
            val item =
                com.unifiedledger.ui.shell.DarkLedgerEntryItem(
                    transactionId = TransactionId("t-fake"),
                    statisticsAt = Instant.parse("2026-12-01T02:00:00Z"),
                    occurredAt = Instant.parse("2026-12-01T02:00:00Z"),
                    title = "假数据",
                    kindLabel = "支出",
                    categoryBadges = emptyList(),
                    remainingBadgesText = null,
                    hasUnclassified = false,
                    amountLines = emptyList(),
                    amountAbsenceText = "未加载",
                    statisticsText = "2026-12-01 10:00",
                    occurredText = "2026-12-01 10:00",
                )
            val monthData =
                DarkLedgerMonthData(
                    month = YearMonth(2026, 12),
                    currentMonth = YearMonth(2026, 12),
                    selectableMonths = listOf(YearMonth(2026, 12)),
                    summaries = emptyList(),
                    budgetProgress = DarkBudgetReadState.Unset,
                    dayGroups = darkGroupEntryItemsByDay(listOf(item)),
                    total = 1,
                    nextCursor = null,
                )
            val fake =
                DarkLedgerReadFakeGateway(
                    monthResult = DarkLedgerMonthResult.Loaded(monthData),
                    assetsResult = DarkAssetsResult.Loaded(DarkAssetsData(emptyList(), emptyList(), emptyList())),
                )

            val loaded = assertIs<DarkLedgerMonthResult.Loaded>(fake.loadLedgerMonth(null)).data
            assertEquals("假数据", loaded.items.single().title)
            assertEquals(1, loaded.dayGroups.single().count)
            assertTrue(assertIs<DarkAssetsResult.Loaded>(fake.loadAssets()).data.isEmpty)
            val detail = assertIs<DarkTransactionDetailResult.Unavailable>(fake.loadTransactionDetail(TransactionId("t")))
            assertEquals("fake detail", detail.message)
        }
}
