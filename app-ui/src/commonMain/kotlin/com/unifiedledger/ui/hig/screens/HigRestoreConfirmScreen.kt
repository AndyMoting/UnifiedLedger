package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.RecycleBinRow
import com.unifiedledger.domain.VOID_REASON_NOTE_MAX_LENGTH
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.ui.HIG_SUBMITTING_TEXT
import com.unifiedledger.ui.HIG_UNKNOWN_COMMIT_RETRY
import com.unifiedledger.ui.P705CommitCheckOutcome
import com.unifiedledger.ui.RESTORE_IMPACT_STATEMENT
import com.unifiedledger.ui.RestoreConfirm
import com.unifiedledger.ui.VoidReasonDraft
import com.unifiedledger.ui.VoidReasonFieldUpdate
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_PAGE_TOP_INSET
import com.unifiedledger.ui.miuix.MIUIX_SECTION_INSET
import com.unifiedledger.ui.miuix.MIUIX_SHELL_BOTTOM_INSET
import com.unifiedledger.ui.miuix.MiuixBackLink
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixGroupHeader
import com.unifiedledger.ui.miuix.MiuixNoticeLine
import com.unifiedledger.ui.miuix.MiuixNoticeTone
import com.unifiedledger.ui.miuix.MiuixPageLine
import com.unifiedledger.ui.miuix.MiuixPrimaryButton
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.miuix.MiuixTextKey
import com.unifiedledger.ui.p705NoticeText
import com.unifiedledger.ui.p705RecheckStatusText
import com.unifiedledger.ui.recycleBinRestoreAdmissible
import com.unifiedledger.ui.recycleBinRestoreStatusText
import com.unifiedledger.ui.voidReasonCodeLabel
import com.unifiedledger.ui.voidReasonDraftRejection
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

// S4-2 (D-S4-2-1/D-S4-2-2/D-S4-2-3; spec §10.7): the nested restore confirmation. Same renderer, same
// pure decisions — the mandatory typed reason and its domain bound, the catalog revalidation result the
// bin row already carries ([recycleBinRestoreStatusText], [recycleBinRestoreAdmissible]), the
// per-operation marker and the frozen [RESTORE_IMPACT_STATEMENT]. An inadmissible row still states the
// frozen rejection and offers no confirm (DP-9: the transaction stays voided).
//
// 2026-12-12 外观迁移（D-375）：页头换成内容里的「‹ 返回」加大标题；通知与重校验各是一行说明；
// 五个原因选项进一张卡片，每行是组件库的 `BasicComponent` 加右端单选圈（选中的是同一个
// `restore.reason.code`，仍在一处 `selectableGroup` 里）；「确认恢复」是主按钮、「取消」是文字键。
// 恢复不覆盖任何东西（它追加一条纠正事实），所以这里没有危险动作，`error` 色只留给通知。
//
// D-S4-2-5: no amount is rendered on this face.

/** The page heading, verbatim from the P8 body's title row. */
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

/** 页尾留白：最后一个键不贴底。 */
private val HIG_RESTORE_CONFIRM_BOTTOM_GAP = 24.dp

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
 * D-S4-2-1: the nested restore confirmation, entered from the host's per-screen guard. The order of
 * facts is the P8 body's: title / notice / revalidation / reason picker / optional bounded note /
 * impact statement / actions / in-flight row. The 返回 gate is the P8 body's (always enabled).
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
    val admissible = row?.let(::recycleBinRestoreAdmissible) ?: false
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                // 推入页是叠在上一页之上的，自己必须铺底，否则上一页会透出来。
                .background(MiuixTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState())
                .padding(top = MIUIX_PAGE_TOP_INSET, bottom = MIUIX_SHELL_BOTTOM_INSET),
    ) {
        // D-375 第 3 条: 推入页没有顶栏，返回是内容里的一行「‹ 返回」加系统手势。本页的返回门与
        // P8 体一致：永远可用。
        if (onClose != null) {
            MiuixBackLink(label = HIG_SMALL_PAGE_BACK, onClick = onClose)
        }
        HigLargeTitle(title = HIG_RESTORE_CONFIRM_TITLE)
        restore.notice?.let { notice ->
            // V-17: the same ASSERTIVE announcement the P8 body states on this notice.
            MiuixNoticeLine(text = p705NoticeText(notice), tone = MiuixNoticeTone.Error)
        }
        if (row == null) {
            // The P8 body's stale-row line: error ink, no live region (unchanged urgency).
            MiuixPageLine(text = HIG_RESTORE_ROW_MISSING, color = MiuixTheme.colorScheme.error)
        } else {
            // r1 P2-4: the P8 body's ONE sentence, full-width colon included — the visible string and
            // the announcement are the same text again.
            MiuixPageLine(text = "$HIG_RESTORE_REVALIDATION_LABEL：${recycleBinRestoreStatusText(row)}")
        }
        MiuixGroupHeader(text = HIG_RESTORE_REASON_SECTION)
        MiuixCardGroup(modifier = Modifier.selectableGroup()) {
            VoidReasonCode.entries.forEachIndexed { index, code ->
                if (index > 0) MiuixRowDivider()
                BasicComponent(
                    title = voidReasonCodeLabel(code),
                    titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                    onClick = { onUpdateReason(VoidReasonFieldUpdate.Code(code)) },
                    endActions = {
                        RadioButton(selected = restore.reason.code == code, onClick = null)
                    },
                )
            }
        }
        // D-S4-2-2: the optional bounded note keeps its exact P8 field shape and its multi-line input
        // semantics (the field grows; the reason text still reaches only visible text and input events).
        OutlinedTextField(
            value = restore.reason.note,
            onValueChange = { onUpdateReason(VoidReasonFieldUpdate.Note(it)) },
            label = { Text("补充说明（可选，最多 $VOID_REASON_NOTE_MAX_LENGTH 字）") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_SECTION_INSET, vertical = 8.dp),
        )
        MiuixPageLine(text = RESTORE_IMPACT_STATEMENT)
        MiuixPrimaryButton(
            text = HIG_RESTORE_CONFIRM_ACTION,
            onClick = { onConfirm?.invoke() },
            enabled =
                higRestoreConfirmEnabled(
                    wired = onConfirm != null,
                    admissible = admissible,
                    submitting = restore.submitting,
                    reason = restore.reason,
                ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 4.dp),
        )
        if (onClose != null) {
            MiuixTextKey(
                text = HIG_RESTORE_CANCEL,
                onClick = onClose,
                enabled = higRestoreConfirmCancelEnabled(wired = true, submitting = restore.submitting),
                modifier = Modifier.padding(horizontal = MIUIX_SECTION_INSET),
            )
        }
        if (restore.submitting) {
            Spacer(Modifier.height(4.dp))
            HigRestoreSubmittingRow(onRecheck = onRecheck, outcome = restore.checkOutcome)
        }
        Spacer(Modifier.height(HIG_RESTORE_CONFIRM_BOTTOM_GAP))
    }
}

/**
 * The shared "commit in flight" row of this batch's two correction surfaces, in the new family: the
 * frozen 「正在提交…」 line, and — only when the host still holds the retained request snapshot — the
 * existing 「重新核对」 key plus [p705RecheckStatusText]'s typed status, announced through the same
 * ASSERTIVE live region the P8 row uses.
 *
 * The old family's [HigP705SubmittingRow] stays the void page's row (that page is not part of this
 * batch); this page states the same facts with the library's text and key, and states no other word.
 */
@Composable
private fun HigRestoreSubmittingRow(
    onRecheck: (() -> Unit)?,
    outcome: P705CommitCheckOutcome = P705CommitCheckOutcome.NONE,
) {
    MiuixPageLine(text = HIG_SUBMITTING_TEXT)
    if (onRecheck != null) {
        MiuixTextKey(
            text = HIG_UNKNOWN_COMMIT_RETRY,
            onClick = onRecheck,
            modifier = Modifier.padding(horizontal = MIUIX_SECTION_INSET),
        )
        val status = p705RecheckStatusText(outcome)
        if (status != null) {
            Text(
                text = status,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = MIUIX_SECTION_INSET, vertical = 4.dp)
                        // V-17: the re-check outcome is an async outcome, announced on change with the
                        // same assertive live region as the void/restore notices.
                        .semantics {
                            contentDescription = status
                            liveRegion = LiveRegionMode.Assertive
                        },
            )
        }
    }
}
