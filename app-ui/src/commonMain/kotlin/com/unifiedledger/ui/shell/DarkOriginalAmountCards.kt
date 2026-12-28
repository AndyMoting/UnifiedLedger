package com.unifiedledger.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.theme.DarkLedgerTheme

/** Secondary original-currency annotation card; the posted CNY amount stays the primary amount. */
@Composable
internal fun DarkOriginalAmountSummaryCard(
    info: OriginalAmountInfo,
    postedSettlementAmount: Money?,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current || LocalAppearancePreferences.current.amountMasked()
    val display = darkOriginalAmountDisplay(info, postedSettlementAmount, masked)
    QuietTonalCard(
        modifier = modifier.fillMaxWidth().semantics { contentDescription = display.accessibilityText },
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = display.title,
            color = colors.ink,
            style = DarkLedgerTheme.textStyles.titleSmall,
        )
        Text(
            text = "${display.secondaryLabel} ${display.originalAmountText}",
            color = colors.ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
        )
        DarkOriginalAmountFields(display = display)
        Text(
            text = "仅记录原币信息，不改变人民币入账金额。",
            color = colors.muted,
            fontSize = 11.sp,
        )
    }
}

@Composable
internal fun DarkOriginalAmountHistoryCard(
    detail: DarkTransactionDetailData,
    postedSettlementAmount: Money?,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current || LocalAppearancePreferences.current.amountMasked()
    val items = detail.originalAmountHistory
    val displays = darkOriginalAmountHistoryDisplays(items, detail.currentVersionId, postedSettlementAmount, masked)
    var expanded by remember(detail.transactionId, displays.size) { mutableStateOf(displays.size > 1) }
    QuietTonalCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(
                        enabled = displays.isNotEmpty(),
                        role = Role.Button,
                        onClick = { expanded = !expanded },
                    ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = DARK_ORIGINAL_AMOUNT_HISTORY_TITLE,
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            if (displays.isNotEmpty()) {
                Text(
                    text = if (expanded) "收起 · 共 ${displays.size} 条" else "展开 · 共 ${displays.size} 条",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
        }
        if (expanded) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 8.dp),
            ) {
                displays.forEach { display -> DarkOriginalAmountHistoryRow(display = display) }
            }
        }
        detail.originalAmountHistoryError?.let { error ->
            Text(
                text = error,
                color = colors.signal,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 6.dp),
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
private fun DarkOriginalAmountHistoryRow(display: DarkOriginalAmountHistoryDisplay) {
    val colors = DarkLedgerTheme.colors
    Column(
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = display.accessibilityText },
    ) {
        Text(
            text = "原币记录 · 注解 ${display.annotationRevision}" + if (display.isCurrent) " · 当前" else "",
            color = if (display.isCurrent) colors.accentText else colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        val original = display.originalAmount
        if (original == null) {
            Text(
                text = "未记录原币信息",
                color = colors.muted,
                fontSize = 12.sp,
            )
        } else {
            Text(
                text = "${original.secondaryLabel} ${original.originalAmountText}",
                color = colors.ink,
                fontSize = 13.sp,
            )
            DarkOriginalAmountFields(display = original)
        }
        Text(
            text = "交易版本 ${display.observedVersionText} · 请求 ${display.requestText}",
            color = colors.muted,
            fontSize = 11.sp,
        )
        Text(
            text = "时间 ${display.createdAtText}",
            color = colors.muted,
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun DarkOriginalAmountFields(display: DarkOriginalAmountDisplay) {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "来源：${display.originalSourceLabel}",
            color = colors.muted,
            fontSize = 11.sp,
        )
        Text(
            text = "结算状态：${display.settlementStatusLabel}",
            color = colors.muted,
            fontSize = 11.sp,
        )
        display.sourceReportedSettlementText?.let { settlement ->
            Text(
                text = "来源结算金额：$settlement",
                color = colors.muted,
                fontSize = 11.sp,
            )
        }
        display.channelText?.let { channel ->
            Text(
                text = "渠道：$channel",
                color = colors.muted,
                fontSize = 11.sp,
            )
        }
        display.rateLines.forEach { line ->
            Text(
                text = "${line.sourceLabel}：${line.directionText}",
                color = colors.muted,
                fontSize = 11.sp,
            )
        }
        display.mismatchNotice?.let { notice ->
            Text(
                text = notice,
                color = colors.signal,
                fontSize = 11.sp,
            )
        }
        display.noteText?.let { note ->
            Text(
                text = "原币备注：$note",
                color = colors.muted,
                fontSize = 11.sp,
            )
        }
        display.referenceIdText?.let { reference ->
            Text(
                text = "凭证号：$reference",
                color = colors.muted,
                fontSize = 11.sp,
            )
        }
    }
}
