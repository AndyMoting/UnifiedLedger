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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.export.readable.ReadableLedgerExportResult
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.READABLE_EXPORT_CONSISTENCY_NOTE
import com.unifiedledger.ui.READABLE_EXPORT_PURPOSE_NOTE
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
import com.unifiedledger.ui.readableExportCancelEnabled
import com.unifiedledger.ui.readableExportOutcomeIsError
import com.unifiedledger.ui.readableExportOutcomeText
import com.unifiedledger.ui.readableExportProgressText
import com.unifiedledger.ui.readableExportStartEnabled
import top.yukonga.miuix.kmp.theme.MiuixTheme

// S4-2 (D-S4-2-1/D-S4-2-2; spec §10.7): the readable-export surface. Same renderer, same pure decisions
// — [readableExportStartEnabled], [readableExportCancelEnabled], [readableExportProgressText] and
// [readableExportOutcomeText] are imported from the P8 body's own presentation file, so the
// 提交中不重入 gates, the D-E9 counting row and the frozen U4/D-E11 copy cannot drift. The U4 purpose
// note stays the surface's FIRST line and the D-E11 declaration its second, exactly as the P8 body
// orders them.
//
// 2026-12-12 外观迁移（D-375）：页头换成内容里的「‹ 返回」加大标题，两句声明与进度行都是新族的一行
// 说明，开始导出是组件库按钮、取消导出是文字键，结果只留一句（语气决定 error 色与播报）。
// D-E9 的计数句与 polite 播报原样保留，所以提交中「不重入」与「可协作取消」的两个门一个字都没动。
//
// D-S4-2-5: no amount is rendered here (row counters only).

/** The page heading, verbatim from the P8 body's title row (D-S4-2-2). */
internal const val HIG_READABLE_EXPORT_TITLE: String = "导出账目"

/** The P8 body's start key, verbatim. */
internal const val HIG_READABLE_EXPORT_START: String = "开始导出"

/** The P8 body's cooperative-cancel key, verbatim. */
internal const val HIG_READABLE_EXPORT_CANCEL: String = "取消导出"

/** 页尾留白：最后一个键不贴底。 */
private val HIG_READABLE_EXPORT_BOTTOM_GAP = 24.dp

/**
 * The tone of one typed readable-export outcome, or `null` when none has landed. A success that
 * streamed rows is NOT an error (`readableExportOutcomeIsError`), so it is the quiet info line with the
 * F-3 remnant hint still inside its one sentence.
 */
internal fun higReadableExportOutcomeTone(outcome: ReadableLedgerExportResult?): MiuixNoticeTone? =
    when {
        outcome == null -> null
        readableExportOutcomeIsError(outcome) -> MiuixNoticeTone.Error
        else -> MiuixNoticeTone.Info
    }

/**
 * G6 (r1 P2-5): the start key's availability — the host wired the call site AND the P8 body's own
 * 提交中不重入 gate ([readableExportStartEnabled]). The screen reads this projection.
 */
internal fun higReadableExportStartEnabled(
    wired: Boolean,
    running: Boolean,
): Boolean = wired && readableExportStartEnabled(running)

/** G6 (r1 P2-5): the cooperative cancel's availability — wired AND the P8 body's own gate. */
internal fun higReadableExportCancelEnabled(
    wired: Boolean,
    running: Boolean,
    cancelRequested: Boolean,
): Boolean = wired && readableExportCancelEnabled(running, cancelRequested)

/** G6 (r1 P2-5): the page exit's availability — the P8 body's 提交中不重入 gate on 返回. */
internal fun higReadableExportBackEnabled(running: Boolean): Boolean = !running

/**
 * D-S4-2-1: the readable-export surface, entered from the host's per-screen guard. The order of facts is
 * the P8 body's: title / U4 note / D-E11 note / outcome / actions / D-E9 row.
 */
@Composable
internal fun HigReadableExportScreen(
    state: P503AppState.ReadableExport,
    onStart: (() -> Unit)?,
    onRequestCancel: (() -> Unit)?,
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
                enabled = higReadableExportBackEnabled(state.running),
            )
        }
        HigLargeTitle(title = HIG_READABLE_EXPORT_TITLE)
        // U4: the purpose-difference note is the surface's FIRST line (frozen wording).
        MiuixPageLine(text = READABLE_EXPORT_PURPOSE_NOTE, color = MiuixTheme.colorScheme.onBackground)
        // D-E11: the page-level-consistency declaration.
        MiuixPageLine(text = READABLE_EXPORT_CONSISTENCY_NOTE)
        val outcomeTone = higReadableExportOutcomeTone(state.outcome)
        val outcomeText = readableExportOutcomeText(state.outcome)
        if (outcomeTone != null && outcomeText != null) {
            MiuixNoticeLine(text = outcomeText, tone = outcomeTone)
        }
        MiuixPrimaryButton(
            text = HIG_READABLE_EXPORT_START,
            onClick = { onStart?.invoke() },
            enabled = higReadableExportStartEnabled(wired = onStart != null, running = state.running),
            modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 4.dp),
        )
        // The cooperative cancel: reachable only while a run is in flight and unrequested; an unwired
        // composition renders the inert key instead of a dead one (the P8 convention).
        MiuixTextKey(
            text = HIG_READABLE_EXPORT_CANCEL,
            onClick = { onRequestCancel?.invoke() },
            enabled = higReadableExportCancelEnabled(wired = onRequestCancel != null, running = state.running, cancelRequested = state.cancelRequested),
            modifier = Modifier.padding(horizontal = MIUIX_SECTION_INSET),
        )
        if (state.running) {
            // D-E9: the counting progress row. The P8 body announces it through a POLITE live region on
            // the same sentence, so the line keeps that urgency.
            MiuixPageLine(
                text = readableExportProgressText(state.exportedRows, state.totalRows),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Spacer(Modifier.height(HIG_READABLE_EXPORT_BOTTOM_GAP))
    }
}
