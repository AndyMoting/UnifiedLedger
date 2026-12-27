package com.unifiedledger.ui

import com.unifiedledger.application.LedgerClock
import com.unifiedledger.ui.shell.DarkFocusedDayState
import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkLedgerPageResult
import com.unifiedledger.ui.shell.DarkLedgerTodayPlan
import com.unifiedledger.ui.shell.LedgerLeaseDarkLedgerReadGateway
import com.unifiedledger.ui.shell.darkFocusedDayStateFrom
import com.unifiedledger.ui.shell.darkLedgerMillisUntilNextReportingDay
import com.unifiedledger.ui.shell.darkLedgerTodayPlan
import com.unifiedledger.ui.shell.darkMergeLedgerFlowItems
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** B06-12-03: bounded day reads page only one Asia/Shanghai natural day, leaving future rows intact. */
class DarkLedgerDayWindowReadTest {
    private val today = LocalDate(2026, 12, 17)
    private val december = YearMonth(2026, 12)
    private val november = YearMonth(2026, 11)

    @Test
    fun ledgerDayReadsTheBoundedDayPageAndTodayLocateAfterHistoricalMonth() =
        runBlocking {
            val dayStart = Instant.parse("2026-12-16T16:00:00Z") // 2026-12-17 00:00 Asia/Shanghai
            val todayRows =
                (0 until 201).map { index ->
                    darkLedgerReadExpenseRow(
                        id = "today-${index.toString().padStart(3, '0')}",
                        statisticsAt = Instant.fromEpochSeconds(dayStart.epochSeconds + index.toLong()),
                        amountMinor = 100L + index,
                        note = "today-$index",
                    )
                }
            val beforeDay = darkLedgerReadExpenseRow("before-day", Instant.parse("2026-12-16T15:59:59Z"), amountMinor = 999L, note = "before")
            val afterDay = darkLedgerReadExpenseRow("after-day", Instant.parse("2026-12-17T16:00:00Z"), amountMinor = 999L, note = "after")
            val futureStart = Instant.parse("2026-12-27T16:00:00Z") // 2026-12-28 local, later in the loaded month
            val futureRows =
                (0 until 200).map { index ->
                    darkLedgerReadExpenseRow(
                        id = "future-${index.toString().padStart(3, '0')}",
                        statisticsAt = Instant.fromEpochSeconds(futureStart.epochSeconds + index.toLong()),
                        amountMinor = 300L,
                        note = "future-$index",
                    )
                }
            val rows = listOf(beforeDay) + todayRows + listOf(afterDay) + futureRows
            val port = DarkLedgerReadFakeReadPort(rows)
            port.manualCreatedIds = rows.map { it.transactionId.value }.toSet()
            val gateway = LedgerLeaseDarkLedgerReadGateway(darkLedgerReadScopeFor(darkLedgerReadFacadeFor(port)))

            val historical = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(november)).data
            assertEquals(today, historical.today)
            assertEquals(november, historical.month)
            assertEquals(DarkLedgerTodayPlan.SwitchMonth(today), darkLedgerTodayPlan(historical, historical.items, today))

            val current = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(december)).data
            assertEquals(today, current.today)
            assertEquals(200, current.items.size)
            // Page one of the month is occupied by future-in-month rows; today is not loaded yet.
            assertTrue(current.items.none { it.statisticsDate == today })
            assertTrue(current.daySummariesKnown)
            val todaySnapshot = current.daySummaries.single { summary -> summary.date == today }
            assertEquals(201, todaySnapshot.transactionCount)
            assertEquals(DarkLedgerTodayPlan.ReadDayWindow(today), darkLedgerTodayPlan(current, current.items, today))

            val first = assertIs<DarkLedgerPageResult.Loaded>(gateway.loadLedgerDay(today, null))
            assertEquals(200, first.items.size)
            val firstCursor = assertNotNull(first.nextCursor)
            assertTrue(first.items.all { item -> item.statisticsDate == today })
            val loaded = assertIs<DarkFocusedDayState.Loaded>(darkFocusedDayStateFrom(today, first))
            assertEquals(200, loaded.items.size)
            assertEquals(firstCursor, loaded.nextCursor)

            val second = assertIs<DarkLedgerPageResult.Loaded>(gateway.loadLedgerDay(today, firstCursor))
            assertEquals(1, second.items.size)
            assertNull(second.nextCursor)
            assertEquals(today, second.items.single().statisticsDate)
            val merged = darkMergeLedgerFlowItems(first.items, second.items)
            assertEquals(201, merged.size)
            assertEquals(201, merged.map { it.transactionId }.distinct().size)
            assertEquals(todayRows.map { it.transactionId }.toSet(), merged.map { it.transactionId }.toSet())
            val allIds = merged.map { it.transactionId.value }.toSet()
            assertTrue("before-day" !in allIds && "after-day" !in allIds && "future-000" !in allIds)

            val emptyDay = LocalDate(2026, 12, 25)
            val empty = assertIs<DarkLedgerPageResult.Loaded>(gateway.loadLedgerDay(emptyDay, null))
            assertTrue(empty.items.isEmpty())
            assertNull(empty.nextCursor)
            assertEquals(DarkFocusedDayState.Empty(emptyDay), darkFocusedDayStateFrom(emptyDay, empty))
        }

    @Test
    fun liveReportingTodayFollowsTheLedgerClockAcrossShanghaiMidnightAndMonthBoundary() =
        runBlocking {
            var now = Instant.parse("2026-12-31T15:59:59Z") // 2026-12-31 23:59:59 Asia/Shanghai
            val clock = LedgerClock { now }
            val port = DarkLedgerReadFakeReadPort(emptyList())
            val gateway =
                LedgerLeaseDarkLedgerReadGateway(
                    darkLedgerReadScopeFor(darkLedgerReadFacadeFor(port, ledgerClock = clock)),
                )

            assertEquals(LocalDate(2026, 12, 31), gateway.currentReportingDate())
            assertEquals(1_000L, darkLedgerMillisUntilNextReportingDay(requireNotNull(gateway.reportingNow())))

            now = Instant.parse("2026-12-31T16:00:00Z") // 2027-01-01 00:00:00 Asia/Shanghai
            assertEquals(LocalDate(2027, 1, 1), gateway.currentReportingDate())
            assertEquals(86_400_000L, darkLedgerMillisUntilNextReportingDay(requireNotNull(gateway.reportingNow())))

            val loaded = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(null)).data
            assertEquals(YearMonth(2027, 1), loaded.month)
            assertEquals(LocalDate(2027, 1, 1), loaded.today)

            // Midday schedules the remaining half day to local midnight, never a polling interval.
            now = Instant.parse("2027-01-01T04:00:00Z") // 12:00 Asia/Shanghai
            assertEquals(43_200_000L, darkLedgerMillisUntilNextReportingDay(requireNotNull(gateway.reportingNow())))
        }
}
