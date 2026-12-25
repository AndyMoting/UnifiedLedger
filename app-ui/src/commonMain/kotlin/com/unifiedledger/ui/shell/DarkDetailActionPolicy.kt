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
): Boolean = !anySubmitting && !voidUnresolved && !editUnresolved
