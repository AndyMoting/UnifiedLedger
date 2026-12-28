package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Shell-scoped state that resets whenever `ledgerGenerationKey` increments. */
internal class DarkShellRemaining6State {
    var annotationEditTransactionId by mutableStateOf<String?>(null)
    var routeReplacementTransactionId by mutableStateOf<String?>(null)
    var routeReplacementActive by mutableStateOf(false)
    var showLendingPositions by mutableStateOf(false)
    var quickEntryPrefillOriginalTransactionId by mutableStateOf<String?>(null)
    var quickEntryPrefillCounterpartyId by mutableStateOf<String?>(null)
    var quickEntryPrefillAccountId by mutableStateOf<String?>(null)
    var quickEntryPrefill by mutableStateOf<DarkQuickEntryPrefill?>(null)

    fun openRouteReplacement(transactionId: String?) {
        routeReplacementTransactionId = transactionId
        routeReplacementActive = true
    }

    fun closeRouteReplacement() {
        routeReplacementTransactionId = null
        routeReplacementActive = false
    }

    fun clearTransientOverlays() {
        annotationEditTransactionId = null
        closeRouteReplacement()
        showLendingPositions = false
    }

    fun clearQuickEntryPrefill() {
        quickEntryPrefillOriginalTransactionId = null
        quickEntryPrefillCounterpartyId = null
        quickEntryPrefillAccountId = null
        quickEntryPrefill = null
    }

    fun prepareQuickEntry(
        originalTransactionId: String?,
        counterpartyId: String?,
        accountId: String? = null,
    ) {
        clearTransientOverlays()
        quickEntryPrefillOriginalTransactionId = originalTransactionId
        quickEntryPrefillCounterpartyId = counterpartyId
        quickEntryPrefillAccountId = accountId
        quickEntryPrefill = null
    }

    fun prepareQuickEntryPrefill(prefill: DarkQuickEntryPrefill) {
        clearTransientOverlays()
        quickEntryPrefillOriginalTransactionId = null
        quickEntryPrefillCounterpartyId = null
        quickEntryPrefillAccountId = null
        quickEntryPrefill = prefill
    }
}
