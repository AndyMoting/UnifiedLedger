package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRouteReplacementCommitResolution
import com.unifiedledger.application.ImportRouteReplacementPreviewFailure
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
import com.unifiedledger.ui.PickedImportFile

/** Platform-independent import seam consumed by the dark 「我的」 screen. */
interface DarkImportGateway {
    fun availableFormats(): List<DarkImportFormatOption>

    fun subscribePickResults(listener: ((ImportFilePickResult) -> Unit)?): () -> Unit

    fun launchFilePick(format: ImportFormatId): Boolean

    suspend fun intakePickedFile(
        format: ImportFormatId,
        file: PickedImportFile,
    ): DarkImportIntakeResult

    /**
     * Staged intake variant reporting [DarkImportProgress] transitions while a large bill is read,
     * parsed, de-duplicated and staged for preview. The optional default keeps older call sites
     * source-compatible; gateways that do not report stages simply delegate to the two-argument
     * overload, so existing fakes and overrides stay valid.
     */
    suspend fun intakePickedFile(
        format: ImportFormatId,
        file: PickedImportFile,
        onProgress: (DarkImportProgress) -> Unit = {},
    ): DarkImportIntakeResult = intakePickedFile(format, file)

    suspend fun loadPendingCandidates(
        sessionInputRef: String? = null,
        afterCandidateId: String? = null,
    ): DarkImportPendingPageResult

    suspend fun confirmCandidate(
        candidateId: ImportCandidateId,
        decision: DarkImportConfirmDecision,
        existingRequest: ImportCandidateConfirmRequest? = null,
    ): DarkImportConfirmResult

    /**
     * Replays an unresolved candidate through the right check path. When the unknown outcome came
     * from the route pre-append leg, the route result must be re-read first and a formal confirm is
     * never executed from the stale pre-append request. Implementations without route wiring keep
     * the old replay behavior.
     */
    suspend fun recheckUnknownCandidate(
        candidateId: ImportCandidateId,
        decision: DarkImportConfirmDecision,
        existingRequest: ImportCandidateConfirmRequest,
        routeRequestId: ImportRequestId? = null,
        routePreAppendUnknown: Boolean = false,
    ): DarkImportConfirmResult =
        if (routePreAppendUnknown || routeRequestId != null) {
            DarkImportConfirmResult.UnknownCommit(
                savedRequest = existingRequest,
                message = DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE,
                routeRequestId = routeRequestId,
                routePreAppendUnknown = true,
            )
        } else {
            confirmCandidate(candidateId, decision, existingRequest = existingRequest)
        }

    suspend fun ignoreCandidate(
        candidateId: ImportCandidateId,
        item: DarkImportCandidateItem,
    ): DarkImportIgnoreResult

    // ---- Round 4.5 three-step import seam; defaults keep pre-Round-4.5 fakes source-compatible ----

    suspend fun loadAccountLinks(sessionInputRef: String): DarkImportAccountLinksResult = DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)

    suspend fun saveAccountLink(
        formatId: String,
        accountLinkKey: String,
        accountId: AccountId,
    ): DarkImportLinkWriteResult = DarkImportLinkWriteResult.Failed("当前版本暂不支持账户关联")

    suspend fun createAndLinkAccount(
        formatId: String,
        accountLinkKey: String,
        name: String,
        kind: AccountKind,
    ): DarkImportLinkWriteResult = DarkImportLinkWriteResult.Failed("当前版本暂不支持新建账户")

    suspend fun loadPreviewSession(
        sessionInputRef: String,
        formatId: String,
    ): DarkImportPreviewResult =
        when (val page = loadPendingCandidates(sessionInputRef, null)) {
            is DarkImportPendingPageResult.Loaded ->
                DarkImportPreviewResult.Loaded(
                    DarkImportPreviewSession(
                        sessionInputRef = sessionInputRef,
                        formatId = formatId,
                        items = page.items,
                        accounts = page.accounts,
                        expenseCategories = page.expenseCategories,
                        incomeCategories = page.incomeCategories,
                        nextAfterCandidateId = page.nextAfterCandidateId,
                    ),
                )

            is DarkImportPendingPageResult.Unavailable ->
                DarkImportPreviewResult.Unavailable(page.message)
        }

    /**
     * Step 2 overload carrying the Step 1 「未标明支付方式默认账户」 choice. The default keeps
     * pre-Round-4.6 fakes source-compatible and falls back to the two-argument read.
     */
    suspend fun loadPreviewSession(
        sessionInputRef: String,
        formatId: String,
        preferredFundingAccountId: AccountId?,
    ): DarkImportPreviewResult = loadPreviewSession(sessionInputRef, formatId)

    suspend fun confirmBatch(
        sessionInputRef: String,
        formatId: String,
        candidateIds: Set<ImportCandidateId>,
        decisions: Map<ImportCandidateId, DarkImportConfirmDecision>,
        existingItems: List<ImportBatchItem>? = null,
        confirmedAt: String? = null,
        userEditedCategoryCandidateIds: Set<ImportCandidateId> = emptySet(),
        fallbackCategoryIds: Set<CategoryId> = emptySet(),
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): DarkImportBatchResult = DarkImportBatchResult.Unavailable("当前版本暂不支持批量导入")

    suspend fun recheckUnknownBatchItem(
        item: ImportBatchItem,
        decisions: Map<ImportCandidateId, DarkImportConfirmDecision>,
        confirmedAt: String,
    ): DarkImportUnknownCheckResult = DarkImportUnknownCheckResult.StillUnknown("当前版本暂不支持核对状态")

    // ---- Batch 2A state restore / persistence seam; defaults keep older fakes source-compatible ----

    /** Refundable original-transaction choices for a credit refund candidate; empty when unwired. */
    suspend fun loadRefundOriginalOptions(): List<DarkImportRefundOriginalOption> = emptyList()

    /** Typed refund-candidate read: distinguishes a failed read from a genuinely empty list. */
    suspend fun loadRefundOriginalOptionsResult(): DarkImportRefundOptionsResult = DarkImportRefundOptionsResult.Loaded(loadRefundOriginalOptions())

    /**
     * Takes the retained shared source for [deliveryId] (one-shot) as a neutral picked file so
     * the dark import flow reuses the existing bounded read and intake without launching SAF.
     * Null means the source expired/was revoked or the harness is unwired.
     */
    suspend fun takeSharedImportFile(deliveryId: String): PickedImportFile? = null

    /** Releases a retained-but-unused shared source when the user abandons the import. */
    fun releaseSharedImport(deliveryId: String) {}

    /** Reads the persisted decision drafts for one restored session; absent ports return empty. */
    suspend fun loadSavedDecisionDrafts(
        sessionInputRef: String,
        items: List<DarkImportCandidateItem>,
    ): Map<ImportCandidateId, DarkImportConfirmDecision> = emptyMap()

    /** Persists one candidate's latest decision draft; false when unwired or the write did not land. */
    suspend fun saveDecisionDraft(
        item: DarkImportCandidateItem,
        decision: DarkImportConfirmDecision,
    ): Boolean = false

    /** Reads explicit session-row selection overrides for one restored session. */
    suspend fun loadSessionSelectionOverrides(
        sessionInputRef: String,
        items: List<DarkImportCandidateItem>,
    ): Map<ImportCandidateId, Boolean> = emptyMap()

    /** Persists one explicit session-row selection override; false when unwired or not recorded. */
    suspend fun saveSessionSelectionOverride(
        item: DarkImportCandidateItem,
        selected: Boolean,
    ): Boolean = false

    /**
     * M-04: reads one candidate's row/candidate metadata independently of the paginated pending
     * list so a dirty draft/selection that fell out of the current page can still be flushed
     * instead of permanently blocking exit. Null when the candidate is genuinely unavailable.
     */
    suspend fun loadCandidateForFlush(
        sessionInputRef: String?,
        formatId: String?,
        candidateId: ImportCandidateId,
    ): DarkImportCandidateItem? = null

    val templateDownloadAvailable: Boolean
        get() = false

    fun launchTemplateDownload(): Boolean = false

    fun subscribeTemplateResults(listener: (ImportTemplateDownloadResult) -> Unit): () -> Unit = {}

    // ---- Feature #6: availability flags & shared read-only context; defaults keep old fakes compatible ----

    /** The import-session management list and whole-batch undo surface is fully wired. */
    val sessionManagementAvailable: Boolean
        get() = false

    /** The confirmed import route-replacement surface (preview + commit + recovery) is fully wired. */
    val routeReplacementAvailable: Boolean
        get() = false

    /** The ledger the current runtime serves, or null when the composition is not ready yet. */
    val ledgerId: LedgerId?
        get() = null

    /**
     * Whether [generation] is still the active runtime graph generation. Fakes/legacy gateways
     * that never captured a runtime generation answer `true`; the production lease gateway checks
     * the owner's active generation and fails closed for a missing/superseded capture.
     */
    fun isCurrentGeneration(generation: Generation?): Boolean = true

    /** The audit instant text the facade clock reports, or null when unavailable (fail closed). */
    fun currentTimeText(): String? = null

    // ---- Feature #6A: import-session management & whole-batch undo ----

    suspend fun loadImportSessions(
        pageSize: Int = DARK_IMPORT_SESSION_PAGE_SIZE,
        afterInputRef: String? = null,
    ): DarkImportSessionsResult = DarkImportSessionsResult.Unavailable(DARK_IMPORT_SESSION_UNAVAILABLE_MESSAGE)

    suspend fun loadImportSessionDetail(inputRef: String): DarkImportSessionDetailResult = DarkImportSessionDetailResult.Unavailable(DARK_IMPORT_SESSION_UNAVAILABLE_MESSAGE)

    suspend fun previewImportSessionUndo(inputRef: String): DarkImportSessionUndoPreviewResult = DarkImportSessionUndoPreviewResult.Unavailable(DARK_IMPORT_SESSION_UNAVAILABLE_MESSAGE)

    fun nextImportSessionUndoRequestId(): String? = null

    suspend fun executeImportSessionUndo(request: ImportSessionUndoRequest): DarkImportSessionUndoExecutionResult = DarkImportSessionUndoExecutionResult.NotSent(DARK_IMPORT_SESSION_UNDO_UNAVAILABLE_MESSAGE)

    /**
     * Generation-guarded undo commit/recheck. A pre-dispatch generation mismatch is a proven
     * zero-write [DarkImportSessionUndoExecutionResult.StalePreview]; a generation change AFTER
     * dispatch is [DarkImportSessionUndoExecutionResult.UnknownCommit] retaining [request].
     * Older gateways without generation capture keep the legacy [executeImportSessionUndo] behavior.
     */
    suspend fun executeImportSessionUndoAt(
        request: ImportSessionUndoRequest,
        expectedGeneration: Generation?,
    ): DarkImportSessionUndoExecutionResult = executeImportSessionUndo(request)

    /**
     * Dispatch-boundary-aware variant: [onDispatched] fires immediately before the command port
     * is invoked, so the controller can prove a cancellation before it was never sent. The
     * default keeps legacy gateways source-compatible (they are treated as pre-dispatch until
     * they opt in).
     */
    suspend fun executeImportSessionUndoAt(
        request: ImportSessionUndoRequest,
        expectedGeneration: Generation?,
        onDispatched: () -> Unit,
    ): DarkImportSessionUndoExecutionResult = executeImportSessionUndoAt(request, expectedGeneration)

    // ---- Feature #6B: confirmed import route replacement ----

    suspend fun previewRouteReplacement(transactionId: TransactionId): DarkRouteReplacementPreviewResult =
        DarkRouteReplacementPreviewResult.InvalidRead(
            reason = ImportRouteReplacementPreviewFailure.LEDGER_READ_UNAVAILABLE,
            message = DARK_ROUTE_REPLACEMENT_UNAVAILABLE_MESSAGE,
        )

    suspend fun loadRouteReplacementRefundCandidates(
        pageSize: Int = DARK_ROUTE_REPLACEMENT_REFUND_PAGE_SIZE,
        pageOffset: Int = 0,
    ): DarkRouteReplacementRefundCandidatesResult = DarkRouteReplacementRefundCandidatesResult.Unavailable(DARK_ROUTE_REPLACEMENT_UNAVAILABLE_MESSAGE)

    fun nextRouteReplacementRequestId(): String? = null

    suspend fun executeRouteReplacement(request: ImportRouteReplacementRequest): DarkRouteReplacementExecutionResult = DarkRouteReplacementExecutionResult.NotSent(DARK_ROUTE_REPLACEMENT_UNAVAILABLE_MESSAGE)

    /**
     * Generation-guarded route-replacement commit. A pre-dispatch generation mismatch is a proven
     * zero-write [DarkRouteReplacementExecutionResult.StalePreview]; a generation change AFTER
     * dispatch is [DarkRouteReplacementExecutionResult.UnknownCommit] retaining [request].
     */
    suspend fun executeRouteReplacementAt(
        request: ImportRouteReplacementRequest,
        expectedGeneration: Generation?,
    ): DarkRouteReplacementExecutionResult = executeRouteReplacement(request)

    /**
     * Dispatch-boundary-aware variant: [onDispatched] fires immediately before the command port
     * is invoked so a cancellation before it is proven unsent.
     */
    suspend fun executeRouteReplacementAt(
        request: ImportRouteReplacementRequest,
        expectedGeneration: Generation?,
        onDispatched: () -> Unit,
    ): DarkRouteReplacementExecutionResult = executeRouteReplacementAt(request, expectedGeneration)

    suspend fun recheckRouteReplacement(retainedRequest: ImportRouteReplacementRequest): ImportRouteReplacementCommitResolution = ImportRouteReplacementCommitResolution.Unavailable

    /**
     * Ledger-identity read-only recheck. The production gateway resolves the frozen request on the
     * ledger named by the request even after a post-dispatch generation swap, and answers
     * [ImportRouteReplacementCommitResolution.Unavailable] (without touching the new ledger) when
     * a different ledger is active or the read lands on a superseded graph.
     */
    suspend fun recheckRouteReplacementAt(
        retainedRequest: ImportRouteReplacementRequest,
        expectedGeneration: Generation?,
    ): ImportRouteReplacementCommitResolution = recheckRouteReplacement(retainedRequest)
}
