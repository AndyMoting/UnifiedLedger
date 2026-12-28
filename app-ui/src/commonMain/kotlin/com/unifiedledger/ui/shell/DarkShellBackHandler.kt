package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import com.unifiedledger.domain.TransactionId

@Composable
internal fun DarkShellOverlayBackHandler(
    showEntrySheet: Boolean,
    selectedDetailTransactionId: TransactionId?,
    selectedAccount: DarkAssetAccountItem?,
    showSearch: Boolean,
    showRecycleBin: Boolean,
    annotationEditTransactionId: TransactionId?,
    routeReplacementActive: Boolean,
    showLendingPositions: Boolean,
    showMine: Boolean,
    selectedTab: DarkShellTab,
    accountBackHandler: (() -> Boolean)?,
    insightsBackHandler: (() -> Boolean)?,
    detailNestedBackHandler: (() -> Boolean)? = null,
    ledgerBackHandler: (() -> Boolean)? = null,
    calendarBackHandler: (() -> Boolean)? = null,
    shellBusyState: DarkShellBusyState,
    routeReplacementDismissBlocked: Boolean,
    detailSubmitting: Boolean,
    recycleSubmitting: Boolean,
    backHandler: @Composable (enabled: Boolean, onBack: () -> Unit) -> Unit,
    onDismissEntrySheet: () -> Unit,
    onDismissRouteReplacement: () -> Unit,
    onDismissAnnotationEdit: () -> Unit,
    onDismissDetail: () -> Unit,
    onDismissAccount: () -> Unit,
    onDismissLendingPositions: () -> Unit,
    onDismissSearch: () -> Unit,
    onDismissRecycleBin: () -> Unit,
    onFallbackInsightsBack: () -> Unit,
): DarkShellOverlay? {
    val recycleBinVisible = showRecycleBin && darkShellOverlayVisible(DarkShellOverlay.RECYCLE_BIN, showMine)
    val searchVisible = showSearch && darkShellOverlayVisible(DarkShellOverlay.SEARCH, showMine)
    val lendingVisible = showLendingPositions && darkShellOverlayVisible(DarkShellOverlay.LENDING_POSITIONS, showMine)
    val accountVisible = selectedAccount != null && darkShellOverlayVisible(DarkShellOverlay.ACCOUNT, showMine)
    val topOverlay =
        darkShellTopOverlay(
            showEntrySheet = showEntrySheet,
            hasSelectedDetail = selectedDetailTransactionId != null,
            hasSelectedAccount = accountVisible,
            showSearch = searchVisible,
            showRecycleBin = recycleBinVisible,
            showAnnotationEdit = annotationEditTransactionId != null,
            showRouteReplacement = routeReplacementActive,
            showLendingPositions = lendingVisible,
        )
    val action =
        darkShellAndroidBackAction(
            topOverlay = topOverlay,
            showMine = showMine,
            selectedTab = selectedTab,
            accountNestedBackHandler = accountBackHandler,
            insightsNestedBackHandler = insightsBackHandler,
            detailNestedBackHandler = detailNestedBackHandler,
            ledgerNestedBackHandler = ledgerBackHandler,
            calendarNestedBackHandler = calendarBackHandler,
        )
    backHandler(action != DarkShellAndroidBackAction.Unhandled) {
        when (action) {
            is DarkShellAndroidBackAction.InvokeAccountNested -> {
                if (
                    !action.handler() &&
                    topOverlay == DarkShellOverlay.ACCOUNT &&
                    !shellBusyState.reconciliationBusy &&
                    !shellBusyState.reconciliationUnresolved
                ) {
                    onDismissAccount()
                }
            }
            is DarkShellAndroidBackAction.InvokeInsightsNested -> {
                if (!action.handler() && !shellBusyState.budgetSubmitting) onFallbackInsightsBack()
            }
            is DarkShellAndroidBackAction.InvokeDetailNested -> {
                if (!detailSubmitting && !action.handler()) onDismissDetail()
            }
            is DarkShellAndroidBackAction.InvokeLedgerNested -> {
                action.handler()
            }
            is DarkShellAndroidBackAction.InvokeCalendarNested -> {
                action.handler()
            }
            is DarkShellAndroidBackAction.DismissOverlay -> {
                val dismissBlocked =
                    if (action.overlay == DarkShellOverlay.ROUTE_REPLACEMENT) {
                        routeReplacementDismissBlocked
                    } else {
                        darkShellOverlayDismissBlocked(
                            action.overlay,
                            detailSubmitting,
                            recycleSubmitting,
                            annotationSubmitting = shellBusyState.annotationEditingBusy,
                            routeReplacementBusy = shellBusyState.routeReplacementBusy,
                            routeReplacementUnresolved = shellBusyState.routeReplacementUnresolved,
                            quickEntryBusy = shellBusyState.quickEntryBusy,
                            quickEntryUnknownCommit = shellBusyState.quickEntryUnknownCommit,
                            accountBusy = shellBusyState.reconciliationBusy || shellBusyState.reconciliationUnresolved,
                        )
                    }
                if (!dismissBlocked) {
                    when (action.overlay) {
                        DarkShellOverlay.ENTRY_SHEET -> onDismissEntrySheet()
                        DarkShellOverlay.ROUTE_REPLACEMENT -> onDismissRouteReplacement()
                        DarkShellOverlay.ANNOTATION_EDIT -> onDismissAnnotationEdit()
                        DarkShellOverlay.DETAIL -> onDismissDetail()
                        DarkShellOverlay.ACCOUNT -> onDismissAccount()
                        DarkShellOverlay.LENDING_POSITIONS -> onDismissLendingPositions()
                        DarkShellOverlay.SEARCH -> onDismissSearch()
                        DarkShellOverlay.RECYCLE_BIN -> onDismissRecycleBin()
                    }
                }
            }
            DarkShellAndroidBackAction.Unhandled -> Unit
        }
    }
    return topOverlay
}
