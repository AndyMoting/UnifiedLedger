package com.unifiedledger.ui

import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.shell.DARK_DONUT_DIRECT_PARENT_LABEL
import com.unifiedledger.ui.shell.DARK_DONUT_FALLBACK_REASON
import com.unifiedledger.ui.shell.DARK_DONUT_RETURN_HINT
import com.unifiedledger.ui.shell.DarkCrosshairPillAnchor
import com.unifiedledger.ui.shell.DarkDonutSlice
import com.unifiedledger.ui.shell.DarkInsightsCategoryAmount
import com.unifiedledger.ui.shell.DarkInsightsCategoryNode
import com.unifiedledger.ui.shell.DarkInsightsTrendPoint
import com.unifiedledger.ui.shell.DarkInsightsTrendSeries
import com.unifiedledger.ui.shell.darkCrosshairPillAnchor
import com.unifiedledger.ui.shell.darkDisplayPercent
import com.unifiedledger.ui.shell.darkDonutAccessibilityText
import com.unifiedledger.ui.shell.darkDonutAngleBasisPoints
import com.unifiedledger.ui.shell.darkDonutFallbackText
import com.unifiedledger.ui.shell.darkDonutLevel0Slices
import com.unifiedledger.ui.shell.darkDonutLevel1Slices
import com.unifiedledger.ui.shell.darkDonutSharePercentText
import com.unifiedledger.ui.shell.darkDonutSharesBasisPoints
import com.unifiedledger.ui.shell.darkDonutSliceAtAngle
import com.unifiedledger.ui.shell.darkDonutSliceAtPoint
import com.unifiedledger.ui.shell.darkDonutTotalMinorUnits
import com.unifiedledger.ui.shell.darkInsightsRatioBasisPoints
import com.unifiedledger.ui.shell.darkInsightsRatioWeight
import com.unifiedledger.ui.shell.darkInsightsSectionCurrencies
import com.unifiedledger.ui.shell.darkInsightsTrendMonthLabel
import com.unifiedledger.ui.shell.darkShouldRenderChartData
import com.unifiedledger.ui.shell.darkSnapNearestTrendIndex
import com.unifiedledger.ui.shell.darkSnapNearestTrendIndexAtX
import com.unifiedledger.ui.shell.darkTrendAxisLabel
import com.unifiedledger.ui.shell.darkTrendChartAccessibilityText
import com.unifiedledger.ui.shell.darkTrendPointAccessibilityText
import com.unifiedledger.ui.shell.darkTrendPointFraction
import com.unifiedledger.ui.shell.darkTrendRatiosBasisPoints
import com.unifiedledger.ui.shell.darkTrendReadoutCountLine
import com.unifiedledger.ui.shell.darkTrendReadoutIncomeLine
import com.unifiedledger.ui.shell.darkTrendReadoutMonthLine
import com.unifiedledger.ui.shell.darkTrendReadoutNetExpenseLine
import com.unifiedledger.ui.shell.darkTrendSelectionAtFraction
import com.unifiedledger.ui.shell.darkTrendSelectionAtX
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkInsightsChartProjectionTest {
    private fun categoryNode(
        id: String,
        name: String,
        totals: List<DarkInsightsCategoryAmount>,
        children: List<DarkInsightsCategoryNode> = emptyList(),
    ): DarkInsightsCategoryNode =
        DarkInsightsCategoryNode(
            categoryId = CategoryId(id),
            name = name,
            totals = totals,
            children = children,
        )

    private fun cny(
        positive: Long,
        refund: Long = 0L,
    ): DarkInsightsCategoryAmount = DarkInsightsCategoryAmount(darkInsightsCny, positive, refund)

    private fun usd(
        positive: Long,
        refund: Long = 0L,
    ): DarkInsightsCategoryAmount = DarkInsightsCategoryAmount(darkInsightsUsd, positive, refund)

    private val trendPoint2026Nov =
        DarkInsightsTrendPoint(
            month = YearMonth(2026, 11),
            currency = darkInsightsCny,
            netExpenseMinorUnits = 3_000L,
            ordinaryIncomeMinorUnits = 5_000L,
            transactionCount = 4,
        )

    @Test
    fun basisPointSharesAreExactAndSumToTenThousand() {
        assertEquals(listOf(5_000, 3_000, 2_000), darkDonutSharesBasisPoints(listOf(5_000L, 3_000L, 2_000L)))
        val thirds = darkDonutSharesBasisPoints(listOf(1L, 1L, 1L))
        assertEquals(listOf(3_334, 3_333, 3_333), thirds)
        assertEquals(10_000, thirds.sum())

        val twoToOne = darkDonutSharesBasisPoints(listOf(2L, 1L))
        assertEquals(listOf(6_667, 3_333), twoToOne)
        assertEquals(10_000, twoToOne.sum())

        assertEquals(listOf(10_000), darkDonutSharesBasisPoints(listOf(7L)))
        assertEquals(listOf(0, 4_000, 6_000), darkDonutSharesBasisPoints(listOf(0L, 4L, 6L)))
        assertEquals(listOf(0, 5_000, 5_000), darkDonutSharesBasisPoints(listOf(-5L, 1L, 1L)))

        val many = darkDonutSharesBasisPoints(listOf(1L, 1L, 1L, 1L, 1L, 1L, 1L))
        assertEquals(10_000, many.sum())
        assertEquals(1_429, many.first())
        assertTrue(many.all { share -> share in 1_428..1_429 })

        assertTrue(darkDonutSharesBasisPoints(emptyList()).isEmpty())
        assertTrue(darkDonutSharesBasisPoints(listOf(0L, 0L)).isEmpty())
        assertTrue(darkDonutSharesBasisPoints(listOf(-1L, -2L)).isEmpty())
        assertTrue(darkDonutSharesBasisPoints(listOf(Long.MAX_VALUE, 1L)).isEmpty())
    }

    @Test
    fun basisPointSharesAreOverflowSafeForHugeMinorUnits() {
        val half = Long.MAX_VALUE / 2
        val pair = darkDonutSharesBasisPoints(listOf(1L, half))
        assertEquals(listOf(0, 10_000), pair)
        assertEquals(10_000, pair.sum())

        val third = Long.MAX_VALUE / 3
        val trio = darkDonutSharesBasisPoints(listOf(third, third, third))
        assertEquals(10_000, trio.sum())
        assertEquals(listOf(3_334, 3_333, 3_333), trio)

        assertEquals(listOf(10_000, 0), darkDonutSharesBasisPoints(listOf(Long.MAX_VALUE, 0L)))
    }

    @Test
    fun ratioBasisPointsAreBoundedExactAndHandleExtremes() {
        assertEquals(3_333, darkInsightsRatioBasisPoints(1L, 3L))
        assertEquals(6_666, darkInsightsRatioBasisPoints(2L, 3L))
        assertEquals(5_000, darkInsightsRatioBasisPoints(50L, 100L))
        assertEquals(10_000, darkInsightsRatioBasisPoints(150L, 100L))
        assertEquals(10_000, darkInsightsRatioBasisPoints(-100L, 100L))
        assertEquals(0, darkInsightsRatioBasisPoints(0L, 100L))
        assertEquals(0, darkInsightsRatioBasisPoints(100L, 0L))
        assertEquals(0, darkInsightsRatioBasisPoints(100L, -50L))
        assertEquals(10_000, darkInsightsRatioBasisPoints(Long.MIN_VALUE, Long.MAX_VALUE))
        assertEquals(0, darkInsightsRatioBasisPoints(1L, Long.MAX_VALUE))
        assertEquals(9_999, darkInsightsRatioBasisPoints(Long.MAX_VALUE - 1L, Long.MAX_VALUE))

        assertEquals(0.5f, darkInsightsRatioWeight(50L, 100L))
        assertEquals(0.3333f, darkInsightsRatioWeight(1L, 3L))
        assertEquals(1f, darkInsightsRatioWeight(150L, 100L))
    }

    @Test
    fun donutLevel0KeepsCurrenciesSeparateAndAddsUncategorized() {
        val food =
            categoryNode(
                id = "c-food",
                name = "餐饮",
                totals = listOf(cny(3_000L), usd(500L)),
            )
        val travel = categoryNode(id = "c-travel", name = "交通", totals = listOf(cny(1_000L)))
        val categories = listOf(food, travel)
        val uncategorized = listOf(cny(1_000L))

        val cnySlices = darkDonutLevel0Slices(categories, uncategorized, darkInsightsCny)
        assertEquals(listOf("餐饮", "交通", "未分类"), cnySlices.map { slice -> slice.label })
        assertEquals(listOf(3_000L, 1_000L, 1_000L), cnySlices.map { slice -> slice.minorUnits })
        assertEquals(listOf(6_000, 2_000, 2_000), cnySlices.map { slice -> slice.shareBasisPoints })
        assertEquals(10_000, cnySlices.sumOf { slice -> slice.shareBasisPoints })
        assertEquals(CategoryId("c-food"), cnySlices[0].categoryId)
        assertNull(cnySlices[2].categoryId)
        assertTrue(cnySlices.none { slice -> slice.isDirectParentBucket })

        val usdSlices = darkDonutLevel0Slices(categories, uncategorized, darkInsightsUsd)
        assertEquals(listOf("餐饮"), usdSlices.map { slice -> slice.label })
        assertEquals(listOf(500L), usdSlices.map { slice -> slice.minorUnits })
        assertEquals(listOf(10_000), usdSlices.map { slice -> slice.shareBasisPoints })
    }

    @Test
    fun donutLevel1AddsDirectParentBucketWithoutDoubleCounting() {
        val breakfast = categoryNode(id = "c-breakfast", name = "早餐", totals = listOf(cny(1_800L)))
        val dinner = categoryNode(id = "c-dinner", name = "晚餐", totals = listOf(cny(900L)))
        val food =
            categoryNode(
                id = "c-food",
                name = "餐饮",
                totals = listOf(cny(3_000L), usd(500L)),
                children = listOf(breakfast, dinner),
            )

        val cnySlices = darkDonutLevel1Slices(food, darkInsightsCny)
        assertEquals(listOf("早餐", "晚餐", DARK_DONUT_DIRECT_PARENT_LABEL), cnySlices.map { slice -> slice.label })
        assertEquals(listOf(1_800L, 900L, 300L), cnySlices.map { slice -> slice.minorUnits })
        assertEquals(listOf(6_000, 3_000, 1_000), cnySlices.map { slice -> slice.shareBasisPoints })
        assertEquals(10_000, cnySlices.sumOf { slice -> slice.shareBasisPoints })
        assertEquals(3_000L, darkDonutTotalMinorUnits(cnySlices))
        assertEquals(3_000L, food.totals.first { total -> total.currency == darkInsightsCny }.netMinorUnits)
        assertTrue(cnySlices[0].isDirectParentBucket.not())
        assertTrue(cnySlices[2].isDirectParentBucket)
        assertEquals(food.categoryId, cnySlices[2].categoryId)

        val usdSlices = darkDonutLevel1Slices(food, darkInsightsUsd)
        assertEquals(listOf(DARK_DONUT_DIRECT_PARENT_LABEL), usdSlices.map { slice -> slice.label })
        assertEquals(listOf(500L), usdSlices.map { slice -> slice.minorUnits })
        assertTrue(usdSlices.single().isDirectParentBucket)
        assertEquals(10_000, usdSlices.single().shareBasisPoints)

        val fullyAttributed =
            categoryNode(
                id = "c-other",
                name = "其它",
                totals = listOf(cny(1_000L)),
                children =
                    listOf(
                        categoryNode(id = "c-a", name = "A", totals = listOf(cny(600L))),
                        categoryNode(id = "c-b", name = "B", totals = listOf(cny(400L))),
                    ),
            )
        val fullyAttributedSlices = darkDonutLevel1Slices(fullyAttributed, darkInsightsCny)
        assertEquals(listOf("A", "B"), fullyAttributedSlices.map { slice -> slice.label })
        assertTrue(fullyAttributedSlices.none { slice -> slice.isDirectParentBucket })

        val leaf = categoryNode(id = "c-leaf", name = "叶子", totals = listOf(cny(750L)))
        val leafSlices = darkDonutLevel1Slices(leaf, darkInsightsCny)
        assertEquals(listOf(DARK_DONUT_DIRECT_PARENT_LABEL), leafSlices.map { slice -> slice.label })
        assertEquals(listOf(750L), leafSlices.map { slice -> slice.minorUnits })
        assertEquals(10_000, leafSlices.single().shareBasisPoints)
    }

    @Test
    fun donutFallsBackOnRefundsZeroAndMalformedTotals() {
        val refundHeavy = categoryNode(id = "c-refund", name = "退款", totals = listOf(cny(100L, refund = -300L)))
        assertTrue(darkDonutLevel0Slices(listOf(refundHeavy), emptyList(), darkInsightsCny).isEmpty())

        val zero = categoryNode(id = "c-zero", name = "零", totals = listOf(cny(0L)))
        assertTrue(darkDonutLevel0Slices(listOf(zero), emptyList(), darkInsightsCny).isEmpty())
        assertTrue(darkDonutLevel0Slices(emptyList(), listOf(cny(0L, refund = -10L)), darkInsightsCny).isEmpty())

        val minValue = categoryNode(id = "c-min", name = "极小", totals = listOf(cny(Long.MIN_VALUE)))
        assertTrue(darkDonutLevel0Slices(listOf(minValue), emptyList(), darkInsightsCny).isEmpty())

        val overflowing =
            categoryNode(id = "c-overflow", name = "溢出", totals = listOf(cny(Long.MAX_VALUE, refund = 1L)))
        assertTrue(darkDonutLevel0Slices(listOf(overflowing), emptyList(), darkInsightsCny).isEmpty())

        val parentWithRefund = categoryNode(id = "c-parent", name = "父级", totals = listOf(cny(100L, refund = -200L)))
        assertTrue(darkDonutLevel1Slices(parentWithRefund, darkInsightsCny).isEmpty())

        val overflowChildren =
            categoryNode(
                id = "c-parent",
                name = "父级",
                totals = listOf(cny(Long.MAX_VALUE)),
                children =
                    listOf(
                        categoryNode(id = "c-a", name = "A", totals = listOf(cny(Long.MAX_VALUE))),
                        categoryNode(id = "c-b", name = "B", totals = listOf(cny(1L))),
                    ),
            )
        assertTrue(darkDonutLevel1Slices(overflowChildren, darkInsightsCny).isEmpty())

        val artifactSlices =
            listOf(
                DarkDonutSlice(CategoryId("c-a"), "A", Long.MAX_VALUE, 5_000),
                DarkDonutSlice(CategoryId("c-b"), "B", 1L, 5_000),
            )
        assertNull(darkDonutTotalMinorUnits(artifactSlices))

        val fallback = darkDonutFallbackText(darkInsightsCny)
        assertEquals("CNY $DARK_DONUT_FALLBACK_REASON", fallback)
        assertTrue(fallback.contains("退款"))
    }

    @Test
    fun sectionCurrenciesKeepFirstAppearanceOrderWithoutMixing() {
        val eur = CurrencyUnit("EUR", 2)
        val first = categoryNode(id = "c1", name = "A", totals = listOf(cny(1L), usd(2L)))
        val child =
            categoryNode(
                id = "c2",
                name = "B",
                totals = listOf(usd(3L), DarkInsightsCategoryAmount(eur, 4L, 0L)),
            )
        val parent = categoryNode(id = "c3", name = "C", totals = listOf(cny(5L)), children = listOf(child))
        val currencies =
            darkInsightsSectionCurrencies(
                categories = listOf(first, parent),
                uncategorized = listOf(usd(6L), DarkInsightsCategoryAmount(eur, 7L, 0L)),
            )
        assertEquals(listOf(darkInsightsCny, darkInsightsUsd, eur), currencies)
    }

    @Test
    fun donutPercentTextIsDerivedFromBasisPoints() {
        assertEquals("0%", darkDonutSharePercentText(0))
        assertEquals("0%", darkDonutSharePercentText(5))
        assertEquals("25%", darkDonutSharePercentText(2_500))
        assertEquals("33.3%", darkDonutSharePercentText(3_333))
        assertEquals("60.5%", darkDonutSharePercentText(6_050))
        assertEquals("100%", darkDonutSharePercentText(10_000))
        assertEquals("100%", darkDonutSharePercentText(12_345))
        assertEquals("0%", darkDonutSharePercentText(-50))
    }

    @Test
    fun nearestTrendSnapAndSelectionHelpers() {
        assertNull(darkSnapNearestTrendIndex(0.5f, 0))
        assertEquals(0, darkSnapNearestTrendIndex(0.9f, 1))
        assertEquals(0, darkSnapNearestTrendIndex(0f, 4))
        assertEquals(1, darkSnapNearestTrendIndex(0.34f, 4))
        assertEquals(2, darkSnapNearestTrendIndex(0.5f, 4))
        assertEquals(3, darkSnapNearestTrendIndex(1f, 4))
        assertEquals(0, darkSnapNearestTrendIndex(-2f, 4))
        assertEquals(3, darkSnapNearestTrendIndex(4f, 4))
        assertNull(darkSnapNearestTrendIndex(Float.NaN, 4))

        assertEquals(0.06f, darkTrendPointFraction(0, 4), 0.0001f)
        assertEquals(0.94f, darkTrendPointFraction(3, 4), 0.0001f)
        assertEquals(0.5f, darkTrendPointFraction(0, 1), 0.0001f)
        for (index in 0 until 4) {
            val x = darkTrendPointFraction(index, 4)
            assertEquals(index, darkSnapNearestTrendIndexAtX(x, 4))
        }
        assertEquals(0, darkSnapNearestTrendIndexAtX(0f, 4))
        assertEquals(3, darkSnapNearestTrendIndexAtX(1f, 4))
        assertNull(darkSnapNearestTrendIndexAtX(Float.NaN, 4))
        assertNull(darkSnapNearestTrendIndexAtX(0.5f, 0))

        val selection = darkTrendSelectionAtFraction(0.94f, 4, darkInsightsCny)
        assertNotNull(selection)
        assertEquals(3, selection.index)
        assertEquals(darkInsightsCny, selection.currency)
        val xSelection = darkTrendSelectionAtX(0.5f, 4, darkInsightsUsd)
        assertNotNull(xSelection)
        assertEquals(2, xSelection.index)
        assertEquals(darkInsightsUsd, xSelection.currency)
        assertNull(darkTrendSelectionAtFraction(0.5f, 0, darkInsightsCny))

        assertEquals(DarkCrosshairPillAnchor.Start, darkCrosshairPillAnchor(0f))
        assertEquals(DarkCrosshairPillAnchor.Start, darkCrosshairPillAnchor(0.34f))
        assertEquals(DarkCrosshairPillAnchor.Center, darkCrosshairPillAnchor(0.5f))
        assertEquals(DarkCrosshairPillAnchor.End, darkCrosshairPillAnchor(0.66f))
        assertEquals(DarkCrosshairPillAnchor.End, darkCrosshairPillAnchor(1f))
        assertEquals(DarkCrosshairPillAnchor.Start, darkCrosshairPillAnchor(Float.NaN))
    }

    @Test
    fun trendRatiosAndReadoutTextStayPureAndMaskable() {
        val series =
            DarkInsightsTrendSeries(
                currency = darkInsightsCny,
                points =
                    listOf(
                        DarkInsightsTrendPoint(YearMonth(2026, 8), darkInsightsCny, 0L, 0L, 0),
                        DarkInsightsTrendPoint(YearMonth(2026, 9), darkInsightsCny, 3_000L, 4_000L, 2),
                        DarkInsightsTrendPoint(YearMonth(2026, 10), darkInsightsCny, -1_000L, 0L, 1),
                    ),
            )
        assertEquals(listOf(0, 10_000, 3_333), darkTrendRatiosBasisPoints(series))
        assertEquals("11月", darkTrendAxisLabel(YearMonth(2026, 11)))

        assertEquals("2026年11月", darkTrendReadoutMonthLine(trendPoint2026Nov))
        assertEquals("净支出 30.00 CNY", darkTrendReadoutNetExpenseLine(trendPoint2026Nov, masked = false))
        assertEquals("常规收入 50.00 CNY", darkTrendReadoutIncomeLine(trendPoint2026Nov, masked = false))
        assertEquals("笔数 4", darkTrendReadoutCountLine(trendPoint2026Nov))
        val unselectedPoint =
            darkTrendPointAccessibilityText(trendPoint2026Nov, selected = false, masked = false)
        assertTrue(unselectedPoint.contains("30.00"))
        val selectedPoint =
            darkTrendPointAccessibilityText(trendPoint2026Nov, selected = true, masked = false)
        assertTrue(selectedPoint.startsWith("已选月份"))
        assertTrue(darkTrendChartAccessibilityText(series, selectedIndex = 1, masked = false).contains("9月"))
        assertTrue(darkTrendChartAccessibilityText(series, selectedIndex = null, masked = false).contains("共 3 个月"))

        val maskedNetLine = darkTrendReadoutNetExpenseLine(trendPoint2026Nov, masked = true)
        val maskedIncomeLine = darkTrendReadoutIncomeLine(trendPoint2026Nov, masked = true)
        assertTrue(maskedNetLine.contains("净支出"))
        assertTrue(maskedNetLine.contains("CNY"))
        assertTrue(maskedNetLine.none { character -> character in '0'..'9' })
        assertTrue(maskedIncomeLine.none { character -> character in '0'..'9' })
    }

    @Test
    fun donutSectorHitTestUsesAnglesAndRadiiOnly() {
        assertEquals(0, darkDonutAngleBasisPoints(0f, -1f))
        assertEquals(2_500, darkDonutAngleBasisPoints(1f, 0f))
        assertEquals(5_000, darkDonutAngleBasisPoints(0f, 1f))
        assertEquals(7_500, darkDonutAngleBasisPoints(-1f, 0f))
        assertEquals(0, darkDonutAngleBasisPoints(0f, 0f))
        assertEquals(0, darkDonutAngleBasisPoints(Float.NaN, 1f))

        val slices =
            listOf(
                DarkDonutSlice(CategoryId("a"), "A", 1L, 6_000),
                DarkDonutSlice(CategoryId("b"), "B", 2L, 2_000),
                DarkDonutSlice(CategoryId("c"), "C", 3L, 2_000),
            )
        assertEquals(0, darkDonutSliceAtAngle(slices, 0))
        assertEquals(0, darkDonutSliceAtAngle(slices, 5_999))
        assertEquals(1, darkDonutSliceAtAngle(slices, 6_000))
        assertEquals(1, darkDonutSliceAtAngle(slices, 7_999))
        assertEquals(2, darkDonutSliceAtAngle(slices, 8_000))
        assertEquals(2, darkDonutSliceAtAngle(slices, 9_999))
        assertEquals(2, darkDonutSliceAtAngle(slices, -1))
        assertEquals(0, darkDonutSliceAtAngle(slices, 10_000))
        assertEquals(0, darkDonutSliceAtAngle(slices, 12_500))
        assertNull(darkDonutSliceAtAngle(emptyList(), 0))
        assertNull(darkDonutSliceAtAngle(listOf(DarkDonutSlice(null, "gap", 1L, 5_000)), 9_000))

        assertNull(darkDonutSliceAtPoint(slices, 0f, 0f, 60f, 100f))
        assertNull(darkDonutSliceAtPoint(slices, 0f, -120f, 60f, 100f))
        assertEquals(0, darkDonutSliceAtPoint(slices, 0f, -80f, 60f, 100f))
        assertEquals(0, darkDonutSliceAtPoint(slices, 80f, 0f, 60f, 100f))
        assertEquals(0, darkDonutSliceAtPoint(slices, 0f, 80f, 60f, 100f))
        assertEquals(1, darkDonutSliceAtPoint(slices, -80f, 0f, 60f, 100f))
        assertEquals(2, darkDonutSliceAtPoint(slices, -60f, -60f, 60f, 100f))
        assertNull(darkDonutSliceAtPoint(slices, 0f, 80f, 100f, 100f))
        assertNull(darkDonutSliceAtPoint(slices, Float.NaN, 80f, 60f, 100f))
        assertNull(darkDonutSliceAtPoint(emptyList(), 0f, -80f, 60f, 100f))

        // Changing the money amounts while keeping the basis-point shares must not move hits.
        val relabeled =
            listOf(
                DarkDonutSlice(CategoryId("a"), "A", 900_000L, 6_000),
                DarkDonutSlice(CategoryId("b"), "B", 50_000L, 2_000),
                DarkDonutSlice(CategoryId("c"), "C", Long.MAX_VALUE - 1L, 2_000),
            )
        for (angle in listOf(0, 5_999, 6_000, 7_999, 8_000, 9_999)) {
            assertEquals(darkDonutSliceAtAngle(slices, angle), darkDonutSliceAtAngle(relabeled, angle))
        }
    }

    @Test
    fun privacyGateHidesChartsTooltipsAndDescriptions() {
        assertFalse(darkShouldRenderChartData(masked = true))
        assertTrue(darkShouldRenderChartData(masked = false))
        assertEquals("••%", darkDisplayPercent("60%", masked = true))
        assertEquals("60%", darkDisplayPercent("60%", masked = false))

        val slices =
            listOf(
                DarkDonutSlice(CategoryId("a"), "餐饮", 3_000L, 6_000),
                DarkDonutSlice(CategoryId("b"), "交通", 2_000L, 4_000),
            )
        val maskedDescription =
            darkDonutAccessibilityText(slices, darkInsightsCny, masked = true, focusedParentName = "餐饮")
        assertEquals("分类占比已隐藏", maskedDescription)
        assertFalse(maskedDescription.contains("餐饮"))
        assertFalse(maskedDescription.contains("60"))
        assertTrue(
            darkDonutAccessibilityText(slices, darkInsightsCny, masked = false, focusedParentName = null)
                .contains("共 2 个分类"),
        )
        assertTrue(
            darkDonutAccessibilityText(slices, darkInsightsCny, masked = false, focusedParentName = "餐饮")
                .startsWith("餐饮"),
        )

        val maskedPointDescription = darkTrendPointAccessibilityText(trendPoint2026Nov, selected = true, masked = true)
        assertFalse(maskedPointDescription.contains("30.00"))
        assertFalse(maskedPointDescription.contains("50.00"))
        assertTrue(maskedPointDescription.contains("已选月份"))
        val maskedChartDescription =
            darkTrendChartAccessibilityText(
                DarkInsightsTrendSeries(darkInsightsCny, listOf(trendPoint2026Nov)),
                selectedIndex = 0,
                masked = true,
            )
        assertFalse(maskedChartDescription.contains("30.00"))
        assertFalse(maskedChartDescription.contains("50.00"))
        assertEquals("2026年11月", darkInsightsTrendMonthLabel(YearMonth(2026, 11)))
        assertEquals("返回上级", DARK_DONUT_RETURN_HINT)
    }
}
