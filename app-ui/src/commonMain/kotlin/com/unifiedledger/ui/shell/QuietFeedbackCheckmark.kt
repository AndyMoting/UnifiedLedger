package com.unifiedledger.ui.shell

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.DarkLedgerTheme

/** Path-draw duration for [QuietFeedbackCheckmark]. */
internal const val QUIET_FEEDBACK_CHECKMARK_DURATION_MILLIS: Int = 200

/**
 * Lightweight animated checkmark that draws its two stroke segments over 200ms. When [visible]
 * turns true the stroke draws in; turning it false retracts it. Reduced-motion platforms and
 * [animate] `false` complete immediately so save-success feedback never delays or distracts.
 */
@Composable
internal fun QuietFeedbackCheckmark(
    visible: Boolean,
    modifier: Modifier = Modifier,
    color: Color = DarkLedgerTheme.colors.accent,
    strokeWidth: Dp = 2.dp,
    animate: Boolean = true,
) {
    val scope = rememberCoroutineScope()
    val animationScale = scope.coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
    val immediate = !animate || animationScale <= 0f || !animationScale.isFinite()
    val progress by
        animateFloatAsState(
            targetValue = if (visible) 1f else 0f,
            animationSpec =
                if (immediate) {
                    snap()
                } else {
                    tween(durationMillis = QUIET_FEEDBACK_CHECKMARK_DURATION_MILLIS)
                },
            label = "quiet-feedback-checkmark",
        )
    Canvas(modifier = modifier) {
        val drawn = progress.coerceIn(0f, 1f)
        if (drawn <= 0f) return@Canvas
        val side = size.minDimension
        if (side <= 0f) return@Canvas
        val originX = (size.width - side) / 2f
        val originY = (size.height - side) / 2f
        val start = Offset(originX + side * 0.22f, originY + side * 0.52f)
        val corner = Offset(originX + side * 0.42f, originY + side * 0.72f)
        val end = Offset(originX + side * 0.78f, originY + side * 0.30f)
        val firstVector = corner - start
        val secondVector = end - corner
        val firstLength = firstVector.getDistance()
        val secondLength = secondVector.getDistance()
        val totalLength = firstLength + secondLength
        if (totalLength <= 0f) return@Canvas
        val drawnLength = totalLength * drawn
        val firstDrawn = minOf(drawnLength, firstLength)
        if (firstDrawn > 0f && firstLength > 0f) {
            drawLine(
                color = color,
                start = start,
                end = start + firstVector * (firstDrawn / firstLength),
                strokeWidth = strokeWidth.toPx(),
                cap = StrokeCap.Round,
            )
        }
        if (drawnLength > firstLength && secondLength > 0f) {
            val secondDrawn = drawnLength - firstLength
            drawLine(
                color = color,
                start = corner,
                end = corner + secondVector * (secondDrawn / secondLength),
                strokeWidth = strokeWidth.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}
