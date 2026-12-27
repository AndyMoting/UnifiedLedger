package com.unifiedledger.ui

import com.unifiedledger.ui.shell.CalendarController
import com.unifiedledger.ui.shell.CalendarScreenState
import com.unifiedledger.ui.shell.CalendarScrollAnchor
import com.unifiedledger.ui.shell.DarkDateRulerNavigation
import com.unifiedledger.ui.shell.DarkDateRulerReleaseOutcome
import com.unifiedledger.ui.shell.DarkSwipeAxis
import com.unifiedledger.ui.shell.calendarApplyRequestedDate
import com.unifiedledger.ui.shell.darkDateRulerAnchor
import com.unifiedledger.ui.shell.darkDateRulerBounds
import com.unifiedledger.ui.shell.darkDateRulerDayWidthPx
import com.unifiedledger.ui.shell.darkDateRulerDragDayShift
import com.unifiedledger.ui.shell.darkDateRulerReleaseOutcome
import com.unifiedledger.ui.shell.darkDateRulerTapTarget
import com.unifiedledger.ui.shell.darkDateRulerTappedOffset
import com.unifiedledger.ui.shell.darkDecodeDateAnchor
import com.unifiedledger.ui.shell.darkEncodeDateAnchor
import com.unifiedledger.ui.shell.darkInitialDateRulerState
import com.unifiedledger.ui.shell.darkLastDayOfMonth
import com.unifiedledger.ui.shell.darkReturnToToday
import com.unifiedledger.ui.shell.darkStepDate
import com.unifiedledger.ui.shell.darkStepDateBounded
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkDateRulerTest {
    private val today = LocalDate(2026, 12, 17)
    private val currentMonth = YearMonth(2026, 12)
    private val selectable = listOf(YearMonth(2025, 11), YearMonth(2026, 12))

    @Test
    fun dateSteppingHandlesLeapYearsMonthEndsAndYearBoundaries() {
        assertEquals(LocalDate(2024, 2, 29), darkStepDate(LocalDate(2024, 2, 28), 1))
        assertEquals(LocalDate(2024, 3, 1), darkStepDate(LocalDate(2024, 2, 28), 2))
        assertEquals(LocalDate(2025, 3, 1), darkStepDate(LocalDate(2025, 2, 28), 1))
        assertEquals(LocalDate(2027, 1, 1), darkStepDate(LocalDate(2026, 12, 31), 1))
        assertEquals(LocalDate(2026, 12, 30), darkStepDate(LocalDate(2026, 12, 31), -1))
        assertEquals(LocalDate(2026, 12, 31), darkStepDate(LocalDate(2026, 12, 31), 0))
        assertEquals(LocalDate(2024, 2, 29), darkLastDayOfMonth(YearMonth(2024, 2)))
        assertEquals(LocalDate(2025, 2, 28), darkLastDayOfMonth(YearMonth(2025, 2)))

        val bounds = LocalDate(2026, 12, 1)..LocalDate(2027, 12, 31)
        assertEquals(LocalDate(2026, 12, 1), darkStepDateBounded(LocalDate(2026, 12, 1), -20, bounds))
        assertEquals(LocalDate(2027, 12, 31), darkStepDateBounded(LocalDate(2027, 12, 31), 20, bounds))
        assertEquals(LocalDate(2027, 1, 1), darkStepDateBounded(LocalDate(2026, 12, 31), 1, bounds))
    }

    @Test
    fun boundsSpanSelectableHistoryThroughTheNextCalendarYearAndIncludeToday() {
        val bounds = darkDateRulerBounds(selectable, today, currentMonth)
        assertEquals(LocalDate(2025, 11, 1), bounds.start)
        assertEquals(LocalDate(2027, 12, 31), bounds.endInclusive)
        assertTrue(today in bounds)
        assertTrue(LocalDate(2027, 1, 1) in bounds)
        assertEquals(LocalDate(2026, 12, 1), darkDateRulerBounds(emptyList(), today, currentMonth).start)
        assertEquals(today, darkReturnToToday(today, bounds))
        val oldBounds = LocalDate(2020, 1, 1)..LocalDate(2020, 12, 31)
        assertEquals(LocalDate(2020, 12, 31), darkReturnToToday(today, oldBounds))
        assertEquals(today, darkReturnToToday(today, null))
        assertEquals(today, darkDateRulerAnchor(currentMonth, today))
        assertEquals(LocalDate(2025, 11, 1), darkDateRulerAnchor(YearMonth(2025, 11), today))
    }

    @Test
    fun previewSweepNeverMovesLedgerMonthOrCommittedDateAndCanCrossYearBothWays() {
        val state =
            darkInitialDateRulerState(
                ledgerMonth = currentMonth,
                today = today,
                selectableMonths = selectable,
                currentMonth = currentMonth,
            )
        assertEquals(today, state.previewDate)
        assertEquals(today, state.committedDate)

        val sweepStart = LocalDate(2026, 12, 20)
        var dragged = state.previewTo(sweepStart)
        for (shift in 1..20) {
            dragged = dragged.dragToFrom(sweepStart, shift)
            assertEquals(currentMonth, dragged.ledgerMonth)
            assertEquals(today, dragged.committedDate)
            assertNull(dragged.pendingNavigation)
        }
        assertEquals(LocalDate(2027, 1, 9), dragged.previewDate)
        // Dragging back from the original start date returns without compounding offsets.
        assertEquals(sweepStart, dragged.dragToFrom(sweepStart, 0).previewDate)
        assertEquals(LocalDate(2026, 12, 31), dragged.dragToFrom(LocalDate(2027, 1, 1), -1).previewDate)
        // Preview across the boundary still never changes the ledger month.
        assertEquals(currentMonth, dragged.ledgerMonth)

        val historical =
            darkInitialDateRulerState(
                ledgerMonth = YearMonth(2025, 11),
                today = today,
                selectableMonths = selectable,
                currentMonth = currentMonth,
            )
        assertEquals(LocalDate(2025, 11, 1), historical.previewDate)
        assertEquals(LocalDate(2025, 11, 1), historical.committedDate)
    }

    @Test
    fun commitEmitsExactlyOnePendingNavigationAndConsumeClearsIt() {
        val initial =
            darkInitialDateRulerState(
                ledgerMonth = currentMonth,
                today = today,
                selectableMonths = selectable,
                currentMonth = currentMonth,
            )
        val target = LocalDate(2026, 12, 20)
        val previewed = initial.previewTo(target)
        val committed = previewed.tapPreview()
        val navigation = assertIs<DarkDateRulerNavigation.OpenCalendar>(committed.pendingNavigation)
        assertEquals(target, navigation.date)
        assertEquals(1L, navigation.sequence)
        assertEquals(target, committed.committedDate)
        assertEquals(target, committed.previewDate)
        assertEquals(currentMonth, committed.ledgerMonth)

        // A second commit/tap/confirm while a navigation is outstanding is ignored.
        val ignored = committed.commit(LocalDate(2026, 12, 21)).accessibilityConfirm().returnToToday()
        assertEquals(committed.pendingNavigation, ignored.pendingNavigation)
        assertEquals(target, ignored.committedDate)
        assertEquals(2L, ignored.nextNavigationSequence)

        val consumed = committed.consumeNavigation(1L)
        assertNull(consumed.pendingNavigation)
        // Consuming the same or an unknown sequence again is a no-op (recomposition safe).
        assertEquals(consumed, consumed.consumeNavigation(1L))
        assertEquals(consumed, consumed.consumeNavigation(99L))
        val next = consumed.previewTo(LocalDate(2026, 12, 22)).accessibilityConfirm()
        assertEquals(2L, assertIs<DarkDateRulerNavigation.OpenCalendar>(next.pendingNavigation).sequence)

        val todayState = initial.previewTo(target).previewTo(today).tapPreview()
        val locate = assertIs<DarkDateRulerNavigation.LocateToday>(todayState.pendingNavigation)
        assertEquals(today, locate.date)
        assertEquals(1L, locate.sequence)
        assertEquals(today, todayState.committedDate)
    }

    @Test
    fun cancelRestoresCommittedPreviewAndDropsPendingAction() {
        val initial =
            darkInitialDateRulerState(
                ledgerMonth = currentMonth,
                today = today,
                selectableMonths = selectable,
                currentMonth = currentMonth,
            )
        val committed = initial.previewTo(LocalDate(2026, 12, 20)).tapPreview()
        val previewedAway = committed.previewTo(LocalDate(2026, 12, 25))
        val cancelled = previewedAway.cancelDrag()
        assertEquals(LocalDate(2026, 12, 20), cancelled.previewDate)
        assertEquals(LocalDate(2026, 12, 20), cancelled.committedDate)
        assertNull(cancelled.pendingNavigation)

        val interrupted = committed.cancelDrag()
        assertEquals(LocalDate(2026, 12, 20), interrupted.previewDate)
        assertNull(interrupted.pendingNavigation)
        assertEquals(committed.committedDate, interrupted.committedDate)
        assertEquals(interrupted, interrupted.clearPendingNavigation())
        assertNull(interrupted.pendingNavigation)
    }

    @Test
    fun syncLedgerMonthKeepsSameMonthPreviewAndReanchorsNewMonthDroppingPending() {
        val bounds = darkDateRulerBounds(selectable, today, currentMonth)
        val state =
            darkInitialDateRulerState(
                ledgerMonth = currentMonth,
                today = today,
                selectableMonths = selectable,
                currentMonth = currentMonth,
            ).previewTo(LocalDate(2026, 12, 20))
        val same = state.syncLedgerMonth(currentMonth, today, bounds)
        assertEquals(state, same)
        assertEquals(LocalDate(2026, 12, 20), same.previewDate)

        val pending = state.commit(LocalDate(2026, 12, 20))
        val switched = pending.syncLedgerMonth(YearMonth(2025, 11), today, bounds)
        assertEquals(YearMonth(2025, 11), switched.ledgerMonth)
        assertEquals(LocalDate(2025, 11, 1), switched.previewDate)
        assertEquals(LocalDate(2025, 11, 1), switched.committedDate)
        assertNull(switched.pendingNavigation)
        assertEquals(pending.nextNavigationSequence, switched.nextNavigationSequence)
    }

    @Test
    fun accessibilityActionsAndDragSnapCoverBoundsAndDayWidthEdges() {
        val initial =
            darkInitialDateRulerState(
                ledgerMonth = currentMonth,
                today = today,
                selectableMonths = selectable,
                currentMonth = currentMonth,
            )
        assertEquals(LocalDate(2026, 12, 16), initial.accessibilityPreviousDay().previewDate)
        assertEquals(LocalDate(2026, 12, 18), initial.accessibilityNextDay().previewDate)
        val confirmed = initial.accessibilityNextDay().accessibilityConfirm()
        assertEquals(LocalDate(2026, 12, 18), confirmed.committedDate)
        assertEquals(LocalDate(2026, 12, 18), assertIs<DarkDateRulerNavigation.OpenCalendar>(confirmed.pendingNavigation).date)

        assertEquals(0, darkDateRulerDragDayShift(0f, 50f))
        assertEquals(2, darkDateRulerDragDayShift(-100f, 50f))
        assertEquals(-2, darkDateRulerDragDayShift(100f, 50f))
        assertEquals(0, darkDateRulerDragDayShift(-20f, 50f))
        assertEquals(1, darkDateRulerDragDayShift(-25f, 50f))
        assertEquals(0, darkDateRulerDragDayShift(30f, 0f))
        assertEquals(0, darkDateRulerDragDayShift(30f, -10f))

        val atStart = initial.previewTo(LocalDate(2025, 11, 1))
        val bounded = atStart.previewByDays(-5)
        assertEquals(LocalDate(2025, 11, 1), bounded.previewDate)
        val atEnd = initial.previewTo(LocalDate(2027, 12, 31))
        assertEquals(LocalDate(2027, 12, 31), atEnd.previewByDays(5).previewDate)
    }

    @Test
    fun dateAnchorEncodingRoundTripsAndRejectsMalformedText() {
        val date = LocalDate(2024, 2, 29)
        assertEquals("2024-02-29", darkEncodeDateAnchor(date))
        assertEquals(date, darkDecodeDateAnchor(darkEncodeDateAnchor(date)))
        assertNull(darkEncodeDateAnchor(null))
        assertNull(darkDecodeDateAnchor(null))
        assertNull(darkDecodeDateAnchor(""))
        assertNull(darkDecodeDateAnchor("   "))
        assertNull(darkDecodeDateAnchor("not-a-date"))
        assertNull(darkDecodeDateAnchor("2024-02-30"))
        assertEquals(date, darkDecodeDateAnchor("  2024-02-29  "))
    }

    @Test
    fun pointerReleaseOnlyCommitsAnUnconsumedStationaryTapAndCancelsAConsumedHorizontalDrag() {
        assertEquals(
            DarkDateRulerReleaseOutcome.COMMIT_PREVIEW,
            darkDateRulerReleaseOutcome(axis = null, consumed = false),
        )
        // A consumed up event means a parent or OS cancelled/intercepted the gesture: never commit.
        assertEquals(
            DarkDateRulerReleaseOutcome.FINISH_DRAG,
            darkDateRulerReleaseOutcome(axis = null, consumed = true),
        )
        assertEquals(
            DarkDateRulerReleaseOutcome.CANCEL_DRAG,
            darkDateRulerReleaseOutcome(axis = DarkSwipeAxis.Horizontal, consumed = true),
        )
        assertEquals(
            DarkDateRulerReleaseOutcome.FINISH_DRAG,
            darkDateRulerReleaseOutcome(axis = DarkSwipeAxis.Horizontal, consumed = false),
        )
        assertEquals(
            DarkDateRulerReleaseOutcome.FINISH_DRAG,
            darkDateRulerReleaseOutcome(axis = DarkSwipeAxis.Vertical, consumed = false),
        )
    }

    @Test
    fun tappedVisibleDateUsesMeasuredColumnWidthAndBoundsSoTomorrowCommitsTomorrow() {
        val initial =
            darkInitialDateRulerState(
                ledgerMonth = currentMonth,
                today = today,
                selectableMonths = selectable,
                currentMonth = currentMonth,
            )
        // 350px measured width = 7 columns of 50px, not the old hardcoded 64dp column.
        val width = 350f
        assertEquals(50f, darkDateRulerDayWidthPx(width))
        assertEquals(0f, darkDateRulerDayWidthPx(0f))
        assertEquals(0f, darkDateRulerDayWidthPx(-10f))
        assertEquals(-3, darkDateRulerTappedOffset(0f, width))
        assertEquals(-3, darkDateRulerTappedOffset(49.9f, width))
        assertEquals(-2, darkDateRulerTappedOffset(50f, width))
        assertEquals(0, darkDateRulerTappedOffset(175f, width))
        assertEquals(-3, darkDateRulerTappedOffset(25f, width))
        assertEquals(3, darkDateRulerTappedOffset(325f, width))
        assertNull(darkDateRulerTappedOffset(-1f, width))
        assertNull(darkDateRulerTappedOffset(width, width))
        assertNull(darkDateRulerTappedOffset(10f, 0f))
        assertNull(darkDateRulerTappedOffset(Float.NaN, width))

        val tomorrow = LocalDate(2026, 12, 18)
        val tappedTomorrow = assertNotNull(darkDateRulerTapTarget(initial, positionXPx = 225f, rulerWidthPx = width))
        assertEquals(tomorrow, tappedTomorrow)
        val committed = initial.commit(tappedTomorrow)
        assertEquals(tomorrow, committed.previewDate)
        assertEquals(tomorrow, committed.committedDate)
        assertEquals(DarkDateRulerNavigation.OpenCalendar(tomorrow, 1L), committed.pendingNavigation)
        // A center tap still commits the center preview.
        assertEquals(today, darkDateRulerTapTarget(initial, positionXPx = 175f, rulerWidthPx = width))

        // Columns whose date falls outside the ruler bounds never commit.
        val atBoundsEnd = initial.previewTo(LocalDate(2027, 12, 31))
        assertEquals(LocalDate(2027, 12, 30), darkDateRulerTapTarget(atBoundsEnd, positionXPx = 125f, rulerWidthPx = width))
        assertEquals(LocalDate(2027, 12, 31), darkDateRulerTapTarget(atBoundsEnd, positionXPx = 175f, rulerWidthPx = width))
        assertNull(darkDateRulerTapTarget(atBoundsEnd, positionXPx = 225f, rulerWidthPx = width))

        // Drag snapping uses the same measured column width: 60px columns at 420px ruler width.
        val widerWidth = 420f
        assertEquals(60f, darkDateRulerDayWidthPx(widerWidth))
        assertEquals(1, darkDateRulerDragDayShift(-60f, darkDateRulerDayWidthPx(widerWidth)))
        assertEquals(2, darkDateRulerDragDayShift(-120f, darkDateRulerDayWidthPx(widerWidth)))
        assertEquals(0, darkDateRulerDragDayShift(-29f, darkDateRulerDayWidthPx(widerWidth)))
        assertEquals(-1, darkDateRulerDragDayShift(60f, darkDateRulerDayWidthPx(widerWidth)))
    }

    @Test
    fun calendarApplyRequestedDateSelectsMonthAndDateAndPinsTheMonth() {
        val gateway = CalendarFakeGateway()
        val controller =
            CalendarController(
                gateway = gateway,
                initialMonth = YearMonth(2026, 12),
            )
        val state =
            CalendarScreenState(
                controller = controller,
                savedStateScope = "scope",
                initialDataVersion = 1,
                initialMonthAnchored = false,
                initialScrollAnchor = CalendarScrollAnchor(),
                persistScrollAnchor = {},
            )
        val requested = LocalDate(2027, 1, 15)
        calendarApplyRequestedDate(controller, state, requested)
        assertTrue(state.monthAnchored)
        assertEquals(YearMonth(2027, 1), controller.month)
        assertEquals(requested, controller.selectedDate)

        // The pinned month cannot be overwritten by ledger month seeding on return.
        assertFalse(state.seedMonthFromLedger(YearMonth(2026, 10)))
        assertEquals(YearMonth(2027, 1), controller.month)
        assertEquals(requested, controller.selectedDate)

        val later = LocalDate(2027, 1, 20)
        calendarApplyRequestedDate(controller, state, later)
        assertEquals(YearMonth(2027, 1), controller.month)
        assertEquals(later, controller.selectedDate)

        // Cross-month request again switches month and clears then selects the target date.
        val historical = LocalDate(2025, 11, 3)
        calendarApplyRequestedDate(controller, state, historical)
        assertEquals(YearMonth(2025, 11), controller.month)
        assertEquals(historical, controller.selectedDate)
    }
}
