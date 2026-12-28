package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.HIG_AMOUNT_MASK_TOKEN
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTheme

internal const val DARK_MATH_FIELD_CONTENT_DESCRIPTION: String = "金额算式"
internal const val DARK_MATH_FIELD_MASKED_STATE: String = "金额已隐藏"
internal const val DARK_MATH_PENDING_TEXT: String = "算式未完成"

/**
 * Whether the amount field must keep its mask applied. A prefilled amount stays masked even
 * while the field has focus, so focusing the field cannot reveal the prefilled raw digits.
 */
internal fun darkMathFieldMaskActive(
    maskEnabled: Boolean,
    focused: Boolean,
    prefilledAmount: Boolean,
): Boolean = maskEnabled && (prefilledAmount || !focused)

/**
 * Quick-entry math field: a compact editable expression line (hardware keyboard, IME and paste
 * supported) above the large tabular-numeral evaluation preview. The expression itself always
 * stays in the shared [DarkExpressionDraft] ASCII grammar; only its display glyphs are folded.
 *
 * Incomplete prefixes stay editable with a subtle pending state instead of an error, while a
 * typed evaluation rejection shows its concise message. While [LocalAmountMask] is active the
 * expression, amount preview, caption, error details and semantics stay masked until the field
 * gains focus, and mask again immediately on blur.
 */
@Composable
internal fun DarkMathField(
    expression: String,
    onExpressionChange: (String) -> Unit,
    preview: DarkEntryAmountPreview,
    currency: CurrencyUnit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    caption: String? = null,
    message: String? = null,
    prefilledAmount: Boolean = false,
) {
    val colors = DarkLedgerTheme.colors
    val focusManager = LocalFocusManager.current
    val maskEnabled = LocalAmountMask.current
    var focused by remember { mutableStateOf(false) }
    val maskActive = darkMathFieldMaskActive(maskEnabled, focused, prefilledAmount)

    val displayExpression = darkDisplayExpression(expression)
    var fieldValue by remember {
        mutableStateOf(TextFieldValue(displayExpression, TextRange(displayExpression.length)))
    }
    val renderedField =
        when {
            maskActive ->
                TextFieldValue(
                    text = if (expression.isEmpty()) "" else HIG_AMOUNT_MASK_TOKEN,
                    selection = TextRange(if (expression.isEmpty()) 0 else HIG_AMOUNT_MASK_TOKEN.length),
                )
            fieldValue.text != displayExpression ->
                TextFieldValue(displayExpression, TextRange(displayExpression.length))
            else -> fieldValue
        }

    val pending = preview is DarkEntryAmountPreview.Invalid && darkExpressionIsIncomplete(expression)
    val previewError = (preview as? DarkEntryAmountPreview.Invalid)?.message?.takeUnless { pending }
    val resolvedError = message ?: previewError
    val displayError = resolvedError?.let(::maskAmountText)
    val stateText =
        when {
            displayError != null -> displayError
            pending -> DARK_MATH_PENDING_TEXT
            else -> null
        }
    val stateColor = if (displayError != null) colors.signal else colors.muted
    val previewMinorUnits = (preview as? DarkEntryAmountPreview.Valid)?.money?.minorUnits ?: 0L
    val previewInvalid = preview is DarkEntryAmountPreview.Invalid
    val displayCaption = caption?.let(::maskAmountText)
    val amountSemantics = quietCurrencySymbol(currency.code) + formatMinorUnits(previewMinorUnits, currency.precision)
    val stateDescriptionText =
        if (maskEnabled) {
            DARK_MATH_FIELD_MASKED_STATE
        } else {
            buildString {
                append(displayExpression.ifEmpty { "空" })
                append("，")
                append(amountSemantics)
                if (resolvedError != null) {
                    append("，")
                    append(resolvedError)
                }
            }
        }
    val rootModifier =
        modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = DARK_MATH_FIELD_CONTENT_DESCRIPTION
                stateDescription = stateDescriptionText
            }
    val fieldShape = RoundedCornerShape(12.dp)
    val fieldModifier =
        Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .onFocusChanged { focused = it.isFocused }
            .clip(fieldShape)
            .background(colors.surface2)
            .border(1.dp, if (focused) colors.accentText else colors.line2, fieldShape)

    Column(
        modifier = rootModifier,
        horizontalAlignment = Alignment.End,
    ) {
        if (displayCaption != null) {
            Text(
                text = displayCaption,
                color = colors.muted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BasicTextField(
            value = renderedField,
            onValueChange = { raw ->
                if (enabled && !maskActive) {
                    val normalized = normalizeMathInput(raw.text, DARK_MATH_INPUT_MAX_LENGTH)
                    if (normalized != null) {
                        val nextDisplay = darkDisplayExpression(normalized)
                        val start =
                            normalizedMathCursorIndex(raw.text, raw.selection.start)
                                .coerceIn(0, nextDisplay.length)
                        val end =
                            normalizedMathCursorIndex(raw.text, raw.selection.end)
                                .coerceIn(0, nextDisplay.length)
                        fieldValue = TextFieldValue(nextDisplay, TextRange(start, end))
                        onExpressionChange(normalized)
                    }
                }
            },
            enabled = enabled,
            readOnly = maskActive,
            singleLine = true,
            textStyle =
                TextStyle(
                    color = if (focused) colors.ink else colors.ink2,
                    fontSize = 15.sp,
                    fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE,
                    textAlign = TextAlign.End,
                ),
            cursorBrush = SolidColor(colors.accentText),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            modifier = fieldModifier,
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    if (expression.isEmpty() && !maskActive) {
                        Text(
                            text = "输入金额或算式",
                            color = colors.faint,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
            },
        )
        QuietAmountText(
            minorUnits = previewMinorUnits,
            precision = currency.precision,
            currencyCode = currency.code,
            masked = maskActive,
            objectKey = "quick-entry-preview",
            integerFontSize = 34.sp,
            color = if (previewInvalid) colors.muted else colors.ink,
        )
        if (stateText != null) {
            Text(
                text = stateText,
                color = stateColor,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
            )
        }
    }
}
