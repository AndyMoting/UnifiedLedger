package com.unifiedledger.ui.shell

import com.unifiedledger.domain.TransactionKind

/** Refund action is offered only for a non-voided ordinary expense and a wired refund entry. */
internal fun darkDetailRefundActionVisible(
    detail: DarkTransactionDetailData,
    entryRefundAvailable: Boolean,
): Boolean = entryRefundAvailable && !detail.isVoided && detail.kind == TransactionKind.EXPENSE

/** Annotation edit action is offered only when the annotation write surface is wired. */
internal fun darkDetailAnnotationActionVisible(
    detail: DarkTransactionDetailData,
    annotationAvailable: Boolean,
): Boolean = annotationAvailable && !detail.isVoided

/** Route-replacement action is offered only after the detail's own preview answered Available. */
internal fun darkDetailRouteReplacementActionVisible(
    detail: DarkTransactionDetailData,
    routeReplacementPreviewAvailable: Boolean,
): Boolean = routeReplacementPreviewAvailable && !detail.isVoided

/** Shared mutual-exclusion gate for detail quick actions while an edit/void is active or unresolved. */
internal fun darkDetailActionsEnabled(
    anySubmitting: Boolean,
    voidUnresolved: Boolean,
    editUnresolved: Boolean,
    anyRechecking: Boolean = false,
): Boolean = !anySubmitting && !voidUnresolved && !editUnresolved && !anyRechecking

/** Shared dismiss order for the top-bar Back button and Android system Back on a detail record. */
internal enum class DarkDetailDismissStep {
    IGNORE_SUBMITTING,
    CANCEL_INLINE_EDIT,
    CLOSE_CATEGORY_PICKER,
    DISMISS,
}

internal fun darkDetailDismissStep(
    anySubmitting: Boolean,
    inlineEditing: Boolean,
    categoryPickerOpen: Boolean,
): DarkDetailDismissStep =
    when {
        anySubmitting -> DarkDetailDismissStep.IGNORE_SUBMITTING
        inlineEditing -> DarkDetailDismissStep.CANCEL_INLINE_EDIT
        categoryPickerOpen -> DarkDetailDismissStep.CLOSE_CATEGORY_PICKER
        else -> DarkDetailDismissStep.DISMISS
    }

/** Detail content stays ready while a reload keeps the previous snapshot rendered. */
internal fun darkDetailContentReady(detail: DarkTransactionDetailData?): Boolean = detail != null

/** Maps one inline-edit field to its compact surface; amount/note edit in place, others open pickers. */
internal fun darkDetailInlineRoute(field: DarkInlineField): DarkInlineEditRoute =
    when (field) {
        DarkInlineField.AMOUNT,
        DarkInlineField.NOTE,
        -> DarkInlineEditRoute.INLINE_EDITOR
        DarkInlineField.MERCHANT -> DarkInlineEditRoute.MERCHANT_PICKER
        DarkInlineField.CATEGORY -> DarkInlineEditRoute.CATEGORY_PICKER
    }

/** Amount and note inline drafts are blocked by submission, unknown outcome and pending recovery. */
internal fun darkDetailInlineEditingAllowed(
    detail: DarkTransactionDetailData?,
    submitting: Boolean,
    unknownOutcome: Boolean,
    pendingRecovery: Boolean,
): Boolean =
    detail != null &&
        !detail.isVoided &&
        detail.canEdit &&
        detail.editOrigin != null &&
        !submitting &&
        !unknownOutcome &&
        !pendingRecovery

/**
 * Per-field inline-edit gate: amount/note/category belong to the correction flow and need an edit
 * origin; merchant belongs to the annotation flow and needs the annotation surface to be wired.
 */
internal fun darkDetailInlineFieldEditable(
    field: DarkInlineField,
    detail: DarkTransactionDetailData?,
    actionsEnabled: Boolean,
    annotationAvailable: Boolean,
    pendingRecovery: Boolean,
): Boolean {
    if (detail == null || !actionsEnabled || pendingRecovery || detail.isVoided) return false
    return when (darkDetailInlineRoute(field)) {
        DarkInlineEditRoute.INLINE_EDITOR ->
            detail.canEdit && detail.editOrigin != null
        DarkInlineEditRoute.CATEGORY_PICKER ->
            detail.canEdit && detail.editOrigin != null && detail.editCategoryOptions.isNotEmpty()
        DarkInlineEditRoute.MERCHANT_PICKER -> annotationAvailable
    }
}

/** Guard for swipe-to-change-category: opens the category picker once the loaded detail is editable. */
internal fun darkDetailOpenCategoryPickerOnLoad(
    openCategoryPickerOnLoad: Boolean,
    detail: DarkTransactionDetailData?,
    actionsEnabled: Boolean,
    pendingRecovery: Boolean,
    isNestedRecord: Boolean = false,
): Boolean =
    openCategoryPickerOnLoad &&
        !isNestedRecord &&
        detail != null &&
        !detail.isVoided &&
        detail.canEdit &&
        detail.editOrigin != null &&
        detail.editCategoryOptions.isNotEmpty() &&
        actionsEnabled &&
        !pendingRecovery

/**
 * One-shot gate for the swipe-to-category picker: the root record consumes it at most once, so an
 * internal related-record switch (nested push and back) can never re-open the picker on reload.
 */
internal class DarkDetailCategoryPickerOnLoadGate {
    private var consumed: Boolean = false

    val isConsumed: Boolean get() = consumed

    fun consumeIfAllowed(allowed: Boolean): Boolean {
        if (consumed || !allowed) return false
        consumed = true
        return true
    }
}
