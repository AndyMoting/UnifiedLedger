package com.unifiedledger.ui.hig.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import com.unifiedledger.ui.AppearanceMode
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.components.hig.HigGroupedList
import com.unifiedledger.ui.components.hig.HigRow
import com.unifiedledger.ui.components.hig.HigSegmented
import com.unifiedledger.ui.components.hig.HigSwitchRow
import com.unifiedledger.ui.components.hig.HigTopBar
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.glass.HigGlassLevel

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

/** §7.1：五档个性化 + 独立的无障碍实色回退. */
internal const val HIG_SETTINGS_GLASS_EXPLANATION: String =
    "玻璃的五档是个人化设置；实色是独立的无障碍回退，等同于系统的「减少透明度」。"

/** §7.1 六档玻璃的显示名，顺序即 [HigGlassLevel] 的声明顺序. */
internal fun higGlassLevelLabel(level: HigGlassLevel): String =
    when (level) {
        HigGlassLevel.Ultra -> "超清"
        HigGlassLevel.Clear -> "清透"
        HigGlassLevel.Default -> "默认"
        HigGlassLevel.Tinted -> "加深"
        HigGlassLevel.Fully -> "全加深"
        HigGlassLevel.Solid -> "实色"
    }

/**
 * §7.1/§13: the one projection behind the six glass rows' radio semantics — the row whose `selected`
 * state is `true` is exactly the level the appearance port reports. Pure, so the single-choice state
 * behind the TalkBack announcement is asserted without a composition (P2-7).
 */
internal fun higGlassLevelChecked(
    level: HigGlassLevel,
    selectedLevel: HigGlassLevel,
): Boolean = level == selectedLevel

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
 * Three settings and nothing else:
 * 1. the appearance segmented control (跟随系统 / 浅 / 深) — §10.7's first row;
 * 2. the `金额掩码` switch with its display-only explanation (D-S2-8: masking never changes a stored
 *    amount, an export or copied text);
 * 3. the six glass levels (超清 / 清透 / 默认 / 加深 / 全加深 / 实色) as a checked single-choice list,
 *    followed by §7.1's note that the five personalization levels and the accessibility `实色` fallback
 *    are two separate things.
 *
 * **Where the truth lives (§3.6; D-S2-4):** the page READS the [com.unifiedledger.ui.AppearancePreferences]
 * port through [LocalAppearancePreferences] and renders what the port reports; it never keeps a second
 * copy of the three values in composition state. Clicking reports the intent to the host
 * ([onSelectAppearanceMode] / [onToggleAmountMask] / [onSelectGlassLevel], which the host dispatches as
 * the three settings events and writes into the same port), so a re-read after the write is what makes
 * the page — and the theme above it — reflect the change.
 *
 * The page is reachable only under the HIG design family: the P8 drawer keeps its frozen rows and
 * never offers an `外观与显示` entry.
 */
@Composable
fun HigSettingsScreen(
    onBack: () -> Unit,
    onSelectAppearanceMode: (AppearanceMode) -> Unit,
    onToggleAmountMask: () -> Unit,
    onSelectGlassLevel: (HigGlassLevel) -> Unit,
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
    val glassLevel = preferences.glassLevel()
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
            HigSectionCaption(HIG_SETTINGS_GLASS_SECTION)
            // P2-7 (§13/TalkBack): the six glass rows are ONE single-choice group. The container
            // publishes `selectableGroup()`, each row a radio `selected` state via
            // `HigRow(selectionRole = Role.RadioButton)`, and the checked row is the one projection
            // `higGlassLevelChecked` names — so TalkBack announces "已选中" and never has to infer the
            // choice from the check glyph alone.
            HigGroupedList(Modifier.selectableGroup()) {
                HigGlassLevel.entries.forEachIndexed { index, level ->
                    HigRow(
                        title = higGlassLevelLabel(level),
                        checked = higGlassLevelChecked(level, glassLevel),
                        enabled = true,
                        selectionRole = Role.RadioButton,
                        showDivider = index != HigGlassLevel.entries.lastIndex,
                        onClick = { onSelectGlassLevel(level) },
                    )
                }
            }
            Text(
                text = HIG_SETTINGS_GLASS_EXPLANATION,
                style = tokens.type.footnote,
                color = tokens.label2,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8),
            )
        }
    }
}

/** §10.7 分节标题：外观. */
internal const val HIG_SETTINGS_APPEARANCE_SECTION: String = "外观"

/** §10.7 分节标题：显示. */
internal const val HIG_SETTINGS_DISPLAY_SECTION: String = "显示"

/** §7.1 分节标题：材质. */
internal const val HIG_SETTINGS_GLASS_SECTION: String = "材质"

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
