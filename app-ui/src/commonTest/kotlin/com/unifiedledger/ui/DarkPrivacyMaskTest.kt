package com.unifiedledger.ui

import com.unifiedledger.ui.shell.DARK_PRIVACY_CHART_HINT
import com.unifiedledger.ui.shell.DARK_PRIVACY_MODE_NOTICE
import com.unifiedledger.ui.shell.darkDisplayAmount
import com.unifiedledger.ui.shell.darkDisplayPercent
import com.unifiedledger.ui.shell.darkShouldRenderChartData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Wave 3 Lane 3B: full-chain privacy display helpers. Masking is display-only — the formatted
 * input stays intact — and masked outputs must never carry an ASCII digit.
 */
class DarkPrivacyMaskTest {
    @Test
    fun displayAmountReturnsFormattedInputWhenUnmasked() {
        assertEquals("\u00A51,234.56", darkDisplayAmount("\u00A51,234.56", masked = false))
        assertEquals("-1,234.56 CNY", darkDisplayAmount("-1,234.56 CNY", masked = false))
        assertEquals("$12.00", darkDisplayAmount("$12.00", masked = false))
    }

    @Test
    fun displayAmountMasksPositiveFormattedCnyAndUsdStrings() {
        assertEquals("\u00A5" + HIG_AMOUNT_MASK_TOKEN + " CNY", darkDisplayAmount("\u00A51,234.56 CNY", masked = true))
        assertEquals("$" + HIG_AMOUNT_MASK_TOKEN, darkDisplayAmount("$12.00", masked = true))
        assertEquals(HIG_AMOUNT_MASK_TOKEN + " CNY", darkDisplayAmount("1,234.56 CNY", masked = true))
    }

    @Test
    fun displayAmountPreservesSignAndParenthesesWhenMasked() {
        assertEquals("-" + HIG_AMOUNT_MASK_TOKEN, darkDisplayAmount("-1,234.56", masked = true))
        assertEquals("(" + HIG_AMOUNT_MASK_TOKEN + ")", darkDisplayAmount("(1,234.56)", masked = true))
        assertEquals("+" + HIG_AMOUNT_MASK_TOKEN + " CNY", darkDisplayAmount("+12.00 CNY", masked = true))
    }

    @Test
    fun displayAmountLeavesTheCallerStringUntouched() {
        val original = "\u22121,234.56 CNY"
        val masked = darkDisplayAmount(original, masked = true)
        assertEquals("\u22121,234.56 CNY", original)
        assertEquals("\u2212" + HIG_AMOUNT_MASK_TOKEN + " CNY", masked)
    }

    @Test
    fun displayPercentMasksEveryFormattedPercentage() {
        assertEquals("\u2022\u2022%", darkDisplayPercent("25%", masked = true))
        assertEquals("\u2022\u2022%", darkDisplayPercent("12.5%", masked = true))
        assertEquals("\u2022\u2022%", darkDisplayPercent("0%", masked = true))
    }

    @Test
    fun displayPercentReturnsFormattedInputWhenUnmasked() {
        assertEquals("25%", darkDisplayPercent("25%", masked = false))
        assertEquals("12.5%", darkDisplayPercent("12.5%", masked = false))
    }

    @Test
    fun chartDataRendersOnlyWhileUnmasked() {
        assertTrue(darkShouldRenderChartData(masked = false))
        assertFalse(darkShouldRenderChartData(masked = true))
    }

    @Test
    fun maskedAmountsAndPercentsContainNoAsciiDigits() {
        val samples =
            listOf(
                "\u00A51,234.56 CNY",
                "-1,234.56",
                "+12.00",
                "(1,234.56)",
                "1,234.56 CNY",
                "$12.00",
                "\u22121,234.56 CNY",
                "CNY 0.00",
                "25%",
                "12.5%",
            )
        for (sample in samples) {
            val maskedAmount = darkDisplayAmount(sample, masked = true)
            val maskedPercent = darkDisplayPercent(sample, masked = true)
            assertFalse(
                maskedAmount.any { it in '0'..'9' },
                "masked amount leaked a digit: $maskedAmount",
            )
            assertFalse(
                maskedPercent.any { it in '0'..'9' },
                "masked percent leaked a digit: $maskedPercent",
            )
        }
    }

    @Test
    fun privacyCopyConstantsCarryTheExpectedNotice() {
        assertEquals("隐私模式已开启", DARK_PRIVACY_MODE_NOTICE)
        assertTrue(DARK_PRIVACY_CHART_HINT.contains("隐藏金额"))
        assertTrue(DARK_PRIVACY_CHART_HINT.contains("点击右上角眼睛"))
    }
}
