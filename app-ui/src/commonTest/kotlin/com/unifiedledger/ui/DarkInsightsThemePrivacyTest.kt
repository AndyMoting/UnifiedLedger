package com.unifiedledger.ui

import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.shell.DARK_BUDGET_MASKED_STATUS_TEXT
import com.unifiedledger.ui.shell.DARK_BUDGET_MASKED_VALUE
import com.unifiedledger.ui.shell.DarkAssetCurrencyBlock
import com.unifiedledger.ui.shell.DarkBudgetConfigState
import com.unifiedledger.ui.shell.DarkBudgetEditorEntry
import com.unifiedledger.ui.shell.DarkBudgetLineView
import com.unifiedledger.ui.shell.DarkBudgetProgress
import com.unifiedledger.ui.shell.DarkInsightsCategoryAmount
import com.unifiedledger.ui.shell.DarkInsightsCategoryNode
import com.unifiedledger.ui.shell.DarkInsightsCurrencySummary
import com.unifiedledger.ui.shell.DarkInsightsTrendPoint
import com.unifiedledger.ui.shell.DarkInsightsTrendSeries
import com.unifiedledger.ui.shell.darkBudgetConfigStateText
import com.unifiedledger.ui.shell.darkBudgetInsightsStatusLine
import com.unifiedledger.ui.shell.darkBudgetInsightsUsedLine
import com.unifiedledger.ui.shell.darkBudgetLineView
import com.unifiedledger.ui.shell.darkDisplayAmount
import com.unifiedledger.ui.shell.darkDisplayPercent
import com.unifiedledger.ui.shell.darkDonutAccessibilityText
import com.unifiedledger.ui.shell.darkDonutSharePercentText
import com.unifiedledger.ui.shell.darkInsightsAmountText
import com.unifiedledger.ui.shell.darkInsightsAssetBlockView
import com.unifiedledger.ui.shell.darkInsightsBudgetStatusText
import com.unifiedledger.ui.shell.darkInsightsCategoryAccessibilityText
import com.unifiedledger.ui.shell.darkInsightsCategoryTotalsText
import com.unifiedledger.ui.shell.darkInsightsCurrencySummaryFrom
import com.unifiedledger.ui.shell.darkInsightsUncategorizedRowText
import com.unifiedledger.ui.shell.darkShouldRenderChartData
import com.unifiedledger.ui.shell.darkTrendChartAccessibilityText
import com.unifiedledger.ui.shell.darkTrendPointAccessibilityText
import com.unifiedledger.ui.shell.darkTrendReadoutIncomeLine
import com.unifiedledger.ui.shell.darkTrendReadoutNetExpenseLine
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkInsightsThemePrivacyTest {
    private fun hasNoDigits(text: String): Boolean = text.none { character -> character in '0'..'9' }

    @Test
    fun overviewThemeMasksSummaryAmountsAndTrendCurves() {
        val summary: DarkInsightsCurrencySummary =
            darkInsightsCurrencySummaryFrom(
                darkInsightsCurrencyView(income = 5_000L, netExpense = 3_500L, dailyAverage = 117L),
            )
        val maskedNet = darkDisplayAmount(darkInsightsAmountText(summary.netExpenseMinorUnits, summary.currency), true)
        val maskedIncome = darkDisplayAmount(darkInsightsAmountText(summary.ordinaryIncomeMinorUnits, summary.currency), true)
        val maskedBalance = darkDisplayAmount(summary.balanceValueText, true)
        val maskedAverage = darkDisplayAmount(summary.dailyAverageLineText, true)
        for (text in listOf(maskedNet, maskedIncome, maskedBalance, maskedAverage)) {
            assertTrue(hasNoDigits(text), "masked summary text leaked a digit: $text")
            assertTrue(text.contains("CNY") || text.contains("日均"))
        }
        assertEquals("•••• CNY", maskedNet)
        assertFalse(maskedBalance.contains("15.00"))

        val point =
            DarkInsightsTrendPoint(
                month = YearMonth(2026, 11),
                currency = darkInsightsCny,
                netExpenseMinorUnits = 3_500L,
                ordinaryIncomeMinorUnits = 5_000L,
                transactionCount = 4,
            )
        val series = DarkInsightsTrendSeries(currency = darkInsightsCny, points = listOf(point))
        val maskedNetLine = darkTrendReadoutNetExpenseLine(point, masked = true)
        val maskedIncomeLine = darkTrendReadoutIncomeLine(point, masked = true)
        assertTrue(maskedNetLine.contains("净支出"))
        assertTrue(maskedIncomeLine.contains("常规收入"))
        assertTrue(hasNoDigits(maskedNetLine))
        assertTrue(hasNoDigits(maskedIncomeLine))
        assertEquals("CNY 近月净支出趋势图已隐藏", darkTrendChartAccessibilityText(series, selectedIndex = 0, masked = true))
        val maskedPointDescription = darkTrendPointAccessibilityText(point, selected = true, masked = true)
        assertFalse(maskedPointDescription.contains("35.00"))
        assertFalse(maskedPointDescription.contains("50.00"))
        assertTrue(maskedPointDescription.contains("已选月份"))
        assertFalse(darkShouldRenderChartData(masked = true))
    }

    @Test
    fun expenseAndIncomeThemesMaskCategoryAmountsBarsDonutAndAccessibilityDescriptions() {
        val node =
            DarkInsightsCategoryNode(
                categoryId = CategoryId("cat-food"),
                name = "餐饮",
                totals = listOf(DarkInsightsCategoryAmount(darkInsightsCny, positiveMinorUnits = 3_000L, refundMinorUnits = -500L)),
                children = emptyList(),
            )
        val unmaskedTotals = darkInsightsCategoryTotalsText(node.totals)
        assertEquals("25.00 CNY", unmaskedTotals)
        val maskedTotals = darkDisplayAmount(unmaskedTotals, true)
        assertTrue(hasNoDigits(maskedTotals))
        assertTrue(maskedTotals.contains("CNY"))

        val unmaskedDescription = darkInsightsCategoryAccessibilityText(node, level = 1)
        assertTrue(unmaskedDescription.contains("25.00 CNY"))
        val maskedDescription = darkDisplayAmount(unmaskedDescription, true)
        assertTrue(maskedDescription.contains("餐饮"))
        assertFalse(maskedDescription.contains("25.00"))
        assertTrue(hasNoDigits(maskedDescription))

        val uncategorized = listOf(DarkInsightsCategoryAmount(darkInsightsUsd, positiveMinorUnits = 1_000L, refundMinorUnits = 0L))
        val uncategorizedText = darkInsightsUncategorizedRowText(uncategorized).orEmpty()
        assertTrue(uncategorizedText.contains("10.00 USD"))
        val maskedUncategorized = darkDisplayAmount(uncategorizedText, true)
        assertTrue(hasNoDigits(maskedUncategorized))
        assertTrue(maskedUncategorized.contains("未分类"))

        assertEquals("60%", darkDonutSharePercentText(6_000))
        assertEquals("••%", darkDisplayPercent("60%", masked = true))
        assertEquals("分类占比已隐藏", darkDonutAccessibilityText(emptyList(), darkInsightsCny, masked = true, focusedParentName = "餐饮"))
        assertEquals("分类占比已隐藏", darkDonutAccessibilityText(emptyList(), darkInsightsUsd, masked = true, focusedParentName = null))
        assertFalse(darkShouldRenderChartData(masked = true))
    }

    @Test
    fun budgetThemeMasksStatusProgressAmountsAndEditorState() {
        val normal =
            DarkBudgetProgress(
                currency = darkInsightsCny,
                netExpenseMinorUnits = 3_000L,
                limitMinorUnits = 5_000L,
                remainingMinorUnits = 2_000L,
                overspentMinorUnits = 0L,
            )
        val overspent =
            DarkBudgetProgress(
                currency = darkInsightsCny,
                netExpenseMinorUnits = 6_000L,
                limitMinorUnits = 5_000L,
                remainingMinorUnits = -1_000L,
                overspentMinorUnits = 1_000L,
            )
        val neutral = DarkBudgetLineView(masked = true, usedLine = null, percentText = null, statusLine = null, barBasisPoints = 0, overspent = false)
        assertEquals(neutral, darkBudgetLineView(normal, masked = true))
        assertEquals(neutral, darkBudgetLineView(overspent, masked = true))
        assertEquals(DARK_BUDGET_MASKED_VALUE, darkBudgetInsightsUsedLine(normal, masked = true))
        assertEquals(DARK_BUDGET_MASKED_VALUE, darkBudgetInsightsUsedLine(overspent, masked = true))
        assertEquals(null, darkBudgetInsightsStatusLine(normal, masked = true))
        assertEquals(null, darkBudgetInsightsStatusLine(overspent, masked = true))
        assertEquals(DARK_BUDGET_MASKED_STATUS_TEXT, darkInsightsBudgetStatusText(normal, masked = true))
        assertEquals(DARK_BUDGET_MASKED_STATUS_TEXT, darkInsightsBudgetStatusText(overspent, masked = true))
        assertFalse(hasNoDigits(darkBudgetInsightsUsedLine(normal, masked = false)))
        assertTrue(darkInsightsBudgetStatusText(normal, masked = true) == darkInsightsBudgetStatusText(overspent, masked = true))

        val entry =
            DarkBudgetEditorEntry(
                scope = BudgetScope.Total,
                categoryId = null,
                label = "总预算",
                categoryActive = true,
                state = DarkBudgetConfigState.Monitored(5_000L),
                revision = 2L,
                netExpenseMinorUnits = 3_000L,
            )
        val maskedEntryText = darkBudgetConfigStateText(entry, darkInsightsCny, masked = true)
        assertEquals(DARK_BUDGET_MASKED_VALUE, maskedEntryText)
        assertTrue(hasNoDigits(maskedEntryText))
        assertFalse(darkBudgetConfigStateText(entry, darkInsightsCny, masked = false).contains("金额与进度已隐藏"))
    }

    @Test
    fun assetsThemeMasksBalancesProportionsAndAccessibilityDescriptions() {
        val snapshotAt = Instant.parse("2026-11-18T02:00:00Z")
        val block =
            DarkAssetCurrencyBlock(
                currency = darkInsightsCny,
                assetMinorUnits = 500_000L,
                liabilityMinorUnits = 200_000L,
                netMinorUnits = 300_000L,
            )
        val view = darkInsightsAssetBlockView(block, snapshotAt, masked = true)
        assertTrue(hasNoDigits(view.assetAmountText))
        assertFalse(view.assetAmountText.contains("5000.00"))
        assertFalse(view.detailText.contains("3000.00"))
        assertFalse(view.detailText.contains("2000.00"))
        assertEquals(0, view.compositionPermille)
        assertFalse(view.accessibilityText.contains("5000.00"))
        assertFalse(view.accessibilityText.contains("3000.00"))
        assertFalse(view.accessibilityText.contains("2000.00"))
        assertTrue(view.accessibilityText.contains("已隐藏"))
        assertFalse(darkShouldRenderChartData(masked = true))
    }
}
