package com.unifiedledger.ui.shell

import androidx.compose.ui.graphics.Color
import com.unifiedledger.application.P806CalendarCurrencyView
import com.unifiedledger.application.P806CalendarDayView
import com.unifiedledger.application.P806CalendarView
import com.unifiedledger.application.presentationAmountText
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.theme.DarkLedgerColors
import com.unifiedledger.ui.theme.LedgerAmountKind
import com.unifiedledger.ui.theme.ledgerAmountColor
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.plus

internal const val CALENDAR_CURRENCY_NOTE: String =
    "币种切换仅影响月历与汇总；下方日明细列出全部币种的普通收支，每行标注币种。"

internal const val CALENDAR_DAY_EMPTY_TEXT: String = "该日暂无普通收支记录。"

internal const val CALENDAR_DAY_EMPTY_ACTION: String = "去账本看全部流水"

internal const val CALENDAR_AMOUNT_ABSENCE_TEXT: String = "—"

internal const val CALENDAR_AMOUNT_OVERFLOW_TEXT: String = "超出范围"

internal const val CALENDAR_MONTH_OVERFLOW_TEXT: String = "月度合计金额超出可计算范围，无法显示汇总。"

internal const val CALENDAR_CONTRIBUTION_OVERFLOW_TEXT: String = "普通收支统计金额超出可计算范围"

internal const val CALENDAR_NO_ORDINARY_CONTRIBUTION_TEXT: String = "无普通收支贡献"

internal const val CALENDAR_MASKED_ENTRY_TITLE: String = "记录已隐藏"

internal const val CALENDAR_MASKED_ENTRY_ACCESSIBILITY_TEXT: String = "记录已隐藏，金额已隐藏"

internal val calendarWeekdayLabels: List<String> = listOf("一", "二", "三", "四", "五", "六", "日")

internal fun calendarMonthTitle(month: YearMonth): String = "${month.year}年${month.month.ordinal + 1}月"

internal fun calendarDayTitle(date: LocalDate): String = "${date.monthNumber}月${date.dayOfMonth}日"

/** Monday-first calendar grid padded with null cells to whole weeks; 4, 5 and 6 week months fit. */
internal fun calendarGridWeeks(month: YearMonth): List<List<LocalDate?>> {
    val first = month.firstDay
    val leading = first.dayOfWeek.ordinal
    val dayCount = month.numberOfDays
    val cellCount = ((leading + dayCount + 6) / 7) * 7
    return (0 until cellCount).chunked(7).map { week ->
        week.map { index ->
            val offset = index - leading
            if (offset in 0 until dayCount) first.plus(offset, DateTimeUnit.DAY) else null
        }
    }
}

/**
 * The two ordinary-activity measures of one month, or the explicit reason they cannot be shown.
 * A zero-valued successful total stays distinct from an unavailable selection and from overflow.
 */
internal sealed interface CalendarMonthAmountsResult {
    data class Ready(
        val amounts: CalendarMonthAmounts,
    ) : CalendarMonthAmountsResult

    data object Unavailable : CalendarMonthAmountsResult

    data object Overflow : CalendarMonthAmountsResult
}

internal fun P806CalendarDayView.calendarCurrencyRow(currency: CurrencyUnit?): P806CalendarCurrencyView? {
    if (currency == null) return null
    return currencies.firstOrNull { row -> row.currency == currency }
}

internal fun calendarDayPrimaryMinorUnits(
    day: P806CalendarDayView,
    currency: CurrencyUnit?,
    mode: CalendarDisplayMode,
): Long? {
    val row = day.calendarCurrencyRow(currency) ?: return null
    return when (mode) {
        CalendarDisplayMode.EXPENSE -> row.netExpenseMinorUnits
        CalendarDisplayMode.INCOME -> row.ordinaryIncomeMinorUnits
    }
}

internal fun calendarCellPrimaryText(
    day: P806CalendarDayView,
    currency: CurrencyUnit?,
    mode: CalendarDisplayMode,
    privacyHidden: Boolean,
): String {
    val row = day.calendarCurrencyRow(currency) ?: return CALENDAR_AMOUNT_ABSENCE_TEXT
    val minorUnits =
        when (mode) {
            CalendarDisplayMode.EXPENSE -> row.netExpenseMinorUnits
            CalendarDisplayMode.INCOME -> row.ordinaryIncomeMinorUnits
        }
    val formatted = presentationAmountText(minorUnits, row.currency)
    return if (privacyHidden) maskAmountText(formatted) else formatted
}

internal fun calendarSummaryAmountText(
    minorUnits: Long,
    currency: CurrencyUnit,
    privacyHidden: Boolean,
): String {
    val formatted = presentationAmountText(minorUnits, currency)
    return if (privacyHidden) maskAmountText(formatted) else formatted
}

/** Both ordinary measures of the selected day in the selected currency, on one line. */
internal fun calendarDaySummaryText(
    day: P806CalendarDayView,
    currency: CurrencyUnit?,
    privacyHidden: Boolean,
): String {
    val row = day.calendarCurrencyRow(currency) ?: return CALENDAR_AMOUNT_ABSENCE_TEXT
    val net = calendarSummaryAmountText(row.netExpenseMinorUnits, row.currency, privacyHidden)
    val income = calendarSummaryAmountText(row.ordinaryIncomeMinorUnits, row.currency, privacyHidden)
    return "净支出 $net · 普通收入 $income"
}

/**
 * Sums the selected currency's day rows using checked integer arithmetic. Successful totals,
 * an unavailable selection and overflow are three distinct outcomes so overflow never renders as
 * the `—` absence copy.
 */
internal fun calendarMonthAmounts(
    view: P806CalendarView,
    currency: CurrencyUnit?,
): CalendarMonthAmountsResult {
    if (currency == null || currency !in view.axis) return CalendarMonthAmountsResult.Unavailable
    var net = 0L
    var income = 0L
    for (day in view.days) {
        val row = day.calendarCurrencyRow(currency) ?: continue
        net = darkCheckedAdd(net, row.netExpenseMinorUnits) ?: return CalendarMonthAmountsResult.Overflow
        income = darkCheckedAdd(income, row.ordinaryIncomeMinorUnits) ?: return CalendarMonthAmountsResult.Overflow
    }
    return CalendarMonthAmountsResult.Ready(CalendarMonthAmounts(net, income))
}

/** Disambiguates identical currency codes that only differ by precision/scale. */
internal fun calendarCurrencyOptionLabels(axis: List<CurrencyUnit>): List<String> {
    val codeCounts = axis.groupingBy { unit -> unit.code }.eachCount()
    return axis.map { unit ->
        if ((codeCounts[unit.code] ?: 0) > 1) {
            "${unit.code}（${unit.precision}位小数）"
        } else {
            unit.code
        }
    }
}

/** Expense mode marks a day whose selected-currency ordinary income is positive; privacy hides it. */
internal fun calendarDayShowsIncomeDot(
    day: P806CalendarDayView,
    currency: CurrencyUnit?,
    mode: CalendarDisplayMode,
    privacyHidden: Boolean,
): Boolean {
    if (privacyHidden || mode != CalendarDisplayMode.EXPENSE) return false
    val row = day.calendarCurrencyRow(currency) ?: return false
    return row.ordinaryIncomeMinorUnits > 0L
}

internal fun calendarDayCellAccessibilityText(
    date: LocalDate,
    amountText: String,
    hasIncomeDot: Boolean,
    selected: Boolean,
    privacyHidden: Boolean,
    transactionCount: Int = 0,
): String {
    val parts = ArrayList<String>()
    parts += calendarDayTitle(date)
    if (privacyHidden) {
        if (transactionCount > 0) parts += "共 $transactionCount 笔"
        parts += "金额已隐藏"
    } else {
        if (amountText.isNotBlank()) parts += amountText
        if (transactionCount > 0) parts += "共 $transactionCount 笔"
        if (hasIncomeDot) parts += "含普通收入"
    }
    if (selected) parts += "已选中"
    return parts.joinToString("，")
}

internal fun calendarEntryAmountText(
    line: DarkLedgerAmountLine,
    privacyHidden: Boolean,
): String =
    if (privacyHidden) {
        maskAmountText(line.text).removePrefix("-").removePrefix("+")
    } else {
        darkLedgerSignedRowAmount(line.minorUnits, line.text, false)
    }

/** Resolves a line's own semantic role before falling back to its transaction-level role. */
internal fun calendarEntryLineAmountKind(line: DarkLedgerAmountLine): LedgerAmountKind? = line.amountKind ?: line.contributionKind?.ledgerAmountKind()

/** Contribution lines keep their own expense/income colour; funding lines keep transaction semantics. */
internal fun calendarEntryLineAmountColor(
    colors: DarkLedgerColors,
    item: DarkLedgerEntryItem,
    line: DarkLedgerAmountLine,
): Color {
    val semantic = calendarEntryLineAmountKind(line)
    if (semantic != null) return colors.ledgerAmountColor(semantic)
    return darkLedgerRowAmountColor(colors, item.kind, line.minorUnits)
}

internal fun calendarEntryLineLabel(line: DarkLedgerAmountLine): String = line.contributionKind?.label ?: line.accountName

/** Visible contribution amount keeps its typed label; privacy still masks the numeric amount. */
internal fun calendarEntryContributionText(
    line: DarkLedgerAmountLine,
    privacyHidden: Boolean,
): String {
    val amount = calendarEntryAmountText(line, privacyHidden)
    if (privacyHidden) return amount
    val label = calendarEntryLineLabel(line)
    return if (label.isBlank()) amount else "$label $amount"
}

/**
 * Exact number of top-level LazyColumn items the calendar screen emits for the controller's
 * current settled content. Used to confirm the measured layout belongs to the current content
 * before restoring or recording a scroll anchor.
 */
internal fun calendarContentItemCount(controller: CalendarController): Int {
    // Title + month stepper are always present.
    var count = 2
    when (val monthResult = controller.monthResult) {
        CalendarMonthResult.Loading,
        is CalendarMonthResult.Failed,
        -> return count + 1
        is CalendarMonthResult.Ready -> {
            count += 2 // month summary + grid
            if (monthResult.view.axis.isNotEmpty()) count += 1
            if (controller.selectedDate != null) {
                count += 1 // selected-day summary
                count += calendarDaySectionItemCount(controller.dayPage)
            }
        }
    }
    return count
}

private fun calendarDaySectionItemCount(page: CalendarDayPage): Int =
    when (page) {
        CalendarDayPage.Loading,
        CalendarDayPage.Empty,
        -> 1
        is CalendarDayPage.Rows -> page.rows.size + 2
        is CalendarDayPage.LoadingMore -> page.rows.size + 2
        is CalendarDayPage.Failed -> if (page.rows.isEmpty()) 1 else page.rows.size + 2
    }

/** The visible title of a drilldown row; privacy masking never exposes notes, categories or type. */
internal fun calendarEntryTitleText(
    item: DarkLedgerEntryItem,
    privacyHidden: Boolean,
): String = if (privacyHidden) CALENDAR_MASKED_ENTRY_TITLE else item.title

/** The visible subtitle of a drilldown row; category, kind and account details hide under privacy. */
internal fun calendarEntrySubtitleText(
    item: DarkLedgerEntryItem,
    privacyHidden: Boolean,
): String? = if (privacyHidden) null else darkEntrySubtitleLine(item)

/** The drilldown row's statistics time, always shown unmasked and omitted under privacy. */
internal fun calendarEntryStatisticsText(
    item: DarkLedgerEntryItem,
    privacyHidden: Boolean,
): String? =
    if (privacyHidden) {
        null
    } else {
        item.statisticsText
            .trim()
            .takeIf { text -> text.isNotEmpty() }
            ?.let { text -> "统计 $text" }
    }

internal fun calendarEntryAccessibilityText(
    item: DarkLedgerEntryItem,
    privacyHidden: Boolean,
): String {
    if (privacyHidden) return CALENDAR_MASKED_ENTRY_ACCESSIBILITY_TEXT
    val parts = ArrayList<String>()
    if (item.title.isNotBlank()) parts += item.title
    if (item.kindLabel.isNotBlank() && item.kindLabel != item.title) parts += item.kindLabel
    calendarEntryStatisticsText(item, privacyHidden = false)?.let(parts::add)
    if (item.contributionLines.isNotEmpty()) {
        item.contributionLines.forEach { line ->
            val account = calendarEntryLineLabel(line).trim()
            val amount = calendarEntryAmountText(line, privacyHidden = false)
            parts += if (account.isEmpty()) amount else "$account $amount"
        }
    } else {
        item.contributionAbsenceText
            ?.trim()
            ?.takeIf { text -> text.isNotEmpty() }
            ?.let(parts::add)
    }
    if (item.amountLines.isEmpty()) {
        if (item.contributionLines.isEmpty()) {
            item.amountAbsenceText
                ?.trim()
                ?.takeIf { text -> text.isNotEmpty() }
                ?.let(parts::add)
        }
    } else {
        item.amountLines.forEach { line ->
            val account = calendarEntryLineLabel(line).trim()
            val amount = calendarEntryAmountText(line, privacyHidden = false)
            parts += if (account.isEmpty()) amount else "$account $amount"
        }
    }
    return parts.joinToString("，")
}
