package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.ui.theme.DarkLedgerTheme

internal const val DARK_INSIGHTS_ASSETS_ITEM_KEY: String = "insights-assets"
internal const val DARK_INSIGHTS_FORECAST_ITEM_KEY: String = "insights-forecast"

/** The forecast item key belongs exclusively to the ASSETS theme, right after the assets item. */
internal fun darkInsightsForecastItemKey(theme: DashboardTheme): String? = if (theme == DashboardTheme.ASSETS) DARK_INSIGHTS_FORECAST_ITEM_KEY else null

/**
 * Theme-aware dashboard content. Only the current theme's visible modules are emitted in the
 * saved layout order; hidden modules never reach a read and the fixed 编辑看板 entry stays
 * available even when every module is hidden.
 */
internal fun LazyListScope.darkInsightsThemeItems(
    controller: DarkInsightsController,
    dataVersion: Int = 0,
    onEditDashboard: () -> Unit,
    onManageBudget: () -> Unit,
    onRetryBudget: () -> Unit = {},
    onSuggestionPrefill: (com.unifiedledger.application.SuggestionPrefillCandidate) -> Unit = {},
) {
    when (controller.selectedTheme) {
        DashboardTheme.ASSETS -> {
            item(key = DARK_INSIGHTS_ASSETS_ITEM_KEY) {
                DarkInsightsAssetsSection(
                    assetsResult = controller.assetsResult,
                    onRetry = controller::retryAssets,
                )
            }
            item(key = DARK_INSIGHTS_FORECAST_ITEM_KEY) {
                DarkInsightsForecastSection(controller = controller)
            }
        }
        DashboardTheme.OVERVIEW,
        DashboardTheme.EXPENSE,
        DashboardTheme.INCOME,
        DashboardTheme.BUDGET,
        -> darkInsightsModuleItems(controller, onEditDashboard, onManageBudget, onRetryBudget)
    }
    // B16 (T18): exactly one unconditional collapsed-by-default suggestions card across every
    // Insights theme; it is never a DashboardModule or a Home/Ledger tab entry.
    item(key = "insights-suggestions") {
        DarkInsightsSuggestionsCard(
            controller = controller,
            dataVersion = dataVersion,
            onSuggestionPrefill = onSuggestionPrefill,
        )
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
    val periodVisibleModules = controller.periodVisibleModules
    if (periodVisibleModules.isEmpty()) {
        item(key = "insights-period-hint") {
            DarkInsightsPeriodHintCard(
                onSwitchToMonth = { controller.selectKind(P806PeriodKind.MONTH) },
                onEditDashboard = onEditDashboard,
            )
        }
        return
    }
    when (controller.selectedTheme) {
        DashboardTheme.OVERVIEW -> {
            for (module in periodVisibleModules) {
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
            if (DashboardModule.CATEGORY in periodVisibleModules) {
                darkInsightsCategorySlot(controller)
            }
        }
        DashboardTheme.BUDGET -> {
            if (DashboardModule.BUDGET in periodVisibleModules) {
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

@Composable
private fun DarkInsightsPeriodHintCard(
    onSwitchToMonth: () -> Unit,
    onEditDashboard: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    DarkInsightsCard {
        Text(
            text = "当前周期暂无可显示的模块",
            color = colors.ink2,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = "已显示的模块仅支持按月查看，可切回月视图或编辑看板。",
            color = colors.muted,
            fontSize = 12.sp,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QuietSurfaceButton(
                text = "切回月",
                onClick = onSwitchToMonth,
                modifier = Modifier.weight(1f),
            )
            QuietSurfaceButton(
                text = "编辑看板",
                onClick = onEditDashboard,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
