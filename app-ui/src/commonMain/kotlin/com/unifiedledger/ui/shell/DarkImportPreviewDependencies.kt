package com.unifiedledger.ui.shell

import com.unifiedledger.application.IMPORT_FALLBACK_FEE_CATEGORY_NAME
import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFallbackCategories
import com.unifiedledger.application.ImportMappingDimension
import com.unifiedledger.application.ImportMappingRecord
import com.unifiedledger.application.ImportRefundRouting
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.importMappingSemanticKey
import com.unifiedledger.ui.importRowIsRefundFallbackCandidate
import com.unifiedledger.ui.restoreImportDecisionDrafts
import kotlinx.coroutines.CancellationException

internal fun darkRestoreSavedDrafts(
    facade: P503LedgerFacade,
    sessionInputRef: String,
    rows: List<ImportReviewRow>,
): Map<ImportCandidateId, ImportDecisionDraft> {
    val inputs =
        try {
            facade.importSessionPrefillRead?.loadSessionDecisionDrafts(facade.ledgerId, sessionInputRef)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }.orEmpty()
    return restoreImportDecisionDrafts(rows, inputs) { row, input ->
        if (row.candidateKind == "mixed_payment") {
            darkImportMixedTargetPrecisionForIds(facade, input.assetAccountId, input.creditLiabilityAccountId)
        } else {
            null
        }
    }
}

internal fun darkLoadPreviewMerchantCategories(
    facade: P503LedgerFacade,
    formatId: String,
): Map<String, CategoryId> =
    try {
        facade.importMerchantMemory?.loadMerchantCategories(facade.ledgerId, formatId)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        null
    }.orEmpty()

internal fun darkLoadPreviewLegacyMappings(
    facade: P503LedgerFacade,
    rows: List<ImportReviewRow>,
): List<ImportMappingRecord> {
    val legacy =
        try {
            facade.importSessionPrefillRead?.loadAllImportMappings(facade.ledgerId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }.orEmpty()
    val port = facade.importMapping ?: return legacy
    val seen = LinkedHashSet<Pair<ImportMappingDimension, String>>()
    val records =
        legacy +
            buildList {
                for (row in rows) {
                    for (dimension in ImportMappingDimension.entries) {
                        val key = importMappingSemanticKey(row, dimension) ?: continue
                        if (!seen.add(dimension to key)) continue
                        val record =
                            try {
                                port.readMapping(facade.ledgerId, dimension, key)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                null
                            } ?: continue
                        add(record)
                    }
                }
            }
    return records
}

internal fun darkLinkedRefundCandidateIds(
    candidateDetailBoundary: ((LedgerId, ImportCandidateId) -> ImportCandidateDetailResult)?,
    facade: P503LedgerFacade,
    rows: List<ImportReviewRow>,
): Set<ImportCandidateId> =
    buildSet {
        for (row in rows) {
            if (row.route != null || !importRowIsRefundFallbackCandidate(row)) continue
            val detail =
                try {
                    darkQueryCandidateDetailBoundary(candidateDetailBoundary, facade, facade.ledgerId, row.candidateId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    null
                }
            val routing = (detail as? ImportCandidateDetailResult.Found)?.detail?.refundRouting
            if (routing is ImportRefundRouting.Linked) add(row.candidateId)
        }
    }

internal fun darkEnsurePreviewFallbacks(
    facade: P503LedgerFacade,
    needs: com.unifiedledger.ui.ImportFallbackNeeds,
): ImportFallbackCategories {
    val requested =
        needs.expenseOther ||
            needs.incomeOther ||
            needs.redPacketExpense ||
            needs.redPacketIncome ||
            needs.transferFeeExpense
    if (!requested) return ImportFallbackCategories()
    val standard =
        try {
            facade.importFallbackCategory?.ensureStandardFallbacks(
                ledgerId = facade.ledgerId,
                needExpenseOther = needs.expenseOther,
                needIncomeOther = needs.incomeOther,
                needRedPacketExpense = needs.redPacketExpense,
                needRedPacketIncome = needs.redPacketIncome,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        } ?: ImportFallbackCategories()
    val categories =
        if (needs.transferFeeExpense && standard.transferFeeExpenseCategoryId == null) {
            val feeCategoryId =
                try {
                    facade.importFallbackCategory?.ensureFallbackCategory(
                        ledgerId = facade.ledgerId,
                        kind = CategoryKind.EXPENSE,
                        name = IMPORT_FALLBACK_FEE_CATEGORY_NAME,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    null
                }
            if (feeCategoryId != null) {
                standard.copy(transferFeeExpenseCategoryId = feeCategoryId)
            } else {
                standard
            }
        } else {
            standard
        }
    try {
        facade.refreshCatalog()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Best-effort catalog refresh after creating fallback categories.
    }
    return categories
}
