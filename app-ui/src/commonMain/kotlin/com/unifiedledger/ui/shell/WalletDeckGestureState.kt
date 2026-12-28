package com.unifiedledger.ui.shell

import com.unifiedledger.domain.AccountId
import com.unifiedledger.ui.FeedbackPolicy
import kotlin.math.abs

internal const val WALLET_DECK_PEEL_FILM_HANDLE_OWNER: String = "peel-film-handle"
internal const val WALLET_DECK_PEEL_FILM_HANDLE_DP: Float = 44f
internal const val WALLET_DECK_GESTURE_TOUCH_SLOP: Float = 12f
internal const val WALLET_DECK_ROTATE_THRESHOLD: Float = 48f
internal const val WALLET_DECK_ROTATE_STEP_DISTANCE: Float = 160f
internal const val WALLET_DECK_EXPAND_THRESHOLD: Float = 64f

internal enum class WalletDeckGestureMode {
    IDLE,
    PRESS,
    FAN_PREVIEW,
    ROTATE,
    EXPAND_ALL,
    SCROLLING,
}

internal enum class WalletDeckGestureRegion {
    DECK,
    PEEL_FILM_HANDLE,
}

/**
 * An explicitly reserved screen region (in deck-local pixels) owned by another gesture, such as the
 * peel-film handle in the bottom-right corner of the main card. A pointer down inside it is never claimed by the deck
 * state machine so the reserved owner can handle it first.
 */
internal data class WalletDeckReservedRegion(
    val owner: String = WALLET_DECK_PEEL_FILM_HANDLE_OWNER,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    fun contains(
        x: Float,
        y: Float,
    ): Boolean = x >= left && x < right && y >= top && y < bottom

    companion object {
        internal fun peelFilmHandle(
            deckWidth: Float,
            pxPerDp: Float = 1f,
            widthDp: Float = WALLET_DECK_PEEL_FILM_HANDLE_DP,
            heightDp: Float = WALLET_DECK_PEEL_FILM_HANDLE_DP,
            cardHeightDp: Float = WALLET_DECK_MAIN_CARD_HEIGHT_DP.toFloat(),
        ): WalletDeckReservedRegion {
            val width = widthDp * pxPerDp
            val height = heightDp * pxPerDp
            val cardBottom = cardHeightDp * pxPerDp
            return WalletDeckReservedRegion(
                owner = WALLET_DECK_PEEL_FILM_HANDLE_OWNER,
                left = (deckWidth - width).coerceAtLeast(0f),
                top = (cardBottom - height).coerceAtLeast(0f),
                right = deckWidth.coerceAtLeast(0f),
                bottom = cardBottom.coerceAtLeast(0f),
            )
        }
    }
}

internal data class WalletDeckGestureCardZone(
    val accountId: AccountId,
    val top: Float,
    val bottom: Float,
) {
    fun contains(y: Float): Boolean = y >= top && y < bottom
}

internal data class WalletDeckGestureContext(
    val visibleAccountIds: List<AccountId>,
    val activeAccountId: AccountId?,
    val cardZones: List<WalletDeckGestureCardZone>,
    val deckWidth: Float,
    val deckHeight: Float,
    val touchSlop: Float = WALLET_DECK_GESTURE_TOUCH_SLOP,
    val rotateThreshold: Float = WALLET_DECK_ROTATE_THRESHOLD,
    val rotateStepDistance: Float = WALLET_DECK_ROTATE_STEP_DISTANCE,
    val expandThreshold: Float = WALLET_DECK_EXPAND_THRESHOLD,
    val reservedRegions: List<WalletDeckReservedRegion> = emptyList(),
    val cycleAccountIds: List<AccountId> = visibleAccountIds,
) {
    fun zoneAtY(y: Float): WalletDeckGestureCardZone? = cardZones.firstOrNull { it.contains(y) }

    fun accountAtY(y: Float): AccountId? = zoneAtY(y)?.accountId

    fun contains(
        x: Float,
        y: Float,
    ): Boolean = x >= 0f && x < deckWidth && y >= 0f && y < deckHeight

    fun regionAt(
        x: Float,
        y: Float,
    ): WalletDeckGestureRegion =
        if (reservedRegions.any { it.contains(x, y) }) {
            WalletDeckGestureRegion.PEEL_FILM_HANDLE
        } else {
            WalletDeckGestureRegion.DECK
        }
}

/** Builds the pure gesture context from the display-only layout in deck-local pixels. */
internal fun walletDeckGestureContext(
    layout: WalletDeckLayout,
    activeAccountId: AccountId? = layout.main?.account?.accountId,
    pxPerDp: Float = 1f,
    deckWidth: Float = Float.POSITIVE_INFINITY,
    touchSlop: Float = WALLET_DECK_GESTURE_TOUCH_SLOP * pxPerDp,
    rotateThreshold: Float = WALLET_DECK_ROTATE_THRESHOLD * pxPerDp,
    rotateStepDistance: Float = WALLET_DECK_ROTATE_STEP_DISTANCE * pxPerDp,
    expandThreshold: Float = WALLET_DECK_EXPAND_THRESHOLD * pxPerDp,
    reservedRegions: List<WalletDeckReservedRegion>? = null,
): WalletDeckGestureContext {
    val zones =
        buildList {
            layout.main?.let { main ->
                add(
                    WalletDeckGestureCardZone(
                        accountId = main.account.accountId,
                        top = 0f,
                        bottom = WALLET_DECK_MAIN_CARD_HEIGHT_DP * pxPerDp,
                    ),
                )
            }
            layout.headers.forEach { slot ->
                add(
                    WalletDeckGestureCardZone(
                        accountId = slot.item.account.accountId,
                        top = slot.topDp * pxPerDp,
                        bottom = slot.bottomDp * pxPerDp,
                    ),
                )
            }
        }
    val regions =
        reservedRegions
            ?: if (deckWidth.isFinite()) {
                listOf(WalletDeckReservedRegion.peelFilmHandle(deckWidth = deckWidth, pxPerDp = pxPerDp))
            } else {
                emptyList()
            }
    return WalletDeckGestureContext(
        visibleAccountIds = layout.visibleCards.map { it.account.accountId },
        cycleAccountIds = layout.cycleAccountIds,
        activeAccountId = activeAccountId,
        cardZones = zones,
        deckWidth = deckWidth,
        deckHeight = layout.totalHeightDp * pxPerDp,
        touchSlop = touchSlop,
        rotateThreshold = rotateThreshold,
        rotateStepDistance = rotateStepDistance,
        expandThreshold = expandThreshold,
        reservedRegions = regions,
    )
}

/** Pointer/gesture state without any copy of the selected active account. */
internal data class WalletDeckGestureState(
    val mode: WalletDeckGestureMode = WalletDeckGestureMode.IDLE,
    val pointerId: Long? = null,
    val startAccountId: AccountId? = null,
    val hoverId: AccountId? = null,
    val startX: Float = 0f,
    val startY: Float = 0f,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val lastX: Float = 0f,
    val lastY: Float = 0f,
) {
    val isActive: Boolean get() = mode != WalletDeckGestureMode.IDLE

    val isFanPreview: Boolean get() = mode == WalletDeckGestureMode.FAN_PREVIEW

    val isRotating: Boolean get() = mode == WalletDeckGestureMode.ROTATE

    val hoverAccountId: AccountId?
        get() = if (mode == WalletDeckGestureMode.FAN_PREVIEW) hoverId else null
}

internal sealed interface WalletDeckGestureEvent {
    data class PointerDown(
        val pointerId: Long,
        val x: Float,
        val y: Float,
    ) : WalletDeckGestureEvent

    data class PointerMove(
        val pointerId: Long,
        val x: Float,
        val y: Float,
    ) : WalletDeckGestureEvent

    data class PointerUp(
        val pointerId: Long,
        val x: Float,
        val y: Float,
    ) : WalletDeckGestureEvent

    data class PointerCancel(
        val pointerId: Long? = null,
    ) : WalletDeckGestureEvent

    data class LongPress(
        val pointerId: Long? = null,
    ) : WalletDeckGestureEvent

    data class SecondPointerDown(
        val pointerId: Long,
    ) : WalletDeckGestureEvent
}

internal enum class WalletDeckGestureSource {
    FAN_PREVIEW,
    SWIPE_ROTATE,
    TAP,
    KEYBOARD,
    ACCESSIBILITY,
}

internal enum class WalletDeckCycleDirection {
    PREVIOUS,
    NEXT,
}

internal sealed interface WalletDeckGestureEffect {
    data class ConfirmSelection(
        val accountId: AccountId,
        val source: WalletDeckGestureSource,
    ) : WalletDeckGestureEffect

    data object RequestExpandAll : WalletDeckGestureEffect
}

internal data class WalletDeckGestureTransition(
    val state: WalletDeckGestureState,
    val effects: List<WalletDeckGestureEffect> = emptyList(),
    val ownsPointer: Boolean = true,
)

private fun idleTransition(ownsPointer: Boolean = false): WalletDeckGestureTransition = WalletDeckGestureTransition(state = WalletDeckGestureState(), ownsPointer = ownsPointer)

/**
 * Pure wallet-deck gesture reducer.
 *
 * Long press enters [WalletDeckGestureMode.FAN_PREVIEW] and only scrubs a hover id; nothing is
 * committed until pointer up emits one [WalletDeckGestureEffect.ConfirmSelection] for the final
 * settled account. Horizontal swipes enter [WalletDeckGestureMode.ROTATE] and similarly commit at
 * most one final target on up. Upward swipes enter [WalletDeckGestureMode.EXPAND_ALL]; downward
 * vertical movement enters [WalletDeckGestureMode.SCROLLING] and never switches cards. Finger
 * exit, pointer cancel and a second pointer cancel with zero effects.
 */
internal fun walletDeckGestureReduce(
    state: WalletDeckGestureState,
    event: WalletDeckGestureEvent,
    context: WalletDeckGestureContext,
): WalletDeckGestureTransition {
    return when (event) {
        is WalletDeckGestureEvent.PointerDown -> {
            if (state.isActive) {
                if (state.pointerId == event.pointerId) return WalletDeckGestureTransition(state = state)
                return idleTransition()
            }
            if (context.regionAt(event.x, event.y) != WalletDeckGestureRegion.DECK) return idleTransition()
            if (!context.contains(event.x, event.y)) return idleTransition()
            val zone = context.zoneAtY(event.y) ?: return idleTransition()
            return WalletDeckGestureTransition(
                state =
                    WalletDeckGestureState(
                        mode = WalletDeckGestureMode.PRESS,
                        pointerId = event.pointerId,
                        startAccountId = zone.accountId,
                        startX = event.x,
                        startY = event.y,
                        lastX = event.x,
                        lastY = event.y,
                    ),
                ownsPointer = true,
            )
        }
        is WalletDeckGestureEvent.PointerMove -> {
            if (state.mode == WalletDeckGestureMode.IDLE) return idleTransition()
            if (state.pointerId != event.pointerId) return idleTransition()
            val dx = event.x - state.startX
            val dy = event.y - state.startY
            val moved =
                state.copy(
                    offsetX = dx,
                    offsetY = dy,
                    lastX = event.x,
                    lastY = event.y,
                )
            return when (state.mode) {
                WalletDeckGestureMode.IDLE -> idleTransition()
                WalletDeckGestureMode.PRESS -> reducePressMove(state, event, context, dx, dy, moved)
                WalletDeckGestureMode.FAN_PREVIEW -> {
                    if (!context.contains(event.x, event.y)) return idleTransition()
                    val hover = context.accountAtY(event.y) ?: return idleTransition()
                    WalletDeckGestureTransition(
                        state =
                            moved.copy(
                                mode = WalletDeckGestureMode.FAN_PREVIEW,
                                hoverId = hover,
                                offsetX = 0f,
                                offsetY = 0f,
                            ),
                    )
                }
                WalletDeckGestureMode.ROTATE -> {
                    if (!context.contains(event.x, event.y)) return idleTransition()
                    WalletDeckGestureTransition(
                        state = moved.copy(mode = WalletDeckGestureMode.ROTATE, offsetX = dx, offsetY = 0f),
                    )
                }
                WalletDeckGestureMode.EXPAND_ALL ->
                    WalletDeckGestureTransition(
                        state = moved.copy(mode = WalletDeckGestureMode.EXPAND_ALL, offsetX = 0f, offsetY = dy),
                    )
                WalletDeckGestureMode.SCROLLING ->
                    WalletDeckGestureTransition(
                        state = state.copy(lastX = event.x, lastY = event.y),
                    )
            }
        }
        is WalletDeckGestureEvent.PointerUp -> {
            if (state.mode == WalletDeckGestureMode.IDLE) return idleTransition()
            if (state.pointerId != event.pointerId) return idleTransition()
            return when (state.mode) {
                WalletDeckGestureMode.IDLE, WalletDeckGestureMode.PRESS, WalletDeckGestureMode.SCROLLING ->
                    idleTransition()
                WalletDeckGestureMode.FAN_PREVIEW -> {
                    if (!context.contains(event.x, event.y)) return idleTransition()
                    val target = context.accountAtY(event.y) ?: return idleTransition()
                    WalletDeckGestureTransition(
                        state = WalletDeckGestureState(),
                        effects =
                            listOf(
                                WalletDeckGestureEffect.ConfirmSelection(
                                    accountId = target,
                                    source = WalletDeckGestureSource.FAN_PREVIEW,
                                ),
                            ),
                        ownsPointer = false,
                    )
                }
                WalletDeckGestureMode.ROTATE -> {
                    if (!context.contains(event.x, event.y)) return idleTransition()
                    val finalOffset = event.x - state.startX
                    val target = walletDeckRotateTarget(context, finalOffset)
                    WalletDeckGestureTransition(
                        state = WalletDeckGestureState(),
                        effects =
                            if (target == null) {
                                emptyList()
                            } else {
                                listOf(
                                    WalletDeckGestureEffect.ConfirmSelection(
                                        accountId = target,
                                        source = WalletDeckGestureSource.SWIPE_ROTATE,
                                    ),
                                )
                            },
                        ownsPointer = false,
                    )
                }
                WalletDeckGestureMode.EXPAND_ALL ->
                    WalletDeckGestureTransition(
                        state = WalletDeckGestureState(),
                        effects = listOf(WalletDeckGestureEffect.RequestExpandAll),
                        ownsPointer = false,
                    )
            }
        }
        is WalletDeckGestureEvent.PointerCancel -> idleTransition()
        is WalletDeckGestureEvent.LongPress -> {
            if (state.mode != WalletDeckGestureMode.PRESS) return WalletDeckGestureTransition(state = state)
            if (event.pointerId != null && event.pointerId != state.pointerId) {
                return WalletDeckGestureTransition(state = state)
            }
            if (!context.contains(state.lastX, state.lastY)) return idleTransition()
            val withinSlop =
                abs(state.lastX - state.startX) <= context.touchSlop &&
                    abs(state.lastY - state.startY) <= context.touchSlop
            if (!withinSlop) return idleTransition()
            val hover = context.accountAtY(state.lastY) ?: return idleTransition()
            return WalletDeckGestureTransition(
                state =
                    state.copy(
                        mode = WalletDeckGestureMode.FAN_PREVIEW,
                        hoverId = hover,
                        offsetX = 0f,
                        offsetY = 0f,
                    ),
            )
        }
        is WalletDeckGestureEvent.SecondPointerDown -> idleTransition()
    }
}

private fun reducePressMove(
    state: WalletDeckGestureState,
    event: WalletDeckGestureEvent.PointerMove,
    context: WalletDeckGestureContext,
    dx: Float,
    dy: Float,
    moved: WalletDeckGestureState,
): WalletDeckGestureTransition {
    if (!context.contains(event.x, event.y)) return idleTransition()
    val absX = abs(dx)
    val absY = abs(dy)
    if (absX < context.touchSlop && absY < context.touchSlop) {
        return WalletDeckGestureTransition(
            state = state.copy(lastX = event.x, lastY = event.y),
        )
    }
    if (absX > absY && absX >= context.touchSlop) {
        return WalletDeckGestureTransition(
            state = moved.copy(mode = WalletDeckGestureMode.ROTATE, offsetX = dx, offsetY = 0f),
        )
    }
    if (dy < 0f && absY >= context.expandThreshold) {
        return WalletDeckGestureTransition(
            state = moved.copy(mode = WalletDeckGestureMode.EXPAND_ALL, offsetX = 0f, offsetY = dy),
        )
    }
    if (dy > 0f && absY >= context.touchSlop) {
        return WalletDeckGestureTransition(
            state = moved.copy(mode = WalletDeckGestureMode.SCROLLING, offsetX = 0f, offsetY = 0f),
        )
    }
    return WalletDeckGestureTransition(
        state = state.copy(lastX = event.x, lastY = event.y),
    )
}

/**
 * Computes the final settled account for a horizontal rotation from the release offset. Swiping
 * left advances through the visible accounts in stable source order; swiping right goes back;
 * both wrap cyclically and hidden accounts are never targets.
 */
internal fun walletDeckRotateTarget(
    context: WalletDeckGestureContext,
    offsetX: Float,
): AccountId? {
    val ids = context.cycleAccountIds
    if (ids.size <= 1) return null
    if (abs(offsetX) < context.rotateThreshold) return null
    val activeIndex = ids.indexOf(context.activeAccountId).let { if (it < 0) 0 else it }
    val direction = if (offsetX < 0f) 1 else -1
    val stepDistance = context.rotateStepDistance.coerceAtLeast(1f)
    val steps = maxOf(1, (abs(offsetX) / stepDistance).toInt())
    return ids[positiveMod(activeIndex + direction * steps, ids.size)]
}

private fun positiveMod(
    value: Int,
    modulus: Int,
): Int = ((value % modulus) + modulus) % modulus

/** Cycles through visible accounts in stable source order for keyboard and accessibility input. */
internal fun walletDeckCycleSelection(
    visibleAccountIds: List<AccountId>,
    activeAccountId: AccountId?,
    direction: WalletDeckCycleDirection,
): AccountId? {
    if (visibleAccountIds.isEmpty()) return null
    val activeIndex = visibleAccountIds.indexOf(activeAccountId)
    if (activeIndex < 0) return visibleAccountIds.first()
    val delta = if (direction == WalletDeckCycleDirection.NEXT) 1 else -1
    return visibleAccountIds[positiveMod(activeIndex + delta, visibleAccountIds.size)]
}

internal fun walletDeckKeyboardSelection(
    visibleAccountIds: List<AccountId>,
    activeAccountId: AccountId?,
    direction: WalletDeckCycleDirection,
): AccountId? = walletDeckCycleSelection(visibleAccountIds, activeAccountId, direction)

internal fun walletDeckAccessibilitySelection(
    visibleAccountIds: List<AccountId>,
    activeAccountId: AccountId?,
    direction: WalletDeckCycleDirection,
): AccountId? = walletDeckCycleSelection(visibleAccountIds, activeAccountId, direction)

/** Direct tap selection applies only to an exposed inactive header, never the main card body. */
internal fun walletDeckDirectTapSelection(
    layout: WalletDeckLayout,
    yDp: Int,
): AccountId? = walletDeckHeaderSlotAt(layout, yDp)?.item?.account?.accountId

/** Per-gesture confirmation gate: at most one feedback emission per confirmed selection. */
internal class WalletDeckSelectionFeedback(
    private val policy: FeedbackPolicy,
) {
    private var armed: Boolean = false
    private var consumed: Boolean = false

    fun beginGesture() {
        armed = true
        consumed = false
    }

    fun confirm(
        onHaptic: () -> Unit = {},
        onSound: () -> Unit = {},
    ): Boolean {
        if (!armed || consumed) return false
        consumed = true
        return policy.emitConfirmation(onHaptic = onHaptic, onSound = onSound) > 0
    }

    fun endGesture() {
        armed = false
        consumed = false
    }

    fun cancelGesture() {
        armed = false
        consumed = false
    }
}
