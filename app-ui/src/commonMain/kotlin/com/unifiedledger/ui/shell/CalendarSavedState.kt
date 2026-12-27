package com.unifiedledger.ui.shell

import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId

/**
 * Identity that scopes saved calendar UI state to one ledger and its recovery generation, so a
 * ledger switch or restore never re-injects another ledger's date, currency or scroll anchor.
 */
internal fun calendarSavedStateScope(
    ledgerId: LedgerId?,
    ledgerGenerationKey: Int,
): String = "${ledgerId?.value.orEmpty()}|$ledgerGenerationKey"

/** The saved selection restored under the current identity; values from another identity reset. */
internal data class CalendarRestoredSelection(
    val selectedDate: String?,
    val currencyCode: String?,
    val scrollIndex: Int,
    val scrollOffset: Int,
)

internal fun calendarRestoredSelection(
    savedScopeKey: String?,
    currentScopeKey: String,
    selectedDate: String?,
    currencyCode: String?,
    scrollIndex: Int,
    scrollOffset: Int,
): CalendarRestoredSelection =
    if (savedScopeKey == currentScopeKey) {
        CalendarRestoredSelection(
            selectedDate = selectedDate,
            currencyCode = currencyCode,
            scrollIndex = scrollIndex,
            scrollOffset = scrollOffset,
        )
    } else {
        CalendarRestoredSelection(
            selectedDate = null,
            currencyCode = null,
            scrollIndex = 0,
            scrollOffset = 0,
        )
    }

/**
 * Keeps the restored currency code while the controller still has no currency (the first month
 * load has not reconciled the pending code yet); once a currency exists it becomes the saved one.
 */
internal fun calendarPersistedCurrencyCode(
    controllerCurrency: CurrencyUnit?,
    savedCurrencyCode: String?,
): String? = controllerCurrency?.code ?: savedCurrencyCode

/** The visible amount fallback for an entry that carries no amount lines (e.g. failed reads). */
internal fun calendarEntryAmountAbsenceText(item: DarkLedgerEntryItem): String? = if (item.amountLines.isEmpty()) item.amountAbsenceText else null
