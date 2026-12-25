package com.unifiedledger.ui.shell

import androidx.compose.foundation.lazy.LazyListScope
import com.unifiedledger.ui.theme.DarkLedgerTheme

internal fun LazyListScope.darkInsightsReportItems(
    controller: DarkInsightsController,
    data: DarkInsightsReportData,
    showMonthly: Boolean,
    onManageBudget: () -> Unit,
) {
    item(key = "insights-summary") {
        DarkInsightsSummaryCard(
            data = data,
            budgetProgress = controller.budgetProgress,
        )
    }
    if (data.isEmpty) {
        item(key = "insights-empty") {
            DarkInsightsMessageCard(
                text = darkInsightsEmptyText(data),
                barColor = DarkLedgerTheme.colors.accent,
            )
        }
    }
    if (showMonthly) {
        item(key = "insights-budget") {
            DarkInsightsBudgetSection(
                budgetLoading = controller.budgetLoading,
                budgetProgress = controller.budgetProgress,
                budgetAvailable = controller.budgetSurfaceAvailable,
                onManageBudget = onManageBudget,
            )
        }
        item(key = "insights-trend") {
            DarkInsightsTrendSection(
                trendLoading = controller.trendLoading,
                trendResult = controller.trendResult,
                trendSurfaceAvailable = controller.trendSurfaceAvailable,
                onRetryTrend = controller::retryTrend,
            )
        }
    }
    if (data.isEmpty) return
    item(key = "insights-expense-categories") {
        DarkInsightsCategorySection(
            title = "支出分类",
            categories = data.expenseCategories,
            uncategorized = data.uncategorizedExpenseTotals,
        )
    }
    item(key = "insights-income-categories") {
        DarkInsightsCategorySection(
            title = "收入分类",
            categories = data.incomeCategories,
            uncategorized = data.uncategorizedIncomeTotals,
        )
    }
}
