package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.theme.LocalUiTokens

/** §6.3/§9.17 单选行：最小高 44、圆角 12、padding `8 10`、gap 9. */
private val HIG_CHECK_ROW_MIN_HEIGHT = 44.dp
private val HIG_CHECK_ROW_RADIUS = 12.dp
private val HIG_CHECK_ROW_HORIZONTAL_PADDING = 10.dp
private val HIG_CHECK_ROW_VERTICAL_PADDING = 8.dp
private val HIG_CHECK_ROW_GAP = 9.dp
private val HIG_CHECK_ROW_RADIO = 18.dp

/** §9.17 选中底 `tint 12%`、边 `tint 45%` 混. */
private const val HIG_CHECK_ROW_SELECTED_FILL_ALPHA = 0.12f
private const val HIG_CHECK_ROW_SELECTED_STROKE_ALPHA = 0.45f

/**
 * §9.17's single-choice row (the only form this batch uses): a 1dp outlined capsule of radius 12,
 * at least 44 high with `8 10` padding, the native radio at 18dp followed by the label `9` further
 * on. The selected state fills `tint 12%`, strokes `tint 45%` and turns the label `tintInk`; the
 * unselected state keeps the `separator` hairline and the `label` ink.
 *
 * The row is one `selectable` node with [Role.RadioButton] semantics, and it declares
 * [contentDescription] from its own [text], so TalkBack announces the same sentence the screen paints.
 * [enabled] is the caller's single-flight decision (a busy surface keeps its rows visible but
 * inert); it never changes the words.
 *
 * The multi-select form of §9.17 is deliberately ABSENT: the reconciliation domain confirms one link
 * at a time (`ConfirmReconciliationLink` takes one evidence and one candidate, and
 * `docs/ACCOUNTING_RULES.md:233` requires an independent input per link), so this batch renders only
 * the single-choice semantics (D-S3-3-4).
 */
@Composable
internal fun HigCheckRow(
    text: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val tokens = LocalUiTokens.current
    val shape = RoundedCornerShape(HIG_CHECK_ROW_RADIUS)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = HIG_CHECK_ROW_MIN_HEIGHT)
                .clip(shape)
                .then(
                    if (selected) {
                        Modifier.background(tokens.tint.copy(alpha = HIG_CHECK_ROW_SELECTED_FILL_ALPHA))
                    } else {
                        Modifier
                    },
                ).border(
                    width = 1.dp,
                    color =
                        if (selected) {
                            tokens.tint.copy(alpha = HIG_CHECK_ROW_SELECTED_STROKE_ALPHA)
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
                    horizontal = HIG_CHECK_ROW_HORIZONTAL_PADDING,
                    vertical = HIG_CHECK_ROW_VERTICAL_PADDING,
                ).semantics(mergeDescendants = true) { contentDescription = text },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
            colors =
                RadioButtonDefaults.colors(
                    selectedColor = tokens.tintInk,
                    unselectedColor = tokens.label3,
                    disabledSelectedColor = tokens.label3,
                    disabledUnselectedColor = tokens.label3,
                ),
            modifier = Modifier.size(HIG_CHECK_ROW_RADIO),
        )
        Spacer(Modifier.size(HIG_CHECK_ROW_GAP))
        Text(
            text = text,
            style = tokens.type.subhead,
            color = if (selected) tokens.tintInk else tokens.label,
        )
    }
}
