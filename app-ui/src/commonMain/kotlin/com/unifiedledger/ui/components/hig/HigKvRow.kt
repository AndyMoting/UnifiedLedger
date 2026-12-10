package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.components.hig.icons.HigIcons
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.UiSizes
import com.unifiedledger.ui.theme.UiTokens

/** §9.21 折叠内每行最小高 36；`kv--mono` 值等宽 13/18. 可点击行的命中区抬到 §13 的触高下限. */
internal val HIG_KV_ROW_MIN_HEIGHT = 36.dp
private val HIG_KV_ROW_VERTICAL_PADDING = 8.dp
private val HIG_KV_ROW_CHEVRON = 14.dp
private const val HIG_KV_ROW_MONO_FEATURES = "tnum"

/**
 * The §9.6/§9.21 key-value row: the label on the left in the `footnote label2` role and the value on
 * the right in `body label`, right-aligned and free to wrap (a value can be a failure sentence that
 * must stay readable). Two optional affordances: [mono] renders the value in the `kv--mono` style
 * (13/18 with tabular figures, the §9.21 technology area's value column) and [chevron] appends the
 * `label3` `chevron-right` for a row that leads somewhere. [emphasized] turns the value `tintInk`
 * (the §9.6 「值可强调」 column). A row with [onClick] is one clickable node, so its whole width is
 * the target; a row without one is static text.
 *
 * The row is the SHARED §9.6 component. The detail screen keeps its own private key-value line this
 * batch (D-S4-1-1: an already-accepted screen is not rewritten for this batch), and this component
 * is what the rest of S4 consumes.
 *
 * **Hit area (r1 N-6).** A row with [onClick] is a touch target, so its minimum height is raised to
 * the platform touch floor ([UiSizes.touchLowerBound], 44) while the static row keeps the §9.21 36dp
 * line height; [higKvRowMinHeight] is the pure projection of both cases.
 */
@Composable
fun HigKvRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    emphasized: Boolean = false,
    chevron: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val tokens = LocalUiTokens.current
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = higKvRowMinHeight(clickable = onClick != null, sizes = tokens.sizes))
                .then(if (onClick == null) Modifier else Modifier.clickable(onClickLabel = label) { onClick.invoke() })
                .padding(vertical = HIG_KV_ROW_VERTICAL_PADDING)
                .semantics(mergeDescendants = true) { contentDescription = higKvRowDescription(label, value) },
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, style = tokens.type.footnote, color = tokens.label2)
        Spacer(Modifier.width(tokens.spacing.s12))
        Text(
            text = value,
            style = higKvRowValueStyle(tokens, mono),
            color = if (emphasized) tokens.tintInk else tokens.label,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
        if (chevron) {
            Spacer(Modifier.width(tokens.spacing.s8))
            Icon(
                imageVector = HigIcons.chevR,
                contentDescription = null,
                tint = tokens.label3,
                modifier = Modifier.size(HIG_KV_ROW_CHEVRON),
            )
        }
    }
}

/**
 * The value's style: `body` by default, the §9.21 `kv--mono` column (13/18, tabular figures) when
 * [mono]. Pure, so the technology area's value column is asserted without a composition.
 */
internal fun higKvRowValueStyle(
    tokens: UiTokens,
    mono: Boolean,
): TextStyle =
    if (mono) {
        tokens.type.footnote.copy(fontFeatureSettings = HIG_KV_ROW_MONO_FEATURES)
    } else {
        tokens.type.body
    }

/**
 * The row's minimum height: the §9.21 36dp line for a static row, raised to the platform touch floor
 * ([UiSizes.touchLowerBound]) once [clickable] (r1 N-6 / §13). Pure, so both cases are asserted.
 */
internal fun higKvRowMinHeight(
    clickable: Boolean,
    sizes: UiSizes,
): Dp = if (clickable) maxOf(HIG_KV_ROW_MIN_HEIGHT, sizes.touchLowerBound) else HIG_KV_ROW_MIN_HEIGHT

/**
 * The row's one announcement: 「label：value」, the same two strings the row paints (§13 朗读). Pure.
 */
internal fun higKvRowDescription(
    label: String,
    value: String,
): String = if (value.isBlank()) label else "$label：$value"
