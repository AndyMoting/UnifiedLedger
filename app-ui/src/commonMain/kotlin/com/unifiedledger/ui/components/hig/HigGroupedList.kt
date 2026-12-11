package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.components.hig.icons.HigIcons
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_CARD_RADIUS
import com.unifiedledger.ui.theme.LocalUiTokens
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** §6.3 列表行：常规 52、padding `11 16`. */
private val HIG_ROW_MIN_HEIGHT = 52.dp
private val HIG_ROW_HORIZONTAL_PADDING = 16.dp
private val HIG_ROW_VERTICAL_PADDING = 11.dp

/** §6.3 列表行图标底：30×30 圆角 9，图标 18. */
private val HIG_ROW_ICON_BOX = 30.dp
private val HIG_ROW_ICON_RADIUS = 9.dp
private val HIG_ROW_ICON_SIZE = 18.dp

/** §9.6 行间分隔线左缩进：16，带图标 58. */
private val HIG_ROW_DIVIDER_INSET = 16.dp
private val HIG_ROW_DIVIDER_INSET_WITH_ICON = 58.dp

/** §9.6 右侧值的等宽数字（`tnum`）. */
private const val HIG_ROW_TABULAR_FIGURES = "tnum"

/**
 * The grouped list container of spec §9.6: a `grouped2` card of radius 12 (the list-card rung of
 * §6.2) inset 16 from both page edges, with the [flush] variant dropping the border margin so a
 * caller can place it edge to edge. Rows go in as [HigRow]s; the container clips them so a row's
 * fill can never paint past the rounded corner.
 */
@Composable
fun HigGroupedList(
    modifier: Modifier = Modifier,
    flush: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(MIUIX_CARD_RADIUS)
    Column(
        modifier =
            modifier
                .then(if (flush) Modifier else Modifier.padding(horizontal = MIUIX_CARD_INSET))
                .clip(shape)
                .background(MiuixTheme.colorScheme.surfaceContainer, shape),
        content = content,
    )
}

/**
 * One grouped-list row (spec §9.6).
 *
 * Shape: an optional 30×30 `fill3` icon tile with an 18dp `label2` glyph, the title (`body`) over an
 * optional subtitle (`footnote label2`), an optional right value (`body`, tabular figures — this is
 * where an amount would ride, so it must stay a single line and never compress the currency), and an
 * optional trailing affordance (`chevron-right` in `label3`, or the [checked] selection mark in
 * `tintInk`). The row's minimum height is 52 and its padding `11 16`; the hairline separator is
 * inset 16, or 58 when the row carries an icon.
 *
 * Disabled rows are the frozen honest-placeholder shape: title, subtitle and value all read `label2`,
 * the value drops to `footnote`, and the whole row is inert (no click, no `onClickLabel`) — exactly
 * the "未实现占位" behaviour the existing drawer rows already had. Content description and visible text
 * come from the same three strings through [higRowContentDescription], so TalkBack never announces
 * something the screen does not show.
 *
 * **Single-choice rows (P2-7).** A caller that puts [HigRow]s into a radio group passes
 * `selectionRole = Role.RadioButton`; the clickable modifier then becomes `selectable(selected = checked,
 * role = …)` so the `selected` state reaches TalkBack instead of living only in the [checked] glyph, and
 * the caller wraps the [HigGroupedList] in `Modifier.selectableGroup()`. Rows with `selectionRole = null`
 * (every navigation row) keep the plain `clickable` semantics — a navigational row is not a radio option.
 *
 * **Selection rows are not navigation rows (S4-2 r1 P2-3/P2-2b).** A MULTI-SELECT row (the
 * `Role.Checkbox` shape) never paints the `chevron-right` navigation affordance: an unchecked option
 * would otherwise look like a row that opens a sub-page. Its trailing mark is the [checked] glyph
 * alone. A single-choice row (`Role.RadioButton`, or the pre-existing selection rows of the settings
 * and account-picker surfaces) keeps its current shape: the chevron is not suppressed there in this
 * batch — unifying all selection rows is an S5 §9.17 consistency pass.
 *
 * An inert selection row (`enabled = false`, or a caller that deliberately leaves `onClick` null, e.g.
 * the 停用保留 rows) still PUBLISHES its choice semantics through the disabled branch of
 * `selectable(selected, enabled = false, role = …)`: TalkBack keeps hearing the role, the selected
 * state and the disabled state, exactly as the disabled Material `Checkbox`/`RadioButton` it replaces
 * did, instead of dropping to a bare label.
 */
@Composable
fun HigRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    checked: Boolean = false,
    showDivider: Boolean = true,
    /** P2-7: non-null makes the row one option of a single-choice group (radio semantics). */
    selectionRole: Role? = null,
    onClick: (() -> Unit)? = null,
) {
    val tokens = LocalUiTokens.current
    val clickable = enabled && onClick != null
    val description = higRowContentDescription(title, subtitle, value)
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = HIG_ROW_MIN_HEIGHT)
                    .then(
                        when {
                            clickable ->
                                when (selectionRole) {
                                    null -> Modifier.clickable(onClickLabel = title) { onClick?.invoke() }
                                    else ->
                                        Modifier.selectable(
                                            selected = checked,
                                            enabled = true,
                                            role = selectionRole,
                                            onClick = { onClick?.invoke() },
                                        )
                                }
                            // r1 P2-2b: an inert choice row keeps its role / selected / disabled state.
                            selectionRole == null -> Modifier
                            else ->
                                Modifier.selectable(
                                    selected = checked,
                                    enabled = false,
                                    role = selectionRole,
                                    onClick = {},
                                )
                        },
                    ).semantics(mergeDescendants = true) { contentDescription = description }
                    .padding(horizontal = HIG_ROW_HORIZONTAL_PADDING, vertical = HIG_ROW_VERTICAL_PADDING),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Box(
                    modifier =
                        Modifier
                            .size(HIG_ROW_ICON_BOX)
                            .clip(RoundedCornerShape(HIG_ROW_ICON_RADIUS))
                            .background(tokens.fill3),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tokens.label2,
                        modifier = Modifier.size(HIG_ROW_ICON_SIZE),
                    )
                }
                Box(Modifier.size(tokens.spacing.s12))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = tokens.type.body,
                    color = if (enabled) tokens.label else tokens.label2,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = tokens.type.footnote,
                        color = tokens.label2,
                    )
                }
            }
            if (value != null) {
                Box(Modifier.size(tokens.spacing.s8))
                Text(
                    text = value,
                    style = higRowValueStyle(tokens.type.body, tokens.type.footnote, enabled),
                    color = if (enabled) tokens.label else tokens.label2,
                    maxLines = 1,
                )
            }
            if (checked) {
                Box(Modifier.size(tokens.spacing.s8))
                Icon(
                    imageVector = HigIcons.check,
                    contentDescription = null,
                    tint = tokens.tintInk,
                    modifier = Modifier.size(HIG_ROW_ICON_SIZE),
                )
            } else if (clickable && selectionRole != Role.Checkbox) {
                // r1 P2-3 (narrowed by the lead's ruling): a MULTI-SELECT row is not a navigation row —
                // an unchecked checkbox option paints no `chevron-right`. Single-choice rows keep their
                // pre-existing shape (S5 §9.17 consistency polish).
                Box(Modifier.size(tokens.spacing.s8))
                Icon(
                    imageVector = HigIcons.chevR,
                    contentDescription = null,
                    tint = tokens.label3,
                    modifier = Modifier.size(HIG_ROW_ICON_SIZE),
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                modifier =
                    Modifier.padding(
                        start = if (icon != null) HIG_ROW_DIVIDER_INSET_WITH_ICON else HIG_ROW_DIVIDER_INSET,
                    ),
                thickness = 1.dp,
                color = tokens.separator,
            )
        }
    }
}

/**
 * The one source of a row's announcement (§9.6/§13 朗读): the same three strings the row paints,
 * joined in reading order. A blank segment is dropped rather than announced as a pause, so a row
 * without a subtitle reads as one sentence.
 */
internal fun higRowContentDescription(
    title: String,
    subtitle: String?,
    value: String?,
): String = listOfNotNull(title, subtitle, value).filter { it.isNotBlank() }.joinToString("，")

/** The row's value text style at [enabled]: `body` with tabular figures, or `footnote` when disabled. */
internal fun higRowValueStyle(
    body: TextStyle,
    footnote: TextStyle,
    enabled: Boolean,
): TextStyle = if (enabled) body.copy(fontFeatureSettings = HIG_ROW_TABULAR_FIGURES) else footnote
