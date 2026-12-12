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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import com.unifiedledger.ui.UiPresentationProfile
import com.unifiedledger.ui.cAmountText
import com.unifiedledger.ui.cBusinessKindText
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.miuix.MIUIX_PAGE_TOP_INSET
import com.unifiedledger.ui.miuix.MIUIX_SECTION_INSET
import com.unifiedledger.ui.miuix.MIUIX_SHELL_BOTTOM_INSET
import com.unifiedledger.ui.miuix.MiuixBackLink
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixGroupHeader
import com.unifiedledger.ui.miuix.MiuixRowDivider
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
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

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

/** The summary block's group header: the existing word the failure copy already uses (「合计读取失败」). */
internal const val HIG_RECONCILIATION_SUMMARY_HEADER: String = "合计"

/** 推入页的动作行左右边距与按钮间距，沿用旧底栏的 16 / 10。 */
private val HIG_RECONCILIATION_ACTION_SIDE_PADDING = 16.dp
private val HIG_RECONCILIATION_ACTION_GAP = 10.dp

/**
 * §10.6's reconciliation queue, moved onto the component-library pushed-page pattern (D-375).
 *
 * The page has no toolbar: the back affordance is the content's own [MiuixBackLink] (取消) and the
 * title is [HigLargeTitle] carrying the same 待核对 N 笔 count. The account subtitle, the per-currency
 * 合计 block, the 未核对 rows and the collapsed 已核对 partition are now `group header + card + row`.
 * Nothing about the reads, the row-open callbacks or the pagination footer changed: the queue itself
 * still has zero write entries, and the scroll slot and its one-shot restore address the same state.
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
    val summaryLines = if (state.summaryLoadFailed) emptyList() else higReconciliationSummaryLines(state.totals, masked)
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                .verticalScroll(listScrollState)
                .padding(top = MIUIX_PAGE_TOP_INSET, bottom = MIUIX_SHELL_BOTTOM_INSET),
    ) {
        MiuixBackLink(label = HIG_RECONCILIATION_CANCEL_LABEL, onClick = onClose)
        HigLargeTitle(title = higReconciliationQueueTitle(state))
        MiuixCardGroup {
            MiuixCardText(text = state.accountLine, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
        if (state.summaryLoadFailed || summaryLines.isNotEmpty()) {
            MiuixGroupHeader(HIG_RECONCILIATION_SUMMARY_HEADER)
            MiuixCardGroup {
                if (state.summaryLoadFailed) {
                    // r1 P2-6: the failure lands off the UI thread, so it is announced when it arrives.
                    MiuixCardText(
                        text = reconciliationSummaryFailureText(),
                        color = MiuixTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                    )
                } else {
                    summaryLines.forEachIndexed { index, line ->
                        if (index > 0) MiuixRowDivider()
                        MiuixCardText(text = line, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    }
                }
            }
        }
        when (reconciliationQueueFace(state)) {
            ReconciliationQueueFace.UNAVAILABLE -> {
                Text(
                    text = reconciliationQueueFailureText(),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.error,
                    modifier =
                        Modifier
                            .padding(horizontal = MIUIX_SECTION_INSET, vertical = 12.dp)
                            .semantics { liveRegion = LiveRegionMode.Assertive },
                )
                // r1 P2-6: the existing retry word of this surface (P8「重试」), not the flow footer's
                // longer sentence.
                TextButton(
                    text = HIG_RECONCILIATION_RETRY_TEXT,
                    onClick = onRetryLoadMore,
                    modifier = Modifier.padding(horizontal = MIUIX_SECTION_INSET),
                )
            }
            ReconciliationQueueFace.EMPTY ->
                Text(
                    text = reconciliationQueueEmptyText(),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = MIUIX_SECTION_INSET, vertical = 12.dp),
                )
            ReconciliationQueueFace.LIST -> {
                MiuixGroupHeader(reconciliationUncheckedPartitionText(state.uncheckedRows.size))
                MiuixCardGroup {
                    state.uncheckedRows.forEachIndexed { index, row ->
                        if (index > 0) MiuixRowDivider()
                        HigReconciliationQueueRow(row = row, profile = profile, masked = masked, onOpen = onOpenLeg)
                    }
                }
                Spacer(Modifier.height(16.dp))
                MiuixCardGroup {
                    BasicComponent(
                        title = reconciliationCheckedPartitionText(state.checkedRows.size, state.checkedExpanded),
                        titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                        onClick = onToggleCheckedPartition,
                        endActions = {
                            Text(
                                text = if (state.checkedExpanded) "▾" else "▸",
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        },
                    )
                    if (state.checkedExpanded) {
                        state.checkedRows.forEach { row ->
                            MiuixRowDivider()
                            HigReconciliationQueueRow(row = row, profile = profile, masked = masked, onOpen = onOpenLeg)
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
        Spacer(Modifier.height(24.dp))
    }
}

/** One queue row: the day/note title, the status line and the masked amount, inside a card. */
@Composable
private fun HigReconciliationQueueRow(
    row: P801AccountReconciliationQueueRow,
    profile: UiPresentationProfile,
    masked: Boolean,
    onOpen: ((P801AccountReconciliationQueueRow) -> Unit)?,
) {
    BasicComponent(
        title = higReconciliationQueueRowTitle(row, profile),
        summary = reconciliationStatusText(row.status),
        titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
        summaryColor = BasicComponentDefaults.summaryColor(color = MiuixTheme.colorScheme.onSurfaceVariantSummary),
        onClick = onOpen?.let { open -> { open(row) } },
        endActions = {
            Text(
                text = higReconciliationQueueRowAmount(row, profile, masked),
                style = MiuixTheme.textStyles.headline1,
                color = MiuixTheme.colorScheme.onBackground,
                maxLines = 1,
            )
        },
    )
}

/** The queue's footer: the existing loading / scroll-end / retry states, in the library's buttons. */
@Composable
private fun HigQueueFooter(
    footer: FlowFooterState,
    onLoadMore: () -> Unit,
    onRetryLoadMore: () -> Unit,
) {
    when (footer) {
        // r1 P2-6: the frozen P8 footer words, verbatim — 已到末页 is stated instead of painting nothing,
        // and the next page is a BUTTON (加载更多) like the P8 flow footer, never an automatic read.
        FlowFooterState.END,
        FlowFooterState.LOADING,
        ->
            higQueueFooterText(footer)?.let { text ->
                Text(
                    text = text,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = MIUIX_SECTION_INSET, vertical = 12.dp),
                )
            }
        FlowFooterState.FETCH_MORE ->
            TextButton(
                text = HIG_QUEUE_LOAD_MORE_TEXT,
                onClick = onLoadMore,
                modifier = Modifier.padding(horizontal = HIG_RECONCILIATION_ACTION_SIDE_PADDING),
            )
        FlowFooterState.RETRY ->
            TextButton(
                text = HIG_RECONCILIATION_RETRY_TEXT,
                onClick = onRetryLoadMore,
                modifier = Modifier.padding(horizontal = HIG_RECONCILIATION_ACTION_SIDE_PADDING),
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
 * §10.6's reconciliation detail, moved onto the pushed-page pattern (D-375): the same existing
 * single-choice semantics, the read-only audit read-back, the bind step and the four-element selected
 * summary, now drawn as `group header + card + row`; 稍后 / 确认核对 are the library's own buttons under
 * the cards. The confirm button keeps its exact text pair and its EXISTING enabled condition
 * (`reconciliationConfirmEnabled`: one candidate and not busy), so a confirming write stays disabled
 * with 正在确认….
 *
 * Deliberately ABSENT, registered as a spec deviation: the multi-select rows, the 「已选 N 笔」 summary
 * and the 「相近」 banner of §10.6 item 3–5. The reconciliation domain has no batch confirm and no
 * similarity projection.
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
    val masked = LocalAmountMask.current
    val profile = LocalUiPresentationProfile.current
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState())
                .padding(top = MIUIX_PAGE_TOP_INSET, bottom = MIUIX_SHELL_BOTTOM_INSET),
    ) {
        MiuixBackLink(label = HIG_RECONCILIATION_CANCEL_LABEL, onClick = onClose)
        HigLargeTitle(title = higReconciliationDetailTitle(state))
        state.notice?.let { notice ->
            // The notice is the write's typed outcome: the same ASSERTIVE live region the P8 detail
            // states on this line (r1 P2-6 parity).
            Text(
                text = reconciliationNoticeText(notice),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.error,
                modifier =
                    Modifier
                        .padding(horizontal = MIUIX_SECTION_INSET, vertical = 8.dp)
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
        MiuixGroupHeader(RECONCILIATION_CANDIDATES_HEADER)
        when (val proposals = state.proposals) {
            null ->
                Text(
                    text = reconciliationNoCandidateEvidenceText(),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = MIUIX_SECTION_INSET, vertical = 12.dp),
                )
            is P801CandidateProposalResult.Failed ->
                Text(
                    text = reconciliationProposalFailureText(proposals.reason, state.anchorEvidence?.projection),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = MIUIX_SECTION_INSET, vertical = 12.dp),
                )
            is P801CandidateProposalResult.Success ->
                if (proposals.proposals.isEmpty()) {
                    Text(
                        text = reconciliationNoCandidateEvidenceText(),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = MIUIX_SECTION_INSET, vertical = 12.dp),
                    )
                } else {
                    MiuixCardGroup {
                        HigReconciliationProposals(
                            proposals = proposals.proposals,
                            state = state,
                            profile = profile,
                            masked = masked,
                            onSelectCandidate = onSelectCandidate,
                        )
                    }
                }
        }
        val pair = reconciliationSelectedPair(state)
        if (pair != null) {
            Spacer(Modifier.height(16.dp))
            HigReconciliationSelectedSummary(
                proposal = pair.first,
                candidate = pair.second,
                profile = profile,
                masked = masked,
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = HIG_RECONCILIATION_ACTION_SIDE_PADDING),
            horizontalArrangement = Arrangement.spacedBy(HIG_RECONCILIATION_ACTION_GAP),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(text = HIG_RECONCILIATION_LATER_LABEL, onClick = onClose)
            Button(
                onClick = onConfirm,
                // The EXISTING enabled condition, unchanged (spec §2.5: one candidate + not busy).
                enabled = reconciliationConfirmEnabled(state),
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColorsPrimary(),
            ) {
                Text(
                    if (state.confirming) {
                        HIG_RECONCILIATION_CONFIRMING_LABEL
                    } else {
                        HIG_RECONCILIATION_CONFIRM_LABEL
                    },
                )
            }
        }
        Spacer(Modifier.height(24.dp))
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
    val lines = higReconciliationConfirmLines(proposal, candidate, profile, masked)
    MiuixCardGroup {
        lines.forEachIndexed { index, line ->
            Text(
                text = line,
                style = MiuixTheme.textStyles.body2,
                color = if (index == lines.lastIndex) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onBackground,
                fontWeight = if (index == 0) FontWeight.SemiBold else null,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        val technicalRows = reconciliationConfirmTechnicalRows(proposal.evidence.evidenceId)
        if (technicalRows.isNotEmpty()) {
            MiuixRowDivider()
            MiuixTechnicalDisclosure(rows = technicalRows, toggleKey = proposal.evidence.evidenceId)
        }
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
    val choiceRows = higReconciliationCandidateRows(state, profile, masked)
    proposals.forEachIndexed { proposalIndex, proposal ->
        if (proposalIndex > 0) MiuixRowDivider()
        // v1 A8: the evidence header goes through the SAME mask entry point as the four-element block
        // and the bindable rows — one evidence amount is never masked in one place and plaintext in another.
        MiuixCardText(
            text = higReconciliationProposalEvidenceLine(proposal, masked),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        MiuixCardText(
            text = reconciliationDispositionText(proposal.match.disposition, proposal.match.reason),
            color = MiuixTheme.colorScheme.onBackground,
        )
        if (proposal.match.disposition == P408MatchDisposition.UNRESOLVED) {
            MiuixCardText(
                text = reconciliationUnresolvedCauseText(proposal.match.reason),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        proposal.match.candidates.forEachIndexed { candidateIndex, candidate ->
            val row =
                choiceRows.firstOrNull { choice ->
                    choice.proposalIndex == proposalIndex && choice.candidateIndex == candidateIndex
                }
            if (row != null) {
                MiuixRowDivider()
                BasicComponent(
                    title = row.text,
                    titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                    enabled = row.enabled,
                    onClick = { onSelectCandidate(proposalIndex, candidateIndex) },
                    endActions = {
                        RadioButton(selected = row.selected, onClick = null)
                    },
                )
            }
            // F11: a sibling leg's candidate is judged neutrally — a block reason is only rendered for
            // the leg the audit actually read (the P8 condition, verbatim).
            reconciliationCandidateBlockReason(
                candidate,
                (state.audit as? P801ReconciledLegAuditResult.Success)?.audit,
                state.anchorPostingId,
            )?.let { reason ->
                MiuixCardText(text = reason, color = MiuixTheme.colorScheme.error)
            }
            reconciliationCandidateEligibilityText(candidate.posting.eligibleRealAccount)?.let { eligibility ->
                MiuixCardText(text = eligibility, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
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
    MiuixGroupHeader(RECONCILIATION_AUDIT_HEADER)
    MiuixCardGroup {
        when (audit) {
            is P801ReconciledLegAuditResult.Failed ->
                MiuixCardText(text = reconciliationAuditFailureText(), color = MiuixTheme.colorScheme.error)
            P801ReconciledLegAuditResult.NotFound ->
                MiuixCardText(text = reconciliationAuditNotFoundText(), color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            is P801ReconciledLegAuditResult.Success -> HigReconciliationAuditBody(audit.audit, profile)
        }
    }
    val history = (audit as? P801ReconciledLegAuditResult.Success)?.audit?.reconciliation
    if (history != null) {
        MiuixGroupHeader(RECONCILIATION_HISTORY_HEADER)
        MiuixCardGroup {
            if (history.history.isEmpty()) {
                MiuixCardText(
                    text = reconciliationAuditEmptyHistoryText(),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            } else {
                history.history.forEachIndexed { index, entry ->
                    if (index > 0) MiuixRowDivider()
                    MiuixCardText(
                        text = reconciliationAuditStatusHistoryText(entry, profile),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }
}

@Composable
private fun HigReconciliationAuditBody(
    audit: P801ReconciledLegAudit,
    profile: UiPresentationProfile,
) {
    MiuixCardText(
        text = reconciliationAuditHeadlineText(audit, profile),
        color = MiuixTheme.colorScheme.onBackground,
    )
    if (audit.evidence.isEmpty()) {
        MiuixCardText(
            text = reconciliationAuditNoLinkText(),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
    audit.evidence.forEach { link ->
        MiuixRowDivider()
        MiuixCardText(
            text = reconciliationAuditSourceText(link),
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        reconciliationAuditDecisionLines(link, profile).forEach { line ->
            MiuixCardText(
                text = line,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        link.history.forEach { entry ->
            MiuixCardText(
                text = reconciliationAuditLinkHistoryText(entry, profile),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
    val technicalRows = reconciliationAuditTechnicalRows(audit)
    if (technicalRows.isNotEmpty()) {
        MiuixRowDivider()
        MiuixTechnicalDisclosure(rows = technicalRows, toggleKey = audit.postingId)
    }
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
    val enabled = !state.binding && !state.confirming
    MiuixGroupHeader(HIG_RECONCILIATION_BIND_HEADER)
    MiuixCardGroup {
        if (state.anchorPostingId != null) {
            val targetLine = (state.returnTo as? ReconciliationBackTarget.Queue)?.state?.accountLine
            val selectedChoiceName = state.bindAccounts.firstOrNull { choice -> choice.accountId == state.accountId }?.name
            MiuixCardText(
                text =
                    HIG_RECONCILIATION_BIND_TARGET_LABEL +
                        reconciliationTargetAccountText(
                            targetLine = targetLine,
                            selectedChoiceName = selectedChoiceName,
                            accountIdValue = state.accountId?.value,
                            profile = profile,
                        ),
                color = MiuixTheme.colorScheme.onBackground,
            )
            // r1 P2-2 (D-369 C 「身份不丢」): the target account's raw id stays viewable behind 技术信息 on
            // ANDROID, exactly as the P8 bind step keeps it — a display name that cannot be resolved must
            // never be the only identity left on the surface.
            if (profile == UiPresentationProfile.ANDROID) {
                state.accountId?.let { accountId ->
                    val targetTechnicalRows = reconciliationTargetAccountTechnicalRows(accountId.value)
                    if (targetTechnicalRows.isNotEmpty()) {
                        MiuixRowDivider()
                        MiuixTechnicalDisclosure(rows = targetTechnicalRows, toggleKey = accountId)
                    }
                }
            }
            when (val bindable = state.bindableEvidence) {
                null ->
                    MiuixCardText(
                        text = reconciliationBindableEvidenceFailureText(),
                        color = MiuixTheme.colorScheme.error,
                    )
                is P801BindableEvidenceResult.Failed ->
                    MiuixCardText(
                        text = reconciliationProposalFailureText(bindable.reason),
                        color = MiuixTheme.colorScheme.error,
                    )
                is P801BindableEvidenceResult.Success ->
                    if (bindable.rows.isEmpty()) {
                        MiuixCardText(
                            text = reconciliationNoBindableEvidenceText(),
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    } else {
                        bindable.rows.forEach { evidence ->
                            MiuixRowDivider()
                            BasicComponent(
                                title = higReconciliationBindableEvidenceLine(evidence, masked),
                                titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                                enabled = enabled,
                                onClick = { onSelectBindEvidence(evidence.evidenceId) },
                                endActions = {
                                    RadioButton(selected = state.bindEvidenceId == evidence.evidenceId, onClick = null)
                                },
                            )
                        }
                    }
            }
        } else {
            state.bindAccounts.forEachIndexed { index, choice ->
                if (index > 0) MiuixRowDivider()
                BasicComponent(
                    title = choice.name,
                    titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                    enabled = enabled,
                    onClick = { onSelectBindTarget(choice.accountId) },
                    endActions = {
                        RadioButton(selected = state.bindTarget == choice.accountId, onClick = null)
                    },
                )
            }
        }
        MiuixRowDivider()
        MiuixCardText(
            text = RECONCILIATION_BIND_IRREVERSIBLE_WARNING,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
    Spacer(Modifier.height(8.dp))
    Button(
        onClick = onBind,
        enabled = reconciliationBindEnabled(state),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = HIG_RECONCILIATION_ACTION_SIDE_PADDING),
    ) {
        Text(
            if (state.binding) {
                HIG_RECONCILIATION_BINDING_LABEL
            } else {
                HIG_RECONCILIATION_BIND_LABEL
            },
        )
    }
}

/** The existing bind-step heading word (`P503ReconciliationScreen`'s 绑定到账户 / 目标账户：). */
internal const val HIG_RECONCILIATION_BIND_HEADER: String = "绑定到账户"
internal const val HIG_RECONCILIATION_BIND_TARGET_LABEL: String = "目标账户："
