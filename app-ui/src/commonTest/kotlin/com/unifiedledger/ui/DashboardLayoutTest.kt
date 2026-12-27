package com.unifiedledger.ui

import com.unifiedledger.ui.shell.DarkInsightsController
import com.unifiedledger.ui.shell.DashboardLayout
import com.unifiedledger.ui.shell.DashboardLayoutDraft
import com.unifiedledger.ui.shell.DashboardModule
import com.unifiedledger.ui.shell.DashboardModulePreference
import com.unifiedledger.ui.shell.DashboardTheme
import com.unifiedledger.ui.shell.loadDashboardLayout
import com.unifiedledger.ui.shell.saveDashboardLayout
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DashboardLayoutTest {
    @Test
    fun defaultLayoutHasFourStableKeysInOrderAndRoundTripsWithoutAmounts() {
        val defaults = DashboardLayout.defaults()
        assertEquals(listOf("summary", "trend", "category", "budget"), defaults.orderedKeys)
        assertEquals(4, defaults.modules.size)
        assertEquals(DashboardModule.entries.toSet(), defaults.visibleModules().toSet())
        val encoded = defaults.encode()
        assertEquals("v1:summary=1,trend=1,category=1,budget=1", encoded)
        assertFalse(encoded.contains("amount", ignoreCase = true))
        assertFalse(encoded.contains("minor", ignoreCase = true))
        assertEquals(defaults, DashboardLayout.decode(encoded))
    }

    @Test
    fun decodeIgnoresUnknownKeysAndAppendsMissingModulesWithDefaults() {
        val decoded = DashboardLayout.decode("v1:budget=1,ghost=1,trend=0")
        assertEquals(listOf("budget", "trend", "summary", "category"), decoded.orderedKeys)
        assertEquals(4, decoded.modules.size)
        assertTrue(decoded.isVisible(DashboardModule.BUDGET))
        assertFalse(decoded.isVisible(DashboardModule.TREND))
        assertTrue(decoded.isVisible(DashboardModule.SUMMARY))
        assertTrue(decoded.isVisible(DashboardModule.CATEGORY))
        assertEquals("v1:budget=1,trend=0,summary=1,category=1", decoded.encode())
    }

    @Test
    fun reconcileAndDecodeDeduplicateKeysKeepingTheFirstOccurrence() {
        val decoded =
            DashboardLayout.decode("v1:summary=0,summary=1,summary=0,category=0,category=1")
        assertEquals(4, decoded.modules.size)
        assertEquals(1, decoded.modules.count { preference -> preference.key == "summary" })
        assertEquals(1, decoded.modules.count { preference -> preference.key == "category" })
        assertFalse(decoded.isVisible(DashboardModule.SUMMARY))
        assertFalse(decoded.isVisible(DashboardModule.CATEGORY))

        val reconciled =
            DashboardLayout.reconcile(
                listOf(
                    DashboardModulePreference("ghost", true),
                    DashboardModulePreference("trend", false),
                    DashboardModulePreference("trend", true),
                    DashboardModulePreference("budget", false),
                    DashboardModulePreference("budget", true),
                ),
            )
        assertEquals(4, reconciled.modules.size)
        assertEquals(listOf("trend", "budget", "summary", "category"), reconciled.orderedKeys)
        assertFalse(reconciled.isVisible(DashboardModule.TREND))
        assertFalse(reconciled.isVisible(DashboardModule.BUDGET))
    }

    @Test
    fun allModulesHiddenIsPreservedAndDraftCanRestoreDefaults() {
        val hidden =
            DashboardLayout.reconcile(
                DashboardModule.entries.map { module -> DashboardModulePreference(module.key, visible = false) },
            )
        assertTrue(hidden.modules.all { preference -> !preference.visible })
        assertTrue(hidden.visibleModules().isEmpty())
        for (theme in DashboardTheme.entries) {
            assertTrue(hidden.visibleModulesFor(theme).isEmpty())
        }
        val decoded = DashboardLayout.decode(hidden.encode())
        assertEquals(hidden, decoded)
        assertTrue(decoded.modules.none { preference -> preference.visible })
        val restored = DashboardLayoutDraft.of(decoded).restoreDefaults()
        assertEquals(DashboardLayout.defaults(), restored.save())
        assertEquals(listOf("summary", "trend", "category", "budget"), restored.save().orderedKeys)
    }

    @Test
    fun corruptStoredLayoutFallsBackToDefaultsWithoutThrowing() {
        val defaults = DashboardLayout.defaults()
        val corruptValues =
            listOf(
                null,
                "",
                "   ",
                "garbage",
                "v2:summary=1",
                "v1:",
                "v1:,",
                "v1:summary=maybe",
                "v1:summary",
                "v1:summary=1=1",
                "v1:=1",
                "v1:::;;",
                "summary=1,trend=0",
                "v1:ghost=1,other=0",
            )
        for (stored in corruptValues) {
            val layout = DashboardLayout.decode(stored)
            assertNotNull(layout)
            assertEquals(defaults, layout, "corrupt value should fall back safely: $stored")
        }
        val huge = "v1:" + "summary=1,".repeat(10_000)
        assertEquals(defaults, DashboardLayout.decode(huge))
    }

    @Test
    fun moveAndVisibilityOperationsRespectBoundariesAndKeepDraftSeparateFromOriginal() {
        val initial = DashboardLayout.defaults()
        assertEquals(initial, initial.moveUp(DashboardModule.SUMMARY))
        assertEquals(initial, initial.moveDown(DashboardModule.BUDGET))

        var draft = DashboardLayoutDraft.of(initial)
        assertFalse(draft.hasChanges)
        draft = draft.moveDown(DashboardModule.SUMMARY).moveUp(DashboardModule.BUDGET)
        assertEquals(listOf("trend", "summary", "budget", "category"), draft.current.orderedKeys)
        assertTrue(draft.hasChanges)
        assertEquals(initial, draft.cancel())
        assertEquals(initial, draft.original)
        assertEquals(listOf("summary", "trend", "category", "budget"), draft.cancel().orderedKeys)

        val edited = draft.setVisible(DashboardModule.TREND, false).toggleVisibility(DashboardModule.CATEGORY)
        assertFalse(edited.current.isVisible(DashboardModule.TREND))
        assertFalse(edited.current.isVisible(DashboardModule.CATEGORY))
        assertEquals(initial, edited.original)
        assertTrue(edited.cancel().isVisible(DashboardModule.TREND))
        assertTrue(edited.cancel().isVisible(DashboardModule.CATEGORY))
    }

    @Test
    fun draftSavePersistsThroughPreferencesWhileCancelLeavesStoredLayoutUntouched() {
        val preferences = InMemoryAppearancePreferences()
        val initial = loadDashboardLayout(preferences)
        assertEquals(DashboardLayout.defaults(), initial)

        val draft = DashboardLayoutDraft.of(initial).moveDown(DashboardModule.SUMMARY).setVisible(DashboardModule.TREND, false)
        assertEquals(initial, draft.cancel())
        assertEquals(initial, loadDashboardLayout(preferences))

        val saved = draft.save()
        saveDashboardLayout(preferences, saved)
        assertEquals(saved, loadDashboardLayout(preferences))
        assertEquals(listOf("trend", "summary", "category", "budget"), saved.orderedKeys)
        assertFalse(saved.isVisible(DashboardModule.TREND))

        // A second read simulates a fresh composition/restart using the persisted encoded value.
        val restarted = loadDashboardLayout(InMemoryAppearancePreferences(dashboardLayout = preferences.dashboardLayout()))
        assertEquals(saved, restarted)

        val restoredDraft = DashboardLayoutDraft.of(restarted).restoreDefaults()
        assertEquals(restarted, restoredDraft.cancel())
        saveDashboardLayout(preferences, restoredDraft.save())
        assertEquals(DashboardLayout.defaults(), loadDashboardLayout(preferences))

        // Layout persistence is isolated from masking and appearance preferences.
        preferences.setAmountMasked(true)
        preferences.setAppearance(AppearanceMode.Dark)
        val isolated = loadDashboardLayout(preferences)
        assertEquals(DashboardLayout.defaults(), isolated)
        saveDashboardLayout(preferences, isolated.setVisible(DashboardModule.BUDGET, false))
        assertTrue(preferences.amountMasked())
        assertEquals(AppearanceMode.Dark, preferences.appearance())
        assertFalse(loadDashboardLayout(preferences).isVisible(DashboardModule.BUDGET))
        assertTrue(preferences.amountMasked())
    }

    @Test
    fun corruptPreferenceValueFallsBackSafelyThroughThePort() {
        val preferences = InMemoryAppearancePreferences(dashboardLayout = "v1:summary=not-a-bool,ghost=1")
        assertEquals(DashboardLayout.defaults(), loadDashboardLayout(preferences))
        preferences.setDashboardLayout(null)
        assertEquals(DashboardLayout.defaults(), loadDashboardLayout(preferences))
    }

    @Test
    fun controllerRestartRestoresSavedLayoutWhileCancelKeepsTheActiveLayout() =
        runBlocking {
            val preferences = InMemoryAppearancePreferences()
            val first = DarkInsightsController(DarkInsightsFakeGateway(), initialLayout = loadDashboardLayout(preferences))
            val draft =
                DashboardLayoutDraft.of(first.layout).setVisible(DashboardModule.TREND, false).moveUp(DashboardModule.BUDGET)
            val cancelled = draft.cancel()
            first.updateLayout(cancelled)
            assertEquals(DashboardLayout.defaults(), first.layout)
            assertEquals(DashboardLayout.defaults(), loadDashboardLayout(preferences))

            val saved = draft.save()
            first.updateLayout(saved)
            saveDashboardLayout(preferences, saved)
            assertEquals(saved, first.layout)
            assertFalse(first.layout.isVisible(DashboardModule.TREND))
            assertEquals(listOf(DashboardModule.SUMMARY), first.visibleModules)

            val restarted =
                DarkInsightsController(DarkInsightsFakeGateway(), initialLayout = loadDashboardLayout(preferences))
            assertEquals(saved, restarted.layout)
            assertEquals(listOf("summary", "trend", "budget", "category"), restarted.layout.orderedKeys)
            assertFalse(restarted.layout.isVisible(DashboardModule.TREND))
            assertEquals(listOf(DashboardModule.SUMMARY), restarted.visibleModules)
        }
}
