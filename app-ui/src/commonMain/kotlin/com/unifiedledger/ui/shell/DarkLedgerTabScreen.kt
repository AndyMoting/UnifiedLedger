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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.monthStepEdges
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
) {
    val colors = DarkLedgerTheme.colors
    var requestedMonth by remember { mutableStateOf<YearMonth?>(null) }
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
                        onPreviousMonth = { requestedMonth = it },
                        onNextMonth = { requestedMonth = it },
                        onLoadMore = onLoadMore,
                        onOpenTransaction = onOpenTransaction,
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
    onLoadMore: () -> Unit,
    onOpenTransaction: (TransactionId) -> Unit,
) {
    val edges = monthStepEdges(data.month, data.currentMonth, data.selectableMonths)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 52.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "month-bar") {
            DarkLedgerMonthBar(
                month = data.month,
                previous = edges.previous,
                next = edges.next,
                onPreviousMonth = onPreviousMonth,
                onNextMonth = onNextMonth,
            )
        }
        item(key = "summary") {
            DarkLedgerSummaryCard(data = data)
        }
        if (data.isEmptyMonth) {
            item(key = "empty") {
                DarkLedgerEmptyCard(text = "这个月还没有记账")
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
}

@Composable
private fun DarkLedgerMonthBar(
    month: YearMonth,
    previous: YearMonth?,
    next: YearMonth?,
    onPreviousMonth: (YearMonth) -> Unit,
    onNextMonth: (YearMonth) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkMonthArrow(
            text = "<",
            contentDescription = "上一月",
            enabled = previous != null,
            onClick = { previous?.let(onPreviousMonth) },
        )
        Text(
            text = "${month.year}年${month.month.ordinal + 1}月",
            color = colors.ink,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        DarkMonthArrow(
            text = ">",
            contentDescription = "下一月",
            enabled = next != null,
            onClick = { next?.let(onNextMonth) },
        )
    }
}

@Composable
private fun DarkMonthArrow(
    text: String,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (enabled) colors.surface2 else colors.surface)
                .border(1.dp, colors.line2, CircleShape)
                .clickable(
                    enabled = enabled,
                    role = Role.Button,
                    onClickLabel = contentDescription,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (enabled) colors.ink else colors.faint,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkLedgerSummaryCard(data: DarkLedgerMonthData) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "本月收支",
            color = colors.muted,
            fontSize = 12.sp,
        )
        if (data.summaries.isEmpty()) {
            Text(
                text = "暂无月度数据",
                color = colors.muted,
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
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "${summary.currency.code} 结余",
            color = colors.muted,
            fontSize = 12.sp,
        )
        Text(
            text = summary.balanceText,
            color = if (summary.balanceMinorUnits < 0L) colors.red else colors.ink,
            fontSize = 26.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                text = "收入 ${summary.incomeText}",
                color = colors.ink2,
                fontSize = 12.sp,
            )
            Text(
                text = "支出 ${summary.expenseText}",
                color = colors.ink2,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun DarkBudgetProgressLine(budget: DarkBudgetProgress) {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = "预算进度",
            color = colors.muted,
            fontSize = 12.sp,
        )
        Text(
            text = "已用 ${budget.usedText} / 额度 ${budget.limitText}",
            color = if (budget.isOverspent) colors.red else colors.ink2,
            fontSize = 13.sp,
        )
        val overspentText = budget.overspentText
        if (overspentText != null) {
            Text(
                text = "已超支 $overspentText",
                color = colors.red,
                fontSize = 12.sp,
            )
        } else {
            val remainingText = budget.remainingText
            if (remainingText != null) {
                Text(
                    text = "剩余 $remainingText",
                    color = colors.muted,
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
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line, shape)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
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
                val badgeLine = darkEntryBadgeLine(item)
                if (badgeLine != null) {
                    Text(
                        text = badgeLine,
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
                            text = "${line.accountName} ${line.text}",
                            color = if (line.minorUnits < 0L) colors.red else colors.ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = item.kindLabel,
                color = colors.muted,
                fontSize = 11.sp,
            )
            Text(
                text = "统计 ${item.statisticsText}",
                color = colors.faint,
                fontSize = 11.sp,
            )
        }
    }
}

private fun darkEntryBadgeLine(item: DarkLedgerEntryItem): String? {
    val parts = ArrayList<String>()
    parts.addAll(item.categoryBadges)
    item.remainingBadgesText?.let(parts::add)
    if (item.hasUnclassified) parts.add("未分类")
    return if (parts.isEmpty()) null else parts.joinToString(" ")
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
                    text = "加载中…",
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

@Composable
private fun DarkLedgerEmptyCard(text: String) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line, shape)
                .padding(horizontal = 16.dp, vertical = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = colors.muted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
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
