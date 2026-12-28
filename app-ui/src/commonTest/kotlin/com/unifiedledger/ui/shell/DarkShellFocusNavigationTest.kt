package com.unifiedledger.ui.shell

import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DarkShellFocusNavigationTest {
    private val focusedDate = LocalDate(2024, 3, 15)
    private val targetMonth = YearMonth(2024, 3)
    private val laterMonth = YearMonth(2024, 5)

    @Test
    fun focusedDayMonthSyncSeedsMissingMonthButNeverOverridesANewerMonthNavigation() {
        assertEquals(DarkLedgerFocusMonthSync.None, darkLedgerFocusMonthSync(null, targetMonth))
        assertEquals(DarkLedgerFocusMonthSync.None, darkLedgerFocusMonthSync(focusedDate, targetMonth))
        assertEquals(
            DarkLedgerFocusMonthSync.RequestMonth(targetMonth),
            darkLedgerFocusMonthSync(focusedDate, requestedMonth = null),
        )
        // A newer month-only navigation must win; the stale focused day is cleared, not re-requested.
        assertEquals(
            DarkLedgerFocusMonthSync.ClearStaleFocus,
            darkLedgerFocusMonthSync(focusedDate, laterMonth),
        )
    }

    @Test
    fun terminalMonthFailureClearsOnlyTheFocusRequestThatBelongsToThatMonth() {
        assertFalse(darkLedgerShouldClearFocusOnMonthFailure(null, targetMonth))
        assertTrue(darkLedgerShouldClearFocusOnMonthFailure(focusedDate, targetMonth))
        assertTrue(darkLedgerShouldClearFocusOnMonthFailure(focusedDate, requestedMonth = null))
        assertFalse(darkLedgerShouldClearFocusOnMonthFailure(focusedDate, laterMonth))
    }

    @Test
    fun leavingTheLedgerTabClearsAnyPendingFocusedDay() {
        assertTrue(darkShellShouldClearLedgerFocusDate(DarkShellTab.CALENDAR, focusedDate))
        assertTrue(darkShellShouldClearLedgerFocusDate(DarkShellTab.ASSETS, focusedDate))
        assertFalse(darkShellShouldClearLedgerFocusDate(DarkShellTab.LEDGER, focusedDate))
        assertFalse(darkShellShouldClearLedgerFocusDate(DarkShellTab.CALENDAR, null))
    }

    @Test
    fun shellForegroundHeaderIsSuppressedWhileACalendarOverlayIsOpen() {
        assertTrue(darkShellForegroundHeaderVisible(showMineAvatar = true, calendarOverlayOpen = false))
        assertFalse(darkShellForegroundHeaderVisible(showMineAvatar = true, calendarOverlayOpen = true))
        assertFalse(darkShellForegroundHeaderVisible(showMineAvatar = false, calendarOverlayOpen = false))
        assertFalse(darkShellForegroundHeaderVisible(showMineAvatar = false, calendarOverlayOpen = true))
    }
}
