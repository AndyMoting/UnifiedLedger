package com.unifiedledger.ui.components.hig

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import com.unifiedledger.ui.HigBackProgress
import com.unifiedledger.ui.theme.HigMotion

/** §8.1/§8.2 推入：父视图 `translateX(-28%)`、压暗 `.12`；推入页 `p × 100%`. */
private const val HIG_PUSH_PARENT_OFFSET_FRACTION = -0.28f
private const val HIG_PUSH_DIM_ALPHA = 0.12f
private const val HIG_PUSH_PAGE_OFFSET_FRACTION = 1f

/** §8.1 压暗层的 scrim 基色（规格值为纯黑，此处只借其不透明度）. */
private val HIG_PUSH_DIM_INK: Color = Color.Black

/**
 * The predictive-back progress in force (spec §3.4/§8.2; D-S2-5). The composition root owns the one
 * instance — it is what the platform's `PredictiveBackHandler` reports into — and every pushed surface
 * finds it here instead of threading a `Float` through the shell's argument list. The default is a
 * fresh resting holder, so a composition that provides none (the desktop root, every test) reads a
 * progress of zero and renders the resting position.
 */
val LocalHigBackProgress = staticCompositionLocalOf { HigBackProgress() }

/**
 * §8.2's mapping, parent side: the view underneath a pushed page moves `-28%` of its own width,
 * scaled by how much of the gesture is still NOT consumed (`1 - p`). Pure, so the transition host and
 * its test read one decision.
 */
internal fun pushParentOffsetFraction(progress: Float): Float = HIG_PUSH_PARENT_OFFSET_FRACTION * (1f - progress.coerceIn(0f, 1f))

/**
 * §8.2's mapping, page side: the pushed page follows the gesture at `p × 100%` of its own width, so
 * letting go without completing puts it straight back. Pure.
 */
internal fun pushPageOffsetFraction(progress: Float): Float = HIG_PUSH_PAGE_OFFSET_FRACTION * progress.coerceIn(0f, 1f)

/**
 * §8.2's mapping, dim side: the parent's darkening is `.12` while the gesture is at rest and unwinds
 * to zero as the gesture completes. Pure.
 */
internal fun pushDimAlpha(progress: Float): Float = HIG_PUSH_DIM_ALPHA * (1f - progress.coerceIn(0f, 1f))

/**
 * The lightweight push transition host of spec §3.4/§8.1/§8.2: it keeps the parent composed, animates
 * the push in over [HigMotion.PUSH_MS] and lets the predictive-back progress drive the pair — the
 * parent moves and dims by [pushParentOffsetFraction]/[pushDimAlpha], the page by
 * [pushPageOffsetFraction]. It introduces NO back stack: [pushed] is the caller's state fact, and when
 * it is false the host is exactly its parent.
 *
 * The effective fraction is `max(entrance, gesture)`: a push animates 0→1 on entry while a predictive
 * gesture raises its own progress from 0, and whichever is further along wins, so cancelling a
 * half-finished gesture cannot rewind a completed push. The progress comes from
 * [LocalHigBackProgress], i.e. from the very holder the platform writes (§3.4), or from [progress]
 * when a caller composes the host outside that seam.
 */
@Composable
fun HigTransitionHost(
    pushed: Boolean,
    parent: @Composable () -> Unit,
    page: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float? = null,
) {
    if (!pushed) {
        Box(modifier.fillMaxSize()) { parent() }
        return
    }
    val gesture = progress ?: LocalHigBackProgress.current.progress
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(entrance) {
        entrance.animateTo(targetValue = 1f, animationSpec = tween(durationMillis = HigMotion.PUSH_MS, easing = HigMotion.standard))
    }
    val fraction = maxOf(entrance.value, gesture)
    Box(modifier.fillMaxSize()) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = pushParentOffsetFraction(fraction) * size.width
                    },
        ) {
            parent()
        }
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(HIG_PUSH_DIM_INK.copy(alpha = pushDimAlpha(fraction))),
        )
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = pushPageOffsetFraction(fraction) * size.width
                    },
        ) {
            page()
        }
    }
}
