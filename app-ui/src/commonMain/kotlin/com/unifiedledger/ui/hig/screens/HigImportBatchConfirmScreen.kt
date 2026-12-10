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
import androidx.compose.material3.HorizontalDivider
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
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigGroupedList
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
import com.unifiedledger.ui.theme.LocalUiTokens

/** The two batch faces' own sentences, each verbatim from its P8 body branch. */
internal const val HIG_IMPORT_BATCH_TITLE: String = "批量确认"
internal const val HIG_IMPORT_BATCH_SEMANTICS: String =
    "系统将逐项入账：每项独立成功或失败，可见部分成功的结果，不承诺整批同时成功。"
internal const val HIG_IMPORT_BATCH_EMPTY: String = "尚未勾选任何候选。"
internal const val HIG_IMPORT_BATCH_AUTHORIZE_DESCRIPTION: String = "授权逐项入账"
internal const val HIG_IMPORT_SUBMITTING_TITLE: String = "逐项入账中"
internal const val HIG_IMPORT_SUBMITTING_NOTE: String = "每项独立成功或失败；某项结果未知时暂停后续各项，请核对后再继续或放弃。"
internal const val HIG_IMPORT_SUBMITTING_CANDIDATE_PREFIX: String = "候选 "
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
 * per-screen guard. The page keeps the P8 body's order and words — the R-10 per-item semantics, the
 * confirmation-time note, the visible per-item list with its own exclusion key, and the counted
 * authorization key with the SAME enabled condition; only the containers and keys change (solid
 * `grouped2` cards, §9.13 buttons).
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
    val tokens = LocalUiTokens.current
    val masked = LocalAmountMask.current
    Column(modifier = Modifier.fillMaxSize().background(tokens.grouped)) {
        HigSmallPageHeader(title = HIG_IMPORT_BATCH_TITLE, onBack = onCancel)
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = tokens.spacing.s16)
                    .padding(bottom = tokens.spacing.s24),
        ) {
            // R-10: the authorization page states the per-item semantics up front.
            Text(HIG_IMPORT_BATCH_SEMANTICS, style = tokens.type.body, color = tokens.label)
            Text(IMPORT_BATCH_CONFIRM_TIME_NOTE, style = tokens.type.footnote, color = tokens.label2)
            Spacer(Modifier.height(tokens.spacing.s8))
            val items = importBatchConfirmItems(state.overview.importReview)
            if (items.isEmpty()) {
                Text(HIG_IMPORT_BATCH_EMPTY, style = tokens.type.body, color = tokens.label2)
            } else {
                // r1 P2-3: the eager item rows share ONE §9.6 `grouped2` card with separator hairlines.
                HigGroupedList(flush = true) {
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
            Spacer(Modifier.height(tokens.spacing.s12))
            HigButton(
                text = higImportBatchAuthorizeText(items.size),
                onClick = onAuthorize,
                variant = HigButtonVariant.Filled,
                size = HigButtonSize.Large,
                enabled = higImportBatchAuthorizeEnabled(items),
                modifier = Modifier.semantics { contentDescription = HIG_IMPORT_BATCH_AUTHORIZE_DESCRIPTION },
            )
        }
    }
}

/**
 * One authorization-page row: the P8 body's title and decision summary, plus the per-item exclusion
 * key that exists only while the page is open and only for an item that still has a row. The row
 * lives inside the page's one §9.6 grouped card (r1 P2-3), so consecutive rows are separated by the
 * §9.6 `separator` hairline rather than by their own card.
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
    val tokens = LocalUiTokens.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s12),
        ) {
            Text(higImportBatchConfirmTitle(entry, masked), style = tokens.type.body, color = tokens.label)
            Text(
                importBatchConfirmItemSummary(entry, parseAmount, defaultCurrency),
                style = tokens.type.footnote,
                color = tokens.label2,
            )
            // D-372 / PRODUCT_REQUIREMENTS L103: every presented item stays individually visible and
            // can be excluded BEFORE authorization; an authorized (in-flight) batch has no such action.
            if (entry.row != null) {
                HigButton(
                    text = importBatchExcludeItemText(),
                    onClick = { onExcludeItem(entry.candidateId) },
                    variant = HigButtonVariant.Plain,
                    size = HigButtonSize.Medium,
                    modifier = Modifier.semantics { contentDescription = importBatchExcludeItemText() },
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 1.dp,
                color = tokens.separator,
                modifier = Modifier.padding(start = tokens.spacing.s16),
            )
        }
    }
}

/**
 * D-S4-4-1 (spec §10.7): the HIG face of the per-item dispatch page, entered from the host's
 * per-screen guard.
 *
 * The P8 body's own progress sentence per item ([importBatchItemProgressText]), its Unknown check
 * key and the two explicit exits (the SAME availability projection,
 * [importBatchExitAvailable], and the SAME banner and resume copy) are all passed through untouched;
 * only the containers and keys change. No exit is invented and no automatic retry is added.
 */
@Composable
internal fun HigImportBatchSubmittingScreen(
    state: P503AppState.ImportBatchSubmitting,
    onResume: () -> Unit,
    onAbandon: () -> Unit,
    onCheckUnknownItem: (ImportCandidateId) -> Unit,
) {
    val tokens = LocalUiTokens.current
    Column(modifier = Modifier.fillMaxSize().background(tokens.grouped)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(end = tokens.spacing.s16),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HigLargeTitle(title = HIG_IMPORT_SUBMITTING_TITLE, modifier = Modifier.weight(1f))
        }
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = tokens.spacing.s16)
                    .padding(bottom = tokens.spacing.s24),
        ) {
            Text(HIG_IMPORT_SUBMITTING_NOTE, style = tokens.type.footnote, color = tokens.label2)
            Spacer(Modifier.height(tokens.spacing.s8))
            HigGroupedList(flush = true) {
                state.items.forEachIndexed { index, itemState ->
                    HigImportSubmittingItemRow(
                        itemState = itemState,
                        onCheckUnknownItem = onCheckUnknownItem,
                        showDivider = index < state.items.lastIndex,
                    )
                }
            }
            if (importBatchExitAvailable(state)) {
                Spacer(Modifier.height(tokens.spacing.s12))
                // P704D-SPEC-01: the exits render both while paused and in the residual stopped
                // sub-state — the only in-session exits besides the check actions.
                Text(
                    importBatchExitBannerText(state),
                    style = tokens.type.body,
                    color = tokens.negativeInk,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(tokens.spacing.s8)) {
                    HigButton(
                        text = importBatchResumeActionText(state),
                        onClick = onResume,
                        variant = HigButtonVariant.Filled,
                        size = HigButtonSize.Medium,
                        modifier = Modifier.semantics { contentDescription = importBatchResumeActionText(state) },
                    )
                    HigButton(
                        text = HIG_IMPORT_SUBMITTING_ABANDON,
                        onClick = onAbandon,
                        variant = HigButtonVariant.Gray,
                        size = HigButtonSize.Medium,
                        modifier = Modifier.semantics { contentDescription = HIG_IMPORT_SUBMITTING_ABANDON_DESCRIPTION },
                    )
                }
            }
        }
    }
}

/** One dispatch-page row: the candidate identity, its own progress sentence and the Unknown check key. */
@Composable
private fun HigImportSubmittingItemRow(
    itemState: ImportBatchSubmittingItem,
    onCheckUnknownItem: (ImportCandidateId) -> Unit,
    showDivider: Boolean,
) {
    val tokens = LocalUiTokens.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s12),
        ) {
            Text(
                HIG_IMPORT_SUBMITTING_CANDIDATE_PREFIX + itemState.item.candidateId.value,
                style = tokens.type.body,
                color = tokens.label,
            )
            Text(importBatchItemProgressText(itemState), style = tokens.type.footnote, color = tokens.label2)
            if (itemState.outcome is ImportBatchItemOutcome.Unknown) {
                HigButton(
                    text = HIG_IMPORT_SUBMITTING_CHECK,
                    onClick = { onCheckUnknownItem(itemState.item.candidateId) },
                    variant = HigButtonVariant.Tinted,
                    size = HigButtonSize.Medium,
                    modifier = Modifier.semantics { contentDescription = HIG_IMPORT_SUBMITTING_CHECK_DESCRIPTION },
                )
            }
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 1.dp,
                color = tokens.separator,
                modifier = Modifier.padding(start = tokens.spacing.s16),
            )
        }
    }
}
