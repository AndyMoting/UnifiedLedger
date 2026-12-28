package com.unifiedledger.ui.shell

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import com.unifiedledger.domain.AccountId
import com.unifiedledger.ui.AppearancePreferences
import com.unifiedledger.ui.CardPeelPreference
import com.unifiedledger.ui.FeedbackPolicy
import kotlin.math.abs

/**
 * Product default for an account with no stored peel preference: existing accounts stay visible on
 * upgrade until the user chooses to slide or tap the film back over the balance. Keep this a single
 * constant so the default is trivial to flip.
 */
internal const val DEFAULT_CARD_PEEL_REVEALED: Boolean = true

/** Logical progress at or past which the card counts as revealed (slow-drag settle midpoint). */
internal const val CARD_PEEL_REVEAL_THRESHOLD: Float = 0.5f

/** Progress velocity (progress units per second) that decides a fast fling on release. */
internal const val CARD_PEEL_FLING_VELOCITY_THRESHOLD: Float = 1.5f

/** Finger travel (dp) that maps to a full 0f..1f progress sweep across the card. */
internal const val CARD_PEEL_TRAVEL_DISTANCE_DP: Float = 144f

/** Default travel in raw pixels for pure reducer callers and tests. */
internal const val CARD_PEEL_DEFAULT_TRAVEL_PX: Float = 144f

internal const val CARD_PEEL_TOUCH_SLOP_PX: Float = 12f
internal const val CARD_PEEL_VELOCITY_SAMPLE_MAX_GAP_MILLIS: Long = 250L
internal const val CARD_PEEL_MAX_PROGRESS_VELOCITY: Float = 24f
internal const val CARD_PEEL_MAX_SETTLE_VELOCITY: Float = 2.5f
internal const val CARD_PEEL_SETTLE_STIFFNESS: Double = 26.0
internal const val CARD_PEEL_SETTLE_DAMPING: Double = 1.0
internal const val CARD_PEEL_VISUAL_DAMPING: Float = 0.26f
internal const val CARD_PEEL_CURL_MIN_FRACTION: Float = 0.015f
internal const val CARD_PEEL_CURL_MAX_FRACTION: Float = 0.14f
internal const val CARD_PEEL_SHEEN_MAX_ALPHA: Float = 0.12f
internal const val CARD_PEEL_FILM_TOP_FRACTION: Float = 0.46f

/** Handle label while the balance is covered: dragging left peels the film away. */
internal const val CARD_PEEL_HANDLE_LABEL_REVEAL: String = "滑动揭膜"

/** Handle label while the balance is revealed: dragging right puts the film back. */
internal const val CARD_PEEL_HANDLE_LABEL_COVER: String = "贴回保护膜"

/** Copy shown instead of any balance whenever the global privacy mask overrides the card peel. */
internal const val CARD_PEEL_MASKED_NOTICE: String = "金额已隐藏"

/** Concise retry status shown when a peel terminal change could not be verified in storage. */
internal const val CARD_PEEL_PERSIST_FAILED_MESSAGE: String = "状态未保存，请重试"

/** Retry action label paired with [CARD_PEEL_PERSIST_FAILED_MESSAGE]. */
internal const val CARD_PEEL_PERSIST_RETRY_LABEL: String = "重试"

/** State-machine phases for one card's reversible peel film. */
internal enum class CardPeelPhase {
    Covered,
    Dragging,
    Settling,
    Revealed,
}

/** The only two states that may ever be persisted for a `(ledgerId, accountId)` pair. */
internal enum class CardPeelTerminal {
    Covered,
    Revealed,
}

internal enum class CardPeelDragAxis {
    None,
    Horizontal,
}

/** Rectangle in the coordinate space of whichever pointer stream drives the peel handle. */
internal data class CardPeelRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    fun contains(
        x: Float,
        y: Float,
    ): Boolean = x >= left && x < right && y >= top && y < bottom
}

/**
 * Inputs a peel reducer needs that are not part of the persisted/visual state: handle bounds,
 * drag mapping, thresholds and the two global overrides (privacy mask wins over everything).
 */
internal data class CardPeelContext(
    val handleBounds: CardPeelRect? = null,
    val travelPx: Float = CARD_PEEL_DEFAULT_TRAVEL_PX,
    val touchSlopPx: Float = CARD_PEEL_TOUCH_SLOP_PX,
    val revealThreshold: Float = CARD_PEEL_REVEAL_THRESHOLD,
    val flingVelocityThreshold: Float = CARD_PEEL_FLING_VELOCITY_THRESHOLD,
    val globalMasked: Boolean = false,
    val reducedMotion: Boolean = false,
) {
    fun isInsideHandle(
        x: Float,
        y: Float,
    ): Boolean = handleBounds?.contains(x, y) ?: false
}

internal data class CardPeelState(
    val phase: CardPeelPhase = if (DEFAULT_CARD_PEEL_REVEALED) CardPeelPhase.Revealed else CardPeelPhase.Covered,
    val progress: Float = if (DEFAULT_CARD_PEEL_REVEALED) 1f else 0f,
    val committed: CardPeelTerminal = if (DEFAULT_CARD_PEEL_REVEALED) CardPeelTerminal.Revealed else CardPeelTerminal.Covered,
    val settleTarget: CardPeelTerminal? = null,
    val pointerId: Long? = null,
    val dragStartX: Float = 0f,
    val dragStartY: Float = 0f,
    val dragStartProgress: Float = 0f,
    val dragStartTimeMillis: Long = 0L,
    val lastX: Float = 0f,
    val lastY: Float = 0f,
    val lastTimeMillis: Long? = null,
    val velocity: Float = 0f,
    val dragAxis: CardPeelDragAxis = CardPeelDragAxis.None,
) {
    val isActive: Boolean get() = phase == CardPeelPhase.Dragging || phase == CardPeelPhase.Settling

    val isSettling: Boolean get() = phase == CardPeelPhase.Settling
}

internal sealed interface CardPeelEvent {
    data class PointerDown(
        val pointerId: Long,
        val x: Float,
        val y: Float,
        val timeMillis: Long = 0L,
    ) : CardPeelEvent

    data class PointerMove(
        val pointerId: Long,
        val x: Float,
        val y: Float,
        val timeMillis: Long = 0L,
    ) : CardPeelEvent

    data class PointerUp(
        val pointerId: Long,
        val x: Float,
        val y: Float,
        val timeMillis: Long = 0L,
    ) : CardPeelEvent

    data object PointerCancel : CardPeelEvent

    /** Leaves the card/page, switches the selected account or goes to background. */
    data object Abort : CardPeelEvent

    /** Advances an in-flight settling spring by [dtSeconds]. */
    data class Tick(
        val dtSeconds: Double,
    ) : CardPeelEvent

    /** One-tap toggle from the handle button, accessibility activation or keyboard. */
    data object Toggle : CardPeelEvent

    data class GlobalMaskChanged(
        val masked: Boolean,
    ) : CardPeelEvent

    data class ReducedMotionChanged(
        val reduced: Boolean,
    ) : CardPeelEvent
}

internal sealed interface CardPeelEffect {
    /** Only a committed terminal state may be written to the (ledger, account) preference key. */
    data class PersistTerminal(
        val terminal: CardPeelTerminal,
    ) : CardPeelEffect

    /** At most one optional confirmation per completed state change, never mid-drag. */
    data class EmitCompletionFeedback(
        val terminal: CardPeelTerminal,
    ) : CardPeelEffect
}

internal data class CardPeelTransition(
    val state: CardPeelState,
    val effects: List<CardPeelEffect> = emptyList(),
    val ownsPointer: Boolean = false,
)

internal fun CardPeelTerminal.opposite(): CardPeelTerminal =
    when (this) {
        CardPeelTerminal.Covered -> CardPeelTerminal.Revealed
        CardPeelTerminal.Revealed -> CardPeelTerminal.Covered
    }

internal fun cardPeelTerminalPhase(terminal: CardPeelTerminal): CardPeelPhase =
    when (terminal) {
        CardPeelTerminal.Covered -> CardPeelPhase.Covered
        CardPeelTerminal.Revealed -> CardPeelPhase.Revealed
    }

internal fun cardPeelTerminalProgress(terminal: CardPeelTerminal): Float =
    when (terminal) {
        CardPeelTerminal.Covered -> 0f
        CardPeelTerminal.Revealed -> 1f
    }

/**
 * Resolves a decoded stored preference fail closed: only a truly missing key uses the product
 * default; a corrupted/invalid stored token ALWAYS restores as Covered so a previously covered
 * balance can never become visible through storage corruption.
 */
internal fun cardPeelResolvedTerminal(preference: CardPeelPreference): CardPeelTerminal =
    when (preference) {
        is CardPeelPreference.Valid -> if (preference.revealed) CardPeelTerminal.Revealed else CardPeelTerminal.Covered
        CardPeelPreference.Corrupted -> CardPeelTerminal.Covered
        CardPeelPreference.Missing -> if (DEFAULT_CARD_PEEL_REVEALED) CardPeelTerminal.Revealed else CardPeelTerminal.Covered
    }

internal fun cardPeelResolvedTerminal(revealed: Boolean?): CardPeelTerminal =
    cardPeelResolvedTerminal(
        when (revealed) {
            null -> CardPeelPreference.Missing
            true -> CardPeelPreference.Valid(true)
            false -> CardPeelPreference.Valid(false)
        },
    )

internal fun cardPeelTerminalState(terminal: CardPeelTerminal): CardPeelState =
    CardPeelState(
        phase = cardPeelTerminalPhase(terminal),
        progress = cardPeelTerminalProgress(terminal),
        committed = terminal,
    )

/** Fresh state for a decoded stored preference. */
internal fun initialCardPeelState(preference: CardPeelPreference = CardPeelPreference.Missing): CardPeelState = cardPeelTerminalState(cardPeelResolvedTerminal(preference))

/** Convenience overload for reducer callers (`null` means no stored choice yet). */
internal fun initialCardPeelState(revealed: Boolean?): CardPeelState = cardPeelTerminalState(cardPeelResolvedTerminal(revealed))

internal fun cardPeelRevertToCommitted(state: CardPeelState): CardPeelState {
    val terminal = state.committed
    val alreadyAtRest =
        state.phase == cardPeelTerminalPhase(terminal) &&
            state.progress == cardPeelTerminalProgress(terminal) &&
            state.settleTarget == null &&
            state.pointerId == null &&
            state.dragAxis == CardPeelDragAxis.None &&
            state.velocity == 0f
    return if (alreadyAtRest) state else cardPeelTerminalState(terminal)
}

/**
 * Pure peel-film reducer.
 *
 * Only a pointer down inside the handle starts a drag; outside-handle and vertical drags are never
 * claimed so the wallet deck and page scroll keep exclusive ownership. Horizontal handle drags
 * map left to reveal (`progress` increases) and right to cover (`progress` decreases). Release
 * settles by the midpoint threshold unless a fling velocity decides the direction. Pointer cancel,
 * card switch, background and global privacy all revert immediately to the last committed terminal
 * state with zero effects. Only a completed state change emits one persist + one optional
 * confirmation feedback effect.
 */
internal fun cardPeelReduce(
    state: CardPeelState,
    event: CardPeelEvent,
    context: CardPeelContext = CardPeelContext(),
): CardPeelTransition {
    if (event is CardPeelEvent.GlobalMaskChanged) {
        return CardPeelTransition(
            state = if (event.masked) cardPeelRevertToCommitted(state) else state,
            ownsPointer = false,
        )
    }
    if (context.globalMasked) {
        return CardPeelTransition(state = cardPeelRevertToCommitted(state), ownsPointer = false)
    }
    return when (event) {
        is CardPeelEvent.PointerDown -> reducePeelPointerDown(state, event, context)
        is CardPeelEvent.PointerMove -> reducePeelPointerMove(state, event, context)
        is CardPeelEvent.PointerUp -> reducePeelPointerUp(state, event, context)
        CardPeelEvent.PointerCancel, CardPeelEvent.Abort ->
            CardPeelTransition(state = cardPeelRevertToCommitted(state), ownsPointer = false)
        is CardPeelEvent.Tick -> reducePeelTick(state, event, context)
        CardPeelEvent.Toggle -> reducePeelToggle(state, context)
        is CardPeelEvent.GlobalMaskChanged -> CardPeelTransition(state = state)
        is CardPeelEvent.ReducedMotionChanged ->
            if (event.reduced && state.phase == CardPeelPhase.Settling) {
                reducePeelReducedMotionSnap(state, context)
            } else {
                CardPeelTransition(state = state)
            }
    }
}

private fun reducePeelPointerDown(
    state: CardPeelState,
    event: CardPeelEvent.PointerDown,
    context: CardPeelContext,
): CardPeelTransition {
    if (!context.isInsideHandle(event.x, event.y)) {
        return CardPeelTransition(state = state, ownsPointer = false)
    }
    if (state.phase == CardPeelPhase.Dragging) {
        if (state.pointerId == event.pointerId) {
            return CardPeelTransition(state = state, ownsPointer = true)
        }
        return CardPeelTransition(state = cardPeelRevertToCommitted(state), ownsPointer = false)
    }
    val startProgress =
        if (state.phase == CardPeelPhase.Settling) {
            state.progress.coerceIn(0f, 1f)
        } else {
            cardPeelTerminalProgress(state.committed)
        }
    val next =
        state.copy(
            phase = CardPeelPhase.Dragging,
            progress = startProgress,
            settleTarget = null,
            pointerId = event.pointerId,
            dragStartX = event.x,
            dragStartY = event.y,
            dragStartProgress = startProgress,
            dragStartTimeMillis = event.timeMillis,
            lastX = event.x,
            lastY = event.y,
            lastTimeMillis = event.timeMillis,
            velocity = 0f,
            dragAxis = CardPeelDragAxis.None,
        )
    return CardPeelTransition(state = next, ownsPointer = true)
}

private fun reducePeelPointerMove(
    state: CardPeelState,
    event: CardPeelEvent.PointerMove,
    context: CardPeelContext,
): CardPeelTransition {
    if (state.phase != CardPeelPhase.Dragging || state.pointerId != event.pointerId) {
        return CardPeelTransition(state = state, ownsPointer = false)
    }
    val dx = event.x - state.dragStartX
    val dy = event.y - state.dragStartY
    val absDx = abs(dx)
    val absDy = abs(dy)
    if (state.dragAxis == CardPeelDragAxis.None) {
        if (absDx < context.touchSlopPx && absDy < context.touchSlopPx) {
            return CardPeelTransition(
                state = state.copy(lastX = event.x, lastY = event.y, lastTimeMillis = event.timeMillis),
                ownsPointer = true,
            )
        }
        if (absDy > absDx) {
            // Vertical movement is never a peel: hand the pointer back so page scrolling owns it.
            return CardPeelTransition(state = cardPeelRevertToCommitted(state), ownsPointer = false)
        }
    }
    val travel = context.travelPx.coerceAtLeast(1f)
    val progress = peelProgressFor(state.dragStartProgress, dx, travel)
    val velocity = peelMoveVelocity(state, event.x, event.timeMillis, travel)
    val next =
        state.copy(
            phase = CardPeelPhase.Dragging,
            progress = progress,
            velocity = velocity,
            dragAxis = CardPeelDragAxis.Horizontal,
            lastX = event.x,
            lastY = event.y,
            lastTimeMillis = event.timeMillis,
        )
    return CardPeelTransition(state = next, ownsPointer = true)
}

private fun reducePeelPointerUp(
    state: CardPeelState,
    event: CardPeelEvent.PointerUp,
    context: CardPeelContext,
): CardPeelTransition {
    if (state.phase != CardPeelPhase.Dragging || state.pointerId != event.pointerId) {
        return CardPeelTransition(state = state, ownsPointer = false)
    }
    val dx = event.x - state.dragStartX
    val dy = event.y - state.dragStartY
    val absDx = abs(dx)
    val absDy = abs(dy)
    if (state.dragAxis == CardPeelDragAxis.None) {
        if (absDx < context.touchSlopPx && absDy < context.touchSlopPx) {
            val target = state.committed.opposite()
            return finalizePeelTerminal(state, target, context)
        }
        if (absDy > absDx) {
            return CardPeelTransition(state = cardPeelRevertToCommitted(state), ownsPointer = false)
        }
    }
    val travel = context.travelPx.coerceAtLeast(1f)
    val progress = peelProgressFor(state.dragStartProgress, dx, travel)
    val releaseVelocity = peelReleaseVelocity(state, event, progress, travel)
    val dragged =
        state.copy(
            progress = progress,
            velocity = releaseVelocity,
            dragAxis = CardPeelDragAxis.Horizontal,
            lastX = event.x,
            lastY = event.y,
            lastTimeMillis = event.timeMillis,
        )
    return settlePeelRelease(dragged, context)
}

private fun settlePeelRelease(
    state: CardPeelState,
    context: CardPeelContext,
): CardPeelTransition {
    val threshold = context.revealThreshold.coerceIn(0f, 1f)
    val flingThreshold = context.flingVelocityThreshold.coerceAtLeast(0f)
    val velocity = state.velocity
    val fling = abs(velocity) >= flingThreshold && velocity != 0f
    val target =
        when {
            fling && velocity > 0f -> CardPeelTerminal.Revealed
            fling && velocity < 0f -> CardPeelTerminal.Covered
            state.progress >= threshold -> CardPeelTerminal.Revealed
            else -> CardPeelTerminal.Covered
        }
    val targetProgress = cardPeelTerminalProgress(target)
    val currentProgress = state.progress.coerceIn(0f, 1f)
    if (context.reducedMotion || currentProgress == targetProgress) {
        return finalizePeelTerminal(state, target, context)
    }
    val settleVelocity = velocity.coerceIn(-CARD_PEEL_MAX_SETTLE_VELOCITY, CARD_PEEL_MAX_SETTLE_VELOCITY)
    val next =
        state.copy(
            phase = CardPeelPhase.Settling,
            progress = currentProgress,
            settleTarget = target,
            pointerId = null,
            dragAxis = CardPeelDragAxis.None,
            velocity = settleVelocity,
        )
    return CardPeelTransition(state = next, ownsPointer = false)
}

private fun reducePeelTick(
    state: CardPeelState,
    event: CardPeelEvent.Tick,
    context: CardPeelContext,
): CardPeelTransition {
    if (state.phase != CardPeelPhase.Settling) return CardPeelTransition(state = state)
    val target = state.settleTarget ?: return CardPeelTransition(state = cardPeelRevertToCommitted(state))
    if (context.reducedMotion) return finalizePeelTerminal(state, target, context)
    val spring = QuietGlassSpring(CARD_PEEL_SETTLE_STIFFNESS, CARD_PEEL_SETTLE_DAMPING)
    spring.value = state.progress.coerceIn(0f, 1f).toDouble()
    spring.velocity = state.velocity.toDouble()
    spring.target = cardPeelTerminalProgress(target).toDouble()
    spring.step(event.dtSeconds)
    if (spring.isSettled() || !spring.value.isFinite() || !spring.velocity.isFinite()) {
        return finalizePeelTerminal(state, target, context)
    }
    val nextProgress = spring.value.toFloat().coerceIn(0f, 1f)
    val nextVelocity = spring.velocity.toFloat().takeIf { it.isFinite() } ?: 0f
    return CardPeelTransition(
        state = state.copy(progress = nextProgress, velocity = nextVelocity),
        ownsPointer = false,
    )
}

private fun reducePeelReducedMotionSnap(
    state: CardPeelState,
    context: CardPeelContext,
): CardPeelTransition {
    val target = state.settleTarget ?: return CardPeelTransition(state = cardPeelRevertToCommitted(state))
    return finalizePeelTerminal(state, target, context)
}

private fun reducePeelToggle(
    state: CardPeelState,
    context: CardPeelContext,
): CardPeelTransition {
    val base =
        when (state.phase) {
            CardPeelPhase.Dragging -> return finalizePeelTerminal(cardPeelRevertToCommitted(state), state.committed.opposite(), context)
            CardPeelPhase.Settling -> state.settleTarget ?: state.committed
            CardPeelPhase.Covered, CardPeelPhase.Revealed -> state.committed
        }
    return finalizePeelTerminal(state, base.opposite(), context)
}

private fun finalizePeelTerminal(
    state: CardPeelState,
    target: CardPeelTerminal,
    context: CardPeelContext,
): CardPeelTransition {
    val changed = target != state.committed
    val next = cardPeelTerminalState(target)
    val effects =
        buildList {
            if (changed) {
                add(CardPeelEffect.PersistTerminal(target))
                if (!context.globalMasked) add(CardPeelEffect.EmitCompletionFeedback(target))
            }
        }
    return CardPeelTransition(state = next, effects = effects, ownsPointer = false)
}

private fun peelProgressFor(
    startProgress: Float,
    dx: Float,
    travelPx: Float,
): Float = (startProgress - dx / travelPx).coerceIn(0f, 1f)

private fun peelMoveVelocity(
    state: CardPeelState,
    x: Float,
    timeMillis: Long,
    travelPx: Float,
): Float {
    val lastTime = state.lastTimeMillis ?: return 0f
    val dtMillis = timeMillis - lastTime
    if (dtMillis <= 0L) return state.velocity
    if (dtMillis > CARD_PEEL_VELOCITY_SAMPLE_MAX_GAP_MILLIS) return 0f
    val deltaProgress = -(x - state.lastX) / travelPx
    val sample = deltaProgress / (dtMillis / 1000f)
    if (!sample.isFinite()) return 0f
    return sample.coerceIn(-CARD_PEEL_MAX_PROGRESS_VELOCITY, CARD_PEEL_MAX_PROGRESS_VELOCITY)
}

private fun peelReleaseVelocity(
    state: CardPeelState,
    event: CardPeelEvent.PointerUp,
    progress: Float,
    travelPx: Float,
): Float {
    if (state.dragAxis == CardPeelDragAxis.None) {
        val totalDt = event.timeMillis - state.dragStartTimeMillis
        if (totalDt <= 0L || totalDt > CARD_PEEL_VELOCITY_SAMPLE_MAX_GAP_MILLIS) return 0f
        val sample = (progress - state.dragStartProgress) / (totalDt / 1000f)
        return if (sample.isFinite()) sample.coerceIn(-CARD_PEEL_MAX_PROGRESS_VELOCITY, CARD_PEEL_MAX_PROGRESS_VELOCITY) else 0f
    }
    val lastTime = state.lastTimeMillis ?: return 0f
    val dtMillis = event.timeMillis - lastTime
    if (dtMillis > CARD_PEEL_VELOCITY_SAMPLE_MAX_GAP_MILLIS) return 0f
    if (dtMillis > 0L && event.x != state.lastX) {
        val sample = (-(event.x - state.lastX) / travelPx) / (dtMillis / 1000f)
        if (sample.isFinite() && abs(sample) > abs(state.velocity)) {
            return sample.coerceIn(-CARD_PEEL_MAX_PROGRESS_VELOCITY, CARD_PEEL_MAX_PROGRESS_VELOCITY)
        }
    }
    return state.velocity
}

/** Generous flutter-free damping for the rendered film edge; logical [progress] stays linear. */
internal fun cardPeelVisualProgress(progress: Float): Float {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0f || p >= 1f) return p
    return (p / (1f + CARD_PEEL_VISUAL_DAMPING * (1f - p))).coerceIn(0f, 1f)
}

/** Bounded 2D film geometry: the curl and sheen stay strictly inside the card rounded rectangle. */
internal data class CardPeelFilmGeometry(
    val edgeFraction: Float,
    val curlWidthFraction: Float,
    val curlBowFraction: Float,
    val sheenAlpha: Float,
)

internal fun cardPeelFilmGeometry(
    visualProgress: Float,
    velocity: Float,
): CardPeelFilmGeometry {
    val visual = visualProgress.coerceIn(0f, 1f)
    val edge = (1f - visual).coerceIn(0f, 1f)
    val speed = abs(velocity).takeIf { it.isFinite() } ?: 0f
    val speedFraction = (speed / (CARD_PEEL_FLING_VELOCITY_THRESHOLD + speed)).coerceIn(0f, 1f)
    val peelActive = visual > 0f && visual < 1f
    val rawCurl = if (peelActive) CARD_PEEL_CURL_MIN_FRACTION + CARD_PEEL_CURL_MAX_FRACTION * speedFraction else 0f
    val curl = minOf(rawCurl, CARD_PEEL_CURL_MAX_FRACTION, edge).coerceAtLeast(0f)
    val bow = (velocity / (CARD_PEEL_FLING_VELOCITY_THRESHOLD * 2f)).takeIf { it.isFinite() }?.coerceIn(-1f, 1f) ?: 0f
    val sheen =
        if (peelActive) {
            (CARD_PEEL_SHEEN_MAX_ALPHA * (0.35f + 0.65f * visual * (1f - visual) * 4f)).coerceIn(0f, CARD_PEEL_SHEEN_MAX_ALPHA)
        } else {
            0f
        }
    return CardPeelFilmGeometry(
        edgeFraction = edge,
        curlWidthFraction = curl,
        curlBowFraction = bow,
        sheenAlpha = sheen,
    )
}

/**
 * Display projection combining the peel state with the global privacy mask. The global mask always
 * wins: effective progress drops to zero, the balance text is never readable, the semantics tree
 * only sees [CARD_PEEL_MASKED_NOTICE], and recent activity is masked.
 */
internal data class CardPeelPresentation(
    val phase: CardPeelPhase,
    val progress: Float,
    val visualProgress: Float,
    val globallyMasked: Boolean,
    val amountsHidden: Boolean,
    val showsBalanceText: Boolean,
    val revealsBalanceSemantics: Boolean,
    val masksRecentActivity: Boolean,
    val showFilm: Boolean,
    val edgeFraction: Float,
    val curlWidthFraction: Float,
    val curlBowFraction: Float,
    val sheenAlpha: Float,
    val handleLabel: String,
    val maskedNotice: String?,
)

internal fun cardPeelPresentation(
    state: CardPeelState,
    globalMasked: Boolean,
): CardPeelPresentation {
    val progress = state.progress.coerceIn(0f, 1f)
    val effectiveProgress = if (globalMasked) 0f else progress
    val visualProgress = if (globalMasked) 0f else cardPeelVisualProgress(progress)
    val amountsHidden = globalMasked || progress < CARD_PEEL_REVEAL_THRESHOLD
    val geometry = cardPeelFilmGeometry(visualProgress = visualProgress, velocity = if (globalMasked) 0f else state.velocity)
    val handleLabel =
        if (!amountsHidden) CARD_PEEL_HANDLE_LABEL_COVER else CARD_PEEL_HANDLE_LABEL_REVEAL
    return CardPeelPresentation(
        phase = state.phase,
        progress = effectiveProgress,
        visualProgress = visualProgress,
        globallyMasked = globalMasked,
        amountsHidden = amountsHidden,
        showsBalanceText = !globalMasked && progress > 0f,
        revealsBalanceSemantics = !amountsHidden,
        masksRecentActivity = amountsHidden,
        showFilm = !globalMasked && progress < 1f,
        edgeFraction = geometry.edgeFraction,
        curlWidthFraction = geometry.curlWidthFraction,
        curlBowFraction = geometry.curlBowFraction,
        sheenAlpha = geometry.sheenAlpha,
        handleLabel = handleLabel,
        maskedNotice = if (globalMasked) CARD_PEEL_MASKED_NOTICE else null,
    )
}

internal fun storedCardPeelPreference(
    preferences: AppearancePreferences,
    ledgerId: String,
    accountId: AccountId?,
): CardPeelPreference {
    if (ledgerId.isBlank() || accountId == null || accountId.value.isBlank()) return CardPeelPreference.Missing
    return preferences.cardPeelPreference(ledgerId, accountId.value)
}

/** Routes one completion confirmation through the shared T23 policy; masked cards stay silent. */
internal fun emitCardPeelFeedback(
    policy: FeedbackPolicy,
    context: CardPeelContext,
    onHaptic: () -> Unit = {},
    onSound: () -> Unit = {},
): Int {
    if (context.globalMasked) return 0
    return policy.emitConfirmation(onHaptic = onHaptic, onSound = onSound)
}

/**
 * Compose state holder for one active account's peel film. It restores only the persisted terminal
 * state for `(ledgerId, accountId)`, persists only completed terminal changes, aborts cleanly when
 * the account/ledger changes, and emits at most one feedback per completed state change.
 *
 * Persistence failure contract (verified-write boolean from [AppearancePreferences.setCardPeelRevealed]):
 * - Success feedback is suppressed on failure; [persistenceFailure] is set and
 *   [persistenceMessage] carries a concise Chinese retry status.
 * - A failed Cover attempt still keeps the UI Covered in memory (`phase`/`committed` Covered,
 *   progress 0) so the balance never becomes visible, even though storage was not updated.
 * - A failed Reveal attempt never commits or displays Revealed: the UI stays on the previous
 *   committed terminal (privacy safe) until [retryPersistence] verifies the write.
 * - [retryPersistence] retries only the failed verified write; success clears the status and, for
 *   a suppressed Reveal, commits Revealed and emits one confirmation.
 */
internal class CardPeelController(
    private val preferences: AppearancePreferences,
    ledgerId: String = "",
    accountId: AccountId? = null,
    globalMasked: Boolean = false,
    reducedMotion: Boolean = false,
    feedbackPolicy: FeedbackPolicy = FeedbackPolicy(),
    onHaptic: () -> Unit = {},
    onSound: () -> Unit = {},
    isHostActive: () -> Boolean = { true },
) {
    var ledgerId: String = ledgerId
        private set
    var accountId: AccountId? = accountId
        private set
    var state: CardPeelState by mutableStateOf(
        initialCardPeelState(storedCardPeelPreference(preferences, ledgerId, accountId)),
    )
        private set

    /** Terminal whose verified storage write failed; `null` when storage matches the UI terminal. */
    var persistenceFailure: CardPeelTerminal? by mutableStateOf(null)
        private set
    var globalMasked: Boolean = globalMasked
        private set
    var reducedMotion: Boolean = reducedMotion
        private set
    var handleBounds: CardPeelRect? = null
    var travelPx: Float = CARD_PEEL_DEFAULT_TRAVEL_PX
    var touchSlopPx: Float = CARD_PEEL_TOUCH_SLOP_PX
    private var feedbackPolicy: FeedbackPolicy = feedbackPolicy
    private var onHaptic: () -> Unit = onHaptic
    private var onSound: () -> Unit = onSound

    /**
     * Live host-active guard read right before settling frames advance and right before terminal
     * commits, persistence or feedback. [CardPeelHostLifecycle] installs a guard reading live
     * window focus and foreground state so a race with recomposition can never commit in the
     * background.
     */
    var isHostActive: () -> Boolean = isHostActive

    /**
     * Monotonic count of synchronous host focus/foreground losses. A settling animation records
     * the generation it started in, so a lose -> regain bounce coalesced between frames can never
     * advance or commit the old settling peel.
     */
    var focusLossGeneration: Long = 0L
        private set
    private var settleFocusGeneration: Long = 0L

    /** Concise Chinese failure/retry status, or `null` when no persistence retry is pending. */
    val persistenceMessage: String?
        get() = if (persistenceFailure != null) CARD_PEEL_PERSIST_FAILED_MESSAGE else null

    fun updateEnvironment(
        globalMasked: Boolean,
        reducedMotion: Boolean,
    ) {
        this.globalMasked = globalMasked
        this.reducedMotion = reducedMotion
    }

    fun updateFeedback(
        policy: FeedbackPolicy,
        onHaptic: () -> Unit,
        onSound: () -> Unit,
    ) {
        feedbackPolicy = policy
        this.onHaptic = onHaptic
        this.onSound = onSound
    }

    fun context(): CardPeelContext =
        CardPeelContext(
            handleBounds = handleBounds,
            travelPx = travelPx,
            touchSlopPx = touchSlopPx,
            globalMasked = globalMasked,
            reducedMotion = reducedMotion,
        )

    fun dispatch(event: CardPeelEvent): CardPeelTransition {
        val previous = state
        if (!isHostActive()) {
            val aborted = cardPeelRevertToCommitted(previous)
            state = aborted
            return CardPeelTransition(state = aborted, ownsPointer = false)
        }
        val transition = cardPeelReduce(state = previous, event = event, context = context())
        val persist = transition.effects.filterIsInstance<CardPeelEffect.PersistTerminal>().firstOrNull()
        if (persist != null && !isHostActive()) {
            val aborted = cardPeelRevertToCommitted(previous)
            state = aborted
            return CardPeelTransition(state = aborted, ownsPointer = false)
        }
        if (persist == null) {
            applyState(transition.state)
            applyFeedbackEffects(transition.effects)
            return transition
        }
        if (persistTerminal(persist.terminal)) {
            persistenceFailure = null
            applyState(transition.state)
            applyFeedbackEffects(transition.effects)
            return transition
        }
        persistenceFailure = persist.terminal
        val safeState =
            when (persist.terminal) {
                // Covering failed to persist: keep the UI safely covered in memory.
                CardPeelTerminal.Covered -> transition.state
                // Revealing failed to persist: never commit/celebrate Revealed.
                CardPeelTerminal.Revealed -> cardPeelTerminalState(previous.committed)
            }
        state = safeState
        return CardPeelTransition(state = safeState, effects = emptyList(), ownsPointer = transition.ownsPointer)
    }

    fun advance(dtSeconds: Double): CardPeelTransition {
        if (!isHostActive()) return abort()
        if (state.phase == CardPeelPhase.Settling && focusLossGeneration != settleFocusGeneration) {
            return abort()
        }
        return dispatch(CardPeelEvent.Tick(dtSeconds))
    }

    fun toggle(): CardPeelTransition = dispatch(CardPeelEvent.Toggle)

    fun abort(): CardPeelTransition = dispatch(CardPeelEvent.Abort)

    /** Synchronous host foreground/focus callback: losing the host cancels any in-flight peel at once. */
    fun onForegroundChanged(active: Boolean): CardPeelTransition =
        if (active) {
            CardPeelTransition(state = state)
        } else {
            focusLossGeneration += 1
            abort()
        }

    /** Cancels an in-flight drag or settling animation without committing, persisting or feedback. */
    fun cancelSettling(): CardPeelTransition = abort()

    /**
     * Retries the last failed verified storage write. Returns true when nothing is pending or the
     * retry write is verified. A failed Reveal commits Revealed (with one confirmation) only after
     * storage verifies; a failed Cover already stayed Covered in memory and only clears the status.
     */
    fun retryPersistence(): Boolean {
        val target = persistenceFailure ?: return true
        if (!isHostActive()) return false
        if (!persistTerminal(target)) return false
        persistenceFailure = null
        when {
            target == CardPeelTerminal.Revealed && state.committed != CardPeelTerminal.Revealed -> {
                state = cardPeelTerminalState(CardPeelTerminal.Revealed)
                if (isHostActive()) {
                    emitCardPeelFeedback(
                        policy = feedbackPolicy,
                        context = context(),
                        onHaptic = onHaptic,
                        onSound = onSound,
                    )
                }
            }
            target == CardPeelTerminal.Covered && state.committed != CardPeelTerminal.Covered -> {
                state = cardPeelTerminalState(CardPeelTerminal.Covered)
            }
        }
        return true
    }

    /** Applies mask/reduced-motion changes that arrived without a pointer event. */
    fun refreshEnvironment(): CardPeelTransition {
        val event =
            when {
                globalMasked -> CardPeelEvent.GlobalMaskChanged(true)
                reducedMotion && state.phase == CardPeelPhase.Settling -> CardPeelEvent.ReducedMotionChanged(true)
                else -> return CardPeelTransition(state = state)
            }
        return dispatch(event)
    }

    /**
     * Rebinds to another ledger/account pair. Any in-flight drag or settling animation is dropped
     * and the new account restores only its own stored terminal state (or the product default).
     */
    fun bind(
        ledgerId: String,
        accountId: AccountId?,
        globalMasked: Boolean = this.globalMasked,
        reducedMotion: Boolean = this.reducedMotion,
    ): CardPeelTransition {
        this.globalMasked = globalMasked
        this.reducedMotion = reducedMotion
        if (ledgerId == this.ledgerId && accountId == this.accountId) {
            return refreshEnvironment()
        }
        this.ledgerId = ledgerId
        this.accountId = accountId
        persistenceFailure = null
        val next = initialCardPeelState(storedCardPeelPreference(preferences, ledgerId, accountId))
        state = next
        return CardPeelTransition(state = next, ownsPointer = false)
    }

    private fun applyFeedbackEffects(effects: List<CardPeelEffect>) {
        if (!isHostActive()) return
        effects.forEach { effect ->
            if (effect is CardPeelEffect.EmitCompletionFeedback) {
                emitCardPeelFeedback(
                    policy = feedbackPolicy,
                    context = context(),
                    onHaptic = onHaptic,
                    onSound = onSound,
                )
            }
        }
    }

    /** Records the focus-loss generation a newly started settling animation belongs to. */
    private fun applyState(next: CardPeelState) {
        if (next.phase == CardPeelPhase.Settling && state.phase != CardPeelPhase.Settling) {
            settleFocusGeneration = focusLossGeneration
        }
        state = next
    }

    private fun persistTerminal(terminal: CardPeelTerminal): Boolean {
        val currentLedger = ledgerId
        val currentAccount = accountId
        if (currentLedger.isBlank() || currentAccount == null || currentAccount.value.isBlank()) return false
        return preferences.setCardPeelRevealed(
            ledgerId = currentLedger,
            accountId = currentAccount.value,
            revealed = terminal == CardPeelTerminal.Revealed,
        )
    }
}

/**
 * Pointer stream for the peel handle. Only downs inside the handle are claimed; horizontal drags
 * consume their moves so neither the deck nor page scroll reacts, while vertical drags hand
 * ownership straight back. A tap without horizontal movement toggles in the reducer. Consumed or
 * cancelled events (including parent scroll takeover and coroutine/disposal cancellation) always
 * dispatch [CardPeelEvent.PointerCancel] and never become a committing release.
 */
@Composable
internal fun rememberCardPeelHandleModifier(controller: CardPeelController): Modifier =
    Modifier.pointerInput(controller) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
            val pointerId = down.id.hashCode().toLong()
            if (down.isConsumed) {
                controller.dispatch(CardPeelEvent.PointerCancel)
                return@awaitEachGesture
            }
            val downTransition =
                controller.dispatch(
                    CardPeelEvent.PointerDown(
                        pointerId = pointerId,
                        x = down.position.x,
                        y = down.position.y,
                        timeMillis = down.uptimeMillis,
                    ),
                )
            if (!downTransition.ownsPointer) return@awaitEachGesture
            var dragActive = true

            fun cancelDrag() {
                dragActive = false
                controller.dispatch(CardPeelEvent.PointerCancel)
            }
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null) {
                        cancelDrag()
                        return@awaitEachGesture
                    }
                    if (event.isPlatformCancelEvent()) {
                        cancelDrag()
                        return@awaitEachGesture
                    }
                    if (change.isConsumed) {
                        cancelDrag()
                        return@awaitEachGesture
                    }
                    if (!change.pressed) {
                        if (event.type != PointerEventType.Release) {
                            cancelDrag()
                            return@awaitEachGesture
                        }
                        dragActive = false
                        change.consume()
                        controller.dispatch(
                            CardPeelEvent.PointerUp(
                                pointerId = pointerId,
                                x = change.position.x,
                                y = change.position.y,
                                timeMillis = change.uptimeMillis,
                            ),
                        )
                        return@awaitEachGesture
                    }
                    if (event.type == PointerEventType.Exit || event.type == PointerEventType.Unknown) {
                        cancelDrag()
                        return@awaitEachGesture
                    }
                    if (event.changes.count { it.pressed } > 1) {
                        event.changes.forEach { it.consume() }
                        cancelDrag()
                        return@awaitEachGesture
                    }
                    val moveTransition =
                        controller.dispatch(
                            CardPeelEvent.PointerMove(
                                pointerId = pointerId,
                                x = change.position.x,
                                y = change.position.y,
                                timeMillis = change.uptimeMillis,
                            ),
                        )
                    val nextState = moveTransition.state
                    if (nextState.phase != CardPeelPhase.Dragging || nextState.pointerId != pointerId) {
                        dragActive = false
                        return@awaitEachGesture
                    }
                    if (nextState.dragAxis == CardPeelDragAxis.Horizontal) change.consume()
                }
            } finally {
                if (dragActive) controller.dispatch(CardPeelEvent.PointerCancel)
            }
        }
    }
