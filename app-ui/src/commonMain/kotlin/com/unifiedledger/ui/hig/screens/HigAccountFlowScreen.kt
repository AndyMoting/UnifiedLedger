package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.P806AccountPostingRow
import com.unifiedledger.application.P806SnapshotFailure
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.ACCOUNT_FLOW_EMPTY_TEXT
import com.unifiedledger.ui.ACCOUNT_FLOW_LOADING_TEXT
import com.unifiedledger.ui.ACCOUNT_FLOW_NOT_LOADED_TEXT
import com.unifiedledger.ui.ACCOUNT_FLOW_UNWIRED_TEXT
import com.unifiedledger.ui.AccountFlowBodyFace
import com.unifiedledger.ui.FlowFooterState
import com.unifiedledger.ui.ListScrollPosition
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalUiPresentationProfile
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.RECONCILIATION_TITLE
import com.unifiedledger.ui.UiPresentationProfile
import com.unifiedledger.ui.accountBalanceText
import com.unifiedledger.ui.accountFlowBodyFace
import com.unifiedledger.ui.accountFlowCountText
import com.unifiedledger.ui.accountFlowFailureText
import com.unifiedledger.ui.accountFlowFooterState
import com.unifiedledger.ui.accountFlowLoadActionLabel
import com.unifiedledger.ui.accountFlowOldContextText
import com.unifiedledger.ui.accountFlowRowAmountText
import com.unifiedledger.ui.accountFlowRowContentDescription
import com.unifiedledger.ui.accountFlowRowHeadlineText
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigEmptyState
import com.unifiedledger.ui.components.hig.HigGroupedList
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.components.hig.HigLoading
import com.unifiedledger.ui.components.hig.HigLoadingStyle
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.p806MinorUnitsText
import com.unifiedledger.ui.theme.LocalUiTokens

/** §10.7: the page's own heading, verbatim from the P8 body's title row (D-S4-3-2: 文案不新造). */
internal const val HIG_ACCOUNT_FLOW_TITLE: String = "账户流水"

/** The paged-footer words of the P8 `P8FlowFooter`, verbatim (D-S4-3-4 keeps the manual semantics). */
internal const val HIG_FLOW_LOAD_MORE: String = "加载更多"
internal const val HIG_FLOW_LOADING_MORE: String = "正在加载更多…"
internal const val HIG_FLOW_RETRY_MORE: String = "加载失败，点击重试"
internal const val HIG_FLOW_END: String = "已到末页"

/** The P8 bodies' own retry word (the account flow and the drilldown failures). */
internal const val HIG_FLOW_RETRY: String = "重试"

/** The shared flow row's click label (the P8 `LedgerEntryFlowRow`'s own `onClickLabel`). */
internal const val HIG_FLOW_VIEW_DETAIL: String = "查看交易详情"

/**
 * Replaces ONE already-formatted amount segment inside a composite sentence with its masked form, and
 * leaves every other character alone (r1 P1-1).
 *
 * The P8 account-flow builders take no formatter, so the mask is applied to the SEGMENT they embed
 * instead of to the whole sentence: the business kind, the 资金发生日期, the note and the account name
 * keep whatever digits they carry — the same digits the row's visible headline shows — while the amount
 * run becomes [maskAmountText]'s token. With `masked = false` the substitution is the identity, so the
 * mask-off output stays byte-identical to the P8 sentence. Pure, so the same-source rule is asserted
 * without a composition.
 */
internal fun higMaskAmountSegment(
    text: String,
    amountSegment: String,
    masked: Boolean,
): String = if (amountSegment.isEmpty()) text else text.replace(amountSegment, higMaskedAmount(amountSegment, masked))

/**
 * The single visible string of one manual-pagination face. Pure, so the four §10.7 footer states are
 * asserted without a composition (G8 「分页文案」) and no screen can invent a fifth word.
 */
internal fun higFlowFooterText(state: FlowFooterState): String =
    when (state) {
        FlowFooterState.LOADING -> HIG_FLOW_LOADING_MORE
        FlowFooterState.RETRY -> HIG_FLOW_RETRY_MORE
        FlowFooterState.FETCH_MORE -> HIG_FLOW_LOAD_MORE
        FlowFooterState.END -> HIG_FLOW_END
    }

/**
 * The HIG page footer of every paged list in this batch (D-S4-3-4: 手动分页).
 *
 * It is the §9.19/§9.13 material over the SAME [FlowFooterState] vocabulary the P8 `P8FlowFooter`
 * renders — loading bars beside the existing sentence, the two explicit keys for 重试/加载更多 and the
 * frozen 已到末页 line — and it deliberately starts NO read on composition: no `LaunchedEffect`, no
 * scroll-end auto-continuation. The user's own click is the only way to ask for the next page.
 */
@Composable
internal fun HigManualFlowFooter(
    state: FlowFooterState,
    onLoadMore: () -> Unit,
    onRetryLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUiTokens.current
    Column(modifier.fillMaxWidth().padding(vertical = tokens.spacing.s8)) {
        when (state) {
            FlowFooterState.LOADING ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HigLoading(style = HigLoadingStyle.Bars)
                    Spacer(Modifier.width(tokens.spacing.s8))
                    Text(text = HIG_FLOW_LOADING_MORE, style = tokens.type.footnote, color = tokens.label2)
                }
            FlowFooterState.RETRY ->
                HigButton(
                    text = HIG_FLOW_RETRY_MORE,
                    onClick = onRetryLoadMore,
                    variant = HigButtonVariant.Gray,
                    size = HigButtonSize.Medium,
                )
            FlowFooterState.FETCH_MORE ->
                HigButton(
                    text = HIG_FLOW_LOAD_MORE,
                    onClick = onLoadMore,
                    variant = HigButtonVariant.Tinted,
                    size = HigButtonSize.Medium,
                )
            FlowFooterState.END -> Text(text = HIG_FLOW_END, style = tokens.type.footnote, color = tokens.label2)
        }
    }
}

/**
 * The §10.7 HIG face of the read-only account-flow page: the account's identity and exact balance as
 * the page head, then the account's own postings in the read's order, then the manual page footer.
 *
 * Every face decision, sentence, count and row text comes from the SAME pure projections the P8 body
 * reads ([accountFlowBodyFace], [accountFlowCountText], [accountFlowFailureText],
 * [accountFlowOldContextText], [accountFlowRowHeadlineText], [accountFlowRowAmountText],
 * [accountFlowRowContentDescription], [accountFlowFooterState]) — this face only swaps the containers
 * and the row material (D-S4-3-2). The one deliberate display addition is the task book's: every
 * amount is masked at the one place it becomes text (D-S4-3-5) — the balance headline as a whole amount
 * string, a row's sentence through [higMaskAmountSegment] so only the amount run is hidden — and the
 * announced sentence is built from the same masked amount, so TalkBack and the screen never disagree.
 *
 * Zero write entries: the exits are 返回, the existing 账户对账 entry, the read-only page reads
 * (first page / 加载更多 / retry) and the read-only detail row entry.
 */
@Composable
internal fun HigAccountFlowScreen(
    state: P503AppState.AccountFlow,
    accountNames: Map<AccountId, String>,
    onClose: () -> Unit,
    onLoadMore: () -> Unit,
    onRetryLoadMore: () -> Unit,
    onSelectTransaction: ((TransactionId) -> Unit)? = null,
    onOpenReconciliation: (() -> Unit)? = null,
    registerListScroll: ((ScrollState) -> Unit)? = null,
    restoreScrollTo: ListScrollPosition? = null,
    onScrollRestored: () -> Unit = {},
) {
    val tokens = LocalUiTokens.current
    val masked = LocalAmountMask.current
    val profile = LocalUiPresentationProfile.current
    val scrollState = rememberScrollState()
    LaunchedEffect(registerListScroll) { registerListScroll?.invoke(scrollState) }
    val pendingRestore = restoreScrollTo
    LaunchedEffect(pendingRestore) {
        if (pendingRestore != null) {
            runCatching { scrollState.scrollTo(pendingRestore.firstVisibleItemScrollOffset) }
            onScrollRestored()
        }
    }
    val accountName = accountNames[state.accountId] ?: state.accountId.value
    Column(modifier = Modifier.fillMaxSize().background(tokens.grouped)) {
        Row(modifier = Modifier.fillMaxWidth().padding(end = tokens.spacing.s16), verticalAlignment = Alignment.CenterVertically) {
            HigLargeTitle(title = HIG_ACCOUNT_FLOW_TITLE, modifier = Modifier.weight(1f))
            if (onOpenReconciliation != null) {
                HigButton(
                    text = RECONCILIATION_TITLE,
                    onClick = onOpenReconciliation,
                    variant = HigButtonVariant.Tinted,
                    size = HigButtonSize.Medium,
                )
            }
            HigButton(
                text = HIG_SMALL_PAGE_BACK,
                onClick = onClose,
                variant = HigButtonVariant.Plain,
                size = HigButtonSize.Medium,
            )
        }
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(horizontal = tokens.spacing.s16)
                    .padding(bottom = tokens.spacing.s24),
        ) {
            HigAccountFlowHeadline(
                balanceText = higMaskedAmount(accountBalanceText(state.balanceMinorUnits, state.balanceCurrency), masked),
                balanceLine = state.balanceLine,
            )
            val face = accountFlowBodyFace(state)
            when (face) {
                AccountFlowBodyFace.UNWIRED -> HigAccountFlowStatus(ACCOUNT_FLOW_UNWIRED_TEXT)
                AccountFlowBodyFace.NOT_LOADED -> {
                    HigAccountFlowStatus(ACCOUNT_FLOW_NOT_LOADED_TEXT)
                    accountFlowLoadActionLabel(face)?.let { label ->
                        Spacer(Modifier.height(tokens.spacing.s8))
                        HigButton(
                            text = label,
                            onClick = onLoadMore,
                            variant = HigButtonVariant.Tinted,
                            size = HigButtonSize.Medium,
                        )
                    }
                }
                AccountFlowBodyFace.LOADING -> {
                    HigLoading(style = HigLoadingStyle.Bars)
                    Spacer(Modifier.height(tokens.spacing.s8))
                    HigAccountFlowStatus(ACCOUNT_FLOW_LOADING_TEXT)
                }
                AccountFlowBodyFace.FAILED -> HigAccountFlowRetryFace(state = state, onRetryLoadMore = onRetryLoadMore)
                AccountFlowBodyFace.EMPTY -> HigEmptyState(title = ACCOUNT_FLOW_EMPTY_TEXT, body = "")
                AccountFlowBodyFace.LIST -> {
                    state.totalCount?.let { totalCount ->
                        HigAccountFlowStatus(accountFlowCountText(totalCount))
                    }
                    accountFlowOldContextText(state)?.let { oldContext ->
                        HigAccountFlowStatus(oldContext)
                    }
                    // A failed continuation shows its typed copy beside the previous payload; while the
                    // retry is in flight the footer already says so, so the stale copy is not repeated.
                    if (!state.rowsLoading) {
                        state.failure?.let { failure ->
                            HigAccountFlowFailure(accountFlowFailureText(failure))
                        }
                    }
                    Spacer(Modifier.height(tokens.spacing.s8))
                    HigGroupedList(flush = true) {
                        state.loadedRows.forEachIndexed { index, row ->
                            HigAccountFlowRow(
                                row = row,
                                accountName = accountName,
                                masked = masked,
                                profile = profile,
                                onSelectTransaction = onSelectTransaction,
                            )
                            if (index < state.loadedRows.lastIndex) {
                                HorizontalDivider(
                                    thickness = 1.dp,
                                    color = tokens.separator,
                                    modifier = Modifier.padding(start = tokens.spacing.s16),
                                )
                            }
                        }
                    }
                    HigManualFlowFooter(
                        state = accountFlowFooterState(state),
                        onLoadMore = onLoadMore,
                        onRetryLoadMore = onRetryLoadMore,
                    )
                }
            }
        }
    }
}

/** The page head: the account's exact display balance (masked) over the host-projected identity line. */
@Composable
private fun HigAccountFlowHeadline(
    balanceText: String,
    balanceLine: String,
) {
    val tokens = LocalUiTokens.current
    Column(modifier = Modifier.fillMaxWidth().padding(top = tokens.spacing.s8, bottom = tokens.spacing.s12)) {
        Text(text = balanceText, style = tokens.type.title2, color = tokens.label)
        Text(text = balanceLine, style = tokens.type.footnote, color = tokens.label2)
    }
}

/** One P8 sentence in the HIG body type: the face's own words, never a new one. */
@Composable
private fun HigAccountFlowStatus(text: String) {
    val tokens = LocalUiTokens.current
    Text(text = text, style = tokens.type.footnote, color = tokens.label2)
}

/** The typed failure copy in the §4.2 destructive ink (the P8 body's `colorScheme.error`). */
@Composable
private fun HigAccountFlowFailure(text: String) {
    val tokens = LocalUiTokens.current
    Text(text = text, style = tokens.type.footnote, color = tokens.negativeInk)
}

/**
 * The typed-failure face with a REAL retry key, mirroring the P8 body exactly: while the retry read is
 * in flight the face says so instead of offering an inert button; otherwise it states the typed failure
 * and the 重试 key.
 */
@Composable
private fun HigAccountFlowRetryFace(
    state: P503AppState.AccountFlow,
    onRetryLoadMore: () -> Unit,
) {
    val tokens = LocalUiTokens.current
    if (state.rowsLoading) {
        HigAccountFlowStatus(ACCOUNT_FLOW_LOADING_TEXT)
        return
    }
    HigAccountFlowFailure(accountFlowFailureText(state.failure ?: P806SnapshotFailure.Unavailable))
    Spacer(Modifier.height(tokens.spacing.s8))
    HigButton(
        text = HIG_FLOW_RETRY,
        onClick = onRetryLoadMore,
        variant = HigButtonVariant.Gray,
        size = HigButtonSize.Medium,
    )
}

/**
 * One posting row (the §9.6 list material over the P8 canvas-06 row): the existing headline (「资金发生
 * 日期」 + the Shanghai local day + note/kind) and the existing account-and-amount line, both in one
 * merged announcable node whose sentence is the P8 `accountFlowRowContentDescription`. The mask hides the
 * amount run of BOTH strings and only that run (r1 P1-1), so the date and the account name TalkBack reads
 * are the same ones the row shows.
 *
 * The row stays inert when the host wired no detail entry (the P8 F1 shape): a null callback renders no
 * dead click.
 */
@Composable
private fun HigAccountFlowRow(
    row: P806AccountPostingRow,
    accountName: String,
    masked: Boolean,
    profile: UiPresentationProfile,
    onSelectTransaction: ((TransactionId) -> Unit)?,
) {
    val tokens = LocalUiTokens.current
    val headline = accountFlowRowHeadlineText(row, profile)
    // D-S4-3-5 / r1 P1-1: the mask reaches the AMOUNT RUN only. The date, the note and the account name
    // keep their digits — exactly as the headline above shows them — so the visible line and the
    // announced sentence stay the same sentence with the same masked number (§13 同源).
    val plainAmountText = p806MinorUnitsText(row.amount.minorUnits, row.amount.currency.precision)
    val amountLine = higMaskAmountSegment(accountFlowRowAmountText(row, accountName), plainAmountText, masked)
    val description = higMaskAmountSegment(accountFlowRowContentDescription(row, accountName, profile), plainAmountText, masked)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(
                    enabled = onSelectTransaction != null,
                    onClickLabel = HIG_FLOW_VIEW_DETAIL,
                ) {
                    onSelectTransaction?.invoke(row.transactionId)
                }.semantics(mergeDescendants = true) { contentDescription = description }
                .padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8),
    ) {
        Text(text = headline, style = tokens.type.body, color = tokens.label)
        Text(
            text = amountLine,
            style = tokens.type.footnote,
            color = if (row.amount.minorUnits < 0L) tokens.negativeInk else tokens.label2,
        )
    }
}
