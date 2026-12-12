package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.theme.LocalUiTokens
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** §6.3 输入框：高 52（Sheet 内 48）、圆角 12、border 1dp、内 padding `19 12 6`. */
internal val HIG_FIELD_RADIUS = 12.dp

/** §9.12 内 padding `19 12 6`；Sheet 内高 48，其余 52. */
internal val HIG_FIELD_INNER_TOP = 19.dp
internal val HIG_FIELD_INNER_BOTTOM = 6.dp
internal val HIG_FIELD_INNER_SIDE = 12.dp
internal val HIG_FIELD_HEIGHT = 52.dp
internal val HIG_FIELD_HEIGHT_IN_SHEET = 48.dp

/** The trailing control's reserved strip, so text and label never run under it. */
private val HIG_FIELD_TRAILING_RESERVE = 72.dp

/** F9: the decimal keyboard the P8 editor gives every amount component (`KeyboardType.Decimal`). */
private val HIG_FIELD_NUMERIC_KEYBOARD = KeyboardOptions(keyboardType = KeyboardType.Decimal)

/** §9.12 标签浮动：静止 `top 16`，浮动 `top 5`，过渡 160ms. */
internal val HIG_FIELD_LABEL_TOP_RESTING = 16.dp
internal val HIG_FIELD_LABEL_TOP_FLOATING = 5.dp
internal const val HIG_FIELD_LABEL_FLOATING_SP = 11
internal const val HIG_FIELD_LABEL_FADE_MS = 160

/** §10.4 金额框：标签 + `title1` 等宽数值 + 小号币种。 */
internal val HIG_AMOUNT_FRAME_TOP = 8.dp
internal val HIG_AMOUNT_FRAME_BOTTOM = 8.dp
internal val HIG_AMOUNT_FRAME_MIN_HEIGHT = 48.dp
internal val HIG_AMOUNT_FRAME_CURRENCY_GAP = 4.dp

/**
 * D-S3-9 (spec §11): the amount as the screen shows it — the un-masked projection stays the authority
 * everywhere else (draft, validation, exports, logs, semantics), and this helper is the ONE place the
 * display decision is made, so every amount face of this slice reads the same rule.
 */
internal fun higAmountDisplayText(
    text: String,
    masked: Boolean,
): String = if (masked) maskAmountText(text) else text

/**
 * §9.12's floating-label input, the one text field shape of the HIG family: 52dp tall (48 inside a
 * sheet), radius 12, `grouped2` fill, a 1dp `separatorOpaque` edge, inner padding `19 12 6` and
 * `callout` input text.
 *
 * The label rests at `top 16` in `callout label2` while the field is empty and unfocused, and floats to
 * `top 5` in 11sp `tintInk` as soon as it is focused or carries a value (160ms). The focused field's
 * edge turns `tintInk`; an error field's edge turns `negativeInk` and its message renders below in the
 * same ink, so the state is never carried by colour alone — [supportingText] is also the announcement.
 *
 * [numeric] gives the field the decimal keyboard (the P8 editor's `KeyboardType.Decimal` on the fee and
 * the lending components); the label and the field are one merged semantics node, so TalkBack reads the
 * label together with the value — the same association `OutlinedTextField(label = …)` gives the P8 form.
 */
@Composable
internal fun HigFloatingField(
    label: String,
    text: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    isError: Boolean = false,
    singleLine: Boolean = true,
    inSheet: Boolean = true,
    numeric: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        TextField(
            value = text,
            onValueChange = onTextChange,
            modifier = Modifier.fillMaxWidth(),
            colors =
                TextFieldDefaults.textFieldColors(
                    borderColor = if (isError) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.primary,
                ),
            label = label,
            useLabelAsPlaceholder = inSheet,
            textStyle = MiuixTheme.textStyles.main,
            keyboardOptions = if (numeric) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
            trailingIcon = trailing,
            singleLine = singleLine,
        )
        if (supportingText != null) {
            Text(
                text = supportingText,
                style = MiuixTheme.textStyles.body2,
                color = if (isError) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(start = 16.dp, top = 4.dp),
            )
        }
    }
}

/**
 * §10.4's amount frame: the `caption1` label above the `title1` tabular value with the small currency
 * code beside it, inside the §9.12 field surface.
 *
 * The value is the caller's DISPLAY text — already masked by [higAmountDisplayText] when
 * `LocalAmountMask` is on (D-S3-9) — so the masking decision never leaks into the draft. When
 * [onAmountClick] is supplied the frame is a control (the sheet's keypad target); the tap announces its
 * label, never the amount.
 */
@Composable
internal fun HigAmountField(
    label: String,
    text: String,
    currencyCode: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    supportingText: String? = null,
    onAmountClick: (() -> Unit)? = null,
) {
    val tokens = LocalUiTokens.current
    val shape = RoundedCornerShape(HIG_FIELD_RADIUS)
    val edge = if (isError) tokens.negativeInk else tokens.separatorOpaque
    Column(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HIG_AMOUNT_FRAME_MIN_HEIGHT)
                    .then(
                        if (onAmountClick == null) {
                            Modifier
                        } else {
                            Modifier.clickable(onClickLabel = label, onClick = onAmountClick)
                        },
                    ).clip(shape)
                    .background(tokens.grouped2, shape)
                    .border(1.dp, edge, shape)
                    .padding(
                        start = HIG_FIELD_INNER_SIDE,
                        end = HIG_FIELD_INNER_SIDE,
                        top = HIG_AMOUNT_FRAME_TOP,
                        bottom = HIG_AMOUNT_FRAME_BOTTOM,
                    ),
        ) {
            Text(
                text = label,
                style = tokens.type.caption1,
                color = tokens.label2,
                maxLines = 1,
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(HIG_AMOUNT_FRAME_CURRENCY_GAP),
            ) {
                Text(
                    text = text,
                    style = tokens.type.title1,
                    color = tokens.label,
                    maxLines = 1,
                )
                Text(
                    text = currencyCode,
                    style = tokens.type.footnote,
                    color = tokens.label2,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = HIG_AMOUNT_FRAME_CURRENCY_GAP),
                )
            }
        }
        if (supportingText != null) {
            Text(
                text = supportingText,
                style = tokens.type.footnote,
                color = if (isError) tokens.negativeInk else tokens.label2,
                modifier = Modifier.padding(start = HIG_FIELD_INNER_SIDE, top = 4.dp),
            )
        }
    }
}
