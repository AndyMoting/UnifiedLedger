package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.prefillImportReviewDrafts
import com.unifiedledger.ui.requiredImportFallbackNeeds

internal fun darkPrefillImportDrafts(
    facade: P503LedgerFacade,
    candidateDetailBoundary: ((LedgerId, ImportCandidateId) -> ImportCandidateDetailResult)?,
    rows: List<ImportReviewRow>,
    formatId: String?,
    savedDrafts: Map<ImportCandidateId, ImportDecisionDraft>,
    allowedScope: DarkImportAllowedScope,
    initialOptions: DarkImportOptionBundle,
    accountMappings: Map<String, AccountId>,
    sessionBoundAssetAccountIds: List<AccountId>,
    preferredFundingAccountId: AccountId? = null,
): DarkImportPrefillOutcome {
    val merchantCategories = if (formatId != null) darkLoadPreviewMerchantCategories(facade, formatId) else emptyMap()
    val legacyMappings = darkLoadPreviewLegacyMappings(facade, rows)
    val linkedRefundCandidateIds = darkLinkedRefundCandidateIds(candidateDetailBoundary, facade, rows)
    val needs =
        requiredImportFallbackNeeds(
            rows = rows,
            existingDrafts = emptyMap(),
            userEditedDraftCandidateIds = emptySet(),
            savedDrafts = savedDrafts,
            merchantCategoriesByKey = merchantCategories,
            legacyMappings = legacyMappings,
            allowedExpenseCategories = allowedScope.expenseCategoryIds,
            allowedIncomeCategories = allowedScope.incomeCategoryIds,
            linkedRefundCandidateIds = linkedRefundCandidateIds,
        )
    val fallbackCategories = darkEnsurePreviewFallbacks(facade, needs)
    val options = darkImportLoadRefreshedOptions(facade, initialOptions)
    val (allowedExpenseCategories, allowedIncomeCategories) =
        darkImportAllowedCategoriesWithFallbacks(allowedScope, fallbackCategories)
    val prefillDrafts =
        prefillImportReviewDrafts(
            rows = rows,
            existingDrafts = emptyMap(),
            userEditedDraftCandidateIds = emptySet(),
            savedDrafts = savedDrafts,
            accountMappingsByKey = accountMappings,
            merchantCategoriesByKey = merchantCategories,
            legacyMappings = legacyMappings,
            fallbackCategories = fallbackCategories,
            allowedAssetAccounts = allowedScope.assetAccountIds,
            allowedExpenseCategories = allowedExpenseCategories,
            allowedIncomeCategories = allowedIncomeCategories,
            linkedRefundCandidateIds = linkedRefundCandidateIds,
        )
    val accounts = darkImportAccountOptionsFrom(options.expenseOptions, options.incomeOptions, options.transferOptions, facade)
    val (expenseCategories, incomeCategories) = darkImportCategoryOptionListsOf(options)
    val drafts =
        darkApplyPlatformImportFallbacks(
            rows = rows,
            drafts = prefillDrafts,
            accounts = accounts,
            expenseCategories = expenseCategories,
            incomeCategories = incomeCategories,
            fallbackCategories = fallbackCategories,
            formatId = formatId,
            savedDrafts = savedDrafts,
            sessionBoundAssetAccountIds = sessionBoundAssetAccountIds,
            preferredFundingAccountId = preferredFundingAccountId,
            accountMappings = accountMappings,
        )
    // Compute the unmerged prefill baseline (without the saved-draft layer) purely from the
    // already-read inputs so restored drafts can be compared against the true intake default.
    val basePrefillDrafts =
        prefillImportReviewDrafts(
            rows = rows,
            existingDrafts = emptyMap(),
            userEditedDraftCandidateIds = emptySet(),
            savedDrafts = emptyMap(),
            accountMappingsByKey = accountMappings,
            merchantCategoriesByKey = merchantCategories,
            legacyMappings = legacyMappings,
            fallbackCategories = fallbackCategories,
            allowedAssetAccounts = allowedScope.assetAccountIds,
            allowedExpenseCategories = allowedExpenseCategories,
            allowedIncomeCategories = allowedIncomeCategories,
            linkedRefundCandidateIds = linkedRefundCandidateIds,
        )
    val baseDrafts =
        darkApplyPlatformImportFallbacks(
            rows = rows,
            drafts = basePrefillDrafts,
            accounts = accounts,
            expenseCategories = expenseCategories,
            incomeCategories = incomeCategories,
            fallbackCategories = fallbackCategories,
            formatId = formatId,
            savedDrafts = emptyMap(),
            sessionBoundAssetAccountIds = sessionBoundAssetAccountIds,
            preferredFundingAccountId = preferredFundingAccountId,
            accountMappings = accountMappings,
        )
    return DarkImportPrefillOutcome(
        drafts = drafts,
        baseDrafts = baseDrafts,
        accounts = accounts,
        expenseCategories = expenseCategories,
        incomeCategories = incomeCategories,
        fallbackCategories = fallbackCategories,
    )
}
