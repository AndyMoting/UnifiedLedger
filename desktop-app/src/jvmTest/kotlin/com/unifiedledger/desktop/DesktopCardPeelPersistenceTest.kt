package com.unifiedledger.desktop

import com.unifiedledger.ui.AppearanceMode
import com.unifiedledger.ui.CARD_FACE_SCOPED_KEY_PREFIX
import com.unifiedledger.ui.CARD_PEEL_SCOPED_KEY_PREFIX
import com.unifiedledger.ui.CardPeelPreference
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.cardFaceScopedPreferenceKey
import com.unifiedledger.ui.cardPeelScopedPreferenceKey
import com.unifiedledger.ui.decodeCardPeelStored
import com.unifiedledger.ui.encodeCardPeelStored
import java.util.prefs.AbstractPreferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** DesktopAppearancePreferences persistence vectors for ledger/account-scoped peel terminal state. */
class DesktopCardPeelPersistenceTest {
    @Test
    fun peelTerminalStatePersistsPerLedgerAndAccountAcrossInstances() {
        val store = MutablePreferences()
        val first = DesktopAppearancePreferences(store)
        assertNull(first.cardPeelRevealed("ledger-a", "acc-1"))
        assertNull(first.cardPeelRevealed("ledger-a", "acc-2"))
        assertNull(first.cardPeelRevealed("ledger-b", "acc-1"))

        assertTrue(first.setCardPeelRevealed("ledger-a", "acc-1", true))
        assertTrue(first.setCardPeelRevealed("ledger-a", "acc-2", false))
        assertTrue(first.setCardPeelRevealed("ledger-b", "acc-1", true))
        val keyA1 = cardPeelScopedPreferenceKey("ledger-a", "acc-1")
        val keyA2 = cardPeelScopedPreferenceKey("ledger-a", "acc-2")
        val keyB1 = cardPeelScopedPreferenceKey("ledger-b", "acc-1")
        assertTrue(keyA1.startsWith(CARD_PEEL_SCOPED_KEY_PREFIX))
        assertTrue(keyA1.length <= 80)
        assertEquals("revealed", store.get(keyA1, null))
        assertEquals("covered", store.get(keyA2, null))
        assertEquals("revealed", store.get(keyB1, null))
        assertEquals(CardPeelPreference.Valid(true), decodeCardPeelStored(store.get(keyA1, null)))
        assertEquals(CardPeelPreference.Valid(false), decodeCardPeelStored(store.get(keyA2, null)))

        val restored = DesktopAppearancePreferences(store)
        assertEquals(true, restored.cardPeelRevealed("ledger-a", "acc-1"))
        assertEquals(false, restored.cardPeelRevealed("ledger-a", "acc-2"))
        assertEquals(true, restored.cardPeelRevealed("ledger-b", "acc-1"))
        assertNull(restored.cardPeelRevealed("ledger-b", "acc-2"))
        assertNull(restored.cardPeelRevealed("ledger-c", "acc-1"))

        assertTrue(restored.setCardPeelRevealed("ledger-a", "acc-2", true))
        assertEquals("revealed", store.get(keyA2, null))
        assertEquals(true, restored.cardPeelRevealed("ledger-a", "acc-2"))
        assertEquals(true, DesktopAppearancePreferences(store).cardPeelRevealed("ledger-a", "acc-2"))
        assertEquals(true, restored.cardPeelRevealed("ledger-a", "acc-1"))
        assertEquals(true, restored.cardPeelRevealed("ledger-b", "acc-1"))
    }

    @Test
    fun sameAccountIdInAnotherLedgerNeverInheritsPeelState() {
        val store = MutablePreferences()
        val preferences = DesktopAppearancePreferences(store)
        assertTrue(preferences.setCardPeelRevealed("ledger-a", "shared-account", false))
        val reopened = DesktopAppearancePreferences(store)
        assertEquals(false, reopened.cardPeelRevealed("ledger-a", "shared-account"))
        assertNull(reopened.cardPeelRevealed("ledger-b", "shared-account"))
        assertNotEquals(
            cardPeelScopedPreferenceKey("ledger-a", "shared-account"),
            cardPeelScopedPreferenceKey("ledger-b", "shared-account"),
        )
        assertTrue(reopened.setCardPeelRevealed("ledger-b", "shared-account", false))
        assertTrue(reopened.setCardPeelRevealed("ledger-a", "shared-account", true))
        assertTrue(DesktopAppearancePreferences(store).cardPeelRevealed("ledger-a", "shared-account") == true)
        assertEquals(false, DesktopAppearancePreferences(store).cardPeelRevealed("ledger-b", "shared-account"))
    }

    @Test
    fun corruptedStoredPeelValuesReadAsCorruptedAndFailClosed() {
        val store = MutablePreferences()
        val key = cardPeelScopedPreferenceKey("ledger-a", "acc-raw")
        store.seed(key, "future-v9-token")
        val preferences = DesktopAppearancePreferences(store)
        assertEquals(CardPeelPreference.Corrupted, preferences.cardPeelPreference("ledger-a", "acc-raw"))
        assertEquals(false, preferences.cardPeelRevealed("ledger-a", "acc-raw"))
        assertEquals(CardPeelPreference.Corrupted, decodeCardPeelStored("future-v9-token"))
        assertEquals(CardPeelPreference.Missing, decodeCardPeelStored(null))
        assertEquals(CardPeelPreference.Missing, preferences.cardPeelPreference("ledger-a", "acc-missing"))
        assertNull(preferences.cardPeelRevealed("ledger-a", "acc-missing"))
        assertEquals("future-v9-token", store.get(key, null), "reads must not overwrite unknown values")
        assertFalse(preferences.setCardPeelRevealed("", "acc-raw", true))
        assertFalse(preferences.setCardPeelRevealed("ledger-a", "", true))
        assertFalse(preferences.setCardPeelRevealed("   ", "acc-raw", true))
        assertNull(preferences.cardPeelRevealed("", "acc-raw"))
        assertNull(preferences.cardPeelRevealed("ledger-a", ""))
        assertEquals(CardPeelPreference.Missing, preferences.cardPeelPreference("", "acc-raw"))
        assertEquals(CardPeelPreference.Missing, preferences.cardPeelPreference("ledger-a", ""))
        assertEquals("future-v9-token", store.get(key, null))
        assertTrue(preferences.setCardPeelRevealed("ledger-a", "acc-raw", false))
        assertEquals("covered", store.get(key, null))
        assertEquals(false, DesktopAppearancePreferences(store).cardPeelRevealed("ledger-a", "acc-raw"))
        assertEquals(CardPeelPreference.Valid(false), DesktopAppearancePreferences(store).cardPeelPreference("ledger-a", "acc-raw"))
    }

    @Test
    fun peelCommitFailureFlushFailureAndIgnoredWritesStayFailClosed() {
        val store = MutablePreferences()
        val preferences = DesktopAppearancePreferences(store)
        assertTrue(preferences.setCardPeelRevealed("ledger-a", "acc-1", false))
        val key = cardPeelScopedPreferenceKey("ledger-a", "acc-1")
        assertEquals("covered", store.get(key, null))

        store.failWrites = true
        assertFalse(preferences.setCardPeelRevealed("ledger-a", "acc-1", true))
        assertEquals(false, preferences.cardPeelRevealed("ledger-a", "acc-1"))
        assertEquals("covered", store.get(key, null))
        assertFalse(DesktopAppearancePreferences(store).setCardPeelRevealed("ledger-a", "acc-1", true))
        store.failWrites = false

        store.failFlush = true
        assertFalse(preferences.setCardPeelRevealed("ledger-a", "acc-1", true))
        assertEquals(false, preferences.cardPeelRevealed("ledger-a", "acc-1"))
        assertEquals("covered", store.get(key, null))
        store.failFlush = false

        store.ignoreWrites = true
        assertFalse(preferences.setCardPeelRevealed("ledger-a", "acc-1", true))
        assertEquals(false, preferences.cardPeelRevealed("ledger-a", "acc-1"))
        assertEquals("covered", store.get(key, null))
        store.ignoreWrites = false

        assertTrue(preferences.setCardPeelRevealed("ledger-a", "acc-1", true))
        assertEquals(true, preferences.cardPeelRevealed("ledger-a", "acc-1"))
        assertEquals("revealed", store.get(key, null))
        assertEquals(true, DesktopAppearancePreferences(store).cardPeelRevealed("ledger-a", "acc-1"))
    }

    @Test
    fun peelWritesLeaveEveryOtherPreferenceAndCardFaceIntact() {
        val store = MutablePreferences()
        val first = DesktopAppearancePreferences(store)
        first.setAppearance(AppearanceMode.Dark)
        first.setAmountMasked(true)
        first.setReducedMotion(true)
        first.setHapticFeedback(false)
        first.setSoundFeedback(true)
        first.setDashboardLayout("v1:summary=1,trend=0")
        assertTrue(first.setAccountCardFace("ledger-a", "acc-1", "v1|ffc8161d|ff8e0e14|RINGS|cmb|0"))
        assertTrue(first.setCardPeelRevealed("ledger-a", "acc-1", false))

        val restored = DesktopAppearancePreferences(store)
        assertEquals(AppearanceMode.Dark, restored.appearance())
        assertTrue(restored.amountMasked())
        assertTrue(restored.reducedMotion())
        assertFalse(restored.hapticFeedback())
        assertTrue(restored.soundFeedback())
        assertEquals("v1:summary=1,trend=0", restored.dashboardLayout())
        assertEquals("v1|ffc8161d|ff8e0e14|RINGS|cmb|0", restored.accountCardFace("ledger-a", "acc-1"))
        assertEquals(false, restored.cardPeelRevealed("ledger-a", "acc-1"))
        assertTrue(restored.setCardPeelRevealed("ledger-a", "acc-1", true))
        assertEquals(AppearanceMode.Dark, restored.appearance())
        assertTrue(restored.amountMasked())
        assertTrue(restored.reducedMotion())
        assertEquals(UiStylePreset.IOS, restored.stylePreset())
        assertEquals("v1:summary=1,trend=0", restored.dashboardLayout())
        assertEquals("v1|ffc8161d|ff8e0e14|RINGS|cmb|0", restored.accountCardFace("ledger-a", "acc-1"))
    }

    @Test
    fun peelKeysEnumerationFailureFailsClosedUntilVerifiedWrite() {
        val store = MutablePreferences()
        val coveredKey = cardPeelScopedPreferenceKey("ledger-a", "acc-covered")
        val revealedKey = cardPeelScopedPreferenceKey("ledger-a", "acc-revealed")
        store.seed(coveredKey, "covered")
        store.seed(revealedKey, "revealed")
        store.failKeys = true

        val preferences = DesktopAppearancePreferences(store)
        assertEquals(CardPeelPreference.Corrupted, preferences.cardPeelPreference("ledger-a", "acc-covered"))
        assertEquals(false, preferences.cardPeelRevealed("ledger-a", "acc-covered"))
        assertEquals(CardPeelPreference.Corrupted, preferences.cardPeelPreference("ledger-a", "acc-revealed"))
        assertEquals(false, preferences.cardPeelRevealed("ledger-a", "acc-revealed"))
        assertEquals(CardPeelPreference.Corrupted, preferences.cardPeelPreference("ledger-a", "acc-unknown"))
        assertEquals(false, preferences.cardPeelRevealed("ledger-a", "acc-unknown"))

        store.failWrites = true
        assertFalse(preferences.setCardPeelRevealed("ledger-a", "acc-revealed", false))
        assertEquals(CardPeelPreference.Corrupted, preferences.cardPeelPreference("ledger-a", "acc-revealed"))
        assertEquals("revealed", store.get(revealedKey, null))
        store.failWrites = false

        assertTrue(preferences.setCardPeelRevealed("ledger-a", "acc-revealed", false))
        assertEquals("covered", store.get(revealedKey, null))
        assertEquals(CardPeelPreference.Valid(false), preferences.cardPeelPreference("ledger-a", "acc-revealed"))
        assertEquals(false, preferences.cardPeelRevealed("ledger-a", "acc-revealed"))
        assertEquals(CardPeelPreference.Corrupted, preferences.cardPeelPreference("ledger-a", "acc-covered"))
        assertTrue(preferences.setCardPeelRevealed("ledger-a", "acc-revealed", true))
        assertEquals(CardPeelPreference.Valid(true), preferences.cardPeelPreference("ledger-a", "acc-revealed"))
        assertEquals("revealed", store.get(revealedKey, null))
    }

    @Test
    fun peelKeysStayShortCollisionSafeAndIsolatedFromCardFaceKeys() {
        val first = cardPeelScopedPreferenceKey("ledger_a", "b_c")
        val second = cardPeelScopedPreferenceKey("ledger", "a_b_c")
        assertNotEquals(first, second)
        assertEquals(first, cardPeelScopedPreferenceKey("ledger_a", "b_c"))
        assertTrue(first.startsWith(CARD_PEEL_SCOPED_KEY_PREFIX))
        assertFalse(first.startsWith(CARD_FACE_SCOPED_KEY_PREFIX))
        assertTrue(first.length <= 80)
        assertNotEquals(first, cardFaceScopedPreferenceKey("ledger_a", "b_c"))
        assertEquals("revealed", encodeCardPeelStored(true))
        assertEquals("covered", encodeCardPeelStored(false))
    }

    private class MutablePreferences(
        parent: AbstractPreferences? = null,
        name: String = "",
    ) : AbstractPreferences(parent, name) {
        private val values = mutableMapOf<String, String>()
        private val childNodes = mutableMapOf<String, MutablePreferences>()

        var failWrites: Boolean = false
        var failFlush: Boolean = false
        var ignoreWrites: Boolean = false
        var failKeys: Boolean = false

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
            if (failWrites) throw IllegalStateException("remove failed")
            if (!ignoreWrites) values.remove(key)
        }

        override fun removeNodeSpi() = Unit

        override fun keysSpi(): Array<String> {
            if (failKeys) throw IllegalStateException("keys failed")
            return values.keys.toTypedArray()
        }

        override fun childSpi(name: String): AbstractPreferences = childNodes.getOrPut(name) { MutablePreferences(this, name) }

        override fun childrenNamesSpi(): Array<String> = childNodes.keys.toTypedArray()

        override fun flushSpi() {
            if (failFlush) throw IllegalStateException("flush failed")
        }

        override fun syncSpi() = Unit
    }
}
