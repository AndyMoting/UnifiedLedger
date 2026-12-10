package com.unifiedledger.ui.components.hig

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.LocalUiTokens

/**
 * §9.19's three loading states: the list-footer [BARS], the in-button [CIRCLE] and the first-paint
 * [SKELETON]. A screen picks the state, never a colour or a duration.
 */
enum class HigLoadingStyle {
    /** 条：三根 3×12 竖条，gap 3，`scaleY .55 ↔ 1`，周期 1s、逐条延迟 160ms；列表底部. */
    Bars,

    /** 圈：18×18、2dp 环、顶部色、`spin .8s linear`；按钮里（按钮内 15×15）. */
    Circle,

    /** 骨架：条高 12 圆角 6、`fill3 → fill2` 扫光 1.4s；首屏. */
    Skeleton,
}

/** §9.19 条：三根 3×12，gap 3；逐条延迟 160ms，周期 1s. */
internal const val HIG_LOADING_BAR_COUNT: Int = 3
internal const val HIG_LOADING_BAR_STAGGER_MS: Int = 160
internal const val HIG_LOADING_BAR_PERIOD_MS: Int = 1000
private val HIG_LOADING_BAR_WIDTH = 3.dp
private val HIG_LOADING_BAR_HEIGHT = 12.dp
private val HIG_LOADING_BAR_GAP = 3.dp

/** §9.19 条的最小缩放：`scaleY .55 ↔ 1`. */
internal const val HIG_LOADING_BAR_MIN_SCALE: Float = 0.55f

/** §9.19 圈：18×18、2dp 环、`.8s` 一圈；按钮内 15×15. */
internal val HIG_LOADING_CIRCLE_SIZE = 18.dp
internal val HIG_LOADING_CIRCLE_STROKE = 2.dp
internal const val HIG_LOADING_SPIN_MS: Int = 800

/** §9.19 骨架：条高 12 圆角 6、扫光 1.4s；行版 13/16 padding + 30×30 圆点. */
internal val HIG_LOADING_SKELETON_LINE_HEIGHT = 12.dp
internal val HIG_LOADING_SKELETON_LINE_RADIUS = 6.dp
internal val HIG_LOADING_SKELETON_ROW_PADDING_HORIZONTAL = 16.dp
internal val HIG_LOADING_SKELETON_ROW_PADDING_VERTICAL = 13.dp
internal val HIG_LOADING_SKELETON_DOT = 30.dp
internal const val HIG_LOADING_SHIMMER_MS: Int = 1400

/** §9.19 骨架扫光的两端比例（`fill3 → fill2` 的满值）. */
internal const val HIG_LOADING_SHIMMER_FULL: Float = 1f

/** §9.19 圈的不完整弧：270°（顶部起转的缺口环）. */
internal const val HIG_LOADING_CIRCLE_SWEEP_DEGREES: Float = 270f

/**
 * The per-bar start delays of the §9.19 bar state: [count] bars, each one [staggerMs] later than the
 * previous one. Pure, so the stagger is asserted without a clock or a composition.
 */
internal fun higLoadingBarDelays(
    count: Int = HIG_LOADING_BAR_COUNT,
    staggerMs: Int = HIG_LOADING_BAR_STAGGER_MS,
): List<Int> = List(count) { index -> index * staggerMs }

/**
 * The §9.19 bar PHASE of one bar inside the SHARED [periodMs] cycle: `delayMs / periodMs`, wrapped
 * into `0..1`. The three bars therefore run on ONE 1s period with fixed offsets — the spec's
 * 「周期 1s、逐条延迟 160ms」 — instead of three independent specs whose periods drift by the
 * stagger. Pure, so the phase ladder is asserted without a composition.
 */
internal fun higLoadingBarPhase(
    delayMs: Int,
    periodMs: Int = HIG_LOADING_BAR_PERIOD_MS,
): Float {
    if (periodMs <= 0) return 0f
    val remainder = delayMs.toFloat() % periodMs.toFloat()
    return (if (remainder < 0f) remainder + periodMs else remainder) / periodMs
}

/** Wraps a cycle position into `0..1` (the shared 1s progress and its per-bar shift). */
internal fun higLoadingCyclePosition(value: Float): Float {
    val remainder = value % 1f
    return if (remainder < 0f) remainder + 1f else remainder
}

/**
 * The §9.19 bar scale at [progress] (`0..1`): one full up-down cycle between .55 and 1.
 */
internal fun higLoadingBarScale(progress: Float): Float {
    val clamped = progress.coerceIn(0f, 1f)
    val upDown = if (clamped <= 0.5f) clamped * 2f else (1f - clamped) * 2f
    return HIG_LOADING_BAR_MIN_SCALE + (1f - HIG_LOADING_BAR_MIN_SCALE) * upDown
}

/**
 * The §9.19 loading family: a bar row, a spinning ring or a skeleton stack, each with an OPTIONAL
 * label. The label is the caller's existing copy — the component invents none — and it is announced
 * through the label's live region ([labelLiveRegion], polite by default so a waiting screen never asks
 * for the user's attention; a caller whose P8 body announced the same sentence assertively passes
 * Assertive and keeps that urgency). Every colour, size and duration comes from [LocalUiTokens] or this
 * file's §9.19 constants (D-S4-1-1).
 */
@Composable
fun HigLoading(
    modifier: Modifier = Modifier,
    style: HigLoadingStyle = HigLoadingStyle.Bars,
    label: String? = null,
    labelLiveRegion: LiveRegionMode = LiveRegionMode.Polite,
    skeletonLines: Int = 3,
    skeletonWithDot: Boolean = false,
) {
    val tokens = LocalUiTokens.current
    Column(
        modifier =
            modifier
                .then(if (label == null) Modifier else Modifier.padding(vertical = tokens.spacing.s8))
                .semantics(mergeDescendants = true) {
                    if (label != null) liveRegion = labelLiveRegion
                },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when (style) {
            HigLoadingStyle.Bars -> HigLoadingBars()
            HigLoadingStyle.Circle -> HigLoadingRing(size = HIG_LOADING_CIRCLE_SIZE)
            HigLoadingStyle.Skeleton ->
                HigLoadingSkeleton(lines = skeletonLines, withDot = skeletonWithDot)
        }
        if (label != null) {
            Spacer(Modifier.height(tokens.spacing.s8))
            Text(text = label, style = tokens.type.footnote, color = tokens.label2)
        }
    }
}

/** §9.19 条：三根 3×12 竖条，逐条 160ms 的固定相位偏移，共用同一个 1s 周期. */
@Composable
private fun HigLoadingBars() {
    val tokens = LocalUiTokens.current
    val transition = rememberInfiniteTransition(label = "hig-loading-bars")
    // ONE shared 1s linear cycle; each bar's phase is a fixed offset inside that same cycle, so the
    // three periods stay 1s (r1 P2-4: a per-bar `tween(delayMillis)` inside `infiniteRepeatable`
    // replays the whole spec every round and stretches the periods to 1000/1160/1320ms).
    val period by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec =
            infiniteRepeatable(
                animation = tween(durationMillis = HIG_LOADING_BAR_PERIOD_MS, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
        label = "hig-loading-bar-period",
    )
    val phases = higLoadingBarDelays().map { delayMs -> higLoadingBarPhase(delayMs) }
    Row(horizontalArrangement = Arrangement.spacedBy(HIG_LOADING_BAR_GAP), verticalAlignment = Alignment.CenterVertically) {
        phases.forEach { phase ->
            val progress = higLoadingCyclePosition(period - phase)
            Box(
                modifier =
                    Modifier
                        .width(HIG_LOADING_BAR_WIDTH)
                        .height(HIG_LOADING_BAR_HEIGHT)
                        .scale(scaleX = 1f, scaleY = higLoadingBarScale(progress))
                        .clip(RoundedCornerShape(HIG_LOADING_BAR_GAP))
                        .background(tokens.label3),
            )
        }
    }
}

/** §9.19 圈：18×18 的 2dp 环，顶部缺口，`.8s` 一圈. */
@Composable
private fun HigLoadingRing(size: Dp) {
    val tokens = LocalUiTokens.current
    val transition = rememberInfiniteTransition(label = "hig-loading-ring")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(animation = tween(durationMillis = HIG_LOADING_SPIN_MS, easing = LinearEasing)),
        label = "hig-loading-ring-angle",
    )
    Canvas(modifier = Modifier.size(size).rotate(angle)) {
        drawArc(
            color = tokens.tintInk,
            startAngle = 0f,
            sweepAngle = HIG_LOADING_CIRCLE_SWEEP_DEGREES,
            useCenter = false,
            style = Stroke(width = HIG_LOADING_CIRCLE_STROKE.toPx(), cap = StrokeCap.Round),
        )
    }
}

/** §9.19 骨架：条高 12 圆角 6 的 `fill3 → fill2` 扫光；行版带 30×30 圆点. */
@Composable
private fun HigLoadingSkeleton(
    lines: Int,
    withDot: Boolean,
) {
    val tokens = LocalUiTokens.current
    val transition = rememberInfiniteTransition(label = "hig-loading-skeleton")
    val shimmer by transition.animateFloat(
        initialValue = 0f,
        targetValue = HIG_LOADING_SHIMMER_FULL,
        animationSpec =
            infiniteRepeatable(
                animation = tween(durationMillis = HIG_LOADING_SHIMMER_MS, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
        label = "hig-loading-shimmer",
    )
    val lineColor = lerp(tokens.fill3, tokens.fill2, shimmer)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(
                    if (withDot) {
                        Modifier.padding(
                            horizontal = HIG_LOADING_SKELETON_ROW_PADDING_HORIZONTAL,
                            vertical = HIG_LOADING_SKELETON_ROW_PADDING_VERTICAL,
                        )
                    } else {
                        Modifier
                    },
                ),
        verticalArrangement = Arrangement.spacedBy(tokens.spacing.s12),
    ) {
        repeat(lines.coerceAtLeast(1)) { index ->
            if (withDot && index == 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier =
                            Modifier
                                .size(HIG_LOADING_SKELETON_DOT)
                                .clip(CircleShape)
                                .background(lineColor),
                    )
                    Spacer(Modifier.width(tokens.spacing.s12))
                    HigSkeletonLine(color = lineColor, modifier = Modifier.weight(1f))
                }
            } else {
                HigSkeletonLine(color = lineColor, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun HigSkeletonLine(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .height(HIG_LOADING_SKELETON_LINE_HEIGHT)
                .clip(RoundedCornerShape(HIG_LOADING_SKELETON_LINE_RADIUS))
                .background(color),
    )
}
