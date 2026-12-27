package com.unifiedledger.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.datetime.LocalDate

/** One day header row: date label, whole-day snapshot net expense and (when complete) count. */
@Composable
internal fun DarkLedgerDayHeaderRow(
    header: DarkLedgerDayHeader,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val tabularStyle = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {}
                .padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = header.label,
            color = colors.ink2,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        header.netExpenseText?.let { netExpense ->
            Text(
                text = netExpense,
                color = colors.muted,
                style = tabularStyle,
                fontSize = 12.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        if (header.netExpenseText == null) Spacer(Modifier.weight(1f))
        header.countText?.let { count ->
            Text(
                text = count,
                color = colors.muted,
                style = tabularStyle,
                fontSize = 12.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Renders one item of the single flow list: day header or swipeable entry row. */
@Composable
internal fun DarkLedgerFlowRow(
    flowItem: DarkLedgerFlowItem,
    swipeState: DarkLedgerSwipeState,
    onOpenRowChange: (String?) -> Unit,
    onRecategorize: (TransactionId) -> Unit,
    onVoid: (TransactionId) -> Unit,
    onOpenTransaction: (TransactionId) -> Unit,
) {
    when (flowItem) {
        is DarkLedgerFlowItem.DayHeader -> DarkLedgerDayHeaderRow(header = flowItem.header)
        is DarkLedgerFlowItem.Entry ->
            Box(
                modifier =
                    Modifier.fillMaxWidth().padding(
                        bottom = if (flowItem.edge == DarkLedgerFlowCardEdge.LAST || flowItem.edge == DarkLedgerFlowCardEdge.SINGLE) 12.dp else 0.dp,
                    ),
            ) {
                DarkLedgerSwipeRow(
                    item = flowItem.item,
                    openRowId = swipeState.openRowId,
                    onOpenRowChange = onOpenRowChange,
                    onRecategorize = { transactionId ->
                        onRecategorize(transactionId)
                    },
                    onVoid = { transactionId ->
                        onVoid(transactionId)
                    },
                    onClick = { onOpenTransaction(flowItem.item.transactionId) },
                    edge = flowItem.edge,
                )
            }
    }
}

/** "今天还没记账" empty state with the existing quick-entry trigger (definitely-empty only). */
@Composable
internal fun DarkLedgerTodayEmptyCard(
    date: LocalDate,
    today: LocalDate,
    onOpenQuickEntry: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    QuietTonalCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = darkFocusedDayEmptyTitle(date, today),
                color = colors.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = if (date == today) "今天还没有流水，记一笔后会出现在这里。" else "这一天还没有流水，记一笔后会出现在这里。",
                color = colors.muted,
                fontSize = 12.sp,
            )
            if (onOpenQuickEntry != null) {
                QuietSurfaceButton(
                    text = "记一笔",
                    onClick = onOpenQuickEntry,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * B06-12-03 focused day flow shown when Today is not in the loaded month pages: one bounded
 * whole-day read, keeping the month list state (scroll anchor) untouched behind it.
 */
@Composable
internal fun DarkFocusedDayFlow(
    date: LocalDate,
    today: LocalDate,
    state: DarkFocusedDayState,
    data: DarkLedgerMonthData,
    masked: Boolean,
    swipeState: DarkLedgerSwipeState,
    onOpenRowChange: (String?) -> Unit,
    onRecategorize: (TransactionId) -> Unit,
    onVoid: (TransactionId) -> Unit,
    onOpenTransaction: (TransactionId) -> Unit,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenQuickEntry: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = LocalDockClearance.current),
        verticalArrangement = Arrangement.Top,
    ) {
        item(key = "focused-day-back") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier
                            .clickable(role = Role.Button, onClickLabel = "返回本月流水", onClick = onBack)
                            .padding(vertical = 6.dp),
                ) {
                    Text(
                        text = "返回本月流水",
                        color = colors.accentText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = if (date == today) "今天 · ${darkDateRulerPreviewLabel(date)}" else darkDateRulerPreviewLabel(date),
                    color = colors.ink2,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        when (state) {
            DarkFocusedDayState.None -> Unit
            is DarkFocusedDayState.Loading ->
                item(key = "focused-day-loading") {
                    QuietTonalCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp)) {
                        Text(
                            text = "正在读取当天流水…",
                            color = colors.muted,
                            fontSize = 13.sp,
                        )
                    }
                }
            is DarkFocusedDayState.Empty ->
                item(key = "focused-day-empty") {
                    DarkLedgerTodayEmptyCard(date = date, today = today, onOpenQuickEntry = onOpenQuickEntry)
                }
            is DarkFocusedDayState.Failed ->
                item(key = "focused-day-failed") {
                    QuietTonalCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = state.message,
                                color = colors.signalText,
                                fontSize = 13.sp,
                            )
                            QuietSurfaceButton(text = "重试", onClick = onRetry, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            is DarkFocusedDayState.Loaded -> {
                val flowItems = darkBuildLedgerFlowItems(state.items, data.daySummaries, masked)
                items(items = flowItems, key = { flowItem -> flowItem.key }) { flowItem ->
                    DarkLedgerFlowRow(
                        flowItem = flowItem,
                        swipeState = swipeState,
                        onOpenRowChange = onOpenRowChange,
                        onRecategorize = onRecategorize,
                        onVoid = onVoid,
                        onOpenTransaction = onOpenTransaction,
                    )
                }
                if (state.nextCursor != null || state.loadingMore || state.loadMoreError != null) {
                    item(key = "focused-day-load-more") {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            state.loadMoreError?.let { message ->
                                Text(
                                    text = message,
                                    color = colors.signalText,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            when {
                                state.loadingMore ->
                                    Text(
                                        text = "正在加载更多…",
                                        color = colors.muted,
                                        fontSize = 13.sp,
                                    )
                                state.loadMoreError != null || state.nextCursor != null ->
                                    QuietSurfaceButton(
                                        text = if (state.loadMoreError != null) "重试" else "加载更多",
                                        onClick = onLoadMore,
                                    )
                            }
                        }
                    }
                }
            }
        }
    }
}
