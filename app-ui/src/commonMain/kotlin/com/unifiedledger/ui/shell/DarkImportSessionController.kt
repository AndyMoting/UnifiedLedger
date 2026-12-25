package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ImportSessionDetail
import com.unifiedledger.application.ImportSessionListItem
import com.unifiedledger.application.ImportSessionUndoBlock
import com.unifiedledger.application.ImportSessionUndoMember
import com.unifiedledger.application.ImportSessionUndoPreviewResult
import com.unifiedledger.application.ImportSessionUndoReceipt
import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.application.ImportSessionUndoResult
import com.unifiedledger.application.RequestId
import com.unifiedledger.ui.Generation
import com.unifiedledger.ui.ImportSessionUndoFailure
import com.unifiedledger.ui.importSessionUndoBlockText
import com.unifiedledger.ui.importSessionUndoFailureText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal const val DARK_IMPORT_SESSION_NAVIGATION_BLOCKED_MESSAGE = "有撤销结果未确认的导入，请先核对状态后再切换"
internal const val DARK_IMPORT_SESSION_EMPTY_MESSAGE = "当前账本还没有导入记录"
internal const val DARK_IMPORT_SESSION_LOADING_MESSAGE = "正在读取导入记录…"
internal const val DARK_IMPORT_SESSION_DETAIL_LOADING_MESSAGE = "正在读取导入记录详情…"
internal const val DARK_IMPORT_SESSION_DETAIL_ABSENT_MESSAGE = "未找到该导入记录"
internal const val DARK_IMPORT_SESSION_UNDO_PREVIEW_LOADING_MESSAGE = "正在校验整批撤销…"
internal const val DARK_IMPORT_SESSION_UNDO_UNKNOWN_PROMPT = DARK_IMPORT_UNKNOWN_SAFETY_WARNING
internal const val DARK_IMPORT_SESSION_UNDO_REQUEST_ID_UNAVAILABLE_MESSAGE = "暂时无法生成撤销请求编号，请稍后再试"
internal const val DARK_IMPORT_SESSION_UNDO_LEDGER_UNAVAILABLE_MESSAGE = "账本还没准备好，稍后再试"
internal const val DARK_IMPORT_SESSION_UNDO_APPEND_ONLY_NOTE =
    "撤销整批导入会为每笔已入账交易追加作废记录，不会删除原始账目、导入来源或对账记录。"
internal const val DARK_IMPORT_SESSION_UNDO_CONFIRM_TITLE = "确认撤销整批导入？"
internal const val DARK_IMPORT_SESSION_UNDO_IRREVERSIBLE_NOTE = "整批撤销后不可在本页逐条撤回，请确认后再提交。"

internal enum class DarkImportSessionUndoPhase {
    IDLE,
    PREVIEWING,
    READY,
    BLOCKED,
    SUBMITTING,
    UNKNOWN,
    SUCCEEDED,
    FAILED,
}

/**
 * Serializable/saveable snapshot of one frozen whole-batch undo operation. A snapshot is written
 * BEFORE the backend dispatch starts, so an Activity recreation/Compose disposal during the
 * in-flight call restores the operation as [DarkImportSessionUndoPhase.UNKNOWN] with the exact
 * frozen request id/snapshot/generation — never as READY and never with a fresh request id.
 */
internal data class DarkImportSessionUndoOperationSnapshot(
    val request: ImportSessionUndoRequest,
    val previewGeneration: Generation? = null,
    val message: String? = null,
    val selectedInputRef: String = request.inputRef,
    val detail: ImportSessionDetail? = null,
    val undoPreview: ImportSessionUndoPreviewResult? = null,
    val diagnostic: String? = null,
)

/**
 * Observable holder for the undo controller's frozen operation. The full authorized request (and
 * optional cached detail/preview) lives in [DarkPendingOperationsHost] memory keyed by
 * `(ledgerId, opId)`. Saved state only ever carries a bounded [DarkImportSessionUndoRestoreHandle].
 */
internal class DarkImportSessionUndoOperationStore(
    initialSnapshot: DarkImportSessionUndoOperationSnapshot? = null,
    private val host: DarkPendingOperationsHost? = null,
) {
    private var storedSnapshot by mutableStateOf(initialSnapshot?.takeIf { identityValid(it) })

    internal var restoreHandle by mutableStateOf<DarkImportSessionUndoRestoreHandle?>(null)
        private set

    internal var restoreFailure by mutableStateOf<DarkPendingRestoreFailure?>(null)
        private set

    init {
        if (storedSnapshot != null) {
            restoreHandle = darkImportSessionUndoHandleForSnapshot(storedSnapshot!!)
            host?.putUndoOperation(storedSnapshot!!)
        }
    }

    private fun identityValid(snapshot: DarkImportSessionUndoOperationSnapshot): Boolean {
        val request = snapshot.request
        return request.ledgerId.value.isNotEmpty() &&
            request.requestId.value.isNotEmpty() &&
            request.inputRef.isNotEmpty()
    }

    internal fun markRestoreFailure(
        failure: DarkPendingRestoreFailure,
        handle: DarkImportSessionUndoRestoreHandle? = null,
    ) {
        restoreFailure = failure
        restoreHandle = handle
        storedSnapshot = null
    }

    internal fun restoreDecoded(
        handle: DarkImportSessionUndoRestoreHandle,
        snapshot: DarkImportSessionUndoOperationSnapshot?,
    ) {
        if (snapshot == null || !identityValid(snapshot)) {
            restoreFailure = DarkPendingRestoreFailure.Corrupted("导入撤销授权", "authorization missing")
            restoreHandle = handle
            storedSnapshot = null
            return
        }
        storedSnapshot = snapshot
        restoreFailure = null
        restoreHandle = handle
        host?.putUndoOperation(snapshot)
    }

    internal fun acknowledgeRestoreFailure() {
        restoreFailure = null
        restoreHandle = null
    }

    var snapshot: DarkImportSessionUndoOperationSnapshot?
        get() {
            if (restoreFailure != null) return null
            val local = storedSnapshot
            val keyLedger = local?.request?.ledgerId?.value ?: restoreHandle?.ledgerId
            val keyOp = local?.request?.requestId?.value ?: restoreHandle?.opId
            val hostSnapshot =
                host?.let { active ->
                    if (keyLedger != null && keyOp != null) {
                        active.undoOperation(keyLedger, keyOp)
                    } else {
                        active.pendingUndoOperation()
                    }
                }
            return (hostSnapshot ?: local)?.takeIf { identityValid(it) }
        }
        set(value) {
            val previous = storedSnapshot
            if (value == null) {
                if (host != null) {
                    val ledger = previous?.request?.ledgerId?.value ?: restoreHandle?.ledgerId
                    val opId = previous?.request?.requestId?.value ?: restoreHandle?.opId
                    host.clearUndoOperation(ledger, opId)
                }
                storedSnapshot = null
                restoreFailure = null
                restoreHandle = null
                return
            }
            if (!identityValid(value)) return
            storedSnapshot = value
            restoreFailure = null
            restoreHandle = darkImportSessionUndoHandleForSnapshot(value)
            if (host != null) {
                if (
                    previous != null &&
                    (
                        previous.request.ledgerId.value != value.request.ledgerId.value ||
                            previous.request.requestId.value != value.request.requestId.value
                    )
                ) {
                    host.clearUndoOperation(previous.request.ledgerId.value, previous.request.requestId.value)
                }
                host.putUndoOperation(value)
            }
        }
}

/**
 * Feature #6A controller: keyset-paged import-session list, one opened session's authoritative
 * detail plus undo precheck, and the explicit whole-batch undo round.
 *
 * The UnknownCommit invariant: a thrown/uncertain undo freezes the exact request id and the frozen
 * [ImportSessionUndoRequest] in [frozenUndoRequest]. No new request id is ever minted and nothing is
 * retried automatically; the only recovery is the user's explicit 「核对状态」 action, which replays
 * the SAME frozen request (claim-first replay answers NoChange when it already landed).
 */
internal class DarkImportSessionController(
    private val gateway: DarkImportGateway?,
    private val pageSize: Int = DARK_IMPORT_SESSION_PAGE_SIZE,
    private val onBusyChange: (Boolean) -> Unit = {},
    private val onUndoSucceeded: () -> Unit = {},
    private val operationStore: DarkImportSessionUndoOperationStore? = null,
) {
    var sessions by mutableStateOf<List<ImportSessionListItem>>(emptyList())
        private set
    var nextAfterInputRef by mutableStateOf<String?>(null)
        private set
    var listLoading by mutableStateOf(false)
        private set
    var listLoadingMore by mutableStateOf(false)
        private set
    var listLoaded by mutableStateOf(false)
        private set
    var listMessage by mutableStateOf<String?>(null)
        private set

    var selectedInputRef by mutableStateOf<String?>(null)
        private set
    var detail by mutableStateOf<ImportSessionDetail?>(null)
        private set
    var detailLoading by mutableStateOf(false)
        private set
    var detailAbsent by mutableStateOf(false)
        private set
    var detailMessage by mutableStateOf<String?>(null)
        private set

    var undoPhase by mutableStateOf(DarkImportSessionUndoPhase.IDLE)
        private set
    var undoPreview by mutableStateOf<ImportSessionUndoPreviewResult?>(null)
        private set
    var undoPreviewUnavailable by mutableStateOf(false)
        private set
    var undoReceipt by mutableStateOf<ImportSessionUndoReceipt?>(null)
        private set
    var undoMessage by mutableStateOf<String?>(null)
        private set
    var undoDiagnostic by mutableStateOf<String?>(null)
        private set
    var frozenUndoRequest by mutableStateOf<ImportSessionUndoRequest?>(null)
        private set
    var undoing by mutableStateOf(false)
        private set
    var rechecking by mutableStateOf(false)
        private set
    var previewGeneration by mutableStateOf<Generation?>(null)
        private set
    var undoRestoreFailure by mutableStateOf<DarkPendingRestoreFailure?>(null)
        private set

    private var openEpoch = 0L
    private var undoRoundEpoch = 0L
    private var lastBusyNotified = false
    private var lastNotifiedReceiptRequestId: RequestId? = null

    init {
        val restored = operationStore?.snapshot
        if (restored != null) {
            restoreFrozenOperation(restored)
        } else {
            operationStore?.restoreFailure?.let { failure -> restoreUnrecoverable(failure) }
        }
    }

    val isBusy: Boolean
        get() = listLoading || listLoadingMore || detailLoading || undoPhase == DarkImportSessionUndoPhase.PREVIEWING || undoing || rechecking

    val unknownUndoRequest: ImportSessionUndoRequest?
        get() = frozenUndoRequest?.takeIf { undoPhase == DarkImportSessionUndoPhase.UNKNOWN }

    /**
     * Independent recovery banner visibility: true whenever an unresolved frozen undo exists,
     * regardless of whether the detail is loaded/Recorded. Never gated on detail.
     */
    val undoRecoveryVisible: Boolean
        get() =
            undoPhase == DarkImportSessionUndoPhase.UNKNOWN ||
                (frozenUndoRequest != null && undoPhase != DarkImportSessionUndoPhase.SUCCEEDED)

    val undoOffered: Boolean
        get() = selectedInputRef != null && detail is ImportSessionDetail.Recorded

    val withheldNotice: String?
        get() =
            if (detail is ImportSessionDetail.Aggregated) {
                "这批导入记录信息不全，没法定位具体账目，暂时不能整批撤销。"
            } else {
                null
            }

    val undoMembers: List<ImportSessionUndoMember>
        get() = (undoPreview as? ImportSessionUndoPreviewResult.Available)?.members.orEmpty()

    val undoBlocks: List<ImportSessionUndoBlock>
        get() = (undoPreview as? ImportSessionUndoPreviewResult.Available)?.blocks.orEmpty()

    val undoMemberCount: Int?
        get() = (undoPreview as? ImportSessionUndoPreviewResult.Available)?.members?.size

    val canConfirmUndo: Boolean
        get() {
            val inputRef = selectedInputRef ?: return false
            if (detail !is ImportSessionDetail.Recorded) return false
            if (undoPhase != DarkImportSessionUndoPhase.READY) return false
            if (undoing || rechecking) return false
            val preview = undoPreview as? ImportSessionUndoPreviewResult.Available ?: return false
            if (preview.scopeId != inputRef) return false
            return preview.members.isNotEmpty() && preview.blocks.isEmpty()
        }

    val canRecheckUndo: Boolean
        get() = gateway != null && undoPhase == DarkImportSessionUndoPhase.UNKNOWN && frozenUndoRequest != null && !undoing && !rechecking

    val canRepreviewUndo: Boolean
        get() = gateway != null && selectedInputRef != null && !undoing && !rechecking && undoPhase != DarkImportSessionUndoPhase.SUBMITTING && undoPhase != DarkImportSessionUndoPhase.UNKNOWN

    val hasUnresolvedOperation: Boolean
        get() = undoPhase == DarkImportSessionUndoPhase.UNKNOWN || undoing || rechecking

    val undoUnrecoverable: Boolean
        get() = undoRestoreFailure != null

    val canDismiss: Boolean
        get() = !undoing && !rechecking && undoPhase != DarkImportSessionUndoPhase.SUBMITTING && undoPhase != DarkImportSessionUndoPhase.UNKNOWN

    fun frozenOperationSnapshot(): DarkImportSessionUndoOperationSnapshot? {
        val request = frozenUndoRequest ?: return null
        return DarkImportSessionUndoOperationSnapshot(
            request = request,
            previewGeneration = previewGeneration,
            message = undoMessage,
            selectedInputRef = selectedInputRef ?: request.inputRef,
            detail = detail,
            undoPreview = undoPreview,
            diagnostic = undoDiagnostic,
        )
    }

    /** Restore hook for an unresolved frozen operation from Activity/Compose recreation. */
    fun restoreFrozenOperation(snapshot: DarkImportSessionUndoOperationSnapshot?) {
        if (snapshot == null) return
        undoRestoreFailure = null
        selectedInputRef = snapshot.selectedInputRef
        detail = snapshot.detail
        detailLoading = false
        detailAbsent = false
        detailMessage = null
        undoPreview = snapshot.undoPreview
        undoPreviewUnavailable = false
        previewGeneration = snapshot.previewGeneration
        undoReceipt = null
        frozenUndoRequest = snapshot.request
        undoMessage = DARK_IMPORT_UNKNOWN_SAFETY_WARNING
        undoDiagnostic =
            snapshot.diagnostic?.takeIf { it.isNotBlank() && it != DARK_IMPORT_UNKNOWN_SAFETY_WARNING }
                ?: snapshot.message?.takeIf { it.isNotBlank() && it != DARK_IMPORT_UNKNOWN_SAFETY_WARNING }
        undoPhase = DarkImportSessionUndoPhase.UNKNOWN
        operationStore?.snapshot = snapshot.copy(message = undoMessage, diagnostic = undoDiagnostic)
        refreshBusy()
    }

    /**
     * Explicit unrecoverable state for a saved undo handoff whose full authorization is gone
     * (process death) or corrupted. Never fabricates member lists and never silently clears.
     */
    fun restoreUnrecoverable(failure: DarkPendingRestoreFailure) {
        undoRestoreFailure = failure
        frozenUndoRequest = null
        undoReceipt = null
        undoPreview = null
        undoPreviewUnavailable = false
        detail = null
        detailLoading = false
        detailAbsent = false
        detailMessage = null
        rechecking = false
        undoing = false
        when (failure) {
            is DarkPendingRestoreFailure.Expired -> {
                selectedInputRef = failure.handle.sessionId
                previewGeneration = failure.handle.previewGeneration
                undoMessage = DARK_IMPORT_SESSION_UNDO_UNRECOVERABLE_MESSAGE
                undoDiagnostic =
                    "请求编号：${failure.handle.requestId}；批次：${failure.handle.sessionId}；成员数：${failure.handle.memberCount}"
            }
            is DarkPendingRestoreFailure.Corrupted -> {
                selectedInputRef = null
                previewGeneration = null
                undoMessage = DARK_IMPORT_SESSION_UNDO_CORRUPTED_MESSAGE
                undoDiagnostic = failure.detail
            }
        }
        undoPhase = DarkImportSessionUndoPhase.UNKNOWN
        refreshBusy()
    }

    /** Explicit user acknowledgement of an unrecoverable restore state; unlocks navigation. */
    fun acknowledgeUnrecoverableRestore() {
        if (undoRestoreFailure == null) return
        undoRestoreFailure = null
        undoPhase = DarkImportSessionUndoPhase.IDLE
        undoMessage = null
        undoDiagnostic = null
        selectedInputRef = null
        previewGeneration = null
        frozenUndoRequest = null
        undoReceipt = null
        operationStore?.acknowledgeRestoreFailure()
        refreshBusy()
    }

    private fun persistFrozenOperation(
        message: String?,
        diagnostic: String? = undoDiagnostic,
    ) {
        val snapshot = frozenOperationSnapshot() ?: return
        operationStore?.snapshot = snapshot.copy(message = message, diagnostic = diagnostic)
    }

    private fun clearFrozenOperation() {
        operationStore?.snapshot = null
    }

    fun undoBlockLines(): List<String> = undoBlocks.map(::importSessionUndoBlockText)

    private fun refreshBusy() {
        val busy = isBusy
        if (busy != lastBusyNotified) {
            lastBusyNotified = busy
            onBusyChange(busy)
        }
    }

    fun refresh(scope: CoroutineScope): Boolean {
        if (listLoading) return false
        scope.launch { loadFirstPage() }
        return true
    }

    suspend fun loadFirstPage() {
        if (listLoading) return
        val active = gateway
        if (active == null) {
            listLoaded = true
            listMessage = DARK_IMPORT_SESSION_UNAVAILABLE_MESSAGE
            return
        }
        listLoading = true
        listMessage = null
        refreshBusy()
        try {
            val result =
                try {
                    active.loadImportSessions(pageSize, null)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    DarkImportSessionsResult.Unavailable(DARK_IMPORT_SESSION_READ_FAILED_MESSAGE)
                }
            when (result) {
                is DarkImportSessionsResult.Loaded -> {
                    sessions = result.sessions.distinctBy { it.inputRef }
                    nextAfterInputRef = result.nextAfterInputRef?.takeIf { it.isNotBlank() }
                    listMessage = null
                }

                is DarkImportSessionsResult.Unavailable -> {
                    listMessage = result.message
                }
            }
            listLoaded = true
        } finally {
            listLoading = false
            refreshBusy()
        }
    }

    fun loadMore(scope: CoroutineScope): Boolean {
        if (listLoading || listLoadingMore || nextAfterInputRef == null) return false
        scope.launch { loadNextPage() }
        return true
    }

    suspend fun loadNextPage() {
        if (listLoading || listLoadingMore) return
        val active = gateway ?: return
        val cursor = nextAfterInputRef ?: return
        listLoadingMore = true
        listMessage = null
        refreshBusy()
        try {
            val result =
                try {
                    active.loadImportSessions(pageSize, cursor)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    DarkImportSessionsResult.Unavailable(DARK_IMPORT_SESSION_READ_FAILED_MESSAGE)
                }
            when (result) {
                is DarkImportSessionsResult.Loaded -> {
                    sessions = (sessions + result.sessions).distinctBy { it.inputRef }
                    val next = result.nextAfterInputRef?.takeIf { it.isNotBlank() }
                    nextAfterInputRef = if (next == cursor && result.sessions.isEmpty()) null else next
                    listMessage = null
                }

                is DarkImportSessionsResult.Unavailable -> {
                    listMessage = result.message
                }
            }
        } finally {
            listLoadingMore = false
            refreshBusy()
        }
    }

    private fun navigationLocked(): Boolean = undoing || rechecking || undoPhase == DarkImportSessionUndoPhase.SUBMITTING || undoPhase == DarkImportSessionUndoPhase.UNKNOWN

    val isNavigationLocked: Boolean
        get() = navigationLocked()

    fun openSession(
        inputRef: String,
        scope: CoroutineScope,
    ): Boolean {
        if (navigationLocked()) {
            if (undoPhase != DarkImportSessionUndoPhase.UNKNOWN) {
                undoMessage = DARK_IMPORT_SESSION_NAVIGATION_BLOCKED_MESSAGE
            }
            return false
        }
        scope.launch { openSession(inputRef) }
        return true
    }

    suspend fun openSession(inputRef: String) {
        if (navigationLocked()) {
            if (undoPhase != DarkImportSessionUndoPhase.UNKNOWN) {
                undoMessage = DARK_IMPORT_SESSION_NAVIGATION_BLOCKED_MESSAGE
            }
            return
        }
        val active = gateway
        if (active == null) {
            selectedInputRef = inputRef
            detail = null
            detailLoading = false
            detailAbsent = false
            detailMessage = DARK_IMPORT_SESSION_UNAVAILABLE_MESSAGE
            undoPreview = null
            undoPreviewUnavailable = false
            undoReceipt = null
            undoMessage = null
            undoDiagnostic = null
            frozenUndoRequest = null
            previewGeneration = null
            clearFrozenOperation()
            undoPhase = DarkImportSessionUndoPhase.BLOCKED
            return
        }
        val epoch = ++openEpoch
        val round = ++undoRoundEpoch
        selectedInputRef = inputRef
        detail = null
        detailLoading = true
        detailAbsent = false
        detailMessage = null
        undoPhase = DarkImportSessionUndoPhase.PREVIEWING
        undoPreview = null
        undoPreviewUnavailable = false
        undoReceipt = null
        undoMessage = null
        undoDiagnostic = null
        frozenUndoRequest = null
        previewGeneration = null
        clearFrozenOperation()
        refreshBusy()
        try {
            val detailResult =
                try {
                    active.loadImportSessionDetail(inputRef)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    DarkImportSessionDetailResult.Unavailable(DARK_IMPORT_SESSION_DETAIL_READ_FAILED_MESSAGE)
                }
            if (epoch != openEpoch || selectedInputRef != inputRef) return
            when (detailResult) {
                is DarkImportSessionDetailResult.Found -> {
                    detail = detailResult.detail
                    detailAbsent = false
                    detailMessage = null
                }

                DarkImportSessionDetailResult.Absent -> {
                    detail = null
                    detailAbsent = true
                    detailMessage = null
                }

                is DarkImportSessionDetailResult.Unavailable -> {
                    detail = null
                    detailAbsent = false
                    detailMessage = detailResult.message
                }
            }
            detailLoading = false
            refreshBusy()
            val previewResult =
                try {
                    active.previewImportSessionUndo(inputRef)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    DarkImportSessionUndoPreviewResult.Unavailable(DARK_IMPORT_SESSION_UNDO_PREVIEW_FAILED_MESSAGE)
                }
            if (epoch != openEpoch || selectedInputRef != inputRef || round != undoRoundEpoch) return
            applyUndoPreview(previewResult, active)
        } finally {
            if (epoch == openEpoch && selectedInputRef == inputRef) {
                detailLoading = false
                if (undoPhase == DarkImportSessionUndoPhase.PREVIEWING) {
                    undoPhase = DarkImportSessionUndoPhase.BLOCKED
                    if (undoMessage == null) undoMessage = DARK_IMPORT_SESSION_UNDO_PREVIEW_FAILED_MESSAGE
                }
                refreshBusy()
            }
        }
    }

    private fun applyUndoPreview(
        result: DarkImportSessionUndoPreviewResult,
        active: DarkImportGateway? = null,
    ) {
        val landed =
            if (
                result is DarkImportSessionUndoPreviewResult.Loaded &&
                active != null &&
                !active.isCurrentGeneration(result.previewGeneration)
            ) {
                DarkImportSessionUndoPreviewResult.Unavailable(DARK_IMPORT_GENERATION_CHANGED_MESSAGE)
            } else {
                result
            }
        when (landed) {
            is DarkImportSessionUndoPreviewResult.Loaded -> {
                previewGeneration = landed.previewGeneration
                undoPreview = landed.preview
                undoPreviewUnavailable = false
                undoReceipt = null
                undoMessage = null
                undoDiagnostic = null
                undoPhase =
                    when (val preview = landed.preview) {
                        is ImportSessionUndoPreviewResult.Available ->
                            if (preview.members.isNotEmpty() && preview.blocks.isEmpty()) {
                                DarkImportSessionUndoPhase.READY
                            } else {
                                DarkImportSessionUndoPhase.BLOCKED
                            }

                        ImportSessionUndoPreviewResult.NothingToUndo,
                        is ImportSessionUndoPreviewResult.SessionNotFound,
                        -> DarkImportSessionUndoPhase.BLOCKED
                    }
            }

            is DarkImportSessionUndoPreviewResult.Unavailable -> {
                previewGeneration = null
                undoPreview = null
                undoPreviewUnavailable = true
                undoReceipt = null
                undoMessage = landed.message
                undoDiagnostic = null
                undoPhase = DarkImportSessionUndoPhase.BLOCKED
            }
        }
        refreshBusy()
    }

    fun repreviewUndo(scope: CoroutineScope): Boolean {
        if (!canRepreviewUndo) return false
        scope.launch { repreviewUndo() }
        return true
    }

    suspend fun repreviewUndo() {
        if (!canRepreviewUndo) return
        val inputRef = selectedInputRef ?: return
        val active = gateway ?: return
        val round = ++undoRoundEpoch
        undoPreview = null
        undoPreviewUnavailable = false
        undoReceipt = null
        undoMessage = null
        undoDiagnostic = null
        frozenUndoRequest = null
        previewGeneration = null
        clearFrozenOperation()
        undoPhase = DarkImportSessionUndoPhase.PREVIEWING
        refreshBusy()
        try {
            val result =
                try {
                    active.previewImportSessionUndo(inputRef)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    DarkImportSessionUndoPreviewResult.Unavailable(DARK_IMPORT_SESSION_UNDO_PREVIEW_FAILED_MESSAGE)
                }
            if (round != undoRoundEpoch || selectedInputRef != inputRef) return
            applyUndoPreview(result, active)
        } finally {
            if (round == undoRoundEpoch && selectedInputRef == inputRef && undoPhase == DarkImportSessionUndoPhase.PREVIEWING) {
                undoPhase = DarkImportSessionUndoPhase.BLOCKED
                if (undoMessage == null) undoMessage = DARK_IMPORT_SESSION_UNDO_PREVIEW_FAILED_MESSAGE
                refreshBusy()
            }
        }
    }

    fun confirmUndo(scope: CoroutineScope): Boolean {
        if (!canConfirmUndo) return false
        scope.launch { confirmUndo() }
        return true
    }

    suspend fun confirmUndo() {
        val active = gateway ?: return
        if (!canConfirmUndo) return
        val inputRef = selectedInputRef ?: return
        val preview = undoPreview as? ImportSessionUndoPreviewResult.Available ?: return
        if (preview.scopeId != inputRef || preview.members.isEmpty() || preview.blocks.isNotEmpty()) return
        val requestId = active.nextImportSessionUndoRequestId()?.takeIf { it.isNotBlank() }
        if (requestId == null) {
            undoMessage = DARK_IMPORT_SESSION_UNDO_REQUEST_ID_UNAVAILABLE_MESSAGE
            undoDiagnostic = null
            return
        }
        val ledgerId = active.ledgerId
        if (ledgerId == null) {
            undoMessage = DARK_IMPORT_SESSION_UNDO_LEDGER_UNAVAILABLE_MESSAGE
            undoDiagnostic = null
            return
        }
        val request =
            ImportSessionUndoRequest(
                ledgerId = ledgerId,
                requestId = RequestId(requestId),
                inputRef = preview.scopeId,
                members = preview.members,
                confirmation = ExplicitManualSave,
            )
        val dispatch = DarkDispatchTracker()
        frozenUndoRequest = request
        undoing = true
        undoPhase = DarkImportSessionUndoPhase.SUBMITTING
        undoMessage = null
        undoDiagnostic = null
        undoReceipt = null
        // Persist BEFORE the dispatch begins: a disposal/recreation during the in-flight call
        // must restore as UNKNOWN with this exact frozen request, never as a fresh READY round.
        persistFrozenOperation(DARK_IMPORT_SESSION_UNDO_UNKNOWN_MESSAGE, diagnostic = null)
        refreshBusy()
        try {
            val outcome =
                executeUndoRequest(
                    active = active,
                    request = request,
                    expectedGeneration = previewGeneration,
                    onDispatched = dispatch::markDispatched,
                )
            handleUndoOutcome(outcome, request, isRecheck = false, active = active)
        } catch (cancelled: CancellationException) {
            if (undoPhase == DarkImportSessionUndoPhase.SUBMITTING) {
                if (dispatch.dispatched) {
                    // Dispatch already ran: cancellation is ambiguous and the exact request stays frozen.
                    enterUndoUnknown(request, diagnostic = null, persist = true)
                } else {
                    // Proven pre-dispatch: release the temporary freeze so dismiss/retry stay safe.
                    frozenUndoRequest = null
                    undoReceipt = null
                    undoDiagnostic = null
                    undoMessage = DARK_IMPORT_SESSION_UNDO_CANCELLED_MESSAGE
                    clearFrozenOperation()
                    undoPhase = phaseForCurrentPreview()
                }
            }
            throw cancelled
        } finally {
            undoing = false
            refreshBusy()
        }
    }

    fun recheckUndo(scope: CoroutineScope): Boolean {
        if (!canRecheckUndo) return false
        scope.launch { recheckUndo() }
        return true
    }

    suspend fun recheckUndo() {
        val active = gateway ?: return
        val request = frozenUndoRequest ?: return
        if (undoPhase != DarkImportSessionUndoPhase.UNKNOWN || undoing || rechecking) return
        rechecking = true
        val previousDiagnostic = undoDiagnostic
        undoDiagnostic = null
        refreshBusy()
        try {
            val outcome =
                executeUndoRequest(
                    active = active,
                    request = request,
                    // Recheck is ledger-identity based: never fail permanently on the old preview generation.
                    expectedGeneration = null,
                    onDispatched = {},
                )
            handleUndoOutcome(outcome, request, isRecheck = true, active = active)
        } catch (cancelled: CancellationException) {
            enterUndoUnknown(request, diagnostic = previousDiagnostic, persist = true)
            throw cancelled
        } finally {
            rechecking = false
            refreshBusy()
        }
    }

    private suspend fun executeUndoRequest(
        active: DarkImportGateway,
        request: ImportSessionUndoRequest,
        expectedGeneration: Generation?,
        onDispatched: () -> Unit,
    ): DarkImportSessionUndoExecutionResult =
        try {
            active.executeImportSessionUndoAt(request, expectedGeneration, onDispatched)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            DarkImportSessionUndoExecutionResult.UnknownCommit(request, DARK_IMPORT_SESSION_UNDO_UNKNOWN_MESSAGE)
        }

    private fun phaseForCurrentPreview(): DarkImportSessionUndoPhase {
        val preview = undoPreview as? ImportSessionUndoPreviewResult.Available
        return if (
            preview != null &&
            preview.scopeId == selectedInputRef &&
            preview.members.isNotEmpty() &&
            preview.blocks.isEmpty()
        ) {
            DarkImportSessionUndoPhase.READY
        } else {
            DarkImportSessionUndoPhase.BLOCKED
        }
    }

    private fun enterUndoUnknown(
        request: ImportSessionUndoRequest,
        diagnostic: String?,
        persist: Boolean,
    ) {
        undoPhase = DarkImportSessionUndoPhase.UNKNOWN
        frozenUndoRequest = request
        undoReceipt = null
        undoMessage = DARK_IMPORT_UNKNOWN_SAFETY_WARNING
        undoDiagnostic = diagnostic?.takeIf { it.isNotBlank() && it != DARK_IMPORT_UNKNOWN_SAFETY_WARNING }
        if (persist) persistFrozenOperation(undoMessage, undoDiagnostic)
    }

    private fun handleUndoOutcome(
        outcome: DarkImportSessionUndoExecutionResult,
        request: ImportSessionUndoRequest,
        isRecheck: Boolean,
        active: DarkImportGateway? = null,
    ) {
        when (outcome) {
            is DarkImportSessionUndoExecutionResult.Completed -> {
                // Main-thread landing guard: a result from a superseded graph never clears the
                // frozen request or applies stale state to the new ledger.
                val executionGeneration = outcome.executionGeneration
                if (
                    executionGeneration != null &&
                    active != null &&
                    !active.isCurrentGeneration(executionGeneration)
                ) {
                    enterUndoUnknown(request, diagnostic = DARK_IMPORT_GENERATION_CHANGED_MESSAGE, persist = true)
                    refreshBusy()
                    return
                }
                when (val result = outcome.result) {
                    is ImportSessionUndoResult.Created -> markUndoSuccess(request, result.receipt)

                    is ImportSessionUndoResult.NoChange -> markUndoSuccess(request, result.receipt)

                    is ImportSessionUndoResult.Rejected -> {
                        undoPhase = DarkImportSessionUndoPhase.FAILED
                        frozenUndoRequest = null
                        undoReceipt = null
                        undoDiagnostic = null
                        undoMessage = importSessionUndoFailureText(ImportSessionUndoFailure.Rejected(result.code, result.blocks))
                        clearFrozenOperation()
                    }

                    is ImportSessionUndoResult.RequestIdentityConflict -> {
                        undoPhase = DarkImportSessionUndoPhase.FAILED
                        frozenUndoRequest = null
                        undoReceipt = null
                        undoDiagnostic = null
                        undoMessage = importSessionUndoFailureText(ImportSessionUndoFailure.IdentityConflict)
                        clearFrozenOperation()
                    }
                }
            }

            is DarkImportSessionUndoExecutionResult.UnknownCommit -> {
                val diagnostic =
                    outcome.diagnostic
                        ?: outcome.message.takeIf { it.isNotBlank() && it != DARK_IMPORT_UNKNOWN_SAFETY_WARNING }
                enterUndoUnknown(request, diagnostic = diagnostic, persist = true)
            }

            is DarkImportSessionUndoExecutionResult.NotSent -> {
                if (isRecheck) {
                    enterUndoUnknown(request, diagnostic = outcome.message, persist = true)
                } else {
                    undoPhase = phaseForCurrentPreview()
                    frozenUndoRequest = null
                    undoReceipt = null
                    undoDiagnostic = null
                    undoMessage = outcome.message.ifBlank { DARK_IMPORT_SESSION_UNDO_FAILED_MESSAGE }
                    clearFrozenOperation()
                }
            }

            is DarkImportSessionUndoExecutionResult.StalePreview -> {
                if (isRecheck) {
                    enterUndoUnknown(request, diagnostic = outcome.message, persist = true)
                } else {
                    // Pre-dispatch mismatch: proven zero writes. Drop the stale preview freeze,
                    // unlock dismiss, and require a fresh preview validation before a new submit.
                    previewGeneration = null
                    undoPreview = null
                    undoPreviewUnavailable = true
                    undoPhase = DarkImportSessionUndoPhase.BLOCKED
                    frozenUndoRequest = null
                    undoReceipt = null
                    undoDiagnostic = null
                    undoMessage = outcome.message
                    clearFrozenOperation()
                }
            }
        }
        refreshBusy()
    }

    private fun markUndoSuccess(
        request: ImportSessionUndoRequest,
        receipt: ImportSessionUndoReceipt,
    ) {
        undoPhase = DarkImportSessionUndoPhase.SUCCEEDED
        undoReceipt = receipt
        frozenUndoRequest = request
        undoMessage = null
        undoDiagnostic = null
        undoPreviewUnavailable = false
        clearFrozenOperation()
        if (lastNotifiedReceiptRequestId != receipt.requestId) {
            lastNotifiedReceiptRequestId = receipt.requestId
            onUndoSucceeded()
        }
    }
}
