package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRouteReplacementCommitResolution
import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.Generation
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportFilePickResult
import com.unifiedledger.ui.ImportTemplateDownloadResult
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.PickedImportFile

class LedgerLeaseDarkImportGateway(
    private val leaseScope: LedgerLeaseScope,
    private val onWriteSuccess: () -> Unit = {},
    // Test seam for the candidate-detail read boundary; production keeps null and reads through
    // facade.queryImportCandidateDetail. Never used to bypass any ledger authorization.
    private val candidateDetailBoundary: ((LedgerId, ImportCandidateId) -> ImportCandidateDetailResult)? = null,
) : DarkImportGateway {
    // Per-instance collaborators: unresolved route snapshots, positive formal-confirm stage proof,
    // and route-replacement write-success notification dedup. Created once per gateway instance.
    private val requestTracker = DarkImportRequestTracker()

    override fun availableFormats(): List<DarkImportFormatOption> = darkImportAvailableFormats(leaseScope)

    override fun subscribePickResults(listener: ((ImportFilePickResult) -> Unit)?): () -> Unit = darkImportSubscribePickResults(leaseScope, listener)

    override val templateDownloadAvailable: Boolean
        get() = darkImportTemplateDownloadAvailable(leaseScope)

    override fun launchTemplateDownload(): Boolean = darkImportLaunchTemplateDownload(leaseScope)

    override fun subscribeTemplateResults(listener: (ImportTemplateDownloadResult) -> Unit): () -> Unit = darkImportSubscribeTemplateResults(leaseScope, listener)

    override fun launchFilePick(format: ImportFormatId): Boolean = darkImportLaunchFilePick(leaseScope, format)

    override suspend fun intakePickedFile(
        format: ImportFormatId,
        file: PickedImportFile,
    ): DarkImportIntakeResult = darkImportIntakePickedFile(leaseScope, format, file) {}

    override suspend fun intakePickedFile(
        format: ImportFormatId,
        file: PickedImportFile,
        onProgress: (DarkImportProgress) -> Unit,
    ): DarkImportIntakeResult = darkImportIntakePickedFile(leaseScope, format, file, onProgress)

    override suspend fun loadPendingCandidates(
        sessionInputRef: String?,
        afterCandidateId: String?,
    ): DarkImportPendingPageResult = darkImportLoadPendingCandidates(leaseScope, candidateDetailBoundary, sessionInputRef, afterCandidateId)

    override suspend fun confirmCandidate(
        candidateId: ImportCandidateId,
        decision: DarkImportConfirmDecision,
        existingRequest: ImportCandidateConfirmRequest?,
    ): DarkImportConfirmResult =
        darkImportConfirmCandidate(
            leaseScope = leaseScope,
            tracker = requestTracker,
            candidateDetailBoundary = candidateDetailBoundary,
            onWriteSuccess = onWriteSuccess,
            candidateId = candidateId,
            decision = decision,
            existingRequest = existingRequest,
        )

    override suspend fun recheckUnknownCandidate(
        candidateId: ImportCandidateId,
        decision: DarkImportConfirmDecision,
        existingRequest: ImportCandidateConfirmRequest,
        routeRequestId: ImportRequestId?,
        routePreAppendUnknown: Boolean,
    ): DarkImportConfirmResult =
        darkImportRecheckUnknownCandidate(
            leaseScope = leaseScope,
            tracker = requestTracker,
            candidateDetailBoundary = candidateDetailBoundary,
            onWriteSuccess = onWriteSuccess,
            candidateId = candidateId,
            decision = decision,
            existingRequest = existingRequest,
            routeRequestId = routeRequestId,
            routePreAppendUnknown = routePreAppendUnknown,
        )

    override suspend fun ignoreCandidate(
        candidateId: ImportCandidateId,
        item: DarkImportCandidateItem,
    ): DarkImportIgnoreResult = darkImportIgnoreCandidate(leaseScope, candidateId, item)

    override suspend fun loadAccountLinks(sessionInputRef: String): DarkImportAccountLinksResult = darkImportLoadAccountLinks(leaseScope, sessionInputRef)

    override suspend fun saveAccountLink(
        formatId: String,
        accountLinkKey: String,
        accountId: AccountId,
    ): DarkImportLinkWriteResult = darkImportSaveAccountLink(leaseScope, onWriteSuccess, formatId, accountLinkKey, accountId)

    override suspend fun createAndLinkAccount(
        formatId: String,
        accountLinkKey: String,
        name: String,
        kind: AccountKind,
    ): DarkImportLinkWriteResult = darkImportCreateAndLinkAccount(leaseScope, onWriteSuccess, formatId, accountLinkKey, name, kind)

    override suspend fun loadPreviewSession(
        sessionInputRef: String,
        formatId: String,
    ): DarkImportPreviewResult = loadPreviewSession(sessionInputRef, formatId, null)

    override suspend fun loadPreviewSession(
        sessionInputRef: String,
        formatId: String,
        preferredFundingAccountId: AccountId?,
    ): DarkImportPreviewResult = darkImportLoadPreviewSession(leaseScope, candidateDetailBoundary, sessionInputRef, formatId, preferredFundingAccountId)

    override suspend fun loadRefundOriginalOptions(): List<DarkImportRefundOriginalOption> = darkImportLoadRefundOriginalOptions(leaseScope)

    override suspend fun loadRefundOriginalOptionsResult(): DarkImportRefundOptionsResult = darkImportLoadRefundOriginalOptionsResult(leaseScope)

    override suspend fun takeSharedImportFile(deliveryId: String): PickedImportFile? = darkImportTakeSharedImportFile(leaseScope, deliveryId)

    override fun releaseSharedImport(deliveryId: String) = darkImportReleaseSharedImport(leaseScope, deliveryId)

    override suspend fun loadSavedDecisionDrafts(
        sessionInputRef: String,
        items: List<DarkImportCandidateItem>,
    ): Map<ImportCandidateId, DarkImportConfirmDecision> = darkImportLoadSavedDecisionDrafts(leaseScope, sessionInputRef, items)

    override suspend fun saveDecisionDraft(
        item: DarkImportCandidateItem,
        decision: DarkImportConfirmDecision,
    ): Boolean = darkImportSaveDecisionDraft(leaseScope, item, decision)

    override suspend fun loadSessionSelectionOverrides(
        sessionInputRef: String,
        items: List<DarkImportCandidateItem>,
    ): Map<ImportCandidateId, Boolean> = darkImportLoadSessionSelectionOverrides(leaseScope, sessionInputRef, items)

    override suspend fun saveSessionSelectionOverride(
        item: DarkImportCandidateItem,
        selected: Boolean,
    ): Boolean = darkImportSaveSessionSelectionOverride(leaseScope, item, selected)

    override suspend fun loadCandidateForFlush(
        sessionInputRef: String?,
        formatId: String?,
        candidateId: ImportCandidateId,
    ): DarkImportCandidateItem? = darkImportLoadCandidateForFlush(leaseScope, sessionInputRef, formatId, candidateId)

    // ---- Feature #6: availability, context and session management / route replacement ----

    override val sessionManagementAvailable: Boolean
        get() = darkImportSessionManagementAvailable(leaseScope)

    override val routeReplacementAvailable: Boolean
        get() = darkImportRouteReplacementAvailable(leaseScope)

    override val ledgerId: LedgerId?
        get() = darkImportLedgerId(leaseScope)

    override fun currentTimeText(): String? = darkImportCurrentTimeText(leaseScope)

    override fun nextImportSessionUndoRequestId(): String? = darkImportNextImportSessionUndoRequestId(leaseScope)

    override fun nextRouteReplacementRequestId(): String? = darkImportNextRouteReplacementRequestId(leaseScope)

    override suspend fun loadImportSessions(
        pageSize: Int,
        afterInputRef: String?,
    ): DarkImportSessionsResult = darkImportLoadSessions(leaseScope, pageSize, afterInputRef)

    override suspend fun loadImportSessionDetail(inputRef: String): DarkImportSessionDetailResult = darkImportLoadSessionDetail(leaseScope, inputRef)

    override fun isCurrentGeneration(generation: Generation?): Boolean = leaseScope.isCurrentGeneration(generation)

    override suspend fun previewImportSessionUndo(inputRef: String): DarkImportSessionUndoPreviewResult = darkImportPreviewSessionUndo(leaseScope, inputRef)

    override suspend fun executeImportSessionUndo(request: ImportSessionUndoRequest): DarkImportSessionUndoExecutionResult = executeImportSessionUndoAt(request, null) {}

    override suspend fun executeImportSessionUndoAt(
        request: ImportSessionUndoRequest,
        expectedGeneration: Generation?,
    ): DarkImportSessionUndoExecutionResult = executeImportSessionUndoAt(request, expectedGeneration) {}

    override suspend fun executeImportSessionUndoAt(
        request: ImportSessionUndoRequest,
        expectedGeneration: Generation?,
        onDispatched: () -> Unit,
    ): DarkImportSessionUndoExecutionResult = darkImportExecuteImportSessionUndoAt(leaseScope, onWriteSuccess, request, expectedGeneration, onDispatched)

    override suspend fun previewRouteReplacement(transactionId: TransactionId): DarkRouteReplacementPreviewResult = darkImportPreviewRouteReplacement(leaseScope, transactionId)

    override suspend fun loadRouteReplacementRefundCandidates(
        pageSize: Int,
        pageOffset: Int,
    ): DarkRouteReplacementRefundCandidatesResult = darkImportLoadRouteReplacementRefundCandidates(leaseScope, pageSize, pageOffset)

    override suspend fun executeRouteReplacement(request: ImportRouteReplacementRequest): DarkRouteReplacementExecutionResult = executeRouteReplacementAt(request, null) {}

    override suspend fun executeRouteReplacementAt(
        request: ImportRouteReplacementRequest,
        expectedGeneration: Generation?,
    ): DarkRouteReplacementExecutionResult = executeRouteReplacementAt(request, expectedGeneration) {}

    override suspend fun executeRouteReplacementAt(
        request: ImportRouteReplacementRequest,
        expectedGeneration: Generation?,
        onDispatched: () -> Unit,
    ): DarkRouteReplacementExecutionResult = darkImportExecuteRouteReplacementAt(leaseScope, requestTracker, onWriteSuccess, request, expectedGeneration, onDispatched)

    override suspend fun recheckRouteReplacement(retainedRequest: ImportRouteReplacementRequest): ImportRouteReplacementCommitResolution = recheckRouteReplacementAt(retainedRequest, null)

    @Suppress("UNUSED_PARAMETER")
    override suspend fun recheckRouteReplacementAt(
        retainedRequest: ImportRouteReplacementRequest,
        expectedGeneration: Generation?,
    ): ImportRouteReplacementCommitResolution = darkImportRecheckRouteReplacementAt(leaseScope, requestTracker, onWriteSuccess, retainedRequest, expectedGeneration)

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
    ): DarkImportBatchResult =
        darkImportConfirmBatch(
            leaseScope = leaseScope,
            tracker = requestTracker,
            candidateDetailBoundary = candidateDetailBoundary,
            onWriteSuccess = onWriteSuccess,
            sessionInputRef = sessionInputRef,
            formatId = formatId,
            candidateIds = candidateIds,
            decisions = decisions,
            existingItems = existingItems,
            confirmedAt = confirmedAt,
            userEditedCategoryCandidateIds = userEditedCategoryCandidateIds,
            fallbackCategoryIds = fallbackCategoryIds,
            onProgress = onProgress,
        )

    override suspend fun recheckUnknownBatchItem(
        item: ImportBatchItem,
        decisions: Map<ImportCandidateId, DarkImportConfirmDecision>,
        confirmedAt: String,
    ): DarkImportUnknownCheckResult = darkImportRecheckUnknownBatchItem(leaseScope, onWriteSuccess, item, decisions, confirmedAt)
}
