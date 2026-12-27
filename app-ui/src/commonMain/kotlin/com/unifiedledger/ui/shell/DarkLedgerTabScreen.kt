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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.unifiedledger.ui.theme.LedgerAmountKind
import com.unifiedledger.ui.theme.ledgerAmountColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.datetime.YearMonth
import ui.feice.mochi.basic.MochiEmptyState
import ui.feice.mochi.basic.MochiSurface

@Composable
fun DarkLedgerTabScreen(
    readGateway: DarkLedgerReadGateway?,
    dataVersion: Int,
    onOpenTransaction: (TransactionId) -> Unit,
    modifier: Modifier = Modifier,
    requestedMonth: YearMonth? = null,
    onRequestedMonthChange: (YearMonth) -> Unit = {},
    onOpenSearch: (() -> Unit)? = null,
    onOpenRecycleBin: (() -> Unit)? = null,
    onSwipeVoid: (TransactionId) -> Unit = {},
    onOpenBudget: (YearMonth) -> Unit = {},
    ledgerId: String = "",
    ledgerGenerationKey: Int = 0,
    onHeaderStateChange: ((title: String, progress: Float) -> Unit)? = null,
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
    val scope = rememberCoroutineScope()
    val runtimeGeneration = readGateway?.runtimeGeneration
    LaunchedEffect(loading, loadError, monthData, onHeaderStateChange) {
        if (onHeaderStateChange != null && (loading || loadError != null || monthData == null)) {
            onHeaderStateChange("", 0f)
        }
    }

    LaunchedEffect(readGateway, dataVersion, requestedMonth, reloadNonce, runtimeGeneration, ledgerGenerationKey) {
        val requestSequence = loadSequence + 1L
        loadSequence = requestSequence
        val gateway = readGateway
        if (gateway == null) {
            loading = false
            monthData = null
            loadError = DARK_LEDGER_NOT_READY_MESSAGE
            return@LaunchedEffect
        }
        loading = true
        loadError = null
        loadMoreError = null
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
                loadingMore = false
                loadMoreError = null
                loadError = outcome.message
                return@LaunchedEffect
            }
            DarkLedgerMonthLandingOutcome.Land -> Unit
        }
        loading = false
        when (result) {
            is DarkLedgerMonthResult.Loaded -> {
                monthData = result.data
                loadingMore = false
            }
            is DarkLedgerMonthResult.Unavailable -> {
                monthData = null
                loadingMore = false
                loadError = result.message
            }
        }
    }

    val onLoadMore: () -> Unit = {
        val gateway = readGateway
        val current = monthData
        val cursor = current?.nextCursor
        if (gateway != null && current != null && cursor != null && !loadingMore) {
            loadingMore = true
            loadMoreError = null
            scope.launch {
                val result =
                    try {
                        gateway.loadNextLedgerPage(current.month, cursor)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        DarkLedgerPageResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)
                    }
                val latest = monthData
                if (latest != null && latest.month == current.month && latest.nextCursor == cursor) {
                    loadingMore = false
                    when (result) {
                        is DarkLedgerPageResult.Loaded -> {
                            val merged =
                                darkSortEntryItemsForDisplay(latest.items + result.items)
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
                        ledgerId = ledgerId,
                        ledgerGenerationKey = ledgerGenerationKey,
                        loadingMore = loadingMore,
                        loadMoreError = loadMoreError,
                        onPreviousMonth = onRequestedMonthChange,
                        onNextMonth = onRequestedMonthChange,
                        onSelectMonth = onRequestedMonthChange,
                        onLoadMore = onLoadMore,
                        onOpenTransaction = onOpenTransaction,
                        onOpenRecycleBin = onOpenRecycleBin,
                        onSwipeVoid = onSwipeVoid,
                        onOpenBudget = { onOpenBudget(data.month) },
                        onRetryBudget = { reloadNonce += 1 },
                        onHeaderStateChange = onHeaderStateChange,
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkLedgerLoadedContent(
    data: DarkLedgerMonthData,
    ledgerId: String,
    ledgerGenerationKey: Int,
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
) {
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
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "month-bar") {
            DarkLedgerMonthBar(
                month = data.month,
                previous = edges.previous,
                next = edges.next,
                canPickMonth = data.selectableMonths.isNotEmpty(),
                onPreviousMonth = onPreviousMonth,
                onNextMonth = onNextMonth,
                onOpenMonthPicker = { showMonthPicker = true },
                progress = { collapseProgress.value },
            )
        }
        item(key = "summary") {
            DarkLedgerSummaryCard(
                data = data,
                onOpenBudget = onOpenBudget,
                onRetryBudget = onRetryBudget,
                ledgerId = ledgerId,
                ledgerGenerationKey = ledgerGenerationKey,
            )
        }
        if (data.isEmptyMonth) {
            item(key = "empty") {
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
        data.dayGroups.forEach { group ->
            item(key = "day-${group.date}") {
                Text(
                    text = "${group.label} · ${group.count} 笔",
                    color = DarkLedgerTheme.colors.muted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            items(group.items, key = { it.transactionId.value }) { item ->
                DarkLedgerSwipeRow(
                    item = item,
                    openRowId = swipeState.openRowId,
                    onOpenRowChange = { target ->
                        swipeState =
                            if (target == null) {
                                swipeState.collapse()
                            } else {
                                swipeState.open(target)
                            }
                    },
                    onRecategorize = { transactionId ->
                        swipeState = swipeState.collapse()
                        onOpenTransaction(transactionId)
                    },
                    onVoid = { transactionId ->
                        swipeState = swipeState.collapse()
                        onSwipeVoid(transactionId)
                    },
                    onClick = { onOpenTransaction(item.transactionId) },
                )
            }
        }
        if (data.nextCursor != null || loadingMore || loadMoreError != null) {
            item(key = "load-more") {
                DarkLedgerLoadMoreFooter(
                    loadingMore = loadingMore,
                    errorMessage = loadMoreError,
                    canLoadMore = data.nextCursor != null,
                    onLoadMore = onLoadMore,
                )
            }
        }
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
) {
    val colors = DarkLedgerTheme.colors
    val style = DarkLedgerTheme.style
    val masked = LocalAmountMask.current
    val shape = RoundedCornerShape(style.cardCornerRadius)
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
    val semantic =
        when (kind) {
            TransactionKind.ACCOUNT_TRANSFER -> LedgerAmountKind.Transfer
            TransactionKind.INCOME -> LedgerAmountKind.Income
            TransactionKind.EXPENSE -> LedgerAmountKind.Expense
            else -> null
        }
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
