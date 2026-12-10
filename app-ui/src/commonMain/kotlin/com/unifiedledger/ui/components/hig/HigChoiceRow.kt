package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.components.hig.icons.HigIcons
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.UiSizes

/** §9.17 单选行：最小高 44、圆角 12、padding `8 10`、gap 9. */
private val HIG_CHOICE_ROW_MIN_HEIGHT = 44.dp
private val HIG_CHOICE_ROW_RADIUS = 12.dp
private val HIG_CHOICE_ROW_HORIZONTAL_PADDING = 10.dp
private val HIG_CHOICE_ROW_VERTICAL_PADDING = 8.dp
private val HIG_CHOICE_ROW_GAP = 9.dp

/** §9.17 左侧可选 18dp 图标、右侧选中标记 20dp（内嵌 12dp 白勾）. */
private val HIG_CHOICE_ROW_ICON = 18.dp
private val HIG_CHOICE_ROW_MARK = 20.dp
private val HIG_CHOICE_ROW_MARK_GLYPH = 12.dp
private val HIG_CHOICE_ROW_MARK_STROKE = 1.5.dp

/** §9.17 选中底 `tint 12%`、边 `tint 45%` 混. */
internal const val HIG_CHOICE_ROW_SELECTED_FILL_ALPHA: Float = 0.12f
internal const val HIG_CHOICE_ROW_SELECTED_STROKE_ALPHA: Float = 0.45f

/** §9.17 选中白勾（规格的「选中白勾」值，不是 token 角色）. */
private val HIG_CHOICE_ROW_CHECK_INK: Color = Color.White

/**
 * The §9.17 single-choice row: a 1dp outlined capsule of radius 12 with `8 10` padding and the
 * spec's 9dp gap, a 44dp minimum painted height raised to the platform touch minimum (§13: 48dp,
 * 44 is the floor) on the token's [UiSizes.touchLowerBound], and an optional 18dp leading icon.
 *
 * The selected state fills `tint 12%`, strokes the `tint 45%` blend and turns the label `tintInk`;
 * the right-hand mark is the §9.17 selected **check** — a `tint` disc with the white `check` glyph —
 * over an unselected `label3` 1.5dp ring. The row is ONE `selectable` node with [Role.RadioButton],
 * so a screen that groups several rows announces the chosen option through `selected` instead of
 * leaving the choice to colour alone.
 *
 * The row is a COMPONENT-level decision only: it paints nothing itself and reads every colour, size
 * and radius from [LocalUiTokens] (D-S4-1-1). Its minimum height is the pure
 * [higChoiceRowMinHeight] projection, so the 48dp hit floor is asserted without a composition.
 */
@Composable
fun HigChoiceRow(
    text: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val tokens = LocalUiTokens.current
    val shape = RoundedCornerShape(HIG_CHOICE_ROW_RADIUS)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = higChoiceRowMinHeight(tokens.sizes))
                .clip(shape)
                .then(
                    if (selected) {
                        Modifier.background(tokens.tint.copy(alpha = HIG_CHOICE_ROW_SELECTED_FILL_ALPHA))
                    } else {
                        Modifier
                    },
                ).border(
                    width = 1.dp,
                    color =
                        if (selected) {
                            tokens.tint.copy(alpha = HIG_CHOICE_ROW_SELECTED_STROKE_ALPHA)
                        } else {
                            tokens.separator
                        },
                    shape = shape,
                ).selectable(
                    selected = selected,
                    enabled = enabled,
                    role = Role.RadioButton,
                    onClick = onSelect,
                ).padding(
                    horizontal = HIG_CHOICE_ROW_HORIZONTAL_PADDING,
                    vertical = HIG_CHOICE_ROW_VERTICAL_PADDING,
                ).semantics(mergeDescendants = true) { contentDescription = text },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) tokens.tintInk else tokens.label2,
                modifier = Modifier.size(HIG_CHOICE_ROW_ICON),
            )
            Spacer(Modifier.size(HIG_CHOICE_ROW_GAP))
        }
        Text(
            text = text,
            style = tokens.type.subhead,
            color =
                when {
                    !enabled -> tokens.label3
                    selected -> tokens.tintInk
                    else -> tokens.label
                },
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.size(HIG_CHOICE_ROW_GAP))
        Box(
            modifier =
                Modifier
                    .size(HIG_CHOICE_ROW_MARK)
                    .clip(CircleShape)
                    .then(
                        if (selected) {
                            Modifier.background(tokens.tint)
                        } else {
                            Modifier.border(HIG_CHOICE_ROW_MARK_STROKE, tokens.label3, CircleShape)
                        },
                    ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = HigIcons.check,
                    contentDescription = null,
                    tint = HIG_CHOICE_ROW_CHECK_INK,
                    modifier = Modifier.size(HIG_CHOICE_ROW_MARK_GLYPH),
                )
            }
        }
    }
}

/**
 * §9.17 + §13: the row's hit height is its 44dp painted minimum raised to the platform touch
 * minimum ([UiSizes.touchLowerBound], 44 by default, 48 on Android). Pure, so the 48dp acceptance
 * is a plain assertion.
 */
internal fun higChoiceRowMinHeight(sizes: UiSizes): Dp = maxOf(HIG_CHOICE_ROW_MIN_HEIGHT, sizes.touchLowerBound)
