package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

/**
 * Shell-scoped calendar state holder. It lives above both the tab composition and the Mine
 * branch (scoped to the ledger and its recovery generation) so opening Mine or switching tabs
 * retains the controller, the last data version, month seeding and the scroll anchor.
 */
internal class CalendarScreenState(
    val controller: CalendarController,
    val savedStateScope: String,
    initialDataVersion: Int,
    initialMonthAnchored: Boolean,
    initialScrollAnchor: CalendarScrollAnchor,
    private val persistScrollAnchor: (CalendarScrollAnchor) -> Unit,
) {
    /** The data version the calendar last observed or loaded; cross-tab writes compare against it. */
    var lastLoadedDataVersion by mutableStateOf(initialDataVersion)
        private set

    var monthAnchored by mutableStateOf(initialMonthAnchored)
        private set

    var scrollAnchor by mutableStateOf(initialScrollAnchor)
        private set

    private val originLedgerId = controller.ledgerId
    private val originRecoveryGeneration = controller.recoveryGeneration

    fun pinMonth() {
        monthAnchored = true
    }

    /**
     * Seeds the calendar from Ledger's active month only while no saved calendar month exists and
     * the user has not navigated the calendar yet; the first entry wins and is then pinned.
     */
    fun seedMonthFromLedger(ledgerActiveMonth: YearMonth?): Boolean {
        if (monthAnchored || ledgerActiveMonth == null || controller.selectedDate != null) return false
        if (controller.month != ledgerActiveMonth) controller.selectMonth(ledgerActiveMonth)
        monthAnchored = true
        return true
    }

    /**
     * A retained, already-ready controller for the same ledger/generation/data version/month is
     * not reloaded on re-entry, so returning from Mine never collapses the list to loading rows.
     */
    fun shouldReloadMonth(
        expectedMonth: YearMonth,
        dataVersion: Int,
    ): Boolean =
        lastLoadedDataVersion != dataVersion ||
            !controller.isReadyMonth(
                expectedLedgerId = originLedgerId,
                expectedRecoveryGeneration = originRecoveryGeneration,
                expectedMonth = expectedMonth,
            )

    /**
     * Observes a shell data version change. A different version discards any scroll anchor from
     * the old data, invalidates the retained controller and starts a fresh page-one read.
     */
    fun observeDataVersion(version: Int): Boolean {
        if (version == lastLoadedDataVersion) return false
        lastLoadedDataVersion = version
        clearScrollAnchor()
        controller.invalidateAfterWrite()
        return true
    }

    fun recordLoadedVersion(version: Int) {
        lastLoadedDataVersion = version
    }

    fun recordScrollAnchor(
        index: Int,
        offset: Int,
        version: Int,
    ) {
        val next = CalendarScrollAnchor(index = index, offset = offset, dataVersion = version)
        if (next == scrollAnchor) return
        scrollAnchor = next
        persistScrollAnchor(next)
    }

    fun clearScrollAnchor() {
        val next = CalendarScrollAnchor()
        if (next == scrollAnchor) return
        scrollAnchor = next
        persistScrollAnchor(next)
    }
}

/**
 * B06-T08/T09: applies one consumed date-ruler navigation to the calendar controller: pins the
 * calendar month (so ledger seeding cannot override it), switches month when needed and selects
 * the exact target date so its day page loads. The saved deep-scroll anchor belongs to the
 * previous position and is discarded so the requested date stays visible after loading settles.
 */
internal fun calendarApplyRequestedDate(
    controller: CalendarController,
    state: CalendarScreenState,
    date: LocalDate,
) {
    state.pinMonth()
    state.clearScrollAnchor()
    val targetMonth = YearMonth(date.year, date.monthNumber)
    if (controller.month != targetMonth) {
        controller.selectMonth(targetMonth)
    }
    controller.selectDate(date)
}

@Composable
internal fun rememberCalendarScreenState(
    calendarGateway: CalendarReadGateway?,
    ledgerGenerationKey: Int,
    ledgerActiveMonth: YearMonth?,
    fallbackMonth: YearMonth,
    dataVersion: Int,
): CalendarScreenState {
    val savedStateScope = calendarSavedStateScope(calendarGateway?.ledgerId, ledgerGenerationKey)
    var savedScopeKey by rememberSaveable { mutableStateOf<String?>(null) }
    var savedMonthYear by rememberSaveable { mutableStateOf<Int?>(null) }
    var savedMonthNumber by rememberSaveable { mutableStateOf<Int?>(null) }
    var savedSelectedDate by rememberSaveable { mutableStateOf<String?>(null) }
    var savedModeName by rememberSaveable { mutableStateOf(CalendarDisplayMode.EXPENSE.name) }
    var savedCurrencyCode by rememberSaveable { mutableStateOf<String?>(null) }
    var savedCurrencyPrecision by rememberSaveable { mutableStateOf<Int?>(null) }
    var savedMonthAnchored by rememberSaveable { mutableStateOf(false) }
    var savedScrollIndex by rememberSaveable { mutableStateOf(0) }
    var savedScrollOffset by rememberSaveable { mutableStateOf(0) }
    var savedScrollDataVersion by rememberSaveable { mutableStateOf<Int?>(null) }

    // rememberSaveable inputs are not validated against restored values after recreation, so the
    // originating ledger/generation scope is persisted and checked explicitly before restoring.
    val restored =
        calendarRestoredSelection(
            savedScopeKey = savedScopeKey,
            currentScopeKey = savedStateScope,
            selectedDate = savedSelectedDate,
            currencyCode = savedCurrencyCode,
            scrollIndex = savedScrollIndex,
            scrollOffset = savedScrollOffset,
            currencyPrecision = savedCurrencyPrecision,
            scrollDataVersion = savedScrollDataVersion,
            monthYear = savedMonthYear,
            monthNumber = savedMonthNumber,
            modeName = savedModeName,
            monthAnchored = savedMonthAnchored,
        )
    val restoredMonth =
        restored.monthYear?.let { year ->
            restored.monthNumber?.let { monthNumber ->
                runCatching { YearMonth(year, monthNumber) }.getOrNull()
            }
        }
    val restoredInitialMonth =
        calendarInitialMonth(
            restoredMonth = restoredMonth,
            restoredMonthAnchored = restored.monthAnchored,
            ledgerActiveMonth = ledgerActiveMonth,
            fallbackMonth = fallbackMonth,
        )
    val initialMonth = restoredInitialMonth.month
    val initialSelectedDate =
        restored.selectedDate?.let { encoded ->
            runCatching { LocalDate.parse(encoded) }.getOrNull()
        }
    val initialMode =
        restored.modeName?.let { name -> CalendarDisplayMode.entries.firstOrNull { mode -> mode.name == name } }
            ?: CalendarDisplayMode.EXPENSE
    val controller =
        remember(calendarGateway, calendarGateway?.ledgerId, ledgerGenerationKey) {
            CalendarController(
                gateway = calendarGateway,
                initialLedgerId = calendarGateway?.ledgerId,
                initialRecoveryGeneration = ledgerGenerationKey.toLong(),
                initialMonth = initialMonth,
                initialSelectedDate = initialSelectedDate,
                initialMode = initialMode,
                initialCurrencyCode = restored.currencyCode,
                initialCurrencyPrecision = restored.currencyPrecision,
            )
        }
    val state =
        remember(controller) {
            CalendarScreenState(
                controller = controller,
                savedStateScope = savedStateScope,
                initialDataVersion = dataVersion,
                initialMonthAnchored = restoredInitialMonth.anchored,
                initialScrollAnchor =
                    CalendarScrollAnchor(
                        index = restored.scrollIndex,
                        offset = restored.scrollOffset,
                        dataVersion = restored.scrollDataVersion,
                    ),
                persistScrollAnchor = { anchor ->
                    savedScrollIndex = anchor.index
                    savedScrollOffset = anchor.offset
                    savedScrollDataVersion = anchor.dataVersion
                },
            )
        }
    LaunchedEffect(savedStateScope) {
        if (savedScopeKey != savedStateScope) {
            savedScopeKey = savedStateScope
            savedMonthYear = controller.month.year
            savedMonthNumber = controller.month.month.ordinal + 1
            savedSelectedDate = controller.selectedDate?.toString()
            savedModeName = controller.mode.name
            savedCurrencyCode = controller.preferredCurrencyCode
            savedCurrencyPrecision = controller.preferredCurrencyPrecision
            savedMonthAnchored = state.monthAnchored
            savedScrollIndex = state.scrollAnchor.index
            savedScrollOffset = state.scrollAnchor.offset
            savedScrollDataVersion = state.scrollAnchor.dataVersion
        }
    }
    LaunchedEffect(controller, controller.month) {
        savedMonthYear = controller.month.year
        savedMonthNumber = controller.month.month.ordinal + 1
    }
    LaunchedEffect(state, state.monthAnchored) {
        savedMonthAnchored = state.monthAnchored
    }
    LaunchedEffect(controller, controller.selectedDate) {
        savedSelectedDate = controller.selectedDate?.toString()
    }
    LaunchedEffect(controller, controller.mode) {
        savedModeName = controller.mode.name
    }
    LaunchedEffect(controller, controller.preferredCurrencyCode, controller.preferredCurrencyPrecision) {
        val persisted =
            calendarPersistedCurrencyPreference(
                preferredCurrencyCode = controller.preferredCurrencyCode,
                preferredCurrencyPrecision = controller.preferredCurrencyPrecision,
            )
        if (savedCurrencyCode != persisted?.code) savedCurrencyCode = persisted?.code
        if (savedCurrencyPrecision != persisted?.precision) savedCurrencyPrecision = persisted?.precision
    }
    return state
}
