package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFallbackCategories
import com.unifiedledger.application.ManualExpenseOptions
import com.unifiedledger.application.ManualIncomeOptions
import com.unifiedledger.application.ManualTransferOptions
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.ImportDecisionDraft

internal data class DarkImportOptionBundle(
    val expenseOptions: ManualExpenseOptions?,
    val incomeOptions: ManualIncomeOptions?,
    val transferOptions: ManualTransferOptions?,
)

internal data class DarkImportAllowedScope(
    val assetAccountIds: Set<AccountId>,
    val expenseCategoryIds: Set<CategoryId>,
    val incomeCategoryIds: Set<CategoryId>,
)

internal data class DarkImportPrefillOutcome(
    val drafts: Map<ImportCandidateId, ImportDecisionDraft>,
    val baseDrafts: Map<ImportCandidateId, ImportDecisionDraft>,
    val accounts: List<DarkImportAccountOption>,
    val expenseCategories: List<DarkImportCategoryOption>,
    val incomeCategories: List<DarkImportCategoryOption>,
    val fallbackCategories: ImportFallbackCategories,
)
