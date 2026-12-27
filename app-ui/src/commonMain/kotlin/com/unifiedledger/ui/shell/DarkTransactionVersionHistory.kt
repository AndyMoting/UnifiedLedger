package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkVersionHistoryCard(
    detail: DarkTransactionDetailData,
    onRetry: (() -> Unit)? = null,
) {
    val colors = DarkLedgerTheme.colors
    val items = detail.versionHistory
    val shape = RoundedCornerShape(18.dp)
    var expanded by remember(detail.transactionId, items.size) { mutableStateOf(items.size > 1) }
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
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(
                        enabled = items.isNotEmpty(),
                        role = Role.Button,
                        onClick = { expanded = !expanded },
                    ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "版本历史",
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            if (items.isNotEmpty()) {
                Text(
                    text = if (expanded) "收起 · 共 ${items.size} 个版本" else "展开 · 共 ${items.size} 个版本",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
        }
        if (expanded) {
            items.forEach { item -> DarkVersionHistoryRow(item = item) }
        }
        detail.versionHistoryError?.let { error ->
            Text(
                text = error,
                color = colors.signal,
                fontSize = 12.sp,
            )
            if (onRetry != null) {
                DarkDetailActionButton(
                    text = DARK_DETAIL_SECTION_RETRY_TEXT,
                    enabled = true,
                    primary = false,
                    onClick = onRetry,
                )
            }
        }
    }
}

@Composable
internal fun DarkVersionHistoryRow(item: DarkVersionHistoryItem) {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "版本 ${item.versionNumber}" + if (item.isCurrent) " · 当前版本" else "",
            color = if (item.isCurrent) colors.accentText else colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = "发生 ${item.occurredAtText} · 统计 ${item.statisticsAtText}",
            color = colors.muted,
            fontSize = 11.sp,
        )
        Text(
            text = "备注：${item.noteText?.takeIf { it.isNotBlank() } ?: "无"}",
            color = colors.muted,
            fontSize = 11.sp,
        )
    }
}
