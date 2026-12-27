package com.unifiedledger.ui

import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.shell.DARK_BUDGET_CATEGORY_MASKED_TEXT
import com.unifiedledger.ui.shell.DARK_BUDGET_MASKED_VALUE
import com.unifiedledger.ui.shell.DarkBudgetCategoryChoice
import com.unifiedledger.ui.shell.DarkBudgetConfigState
import com.unifiedledger.ui.shell.DarkBudgetEditorEntry
import com.unifiedledger.ui.shell.DarkBudgetEditorState
import com.unifiedledger.ui.shell.DarkBudgetLineView
import com.unifiedledger.ui.shell.DarkBudgetProgress
import com.unifiedledger.ui.shell.darkBudgetAmountText
import com.unifiedledger.ui.shell.darkBudgetBarBasisPoints
import com.unifiedledger.ui.shell.darkBudgetCategorySectionView
import com.unifiedledger.ui.shell.darkBudgetConfigStateText
import com.unifiedledger.ui.shell.darkBudgetEditorFieldText
import com.unifiedledger.ui.shell.darkBudgetInsightsStatusLine
import com.unifiedledger.ui.shell.darkBudgetInsightsUsedLine
import com.unifiedledger.ui.shell.darkBudgetLineView
import com.unifiedledger.ui.shell.darkBudgetPercentRounded
import com.unifiedledger.ui.shell.darkBudgetPercentText
import com.unifiedledger.ui.shell.darkBudgetUsedText
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkBudgetPresentationTest {
    private val cny = CurrencyUnit("CNY", 2)

    private fun progress(
        netExpense: Long,
        limit: Long,
        remaining: Long? = limit - netExpense,
        overspent: Long? = maxOf(netExpense - limit, 0L),
    ): DarkBudgetProgress =
        DarkBudgetProgress(
            currency = cny,
            netExpenseMinorUnits = netExpense,
            limitMinorUnits = limit,
            remainingMinorUnits = remaining,
            overspentMinorUnits = overspent,
        )

    @Test
    fun percentTextIsIndependentOfClampedBarWidthAndRoundsExplicitly() {
        val overspent = progress(netExpense = 105_000L, limit = 100_000L)
        assertEquals(10_000, darkBudgetBarBasisPoints(105_000L, 100_000L))
        assertEquals("105%", darkBudgetPercentText(105_000L, 100_000L))
        val view = darkBudgetLineView(overspent, masked = false)
        assertEquals("已用 1050.00 元 · 105%", view.usedLine)
        assertEquals("超出 50.00 元", view.statusLine)
        assertTrue(view.overspent)
        assertEquals(10_000, view.barBasisPoints)

        assertEquals("25%", darkBudgetPercentText(25_000L, 100_000L))
        assertEquals("33%", darkBudgetPercentText(1L, 3L))
        assertEquals("67%", darkBudgetPercentText(2L, 3L))
        assertEquals("0%", darkBudgetPercentText(-2_000L, 100_000L))
        assertNull(darkBudgetPercentRounded(Long.MAX_VALUE, 1L))
        assertEquals(">9999%", darkBudgetPercentText(Long.MAX_VALUE, 1L))
        assertEquals(100L, darkBudgetPercentRounded(Long.MAX_VALUE, Long.MAX_VALUE))
        assertEquals(10_000, darkBudgetBarBasisPoints(Long.MAX_VALUE, Long.MAX_VALUE))
    }

    @Test
    fun extremePercentIsExactWhenRepresentableAndExplicitWhenOverflowing() {
        val net = 92_233_720_368_547_758L
        assertEquals(9_223_372_036_854_775_800L, darkBudgetPercentRounded(net, 1L))
        assertEquals("9223372036854775800%", darkBudgetPercentText(net, 1L))
        assertEquals("9223372036854775800%", darkBudgetLineView(progress(net, 1L), masked = false).percentText)
        assertNull(darkBudgetPercentRounded(Long.MAX_VALUE, 1L))
        assertEquals(">9999%", darkBudgetPercentText(Long.MAX_VALUE, 1L))
        assertTrue(darkBudgetPercentText(Long.MAX_VALUE, 1L) != "${Long.MAX_VALUE}%")
        assertEquals("101%", darkBudgetPercentText(10_100L, 10_000L))
        assertEquals("99%", darkBudgetPercentText(9_949L, 10_000L))
    }

    @Test
    fun zeroLimitNeverDividesAndShowsOverageOnly() {
        val zeroLimit = progress(netExpense = 1L, limit = 0L)
        assertNull(darkBudgetPercentRounded(1L, 0L))
        assertNull(darkBudgetPercentText(1L, 0L))
        assertEquals(10_000, darkBudgetBarBasisPoints(1L, 0L))
        val view = darkBudgetLineView(zeroLimit, masked = false)
        assertNull(view.usedLine)
        assertNull(view.percentText)
        assertEquals("超出 0.01 元", view.statusLine)
        assertTrue(view.overspent)
        assertEquals("", darkBudgetInsightsUsedLine(zeroLimit, masked = false))
        assertEquals("超出 0.01 元", darkBudgetInsightsStatusLine(zeroLimit, masked = false))
        assertEquals("0.01 元", darkBudgetAmountText(1L, cny))
        assertEquals("1.00 USD", darkBudgetAmountText(100L, CurrencyUnit("USD", 2)))
    }

    @Test
    fun maskedConfiguredStatesRenderIdenticallyAndEditorNeverExposesClearAmountOnFocus() {
        fun entry(
            state: DarkBudgetConfigState,
            revision: Long,
            net: Long? = null,
        ): DarkBudgetEditorEntry =
            DarkBudgetEditorEntry(
                scope = BudgetScope.Total,
                categoryId = null,
                label = "总预算",
                categoryActive = true,
                state = state,
                revision = revision,
                netExpenseMinorUnits = net,
            )
        val unset = entry(DarkBudgetConfigState.Unconfigured, 0L)
        val monitored = entry(DarkBudgetConfigState.Monitored(10_000L), 1L, net = 12_345L)
        val closed = entry(DarkBudgetConfigState.Closed, 2L, net = 0L)
        assertEquals(DARK_BUDGET_MASKED_VALUE, darkBudgetConfigStateText(unset, cny, masked = true))
        assertEquals(
            darkBudgetConfigStateText(unset, cny, masked = true),
            darkBudgetConfigStateText(monitored, cny, masked = true),
        )
        assertEquals(
            darkBudgetConfigStateText(unset, cny, masked = true),
            darkBudgetConfigStateText(closed, cny, masked = true),
        )
        assertNull(darkBudgetUsedText(unset, cny, masked = true))
        assertNull(darkBudgetUsedText(monitored, cny, masked = true))
        assertNull(darkBudgetUsedText(closed, cny, masked = true))
        assertTrue(darkBudgetConfigStateText(monitored, cny, masked = true).none { it in '0'..'9' })

        val cleared = progress(netExpense = 10_000L, limit = 10_000L)
        val over = progress(netExpense = 12_345L, limit = 10_000L)
        assertEquals(darkBudgetLineView(cleared, masked = true), darkBudgetLineView(over, masked = true))
        assertEquals(DARK_BUDGET_MASKED_VALUE, darkBudgetInsightsUsedLine(over, masked = true))
        assertNull(darkBudgetInsightsStatusLine(over, masked = true))

        val hidden = "1234.56"
        val blurred = darkBudgetEditorFieldText(hidden, amountMasked = true, focused = false)
        val focused = darkBudgetEditorFieldText(hidden, amountMasked = true, focused = true)
        assertEquals(blurred, focused)
        assertTrue(focused.none { it in '0'..'9' })
        assertTrue(!focused.contains(hidden))
        assertEquals(hidden, darkBudgetEditorFieldText(hidden, amountMasked = false, focused = true))
    }

    @Test
    fun negativeNetExpenseKeepsRealRemainingAndClampsBarToZero() {
        val refund = progress(netExpense = -2_000L, limit = 10_000L)
        assertEquals(12_000L, refund.remainingMinorUnits)
        assertEquals(0, darkBudgetBarBasisPoints(-2_000L, 10_000L))
        val view = darkBudgetLineView(refund, masked = false)
        assertEquals("已用 -20.00 元 · 0%", view.usedLine)
        assertEquals("剩余 120.00 元", view.statusLine)
        assertFalse(view.overspent)
        assertEquals(0, view.barBasisPoints)
    }

    @Test
    fun privacyMaskingReplacesEveryValueAndStatusBeforeDrawing() {
        val overspent = progress(netExpense = 105_000L, limit = 100_000L)
        val view = darkBudgetLineView(overspent, masked = true)
        assertEquals(
            DarkBudgetLineView(
                masked = true,
                usedLine = null,
                percentText = null,
                statusLine = null,
                barBasisPoints = 0,
                overspent = false,
            ),
            view,
        )
        val usedLine = darkBudgetInsightsUsedLine(overspent, masked = true)
        assertTrue(usedLine.none { it in '0'..'9' })
        assertTrue(!usedLine.contains("已用"))
        assertTrue(!usedLine.contains("超出"))
        assertNull(darkBudgetInsightsStatusLine(overspent, masked = true))
        assertEquals("已用 1050.00 元 · 105%", darkBudgetInsightsUsedLine(overspent, masked = false))
        assertEquals("超出 50.00 元", darkBudgetInsightsStatusLine(overspent, masked = false))
    }

    @Test
    fun maskedCategorySectionHidesNamesCountsAndAddActions() {
        val month = YearMonth(2026, 12)
        val foodId = CategoryId("cat-food")
        val total =
            DarkBudgetEditorEntry(
                scope = BudgetScope.Total,
                categoryId = null,
                label = "总预算",
                categoryActive = true,
                state = DarkBudgetConfigState.Unconfigured,
                revision = 0L,
                netExpenseMinorUnits = null,
            )
        val category =
            DarkBudgetEditorEntry(
                scope = BudgetScope.Category(foodId),
                categoryId = foodId,
                label = "餐饮",
                categoryActive = true,
                state = DarkBudgetConfigState.Monitored(10_000L),
                revision = 1L,
                netExpenseMinorUnits = 1_234L,
            )
        val addable = listOf(DarkBudgetCategoryChoice(categoryId = CategoryId("cat-new"), name = "新分类"))
        val configured =
            DarkBudgetEditorState(
                month = month,
                currency = cny,
                total = total,
                categories = listOf(category),
                addableCategories = addable,
            )
        val empty =
            DarkBudgetEditorState(
                month = month,
                currency = cny,
                total = total,
                categories = emptyList(),
                addableCategories = addable,
            )

        val maskedConfigured = darkBudgetCategorySectionView(configured, showCategories = true, masked = true)
        val maskedEmpty = darkBudgetCategorySectionView(empty, showCategories = true, masked = true)
        assertEquals(maskedConfigured, maskedEmpty)
        assertTrue(maskedConfigured.showSection)
        assertTrue(maskedConfigured.masked)
        assertTrue(maskedConfigured.entries.isEmpty())
        assertTrue(maskedConfigured.addableCategories.isEmpty())
        assertFalse(maskedConfigured.showEmptyMessage)
        assertFalse(maskedConfigured.showAddAction)
        assertFalse(maskedConfigured.showNoAddableMessage)
        assertEquals(DARK_BUDGET_CATEGORY_MASKED_TEXT, maskedConfigured.neutralText)
        assertFalse(maskedConfigured.neutralText.orEmpty().contains("餐饮"))
        assertFalse(maskedConfigured.neutralText.orEmpty().contains("新分类"))
        assertFalse(maskedConfigured.neutralText.orEmpty().any { it in '0'..'9' })

        val hidden = darkBudgetCategorySectionView(configured, showCategories = false, masked = true)
        assertFalse(hidden.showSection)
        assertNull(hidden.neutralText)
        assertTrue(hidden.entries.isEmpty())
        assertTrue(hidden.addableCategories.isEmpty())

        val visible = darkBudgetCategorySectionView(configured, showCategories = true, masked = false)
        assertTrue(visible.showSection)
        assertFalse(visible.masked)
        assertEquals(listOf(category), visible.entries)
        assertEquals(addable, visible.addableCategories)
        assertTrue(visible.showAddAction)
        assertNull(visible.neutralText)
    }
}
