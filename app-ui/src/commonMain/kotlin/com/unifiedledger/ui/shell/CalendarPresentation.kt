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

/** B06-T14: compact presence marker shown in a day cell when the full amount cannot fit. */
internal const val CALENDAR_CELL_PRESENCE_TEXT: String = "有账"

internal const val CALENDAR_CELL_AMOUNT_FONT_SIZE_SP: Float = 9f

internal const val CALENDAR_CELL_TRANSACTION_COUNT_FONT_SIZE_SP: Float = 9f

internal const val CALENDAR_CELL_DATE_FONT_SIZE_SP: Float = 12f

internal const val CALENDAR_CELL_DATE_MIN_FONT_SIZE_SP: Float = 4f

private fun calendarEstimatedEmWidth(text: String): Float {
    var emWidth = 0f
    for (character in text) {
        emWidth +=
            when {
                character.isDigit() -> 0.64f
                character == '.' || character == ',' || character == ' ' -> 0.34f
                character == '-' || character == '+' -> 0.54f
                character == '\u2022' -> 0.64f
                character == '\u2014' -> 1.0f
                character.code > 0x2E80 -> 1.0f
                else -> 0.72f
            }
    }
    return emWidth
}

/** Conservative one-line width estimate shared by the amount fallback and date typography. */
internal fun calendarTextFitsWidth(
    text: String,
    availableWidthDp: Float,
    fontSizeSp: Float,
    fontScale: Float,
): Boolean {
    if (text.isEmpty() || availableWidthDp <= 0f || fontSizeSp <= 0f || !fontScale.isFinite() || fontScale <= 0f) return false
    return calendarEstimatedEmWidth(text) * fontSizeSp * fontScale <= availableWidthDp
}

/**
 * B06-T14 large-font/long-amount guard: estimates whether the full amount text fits on one line
 * of a day cell. Digits, currency codes and CJK glyphs get conservative em widths; callers keep
 * the date and a recognizable presence marker when this returns false while the selected-day
 * summary still shows the exact amount and currency.
 */
internal fun calendarCellAmountFitsWidth(
    amountText: String,
    availableWidthDp: Float,
    fontSizeSp: Float = CALENDAR_CELL_AMOUNT_FONT_SIZE_SP,
    fontScale: Float = 1f,
): Boolean = calendarTextFitsWidth(amountText, availableWidthDp, fontSizeSp, fontScale)

internal fun calendarCellCompactAmountText(transactionCount: Int): String = if (transactionCount > 0) CALENDAR_CELL_PRESENCE_TEXT else CALENDAR_AMOUNT_ABSENCE_TEXT

/**
 * B06-T14: the transaction-count label is kept only when the shared width estimate guarantees it
 * fits the measured day-cell width at the current font scale; narrow cells at large font scale
 * omit it visually while the cell accessibility description still announces the exact count.
 */
internal fun calendarCellTransactionCountLabel(
    transactionCount: Int,
    availableWidthDp: Float,
    fontSizeSp: Float = CALENDAR_CELL_TRANSACTION_COUNT_FONT_SIZE_SP,
    fontScale: Float = 1f,
): String? {
    if (transactionCount <= 0) return null
    val text = "$transactionCount 笔"
    return text.takeIf { calendarTextFitsWidth(text, availableWidthDp, fontSizeSp, fontScale) }
}

/** Deterministic cell display choice: exact amount, compact presence text, or a guaranteed-fit dot. */
internal sealed interface CalendarCellAmountDisplay {
    data class FullAmount(
        val text: String,
    ) : CalendarCellAmountDisplay

    data class CompactText(
        val text: String,
    ) : CalendarCellAmountDisplay

    data class PresenceMarker(
        val hasTransactions: Boolean,
    ) : CalendarCellAmountDisplay
}

/**
 * B06-T14: picks the richest cell content that fits the measured cell width at the current font
 * scale. When even the compact text ("有账" / "—") cannot fit, the cell falls back to a small
 * presence dot instead of rendering a truncated "…"; the exact amount survives in the cell's
 * accessibility description and the selected-day summary.
 */
internal fun calendarCellAmountDisplay(
    amountText: String,
    transactionCount: Int,
    availableWidthDp: Float,
    fontScale: Float,
): CalendarCellAmountDisplay {
    if (calendarCellAmountFitsWidth(amountText, availableWidthDp, CALENDAR_CELL_AMOUNT_FONT_SIZE_SP, fontScale)) {
        return CalendarCellAmountDisplay.FullAmount(amountText)
    }
    val compactText = calendarCellCompactAmountText(transactionCount)
    if (calendarCellAmountFitsWidth(compactText, availableWidthDp, CALENDAR_CELL_AMOUNT_FONT_SIZE_SP, fontScale)) {
        return CalendarCellAmountDisplay.CompactText(compactText)
    }
    return CalendarCellAmountDisplay.PresenceMarker(hasTransactions = transactionCount > 0)
}

/**
 * B06-T14: bounds the day-number font size to the measured cell width at the current font scale,
 * so narrow calendar cells with 2x font scaling never clip the date before the cell content.
 */
internal fun calendarCellDateFontSizeSp(
    dateText: String,
    availableWidthDp: Float,
    fontScale: Float,
    preferredFontSizeSp: Float = CALENDAR_CELL_DATE_FONT_SIZE_SP,
): Float {
    if (dateText.isEmpty() || availableWidthDp <= 0f || preferredFontSizeSp <= 0f || !fontScale.isFinite() || fontScale <= 0f) {
        return preferredFontSizeSp
    }
    val emWidth = calendarEstimatedEmWidth(dateText)
    if (emWidth <= 0f) return preferredFontSizeSp
    val fittingSize = availableWidthDp / (emWidth * fontScale)
    return fittingSize.coerceIn(CALENDAR_CELL_DATE_MIN_FONT_SIZE_SP, preferredFontSizeSp)
}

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
