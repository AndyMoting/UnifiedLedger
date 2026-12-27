package com.unifiedledger.ui.shell

import com.unifiedledger.application.ManualRefundCandidate
import com.unifiedledger.domain.AccountId
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.maskAmountText

data class DarkQuickEntryActivityState(
    val hasUnsavedInput: Boolean = false,
    val busy: Boolean = false,
    val hasUnknownCommit: Boolean = false,
)

/** Resolves the sheet's initial entry kind; both parameter names stay source-compatible. */
internal fun darkQuickEntryInitialKind(
    initialType: DarkEntryKind = DarkEntryKind.EXPENSE,
    initialKind: DarkEntryKind = initialType,
): DarkEntryKind = initialKind

/** Whether the form has any unsaved input, including manual type/category/account changes. */
internal fun darkQuickEntryHasUnsavedInput(
    expression: String = "",
    note: String = "",
    kindEdited: Boolean = false,
    categoryEdited: Boolean = false,
    accountEdited: Boolean = false,
    interest: String = "",
    counterpartyEdited: Boolean = false,
    associationEdited: Boolean = false,
    pendingCounterpartyName: String = "",
): Boolean =
    expression.isNotBlank() ||
        note.isNotBlank() ||
        interest.isNotBlank() ||
        kindEdited ||
        categoryEdited ||
        accountEdited ||
        counterpartyEdited ||
        associationEdited ||
        pendingCounterpartyName.isNotBlank()

internal fun darkQuickEntryAvailableKinds(options: DarkEntryOptions): List<DarkEntryKind> =
    buildList {
        add(DarkEntryKind.EXPENSE)
        add(DarkEntryKind.INCOME)
        add(DarkEntryKind.TRANSFER)
        if (options.lendingAvailable) {
            add(DarkEntryKind.LEND)
            add(DarkEntryKind.COLLECT)
        }
        if (options.refundAvailable) add(DarkEntryKind.REFUND)
    }

internal fun darkQuickEntryLendingAccounts(options: DarkEntryOptions): List<DarkEntryAccountOption> = if (options.lendingAccounts.isNotEmpty()) options.lendingAccounts else options.accounts

internal fun darkQuickEntryRefundAccounts(options: DarkEntryOptions): List<DarkEntryAccountOption> = if (options.accounts.isNotEmpty()) options.accounts else options.lendingAccounts

internal fun darkQuickEntryAccounts(
    options: DarkEntryOptions,
    kind: DarkEntryKind,
): List<DarkEntryAccountOption> =
    when (kind) {
        DarkEntryKind.LEND, DarkEntryKind.COLLECT -> darkQuickEntryLendingAccounts(options)
        DarkEntryKind.REFUND -> darkQuickEntryRefundAccounts(options)
        else -> options.accounts
    }

/** Returns the initial prefilled source account only when it is selectable for the entry kind. */
internal fun darkQuickEntryInitialSourceAccountId(
    options: DarkEntryOptions,
    kind: DarkEntryKind,
    prefillAccountId: AccountId?,
): String? {
    val candidate = prefillAccountId?.value ?: return null
    return candidate.takeIf { id -> darkQuickEntryAccounts(options, kind).any { it.accountId.value == id } }
}

internal data class DarkQuickEntrySelection(
    val categoryId: String?,
    val sourceAccountId: String?,
    val destinationAccountId: String?,
)

internal data class DarkQuickEntryTypeScopedFields(
    val selectedCounterpartyId: String? = null,
    val selectedOriginalTransactionId: String? = null,
    val destinationAccountId: String? = null,
    val selectedInterestCategoryId: String? = null,
    val interestText: String = "",
)

/**
 * Applies the type-switch clearing matrix: transfer destination account, lending counterparty,
 * refund source transaction and collect interest fields are type-specific and are cleared when
 * the user switches away (and never restored by switching back). Category/account revalidation
 * and notes/amounts stay on their existing cross-type rules.
 */
internal fun darkQuickEntryClearTypeScopedFields(
    previousKind: DarkEntryKind,
    nextKind: DarkEntryKind,
    selectedCounterpartyId: String?,
    selectedOriginalTransactionId: String?,
    destinationAccountId: String?,
    selectedInterestCategoryId: String?,
    interestText: String,
): DarkQuickEntryTypeScopedFields {
    if (previousKind == nextKind) {
        return DarkQuickEntryTypeScopedFields(
            selectedCounterpartyId = selectedCounterpartyId,
            selectedOriginalTransactionId = selectedOriginalTransactionId,
            destinationAccountId = destinationAccountId,
            selectedInterestCategoryId = selectedInterestCategoryId,
            interestText = interestText,
        )
    }
    val leftLending =
        previousKind == DarkEntryKind.LEND || previousKind == DarkEntryKind.COLLECT
    val touchesCollect = previousKind == DarkEntryKind.COLLECT || nextKind == DarkEntryKind.COLLECT
    return DarkQuickEntryTypeScopedFields(
        selectedCounterpartyId = if (leftLending) null else selectedCounterpartyId,
        selectedOriginalTransactionId =
            if (previousKind == DarkEntryKind.REFUND && nextKind != DarkEntryKind.REFUND) {
                null
            } else {
                selectedOriginalTransactionId
            },
        destinationAccountId =
            if (previousKind == DarkEntryKind.TRANSFER && nextKind != DarkEntryKind.TRANSFER) {
                null
            } else {
                destinationAccountId
            },
        selectedInterestCategoryId = if (touchesCollect) null else selectedInterestCategoryId,
        interestText = if (touchesCollect) "" else interestText,
    )
}

internal fun darkRefundRemainingCaption(
    candidate: ManualRefundCandidate?,
    masked: Boolean,
): String =
    candidate?.let {
        val raw = "剩余可退 ¥${formatMinorUnits(it.remaining.minorUnits, it.remaining.currency.precision)}"
        if (masked) maskAmountText(raw) else raw
    } ?: "请选择原支出"

/** Re-validates the selected category and accounts against the options for the current kind. */
internal fun darkQuickEntryRevalidateSelection(
    options: DarkEntryOptions,
    kind: DarkEntryKind,
    selectedCategoryId: String?,
    sourceAccountId: String?,
    destinationAccountId: String?,
): DarkQuickEntrySelection {
    val accounts = darkQuickEntryAccounts(options, kind)
    val source =
        sourceAccountId?.takeIf { id -> accounts.any { it.accountId.value == id } }
            ?: accounts.firstOrNull()?.accountId?.value
    val destinationFallback =
        accounts.firstOrNull { it.accountId.value != source }?.accountId?.value
            ?: accounts.firstOrNull()?.accountId?.value
    val destination =
        destinationAccountId?.takeIf { id -> accounts.any { it.accountId.value == id } }
            ?: destinationFallback
    val categories = darkQuickEntryActiveCategories(options, kind)
    val category =
        selectedCategoryId?.takeIf { id -> categories.any { it.categoryId.value == id } }
            ?: categories.firstOrNull()?.categoryId?.value
    return DarkQuickEntrySelection(
        categoryId = category,
        sourceAccountId = source,
        destinationAccountId = destination,
    )
}
