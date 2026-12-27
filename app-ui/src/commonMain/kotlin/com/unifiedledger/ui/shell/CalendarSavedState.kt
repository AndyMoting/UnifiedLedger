package com.unifiedledger.ui.shell

import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import kotlinx.datetime.YearMonth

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
    val currencyPrecision: Int? = null,
    val scrollDataVersion: Int? = null,
    val monthYear: Int? = null,
    val monthNumber: Int? = null,
    val modeName: String? = null,
    val monthAnchored: Boolean = false,
)

internal fun calendarRestoredSelection(
    savedScopeKey: String?,
    currentScopeKey: String,
    selectedDate: String?,
    currencyCode: String?,
    scrollIndex: Int,
    scrollOffset: Int,
    currencyPrecision: Int? = null,
    scrollDataVersion: Int? = null,
    monthYear: Int? = null,
    monthNumber: Int? = null,
    modeName: String? = null,
    monthAnchored: Boolean = false,
): CalendarRestoredSelection =
    if (savedScopeKey == currentScopeKey) {
        CalendarRestoredSelection(
            selectedDate = selectedDate,
            currencyCode = currencyCode,
            scrollIndex = scrollIndex,
            scrollOffset = scrollOffset,
            currencyPrecision = currencyPrecision,
            scrollDataVersion = scrollDataVersion,
            monthYear = monthYear,
            monthNumber = monthNumber,
            modeName = modeName,
            monthAnchored = monthAnchored,
        )
    } else {
        CalendarRestoredSelection(
            selectedDate = null,
            currencyCode = null,
            scrollIndex = 0,
            scrollOffset = 0,
            currencyPrecision = null,
            scrollDataVersion = null,
            monthYear = null,
            monthNumber = null,
            modeName = null,
            monthAnchored = false,
        )
    }

/** The validated initial month and whether it is a user/seed anchored month. */
internal data class CalendarRestoredMonth(
    val month: YearMonth,
    val anchored: Boolean,
)

/**
 * A restored month only wins when it was actually anchored by Calendar entry or by the user.
 * A fallback month persisted before Calendar was ever opened stays unanchored so first-entry
 * seeding from Ledger's active month still works after recreation.
 */
internal fun calendarInitialMonth(
    restoredMonth: YearMonth?,
    restoredMonthAnchored: Boolean,
    ledgerActiveMonth: YearMonth?,
    fallbackMonth: YearMonth,
): CalendarRestoredMonth {
    val anchored = restoredMonth?.takeIf { restoredMonthAnchored }
    return if (anchored != null) {
        CalendarRestoredMonth(month = anchored, anchored = true)
    } else {
        CalendarRestoredMonth(month = ledgerActiveMonth ?: fallbackMonth, anchored = false)
    }
}

/** Currency identity persisted across recreation, keeping both code and precision/scale. */
internal data class CalendarPersistedCurrency(
    val code: String,
    val precision: Int?,
)

/** Persists only the explicit user preference, never a fallback axis currency. */
internal fun calendarPersistedCurrencyPreference(
    preferredCurrencyCode: String?,
    preferredCurrencyPrecision: Int?,
): CalendarPersistedCurrency? = preferredCurrencyCode?.let { code -> CalendarPersistedCurrency(code = code, precision = preferredCurrencyPrecision) }

/**
 * Keeps an explicitly saved currency preference ahead of the active axis fallback; without a
 * saved preference the active currency is kept for legacy callers.
 */
internal fun calendarPersistedCurrency(
    controllerCurrency: CurrencyUnit?,
    savedCurrencyCode: String?,
    savedCurrencyPrecision: Int?,
): CalendarPersistedCurrency? =
    when {
        savedCurrencyCode != null -> CalendarPersistedCurrency(savedCurrencyCode, savedCurrencyPrecision)
        controllerCurrency != null -> CalendarPersistedCurrency(controllerCurrency.code, controllerCurrency.precision)
        else -> null
    }

/** Legacy code-only projection kept for callers that only need the code. */
internal fun calendarPersistedCurrencyCode(
    controllerCurrency: CurrencyUnit?,
    savedCurrencyCode: String?,
): String? = controllerCurrency?.code ?: savedCurrencyCode

/**
 * Resolves a saved currency identity against the current axis. A saved precision is part of the
 * identity: when it is present only an exact code+precision match is accepted, never a sibling
 * scale with the same code.
 */
internal fun calendarResolveAxisCurrency(
    axis: List<CurrencyUnit>,
    code: String?,
    precision: Int?,
): CurrencyUnit? {
    if (code == null) return null
    val sameCode = axis.filter { unit -> unit.code == code }
    if (sameCode.isEmpty()) return null
    if (precision != null) return sameCode.firstOrNull { unit -> unit.precision == precision }
    return sameCode.firstOrNull()
}

/** Stable ledger-generation-scoped month anchor encoding for saveable shell state. */
internal fun darkEncodeMonthAnchor(month: YearMonth?): String? = month?.let { anchor -> "${anchor.year}-${anchor.month.ordinal + 1}" }

internal fun darkDecodeMonthAnchor(encoded: String?): YearMonth? {
    val text = encoded?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val parts = text.split('-')
    if (parts.size != 2) return null
    val year = parts[0].toIntOrNull() ?: return null
    val monthNumber = parts[1].toIntOrNull() ?: return null
    if (monthNumber !in 1..12) return null
    return runCatching { YearMonth(year, monthNumber) }.getOrNull()
}

/** One scroll anchor tagged with the data version it was captured at. */
internal data class CalendarScrollAnchor(
    val index: Int = 0,
    val offset: Int = 0,
    val dataVersion: Int? = null,
)

/**
 * A scroll anchor may only be restored when it belongs to the current data version and points at
 * an item that exists in the settled, currently loaded page(s). Stale versions and anchors beyond
 * the loaded pages are discarded so a cross-tab write never restores an old deep position.
 */
internal fun calendarRestorableScrollAnchor(
    anchor: CalendarScrollAnchor,
    currentDataVersion: Int,
    loadedItemCount: Int,
    settled: Boolean,
): CalendarScrollAnchor? {
    if (!settled) return null
    if (anchor.index < 0 || anchor.offset < 0) return null
    if (anchor.dataVersion != currentDataVersion) return null
    if (loadedItemCount <= 0 || anchor.index >= loadedItemCount) return null
    return anchor
}

/** The visible amount fallback for an entry that carries no amount lines (e.g., failed reads). */
internal fun calendarEntryAmountAbsenceText(item: DarkLedgerEntryItem): String? = if (item.amountLines.isEmpty()) item.amountAbsenceText else null
