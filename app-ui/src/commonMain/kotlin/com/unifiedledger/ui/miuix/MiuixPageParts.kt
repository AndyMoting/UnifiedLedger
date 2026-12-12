package com.unifiedledger.ui.miuix

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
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
 *
 * [enabled] 为 false 时（提交中不重入，例如导出或恢复正在跑）只把这行画成不可用色、不接点击，
 * 与旧族页头那个禁用的「返回」键同一个门。
 */
@Composable
internal fun MiuixBackLink(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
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
            modifier =
                Modifier
                    .heightIn(min = MIUIX_BACK_LINK_HEIGHT)
                    .then(
                        if (enabled) {
                            Modifier.clickable(onClickLabel = "返回$label", onClick = onClick)
                        } else {
                            Modifier
                        },
                    ).padding(vertical = 10.dp),
        )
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

/** 圆角，给需要自绘底色的容器用。 */
internal val MIUIX_CARD_SHAPE_CORNER = RoundedCornerShape(MIUIX_CARD_RADIUS)
