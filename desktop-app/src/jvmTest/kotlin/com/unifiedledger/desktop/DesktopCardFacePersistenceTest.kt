package com.unifiedledger.desktop

import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.AppearanceMode
import com.unifiedledger.ui.CARD_FACE_LEGACY_KEY_PREFIX
import com.unifiedledger.ui.CARD_FACE_SCOPED_KEY_PREFIX
import com.unifiedledger.ui.CardFaceCommitOutcome
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.cardFaceScopedPreferenceKey
import com.unifiedledger.ui.shell.AccountCardFace
import com.unifiedledger.ui.shell.AccountCardTexture
import com.unifiedledger.ui.shell.CardFaceIcon
import com.unifiedledger.ui.shell.CardMaterialKind
import com.unifiedledger.ui.shell.MaterialSpec
import com.unifiedledger.ui.shell.encodeAccountCardFace
import com.unifiedledger.ui.shell.resolveAccountCardFace
import java.util.prefs.AbstractPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DesktopAppearancePreferences persistence vectors for ledger-scoped v2 card faces. */
class DesktopCardFacePersistenceTest {
    private val faceA =
        AccountCardFace(
            primaryArgb = 0xFFC8161DL,
            secondaryArgb = 0xFF8E0E14L,
            texture = AccountCardTexture.RINGS,
            presetId = "cmb",
            isCreditDarkened = false,
            icon = CardFaceIcon.STAR,
            imageAssetId = "cf_scoped_asset_01",
            material = MaterialSpec(CardMaterialKind.HOLO, 315, 100, 0xFFFFCFE0L),
        )

    @Test
    fun scopedCardFacesPersistPerLedgerAndAccountAcrossInstances() {
        val store = MutablePreferences()
        val first = DesktopAppearancePreferences(store)
        assertNull(first.accountCardFace("ledger-a", "acc-1"))
        val encodedA = encodeAccountCardFace(faceA)
        val encodedB = encodeAccountCardFace(faceA.copy(primaryArgb = 0xFF003B8FL, presetId = "ccb", imageAssetId = "cf_scoped_asset_02"))
        assertTrue(first.setAccountCardFace("ledger-a", "acc-1", encodedA))
        assertTrue(first.setAccountCardFace("ledger-b", "acc-1", encodedB))
        val keyA = cardFaceScopedPreferenceKey("ledger-a", "acc-1")
        assertTrue(keyA.startsWith(CARD_FACE_SCOPED_KEY_PREFIX))
        assertTrue(keyA.length <= 80)
        assertEquals(encodedA, store.get(keyA, null))
        assertNull(first.accountCardFace("acc-1"))
        assertNull(store.get(CARD_FACE_LEGACY_KEY_PREFIX + "acc-1", null))

        val restored = DesktopAppearancePreferences(store)
        assertEquals(encodedA, restored.accountCardFace("ledger-a", "acc-1"))
        assertEquals(encodedB, restored.accountCardFace("ledger-b", "acc-1"))
        assertNull(restored.accountCardFace("ledger-c", "acc-1"))
        assertNull(restored.accountCardFace("ledger-a", "acc-2"))

        assertTrue(restored.setAccountCardFace("ledger-a", "acc-1", null))
        assertNull(restored.accountCardFace("ledger-a", "acc-1"))
        assertNull(store.get(keyA, null))
        assertEquals(encodedB, restored.accountCardFace("ledger-b", "acc-1"))
        assertEquals(encodedB, DesktopAppearancePreferences(store).accountCardFace("ledger-b", "acc-1"))
    }

    @Test
    fun legacyAndScopedCardFaceNamespacesStaySeparateAndRoundTrip() {
        val store = MutablePreferences()
        val first = DesktopAppearancePreferences(store)
        val legacyRaw = "v1|ffc8161d|ff8e0e14|RINGS|cmb|0"
        assertTrue(first.setAccountCardFace("acc-1", legacyRaw))
        assertEquals(legacyRaw, first.accountCardFace("acc-1"))
        assertEquals(legacyRaw, store.get(CARD_FACE_LEGACY_KEY_PREFIX + "acc-1", null))
        val encodedA = encodeAccountCardFace(faceA)
        assertTrue(first.setAccountCardFace("ledger-a", "acc-1", encodedA))
        assertEquals(legacyRaw, first.accountCardFace("acc-1"))
        assertEquals(encodedA, first.accountCardFace("ledger-a", "acc-1"))

        val restored = DesktopAppearancePreferences(store)
        assertEquals(legacyRaw, restored.accountCardFace("acc-1"))
        assertEquals(encodedA, restored.accountCardFace("ledger-a", "acc-1"))
        assertTrue(restored.setAccountCardFace("acc-1", null))
        assertNull(restored.accountCardFace("acc-1"))
        assertNull(store.get(CARD_FACE_LEGACY_KEY_PREFIX + "acc-1", null))
        assertEquals(encodedA, restored.accountCardFace("ledger-a", "acc-1"))
    }

    @Test
    fun rawLegacyAndUnknownVersionValuesAreLoadedWithoutBeingOverwritten() {
        val store = MutablePreferences()
        val legacyKey = CARD_FACE_LEGACY_KEY_PREFIX + "acc-raw"
        val scopedKey = cardFaceScopedPreferenceKey("ledger-a", "acc-raw")
        store.seed(legacyKey, "v1|broken")
        store.seed(scopedKey, "v9|future-version")
        val preferences = DesktopAppearancePreferences(store)
        assertEquals("v1|broken", preferences.accountCardFace("acc-raw"))
        assertEquals("v9|future-version", preferences.accountCardFace("ledger-a", "acc-raw"))
        assertEquals("v1|broken", store.get(legacyKey, null))
        assertEquals("v9|future-version", store.get(scopedKey, null))
        // Unrelated reads and failed commits leave the raw values untouched.
        assertFalse(preferences.setAccountCardFace("", "acc-raw", "x"))
        assertFalse(preferences.setAccountCardFace("ledger-a", "", "x"))
        assertEquals("v1|broken", store.get(legacyKey, null))
        assertEquals("v9|future-version", store.get(scopedKey, null))
    }

    @Test
    fun commitFailureOrReadbackMismatchReturnsFalseAndKeepsPreviousValue() {
        val store = MutablePreferences()
        val oldFace = resolveAccountCardFace("招商银行", AccountKind.ASSET)
        val oldEncoded = encodeAccountCardFace(oldFace)
        val first = DesktopAppearancePreferences(store)
        assertTrue(first.setAccountCardFace("ledger-a", "acc-1", oldEncoded))
        store.failWrites = true
        val second = DesktopAppearancePreferences(store)
        val nextEncoded = encodeAccountCardFace(faceA)
        assertFalse(second.setAccountCardFace("ledger-a", "acc-1", nextEncoded))
        assertEquals(oldEncoded, second.accountCardFace("ledger-a", "acc-1"))
        assertEquals(oldEncoded, store.get(cardFaceScopedPreferenceKey("ledger-a", "acc-1"), null))
        assertEquals(oldEncoded, DesktopAppearancePreferences(store).accountCardFace("ledger-a", "acc-1"))
        store.failWrites = false
        store.failFlush = true
        assertFalse(second.setAccountCardFace("ledger-a", "acc-1", nextEncoded))
        assertEquals(oldEncoded, second.accountCardFace("ledger-a", "acc-1"))
        store.failFlush = false
        store.ignoreWrites = true
        assertFalse(second.setAccountCardFace("ledger-a", "acc-1", nextEncoded))
        assertEquals(oldEncoded, second.accountCardFace("ledger-a", "acc-1"))
        store.ignoreWrites = false
        store.failRemoves = true
        assertFalse(second.setAccountCardFace("ledger-a", "acc-1", null))
        assertEquals(oldEncoded, second.accountCardFace("ledger-a", "acc-1"))
        store.failRemoves = false
        assertTrue(second.setAccountCardFace("ledger-a", "acc-1", nextEncoded))
        assertEquals(nextEncoded, second.accountCardFace("ledger-a", "acc-1"))
        assertEquals(nextEncoded, DesktopAppearancePreferences(store).accountCardFace("ledger-a", "acc-1"))
    }

    @Test
    fun commitAccountCardFaceReportsConfirmedSuccessRollbackAndUncertain() {
        val store = MutablePreferences()
        val preferences = DesktopAppearancePreferences(store)
        val oldEncoded = encodeAccountCardFace(faceA)
        val nextEncoded = encodeAccountCardFace(faceA.copy(primaryArgb = 0xFF003B8FL, presetId = "ccb"))
        assertTrue(preferences.setAccountCardFace("ledger-a", "acc-1", oldEncoded))
        assertEquals(
            CardFaceCommitOutcome.ConfirmedSuccess,
            preferences.commitAccountCardFace("ledger-a", "acc-1", nextEncoded),
        )
        assertEquals(nextEncoded, preferences.accountCardFace("ledger-a", "acc-1"))
        assertEquals(nextEncoded, store.get(cardFaceScopedPreferenceKey("ledger-a", "acc-1"), null))

        store.ignoreWrites = true
        assertEquals(
            CardFaceCommitOutcome.ConfirmedRolledBack,
            preferences.commitAccountCardFace("ledger-a", "acc-1", oldEncoded),
        )
        assertEquals(nextEncoded, preferences.accountCardFace("ledger-a", "acc-1"))
        assertEquals(nextEncoded, store.get(cardFaceScopedPreferenceKey("ledger-a", "acc-1"), null))
        store.ignoreWrites = false

        store.failWrites = true
        assertEquals(
            CardFaceCommitOutcome.Uncertain,
            preferences.commitAccountCardFace("ledger-a", "acc-1", oldEncoded),
        )
        assertEquals(nextEncoded, preferences.accountCardFace("ledger-a", "acc-1"))
        assertEquals(nextEncoded, store.get(cardFaceScopedPreferenceKey("ledger-a", "acc-1"), null))
        store.failWrites = false
        assertEquals(
            CardFaceCommitOutcome.ConfirmedRolledBack,
            preferences.commitAccountCardFace("", "acc-1", oldEncoded),
        )
    }

    @Test
    fun legacyCardFaceCommitFailureAndRemovalStayFailClosed() {
        val store = MutablePreferences()
        val preferences = DesktopAppearancePreferences(store)
        store.failWrites = true
        assertFalse(preferences.setAccountCardFace("acc-1", "legacy"))
        assertNull(preferences.accountCardFace("acc-1"))
        store.failWrites = false
        assertTrue(preferences.setAccountCardFace("acc-1", "legacy"))
        assertEquals("legacy", preferences.accountCardFace("acc-1"))
        store.failFlush = true
        assertFalse(preferences.setAccountCardFace("acc-1", "new"))
        assertEquals("legacy", preferences.accountCardFace("acc-1"))
        store.failFlush = false
        assertTrue(preferences.setAccountCardFace("acc-1", "new"))
        assertEquals("new", preferences.accountCardFace("acc-1"))
        assertEquals("new", DesktopAppearancePreferences(store).accountCardFace("acc-1"))
    }

    @Test
    fun cardFaceWritesLeaveEveryOtherPreferenceIntact() {
        val store = MutablePreferences()
        val first = DesktopAppearancePreferences(store)
        first.setAppearance(AppearanceMode.Dark)
        first.setAmountMasked(true)
        first.setReducedMotion(true)
        first.setHapticFeedback(false)
        first.setSoundFeedback(true)
        first.setDashboardLayout("v1:summary=1,trend=0")
        assertTrue(first.setAccountCardFace("ledger-a", "acc-1", encodeAccountCardFace(faceA)))
        assertTrue(first.setAccountCardFace("acc-1", "v1|ffc8161d|ff8e0e14|RINGS|cmb|0"))
        val restored = DesktopAppearancePreferences(store)
        assertEquals(AppearanceMode.Dark, restored.appearance())
        assertTrue(restored.amountMasked())
        assertTrue(restored.reducedMotion())
        assertFalse(restored.hapticFeedback())
        assertTrue(restored.soundFeedback())
        assertEquals("v1:summary=1,trend=0", restored.dashboardLayout())
        assertEquals(encodeAccountCardFace(faceA), restored.accountCardFace("ledger-a", "acc-1"))
        assertNotNull(restored.accountCardFace("acc-1"))
        assertTrue(restored.setAccountCardFace("ledger-a", "acc-1", null))
        assertEquals(AppearanceMode.Dark, restored.appearance())
        assertTrue(restored.amountMasked())
        assertTrue(restored.reducedMotion())
        assertEquals(UiStylePreset.IOS, restored.stylePreset())
        assertEquals("v1:summary=1,trend=0", restored.dashboardLayout())
    }

    private class MutablePreferences(
        parent: AbstractPreferences? = null,
        name: String = "",
    ) : AbstractPreferences(parent, name) {
        private val values = mutableMapOf<String, String>()
        private val childNodes = mutableMapOf<String, MutablePreferences>()

        var failWrites: Boolean = false
        var failFlush: Boolean = false
        var failRemoves: Boolean = false
        var ignoreWrites: Boolean = false

        fun seed(
            key: String,
            value: String,
        ) {
            values[key] = value
        }

        override fun putSpi(
            key: String,
            value: String,
        ) {
            if (failWrites) throw IllegalStateException("write failed")
            if (!ignoreWrites) values[key] = value
        }

        override fun getSpi(key: String): String? = values[key]

        override fun removeSpi(key: String) {
            if (failRemoves) throw IllegalStateException("remove failed")
            if (!ignoreWrites) values.remove(key)
        }

        override fun removeNodeSpi() = Unit

        override fun keysSpi(): Array<String> = values.keys.toTypedArray()

        override fun childSpi(name: String): AbstractPreferences = childNodes.getOrPut(name) { MutablePreferences(this, name) }

        override fun childrenNamesSpi(): Array<String> = childNodes.keys.toTypedArray()

        override fun flushSpi() {
            if (failFlush) throw IllegalStateException("flush failed")
        }

        override fun syncSpi() = Unit
    }
}
