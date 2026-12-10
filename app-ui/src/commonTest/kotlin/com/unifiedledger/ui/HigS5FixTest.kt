package com.unifiedledger.ui

import com.unifiedledger.ui.components.hig.pushPageOffsetFraction
import com.unifiedledger.ui.components.hig.pushSettle
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * D-S5f-1/D-S5f-2 (spec §8.2/§10.7): the two facts this batch adds that have a pure, composition-free
 * face.
 *
 * The version seam's projection decides whether the about page renders a version row at all: absent,
 * blank and whitespace-only platform facts must read as `null` (no row, never a placeholder), and a
 * real `versionName` passes through unchanged.
 *
 * The bounded release replaces the one-frame page reset of a cancelled predictive-back gesture. The
 * upstream `PredictiveBackHandler` emits no decreasing samples after a let-go-without-completing, so
 * the holder records the progress it was released from and the host unwinds a `1f → 0f` ramp over
 * ~200 ms on the shared curve. The tests below pin that state machine — release on
 * `update → cancel`, no release after `commit()` or after a gesture that had already reached the far
 * end, and a new sample superseding the release — plus the projection the draw phase samples.
 */
class HigS5FixTest {
    @Test
    fun theVersionSeamRendersNothingWhenThePlatformHasNoRealName() {
        assertNull(higAboutVersionLabel(null))
        assertNull(higAboutVersionLabel(""))
        assertNull(higAboutVersionLabel("   "))
    }

    @Test
    fun theVersionSeamPassesTheSystemsNameThrough() {
        assertEquals("1.2.3", higAboutVersionLabel("1.2.3"))
        assertEquals("1.2.3", higAboutVersionLabel(" 1.2.3 "))
    }

    @Test
    fun aCancelledGestureRecordsTheProgressItWasReleasedFrom() {
        val holder = HigBackProgress()
        holder.update(0.4f, direction = 7)
        holder.cancel()
        assertEquals(0f, holder.progress)
        assertEquals(HigBackProgress.DIRECTION_NONE, holder.direction)
        assertEquals(1, holder.releaseSerial)
        assertClose(0.4f, holder.releasedGesture(1f))
        // A second release is a fresh one, so the host's trigger changes again.
        holder.update(0.6f)
        holder.cancel()
        assertEquals(2, holder.releaseSerial)
        assertClose(0.6f, holder.releasedGesture(1f))
    }

    @Test
    fun theReleaseRampUnwindsFromTheGesturePointToRest() {
        val holder = HigBackProgress()
        holder.update(0.4f)
        holder.cancel()
        assertClose(0.4f, holder.releasedGesture(1f))
        assertClose(0.2f, holder.releasedGesture(0.5f))
        assertClose(0f, holder.releasedGesture(0f))
        // The ramp input is clamped, so a frame clock overshoot cannot drive the page off its bound.
        assertClose(0.4f, holder.releasedGesture(2f))
        assertClose(0f, holder.releasedGesture(-1f))
    }

    @Test
    fun aLiveSampleSupersedesAPendingRelease() {
        val holder = HigBackProgress()
        holder.update(0.4f)
        holder.cancel()
        holder.update(0.25f)
        assertEquals(0.25f, holder.progress)
        assertClose(0.25f, holder.releasedGesture(1f))
        assertClose(0.25f, holder.releasedGesture(0f))
    }

    @Test
    fun aCommittedGestureStaysPinnedAndIsNeverUnwound() {
        val holder = HigBackProgress()
        holder.update(0.4f)
        holder.commit()
        assertEquals(1f, holder.progress)
        assertClose(1f, holder.releasedGesture(1f))
        // The bridge runs its cancellation report in `finally`, i.e. after a completed gesture too;
        // that must not start the bounded release.
        holder.cancel()
        assertEquals(0, holder.releaseSerial)
        assertEquals(0f, holder.progress)
        assertClose(0f, holder.releasedGesture(1f))
    }

    @Test
    fun aGestureThatReachedTheFarEndCountsAsCompleted() {
        val holder = HigBackProgress()
        holder.update(1f)
        holder.cancel()
        assertEquals(0, holder.releaseSerial)
        assertClose(0f, holder.releasedGesture(1f))
    }

    @Test
    fun aRestingHolderHasNothingToRelease() {
        val holder = HigBackProgress()
        holder.cancel()
        assertEquals(0, holder.releaseSerial)
        assertEquals(0f, holder.progress)
        assertClose(0f, holder.releasedGesture(1f))
    }

    @Test
    fun aHalfPulledCancelledPageStartsWhereTheFingerLeftItAndReachesRest() {
        val holder = HigBackProgress()
        holder.update(0.4f)
        holder.cancel()
        val releasedSettle = pushSettle(1f, holder.releasedGesture(1f))
        assertClose(0.6f, releasedSettle)
        assertClose(0.4f, pushPageOffsetFraction(releasedSettle))
        val restSettle = pushSettle(1f, holder.releasedGesture(0f))
        assertClose(1f, restSettle)
        assertClose(0f, pushPageOffsetFraction(restSettle))
    }

    private fun assertClose(
        expected: Float,
        actual: Float,
    ) {
        assertTrue(abs(expected - actual) < 1e-6f, "expected $expected but was $actual")
    }
}
