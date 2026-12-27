package com.unifiedledger.ui.shell

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** Browse horizon beyond the current/ledger year so the ruler can cross a year boundary. */
internal const val DARK_DATE_RULER_FUTURE_YEAR_SPAN: Int = 1

internal fun darkDateYearMonth(date: LocalDate): YearMonth = YearMonth(date.year, date.month)

internal fun darkLastDayOfMonth(month: YearMonth): LocalDate = month.firstDay.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY)

/** Pure date stepping; kotlinx-datetime handles leap years and year boundaries. */
internal fun darkStepDate(
    date: LocalDate,
    days: Int,
): LocalDate = if (days == 0) date else date.plus(days, DateTimeUnit.DAY)

internal fun darkStepDateBounded(
    date: LocalDate,
    days: Int,
    bounds: ClosedRange<LocalDate>?,
): LocalDate {
    val target = darkStepDate(date, days)
    return if (bounds == null) target else target.coerceIn(bounds.start, bounds.endInclusive)
}

internal fun darkReturnToToday(
    today: LocalDate,
    bounds: ClosedRange<LocalDate>?,
): LocalDate = if (bounds == null) today else today.coerceIn(bounds.start, bounds.endInclusive)

/**
 * Browsable date-ruler bounds: from the earliest selectable ledger month (or today's month) up
 * to the end of the next calendar year after the current one, always including today. This lets
 * a month-end drag cross into the new year while keeping the range bounded.
 */
internal fun darkDateRulerBounds(
    selectableMonths: List<YearMonth>,
    today: LocalDate,
    currentMonth: YearMonth,
    futureYearSpan: Int = DARK_DATE_RULER_FUTURE_YEAR_SPAN,
): ClosedRange<LocalDate> {
    val todayMonth = darkDateYearMonth(today)
    val current = maxOf(currentMonth, todayMonth)
    val earliest = selectableMonths.minOrNull()?.let { month -> if (month < current) month else current } ?: current
    val latestSelectable = selectableMonths.maxOrNull()?.let { month -> if (month > current) month else current } ?: current
    val start = minOf(earliest.firstDay, today)
    val anchorYear = maxOf(current.year, latestSelectable.year, today.year)
    val horizon = darkLastDayOfMonth(YearMonth(anchorYear + futureYearSpan, 12))
    val end = maxOf(horizon, darkLastDayOfMonth(latestSelectable), today)
    return start..end
}

/** Ruler anchor: today when the ledger month is the current month, otherwise the month's first day. */
internal fun darkDateRulerAnchor(
    month: YearMonth,
    today: LocalDate,
): LocalDate = if (darkDateYearMonth(today) == month) today else month.firstDay

internal sealed interface DarkDateRulerNavigation {
    val date: LocalDate
    val sequence: Long

    /** Committed today: return to the current month in the ledger and locate today. */
    data class LocateToday(
        override val date: LocalDate,
        override val sequence: Long,
    ) : DarkDateRulerNavigation

    /** Committed any other date: open the Calendar tab with that date selected. */
    data class OpenCalendar(
        override val date: LocalDate,
        override val sequence: Long,
    ) : DarkDateRulerNavigation
}

/**
 * Independent date-ruler state. [previewDate] moves freely with drags/snaps, [committedDate]
 * changes only on an explicit tap/confirm, and [ledgerMonth] never changes until navigation lands.
 * [pendingNavigation] is a one-shot event consumed exactly once by the UI.
 */
internal data class DarkDateRulerState(
    val ledgerMonth: YearMonth,
    val today: LocalDate,
    val bounds: ClosedRange<LocalDate>,
    val previewDate: LocalDate,
    val committedDate: LocalDate,
    val pendingNavigation: DarkDateRulerNavigation? = null,
    val nextNavigationSequence: Long = 1L,
) {
    val previewIsToday: Boolean get() = previewDate == today

    fun previewTo(date: LocalDate): DarkDateRulerState {
        val clamped = date.coerceIn(bounds.start, bounds.endInclusive)
        return if (clamped == previewDate) this else copy(previewDate = clamped)
    }

    fun previewByDays(days: Int): DarkDateRulerState = previewTo(darkStepDateBounded(previewDate, days, bounds))

    /** Drag snapping is computed from the drag-start date so preview never compounds offsets. */
    fun dragToFrom(
        startDate: LocalDate,
        dayShift: Int,
    ): DarkDateRulerState = previewTo(darkStepDateBounded(startDate, dayShift, bounds))

    /** Cancelled gesture/external interruption: revert preview and drop any pending action. */
    fun cancelDrag(): DarkDateRulerState =
        if (previewDate == committedDate && pendingNavigation == null) {
            this
        } else {
            copy(previewDate = committedDate, pendingNavigation = null)
        }

    fun accessibilityPreviousDay(): DarkDateRulerState = previewByDays(-1)

    fun accessibilityNextDay(): DarkDateRulerState = previewByDays(1)

    fun accessibilityConfirm(): DarkDateRulerState = commit(previewDate)

    fun tapPreview(): DarkDateRulerState = commit(previewDate)

    /** Explicit commit: emits exactly one pending navigation while none is outstanding. */
    fun commit(date: LocalDate): DarkDateRulerState {
        if (pendingNavigation != null) return this
        val anchored = date.coerceIn(bounds.start, bounds.endInclusive)
        val sequence = nextNavigationSequence
        val navigation =
            if (anchored == today) {
                DarkDateRulerNavigation.LocateToday(anchored, sequence)
            } else {
                DarkDateRulerNavigation.OpenCalendar(anchored, sequence)
            }
        return copy(
            previewDate = anchored,
            committedDate = anchored,
            pendingNavigation = navigation,
            nextNavigationSequence = sequence + 1L,
        )
    }

    fun returnToToday(): DarkDateRulerState = commit(today)

    /** Clears the consumed pending event so recomposition can never re-navigate. */
    fun consumeNavigation(sequence: Long): DarkDateRulerState = if (pendingNavigation?.sequence == sequence) copy(pendingNavigation = null) else this

    fun clearPendingNavigation(): DarkDateRulerState =
        if (pendingNavigation == null) {
            this
        } else {
            copy(pendingNavigation = null, committedDate = committedDate, previewDate = previewDate)
        }

    /**
     * Keeps the ruler in sync with the loaded ledger month. A different month re-anchors the
     * preview/committed dates and drops pending actions; the same month keeps a live preview.
     */
    fun syncLedgerMonth(
        month: YearMonth,
        today: LocalDate,
        bounds: ClosedRange<LocalDate>,
    ): DarkDateRulerState {
        if (month == ledgerMonth) {
            val preview = previewDate.coerceIn(bounds.start, bounds.endInclusive)
            val committed = committedDate.coerceIn(bounds.start, bounds.endInclusive)
            return if (
                preview == previewDate && committed == committedDate && today == this.today && bounds == this.bounds
            ) {
                this
            } else {
                copy(today = today, bounds = bounds, previewDate = preview, committedDate = committed)
            }
        }
        val anchor = darkDateRulerAnchor(month, today).coerceIn(bounds.start, bounds.endInclusive)
        return DarkDateRulerState(
            ledgerMonth = month,
            today = today,
            bounds = bounds,
            previewDate = anchor,
            committedDate = anchor,
            nextNavigationSequence = nextNavigationSequence,
        )
    }
}

internal fun darkInitialDateRulerState(
    ledgerMonth: YearMonth,
    today: LocalDate,
    selectableMonths: List<YearMonth>,
    currentMonth: YearMonth,
): DarkDateRulerState {
    val bounds = darkDateRulerBounds(selectableMonths, today, currentMonth)
    val anchor = darkDateRulerAnchor(ledgerMonth, today).coerceIn(bounds.start, bounds.endInclusive)
    return DarkDateRulerState(
        ledgerMonth = ledgerMonth,
        today = today,
        bounds = bounds,
        previewDate = anchor,
        committedDate = anchor,
    )
}

/** Horizontal drag distance in pixels to a whole-day center snap (drag left advances). */
internal fun darkDateRulerDragDayShift(
    totalDxPx: Float,
    dayWidthPx: Float,
): Int {
    if (dayWidthPx <= 0f) return 0
    val raw = -totalDxPx / dayWidthPx
    return kotlin.math.floor(raw + 0.5f).toInt()
}

/** Visible column count of the date ruler: the center day plus three days on each side. */
internal const val DARK_DATE_RULER_VISIBLE_COLUMN_COUNT: Int = DARK_DATE_RULER_VISIBLE_OFFSETS * 2 + 1

/** Measured width of one date column: the ruler divides its own measured width across 7 columns. */
internal fun darkDateRulerDayWidthPx(rulerWidthPx: Float): Float {
    if (!rulerWidthPx.isFinite() || rulerWidthPx <= 0f) return 0f
    return rulerWidthPx / DARK_DATE_RULER_VISIBLE_COLUMN_COUNT
}

/**
 * Column offset (-3..3) under a tap at [positionXPx]. The hit test uses the ruler's measured
 * width, never a hardcoded column size; taps outside the measured bounds return null.
 */
internal fun darkDateRulerTappedOffset(
    positionXPx: Float,
    rulerWidthPx: Float,
): Int? {
    val dayWidthPx = darkDateRulerDayWidthPx(rulerWidthPx)
    if (dayWidthPx <= 0f || !positionXPx.isFinite() || positionXPx < 0f || positionXPx >= rulerWidthPx) return null
    val columnIndex = kotlin.math.floor(positionXPx / dayWidthPx).toInt()
    val column = columnIndex.coerceIn(0, DARK_DATE_RULER_VISIBLE_COLUMN_COUNT - 1)
    return column - DARK_DATE_RULER_VISIBLE_OFFSETS
}

/**
 * Exact date under a tap on one of the 7 visible ruler columns, or null when the tapped column
 * falls outside the ruler bounds. Tapping tomorrow while centered on today therefore commits
 * tomorrow rather than the center preview.
 */
internal fun darkDateRulerTapTarget(
    state: DarkDateRulerState,
    positionXPx: Float,
    rulerWidthPx: Float,
): LocalDate? {
    val offset = darkDateRulerTappedOffset(positionXPx, rulerWidthPx) ?: return null
    val date = darkStepDate(state.previewDate, offset)
    return date.takeIf { it >= state.bounds.start && it <= state.bounds.endInclusive }
}

/** What releasing the date-ruler pointer should do with the current preview. */
internal enum class DarkDateRulerReleaseOutcome {
    COMMIT_PREVIEW,
    CANCEL_DRAG,
    FINISH_DRAG,
}

/**
 * Pure release rule: a stationary tap commits only when nobody consumed the up event; a consumed
 * release during a horizontal drag means the gesture was intercepted, so the preview is reverted.
 */
internal fun darkDateRulerReleaseOutcome(
    axis: DarkSwipeAxis?,
    consumed: Boolean,
): DarkDateRulerReleaseOutcome =
    when {
        consumed && axis == DarkSwipeAxis.Horizontal -> DarkDateRulerReleaseOutcome.CANCEL_DRAG
        axis == null && !consumed -> DarkDateRulerReleaseOutcome.COMMIT_PREVIEW
        else -> DarkDateRulerReleaseOutcome.FINISH_DRAG
    }

internal fun darkEncodeDateAnchor(date: LocalDate?): String? = date?.toString()

internal fun darkDecodeDateAnchor(encoded: String?): LocalDate? {
    val text = encoded?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return runCatching { LocalDate.parse(text) }.getOrNull()
}
