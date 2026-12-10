package com.unifiedledger.ui.components.hig

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import com.unifiedledger.ui.HigBackProgress
import com.unifiedledger.ui.theme.HigMotion

/** §8.2 推入：父视图静止推入后 `translateX(-28%)`、压暗 `.12`；推入页 `settle=1` 时在 0. */
private const val HIG_PUSH_PARENT_OFFSET_FRACTION = -0.28f
private const val HIG_PUSH_DIM_ALPHA = 0.12f

/** §8.1 压暗层的 scrim 基色（规格值为纯黑，此处只借其不透明度）. */
private val HIG_PUSH_DIM_INK: Color = Color.Black

/**
 * The bounded release of a cancelled predictive-back gesture (D-S5f-2; §8.2 中途取消回原位). The
 * upstream callback emits no decreasing samples after a let-go-without-completing, so the shared host
 * unwinds the page itself over this duration on the shared curve instead of letting the page snap back
 * in one frame.
 */
private const val HIG_PUSH_RELEASE_MS = 200

/**
 * The predictive-back progress in force (spec §3.4/§8.2; D-S2-5). The composition root owns the one
 * instance — it is what the platform's `PredictiveBackHandler` reports into — and every pushed surface
 * finds it here instead of threading a `Float` through the shell's argument list. The default is a
 * fresh resting holder, so a composition that provides none (the desktop root, every test) reads a
 * progress of zero and renders the resting position.
 */
val LocalHigBackProgress = staticCompositionLocalOf { HigBackProgress() }

/**
 * The ONE domain §8.1/§8.2 share — how far the page is pushed IN, called `settle`. The entrance
 * animation grows [entrance] `0→1`; a predictive gesture reports how far the user has already pulled
 * the page BACK, so it reduces settle by `1 - gesture`. The two facts are an AND, not a max: a page
 * cannot be further in than its entrance allows and no further than the gesture leaves it, which is
 * exactly the bug the `max(entrance, gesture)` carry had (at rest `entrance = 1` made the page sit
 * `+1` screen width off-surface, and every gesture progress was swallowed by it). Pure.
 */
internal fun pushSettle(
    entrance: Float,
    gesture: Float,
): Float = minOf(entrance.coerceIn(0f, 1f), 1f - gesture.coerceIn(0f, 1f))

/**
 * §8.1's mapping, parent side: the view underneath a pushed page rests at `-28%` of its own width,
 * scaled by [settle]. At `settle = 1` the parent is fully pushed aside; once a gesture has pulled the
 * page back to `settle = 0` the parent is back at 0. Pure.
 */
internal fun pushParentOffsetFraction(settle: Float): Float = HIG_PUSH_PARENT_OFFSET_FRACTION * settle.coerceIn(0f, 1f)

/**
 * §8.1/§8.2's mapping, page side: the pushed page sits at `0` when fully pushed in (`settle = 1`) and
 * one full width to the right when the gesture has pulled it all the way back (`settle = 0`), so a
 * partially unwound page is `(1 - settle) × 100%` from its resting place — the spec's `p × 100%` with
 * `p = 1 - settle`. Pure.
 */
internal fun pushPageOffsetFraction(settle: Float): Float = 1f - settle.coerceIn(0f, 1f)

/**
 * §8.1's mapping, dim side: the parent's darkening is `.12` at rest (`settle = 1`) and unwinds to zero
 * as the gesture completes (`settle = 0`). Pure.
 */
internal fun pushDimAlpha(settle: Float): Float = HIG_PUSH_DIM_ALPHA * settle.coerceIn(0f, 1f)

/**
 * The lightweight push transition host of spec §3.4/§8.1/§8.2: it keeps the parent composed, animates
 * the push in over [HigMotion.PUSH_MS] and lets the predictive-back progress drive the pair — the
 * parent moves and dims by [pushParentOffsetFraction]/[pushDimAlpha], the page by
 * [pushPageOffsetFraction], all off the one [pushSettle] domain. It introduces NO back stack: [pushed]
 * is the caller's state fact.
 *
 * **Composition identity (the S2 review's P1-4).** The parent is composed at ONE call site in this
 * function, unconditionally, under the same root `Box`; only the page and the dim layer are gated on
 * [pushed]. That is what keeps a shell's content slot alive across opening and closing a pushed page:
 * the parent lambda keeps its `remember`s (scroll position included) instead of being torn down and
 * recreated over a changed early-return branch. A `Box { parent() }` in a `pushed = false` branch
 * would still be a DIFFERENT call site from the pushed branch's, so the early return is gone.
 *
 * The progress comes from [LocalHigBackProgress], i.e. from the very holder the platform writes
 * (§3.4), or from [progress] when a caller composes the host outside that seam.
 *
 * **Draw-phase state reads (D-S5f-3).** The entrance animation's value, the gesture's progress and the
 * cancelled gesture's release ramp are all read INSIDE the `graphicsLayer {}` / `drawBehind {}`
 * blocks below — never in the composition. Every sample of the system gesture and every frame of the
 * 460 ms entrance therefore invalidates only the affected layer/draw node instead of recomposing the
 * whole host on each frame; the painted geometry is the same formula as before, so the visible
 * behaviour (sizes, durations, curve, bounds) is unchanged.
 *
 * **Pointer pass-through (the second review's N-1).** While pushed, the dim layer doubles as the
 * hit-test barrier: it is a `pointerInput` node that claims the pointer and never consumes, so a tap
 * on a gap in the page (between cards, captions or body text) stops there instead of falling through
 * to the translated parent that is still composed underneath. The node is only created in the
 * `pushed = true` branch; the resting root must keep its content fully interactive.
 */
@Composable
fun HigTransitionHost(
    pushed: Boolean,
    parent: @Composable () -> Unit,
    page: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    progress: Float? = null,
) {
    // D-S5f-2: a cancel is handed over as "released from `p`" plus a serial. A NEW ramp instance is
    // created on that serial, starting at 1f (the release point), so the first frame after the cancel
    // paints exactly where the finger left the page and only the following frames decay to rest. The
    // holder's own `releaseSerial`/`releasePending` reads here are once-per-cancel triggers, not
    // per-frame reads.
    val heldProgress = LocalHigBackProgress.current
    val explicitProgress = progress
    val releaseSerial = heldProgress.releaseSerial
    val releasePending = heldProgress.releasePending
    val releaseRamp = remember(releaseSerial) { Animatable(1f) }
    LaunchedEffect(releaseRamp, pushed) {
        // r1 P2-1: only a PUSHED host owns a release (the shell host sits at pushed = false while a page
        // is up, and its settle is 0 regardless), and the release is reported SPENT when the ramp ends
        // for ANY reason — completed or torn down with the page — so a host composed later
        // (`HigDetailPush` builds one per pushed page) cannot replay it from the stale released-from
        // value. The stale-consumer guard lives in `releaseConsumed(serial)`.
        if (pushed && releasePending) {
            try {
                releaseRamp.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = HIG_PUSH_RELEASE_MS, easing = HigMotion.standard),
                )
            } finally {
                heldProgress.releaseConsumed(releaseSerial)
            }
        }
    }
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(pushed) {
        if (pushed) {
            entrance.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = HigMotion.PUSH_MS, easing = HigMotion.standard),
            )
        } else {
            // The page is gone; returning the entrance to its start makes the NEXT push animate in
            // from a well-defined 0 instead of reusing the previous, completed value.
            entrance.snapTo(0f)
        }
    }

    // Draw-phase sample of the two progress facts: an explicit caller value wins, otherwise the holder
    // folds the live gesture and the bounded release into the one gesture the metrics consume.
    fun currentSettle(): Float =
        if (!pushed) {
            0f
        } else {
            val gesture = explicitProgress ?: heldProgress.releasedGesture(releaseRamp.value)
            pushSettle(entrance.value, gesture)
        }
    Box(modifier.fillMaxSize()) {
        // Stable parent slot: same call site in both states (see the KDoc above).
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = pushParentOffsetFraction(currentSettle()) * size.width
                    },
        ) {
            parent()
        }
        if (pushed) {
            // N-1: the dim layer is ALSO the pointer barrier. A pushed page's own composables only
            // cover the glyphs; the gaps between its cards, captions and body text are empty space, and
            // without a hit-test node here the gesture would pass THROUGH the page layer and be handled
            // by the parent underneath, which is translated but still composed (首页 → 抽屉 →
            // 外观与显示 → tapping a section caption opened a transaction detail). This node claims the
            // hit test and never consumes; the page is composed above it, so the page's own controls
            // still win. It exists ONLY in the `pushed = true` branch — adding it unconditionally would
            // make the resting HIG root swallow the home screen's first tap.
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .drawBehind { drawRect(HIG_PUSH_DIM_INK.copy(alpha = pushDimAlpha(currentSettle()))) }
                        .pointerInput(pushed) {
                            awaitPointerEventScope {
                                while (true) {
                                    awaitPointerEvent()
                                }
                            }
                        },
            )

            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = pushPageOffsetFraction(currentSettle()) * size.width
                        },
            ) {
                page()
            }
        }
    }
}
