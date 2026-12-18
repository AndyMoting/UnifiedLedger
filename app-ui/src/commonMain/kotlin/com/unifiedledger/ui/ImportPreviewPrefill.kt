package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFallbackCategories
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportMappingDimension
import com.unifiedledger.application.ImportMappingRecord
import com.unifiedledger.application.ImportReadableFields
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.normalizeImportMerchantKey
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind

/**
 * D-376 batch 2: the pure prefill projection of the import review.
 *
 * The priority is strict and one-directional:
 *
 * 1. a hand-edited draft (`userEditedDraftCandidateIds`) is never overwritten or re-filled — a
 *    mere SELECTION toggle is a different fact and does not block the preview;
 * 2. an already-applied route, an existing draft field or a saved draft field stays;
 * 3. the provider-neutral merchant memory fills a still-empty category;
 * 4. the legacy `import_mapping` semantic family fills a still-empty account/category;
 * 5. only then does the standard fallback category fill a still-empty category.
 *
 * A stored route always wins over every generated field: the route is the user's authoritative
 * decision, so this function neither overwrites nor creates a draft for it. Fields the row's
 * decision shape cannot read are never guessed (a credit liability is never a funding account,
 * a transfer's unknown second leg is never invented, mixed legs are never split by guess).
 */
internal data class ImportFallbackNeeds(
    val expenseOther: Boolean = false,
    val incomeOther: Boolean = false,
    val redPacketExpense: Boolean = false,
    val redPacketIncome: Boolean = false,
    val transferFeeExpense: Boolean = false,
)

internal fun prefillImportReviewDrafts(
    rows: List<ImportReviewRow>,
    existingDrafts: Map<ImportCandidateId, ImportDecisionDraft>,
    userEditedDraftCandidateIds: Set<ImportCandidateId>,
    savedDrafts: Map<ImportCandidateId, ImportDecisionDraft>,
    accountMappingsByKey: Map<String, AccountId>,
    merchantCategoriesByKey: Map<String, CategoryId>,
    legacyMappings: List<ImportMappingRecord>,
    fallbackCategories: ImportFallbackCategories,
    allowedAssetAccounts: Set<AccountId>,
    allowedExpenseCategories: Set<CategoryId>,
    allowedIncomeCategories: Set<CategoryId>,
    linkedRefundCandidateIds: Set<ImportCandidateId> = emptySet(),
): Map<ImportCandidateId, ImportDecisionDraft> {
    val legacyFunding = legacyFundingBySemanticKey(legacyMappings)
    val legacyCategories = legacyCategoriesBySemanticKey(legacyMappings)
    val result = LinkedHashMap<ImportCandidateId, ImportDecisionDraft>()
    for (row in rows) {
        val candidateId = row.candidateId
        if (row.route != null || importPrefillRowExcluded(row)) {
            // A stored route is the authorized decision and a no-funds/blocked/resolved row is
            // never formalized: keep any existing draft untouched and generate no competing one.
            existingDrafts[candidateId]?.let { result[candidateId] = it }
            continue
        }
        if (candidateId in userEditedDraftCandidateIds) {
            // A hand-edited candidate keeps exactly what the user has, even when a field is still
            // empty. A mere selection toggle is NOT this fact (M-2).
            (existingDrafts[candidateId] ?: savedDrafts[candidateId])?.let { result[candidateId] = it }
            continue
        }
        if (row.candidateStatus != "pending_confirmation" && row.candidateStatus != "incomplete") {
            existingDrafts[candidateId]?.let { result[candidateId] = it }
            continue
        }
        val slot = prefillSlotOf(row) ?: continue
        var draft = mergeImportDrafts(existingDrafts[candidateId], savedDrafts[candidateId])
        if (slot.funding) {
            draft =
                draft.copy(
                    fundingAccountId =
                        draft.fundingAccountId ?: fundingAccountFor(
                            row = row,
                            accountMappingsByKey = accountMappingsByKey,
                            legacyFunding = legacyFunding,
                            allowedAssetAccounts = allowedAssetAccounts,
                        ),
                )
        }
        // M-3: a deterministic LINKED refund keeps its inherited category; prefill must not seed
        // an income fallback category for it (the funding/destination account still applies).
        if (slot.category && candidateId !in linkedRefundCandidateIds) {
            draft =
                draft.copy(
                    categoryId =
                        draft.categoryId ?: categoryFor(
                            row = row,
                            merchantCategoriesByKey = merchantCategoriesByKey,
                            legacyCategories = legacyCategories,
                            fallbackCategories = fallbackCategories,
                            allowedExpenseCategories = allowedExpenseCategories,
                            allowedIncomeCategories = allowedIncomeCategories,
                        ),
                )
        }
        result[candidateId] = draft
    }
    return result
}

/**
 * The fallback categories a preview would actually fall back to. A row whose category is already
 * filled (user/edit/draft), resolvable by merchant memory or resolvable by a legacy semantic
 * mapping contributes NO need, so the host creates only the groups it will use.
 */
internal fun requiredImportFallbackNeeds(
    rows: List<ImportReviewRow>,
    existingDrafts: Map<ImportCandidateId, ImportDecisionDraft>,
    userEditedDraftCandidateIds: Set<ImportCandidateId>,
    savedDrafts: Map<ImportCandidateId, ImportDecisionDraft>,
    merchantCategoriesByKey: Map<String, CategoryId>,
    legacyMappings: List<ImportMappingRecord>,
    allowedExpenseCategories: Set<CategoryId>,
    allowedIncomeCategories: Set<CategoryId>,
    linkedRefundCandidateIds: Set<ImportCandidateId> = emptySet(),
): ImportFallbackNeeds {
    val legacyCategories = legacyCategoriesBySemanticKey(legacyMappings)
    var needs = ImportFallbackNeeds()
    for (row in rows) {
        if (row.route != null || importPrefillRowExcluded(row) || row.candidateId in userEditedDraftCandidateIds) continue
        // M-3: a linked refund inherits the original's category, so it requests no fallback.
        if (row.candidateId in linkedRefundCandidateIds) continue
        if (row.candidateStatus != "pending_confirmation" && row.candidateStatus != "incomplete") continue
        val slot = prefillSlotOf(row) ?: continue
        if (!slot.category) continue
        val draft = mergeImportDrafts(existingDrafts[row.candidateId], savedDrafts[row.candidateId])
        if (draft.categoryId != null) continue
        val kind = categoryKindForDirection(row.directionToken) ?: continue
        val allowed = allowedCategoriesFor(kind, allowedExpenseCategories, allowedIncomeCategories)
        val merchantKey = normalizeImportMerchantKey(row.readableFields)
        if (merchantKey != null && merchantCategoriesByKey[merchantKey]?.let { it in allowed } == true) continue
        val dimension = mappingDimensionFor(kind) ?: continue
        val semanticKey = importMappingSemanticKey(row, dimension)
        if (semanticKey != null && legacyCategories[dimension]?.get(semanticKey)?.let { it in allowed } == true) continue
        val redPacket = row.sessionReviewMarker?.contains("red-packet") == true
        needs =
            when (kind) {
                CategoryKind.EXPENSE ->
                    if (row.sessionReviewMarker?.contains("transfer-fee") == true) {
                        needs.copy(transferFeeExpense = true)
                    } else if (redPacket) {
                        needs.copy(redPacketExpense = true)
                    } else {
                        needs.copy(expenseOther = true)
                    }
                CategoryKind.INCOME ->
                    if (redPacket) needs.copy(redPacketIncome = true) else needs.copy(incomeOther = true)
            }
    }
    return needs
}

/**
 * The merchant memories the user actually decided: one key -> category per TOUCHED ordinary row
 * whose direction and current catalog allow the selected category. A row the user never touched
 * contributes nothing, so a generated fallback category can never leak into the memory.
 */
internal fun collectUserMerchantCategoryMemories(
    rows: List<ImportReviewRow>,
    userEditedDraftCandidateIds: Set<ImportCandidateId>,
    existingDrafts: Map<ImportCandidateId, ImportDecisionDraft>,
    allowedExpenseCategories: Set<CategoryId>,
    allowedIncomeCategories: Set<CategoryId>,
    excludedFallbackCategoryIds: Set<CategoryId> = emptySet(),
): Map<String, CategoryId> {
    val memories = LinkedHashMap<String, CategoryId>()
    for (row in rows) {
        // M-2: only a HAND-EDITED draft is a user decision; a mere selection toggle contributes
        // nothing, so a generated fallback can never leak into the memory.
        if (row.candidateId !in userEditedDraftCandidateIds) continue
        val merchantKey = normalizeImportMerchantKey(row.readableFields) ?: continue
        val categoryId = existingDrafts[row.candidateId]?.categoryId ?: continue
        // Belt and braces: never remember one of the standard fallback ids even if it was clicked.
        if (categoryId in excludedFallbackCategoryIds) continue
        val kind = categoryKindForDirection(row.directionToken) ?: continue
        val allowed = allowedCategoriesFor(kind, allowedExpenseCategories, allowedIncomeCategories)
        if (categoryId in allowed) memories[merchantKey] = categoryId
    }
    return memories
}

/**
 * M-3: the rows a preview never formalizes. A NO_FUNDS source cannot be confirmed, a confirmed
 * duplicate is core-blocked, and a resolved (confirmed/rejected) candidate is history; none of
 * them may request a fallback category or receive a generated draft.
 */
private fun importPrefillRowExcluded(row: ImportReviewRow): Boolean =
    row.fundingState == ImportFundingState.NO_FUNDS ||
        row.duplicateStatus == ImportDuplicateStatus.CONFIRMED_DUPLICATE ||
        row.candidateStatus == "confirmed" ||
        row.candidateStatus == "rejected"

/** The draft slots a row supports; a transfer_flow row supports none (its second leg is unknown). */
private data class ImportPrefillSlot(
    val funding: Boolean,
    val category: Boolean,
)

private fun prefillSlotOf(row: ImportReviewRow): ImportPrefillSlot? {
    val direction = row.directionToken
    return when {
        row.candidateKind == "ordinary_flow" && (direction == "out" || direction == "in") ->
            ImportPrefillSlot(funding = true, category = true)

        // A missing-leg transfer is repaired as an ordinary expense/income, so the same two slots
        // apply — but only when the actual direction is known.
        row.candidateKind == "transfer_flow_missing_leg" && (direction == "out" || direction == "in") ->
            ImportPrefillSlot(funding = true, category = true)

        // A generic refund falls back to ordinary income: the destination account is always
        // fillable; the income category only when the row is an "in" side (a linked receipt keeps
        // the route's inherited category and never reads this draft field).
        importRowIsRefundFallbackCandidate(row) && direction == "in" ->
            ImportPrefillSlot(funding = true, category = true)

        // Credit and mixed shapes read a category but never a funding account. Mixed leg amounts
        // stay untouched.
        row.candidateKind == "credit_expense" -> ImportPrefillSlot(funding = false, category = true)
        row.candidateKind == "mixed_payment" -> ImportPrefillSlot(funding = false, category = true)
        else -> null
    }
}

/**
 * Merges two forms with [existing] winning every non-empty field. The prefill uses it to layer an
 * existing draft over a saved one; the reducer reuses it on landing so a field edited after the
 * read was captured can never be overwritten by the older sketch.
 */
internal fun mergeImportDrafts(
    existing: ImportDecisionDraft?,
    saved: ImportDecisionDraft?,
): ImportDecisionDraft {
    val first = existing ?: ImportDecisionDraft()
    val second = saved ?: ImportDecisionDraft()
    return ImportDecisionDraft(
        categoryId = first.categoryId ?: second.categoryId,
        fundingAccountId = first.fundingAccountId ?: second.fundingAccountId,
        fromAccountId = first.fromAccountId ?: second.fromAccountId,
        toAccountId = first.toAccountId ?: second.toAccountId,
        creditLiabilityAccountId = first.creditLiabilityAccountId ?: second.creditLiabilityAccountId,
        originalTransactionId = first.originalTransactionId ?: second.originalTransactionId,
        assetAccountId = first.assetAccountId ?: second.assetAccountId,
        assetLegAmountText = first.assetLegAmountText.ifBlank { second.assetLegAmountText },
        creditLegAmountText = first.creditLegAmountText.ifBlank { second.creditLegAmountText },
        // A blank confirmation-time text is "not filled", exactly like the draft store's rule.
        confirmedAtText = first.confirmedAtText.ifBlank { second.confirmedAtText },
    )
}

private fun fundingAccountFor(
    row: ImportReviewRow,
    accountMappingsByKey: Map<String, AccountId>,
    legacyFunding: Map<String, AccountId>,
    allowedAssetAccounts: Set<AccountId>,
): AccountId? {
    val accountLinkKey = normalizeImportAccountLinkKey(row.readableFields)
    val mapped = accountLinkKey?.let { accountMappingsByKey[it] }
    if (mapped != null && mapped in allowedAssetAccounts) return mapped
    val semanticKey = importMappingSemanticKey(row, ImportMappingDimension.FUNDING_ACCOUNT) ?: return null
    return legacyFunding[semanticKey]?.takeIf { it in allowedAssetAccounts }
}

private fun categoryFor(
    row: ImportReviewRow,
    merchantCategoriesByKey: Map<String, CategoryId>,
    legacyCategories: Map<ImportMappingDimension, Map<String, CategoryId>>,
    fallbackCategories: ImportFallbackCategories,
    allowedExpenseCategories: Set<CategoryId>,
    allowedIncomeCategories: Set<CategoryId>,
): CategoryId? {
    val kind = categoryKindForDirection(row.directionToken) ?: return null
    val allowed = allowedCategoriesFor(kind, allowedExpenseCategories, allowedIncomeCategories)
    val merchantKey = normalizeImportMerchantKey(row.readableFields)
    val merchantCategory = merchantKey?.let { merchantCategoriesByKey[it] }
    if (merchantCategory != null && merchantCategory in allowed) return merchantCategory
    val dimension = mappingDimensionFor(kind) ?: return null
    val semanticKey = importMappingSemanticKey(row, dimension)
    val legacyCategory = semanticKey?.let { legacyCategories[dimension]?.get(it) }
    if (legacyCategory != null && legacyCategory in allowed) return legacyCategory
    val redPacket = row.sessionReviewMarker?.contains("red-packet") == true
    val fallback =
        if (redPacket) {
            fallbackCategories.redPacket(kind)
        } else {
            if (kind == CategoryKind.EXPENSE && row.sessionReviewMarker?.contains("transfer-fee") == true) {
                fallbackCategories.transferFeeExpenseCategoryId?.takeIf { it in allowed }
                    ?: fallbackCategories.other(kind)
            } else {
                fallbackCategories.other(kind)
            }
        }
    return fallback?.takeIf { it in allowed }
}

private fun normalizeImportAccountLinkKey(readableFields: ImportReadableFields?): String? {
    val trimmed = readableFields?.accountLinkKey?.trim().orEmpty()
    return trimmed.takeIf { it.isNotEmpty() && it != "/" }
}

private fun legacyFundingBySemanticKey(legacyMappings: List<ImportMappingRecord>): Map<String, AccountId> {
    val result = HashMap<String, AccountId>()
    for (record in legacyMappings) {
        if (record.dimension != ImportMappingDimension.FUNDING_ACCOUNT) continue
        val accountId = record.accountId ?: continue
        result[record.semanticKey] = accountId
    }
    return result
}

private fun legacyCategoriesBySemanticKey(
    legacyMappings: List<ImportMappingRecord>,
): Map<ImportMappingDimension, Map<String, CategoryId>> {
    val expense = HashMap<String, CategoryId>()
    val income = HashMap<String, CategoryId>()
    for (record in legacyMappings) {
        val categoryId = record.categoryId ?: continue
        when (record.dimension) {
            ImportMappingDimension.EXPENSE_CATEGORY -> expense[record.semanticKey] = categoryId
            ImportMappingDimension.INCOME_CATEGORY -> income[record.semanticKey] = categoryId
            ImportMappingDimension.FUNDING_ACCOUNT -> Unit
        }
    }
    return mapOf(
        ImportMappingDimension.EXPENSE_CATEGORY to expense,
        ImportMappingDimension.INCOME_CATEGORY to income,
    )
}

private fun categoryKindForDirection(direction: String?): CategoryKind? =
    when (direction) {
        "out" -> CategoryKind.EXPENSE
        "in" -> CategoryKind.INCOME
        else -> null
    }

private fun mappingDimensionFor(kind: CategoryKind): ImportMappingDimension? =
    when (kind) {
        CategoryKind.EXPENSE -> ImportMappingDimension.EXPENSE_CATEGORY
        CategoryKind.INCOME -> ImportMappingDimension.INCOME_CATEGORY
    }

private fun allowedCategoriesFor(
    kind: CategoryKind,
    allowedExpenseCategories: Set<CategoryId>,
    allowedIncomeCategories: Set<CategoryId>,
): Set<CategoryId> =
    when (kind) {
        CategoryKind.EXPENSE -> allowedExpenseCategories
        CategoryKind.INCOME -> allowedIncomeCategories
    }
