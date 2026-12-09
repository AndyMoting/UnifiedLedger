package com.unifiedledger.ui

import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.theme.glass.HigGlassLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * D-S2-3/D-S2-4 (spec §10.7; §3.6): the settings state machine.
 *
 * Two families are asserted here:
 * - the shell page ([P503ShellPage]) is the ONE state addition: `OpenShellPage`/`CloseShellPage` move it,
 *   `Back` and a tab tap close it, and both intents are absorbed (state-preserving) on every other state;
 * - the three appearance settings are absorbed in EVERY state, because their truth is the
 *   `AppearancePreferences` port — the host writes it through
 *   [com.unifiedledger.ui.applyAppearanceSettingsEvent] (also asserted here, including the toggle that
 *   carries no value because the port owns the current one).
 */
class HigSettingsReducerTest {
    private val cny = CurrencyUnit("CNY", 2)
    private val reducer = P503ReducerImpl(ParseManualExpenseAmount(), cny)
    private val overview =
        P503AppState.OverviewEmpty(
            LedgerCurrentState(
                ledgerId = LedgerId("ledger-local-test"),
                transactions = emptyList(),
                balances = emptyList(),
            ),
        )

    // ---- the shell page field (D-S2-3) ----

    @Test
    fun theOverviewStartsWithNoShellPage() {
        assertNull(overview.shellPage)
        // The default keeps every existing construction compiling AND identical.
        assertEquals(P503AppState.OverviewEmpty(overview.state), overview)
    }

    @Test
    fun openingAShellPageSetsItAndKeepsEverythingElse() {
        val settings = reducer.reduce(overview, P503UiEvent.OpenShellPage(P503ShellPage.SETTINGS)) as P503AppState.OverviewEmpty
        assertEquals(P503ShellPage.SETTINGS, settings.shellPage)
        assertSame(overview.state, settings.state)
        assertEquals(overview.selectedTab, settings.selectedTab)
        assertNull(settings.originListScroll)
        val about = reducer.reduce(settings, P503UiEvent.OpenShellPage(P503ShellPage.ABOUT)) as P503AppState.OverviewEmpty
        assertEquals(P503ShellPage.ABOUT, about.shellPage)
    }

    @Test
    fun closingTheShellPageReturnsToThePlainShell() {
        val open = reducer.reduce(overview, P503UiEvent.OpenShellPage(P503ShellPage.ABOUT)) as P503AppState.OverviewEmpty
        val closed = reducer.reduce(open, P503UiEvent.CloseShellPage) as P503AppState.OverviewEmpty
        assertNull(closed.shellPage)
        assertSame(open.state, closed.state)
    }

    @Test
    fun backClosesTheOpenShellPageBeforeAnyOtherRule() {
        val open = reducer.reduce(overview, P503UiEvent.OpenShellPage(P503ShellPage.SETTINGS)) as P503AppState.OverviewEmpty
        val closed = reducer.reduce(open, P503UiEvent.Back) as P503AppState.OverviewEmpty
        assertNull(closed.shellPage)
        // The tab cursor is untouched: Back closes the page, it does not also leave the tab.
        assertEquals(P503Tab.HOME, closed.selectedTab)
    }

    @Test
    fun aTabTapLeavesTheOpenShellPage() {
        val open = reducer.reduce(overview, P503UiEvent.OpenShellPage(P503ShellPage.SETTINGS)) as P503AppState.OverviewEmpty
        val tapped = reducer.reduce(open, P503UiEvent.SelectTab(P503Tab.ANALYSIS)) as P503AppState.OverviewEmpty
        assertNull(tapped.shellPage)
        assertEquals(P503Tab.ANALYSIS, tapped.selectedTab)
    }

    @Test
    fun theShellPageIntentsAreAbsorbedOutsideTheOverview() {
        // D-S2-3's central guard: a late dispatch on any other surface is state-preserving, never an ISE.
        val ready = P503AppState.Ready()
        assertSame(ready, reducer.reduce(ready, P503UiEvent.OpenShellPage(P503ShellPage.SETTINGS)))
        assertSame(ready, reducer.reduce(ready, P503UiEvent.CloseShellPage))
    }

    // ---- the three appearance settings (D-S2-4) ----

    @Test
    fun theThreeSettingsEventsAreAbsorbedInTheOverviewAndEverywhereElse() {
        val ready = P503AppState.Ready()
        val events =
            listOf(
                P503UiEvent.SelectAppearanceMode(AppearanceMode.Dark),
                P503UiEvent.ToggleAmountMask,
                P503UiEvent.SelectGlassLevel(HigGlassLevel.Fully),
            )
        events.forEach { event ->
            // The reducer returns the SAME instance: the port, not the state machine, is the truth, so
            // no copy can drift from it (D-S2-4).
            assertSame(overview, reducer.reduce(overview, event), "the overview must absorb $event")
            assertSame(ready, reducer.reduce(ready, event), "Ready must absorb $event")
        }
    }

    @Test
    fun thePortIsWhatTheHostWritesForTheThreeSettings() {
        val port = InMemoryAppearancePreferences()
        assertTrue(applyAppearanceSettingsEvent(port, P503UiEvent.SelectAppearanceMode(AppearanceMode.Light)))
        assertEquals(AppearanceMode.Light, port.appearance())
        assertTrue(applyAppearanceSettingsEvent(port, P503UiEvent.ToggleAmountMask))
        assertTrue(port.amountMasked())
        assertTrue(applyAppearanceSettingsEvent(port, P503UiEvent.ToggleAmountMask))
        assertFalse(port.amountMasked())
        assertTrue(applyAppearanceSettingsEvent(port, P503UiEvent.SelectGlassLevel(HigGlassLevel.Solid)))
        assertEquals(HigGlassLevel.Solid, port.glassLevel())
        // The three settings never leak into each other.
        assertEquals(AppearanceMode.Light, port.appearance())
    }

    @Test
    fun aNonSettingsEventLeavesThePortAlone() {
        val port = InMemoryAppearancePreferences()
        assertFalse(applyAppearanceSettingsEvent(port, P503UiEvent.SelectTab(P503Tab.ACCOUNTS)))
        assertFalse(applyAppearanceSettingsEvent(port, P503UiEvent.Back))
        assertEquals(AppearanceMode.FollowSystem, port.appearance())
        assertFalse(port.amountMasked())
        assertEquals(HigGlassLevel.Default, port.glassLevel())
    }

    @Test
    fun theAppearanceModeAndGlassLevelKeepTheSpecOrder() {
        // The settings page's segmented control and six-row list read these orders, so the enum order is
        // what the page shows (spec §7.1 / §10.7).
        assertEquals(
            listOf("FollowSystem", "Light", "Dark"),
            AppearanceMode.entries.map { it.name },
        )
        assertEquals(
            listOf("Ultra", "Clear", "Default", "Tinted", "Fully", "Solid"),
            HigGlassLevel.entries.map { it.name },
        )
    }
}
