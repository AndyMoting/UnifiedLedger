package com.unifiedledger.ui

import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.shell.DARK_BUDGET_MASKED_STATUS_TEXT
import com.unifiedledger.ui.shell.DARK_PRIVACY_CHART_HINT
import com.unifiedledger.ui.shell.DARK_PRIVACY_MODE_NOTICE
import com.unifiedledger.ui.shell.DarkBudgetProgress
import com.unifiedledger.ui.shell.QUIET_AMOUNT_MASK_PLACEHOLDER
import com.unifiedledger.ui.shell.QuietAmountKey
import com.unifiedledger.ui.shell.QuietAmountRollState
import com.unifiedledger.ui.shell.darkDisplayAmount
import com.unifiedledger.ui.shell.darkDisplayPercent
import com.unifiedledger.ui.shell.darkInsightsBudgetStatusText
import com.unifiedledger.ui.shell.darkInsightsBudgetUsedText
import com.unifiedledger.ui.shell.darkLedgerBudgetStatusText
import com.unifiedledger.ui.shell.darkOriginalAmountFieldDisplay
import com.unifiedledger.ui.shell.darkOriginalAmountFieldEditable
import com.unifiedledger.ui.shell.darkShouldRenderChartData
import com.unifiedledger.ui.shell.quietRolledAmountText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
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

    @Test
    fun midAnimationPrivacyWipeDropsOldDigitsAndSemanticsImmediately() {
        val key = QuietAmountKey(ledgerId = "ledger-1", objectKey = "account-a", currencyCode = "CNY")
        val rolling =
            QuietAmountRollState
                .settled(key, 99_999L)
                .updated(key = key, minorUnits = 123_456L, animate = true)
                .withProgress(0.5f)
        assertTrue(rolling.isRolling)
        val liveText = quietRolledAmountText(rolling, masked = false, precision = 2)
        assertTrue(liveText.any { it in '0'..'9' }, "the unmasked roll is showing partial digits")

        // Privacy turns on mid-flight: the masked surface renders only the placeholder token.
        val maskedMidFlight = quietRolledAmountText(rolling, masked = true, precision = 2)
        assertEquals(QUIET_AMOUNT_MASK_PLACEHOLDER, maskedMidFlight)
        assertFalse(maskedMidFlight.any { it in '0'..'9' }, "masked mid-flight text leaked a digit")

        // The pure state transition wipes the key and both endpoints so no old digits survive.
        val wiped = rolling.updated(key = key, minorUnits = 123_456L, animate = true, hidden = true)
        assertEquals(QuietAmountRollState.WIPED, wiped)
        assertNull(wiped.visibleMinor())
        assertEquals(QUIET_AMOUNT_MASK_PLACEHOLDER, quietRolledAmountText(wiped, masked = false, precision = 2))
        assertFalse(quietRolledAmountText(wiped, masked = false, precision = 2).any { it in '0'..'9' })
        // Already-formatted partial strings keep only the explicit sign/currency when masked.
        assertEquals("-" + HIG_AMOUNT_MASK_TOKEN, darkDisplayAmount("-123.45", masked = true))

        // Unmasking after the wipe snaps straight to the exact final value, never rolling from old digits.
        val unmasked = wiped.updated(key = key, minorUnits = 123_456L, animate = true)
        assertFalse(unmasked.isRolling)
        assertEquals(123_456L, unmasked.visibleMinor())
        assertEquals("¥1,234.56", quietRolledAmountText(unmasked, masked = false, precision = 2))
    }

    @Test
    fun maskedBudgetStatusAndUsedCopyAreNeutralAcrossOverspentAndRemainingBudgets() {
        val currency = CurrencyUnit("CNY", 2)
        val remaining =
            DarkBudgetProgress(
                currency = currency,
                netExpenseMinorUnits = 20_000L,
                limitMinorUnits = 50_000L,
                remainingMinorUnits = 30_000L,
                overspentMinorUnits = null,
            )
        val overspent =
            DarkBudgetProgress(
                currency = currency,
                netExpenseMinorUnits = 60_000L,
                limitMinorUnits = 50_000L,
                remainingMinorUnits = null,
                overspentMinorUnits = 10_000L,
            )

        val maskedInsightsStatuses =
            listOf(
                darkInsightsBudgetStatusText(remaining, masked = true),
                darkInsightsBudgetStatusText(overspent, masked = true),
            )
        assertEquals(listOf(DARK_BUDGET_MASKED_STATUS_TEXT, DARK_BUDGET_MASKED_STATUS_TEXT), maskedInsightsStatuses)
        assertEquals(
            listOf(DARK_BUDGET_MASKED_STATUS_TEXT, DARK_BUDGET_MASKED_STATUS_TEXT),
            listOf(
                darkLedgerBudgetStatusText(remaining, masked = true),
                darkLedgerBudgetStatusText(overspent, masked = true),
            ),
        )
        assertFalse(maskedInsightsStatuses.any { status -> status.orEmpty().any { it in '0'..'9' } })

        assertNotEquals(
            darkInsightsBudgetStatusText(remaining, masked = false),
            darkInsightsBudgetStatusText(overspent, masked = false),
        )
        assertNotEquals(
            darkLedgerBudgetStatusText(remaining, masked = false),
            darkLedgerBudgetStatusText(overspent, masked = false),
        )

        val remainingUsed = darkDisplayAmount(darkInsightsBudgetUsedText(remaining), masked = true)
        val overspentUsed = darkDisplayAmount(darkInsightsBudgetUsedText(overspent), masked = true)
        assertEquals(remainingUsed, overspentUsed, "masked used lines must not reveal the budget direction")
        assertFalse(remainingUsed.any { it in '0'..'9' })
    }

    @Test
    fun maskedOriginalAmountAndRateFieldsNeverExposeStoredValuesOnFocusOrSemantics() {
        val storedAmount = "1,234.56 USD"
        val storedRate = "7.235"
        val maskedAmount = darkOriginalAmountFieldDisplay(storedAmount, masked = true)
        val maskedRate = darkOriginalAmountFieldDisplay(storedRate, masked = true)
        assertEquals(darkDisplayAmount(storedAmount, masked = true), maskedAmount)
        assertEquals(darkDisplayAmount(storedRate, masked = true), maskedRate)
        assertFalse(maskedAmount.any { it in '0'..'9' }, "masked original amount leaked a digit: $maskedAmount")
        assertFalse(maskedRate.any { it in '0'..'9' }, "masked quoted rate leaked a digit: $maskedRate")
        assertTrue(maskedAmount.contains(HIG_AMOUNT_MASK_TOKEN))
        assertTrue(maskedRate.contains(HIG_AMOUNT_MASK_TOKEN))
        assertFalse(maskedAmount.contains("1234"))
        assertFalse(maskedRate.contains("7.235"))
        // The masked field is not editable, so focus cannot turn the stored value back into raw text.
        assertFalse(darkOriginalAmountFieldEditable(enabled = true, masked = true))
        assertFalse(darkOriginalAmountFieldEditable(enabled = false, masked = false))
        assertTrue(darkOriginalAmountFieldEditable(enabled = true, masked = false))
        assertEquals(storedAmount, darkOriginalAmountFieldDisplay(storedAmount, masked = false))
        assertEquals(storedRate, darkOriginalAmountFieldDisplay(storedRate, masked = false))
    }
}
