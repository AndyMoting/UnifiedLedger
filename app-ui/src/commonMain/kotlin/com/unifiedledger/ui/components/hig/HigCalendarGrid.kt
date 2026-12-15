package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.P806CalendarDayView
import com.unifiedledger.application.P806CalendarView
import com.unifiedledger.ui.UiPresentationProfile
import com.unifiedledger.ui.calendarDayCountText
import com.unifiedledger.ui.calendarDayShowsAmounts
import com.unifiedledger.ui.calendarVisibleCurrencyRows
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.p806CalendarCurrencyText
import com.unifiedledger.ui.p806CalendarGrid
import com.unifiedledger.ui.p806CalendarIntensityLevel
import com.unifiedledger.ui.p806CalendarMonthMaxExpense
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.UiTokens
import kotlinx.datetime.LocalDate
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** §9.22 日历格：格高 ≥44（`tokens.sizes.touchLowerBound`）、7 列、格内 padding 4. */
private val HIG_CALENDAR_CELL_PADDING = 4.dp
private val HIG_CALENDAR_CELL_RADIUS = 8.dp

/** §9.22 金额分级色阶：四档，逐档加深 10%（只混 `tint` 与 `grouped2`，不新增颜色语义）. */
private const val HIG_CALENDAR_CELL_ALPHA_STEP = 0.10f

/** 紧凑金额格内的等宽数字特性. */
private const val HIG_CALENDAR_TABULAR_FIGURES = "tnum"

/** The one missing-value sentence of an empty cell (the P8 grid's own words, verbatim). */
internal const val HIG_CALENDAR_CELL_EMPTY_TEXT: String = "无数据"

/**
 * One §9.22 calendar cell: the date, its accepted payload (`null` when the date has no payload at all),
 * the day's already-formatted-and-masked amount lines, its count line, the 0..4 intensity level and the
 * one announced sentence.
 *
 * The amount lines and the count are EMPTY for a day without movement on the Android profile — the
 * existing `calendarVisibleCurrencyRows`/`calendarDayCountText` drops a real zero from the cell rather
 * than printing `0.00` — so a no-data day can never be rendered as a fabricated zero (G4).
 */
internal data class HigCalendarCellPresentation(
    val date: LocalDate,
    val day: P806CalendarDayView?,
    val amountLines: List<String>,
    /** 格内第二行的单个带符号紧凑金额（如 `-173.20`、`+50.00`），多币种为「多币种」，零收支天为 null. */
    val compactAmountText: String?,
    val countText: String?,
    val level: Int,
    val description: String,
)

/**
 * The month grid of §9.22, folded from the SAME accepted payload and the SAME pure helpers the P8 grid
 * reads (`p806CalendarGrid`, `p806CalendarMonthMaxExpense`, `calendarVisibleCurrencyRows`,
 * `calendarDayCountText`, `p806CalendarCellContentDescription`), so the two families cannot disagree
 * about a date, an amount or a count.
 *
 * [masked] applies [maskAmountText] to every amount line and to the announced sentence at the one place
 * they become text (D-S4-3-5); the payload keeps its exact minor units. Pure, so the "no fabricated
 * zero" and "level 0 for a no-movement day" claims are asserted without a composition.
 */
internal fun higCalendarWeeks(
    loaded: P806CalendarView,
    profile: UiPresentationProfile,
    masked: Boolean,
): List<List<HigCalendarCellPresentation?>> {
    val monthMaxExpense = p806CalendarMonthMaxExpense(loaded)
    return p806CalendarGrid(loaded.month, loaded.days).weeks.map { week ->
        week.map { cell ->
            if (cell == null) return@map null
            val day = cell.day
            HigCalendarCellPresentation(
                date = cell.date,
                day = day,
                amountLines =
                    day
                        ?.let { present -> calendarVisibleCurrencyRows(present, profile) }
                        .orEmpty()
                        .map { row -> higMaskedAmount(p806CalendarCurrencyText(row), masked) },
                compactAmountText = day?.let { present -> higCalendarCompactAmountText(present, masked) },
                countText = day?.let { present -> calendarDayCountText(present, profile) },
                level = day?.let { present -> higCalendarCellLevel(present, monthMaxExpense) } ?: 0,
                description =
                    if (day == null) {
                        "${cell.date}，$HIG_CALENDAR_CELL_EMPTY_TEXT"
                    } else {
                        higCalendarCellDescription(day, masked)
                    },
            )
        }
    }
}

/**
 * The compact in-cell amount line: one signed value per day (income positive, net expense negative,
 * e.g. `-173.20` / `+50.00`), with no currency code and no 「支出/收入」 wording. Multiple active
 * currencies collapse to 「多币种」 (never stacked lines), and a day with no movement yields `null`
 * so a zero day shows no fabricated `0.00`. `Long.MIN_VALUE` stays exact through the string-based
 * subtraction guard below.
 */
internal fun higCalendarCompactAmountText(
    day: P806CalendarDayView,
    masked: Boolean,
): String? {
    if (!calendarDayShowsAmounts(day)) return null
    val activeRows =
        day.currencies.filter { row ->
            row.netExpenseMinorUnits != 0L || row.ordinaryIncomeMinorUnits != 0L
        }
    if (activeRows.isEmpty()) return null
    if (activeRows.size > 1) return HIG_MULTI_CURRENCY_TEXT
    val row = activeRows.single()
    val signed = higCalendarSignedNetMinorUnits(row.ordinaryIncomeMinorUnits, row.netExpenseMinorUnits)
    val raw = formatMinorUnits(signed, row.currency.precision)
    val signedText = if (signed > 0L) "+$raw" else raw
    return higMaskedAmount(signedText, masked)
}

/** `income - netExpense` with explicit saturation guards so no extreme `Long` pair overflows. */
internal fun higCalendarSignedNetMinorUnits(
    ordinaryIncomeMinorUnits: Long,
    netExpenseMinorUnits: Long,
): Long =
    when {
        netExpenseMinorUnits == 0L -> ordinaryIncomeMinorUnits
        netExpenseMinorUnits > 0L && ordinaryIncomeMinorUnits < Long.MIN_VALUE + netExpenseMinorUnits -> Long.MIN_VALUE
        netExpenseMinorUnits < 0L && ordinaryIncomeMinorUnits > Long.MAX_VALUE + netExpenseMinorUnits -> Long.MAX_VALUE
        else -> ordinaryIncomeMinorUnits - netExpenseMinorUnits
    }

/**
 * One cell's 0..4 intensity level over the month's largest positive net expense. It mirrors the P8
 * grid's own per-cell magnitude (`P503CalendarScreen.p806CalendarCellExpense`, private there) and hands
 * it to the SAME `p806CalendarIntensityLevel` bucketing, so the colour scale never states a fact the
 * existing page did not.
 */
internal fun higCalendarCellLevel(
    day: P806CalendarDayView,
    monthMaxExpenseMinorUnits: Long,
): Int {
    val magnitude = day.currencies.maxOfOrNull { row -> row.netExpenseMinorUnits }?.coerceAtLeast(0L) ?: 0L
    return p806CalendarIntensityLevel(magnitude, monthMaxExpenseMinorUnits)
}

/**
 * The cell's fill of one level, or `null` when the cell paints no fill at all. Level 0 (no movement,
 * income-only or zero days) paints nothing instead of a "zero" tint, and every level above it blends
 * `grouped2` towards `tint` from the token layer — no literal colour and no new colour semantics
 * (§9.22 「沿用既有实现的分级，不新增语义」).
 */
internal fun higCalendarCellFill(
    tokens: UiTokens,
    level: Int,
): Color? {
    if (level <= 0) return null
    val alpha = (HIG_CALENDAR_CELL_ALPHA_STEP * level).coerceAtMost(1f)
    return lerp(tokens.grouped2, tokens.tint, alpha)
}

/**
 * One cell's announced sentence: the P8 `p806CalendarCellContentDescription` shape (the date, every axis
 * currency's exact pair, the day's ONE global count) with ONLY the amount segments masked. The count and
 * the date stay legible, because they are not amounts — masking reaches the numbers D-S4-3-5 names and
 * nothing else. Pure, so the same-source rule is asserted without a composition.
 */
internal fun higCalendarCellDescription(
    day: P806CalendarDayView,
    masked: Boolean,
): String {
    val amounts =
        if (day.currencies.isEmpty()) {
            "无币种收支"
        } else {
            day.currencies.joinToString("；") { row -> higMaskedAmount(p806CalendarCurrencyText(row), masked) }
        }
    return "${day.date}，$amounts；共 ${day.transactionCount} 笔"
}

/**
 * The §9.22 calendar grid: the Monday-first weekday header over whole weeks of [HigCalendarCellPresentation].
 *
 * Each cell keeps the §13 touch floor (44dp, `tokens.sizes.touchLowerBound`) and grows with the system
 * font scale instead of compressing at 1.3×; a null cell is a leading/trailing blank of the month and
 * paints nothing. [onOpenDay] is the existing day entry (a date with a payload opens the shared detail);
 * a null callback or a payload-less date renders its cell without a click rather than as a dead target.
 */
@Composable
internal fun HigCalendarGrid(
    weeks: List<List<HigCalendarCellPresentation?>>,
    weekdayLabels: List<String>,
    modifier: Modifier = Modifier,
    onOpenDay: ((P806CalendarDayView) -> Unit)? = null,
) {
    val tokens = LocalUiTokens.current
    Column(modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(tokens.spacing.s4)) {
            weekdayLabels.forEach { label ->
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.weight(1f).padding(vertical = tokens.spacing.s4),
                )
            }
        }
        weeks.forEach { week ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(tokens.spacing.s4)) {
                week.forEach { cell ->
                    Box(Modifier.weight(1f)) {
                        if (cell != null) {
                            HigCalendarDayCell(cell = cell, onOpenDay = onOpenDay)
                        } else {
                            Box(Modifier.heightIn(min = tokens.sizes.touchLowerBound).fillMaxWidth())
                        }
                    }
                }
            }
        }
    }
}

/** One §9.22 cell: the date (`footnote`), the masked amount lines (`caption1`), the count line. */
@Composable
private fun HigCalendarDayCell(
    cell: HigCalendarCellPresentation,
    onOpenDay: ((P806CalendarDayView) -> Unit)?,
) {
    val tokens = LocalUiTokens.current
    val shape = RoundedCornerShape(HIG_CALENDAR_CELL_RADIUS)
    val day = cell.day
    val openDay = onOpenDay
    val clickModifier =
        if (day != null && openDay != null) {
            Modifier.clickable { openDay(day) }
        } else {
            Modifier
        }
    val fill = higCalendarCellFill(tokens, cell.level)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = tokens.sizes.touchLowerBound)
                .clip(shape)
                .then(if (fill == null) Modifier else Modifier.background(fill))
                .then(clickModifier)
                .semantics { contentDescription = cell.description }
                .padding(HIG_CALENDAR_CELL_PADDING),
    ) {
        Text(
            text = cell.date.dayOfMonth.toString(),
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onBackground,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
        )
        cell.compactAmountText?.let { amount ->
            Text(
                text = amount,
                style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = HIG_CALENDAR_TABULAR_FIGURES),
                color = MiuixTheme.colorScheme.onBackground,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        cell.countText?.let { count ->
            Text(
                text = count,
                style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** The §9.22 grid's seven weekday heads, Monday first (the ISO order the month grid uses). */
internal val HIG_CALENDAR_WEEKDAY_LABELS: List<String> = listOf("一", "二", "三", "四", "五", "六", "日")
