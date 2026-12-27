package com.unifiedledger.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.datetime.YearMonth
import ui.feice.mochi.basic.MochiHorizontalDivider

/** Section-local retryable error rendered inside one card without touching the loaded detail. */
@Composable
internal fun DarkDetailSectionError(
    message: String,
    onRetry: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = message,
            color = colors.signal,
            fontSize = 12.sp,
        )
        DarkDetailActionButton(
            text = DARK_DETAIL_SECTION_RETRY_TEXT,
            enabled = true,
            primary = false,
            onClick = onRetry,
        )
    }
}

@Composable
private fun DarkDetailCollapsibleCard(
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    QuietTonalCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            if (summary.isNotBlank()) {
                Text(
                    text = summary,
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
            Spacer(Modifier.width(2.dp))
            Icon(
                imageVector = if (expanded) DarkShellIcons.ChevronDown else DarkShellIcons.ChevronRight,
                contentDescription = null,
                tint = colors.muted,
                modifier = Modifier.size(16.dp),
            )
        }
        if (expanded) {
            MochiHorizontalDivider(color = colors.line)
            content()
        }
    }
}

/** Factual timeline: version rows first, then only authorized relations carrying a real time. */
@Composable
internal fun DarkDetailTimelineCard(
    detail: DarkTransactionDetailData,
    receipt: DarkDetailReceipt,
    onRetry: () -> Unit,
    onOpenRelated: (TransactionId) -> Unit,
    navigationEnabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    val error = detail.versionHistoryError
    QuietTonalCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = "事实时间线",
            color = colors.ink,
            style = DarkLedgerTheme.textStyles.titleSmall,
        )
        if (receipt.timeline.isEmpty() && error == null) {
            Text(
                text = "暂无时间线记录",
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        receipt.timeline.forEach { event ->
            DarkTimelineEventRow(event = event, onOpenRelated = onOpenRelated, navigationEnabled = navigationEnabled)
        }
        if (error != null) {
            DarkDetailSectionError(message = error, onRetry = onRetry)
        }
    }
}

@Composable
private fun DarkTimelineEventRow(
    event: DarkTimelineEvent,
    onOpenRelated: (TransactionId) -> Unit,
    navigationEnabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    val target = event.target
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = event.title + if (event.isCurrentVersion) " · 当前" else "",
                color = colors.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            if (target != null) {
                val targetModifier =
                    if (navigationEnabled) {
                        Modifier
                            .clip(RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius))
                            .clickable(role = Role.Button, onClick = { onOpenRelated(target.transactionId) })
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    } else {
                        Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    }
                Text(
                    text = event.targetText,
                    color = if (navigationEnabled) colors.accentText else colors.faint,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = targetModifier,
                )
            } else {
                Text(
                    text = DARK_DETAIL_EVENT_NOT_NAVIGABLE_TEXT,
                    color = colors.faint,
                    fontSize = 11.sp,
                )
            }
        }
        Text(
            text = event.timeText,
            color = if (event.timeMissing) colors.amber else colors.muted,
            fontSize = 11.sp,
        )
        event.noteText?.let { note ->
            Text(
                text = "备注：$note",
                color = colors.muted,
                fontSize = 11.sp,
            )
        }
        Text(
            text = "依据：${event.evidenceText}",
            color = colors.faint,
            fontSize = 11.sp,
        )
    }
}

@Composable
internal fun DarkDetailRelatedSection(
    records: List<DarkRelatedRecord>,
    loading: Boolean,
    error: String?,
    wired: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onRetry: () -> Unit,
    onOpenRelated: (TransactionId) -> Unit,
    navigationEnabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    val summary =
        when {
            loading -> "读取中…"
            error != null -> "读取失败"
            records.isNotEmpty() -> "${records.size} 条"
            else -> "暂无"
        }
    DarkDetailCollapsibleCard(
        title = DARK_DETAIL_RELATED_TITLE,
        summary = summary,
        expanded = expanded,
        onToggle = onToggle,
    ) {
        when {
            loading -> {
                Text(
                    text = DARK_DETAIL_RELATED_LOADING_TEXT,
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
            error != null -> {
                DarkDetailSectionError(message = error, onRetry = onRetry)
            }
            records.isEmpty() -> {
                Text(
                    text = if (wired) DARK_DETAIL_RELATED_EMPTY_TEXT else DARK_DETAIL_RELATED_UNWIRED_TEXT,
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
            else -> {
                records.forEach { record ->
                    DarkRelatedRecordRow(record = record, onOpenRelated = onOpenRelated, navigationEnabled = navigationEnabled)
                }
            }
        }
    }
}

@Composable
private fun DarkRelatedRecordRow(
    record: DarkRelatedRecord,
    onOpenRelated: (TransactionId) -> Unit,
    navigationEnabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    val targetId = record.targetTransactionId
    val clickModifier =
        if (targetId != null && navigationEnabled) {
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius))
                .clickable(role = Role.Button, onClick = { onOpenRelated(targetId) })
                .padding(vertical = 4.dp)
        } else {
            Modifier.fillMaxWidth().padding(vertical = 4.dp)
        }
    Column(
        modifier = clickModifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = record.title,
                color = colors.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = record.targetText,
                color = if (record.navigable) colors.accentText else colors.faint,
                fontSize = 11.sp,
            )
        }
        Text(
            text = record.timeText,
            color = if (record.timeMissing) colors.amber else colors.muted,
            fontSize = 11.sp,
        )
        record.noteText?.let { note ->
            Text(
                text = "备注：$note",
                color = colors.muted,
                fontSize = 11.sp,
            )
        }
        Text(
            text = "依据：${record.evidenceSource.label} · ${record.evidenceLabel}",
            color = colors.faint,
            fontSize = 11.sp,
        )
    }
}

@Composable
internal fun DarkDetailMerchantHistorySection(
    merchantId: MerchantId?,
    merchantName: String?,
    controller: DarkDetailMerchantHistoryController,
    month: YearMonth?,
    currentTransactionId: TransactionId,
    expanded: Boolean,
    onToggle: () -> Unit,
    onRetryHistory: () -> Unit,
    onLoadMore: () -> Unit,
    onRetryAccumulation: () -> Unit,
    onOpenTransaction: (TransactionId) -> Unit,
    navigationEnabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current || LocalAppearancePreferences.current.amountMasked()
    val rows =
        if (merchantId != null) {
            darkDetailMerchantHistoryRows(
                entries = controller.entries,
                merchantId = merchantId,
                masked = masked,
                currentTransactionId = currentTransactionId,
            )
        } else {
            emptyList()
        }
    val summary =
        when {
            merchantId == null -> "未关联商家"
            controller.loading && controller.entries.isEmpty() -> "读取中…"
            controller.failure != null -> "读取失败"
            else -> darkDetailMerchantHistorySummaryText(rows.size, masked)
        }
    DarkDetailCollapsibleCard(
        title =
            DARK_DETAIL_MERCHANT_HISTORY_TITLE +
                if (merchantName != null) " · $merchantName" else "",
        summary = summary,
        expanded = expanded,
        onToggle = onToggle,
    ) {
        if (merchantId == null) {
            Text(
                text = DARK_DETAIL_MERCHANT_HISTORY_NO_MERCHANT_TEXT,
                color = colors.muted,
                fontSize = 12.sp,
            )
        } else {
            DarkDetailMerchantAccumulationBlock(
                controller = controller,
                month = month,
                masked = masked,
                onRetry = onRetryAccumulation,
            )
            MochiHorizontalDivider(color = colors.line)
            Text(
                text = "历史记录 · $DARK_DETAIL_MERCHANT_HISTORY_ALL_TIME_TEXT",
                color = colors.ink2,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            when {
                controller.loading && controller.entries.isEmpty() -> {
                    Text(
                        text = DARK_DETAIL_MERCHANT_HISTORY_LOADING_TEXT,
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                }
                controller.failure != null -> {
                    DarkDetailSectionError(
                        message = controller.failure.orEmpty(),
                        onRetry = onRetryHistory,
                    )
                }
                rows.isEmpty() -> {
                    Text(
                        text = DARK_DETAIL_MERCHANT_HISTORY_EMPTY_TEXT,
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                }
                else -> {
                    if (controller.totalCount != null) {
                        Text(
                            text = darkDetailMerchantHistoryCountText(rows.size, controller.totalCount, masked),
                            color = colors.muted,
                            fontSize = 11.sp,
                        )
                    }
                    rows.forEach { row ->
                        DarkDetailMerchantHistoryRowView(
                            row = row,
                            onClick = { onOpenTransaction(row.transactionId) },
                            navigationEnabled = navigationEnabled,
                        )
                    }
                }
            }
            controller.loadMoreFailure?.let { message ->
                Text(
                    text = message,
                    color = colors.signal,
                    fontSize = 12.sp,
                )
            }
            if (controller.nextCursor != null) {
                DarkSecondaryButton(
                    text =
                        if (controller.loadingMore) {
                            DARK_DETAIL_MERCHANT_HISTORY_LOADING_MORE_TEXT
                        } else {
                            DARK_DETAIL_MERCHANT_HISTORY_LOAD_MORE_TEXT
                        },
                    enabled = !controller.loadingMore,
                    onClick = onLoadMore,
                )
            }
        }
    }
}

@Composable
private fun DarkDetailMerchantAccumulationBlock(
    controller: DarkDetailMerchantHistoryController,
    month: YearMonth?,
    masked: Boolean,
    onRetry: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    if (month == null) {
        Text(
            text = DARK_DETAIL_MERCHANT_ACCUMULATION_MISSING_MONTH_TEXT,
            color = colors.muted,
            fontSize = 12.sp,
        )
        return
    }
    Text(
        text = darkDetailMerchantAccumulationTitle(month),
        color = colors.ink2,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
    )
    val failure = controller.accumulationFailure
    val loaded = controller.accumulation
    when {
        failure != null -> {
            DarkDetailSectionError(message = failure, onRetry = onRetry)
        }
        loaded == null -> {
            Text(
                text = DARK_DETAIL_MERCHANT_ACCUMULATION_LOADING_TEXT,
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        else -> {
            if (masked) {
                Text(
                    text = DARK_DETAIL_MERCHANT_ACCUMULATION_MASKED_TEXT,
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            } else {
                val lines = darkDetailMerchantAccumulationLines(loaded, masked = false)
                if (lines.isEmpty()) {
                    Text(
                        text = DARK_SEARCH_MERCHANT_MONTH_EMPTY_TEXT,
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                } else {
                    lines.forEach { line ->
                        Text(
                            text = line,
                            color = colors.ink,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Text(
                        text = "共 ${loaded.transactionCount} 笔交易",
                        color = colors.muted,
                        fontSize = 11.sp,
                    )
                }
                Text(
                    text = darkDetailMerchantAccumulationDisclosure(loaded),
                    color = colors.muted,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun DarkDetailMerchantHistoryRowView(
    row: DarkDetailMerchantHistoryRow,
    onClick: () -> Unit,
    navigationEnabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    val clickModifier =
        if (darkDetailMerchantHistoryRowClickable(row.isCurrentTransaction, navigationEnabled)) {
            Modifier.clickable(role = Role.Button, onClick = onClick)
        } else {
            Modifier
        }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius))
                .then(clickModifier)
                .padding(vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = row.title,
                color = colors.ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            if (row.isCurrentTransaction) {
                Text(
                    text = "当前",
                    color = colors.accentText,
                    fontSize = 11.sp,
                )
            }
        }
        if (row.timeText.isNotBlank()) {
            Text(
                text = row.timeText,
                color = colors.muted,
                fontSize = 11.sp,
            )
        }
        if (row.amountLines.isEmpty()) {
            row.amountAbsenceText?.let { absence ->
                Text(
                    text = absence,
                    color = colors.faint,
                    fontSize = 12.sp,
                )
            }
        } else {
            row.amountLines.forEach { line ->
                Text(
                    text = line,
                    color = colors.ink2,
                    fontSize = 12.sp,
                )
            }
        }
    }
}
