package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportReviewRowsPageResult
import com.unifiedledger.application.QueryImportReviewRows
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun darkImportLoadPreviewSession(
    leaseScope: LedgerLeaseScope,
    candidateDetailBoundary: ((LedgerId, ImportCandidateId) -> ImportCandidateDetailResult)?,
    sessionInputRef: String,
    formatId: String,
    preferredFundingAccountId: AccountId?,
): DarkImportPreviewResult =
    withContext(Dispatchers.IO) {
        try {
            when (
                val outcome =
                    leaseScope.leased { facade, _ ->
                        darkImportLoadPreviewSessionInLease(facade, candidateDetailBoundary, sessionInputRef, formatId, preferredFundingAccountId)
                    }
            ) {
                is LeaseOutcome.Completed -> outcome.value
                LeaseOutcome.NotReady -> DarkImportPreviewResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            DarkImportPreviewResult.Unavailable(DARK_IMPORT_READ_FAILED_MESSAGE)
        }
    }

private fun darkImportLoadAllPreviewSessionPage(
    query: QueryImportReviewRows,
    ledgerId: LedgerId,
    sessionInputRef: String,
): ImportReviewRowsPageResult {
    val allRows = mutableListOf<ImportReviewRow>()
    val seenCandidateIds = mutableSetOf<ImportCandidateId>()
    val seenCursors = mutableSetOf<String>()
    var afterCandidateId: String? = null
    var pageCount = 0
    while (true) {
        if (pageCount >= DARK_IMPORT_PREVIEW_MAX_PAGES) return ImportReviewRowsPageResult.Unavailable
        pageCount += 1
        val page =
            try {
                query.querySessionPage(
                    ledgerId,
                    sessionInputRef,
                    DARK_IMPORT_PREVIEW_PAGE_SIZE,
                    afterCandidateId,
                    includeTotalCount = false,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ImportReviewRowsPageResult.Unavailable
            }
        if (page !is ImportReviewRowsPageResult.Page) return ImportReviewRowsPageResult.Unavailable
        val nextCursor = page.nextAfterCandidateId?.takeIf { it.isNotBlank() }
        if (page.rows.isEmpty()) {
            if (nextCursor != null) return ImportReviewRowsPageResult.Unavailable
            break
        }
        for (row in page.rows) {
            if (seenCandidateIds.add(row.candidateId)) {
                allRows += row
            }
        }
        if (nextCursor == null) break
        if (nextCursor == afterCandidateId || !seenCursors.add(nextCursor)) {
            return ImportReviewRowsPageResult.Unavailable
        }
        afterCandidateId = nextCursor
    }
    return ImportReviewRowsPageResult.Page(rows = allRows, nextAfterCandidateId = null)
}

private fun darkImportLoadPreviewSessionInLease(
    facade: P503LedgerFacade,
    candidateDetailBoundary: ((LedgerId, ImportCandidateId) -> ImportCandidateDetailResult)?,
    sessionInputRef: String,
    formatId: String,
    preferredFundingAccountId: AccountId? = null,
): DarkImportPreviewResult {
    val query =
        facade.queryImportReviewRows
            ?: return DarkImportPreviewResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)
    val page =
        try {
            darkImportLoadAllPreviewSessionPage(query, facade.ledgerId, sessionInputRef)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            ImportReviewRowsPageResult.Unavailable
        }
    if (page !is ImportReviewRowsPageResult.Page) {
        return DarkImportPreviewResult.Unavailable(DARK_IMPORT_READ_FAILED_MESSAGE)
    }
    // Keep explicitly deselected rows visible in preview so the user can re-select them; the
    // selection seeding below still honors sessionSelectedOverride = false as a deselection.
    val rows = page.rows
    val savedDrafts = darkRestoreSavedDrafts(facade, sessionInputRef, rows)
    val sessionLinks =
        try {
            facade.importAccountLinkRead?.loadSessionAccountLinks(facade.ledgerId, sessionInputRef)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }.orEmpty()
    val accountMappings = LinkedHashMap<String, AccountId>()
    val inlineMappings =
        try {
            facade.importAccountLinkRead?.loadAccountMappings(facade.ledgerId, formatId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }
    inlineMappings?.let(accountMappings::putAll)
    sessionLinks.forEach { link ->
        link.mappedAccountId?.let { accountMappings[link.accountLinkKey] = it }
    }
    val initialOptions = darkImportLoadInitialOptions(facade)
    val outcome =
        darkPrefillImportDrafts(
            facade = facade,
            candidateDetailBoundary = candidateDetailBoundary,
            rows = rows,
            formatId = formatId,
            savedDrafts = savedDrafts,
            allowedScope = darkImportAllowedScopeOf(initialOptions),
            initialOptions = initialOptions,
            accountMappings = accountMappings,
            sessionBoundAssetAccountIds = sessionLinks.mapNotNull { it.mappedAccountId },
            preferredFundingAccountId = preferredFundingAccountId,
        )
    val items =
        rows.mapNotNull { row ->
            val draft = outcome.drafts[row.candidateId] ?: savedDrafts[row.candidateId]
            darkImportPreviewItem(
                facade = facade,
                row = row,
                draft = draft,
                baseDraft = outcome.baseDrafts[row.candidateId],
            )
        }
    return DarkImportPreviewResult.Loaded(
        DarkImportPreviewSession(
            sessionInputRef = sessionInputRef,
            formatId = formatId,
            items = items,
            accounts = outcome.accounts,
            expenseCategories = outcome.expenseCategories,
            incomeCategories = outcome.incomeCategories,
            nextAfterCandidateId = page.nextAfterCandidateId,
            fallbackCategoryIds = darkImportFallbackCategoryIdsOf(outcome.fallbackCategories),
        ),
    )
}
