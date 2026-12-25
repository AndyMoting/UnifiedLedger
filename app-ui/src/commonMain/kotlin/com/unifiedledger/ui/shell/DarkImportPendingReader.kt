package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDecisionDraftInput
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportReviewRowsPageResult
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.restoreImportDecisionDrafts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun darkImportLoadPendingCandidates(
    leaseScope: LedgerLeaseScope,
    candidateDetailBoundary: ((LedgerId, ImportCandidateId) -> ImportCandidateDetailResult)?,
    sessionInputRef: String?,
    afterCandidateId: String?,
): DarkImportPendingPageResult =
    withContext(Dispatchers.IO) {
        try {
            when (
                val outcome =
                    leaseScope.leased { facade, _ ->
                        darkImportLoadPendingInLease(facade, candidateDetailBoundary, sessionInputRef, afterCandidateId)
                    }
            ) {
                is LeaseOutcome.Completed -> outcome.value
                LeaseOutcome.NotReady -> DarkImportPendingPageResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            DarkImportPendingPageResult.Unavailable(DARK_IMPORT_READ_FAILED_MESSAGE)
        }
    }

private fun darkImportLoadPendingInLease(
    facade: P503LedgerFacade,
    candidateDetailBoundary: ((LedgerId, ImportCandidateId) -> ImportCandidateDetailResult)?,
    sessionInputRef: String?,
    afterCandidateId: String?,
): DarkImportPendingPageResult {
    val query = facade.queryImportReviewRows ?: return DarkImportPendingPageResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)
    val pendingRows = ArrayList<ImportReviewRow>()
    val seenCandidateIds = HashSet<ImportCandidateId>()
    val seenCursors = HashSet<String>()
    var cursor = afterCandidateId?.takeIf { it.isNotBlank() }
    cursor?.let(seenCursors::add)
    var nextAfterCandidateId: String? = null
    var reachedKeysetEnd = false
    var pagesRead = 0
    while (true) {
        if (pagesRead >= DARK_IMPORT_PENDING_MAX_PAGES) break
        pagesRead += 1
        val page =
            try {
                if (sessionInputRef != null) {
                    query.querySessionPage(
                        facade.ledgerId,
                        sessionInputRef,
                        DARK_IMPORT_PENDING_PAGE_SIZE,
                        cursor,
                        includeTotalCount = false,
                    )
                } else {
                    query.queryPage(
                        facade.ledgerId,
                        DARK_IMPORT_PENDING_PAGE_SIZE,
                        cursor,
                        includeTotalCount = false,
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ImportReviewRowsPageResult.Unavailable
            }
        if (page !is ImportReviewRowsPageResult.Page) {
            return DarkImportPendingPageResult.Unavailable(DARK_IMPORT_READ_FAILED_MESSAGE)
        }
        pendingRows.addAll(
            page.rows.filter { row ->
                row.candidateStatus == "pending_confirmation" &&
                    row.sessionSelectedOverride != false &&
                    seenCandidateIds.add(row.candidateId)
            },
        )
        val pageCursor = page.nextAfterCandidateId?.takeIf { it.isNotBlank() }
        if (pageCursor == null || !seenCursors.add(pageCursor)) {
            // The keyset ended, or a cursor that fails to advance would otherwise loop forever
            // and leave a stale 「加载更多」 affordance: stop with no next cursor.
            nextAfterCandidateId = null
            reachedKeysetEnd = true
            break
        }
        nextAfterCandidateId = pageCursor
        if (pendingRows.size.toLong() >= DARK_IMPORT_PENDING_PAGE_SIZE) break
        cursor = pageCursor
    }
    val resolvedNextAfterCandidateId = if (reachedKeysetEnd) null else nextAfterCandidateId
    val sessionRefs =
        (listOfNotNull(sessionInputRef) + pendingRows.map { it.sourceInputRef })
            .filter { it.isNotBlank() }
            .distinct()
    val savedDraftInputs = LinkedHashMap<ImportCandidateId, ImportDecisionDraftInput>()
    sessionRefs.forEach { ref ->
        savedDraftInputs.putAll(darkLoadSessionDrafts(facade, ref))
    }
    val savedDrafts =
        restoreImportDecisionDrafts(pendingRows, savedDraftInputs) { row, input ->
            if (row.candidateKind == "mixed_payment") {
                darkImportMixedTargetPrecisionForIds(facade, input.assetAccountId, input.creditLiabilityAccountId)
            } else {
                null
            }
        }
    val drafts = LinkedHashMap<ImportCandidateId, ImportDecisionDraft>()
    val baseDrafts = LinkedHashMap<ImportCandidateId, ImportDecisionDraft>()
    val groups = pendingRows.groupBy { row -> row.sessionFormatId?.trim()?.takeIf { it.isNotEmpty() } }
    for ((formatId, groupRows) in groups) {
        val (accountMappings, boundAssetIds) =
            darkLoadPendingAccountMappings(facade, formatId, sessionRefs, groupRows)
        val initialOptions = darkImportLoadInitialOptions(facade)
        val outcome =
            darkPrefillImportDrafts(
                facade = facade,
                candidateDetailBoundary = candidateDetailBoundary,
                rows = groupRows,
                formatId = formatId,
                savedDrafts = savedDrafts,
                allowedScope = darkImportAllowedScopeOf(initialOptions),
                initialOptions = initialOptions,
                accountMappings = accountMappings,
                sessionBoundAssetAccountIds = boundAssetIds,
            )
        drafts.putAll(outcome.drafts)
        baseDrafts.putAll(outcome.baseDrafts)
    }
    val finalOptions = darkImportLoadFinalOptions(facade)
    val (finalExpenseCategories, finalIncomeCategories) = darkImportCategoryOptionListsOf(finalOptions)
    val items =
        pendingRows.mapNotNull { row ->
            val draft = drafts[row.candidateId] ?: savedDrafts[row.candidateId]
            darkImportPreviewItem(
                facade = facade,
                row = row,
                draft = draft,
                baseDraft = baseDrafts[row.candidateId],
            )
        }
    return DarkImportPendingPageResult.Loaded(
        items = items,
        accounts = darkImportAccountOptionsFrom(finalOptions.expenseOptions, finalOptions.incomeOptions, finalOptions.transferOptions, facade),
        expenseCategories = finalExpenseCategories,
        incomeCategories = finalIncomeCategories,
        nextAfterCandidateId = resolvedNextAfterCandidateId,
    )
}

private fun darkLoadPendingAccountMappings(
    facade: P503LedgerFacade,
    formatId: String?,
    sessionRefs: List<String>,
    rows: List<ImportReviewRow>,
): Pair<Map<String, AccountId>, List<AccountId>> {
    val mappings = LinkedHashMap<String, AccountId>()
    val boundAssetIds = ArrayList<AccountId>()
    if (formatId != null) {
        val formatMappings =
            try {
                facade.importAccountLinkRead?.loadAccountMappings(facade.ledgerId, formatId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        formatMappings?.let(mappings::putAll)
    }
    val refs = (sessionRefs + rows.map { it.sourceInputRef }).filter { it.isNotBlank() }.distinct()
    refs.forEach { ref ->
        val sessionLinks =
            try {
                facade.importAccountLinkRead?.loadSessionAccountLinks(facade.ledgerId, ref)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }.orEmpty()
        sessionLinks.forEach { link ->
            val mapped = link.mappedAccountId ?: return@forEach
            mappings[link.accountLinkKey] = mapped
            boundAssetIds += mapped
        }
    }
    return mappings to boundAssetIds.distinct()
}

private fun darkLoadSessionDrafts(
    facade: P503LedgerFacade,
    sessionInputRef: String?,
): Map<ImportCandidateId, ImportDecisionDraftInput> {
    if (sessionInputRef == null) return emptyMap()
    val port = facade.importSessionPrefillRead ?: return emptyMap()
    return try {
        port.loadSessionDecisionDrafts(facade.ledgerId, sessionInputRef)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        emptyMap()
    }
}
