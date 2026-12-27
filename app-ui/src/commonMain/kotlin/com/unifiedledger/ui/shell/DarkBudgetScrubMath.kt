package com.unifiedledger.ui.shell

import com.unifiedledger.ui.formatMinorUnits
import kotlin.math.abs

/** Horizontal travel per integer step in density-independent pixels. */
internal const val BUDGET_SCRUB_STEP_DP: Float = 12f

/** One yuan per detent for the CNY minor-unit scale (two fractional digits). */
internal const val DEFAULT_CNY_STEP_MINOR: Long = 100L

/** Horizontal drags must beat vertical travel by this ratio before a scrub locks. */
internal const val BUDGET_SCRUB_AXIS_LOCK_RATIO: Float = 1.5f

/**
 * Applies [steps] detents of [stepMinor] minor units to [initialMinor] with exact `Long`
 * arithmetic (zero floating point for money). Returns `null` when the multiply or add would
 * overflow `Long` or when the result is not positive. Fractional digits of the initial value are
 * preserved exactly because the step is added in minor units.
 */
internal fun scrubBudgetMinor(
    initialMinor: Long,
    steps: Long,
    stepMinor: Long = DEFAULT_CNY_STEP_MINOR,
): Long? {
    if (stepMinor <= 0L) return null
    val delta = multiplyExactOrNull(steps, stepMinor) ?: return null
    val result = addExactOrNull(initialMinor, delta) ?: return null
    if (result <= 0L) return null
    return result
}

/** Formats minor units into editable decimal draft text using exact integer formatting only. */
internal fun formatBudgetScrubText(
    minorUnits: Long,
    precision: Int,
): String = formatMinorUnits(minorUnits, precision)

/**
 * Converts a total horizontal pixel offset into whole scrub steps, truncating toward zero so a
 * partial detent never registers. Non-finite or non-positive inputs yield zero steps.
 */
internal fun budgetScrubSteps(
    dxPx: Float,
    stepPx: Float,
): Long {
    if (!dxPx.isFinite() || !stepPx.isFinite() || stepPx <= 0f) return 0L
    val ratio = dxPx / stepPx
    if (ratio >= Long.MAX_VALUE.toFloat()) return Long.MAX_VALUE
    if (ratio <= Long.MIN_VALUE.toFloat()) return Long.MIN_VALUE
    return ratio.toLong()
}

/**
 * True when a drag has passed [touchSlop] horizontally and beats vertical travel by
 * [BUDGET_SCRUB_AXIS_LOCK_RATIO]. Otherwise vertical scrolling keeps ownership of the gesture.
 */
internal fun budgetScrubAxisLocked(
    totalDx: Float,
    totalDy: Float,
    touchSlop: Float,
): Boolean {
    val absDx = abs(totalDx)
    val absDy = abs(totalDy)
    return absDx > touchSlop && absDx > BUDGET_SCRUB_AXIS_LOCK_RATIO * absDy
}

/** True when the drag has passed [touchSlop] without qualifying for the horizontal scrub axis. */
internal fun budgetScrubVerticalWins(
    totalDx: Float,
    totalDy: Float,
    touchSlop: Float,
): Boolean {
    val absDx = abs(totalDx)
    val absDy = abs(totalDy)
    return absDy > touchSlop || absDx > touchSlop
}

private fun multiplyExactOrNull(
    left: Long,
    right: Long,
): Long? {
    if (left == 0L || right == 0L) return 0L
    if (left == -1L && right == Long.MIN_VALUE) return null
    if (right == -1L && left == Long.MIN_VALUE) return null
    val product = left * right
    if (product / left != right) return null
    return product
}

private fun addExactOrNull(
    left: Long,
    right: Long,
): Long? {
    val sum = left + right
    if (((left xor sum) and (right xor sum)) < 0L) return null
    return sum
}
