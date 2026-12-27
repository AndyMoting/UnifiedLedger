package com.unifiedledger.ui

import com.unifiedledger.ui.shell.DarkShellAndroidBackAction
import com.unifiedledger.ui.shell.DarkShellOverlay
import com.unifiedledger.ui.shell.DarkShellTab
import com.unifiedledger.ui.shell.darkShellAndroidBackAction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

class DarkShellNestedBackTest {
    @Test
    fun nestedAndroidBackHandlersTakePriorityOverAccountFlowAndInsightsTabBack() {
        val reconciliationBackHandler = { true }
        val budgetBackHandler = { true }

        val accountNested =
            assertIs<DarkShellAndroidBackAction.InvokeAccountNested>(
                darkShellAndroidBackAction(
                    topOverlay = DarkShellOverlay.ACCOUNT,
                    showMine = false,
                    selectedTab = DarkShellTab.ASSETS,
                    accountNestedBackHandler = reconciliationBackHandler,
                    insightsNestedBackHandler = null,
                ),
            )
        assertSame(reconciliationBackHandler, accountNested.handler)

        val accountWithoutNested =
            assertIs<DarkShellAndroidBackAction.DismissOverlay>(
                darkShellAndroidBackAction(
                    topOverlay = DarkShellOverlay.ACCOUNT,
                    showMine = false,
                    selectedTab = DarkShellTab.ASSETS,
                    accountNestedBackHandler = null,
                    insightsNestedBackHandler = null,
                ),
            )
        assertEquals(DarkShellOverlay.ACCOUNT, accountWithoutNested.overlay)

        // A higher-priority modal overlay still beats either nested handler.
        assertEquals(
            DarkShellOverlay.DETAIL,
            assertIs<DarkShellAndroidBackAction.DismissOverlay>(
                darkShellAndroidBackAction(
                    topOverlay = DarkShellOverlay.DETAIL,
                    showMine = false,
                    selectedTab = DarkShellTab.INSIGHTS,
                    accountNestedBackHandler = reconciliationBackHandler,
                    insightsNestedBackHandler = budgetBackHandler,
                ),
            ).overlay,
        )

        // A nested detail record consumes Back while its bounded navigation trail is non-empty;
        // without a nested handler the root detail sheet still dismisses normally.
        val detailNestedHandler = { true }
        val detailNested =
            assertIs<DarkShellAndroidBackAction.InvokeDetailNested>(
                darkShellAndroidBackAction(
                    topOverlay = DarkShellOverlay.DETAIL,
                    showMine = false,
                    selectedTab = DarkShellTab.LEDGER,
                    accountNestedBackHandler = reconciliationBackHandler,
                    insightsNestedBackHandler = budgetBackHandler,
                    detailNestedBackHandler = detailNestedHandler,
                ),
            )
        assertSame(detailNestedHandler, detailNested.handler)
        assertEquals(
            DarkShellOverlay.DETAIL,
            assertIs<DarkShellAndroidBackAction.DismissOverlay>(
                darkShellAndroidBackAction(
                    topOverlay = DarkShellOverlay.DETAIL,
                    showMine = false,
                    selectedTab = DarkShellTab.LEDGER,
                    accountNestedBackHandler = reconciliationBackHandler,
                    insightsNestedBackHandler = budgetBackHandler,
                ),
            ).overlay,
        )

        // Mine handles its own Back; the shell does not steal it for the Insights budget handler.
        assertEquals(
            DarkShellAndroidBackAction.Unhandled,
            darkShellAndroidBackAction(
                topOverlay = null,
                showMine = true,
                selectedTab = DarkShellTab.INSIGHTS,
                accountNestedBackHandler = null,
                insightsNestedBackHandler = budgetBackHandler,
            ),
        )

        val insightsNested =
            assertIs<DarkShellAndroidBackAction.InvokeInsightsNested>(
                darkShellAndroidBackAction(
                    topOverlay = null,
                    showMine = false,
                    selectedTab = DarkShellTab.INSIGHTS,
                    accountNestedBackHandler = null,
                    insightsNestedBackHandler = budgetBackHandler,
                ),
            )
        assertSame(budgetBackHandler, insightsNested.handler)
        val ledgerNested =
            assertIs<DarkShellAndroidBackAction.InvokeInsightsNested>(
                darkShellAndroidBackAction(
                    topOverlay = null,
                    showMine = false,
                    selectedTab = DarkShellTab.LEDGER,
                    accountNestedBackHandler = null,
                    insightsNestedBackHandler = budgetBackHandler,
                ),
            )
        assertSame(budgetBackHandler, ledgerNested.handler)

        // The shell-level budget handler stays bound even if the selected tab changes while the
        // modal sheet is open; Back must never fall through to the tab/app fallback.
        val assetsNested =
            assertIs<DarkShellAndroidBackAction.InvokeInsightsNested>(
                darkShellAndroidBackAction(
                    topOverlay = null,
                    showMine = false,
                    selectedTab = DarkShellTab.ASSETS,
                    accountNestedBackHandler = null,
                    insightsNestedBackHandler = budgetBackHandler,
                ),
            )
        assertSame(budgetBackHandler, assetsNested.handler)
        assertEquals(true, assetsNested.handler())
        // The calendar tab never inherits the Insights budget handler.
        assertEquals(
            DarkShellAndroidBackAction.Unhandled,
            darkShellAndroidBackAction(
                topOverlay = null,
                showMine = false,
                selectedTab = DarkShellTab.CALENDAR,
                accountNestedBackHandler = null,
                insightsNestedBackHandler = budgetBackHandler,
            ),
        )
    }
}
