package com.unifiedledger.ui.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** Upward offset, in dp, the Quick Entry sheet rises from when it opens. */
internal const val QUIET_QUICK_ENTRY_SLIDE_DP = 20

/** Scale the Quick Entry sheet starts at before settling to `1f`. */
internal const val QUIET_QUICK_ENTRY_START_SCALE = 0.985f

/** Low-bounce entrance spring stiffness (~230ms settle). */
internal const val QUIET_QUICK_ENTRY_SPRING_STIFFNESS = 520f

/** Low-bounce entrance spring damping ratio. */
internal const val QUIET_QUICK_ENTRY_SPRING_DAMPING = 0.88f

/** Pure snapshot of the entrance transform at a given normalized [progress] (`0..1`). */
internal data class QuietQuickEntryEntranceState(
    val translationFraction: Float,
    val scale: Float,
    val alpha: Float,
)

/**
 * Maps raw entrance progress to the slide remainder, scale and alpha applied by
 * [QuietQuickEntryEntrance]. At `0f` the sheet is 20dp low, scaled to `0.985f` and transparent;
 * at `1f` it is fully in place.
 */
internal fun quietQuickEntryEntranceState(progress: Float): QuietQuickEntryEntranceState {
    val clamped = progress.coerceIn(0f, 1f)
    return QuietQuickEntryEntranceState(
        translationFraction = 1f - clamped,
        scale = QUIET_QUICK_ENTRY_START_SCALE + (1f - QUIET_QUICK_ENTRY_START_SCALE) * clamped,
        alpha = clamped,
    )
}

/**
 * Calm spring entrance for the Quick Entry sheet: a 20dp rise, a `0.985f -> 1f` scale and a
 * `0f -> 1f` fade driven by a low-bounce spring. The entrance runs once when the sheet first
 * enters composition; the started flag is saved so rotation/configuration changes and restored
 * drafts resume at rest instead of replaying. When the platform's animation scale is off the
 * entrance snaps straight to its resting state.
 */
@Composable
internal fun QuietQuickEntryEntrance(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val started = rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (started.value) 1f else 0f) }
    LaunchedEffect(Unit) {
        val animationScale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        val reducedMotion = animationScale <= 0f || !animationScale.isFinite()
        if (started.value || reducedMotion) {
            started.value = true
            progress.snapTo(1f)
        } else {
            started.value = true
            progress.animateTo(
                targetValue = 1f,
                animationSpec =
                    spring(
                        dampingRatio = QUIET_QUICK_ENTRY_SPRING_DAMPING,
                        stiffness = QUIET_QUICK_ENTRY_SPRING_STIFFNESS,
                    ),
            )
        }
    }
    val state = quietQuickEntryEntranceState(progress.value)
    val liftPx = with(LocalDensity.current) { QUIET_QUICK_ENTRY_SLIDE_DP.dp.toPx() }
    Box(
        modifier =
            modifier.graphicsLayer {
                translationY = liftPx * state.translationFraction
                scaleX = state.scale
                scaleY = state.scale
                alpha = state.alpha
            },
    ) {
        content()
    }
}
