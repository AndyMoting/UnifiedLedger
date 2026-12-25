package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.domain.TransactionKind

/*
 * Wiring glue for Features #3 / #4 / #6 that must stay out of the already-large DarkLedgerShell
 * body: the transient overlay/prefill holder and the pure detail-action visibility decisions.
 */

/** Shell-scoped state that resets whenever `ledgerGenerationKey` increments. */
internal class DarkShellRemaining6State {
    var annotationEditTransactionId by mutableStateOf<String?>(null)
    var routeReplacementTransactionId by mutableStateOf<String?>(null)
    var showLendingPositions by mutableStateOf(false)
    var quickEntryPrefillOriginalTransactionId by mutableStateOf<String?>(null)
    var quickEntryPrefillCounterpartyId by mutableStateOf<String?>(null)

    fun clearTransientOverlays() {
        annotationEditTransactionId = null
        routeReplacementTransactionId = null
        showLendingPositions = false
    }

    fun clearQuickEntryPrefill() {
        quickEntryPrefillOriginalTransactionId = null
        quickEntryPrefillCounterpartyId = null
    }

    fun prepareQuickEntry(
        originalTransactionId: String?,
        counterpartyId: String?,
    ) {
        clearTransientOverlays()
        quickEntryPrefillOriginalTransactionId = originalTransactionId
        quickEntryPrefillCounterpartyId = counterpartyId
    }
}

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

/** Clears every shell busy flag owned by the remaining feature overlays. */
internal fun darkShellResetRemaining6Busy(current: DarkShellBusyState): DarkShellBusyState =
    current.copy(
        annotationEditingBusy = false,
        routeReplacementBusy = false,
        routeReplacementUnresolved = false,
        importSessionBusy = false,
        importSessionUnknownPending = false,
    )
