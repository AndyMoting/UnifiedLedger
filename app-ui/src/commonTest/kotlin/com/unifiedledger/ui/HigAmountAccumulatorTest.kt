package com.unifiedledger.ui

import com.unifiedledger.ui.hig.entry.HIG_AMOUNT_MAX_DECIMALS
import com.unifiedledger.ui.hig.entry.HIG_AMOUNT_MAX_DIGITS
import com.unifiedledger.ui.hig.entry.HIG_AMOUNT_PLACEHOLDER
import com.unifiedledger.ui.hig.entry.HigAmountAccumulator
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * D-S3-3 (spec §11.4): the HIG entry sheet's integer-minor-unit amount accumulator, asserted pure — the
 * keypad appends one character at a time, and every bound the spec names is pinned here: nine digits in
 * total (the decimal point is not one), two decimals with the third IGNORED, backspace deleting the last
 * character, the `0.00` placeholder, and the leading-zero rule.
 */
class HigAmountAccumulatorTest {
    @Test
    fun theEmptyAccumulatorShowsThePlaceholderAndWritesNoAmount() {
        assertEquals(HIG_AMOUNT_PLACEHOLDER, HigAmountAccumulator.EMPTY.displayText)
        assertEquals("", HigAmountAccumulator.EMPTY.amountText)
        assertTrue(HigAmountAccumulator.EMPTY.isEmpty)
        assertEquals("0.00", HIG_AMOUNT_PLACEHOLDER)
    }

    @Test
    fun digitsAppendInOrder() {
        val typed =
            HigAmountAccumulator.EMPTY
                .appendDigit('1')
                .appendDigit('2')
                .appendDigit('3')
        assertEquals("123", typed.raw)
        assertEquals("123", typed.amountText)
        assertEquals(3, typed.digitCount)
    }

    @Test
    fun atMostNineDigitsAreAccepted() {
        var typed = HigAmountAccumulator.EMPTY
        repeat(HIG_AMOUNT_MAX_DIGITS + 3) { typed = typed.appendDigit('7') }
        assertEquals("777777777", typed.raw)
        assertEquals(HIG_AMOUNT_MAX_DIGITS, typed.digitCount)
    }

    @Test
    fun theNinthDigitIsAcceptedAndTheTenthIsIgnored() {
        val ninth = HigAmountAccumulator.fromText("12345678").appendDigit('9')
        assertEquals("123456789", ninth.raw)
        assertEquals("123456789", ninth.appendDigit('0').raw)
    }

    @Test
    fun theDigitCeilingCountsTheDecimalSideToo() {
        // F3: `12345678.9` is at the nine-digit ceiling, so the next digit is refused rather than
        // becoming a tenth digit after the point.
        val atCeiling = HigAmountAccumulator.fromText("12345678.9")
        assertEquals("12345678.9", atCeiling.raw)
        assertEquals(HIG_AMOUNT_MAX_DIGITS, atCeiling.digitCount)
        assertEquals("12345678.9", atCeiling.appendDigit('9').raw)
    }

    @Test
    fun aDecimalPointIsRefusedOnceTheDigitCeilingIsReached() {
        var typed = HigAmountAccumulator.EMPTY
        repeat(HIG_AMOUNT_MAX_DIGITS) { typed = typed.appendDigit('1') }
        assertEquals("111111111", typed.raw)
        assertEquals("111111111", typed.appendDecimalPoint().raw, "9 位后的小数点加不出任何可键入的位")
    }

    @Test
    fun aSeededAmountIsHeldVerbatimEvenPastTheCeiling() {
        // G2: the editor must show what the draft holds. A >9-digit seed is NOT truncated, and every
        // keypad append is refused, so one keystroke can never write a truncated amount back.
        val overLimit = HigAmountAccumulator.fromText("12345678.99")
        assertEquals("12345678.99", overLimit.raw)
        assertEquals("12345678.99", overLimit.displayText)
        assertTrue(overLimit.overLimit)
        assertEquals("12345678.99", overLimit.appendDigit('9').displayText)
        assertEquals("12345678.99", overLimit.appendDecimalPoint().displayText)

        val tooManyDecimals = HigAmountAccumulator.fromText("1.234")
        assertEquals("1.234", tooManyDecimals.displayText)
        assertTrue(tooManyDecimals.overLimit)
        assertEquals("1.234", tooManyDecimals.appendDigit('5').displayText)

        // A seed inside both bounds is unremarkable and behaves like the typed state.
        assertEquals("1234567.89", HigAmountAccumulator.fromText("1234567.89").raw)
        assertFalse(HigAmountAccumulator.fromText("1234567.89").overLimit)
        assertEquals("12345678.9", HigAmountAccumulator.fromText("12345678.9").raw)
        assertFalse(HigAmountAccumulator.fromText("12345678.9").overLimit)
        assertFalse(HigAmountAccumulator.fromText("35.80").overLimit)
    }

    @Test
    fun atMostTwoDecimalsAreAcceptedAndTheThirdIsIgnored() {
        val typed =
            HigAmountAccumulator.EMPTY
                .appendDigit('1')
                .appendDecimalPoint()
                .appendDigit('2')
                .appendDigit('3')
        assertEquals("1.23", typed.raw)
        // A third decimal is IGNORED, never rounded: the typed value stays exactly 1.23.
        assertEquals("1.23", typed.appendDigit('4').raw)
        assertEquals("1.23", typed.appendDigit('9').raw)
        assertEquals(HIG_AMOUNT_MAX_DECIMALS, 2)
    }

    @Test
    fun aSecondDecimalPointIsIgnored() {
        val typed =
            HigAmountAccumulator.EMPTY
                .appendDigit('5')
                .appendDecimalPoint()
                .appendDecimalPoint()
        assertEquals("5.", typed.raw)
        assertEquals("5", typed.amountText)
    }

    @Test
    fun theDecimalPointStartsAZeroAmount() {
        assertEquals("0.", HigAmountAccumulator.EMPTY.appendDecimalPoint().raw)
    }

    @Test
    fun backspaceDeletesTheLastCharacterAndReachesTheEmptyState() {
        var typed =
            HigAmountAccumulator.EMPTY
                .appendDigit('4')
                .appendDigit('2')
                .appendDecimalPoint()
                .appendDigit('5')
        assertEquals("42.5", typed.raw)
        typed = typed.backspace()
        assertEquals("42.", typed.raw)
        typed = typed.backspace().backspace().backspace()
        assertTrue(typed.isEmpty)
        assertEquals(HIG_AMOUNT_PLACEHOLDER, typed.displayText)
        // Backspacing the empty state stays empty (no underflow).
        assertTrue(typed.backspace().isEmpty)
    }

    @Test
    fun aLeadingZeroIsReplacedByTheNextDigit() {
        val typed = HigAmountAccumulator.EMPTY.appendDigit('0')
        assertEquals("0", typed.raw)
        assertEquals("5", typed.appendDigit('5').raw)
        // Repeated zeros stay one zero; the decimal point still follows it.
        assertEquals("0", typed.appendDigit('0').raw)
        assertEquals("0.", typed.appendDigit('0').appendDecimalPoint().raw)
    }

    @Test
    fun aNonDigitIsIgnored() {
        assertEquals("", HigAmountAccumulator.EMPTY.appendDigit('x').raw)
        assertEquals("", HigAmountAccumulator.EMPTY.appendDigit('-').raw)
    }

    @Test
    fun fromTextSeedsTheDraftAmountAndKeepsItsShape() {
        assertEquals("1234.56", HigAmountAccumulator.fromText("1234.56").raw)
        // Grouping separators dissolve, a leading sign is not part of the typed shape.
        assertEquals("1234.56", HigAmountAccumulator.fromText("1,234.56").raw)
        assertEquals("1234.56", HigAmountAccumulator.fromText("-1234.56").raw)
        // G2: nothing numeric is dropped either — the seed is what the draft holds, verbatim.
        assertEquals("1.239", HigAmountAccumulator.fromText("1.239").raw)
        assertEquals("1234567890", HigAmountAccumulator.fromText("1234567890").raw)
        // A text with no digit at all seeds the empty state, so the placeholder shows.
        assertTrue(HigAmountAccumulator.fromText("not an amount").isEmpty)
        assertTrue(HigAmountAccumulator.fromText("").isEmpty)
        assertTrue(HigAmountAccumulator.fromText(".").isEmpty)
    }

    @Test
    fun theSeededShapeIsTheSameStateAsTheTypedOne() {
        val seeded = HigAmountAccumulator.fromText("88.80")
        val typed =
            HigAmountAccumulator.EMPTY
                .appendDigit('8')
                .appendDigit('8')
                .appendDecimalPoint()
                .appendDigit('8')
                .appendDigit('0')
        assertEquals(typed, seeded)
        assertEquals(typed.hashCode(), seeded.hashCode())
        assertEquals(typed.displayText, seeded.displayText)
    }
}
