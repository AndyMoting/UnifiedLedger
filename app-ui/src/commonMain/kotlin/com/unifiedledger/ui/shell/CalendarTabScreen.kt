package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.application.P806CalendarDayView
import com.unifiedledger.application.P806CalendarView
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiChipGroup
import ui.feice.mochi.basic.MochiSurface
import kotlin.time.Clock

/** The single authoritative header title for the Calendar tab (large header and compact chrome). */
internal const val QUIET_CALENDAR_HEADER_TITLE: String = "收支日历"

@Composable
internal fun CalendarTabScreen(
    calendarGateway: CalendarReadGateway?,
    dataVersion: Int,
    ledgerGenerationKey: Int,
    modifier: Modifier = Modifier,
    onOpenTransaction: (TransactionId) -> Unit = {},
    onOpenLedgerMonth: (YearMonth) -> Unit = {},
    privacyHidden: Boolean = LocalAmountMask.current,
    onHeaderStateChange: ((title: String, progress: Float) -> Unit)? = null,
) {
    val colors = DarkLedgerTheme.colors
    val preset = LocalUiStylePreset.current
    val listState = rememberLazyListState()
    val collapseProgress =
        remember(listState) {
            derivedStateOf {
                quietHeaderCollapseProgress(
                    listState.firstVisibleItemIndex,
                    listState.firstVisibleItemScrollOffset,
                )
            }
        }
    LaunchedEffect(listState, onHeaderStateChange) {
        val report = onHeaderStateChange ?: return@LaunchedEffect
        report(QUIET_CALENDAR_HEADER_TITLE, collapseProgress.value)
        snapshotFlow { collapseProgress.value }.collect { progress ->
            report(QUIET_CALENDAR_HEADER_TITLE, progress)
        }
    }
    val fallbackMonth = remember { MonthlyBuckets.currentMonth(LedgerClock { Clock.System.now() }) }
    val savedStateScope = calendarSavedStateScope(calendarGateway?.ledgerId, ledgerGenerationKey)
    var restoredYear by rememberSaveable(savedStateScope) { mutableStateOf(fallbackMonth.year) }
    var restoredMonthNumber by rememberSaveable(savedStateScope) { mutableStateOf(fallbackMonth.month.ordinal + 1) }
    var restoredSelectedDate by rememberSaveable { mutableStateOf<String?>(null) }
    var restoredModeName by rememberSaveable(savedStateScope) { mutableStateOf(CalendarDisplayMode.EXPENSE.name) }
    var restoredCurrencyCode by rememberSaveable { mutableStateOf<String?>(null) }
    var restoredScrollIndex by rememberSaveable { mutableStateOf(0) }
    var restoredScrollOffset by rememberSaveable { mutableStateOf(0) }
    var restoredScope by rememberSaveable { mutableStateOf<String?>(null) }
    val restoredSelection =
        calendarRestoredSelection(
            savedScopeKey = restoredScope,
            currentScopeKey = savedStateScope,
            selectedDate = restoredSelectedDate,
            currencyCode = restoredCurrencyCode,
            scrollIndex = restoredScrollIndex,
            scrollOffset = restoredScrollOffset,
        )
    val initialMonth =
        runCatching { YearMonth(restoredYear, restoredMonthNumber) }.getOrElse { fallbackMonth }
    val initialSelectedDate =
        restoredSelection.selectedDate?.let { encoded -> runCatching { LocalDate.parse(encoded) }.getOrNull() }
    val initialMode =
        CalendarDisplayMode.entries.firstOrNull { mode -> mode.name == restoredModeName }
            ?: CalendarDisplayMode.EXPENSE
    val controller =
        remember(calendarGateway, calendarGateway?.ledgerId, ledgerGenerationKey) {
            CalendarController(
                gateway = calendarGateway,
                initialRecoveryGeneration = ledgerGenerationKey.toLong(),
                initialMonth = initialMonth,
                initialSelectedDate = initialSelectedDate,
                initialMode = initialMode,
                initialCurrencyCode = restoredSelection.currencyCode,
            )
        }
    LaunchedEffect(savedStateScope) {
        if (restoredScope != savedStateScope) {
            restoredScope = savedStateScope
            restoredSelectedDate = null
            restoredCurrencyCode = null
            restoredScrollIndex = 0
            restoredScrollOffset = 0
            listState.scrollToItem(0, 0)
        }
    }
    LaunchedEffect(controller, controller.month) {
        restoredYear = controller.month.year
        restoredMonthNumber = controller.month.month.ordinal + 1
    }
    LaunchedEffect(controller, controller.selectedDate) {
        restoredSelectedDate = controller.selectedDate?.toString()
    }
    LaunchedEffect(controller, controller.mode) {
        restoredModeName = controller.mode.name
    }
    LaunchedEffect(controller, controller.currency) {
        val persistedCode = calendarPersistedCurrencyCode(controller.currency, restoredCurrencyCode)
        if (persistedCode != restoredCurrencyCode) restoredCurrencyCode = persistedCode
    }
    var observedDataVersion by remember(controller) { mutableStateOf(dataVersion) }
    LaunchedEffect(controller, dataVersion) {
        if (dataVersion != observedDataVersion) {
            observedDataVersion = dataVersion
            controller.invalidateAfterWrite()
            listState.scrollToItem(0)
        }
    }
    var pendingScrollRestore by remember(controller) { mutableStateOf(true) }
    LaunchedEffect(listState, controller) {
        snapshotFlow {
            val settled =
                controller.monthResult is CalendarMonthResult.Ready &&
                    (
                        controller.selectedDate == null ||
                            (
                                controller.dayPage !is CalendarDayPage.Loading &&
                                    controller.dayPage !is CalendarDayPage.LoadingMore
                            )
                    )
            settled to (listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset)
        }.collect { (settled, position) ->
            if (!settled) return@collect
            if (pendingScrollRestore) {
                pendingScrollRestore = false
                val anchorIndex = restoredSelection.scrollIndex
                val anchorOffset = restoredSelection.scrollOffset
                if (anchorIndex > 0 || anchorOffset > 0) {
                    listState.scrollToItem(anchorIndex, anchorOffset)
                }
                return@collect
            }
            restoredScrollIndex = position.first
            restoredScrollOffset = position.second
        }
    }
    LaunchedEffect(controller, controller.month, controller.monthReloadKey) {
        controller.loadMonth()
    }
    LaunchedEffect(controller, controller.monthResult, controller.selectedDate, controller.dayReloadKey) {
        if (controller.selectedDate != null && controller.monthResult is CalendarMonthResult.Ready) {
            controller.loadSelectedDay()
        }
    }
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .then(
                    if (!isIosLiquidGlassEnabled(preset)) {
                        Modifier.background(colors.bg)
                    } else {
                        Modifier
                    },
                ),
    ) {
        LazyColumn(
            modifier =
                Modifier
                    .fillMaxSize()
                    .quietScrollEdge(
                        enabled = true,
                        alpha = { collapseProgress.value },
                    ),
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = LocalDockClearance.current),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "calendar-title") {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 38.dp)
                            .padding(start = QUIET_HEADER_TITLE_SIDE_PADDING),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    QuietCollapsingHeaderTitle(
                        text = QUIET_CALENDAR_HEADER_TITLE,
                        progress = { collapseProgress.value },
                        modifier = Modifier.weight(1f),
                    )
                    PrivacyMaskToggleButton()
                }
            }
            item(key = "calendar-month-stepper") {
                DarkInsightsPeriodStepper(
                    label = calendarMonthTitle(controller.month),
                    previousLabel = "上一月",
                    nextLabel = "下一月",
                    enabled = true,
                    onPrevious = { controller.stepMonth(-1) },
                    onNext = { controller.stepMonth(1) },
                )
            }
            when (val monthResult = controller.monthResult) {
                CalendarMonthResult.Loading ->
                    item(key = "calendar-loading") {
                        DarkInsightsMessageCard(text = "正在读取日历…")
                    }
                is CalendarMonthResult.Failed ->
                    item(key = "calendar-failed") {
                        DarkInsightsFailedCard(
                            message = monthResult.message,
                            onRetry = controller::retryMonth,
                        )
                    }
                is CalendarMonthResult.Ready -> {
                    val view = monthResult.view
                    item(key = "calendar-month-summary") {
                        CalendarMonthSummaryCard(
                            view = view,
                            controller = controller,
                            privacyHidden = privacyHidden,
                        )
                    }
                    if (view.axis.isNotEmpty()) {
                        item(key = "calendar-currency") {
                            CalendarCurrencyCard(
                                axis = view.axis,
                                selected = controller.currency,
                                onSelect = controller::selectCurrency,
                            )
                        }
                    }
                    item(key = "calendar-grid") {
                        CalendarGridCard(
                            view = view,
                            controller = controller,
                            privacyHidden = privacyHidden,
                        )
                    }
                    val selectedDate = controller.selectedDate
                    if (selectedDate != null) {
                        val selectedDay = view.days.firstOrNull { day -> day.date == selectedDate }
                        item(key = "calendar-selected-summary") {
                            CalendarSelectedDaySummary(
                                date = selectedDate,
                                day = selectedDay,
                                currency = controller.currency,
                                privacyHidden = privacyHidden,
                            )
                        }
                        when (val page = controller.dayPage) {
                            CalendarDayPage.Loading ->
                                item(key = "calendar-day-loading") {
                                    DarkInsightsMessageCard(text = "正在读取当日明细…")
                                }
                            CalendarDayPage.Empty ->
                                item(key = "calendar-day-empty") {
                                    CalendarDayEmptyCard(
                                        onOpenLedgerMonth = {
                                            onOpenLedgerMonth(YearMonth(selectedDate.year, selectedDate.monthNumber))
                                        },
                                    )
                                }
                            is CalendarDayPage.Rows -> {
                                item(key = "calendar-day-count") {
                                    CalendarDayCountText(totalCount = page.totalCount)
                                }
                                items(items = page.rows, key = { row -> row.transactionId.value }) { row ->
                                    CalendarEntryRow(
                                        item = row,
                                        privacyHidden = privacyHidden,
                                        onClick = { onOpenTransaction(row.transactionId) },
                                    )
                                }
                                item(key = "calendar-day-footer") {
                                    if (page.cursor != null) {
                                        QuietSurfaceButton(
                                            text = "加载更多",
                                            onClick = { controller.requestMoreSelectedDay() },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    } else {
                                        Text(
                                            text = "已显示全部",
                                            color = colors.muted,
                                            fontSize = 12.sp,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                            is CalendarDayPage.LoadingMore -> {
                                item(key = "calendar-day-count") {
                                    CalendarDayCountText(totalCount = page.totalCount)
                                }
                                items(items = page.rows, key = { row -> row.transactionId.value }) { row ->
                                    CalendarEntryRow(
                                        item = row,
                                        privacyHidden = privacyHidden,
                                        onClick = { onOpenTransaction(row.transactionId) },
                                    )
                                }
                                item(key = "calendar-day-loading-more") {
                                    Text(
                                        text = "正在加载更多…",
                                        color = colors.muted,
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                            is CalendarDayPage.Failed -> {
                                if (page.rows.isNotEmpty()) {
                                    item(key = "calendar-day-count") {
                                        CalendarDayCountText(totalCount = page.totalCount)
                                    }
                                    items(items = page.rows, key = { row -> row.transactionId.value }) { row ->
                                        CalendarEntryRow(
                                            item = row,
                                            privacyHidden = privacyHidden,
                                            onClick = { onOpenTransaction(row.transactionId) },
                                        )
                                    }
                                }
                                item(key = "calendar-day-failed") {
                                    DarkInsightsFailedCard(
                                        message = page.message,
                                        onRetry = controller::retrySelectedDay,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarMonthSummaryCard(
    view: P806CalendarView,
    controller: CalendarController,
    privacyHidden: Boolean,
) {
    val colors = DarkLedgerTheme.colors
    val currency = controller.currency
    val totals = calendarMonthAmounts(view, currency)
    val netText =
        if (currency != null && totals != null) {
            calendarSummaryAmountText(totals.netExpenseMinorUnits, currency, privacyHidden)
        } else {
            CALENDAR_AMOUNT_ABSENCE_TEXT
        }
    val incomeText =
        if (currency != null && totals != null) {
            calendarSummaryAmountText(totals.ordinaryIncomeMinorUnits, currency, privacyHidden)
        } else {
            CALENDAR_AMOUNT_ABSENCE_TEXT
        }
    DarkInsightsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CalendarSummaryCell(
                label = CalendarDisplayMode.EXPENSE.label,
                amountText = netText,
                selected = controller.mode == CalendarDisplayMode.EXPENSE,
                onClick = { controller.selectMode(CalendarDisplayMode.EXPENSE) },
                modifier = Modifier.weight(1f),
            )
            CalendarSummaryCell(
                label = CalendarDisplayMode.INCOME.label,
                amountText = incomeText,
                selected = controller.mode == CalendarDisplayMode.INCOME,
                onClick = { controller.selectMode(CalendarDisplayMode.INCOME) },
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            text = "点选金额切换日历格显示口径。",
            color = colors.muted,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun CalendarSummaryCell(
    label: String,
    amountText: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier =
            modifier
                .clip(shape)
                .background(if (selected) colors.surface3 else colors.surface2)
                .border(
                    width = if (selected) 1.dp else 0.dp,
                    color = if (selected) colors.accentText else Color.Transparent,
                    shape = shape,
                ).clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            color = colors.muted,
            fontSize = 12.sp,
        )
        Text(
            text = amountText,
            color = if (selected) colors.accentText else colors.ink,
            style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CalendarCurrencyCard(
    axis: List<CurrencyUnit>,
    selected: CurrencyUnit?,
    onSelect: (CurrencyUnit) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    DarkInsightsCard {
        if (axis.size > 1) {
            Text(
                text = "显示币种",
                color = colors.muted,
                fontSize = 12.sp,
            )
            MochiChipGroup(wrap = true) {
                axis.forEach { option ->
                    MochiChip(
                        label = option.code,
                        selected = option == selected,
                        onClick = { onSelect(option) },
                    )
                }
            }
        }
        Text(
            text = CALENDAR_CURRENCY_NOTE,
            color = colors.muted,
            style = DarkLedgerTheme.textStyles.bodySmall,
        )
    }
}

@Composable
private fun CalendarGridCard(
    view: P806CalendarView,
    controller: CalendarController,
    privacyHidden: Boolean,
) {
    val colors = DarkLedgerTheme.colors
    val weeks = remember(view.month) { calendarGridWeeks(view.month) }
    val daysByDate = remember(view.days) { view.days.associateBy { day -> day.date } }
    DarkInsightsCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            calendarWeekdayLabels.forEach { label ->
                Text(
                    text = label,
                    color = colors.muted,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        weeks.forEach { week ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                week.forEach { date ->
                    val day = date?.let { current -> daysByDate[current] }
                    if (date == null || day == null) {
                        Spacer(Modifier.weight(1f).height(62.dp))
                    } else {
                        CalendarDayCell(
                            day = day,
                            currency = controller.currency,
                            mode = controller.mode,
                            selected = controller.selectedDate == date,
                            privacyHidden = privacyHidden,
                            onClick = { controller.selectDate(date) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    day: P806CalendarDayView,
    currency: CurrencyUnit?,
    mode: CalendarDisplayMode,
    selected: Boolean,
    privacyHidden: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(10.dp)
    val amountText = calendarCellPrimaryText(day, currency, mode, privacyHidden)
    val incomeDot = calendarDayShowsIncomeDot(day, currency, mode, privacyHidden)
    val description =
        calendarDayCellAccessibilityText(
            date = day.date,
            amountText = amountText,
            hasIncomeDot = incomeDot,
            selected = selected,
            privacyHidden = privacyHidden,
        )
    Column(
        modifier =
            modifier
                .heightIn(min = 62.dp)
                .clip(shape)
                .background(if (selected) colors.surface3 else colors.surface2)
                .border(
                    width = if (selected) 2.dp else 0.dp,
                    color = if (selected) colors.accentText else Color.Transparent,
                    shape = shape,
                ).clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = description }
                .padding(horizontal = 3.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = day.date.dayOfMonth.toString(),
            color = if (selected) colors.accentText else colors.ink2,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.clearAndSetSemantics {},
        )
        Text(
            text = amountText,
            color = colors.ink2,
            style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.clearAndSetSemantics {},
        )
        if (incomeDot) {
            Box(
                modifier = Modifier.size(4.dp).clip(CircleShape).background(colors.accentText),
            )
        } else {
            Spacer(Modifier.size(4.dp))
        }
    }
}

@Composable
private fun CalendarSelectedDaySummary(
    date: LocalDate,
    day: P806CalendarDayView?,
    currency: CurrencyUnit?,
    privacyHidden: Boolean,
) {
    val colors = DarkLedgerTheme.colors
    val summary = if (day != null) calendarDaySummaryText(day, currency, privacyHidden) else CALENDAR_AMOUNT_ABSENCE_TEXT
    DarkInsightsCard {
        Text(
            text = calendarDayTitle(date),
            color = colors.ink,
            style = DarkLedgerTheme.textStyles.titleMedium,
        )
        Text(
            text = summary,
            color = colors.ink2,
            style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun CalendarDayEmptyCard(
    onOpenLedgerMonth: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    DarkInsightsCard {
        Text(
            text = CALENDAR_DAY_EMPTY_TEXT,
            color = colors.ink2,
            fontSize = 14.sp,
        )
        Text(
            text = "将打开该月账本；账本列出全部流水。",
            color = colors.muted,
            style = DarkLedgerTheme.textStyles.bodySmall,
        )
        QuietSurfaceButton(
            text = CALENDAR_DAY_EMPTY_ACTION,
            onClick = onOpenLedgerMonth,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun CalendarDayCountText(totalCount: Int) {
    val colors = DarkLedgerTheme.colors
    Text(
        text = "共 $totalCount 笔",
        color = colors.muted,
        fontSize = 12.sp,
    )
}

@Composable
private fun CalendarEntryRow(
    item: DarkLedgerEntryItem,
    privacyHidden: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val style = DarkLedgerTheme.style
    val shape = RoundedCornerShape(style.cardCornerRadius)
    val description = calendarEntryAccessibilityText(item, privacyHidden)
    val subtitle = darkEntrySubtitleLine(item)
    MochiSurface(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .then(
                    if (style.cardBorderWidth > 0.dp) {
                        Modifier.border(style.cardBorderWidth, colors.line2, shape)
                    } else {
                        Modifier
                    },
                ).clickable(role = Role.Button, onClick = onClick)
                .semantics(mergeDescendants = true) { contentDescription = description },
        shape = shape,
        color = colors.surface,
        contentColor = colors.ink,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = item.title,
                        color = colors.ink,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (privacyHidden) Modifier.clearAndSetSemantics {} else Modifier,
                    )
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            color = colors.muted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = if (privacyHidden) Modifier.clearAndSetSemantics {} else Modifier,
                        )
                    }
                }
                Spacer(Modifier.size(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    val absence = calendarEntryAmountAbsenceText(item)
                    if (absence != null) {
                        Text(
                            text = absence,
                            color = colors.faint,
                            fontSize = 12.sp,
                            modifier = if (privacyHidden) Modifier.clearAndSetSemantics {} else Modifier,
                        )
                    } else {
                        item.amountLines.forEach { line ->
                            val color =
                                if (privacyHidden) {
                                    colors.ink2
                                } else {
                                    when {
                                        line.minorUnits > 0L -> colors.green
                                        line.minorUnits < 0L -> colors.red
                                        else -> colors.ink
                                    }
                                }
                            Text(
                                text = calendarEntryAmountText(line, privacyHidden),
                                style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
                                textAlign = TextAlign.End,
                                color = color,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                modifier = if (privacyHidden) Modifier.clearAndSetSemantics {} else Modifier,
                            )
                        }
                    }
                }
            }
        }
    }
}
