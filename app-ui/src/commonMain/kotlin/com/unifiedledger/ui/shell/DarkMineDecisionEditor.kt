package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId

/** Per-candidate decision editing and draft merging for [DarkMineController]. */
internal class DarkMineDecisionEditor(
    private val state: DarkMineCoordinatorState,
) {
    fun decisionFor(candidateId: ImportCandidateId): DarkImportConfirmDecision =
        with(state) {
            drafts[candidateId]
                ?: pendingItems.firstOrNull { it.candidateId == candidateId }?.defaultDecision
                ?: DarkImportConfirmDecision()
        }

    fun selectCategory(
        candidateId: ImportCandidateId,
        categoryId: CategoryId,
    ) {
        with(state) {
            if (previewLoading || batchRunning) return
            drafts = drafts + (candidateId to decisionFor(candidateId).copy(categoryId = categoryId))
            markDecisionEdited(candidateId)
            clearItemMessage(candidateId)
        }
    }

    fun selectAccount(
        candidateId: ImportCandidateId,
        slot: DarkImportAccountSlot,
        accountId: AccountId,
    ) {
        with(state) {
            if (previewLoading || batchRunning) return
            val item = pendingItems.firstOrNull { it.candidateId == candidateId }
            val current = decisionFor(candidateId)
            var next = current.withAccountSlot(slot, accountId)
            if (item?.row?.candidateKind == "mixed_payment") {
                val precision = darkMixedTargetPrecision(accounts, next)
                if (precision != null) {
                    next =
                        next.copy(
                            assetLegMinor =
                                darkResolveDecisionLegMinor(next.assetLegAmountText, next.assetLegMinor, precision),
                            creditLegMinor =
                                darkResolveDecisionLegMinor(next.creditLegAmountText, next.creditLegMinor, precision),
                        )
                }
            }
            drafts = drafts + (candidateId to next)
            val existingSlots = userEditedAccountSlots[candidateId].orEmpty()
            userEditedAccountSlots = userEditedAccountSlots + (candidateId to (existingSlots + slot))
            markDecisionEdited(candidateId)
            clearItemMessage(candidateId)
        }
    }

    fun selectPreviewCategory(
        candidateId: ImportCandidateId,
        categoryId: CategoryId,
    ) {
        with(state) {
            if (previewLoading || batchRunning) return
            drafts = drafts + (candidateId to decisionFor(candidateId).copy(categoryId = categoryId))
            userEditedCategoryCandidateIds = userEditedCategoryCandidateIds + candidateId
            markDecisionEdited(candidateId)
            clearItemMessage(candidateId)
        }
    }

    fun selectPreviewAccount(
        candidateId: ImportCandidateId,
        slot: DarkImportAccountSlot,
        accountId: AccountId,
    ) {
        with(state) {
            if (previewLoading || batchRunning) return
            selectAccount(candidateId, slot, accountId)
        }
    }

    /** Updates the linked original transaction of a credit refund candidate and syncs its draft. */
    fun selectOriginalTransaction(
        candidateId: ImportCandidateId,
        text: String,
    ) {
        with(state) {
            if (previewLoading || batchRunning) return
            val next =
                decisionFor(candidateId).copy(
                    originalTransactionId = darkOriginalTransactionIdFromText(text),
                )
            drafts = drafts + (candidateId to next)
            // Mark even an explicit clear so mergePreviewDraft never revives an old default link.
            userEditedOriginalTransactionCandidateIds = userEditedOriginalTransactionCandidateIds + candidateId
            markDecisionEdited(candidateId)
            clearItemMessage(candidateId)
        }
    }

    fun selectPreviewOriginalTransaction(
        candidateId: ImportCandidateId,
        text: String,
    ) {
        with(state) { selectOriginalTransaction(candidateId, text) }
    }

    /** Updates the asset leg amount text and its exact parsed minor units in the draft. */
    fun updateAssetLegAmount(
        candidateId: ImportCandidateId,
        text: String,
    ) {
        with(state) {
            if (previewLoading || batchRunning) return
            val current = decisionFor(candidateId)
            val precision = legPrecisionFor(candidateId, current)
            val parsed = if (text.isBlank()) null else darkParseExactMinorAmount(text, precision)
            val next =
                current.copy(
                    assetLegAmountText = text,
                    assetLegMinor = parsed,
                )
            drafts = drafts + (candidateId to next)
            userEditedAssetLegCandidateIds = userEditedAssetLegCandidateIds + candidateId
            markDecisionEdited(candidateId)
            clearItemMessage(candidateId)
        }
    }

    /** Updates the credit leg amount text and its exact parsed minor units in the draft. */
    fun updateCreditLegAmount(
        candidateId: ImportCandidateId,
        text: String,
    ) {
        with(state) {
            if (previewLoading || batchRunning) return
            val current = decisionFor(candidateId)
            val precision = legPrecisionFor(candidateId, current)
            val parsed = if (text.isBlank()) null else darkParseExactMinorAmount(text, precision)
            val next =
                current.copy(
                    creditLegAmountText = text,
                    creditLegMinor = parsed,
                )
            drafts = drafts + (candidateId to next)
            userEditedCreditLegCandidateIds = userEditedCreditLegCandidateIds + candidateId
            markDecisionEdited(candidateId)
            clearItemMessage(candidateId)
        }
    }

    private fun legPrecisionFor(
        candidateId: ImportCandidateId,
        decision: DarkImportConfirmDecision,
    ): Int =
        with(state) {
            val item =
                pendingItems.firstOrNull { it.candidateId == candidateId }
                    ?: return@with DARK_IMPORT_DEFAULT_AMOUNT_PRECISION
            targetLegPrecisionFor(item.row, decision, accounts)
        }

    fun updatePreviewAssetLegAmount(
        candidateId: ImportCandidateId,
        text: String,
    ) {
        with(state) { updateAssetLegAmount(candidateId, text) }
    }

    fun updatePreviewCreditLegAmount(
        candidateId: ImportCandidateId,
        text: String,
    ) {
        with(state) { updateCreditLegAmount(candidateId, text) }
    }

    fun markDecisionEdited(candidateId: ImportCandidateId) =
        with(state) {
            draftEditVersions[candidateId] = (draftEditVersions[candidateId] ?: 0L) + 1L
            draftDirtyCandidateIds = draftDirtyCandidateIds + candidateId
        }

    fun targetLegPrecisionFor(
        row: ImportReviewRow,
        decision: DarkImportConfirmDecision,
        accounts: List<DarkImportAccountOption>,
    ): Int =
        with(state) {
            val sourcePrecision = darkImportAmountPrecision(row)
            if (row.candidateKind == "mixed_payment") {
                darkMixedTargetPrecision(accounts, decision) ?: sourcePrecision
            } else {
                sourcePrecision
            }
        }

    fun mergePreviewDraft(
        defaultDecision: DarkImportConfirmDecision,
        existing: DarkImportConfirmDecision?,
        editedSlots: Set<DarkImportAccountSlot>,
        editedCategory: Boolean = false,
        editedOriginalTransaction: Boolean = false,
        editedAssetLeg: Boolean = false,
        editedCreditLeg: Boolean = false,
        legPrecision: Int = DARK_IMPORT_DEFAULT_AMOUNT_PRECISION,
    ): DarkImportConfirmDecision =
        with(state) {
            if (existing == null) return@with defaultDecision

            fun mergeLeg(
                existingText: String,
                existingMinor: Long?,
                defaultText: String,
                defaultMinor: Long?,
                edited: Boolean,
            ): Pair<String, Long?> {
                val text = if (edited) existingText else existingText.ifBlank { defaultText }
                val minor =
                    when {
                        text.isBlank() -> if (edited) null else defaultMinor
                        // A non-blank text is always re-parsed exactly; a parse failure must never
                        // fall back to a stale minor value.
                        else -> darkParseExactMinorAmount(text, legPrecision)
                    }
                return text to minor
            }
            val (assetText, assetMinor) =
                mergeLeg(
                    existingText = existing.assetLegAmountText,
                    existingMinor = existing.assetLegMinor,
                    defaultText = defaultDecision.assetLegAmountText,
                    defaultMinor = defaultDecision.assetLegMinor,
                    edited = editedAssetLeg,
                )
            val (creditText, creditMinor) =
                mergeLeg(
                    existingText = existing.creditLegAmountText,
                    existingMinor = existing.creditLegMinor,
                    defaultText = defaultDecision.creditLegAmountText,
                    defaultMinor = defaultDecision.creditLegMinor,
                    edited = editedCreditLeg,
                )
            var merged =
                defaultDecision.copy(
                    categoryId = if (editedCategory) existing.categoryId else existing.categoryId ?: defaultDecision.categoryId,
                    originalTransactionId =
                        if (editedOriginalTransaction) {
                            existing.originalTransactionId
                        } else {
                            existing.originalTransactionId ?: defaultDecision.originalTransactionId
                        },
                    assetLegMinor = assetMinor,
                    creditLegMinor = creditMinor,
                    confirmedAtText = existing.confirmedAtText.ifBlank { defaultDecision.confirmedAtText },
                    assetLegAmountText = assetText,
                    creditLegAmountText = creditText,
                )
            for (slot in editedSlots) {
                existing.accountIdFor(slot)?.let { accountId ->
                    merged = merged.withAccountSlot(slot, accountId)
                }
            }
            merged
        }

    fun clearItemMessage(candidateId: ImportCandidateId) =
        with(state) {
            if (itemMessages.containsKey(candidateId)) {
                itemMessages = itemMessages - candidateId
            }
        }
}
