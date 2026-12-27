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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.datetime.YearMonth
import kotlin.time.Clock

private const val DARK_INSIGHTS_TEMPORARY_UNAVAILABLE_MESSAGE = "洞察数据暂时不可用，请稍后重试"

/** The single authoritative header title for the Insights tab (large header and compact chrome). */
internal const val QUIET_INSIGHTS_HEADER_TITLE: String = "收支洞察"

@Composable
internal fun DarkInsightsTabScreen(
    insightsGateway: DarkInsightsGateway?,
    dataVersion: Int,
    modifier: Modifier = Modifier,
    onBudgetChanged: () -> Unit = {},
    onBackHandlerChanged: ((() -> Boolean)?) -> Unit = {},
    onBudgetBusyChanged: ((Boolean) -> Unit)? = null,
    onOpenBudget: (YearMonth) -> Unit = {},
    requestedMonth: YearMonth? = null,
    onRequestedMonthChange: (YearMonth?) -> Unit = {},
    onHeaderStateChange: ((title: String, progress: Float) -> Unit)? = null,
) {
    val colors = DarkLedgerTheme.colors
    val preset = LocalUiStylePreset.current
    val listState = rememberLazyListState()
    val collapseProgress =
        remember(listState) {
            derivedStateOf {
                quietHeaderCollapseProgress(
                    listState.firstVisibleItemIndex,
                    listState.firstVisibleItemScrollOffset,
                )
            }
        }
    LaunchedEffect(listState, onHeaderStateChange) {
        val report = onHeaderStateChange ?: return@LaunchedEffect
        report(QUIET_INSIGHTS_HEADER_TITLE, collapseProgress.value)
        snapshotFlow { collapseProgress.value }.collect { progress ->
            report(QUIET_INSIGHTS_HEADER_TITLE, progress)
        }
    }
    val controller =
        remember(insightsGateway) {
            DarkInsightsController(insightsGateway, initialSelectedMonth = requestedMonth)
        }
    val latestOnRequestedMonthChange = rememberUpdatedState(onRequestedMonthChange)
    LaunchedEffect(controller, requestedMonth) {
        controller.restoreSelectedMonth(requestedMonth)
    }
    LaunchedEffect(controller, controller.selectedMonth) {
        latestOnRequestedMonthChange.value(controller.selectedMonth)
    }
    val fallbackMonth = remember { MonthlyBuckets.currentMonth(LedgerClock { Clock.System.now() }) }
    var budgetReloadNonce by remember(controller) { mutableStateOf(0) }
    LaunchedEffect(controller, dataVersion, controller.period, controller.reloadNonce) {
        controller.loadReport()
    }
    val resolvedMonth = controller.resolvedMonth
    val openBudgetSheet: () -> Unit = {
        resolvedMonth?.let { month -> onOpenBudget(month) }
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
                        alpha = { collapseProgress.value },
                    ),
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = LocalDockClearance.current),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "insights-title") {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 38.dp)
                            .padding(start = QUIET_HEADER_TITLE_SIDE_PADDING),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    QuietCollapsingHeaderTitle(
                        text = QUIET_INSIGHTS_HEADER_TITLE,
                        progress = { collapseProgress.value },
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
                            onRetryBudget = { budgetReloadNonce += 1 },
                        )
                    is DarkInsightsReportResult.Ready ->
                        darkInsightsReportItems(
                            controller = controller,
                            data = result.data,
                            showMonthly = resolvedMonth != null,
                            onManageBudget = openBudgetSheet,
                            onRetryBudget = { budgetReloadNonce += 1 },
                        )
                }
            }
        }
    }
}
