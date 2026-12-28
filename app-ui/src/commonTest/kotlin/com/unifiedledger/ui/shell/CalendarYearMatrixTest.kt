package com.unifiedledger.ui.shell

import com.unifiedledger.application.P806CalendarDayView
import com.unifiedledger.application.P806Window
import com.unifiedledger.application.YearPresence
import com.unifiedledger.ui.CalendarFakeGateway
import com.unifiedledger.ui.shell.CalendarReadFailure
import com.unifiedledger.ui.shell.CalendarReadGateway
import com.unifiedledger.ui.shell.CalendarReadResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CalendarYearMatrixTest {
    @Test
    fun leapYearHas366CellsAcrossTwelveMonthsAndCommonYearHas365() {
        val active = setOf(LocalDate(2024, 2, 29), LocalDate(2024, 12, 31))
        val grids = calendarYearMonthGrids(2024, active)
        assertEquals(12, grids.size)
        assertEquals((1..12).toList(), grids.map { grid -> grid.month })
        assertEquals(366, grids.sumOf { grid -> grid.days.size })
        assertEquals(366, calendarYearTotalDays(2024))
        assertEquals(365, calendarYearTotalDays(2023))
        val february = grids.first { grid -> grid.month == 2 }
        assertEquals(29, february.days.size)
        assertTrue(february.days.last().active)
        assertEquals(LocalDate(2024, 2, 29), february.days.last().date)
        val december = grids.first { grid -> grid.month == 12 }
        assertTrue(december.days.last().active)
        assertEquals(LocalDate(2024, 12, 31), december.days.last().date)
        assertEquals(365, calendarYearMonthGrids(2023, emptySet()).sumOf { grid -> grid.days.size })
        assertEquals(
            366,
            grids.sumOf { grid ->
                grid.days
                    .map { it.date }
                    .toSet()
                    .size
            },
        )
        grids.forEach { grid ->
            grid.days.forEach { cell -> assertEquals(2024, cell.date.year) }
        }
    }

    @Test
    fun weekRowsAreMondayFirstPaddedAndEveryDateAppearsExactlyOnce() {
        val grids = calendarYearMonthGrids(2024, emptySet())
        val february = grids.first { grid -> grid.month == 2 }
        val weeks = calendarYearWeekRows(february.days)
        assertTrue(weeks.isNotEmpty())
        assertTrue(weeks.all { week -> week.size == 7 })
        // 2024-02-01 is a Thursday: Monday-first row has 3 leading empty cells.
        assertNull(weeks.first()[0])
        assertNull(weeks.first()[1])
        assertNull(weeks.first()[2])
        assertEquals(LocalDate(2024, 2, 1), weeks.first()[3]?.date)
        val dates = weeks.flatMap { week -> week.mapNotNull { cell -> cell?.date } }
        assertEquals(29, dates.size)
        assertEquals(29, dates.toSet().size)
        assertEquals(LocalDate(2024, 2, 29), dates.last())
    }

    @Test
    fun activeDotsAreBinaryOnlyWithIdenticalSizeAndPresenceColourSelection() {
        val grids = calendarYearMonthGrids(2024, setOf(LocalDate(2024, 1, 1), LocalDate(2024, 12, 31)))
        val activeCells = grids.flatMap { grid -> grid.days }.filter { cell -> cell.active }
        assertEquals(2, activeCells.size)
        val activeAppearances = activeCells.map(::calendarYearDotAppearance)
        assertEquals(1, activeAppearances.map { appearance -> appearance.sizeDp }.toSet().size)
        assertEquals(1, activeAppearances.map { appearance -> appearance.active }.toSet().size)
        assertTrue(activeAppearances.all { appearance -> appearance.active })
        val inactiveCells = grids.flatMap { grid -> grid.days }.filter { cell -> !cell.active }
        val inactiveAppearances = inactiveCells.map(::calendarYearDotAppearance)
        assertTrue(inactiveAppearances.all { appearance -> !appearance.active })
        assertEquals(CALENDAR_YEAR_DOT_SIZE_DP, activeAppearances.first().sizeDp)
        assertEquals(
            activeAppearances.first().sizeDp,
            inactiveAppearances.first().sizeDp,
            "inactive and active dots share the same size; only the active colour role differs",
        )
    }

    @Test
    fun accessibilityTextsDescribeMonthsDaysAndRespectPrivacyMasking() {
        val leap = CalendarYearDayCell(date = LocalDate(2024, 2, 29), active = true)
        val quiet = CalendarYearDayCell(date = LocalDate(2024, 2, 28), active = false)
        assertEquals("2024年2月29日，有账", calendarYearDayAccessibilityText(leap))
        assertEquals("2024年2月28日，无账", calendarYearDayAccessibilityText(quiet))
        assertTrue(calendarYearMonthAccessibilityText(2024, 2, activeCount = 3, privacyHidden = false).contains("有账 3 天"))
        val masked = calendarYearMonthAccessibilityText(2024, 2, activeCount = 3, privacyHidden = true)
        assertTrue(masked.contains("金额已隐藏"))
        assertFalse(masked.contains("3"))
        assertFalse(masked.contains("天"))
    }

    @Test
    fun yearStepperClampsAtCivilRangeBounds() {
        assertEquals(1, calendarYearPrevious(1))
        assertEquals(9998, calendarYearNext(9998))
        assertEquals(2025, calendarYearPrevious(2026))
        assertEquals(2027, calendarYearNext(2026))
        assertEquals(1, calendarYearMonthForFirstVisibleItem(0))
        assertEquals(3, calendarYearMonthForFirstVisibleItem(2))
        assertEquals(12, calendarYearMonthForFirstVisibleItem(11))
        assertEquals(12, calendarYearMonthForFirstVisibleItem(99))
    }

    @Test
    fun cancelledYearLoadReleasesItsLoadingEntrySoReopeningCanReloadCleanly() =
        runBlocking {
            val gateway = YearPresenceFakeGateway()
            val gate2026 = CompletableDeferred<Unit>()
            gateway.answer = { year ->
                if (year == 2026) {
                    gate2026.await()
                    CalendarReadResult.Ready(YearPresence(year, setOf(LocalDate(2026, 1, 1))))
                } else {
                    CalendarReadResult.Ready(YearPresence(year, setOf(LocalDate(year, 5, 5))))
                }
            }
            val controller = CalendarYearPresenceController(gateway)
            controller.onDataVersionChanged(1)
            val inFlight = launch { controller.load(2026) }
            yield()
            assertEquals(CalendarYearReadState.Loading(2026), controller.stateFor(2026))
            inFlight.cancelAndJoin()
            assertNull(controller.stateFor(2026), "a cancelled Loading entry must be removed instead of poisoning the cache")
            controller.load(2025)
            assertTrue(LocalDate(2025, 5, 5) in assertIs<CalendarYearReadState.Ready>(controller.stateFor(2025)).presence.dates)
            gateway.answer = { year -> CalendarReadResult.Ready(YearPresence(year, setOf(LocalDate(year, 1, 2)))) }
            controller.load(2026)
            val reloaded = assertIs<CalendarYearReadState.Ready>(controller.stateFor(2026))
            assertTrue(LocalDate(2026, 1, 2) in reloaded.presence.dates, "reopening 2026 after cancellation must issue a fresh read")
        }

    @Test
    fun cancelledMatrixLoadSignalsSelectedDayReloadThroughCancellationVersion() =
        runBlocking {
            val gateway = YearPresenceFakeGateway()
            val gate2026 = CompletableDeferred<Unit>()
            gateway.answer = { year ->
                if (year == 2026 && gateway.calls.size == 1) {
                    gate2026.await()
                    CalendarReadResult.Ready(YearPresence(year, setOf(LocalDate(2026, 1, 1))))
                } else {
                    CalendarReadResult.Ready(YearPresence(year, setOf(LocalDate(year, 6, 1))))
                }
            }
            val controller = CalendarYearPresenceController(gateway)
            controller.onDataVersionChanged(1)
            assertEquals(0, controller.cancellationVersion)
            // The matrix overlay owns the shared in-flight 2026 load.
            val matrixLoad = launch { controller.load(2026) }
            yield()
            assertEquals(CalendarYearReadState.Loading(2026), controller.stateFor(2026))
            // The selected-day effect dedupes against the matrix's Loading entry and returns.
            controller.load(2026)
            assertEquals(1, gateway.calls.size, "selected-day effect must not issue a duplicate read while the matrix owns Loading")
            assertEquals(0, controller.cancellationVersion)
            // Dismissing the matrix cancels the matrix-owned load and evicts its Loading entry.
            matrixLoad.cancelAndJoin()
            assertNull(controller.stateFor(2026))
            assertEquals(1, controller.cancellationVersion, "evicting a cancelled Loading entry must signal dependent effects")
            // The reactive signal restarts the selected-day effect, which issues a fresh read.
            controller.load(2026)
            val reloaded = assertIs<CalendarYearReadState.Ready>(controller.stateFor(2026))
            assertEquals(2, gateway.calls.size, "matrix cancellation must trigger a fresh selected-day read")
            assertTrue(LocalDate(2026, 6, 1) in reloaded.presence.dates)
        }

    @Test
    fun controllerReadsEachYearOnceDistinguishesFailureFromEmptyAndForcesRetry() =
        runBlocking {
            val gateway = YearPresenceFakeGateway()
            val controller = CalendarYearPresenceController(gateway)
            controller.onDataVersionChanged(1)
            gateway.answer = { year -> CalendarReadResult.Ready(YearPresence(year = year, dates = emptySet())) }
            controller.load(2026)
            assertIs<CalendarYearReadState.Ready>(controller.stateFor(2026))
            assertEquals(emptySet(), (controller.stateFor(2026) as CalendarYearReadState.Ready).presence.dates)
            controller.load(2026)
            assertEquals(1, gateway.calls.size)

            gateway.answer = { _ -> CalendarReadResult.Failed(CalendarReadFailure.READ_FAILED) }
            controller.load(2027)
            assertIs<CalendarYearReadState.Failed>(controller.stateFor(2027))
            controller.load(2027)
            assertEquals(2, gateway.calls.size, "a non-forced retry of a failed year is not a hot loop")
            gateway.answer = { year -> CalendarReadResult.Ready(YearPresence(year, setOf(LocalDate(year, 1, 2)))) }
            controller.load(2027, force = true)
            val retried = assertIs<CalendarYearReadState.Ready>(controller.stateFor(2027))
            assertTrue(LocalDate(2027, 1, 2) in retried.presence.dates)
            assertEquals(3, gateway.calls.size)
        }

    @Test
    fun controllerDiscardsStaleResponsesOnClearAndDataVersionChange() =
        runBlocking {
            val gateway = YearPresenceFakeGateway()
            val gate = CompletableDeferred<Unit>()
            gateway.answer = { year ->
                gate.await()
                CalendarReadResult.Ready(YearPresence(year, setOf(LocalDate(year, 3, 4))))
            }
            val controller = CalendarYearPresenceController(gateway)
            val job =
                launch {
                    controller.load(2026)
                }
            yield()
            assertEquals(CalendarYearReadState.Loading(2026), controller.stateFor(2026))
            controller.clear()
            gate.complete(Unit)
            job.join()
            assertNull(controller.stateFor(2026), "a cleared response must never land")

            gateway.answer = { year -> CalendarReadResult.Ready(YearPresence(year, emptySet())) }
            controller.onDataVersionChanged(1)
            controller.load(2026)
            assertIs<CalendarYearReadState.Ready>(controller.stateFor(2026))
            controller.onDataVersionChanged(1)
            assertIs<CalendarYearReadState.Ready>(controller.stateFor(2026))
            controller.onDataVersionChanged(2)
            assertNull(controller.stateFor(2026))
        }

    @Test
    fun controllerMapsMissingGatewayInvalidPayloadAndCancellationCorrectly() =
        runBlocking {
            val missing = CalendarYearPresenceController(null)
            missing.load(2026)
            assertIs<CalendarYearReadState.Failed>(missing.stateFor(2026))

            val mismatchGateway = YearPresenceFakeGateway()
            mismatchGateway.answer = { year -> CalendarReadResult.Ready(YearPresence(year - 1, emptySet())) }
            val mismatch = CalendarYearPresenceController(mismatchGateway)
            mismatch.load(2026)
            assertIs<CalendarYearReadState.Failed>(mismatch.stateFor(2026))

            val cancelGateway = YearPresenceFakeGateway()
            cancelGateway.answer = { _ -> throw CancellationException("effect cancelled") }
            val cancelling = CalendarYearPresenceController(cancelGateway)
            assertFailsWith<CancellationException> {
                cancelling.load(2026)
            }
            assertNull(cancelling.stateFor(2026), "a cancelled load must not leave a Loading tombstone behind")
            Unit
        }

    @Test
    fun transferOnlyNoticeIsSelectedOnlyForAKnownActiveDayWithZeroOrdinaryContributions() {
        assertEquals("该日有账户变动 · 查看流水", CALENDAR_YEAR_ONLY_TRANSFERS_TEXT)
        val date = LocalDate(2026, 4, 12)
        val presence = YearPresence(2026, setOf(date))
        val day = P806CalendarDayView(date = date, window = P806Window(1L, 2L), currencies = emptyList(), transactionCount = 0)
        assertTrue(calendarDayIsTransferOnly(day, presence, date))
        assertFalse(calendarDayIsTransferOnly(day.copy(transactionCount = 1), presence, date))
        assertFalse(calendarDayIsTransferOnly(day, YearPresence(2026, emptySet()), date))
        assertFalse(calendarDayIsTransferOnly(day, null, date))
        assertFalse(calendarDayIsTransferOnly(null, presence, date))
        assertFalse(calendarDayIsTransferOnly(day.copy(date = LocalDate(2026, 4, 13)), presence, date))
        assertFalse(calendarDayIsTransferOnly(day, presence, LocalDate(2026, 4, 13)))
    }

    @Test
    fun matrixDateTapAppliesRequestedDateAndPreservesSelectedYearMonth() {
        val gateway = CalendarFakeGateway()
        val controller = CalendarController(gateway, initialMonth = YearMonth(2026, 1))
        val state =
            CalendarScreenState(
                controller = controller,
                savedStateScope = "scope",
                initialDataVersion = 0,
                initialMonthAnchored = false,
                initialScrollAnchor = CalendarScrollAnchor(),
                persistScrollAnchor = {},
            )
        val target = LocalDate(2024, 2, 29)
        calendarApplyRequestedDate(controller, state, target)
        assertTrue(state.monthAnchored)
        assertEquals(YearMonth(2024, 2), controller.month)
        assertEquals(target, controller.selectedDate)
        assertNull(state.scrollAnchor.dataVersion)
        // Tapping another day in the same preserved year keeps that year.
        val second = LocalDate(2024, 12, 31)
        calendarApplyRequestedDate(controller, state, second)
        assertEquals(YearMonth(2024, 12), controller.month)
        assertEquals(second, controller.selectedDate)
    }

    private class YearPresenceFakeGateway : CalendarReadGateway {
        override val available: Boolean = true
        val calls = mutableListOf<Int>()
        var answer: suspend (Int) -> CalendarReadResult<YearPresence> = { year ->
            CalendarReadResult.Ready(YearPresence(year, emptySet()))
        }

        override suspend fun loadYearPresence(year: Int): CalendarReadResult<YearPresence> {
            calls += year
            return answer(year)
        }
    }
}
