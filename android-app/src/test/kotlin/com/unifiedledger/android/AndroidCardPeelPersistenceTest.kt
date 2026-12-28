package com.unifiedledger.android

import android.content.SharedPreferences
import com.unifiedledger.ui.CardPeelPreference
import com.unifiedledger.ui.cardPeelScopedPreferenceKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** AndroidAppearancePreferences peel persistence: missing vs valid vs corrupted and scope isolation. */
class AndroidCardPeelPersistenceTest {
    @Test
    fun peelPreferenceDistinguishesMissingValidAndCorruptedTokens() {
        val store = FakeSharedPreferences()
        val revealedKey = cardPeelScopedPreferenceKey("ledger-a", "acc-1")
        val coveredKey = cardPeelScopedPreferenceKey("ledger-a", "acc-2")
        val corruptKey = cardPeelScopedPreferenceKey("ledger-a", "acc-corrupt")
        val typedKey = cardPeelScopedPreferenceKey("ledger-a", "acc-typed")
        store.seed(revealedKey, "revealed")
        store.seed(coveredKey, "covered")
        store.seed(corruptKey, "future-v9-token")
        store.seed(typedKey, true)

        val preferences = AndroidAppearancePreferences(store)
        assertEquals(CardPeelPreference.Valid(true), preferences.cardPeelPreference("ledger-a", "acc-1"))
        assertEquals(true, preferences.cardPeelRevealed("ledger-a", "acc-1"))
        assertEquals(CardPeelPreference.Valid(false), preferences.cardPeelPreference("ledger-a", "acc-2"))
        assertEquals(false, preferences.cardPeelRevealed("ledger-a", "acc-2"))
        assertEquals(CardPeelPreference.Corrupted, preferences.cardPeelPreference("ledger-a", "acc-corrupt"))
        assertEquals(false, preferences.cardPeelRevealed("ledger-a", "acc-corrupt"), "corrupted token must fail closed to Covered")
        assertEquals(CardPeelPreference.Corrupted, preferences.cardPeelPreference("ledger-a", "acc-typed"))
        assertEquals(false, preferences.cardPeelRevealed("ledger-a", "acc-typed"))
        assertEquals(CardPeelPreference.Missing, preferences.cardPeelPreference("ledger-a", "acc-missing"))
        assertNull(preferences.cardPeelRevealed("ledger-a", "acc-missing"))
        assertEquals(CardPeelPreference.Missing, preferences.cardPeelPreference("ledger-b", "acc-1"))
        assertEquals("future-v9-token", store.values[corruptKey], "reading a corrupted token must not overwrite it")
        assertEquals(true, store.values[typedKey])

        val reopened = AndroidAppearancePreferences(store)
        assertEquals(CardPeelPreference.Corrupted, reopened.cardPeelPreference("ledger-a", "acc-corrupt"))
        assertEquals(CardPeelPreference.Missing, reopened.cardPeelPreference("ledger-a", "acc-missing"))
        assertEquals(CardPeelPreference.Valid(false), reopened.cardPeelPreference("ledger-a", "acc-2"))

        assertEquals(CardPeelPreference.Missing, preferences.cardPeelPreference("", "acc-1"))
        assertEquals(CardPeelPreference.Missing, preferences.cardPeelPreference("ledger-a", ""))
        assertNull(preferences.cardPeelRevealed("", "acc-1"))

        store.failWrites = true
        assertFalse(preferences.setCardPeelRevealed("ledger-a", "acc-typed", false))
        assertEquals(CardPeelPreference.Corrupted, preferences.cardPeelPreference("ledger-a", "acc-typed"))
        assertEquals(true, store.values[typedKey], "a failed write over a wrong-typed key must not delete it")
        store.failWrites = false

        assertTrue(preferences.setCardPeelRevealed("ledger-a", "acc-typed", false))
        assertEquals("covered", store.values[typedKey])
        assertEquals(CardPeelPreference.Valid(false), preferences.cardPeelPreference("ledger-a", "acc-typed"))
        assertEquals(CardPeelPreference.Valid(false), AndroidAppearancePreferences(store).cardPeelPreference("ledger-a", "acc-typed"))
        assertTrue(preferences.setCardPeelRevealed("ledger-a", "acc-typed", true))
        assertEquals("revealed", store.values[typedKey])
        assertEquals(CardPeelPreference.Valid(true), AndroidAppearancePreferences(store).cardPeelPreference("ledger-a", "acc-typed"))
    }

    @Test
    fun peelWritesPersistPerLedgerAndAccountAndFailClosedOnCommitFailure() {
        val store = FakeSharedPreferences()
        val preferences = AndroidAppearancePreferences(store)
        assertTrue(preferences.setCardPeelRevealed("ledger-a", "acc-1", false))
        assertTrue(preferences.setCardPeelRevealed("ledger-a", "acc-2", true))
        assertTrue(preferences.setCardPeelRevealed("ledger-b", "acc-1", true))
        val keyA1 = cardPeelScopedPreferenceKey("ledger-a", "acc-1")
        val keyA2 = cardPeelScopedPreferenceKey("ledger-a", "acc-2")
        val keyB1 = cardPeelScopedPreferenceKey("ledger-b", "acc-1")
        assertEquals("covered", store.values[keyA1])
        assertEquals("revealed", store.values[keyA2])
        assertEquals("revealed", store.values[keyB1])

        val reopened = AndroidAppearancePreferences(store)
        assertEquals(CardPeelPreference.Valid(false), reopened.cardPeelPreference("ledger-a", "acc-1"))
        assertEquals(CardPeelPreference.Valid(true), reopened.cardPeelPreference("ledger-a", "acc-2"))
        assertEquals(CardPeelPreference.Valid(true), reopened.cardPeelPreference("ledger-b", "acc-1"))
        assertEquals(CardPeelPreference.Missing, reopened.cardPeelPreference("ledger-b", "acc-2"))
        assertEquals(CardPeelPreference.Missing, reopened.cardPeelPreference("ledger-c", "acc-1"))

        store.failWrites = true
        assertFalse(preferences.setCardPeelRevealed("ledger-a", "acc-1", true))
        assertEquals(CardPeelPreference.Valid(false), preferences.cardPeelPreference("ledger-a", "acc-1"))
        assertEquals("covered", store.values[keyA1], "a failed verified commit must keep the previous stored value")
        assertFalse(AndroidAppearancePreferences(store).setCardPeelRevealed("ledger-a", "acc-1", true))
        store.failWrites = false

        assertTrue(preferences.setCardPeelRevealed("ledger-a", "acc-1", true))
        assertEquals(CardPeelPreference.Valid(true), preferences.cardPeelPreference("ledger-a", "acc-1"))
        assertEquals("revealed", store.values[keyA1])
        assertEquals(CardPeelPreference.Valid(true), AndroidAppearancePreferences(store).cardPeelPreference("ledger-a", "acc-1"))
        assertEquals(CardPeelPreference.Valid(true), preferences.cardPeelPreference("ledger-a", "acc-2"))

        assertFalse(preferences.setCardPeelRevealed("", "acc-1", false))
        assertFalse(preferences.setCardPeelRevealed("ledger-a", "", false))
        assertFalse(preferences.setCardPeelRevealed("   ", "acc-1", false))
        assertEquals(CardPeelPreference.Missing, preferences.cardPeelPreference("", "acc-1"))
    }

    private class FakeSharedPreferences : SharedPreferences {
        val values = mutableMapOf<String, Any?>()
        var failWrites: Boolean = false

        fun seed(
            key: String,
            value: Any?,
        ) {
            values[key] = value
        }

        override fun getAll(): Map<String, *> = values.toMap()

        override fun getString(
            key: String?,
            defValue: String?,
        ): String? {
            if (key == null) return defValue
            val value = values[key] ?: return defValue
            // Real SharedPreferences.getString throws ClassCastException for non-string values.
            return value as String
        }

        override fun getStringSet(
            key: String?,
            defValues: Set<String>?,
        ): Set<String>? = defValues

        override fun getInt(
            key: String?,
            defValue: Int,
        ): Int = (key?.let { values[it] } as? Int) ?: defValue

        override fun getLong(
            key: String?,
            defValue: Long,
        ): Long = (key?.let { values[it] } as? Long) ?: defValue

        override fun getFloat(
            key: String?,
            defValue: Float,
        ): Float = (key?.let { values[it] } as? Float) ?: defValue

        override fun getBoolean(
            key: String?,
            defValue: Boolean,
        ): Boolean = (key?.let { values[it] } as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = key != null && values.containsKey(key)

        override fun edit(): SharedPreferences.Editor = FakeEditor()

        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

        private inner class FakeEditor : SharedPreferences.Editor {
            private val updates = mutableMapOf<String, Any?>()
            private val removals = mutableSetOf<String>()
            private var cleared: Boolean = false

            override fun apply() {
                commit()
            }

            override fun clear(): SharedPreferences.Editor {
                cleared = true
                updates.clear()
                removals.clear()
                return this
            }

            override fun commit(): Boolean {
                if (failWrites) return false
                if (cleared) values.clear()
                removals.forEach { values.remove(it) }
                updates.forEach { (key, value) ->
                    if (value == null) values.remove(key) else values[key] = value
                }
                return true
            }

            override fun putString(
                key: String?,
                value: String?,
            ): SharedPreferences.Editor {
                if (key != null) updates[key] = value
                return this
            }

            override fun putStringSet(
                key: String?,
                values: Set<String>?,
            ): SharedPreferences.Editor {
                if (key != null) updates[key] = values
                return this
            }

            override fun putInt(
                key: String?,
                value: Int,
            ): SharedPreferences.Editor {
                if (key != null) updates[key] = value
                return this
            }

            override fun putLong(
                key: String?,
                value: Long,
            ): SharedPreferences.Editor {
                if (key != null) updates[key] = value
                return this
            }

            override fun putFloat(
                key: String?,
                value: Float,
            ): SharedPreferences.Editor {
                if (key != null) updates[key] = value
                return this
            }

            override fun putBoolean(
                key: String?,
                value: Boolean,
            ): SharedPreferences.Editor {
                if (key != null) updates[key] = value
                return this
            }

            override fun remove(key: String?): SharedPreferences.Editor {
                if (key != null) {
                    removals += key
                    updates.remove(key)
                }
                return this
            }
        }
    }
}
