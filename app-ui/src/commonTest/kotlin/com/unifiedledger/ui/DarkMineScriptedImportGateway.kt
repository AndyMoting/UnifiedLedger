package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportConfirmationId
import com.unifiedledger.application.ImportEvidenceId
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportReceipt
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportSourceId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.shell.DarkImportAccountLinksResult
import com.unifiedledger.ui.shell.DarkImportBatchResult
import com.unifiedledger.ui.shell.DarkImportCandidateItem
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkImportConfirmResult
import com.unifiedledger.ui.shell.DarkImportFormatOption
import com.unifiedledger.ui.shell.DarkImportGateway
import com.unifiedledger.ui.shell.DarkImportIgnoreResult
import com.unifiedledger.ui.shell.DarkImportIntakeResult
import com.unifiedledger.ui.shell.DarkImportLinkWriteResult
import com.unifiedledger.ui.shell.DarkImportPendingPageResult
import com.unifiedledger.ui.shell.DarkImportPreviewResult
import com.unifiedledger.ui.shell.DarkImportRefundOptionsResult
import com.unifiedledger.ui.shell.DarkImportRefundOriginalOption
import com.unifiedledger.ui.shell.DarkImportUnknownCheckResult
import kotlinx.coroutines.CompletableDeferred

internal class DarkMineScriptedImportGateway(
    private val defaultConfirmResult: () -> DarkImportConfirmResult = {
        DarkImportConfirmResult.Accepted(
            ImportReceipt(
                requestId = ImportRequestId("receipt-default"),
                sourceId = ImportSourceId("source-1"),
                evidenceId = ImportEvidenceId("evidence-1"),
                candidateId = ImportCandidateId("candidate-1"),
                confirmationId = ImportConfirmationId("confirmation-1"),
                transactionId = null,
            ),
        )
    },
) : DarkImportGateway {
    internal class ConfirmCall(
        val candidateId: ImportCandidateId,
        val decision: DarkImportConfirmDecision,
        val existingRequest: ImportCandidateConfirmRequest?,
    )

    val formats =
        listOf(
            DarkImportFormatOption(ImportFormatId("wechat-xlsx"), "微信账单（XLSX）", available = true),
        )
    val launchedFormats = mutableListOf<ImportFormatId>()
    var listener: ((ImportFilePickResult) -> Unit)? = null
    var unsubscribed = 0
    val intakeCalls = mutableListOf<Pair<ImportFormatId, PickedImportFile>>()
    var intakeStarted: CompletableDeferred<Unit>? = null
    var intakeGate: CompletableDeferred<Unit>? = null
    var intakeResult: DarkImportIntakeResult =
        DarkImportIntakeResult.Intaken(
            outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
            sessionInputRef = "session-handle-1",
        )
    var pendingResult: DarkImportPendingPageResult =
        DarkImportPendingPageResult.Loaded(
            items = emptyList(),
            accounts = emptyList(),
            expenseCategories = emptyList(),
            incomeCategories = emptyList(),
            nextAfterCandidateId = null,
        )
    val pendingRequests = mutableListOf<Pair<String?, String?>>()
    val confirmCalls = mutableListOf<ConfirmCall>()
    val confirmResults = mutableListOf<DarkImportConfirmResult>()
    val ignoreCalls = mutableListOf<Pair<ImportCandidateId, DarkImportCandidateItem>>()
    var ignoreResult: DarkImportIgnoreResult = DarkImportIgnoreResult.Ignored
    var accountLinksResult: DarkImportAccountLinksResult =
        DarkImportAccountLinksResult.Loaded(
            links = emptyList(),
            accounts = emptyList(),
            unlinkedRowCount = 0,
        )
    var batchResult: DarkImportBatchResult = DarkImportBatchResult.Unavailable("unused")
    val confirmBatchCalls = mutableListOf<Set<ImportCandidateId>>()
    var progressToReport: Pair<Int, Int>? = null
    var observedProgressState: Pair<Int, Int>? = null
    var onProgressStateProbe: (() -> Pair<Int, Int>)? = null
    var recheckResult: DarkImportUnknownCheckResult = DarkImportUnknownCheckResult.StillUnknown("unused")
    var linkWriteResult: DarkImportLinkWriteResult = DarkImportLinkWriteResult.Failed("unused")
    var previewSessionProvider: ((String, String, AccountId?) -> DarkImportPreviewResult)? = null
    var refundOriginalOptionsResult: List<DarkImportRefundOriginalOption> = emptyList()
    var refundOptionsLoadResult: DarkImportRefundOptionsResult? = null
    var restoredDraftsResult: Map<ImportCandidateId, DarkImportConfirmDecision>? = null
    var selectionOverridesResult: Map<ImportCandidateId, Boolean> = emptyMap()
    var saveDecisionDraftResult: Boolean = true
    var saveSelectionOverrideResult: Boolean = true
    var restoredDraftsGate: CompletableDeferred<Unit>? = null
    var restoredDraftsStarted: CompletableDeferred<Unit>? = null
    var saveDraftGate: CompletableDeferred<Unit>? = null
    var saveDraftStarted: CompletableDeferred<Unit>? = null
    var saveSelectionGate: CompletableDeferred<Unit>? = null
    var saveSelectionStarted: CompletableDeferred<Unit>? = null
    var saveSelectionGateCandidate: ImportCandidateId? = null
    var confirmStarted: CompletableDeferred<Unit>? = null
    var confirmGate: CompletableDeferred<Unit>? = null
    val flushLookup = mutableMapOf<ImportCandidateId, DarkImportCandidateItem>()
    var accountLinksGate: CompletableDeferred<Unit>? = null
    var accountLinksStarted: CompletableDeferred<Unit>? = null
    var takeShareGate: CompletableDeferred<Unit>? = null
    var takeShareStarted: CompletableDeferred<Unit>? = null
    var recheckBatchResult: DarkImportUnknownCheckResult? = null
    val recheckBatchCalls = mutableListOf<Pair<ImportBatchItem, String>>()
    val takenShareDeliveryIds = mutableListOf<String>()
    val releasedShareDeliveryIds = mutableListOf<String>()
    val sharedImportFiles = mutableMapOf<String, PickedImportFile>()
    val savedDraftCalls = mutableListOf<Pair<ImportCandidateId, DarkImportConfirmDecision>>()
    val savedSelectionCalls = mutableListOf<Pair<ImportCandidateId, Boolean>>()
    val restoredDraftSessions = mutableListOf<String>()
    val restoredSelectionSessions = mutableListOf<String>()

    override suspend fun loadRefundOriginalOptions(): List<DarkImportRefundOriginalOption> =
        refundOptionsLoadResult?.let { result ->
            (result as? DarkImportRefundOptionsResult.Loaded)?.options ?: emptyList()
        } ?: refundOriginalOptionsResult

    override suspend fun loadRefundOriginalOptionsResult(): DarkImportRefundOptionsResult =
        refundOptionsLoadResult
            ?: DarkImportRefundOptionsResult.Loaded(refundOriginalOptionsResult)

    override suspend fun takeSharedImportFile(deliveryId: String): PickedImportFile? {
        takenShareDeliveryIds += deliveryId
        takeShareStarted?.complete(Unit)
        takeShareGate?.await()
        return sharedImportFiles.remove(deliveryId)
    }

    override fun releaseSharedImport(deliveryId: String) {
        releasedShareDeliveryIds += deliveryId
        sharedImportFiles.remove(deliveryId)
    }

    override suspend fun loadSavedDecisionDrafts(
        sessionInputRef: String,
        items: List<DarkImportCandidateItem>,
    ): Map<ImportCandidateId, DarkImportConfirmDecision> {
        restoredDraftSessions += sessionInputRef
        restoredDraftsStarted?.complete(Unit)
        restoredDraftsGate?.await()
        return restoredDraftsResult ?: emptyMap()
    }

    override suspend fun saveDecisionDraft(
        item: DarkImportCandidateItem,
        decision: DarkImportConfirmDecision,
    ): Boolean {
        savedDraftCalls += item.candidateId to decision
        saveDraftStarted?.complete(Unit)
        saveDraftGate?.await()
        return saveDecisionDraftResult
    }

    override suspend fun loadSessionSelectionOverrides(
        sessionInputRef: String,
        items: List<DarkImportCandidateItem>,
    ): Map<ImportCandidateId, Boolean> {
        restoredSelectionSessions += sessionInputRef
        return selectionOverridesResult
    }

    override suspend fun saveSessionSelectionOverride(
        item: DarkImportCandidateItem,
        selected: Boolean,
    ): Boolean {
        savedSelectionCalls += item.candidateId to selected
        if (saveSelectionGateCandidate == null || saveSelectionGateCandidate == item.candidateId) {
            saveSelectionStarted?.complete(Unit)
            saveSelectionGate?.await()
        }
        return saveSelectionOverrideResult
    }

    override suspend fun loadPreviewSession(
        sessionInputRef: String,
        formatId: String,
        preferredFundingAccountId: AccountId?,
    ): DarkImportPreviewResult =
        previewSessionProvider?.invoke(sessionInputRef, formatId, preferredFundingAccountId)
            ?: super.loadPreviewSession(sessionInputRef, formatId, preferredFundingAccountId)

    override suspend fun createAndLinkAccount(
        formatId: String,
        accountLinkKey: String,
        name: String,
        kind: AccountKind,
    ): DarkImportLinkWriteResult = linkWriteResult

    override suspend fun saveAccountLink(
        formatId: String,
        accountLinkKey: String,
        accountId: AccountId,
    ): DarkImportLinkWriteResult = linkWriteResult

    override suspend fun loadAccountLinks(sessionInputRef: String): DarkImportAccountLinksResult {
        accountLinksStarted?.complete(Unit)
        accountLinksGate?.await()
        return accountLinksResult
    }

    override suspend fun recheckUnknownBatchItem(
        item: ImportBatchItem,
        decisions: Map<ImportCandidateId, DarkImportConfirmDecision>,
        confirmedAt: String,
    ): DarkImportUnknownCheckResult {
        recheckBatchCalls += item to confirmedAt
        return recheckBatchResult ?: recheckResult
    }

    override suspend fun confirmBatch(
        sessionInputRef: String,
        formatId: String,
        candidateIds: Set<ImportCandidateId>,
        decisions: Map<ImportCandidateId, DarkImportConfirmDecision>,
        existingItems: List<ImportBatchItem>?,
        confirmedAt: String?,
        userEditedCategoryCandidateIds: Set<ImportCandidateId>,
        fallbackCategoryIds: Set<CategoryId>,
        onProgress: (done: Int, total: Int) -> Unit,
    ): DarkImportBatchResult {
        confirmBatchCalls += candidateIds
        progressToReport?.let { (done, total) ->
            onProgress(done, total)
            observedProgressState = onProgressStateProbe?.invoke()
        }
        return batchResult
    }

    override fun availableFormats(): List<DarkImportFormatOption> = formats

    override fun subscribePickResults(listener: ((ImportFilePickResult) -> Unit)?): () -> Unit {
        this.listener = listener
        return {
            this.listener = null
            unsubscribed += 1
        }
    }

    override fun launchFilePick(format: ImportFormatId): Boolean {
        launchedFormats += format
        return true
    }

    override suspend fun intakePickedFile(
        format: ImportFormatId,
        file: PickedImportFile,
    ): DarkImportIntakeResult {
        intakeCalls += format to file
        intakeStarted?.complete(Unit)
        intakeGate?.await()
        return intakeResult
    }

    override suspend fun loadPendingCandidates(
        sessionInputRef: String?,
        afterCandidateId: String?,
    ): DarkImportPendingPageResult {
        pendingRequests += sessionInputRef to afterCandidateId
        return pendingResult
    }

    override suspend fun confirmCandidate(
        candidateId: ImportCandidateId,
        decision: DarkImportConfirmDecision,
        existingRequest: ImportCandidateConfirmRequest?,
    ): DarkImportConfirmResult {
        confirmCalls += ConfirmCall(candidateId, decision, existingRequest)
        confirmStarted?.complete(Unit)
        confirmGate?.await()
        return if (confirmResults.isNotEmpty()) confirmResults.removeAt(0) else defaultConfirmResult()
    }

    override suspend fun loadCandidateForFlush(
        sessionInputRef: String?,
        formatId: String?,
        candidateId: ImportCandidateId,
    ): DarkImportCandidateItem? = flushLookup[candidateId]

    override suspend fun ignoreCandidate(
        candidateId: ImportCandidateId,
        item: DarkImportCandidateItem,
    ): DarkImportIgnoreResult {
        ignoreCalls += candidateId to item
        return ignoreResult
    }
}
