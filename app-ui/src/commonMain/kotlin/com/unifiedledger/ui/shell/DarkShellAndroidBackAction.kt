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

    data class DismissOverlay(
        val overlay: DarkShellOverlay,
    ) : DarkShellAndroidBackAction

    data object Unhandled : DarkShellAndroidBackAction
}

/**
 * Pure Android Back priority: an open account flow's nested reconciliation handler wins over
 * dismissing the account flow, and the shared budget sheet handler wins over the tab/app back
 * fallback on every tab except Calendar whenever no higher-priority modal overlay (or Mine) is
 * on top. Calendar never inherits the Insights budget handler.
 */
internal fun darkShellAndroidBackAction(
    topOverlay: DarkShellOverlay?,
    showMine: Boolean,
    selectedTab: DarkShellTab,
    accountNestedBackHandler: (() -> Boolean)?,
    insightsNestedBackHandler: (() -> Boolean)?,
    detailNestedBackHandler: (() -> Boolean)? = null,
): DarkShellAndroidBackAction {
    val accountHandler = accountNestedBackHandler
    val insightsHandler = insightsNestedBackHandler
    val detailHandler = detailNestedBackHandler
    return when {
        topOverlay == DarkShellOverlay.ACCOUNT && accountHandler != null ->
            DarkShellAndroidBackAction.InvokeAccountNested(accountHandler)
        topOverlay == DarkShellOverlay.DETAIL && detailHandler != null ->
            DarkShellAndroidBackAction.InvokeDetailNested(detailHandler)
        topOverlay != null -> DarkShellAndroidBackAction.DismissOverlay(topOverlay)
        showMine -> DarkShellAndroidBackAction.Unhandled
        selectedTab != DarkShellTab.CALENDAR && insightsHandler != null ->
            DarkShellAndroidBackAction.InvokeInsightsNested(insightsHandler)
        else -> DarkShellAndroidBackAction.Unhandled
    }
}
