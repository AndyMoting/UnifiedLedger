package com.unifiedledger.ui

import com.unifiedledger.ui.shell.QUIET_AMOUNT_MASK_PLACEHOLDER
import com.unifiedledger.ui.shell.QuietAmountParts
import com.unifiedledger.ui.shell.quietInterpolateMinorUnits
import com.unifiedledger.ui.shell.quietMaskedAmountText
import com.unifiedledger.ui.shell.splitQuietAmount
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QuietAmountTextTest {
    @Test
    fun zeroFormatsWithGroupedIntegerAndPrecisionDecimals() {
        assertEquals(
            QuietAmountParts(sign = "", symbol = "¥", integerPart = "0", decimalPart = ".00"),
            splitQuietAmount(minorUnits = 0L, precision = 2),
        )
    }

    @Test
    fun positiveValueGroupsThousandsAndSplitsMinorUnits() {
        assertEquals(
            QuietAmountParts(sign = "", symbol = "¥", integerPart = "123,456,789", decimalPart = ".01"),
            splitQuietAmount(minorUnits = 123_456_789_01L, precision = 2),
        )
    }

    @Test
    fun negativeValueAlwaysKeepsMinusSignRegardlessOfSignedFlag() {
        assertEquals(
            QuietAmountParts(sign = "-", symbol = "¥", integerPart = "1,234", decimalPart = ".56"),
            splitQuietAmount(minorUnits = -123_456L, precision = 2, signed = false),
        )
    }

    @Test
    fun signedPositiveValueGetsPlusSignAndSignedZeroStaysUnsigned() {
        assertEquals(
            QuietAmountParts(sign = "+", symbol = "¥", integerPart = "1,234", decimalPart = ".56"),
            splitQuietAmount(minorUnits = 123_456L, precision = 2, signed = true),
        )
        assertEquals(
            QuietAmountParts(sign = "", symbol = "¥", integerPart = "0", decimalPart = ".00"),
            splitQuietAmount(minorUnits = 0L, precision = 2, signed = true),
        )
    }

    @Test
    fun showSymbolFalseDropsTheCurrencySymbol() {
        assertEquals(
            QuietAmountParts(sign = "", symbol = "", integerPart = "12", decimalPart = ".34"),
            splitQuietAmount(minorUnits = 1234L, precision = 2, showSymbol = false),
        )
    }

    @Test
    fun precisionZeroOmitsTheDecimalPart() {
        assertEquals(
            QuietAmountParts(sign = "", symbol = "¥", integerPart = "123,456", decimalPart = ""),
            splitQuietAmount(minorUnits = 123_456L, precision = 0),
        )
    }

    @Test
    fun precisionOneThroughFourPadFractionsCorrectly() {
        assertEquals(
            QuietAmountParts(sign = "", symbol = "¥", integerPart = "1,234", decimalPart = ".5"),
            splitQuietAmount(minorUnits = 12_345L, precision = 1),
        )
        assertEquals(
            QuietAmountParts(sign = "", symbol = "¥", integerPart = "1,234", decimalPart = ".56"),
            splitQuietAmount(minorUnits = 123_456L, precision = 2),
        )
        assertEquals(
            QuietAmountParts(sign = "", symbol = "¥", integerPart = "1,234", decimalPart = ".567"),
            splitQuietAmount(minorUnits = 1_234_567L, precision = 3),
        )
        assertEquals(
            QuietAmountParts(sign = "", symbol = "¥", integerPart = "1,234", decimalPart = ".5678"),
            splitQuietAmount(minorUnits = 12_345_678L, precision = 4),
        )
    }

    @Test
    fun longMinValueDoesNotOverflowAndNeverProducesNegativeDigits() {
        val parts = splitQuietAmount(minorUnits = Long.MIN_VALUE, precision = 2)
        assertEquals(
            QuietAmountParts(
                sign = "-",
                symbol = "¥",
                integerPart = "92,233,720,368,547,758",
                decimalPart = ".08",
            ),
            parts,
        )
        assertEquals(
            QuietAmountParts(
                sign = "-",
                symbol = "¥",
                integerPart = "9,223,372,036,854,775,808",
                decimalPart = "",
            ),
            splitQuietAmount(minorUnits = Long.MIN_VALUE, precision = 0),
        )
        assertFalse(parts.integerPart.contains('-'))
        assertFalse(parts.decimalPart.contains('-'))
    }

    @Test
    fun currencySymbolMappingCoversKnownAndFallbackCodes() {
        assertEquals("¥", splitQuietAmount(1L, 2, currencyCode = "CNY").symbol)
        assertEquals("$", splitQuietAmount(1L, 2, currencyCode = "USD").symbol)
        assertEquals("€", splitQuietAmount(1L, 2, currencyCode = "EUR").symbol)
        assertEquals("£", splitQuietAmount(1L, 2, currencyCode = "GBP").symbol)
        assertEquals("¥", splitQuietAmount(1L, 2, currencyCode = "JPY").symbol)
        assertEquals("HK$", splitQuietAmount(1L, 2, currencyCode = "HKD").symbol)
        assertEquals("$", splitQuietAmount(1L, 2, currencyCode = "usd").symbol)
        assertEquals("AUD ", splitQuietAmount(1L, 2, currencyCode = "AUD").symbol)
        assertEquals("", splitQuietAmount(1L, 2, currencyCode = "").symbol)
    }

    @Test
    fun maskedDisplayHelperIsFourBulletsAndLeaksNoDigits() {
        assertEquals("\u2022\u2022\u2022\u2022", quietMaskedAmountText())
        assertEquals(QUIET_AMOUNT_MASK_PLACEHOLDER, quietMaskedAmountText())
        assertTrue(quietMaskedAmountText().none { it.isDigit() })
    }

    @Test
    fun interpolationSettlesOnExactTargetLong() {
        assertEquals(0L, quietInterpolateMinorUnits(from = 0L, to = 999_999L, progress = 0f))
        assertEquals(999_999L, quietInterpolateMinorUnits(from = 0L, to = 999_999L, progress = 1f))
        assertEquals(500L, quietInterpolateMinorUnits(from = 0L, to = 1_000L, progress = 0.5f))
        assertEquals(0L, quietInterpolateMinorUnits(from = -1_000L, to = 1_000L, progress = 0.5f))
        assertEquals(Long.MAX_VALUE, quietInterpolateMinorUnits(Long.MIN_VALUE, Long.MAX_VALUE, 1f))
        assertEquals(Long.MIN_VALUE, quietInterpolateMinorUnits(Long.MIN_VALUE, Long.MAX_VALUE, 0f))
    }
}
