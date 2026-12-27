package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.P806CalendarView
import com.unifiedledger.application.P806TransactionCursor
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.plus

/** The two ordinary-activity measures a calendar cell and the summary may display. */
internal enum class CalendarDisplayMode(
    val label: String,
) {
    EXPENSE("净支出"),
    INCOME("普通收入"),
}

internal data class CalendarMonthAmounts(
    val netExpenseMinorUnits: Long,
    val ordinaryIncomeMinorUnits: Long,
)

/** Month load state; loading and failure stay distinct from an empty month. */
internal sealed interface CalendarMonthResult {
    data object Loading : CalendarMonthResult

    data class Ready(
        val view: P806CalendarView,
    ) : CalendarMonthResult

    data class Failed(
        val message: String,
    ) : CalendarMonthResult
}

/** Selected-day page state; page-two failure keeps the already-loaded first page. */
internal sealed interface CalendarDayPage {
    val cursor: P806TransactionCursor? get() = null

    data object Loading : CalendarDayPage

    data object Empty : CalendarDayPage

    data class Rows(
        val rows: List<DarkLedgerEntryItem>,
        val totalCount: Int,
        override val cursor: P806TransactionCursor?,
    ) : CalendarDayPage

    data class LoadingMore(
        val rows: List<DarkLedgerEntryItem>,
        val totalCount: Int,
        override val cursor: P806TransactionCursor,
    ) : CalendarDayPage

    data class Failed(
        val message: String,
        val retryCursor: P806TransactionCursor? = null,
        val rows: List<DarkLedgerEntryItem> = emptyList(),
        val totalCount: Int = 0,
    ) : CalendarDayPage {
        override val cursor: P806TransactionCursor? get() = retryCursor
    }
}

/**
 * State holder for the calendar tab. It owns view state keyed by the selected month and day, issues
 * one gateway read per month/day page, and discards every response whose request epoch, sequence,
 * month or selected day no longer matches. Currency and mode changes never re-read the gateway and
 * never drop the selected day page.
 */
internal class CalendarController(
    private val gateway: CalendarReadGateway?,
    initialLedgerId: LedgerId? = gateway?.ledgerId,
    initialRecoveryGeneration: Long = 0L,
    initialMonth: YearMonth,
    initialSelectedDate: LocalDate? = null,
    initialMode: CalendarDisplayMode = CalendarDisplayMode.EXPENSE,
    initialCurrencyCode: String? = null,
    initialCurrencyPrecision: Int? = null,
) {
    var ledgerId: LedgerId? = initialLedgerId
        private set
    var recoveryGeneration: Long = initialRecoveryGeneration
        private set
    var month by mutableStateOf(initialMonth)
        private set
    var currency by mutableStateOf<CurrencyUnit?>(null)
        private set
    var mode by mutableStateOf(initialMode)
        private set
    var selectedDate by mutableStateOf(initialSelectedDate?.takeIf { date -> date.belongsTo(initialMonth) })
        private set
    var monthResult by mutableStateOf<CalendarMonthResult>(CalendarMonthResult.Loading)
        private set
    var dayPage by mutableStateOf<CalendarDayPage>(initialDayPageFor(initialSelectedDate, initialMonth))
        private set
    var monthReloadKey by mutableStateOf(0)
        private set
    var dayReloadKey by mutableStateOf(0)
        private set

    // The user's currency preference lives separately from the active axis currency: an empty
    // axis clears the active currency without losing the preference for a later non-empty axis.
    var preferredCurrencyCode by mutableStateOf(initialCurrencyCode)
        private set
    var preferredCurrencyPrecision by mutableStateOf(initialCurrencyPrecision)
        private set
    private var monthEpoch = 0L
    private var monthSequence = 0L
    private var dayEpoch = 0L
    private var daySequence = 0L

    val axis: List<CurrencyUnit>
        get() = (monthResult as? CalendarMonthResult.Ready)?.view?.axis.orEmpty()

    fun selectMonth(newMonth: YearMonth) {
        if (newMonth == month) return
        month = newMonth
        monthResult = CalendarMonthResult.Loading
        selectedDate = null
        dayPage = CalendarDayPage.Empty
        monthEpoch += 1
        dayEpoch += 1
        monthReloadKey += 1
    }

    fun stepMonth(offset: Int) {
        if (offset == 0) return
        val shifted = month.firstDay.plus(offset, DateTimeUnit.MONTH)
        selectMonth(YearMonth(shifted.year, shifted.month))
    }

    fun selectMode(newMode: CalendarDisplayMode) {
        mode = newMode
    }

    fun selectCurrency(newCurrency: CurrencyUnit) {
        val currentAxis = axis
        if (newCurrency !in currentAxis) return
        preferredCurrencyCode = newCurrency.code
        preferredCurrencyPrecision = newCurrency.precision
        currency = newCurrency
    }

    /** True when this controller already holds the authoritative settled read for the identity. */
    fun isReadyMonth(
        expectedLedgerId: LedgerId?,
        expectedRecoveryGeneration: Long,
        expectedMonth: YearMonth,
    ): Boolean {
        if (ledgerId != expectedLedgerId || recoveryGeneration != expectedRecoveryGeneration || month != expectedMonth) return false
        val ready = monthResult as? CalendarMonthResult.Ready ?: return false
        return ready.view.month == expectedMonth && (expectedLedgerId == null || ready.view.ledgerId == expectedLedgerId)
    }

    fun selectDate(date: LocalDate) {
        if (date == selectedDate || !date.belongsTo(month)) return
        selectedDate = date
        dayPage = CalendarDayPage.Loading
        dayEpoch += 1
        dayReloadKey += 1
    }

    fun retryMonth() {
        monthEpoch += 1
        monthResult = CalendarMonthResult.Loading
        monthReloadKey += 1
        if (selectedDate != null) {
            dayEpoch += 1
            dayPage = CalendarDayPage.Loading
            dayReloadKey += 1
        } else {
            dayPage = CalendarDayPage.Empty
        }
    }

    fun retrySelectedDay() {
        if (selectedDate == null) return
        dayEpoch += 1
        val failed = dayPage as? CalendarDayPage.Failed
        val retryCursor = failed?.retryCursor
        dayPage =
            if (failed != null && retryCursor != null && failed.rows.isNotEmpty()) {
                CalendarDayPage.LoadingMore(
                    rows = failed.rows,
                    totalCount = failed.totalCount,
                    cursor = retryCursor,
                )
            } else {
                CalendarDayPage.Loading
            }
        dayReloadKey += 1
    }

    fun requestMoreSelectedDay(): Boolean {
        val rows = dayPage as? CalendarDayPage.Rows ?: return false
        val nextCursor = rows.cursor ?: return false
        dayPage =
            CalendarDayPage.LoadingMore(
                rows = rows.rows,
                totalCount = rows.totalCount,
                cursor = nextCursor,
            )
        dayReloadKey += 1
        return true
    }

    /** Keeps month, filters and selection; resets data pages so the next read starts at page one. */
    fun invalidateAfterWrite() {
        monthEpoch += 1
        dayEpoch += 1
        monthResult = CalendarMonthResult.Loading
        monthReloadKey += 1
        dayPage = if (selectedDate != null) CalendarDayPage.Loading else CalendarDayPage.Empty
        dayReloadKey += 1
    }

    fun updateIdentity(
        newLedgerId: LedgerId?,
        newRecoveryGeneration: Long,
    ) {
        if (newLedgerId == ledgerId && newRecoveryGeneration == recoveryGeneration) return
        ledgerId = newLedgerId
        recoveryGeneration = newRecoveryGeneration
        monthEpoch += 1
        dayEpoch += 1
        monthResult = CalendarMonthResult.Loading
        selectedDate = null
        dayPage = CalendarDayPage.Empty
        currency = null
        preferredCurrencyCode = null
        preferredCurrencyPrecision = null
        monthReloadKey += 1
        dayReloadKey += 1
    }

    suspend fun loadMonth() {
        val requestEpoch = monthEpoch
        val requestSequence = ++monthSequence
        val requestedMonth = month
        val requestedLedger = ledgerId
        val requestedRecovery = recoveryGeneration
        monthResult = CalendarMonthResult.Loading
        val currentGateway = gateway
        if (currentGateway == null || !currentGateway.available) {
            if (isCurrentMonthRequest(requestEpoch, requestSequence, requestedMonth, requestedLedger, requestedRecovery)) {
                monthResult = CalendarMonthResult.Failed(calendarReadFailureMessage(CalendarReadFailure.UNAVAILABLE))
            }
            return
        }
        val result =
            try {
                currentGateway.loadMonth(requestedMonth)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                CalendarReadResult.Failed(CalendarReadFailure.READ_FAILED)
            }
        if (!isCurrentMonthRequest(requestEpoch, requestSequence, requestedMonth, requestedLedger, requestedRecovery)) {
            return
        }
        when (result) {
            is CalendarReadResult.Ready -> {
                val view = result.value
                if (view.month != requestedMonth || (requestedLedger != null && view.ledgerId != requestedLedger)) {
                    monthResult = CalendarMonthResult.Failed(calendarReadFailureMessage(CalendarReadFailure.INVALID_PAYLOAD))
                    return
                }
                monthResult = CalendarMonthResult.Ready(view)
                reconcileCurrency(view.axis)
            }
            is CalendarReadResult.Failed -> {
                monthResult = CalendarMonthResult.Failed(calendarReadFailureMessage(result.failure))
            }
        }
    }

    suspend fun loadSelectedDay() {
        val date = selectedDate ?: return
        val readyView = (monthResult as? CalendarMonthResult.Ready)?.view ?: return
        val page = dayPage
        val loadingMore = page as? CalendarDayPage.LoadingMore
        if (page !is CalendarDayPage.Loading && loadingMore == null) return
        val cursor = loadingMore?.cursor
        val baseRows = loadingMore?.rows.orEmpty()
        val baseTotal = loadingMore?.totalCount ?: 0
        val dayView = readyView.days.firstOrNull { day -> day.date == date }
        val dayWindow = dayView?.window
        val requestEpoch = dayEpoch
        val requestSequence = ++daySequence
        val requestedMonth = month
        val requestedLedger = ledgerId
        val requestedRecovery = recoveryGeneration
        val currentGateway = gateway
        if (dayWindow == null || currentGateway == null || !currentGateway.available) {
            if (isCurrentDayRequest(requestEpoch, requestSequence, date, requestedMonth, requestedLedger, requestedRecovery)) {
                dayPage =
                    CalendarDayPage.Failed(
                        message =
                            calendarReadFailureMessage(
                                if (dayWindow == null) CalendarReadFailure.INVALID_PAYLOAD else CalendarReadFailure.UNAVAILABLE,
                            ),
                        retryCursor = cursor,
                        rows = baseRows,
                        totalCount = baseTotal,
                    )
            }
            return
        }
        val result =
            try {
                currentGateway.loadDay(dayWindow, cursor)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                CalendarReadResult.Failed(CalendarReadFailure.READ_FAILED)
            }
        if (!isCurrentDayRequest(requestEpoch, requestSequence, date, requestedMonth, requestedLedger, requestedRecovery)) {
            return
        }
        when (result) {
            is CalendarReadResult.Ready -> {
                val data = result.value
                val combined = baseRows + data.rows
                val valid =
                    data.window == dayWindow &&
                        (requestedLedger == null || data.ledgerId == requestedLedger) &&
                        data.totalCount >= combined.size
                if (!valid) {
                    dayPage =
                        CalendarDayPage.Failed(
                            message = calendarReadFailureMessage(CalendarReadFailure.INVALID_PAYLOAD),
                            retryCursor = cursor,
                            rows = baseRows,
                            totalCount = baseTotal,
                        )
                    return
                }
                dayPage =
                    when {
                        combined.isEmpty() && data.totalCount == 0 -> CalendarDayPage.Empty
                        combined.isEmpty() ->
                            CalendarDayPage.Failed(
                                message = calendarReadFailureMessage(CalendarReadFailure.INVALID_PAYLOAD),
                                retryCursor = cursor,
                                rows = baseRows,
                                totalCount = baseTotal,
                            )
                        else ->
                            CalendarDayPage.Rows(
                                rows = combined,
                                totalCount = data.totalCount,
                                cursor = data.nextCursor,
                            )
                    }
            }
            is CalendarReadResult.Failed -> {
                dayPage =
                    CalendarDayPage.Failed(
                        message = calendarReadFailureMessage(result.failure),
                        retryCursor = cursor,
                        rows = baseRows,
                        totalCount = baseTotal,
                    )
            }
        }
    }

    private fun reconcileCurrency(newAxis: List<CurrencyUnit>) {
        val current = currency
        val preferred =
            calendarResolveAxisCurrency(
                axis = newAxis,
                code = preferredCurrencyCode,
                precision = preferredCurrencyPrecision,
            )
        currency =
            when {
                newAxis.isEmpty() -> null
                // An explicit code+precision preference outranks a fallback currency that merely
                // happens to remain in the new axis (and therefore used to block restoration).
                preferred != null -> preferred
                current != null && current in newAxis -> current
                else -> newAxis.firstOrNull()
            }
    }

    private fun isCurrentMonthRequest(
        epoch: Long,
        sequence: Long,
        requestedMonth: YearMonth,
        requestedLedger: LedgerId?,
        requestedRecovery: Long,
    ): Boolean =
        epoch == monthEpoch &&
            sequence == monthSequence &&
            requestedMonth == month &&
            requestedLedger == ledgerId &&
            requestedRecovery == recoveryGeneration

    private fun isCurrentDayRequest(
        epoch: Long,
        sequence: Long,
        requestedDate: LocalDate,
        requestedMonth: YearMonth,
        requestedLedger: LedgerId?,
        requestedRecovery: Long,
    ): Boolean =
        epoch == dayEpoch &&
            sequence == daySequence &&
            requestedDate == selectedDate &&
            requestedMonth == month &&
            requestedLedger == ledgerId &&
            requestedRecovery == recoveryGeneration
}

private fun LocalDate.belongsTo(month: YearMonth): Boolean = year == month.year && this.month == month.month

private fun initialDayPageFor(
    date: LocalDate?,
    month: YearMonth,
): CalendarDayPage = if (date != null && date.belongsTo(month)) CalendarDayPage.Loading else CalendarDayPage.Empty
