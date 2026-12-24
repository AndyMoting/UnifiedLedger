package com.unifiedledger.ui.shell

import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.application.MonthlyCurrencyActivity
import com.unifiedledger.application.P806CategoryCurrencyTotal
import com.unifiedledger.application.P806CategoryView
import com.unifiedledger.application.P806CurrencyView
import com.unifiedledger.application.P806Period
import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.application.P806ReportView
import com.unifiedledger.application.P806ResolvedPeriod
import com.unifiedledger.application.P806SnapshotFailure
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.p806MinorUnitsText
import com.unifiedledger.ui.p806ReportPeriodKindLabel
import com.unifiedledger.ui.p806ReportResolvedPeriodText
import kotlinx.datetime.YearMonth

// P1-15 insights presentation models (pure UI data, no Compose dependency).
// Every amount stays in exact minor units with its own CurrencyUnit; currencies are never
// summed or converted together. Visual bar weights are restricted to 0f..1f and are derived
// from safe Long magnitudes only, never used for amount arithmetic.

internal const val DARK_INSIGHTS_NOT_AVAILABLE_TEXT = "—"
internal const val DARK_INSIGHTS_TREND_MONTH_COUNT = 4

internal const val DARK_INSIGHTS_REPORT_UNAVAILABLE_MESSAGE = "当前暂不支持读取洞察数据"
internal const val DARK_INSIGHTS_REPORT_FAILED_MESSAGE = "洞察读取失败，请稍后再试"
internal const val DARK_INSIGHTS_REPORT_INVALID_MESSAGE = "洞察数据不一致，暂时无法展示"
internal const val DARK_INSIGHTS_CATALOG_UPDATED_MESSAGE = "账目目录已更新，请重试"
internal const val DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE = "账本状态已切换，请重试"
internal const val DARK_INSIGHTS_TREND_FAILED_MESSAGE = "近月趋势读取失败，请稍后再试"
internal const val DARK_INSIGHTS_TREND_UNAVAILABLE_MESSAGE = "近月趋势暂不可用"

// ---------------------------------------------------------------- report results and models

sealed interface DarkInsightsReportResult {
    data class Ready(
        val data: DarkInsightsReportData,
    ) : DarkInsightsReportResult

    data class Empty(
        val data: DarkInsightsReportData,
    ) : DarkInsightsReportResult

    /** The report surface is not wired or the runtime is not ready; never shown as zero. */
    data object Unavailable : DarkInsightsReportResult

    data class Failed(
        val message: String,
    ) : DarkInsightsReportResult
}

data class DarkInsightsCurrencySummary(
    val currency: CurrencyUnit,
    val ordinaryIncomeMinorUnits: Long,
    val netExpenseMinorUnits: Long,
    val balanceMinorUnits: Long,
    /** `null` when the period has no natural day (no-period payload); rendered as an em dash. */
    val dailyAverageMinorUnits: Long?,
    val transactionCount: Int,
) {
    val incomeLineText: String get() = darkInsightsCurrencyIncomeText(this)
    val netExpenseLineText: String get() = darkInsightsCurrencyNetExpenseText(this)
    val balanceLineText: String get() = darkInsightsCurrencyBalanceText(this)
    val dailyAverageLineText: String get() = darkInsightsCurrencyDailyAverageText(this)
    val balanceValueText: String get() = darkInsightsAmountText(balanceMinorUnits, currency)
    val isNegativeBalance: Boolean get() = balanceMinorUnits < 0L
}

data class DarkInsightsCategoryAmount(
    val currency: CurrencyUnit,
    val positiveMinorUnits: Long,
    val refundMinorUnits: Long,
) {
    /** Checked `positive + refund`; `null` only for a malformed hand-built pair that overflows. */
    val netMinorUnits: Long? get() = darkCheckedAdd(positiveMinorUnits, refundMinorUnits)
}

data class DarkInsightsCategoryNode(
    val categoryId: CategoryId,
    val name: String,
    val totals: List<DarkInsightsCategoryAmount>,
    val children: List<DarkInsightsCategoryNode>,
)

data class DarkInsightsReportData(
    val periodKind: P806PeriodKind,
    val resolvedPeriod: P806ResolvedPeriod?,
    val currencies: List<DarkInsightsCurrencySummary>,
    val expenseCategories: List<DarkInsightsCategoryNode>,
    val incomeCategories: List<DarkInsightsCategoryNode>,
    val uncategorizedExpenseTotals: List<DarkInsightsCategoryAmount>,
    val uncategorizedIncomeTotals: List<DarkInsightsCategoryAmount>,
    val transactionCount: Int,
    val futureTransactionCount: Int,
) {
    val hasNoPeriod: Boolean get() = resolvedPeriod == null
    val isEmpty: Boolean get() = resolvedPeriod == null || transactionCount == 0
    val isWarning: Boolean get() = currencies.any { row -> row.isNegativeBalance }
}

// ---------------------------------------------------------------- trend results and models

sealed interface DarkInsightsTrendResult {
    data class Ready(
        val data: DarkInsightsTrendData,
    ) : DarkInsightsTrendResult

    /** The monthly-activity port is not wired or the runtime is not ready. */
    data object Unavailable : DarkInsightsTrendResult

    data class Failed(
        val message: String,
    ) : DarkInsightsTrendResult
}

data class DarkInsightsTrendPoint(
    val month: YearMonth,
    val currency: CurrencyUnit,
    val netExpenseMinorUnits: Long,
    val ordinaryIncomeMinorUnits: Long,
    val transactionCount: Int,
) {
    val netExpenseText: String get() = darkInsightsAmountText(netExpenseMinorUnits, currency)
}

data class DarkInsightsTrendSeries(
    val currency: CurrencyUnit,
    val points: List<DarkInsightsTrendPoint>,
) {
    val isEmpty: Boolean get() = points.isEmpty()
    val maxNetExpenseMagnitude: Long
        get() = points.maxOfOrNull { point -> darkInsightsAbsMinorUnits(point.netExpenseMinorUnits) } ?: 0L
}

data class DarkInsightsTrendData(
    val series: List<DarkInsightsTrendSeries>,
) {
    val isEmpty: Boolean get() = series.all { item -> item.isEmpty }
}

// ---------------------------------------------------------------- pure mappings

internal fun darkInsightsCurrencySummaryFrom(row: P806CurrencyView): DarkInsightsCurrencySummary =
    DarkInsightsCurrencySummary(
        currency = row.currency,
        ordinaryIncomeMinorUnits = row.ordinaryIncomeMinorUnits,
        netExpenseMinorUnits = row.netExpenseMinorUnits,
        balanceMinorUnits = row.balanceMinorUnits,
        dailyAverageMinorUnits = row.dailyAverageMinorUnits,
        transactionCount = row.transactionCount,
    )

internal fun darkInsightsCategoryAmountFrom(total: P806CategoryCurrencyTotal): DarkInsightsCategoryAmount =
    DarkInsightsCategoryAmount(
        currency = total.currency,
        positiveMinorUnits = total.positiveMinorUnits,
        refundMinorUnits = total.refundMinorUnits,
    )

internal fun darkInsightsCategoryNodeFrom(category: P806CategoryView): DarkInsightsCategoryNode =
    DarkInsightsCategoryNode(
        categoryId = category.categoryId,
        name = category.categoryName,
        totals = category.totals.map(::darkInsightsCategoryAmountFrom),
        children = category.children.map(::darkInsightsCategoryNodeFrom),
    )

internal fun darkInsightsReportDataFrom(
    view: P806ReportView,
    requestedPeriod: P806Period,
): DarkInsightsReportData =
    DarkInsightsReportData(
        periodKind = requestedPeriod.kind,
        resolvedPeriod = view.period,
        currencies = view.currencies.map(::darkInsightsCurrencySummaryFrom),
        expenseCategories = view.expenseCategories.map(::darkInsightsCategoryNodeFrom),
        incomeCategories = view.incomeCategories.map(::darkInsightsCategoryNodeFrom),
        uncategorizedExpenseTotals = view.uncategorizedExpenseTotals.map(::darkInsightsCategoryAmountFrom),
        uncategorizedIncomeTotals = view.uncategorizedIncomeTotals.map(::darkInsightsCategoryAmountFrom),
        transactionCount = view.transactionCount,
        futureTransactionCount = view.futureTransactionCount,
    )

internal fun darkInsightsReportResultFrom(
    view: P806ReportView,
    requestedPeriod: P806Period,
): DarkInsightsReportResult {
    val data = darkInsightsReportDataFrom(view, requestedPeriod)
    return if (data.resolvedPeriod == null || data.transactionCount == 0) {
        DarkInsightsReportResult.Empty(data)
    } else {
        DarkInsightsReportResult.Ready(data)
    }
}

internal fun darkInsightsTrendPointFrom(
    month: YearMonth,
    row: MonthlyCurrencyActivity,
): DarkInsightsTrendPoint =
    DarkInsightsTrendPoint(
        month = month,
        currency = row.currency,
        netExpenseMinorUnits = row.netExpenseMinorUnits,
        ordinaryIncomeMinorUnits = row.ordinaryIncomeMinorUnits,
        transactionCount = row.transactionCount,
    )

internal fun darkInsightsTrendDataFrom(activities: List<MonthlyActivity>): DarkInsightsTrendData {
    val seriesByCurrency = LinkedHashMap<CurrencyUnit, MutableList<DarkInsightsTrendPoint>>()
    for (activity in activities) {
        for (row in activity.currencies) {
            seriesByCurrency.getOrPut(row.currency) { ArrayList() }.add(darkInsightsTrendPointFrom(activity.month, row))
        }
    }
    return DarkInsightsTrendData(
        series =
            seriesByCurrency.map { (currency, points) ->
                DarkInsightsTrendSeries(currency = currency, points = points)
            },
    )
}

// ---------------------------------------------------------------- pure formatting

internal fun darkInsightsAmountText(
    minorUnits: Long,
    currency: CurrencyUnit,
): String = "${p806MinorUnitsText(minorUnits, currency.precision)} ${currency.code}"

internal fun darkInsightsCurrencyIncomeText(row: DarkInsightsCurrencySummary): String = "常规收入 ${darkInsightsAmountText(row.ordinaryIncomeMinorUnits, row.currency)}"

internal fun darkInsightsCurrencyNetExpenseText(row: DarkInsightsCurrencySummary): String = "净支出 ${darkInsightsAmountText(row.netExpenseMinorUnits, row.currency)}"

internal fun darkInsightsCurrencyBalanceText(row: DarkInsightsCurrencySummary): String = "结余 ${darkInsightsAmountText(row.balanceMinorUnits, row.currency)}"

internal fun darkInsightsCurrencyDailyAverageText(row: DarkInsightsCurrencySummary): String =
    row.dailyAverageMinorUnits?.let { average -> "日均 ${darkInsightsAmountText(average, row.currency)}" }
        ?: "日均 $DARK_INSIGHTS_NOT_AVAILABLE_TEXT"

internal fun darkInsightsPeriodForKind(kind: P806PeriodKind): P806Period = P806Period(kind)

internal fun darkInsightsPeriodLabel(
    kind: P806PeriodKind,
    resolvedPeriod: P806ResolvedPeriod?,
    loading: Boolean = false,
): String =
    when {
        resolvedPeriod != null -> p806ReportResolvedPeriodText(resolvedPeriod, kind)
        loading -> "${p806ReportPeriodKindLabel(kind)}：读取中"
        else -> "${p806ReportPeriodKindLabel(kind)}：暂无统计期间"
    }

internal fun darkInsightsTransactionCountText(data: DarkInsightsReportData): String = if (data.hasNoPeriod) "普通收支笔数：暂无" else "普通收支笔数：${data.transactionCount}"

internal fun darkInsightsEmptyText(data: DarkInsightsReportData): String =
    if (data.hasNoPeriod) {
        "该账本还没有可归属的统计期间，暂不呈现金额与日均。"
    } else {
        "该期间暂无普通收支记录。"
    }

internal fun darkInsightsCategoryTotalsText(totals: List<DarkInsightsCategoryAmount>): String =
    totals.joinToString("，") { total ->
        total.netMinorUnits?.let { net -> darkInsightsAmountText(net, total.currency) }
            ?: "${total.currency.code} $DARK_INSIGHTS_NOT_AVAILABLE_TEXT"
    }

internal fun darkInsightsCategoryRowText(node: DarkInsightsCategoryNode): String = "${node.name}：${darkInsightsCategoryTotalsText(node.totals)}"

internal fun darkInsightsCategoryAccessibilityText(
    node: DarkInsightsCategoryNode,
    level: Int,
): String = "${if (level <= 1) "一级分类" else "二级分类"} ${node.name}，合计 ${darkInsightsCategoryTotalsText(node.totals)}"

internal fun darkInsightsUncategorizedLabel(): String = "无分类"

internal fun darkInsightsUncategorizedRowText(totals: List<DarkInsightsCategoryAmount>): String? = if (totals.isEmpty()) null else "${darkInsightsUncategorizedLabel()}：${darkInsightsCategoryTotalsText(totals)}"

internal fun darkInsightsFailureText(failure: P806SnapshotFailure): String =
    when (failure) {
        P806SnapshotFailure.Unavailable -> "洞察数据暂时不可用，请稍后重试"
        P806SnapshotFailure.CatalogVersionMismatch -> DARK_INSIGHTS_CATALOG_UPDATED_MESSAGE
        P806SnapshotFailure.MissingProjection -> "账目缺少统计时间，洞察暂时无法展示"
        P806SnapshotFailure.OccurredAtUnparseable -> "存在无法解析的发生时间，洞察暂时无法展示"
        P806SnapshotFailure.InvalidWindow -> "统计期间无效，请重新选择"
        P806SnapshotFailure.InvalidState -> DARK_INSIGHTS_REPORT_INVALID_MESSAGE
        is P806SnapshotFailure.CatalogReference -> DARK_INSIGHTS_REPORT_INVALID_MESSAGE
    }

internal fun darkInsightsSummaryWarning(
    data: DarkInsightsReportData,
    budgetProgress: DarkBudgetProgress?,
): Boolean = data.isWarning || budgetProgress?.isOverspent == true

internal fun darkInsightsResolvedMonth(data: DarkInsightsReportData): YearMonth? = data.resolvedPeriod?.let { period -> YearMonth(period.startDate.year, period.startDate.month) }

internal fun darkInsightsTrendMonths(
    endingMonth: YearMonth,
    count: Int = DARK_INSIGHTS_TREND_MONTH_COUNT,
): List<YearMonth> = if (count <= 0) emptyList() else MonthlyBuckets.monthWindow(endingMonth, size = count)

internal fun darkInsightsTrendMonthLabel(month: YearMonth): String = "${month.year}年${month.month.ordinal + 1}月"

internal fun darkInsightsBudgetUsedText(budget: DarkBudgetProgress): String = "已用 ${budget.usedText} / 额度 ${budget.limitText}"

internal fun darkInsightsBudgetStatusText(budget: DarkBudgetProgress): String? =
    budget.overspentText?.let { overspent -> "已超支 $overspent" }
        ?: budget.remainingText?.let { remaining -> "剩余 $remaining" }

// ---------------------------------------------------------------- category expansion (pure)

internal fun darkInsightsCategoryInitialExpansion(): Set<CategoryId> = emptySet()

internal fun darkInsightsCategoryIsExpanded(
    expanded: Set<CategoryId>,
    categoryId: CategoryId,
): Boolean = categoryId in expanded

internal fun darkInsightsCategoryToggled(
    expanded: Set<CategoryId>,
    categoryId: CategoryId,
): Set<CategoryId> = if (categoryId in expanded) expanded - categoryId else expanded + categoryId

internal fun darkInsightsCategoryExpansionMarker(expanded: Boolean): String = if (expanded) "▾" else "▸"

internal fun darkInsightsCategoryExpandActionLabel(categoryName: String): String = "展开或收起$categoryName"

internal fun darkInsightsCategoryVisibleChildren(
    node: DarkInsightsCategoryNode,
    expanded: Boolean,
): List<DarkInsightsCategoryNode> = if (expanded) node.children else emptyList()

// ---------------------------------------------------------------- visual weights (0f..1f only)

internal fun darkInsightsAbsMinorUnits(minorUnits: Long): Long =
    when {
        minorUnits == Long.MIN_VALUE -> Long.MAX_VALUE
        minorUnits < 0L -> -minorUnits
        else -> minorUnits
    }

/**
 * A presentation-only ratio in 0f..1f for one bar. It never touches amount arithmetic: the
 * caller only uses the result to size a visual bar. Zero/negative denominators yield 0f and any
 * magnitude at or beyond [maxValue] yields 1f.
 */
internal fun darkInsightsRatioWeight(
    valueMinorUnits: Long,
    maxValueMinorUnits: Long,
): Float {
    if (maxValueMinorUnits <= 0L) return 0f
    val magnitude = darkInsightsAbsMinorUnits(valueMinorUnits)
    if (magnitude <= 0L) return 0f
    if (magnitude >= maxValueMinorUnits) return 1f
    return (magnitude.toFloat() / maxValueMinorUnits.toFloat()).coerceIn(0f, 1f)
}

/** Monochrome accent alpha tiers: 1f / 0.7f / 0.45f / 0.25f / 0.12f. */
internal fun darkInsightsAlphaTier(weight: Float): Float =
    when {
        weight >= 0.8f -> 1f
        weight >= 0.55f -> 0.7f
        weight >= 0.3f -> 0.45f
        weight >= 0.1f -> 0.25f
        else -> 0.12f
    }

internal fun darkInsightsBudgetUsedWeight(
    netExpenseMinorUnits: Long,
    limitMinorUnits: Long,
): Float {
    if (limitMinorUnits <= 0L || netExpenseMinorUnits <= 0L) return 0f
    if (netExpenseMinorUnits >= limitMinorUnits) return 1f
    return (netExpenseMinorUnits.toFloat() / limitMinorUnits.toFloat()).coerceIn(0f, 1f)
}

/** Per-currency maximum magnitude used to scale a category section's bars, never cross-currency. */
internal data class DarkInsightsSectionScale(
    val maxByCurrency: Map<CurrencyUnit, Long>,
) {
    fun weightFor(total: DarkInsightsCategoryAmount): Float {
        val net = total.netMinorUnits ?: return 0f
        return darkInsightsRatioWeight(net, maxByCurrency[total.currency] ?: 0L)
    }
}

internal fun darkInsightsSectionScale(
    categories: List<DarkInsightsCategoryNode>,
    uncategorized: List<DarkInsightsCategoryAmount>,
): DarkInsightsSectionScale {
    val maxByCurrency = LinkedHashMap<CurrencyUnit, Long>()

    fun record(totals: List<DarkInsightsCategoryAmount>) {
        for (total in totals) {
            val net = total.netMinorUnits ?: continue
            val magnitude = darkInsightsAbsMinorUnits(net)
            if (magnitude <= 0L) continue
            val existing = maxByCurrency[total.currency] ?: 0L
            if (magnitude > existing) maxByCurrency[total.currency] = magnitude
        }
    }

    fun walk(nodes: List<DarkInsightsCategoryNode>) {
        for (node in nodes) {
            record(node.totals)
            walk(node.children)
        }
    }
    walk(categories)
    record(uncategorized)
    return DarkInsightsSectionScale(maxByCurrency.toMap())
}
