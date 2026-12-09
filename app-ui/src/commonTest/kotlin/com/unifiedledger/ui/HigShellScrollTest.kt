package com.unifiedledger.ui

import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * D-S2-6 (spec §9.1/§9.2): the shell's scroll accumulator. The vectors pin the two thresholds, the
 * reset-at-top behaviour, the clamp, the nested-scroll adapter's sign convention — the shell must fold
 * what the CONTENT already consumed and must never consume a delta itself — and, per the S2 review's
 * P1-2, that the thresholds are PIXELS: the same dp numbers must be converted through the density
 * before they are compared with the pixel total.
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
        scroll.onScroll(HigShellScroll.TAB_MINIMIZED_DP.value)
        assertFalse(scroll.tabMinimized, "the threshold itself is not minimized: the rule is > 120dp")
        assertTrue(scroll.toolbarInline, "the bar is already inline at that depth")
        scroll.onScroll(HigShellScroll.TAB_MINIMIZED_DP.value + 0.5f)
        assertTrue(scroll.tabMinimized)
        assertEquals(HigShellScroll.TAB_MINIMIZED_DP.value * 2f + 0.5f, scroll.accumulated)
    }

    @Test
    fun theThresholdsArePixelsConvertedThroughTheDensity() {
        // P1-2: the accumulator's numbers are pixels. At 2.625× density, 36dp is 94.5px and 120dp is
        // 315px; the identical scroll distance crosses neither threshold at density 1.0's 36/120.
        val density = Density(2.625f)
        val inlinePx = with(density) { HigShellScroll.TOOLBAR_INLINE_DP.toPx() }
        val minimizedPx = with(density) { HigShellScroll.TAB_MINIMIZED_DP.toPx() }
        assertEquals(94.5f, inlinePx)
        assertEquals(315f, minimizedPx)

        val scroll =
            HigShellScroll(
                toolbarInlineThresholdPx = inlinePx,
                tabMinimizedThresholdPx = minimizedPx,
            )
        scroll.onScroll(94.4f)
        assertFalse(scroll.toolbarInline, "94.4px is still below the converted 36dp threshold")
        scroll.onScroll(0.1f)
        assertTrue(scroll.toolbarInline, "94.5px is the converted 36dp threshold")

        val minimized = HigShellScroll(tabMinimizedThresholdPx = minimizedPx)
        minimized.onScroll(314.9f)
        assertFalse(minimized.tabMinimized, "314.9px is still below the converted 120dp threshold")
        minimized.onScroll(0.1f)
        assertFalse(minimized.tabMinimized, "the threshold itself is not minimized: the rule is > 315px")
        minimized.onScroll(0.1f)
        assertTrue(minimized.tabMinimized)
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
