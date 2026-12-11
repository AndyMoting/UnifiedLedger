package com.unifiedledger.ui

import androidx.compose.runtime.snapshots.Snapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * S1 appearance vectors (spec §3.6, D-374 决定 11): the port's defaults are "follow the system / no
 * masking", each setter round-trips, the reads are snapshot-observable (so a composition reading the
 * port recomposes), and the appearance mode resolves to the same dark fact the theme wrapper computes.
 * 2026-12-11 界面修订（计划 D14）后玻璃档位不再是设置项。
 */
class AppearancePreferencesTest {
    @Test
    fun theInMemoryDefaultFollowsTheSystemWithoutMasking() {
        val preferences = InMemoryAppearancePreferences()
        assertEquals(AppearanceMode.FollowSystem, preferences.appearance())
        assertFalse(preferences.amountMasked())
    }

    @Test
    fun thePortIsSnapshotObservable() {
        // Snapshot-state backing (D-374 决定 11): a read registers with the snapshot system, so a
        // composition reading the port recomposes when a setter writes. The two counters are the
        // distinguishing evidence — a plain `var` leaves every one of them at zero.
        val preferences = InMemoryAppearancePreferences()
        var appearanceReads = 0
        var maskedReads = 0
        Snapshot.observe(readObserver = { appearanceReads++ }) { preferences.appearance() }
        Snapshot.observe(readObserver = { maskedReads++ }) { preferences.amountMasked() }
        preferences.setAppearance(AppearanceMode.Dark)
        preferences.setAmountMasked(true)
        assertTrue(appearanceReads > 0, "the appearance read did not reach the snapshot system")
        assertTrue(maskedReads > 0, "the masking read did not reach the snapshot system")
    }

    @Test
    fun everyPreferenceRoundTripsIndependently() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setAppearance(AppearanceMode.Dark)
        assertEquals(AppearanceMode.Dark, preferences.appearance())
        preferences.setAmountMasked(true)
        assertTrue(preferences.amountMasked())
        // The two settings never leak into each other.
        assertEquals(AppearanceMode.Dark, preferences.appearance())
        val other = InMemoryAppearancePreferences()
        assertEquals(AppearanceMode.FollowSystem, other.appearance())
        assertFalse(other.amountMasked())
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
