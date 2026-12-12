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
import com.unifiedledger.domain.VOID_REASON_NOTE_MAX_LENGTH
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.ui.HIG_SUBMITTING_TEXT
import com.unifiedledger.ui.HIG_UNKNOWN_COMMIT_RETRY
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.P705CommitCheckOutcome
import com.unifiedledger.ui.VOID_IMPACT_STATEMENT
import com.unifiedledger.ui.VoidReasonDraft
import com.unifiedledger.ui.VoidReasonFieldUpdate
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_SECTION_INSET
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixGroupHeader
import com.unifiedledger.ui.miuix.MiuixNoticeLine
import com.unifiedledger.ui.miuix.MiuixNoticeTone
import com.unifiedledger.ui.miuix.MiuixPageLine
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.miuix.MiuixTextKey
import com.unifiedledger.ui.p705NoticeText
import com.unifiedledger.ui.p705RecheckStatusText
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.voidReasonCodeLabel
import com.unifiedledger.ui.voidReasonDraftRejection
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

// S4-2 (D-S4-2-1/D-S4-2-2/D-S4-2-3; spec §10.7): the HIG face of the void confirmation page. Same
// renderer, same pure decisions — the frozen five-value [VoidReasonCode] picker, the domain's
// [VOID_REASON_NOTE_MAX_LENGTH] bound inside the same label sentence, [voidReasonDraftRejection] as
// the confirm gate and the frozen [VOID_IMPACT_STATEMENT]. The reason text still reaches only visible
// text and `Modifier.semantics` labels — never a log line.
//
// 2026-12-12 外观迁移（D-375）：整页换成新族的件——提示是一句提示行（错误仍是 alert 播报），原因
// 五个选项是一张卡片里的单选行，补充说明仍是同一个输入框，影响说明是一句页面说明，动作是两枚文字键，
// 其中「确认作废」是危险动作所以取 error 色并排在最后。原来的横幅、旧族单选行、灰胶囊按钮与圆圈加载都
// 不再出现；门（提交中不重入、原因必填）与文案一个字都没动。
//
// D-S4-2-3: 作废 removes the transaction from the month and the flow (it stays recoverable from the
// recycle bin, as the P8 body's impact statement says), so 「确认作废」 keeps the destructive ink — in
// the new family that is the error-coloured text key ([higVoidConfirmKey]), never the main-colour
// primary button; every gate, sentence and confirmation step is the P8 body's.
//
// D-S4-2-5: this face renders no amount (the impact statement is the only number-free sentence).

/** The §9.1-style page heading, verbatim from the P8 body's title row. */
internal const val HIG_VOID_CONFIRM_TITLE: String = "作废交易"

/** The P8 body's section caption, verbatim. */
internal const val HIG_VOID_REASON_SECTION: String = "作废原因"

/** The P8 body's confirm key, verbatim. */
internal const val HIG_VOID_CONFIRM_ACTION: String = "确认作废"

/** The P8 body's cancel key, verbatim. */
internal const val HIG_VOID_CANCEL: String = "取消"

/**
 * The page's one dangerous action in the new family's vocabulary: the frozen word plus the fact that it
 * takes the error ink (`danger`) instead of the main colour. Pure, so the destructive-not-primary rule
 * is asserted without a composition (the old family's `HigButtonVariant.Destructive` no longer exists).
 */
internal data class HigVoidConfirmKey(
    val text: String,
    val danger: Boolean,
)

/** D-S4-2-3: 「确认作废」 is the error-coloured text key of this page. */
internal fun higVoidConfirmKey(): HigVoidConfirmKey = HigVoidConfirmKey(text = HIG_VOID_CONFIRM_ACTION, danger = true)

/**
 * G6 (r1 P2-5): the confirm key's availability — the host wired the call site, no commit is in flight
 * and the P8 body's mandatory-reason gate ([voidReasonDraftRejection]) admits the draft. The screen
 * reads this projection, so the assertion covers the rendered decision instead of a second copy of it.
 */
internal fun higVoidConfirmEnabled(
    wired: Boolean,
    submitting: Boolean,
    reason: VoidReasonDraft,
): Boolean = wired && !submitting && voidReasonDraftRejection(reason) == null

/** G6 (r1 P2-5): the cancel key's availability — wired AND no commit in flight (提交中不重入). */
internal fun higVoidCancelEnabled(
    wired: Boolean,
    submitting: Boolean,
): Boolean = wired && !submitting

/**
 * D-S4-2-1: the HIG face of the void confirmation page, entered from the host's per-screen guard.
 * The order of facts is the P8 body's: title / notice / reason picker / optional bounded note /
 * impact statement / actions / in-flight row. The 返回 gate is the P8 body's (always enabled).
 */
@Composable
internal fun HigVoidConfirmScreen(
    state: P503AppState.VoidConfirm,
    onUpdateReason: (VoidReasonFieldUpdate) -> Unit,
    onConfirm: (() -> Unit)?,
    onCancel: (() -> Unit)?,
    onRecheck: (() -> Unit)? = null,
) {
    val tokens = LocalUiTokens.current
    Column(
        modifier = Modifier.fillMaxSize().background(tokens.grouped),
    ) {
        HigSmallPageHeader(title = HIG_VOID_CONFIRM_TITLE, onBack = onCancel)
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
        ) {
            state.notice?.let { notice ->
                // V-17: the async rejection/stale outcome keeps its ASSERTIVE announcement (an error
                // tone is the alert role of the notice line).
                MiuixNoticeLine(text = p705NoticeText(notice), tone = MiuixNoticeTone.Error)
            }
            MiuixGroupHeader(HIG_VOID_REASON_SECTION)
            MiuixCardGroup(modifier = Modifier.selectableGroup()) {
                VoidReasonCode.entries.forEachIndexed { index, code ->
                    if (index > 0) MiuixRowDivider()
                    BasicComponent(
                        title = voidReasonCodeLabel(code),
                        titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                        onClick = { onUpdateReason(VoidReasonFieldUpdate.Code(code)) },
                        endActions = {
                            // 单选语义 (Role.RadioButton) 与旧族 HigCheckRow 相同：一组里只有一个原因。
                            RadioButton(selected = state.reason.code == code, onClick = null)
                        },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            // D-S4-2-2: the optional bounded note keeps its exact P8 field shape and its multi-line
            // input semantics.
            OutlinedTextField(
                value = state.reason.note,
                onValueChange = { onUpdateReason(VoidReasonFieldUpdate.Note(it)) },
                label = { Text("补充说明（可选，最多 $VOID_REASON_NOTE_MAX_LENGTH 字）") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 8.dp),
            )
            MiuixPageLine(text = VOID_IMPACT_STATEMENT)
            // 危险动作排最后一行：先取消（普通文字键），再「确认作废」（error 色文字键）。
            if (onCancel != null) {
                MiuixTextKey(
                    text = HIG_VOID_CANCEL,
                    onClick = onCancel,
                    enabled = higVoidCancelEnabled(wired = true, submitting = state.submitting),
                    modifier = Modifier.padding(horizontal = MIUIX_CARD_INSET),
                )
            }
            val confirmKey = higVoidConfirmKey()
            MiuixTextKey(
                text = confirmKey.text,
                onClick = { onConfirm?.invoke() },
                enabled =
                    higVoidConfirmEnabled(
                        wired = onConfirm != null,
                        submitting = state.submitting,
                        reason = state.reason,
                    ),
                danger = confirmKey.danger,
                modifier = Modifier.padding(horizontal = MIUIX_CARD_INSET),
            )
            if (state.submitting) {
                Spacer(Modifier.height(8.dp))
                HigP705SubmittingRow(onRecheck = onRecheck, outcome = state.checkOutcome)
            }
        }
    }
}

/**
 * The shared "commit in flight" row of this page: the frozen 「正在提交…」 line as one gray sentence,
 * and — only when the host still holds the retained request snapshot — the existing 「重新核对」 key
 * plus [p705RecheckStatusText]'s typed status, announced through the same ASSERTIVE live region the P8
 * row uses. The old family's spinner is gone: a state sentence is not a progress indicator, and
 * nothing in the row can carry an amount or a reason text into a log line.
 */
@Composable
internal fun HigP705SubmittingRow(
    onRecheck: (() -> Unit)?,
    outcome: P705CommitCheckOutcome = P705CommitCheckOutcome.NONE,
) {
    MiuixPageLine(text = HIG_SUBMITTING_TEXT)
    if (onRecheck != null) {
        MiuixTextKey(
            text = HIG_UNKNOWN_COMMIT_RETRY,
            onClick = onRecheck,
            modifier = Modifier.padding(horizontal = MIUIX_CARD_INSET),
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
