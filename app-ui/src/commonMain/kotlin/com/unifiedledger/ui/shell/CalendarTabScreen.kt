package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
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
import com.unifiedledger.application.P806CalendarDayView
import com.unifiedledger.application.P806CalendarView
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.LocalFeedbackPolicy
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiChipGroup
import ui.feice.mochi.basic.MochiSurface

/** The single authoritative header title for the Calendar tab (large header and compact chrome). */
internal const val QUIET_CALENDAR_HEADER_TITLE: String = "收支日历"

@Composable
internal fun CalendarTabScreen(
    calendarState: CalendarScreenState,
    dataVersion: Int,
    ledgerActiveMonth: YearMonth? = null,
    modifier: Modifier = Modifier,
    onOpenTransaction: (TransactionId) -> Unit = {},
    onOpenLedgerMonth: (YearMonth) -> Unit = {},
    onOpenLedgerDay: (LocalDate) -> Unit = {},
    requestedDate: LocalDate? = null,
    onRequestedDateConsumed: () -> Unit = {},
    privacyHidden: Boolean = LocalAmountMask.current,
    onHeaderStateChange: ((title: String, progress: Float) -> Unit)? = null,
    calendarGateway: CalendarReadGateway? = null,
    onCalendarNestedBackHandlerChanged: ((() -> Boolean)?) -> Unit = {},
    ambientForeground: Boolean = true,
    ambientCovered: Boolean = false,
    appResumeNonce: Int = 0,
    clockChangeNonce: Int = 0,
    ambientClockOverride: CalendarAmbientClock? = null,
    onOverlayOpenChanged: (Boolean) -> Unit = {},
) {
    val colors = DarkLedgerTheme.colors
    val preset = LocalUiStylePreset.current
    val preferences = LocalAppearancePreferences.current
    val ambientMode = preferences.ambientMode()
    val reducedMotion = LocalFeedbackPolicy.current.reducedMotionActive
    val controller = calendarState.controller
    val scope = rememberCoroutineScope()
    val ambientMotion = remember { CalendarAmbientMotion() }
    val ambientClock = remember(ambientClockOverride) { ambientClockOverride ?: CalendarAmbientClock() }
    var showYearMatrix by rememberSaveable { mutableStateOf(false) }
    val initialMatrixYear = controller.month.year
    var yearMatrixYear by rememberSaveable { mutableStateOf(initialMatrixYear) }
    var yearMatrixSeedScope by rememberSaveable { mutableStateOf(calendarState.savedStateScope) }
    var yearMatrixSeedYear by rememberSaveable { mutableStateOf(initialMatrixYear) }
    var yearMatrixRetryKey by rememberSaveable { mutableStateOf(0) }
    var showAmbientAppearance by rememberSaveable { mutableStateOf(false) }
    val yearPresenceController = remember(calendarGateway, calendarState.savedStateScope) { CalendarYearPresenceController(calendarGateway) }
    LaunchedEffect(yearPresenceController, dataVersion) {
        yearPresenceController.onDataVersionChanged(dataVersion)
    }
    LaunchedEffect(calendarState.savedStateScope, controller.month.year) {
        val scopeKey = calendarState.savedStateScope
        val activeYear = controller.month.year
        if (yearMatrixSeedScope != scopeKey || yearMatrixSeedYear != activeYear) {
            yearMatrixSeedScope = scopeKey
            yearMatrixSeedYear = activeYear
            yearMatrixYear = activeYear
        }
    }
    val ambientEffectsActive =
        calendarAmbientEffectsRunning(
            mode = ambientMode,
            calendarVisible = true,
            appForeground = ambientForeground,
            coveredByModal = ambientCovered || showYearMatrix || showAmbientAppearance,
            reducedMotion = reducedMotion,
        )
    val ambientScene = ambientClock.scene(mode = ambientMode, active = ambientEffectsActive)
    LaunchedEffect(ambientMode, ambientEffectsActive, appResumeNonce, clockChangeNonce, ambientClock.boundaryTick) {
        ambientClock.refresh()
        if (!ambientEffectsActive) return@LaunchedEffect
        if (!calendarAmbientShouldScheduleNextBoundary(ambientMode, ambientEffectsActive)) return@LaunchedEffect
        delay(calendarAmbientNextBoundaryMillis(ambientClock.now, ambientClock.timeZone))
        ambientClock.advanceBoundary()
    }
    LaunchedEffect(ambientEffectsActive) {
        if (!ambientEffectsActive) ambientMotion.clearRipple()
    }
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
    LaunchedEffect(controller, ledgerActiveMonth) {
        calendarState.seedMonthFromLedger(ledgerActiveMonth)
    }
    var pendingScrollRestore by remember(controller, calendarState.savedStateScope) { mutableStateOf(true) }
    val yearMatrixVisible = showYearMatrix
    LaunchedEffect(yearPresenceController, yearMatrixVisible, yearMatrixYear, dataVersion, yearMatrixRetryKey) {
        if (yearMatrixVisible) {
            yearPresenceController.load(year = yearMatrixYear, force = yearMatrixRetryKey > 0)
        }
    }
    val selectedDateForPresence = controller.selectedDate
    val selectedDayViewForPresence =
        (controller.monthResult as? CalendarMonthResult.Ready)?.view?.days?.firstOrNull { day -> day.date == selectedDateForPresence }
    val selectedDayPresenceYear =
        selectedDateForPresence?.takeIf { selectedDayViewForPresence?.transactionCount == 0 }?.year
    // cancellationVersion restarts this read when a dismissed matrix evicts its cancelled Loading entry.
    LaunchedEffect(selectedDayPresenceYear, dataVersion, yearPresenceController, yearPresenceController.cancellationVersion) {
        val year = selectedDayPresenceYear ?: return@LaunchedEffect
        yearPresenceController.load(year = year)
    }
    val overlayOpen = showYearMatrix || showAmbientAppearance
    LaunchedEffect(overlayOpen) {
        onOverlayOpenChanged(overlayOpen)
    }
    DisposableEffect(Unit) {
        onDispose { onOverlayOpenChanged(false) }
    }
    val latestOnCalendarBackHandler = rememberUpdatedState(onCalendarNestedBackHandlerChanged)
    val latestDismissOverlay =
        rememberUpdatedState(
            {
                if (showYearMatrix) {
                    showYearMatrix = false
                    true
                } else if (showAmbientAppearance) {
                    showAmbientAppearance = false
                    true
                } else {
                    false
                }
            },
        )
    DisposableEffect(overlayOpen) {
        val handler: (() -> Boolean)? =
            if (overlayOpen) {
                { latestDismissOverlay.value() }
            } else {
                null
            }
        latestOnCalendarBackHandler.value(handler)
        onDispose { latestOnCalendarBackHandler.value(null) }
    }
    LaunchedEffect(controller, calendarState, requestedDate) {
        val target = requestedDate ?: return@LaunchedEffect
        // An explicit requested-date navigation owns the viewport: never restore the prior deep
        // scroll anchor once the requested month/day finishes loading.
        showYearMatrix = false
        showAmbientAppearance = false
        pendingScrollRestore = false
        calendarApplyRequestedDate(controller, calendarState, target)
        listState.scrollToItem(0, 0)
        onRequestedDateConsumed()
    }
    LaunchedEffect(controller, dataVersion) {
        if (calendarState.observeDataVersion(dataVersion)) {
            listState.scrollToItem(0, 0)
        }
    }
    LaunchedEffect(listState, controller, calendarState, dataVersion) {
        snapshotFlow {
            val monthReady = controller.monthResult is CalendarMonthResult.Ready
            val daySettled =
                controller.selectedDate == null ||
                    (
                        controller.dayPage !is CalendarDayPage.Loading &&
                            controller.dayPage !is CalendarDayPage.LoadingMore
                    )
            val expectedItemCount = calendarContentItemCount(controller)
            val totalItemsCount = listState.layoutInfo.totalItemsCount
            // Require the measured layout to match the settled content model so a stale or
            // transient loading layout can never consume or discard the saved anchor.
            val settled = monthReady && daySettled && expectedItemCount > 0 && totalItemsCount == expectedItemCount
            Triple(settled, listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset, totalItemsCount)
        }.collect { (settled, position, totalItemsCount) ->
            if (!settled) return@collect
            if (pendingScrollRestore) {
                pendingScrollRestore = false
                val anchor =
                    calendarRestorableScrollAnchor(
                        anchor = calendarState.scrollAnchor,
                        currentDataVersion = dataVersion,
                        loadedItemCount = totalItemsCount,
                        settled = settled,
                    )
                if (anchor == null) {
                    calendarState.clearScrollAnchor()
                    if (position.first != 0 || position.second != 0) listState.scrollToItem(0, 0)
                } else if (anchor.index > 0 || anchor.offset > 0) {
                    listState.scrollToItem(anchor.index, anchor.offset)
                }
                return@collect
            }
            calendarState.recordScrollAnchor(position.first, position.second, dataVersion)
        }
    }
    LaunchedEffect(controller, controller.month, controller.monthReloadKey, dataVersion) {
        if (calendarState.shouldReloadMonth(controller.month, dataVersion)) {
            controller.loadMonth()
            if (controller.monthResult is CalendarMonthResult.Ready) {
                calendarState.recordLoadedVersion(dataVersion)
            }
        }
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
                    if (ambientEffectsActive) {
                        Modifier.calendarAmbientTapObserver(
                            active = true,
                            onCompletedTap = { center -> ambientMotion.startRipple(center) },
                        )
                    } else {
                        Modifier
                    },
                ).then(
                    if (!isIosLiquidGlassEnabled(preset)) {
                        Modifier.background(colors.bg)
                    } else {
                        Modifier
                    },
                ),
    ) {
        CalendarAmbientBackdrop(
            active = ambientEffectsActive,
            scene = ambientScene,
            motion = ambientMotion,
            modifier = Modifier.matchParentSize(),
        )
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
                    Box(
                        modifier =
                            Modifier
                                .heightIn(min = 38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .semantics {
                                    contentDescription = "日历外观与氛围，当前：${ambientMode.label}"
                                }.clickable(role = Role.Button) { showAmbientAppearance = true }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = CALENDAR_AMBIENT_APPEARANCE_ENTRY_TEXT,
                                color = colors.accentText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = ambientMode.label,
                                color = colors.muted,
                                fontSize = 9.sp,
                                maxLines = 1,
                            )
                        }
                    }
                    PrivacyMaskToggleButton()
                }
            }
            item(key = "calendar-month-stepper") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DarkInsightsPeriodStepper(
                        label = calendarMonthTitle(controller.month),
                        previousLabel = "上一月",
                        nextLabel = "下一月",
                        enabled = true,
                        onPrevious = {
                            calendarState.pinMonth()
                            controller.stepMonth(-1)
                        },
                        onNext = {
                            calendarState.pinMonth()
                            controller.stepMonth(1)
                        },
                    )
                    QuietSurfaceButton(
                        text = "${controller.month.year} 年 · ${CALENDAR_YEAR_ENTRY_PREFIX}",
                        onClick = {
                            yearMatrixRetryKey = 0
                            showYearMatrix = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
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
                            onBeforeSelectDate = calendarState::pinMonth,
                        )
                    }
                    val selectedDate = controller.selectedDate
                    if (selectedDate != null) {
                        val selectedDay = view.days.firstOrNull { day -> day.date == selectedDate }
                        val selectedYearState = yearPresenceController.stateFor(selectedDate.year)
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
                                    CalendarSelectedDayEmptyCard(
                                        selectedDate = selectedDate,
                                        selectedDay = selectedDay,
                                        selectedYearState = selectedYearState,
                                        onOpenLedgerMonth = onOpenLedgerMonth,
                                        onOpenLedgerDay = onOpenLedgerDay,
                                        onRetryYear = { year ->
                                            scope.launch {
                                                yearPresenceController.load(year, force = true)
                                            }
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
        if (showAmbientAppearance) {
            CalendarAmbientAppearanceOverlay(
                mode = ambientMode,
                now = ambientClock.now,
                timeZone = ambientClock.timeZone,
                onSelect = { selected -> preferences.setAmbientMode(selected) },
                onDismiss = { showAmbientAppearance = false },
            )
        }
        if (showYearMatrix) {
            val matrixState =
                yearPresenceController.stateFor(yearMatrixYear)
                    ?: CalendarYearReadState.Loading(yearMatrixYear)
            CalendarYearMatrixOverlay(
                year = yearMatrixYear,
                state = matrixState,
                privacyHidden = privacyHidden,
                reducedMotion = reducedMotion,
                onSelectYear = { next ->
                    yearMatrixYear = next
                    yearMatrixRetryKey = 0
                },
                onSelectDate = { date ->
                    yearMatrixYear = date.year
                    showYearMatrix = false
                    pendingScrollRestore = false
                    calendarApplyRequestedDate(controller, calendarState, date)
                    scope.launch { listState.scrollToItem(0, 0) }
                },
                onRetry = { yearMatrixRetryKey += 1 },
                onDismiss = { showYearMatrix = false },
            )
        }
    }
}

@Composable
private fun CalendarSelectedDayEmptyCard(
    selectedDate: LocalDate,
    selectedDay: P806CalendarDayView?,
    selectedYearState: CalendarYearReadState?,
    onOpenLedgerMonth: (YearMonth) -> Unit,
    onOpenLedgerDay: (LocalDate) -> Unit,
    onRetryYear: (Int) -> Unit,
) {
    val selectedPresence = (selectedYearState as? CalendarYearReadState.Ready)?.presence
    val hasNoOrdinaryContribution = selectedDay != null && selectedDay.transactionCount == 0
    val transferOnly =
        calendarDayIsTransferOnly(
            day = selectedDay,
            presence = selectedPresence,
            date = selectedDate,
        )
    when {
        transferOnly -> CalendarTransferOnlyDayCard(onViewFlow = { onOpenLedgerDay(selectedDate) })
        hasNoOrdinaryContribution && (selectedYearState == null || selectedYearState is CalendarYearReadState.Loading) ->
            DarkInsightsMessageCard(text = "正在确认该日是否有账户变动…")
        hasNoOrdinaryContribution && selectedYearState is CalendarYearReadState.Failed ->
            DarkInsightsFailedCard(
                message = selectedYearState.message,
                onRetry = { onRetryYear(selectedDate.year) },
            )
        else ->
            CalendarDayEmptyCard(
                onOpenLedgerMonth = {
                    onOpenLedgerMonth(YearMonth(selectedDate.year, selectedDate.monthNumber))
                },
            )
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
    val totalsResult = calendarMonthAmounts(view, currency)
    val netText =
        when (totalsResult) {
            is CalendarMonthAmountsResult.Ready ->
                calendarSummaryAmountText(totalsResult.amounts.netExpenseMinorUnits, currency!!, privacyHidden)
            CalendarMonthAmountsResult.Unavailable -> CALENDAR_AMOUNT_ABSENCE_TEXT
            CalendarMonthAmountsResult.Overflow -> CALENDAR_AMOUNT_OVERFLOW_TEXT
        }
    val incomeText =
        when (totalsResult) {
            is CalendarMonthAmountsResult.Ready ->
                calendarSummaryAmountText(totalsResult.amounts.ordinaryIncomeMinorUnits, currency!!, privacyHidden)
            CalendarMonthAmountsResult.Unavailable -> CALENDAR_AMOUNT_ABSENCE_TEXT
            CalendarMonthAmountsResult.Overflow -> CALENDAR_AMOUNT_OVERFLOW_TEXT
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
        if (totalsResult is CalendarMonthAmountsResult.Overflow) {
            Text(
                text = CALENDAR_MONTH_OVERFLOW_TEXT,
                color = colors.signal,
                fontSize = 12.sp,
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
    val labels = remember(axis) { calendarCurrencyOptionLabels(axis) }
    DarkInsightsCard {
        if (axis.size > 1) {
            Text(
                text = "显示币种",
                color = colors.muted,
                fontSize = 12.sp,
            )
            MochiChipGroup(wrap = true) {
                axis.forEachIndexed { index, option ->
                    MochiChip(
                        label = labels.getOrElse(index) { option.code },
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
    onBeforeSelectDate: () -> Unit = {},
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
                        Spacer(Modifier.weight(1f).height(74.dp))
                    } else {
                        CalendarDayCell(
                            day = day,
                            currency = controller.currency,
                            mode = controller.mode,
                            selected = controller.selectedDate == date,
                            privacyHidden = privacyHidden,
                            onClick = {
                                onBeforeSelectDate()
                                controller.selectDate(date)
                            },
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
    val density = LocalDensity.current
    val amountText = calendarCellPrimaryText(day, currency, mode, privacyHidden)
    val incomeDot = calendarDayShowsIncomeDot(day, currency, mode, privacyHidden)
    val description =
        calendarDayCellAccessibilityText(
            date = day.date,
            amountText = amountText,
            hasIncomeDot = incomeDot,
            selected = selected,
            privacyHidden = privacyHidden,
            transactionCount = day.transactionCount,
        )
    Column(
        modifier =
            modifier
                .heightIn(min = 74.dp)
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
        val dateText = day.date.dayOfMonth.toString()
        BoxWithConstraints(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val dateFontSizeSp =
                calendarCellDateFontSizeSp(
                    dateText = dateText,
                    availableWidthDp = maxWidth.value,
                    fontScale = density.fontScale,
                )
            Text(
                text = dateText,
                color = if (selected) colors.accentText else colors.ink2,
                fontSize = dateFontSizeSp.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
        BoxWithConstraints(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            when (
                val display =
                    calendarCellAmountDisplay(
                        amountText = amountText,
                        transactionCount = day.transactionCount,
                        availableWidthDp = maxWidth.value,
                        fontScale = density.fontScale,
                    )
            ) {
                is CalendarCellAmountDisplay.FullAmount ->
                    Text(
                        text = display.text,
                        color = colors.ink2,
                        style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
                        fontSize = CALENDAR_CELL_AMOUNT_FONT_SIZE_SP.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                is CalendarCellAmountDisplay.CompactText ->
                    Text(
                        text = display.text,
                        color = colors.muted,
                        style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
                        fontSize = CALENDAR_CELL_AMOUNT_FONT_SIZE_SP.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                is CalendarCellAmountDisplay.PresenceMarker ->
                    Box(
                        modifier =
                            Modifier
                                .size(4.dp)
                                .clip(CircleShape)
                                .background(if (display.hasTransactions) colors.ink2 else colors.faint)
                                .clearAndSetSemantics {},
                    )
            }
        }
        if (day.transactionCount > 0) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                val label =
                    calendarCellTransactionCountLabel(
                        transactionCount = day.transactionCount,
                        availableWidthDp = maxWidth.value,
                        fontScale = density.fontScale,
                    )
                if (label != null) {
                    Text(
                        text = label,
                        color = colors.muted,
                        fontSize = CALENDAR_CELL_TRANSACTION_COUNT_FONT_SIZE_SP.sp,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }
        }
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
    val title = calendarEntryTitleText(item, privacyHidden)
    val subtitle = calendarEntrySubtitleText(item, privacyHidden)
    val statistics = calendarEntryStatisticsText(item, privacyHidden)
    val hasContributions = item.contributionLines.isNotEmpty()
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
                        text = title,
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
                        )
                    }
                    if (statistics != null) {
                        Text(
                            text = statistics,
                            color = colors.muted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.size(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    if (hasContributions) {
                        item.contributionLines.forEach { line ->
                            Text(
                                text = calendarEntryContributionText(line, privacyHidden),
                                style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
                                textAlign = TextAlign.End,
                                color =
                                    if (privacyHidden) {
                                        colors.ink2
                                    } else {
                                        calendarEntryLineAmountColor(colors, item, line)
                                    },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = if (privacyHidden) Modifier.clearAndSetSemantics {} else Modifier,
                            )
                        }
                    } else if (!privacyHidden) {
                        val contributionAbsence = item.contributionAbsenceText
                        if (contributionAbsence != null) {
                            Text(
                                text = contributionAbsence,
                                color = colors.faint,
                                fontSize = 12.sp,
                            )
                        } else {
                            Text(
                                text = CALENDAR_NO_ORDINARY_CONTRIBUTION_TEXT,
                                color = colors.muted,
                                fontSize = 11.sp,
                            )
                        }
                    }
                    if (item.amountLines.isNotEmpty()) {
                        item.amountLines.forEach { line ->
                            Text(
                                text = calendarEntryAmountText(line, privacyHidden),
                                style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
                                textAlign = TextAlign.End,
                                color =
                                    if (privacyHidden) {
                                        colors.ink2
                                    } else {
                                        calendarEntryLineAmountColor(colors, item, line)
                                    },
                                fontSize = if (hasContributions) 12.sp else 14.sp,
                                fontWeight = if (hasContributions) FontWeight.Normal else FontWeight.Medium,
                                modifier = if (privacyHidden) Modifier.clearAndSetSemantics {} else Modifier,
                            )
                        }
                    } else if (!hasContributions && !privacyHidden) {
                        val absence = calendarEntryAmountAbsenceText(item)
                        if (absence != null) {
                            Text(
                                text = absence,
                                color = colors.faint,
                                fontSize = 12.sp,
                                modifier = Modifier.clearAndSetSemantics {},
                            )
                        }
                    }
                }
            }
        }
    }
}
