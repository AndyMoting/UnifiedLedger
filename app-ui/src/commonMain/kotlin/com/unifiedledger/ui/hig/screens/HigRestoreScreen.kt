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
import com.unifiedledger.ui.BackupRestoreSwitchResult
import com.unifiedledger.ui.LocalUiPresentationProfile
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.RESTORE_REPLACE_WARNING
import com.unifiedledger.ui.RestorePreflightResult
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_PAGE_TOP_INSET
import com.unifiedledger.ui.miuix.MIUIX_SECTION_INSET
import com.unifiedledger.ui.miuix.MIUIX_SHELL_BOTTOM_INSET
import com.unifiedledger.ui.miuix.MiuixBackLink
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixCardNote
import com.unifiedledger.ui.miuix.MiuixNoticeLine
import com.unifiedledger.ui.miuix.MiuixNoticeTone
import com.unifiedledger.ui.miuix.MiuixPageLine
import com.unifiedledger.ui.miuix.MiuixPrimaryButton
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.miuix.MiuixTextKey
import com.unifiedledger.ui.restorePreflightConfirmEnabled
import com.unifiedledger.ui.restorePreflightOutcomeIsError
import com.unifiedledger.ui.restorePreflightOutcomeText
import com.unifiedledger.ui.restorePreviewLines
import com.unifiedledger.ui.restoreSwitchConfirmEnabled
import com.unifiedledger.ui.restoreSwitchOutcomeIsError
import com.unifiedledger.ui.restoreSwitchOutcomeText
import top.yukonga.miuix.kmp.theme.MiuixTheme

// S4-2 (D-S4-2-1/D-S4-2-2; spec §10.7): the restore confirm & switch surface. Same renderer over the
// same pure decisions — [restorePreflightConfirmEnabled], [restoreSwitchConfirmEnabled],
// [restorePreflightOutcomeText], [restoreSwitchOutcomeText] and [restorePreviewLines] are imported from
// the P8 body's own presentation file, so the two-phase gates, the seven ruled preview fields and the
// typed outcome sentences cannot drift between the families. The preview still reads
// `LocalUiPresentationProfile` (the D-369 C timestamp role), so the Android `(ANDROID, HIG)`
// composition shows the same Asia/Shanghai instant the P8 body does.
//
// 2026-12-12 外观迁移（D-375）：页头换成内容里的「‹ 返回」加大标题；两段结果各是一行说明（语气决定
// error 色与播报），密码框保留 P8 的掩码输入形状，七行预览进卡片，两个键是「读取备份」主按钮与
// 「确认替换当前账本并恢复」这唯一的危险文字键（error 色、排在最后）。
//
// D-S4-2-5: no amount is rendered (a byte size, versions, identities, digests and row counts only).

/** The page heading, verbatim from the P8 body's title row (D-S4-2-2). */
internal const val HIG_RESTORE_TITLE: String = "恢复备份"

/** The P8 body's phase-1 key, verbatim. */
internal const val HIG_RESTORE_PREFLIGHT_ACTION: String = "读取备份"

/** The P8 body's phase-2 key, verbatim. */
internal const val HIG_RESTORE_SWITCH_ACTION: String = "确认替换当前账本并恢复"

/** The P8 body's preflight in-flight sentence, verbatim (no live region in the P8 body). */
internal const val HIG_RESTORE_PREFLIGHT_RUNNING: String = "正在读取备份容器…"

/** The P8 body's switch in-flight sentence, verbatim (no live region in the P8 body). */
internal const val HIG_RESTORE_CONFIRM_RUNNING: String = "正在切换账本，请勿离开…"

/** 页尾留白：最后一个键不贴底。 */
private val HIG_RESTORE_BOTTOM_GAP = 24.dp

/** The tone of one typed preflight outcome, or `null` when none has landed. */
internal fun higRestorePreflightOutcomeTone(outcome: RestorePreflightResult?): MiuixNoticeTone? =
    when {
        outcome == null -> null
        restorePreflightOutcomeIsError(outcome) -> MiuixNoticeTone.Error
        else -> MiuixNoticeTone.Info
    }

/** The tone of one typed switch outcome, or `null` when none has landed. */
internal fun higRestoreSwitchOutcomeTone(outcome: BackupRestoreSwitchResult?): MiuixNoticeTone? =
    when {
        outcome == null -> null
        restoreSwitchOutcomeIsError(outcome) -> MiuixNoticeTone.Error
        else -> MiuixNoticeTone.Info
    }

/**
 * D-S4-2-3: replacing the whole ledger is an overwrite, so the phase-2 key is the page's danger action —
 * the new family states that with the error-coloured text key, and the key is the LAST action on the
 * page. Pure, so the rule is asserted without a composition.
 */
internal fun higRestoreSwitchDanger(): Boolean = true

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
 * D-S4-2-1: the restore surface, entered from the host's per-screen guard. The order of facts is the P8
 * body's: title / preflight outcome / switch outcome / masked password / phase-1 key / replace warning
 * + seven preview rows + phase-2 key / in-flight lines.
 */
@Composable
internal fun HigRestoreScreen(
    state: P503AppState.BackupRestore,
    onUpdatePassword: (String) -> Unit,
    onPreflight: (() -> Unit)?,
    onConfirmSwitch: (() -> Unit)?,
    onCancel: (() -> Unit)?,
) {
    val presentationProfile = LocalUiPresentationProfile.current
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
                // 提交中不重入：任一阶段正在跑时这行画成不可用色且不响应（与旧页头同一个门）。
                enabled = higRestoreBackEnabled(state.runningPreflight, state.runningConfirm),
            )
        }
        HigLargeTitle(title = HIG_RESTORE_TITLE)
        val preflightTone = higRestorePreflightOutcomeTone(state.preflightOutcome)
        val preflightText = restorePreflightOutcomeText(state.preflightOutcome)
        if (preflightTone != null && preflightText != null) {
            MiuixNoticeLine(text = preflightText, tone = preflightTone)
        }
        val switchTone = higRestoreSwitchOutcomeTone(state.confirmOutcome)
        val switchText = restoreSwitchOutcomeText(state.confirmOutcome)
        if (switchTone != null && switchText != null) {
            MiuixNoticeLine(text = switchText, tone = switchTone)
        }
        // D-S4-2-2: the masked field keeps its exact P8 shape and behaviour — its label is always
        // visible and the transform is the same one; the new family only moves it onto the page's text line.
        OutlinedTextField(
            value = state.password,
            onValueChange = onUpdatePassword,
            label = { Text(BACKUP_EXPORT_PASSWORD_LABEL) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_SECTION_INSET),
        )
        Spacer(Modifier.height(4.dp))
        MiuixPrimaryButton(
            text = HIG_RESTORE_PREFLIGHT_ACTION,
            onClick = { onPreflight?.invoke() },
            enabled =
                higRestorePreflightEnabled(
                    password = state.password,
                    runningPreflight = state.runningPreflight,
                    runningConfirm = state.runningConfirm,
                    wired = onPreflight != null,
                ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 4.dp),
        )
        val preview = state.preview
        if (preview != null) {
            // The frozen explicit-replace warning (the P8 body's error ink; here the error-coloured line).
            MiuixPageLine(text = RESTORE_REPLACE_WARNING, color = MiuixTheme.colorScheme.error)
            // The seven ruled preview fields, one row each — same lines, same order, same
            // profile-dependent timestamp; nothing omitted or shortened.
            val lines = restorePreviewLines(preview, presentationProfile)
            MiuixCardGroup {
                lines.forEachIndexed { index, line ->
                    if (index > 0) MiuixRowDivider()
                    MiuixCardNote(text = line)
                }
            }
            // D-375: 覆盖恢复是唯一的危险动作，用 error 色文字并排在全部动作的最后一行。
            MiuixTextKey(
                text = HIG_RESTORE_SWITCH_ACTION,
                onClick = { onConfirmSwitch?.invoke() },
                enabled = higRestoreSwitchEnabled(confirmable = restoreSwitchConfirmEnabled(state), wired = onConfirmSwitch != null),
                danger = higRestoreSwitchDanger(),
                modifier = Modifier.padding(horizontal = MIUIX_SECTION_INSET),
            )
        }
        if (state.runningPreflight) {
            MiuixPageLine(text = HIG_RESTORE_PREFLIGHT_RUNNING)
        }
        if (state.runningConfirm) {
            MiuixPageLine(text = HIG_RESTORE_CONFIRM_RUNNING)
        }
        Spacer(Modifier.height(HIG_RESTORE_BOTTOM_GAP))
    }
}
