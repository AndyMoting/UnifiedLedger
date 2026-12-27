package com.unifiedledger.ui.shell

import com.unifiedledger.domain.CurrencyUnit
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.plus

internal const val DAY_SCENE_HEIGHT_BASIS_POINTS: Int = 10_000
internal const val DAY_SCENE_WIDTH_BASIS_POINTS: Int = 10_000

/** Fixed decorative heights for the masked scene: independent of amounts, currency and data. */
internal val DARK_DAY_SCENE_PRIVACY_HEIGHTS: List<Int> =
    listOf(2600, 3400, 3100, 4200, 3800, 3000, 2500, 2900, 3600, 3300, 2700, 2300)

/** One day of the mountain silhouette: only the date and presentation coordinates, no amount. */
data class DayScenePoint(
    val date: LocalDate,
    val dayOfMonth: Int,
    val xBasisPoints: Int,
    val heightBasisPoints: Int,
)

/**
 * Pure day-scene mapping consumed by the borderless mountain chart. Points are ascending by date
 * and always cover every day of [month]. In privacy mode the model is a static background with
 * fixed heights, null currency and no sun marker: no path/height/sun is derived from amounts.
 */
data class DaySceneModel(
    val month: YearMonth,
    val currency: CurrencyUnit?,
    val points: List<DayScenePoint>,
    val isPrivacyStatic: Boolean,
) {
    val daysInMonth: Int get() = points.size
}

internal data class DaySceneSun(
    val date: LocalDate,
    val xBasisPoints: Int,
    val yBasisPoints: Int,
)

internal fun darkDaysInMonth(month: YearMonth): List<LocalDate> {
    val dates = ArrayList<LocalDate>(31)
    val end = month.firstDay.plus(1, DateTimeUnit.MONTH)
    var date = month.firstDay
    while (date < end) {
        dates.add(date)
        date = date.plus(1, DateTimeUnit.DAY)
    }
    return dates
}

private fun darkDaySceneX(
    index: Int,
    count: Int,
): Int = if (count <= 1) 0 else index * DAY_SCENE_WIDTH_BASIS_POINTS / (count - 1)

internal fun darkMaskedDaySceneModel(month: YearMonth): DaySceneModel {
    val dates = darkDaysInMonth(month)
    return DaySceneModel(
        month = month,
        currency = null,
        points =
            dates.mapIndexed { index, date ->
                DayScenePoint(
                    date = date,
                    dayOfMonth = date.dayOfMonth,
                    xBasisPoints = darkDaySceneX(index, dates.size),
                    heightBasisPoints = DARK_DAY_SCENE_PRIVACY_HEIGHTS[index % DARK_DAY_SCENE_PRIVACY_HEIGHTS.size],
                )
            },
        isPrivacyStatic = true,
    )
}

internal fun darkVisibleDaySceneModel(
    month: YearMonth,
    daySummaries: List<DarkLedgerDaySummary>,
    currency: CurrencyUnit?,
): DaySceneModel {
    val dates = darkDaysInMonth(month)
    val byDate = daySummaries.associateBy { it.date }
    val values =
        dates.map { date ->
            val netExpense =
                if (currency == null) {
                    0L
                } else {
                    byDate[date]?.currencies?.firstOrNull { row -> row.currency == currency }?.netExpenseMinorUnits ?: 0L
                }
            // Refunds/negative net expense keep the baseline instead of dipping below it.
            if (netExpense > 0L) netExpense else 0L
        }
    val maxValue = values.maxOrNull() ?: 0L
    return DaySceneModel(
        month = month,
        currency = currency,
        points =
            dates.mapIndexed { index, date ->
                DayScenePoint(
                    date = date,
                    dayOfMonth = date.dayOfMonth,
                    xBasisPoints = darkDaySceneX(index, dates.size),
                    heightBasisPoints = if (maxValue <= 0L || values[index] <= 0L) 0 else darkScaleToBasisPoints(values[index], maxValue),
                )
            },
        isPrivacyStatic = false,
    )
}

/** Single privacy gate: the masked branch never reads summaries or currency amounts. */
internal fun darkDaySceneModel(
    month: YearMonth,
    daySummaries: List<DarkLedgerDaySummary>,
    currency: CurrencyUnit?,
    masked: Boolean,
): DaySceneModel =
    if (masked) {
        darkMaskedDaySceneModel(month)
    } else {
        darkVisibleDaySceneModel(month, daySummaries, currency)
    }

/**
 * Exact floor(value * 10000 / max) for non-negative Longs without overflowing (128-bit comparison
 * of the cross-multiplied products). Zero division is impossible: max <= 0 short-circuits to 0.
 */
internal fun darkScaleToBasisPoints(
    value: Long,
    max: Long,
): Int {
    if (value <= 0L || max <= 0L) return 0
    if (value >= max) return DAY_SCENE_HEIGHT_BASIS_POINTS
    var low = 0
    var high = DAY_SCENE_HEIGHT_BASIS_POINTS
    while (low < high) {
        val mid = (low + high + 1) / 2
        if (darkProductLessOrEqual(mid.toLong(), max, value, DAY_SCENE_HEIGHT_BASIS_POINTS.toLong())) {
            low = mid
        } else {
            high = mid - 1
        }
    }
    return low
}

private fun darkUnsignedProductHighLow(
    a: Long,
    b: Long,
): Pair<ULong, ULong> {
    val aHi = (a ushr 32).toULong()
    val aLo = (a and 0xFFFF_FFFFL).toULong()
    val bHi = (b ushr 32).toULong()
    val bLo = (b and 0xFFFF_FFFFL).toULong()
    val p0 = aLo * bLo
    val p1 = aLo * bHi + aHi * bLo
    val p2 = aHi * bHi
    val loBefore = p1 shl 32
    val lo = p0 + loBefore
    val carry = if (lo < p0) 1uL else 0uL
    val hi = p2 + (p1 shr 32) + carry
    return hi to lo
}

private fun darkProductLessOrEqual(
    a: Long,
    b: Long,
    c: Long,
    d: Long,
): Boolean {
    val (hiLeft, loLeft) = darkUnsignedProductHighLow(a, b)
    val (hiRight, loRight) = darkUnsignedProductHighLow(c, d)
    return hiLeft < hiRight || (hiLeft == hiRight && loLeft <= loRight)
}

/** Sun marker for [previewDate] while it belongs to the loaded month; masked scenes never show it. */
internal fun darkDaySceneSun(
    model: DaySceneModel,
    previewDate: LocalDate,
): DaySceneSun? {
    if (model.isPrivacyStatic) return null
    val point = model.points.firstOrNull { it.date == previewDate } ?: return null
    return DaySceneSun(
        date = previewDate,
        xBasisPoints = point.xBasisPoints,
        yBasisPoints = point.heightBasisPoints,
    )
}

// ---------------------------------------------------------------- mountain appearance

internal const val DARK_MOUNTAIN_DEFAULT_HEIGHT_BASIS_POINTS: Int = 3700
internal const val DARK_MOUNTAIN_MIN_HEIGHT_BASIS_POINTS: Int = 2400
internal const val DARK_MOUNTAIN_MAX_HEIGHT_BASIS_POINTS: Int = 5600
internal const val DARK_MOUNTAIN_COMPACT_SCREEN_HEIGHT_DP: Float = 640f
internal const val DARK_MOUNTAIN_COMPACT_MAX_HEIGHT_BASIS_POINTS: Int = 3000

/** Durable mountain-scene appearance: saved only after a collapse toggle or height gesture ends. */
internal data class DarkMountainAppearance(
    val collapsed: Boolean = false,
    val heightBasisPoints: Int = DARK_MOUNTAIN_DEFAULT_HEIGHT_BASIS_POINTS,
)

internal fun darkMountainClampHeightBasisPoints(basisPoints: Int): Int = basisPoints.coerceIn(DARK_MOUNTAIN_MIN_HEIGHT_BASIS_POINTS, DARK_MOUNTAIN_MAX_HEIGHT_BASIS_POINTS)

internal fun darkMountainAppearanceEncode(appearance: DarkMountainAppearance): String = "v1.${if (appearance.collapsed) "collapsed" else "expanded"}.${darkMountainClampHeightBasisPoints(appearance.heightBasisPoints)}"

/** Fail-closed decode: any malformed or out-of-range token returns the default appearance. */
internal fun darkMountainAppearanceDecode(encoded: String?): DarkMountainAppearance {
    val parts = encoded?.split('.') ?: return DarkMountainAppearance()
    if (parts.size != 3 || parts[0] != "v1") return DarkMountainAppearance()
    val collapsed =
        when (parts[1]) {
            "collapsed" -> true
            "expanded" -> false
            else -> return DarkMountainAppearance()
        }
    val height = parts[2].toIntOrNull() ?: return DarkMountainAppearance()
    if (height !in DARK_MOUNTAIN_MIN_HEIGHT_BASIS_POINTS..DARK_MOUNTAIN_MAX_HEIGHT_BASIS_POINTS) {
        return DarkMountainAppearance()
    }
    return DarkMountainAppearance(collapsed = collapsed, heightBasisPoints = height)
}

/** Converts a vertical drag delta in pixels to dp; dragging downward is positive. */
internal fun darkMountainDragDownDp(
    totalDyPx: Float,
    density: Float,
): Float = if (density <= 0f || !density.isFinite()) 0f else totalDyPx / density

/**
 * Fractional basis-point resize clamped to the allowed band; layout-only float arithmetic.
 * [draggedDownDp] is positive when the bottom handle moves downward, which grows the scene.
 */
internal fun darkMountainResizeBasisPoints(
    startBasisPoints: Int,
    draggedDownDp: Float,
    availableHeightDp: Float,
): Int {
    if (availableHeightDp <= 0f) return darkMountainClampHeightBasisPoints(startBasisPoints)
    val deltaBasisPoints = ((draggedDownDp / availableHeightDp) * 10_000f).toInt()
    return darkMountainClampHeightBasisPoints(startBasisPoints + deltaBasisPoints)
}

internal fun darkMountainDefaultHeightDp(
    availableHeightDp: Float,
    appearance: DarkMountainAppearance = DarkMountainAppearance(),
): Float {
    if (appearance.collapsed) return 0f
    val compact = availableHeightDp < DARK_MOUNTAIN_COMPACT_SCREEN_HEIGHT_DP
    val storedHeight = darkMountainClampHeightBasisPoints(appearance.heightBasisPoints)
    val heightBasisPoints = if (compact) minOf(storedHeight, DARK_MOUNTAIN_COMPACT_MAX_HEIGHT_BASIS_POINTS) else storedHeight
    val minHeightDp = if (compact) 96f else 120f
    return (availableHeightDp * heightBasisPoints / 10_000f).coerceAtLeast(minHeightDp)
}
