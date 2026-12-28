package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import kotlinx.coroutines.CoroutineScope

internal fun darkQuickEntryActivityState(
    controller: DarkEntryController,
    creatingCounterparty: Boolean,
    expression: String = "",
    note: String = "",
    kindEdited: Boolean = false,
    categoryEdited: Boolean = false,
    accountEdited: Boolean = false,
    interestText: String = "",
    counterpartyEdited: Boolean = false,
    associationEdited: Boolean = false,
    pendingCounterpartyName: String = "",
    originalAmountEdited: Boolean = false,
): DarkQuickEntryActivityState =
    DarkQuickEntryActivityState(
        hasUnsavedInput =
            darkQuickEntryHasUnsavedInput(
                expression = expression,
                note = note,
                kindEdited = kindEdited,
                categoryEdited = categoryEdited,
                accountEdited = accountEdited,
                interest = interestText,
                counterpartyEdited = counterpartyEdited,
                associationEdited = associationEdited,
                pendingCounterpartyName = pendingCounterpartyName,
                originalAmountEdited = originalAmountEdited,
            ),
        busy = controller.isBusy || creatingCounterparty,
        hasUnknownCommit = controller.hasUnknownCommit,
    )

@Composable
internal fun DarkQuickEntrySelectionEffect(
    options: DarkEntryOptions,
    kind: DarkEntryKind,
    draftState: DarkQuickEntryDraftState,
    refundState: DarkRefundCandidateState,
    controller: DarkEntryController,
    scope: CoroutineScope,
    message: MutableState<String?>? = null,
    prefillBlockers: DarkQuickEntryPrefillBlockers = DarkQuickEntryPrefillBlockers(),
) {
    LaunchedEffect(options, kind, prefillBlockers) {
        val selection =
            darkQuickEntryRevalidateSelection(
                options = options,
                kind = kind,
                selectedCategoryId = draftState.selectedCategoryId,
                sourceAccountId = draftState.sourceAccountId,
                destinationAccountId = draftState.destinationAccountId,
                prefillAccountId = controller.prefillAccountId,
                prefillBlockers = prefillBlockers,
            )
        if (draftState.sourceAccountId != selection.sourceAccountId) draftState.sourceAccountId = selection.sourceAccountId
        if (kind == DarkEntryKind.TRANSFER) {
            if (draftState.destinationAccountId != selection.destinationAccountId) {
                draftState.destinationAccountId = selection.destinationAccountId
            }
        } else if (draftState.destinationAccountId != null) {
            draftState.destinationAccountId = null
        }
        if (draftState.selectedCategoryId != selection.categoryId) draftState.selectedCategoryId = selection.categoryId
        if (message != null && message.value == null) {
            val notice =
                darkQuickEntrySelectionNotice(
                    options = options,
                    kind = kind,
                    selection = selection,
                    prefillAccountId = controller.prefillAccountId,
                )
            if (notice != null) message.value = notice
        }
        if (kind == DarkEntryKind.COLLECT) {
            val nextInterest =
                draftState.selectedInterestCategoryId?.takeIf { id -> options.interestCategories.any { it.categoryId.value == id } }
                    ?: options.interestCategories
                        .firstOrNull()
                        ?.categoryId
                        ?.value
            if (draftState.selectedInterestCategoryId != nextInterest) {
                draftState.selectedInterestCategoryId = nextInterest
            }
        }
        if (kind == DarkEntryKind.REFUND && options.refundAvailable && !refundState.loaded && !refundState.loading) {
            refundState.loadPage(pageOffset = 0, append = false, controller = controller, scope = scope)
        }
    }
}
