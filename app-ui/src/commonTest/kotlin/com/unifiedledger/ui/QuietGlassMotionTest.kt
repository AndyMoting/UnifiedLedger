package com.unifiedledger.ui

import com.unifiedledger.ui.shell.QUIET_ICON_SWELL
import com.unifiedledger.ui.shell.QUIET_PRESS_DAMPING
import com.unifiedledger.ui.shell.QUIET_PRESS_FREQUENCY
import com.unifiedledger.ui.shell.QUIET_PRESS_SWELL
import com.unifiedledger.ui.shell.QUIET_PROMINENT_ICON_SWELL
import com.unifiedledger.ui.shell.QUIET_PROMINENT_PRESS_SWELL
import com.unifiedledger.ui.shell.QUIET_PROMINENT_QUICK_RELEASE_DAMPING
import com.unifiedledger.ui.shell.QUIET_PROMINENT_WAVE_SCALE
import com.unifiedledger.ui.shell.QUIET_QUICK_RELEASE_DAMPING
import com.unifiedledger.ui.shell.QUIET_QUICK_TAP_THRESHOLD
import com.unifiedledger.ui.shell.QUIET_SPRING_MAX_STEP_SECONDS
import com.unifiedledger.ui.shell.QUIET_WAVE_SCALE
import com.unifiedledger.ui.shell.QuietGlassButtonMotion
import com.unifiedledger.ui.shell.QuietGlassProminentProfile
import com.unifiedledger.ui.shell.QuietGlassStandardProfile
import com.unifiedledger.ui.shell.QuietPressScrollAction
import com.unifiedledger.ui.shell.QuietPressScrollGuard
import com.unifiedledger.ui.shell.cancelForScroll
import com.unifiedledger.ui.shell.quietPressScrollConsumesCancelledChange
import com.unifiedledger.ui.shell.quietPressScrollFrameAction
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
    fun profilesMatchMidnightGlassTuning() {
        assertEquals(0.07f, QuietGlassStandardProfile.pressSwell, 1e-6f)
        assertEquals(0.03f, QuietGlassStandardProfile.iconSwell, 1e-6f)
        assertEquals(0.025f, QuietGlassStandardProfile.waveScale, 1e-6f)
        assertEquals(28.0, QuietGlassStandardProfile.pressFrequency, 1e-9)
        assertEquals(0.82, QuietGlassStandardProfile.pressDamping, 1e-9)
        assertEquals(0.70, QuietGlassStandardProfile.quickReleaseDamping, 1e-9)

        assertEquals(0.09f, QuietGlassProminentProfile.pressSwell, 1e-6f)
        assertEquals(0.045f, QuietGlassProminentProfile.iconSwell, 1e-6f)
        assertEquals(0.045f, QuietGlassProminentProfile.waveScale, 1e-6f)
        assertEquals(28.0, QuietGlassProminentProfile.pressFrequency, 1e-9)
        assertEquals(0.78, QuietGlassProminentProfile.pressDamping, 1e-9)
        assertEquals(0.65, QuietGlassProminentProfile.quickReleaseDamping, 1e-9)

        assertEquals(QUIET_PRESS_SWELL, QuietGlassStandardProfile.pressSwell, 0f)
        assertEquals(QUIET_ICON_SWELL, QuietGlassStandardProfile.iconSwell, 0f)
        assertEquals(QUIET_WAVE_SCALE, QuietGlassStandardProfile.waveScale, 0f)
        assertEquals(QUIET_PRESS_FREQUENCY, QuietGlassStandardProfile.pressFrequency, 0.0)
        assertEquals(QUIET_PRESS_DAMPING, QuietGlassStandardProfile.pressDamping, 0.0)
        assertEquals(QUIET_QUICK_RELEASE_DAMPING, QuietGlassStandardProfile.quickReleaseDamping, 0.0)

        assertEquals(QUIET_PROMINENT_PRESS_SWELL, QuietGlassProminentProfile.pressSwell, 0f)
        assertEquals(QUIET_PROMINENT_ICON_SWELL, QuietGlassProminentProfile.iconSwell, 0f)
        assertEquals(QUIET_PROMINENT_WAVE_SCALE, QuietGlassProminentProfile.waveScale, 0f)
        assertEquals(
            QUIET_PROMINENT_QUICK_RELEASE_DAMPING,
            QuietGlassProminentProfile.quickReleaseDamping,
            0.0,
        )
    }

    @Test
    fun standardPressConvergesToTheQuietSwellTargets() {
        val motion = QuietGlassButtonMotion()
        motion.begin()
        assertTrue(motion.isPressed)
        assertTrue(motion.isAnimating)

        assertTrue(stepUntilSettled(motion))
        assertEquals(1.07f, motion.scale, 1e-4f)
        assertEquals(1.03f, motion.iconScale, 1e-4f)
        assertEquals(1f + QUIET_PRESS_SWELL, motion.scale, 1e-6f)
        assertEquals(1f + QUIET_ICON_SWELL, motion.iconScale, 1e-6f)
        assertEquals(1f, motion.pressure, 1e-4f)
        assertFalse(motion.isAnimating)
    }

    @Test
    fun prominentPressConvergesToTheBeadSwellTargets() {
        val motion = QuietGlassButtonMotion(QuietGlassProminentProfile)
        motion.begin()
        assertTrue(motion.isPressed)
        assertTrue(motion.isAnimating)

        assertTrue(stepUntilSettled(motion))
        assertEquals(1.09f, motion.scale, 1e-4f)
        assertEquals(1.045f, motion.iconScale, 1e-4f)
        assertEquals(1f + QUIET_PROMINENT_PRESS_SWELL, motion.scale, 1e-6f)
        assertEquals(1f + QUIET_PROMINENT_ICON_SWELL, motion.iconScale, 1e-6f)
        assertEquals(1f, motion.pressure, 1e-4f)
        assertFalse(motion.isAnimating)

        assertTrue(stepUntilSettledAfterRelease(motion))
        assertEquals(1f, motion.scale, 1e-4f)
        assertEquals(1f, motion.iconScale, 1e-4f)
        assertEquals(0f, motion.pressure, 1e-4f)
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
        assertEquals(1.07f, motion.scale, 1e-4f)
    }

    @Test
    fun prominentBeginMidReboundKeepsPositionAndVelocity() {
        val motion = QuietGlassButtonMotion(QuietGlassProminentProfile)
        motion.begin()
        var guard = 0
        while (motion.position < 0.8 && guard < MAX_FRAMES) {
            advanceFrame(motion)
            guard++
        }
        assertTrue(motion.position >= 0.8)

        motion.release()
        guard = 0
        while (!(motion.velocity < -0.01 && motion.position > 0.0) && guard < MAX_FRAMES) {
            advanceFrame(motion)
            guard++
        }
        assertTrue(motion.velocity < -0.01)
        val positionBefore = motion.position
        val velocityBefore = motion.velocity

        motion.begin()
        assertEquals(positionBefore, motion.position, 1e-12)
        assertEquals(velocityBefore, motion.velocity, 1e-12)
        assertTrue(motion.position in 0.0..1.0)

        assertTrue(stepUntilSettled(motion))
        assertEquals(1.09f, motion.scale, 1e-4f)
    }

    @Test
    fun quickTapFinishesRisingBeforeReleasing() {
        assertQuickTapFlourishes(QuietGlassButtonMotion())
        assertQuickTapFlourishes(QuietGlassButtonMotion(QuietGlassProminentProfile))
    }

    private fun assertQuickTapFlourishes(motion: QuietGlassButtonMotion) {
        motion.begin()
        advanceFrame(motion)
        advanceFrame(motion)
        val atRelease = motion.pressure
        assertTrue(atRelease < QUIET_QUICK_TAP_THRESHOLD)

        motion.release()
        assertTrue(motion.isAnimating)
        var peak = atRelease
        var peakScale = motion.scale
        var frames = 0
        while (motion.isAnimating && frames < MAX_FRAMES) {
            advanceFrame(motion)
            if (motion.pressure > peak) {
                peak = motion.pressure
                peakScale = motion.scale
            }
            frames++
        }
        assertFalse(motion.isAnimating, "quick tap should settle within the frame budget")
        assertTrue(peak > atRelease + 0.5f, "quick tap should rise to a full flourish before releasing")
        assertTrue(peak >= 0.95f, "quick tap flourish should reach near full press")
        assertEquals(
            1f + motion.profile.pressSwell * peak,
            peakScale,
            1e-5f,
        )
        assertEquals(1f, motion.scale, 1e-4f)
        assertEquals(0f, motion.pressure, 1e-3f)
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
        assertEquals(0f, motion.pressure, 1e-3f)
    }

    @Test
    fun reducedMotionSnapsImmediatelyWithoutBounce() {
        assertReducedMotionSnaps(QuietGlassButtonMotion(), QUIET_PRESS_SWELL, QUIET_ICON_SWELL)
        assertReducedMotionSnaps(
            QuietGlassButtonMotion(QuietGlassProminentProfile),
            QUIET_PROMINENT_PRESS_SWELL,
            QUIET_PROMINENT_ICON_SWELL,
        )
    }

    private fun assertReducedMotionSnaps(
        motion: QuietGlassButtonMotion,
        pressSwell: Float,
        iconSwell: Float,
    ) {
        motion.begin(reduced = true)
        assertEquals(1f + pressSwell, motion.scale, 1e-6f)
        assertEquals(1f + iconSwell, motion.iconScale, 1e-6f)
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

        val prominentClamped = QuietGlassButtonMotion(QuietGlassProminentProfile)
        val prominentDirect = QuietGlassButtonMotion(QuietGlassProminentProfile)
        prominentClamped.begin()
        prominentDirect.begin()
        prominentClamped.advance(5.0)
        prominentDirect.advance(QUIET_SPRING_MAX_STEP_SECONDS)
        assertEquals(prominentDirect.position, prominentClamped.position, 1e-12)
        assertEquals(prominentDirect.velocity, prominentClamped.velocity, 1e-12)
        assertTrue(prominentClamped.position in 0.0..0.2)
    }

    @Test
    fun cancelAbandonsQuickReleaseAndReturnsToRest() {
        val motion = QuietGlassButtonMotion()
        motion.begin()
        advanceFrame(motion)
        advanceFrame(motion)
        assertTrue(motion.pressure < QUIET_QUICK_TAP_THRESHOLD)
        motion.release()
        assertTrue(motion.isAnimating, "a quick tap keeps its flourish until cancelled")
        assertFalse(motion.isPressed)

        motion.cancel()
        assertFalse(motion.isPressed)
        assertTrue(stepUntilSettled(motion), "cancel returns the spring to rest")
        assertEquals(1f, motion.scale, 1e-4f)
        assertEquals(0f, motion.pressure, 1e-3f)

        // Releasing or cancelling at rest is a harmless no-op.
        motion.release()
        motion.cancel()
        assertFalse(motion.isAnimating)
        assertEquals(1f, motion.scale, 1e-6f)
    }

    @Test
    fun reducedMotionCancelAndSnapKeepAStaticPressedStateWithoutSpringTravel() {
        val motion = QuietGlassButtonMotion()
        motion.begin()
        advanceFrame(motion)
        val midPressure = motion.pressure
        assertTrue(midPressure in 0f..1f)

        // Turning reduced motion on mid-press drops the spring travel but keeps the pressed state.
        motion.snapForReducedMotion()
        assertTrue(motion.isPressed)
        assertEquals(1f, motion.pressure, 1e-6f)
        assertEquals(1f + QUIET_PRESS_SWELL, motion.scale, 1e-6f)
        assertEquals(1f + QUIET_ICON_SWELL, motion.iconScale, 1e-6f)
        assertFalse(motion.isAnimating)

        motion.cancel(reduced = true)
        assertFalse(motion.isPressed)
        assertEquals(0f, motion.pressure, 1e-6f)
        assertEquals(1f, motion.scale, 1e-6f)
        assertFalse(motion.isAnimating)

        // Snapping outside a press targets rest.
        motion.begin(reduced = true)
        assertTrue(motion.isPressed)
        motion.release(reduced = true)
        motion.snapForReducedMotion()
        assertEquals(0f, motion.pressure, 1e-6f)
        assertEquals(1f, motion.scale, 1e-6f)
        assertFalse(motion.isAnimating)
    }

    @Test
    fun beginDuringQuickReleaseFlourishContinuesFromTheCurrentPosition() {
        val motion = QuietGlassButtonMotion()
        motion.begin()
        advanceFrame(motion)
        advanceFrame(motion)
        motion.release()
        advanceFrame(motion)
        assertTrue(motion.isAnimating)
        val positionBefore = motion.position
        val velocityBefore = motion.velocity
        assertTrue(positionBefore in 0.0..1.0)

        motion.begin()
        assertEquals(positionBefore, motion.position, 1e-12)
        assertEquals(velocityBefore, motion.velocity, 1e-12)
        assertTrue(motion.isPressed)
        assertTrue(stepUntilSettled(motion))
        assertEquals(1f + QUIET_PRESS_SWELL, motion.scale, 1e-4f)
        assertEquals(1f, motion.pressure, 1e-4f)
    }

    @Test
    fun settledSpringSnapsExactlyToTargetAndRestReleaseCancelAreNoOps() {
        val motion = QuietGlassButtonMotion()
        motion.begin()
        assertTrue(stepUntilSettled(motion))
        assertEquals(1.0, motion.position, 0.0)
        assertEquals(0.0, motion.velocity, 0.0)
        assertEquals(1f, motion.pressure, 0f)
        assertEquals(1f + QUIET_PRESS_SWELL, motion.scale, 0f)

        motion.release()
        assertTrue(stepUntilSettled(motion))
        assertEquals(0.0, motion.position, 0.0)
        assertEquals(0.0, motion.velocity, 0.0)
        assertEquals(0f, motion.pressure, 0f)
        assertEquals(1f, motion.scale, 0f)
        assertEquals(1f, motion.iconScale, 0f)
        assertFalse(motion.isAnimating)

        // Releasing and cancelling at rest must not disturb the exact settled scale.
        motion.release()
        assertFalse(motion.isAnimating)
        assertEquals(1f, motion.scale, 0f)
        assertEquals(0f, motion.pressure, 0f)
        motion.cancel()
        assertFalse(motion.isAnimating)
        assertEquals(1f, motion.scale, 0f)
        assertEquals(0f, motion.pressure, 0f)
        assertEquals(0.0, motion.position, 0.0)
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

    @Test
    fun scrollTakingOverMidPressCancelsSpringAndReleaseNeverClicks() {
        val guard = QuietPressScrollGuard(touchSlopPx = 8f)
        val motion = QuietGlassButtonMotion()
        assertEquals(QuietPressScrollAction.NONE, guard.onRelease())
        guard.onPress()
        assertTrue(guard.isPressed)
        motion.begin()
        advanceFrame(motion)
        advanceFrame(motion)
        assertTrue(motion.pressure in 0f..1f)
        assertTrue(motion.scale > 1f)

        assertEquals(QuietPressScrollAction.CANCEL_PRESS, guard.onScrollStarted())
        motion.cancelForScroll()
        assertFalse(guard.isPressed)
        assertTrue(guard.isCancelled)
        assertEquals(
            QuietPressScrollAction.NONE,
            guard.onRelease(),
            "a scroll-cancelled press can never activate a click",
        )
        assertTrue(stepUntilSettled(motion))
        assertEquals(1f, motion.scale, 1e-4f)
        assertEquals(1f, motion.iconScale, 1e-4f)
        assertEquals(0f, motion.pressure, 1e-3f)
        assertFalse(motion.isPressed)
        assertFalse(motion.isAnimating)
    }

    @Test
    fun dragBeyondSlopCancelsPressButJitterWithinSlopStillTaps() {
        val tapGuard = QuietPressScrollGuard(touchSlopPx = 8f)
        tapGuard.onPress()
        assertEquals(QuietPressScrollAction.NONE, tapGuard.onMove(3f, 4f))
        assertEquals(QuietPressScrollAction.NONE, tapGuard.onMove(2f, 1f))
        assertEquals(QuietPressScrollAction.ACTIVATE, tapGuard.onRelease())
        assertEquals(QuietPressScrollAction.NONE, tapGuard.onRelease(), "one click per press")

        val scrollGuard = QuietPressScrollGuard(touchSlopPx = 8f)
        scrollGuard.onPress()
        assertEquals(QuietPressScrollAction.CANCEL_PRESS, scrollGuard.onMove(0f, 9f))
        assertEquals(QuietPressScrollAction.NONE, scrollGuard.onMove(0f, 20f))
        assertEquals(QuietPressScrollAction.NONE, scrollGuard.onScrollStarted())
        assertEquals(QuietPressScrollAction.NONE, scrollGuard.onRelease())
        // After a cancelled gesture a fresh press works again.
        scrollGuard.onPress()
        assertFalse(scrollGuard.isCancelled)
        assertEquals(QuietPressScrollAction.ACTIVATE, scrollGuard.onRelease())

        val cancelGuard = QuietPressScrollGuard(touchSlopPx = 8f)
        cancelGuard.onPress()
        assertEquals(QuietPressScrollAction.CANCEL_PRESS, cancelGuard.onCancel())
        assertEquals(QuietPressScrollAction.NONE, cancelGuard.onCancel())
        assertEquals(QuietPressScrollAction.NONE, cancelGuard.onRelease())
        assertEquals(QuietPressScrollAction.CANCEL_PRESS, quietPressNoiseGuard())
    }

    @Test
    fun initialConsumedDownIsIgnoredAndScrollCancelConsumesOnlyThePointerMove() {
        val guard = QuietPressScrollGuard(touchSlopPx = 8f)
        guard.onPress()
        assertEquals(
            QuietPressScrollAction.NONE,
            quietPressScrollFrameAction(guard, isInitialDownEvent = true, changeConsumed = true, dx = 0f, dy = 0f),
        )
        assertTrue(guard.isPressed)
        assertFalse(guard.isCancelled)
        assertEquals(
            QuietPressScrollAction.NONE,
            quietPressScrollFrameAction(guard, isInitialDownEvent = false, changeConsumed = false, dx = 2f, dy = 1f),
        )
        assertEquals(
            QuietPressScrollAction.CANCEL_PRESS,
            quietPressScrollFrameAction(guard, isInitialDownEvent = false, changeConsumed = false, dx = 0f, dy = 9f),
        )
        assertTrue(
            quietPressScrollConsumesCancelledChange(QuietPressScrollAction.CANCEL_PRESS, changeConsumed = false),
            "a slop-cancelled pointer move must be consumed so clickable cancels its pointer press",
        )
        assertFalse(
            quietPressScrollConsumesCancelledChange(QuietPressScrollAction.CANCEL_PRESS, changeConsumed = true),
            "a scroll-consumed move is already visible to the clickable cancellation check",
        )
        assertFalse(quietPressScrollConsumesCancelledChange(QuietPressScrollAction.NONE, changeConsumed = false))
        assertFalse(quietPressScrollConsumesCancelledChange(QuietPressScrollAction.ACTIVATE, changeConsumed = false))
        assertEquals(
            QuietPressScrollAction.NONE,
            guard.onRelease(),
            "the release after a scroll-cancelled drag can never activate a click",
        )
        guard.onPress()
        assertEquals(QuietPressScrollAction.ACTIVATE, guard.onRelease())

        val tapGuard = QuietPressScrollGuard(touchSlopPx = 8f)
        tapGuard.onPress()
        assertEquals(
            QuietPressScrollAction.NONE,
            quietPressScrollFrameAction(tapGuard, isInitialDownEvent = true, changeConsumed = true, dx = 0f, dy = 0f),
        )
        assertEquals(
            QuietPressScrollAction.NONE,
            quietPressScrollFrameAction(tapGuard, isInitialDownEvent = false, changeConsumed = false, dx = 1f, dy = 1f),
        )
        assertEquals(QuietPressScrollAction.ACTIVATE, tapGuard.onRelease())
    }

    @Test
    fun reducedMotionScrollCancelSnapsToRestWithoutSpringTravel() {
        val guard = QuietPressScrollGuard(touchSlopPx = 8f)
        val motion = QuietGlassButtonMotion()
        guard.onPress()
        motion.begin(reduced = true)
        assertEquals(1f + QUIET_PRESS_SWELL, motion.scale, 1e-6f)
        assertFalse(motion.isAnimating)
        assertEquals(QuietPressScrollAction.CANCEL_PRESS, guard.onScrollStarted())
        motion.cancelForScroll(reduced = true)
        assertEquals(QuietPressScrollAction.NONE, guard.onRelease())
        assertFalse(motion.isAnimating)
        assertEquals(1f, motion.scale, 1e-6f)
        assertEquals(1f, motion.iconScale, 1e-6f)
        assertEquals(0f, motion.pressure, 1e-6f)
        assertFalse(motion.isPressed)
        // Cancelling at rest is a no-op and never restarts the spring.
        motion.cancelForScroll(reduced = true)
        assertFalse(motion.isAnimating)
    }

    @Test
    fun scrollCancelOfSettledPressWakesTheReturnSpring() {
        val motion = QuietGlassButtonMotion()
        motion.begin()
        assertTrue(stepUntilSettled(motion))
        assertEquals(1f, motion.pressure, 0f)
        assertEquals(1f + QUIET_PRESS_SWELL, motion.scale, 0f)
        assertTrue(motion.isPressed)
        assertFalse(motion.isAnimating, "a settled press stops ticking frames")
        val settledEpoch = motion.animationEpoch

        motion.cancelForScroll()
        assertTrue(motion.isAnimating, "cancelForScroll must restart the return spring after a settled press")
        assertTrue(motion.animationEpoch > settledEpoch, "cancelForScroll must wake the frame loop")
        assertFalse(motion.isPressed)

        assertTrue(stepUntilSettled(motion))
        assertEquals(0.0, motion.position, 0.0)
        assertEquals(0.0, motion.velocity, 0.0)
        assertEquals(0f, motion.pressure, 0f)
        assertEquals(1f, motion.scale, 0f)
        assertEquals(1f, motion.iconScale, 0f)
        assertFalse(motion.isAnimating)

        // Reduced motion snaps to rest immediately and still bumps the wake-up signal.
        motion.begin()
        assertTrue(stepUntilSettled(motion))
        assertFalse(motion.isAnimating)
        val reducedEpoch = motion.animationEpoch
        motion.cancelForScroll(reduced = true)
        assertFalse(motion.isAnimating)
        assertTrue(motion.animationEpoch > reducedEpoch)
        assertEquals(0f, motion.pressure, 0f)
        assertEquals(1f, motion.scale, 0f)
        assertEquals(0.0, motion.position, 0.0)

        // Cancelling at rest stays a no-op and never bumps the wake-up signal.
        val restEpoch = motion.animationEpoch
        motion.cancelForScroll()
        assertEquals(restEpoch, motion.animationEpoch)
        assertFalse(motion.isAnimating)
    }

    private fun quietPressNoiseGuard(): QuietPressScrollAction {
        val guard = QuietPressScrollGuard(touchSlopPx = 8f)
        assertEquals(QuietPressScrollAction.NONE, guard.onMove(50f, 50f))
        assertEquals(QuietPressScrollAction.NONE, guard.onScrollStarted())
        assertEquals(QuietPressScrollAction.NONE, guard.onCancel())
        assertEquals(QuietPressScrollAction.NONE, guard.onRelease())
        guard.onPress()
        return guard.onMove(10f, 0f)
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

    private fun stepUntilSettledAfterRelease(motion: QuietGlassButtonMotion): Boolean {
        motion.release()
        return stepUntilSettled(motion)
    }

    private companion object {
        const val FRAME_SECONDS = 1.0 / 60.0
        const val MAX_FRAMES = 1000
    }
}
