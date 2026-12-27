package com.unifiedledger.ui

import com.unifiedledger.ui.shell.WalletDeckDragMotion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WalletDeckDragMotionTest {
    @Test
    fun draggingFollowsPointerOneToOneAndIgnoresHomeSpringUntilRelease() {
        val motion = WalletDeckDragMotion()
        assertFalse(motion.isDragging)
        assertFalse(motion.isAnimating)
        assertEquals(0f, motion.offset)
        motion.beginDrag()
        assertTrue(motion.isDragging)
        motion.dragBy(12.5f)
        assertEquals(12.5f, motion.offset)
        motion.dragBy(-40.25f)
        assertEquals(-27.75f, motion.offset)
        motion.dragTo(-180f)
        assertEquals(-180f, motion.offset)
        motion.advance(0.016)
        assertEquals(-180f, motion.offset, "the spring must not move the offset while dragging")
        assertTrue(motion.isDragging)
        assertFalse(motion.isAnimating)
    }

    @Test
    fun springStartsOnlyOnReleaseAndConvergesToExactZeroResidualTarget() {
        val motion = WalletDeckDragMotion()
        motion.beginDrag()
        motion.dragTo(-120f)
        motion.release(target = 0f, velocity = 0f)
        assertFalse(motion.isDragging)
        assertTrue(motion.isAnimating)
        assertEquals(-120f, motion.offset, "release itself must not teleport the card")
        motion.advance(0.016)
        assertTrue(motion.offset != -120f, "the spring moves on the following frame")

        var guard = 0
        while (motion.isAnimating && guard < 2_000) {
            motion.advance(0.016)
            guard++
        }
        assertTrue(guard < 2_000)
        assertFalse(motion.isAnimating)
        assertEquals(0f, motion.offset)
        assertEquals(0.0, motion.position)
        assertEquals(0.0, motion.velocity)
        motion.advance(0.016)
        assertEquals(0f, motion.offset)
        assertEquals(0.0, motion.velocity)
    }

    @Test
    fun beginningDragMidSpringContinuesSmoothlyFromCurrentPositionWithoutJump() {
        val motion = WalletDeckDragMotion()
        motion.beginDrag()
        motion.dragTo(220f)
        motion.release(target = 0f, velocity = 0f)
        repeat(4) { motion.advance(0.016) }
        assertTrue(motion.isAnimating)
        val mid = motion.offset
        assertTrue(mid != 0f && mid != 220f)

        val continued = motion.beginDrag()
        assertEquals(mid, continued)
        assertEquals(mid, motion.offset, "interrupting the spring must not jump")
        assertTrue(motion.isDragging)
        assertFalse(motion.isAnimating)
        assertEquals(0.0, motion.velocity, "beginning a drag resets residual spring velocity")
        val expected = mid + 18f
        motion.dragBy(18f)
        assertEquals(expected, motion.offset)
        motion.advance(0.016)
        assertEquals(expected, motion.offset)
        motion.release(target = 0f, reducedMotion = false)
        while (motion.isAnimating) motion.advance(0.016)
        assertEquals(0f, motion.offset)
        assertEquals(0.0, motion.velocity)
    }

    @Test
    fun releaseVelocityContinuesMotionAndReducedMotionSnapsInstantToTarget() {
        val motion = WalletDeckDragMotion()
        motion.beginDrag()
        motion.dragTo(-10f)
        motion.release(target = 0f, velocity = 4f, reducedMotion = false)
        assertTrue(motion.isAnimating)
        motion.advance(0.016)
        assertTrue(motion.offset > -10f, "release velocity continues the motion")
        var guard = 0
        while (motion.isAnimating && guard < 2_000) {
            motion.advance(0.016)
            guard++
        }
        assertTrue(guard < 2_000)
        assertEquals(0f, motion.offset)
        assertEquals(0.0, motion.velocity)

        val reduced = WalletDeckDragMotion()
        reduced.beginDrag()
        reduced.dragTo(150f)
        reduced.release(target = 0f, velocity = 3f, reducedMotion = true)
        assertEquals(0f, reduced.offset)
        assertFalse(reduced.isDragging)
        assertFalse(reduced.isAnimating)
        assertEquals(0.0, reduced.position)
        assertEquals(0.0, reduced.velocity)
        reduced.advance(0.016)
        assertEquals(0f, reduced.offset)

        val cancelled = WalletDeckDragMotion()
        cancelled.beginDrag()
        cancelled.dragTo(-90f)
        cancelled.release(target = 0f, velocity = 2f)
        cancelled.snapToRest()
        assertEquals(0f, cancelled.offset)
        assertFalse(cancelled.isAnimating)
        assertFalse(cancelled.isDragging)
        assertEquals(0.0, cancelled.velocity)
    }
}
