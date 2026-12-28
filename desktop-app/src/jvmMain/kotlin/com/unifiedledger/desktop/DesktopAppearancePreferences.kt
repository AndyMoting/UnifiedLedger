package com.unifiedledger.desktop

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
import java.util.prefs.Preferences

/**
 * The desktop implementation of the settings port (spec §3.6 / D-374 item 11): a
 * `java.util.prefs.Preferences` node of its own, so appearance settings can never collide
 * with, or be wiped by, the ledger's own storage. Values are read synchronously once at
 * construction; each setter updates the snapshot state and writes through best-effort.
 *
 * Snapshot state is used so a settings surface reading the port inside composition
 * recomposes when a setter changes a value.
 *
 * Fail-closed: an unknown or missing stored value resolves to the documented default
 * (follow the system / no masking) instead of guessing; a backing-store failure never
 * crashes the app and leaves the in-memory value authoritative for this session.
 */
class DesktopAppearancePreferences(
    private val store: Preferences,
) : AppearancePreferences {
    private var appearanceMode: AppearanceMode by mutableStateOf(
        readAppearanceMode(runCatching { store.get(KEY_APPEARANCE, null) }.getOrNull()),
    )
    private var masked: Boolean by mutableStateOf(
        runCatching { store.getBoolean(KEY_AMOUNT_MASKED, false) }.getOrDefault(false),
    )
    private var stylePresetValue: UiStylePreset by mutableStateOf(
        UiStylePreset.fromStored(runCatching { store.get(KEY_STYLE_PRESET, null) }.getOrNull()),
    )
    private var reducedMotionValue: Boolean by mutableStateOf(
        runCatching { store.getBoolean(KEY_REDUCED_MOTION, false) }.getOrDefault(false),
    )
    private var hapticFeedbackValue: Boolean by mutableStateOf(
        runCatching { store.getBoolean(KEY_HAPTIC_FEEDBACK, true) }.getOrDefault(true),
    )
    private var soundFeedbackValue: Boolean by mutableStateOf(
        runCatching { store.getBoolean(KEY_SOUND_FEEDBACK, false) }.getOrDefault(false),
    )
    private var dashboardLayoutValue: String? by mutableStateOf(
        runCatching { store.get(KEY_DASHBOARD_LAYOUT, null) }.getOrNull(),
    )
    private var mountainAppearanceEncoded: String? by mutableStateOf(
        runCatching { store.get(KEY_LEDGER_MOUNTAIN, null) }.getOrNull(),
    )
    private var ambientModeValue: AmbientMode by mutableStateOf(
        AmbientMode.fromStored(runCatching { store.get(KEY_AMBIENT_MODE, null) }.getOrNull()),
    )
    private var suggestionsEnabledValue: Boolean by mutableStateOf(
        runCatching { store.getBoolean(KEY_SUGGESTIONS_ENABLED, true) }.getOrDefault(true),
    )
    private var suggestionReducedFrequencyValue: Boolean by mutableStateOf(
        runCatching { store.getBoolean(KEY_SUGGESTION_REDUCED_FREQUENCY, false) }.getOrDefault(false),
    )
    private val cardFaces = mutableStateMapOf<String, String>()
    private val scopedCardFaces = mutableStateMapOf<String, String>()
    private val scopedCardPeel = mutableStateMapOf<String, CardPeelPreference>()
    private var peelKeysLoadFailed: Boolean = false

    init {
        val keys =
            runCatching { store.keys() }.getOrElse {
                peelKeysLoadFailed = true
                null
            }
        if (keys != null) {
            keys.forEach { key ->
                if (key.startsWith(CARD_FACE_LEGACY_KEY_PREFIX)) {
                    val value = runCatching { store.get(key, null) }.getOrNull() ?: return@forEach
                    cardFaces[key.removePrefix(CARD_FACE_LEGACY_KEY_PREFIX)] = value
                } else if (key.startsWith(CARD_FACE_SCOPED_KEY_PREFIX)) {
                    val value = runCatching { store.get(key, null) }.getOrNull() ?: return@forEach
                    scopedCardFaces[key] = value
                } else if (key.startsWith(CARD_PEEL_SCOPED_KEY_PREFIX)) {
                    val decoded =
                        runCatching {
                            val value = store.get(key, null)
                            if (value == null) CardPeelPreference.Corrupted else decodeCardPeelStored(value)
                        }.getOrElse { CardPeelPreference.Corrupted }
                    if (decoded != CardPeelPreference.Missing) scopedCardPeel[key] = decoded
                }
            }
        }
    }

    override fun appearance(): AppearanceMode = appearanceMode

    override fun setAppearance(appearance: AppearanceMode) {
        appearanceMode = appearance
        persist { store.put(KEY_APPEARANCE, appearance.name) }
    }

    override fun amountMasked(): Boolean = masked

    override fun setAmountMasked(masked: Boolean) {
        this.masked = masked
        persist { store.putBoolean(KEY_AMOUNT_MASKED, masked) }
    }

    override fun stylePreset(): UiStylePreset = resolveUnifiedTheme(stylePresetValue)

    override fun setStylePreset(preset: UiStylePreset) {
        val unified = resolveUnifiedTheme(preset)
        stylePresetValue = unified
        persist { store.put(KEY_STYLE_PRESET, unified.name) }
    }

    override fun reducedMotion(): Boolean = reducedMotionValue

    override fun setReducedMotion(reduced: Boolean) {
        reducedMotionValue = reduced
        persist { store.putBoolean(KEY_REDUCED_MOTION, reduced) }
    }

    override fun hapticFeedback(): Boolean = hapticFeedbackValue

    override fun setHapticFeedback(enabled: Boolean) {
        hapticFeedbackValue = enabled
        persist { store.putBoolean(KEY_HAPTIC_FEEDBACK, enabled) }
    }

    override fun soundFeedback(): Boolean = soundFeedbackValue

    override fun setSoundFeedback(enabled: Boolean) {
        soundFeedbackValue = enabled
        persist { store.putBoolean(KEY_SOUND_FEEDBACK, enabled) }
    }

    override fun dashboardLayout(): String? = dashboardLayoutValue

    override fun setDashboardLayout(encoded: String?) {
        dashboardLayoutValue = encoded
        persist {
            if (encoded == null) {
                store.remove(KEY_DASHBOARD_LAYOUT)
            } else {
                store.put(KEY_DASHBOARD_LAYOUT, encoded)
            }
        }
    }

    override fun ledgerMountainAppearance(): String? = mountainAppearanceEncoded

    override fun setLedgerMountainAppearance(encoded: String?) {
        mountainAppearanceEncoded = encoded
        persist {
            if (encoded == null) store.remove(KEY_LEDGER_MOUNTAIN) else store.put(KEY_LEDGER_MOUNTAIN, encoded)
        }
    }

    override fun ambientMode(): AmbientMode = ambientModeValue

    override fun setAmbientMode(mode: AmbientMode) {
        ambientModeValue = mode
        persist { store.put(KEY_AMBIENT_MODE, mode.storedToken) }
    }

    override fun suggestionsEnabled(): Boolean = suggestionsEnabledValue

    override fun setSuggestionsEnabled(enabled: Boolean) {
        suggestionsEnabledValue = enabled
        persist { store.putBoolean(KEY_SUGGESTIONS_ENABLED, enabled) }
    }

    override fun suggestionReducedFrequency(): Boolean = suggestionReducedFrequencyValue

    override fun setSuggestionReducedFrequency(reduced: Boolean) {
        suggestionReducedFrequencyValue = reduced
        persist { store.putBoolean(KEY_SUGGESTION_REDUCED_FREQUENCY, reduced) }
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
        val key = cardPeelScopedPreferenceKey(ledgerId, accountId)
        return scopedCardPeel[key] ?: if (peelKeysLoadFailed) CardPeelPreference.Corrupted else CardPeelPreference.Missing
    }

    override fun setCardPeelRevealed(
        ledgerId: String,
        accountId: String,
        revealed: Boolean,
    ): Boolean {
        if (ledgerId.isBlank() || accountId.isBlank()) return false
        val key = cardPeelScopedPreferenceKey(ledgerId, accountId)
        if (commitVerified(key, encodeCardPeelStored(revealed)) != CardFaceCommitOutcome.ConfirmedSuccess) return false
        scopedCardPeel[key] = CardPeelPreference.Valid(revealed)
        return true
    }

    private fun persist(write: () -> Unit) {
        runCatching {
            write()
            store.flush()
        }
    }

    /** Writes + flushes + reads back authoritative storage and verifies any rollback there. */
    private fun commitVerified(
        key: String,
        encoded: String?,
    ): CardFaceCommitOutcome =
        commitCardFacePreference(
            encoded = encoded,
            readStored = { store.get(key, null) },
            writeStored = { next ->
                if (next == null) store.remove(key) else store.put(key, next)
                store.flush()
                true
            },
        )

    companion object {
        /** Dedicated preference node path (spec §3.6), separate from any ledger storage. */
        const val NODE_PATH: String = "com/unifiedledger/desktop/appearance"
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
        const val CARD_FACE_KEY_PREFIX: String = CARD_FACE_LEGACY_KEY_PREFIX

        /** The product root: one user-scoped Preferences node per OS user. */
        fun forUser(): DesktopAppearancePreferences = DesktopAppearancePreferences(Preferences.userRoot().node(NODE_PATH))

        /** Maps a stored token to a mode, falling back fail-closed to [AppearanceMode.FollowSystem]. */
        internal fun readAppearanceMode(stored: String?): AppearanceMode = AppearanceMode.entries.firstOrNull { it.name == stored } ?: AppearanceMode.FollowSystem

        /** Maps a stored token to a style preset, falling back fail-closed to [UiStylePreset.IOS]. */
        internal fun readStylePreset(stored: String?): UiStylePreset = UiStylePreset.fromStored(stored)
    }
}
