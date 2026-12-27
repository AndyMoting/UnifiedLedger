package com.unifiedledger.ui

import com.unifiedledger.ui.shell.CalendarRestoredSelection
import com.unifiedledger.ui.shell.calendarEntryAmountAbsenceText
import com.unifiedledger.ui.shell.calendarPersistedCurrencyCode
import com.unifiedledger.ui.shell.calendarRestoredSelection
import com.unifiedledger.ui.shell.calendarSavedStateScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class CalendarSavedStateTest {
    @Test
    fun savedCalendarScopeChangesWithLedgerAndRecoveryGeneration() {
        val scope = calendarSavedStateScope(darkInsightsLedgerId, ledgerGenerationKey = 1)
        assertEquals(scope, calendarSavedStateScope(darkInsightsLedgerId, ledgerGenerationKey = 1))
        assertNotEquals(scope, calendarSavedStateScope(darkInsightsOtherLedgerId, ledgerGenerationKey = 1))
        assertNotEquals(scope, calendarSavedStateScope(darkInsightsLedgerId, ledgerGenerationKey = 2))
        assertNotEquals(scope, calendarSavedStateScope(null, ledgerGenerationKey = 1))
        assertNotEquals(
            calendarSavedStateScope(null, ledgerGenerationKey = 1),
            calendarSavedStateScope(darkInsightsLedgerId, ledgerGenerationKey = 1),
        )
    }

    @Test
    fun restoredSelectionIsIgnoredWhenTheSavedScopeDoesNotMatchTheCurrentIdentity() {
        val current = calendarSavedStateScope(darkInsightsLedgerId, ledgerGenerationKey = 2)
        val stale = calendarSavedStateScope(darkInsightsLedgerId, ledgerGenerationKey = 1)
        val matching =
            calendarRestoredSelection(
                savedScopeKey = current,
                currentScopeKey = current,
                selectedDate = "2026-11-18",
                currencyCode = "USD",
                scrollIndex = 4,
                scrollOffset = 120,
            )
        assertEquals(CalendarRestoredSelection("2026-11-18", "USD", 4, 120), matching)

        val staleWithoutGeneration =
            calendarRestoredSelection(
                savedScopeKey = stale,
                currentScopeKey = current,
                selectedDate = "2026-11-18",
                currencyCode = "USD",
                scrollIndex = 4,
                scrollOffset = 120,
            )
        assertEquals(CalendarRestoredSelection(null, null, 0, 0), staleWithoutGeneration)

        val anotherLedger =
            calendarRestoredSelection(
                savedScopeKey = calendarSavedStateScope(darkInsightsOtherLedgerId, ledgerGenerationKey = 2),
                currentScopeKey = current,
                selectedDate = "2026-11-18",
                currencyCode = "USD",
                scrollIndex = 4,
                scrollOffset = 120,
            )
        assertEquals(CalendarRestoredSelection(null, null, 0, 0), anotherLedger)

        val fresh =
            calendarRestoredSelection(
                savedScopeKey = null,
                currentScopeKey = current,
                selectedDate = "2026-11-18",
                currencyCode = "USD",
                scrollIndex = 4,
                scrollOffset = 120,
            )
        assertEquals(CalendarRestoredSelection(null, null, 0, 0), fresh)
    }

    @Test
    fun restoredCurrencyCodeSurvivesUntilTheControllerHasACurrency() {
        assertEquals("USD", calendarPersistedCurrencyCode(controllerCurrency = null, savedCurrencyCode = "USD"))
        assertEquals("USD", calendarPersistedCurrencyCode(controllerCurrency = darkInsightsUsd, savedCurrencyCode = "USD"))
        assertEquals("CNY", calendarPersistedCurrencyCode(controllerCurrency = darkInsightsCny, savedCurrencyCode = "USD"))
        assertEquals("CNY", calendarPersistedCurrencyCode(controllerCurrency = darkInsightsCny, savedCurrencyCode = null))
        assertNull(calendarPersistedCurrencyCode(controllerCurrency = null, savedCurrencyCode = null))
    }

    @Test
    fun emptyAmountLinesFallBackToTheEntryAbsenceText() {
        val item = calendarEntryItem("tx-empty")
        assertNull(calendarEntryAmountAbsenceText(item))
        val missing = item.copy(amountLines = emptyList(), amountAbsenceText = "读取失败")
        assertEquals("读取失败", calendarEntryAmountAbsenceText(missing))
        val absentWithoutCopy = item.copy(amountLines = emptyList(), amountAbsenceText = null)
        assertNull(calendarEntryAmountAbsenceText(absentWithoutCopy))
    }
}
