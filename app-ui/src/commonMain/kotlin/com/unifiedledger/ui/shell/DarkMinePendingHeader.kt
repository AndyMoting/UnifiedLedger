package com.unifiedledger.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkFormatChipRow(
    formats: List<DarkImportFormatOption>,
    selectedFormatId: ImportFormatId?,
    onSelect: (ImportFormatId) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            formats.forEach { option ->
                DarkChip(
                    text = option.label,
                    selected = option.formatId == selectedFormatId,
                    enabled = option.available,
                    onClick = { onSelect(option.formatId) },
                )
            }
        }
        emptyList<DarkImportFormatOption>().forEach { option ->
            DarkChip(
                text = option.label,
                selected = option.formatId == selectedFormatId,
                enabled = option.available,
                onClick = { onSelect(option.formatId) },
            )
        }
    }
}

@Composable
internal fun DarkPendingHeader(
    count: Int,
    readyCount: Int,
    loading: Boolean,
    busy: Boolean,
    onConfirmAll: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "待确认明细（$count）",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        if (readyCount > 0) {
            Text(
                text = "一键确认（$readyCount 笔）",
                color = if (loading || busy) colors.faint else colors.accentText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !loading && !busy, role = Role.Button, onClick = onConfirmAll)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        Text(
            text = if (loading) "读取中…" else "刷新",
            color = if (loading) colors.faint else colors.accentText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !loading, role = Role.Button, onClick = onRefresh)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}
