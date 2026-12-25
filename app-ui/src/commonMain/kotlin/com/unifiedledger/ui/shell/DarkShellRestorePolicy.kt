package com.unifiedledger.ui.shell

/** Shared restore guard classification derived from the one authoritative shell busy state. */
internal enum class DarkShellRestoreBlockKind {
    BUSY,
    UNKNOWN,
    DRAFT,
}

internal fun darkShellRestoreBlockKind(busy: DarkShellBusyState): DarkShellRestoreBlockKind? =
    when {
        busy.quickEntryUnknownCommit ||
            busy.importUnknownPending ||
            busy.routeReplacementUnresolved ||
            busy.importSessionUnknownPending ||
            busy.reconciliationUnresolved -> DarkShellRestoreBlockKind.UNKNOWN
        busy.quickEntryHasUnsavedInput || busy.importUnsavedDrafts -> DarkShellRestoreBlockKind.DRAFT
        busy.quickEntryBusy ||
            busy.importInProgress ||
            busy.exportRunning ||
            busy.backupExportRunning ||
            busy.restorePreflightRunning ||
            busy.restoreConfirmRunning ||
            busy.categoryManagementBusy ||
            busy.templateDownloadRunning ||
            busy.annotationEditingBusy ||
            busy.routeReplacementBusy ||
            busy.importSessionBusy ||
            busy.tagMerchantBusy ||
            busy.budgetSubmitting ||
            busy.reconciliationBusy -> DarkShellRestoreBlockKind.BUSY
        else -> null
    }

/** N-01: the host terminal state wins over saved state so it survives process-scoped recreation. */
internal fun darkShellRestoreTerminal(
    hostTerminal: DarkRestoreTerminalState?,
    savedEncoded: String?,
): DarkRestoreTerminalState? = hostTerminal ?: darkDecodeRestoreTerminalState(savedEncoded)

/** N-04: production state transition after a committed restore switches ledger generation. */
internal data class DarkShellRestoreCommitTransition(
    val dataVersion: Int,
    val ledgerGenerationKey: Int,
    val shellBusyState: DarkShellBusyState,
    val hoistedUnknownRequestsEncoded: String = "",
    val hoistedUnknownRouteRequestsEncoded: String = "",
    val hoistedBatchUnknownItemEncoded: String = "",
    val hoistedBatchConfirmedAt: String = "",
)

internal fun darkShellRestoreCommitTransition(
    dataVersion: Int,
    ledgerGenerationKey: Int,
    shellBusyState: DarkShellBusyState,
): DarkShellRestoreCommitTransition =
    DarkShellRestoreCommitTransition(
        dataVersion = dataVersion + 1,
        ledgerGenerationKey = ledgerGenerationKey + 1,
        shellBusyState =
            shellBusyState.copy(
                importInProgress = false,
                importUnsavedDrafts = false,
                importUnknownPending = false,
                backupExportRunning = false,
                restorePreflightRunning = false,
                restoreConfirmRunning = false,
                categoryManagementBusy = false,
                templateDownloadRunning = false,
                importSessionBusy = false,
                importSessionUnknownPending = false,
                annotationEditingBusy = false,
                routeReplacementBusy = false,
                routeReplacementUnresolved = false,
                quickEntryUnknownCommit = false,
                tagMerchantBusy = false,
                budgetSubmitting = false,
                reconciliationBusy = false,
                reconciliationUnresolved = false,
            ),
    )

/** Bumps the shared shell data version after a budget write so Ledger and Insights both reload. */
internal fun darkShellBumpedDataVersion(dataVersion: Int): Int = dataVersion + 1
