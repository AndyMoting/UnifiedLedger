package com.unifiedledger.ui.shell

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.domain.OriginalAmountSource

/**
 * Saveable draft fields and edited flags for the quick-entry form. Constructed by
 * [DarkQuickEntryContent] from the `rememberSaveable` delegates declared directly in that
 * composable, preserving the original composition positions.
 */
internal class DarkQuickEntryDraftState(
    private val kindState: MutableState<DarkEntryKind>,
    private val expressionState: MutableState<String>,
    private val noteState: MutableState<String>,
    private val selectedCategoryIdState: MutableState<String?>,
    private val sourceAccountIdState: MutableState<String?>,
    private val destinationAccountIdState: MutableState<String?>,
    private val selectedOriginalTransactionIdState: MutableState<String?>,
    private val selectedCounterpartyIdState: MutableState<String?>,
    private val selectedInterestCategoryIdState: MutableState<String?>,
    private val interestTextState: MutableState<String>,
    private val selectedTagIdsState: MutableState<Set<String>>,
    private val selectedMerchantIdState: MutableState<String?>,
    private val associationExpandedState: MutableState<Boolean>,
    private val counterpartyExpandedState: MutableState<Boolean>,
    private val newCounterpartyNameState: MutableState<String>,
    private val refundPickerExpandedState: MutableState<Boolean>,
    private val kindEditedState: MutableState<Boolean>,
    private val categoryEditedState: MutableState<Boolean>,
    private val accountEditedState: MutableState<Boolean>,
    private val counterpartyEditedState: MutableState<Boolean>,
    private val associationEditedState: MutableState<Boolean>,
    private val originalAmountTextState: MutableState<String> = mutableStateOf(""),
    private val originalCurrencyCodeState: MutableState<String> =
        mutableStateOf(DARK_ORIGINAL_AMOUNT_DEFAULT_CURRENCY),
    private val originalCurrencyPrecisionTextState: MutableState<String> =
        mutableStateOf(DARK_ORIGINAL_AMOUNT_DEFAULT_PRECISION),
    private val settlementAmountTextState: MutableState<String> = mutableStateOf(""),
    private val settlementCurrencyCodeState: MutableState<String> =
        mutableStateOf(DARK_ORIGINAL_AMOUNT_DEFAULT_SETTLEMENT_CURRENCY),
    private val settlementCurrencyPrecisionTextState: MutableState<String> =
        mutableStateOf(DARK_ORIGINAL_AMOUNT_DEFAULT_PRECISION),
    private val channelTextState: MutableState<String> = mutableStateOf(""),
    private val quotedRateTextState: MutableState<String> = mutableStateOf(""),
    private val quotedRateDirectionTextState: MutableState<String> = mutableStateOf(""),
    private val originalSourceState: MutableState<OriginalAmountSource> = mutableStateOf(OriginalAmountSource.USER_ENTERED),
    private val originalNoteTextState: MutableState<String> = mutableStateOf(""),
    private val referenceIdTextState: MutableState<String> = mutableStateOf(""),
    private val originalAmountExpandedState: MutableState<Boolean> = mutableStateOf(false),
    private val originalAmountEditedState: MutableState<Boolean> = mutableStateOf(false),
) {
    var kind: DarkEntryKind by kindState
    var expression: String by expressionState
    var note: String by noteState
    var selectedCategoryId: String? by selectedCategoryIdState
    var sourceAccountId: String? by sourceAccountIdState
    var destinationAccountId: String? by destinationAccountIdState
    var selectedOriginalTransactionId: String? by selectedOriginalTransactionIdState
    var selectedCounterpartyId: String? by selectedCounterpartyIdState
    var selectedInterestCategoryId: String? by selectedInterestCategoryIdState
    var interestText: String by interestTextState
    var selectedTagIds: Set<String> by selectedTagIdsState
    var selectedMerchantId: String? by selectedMerchantIdState
    var associationExpanded: Boolean by associationExpandedState
    var counterpartyExpanded: Boolean by counterpartyExpandedState
    var newCounterpartyName: String by newCounterpartyNameState
    var refundPickerExpanded: Boolean by refundPickerExpandedState
    var kindEdited: Boolean by kindEditedState
    var categoryEdited: Boolean by categoryEditedState
    var accountEdited: Boolean by accountEditedState
    var counterpartyEdited: Boolean by counterpartyEditedState
    var associationEdited: Boolean by associationEditedState
    var originalAmountText: String by originalAmountTextState
    var originalCurrencyCode: String by originalCurrencyCodeState
    var originalCurrencyPrecisionText: String by originalCurrencyPrecisionTextState
    var settlementAmountText: String by settlementAmountTextState
    var settlementCurrencyCode: String by settlementCurrencyCodeState
    var settlementCurrencyPrecisionText: String by settlementCurrencyPrecisionTextState
    var channelText: String by channelTextState
    var quotedRateText: String by quotedRateTextState
    var quotedRateDirectionText: String by quotedRateDirectionTextState
    var originalSource: OriginalAmountSource by originalSourceState
    var originalNoteText: String by originalNoteTextState
    var referenceIdText: String by referenceIdTextState
    var originalAmountExpanded: Boolean by originalAmountExpandedState
    var originalAmountEdited: Boolean by originalAmountEditedState
}
