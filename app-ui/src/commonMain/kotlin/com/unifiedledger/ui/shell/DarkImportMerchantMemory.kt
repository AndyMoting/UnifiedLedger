package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.QueryManualExpenseOptions
import com.unifiedledger.application.QueryManualIncomeOptions
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.collectUserMerchantCategoryMemories
import kotlinx.coroutines.CancellationException

internal fun darkImportSaveEditedMerchantMemories(
    facade: P503LedgerFacade,
    formatId: String,
    rows: List<ImportReviewRow>,
    drafts: Map<ImportCandidateId, ImportDecisionDraft>,
    userEditedCategoryCandidateIds: Set<ImportCandidateId>,
    fallbackCategoryIds: Set<CategoryId>,
    updatedAt: String,
) {
    if (userEditedCategoryCandidateIds.isEmpty()) return
    val memory = facade.importMerchantMemory ?: return
    val catalog =
        try {
            facade.currentAuthoritativeCatalog()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        } ?: return
    val expenseAllowed =
        try {
            QueryManualExpenseOptions(facade.ledgerId, catalog)
                .queryOptions()
                .expenseCategories
                .map { it.categoryId }
                .toSet()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            emptySet()
        }
    val incomeAllowed =
        try {
            QueryManualIncomeOptions(facade.ledgerId, catalog)
                .queryOptions()
                .incomeCategories
                .map { it.categoryId }
                .toSet()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            emptySet()
        }
    val memories =
        collectUserMerchantCategoryMemories(
            rows = rows,
            userEditedDraftCandidateIds = userEditedCategoryCandidateIds,
            existingDrafts = drafts,
            allowedExpenseCategories = expenseAllowed,
            allowedIncomeCategories = incomeAllowed,
            excludedFallbackCategoryIds = fallbackCategoryIds,
        )
    if (memories.isEmpty()) return
    try {
        memory.saveMerchantCategories(facade.ledgerId, formatId, memories, updatedAt)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Best-effort memory write; the already-confirmed decision is unaffected.
    }
}
