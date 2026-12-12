package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.BACKUP_EXPORT_PASSWORD_LABEL
import com.unifiedledger.ui.BACKUP_EXPORT_PASSWORD_WARNING
import com.unifiedledger.ui.BackupExportResult
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.backupExportConfirmEnabled
import com.unifiedledger.ui.backupExportOutcomeIsError
import com.unifiedledger.ui.backupExportOutcomeText
import com.unifiedledger.ui.backupExportRestoreEntryEnabled
import com.unifiedledger.ui.backupExportRestoreEntryLabel
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_PAGE_TOP_INSET
import com.unifiedledger.ui.miuix.MIUIX_SECTION_INSET
import com.unifiedledger.ui.miuix.MIUIX_SHELL_BOTTOM_INSET
import com.unifiedledger.ui.miuix.MiuixBackLink
import com.unifiedledger.ui.miuix.MiuixNoticeLine
import com.unifiedledger.ui.miuix.MiuixNoticeTone
import com.unifiedledger.ui.miuix.MiuixPageLine
import com.unifiedledger.ui.miuix.MiuixPrimaryButton
import com.unifiedledger.ui.miuix.MiuixTextKey
import top.yukonga.miuix.kmp.theme.MiuixTheme

// S4-2 (D-S4-2-1/D-S4-2-2; spec §10.7 「其余屏统一按 §9 的组件替换容器与行样式」): the face of the
// backup-export surface. It is the SAME renderer over the SAME pure presentation decisions as the P8
// body in `P503BackupExportScreen.kt` — [backupExportConfirmEnabled], [backupExportOutcomeText],
// [backupExportOutcomeIsError], [backupExportRestoreEntryEnabled] and [backupExportRestoreEntryLabel]
// are imported, never re-derived — so the password gate, the carrier's restore leg, the unmasked
// non-amount copy and the 提交中不重入 marker cannot drift between the two families. Nothing here
// writes, logs or re-reads anything; the password still reaches only the masked field.
//
// 2026-12-12 外观迁移（D-375）：页头换成内容里的「‹ 返回」加大标题，正文的取色与字号一律走新族，
// 主键是组件库按钮、恢复入口是文字键，结果说明只留一句（语气决定 error 色与 alert 播报）。
// 文案、事件、禁用条件与就地刷新顺序一个字都没动。
//
// D-S4-2-5: this surface renders NO amount (a byte size and a typed sentence only), so there is no
// mask site to adopt.

/** The page heading, verbatim from the P8 body's title row (D-S4-2-2: 文案不新造). */
internal const val HIG_BACKUP_EXPORT_TITLE: String = "导出备份"

/** The existing exit word of every small page in this batch (P8 body's 返回 affordance). */
internal const val HIG_SMALL_PAGE_BACK: String = "返回"

/** The P8 body's confirm word, verbatim. */
internal const val HIG_BACKUP_EXPORT_CONFIRM: String = "开始导出"

/** The P8 body's in-flight sentence, verbatim (no live region there, so none is added here). */
internal const val HIG_BACKUP_EXPORT_RUNNING: String = "正在导出…"

/** 动作之间、动作与正文之间的 4dp：卡片外的一行，节奏比卡片里的行更紧。 */
private val HIG_BACKUP_EXPORT_ACTION_GAP = 4.dp

/** 页尾留白：最后一个动作不贴底。 */
private val HIG_BACKUP_EXPORT_BOTTOM_GAP = 24.dp

/**
 * The tone of one typed export outcome, or `null` when no outcome has landed (the P8 body paints
 * nothing then). Error keeps the P8 error ink and its assertive announcement; a cancelled run is the
 * quiet info notice. Pure, so the mapping is asserted without a composition.
 */
internal fun higBackupExportOutcomeTone(outcome: BackupExportResult?): MiuixNoticeTone? =
    when {
        outcome == null -> null
        backupExportOutcomeIsError(outcome) -> MiuixNoticeTone.Error
        else -> MiuixNoticeTone.Info
    }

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
 * D-S4-2-1: the backup-export surface, entered from the host's per-screen guard. Every parameter is
 * the host's existing wiring; the face renders the same order of facts as the P8 body (title /
 * outcome / masked password / frozen warning / actions / in-flight line).
 */
@Composable
internal fun HigBackupExportScreen(
    state: P503AppState.BackupExport,
    onUpdatePassword: (String) -> Unit,
    onConfirm: (() -> Unit)?,
    onOpenRestore: (() -> Unit)?,
    onCancel: (() -> Unit)?,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                // 推入页是叠在上一页之上的，自己必须铺底，否则上一页会透出来。
                .background(MiuixTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState())
                .padding(top = MIUIX_PAGE_TOP_INSET, bottom = MIUIX_SHELL_BOTTOM_INSET),
    ) {
        // D-375 第 3 条: 推入页没有顶栏，返回是内容里的一行「‹ 返回」加系统手势。
        if (onCancel != null) {
            MiuixBackLink(
                label = HIG_SMALL_PAGE_BACK,
                onClick = onCancel,
                // 提交中不重入：导出正在跑时这行画成不可用色且不响应（与旧页头同一个门）。
                enabled = higBackupExportBackEnabled(state.running),
            )
        }
        HigLargeTitle(title = HIG_BACKUP_EXPORT_TITLE)
        val outcomeTone = higBackupExportOutcomeTone(state.outcome)
        val outcomeText = backupExportOutcomeText(state.outcome)
        if (outcomeTone != null && outcomeText != null) {
            MiuixNoticeLine(text = outcomeText, tone = outcomeTone)
        }
        // D-S4-2-2: the masked field keeps its exact P8 shape and behaviour — its label is always
        // visible and the transform is the same one; the new family only moves it onto the page's text
        // line (卡片外 12 + 行内 16，与卡片里的文字同一左边界).
        OutlinedTextField(
            value = state.password,
            onValueChange = onUpdatePassword,
            label = { Text(BACKUP_EXPORT_PASSWORD_LABEL) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_SECTION_INSET),
        )
        MiuixPageLine(text = BACKUP_EXPORT_PASSWORD_WARNING)
        MiuixPrimaryButton(
            text = HIG_BACKUP_EXPORT_CONFIRM,
            onClick = { onConfirm?.invoke() },
            enabled = higBackupExportConfirmEnabled(password = state.password, running = state.running, wired = onConfirm != null),
            modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = HIG_BACKUP_EXPORT_ACTION_GAP),
        )
        // P8-00 b2: the carrier's restore leg, shaped by the SAME two pure decisions the P8 body reads
        // (wired = clickable, unwired = the honest disabled 暂未开放 suffix, a running export disables both).
        MiuixTextKey(
            text = backupExportRestoreEntryLabel(restoreWired = onOpenRestore != null),
            onClick = { onOpenRestore?.invoke() },
            enabled = higBackupExportRestoreEnabled(restoreWired = onOpenRestore != null, running = state.running),
            modifier = Modifier.padding(horizontal = MIUIX_SECTION_INSET),
        )
        if (state.running) {
            MiuixPageLine(text = HIG_BACKUP_EXPORT_RUNNING)
        }
        Spacer(Modifier.height(HIG_BACKUP_EXPORT_BOTTOM_GAP))
    }
}
