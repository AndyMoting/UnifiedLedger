package com.unifiedledger.ui

import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.shell.CalendarController
import com.unifiedledger.ui.shell.CalendarPersistedCurrency
import com.unifiedledger.ui.shell.CalendarReadResult
import com.unifiedledger.ui.shell.CalendarRestoredMonth
import com.unifiedledger.ui.shell.CalendarRestoredSelection
import com.unifiedledger.ui.shell.CalendarScreenState
import com.unifiedledger.ui.shell.CalendarScrollAnchor
import com.unifiedledger.ui.shell.calendarApplyRequestedDate
import com.unifiedledger.ui.shell.calendarEntryAmountAbsenceText
import com.unifiedledger.ui.shell.calendarInitialMonth
import com.unifiedledger.ui.shell.calendarPersistedCurrency
import com.unifiedledger.ui.shell.calendarPersistedCurrencyCode
import com.unifiedledger.ui.shell.calendarPersistedCurrencyPreference
import com.unifiedledger.ui.shell.calendarResolveAxisCurrency
import com.unifiedledger.ui.shell.calendarRestorableScrollAnchor
import com.unifiedledger.ui.shell.calendarRestoredSelection
import com.unifiedledger.ui.shell.calendarSavedStateScope
import com.unifiedledger.ui.shell.darkDecodeMonthAnchor
import com.unifiedledger.ui.shell.darkEncodeMonthAnchor
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
        assertEquals(
            CalendarRestoredSelection(
                selectedDate = "2026-11-18",
                currencyCode = "USD",
                scrollIndex = 4,
                scrollOffset = 120,
            ),
            matching,
        )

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

        val precise =
            calendarRestoredSelection(
                savedScopeKey = current,
                currentScopeKey = current,
                selectedDate = "2026-11-18",
                currencyCode = "USD",
                currencyPrecision = 0,
                scrollIndex = 4,
                scrollOffset = 120,
                scrollDataVersion = 9,
            )
        assertEquals(
            CalendarRestoredSelection(
                selectedDate = "2026-11-18",
                currencyCode = "USD",
                scrollIndex = 4,
                scrollOffset = 120,
                currencyPrecision = 0,
                scrollDataVersion = 9,
            ),
            precise,
        )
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

    @Test
    fun persistedCurrencyKeepsPrecisionIdentity() {
        assertEquals(
            CalendarPersistedCurrency("USD", 0),
            calendarPersistedCurrency(controllerCurrency = null, savedCurrencyCode = "USD", savedCurrencyPrecision = 0),
        )
        assertEquals(
            CalendarPersistedCurrency("USD", 0),
            calendarPersistedCurrency(controllerCurrency = darkInsightsCny, savedCurrencyCode = "USD", savedCurrencyPrecision = 0),
        )
        assertNull(calendarPersistedCurrency(controllerCurrency = null, savedCurrencyCode = null, savedCurrencyPrecision = null))
    }

    @Test
    fun axisResolutionRequiresExactPrecisionWhenPresent() {
        val axis = listOf(darkInsightsCny, CurrencyUnit("CNY", 0))
        assertEquals(darkInsightsCny, calendarResolveAxisCurrency(axis, "CNY", 2))
        assertEquals(CurrencyUnit("CNY", 0), calendarResolveAxisCurrency(axis, "CNY", 0))
        assertNull(calendarResolveAxisCurrency(axis, "CNY", 3))
        assertNull(calendarResolveAxisCurrency(axis, "USD", 2))
        assertEquals(darkInsightsCny, calendarResolveAxisCurrency(axis, "CNY", null))
    }

    @Test
    fun monthAnchorCodecRoundTripsAndRejectsInvalidValues() {
        assertNull(darkEncodeMonthAnchor(null))
        assertNull(darkDecodeMonthAnchor(null))
        assertNull(darkDecodeMonthAnchor(""))
        assertNull(darkDecodeMonthAnchor("2026-13"))
        assertNull(darkDecodeMonthAnchor("not-a-month"))
        val month = YearMonth(2026, 11)
        assertEquals("2026-11", darkEncodeMonthAnchor(month))
        assertEquals(month, darkDecodeMonthAnchor(darkEncodeMonthAnchor(month)))
    }

    @Test
    fun scrollAnchorRestoresOnlyForMatchingVersionAndLoadedRange() {
        val anchor = CalendarScrollAnchor(index = 2, offset = 12, dataVersion = 7)
        assertEquals(anchor, calendarRestorableScrollAnchor(anchor, currentDataVersion = 7, loadedItemCount = 3, settled = true))
        assertNull(calendarRestorableScrollAnchor(anchor, currentDataVersion = 8, loadedItemCount = 3, settled = true))
        assertNull(calendarRestorableScrollAnchor(anchor, currentDataVersion = 7, loadedItemCount = 2, settled = true))
        assertNull(calendarRestorableScrollAnchor(anchor, currentDataVersion = 7, loadedItemCount = 0, settled = true))
        assertNull(calendarRestorableScrollAnchor(anchor, currentDataVersion = 7, loadedItemCount = 3, settled = false))
        assertNull(calendarRestorableScrollAnchor(CalendarScrollAnchor(), currentDataVersion = 7, loadedItemCount = 3, settled = true))
    }

    @Test
    fun requestedDateNavigationClearsTheSavedScrollAnchorSoItNeverJumpsBack() {
        val gateway = CalendarFakeGateway()
        val controller = CalendarController(gateway, initialMonth = YearMonth(2026, 11))
        var persisted: CalendarScrollAnchor? = null
        val state =
            CalendarScreenState(
                controller = controller,
                savedStateScope = "scope",
                initialDataVersion = 3,
                initialMonthAnchored = false,
                initialScrollAnchor = CalendarScrollAnchor(index = 8, offset = 40, dataVersion = 3),
                persistScrollAnchor = { anchor -> persisted = anchor },
            )
        assertEquals(CalendarScrollAnchor(8, 40, 3), state.scrollAnchor)

        val requested = LocalDate(2026, 12, 18)
        calendarApplyRequestedDate(controller, state, requested)

        assertEquals(requested, controller.selectedDate)
        assertEquals(YearMonth(2026, 12), controller.month)
        assertEquals(CalendarScrollAnchor(), state.scrollAnchor)
        assertEquals(CalendarScrollAnchor(), persisted)
        // A cleared anchor has no deep item to restore once the requested date settles.
        assertNull(
            calendarRestorableScrollAnchor(
                anchor = state.scrollAnchor,
                currentDataVersion = 3,
                loadedItemCount = 12,
                settled = true,
            ),
        )
    }

    @Test
    fun screenStateSeedsOnlyOnceAndInvalidatesAfterCrossTabWrite() {
        val gateway = CalendarFakeGateway()
        val controller = CalendarController(gateway, initialMonth = YearMonth(2026, 11))
        var persisted: CalendarScrollAnchor? = null
        val state =
            CalendarScreenState(
                controller = controller,
                savedStateScope = "scope",
                initialDataVersion = 1,
                initialMonthAnchored = false,
                initialScrollAnchor = CalendarScrollAnchor(),
                persistScrollAnchor = { anchor -> persisted = anchor },
            )
        assertEquals(true, state.seedMonthFromLedger(YearMonth(2026, 9)))
        assertEquals(YearMonth(2026, 9), controller.month)
        assertEquals(false, state.seedMonthFromLedger(YearMonth(2026, 10)))
        assertEquals(YearMonth(2026, 9), controller.month)

        state.recordScrollAnchor(index = 4, offset = 20, version = 1)
        assertEquals(CalendarScrollAnchor(4, 20, 1), state.scrollAnchor)
        assertEquals(state.scrollAnchor, persisted)
        assertEquals(true, state.observeDataVersion(2))
        assertEquals(CalendarScrollAnchor(), state.scrollAnchor)
        assertEquals(CalendarScrollAnchor(), persisted)
        assertEquals(false, state.observeDataVersion(2))
    }

    @Test
    fun restoredCalendarStateIsDiscardedUnlessItsOriginScopeMatches() {
        val current = calendarSavedStateScope(darkInsightsLedgerId, ledgerGenerationKey = 2)
        val matching =
            calendarRestoredSelection(
                savedScopeKey = current,
                currentScopeKey = current,
                selectedDate = "2026-11-18",
                currencyCode = "USD",
                scrollIndex = 4,
                scrollOffset = 120,
                currencyPrecision = 0,
                scrollDataVersion = 9,
                monthYear = 2026,
                monthNumber = 11,
                modeName = "INCOME",
                monthAnchored = true,
            )
        assertEquals(
            CalendarRestoredSelection(
                selectedDate = "2026-11-18",
                currencyCode = "USD",
                scrollIndex = 4,
                scrollOffset = 120,
                currencyPrecision = 0,
                scrollDataVersion = 9,
                monthYear = 2026,
                monthNumber = 11,
                modeName = "INCOME",
                monthAnchored = true,
            ),
            matching,
        )

        val mismatched =
            calendarRestoredSelection(
                savedScopeKey = calendarSavedStateScope(darkInsightsOtherLedgerId, ledgerGenerationKey = 2),
                currentScopeKey = current,
                selectedDate = "2026-11-18",
                currencyCode = "USD",
                scrollIndex = 4,
                scrollOffset = 120,
                currencyPrecision = 0,
                scrollDataVersion = 9,
                monthYear = 2026,
                monthNumber = 11,
                modeName = "INCOME",
                monthAnchored = true,
            )
        assertEquals(CalendarRestoredSelection(null, null, 0, 0), mismatched)
        assertNull(mismatched.monthYear)
        assertNull(mismatched.monthNumber)
        assertNull(mismatched.modeName)
        assertNull(mismatched.currencyPrecision)
        assertNull(mismatched.scrollDataVersion)
        assertFalse(mismatched.monthAnchored)

        val generationMismatch =
            calendarRestoredSelection(
                savedScopeKey = calendarSavedStateScope(darkInsightsLedgerId, ledgerGenerationKey = 1),
                currentScopeKey = current,
                selectedDate = "2026-11-18",
                currencyCode = "USD",
                scrollIndex = 4,
                scrollOffset = 120,
                currencyPrecision = 0,
                scrollDataVersion = 9,
                monthYear = 2026,
                monthNumber = 11,
                modeName = "INCOME",
                monthAnchored = true,
            )
        assertEquals(CalendarRestoredSelection(null, null, 0, 0), generationMismatch)
    }

    @Test
    fun unanchoredSavedMonthDoesNotBlockLedgerSeedingAfterRecreation() {
        val fallbackMonth = YearMonth(2026, 12)
        val ledgerMonth = YearMonth(2026, 9)
        val unanchored =
            calendarInitialMonth(
                restoredMonth = YearMonth(2026, 11),
                restoredMonthAnchored = false,
                ledgerActiveMonth = ledgerMonth,
                fallbackMonth = fallbackMonth,
            )
        assertEquals(CalendarRestoredMonth(month = ledgerMonth, anchored = false), unanchored)

        val gateway = CalendarFakeGateway()
        val controller = CalendarController(gateway, initialMonth = unanchored.month)
        val state =
            CalendarScreenState(
                controller = controller,
                savedStateScope = "scope",
                initialDataVersion = 1,
                initialMonthAnchored = unanchored.anchored,
                initialScrollAnchor = CalendarScrollAnchor(),
                persistScrollAnchor = {},
            )
        assertTrue(state.seedMonthFromLedger(ledgerMonth))
        assertEquals(ledgerMonth, controller.month)
        assertTrue(state.monthAnchored)

        val anchored =
            calendarInitialMonth(
                restoredMonth = YearMonth(2026, 11),
                restoredMonthAnchored = true,
                ledgerActiveMonth = ledgerMonth,
                fallbackMonth = fallbackMonth,
            )
        assertEquals(CalendarRestoredMonth(month = YearMonth(2026, 11), anchored = true), anchored)
        val anchoredController = CalendarController(gateway, initialMonth = anchored.month)
        val anchoredState =
            CalendarScreenState(
                controller = anchoredController,
                savedStateScope = "scope",
                initialDataVersion = 1,
                initialMonthAnchored = anchored.anchored,
                initialScrollAnchor = CalendarScrollAnchor(),
                persistScrollAnchor = {},
            )
        assertFalse(anchoredState.seedMonthFromLedger(ledgerMonth))
        assertEquals(YearMonth(2026, 11), anchoredController.month)
    }

    @Test
    fun persistedCurrencyPreferenceKeepsExplicitIdentitySeparateFromFallback() {
        assertEquals(CalendarPersistedCurrency("USD", 2), calendarPersistedCurrencyPreference("USD", 2))
        assertEquals(CalendarPersistedCurrency("CNY", 0), calendarPersistedCurrencyPreference("CNY", 0))
        assertNull(calendarPersistedCurrencyPreference(null, null))
        assertNull(calendarPersistedCurrencyPreference(null, 2))
    }

    @Test
    fun retainedReadyControllerSkipsReloadOnlyForMatchingIdentityVersionAndMonth() =
        runBlocking {
            val month = YearMonth(2026, 11)
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { requested ->
                CalendarReadResult.Ready(calendarViewWithCurrencies(requested, listOf(darkInsightsCny)))
            }
            val scope = calendarSavedStateScope(darkInsightsLedgerId, ledgerGenerationKey = 0)
            val controller = CalendarController(gateway, initialMonth = month)
            val state =
                CalendarScreenState(
                    controller = controller,
                    savedStateScope = scope,
                    initialDataVersion = 3,
                    initialMonthAnchored = false,
                    initialScrollAnchor = CalendarScrollAnchor(),
                    persistScrollAnchor = {},
                )
            assertTrue(state.shouldReloadMonth(month, dataVersion = 3), "loading controller must reload")
            controller.loadMonth()
            assertFalse(state.shouldReloadMonth(month, dataVersion = 3), "ready unchanged controller must skip")
            assertTrue(state.shouldReloadMonth(month, dataVersion = 4), "changed data version must reload")
            assertTrue(state.shouldReloadMonth(YearMonth(2026, 12), dataVersion = 3), "changed month must reload")

            controller.updateIdentity(darkInsightsOtherLedgerId, 1L)
            assertTrue(state.shouldReloadMonth(month, dataVersion = 3), "changed ledger/generation must reload")
            controller.loadMonth()
            assertTrue(state.shouldReloadMonth(month, dataVersion = 3), "identity no longer matches the retained state")
        }
}
