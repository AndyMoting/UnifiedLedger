package com.unifiedledger.ui

import com.unifiedledger.ui.theme.glass.HigGlassLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * S1 appearance vectors (spec §3.6, D-374 决定 11): the port's defaults are
 * "follow the system / no masking / default glass level", each setter round-trips and invalidates the
 * read (the port is snapshot state, so a composition reading it recomposes), and the appearance mode
 * resolves to the same dark fact the theme wrapper has always computed.
 */
class AppearancePreferencesTest {
    @Test
    fun theInMemoryDefaultFollowsTheSystemWithoutMaskingAtTheDefaultLevel() {
        val preferences = InMemoryAppearancePreferences()
        assertEquals(AppearanceMode.FollowSystem, preferences.appearance())
        assertFalse(preferences.amountMasked())
        assertEquals(HigGlassLevel.Default, preferences.glassLevel())
    }

    @Test
    fun aSetterIsVisibleToTheNextRead() {
        // Snapshot-state backing (D-374 决定 11): the value a composition reads is the value the setter
        // wrote, so the port needs no second state layer in front of it.
        val preferences = InMemoryAppearancePreferences()
        val defaultAppearance = preferences.appearance()
        val defaultMasked = preferences.amountMasked()
        val defaultGlass = preferences.glassLevel()
        preferences.setAppearance(AppearanceMode.Light)
        preferences.setAmountMasked(true)
        preferences.setGlassLevel(HigGlassLevel.Clear)
        assertNotEquals(defaultAppearance, preferences.appearance())
        assertNotEquals(defaultMasked, preferences.amountMasked())
        assertNotEquals(defaultGlass, preferences.glassLevel())
        assertEquals(AppearanceMode.Light, preferences.appearance())
        assertTrue(preferences.amountMasked())
        assertEquals(HigGlassLevel.Clear, preferences.glassLevel())
    }

    @Test
    fun everyPreferenceRoundTripsIndependently() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setAppearance(AppearanceMode.Dark)
        assertEquals(AppearanceMode.Dark, preferences.appearance())
        preferences.setAmountMasked(true)
        assertTrue(preferences.amountMasked())
        preferences.setGlassLevel(HigGlassLevel.Fully)
        assertEquals(HigGlassLevel.Fully, preferences.glassLevel())
        // The three settings never leak into each other.
        assertEquals(AppearanceMode.Dark, preferences.appearance())
        assertTrue(preferences.amountMasked())
        val other = InMemoryAppearancePreferences()
        assertEquals(AppearanceMode.FollowSystem, other.appearance())
        assertFalse(other.amountMasked())
        assertEquals(HigGlassLevel.Default, other.glassLevel())
    }

    @Test
    fun theAppearanceModeKeepsTheSystemDefaultFirst() {
        assertEquals(AppearanceMode.FollowSystem, AppearanceMode.entries.first())
        assertEquals(3, AppearanceMode.entries.size)
        assertEquals(
            listOf("FollowSystem", "Light", "Dark"),
            AppearanceMode.entries.map { it.name },
        )
    }

    @Test
    fun theAppearanceModeResolvesTheDarkFact() {
        // Follow the system delegates to the platform fact; an explicit choice overrides it.
        assertTrue(resolveDarkMode(AppearanceMode.FollowSystem, systemDark = true))
        assertFalse(resolveDarkMode(AppearanceMode.FollowSystem, systemDark = false))
        assertTrue(resolveDarkMode(AppearanceMode.Dark, systemDark = false))
        assertFalse(resolveDarkMode(AppearanceMode.Light, systemDark = true))
        assertTrue(resolveDarkMode(AppearanceMode.Dark, systemDark = true))
        assertFalse(resolveDarkMode(AppearanceMode.Light, systemDark = false))
    }
}
