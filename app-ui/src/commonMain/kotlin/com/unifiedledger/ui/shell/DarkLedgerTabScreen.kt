package com.unifiedledger.ui.shell

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.LocalFeedbackPolicy
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.MonthStepEdges
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerColors
import com.unifiedledger.ui.theme.DarkLedgerTheme
import com.unifiedledger.ui.theme.ledgerAmountColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import ui.feice.mochi.basic.MochiEmptyState
import ui.feice.mochi.basic.MochiSurface

@Composable
internal fun DarkLedgerTabScreen(
    readGateway: DarkLedgerReadGateway?,
    dataVersion: Int,
    onOpenTransaction: (TransactionId) -> Unit,
    modifier: Modifier = Modifier,
    requestedMonth: YearMonth? = null,
    onRequestedMonthChange: (YearMonth) -> Unit = {},
    requestedFocusDate: LocalDate? = null,
    onRequestedFocusDateConsumed: () -> Unit = {},
    onOpenSearch: (() -> Unit)? = null,
    onOpenRecycleBin: (() -> Unit)? = null,
    onSwipeVoid: (TransactionId) -> Unit = {},
    onOpenBudget: (YearMonth) -> Unit = {},
    ledgerId: String = "",
    ledgerGenerationKey: Int = 0,
    onHeaderStateChange: ((title: String, progress: Float) -> Unit)? = null,
    onOpenCalendarDate: (LocalDate) -> Unit = {},
    onOpenQuickEntry: (() -> Unit)? = null,
    onFocusedDayBackHandlerChanged: ((() -> Boolean)?) -> Unit = {},
    appResumeNonce: Int = 0,
    quickEntryActive: Boolean = false,
    entryGateway: DarkEntryGateway? = null,
    onOpenQuickEntryPrefill: ((DarkQuickEntryPrefill) -> Unit)? = null,
    onQuickEntryTemplateCommitted: () -> Unit = {},
    quickEntryActionScope: CoroutineScope? = null,
    quickEntryTemplateController: DarkQuickEntryTemplatesController? = null,
) {
    val colors = DarkLedgerTheme.colors
    val preset = LocalUiStylePreset.current
    var reloadNonce by remember { mutableStateOf(0) }
    var monthData by remember { mutableStateOf<DarkLedgerMonthData?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var loadingMore by remember { mutableStateOf(false) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var loadSequence by remember { mutableStateOf(0L) }
    var loadedDataVersion by remember { mutableStateOf<Int?>(null) }
    var loadedScope by remember { mutableStateOf<DarkLedgerLoadedScope?>(null) }
    var pendingTodayLocate by remember(ledgerGenerationKey) { mutableStateOf<DarkTodayLocateRequest?>(null) }
    var retainedTodayEmptyQuickEntry by remember(ledgerGenerationKey) { mutableStateOf<DarkTodayEmptyQuickEntryTarget?>(null) }
    var todayLocateSequence by remember(ledgerGenerationKey) { mutableStateOf(0L) }
    var liveReportingToday by remember(ledgerGenerationKey) { mutableStateOf<LocalDate?>(null) }
    val scope = rememberCoroutineScope()
    val templateActionScope = quickEntryActionScope ?: scope
    val templateController =
        remember(entryGateway, ledgerGenerationKey, quickEntryTemplateController) {
            quickEntryTemplateController ?: DarkQuickEntryTemplatesController(entryGateway)
        }
    var templateOptions by remember(entryGateway, ledgerGenerationKey) { mutableStateOf<DarkEntryOptions?>(null) }
    LaunchedEffect(entryGateway, dataVersion, ledgerGenerationKey, quickEntryActive) {
        val gw = entryGateway
        if (gw == null || !gw.quickEntryTemplatesAvailable) {
            templateController.clear()
            templateOptions = null
            return@LaunchedEffect
        }
        templateController.refresh()
        templateOptions =
            gw.peekCachedOptions() ?: ((gw.loadOptions() as? DarkEntryOptionsResult.Loaded)?.options)
    }
    val templateStripState =
        if (entryGateway?.quickEntryTemplatesAvailable == true) {
            DarkQuickEntryTemplateStripState(
                controller = templateController,
                options = templateOptions ?: darkQuickEntryRecoveryOptions(),
                onOpenPrefill = { prefill -> onOpenQuickEntryPrefill?.invoke(prefill) },
                onCommitted = onQuickEntryTemplateCommitted,
                actionScope = templateActionScope,
            )
        } else {
            null
        }
    val runtimeGeneration = readGateway?.runtimeGeneration
    val latestDataVersion = rememberUpdatedState(dataVersion)
    val latestLedgerGenerationKey = rememberUpdatedState(ledgerGenerationKey)
    val latestLedgerId = rememberUpdatedState(ledgerId)
    val latestGateway = rememberUpdatedState(readGateway)
    val latestRequestedFocusDate = rememberUpdatedState(requestedFocusDate)
    val latestRequestedMonth = rememberUpdatedState(requestedMonth)
    val latestOnRequestedFocusDateConsumed = rememberUpdatedState(onRequestedFocusDateConsumed)
    val clearPendingFocusedDate: () -> Unit = {
        if (latestRequestedFocusDate.value != null) latestOnRequestedFocusDateConsumed.value()
    }
    LaunchedEffect(loading, loadError, monthData, onHeaderStateChange) {
        if (onHeaderStateChange != null && (loading || loadError != null || monthData == null)) {
            onHeaderStateChange("", 0f)
        }
    }

    LaunchedEffect(readGateway, dataVersion, requestedMonth, reloadNonce, runtimeGeneration, ledgerGenerationKey, ledgerId) {
        val requestSequence = loadSequence + 1L
        loadSequence = requestSequence
        val requestDataVersion = dataVersion
        val gateway = readGateway
        if (gateway == null) {
            loading = false
            monthData = null
            loadedScope = null
            loadedDataVersion = null
            pendingTodayLocate = null
            retainedTodayEmptyQuickEntry =
                darkTodayEmptyQuickEntryTargetAfterMonthLoad(
                    target = retainedTodayEmptyQuickEntry,
                    outcome = null,
                    result = null,
                )
            loadError = DARK_LEDGER_NOT_READY_MESSAGE
            if (darkLedgerShouldClearFocusOnMonthFailure(latestRequestedFocusDate.value, latestRequestedMonth.value)) {
                clearPendingFocusedDate()
            }
            return@LaunchedEffect
        }
        val keepLoadedContent =
            darkLedgerKeepLoadedDuringRefresh(
                loaded = loadedScope,
                ledgerId = ledgerId,
                ledgerGenerationKey = ledgerGenerationKey,
                runtimeGeneration = runtimeGeneration,
                requestedMonth = requestedMonth,
            )
        loading = !keepLoadedContent
        loadError = null
        loadMoreError = null
        loadingMore = false
        val result =
            try {
                gateway.loadLedgerMonth(requestedMonth)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkLedgerMonthResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)
            }
        val resultGeneration = (result as? DarkLedgerMonthResult.Loaded)?.generation
        when (
            val outcome =
                darkLedgerMonthLandingOutcome(
                    requestSequence = requestSequence,
                    currentSequence = loadSequence,
                    resultGeneration = resultGeneration,
                    isCurrentGeneration = gateway::isCurrentGeneration,
                )
        ) {
            DarkLedgerMonthLandingOutcome.Superseded -> {
                // A newer request owns the state; never land this superseded generation's rows,
                // summary or budget on the new graph's UI.
                return@LaunchedEffect
            }
            is DarkLedgerMonthLandingOutcome.Retryable -> {
                // The latest request lost its generation race: discard the stale data but leave a
                // clean retryable error instead of keeping loading true forever.
                loading = false
                monthData = null
                loadedScope = null
                loadedDataVersion = null
                pendingTodayLocate = null
                retainedTodayEmptyQuickEntry =
                    darkTodayEmptyQuickEntryTargetAfterMonthLoad(
                        target = retainedTodayEmptyQuickEntry,
                        outcome = outcome,
                        result = result,
                    )
                loadingMore = false
                loadMoreError = null
                loadError = outcome.message
                if (darkLedgerShouldClearFocusOnMonthFailure(latestRequestedFocusDate.value, latestRequestedMonth.value)) {
                    clearPendingFocusedDate()
                }
                return@LaunchedEffect
            }
            DarkLedgerMonthLandingOutcome.Land -> Unit
        }
        loading = false
        retainedTodayEmptyQuickEntry =
            darkTodayEmptyQuickEntryTargetAfterMonthLoad(
                target = retainedTodayEmptyQuickEntry,
                outcome = DarkLedgerMonthLandingOutcome.Land,
                result = result,
            )
        when (result) {
            is DarkLedgerMonthResult.Loaded -> {
                monthData = result.data
                loadedDataVersion = requestDataVersion
                loadedScope =
                    DarkLedgerLoadedScope(
                        ledgerId = ledgerId,
                        ledgerGenerationKey = ledgerGenerationKey,
                        runtimeGeneration = runtimeGeneration,
                        month = result.data.month,
                    )
                loadingMore = false
                pendingTodayLocate = darkLedgerPendingTodayLocateAfterMonthLoad(pendingTodayLocate, result)
            }
            is DarkLedgerMonthResult.Unavailable -> {
                monthData = null
                loadedScope = null
                loadedDataVersion = null
                pendingTodayLocate = null
                loadingMore = false
                loadError = result.message
                if (darkLedgerShouldClearFocusOnMonthFailure(latestRequestedFocusDate.value, latestRequestedMonth.value)) {
                    clearPendingFocusedDate()
                }
            }
        }
    }

    // B10-T16: navigating from a Calendar active transfer-only day requests both the target month
    // and a one-shot focused day. Switch the month first; LoadedContent consumes the focus only
    // after the fresh target-month snapshot has landed.
    LaunchedEffect(requestedFocusDate, requestedMonth) {
        val targetDate = requestedFocusDate ?: return@LaunchedEffect
        pendingTodayLocate = null
        retainedTodayEmptyQuickEntry = null
        when (val sync = darkLedgerFocusMonthSync(targetDate, requestedMonth)) {
            DarkLedgerFocusMonthSync.None -> Unit
            is DarkLedgerFocusMonthSync.RequestMonth -> onRequestedMonthChange(sync.month)
            DarkLedgerFocusMonthSync.ClearStaleFocus -> latestOnRequestedFocusDateConsumed.value()
        }
    }

    // B06-T08: refresh the live Asia/Shanghai reporting date on app resume and at each local
    // midnight. The effect sleeps until the next Shanghai midnight, never polls in a loop.
    LaunchedEffect(readGateway, runtimeGeneration, ledgerGenerationKey, ledgerId, appResumeNonce) {
        val gateway = readGateway
        if (gateway == null) {
            liveReportingToday = null
            return@LaunchedEffect
        }
        while (true) {
            val now = gateway.reportingNow()
            if (now == null) {
                liveReportingToday = null
                break
            }
            liveReportingToday = MonthlyBuckets.localDate(now)
            delay(darkLedgerMillisUntilNextReportingDay(now))
        }
    }

    val onLoadMore: () -> Unit = {
        val gateway = readGateway
        val current = monthData
        val cursor = current?.nextCursor
        if (gateway != null && current != null && cursor != null && !loadingMore) {
            loadingMore = true
            loadMoreError = null
            val token =
                DarkLedgerPageRequestToken(
                    loadSequence = loadSequence,
                    dataVersion = latestDataVersion.value,
                    ledgerGenerationKey = latestLedgerGenerationKey.value,
                    ledgerId = latestLedgerId.value,
                    month = current.month,
                    cursor = cursor,
                    runtimeGeneration = gateway.runtimeGeneration,
                )
            scope.launch {
                val result =
                    try {
                        gateway.loadNextLedgerPage(current.month, cursor)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        DarkLedgerPageResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)
                    }
                val activeGateway = latestGateway.value
                if (activeGateway !== gateway) return@launch
                val latest = monthData
                val landing =
                    DarkLedgerPageLandingState(
                        loadSequence = loadSequence,
                        dataVersion = latestDataVersion.value,
                        ledgerGenerationKey = latestLedgerGenerationKey.value,
                        ledgerId = latestLedgerId.value,
                        month = latest?.month,
                        nextCursor = latest?.nextCursor,
                        runtimeGeneration = activeGateway.runtimeGeneration,
                        runtimeGenerationCurrent = activeGateway.isCurrentGeneration(token.runtimeGeneration),
                    )
                when (darkLedgerPageAppendDecision(token, landing)) {
                    is DarkLedgerPageAppendDecision.Reject -> Unit
                    DarkLedgerPageAppendDecision.Apply -> {
                        loadingMore = false
                        if (latest == null) return@launch
                        when (result) {
                            is DarkLedgerPageResult.Loaded -> {
                                val merged = darkMergeLedgerFlowItems(latest.items, result.items)
                                monthData =
                                    latest.copy(
                                        dayGroups = darkGroupEntryItemsByDay(merged),
                                        nextCursor = result.nextCursor,
                                    )
                            }
                            is DarkLedgerPageResult.Unavailable -> {
                                loadMoreError = result.message
                            }
                        }
                    }
                }
            }
        }
    }

    val onTodayLocate: () -> Unit = {
        val current = monthData
        if (current != null) {
            clearPendingFocusedDate()
            val intent = darkLedgerTodayLocateIntent(clockToday = readGateway?.currentReportingDate(), data = current)
            liveReportingToday = intent.targetDate
            todayLocateSequence += 1L
            pendingTodayLocate = DarkTodayLocateRequest(targetDate = intent.targetDate, sequence = todayLocateSequence)
            when {
                intent.monthSwitchRequired -> onRequestedMonthChange(intent.targetMonth)
                intent.refreshRequired -> reloadNonce += 1
            }
        }
    }
    val onManualMonthRequest: (YearMonth) -> Unit = { targetMonth ->
        pendingTodayLocate = null
        retainedTodayEmptyQuickEntry = null
        clearPendingFocusedDate()
        onRequestedMonthChange(targetMonth)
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
        when {
            loading -> DarkLedgerLoadingState()
            loadError != null -> {
                DarkLedgerErrorState(
                    message = loadError.orEmpty(),
                    onRetry = { reloadNonce += 1 },
                )
            }
            monthData == null -> {
                DarkLedgerErrorState(
                    message = DARK_LEDGER_READ_FAILED_MESSAGE,
                    onRetry = { reloadNonce += 1 },
                )
            }
            else -> {
                val data = monthData
                if (data != null) {
                    DarkLedgerLoadedContent(
                        data = data,
                        liveReportingToday = liveReportingToday,
                        snapshotFresh = loadedDataVersion == dataVersion,
                        quickEntryActive = quickEntryActive,
                        templateStripState = templateStripState,
                        ledgerId = ledgerId,
                        ledgerGenerationKey = ledgerGenerationKey,
                        dataVersion = dataVersion,
                        readGateway = readGateway,
                        loadSequence = loadSequence,
                        loadingMore = loadingMore,
                        loadMoreError = loadMoreError,
                        onPreviousMonth = onManualMonthRequest,
                        onNextMonth = onManualMonthRequest,
                        onSelectMonth = onManualMonthRequest,
                        onLoadMore = onLoadMore,
                        onOpenTransaction = onOpenTransaction,
                        onOpenRecycleBin = onOpenRecycleBin,
                        onSwipeVoid = onSwipeVoid,
                        onOpenBudget = { onOpenBudget(data.month) },
                        onRetryBudget = { reloadNonce += 1 },
                        onHeaderStateChange = onHeaderStateChange,
                        pendingTodayLocate = pendingTodayLocate,
                        retainedTodayEmptyQuickEntry = retainedTodayEmptyQuickEntry,
                        onRetainedTodayEmptyQuickEntryChange = { next -> retainedTodayEmptyQuickEntry = next },
                        onTodayLocateHandled = { sequence ->
                            if (pendingTodayLocate?.sequence == sequence) pendingTodayLocate = null
                        },
                        onLocateToday = onTodayLocate,
                        onOpenCalendarDate = onOpenCalendarDate,
                        onOpenQuickEntry = onOpenQuickEntry,
                        onFocusedDayBackHandlerChanged = onFocusedDayBackHandlerChanged,
                        requestedFocusDate = requestedFocusDate,
                        onRequestedFocusDateConsumed = onRequestedFocusDateConsumed,
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkLedgerLoadedContent(
    data: DarkLedgerMonthData,
    liveReportingToday: LocalDate?,
    snapshotFresh: Boolean,
    quickEntryActive: Boolean,
    templateStripState: DarkQuickEntryTemplateStripState?,
    ledgerId: String,
    ledgerGenerationKey: Int,
    dataVersion: Int,
    readGateway: DarkLedgerReadGateway?,
    loadSequence: Long,
    loadingMore: Boolean,
    loadMoreError: String?,
    onPreviousMonth: (YearMonth) -> Unit,
    onNextMonth: (YearMonth) -> Unit,
    onSelectMonth: (YearMonth) -> Unit,
    onLoadMore: () -> Unit,
    onOpenTransaction: (TransactionId) -> Unit,
    onOpenRecycleBin: (() -> Unit)?,
    onSwipeVoid: (TransactionId) -> Unit,
    onOpenBudget: () -> Unit,
    onRetryBudget: () -> Unit,
    onHeaderStateChange: ((title: String, progress: Float) -> Unit)? = null,
    pendingTodayLocate: DarkTodayLocateRequest?,
    retainedTodayEmptyQuickEntry: DarkTodayEmptyQuickEntryTarget?,
    onRetainedTodayEmptyQuickEntryChange: (DarkTodayEmptyQuickEntryTarget?) -> Unit,
    onTodayLocateHandled: (Long) -> Unit,
    onLocateToday: () -> Unit,
    onOpenCalendarDate: (LocalDate) -> Unit,
    onOpenQuickEntry: (() -> Unit)?,
    onFocusedDayBackHandlerChanged: ((() -> Boolean)?) -> Unit = {},
    requestedFocusDate: LocalDate? = null,
    onRequestedFocusDateConsumed: () -> Unit = {},
) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    // B06-T08: Today is live: a midnight/resume refresh or a Today invocation can move it past
    // the month snapshot's load-time date without waiting for the next full month read.
    val effectiveToday = liveReportingToday ?: data.today
    val preferences = LocalAppearancePreferences.current
    val scope = rememberCoroutineScope()
    val runtimeGeneration = readGateway?.runtimeGeneration
    val latestGatewayLoaded = rememberUpdatedState(readGateway)
    val latestDataVersionLoaded = rememberUpdatedState(dataVersion)
    val latestLedgerGenerationLoaded = rememberUpdatedState(ledgerGenerationKey)
    val latestLedgerIdLoaded = rememberUpdatedState(ledgerId)
    val latestMonthLoaded = rememberUpdatedState(data.month)
    val latestLoadSequenceLoaded = rememberUpdatedState(loadSequence)
    var showMonthPicker by remember { mutableStateOf(false) }
    var swipeState by remember { mutableStateOf(DarkLedgerSwipeState()) }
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
    val headerTitle = darkMonthPickerLabel(data.month)
    LaunchedEffect(listState, headerTitle, onHeaderStateChange) {
        val report = onHeaderStateChange ?: return@LaunchedEffect
        report(headerTitle, collapseProgress.value)
        snapshotFlow { collapseProgress.value }.collect { progress ->
            report(headerTitle, progress)
        }
    }
    val edges = darkAdjacentMonthEdges(data.month, data.selectableMonths)
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            swipeState = swipeState.collapse()
        }
    }

    // Appearance is read from the shared preferences port; height drags keep a local preview
    // and persist only once when the gesture ends (collapse toggle persists on click).
    val encodedAppearance = preferences.ledgerMountainAppearance()
    val storedAppearance = remember(encodedAppearance) { darkMountainAppearanceDecode(encodedAppearance) }
    val persistAppearance: (DarkMountainAppearance) -> Unit = { next ->
        preferences.setLedgerMountainAppearance(darkMountainAppearanceEncode(next))
    }

    var preferredCurrency by remember(data.month, ledgerGenerationKey) { mutableStateOf<CurrencyUnit?>(null) }
    val selectedCurrency = darkLedgerMountainSelectedCurrency(data.summaries, preferredCurrency)
    val scene =
        remember(data.month, data.daySummaries, selectedCurrency, masked) {
            darkDaySceneModel(
                month = data.month,
                daySummaries = data.daySummaries,
                currency = selectedCurrency,
                masked = masked,
            )
        }

    var rulerState by remember(data.month, ledgerGenerationKey) {
        mutableStateOf(
            darkInitialDateRulerState(
                ledgerMonth = data.month,
                today = effectiveToday,
                selectableMonths = data.selectableMonths,
                currentMonth = data.currentMonth,
            ),
        )
    }
    LaunchedEffect(data.month, effectiveToday, data.currentMonth, data.selectableMonths, ledgerGenerationKey) {
        val bounds = darkDateRulerBounds(data.selectableMonths, effectiveToday, data.currentMonth)
        rulerState = rulerState.syncLedgerMonth(data.month, effectiveToday, bounds)
    }
    val pendingRulerNavigation = rulerState.pendingNavigation
    LaunchedEffect(pendingRulerNavigation) {
        val navigation = pendingRulerNavigation ?: return@LaunchedEffect
        rulerState = rulerState.consumeNavigation(navigation.sequence)
        when (navigation) {
            is DarkDateRulerNavigation.LocateToday -> onLocateToday()
            is DarkDateRulerNavigation.OpenCalendar -> onOpenCalendarDate(navigation.date)
        }
    }
    DisposableEffect(ledgerGenerationKey) {
        onDispose { rulerState = rulerState.clearPendingNavigation() }
    }

    val flowItems =
        remember(data.dayGroups, data.daySummaries, masked) {
            darkBuildLedgerFlowItems(
                items = data.dayGroups.flatMap { group -> group.items },
                daySummaries = data.daySummaries,
                masked = masked,
            )
        }
    val todayLoadedCount =
        flowItems.count { flowItem ->
            flowItem is DarkLedgerFlowItem.Entry && flowItem.item.statisticsDate == effectiveToday
        }
    var todayEmptyDate by remember(data.month, ledgerGenerationKey) { mutableStateOf<LocalDate?>(null) }
    var todayEmptyScrollRequest by remember(data.month, ledgerGenerationKey) { mutableStateOf(0) }
    var todayEmptyScrollConsumed by remember(data.month, ledgerGenerationKey) { mutableStateOf(0) }
    // T12-12-03: an empty state is shown only when the authoritative whole-day snapshot also
    // confirms there is no transaction today (a reload after recording one hides a stale card).
    val todaySummary = data.daySummaries.firstOrNull { summary -> summary.date == effectiveToday }
    val showTodayEmpty =
        darkLedgerShowTodayEmptyCard(
            todayEmptyDate = todayEmptyDate,
            today = effectiveToday,
            loadedTodayCount = todayLoadedCount,
            daySummariesKnown = data.daySummariesKnown,
            todaySnapshotCount = todaySummary?.transactionCount,
        )
    val prefixKeys =
        darkLedgerFlowPrefixKeys(
            collapsed = storedAppearance.collapsed,
            showTodayEmpty = showTodayEmpty,
            isEmptyMonth = data.isEmptyMonth,
            showQuickTemplates = templateStripState != null,
        )

    var focusedDayPaging by remember(data.month, ledgerGenerationKey) { mutableStateOf(DarkFocusedDayPaginationSession()) }
    val focusedDay = focusedDayPaging.focusedDate
    var focusedDayState by remember(data.month, ledgerGenerationKey) { mutableStateOf<DarkFocusedDayState>(DarkFocusedDayState.None) }
    var focusedDayReloadNonce by remember(data.month, ledgerGenerationKey) { mutableStateOf(0) }
    var focusedDayLoadMoreJob by remember(data.month, ledgerGenerationKey) { mutableStateOf<Job?>(null) }
    val focusedDayBackHandler =
        remember(focusedDayPaging) {
            darkLedgerFocusedDayBackHandler(focusedDay) {
                focusedDayLoadMoreJob?.cancel()
                focusedDayLoadMoreJob = null
                focusedDayPaging = focusedDayPaging.dismiss()
                focusedDayState = DarkFocusedDayState.None
            }
        }
    val latestOnFocusedDayBackHandlerChanged = rememberUpdatedState(onFocusedDayBackHandlerChanged)
    DisposableEffect(focusedDayBackHandler) {
        latestOnFocusedDayBackHandlerChanged.value(focusedDayBackHandler)
        onDispose { latestOnFocusedDayBackHandlerChanged.value(null) }
    }
    DisposableEffect(data.month, ledgerGenerationKey) {
        onDispose {
            focusedDayLoadMoreJob?.cancel()
            focusedDayLoadMoreJob = null
        }
    }
    LaunchedEffect(
        focusedDay,
        focusedDayPaging.generation,
        data.month,
        dataVersion,
        ledgerGenerationKey,
        ledgerId,
        runtimeGeneration,
        readGateway,
        loadSequence,
        focusedDayReloadNonce,
    ) {
        val date = focusedDay ?: return@LaunchedEffect
        val sessionToken = focusedDayPaging.beginPagination() ?: return@LaunchedEffect
        val gateway = readGateway
        if (gateway == null) {
            if (focusedDayPaging.accepts(sessionToken)) {
                focusedDayState = DarkFocusedDayState.Failed(date, DARK_LEDGER_READ_FAILED_MESSAGE)
            }
            return@LaunchedEffect
        }
        focusedDayState = DarkFocusedDayState.Loading(date)
        val result =
            try {
                gateway.loadLedgerDay(date, null)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkLedgerPageResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)
            }
        if (focusedDayPaging.accepts(sessionToken)) {
            focusedDayState = darkFocusedDayStateFrom(date, result)
        }
    }
    val onFocusDayLoadMore: (LocalDate) -> Unit = { date ->
        val gateway = readGateway
        val currentState = focusedDayState as? DarkFocusedDayState.Loaded
        val cursor = currentState?.nextCursor
        val sessionToken = focusedDayPaging.beginPagination()
        if (
            gateway != null &&
            currentState != null &&
            currentState.date == date &&
            cursor != null &&
            !currentState.loadingMore &&
            sessionToken != null &&
            sessionToken.date == date
        ) {
            focusedDayState = currentState.copy(loadingMore = true, loadMoreError = null)
            val token =
                DarkLedgerPageRequestToken(
                    loadSequence = loadSequence,
                    dataVersion = dataVersion,
                    ledgerGenerationKey = ledgerGenerationKey,
                    ledgerId = ledgerId,
                    month = data.month,
                    cursor = cursor,
                    runtimeGeneration = gateway.runtimeGeneration,
                )
            focusedDayLoadMoreJob?.cancel()
            focusedDayLoadMoreJob =
                scope.launch {
                    val result =
                        try {
                            gateway.loadLedgerDay(date, cursor)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            DarkLedgerPageResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)
                        }
                    val activeGateway = latestGatewayLoaded.value
                    if (activeGateway !== gateway) return@launch
                    // B06-T12: a response (success or failure) from a dismissed/retried focused-day
                    // session must never land on the current session state.
                    if (!focusedDayPaging.accepts(sessionToken)) return@launch
                    val latest = focusedDayState as? DarkFocusedDayState.Loaded
                    if (focusedDay != date || latest == null || latest.date != date) return@launch
                    val landing =
                        DarkLedgerPageLandingState(
                            loadSequence = latestLoadSequenceLoaded.value,
                            dataVersion = latestDataVersionLoaded.value,
                            ledgerGenerationKey = latestLedgerGenerationLoaded.value,
                            ledgerId = latestLedgerIdLoaded.value,
                            month = latestMonthLoaded.value,
                            nextCursor = latest.nextCursor,
                            runtimeGeneration = activeGateway.runtimeGeneration,
                            runtimeGenerationCurrent = activeGateway.isCurrentGeneration(token.runtimeGeneration),
                        )
                    if (darkLedgerPageAppendDecision(token, landing) != DarkLedgerPageAppendDecision.Apply) return@launch
                    if (!focusedDayPaging.accepts(sessionToken)) return@launch
                    when (result) {
                        is DarkLedgerPageResult.Loaded -> {
                            val merged = darkMergeLedgerFlowItems(latest.items, result.items)
                            focusedDayState =
                                latest.copy(
                                    items = merged,
                                    nextCursor = result.nextCursor,
                                    loadingMore = false,
                                    loadMoreError = null,
                                )
                        }
                        is DarkLedgerPageResult.Unavailable -> {
                            focusedDayState = latest.copy(loadingMore = false, loadMoreError = result.message)
                        }
                    }
                }
        }
    }

    val applyTodayPlan: suspend (DarkLedgerTodayPlan, List<String>) -> Unit = { plan, currentPrefixKeys ->
        when (plan) {
            is DarkLedgerTodayPlan.ScrollToLoadedDay -> {
                val index = darkLedgerScrollIndexForDate(currentPrefixKeys, flowItems, plan.date)
                if (index != null) listState.scrollToItem(index)
                focusedDayLoadMoreJob?.cancel()
                focusedDayLoadMoreJob = null
                focusedDayPaging = focusedDayPaging.dismiss()
                focusedDayState = DarkFocusedDayState.None
                todayEmptyDate = null
            }
            is DarkLedgerTodayPlan.ReadDayWindow -> {
                focusedDayLoadMoreJob?.cancel()
                focusedDayLoadMoreJob = null
                todayEmptyDate = null
                focusedDayPaging = focusedDayPaging.enter(plan.date)
                focusedDayState = DarkFocusedDayState.Loading(plan.date)
            }
            is DarkLedgerTodayPlan.EmptyDay -> {
                focusedDayLoadMoreJob?.cancel()
                focusedDayLoadMoreJob = null
                focusedDayPaging = focusedDayPaging.dismiss()
                focusedDayState = DarkFocusedDayState.None
                todayEmptyDate = plan.date
                todayEmptyScrollRequest += 1
            }
            is DarkLedgerTodayPlan.SwitchMonth -> Unit
        }
    }

    DarkLedgerLoadedTodayEffects(
        pendingTodayLocate = pendingTodayLocate,
        data = data,
        snapshotFresh = snapshotFresh,
        dataVersion = dataVersion,
        ledgerGenerationKey = ledgerGenerationKey,
        listState = listState,
        storedAppearance = storedAppearance,
        effectiveToday = effectiveToday,
        todayEmptyDate = todayEmptyDate,
        todayLoadedCount = todayLoadedCount,
        showQuickTemplates = templateStripState != null,
        applyTodayPlan = applyTodayPlan,
        onTodayLocateHandled = onTodayLocateHandled,
        requestedFocusDate = requestedFocusDate,
        onRequestedFocusDateConsumed = onRequestedFocusDateConsumed,
        focusedDayPaging = focusedDayPaging,
        onFocusedDayPagingChange = { focusedDayPaging = it },
        onFocusedDayStateChange = { focusedDayState = it },
        onClearFocusedDayLoadMoreJob = {
            focusedDayLoadMoreJob?.cancel()
            focusedDayLoadMoreJob = null
        },
        onTodayEmptyDateChange = { todayEmptyDate = it },
        retainedTodayEmptyQuickEntry = retainedTodayEmptyQuickEntry,
        onRetainedTodayEmptyQuickEntryChange = onRetainedTodayEmptyQuickEntryChange,
        quickEntryActive = quickEntryActive,
        showTodayEmpty = showTodayEmpty,
        todayEmptyScrollRequest = todayEmptyScrollRequest,
        todayEmptyScrollConsumed = todayEmptyScrollConsumed,
        onTodayEmptyScrollConsumed = { todayEmptyScrollConsumed = it },
    )

    if (focusedDay != null) {
        val focusedDate = focusedDay
        if (focusedDate != null) {
            DarkFocusedDayFlow(
                date = focusedDate,
                today = effectiveToday,
                state = focusedDayState,
                data = data,
                masked = masked,
                swipeState = swipeState,
                onOpenRowChange = { target ->
                    swipeState = if (target == null) swipeState.collapse() else swipeState.open(target)
                },
                onRecategorize = { transactionId ->
                    swipeState = swipeState.collapse()
                    onOpenTransaction(transactionId)
                },
                onVoid = { transactionId ->
                    swipeState = swipeState.collapse()
                    onSwipeVoid(transactionId)
                },
                onOpenTransaction = onOpenTransaction,
                onBack = {
                    focusedDayLoadMoreJob?.cancel()
                    focusedDayLoadMoreJob = null
                    focusedDayPaging = focusedDayPaging.dismiss()
                    focusedDayState = DarkFocusedDayState.None
                },
                onRetry = {
                    focusedDayLoadMoreJob?.cancel()
                    focusedDayLoadMoreJob = null
                    focusedDayPaging = focusedDayPaging.retry()
                    focusedDayReloadNonce += 1
                },
                onLoadMore = { onFocusDayLoadMore(focusedDate) },
                onOpenQuickEntry = onOpenQuickEntry,
                modifier = Modifier.fillMaxSize(),
            )
        }
    } else {
        val openQuickEntryFromTodayEmpty =
            onOpenQuickEntry?.let { openQuickEntry ->
                {
                    onRetainedTodayEmptyQuickEntryChange(
                        DarkTodayEmptyQuickEntryTarget(
                            date = effectiveToday,
                            dataVersionAtLaunch = dataVersion,
                        ),
                    )
                    openQuickEntry()
                }
            }
        DarkLedgerMonthListView(
            data = data,
            effectiveToday = effectiveToday,
            masked = masked,
            listState = listState,
            collapseProgress = { collapseProgress.value },
            storedAppearance = storedAppearance,
            scene = scene,
            selectedCurrency = selectedCurrency,
            onSelectCurrency = { currency -> preferredCurrency = currency },
            rulerState = rulerState,
            onRulerStateChange = { next -> rulerState = next },
            onPersistAppearance = persistAppearance,
            showTodayEmpty = showTodayEmpty,
            onOpenQuickEntry = openQuickEntryFromTodayEmpty,
            flowItems = flowItems,
            loadingMore = loadingMore,
            loadMoreError = loadMoreError,
            swipeState = swipeState,
            onSwipeStateChange = { next -> swipeState = next },
            edges = edges,
            onPreviousMonth = onPreviousMonth,
            onNextMonth = onNextMonth,
            onSelectMonth = onSelectMonth,
            onOpenMonthPicker = { showMonthPicker = true },
            onLoadMore = onLoadMore,
            onOpenTransaction = onOpenTransaction,
            onSwipeVoid = onSwipeVoid,
            onOpenBudget = onOpenBudget,
            onRetryBudget = onRetryBudget,
            ledgerId = ledgerId,
            ledgerGenerationKey = ledgerGenerationKey,
            templateStripState = templateStripState,
        )
    }
    if (showMonthPicker) {
        DarkMonthPickerDialog(
            currentMonth = data.month,
            selectableMonths = data.selectableMonths,
            onDismiss = { showMonthPicker = false },
            onSelectMonth = { picked ->
                darkMonthPickerSelect(
                    picked = picked,
                    onSelectMonth = onSelectMonth,
                    onDismiss = { showMonthPicker = false },
                )
            },
        )
    }
}

@Composable
private fun DarkLedgerLoadedTodayEffects(
    pendingTodayLocate: DarkTodayLocateRequest?,
    data: DarkLedgerMonthData,
    snapshotFresh: Boolean,
    dataVersion: Int,
    ledgerGenerationKey: Int,
    listState: LazyListState,
    storedAppearance: DarkMountainAppearance,
    effectiveToday: LocalDate,
    todayEmptyDate: LocalDate?,
    todayLoadedCount: Int,
    showQuickTemplates: Boolean,
    applyTodayPlan: suspend (DarkLedgerTodayPlan, List<String>) -> Unit,
    onTodayLocateHandled: (Long) -> Unit,
    requestedFocusDate: LocalDate?,
    onRequestedFocusDateConsumed: () -> Unit,
    focusedDayPaging: DarkFocusedDayPaginationSession,
    onFocusedDayPagingChange: (DarkFocusedDayPaginationSession) -> Unit,
    onFocusedDayStateChange: (DarkFocusedDayState) -> Unit,
    onClearFocusedDayLoadMoreJob: () -> Unit,
    onTodayEmptyDateChange: (LocalDate?) -> Unit,
    retainedTodayEmptyQuickEntry: DarkTodayEmptyQuickEntryTarget?,
    onRetainedTodayEmptyQuickEntryChange: (DarkTodayEmptyQuickEntryTarget?) -> Unit,
    quickEntryActive: Boolean,
    showTodayEmpty: Boolean,
    todayEmptyScrollRequest: Int,
    todayEmptyScrollConsumed: Int,
    onTodayEmptyScrollConsumed: (Int) -> Unit,
) {
    LaunchedEffect(
        pendingTodayLocate,
        data.month,
        data.today,
        data.dayGroups,
        data.daySummaries,
        data.daySummariesKnown,
        snapshotFresh,
        dataVersion,
        ledgerGenerationKey,
        listState,
    ) {
        val pending = pendingTodayLocate ?: return@LaunchedEffect
        val targetMonth = YearMonth(pending.targetDate.year, pending.targetDate.month)
        if (data.month != targetMonth) return@LaunchedEffect
        // Wait for the refreshed snapshot (live Today date and current dataVersion) before
        // consuming the one-shot locate, so a stale month snapshot cannot strand Today.
        if (!snapshotFresh || data.today != pending.targetDate) return@LaunchedEffect
        val currentPrefixKeys =
            darkLedgerFlowPrefixKeys(
                collapsed = storedAppearance.collapsed,
                showTodayEmpty = todayEmptyDate == effectiveToday && todayLoadedCount == 0,
                isEmptyMonth = data.isEmptyMonth,
                showQuickTemplates = showQuickTemplates,
            )
        val plan = darkLedgerTodayPlan(data = data, loadedItems = data.items, today = pending.targetDate)
        applyTodayPlan(plan, currentPrefixKeys)
        onTodayLocateHandled(pending.sequence)
    }

    val latestOnRequestedFocusDateConsumed = rememberUpdatedState(onRequestedFocusDateConsumed)
    LaunchedEffect(
        requestedFocusDate,
        data.month,
        snapshotFresh,
        dataVersion,
        ledgerGenerationKey,
        data.dayGroups,
    ) {
        val targetDate = requestedFocusDate ?: return@LaunchedEffect
        val targetMonth = YearMonth(targetDate.year, targetDate.month)
        if (data.month != targetMonth) return@LaunchedEffect
        if (!snapshotFresh) return@LaunchedEffect
        onClearFocusedDayLoadMoreJob()
        onTodayEmptyDateChange(null)
        onFocusedDayPagingChange(focusedDayPaging.enter(targetDate))
        onFocusedDayStateChange(DarkFocusedDayState.Loading(targetDate))
        latestOnRequestedFocusDateConsumed.value()
    }

    DarkTodayEmptyQuickEntryEffects(
        retainedTarget = retainedTodayEmptyQuickEntry,
        onRetainedTargetChange = onRetainedTodayEmptyQuickEntryChange,
        quickEntryActive = quickEntryActive,
        dataVersion = dataVersion,
        snapshotFresh = snapshotFresh,
        data = data,
        effectiveToday = effectiveToday,
        storedAppearance = storedAppearance,
        todayEmptyDate = todayEmptyDate,
        todayLoadedCount = todayLoadedCount,
        ledgerGenerationKey = ledgerGenerationKey,
        listState = listState,
        applyTodayPlan = applyTodayPlan,
        showQuickTemplates = showQuickTemplates,
    )

    // T08-08-03: locating Today when it is empty must bring the empty card into view even when
    // the user was scrolled deep in the month; wait for the card item to be composed first.
    DarkLedgerTodayEmptyScrollEffect(
        todayEmptyScrollRequest = todayEmptyScrollRequest,
        todayEmptyScrollConsumed = todayEmptyScrollConsumed,
        showTodayEmpty = showTodayEmpty,
        collapsed = storedAppearance.collapsed,
        isEmptyMonth = data.isEmptyMonth,
        listState = listState,
        onConsumed = onTodayEmptyScrollConsumed,
        showQuickTemplates = showQuickTemplates,
    )
}

@Composable
private fun DarkTodayEmptyQuickEntryEffects(
    retainedTarget: DarkTodayEmptyQuickEntryTarget?,
    onRetainedTargetChange: (DarkTodayEmptyQuickEntryTarget?) -> Unit,
    quickEntryActive: Boolean,
    dataVersion: Int,
    snapshotFresh: Boolean,
    data: DarkLedgerMonthData,
    effectiveToday: LocalDate,
    storedAppearance: DarkMountainAppearance,
    todayEmptyDate: LocalDate?,
    todayLoadedCount: Int,
    ledgerGenerationKey: Int,
    listState: LazyListState,
    applyTodayPlan: suspend (DarkLedgerTodayPlan, List<String>) -> Unit,
    showQuickTemplates: Boolean,
) {
    // B06-T08: a quick entry launched from the Today empty card keeps its target day until the
    // refreshed snapshot lands after saving; cancelling the sheet without a write drops it.
    LaunchedEffect(retainedTarget, quickEntryActive, dataVersion) {
        val retained = retainedTarget ?: return@LaunchedEffect
        val next = darkTodayEmptyQuickEntryTargetAfterSheet(retained, quickEntryActive, dataVersion)
        if (next != retained) onRetainedTargetChange(next)
    }
    LaunchedEffect(
        retainedTarget,
        quickEntryActive,
        snapshotFresh,
        dataVersion,
        data.month,
        data.today,
        data.dayGroups,
        data.daySummaries,
        data.daySummariesKnown,
        effectiveToday,
        ledgerGenerationKey,
        listState,
    ) {
        val retained =
            darkTodayEmptyQuickEntryTargetReady(
                target = retainedTarget,
                quickEntryActive = quickEntryActive,
                dataVersion = dataVersion,
                snapshotFresh = snapshotFresh,
                loadedToday = data.today,
            ) ?: return@LaunchedEffect
        if (retained.date != effectiveToday) {
            onRetainedTargetChange(null)
            return@LaunchedEffect
        }
        val currentPrefixKeys =
            darkLedgerFlowPrefixKeys(
                collapsed = storedAppearance.collapsed,
                showTodayEmpty = todayEmptyDate == effectiveToday && todayLoadedCount == 0,
                isEmptyMonth = data.isEmptyMonth,
                showQuickTemplates = showQuickTemplates,
            )
        val plan = darkLedgerTodayPlan(data = data, loadedItems = data.items, today = retained.date)
        applyTodayPlan(plan, currentPrefixKeys)
        onRetainedTargetChange(null)
    }
}

@Composable
private fun DarkLedgerTodayEmptyScrollEffect(
    todayEmptyScrollRequest: Int,
    todayEmptyScrollConsumed: Int,
    showTodayEmpty: Boolean,
    collapsed: Boolean,
    isEmptyMonth: Boolean,
    listState: LazyListState,
    onConsumed: (Int) -> Unit,
    showQuickTemplates: Boolean,
) {
    LaunchedEffect(todayEmptyScrollRequest, showTodayEmpty, collapsed, isEmptyMonth, listState) {
        if (todayEmptyScrollRequest == 0 || todayEmptyScrollRequest == todayEmptyScrollConsumed || !showTodayEmpty) return@LaunchedEffect
        val prefixKeys =
            darkLedgerFlowPrefixKeys(
                collapsed = collapsed,
                showTodayEmpty = true,
                isEmptyMonth = isEmptyMonth,
                showQuickTemplates = showQuickTemplates,
            )
        val index = prefixKeys.indexOf("today-empty")
        if (index >= 0) {
            listState.scrollToItem(index)
            onConsumed(todayEmptyScrollRequest)
        }
    }
}

@Composable
private fun DarkLedgerMonthListView(
    data: DarkLedgerMonthData,
    effectiveToday: LocalDate,
    masked: Boolean,
    listState: LazyListState,
    collapseProgress: () -> Float,
    storedAppearance: DarkMountainAppearance,
    scene: DaySceneModel,
    selectedCurrency: CurrencyUnit?,
    onSelectCurrency: (CurrencyUnit) -> Unit,
    rulerState: DarkDateRulerState,
    onRulerStateChange: (DarkDateRulerState) -> Unit,
    onPersistAppearance: (DarkMountainAppearance) -> Unit,
    showTodayEmpty: Boolean,
    onOpenQuickEntry: (() -> Unit)?,
    flowItems: List<DarkLedgerFlowItem>,
    loadingMore: Boolean,
    loadMoreError: String?,
    swipeState: DarkLedgerSwipeState,
    onSwipeStateChange: (DarkLedgerSwipeState) -> Unit,
    edges: MonthStepEdges,
    onPreviousMonth: (YearMonth) -> Unit,
    onNextMonth: (YearMonth) -> Unit,
    onSelectMonth: (YearMonth) -> Unit,
    onOpenMonthPicker: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenTransaction: (TransactionId) -> Unit,
    onSwipeVoid: (TransactionId) -> Unit,
    onOpenBudget: () -> Unit,
    onRetryBudget: () -> Unit,
    ledgerId: String,
    ledgerGenerationKey: Int,
    templateStripState: DarkQuickEntryTemplateStripState? = null,
) {
    val colors = DarkLedgerTheme.colors
    val stripState = templateStripState
    var showTemplateManager by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val availableHeight = maxHeight
        LazyColumn(
            modifier =
                Modifier
                    .fillMaxSize()
                    .quietScrollEdge(
                        enabled = true,
                        alpha = collapseProgress,
                    ),
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = LocalDockClearance.current),
            verticalArrangement = Arrangement.Top,
        ) {
            item(key = "month-bar") {
                Box(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                    DarkLedgerMonthBar(
                        month = data.month,
                        previous = edges.previous,
                        next = edges.next,
                        canPickMonth = data.selectableMonths.isNotEmpty(),
                        onPreviousMonth = onPreviousMonth,
                        onNextMonth = onNextMonth,
                        onOpenMonthPicker = onOpenMonthPicker,
                        progress = collapseProgress,
                    )
                }
            }
            item(key = "mountain") {
                Box(
                    modifier =
                        Modifier.fillMaxWidth().padding(
                            bottom = if (storedAppearance.collapsed) 12.dp else 4.dp,
                        ),
                ) {
                    DarkMountainSection(
                        scene = scene,
                        storedAppearance = storedAppearance,
                        availableHeight = availableHeight,
                        previewDate = rulerState.previewDate,
                        today = effectiveToday,
                        masked = masked,
                        selectedCurrency = selectedCurrency,
                        currencies = darkLedgerMountainCurrencies(data.summaries),
                        onSelectCurrency = onSelectCurrency,
                        onPersistAppearance = onPersistAppearance,
                    )
                }
            }
            if (!storedAppearance.collapsed) {
                item(key = "date-ruler") {
                    Box(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                        DarkDateRuler(
                            state = rulerState,
                            onPreviewDate = { date -> onRulerStateChange(rulerState.previewTo(date)) },
                            onCommitPreview = { onRulerStateChange(rulerState.tapPreview()) },
                            onCommitDate = { date -> onRulerStateChange(rulerState.commit(date)) },
                            onCancelDrag = { onRulerStateChange(rulerState.cancelDrag()) },
                            onReturnToToday = { onRulerStateChange(rulerState.returnToToday()) },
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }
            item(key = "summary") {
                Box(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                    DarkLedgerSummaryCard(
                        data = data,
                        onOpenBudget = onOpenBudget,
                        onRetryBudget = onRetryBudget,
                        ledgerId = ledgerId,
                        ledgerGenerationKey = ledgerGenerationKey,
                    )
                }
            }
            if (stripState != null) {
                item(key = "quick-templates") {
                    Box(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                        DarkQuickEntryTemplatesStrip(
                            state = stripState,
                            onOpenManager = { showTemplateManager = true },
                        )
                    }
                }
            }
            if (showTodayEmpty) {
                item(key = "today-empty") {
                    Box(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                        DarkLedgerTodayEmptyCard(
                            date = effectiveToday,
                            today = effectiveToday,
                            onOpenQuickEntry = onOpenQuickEntry,
                        )
                    }
                }
            }
            if (data.isEmptyMonth) {
                item(key = "empty") {
                    Box(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                        val latestMonth = darkEmptyMonthSuggestion(data)
                        if (latestMonth != null) {
                            DarkLedgerEmptyCard(
                                text = "这个月还没有记账",
                                latestMonthText = "最近有账单的月份：${latestMonth.year}年${latestMonth.month.ordinal + 1}月",
                                actionText = "前往查看",
                                onAction = { onSelectMonth(latestMonth) },
                            )
                        } else {
                            DarkLedgerEmptyCard(text = "这个月还没有记账")
                        }
                    }
                }
            }
            items(items = flowItems, key = { flowItem -> flowItem.key }) { flowItem ->
                val openRowChange: (String?) -> Unit = { target ->
                    onSwipeStateChange(if (target == null) swipeState.collapse() else swipeState.open(target))
                }
                DarkLedgerFlowRow(
                    flowItem = flowItem,
                    swipeState = swipeState,
                    onOpenRowChange = openRowChange,
                    onRecategorize = { transactionId ->
                        onSwipeStateChange(swipeState.collapse())
                        onOpenTransaction(transactionId)
                    },
                    onVoid = { transactionId ->
                        onSwipeStateChange(swipeState.collapse())
                        onSwipeVoid(transactionId)
                    },
                    onOpenTransaction = onOpenTransaction,
                )
            }
            if (data.nextCursor != null || loadingMore || loadMoreError != null) {
                item(key = "load-more") {
                    Box(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                        DarkLedgerLoadMoreFooter(
                            loadingMore = loadingMore,
                            errorMessage = loadMoreError,
                            canLoadMore = data.nextCursor != null,
                            onLoadMore = onLoadMore,
                        )
                    }
                }
            }
        }
    }
    if (showTemplateManager && stripState != null) {
        DarkQuickEntryTemplateManagerDialog(
            state = stripState,
            onDismiss = { showTemplateManager = false },
        )
    }
}

@Composable
private fun DarkLedgerMonthBar(
    month: YearMonth,
    previous: YearMonth?,
    next: YearMonth?,
    canPickMonth: Boolean,
    onPreviousMonth: (YearMonth) -> Unit,
    onNextMonth: (YearMonth) -> Unit,
    onOpenMonthPicker: () -> Unit,
    progress: () -> Float,
) {
    val density = LocalDensity.current
    val reducedMotion = LocalFeedbackPolicy.current.reducedMotionActive
    val monthLabel = darkMonthPickerLabel(month)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = QUIET_HEADER_TITLE_SIDE_PADDING),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val dedicatedLine =
                quietHeaderDedicatedLineRequired(
                    inlineContentWidthDp = maxWidth.value,
                    title = monthLabel,
                    fontSizeSp = QUIET_HEADER_MONTH_TITLE_FONT_SP,
                    fontScale = density.fontScale,
                    reservedInlineWidthDp = QUIET_HEADER_MONTH_ARROW_RESERVED_WIDTH_DP,
                )
            if (dedicatedLine) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    DarkLedgerMonthTitle(
                        month = month,
                        canPickMonth = canPickMonth,
                        onOpenMonthPicker = onOpenMonthPicker,
                        reducedMotion = reducedMotion,
                        progress = progress,
                        textAlign = TextAlign.Center,
                        maxLines = QUIET_HEADER_DEDICATED_LINE_MAX_LINES,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DarkMonthArrow(
                            icon = DarkShellIcons.Back,
                            contentDescription = "上一月",
                            enabled = previous != null,
                            onClick = { previous?.let(onPreviousMonth) },
                        )
                        DarkMonthArrow(
                            icon = DarkShellIcons.ChevronRight,
                            contentDescription = "下一月",
                            enabled = next != null,
                            onClick = { next?.let(onNextMonth) },
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 38.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DarkMonthArrow(
                        icon = DarkShellIcons.Back,
                        contentDescription = "上一月",
                        enabled = previous != null,
                        onClick = { previous?.let(onPreviousMonth) },
                    )
                    DarkLedgerMonthTitle(
                        month = month,
                        canPickMonth = canPickMonth,
                        onOpenMonthPicker = onOpenMonthPicker,
                        reducedMotion = reducedMotion,
                        progress = progress,
                        textAlign = TextAlign.Center,
                        maxLines = QUIET_HEADER_INLINE_MAX_LINES,
                        modifier = Modifier.weight(1f),
                    )
                    DarkMonthArrow(
                        icon = DarkShellIcons.ChevronRight,
                        contentDescription = "下一月",
                        enabled = next != null,
                        onClick = { next?.let(onNextMonth) },
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkLedgerMonthTitle(
    month: YearMonth,
    canPickMonth: Boolean,
    onOpenMonthPicker: () -> Unit,
    reducedMotion: Boolean,
    progress: () -> Float,
    textAlign: TextAlign,
    maxLines: Int,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            modifier
                .heightIn(min = 38.dp)
                .clip(RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius))
                .clickable(
                    enabled = canPickMonth,
                    role = Role.Button,
                    onClickLabel = "选择月份",
                    onClick = onOpenMonthPicker,
                ).quietCollapsingHeaderTransform(progress),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier.weight(1f, fill = false),
                contentAlignment = Alignment.Center,
            ) {
                if (reducedMotion) {
                    DarkLedgerMonthTitleText(
                        month = month,
                        canPickMonth = canPickMonth,
                        textAlign = textAlign,
                        maxLines = maxLines,
                    )
                } else {
                    AnimatedContent(
                        targetState = month,
                        transitionSpec = {
                            val enter = fadeIn(animationSpec = tween(durationMillis = 180))
                            val exit = fadeOut(animationSpec = tween(durationMillis = 180))
                            (enter togetherWith exit).using(
                                SizeTransform(clip = false) { _, _ -> tween(durationMillis = 180) },
                            )
                        },
                        contentAlignment = Alignment.Center,
                        label = "dark-ledger-month-bar-title",
                    ) { targetMonth ->
                        DarkLedgerMonthTitleText(
                            month = targetMonth,
                            canPickMonth = canPickMonth,
                            textAlign = textAlign,
                            maxLines = maxLines,
                        )
                    }
                }
            }
            if (darkMonthPickerShowsDropdownAffordance(canPickMonth)) {
                Icon(
                    imageVector = DarkShellIcons.ChevronDown,
                    contentDescription = null,
                    tint = colors.muted,
                    modifier = Modifier.padding(start = 4.dp).size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun DarkLedgerMonthTitleText(
    month: YearMonth,
    canPickMonth: Boolean,
    textAlign: TextAlign,
    maxLines: Int,
) {
    val colors = DarkLedgerTheme.colors
    Text(
        text = darkMonthPickerLabel(month),
        color = if (canPickMonth) colors.ink else colors.muted,
        style = DarkLedgerTheme.textStyles.headlineMedium,
        textAlign = textAlign,
        maxLines = maxLines,
        softWrap = true,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun DarkMonthArrow(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            Modifier
                .size(36.dp)
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = contentDescription,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) colors.ink else colors.faint,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun DarkLedgerSummaryCard(
    data: DarkLedgerMonthData,
    onOpenBudget: () -> Unit,
    onRetryBudget: () -> Unit,
    ledgerId: String,
    ledgerGenerationKey: Int,
) {
    val colors = DarkLedgerTheme.colors
    QuietTonalCard(
        modifier = Modifier.fillMaxWidth(),
        color = colors.heroBg,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "本月结余",
                color = colors.heroMuted,
                fontSize = 12.sp,
            )
            DarkLedgerPrivacyEyeIcon()
        }
        if (data.summaries.isEmpty()) {
            Text(
                text = "暂无月度数据",
                color = colors.heroMuted,
                fontSize = 14.sp,
            )
        } else {
            data.summaries.forEachIndexed { index, summary ->
                if (index > 0) {
                    Spacer(Modifier.height(2.dp))
                }
                DarkCurrencySummaryBlock(
                    summary = summary,
                    month = data.month,
                    ledgerId = ledgerId,
                    ledgerGenerationKey = ledgerGenerationKey,
                )
            }
        }
        DarkBudgetProgressLine(
            read = data.budgetProgress,
            onOpenBudget = onOpenBudget,
            onRetryBudget = onRetryBudget,
        )
    }
}

@Composable
private fun DarkCurrencySummaryBlock(
    summary: DarkMonthlyCurrencySummary,
    month: YearMonth,
    ledgerId: String,
    ledgerGenerationKey: Int,
) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    val heroStyle = DarkLedgerTheme.textStyles.displaySmall
    val tabularStyle = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (summary.currency.code != "CNY") {
            Text(
                text = "${summary.currency.code} 结余",
                color = colors.heroMuted,
                fontSize = 12.sp,
            )
        }
        CompositionLocalProvider(LocalTextStyle provides heroStyle) {
            QuietAmountText(
                minorUnits = summary.balanceMinorUnits,
                precision = summary.currency.precision,
                currencyCode = summary.currency.code,
                masked = masked,
                animate = true,
                ledgerId = ledgerId,
                objectKey = "ledger-monthly-balance:$month",
                ledgerGenerationKey = ledgerGenerationKey,
                integerFontSize = heroStyle.fontSize,
                decimalFontSize = 23.sp,
                color = colors.heroInk,
                decimalColor = colors.heroMuted,
                fontWeight = heroStyle.fontWeight ?: FontWeight.SemiBold,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Text(
                text = "收入 ${darkDisplayAmount(summary.incomeText, masked)}",
                color = colors.green,
                style = tabularStyle,
                fontSize = 12.sp,
            )
            Text(
                text = "净支出 ${darkDisplayAmount(summary.expenseText, masked)}",
                color = colors.red,
                style = tabularStyle,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun DarkBudgetProgressLine(
    read: DarkBudgetReadState,
    onOpenBudget: () -> Unit,
    onRetryBudget: () -> Unit,
) {
    val masked = LocalAmountMask.current
    if (masked && (read == DarkBudgetReadState.Unset || read is DarkBudgetReadState.Ready)) {
        DarkBudgetMaskedEntry(onOpenBudget = onOpenBudget)
        return
    }
    when (read) {
        DarkBudgetReadState.Loading ->
            Text(
                text = "正在读取预算…",
                color = DarkLedgerTheme.colors.heroMuted,
                fontSize = 12.sp,
            )
        DarkBudgetReadState.Unset -> DarkBudgetUnsetEntry(onOpenBudget = onOpenBudget)
        is DarkBudgetReadState.Ready ->
            DarkBudgetReadyEntry(
                progress = read.progress,
                onOpenBudget = onOpenBudget,
            )
        is DarkBudgetReadState.Failed ->
            DarkBudgetFailedEntry(
                reason = read.reason,
                onRetryBudget = onRetryBudget,
            )
    }
}

@Composable
private fun DarkBudgetUnsetEntry(onOpenBudget: () -> Unit) {
    val colors = DarkLedgerTheme.colors
    val tabularStyle = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {}
                .clickable(
                    role = Role.Button,
                    onClickLabel = DARK_BUDGET_UNSET_LABEL,
                    onClick = onOpenBudget,
                ).padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = DARK_BUDGET_MASKED_TITLE,
            color = colors.heroMuted,
            fontSize = 12.sp,
        )
        Text(
            text = DARK_BUDGET_UNSET_LABEL,
            color = colors.heroInk,
            style = tabularStyle,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun DarkBudgetReadyEntry(
    progress: DarkBudgetProgress,
    onOpenBudget: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val tabularStyle = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE)
    // Replace every value/status before drawing: no over-budget threshold, stripe, percentage or
    // amount may leak while privacy mode is on.
    val view = darkBudgetLineView(progress, masked = false)
    val clickLabel = "编辑本月总预算"
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {}
                .clickable(
                    role = Role.Button,
                    onClickLabel = clickLabel,
                    onClick = onOpenBudget,
                ).padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        view.usedLine?.let { usedLine ->
            Text(
                text = usedLine,
                color = if (view.overspent) colors.amber else colors.heroInk,
                style = tabularStyle,
                fontSize = 13.sp,
            )
        }
        QuietBudgetBar(
            basisPoints = view.barBasisPoints,
            tone = if (view.overspent) QuietBudgetBarTone.Warning else quietBudgetBarToneForBasisPoints(view.barBasisPoints),
            color = if (view.overspent) colors.amber else null,
            striped = view.overspent,
        )
        view.statusLine?.let { status ->
            Text(
                text = status,
                color = if (view.overspent) colors.amber else colors.heroMuted,
                style = tabularStyle,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun DarkBudgetMaskedEntry(onOpenBudget: () -> Unit) {
    val colors = DarkLedgerTheme.colors
    val tabularStyle = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {}
                .clickable(
                    role = Role.Button,
                    onClickLabel = DARK_BUDGET_MASKED_SEMANTICS,
                    onClick = onOpenBudget,
                ).padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = DARK_BUDGET_MASKED_TITLE,
            color = colors.heroMuted,
            fontSize = 12.sp,
        )
        Text(
            text = DARK_BUDGET_MASKED_VALUE,
            color = colors.heroMuted,
            style = tabularStyle,
            fontSize = 12.sp,
        )
        QuietBudgetBar(
            basisPoints = 0,
            tone = QuietBudgetBarTone.Accent,
            color = colors.heroMuted.copy(alpha = 0.35f),
        )
    }
}

@Composable
private fun DarkBudgetFailedEntry(
    reason: String,
    onRetryBudget: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = DARK_BUDGET_MASKED_TITLE,
            color = colors.heroMuted,
            fontSize = 12.sp,
        )
        Text(
            text = reason.ifBlank { DARK_BUDGET_EDITOR_READ_FAILED_MESSAGE },
            color = colors.heroMuted,
            fontSize = 12.sp,
        )
        Text(
            text = DARK_BUDGET_RETRY_LABEL,
            color = colors.accentText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier
                    .semantics(mergeDescendants = true) {}
                    .clickable(
                        role = Role.Button,
                        onClickLabel = DARK_BUDGET_RETRY_LABEL,
                        onClick = onRetryBudget,
                    ).padding(vertical = 4.dp),
        )
    }
}

@Composable
private fun DarkLedgerPrivacyEyeIcon() {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    val preferences = LocalAppearancePreferences.current
    val label = if (masked) DARK_PRIVACY_TOGGLE_SHOW_LABEL else DARK_PRIVACY_TOGGLE_HIDE_LABEL
    Box(
        modifier =
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .clickable(
                    role = Role.Button,
                    onClickLabel = label,
                    onClick = { preferences.setAmountMasked(!masked) },
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (masked) DarkShellIcons.EyeOff else DarkShellIcons.Eye,
            contentDescription = label,
            tint = if (masked) colors.accentText else colors.muted,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
internal fun DarkLedgerEntryRow(
    item: DarkLedgerEntryItem,
    onClick: () -> Unit,
    edge: DarkLedgerFlowCardEdge = DarkLedgerFlowCardEdge.SINGLE,
) {
    val colors = DarkLedgerTheme.colors
    val style = DarkLedgerTheme.style
    val masked = LocalAmountMask.current
    val shape = darkFlowRowShape(edge, style.cardCornerRadius)
    val subtitle = darkEntrySubtitleLine(item)
    val tabularStyle = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val rowBackground by
        animateColorAsState(
            targetValue = if (pressed) colors.surface2 else colors.surface,
            animationSpec = tween(durationMillis = 100),
            label = "dark-ledger-entry-row-press",
        )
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
                ).clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = onClick,
                ),
        shape = shape,
        color = rowBackground,
        contentColor = colors.ink,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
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
                    }
                    Spacer(Modifier.size(10.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        if (item.amountLines.isEmpty()) {
                            val absence = item.amountAbsenceText
                            if (absence != null) {
                                Text(
                                    text = absence,
                                    color = colors.faint,
                                    fontSize = 12.sp,
                                )
                            }
                        } else {
                            item.amountLines.forEach { line ->
                                Text(
                                    text = darkLedgerSignedRowAmount(line.minorUnits, line.text, masked),
                                    style = tabularStyle,
                                    textAlign = TextAlign.End,
                                    color = darkLedgerRowAmountColor(colors, item.kind, line.minorUnits),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
            if (edge == DarkLedgerFlowCardEdge.FIRST || edge == DarkLedgerFlowCardEdge.MIDDLE) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .height(1.dp)
                            .background(colors.line),
                )
            }
        }
    }
}

internal fun darkLedgerSignedRowAmount(
    minorUnits: Long,
    formatted: String,
    masked: Boolean,
): String {
    val signed =
        if (minorUnits > 0L && !formatted.startsWith("+")) {
            "+$formatted"
        } else {
            formatted
        }
    return darkDisplayAmount(signed, masked)
}

/**
 * Transaction-level semantics take precedence over the posting sign: transfers stay slate, income
 * sage and expense ink. Other kinds keep the explicit posting-sign fallback.
 */
internal fun darkLedgerRowAmountColor(
    colors: DarkLedgerColors,
    kind: TransactionKind?,
    minorUnits: Long,
): Color {
    val semantic = darkLedgerAmountKindForTransaction(kind)
    if (semantic != null) return colors.ledgerAmountColor(semantic)
    return when {
        minorUnits > 0L -> colors.green
        minorUnits < 0L -> colors.red
        else -> colors.ink
    }
}

internal fun darkNormalizeCategoryBadge(badge: String): String? {
    val trimmed = badge.trim()
    if (trimmed.isEmpty()) return null
    val hasHash = trimmed.startsWith("#")
    val segments = ArrayList<String>()
    trimmed.removePrefix("#").split('>').forEach { raw ->
        val segment = raw.trim()
        if (segment.isNotEmpty() && segments.lastOrNull() != segment) {
            segments.add(segment)
        }
    }
    if (segments.isEmpty()) return null
    val joined = segments.joinToString(" > ")
    return if (hasHash) "#$joined" else joined
}

private fun darkEntryBadgeLine(item: DarkLedgerEntryItem): String? {
    val parts = ArrayList<String>()
    item.categoryBadges.forEach { badge ->
        val normalized = darkNormalizeCategoryBadge(badge) ?: return@forEach
        val label = normalized.removePrefix("#").trim()
        if (label != item.title.trim() && normalized !in parts) {
            parts.add(normalized)
        }
    }
    item.remainingBadgesText?.let { badge ->
        if (badge !in parts) parts.add(badge)
    }
    if (item.hasUnclassified && "未分类" !in parts) parts.add("未分类")
    return if (parts.isEmpty()) null else parts.joinToString(" ")
}

internal fun darkEntrySubtitleLine(item: DarkLedgerEntryItem): String? {
    val parts = ArrayList<String>()
    val badgeLine = darkEntryBadgeLine(item)
    if (badgeLine != null) {
        parts.add(badgeLine)
    } else if (item.kindLabel.isNotBlank() && item.kindLabel != item.title) {
        parts.add(item.kindLabel)
    }
    val accounts =
        item.amountLines
            .map { line -> line.accountName.trim() }
            .filter { name -> name.isNotEmpty() }
            .distinct()
    if (accounts.isNotEmpty()) {
        parts.add(accounts.joinToString(" / "))
    }
    return if (parts.isEmpty()) null else parts.joinToString(" · ")
}

@Composable
private fun DarkLedgerLoadMoreFooter(
    loadingMore: Boolean,
    errorMessage: String?,
    canLoadMore: Boolean,
    onLoadMore: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (errorMessage != null) {
            Text(
                text = errorMessage,
                color = colors.signalText,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
        }
        when {
            loadingMore -> {
                Text(
                    text = "正在加载更多…",
                    color = colors.muted,
                    fontSize = 13.sp,
                )
            }
            errorMessage != null || canLoadMore -> {
                DarkLedgerPillButton(
                    text = if (errorMessage != null) "重试" else "加载更多",
                    onClick = onLoadMore,
                )
            }
        }
    }
}

@Composable
private fun DarkLedgerPillButton(
    text: String,
    onClick: () -> Unit,
) {
    QuietSurfaceButton(text = text, onClick = onClick)
}

internal fun darkAdjacentMonthEdges(
    current: YearMonth,
    selectableMonths: List<YearMonth>,
): MonthStepEdges =
    MonthStepEdges(
        previous = selectableMonths.lastOrNull { it < current },
        next = selectableMonths.firstOrNull { it > current },
    )

internal fun darkMonthPickerMonths(selectableMonths: List<YearMonth>): List<YearMonth> = selectableMonths.reversed()

internal fun darkMonthPickerLabel(month: YearMonth): String = "${month.year}年${month.month.ordinal + 1}月"

internal fun darkMonthPickerShowsDropdownAffordance(canPickMonth: Boolean): Boolean = canPickMonth

internal fun darkMonthPickerSelect(
    picked: YearMonth,
    onSelectMonth: (YearMonth) -> Unit,
    onDismiss: () -> Unit,
) {
    onSelectMonth(picked)
    onDismiss()
}

@Composable
private fun DarkMonthPickerDialog(
    currentMonth: YearMonth,
    selectableMonths: List<YearMonth>,
    onDismiss: () -> Unit,
    onSelectMonth: (YearMonth) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(20.dp)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(colors.surface)
                    .border(1.dp, colors.line2, shape)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "选择月份",
                color = colors.ink,
                style = DarkLedgerTheme.textStyles.titleLarge,
            )
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(
                    items = darkMonthPickerMonths(selectableMonths),
                    key = { "${it.year}-${it.month.ordinal}" },
                ) { month ->
                    val selected = month == currentMonth
                    val itemShape = RoundedCornerShape(12.dp)
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clip(itemShape)
                                .background(if (selected) colors.accentSoft else colors.surface2)
                                .border(1.dp, if (selected) colors.accent else colors.line2, itemShape)
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = "选择${darkMonthPickerLabel(month)}",
                                    onClick = { onSelectMonth(month) },
                                ).padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = darkMonthPickerLabel(month),
                            color = if (selected) colors.accentText else colors.ink,
                            style =
                                DarkLedgerTheme.textStyles.titleLarge.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                            modifier = Modifier.weight(1f),
                        )
                        if (selected) {
                            Text(
                                text = "当前",
                                color = colors.accentText,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun darkEmptyMonthSuggestion(data: DarkLedgerMonthData): YearMonth? = data.latestActivityMonth?.takeIf { it != data.month }

@Composable
private fun DarkLedgerEmptyCard(
    text: String,
    latestMonthText: String? = null,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = DarkLedgerTheme.colors
    val action: (@Composable () -> Unit)? =
        if (actionText != null && onAction != null) {
            { QuietSurfaceButton(text = actionText, onClick = onAction) }
        } else {
            null
        }
    QuietTonalCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
    ) {
        MochiEmptyState(
            title = text,
            message = latestMonthText,
            icon = {
                Icon(
                    imageVector = DarkShellIcons.Ledger,
                    contentDescription = null,
                    tint = colors.faint,
                    modifier = Modifier.size(28.dp),
                )
            },
            action = action,
        )
    }
}

@Composable
private fun DarkLedgerLoadingState() {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "正在读取账本…",
            color = colors.muted,
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun DarkLedgerErrorState(
    message: String,
    onRetry: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        QuietTonalCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 22.dp),
        ) {
            Text(
                text = message,
                color = colors.ink2,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            QuietSurfaceButton(
                text = "重试",
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
