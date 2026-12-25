package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkCandidateCard(
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
    accounts: List<DarkImportAccountOption>,
    sameMinuteTransferHint: Boolean = false,
    expenseCategories: List<DarkImportCategoryOption>,
    incomeCategories: List<DarkImportCategoryOption>,
    refundOriginalOptions: List<DarkImportRefundOriginalOption>,
    refundOriginalOptionsError: String?,
    refundOriginalOptionsLoading: Boolean,
    onRetryRefundOriginalOptions: () -> Unit,
    editable: Boolean = true,
    confirmBusy: Boolean,
    ignoreBusy: Boolean,
    recheckBusy: Boolean,
    hasUnknown: Boolean,
    message: String?,
    onSelectCategory: (CategoryId) -> Unit,
    onSelectAccount: (DarkImportAccountSlot, AccountId) -> Unit,
    onSelectOriginalTransaction: (String) -> Unit,
    onUpdateAssetLegAmount: (String) -> Unit,
    onUpdateCreditLegAmount: (String) -> Unit,
    onConfirm: () -> Unit,
    onRecheck: () -> Unit,
    onIgnore: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(DarkLedgerTheme.style.cardCornerRadius)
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
        DarkCandidateHeader(item = item)
        DarkCandidateBadges(item = item)
        if (sameMinuteTransferHint) {
            Text(
                text = DARK_IMPORT_SAME_MINUTE_TRANSFER_HINT,
                color = colors.amber,
                fontSize = 11.sp,
            )
        }
        item.statusHint?.let { hint ->
            Text(
                text = hint,
                color = if (item.canConfirm) colors.muted else colors.signalText,
                fontSize = 12.sp,
            )
        }
        if (item.canConfirm && item.routeSequence == null && !hasUnknown) {
            DarkCandidateSelectors(
                item = item,
                decision = decision,
                accounts = accounts,
                expenseCategories = expenseCategories,
                incomeCategories = incomeCategories,
                refundOriginalOptions = refundOriginalOptions,
                refundOriginalOptionsError = refundOriginalOptionsError,
                refundOriginalOptionsLoading = refundOriginalOptionsLoading,
                onRetryRefundOriginalOptions = onRetryRefundOriginalOptions,
                editable = editable,
                onSelectCategory = onSelectCategory,
                onSelectAccount = onSelectAccount,
                onSelectOriginalTransaction = onSelectOriginalTransaction,
                onUpdateAssetLegAmount = onUpdateAssetLegAmount,
                onUpdateCreditLegAmount = onUpdateCreditLegAmount,
            )
        }
        if (item.canConfirm && item.routeSequence != null) {
            Text(
                text = "按已存方式 #${item.routeSequence} 确认",
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        message?.let { text ->
            Text(
                text = text,
                color = colors.signalText,
                fontSize = 12.sp,
            )
        }
        DarkCandidateActions(
            item = item,
            confirmBusy = confirmBusy,
            ignoreBusy = ignoreBusy,
            recheckBusy = recheckBusy,
            hasUnknown = hasUnknown,
            onConfirm = onConfirm,
            onRecheck = onRecheck,
            onIgnore = onIgnore,
        )
    }
}

@Composable
private fun DarkCandidateHeader(item: DarkImportCandidateItem) {
    val colors = DarkLedgerTheme.colors
    val signed = formatDarkPreviewSignedAmount(item.amountText, item.row.directionToken, item.usesIncomeCategory)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.summaryText?.takeIf { it.isNotBlank() } ?: "（无商户/商品摘要）",
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${item.timeText} · ${item.directionLabel} · ${item.candidateKindLabel}",
                color = colors.muted,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = darkDisplayAmount(signed, LocalAmountMask.current),
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DarkCandidateBadges(item: DarkImportCandidateItem) {
    val colors = DarkLedgerTheme.colors
    val statusColor =
        when (item.status) {
            DarkImportCandidateStatus.CONFIRMABLE -> colors.green
            DarkImportCandidateStatus.SUSPECTED_DUPLICATE -> colors.amber
            DarkImportCandidateStatus.INCOMPLETE -> colors.signalText
        }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkBadge(text = item.statusLabel, color = statusColor)
        item.duplicateStatusLabel?.let { label ->
            DarkBadge(text = label, color = colors.amber)
        }
    }
}
