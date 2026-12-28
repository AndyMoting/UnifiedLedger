package com.unifiedledger.ui.shell

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs
import kotlin.time.TimeSource

/**
 * Connects one pointer stream to the pure wallet-deck reducer. The modifier never mutates account
 * order or selection directly; it only dispatches pointer events and lets the caller apply the
 * returned transition and effects. Reserved regions (the peel-film handle) are not claimed.
 */
@Composable
internal fun rememberWalletDeckGestureModifier(
    context: WalletDeckGestureContext,
    onGestureEvent: (WalletDeckGestureEvent, WalletDeckGestureContext) -> WalletDeckGestureTransition,
    resetKey: Any? = Unit,
): Modifier {
    val latestContext = rememberUpdatedState(context)
    val latestHandler = rememberUpdatedState(onGestureEvent)
    return Modifier.pointerInput(resetKey) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val pointerId = down.id.walletGestureId()
            val downX = down.position.x
            val downY = down.position.y
            var currentState =
                latestHandler
                    .value(
                        WalletDeckGestureEvent.PointerDown(pointerId, downX, downY),
                        latestContext.value,
                    ).state
            if (currentState.mode == WalletDeckGestureMode.IDLE) return@awaitEachGesture
            val longPressMillis = viewConfiguration.longPressTimeoutMillis
            val startedAt = TimeSource.Monotonic.markNow()
            var longPressPending = currentState.mode == WalletDeckGestureMode.PRESS
            var suppressTap = false
            while (true) {
                val event =
                    if (longPressPending) {
                        val remaining = longPressMillis - startedAt.elapsedNow().inWholeMilliseconds
                        if (remaining <= 0L) {
                            null
                        } else {
                            withTimeoutOrNull(remaining) { awaitPointerEvent(PointerEventPass.Initial) }
                        }
                    } else {
                        awaitPointerEvent(PointerEventPass.Initial)
                    }
                if (event == null) {
                    val transition =
                        latestHandler.value(
                            WalletDeckGestureEvent.LongPress(pointerId),
                            latestContext.value,
                        )
                    currentState = transition.state
                    longPressPending = false
                    if (currentState.mode == WalletDeckGestureMode.IDLE) return@awaitEachGesture
                    continue
                }
                val pressedChanges = event.changes.filter { it.pressed }
                if (pressedChanges.size > 1) {
                    val other = pressedChanges.firstOrNull { it.id != down.id }?.id?.walletGestureId() ?: 0L
                    pressedChanges.forEach { it.consume() }
                    latestHandler.value(
                        WalletDeckGestureEvent.SecondPointerDown(other),
                        latestContext.value,
                    )
                    return@awaitEachGesture
                }
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null) {
                    latestHandler.value(WalletDeckGestureEvent.PointerCancel(pointerId), latestContext.value)
                    return@awaitEachGesture
                }
                if (!change.pressed) {
                    val x = change.position.x
                    val y = change.position.y
                    if (suppressTap || shouldConsumeOnRelease(currentState.mode)) change.consume()
                    latestHandler.value(
                        WalletDeckGestureEvent.PointerUp(pointerId, x, y),
                        latestContext.value,
                    )
                    return@awaitEachGesture
                }
                val x = change.position.x
                val y = change.position.y
                val beforeMode = currentState.mode
                val transition =
                    latestHandler.value(
                        WalletDeckGestureEvent.PointerMove(pointerId, x, y),
                        latestContext.value,
                    )
                currentState = transition.state
                longPressPending = longPressPending && currentState.mode == WalletDeckGestureMode.PRESS
                if (shouldConsumeOnMove(currentState.mode)) {
                    change.consume()
                } else if (currentState.mode == WalletDeckGestureMode.PRESS && beforeMode == WalletDeckGestureMode.PRESS) {
                    val dy = y - downY
                    val dx = x - downX
                    val slop = latestContext.value.touchSlop
                    if (dy < 0f && abs(dy) >= slop && abs(dx) < abs(dy)) {
                        // Upward movement that has not yet reached expand-all remains a deck drag:
                        // absorb it so a LazyColumn does not scroll and no click fires.
                        suppressTap = true
                        change.consume()
                    }
                }
                if (currentState.mode == WalletDeckGestureMode.IDLE && beforeMode != WalletDeckGestureMode.IDLE) {
                    return@awaitEachGesture
                }
            }
        }
    }
}

private fun PointerId.walletGestureId(): Long = hashCode().toLong()

private fun shouldConsumeOnMove(mode: WalletDeckGestureMode): Boolean =
    mode == WalletDeckGestureMode.FAN_PREVIEW ||
        mode == WalletDeckGestureMode.ROTATE ||
        mode == WalletDeckGestureMode.EXPAND_ALL

private fun shouldConsumeOnRelease(mode: WalletDeckGestureMode): Boolean =
    mode == WalletDeckGestureMode.FAN_PREVIEW ||
        mode == WalletDeckGestureMode.ROTATE ||
        mode == WalletDeckGestureMode.EXPAND_ALL
