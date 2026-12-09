package com.unifiedledger.ui

import com.unifiedledger.ui.components.hig.pushDimAlpha
import com.unifiedledger.ui.components.hig.pushPageOffsetFraction
import com.unifiedledger.ui.components.hig.pushParentOffsetFraction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * D-S2-5/G6 (spec §8.1/§8.2): the push transition's three pure mappings. The progress `p` is the system
 * predictive-back gesture's `0f..1f` value, so the vectors below are the spec's own arithmetic —
 * parent `-28% × (1-p)`, dim `.12 × (1-p)`, page `p × 100%` — asserted without a composition, a clock or
 * a device. (Every expected value below is exactly representable: the multiplications are by 1, ½ or 0.)
 */
class HigTransitionHostTest {
    @Test
    fun aFullyPushedInPageHoldsTheParentAtTwentyEightPercentAndDimsIt() {
        assertEquals(-0.28f, pushParentOffsetFraction(0f))
        assertEquals(0.12f, pushDimAlpha(0f))
        assertEquals(0f, pushPageOffsetFraction(0f))
    }

    @Test
    fun aCompletedGesturePutsTheParentBackAndThePageAtItsOwnPlace() {
        assertEquals(0f, pushParentOffsetFraction(1f))
        assertEquals(0f, pushDimAlpha(1f))
        assertEquals(1f, pushPageOffsetFraction(1f))
    }

    @Test
    fun halfWayThroughTheGestureTheParentRecoversHalfOfItsShiftAndDim() {
        assertEquals(-0.14f, pushParentOffsetFraction(0.5f))
        assertEquals(0.06f, pushDimAlpha(0.5f))
        assertEquals(0.5f, pushPageOffsetFraction(0.5f))
    }

    @Test
    fun theMappingsClampTheProgressIntoTheUnitInterval() {
        // A platform reporting past the edge must never drive a view off its bound (§8.2 回原位).
        assertEquals(0f, pushParentOffsetFraction(2f))
        assertEquals(0f, pushDimAlpha(2f))
        assertEquals(1f, pushPageOffsetFraction(2f))
        assertEquals(-0.28f, pushParentOffsetFraction(-1f))
        assertEquals(0.12f, pushDimAlpha(-1f))
        assertEquals(0f, pushPageOffsetFraction(-1f))
    }

    @Test
    fun theParentNeverMovesFurtherThanTheSpecsTwentyEightPercent() {
        // Every sample in the interval stays inside the spec's one bound: no monotonic overshoot.
        val samples = listOf(0f, 0.1f, 0.25f, 0.5f, 0.75f, 0.9f, 1f)
        samples.forEach { progress ->
            val offset = pushParentOffsetFraction(progress)
            assertTrue(offset >= -0.28f, "the parent over-shifted at p=$progress")
            assertTrue(offset <= 0f, "the parent moved the wrong way at p=$progress")
            val alpha = pushDimAlpha(progress)
            assertTrue(alpha >= 0f, "the dim went negative at p=$progress")
            assertTrue(alpha <= 0.12f, "the dim exceeded the spec value at p=$progress")
        }
    }
}
