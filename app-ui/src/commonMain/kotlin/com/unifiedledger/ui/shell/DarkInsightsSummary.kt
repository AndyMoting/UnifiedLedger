package com.unifiedledger.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.p806ReportFutureMarkerText
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkInsightsSummaryCard(
    data: DarkInsightsReportData,
) {
    val colors = DarkLedgerTheme.colors
    DarkInsightsCard {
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
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "统计期间",
                color = colors.muted,
                fontSize = 12.sp,
            )
            DarkInsightsInlinePrivacyToggle()
        }
        Text(
            text = DARK_INSIGHTS_NOT_AVAILABLE_TEXT,
            style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
            color = colors.ink,
            fontSize = 30.sp,
            fontWeight = FontWeight.SemiBold,
        )
        DarkInsightsSummaryStatRow(
            income = DARK_INSIGHTS_NOT_AVAILABLE_TEXT,
            balance = DARK_INSIGHTS_NOT_AVAILABLE_TEXT,
            dailyAverage = DARK_INSIGHTS_NOT_AVAILABLE_TEXT,
        )
    }
}

@Composable
private fun DarkInsightsCurrencySummaryBlock(row: DarkInsightsCurrencySummary) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    val netExpenseText = darkDisplayAmount(darkInsightsAmountText(row.netExpenseMinorUnits, row.currency), masked)
    val incomeText = darkDisplayAmount(darkInsightsAmountText(row.ordinaryIncomeMinorUnits, row.currency), masked)
    val balanceText = darkDisplayAmount(row.balanceValueText, masked)
    val dailyAverageText =
        darkDisplayAmount(
            row.dailyAverageMinorUnits?.let { average -> darkInsightsAmountText(average, row.currency) }
                ?: DARK_INSIGHTS_NOT_AVAILABLE_TEXT,
            masked,
        )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "${row.currency.code} 净支出",
                color = colors.muted,
                fontSize = 12.sp,
            )
            DarkInsightsInlinePrivacyToggle()
        }
        Text(
            text = netExpenseText,
            style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
            color = colors.ink,
            fontSize = 30.sp,
            fontWeight = FontWeight.SemiBold,
        )
        DarkInsightsSummaryStatRow(
            income = incomeText,
            balance = balanceText,
            balanceIsNegative = row.isNegativeBalance,
            dailyAverage = dailyAverageText,
        )
    }
}

@Composable
private fun DarkInsightsSummaryStatRow(
    income: String,
    balance: String,
    dailyAverage: String,
    balanceIsNegative: Boolean = false,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DarkInsightsSummaryStat(label = "收入", value = income, valueColor = colors.ink2, modifier = Modifier.weight(1f))
        DarkInsightsSummaryStat(
            label = "结余",
            value = balance,
            valueColor = if (balanceIsNegative) colors.signal else colors.ink2,
            modifier = Modifier.weight(1f),
        )
        DarkInsightsSummaryStat(label = "日均", value = dailyAverage, valueColor = colors.ink2, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun DarkInsightsSummaryStat(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            color = colors.muted,
            fontSize = 11.sp,
        )
        Text(
            text = value,
            style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
            color = valueColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/** Subtle inline eye beside the summary KPI label; flips the shared privacy mask preference. */
@Composable
private fun DarkInsightsInlinePrivacyToggle() {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    val preferences = LocalAppearancePreferences.current
    val label = if (masked) DARK_PRIVACY_TOGGLE_SHOW_LABEL else DARK_PRIVACY_TOGGLE_HIDE_LABEL
    Box(
        modifier =
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .clickable(
                    role = Role.Button,
                    onClickLabel = label,
                    onClick = { preferences.setAmountMasked(!masked) },
                ).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (masked) DarkInsightsEyeIcons.EyeOff else DarkInsightsEyeIcons.Eye,
            contentDescription = null,
            tint = if (masked) colors.accentText else colors.faint,
            modifier = Modifier.size(16.dp),
        )
    }
}

private object DarkInsightsEyeIcons {
    val Eye: ImageVector by lazy {
        insightsEyeIcon(
            name = "DarkInsights.Eye",
            pathData =
                "M2.5 12s3.5-6.5 9.5-6.5 9.5 6.5 9.5 6.5-3.5 6.5-9.5 6.5S2.5 12 2.5 12Z " +
                    "M12 14.75a2.75 2.75 0 1 0 0-5.5 2.75 2.75 0 0 0 0 5.5Z",
        )
    }

    val EyeOff: ImageVector by lazy {
        insightsEyeIcon(
            name = "DarkInsights.EyeOff",
            pathData =
                "M3 3l18 18 " +
                    "M10.6 5.1A10.8 10.8 0 0 1 12 5c6 0 9.5 7 9.5 7a17 17 0 0 1-3.1 4.2 " +
                    "M6.4 6.6C3.9 8.4 2.5 12 2.5 12s3.5 7 9.5 7c1.6 0 3-.4 4.2-1 " +
                    "M9.9 9.9a3 3 0 0 0 4.2 4.2",
        )
    }
}

private fun insightsEyeIcon(
    name: String,
    pathData: String,
): ImageVector =
    ImageVector
        .Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            addPath(
                pathData = addPathNodes(pathData),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
