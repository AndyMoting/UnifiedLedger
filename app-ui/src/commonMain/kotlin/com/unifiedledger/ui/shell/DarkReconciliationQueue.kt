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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.P408ReconciliationStatus
import com.unifiedledger.application.P801AccountReconciliationQueueRow
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.RECONCILIATION_OPEN_LEG_LABEL
import com.unifiedledger.ui.RECONCILIATION_TITLE
import com.unifiedledger.ui.reconciliationCheckedPartitionText
import com.unifiedledger.ui.reconciliationQueueEmptyText
import com.unifiedledger.ui.reconciliationStatusText
import com.unifiedledger.ui.reconciliationUncheckedPartitionText
import com.unifiedledger.ui.theme.DarkLedgerTheme

private const val DARK_RECONCILIATION_SUMMARY_EMPTY_MESSAGE = "暂无对账合计。"

@Composable
internal fun DarkReconciliationQueueTopBar(
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    dismissEnabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkBackButton(onClick = onDismiss, enabled = dismissEnabled)
        Spacer(Modifier.width(12.dp))
        Text(
            text = RECONCILIATION_TITLE,
            color = colors.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        DarkReconciliationActionButton(
            text = "刷新",
            onClick = onRefresh,
            modifier = Modifier.width(76.dp),
        )
    }
}

@Composable
internal fun DarkReconciliationQueueBody(
    controller: DarkReconciliationController,
    account: DarkAssetAccountItem,
    onOpenLeg: (P801AccountReconciliationQueueRow) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    var checkedExpanded by remember(controller) { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "rec-account") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = account.displayName,
                    color = colors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "${account.kindLabel} · ${account.currency.code}",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
        }
        item(key = "rec-summary") {
            DarkReconciliationSummaryCard(controller = controller)
        }
        val summaryError = controller.summaryError
        if (summaryError != null) {
            item(key = "rec-rows-error") {
                DarkReconciliationNotice(text = summaryError, isError = true)
            }
        }
        when {
            controller.loading && controller.rows.isEmpty() ->
                item(key = "rec-loading") {
                    DarkReconciliationMessage("正在读取待对账列表…")
                }
            controller.rowsError != null && controller.rows.isEmpty() ->
                item(key = "rec-queue-error") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DarkReconciliationNotice(text = controller.rowsError.orEmpty(), isError = true)
                        DarkReconciliationActionButton(text = "重试", onClick = onRetry)
                    }
                }
            !controller.loading && controller.isEmptyQueue ->
                item(key = "rec-empty") {
                    DarkReconciliationMessage(reconciliationQueueEmptyText())
                }
            else -> {
                val uncheckedRows = controller.rows.filter { row -> row.status != P408ReconciliationStatus.CHECKED }
                val checkedRows = controller.rows.filter { row -> row.status == P408ReconciliationStatus.CHECKED }
                item(key = "rec-unchecked-title") {
                    Text(
                        text = reconciliationUncheckedPartitionText(uncheckedRows.size),
                        color = colors.muted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                items(uncheckedRows, key = { row -> "unchecked-${row.postingId.value}" }) { row ->
                    DarkReconciliationRow(row = row, onClick = { onOpenLeg(row) })
                }
                if (checkedRows.isNotEmpty()) {
                    item(key = "rec-checked-toggle") {
                        val shape = RoundedCornerShape(12.dp)
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clip(shape)
                                    .background(colors.surface2)
                                    .border(1.dp, colors.line2, shape)
                                    .clickable(role = Role.Button) { checkedExpanded = !checkedExpanded }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = reconciliationCheckedPartitionText(checkedRows.size, checkedExpanded),
                                color = colors.ink2,
                                fontSize = 12.sp,
                            )
                        }
                    }
                    if (checkedExpanded) {
                        items(checkedRows, key = { row -> "checked-${row.postingId.value}" }) { row ->
                            DarkReconciliationRow(row = row, onClick = { onOpenLeg(row) })
                        }
                    }
                }
                if (controller.rowsError != null) {
                    item(key = "rec-rows-inline-error") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            DarkReconciliationNotice(text = controller.rowsError.orEmpty(), isError = true)
                            DarkReconciliationActionButton(text = "重试读取列表", onClick = onRetry)
                        }
                    }
                }
                if (controller.nextCursor != null || controller.loadingMore || controller.loadMoreError != null) {
                    item(key = "rec-footer") {
                        DarkReconciliationQueueFooter(controller = controller, onLoadMore = onLoadMore)
                    }
                }
            }
        }
    }
}

@Composable
private fun DarkReconciliationSummaryCard(controller: DarkReconciliationController) {
    val colors = DarkLedgerTheme.colors
    val amountMasked = LocalAppearancePreferences.current.amountMasked()
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "对账合计",
            color = colors.muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        if (controller.summaryError != null) {
            Text(
                text = controller.summaryError.orEmpty(),
                color = colors.signal,
                fontSize = 13.sp,
            )
            return@Column
        }
        val rows = controller.summaryRows
        if (rows.isEmpty()) {
            Text(
                text = if (controller.loading) "正在读取对账合计…" else DARK_RECONCILIATION_SUMMARY_EMPTY_MESSAGE,
                color = colors.muted,
                fontSize = 13.sp,
            )
            return@Column
        }
        rows.forEach { row ->
            val amountText =
                darkReconciliationSummaryAmountDisplayText(
                    totalMinorUnits = row.totalMinorUnits,
                    currency = row.currency,
                    masked = amountMasked,
                )
            val countText = row.rowCount?.let { count -> "$count 条" } ?: "—"
            Text(
                text = "${row.currency.code} · ${reconciliationStatusText(row.status)} · $amountText · $countText",
                color = if (row.status == P408ReconciliationStatus.CHECKED) colors.ink else colors.ink2,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun DarkReconciliationRow(
    row: P801AccountReconciliationQueueRow,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val amountMasked = LocalAppearancePreferences.current.amountMasked()
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line, shape)
                .clickable(
                    role = Role.Button,
                    onClickLabel = RECONCILIATION_OPEN_LEG_LABEL,
                    onClick = onClick,
                ).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = darkReconciliationQueueRowDisplayText(row, amountMasked),
            color = colors.ink,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun DarkReconciliationQueueFooter(
    controller: DarkReconciliationController,
    onLoadMore: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        controller.loadMoreError?.let { error ->
            Text(
                text = error,
                color = colors.signal,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
        }
        when {
            controller.loadingMore -> {
                Text(
                    text = "正在加载更多…",
                    color = colors.muted,
                    fontSize = 13.sp,
                )
            }
            controller.nextCursor != null -> {
                DarkReconciliationActionButton(
                    text = if (controller.loadMoreError != null) "重试" else "加载更多",
                    onClick = onLoadMore,
                )
            }
        }
    }
}
