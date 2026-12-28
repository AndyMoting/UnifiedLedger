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
import com.unifiedledger.ui.LocalFeedbackPolicy
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.theme.DarkLedgerTheme
import ui.feice.mochi.basic.MochiHorizontalDivider

internal const val DARK_APPEARANCE_SECTION_TITLE: String = "外观"
internal const val DARK_APPEARANCE_FOLLOW_SYSTEM: String = "跟随系统"
internal const val DARK_APPEARANCE_LIGHT: String = "浅色"
internal const val DARK_APPEARANCE_DARK: String = "深色"
internal const val DARK_STYLE_IOS: String = "iOS"
internal const val DARK_STYLE_DEFAULT: String = "默认"
internal const val DARK_STYLE_NOTHING: String = "Nothing"
internal const val DARK_PRIVACY_SECTION_TITLE: String = "金额隐私遮罩"
internal const val DARK_PRIVACY_SECTION_SUBTITLE: String = "隐藏所有金额数字，仅保留符号与币种"
internal const val DARK_FEEDBACK_SECTION_TITLE: String = "动态与反馈"
internal const val DARK_REDUCED_MOTION_TITLE: String = "减弱动态效果"
internal const val DARK_REDUCED_MOTION_SUBTITLE: String = "关闭弹簧与金额滚动，按下仍保留清晰的静态按压反馈"
internal const val DARK_HAPTIC_FEEDBACK_TITLE: String = "触觉反馈"
internal const val DARK_HAPTIC_FEEDBACK_SUBTITLE: String = "操作确认时轻触反馈，设备不支持时自动忽略"
internal const val DARK_SOUND_FEEDBACK_TITLE: String = "声音反馈"
internal const val DARK_SOUND_FEEDBACK_SUBTITLE: String = "操作确认时播放轻提示音，默认关闭"
internal const val DARK_SOUND_FEEDBACK_UNAVAILABLE_SUBTITLE: String = "当前版本暂未支持提示音播放"

internal data class DarkSoundFeedbackControl(
    val available: Boolean,
    val checked: Boolean,
    val subtitle: String,
)

/** Unavailable platforms show a disabled unchecked switch without erasing the stored preference. */
internal fun darkSoundFeedbackControl(
    soundAvailable: Boolean,
    soundFeedbackEnabled: Boolean,
): DarkSoundFeedbackControl =
    if (soundAvailable) {
        DarkSoundFeedbackControl(
            available = true,
            checked = soundFeedbackEnabled,
            subtitle = DARK_SOUND_FEEDBACK_SUBTITLE,
        )
    } else {
        DarkSoundFeedbackControl(
            available = false,
            checked = false,
            subtitle = DARK_SOUND_FEEDBACK_UNAVAILABLE_SUBTITLE,
        )
    }

/** The three appearance choices in the spec's frozen order (FollowSystem first). */
internal val DARK_APPEARANCE_MODES: List<AppearanceMode> =
    listOf(AppearanceMode.FollowSystem, AppearanceMode.Light, AppearanceMode.Dark)

internal val DARK_APPEARANCE_LABELS: List<String> =
    listOf(DARK_APPEARANCE_FOLLOW_SYSTEM, DARK_APPEARANCE_LIGHT, DARK_APPEARANCE_DARK)

internal fun darkAppearanceLabel(mode: AppearanceMode): String =
    when (mode) {
        AppearanceMode.FollowSystem -> DARK_APPEARANCE_FOLLOW_SYSTEM
        AppearanceMode.Light -> DARK_APPEARANCE_LIGHT
        AppearanceMode.Dark -> DARK_APPEARANCE_DARK
    }

internal fun darkAppearanceModeIndex(mode: AppearanceMode): Int = DARK_APPEARANCE_MODES.indexOf(mode).coerceAtLeast(0)

/** Human-readable label for the single unified style; there is no style switcher in the settings UI. */
internal fun darkStylePresetLabel(preset: UiStylePreset): String =
    when (preset) {
        UiStylePreset.IOS -> DARK_STYLE_IOS
        UiStylePreset.DEFAULT -> DARK_STYLE_DEFAULT
        UiStylePreset.NOTHING -> DARK_STYLE_NOTHING
    }

/** The one write the segmented card performs against the appearance port. */
internal fun applyDarkAppearanceSelection(
    preferences: AppearancePreferences,
    mode: AppearanceMode,
) {
    preferences.setAppearance(mode)
}

/**
 * The dark-shell appearance card: a borderless tonal card with one focused three-way appearance
 * selector (follow system / light / dark), the amount privacy switch and the reduced-motion,
 * haptic and sound feedback switches. The unified Mochi iOS theme has no style picker. The port
 * owns the truth (a snapshot read triggers recomposition); the card never keeps a second copy of
 * any selection, and every interaction writes through the port.
 */
@Composable
internal fun DarkAppearanceSection(
    modifier: Modifier = Modifier,
    preferences: AppearancePreferences = LocalAppearancePreferences.current,
) {
    val colors = DarkLedgerTheme.colors
    val textStyles = DarkLedgerTheme.textStyles
    val selectedMode = preferences.appearance()
    val masked = preferences.amountMasked()
    val reducedMotion = preferences.reducedMotion()
    val hapticFeedback = preferences.hapticFeedback()
    val soundFeedback = preferences.soundFeedback()
    val soundControl = darkSoundFeedbackControl(LocalFeedbackPolicy.current.soundAvailable, soundFeedback)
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
        DarkAppearanceSwitchRow(
            title = DARK_PRIVACY_SECTION_TITLE,
            subtitle = DARK_PRIVACY_SECTION_SUBTITLE,
            checked = masked,
            onCheckedChange = { preferences.setAmountMasked(it) },
        )
        MochiHorizontalDivider(color = colors.line)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = DARK_FEEDBACK_SECTION_TITLE,
                color = colors.muted,
                style = textStyles.titleSmall,
            )
            DarkAppearanceSwitchRow(
                title = DARK_REDUCED_MOTION_TITLE,
                subtitle = DARK_REDUCED_MOTION_SUBTITLE,
                checked = reducedMotion,
                onCheckedChange = { preferences.setReducedMotion(it) },
            )
            DarkAppearanceSwitchRow(
                title = DARK_HAPTIC_FEEDBACK_TITLE,
                subtitle = DARK_HAPTIC_FEEDBACK_SUBTITLE,
                checked = hapticFeedback,
                onCheckedChange = { preferences.setHapticFeedback(it) },
            )
            DarkAppearanceSwitchRow(
                title = DARK_SOUND_FEEDBACK_TITLE,
                subtitle = soundControl.subtitle,
                checked = soundControl.checked,
                enabled = soundControl.available,
                onCheckedChange =
                    if (soundControl.available) {
                        { enabled -> preferences.setSoundFeedback(enabled) }
                    } else {
                        null
                    },
            )
        }
        MochiHorizontalDivider(color = colors.line)
        CalendarAmbientSettingsSection(preferences = preferences)
    }
}

@Composable
private fun DarkAppearanceSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    enabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    val textStyles = DarkLedgerTheme.textStyles
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                color = if (enabled) colors.ink else colors.muted,
                style = textStyles.titleMedium,
            )
            Text(
                text = subtitle,
                color = colors.muted,
                style = textStyles.bodySmall,
            )
        }
        QuietSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}
