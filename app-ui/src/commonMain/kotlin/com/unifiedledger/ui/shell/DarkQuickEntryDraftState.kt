package com.unifiedledger.ui.shell

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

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
}
