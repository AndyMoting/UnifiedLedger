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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.unifiedledger.domain.VOID_REASON_NOTE_MAX_LENGTH
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.ui.HIG_SUBMITTING_TEXT
import com.unifiedledger.ui.HIG_UNKNOWN_COMMIT_RETRY
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.P705CommitCheckOutcome
import com.unifiedledger.ui.VOID_IMPACT_STATEMENT
import com.unifiedledger.ui.VoidReasonDraft
import com.unifiedledger.ui.VoidReasonFieldUpdate
import com.unifiedledger.ui.components.hig.HigBanner
import com.unifiedledger.ui.components.hig.HigBannerKind
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigCheckRow
import com.unifiedledger.ui.components.hig.HigLoading
import com.unifiedledger.ui.components.hig.HigLoadingStyle
import com.unifiedledger.ui.p705NoticeText
import com.unifiedledger.ui.p705RecheckStatusText
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.voidReasonCodeLabel
import com.unifiedledger.ui.voidReasonDraftRejection

// S4-2 (D-S4-2-1/D-S4-2-2/D-S4-2-3; spec §10.7): the HIG face of the void confirmation page. Same
// renderer, same pure decisions — the frozen five-value [VoidReasonCode] picker, the domain's
// [VOID_REASON_NOTE_MAX_LENGTH] bound inside the same label sentence, [voidReasonDraftRejection] as
// the confirm gate and the frozen [VOID_IMPACT_STATEMENT]. The reason text still reaches only visible
// text and `Modifier.semantics` labels — never a log line.
//
// D-S4-2-3: 作废 removes the transaction from the month and the flow (it stays recoverable from the
// recycle bin, as the P8 body's impact statement says), so 「确认作废」 takes the §9.13 destructive
// variant instead of the main colour; every gate, sentence and confirmation step is the P8 body's.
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
 * D-S4-2-3: the §9.13 variant of 「确认作废」. Pure, so the destructive-not-primary rule is asserted
 * without a composition.
 */
internal fun higVoidConfirmVariant(): HigButtonVariant = HigButtonVariant.Destructive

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
                    .padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8),
        ) {
            state.notice?.let { notice ->
                // V-17: the async rejection/stale outcome keeps its ASSERTIVE announcement (the §9.21
                // error banner is the alert role).
                HigBanner(kind = HigBannerKind.Error, text = p705NoticeText(notice))
                Spacer(Modifier.height(tokens.spacing.s12))
            }
            Text(HIG_VOID_REASON_SECTION, style = tokens.type.footnote, color = tokens.label2)
            Spacer(Modifier.height(tokens.spacing.s8))
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(tokens.spacing.s8)) {
                VoidReasonCode.entries.forEach { code ->
                    HigCheckRow(
                        text = voidReasonCodeLabel(code),
                        selected = state.reason.code == code,
                        onSelect = { onUpdateReason(VoidReasonFieldUpdate.Code(code)) },
                    )
                }
            }
            Spacer(Modifier.height(tokens.spacing.s12))
            // D-S4-2-2: the §9.12 floating field is single-line and has no multi-line growth, so the
            // optional bounded note keeps its exact P8 field shape and its multi-line input semantics.
            OutlinedTextField(
                value = state.reason.note,
                onValueChange = { onUpdateReason(VoidReasonFieldUpdate.Note(it)) },
                label = { Text("补充说明（可选，最多 $VOID_REASON_NOTE_MAX_LENGTH 字）") },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(tokens.spacing.s12))
            Text(VOID_IMPACT_STATEMENT, style = tokens.type.subhead, color = tokens.label2)
            Spacer(Modifier.height(tokens.spacing.s16))
            Row(
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.s12),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HigButton(
                    text = HIG_VOID_CONFIRM_ACTION,
                    onClick = { onConfirm?.invoke() },
                    variant = higVoidConfirmVariant(),
                    size = HigButtonSize.Large,
                    enabled = higVoidConfirmEnabled(wired = onConfirm != null, submitting = state.submitting, reason = state.reason),
                )
                if (onCancel != null) {
                    HigButton(
                        text = HIG_VOID_CANCEL,
                        onClick = onCancel,
                        variant = HigButtonVariant.Plain,
                        size = HigButtonSize.Large,
                        enabled = higVoidCancelEnabled(wired = true, submitting = state.submitting),
                    )
                }
            }
            if (state.submitting) {
                Spacer(Modifier.height(tokens.spacing.s8))
                HigP705SubmittingRow(onRecheck = onRecheck, outcome = state.checkOutcome)
            }
        }
    }
}

/**
 * The shared "commit in flight" row of this batch's two correction surfaces (the P8 file's private
 * [P705SubmittingRow] is not reachable from this package, so the HIG shape is restated here once).
 *
 * Same facts as the P8 body: the frozen 「正在提交…」 line, and — only when the host still holds the
 * retained request snapshot — the existing 「重新核对」 key plus [p705RecheckStatusText]'s typed
 * status, announced through the same ASSERTIVE live region the P8 row uses. No
 * `minimumInteractiveComponentSize` is added (the §9.13 button already carries the touch floor).
 */
@Composable
internal fun HigP705SubmittingRow(
    onRecheck: (() -> Unit)?,
    outcome: P705CommitCheckOutcome = P705CommitCheckOutcome.NONE,
) {
    val tokens = LocalUiTokens.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        HigLoading(style = HigLoadingStyle.Circle)
        Spacer(Modifier.width(tokens.spacing.s8))
        Text(HIG_SUBMITTING_TEXT, style = tokens.type.footnote, color = tokens.label2)
        if (onRecheck != null) {
            Spacer(Modifier.width(tokens.spacing.s8))
            HigButton(
                text = HIG_UNKNOWN_COMMIT_RETRY,
                onClick = onRecheck,
                variant = HigButtonVariant.Gray,
                size = HigButtonSize.Medium,
            )
            val status = p705RecheckStatusText(outcome)
            if (status != null) {
                Spacer(Modifier.width(tokens.spacing.s8))
                Text(
                    text = status,
                    style = tokens.type.footnote,
                    color = tokens.label2,
                    // V-17: the re-check outcome is an async outcome, announced on change with the
                    // same assertive live region as the void/restore notices.
                    modifier =
                        Modifier.semantics {
                            contentDescription = status
                            liveRegion = LiveRegionMode.Assertive
                        },
                )
            }
        }
    }
}
