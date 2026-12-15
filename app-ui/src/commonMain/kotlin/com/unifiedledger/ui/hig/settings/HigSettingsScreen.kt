package com.unifiedledger.ui.hig.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.unifiedledger.ui.AppearanceMode
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.miuix.MIUIX_PAGE_TOP_INSET
import com.unifiedledger.ui.miuix.MIUIX_SHELL_BOTTOM_INSET
import com.unifiedledger.ui.miuix.MiuixBackLink
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixGroupHeader
import com.unifiedledger.ui.miuix.MiuixRowDivider
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** §10.7 设置页标题. */
internal const val HIG_SETTINGS_TITLE: String = "外观与显示"

/** §10.7 分段项（跟随系统 / 浅色 / 深色），顺序即 [AppearanceMode] 的声明顺序. */
internal const val HIG_SETTINGS_APPEARANCE_FOLLOW_SYSTEM: String = "跟随系统"
internal const val HIG_SETTINGS_APPEARANCE_LIGHT: String = "浅色"
internal const val HIG_SETTINGS_APPEARANCE_DARK: String = "深色"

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
 * 1. the appearance segmented control (跟随系统 / 浅色 / 深色) — §10.7's first row;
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
    val preferences = LocalAppearancePreferences.current
    val appearanceMode = preferences.appearance()
    val amountMasked = preferences.amountMasked()
    Column(
        modifier =
            modifier
                .fillMaxSize()
                // 推入页是叠在上一页之上的，自己必须铺底，否则上一页会透出来。
                .background(MiuixTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState())
                .padding(top = MIUIX_PAGE_TOP_INSET, bottom = MIUIX_SHELL_BOTTOM_INSET),
    ) {
        // D-375 第 3 条: 推入页没有顶栏，返回是内容里的一行「‹ 上一页」加系统手势。
        MiuixBackLink(label = backLabel, onClick = onBack)
        HigLargeTitle(title = HIG_SETTINGS_TITLE)
        MiuixGroupHeader(HIG_SETTINGS_APPEARANCE_SECTION)
        MiuixCardGroup {
            HIG_APPEARANCE_MODES.forEachIndexed { index, mode ->
                if (index > 0) MiuixRowDivider()
                BasicComponent(
                    title = HIG_APPEARANCE_MODE_LABELS.getOrElse(index) { "" },
                    titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                    onClick = { onSelectAppearanceMode(mode) },
                    endActions = {
                        RadioButton(selected = mode == appearanceMode, onClick = null)
                    },
                )
            }
        }
        MiuixGroupHeader(HIG_SETTINGS_DISPLAY_SECTION)
        MiuixCardGroup {
            BasicComponent(
                title = HIG_SETTINGS_AMOUNT_MASK_LABEL,
                summary = HIG_SETTINGS_AMOUNT_MASK_SUBTITLE,
                titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                summaryColor = BasicComponentDefaults.summaryColor(color = MiuixTheme.colorScheme.onSurfaceVariantSummary),
                onClick = { onToggleAmountMask() },
                endActions = {
                    Switch(checked = amountMasked, onCheckedChange = { onToggleAmountMask() })
                },
            )
        }
    }
}

/** §10.7 分节标题：外观. */
internal const val HIG_SETTINGS_APPEARANCE_SECTION: String = "外观"

/** §10.7 分节标题：显示. */
internal const val HIG_SETTINGS_DISPLAY_SECTION: String = "显示"
