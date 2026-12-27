package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
    when {
        trendResult is DarkInsightsTrendResult.Ready -> DarkInsightsTrendCard(trendResult.data)
        trendResult is DarkInsightsTrendResult.Failed ->
            DarkInsightsFailedCard(
                message = trendResult.message,
                onRetry = onRetryTrend,
            )
        trendResult is DarkInsightsTrendResult.Unavailable ->
            if (trendSurfaceAvailable) {
                DarkInsightsFailedCard(
                    message = DARK_INSIGHTS_TREND_UNAVAILABLE_MESSAGE,
                    onRetry = onRetryTrend,
                )
            } else {
                DarkInsightsMessageCard(text = DARK_INSIGHTS_TREND_UNAVAILABLE_MESSAGE)
            }
        trendLoading ->
            DarkInsightsMessageCard(text = "正在读取近月趋势…")
        else -> Unit
    }
}

@Composable
private fun DarkInsightsTrendCard(data: DarkInsightsTrendData) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    DarkInsightsCard {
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
    var selectedIndex by remember(series) { mutableStateOf<Int?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "${series.currency.code} 净支出趋势",
            color = colors.muted,
            fontSize = 12.sp,
        )
        DarkInsightsTrendCrosshairChart(
            series = series,
            selectedIndex = selectedIndex,
            onSelectIndex = { index -> selectedIndex = index },
        )
        series.points.forEachIndexed { index, point ->
            val selected = selectedIndex == index
            val rowShape = RoundedCornerShape(8.dp)
            val rowModifier =
                Modifier
                    .fillMaxWidth()
                    .clip(rowShape)
                    .background(if (selected) colors.surface3 else Color.Transparent)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "选择${darkInsightsTrendMonthLabel(point.month)}",
                    ) {
                        selectedIndex = index
                    }.padding(horizontal = 6.dp, vertical = 4.dp)
                    .semantics {
                        contentDescription = darkTrendPointAccessibilityText(point, selected, masked)
                    }
            Row(
                modifier = rowModifier,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = darkInsightsTrendMonthLabel(point.month),
                    color = if (selected) colors.ink else colors.ink2,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = darkDisplayAmount(point.netExpenseText, masked),
                    style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
                    color = colors.ink2,
                    fontSize = 11.sp,
                )
            }
        }
    }
}
