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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import com.unifiedledger.application.export.readable.ReadableLedgerExportResult
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.READABLE_EXPORT_CONSISTENCY_NOTE
import com.unifiedledger.ui.READABLE_EXPORT_PURPOSE_NOTE
import com.unifiedledger.ui.components.hig.HigBanner
import com.unifiedledger.ui.components.hig.HigBannerKind
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigLoading
import com.unifiedledger.ui.components.hig.HigLoadingStyle
import com.unifiedledger.ui.readableExportCancelEnabled
import com.unifiedledger.ui.readableExportOutcomeIsError
import com.unifiedledger.ui.readableExportOutcomeText
import com.unifiedledger.ui.readableExportProgressText
import com.unifiedledger.ui.readableExportStartEnabled
import com.unifiedledger.ui.theme.LocalUiTokens

// S4-2 (D-S4-2-1/D-S4-2-2; spec §10.7): the HIG face of the readable-export surface. Same renderer,
// same pure decisions — [readableExportStartEnabled], [readableExportCancelEnabled],
// [readableExportProgressText] and [readableExportOutcomeText] are imported from the P8 body's own
// presentation file, so the 提交中不重入 gates, the D-E9 counting row and the frozen U4/D-E11 copy
// cannot drift. The U4 purpose note stays the surface's FIRST line and the D-E11 declaration its
// second, exactly as the P8 body orders them; both are static copy and stay plain text (a §9.21
// banner would publish a live region on a sentence P8 never announces).
//
// D-S4-2-5: no amount is rendered here (row counters only).

/** The §9.1-style page heading, verbatim from the P8 body's title row (D-S4-2-2). */
internal const val HIG_READABLE_EXPORT_TITLE: String = "导出账目"

/** The P8 body's start key, verbatim. */
internal const val HIG_READABLE_EXPORT_START: String = "开始导出"

/** The P8 body's cooperative-cancel key, verbatim. */
internal const val HIG_READABLE_EXPORT_CANCEL: String = "取消导出"

/**
 * The §9.21 banner kind of one typed readable-export outcome, or `null` when none has landed. A
 * success that streamed rows is NOT an error (`readableExportOutcomeIsError`), so it is the §9.21
 * `info` notice with the F-3 remnant hint still inside its one sentence.
 */
internal fun higReadableExportOutcomeKind(outcome: ReadableLedgerExportResult?): HigBannerKind? =
    when {
        outcome == null -> null
        readableExportOutcomeIsError(outcome) -> HigBannerKind.Error
        else -> HigBannerKind.Info
    }

/** The §9.13 variant of the export's primary key (never destructive: nothing is overwritten). */
internal fun higReadableExportPrimaryVariant(): HigButtonVariant = HigButtonVariant.Filled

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
 * D-S4-2-1: the HIG face of the readable-export surface, entered from the host's per-screen guard.
 * The order of facts is the P8 body's: title / U4 note / D-E11 note / outcome / actions / D-E9 row.
 */
@Composable
internal fun HigReadableExportScreen(
    state: P503AppState.ReadableExport,
    onStart: (() -> Unit)?,
    onRequestCancel: (() -> Unit)?,
    onCancel: (() -> Unit)?,
) {
    val tokens = LocalUiTokens.current
    Column(
        modifier = Modifier.fillMaxSize().background(tokens.grouped),
    ) {
        HigSmallPageHeader(
            title = HIG_READABLE_EXPORT_TITLE,
            onBack = onCancel,
            backEnabled = higReadableExportBackEnabled(state.running),
        )
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8),
        ) {
            // U4: the purpose-difference note is the surface's FIRST line (frozen wording).
            Text(READABLE_EXPORT_PURPOSE_NOTE, style = tokens.type.subhead, color = tokens.label)
            Spacer(Modifier.height(tokens.spacing.s4))
            // D-E11: the page-level-consistency declaration.
            Text(READABLE_EXPORT_CONSISTENCY_NOTE, style = tokens.type.footnote, color = tokens.label2)
            Spacer(Modifier.height(tokens.spacing.s12))
            val outcomeKind = higReadableExportOutcomeKind(state.outcome)
            val outcomeText = readableExportOutcomeText(state.outcome)
            if (outcomeKind != null && outcomeText != null) {
                HigBanner(kind = outcomeKind, text = outcomeText)
                Spacer(Modifier.height(tokens.spacing.s12))
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.s12),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HigButton(
                    text = HIG_READABLE_EXPORT_START,
                    onClick = { onStart?.invoke() },
                    variant = higReadableExportPrimaryVariant(),
                    size = HigButtonSize.Large,
                    enabled = higReadableExportStartEnabled(wired = onStart != null, running = state.running),
                )
                // The cooperative cancel: reachable only while a run is in flight and unrequested; an
                // unwired composition renders the inert key instead of a dead one (the P8 convention).
                HigButton(
                    text = HIG_READABLE_EXPORT_CANCEL,
                    onClick = { onRequestCancel?.invoke() },
                    variant = HigButtonVariant.Tinted,
                    size = HigButtonSize.Large,
                    enabled = higReadableExportCancelEnabled(wired = onRequestCancel != null, running = state.running, cancelRequested = state.cancelRequested),
                )
            }
            if (state.running) {
                Spacer(Modifier.height(tokens.spacing.s8))
                // D-E9: the counting progress row. The P8 body announces it through a POLITE live
                // region on the same sentence; the §9.19 loading family keeps that urgency.
                HigLoading(
                    style = HigLoadingStyle.Circle,
                    label = readableExportProgressText(state.exportedRows, state.totalRows),
                    labelLiveRegion = LiveRegionMode.Polite,
                )
            }
        }
    }
}
