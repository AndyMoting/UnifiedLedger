package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.ENTRY_NOTE_MAX_CODE_POINTS
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ExplicitlyConfirmedTransactionCorrection
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionCorrectionRequestSnapshot
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.VOID_REASON_NOTE_MAX_LENGTH
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.domain.parseExactDecimal
import com.unifiedledger.domain.parseExactDecimalLenient
import com.unifiedledger.ui.TRANSACTION_EDIT_CONFIRM_STATEMENT
import com.unifiedledger.ui.TransactionEditOrigin
import com.unifiedledger.ui.VOID_IMPACT_STATEMENT
import com.unifiedledger.ui.VoidReasonDraft
import com.unifiedledger.ui.theme.DarkLedgerTheme
import com.unifiedledger.ui.toRequestSnapshot
import com.unifiedledger.ui.voidReasonCodeLabel
import com.unifiedledger.ui.voidReasonDraftRejection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.random.Random

private const val DETAIL_TOP_BAR_HEIGHT = 52
private val DETAIL_BACK_SIZE = 36.dp
private const val DARK_VOID_SUBMISSION_KEY = "void"
private const val DARK_EDIT_SUBMISSION_KEY = "edit"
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
    private val onSubmittingChange: (Boolean) -> Unit = {},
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

    private fun updateSubmitting(value: Boolean) {
        if (submitting == value) return
        submitting = value
        onSubmittingChange(value)
    }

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
        updateSubmitting(true)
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
            updateSubmitting(false)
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

/** Unicode code-point counter matching the entry note bound (surrogate pairs count once). */
internal fun darkCodePointCount(value: String): Int {
    var count = 0
    var index = 0
    while (index < value.length) {
        val char = value[index]
        index += if (char.isHighSurrogate() && index + 1 < value.length && value[index + 1].isLowSurrogate()) 2 else 1
        count += 1
    }
    return count
}

/** Truncates [value] to at most [maxCodePoints] code points without splitting a surrogate pair. */
internal fun darkLimitCodePoints(
    value: String,
    maxCodePoints: Int,
): String {
    if (maxCodePoints <= 0) return ""
    var count = 0
    var index = 0
    while (index < value.length && count < maxCodePoints) {
        val char = value[index]
        index += if (char.isHighSurrogate() && index + 1 < value.length && value[index + 1].isLowSurrogate()) 2 else 1
        count += 1
    }
    return value.substring(0, index)
}

/**
 * Builds one ordinary correction request from the edit form. Amount parsing reuses the strict
 * exact-decimal parser followed by the lenient one (never binary floating point); the statistics
 * instant is carried from [origin] verbatim; the note is bounded by [ENTRY_NOTE_MAX_CODE_POINTS].
 */
internal fun darkCorrectionRequest(
    ledgerId: LedgerId,
    requestId: RequestId,
    origin: TransactionEditOrigin,
    amountText: String,
    categoryId: CategoryId?,
    fundingAccountId: AccountId?,
    note: String,
    fallbackCurrency: CurrencyUnit? = null,
): ExplicitlyConfirmedTransactionCorrection? {
    val currency = origin.currency ?: fallbackCurrency ?: return null
    val trimmed = amountText.trim()
    if (trimmed.isEmpty()) return null
    val minorUnits =
        parseExactDecimal(trimmed, currency.precision)
            ?: parseExactDecimalLenient(trimmed, currency.precision)
            ?: return null
    if (minorUnits <= 0L) return null
    val category = categoryId ?: return null
    val funding = fundingAccountId ?: return null
    if (darkCodePointCount(note) > ENTRY_NOTE_MAX_CODE_POINTS) return null
    return ExplicitlyConfirmedTransactionCorrection(
        ledgerId = ledgerId,
        requestId = requestId,
        transactionId = origin.transactionId,
        expectedCurrentVersionId = origin.currentVersionId,
        note = note.ifEmpty { null },
        statisticsAt = origin.statisticsAt,
        amount = Money.ofMinor(minorUnits, currency),
        categoryId = category,
        fundingAccountId = funding,
        confirmation = ExplicitManualSave,
    )
}

internal class DarkTransactionEditController(
    private val gateway: DarkLedgerReadGateway?,
    private val onUnknownRetained: (RequestId, TransactionCorrectionRequestSnapshot) -> Unit = { _, _ -> },
    private val onUnknownCleared: (RequestId, TransactionCorrectionRequestSnapshot) -> Unit = { _, _ -> },
    private val onSubmittingChange: (Boolean) -> Unit = {},
) {
    var submitting by mutableStateOf(false)
        private set
    var rechecking by mutableStateOf(false)
        private set
    var editMessage by mutableStateOf<String?>(null)
    var unknownRequestId by mutableStateOf<RequestId?>(null)
        private set
    var unknownSnapshot by mutableStateOf<TransactionCorrectionRequestSnapshot?>(null)
        private set
    var staleVersion by mutableStateOf(false)
        private set

    private fun updateSubmitting(value: Boolean) {
        if (submitting == value) return
        submitting = value
        onSubmittingChange(value)
    }

    fun clearMessage() {
        editMessage = null
    }

    fun clearForReload() {
        editMessage = null
        staleVersion = false
    }

    /** Restores an unresolved operation retained by the shell-scoped holder after reopening. */
    fun seedUnknown(
        requestId: RequestId,
        snapshot: TransactionCorrectionRequestSnapshot,
    ) {
        unknownRequestId = requestId
        unknownSnapshot = snapshot
        editMessage = DARK_EDIT_UNKNOWN_COMMIT_MESSAGE
    }

    private fun retainUnknown(
        requestId: RequestId,
        snapshot: TransactionCorrectionRequestSnapshot,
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

    fun submit(
        request: ExplicitlyConfirmedTransactionCorrection,
        scope: CoroutineScope,
        onEditSuccess: () -> Unit = {},
    ): Boolean {
        if (gateway == null || submitting || unknownRequestId != null) return false
        // Freeze the snapshot beside the already-built request before sending anything, so an
        // exception can never strand the surface with an un-recheckable unknown outcome.
        val snapshot = request.toRequestSnapshot()
        updateSubmitting(true)
        editMessage = null
        staleVersion = false
        scope.launch { executeCorrection(request, onEditSuccess, snapshot) }
        return true
    }

    suspend fun executeCorrection(
        request: ExplicitlyConfirmedTransactionCorrection,
        onEditSuccess: () -> Unit = {},
        preResolvedSnapshot: TransactionCorrectionRequestSnapshot? = null,
    ) {
        try {
            val active = gateway ?: return
            val snapshot = preResolvedSnapshot ?: request.toRequestSnapshot()
            val result =
                try {
                    active.correctTransaction(request)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    editMessage = DARK_EDIT_UNKNOWN_COMMIT_MESSAGE
                    retainUnknown(request.requestId, snapshot)
                    return
                }
            when (result) {
                DarkCorrectionResult.Created -> {
                    editMessage = null
                    staleVersion = false
                    clearUnknown()
                    onEditSuccess()
                }
                is DarkCorrectionResult.StaleCurrentVersion -> {
                    staleVersion = true
                    editMessage = result.message
                }
                is DarkCorrectionResult.Rejected -> {
                    staleVersion = false
                    editMessage = result.message
                }
                is DarkCorrectionResult.UnknownCommit -> {
                    staleVersion = false
                    editMessage = result.message
                    retainUnknown(result.requestId, result.snapshot)
                }
            }
        } finally {
            updateSubmitting(false)
        }
    }

    fun recheck(
        scope: CoroutineScope,
        onEditSuccess: () -> Unit = {},
    ): Boolean {
        val requestId = unknownRequestId ?: return false
        if (gateway == null || rechecking) return false
        val snapshot =
            unknownSnapshot
                ?: run {
                    editMessage = DARK_EDIT_RECHECK_SNAPSHOT_MISSING_MESSAGE
                    return false
                }
        rechecking = true
        scope.launch { executeRecheck(requestId, snapshot, onEditSuccess) }
        return true
    }

    suspend fun executeRecheck(
        requestId: RequestId,
        snapshot: TransactionCorrectionRequestSnapshot,
        onEditSuccess: () -> Unit = {},
    ) {
        try {
            val active = gateway ?: return
            val result =
                try {
                    active.recheckCorrection(requestId, snapshot)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkCorrectionResult.UnknownCommit(DARK_VOID_RECHECK_UNAVAILABLE_MESSAGE, requestId, snapshot)
                }
            when (result) {
                DarkCorrectionResult.Created -> {
                    clearUnknown()
                    staleVersion = false
                    editMessage = null
                    onEditSuccess()
                }
                is DarkCorrectionResult.StaleCurrentVersion -> {
                    clearUnknown()
                    staleVersion = true
                    editMessage = result.message
                }
                is DarkCorrectionResult.Rejected -> {
                    clearUnknown()
                    staleVersion = false
                    editMessage = result.message
                }
                is DarkCorrectionResult.UnknownCommit -> {
                    retainUnknown(result.requestId, result.snapshot)
                    editMessage = result.message
                }
            }
        } finally {
            rechecking = false
        }
    }
}

/**
 * Tracks submission lifecycles reported directly by controllers so fast completions cannot leave
 * the shell's external-navigation/Back guard stuck at `true`.
 */
internal class DarkSubmittingTracker(
    private val onChange: (Boolean) -> Unit,
) {
    private val activeKeys = mutableSetOf<String>()
    private var reported = false

    fun update(
        key: String,
        active: Boolean,
    ) {
        val changed = if (active) activeKeys.add(key) else activeKeys.remove(key)
        if (!changed) return
        val combined = activeKeys.isNotEmpty()
        if (combined != reported) {
            reported = combined
            onChange(combined)
        }
    }

    fun reset() {
        activeKeys.clear()
        if (reported) {
            reported = false
            onChange(false)
        }
    }
}

@Composable
internal fun DarkTransactionDetailSheet(
    gateway: DarkLedgerReadGateway?,
    transactionId: TransactionId,
    onDismiss: () -> Unit,
    onVoidSuccess: () -> Unit = {},
    onEditSuccess: () -> Unit = {},
    modifier: Modifier = Modifier,
    reloadKey: Int = 0,
    newRequestId: () -> RequestId = { darkRandomRequestId() },
    voidSnapshotProvider: DarkVoidRequestSnapshotProvider? = gateway as? DarkVoidRequestSnapshotProvider,
    unresolvedOperations: DarkUnresolvedOperationHolder? = null,
    onSubmittingChange: (Boolean) -> Unit = {},
    tagMerchantGateway: DarkTagMerchantGateway? = null,
    importGateway: DarkImportGateway? = null,
    entryRefundAvailable: Boolean = false,
    onStartRefund: (TransactionId) -> Unit = {},
    onEditAnnotations: (TransactionId) -> Unit = {},
    onOpenRouteReplacement: (TransactionId) -> Unit = {},
) {
    val colors = DarkLedgerTheme.colors
    var detail by remember { mutableStateOf<DarkTransactionDetailData?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableStateOf(0) }
    var annotation by remember { mutableStateOf<DarkTransactionAnnotation?>(null) }
    var annotationCatalog by remember { mutableStateOf<DarkTagMerchantCatalog?>(null) }
    var routeReplacementAvailable by remember { mutableStateOf(false) }
    var voidExpanded by remember { mutableStateOf(false) }
    var selectedReason by remember { mutableStateOf<VoidReasonCode?>(null) }
    var note by remember { mutableStateOf("") }
    var editExpanded by remember { mutableStateOf(false) }
    var editAmount by remember { mutableStateOf("") }
    var editNote by remember { mutableStateOf("") }
    var editCategoryId by remember { mutableStateOf<CategoryId?>(null) }
    var editFundingAccountId by remember { mutableStateOf<AccountId?>(null) }
    var seededEditKey by remember { mutableStateOf<String?>(null) }
    val latestOnSubmittingChange = rememberUpdatedState(onSubmittingChange)
    val submittingTracker =
        remember {
            DarkSubmittingTracker { active -> latestOnSubmittingChange.value(active) }
        }
    val voidController =
        remember(gateway, voidSnapshotProvider) {
            DarkTransactionVoidController(
                gateway = gateway,
                snapshotProvider = voidSnapshotProvider,
                onSubmittingChange = { active -> submittingTracker.update(DARK_VOID_SUBMISSION_KEY, active) },
            )
        }
    val ledgerIdForStore = gateway?.ledgerId
    val editController =
        remember(gateway, unresolvedOperations, ledgerIdForStore, transactionId) {
            val controller =
                DarkTransactionEditController(
                    gateway = gateway,
                    onUnknownRetained = { requestId, snapshot ->
                        unresolvedOperations?.putEdit(requestId, snapshot)
                    },
                    onUnknownCleared = { _, snapshot ->
                        unresolvedOperations?.removeEdit(snapshot)
                    },
                    onSubmittingChange = { active -> submittingTracker.update(DARK_EDIT_SUBMISSION_KEY, active) },
                )
            unresolvedOperations
                ?.pendingEdit(ledgerIdForStore, transactionId)
                ?.let { pending -> controller.seedUnknown(pending.requestId, pending.snapshot) }
            controller
        }
    val scope = rememberCoroutineScope()
    val anySubmitting = voidController.submitting || editController.submitting
    val voidUnresolved = voidController.unknownRequestId != null
    val editUnresolved = editController.unknownRequestId != null
    val editBlockedByVoid = voidController.submitting || voidUnresolved
    val voidBlockedByEdit = editController.submitting || editUnresolved

    LaunchedEffect(editController.unknownRequestId) {
        if (editController.unknownRequestId != null) editExpanded = true
    }
    DisposableEffect(Unit) {
        onDispose { submittingTracker.reset() }
    }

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
                val origin = result.data.editOrigin
                val editKey = "${result.data.transactionId.value}:${origin?.currentVersionId?.value}"
                if (editKey != seededEditKey) {
                    seededEditKey = editKey
                    editAmount = origin?.amountText.orEmpty()
                    editNote = origin?.note.orEmpty()
                    editCategoryId = origin?.categoryId
                    editFundingAccountId = origin?.fundingAccountId
                }
                editController.clearForReload()
            }
            is DarkTransactionDetailResult.Unavailable -> {
                detail = null
                loadError = result.message
            }
        }
    }

    LaunchedEffect(tagMerchantGateway, transactionId, reloadKey, reloadNonce) {
        val active = tagMerchantGateway
        if (active == null || !active.annotationAvailable) {
            annotation = null
            annotationCatalog = null
            return@LaunchedEffect
        }
        val annotationResult =
            try {
                active.loadTransactionAnnotation(transactionId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        val catalogResult =
            try {
                active.loadCatalog()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        if (annotationResult is DarkTransactionAnnotationResult.Loaded) {
            annotation = annotationResult.annotation
            annotationCatalog = (catalogResult as? DarkTagMerchantCatalogResult.Loaded)?.catalog
        } else {
            annotation = null
            annotationCatalog = null
        }
    }

    LaunchedEffect(importGateway, transactionId, reloadKey, reloadNonce, detail?.isVoided == true) {
        val active = importGateway
        if (active == null || !active.routeReplacementAvailable || detail?.isVoided == true) {
            routeReplacementAvailable = false
            return@LaunchedEffect
        }
        routeReplacementAvailable =
            try {
                when (active.previewRouteReplacement(transactionId)) {
                    is DarkRouteReplacementPreviewResult.Available -> true
                    is DarkRouteReplacementPreviewResult.NotOffered,
                    is DarkRouteReplacementPreviewResult.InvalidRead,
                    -> false
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
    }

    val confirmVoid: () -> Unit = {
        val code = selectedReason
        val active = gateway
        val data = detail
        if (
            code != null &&
            active != null &&
            data != null &&
            !voidController.submitting &&
            voidController.unknownRequestId == null &&
            !editController.submitting &&
            editController.unknownRequestId == null
        ) {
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

    val onEditLanded: () -> Unit = {
        editExpanded = false
        reloadNonce += 1
        onEditSuccess()
    }

    val confirmEdit: () -> Unit = {
        val active = gateway
        val data = detail
        val origin = data?.editOrigin
        val ledger = active?.ledgerId
        if (
            active != null &&
            data != null &&
            origin != null &&
            ledger != null &&
            !editController.submitting &&
            editController.unknownRequestId == null &&
            !voidController.submitting &&
            voidController.unknownRequestId == null
        ) {
            val request =
                darkCorrectionRequest(
                    ledgerId = ledger,
                    requestId = newRequestId(),
                    origin = origin,
                    amountText = editAmount,
                    categoryId = editCategoryId,
                    fundingAccountId = editFundingAccountId,
                    note = editNote,
                    fallbackCurrency =
                        data.legs
                            .firstOrNull()
                            ?.amount
                            ?.currency,
                )
            if (request == null) {
                editController.editMessage =
                    "请填写有效的金额、分类与资金账户（备注不超过 $ENTRY_NOTE_MAX_CODE_POINTS 字）"
            } else {
                editController.submit(request, scope, onEditLanded)
            }
        }
    }

    val recheckEdit: () -> Unit = {
        editController.recheck(scope = scope, onEditSuccess = onEditLanded)
    }

    val refreshEditDetail: () -> Unit = {
        editController.clearForReload()
        reloadNonce += 1
    }

    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bg)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        DarkDetailTopBar(
            onDismiss = { if (!anySubmitting) onDismiss() },
            enabled = !anySubmitting,
        )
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
                    val actionsEnabled = darkDetailActionsEnabled(anySubmitting, voidUnresolved, editUnresolved)
                    DarkDetailContent(
                        detail = loaded,
                        annotation = annotation,
                        annotationCatalog = annotationCatalog,
                        refundActionVisible = darkDetailRefundActionVisible(loaded, entryRefundAvailable),
                        annotationActionVisible =
                            darkDetailAnnotationActionVisible(
                                loaded,
                                tagMerchantGateway?.annotationAvailable == true,
                            ),
                        routeReplacementActionVisible =
                            darkDetailRouteReplacementActionVisible(loaded, routeReplacementAvailable),
                        actionsEnabled = actionsEnabled,
                        onStartRefund = { if (actionsEnabled) onStartRefund(loaded.transactionId) },
                        onEditAnnotations = { if (actionsEnabled) onEditAnnotations(loaded.transactionId) },
                        onOpenRouteReplacement = { if (actionsEnabled) onOpenRouteReplacement(loaded.transactionId) },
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
                        editExpanded = editExpanded,
                        onToggleEdit = {
                            editExpanded = !editExpanded
                            editController.clearMessage()
                        },
                        editAmount = editAmount,
                        onEditAmountChange = {
                            editAmount = it
                            editController.clearMessage()
                        },
                        editNote = editNote,
                        onEditNoteChange = {
                            editNote = darkLimitCodePoints(it, ENTRY_NOTE_MAX_CODE_POINTS)
                            editController.clearMessage()
                        },
                        editCategoryId = editCategoryId,
                        onSelectEditCategory = {
                            editCategoryId = it
                            editController.clearMessage()
                        },
                        editFundingAccountId = editFundingAccountId,
                        onSelectEditFundingAccount = {
                            editFundingAccountId = it
                            editController.clearMessage()
                        },
                        editSubmitting = editController.submitting,
                        editRechecking = editController.rechecking,
                        editMessage = editController.editMessage,
                        editStale = editController.staleVersion,
                        editUnknown = editUnresolved,
                        editUnknownRecheckable =
                            editController.unknownRequestId != null && editController.unknownSnapshot != null,
                        editBlockedByVoid = editBlockedByVoid,
                        voidBlockedByEdit = voidBlockedByEdit,
                        confirmEdit = confirmEdit,
                        recheckEdit = recheckEdit,
                        onRefreshEditDetail = refreshEditDetail,
                    )
                }
            }
        }
    }
}

@Composable
private fun DarkDetailTopBar(
    onDismiss: () -> Unit,
    enabled: Boolean = true,
) {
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
                    .clickable(enabled = enabled, role = Role.Button, onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = DarkShellIcons.Close,
                contentDescription = "关闭",
                tint = if (enabled) colors.ink else colors.faint,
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
    annotation: DarkTransactionAnnotation?,
    annotationCatalog: DarkTagMerchantCatalog?,
    refundActionVisible: Boolean,
    annotationActionVisible: Boolean,
    routeReplacementActionVisible: Boolean,
    actionsEnabled: Boolean,
    onStartRefund: () -> Unit,
    onEditAnnotations: () -> Unit,
    onOpenRouteReplacement: () -> Unit,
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
    voidBlockedByEdit: Boolean,
    confirmVoid: () -> Unit,
    recheckVoid: () -> Unit,
    editExpanded: Boolean,
    onToggleEdit: () -> Unit,
    editAmount: String,
    onEditAmountChange: (String) -> Unit,
    editNote: String,
    onEditNoteChange: (String) -> Unit,
    editCategoryId: CategoryId?,
    onSelectEditCategory: (CategoryId) -> Unit,
    editFundingAccountId: AccountId?,
    onSelectEditFundingAccount: (AccountId) -> Unit,
    editSubmitting: Boolean,
    editRechecking: Boolean,
    editMessage: String?,
    editStale: Boolean,
    editUnknown: Boolean,
    editUnknownRecheckable: Boolean,
    editBlockedByVoid: Boolean,
    confirmEdit: () -> Unit,
    recheckEdit: () -> Unit,
    onRefreshEditDetail: () -> Unit,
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
        if (annotation != null) {
            DarkDetailAnnotationCard(annotation = annotation, catalog = annotationCatalog)
        }
        if (refundActionVisible || annotationActionVisible || routeReplacementActionVisible) {
            DarkDetailActionsSection(
                refundVisible = refundActionVisible,
                annotationVisible = annotationActionVisible,
                routeReplacementVisible = routeReplacementActionVisible,
                enabled = actionsEnabled,
                onStartRefund = onStartRefund,
                onEditAnnotations = onEditAnnotations,
                onOpenRouteReplacement = onOpenRouteReplacement,
            )
        }
        if (detail.versionHistory.isNotEmpty() || detail.versionHistoryError != null) {
            DarkVersionHistoryCard(detail = detail)
        }
        val editOrigin = detail.editOrigin
        if (detail.canEdit && editOrigin != null) {
            DarkEditSection(
                expanded = editExpanded,
                onToggle = onToggleEdit,
                origin = editOrigin,
                amount = editAmount,
                onAmountChange = onEditAmountChange,
                note = editNote,
                onNoteChange = onEditNoteChange,
                categoryId = editCategoryId,
                onSelectCategory = onSelectEditCategory,
                categoryOptions = detail.editCategoryOptions,
                fundingAccountId = editFundingAccountId,
                onSelectFundingAccount = onSelectEditFundingAccount,
                accountOptions = detail.editAccountOptions,
                submitting = editSubmitting,
                rechecking = editRechecking,
                message = editMessage,
                stale = editStale,
                unknown = editUnknown,
                unknownRecheckable = editUnknownRecheckable,
                blockedByVoid = editBlockedByVoid,
                confirmEdit = confirmEdit,
                recheckEdit = recheckEdit,
                onRefreshDetail = onRefreshEditDetail,
            )
        }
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
                blockedByEdit = voidBlockedByEdit,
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
private fun DarkDetailAnnotationCard(
    annotation: DarkTransactionAnnotation,
    catalog: DarkTagMerchantCatalog?,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    val tagNames = annotation.tagIds.map { darkSearchTagName(catalog, it) }.sorted()
    val merchantName = annotation.merchantId?.let { darkSearchMerchantName(catalog, it) }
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
            text = "标签与商家",
            color = colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        DarkDetailInfoRow(
            label = "标签",
            value = if (tagNames.isEmpty()) "无标签" else tagNames.joinToString("、"),
        )
        DarkDetailInfoRow(
            label = "商家",
            value = merchantName ?: "未关联商家",
        )
    }
}

@Composable
private fun DarkDetailActionsSection(
    refundVisible: Boolean,
    annotationVisible: Boolean,
    routeReplacementVisible: Boolean,
    enabled: Boolean,
    onStartRefund: () -> Unit,
    onEditAnnotations: () -> Unit,
    onOpenRouteReplacement: () -> Unit,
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
        Text(
            text = "快捷操作",
            color = colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        if (refundVisible) {
            DarkDetailActionButton(
                text = "记录退款",
                enabled = enabled,
                primary = true,
                onClick = onStartRefund,
            )
        }
        if (annotationVisible) {
            DarkDetailActionButton(
                text = "编辑标签/商家",
                enabled = enabled,
                primary = false,
                onClick = onEditAnnotations,
            )
        }
        if (routeReplacementVisible) {
            DarkDetailActionButton(
                text = "修正入账路线",
                enabled = enabled,
                primary = false,
                onClick = onOpenRouteReplacement,
            )
        }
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
private fun DarkVersionHistoryCard(detail: DarkTransactionDetailData) {
    val colors = DarkLedgerTheme.colors
    val items = detail.versionHistory
    val shape = RoundedCornerShape(18.dp)
    var expanded by remember(detail.transactionId, items.size) { mutableStateOf(items.size > 1) }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(
                        enabled = items.isNotEmpty(),
                        role = Role.Button,
                        onClick = { expanded = !expanded },
                    ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "版本历史",
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            if (items.isNotEmpty()) {
                Text(
                    text = if (expanded) "收起 · 共 ${items.size} 个版本" else "展开 · 共 ${items.size} 个版本",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
        }
        if (expanded) {
            items.forEach { item -> DarkVersionHistoryRow(item = item) }
        }
        detail.versionHistoryError?.let { error ->
            Text(
                text = error,
                color = colors.signal,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun DarkVersionHistoryRow(item: DarkVersionHistoryItem) {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = "版本 ${item.versionNumber}" + if (item.isCurrent) " · 当前版本" else "",
            color = if (item.isCurrent) colors.accentText else colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = "发生 ${item.occurredAtText} · 统计 ${item.statisticsAtText}",
            color = colors.muted,
            fontSize = 11.sp,
        )
        Text(
            text = "备注：${item.noteText?.takeIf { it.isNotBlank() } ?: "无"}",
            color = colors.muted,
            fontSize = 11.sp,
        )
    }
}

@Composable
private fun DarkEditSection(
    expanded: Boolean,
    onToggle: () -> Unit,
    origin: TransactionEditOrigin,
    amount: String,
    onAmountChange: (String) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit,
    categoryId: CategoryId?,
    onSelectCategory: (CategoryId) -> Unit,
    categoryOptions: List<Pair<CategoryId, String>>,
    fundingAccountId: AccountId?,
    onSelectFundingAccount: (AccountId) -> Unit,
    accountOptions: List<Pair<AccountId, String>>,
    submitting: Boolean,
    rechecking: Boolean,
    message: String?,
    stale: Boolean,
    unknown: Boolean,
    unknownRecheckable: Boolean,
    blockedByVoid: Boolean,
    confirmEdit: () -> Unit,
    recheckEdit: () -> Unit,
    onRefreshDetail: () -> Unit,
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
                text = "更正记录",
                color = colors.accentText,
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
                text = "金额" + (origin.currency?.let { "（${it.code}）" } ?: ""),
                color = colors.muted,
                fontSize = 12.sp,
            )
            DarkEditSingleLineField(
                value = amount,
                onValueChange = onAmountChange,
                placeholder = "请输入金额",
            )
            Text(
                text = "分类",
                color = colors.muted,
                fontSize = 12.sp,
            )
            if (categoryOptions.isEmpty()) {
                Text(text = "暂无可选分类", color = colors.faint, fontSize = 12.sp)
            } else {
                DarkEditChipRow(
                    options = categoryOptions,
                    selected = categoryId,
                    onSelect = onSelectCategory,
                )
            }
            Text(
                text = "资金账户",
                color = colors.muted,
                fontSize = 12.sp,
            )
            if (accountOptions.isEmpty()) {
                Text(text = "暂无可选账户", color = colors.faint, fontSize = 12.sp)
            } else {
                DarkEditChipRow(
                    options = accountOptions,
                    selected = fundingAccountId,
                    onSelect = onSelectFundingAccount,
                )
            }
            Text(
                text = "备注",
                color = colors.muted,
                fontSize = 12.sp,
            )
            DarkEditNoteField(note = note, onNoteChange = onNoteChange)
            Text(
                text = TRANSACTION_EDIT_CONFIRM_STATEMENT,
                color = colors.muted,
                fontSize = 12.sp,
            )
            val displayMessage =
                message
                    ?: when {
                        stale -> DARK_EDIT_STALE_VERSION_MESSAGE
                        unknown -> DARK_EDIT_UNKNOWN_COMMIT_MESSAGE
                        else -> null
                    }
            if (displayMessage != null) {
                Text(
                    text = displayMessage,
                    color = if (stale) colors.amber else colors.signal,
                    fontSize = 12.sp,
                )
            }
            when {
                stale -> {
                    DarkDetailActionButton(
                        text = "刷新详情",
                        enabled = true,
                        primary = false,
                        onClick = onRefreshDetail,
                    )
                }
                unknown -> {
                    if (unknownRecheckable) {
                        DarkDetailActionButton(
                            text = if (rechecking) "核对中…" else "核对结果",
                            enabled = !rechecking,
                            primary = false,
                            onClick = recheckEdit,
                        )
                    } else {
                        Text(
                            text = DARK_EDIT_RECHECK_SNAPSHOT_MISSING_MESSAGE,
                            color = colors.muted,
                            fontSize = 12.sp,
                        )
                    }
                }
                else -> {
                    val canConfirm =
                        !submitting &&
                            !blockedByVoid &&
                            amount.isNotBlank() &&
                            categoryId != null &&
                            fundingAccountId != null
                    DarkDetailActionButton(
                        text = if (submitting) "提交中…" else "确认更正",
                        enabled = canConfirm,
                        primary = true,
                        onClick = confirmEdit,
                    )
                }
            }
        }
    }
}

@Composable
private fun <T> DarkEditChipRow(
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (id, label) ->
            val isSelected = id == selected
            val shape = RoundedCornerShape(12.dp)
            Box(
                modifier =
                    Modifier
                        .clip(shape)
                        .background(if (isSelected) colors.accentSoft else colors.surface2)
                        .border(1.dp, if (isSelected) colors.accent else colors.line2, shape)
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { onSelect(id) },
                        ).padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (isSelected) colors.accentText else colors.ink2,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun DarkEditSingleLineField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = TextStyle(color = colors.ink, fontSize = 13.sp),
        cursorBrush = SolidColor(colors.accent),
        modifier =
            Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, colors.line2, shape),
        decorationBox = { innerTextField ->
            Box(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(text = placeholder, color = colors.faint, fontSize = 13.sp)
                }
                innerTextField()
            }
        },
    )
}

@Composable
private fun DarkEditNoteField(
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
                            text = "备注（可选，最多 $ENTRY_NOTE_MAX_CODE_POINTS 字）",
                            color = colors.faint,
                            fontSize = 13.sp,
                        )
                    }
                    innerTextField()
                }
                Text(
                    text = "${darkCodePointCount(note)}/$ENTRY_NOTE_MAX_CODE_POINTS",
                    color = colors.faint,
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.End),
                )
            }
        },
    )
}

@Composable
internal fun DarkDetailActionButton(
    text: String,
    enabled: Boolean,
    primary: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    val background =
        when {
            primary && enabled -> colors.accent
            enabled -> colors.surface2
            else -> colors.surface3
        }
    val borderColor =
        when {
            !enabled -> colors.line2
            primary -> colors.accent
            else -> colors.accent
        }
    val textColor =
        when {
            primary && enabled -> colors.accentOn
            enabled -> colors.accentText
            else -> colors.muted
        }
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(shape)
                .background(background)
                .border(1.dp, borderColor, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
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
    blockedByEdit: Boolean,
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
                            !blockedByEdit &&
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
            color = if (enabled) colors.accentOn else colors.muted,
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
