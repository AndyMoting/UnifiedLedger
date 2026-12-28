package com.unifiedledger.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * §3.6 外观两项的第一项：跟随系统 / 浅 / 深。`FollowSystem` 是默认值，也是持久化读不到有效值时
 * 的回退值（fail-closed：不认得的存储值一律回到跟随系统，不猜测用户意图）。
 */
enum class AppearanceMode {
    FollowSystem,
    Light,
    Dark,
}

/**
 * Legacy Quiet Ledger interface style tokens. The product now ships one unified Midnight Glass
 * theme, so every member resolves to [IOS]; the remaining members stay so existing platform wiring
 * and unrelated modules keep compiling without churn.
 */
enum class UiStylePreset {
    IOS,
    DEFAULT,
    NOTHING,
    ;

    companion object {
        /** Maps any stored token to the single unified theme ([IOS]), including legacy ones. */
        fun fromStored(stored: String?): UiStylePreset = parseUiStylePreset(stored)
    }
}

/** Parses a stored legacy style token safely; every value resolves to the unified [UiStylePreset.IOS]. */
@Suppress("UNUSED_PARAMETER")
fun parseUiStylePreset(stored: String? = null): UiStylePreset = UiStylePreset.IOS

/** Resolves any legacy preset value to the single unified Midnight Glass theme. */
@Suppress("UNUSED_PARAMETER")
fun resolveUnifiedTheme(preset: UiStylePreset? = null): UiStylePreset = UiStylePreset.IOS

/**
 * The settings port of spec §3.6 (D-374 item 11): appearance and amount masking, read and written
 * through one interface so the composition root owns the only copy of the state.
 *
 * 2026-12-11 界面修订（计划 D14）：玻璃档位不再是一项设置，玻璃效果固定。
 *
 * Amount masking is display-only by contract: nothing here may ever change a stored amount, an export,
 * a log line or the semantics tree.
 *
 * Wave 2 Lane 2A adds the interface style preset through default methods so existing fakes and
 * platform wiring stay source-compatible and fail closed to [UiStylePreset.IOS].
 */
interface AppearancePreferences {
    fun appearance(): AppearanceMode

    fun setAppearance(appearance: AppearanceMode)

    fun amountMasked(): Boolean

    fun setAmountMasked(masked: Boolean)

    fun stylePreset(): UiStylePreset = UiStylePreset.IOS

    fun setStylePreset(preset: UiStylePreset) {}

    /**
     * Wave 3 Lane 3A: the per-account wallet card face, stored as an opaque encoded string keyed by
     * the account id. `null` means no explicit choice, so the deck falls back to keyword/kind
     * auto-matching. Default methods keep existing platform wiring and fakes source-compatible.
     */
    fun accountCardFace(accountId: String): String? = null

    fun setAccountCardFace(
        accountId: String,
        encoded: String?,
    ): Boolean = false

    /**
     * Batch B08: ledger- and account-scoped device-local card face. Card faces are local device
     * appearance preferences and are never part of ledger backups. Default methods keep legacy
     * fakes source-compatible and fail closed to "no scoped face".
     */
    fun accountCardFace(
        ledgerId: String,
        accountId: String,
    ): String? = null

    /**
     * Persists a ledger-scoped face and reports whether the commit was verified by reading back the
     * stored value. `false` means the previous stored value remains in force.
     */
    fun setAccountCardFace(
        ledgerId: String,
        accountId: String,
        encoded: String?,
    ): Boolean = false

    /**
     * Tri-state commit outcome for the ledger-scoped face. `ConfirmedSuccess` means the new value
     * was read back from authoritative storage; `ConfirmedRolledBack` means the previous value was
     * restored and read back from authoritative storage; `Uncertain` means neither state could be
     * verified, so callers must retain both the old and the new private image asset.
     */
    fun commitAccountCardFace(
        ledgerId: String,
        accountId: String,
        encoded: String?,
    ): CardFaceCommitOutcome =
        if (setAccountCardFace(ledgerId, accountId, encoded)) {
            CardFaceCommitOutcome.ConfirmedSuccess
        } else {
            CardFaceCommitOutcome.ConfirmedRolledBack
        }

    /**
     * B08-T03: committed peel-film terminal state for one `(ledgerId, accountId)` card, stored as a
     * device-local appearance preference. [CardPeelPreference.Missing] means no explicit choice so
     * callers apply `DEFAULT_CARD_PEEL_REVEALED`; [CardPeelPreference.Corrupted] means storage held
     * an unrecognized value and callers MUST fail closed to Covered. Intermediate drag progress is
     * never persisted. Default methods keep existing platform wiring, fakes and tests
     * source-compatible.
     */
    fun cardPeelPreference(
        ledgerId: String,
        accountId: String,
    ): CardPeelPreference = CardPeelPreference.Missing

    /**
     * Convenience Boolean view of [cardPeelPreference]: `null` only for a genuinely missing key,
     * while a corrupted stored token reads as `false` (fail closed to Covered).
     */
    fun cardPeelRevealed(
        ledgerId: String,
        accountId: String,
    ): Boolean? =
        when (val stored = cardPeelPreference(ledgerId, accountId)) {
            is CardPeelPreference.Valid -> stored.revealed
            CardPeelPreference.Corrupted -> false
            CardPeelPreference.Missing -> null
        }

    /**
     * Persists only the committed Covered/Revealed terminal state for the scoped card and reports
     * whether the commit was verified by reading back the stored value.
     */
    fun setCardPeelRevealed(
        ledgerId: String,
        accountId: String,
        revealed: Boolean,
    ): Boolean = false

    /**
     * Reduced-motion user preference (default off). Combined with the platform animation-scale
     * signal by [FeedbackPolicy]; buttons keep their static pressed state when active.
     */
    fun reducedMotion(): Boolean = false

    fun setReducedMotion(reduced: Boolean) {}

    /** Haptic confirmation preference (default on). No-op on platforms without haptics. */
    fun hapticFeedback(): Boolean = true

    fun setHapticFeedback(enabled: Boolean) {}

    /** Sound confirmation preference (default off). No-op on platforms without a sound channel. */
    fun soundFeedback(): Boolean = false

    fun setSoundFeedback(enabled: Boolean) {}

    /**
     * Opaque Insights dashboard layout (stable module keys, order and visibility only; never
     * amounts). `null` means no saved layout and resolves to the default module order. Default
     * methods keep existing platform wiring and fakes source-compatible.
     */
    fun dashboardLayout(): String? = null

    fun setDashboardLayout(encoded: String?) {}

    /**
     * B06-T08: durable ledger mountain-scene appearance (height/collapse encoded token). Null
     * means the default expanded scene. Default methods keep existing fakes source-compatible.
     */
    fun ledgerMountainAppearance(): String? = null

    fun setLedgerMountainAppearance(encoded: String?) {}

    /**
     * B10-T15 (B10-15-01): the Calendar offline atmosphere preference. It is stored under an
     * isolated appearance key and fails closed to [AmbientMode.Off] on null/unknown/corrupt
     * values. Default methods keep existing platform wiring and test fakes source-compatible.
     */
    fun ambientMode(): AmbientMode = AmbientMode.Off

    fun setAmbientMode(mode: AmbientMode) {}

    /** B16 (T18): local suggestions master switch (default on); device-local, never a backup fact. */
    fun suggestionsEnabled(): Boolean = true

    fun setSuggestionsEnabled(enabled: Boolean) {}

    /** B16 (T18): reduced-frequency mode keeps only critical local suggestions (default off). */
    fun suggestionReducedFrequency(): Boolean = false

    fun setSuggestionReducedFrequency(reduced: Boolean) {}
}

/** Result of a card-face preference write after authoritative read-back verification. */
enum class CardFaceCommitOutcome {
    ConfirmedSuccess,
    ConfirmedRolledBack,
    Uncertain,
}

/** Decoded device-local peel preference; distinguishes a never-written key from corrupted storage. */
sealed interface CardPeelPreference {
    data object Missing : CardPeelPreference

    data class Valid(
        val revealed: Boolean,
    ) : CardPeelPreference

    data object Corrupted : CardPeelPreference
}

/**
 * Shared commit/rollback state machine for card-face preference helpers. [writeStored] writes the
 * encoded value (or removes the key when null) and returns whether the storage operation reported
 * success; [readStored] must read authoritative storage, never an in-memory cache.
 */
fun commitCardFacePreference(
    encoded: String?,
    readStored: () -> String?,
    writeStored: (String?) -> Boolean,
): CardFaceCommitOutcome {
    val previous = runCatching { readStored() }.getOrElse { return CardFaceCommitOutcome.Uncertain }
    val committed =
        runCatching { writeStored(encoded) && readStored() == encoded }.getOrDefault(false)
    if (committed) return CardFaceCommitOutcome.ConfirmedSuccess
    val rolledBack =
        runCatching { writeStored(previous) && readStored() == previous }.getOrDefault(false)
    return if (rolledBack) CardFaceCommitOutcome.ConfirmedRolledBack else CardFaceCommitOutcome.Uncertain
}

/** Prefix for ledger-scoped card faces in the device-local appearance store. */
const val CARD_FACE_SCOPED_KEY_PREFIX: String = "card_face_scoped_v2_"

/** Prefix of the legacy unscoped card face keys (read-only compatibility path). */
const val CARD_FACE_LEGACY_KEY_PREFIX: String = "account_card_face_"

private const val FNV_OFFSET_BASIS_64: Long = -0x340d631b7bdddcdbL
private const val FNV_PRIME_64: Long = 0x100000001b3L

/** Stable 64-bit FNV-1a hex digest used to keep scoped preference keys short and collision safe. */
internal fun stableCardFaceKeyHash(input: String): String {
    var hash = FNV_OFFSET_BASIS_64
    for (byte in input.encodeToByteArray()) {
        hash = hash xor (byte.toLong() and 0xFFL)
        hash *= FNV_PRIME_64
    }
    return hash.toULong().toString(16).padStart(16, '0')
}

/**
 * Deterministic device-local preference key for one `(ledgerId, accountId)` pair. Hashing keeps the
 * key fixed-length (53 chars) so it also fits `java.util.prefs.Preferences`' 80-char key limit.
 */
fun cardFaceScopedPreferenceKey(
    ledgerId: String,
    accountId: String,
): String = CARD_FACE_SCOPED_KEY_PREFIX + stableCardFaceKeyHash(ledgerId) + "_" + stableCardFaceKeyHash(accountId)

/** Prefix for ledger- and account-scoped committed peel-film state in the device-local store. */
const val CARD_PEEL_SCOPED_KEY_PREFIX: String = "card_peel_scoped_v1_"

/** Stored token for a committed revealed card peel. */
const val CARD_PEEL_STORED_REVEALED: String = "revealed"

/** Stored token for a committed covered card peel. */
const val CARD_PEEL_STORED_COVERED: String = "covered"

/**
 * Deterministic device-local preference key for one `(ledgerId, accountId)` peel terminal state.
 * Its isolated prefix and salted hashes keep it collision-free with card faces and inside the
 * 80-character key limit of `java.util.prefs.Preferences`.
 */
fun cardPeelScopedPreferenceKey(
    ledgerId: String,
    accountId: String,
): String =
    CARD_PEEL_SCOPED_KEY_PREFIX +
        stableCardFaceKeyHash("peel-ledger:$ledgerId") +
        "_" +
        stableCardFaceKeyHash("peel-account:$accountId")

/** Encodes only the two committed terminal states; no intermediate progress is ever stored. */
fun encodeCardPeelStored(revealed: Boolean): String = if (revealed) CARD_PEEL_STORED_REVEALED else CARD_PEEL_STORED_COVERED

/** Decodes a stored terminal token without collapsing missing keys and corrupted values. */
fun decodeCardPeelStored(stored: String?): CardPeelPreference =
    when (stored) {
        null -> CardPeelPreference.Missing
        CARD_PEEL_STORED_REVEALED -> CardPeelPreference.Valid(true)
        CARD_PEEL_STORED_COVERED -> CardPeelPreference.Valid(false)
        else -> CardPeelPreference.Corrupted
    }

/**
 * The process-local default: no disk, no platform. The desktop root and every test keep it, so their
 * appearance stays "follow the system / no masking" without wiring anything.
 */
class InMemoryAppearancePreferences(
    appearance: AppearanceMode = AppearanceMode.FollowSystem,
    amountMasked: Boolean = false,
    stylePreset: UiStylePreset = UiStylePreset.IOS,
    reducedMotion: Boolean = false,
    hapticFeedback: Boolean = true,
    soundFeedback: Boolean = false,
    dashboardLayout: String? = null,
    ambientMode: AmbientMode = AmbientMode.Off,
    suggestionsEnabled: Boolean = true,
    suggestionReducedFrequency: Boolean = false,
) : AppearancePreferences {
    // Snapshot state, not plain fields (D-374 决定 11): a settings surface reads these through the port
    // inside composition, so a setter must invalidate the reader.
    private var appearanceMode: AppearanceMode by mutableStateOf(appearance)
    private var masked: Boolean by mutableStateOf(amountMasked)
    private var stylePresetValue: UiStylePreset by mutableStateOf(resolveUnifiedTheme(stylePreset))
    private var reducedMotionValue: Boolean by mutableStateOf(reducedMotion)
    private var hapticFeedbackValue: Boolean by mutableStateOf(hapticFeedback)
    private var soundFeedbackValue: Boolean by mutableStateOf(soundFeedback)
    private var dashboardLayoutValue: String? by mutableStateOf(dashboardLayout)
    private val cardFaces = mutableStateMapOf<String, String>()
    private var mountainAppearanceEncoded: String? by mutableStateOf(null)
    private val scopedCardFaces = mutableStateMapOf<String, String>()
    private var ambientModeValue: AmbientMode by mutableStateOf(ambientMode)
    private var suggestionsEnabledValue: Boolean by mutableStateOf(suggestionsEnabled)
    private var suggestionReducedFrequencyValue: Boolean by mutableStateOf(suggestionReducedFrequency)
    private val scopedCardPeel = mutableStateMapOf<String, Boolean>()

    override fun appearance(): AppearanceMode = appearanceMode

    override fun setAppearance(appearance: AppearanceMode) {
        appearanceMode = appearance
    }

    override fun amountMasked(): Boolean = masked

    override fun setAmountMasked(masked: Boolean) {
        this.masked = masked
    }

    override fun stylePreset(): UiStylePreset = resolveUnifiedTheme(stylePresetValue)

    override fun setStylePreset(preset: UiStylePreset) {
        stylePresetValue = resolveUnifiedTheme(preset)
    }

    override fun reducedMotion(): Boolean = reducedMotionValue

    override fun setReducedMotion(reduced: Boolean) {
        reducedMotionValue = reduced
    }

    override fun hapticFeedback(): Boolean = hapticFeedbackValue

    override fun setHapticFeedback(enabled: Boolean) {
        hapticFeedbackValue = enabled
    }

    override fun soundFeedback(): Boolean = soundFeedbackValue

    override fun setSoundFeedback(enabled: Boolean) {
        soundFeedbackValue = enabled
    }

    override fun dashboardLayout(): String? = dashboardLayoutValue

    override fun setDashboardLayout(encoded: String?) {
        dashboardLayoutValue = encoded
    }

    override fun ledgerMountainAppearance(): String? = mountainAppearanceEncoded

    override fun setLedgerMountainAppearance(encoded: String?) {
        mountainAppearanceEncoded = encoded
    }

    override fun ambientMode(): AmbientMode = ambientModeValue

    override fun setAmbientMode(mode: AmbientMode) {
        ambientModeValue = mode
    }

    override fun suggestionsEnabled(): Boolean = suggestionsEnabledValue

    override fun setSuggestionsEnabled(enabled: Boolean) {
        suggestionsEnabledValue = enabled
    }

    override fun suggestionReducedFrequency(): Boolean = suggestionReducedFrequencyValue

    override fun setSuggestionReducedFrequency(reduced: Boolean) {
        suggestionReducedFrequencyValue = reduced
    }

    override fun accountCardFace(accountId: String): String? = cardFaces[accountId]

    override fun setAccountCardFace(
        accountId: String,
        encoded: String?,
    ): Boolean {
        if (encoded == null) {
            cardFaces.remove(accountId)
        } else {
            cardFaces[accountId] = encoded
        }
        return cardFaces[accountId] == encoded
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
    ): Boolean {
        if (ledgerId.isBlank() || accountId.isBlank()) return false
        val key = cardFaceScopedPreferenceKey(ledgerId, accountId)
        if (encoded == null) {
            scopedCardFaces.remove(key)
        } else {
            scopedCardFaces[key] = encoded
        }
        return scopedCardFaces[key] == encoded
    }

    override fun cardPeelPreference(
        ledgerId: String,
        accountId: String,
    ): CardPeelPreference {
        if (ledgerId.isBlank() || accountId.isBlank()) return CardPeelPreference.Missing
        val stored = scopedCardPeel[cardPeelScopedPreferenceKey(ledgerId, accountId)] ?: return CardPeelPreference.Missing
        return CardPeelPreference.Valid(stored)
    }

    override fun setCardPeelRevealed(
        ledgerId: String,
        accountId: String,
        revealed: Boolean,
    ): Boolean {
        if (ledgerId.isBlank() || accountId.isBlank()) return false
        val key = cardPeelScopedPreferenceKey(ledgerId, accountId)
        scopedCardPeel[key] = revealed
        return scopedCardPeel[key] == revealed
    }
}

/**
 * The appearance port in force (spec §3.6: the state is hoisted to the platform root and shared through
 * a composition local). The default is a fresh in-memory instance, so an un-wired composition (the
 * desktop root, every test) still renders and the settings surface can write without a null check.
 */
val LocalAppearancePreferences = staticCompositionLocalOf<AppearancePreferences> { InMemoryAppearancePreferences() }

/** The resolved appearance mode in force: the Ready-before startup screen and the main surface share it. */
val LocalAppearanceMode = staticCompositionLocalOf { AppearanceMode.FollowSystem }

/**
 * The Quiet Ledger 2.0 style preset in force. The theme bridge provides the resolved preset so any
 * shell composable can read the active style without reaching back into the preference port.
 */
val LocalUiStylePreset = staticCompositionLocalOf { UiStylePreset.IOS }

/**
 * Whether the resolved appearance is dark (spec §3.6): an explicit choice overrides the platform fact,
 * `FollowSystem` delegates to it. Pure, so the theme's dark decision is the one asserted decision.
 */
fun resolveDarkMode(
    appearance: AppearanceMode,
    systemDark: Boolean,
): Boolean =
    when (appearance) {
        AppearanceMode.FollowSystem -> systemDark
        AppearanceMode.Light -> false
        AppearanceMode.Dark -> true
    }

/** The platform dark fact, resolved through the user's appearance choice. */
@Composable
fun isDarkAppearance(appearance: AppearanceMode): Boolean = resolveDarkMode(appearance, isSystemInDarkTheme())
