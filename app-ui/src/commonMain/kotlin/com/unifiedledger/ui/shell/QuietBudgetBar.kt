package com.unifiedledger.ui.shell

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalFeedbackPolicy
import com.unifiedledger.ui.theme.DarkLedgerTheme

/** Basis-point threshold where a budget bar shifts from calm accent to warning. */
internal const val QUIET_BUDGET_WARNING_BASIS_POINTS: Int = 8_000

/** Basis-point threshold where a budget bar shifts to destructive. */
internal const val QUIET_BUDGET_DESTRUCTIVE_BASIS_POINTS: Int = DARK_INSIGHTS_FULL_BASIS_POINTS

/** Fill duration for the budget bar's calm progress transition. */
internal const val QUIET_BUDGET_BAR_FILL_DURATION_MILLIS: Int = 320

/** Semantic tone for [QuietBudgetBar], derived from a presentation-only basis-point ratio. */
internal enum class QuietBudgetBarTone {
    Accent,
    Warning,
    Destructive,
}

internal fun quietBudgetBarToneForBasisPoints(basisPoints: Int): QuietBudgetBarTone =
    when {
        basisPoints >= QUIET_BUDGET_DESTRUCTIVE_BASIS_POINTS -> QuietBudgetBarTone.Destructive
        basisPoints >= QUIET_BUDGET_WARNING_BASIS_POINTS -> QuietBudgetBarTone.Warning
        else -> QuietBudgetBarTone.Accent
    }

/**
 * Capsule-capped budget progress bar. [basisPoints] is a presentation-only ratio in `0..10_000`
 * computed from integer minor units; the bar never takes part in amount arithmetic. When the
 * privacy mask is on the bar renders a neutral empty track so the exact fill ratio never leaks.
 */
@Composable
internal fun QuietBudgetBar(
    basisPoints: Int,
    modifier: Modifier = Modifier,
    tone: QuietBudgetBarTone = quietBudgetBarToneForBasisPoints(basisPoints),
    color: Color? = null,
    height: Dp = 6.dp,
    striped: Boolean = false,
) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    val reducedMotion = LocalFeedbackPolicy.current.reducedMotionActive
    val clampedBasisPoints = basisPoints.coerceIn(0, QUIET_BUDGET_DESTRUCTIVE_BASIS_POINTS)
    val targetFraction =
        if (masked) {
            0f
        } else {
            clampedBasisPoints.toFloat() / QUIET_BUDGET_DESTRUCTIVE_BASIS_POINTS.toFloat()
        }
    val animatedFraction by
        animateFloatAsState(
            targetValue = targetFraction,
            animationSpec =
                if (reducedMotion) {
                    snap()
                } else {
                    tween(
                        durationMillis = QUIET_BUDGET_BAR_FILL_DURATION_MILLIS,
                        easing = FastOutSlowInEasing,
                    )
                },
            label = "quiet-budget-bar",
        )
    val fillColor =
        if (color != null) {
            color
        } else {
            when (tone) {
                QuietBudgetBarTone.Accent -> colors.accent
                QuietBudgetBarTone.Warning -> colors.amber
                QuietBudgetBarTone.Destructive -> colors.signal
            }
        }
    val shape = RoundedCornerShape(percent = 50)
    val trackColor = if (masked) colors.surface3 else fillColor.copy(alpha = 0.14f)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(height)
                .clip(shape)
                .background(trackColor),
    ) {
        val fillFraction = if (masked) 0f else animatedFraction.coerceIn(0f, 1f)
        if (!masked && fillFraction > 0f) {
            val stripeColor = colors.surface.copy(alpha = 0.42f)
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth(fillFraction)
                        .fillMaxHeight()
                        .clip(shape)
                        .background(fillColor)
                        .then(
                            if (striped) {
                                Modifier.drawBehind {
                                    val stripeWidth = size.height * 0.9f
                                    if (stripeWidth <= 0f) return@drawBehind
                                    val step = stripeWidth * 2f
                                    var x = -size.height
                                    while (x < size.width + size.height) {
                                        drawLine(
                                            color = stripeColor,
                                            start = Offset(x, size.height),
                                            end = Offset(x + size.height, 0f),
                                            strokeWidth = stripeWidth,
                                        )
                                        x += step
                                    }
                                }
                            } else {
                                Modifier
                            },
                        ),
            )
        }
    }
}
