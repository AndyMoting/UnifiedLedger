package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportReviewRowsResult
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.P503LedgerFacade
import kotlinx.coroutines.CancellationException

internal fun darkQueryCandidateDetailBoundary(
    candidateDetailBoundary: ((LedgerId, ImportCandidateId) -> ImportCandidateDetailResult)?,
    facade: P503LedgerFacade,
    ledgerId: LedgerId,
    candidateId: ImportCandidateId,
): ImportCandidateDetailResult? =
    candidateDetailBoundary?.invoke(ledgerId, candidateId)
        ?: facade.queryImportCandidateDetail?.query(ledgerId, candidateId)

internal fun darkFindReviewRow(
    facade: P503LedgerFacade,
    candidateId: ImportCandidateId,
): ImportReviewRow? {
    val result =
        try {
            facade.queryImportReviewRows?.query(facade.ledgerId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        } as? ImportReviewRowsResult.Rows
    return result?.rows?.firstOrNull { it.candidateId == candidateId }
}
