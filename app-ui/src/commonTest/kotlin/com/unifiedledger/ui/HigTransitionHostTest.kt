package com.unifiedledger.ui

import com.unifiedledger.ui.components.hig.pushDimAlpha
import com.unifiedledger.ui.components.hig.pushPageOffsetFraction
import com.unifiedledger.ui.components.hig.pushParentOffsetFraction
import com.unifiedledger.ui.components.hig.pushSettle
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * D-S2-5/G6 (spec §8.1/§8.2): the push transition's one settle domain and the three mappings built on
 * it. `entrance` is the 460ms push-in animation (`0→1`) and `gesture` is the platform's predictive-back
 * progress (`0→1`, how far the user has pulled the page BACK), so `settle = min(entrance, 1 - gesture)`.
 * The six expected decimals below are the spec's own arithmetic — parent `-28% × settle`, dim
 * `.12 × settle`, page `1 - settle` — asserted without a composition, a clock or a device.
 *
 * `1 - 0.4f` and `1 - 0.9f` are not exactly representable, so the settle vectors compare with a `1e-6`
 * tolerance while the mapped values (products by 1, ½ or 0 of exactly representable constants) compare
 * exactly. The numbers written in the assertions are still the spec's decimals.
 */
class HigTransitionHostTest {
    @Test
    fun theSettleDomainCombinesTheEntranceAndTheGesture() {
        assertEquals(1f, pushSettle(1f, 0f))
        assertClose(0.6f, pushSettle(1f, 0.4f))
        assertEquals(0.5f, pushSettle(0.5f, 0f))
        assertClose(0.1f, pushSettle(0.5f, 0.9f))
    }

    @Test
    fun aFullySettledPageHoldsTheParentAsideAndDimsItWhileThePageRestsAtZero() {
        assertEquals(-0.28f, pushParentOffsetFraction(1f))
        assertEquals(0.12f, pushDimAlpha(1f))
        assertEquals(0f, pushPageOffsetFraction(1f))
    }

    @Test
    fun aHalfSettledPageShowsHalfOfEveryMapping() {
        assertEquals(-0.14f, pushParentOffsetFraction(0.5f))
        assertEquals(0.06f, pushDimAlpha(0.5f))
        assertEquals(0.5f, pushPageOffsetFraction(0.5f))
    }

    @Test
    fun aGestureThatHasPulledThePageAllTheWayBackRestoresTheParentAndHidesThePageOffscreen() {
        assertEquals(0f, pushParentOffsetFraction(0f))
        assertEquals(0f, pushDimAlpha(0f))
        assertEquals(1f, pushPageOffsetFraction(0f))
    }

    @Test
    fun gestureProgressIsExactlyTheSpecsBackwardParallaxOnceThePushHasSettled() {
        // At entrance = 1: settle = 1 - p, so the page sits at p × 100% and the parent at -28% × (1 - p)
        // (§8.2). This is the equivalence the previous max(entrance, gesture) mapping lost.
        val halfPulled = pushSettle(1f, 0.5f)
        assertEquals(0.5f, pushPageOffsetFraction(halfPulled))
        assertEquals(-0.14f, pushParentOffsetFraction(halfPulled))
        assertEquals(0.06f, pushDimAlpha(halfPulled))
    }

    @Test
    fun theMappingsClampTheirInputIntoTheUnitInterval() {
        // A platform reporting past the edge must never drive a view off its bound (§8.2 回原位).
        assertEquals(-0.28f, pushParentOffsetFraction(2f))
        assertEquals(0.12f, pushDimAlpha(2f))
        assertEquals(0f, pushPageOffsetFraction(2f))
        assertEquals(0f, pushParentOffsetFraction(-1f))
        assertEquals(0f, pushDimAlpha(-1f))
        assertEquals(1f, pushPageOffsetFraction(-1f))
        assertEquals(1f, pushSettle(2f, -1f))
        assertEquals(0f, pushSettle(-1f, 2f))
    }

    @Test
    fun theSettleDomainStaysInsideTheUnitIntervalAndNeverRewindsACompletedPush() {
        val entrances = listOf(0f, 0.1f, 0.25f, 0.5f, 0.75f, 1f)
        val gestures = listOf(0f, 0.1f, 0.25f, 0.5f, 0.75f, 0.9f, 1f)
        entrances.forEach { entrance ->
            gestures.forEach { gesture ->
                val settle = pushSettle(entrance, gesture)
                assertTrue(settle in 0f..1f, "settle left the unit interval at entrance=$entrance gesture=$gesture")
                val parent = pushParentOffsetFraction(settle)
                assertTrue(parent >= -0.28f, "the parent over-shifted at entrance=$entrance gesture=$gesture")
                assertTrue(parent <= 0f, "the parent moved the wrong way at entrance=$entrance gesture=$gesture")
                val alpha = pushDimAlpha(settle)
                assertTrue(alpha >= 0f, "the dim went negative at entrance=$entrance gesture=$gesture")
                assertTrue(alpha <= 0.12f, "the dim exceeded the spec value at entrance=$entrance gesture=$gesture")
                val page = pushPageOffsetFraction(settle)
                assertTrue(page in 0f..1f, "the page left its one-width bound at entrance=$entrance gesture=$gesture")
            }
        }
        assertEquals(1f, pushSettle(1f, 0f), "a completed push stays completed with no gesture")
    }

    private fun assertClose(
        expected: Float,
        actual: Float,
    ) {
        assertTrue(abs(expected - actual) < 1e-6f, "expected $expected but was $actual")
    }
}
