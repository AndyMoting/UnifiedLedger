package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.ManualRefundCandidate
import com.unifiedledger.application.QuickEntryTemplateDraft
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CoroutineScope

@Composable
internal fun DarkQuickEntryContent(
    controller: DarkEntryController,
    options: DarkEntryOptions,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
    initialKind: DarkEntryKind = DarkEntryKind.EXPENSE,
    onActivityChange: (DarkQuickEntryActivityState) -> Unit = {},
    onBusyChanged: ((Boolean) -> Unit)? = null,
    creatingCounterpartyState: MutableState<Boolean> = remember { mutableStateOf(false) },
    gateway: DarkEntryGateway? = null,
    prefill: DarkQuickEntryPrefill? = null,
) {
    val scope = rememberCoroutineScope()
    val masked = LocalAppearancePreferences.current.amountMasked()
    val availableKinds = remember(options) { darkQuickEntryAvailableKinds(options) }
    val prefillResolution = remember(options, prefill) { prefill?.let { darkResolveQuickEntryPrefill(it, options) } }
    val prefillBlockers = darkQuickEntryPrefillBlockers(prefill, prefillResolution)
    val resolvedInitialKind =
        prefillResolution?.kind ?: if (initialKind in availableKinds) initialKind else availableKinds.first()
    val kindState = rememberSaveable(initialKind) { mutableStateOf(darkQuickEntryInitialKind(initialKind = resolvedInitialKind)) }
    val expressionState = rememberSaveable { mutableStateOf(prefillResolution?.amountText ?: "") }
    val noteState = rememberSaveable { mutableStateOf(prefillResolution?.note ?: "") }
    val selectedCategoryIdState = rememberSaveable { mutableStateOf(prefillResolution?.categoryId) }
    val sourceAccountIdState =
        rememberSaveable {
            mutableStateOf(
                prefillResolution?.sourceAccountId
                    ?: darkQuickEntryInitialSourceAccountId(
                        options = options,
                        kind = resolvedInitialKind,
                        prefillAccountId = controller.prefillAccountId,
                    ),
            )
        }
    val destinationAccountIdState = rememberSaveable { mutableStateOf(prefillResolution?.destinationAccountId) }
    val selectedOriginalTransactionIdState = rememberSaveable { mutableStateOf(controller.prefillOriginalTransactionId?.value) }
    val selectedCounterpartyIdState = rememberSaveable { mutableStateOf(controller.prefillCounterpartyId?.value) }
    val selectedInterestCategoryIdState = rememberSaveable { mutableStateOf<String?>(null) }
    val interestTextState = rememberSaveable { mutableStateOf("") }
    val selectedTagIdsState = rememberSaveable(stateSaver = DARK_SELECTED_TAG_IDS_SAVER) { mutableStateOf<Set<String>>(emptySet()) }
    val selectedMerchantIdState = rememberSaveable { mutableStateOf<String?>(null) }
    val associationExpandedState = rememberSaveable { mutableStateOf(false) }
    val counterpartyExpandedState = rememberSaveable { mutableStateOf(false) }
    val newCounterpartyNameState = rememberSaveable { mutableStateOf("") }
    val creatingCounterparty = creatingCounterpartyState.value
    val counterpartyMessage = remember { mutableStateOf<String?>(null) }
    val refundCandidatesState = remember { mutableStateOf<List<ManualRefundCandidate>>(emptyList()) }
    val refundHasMoreState = remember { mutableStateOf(false) }
    val refundLoadingState = remember { mutableStateOf(false) }
    val refundLoadedState = remember { mutableStateOf(false) }
    val refundErrorState = remember { mutableStateOf<String?>(null) }
    val refundNextOffsetState = remember { mutableStateOf(0) }
    val refundPickerExpandedState = rememberSaveable { mutableStateOf(false) }
    val kindEditedState = rememberSaveable { mutableStateOf(false) }
    val categoryEditedState = rememberSaveable { mutableStateOf(false) }
    val accountEditedState = rememberSaveable { mutableStateOf(false) }
    val counterpartyEditedState = rememberSaveable { mutableStateOf(false) }
    val associationEditedState = rememberSaveable { mutableStateOf(false) }
    val message = remember { mutableStateOf(prefillResolution?.notice) }
    var showSaveTemplate by remember { mutableStateOf(false) }
    val refundState =
        DarkRefundCandidateState(
            candidatesState = refundCandidatesState,
            hasMoreState = refundHasMoreState,
            loadingState = refundLoadingState,
            loadedState = refundLoadedState,
            errorState = refundErrorState,
            nextOffsetState = refundNextOffsetState,
        )
    val draftState =
        DarkQuickEntryDraftState(
            kindState = kindState,
            expressionState = expressionState,
            noteState = noteState,
            selectedCategoryIdState = selectedCategoryIdState,
            sourceAccountIdState = sourceAccountIdState,
            destinationAccountIdState = destinationAccountIdState,
            selectedOriginalTransactionIdState = selectedOriginalTransactionIdState,
            selectedCounterpartyIdState = selectedCounterpartyIdState,
            selectedInterestCategoryIdState = selectedInterestCategoryIdState,
            interestTextState = interestTextState,
            selectedTagIdsState = selectedTagIdsState,
            selectedMerchantIdState = selectedMerchantIdState,
            associationExpandedState = associationExpandedState,
            counterpartyExpandedState = counterpartyExpandedState,
            newCounterpartyNameState = newCounterpartyNameState,
            refundPickerExpandedState = refundPickerExpandedState,
            kindEditedState = kindEditedState,
            categoryEditedState = categoryEditedState,
            accountEditedState = accountEditedState,
            counterpartyEditedState = counterpartyEditedState,
            associationEditedState = associationEditedState,
        )

    val writeLocked = controller.submitting || controller.rechecking || controller.hasUnknownCommit
    val writeBusy = writeLocked || creatingCounterparty

    fun setCreatingCounterparty(active: Boolean) {
        creatingCounterpartyState.value = active
        onBusyChanged?.invoke(active || controller.isBusy)
    }

    val activity =
        darkQuickEntryActivityState(
            controller = controller,
            creatingCounterparty = creatingCounterparty,
            expression = draftState.expression,
            note = draftState.note,
            kindEdited = draftState.kindEdited,
            categoryEdited = draftState.categoryEdited,
            accountEdited = draftState.accountEdited,
            interestText = draftState.interestText,
            counterpartyEdited = draftState.counterpartyEdited,
            associationEdited = draftState.associationEdited,
            pendingCounterpartyName = draftState.newCounterpartyName,
        )
    SideEffect {
        onActivityChange(activity)
    }

    val draft = remember(draftState.expression) { DarkExpressionDraft(draftState.expression) }
    val categories = activeCategories(options, draftState.kind)
    val preview = controller.preview(draft)
    val templateAmountInvalid =
        draftState.expression.isNotBlank() &&
            !(preview is DarkEntryAmountPreview.Valid && preview.money.minorUnits > 0L)
    val templateAmountMinor =
        if (!templateAmountInvalid && preview is DarkEntryAmountPreview.Valid) preview.money.minorUnits else null
    val interestPreview = controller.previewInterest(DarkExpressionDraft(draftState.interestText))
    val interestError =
        if (draftState.kind == DarkEntryKind.COLLECT) (interestPreview as? DarkEntryAmountPreview.Invalid)?.message else null
    val inlineMessage = message.value
    val selectedRefundCandidate =
        refundState.candidates.firstOrNull { it.transactionId.value == draftState.selectedOriginalTransactionId }
    val amountCaption =
        when (draftState.kind) {
            DarkEntryKind.REFUND -> darkRefundRemainingCaption(selectedRefundCandidate, masked)
            DarkEntryKind.LEND -> "借出本金"
            DarkEntryKind.COLLECT -> "收回本金"
            else -> null
        }

    DarkQuickEntrySelectionEffect(
        options = options,
        kind = draftState.kind,
        draftState = draftState,
        refundState = refundState,
        controller = controller,
        scope = scope,
        message = message,
        prefillBlockers = prefillBlockers,
    )

    val createCounterparty =
        darkQuickEntryCreateCounterpartyAction(
            controller = controller,
            scope = scope,
            draftState = draftState,
            counterpartyMessage = counterpartyMessage,
            creatingCounterparty = creatingCounterparty,
            writeBusy = writeBusy,
            setCreatingCounterparty = { active -> setCreatingCounterparty(active) },
        )
    val onKey = darkQuickEntryKeyAction(draft = draft, draftState = draftState, message = message)
    val onSubmit =
        darkQuickEntrySubmitAction(
            controller = controller,
            scope = scope,
            draftState = draftState,
            draft = draft,
            selectedRefundCandidate = selectedRefundCandidate,
            message = message,
            writeBusy = writeBusy,
            kind = draftState.kind,
            onSaved = onSaved,
        )
    val onSelectKind =
        darkQuickEntrySelectKindAction(
            controller = controller,
            options = options,
            draftState = draftState,
            message = message,
            writeBusy = writeBusy,
            prefillBlockers = prefillBlockers,
        )

    DarkQuickEntryBody(
        modifier = modifier,
        controller = controller,
        scope = scope,
        options = options,
        availableKinds = availableKinds,
        categories = categories,
        draftState = draftState,
        refundState = refundState,
        selectedRefundCandidate = selectedRefundCandidate,
        preview = preview,
        inlineMessage = inlineMessage,
        amountCaption = amountCaption,
        interestError = interestError,
        counterpartyMessage = counterpartyMessage,
        message = message,
        creatingCounterparty = creatingCounterparty,
        writeLocked = writeLocked,
        writeBusy = writeBusy,
        draft = draft,
        createCounterparty = createCounterparty,
        onKey = onKey,
        onSubmit = onSubmit,
        onSelectKind = onSelectKind,
        onOpenSaveTemplate = { showSaveTemplate = true },
        saveTemplateEnabled = gateway != null && !writeLocked && !controller.hasUnknownCommit,
        amountPrefilled = prefillResolution?.amountText?.isNotBlank() == true,
    )
    if (showSaveTemplate) {
        DarkQuickEntrySaveTemplateDialog(
            kind = draftState.kind,
            options = options,
            sourceAccountId = draftState.sourceAccountId,
            destinationAccountId = draftState.destinationAccountId,
            categoryId = draftState.selectedCategoryId,
            amountMinor = templateAmountMinor,
            amountInvalid = templateAmountInvalid,
            note = draftState.note,
            onDismiss = { showSaveTemplate = false },
            onSave = { draft: QuickEntryTemplateDraft ->
                gateway?.saveQuickEntryTemplate(draft)
                    ?: DarkQuickEntryTemplateSaveOutcome.Unavailable("当前暂不支持模板记账")
            },
            onSaved = { saved ->
                showSaveTemplate = false
                message.value = "已存为模板「${saved.name}」"
            },
        )
    }
}

@Composable
private fun DarkQuickEntryBody(
    modifier: Modifier,
    controller: DarkEntryController,
    scope: CoroutineScope,
    options: DarkEntryOptions,
    availableKinds: List<DarkEntryKind>,
    categories: List<DarkEntryCategoryOption>,
    draftState: DarkQuickEntryDraftState,
    refundState: DarkRefundCandidateState,
    selectedRefundCandidate: ManualRefundCandidate?,
    preview: DarkEntryAmountPreview,
    inlineMessage: String?,
    amountCaption: String?,
    interestError: String?,
    counterpartyMessage: MutableState<String?>,
    message: MutableState<String?>,
    creatingCounterparty: Boolean,
    writeLocked: Boolean,
    writeBusy: Boolean,
    draft: DarkExpressionDraft,
    createCounterparty: () -> Unit,
    onKey: (DarkExpressionKey) -> Unit,
    onSubmit: () -> Unit,
    onSelectKind: (DarkEntryKind) -> Unit,
    onOpenSaveTemplate: () -> Unit,
    saveTemplateEnabled: Boolean,
    amountPrefilled: Boolean = false,
) {
    Column(modifier = modifier.padding(horizontal = 16.dp)) {
        DarkEntrySegmented(
            selected = draftState.kind,
            kinds = availableKinds,
            onSelect = onSelectKind,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.weight(1f))
            DarkEntryActionText(
                text = "存为模板",
                enabled = saveTemplateEnabled,
                onClick = onOpenSaveTemplate,
            )
        }
        Spacer(Modifier.height(8.dp))
        DarkQuickEntryKindSection(
            kind = draftState.kind,
            options = options,
            categories = categories,
            selectedCategoryId = draftState.selectedCategoryId,
            onSelectCategory = {
                draftState.selectedCategoryId = it
                draftState.categoryEdited = true
                message.value = null
            },
            sourceAccountId = draftState.sourceAccountId,
            destinationAccountId = draftState.destinationAccountId,
            onSelectSourceAccount = {
                draftState.sourceAccountId = it
                draftState.accountEdited = true
                message.value = null
            },
            onSelectDestinationAccount = {
                draftState.destinationAccountId = it
                draftState.accountEdited = true
                message.value = null
            },
            onSwapAccounts = {
                val previous = draftState.sourceAccountId
                draftState.sourceAccountId = draftState.destinationAccountId
                draftState.destinationAccountId = previous
                draftState.accountEdited = true
                message.value = null
            },
            selectedRefundCandidate = selectedRefundCandidate,
            selectedOriginalTransactionId = draftState.selectedOriginalTransactionId,
            refundCandidates = refundState.candidates,
            refundHasMore = refundState.hasMore,
            refundLoading = refundState.loading,
            refundLoaded = refundState.loaded,
            refundError = refundState.error,
            refundPickerExpanded = draftState.refundPickerExpanded,
            onToggleRefundPicker = { draftState.refundPickerExpanded = !draftState.refundPickerExpanded },
            onSelectRefundCandidate = {
                draftState.selectedOriginalTransactionId = it.transactionId.value
                draftState.refundPickerExpanded = false
                message.value = null
            },
            onLoadMoreRefund = { refundState.loadMore(controller, scope) },
            onRetryRefund = { refundState.retry(controller, scope) },
            selectedCounterpartyId = draftState.selectedCounterpartyId,
            onSelectCounterparty = {
                draftState.selectedCounterpartyId = it
                draftState.counterpartyEdited = true
                message.value = null
            },
            counterpartyExpanded = draftState.counterpartyExpanded,
            newCounterpartyName = draftState.newCounterpartyName,
            onToggleNewCounterparty = {
                draftState.counterpartyExpanded = !draftState.counterpartyExpanded
                counterpartyMessage.value = null
            },
            onChangeNewCounterpartyName = { draftState.newCounterpartyName = it },
            onCreateCounterparty = createCounterparty,
            creatingCounterparty = creatingCounterparty,
            counterpartyWriteEnabled = !writeLocked,
            counterpartyMessage = counterpartyMessage.value,
            selectedInterestCategoryId = draftState.selectedInterestCategoryId,
            onSelectInterestCategory = {
                draftState.selectedInterestCategoryId = it
                message.value = null
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
        DarkQuickEntryDetailsSection(
            kind = draftState.kind,
            options = options,
            sourceAccountId = draftState.sourceAccountId,
            onSelectSourceAccount = {
                draftState.sourceAccountId = it
                draftState.accountEdited = true
                message.value = null
            },
            interestText = draftState.interestText,
            interestError = interestError,
            onInterestTextChange = {
                draftState.interestText = it
                message.value = null
            },
            associationExpanded = draftState.associationExpanded,
            onToggleAssociation = { draftState.associationExpanded = !draftState.associationExpanded },
            selectedTagIds = draftState.selectedTagIds,
            onToggleTag = { id ->
                draftState.selectedTagIds =
                    if (id in draftState.selectedTagIds) {
                        draftState.selectedTagIds - id
                    } else {
                        draftState.selectedTagIds + id
                    }
                draftState.associationEdited = true
                message.value = null
            },
            selectedMerchantId = draftState.selectedMerchantId,
            onSelectMerchant = { id ->
                draftState.selectedMerchantId = id
                draftState.associationEdited = true
                message.value = null
            },
            expressionText = draft.expression,
            preview = preview,
            currency = options.currency,
            inlineMessage = inlineMessage,
            amountCaption = amountCaption,
            note = draftState.note,
            onNoteChange = {
                draftState.note = capDarkEntryNote(it)
                message.value = null
            },
            onExpressionChange = {
                draftState.expression = it
                message.value = null
            },
            canDismiss = controller.canDismiss,
            onKey = onKey,
            onClearInput = {
                draftState.expression = ""
                message.value = null
            },
            onSubmit = onSubmit,
            submitting = controller.submitting,
            submitEnabled =
                !writeBusy &&
                    preview is DarkEntryAmountPreview.Valid &&
                    preview.money.minorUnits > 0L,
            amountPrefilled = amountPrefilled,
        )
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
internal fun DarkQuickEntryDetailsSection(
    kind: DarkEntryKind,
    options: DarkEntryOptions,
    sourceAccountId: String?,
    onSelectSourceAccount: (String) -> Unit,
    interestText: String,
    interestError: String?,
    onInterestTextChange: (String) -> Unit,
    associationExpanded: Boolean,
    onToggleAssociation: () -> Unit,
    selectedTagIds: Set<String>,
    onToggleTag: (String) -> Unit,
    selectedMerchantId: String?,
    onSelectMerchant: (String?) -> Unit,
    expressionText: String,
    preview: DarkEntryAmountPreview,
    currency: CurrencyUnit,
    inlineMessage: String?,
    amountCaption: String?,
    note: String,
    onNoteChange: (String) -> Unit,
    onExpressionChange: (String) -> Unit,
    canDismiss: Boolean,
    onKey: (DarkExpressionKey) -> Unit,
    onClearInput: () -> Unit,
    onSubmit: () -> Unit,
    submitting: Boolean,
    submitEnabled: Boolean,
    amountPrefilled: Boolean = false,
) {
    val colors = DarkLedgerTheme.colors
    if (kind != DarkEntryKind.TRANSFER) {
        Spacer(Modifier.height(8.dp))
        DarkAccountPickerRow(
            title =
                when (kind) {
                    DarkEntryKind.REFUND -> "到账"
                    DarkEntryKind.LEND -> "借出"
                    DarkEntryKind.COLLECT -> "收回"
                    else -> "账户"
                },
            accounts = darkQuickEntryAccounts(options, kind),
            selectedId = sourceAccountId,
            onSelect = onSelectSourceAccount,
        )
    }
    if (kind == DarkEntryKind.COLLECT) {
        Spacer(Modifier.height(6.dp))
        DarkInterestInput(
            value = interestText,
            error = interestError,
            onValueChange = onInterestTextChange,
        )
    }
    if (kind != DarkEntryKind.TRANSFER && kind != DarkEntryKind.REFUND) {
        Spacer(Modifier.height(6.dp))
        DarkAssociationSection(
            options = options,
            expanded = associationExpanded,
            onToggleExpanded = onToggleAssociation,
            selectedTagIds = selectedTagIds,
            onToggleTag = onToggleTag,
            selectedMerchantId = selectedMerchantId,
            onSelectMerchant = onSelectMerchant,
        )
    }
    Spacer(Modifier.height(6.dp))
    Text(
        text = if (kind == DarkEntryKind.REFUND) "到账日期 · ${options.todayText}" else "日期 · ${options.todayText}",
        color = colors.muted,
        fontSize = 12.sp,
    )
    Spacer(Modifier.height(4.dp))
    DarkMathField(
        expression = expressionText,
        onExpressionChange = onExpressionChange,
        preview = preview,
        currency = currency,
        enabled = canDismiss,
        caption = amountCaption,
        message = inlineMessage,
        prefilledAmount = amountPrefilled,
    )
    Spacer(Modifier.height(6.dp))
    if (kind != DarkEntryKind.REFUND) {
        DarkNoteField(
            note = note,
            onNoteChange = onNoteChange,
        )
        Spacer(Modifier.height(8.dp))
    }
    DarkEntryKeypad(
        onKey = { key -> if (canDismiss) onKey(key) },
        onClear = { if (canDismiss) onClearInput() },
        onSubmit = onSubmit,
        submitting = submitting,
        submitEnabled = submitEnabled,
    )
}

@Composable
internal fun DarkQuickEntryKindSection(
    kind: DarkEntryKind,
    options: DarkEntryOptions,
    categories: List<DarkEntryCategoryOption>,
    selectedCategoryId: String?,
    onSelectCategory: (String) -> Unit,
    sourceAccountId: String?,
    destinationAccountId: String?,
    onSelectSourceAccount: (String) -> Unit,
    onSelectDestinationAccount: (String) -> Unit,
    onSwapAccounts: () -> Unit,
    selectedRefundCandidate: ManualRefundCandidate?,
    selectedOriginalTransactionId: String?,
    refundCandidates: List<ManualRefundCandidate>,
    refundHasMore: Boolean,
    refundLoading: Boolean,
    refundLoaded: Boolean,
    refundError: String?,
    refundPickerExpanded: Boolean,
    onToggleRefundPicker: () -> Unit,
    onSelectRefundCandidate: (ManualRefundCandidate) -> Unit,
    onLoadMoreRefund: () -> Unit,
    onRetryRefund: () -> Unit,
    selectedCounterpartyId: String?,
    onSelectCounterparty: (String) -> Unit,
    counterpartyExpanded: Boolean,
    newCounterpartyName: String,
    onToggleNewCounterparty: () -> Unit,
    onChangeNewCounterpartyName: (String) -> Unit,
    onCreateCounterparty: () -> Unit,
    creatingCounterparty: Boolean,
    counterpartyWriteEnabled: Boolean,
    counterpartyMessage: String?,
    selectedInterestCategoryId: String?,
    onSelectInterestCategory: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    when (kind) {
        DarkEntryKind.EXPENSE, DarkEntryKind.INCOME ->
            DarkCategoryGrid(
                categories = categories,
                selectedId = selectedCategoryId,
                onSelect = onSelectCategory,
                modifier = modifier,
            )
        DarkEntryKind.TRANSFER ->
            DarkTransferSection(
                options = options,
                sourceAccountId = sourceAccountId,
                destinationAccountId = destinationAccountId,
                onSourceSelect = onSelectSourceAccount,
                onDestinationSelect = onSelectDestinationAccount,
                onSwap = onSwapAccounts,
                modifier = modifier,
            )
        DarkEntryKind.REFUND ->
            DarkRefundSection(
                selectedCandidate = selectedRefundCandidate,
                selectedTransactionId = selectedOriginalTransactionId,
                candidates = refundCandidates,
                hasMore = refundHasMore,
                loading = refundLoading,
                loaded = refundLoaded,
                error = refundError,
                pickerExpanded = refundPickerExpanded,
                onTogglePicker = onToggleRefundPicker,
                onSelectCandidate = onSelectRefundCandidate,
                onLoadMore = onLoadMoreRefund,
                onRetry = onRetryRefund,
                modifier = modifier,
            )
        DarkEntryKind.LEND ->
            DarkLendingCounterpartySection(
                options = options,
                selectedId = selectedCounterpartyId,
                onSelect = onSelectCounterparty,
                newExpanded = counterpartyExpanded,
                newName = newCounterpartyName,
                onToggleNew = onToggleNewCounterparty,
                onChangeNewName = onChangeNewCounterpartyName,
                onCreateNew = onCreateCounterparty,
                creating = creatingCounterparty,
                enabled = counterpartyWriteEnabled && !creatingCounterparty,
                message = counterpartyMessage,
                modifier = modifier,
            )
        DarkEntryKind.COLLECT ->
            Column(
                modifier = modifier,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "利息分类",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
                DarkCategoryGrid(
                    categories = options.interestCategories,
                    selectedId = selectedInterestCategoryId,
                    onSelect = onSelectInterestCategory,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
                DarkLendingCounterpartySection(
                    options = options,
                    selectedId = selectedCounterpartyId,
                    onSelect = onSelectCounterparty,
                    newExpanded = counterpartyExpanded,
                    newName = newCounterpartyName,
                    onToggleNew = onToggleNewCounterparty,
                    onChangeNewName = onChangeNewCounterpartyName,
                    onCreateNew = onCreateCounterparty,
                    creating = creatingCounterparty,
                    enabled = counterpartyWriteEnabled && !creatingCounterparty,
                    message = counterpartyMessage,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
    }
}
