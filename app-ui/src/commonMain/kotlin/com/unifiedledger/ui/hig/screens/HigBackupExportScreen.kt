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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.unifiedledger.ui.BACKUP_EXPORT_PASSWORD_LABEL
import com.unifiedledger.ui.BACKUP_EXPORT_PASSWORD_WARNING
import com.unifiedledger.ui.BackupExportResult
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.backupExportConfirmEnabled
import com.unifiedledger.ui.backupExportOutcomeIsError
import com.unifiedledger.ui.backupExportOutcomeText
import com.unifiedledger.ui.backupExportRestoreEntryEnabled
import com.unifiedledger.ui.backupExportRestoreEntryLabel
import com.unifiedledger.ui.components.hig.HigBanner
import com.unifiedledger.ui.components.hig.HigBannerKind
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.components.hig.HigLoading
import com.unifiedledger.ui.components.hig.HigLoadingStyle
import com.unifiedledger.ui.theme.LocalUiTokens

// S4-2 (D-S4-2-1/D-S4-2-2; spec §10.7 「其余屏统一按 §9 的组件替换容器与行样式」): the HIG face of the
// backup-export surface. It is the SAME renderer over the SAME pure presentation decisions as the P8
// body in `P503BackupExportScreen.kt` — [backupExportConfirmEnabled], [backupExportOutcomeText],
// [backupExportOutcomeIsError], [backupExportRestoreEntryEnabled] and [backupExportRestoreEntryLabel]
// are imported, never re-derived — so the password gate, the carrier's restore leg, the unmasked
// non-amount copy and the 提交中不重入 marker cannot drift between the two families. Nothing here
// writes, logs or re-reads anything; the password still reaches only the masked field.
//
// D-S4-2-5: this surface renders NO amount (a byte size and a typed sentence only), so there is no
// mask site to adopt.
//
// D-S4-2-7: no glass. The page is a plain token face — the §9.1 toolbar shape is not used because its
// back control has no disabled state and the P8 body gates 返回 on `!running`.

/** The §9.1-style page heading, verbatim from the P8 body's title row (D-S4-2-2: 文案不新造). */
internal const val HIG_BACKUP_EXPORT_TITLE: String = "导出备份"

/** The existing exit word of every small page in this batch (P8 body's 返回 affordance). */
internal const val HIG_SMALL_PAGE_BACK: String = "返回"

/** The P8 body's confirm word, verbatim. */
internal const val HIG_BACKUP_EXPORT_CONFIRM: String = "开始导出"

/** The P8 body's in-flight sentence, verbatim (no live region there, so none is added here). */
internal const val HIG_BACKUP_EXPORT_RUNNING: String = "正在导出…"

/**
 * The §9.21 banner kind of one typed export outcome, or `null` when no outcome has landed (the P8
 * body paints nothing then). Error keeps the P8 error ink and its assertive announcement; a
 * cancelled run is the §9.21 `info` notice. Pure, so the mapping is asserted without a composition.
 */
internal fun higBackupExportOutcomeKind(outcome: BackupExportResult?): HigBannerKind? =
    when {
        outcome == null -> null
        backupExportOutcomeIsError(outcome) -> HigBannerKind.Error
        else -> HigBannerKind.Info
    }

/**
 * The §9.13 action variant of the export's primary key. Pure: the §9.13 rule 「破坏性操作用
 * destructive，不用主色」 is asserted by the test without a composition.
 */
internal fun higBackupExportPrimaryVariant(): HigButtonVariant = HigButtonVariant.Filled

/**
 * G6 (r1 P2-5): the export key's availability — the host wired the call site AND the P8 body's own
 * password/running gate ([backupExportConfirmEnabled]) admits it. The screen reads this projection, so
 * the assertion covers the rendered decision instead of a second copy of it.
 */
internal fun higBackupExportConfirmEnabled(
    password: String,
    running: Boolean,
    wired: Boolean,
): Boolean = wired && backupExportConfirmEnabled(password, running)

/** G6 (r1 P2-5): the carrier's restore leg availability — the P8 body's pure decision, unwired stays inert. */
internal fun higBackupExportRestoreEnabled(
    restoreWired: Boolean,
    running: Boolean,
): Boolean = backupExportRestoreEntryEnabled(restoreWired = restoreWired, running = running)

/** G6 (r1 P2-5): the page exit's availability — the P8 body's 提交中不重入 gate on 返回. */
internal fun higBackupExportBackEnabled(running: Boolean): Boolean = !running

/**
 * D-S4-2-1: the HIG face of the backup-export surface, entered from the host's per-screen guard.
 * Every parameter is the host's existing wiring; the face renders the same order of facts as the P8
 * body (title / outcome / masked password / frozen warning / actions / in-flight line).
 */
@Composable
internal fun HigBackupExportScreen(
    state: P503AppState.BackupExport,
    onUpdatePassword: (String) -> Unit,
    onConfirm: (() -> Unit)?,
    onOpenRestore: (() -> Unit)?,
    onCancel: (() -> Unit)?,
) {
    val tokens = LocalUiTokens.current
    Column(
        modifier = Modifier.fillMaxSize().background(tokens.grouped),
    ) {
        HigSmallPageHeader(
            title = HIG_BACKUP_EXPORT_TITLE,
            onBack = onCancel,
            backEnabled = higBackupExportBackEnabled(state.running),
        )
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8),
        ) {
            val outcomeKind = higBackupExportOutcomeKind(state.outcome)
            val outcomeText = backupExportOutcomeText(state.outcome)
            if (outcomeKind != null && outcomeText != null) {
                HigBanner(kind = outcomeKind, text = outcomeText)
                Spacer(Modifier.height(tokens.spacing.s12))
            }
            // D-S4-2-2: the §9.12 floating field cannot express a password transform (it has no
            // `visualTransformation` parameter and its file is outside this batch's write scope), so
            // the masked field keeps its exact P8 shape and behaviour here.
            OutlinedTextField(
                value = state.password,
                onValueChange = onUpdatePassword,
                label = { Text(BACKUP_EXPORT_PASSWORD_LABEL) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(tokens.spacing.s8))
            Text(BACKUP_EXPORT_PASSWORD_WARNING, style = tokens.type.footnote, color = tokens.label2)
            Spacer(Modifier.height(tokens.spacing.s12))
            Row(
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.s12),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HigButton(
                    text = HIG_BACKUP_EXPORT_CONFIRM,
                    onClick = { onConfirm?.invoke() },
                    variant = higBackupExportPrimaryVariant(),
                    size = HigButtonSize.Large,
                    enabled = higBackupExportConfirmEnabled(password = state.password, running = state.running, wired = onConfirm != null),
                )
                // P8-00 b2: the carrier's restore leg, shaped by the SAME two pure decisions the P8
                // body reads (wired = clickable, unwired = the honest disabled 暂未开放 suffix, a
                // running export disables both).
                HigButton(
                    text = backupExportRestoreEntryLabel(restoreWired = onOpenRestore != null),
                    onClick = { onOpenRestore?.invoke() },
                    variant = HigButtonVariant.Tinted,
                    size = HigButtonSize.Large,
                    enabled = higBackupExportRestoreEnabled(restoreWired = onOpenRestore != null, running = state.running),
                )
            }
            if (state.running) {
                Spacer(Modifier.height(tokens.spacing.s8))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HigLoading(style = HigLoadingStyle.Circle)
                    Spacer(Modifier.width(tokens.spacing.s8))
                    Text(HIG_BACKUP_EXPORT_RUNNING, style = tokens.type.footnote, color = tokens.label2)
                }
            }
        }
    }
}

/**
 * The one page header of this batch's seven small surfaces: the §9.6 large title on the left and the
 * EXISTING 返回 word as a plain §9.13 key on the right, rendered only when the host wired the exit
 * (the no-dead-affordance convention) and gated exactly like the P8 body's `OutlinedButton`.
 *
 * A §9.1 top bar would have been the prettier chrome, but its back control has no disabled state and
 * four of these faces keep 返回 disabled while an operation is in flight (提交中不重入), so the
 * header keeps the P8 gate instead of dropping it for a skin (D-S4-2-2/D-S4-2-7).
 */
@Composable
internal fun HigSmallPageHeader(
    title: String,
    onBack: (() -> Unit)?,
    backEnabled: Boolean = true,
) {
    val tokens = LocalUiTokens.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(end = tokens.spacing.s16),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HigLargeTitle(title = title, modifier = Modifier.weight(1f))
        if (onBack != null) {
            HigButton(
                text = HIG_SMALL_PAGE_BACK,
                onClick = onBack,
                variant = HigButtonVariant.Plain,
                size = HigButtonSize.Medium,
                enabled = backEnabled,
            )
        }
    }
}
