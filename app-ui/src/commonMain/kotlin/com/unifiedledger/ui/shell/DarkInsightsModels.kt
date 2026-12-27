package com.unifiedledger.ui.shell

import com.unifiedledger.application.BUDGET_CONFIGURED_CURRENCY
import com.unifiedledger.application.BudgetAuthority
import com.unifiedledger.application.BudgetAuthorityReader
import com.unifiedledger.application.BudgetFailureCode
import com.unifiedledger.application.BudgetMonthView
import com.unifiedledger.application.BudgetTarget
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
import com.unifiedledger.application.budgetMonthKey
import com.unifiedledger.application.budgetScopeKey
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.budgetConfigStatusText
import com.unifiedledger.ui.budgetScopeLabel
import com.unifiedledger.ui.formatMinorUnits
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
internal const val DARK_INSIGHTS_GENERATION_CHANGED_MESSAGE = "账本数据已更新，请重试"
internal const val DARK_INSIGHTS_TREND_FAILED_MESSAGE = "近月趋势读取失败，请稍后再试"
internal const val DARK_INSIGHTS_TREND_UNAVAILABLE_MESSAGE = "近月趋势暂不可用"
internal const val DARK_INSIGHTS_TEMPORARY_UNAVAILABLE_MESSAGE = "洞察数据暂时不可用，请稍后重试"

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

internal fun darkInsightsPeriodForKind(
    kind: P806PeriodKind,
    month: YearMonth? = null,
    year: Int? = null,
): P806Period =
    when (kind) {
        P806PeriodKind.MONTH -> P806Period(kind, month = month)
        P806PeriodKind.YEAR -> P806Period(kind, year = year)
        else -> P806Period(kind)
    }

internal fun darkInsightsMonthLabel(month: YearMonth): String = "${month.year}年${month.month.ordinal + 1}月"

/** Label for the bare `< 2026年12月 >` / `< 2026年 >` stepper shown above the insights cards. */
internal fun darkInsightsStepperLabel(
    kind: P806PeriodKind,
    selectedMonth: YearMonth?,
    selectedYear: Int?,
    resolvedPeriod: P806ResolvedPeriod?,
    fallbackMonth: YearMonth,
): String =
    when (kind) {
        P806PeriodKind.MONTH -> {
            val month =
                selectedMonth
                    ?: resolvedPeriod?.let { period -> YearMonth(period.startDate.year, period.startDate.month) }
                    ?: fallbackMonth
            darkInsightsMonthLabel(month)
        }
        P806PeriodKind.YEAR -> {
            val year = selectedYear ?: resolvedPeriod?.startDate?.year ?: fallbackMonth.year
            "${year}年"
        }
        else -> p806ReportPeriodKindLabel(kind)
    }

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
        "还没有可统计的账目记录，暂无法展示金额与日均。"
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

internal fun darkInsightsUncategorizedLabel(): String = "未分类"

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

/**
 * Natural-month guard for the budget module: only a month period yields a concrete budget month.
 * A year/all/custom report never contributes a month anchor, so a full-year sum can never be
 * compared against a monthly budget limit. A month-kind report with no resolved period (empty
 * ledger) and no explicit anchor falls back to the current Shanghai month.
 */
internal fun darkInsightsBudgetMonthFor(
    periodKind: P806PeriodKind,
    selectedMonth: YearMonth?,
    reportData: DarkInsightsReportData?,
    fallbackMonth: YearMonth,
): YearMonth? =
    if (periodKind != P806PeriodKind.MONTH) {
        null
    } else {
        selectedMonth
            ?: reportData
                ?.takeIf { data -> data.periodKind == P806PeriodKind.MONTH }
                ?.let(::darkInsightsResolvedMonth)
            ?: fallbackMonth
    }

internal fun darkInsightsTrendMonths(
    endingMonth: YearMonth,
    count: Int = DARK_INSIGHTS_TREND_MONTH_COUNT,
): List<YearMonth> = if (count <= 0) emptyList() else MonthlyBuckets.monthWindow(endingMonth, size = count)

internal fun darkInsightsTrendMonthLabel(month: YearMonth): String = "${month.year}年${month.month.ordinal + 1}月"

internal fun darkInsightsBudgetUsedText(budget: DarkBudgetProgress): String = "已用 ${budget.usedText} / 额度 ${budget.limitText}"

internal fun darkInsightsBudgetStatusText(
    budget: DarkBudgetProgress,
    masked: Boolean = false,
): String? =
    if (masked) {
        DARK_BUDGET_MASKED_STATUS_TEXT
    } else {
        budget.overspentText?.let { overspent -> "已超支 $overspent" }
            ?: budget.remainingText?.let { remaining -> "剩余 $remaining" }
    }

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
 * magnitude at or beyond [maxValue] yields 1f. The conversion goes through bounded integer basis
 * points so no raw `Long.toFloat()` money ratio is ever formed.
 */
internal fun darkInsightsRatioWeight(
    valueMinorUnits: Long,
    maxValueMinorUnits: Long,
): Float =
    darkInsightsRatioBasisPoints(valueMinorUnits, maxValueMinorUnits) /
        DARK_INSIGHTS_FULL_BASIS_POINTS.toFloat()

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
    return darkInsightsRatioBasisPoints(netExpenseMinorUnits, limitMinorUnits) /
        DARK_INSIGHTS_FULL_BASIS_POINTS.toFloat()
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

// ---------------------------------------------------------------- budget editor models

internal const val DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE = "当前暂不支持设置预算"
internal const val DARK_BUDGET_EDITOR_READ_FAILED_MESSAGE = "预算设置读取失败，请稍后再试"
internal const val DARK_BUDGET_EDITOR_INVALID_MESSAGE = "预算数据不一致，暂时无法设置"
internal const val DARK_BUDGET_GENERATION_CHANGED_MESSAGE = "账本数据已更新，请重试"
internal const val DARK_BUDGET_WRITE_UNKNOWN_MESSAGE = "提交结果未确认，请刷新预算查看上次修改是否已保存，暂勿重复提交。"
internal const val DARK_BUDGET_SAVED_READBACK_FAILED_MESSAGE = "预算已保存，但最新设置读取失败，请点「重试」重新读取"
internal const val DARK_BUDGET_CONFLICT_READBACK_FAILED_MESSAGE = "预算已在别处更新，但最新设置读取失败，请点「重试」重新读取；你的输入已保留"
internal const val DARK_BUDGET_CONFLICT_REFRESHING_MESSAGE = "预算刚被更新，正在刷新最新设置…"
internal const val DARK_BUDGET_UNKNOWN_READBACK_FAILED_MESSAGE = "提交结果未确认，最新预算设置读取失败，请点「重试」重新读取；你的输入已保留"
internal const val DARK_BUDGET_SUBMISSION_FROZEN_MESSAGE = "上次提交结果未确认，已暂停该预算的再次提交，请先核对当前设置。"
internal const val DARK_BUDGET_FROZEN_RECONCILE_HINT = "请核对当前设置与额度；确认已核对后可解除锁定。"
internal const val DARK_BUDGET_FROZEN_RELOAD_ACTION = "重新读取当前设置"
internal const val DARK_BUDGET_RECONCILE_FROZEN_ACTION = "确认已核对，解除锁定"
internal const val DARK_BUDGET_FROZEN_RECONCILED_MESSAGE = "已核对当前设置，可重新编辑该预算"
internal const val DARK_BUDGET_TARGET_MISMATCH_MESSAGE = "账本已切换或恢复，本次预算编辑已失效，请重新进入预算设置"
internal const val DARK_BUDGET_LIMIT_INVALID_MESSAGE = "请输入有效额度（非负数，最多两位小数）"
internal const val DARK_BUDGET_INACTIVE_CATEGORY_MESSAGE = "已停用的分类不能新增预算"
internal const val DARK_BUDGET_CLOSE_UNAVAILABLE_MESSAGE = "当前没有可关闭的预算"

/**
 * The three distinct configuration states of one scope. A configured monitored zero limit is
 * [Monitored] with `limitMinorUnits == 0L` — never conflated with [Unconfigured] or [Closed].
 */
sealed interface DarkBudgetConfigState {
    data object Unconfigured : DarkBudgetConfigState

    data class Monitored(
        val limitMinorUnits: Long,
    ) : DarkBudgetConfigState

    data object Closed : DarkBudgetConfigState
}

data class DarkBudgetEditorEntry(
    val scope: BudgetScope,
    val categoryId: CategoryId?,
    val label: String,
    val categoryActive: Boolean,
    val state: DarkBudgetConfigState,
    val revision: Long,
    val netExpenseMinorUnits: Long?,
) {
    val limitMinorUnits: Long? get() = (state as? DarkBudgetConfigState.Monitored)?.limitMinorUnits
    val isUnconfigured: Boolean get() = state is DarkBudgetConfigState.Unconfigured
    val isMonitored: Boolean get() = state is DarkBudgetConfigState.Monitored
    val isClosed: Boolean get() = state is DarkBudgetConfigState.Closed
}

/** One active EXPENSE category that can receive a fresh binding (expected revision `0`). */
data class DarkBudgetCategoryChoice(
    val categoryId: CategoryId,
    val name: String,
    val expectedRevision: Long = 0L,
) {
    val scope: BudgetScope get() = BudgetScope.Category(categoryId)
}

data class DarkBudgetEditorState(
    val month: YearMonth,
    val currency: CurrencyUnit,
    val total: DarkBudgetEditorEntry,
    val categories: List<DarkBudgetEditorEntry>,
    val addableCategories: List<DarkBudgetCategoryChoice>,
) {
    val entries: List<DarkBudgetEditorEntry> get() = listOf(total) + categories
    val hasConfiguredBudget: Boolean get() = total.isMonitored || total.isClosed || categories.isNotEmpty()
    val isEmpty: Boolean get() = !hasConfiguredBudget

    fun entryFor(scope: BudgetScope): DarkBudgetEditorEntry? = entries.firstOrNull { entry -> entry.scope == scope }
}

sealed interface DarkBudgetEditorStateResult {
    data class Loaded(
        val state: DarkBudgetEditorState,
    ) : DarkBudgetEditorStateResult

    data class Unavailable(
        val message: String,
    ) : DarkBudgetEditorStateResult
}

sealed interface DarkBudgetWriteResult {
    data class Accepted(
        val newRevision: Long,
    ) : DarkBudgetWriteResult

    data class NoChange(
        val newRevision: Long,
    ) : DarkBudgetWriteResult

    data class Conflict(
        val failureCode: BudgetFailureCode,
    ) : DarkBudgetWriteResult

    data class Rejected(
        val failureCode: BudgetFailureCode,
    ) : DarkBudgetWriteResult

    data class Unavailable(
        val message: String,
    ) : DarkBudgetWriteResult

    /** The write may have reached the ledger but its outcome could not be confirmed. */
    data class Unknown(
        val message: String,
    ) : DarkBudgetWriteResult
}

internal fun darkBudgetConfigStateText(
    entry: DarkBudgetEditorEntry,
    currency: CurrencyUnit,
    masked: Boolean = false,
): String {
    // Masked surfaces must not reveal whether a scope is unset, monitored or closed through
    // distinct copy; every state renders the same neutral line.
    if (masked) return DARK_BUDGET_MASKED_VALUE
    val text =
        budgetConfigStatusText(
            revision = entry.revision,
            closed = entry.isClosed,
            limitMinorUnits = entry.limitMinorUnits,
            currency = currency,
        )
    return text
}

internal fun darkBudgetUsedText(
    entry: DarkBudgetEditorEntry,
    currency: CurrencyUnit,
    masked: Boolean = false,
): String? {
    if (masked) return null
    val net = entry.netExpenseMinorUnits ?: return null
    val text = "已用 ${formatMinorUnits(net, currency.precision)} ${currency.code}"
    return text
}

internal fun darkBudgetFailureMessage(code: BudgetFailureCode): String =
    when (code) {
        BudgetFailureCode.BUDGET_LIMIT_NEGATIVE -> "预算额度不能为负数"
        BudgetFailureCode.BUDGET_SCOPE_UNSUPPORTED -> "当前不支持该预算范围"
        BudgetFailureCode.BUDGET_SCOPE_CATEGORY_INVALID -> "所选分类不可设置预算，请刷新后重试"
        BudgetFailureCode.BUDGET_CURRENCY_UNSUPPORTED -> "当前币种暂不支持设置预算"
        BudgetFailureCode.BUDGET_REVISION_CONFLICT -> "预算刚被更新，已刷新最新设置，请核对后重试"
        BudgetFailureCode.REQUEST_IDENTITY_CONFLICT -> "提交信息与原操作不一致，请刷新后重试"
        BudgetFailureCode.BUDGET_CONSTRAINT_VIOLATION -> "预算未能保存，请检查填写内容后重试"
    }

internal fun darkBudgetWriteNoticeText(result: DarkBudgetWriteResult): String =
    when (result) {
        is DarkBudgetWriteResult.Accepted -> "预算已保存"
        is DarkBudgetWriteResult.NoChange -> "预算已保存，无需重复提交"
        is DarkBudgetWriteResult.Conflict -> darkBudgetFailureMessage(result.failureCode)
        is DarkBudgetWriteResult.Rejected -> darkBudgetFailureMessage(result.failureCode)
        is DarkBudgetWriteResult.Unavailable -> result.message
        is DarkBudgetWriteResult.Unknown -> result.message
    }

/**
 * Builds the editor state from one landed month view, the current catalog and the per-scope
 * authority reader. Returns `null` when the view and the authority disagree (a configured scope
 * without an authority row, or a non-category observation) so the caller fails closed instead of
 * inventing a revision or a limit. Unconfigured scopes carry revision `0`; closed scopes keep their
 * revision and a `null` limit; a monitored zero keeps `Monitored(0L)`.
 */
internal fun darkBudgetEditorStateFrom(
    ledgerId: LedgerId,
    month: YearMonth,
    view: BudgetMonthView,
    catalog: LedgerCatalog,
    authorityReader: BudgetAuthorityReader,
): DarkBudgetEditorState? {
    val currency = BUDGET_CONFIGURED_CURRENCY
    val categoryByName = catalog.categories.associateBy { category -> category.id }

    fun targetFor(scope: BudgetScope): BudgetTarget =
        BudgetTarget(
            ledgerId = ledgerId,
            monthKey = budgetMonthKey(month),
            currency = currency,
            scopeKey = budgetScopeKey(scope),
            scopeCategoryId = (scope as? BudgetScope.Category)?.categoryId,
        )

    fun labelFor(scope: BudgetScope): String = budgetScopeLabel(scope) { categoryId -> categoryByName[categoryId]?.name }

    val totalObservation = view.total?.budgetMonth
    val totalAuthority = authorityReader.load(targetFor(BudgetScope.Total))
    if (totalObservation != null && totalAuthority == null) return null
    val total =
        darkBudgetEditorEntryFrom(
            scope = BudgetScope.Total,
            label = "总预算",
            categoryActive = true,
            authority = totalAuthority,
            netExpenseMinorUnits = totalObservation?.netExpenseMinorUnits,
            requireAuthority = false,
        ) ?: return null

    val configuredCategoryIds = LinkedHashSet<CategoryId>()
    val categories = ArrayList<DarkBudgetEditorEntry>(view.categories.size)
    for (observation in view.categories) {
        val budget = observation.budgetMonth
        val scope = budget.scope as? BudgetScope.Category ?: return null
        val categoryId = scope.categoryId
        configuredCategoryIds.add(categoryId)
        val authority = authorityReader.load(targetFor(scope)) ?: return null
        val entry =
            darkBudgetEditorEntryFrom(
                scope = scope,
                label = labelFor(scope),
                categoryActive = categoryByName[categoryId]?.active ?: false,
                authority = authority,
                netExpenseMinorUnits = budget.netExpenseMinorUnits,
                requireAuthority = true,
            ) ?: return null
        categories.add(entry)
    }

    val addable =
        catalog.categories
            .filter { category ->
                category.kind == CategoryKind.EXPENSE &&
                    category.active &&
                    category.id !in configuredCategoryIds
            }.sortedWith(compareBy({ it.parentId != null }, { it.name }))
            .map { category ->
                DarkBudgetCategoryChoice(
                    categoryId = category.id,
                    name = category.name,
                    expectedRevision = 0L,
                )
            }

    return DarkBudgetEditorState(
        month = month,
        currency = currency,
        total = total,
        categories = categories,
        addableCategories = addable,
    )
}

private fun darkBudgetEditorEntryFrom(
    scope: BudgetScope,
    label: String,
    categoryActive: Boolean,
    authority: BudgetAuthority?,
    netExpenseMinorUnits: Long?,
    requireAuthority: Boolean,
): DarkBudgetEditorEntry? {
    if (authority == null) {
        if (requireAuthority) return null
        return DarkBudgetEditorEntry(
            scope = scope,
            categoryId = (scope as? BudgetScope.Category)?.categoryId,
            label = label,
            categoryActive = categoryActive,
            state = DarkBudgetConfigState.Unconfigured,
            revision = 0L,
            netExpenseMinorUnits = netExpenseMinorUnits,
        )
    }
    val limit = authority.limitMinorUnits
    val state =
        when {
            limit != null -> DarkBudgetConfigState.Monitored(limit)
            authority.revision > 0L -> DarkBudgetConfigState.Closed
            else -> DarkBudgetConfigState.Unconfigured
        }
    return DarkBudgetEditorEntry(
        scope = scope,
        categoryId = (scope as? BudgetScope.Category)?.categoryId,
        label = label,
        categoryActive = categoryActive,
        state = state,
        revision = authority.revision,
        netExpenseMinorUnits = netExpenseMinorUnits,
    )
}
