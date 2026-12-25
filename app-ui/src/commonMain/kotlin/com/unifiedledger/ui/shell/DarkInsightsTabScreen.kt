package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlin.time.Clock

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
    val preset = LocalUiStylePreset.current
    val listState = rememberLazyListState()
    val controller = remember(insightsGateway) { DarkInsightsController(insightsGateway) }
    val budgetSheetLauncher = remember(controller) { DarkBudgetSheetLauncher() }
    val fallbackMonth = remember { MonthlyBuckets.currentMonth(LedgerClock { Clock.System.now() }) }
    var budgetReloadNonce by remember(controller) { mutableStateOf(0) }
    var budgetBackHandler by remember(controller) { mutableStateOf<(() -> Boolean)?>(null) }
    LaunchedEffect(controller, dataVersion, controller.period, controller.reloadNonce) {
        controller.loadReport()
    }
    val resolvedMonth = controller.resolvedMonth
    val openBudgetSheet: () -> Unit = {
        resolvedMonth?.let { month -> budgetSheetLauncher.open(month) }
    }
    LaunchedEffect(controller, dataVersion, controller.period, controller.reloadNonce, resolvedMonth, budgetReloadNonce) {
        controller.loadBudget()
    }
    LaunchedEffect(
        controller,
        dataVersion,
        controller.period,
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
    val isYear = controller.selectedKind == P806PeriodKind.YEAR
    val stepperLabel =
        darkInsightsStepperLabel(
            kind = controller.selectedKind,
            selectedMonth = controller.selectedMonth,
            selectedYear = controller.selectedYear,
            resolvedPeriod = controller.reportData?.resolvedPeriod,
            fallbackMonth = fallbackMonth,
        )
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .then(
                    if (!isIosLiquidGlassEnabled(preset)) {
                        Modifier.background(colors.bg)
                    } else {
                        Modifier
                    },
                ),
    ) {
        LazyColumn(
            modifier =
                Modifier
                    .fillMaxSize()
                    .quietScrollEdge(
                        enabled = true,
                        top = QuietGlassDefaults.scrollEdgeTop,
                        alpha = {
                            quietScrollEdgeAlpha(
                                listState.firstVisibleItemIndex,
                                listState.firstVisibleItemScrollOffset,
                            )
                        },
                    ),
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = LocalDockClearance.current),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "insights-title") {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 38.dp).padding(start = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "收支洞察",
                        color = colors.ink,
                        style = DarkLedgerTheme.textStyles.headlineMedium,
                        modifier = Modifier.weight(1f),
                    )
                    DarkInsightsPeriodSelector(
                        selectedKind = controller.selectedKind,
                        onSelectKind = controller::selectKind,
                    )
                }
            }
            item(key = "insights-period-stepper") {
                DarkInsightsPeriodStepper(
                    label = stepperLabel,
                    previousLabel = if (isYear) "上一年" else "上一月",
                    nextLabel = if (isYear) "下一年" else "下一月",
                    enabled = controller.stepperAvailable,
                    onPrevious = { controller.stepPeriod(-1) },
                    onNext = { controller.stepPeriod(1) },
                )
            }
            if (reportLoading || reportResult == null) {
                item(key = "insights-loading") {
                    DarkInsightsMessageCard(text = "正在读取洞察…")
                }
            } else {
                when (val result = reportResult) {
                    is DarkInsightsReportResult.Unavailable ->
                        item(key = "insights-unavailable") {
                            if (controller.reportSurfaceAvailable) {
                                DarkInsightsFailedCard(
                                    message = DARK_INSIGHTS_TEMPORARY_UNAVAILABLE_MESSAGE,
                                    onRetry = controller::retry,
                                )
                            } else {
                                DarkInsightsMessageCard(text = DARK_INSIGHTS_REPORT_UNAVAILABLE_MESSAGE)
                            }
                        }
                    is DarkInsightsReportResult.Failed ->
                        item(key = "insights-failed") {
                            DarkInsightsFailedCard(
                                message = result.message,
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
