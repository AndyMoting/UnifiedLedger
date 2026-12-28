package com.unifiedledger.android

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.ui.AmbientMode
import com.unifiedledger.ui.AppearanceMode
import com.unifiedledger.ui.AppearancePreferences
import com.unifiedledger.ui.CARD_FACE_LEGACY_KEY_PREFIX
import com.unifiedledger.ui.CARD_FACE_SCOPED_KEY_PREFIX
import com.unifiedledger.ui.CARD_PEEL_SCOPED_KEY_PREFIX
import com.unifiedledger.ui.CardFaceCommitOutcome
import com.unifiedledger.ui.CardPeelPreference
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.cardFaceScopedPreferenceKey
import com.unifiedledger.ui.cardPeelScopedPreferenceKey
import com.unifiedledger.ui.commitCardFacePreference
import com.unifiedledger.ui.decodeCardPeelStored
import com.unifiedledger.ui.encodeCardPeelStored
import com.unifiedledger.ui.resolveUnifiedTheme

/**
 * The Android implementation of the settings port (D-374 决定 11): its OWN `SharedPreferences` file, so
 * the appearance settings can never collide with, or be wiped by, the ledger's own storage. The values
 * are read synchronously ONCE at construction — the composition root creates this instance once per
 * composition and every later read is a snapshot-state read — and each setter updates the state and
 * writes through asynchronously.
 *
 * The values are snapshot state, so a settings surface reading them inside composition recomposes when
 * a setter changes one.
 *
 * Fail-closed: an unknown or missing stored value resolves to the documented default (follow the system
 * / no masking) instead of guessing. 2026-12-11 界面修订（计划 D14）：玻璃档位不再是设置项。
 */
class AndroidAppearancePreferences internal constructor(
    private val store: SharedPreferences,
) : AppearancePreferences {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(STORE_NAME, Context.MODE_PRIVATE),
    )

    private var appearanceMode: AppearanceMode by mutableStateOf(readAppearanceMode(store.getString(KEY_APPEARANCE, null)))
    private var masked: Boolean by mutableStateOf(store.getBoolean(KEY_AMOUNT_MASKED, false))
    private var stylePresetValue: UiStylePreset by mutableStateOf(
        UiStylePreset.fromStored(store.getString(KEY_STYLE_PRESET, null)),
    )
    private var reducedMotionValue: Boolean by mutableStateOf(store.getBoolean(KEY_REDUCED_MOTION, false))
    private var hapticFeedbackValue: Boolean by mutableStateOf(store.getBoolean(KEY_HAPTIC_FEEDBACK, true))
    private var soundFeedbackValue: Boolean by mutableStateOf(store.getBoolean(KEY_SOUND_FEEDBACK, false))
    private var dashboardLayoutValue: String? by mutableStateOf(store.getString(KEY_DASHBOARD_LAYOUT, null))
    private var mountainAppearanceEncoded: String? by mutableStateOf(store.getString(KEY_LEDGER_MOUNTAIN, null))
    private var ambientModeValue: AmbientMode by mutableStateOf(
        AmbientMode.fromStored(runCatching { store.getString(KEY_AMBIENT_MODE, null) }.getOrNull()),
    )
    private var suggestionsEnabledValue: Boolean by mutableStateOf(store.getBoolean(KEY_SUGGESTIONS_ENABLED, true))
    private var suggestionReducedFrequencyValue: Boolean by mutableStateOf(store.getBoolean(KEY_SUGGESTION_REDUCED_FREQUENCY, false))
    private val cardFaces =
        mutableStateMapOf<String, String>().apply {
            store.all.forEach { (key, value) ->
                if (key.startsWith(CARD_FACE_LEGACY_KEY_PREFIX) && value is String) {
                    put(key.removePrefix(CARD_FACE_LEGACY_KEY_PREFIX), value)
                }
            }
        }
    private val scopedCardFaces =
        mutableStateMapOf<String, String>().apply {
            store.all.forEach { (key, value) ->
                if (key.startsWith(CARD_FACE_SCOPED_KEY_PREFIX) && value is String) {
                    put(key, value)
                }
            }
        }
    private val scopedCardPeel =
        mutableStateMapOf<String, CardPeelPreference>().apply {
            store.all.keys.forEach { key ->
                if (key.startsWith(CARD_PEEL_SCOPED_KEY_PREFIX)) {
                    val decoded = readCardPeelPreference(key)
                    if (decoded != CardPeelPreference.Missing) put(key, decoded)
                }
            }
        }

    override fun appearance(): AppearanceMode = appearanceMode

    override fun setAppearance(appearance: AppearanceMode) {
        appearanceMode = appearance
        store.edit().putString(KEY_APPEARANCE, appearance.name).apply()
    }

    override fun amountMasked(): Boolean = masked

    override fun setAmountMasked(masked: Boolean) {
        this.masked = masked
        store.edit().putBoolean(KEY_AMOUNT_MASKED, masked).apply()
    }

    override fun stylePreset(): UiStylePreset = resolveUnifiedTheme(stylePresetValue)

    override fun setStylePreset(preset: UiStylePreset) {
        val unified = resolveUnifiedTheme(preset)
        stylePresetValue = unified
        store.edit().putString(KEY_STYLE_PRESET, unified.name).apply()
    }

    override fun reducedMotion(): Boolean = reducedMotionValue

    override fun setReducedMotion(reduced: Boolean) {
        reducedMotionValue = reduced
        store.edit().putBoolean(KEY_REDUCED_MOTION, reduced).apply()
    }

    override fun hapticFeedback(): Boolean = hapticFeedbackValue

    override fun setHapticFeedback(enabled: Boolean) {
        hapticFeedbackValue = enabled
        store.edit().putBoolean(KEY_HAPTIC_FEEDBACK, enabled).apply()
    }

    override fun soundFeedback(): Boolean = soundFeedbackValue

    override fun setSoundFeedback(enabled: Boolean) {
        soundFeedbackValue = enabled
        store.edit().putBoolean(KEY_SOUND_FEEDBACK, enabled).apply()
    }

    override fun dashboardLayout(): String? = dashboardLayoutValue

    override fun setDashboardLayout(encoded: String?) {
        dashboardLayoutValue = encoded
        if (encoded == null) {
            store.edit().remove(KEY_DASHBOARD_LAYOUT).apply()
        } else {
            store.edit().putString(KEY_DASHBOARD_LAYOUT, encoded).apply()
        }
    }

    override fun ledgerMountainAppearance(): String? = mountainAppearanceEncoded

    override fun setLedgerMountainAppearance(encoded: String?) {
        mountainAppearanceEncoded = encoded
        val edit = store.edit()
        if (encoded == null) edit.remove(KEY_LEDGER_MOUNTAIN).apply() else edit.putString(KEY_LEDGER_MOUNTAIN, encoded).apply()
    }

    override fun ambientMode(): AmbientMode = ambientModeValue

    override fun setAmbientMode(mode: AmbientMode) {
        ambientModeValue = mode
        store.edit().putString(KEY_AMBIENT_MODE, mode.storedToken).apply()
    }

    override fun suggestionsEnabled(): Boolean = suggestionsEnabledValue

    override fun setSuggestionsEnabled(enabled: Boolean) {
        suggestionsEnabledValue = enabled
        store.edit().putBoolean(KEY_SUGGESTIONS_ENABLED, enabled).apply()
    }

    override fun suggestionReducedFrequency(): Boolean = suggestionReducedFrequencyValue

    override fun setSuggestionReducedFrequency(reduced: Boolean) {
        suggestionReducedFrequencyValue = reduced
        store.edit().putBoolean(KEY_SUGGESTION_REDUCED_FREQUENCY, reduced).apply()
    }

    override fun accountCardFace(accountId: String): String? = cardFaces[accountId]

    override fun setAccountCardFace(
        accountId: String,
        encoded: String?,
    ): Boolean {
        val key = CARD_FACE_LEGACY_KEY_PREFIX + accountId
        if (commitVerified(key, encoded) != CardFaceCommitOutcome.ConfirmedSuccess) return false
        if (encoded == null) cardFaces.remove(accountId) else cardFaces[accountId] = encoded
        return true
    }

    override fun commitAccountCardFace(
        ledgerId: String,
        accountId: String,
        encoded: String?,
    ): CardFaceCommitOutcome {
        if (ledgerId.isBlank() || accountId.isBlank()) return CardFaceCommitOutcome.ConfirmedRolledBack
        val key = cardFaceScopedPreferenceKey(ledgerId, accountId)
        val outcome = commitVerified(key, encoded)
        if (outcome == CardFaceCommitOutcome.ConfirmedSuccess) {
            if (encoded == null) scopedCardFaces.remove(key) else scopedCardFaces[key] = encoded
        }
        return outcome
    }

    override fun accountCardFace(
        ledgerId: String,
        accountId: String,
    ): String? {
        if (ledgerId.isBlank() || accountId.isBlank()) return null
        return scopedCardFaces[cardFaceScopedPreferenceKey(ledgerId, accountId)]
    }

    override fun setAccountCardFace(
        ledgerId: String,
        accountId: String,
        encoded: String?,
    ): Boolean = commitAccountCardFace(ledgerId, accountId, encoded) == CardFaceCommitOutcome.ConfirmedSuccess

    override fun cardPeelPreference(
        ledgerId: String,
        accountId: String,
    ): CardPeelPreference {
        if (ledgerId.isBlank() || accountId.isBlank()) return CardPeelPreference.Missing
        return scopedCardPeel[cardPeelScopedPreferenceKey(ledgerId, accountId)] ?: CardPeelPreference.Missing
    }

    override fun setCardPeelRevealed(
        ledgerId: String,
        accountId: String,
        revealed: Boolean,
    ): Boolean {
        if (ledgerId.isBlank() || accountId.isBlank()) return false
        val key = cardPeelScopedPreferenceKey(ledgerId, accountId)
        if (!commitCardPeelVerified(key, encodeCardPeelStored(revealed))) return false
        scopedCardPeel[key] = CardPeelPreference.Valid(revealed)
        return true
    }

    /**
     * Reads one stored peel token, treating a wrong-typed stored value as
     * [CardPeelPreference.Corrupted] because real [SharedPreferences.getString] throws
     * [ClassCastException] for non-string values.
     */
    private fun readCardPeelPreference(key: String): CardPeelPreference =
        try {
            decodeCardPeelStored(store.getString(key, null))
        } catch (wrongType: ClassCastException) {
            CardPeelPreference.Corrupted
        }

    /** Reads a stored string or `null` for absent/wrong-typed values without aborting verified writes. */
    private fun readStoredStringOrNull(key: String): String? =
        try {
            store.getString(key, null)
        } catch (wrongType: ClassCastException) {
            null
        }

    /**
     * Verified peel commit that can recover a wrong-typed corrupted value: commits a valid String
     * token over whatever is stored and verifies the read-back. A failed attempt restores the
     * previous String value; a corrupted non-string value is never deleted (which would turn
     * Corrupted into Missing) and is instead replaced by a verified Covered token when possible.
     */
    private fun commitCardPeelVerified(
        key: String,
        encoded: String,
    ): Boolean {
        val previous = readCardPeelPreference(key)
        val committed =
            runCatching {
                store.edit().putString(key, encoded).commit() && readStoredStringOrNull(key) == encoded
            }.getOrDefault(false)
        if (committed) return true
        runCatching {
            when (previous) {
                is CardPeelPreference.Valid -> {
                    val previousEncoded = encodeCardPeelStored(previous.revealed)
                    store.edit().putString(key, previousEncoded).commit() &&
                        readStoredStringOrNull(key) == previousEncoded
                }
                CardPeelPreference.Corrupted -> {
                    val covered = encodeCardPeelStored(false)
                    store.edit().putString(key, covered).commit() && readStoredStringOrNull(key) == covered
                }
                CardPeelPreference.Missing -> store.edit().remove(key).commit() && readStoredStringOrNull(key) == null
            }
        }
        return false
    }

    /** Synchronous commit + authoritative read-back verification, including rollback. */
    private fun commitVerified(
        key: String,
        encoded: String?,
    ): CardFaceCommitOutcome =
        commitCardFacePreference(
            encoded = encoded,
            readStored = { readStoredStringOrNull(key) },
            writeStored = { next ->
                val editor = store.edit()
                if (next == null) editor.remove(key) else editor.putString(key, next)
                editor.commit()
            },
        )

    private fun readAppearanceMode(stored: String?): AppearanceMode = AppearanceMode.entries.firstOrNull { it.name == stored } ?: AppearanceMode.FollowSystem

    private companion object {
        /** 独立文件（spec §3.6），不与账本存储共用. */
        const val STORE_NAME: String = "unifiedledger.appearance"
        const val KEY_APPEARANCE: String = "appearance.mode"
        const val KEY_AMOUNT_MASKED: String = "appearance.amountMasked"
        const val KEY_STYLE_PRESET: String = "appearance.stylePreset"
        const val KEY_REDUCED_MOTION: String = "appearance.reducedMotion"
        const val KEY_HAPTIC_FEEDBACK: String = "appearance.hapticFeedback"
        const val KEY_SOUND_FEEDBACK: String = "appearance.soundFeedback"
        const val KEY_DASHBOARD_LAYOUT: String = "insights.dashboardLayout"
        const val KEY_LEDGER_MOUNTAIN: String = "appearance.ledgerMountain"
        const val KEY_AMBIENT_MODE: String = "calendar.offlineAmbientMode"
        const val KEY_SUGGESTIONS_ENABLED: String = "appearance.suggestionsEnabled"
        const val KEY_SUGGESTION_REDUCED_FREQUENCY: String = "appearance.suggestionReducedFrequency"
        const val CARD_FACE_KEY_PREFIX: String = "account_card_face_"
    }
}
