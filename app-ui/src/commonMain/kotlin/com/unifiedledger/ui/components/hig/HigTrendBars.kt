package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.MonthlyTrend
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.theme.LocalUiTokens

/** §6.3/§9.22 趋势柱：容器高 136、gap 12、柱最大宽 28、圆角 6. */
private val HIG_TREND_CONTAINER_HEIGHT = 136.dp
private val HIG_TREND_GAP = 12.dp
private val HIG_TREND_BAR_MAX_WIDTH = 28.dp
private val HIG_TREND_BAR_RADIUS = 6.dp

/** The spec's 「净支出」 word, reused from the existing trend line (`trendMonthLineText`). */
internal const val HIG_TREND_NET_EXPENSE_LABEL: String = "净支出"

/**
 * One §9.22 trend bar: the short month label under it, the bar's length as a DISPLAY ratio of the
 * window's largest magnitude, whether it is the current (last) month, and the masked sentence the
 * chart announces.
 */
internal data class HigTrendBar(
    val label: String,
    val fraction: Float,
    val current: Boolean,
    val description: String,
)

/** The exact magnitude of a signed minor-unit value; `Long.MIN_VALUE` keeps its own magnitude. */
internal fun higTrendMagnitude(minorUnits: Long): Long =
    when {
        minorUnits == Long.MIN_VALUE -> Long.MAX_VALUE
        minorUnits < 0L -> -minorUnits
        else -> minorUnits
    }

/** One bar's amount text: the existing `formatMinorUnits` plus the currency code (no new formatting). */
internal fun higTrendAmountText(
    minorUnits: Long,
    currency: CurrencyUnit,
): String = formatMinorUnits(minorUnits, currency.precision) + " " + currency.code

/** The announced sentence of one month: the month plus its masked net expense. */
internal fun higTrendBarDescription(
    monthLabel: String,
    amountText: String,
): String = "$monthLabel：$HIG_TREND_NET_EXPENSE_LABEL $amountText"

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
    return months.mapIndexed { index, activity ->
        val value = values[index]
        HigTrendBar(
            // §9.22 标签 caption1 label2: the short month number, the year stays in the announced sentence.
            label = (activity.month.month.ordinal + 1).toString(),
            fraction = (higTrendMagnitude(value).toFloat() / peak.toFloat()).coerceIn(0f, 1f),
            current = activity.month == selected,
            description =
                higTrendBarDescription(
                    monthLabel = activity.month.toString(),
                    amountText = higMaskedAmount(higTrendAmountText(value, currency), masked),
                ),
        )
    }
}

/**
 * §9.22's trend bars: a 136-high container with a 12dp gap, bars at most 28 wide with radius 6 in
 * `fill1` (the current month in `tint`), each month's short label in `caption1 label2` under its bar.
 *
 * A zero month keeps its slot and paints no bar (its height is the ratio itself), so the twelve
 * columns stay aligned with the labels. The chart is ONE semantics node whose sentence joins the
 * per-month masked lines, so an amount can never be announced where the chart shows nothing.
 */
@Composable
internal fun HigTrendBars(
    bars: List<HigTrendBar>,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUiTokens.current
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(HIG_TREND_CONTAINER_HEIGHT)
                .semantics { contentDescription = bars.joinToString("；") { bar -> bar.description } },
        horizontalArrangement = Arrangement.spacedBy(HIG_TREND_GAP),
        verticalAlignment = Alignment.Bottom,
    ) {
        bars.forEach { bar ->
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        Modifier
                            .widthIn(max = HIG_TREND_BAR_MAX_WIDTH)
                            .fillMaxWidth()
                            .fillMaxHeight(bar.fraction.coerceIn(0f, 1f))
                            .clip(RoundedCornerShape(HIG_TREND_BAR_RADIUS))
                            .background(if (bar.current) tokens.tint else tokens.fill1),
                    )
                }
                Text(text = bar.label, style = tokens.type.caption1, color = tokens.label2, maxLines = 1)
            }
        }
    }
}
