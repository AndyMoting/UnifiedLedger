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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
    var categoryPickerOnLoadConsumed by remember { mutableStateOf(false) }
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
    val loadedDetail = detail
    val actionsEnabled = darkDetailActionsEnabled(anySubmitting, voidUnresolved, editUnresolved)
    val inlinePendingRecovery = unresolvedOperations?.pendingEdit(ledgerIdForStore, transactionId) != null
    val annotationAvailable = tagMerchantGateway?.annotationAvailable == true
    val loadedVersion = loadedDetail?.editOrigin?.currentVersionId ?: loadedDetail?.currentVersionId
    val amountEditable =
        darkDetailInlineFieldEditable(
            field = DarkInlineField.AMOUNT,
            detail = loadedDetail,
            actionsEnabled = actionsEnabled,
            annotationAvailable = annotationAvailable,
            pendingRecovery = inlinePendingRecovery,
        )
    val noteEditable =
        darkDetailInlineFieldEditable(
            field = DarkInlineField.NOTE,
            detail = loadedDetail,
            actionsEnabled = actionsEnabled,
            annotationAvailable = annotationAvailable,
            pendingRecovery = inlinePendingRecovery,
        )
    val categoryEditable =
        darkDetailInlineFieldEditable(
            field = DarkInlineField.CATEGORY,
            detail = loadedDetail,
            actionsEnabled = actionsEnabled,
            annotationAvailable = annotationAvailable,
            pendingRecovery = inlinePendingRecovery,
        )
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
    ) {
        if (
            !categoryPickerOnLoadConsumed &&
            darkDetailOpenCategoryPickerOnLoad(
                openCategoryPickerOnLoad = openCategoryPickerOnLoad,
                detail = loadedDetail,
                actionsEnabled = actionsEnabled,
                pendingRecovery = inlinePendingRecovery,
            )
        ) {
            categoryPickerOnLoadConsumed = true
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
        val allowed =
            darkDetailInlineFieldEditable(
                field = field,
                detail = detail,
                actionsEnabled = actionsEnabled,
                annotationAvailable = annotationAvailable,
                pendingRecovery = inlinePendingRecovery,
            )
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
        when {
            anySubmitting -> Unit
            inlineState.isEditing -> {
                inlineState.cancel()
                editController.clearMessage()
            }
            categoryPickerOpen -> {
                categoryPickerOpen = false
                editController.clearMessage()
            }
            else -> onDismiss()
        }
    }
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
                    enabled = !anySubmitting,
                )
            }
        },
        body = {
            val contentReady = !loading && loadError == null && detail != null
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
