package com.unifiedledger.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
 * The settings port of spec §3.6 (D-374 item 11): appearance and amount masking, read and written
 * through one interface so the composition root owns the only copy of the state.
 *
 * 2026-12-11 界面修订（计划 D14）：玻璃档位不再是一项设置，玻璃效果固定。
 *
 * Amount masking is display-only by contract: nothing here may ever change a stored amount, an export,
 * a log line or the semantics tree.
 */
interface AppearancePreferences {
    fun appearance(): AppearanceMode

    fun setAppearance(appearance: AppearanceMode)

    fun amountMasked(): Boolean

    fun setAmountMasked(masked: Boolean)
}

/**
 * The process-local default: no disk, no platform. The desktop root and every test keep it, so their
 * appearance stays "follow the system / no masking" without wiring anything.
 */
class InMemoryAppearancePreferences(
    appearance: AppearanceMode = AppearanceMode.FollowSystem,
    amountMasked: Boolean = false,
) : AppearancePreferences {
    // Snapshot state, not plain fields (D-374 决定 11): a settings surface reads these through the port
    // inside composition, so a setter must invalidate the reader.
    private var appearanceMode: AppearanceMode by mutableStateOf(appearance)
    private var masked: Boolean by mutableStateOf(amountMasked)

    override fun appearance(): AppearanceMode = appearanceMode

    override fun setAppearance(appearance: AppearanceMode) {
        appearanceMode = appearance
    }

    override fun amountMasked(): Boolean = masked

    override fun setAmountMasked(masked: Boolean) {
        this.masked = masked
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
