package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.theme.DarkLedgerTheme

/** Refund labels end in an amount and a local timestamp. Categories can contain separators. */
internal fun darkRefundOptionLabel(
    label: String,
    masked: Boolean,
): String {
    if (!masked) return label
    val separator = " · "
    val timeStart = label.lastIndexOf(separator)
    if (timeStart <= 0) return maskAmountText(label)
    val amountStart = label.lastIndexOf(separator, timeStart - 1)
    if (amountStart < 0 || amountStart + separator.length >= timeStart) return maskAmountText(label)
    val start = amountStart + separator.length
    return label.take(start) + maskAmountText(label.substring(start, timeStart)) + label.substring(timeStart)
}

private fun darkRowIsCreditExpenseRefund(row: ImportReviewRow): Boolean = row.candidateKind == "credit_expense" && row.paymentProfileVariant == "credit_expense_refund"

private fun darkRowIsMixedPayment(row: ImportReviewRow): Boolean = row.candidateKind == "mixed_payment"

/**
 * The extra decision inputs the dark preview and pending cards render for the two candidate
 * shapes whose draft fields have no chip/selector control: a credit refund's original transaction
 * and a mixed payment's exact two-leg amount split. Every change is forwarded immediately so the
 * owning controller writes it into its drafts map.
 */
@Composable
internal fun DarkImportDecisionExtraInputs(
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
    refundOriginalOptions: List<DarkImportRefundOriginalOption>,
    onSelectOriginalTransaction: (String) -> Unit,
    onUpdateAssetLegAmount: (String) -> Unit,
    onUpdateCreditLegAmount: (String) -> Unit,
    refundOriginalOptionsError: String? = null,
    refundOriginalOptionsLoading: Boolean = false,
    onRetryRefundOriginalOptions: (() -> Unit)? = null,
    targetMixedPrecision: Int? = null,
    editable: Boolean = true,
) {
    val isRefund = darkRowIsCreditExpenseRefund(item.row)
    val isMixed = darkRowIsMixedPayment(item.row)
    if (!isRefund && !isMixed) return
    val masked = LocalAmountMask.current
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (isRefund) {
            Text(
                text = "原交易",
                color = colors.muted,
                fontSize = 11.sp,
            )
            if (refundOriginalOptionsLoading) {
                Text(
                    text = "正在读取可退原交易…",
                    color = colors.muted,
                    fontSize = 11.sp,
                )
            }
            if (refundOriginalOptionsError != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = refundOriginalOptionsError,
                        color = colors.signalText,
                        fontSize = 11.sp,
                        modifier = Modifier.weight(1f),
                    )
                    if (onRetryRefundOriginalOptions != null) {
                        Text(
                            text = "重试",
                            color = colors.accentText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier =
                                Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(role = Role.Button, onClick = onRetryRefundOriginalOptions)
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            val options = refundOriginalOptions.take(12)
            if (options.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    options.forEach { option ->
                        DarkChip(
                            text = darkRefundOptionLabel(option.label, masked),
                            selected = decision.originalTransactionId?.value == option.transactionId,
                            enabled = editable,
                            onClick = { onSelectOriginalTransaction(option.transactionId) },
                        )
                    }
                }
                Text(
                    text = "最多展示前 12 笔可退原交易，也可手动填写编号",
                    color = colors.faint,
                    fontSize = 11.sp,
                )
            }
            DarkImportInputField(
                value = decision.originalTransactionId?.value.orEmpty(),
                placeholder = "填写原交易编号",
                enabled = editable,
                onValueChange = onSelectOriginalTransaction,
            )
            if (decision.originalTransactionId == null) {
                Text(
                    text = "信用退款需关联原交易，可点选记录或手动输入编号",
                    color = colors.signalText,
                    fontSize = 11.sp,
                )
            }
        }
        if (isMixed) {
            val sourcePrecision = darkImportAmountPrecision(item.row)
            val precision = targetMixedPrecision
            val split = darkDecisionMixedSplit(item, decision, targetMixedPrecision)
            val totalText =
                item.row.amountMinor?.let { total ->
                    if (precision == null) {
                        null
                    } else {
                        val normalized = darkNormalizeMinorPrecisionExact(total, sourcePrecision, precision)
                        normalized?.let { formatMinorUnits(it, precision) }
                    }
                } ?: "未知"
            Text(
                text = "混合支付拆分（总金额 ${darkDisplayAmount(totalText, masked)}）",
                color = colors.muted,
                fontSize = 11.sp,
            )
            val displayPrecision = precision ?: sourcePrecision
            DarkImportInputField(
                value = darkDecisionAssetLegText(decision, displayPrecision),
                placeholder = "资产支付金额",
                maskWhenUnfocused = masked,
                isError = split.error != null && split.assetLegMinor == null,
                enabled = editable,
                onValueChange = onUpdateAssetLegAmount,
            )
            DarkImportInputField(
                value = darkDecisionCreditLegText(decision, displayPrecision),
                placeholder = "信用支付金额",
                maskWhenUnfocused = masked,
                isError = split.error != null && split.creditLegMinor == null,
                enabled = editable,
                onValueChange = onUpdateCreditLegAmount,
            )
            split.error?.let { error ->
                Text(
                    text = darkMixedPaymentSplitErrorText(error),
                    color = colors.signalText,
                    fontSize = 11.sp,
                )
            }
            if (split.isValid) {
                Text(
                    text = "两部分金额之和已等于总金额",
                    color = colors.green,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
private fun DarkImportInputField(
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    isError: Boolean = false,
    maskWhenUnfocused: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius)
    var focused by remember { mutableStateOf(false) }
    val hidden = maskWhenUnfocused && (!enabled || !focused)
    BasicTextField(
        value = darkDisplayAmount(value, hidden),
        onValueChange = { if (!hidden) onValueChange(it) },
        singleLine = true,
        enabled = enabled,
        textStyle = TextStyle(color = if (enabled) colors.ink else colors.faint, fontSize = 14.sp),
        cursorBrush = SolidColor(colors.accent),
        modifier =
            Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused }
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, if (isError) colors.signal else colors.line2, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        decorationBox = { inner ->
            Box(modifier = Modifier.fillMaxWidth()) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        color = colors.faint,
                        fontSize = 14.sp,
                    )
                }
                inner()
            }
        },
    )
}
