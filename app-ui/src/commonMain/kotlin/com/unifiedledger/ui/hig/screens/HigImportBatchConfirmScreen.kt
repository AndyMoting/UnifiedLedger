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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.IMPORT_BATCH_CONFIRM_TIME_NOTE
import com.unifiedledger.ui.ImportBatchConfirmItem
import com.unifiedledger.ui.ImportBatchItemOutcome
import com.unifiedledger.ui.ImportBatchSubmittingItem
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.importBatchConfirmItemSummary
import com.unifiedledger.ui.importBatchConfirmItemTitle
import com.unifiedledger.ui.importBatchConfirmItems
import com.unifiedledger.ui.importBatchExcludeItemText
import com.unifiedledger.ui.importBatchExitAvailable
import com.unifiedledger.ui.importBatchExitBannerText
import com.unifiedledger.ui.importBatchItemProgressText
import com.unifiedledger.ui.importBatchResumeActionText
import com.unifiedledger.ui.importCandidateAmountText
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_PAGE_TOP_INSET
import com.unifiedledger.ui.miuix.MIUIX_SHELL_BOTTOM_INSET
import com.unifiedledger.ui.miuix.MiuixBackLink
import com.unifiedledger.ui.miuix.MiuixRowDivider
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The two batch faces' own sentences, each verbatim from its P8 body branch. */
internal const val HIG_IMPORT_BATCH_TITLE: String = "批量确认"
internal const val HIG_IMPORT_BATCH_SEMANTICS: String =
    "系统将逐项入账：每项独立成功或失败，可见部分成功的结果，不承诺整批同时成功。"
internal const val HIG_IMPORT_BATCH_EMPTY: String = "尚未勾选任何候选。"
internal const val HIG_IMPORT_BATCH_AUTHORIZE_DESCRIPTION: String = "授权逐项入账"
internal const val HIG_IMPORT_SUBMITTING_TITLE: String = "逐项入账中"
internal const val HIG_IMPORT_SUBMITTING_NOTE: String = "每项独立成功或失败；某项结果未知时暂停后续各项，请核对后再继续或放弃。"
internal const val HIG_IMPORT_SUBMITTING_ORDINAL_PREFIX: String = "第 "
internal const val HIG_IMPORT_SUBMITTING_ORDINAL_SUFFIX: String = " 条明细"
internal const val HIG_IMPORT_SUBMITTING_CHECK: String = "核对该项"
internal const val HIG_IMPORT_SUBMITTING_CHECK_DESCRIPTION: String = "核对未知项"
internal const val HIG_IMPORT_SUBMITTING_ABANDON: String = "放弃本次批量"
internal const val HIG_IMPORT_SUBMITTING_ABANDON_DESCRIPTION: String = "放弃本次批量"

/** The P8 authorization key's copy (`"确认入账（${items.size} 项）"`). */
internal fun higImportBatchAuthorizeText(itemCount: Int): String = "确认入账（$itemCount 项）"

/** The P8 authorization key's own gate: enabled exactly while the page lists at least one item. */
internal fun higImportBatchAuthorizeEnabled(items: List<ImportBatchConfirmItem>): Boolean = items.isNotEmpty()

/**
 * One confirm-page item's title under the display mask (D-S4-4-6): the P8 projection is the
 * authority and only the amount SEGMENT it embeds passes the mask, so the candidate id keeps its own
 * digits. Pure, so the row copy is asserted without a composition.
 */
internal fun higImportBatchConfirmTitle(
    entry: ImportBatchConfirmItem,
    masked: Boolean,
): String {
    val row = entry.row ?: return importBatchConfirmItemTitle(entry)
    return higMaskAmountSegment(importBatchConfirmItemTitle(entry), importCandidateAmountText(row), masked)
}

/**
 * D-S4-4-1 (spec §10.7): the HIG face of the batch confirmation page, entered from the host's
 * per-screen guard.
 *
 * 2026-12-12 外观迁移（D-375）：推入页改成内容里的「‹ 返回」+ 大标题，正文是卡片 + 行，主动作
 * （确认入账）是组件库按钮，排除某一项是文字键。The page keeps the P8 body's order and words — the
 * R-10 per-item semantics, the confirmation-time note, the visible per-item list with its own
 * exclusion key, and the counted authorization key with the SAME enabled condition.
 */
@Composable
internal fun HigImportBatchConfirmScreen(
    state: P503AppState.ImportBatchConfirm,
    parseAmount: ParseManualExpenseAmount,
    defaultCurrency: CurrencyUnit,
    onAuthorize: () -> Unit,
    onExcludeItem: (ImportCandidateId) -> Unit,
    onCancel: () -> Unit,
) {
    val masked = LocalAmountMask.current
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
        MiuixBackLink(label = HIG_IMPORT_PAGE_BACK, onClick = onCancel)
        HigLargeTitle(title = HIG_IMPORT_BATCH_TITLE)
        // R-10: the authorization page states the per-item semantics up front.
        HigImportStandaloneLine(text = HIG_IMPORT_BATCH_SEMANTICS, color = MiuixTheme.colorScheme.onBackground)
        HigImportStandaloneLine(text = IMPORT_BATCH_CONFIRM_TIME_NOTE)
        val items = importBatchConfirmItems(state.overview.importReview)
        if (items.isEmpty()) {
            HigImportStandaloneLine(text = HIG_IMPORT_BATCH_EMPTY)
        } else {
            // r1 P2-3: the eager item rows share ONE card, separated by the divider hairline.
            HigImportCardBlock {
                items.forEachIndexed { index, entry ->
                    HigBatchItemRow(
                        entry = entry,
                        masked = masked,
                        parseAmount = parseAmount,
                        defaultCurrency = defaultCurrency,
                        onExcludeItem = onExcludeItem,
                        showDivider = index < items.lastIndex,
                    )
                }
            }
        }
        HigImportPrimaryButton(
            text = higImportBatchAuthorizeText(items.size),
            onClick = onAuthorize,
            enabled = higImportBatchAuthorizeEnabled(items),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MIUIX_CARD_INSET, vertical = 4.dp)
                    .semantics { contentDescription = HIG_IMPORT_BATCH_AUTHORIZE_DESCRIPTION },
        )
    }
}

/**
 * One authorization-page row: the P8 body's title and decision summary, plus the per-item exclusion
 * key that exists only while the page is open and only for an item that still has a row. The row
 * lives inside the page's one card (r1 P2-3), so consecutive rows are separated by the divider
 * hairline rather than by their own card.
 */
@Composable
private fun HigBatchItemRow(
    entry: ImportBatchConfirmItem,
    masked: Boolean,
    parseAmount: ParseManualExpenseAmount,
    defaultCurrency: CurrencyUnit,
    onExcludeItem: (ImportCandidateId) -> Unit,
    showDivider: Boolean,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
        ) {
            Text(
                text = higImportBatchConfirmTitle(entry, masked),
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.onBackground,
            )
            Text(
                text = importBatchConfirmItemSummary(entry, parseAmount, defaultCurrency),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            // D-372 / PRODUCT_REQUIREMENTS L103: every presented item stays individually visible and
            // can be excluded BEFORE authorization; an authorized (in-flight) batch has no such action.
            if (entry.row != null) {
                HigImportTextKey(
                    text = importBatchExcludeItemText(),
                    onClick = { onExcludeItem(entry.candidateId) },
                    modifier = Modifier.semantics { contentDescription = importBatchExcludeItemText() },
                )
            }
        }
        if (showDivider) MiuixRowDivider()
    }
}

/**
 * D-S4-4-1 (spec §10.7): the HIG face of the per-item dispatch page, entered from the host's
 * per-screen guard.
 *
 * The page has no back key while the run is live (the P8 body has none either): the two explicit
 * exits below stay the only ways out, and 放弃本次批量 is the danger action, so it is the last line and
 * the only error-coloured one.
 *
 * The P8 body's own progress sentence per item ([importBatchItemProgressText]), its Unknown check
 * key and the two explicit exits (the SAME availability projection, [importBatchExitAvailable], and
 * the SAME banner and resume copy) are all passed through untouched.
 */
@Composable
internal fun HigImportBatchSubmittingScreen(
    state: P503AppState.ImportBatchSubmitting,
    onResume: () -> Unit,
    onAbandon: () -> Unit,
    onCheckUnknownItem: (ImportCandidateId) -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                .padding(top = MIUIX_PAGE_TOP_INSET, bottom = MIUIX_SHELL_BOTTOM_INSET),
    ) {
        HigLargeTitle(title = HIG_IMPORT_SUBMITTING_TITLE)
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
        ) {
            HigImportStandaloneLine(text = HIG_IMPORT_SUBMITTING_NOTE)
            HigImportCardBlock {
                state.items.forEachIndexed { index, itemState ->
                    HigImportSubmittingItemRow(
                        itemState = itemState,
                        ordinal = index + 1,
                        onCheckUnknownItem = onCheckUnknownItem,
                        showDivider = index < state.items.lastIndex,
                    )
                }
            }
            if (importBatchExitAvailable(state)) {
                // P704D-SPEC-01: the exits render both while paused and in the residual stopped
                // sub-state — the only in-session exits besides the check actions.
                HigImportStandaloneLine(
                    text = importBatchExitBannerText(state),
                    color = MiuixTheme.colorScheme.error,
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(HIG_IMPORT_CARD_GAP),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HigImportPrimaryButton(
                        text = importBatchResumeActionText(state),
                        onClick = onResume,
                        modifier = Modifier.semantics { contentDescription = importBatchResumeActionText(state) },
                    )
                    HigImportTextKey(
                        text = HIG_IMPORT_SUBMITTING_ABANDON,
                        onClick = onAbandon,
                        danger = true,
                        modifier = Modifier.semantics { contentDescription = HIG_IMPORT_SUBMITTING_ABANDON_DESCRIPTION },
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

/** One dispatch-page row: the candidate identity, its own progress sentence and the Unknown check key. */
@Composable
private fun HigImportSubmittingItemRow(
    itemState: ImportBatchSubmittingItem,
    ordinal: Int,
    onCheckUnknownItem: (ImportCandidateId) -> Unit,
    showDivider: Boolean,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
        ) {
            Text(
                text = HIG_IMPORT_SUBMITTING_ORDINAL_PREFIX + ordinal + HIG_IMPORT_SUBMITTING_ORDINAL_SUFFIX,
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.onBackground,
            )
            Text(
                text = importBatchItemProgressText(itemState),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            if (itemState.outcome is ImportBatchItemOutcome.Unknown) {
                HigImportTextKey(
                    text = HIG_IMPORT_SUBMITTING_CHECK,
                    onClick = { onCheckUnknownItem(itemState.item.candidateId) },
                    modifier = Modifier.semantics { contentDescription = HIG_IMPORT_SUBMITTING_CHECK_DESCRIPTION },
                )
            }
        }
        if (showDivider) MiuixRowDivider()
    }
}
