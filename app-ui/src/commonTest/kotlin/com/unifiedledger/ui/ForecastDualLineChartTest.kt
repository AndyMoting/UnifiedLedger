package com.unifiedledger.ui

import com.unifiedledger.application.ForecastExcludedItem
import com.unifiedledger.application.ForecastExclusionReason
import com.unifiedledger.application.ForecastItemKind
import com.unifiedledger.application.ForecastItemStatus
import com.unifiedledger.application.ForecastProjectionResult
import com.unifiedledger.application.ForecastSeriesPoint
import com.unifiedledger.application.ForecastSourceItem
import com.unifiedledger.ui.shell.FORECAST_CHART_ALL_LINES_HIDDEN_ACCESSIBILITY_TEXT
import com.unifiedledger.ui.shell.FORECAST_CHART_EMPTY_TEXT
import com.unifiedledger.ui.shell.FORECAST_CHART_HIDDEN_ACCESSIBILITY_TEXT
import com.unifiedledger.ui.shell.ForecastChartYDomain
import com.unifiedledger.ui.shell.forecastChartAccessibilityText
import com.unifiedledger.ui.shell.forecastChartNearestPointIndex
import com.unifiedledger.ui.shell.forecastChartNormalizedY
import com.unifiedledger.ui.shell.forecastChartYDomain
import com.unifiedledger.ui.shell.forecastExclusionReasonLabel
import com.unifiedledger.ui.shell.forecastPendingReviewSummaryText
import com.unifiedledger.ui.shell.forecastPointAccessibilityText
import com.unifiedledger.ui.shell.forecastPointIncludedItems
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/** Pure helper tests for the B15-20-03 privacy-gated dual-line chart core. */
class ForecastDualLineChartTest {
    private val date = LocalDate(2026, 1, 1)

    @Test
    fun signedYDomainKeepsNegativeValuesInsteadOfDroppingTheSign() {
        val domain = assertNotNull(forecastChartYDomain(listOf(-50_000L, -10_000L)))
        assertEquals(-50_000L, domain.minMinor)
        assertEquals(-10_000L, domain.maxMinor)
        assertFalse(domain.isFlat)
        assertEquals(0f, forecastChartNormalizedY(-50_000L, domain))
        assertEquals(1f, forecastChartNormalizedY(-10_000L, domain))
        assertEquals(0.25f, forecastChartNormalizedY(-40_000L, domain))
    }

    @Test
    fun signedYDomainHandlesPositiveAndCrossingZeroTrajectories() {
        val positive = assertNotNull(forecastChartYDomain(listOf(10_000L, 30_000L)))
        assertEquals(10_000L, positive.minMinor)
        assertEquals(30_000L, positive.maxMinor)
        val crossing = assertNotNull(forecastChartYDomain(listOf(-100L, 100L)))
        assertTrue(crossing.crossesZero)
        assertEquals(0.5f, forecastChartNormalizedY(0L, crossing))
        assertEquals(0f, forecastChartNormalizedY(-100L, crossing))
    }

    @Test
    fun flatAndSinglePointDomainsStillExistAndNormalizeToTheCentre() {
        val flat = assertNotNull(forecastChartYDomain(listOf(42L, 42L, 42L)))
        assertTrue(flat.isFlat)
        assertEquals(0.5f, forecastChartNormalizedY(42L, flat))
        val single = ForecastSeriesPoint(date = date, conservativeMinor = 42L, expectedMinor = 42L)
        val singleDomain = assertNotNull(forecastChartYDomain(listOf(single)))
        assertTrue(singleDomain.isFlat)
        assertEquals(0.5f, forecastChartNormalizedY(42L, singleDomain))
    }

    @Test
    fun hiddenLinesDoNotContributeToTheYDomain() {
        val points =
            listOf(
                ForecastSeriesPoint(date = date, conservativeMinor = 0L, expectedMinor = 1_000L),
                ForecastSeriesPoint(date = date, conservativeMinor = 0L, expectedMinor = 2_000L),
            )
        assertNull(forecastChartYDomain(points, showConservative = false, showExpected = false))
        val expectedOnly = assertNotNull(forecastChartYDomain(points, showConservative = false, showExpected = true))
        assertEquals(1_000L, expectedOnly.minMinor)
        assertEquals(2_000L, expectedOnly.maxMinor)
    }

    @Test
    fun nearestPointIndexHandlesEdgesAndSinglePoint() {
        assertNull(forecastChartNearestPointIndex(0.5f, 0))
        assertEquals(0, forecastChartNearestPointIndex(0.9f, 1))
        assertEquals(0, forecastChartNearestPointIndex(0f, 5))
        assertEquals(4, forecastChartNearestPointIndex(1f, 5))
        assertEquals(2, forecastChartNearestPointIndex(0.5f, 5))
    }

    @Test
    fun maskedAccessibilityTextEmitsZeroAmounts() {
        val text = forecastChartAccessibilityText(sampleReady(), masked = true, showConservative = true, showExpected = true)
        assertEquals(FORECAST_CHART_HIDDEN_ACCESSIBILITY_TEXT, text)
        assertFalse(text.contains("100000"))
        assertFalse(text.contains("70000"))
        assertFalse(text.contains("90000"))
        assertFalse(text.contains("分"))
    }

    @Test
    fun bothLinesHiddenAccessibilityTextEmitsZeroAmounts() {
        val text = forecastChartAccessibilityText(sampleReady(), masked = false, showConservative = false, showExpected = false)
        assertEquals(FORECAST_CHART_ALL_LINES_HIDDEN_ACCESSIBILITY_TEXT, text)
        assertFalse(text.contains("100000"))
        assertFalse(text.contains("70000"))
        assertFalse(text.contains("90000"))
    }

    @Test
    fun oneVisibleLineNeverLeaksTheHiddenLineValue() {
        val conservativeOnly = forecastChartAccessibilityText(sampleReady(), masked = false, showConservative = true, showExpected = false)
        assertTrue(conservativeOnly.contains("保守线"))
        assertTrue(conservativeOnly.contains("70000"))
        assertFalse(conservativeOnly.contains("90000"))
        assertFalse(conservativeOnly.contains("预计线"))

        val expectedOnly = forecastChartAccessibilityText(sampleReady(), masked = false, showConservative = false, showExpected = true)
        assertTrue(expectedOnly.contains("预计线"))
        assertTrue(expectedOnly.contains("90000"))
        assertFalse(expectedOnly.contains("70000"))
        assertFalse(expectedOnly.contains("保守线"))
    }

    @Test
    fun maskedPointAccessibilityTextEmitsZeroAmounts() {
        val point = ForecastSeriesPoint(date = date, conservativeMinor = 70_000L, expectedMinor = 90_000L, contributingKeys = listOf("k"))
        val text = forecastPointAccessibilityText(point, masked = true, showConservative = true, showExpected = true)
        assertEquals(FORECAST_CHART_HIDDEN_ACCESSIBILITY_TEXT, text)
        assertFalse(text.contains("70000"))
        assertFalse(text.contains("90000"))
    }

    @Test
    fun longRangeNormalizationKeepsAdjacentValuesDistinct() {
        val topDomain = assertNotNull(forecastChartYDomain(listOf(Long.MAX_VALUE - 1L, Long.MAX_VALUE)))
        assertEquals(0f, forecastChartNormalizedY(Long.MAX_VALUE - 1L, topDomain))
        assertEquals(1f, forecastChartNormalizedY(Long.MAX_VALUE, topDomain))
        val bottomDomain = ForecastChartYDomain(minMinor = Long.MIN_VALUE, maxMinor = Long.MIN_VALUE + 1L)
        assertEquals(0f, forecastChartNormalizedY(Long.MIN_VALUE, bottomDomain))
        assertEquals(1f, forecastChartNormalizedY(Long.MIN_VALUE + 1L, bottomDomain))
        val wide = ForecastChartYDomain(minMinor = Long.MIN_VALUE, maxMinor = Long.MAX_VALUE)
        assertTrue(forecastChartNormalizedY(0L, wide) in 0.49f..0.51f)
    }

    @Test
    fun outOfAccountScopeReasonHasItsOwnLabelAndNeverEntersPendingReview() {
        assertEquals("账户不在预测范围", forecastExclusionReasonLabel(ForecastExclusionReason.OUTSIDE_ACCOUNT_SCOPE))
        val outOfScope =
            ForecastExcludedItem(
                item = sourceItem("b-overdue", status = ForecastItemStatus.OVERDUE_UNCONFIRMED).copy(accountId = "b"),
                reason = ForecastExclusionReason.OUTSIDE_ACCOUNT_SCOPE,
            )
        val ready = sampleReady().copy(hasUpcomingItems = false, excludedItems = listOf(outOfScope))
        assertTrue(ready.pendingReviewItems.isEmpty())
        assertEquals(
            "",
            forecastPendingReviewSummaryText(ready.pendingReviewItems, masked = false, showConservative = true, showExpected = true),
        )
        assertEquals(
            FORECAST_CHART_EMPTY_TEXT,
            forecastChartAccessibilityText(ready, masked = false, showConservative = true, showExpected = true),
        )
        val hidden = forecastChartAccessibilityText(ready, masked = true, showConservative = true, showExpected = true)
        assertEquals(FORECAST_CHART_HIDDEN_ACCESSIBILITY_TEXT, hidden)
        assertFalse(hidden.contains("逾期"))
    }

    @Test
    fun pendingReviewSummaryIsVisibleAndMaskedWhenPrivacyIsOn() {
        val overdue = excludedItem("overdue-1", amountMinor = 12_345L)
        val summary = forecastPendingReviewSummaryText(listOf(overdue), masked = false, showConservative = true, showExpected = true)
        assertTrue(summary.contains("逾期待确认"))
        assertTrue(summary.contains("overdue-1 label"))
        assertTrue(summary.contains("12345"))
        val hidden = forecastPendingReviewSummaryText(listOf(overdue), masked = true, showConservative = true, showExpected = true)
        assertEquals(FORECAST_CHART_HIDDEN_ACCESSIBILITY_TEXT, hidden)
        assertFalse(hidden.contains("12345"))
        assertEquals("", forecastPendingReviewSummaryText(emptyList(), masked = false, showConservative = true, showExpected = true))
    }

    @Test
    fun pendingReviewSummaryIsHiddenWhenBothLinesAreHidden() {
        val overdue = excludedItem("overdue-1", amountMinor = 12_345L)
        val summary = forecastPendingReviewSummaryText(listOf(overdue), masked = false, showConservative = false, showExpected = false)
        assertEquals(FORECAST_CHART_ALL_LINES_HIDDEN_ACCESSIBILITY_TEXT, summary)
        assertFalse(summary.contains("逾期待确认"))
        assertFalse(summary.contains("12345"))
        val ready = sampleReady().copy(excludedItems = listOf(overdue))
        val accessibility = forecastChartAccessibilityText(ready, masked = false, showConservative = false, showExpected = false)
        assertEquals(FORECAST_CHART_ALL_LINES_HIDDEN_ACCESSIBILITY_TEXT, accessibility)
        assertFalse(accessibility.contains("12345"))
    }

    @Test
    fun readyWithoutUpcomingItemsUsesEmptyTextAndStillShowsPendingReview() {
        val emptyReady = sampleReady().copy(hasUpcomingItems = false)
        assertEquals(
            FORECAST_CHART_EMPTY_TEXT,
            forecastChartAccessibilityText(emptyReady, masked = false, showConservative = true, showExpected = true),
        )
        val withPending = emptyReady.copy(excludedItems = listOf(excludedItem("overdue-1", amountMinor = 12_345L)))
        val text = forecastChartAccessibilityText(withPending, masked = false, showConservative = true, showExpected = true)
        assertTrue(text.contains(FORECAST_CHART_EMPTY_TEXT))
        assertTrue(text.contains("逾期待确认"))
        assertEquals(1, withPending.pendingReviewItems.size)
    }

    @Test
    fun pointIncludedItemsMatchBothDateAndOccurrenceKey() {
        val otherDate = LocalDate(2026, 1, 2)
        val sameKeyOtherDate = sourceItem("same-key", date = otherDate)
        val sameDate = sourceItem("same-key", date = date)
        val point = ForecastSeriesPoint(date = date, conservativeMinor = 1_000L, expectedMinor = 1_000L, contributingKeys = listOf("same-key"))
        val ready = sampleReady().copy(includedItems = listOf(sameKeyOtherDate, sameDate), points = listOf(point))
        val matched = forecastPointIncludedItems(ready, point)
        assertEquals(listOf(sameDate), matched)
        assertEquals(date, matched.single().date)
    }

    private fun sampleReady(): ForecastProjectionResult.Ready =
        ForecastProjectionResult.Ready(
            currencyCode = "CNY",
            startingBalanceMinor = 100_000L,
            horizonDays = 30,
            asOfDate = date,
            calculatedAt = Instant.parse("2026-01-01T08:00:00Z"),
            includedAccountIds = listOf("a"),
            points =
                listOf(
                    ForecastSeriesPoint(date = date, conservativeMinor = 100_000L, expectedMinor = 100_000L),
                    ForecastSeriesPoint(date = date, conservativeMinor = 70_000L, expectedMinor = 90_000L),
                ),
            excludedItems = emptyList(),
            hasUpcomingItems = true,
            endConservativeMinor = 70_000L,
            endExpectedMinor = 90_000L,
        )

    private fun sourceItem(
        key: String,
        date: LocalDate = this.date,
        status: ForecastItemStatus = ForecastItemStatus.OPEN,
    ): ForecastSourceItem =
        ForecastSourceItem(
            occurrenceKey = key,
            planId = "plan-$key",
            accountId = "a",
            date = date,
            amountMinor = 1_000L,
            currencyCode = "CNY",
            kind = ForecastItemKind.FIXED_EXPENSE,
            status = status,
            selectedForExpected = false,
            label = "$key label",
            linkedTransactionId = null,
        )

    private fun excludedItem(
        key: String,
        amountMinor: Long,
    ): ForecastExcludedItem =
        ForecastExcludedItem(
            item =
                ForecastSourceItem(
                    occurrenceKey = key,
                    planId = "plan-$key",
                    accountId = "a",
                    date = date,
                    amountMinor = amountMinor,
                    currencyCode = "CNY",
                    kind = ForecastItemKind.FIXED_EXPENSE,
                    status = ForecastItemStatus.OVERDUE_UNCONFIRMED,
                    label = "$key label",
                ),
            reason = ForecastExclusionReason.OVERDUE_PENDING_CONFIRMATION,
        )
}
