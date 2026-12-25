package com.unifiedledger.ui

import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkLedgerPageResult
import com.unifiedledger.ui.shell.LedgerLeaseDarkLedgerReadGateway
import com.unifiedledger.ui.shell.darkEmptyMonthSuggestion
import com.unifiedledger.ui.shell.darkGroupEntryItemsByDay
import com.unifiedledger.ui.shell.darkSortEntryItemsForDisplay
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

class DarkLedgerMonthReaderTest {
    @Test
    fun loadLedgerMonthReadsSummaryGroupsAndSelectableMonths() =
        runBlocking {
            val port =
                DarkLedgerReadFakeReadPort(
                    rows =
                        listOf(
                            darkLedgerReadExpenseRow(
                                id = "t-dec-a",
                                statisticsAt = Instant.parse("2026-12-10T02:00:00Z"),
                                occurredAt = Instant.parse("2026-12-10T01:00:00Z"),
                                amountMinor = 1_000L,
                                note = "午饭",
                            ),
                            darkLedgerReadExpenseRow(
                                id = "t-dec-b",
                                statisticsAt = Instant.parse("2026-12-12T02:00:00Z"),
                                occurredAt = Instant.parse("2026-12-12T01:00:00Z"),
                                amountMinor = 2_500L,
                                note = "晚饭",
                            ),
                            darkLedgerReadExpenseRow(
                                id = "t-nov-a",
                                statisticsAt = Instant.parse("2026-11-30T02:00:00Z"),
                                amountMinor = 500L,
                                note = "上月",
                            ),
                        ),
                )
            port.manualCreatedIds = setOf("t-dec-a", "t-dec-b", "t-nov-a")
            val gateway = LedgerLeaseDarkLedgerReadGateway(darkLedgerReadScopeFor(darkLedgerReadFacadeFor(port)))

            val loaded = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(null)).data
            assertEquals(YearMonth(2026, 12), loaded.month)
            assertEquals(YearMonth(2026, 12), loaded.currentMonth)
            assertEquals(listOf(YearMonth(2026, 11), YearMonth(2026, 12)), loaded.selectableMonths)
            assertEquals(2, loaded.total)
            assertNull(loaded.nextCursor)
            assertNull(loaded.budgetProgress)

            val summary = loaded.summaries.single()
            assertEquals(darkLedgerReadCny, summary.currency)
            assertEquals(3_500L, summary.netExpenseMinorUnits)
            assertEquals(0L, summary.ordinaryIncomeMinorUnits)
            assertEquals(-3_500L, summary.balanceMinorUnits)
            assertEquals(2, summary.transactionCount)
            assertEquals("-35.00 CNY", summary.balanceText)

            assertEquals(2, loaded.dayGroups.size)
            assertEquals("12月12日", loaded.dayGroups[0].label)
            assertEquals(
                "晚饭",
                loaded.dayGroups[0]
                    .items
                    .single()
                    .title,
            )
            assertEquals("12月10日", loaded.dayGroups[1].label)
            assertEquals(
                "午饭",
                loaded.dayGroups[1]
                    .items
                    .single()
                    .title,
            )
            val newestItem =
                loaded.dayGroups
                    .first()
                    .items
                    .single()
            assertEquals("2026-12-12 10:00", newestItem.statisticsText)
            assertEquals(-2_500L, newestItem.amountLines.single().minorUnits)
            assertEquals("银行卡 -25.00 CNY", "${newestItem.amountLines.single().accountName} ${newestItem.amountLines.single().text}")

            val november = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(YearMonth(2026, 11))).data
            assertEquals(YearMonth(2026, 11), november.month)
            assertEquals(1, november.total)
            assertEquals(500L, november.summaries.single().netExpenseMinorUnits)
        }

    @Test
    fun loadLedgerMonthRecordsLatestActivityMonthAndSuggestsItForEmptyMonths() =
        runBlocking {
            val octoberRow =
                darkLedgerReadExpenseRow(
                    id = "t-oct",
                    statisticsAt = Instant.parse("2026-10-05T02:00:00Z"),
                    amountMinor = 1_000L,
                    note = "十月",
                )
            val port = DarkLedgerReadFakeReadPort(listOf(octoberRow))
            port.manualCreatedIds = setOf("t-oct")
            val gateway = LedgerLeaseDarkLedgerReadGateway(darkLedgerReadScopeFor(darkLedgerReadFacadeFor(port)))

            val december = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(YearMonth(2026, 12))).data
            assertTrue(december.isEmptyMonth)
            assertEquals(
                listOf(YearMonth(2026, 10), YearMonth(2026, 11), YearMonth(2026, 12)),
                december.selectableMonths,
            )
            assertEquals(YearMonth(2026, 10), december.latestActivityMonth)
            assertEquals(YearMonth(2026, 10), darkEmptyMonthSuggestion(december))

            val october = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(YearMonth(2026, 10))).data
            assertEquals(YearMonth(2026, 10), october.latestActivityMonth)
            assertFalse(october.isEmptyMonth)
            assertNull(darkEmptyMonthSuggestion(october))

            port.failUnboundedFlowPage = true
            val failedLatest = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(YearMonth(2026, 12))).data
            assertNull(failedLatest.latestActivityMonth)
            assertNull(darkEmptyMonthSuggestion(failedLatest))

            val emptyGateway = LedgerLeaseDarkLedgerReadGateway(darkLedgerReadScopeFor(darkLedgerReadFacadeFor(DarkLedgerReadFakeReadPort(emptyList()))))
            val emptyLoaded = assertIs<DarkLedgerMonthResult.Loaded>(emptyGateway.loadLedgerMonth(YearMonth(2026, 12))).data
            assertNull(emptyLoaded.latestActivityMonth)
            assertNull(darkEmptyMonthSuggestion(emptyLoaded))
        }

    @Test
    fun loadNextLedgerPageContinuesAfterTheReturnedCursorAndSortsForDisplay() =
        runBlocking {
            val base = Instant.parse("2026-12-01T00:00:00Z")
            val rows =
                (0 until 201).map { index ->
                    val instant = Instant.fromEpochSeconds(base.epochSeconds + index.toLong())
                    darkLedgerReadExpenseRow(
                        id = "t-${index.toString().padStart(3, '0')}",
                        statisticsAt = instant,
                        amountMinor = 100L,
                        note = "note-$index",
                    )
                }
            val port = DarkLedgerReadFakeReadPort(rows)
            port.manualCreatedIds = rows.map { it.transactionId.value }.toSet()
            val gateway = LedgerLeaseDarkLedgerReadGateway(darkLedgerReadScopeFor(darkLedgerReadFacadeFor(port)))

            val first = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(null)).data
            assertEquals(201, first.total)
            assertEquals(200, first.items.size)
            assertEquals(
                "t-200",
                first.items
                    .first()
                    .transactionId.value,
            )
            val cursor = assertNotNull(first.nextCursor)

            val next = assertIs<DarkLedgerPageResult.Loaded>(gateway.loadNextLedgerPage(first.month, cursor))
            assertEquals(1, next.items.size)
            assertEquals(
                "t-000",
                next.items
                    .single()
                    .transactionId.value,
            )
            assertNull(next.nextCursor)

            val merged = darkSortEntryItemsForDisplay(first.items + next.items)
            val grouped = darkGroupEntryItemsByDay(merged)
            assertEquals(201, grouped.sumOf { it.count })
            assertEquals("t-200", merged.first().transactionId.value)
            assertEquals("t-000", merged.last().transactionId.value)
            assertEquals(201, merged.map { it.transactionId }.distinct().size)
        }
}
