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
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.hig.screens.MiuixCardText
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_PAGE_TOP_INSET
import com.unifiedledger.ui.miuix.MIUIX_SECTION_INSET
import com.unifiedledger.ui.miuix.MIUIX_SHELL_BOTTOM_INSET
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixPrimaryButton
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.miuix.MiuixTextKey
import com.unifiedledger.ui.theme.LocalUiDesignFamily
import com.unifiedledger.ui.theme.UiDesignFamily
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
    // and the HIG branch is the same page on the component-library family (D-375): a large title, one
    // card of rows and the two keys as the content's last lines. Every string, row and callback is the
    // one the P8 branch renders.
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

/** 标题与卡片之间的呼吸、动作组前的 12dp 与页尾留白。 */
private val HIG_CONFIRMATION_ACTION_GAP = 12.dp
private val HIG_CONFIRMATION_BOTTOM_GAP = 24.dp

/**
 * The confirmation page on the component-library pushed-page pattern (D-375): the type-aware title is
 * the page's large title, every field is one row of a single card, and the two keys are the content's
 * own last lines — no fixed bottom bar any more, so 取消 / 确认提交 scroll with the facts the way the
 * transaction detail's action column does.
 *
 * Every word is the P8 body's: one row states exactly the `label：value` string the P8 body paints (a
 * single text node, not a label/value pair), so the device-side confirm-step traversal that waits for
 * 「发生时间：…」 keeps matching the same text. The amount rows go through [higConfirmationRowValue]
 * (F5, D-S3-9) at the render site; the row value, the draft and the note keep the unmasked text.
 *
 * The two actions keep the frozen words 取消 / 确认提交 — they are the same events the P8 buttons
 * dispatch and D-S3-1 freezes the copy. 确认提交 is the page's one primary key; 取消 is its secondary
 * text key, and both keep the host's existing gates ([confirmEnabled] / [cancelEnabled]) verbatim.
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
    val masked = LocalAmountMask.current
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                // 这一面替换整个外壳，自己必须铺底，否则上一页会透出来。
                .background(MiuixTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState())
                .padding(top = MIUIX_PAGE_TOP_INSET, bottom = MIUIX_SHELL_BOTTOM_INSET),
    ) {
        HigLargeTitle(title = confirmationTitle(draft))
        MiuixCardGroup {
            confirmationRows(draft, labels, currencyCode, currencyPrecision).forEachIndexed { index, row ->
                if (index > 0) MiuixRowDivider()
                // F5 (D-S3-9): the amount rows' display goes through the mask; the row's value, the
                // draft and everything else keep the unmasked text.
                MiuixCardText(
                    text = "${row.label}：${higConfirmationRowValue(row, currencyCode, masked)}",
                    color = MiuixTheme.colorScheme.onBackground,
                )
            }
            // P8-03 i2b (D-312; spec section 2.2): a refund carries no note, so no absent-value 备注
            // row is rendered for it.
            if (draft !is RefundReceiptDraft) {
                MiuixRowDivider()
                MiuixCardText(
                    text = "备注：${draft.note.ifEmpty { "—" }}",
                    color = MiuixTheme.colorScheme.onBackground,
                )
            }
            MiuixRowDivider()
            MiuixCardText(
                text = "发生时间：${draft.occurredAt?.let(::occurredAtDisplayText) ?: "—"}",
                color = MiuixTheme.colorScheme.onBackground,
            )
        }
        Spacer(Modifier.height(HIG_CONFIRMATION_ACTION_GAP))
        // D-375：确认提交是这一页唯一的推进动作，取消是它下面的文字键。
        MiuixPrimaryButton(
            text = "确认提交",
            onClick = onConfirm,
            enabled = confirmEnabled,
            modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
        )
        MiuixTextKey(
            text = "取消",
            onClick = onCancel,
            enabled = cancelEnabled,
            modifier = Modifier.padding(horizontal = MIUIX_SECTION_INSET),
        )
        Spacer(Modifier.height(HIG_CONFIRMATION_BOTTOM_GAP))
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
