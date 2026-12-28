package com.unifiedledger.ui

import androidx.compose.runtime.snapshots.Snapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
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
        assertFalse(preferences.reducedMotion())
        assertTrue(preferences.hapticFeedback())
        assertFalse(preferences.soundFeedback())
        assertEquals(UiStylePreset.IOS, preferences.stylePreset())
    }

    @Test
    fun thePortIsSnapshotObservable() {
        // Snapshot-state backing (D-374 决定 11): a read registers with the snapshot system, so a
        // composition reading the port recomposes when a setter writes. The two counters are the
        // distinguishing evidence — a plain `var` leaves every one of them at zero.
        val preferences = InMemoryAppearancePreferences()
        var appearanceReads = 0
        var maskedReads = 0
        var reducedMotionReads = 0
        var hapticReads = 0
        var soundReads = 0
        Snapshot.observe(readObserver = { appearanceReads++ }) { preferences.appearance() }
        Snapshot.observe(readObserver = { maskedReads++ }) { preferences.amountMasked() }
        Snapshot.observe(readObserver = { reducedMotionReads++ }) { preferences.reducedMotion() }
        Snapshot.observe(readObserver = { hapticReads++ }) { preferences.hapticFeedback() }
        Snapshot.observe(readObserver = { soundReads++ }) { preferences.soundFeedback() }
        preferences.setAppearance(AppearanceMode.Dark)
        preferences.setAmountMasked(true)
        preferences.setReducedMotion(true)
        preferences.setHapticFeedback(false)
        preferences.setSoundFeedback(true)
        assertTrue(appearanceReads > 0, "the appearance read did not reach the snapshot system")
        assertTrue(maskedReads > 0, "the masking read did not reach the snapshot system")
        assertTrue(reducedMotionReads > 0, "the reduced-motion read did not reach the snapshot system")
        assertTrue(hapticReads > 0, "the haptic read did not reach the snapshot system")
        assertTrue(soundReads > 0, "the sound read did not reach the snapshot system")
    }

    @Test
    fun everyPreferenceRoundTripsIndependently() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setAppearance(AppearanceMode.Dark)
        assertEquals(AppearanceMode.Dark, preferences.appearance())
        preferences.setAmountMasked(true)
        assertTrue(preferences.amountMasked())
        preferences.setReducedMotion(true)
        preferences.setHapticFeedback(false)
        preferences.setSoundFeedback(true)
        assertTrue(preferences.reducedMotion())
        assertFalse(preferences.hapticFeedback())
        assertTrue(preferences.soundFeedback())
        // The two settings never leak into each other.
        assertEquals(AppearanceMode.Dark, preferences.appearance())
        val other = InMemoryAppearancePreferences()
        assertEquals(AppearanceMode.FollowSystem, other.appearance())
        assertFalse(other.amountMasked())
        assertFalse(other.reducedMotion())
        assertTrue(other.hapticFeedback())
        assertFalse(other.soundFeedback())
    }

    @Test
    fun legacyBlankAndUnknownStyleValuesResolveToIosAndPreserveOtherPreferences() {
        for (stored in listOf(null, "", " ", "DEFAULT", "NOTHING", "IOS", "Fluent", "ios", "unknown")) {
            assertEquals(UiStylePreset.IOS, UiStylePreset.fromStored(stored))
            assertEquals(UiStylePreset.IOS, parseUiStylePreset(stored))
        }
        val preferences =
            InMemoryAppearancePreferences(
                appearance = AppearanceMode.Light,
                amountMasked = true,
                reducedMotion = true,
                hapticFeedback = false,
                soundFeedback = true,
            )
        for (preset in UiStylePreset.entries) {
            preferences.setStylePreset(preset)
            assertEquals(UiStylePreset.IOS, preferences.stylePreset())
            assertEquals(AppearanceMode.Light, preferences.appearance())
            assertTrue(preferences.amountMasked())
            assertTrue(preferences.reducedMotion())
            assertFalse(preferences.hapticFeedback())
            assertTrue(preferences.soundFeedback())
        }
    }

    @Test
    fun privacyMaskIsIndependentFromAppearanceStyleAndFeedbackPreferences() {
        val preferences = InMemoryAppearancePreferences()
        preferences.setAmountMasked(true)
        preferences.setAppearance(AppearanceMode.Dark)
        preferences.setStylePreset(UiStylePreset.NOTHING)
        preferences.setReducedMotion(true)
        preferences.setHapticFeedback(false)
        preferences.setSoundFeedback(true)
        assertTrue(preferences.amountMasked(), "privacy mask must survive unrelated preference writes")

        preferences.setAmountMasked(false)
        assertFalse(preferences.amountMasked())
        assertEquals(AppearanceMode.Dark, preferences.appearance())
        assertEquals(UiStylePreset.IOS, preferences.stylePreset())
        assertTrue(preferences.reducedMotion())
        assertFalse(preferences.hapticFeedback())
        assertTrue(preferences.soundFeedback())
    }

    @Test
    fun explicitStateCanBeRebuiltFromSavedValuesLikeAPlatformStore() {
        val saved = InMemoryAppearancePreferences(appearance = AppearanceMode.Dark, amountMasked = true)
        val restored =
            InMemoryAppearancePreferences(
                appearance = saved.appearance(),
                amountMasked = saved.amountMasked(),
                stylePreset = saved.stylePreset(),
                reducedMotion = saved.reducedMotion(),
                hapticFeedback = saved.hapticFeedback(),
                soundFeedback = saved.soundFeedback(),
            )
        assertEquals(AppearanceMode.Dark, restored.appearance())
        assertTrue(restored.amountMasked())
        assertEquals(UiStylePreset.IOS, restored.stylePreset())
        assertFalse(restored.reducedMotion())
        assertTrue(restored.hapticFeedback())
        assertFalse(restored.soundFeedback())
        assertTrue(resolveDarkMode(restored.appearance(), systemDark = false))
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

    @Test
    fun legacyAndLedgerScopedCardFaceCommitsAreIndependentAndSnapshotObservable() {
        val preferences = InMemoryAppearancePreferences()
        assertNull(preferences.accountCardFace("acc-1"))
        assertNull(preferences.accountCardFace("ledger-a", "acc-1"))
        assertTrue(preferences.setAccountCardFace("acc-1", "legacy-v1-raw"))
        assertEquals("legacy-v1-raw", preferences.accountCardFace("acc-1"))
        var legacyReads = 0
        var scopedReads = 0
        Snapshot.observe(readObserver = { legacyReads++ }) { preferences.accountCardFace("acc-1") }
        Snapshot.observe(readObserver = { scopedReads++ }) { preferences.accountCardFace("ledger-a", "acc-1") }
        assertTrue(preferences.setAccountCardFace("ledger-a", "acc-1", "scoped-a"))
        assertTrue(preferences.setAccountCardFace("ledger-b", "acc-1", "scoped-b"))
        assertEquals("scoped-a", preferences.accountCardFace("ledger-a", "acc-1"))
        assertEquals("scoped-b", preferences.accountCardFace("ledger-b", "acc-1"))
        assertEquals("legacy-v1-raw", preferences.accountCardFace("acc-1"))
        assertTrue(legacyReads > 0)
        assertTrue(scopedReads > 0)
        assertTrue(preferences.setAccountCardFace("ledger-a", "acc-1", "v9|kept"))
        assertEquals("v9|kept", preferences.accountCardFace("ledger-a", "acc-1"))
        assertTrue(preferences.setAccountCardFace("ledger-a", "acc-1", null))
        assertNull(preferences.accountCardFace("ledger-a", "acc-1"))
        assertEquals("scoped-b", preferences.accountCardFace("ledger-b", "acc-1"))
        assertEquals("legacy-v1-raw", preferences.accountCardFace("acc-1"))
        assertTrue(preferences.setAccountCardFace("acc-1", null))
        assertNull(preferences.accountCardFace("acc-1"))
    }

    @Test
    fun scopedCardFaceWritesFailClosedForBlankScopes() {
        val preferences = InMemoryAppearancePreferences()
        assertFalse(preferences.setAccountCardFace("", "acc-1", "raw"))
        assertFalse(preferences.setAccountCardFace("ledger-a", "", "raw"))
        assertFalse(preferences.setAccountCardFace("   ", "acc-1", "raw"))
        assertNull(preferences.accountCardFace("", "acc-1"))
        assertNull(preferences.accountCardFace("ledger-a", ""))
        assertTrue(preferences.setAccountCardFace("ledger-a", "acc-1", "raw"))
        assertTrue(preferences.setAccountCardFace("ledger-b", "acc-2", ""))
        assertEquals("raw", preferences.accountCardFace("ledger-a", "acc-1"))
    }

    @Test
    fun scopedCardFacePreferenceKeysAreStableShortAndCollisionSafe() {
        val first = cardFaceScopedPreferenceKey("ledger_a", "b_c")
        val second = cardFaceScopedPreferenceKey("ledger", "a_b_c")
        assertNotEquals(first, second)
        assertEquals(first, cardFaceScopedPreferenceKey("ledger_a", "b_c"))
        assertTrue(first.startsWith(CARD_FACE_SCOPED_KEY_PREFIX))
        assertTrue(first.length <= 80)
        assertTrue(CARD_FACE_LEGACY_KEY_PREFIX != CARD_FACE_SCOPED_KEY_PREFIX)
        assertFalse(first.startsWith(CARD_FACE_LEGACY_KEY_PREFIX))
    }

    @Test
    fun ambientModeDefaultsOffRoundTripsAndIsSnapshotObservable() {
        val preferences = InMemoryAppearancePreferences()
        assertEquals(AmbientMode.Off, preferences.ambientMode())
        var ambientReads = 0
        Snapshot.observe(readObserver = { ambientReads++ }) { preferences.ambientMode() }
        for (mode in AmbientMode.entries) {
            preferences.setAmbientMode(mode)
            assertEquals(mode, preferences.ambientMode())
        }
        preferences.setAmbientMode(AmbientMode.Off)
        assertEquals(AmbientMode.Off, preferences.ambientMode())
        assertTrue(ambientReads > 0, "the ambient read did not reach the snapshot system")
        // Ambient is isolated from the other appearance preferences and can be rebuilt from state.
        val saved = InMemoryAppearancePreferences(appearance = AppearanceMode.Dark, amountMasked = true, ambientMode = AmbientMode.Rain)
        val restored =
            InMemoryAppearancePreferences(
                appearance = saved.appearance(),
                amountMasked = saved.amountMasked(),
                reducedMotion = saved.reducedMotion(),
                hapticFeedback = saved.hapticFeedback(),
                soundFeedback = saved.soundFeedback(),
                ambientMode = saved.ambientMode(),
            )
        assertEquals(AmbientMode.Rain, restored.ambientMode())
        assertEquals(AppearanceMode.Dark, restored.appearance())
        assertTrue(restored.amountMasked())
        restored.setAmbientMode(AmbientMode.Night)
        assertEquals(AppearanceMode.Dark, restored.appearance(), "ambient writes must not change appearance")
        assertTrue(restored.amountMasked(), "ambient writes must not change the privacy mask")
    }
}
