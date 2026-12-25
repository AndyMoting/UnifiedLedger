package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkNonSelectableHeader(
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surface2)
                .clickable(role = Role.Button, onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (expanded) "收起不可入账明细（$count）" else "展开不可入账明细（$count）",
            color = colors.ink2,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun DarkPreviewNonSelectableCard(item: DarkImportCandidateItem) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(DarkLedgerTheme.style.cardCornerRadius)
    val masked = LocalAmountMask.current
    val signed = formatDarkPreviewSignedAmount(item.amountText, item.row.directionToken, item.usesIncomeCategory)
    val amountDisplay = if (masked) maskAmountText(signed) else signed
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface2)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.summaryText?.takeIf { it.isNotBlank() } ?: item.candidateKindLabel,
                    color = colors.ink2,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text =
                        formatDarkImportPreviewSubtitle(
                            timeText = item.timeText,
                            channelText = item.directionLabel,
                        ),
                    color = colors.muted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = amountDisplay,
                color = colors.ink2,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DarkBadge(text = item.statusLabel, color = colors.amber)
            item.duplicateStatusLabel?.let { label ->
                DarkBadge(text = label, color = colors.amber)
            }
        }
        darkNonSelectableHint(item)?.let { hint ->
            Text(
                text = hint,
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
    }
}

internal fun darkNonSelectableHint(item: DarkImportCandidateItem): String? {
    val row = item.row
    val hint = item.statusHint
    if (row.fundingState == ImportFundingState.NO_FUNDS) return hint
    if (item.duplicateStatusLabel != null || item.duplicateStatus != null) return hint
    if (item.status == DarkImportCandidateStatus.SUSPECTED_DUPLICATE) return hint
    if (row.completeness != ImportCompleteness.VALID_INCOMPLETE) return hint
    return when {
        darkImportFormatIsWechat(row.sessionFormatId) && darkWechatWithdrawalLikeText(row) ->
            "微信零钱提现/充值来源信息未补全，暂不支持自动入账，已自动跳过"
        row.candidateKind.startsWith("transfer_flow") ->
            "转账信息不完整，暂不支持自动入账，已自动跳过"
        else ->
            "这条记录来源信息不完整，暂不支持自动入账，已自动跳过"
    }
}

private fun darkWechatWithdrawalLikeText(row: ImportReviewRow): Boolean =
    listOfNotNull(
        row.readableFields?.counterpartyText,
        row.readableFields?.itemText,
        row.readableFields?.remarkText,
    ).any { text -> text.contains("提现") || text.contains("充值") }
