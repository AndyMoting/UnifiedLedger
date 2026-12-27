package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.domain.VOID_REASON_NOTE_MAX_LENGTH
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.RECYCLE_BIN_EMPTY_TEXT
import com.unifiedledger.ui.RESTORE_IMPACT_STATEMENT
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.VoidReasonDraft
import com.unifiedledger.ui.theme.DarkLedgerTheme
import com.unifiedledger.ui.voidReasonCodeLabel
import com.unifiedledger.ui.voidReasonDraftRejection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiButtonStyle

private val RECYCLE_TOP_BAR_HEIGHT = 52.dp
private val RECYCLE_BACK_SIZE = 36.dp

internal class DarkTransactionRestoreController(
    private val gateway: DarkLedgerReadGateway?,
    private val onUnknownRetained: (RequestId, TransactionVoidRequestSnapshot) -> Unit = { _, _ -> },
    private val onUnknownCleared: (RequestId, TransactionVoidRequestSnapshot) -> Unit = { _, _ -> },
    private val onSubmittingChange: (Boolean) -> Unit = {},
) {
    var submitting by mutableStateOf(false)
        private set
    var rechecking by mutableStateOf(false)
        private set
    var restoreMessage by mutableStateOf<String?>(null)
    var unknownRequestId by mutableStateOf<RequestId?>(null)
        private set
    var unknownSnapshot by mutableStateOf<TransactionVoidRequestSnapshot?>(null)
        private set

    private fun updateSubmitting(value: Boolean) {
        if (submitting == value) return
        submitting = value
        onSubmittingChange(value)
    }

    fun clearMessage() {
        restoreMessage = null
    }

    /** Restores an unresolved restore operation retained by the shell-scoped holder after reopening. */
    fun seedUnknown(
        requestId: RequestId,
        snapshot: TransactionVoidRequestSnapshot,
    ) {
        unknownRequestId = requestId
        unknownSnapshot = snapshot
        restoreMessage = DARK_VOID_UNKNOWN_COMMIT_MESSAGE
    }

    private fun retainUnknown(
        requestId: RequestId,
        snapshot: TransactionVoidRequestSnapshot,
    ) {
        unknownRequestId = requestId
        unknownSnapshot = snapshot
        onUnknownRetained(requestId, snapshot)
    }

    private fun clearUnknown() {
        val requestId = unknownRequestId
        val snapshot = unknownSnapshot
        unknownRequestId = null
        unknownSnapshot = null
        if (requestId != null && snapshot != null) onUnknownCleared(requestId, snapshot)
    }

    private fun resolveSnapshot(
        transactionId: TransactionId,
        reason: VoidReason,
    ): TransactionVoidRequestSnapshot? =
        try {
            gateway
                ?.requestRestoreSnapshot(transactionId, reason)
                ?.takeIf { it.factKind == TransactionVoidFactKind.RESTORE }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }

    fun submit(
        transactionId: TransactionId,
        reason: VoidReason,
        newRequestId: () -> RequestId,
        scope: CoroutineScope,
        onRestoreSuccess: () -> Unit = {},
    ): Boolean {
        if (gateway == null || submitting || unknownRequestId != null) return false
        // Acquire the recheckable RESTORE snapshot before sending anything; without one an
        // exception would strand the UI with no usable 「核对结果」 action.
        val snapshot =
            resolveSnapshot(transactionId, reason)
                ?: run {
                    restoreMessage = DARK_RESTORE_SNAPSHOT_UNAVAILABLE_MESSAGE
                    return false
                }
        val requestId = newRequestId()
        updateSubmitting(true)
        restoreMessage = null
        scope.launch { executeRestore(transactionId, reason, requestId, onRestoreSuccess, snapshot) }
        return true
    }

    suspend fun executeRestore(
        transactionId: TransactionId,
        reason: VoidReason,
        requestId: RequestId,
        onRestoreSuccess: () -> Unit = {},
        preResolvedSnapshot: TransactionVoidRequestSnapshot? = null,
    ) {
        try {
            val active = gateway ?: return
            // Keep the exact snapshot captured before dispatch; a post-dispatch failure must not
            // reconstruct a different snapshot from live state.
            val snapshot = preResolvedSnapshot ?: resolveSnapshot(transactionId, reason)
            if (snapshot == null) {
                restoreMessage = DARK_RESTORE_SNAPSHOT_UNAVAILABLE_MESSAGE
                return
            }
            val result =
                try {
                    active.restoreTransaction(transactionId, reason, requestId, snapshot)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    restoreMessage = DARK_VOID_UNKNOWN_COMMIT_MESSAGE
                    retainUnknown(requestId, snapshot)
                    return
                }
            when (result) {
                DarkVoidResult.Created -> {
                    restoreMessage = null
                    clearUnknown()
                    onRestoreSuccess()
                }
                is DarkVoidResult.Rejected -> restoreMessage = result.message
                is DarkVoidResult.UnknownCommit -> {
                    restoreMessage = result.message
                    retainUnknown(requestId, snapshot)
                }
            }
        } finally {
            updateSubmitting(false)
        }
    }

    fun recheck(
        scope: CoroutineScope,
        onRestoreSuccess: () -> Unit = {},
    ): Boolean {
        val requestId = unknownRequestId ?: return false
        if (gateway == null || rechecking) return false
        val snapshot =
            unknownSnapshot
                ?: run {
                    restoreMessage = DARK_RESTORE_RECHECK_SNAPSHOT_MISSING_MESSAGE
                    return false
                }
        rechecking = true
        scope.launch { executeRecheck(requestId, snapshot, onRestoreSuccess) }
        return true
    }

    suspend fun executeRecheck(
        requestId: RequestId,
        snapshot: TransactionVoidRequestSnapshot,
        onRestoreSuccess: () -> Unit = {},
    ) {
        try {
            val active = gateway ?: return
            val result =
                try {
                    active.recheckVoid(requestId, snapshot)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkVoidResult.UnknownCommit(DARK_VOID_RECHECK_UNAVAILABLE_MESSAGE, requestId, snapshot)
                }
            when (result) {
                DarkVoidResult.Created -> {
                    clearUnknown()
                    restoreMessage = null
                    onRestoreSuccess()
                }
                is DarkVoidResult.Rejected -> {
                    clearUnknown()
                    restoreMessage = result.message
                }
                is DarkVoidResult.UnknownCommit -> {
                    retainUnknown(result.requestId, result.snapshot)
                    restoreMessage = result.message
                }
            }
        } finally {
            rechecking = false
        }
    }
}

@Composable
internal fun DarkRecycleBinSheet(
    gateway: DarkLedgerReadGateway?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    reloadKey: Int = 0,
    onRestoreSuccess: () -> Unit = {},
    newRequestId: () -> RequestId = { darkRandomRequestId() },
    unresolvedOperations: DarkUnresolvedOperationHolder? = null,
    onSubmittingChange: (Boolean) -> Unit = {},
) {
    var items by remember { mutableStateOf<List<DarkRecycleBinItem>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableStateOf(0) }
    var expandedId by remember { mutableStateOf<String?>(null) }
    var selectedReason by remember { mutableStateOf<VoidReasonCode?>(null) }
    var note by remember { mutableStateOf("") }
    val latestOnSubmittingChange = rememberUpdatedState(onSubmittingChange)
    val ledgerIdForStore = gateway?.ledgerId
    val restoreController =
        remember(gateway, unresolvedOperations, ledgerIdForStore) {
            val controller =
                DarkTransactionRestoreController(
                    gateway = gateway,
                    onUnknownRetained = { requestId, snapshot ->
                        unresolvedOperations?.putRestore(requestId, snapshot)
                    },
                    onUnknownCleared = { _, snapshot ->
                        unresolvedOperations?.removeRestore(snapshot)
                    },
                    onSubmittingChange = { active -> latestOnSubmittingChange.value(active) },
                )
            unresolvedOperations
                ?.firstPendingRestore(ledgerIdForStore)
                ?.let { pending -> controller.seedUnknown(pending.requestId, pending.snapshot) }
            controller
        }
    val scope = rememberCoroutineScope()

    DisposableEffect(Unit) {
        onDispose { latestOnSubmittingChange.value(false) }
    }

    LaunchedEffect(gateway, reloadKey, reloadNonce) {
        val active = gateway
        if (active == null) {
            loading = false
            items = null
            loadError = DARK_RECYCLE_BIN_UNWIRED_MESSAGE
            return@LaunchedEffect
        }
        loading = true
        loadError = null
        val result =
            try {
                active.loadRecycleBin()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkRecycleBinResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)
            }
        loading = false
        when (result) {
            is DarkRecycleBinResult.Loaded -> items = result.items
            is DarkRecycleBinResult.Unavailable -> {
                items = null
                loadError = result.message
            }
        }
    }

    val onRestoreLanded: () -> Unit = {
        expandedId = null
        selectedReason = null
        note = ""
        restoreController.clearMessage()
        reloadNonce += 1
        onRestoreSuccess()
    }

    val restoreAvailable = gateway?.restoreAvailable == true
    val unknownSnapshot = restoreController.unknownSnapshot
    val unknownRequestId = restoreController.unknownRequestId
    val unknownTransactionId = unknownSnapshot?.transactionId
    val restoreInteractionLocked =
        restoreController.submitting ||
            restoreController.rechecking ||
            unknownRequestId != null ||
            unknownSnapshot != null
    val unknownRowTitle = items?.firstOrNull { it.transactionId == unknownTransactionId }?.title

    val statusBarTop = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
    QuietGlassSheetScaffold(
        modifier = modifier,
        topBar = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars),
            ) {
                DarkRecycleBinTopBar(
                    onClose = { if (!restoreController.submitting) onClose() },
                    enabled = !restoreController.submitting,
                )
            }
        },
        body = {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(top = statusBarTop + RECYCLE_TOP_BAR_HEIGHT),
            ) {
                if (unknownRequestId != null) {
                    DarkRestoreRecoveryBanner(
                        transactionId = unknownTransactionId,
                        title = unknownRowTitle,
                        message = restoreController.restoreMessage,
                        rechecking = restoreController.rechecking,
                        recheckable = unknownSnapshot != null,
                        onRecheck = {
                            restoreController.recheck(scope = scope, onRestoreSuccess = onRestoreLanded)
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    val loaded = items
                    when {
                        loading -> DarkRecycleBinMessage(text = "正在读取回收站…")
                        loadError != null -> {
                            DarkRecycleBinErrorState(
                                message = loadError.orEmpty(),
                                onRetry = { reloadNonce += 1 },
                            )
                        }
                        loaded == null -> {
                            DarkRecycleBinErrorState(
                                message = DARK_LEDGER_READ_FAILED_MESSAGE,
                                onRetry = { reloadNonce += 1 },
                            )
                        }
                        loaded.isEmpty() -> DarkRecycleBinMessage(text = RECYCLE_BIN_EMPTY_TEXT)
                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(loaded, key = { it.transactionId.value }) { item ->
                                    val boundToUnknown = unknownRequestId != null && unknownTransactionId == item.transactionId
                                    DarkRecycleBinRow(
                                        item = item,
                                        restoreAvailable = restoreAvailable,
                                        expanded = expandedId == item.transactionId.value,
                                        selectedReason = selectedReason,
                                        onSelectReason = {
                                            selectedReason = it
                                            restoreController.clearMessage()
                                        },
                                        note = note,
                                        onNoteChange = {
                                            note = if (it.length <= VOID_REASON_NOTE_MAX_LENGTH) it else it.take(VOID_REASON_NOTE_MAX_LENGTH)
                                            restoreController.clearMessage()
                                        },
                                        submitting = restoreController.submitting,
                                        rechecking = restoreController.rechecking,
                                        message = restoreController.restoreMessage,
                                        unknown = boundToUnknown,
                                        unknownRecheckable = boundToUnknown && unknownSnapshot != null,
                                        toggleEnabled = !restoreInteractionLocked,
                                        onToggleRestore = {
                                            val next = darkRecycleBinToggleTarget(expandedId, item.transactionId.value, restoreInteractionLocked)
                                            if (next != expandedId) {
                                                expandedId = next
                                                selectedReason = null
                                                note = ""
                                                restoreController.clearMessage()
                                            }
                                        },
                                        confirmRestore = {
                                            val code = selectedReason
                                            if (code != null && !restoreController.submitting && restoreController.unknownRequestId == null) {
                                                val draft = VoidReasonDraft(code = code, note = note)
                                                if (voidReasonDraftRejection(draft) != null) {
                                                    restoreController.restoreMessage =
                                                        "请选择恢复原因，且说明不超过 $VOID_REASON_NOTE_MAX_LENGTH 字"
                                                } else {
                                                    val reason = VoidReason(code, note.ifEmpty { null })
                                                    restoreController.submit(
                                                        transactionId = item.transactionId,
                                                        reason = reason,
                                                        newRequestId = newRequestId,
                                                        scope = scope,
                                                        onRestoreSuccess = onRestoreLanded,
                                                    )
                                                }
                                            }
                                        },
                                        recheckRestore = {
                                            restoreController.recheck(scope = scope, onRestoreSuccess = onRestoreLanded)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
    )
}

/** Row expansion target: locked rows cannot switch, and toggling the open row collapses it. */
internal fun darkRecycleBinToggleTarget(
    currentExpandedId: String?,
    targetId: String,
    locked: Boolean,
): String? {
    if (locked) return currentExpandedId
    return if (currentExpandedId == targetId) null else targetId
}

@Composable
private fun DarkRecycleBinTopBar(
    onClose: () -> Unit,
    enabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(RECYCLE_TOP_BAR_HEIGHT)
                .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QuietGlassIconButton(
            onClick = onClose,
            contentDescription = "关闭",
            enabled = enabled,
            size = RECYCLE_BACK_SIZE,
            fallbackStyle =
                if (LocalUiStylePreset.current == UiStylePreset.NOTHING) {
                    MochiButtonStyle.Outlined
                } else {
                    MochiButtonStyle.Tonal
                },
        ) { tint ->
            Icon(
                imageVector = DarkShellIcons.Close,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = "回收站",
            color = colors.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DarkRestoreRecoveryBanner(
    transactionId: TransactionId?,
    title: String?,
    message: String?,
    rechecking: Boolean,
    recheckable: Boolean,
    onRecheck: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, colors.signal, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "恢复结果未确认",
            color = colors.ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
        val label = title?.takeIf { it.isNotBlank() } ?: transactionId?.value
        if (label != null) {
            Text(
                text = "交易：$label",
                color = colors.ink2,
                fontSize = 12.sp,
            )
        }
        Text(
            text = message ?: DARK_VOID_UNKNOWN_COMMIT_MESSAGE,
            color = colors.signal,
            fontSize = 12.sp,
        )
        if (recheckable) {
            DarkDetailActionButton(
                text = if (rechecking) "核对中…" else "核对结果",
                enabled = !rechecking,
                primary = false,
                onClick = onRecheck,
            )
        } else {
            Text(
                text = DARK_RESTORE_RECHECK_SNAPSHOT_MISSING_MESSAGE,
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun DarkRecycleBinRow(
    item: DarkRecycleBinItem,
    restoreAvailable: Boolean,
    expanded: Boolean,
    selectedReason: VoidReasonCode?,
    onSelectReason: (VoidReasonCode) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit,
    submitting: Boolean,
    rechecking: Boolean,
    message: String?,
    unknown: Boolean,
    unknownRecheckable: Boolean,
    toggleEnabled: Boolean,
    onToggleRestore: () -> Unit,
    confirmRestore: () -> Unit,
    recheckRestore: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = item.title,
                    color = colors.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = item.kindLabel,
                    color = colors.muted,
                    fontSize = 11.sp,
                )
            }
            if (item.amountText.isNotEmpty()) {
                Spacer(Modifier.width(10.dp))
                Text(
                    text = darkDisplayAmount(item.amountText, com.unifiedledger.ui.LocalAmountMask.current),
                    color = colors.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Text(text = "原因：${item.reasonText}", color = colors.ink2, fontSize = 12.sp)
        Text(text = "作废时间：${item.voidedAtText}", color = colors.muted, fontSize = 12.sp)
        Text(text = item.dependenciesText, color = colors.muted, fontSize = 11.sp)
        Text(text = item.restoreStatusText, color = colors.muted, fontSize = 12.sp)

        if (darkRecycleBinRestoreAllowed(item = item, restoreAvailable = restoreAvailable)) {
            DarkDetailActionButton(
                text = if (expanded) "收起" else "恢复",
                enabled = toggleEnabled,
                primary = false,
                onClick = onToggleRestore,
            )
        }
        if (expanded && darkRecycleBinRestoreAllowed(item = item, restoreAvailable = restoreAvailable)) {
            DarkRestoreInlineConfirm(
                selectedReason = selectedReason,
                onSelectReason = onSelectReason,
                note = note,
                onNoteChange = onNoteChange,
                submitting = submitting,
                rechecking = rechecking,
                message = message,
                unknown = unknown,
                unknownRecheckable = unknownRecheckable,
                confirmRestore = confirmRestore,
                recheckRestore = recheckRestore,
            )
        }
    }
}

@Composable
private fun DarkRestoreInlineConfirm(
    selectedReason: VoidReasonCode?,
    onSelectReason: (VoidReasonCode) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit,
    submitting: Boolean,
    rechecking: Boolean,
    message: String?,
    unknown: Boolean,
    unknownRecheckable: Boolean,
    confirmRestore: () -> Unit,
    recheckRestore: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = "恢复原因", color = colors.muted, fontSize = 12.sp)
        DarkRestoreReasonPicker(selected = selectedReason, onSelect = onSelectReason)
        DarkRestoreNoteField(note = note, onNoteChange = onNoteChange)
        Text(text = RESTORE_IMPACT_STATEMENT, color = colors.muted, fontSize = 12.sp)
        if (message != null) {
            Text(text = message, color = colors.signal, fontSize = 12.sp)
        }
        if (unknown && message == null) {
            Text(text = DARK_VOID_UNKNOWN_COMMIT_MESSAGE, color = colors.signal, fontSize = 12.sp)
        }
        if (unknown) {
            if (unknownRecheckable) {
                DarkDetailActionButton(
                    text = if (rechecking) "核对中…" else "核对结果",
                    enabled = !rechecking,
                    primary = false,
                    onClick = recheckRestore,
                )
            } else {
                Text(
                    text = DARK_RESTORE_RECHECK_SNAPSHOT_MISSING_MESSAGE,
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
        } else {
            val canConfirm =
                selectedReason != null &&
                    !submitting &&
                    voidReasonDraftRejection(VoidReasonDraft(selectedReason, note)) == null
            DarkDetailActionButton(
                text = if (submitting) "提交中…" else "确认恢复",
                enabled = canConfirm,
                primary = true,
                onClick = confirmRestore,
            )
        }
    }
}

@Composable
private fun DarkRestoreReasonPicker(
    selected: VoidReasonCode?,
    onSelect: (VoidReasonCode) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        VoidReasonCode.entries.forEach { code ->
            val isSelected = code == selected
            val shape = RoundedCornerShape(12.dp)
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(if (isSelected) colors.accentSoft else colors.surface2)
                        .border(1.dp, if (isSelected) colors.accent else colors.line2, shape)
                        .clickable(role = Role.RadioButton, onClick = { onSelect(code) })
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) colors.accent else colors.surface)
                            .border(1.dp, if (isSelected) colors.accent else colors.line2, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isSelected) {
                        Box(
                            modifier =
                                Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(colors.accentOn),
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = voidReasonCodeLabel(code),
                    color = if (isSelected) colors.accentText else colors.ink,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun DarkRestoreNoteField(
    note: String,
    onNoteChange: (String) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    BasicTextField(
        value = note,
        onValueChange = onNoteChange,
        textStyle = TextStyle(color = colors.ink, fontSize = 13.sp),
        cursorBrush = SolidColor(colors.accent),
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp)
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, colors.line2, shape),
        decorationBox = { innerTextField ->
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp)) {
                    if (note.isEmpty()) {
                        Text(
                            text = "补充说明（选填，最多 $VOID_REASON_NOTE_MAX_LENGTH 字）",
                            color = colors.faint,
                            fontSize = 13.sp,
                        )
                    }
                    innerTextField()
                }
                Text(
                    text = "${note.length}/$VOID_REASON_NOTE_MAX_LENGTH",
                    color = colors.faint,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.End),
                )
            }
        },
    )
}

@Composable
private fun DarkRecycleBinMessage(text: String) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = colors.muted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun DarkRecycleBinErrorState(
    message: String,
    onRetry: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            color = colors.ink2,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        DarkDetailActionButton(
            text = "重试",
            enabled = true,
            primary = false,
            onClick = onRetry,
        )
    }
}
