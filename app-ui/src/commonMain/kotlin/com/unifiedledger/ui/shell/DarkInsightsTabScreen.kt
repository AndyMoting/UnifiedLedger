package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.P806Period
import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.ui.p806ReportFutureMarkerText
import com.unifiedledger.ui.p806ReportPeriodKindLabel
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.YearMonth

private val DARK_INSIGHTS_PERIOD_KINDS =
    listOf(
        P806PeriodKind.WEEK,
        P806PeriodKind.MONTH,
        P806PeriodKind.YEAR,
        P806PeriodKind.ALL,
    )

private val DARK_INSIGHTS_STRIP_WIDTH = 5.dp

private const val DARK_INSIGHTS_TEMPORARY_UNAVAILABLE_MESSAGE = "洞察数据暂时不可用，请稍后重试"

/**
 * N8: freezes the month the budget sheet was opened for across report reloads. The sheet stays
 * mounted (and keeps its submission feedback) even while a data-version reload clears
 * `reportResult`; only an explicit dismiss clears the frozen month.
 */
internal class DarkBudgetSheetLauncher {
    var editingMonth by mutableStateOf<YearMonth?>(null)
        private set

    val isOpen: Boolean
        get() = editingMonth != null

    fun open(month: YearMonth?) {
        if (editingMonth == null && month != null) editingMonth = month
    }

    fun dismiss() {
        editingMonth = null
    }
}

internal class DarkInsightsController(
    private val gateway: DarkInsightsGateway?,
) {
    var selectedKind by mutableStateOf(P806PeriodKind.MONTH)
        private set

    var reportLoading by mutableStateOf(false)
        private set

    var reportResult by mutableStateOf<DarkInsightsReportResult?>(null)
        private set

    var trendLoading by mutableStateOf(false)
        private set

    var trendResult by mutableStateOf<DarkInsightsTrendResult?>(null)
        private set

    var budgetLoading by mutableStateOf(false)
        private set

    var budgetProgress by mutableStateOf<DarkBudgetProgress?>(null)
        private set

    var reloadNonce by mutableStateOf(0)
        private set

    var trendReloadNonce by mutableStateOf(0)
        private set

    private var reportRequestId = 0L
    private var trendRequestId = 0L
    private var budgetRequestId = 0L

    val reportSurfaceAvailable: Boolean
        get() = gateway?.available == true

    val trendSurfaceAvailable: Boolean
        get() = gateway?.available == true && gateway.trendAvailable

    val budgetSurfaceAvailable: Boolean
        get() = gateway?.budgetAvailable == true

    val period: P806Period
        get() = darkInsightsPeriodForKind(selectedKind)

    val reportData: DarkInsightsReportData?
        get() =
            when (val result = reportResult) {
                is DarkInsightsReportResult.Ready -> result.data
                is DarkInsightsReportResult.Empty -> result.data
                else -> null
            }

    val resolvedMonth: YearMonth?
        get() = if (selectedKind == P806PeriodKind.MONTH) reportData?.let(::darkInsightsResolvedMonth) else null

    val trendMonths: List<YearMonth>
        get() = resolvedMonth?.let(::darkInsightsTrendMonths).orEmpty()

    fun selectKind(kind: P806PeriodKind) {
        if (selectedKind == kind) {
            retry()
            return
        }
        selectedKind = kind
        reportRequestId += 1
        trendRequestId += 1
        budgetRequestId += 1
        reportResult = null
        reportLoading = false
        trendResult = null
        trendLoading = false
        budgetProgress = null
        budgetLoading = false
    }

    fun retry() {
        reloadNonce += 1
        reportRequestId += 1
        trendRequestId += 1
        budgetRequestId += 1
        reportResult = null
        reportLoading = true
        trendResult = null
        trendLoading = false
        budgetProgress = null
        budgetLoading = false
    }

    fun retryTrend() {
        if (selectedKind != P806PeriodKind.MONTH) return
        trendRequestId += 1
        trendLoading = true
        trendResult = null
        trendReloadNonce += 1
    }

    suspend fun loadReport() {
        val requestId = ++reportRequestId
        reportLoading = true
        reportResult = null
        val currentGateway = gateway
        if (currentGateway == null || !currentGateway.available) {
            if (requestId == reportRequestId) {
                reportLoading = false
                reportResult = DarkInsightsReportResult.Unavailable
            }
            return
        }
        val result =
            try {
                currentGateway.loadReport(period)
            } catch (cancelled: CancellationException) {
                if (requestId == reportRequestId) reportLoading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkInsightsReportResult.Failed(DARK_INSIGHTS_REPORT_FAILED_MESSAGE)
            }
        if (requestId != reportRequestId) return
        reportResult = result
        reportLoading = false
    }

    suspend fun loadTrend() {
        val currentGateway = gateway
        val months = trendMonths
        if (selectedKind != P806PeriodKind.MONTH || months.isEmpty() || currentGateway == null || !currentGateway.available) {
            trendRequestId += 1
            trendLoading = false
            trendResult = null
            return
        }
        val requestId = ++trendRequestId
        trendLoading = true
        trendResult = null
        val result =
            try {
                currentGateway.loadMonthlyTrend(months)
            } catch (cancelled: CancellationException) {
                if (requestId == trendRequestId) trendLoading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkInsightsTrendResult.Failed(DARK_INSIGHTS_TREND_FAILED_MESSAGE)
            }
        if (requestId != trendRequestId) return
        trendResult = result
        trendLoading = false
    }

    suspend fun loadBudget() {
        val currentGateway = gateway
        val month = resolvedMonth
        if (selectedKind != P806PeriodKind.MONTH || month == null || currentGateway == null || !currentGateway.available) {
            budgetRequestId += 1
            budgetLoading = false
            budgetProgress = null
            return
        }
        val requestId = ++budgetRequestId
        budgetLoading = true
        budgetProgress = null
        val result =
            try {
                currentGateway.loadMonthBudget(month)
            } catch (cancelled: CancellationException) {
                if (requestId == budgetRequestId) budgetLoading = false
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        if (requestId != budgetRequestId) return
        budgetProgress = result
        budgetLoading = false
    }

    suspend fun reloadAll() {
        loadReport()
        loadTrend()
        loadBudget()
    }
}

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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "insights-title") {
                Text(
                    text = "收支洞察",
                    color = colors.ink,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                )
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

private fun LazyListScope.darkInsightsReportItems(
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

@Composable
private fun DarkInsightsPeriodSelector(
    selectedKind: P806PeriodKind,
    onSelectKind: (P806PeriodKind) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        DARK_INSIGHTS_PERIOD_KINDS.forEach { kind ->
            val isSelected = kind == selectedKind
            val shape = RoundedCornerShape(12.dp)
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(shape)
                        .background(if (isSelected) colors.accentSoft else colors.surface2)
                        .border(1.dp, if (isSelected) colors.accent else colors.line2, shape)
                        .semantics { selected = isSelected }
                        .clickable(
                            role = Role.Tab,
                            onClickLabel = "选择${p806ReportPeriodKindLabel(kind)}周期",
                        ) {
                            onSelectKind(kind)
                        },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = p806ReportPeriodKindLabel(kind),
                    color = if (isSelected) colors.accentText else colors.ink2,
                    fontSize = 13.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun DarkInsightsStripedCard(
    barColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .drawBehind {
                    drawRect(
                        color = barColor,
                        size = Size(DARK_INSIGHTS_STRIP_WIDTH.toPx(), size.height),
                    )
                }.border(1.dp, colors.line2, shape)
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
private fun DarkInsightsMessageCard(
    text: String,
    barColor: Color,
) {
    val colors = DarkLedgerTheme.colors
    DarkInsightsStripedCard(barColor = barColor) {
        Text(
            text = text,
            color = colors.ink2,
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun DarkInsightsFailedCard(
    message: String,
    barColor: Color,
    onRetry: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    DarkInsightsStripedCard(barColor = barColor) {
        Text(
            text = message,
            color = colors.ink2,
            fontSize = 14.sp,
        )
        val shape = RoundedCornerShape(14.dp)
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(shape)
                    .background(colors.surface2)
                    .border(1.dp, colors.line2, shape)
                    .clickable(role = Role.Button, onClickLabel = "重试", onClick = onRetry),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "重试",
                color = colors.accentText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun DarkInsightsSummaryCard(
    data: DarkInsightsReportData,
    budgetProgress: DarkBudgetProgress?,
) {
    val colors = DarkLedgerTheme.colors
    val warning = darkInsightsSummaryWarning(data, budgetProgress)
    DarkInsightsStripedCard(barColor = if (warning) colors.signal else colors.accent) {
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
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "统计期间",
            color = colors.muted,
            fontSize = 12.sp,
        )
        Text(
            text = DARK_INSIGHTS_NOT_AVAILABLE_TEXT,
            color = colors.ink,
            fontSize = 26.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "常规收入 $DARK_INSIGHTS_NOT_AVAILABLE_TEXT",
                color = colors.ink2,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "净支出 $DARK_INSIGHTS_NOT_AVAILABLE_TEXT",
                color = colors.ink2,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "结余 $DARK_INSIGHTS_NOT_AVAILABLE_TEXT",
                color = colors.ink2,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "日均 $DARK_INSIGHTS_NOT_AVAILABLE_TEXT",
                color = colors.ink2,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DarkInsightsCurrencySummaryBlock(row: DarkInsightsCurrencySummary) {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "${row.currency.code} 结余",
            color = colors.muted,
            fontSize = 12.sp,
        )
        Text(
            text = row.balanceValueText,
            color = if (row.isNegativeBalance) colors.red else colors.ink,
            fontSize = 26.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = row.incomeLineText,
                color = colors.ink2,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = row.netExpenseLineText,
                color = colors.ink2,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = row.dailyAverageLineText,
                color = colors.ink2,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "笔数 ${row.transactionCount}",
                color = colors.muted,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun DarkInsightsCategorySection(
    title: String,
    categories: List<DarkInsightsCategoryNode>,
    uncategorized: List<DarkInsightsCategoryAmount>,
) {
    val colors = DarkLedgerTheme.colors
    if (categories.isEmpty() && uncategorized.isEmpty()) return
    var expandedIds by remember(categories) { mutableStateOf(darkInsightsCategoryInitialExpansion()) }
    val scale = remember(categories, uncategorized) { darkInsightsSectionScale(categories, uncategorized) }
    DarkInsightsStripedCard(barColor = colors.accent) {
        Text(
            text = title,
            color = colors.muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        categories.forEach { levelOne ->
            val expanded = darkInsightsCategoryIsExpanded(expandedIds, levelOne.categoryId)
            DarkInsightsCategoryRow(
                node = levelOne,
                level = 1,
                expanded = expanded,
                scale = scale,
                onToggle = { expandedIds = darkInsightsCategoryToggled(expandedIds, levelOne.categoryId) },
            )
            darkInsightsCategoryVisibleChildren(levelOne, expanded).forEach { child ->
                DarkInsightsCategoryRow(
                    node = child,
                    level = 2,
                    expanded = false,
                    scale = scale,
                    onToggle = null,
                )
            }
        }
        if (uncategorized.isNotEmpty()) {
            DarkInsightsUncategorizedRow(
                totals = uncategorized,
                scale = scale,
            )
        }
    }
}

@Composable
private fun DarkInsightsCategoryRow(
    node: DarkInsightsCategoryNode,
    level: Int,
    expanded: Boolean,
    scale: DarkInsightsSectionScale,
    onToggle: (() -> Unit)?,
) {
    val colors = DarkLedgerTheme.colors
    val baseModifier =
        Modifier
            .fillMaxWidth()
            .then(if (level == 1) Modifier.heightIn(min = 44.dp) else Modifier)
            .then(
                if (onToggle != null) {
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(
                            role = Role.Button,
                            onClickLabel = darkInsightsCategoryExpandActionLabel(node.name),
                            onClick = onToggle,
                        )
                } else {
                    Modifier
                },
            ).semantics { contentDescription = darkInsightsCategoryAccessibilityText(node, level) }
            .padding(start = if (level == 2) 16.dp else 0.dp, top = 6.dp, bottom = 6.dp)
    Column(
        modifier = baseModifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (level == 1) {
                Text(
                    text = darkInsightsCategoryExpansionMarker(expanded),
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
            Text(
                text = node.name,
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = if (level == 1) FontWeight.Medium else FontWeight.Normal,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = darkInsightsCategoryTotalsText(node.totals),
                color = colors.ink2,
                fontSize = 12.sp,
                textAlign = TextAlign.End,
            )
        }
        DarkInsightsCategoryBars(
            totals = node.totals,
            scale = scale,
        )
    }
}

@Composable
private fun DarkInsightsUncategorizedRow(
    totals: List<DarkInsightsCategoryAmount>,
    scale: DarkInsightsSectionScale,
) {
    val colors = DarkLedgerTheme.colors
    val rowText = darkInsightsUncategorizedRowText(totals).orEmpty()
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics { contentDescription = rowText }
                .padding(top = 6.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = darkInsightsUncategorizedLabel(),
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = darkInsightsCategoryTotalsText(totals),
                color = colors.ink2,
                fontSize = 12.sp,
                textAlign = TextAlign.End,
            )
        }
        DarkInsightsCategoryBars(
            totals = totals,
            scale = scale,
        )
    }
}

@Composable
private fun DarkInsightsCategoryBars(
    totals: List<DarkInsightsCategoryAmount>,
    scale: DarkInsightsSectionScale,
) {
    val colors = DarkLedgerTheme.colors
    if (totals.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        totals.forEach { total ->
            val weight = scale.weightFor(total)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = total.currency.code,
                    color = colors.faint,
                    fontSize = 10.sp,
                    modifier = Modifier.width(36.dp),
                )
                DarkInsightsRatioBar(
                    weight = weight,
                    color = colors.accent.copy(alpha = darkInsightsAlphaTier(weight)),
                    trackColor = colors.accent.copy(alpha = 0.12f),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun DarkInsightsRatioBar(
    weight: Float,
    color: Color,
    modifier: Modifier = Modifier,
    trackColor: Color? = null,
) {
    val colors = DarkLedgerTheme.colors
    val effectiveTrack = trackColor ?: colors.surface3
    val clamped = weight.coerceIn(0f, 1f)
    val shape = RoundedCornerShape(3.dp)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(shape)
                .background(effectiveTrack),
    ) {
        if (clamped > 0f) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth(clamped)
                        .height(5.dp)
                        .clip(shape)
                        .background(color),
            )
        }
    }
}

@Composable
private fun DarkInsightsBudgetSection(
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
            color = if (overspent) colors.signal else colors.ink2,
            fontSize = 13.sp,
        )
        DarkInsightsRatioBar(
            weight = darkInsightsBudgetUsedWeight(budget.netExpenseMinorUnits, budget.limitMinorUnits),
            color = if (overspent) colors.signal else colors.accent,
        )
        darkInsightsBudgetStatusText(budget)?.let { status ->
            Text(
                text = status,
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

@Composable
private fun DarkInsightsTrendSection(
    trendLoading: Boolean,
    trendResult: DarkInsightsTrendResult?,
    trendSurfaceAvailable: Boolean,
    onRetryTrend: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    when {
        trendResult is DarkInsightsTrendResult.Ready -> DarkInsightsTrendCard(trendResult.data)
        trendResult is DarkInsightsTrendResult.Failed ->
            DarkInsightsFailedCard(
                message = trendResult.message,
                barColor = colors.signal,
                onRetry = onRetryTrend,
            )
        trendResult is DarkInsightsTrendResult.Unavailable ->
            if (trendSurfaceAvailable) {
                DarkInsightsFailedCard(
                    message = DARK_INSIGHTS_TREND_UNAVAILABLE_MESSAGE,
                    barColor = colors.accent,
                    onRetry = onRetryTrend,
                )
            } else {
                DarkInsightsMessageCard(
                    text = DARK_INSIGHTS_TREND_UNAVAILABLE_MESSAGE,
                    barColor = colors.accent,
                )
            }
        trendLoading ->
            DarkInsightsMessageCard(
                text = "正在读取近月趋势…",
                barColor = colors.accent,
            )
        else -> Unit
    }
}

@Composable
private fun DarkInsightsTrendCard(data: DarkInsightsTrendData) {
    val colors = DarkLedgerTheme.colors
    DarkInsightsStripedCard(barColor = colors.accent) {
        Text(
            text = "近月趋势",
            color = colors.muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        if (data.isEmpty) {
            Text(
                text = "近月暂无趋势数据。",
                color = colors.ink2,
                fontSize = 13.sp,
            )
        } else {
            data.series.forEach { series ->
                if (!series.isEmpty) {
                    DarkInsightsTrendSeriesBlock(series)
                }
            }
        }
    }
}

@Composable
private fun DarkInsightsTrendSeriesBlock(series: DarkInsightsTrendSeries) {
    val colors = DarkLedgerTheme.colors
    val maxMagnitude = series.maxNetExpenseMagnitude
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "${series.currency.code} 净支出趋势",
            color = colors.muted,
            fontSize = 12.sp,
        )
        series.points.forEach { point ->
            val weight = darkInsightsRatioWeight(point.netExpenseMinorUnits, maxMagnitude)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = darkInsightsTrendMonthLabel(point.month),
                        color = colors.ink2,
                        fontSize = 11.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = point.netExpenseText,
                        color = colors.ink2,
                        fontSize = 11.sp,
                    )
                }
                DarkInsightsRatioBar(
                    weight = weight,
                    color = colors.accent.copy(alpha = darkInsightsAlphaTier(weight)),
                    trackColor = colors.accent.copy(alpha = 0.12f),
                )
            }
        }
    }
}
