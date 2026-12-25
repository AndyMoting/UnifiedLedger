package com.unifiedledger.ui.shell

import com.unifiedledger.ui.ExternalNavigationRequest

/** Clears every shell busy flag owned by the remaining feature overlays. */
internal fun darkShellResetRemaining6Busy(current: DarkShellBusyState): DarkShellBusyState =
    current.copy(
        quickEntryBusy = false,
        quickEntryUnknownCommit = false,
        annotationEditingBusy = false,
        routeReplacementBusy = false,
        routeReplacementUnresolved = false,
        importSessionBusy = false,
        importSessionUnknownPending = false,
        tagMerchantBusy = false,
        budgetSubmitting = false,
        reconciliationBusy = false,
        reconciliationUnresolved = false,
    )

/** Unified dismissal predicate for the quick-entry surface and its Android Back guard. */
internal fun darkQuickEntryDismissBlocked(
    busy: DarkShellBusyState,
    frozenSnapshotPresent: Boolean = false,
): Boolean = busy.quickEntryBusy || busy.quickEntryUnknownCommit || frozenSnapshotPresent

/** True while a frozen route-replacement operation is still unresolved and can be rechecked. */
internal fun darkRouteReplacementUnresolved(
    controllerUnresolved: Boolean,
    storeHasFrozenOperation: Boolean,
): Boolean = controllerUnresolved || storeHasFrozenOperation

/** Keeps the shell route-replacement busy/unresolved flags in sync with controller + hoisted store. */
internal fun darkSyncRouteReplacementBusy(
    current: DarkShellBusyState,
    controllerBusy: Boolean,
    controllerUnresolved: Boolean,
    storeHasFrozenOperation: Boolean,
): DarkShellBusyState =
    current.copy(
        routeReplacementBusy = controllerBusy,
        routeReplacementUnresolved = darkRouteReplacementUnresolved(controllerUnresolved, storeHasFrozenOperation),
    )

internal fun darkShellShouldDeferExternalNavigation(
    request: ExternalNavigationRequest,
    busy: DarkShellBusyState,
    editorReadinessPending: Boolean = false,
    mineReadinessPending: Boolean = false,
    restoreTerminalActive: Boolean = false,
    detailSubmitting: Boolean = false,
    recycleSubmitting: Boolean = false,
): Boolean =
    restoreTerminalActive ||
        busy.isBusy ||
        editorReadinessPending ||
        mineReadinessPending ||
        detailSubmitting ||
        recycleSubmitting

internal fun darkShellShouldDrainDeferredNavigation(
    busy: DarkShellBusyState,
    pendingRequest: ExternalNavigationRequest?,
    editorReadinessPending: Boolean = false,
    mineReadinessPending: Boolean = false,
    restoreTerminalActive: Boolean = false,
    detailSubmitting: Boolean = false,
    recycleSubmitting: Boolean = false,
): Boolean =
    !restoreTerminalActive &&
        pendingRequest != null &&
        !busy.isBusy &&
        !editorReadinessPending &&
        !mineReadinessPending &&
        !detailSubmitting &&
        !recycleSubmitting

internal fun darkShellBusyStateFromActivity(
    current: DarkShellBusyState,
    activity: DarkImportActivityState,
): DarkShellBusyState =
    current.copy(
        importInProgress = activity.inProgress,
        importUnsavedDrafts = activity.hasUnsavedDrafts,
        importUnknownPending = activity.hasUnknownRequests,
        backupExportRunning = activity.backupExportRunning,
        restorePreflightRunning = activity.restorePreflightRunning,
        restoreConfirmRunning = activity.restoreConfirmRunning,
        categoryManagementBusy = activity.categoryManagementBusy,
        templateDownloadRunning = activity.templateDownloadRunning,
        importSessionBusy = activity.importSessionBusy,
        importSessionUnknownPending = activity.importSessionUnknownPending,
        tagMerchantBusy = activity.tagMerchantBusy,
    )

internal fun darkResetMineBusy(current: DarkShellBusyState): DarkShellBusyState =
    current.copy(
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
        tagMerchantBusy = false,
    )

internal fun darkResetQuickEntryBusy(current: DarkShellBusyState): DarkShellBusyState =
    current.copy(
        quickEntryHasUnsavedInput = false,
        quickEntryBusy = false,
        quickEntryUnknownCommit = false,
    )

internal fun darkApplyQuickEntryActivity(
    current: DarkShellBusyState,
    activity: DarkQuickEntryActivityState,
): DarkShellBusyState =
    current.copy(
        quickEntryHasUnsavedInput = activity.hasUnsavedInput,
        quickEntryBusy = activity.busy || activity.hasUnknownCommit,
        quickEntryUnknownCommit = activity.hasUnknownCommit,
    )
