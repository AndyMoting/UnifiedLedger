package com.unifiedledger.ui.shell

internal data class DarkShellBusyState(
    val quickEntryHasUnsavedInput: Boolean = false,
    val quickEntryBusy: Boolean = false,
    val quickEntryUnknownCommit: Boolean = false,
    val importInProgress: Boolean = false,
    val importUnsavedDrafts: Boolean = false,
    val importUnknownPending: Boolean = false,
    val exportRunning: Boolean = false,
    val backupExportRunning: Boolean = false,
    val restorePreflightRunning: Boolean = false,
    val restoreConfirmRunning: Boolean = false,
    val categoryManagementBusy: Boolean = false,
    val templateDownloadRunning: Boolean = false,
    val annotationEditingBusy: Boolean = false,
    val routeReplacementBusy: Boolean = false,
    val routeReplacementUnresolved: Boolean = false,
    val importSessionBusy: Boolean = false,
    val importSessionUnknownPending: Boolean = false,
    val tagMerchantBusy: Boolean = false,
    val budgetSubmitting: Boolean = false,
    val reconciliationBusy: Boolean = false,
    val reconciliationUnresolved: Boolean = false,
) {
    val isBusy: Boolean
        get() =
            quickEntryHasUnsavedInput ||
                quickEntryBusy ||
                quickEntryUnknownCommit ||
                importInProgress ||
                importUnsavedDrafts ||
                importUnknownPending ||
                exportRunning ||
                backupExportRunning ||
                restorePreflightRunning ||
                restoreConfirmRunning ||
                categoryManagementBusy ||
                templateDownloadRunning ||
                annotationEditingBusy ||
                routeReplacementBusy ||
                routeReplacementUnresolved ||
                importSessionBusy ||
                importSessionUnknownPending ||
                tagMerchantBusy ||
                budgetSubmitting ||
                reconciliationBusy ||
                reconciliationUnresolved

    val anyBusy: Boolean
        get() = isBusy

    val blocksExternalNavigation: Boolean
        get() = isBusy

    val blocksRestore: Boolean
        get() = isBusy

    val blocksDock: Boolean
        get() = isBusy

    val blocksMineEntry: Boolean
        get() = isBusy

    val blocksAndroidBack: Boolean
        get() = isBusy
}
