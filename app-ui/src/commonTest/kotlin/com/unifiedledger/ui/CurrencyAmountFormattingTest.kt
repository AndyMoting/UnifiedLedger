package com.unifiedledger.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class CurrencyAmountFormattingTest {
    @Test
    fun formatMinorUnitsHandlesTheLongMinimumExactly() {
        assertEquals("-92233720368547758.08", formatMinorUnits(Long.MIN_VALUE, 2))
        assertEquals("-9223372036854775808", formatMinorUnits(Long.MIN_VALUE, 0))
        assertEquals("-922337203685477.5808", formatMinorUnits(Long.MIN_VALUE, 4))
        assertEquals("0.00", formatMinorUnits(0L, 2))
    }

    @Test
    fun sourcePrecisionPadsToTheCurrencyDisplayPrecisionWithoutRounding() {
        assertEquals("6.00", formatSourceMinorUnits(6L, 0, "CNY"))
        assertEquals("17.40", formatSourceMinorUnits(174L, 1, "CNY"))
        assertEquals("-6.00", formatSourceMinorUnits(-6L, 0, "CNY"))
        assertEquals("500", formatSourceMinorUnits(500L, 0, "JPY"))
        assertEquals("0.123", formatSourceMinorUnits(123L, 3, "KWD"))
    }

    @Test
    fun higherRawPrecisionIsPreservedInsteadOfSilentlyRounded() {
        assertEquals("1.234", formatSourceMinorUnits(1_234L, 3, "CNY"))
        assertEquals("12.345", formatSourceMinorUnits(12_345L, 3, "USD"))
    }

    @Test
    fun unknownCurrencyFallsBackToItsRawPrecision() {
        assertEquals("17.4", formatSourceMinorUnits(174L, 1, "XYZ"))
        assertEquals("6", formatSourceMinorUnits(6L, 0, "XYZ"))
    }

    @Test
    fun theLongMinimumSourceAmountPadsWithoutOverflow() {
        assertEquals("-9223372036854775808.00", formatSourceMinorUnits(Long.MIN_VALUE, 0, "CNY"))
        assertEquals("-922337203685477580.80", formatSourceMinorUnits(Long.MIN_VALUE, 1, "CNY"))
    }
}
