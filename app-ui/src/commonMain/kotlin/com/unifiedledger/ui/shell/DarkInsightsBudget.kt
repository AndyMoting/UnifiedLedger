package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkInsightsBudgetSection(
    budgetLoading: Boolean,
    budgetProgress: DarkBudgetProgress?,
    budgetAvailable: Boolean,
    onManageBudget: () -> Unit,
) {
    when {
        budgetProgress != null ->
            DarkInsightsBudgetCard(
                budget = budgetProgress,
                budgetAvailable = budgetAvailable,
                onManageBudget = onManageBudget,
            )
        budgetLoading ->
            DarkInsightsMessageCard(
                text = "正在读取预算进度…",
                barColor = DarkLedgerTheme.colors.accent,
            )
        budgetAvailable -> DarkInsightsBudgetUnconfiguredCard(onManageBudget = onManageBudget)
        else -> Unit
    }
}

@Composable
private fun DarkInsightsBudgetUnconfiguredCard(onManageBudget: () -> Unit) {
    val colors = DarkLedgerTheme.colors
    DarkInsightsStripedCard(barColor = colors.accent) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "月度预算",
                color = colors.muted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "未设置",
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        Text(
            text = "本月还没设预算",
            color = colors.ink2,
            fontSize = 13.sp,
        )
        DarkInsightsBudgetManageButton(text = "设置预算", onClick = onManageBudget)
    }
}

@Composable
private fun DarkInsightsBudgetCard(
    budget: DarkBudgetProgress,
    budgetAvailable: Boolean,
    onManageBudget: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val overspent = budget.isOverspent
    DarkInsightsStripedCard(barColor = if (overspent) colors.signal else colors.accent) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "月度预算",
                color = colors.muted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = budget.currency.code,
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        Text(
            text = darkInsightsBudgetUsedText(budget),
            style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
            color = if (overspent) colors.signal else colors.ink2,
            fontSize = 13.sp,
        )
        DarkInsightsRatioBar(
            weight = darkInsightsBudgetUsedWeight(budget.netExpenseMinorUnits, budget.limitMinorUnits),
            color = if (overspent) colors.signal else colors.accent,
            trackColor = (if (overspent) colors.signal else colors.accent).copy(alpha = 0.14f),
        )
        darkInsightsBudgetStatusText(budget)?.let { status ->
            Text(
                text = status,
                style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
                color = if (overspent) colors.signal else colors.muted,
                fontSize = 12.sp,
            )
        }
        if (budgetAvailable) {
            DarkInsightsBudgetManageButton(text = "管理预算", onClick = onManageBudget)
        }
    }
}

@Composable
private fun DarkInsightsBudgetManageButton(
    text: String,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, colors.line2, shape)
                .clickable(role = Role.Button, onClickLabel = text, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = colors.accentText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
