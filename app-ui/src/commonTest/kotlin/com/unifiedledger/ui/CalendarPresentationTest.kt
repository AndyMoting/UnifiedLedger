package com.unifiedledger.ui

import com.unifiedledger.application.P806CalendarCurrencyView
import com.unifiedledger.application.P806CalendarDayView
import com.unifiedledger.application.P806CalendarView
import com.unifiedledger.application.P806Window
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.shell.CALENDAR_CELL_PRESENCE_TEXT
import com.unifiedledger.ui.shell.CALENDAR_DAY_EMPTY_ACTION
import com.unifiedledger.ui.shell.CALENDAR_DAY_EMPTY_TEXT
import com.unifiedledger.ui.shell.CALENDAR_MASKED_ENTRY_ACCESSIBILITY_TEXT
import com.unifiedledger.ui.shell.CALENDAR_MONTH_OVERFLOW_TEXT
import com.unifiedledger.ui.shell.CalendarCellAmountDisplay
import com.unifiedledger.ui.shell.CalendarController
import com.unifiedledger.ui.shell.CalendarDayData
import com.unifiedledger.ui.shell.CalendarDisplayMode
import com.unifiedledger.ui.shell.CalendarMonthAmountsResult
import com.unifiedledger.ui.shell.CalendarReadResult
import com.unifiedledger.ui.shell.calendarCellAmountDisplay
import com.unifiedledger.ui.shell.calendarCellAmountFitsWidth
import com.unifiedledger.ui.shell.calendarCellCompactAmountText
import com.unifiedledger.ui.shell.calendarCellDateFontSizeSp
import com.unifiedledger.ui.shell.calendarCellPrimaryText
import com.unifiedledger.ui.shell.calendarCellTransactionCountLabel
import com.unifiedledger.ui.shell.calendarContentItemCount
import com.unifiedledger.ui.shell.calendarCurrencyOptionLabels
import com.unifiedledger.ui.shell.calendarDayCellAccessibilityText
import com.unifiedledger.ui.shell.calendarDayPrimaryMinorUnits
import com.unifiedledger.ui.shell.calendarDayShowsIncomeDot
import com.unifiedledger.ui.shell.calendarDaySummaryText
import com.unifiedledger.ui.shell.calendarDayTitle
import com.unifiedledger.ui.shell.calendarEntryAccessibilityText
import com.unifiedledger.ui.shell.calendarEntryAmountText
import com.unifiedledger.ui.shell.calendarEntryStatisticsText
import com.unifiedledger.ui.shell.calendarEntrySubtitleText
import com.unifiedledger.ui.shell.calendarEntryTitleText
import com.unifiedledger.ui.shell.calendarGridWeeks
import com.unifiedledger.ui.shell.calendarMonthAmounts
import com.unifiedledger.ui.shell.calendarMonthTitle
import com.unifiedledger.ui.shell.calendarSummaryAmountText
import com.unifiedledger.ui.shell.calendarTextFitsWidth
import com.unifiedledger.ui.shell.calendarWeekdayLabels
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CalendarPresentationTest {
    @Test
    fun monthAndDayTitlesAndWeekdayLabelsAreChinese() {
        assertEquals("2026年11月", calendarMonthTitle(YearMonth(2026, 11)))
        assertEquals("11月18日", calendarDayTitle(LocalDate(2026, 11, 18)))
        assertEquals(listOf("一", "二", "三", "四", "五", "六", "日"), calendarWeekdayLabels)
    }

    @Test
    fun gridIsMondayFirstAndCoversFourFiveAndSixWeekMonths() {
        val fourWeekFebruary = calendarGridWeeks(YearMonth(2021, 2))
        assertEquals(4, fourWeekFebruary.size)
        assertTrue(fourWeekFebruary.all { week -> week.size == 7 })
        assertTrue(fourWeekFebruary.all { week -> week.all { date -> date != null } })
        assertEquals(LocalDate(2021, 2, 1), fourWeekFebruary.first().first())
        assertEquals(LocalDate(2021, 2, 28), fourWeekFebruary.last().last())

        val august = calendarGridWeeks(YearMonth(2026, 8))
        assertEquals(6, august.size)
        assertTrue(august.all { week -> week.size == 7 })
        assertEquals(listOf(null, null, null, null, null, LocalDate(2026, 8, 1), LocalDate(2026, 8, 2)), august.first())
        assertEquals(LocalDate(2026, 8, 31), august.last().first())
        assertTrue(august.last().drop(1).all { date -> date == null })

        val leapFebruary = calendarGridWeeks(YearMonth(2024, 2))
        assertEquals(5, leapFebruary.size)
        assertEquals(listOf(null, null, null, LocalDate(2024, 2, 1)), leapFebruary.first().take(4))
        assertEquals(LocalDate(2024, 2, 29), leapFebruary[4][3])
        assertNull(leapFebruary[4][4])
        assertNull(leapFebruary[4][6])

        val november = calendarGridWeeks(YearMonth(2026, 11))
        assertEquals(6, november.size)
        assertEquals(listOf(null, null, null, null, null, null, LocalDate(2026, 11, 1)), november.first())
        assertEquals(LocalDate(2026, 11, 30), november.last().first())
        assertNull(november.last().last())
    }

    @Test
    fun amountModeSwitchUsesTheSameSelectedCurrency() {
        val day = presentationDay()
        assertEquals(25_000L, calendarDayPrimaryMinorUnits(day, darkInsightsCny, CalendarDisplayMode.EXPENSE))
        assertEquals(200_000L, calendarDayPrimaryMinorUnits(day, darkInsightsCny, CalendarDisplayMode.INCOME))
        assertEquals(10_000L, calendarDayPrimaryMinorUnits(day, darkInsightsUsd, CalendarDisplayMode.EXPENSE))
        assertEquals(50_000L, calendarDayPrimaryMinorUnits(day, darkInsightsUsd, CalendarDisplayMode.INCOME))
        assertNull(calendarDayPrimaryMinorUnits(day, CurrencyUnit("EUR", 2), CalendarDisplayMode.EXPENSE))

        assertEquals("250.00 CNY", calendarCellPrimaryText(day, darkInsightsCny, CalendarDisplayMode.EXPENSE, privacyHidden = false))
        assertEquals("2000.00 CNY", calendarCellPrimaryText(day, darkInsightsCny, CalendarDisplayMode.INCOME, privacyHidden = false))
        assertEquals("—", calendarCellPrimaryText(day, null, CalendarDisplayMode.EXPENSE, privacyHidden = false))
    }

    @Test
    fun summariesArePerSelectedCurrencyAndOneLineForTheSelectedDay() {
        val day = presentationDay()
        assertEquals("250.00 CNY", calendarSummaryAmountText(25_000L, darkInsightsCny, privacyHidden = false))
        assertEquals("净支出 250.00 CNY · 普通收入 2000.00 CNY", calendarDaySummaryText(day, darkInsightsCny, privacyHidden = false))
        assertEquals("净支出 100.00 USD · 普通收入 500.00 USD", calendarDaySummaryText(day, darkInsightsUsd, privacyHidden = false))
        assertEquals("—", calendarDaySummaryText(day, null, privacyHidden = false))
        assertFalse(calendarDaySummaryText(day, darkInsightsCny, privacyHidden = false).contains("USD"))
        assertFalse(calendarDaySummaryText(day, darkInsightsUsd, privacyHidden = false).contains("CNY"))

        val monthView = presentationMonthView(day)
        val cnyTotals = assertIs<CalendarMonthAmountsResult.Ready>(calendarMonthAmounts(monthView, darkInsightsCny)).amounts
        assertEquals(CalendarMonthAmountsExpectation(net = 27_500L, income = 205_000L), CalendarMonthAmountsExpectation(cnyTotals.netExpenseMinorUnits, cnyTotals.ordinaryIncomeMinorUnits))
        val usdTotals = assertIs<CalendarMonthAmountsResult.Ready>(calendarMonthAmounts(monthView, darkInsightsUsd)).amounts
        assertEquals(CalendarMonthAmountsExpectation(net = 12_000L, income = 55_000L), CalendarMonthAmountsExpectation(usdTotals.netExpenseMinorUnits, usdTotals.ordinaryIncomeMinorUnits))
        assertEquals(CalendarMonthAmountsResult.Unavailable, calendarMonthAmounts(monthView, null))
        assertEquals(CalendarMonthAmountsResult.Unavailable, calendarMonthAmounts(monthView, CurrencyUnit("EUR", 2)))
    }

    @Test
    fun privacyMasksEveryDisplayedAmountAndNeverShowsTheIncomeDot() {
        val day = presentationDay()
        val hiddenCell = calendarCellPrimaryText(day, darkInsightsCny, CalendarDisplayMode.EXPENSE, privacyHidden = true)
        assertFalse(hiddenCell.any { character -> character.isDigit() }, "cell amount leaked digits: $hiddenCell")
        val hiddenSummary = calendarDaySummaryText(day, darkInsightsCny, privacyHidden = true)
        assertFalse(hiddenSummary.any { character -> character.isDigit() }, "day summary leaked digits: $hiddenSummary")
        assertTrue(hiddenSummary.contains("CNY"))
        val hiddenMonthAmount = calendarSummaryAmountText(25_000L, darkInsightsCny, privacyHidden = true)
        assertFalse(hiddenMonthAmount.any { character -> character.isDigit() })
        assertTrue(calendarDayShowsIncomeDot(day, darkInsightsCny, CalendarDisplayMode.EXPENSE, privacyHidden = false))
        assertFalse(calendarDayShowsIncomeDot(day, darkInsightsCny, CalendarDisplayMode.EXPENSE, privacyHidden = true))
        assertFalse(calendarDayShowsIncomeDot(day, darkInsightsCny, CalendarDisplayMode.INCOME, privacyHidden = false))
        val zeroIncomeDay = day.copy(currencies = day.currencies.map { row -> row.copy(ordinaryIncomeMinorUnits = 0L) })
        assertFalse(calendarDayShowsIncomeDot(zeroIncomeDay, darkInsightsCny, CalendarDisplayMode.EXPENSE, privacyHidden = false))
    }

    @Test
    fun accessibilityHidesAmountsAndIncomeStatusWhenPrivacyIsOn() {
        val date = LocalDate(2026, 11, 18)
        val visible = calendarDayCellAccessibilityText(date, "250.00", hasIncomeDot = true, selected = true, privacyHidden = false)
        assertTrue(visible.contains("11月18日"))
        assertTrue(visible.contains("250.00"))
        assertTrue(visible.contains("含普通收入"))
        assertTrue(visible.contains("已选中"))
        val hidden = calendarDayCellAccessibilityText(date, "250.00", hasIncomeDot = true, selected = true, privacyHidden = true)
        assertTrue(hidden.contains("11月18日"))
        assertTrue(hidden.contains("金额已隐藏"))
        assertTrue(hidden.contains("已选中"))
        assertFalse(hidden.contains("250.00"))
        assertFalse(hidden.contains("含普通收入"))
        assertFalse(hidden.contains("收入"))
    }

    @Test
    fun entryRowsKeepEachCurrencyLabelAndMaskTheirAccessibilityText() {
        val item = calendarEntryItem("tx-1", minorUnits = 2_500L, currency = darkInsightsCny)
        val line = item.amountLines.single()
        assertEquals("25.00 CNY", line.text)
        assertEquals("+25.00 CNY", calendarEntryAmountText(line, privacyHidden = false))
        val hiddenAmount = calendarEntryAmountText(line, privacyHidden = true)
        assertFalse(hiddenAmount.any { character -> character.isDigit() })
        assertTrue(hiddenAmount.contains("CNY"))

        val visibleDescription = calendarEntryAccessibilityText(item, privacyHidden = false)
        assertTrue(visibleDescription.contains("测试交易"))
        assertTrue(visibleDescription.contains("支出"))
        assertTrue(visibleDescription.contains("餐饮"))
        assertTrue(visibleDescription.contains("25.00 CNY"))
        val hiddenDescription = calendarEntryAccessibilityText(item, privacyHidden = true)
        assertEquals(CALENDAR_MASKED_ENTRY_ACCESSIBILITY_TEXT, hiddenDescription)
        assertFalse(hiddenDescription.contains("测试交易"))
        assertFalse(hiddenDescription.contains("餐饮"))
        assertFalse(hiddenDescription.contains("25.00"))
        assertFalse(hiddenDescription.contains("CNY"))
        assertEquals("记录已隐藏", calendarEntryTitleText(item, privacyHidden = true))
        assertNull(calendarEntrySubtitleText(item, privacyHidden = true))
        assertNull(calendarEntryStatisticsText(item, privacyHidden = true))
        assertEquals("统计 2026-11-18", calendarEntryStatisticsText(item, privacyHidden = false))
    }

    @Test
    fun emptyDayCopyAndActionAreExplicit() {
        assertEquals("该日暂无普通收支记录。", CALENDAR_DAY_EMPTY_TEXT)
        assertEquals("去账本看全部流水", CALENDAR_DAY_EMPTY_ACTION)
    }

    @Test
    fun emptyAmountEntryAccessibilityTextIncludesTheAbsenceCopy() {
        val item = calendarEntryItem("tx-empty").copy(amountLines = emptyList(), amountAbsenceText = "读取失败")
        val visibleDescription = calendarEntryAccessibilityText(item, privacyHidden = false)
        assertTrue(visibleDescription.contains("测试交易"))
        assertTrue(visibleDescription.contains("读取失败"))
        val hiddenDescription = calendarEntryAccessibilityText(item, privacyHidden = true)
        assertEquals(CALENDAR_MASKED_ENTRY_ACCESSIBILITY_TEXT, hiddenDescription)
        assertFalse(hiddenDescription.contains("测试交易"))
        assertFalse(hiddenDescription.contains("读取失败"))
    }

    @Test
    fun dayCellTextKeepsTheCurrencyAndAccessibilityCountsDailyActivity() {
        val day = presentationDay()
        assertEquals("100.00 USD", calendarCellPrimaryText(day, darkInsightsUsd, CalendarDisplayMode.EXPENSE, privacyHidden = false))
        val visible =
            calendarDayCellAccessibilityText(
                date = day.date,
                amountText = "250.00 CNY",
                hasIncomeDot = true,
                selected = false,
                privacyHidden = false,
                transactionCount = 3,
            )
        assertTrue(visible.contains("250.00 CNY"))
        assertTrue(visible.contains("共 3 笔"))
        val empty =
            calendarDayCellAccessibilityText(
                date = day.date,
                amountText = "0.00 CNY",
                hasIncomeDot = false,
                selected = false,
                privacyHidden = false,
                transactionCount = 0,
            )
        assertFalse(empty.contains("共"))
        val hidden =
            calendarDayCellAccessibilityText(
                date = day.date,
                amountText = "250.00 CNY",
                hasIncomeDot = true,
                selected = false,
                privacyHidden = true,
                transactionCount = 3,
            )
        assertTrue(hidden.contains("共 3 笔"))
        assertTrue(hidden.contains("金额已隐藏"))
        assertFalse(hidden.contains("250.00"))
    }

    @Test
    fun monthlyTotalsReportOverflowExplicitlyInsteadOfAbsence() {
        val firstDay = presentationDay()
        val overflowingDay =
            firstDay.copy(
                currencies =
                    listOf(
                        P806CalendarCurrencyView(
                            currency = darkInsightsCny,
                            ordinaryIncomeMinorUnits = 0L,
                            netExpenseMinorUnits = Long.MAX_VALUE,
                        ),
                    ),
            )
        val secondDay =
            firstDay.copy(
                date = LocalDate(2026, 11, 19),
                currencies =
                    listOf(
                        P806CalendarCurrencyView(
                            currency = darkInsightsCny,
                            ordinaryIncomeMinorUnits = 0L,
                            netExpenseMinorUnits = 1L,
                        ),
                    ),
            )
        val view =
            P806CalendarView(
                ledgerId = darkInsightsLedgerId,
                month = YearMonth(2026, 11),
                axis = listOf(darkInsightsCny),
                days = listOf(overflowingDay, secondDay),
            )
        assertEquals(CalendarMonthAmountsResult.Overflow, calendarMonthAmounts(view, darkInsightsCny))
        assertEquals("月度合计金额超出可计算范围，无法显示汇总。", CALENDAR_MONTH_OVERFLOW_TEXT)
    }

    @Test
    fun narrowLargeFontCellsFallBackToThePresenceMarkerWhileSelectedSummaryKeepsExactAmount() {
        // A phone-width cell at normal font cannot fit a full amount with its currency code.
        assertFalse(calendarCellAmountFitsWidth("250.00 CNY", availableWidthDp = 38f, fontSizeSp = 9f, fontScale = 1f))
        // Large font makes even a short amount overflow while a wide window still fits it.
        assertFalse(calendarCellAmountFitsWidth("12.00", availableWidthDp = 38f, fontSizeSp = 9f, fontScale = 2f))
        assertTrue(calendarCellAmountFitsWidth("12.00", availableWidthDp = 120f, fontSizeSp = 9f, fontScale = 1f))
        assertFalse(calendarCellAmountFitsWidth("", 120f))
        assertFalse(calendarCellAmountFitsWidth("12.00", 0f))
        assertFalse(calendarCellAmountFitsWidth("12.00", 120f, fontScale = 0f))
        assertEquals(CALENDAR_CELL_PRESENCE_TEXT, calendarCellCompactAmountText(transactionCount = 2))
        assertEquals("—", calendarCellCompactAmountText(transactionCount = 0))
        // The selected-day summary still renders the exact original amount and currency.
        val day = presentationDay()
        assertEquals("净支出 250.00 CNY · 普通收入 2000.00 CNY", calendarDaySummaryText(day, darkInsightsCny, privacyHidden = false))
    }

    @Test
    fun narrowLargeFontCellsNeverEllipsizeTheFallbackAndBoundDateTypography() {
        // Wide cell: the exact amount is shown.
        assertEquals(
            CalendarCellAmountDisplay.FullAmount("12.00 CNY"),
            calendarCellAmountDisplay("12.00 CNY", transactionCount = 1, availableWidthDp = 120f, fontScale = 1f),
        )
        // 38dp phone cell at 1x: the amount does not fit, compact "有账" fits and is used intact.
        assertEquals(
            CalendarCellAmountDisplay.CompactText(CALENDAR_CELL_PRESENCE_TEXT),
            calendarCellAmountDisplay("250.00 CNY", transactionCount = 2, availableWidthDp = 38f, fontScale = 1f),
        )
        // 24dp cell at 2x font: even "有账" (36dp) cannot fit. Fall back to a guaranteed-fit dot,
        // never to a Text that Compose would truncate to "…".
        assertEquals(
            CalendarCellAmountDisplay.PresenceMarker(hasTransactions = true),
            calendarCellAmountDisplay("250.00 CNY", transactionCount = 2, availableWidthDp = 24f, fontScale = 2f),
        )
        assertEquals(
            CalendarCellAmountDisplay.PresenceMarker(hasTransactions = false),
            calendarCellAmountDisplay("250.00 CNY", transactionCount = 0, availableWidthDp = 16f, fontScale = 2f),
        )
        // The one-glyph absence dash still fits at 2x in a 24dp cell (1em * 9sp * 2 = 18dp).
        assertEquals(
            CalendarCellAmountDisplay.CompactText("—"),
            calendarCellAmountDisplay("0.00 CNY", transactionCount = 0, availableWidthDp = 24f, fontScale = 2f),
        )

        // Date typography shrinks only as needed and never exceeds the preferred 12sp.
        assertEquals(12f, calendarCellDateFontSizeSp("31", availableWidthDp = 60f, fontScale = 2f))
        val narrowDateSize = calendarCellDateFontSizeSp("31", availableWidthDp = 24f, fontScale = 2f)
        assertTrue(narrowDateSize in 4f..12f)
        assertTrue(narrowDateSize < 12f)
        assertTrue(calendarTextFitsWidth("31", availableWidthDp = 24f, fontSizeSp = narrowDateSize, fontScale = 2f))
        assertEquals(12f, calendarCellDateFontSizeSp("", availableWidthDp = 0f, fontScale = 0f))

        // Even when the cell displays only a dot, accessibility keeps the exact full amount and
        // the selected-day detail still renders the exact amount and currency.
        val description =
            calendarDayCellAccessibilityText(
                date = LocalDate(2026, 11, 18),
                amountText = "250.00 CNY",
                hasIncomeDot = true,
                selected = true,
                privacyHidden = false,
                transactionCount = 2,
            )
        assertTrue(description.contains("250.00 CNY"))
        assertTrue(description.contains("共 2 笔"))
        assertEquals(
            "净支出 250.00 CNY · 普通收入 2000.00 CNY",
            calendarDaySummaryText(presentationDay(), darkInsightsCny, privacyHidden = false),
        )
    }

    @Test
    fun narrowLargeFontCellsOmitTheTransactionCountLabelWhileAccessibilityKeepsIt() {
        // Wide cell: the 9sp count label renders intact.
        assertEquals("1 笔", calendarCellTransactionCountLabel(1, availableWidthDp = 120f, fontScale = 1f))
        assertEquals("12 笔", calendarCellTransactionCountLabel(12, availableWidthDp = 120f, fontScale = 1f))
        // 24dp cell at 2x font: even "1 笔" (1.98em * 9sp * 2 = 35.64dp) cannot fit, so the label
        // is omitted visually instead of clipping.
        assertNull(calendarCellTransactionCountLabel(1, availableWidthDp = 24f, fontScale = 2f))
        // The same 24dp cell at 1x fits "1 笔" (17.82dp) but not a long three-digit count (29.34dp).
        assertEquals("1 笔", calendarCellTransactionCountLabel(1, availableWidthDp = 24f, fontScale = 1f))
        assertNull(calendarCellTransactionCountLabel(100, availableWidthDp = 24f, fontScale = 1f))
        // Empty counts and invalid measurements never render a label.
        assertNull(calendarCellTransactionCountLabel(0, availableWidthDp = 120f, fontScale = 1f))
        assertNull(calendarCellTransactionCountLabel(1, availableWidthDp = 0f, fontScale = 1f))
        assertNull(calendarCellTransactionCountLabel(1, availableWidthDp = 120f, fontScale = 0f))

        // 24dp cell at 2x font with the amount falling back to a dot: both the amount and the
        // count label are omitted visually, while the full accessibility description keeps both.
        assertEquals(
            CalendarCellAmountDisplay.PresenceMarker(hasTransactions = true),
            calendarCellAmountDisplay("250.00 CNY", transactionCount = 1, availableWidthDp = 24f, fontScale = 2f),
        )
        assertNull(calendarCellTransactionCountLabel(1, availableWidthDp = 24f, fontScale = 2f))
        val description =
            calendarDayCellAccessibilityText(
                date = LocalDate(2026, 11, 18),
                amountText = "250.00 CNY",
                hasIncomeDot = false,
                selected = false,
                privacyHidden = false,
                transactionCount = 1,
            )
        assertTrue(description.contains("250.00 CNY"))
        assertTrue(description.contains("共 1 笔"))
    }

    @Test
    fun currencyOptionLabelsDisambiguateOnlyDuplicateCodes() {
        val labels =
            calendarCurrencyOptionLabels(
                listOf(
                    CurrencyUnit("CNY", 2),
                    CurrencyUnit("CNY", 0),
                    CurrencyUnit("USD", 2),
                ),
            )
        assertEquals(listOf("CNY（2位小数）", "CNY（0位小数）", "USD"), labels)
    }

    @Test
    fun contentItemCountMatchesOnlyTheSettledCalendarLayout() =
        runBlocking {
            val month = YearMonth(2026, 11)
            val window = P806Window(startEpochNanos = 5_000L, endEpochNanos = 6_000L)
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { requested ->
                CalendarReadResult.Ready(
                    calendarViewWithCurrencies(
                        month = requested,
                        currencies = listOf(darkInsightsCny),
                        dayWindows = mapOf(18 to window),
                    ),
                )
            }
            gateway.dayAnswer = { requestedWindow, _ ->
                CalendarReadResult.Ready(
                    CalendarDayData(
                        ledgerId = darkInsightsLedgerId,
                        window = requestedWindow,
                        rows = listOf(calendarEntryItem("tx-1"), calendarEntryItem("tx-2")),
                        totalCount = 2,
                        nextCursor = null,
                    ),
                )
            }
            val controller = CalendarController(gateway, initialMonth = month)
            // Title + stepper + loading card.
            assertEquals(3, calendarContentItemCount(controller))

            controller.loadMonth()
            // Title + stepper + summary + currency + grid.
            assertEquals(5, calendarContentItemCount(controller))

            controller.selectDate(LocalDate(2026, 11, 18))
            // Selected summary + day loading card.
            assertEquals(7, calendarContentItemCount(controller))

            controller.loadSelectedDay()
            // Selected summary + day count + two rows + footer.
            assertEquals(10, calendarContentItemCount(controller))

            controller.selectMonth(YearMonth(2026, 12))
            assertEquals(3, calendarContentItemCount(controller))
        }
}

private data class CalendarMonthAmountsExpectation(
    val net: Long,
    val income: Long,
)

private fun presentationDay(): P806CalendarDayView =
    P806CalendarDayView(
        date = LocalDate(2026, 11, 18),
        window = P806Window(startEpochNanos = 1_000L, endEpochNanos = 2_000L),
        currencies =
            listOf(
                P806CalendarCurrencyView(
                    currency = darkInsightsCny,
                    ordinaryIncomeMinorUnits = 200_000L,
                    netExpenseMinorUnits = 25_000L,
                ),
                P806CalendarCurrencyView(
                    currency = darkInsightsUsd,
                    ordinaryIncomeMinorUnits = 50_000L,
                    netExpenseMinorUnits = 10_000L,
                ),
            ),
        transactionCount = 3,
    )

private fun presentationMonthView(firstDay: P806CalendarDayView): P806CalendarView {
    val secondDay =
        firstDay.copy(
            date = LocalDate(2026, 11, 19),
            currencies =
                listOf(
                    P806CalendarCurrencyView(
                        currency = darkInsightsCny,
                        ordinaryIncomeMinorUnits = 5_000L,
                        netExpenseMinorUnits = 2_500L,
                    ),
                    P806CalendarCurrencyView(
                        currency = darkInsightsUsd,
                        ordinaryIncomeMinorUnits = 5_000L,
                        netExpenseMinorUnits = 2_000L,
                    ),
                ),
        )
    return P806CalendarView(
        ledgerId = darkInsightsLedgerId,
        month = YearMonth(2026, 11),
        axis = listOf(darkInsightsCny, darkInsightsUsd),
        days = listOf(firstDay, secondDay),
    )
}
