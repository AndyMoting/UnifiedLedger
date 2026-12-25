package com.unifiedledger.ui

import com.unifiedledger.application.P806CategoryCurrencyTotal
import com.unifiedledger.application.P806CategoryView
import com.unifiedledger.application.P806Period
import com.unifiedledger.application.P806PeriodKind
import com.unifiedledger.application.P806SnapshotFailure
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.shell.DARK_INSIGHTS_CATALOG_UPDATED_MESSAGE
import com.unifiedledger.ui.shell.DARK_INSIGHTS_REPORT_INVALID_MESSAGE
import com.unifiedledger.ui.shell.DarkBudgetProgress
import com.unifiedledger.ui.shell.DarkInsightsCategoryAmount
import com.unifiedledger.ui.shell.DarkInsightsCategoryNode
import com.unifiedledger.ui.shell.DarkInsightsReportResult
import com.unifiedledger.ui.shell.DarkInsightsTrendData
import com.unifiedledger.ui.shell.DarkInsightsTrendSeries
import com.unifiedledger.ui.shell.darkInsightsAbsMinorUnits
import com.unifiedledger.ui.shell.darkInsightsAlphaTier
import com.unifiedledger.ui.shell.darkInsightsBudgetStatusText
import com.unifiedledger.ui.shell.darkInsightsBudgetUsedText
import com.unifiedledger.ui.shell.darkInsightsBudgetUsedWeight
import com.unifiedledger.ui.shell.darkInsightsCategoryAccessibilityText
import com.unifiedledger.ui.shell.darkInsightsCategoryExpandActionLabel
import com.unifiedledger.ui.shell.darkInsightsCategoryExpansionMarker
import com.unifiedledger.ui.shell.darkInsightsCategoryInitialExpansion
import com.unifiedledger.ui.shell.darkInsightsCategoryIsExpanded
import com.unifiedledger.ui.shell.darkInsightsCategoryRowText
import com.unifiedledger.ui.shell.darkInsightsCategoryToggled
import com.unifiedledger.ui.shell.darkInsightsCategoryVisibleChildren
import com.unifiedledger.ui.shell.darkInsightsCurrencySummaryFrom
import com.unifiedledger.ui.shell.darkInsightsEmptyText
import com.unifiedledger.ui.shell.darkInsightsFailureText
import com.unifiedledger.ui.shell.darkInsightsPeriodForKind
import com.unifiedledger.ui.shell.darkInsightsPeriodLabel
import com.unifiedledger.ui.shell.darkInsightsRatioWeight
import com.unifiedledger.ui.shell.darkInsightsReportDataFrom
import com.unifiedledger.ui.shell.darkInsightsReportResultFrom
import com.unifiedledger.ui.shell.darkInsightsSectionScale
import com.unifiedledger.ui.shell.darkInsightsSummaryWarning
import com.unifiedledger.ui.shell.darkInsightsTransactionCountText
import com.unifiedledger.ui.shell.darkInsightsTrendDataFrom
import com.unifiedledger.ui.shell.darkInsightsTrendMonthLabel
import com.unifiedledger.ui.shell.darkInsightsTrendMonths
import com.unifiedledger.ui.shell.darkInsightsUncategorizedRowText
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkInsightsProjectionTest {
    @Test
    fun reportMappingKeepsCurrenciesSeparateAndBuildsReadySummaryTexts() {
        val view =
            darkInsightsReportView(
                currencies =
                    listOf(
                        darkInsightsCurrencyView(
                            darkInsightsCny,
                            income = 5_000L,
                            netExpense = 3_500L,
                            dailyAverage = 117L,
                            count = 4,
                        ),
                        darkInsightsCurrencyView(
                            darkInsightsUsd,
                            income = 1_000L,
                            netExpense = 200L,
                            dailyAverage = 7L,
                            count = 2,
                        ),
                    ),
                transactionCount = 6,
            )
        val result = darkInsightsReportResultFrom(view, P806Period(P806PeriodKind.MONTH))
        val ready = assertIs<DarkInsightsReportResult.Ready>(result)
        assertEquals(P806PeriodKind.MONTH, ready.data.periodKind)
        assertEquals(darkInsightsMonthPeriod(), ready.data.resolvedPeriod)
        assertEquals(2, ready.data.currencies.size)
        val cnyRow = ready.data.currencies.first { row -> row.currency == darkInsightsCny }
        val usdRow = ready.data.currencies.first { row -> row.currency == darkInsightsUsd }
        assertEquals("常规收入 50.00 CNY", cnyRow.incomeLineText)
        assertEquals("净支出 35.00 CNY", cnyRow.netExpenseLineText)
        assertEquals("结余 15.00 CNY", cnyRow.balanceLineText)
        assertEquals("日均 1.17 CNY", cnyRow.dailyAverageLineText)
        assertEquals("15.00 CNY", cnyRow.balanceValueText)
        assertFalse(cnyRow.isNegativeBalance)
        assertEquals("常规收入 10.00 USD", usdRow.incomeLineText)
        assertEquals("净支出 2.00 USD", usdRow.netExpenseLineText)
        assertEquals("结余 8.00 USD", usdRow.balanceLineText)
        assertEquals("日均 0.07 USD", usdRow.dailyAverageLineText)
        assertEquals(listOf(1_500L, 800L), ready.data.currencies.map { row -> row.balanceMinorUnits })
        assertEquals("普通收支笔数：6", darkInsightsTransactionCountText(ready.data))
        assertEquals("月：2026-11-01 至 2026-11-30（30 天）", darkInsightsPeriodLabel(P806PeriodKind.MONTH, ready.data.resolvedPeriod))
        assertFalse(darkInsightsSummaryWarning(ready.data, null))
    }

    @Test
    fun noPeriodAndZeroContributionAreDistinctHonestEmptyStates() {
        val noPeriodView =
            darkInsightsReportView(
                period = null,
                currencies = emptyList(),
                transactionCount = 0,
                span = null,
            )
        val noPeriod =
            assertIs<DarkInsightsReportResult.Empty>(
                darkInsightsReportResultFrom(noPeriodView, P806Period(P806PeriodKind.ALL)),
            )
        assertTrue(noPeriod.data.hasNoPeriod)
        assertTrue(noPeriod.data.isEmpty)
        assertTrue(noPeriod.data.currencies.isEmpty())
        assertEquals("普通收支笔数：暂无", darkInsightsTransactionCountText(noPeriod.data))
        assertEquals("全部：暂无统计期间", darkInsightsPeriodLabel(P806PeriodKind.ALL, noPeriod.data.resolvedPeriod))
        assertEquals("还没有可统计的账目记录，暂无法展示金额与日均。", darkInsightsEmptyText(noPeriod.data))

        val zeroView =
            darkInsightsReportView(
                currencies =
                    listOf(
                        darkInsightsCurrencyView(
                            darkInsightsCny,
                            income = 0L,
                            netExpense = 0L,
                            dailyAverage = 0L,
                            count = 0,
                        ),
                    ),
                transactionCount = 0,
            )
        val zero =
            assertIs<DarkInsightsReportResult.Empty>(
                darkInsightsReportResultFrom(zeroView, P806Period(P806PeriodKind.MONTH)),
            )
        assertFalse(zero.data.hasNoPeriod)
        assertEquals(darkInsightsMonthPeriod(), zero.data.resolvedPeriod)
        assertEquals("该期间暂无普通收支记录。", darkInsightsEmptyText(zero.data))
        assertEquals("普通收支笔数：0", darkInsightsTransactionCountText(zero.data))
        assertEquals(
            "净支出 0.00 CNY",
            zero.data.currencies
                .single()
                .netExpenseLineText,
        )
    }

    @Test
    fun dailyAverageIsAnEmDashWhenNotApplicable() {
        val row = darkInsightsCurrencySummaryFrom(darkInsightsCurrencyView(dailyAverage = null))
        assertEquals("日均 —", row.dailyAverageLineText)
        assertEquals("结余 15.00 CNY", row.balanceLineText)
        val negative =
            darkInsightsCurrencySummaryFrom(
                darkInsightsCurrencyView(income = 1_000L, netExpense = 3_500L),
            )
        assertTrue(negative.isNegativeBalance)
        assertEquals("结余 -25.00 CNY", negative.balanceLineText)
    }

    @Test
    fun periodHelpersCoverAllFourSelectorKindsAndLoadingPlaceholders() {
        assertEquals(P806Period(P806PeriodKind.WEEK), darkInsightsPeriodForKind(P806PeriodKind.WEEK))
        assertEquals(P806Period(P806PeriodKind.MONTH), darkInsightsPeriodForKind(P806PeriodKind.MONTH))
        assertEquals(P806Period(P806PeriodKind.YEAR), darkInsightsPeriodForKind(P806PeriodKind.YEAR))
        assertEquals(P806Period(P806PeriodKind.ALL), darkInsightsPeriodForKind(P806PeriodKind.ALL))
        assertEquals("月：读取中", darkInsightsPeriodLabel(P806PeriodKind.MONTH, null, loading = true))
        assertEquals("周：暂无统计期间", darkInsightsPeriodLabel(P806PeriodKind.WEEK, null))
        assertEquals("月：2026-11-01 至 2026-11-30（30 天）", darkInsightsPeriodLabel(P806PeriodKind.MONTH, darkInsightsMonthPeriod()))
        assertEquals("年：2026-11-01 至 2026-11-30（30 天）", darkInsightsPeriodLabel(P806PeriodKind.YEAR, darkInsightsMonthPeriod()))
    }

    @Test
    fun categoryMappingPreservesTreeAndRendersExactPerCurrencyTotalsAndUncategorized() {
        val breakfast =
            P806CategoryView(
                CategoryId("c-breakfast"),
                "早餐",
                listOf(P806CategoryCurrencyTotal(darkInsightsCny, 800L, 0L)),
                emptyList(),
            )
        val dinner =
            P806CategoryView(
                CategoryId("c-dinner"),
                "晚餐",
                listOf(
                    P806CategoryCurrencyTotal(darkInsightsCny, 1_200L, -200L),
                    P806CategoryCurrencyTotal(darkInsightsUsd, 500L, 0L),
                ),
                emptyList(),
            )
        val food =
            P806CategoryView(
                CategoryId("c-food"),
                "餐饮",
                listOf(
                    P806CategoryCurrencyTotal(darkInsightsCny, 2_000L, -200L),
                    P806CategoryCurrencyTotal(darkInsightsUsd, 500L, 0L),
                ),
                listOf(breakfast, dinner),
            )
        val view =
            darkInsightsReportView(
                expenseCategories = listOf(food),
                uncategorizedExpense = listOf(P806CategoryCurrencyTotal(darkInsightsCny, 400L, 0L)),
            )
        val data = darkInsightsReportDataFrom(view, P806Period(P806PeriodKind.MONTH))
        val mapped = data.expenseCategories.single()
        assertEquals("餐饮", mapped.name)
        assertEquals(listOf("早餐", "晚餐"), mapped.children.map { child -> child.name })
        assertEquals(listOf(darkInsightsCny, darkInsightsUsd), mapped.totals.map { total -> total.currency })
        assertEquals(1_800L, mapped.totals.first { total -> total.currency == darkInsightsCny }.netMinorUnits)
        assertEquals(500L, mapped.totals.first { total -> total.currency == darkInsightsUsd }.netMinorUnits)
        assertEquals(
            1_000L,
            mapped.children
                .last()
                .totals
                .first { total -> total.currency == darkInsightsCny }
                .netMinorUnits,
        )
        assertEquals("餐饮：18.00 CNY，5.00 USD", darkInsightsCategoryRowText(mapped))
        assertEquals("一级分类 餐饮，合计 18.00 CNY，5.00 USD", darkInsightsCategoryAccessibilityText(mapped, 1))
        assertEquals("二级分类 早餐，合计 8.00 CNY", darkInsightsCategoryAccessibilityText(mapped.children.first(), 2))
        assertEquals("未分类：4.00 CNY", darkInsightsUncategorizedRowText(data.uncategorizedExpenseTotals))
        assertNull(darkInsightsUncategorizedRowText(emptyList()))

        val scale = darkInsightsSectionScale(listOf(mapped), data.uncategorizedExpenseTotals)
        assertEquals(1_800L, scale.maxByCurrency[darkInsightsCny])
        assertEquals(500L, scale.maxByCurrency[darkInsightsUsd])
        val breakfastWeight =
            scale.weightFor(
                mapped.children
                    .first()
                    .totals
                    .single(),
            )
        assertTrue(breakfastWeight > 0f && breakfastWeight < 1f)
        assertEquals(0.45f, darkInsightsAlphaTier(breakfastWeight))

        val initial = darkInsightsCategoryInitialExpansion()
        assertTrue(initial.isEmpty())
        assertTrue(!darkInsightsCategoryIsExpanded(initial, mapped.categoryId))
        assertTrue(darkInsightsCategoryVisibleChildren(mapped, expanded = false).isEmpty())
        assertEquals("▸", darkInsightsCategoryExpansionMarker(false))
        val opened = darkInsightsCategoryToggled(initial, mapped.categoryId)
        assertTrue(darkInsightsCategoryIsExpanded(opened, mapped.categoryId))
        assertEquals(mapped.children, darkInsightsCategoryVisibleChildren(mapped, expanded = true))
        assertEquals("▾", darkInsightsCategoryExpansionMarker(true))
        assertEquals("展开或收起餐饮", darkInsightsCategoryExpandActionLabel("餐饮"))
        assertTrue(darkInsightsCategoryToggled(opened, mapped.categoryId).isEmpty())
    }

    @Test
    fun sectionScaleNeverMixesCurrencies() {
        val cnyNode =
            DarkInsightsCategoryNode(
                CategoryId("c1"),
                "A",
                listOf(DarkInsightsCategoryAmount(darkInsightsCny, 5_000L, 0L)),
                emptyList(),
            )
        val usdNode =
            DarkInsightsCategoryNode(
                CategoryId("c2"),
                "B",
                listOf(DarkInsightsCategoryAmount(darkInsightsUsd, 50_000L, 0L)),
                emptyList(),
            )
        val scale = darkInsightsSectionScale(listOf(cnyNode, usdNode), emptyList())
        assertEquals(5_000L, scale.maxByCurrency[darkInsightsCny])
        assertEquals(50_000L, scale.maxByCurrency[darkInsightsUsd])
        assertEquals(1f, scale.weightFor(cnyNode.totals.single()))
        assertEquals(1f, scale.weightFor(usdNode.totals.single()))
        val cnyHalf =
            DarkInsightsCategoryNode(
                CategoryId("c3"),
                "C",
                listOf(DarkInsightsCategoryAmount(darkInsightsCny, 2_500L, 0L)),
                emptyList(),
            )
        val scaleWithHalf = darkInsightsSectionScale(listOf(cnyNode, usdNode, cnyHalf), emptyList())
        assertEquals(0.5f, scaleWithHalf.weightFor(cnyHalf.totals.single()))
    }

    @Test
    fun visualWeightsStayInZeroToOneAndGuardZeroNegativeAndExtremeValues() {
        assertEquals(0f, darkInsightsRatioWeight(100L, 0L))
        assertEquals(0f, darkInsightsRatioWeight(100L, -50L))
        assertEquals(0f, darkInsightsRatioWeight(0L, 100L))
        assertEquals(1f, darkInsightsRatioWeight(150L, 100L))
        assertEquals(1f, darkInsightsRatioWeight(-100L, 100L))
        assertEquals(0.5f, darkInsightsRatioWeight(50L, 100L))
        assertEquals(1f, darkInsightsRatioWeight(Long.MIN_VALUE, Long.MAX_VALUE))
        assertEquals(Long.MAX_VALUE, darkInsightsAbsMinorUnits(Long.MIN_VALUE))
        assertEquals(1f, darkInsightsAlphaTier(1f))
        assertEquals(0.7f, darkInsightsAlphaTier(0.6f))
        assertEquals(0.45f, darkInsightsAlphaTier(0.44f))
        assertEquals(0.25f, darkInsightsAlphaTier(0.2f))
        assertEquals(0.12f, darkInsightsAlphaTier(0.01f))
        assertEquals(0f, darkInsightsBudgetUsedWeight(100L, 0L))
        assertEquals(0f, darkInsightsBudgetUsedWeight(-100L, 100L))
        assertEquals(0.5f, darkInsightsBudgetUsedWeight(50L, 100L))
        assertEquals(1f, darkInsightsBudgetUsedWeight(150L, 100L))
    }

    @Test
    fun trendMappingGroupsByCurrencyAndKeepsMonthOrder() {
        val october =
            darkInsightsMonthlyActivity(
                YearMonth(2026, 10),
                listOf(darkInsightsMonthlyCurrency(darkInsightsCny, income = 0L, netExpense = 0L, count = 0)),
            )
        val november =
            darkInsightsMonthlyActivity(
                YearMonth(2026, 11),
                listOf(
                    darkInsightsMonthlyCurrency(darkInsightsCny, income = 5_000L, netExpense = 3_000L, count = 4),
                    darkInsightsMonthlyCurrency(darkInsightsUsd, income = 1_000L, netExpense = 200L, count = 2),
                ),
            )
        val data = darkInsightsTrendDataFrom(listOf(october, november))
        assertEquals(2, data.series.size)
        val cnySeries = data.series.first { series -> series.currency == darkInsightsCny }
        assertEquals(listOf(YearMonth(2026, 10), YearMonth(2026, 11)), cnySeries.points.map { point -> point.month })
        assertEquals(0L, cnySeries.points[0].netExpenseMinorUnits)
        assertEquals(3_000L, cnySeries.points[1].netExpenseMinorUnits)
        assertEquals(4, cnySeries.points[1].transactionCount)
        assertEquals(3_000L, cnySeries.maxNetExpenseMagnitude)
        assertEquals("30.00 CNY", cnySeries.points[1].netExpenseText)
        val usdSeries = data.series.first { series -> series.currency == darkInsightsUsd }
        assertEquals(1, usdSeries.points.size)
        assertEquals(YearMonth(2026, 11), usdSeries.points.single().month)
        assertEquals(200L, usdSeries.points.single().netExpenseMinorUnits)
        assertFalse(data.isEmpty)
        assertTrue(DarkInsightsTrendData(emptyList()).isEmpty)
        assertTrue(DarkInsightsTrendData(listOf(DarkInsightsTrendSeries(darkInsightsCny, emptyList()))).isEmpty)
        assertEquals(
            listOf(YearMonth(2026, 8), YearMonth(2026, 9), YearMonth(2026, 10), YearMonth(2026, 11)),
            darkInsightsTrendMonths(YearMonth(2026, 11)),
        )
        assertTrue(darkInsightsTrendMonths(YearMonth(2026, 11), count = 0).isEmpty())
        assertEquals("2026年11月", darkInsightsTrendMonthLabel(YearMonth(2026, 11)))
    }

    @Test
    fun budgetAndFailureCopyStayExactAndHonest() {
        val budget =
            DarkBudgetProgress(
                currency = darkInsightsCny,
                netExpenseMinorUnits = 3_000L,
                limitMinorUnits = 5_000L,
                remainingMinorUnits = 2_000L,
                overspentMinorUnits = 0L,
            )
        assertEquals("已用 30.00 CNY / 额度 50.00 CNY", darkInsightsBudgetUsedText(budget))
        assertEquals("剩余 20.00 CNY", darkInsightsBudgetStatusText(budget))
        assertFalse(budget.isOverspent)
        val overspent = budget.copy(remainingMinorUnits = null, overspentMinorUnits = 1_000L)
        assertTrue(overspent.isOverspent)
        assertEquals("已超支 10.00 CNY", darkInsightsBudgetStatusText(overspent))
        assertNull(darkInsightsBudgetStatusText(budget.copy(remainingMinorUnits = null, overspentMinorUnits = null)))

        val negativeData =
            darkInsightsReportDataFrom(
                darkInsightsReportView(
                    currencies =
                        listOf(
                            darkInsightsCurrencyView(income = 1_000L, netExpense = 3_500L),
                        ),
                ),
                P806Period(P806PeriodKind.MONTH),
            )
        assertTrue(darkInsightsSummaryWarning(negativeData, null))
        assertTrue(
            darkInsightsSummaryWarning(
                darkInsightsReportDataFrom(darkInsightsReportView(), P806Period(P806PeriodKind.MONTH)),
                overspent,
            ),
        )
        assertEquals(DARK_INSIGHTS_CATALOG_UPDATED_MESSAGE, darkInsightsFailureText(P806SnapshotFailure.CatalogVersionMismatch))
        assertEquals(DARK_INSIGHTS_REPORT_INVALID_MESSAGE, darkInsightsFailureText(P806SnapshotFailure.InvalidState))
        assertTrue(darkInsightsFailureText(P806SnapshotFailure.Unavailable).isNotEmpty())
    }
}
