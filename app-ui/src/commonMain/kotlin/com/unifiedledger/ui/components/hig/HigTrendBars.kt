package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.MonthlyTrend
import com.unifiedledger.application.presentationAmountText
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.theme.LocalUiTokens
import kotlinx.datetime.YearMonth

/** §6.3/§9.22 趋势柱：容器高 136、gap 12、柱最大宽 28、圆角 6. */
private val HIG_TREND_CONTAINER_HEIGHT = 136.dp
private val HIG_TREND_GAP = 12.dp
private val HIG_TREND_BAR_MAX_WIDTH = 28.dp
private val HIG_TREND_BAR_RADIUS = 6.dp

/** 纵轴刻度列宽与柱顶数值的最大展示宽（窄设备上裁剪而不挤爆相邻柱）. */
private val HIG_TREND_AXIS_WIDTH = 48.dp
private val HIG_TREND_VALUE_MAX_WIDTH = 44.dp

/** 纵轴分成 3 段（0、1/3、2/3、1 共 4 条浅网格线与刻度）. */
private const val HIG_TREND_AXIS_INTERVALS = 3L

/** The spec's 「净支出」 word, reused from the existing trend line (`trendMonthLineText`). */
internal const val HIG_TREND_NET_EXPENSE_LABEL: String = "净支出"

/** The multi-currency fallback day/cell word (calendar uses it too). */
internal const val HIG_MULTI_CURRENCY_TEXT: String = "多币种"

/**
 * One §9.22 trend bar: the short month label under it, the bar's length as a DISPLAY ratio of the
 * window's largest magnitude, whether it is the current (last) month, and the masked sentence the
 * chart announces. [minorUnits] keeps the exact signed amount for axis/value projection and
 * [valueText] is the masked compact value shown above the selected bar (no currency code: the axis
 * is single-currency).
 */
internal data class HigTrendBar(
    val label: String,
    val fraction: Float,
    val current: Boolean,
    val description: String,
    val minorUnits: Long = 0L,
    val valueText: String = "",
)

/** One horizontal axis tick: exact non-negative minor units, formatted text and its 0..1 height ratio. */
internal data class HigTrendTick(
    val value: Long,
    val text: String,
    val fraction: Float,
)

/** The exact magnitude of a signed minor-unit value; `Long.MIN_VALUE` keeps its own magnitude. */
internal fun higTrendMagnitude(minorUnits: Long): Long =
    when {
        minorUnits == Long.MIN_VALUE -> Long.MAX_VALUE
        minorUnits < 0L -> -minorUnits
        else -> minorUnits
    }

/** One bar's amount text: the unified exact `金额 + 空格 + 币种代码` projection. */
internal fun higTrendAmountText(
    minorUnits: Long,
    currency: CurrencyUnit,
): String = presentationAmountText(minorUnits, currency)

/** The announced sentence of one month: the month plus its masked net expense. */
internal fun higTrendBarDescription(
    monthLabel: String,
    amountText: String,
): String = "$monthLabel：$HIG_TREND_NET_EXPENSE_LABEL $amountText"

/**
 * The horizontal axis label of one month: when the window crosses a year boundary every label uses
 * `yy/M` (e.g. `25/12`, `26/1`); inside one year the plain `M月` keeps it short and unambiguous.
 */
internal fun higTrendMonthAxisLabel(
    month: YearMonth,
    crossYear: Boolean,
): String {
    val monthNumber = month.month.ordinal + 1
    return if (crossYear) {
        val twoDigitYear = (month.year % 100).toString().padStart(2, '0')
        "$twoDigitYear/$monthNumber"
    } else {
        "$monthNumber" + "月"
    }
}

/** Rounds a positive raw step up to the next 1/2/5 × 10^n value, overflow-safe for every `Long`. */
internal fun higTrendNiceStepCeil(raw: Long): Long {
    if (raw <= 1L) return 1L
    var power = 1L
    while (power <= Long.MAX_VALUE / 10L && power * 10L <= raw) {
        power *= 10L
    }
    val twice = if (power > Long.MAX_VALUE / 2L) Long.MAX_VALUE else power * 2L
    val fiveTimes = if (power > Long.MAX_VALUE / 5L) Long.MAX_VALUE else power * 5L
    return when {
        raw <= power -> power
        raw <= twice -> twice
        raw <= fiveTimes -> fiveTimes
        power <= Long.MAX_VALUE / 10L -> power * 10L
        else -> Long.MAX_VALUE
    }
}

/**
 * 3–4 horizontal grid ticks (0-based, ascending) for a window whose largest magnitude is
 * [peakMinorUnits]. The step is computed entirely in `Long` minor units (never binary floating
 * point) and saturated at the extreme ends so `Long.MIN_VALUE`/`Long.MAX_VALUE` never overflow.
 * [masked] applies the unified mask at this single text point, and formatting reuses
 * `formatMinorUnits`.
 */
internal fun higTrendAxisTicks(
    peakMinorUnits: Long,
    precision: Int,
    masked: Boolean,
): List<HigTrendTick> {
    if (peakMinorUnits <= 0L) return emptyList()
    val raw =
        peakMinorUnits / HIG_TREND_AXIS_INTERVALS +
            if (peakMinorUnits % HIG_TREND_AXIS_INTERVALS != 0L) 1L else 0L
    val step = higTrendNiceStepCeil(raw)
    if (step <= 0L || step > Long.MAX_VALUE / HIG_TREND_AXIS_INTERVALS) {
        // Extreme magnitude: fall back to a two-tick axis that still covers the peak without overflow.
        val top = peakMinorUnits
        return listOf(
            HigTrendTick(0L, higMaskedAmount(formatMinorUnits(0L, precision), masked), 0f),
            HigTrendTick(top, higMaskedAmount(formatMinorUnits(top, precision), masked), 1f),
        )
    }
    val top = step * HIG_TREND_AXIS_INTERVALS
    return (0..HIG_TREND_AXIS_INTERVALS.toInt()).map { index ->
        val value = step * index.toLong()
        HigTrendTick(
            value = value,
            text = higMaskedAmount(formatMinorUnits(value, precision), masked),
            fraction = value.toFloat() / top.toFloat(),
        )
    }
}

/**
 * Whether a trend window carries any movement at all. An all-zero/empty window (an empty ledger)
 * is not drawn as twelve empty rows — the caller keeps its concise empty state instead.
 */
internal fun higTrendHasMovement(trend: MonthlyTrend?): Boolean {
    if (trend == null) return false
    return trend.months.any { activity ->
        activity.currencies.any { row ->
            row.transactionCount > 0 ||
                row.ordinaryIncomeMinorUnits != 0L ||
                row.netExpenseMinorUnits != 0L ||
                row.positiveExpenseMinorUnits != 0L ||
                row.refundMinorUnits != 0L
        } ||
            activity.expenseCategories.isNotEmpty() ||
            activity.incomeCategories.isNotEmpty()
    }
}

/**
 * The bars of one trend window on the LEDGER'S configured currency (D-S3-3-5: 币种轴 = 账本配置币种).
 *
 * Fail-closed in three ways, each stated rather than guessed: no configured currency (`null`) draws
 * nothing, a month with no row for that currency draws nothing (a partial axis is not an axis), and a
 * window whose largest magnitude is zero draws nothing. In every one of those cases the caller keeps
 * the existing per-month TEXT total instead of inventing a bar — currencies are never placed side by
 * side on this axis (D-120).
 */
internal fun higTrendBarSeries(
    trend: MonthlyTrend?,
    currency: CurrencyUnit?,
    masked: Boolean,
    highlightMonth: kotlinx.datetime.YearMonth? = null,
): List<HigTrendBar> {
    if (trend == null || currency == null) return emptyList()
    val months = trend.months
    if (months.isEmpty()) return emptyList()
    val values = ArrayList<Long>(months.size)
    for (activity in months) {
        val row = activity.currencies.firstOrNull { row -> row.currency == currency } ?: return emptyList()
        values.add(row.netExpenseMinorUnits)
    }
    val peak = values.maxOf { value -> higTrendMagnitude(value) }
    if (peak == 0L) return emptyList()
    val selected = highlightMonth ?: months.last().month
    val crossYear = months.map { activity -> activity.month.year }.distinct().size > 1
    return months.mapIndexed { index, activity ->
        val value = values[index]
        HigTrendBar(
            label = higTrendMonthAxisLabel(activity.month, crossYear),
            fraction = (higTrendMagnitude(value).toFloat() / peak.toFloat()).coerceIn(0f, 1f),
            current = activity.month == selected,
            description =
                higTrendBarDescription(
                    monthLabel = activity.month.toString(),
                    amountText = higMaskedAmount(higTrendAmountText(value, currency), masked),
                ),
            minorUnits = value,
            valueText = higMaskedAmount(formatMinorUnits(value, currency.precision), masked),
        )
    }
}

/**
 * §9.22's trend bars: a 136-high container with a 12dp gap, bars at most 28 wide with radius 6 in
 * `fill1` (the selected month in `tint`), each month's short label in `caption1 label2` under its bar.
 *
 * A zero month keeps its slot and paints no bar (its height is the ratio itself), so the columns stay
 * aligned with the labels. Only the selected bar paints its exact value at its top (the highlight month
 * by default; tapping another bar switches the selection) so twelve bars never crowd the axis. A zero
 * month keeps its slot. When [axisTicks] is present four浅 grid lines and left-side exact `Long`
 * minor-unit labels are drawn. The chart is ONE semantics node whose sentence joins the per-month masked
 * lines, so an amount can never be announced where the chart shows nothing.
 */
@Composable
internal fun HigTrendBars(
    bars: List<HigTrendBar>,
    modifier: Modifier = Modifier,
    axisTicks: List<HigTrendTick> = emptyList(),
) {
    val tokens = LocalUiTokens.current
    var selectedIndex by remember(bars) {
        mutableStateOf(bars.indexOfFirst { bar -> bar.current }.takeIf { index -> index >= 0 } ?: bars.lastIndex)
    }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(HIG_TREND_CONTAINER_HEIGHT)
                .semantics { contentDescription = bars.joinToString("；") { bar -> bar.description } },
        horizontalArrangement = Arrangement.spacedBy(HIG_TREND_GAP),
        verticalAlignment = Alignment.Bottom,
    ) {
        if (axisTicks.isNotEmpty()) {
            Box(Modifier.width(HIG_TREND_AXIS_WIDTH).fillMaxHeight()) {
                axisTicks.forEach { tick ->
                    Text(
                        text = tick.text,
                        style = tokens.type.caption2,
                        color = tokens.label2,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.align(BiasAlignment(-1f, 2f * tick.fraction - 1f)),
                    )
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Box(Modifier.fillMaxWidth().weight(1f)) {
                axisTicks.forEach { tick ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .align(BiasAlignment(0f, 2f * tick.fraction - 1f))
                            .background(tokens.separator),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(HIG_TREND_GAP),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    bars.forEachIndexed { index, bar ->
                        val selected = index == selectedIndex
                        Box(
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable(onClickLabel = bar.description) { selectedIndex = index },
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Box(
                                Modifier
                                    .widthIn(max = HIG_TREND_BAR_MAX_WIDTH)
                                    .fillMaxWidth()
                                    .fillMaxHeight(bar.fraction.coerceIn(0f, 1f))
                                    .clip(RoundedCornerShape(HIG_TREND_BAR_RADIUS))
                                    .background(if (selected) tokens.tint else tokens.fill1),
                            )
                            if (selected && bar.valueText.isNotEmpty()) {
                                Box(
                                    modifier =
                                        Modifier
                                            .widthIn(max = HIG_TREND_VALUE_MAX_WIDTH)
                                            .fillMaxWidth()
                                            .fillMaxHeight(bar.fraction.coerceIn(0f, 1f)),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    Text(
                                        text = bar.valueText,
                                        style = tokens.type.caption2,
                                        color = tokens.label,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HIG_TREND_GAP),
            ) {
                bars.forEach { bar ->
                    Text(
                        text = bar.label,
                        style = tokens.type.caption1,
                        color = tokens.label2,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
