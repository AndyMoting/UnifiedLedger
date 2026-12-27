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
    ) {}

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

    override fun accountCardFace(accountId: String): String? = cardFaces[accountId]

    override fun setAccountCardFace(
        accountId: String,
        encoded: String?,
    ) {
        if (encoded == null) {
            cardFaces.remove(accountId)
        } else {
            cardFaces[accountId] = encoded
        }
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
