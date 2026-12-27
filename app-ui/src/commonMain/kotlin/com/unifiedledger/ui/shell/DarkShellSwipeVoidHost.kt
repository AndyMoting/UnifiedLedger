package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.ShareRejectionReason
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * State holder for the ledger swipe direct-void path, its three-second undo window and the
 * recovery/unknown feedback banner. It owns the void and restore controllers so the shell
 * scaffold stays a layout-and-wiring composable.
 */
internal class DarkShellSwipeVoidHost(
    private val scope: CoroutineScope,
) {
    private var readGateway: DarkLedgerReadGateway? = null
    private var onIncrementDataVersion: () -> Unit = {}
    private var onToastMessageChange: (String?) -> Unit = {}
    private var onShowRecycleBinChange: (Boolean) -> Unit = {}
    private var voidController: DarkTransactionVoidController? = null
    private var restoreController: DarkTransactionRestoreController? = null
    private var voidUndoNoticeSequence = 0L

    var controllerGeneration by mutableStateOf(0)
        private set
    var lookupInFlight by mutableStateOf(false)
        private set
    var voidUndoNotice by mutableStateOf<DarkVoidUndoNotice?>(null)
        private set
    var swipeFeedbackMessage by mutableStateOf<String?>(null)
        private set
    var swipeFeedbackAction by mutableStateOf(DarkSwipeFeedbackAction.None)
        private set

    val rechecking: Boolean
        get() = voidController?.rechecking == true

    val undoConsuming: Boolean
        get() = voidUndoNotice?.consuming == true

    fun updateCallbacks(
        onIncrementDataVersion: () -> Unit,
        onToastMessageChange: (String?) -> Unit,
        onShowRecycleBinChange: (Boolean) -> Unit,
    ) {
        this.onIncrementDataVersion = onIncrementDataVersion
        this.onToastMessageChange = onToastMessageChange
        this.onShowRecycleBinChange = onShowRecycleBinChange
    }

    fun attach(
        readGateway: DarkLedgerReadGateway?,
        voidController: DarkTransactionVoidController,
        restoreController: DarkTransactionRestoreController,
    ) {
        this.readGateway = readGateway
        this.voidController = voidController
        this.restoreController = restoreController
    }

    fun onUndoTimerElapsed(noticeId: Long) {
        voidUndoNotice = darkVoidUndoOnTimer(voidUndoNotice, noticeId)
    }

    fun applyRestoreOutcome() {
        val restore = restoreController ?: return
        if (!undoConsuming) return
        if (restore.submitting) return
        val active = voidUndoNotice ?: return
        val message = restore.restoreMessage
        val unknown = restore.unknownRequestId != null
        when {
            unknown -> {
                voidUndoNotice = darkVoidUndoClearOnFailure(voidUndoNotice, active.noticeId)
                swipeFeedbackMessage = message ?: DARK_VOID_UNKNOWN_COMMIT_MESSAGE
                swipeFeedbackAction = DarkSwipeFeedbackAction.OpenRecycleBin
            }
            message != null -> {
                voidUndoNotice = darkVoidUndoClearOnFailure(voidUndoNotice, active.noticeId)
                swipeFeedbackMessage = message
                swipeFeedbackAction = DarkSwipeFeedbackAction.OpenRecycleBin
            }
        }
    }

    fun applyVoidOutcome() {
        val void = voidController ?: return
        if (void.submitting || void.rechecking) return
        val unknown = void.unknownRequestId
        val message = void.voidMessage
        when {
            unknown != null -> {
                swipeFeedbackMessage = message ?: DARK_VOID_UNKNOWN_COMMIT_MESSAGE
                swipeFeedbackAction = DarkSwipeFeedbackAction.RecheckVoid
            }
            message != null -> {
                if (swipeFeedbackAction == DarkSwipeFeedbackAction.RecheckVoid) {
                    swipeFeedbackAction = DarkSwipeFeedbackAction.None
                }
                swipeFeedbackMessage = message
                void.clearMessage()
            }
        }
    }

    fun onSwipeVoid(transactionId: TransactionId) {
        val void = voidController ?: return
        val restore = restoreController ?: return
        val busy =
            lookupInFlight ||
                void.submitting ||
                void.unknownRequestId != null ||
                restore.submitting ||
                restore.unknownRequestId != null
        if (busy) return
        lookupInFlight = true
        swipeFeedbackMessage = null
        swipeFeedbackAction = DarkSwipeFeedbackAction.None
        voidUndoNotice = null
        val gateway = readGateway
        scope.launch {
            val detailResult =
                try {
                    gateway?.loadTransactionDetail(transactionId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkTransactionDetailResult.Unavailable(DARK_DETAIL_READ_FAILED_MESSAGE)
                }
            lookupInFlight = false
            when (detailResult) {
                null,
                is DarkTransactionDetailResult.Unavailable,
                -> {
                    val message =
                        (detailResult as? DarkTransactionDetailResult.Unavailable)?.message
                            ?: DARK_DETAIL_READ_FAILED_MESSAGE
                    onToastMessageChange(message)
                }
                is DarkTransactionDetailResult.Loaded -> {
                    val detail = detailResult.data
                    if (!darkDirectVoidAllowed(detail)) {
                        onToastMessageChange(DARK_DIRECT_VOID_BLOCKED_MESSAGE)
                    } else {
                        voidUndoNoticeSequence += 1L
                        val noticeId = voidUndoNoticeSequence
                        void.submit(
                            transactionId = transactionId,
                            reason = darkDirectVoidReason(),
                            newRequestId = { darkRandomRequestId() },
                            scope = scope,
                            onVoidSuccess = {
                                onIncrementDataVersion()
                                voidUndoNotice =
                                    darkVoidUndoNoticeShow(
                                        transactionId = transactionId,
                                        expectedVersion = null,
                                        noticeId = noticeId,
                                    )
                            },
                        )
                    }
                }
            }
        }
    }

    fun onUndoVoid() {
        val restore = restoreController ?: return
        val active = voidUndoNotice
        val next = active?.let { darkVoidUndoBeginUndo(it, it.noticeId) }
        if (
            next == null ||
            restore.submitting ||
            restore.unknownRequestId != null
        ) {
            return
        }
        swipeFeedbackMessage = null
        swipeFeedbackAction = DarkSwipeFeedbackAction.None
        voidUndoNotice = next
        val started =
            restore.submit(
                transactionId = next.transactionId,
                reason = darkDirectUndoReason(),
                newRequestId = { darkRandomRequestId() },
                scope = scope,
                onRestoreSuccess = {
                    voidUndoNotice = darkVoidUndoClear(voidUndoNotice, next.noticeId)
                    onIncrementDataVersion()
                    onToastMessageChange("已撤销作废")
                },
            )
        if (!started) {
            voidUndoNotice = darkVoidUndoClearOnFailure(voidUndoNotice, next.noticeId)
            swipeFeedbackMessage =
                restore.restoreMessage ?: DARK_RESTORE_SNAPSHOT_UNAVAILABLE_MESSAGE
            swipeFeedbackAction = DarkSwipeFeedbackAction.OpenRecycleBin
        }
    }

    fun onDismissSwipeFeedback() {
        swipeFeedbackMessage = null
        swipeFeedbackAction = DarkSwipeFeedbackAction.None
    }

    fun onSwipeFeedbackAction() {
        when (swipeFeedbackAction) {
            DarkSwipeFeedbackAction.None -> onDismissSwipeFeedback()
            DarkSwipeFeedbackAction.OpenRecycleBin -> {
                onDismissSwipeFeedback()
                onShowRecycleBinChange(true)
            }
            DarkSwipeFeedbackAction.RecheckVoid -> {
                val void = voidController ?: return
                void.recheck(
                    scope = scope,
                    onVoidSuccess = {
                        onIncrementDataVersion()
                        swipeFeedbackMessage = null
                        swipeFeedbackAction = DarkSwipeFeedbackAction.None
                        controllerGeneration += 1
                    },
                )
            }
        }
    }
}

@Composable
internal fun rememberDarkShellSwipeVoidHost(
    readGateway: DarkLedgerReadGateway?,
    unresolvedOperations: DarkUnresolvedOperationHolder,
    onIncrementDataVersion: () -> Unit,
    onToastMessageChange: (String?) -> Unit,
    onShowRecycleBinChange: (Boolean) -> Unit,
): DarkShellSwipeVoidHost {
    val scope = rememberCoroutineScope()
    val host = remember(scope) { DarkShellSwipeVoidHost(scope = scope) }
    host.updateCallbacks(
        onIncrementDataVersion = onIncrementDataVersion,
        onToastMessageChange = onToastMessageChange,
        onShowRecycleBinChange = onShowRecycleBinChange,
    )
    val voidController =
        remember(readGateway, host.controllerGeneration) {
            DarkTransactionVoidController(gateway = readGateway)
        }
    val restoreController =
        remember(readGateway, unresolvedOperations) {
            DarkTransactionRestoreController(
                gateway = readGateway,
                onUnknownRetained = { requestId, snapshot ->
                    unresolvedOperations.putRestore(requestId, snapshot)
                },
                onUnknownCleared = { _, snapshot ->
                    unresolvedOperations.removeRestore(snapshot)
                },
            )
        }
    host.attach(
        readGateway = readGateway,
        voidController = voidController,
        restoreController = restoreController,
    )

    val voidUndoNotice = host.voidUndoNotice
    LaunchedEffect(voidUndoNotice?.noticeId) {
        val active = voidUndoNotice ?: return@LaunchedEffect
        delay(VOID_UNDO_DURATION_MS)
        host.onUndoTimerElapsed(active.noticeId)
    }
    LaunchedEffect(
        host.undoConsuming,
        restoreController.submitting,
        restoreController.unknownRequestId,
        restoreController.restoreMessage,
    ) {
        host.applyRestoreOutcome()
    }
    LaunchedEffect(
        voidController.submitting,
        voidController.rechecking,
        voidController.voidMessage,
        voidController.unknownRequestId,
    ) {
        host.applyVoidOutcome()
    }
    return host
}

@Composable
internal fun DarkShellSwipeBannersHost(
    showMine: Boolean,
    shareRejection: ShareRejectionReason?,
    hoistedUnknownCount: Int,
    toastMessage: String?,
    contentBottomClearance: Dp,
    onDismissShareRejection: () -> Unit,
    onOpenMine: () -> Unit,
    swipeHost: DarkShellSwipeVoidHost,
) {
    DarkLedgerShellBanners(
        showMine = showMine,
        shareRejection = shareRejection,
        hoistedUnknownCount = hoistedUnknownCount,
        toastMessage = toastMessage,
        contentBottomClearance = contentBottomClearance,
        onDismissShareRejection = onDismissShareRejection,
        onOpenMine = onOpenMine,
        voidUndoNotice = swipeHost.voidUndoNotice,
        onUndoVoid = swipeHost::onUndoVoid,
        swipeFeedbackMessage = swipeHost.swipeFeedbackMessage,
        swipeFeedbackAction = swipeHost.swipeFeedbackAction,
        swipeRechecking = swipeHost.rechecking,
        onSwipeFeedbackAction = swipeHost::onSwipeFeedbackAction,
        onDismissSwipeFeedback = swipeHost::onDismissSwipeFeedback,
    )
}
