package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.unifiedledger.ui.BACKUP_EXPORT_PASSWORD_LABEL
import com.unifiedledger.ui.BackupRestoreSwitchResult
import com.unifiedledger.ui.LocalUiPresentationProfile
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.RESTORE_REPLACE_WARNING
import com.unifiedledger.ui.RestorePreflightResult
import com.unifiedledger.ui.components.hig.HigBanner
import com.unifiedledger.ui.components.hig.HigBannerKind
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigGroupedList
import com.unifiedledger.ui.components.hig.HigLoading
import com.unifiedledger.ui.components.hig.HigLoadingStyle
import com.unifiedledger.ui.components.hig.HigRow
import com.unifiedledger.ui.restorePreflightConfirmEnabled
import com.unifiedledger.ui.restorePreflightOutcomeIsError
import com.unifiedledger.ui.restorePreflightOutcomeText
import com.unifiedledger.ui.restorePreviewLines
import com.unifiedledger.ui.restoreSwitchConfirmEnabled
import com.unifiedledger.ui.restoreSwitchOutcomeIsError
import com.unifiedledger.ui.restoreSwitchOutcomeText
import com.unifiedledger.ui.theme.LocalUiTokens

// S4-2 (D-S4-2-1/D-S4-2-2; spec §10.7): the HIG face of the restore confirm & switch surface. Same
// renderer over the same pure decisions — [restorePreflightConfirmEnabled],
// [restoreSwitchConfirmEnabled], [restorePreflightOutcomeText], [restoreSwitchOutcomeText] and
// [restorePreviewLines] are imported from the P8 body's own presentation file, so the two-phase
// gates, the seven ruled preview fields and the typed outcome sentences cannot drift between the
// families. The preview still reads `LocalUiPresentationProfile` (the D-369 C timestamp role), so the
// Android `(ANDROID, HIG)` composition shows the same Asia/Shanghai instant the P8 body does.
//
// D-S4-2-2: the frozen replace warning keeps its error ink as plain text instead of becoming a
// §9.21 banner — a banner publishes a live region, and the P8 body announces neither this warning nor
// the preview (only the two async outcome banners are live regions there).
//
// D-S4-2-5: no amount is rendered (a byte size, versions, identities, digests and row counts only).

/** The §9.1-style page heading, verbatim from the P8 body's title row (D-S4-2-2). */
internal const val HIG_RESTORE_TITLE: String = "恢复备份"

/** The P8 body's phase-1 key, verbatim. */
internal const val HIG_RESTORE_PREFLIGHT_ACTION: String = "读取备份"

/** The P8 body's phase-2 key, verbatim. */
internal const val HIG_RESTORE_SWITCH_ACTION: String = "确认替换当前账本并恢复"

/** The P8 body's preflight in-flight sentence, verbatim (no live region in the P8 body). */
internal const val HIG_RESTORE_PREFLIGHT_RUNNING: String = "正在读取备份容器…"

/** The P8 body's switch in-flight sentence, verbatim (no live region in the P8 body). */
internal const val HIG_RESTORE_CONFIRM_RUNNING: String = "正在切换账本，请勿离开…"

/** The §9.21 banner kind of one typed preflight outcome, or `null` when none has landed. */
internal fun higRestorePreflightOutcomeKind(outcome: RestorePreflightResult?): HigBannerKind? =
    when {
        outcome == null -> null
        restorePreflightOutcomeIsError(outcome) -> HigBannerKind.Error
        else -> HigBannerKind.Info
    }

/** The §9.21 banner kind of one typed switch outcome, or `null` when none has landed. */
internal fun higRestoreSwitchOutcomeKind(outcome: BackupRestoreSwitchResult?): HigBannerKind? =
    when {
        outcome == null -> null
        restoreSwitchOutcomeIsError(outcome) -> HigBannerKind.Error
        else -> HigBannerKind.Info
    }

/**
 * D-S4-2-3: the §9.13 variant of 「确认替换当前账本并恢复」. Replacing the whole ledger is an
 * overwrite, so §9.13's 「破坏性操作用 destructive，不用主色」 applies; pure, so the assertion needs no
 * composition.
 */
internal fun higRestoreSwitchVariant(): HigButtonVariant = HigButtonVariant.Destructive

/**
 * G6 (r1 P2-5): the phase-1 key's availability as ONE pure projection: the host wired the call site
 * AND the P8 body's own gate admits the draft. The screen reads this function, so the assertion
 * covers the rendered decision instead of a second copy of it.
 */
internal fun higRestorePreflightEnabled(
    password: String,
    runningPreflight: Boolean,
    runningConfirm: Boolean,
    wired: Boolean,
): Boolean = wired && restorePreflightConfirmEnabled(password, runningPreflight, runningConfirm)

/** G6 (r1 P2-5): the phase-2 key's availability — wired AND the P8 body's [restoreSwitchConfirmEnabled]. */
internal fun higRestoreSwitchEnabled(
    confirmable: Boolean,
    wired: Boolean,
): Boolean = wired && confirmable

/** G6 (r1 P2-5): the page exit's availability — the P8 body's 提交中不重入 gate on 返回. */
internal fun higRestoreBackEnabled(
    runningPreflight: Boolean,
    runningConfirm: Boolean,
): Boolean = !runningPreflight && !runningConfirm

/**
 * D-S4-2-1: the HIG face of the restore surface, entered from the host's per-screen guard. The order
 * of facts is the P8 body's: title / preflight banner / switch banner / masked password / phase-1 key
 * / replace warning + seven preview rows + phase-2 key / in-flight lines.
 */
@Composable
internal fun HigRestoreScreen(
    state: P503AppState.BackupRestore,
    onUpdatePassword: (String) -> Unit,
    onPreflight: (() -> Unit)?,
    onConfirmSwitch: (() -> Unit)?,
    onCancel: (() -> Unit)?,
) {
    val tokens = LocalUiTokens.current
    val presentationProfile = LocalUiPresentationProfile.current
    Column(
        modifier = Modifier.fillMaxSize().background(tokens.grouped),
    ) {
        HigSmallPageHeader(
            title = HIG_RESTORE_TITLE,
            onBack = onCancel,
            backEnabled = higRestoreBackEnabled(state.runningPreflight, state.runningConfirm),
        )
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8),
        ) {
            val preflightKind = higRestorePreflightOutcomeKind(state.preflightOutcome)
            val preflightText = restorePreflightOutcomeText(state.preflightOutcome)
            if (preflightKind != null && preflightText != null) {
                HigBanner(kind = preflightKind, text = preflightText)
                Spacer(Modifier.height(tokens.spacing.s12))
            }
            val switchKind = higRestoreSwitchOutcomeKind(state.confirmOutcome)
            val switchText = restoreSwitchOutcomeText(state.confirmOutcome)
            if (switchKind != null && switchText != null) {
                HigBanner(kind = switchKind, text = switchText)
                Spacer(Modifier.height(tokens.spacing.s12))
            }
            // D-S4-2-2: the §9.12 floating field cannot express a password transform (no
            // `visualTransformation` parameter, and its file is outside this batch's write scope), so
            // the masked field keeps its exact P8 shape and behaviour.
            OutlinedTextField(
                value = state.password,
                onValueChange = onUpdatePassword,
                label = { Text(BACKUP_EXPORT_PASSWORD_LABEL) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(tokens.spacing.s12))
            HigButton(
                text = HIG_RESTORE_PREFLIGHT_ACTION,
                onClick = { onPreflight?.invoke() },
                variant = HigButtonVariant.Filled,
                size = HigButtonSize.Large,
                enabled =
                    higRestorePreflightEnabled(
                        password = state.password,
                        runningPreflight = state.runningPreflight,
                        runningConfirm = state.runningConfirm,
                        wired = onPreflight != null,
                    ),
            )
            val preview = state.preview
            if (preview != null) {
                Spacer(Modifier.height(tokens.spacing.s16))
                // The frozen explicit-replace warning (P8 error ink; plain text, see the file header).
                Text(RESTORE_REPLACE_WARNING, style = tokens.type.subhead, color = tokens.negativeInk)
                Spacer(Modifier.height(tokens.spacing.s8))
                // The seven ruled preview fields, one §9.6 row each — same lines, same order, same
                // profile-dependent timestamp; nothing omitted or shortened.
                val lines = restorePreviewLines(preview, presentationProfile)
                // r1 P2-1: `flush` — the parent scrolling column already carries the §9.6 page inset,
                // so the grouped card must not add a second 16 (double inset → 32).
                HigGroupedList(flush = true) {
                    lines.forEachIndexed { index, line ->
                        HigRow(
                            title = line,
                            showDivider = index < lines.lastIndex,
                        )
                    }
                }
                Spacer(Modifier.height(tokens.spacing.s16))
                HigButton(
                    text = HIG_RESTORE_SWITCH_ACTION,
                    onClick = { onConfirmSwitch?.invoke() },
                    variant = higRestoreSwitchVariant(),
                    size = HigButtonSize.Large,
                    enabled = higRestoreSwitchEnabled(confirmable = restoreSwitchConfirmEnabled(state), wired = onConfirmSwitch != null),
                )
            }
            if (state.runningPreflight) {
                Spacer(Modifier.height(tokens.spacing.s8))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HigLoading(style = HigLoadingStyle.Circle)
                    Spacer(Modifier.width(tokens.spacing.s8))
                    Text(HIG_RESTORE_PREFLIGHT_RUNNING, style = tokens.type.footnote, color = tokens.label2)
                }
            }
            if (state.runningConfirm) {
                Spacer(Modifier.height(tokens.spacing.s8))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HigLoading(style = HigLoadingStyle.Circle)
                    Spacer(Modifier.width(tokens.spacing.s8))
                    Text(HIG_RESTORE_CONFIRM_RUNNING, style = tokens.type.footnote, color = tokens.label2)
                }
            }
        }
    }
}
