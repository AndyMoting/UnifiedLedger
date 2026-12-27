package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal const val WALLET_DECK_SETTLE_STIFFNESS: Double = 28.0
internal const val WALLET_DECK_SETTLE_DAMPING: Double = 0.82

/**
 * Drag/spring controller for the wallet deck.
 *
 * While dragging the offset follows the pointer exactly one-to-one and [advance] is ignored; the
 * spring only takes over after [release]. A new [beginDrag] mid-spring snapshots the current
 * position with zero velocity so interrupting a settle continues smoothly without a jump, and
 * the shared [QuietGlassSpring] lands on the exact target with zero residual velocity.
 */
internal class WalletDeckDragMotion(
    private val spring: QuietGlassSpring = QuietGlassSpring(WALLET_DECK_SETTLE_STIFFNESS, WALLET_DECK_SETTLE_DAMPING),
) {
    var offset: Float by mutableFloatStateOf(0f)
        private set
    var isDragging: Boolean by mutableStateOf(false)
        private set
    var isAnimating: Boolean by mutableStateOf(false)
        private set

    /** Unclamped spring position, exposed for continuity checks. */
    internal val position: Double get() = spring.value

    /** Unclamped spring velocity, exposed for continuity checks. */
    internal val velocity: Double get() = spring.velocity

    fun beginDrag(): Float {
        val current = offset
        isDragging = true
        isAnimating = false
        spring.snapTo(current.toDouble())
        offset = current
        return offset
    }

    fun dragBy(delta: Float) {
        if (!isDragging) return
        dragTo(offset + delta)
    }

    fun dragTo(value: Float) {
        if (!isDragging) return
        spring.snapTo(value.toDouble())
        offset = value
    }

    fun release(
        target: Float = 0f,
        velocity: Float = 0f,
        reducedMotion: Boolean = false,
    ) {
        isDragging = false
        if (reducedMotion) {
            spring.snapTo(target.toDouble())
            offset = target
            isAnimating = false
            return
        }
        spring.value = offset.toDouble()
        spring.target = target.toDouble()
        spring.velocity = velocity.toDouble()
        if (spring.isSettled()) {
            spring.snapTo(target.toDouble())
            offset = target
            isAnimating = false
        } else {
            offset = spring.value.toFloat()
            isAnimating = true
        }
    }

    fun advance(dtSeconds: Double) {
        if (!isAnimating || isDragging) return
        spring.step(dtSeconds)
        offset = spring.value.toFloat()
        isAnimating = !spring.isSettled()
    }

    fun snapToRest() {
        isDragging = false
        isAnimating = false
        spring.snapTo(0.0)
        offset = 0f
    }
}
