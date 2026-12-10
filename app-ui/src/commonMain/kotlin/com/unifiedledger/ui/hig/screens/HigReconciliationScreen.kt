package com.unifiedledger.ui.hig.screens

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.unifiedledger.application.P408EvidenceResponsibility
import com.unifiedledger.application.P408MatchCandidate
import com.unifiedledger.application.P408MatchDisposition
import com.unifiedledger.application.P408ReconciliationStatus
import com.unifiedledger.application.P801AccountReconciliationQueueRow
import com.unifiedledger.application.P801AccountReconciliationStatusTotal
import com.unifiedledger.application.P801BindableEvidenceResult
import com.unifiedledger.application.P801CandidateProposal
import com.unifiedledger.application.P801CandidateProposalResult
import com.unifiedledger.application.P801ReconciledLegAudit
import com.unifiedledger.application.P801ReconciledLegAuditResult
import com.unifiedledger.application.P801ReconciliationCandidateEvidence
import com.unifiedledger.application.occurredPresentationTime
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.FlowFooterState
import com.unifiedledger.ui.ListScrollPosition
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalUiPresentationProfile
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.RECONCILIATION_AUDIT_HEADER
import com.unifiedledger.ui.RECONCILIATION_BIND_IRREVERSIBLE_WARNING
import com.unifiedledger.ui.RECONCILIATION_CANDIDATES_HEADER
import com.unifiedledger.ui.RECONCILIATION_ELEMENT_EXTERNAL_EVIDENCE
import com.unifiedledger.ui.RECONCILIATION_ELEMENT_HUMAN_DECISION
import com.unifiedledger.ui.RECONCILIATION_ELEMENT_MATCH_BASIS
import com.unifiedledger.ui.RECONCILIATION_ELEMENT_RESPONSIBILITY
import com.unifiedledger.ui.RECONCILIATION_EVIDENCE_ENTRY_TITLE
import com.unifiedledger.ui.RECONCILIATION_HISTORY_HEADER
import com.unifiedledger.ui.RECONCILIATION_HUMAN_DECISION_CONFIRM_MATCH
import com.unifiedledger.ui.RECONCILIATION_TITLE
import com.unifiedledger.ui.ReconciliationBackTarget
import com.unifiedledger.ui.ReconciliationQueueFace
import com.unifiedledger.ui.TechnicalInfoRow
import com.unifiedledger.ui.UiPresentationProfile
import com.unifiedledger.ui.cAmountText
import com.unifiedledger.ui.cBusinessKindText
import com.unifiedledger.ui.cTechnicalInfoDisclosure
import com.unifiedledger.ui.components.hig.HigActionBar
import com.unifiedledger.ui.components.hig.HigActionBarAction
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigCheckRow
import com.unifiedledger.ui.components.hig.HigDayHeader
import com.unifiedledger.ui.components.hig.HigGroupedList
import com.unifiedledger.ui.components.hig.HigRow
import com.unifiedledger.ui.components.hig.HigTopBar
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.reconciliationAuditDecisionLines
import com.unifiedledger.ui.reconciliationAuditEmptyHistoryText
import com.unifiedledger.ui.reconciliationAuditFailureText
import com.unifiedledger.ui.reconciliationAuditHeadlineText
import com.unifiedledger.ui.reconciliationAuditLinkHistoryText
import com.unifiedledger.ui.reconciliationAuditNoLinkText
import com.unifiedledger.ui.reconciliationAuditNotFoundText
import com.unifiedledger.ui.reconciliationAuditSourceText
import com.unifiedledger.ui.reconciliationAuditStatusHistoryText
import com.unifiedledger.ui.reconciliationAuditTechnicalRows
import com.unifiedledger.ui.reconciliationBindEnabled
import com.unifiedledger.ui.reconciliationBindStepVisible
import com.unifiedledger.ui.reconciliationBindableEvidenceFailureText
import com.unifiedledger.ui.reconciliationCandidateBlockReason
import com.unifiedledger.ui.reconciliationCandidateEligibilityText
import com.unifiedledger.ui.reconciliationCheckedPartitionText
import com.unifiedledger.ui.reconciliationConfirmEnabled
import com.unifiedledger.ui.reconciliationConfirmTechnicalRows
import com.unifiedledger.ui.reconciliationDispositionText
import com.unifiedledger.ui.reconciliationFailureText
import com.unifiedledger.ui.reconciliationMatchBasisText
import com.unifiedledger.ui.reconciliationNaturalDayDistanceText
import com.unifiedledger.ui.reconciliationNoBindableEvidenceText
import com.unifiedledger.ui.reconciliationNoCandidateEvidenceText
import com.unifiedledger.ui.reconciliationNoticeText
import com.unifiedledger.ui.reconciliationProposalFailureText
import com.unifiedledger.ui.reconciliationQueueEmptyText
import com.unifiedledger.ui.reconciliationQueueFace
import com.unifiedledger.ui.reconciliationQueueFailureText
import com.unifiedledger.ui.reconciliationQueueFooterState
import com.unifiedledger.ui.reconciliationResponsibilityText
import com.unifiedledger.ui.reconciliationSelectedPair
import com.unifiedledger.ui.reconciliationStatusText
import com.unifiedledger.ui.reconciliationSummaryFailureText
import com.unifiedledger.ui.reconciliationTargetAccountTechnicalRows
import com.unifiedledger.ui.reconciliationTargetAccountText
import com.unifiedledger.ui.reconciliationUncheckedPartitionText
import com.unifiedledger.ui.reconciliationUnresolvedCauseText
import com.unifiedledger.ui.theme.LocalUiTokens

/** §10.6 item 1: the toolbar's left control word (the existing dismissal word for a modal route). */
internal const val HIG_RECONCILIATION_CANCEL_LABEL: String = "取消"

/** §10.6 item 6: the bottom bar's leading plain action — the existing 返回/关闭 semantics. */
internal const val HIG_RECONCILIATION_LATER_LABEL: String = "稍后"

/** The existing confirm action word (`P503ReconciliationScreen`'s 确认核对 button), verbatim. */
internal const val HIG_RECONCILIATION_CONFIRM_LABEL: String = "确认核对"

/** The existing in-flight confirm word, verbatim. */
internal const val HIG_RECONCILIATION_CONFIRMING_LABEL: String = "正在确认…"

/** The existing bind action word and its in-flight form, verbatim. */
internal const val HIG_RECONCILIATION_BIND_LABEL: String = "绑定"
internal const val HIG_RECONCILIATION_BINDING_LABEL: String = "正在绑定…"

/** §10.6 item 1's centre title: 待核对 N 笔 (the spec's own «待核对» + the frozen 笔 count form). */
internal fun higReconciliationPendingTitle(count: Int): String = "待核对 $count 笔"

/**
 * The centre count of §10.6 item 1. It is the whole-account 未核对 total from the read's own per-status
 * totals when the summary landed (never a page length: the queue pages), and the loaded unchecked rows
 * when the summary failed — a count is a count, so summing it over currencies invents nothing (D-120
 * governs amounts, not leg counts).
 */
internal fun higReconciliationPendingCount(state: P503AppState.ReconciliationQueue): Int =
    if (!state.summaryLoadFailed && state.totals.isNotEmpty()) {
        state.totals.filter { total -> total.status != P408ReconciliationStatus.CHECKED }.sumOf { total -> total.rowCount }
    } else {
        state.uncheckedRows.size
    }

/** The queue's toolbar title. */
internal fun higReconciliationQueueTitle(state: P503AppState.ReconciliationQueue): String = higReconciliationPendingTitle(higReconciliationPendingCount(state))

/**
 * The detail's toolbar title. Entry A carries the queue it came from, so the same 「待核对 N 笔」 states
 * the same count; entry B (evidence-focused, no queue) keeps the existing screen title instead of
 * inventing a count.
 */
internal fun higReconciliationDetailTitle(state: P503AppState.ReconciliationDetail): String {
    val queue = (state.returnTo as? ReconciliationBackTarget.Queue)?.state
    if (queue != null) return higReconciliationQueueTitle(queue)
    return if (state.anchorEvidenceId != null && state.anchorPostingId == null) RECONCILIATION_EVIDENCE_ENTRY_TITLE else RECONCILIATION_TITLE
}

/**
 * One currency's summary line with ONLY its two amounts masked (D-S3-3-7: 条数 is a count, not an
 * amount, and stays readable). With `masked = false` the output is byte-identical to the frozen
 * `reconciliationSummaryLine` — asserted in commonTest.
 */
internal fun higReconciliationSummaryLine(
    currency: CurrencyUnit,
    totals: List<P801AccountReconciliationStatusTotal>,
    masked: Boolean,
): String {
    val ofCurrency = totals.filter { total -> total.currency == currency }
    val checked = ofCurrency.filter { total -> total.status == P408ReconciliationStatus.CHECKED }
    val unchecked = ofCurrency.filter { total -> total.status != P408ReconciliationStatus.CHECKED }
    val checkedSum = checked.sumOf { total -> total.totalMinorUnits }
    val uncheckedSum = unchecked.sumOf { total -> total.totalMinorUnits }
    val count = ofCurrency.sumOf { total -> total.rowCount.toLong() }
    val checkedText = higMaskedAmount(formatMinorUnits(checkedSum, currency.precision), masked)
    val uncheckedText = higMaskedAmount(formatMinorUnits(uncheckedSum, currency.precision), masked)
    return "${currency.code} 已核对合计 $checkedText · 未核对合计 $uncheckedText · 条数 $count"
}

/** The summary block, one line per currency, in the read's own order (never re-ranked). */
internal fun higReconciliationSummaryLines(
    totals: List<P801AccountReconciliationStatusTotal>,
    masked: Boolean,
): List<String> {
    val currencies = totals.map { total -> total.currency }.distinct()
    return currencies.map { currency -> higReconciliationSummaryLine(currency, totals, masked) }
}

/** One queue row's headline: the day and the note (else the Chinese business kind) — no amount. */
internal fun higReconciliationQueueRowTitle(
    row: P801AccountReconciliationQueueRow,
    profile: UiPresentationProfile,
): String {
    val date =
        when (profile) {
            UiPresentationProfile.LEGACY -> row.occurredAt.toString().take(10)
            UiPresentationProfile.ANDROID -> occurredPresentationTime(row.occurredAt).localDate().toString()
        }
    val note = row.note ?: cBusinessKindText(row.transactionKind, profile)
    return "$date · $note"
}

/** One queue row's right value: the leg's exact signed amount, masked at the render point. */
internal fun higReconciliationQueueRowAmount(
    row: P801AccountReconciliationQueueRow,
    profile: UiPresentationProfile,
    masked: Boolean,
): String = higMaskedAmount(cAmountText(row.amountMinor, row.currency, profile), masked)

/** One candidate's line with only the amount masked (the date and the distance stay readable). */
internal fun higReconciliationCandidateLine(
    candidate: P408MatchCandidate,
    profile: UiPresentationProfile,
    masked: Boolean,
): String {
    val posting = candidate.posting
    val amount =
        higMaskedAmount(
            cAmountText(posting.amountMinor, CurrencyUnit(posting.currencyCode, posting.currencyPrecision), profile),
            masked,
        )
    val date =
        when (profile) {
            UiPresentationProfile.LEGACY -> posting.occurredAt.rawText.take(10)
            UiPresentationProfile.ANDROID ->
                posting.occurredAt.instant?.let { instant -> occurredPresentationTime(instant).localDate().toString() }
                    ?: posting.occurredAt.rawText.take(10)
        }
    return "$date · $amount · ${reconciliationNaturalDayDistanceText(candidate.basis.naturalDayDistance)}"
}

/**
 * One evidence line (来源时间 + raw amount) with only the amount masked. With `masked = false` it is the
 * frozen `reconciliationEvidenceText` verbatim.
 */
internal fun higReconciliationEvidenceLine(
    evidence: P801ReconciliationCandidateEvidence,
    masked: Boolean,
): String {
    val time = evidence.occurredAt.rawText.ifBlank { "—" }
    val amountMinor = evidence.rawAmountMinor
    val precision = evidence.rawCurrencyPrecision
    val code = evidence.rawCurrencyCode
    val amount =
        if (amountMinor != null && precision != null && code != null) {
            higMaskedAmount(formatMinorUnits(amountMinor, precision) + " " + code, masked)
        } else {
            "—"
        }
    return "来源时间 $time · $amount"
}

/** One bindable evidence line: the evidence line plus the REJECTED code (F1/F2), amount masked. */
internal fun higReconciliationBindableEvidenceLine(
    evidence: P801ReconciliationCandidateEvidence,
    masked: Boolean,
): String {
    val rejection = evidence.projection?.rejectionCode?.let { code -> " · " + reconciliationFailureText(code) } ?: ""
    return higReconciliationEvidenceLine(evidence, masked) + rejection
}

/**
 * One proposal's evidence row line (the candidate block's header) with only the amount masked — the SAME
 * entry point the confirm block and the bindable rows use ([higReconciliationEvidenceLine]).
 *
 * v1 A8: this header used to render the frozen `reconciliationProposalEvidenceText` directly, which
 * formats the raw amount internally, so the same evidence amount was masked in the four-element block
 * and the bind list but plaintext in this header. With `masked = false` the result is the frozen string
 * verbatim (asserted), so no unmasked output changed.
 */
internal fun higReconciliationProposalEvidenceLine(
    proposal: P801CandidateProposal,
    masked: Boolean,
): String = higReconciliationEvidenceLine(proposal.evidence, masked)

/**
 * §10.6 item 4's selected summary: the frozen FOUR elements of `reconciliationConfirmLines` with only
 * the evidence amount masked. With `masked = false` the list equals the frozen one element by element.
 */
internal fun higReconciliationConfirmLines(
    proposal: P801CandidateProposal,
    candidate: P408MatchCandidate,
    profile: UiPresentationProfile,
    masked: Boolean,
): List<String> {
    val responsibility = P408EvidenceResponsibility.forDirectionOrNull(candidate.posting.direction)
    val evidenceLine =
        when (profile) {
            // The LEGACY line is an IDENTIFIER, not an amount: masking it would hide stored identity
            // digits, so it stays verbatim (r1 N-3; the pair is ANDROID in production anyway).
            UiPresentationProfile.LEGACY -> "$RECONCILIATION_ELEMENT_EXTERNAL_EVIDENCE：${proposal.evidence.evidenceId}"
            UiPresentationProfile.ANDROID ->
                "$RECONCILIATION_ELEMENT_EXTERNAL_EVIDENCE：" + higReconciliationEvidenceLine(proposal.evidence, masked)
        }
    return listOf(
        evidenceLine,
        "$RECONCILIATION_ELEMENT_RESPONSIBILITY：" +
            (responsibility?.let { duty -> reconciliationResponsibilityText(duty) } ?: "—（方向不可裁定）"),
        "$RECONCILIATION_ELEMENT_MATCH_BASIS：${reconciliationMatchBasisText(candidate.basis.fields.toList())}",
        reconciliationNaturalDayDistanceText(candidate.basis.naturalDayDistance),
        "$RECONCILIATION_ELEMENT_HUMAN_DECISION：$RECONCILIATION_HUMAN_DECISION_CONFIRM_MATCH",
    )
}

/** One candidate row of the single-choice list (§9.17 单选形态). */
internal data class HigReconciliationChoiceRow(
    val proposalIndex: Int,
    val candidateIndex: Int,
    val text: String,
    val selected: Boolean,
    val enabled: Boolean,
)

/**
 * Every candidate of the loaded proposals as one single-choice row each, in the matcher's frozen order.
 * [selected] is the EXISTING `selectedCandidate` (never a local set), and [enabled] the existing
 * single-flight condition (`!binding && !confirming`), so the HIG list can neither multi-select nor
 * select while a write is in flight (D-S3-3-4).
 */
internal fun higReconciliationCandidateRows(
    state: P503AppState.ReconciliationDetail,
    profile: UiPresentationProfile,
    masked: Boolean,
): List<HigReconciliationChoiceRow> {
    val proposals = (state.proposals as? P801CandidateProposalResult.Success)?.proposals ?: return emptyList()
    val enabled = !state.binding && !state.confirming
    val rows = ArrayList<HigReconciliationChoiceRow>()
    proposals.forEachIndexed { proposalIndex, proposal ->
        proposal.match.candidates.forEachIndexed { candidateIndex, candidate ->
            rows.add(
                HigReconciliationChoiceRow(
                    proposalIndex = proposalIndex,
                    candidateIndex = candidateIndex,
                    text = higReconciliationCandidateLine(candidate, profile, masked),
                    selected = state.selectedCandidate == P503AppState.ReconciliationSelection(proposalIndex, candidateIndex),
                    enabled = enabled,
                ),
            )
        }
    }
    return rows
}

/**
 * §10.6's reconciliation queue in the HIG material: the three-segment toolbar (取消 / 待核对 N 笔 /
 * nothing on the right), the existing account line as the subtitle, the existing per-currency totals,
 * the 未核对 rows and the collapsed 已核对 partition.
 *
 * No 全选 is painted: there is no multi-selection to select (§10.6's batch semantics belong to the
 * import surface — the domain confirms one link at a time, D-S3-3-4). The rows open the detail through
 * the host's existing callback; the queue itself has zero write entries.
 */
@Composable
internal fun HigReconciliationQueueScreen(
    state: P503AppState.ReconciliationQueue,
    onClose: () -> Unit,
    onLoadMore: () -> Unit,
    onRetryLoadMore: () -> Unit,
    onToggleCheckedPartition: () -> Unit,
    onOpenLeg: ((P801AccountReconciliationQueueRow) -> Unit)? = null,
    registerListScroll: ((androidx.compose.foundation.ScrollState) -> Unit)? = null,
    restoreScrollTo: ListScrollPosition? = null,
    onScrollRestored: () -> Unit = {},
) {
    val tokens = LocalUiTokens.current
    val masked = LocalAmountMask.current
    val profile = LocalUiPresentationProfile.current
    val listScrollState = rememberScrollState()
    LaunchedEffect(registerListScroll) { registerListScroll?.invoke(listScrollState) }
    val pendingRestore = restoreScrollTo
    LaunchedEffect(pendingRestore) {
        if (pendingRestore != null) {
            runCatching { listScrollState.scrollTo(pendingRestore.firstVisibleItemScrollOffset) }
            onScrollRestored()
        }
    }
    Column(Modifier.fillMaxSize()) {
        HigTopBar(
            title = higReconciliationQueueTitle(state),
            inline = true,
            onBack = onClose,
            backLabel = HIG_RECONCILIATION_CANCEL_LABEL,
        )
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(listScrollState)
                    .padding(horizontal = tokens.spacing.s16),
        ) {
            Text(
                text = state.accountLine,
                style = tokens.type.footnote,
                color = tokens.label2,
                modifier = Modifier.padding(vertical = tokens.spacing.s8),
            )
            if (state.summaryLoadFailed) {
                // r1 P2-6: the failure lands off the UI thread, so it is announced when it arrives — the
                // same ASSERTIVE live region the P8 queue states on this line.
                Text(
                    text = reconciliationSummaryFailureText(),
                    style = tokens.type.footnote,
                    color = tokens.negativeInk,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                )
            } else {
                higReconciliationSummaryLines(state.totals, masked).forEach { line ->
                    Text(text = line, style = tokens.type.footnote, color = tokens.label2)
                }
            }
            Spacer(Modifier.height(tokens.spacing.s16))
            when (reconciliationQueueFace(state)) {
                ReconciliationQueueFace.UNAVAILABLE -> {
                    Text(
                        text = reconciliationQueueFailureText(),
                        style = tokens.type.body,
                        color = tokens.negativeInk,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                    )
                    Spacer(Modifier.height(tokens.spacing.s8))
                    // r1 P2-6: the existing retry word of this surface (P8「重试」), not the flow footer's
                    // longer sentence.
                    HigButton(
                        text = HIG_RECONCILIATION_RETRY_TEXT,
                        onClick = onRetryLoadMore,
                        variant = HigButtonVariant.Gray,
                        size = HigButtonSize.Medium,
                    )
                }
                ReconciliationQueueFace.EMPTY ->
                    Text(text = reconciliationQueueEmptyText(), style = tokens.type.body, color = tokens.label)
                ReconciliationQueueFace.LIST -> {
                    HigDayHeader(leftText = reconciliationUncheckedPartitionText(state.uncheckedRows.size))
                    HigGroupedList {
                        state.uncheckedRows.forEachIndexed { index, row ->
                            HigRow(
                                title = higReconciliationQueueRowTitle(row, profile),
                                subtitle = reconciliationStatusText(row.status),
                                value = higReconciliationQueueRowAmount(row, profile, masked),
                                showDivider = index < state.uncheckedRows.lastIndex,
                                onClick = onOpenLeg?.let { open -> { open(row) } },
                            )
                        }
                    }
                    Spacer(Modifier.height(tokens.spacing.s16))
                    HigGroupedList {
                        HigRow(
                            title = reconciliationCheckedPartitionText(state.checkedRows.size, state.checkedExpanded),
                            showDivider = state.checkedExpanded && state.checkedRows.isNotEmpty(),
                            onClick = onToggleCheckedPartition,
                        )
                        if (state.checkedExpanded) {
                            state.checkedRows.forEachIndexed { index, row ->
                                HigRow(
                                    title = higReconciliationQueueRowTitle(row, profile),
                                    subtitle = reconciliationStatusText(row.status),
                                    value = higReconciliationQueueRowAmount(row, profile, masked),
                                    showDivider = index < state.checkedRows.lastIndex,
                                    onClick = onOpenLeg?.let { open -> { open(row) } },
                                )
                            }
                        }
                    }
                    HigQueueFooter(
                        footer = reconciliationQueueFooterState(state),
                        onLoadMore = onLoadMore,
                        onRetryLoadMore = onRetryLoadMore,
                    )
                }
            }
            Spacer(Modifier.height(tokens.spacing.s24))
        }
    }
}

/** The queue's footer: the existing loading / scroll-end / retry states, in the HIG words. */
@Composable
private fun HigQueueFooter(
    footer: FlowFooterState,
    onLoadMore: () -> Unit,
    onRetryLoadMore: () -> Unit,
) {
    val tokens = LocalUiTokens.current
    when (footer) {
        // r1 P2-6: the frozen P8 footer words, verbatim — 已到末页 is stated instead of painting nothing,
        // and the next page is a BUTTON (加载更多) like the P8 flow footer, never an automatic read that
        // would walk the whole account without the user asking.
        FlowFooterState.END,
        FlowFooterState.LOADING,
        -> higQueueFooterText(footer)?.let { text -> Text(text = text, style = tokens.type.footnote, color = tokens.label2) }
        FlowFooterState.FETCH_MORE ->
            HigButton(
                text = HIG_QUEUE_LOAD_MORE_TEXT,
                onClick = onLoadMore,
                variant = HigButtonVariant.Gray,
                size = HigButtonSize.Medium,
            )
        FlowFooterState.RETRY ->
            HigButton(
                text = HIG_RECONCILIATION_RETRY_TEXT,
                onClick = onRetryLoadMore,
                variant = HigButtonVariant.Gray,
                size = HigButtonSize.Medium,
            )
    }
}

/** The existing last-page word of the flow footer (`P8FlowFooter` 的「已到末页」). */
internal const val HIG_QUEUE_END_TEXT: String = "已到末页"

/** The existing next-page word of the flow footer (`P8FlowFooter` 的「加载更多」). */
internal const val HIG_QUEUE_LOAD_MORE_TEXT: String = "加载更多"

/** The existing retry word of this surface (`P8` 队列失败态的「重试」). */
internal const val HIG_RECONCILIATION_RETRY_TEXT: String = "重试"

/**
 * The queue footer's TEXT states (the P8 footer's own words). `FETCH_MORE` and `RETRY` render as
 * buttons, so they have no text form here; pure, so the copy pair is asserted without a composition.
 */
internal fun higQueueFooterText(footer: FlowFooterState): String? =
    when (footer) {
        FlowFooterState.END -> HIG_QUEUE_END_TEXT
        FlowFooterState.LOADING -> HIG_FLOW_LOADING_TEXT
        FlowFooterState.FETCH_MORE, FlowFooterState.RETRY -> null
    }

/**
 * §10.6's reconciliation detail in the HIG material, with the EXISTING single-choice semantics: the
 * toolbar (取消 / 待核对 N 笔 / nothing on the right), the read-only audit read-back, the bind step, the
 * candidate rows as §9.17 single-choice rows over the existing `selectedCandidate`, the four-element
 * selected summary and the bottom action bar (稍后 = the existing close, 确认核对 = the existing confirm
 * with its exact enabled condition).
 *
 * Deliberately ABSENT, registered as a spec deviation: the multi-select rows, the 「已选 N 笔」 summary
 * and the 「相近」 banner of §10.6 item 3–5. The reconciliation domain has no batch confirm (one
 * evidence + one candidate per link, `docs/ACCOUNTING_RULES.md:233`) and no similarity projection; the
 * batch face §10.6 describes is the import review surface (S4).
 */
@Composable
internal fun HigReconciliationDetailScreen(
    state: P503AppState.ReconciliationDetail,
    onClose: () -> Unit,
    onSelectCandidate: (proposalIndex: Int, candidateIndex: Int) -> Unit,
    onSelectBindTarget: (AccountId) -> Unit,
    onSelectBindEvidence: (String) -> Unit,
    onBind: () -> Unit,
    onConfirm: () -> Unit,
) {
    val tokens = LocalUiTokens.current
    val masked = LocalAmountMask.current
    val profile = LocalUiPresentationProfile.current
    Column(Modifier.fillMaxSize()) {
        HigTopBar(
            title = higReconciliationDetailTitle(state),
            inline = true,
            onBack = onClose,
            backLabel = HIG_RECONCILIATION_CANCEL_LABEL,
        )
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = tokens.spacing.s16),
        ) {
            state.notice?.let { notice ->
                // The notice is the write's typed outcome: the same ASSERTIVE live region the P8 detail
                // states on this line (r1 P2-6 parity).
                Text(
                    text = reconciliationNoticeText(notice),
                    style = tokens.type.footnote,
                    color = tokens.negativeInk,
                    modifier =
                        Modifier
                            .padding(vertical = tokens.spacing.s8)
                            .semantics { liveRegion = LiveRegionMode.Assertive },
                )
            }
            state.audit?.let { audit -> HigReconciliationAuditSection(audit = audit, profile = profile) }
            if (reconciliationBindStepVisible(state)) {
                HigReconciliationBindSection(
                    state = state,
                    profile = profile,
                    masked = masked,
                    onSelectBindTarget = onSelectBindTarget,
                    onSelectBindEvidence = onSelectBindEvidence,
                    onBind = onBind,
                )
            }
            Spacer(Modifier.height(tokens.spacing.s16))
            HigDayHeader(leftText = RECONCILIATION_CANDIDATES_HEADER)
            when (val proposals = state.proposals) {
                null -> Text(text = reconciliationNoCandidateEvidenceText(), style = tokens.type.footnote, color = tokens.label2)
                is P801CandidateProposalResult.Failed ->
                    Text(
                        text = reconciliationProposalFailureText(proposals.reason, state.anchorEvidence?.projection),
                        style = tokens.type.footnote,
                        color = tokens.negativeInk,
                    )
                is P801CandidateProposalResult.Success ->
                    if (proposals.proposals.isEmpty()) {
                        Text(text = reconciliationNoCandidateEvidenceText(), style = tokens.type.footnote, color = tokens.label2)
                    } else {
                        HigReconciliationProposals(
                            proposals = proposals.proposals,
                            state = state,
                            profile = profile,
                            masked = masked,
                            onSelectCandidate = onSelectCandidate,
                        )
                    }
            }
            val pair = reconciliationSelectedPair(state)
            if (pair != null) {
                Spacer(Modifier.height(tokens.spacing.s16))
                HigReconciliationSelectedSummary(
                    proposal = pair.first,
                    candidate = pair.second,
                    profile = profile,
                    masked = masked,
                )
            }
            Spacer(Modifier.height(tokens.spacing.s24))
        }
        HigActionBar(
            leading =
                HigActionBarAction(
                    label = HIG_RECONCILIATION_LATER_LABEL,
                    variant = HigButtonVariant.Plain,
                    onClick = onClose,
                ),
            trailing =
                HigActionBarAction(
                    label = if (state.confirming) HIG_RECONCILIATION_CONFIRMING_LABEL else HIG_RECONCILIATION_CONFIRM_LABEL,
                    variant = HigButtonVariant.Filled,
                    // The EXISTING enabled condition, unchanged (spec §2.5: one candidate + not busy).
                    enabled = reconciliationConfirmEnabled(state),
                    onClick = onConfirm,
                ),
        )
    }
}

/** §10.6 item 4's selected summary: the four frozen elements of the chosen pair. */
@Composable
private fun HigReconciliationSelectedSummary(
    proposal: P801CandidateProposal,
    candidate: P408MatchCandidate,
    profile: UiPresentationProfile,
    masked: Boolean,
) {
    val tokens = LocalUiTokens.current
    val lines = higReconciliationConfirmLines(proposal, candidate, profile, masked)
    Column(Modifier.fillMaxWidth()) {
        lines.forEachIndexed { index, line ->
            Text(
                text = line,
                style = tokens.type.footnote,
                color = if (index == lines.lastIndex) tokens.label2 else tokens.label,
                fontWeight = if (index == 0) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
        HigTechnicalInfo(
            rows = reconciliationConfirmTechnicalRows(proposal.evidence.evidenceId),
            toggleKey = proposal.evidence.evidenceId,
        )
    }
}

/** The candidate blocks: one evidence/disposition header per proposal, then its single-choice rows. */
@Composable
private fun HigReconciliationProposals(
    proposals: List<P801CandidateProposal>,
    state: P503AppState.ReconciliationDetail,
    profile: UiPresentationProfile,
    masked: Boolean,
    onSelectCandidate: (proposalIndex: Int, candidateIndex: Int) -> Unit,
) {
    val tokens = LocalUiTokens.current
    val choiceRows = higReconciliationCandidateRows(state, profile, masked)
    proposals.forEachIndexed { proposalIndex, proposal ->
        // v1 A8: the evidence header goes through the SAME mask entry point as the four-element block
        // and the bindable rows — one evidence amount must never be masked in one place and plaintext in
        // another on this screen.
        Text(
            text = higReconciliationProposalEvidenceLine(proposal, masked),
            style = tokens.type.footnote,
            color = tokens.label2,
            modifier = Modifier.padding(top = tokens.spacing.s12),
        )
        Text(
            text = reconciliationDispositionText(proposal.match.disposition, proposal.match.reason),
            style = tokens.type.body,
            color = tokens.label,
        )
        if (proposal.match.disposition == P408MatchDisposition.UNRESOLVED) {
            Text(
                text = reconciliationUnresolvedCauseText(proposal.match.reason),
                style = tokens.type.footnote,
                color = tokens.label2,
            )
        }
        proposal.match.candidates.forEachIndexed { candidateIndex, candidate ->
            val row =
                choiceRows.firstOrNull { choice ->
                    choice.proposalIndex == proposalIndex && choice.candidateIndex == candidateIndex
                }
            if (row != null) {
                HigCheckRow(
                    text = row.text,
                    selected = row.selected,
                    enabled = row.enabled,
                    onSelect = { onSelectCandidate(proposalIndex, candidateIndex) },
                    modifier = Modifier.padding(top = tokens.spacing.s8),
                )
            }
            // F11: a sibling leg's candidate is judged neutrally — a block reason is only rendered for
            // the leg the audit actually read (the P8 condition, verbatim).
            reconciliationCandidateBlockReason(
                candidate,
                (state.audit as? P801ReconciledLegAuditResult.Success)?.audit,
                state.anchorPostingId,
            )?.let { reason ->
                Text(text = reason, style = tokens.type.footnote, color = tokens.negativeInk)
            }
            reconciliationCandidateEligibilityText(candidate.posting.eligibleRealAccount)?.let { eligibility ->
                Text(text = eligibility, style = tokens.type.footnote, color = tokens.label2)
            }
        }
    }
}

/** The read-only audit read-back (§2.6), rendered with the frozen lines and the existing technical area. */
@Composable
private fun HigReconciliationAuditSection(
    audit: P801ReconciledLegAuditResult,
    profile: UiPresentationProfile,
) {
    val tokens = LocalUiTokens.current
    Column(Modifier.fillMaxWidth().padding(top = tokens.spacing.s16)) {
        HigDayHeader(leftText = RECONCILIATION_AUDIT_HEADER)
        when (audit) {
            is P801ReconciledLegAuditResult.Failed ->
                Text(text = reconciliationAuditFailureText(), style = tokens.type.footnote, color = tokens.negativeInk)
            P801ReconciledLegAuditResult.NotFound ->
                Text(text = reconciliationAuditNotFoundText(), style = tokens.type.footnote, color = tokens.label2)
            is P801ReconciledLegAuditResult.Success -> HigReconciliationAuditBody(audit.audit, profile)
        }
    }
}

@Composable
private fun HigReconciliationAuditBody(
    audit: P801ReconciledLegAudit,
    profile: UiPresentationProfile,
) {
    val tokens = LocalUiTokens.current
    Text(text = reconciliationAuditHeadlineText(audit, profile), style = tokens.type.body, color = tokens.label)
    if (audit.evidence.isEmpty()) {
        Text(text = reconciliationAuditNoLinkText(), style = tokens.type.footnote, color = tokens.label2)
    }
    audit.evidence.forEach { link ->
        Text(text = reconciliationAuditSourceText(link), style = tokens.type.footnote, color = tokens.label2)
        reconciliationAuditDecisionLines(link, profile).forEach { line ->
            Text(text = line, style = tokens.type.footnote, color = tokens.label2)
        }
        link.history.forEach { entry ->
            Text(text = reconciliationAuditLinkHistoryText(entry, profile), style = tokens.type.footnote, color = tokens.label3)
        }
    }
    val reconciliation = audit.reconciliation
    if (reconciliation != null) {
        HigDayHeader(leftText = RECONCILIATION_HISTORY_HEADER)
        if (reconciliation.history.isEmpty()) {
            Text(text = reconciliationAuditEmptyHistoryText(), style = tokens.type.footnote, color = tokens.label2)
        }
        reconciliation.history.forEach { entry ->
            Text(text = reconciliationAuditStatusHistoryText(entry, profile), style = tokens.type.footnote, color = tokens.label3)
        }
    }
    HigTechnicalInfo(rows = reconciliationAuditTechnicalRows(audit), toggleKey = audit.postingId)
}

/** The bind step (§2.4): the target decision, the evidence pick, the warning, then the action. */
@Composable
private fun HigReconciliationBindSection(
    state: P503AppState.ReconciliationDetail,
    profile: UiPresentationProfile,
    masked: Boolean,
    onSelectBindTarget: (AccountId) -> Unit,
    onSelectBindEvidence: (String) -> Unit,
    onBind: () -> Unit,
) {
    val tokens = LocalUiTokens.current
    val enabled = !state.binding && !state.confirming
    Column(Modifier.fillMaxWidth().padding(top = tokens.spacing.s16)) {
        HigDayHeader(leftText = HIG_RECONCILIATION_BIND_HEADER)
        if (state.anchorPostingId != null) {
            val targetLine = (state.returnTo as? ReconciliationBackTarget.Queue)?.state?.accountLine
            val selectedChoiceName = state.bindAccounts.firstOrNull { choice -> choice.accountId == state.accountId }?.name
            Text(
                text =
                    HIG_RECONCILIATION_BIND_TARGET_LABEL +
                        reconciliationTargetAccountText(
                            targetLine = targetLine,
                            selectedChoiceName = selectedChoiceName,
                            accountIdValue = state.accountId?.value,
                            profile = profile,
                        ),
                style = tokens.type.footnote,
                color = tokens.label,
            )
            // r1 P2-2 (D-369 C 「身份不丢」): the target account's raw id stays viewable behind 技术信息 on
            // ANDROID, exactly as the P8 bind step keeps it — a display name that cannot be resolved must
            // never be the only identity left on the surface.
            if (profile == UiPresentationProfile.ANDROID) {
                state.accountId?.let { accountId ->
                    val targetTechnicalRows = reconciliationTargetAccountTechnicalRows(accountId.value)
                    HigTechnicalInfo(rows = targetTechnicalRows, toggleKey = accountId)
                }
            }
            when (val bindable = state.bindableEvidence) {
                null ->
                    Text(
                        text = reconciliationBindableEvidenceFailureText(),
                        style = tokens.type.footnote,
                        color = tokens.negativeInk,
                    )
                is P801BindableEvidenceResult.Failed ->
                    Text(
                        text = reconciliationProposalFailureText(bindable.reason),
                        style = tokens.type.footnote,
                        color = tokens.negativeInk,
                    )
                is P801BindableEvidenceResult.Success ->
                    if (bindable.rows.isEmpty()) {
                        Text(text = reconciliationNoBindableEvidenceText(), style = tokens.type.footnote, color = tokens.label2)
                    } else {
                        bindable.rows.forEach { evidence ->
                            HigCheckRow(
                                text = higReconciliationBindableEvidenceLine(evidence, masked),
                                selected = state.bindEvidenceId == evidence.evidenceId,
                                enabled = enabled,
                                onSelect = { onSelectBindEvidence(evidence.evidenceId) },
                                modifier = Modifier.padding(top = tokens.spacing.s8),
                            )
                        }
                    }
            }
        } else {
            state.bindAccounts.forEach { choice ->
                HigCheckRow(
                    text = choice.name,
                    selected = state.bindTarget == choice.accountId,
                    enabled = enabled,
                    onSelect = { onSelectBindTarget(choice.accountId) },
                    modifier = Modifier.padding(top = tokens.spacing.s8),
                )
            }
        }
        Spacer(Modifier.height(tokens.spacing.s8))
        Text(text = RECONCILIATION_BIND_IRREVERSIBLE_WARNING, style = tokens.type.footnote, color = tokens.warningInk)
        Spacer(Modifier.height(tokens.spacing.s8))
        HigButton(
            text = if (state.binding) HIG_RECONCILIATION_BINDING_LABEL else HIG_RECONCILIATION_BIND_LABEL,
            onClick = onBind,
            enabled = reconciliationBindEnabled(state),
            variant = HigButtonVariant.Tinted,
            size = HigButtonSize.Medium,
        )
    }
}

/** The existing bind-step heading word (`P503ReconciliationScreen`'s 绑定到账户 / 目标账户：). */
internal const val HIG_RECONCILIATION_BIND_HEADER: String = "绑定到账户"
internal const val HIG_RECONCILIATION_BIND_TARGET_LABEL: String = "目标账户："

/**
 * The collapsed technical area of one record (§9.21 折叠): the existing 技术信息 header, the existing
 * toggle words and the stored values verbatim, in the HIG `footnote` role. Collapsed by default. The
 * header row is a [HigRow], so TalkBack announces the row's own `higRowContentDescription(title, …)`
 * sentence (the header word plus the current glyph) — NOT `TechnicalInfoDisclosure.spokenText`; the
 * expanded lines carry their label and value as visible text (r1 N-6 corrects the earlier claim).
 */
@Composable
private fun HigTechnicalInfo(
    rows: List<TechnicalInfoRow>,
    toggleKey: Any,
) {
    if (rows.isEmpty()) return
    val tokens = LocalUiTokens.current
    var expanded by remember(toggleKey) { mutableStateOf(false) }
    val disclosure = cTechnicalInfoDisclosure(rows, expanded)
    Column(Modifier.fillMaxWidth().padding(top = tokens.spacing.s8)) {
        HigRow(
            title = disclosure.header,
            value = if (expanded) HIG_TECHNICAL_COLLAPSE_GLYPH else HIG_TECHNICAL_EXPAND_GLYPH,
            showDivider = false,
            onClick = { expanded = !expanded },
        )
        disclosure.visibleRows.forEach { row ->
            Text(
                text = if (row.value.isBlank()) row.label else "${row.label}：${row.value}",
                style = tokens.type.footnote,
                color = tokens.label3,
            )
        }
    }
}

/** §9.21's two collapse glyphs (the P8 technical toggle's own arrows). */
private const val HIG_TECHNICAL_EXPAND_GLYPH = "▸"
private const val HIG_TECHNICAL_COLLAPSE_GLYPH = "▾"
