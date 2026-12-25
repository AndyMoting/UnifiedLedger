package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDecisionDraftReadResult
import com.unifiedledger.application.ImportDecisionDraftWriteResult
import com.unifiedledger.application.ImportReviewRowsResult
import com.unifiedledger.application.ImportSessionSelectionWriteResult
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.importDecisionDraftInputForRow
import com.unifiedledger.ui.importDecisionDraftMixedLegError
import com.unifiedledger.ui.restoreImportDecisionDraftForm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun darkImportLoadSavedDecisionDrafts(
    leaseScope: LedgerLeaseScope,
    sessionInputRef: String,
    items: List<DarkImportCandidateItem>,
): Map<ImportCandidateId, DarkImportConfirmDecision> =
    withContext(Dispatchers.IO) {
        try {
            when (
                val outcome =
                    leaseScope.leased { facade, _ ->
                        darkImportLoadSavedDecisionDraftsInLease(facade, sessionInputRef, items)
                    }
            ) {
                is LeaseOutcome.Completed -> outcome.value
                LeaseOutcome.NotReady -> emptyMap()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            emptyMap()
        }
    }

internal suspend fun darkImportSaveDecisionDraft(
    leaseScope: LedgerLeaseScope,
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
): Boolean =
    withContext(Dispatchers.IO) {
        try {
            when (val outcome = leaseScope.leased { facade, _ -> darkImportSaveDecisionDraftInLease(facade, item, decision) }) {
                is LeaseOutcome.Completed -> outcome.value
                LeaseOutcome.NotReady -> false
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            false
        }
    }

internal suspend fun darkImportLoadSessionSelectionOverrides(
    leaseScope: LedgerLeaseScope,
    sessionInputRef: String,
    items: List<DarkImportCandidateItem>,
): Map<ImportCandidateId, Boolean> =
    withContext(Dispatchers.IO) {
        try {
            when (
                val outcome =
                    leaseScope.leased { facade, _ ->
                        darkImportLoadSessionSelectionOverridesInLease(facade, sessionInputRef, items)
                    }
            ) {
                is LeaseOutcome.Completed -> outcome.value
                LeaseOutcome.NotReady -> emptyMap()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            emptyMap()
        }
    }

internal suspend fun darkImportSaveSessionSelectionOverride(
    leaseScope: LedgerLeaseScope,
    item: DarkImportCandidateItem,
    selected: Boolean,
): Boolean =
    withContext(Dispatchers.IO) {
        try {
            when (val outcome = leaseScope.leased { facade, _ -> darkImportSaveSessionSelectionInLease(facade, item, selected) }) {
                is LeaseOutcome.Completed -> outcome.value
                LeaseOutcome.NotReady -> false
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            false
        }
    }

internal suspend fun darkImportLoadCandidateForFlush(
    leaseScope: LedgerLeaseScope,
    sessionInputRef: String?,
    formatId: String?,
    candidateId: ImportCandidateId,
): DarkImportCandidateItem? =
    withContext(Dispatchers.IO) {
        try {
            when (
                val outcome =
                    leaseScope.leased { facade, _ ->
                        darkImportLoadCandidateForFlushInLease(facade, candidateId)
                    }
            ) {
                is LeaseOutcome.Completed -> outcome.value
                LeaseOutcome.NotReady -> null
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }
    }

private fun darkImportLoadSavedDecisionDraftsInLease(
    facade: P503LedgerFacade,
    sessionInputRef: String,
    items: List<DarkImportCandidateItem>,
): Map<ImportCandidateId, DarkImportConfirmDecision> {
    if (items.isEmpty()) return emptyMap()
    val rows = items.map { it.row }
    val legacy = darkRestoreSavedDrafts(facade, sessionInputRef, rows)
    val port = facade.importDecisionDraft
    val result = LinkedHashMap<ImportCandidateId, DarkImportConfirmDecision>()
    for (item in items) {
        val row = item.row
        var form: ImportDecisionDraft? = null
        if (port != null) {
            val read =
                try {
                    port.load(facade.ledgerId, item.candidateId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    null
                }
            if (read is ImportDecisionDraftReadResult.Found) {
                val input = read.draft.input
                val targetPrecision =
                    if (row.candidateKind == "mixed_payment") {
                        darkImportMixedTargetPrecisionForIds(facade, input.assetAccountId, input.creditLiabilityAccountId)
                    } else {
                        null
                    }
                val precision =
                    if (input.shape == com.unifiedledger.application.ImportDecisionDraftShape.MIXED_PAYMENT) {
                        targetPrecision
                    } else {
                        null
                    }
                form = restoreImportDecisionDraftForm(row, input, precision)
            }
        }
        val resolved = form ?: legacy[item.candidateId] ?: continue
        val mixedPrecision =
            if (row.candidateKind == "mixed_payment") {
                darkImportMixedTargetPrecisionForIds(facade, resolved.assetAccountId, resolved.creditLiabilityAccountId)
            } else {
                null
            }
        result[item.candidateId] =
            darkImportDecisionFromDraft(
                resolved,
                row,
                facade.parseAmount,
                facade.currency,
                mixedTargetPrecision = mixedPrecision,
            )
    }
    return result
}

private fun darkImportLoadCandidateForFlushInLease(
    facade: P503LedgerFacade,
    candidateId: ImportCandidateId,
): DarkImportCandidateItem? {
    val query = facade.queryImportReviewRows ?: return null
    val result =
        try {
            query.queryRowsForCandidates(facade.ledgerId, listOf(candidateId.value))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }
    val rows = (result as? ImportReviewRowsResult.Rows)?.rows ?: return null
    val row = rows.firstOrNull { it.candidateId == candidateId } ?: return null
    return darkImportPreviewItem(facade, row, draft = null)
}

private fun darkImportSaveDecisionDraftInLease(
    facade: P503LedgerFacade,
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
): Boolean {
    val port = facade.importDecisionDraft ?: return false
    val row = item.row
    val currency = darkImportRowCurrency(row) ?: facade.currency
    val mixedTargetPrecision =
        if (row.candidateKind == "mixed_payment") {
            darkImportMixedTargetPrecisionForIds(facade, decision.assetAccountId, decision.creditLiabilityAccountId)
                ?: run {
                    if (decision.assetLegAmountText.isNotBlank() || decision.creditLegAmountText.isNotBlank()) {
                        return false
                    }
                    null
                }
        } else {
            null
        }
    val form = darkImportDecisionDraftOf(row, decision, facade, mixedTargetPrecision)
    // A non-blank leg must be representable losslessly at the target precision; refusing
    // the save keeps the local draft dirty instead of silently erasing the user input.
    if (importDecisionDraftMixedLegError(row, form, facade.parseAmount, currency, mixedTargetPrecision) != null) {
        return false
    }
    val input =
        importDecisionDraftInputForRow(
            row,
            form,
            facade.parseAmount,
            currency,
            mixedTargetPrecision = mixedTargetPrecision,
        ) ?: return false
    if (mixedTargetPrecision != null) {
        if (form.assetLegAmountText.isNotBlank() && input.assetLegMinor == null) return false
        if (form.creditLegAmountText.isNotBlank() && input.creditLegMinor == null) return false
    }
    val now = facade.ledgerClock.now().toString()
    val read =
        try {
            port.load(facade.ledgerId, item.candidateId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            return false
        }
    val expectedRevision = (read as? ImportDecisionDraftReadResult.Found)?.draft?.revision
    val write =
        try {
            port.save(facade.ledgerId, item.candidateId, input, expectedRevision, now)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            return false
        }
    // A revision conflict means another editor advanced the stored revision; blindly retrying
    // with this stale input would overwrite that newer edit. Keep the local draft dirty and
    // let the user retry from the latest state instead.
    return write is ImportDecisionDraftWriteResult.Saved
}

private fun darkImportLoadSessionSelectionOverridesInLease(
    facade: P503LedgerFacade,
    sessionInputRef: String,
    items: List<DarkImportCandidateItem>,
): Map<ImportCandidateId, Boolean> {
    val port = facade.importSessionSelection ?: return emptyMap()
    val result = LinkedHashMap<ImportCandidateId, Boolean>()
    for (item in items) {
        val ordinal = item.sessionRecordOrdinal ?: continue
        val ref = item.sourceInputRef.ifBlank { sessionInputRef }
        if (ref.isBlank()) continue
        val record =
            try {
                port.readSelection(facade.ledgerId, ref, ordinal)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            } ?: continue
        val overrideSelected = record.overrideSelected ?: continue
        result[item.candidateId] = overrideSelected
    }
    return result
}

private fun darkImportSaveSessionSelectionInLease(
    facade: P503LedgerFacade,
    item: DarkImportCandidateItem,
    selected: Boolean,
): Boolean {
    val port = facade.importSessionSelection ?: return false
    val ordinal = item.sessionRecordOrdinal ?: return false
    val ref = item.sourceInputRef
    if (ref.isBlank()) return false
    val result =
        try {
            port.recordSelection(facade.ledgerId, ref, ordinal, selected)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }
    return result is ImportSessionSelectionWriteResult.Recorded
}
