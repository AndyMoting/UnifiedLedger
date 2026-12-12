package com.unifiedledger.ui.miuix

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

// 推入页上的动作件（D-375）：一张页面里只该有一个推进动作，其余动作是文字键，危险动作是 error 色的
// 文字键。三者的取色、字号、禁用态全由组件库给出，页面本身不取任何本地颜色。

/** 页面上一整句的上下内距：比卡片里的行更紧，读作卡片外的说明。 */
private val MIUIX_LINE_VERTICAL_PADDING = 4.dp

/** 页面上不成卡片的一整句（提示、失败、空态）：左缩进与卡片里的文字对齐，不抢卡片的分组。 */
@Composable
internal fun MiuixPageLine(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = color,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = MIUIX_SECTION_INSET, vertical = MIUIX_LINE_VERTICAL_PADDING),
    )
}

/**
 * 一条结果说明的语气（D-375）：错误抢注意力，普通结果不抢。旧族的 §9.21 横幅把这条分成四类，
 * 新族只需要这两种，所以语气就是页面读到的那个纯投影。
 */
internal enum class MiuixNoticeTone {
    Info,
    Error,
}

/** 语气 → 播报区域：错误是 alert，其余是 status。纯函数，断言不需要组合。 */
internal fun miuixNoticeLiveRegion(tone: MiuixNoticeTone): LiveRegionMode =
    when (tone) {
        MiuixNoticeTone.Error -> LiveRegionMode.Assertive
        MiuixNoticeTone.Info -> LiveRegionMode.Polite
    }

/** 语气 → 文字色：错误用 error，其余用摘要色。 */
@Composable
internal fun miuixNoticeColor(tone: MiuixNoticeTone): Color =
    when (tone) {
        MiuixNoticeTone.Error -> MiuixTheme.colorScheme.error
        MiuixNoticeTone.Info -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    }

/**
 * 结果说明行：文案仍是既有投影的那一句，只换新族的取色与播报。旧族的 §9.21 横幅同时画色条与图标，
 * 这里只留一句，urgency 由 [miuixNoticeLiveRegion] 原样接下（错误 alert、普通 status）。
 */
@Composable
internal fun MiuixNoticeLine(
    text: String,
    tone: MiuixNoticeTone,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = miuixNoticeColor(tone),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = MIUIX_SECTION_INSET, vertical = MIUIX_LINE_VERTICAL_PADDING)
                .semantics { liveRegion = miuixNoticeLiveRegion(tone) },
    )
}

/**
 * 页面唯一的推进动作：组件库主按钮。底色、文字色与禁用态都由 `buttonColorsPrimary()` 给出，
 * 所以「提交中禁用」不需要页面另画一档颜色。
 */
@Composable
internal fun MiuixPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = ButtonDefaults.buttonColorsPrimary(),
    ) {
        Text(text = text)
    }
}

/**
 * 文字键：没有底色也没有边框的一行字，用来放次要动作（返回目标、取消、加载更多）与危险动作
 * （覆盖恢复、放弃本次批量）。危险动作用 error 色，且排在整页动作的最后一行。
 */
@Composable
internal fun MiuixTextKey(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
) {
    TextButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors =
            ButtonDefaults.textButtonColors(
                color = Color.Transparent,
                textColor = if (danger) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.primary,
            ),
    )
}
