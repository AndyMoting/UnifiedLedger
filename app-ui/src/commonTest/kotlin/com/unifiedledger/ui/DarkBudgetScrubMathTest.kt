package com.unifiedledger.ui

import com.unifiedledger.ui.shell.BUDGET_SCRUB_AXIS_LOCK_RATIO
import com.unifiedledger.ui.shell.BUDGET_SCRUB_STEP_DP
import com.unifiedledger.ui.shell.DEFAULT_CNY_STEP_MINOR
import com.unifiedledger.ui.shell.budgetScrubAxisLocked
import com.unifiedledger.ui.shell.budgetScrubSteps
import com.unifiedledger.ui.shell.budgetScrubVerticalWins
import com.unifiedledger.ui.shell.formatBudgetScrubText
import com.unifiedledger.ui.shell.scrubBudgetMinor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkBudgetScrubMathTest {
    @Test
    fun constantsMatchContract() {
        assertEquals(12f, BUDGET_SCRUB_STEP_DP)
        assertEquals(100L, DEFAULT_CNY_STEP_MINOR)
        assertEquals(1.5f, BUDGET_SCRUB_AXIS_LOCK_RATIO)
    }

    @Test
    fun exactIntegerStepsAddAndSubtractMinorUnits() {
        assertEquals(13350L, scrubBudgetMinor(12850L, 5L))
        assertEquals(12850L, scrubBudgetMinor(12850L, -5L))
        assertEquals(12350L, scrubBudgetMinor(12850L, -5L, 100L))
        assertEquals(12850L, scrubBudgetMinor(12850L, 0L))
        assertEquals(100L, scrubBudgetMinor(0L, 1L))
        assertEquals(200L, scrubBudgetMinor(150L, 1L, 50L))
        assertEquals(13550L, scrubBudgetMinor(12850L, 5L, 140L))
    }

    @Test
    fun fractionalDigitsArePreservedAcrossSteps() {
        val start = 12850L
        val up = scrubBudgetMinor(start, 5L)!!
        assertEquals("128.50", formatBudgetScrubText(start, 2))
        assertEquals("133.50", formatBudgetScrubText(up, 2))
        val down = scrubBudgetMinor(start, -5L)!!
        assertEquals("123.50", formatBudgetScrubText(down, 2))
        assertEquals(start, scrubBudgetMinor(up, -5L))
        val fine = scrubBudgetMinor(12875L, 2L, 25L)
        assertEquals(12925L, fine)
        assertEquals("129.25", formatBudgetScrubText(fine!!, 2))
    }

    @Test
    fun nonPositiveResultsAreRejected() {
        assertNull(scrubBudgetMinor(100L, -1L))
        assertNull(scrubBudgetMinor(50L, -1L))
        assertNull(scrubBudgetMinor(12850L, -129L))
        assertNull(scrubBudgetMinor(0L, 0L))
        assertNull(scrubBudgetMinor(-100L, 0L))
        assertEquals(50L, scrubBudgetMinor(150L, -1L))
    }

    @Test
    fun nonPositiveStepMinorIsRejected() {
        assertNull(scrubBudgetMinor(100L, 1L, 0L))
        assertNull(scrubBudgetMinor(100L, 1L, -100L))
    }

    @Test
    fun longOverflowAndUnderflowAreRejected() {
        assertNull(scrubBudgetMinor(Long.MAX_VALUE - 50L, 1L, 100L))
        assertNull(scrubBudgetMinor(Long.MAX_VALUE, 1L))
        assertNull(scrubBudgetMinor(100L, Long.MAX_VALUE))
        assertNull(scrubBudgetMinor(100L, Long.MAX_VALUE, 2L))
        assertNull(scrubBudgetMinor(100L, Long.MIN_VALUE))
        assertNull(scrubBudgetMinor(Long.MAX_VALUE - 200L, -Long.MAX_VALUE, 1L))
        assertNull(scrubBudgetMinor(Long.MIN_VALUE, 1L))
        assertNull(scrubBudgetMinor(Long.MIN_VALUE, -1L, 100L))
        assertEquals(Long.MAX_VALUE, scrubBudgetMinor(Long.MAX_VALUE, 0L))
    }

    @Test
    fun zeroStepsReturnsInitialWhenPositive() {
        assertEquals(12850L, scrubBudgetMinor(12850L, 0L, DEFAULT_CNY_STEP_MINOR))
        assertNull(scrubBudgetMinor(0L, 0L, DEFAULT_CNY_STEP_MINOR))
    }

    @Test
    fun formattingIsExactWithoutFloatingPoint() {
        assertEquals("0.05", formatBudgetScrubText(5L, 2))
        assertEquals("0.01", formatBudgetScrubText(1L, 2))
        assertEquals("100", formatBudgetScrubText(100L, 0))
        assertEquals("12345678901234567.89", formatBudgetScrubText(1234567890123456789L, 2))
        assertEquals("0.000001", formatBudgetScrubText(1L, 6))
        assertEquals("-1.25", formatBudgetScrubText(-125L, 2))
    }

    @Test
    fun stepsTruncateTowardZeroPerDetent() {
        assertEquals(0L, budgetScrubSteps(0f, 12f))
        assertEquals(0L, budgetScrubSteps(11.9f, 12f))
        assertEquals(1L, budgetScrubSteps(12f, 12f))
        assertEquals(1L, budgetScrubSteps(23.9f, 12f))
        assertEquals(2L, budgetScrubSteps(24f, 12f))
        assertEquals(-1L, budgetScrubSteps(-23.9f, 12f))
        assertEquals(-2L, budgetScrubSteps(-24f, 12f))
    }

    @Test
    fun degenerateStepInputsYieldZero() {
        assertEquals(0L, budgetScrubSteps(50f, 0f))
        assertEquals(0L, budgetScrubSteps(50f, -12f))
        assertEquals(0L, budgetScrubSteps(Float.NaN, 12f))
        assertEquals(0L, budgetScrubSteps(Float.POSITIVE_INFINITY, 12f))
        assertEquals(0L, budgetScrubSteps(50f, Float.NaN))
        assertEquals(0L, budgetScrubSteps(50f, Float.POSITIVE_INFINITY))
    }

    @Test
    fun axisLockRequiresTouchSlopAndRatio() {
        assertFalse(budgetScrubAxisLocked(0f, 0f, 8f))
        assertFalse(budgetScrubAxisLocked(7.9f, 0f, 8f))
        assertTrue(budgetScrubAxisLocked(8.1f, 0f, 8f))
        assertTrue(budgetScrubAxisLocked(10f, 6f, 8f))
        assertFalse(budgetScrubAxisLocked(9f, 6f, 8f))
        assertFalse(budgetScrubAxisLocked(12f, 8f, 8f))
        assertFalse(budgetScrubAxisLocked(20f, 20f, 8f))
        assertTrue(budgetScrubAxisLocked(-20f, 5f, 8f))
    }

    @Test
    fun verticalWinsOnceSlopIsPassedWithoutHorizontalLock() {
        assertFalse(budgetScrubVerticalWins(3f, 4f, 8f))
        assertTrue(budgetScrubVerticalWins(0f, 9f, 8f))
        assertTrue(budgetScrubVerticalWins(9f, 9f, 8f))
        assertTrue(budgetScrubVerticalWins(-9f, 0f, 8f))
    }
}
