package com.unifiedledger.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.unifiedledger.ui.theme.glass.HigGlassLevel

/**
 * §3.6 外观三项的第一项：跟随系统 / 浅 / 深。`FollowSystem` 是默认值，也是持久化读不到有效值时
 * 的回退值（fail-closed：不认得的存储值一律回到跟随系统，不猜测用户意图）。
 */
enum class AppearanceMode {
    FollowSystem,
    Light,
    Dark,
}

/**
 * The settings port of spec §3.6 (D-374 item 11): appearance, amount masking and the glass level,
 * read and written through one interface so the composition root owns the only copy of the state.
 *
 * S1 wires the port and the state only. Amount masking changes no screen render yet (S2 wires it into
 * the amount renderer); nothing here may ever change a stored amount, an export, a log line or the
 * semantics tree — masking is display-only by contract.
 */
interface AppearancePreferences {
    fun appearance(): AppearanceMode

    fun setAppearance(appearance: AppearanceMode)

    fun amountMasked(): Boolean

    fun setAmountMasked(masked: Boolean)

    fun glassLevel(): HigGlassLevel

    fun setGlassLevel(level: HigGlassLevel)
}

/**
 * The process-local default: no disk, no platform. The desktop root and every test keep it, so their
 * appearance stays "follow the system / no masking / default level" without wiring anything.
 */
class InMemoryAppearancePreferences(
    appearance: AppearanceMode = AppearanceMode.FollowSystem,
    amountMasked: Boolean = false,
    glassLevel: HigGlassLevel = HigGlassLevel.Default,
) : AppearancePreferences {
    // Snapshot state, not plain fields (D-374 决定 11): a settings surface reads these through the port
    // inside composition, so a setter must invalidate the reader. S1 wires no reader yet; keeping the
    // port observable now is what lets S2's settings page bind to it without a second state layer.
    private var appearanceMode: AppearanceMode by mutableStateOf(appearance)
    private var masked: Boolean by mutableStateOf(amountMasked)
    private var level: HigGlassLevel by mutableStateOf(glassLevel)

    override fun appearance(): AppearanceMode = appearanceMode

    override fun setAppearance(appearance: AppearanceMode) {
        appearanceMode = appearance
    }

    override fun amountMasked(): Boolean = masked

    override fun setAmountMasked(masked: Boolean) {
        this.masked = masked
    }

    override fun glassLevel(): HigGlassLevel = level

    override fun setGlassLevel(level: HigGlassLevel) {
        this.level = level
    }
}

/**
 * The appearance port in force (spec §3.6: the state is hoisted to the platform root and shared through
 * a composition local). The default is a fresh in-memory instance, so an un-wired composition (the
 * desktop root, every test) still renders and the S2 settings surface can write without a null check.
 */
val LocalAppearancePreferences = staticCompositionLocalOf<AppearancePreferences> { InMemoryAppearancePreferences() }

/** The resolved appearance mode in force: the Ready-before startup screen and the main surface share it. */
val LocalAppearanceMode = staticCompositionLocalOf { AppearanceMode.FollowSystem }

/**
 * The glass level in force (spec §3.6/§7.1). The theme wrapper reads it when it builds the HIG token
 * instance; the platform root reads the persisted value into it once at startup.
 */
val LocalHigGlassLevel = staticCompositionLocalOf { HigGlassLevel.Default }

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
