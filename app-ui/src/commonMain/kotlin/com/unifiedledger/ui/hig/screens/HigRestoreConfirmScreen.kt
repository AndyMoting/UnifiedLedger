package com.unifiedledger.ui.hig.screens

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
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.unifiedledger.application.RecycleBinRow
import com.unifiedledger.domain.VOID_REASON_NOTE_MAX_LENGTH
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.ui.RESTORE_IMPACT_STATEMENT
import com.unifiedledger.ui.RestoreConfirm
import com.unifiedledger.ui.VoidReasonDraft
import com.unifiedledger.ui.VoidReasonFieldUpdate
import com.unifiedledger.ui.components.hig.HigBanner
import com.unifiedledger.ui.components.hig.HigBannerKind
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigCheckRow
import com.unifiedledger.ui.p705NoticeText
import com.unifiedledger.ui.recycleBinRestoreAdmissible
import com.unifiedledger.ui.recycleBinRestoreStatusText
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.voidReasonCodeLabel
import com.unifiedledger.ui.voidReasonDraftRejection

// S4-2 (D-S4-2-1/D-S4-2-2/D-S4-2-3; spec §10.7): the HIG face of the nested restore confirmation. Same
// renderer, same pure decisions — the mandatory typed reason and its domain bound, the catalog
// revalidation result the bin row already carries ([recycleBinRestoreStatusText],
// [recycleBinRestoreAdmissible]), the per-operation marker and the frozen [RESTORE_IMPACT_STATEMENT].
// An inadmissible row still states the frozen rejection and offers no confirm (DP-9: the transaction
// stays voided).
//
// D-S4-2-3: 「确认恢复」 keeps the P8 body's primary action — a restore appends a corrective fact and
// overwrites nothing, so §9.13's destructive variant is NOT the honest skin here (it is used for
// 作废 and for the whole-ledger replace instead).
//
// D-S4-2-5: no amount is rendered on this face.

/** The §9.1-style page heading, verbatim from the P8 body's title row. */
internal const val HIG_RESTORE_CONFIRM_TITLE: String = "恢复交易"

/** The P8 body's section caption, verbatim. */
internal const val HIG_RESTORE_REASON_SECTION: String = "恢复原因"

/** The P8 body's confirm key, verbatim. */
internal const val HIG_RESTORE_CONFIRM_ACTION: String = "确认恢复"

/** The P8 body's cancel key, verbatim. */
internal const val HIG_RESTORE_CANCEL: String = "取消"

/** The P8 body's stale-row sentence, verbatim. */
internal const val HIG_RESTORE_ROW_MISSING: String = "无法定位该交易（回收站数据已刷新）。"

/** The P8 body's revalidation label, verbatim. */
internal const val HIG_RESTORE_REVALIDATION_LABEL: String = "目录重校验"

/** D-S4-2-3: the §9.13 variant of 「确认恢复」 (the P8 body's primary action, never destructive). */
internal fun higRestoreConfirmVariant(): HigButtonVariant = HigButtonVariant.Filled

/**
 * G6 (r1 P2-5): the confirm key's availability — the host wired the call site, the bin row is
 * admissible, no commit is in flight and the P8 body's mandatory-reason gate admits the draft. The
 * screen reads this projection.
 */
internal fun higRestoreConfirmEnabled(
    wired: Boolean,
    admissible: Boolean,
    submitting: Boolean,
    reason: VoidReasonDraft,
): Boolean = wired && admissible && !submitting && voidReasonDraftRejection(reason) == null

/** G6 (r1 P2-5): the cancel key's availability — wired AND no commit in flight (提交中不重入). */
internal fun higRestoreConfirmCancelEnabled(
    wired: Boolean,
    submitting: Boolean,
): Boolean = wired && !submitting

/**
 * D-S4-2-1: the HIG face of the nested restore confirmation, entered from the host's per-screen guard.
 * The order of facts is the P8 body's: title / notice / revalidation / reason picker / optional
 * bounded note / impact statement / actions / in-flight row. The 返回 gate is the P8 body's (always
 * enabled).
 */
@Composable
internal fun HigRestoreConfirmScreen(
    restore: RestoreConfirm,
    row: RecycleBinRow?,
    onUpdateReason: (VoidReasonFieldUpdate) -> Unit,
    onConfirm: (() -> Unit)?,
    onClose: (() -> Unit)?,
    onRecheck: (() -> Unit)? = null,
) {
    val tokens = LocalUiTokens.current
    val admissible = row?.let(::recycleBinRestoreAdmissible) ?: false
    Column(
        modifier = Modifier.fillMaxSize().background(tokens.grouped),
    ) {
        HigSmallPageHeader(title = HIG_RESTORE_CONFIRM_TITLE, onBack = onClose)
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8),
        ) {
            restore.notice?.let { notice ->
                // V-17: the same ASSERTIVE announcement the P8 body states on this notice.
                HigBanner(kind = HigBannerKind.Error, text = p705NoticeText(notice))
                Spacer(Modifier.height(tokens.spacing.s12))
            }
            if (row == null) {
                // The P8 body's stale-row line: error ink, no live region (unchanged urgency).
                Text(HIG_RESTORE_ROW_MISSING, style = tokens.type.footnote, color = tokens.negativeInk)
            } else {
                // r1 P2-4: the P8 body's ONE sentence, full-width colon included — the visible string
                // and the announcement are the same text again (a §9.6 key-value row dropped the
                // visible 「：」 while keeping it in its content description).
                Text(
                    text = "$HIG_RESTORE_REVALIDATION_LABEL：${recycleBinRestoreStatusText(row)}",
                    style = tokens.type.footnote,
                    color = tokens.label2,
                )
            }
            Spacer(Modifier.height(tokens.spacing.s12))
            Text(HIG_RESTORE_REASON_SECTION, style = tokens.type.footnote, color = tokens.label2)
            Spacer(Modifier.height(tokens.spacing.s8))
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(tokens.spacing.s8)) {
                VoidReasonCode.entries.forEach { code ->
                    HigCheckRow(
                        text = voidReasonCodeLabel(code),
                        selected = restore.reason.code == code,
                        onSelect = { onUpdateReason(VoidReasonFieldUpdate.Code(code)) },
                    )
                }
            }
            Spacer(Modifier.height(tokens.spacing.s12))
            // D-S4-2-2: the §9.12 floating field is single-line, so the optional bounded note keeps its
            // exact P8 field shape and its multi-line input semantics.
            OutlinedTextField(
                value = restore.reason.note,
                onValueChange = { onUpdateReason(VoidReasonFieldUpdate.Note(it)) },
                label = { Text("补充说明（可选，最多 $VOID_REASON_NOTE_MAX_LENGTH 字）") },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(tokens.spacing.s12))
            Text(RESTORE_IMPACT_STATEMENT, style = tokens.type.subhead, color = tokens.label2)
            Spacer(Modifier.height(tokens.spacing.s16))
            Row(
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.s12),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HigButton(
                    text = HIG_RESTORE_CONFIRM_ACTION,
                    onClick = { onConfirm?.invoke() },
                    variant = higRestoreConfirmVariant(),
                    size = HigButtonSize.Large,
                    enabled =
                        higRestoreConfirmEnabled(
                            wired = onConfirm != null,
                            admissible = admissible,
                            submitting = restore.submitting,
                            reason = restore.reason,
                        ),
                )
                if (onClose != null) {
                    HigButton(
                        text = HIG_RESTORE_CANCEL,
                        onClick = onClose,
                        variant = HigButtonVariant.Plain,
                        size = HigButtonSize.Large,
                        enabled = higRestoreConfirmCancelEnabled(wired = true, submitting = restore.submitting),
                    )
                }
            }
            if (restore.submitting) {
                Spacer(Modifier.height(tokens.spacing.s8))
                HigP705SubmittingRow(onRecheck = onRecheck, outcome = restore.checkOutcome)
            }
        }
    }
}
