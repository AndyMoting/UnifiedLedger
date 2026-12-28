package com.unifiedledger.ui.shell

/** Android Back dispatch target after nested overlay handlers have had first refusal. */
internal sealed interface DarkShellAndroidBackAction {
    data class InvokeAccountNested(
        val handler: () -> Boolean,
    ) : DarkShellAndroidBackAction

    data class InvokeDetailNested(
        val handler: () -> Boolean,
    ) : DarkShellAndroidBackAction

    data class InvokeInsightsNested(
        val handler: () -> Boolean,
    ) : DarkShellAndroidBackAction

    data class InvokeCalendarNested(
        val handler: () -> Boolean,
    ) : DarkShellAndroidBackAction

    data class InvokeLedgerNested(
        val handler: () -> Boolean,
    ) : DarkShellAndroidBackAction

    data class DismissOverlay(
        val overlay: DarkShellOverlay,
    ) : DarkShellAndroidBackAction

    data object Unhandled : DarkShellAndroidBackAction
}

/**
 * Pure Android Back priority: an open account flow's nested reconciliation handler wins over
 * dismissing the account flow, and the shared budget sheet handler wins over the tab/app back
 * fallback on every tab except Calendar whenever no higher-priority modal overlay (or Mine) is
 * on top. The ledger tab's focused-day handler follows the modal budget handler so Back returns
 * from the focused day to the monthly flow list. Calendar never inherits either helper; its own
 * nested handler (annual matrix / appearance sheet) has priority only on the Calendar tab.
 */
internal fun darkShellAndroidBackAction(
    topOverlay: DarkShellOverlay?,
    showMine: Boolean,
    selectedTab: DarkShellTab,
    accountNestedBackHandler: (() -> Boolean)?,
    insightsNestedBackHandler: (() -> Boolean)?,
    detailNestedBackHandler: (() -> Boolean)? = null,
    ledgerNestedBackHandler: (() -> Boolean)? = null,
    calendarNestedBackHandler: (() -> Boolean)? = null,
): DarkShellAndroidBackAction {
    val accountHandler = accountNestedBackHandler
    val insightsHandler = insightsNestedBackHandler
    val detailHandler = detailNestedBackHandler
    val ledgerHandler = ledgerNestedBackHandler
    val calendarHandler = calendarNestedBackHandler
    return when {
        topOverlay == DarkShellOverlay.ACCOUNT && accountHandler != null ->
            DarkShellAndroidBackAction.InvokeAccountNested(accountHandler)
        topOverlay == DarkShellOverlay.DETAIL && detailHandler != null ->
            DarkShellAndroidBackAction.InvokeDetailNested(detailHandler)
        topOverlay != null -> DarkShellAndroidBackAction.DismissOverlay(topOverlay)
        showMine -> DarkShellAndroidBackAction.Unhandled
        selectedTab != DarkShellTab.CALENDAR && insightsHandler != null ->
            DarkShellAndroidBackAction.InvokeInsightsNested(insightsHandler)
        selectedTab == DarkShellTab.CALENDAR && calendarHandler != null ->
            DarkShellAndroidBackAction.InvokeCalendarNested(calendarHandler)
        selectedTab == DarkShellTab.LEDGER && ledgerHandler != null ->
            DarkShellAndroidBackAction.InvokeLedgerNested(ledgerHandler)
        else -> DarkShellAndroidBackAction.Unhandled
    }
}
