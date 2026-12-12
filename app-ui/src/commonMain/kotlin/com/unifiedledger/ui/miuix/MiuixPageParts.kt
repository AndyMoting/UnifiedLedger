package com.unifiedledger.ui.miuix

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 没有悬浮件的页面（设置、关于这类推入页）用的顶部留白：这些页面上方没有汉堡圆钮，所以比
 * [MIUIX_SHELL_TOP_INSET] 小一档，只留出状态栏与标题之间的呼吸。
 */
internal val MIUIX_PAGE_TOP_INSET = 20.dp

/** 返回手势的可点最小高度；行内文案本身只有一行，靠它撑到 44dp。 */
private val MIUIX_BACK_LINK_HEIGHT = 44.dp

/**
 * 推入页左上角的「‹ 上一页」：一个文字按钮，没有边框也没有底色。Miuix 的页面没有顶栏，
 * 返回就靠这一行和系统手势两处。
 */
@Composable
internal fun MiuixBackLink(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    // 禁用态沿用旧页头的「提交中不重入」门：字仍在那儿，只是不响应点击。
    enabled: Boolean = true,
) {
    val target =
        if (enabled) {
            Modifier.clickable(onClickLabel = "返回$label", onClick = onClick)
        } else {
            Modifier
        }
    val textModifier = Modifier.heightIn(min = MIUIX_BACK_LINK_HEIGHT).then(target).padding(vertical = 10.dp)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = MIUIX_SECTION_INSET, end = MIUIX_SECTION_INSET, top = 8.dp),
        horizontalAlignment = Alignment.Start,
    ) {
        Text(
            text = "‹ $label",
            style = MiuixTheme.textStyles.body1,
            color = if (enabled) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.disabledOnSurface,
            modifier = textModifier,
        )
    }
}

/** Sheet 顶行的关闭词；轻二级页没有顶栏，退出就靠这一行和下拉手势。 */
internal const val MIUIX_SHEET_CLOSE_LABEL = "关闭"

/**
 * 底部 Sheet 的标题行：左标题（`title3`）、右「关闭」（`body2` + 主色）。
 * 与推入页的「‹ 上一页」区分——Sheet 下面还压着上一页，退出说的是关闭这一层。
 * [enabled] 为 false 时（例如预算提交中不允许离开）只把「关闭」画成不可用色，不响应点击。
 */
@Composable
internal fun MiuixSheetHeader(
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = MIUIX_SECTION_INSET, end = MIUIX_SECTION_INSET, top = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.title3,
            color = MiuixTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier =
                Modifier
                    .heightIn(min = 44.dp)
                    .then(
                        if (enabled) {
                            Modifier.clickable(onClickLabel = MIUIX_SHEET_CLOSE_LABEL, onClick = onClose)
                        } else {
                            Modifier
                        },
                    ).padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = MIUIX_SHEET_CLOSE_LABEL,
                style = MiuixTheme.textStyles.body2,
                color = if (enabled) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.disabledOnSurface,
            )
        }
    }
}

/** 分组标题：卡片外上方、小字灰色，左缩进与卡片对齐（与首页、账户页同一处用法）。 */
@Composable
internal fun MiuixGroupHeader(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = MIUIX_SECTION_INSET, end = MIUIX_SECTION_INSET, top = 16.dp, bottom = 6.dp),
    )
}

/** 一张分组卡片：圆角 16、无内边距，行自己带左右 16 的内边距。 */
@Composable
internal fun MiuixCardGroup(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
        cornerRadius = MIUIX_CARD_RADIUS,
        insideMargin = PaddingValues(0.dp),
    ) {
        content()
    }
}

/** 卡片里的行间分隔线：0.5dp，左侧让出行首的 16dp。 */
@Composable
internal fun MiuixRowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 16.dp),
        thickness = 0.5.dp,
        color = MiuixTheme.colorScheme.dividerLine,
    )
}

/** 卡片内的一行说明文字（没有点击行为时用它，例如许可清单）。 */
@Composable
internal fun MiuixCardNote(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

/**
 * 卡片外的一整句：加载中、失败、空态这类只陈述状态的文字。左缩进与卡片里的文字对齐（卡片外
 * 12 + 行内 16），所以它排在两张卡片之间也不会看起来是另一组。
 */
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
        modifier = modifier.fillMaxWidth().padding(horizontal = MIUIX_SECTION_INSET, vertical = 10.dp),
    )
}

/** 页面上的推进动作：组件库主按钮，底色与禁用态都由组件库自己画。 */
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
 * 文字键：没有底色也没有边框的一行字，放次要动作（加载更多、重试、展开/收起）与危险动作。
 * [danger] 为 true 时用 error 色，危险动作一律排在最后一行。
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

/** 圆角，给需要自绘底色的容器用。 */
internal val MIUIX_CARD_SHAPE_CORNER = RoundedCornerShape(MIUIX_CARD_RADIUS)
