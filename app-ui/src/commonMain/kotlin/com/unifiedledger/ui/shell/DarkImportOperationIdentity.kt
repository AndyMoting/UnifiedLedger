package com.unifiedledger.ui.shell

import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.LedgerLeaseScope

internal fun darkImportSessionManagementAvailable(leaseScope: LedgerLeaseScope): Boolean {
    val surfaces = leaseScope.surfaces
    return surfaces.importSessionManagement && surfaces.importSessionUndo
}

internal fun darkImportRouteReplacementAvailable(leaseScope: LedgerLeaseScope): Boolean {
    val surfaces = leaseScope.surfaces
    return surfaces.routeReplacement && surfaces.manualRefundCandidateRead
}

internal fun darkImportLedgerId(leaseScope: LedgerLeaseScope): LedgerId? =
    try {
        leaseScope.ledgerId
    } catch (_: Exception) {
        null
    }

internal fun darkImportCurrentTimeText(leaseScope: LedgerLeaseScope): String? =
    try {
        leaseScope.ledgerClock.now().toString()
    } catch (_: Exception) {
        null
    }

internal fun darkImportNextImportSessionUndoRequestId(leaseScope: LedgerLeaseScope): String? = leaseScope.importSessionUndoRequestIdSource?.invoke()

internal fun darkImportNextRouteReplacementRequestId(leaseScope: LedgerLeaseScope): String? = leaseScope.importRouteReplacementRequestId()
