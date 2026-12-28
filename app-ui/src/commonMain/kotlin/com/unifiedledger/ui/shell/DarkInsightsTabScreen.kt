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
import com.unifiedledger.application.SuggestionPrefillCandidate
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.datetime.YearMonth
import kotlin.time.Clock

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
    onSuggestionPrefill: (SuggestionPrefillCandidate) -> Unit = {},
) {
    val colors = DarkLedgerTheme.colors
    val preset = LocalUiStylePreset.current
    val preferences = LocalAppearancePreferences.current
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
        remember(insightsGateway, preferences) {
            DarkInsightsController(
                insightsGateway,
                initialSelectedMonth = requestedMonth,
                initialLayout = loadDashboardLayout(preferences),
            )
        }
    val latestOnRequestedMonthChange = rememberUpdatedState(onRequestedMonthChange)
    val requestedMonthEcho = remember(controller) { DarkInsightsRequestedMonthEcho() }
    LaunchedEffect(controller, requestedMonth) {
        requestedMonthEcho.consumeExternal(requestedMonth)?.let { month ->
            controller.restoreSelectedMonth(month)
        }
    }
    LaunchedEffect(controller, controller.selectedMonth) {
        val selectedMonth = controller.selectedMonth
        requestedMonthEcho.onReported(selectedMonth)
        latestOnRequestedMonthChange.value(selectedMonth)
    }
    val fallbackMonth = remember { MonthlyBuckets.currentMonth(LedgerClock { Clock.System.now() }) }
    var showDashboardEditor by remember(controller) { mutableStateOf(false) }
    val resolvedMonth = controller.resolvedMonth
    val reportReadNeeded = controller.reportReadNeeded
    val trendReadNeeded = controller.trendReadNeeded
    val budgetReadNeeded = controller.budgetReadNeeded
    val assetsReadNeeded = controller.assetsReadNeeded
    val forecastReadNeeded = controller.forecastReadNeeded
    val selectedTheme = controller.selectedTheme
    val isAssetsTheme = selectedTheme == DashboardTheme.ASSETS
    LaunchedEffect(controller, dataVersion, controller.period, controller.reloadNonce, reportReadNeeded) {
        if (reportReadNeeded) controller.loadReport(dataVersion, reuseLoaded = true)
    }
    LaunchedEffect(controller, dataVersion, controller.period, controller.reloadNonce, resolvedMonth, controller.budgetReloadNonce, budgetReadNeeded) {
        if (budgetReadNeeded) controller.loadBudget(dataVersion, reuseLoaded = true)
    }
    LaunchedEffect(
        controller,
        dataVersion,
        controller.period,
        controller.reloadNonce,
        controller.trendReloadNonce,
        resolvedMonth,
        trendReadNeeded,
    ) {
        if (trendReadNeeded) controller.loadTrend(dataVersion, reuseLoaded = true)
    }
    LaunchedEffect(controller, dataVersion, controller.assetsReloadNonce, assetsReadNeeded) {
        if (assetsReadNeeded) controller.loadAssets(dataVersion, reuseLoaded = true)
    }
    LaunchedEffect(
        controller,
        dataVersion,
        controller.forecastReloadNonce,
        controller.selectedForecastHorizon,
        controller.selectedForecastAccountIds,
        forecastReadNeeded,
    ) {
        if (forecastReadNeeded) controller.loadForecast(dataVersion, reuseLoaded = true)
    }
    val openBudgetSheet: () -> Unit = {
        resolvedMonth?.let { month -> onOpenBudget(month) }
    }
    val openDashboardEditor: () -> Unit = { showDashboardEditor = true }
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
                    if (!isAssetsTheme) {
                        DarkInsightsPeriodSelector(
                            selectedKind = controller.selectedKind,
                            onSelectKind = controller::selectKind,
                            yearEnabled = selectedTheme != DashboardTheme.BUDGET,
                        )
                    }
                }
            }
            item(key = "insights-theme-selector") {
                DarkInsightsThemeSelector(
                    selectedTheme = selectedTheme,
                    onSelectTheme = controller::selectTheme,
                )
            }
            item(key = "insights-period-stepper") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (isAssetsTheme) Arrangement.End else Arrangement.spacedBy(8.dp),
                ) {
                    if (!isAssetsTheme) {
                        Box(modifier = Modifier.weight(1f)) {
                            DarkInsightsPeriodStepper(
                                label = stepperLabel,
                                previousLabel = if (isYear) "上一年" else "上一月",
                                nextLabel = if (isYear) "下一年" else "下一月",
                                enabled = controller.stepperAvailable,
                                onPrevious = { controller.stepPeriod(-1) },
                                onNext = { controller.stepPeriod(1) },
                            )
                        }
                    }
                    DarkInsightsEditBoardButton(onClick = openDashboardEditor)
                }
            }
            darkInsightsThemeItems(
                controller = controller,
                dataVersion = dataVersion,
                onEditDashboard = openDashboardEditor,
                onManageBudget = openBudgetSheet,
                onRetryBudget = controller::retryBudget,
                onSuggestionPrefill = onSuggestionPrefill,
            )
        }
        if (showDashboardEditor) {
            DarkDashboardEditSheet(
                initialLayout = controller.layout,
                onDismiss = { showDashboardEditor = false },
                onSave = { nextLayout ->
                    controller.updateLayout(nextLayout)
                    saveDashboardLayout(preferences, nextLayout)
                    showDashboardEditor = false
                },
            )
        }
    }
}
