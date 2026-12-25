package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

private const val DARK_INSIGHTS_TEMPORARY_UNAVAILABLE_MESSAGE = "洞察数据暂时不可用，请稍后重试"

@Composable
internal fun DarkInsightsTabScreen(
    insightsGateway: DarkInsightsGateway?,
    dataVersion: Int,
    modifier: Modifier = Modifier,
    onBudgetChanged: () -> Unit = {},
    onBackHandlerChanged: ((() -> Boolean)?) -> Unit = {},
    onBudgetBusyChanged: ((Boolean) -> Unit)? = null,
) {
    val colors = DarkLedgerTheme.colors
    val controller = remember(insightsGateway) { DarkInsightsController(insightsGateway) }
    val budgetSheetLauncher = remember(controller) { DarkBudgetSheetLauncher() }
    var budgetReloadNonce by remember(controller) { mutableStateOf(0) }
    var budgetBackHandler by remember(controller) { mutableStateOf<(() -> Boolean)?>(null) }
    LaunchedEffect(controller, dataVersion, controller.selectedKind, controller.reloadNonce) {
        controller.loadReport()
    }
    val resolvedMonth = controller.resolvedMonth
    val openBudgetSheet: () -> Unit = {
        resolvedMonth?.let { month -> budgetSheetLauncher.open(month) }
    }
    LaunchedEffect(controller, dataVersion, controller.selectedKind, controller.reloadNonce, resolvedMonth, budgetReloadNonce) {
        controller.loadBudget()
    }
    LaunchedEffect(
        controller,
        dataVersion,
        controller.selectedKind,
        controller.reloadNonce,
        controller.trendReloadNonce,
        resolvedMonth,
    ) {
        controller.loadTrend()
    }
    val budgetSheetShown = budgetSheetLauncher.isOpen
    val latestBudgetBackHandler = rememberUpdatedState(budgetBackHandler)
    val nestedBudgetBackHandler =
        if (budgetSheetShown) {
            remember(controller, budgetSheetShown) {
                {
                    val inner = latestBudgetBackHandler.value
                    if (inner != null && inner()) {
                        true
                    } else {
                        budgetBackHandler = null
                        budgetSheetLauncher.dismiss()
                        true
                    }
                }
            }
        } else {
            null
        }
    val latestOnBackHandlerChanged = rememberUpdatedState(onBackHandlerChanged)
    DisposableEffect(nestedBudgetBackHandler) {
        latestOnBackHandlerChanged.value(nestedBudgetBackHandler)
        onDispose { latestOnBackHandlerChanged.value(null) }
    }
    val editingBudgetMonth = budgetSheetLauncher.editingMonth
    if (budgetSheetShown && editingBudgetMonth != null) {
        DarkBudgetSheet(
            gateway = insightsGateway,
            month = editingBudgetMonth,
            onDismiss = {
                budgetBackHandler = null
                budgetSheetLauncher.dismiss()
            },
            modifier = Modifier.fillMaxSize(),
            onBudgetChanged = {
                budgetReloadNonce += 1
                onBudgetChanged()
            },
            onBackHandlerChanged = { budgetBackHandler = it },
            onBudgetBusyChanged = onBudgetBusyChanged,
        )
        return
    }
    val reportLoading = controller.reportLoading
    val reportResult = controller.reportResult
    val periodLabel =
        darkInsightsPeriodLabel(
            kind = controller.selectedKind,
            resolvedPeriod = controller.reportData?.resolvedPeriod,
            loading = reportLoading || reportResult == null,
        )
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bg),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 52.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "insights-title") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "收支洞察",
                        color = colors.ink,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    PrivacyMaskToggleButton()
                }
            }
            item(key = "insights-period-selector") {
                DarkInsightsPeriodSelector(
                    selectedKind = controller.selectedKind,
                    onSelectKind = controller::selectKind,
                )
            }
            item(key = "insights-period-label") {
                Text(
                    text = periodLabel,
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
            if (reportLoading || reportResult == null) {
                item(key = "insights-loading") {
                    DarkInsightsMessageCard(
                        text = "正在读取洞察…",
                        barColor = colors.accent,
                    )
                }
            } else {
                when (val result = reportResult) {
                    is DarkInsightsReportResult.Unavailable ->
                        item(key = "insights-unavailable") {
                            if (controller.reportSurfaceAvailable) {
                                DarkInsightsFailedCard(
                                    message = DARK_INSIGHTS_TEMPORARY_UNAVAILABLE_MESSAGE,
                                    barColor = colors.accent,
                                    onRetry = controller::retry,
                                )
                            } else {
                                DarkInsightsMessageCard(
                                    text = DARK_INSIGHTS_REPORT_UNAVAILABLE_MESSAGE,
                                    barColor = colors.accent,
                                )
                            }
                        }
                    is DarkInsightsReportResult.Failed ->
                        item(key = "insights-failed") {
                            DarkInsightsFailedCard(
                                message = result.message,
                                barColor = colors.signal,
                                onRetry = controller::retry,
                            )
                        }
                    is DarkInsightsReportResult.Empty ->
                        darkInsightsReportItems(
                            controller = controller,
                            data = result.data,
                            showMonthly = resolvedMonth != null,
                            onManageBudget = openBudgetSheet,
                        )
                    is DarkInsightsReportResult.Ready ->
                        darkInsightsReportItems(
                            controller = controller,
                            data = result.data,
                            showMonthly = resolvedMonth != null,
                            onManageBudget = openBudgetSheet,
                        )
                }
            }
        }
    }
}
