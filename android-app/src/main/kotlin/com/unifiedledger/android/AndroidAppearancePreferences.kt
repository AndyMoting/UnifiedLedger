package com.unifiedledger.android

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.ui.AppearanceMode
import com.unifiedledger.ui.AppearancePreferences
import com.unifiedledger.ui.theme.glass.HigGlassLevel

/**
 * The Android implementation of the spec §3.6 settings port (D-374 决定 11): its OWN
 * `SharedPreferences` file, so the appearance settings can never collide with, or be wiped by, the
 * ledger's own storage. The three values are read synchronously ONCE at construction — the
 * composition root creates this instance once per composition and every later read is a snapshot-state
 * read — and each setter updates the state and writes through asynchronously.
 *
 * The values are snapshot state, so a settings surface reading them inside composition recomposes when
 * a setter changes one; this is what keeps the port observable without a second state layer (D-374
 * 决定 11).
 *
 * Fail-closed: an unknown or missing stored value resolves to the documented default (follow the
 * system / no masking / default glass level) instead of guessing, and a write failure cannot leave the
 * in-memory value ahead of the persisted one in a way that changes an amount — masking is display-only
 * by contract.
 */
class AndroidAppearancePreferences(
    context: Context,
) : AppearancePreferences {
    private val store: SharedPreferences =
        context.applicationContext.getSharedPreferences(STORE_NAME, Context.MODE_PRIVATE)
    private var appearanceMode: AppearanceMode by mutableStateOf(readAppearanceMode(store.getString(KEY_APPEARANCE, null)))
    private var masked: Boolean by mutableStateOf(store.getBoolean(KEY_AMOUNT_MASKED, false))
    private var level: HigGlassLevel by mutableStateOf(readGlassLevel(store.getString(KEY_GLASS_LEVEL, null)))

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

    override fun glassLevel(): HigGlassLevel = level

    override fun setGlassLevel(level: HigGlassLevel) {
        this.level = level
        store.edit().putString(KEY_GLASS_LEVEL, level.name).apply()
    }

    private fun readAppearanceMode(stored: String?): AppearanceMode =
        AppearanceMode.entries.firstOrNull { it.name == stored } ?: AppearanceMode.FollowSystem

    private fun readGlassLevel(stored: String?): HigGlassLevel =
        HigGlassLevel.entries.firstOrNull { it.name == stored } ?: HigGlassLevel.Default

    private companion object {
        /** 独立文件（spec §3.6），不与账本存储共用. */
        const val STORE_NAME: String = "unifiedledger.appearance"
        const val KEY_APPEARANCE: String = "appearance.mode"
        const val KEY_AMOUNT_MASKED: String = "appearance.amountMasked"
        const val KEY_GLASS_LEVEL: String = "appearance.glassLevel"
    }
}
