package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportRouteReplacementCommitResolution
import com.unifiedledger.application.ImportRouteReplacementPreview
import com.unifiedledger.application.ImportRouteReplacementPreviewFailure
import com.unifiedledger.application.ImportRouteReplacementPreviewOffer
import com.unifiedledger.application.ImportRouteReplacementPreviewResult
import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ManualRefundCandidatesResult
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.Generation
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun darkImportPreviewRouteReplacement(
    leaseScope: LedgerLeaseScope,
    transactionId: TransactionId,
): DarkRouteReplacementPreviewResult =
    withContext(Dispatchers.IO) {
        try {
            when (
                val outcome =
                    leaseScope.leasedCurrentGraph { facade, generation ->
                        val port = facade.importRouteReplacementPreview
                        if (port == null) {
                            DarkRouteReplacementPreviewResult.InvalidRead(
                                reason = ImportRouteReplacementPreviewFailure.LEDGER_READ_UNAVAILABLE,
                                message = DARK_ROUTE_REPLACEMENT_UNAVAILABLE_MESSAGE,
                            )
                        } else {
                            when (val result = port.preview(facade.ledgerId, transactionId)) {
                                is ImportRouteReplacementPreviewResult.NotOffered ->
                                    DarkRouteReplacementPreviewResult.NotOffered(result.reason)

                                is ImportRouteReplacementPreviewResult.InvalidRead ->
                                    DarkRouteReplacementPreviewResult.InvalidRead(result.reason)

                                is ImportRouteReplacementPreviewResult.Available ->
                                    darkRouteReplacementAvailablePreview(facade, result.preview, generation)
                            }
                        }
                    }
            ) {
                LeaseOutcome.NotReady ->
                    DarkRouteReplacementPreviewResult.InvalidRead(
                        reason = ImportRouteReplacementPreviewFailure.LEDGER_READ_UNAVAILABLE,
                        message = DARK_IMPORT_NOT_READY_MESSAGE,
                    )
                is LeaseOutcome.Completed -> {
                    val value = outcome.value
                    if (value is DarkRouteReplacementPreviewResult.Available && !leaseScope.isCurrentGeneration(outcome.generation)) {
                        DarkRouteReplacementPreviewResult.InvalidRead(
                            reason = ImportRouteReplacementPreviewFailure.LEDGER_READ_UNAVAILABLE,
                            message = DARK_IMPORT_GENERATION_CHANGED_MESSAGE,
                        )
                    } else {
                        value
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            DarkRouteReplacementPreviewResult.InvalidRead(
                reason = ImportRouteReplacementPreviewFailure.LEDGER_READ_UNAVAILABLE,
                message = DARK_ROUTE_REPLACEMENT_PREVIEW_FAILED_MESSAGE,
            )
        }
    }

private fun darkRouteReplacementAvailablePreview(
    facade: P503LedgerFacade,
    preview: ImportRouteReplacementPreview,
    generation: Generation?,
): DarkRouteReplacementPreviewResult.Available {
    if (preview.offer !is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer) {
        return DarkRouteReplacementPreviewResult.Available(
            preview = preview,
            transferAccounts = emptyList(),
            transferAccountsUnavailable = false,
            previewGeneration = generation,
        )
    }
    val accounts =
        if (!facade.transferOptionsWired) {
            null
        } else {
            try {
                facade.transferOptionsProvider.queryOptionsOrNull()?.ownedAssetAccounts
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
    return DarkRouteReplacementPreviewResult.Available(
        preview = preview,
        transferAccounts = accounts.orEmpty(),
        transferAccountsUnavailable = accounts == null,
        previewGeneration = generation,
    )
}

internal suspend fun darkImportLoadRouteReplacementRefundCandidates(
    leaseScope: LedgerLeaseScope,
    pageSize: Int,
    pageOffset: Int,
): DarkRouteReplacementRefundCandidatesResult =
    withContext(Dispatchers.IO) {
        try {
            when (
                val outcome =
                    leaseScope.leasedCurrentGraph { facade, _ ->
                        val port = facade.readManualRefundCandidates
                        if (port == null) {
                            DarkRouteReplacementRefundCandidatesResult.Unavailable(DARK_ROUTE_REPLACEMENT_UNAVAILABLE_MESSAGE)
                        } else {
                            val size = if (pageSize > 0) pageSize else DARK_ROUTE_REPLACEMENT_REFUND_PAGE_SIZE
                            val offset = if (pageOffset >= 0) pageOffset else 0
                            when (val page = port.readPage(facade.ledgerId, size, offset)) {
                                is ManualRefundCandidatesResult.Loaded ->
                                    DarkRouteReplacementRefundCandidatesResult.Loaded(page.candidates, page.hasMore)

                                ManualRefundCandidatesResult.Unavailable ->
                                    DarkRouteReplacementRefundCandidatesResult.Unavailable(DARK_ROUTE_REPLACEMENT_REFUND_READ_FAILED_MESSAGE)
                            }
                        }
                    }
            ) {
                LeaseOutcome.NotReady ->
                    DarkRouteReplacementRefundCandidatesResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)
                is LeaseOutcome.Completed ->
                    if (!leaseScope.isCurrentGeneration(outcome.generation)) {
                        DarkRouteReplacementRefundCandidatesResult.Unavailable(DARK_IMPORT_GENERATION_CHANGED_MESSAGE)
                    } else {
                        outcome.value
                    }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            DarkRouteReplacementRefundCandidatesResult.Unavailable(DARK_ROUTE_REPLACEMENT_REFUND_READ_FAILED_MESSAGE)
        }
    }

internal suspend fun darkImportRecheckRouteReplacementAt(
    leaseScope: LedgerLeaseScope,
    tracker: DarkImportRequestTracker,
    onWriteSuccess: () -> Unit,
    retainedRequest: ImportRouteReplacementRequest,
    expectedGeneration: Generation?,
): ImportRouteReplacementCommitResolution {
    // Recheck is a ledger-identity read, not a preview-generation gate: a post-dispatch graph
    // swap (same ledger, new generation) must still be queryable, while a different ledger is
    // refused without touching it.
    val resolvedPair: Pair<ImportRouteReplacementCommitResolution, Generation?> =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedCurrentGraph { facade, resolvedGeneration ->
                            if (facade.ledgerId != retainedRequest.identity.ledgerId) {
                                ImportRouteReplacementCommitResolution.Unavailable to resolvedGeneration
                            } else {
                                val resolved =
                                    facade.resolveRouteReplacementCommitStatus?.resolve(retainedRequest)
                                        ?: ImportRouteReplacementCommitResolution.Unavailable
                                resolved to resolvedGeneration
                            }
                        }
                ) {
                    LeaseOutcome.NotReady -> ImportRouteReplacementCommitResolution.Unavailable to null
                    is LeaseOutcome.Completed -> {
                        val value = outcome.value
                        if (!leaseScope.isCurrentGeneration(outcome.generation)) {
                            ImportRouteReplacementCommitResolution.Unavailable to outcome.generation
                        } else {
                            value
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ImportRouteReplacementCommitResolution.Unavailable to null
            }
        }
    val resolution = resolvedPair.first
    val generation = resolvedPair.second
    if (
        resolution is ImportRouteReplacementCommitResolution.MatchingReceipt &&
        generation != null &&
        !leaseScope.isCurrentGeneration(generation)
    ) {
        return ImportRouteReplacementCommitResolution.Unavailable
    }
    if (resolution is ImportRouteReplacementCommitResolution.MatchingReceipt) {
        tracker.notifyRouteReplacementWriteSuccess(retainedRequest.identity.ledgerId, resolution.receipt.requestId, onWriteSuccess)
    }
    return resolution
}
