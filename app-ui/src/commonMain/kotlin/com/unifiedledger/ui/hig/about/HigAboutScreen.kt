package com.unifiedledger.ui.hig.about

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.unifiedledger.ui.components.hig.HigGroupedList
import com.unifiedledger.ui.components.hig.HigRow
import com.unifiedledger.ui.components.hig.HigTopBar
import com.unifiedledger.ui.theme.LocalUiTokens

/** §10.7 关于页标题. */
internal const val HIG_ABOUT_TITLE: String = "版本与许可"

/** §2.1 许可清单第 1 条：Inter 只出现在本地预览里，仓库不内嵌字体. */
internal const val HIG_ABOUT_LICENSE_INTER: String =
    "Inter（OFL 1.1）：只出现在本地设计预览中；仓库不内嵌任何字体文件，界面使用系统字体。"

/** §2.1 许可清单第 2 条：Uiverse / Lens 只借结构，不复制代码. */
internal const val HIG_ABOUT_LICENSE_UIVERSE_LENS: String =
    "Uiverse / Lens（MIT）：只借玻璃层次的结构与状态组织，不复制代码。"

/** §2.1 许可清单第 3 条：SF Pro / SF Symbols 不使用. */
internal const val HIG_ABOUT_LICENSE_SF: String =
    "SF Pro / SF Symbols：不使用。字体一律用系统字体，图标按 §9.20 自绘。"

/** §10.7 的静态许可清单，顺序即页面顺序. */
internal val HIG_ABOUT_LICENSES: List<String> =
    listOf(
        HIG_ABOUT_LICENSE_INTER,
        HIG_ABOUT_LICENSE_UIVERSE_LENS,
        HIG_ABOUT_LICENSE_SF,
    )

/** §10.7 分节标题：许可. */
internal const val HIG_ABOUT_LICENSE_SECTION: String = "许可"

/** §10.7 分节标题：版本. */
internal const val HIG_ABOUT_VERSION_SECTION: String = "版本"

/** §10.7 版本行的标签. */
internal const val HIG_ABOUT_VERSION_LABEL: String = "应用版本"

/**
 * The §10.7 about page (`版本与许可`), a HIG push-in surface (D-S2-3/G4).
 *
 * Content is the §2.1 licence boundary as static text — Inter (OFL) appears only in the local preview
 * and no font file ships, Uiverse/Lens (MIT) lend the glass layering's structure and no code, and
 * neither SF Pro nor SF Symbols is used (system font, self-drawn §9.20 icons). There is no existing
 * privacy or about entry to carry over, and the privacy notice is explicitly out of this spec's scope,
 * so the page states licences and nothing else.
 *
 * [versionLabel] is the host's version fact (D-S5f-1). The host fills it from
 * [com.unifiedledger.ui.LocalAppVersion], which the Android root publishes from `PackageManager`'s
 * `versionName` — the only honest source in this repository (no `BuildConfig`, no Gradle field). A
 * `null` value renders the version section not at all rather than a placeholder string, which is what
 * the desktop root and every composition that publishes no fact still render. The page is reachable
 * only under the HIG design family, like the settings page it sits beside.
 */
@Composable
fun HigAboutScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    versionLabel: String? = null,
    // P2-5 (§9.1): the pushed page's back label is the tab it was pushed from; the host passes
    // `higShellBackLabel(current.selectedTab)` and the default keeps every pre-P2-5 call site (and a
    // page opened from the HOME shell) rendering `‹ 首页`.
    backLabel: String = "首页",
) {
    val tokens = LocalUiTokens.current
    Column(modifier.fillMaxSize().background(tokens.grouped)) {
        HigTopBar(
            title = HIG_ABOUT_TITLE,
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
            if (versionLabel != null) {
                HigAboutSectionCaption(HIG_ABOUT_VERSION_SECTION)
                HigGroupedList {
                    HigRow(
                        title = HIG_ABOUT_VERSION_LABEL,
                        value = versionLabel,
                        showDivider = false,
                    )
                }
            }
            HigAboutSectionCaption(HIG_ABOUT_LICENSE_SECTION)
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = tokens.spacing.s16)
                        .padding(top = tokens.spacing.s4),
            ) {
                HIG_ABOUT_LICENSES.forEach { line ->
                    Text(
                        text = line,
                        style = tokens.type.footnote,
                        color = tokens.label2,
                        modifier = Modifier.padding(bottom = tokens.spacing.s12),
                    )
                }
            }
        }
    }
}

/** One section caption, inset like the page's groups. */
@Composable
private fun HigAboutSectionCaption(text: String) {
    val tokens = LocalUiTokens.current
    Text(
        text = text,
        style = tokens.type.caption1,
        color = tokens.label2,
        modifier = Modifier.padding(start = tokens.spacing.s16, top = tokens.spacing.s16, bottom = tokens.spacing.s4),
    )
}
