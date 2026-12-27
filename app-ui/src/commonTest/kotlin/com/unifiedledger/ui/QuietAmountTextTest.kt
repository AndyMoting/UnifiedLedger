package com.unifiedledger.ui

import com.unifiedledger.ui.shell.QUIET_AMOUNT_DECIMAL_ALPHA
import com.unifiedledger.ui.shell.QUIET_AMOUNT_MASK_PLACEHOLDER
import com.unifiedledger.ui.shell.QuietAmountKey
import com.unifiedledger.ui.shell.QuietAmountParts
import com.unifiedledger.ui.shell.QuietAmountRollState
import com.unifiedledger.ui.shell.quietInterpolateMinorUnits
import com.unifiedledger.ui.shell.quietMaskedAmountText
import com.unifiedledger.ui.shell.quietRolledAmountText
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

    @Test
    fun fractionalDigitsStayFullAndSoftenedAlphaIsPresentationalOnly() {
        assertEquals(0.78f, QUIET_AMOUNT_DECIMAL_ALPHA)
        assertTrue(QUIET_AMOUNT_DECIMAL_ALPHA > 0f && QUIET_AMOUNT_DECIMAL_ALPHA < 1f)
        val parts = splitQuietAmount(minorUnits = 9_999L, precision = 2)
        assertEquals("99", parts.integerPart)
        assertEquals(".99", parts.decimalPart, "fractional digits must never be truncated")
        val roll = QuietAmountRollState.settled(key = key("ledger", "object", "CNY"), minorUnits = 10_000L)
        assertEquals("¥100.00", quietRolledAmountText(roll, masked = false, precision = 2))
    }

    @Test
    fun interpolationHandlesNegativeAndExtremeLongRangesWithoutOverflow() {
        assertEquals(-5_000L, quietInterpolateMinorUnits(-5_000L, -1_000L, 0f))
        assertEquals(-1_000L, quietInterpolateMinorUnits(-5_000L, -1_000L, 1f))
        val midpoint = quietInterpolateMinorUnits(-5_000L, -1_000L, 0.5f)
        assertTrue(midpoint in -5_000L..-1_000L)
        assertEquals(0L, quietInterpolateMinorUnits(1_000L, -1_000L, 0.5f))
        assertEquals(-1L, quietInterpolateMinorUnits(Long.MIN_VALUE, Long.MAX_VALUE, 0.5f))
        assertEquals(Long.MAX_VALUE, quietInterpolateMinorUnits(Long.MIN_VALUE, Long.MAX_VALUE, 1f))
        assertEquals(Long.MIN_VALUE, quietInterpolateMinorUnits(Long.MAX_VALUE, Long.MIN_VALUE, 1f))
        assertEquals(Long.MIN_VALUE, quietInterpolateMinorUnits(Long.MIN_VALUE, Long.MAX_VALUE, Float.NaN))
        // Quantized progress is monotonic across the full Long range and always stays in bounds.
        var previous = Long.MIN_VALUE
        for (step in 0..100) {
            val value = quietInterpolateMinorUnits(Long.MIN_VALUE, Long.MAX_VALUE, step / 100f)
            assertTrue(value >= previous, "progress must be monotonic at step $step")
            previous = value
        }
        assertEquals(Long.MAX_VALUE, previous)
        assertEquals(Long.MAX_VALUE, quietInterpolateMinorUnits(Long.MAX_VALUE, Long.MAX_VALUE, 0.5f))
    }

    @Test
    fun firstLoadSnapsDirectlyToTheFinalValueAndNeverRollsFromZero() {
        val state =
            QuietAmountRollState.WIPED.updated(
                key = key(),
                minorUnits = 9_999L,
                animate = true,
            )
        assertEquals(9_999L, state.toMinor)
        assertEquals(9_999L, state.fromMinor, "first load must not start from zero")
        assertEquals(9_999L, state.visibleMinor())
        assertFalse(state.isRolling)
        assertEquals(1f, state.progress)
    }

    @Test
    fun sameObjectChangeRollsFrom99Point99ToExact100Point00() {
        val identity = key()
        val start = QuietAmountRollState.settled(identity, minorUnits = 9_999L)
        val rolling = start.updated(key = identity, minorUnits = 10_000L, animate = true)
        assertTrue(rolling.isRolling)
        assertEquals(9_999L, rolling.fromMinor)
        assertEquals(10_000L, rolling.toMinor)
        assertEquals(0f, rolling.progress)
        assertEquals(9_999L, rolling.withProgress(0.5f).visibleMinor())
        assertEquals(9_999L, rolling.withProgress(0.999f).visibleMinor())
        assertEquals(10_000L, rolling.withProgress(1f).visibleMinor())
        val settled = rolling.withProgress(1f)
        assertFalse(settled.isRolling)
        assertEquals("¥100.00", quietRolledAmountText(settled, masked = false, precision = 2))
        assertEquals("¥99.99", quietRolledAmountText(rolling.withProgress(0f), masked = false, precision = 2))
    }

    @Test
    fun midFlightValueChangeContinuesFromTheCurrentlyDisplayedMinorUnits() {
        val identity = key()
        var state = QuietAmountRollState.settled(identity, minorUnits = 0L)
        state = state.updated(key = identity, minorUnits = 100_000L, animate = true)
        state = state.withProgress(0.5f)
        assertEquals(50_000L, state.visibleMinor())

        val interrupted = state.updated(key = identity, minorUnits = 200_000L, animate = true)
        assertTrue(interrupted.isRolling)
        assertEquals(50_000L, interrupted.fromMinor, "new roll starts at the displayed value, not the old origin")
        assertEquals(200_000L, interrupted.toMinor)
        assertEquals(0f, interrupted.progress)
        assertEquals(50_000L, interrupted.visibleMinor())
        assertEquals(125_000L, interrupted.withProgress(0.5f).visibleMinor())
        assertEquals(200_000L, interrupted.withProgress(1f).visibleMinor())

        // Compose can pass the live Animatable value explicitly when the stored progress lags a frame.
        val live = state.updated(key = identity, minorUnits = 300_000L, animate = true, currentlyDisplayed = 60_000L)
        assertEquals(60_000L, live.fromMinor)
        assertEquals(300_000L, live.toMinor)

        // Returning to the in-flight target keeps rolling smoothly from the displayed value.
        val resumed = state.updated(key = identity, minorUnits = 100_000L, animate = true)
        assertEquals(50_000L, resumed.fromMinor)
        assertEquals(100_000L, resumed.toMinor)
        assertTrue(resumed.isRolling)
    }

    @Test
    fun accountObjectCurrencyOrLedgerSwitchSnapsWithoutRolling() {
        val identity = key(ledgerId = "ledger-a", objectKey = "account-1", currencyCode = "CNY")
        val rolling =
            QuietAmountRollState
                .settled(identity, 10_000L)
                .updated(key = identity, minorUnits = 50_000L, animate = true)
                .withProgress(0.5f)
        assertTrue(rolling.isRolling)

        val switches =
            listOf(
                key(ledgerId = "ledger-a", objectKey = "account-2", currencyCode = "CNY"),
                key(ledgerId = "ledger-a", objectKey = "account-1", currencyCode = "USD"),
                key(ledgerId = "ledger-b", objectKey = "account-1", currencyCode = "CNY"),
            )
        for (targetKey in switches) {
            val snapped = rolling.updated(key = targetKey, minorUnits = 77_777L, animate = true)
            assertFalse(snapped.isRolling, "switching $targetKey must snap instead of rolling")
            assertEquals(targetKey, snapped.key)
            assertEquals(77_777L, snapped.fromMinor)
            assertEquals(77_777L, snapped.toMinor)
            assertEquals(77_777L, snapped.visibleMinor())
            assertEquals(1f, snapped.progress)
        }
    }

    @Test
    fun ledgerReplacementRestoreGenerationMonthAndPrecisionChangesSnap() {
        val identity = key(ledgerId = "ledger-a", objectKey = "ledger-monthly-balance:2026-12", currencyCode = "CNY")
        val rolling =
            QuietAmountRollState
                .settled(identity, 10_000L)
                .updated(key = identity, minorUnits = 50_000L, animate = true)
                .withProgress(0.5f)
        assertTrue(rolling.isRolling)

        val replacements =
            listOf(
                "ledger replacement" to identity.copy(ledgerId = "ledger-b"),
                "restore generation" to identity.copy(ledgerGenerationKey = 1),
                "reporting month" to identity.copy(objectKey = "ledger-monthly-balance:2027-01"),
                "currency precision" to identity.copy(currencyPrecision = 3),
            )
        for ((reason, targetKey) in replacements) {
            val snapped = rolling.updated(key = targetKey, minorUnits = 77_777L, animate = true)
            assertFalse(snapped.isRolling, "$reason must snap instead of animating stale digits")
            assertEquals(targetKey, snapped.key)
            assertEquals(77_777L, snapped.fromMinor)
            assertEquals(77_777L, snapped.toMinor)
            assertEquals(77_777L, snapped.visibleMinor())
            assertEquals(1f, snapped.progress)
        }
    }

    @Test
    fun negativeValuesRollAndSettleExactly() {
        val identity = key(currencyCode = "USD")
        val start = QuietAmountRollState.settled(identity, minorUnits = -5_000L)
        val rolling = start.updated(key = identity, minorUnits = -1_000L, animate = true)
        assertTrue(rolling.isRolling)
        val mid = rolling.withProgress(0.5f).visibleMinor()!!
        assertTrue(mid in -5_000L..-1_000L)
        assertEquals(-1_000L, rolling.withProgress(1f).visibleMinor())
        assertEquals("-\$10.00", quietRolledAmountText(rolling.withProgress(1f), masked = false, precision = 2, currencyCode = "USD"))

        val crossing = QuietAmountRollState.settled(identity, 1_000L).updated(key = identity, -1_000L, animate = true)
        assertEquals(0L, crossing.withProgress(0.5f).visibleMinor())
        assertEquals(-1_000L, crossing.withProgress(1f).visibleMinor())
    }

    @Test
    fun extremeValuesRollWithoutOverflowAndSettleExactly() {
        val identity = key()
        val extreme = QuietAmountRollState.settled(identity, minorUnits = Long.MIN_VALUE)
        val rolling = extreme.updated(key = identity, minorUnits = Long.MAX_VALUE, animate = true)
        assertTrue(rolling.isRolling)
        assertEquals(Long.MIN_VALUE, rolling.visibleMinor())
        assertEquals(Long.MIN_VALUE, rolling.withProgress(0f).visibleMinor())
        assertEquals(-1L, rolling.withProgress(0.5f).visibleMinor())
        assertEquals(Long.MAX_VALUE, rolling.withProgress(1f).visibleMinor())
        assertFalse(rolling.withProgress(1f).isRolling)
        // The target is returned verbatim even for the extreme pair.
        assertEquals(Long.MAX_VALUE, quietInterpolateMinorUnits(Long.MIN_VALUE, Long.MAX_VALUE, 1f))
    }

    @Test
    fun disabledAnimationReducedMotionAndProgressSanitisingAllSnap() {
        val identity = key()
        val start = QuietAmountRollState.settled(identity, 0L)
        val noAnimation = start.updated(identity, 500L, animate = false)
        assertFalse(noAnimation.isRolling)
        assertEquals(500L, noAnimation.visibleMinor())
        val reduced = start.updated(identity, 500L, animate = true, reducedMotion = true)
        assertFalse(reduced.isRolling)
        assertEquals(500L, reduced.visibleMinor())

        val rolling = start.updated(identity, 1_000L, animate = true).withProgress(0.5f)
        assertEquals(500L, rolling.visibleMinor())
        val interruptedByReduced = rolling.updated(identity, 1_000L, animate = true, reducedMotion = true)
        assertFalse(interruptedByReduced.isRolling)
        assertEquals(1_000L, interruptedByReduced.visibleMinor())

        val fromRolling = start.updated(identity, 1_000L, animate = true)
        assertEquals(0f, fromRolling.withProgress(Float.NaN).progress)
        assertEquals(0f, fromRolling.withProgress(-1f).progress)
        assertEquals(1f, fromRolling.withProgress(2f).progress)
        assertFalse(fromRolling.withProgress(2f).isRolling)
        // A settled state ignores progress changes entirely.
        assertEquals(start, start.withProgress(0.25f))
    }

    @Test
    fun privacyWipeDropsDigitsImmediatelyAndUnmaskingSnaps() {
        val identity = key()
        val rolling =
            QuietAmountRollState
                .settled(identity, 9_999L)
                .updated(key = identity, minorUnits = 10_000L, animate = true)
                .withProgress(0.5f)
        assertTrue(rolling.isRolling)
        val displayedBeforeHide = quietRolledAmountText(rolling, masked = false, precision = 2)
        assertEquals("¥99.99", displayedBeforeHide)

        val hidden = rolling.updated(key = identity, minorUnits = 10_000L, animate = true, hidden = true)
        assertEquals(QuietAmountRollState.WIPED, hidden)
        assertEquals(null, hidden.visibleMinor())
        val hiddenText = quietRolledAmountText(hidden, masked = false, precision = 2)
        assertEquals(QUIET_AMOUNT_MASK_PLACEHOLDER, hiddenText)
        assertFalse(hiddenText.any { it in '0'..'9' }, "a wiped state must never leak an old digit")
        val maskedRolling = quietRolledAmountText(rolling, masked = true, precision = 2)
        assertEquals(QUIET_AMOUNT_MASK_PLACEHOLDER, maskedRolling)
        assertFalse(maskedRolling.any { it in '0'..'9' })

        val unmasked = hidden.updated(key = identity, minorUnits = 10_000L, animate = true)
        assertFalse(unmasked.isRolling, "unmasking snaps directly to the final value")
        assertEquals(10_000L, unmasked.visibleMinor())
        assertEquals("¥100.00", quietRolledAmountText(unmasked, masked = false, precision = 2))
    }

    private fun key(
        ledgerId: String = "ledger-1",
        objectKey: String = "balance",
        currencyCode: String = "CNY",
        currencyPrecision: Int = 2,
        ledgerGenerationKey: Int = 0,
    ): QuietAmountKey =
        QuietAmountKey(
            ledgerId = ledgerId,
            objectKey = objectKey,
            currencyCode = currencyCode,
            currencyPrecision = currencyPrecision,
            ledgerGenerationKey = ledgerGenerationKey,
        )
}
