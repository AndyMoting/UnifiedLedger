package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.importCandidateReadableTitle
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
    val metaLine =
        darkPreviewItemMetaLine(
            item = item,
            decision = decision,
            accounts = accounts,
            expenseCategories = expenseCategories,
            incomeCategories = incomeCategories,
        )
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, if (selected) colors.accent else colors.line2, shape)
                .clickable(role = Role.Button) { expanded = !expanded }
                .padding(horizontal = 12.dp, vertical = 10.dp),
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
                text = item.amountText,
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = metaLine,
                color = colors.muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (item.needsRoutePreAppend) {
                Spacer(Modifier.width(6.dp))
                DarkBadge(text = "默认入普通收支", color = colors.teal)
            }
            item.duplicateStatusLabel?.let { label ->
                Spacer(Modifier.width(6.dp))
                DarkBadge(text = label, color = colors.amber)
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
        if (sameMinuteTransferHint) {
            Text(
                text = DARK_IMPORT_SAME_MINUTE_TRANSFER_HINT,
                color = colors.amber,
                fontSize = 11.sp,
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
