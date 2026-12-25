package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.AppearanceMode
import com.unifiedledger.ui.AppearancePreferences
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.theme.DarkLedgerTheme
import ui.feice.mochi.basic.MochiHorizontalDivider

internal const val DARK_APPEARANCE_SECTION_TITLE: String = "外观"
internal const val DARK_APPEARANCE_FOLLOW_SYSTEM: String = "跟随系统"
internal const val DARK_APPEARANCE_LIGHT: String = "浅色"
internal const val DARK_APPEARANCE_DARK: String = "深色"
internal const val DARK_STYLE_SECTION_TITLE: String = "界面风格"
internal const val DARK_STYLE_IOS: String = "iOS"
internal const val DARK_STYLE_DEFAULT: String = "默认"
internal const val DARK_STYLE_NOTHING: String = "Nothing"
internal const val DARK_PRIVACY_SECTION_TITLE: String = "金额隐私遮罩"
internal const val DARK_PRIVACY_SECTION_SUBTITLE: String = "隐藏所有金额数字，仅保留符号与币种"

/** The three appearance choices in the spec's frozen order (FollowSystem first). */
internal val DARK_APPEARANCE_MODES: List<AppearanceMode> =
    listOf(AppearanceMode.FollowSystem, AppearanceMode.Light, AppearanceMode.Dark)

internal val DARK_APPEARANCE_LABELS: List<String> =
    listOf(DARK_APPEARANCE_FOLLOW_SYSTEM, DARK_APPEARANCE_LIGHT, DARK_APPEARANCE_DARK)

/** The three Quiet Ledger 2.0 style presets, default (iOS) first. */
internal val DARK_STYLE_PRESETS: List<UiStylePreset> =
    listOf(UiStylePreset.IOS, UiStylePreset.DEFAULT, UiStylePreset.NOTHING)

internal val DARK_STYLE_LABELS: List<String> =
    listOf(DARK_STYLE_IOS, DARK_STYLE_DEFAULT, DARK_STYLE_NOTHING)

internal fun darkAppearanceLabel(mode: AppearanceMode): String =
    when (mode) {
        AppearanceMode.FollowSystem -> DARK_APPEARANCE_FOLLOW_SYSTEM
        AppearanceMode.Light -> DARK_APPEARANCE_LIGHT
        AppearanceMode.Dark -> DARK_APPEARANCE_DARK
    }

internal fun darkAppearanceModeIndex(mode: AppearanceMode): Int = DARK_APPEARANCE_MODES.indexOf(mode).coerceAtLeast(0)

internal fun darkStylePresetLabel(preset: UiStylePreset): String =
    when (preset) {
        UiStylePreset.IOS -> DARK_STYLE_IOS
        UiStylePreset.DEFAULT -> DARK_STYLE_DEFAULT
        UiStylePreset.NOTHING -> DARK_STYLE_NOTHING
    }

internal fun darkStylePresetIndex(preset: UiStylePreset): Int =
    DARK_STYLE_PRESETS.indexOf(preset).coerceAtLeast(0)

/** The one write the segmented card performs against the appearance port. */
internal fun applyDarkAppearanceSelection(
    preferences: AppearancePreferences,
    mode: AppearanceMode,
) {
    preferences.setAppearance(mode)
}

/** The one write the style selector performs against the appearance port. */
internal fun applyDarkStylePresetSelection(
    preferences: AppearancePreferences,
    preset: UiStylePreset,
) {
    preferences.setStylePreset(preset)
}

/**
 * The dark-shell appearance card: a borderless tonal card with two three-way segmented choices
 * backed by [LocalAppearancePreferences] — the Quiet Ledger 2.0 interface style preset and the
 * light/dark appearance mode, plus the amount privacy switch. The port owns the truth (a snapshot
 * read triggers recomposition); the card never keeps a second copy of the selection, and every
 * interaction writes through the port.
 */
@Composable
internal fun DarkAppearanceSection(
    modifier: Modifier = Modifier,
    preferences: AppearancePreferences = LocalAppearancePreferences.current,
) {
    val colors = DarkLedgerTheme.colors
    val textStyles = DarkLedgerTheme.textStyles
    val selectedMode = preferences.appearance()
    val selectedPreset = preferences.stylePreset()
    val masked = preferences.amountMasked()
    QuietTonalCard(modifier = modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = DARK_APPEARANCE_SECTION_TITLE,
                color = colors.muted,
                style = textStyles.titleSmall,
            )
            QuietSegmentedSelector(
                items = DARK_APPEARANCE_LABELS,
                selectedIndex = darkAppearanceModeIndex(selectedMode),
                onSelect = { index ->
                    DARK_APPEARANCE_MODES.getOrNull(index)?.let { mode ->
                        applyDarkAppearanceSelection(preferences, mode)
                    }
                },
            )
        }
        MochiHorizontalDivider(color = colors.line)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = DARK_STYLE_SECTION_TITLE,
                color = colors.muted,
                style = textStyles.titleSmall,
            )
            QuietSegmentedSelector(
                items = DARK_STYLE_LABELS,
                selectedIndex = darkStylePresetIndex(selectedPreset),
                onSelect = { index ->
                    DARK_STYLE_PRESETS.getOrNull(index)?.let { preset ->
                        applyDarkStylePresetSelection(preferences, preset)
                    }
                },
            )
        }
        MochiHorizontalDivider(color = colors.line)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = DARK_PRIVACY_SECTION_TITLE,
                    color = colors.ink,
                    style = textStyles.titleMedium,
                )
                Text(
                    text = DARK_PRIVACY_SECTION_SUBTITLE,
                    color = colors.muted,
                    style = textStyles.bodySmall,
                )
            }
            QuietSwitch(
                checked = masked,
                onCheckedChange = { preferences.setAmountMasked(it) },
            )
        }
    }
}
