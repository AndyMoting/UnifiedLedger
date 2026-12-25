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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalAppearanceMode
import com.unifiedledger.ui.MonthStepEdges
import com.unifiedledger.ui.isDarkAppearance
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.datetime.YearMonth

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
) {
    val colors = DarkLedgerTheme.colors
    var reloadNonce by remember { mutableStateOf(0) }
    var monthData by remember { mutableStateOf<DarkLedgerMonthData?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var loadingMore by remember { mutableStateOf(false) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(readGateway, dataVersion, requestedMonth, reloadNonce) {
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
                .background(colors.bg),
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
                        loadingMore = loadingMore,
                        loadMoreError = loadMoreError,
                        onPreviousMonth = onRequestedMonthChange,
                        onNextMonth = onRequestedMonthChange,
                        onSelectMonth = onRequestedMonthChange,
                        onLoadMore = onLoadMore,
                        onOpenTransaction = onOpenTransaction,
                        onOpenRecycleBin = onOpenRecycleBin,
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkLedgerLoadedContent(
    data: DarkLedgerMonthData,
    loadingMore: Boolean,
    loadMoreError: String?,
    onPreviousMonth: (YearMonth) -> Unit,
    onNextMonth: (YearMonth) -> Unit,
    onSelectMonth: (YearMonth) -> Unit,
    onLoadMore: () -> Unit,
    onOpenTransaction: (TransactionId) -> Unit,
    onOpenRecycleBin: (() -> Unit)?,
) {
    var showMonthPicker by remember { mutableStateOf(false) }
    val edges = darkAdjacentMonthEdges(data.month, data.selectableMonths)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 52.dp, bottom = 112.dp),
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
                onOpenRecycleBin = onOpenRecycleBin,
            )
        }
        item(key = "summary") {
            DarkLedgerSummaryCard(data = data)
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
                DarkLedgerEntryRow(
                    item = item,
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
    onOpenRecycleBin: (() -> Unit)?,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkMonthArrow(
            icon = DarkShellIcons.Back,
            contentDescription = "上一月",
            enabled = previous != null,
            onClick = { previous?.let(onPreviousMonth) },
        )
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(
                        enabled = canPickMonth,
                        role = Role.Button,
                        onClickLabel = "选择月份",
                        onClick = onOpenMonthPicker,
                    ),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = darkMonthPickerLabel(month),
                    color = if (canPickMonth) colors.ink else colors.muted,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                if (darkMonthPickerShowsDropdownAffordance(canPickMonth)) {
                    Icon(
                        imageVector = DarkShellIcons.ChevronDown,
                        contentDescription = null,
                        tint = colors.muted,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        DarkMonthArrow(
            icon = DarkShellIcons.ChevronRight,
            contentDescription = "下一月",
            enabled = next != null,
            onClick = { next?.let(onNextMonth) },
        )
        if (onOpenRecycleBin != null) {
            Spacer(Modifier.size(4.dp))
            DarkLedgerRecycleBinButton(onClick = onOpenRecycleBin)
        }
    }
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
                .size(40.dp)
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
private fun DarkLedgerRecycleBinButton(onClick: () -> Unit) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(colors.surface2)
                .clickable(
                    role = Role.Button,
                    onClickLabel = "回收站",
                    onClick = onClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = DarkLedgerTrashIcon,
            contentDescription = "回收站",
            tint = colors.muted,
            modifier = Modifier.size(18.dp),
        )
    }
}

private val DarkLedgerTrashIcon: ImageVector by lazy {
    ImageVector
        .Builder(
            name = "DarkLedger.Trash",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            addPath(
                pathData = addPathNodes("M5 7h14M10 4.5h4M7 7l1 12.5h8L17 7M10 11v5M14 11v5"),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
}

@Composable
private fun DarkLedgerSummaryCard(data: DarkLedgerMonthData) {
    val colors = DarkLedgerTheme.colors
    val style = DarkLedgerTheme.style
    val shape = RoundedCornerShape(style.cardCornerRadius)
    val dark = isDarkAppearance(LocalAppearanceMode.current)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(
                    if (dark) {
                        Modifier
                    } else {
                        Modifier.shadow(
                            elevation = 6.dp,
                            shape = shape,
                            clip = false,
                            ambientColor = Color(0x1F3A2E1E),
                            spotColor = Color(0x1F3A2E1E),
                        )
                    },
                )
                .clip(shape)
                .background(colors.heroBg)
                .then(
                    when {
                        style.cardBorderWidth > 0.dp -> Modifier.border(style.cardBorderWidth, colors.line2, shape)
                        dark -> Modifier.border(1.dp, colors.line, shape)
                        else -> Modifier
                    },
                )
                .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "本月收支",
                color = colors.heroMuted,
                fontSize = 12.sp,
            )
            PrivacyEyeInlineIcon()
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
                DarkCurrencySummaryBlock(summary = summary)
            }
        }
        data.budgetProgress?.let { budget ->
            DarkBudgetProgressLine(budget = budget)
        }
    }
}

@Composable
private fun DarkCurrencySummaryBlock(summary: DarkMonthlyCurrencySummary) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    val tabularStyle = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "${summary.currency.code} 结余",
            color = colors.heroMuted,
            fontSize = 12.sp,
        )
        QuietAmountText(
            minorUnits = summary.balanceMinorUnits,
            precision = summary.currency.precision,
            currencyCode = summary.currency.code,
            masked = masked,
            integerFontSize = 34.sp,
            decimalFontSize = 23.sp,
            color = colors.heroInk,
            decimalColor = colors.heroMuted,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Text(
                text = "收入 ${darkDisplayAmount(summary.incomeText, masked)}",
                color = colors.green,
                style = tabularStyle,
                fontSize = 12.sp,
            )
            Text(
                text = "支出 ${darkDisplayAmount(summary.expenseText, masked)}",
                color = colors.red,
                style = tabularStyle,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun DarkBudgetProgressLine(budget: DarkBudgetProgress) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    val tabularStyle = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = "预算进度",
            color = colors.heroMuted,
            fontSize = 12.sp,
        )
        Text(
            text =
                "已用 ${darkDisplayAmount(budget.usedText, masked)} / " +
                    "额度 ${darkDisplayAmount(budget.limitText, masked)}",
            color = if (budget.isOverspent) colors.red else colors.heroInk,
            style = tabularStyle,
            fontSize = 13.sp,
        )
        val overspentText = budget.overspentText
        if (overspentText != null) {
            Text(
                text = "已超支 ${darkDisplayAmount(overspentText, masked)}",
                color = colors.red,
                style = tabularStyle,
                fontSize = 12.sp,
            )
        } else {
            val remainingText = budget.remainingText
            if (remainingText != null) {
                Text(
                    text = "剩余 ${darkDisplayAmount(remainingText, masked)}",
                    color = colors.heroMuted,
                    style = tabularStyle,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun DarkLedgerEntryRow(
    item: DarkLedgerEntryItem,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val style = DarkLedgerTheme.style
    val masked = LocalAmountMask.current
    val shape = RoundedCornerShape(style.cardCornerRadius)
    val subtitle = darkEntrySubtitleLine(item)
    val tabularStyle = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .then(
                    if (style.cardBorderWidth > 0.dp) {
                        Modifier.border(style.cardBorderWidth, colors.line2, shape)
                    } else {
                        Modifier
                    },
                ).clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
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
                            color =
                                when {
                                    line.minorUnits > 0L -> colors.green
                                    line.minorUnits < 0L -> colors.red
                                    else -> colors.ink
                                },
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
                color = colors.signal,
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
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            Modifier
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, colors.line2, shape)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 18.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = colors.accentText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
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
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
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
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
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
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .padding(horizontal = 20.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = text,
            color = colors.muted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
        if (latestMonthText != null) {
            Text(
                text = latestMonthText,
                color = colors.ink2,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
            )
        }
        if (actionText != null && onAction != null) {
            DarkLedgerPillButton(text = actionText, onClick = onAction)
        }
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
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            color = colors.ink2,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        DarkLedgerPillButton(text = "重试", onClick = onRetry)
    }
}
