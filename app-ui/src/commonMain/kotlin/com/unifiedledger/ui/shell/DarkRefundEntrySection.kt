package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.ManualRefundCandidate
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.refundCandidateRowText
import com.unifiedledger.ui.theme.DarkLedgerTheme

internal const val REFUND_CANDIDATE_PAGE_SIZE = 20

@Composable
internal fun DarkRefundSection(
    selectedCandidate: ManualRefundCandidate?,
    selectedTransactionId: String?,
    candidates: List<ManualRefundCandidate>,
    hasMore: Boolean,
    loading: Boolean,
    loaded: Boolean,
    error: String?,
    pickerExpanded: Boolean,
    onTogglePicker: () -> Unit,
    onSelectCandidate: (ManualRefundCandidate) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAppearancePreferences.current.amountMasked()

    fun refundRowText(candidate: ManualRefundCandidate): String {
        val raw = refundCandidateRowText(candidate)
        return if (masked) maskAmountText(raw) else raw
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "原支出",
            color = colors.muted,
            fontSize = 12.sp,
        )
        val selectedText =
            when {
                selectedCandidate != null -> refundRowText(selectedCandidate)
                selectedTransactionId != null -> "已选原交易（不在当前页，可加载更多）"
                else -> "请选择原支出"
            }
        val shape = RoundedCornerShape(12.dp)
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(colors.surface2)
                    .border(1.dp, colors.line2, shape)
                    .clickable(role = Role.Button, onClick = onTogglePicker)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = selectedText,
                color = if (selectedTransactionId != null) colors.ink else colors.faint,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (pickerExpanded) "收起" else "选择",
                color = colors.accentText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        if (pickerExpanded) {
            when {
                loading && candidates.isEmpty() ->
                    Text(
                        text = "正在读取可退交易…",
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                error != null && candidates.isEmpty() -> {
                    Text(text = error, color = colors.signal, fontSize = 12.sp)
                    DarkEntryActionText(text = "重试", enabled = !loading, onClick = onRetry)
                }
                loaded && candidates.isEmpty() ->
                    Text(
                        text = "暂无可退交易",
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 150.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(candidates, key = { it.transactionId.value }) { candidate ->
                            val selected = candidate.transactionId.value == selectedTransactionId
                            val rowShape = RoundedCornerShape(10.dp)
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(rowShape)
                                        .background(if (selected) colors.accentSoft else colors.surface2)
                                        .border(1.dp, if (selected) colors.accent else colors.line2, rowShape)
                                        .clickable(role = Role.Button, onClick = { onSelectCandidate(candidate) })
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    text = refundRowText(candidate),
                                    color = if (selected) colors.accentText else colors.ink,
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (hasMore) {
                        DarkEntryActionText(text = if (loading) "正在加载更多…" else "加载更多", enabled = !loading, onClick = onLoadMore)
                    }
                    if (error != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = error,
                                color = colors.signal,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f),
                            )
                            DarkEntryActionText(text = "重试", enabled = !loading, onClick = onRetry)
                        }
                    }
                }
            }
        }
    }
}
