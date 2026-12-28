package com.unifiedledger.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.OriginalAmountSource
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.theme.DarkLedgerTheme
import ui.feice.mochi.basic.MochiTextField

internal const val DARK_ORIGINAL_AMOUNT_FORM_CLEAR_LABEL = "清空原币信息"
internal const val DARK_ORIGINAL_AMOUNT_MASKED_EDIT_HINT = "隐私模式已开启，原币信息已隐藏；关闭隐私模式后可编辑"

/**
 * Display value for one original-amount/rate field. While masking is active the stored value stays
 * masked regardless of focus, so neither the editable surface nor its accessibility semantics ever
 * expose the raw amount or rate.
 */
internal fun darkOriginalAmountFieldDisplay(
    value: String,
    masked: Boolean,
): String = if (masked) darkDisplayAmount(value, true) else value

/** Editing stored original-amount/rate values requires unmasking first. */
internal fun darkOriginalAmountFieldEditable(
    enabled: Boolean,
    masked: Boolean,
): Boolean = enabled && !masked

@Composable
internal fun DarkOriginalAmountFormFields(
    originalAmountText: String,
    onOriginalAmountChange: (String) -> Unit,
    originalCurrencyCode: String,
    onOriginalCurrencyCodeChange: (String) -> Unit,
    originalCurrencyPrecisionText: String,
    onOriginalCurrencyPrecisionChange: (String) -> Unit,
    settlementAmountText: String,
    onSettlementAmountChange: (String) -> Unit,
    settlementCurrencyCode: String,
    onSettlementCurrencyCodeChange: (String) -> Unit,
    settlementCurrencyPrecisionText: String,
    onSettlementCurrencyPrecisionChange: (String) -> Unit,
    channel: String,
    onChannelChange: (String) -> Unit,
    quotedRateText: String,
    onQuotedRateChange: (String) -> Unit,
    quotedRateDirection: String,
    onQuotedRateDirectionChange: (String) -> Unit,
    source: OriginalAmountSource,
    onSourceChange: (OriginalAmountSource) -> Unit,
    note: String,
    onNoteChange: (String) -> Unit,
    referenceId: String,
    onReferenceIdChange: (String) -> Unit,
    enabled: Boolean,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current || LocalAppearancePreferences.current.amountMasked()
    val clearEnabled = enabled && !masked
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "原币信息（选填）",
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = DARK_ORIGINAL_AMOUNT_FORM_CLEAR_LABEL,
                color = if (clearEnabled) colors.muted else colors.faint,
                fontSize = 12.sp,
                modifier = Modifier.clickable(enabled = clearEnabled, onClick = onClear),
            )
        }
        if (masked) {
            Text(
                text = DARK_ORIGINAL_AMOUNT_MASKED_EDIT_HINT,
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        DarkOriginalAmountTextField(
            value = originalAmountText,
            onValueChange = onOriginalAmountChange,
            placeholder = "原币金额",
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(modifier = Modifier.weight(2f)) {
                DarkOriginalAmountTextField(
                    value = originalCurrencyCode,
                    onValueChange = onOriginalCurrencyCodeChange,
                    placeholder = "原币币种（如 USD）",
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                DarkOriginalAmountTextField(
                    value = originalCurrencyPrecisionText,
                    onValueChange = onOriginalCurrencyPrecisionChange,
                    placeholder = "小数位",
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        DarkOriginalAmountTextField(
            value = settlementAmountText,
            onValueChange = onSettlementAmountChange,
            placeholder = "来源结算金额（选填）",
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(modifier = Modifier.weight(2f)) {
                DarkOriginalAmountTextField(
                    value = settlementCurrencyCode,
                    onValueChange = onSettlementCurrencyCodeChange,
                    placeholder = "结算币种",
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                DarkOriginalAmountTextField(
                    value = settlementCurrencyPrecisionText,
                    onValueChange = onSettlementCurrencyPrecisionChange,
                    placeholder = "小数位",
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        DarkOriginalAmountTextField(
            value = channel,
            onValueChange = onChannelChange,
            placeholder = "渠道（选填）",
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        DarkOriginalAmountTextField(
            value = quotedRateText,
            onValueChange = onQuotedRateChange,
            placeholder = "渠道报价汇率（选填）",
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        DarkOriginalAmountTextField(
            value = quotedRateDirection,
            onValueChange = onQuotedRateDirectionChange,
            placeholder = "汇率方向（如 1 USD = 7.2 CNY）",
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = "原币来源",
            color = colors.muted,
            fontSize = 12.sp,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OriginalAmountSource.entries.forEach { option ->
                DarkChip(
                    text = option.displayLabel,
                    selected = option == source,
                    enabled = darkOriginalAmountFieldEditable(enabled, masked),
                    onClick = { onSourceChange(option) },
                )
            }
        }
        DarkOriginalAmountTextField(
            value = note,
            onValueChange = onNoteChange,
            placeholder = "原币备注（选填）",
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        DarkOriginalAmountTextField(
            value = referenceId,
            onValueChange = onReferenceIdChange,
            placeholder = "凭证号（选填）",
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        error?.takeIf { it.isNotBlank() }?.let { message ->
            Text(
                text = message,
                color = colors.signal,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun DarkOriginalAmountTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val masked = LocalAmountMask.current || LocalAppearancePreferences.current.amountMasked()
    val editable = darkOriginalAmountFieldEditable(enabled, masked)
    MochiTextField(
        value = darkOriginalAmountFieldDisplay(value, masked),
        onValueChange = { next -> if (editable) onValueChange(next) },
        modifier = modifier,
        placeholder = placeholder,
        enabled = editable,
        singleLine = true,
        clearButton = !masked,
    )
}
