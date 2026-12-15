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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.unifiedledger.ui.accountFlowRowSubtitleText
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_PAGE_TOP_INSET
import com.unifiedledger.ui.miuix.MIUIX_SHELL_BOTTOM_INSET
import com.unifiedledger.ui.miuix.MiuixBackLink
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixPageLine
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.miuix.MiuixTextKey
import com.unifiedledger.ui.p806MinorUnitsText
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** §10.7: the page's own heading, verbatim from the P8 body's title row (D-S4-3-2: 文案不新造). */
internal const val HIG_ACCOUNT_FLOW_TITLE: String = "账户流水"

/** The paged-footer words of the P8 `P8FlowFooter`, verbatim (D-S4-3-4 keeps the manual semantics). */
internal const val HIG_FLOW_LOAD_MORE: String = "加载更多"
internal const val HIG_FLOW_LOADING_MORE: String = "正在加载更多…"

/**
 * The retry face's state line. D-375 第 13 条：失败文案只陈述状态，所以旧的「加载失败，点击重试」
 * 去掉操作说明——接下来做什么由它下面那一行「重试」键承担。
 */
internal const val HIG_FLOW_RETRY_MORE: String = "加载失败"
internal const val HIG_FLOW_END: String = "已到末页"

/** The P8 bodies' own retry word (the account flow and the drilldown failures). */
internal const val HIG_FLOW_RETRY: String = "重试"

/** The shared flow row's click label (the P8 `LedgerEntryFlowRow`'s own `onClickLabel`). */
internal const val HIG_FLOW_VIEW_DETAIL: String = "查看交易详情"

/** 卡片里一行文字的上下内边距、卡片外整句的上下留白与页尾留白（与账户页同一处行节奏）。 */
private val HIG_FLOW_ROW_VERTICAL = 12.dp
private val HIG_FLOW_HEADLINE_VERTICAL = 14.dp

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
 * It is the same [FlowFooterState] vocabulary the P8 `P8FlowFooter` renders — the loading and
 * end-of-list states are one gray line each, the two live states are text keys (加载更多 / 重试) and a
 * failed continuation states its failure above the key instead of inside the key, so the copy only
 * states the state (D-375 第 13 条). It deliberately starts NO read on composition: no
 * `LaunchedEffect`, no scroll-end auto-continuation. The user's own click is the only way to ask for
 * the next page.
 */
@Composable
internal fun HigManualFlowFooter(
    state: FlowFooterState,
    onLoadMore: () -> Unit,
    onRetryLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        when (state) {
            FlowFooterState.LOADING -> MiuixPageLine(text = HIG_FLOW_LOADING_MORE)
            FlowFooterState.RETRY -> {
                MiuixPageLine(text = HIG_FLOW_RETRY_MORE, color = MiuixTheme.colorScheme.error)
                MiuixTextKey(text = HIG_FLOW_RETRY, onClick = onRetryLoadMore, modifier = Modifier.padding(horizontal = MIUIX_CARD_INSET))
            }
            FlowFooterState.FETCH_MORE ->
                MiuixTextKey(text = HIG_FLOW_LOAD_MORE, onClick = onLoadMore, modifier = Modifier.padding(horizontal = MIUIX_CARD_INSET))
            FlowFooterState.END -> MiuixPageLine(text = HIG_FLOW_END)
        }
    }
}

/**
 * The §10.7 HIG face of the read-only account-flow page: the account's identity and exact balance as
 * the page head, then the account's own postings in the read's order, then the manual page footer.
 *
 * 2026-12-12 外观迁移（D-375）：整页换成组件库的推入页版式——顶部是内容里的「‹ 返回」加大标题，余额
 * 与身份行落在一张卡片里，账户对账是标题下的一行文字键，分录是组头 + 卡片 + 行，取色与字号全部走
 * `MiuixTheme`，不再用 HIG 的页头、分组列表、空态与页脚组件。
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
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                // 推入页是叠在上一页之上的，自己必须铺底，否则上一页会透出来。
                .background(MiuixTheme.colorScheme.surface)
                .verticalScroll(scrollState)
                .padding(top = MIUIX_PAGE_TOP_INSET, bottom = MIUIX_SHELL_BOTTOM_INSET),
    ) {
        // D-375 第 3 条: 推入页没有顶栏，返回是内容里的一行「‹ 返回」加系统手势。
        MiuixBackLink(label = HIG_SMALL_PAGE_BACK, onClick = onClose)
        HigLargeTitle(title = HIG_ACCOUNT_FLOW_TITLE)
        HigAccountFlowHeadline(
            balanceText = higMaskedAmount(accountBalanceText(state.balanceMinorUnits, state.balanceCurrency), masked),
            balanceLine = state.balanceLine,
        )
        if (onOpenReconciliation != null) {
            // 次要动作是文字键：与卡片里的文字左对齐，不和卡片抢分量。
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
            ) {
                MiuixTextKey(text = RECONCILIATION_TITLE, onClick = onOpenReconciliation)
            }
        }
        val face = accountFlowBodyFace(state)
        when (face) {
            AccountFlowBodyFace.UNWIRED -> MiuixPageLine(text = ACCOUNT_FLOW_UNWIRED_TEXT)
            AccountFlowBodyFace.NOT_LOADED -> {
                MiuixPageLine(text = ACCOUNT_FLOW_NOT_LOADED_TEXT)
                accountFlowLoadActionLabel(face)?.let { label ->
                    MiuixTextKey(text = label, onClick = onLoadMore, modifier = Modifier.padding(horizontal = MIUIX_CARD_INSET))
                }
            }
            AccountFlowBodyFace.LOADING -> MiuixPageLine(text = ACCOUNT_FLOW_LOADING_TEXT)
            AccountFlowBodyFace.FAILED -> HigAccountFlowRetryFace(state = state, onRetryLoadMore = onRetryLoadMore)
            AccountFlowBodyFace.EMPTY -> MiuixPageLine(text = ACCOUNT_FLOW_EMPTY_TEXT)
            AccountFlowBodyFace.LIST -> {
                state.totalCount?.let { totalCount ->
                    MiuixPageLine(text = accountFlowCountText(totalCount))
                }
                accountFlowOldContextText(state)?.let { oldContext ->
                    MiuixPageLine(text = oldContext)
                }
                // A failed continuation shows its typed copy beside the previous payload; while the
                // retry is in flight the footer already says so, so the stale copy is not repeated.
                if (!state.rowsLoading) {
                    state.failure?.let { failure ->
                        MiuixPageLine(text = accountFlowFailureText(failure), color = MiuixTheme.colorScheme.error)
                    }
                }
                if (state.loadedRows.isNotEmpty()) {
                    MiuixCardGroup {
                        state.loadedRows.forEachIndexed { index, row ->
                            if (index > 0) MiuixRowDivider()
                            HigAccountFlowRow(
                                row = row,
                                accountName = accountName,
                                masked = masked,
                                profile = profile,
                                onSelectTransaction = onSelectTransaction,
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
        Spacer(Modifier.height(24.dp))
    }
}

/** The page head: the account's exact display balance (masked) over the host-projected identity line. */
@Composable
private fun HigAccountFlowHeadline(
    balanceText: String,
    balanceLine: String,
) {
    MiuixCardGroup {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = HIG_FLOW_HEADLINE_VERTICAL)) {
            Text(text = balanceText, style = MiuixTheme.textStyles.headline1, color = MiuixTheme.colorScheme.onBackground)
            Spacer(Modifier.height(2.dp))
            Text(text = balanceLine, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    }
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
    if (state.rowsLoading) {
        MiuixPageLine(text = ACCOUNT_FLOW_LOADING_TEXT)
        return
    }
    MiuixPageLine(
        text = accountFlowFailureText(state.failure ?: P806SnapshotFailure.Unavailable),
        color = MiuixTheme.colorScheme.error,
    )
    MiuixTextKey(
        text = HIG_FLOW_RETRY,
        onClick = onRetryLoadMore,
        modifier = Modifier.padding(horizontal = MIUIX_CARD_INSET),
    )
}

/**
 * One posting row (the card row of the new family over the P8 canvas-06 row): the existing headline
 * (「资金发生日期」 + the Shanghai local day + note/kind) and the existing account-and-amount line, both
 * in one merged announcable node whose sentence is the P8 `accountFlowRowContentDescription`. The mask
 * hides the amount run of BOTH strings and only that run (r1 P1-1), so the date and the account name
 * TalkBack reads are the same ones the row shows.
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
    val headline = accountFlowRowHeadlineText(row, profile)
    val subtitle = accountFlowRowSubtitleText(row, profile)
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
                .padding(horizontal = 16.dp, vertical = HIG_FLOW_ROW_VERTICAL),
    ) {
        Text(text = headline, style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onBackground)
        Text(text = subtitle, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        Text(text = amountLine, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}
