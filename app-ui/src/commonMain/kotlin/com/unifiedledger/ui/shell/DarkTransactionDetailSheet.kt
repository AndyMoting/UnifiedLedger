package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.ENTRY_NOTE_MAX_CODE_POINTS
import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.VOID_REASON_NOTE_MAX_LENGTH
import com.unifiedledger.domain.VoidReasonCode

/** Identity-guarded slot for the active record's system-Back handler; stale disposals are no-ops. */
private class DarkDetailNestedBackHandlerSlot {
    private var owner: Any? = null
    private var handler: (() -> Boolean)? = null

    fun current(): (() -> Boolean)? = handler

    fun register(
        owner: Any,
        handler: () -> Boolean,
    ) {
        this.owner = owner
        this.handler = handler
    }

    fun clear(owner: Any) {
        if (this.owner !== owner) return
        this.owner = null
        this.handler = null
    }
}

@Composable
private fun rememberDarkDetailSystemBackHandler(onBack: () -> Unit): () -> Boolean {
    val latestOnBack = rememberUpdatedState(onBack)
    return remember {
        {
            latestOnBack.value()
            true
        }
    }
}

@Composable
private fun DarkDetailNestedBackEffect(
    isNestedRecord: Boolean,
    handler: () -> Boolean,
    slot: DarkDetailNestedBackHandlerSlot?,
) {
    val owner = remember { Any() }
    DisposableEffect(isNestedRecord, handler, slot) {
        if (slot != null) {
            slot.register(owner, handler)
        }
        onDispose { slot?.clear(owner) }
    }
}

/**
 * Root and nested record system Back both go through the record's inline-aware handler. Before a
 * record registers, a nested record consumes Back without popping its trail while the root lets
 * the shell close the overlay.
 */
internal fun darkDetailSystemBackInvoke(
    recordHandler: (() -> Boolean)?,
    isNested: Boolean,
): Boolean = recordHandler?.invoke() ?: isNested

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
    openCategoryPickerOnLoad: Boolean = false,
    ledgerGenerationKey: Int = 0,
    onBackHandlerChange: ((() -> Boolean)?) -> Unit = {},
) {
    var trail by remember(transactionId) { mutableStateOf<List<TransactionId>>(emptyList()) }
    val categoryPickerOnLoadGate = remember(transactionId) { DarkDetailCategoryPickerOnLoadGate() }
    val recordBackHandlerSlot = remember { DarkDetailNestedBackHandlerSlot() }
    val currentTransactionId = darkDetailNavigationCurrent(transactionId, trail)
    val openRelated: (TransactionId) -> Unit = { target ->
        darkDetailNavigationPush(
            rootTransactionId = transactionId,
            trail = trail,
            targetTransactionId = target,
        )?.let { next -> trail = next }
    }
    val dismissOrBack: () -> Unit = {
        when (val step = darkDetailNavigationBack(trail)) {
            is DarkDetailNavigationStep.Pop -> trail = step.trail
            DarkDetailNavigationStep.CloseOverlay -> onDismiss()
        }
    }
    val detailBackHandler: () -> Boolean =
        remember(trail) {
            {
                darkDetailSystemBackInvoke(
                    recordHandler = recordBackHandlerSlot.current(),
                    isNested = trail.isNotEmpty(),
                )
            }
        }
    val latestOnBackHandlerChange = rememberUpdatedState(onBackHandlerChange)
    DisposableEffect(detailBackHandler) {
        latestOnBackHandlerChange.value(detailBackHandler)
        onDispose { latestOnBackHandlerChange.value(null) }
    }
    key(currentTransactionId.value) {
        DarkTransactionRecordSheet(
            gateway = gateway,
            transactionId = currentTransactionId,
            onDismiss = dismissOrBack,
            onVoidSuccess = onVoidSuccess,
            onEditSuccess = onEditSuccess,
            modifier = modifier,
            reloadKey = reloadKey,
            newRequestId = newRequestId,
            voidSnapshotProvider = voidSnapshotProvider,
            unresolvedOperations = unresolvedOperations,
            onSubmittingChange = onSubmittingChange,
            tagMerchantGateway = tagMerchantGateway,
            importGateway = importGateway,
            entryRefundAvailable = entryRefundAvailable,
            onStartRefund = onStartRefund,
            onEditAnnotations = onEditAnnotations,
            onOpenRouteReplacement = onOpenRouteReplacement,
            openCategoryPickerOnLoad = openCategoryPickerOnLoad && trail.isEmpty(),
            categoryPickerOnLoadGate = categoryPickerOnLoadGate,
            ledgerGenerationKey = ledgerGenerationKey,
            onOpenRelatedTransaction = openRelated,
            isNestedRecord = trail.isNotEmpty(),
            backHandlerSlot = recordBackHandlerSlot,
        )
    }
}

@Composable
private fun DarkTransactionRecordSheet(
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
    openCategoryPickerOnLoad: Boolean = false,
    categoryPickerOnLoadGate: DarkDetailCategoryPickerOnLoadGate,
    ledgerGenerationKey: Int = 0,
    onOpenRelatedTransaction: (TransactionId) -> Unit = {},
    isNestedRecord: Boolean = false,
    backHandlerSlot: DarkDetailNestedBackHandlerSlot? = null,
) {
    var detail by remember { mutableStateOf<DarkTransactionDetailData?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableStateOf(0) }
    var annotation by remember { mutableStateOf<DarkTransactionAnnotation?>(null) }
    var annotationCatalog by remember { mutableStateOf<DarkTagMerchantCatalog?>(null) }
    var annotationField by remember { mutableStateOf<DarkDetailAnnotationField?>(null) }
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
    val inlineState = remember(transactionId) { DarkDetailInlineState() }
    var categoryPickerOpen by remember { mutableStateOf(false) }
    var categoryPickerSelection by remember { mutableStateOf<CategoryId?>(null) }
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
    val anyRechecking = voidController.rechecking || editController.rechecking
    val interactionLocked = anySubmitting || anyRechecking
    val voidUnresolved = voidController.unknownRequestId != null
    val editUnresolved = editController.unknownRequestId != null
    val editBlockedByVoid = voidController.submitting || voidUnresolved
    val voidBlockedByEdit = editController.submitting || editUnresolved
    val loadedDetail = detail
    val actionsEnabled = darkDetailActionsEnabled(anySubmitting, voidUnresolved, editUnresolved, anyRechecking)
    val inlinePendingRecovery = unresolvedOperations?.pendingEdit(ledgerIdForStore, transactionId) != null
    val annotationAvailable = tagMerchantGateway?.annotationAvailable == true
    val loadedVersion = loadedDetail?.editOrigin?.currentVersionId ?: loadedDetail?.currentVersionId
    val historyUi =
        rememberDarkDetailHistoryUiState(
            gateway = gateway,
            tagMerchantGateway = tagMerchantGateway,
            transactionId = transactionId,
            merchantId = annotation?.merchantId,
            ledgerGenerationKey = ledgerGenerationKey,
            reloadKey = reloadKey,
            reloadNonce = reloadNonce,
            detail = loadedDetail,
            scope = scope,
        )
    val retryVersionHistory: () -> Unit = { reloadNonce += 1 }
    val inlineEditable: (DarkInlineField) -> Boolean = { field ->
        darkDetailInlineFieldEditable(
            field = field,
            detail = loadedDetail,
            actionsEnabled = actionsEnabled,
            annotationAvailable = annotationAvailable,
            pendingRecovery = inlinePendingRecovery,
        )
    }
    val amountEditable = inlineEditable(DarkInlineField.AMOUNT)
    val noteEditable = inlineEditable(DarkInlineField.NOTE)
    val categoryEditable = inlineEditable(DarkInlineField.CATEGORY)
    LaunchedEffect(loadedVersion) {
        if (inlineState.invalidateIfVersionChanged(loadedVersion)) {
            editController.clearMessage()
        }
    }
    LaunchedEffect(editUnresolved, editController.staleVersion) {
        if (editUnresolved || editController.staleVersion) {
            inlineState.cancel()
            categoryPickerOpen = false
        }
    }
    LaunchedEffect(
        openCategoryPickerOnLoad,
        loadedDetail?.transactionId,
        loadedVersion,
        actionsEnabled,
        inlinePendingRecovery,
        isNestedRecord,
    ) {
        val openPicker =
            darkDetailOpenCategoryPickerOnLoad(
                openCategoryPickerOnLoad = openCategoryPickerOnLoad,
                detail = loadedDetail,
                actionsEnabled = actionsEnabled,
                pendingRecovery = inlinePendingRecovery,
                isNestedRecord = isNestedRecord,
            )
        if (categoryPickerOnLoadGate.consumeIfAllowed(openPicker)) {
            categoryPickerSelection = loadedDetail?.editOrigin?.categoryId
            categoryPickerOpen = true
            editController.clearMessage()
        }
    }
    DarkTransactionDetailEffects(
        gateway = gateway,
        transactionId = transactionId,
        reloadKey = reloadKey,
        reloadNonce = reloadNonce,
        tagMerchantGateway = tagMerchantGateway,
        importGateway = importGateway,
        detailIsVoided = detail?.isVoided == true,
        editController = editController,
        seededEditKey = seededEditKey,
        submittingTracker = submittingTracker,
        onLoadingChange = { loading = it },
        onDetailChange = { detail = it },
        onLoadErrorChange = { loadError = it },
        onEditSeeded = { key, amount, seededNote, category, account ->
            seededEditKey = key
            editAmount = amount
            editNote = seededNote
            editCategoryId = category
            editFundingAccountId = account
        },
        onEditExpandedChange = { editExpanded = it },
        onAnnotationChange = { annotation = it },
        onAnnotationCatalogChange = { annotationCatalog = it },
        onRouteReplacementAvailableChange = { routeReplacementAvailable = it },
    )
    val confirmVoid: () -> Unit = {
        darkConfirmVoidAction(
            gateway = gateway,
            detail = detail,
            selectedReason = selectedReason,
            note = note,
            voidController = voidController,
            editController = editController,
            newRequestId = newRequestId,
            scope = scope,
            onVoidSuccess = onVoidSuccess,
        )
    }
    val recheckVoid: () -> Unit = { darkRecheckVoidAction(voidController, scope, onVoidSuccess) }
    val onEditLanded: () -> Unit = {
        editExpanded = false
        inlineState.cancel()
        categoryPickerOpen = false
        reloadNonce += 1
        onEditSuccess()
    }
    val confirmEdit: () -> Unit = {
        darkConfirmEditAction(
            gateway = gateway,
            detail = detail,
            editAmount = editAmount,
            editCategoryId = editCategoryId,
            editFundingAccountId = editFundingAccountId,
            editNote = editNote,
            editController = editController,
            voidController = voidController,
            newRequestId = newRequestId,
            scope = scope,
            onEditLanded = onEditLanded,
        )
    }
    val recheckEdit: () -> Unit = { darkRecheckEditAction(editController, scope, onEditLanded) }
    val refreshEditDetail: () -> Unit = { darkRefreshEditDetailAction(editController) { reloadNonce += 1 } }
    val startInlineEdit: (DarkInlineField) -> Unit = { field ->
        val origin = detail?.editOrigin
        val version = origin?.currentVersionId
        val allowed = inlineEditable(field)
        if (origin != null && version != null && allowed) {
            val seedText =
                when (field) {
                    DarkInlineField.AMOUNT -> origin.amountText
                    DarkInlineField.NOTE -> origin.note.orEmpty()
                    else -> ""
                }
            if (inlineState.beginEdit(field, seedText, version, allowed)) {
                editController.clearMessage()
            }
        }
    }
    val onInlineDraftChange: (String) -> Unit = { text ->
        when (inlineState.activeField) {
            DarkInlineField.AMOUNT -> inlineState.updateDraft(darkInlineAmountInput(text))
            DarkInlineField.NOTE -> inlineState.updateDraft(darkLimitCodePoints(text, ENTRY_NOTE_MAX_CODE_POINTS))
            else -> inlineState.updateDraft(text)
        }
        editController.clearMessage()
    }
    val cancelInlineEdit: () -> Unit = {
        inlineState.cancel()
        editController.clearMessage()
    }
    val confirmInlineEdit: () -> Unit = {
        val field = inlineState.activeField
        val origin = detail?.editOrigin
        if (field != null && origin != null) {
            if (inlineState.expectedVersion != origin.currentVersionId) {
                inlineState.cancel()
                editController.clearMessage()
            } else {
                val draft = inlineState.draftText
                val newAmount = if (field == DarkInlineField.AMOUNT) draft else editAmount.ifEmpty { origin.amountText }
                val newNote = if (field == DarkInlineField.NOTE) draft else editNote
                editAmount = newAmount
                editNote = newNote
                editController.clearMessage()
                darkConfirmEditAction(
                    gateway = gateway,
                    detail = detail,
                    editAmount = newAmount,
                    editCategoryId = editCategoryId ?: origin.categoryId,
                    editFundingAccountId = editFundingAccountId ?: origin.fundingAccountId,
                    editNote = newNote,
                    editController = editController,
                    voidController = voidController,
                    newRequestId = newRequestId,
                    scope = scope,
                    onEditLanded = onEditLanded,
                )
            }
        }
    }
    val openCategoryPicker: () -> Unit = {
        val origin = detail?.editOrigin
        if (categoryEditable && origin != null && !inlineState.isEditing) {
            categoryPickerSelection = editCategoryId ?: origin.categoryId
            categoryPickerOpen = true
            editController.clearMessage()
        }
    }
    val saveCategoryPicker: () -> Unit = {
        val selected = categoryPickerSelection
        val origin = detail?.editOrigin
        if (selected != null && origin != null && !editController.submitting) {
            editCategoryId = selected
            editController.clearMessage()
            darkConfirmEditAction(
                gateway = gateway,
                detail = detail,
                editAmount = editAmount.ifEmpty { origin.amountText },
                editCategoryId = selected,
                editFundingAccountId = editFundingAccountId ?: origin.fundingAccountId,
                editNote = editNote,
                editController = editController,
                voidController = voidController,
                newRequestId = newRequestId,
                scope = scope,
                onEditLanded = onEditLanded,
            )
        }
    }
    val dismissDetailOrCancelInline: () -> Unit = {
        when (darkDetailDismissStep(interactionLocked, inlineState.isEditing, categoryPickerOpen)) {
            DarkDetailDismissStep.IGNORE_SUBMITTING -> Unit
            DarkDetailDismissStep.CANCEL_INLINE_EDIT -> {
                inlineState.cancel()
                editController.clearMessage()
            }
            DarkDetailDismissStep.CLOSE_CATEGORY_PICKER -> {
                categoryPickerOpen = false
                editController.clearMessage()
            }
            DarkDetailDismissStep.DISMISS -> onDismiss()
        }
    }
    val nestedSystemBackHandler = rememberDarkDetailSystemBackHandler(dismissDetailOrCancelInline)
    DarkDetailNestedBackEffect(isNestedRecord, nestedSystemBackHandler, backHandlerSlot)
    val statusBarTop = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
    val topBarInset = statusBarTop + DETAIL_TOP_BAR_HEIGHT.dp
    QuietGlassSheetScaffold(
        modifier = modifier,
        topBar = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars),
            ) {
                DarkDetailTopBar(
                    onDismiss = dismissDetailOrCancelInline,
                    enabled = !interactionLocked,
                    isNested = isNestedRecord,
                )
            }
        },
        body = {
            val contentReady = darkDetailContentReady(detail)
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .then(
                            if (contentReady) {
                                Modifier
                            } else {
                                Modifier.padding(top = topBarInset)
                            },
                        ),
            ) {
                val loaded = detail
                when {
                    loaded != null -> {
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
                            onEditTags = { if (actionsEnabled) annotationField = DarkDetailAnnotationField.TAGS },
                            onEditMerchant = { if (actionsEnabled) annotationField = DarkDetailAnnotationField.MERCHANT },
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
                            inlineState = inlineState,
                            amountEditable = amountEditable,
                            noteEditable = noteEditable,
                            categoryEditable = categoryEditable,
                            onStartInlineEdit = startInlineEdit,
                            onInlineDraftChange = onInlineDraftChange,
                            onConfirmInlineEdit = confirmInlineEdit,
                            onCancelInlineEdit = cancelInlineEdit,
                            onOpenCategoryPicker = openCategoryPicker,
                            historyUi = historyUi,
                            onRetryVersionHistory = retryVersionHistory,
                            onOpenRelatedTransaction = { target ->
                                if (actionsEnabled) onOpenRelatedTransaction(target)
                            },
                        )
                    }
                    loading -> DarkDetailPlainMessage(text = "正在读取交易详情…")
                    loadError != null -> {
                        DarkDetailErrorState(
                            message = loadError.orEmpty(),
                            onRetry = { reloadNonce += 1 },
                        )
                    }
                    else -> {
                        DarkDetailErrorState(
                            message = DARK_DETAIL_READ_FAILED_MESSAGE,
                            onRetry = { reloadNonce += 1 },
                        )
                    }
                }
            }
        },
    )
    val activeField = annotationField
    val activeAnnotation = annotation
    if (activeField != null && activeAnnotation != null) {
        DarkDetailAnnotationPickerDialog(
            field = activeField,
            gateway = tagMerchantGateway,
            annotation = activeAnnotation,
            catalog = annotationCatalog,
            onDismiss = { annotationField = null },
            onSaved = {
                annotationField = null
                reloadNonce += 1
            },
            onReloadRequested = { reloadNonce += 1 },
        )
    }
    val pickerDetail = detail
    if (categoryPickerOpen && pickerDetail != null) {
        DarkDetailInlineCategoryPickerDialog(
            options = pickerDetail.editCategoryOptions,
            selectedId = categoryPickerSelection,
            saving = editController.submitting,
            feedback = editController.editMessage,
            feedbackIsError = true,
            onSelect = { categoryId ->
                categoryPickerSelection = categoryId
                editController.clearMessage()
            },
            onDismiss = {
                if (!editController.submitting) {
                    categoryPickerOpen = false
                    editController.clearMessage()
                }
            },
            onSave = saveCategoryPicker,
        )
    }
}
