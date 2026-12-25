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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.importCandidateReadableTitle
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkPreviewSelectableCard(
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
    selected: Boolean,
    editable: Boolean = true,
    sameMinuteTransferHint: Boolean = false,
    categoryEdited: Boolean,
    accounts: List<DarkImportAccountOption>,
    expenseCategories: List<DarkImportCategoryOption>,
    incomeCategories: List<DarkImportCategoryOption>,
    refundOriginalOptions: List<DarkImportRefundOriginalOption>,
    refundOriginalOptionsError: String?,
    refundOriginalOptionsLoading: Boolean,
    onRetryRefundOriginalOptions: () -> Unit,
    onToggleSelected: () -> Unit,
    onSelectCategory: (CategoryId) -> Unit,
    onSelectAccount: (DarkImportAccountSlot, AccountId) -> Unit,
    onSelectOriginalTransaction: (String) -> Unit,
    onUpdateAssetLegAmount: (String) -> Unit,
    onUpdateCreditLegAmount: (String) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    val ready = darkPendingCandidateReady(item, decision, accounts)
    val mixedTargetPrecision = darkMixedTargetPrecision(accounts, decision)
    var expanded by rememberSaveable(item.candidateId.value) { mutableStateOf(!ready) }
    val subtitle =
        formatDarkImportPreviewSubtitle(
            item = item,
            decision = decision,
            accounts = accounts,
            expenseCategories = expenseCategories,
            incomeCategories = incomeCategories,
        )
    val chips =
        darkPreviewSemanticChips(
            duplicateStatusLabel = item.duplicateStatusLabel,
            needsRoutePreAppend = item.needsRoutePreAppend,
            status = item.status,
            statusLabel = item.statusLabel,
            sameMinuteTransferHint = sameMinuteTransferHint,
            ready = ready,
        )
    val masked = LocalAmountMask.current
    val amountTone = resolveDarkPreviewAmountTone(item.row.directionToken, item.usesIncomeCategory)
    val signedAmount =
        formatDarkPreviewSignedAmount(
            amountText = item.amountText,
            directionToken = item.row.directionToken,
            usesIncomeCategory = item.usesIncomeCategory,
        )
    val amountDisplay = if (masked) maskAmountText(signedAmount) else signedAmount
    val amountColor =
        when (amountTone) {
            DarkPreviewAmountTone.INCOME -> colors.green
            DarkPreviewAmountTone.EXPENSE -> colors.red
            DarkPreviewAmountTone.NEUTRAL -> colors.ink
        }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (selected) colors.accentSoft else colors.surface2)
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DarkPreviewSelectionBadge(selected = selected, enabled = editable, onClick = onToggleSelected)
            Spacer(Modifier.width(8.dp))
            Text(
                text = item.summaryText?.takeIf { it.isNotBlank() } ?: importCandidateReadableTitle(item.row),
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = amountDisplay,
                color = amountColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = subtitle,
                color = colors.muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            chips.forEach { chip ->
                Spacer(Modifier.width(6.dp))
                val chipColor =
                    when (chip.tone) {
                        DarkPreviewChipTone.NEUTRAL -> colors.muted
                        DarkPreviewChipTone.ACCENT -> colors.teal
                        DarkPreviewChipTone.WARNING -> colors.amber
                        DarkPreviewChipTone.ALERT -> colors.signal
                    }
                DarkBadge(text = chip.text, color = chipColor)
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (expanded) "收起" else "修改",
                color = colors.accentText,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { expanded = !expanded }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }
        if (expanded) {
            if (item.needsCategory) {
                val categories = if (item.usesIncomeCategory) incomeCategories else expenseCategories
                DarkPreviewChipRow(
                    title = "分类",
                    options = categories.map { category -> category.categoryId.value to category.label },
                    selectedKey = decision.categoryId?.value,
                    enabled = editable,
                    onSelect = { key -> onSelectCategory(CategoryId(key)) },
                )
                if (categoryEdited) {
                    Text(
                        text = "已手动选择分类，导入后会记住",
                        color = colors.accentText,
                        fontSize = 11.sp,
                    )
                }
            }
            item.accountSlots.forEach { slot ->
                val slotOptions = accounts.filter { it.kind == slot.accountKind && it.active }
                DarkPreviewChipRow(
                    title = slot.label,
                    options = slotOptions.map { account -> account.accountId.value to account.label },
                    selectedKey = decision.accountIdFor(slot)?.value,
                    enabled = editable,
                    onSelect = { key -> onSelectAccount(slot, AccountId(key)) },
                )
            }
            DarkImportDecisionExtraInputs(
                item = item,
                decision = decision,
                editable = editable,
                refundOriginalOptions = refundOriginalOptions,
                refundOriginalOptionsError = refundOriginalOptionsError,
                refundOriginalOptionsLoading = refundOriginalOptionsLoading,
                onRetryRefundOriginalOptions = onRetryRefundOriginalOptions,
                targetMixedPrecision = mixedTargetPrecision,
                onSelectOriginalTransaction = onSelectOriginalTransaction,
                onUpdateAssetLegAmount = onUpdateAssetLegAmount,
                onUpdateCreditLegAmount = onUpdateCreditLegAmount,
            )
            if (item.routeSequence != null) {
                Text(
                    text = "按已存方式 #${item.routeSequence} 入账",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
            if (!ready) {
                Text(
                    text = "还有必填项没补齐，选好后才能入账",
                    color = colors.signal,
                    fontSize = 11.sp,
                )
            }
        }
    }
}
