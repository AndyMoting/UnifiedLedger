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
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkInsightsBudgetSection(
    budgetLoading: Boolean,
    budgetState: DarkBudgetReadState,
    budgetAvailable: Boolean,
    onManageBudget: () -> Unit,
    onRetryBudget: () -> Unit = {},
) {
    if (!budgetAvailable && budgetState !is DarkBudgetReadState.Ready && budgetState !is DarkBudgetReadState.Failed) {
        return
    }
    when (budgetState) {
        DarkBudgetReadState.Loading ->
            if (budgetLoading || budgetAvailable) {
                DarkInsightsMessageCard(text = "正在读取预算进度…")
            } else {
                Unit
            }
        DarkBudgetReadState.Unset ->
            if (budgetAvailable) {
                DarkInsightsBudgetUnconfiguredCard(
                    budgetAvailable = budgetAvailable,
                    onManageBudget = onManageBudget,
                )
            } else {
                Unit
            }
        is DarkBudgetReadState.Ready ->
            DarkInsightsBudgetCard(
                budget = budgetState.progress,
                budgetAvailable = budgetAvailable,
                onManageBudget = onManageBudget,
            )
        is DarkBudgetReadState.Failed ->
            // A failed/unavailable budget read is retryable even when the composition root did
            // not advertise the optional budget surface; never hide it or turn it into Unset.
            DarkInsightsBudgetFailedCard(
                message = budgetState.reason,
                onRetry = onRetryBudget,
            )
    }
}

@Composable
private fun DarkInsightsBudgetFailedCard(
    message: String,
    onRetry: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    DarkInsightsCard {
        Text(
            text = "月度预算",
            color = colors.muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = message.ifBlank { DARK_BUDGET_EDITOR_READ_FAILED_MESSAGE },
            color = colors.ink2,
            fontSize = 13.sp,
        )
        DarkInsightsBudgetManageButton(text = DARK_BUDGET_RETRY_LABEL, onClick = onRetry)
    }
}

@Composable
private fun DarkInsightsBudgetUnconfiguredCard(
    budgetAvailable: Boolean,
    onManageBudget: () -> Unit,
) {
    if (LocalAmountMask.current) {
        DarkInsightsMaskedBudgetCard(
            budgetAvailable = budgetAvailable,
            onManageBudget = onManageBudget,
        )
        return
    }
    val colors = DarkLedgerTheme.colors
    DarkInsightsCard {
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
        DarkInsightsBudgetManageButton(text = DARK_BUDGET_UNSET_LABEL, onClick = onManageBudget)
    }
}

@Composable
private fun DarkInsightsBudgetCard(
    budget: DarkBudgetProgress,
    budgetAvailable: Boolean,
    onManageBudget: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    if (masked) {
        // Masked Ready and Unset states render the exact same neutral card: no amount, progress,
        // configured/unset copy, conditional close/action affordance or status color leaks.
        DarkInsightsMaskedBudgetCard(
            budgetAvailable = budgetAvailable,
            onManageBudget = onManageBudget,
        )
        return
    }
    // Replace text/threshold/bar before drawing: masked mode never resolves over-budget colors,
    // stripes, ratio weights or amount strings from the real budget.
    val view = darkBudgetLineView(budget, masked)
    val barBasisPoints = view.barBasisPoints
    val barColor = if (view.overspent) colors.amber else colors.accent
    DarkInsightsCard {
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
        if (view.usedLine != null) {
            Text(
                text = view.usedLine.orEmpty(),
                style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
                color = if (view.overspent) colors.signalText else colors.ink2,
                fontSize = 13.sp,
            )
        }
        QuietBudgetBar(
            basisPoints = barBasisPoints,
            tone = if (view.overspent) QuietBudgetBarTone.Warning else quietBudgetBarToneForBasisPoints(barBasisPoints),
            color = barColor,
            striped = view.overspent,
        )
        view.statusLine?.let { status ->
            Text(
                text = status,
                style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
                color = if (view.overspent) colors.signalText else colors.muted,
                fontSize = 12.sp,
            )
        }
        if (budgetAvailable) {
            DarkInsightsBudgetManageButton(text = "管理预算", onClick = onManageBudget)
        }
    }
}

@Composable
private fun DarkInsightsMaskedBudgetCard(
    budgetAvailable: Boolean,
    onManageBudget: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    DarkInsightsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "月度预算",
                color = colors.muted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = DARK_BUDGET_MASKED_VALUE,
            color = colors.ink2,
            fontSize = 13.sp,
        )
        QuietBudgetBar(
            basisPoints = 0,
            tone = QuietBudgetBarTone.Accent,
            color = colors.muted.copy(alpha = 0.55f),
            striped = false,
        )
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
    val shape = RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(48.dp)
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
