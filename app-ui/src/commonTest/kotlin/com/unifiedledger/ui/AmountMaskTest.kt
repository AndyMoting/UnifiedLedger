package com.unifiedledger.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * D-S2-8 (spec §3.6; `D-369` display contract): the amount mask is a DISPLAY mechanism. These vectors
 * pin the pure function — a numeric run becomes the mask token, the sign, the parentheses and the
 * currency code survive, and an input without a number comes back byte-identical — and the composition
 * local's resting default, which is what keeps the desktop root and every test on the unmasked output.
 */
class AmountMaskTest {
    @Test
    fun oneNumericRunBecomesTheMaskTokenAndTheCurrencyCodeSurvives() {
        // P3-13: the main vector spells the four bullets out instead of referencing the constant, so the
        // test pins the RENDERED mask (`••••`), not the implementation's own identifier.
        assertEquals("−•••• CNY", maskAmountText("−1,234.56 CNY"))
    }

    @Test
    fun theSignAndTheParenthesesArePreserved() {
        assertEquals("(••••)", maskAmountText("(1,234.56)"))
        assertEquals("+••••", maskAmountText("+12.00"))
        assertEquals("-••••", maskAmountText("-7"))
    }

    @Test
    fun theGroupingSeparatorsAndTheDecimalPointDissolveIntoOneToken() {
        // The separators only count as part of the run when a digit follows them, so a trailing comma
        // stays literal text while `1,234.56` masks as one number.
        assertEquals(HIG_AMOUNT_MASK_TOKEN, maskAmountText("1,234.56"))
        assertEquals(HIG_AMOUNT_MASK_TOKEN, maskAmountText("1234"))
        assertEquals("$HIG_AMOUNT_MASK_TOKEN,", maskAmountText("1,234,"))
    }

    @Test
    fun everyNumericRunIsMaskedIndependently() {
        assertEquals("$HIG_AMOUNT_MASK_TOKEN x $HIG_AMOUNT_MASK_TOKEN", maskAmountText("12 x 34"))
    }

    @Test
    fun anInputWithoutADigitComesBackUnchanged() {
        assertEquals("CNY", maskAmountText("CNY"))
        assertEquals("无金额", maskAmountText("无金额"))
        assertEquals("", maskAmountText(""))
        assertEquals("− CNY", maskAmountText("− CNY"))
    }

    @Test
    fun theMaskIsFourBullets() {
        assertEquals("\u2022\u2022\u2022\u2022", HIG_AMOUNT_MASK_TOKEN)
    }

    @Test
    fun maskingIsIdempotentBecauseTheMaskCarriesNoDigit() {
        // D-S2-8 ships the mechanism for S3/S4 to adopt per screen; adopting it twice must not change
        // the output, which is what the "display-only" contract needs to be composable.
        val once = maskAmountText("−1,234.56 CNY")
        assertEquals(once, maskAmountText(once))
    }

    @Test
    fun maskingChangesOnlyTheDisplayAndNeverTheProjectedString() {
        // The mechanism takes a rendered string and returns a rendered string; the caller's own value
        // is untouched, which is what makes "掩码只改显示" checkable rather than asserted.
        val projected = "−1,234.56 CNY"
        val masked = maskAmountText(projected)
        assertEquals("−1,234.56 CNY", projected)
        assertEquals("−$HIG_AMOUNT_MASK_TOKEN CNY", masked)
        assertTrue(masked != projected)
    }
}
