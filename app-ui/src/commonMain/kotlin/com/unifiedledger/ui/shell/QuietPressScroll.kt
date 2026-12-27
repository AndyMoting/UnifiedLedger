package com.unifiedledger.ui.shell

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import kotlin.math.abs

/** Fallback touch slop for unit tests that do not have a platform ViewConfiguration. */
internal const val QUIET_PRESS_SCROLL_DEFAULT_SLOP_PX: Float = 24f

/** Outcome of a press/scroll arbitration step. */
internal enum class QuietPressScrollAction {
    NONE,
    ACTIVATE,
    CANCEL_PRESS,
}

/**
 * Pure press-versus-scroll arbitration: a press survives jitter inside [touchSlopPx] and activates
 * exactly once on release. Moving past the slop or a scroll taking over cancels the press for good,
 * so the matching release can never activate a click (zero accidental activation while scrolling).
 */
internal class QuietPressScrollGuard(
    private val touchSlopPx: Float = QUIET_PRESS_SCROLL_DEFAULT_SLOP_PX,
) {
    private var pressed: Boolean = false
    private var cancelled: Boolean = false
    private var totalDx: Float = 0f
    private var totalDy: Float = 0f

    val isPressed: Boolean get() = pressed
    val isCancelled: Boolean get() = cancelled

    fun onPress() {
        pressed = true
        cancelled = false
        totalDx = 0f
        totalDy = 0f
    }

    fun onMove(
        dx: Float,
        dy: Float,
    ): QuietPressScrollAction {
        if (!pressed || cancelled) return QuietPressScrollAction.NONE
        totalDx += dx
        totalDy += dy
        val slop = touchSlopPx.coerceAtLeast(0f)
        return if (abs(totalDx) > slop || abs(totalDy) > slop) {
            cancelLocked()
        } else {
            QuietPressScrollAction.NONE
        }
    }

    fun onScrollStarted(): QuietPressScrollAction {
        if (!pressed || cancelled) return QuietPressScrollAction.NONE
        return cancelLocked()
    }

    fun onRelease(): QuietPressScrollAction {
        if (!pressed || cancelled) {
            pressed = false
            return QuietPressScrollAction.NONE
        }
        pressed = false
        return QuietPressScrollAction.ACTIVATE
    }

    fun onCancel(): QuietPressScrollAction {
        if (!pressed || cancelled) {
            pressed = false
            return QuietPressScrollAction.NONE
        }
        return cancelLocked()
    }

    private fun cancelLocked(): QuietPressScrollAction {
        pressed = false
        cancelled = true
        return QuietPressScrollAction.CANCEL_PRESS
    }
}

/**
 * Maps one observed pointer frame to the press arbitration action. The first frame after the
 * initial down may carry the clickable's consumed down flag; that initial consumption is part of
 * the press, not a scroll takeover, so it is excluded from scroll detection.
 */
internal fun quietPressScrollFrameAction(
    guard: QuietPressScrollGuard,
    isInitialDownEvent: Boolean,
    changeConsumed: Boolean,
    dx: Float,
    dy: Float,
): QuietPressScrollAction =
    when {
        isInitialDownEvent -> QuietPressScrollAction.NONE
        changeConsumed -> guard.onScrollStarted()
        else -> guard.onMove(dx, dy)
    }

/**
 * Whether a cancelled pointer frame must be consumed so the descendant `clickable` cancels its own
 * pointer press on the Final pass. Compose's tap detector clicks on any up while its down is still
 * registered (even if the up change was consumed), but it cancels that down as soon as it sees a
 * consumed non-up change on the Final pass. Consuming a change another handler already consumed is
 * unnecessary because the clickable observes that consumption on its own.
 */
internal fun quietPressScrollConsumesCancelledChange(
    action: QuietPressScrollAction,
    changeConsumed: Boolean,
): Boolean = action == QuietPressScrollAction.CANCEL_PRESS && !changeConsumed

/** Cancels an in-flight press spring when a scroll takes over; reduced motion snaps to rest. */
internal fun QuietGlassButtonMotion.cancelForScroll(reduced: Boolean = false) {
    if (!isPressed && !isAnimating) return
    cancel(reduced = reduced)
}

/**
 * Observes pointer travel on a glass press target at [PointerEventPass.Final]; normal moves and
 * releases are never consumed. Once the touch passes the platform touch slop or another handler
 * consumes the gesture (the list scroll takes over on the same frame), the press spring is
 * cancelled immediately so the button cannot keep swelling during a scroll. A system cancel, the
 * tracked pointer disappearing from the event, or cancellation of the gesture coroutine also
 * cancels the press spring so a settled or in-flight press can never be left swelled.
 *
 * A scroll-cancelled pointer move is consumed on the Final pass (before the child clickable's
 * Final cancellation check) so the clickable drops its pointer press and can never activate on the
 * matching release. Pointer cancellation never touches keyboard (Enter/Space) or accessibility
 * semantics activation, which call the clickable's onClick directly and stay fully independent.
 */
@Composable
internal fun Modifier.quietGlassPressScrollGuard(
    motion: QuietGlassButtonMotion,
    reducedMotion: Boolean,
): Modifier {
    val latestMotion = rememberUpdatedState(motion)
    val latestReducedMotion = rememberUpdatedState(reducedMotion)
    return pointerInput(Unit) {
        val guard = QuietPressScrollGuard(viewConfiguration.touchSlop)
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            guard.onPress()
            var finished = false
            var initialDownPending = true
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null) {
                        // The tracked pointer vanished from the stream: treat it as a system cancel.
                        guard.onCancel()
                        latestMotion.value.cancelForScroll(latestReducedMotion.value)
                        finished = true
                        break
                    }
                    if (!change.pressed) {
                        // Compose has no dedicated PointerEventType.Cancel; a system cancel ends the
                        // gesture as a terminal event that is not a plain Release. A plain Release
                        // keeps the tap flourish, while cancellation (and the PressInteraction.Cancel
                        // from the clickable) returns the spring to rest immediately.
                        if (event.type != PointerEventType.Release) {
                            guard.onCancel()
                            latestMotion.value.cancelForScroll(latestReducedMotion.value)
                        } else {
                            guard.onRelease()
                        }
                        finished = true
                        break
                    }
                    val isInitialDownEvent = initialDownPending && !change.previousPressed
                    initialDownPending = false
                    val delta = if (change.isConsumed) null else change.positionChange()
                    val action =
                        quietPressScrollFrameAction(
                            guard = guard,
                            isInitialDownEvent = isInitialDownEvent,
                            changeConsumed = change.isConsumed,
                            dx = delta?.x ?: 0f,
                            dy = delta?.y ?: 0f,
                        )
                    if (action == QuietPressScrollAction.CANCEL_PRESS) {
                        if (quietPressScrollConsumesCancelledChange(action, change.isConsumed)) change.consume()
                        latestMotion.value.cancelForScroll(latestReducedMotion.value)
                    }
                }
            } finally {
                if (!finished) {
                    guard.onCancel()
                    latestMotion.value.cancelForScroll(latestReducedMotion.value)
                }
            }
        }
    }
}
