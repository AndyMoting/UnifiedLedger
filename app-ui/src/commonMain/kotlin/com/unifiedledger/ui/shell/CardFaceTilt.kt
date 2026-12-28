package com.unifiedledger.ui.shell

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.sqrt

/** Normalised bounded card tilt. Both axes are always clamped to [-1, 1]. */
@Immutable
data class CardTilt(
    val x: Float = 0f,
    val y: Float = 0f,
) {
    val isNeutral: Boolean get() = x == 0f && y == 0f

    fun bounded(): CardTilt = CardTilt(clampCardTiltAxis(x), clampCardTiltAxis(y))

    companion object {
        val Neutral: CardTilt = CardTilt(0f, 0f)

        fun of(
            x: Float,
            y: Float,
        ): CardTilt = CardTilt(clampCardTiltAxis(x), clampCardTiltAxis(y))
    }
}

internal fun clampCardTiltAxis(value: Float): Float =
    if (!value.isFinite()) {
        0f
    } else {
        val clamped = value.coerceIn(-1f, 1f)
        if (clamped == 0f) 0f else clamped
    }

/** Handle returned by a tilt source; [unregister] must be idempotent. */
fun interface CardTiltRegistration {
    fun unregister()
}

object NoopCardTiltRegistration : CardTiltRegistration {
    override fun unregister() = Unit
}

/**
 * Platform tilt source port. Android supplies a lifecycle-aware sensor implementation; Desktop and
 * no-sensor devices use [UnavailableCardTiltProvider] and rely on static specular + pointer preview.
 */
interface CardTiltProvider {
    val available: Boolean

    /** True while the hosting window/process is in the foreground. */
    val foreground: Boolean

    fun register(listener: (CardTilt) -> Unit): CardTiltRegistration

    fun observeForeground(listener: (Boolean) -> Unit): CardTiltRegistration = NoopCardTiltRegistration
}

/** No-sensor / headless fallback: never registers a listener, foreground is always true when visible. */
object UnavailableCardTiltProvider : CardTiltProvider {
    override val available: Boolean = false

    override val foreground: Boolean = true

    override fun register(listener: (CardTilt) -> Unit): CardTiltRegistration = NoopCardTiltRegistration
}

val LocalCardTiltProvider = staticCompositionLocalOf<CardTiltProvider> { UnavailableCardTiltProvider }

/**
 * Every modal/overlay surface that can cover the wallet deck, propagated from the shell and the
 * assets screen so the tilt sampler pauses whenever ANY of them is open.
 */
@Immutable
data class CardTiltModality(
    val createAccountOpen: Boolean = false,
    val accountFlowOpen: Boolean = false,
    val quickEntryOpen: Boolean = false,
    val customizationOpen: Boolean = false,
    val allAccountsOpen: Boolean = false,
    val searchOpen: Boolean = false,
    val detailOpen: Boolean = false,
    val recycleBinOpen: Boolean = false,
    val annotationEditOpen: Boolean = false,
    val routeReplacementOpen: Boolean = false,
    val lendingPositionsOpen: Boolean = false,
    val mineOpen: Boolean = false,
    val budgetSheetOpen: Boolean = false,
    val restoreTerminalOpen: Boolean = false,
    val accountManagerOpen: Boolean = false,
) {
    val anyOpen: Boolean
        get() =
            createAccountOpen ||
                accountFlowOpen ||
                quickEntryOpen ||
                customizationOpen ||
                allAccountsOpen ||
                searchOpen ||
                detailOpen ||
                recycleBinOpen ||
                annotationEditOpen ||
                routeReplacementOpen ||
                lendingPositionsOpen ||
                mineOpen ||
                budgetSheetOpen ||
                restoreTerminalOpen ||
                accountManagerOpen

    fun or(other: CardTiltModality): CardTiltModality =
        CardTiltModality(
            createAccountOpen = createAccountOpen || other.createAccountOpen,
            accountFlowOpen = accountFlowOpen || other.accountFlowOpen,
            quickEntryOpen = quickEntryOpen || other.quickEntryOpen,
            customizationOpen = customizationOpen || other.customizationOpen,
            allAccountsOpen = allAccountsOpen || other.allAccountsOpen,
            searchOpen = searchOpen || other.searchOpen,
            detailOpen = detailOpen || other.detailOpen,
            recycleBinOpen = recycleBinOpen || other.recycleBinOpen,
            annotationEditOpen = annotationEditOpen || other.annotationEditOpen,
            routeReplacementOpen = routeReplacementOpen || other.routeReplacementOpen,
            lendingPositionsOpen = lendingPositionsOpen || other.lendingPositionsOpen,
            mineOpen = mineOpen || other.mineOpen,
            budgetSheetOpen = budgetSheetOpen || other.budgetSheetOpen,
            restoreTerminalOpen = restoreTerminalOpen || other.restoreTerminalOpen,
            accountManagerOpen = accountManagerOpen || other.accountManagerOpen,
        )
}

val LocalCardTiltModality = compositionLocalOf { CardTiltModality() }

/**
 * True only when the primary card's window bounds intersect the visible window viewport. Used
 * with `boundsInWindow()` / `LocalWindowInfo.containerSize` instead of a hardcoded visible flag.
 */
internal fun cardBoundsVisibleInViewport(
    bounds: Rect,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
): Boolean {
    if (viewportWidthPx <= 0 || viewportHeightPx <= 0) return false
    if (bounds.width <= 0f || bounds.height <= 0f) return false
    if (!bounds.left.isFinite() || !bounds.top.isFinite() || !bounds.right.isFinite() || !bounds.bottom.isFinite()) return false
    val visibleWidth = minOf(bounds.right, viewportWidthPx.toFloat()) - maxOf(bounds.left, 0f)
    val visibleHeight = minOf(bounds.bottom, viewportHeightPx.toFloat()) - maxOf(bounds.top, 0f)
    return visibleWidth > 0f && visibleHeight > 0f
}

data class CardTiltConditions(
    val visible: Boolean = false,
    val foreground: Boolean = true,
    val modalOpen: Boolean = false,
    val reducedMotion: Boolean = false,
) {
    fun shouldSample(providerAvailable: Boolean): Boolean = providerAvailable && visible && foreground && !modalOpen && !reducedMotion
}

/** Builds sampler conditions from measured visibility and the full modal/overlay state. */
internal fun cardTiltConditions(
    visible: Boolean,
    modality: CardTiltModality = CardTiltModality(),
    foreground: Boolean = true,
    reducedMotion: Boolean = false,
): CardTiltConditions =
    CardTiltConditions(
        visible = visible,
        foreground = foreground,
        modalOpen = modality.anyOpen,
        reducedMotion = reducedMotion,
    )

/**
 * Single-registration gate around a [CardTiltProvider]. It owns the lifecycle conditions: the
 * underlying listener only exists while the primary card is visible, the app is in the foreground,
 * no modal sheet covers it and reduced motion is off. Re-entering never leaks a second listener.
 */
internal class CardTiltSampler(
    private val provider: CardTiltProvider?,
    private val onTilt: (CardTilt) -> Unit,
) {
    private var registration: CardTiltRegistration? = null
    private var foregroundObservation: CardTiltRegistration? = null
    private var attached: Boolean = false
    private var conditions: CardTiltConditions =
        CardTiltConditions(
            visible = false,
            foreground = provider?.foreground ?: false,
        )

    var activeRegistrationCount: Int = 0
        private set

    var isSampling: Boolean = false
        private set

    fun attach() {
        if (attached) return
        attached = true
        conditions = conditions.copy(foreground = provider?.foreground ?: false)
        foregroundObservation =
            provider?.observeForeground { foreground ->
                conditions = conditions.copy(foreground = foreground)
                reconcile()
            }
        reconcile()
    }

    fun updateConditions(next: CardTiltConditions) {
        conditions = next
        reconcile()
    }

    fun updateConditions(
        visible: Boolean,
        foreground: Boolean = conditions.foreground,
        modalOpen: Boolean,
        reducedMotion: Boolean,
    ) {
        updateConditions(
            CardTiltConditions(
                visible = visible,
                foreground = foreground,
                modalOpen = modalOpen,
                reducedMotion = reducedMotion,
            ),
        )
    }

    fun setForeground(foreground: Boolean) {
        conditions = conditions.copy(foreground = foreground)
        reconcile()
    }

    private fun reconcile() {
        val shouldSample = attached && conditions.shouldSample(provider?.available == true)
        val active = registration
        if (shouldSample) {
            if (active == null) {
                val newRegistration =
                    provider?.register { raw ->
                        if (conditions.shouldSample(provider.available)) {
                            onTilt(raw.bounded())
                        }
                    }
                if (newRegistration != null) {
                    registration = newRegistration
                    activeRegistrationCount += 1
                    isSampling = true
                }
            }
        } else if (active != null) {
            registration = null
            active.unregister()
            activeRegistrationCount = (activeRegistrationCount - 1).coerceAtLeast(0)
            isSampling = false
            onTilt(CardTilt.Neutral)
        }
    }

    fun close() {
        attached = false
        foregroundObservation?.unregister()
        foregroundObservation = null
        val active = registration
        registration = null
        if (active != null) {
            active.unregister()
            activeRegistrationCount = (activeRegistrationCount - 1).coerceAtLeast(0)
            onTilt(CardTilt.Neutral)
        }
        isSampling = false
    }
}

/** Bounded pointer preview used by the desktop/no-sensor path and the editor preview. */
fun cardTiltFromPointer(
    position: Offset,
    widthPx: Float,
    heightPx: Float,
): CardTilt {
    if (!widthPx.isFinite() || !heightPx.isFinite() || widthPx <= 0f || heightPx <= 0f) {
        return CardTilt.Neutral
    }
    val x = ((position.x / widthPx) * 2f - 1f).coerceIn(-1f, 1f)
    val y = ((position.y / heightPx) * 2f - 1f).coerceIn(-1f, 1f)
    return CardTilt.of(x, y)
}

/**
 * Remaps a device-frame tilt into the current display orientation. [displayQuarterTurns] follows
 * Android's Surface rotation constants (0, 1, 2, 3 for 0/90/180/270 degrees) and the map preserves
 * the physical direction so a portrait -> landscape switch never reverses the highlight.
 */
fun remapTiltForDisplay(
    tilt: CardTilt,
    displayQuarterTurns: Int,
): CardTilt {
    val bounded = tilt.bounded()
    return when (((displayQuarterTurns % 4) + 4) % 4) {
        1 -> CardTilt.of(bounded.y, -bounded.x)
        2 -> CardTilt.of(-bounded.x, -bounded.y)
        3 -> CardTilt.of(-bounded.y, bounded.x)
        else -> bounded
    }
}

private const val MAX_TILT_DEGREES: Double = 35.0

/**
 * Converts an up/gravity vector (device coordinates, either rotation-vector matrix row or
 * accelerometer values) to a bounded tilt, saturating smoothly beyond [MAX_TILT_DEGREES].
 */
fun cardTiltFromUpVector(
    upX: Float,
    upY: Float,
    upZ: Float,
): CardTilt {
    val magnitude = sqrt(upX * upX + upY * upY + upZ * upZ)
    if (!magnitude.isFinite() || magnitude < 0.01f) return CardTilt.Neutral
    val maxRadians = MAX_TILT_DEGREES * PI / 180.0
    val xAngle = -atan2(upX.toDouble(), sqrt(upY.toDouble() * upY + upZ.toDouble() * upZ))
    val yAngle = atan2(upY.toDouble(), sqrt(upX.toDouble() * upX + upZ.toDouble() * upZ))
    return CardTilt.of((xAngle / maxRadians).toFloat(), (yAngle / maxRadians).toFloat())
}

/**
 * Extracts tilt from a 3x3 rotation matrix mapping device coordinates to world coordinates: the
 * world up vector expressed in device coordinates is the matrix's third row.
 */
fun cardTiltFromRotationMatrix(rotationMatrix: FloatArray): CardTilt {
    if (rotationMatrix.size < 9) return CardTilt.Neutral
    return cardTiltFromUpVector(rotationMatrix[6], rotationMatrix[7], rotationMatrix[8])
}

/** Single bounded draw parameter shared by sensor tilt, pointer preview and the editor preview. */
fun effectiveCardTilt(
    sensorTilt: CardTilt,
    pointerTilt: CardTilt,
    reducedMotion: Boolean,
): CardTilt {
    if (reducedMotion) return CardTilt.Neutral
    val pointer = pointerTilt.bounded()
    if (!pointer.isNeutral) return pointer
    return sensorTilt.bounded()
}

/** Pointer hover/drag preview modifier. Never consumes events, so deck gestures keep ownership. */
@Suppress("UNUSED_PARAMETER")
fun Modifier.cardFacePointerTilt(
    enabled: Boolean,
    onTilt: (CardTilt) -> Unit,
): Modifier {
    if (!enabled) return this
    return pointerInput(enabled) {
        awaitPointerEventScope {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                when (event.type) {
                    PointerEventType.Exit,
                    PointerEventType.Release,
                    -> onTilt(CardTilt.Neutral)
                    PointerEventType.Enter,
                    PointerEventType.Move,
                    PointerEventType.Press,
                    -> {
                        val position = event.changes.lastOrNull()?.position ?: continue
                        onTilt(cardTiltFromPointer(position, size.width.toFloat(), size.height.toFloat()))
                    }
                    else -> Unit
                }
            }
        }
    }
}
