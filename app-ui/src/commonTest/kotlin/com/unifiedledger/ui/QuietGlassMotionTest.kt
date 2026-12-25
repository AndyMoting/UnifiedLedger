package com.unifiedledger.ui

import com.unifiedledger.ui.shell.QUIET_ICON_SWELL
import com.unifiedledger.ui.shell.QUIET_PRESS_SWELL
import com.unifiedledger.ui.shell.QUIET_QUICK_TAP_THRESHOLD
import com.unifiedledger.ui.shell.QUIET_SPRING_MAX_STEP_SECONDS
import com.unifiedledger.ui.shell.QuietGlassButtonMotion
import com.unifiedledger.ui.shell.quietQuickEntryEntranceState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Wave 3 C3: the calm glass-button spring state and the Quick Entry spring entrance curve.
 */
class QuietGlassMotionTest {
    @Test
    fun restsAtUnitScaleAndZeroPressure() {
        val motion = QuietGlassButtonMotion()
        assertEquals(1f, motion.scale)
        assertEquals(1f, motion.iconScale)
        assertEquals(0f, motion.pressure)
        assertFalse(motion.isPressed)
        assertFalse(motion.isAnimating)
    }

    @Test
    fun pressConvergesToTheQuietSwellTargets() {
        val motion = QuietGlassButtonMotion()
        motion.begin()
        assertTrue(motion.isPressed)
        assertTrue(motion.isAnimating)

        assertTrue(stepUntilSettled(motion))
        assertEquals(1.045f, motion.scale, 1e-4f)
        assertEquals(1.02f, motion.iconScale, 1e-4f)
        assertEquals(1f + QUIET_PRESS_SWELL, motion.scale, 1e-6f)
        assertEquals(1f + QUIET_ICON_SWELL, motion.iconScale, 1e-6f)
        assertEquals(1f, motion.pressure, 1e-4f)
        assertFalse(motion.isAnimating)
    }

    @Test
    fun beginMidReboundKeepsPositionAndVelocity() {
        val motion = QuietGlassButtonMotion()
        motion.begin()
        var guard = 0
        while (motion.position < 0.8 && guard < MAX_FRAMES) {
            advanceFrame(motion)
            guard++
        }
        assertTrue(motion.position >= 0.8, "press should rise above the quick-tap threshold")

        motion.release()
        guard = 0
        while (!(motion.velocity < -0.01 && motion.position > 0.0) && guard < MAX_FRAMES) {
            advanceFrame(motion)
            guard++
        }
        assertTrue(motion.velocity < -0.01, "release should be rebounding toward rest")
        val positionBefore = motion.position
        val velocityBefore = motion.velocity
        assertTrue(positionBefore in 0.0..1.0)

        motion.begin()
        assertEquals(positionBefore, motion.position, 1e-12)
        assertEquals(velocityBefore, motion.velocity, 1e-12)
        assertTrue(motion.position in 0.0..1.0, "catch-mid-rebound must not snap to 0 or 1")

        assertTrue(stepUntilSettled(motion))
        assertEquals(1.045f, motion.scale, 1e-4f)
    }

    @Test
    fun quickTapFinishesRisingBeforeReleasing() {
        val motion = QuietGlassButtonMotion()
        motion.begin()
        advanceFrame(motion)
        advanceFrame(motion)
        val atRelease = motion.pressure
        assertTrue(atRelease < QUIET_QUICK_TAP_THRESHOLD)

        motion.release()
        assertTrue(motion.isAnimating)
        var peak = atRelease
        var frames = 0
        while (motion.isAnimating && frames < MAX_FRAMES) {
            advanceFrame(motion)
            peak = maxOf(peak, motion.pressure)
            frames++
        }
        assertFalse(motion.isAnimating, "quick tap should settle within the frame budget")
        assertTrue(peak > atRelease + 0.5f, "quick tap should rise to a full flourish before releasing")
        assertTrue(peak >= 0.95f, "quick tap flourish should reach near full press")
        assertEquals(1f, motion.scale, 1e-4f)
        assertEquals(0f, motion.pressure, 1e-4f)
    }

    @Test
    fun settleStopsTheFrameLoopCleanly() {
        val motion = QuietGlassButtonMotion()
        motion.begin()
        var frames = 0
        while (motion.isAnimating && frames < MAX_FRAMES) {
            advanceFrame(motion)
            frames++
        }
        assertFalse(motion.isAnimating, "press spring should settle and stop the frame loop")
        assertTrue(frames < MAX_FRAMES)

        val settledScale = motion.scale
        motion.advance(FRAME_SECONDS)
        assertEquals(settledScale, motion.scale)

        motion.release()
        assertTrue(motion.isAnimating, "release restarts the frame loop")
        assertTrue(stepUntilSettled(motion))
        assertEquals(1f, motion.scale, 1e-4f)
        assertEquals(0f, motion.pressure, 1e-4f)
    }

    @Test
    fun reducedMotionSnapsImmediatelyWithoutBounce() {
        val motion = QuietGlassButtonMotion()
        motion.begin(reduced = true)
        assertEquals(1f + QUIET_PRESS_SWELL, motion.scale, 1e-6f)
        assertEquals(1f + QUIET_ICON_SWELL, motion.iconScale, 1e-6f)
        assertEquals(1f, motion.pressure, 1e-6f)
        assertEquals(1.0, motion.position, 1e-12)
        assertFalse(motion.isAnimating)

        motion.release(reduced = true)
        assertEquals(1f, motion.scale, 1e-6f)
        assertEquals(1f, motion.iconScale, 1e-6f)
        assertEquals(0f, motion.pressure, 1e-6f)
        assertEquals(0.0, motion.position, 1e-12)
        assertFalse(motion.isAnimating)
    }

    @Test
    fun largeFrameGapIsClampedToTheMaximumStep() {
        val clamped = QuietGlassButtonMotion()
        val direct = QuietGlassButtonMotion()
        clamped.begin()
        direct.begin()

        clamped.advance(5.0)
        direct.advance(QUIET_SPRING_MAX_STEP_SECONDS)

        assertEquals(direct.position, clamped.position, 1e-12)
        assertEquals(direct.velocity, clamped.velocity, 1e-12)
        assertTrue(clamped.position.isFinite())
        assertTrue(clamped.velocity.isFinite())
        assertTrue(clamped.position in 0.0..0.2, "one 40ms step cannot jump to full press")

        val before = clamped.position
        clamped.advance(0.0)
        clamped.advance(-1.0)
        clamped.advance(Double.NaN)
        assertEquals(before, clamped.position, 1e-12)
    }

    @Test
    fun quickEntryEntranceInterpolatesFromLiftToRest() {
        val start = quietQuickEntryEntranceState(0f)
        assertEquals(1f, start.translationFraction)
        assertEquals(0.985f, start.scale)
        assertEquals(0f, start.alpha)

        val end = quietQuickEntryEntranceState(1f)
        assertEquals(0f, end.translationFraction)
        assertEquals(1f, end.scale)
        assertEquals(1f, end.alpha)

        val over = quietQuickEntryEntranceState(2f)
        assertEquals(0f, over.translationFraction)
        assertEquals(1f, over.scale)
        assertEquals(1f, over.alpha)
    }

    private fun advanceFrame(motion: QuietGlassButtonMotion) {
        motion.advance(FRAME_SECONDS)
    }

    private fun stepUntilSettled(motion: QuietGlassButtonMotion): Boolean {
        var frames = 0
        while (motion.isAnimating && frames < MAX_FRAMES) {
            advanceFrame(motion)
            frames++
        }
        return !motion.isAnimating
    }

    private companion object {
        const val FRAME_SECONDS = 1.0 / 60.0
        const val MAX_FRAMES = 1000
    }
}
