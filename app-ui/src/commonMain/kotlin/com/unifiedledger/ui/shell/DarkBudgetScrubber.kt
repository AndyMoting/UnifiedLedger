package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

internal const val DARK_BUDGET_SCRUB_HINT = "左右拖动微调 · 点按精确输入"

private const val DARK_BUDGET_SCRUB_TICK_COUNT = 13

private enum class BudgetScrubAxis {
    Horizontal,
    Vertical,
}

/**
 * Compact horizontal scrub affordance for the monthly total budget. Every drag recomputes the
 * draft from the value captured when the gesture started plus the total accumulated detent
 * count, so no incremental rounding drift can occur. Dragging only updates the edit draft and
 * never writes to storage; vertical drags are abandoned un-consumed so list scrolling wins, and
 * a tap requests focus on the exact text field. [enabled] is false while amounts are masked and
 * the field is unfocused, which disables scrubbing entirely.
 */
@Composable
internal fun DarkBudgetScrubber(
    initialMinor: Long,
    precision: Int,
    enabled: Boolean,
    onScrubDraft: (String) -> Unit,
    onRequestFocus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val density = LocalDensity.current
    val stepPx = with(density) { BUDGET_SCRUB_STEP_DP.dp.toPx() }
    val latestInitialMinor = rememberUpdatedState(initialMinor)
    val latestPrecision = rememberUpdatedState(precision)
    val latestEnabled = rememberUpdatedState(enabled)
    val latestOnScrubDraft = rememberUpdatedState(onScrubDraft)
    val latestOnRequestFocus = rememberUpdatedState(onRequestFocus)
    val shape = RoundedCornerShape(12.dp)
    val hint = DARK_BUDGET_SCRUB_HINT
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface2)
                .semantics {
                    contentDescription = hint
                    role = Role.Button
                    onClick(label = hint) {
                        latestOnRequestFocus.value()
                        true
                    }
                }
                .pointerInput(stepPx, precision) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val baseMinor = latestInitialMinor.value
                        val touchSlop = viewConfiguration.touchSlop
                        var totalDx = 0f
                        var totalDy = 0f
                        var axis: BudgetScrubAxis? = null
                        var appliedSteps: Long? = null
                        var released = false
                        val pointerId = down.id
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (!change.pressed) {
                                released = true
                                break
                            }
                            val delta = change.positionChange()
                            totalDx += delta.x
                            totalDy += delta.y
                            if (axis == null) {
                                axis =
                                    when {
                                        budgetScrubAxisLocked(totalDx, totalDy, touchSlop) -> BudgetScrubAxis.Horizontal
                                        budgetScrubVerticalWins(totalDx, totalDy, touchSlop) -> BudgetScrubAxis.Vertical
                                        else -> null
                                    }
                            }
                            when (axis) {
                                BudgetScrubAxis.Horizontal -> {
                                    if (!latestEnabled.value) break
                                    change.consume()
                                    val steps = budgetScrubSteps(totalDx, stepPx)
                                    val hasPendingChange = appliedSteps != null || steps != 0L
                                    if (hasPendingChange && steps != appliedSteps) {
                                        val nextMinor = scrubBudgetMinor(baseMinor, steps)
                                        if (nextMinor != null) {
                                            latestOnScrubDraft.value(
                                                formatBudgetScrubText(nextMinor, latestPrecision.value),
                                            )
                                            appliedSteps = steps
                                        }
                                    }
                                }
                                BudgetScrubAxis.Vertical -> break
                                null -> Unit
                            }
                        }
                        if (axis == null && released) {
                            latestOnRequestFocus.value()
                        }
                    }
                }
                .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val center = DARK_BUDGET_SCRUB_TICK_COUNT / 2
            repeat(DARK_BUDGET_SCRUB_TICK_COUNT) { index ->
                val isCenter = index == center
                val tickHeight = if (isCenter) 10.dp else 6.dp
                val tickColor =
                    when {
                        !enabled -> colors.line
                        isCenter -> colors.accent
                        else -> colors.line2
                    }
                Box(
                    modifier =
                        Modifier
                            .width(2.dp)
                            .height(tickHeight)
                            .background(tickColor, RoundedCornerShape(1.dp)),
                )
            }
        }
        Text(
            text = hint,
            color = if (enabled) colors.muted else colors.faint,
            fontSize = 11.sp,
        )
    }
}
