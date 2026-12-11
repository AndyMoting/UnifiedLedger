package com.unifiedledger.ui.hig.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.unifiedledger.ui.AppearanceMode
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.components.hig.HigGroupedList
import com.unifiedledger.ui.components.hig.HigSegmented
import com.unifiedledger.ui.components.hig.HigSwitchRow
import com.unifiedledger.ui.components.hig.HigTopBar
import com.unifiedledger.ui.theme.LocalUiTokens

/** §10.7 设置页标题. */
internal const val HIG_SETTINGS_TITLE: String = "外观与显示"

/** §10.7 分段项（跟随系统 / 浅 / 深），顺序即 [AppearanceMode] 的声明顺序. */
internal const val HIG_SETTINGS_APPEARANCE_FOLLOW_SYSTEM: String = "跟随系统"
internal const val HIG_SETTINGS_APPEARANCE_LIGHT: String = "浅"
internal const val HIG_SETTINGS_APPEARANCE_DARK: String = "深"

/** §9.18 开关行的文案. */
internal const val HIG_SETTINGS_AMOUNT_MASK_LABEL: String = "金额掩码"

/** D-S2-8：掩码是显示机制，副标题必须说明它不改数据. */
internal const val HIG_SETTINGS_AMOUNT_MASK_SUBTITLE: String =
    "金额以圆点代替显示；不改变已记录的金额、导出与复制文本。"

/** §10.7 的三项分段选项文案. */
internal val HIG_APPEARANCE_MODE_LABELS: List<String> =
    listOf(
        HIG_SETTINGS_APPEARANCE_FOLLOW_SYSTEM,
        HIG_SETTINGS_APPEARANCE_LIGHT,
        HIG_SETTINGS_APPEARANCE_DARK,
    )

/** The §10.7 appearance order, so the segmented index and the enum never drift apart. */
internal val HIG_APPEARANCE_MODES: List<AppearanceMode> =
    listOf(AppearanceMode.FollowSystem, AppearanceMode.Light, AppearanceMode.Dark)

/** The segmented index of one appearance mode (§10.7). */
internal fun higAppearanceModeIndex(mode: AppearanceMode): Int = HIG_APPEARANCE_MODES.indexOf(mode).coerceAtLeast(0)

/**
 * The §10.7 settings page (`外观与显示`), a HIG push-in surface (D-S2-3/D-S2-4).
 *
 * Two settings and nothing else:
 * 1. the appearance segmented control (跟随系统 / 浅 / 深) — §10.7's first row;
 * 2. the `金额掩码` switch with its display-only explanation (D-S2-8: masking never changes a stored
 *    amount, an export or copied text).
 *
 * 2026-12-11 界面修订（计划 D14）：玻璃档位六档选择删掉，玻璃效果固定，设备不支持时自动退回实色。
 *
 * **Where the truth lives (§3.6; D-S2-4):** the page READS the [com.unifiedledger.ui.AppearancePreferences]
 * port through [LocalAppearancePreferences] and renders what the port reports; it never keeps a second
 * copy of the values in composition state. Clicking reports the intent to the host
 * ([onSelectAppearanceMode] / [onToggleAmountMask], which the host dispatches as the settings events and
 * writes into the same port), so a re-read after the write is what makes the page — and the theme above
 * it — reflect the change.
 *
 * The page is reachable only under the HIG design family: the P8 drawer keeps its frozen rows and
 * never offers an `外观与显示` entry.
 */
@Composable
fun HigSettingsScreen(
    onBack: () -> Unit,
    onSelectAppearanceMode: (AppearanceMode) -> Unit,
    onToggleAmountMask: () -> Unit,
    modifier: Modifier = Modifier,
    // P2-5 (§9.1): the pushed page's back label is the tab it was pushed from; the host passes
    // `higShellBackLabel(current.selectedTab)` and the default keeps every pre-P2-5 call site (and a
    // page opened from the HOME shell) rendering `‹ 首页`.
    backLabel: String = "首页",
) {
    val tokens = LocalUiTokens.current
    val preferences = LocalAppearancePreferences.current
    val appearanceMode = preferences.appearance()
    val amountMasked = preferences.amountMasked()
    Column(modifier.fillMaxSize().background(tokens.grouped)) {
        HigTopBar(
            title = HIG_SETTINGS_TITLE,
            inline = true,
            onBack = onBack,
            backLabel = backLabel,
        )
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = tokens.spacing.s16),
        ) {
            HigSectionCaption(HIG_SETTINGS_APPEARANCE_SECTION)
            HigGroupedList {
                Box(Modifier.padding(tokens.spacing.s16)) {
                    HigSegmented(
                        items = HIG_APPEARANCE_MODE_LABELS,
                        selectedIndex = higAppearanceModeIndex(appearanceMode),
                        onSelect = { index -> HIG_APPEARANCE_MODES.getOrNull(index)?.let(onSelectAppearanceMode) },
                    )
                }
            }
            HigSectionCaption(HIG_SETTINGS_DISPLAY_SECTION)
            HigGroupedList {
                HigSwitchRow(
                    label = HIG_SETTINGS_AMOUNT_MASK_LABEL,
                    subtitle = HIG_SETTINGS_AMOUNT_MASK_SUBTITLE,
                    checked = amountMasked,
                    onCheckedChange = { onToggleAmountMask() },
                )
            }
        }
    }
}

/** §10.7 分节标题：外观. */
internal const val HIG_SETTINGS_APPEARANCE_SECTION: String = "外观"

/** §10.7 分节标题：显示. */
internal const val HIG_SETTINGS_DISPLAY_SECTION: String = "显示"

/** One §6.1-ish section caption: `caption1 label2`, inset like the page's groups. */
@Composable
private fun HigSectionCaption(text: String) {
    val tokens = LocalUiTokens.current
    Text(
        text = text,
        style = tokens.type.caption1,
        color = tokens.label2,
        modifier = Modifier.padding(start = tokens.spacing.s16, top = tokens.spacing.s16, bottom = tokens.spacing.s4),
    )
}
