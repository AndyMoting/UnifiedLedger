package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.VOID_REASON_NOTE_MAX_LENGTH
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.ui.VOID_IMPACT_STATEMENT
import com.unifiedledger.ui.VoidReasonDraft
import com.unifiedledger.ui.theme.DarkLedgerTheme
import com.unifiedledger.ui.voidReasonCodeLabel
import com.unifiedledger.ui.voidReasonDraftRejection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.random.Random

private const val DETAIL_TOP_BAR_HEIGHT = 52
private val DETAIL_BACK_SIZE = 36.dp
internal const val DARK_VOID_SNAPSHOT_UNAVAILABLE_MESSAGE = "暂时无法准备作废核对信息，本次未提交，请稍后重试"
internal const val DARK_VOID_RECHECK_SNAPSHOT_MISSING_MESSAGE = "缺少核对信息，请刷新详情或重启应用后确认是否已作废"

fun darkRandomRequestId(): RequestId = RequestId("dark-${Random.nextLong().toULong().toString(16)}-${Random.nextLong().toULong().toString(16)}")

/** Supplies the confirm-time snapshot when a void call throws before the gateway can build one. */
fun interface DarkVoidRequestSnapshotProvider {
    fun requestVoidSnapshot(
        transactionId: TransactionId,
        reason: VoidReason,
    ): TransactionVoidRequestSnapshot?
}

internal class DarkTransactionVoidController(
    private val gateway: DarkLedgerReadGateway?,
    private val snapshotProvider: DarkVoidRequestSnapshotProvider? = gateway as? DarkVoidRequestSnapshotProvider,
) {
    var submitting by mutableStateOf(false)
        private set
    var rechecking by mutableStateOf(false)
        private set
    var voidMessage by mutableStateOf<String?>(null)
    var unknownRequestId by mutableStateOf<RequestId?>(null)
        private set
    var unknownSnapshot by mutableStateOf<TransactionVoidRequestSnapshot?>(null)
        private set

    fun clearMessage() {
        voidMessage = null
    }

    private fun resolveSnapshot(
        transactionId: TransactionId,
        reason: VoidReason,
    ): TransactionVoidRequestSnapshot? =
        try {
            snapshotProvider?.requestVoidSnapshot(transactionId, reason)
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
        onVoidSuccess: () -> Unit = {},
    ): Boolean {
        if (gateway == null || submitting || unknownRequestId != null) return false
        // Acquire the recheckable snapshot before sending anything; without one an exception would
        // strand the UI on an unknowable outcome with no usable 「核对结果」 action.
        val snapshot =
            resolveSnapshot(transactionId, reason)
                ?: run {
                    voidMessage = DARK_VOID_SNAPSHOT_UNAVAILABLE_MESSAGE
                    return false
                }
        val requestId = newRequestId()
        submitting = true
        voidMessage = null
        scope.launch { executeVoid(transactionId, reason, requestId, onVoidSuccess, snapshot) }
        return true
    }

    suspend fun executeVoid(
        transactionId: TransactionId,
        reason: VoidReason,
        requestId: RequestId,
        onVoidSuccess: () -> Unit = {},
        preResolvedSnapshot: TransactionVoidRequestSnapshot? = null,
    ) {
        try {
            val active = gateway ?: return
            val snapshot = preResolvedSnapshot ?: resolveSnapshot(transactionId, reason)
            if (snapshot == null) {
                voidMessage = DARK_VOID_SNAPSHOT_UNAVAILABLE_MESSAGE
                return
            }
            val result =
                try {
                    active.voidTransaction(transactionId, reason, requestId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    voidMessage = DARK_VOID_UNKNOWN_COMMIT_MESSAGE
                    unknownRequestId = requestId
                    unknownSnapshot = snapshot
                    return
                }
            when (result) {
                DarkVoidResult.Created -> onVoidSuccess()
                is DarkVoidResult.Rejected -> voidMessage = result.message
                is DarkVoidResult.UnknownCommit -> {
                    voidMessage = result.message
                    unknownRequestId = result.requestId
                    unknownSnapshot = result.snapshot
                }
            }
        } finally {
            submitting = false
        }
    }

    fun recheck(
        scope: CoroutineScope,
        onVoidSuccess: () -> Unit = {},
    ): Boolean {
        val requestId = unknownRequestId ?: return false
        if (gateway == null || rechecking) return false
        val snapshot =
            unknownSnapshot
                ?: run {
                    voidMessage = DARK_VOID_RECHECK_SNAPSHOT_MISSING_MESSAGE
                    return false
                }
        rechecking = true
        scope.launch { executeRecheck(requestId, snapshot, onVoidSuccess) }
        return true
    }

    suspend fun executeRecheck(
        requestId: RequestId,
        snapshot: TransactionVoidRequestSnapshot,
        onVoidSuccess: () -> Unit = {},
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
                DarkVoidResult.Created -> onVoidSuccess()
                is DarkVoidResult.Rejected -> {
                    unknownRequestId = null
                    unknownSnapshot = null
                    voidMessage = result.message
                }
                is DarkVoidResult.UnknownCommit -> {
                    unknownRequestId = result.requestId
                    unknownSnapshot = result.snapshot
                    voidMessage = result.message
                }
            }
        } finally {
            rechecking = false
        }
    }
}

@Composable
fun DarkTransactionDetailSheet(
    gateway: DarkLedgerReadGateway?,
    transactionId: TransactionId,
    onDismiss: () -> Unit,
    onVoidSuccess: () -> Unit = {},
    modifier: Modifier = Modifier,
    reloadKey: Int = 0,
    newRequestId: () -> RequestId = { darkRandomRequestId() },
    voidSnapshotProvider: DarkVoidRequestSnapshotProvider? = gateway as? DarkVoidRequestSnapshotProvider,
) {
    val colors = DarkLedgerTheme.colors
    var detail by remember { mutableStateOf<DarkTransactionDetailData?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableStateOf(0) }
    var voidExpanded by remember { mutableStateOf(false) }
    var selectedReason by remember { mutableStateOf<VoidReasonCode?>(null) }
    var note by remember { mutableStateOf("") }
    val voidController =
        remember(gateway, voidSnapshotProvider) {
            DarkTransactionVoidController(gateway = gateway, snapshotProvider = voidSnapshotProvider)
        }
    val scope = rememberCoroutineScope()

    LaunchedEffect(gateway, transactionId, reloadKey, reloadNonce) {
        val active = gateway
        if (active == null) {
            loading = false
            detail = null
            loadError = DARK_DETAIL_UNWIRED_MESSAGE
            return@LaunchedEffect
        }
        loading = true
        loadError = null
        val result =
            try {
                active.loadTransactionDetail(transactionId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkTransactionDetailResult.Unavailable(DARK_DETAIL_READ_FAILED_MESSAGE)
            }
        loading = false
        when (result) {
            is DarkTransactionDetailResult.Loaded -> {
                detail = result.data
            }
            is DarkTransactionDetailResult.Unavailable -> {
                detail = null
                loadError = result.message
            }
        }
    }

    val confirmVoid: () -> Unit = {
        val code = selectedReason
        val active = gateway
        val data = detail
        if (code != null && active != null && data != null && !voidController.submitting && voidController.unknownRequestId == null) {
            val draft = VoidReasonDraft(code = code, note = note)
            val rejection = voidReasonDraftRejection(draft)
            if (rejection != null) {
                voidController.voidMessage = "请选择作废原因，且说明不超过 $VOID_REASON_NOTE_MAX_LENGTH 字"
            } else {
                val reason = VoidReason(code, note.ifEmpty { null })
                voidController.submit(
                    transactionId = data.transactionId,
                    reason = reason,
                    newRequestId = newRequestId,
                    scope = scope,
                    onVoidSuccess = onVoidSuccess,
                )
            }
        }
    }

    val recheckVoid: () -> Unit = {
        voidController.recheck(scope = scope, onVoidSuccess = onVoidSuccess)
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bg)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        DarkDetailTopBar(onDismiss = onDismiss)
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val loaded = detail
            when {
                loading -> DarkDetailPlainMessage(text = "正在读取交易详情…")
                loadError != null -> {
                    DarkDetailErrorState(
                        message = loadError.orEmpty(),
                        onRetry = { reloadNonce += 1 },
                    )
                }
                loaded == null -> {
                    DarkDetailErrorState(
                        message = DARK_DETAIL_READ_FAILED_MESSAGE,
                        onRetry = { reloadNonce += 1 },
                    )
                }
                else -> {
                    DarkDetailContent(
                        detail = loaded,
                        voidExpanded = voidExpanded,
                        onToggleVoid = {
                            voidExpanded = !voidExpanded
                            voidController.clearMessage()
                        },
                        selectedReason = selectedReason,
                        onSelectReason = {
                            selectedReason = it
                            voidController.clearMessage()
                        },
                        note = note,
                        onNoteChange = {
                            note = if (it.length <= VOID_REASON_NOTE_MAX_LENGTH) it else it.take(VOID_REASON_NOTE_MAX_LENGTH)
                            voidController.clearMessage()
                        },
                        submitting = voidController.submitting,
                        rechecking = voidController.rechecking,
                        voidMessage = voidController.voidMessage,
                        unknownRequestId = voidController.unknownRequestId,
                        unknownRecheckable =
                            voidController.unknownRequestId != null && voidController.unknownSnapshot != null,
                        confirmVoid = confirmVoid,
                        recheckVoid = recheckVoid,
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkDetailTopBar(onDismiss: () -> Unit) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(DETAIL_TOP_BAR_HEIGHT.dp)
                .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .size(DETAIL_BACK_SIZE)
                    .clip(CircleShape)
                    .background(colors.surface2)
                    .border(1.dp, colors.line2, CircleShape)
                    .clickable(role = Role.Button, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = DarkShellIcons.Close,
                contentDescription = "关闭",
                tint = colors.ink,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = "交易详情",
            color = colors.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DarkDetailContent(
    detail: DarkTransactionDetailData,
    voidExpanded: Boolean,
    onToggleVoid: () -> Unit,
    selectedReason: VoidReasonCode?,
    onSelectReason: (VoidReasonCode) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit,
    submitting: Boolean,
    rechecking: Boolean,
    voidMessage: String?,
    unknownRequestId: RequestId?,
    unknownRecheckable: Boolean,
    confirmVoid: () -> Unit,
    recheckVoid: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DarkDetailAmountCard(detail = detail)
        DarkDetailInfoCard(detail = detail)
        if (detail.canVoid) {
            DarkVoidSection(
                expanded = voidExpanded,
                onToggle = onToggleVoid,
                selectedReason = selectedReason,
                onSelectReason = onSelectReason,
                note = note,
                onNoteChange = onNoteChange,
                submitting = submitting,
                rechecking = rechecking,
                message = voidMessage,
                unknown = unknownRequestId != null,
                unknownRecheckable = unknownRecheckable,
                confirmVoid = confirmVoid,
                recheckVoid = recheckVoid,
            )
        }
    }
}

@Composable
private fun DarkDetailAmountCard(detail: DarkTransactionDetailData) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "类型 · ${detail.kindLabel}",
            color = colors.muted,
            fontSize = 12.sp,
        )
        detail.legs.forEach { leg ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = leg.accountName,
                        color = colors.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = leg.categoryText,
                        color = colors.muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = leg.amountText,
                    color = if (leg.amount.minorUnits < 0L) colors.red else colors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun DarkDetailInfoCard(detail: DarkTransactionDetailData) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        DarkDetailInfoRow(label = "发生时间", value = detail.occurredAtText)
        DarkDetailInfoRow(label = "统计时间", value = detail.statisticsAtText)
        DarkDetailInfoRow(label = "来源", value = detail.creationEntryLabel)
        DarkDetailInfoRow(label = "备注", value = detail.note?.takeIf { it.isNotBlank() } ?: "无备注")
    }
}

@Composable
private fun DarkDetailInfoRow(
    label: String,
    value: String,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            color = colors.muted,
            fontSize = 12.sp,
            modifier = Modifier.width(64.dp),
        )
        Text(
            text = value,
            color = colors.ink,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DarkVoidSection(
    expanded: Boolean,
    onToggle: () -> Unit,
    selectedReason: VoidReasonCode?,
    onSelectReason: (VoidReasonCode) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit,
    submitting: Boolean,
    rechecking: Boolean,
    message: String?,
    unknown: Boolean,
    unknownRecheckable: Boolean,
    confirmVoid: () -> Unit,
    recheckVoid: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "作废此记录",
                color = colors.signal,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (expanded) "收起" else "展开",
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        if (expanded) {
            Text(
                text = "作废原因",
                color = colors.muted,
                fontSize = 12.sp,
            )
            DarkVoidReasonPicker(
                selected = selectedReason,
                onSelect = onSelectReason,
            )
            DarkVoidNoteField(
                note = note,
                onNoteChange = onNoteChange,
            )
            Text(
                text = VOID_IMPACT_STATEMENT,
                color = colors.muted,
                fontSize = 12.sp,
            )
            if (message != null) {
                Text(
                    text = message,
                    color = colors.signal,
                    fontSize = 12.sp,
                )
            }
            if (unknown) {
                if (unknownRecheckable) {
                    DarkVoidRecheckButton(
                        rechecking = rechecking,
                        onClick = recheckVoid,
                    )
                } else {
                    Text(
                        text = DARK_VOID_RECHECK_SNAPSHOT_MISSING_MESSAGE,
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
                }
            } else {
                DarkVoidConfirmButton(
                    enabled =
                        selectedReason != null &&
                            !submitting &&
                            voidReasonDraftRejection(VoidReasonDraft(selectedReason, note)) == null,
                    submitting = submitting,
                    onClick = confirmVoid,
                )
            }
        }
    }
}

@Composable
private fun DarkVoidReasonPicker(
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
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { onSelect(code) },
                        ).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DarkRadioDot(selected = isSelected)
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
private fun DarkRadioDot(selected: Boolean) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier =
            Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(if (selected) colors.accent else colors.surface)
                .border(1.dp, if (selected) colors.accent else colors.line2, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(
                modifier =
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(colors.accentOn),
            )
        }
    }
}

@Composable
private fun DarkVoidNoteField(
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
                            text = "补充说明（可选，最多 $VOID_REASON_NOTE_MAX_LENGTH 字）",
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
private fun DarkVoidConfirmButton(
    enabled: Boolean,
    submitting: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(shape)
                .background(if (enabled) colors.signal else colors.surface3)
                .border(1.dp, if (enabled) colors.signal else colors.line2, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (submitting) "提交中…" else "确认作废",
            color = if (enabled) colors.bgDeep else colors.muted,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DarkVoidRecheckButton(
    rechecking: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, colors.accent, shape)
                .clickable(enabled = !rechecking, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (rechecking) "核对中…" else "核对结果",
            color = colors.accentText,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DarkDetailPlainMessage(text: String) {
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
private fun DarkDetailErrorState(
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
        val shape = RoundedCornerShape(14.dp)
        Box(
            modifier =
                Modifier
                    .clip(shape)
                    .background(colors.surface2)
                    .border(1.dp, colors.line2, shape)
                    .clickable(role = Role.Button, onClick = onRetry)
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "重试",
                color = colors.accentText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
