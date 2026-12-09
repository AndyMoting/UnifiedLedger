package com.unifiedledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.RefundReceiptDraft
import com.unifiedledger.application.TypedEntryDraft
import com.unifiedledger.ui.components.hig.HigActionBar
import com.unifiedledger.ui.components.hig.HigActionBarAction
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.theme.LocalUiDesignFamily
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.UiDesignFamily
import com.unifiedledger.ui.theme.glass.HigGlassBackdropProvider
import com.unifiedledger.ui.theme.glass.HigGlassLayer
import com.unifiedledger.ui.theme.glass.rememberHigGlassBackdrop

/**
 * Awaiting-confirmation screen (spec section 7.3.4). Shows the complete attempted snapshot; cancel
 * performs no save. Confirming enters the single-submission-lock Submitting state. The title and
 * the field rows are the type-aware presentation of [confirmationTitle]/[confirmationRows]; the
 * account and category lines render the display labels carried by the state (P5-04.3), which the
 * reducer falls back to the draft's id value when the host resolves no label.
 */
@Composable
internal fun P503ConfirmationScreen(
    draft: TypedEntryDraft,
    currencyCode: String,
    currencyPrecision: Int,
    labels: ConfirmationLabels,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    confirmEnabled: Boolean = true,
    cancelEnabled: Boolean = true,
) {
    // D-S3-2 (spec §3.2): the family dispatches inside the screen; the P8 body below is byte-identical
    // and the HIG branch is the same page with the §9.13 bottom action bar (G5) as its own fourth glass
    // mount point (D-S3-8). Every string, row and callback is the one the P8 branch renders.
    if (LocalUiDesignFamily.current == UiDesignFamily.HIG) {
        HigConfirmationFace(
            draft = draft,
            currencyCode = currencyCode,
            currencyPrecision = currencyPrecision,
            labels = labels,
            onCancel = onCancel,
            onConfirm = onConfirm,
            confirmEnabled = confirmEnabled,
            cancelEnabled = cancelEnabled,
        )
        return
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
    ) {
        Text(
            confirmationTitle(draft),
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.height(8.dp))
        confirmationRows(draft, labels, currencyCode, currencyPrecision).forEach { row ->
            Text("${row.label}：${row.value}", style = MaterialTheme.typography.bodyMedium)
        }
        // P8-03 i2b (D-312; spec section 2.2): a refund carries no note, so no absent-value 备注
        // line is rendered for it.
        if (draft !is RefundReceiptDraft) {
            Text("备注：${draft.note.ifEmpty { "—" }}", style = MaterialTheme.typography.bodyMedium)
        }
        Text("发生时间：${draft.occurredAt?.let(::occurredAtDisplayText) ?: "—"}", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCancel, enabled = cancelEnabled) {
                Text("取消")
            }
            Button(onClick = onConfirm, enabled = confirmEnabled) {
                Text("确认提交")
            }
        }
    }
}

/**
 * The HIG face of the confirmation page (G5; spec §9.13/§10.6): the identical rows and the identical
 * copy as the P8 body, in the token layer's type roles, with the bottom action bar as the page's own
 * controller. The bar is §7.4's fourth glass mount, so [HigGlassBackdropProvider] publishes the handle
 * for the whole page while [HigGlassLayer] registers only the content the bar samples — the bar stays
 * outside that layer (§7.3: a surface never samples its own labels; F1).
 *
 * The two actions keep the frozen words 取消 / 确认提交 — they are the same events the P8 buttons
 * dispatch, and D-S3-1 freezes the copy.
 */
@Composable
private fun HigConfirmationFace(
    draft: TypedEntryDraft,
    currencyCode: String,
    currencyPrecision: Int,
    labels: ConfirmationLabels,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    confirmEnabled: Boolean,
    cancelEnabled: Boolean,
) {
    val tokens = LocalUiTokens.current
    val backdrop = rememberHigGlassBackdrop()
    // F1 (spec §7.3/§7.4): the handle is published for the WHOLE page, while the sampling layer wraps
    // only the content column — the action bar is the content's SIBLING, so a handle published inside
    // the content could never reach it (the mount would silently paint the flat token face).
    HigGlassBackdropProvider(backdrop = backdrop) {
        Column(Modifier.fillMaxSize().background(tokens.grouped)) {
            HigGlassLayer(
                backdrop = backdrop,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                ) {
                    Text(
                        confirmationTitle(draft),
                        style = tokens.type.title2,
                        color = tokens.label,
                    )
                    Spacer(Modifier.height(8.dp))
                    confirmationRows(draft, labels, currencyCode, currencyPrecision).forEach { row ->
                        Text(
                            // F5 (D-S3-9): the amount rows' display goes through the mask; the row's
                            // value, the draft and everything else keep the unmasked text.
                            "${row.label}：${higConfirmationRowValue(row, currencyCode, LocalAmountMask.current)}",
                            style = tokens.type.body,
                            color = tokens.label,
                        )
                    }
                    if (draft !is RefundReceiptDraft) {
                        Text(
                            "备注：${draft.note.ifEmpty { "—" }}",
                            style = tokens.type.body,
                            color = tokens.label,
                        )
                    }
                    Text(
                        "发生时间：${draft.occurredAt?.let(::occurredAtDisplayText) ?: "—"}",
                        style = tokens.type.body,
                        color = tokens.label,
                    )
                }
            }
            HigActionBar(
                leading =
                    HigActionBarAction(
                        label = "取消",
                        variant = HigButtonVariant.Plain,
                        enabled = cancelEnabled,
                        onClick = onCancel,
                    ),
                trailing =
                    HigActionBarAction(
                        label = "确认提交",
                        variant = HigButtonVariant.Filled,
                        enabled = confirmEnabled,
                        onClick = onConfirm,
                    ),
            )
        }
    }
}

/**
 * F5 (D-S3-9): one confirmation row's DISPLAY value, masked when `LocalAmountMask` is on.
 *
 * Only the rows whose value carries an amount are touched. `confirmationRows` renders an amount as
 * `<text> <CURRENCY>` and any other value (the refund's `date · category` original-transaction line, or
 * the absent placeholder `—`) keeps its own shape, so the rule is structural rather than a list of
 * labels: a value ending in the page's currency code is the amount the contract builds, and masking it
 * never changes the amount itself. Pure, so the rule is asserted without a composition.
 */
internal fun higConfirmationRowValue(
    row: ConfirmationRow,
    currencyCode: String,
    masked: Boolean,
): String {
    if (!masked) return row.value
    val amountSuffix = " $currencyCode"
    return if (row.value.endsWith(amountSuffix)) maskAmountText(row.value) else row.value
}
