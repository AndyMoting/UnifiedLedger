package com.unifiedledger.ui

import com.unifiedledger.application.ConfirmedExpenseReceipt
import com.unifiedledger.application.ConfirmedIncomeReceipt
import com.unifiedledger.application.ConfirmedTransferReceipt
import com.unifiedledger.application.CurrentVersionRow
import com.unifiedledger.application.ImportAccountLinkReadPort
import com.unifiedledger.application.ImportAccountLinkSummary
import com.unifiedledger.application.ImportCandidateDetailRow
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDecisionDraftInput
import com.unifiedledger.application.ImportMappingRecord
import com.unifiedledger.application.ImportReviewReadPort
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportReviewRowsPage
import com.unifiedledger.application.ImportSessionPrefillReadPort
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.ManualExpenseCommitRecord
import com.unifiedledger.application.ManualIncomeCommitRecord
import com.unifiedledger.application.ManualTransferCommitRecord
import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.LedgerId

internal class FakeStateReadPort : LedgerCurrentStateReadPort {
    override fun loadCurrentRows(ledgerId: LedgerId): List<CurrentVersionRow> = emptyList()

    override fun findManualExpenseByRequest(
        ledgerId: LedgerId,
        requestId: RequestId,
    ): ManualExpenseCommitRecord? = null

    override fun findManualExpenseByReceipt(
        ledgerId: LedgerId,
        receipt: ConfirmedExpenseReceipt,
    ): ManualExpenseCommitRecord? = null

    override fun findManualIncomeByRequest(
        ledgerId: LedgerId,
        requestId: RequestId,
    ): ManualIncomeCommitRecord? = null

    override fun findManualIncomeByReceipt(
        ledgerId: LedgerId,
        receipt: ConfirmedIncomeReceipt,
    ): ManualIncomeCommitRecord? = null

    override fun findManualTransferByRequest(
        ledgerId: LedgerId,
        requestId: RequestId,
    ): ManualTransferCommitRecord? = null

    override fun findManualTransferByReceipt(
        ledgerId: LedgerId,
        receipt: ConfirmedTransferReceipt,
    ): ManualTransferCommitRecord? = null
}

internal class FakeImportReadPort : ImportReviewReadPort {
    var rows: List<ImportReviewRow> = emptyList()
    var sessionPageBehavior: ((String, Long, String?) -> ImportReviewRowsPage)? = null
    var ledgerPageBehavior: ((Long, String?) -> ImportReviewRowsPage)? = null
    var candidateIdQueryCount = 0
    var candidateIdQueryError: Throwable? = null
    var ledgerCountCalls = 0
    var sessionCountCalls = 0
    val details = mutableMapOf<ImportCandidateId, ImportCandidateDetailRow>()

    override fun loadImportReviewRows(ledgerId: LedgerId): List<ImportReviewRow> = rows

    override fun countImportReviewRows(
        ledgerId: LedgerId,
        onlyExpenseAndIncome: Boolean,
    ): Int? {
        ledgerCountCalls += 1
        return null
    }

    override fun countImportReviewRowsForSession(
        ledgerId: LedgerId,
        sessionInputRef: String,
        onlyExpenseAndIncome: Boolean,
    ): Int? {
        sessionCountCalls += 1
        return null
    }

    override fun loadImportReviewPage(
        ledgerId: LedgerId,
        pageSize: Long,
        afterCandidateId: String?,
    ): ImportReviewRowsPage =
        ledgerPageBehavior?.invoke(pageSize, afterCandidateId)
            ?: throw UnsupportedOperationException("ledger page read is not stubbed in this test")

    override fun loadImportReviewRowsForSessionPage(
        ledgerId: LedgerId,
        sessionInputRef: String,
        pageSize: Long,
        afterCandidateId: String?,
    ): ImportReviewRowsPage =
        sessionPageBehavior?.invoke(sessionInputRef, pageSize, afterCandidateId)
            ?: ImportReviewRowsPage(rows.filter { it.sourceInputRef == sessionInputRef }, null)

    override fun loadImportReviewRowsForCandidateIds(
        ledgerId: LedgerId,
        candidateIds: Collection<String>,
    ): List<ImportReviewRow> {
        candidateIdQueryCount += 1
        candidateIdQueryError?.let { throw it }
        return rows.filter { it.candidateId.value in candidateIds }
    }

    override fun loadImportCandidateDetail(
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
    ): ImportCandidateDetailRow? = details[candidateId]
}

internal class FakeAccountLinkRead : ImportAccountLinkReadPort {
    var summaries: List<ImportAccountLinkSummary> = emptyList()
    var mappings: Map<String, AccountId> = emptyMap()
    var unlinkedCount = 0

    override fun loadSessionAccountLinks(
        ledgerId: LedgerId,
        inputRef: String,
    ): List<ImportAccountLinkSummary> = summaries

    override fun loadAccountMappings(
        ledgerId: LedgerId,
        formatId: String,
    ): Map<String, AccountId> = mappings

    override fun countUnlinkedSessionPaymentCandidates(
        ledgerId: LedgerId,
        inputRef: String,
    ): Int = unlinkedCount
}

internal class FakePrefillRead : ImportSessionPrefillReadPort {
    var drafts: Map<ImportCandidateId, ImportDecisionDraftInput> = emptyMap()
    var mappings: List<ImportMappingRecord> = emptyList()

    override fun loadSessionDecisionDrafts(
        ledgerId: LedgerId,
        inputRef: String,
    ): Map<ImportCandidateId, ImportDecisionDraftInput> = drafts

    override fun loadAllImportMappings(ledgerId: LedgerId): List<ImportMappingRecord> = mappings
}
