package com.unifiedledger.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * D-S2-6 (spec §9.1/§9.2): the shell's scroll accumulator. The vectors pin the two thresholds, the
 * reset-at-top behaviour, the clamp, and the nested-scroll adapter's sign convention — the shell must
 * fold what the CONTENT already consumed and must never consume a delta itself.
 */
class HigShellScrollTest {
    @Test
    fun theRestingShellShowsNeitherInlineToolbarNorMinimizedTabBar() {
        val scroll = HigShellScroll()
        assertEquals(0f, scroll.accumulated)
        assertFalse(scroll.toolbarInline)
        assertFalse(scroll.tabMinimized)
    }

    @Test
    fun theToolbarTurnsInlineAtThirtySixDpAndNotBefore() {
        val scroll = HigShellScroll()
        scroll.onScroll(35f)
        assertFalse(scroll.toolbarInline, "35dp is below the 36dp threshold")
        scroll.onScroll(1f)
        assertTrue(scroll.toolbarInline)
    }

    @Test
    fun theTabBarMinimizesOnlyPastOneHundredAndTwentyDp() {
        val scroll = HigShellScroll()
        scroll.onScroll(HigShellScroll.TAB_MINIMIZED_DP)
        assertFalse(scroll.tabMinimized, "the threshold itself is not minimized: the rule is > 120dp")
        assertTrue(scroll.toolbarInline, "the bar is already inline at that depth")
        scroll.onScroll(HigShellScroll.TAB_MINIMIZED_DP + 0.5f)
        assertTrue(scroll.tabMinimized)
        assertEquals(HigShellScroll.TAB_MINIMIZED_DP * 2f + 0.5f, scroll.accumulated)
    }

    @Test
    fun scrollingBackToTheTopResetsBothForms() {
        val scroll = HigShellScroll()
        scroll.onScroll(200f)
        assertTrue(scroll.toolbarInline)
        assertTrue(scroll.tabMinimized)
        scroll.onScroll(-150f)
        assertTrue(scroll.toolbarInline, "60dp is still past the inline threshold")
        assertFalse(scroll.tabMinimized)
        scroll.onScroll(-60f)
        assertEquals(0f, scroll.accumulated)
        assertFalse(scroll.toolbarInline)
        assertFalse(scroll.tabMinimized)
    }

    @Test
    fun theAccumulatorClampsAtZeroAndNeverAtAnUpperBound() {
        val scroll = HigShellScroll()
        scroll.onScroll(-40f)
        assertEquals(0f, scroll.accumulated)
        scroll.onScroll(10_000f)
        assertEquals(10_000f, scroll.accumulated)
        scroll.reset()
        assertEquals(0f, scroll.accumulated)
    }

    @Test
    fun aNonFiniteDeltaCannotPoisonTheAccumulator() {
        val scroll = HigShellScroll()
        scroll.onScroll(50f)
        scroll.onScroll(Float.NaN)
        assertEquals(50f, scroll.accumulated)
        assertTrue(scroll.toolbarInline)
    }
}
