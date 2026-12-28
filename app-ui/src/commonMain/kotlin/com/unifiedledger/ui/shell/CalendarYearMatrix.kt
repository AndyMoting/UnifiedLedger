package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.P806CalendarDayView
import com.unifiedledger.application.P806_MAX_YEAR_DAYS
import com.unifiedledger.application.YearPresence
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth

internal const val CALENDAR_YEAR_MATRIX_TITLE: String = "年度有账日"
internal const val CALENDAR_YEAR_MATRIX_SUBTITLE: String = "同色同大小仅区分有账与无账（含纯转账），不表示金额高低。"
internal const val CALENDAR_YEAR_MATRIX_LOADING: String = "正在读取年度有账日…"
internal const val CALENDAR_YEAR_MATRIX_FAILED: String = "年度有账日读取失败，请重试"
internal const val CALENDAR_YEAR_MATRIX_EMPTY: String = "该年暂无有账日"
internal const val CALENDAR_YEAR_MATRIX_CLOSE: String = "返回月历"
internal const val CALENDAR_YEAR_ENTRY_PREFIX: String = "年度有账日点阵"
internal const val CALENDAR_YEAR_ONLY_TRANSFERS_TEXT: String = "该日有账户变动 · 查看流水"
internal const val CALENDAR_YEAR_VIEW_FLOW_ACTION: String = "查看流水"
internal const val CALENDAR_YEAR_DOT_SIZE_DP: Float = 7f
internal const val CALENDAR_YEAR_MIN_YEAR: Int = 1
internal const val CALENDAR_YEAR_MAX_YEAR: Int = 9998

/** One day dot: only presence is stored, never an amount or count, so size/colour stay binary. */
internal data class CalendarYearDayCell(
    val date: LocalDate,
    val active: Boolean,
)

/** One month group of the annual dot matrix: all civil days of that month, active or not. */
internal data class CalendarYearMonthGrid(
    val month: Int,
    val days: List<CalendarYearDayCell>,
)

/** Binary dot presentation: size is fixed and only presence selects the active colour role. */
internal data class CalendarYearDotAppearance(
    val sizeDp: Float,
    val active: Boolean,
)

internal fun calendarYearDotAppearance(cell: CalendarYearDayCell): CalendarYearDotAppearance = CalendarYearDotAppearance(sizeDp = CALENDAR_YEAR_DOT_SIZE_DP, active = cell.active)

internal sealed interface CalendarYearReadState {
    data class Loading(
        val year: Int,
    ) : CalendarYearReadState

    data class Ready(
        val presence: YearPresence,
    ) : CalendarYearReadState

    data class Failed(
        val year: Int,
        val message: String,
    ) : CalendarYearReadState
}

/**
 * B10-T16 (B10-16-03): groups one year's presence by the 12 civil months. Leap years produce 366
 * cells (Feb 29 included); common years 365. Every date of the year appears exactly once.
 */
internal fun calendarYearMonthGrids(
    year: Int,
    activeDates: Set<LocalDate>,
): List<CalendarYearMonthGrid> {
    if (year !in CALENDAR_YEAR_MIN_YEAR..CALENDAR_YEAR_MAX_YEAR) return emptyList()
    return (1..12).map { month ->
        val yearMonth =
            try {
                YearMonth(year, month)
            } catch (invalid: Exception) {
                return emptyList()
            }
        val days =
            (1..yearMonth.numberOfDays).map { dayOfMonth ->
                val date = LocalDate(year, month, dayOfMonth)
                CalendarYearDayCell(date = date, active = activeDates.contains(date))
            }
        CalendarYearMonthGrid(month = month, days = days)
    }
}

internal fun calendarYearTotalDays(year: Int): Int = calendarYearMonthGrids(year, emptySet()).sumOf { grid -> grid.days.size }

internal fun calendarYearPrevious(year: Int): Int = (year - 1).coerceAtLeast(CALENDAR_YEAR_MIN_YEAR)

internal fun calendarYearNext(year: Int): Int = (year + 1).coerceAtMost(CALENDAR_YEAR_MAX_YEAR)

/** Month (1..12) represented by the top item of the annual matrix list. */
internal fun calendarYearMonthForFirstVisibleItem(firstVisibleItemIndex: Int): Int = (firstVisibleItemIndex + 1).coerceIn(1, 12)

internal fun calendarYearCellActiveAt(
    year: Int,
    activeDates: Set<LocalDate>,
    date: LocalDate,
): Boolean = date.year == year && activeDates.contains(date)

/** Monday-first week rows padded with null cells, identical geometry to the month calendar. */
internal fun calendarYearWeekRows(days: List<CalendarYearDayCell>): List<List<CalendarYearDayCell?>> {
    if (days.isEmpty()) return emptyList()
    val leading =
        days
            .first()
            .date.dayOfWeek.ordinal
    val cellCount = ((leading + days.size + 6) / 7) * 7
    return (0 until cellCount).chunked(7).map { week ->
        week.map { index ->
            val offset = index - leading
            if (offset in days.indices) days[offset] else null
        }
    }
}

internal fun calendarYearMonthAccessibilityText(
    year: Int,
    month: Int,
    activeCount: Int,
    privacyHidden: Boolean,
): String =
    if (privacyHidden) {
        "${year}年${month}月，有账日点阵（金额已隐藏）"
    } else {
        "${year}年${month}月，有账 $activeCount 天"
    }

internal fun calendarYearDayAccessibilityText(cell: CalendarYearDayCell): String = "${cell.date.year}年${cell.date.monthNumber}月${cell.date.dayOfMonth}日，${if (cell.active) "有账" else "无账"}"

/**
 * B10-T16: whether the selected day is a KNOWN active day with ZERO ordinary income/expense
 * contributions (a pure transfer / account-movement day). The calendar day view keeps only the
 * ordinary contribution count, so the year-presence read is the binary authority that turns
 * "0 ordinary contributions + known active" into the dedicated transfer-day message instead of
 * misreporting principal as spending or showing a blank day.
 */
internal fun calendarDayIsTransferOnly(
    day: P806CalendarDayView?,
    presence: YearPresence?,
    date: LocalDate,
): Boolean =
    day != null &&
        day.date == date &&
        day.transactionCount == 0 &&
        presence != null &&
        presence.year == date.year &&
        presence.dates.contains(date)

/**
 * B10-T16: one in-memory cache of bounded year reads. It deduplicates concurrent/complete reads,
 * discards late responses from superseded requests, clears on a data-version write, and keeps a
 * typed Failed state separate from a genuine Ready(empty) year.
 */
internal class CalendarYearPresenceController(
    private val gateway: CalendarReadGateway?,
) {
    private val states = mutableStateMapOf<Int, CalendarYearReadState>()
    private val requestTokens = mutableMapOf<Int, Long>()
    private var sequence = 0L
    private var observedDataVersion: Int? = null

    /**
     * Bumped whenever a cancelled [load] evicts its own Loading entry. A selected-day effect that
     * deduplicated against an in-flight matrix-owned load keys on this version so dismissing the
     * matrix mid-load immediately restarts the still-needed read instead of staying stranded.
     */
    var cancellationVersion: Int by mutableStateOf(0)
        private set

    fun stateFor(year: Int): CalendarYearReadState? = states[year]

    fun onDataVersionChanged(dataVersion: Int) {
        val observed = observedDataVersion
        if (observed == null) {
            observedDataVersion = dataVersion
            return
        }
        if (observed == dataVersion) return
        observedDataVersion = dataVersion
        clear()
    }

    fun clear() {
        sequence += 1L
        requestTokens.clear()
        states.clear()
    }

    suspend fun load(
        year: Int,
        force: Boolean = false,
    ) {
        val existing = states[year]
        if (!force && (existing is CalendarYearReadState.Ready || existing is CalendarYearReadState.Loading)) return
        if (!force && existing is CalendarYearReadState.Failed) return
        val token = ++sequence
        requestTokens[year] = token
        states[year] = CalendarYearReadState.Loading(year)
        val currentGateway = gateway
        try {
            val outcome =
                if (currentGateway == null) {
                    CalendarReadResult.Failed(CalendarReadFailure.UNAVAILABLE)
                } else {
                    try {
                        currentGateway.loadYearPresence(year)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        CalendarReadResult.Failed(CalendarReadFailure.READ_FAILED)
                    }
                }
            if (requestTokens[year] != token) return
            states[year] =
                when (outcome) {
                    is CalendarReadResult.Ready -> {
                        val presence = outcome.value
                        val valid =
                            presence.year == year &&
                                presence.dates.size <= P806_MAX_YEAR_DAYS &&
                                presence.dates.all { date -> date.year == year }
                        if (valid) {
                            CalendarYearReadState.Ready(presence)
                        } else {
                            CalendarYearReadState.Failed(year, calendarReadFailureMessage(CalendarReadFailure.INVALID_PAYLOAD))
                        }
                    }
                    is CalendarReadResult.Failed -> CalendarYearReadState.Failed(year, calendarReadFailureMessage(outcome.failure))
                }
        } catch (cancelled: CancellationException) {
            // A cancelled load must release its own Loading tombstone so a later re-open can read
            // the year again, while a newer request that already owns the token stays untouched.
            if (requestTokens[year] == token && states[year] is CalendarYearReadState.Loading) {
                requestTokens.remove(year)
                states.remove(year)
                cancellationVersion += 1
            }
            throw cancelled
        }
    }
}

@Composable
internal fun CalendarYearMatrixOverlay(
    year: Int,
    state: CalendarYearReadState,
    privacyHidden: Boolean,
    reducedMotion: Boolean,
    onSelectYear: (Int) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bg.copy(alpha = 0.98f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = 12.dp,
                        bottom = LocalDockClearance.current,
                    ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = CALENDAR_YEAR_MATRIX_TITLE,
                    color = colors.ink,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier =
                        Modifier
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClick = onDismiss)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = CALENDAR_YEAR_MATRIX_CLOSE,
                        color = colors.accentText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            DarkInsightsPeriodStepper(
                label = "${year}年",
                previousLabel = "上一年",
                nextLabel = "下一年",
                enabled = true,
                onPrevious = { onSelectYear(calendarYearPrevious(year)) },
                onNext = { onSelectYear(calendarYearNext(year)) },
            )
            Text(
                text = CALENDAR_YEAR_MATRIX_SUBTITLE,
                color = colors.muted,
                fontSize = 12.sp,
            )
            when (state) {
                is CalendarYearReadState.Loading -> {
                    DarkInsightsMessageCard(CALENDAR_YEAR_MATRIX_LOADING)
                }
                is CalendarYearReadState.Failed -> {
                    DarkInsightsFailedCard(
                        message = state.message.ifBlank { CALENDAR_YEAR_MATRIX_FAILED },
                        onRetry = onRetry,
                    )
                }
                is CalendarYearReadState.Ready -> {
                    val presence = state.presence
                    val monthGrids =
                        remember(year, presence.dates) {
                            calendarYearMonthGrids(year = year, activeDates = presence.dates)
                        }
                    if (presence.dates.isEmpty()) {
                        Text(
                            text = CALENDAR_YEAR_MATRIX_EMPTY,
                            color = colors.muted,
                            fontSize = 12.sp,
                        )
                    }
                    var focusedMonth by rememberSaveable(year) { mutableStateOf(1) }
                    val listState = rememberLazyListState()
                    val scope = rememberCoroutineScope()
                    var programmaticScrollTarget by remember(year) { mutableStateOf<Int?>(null) }
                    LaunchedEffect(year, listState) {
                        programmaticScrollTarget = 1
                        focusedMonth = 1
                        listState.requestScrollToItem(0)
                        if (programmaticScrollTarget == 1) programmaticScrollTarget = null
                    }
                    LaunchedEffect(year, listState) {
                        snapshotFlow { listState.firstVisibleItemIndex }
                            .collect { index ->
                                if (programmaticScrollTarget == null) {
                                    val visibleMonth = calendarYearMonthForFirstVisibleItem(index)
                                    if (focusedMonth != visibleMonth) focusedMonth = visibleMonth
                                }
                            }
                    }
                    val scrollToMonth: (Int) -> Unit = { month ->
                        val clamped = month.coerceIn(1, 12)
                        focusedMonth = clamped
                        programmaticScrollTarget = clamped
                        scope.launch {
                            var cancelled = false
                            try {
                                if (reducedMotion) {
                                    listState.scrollToItem(clamped - 1)
                                } else {
                                    listState.animateScrollToItem(clamped - 1)
                                }
                            } catch (cancellation: CancellationException) {
                                cancelled = true
                                if (programmaticScrollTarget == clamped) {
                                    programmaticScrollTarget = null
                                    // An interrupted (e.g. user-dragged) programmatic scroll leaves the
                                    // viewport wherever the gesture put it: read the actual top month
                                    // instead of keeping the unreached requested target.
                                    focusedMonth = calendarYearMonthForFirstVisibleItem(listState.firstVisibleItemIndex)
                                }
                                throw cancellation
                            } finally {
                                if (!cancelled && programmaticScrollTarget == clamped) {
                                    programmaticScrollTarget = null
                                    focusedMonth = clamped
                                }
                            }
                        }
                    }
                    DarkInsightsPeriodStepper(
                        label = "${year}年${focusedMonth}月",
                        previousLabel = "上一月",
                        nextLabel = "下一月",
                        enabled = true,
                        onPrevious = { scrollToMonth(focusedMonth - 1) },
                        onNext = { scrollToMonth(focusedMonth + 1) },
                    )
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 12.dp),
                    ) {
                        items(
                            items = monthGrids,
                            key = { grid -> "$year-${grid.month}" },
                        ) { grid ->
                            CalendarYearMonthSection(
                                year = year,
                                grid = grid,
                                privacyHidden = privacyHidden,
                                onSelectDate = onSelectDate,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarYearMonthSection(
    year: Int,
    grid: CalendarYearMonthGrid,
    privacyHidden: Boolean,
    onSelectDate: (LocalDate) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val weeks = remember(grid) { calendarYearWeekRows(grid.days) }
    val activeCount = grid.days.count { cell -> cell.active }
    val monthDescription = calendarYearMonthAccessibilityText(year, grid.month, activeCount, privacyHidden)
    QuietTonalCard(
        modifier = Modifier.fillMaxWidth().semantics { heading() },
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = "${year}年${grid.month}月",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { contentDescription = monthDescription },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            calendarWeekdayLabels.forEach { label ->
                Text(
                    text = label,
                    color = colors.muted,
                    fontSize = 10.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).clearAndSetSemantics {},
                )
            }
        }
        weeks.forEach { week ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                week.forEach { cell ->
                    if (cell == null) {
                        Spacer(Modifier.weight(1f).heightIn(min = 36.dp))
                    } else {
                        CalendarYearDayDotCell(
                            cell = cell,
                            onClick = { onSelectDate(cell.date) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarYearDayDotCell(
    cell: CalendarYearDayCell,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    // Binary presence only: every active dot is the same size and same colour; no amount or
    // count ever enters this composable, so magnitude cannot leak through dot geometry or hue.
    val appearance = calendarYearDotAppearance(cell)
    val dotColor = if (appearance.active) colors.accentText else colors.faint.copy(alpha = 0.36f)
    val description = calendarYearDayAccessibilityText(cell)
    Column(
        modifier =
            modifier
                .heightIn(min = 38.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable(
                    role = Role.Button,
                    onClickLabel = "定位到${cell.date.monthNumber}月${cell.date.dayOfMonth}日",
                    onClick = onClick,
                ).semantics(mergeDescendants = true) { contentDescription = description }
                .border(
                    width = 0.dp,
                    color = Color.Transparent,
                    shape = RoundedCornerShape(8.dp),
                ).padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(appearance.sizeDp.dp)
                    .clip(CircleShape)
                    .background(dotColor)
                    .clearAndSetSemantics {},
        )
        Text(
            text = cell.date.dayOfMonth.toString(),
            color = if (cell.active) colors.ink2 else colors.muted,
            fontSize = 10.sp,
            maxLines = 1,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** Dedicated notice for a known account-movement (e.g. pure-transfer) day. */
@Composable
internal fun CalendarTransferOnlyDayCard(
    onViewFlow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    DarkInsightsCard(modifier = modifier) {
        Text(
            text = CALENDAR_YEAR_ONLY_TRANSFERS_TEXT,
            color = colors.ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "普通收支为 0，但该日存在有效账户流水；转账本金不计入消费。",
            color = colors.muted,
            style = DarkLedgerTheme.textStyles.bodySmall,
        )
        QuietSurfaceButton(
            text = CALENDAR_YEAR_VIEW_FLOW_ACTION,
            onClick = onViewFlow,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
