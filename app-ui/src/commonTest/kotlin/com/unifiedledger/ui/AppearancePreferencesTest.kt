package com.unifiedledger.ui

import androidx.compose.runtime.snapshots.Snapshot
import com.unifiedledger.ui.theme.glass.HigGlassLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * S1 appearance vectors (spec §3.6, D-374 决定 11): the port's defaults are
 * "follow the system / no masking / default glass level", each setter round-trips, the reads are
 * snapshot-observable (so a composition reading the port recomposes), and the appearance mode resolves
 * to the same dark fact the theme wrapper has always computed.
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
    fun thePortIsSnapshotObservable() {
        // Snapshot-state backing (D-374 决定 11): a read registers with the snapshot system, so a
        // composition reading the port recomposes when a setter writes. The three counters are the
        // distinguishing evidence — a plain `var` leaves every one of them at zero.
        val preferences = InMemoryAppearancePreferences()
        var appearanceReads = 0
        var maskedReads = 0
        var glassReads = 0
        Snapshot.observe(readObserver = { appearanceReads++ }) { preferences.appearance() }
        Snapshot.observe(readObserver = { maskedReads++ }) { preferences.amountMasked() }
        Snapshot.observe(readObserver = { glassReads++ }) { preferences.glassLevel() }
        preferences.setAppearance(AppearanceMode.Dark)
        preferences.setAmountMasked(true)
        preferences.setGlassLevel(HigGlassLevel.Fully)
        assertTrue(appearanceReads > 0, "the appearance read did not reach the snapshot system")
        assertTrue(maskedReads > 0, "the masking read did not reach the snapshot system")
        assertTrue(glassReads > 0, "the glass-level read did not reach the snapshot system")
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
