package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkInsightsTrendSection(
    trendLoading: Boolean,
    trendResult: DarkInsightsTrendResult?,
    trendSurfaceAvailable: Boolean,
    onRetryTrend: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    when {
        trendResult is DarkInsightsTrendResult.Ready -> DarkInsightsTrendCard(trendResult.data)
        trendResult is DarkInsightsTrendResult.Failed ->
            DarkInsightsFailedCard(
                message = trendResult.message,
                barColor = colors.signal,
                onRetry = onRetryTrend,
            )
        trendResult is DarkInsightsTrendResult.Unavailable ->
            if (trendSurfaceAvailable) {
                DarkInsightsFailedCard(
                    message = DARK_INSIGHTS_TREND_UNAVAILABLE_MESSAGE,
                    barColor = colors.accent,
                    onRetry = onRetryTrend,
                )
            } else {
                DarkInsightsMessageCard(
                    text = DARK_INSIGHTS_TREND_UNAVAILABLE_MESSAGE,
                    barColor = colors.accent,
                )
            }
        trendLoading ->
            DarkInsightsMessageCard(
                text = "正在读取近月趋势…",
                barColor = colors.accent,
            )
        else -> Unit
    }
}

@Composable
private fun DarkInsightsTrendCard(data: DarkInsightsTrendData) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    DarkInsightsStripedCard(barColor = colors.accent) {
        Text(
            text = "近月趋势",
            color = colors.muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        if (data.isEmpty) {
            Text(
                text = "近月暂无趋势数据。",
                color = colors.ink2,
                fontSize = 13.sp,
            )
        } else if (!darkShouldRenderChartData(masked)) {
            DarkPrivacyChartPlaceholder(title = "近月净支出趋势")
        } else {
            data.series.forEach { series ->
                if (!series.isEmpty) {
                    DarkInsightsTrendSeriesBlock(series)
                }
            }
        }
    }
}

@Composable
private fun DarkInsightsTrendSeriesBlock(series: DarkInsightsTrendSeries) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    val maxMagnitude = series.maxNetExpenseMagnitude
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "${series.currency.code} 净支出趋势",
            color = colors.muted,
            fontSize = 12.sp,
        )
        series.points.forEach { point ->
            val weight = darkInsightsRatioWeight(point.netExpenseMinorUnits, maxMagnitude)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = darkInsightsTrendMonthLabel(point.month),
                        color = colors.ink2,
                        fontSize = 11.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = darkDisplayAmount(point.netExpenseText, masked),
                        style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
                        color = colors.ink2,
                        fontSize = 11.sp,
                    )
                }
                DarkInsightsRatioBar(
                    weight = weight,
                    color = colors.accent.copy(alpha = darkInsightsAlphaTier(weight)),
                    trackColor = colors.accent.copy(alpha = 0.14f),
                )
            }
        }
    }
}
