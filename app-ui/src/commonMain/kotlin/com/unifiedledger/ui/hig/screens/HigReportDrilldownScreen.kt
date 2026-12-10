package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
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
import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.P806SnapshotFailure
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.ListScrollPosition
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalUiPresentationProfile
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.P806DrilldownFace
import com.unifiedledger.ui.P806_DRILLDOWN_EMPTY_TEXT
import com.unifiedledger.ui.P806_DRILLDOWN_LOADING_TEXT
import com.unifiedledger.ui.P806_DRILLDOWN_LOAD_ACTION_TEXT
import com.unifiedledger.ui.P806_DRILLDOWN_NOT_LOADED_TEXT
import com.unifiedledger.ui.P806_DRILLDOWN_UNWIRED_TEXT
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigDayHeader
import com.unifiedledger.ui.components.hig.HigEmptyState
import com.unifiedledger.ui.components.hig.HigLoading
import com.unifiedledger.ui.components.hig.HigLoadingStyle
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.flowRowContentDescriptionFor
import com.unifiedledger.ui.flowRowHeaderText
import com.unifiedledger.ui.flowRowPostingLineText
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.p806DrilldownCountText
import com.unifiedledger.ui.p806DrilldownFace
import com.unifiedledger.ui.p806DrilldownFailureText
import com.unifiedledger.ui.p806DrilldownFooterState
import com.unifiedledger.ui.p806DrilldownHeaderLabel
import com.unifiedledger.ui.p806DrilldownOldContextText
import com.unifiedledger.ui.p806MinorUnitsText
import com.unifiedledger.ui.p8GroupByDay
import com.unifiedledger.ui.theme.LocalUiTokens
import kotlinx.datetime.LocalDate

/** §10.7: the page's own heading, verbatim from the P8 body's title row (D-S4-3-2: 文案不新造). */
internal const val HIG_DRILLDOWN_TITLE: String = "报表明细"

/**
 * The drilldown's day-group header text, the P8 body's own literal verbatim: the reporting day and the
 * group's own row count, never a sum. Pure, so the string is pinned without a composition.
 */
internal fun higDrilldownDayHeaderText(
    date: LocalDate,
    count: Int,
): String = "$date · $count 笔"

/**
 * The search result list's day-group header text, the P8 `P8DayGroupHeader` literal verbatim (its own
 * disclosure glyph included): the collapse marker, the reporting day and the group's row count.
 *
 * The HIG face keeps this EXACT sentence — §10.7 fixes the容器与行样式 of the remaining screens while
 * the copy stays the P8 body's — and only swaps the header's material (D-S4-3-2). Pure, so the string
 * is pinned without a composition.
 */
internal fun higFlowDayHeaderText(
    expanded: Boolean,
    date: LocalDate,
    count: Int,
): String = "${if (expanded) "▾" else "▸"} $date · $count 笔"

/**
 * The amount formatter of one [HigFlowRow] under the display mask (D-S4-3-5 / r1 P1-1): the mask is
 * pushed INTO the formatter the P8 builders already accept, so they hide the amount run of every line and
 * nothing else — the business kind, the statistics time, the note and the account name keep their digits,
 * exactly as the visible header shows them. With [masked] false the wrapper is the identity, so the
 * mask-off output stays byte-identical to the P8 sentence. Pure, so the same-source rule is asserted
 * without a composition.
 */
internal fun higFlowRowMaskingAmountText(
    amountText: (Long, Int) -> String,
    masked: Boolean,
): (Long, Int) -> String = { minorUnits, precision -> higMaskedAmount(amountText(minorUnits, precision), masked) }

/**
 * The one flow row of the HIG secondary lists (the search results and the report drilldown): the SAME
 * header, posting lines and TalkBack sentence the shared P8 `LedgerEntryFlowRow` renders for the active
 * display profile ([flowRowHeaderText], [flowRowPostingLineText], [flowRowContentDescriptionFor]) in the
 * §9.6/§9.7 row material.
 *
 * This row is deliberately built from those builders instead of the HIG home's `HigEntryRow`: the home
 * row's Android projection needs the catalog snapshot to state its amount lines, and neither of these
 * two pages carries one — with no catalog it would have to claim 「未加载」 where the P8 body states the
 * exact posting legs. The amount lines therefore come from the same formatter the P8 body passes
 * ([amountText], the drilldown's exact `p806MinorUnitsText`) and then pass [higMaskedAmount] (D-S4-3-5),
 * which is display-only; the announced sentence is masked through the same door.
 */
@Composable
internal fun HigFlowRow(
    row: LedgerEntryRow,
    accountNames: Map<AccountId, String>,
    onSelectTransaction: (TransactionId) -> Unit,
    interactionsEnabled: Boolean,
    masked: Boolean,
    modifier: Modifier = Modifier,
    onSampleScroll: (() -> ListScrollPosition?)? = null,
    amountText: (Long, Int) -> String = ::formatMinorUnits,
) {
    val tokens = LocalUiTokens.current
    val profile = LocalUiPresentationProfile.current
    val accountNameOf = { accountId: AccountId -> accountNames[accountId] ?: accountId.value }
    // D-S4-3-5 / r1 P1-1: the mask is pushed DOWN into the amount formatter, so the two P8 builders hide
    // the amount run of every line and nothing else — the business kind, the statistics time, the note and
    // the account name stay byte-identical to what the visible header shows (§13 同源).
    val maskingAmountText = higFlowRowMaskingAmountText(amountText, masked)
    val amountLines =
        row.postings.map { posting ->
            flowRowPostingLineText(
                accountNameOf(posting.accountId),
                posting.amount.minorUnits,
                posting.amount.currency.precision,
                posting.amount.currency.code,
                maskingAmountText,
            )
        }
    val description = flowRowContentDescriptionFor(profile, row, accountNames, maskingAmountText)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(enabled = interactionsEnabled, onClickLabel = HIG_FLOW_VIEW_DETAIL) {
                    // The page's own scroll position is sampled synchronously at click time (the P8
                    // V-5 mechanism) and rides the open-detail event.
                    onSampleScroll?.invoke()
                    onSelectTransaction(row.transactionId)
                }.semantics(mergeDescendants = true) { contentDescription = description }
                .padding(vertical = tokens.spacing.s8),
    ) {
        Text(text = flowRowHeaderText(profile, row), style = tokens.type.body, color = tokens.label)
        amountLines.forEach { line ->
            Text(text = line, style = tokens.type.footnote, color = tokens.label2)
        }
    }
}

/**
 * The §10.7 HIG face of the read-only report drilldown: the typed target and its read instant as the
 * page head, then the six explicit faces over the SAME pure decisions the P8 body branches on
 * ([p806DrilldownFace], [p806DrilldownHeaderLabel], [p806DrilldownCountText],
 * [p806DrilldownFailureText], [p806DrilldownOldContextText], [p806DrilldownFooterState]) with the
 * manual page footer of D-S4-3-4.
 *
 * Zero write entries: the exits are 返回, the page reads (first page / 加载更多 / retry) and each row's
 * read-only detail entry, which carries this page's own sampled scroll. A loading or failed request
 * keeps the last success visible and LABELS it as old context; only an empty SUCCESS renders the
 * explicit empty copy (V-7 / R-Q06-4).
 */
@Composable
internal fun HigReportDrilldownScreen(
    state: P503AppState.ReportDrilldown,
    accountNames: Map<AccountId, String>,
    onClose: () -> Unit,
    onLoadMore: () -> Unit,
    onRetryLoadMore: () -> Unit,
    onSelectTransaction: ((TransactionId, ListScrollPosition?) -> Unit)?,
    restoreScrollTo: ListScrollPosition? = null,
    onScrollRestored: () -> Unit = {},
) {
    val tokens = LocalUiTokens.current
    val masked = LocalAmountMask.current
    val scrollState = rememberScrollState()
    LaunchedEffect(restoreScrollTo) {
        val pendingRestore = restoreScrollTo
        if (pendingRestore != null) {
            runCatching { scrollState.scrollTo(pendingRestore.firstVisibleItemScrollOffset) }
            onScrollRestored()
        }
    }
    val sampleScroll: () -> ListScrollPosition =
        { ListScrollPosition(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = scrollState.value) }
    val rowSelect: (TransactionId) -> Unit = { transactionId -> onSelectTransaction?.invoke(transactionId, sampleScroll()) }
    val rowsEnabled = onSelectTransaction != null
    Column(modifier = Modifier.fillMaxSize().background(tokens.grouped)) {
        HigSmallPageHeader(title = HIG_DRILLDOWN_TITLE, onBack = onClose)
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(horizontal = tokens.spacing.s16)
                    .padding(bottom = tokens.spacing.s24),
        ) {
            // The typed target + its read instant, present in every face (a loading/failed request must
            // label the old payload whose rows it keeps visible).
            Text(
                text = p806DrilldownHeaderLabel(state),
                style = tokens.type.footnote,
                color = tokens.label2,
                modifier = Modifier.padding(vertical = tokens.spacing.s4),
            )
            when (p806DrilldownFace(state)) {
                P806DrilldownFace.UNWIRED -> HigDrilldownStatus(P806_DRILLDOWN_UNWIRED_TEXT)
                P806DrilldownFace.NOT_LOADED -> {
                    HigDrilldownStatus(P806_DRILLDOWN_NOT_LOADED_TEXT)
                    Spacer(Modifier.height(tokens.spacing.s8))
                    HigButton(
                        text = P806_DRILLDOWN_LOAD_ACTION_TEXT,
                        onClick = onLoadMore,
                        variant = HigButtonVariant.Tinted,
                        size = HigButtonSize.Medium,
                    )
                }
                P806DrilldownFace.LOADING -> {
                    HigLoading(style = HigLoadingStyle.Bars)
                    Spacer(Modifier.height(tokens.spacing.s8))
                    HigDrilldownStatus(P806_DRILLDOWN_LOADING_TEXT)
                    // A continuation keeps the previous rows visible, labelled as old context, with the
                    // footer saying the next page is in flight; the first-page read has no rows to keep.
                    if (state.loadedRows.isNotEmpty()) {
                        HigDrilldownOldRows(state = state, accountNames = accountNames, rowsEnabled = rowsEnabled, masked = masked, rowSelect = rowSelect)
                        HigManualFlowFooter(
                            state = p806DrilldownFooterState(state),
                            onLoadMore = onLoadMore,
                            onRetryLoadMore = onRetryLoadMore,
                        )
                    }
                }
                P806DrilldownFace.FAILED -> {
                    HigDrilldownFailure(p806DrilldownFailureText(state.failure ?: P806SnapshotFailure.Unavailable))
                    // r1 P1-2: a failed continuation keeps the last success visible, so it must be LABELLED
                    // as old context and carry its own count — the P8 FAILED face renders P806DrilldownOldRows
                    // for exactly that reason (D-343 §3.7 / V-7: 保留的上次成功绝不伪装成新数据).
                    HigDrilldownOldRows(
                        state = state,
                        accountNames = accountNames,
                        rowsEnabled = rowsEnabled,
                        masked = masked,
                        rowSelect = rowSelect,
                    )
                    Spacer(Modifier.height(tokens.spacing.s8))
                    HigButton(
                        text = HIG_FLOW_RETRY,
                        onClick = onRetryLoadMore,
                        variant = HigButtonVariant.Gray,
                        size = HigButtonSize.Medium,
                    )
                }
                P806DrilldownFace.READY_EMPTY -> {
                    state.totalCount?.let { totalCount ->
                        HigDrilldownStatus(p806DrilldownCountText(totalCount))
                    }
                    HigEmptyState(title = P806_DRILLDOWN_EMPTY_TEXT, body = "")
                }
                P806DrilldownFace.READY_NON_EMPTY -> {
                    state.totalCount?.let { totalCount ->
                        HigDrilldownStatus(p806DrilldownCountText(totalCount))
                    }
                    HigDrilldownRows(rows = state.loadedRows, accountNames = accountNames, rowsEnabled = rowsEnabled, masked = masked, rowSelect = rowSelect)
                    HigManualFlowFooter(
                        state = p806DrilldownFooterState(state),
                        onLoadMore = onLoadMore,
                        onRetryLoadMore = onRetryLoadMore,
                    )
                }
            }
        }
    }
}

/** The previous success kept visible beside a loading or failed request, captioned as old context. */
@Composable
private fun HigDrilldownOldRows(
    state: P503AppState.ReportDrilldown,
    accountNames: Map<AccountId, String>,
    rowsEnabled: Boolean,
    masked: Boolean,
    rowSelect: (TransactionId) -> Unit,
) {
    p806DrilldownOldContextText(state)?.let { oldContext ->
        HigDrilldownStatus(oldContext)
    }
    if (state.loadedRows.isNotEmpty()) {
        state.totalCount?.let { totalCount ->
            HigDrilldownStatus(p806DrilldownCountText(totalCount))
        }
        HigDrilldownRows(
            rows = state.loadedRows,
            accountNames = accountNames,
            rowsEnabled = rowsEnabled,
            masked = masked,
            rowSelect = rowSelect,
        )
    }
}

/** The day-grouped rows, each group headed by the P8 body's own `{date} · {count} 笔` sentence. */
@Composable
private fun HigDrilldownRows(
    rows: List<LedgerEntryRow>,
    accountNames: Map<AccountId, String>,
    rowsEnabled: Boolean,
    masked: Boolean,
    rowSelect: (TransactionId) -> Unit,
) {
    val tokens = LocalUiTokens.current
    p8GroupByDay(rows).forEach { group ->
        HigDayHeader(
            leftText = higDrilldownDayHeaderText(group.date, group.count),
            modifier = Modifier.padding(top = tokens.spacing.s8),
        )
        group.rows.forEach { row ->
            // The drilldown's exact formatter stays in force (the P8 body passes it explicitly), so a
            // balanced posting set carrying Long.MIN_VALUE keeps its exact last minor unit.
            HigFlowRow(
                row = row,
                accountNames = accountNames,
                onSelectTransaction = rowSelect,
                interactionsEnabled = rowsEnabled,
                masked = masked,
                amountText = ::p806MinorUnitsText,
            )
        }
    }
}

/** One P8 sentence in the HIG body type: the face's own words, never a new one. */
@Composable
private fun HigDrilldownStatus(text: String) {
    val tokens = LocalUiTokens.current
    Text(text = text, style = tokens.type.footnote, color = tokens.label2)
}

/** The typed failure copy in the §4.2 destructive ink (the P8 body's `colorScheme.error`). */
@Composable
private fun HigDrilldownFailure(text: String) {
    val tokens = LocalUiTokens.current
    Text(text = text, style = tokens.type.footnote, color = tokens.negativeInk)
}
