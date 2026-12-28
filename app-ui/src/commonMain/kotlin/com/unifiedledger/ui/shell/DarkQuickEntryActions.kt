package com.unifiedledger.ui.shell

import androidx.compose.runtime.MutableState
import com.unifiedledger.application.ManualRefundCandidate
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal fun darkQuickEntryCreateCounterpartyAction(
    controller: DarkEntryController,
    scope: CoroutineScope,
    draftState: DarkQuickEntryDraftState,
    counterpartyMessage: MutableState<String?>,
    creatingCounterparty: Boolean,
    writeBusy: Boolean,
    setCreatingCounterparty: (Boolean) -> Unit,
): () -> Unit =
    {
        val trimmed = draftState.newCounterpartyName.trim()
        if (!writeBusy && !creatingCounterparty) {
            if (trimmed.isEmpty()) {
                counterpartyMessage.value = "名称不能为空"
            } else {
                setCreatingCounterparty(true)
                counterpartyMessage.value = null
                scope.launch {
                    val result =
                        try {
                            controller.createCounterparty(trimmed)
                        } catch (cancelled: CancellationException) {
                            setCreatingCounterparty(false)
                            throw cancelled
                        }
                    setCreatingCounterparty(false)
                    when (result) {
                        is DarkCounterpartyCreateResult.Created -> {
                            draftState.selectedCounterpartyId = result.counterpartyId.value
                            draftState.counterpartyEdited = true
                            draftState.newCounterpartyName = ""
                            draftState.counterpartyExpanded = false
                            counterpartyMessage.value = "已新建往来对象：${result.name}"
                            controller.reload()
                        }
                        is DarkCounterpartyCreateResult.Failed -> counterpartyMessage.value = result.message
                    }
                }
            }
        }
    }

internal fun darkQuickEntryKeyAction(
    draft: DarkExpressionDraft,
    draftState: DarkQuickEntryDraftState,
    message: MutableState<String?>,
): (DarkExpressionKey) -> Unit =
    { key ->
        draftState.expression = draft.press(key).expression
        message.value = null
    }

internal fun darkQuickEntrySubmitAction(
    controller: DarkEntryController,
    scope: CoroutineScope,
    draftState: DarkQuickEntryDraftState,
    draft: DarkExpressionDraft,
    selectedRefundCandidate: ManualRefundCandidate?,
    message: MutableState<String?>,
    writeBusy: Boolean,
    kind: DarkEntryKind,
    onSaved: () -> Unit,
    recurringTarget: com.unifiedledger.application.RecurringBillSuggestionTarget? = null,
): () -> Unit =
    {
        if (!writeBusy) {
            message.value = null
            var originalAmountMessage: String? = null
            val originalAmountInfo =
                if (darkEntryKindSupportsOriginalAmount(kind)) {
                    when (val form = draftState.originalAmountFormResult()) {
                        DarkOriginalAmountFormResult.Absent -> null
                        is DarkOriginalAmountFormResult.Valid -> form.info
                        is DarkOriginalAmountFormResult.Invalid -> {
                            originalAmountMessage = form.message
                            null
                        }
                    }
                } else {
                    null
                }
            if (originalAmountMessage != null) {
                message.value = originalAmountMessage
            } else {
                scope.launch {
                    val outcome =
                        controller.submit(
                            kind = kind,
                            draft = draft,
                            categoryId = draftState.selectedCategoryId?.let { CategoryId(it) },
                            accountId = draftState.sourceAccountId?.let { AccountId(it) },
                            destinationAccountId =
                                if (kind == DarkEntryKind.TRANSFER) {
                                    draftState.destinationAccountId?.let { AccountId(it) }
                                } else {
                                    null
                                },
                            note = draftState.note,
                            originalTransactionId = draftState.selectedOriginalTransactionId?.let { TransactionId(it) },
                            arrivedAt = null,
                            counterpartyId = draftState.selectedCounterpartyId?.let { CounterpartyId(it) },
                            interestDraft = DarkExpressionDraft(draftState.interestText),
                            interestCategoryId = draftState.selectedInterestCategoryId?.let { CategoryId(it) },
                            tagIds = draftState.selectedTagIds.map { TagId(it) }.toSet(),
                            merchantId = draftState.selectedMerchantId?.let { MerchantId(it) },
                            refundRemainingMinorUnits = selectedRefundCandidate?.remaining?.minorUnits,
                            originalAmountInfo = originalAmountInfo,
                            recurringTarget = recurringTarget,
                        )
                    when (outcome) {
                        DarkEntrySubmitOutcome.Success -> onSaved()
                        is DarkEntrySubmitOutcome.Rejected -> message.value = outcome.message
                        is DarkEntrySubmitOutcome.UnknownCommit -> message.value = outcome.message
                        DarkEntrySubmitOutcome.Busy -> Unit
                    }
                }
            }
        }
    }

/** Entry kinds whose downstream manual-create path accepts [com.unifiedledger.domain.OriginalAmountInfo]. */
internal fun darkEntryKindSupportsOriginalAmount(kind: DarkEntryKind): Boolean =
    when (kind) {
        DarkEntryKind.EXPENSE,
        DarkEntryKind.INCOME,
        DarkEntryKind.TRANSFER,
        DarkEntryKind.LEND,
        DarkEntryKind.COLLECT,
        -> true
        DarkEntryKind.REFUND -> false
    }

internal fun DarkQuickEntryDraftState.originalAmountFormResult(): DarkOriginalAmountFormResult =
    darkOriginalAmountFormResult(
        originalAmountText = originalAmountText,
        originalCurrencyCode = originalCurrencyCode,
        originalCurrencyPrecisionText = originalCurrencyPrecisionText,
        settlementAmountText = settlementAmountText,
        settlementCurrencyCode = settlementCurrencyCode,
        settlementCurrencyPrecisionText = settlementCurrencyPrecisionText,
        channel = channelText,
        quotedRateText = quotedRateText,
        quotedRateDirection = quotedRateDirectionText,
        source = originalSource,
        note = originalNoteText,
        referenceId = referenceIdText,
    )

internal fun DarkQuickEntryDraftState.clearOriginalAmountDraft() {
    originalAmountText = ""
    originalCurrencyCode = DARK_ORIGINAL_AMOUNT_DEFAULT_CURRENCY
    originalCurrencyPrecisionText = DARK_ORIGINAL_AMOUNT_DEFAULT_PRECISION
    settlementAmountText = ""
    settlementCurrencyCode = DARK_ORIGINAL_AMOUNT_DEFAULT_SETTLEMENT_CURRENCY
    settlementCurrencyPrecisionText = DARK_ORIGINAL_AMOUNT_DEFAULT_PRECISION
    channelText = ""
    quotedRateText = ""
    quotedRateDirectionText = ""
    originalSource = com.unifiedledger.domain.OriginalAmountSource.USER_ENTERED
    originalNoteText = ""
    referenceIdText = ""
    originalAmountEdited = true
}

internal fun darkQuickEntrySelectKindAction(
    controller: DarkEntryController,
    options: DarkEntryOptions,
    draftState: DarkQuickEntryDraftState,
    message: MutableState<String?>,
    writeBusy: Boolean,
    prefillBlockers: DarkQuickEntryPrefillBlockers = DarkQuickEntryPrefillBlockers(),
): (DarkEntryKind) -> Unit =
    { next ->
        val previous = draftState.kind
        if (previous != next && !writeBusy) {
            val cleared =
                darkQuickEntryClearTypeScopedFields(
                    previousKind = previous,
                    nextKind = next,
                    selectedCounterpartyId = draftState.selectedCounterpartyId,
                    selectedOriginalTransactionId = draftState.selectedOriginalTransactionId,
                    destinationAccountId = draftState.destinationAccountId,
                    selectedInterestCategoryId = draftState.selectedInterestCategoryId,
                    interestText = draftState.interestText,
                )
            controller.onEntryKindChanged(previous, next)
            draftState.selectedCounterpartyId = cleared.selectedCounterpartyId
            draftState.selectedOriginalTransactionId = cleared.selectedOriginalTransactionId
            draftState.destinationAccountId = cleared.destinationAccountId
            draftState.selectedInterestCategoryId = cleared.selectedInterestCategoryId
            draftState.interestText = cleared.interestText
            draftState.kind = next
            draftState.kindEdited = true
            val prefillAccountId = controller.prefillAccountId
            val selection =
                darkQuickEntryRevalidateSelection(
                    options = options,
                    kind = next,
                    selectedCategoryId = draftState.selectedCategoryId,
                    sourceAccountId = draftState.sourceAccountId,
                    destinationAccountId = cleared.destinationAccountId,
                    prefillAccountId = prefillAccountId,
                    prefillBlockers = prefillBlockers,
                )
            draftState.selectedCategoryId = selection.categoryId
            draftState.sourceAccountId = selection.sourceAccountId
            draftState.destinationAccountId = if (next == DarkEntryKind.TRANSFER) selection.destinationAccountId else null
            message.value = darkQuickEntrySelectionNotice(options, next, selection, prefillAccountId)
        }
    }
