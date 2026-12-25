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
import com.unifiedledger.ui.p806ReportFutureMarkerText
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkInsightsSummaryCard(
    data: DarkInsightsReportData,
    budgetProgress: DarkBudgetProgress?,
) {
    val colors = DarkLedgerTheme.colors
    val warning = darkInsightsSummaryWarning(data, budgetProgress)
    DarkInsightsStripedCard(barColor = if (warning) colors.signal else colors.accent) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "洞察摘要",
                color = colors.muted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = darkInsightsTransactionCountText(data),
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        p806ReportFutureMarkerText(data.futureTransactionCount)?.let { marker ->
            Text(
                text = marker,
                color = colors.faint,
                fontSize = 11.sp,
            )
        }
        if (data.currencies.isEmpty()) {
            DarkInsightsNoPeriodSummaryBlock()
        } else {
            data.currencies.forEach { row -> DarkInsightsCurrencySummaryBlock(row) }
        }
        if (!data.hasNoPeriod) {
            Text(
                text = "净支出已含退款；日均按期间完整自然日数计算。",
                color = colors.faint,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun DarkInsightsNoPeriodSummaryBlock() {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "统计期间",
            color = colors.muted,
            fontSize = 12.sp,
        )
        Text(
            text = DARK_INSIGHTS_NOT_AVAILABLE_TEXT,
            color = colors.ink,
            fontSize = 26.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "常规收入 $DARK_INSIGHTS_NOT_AVAILABLE_TEXT",
                color = colors.ink2,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "净支出 $DARK_INSIGHTS_NOT_AVAILABLE_TEXT",
                color = colors.ink2,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "结余 $DARK_INSIGHTS_NOT_AVAILABLE_TEXT",
                color = colors.ink2,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "日均 $DARK_INSIGHTS_NOT_AVAILABLE_TEXT",
                color = colors.ink2,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DarkInsightsCurrencySummaryBlock(row: DarkInsightsCurrencySummary) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "${row.currency.code} 结余",
            color = colors.muted,
            fontSize = 12.sp,
        )
        Text(
            text = darkDisplayAmount(row.balanceValueText, masked),
            style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
            color = if (row.isNegativeBalance) colors.signal else colors.ink,
            fontSize = 26.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = darkDisplayAmount(row.incomeLineText, masked),
                style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
                color = colors.ink2,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = darkDisplayAmount(row.netExpenseLineText, masked),
                style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
                color = colors.ink2,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = darkDisplayAmount(row.dailyAverageLineText, masked),
                style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
                color = colors.ink2,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "笔数 ${row.transactionCount}",
                style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
                color = colors.muted,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
