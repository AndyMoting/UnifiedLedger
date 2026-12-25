package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkCandidateSelectors(
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
    accounts: List<DarkImportAccountOption>,
    expenseCategories: List<DarkImportCategoryOption>,
    incomeCategories: List<DarkImportCategoryOption>,
    refundOriginalOptions: List<DarkImportRefundOriginalOption>,
    refundOriginalOptionsError: String?,
    refundOriginalOptionsLoading: Boolean,
    onRetryRefundOriginalOptions: () -> Unit,
    editable: Boolean = true,
    onSelectCategory: (CategoryId) -> Unit,
    onSelectAccount: (DarkImportAccountSlot, AccountId) -> Unit,
    onSelectOriginalTransaction: (String) -> Unit,
    onUpdateAssetLegAmount: (String) -> Unit,
    onUpdateCreditLegAmount: (String) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (item.needsCategory) {
            val categories = if (item.usesIncomeCategory) incomeCategories else expenseCategories
            if (categories.isEmpty()) {
                Text(
                    text = "暂无可选分类",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            } else {
                DarkOptionChips(
                    title = "分类",
                    options = categories.map { category -> DarkOptionChipEntry(category.categoryId.value, category.label) },
                    selectedKey = decision.categoryId?.value,
                    enabled = editable,
                    onSelect = { key -> onSelectCategory(CategoryId(key)) },
                )
            }
        }
        item.accountSlots.forEach { slot ->
            val slotOptions = accounts.filter { account -> account.kind == slot.accountKind && account.active }
            if (slotOptions.isEmpty()) {
                Text(
                    text = "${slot.label}：暂无可选账户",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            } else {
                DarkOptionChips(
                    title = slot.label,
                    options = slotOptions.map { account -> DarkOptionChipEntry(account.accountId.value, account.label) },
                    selectedKey = decision.accountIdFor(slot)?.value,
                    enabled = editable,
                    onSelect = { key -> onSelectAccount(slot, AccountId(key)) },
                )
            }
        }
        DarkImportDecisionExtraInputs(
            item = item,
            decision = decision,
            editable = editable,
            refundOriginalOptions = refundOriginalOptions,
            refundOriginalOptionsError = refundOriginalOptionsError,
            refundOriginalOptionsLoading = refundOriginalOptionsLoading,
            onRetryRefundOriginalOptions = onRetryRefundOriginalOptions,
            targetMixedPrecision = darkMixedTargetPrecision(accounts, decision),
            onSelectOriginalTransaction = onSelectOriginalTransaction,
            onUpdateAssetLegAmount = onUpdateAssetLegAmount,
            onUpdateCreditLegAmount = onUpdateCreditLegAmount,
        )
    }
}
