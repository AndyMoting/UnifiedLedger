package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

/**
 * Theme-aware dashboard content. Only the current theme's visible modules are emitted in the
 * saved layout order; hidden modules never reach a read and the fixed 编辑看板 entry stays
 * available even when every module is hidden.
 */
internal fun LazyListScope.darkInsightsThemeItems(
    controller: DarkInsightsController,
    onEditDashboard: () -> Unit,
    onManageBudget: () -> Unit,
    onRetryBudget: () -> Unit = {},
) {
    when (controller.selectedTheme) {
        DashboardTheme.ASSETS -> {
            item(key = "insights-assets") {
                DarkInsightsAssetsSection(
                    assetsResult = controller.assetsResult,
                    onRetry = controller::retryAssets,
                )
            }
        }
        DashboardTheme.OVERVIEW,
        DashboardTheme.EXPENSE,
        DashboardTheme.INCOME,
        DashboardTheme.BUDGET,
        -> darkInsightsModuleItems(controller, onEditDashboard, onManageBudget, onRetryBudget)
    }
}

private fun LazyListScope.darkInsightsModuleItems(
    controller: DarkInsightsController,
    onEditDashboard: () -> Unit,
    onManageBudget: () -> Unit,
    onRetryBudget: () -> Unit,
) {
    val visibleModules = controller.visibleModules
    if (visibleModules.isEmpty()) {
        item(key = "insights-no-modules") {
            DarkInsightsNoModulesCard(onEditDashboard = onEditDashboard)
        }
        return
    }
    when (controller.selectedTheme) {
        DashboardTheme.OVERVIEW -> {
            for (module in visibleModules) {
                when (module) {
                    DashboardModule.SUMMARY -> darkInsightsSummarySlot(controller)
                    DashboardModule.TREND -> darkInsightsTrendSlot(controller)
                    else -> Unit
                }
            }
        }
        DashboardTheme.EXPENSE,
        DashboardTheme.INCOME,
        -> {
            if (DashboardModule.CATEGORY in visibleModules) {
                darkInsightsCategorySlot(controller)
            }
        }
        DashboardTheme.BUDGET -> {
            if (DashboardModule.BUDGET in visibleModules) {
                item(key = "insights-budget") {
                    DarkInsightsBudgetSection(
                        budgetLoading = controller.budgetLoading,
                        budgetState = controller.budgetState,
                        budgetAvailable = controller.budgetSurfaceAvailable,
                        onManageBudget = onManageBudget,
                        onRetryBudget = onRetryBudget,
                    )
                }
            }
        }
        DashboardTheme.ASSETS -> Unit
    }
}

private fun LazyListScope.darkInsightsSummarySlot(controller: DarkInsightsController) {
    val reportLoading = controller.reportLoading
    val reportResult = controller.reportResult
    if (reportLoading || reportResult == null) {
        item(key = "insights-loading") {
            DarkInsightsMessageCard(text = "正在读取洞察…")
        }
        return
    }
    when (reportResult) {
        is DarkInsightsReportResult.Unavailable ->
            item(key = "insights-unavailable") {
                DarkInsightsReportUnavailableCard(controller)
            }
        is DarkInsightsReportResult.Failed ->
            item(key = "insights-failed") {
                DarkInsightsFailedCard(
                    message = reportResult.message,
                    onRetry = controller::retry,
                )
            }
        is DarkInsightsReportResult.Empty -> {
            item(key = "insights-summary") {
                DarkInsightsSummaryCard(data = reportResult.data)
            }
            if (reportResult.data.isEmpty) {
                item(key = "insights-empty") {
                    DarkInsightsMessageCard(text = darkInsightsEmptyText(reportResult.data))
                }
            }
        }
        is DarkInsightsReportResult.Ready ->
            item(key = "insights-summary") {
                DarkInsightsSummaryCard(data = reportResult.data)
            }
    }
}

private fun LazyListScope.darkInsightsTrendSlot(controller: DarkInsightsController) {
    if (controller.resolvedMonth == null) return
    item(key = "insights-trend") {
        DarkInsightsTrendSection(
            trendLoading = controller.trendLoading,
            trendResult = controller.trendResult,
            trendSurfaceAvailable = controller.trendSurfaceAvailable,
            onRetryTrend = controller::retryTrend,
        )
    }
}

private fun LazyListScope.darkInsightsCategorySlot(controller: DarkInsightsController) {
    val reportLoading = controller.reportLoading
    val reportResult = controller.reportResult
    if (reportLoading || reportResult == null) {
        item(key = "insights-loading") {
            DarkInsightsMessageCard(text = "正在读取洞察…")
        }
        return
    }
    when (reportResult) {
        is DarkInsightsReportResult.Unavailable ->
            item(key = "insights-unavailable") {
                DarkInsightsReportUnavailableCard(controller)
            }
        is DarkInsightsReportResult.Failed ->
            item(key = "insights-failed") {
                DarkInsightsFailedCard(
                    message = reportResult.message,
                    onRetry = controller::retry,
                )
            }
        is DarkInsightsReportResult.Empty ->
            darkInsightsCategoryDataItems(controller.selectedTheme, reportResult.data)
        is DarkInsightsReportResult.Ready ->
            darkInsightsCategoryDataItems(controller.selectedTheme, reportResult.data)
    }
}

private fun LazyListScope.darkInsightsCategoryDataItems(
    theme: DashboardTheme,
    data: DarkInsightsReportData,
) {
    if (data.isEmpty) {
        item(key = "insights-empty") {
            DarkInsightsMessageCard(text = darkInsightsEmptyText(data))
        }
        return
    }
    when (theme) {
        DashboardTheme.EXPENSE ->
            item(key = "insights-expense-categories") {
                DarkInsightsCategorySection(
                    title = "支出分类",
                    categories = data.expenseCategories,
                    uncategorized = data.uncategorizedExpenseTotals,
                )
            }
        DashboardTheme.INCOME ->
            item(key = "insights-income-categories") {
                DarkInsightsCategorySection(
                    title = "收入分类",
                    categories = data.incomeCategories,
                    uncategorized = data.uncategorizedIncomeTotals,
                )
            }
        else -> Unit
    }
}

@Composable
private fun DarkInsightsReportUnavailableCard(controller: DarkInsightsController) {
    if (controller.reportSurfaceAvailable) {
        DarkInsightsFailedCard(
            message = DARK_INSIGHTS_TEMPORARY_UNAVAILABLE_MESSAGE,
            onRetry = controller::retry,
        )
    } else {
        DarkInsightsMessageCard(text = DARK_INSIGHTS_REPORT_UNAVAILABLE_MESSAGE)
    }
}

@Composable
private fun DarkInsightsNoModulesCard(onEditDashboard: () -> Unit) {
    val colors = DarkLedgerTheme.colors
    DarkInsightsCard {
        Text(
            text = "当前主题没有可见模块",
            color = colors.ink2,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = "已隐藏所有模块，可在编辑看板中恢复默认。",
            color = colors.muted,
            fontSize = 12.sp,
        )
        QuietSurfaceButton(
            text = "编辑看板",
            onClick = onEditDashboard,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
