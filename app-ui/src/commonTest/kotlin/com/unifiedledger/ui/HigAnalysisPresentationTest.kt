package com.unifiedledger.ui

import com.unifiedledger.application.BudgetMonth
import com.unifiedledger.application.BudgetMonthResult
import com.unifiedledger.application.BudgetMonthView
import com.unifiedledger.application.BudgetMonthViewResult
import com.unifiedledger.application.CategoryShareInput
import com.unifiedledger.application.CategoryShareProjection
import com.unifiedledger.application.CategoryShareRow
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.MonthlyCategoryCurrencyTotal
import com.unifiedledger.application.MonthlyCategoryTotal
import com.unifiedledger.application.MonthlyCurrencyActivity
import com.unifiedledger.application.MonthlyTrend
import com.unifiedledger.application.projectCategoryShares
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.ui.components.hig.HigShareBarRow
import com.unifiedledger.ui.components.hig.higBudgetProgress
import com.unifiedledger.ui.components.hig.higPercentHalfUp
import com.unifiedledger.ui.components.hig.higProgressFraction
import com.unifiedledger.ui.components.hig.higShareBarRows
import com.unifiedledger.ui.components.hig.higShareFraction
import com.unifiedledger.ui.components.hig.higTrendAxisTicks
import com.unifiedledger.ui.components.hig.higTrendBarSeries
import com.unifiedledger.ui.components.hig.higTrendHasMovement
import com.unifiedledger.ui.components.hig.higTrendMagnitude
import com.unifiedledger.ui.components.hig.higTrendMonthAxisLabel
import com.unifiedledger.ui.components.hig.higTrendNiceStepCeil
import com.unifiedledger.ui.hig.screens.HIG_ANALYSIS_BUDGET_CONFIG_ROW_TITLE
import com.unifiedledger.ui.hig.screens.HIG_ANALYSIS_CALENDAR_ROW_TITLE
import com.unifiedledger.ui.hig.screens.HIG_ANALYSIS_MORE_HEADER
import com.unifiedledger.ui.hig.screens.HIG_ANALYSIS_REPORT_ROW_TITLE
import com.unifiedledger.ui.hig.screens.HIG_ANALYSIS_SHARE_TITLE
import com.unifiedledger.ui.hig.screens.HIG_ANALYSIS_TREND_TITLE
import com.unifiedledger.ui.hig.screens.higAnalysisBudgetStateText
import com.unifiedledger.ui.hig.screens.higAnalysisBudgetTitle
import com.unifiedledger.ui.hig.screens.higAnalysisMoreEntries
import com.unifiedledger.ui.hig.screens.higAnalysisShareDetailRows
import com.unifiedledger.ui.hig.screens.higAnalysisShowsMoreAnalysis
import com.unifiedledger.ui.hig.screens.higAnalysisUncategorizedText
import com.unifiedledger.ui.hig.screens.higTrendMetricUnitText
import com.unifiedledger.ui.hig.screens.higTrendMonthFallbackRow
import com.unifiedledger.ui.hig.screens.higTrendMonthLineText
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * G2/G7's analysis presentation projection (spec §10.5, §9.22; D-S3-3-5): the frozen half-up shares, the
 * single-currency trend axis with its fail-closed cases, the half-up budget percent, the mask adoption
 * and the 更多分析 gate. Everything is pure — no composition, no device.
 */
class HigAnalysisPresentationTest {
    // ---- §10.5 item 5: the frozen share projection ----

    @Test
    fun theShareRowsKeepTheFrozenHalfUpPercentages() {
        val rows = shareRows(10_000L, 20_000L)
        assertEquals(listOf("66.7%", "33.3%"), rows.map { row -> row.percentText })
    }

    @Test
    fun aSingleCategoryIsExactlyOneHundredPercent() {
        val rows = shareRows(10_000L)
        assertEquals("100.0%", rows.single().percentText)
        assertEquals(1f, rows.single().fraction)
    }

    @Test
    fun theBarLengthIsTheTenthsRatioAndMaySumPastOne() {
        assertEquals(0.333f, higShareFraction(333L))
        assertEquals(1f, higShareFraction(1_500L))
        assertEquals(0f, higShareFraction(-1L))
    }

    @Test
    fun theShareAmountKeepsTheExactFormattingAndTheMaskTouchesOnlyThatRun() {
        val unmasked = shareRows(10_000L).single().amountText
        assertEquals("100.00 CNY", unmasked)
        val masked = higShareBarRows(cny, shareProjects(10_000L), masked = true).single().amountText
        assertEquals("•••• CNY", masked)
    }

    // ---- §10.5 item 6: the single-currency trend axis ----

    @Test
    fun theTrendAxisIsTheLedgerConfiguredCurrency() {
        val bars = higTrendBarSeries(trend(listOf(1_000L, 3_000L, 0L)), cny, masked = false)
        assertEquals(3, bars.size)
        assertEquals(listOf("1月", "2月", "3月"), bars.map { bar -> bar.label })
        assertEquals(listOf(false, false, true), bars.map { bar -> bar.current })
        assertEquals(0f, bars[2].fraction)
    }

    @Test
    fun theTrendDrawsNothingWithoutAConfiguredCurrency() {
        assertTrue(higTrendBarSeries(trend(listOf(1_000L)), null, masked = false).isEmpty())
    }

    @Test
    fun theTrendDrawsNothingWhenAMonthMissesTheCurrency() {
        val months =
            listOf(
                month(1, cnyActivity(1_000L)),
                month(
                    2,
                    MonthlyCurrencyActivity(usd, 0L, 5_000L, -5_000L, 5_000L, 0L, 1, emptyMap()),
                ),
            )
        assertTrue(higTrendBarSeries(MonthlyTrend(ledgerId, months.map { activity -> activity.month }, months), cny, masked = false).isEmpty())
    }

    @Test
    fun theTrendDrawsNothingWhenTheWindowSpentNothing() {
        assertTrue(higTrendBarSeries(trend(listOf(0L, 0L)), cny, masked = false).isEmpty())
    }

    @Test
    fun theTrendBarDescriptionCarriesTheMaskedAmount() {
        val bar = higTrendBarSeries(trend(listOf(1_000L)), cny, masked = true).single()
        assertTrue(bar.description.contains("••••"))
        assertFalse(bar.description.contains("10.00"))
    }

    @Test
    fun theMagnitudeKeepsTheMinimumValueExact() {
        assertEquals(5L, higTrendMagnitude(-5L))
        assertEquals(Long.MAX_VALUE, higTrendMagnitude(Long.MIN_VALUE))
    }

    @Test
    fun theTrendAxisLabelsCarryTheTwoDigitYearOnlyWhenTheWindowCrossesAYear() {
        assertEquals("25/12", higTrendMonthAxisLabel(YearMonth(2025, 12), crossYear = true))
        assertEquals("26/1", higTrendMonthAxisLabel(YearMonth(2026, 1), crossYear = true))
        assertEquals("12月", higTrendMonthAxisLabel(YearMonth(2025, 12), crossYear = false))
        val months =
            listOf(
                MonthlyActivity(ledgerId, YearMonth(2025, 12), listOf(cnyActivity(1_000L)), emptyList(), emptyList()),
                MonthlyActivity(ledgerId, YearMonth(2026, 1), listOf(cnyActivity(2_000L)), emptyList(), emptyList()),
            )
        val bars = higTrendBarSeries(MonthlyTrend(ledgerId, months.map { it.month }, months), cny, masked = false)
        assertEquals(listOf("25/12", "26/1"), bars.map { bar -> bar.label })
    }

    @Test
    fun theAxisTicksUseExactLongMinorUnitsAndTheUnifiedFormatter() {
        val ticks = higTrendAxisTicks(3_000L, precision = 2, masked = false)
        assertEquals(listOf(0L, 1_000L, 2_000L, 3_000L), ticks.map { tick -> tick.value })
        assertEquals(listOf("0.00", "10.00", "20.00", "30.00"), ticks.map { tick -> tick.text })
        assertEquals(listOf(0f, 1f / 3f, 2f / 3f, 1f), ticks.map { tick -> tick.fraction })
        val maskedTicks = higTrendAxisTicks(3_000L, precision = 2, masked = true)
        assertEquals("••••", maskedTicks.last().text)
        assertTrue(higTrendAxisTicks(0L, precision = 2, masked = false).isEmpty())
    }

    @Test
    fun theAxisStepAndTicksSurviveTheLongExtremes() {
        assertEquals(1L, higTrendNiceStepCeil(1L))
        assertEquals(2L, higTrendNiceStepCeil(2L))
        assertEquals(5L, higTrendNiceStepCeil(4L))
        assertEquals(10L, higTrendNiceStepCeil(9L))
        val extreme = higTrendAxisTicks(Long.MAX_VALUE, precision = 2, masked = false)
        assertTrue(extreme.size in 2..4)
        assertEquals(0L, extreme.first().value)
        assertEquals(1f, extreme.last().fraction)
        assertTrue(extreme.all { tick -> tick.value >= 0L })
    }

    @Test
    fun aZeroWindowHasNoMovement() {
        assertFalse(higTrendHasMovement(null))
        assertFalse(higTrendHasMovement(trend(listOf(0L, 0L))))
        assertTrue(higTrendHasMovement(trend(listOf(0L, 1_000L))))
    }

    // ---- §10.5 item 6's fallback: the frozen text line ----

    @Test
    fun theUnmaskedTrendLineIsTheFrozenProjection() {
        val month = month(1, cnyActivity(1_000L))
        assertEquals(trendMonthLineText(month), higTrendMonthLineText(month, masked = false))
    }

    @Test
    fun theMaskedTrendLineMasksOnlyTheAmounts() {
        val line = higTrendMonthLineText(month(1, cnyActivity(1_000L)), masked = true)
        assertTrue(line.contains("2026-01："))
        assertTrue(line.contains("••••"))
        assertFalse(line.contains("10.00"))
    }

    @Test
    fun theTrendHighlightFollowsTheSelectedMonth() {
        val series = higTrendBarSeries(trend(listOf(1_000L, 3_000L, 500L)), cny, masked = false, highlightMonth = YearMonth(2026, 2))
        assertEquals(listOf(false, true, false), series.map { bar -> bar.current })
        // Default (no selection) keeps highlighting the window's last month.
        assertEquals(listOf(false, false, true), higTrendBarSeries(trend(listOf(1_000L, 3_000L, 500L)), cny, masked = false).map { bar -> bar.current })
    }

    @Test
    fun theFallbackMonthProjectsStructuredCurrencyBlocks() {
        val row = higTrendMonthFallbackRow(month(1, cnyActivity(1_000L)), masked = false)
        assertEquals("2026-01", row.monthLabel)
        val block = row.blocks.single()
        assertEquals("CNY", block.currencyCode)
        assertEquals("10.00", block.netExpenseText)
        assertEquals("0.00", block.ordinaryIncomeText)
        assertEquals("-10.00", block.balanceText)
        assertTrue(higTrendMetricUnitText("普通收入", "0.00").contains(' '))
        // Multiple currencies stay separate blocks (never merged).
        val multi =
            MonthlyActivity(
                ledgerId = ledgerId,
                month = YearMonth(2026, 1),
                currencies =
                    listOf(
                        cnyActivity(1_000L),
                        MonthlyCurrencyActivity(usd, 0L, 5_000L, -5_000L, 5_000L, 0L, 1, emptyMap()),
                    ),
                expenseCategories = emptyList(),
                incomeCategories = emptyList(),
            )
        assertEquals(listOf("CNY", "USD"), higTrendMonthFallbackRow(multi, masked = true).blocks.map { it.currencyCode })
        assertEquals("该月无交易", higTrendMonthFallbackRow(month(1, cnyActivity(0L)).copy(currencies = emptyList()), masked = false).emptyText)
    }

    // ---- §10.5 item 7: the half-up budget percent ----

    @Test
    fun theBudgetPercentIsHalfUp() {
        assertEquals(33L, higPercentHalfUp(1L, 3L))
        assertEquals(67L, higPercentHalfUp(2L, 3L))
        assertEquals(50L, higPercentHalfUp(1L, 2L))
        assertEquals(100L, higPercentHalfUp(100L, 100L))
        assertEquals(150L, higPercentHalfUp(150L, 100L))
        assertEquals(0L, higPercentHalfUp(0L, 100L))
    }

    @Test
    fun theBudgetPercentIsFailClosedWithoutADomainValue() {
        assertNull(higPercentHalfUp(1L, 0L))
        assertNull(higPercentHalfUp(1L, -1L))
        assertNull(higPercentHalfUp(-1L, 100L))
    }

    @Test
    fun theBudgetBarClampsToTheFullBarWhenOverspent() {
        assertEquals(0.5f, higProgressFraction(100L, 200L))
        assertEquals(1f, higProgressFraction(300L, 200L))
        assertEquals(0f, higProgressFraction(-100L, 200L))
    }

    @Test
    fun theBudgetProgressNeedsAMonitoredTotal() {
        assertNull(higBudgetProgress(null, masked = false))
        assertNull(higBudgetProgress(BudgetMonthViewResult.Unavailable, masked = false))
        assertNull(higBudgetProgress(budgetView(limit = null, used = 1_000L), masked = false))
    }

    @Test
    fun theBudgetProgressStatesTheUsedTotalAndPercentMasked() {
        val progress = higBudgetProgress(budgetView(limit = 20_000L, used = 10_000L), masked = true)
        requireNotNull(progress)
        assertEquals("•••• CNY", progress.usedText)
        assertEquals("•••• CNY", progress.limitText)
        assertEquals("50%", progress.percentText)
        assertEquals(0.5f, progress.fraction)
    }

    // ---- §10.5 item 8: the 更多分析 rows (r1 P1-3: the three existing routes, no dead row) ----

    @Test
    fun moreAnalysisListsOnlyTheWiredExistingEntries() {
        assertFalse(higAnalysisShowsMoreAnalysis(higAnalysisMoreEntries(null, null, null)))
        val all = higAnalysisMoreEntries({}, {}, {})
        assertTrue(all.reportDrilldown)
        assertTrue(all.calendar)
        assertTrue(all.budgetConfig)
        assertTrue(higAnalysisShowsMoreAnalysis(all))
        // A partially wired graph keeps only the rows whose destination exists.
        val calendarOnly = higAnalysisMoreEntries(null, {}, null)
        assertFalse(calendarOnly.reportDrilldown)
        assertTrue(calendarOnly.calendar)
        assertFalse(calendarOnly.budgetConfig)
        assertTrue(higAnalysisShowsMoreAnalysis(calendarOnly))
    }

    @Test
    fun theMoreAnalysisRowLabelsAreTheExistingEntries() {
        assertEquals("本期全部明细", HIG_ANALYSIS_REPORT_ROW_TITLE)
        assertEquals("收支日历", HIG_ANALYSIS_CALENDAR_ROW_TITLE)
        assertEquals("预算配置", HIG_ANALYSIS_BUDGET_CONFIG_ROW_TITLE)
    }

    // ---- r1 P2-3: the exact detail and the explicit 无分类 line ----

    @Test
    fun theExactDetailKeepsEveryCategoryIncludingAZeroOne() {
        val categories =
            listOf(
                MonthlyCategoryTotal(CategoryId("category-1"), "餐饮", listOf(MonthlyCategoryCurrencyTotal(cny, 10_000L, 0L)), emptyList()),
                MonthlyCategoryTotal(CategoryId("category-2"), "交通", listOf(MonthlyCategoryCurrencyTotal(cny, 0L, 0L)), emptyList()),
            )
        val sections = androidCategoryShareSections(categories)
        val rows = higAnalysisShareDetailRows(sections, masked = false)
        assertEquals(listOf("餐饮", "交通"), rows.map { row -> row.name })
        assertEquals(listOf("100.00 CNY", "0.00 CNY"), rows.map { row -> row.amountText })
        val maskedRows = higAnalysisShareDetailRows(sections, masked = true)
        assertEquals(listOf("•••• CNY", "•••• CNY"), maskedRows.map { row -> row.amountText })
    }

    @Test
    fun theUncategorizedLineIsMaskedAndAbsentWhenTheMonthHasNone() {
        assertNull(higAnalysisUncategorizedText(emptyList(), masked = false))
        val totals = listOf(MonthlyCategoryCurrencyTotal(cny, 10_000L, 0L))
        val unmasked = higAnalysisUncategorizedText(totals, masked = false)
        requireNotNull(unmasked)
        assertTrue(unmasked.contains("CNY"))
        assertTrue(unmasked.contains("100.00"))
        val maskedText = higAnalysisUncategorizedText(totals, masked = true)
        requireNotNull(maskedText)
        assertFalse(maskedText.contains("100.00"))
        assertTrue(maskedText.contains("••••"))
    }

    // ---- r1 P2-4 / r2 P1-1: the budget card's state line ----

    @Test
    fun theBudgetCardStatesTheExistingCopyWithoutAMonitoredTotal() {
        // A present TOTAL with no limit is a configured-but-closed budget: the existing 未监控 sentence.
        assertEquals(
            "总预算：未监控（已配置但已关闭监控）",
            higAnalysisBudgetStateText(budgetView(limit = null, used = 0L), masked = false),
        )
        // A loaded month with no configured scope at all: the existing unconfigured sentence.
        assertEquals(BUDGET_UNCONFIGURED_SHORT_TEXT, higAnalysisBudgetStateText(budgetViewUnconfigured(), masked = false))
        // The two failure families keep the existing region headline.
        assertEquals("预算数据未加载。", higAnalysisBudgetStateText(null, masked = false))
        assertEquals(
            "预算数据不可用（本地数据库读取失败）。",
            higAnalysisBudgetStateText(BudgetMonthViewResult.Unavailable, masked = false),
        )
    }

    @Test
    fun aMonitoredZeroLimitStatesOnlyMaskedAmounts() {
        // A zero limit is a VALID monitored budget (P503BudgetPresentation's draft admits it), but no
        // percentage can be stated for it, so the card falls back to the frozen sentence — with amounts.
        val view = budgetView(limit = 0L, used = 5_000L)
        assertNull(higBudgetProgress(view, masked = false))
        assertEquals(
            budgetObservationRowText(totalObservation(0L, 5_000L), { null }),
            higAnalysisBudgetStateText(view, masked = false),
        )
        val maskedText = higAnalysisBudgetStateText(view, masked = true)
        assertEquals("总预算：已用 ••••，剩余 -••••，超支 ••••", maskedText)
        assertFalse(maskedText.contains("50.00"))
    }

    @Test
    fun aRefundMonthStatesOnlyMaskedAmounts() {
        // A negative net expense (refunds above spending) cannot state a percentage either.
        val view = budgetView(limit = 10_000L, used = -1_000L)
        assertNull(higBudgetProgress(view, masked = false))
        assertEquals(
            budgetObservationRowText(totalObservation(10_000L, -1_000L), { null }),
            higAnalysisBudgetStateText(view, masked = false),
        )
        val maskedText = higAnalysisBudgetStateText(view, masked = true)
        assertEquals("总预算：已用 -••••，剩余 ••••", maskedText)
        assertFalse(maskedText.contains("110.00"))
    }

    @Test
    fun theCardHeadingsAreTheSpecCopy() {
        assertEquals("分类占比 · 支出", HIG_ANALYSIS_SHARE_TITLE)
        assertEquals("月度净支出", HIG_ANALYSIS_TREND_TITLE)
        assertEquals("更多分析", HIG_ANALYSIS_MORE_HEADER)
        assertEquals("预算", higAnalysisBudgetTitle())
    }

    // ---- fixtures ----

    private fun shareProjects(vararg amounts: Long): List<CategoryShareRow> {
        val inputs =
            amounts.mapIndexed { index, amount ->
                CategoryShareInput(CategoryId("category-${index + 1}"), "分类${index + 1}", amount)
            }
        val chart = projectCategoryShares(inputs) as CategoryShareProjection.Chart
        return chart.rows
    }

    private fun shareRows(vararg amounts: Long): List<HigShareBarRow> = higShareBarRows(cny, shareProjects(*amounts), masked = false)

    private fun trend(values: List<Long>): MonthlyTrend {
        val months = values.mapIndexed { index, value -> month(index + 1, cnyActivity(value)) }
        return MonthlyTrend(ledgerId, months.map { activity -> activity.month }, months)
    }

    private fun month(
        monthNumber: Int,
        row: MonthlyCurrencyActivity,
    ): MonthlyActivity =
        MonthlyActivity(
            ledgerId = ledgerId,
            month = YearMonth(2026, monthNumber),
            currencies = listOf(row),
            expenseCategories = emptyList(),
            incomeCategories = emptyList(),
        )

    private fun cnyActivity(netExpense: Long): MonthlyCurrencyActivity =
        MonthlyCurrencyActivity(
            currency = cny,
            ordinaryIncomeMinorUnits = 0L,
            netExpenseMinorUnits = netExpense,
            balanceMinorUnits = -netExpense,
            positiveExpenseMinorUnits = netExpense,
            refundMinorUnits = 0L,
            transactionCount = if (netExpense == 0L) 0 else 1,
            countByKind = if (netExpense == 0L) emptyMap() else mapOf(TransactionKind.EXPENSE to 1),
        )

    private fun budgetView(
        limit: Long?,
        used: Long,
    ): BudgetMonthViewResult =
        BudgetMonthViewResult.Success(
            BudgetMonthView(
                ledgerId = ledgerId,
                month = YearMonth(2026, 12),
                catalogVersion = 1L,
                total =
                    BudgetMonthResult.Success(
                        BudgetMonth(
                            ledgerId = ledgerId,
                            month = YearMonth(2026, 12),
                            currency = cny,
                            scope = BudgetScope.Total,
                            limitMinorUnits = limit,
                            netExpenseMinorUnits = used,
                            remainingMinorUnits = limit?.let { value -> value - used },
                            overspentMinorUnits = limit?.let { value -> if (used > value) used - value else 0L },
                        ),
                    ),
                categories = emptyList(),
            ),
        )

    /** The TOTAL observation of the fixture month (always present in [budgetView]). */
    private fun totalObservation(
        limit: Long?,
        used: Long,
    ): BudgetMonthResult.Success {
        val view = budgetView(limit, used) as BudgetMonthViewResult.Success
        return requireNotNull(view.view.total)
    }

    /** A loaded month with NO configured scope: the existing 「还没有设置预算。」 state. */
    private fun budgetViewUnconfigured(): BudgetMonthViewResult =
        BudgetMonthViewResult.Success(
            BudgetMonthView(
                ledgerId = ledgerId,
                month = YearMonth(2026, 12),
                catalogVersion = 1L,
                total = null,
                categories = emptyList(),
            ),
        )

    private companion object {
        val cny: CurrencyUnit = CurrencyUnit("CNY", 2)
        val usd: CurrencyUnit = CurrencyUnit("USD", 2)
        val ledgerId: LedgerId = LedgerId("ledger-1")
    }
}
