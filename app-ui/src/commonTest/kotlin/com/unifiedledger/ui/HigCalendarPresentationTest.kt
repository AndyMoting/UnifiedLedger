package com.unifiedledger.ui

import com.unifiedledger.application.P806CalendarCurrencyView
import com.unifiedledger.application.P806CalendarDayView
import com.unifiedledger.application.P806Window
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.components.hig.HIG_MULTI_CURRENCY_TEXT
import com.unifiedledger.ui.components.hig.higCalendarCompactAmountText
import com.unifiedledger.ui.components.hig.higCalendarSignedNetMinorUnits
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The compact calendar-cell projection: one signed amount per day (no currency code, no wording),
 * multi-currency collapse, zero days hidden and exact minor-unit arithmetic at the Long extremes.
 */
class HigCalendarPresentationTest {
    @Test
    fun aSingleCurrencyDayShowsOneSignedCompactAmount() {
        val expense = day(listOf(P806CalendarCurrencyView(cny, ordinaryIncomeMinorUnits = 0L, netExpenseMinorUnits = 17_320L)))
        assertEquals("-173.20", higCalendarCompactAmountText(expense, masked = false))
        val income = day(listOf(P806CalendarCurrencyView(cny, ordinaryIncomeMinorUnits = 5_000L, netExpenseMinorUnits = 0L)))
        assertEquals("+50.00", higCalendarCompactAmountText(income, masked = false))
        assertEquals("-••••", higCalendarCompactAmountText(expense, masked = true))
    }

    @Test
    fun aZeroDayShowsNothing() {
        assertNull(higCalendarCompactAmountText(day(emptyList()), masked = false))
        assertNull(
            higCalendarCompactAmountText(
                day(listOf(P806CalendarCurrencyView(cny, ordinaryIncomeMinorUnits = 0L, netExpenseMinorUnits = 0L))),
                masked = false,
            ),
        )
    }

    @Test
    fun multipleActiveCurrenciesCollapseToTheMultiCurrencyWord() {
        val multi =
            day(
                listOf(
                    P806CalendarCurrencyView(cny, ordinaryIncomeMinorUnits = 0L, netExpenseMinorUnits = 1_000L),
                    P806CalendarCurrencyView(usd, ordinaryIncomeMinorUnits = 2_000L, netExpenseMinorUnits = 0L),
                ),
            )
        assertEquals(HIG_MULTI_CURRENCY_TEXT, higCalendarCompactAmountText(multi, masked = false))
    }

    @Test
    fun theSignedNetKeepsTheLongMinimumExactAndSaturatesOverflow() {
        assertEquals(Long.MIN_VALUE, higCalendarSignedNetMinorUnits(Long.MIN_VALUE, 0L))
        assertEquals(Long.MIN_VALUE + 1L, higCalendarSignedNetMinorUnits(0L, Long.MAX_VALUE))
        assertEquals(Long.MIN_VALUE, higCalendarSignedNetMinorUnits(-2L, Long.MAX_VALUE))
        assertEquals(Long.MAX_VALUE, higCalendarSignedNetMinorUnits(Long.MAX_VALUE, -1L))
        assertEquals(-1_732L, higCalendarSignedNetMinorUnits(0L, 1_732L))
    }

    private fun day(currencies: List<P806CalendarCurrencyView>): P806CalendarDayView =
        P806CalendarDayView(
            date = LocalDate(2026, Month.DECEMBER, 2),
            window = P806Window(0L, 1L),
            currencies = currencies,
            transactionCount = if (currencies.any { it.netExpenseMinorUnits != 0L || it.ordinaryIncomeMinorUnits != 0L }) 1 else 0,
        )

    private companion object {
        val cny: CurrencyUnit = CurrencyUnit("CNY", 2)
        val usd: CurrencyUnit = CurrencyUnit("USD", 2)
    }
}
