package com.unifiedledger.ui.shell

import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import kotlinx.datetime.YearMonth
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

// Pure chart projection for the insights trend crosshair and two-level category donut.
// Every money value stays in exact Long minor units with its own currency; shares are integer
// basis points in 0..10_000 computed with overflow-safe integer arithmetic. Angles are derived
// from those basis points for geometry only and are never converted back into amounts.

internal const val DARK_INSIGHTS_FULL_BASIS_POINTS: Int = 10_000
internal const val DARK_DONUT_DIRECT_PARENT_LABEL: String = "直接归属"
internal const val DARK_DONUT_RETURN_HINT: String = "返回上级"
internal const val DARK_DONUT_FALLBACK_REASON: String = "金额为零或为负（退款超出支出），暂以列表展示"
internal const val DARK_TREND_CHART_EDGE_FRACTION: Float = 0.06f

internal data class DarkDonutSlice(
    val categoryId: CategoryId?,
    val label: String,
    val minorUnits: Long,
    val shareBasisPoints: Int,
    val isDirectParentBucket: Boolean = false,
)

internal data class DarkChartSelection(
    val index: Int,
    val currency: CurrencyUnit,
)

internal data class DarkExactFraction(
    val whole: Long,
    val remainder: Long,
)

/**
 * Computes `value * factor = whole * divisor + remainder` exactly for non-negative inputs with
 * `value <= divisor`, using only doubling and subtraction so neither the product nor any
 * intermediate sum can overflow a [Long]. [whole] is `floor(value * factor / divisor)`.
 */
internal fun darkExactScaledFraction(
    value: Long,
    factor: Long,
    divisor: Long,
): DarkExactFraction {
    if (value <= 0L || factor <= 0L || divisor <= 0L) return DarkExactFraction(whole = 0L, remainder = 0L)
    val quotient = value / divisor
    val addend = value % divisor
    var remainder = 0L
    var whole = 0L
    var bit = 1L
    while (bit <= factor / 2L) {
        bit = bit shl 1
    }
    while (bit > 0L) {
        whole *= 2L
        if (remainder > 0L) {
            if (remainder >= divisor - remainder) {
                remainder -= divisor - remainder
                whole += 1L
            } else {
                remainder += remainder
            }
        }
        if ((factor and bit) != 0L && addend > 0L) {
            if (remainder >= divisor - addend) {
                remainder -= divisor - addend
                whole += 1L
            } else {
                remainder += addend
            }
        }
        bit = bit shr 1
    }
    return DarkExactFraction(whole = quotient * factor + whole, remainder = remainder)
}

/**
 * Projects positive [values] onto basis points in `0..10_000` with exact integer math using
 * floor plus largest-remainder distribution. Non-positive entries receive `0`. Returns an empty
 * list when the input is empty, nothing is positive, or the checked sum overflows; otherwise
 * positive entries sum to exactly `10_000`.
 */
internal fun darkDonutSharesBasisPoints(values: List<Long>): List<Int> {
    if (values.isEmpty()) return emptyList()
    val positives = LongArray(values.size)
    var total = 0L
    for (index in values.indices) {
        val value = values[index]
        if (value <= 0L) continue
        val next = darkCheckedAdd(total, value) ?: return emptyList()
        total = next
        positives[index] = value
    }
    if (total <= 0L) return emptyList()
    val shares = IntArray(values.size)
    val remainders = LongArray(values.size)
    var assigned = 0
    for (index in positives.indices) {
        val value = positives[index]
        if (value <= 0L) continue
        val scaled = darkExactScaledFraction(value, DARK_INSIGHTS_FULL_BASIS_POINTS.toLong(), total)
        val share = scaled.whole.toInt().coerceIn(0, DARK_INSIGHTS_FULL_BASIS_POINTS)
        shares[index] = share
        remainders[index] = scaled.remainder
        assigned += share
    }
    var remaining = DARK_INSIGHTS_FULL_BASIS_POINTS - assigned
    if (remaining > 0) {
        val comparator =
            compareByDescending<Int> { index -> remainders[index] }
                .thenBy { index -> index }
        val order =
            positives.indices
                .filter { index -> positives[index] > 0L }
                .sortedWith(comparator)
        for (index in order) {
            if (remaining <= 0) break
            shares[index] = shares[index] + 1
            remaining -= 1
        }
    }
    return shares.toList()
}

/**
 * Presentation-only ratio in `0..10_000` computed with overflow-safe integer math. Zero or
 * negative bounds yield `0`, and any magnitude at or beyond [maxValueMinorUnits] yields `10_000`.
 * Used solely for chart and bar geometry, never for amount arithmetic.
 */
internal fun darkInsightsRatioBasisPoints(
    valueMinorUnits: Long,
    maxValueMinorUnits: Long,
): Int {
    if (maxValueMinorUnits <= 0L) return 0
    val magnitude = darkInsightsAbsMinorUnits(valueMinorUnits)
    if (magnitude <= 0L) return 0
    if (magnitude >= maxValueMinorUnits) return DARK_INSIGHTS_FULL_BASIS_POINTS
    val scaled = darkExactScaledFraction(magnitude, DARK_INSIGHTS_FULL_BASIS_POINTS.toLong(), maxValueMinorUnits)
    return scaled.whole.toInt().coerceIn(0, DARK_INSIGHTS_FULL_BASIS_POINTS)
}

private sealed interface DarkCurrencyNet {
    data class Present(
        val minorUnits: Long,
    ) : DarkCurrencyNet

    data object Absent : DarkCurrencyNet

    data object Invalid : DarkCurrencyNet
}

/** Looks up one currency's net total without ever summing across currencies. */
private fun darkLookupCurrencyNet(
    totals: List<DarkInsightsCategoryAmount>,
    currency: CurrencyUnit,
): DarkCurrencyNet {
    var matched = false
    var net = 0L
    for (total in totals) {
        if (total.currency != currency) continue
        val value = total.netMinorUnits ?: return DarkCurrencyNet.Invalid
        if (value == Long.MIN_VALUE) return DarkCurrencyNet.Invalid
        val next = darkCheckedAdd(net, value) ?: return DarkCurrencyNet.Invalid
        net = next
        matched = true
    }
    return if (matched) DarkCurrencyNet.Present(net) else DarkCurrencyNet.Absent
}

private data class DarkRawDonutSlice(
    val categoryId: CategoryId?,
    val label: String,
    val minorUnits: Long,
    val isDirectParentBucket: Boolean,
)

private fun darkFinalizeDonutSlices(raw: List<DarkRawDonutSlice>): List<DarkDonutSlice> {
    if (raw.isEmpty()) return emptyList()
    val shares = darkDonutSharesBasisPoints(raw.map { slice -> slice.minorUnits })
    if (shares.size != raw.size) return emptyList()
    return raw.mapIndexed { index, slice ->
        DarkDonutSlice(
            categoryId = slice.categoryId,
            label = slice.label,
            minorUnits = slice.minorUnits,
            shareBasisPoints = shares[index],
            isDirectParentBucket = slice.isDirectParentBucket,
        )
    }
}

/**
 * Level-0 donut slices for one currency: each top-level category with positive net plus the
 * separate uncategorized bucket when present. Non-positive slices (net refunds or zero) are
 * omitted; if nothing positive remains the result is empty so the UI keeps the list view.
 */
internal fun darkDonutLevel0Slices(
    categories: List<DarkInsightsCategoryNode>,
    uncategorized: List<DarkInsightsCategoryAmount>,
    currency: CurrencyUnit,
): List<DarkDonutSlice> {
    val raw = ArrayList<DarkRawDonutSlice>()
    for (node in categories) {
        when (val net = darkLookupCurrencyNet(node.totals, currency)) {
            DarkCurrencyNet.Absent -> Unit
            DarkCurrencyNet.Invalid -> return emptyList()
            is DarkCurrencyNet.Present ->
                if (net.minorUnits > 0L) {
                    raw.add(
                        DarkRawDonutSlice(
                            categoryId = node.categoryId,
                            label = node.name,
                            minorUnits = net.minorUnits,
                            isDirectParentBucket = false,
                        ),
                    )
                }
        }
    }
    when (val net = darkLookupCurrencyNet(uncategorized, currency)) {
        DarkCurrencyNet.Absent -> Unit
        DarkCurrencyNet.Invalid -> return emptyList()
        is DarkCurrencyNet.Present ->
            if (net.minorUnits > 0L) {
                raw.add(
                    DarkRawDonutSlice(
                        categoryId = null,
                        label = darkInsightsUncategorizedLabel(),
                        minorUnits = net.minorUnits,
                        isDirectParentBucket = false,
                    ),
                )
            }
    }
    return darkFinalizeDonutSlices(raw)
}

/**
 * Level-1 donut slices for one selected parent and currency: its positive children plus a
 * direct-parent bucket holding only the parent net not attributed to any child, so the slices
 * never double-count.
 */
internal fun darkDonutLevel1Slices(
    parent: DarkInsightsCategoryNode,
    currency: CurrencyUnit,
): List<DarkDonutSlice> {
    val parentNet =
        when (val net = darkLookupCurrencyNet(parent.totals, currency)) {
            DarkCurrencyNet.Absent -> return emptyList()
            DarkCurrencyNet.Invalid -> return emptyList()
            is DarkCurrencyNet.Present -> net.minorUnits
        }
    if (parentNet <= 0L) return emptyList()
    var childrenNet = 0L
    val raw = ArrayList<DarkRawDonutSlice>()
    for (child in parent.children) {
        val childNet =
            when (val net = darkLookupCurrencyNet(child.totals, currency)) {
                DarkCurrencyNet.Absent -> 0L
                DarkCurrencyNet.Invalid -> return emptyList()
                is DarkCurrencyNet.Present -> net.minorUnits
            }
        childrenNet = darkCheckedAdd(childrenNet, childNet) ?: return emptyList()
        if (childNet > 0L) {
            raw.add(
                DarkRawDonutSlice(
                    categoryId = child.categoryId,
                    label = child.name,
                    minorUnits = childNet,
                    isDirectParentBucket = false,
                ),
            )
        }
    }
    val direct = darkCheckedSubtract(parentNet, childrenNet) ?: return emptyList()
    if (direct > 0L) {
        raw.add(
            DarkRawDonutSlice(
                categoryId = parent.categoryId,
                label = DARK_DONUT_DIRECT_PARENT_LABEL,
                minorUnits = direct,
                isDirectParentBucket = true,
            ),
        )
    }
    return darkFinalizeDonutSlices(raw)
}

/** Checked sum of slice minor units in one currency; `null` when the sum would overflow. */
internal fun darkDonutTotalMinorUnits(slices: List<DarkDonutSlice>): Long? {
    var total = 0L
    for (slice in slices) {
        val next = darkCheckedAdd(total, slice.minorUnits) ?: return null
        total = next
    }
    return total
}

/** Currencies present anywhere in the section, ordered by first appearance, never mixed. */
internal fun darkInsightsSectionCurrencies(
    categories: List<DarkInsightsCategoryNode>,
    uncategorized: List<DarkInsightsCategoryAmount>,
): List<CurrencyUnit> {
    val seen = LinkedHashSet<CurrencyUnit>()

    fun collect(totals: List<DarkInsightsCategoryAmount>) {
        for (total in totals) seen.add(total.currency)
    }

    fun walk(nodes: List<DarkInsightsCategoryNode>) {
        for (node in nodes) {
            collect(node.totals)
            walk(node.children)
        }
    }
    walk(categories)
    collect(uncategorized)
    return seen.toList()
}

internal fun darkDonutFallbackText(currency: CurrencyUnit): String = "${currency.code} $DARK_DONUT_FALLBACK_REASON"

/** Integer percentage text from basis points, e.g. `3333` -> `33.3%`. */
internal fun darkDonutSharePercentText(shareBasisPoints: Int): String {
    val clamped = shareBasisPoints.coerceIn(0, DARK_INSIGHTS_FULL_BASIS_POINTS)
    val whole = clamped / 100
    val tenth = (clamped % 100) / 10
    return if (tenth == 0) "$whole%" else "$whole.$tenth%"
}

/** Clockwise basis points from 12 o'clock for a screen offset; pure geometry only. */
internal fun darkDonutAngleBasisPoints(
    dx: Float,
    dy: Float,
): Int {
    if (!dx.isFinite() || !dy.isFinite()) return 0
    if (dx == 0f && dy == 0f) return 0
    val radians = atan2(dx.toDouble(), -dy.toDouble())
    val normalized = if (radians < 0.0) radians + 2.0 * PI else radians
    val ratio = (normalized / (2.0 * PI)).coerceIn(0.0, 1.0)
    val scaled = (ratio * DARK_INSIGHTS_FULL_BASIS_POINTS.toDouble()).toInt()
    return scaled.coerceIn(0, DARK_INSIGHTS_FULL_BASIS_POINTS - 1)
}

/** Hit-tests an angle in clockwise basis points against the projected slice shares. */
internal fun darkDonutSliceAtAngle(
    slices: List<DarkDonutSlice>,
    angleBasisPoints: Int,
): Int? {
    if (slices.isEmpty()) return null
    val normalized =
        ((angleBasisPoints % DARK_INSIGHTS_FULL_BASIS_POINTS) + DARK_INSIGHTS_FULL_BASIS_POINTS) %
            DARK_INSIGHTS_FULL_BASIS_POINTS
    var cursor = 0
    for (index in slices.indices) {
        val share = slices[index].shareBasisPoints.coerceIn(0, DARK_INSIGHTS_FULL_BASIS_POINTS)
        if (share <= 0) continue
        val next = cursor + share
        if (normalized >= cursor && normalized < next) return index
        cursor = next
    }
    return null
}

/** Hit-tests a tap offset from the donut center; returns `null` outside the ring or in the hole. */
internal fun darkDonutSliceAtPoint(
    slices: List<DarkDonutSlice>,
    dx: Float,
    dy: Float,
    innerRadius: Float,
    outerRadius: Float,
): Int? {
    if (slices.isEmpty()) return null
    if (!dx.isFinite() || !dy.isFinite()) return null
    if (!innerRadius.isFinite() || !outerRadius.isFinite()) return null
    if (outerRadius <= 0f || innerRadius < 0f || innerRadius >= outerRadius) return null
    val distance = hypot(dx.toDouble(), dy.toDouble())
    if (distance < innerRadius.toDouble() || distance > outerRadius.toDouble()) return null
    return darkDonutSliceAtAngle(slices, darkDonutAngleBasisPoints(dx, dy))
}

/** Snaps a horizontal fraction in `0..1` to the nearest trend point index. */
internal fun darkSnapNearestTrendIndex(
    fractionFromLeft: Float,
    pointCount: Int,
): Int? {
    if (pointCount <= 0) return null
    if (pointCount == 1) return 0
    if (fractionFromLeft.isNaN()) return null
    val clamped = fractionFromLeft.coerceIn(0f, 1f)
    return (clamped * (pointCount - 1).toFloat()).roundToInt().coerceIn(0, pointCount - 1)
}

internal fun darkTrendPointFraction(
    index: Int,
    pointCount: Int,
): Float {
    if (pointCount <= 0) return 0f
    if (pointCount == 1) return 0.5f
    val clamped = index.coerceIn(0, pointCount - 1)
    val usable = 1f - 2f * DARK_TREND_CHART_EDGE_FRACTION
    return DARK_TREND_CHART_EDGE_FRACTION + usable * clamped.toFloat() / (pointCount - 1).toFloat()
}

/** Converts a horizontal chart fraction back into the point space before snapping. */
internal fun darkSnapNearestTrendIndexAtX(
    xFractionFromLeft: Float,
    pointCount: Int,
): Int? {
    if (pointCount <= 0) return null
    if (pointCount == 1) return 0
    if (xFractionFromLeft.isNaN()) return null
    val usable = 1f - 2f * DARK_TREND_CHART_EDGE_FRACTION
    val pointFraction = (xFractionFromLeft.coerceIn(0f, 1f) - DARK_TREND_CHART_EDGE_FRACTION) / usable
    return darkSnapNearestTrendIndex(pointFraction, pointCount)
}

internal fun darkTrendSelectionAtFraction(
    fractionFromLeft: Float,
    pointCount: Int,
    currency: CurrencyUnit,
): DarkChartSelection? {
    val index = darkSnapNearestTrendIndex(fractionFromLeft, pointCount) ?: return null
    return DarkChartSelection(index = index, currency = currency)
}

internal fun darkTrendSelectionAtX(
    xFractionFromLeft: Float,
    pointCount: Int,
    currency: CurrencyUnit,
): DarkChartSelection? {
    val index = darkSnapNearestTrendIndexAtX(xFractionFromLeft, pointCount) ?: return null
    return DarkChartSelection(index = index, currency = currency)
}

internal enum class DarkCrosshairPillAnchor {
    Start,
    Center,
    End,
}

/**
 * Flips the readout pill toward the inside of the chart near either edge so it never clips.
 * Purely geometric layout.
 */
internal fun darkCrosshairPillAnchor(anchorFraction: Float): DarkCrosshairPillAnchor =
    when {
        !anchorFraction.isFinite() -> DarkCrosshairPillAnchor.Start
        anchorFraction <= 0.34f -> DarkCrosshairPillAnchor.Start
        anchorFraction >= 0.66f -> DarkCrosshairPillAnchor.End
        else -> DarkCrosshairPillAnchor.Center
    }

internal fun darkTrendRatiosBasisPoints(series: DarkInsightsTrendSeries): List<Int> {
    val maxMagnitude = series.maxNetExpenseMagnitude
    return series.points.map { point -> darkInsightsRatioBasisPoints(point.netExpenseMinorUnits, maxMagnitude) }
}

internal fun darkTrendAxisLabel(month: YearMonth): String = "${month.month.ordinal + 1}月"

internal fun darkTrendReadoutMonthLine(point: DarkInsightsTrendPoint): String = darkInsightsTrendMonthLabel(point.month)

internal fun darkTrendReadoutNetExpenseLine(
    point: DarkInsightsTrendPoint,
    masked: Boolean,
): String = darkDisplayAmount("净支出 ${point.netExpenseText}", masked)

internal fun darkTrendReadoutIncomeLine(
    point: DarkInsightsTrendPoint,
    masked: Boolean,
): String =
    darkDisplayAmount(
        "常规收入 ${darkInsightsAmountText(point.ordinaryIncomeMinorUnits, point.currency)}",
        masked,
    )

internal fun darkTrendReadoutCountLine(point: DarkInsightsTrendPoint): String = "笔数 ${point.transactionCount}"

internal fun darkTrendPointAccessibilityText(
    point: DarkInsightsTrendPoint,
    selected: Boolean,
    masked: Boolean,
): String {
    val prefix = if (selected) "已选月份 " else ""
    return "$prefix${darkTrendReadoutMonthLine(point)}，${darkTrendReadoutNetExpenseLine(point, masked)}，" +
        "${darkTrendReadoutIncomeLine(point, masked)}，${darkTrendReadoutCountLine(point)}"
}

internal fun darkTrendChartAccessibilityText(
    series: DarkInsightsTrendSeries,
    selectedIndex: Int?,
    masked: Boolean,
): String {
    if (masked) return "${series.currency.code} 近月净支出趋势图已隐藏"
    val point = selectedIndex?.let { index -> series.points.getOrNull(index) }
    return if (point != null) {
        darkTrendPointAccessibilityText(point, selected = true, masked = masked)
    } else {
        "${series.currency.code} 近月净支出趋势图，共 ${series.points.size} 个月，可左右拖动选择月份"
    }
}

internal fun darkDonutAccessibilityText(
    slices: List<DarkDonutSlice>,
    currency: CurrencyUnit,
    masked: Boolean,
    focusedParentName: String?,
): String {
    if (masked) return "分类占比已隐藏"
    val scope = focusedParentName ?: "${currency.code} 分类占比"
    return "$scope，共 ${slices.size} 个分类，点击扇区下钻，点击中心返回上级"
}
