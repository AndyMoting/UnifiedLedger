package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.P408MatchCandidate
import com.unifiedledger.application.P408MatchDisposition
import com.unifiedledger.application.P408ReconciliationStatus
import com.unifiedledger.application.P801AccountReconciliationQueueRow
import com.unifiedledger.application.P801CandidateProposal
import com.unifiedledger.application.P801ReconciledLegAudit
import com.unifiedledger.application.P801ReconciliationCandidateEvidence
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.RECONCILIATION_AUDIT_HEADER
import com.unifiedledger.ui.RECONCILIATION_BIND_IRREVERSIBLE_WARNING
import com.unifiedledger.ui.RECONCILIATION_CANDIDATES_HEADER
import com.unifiedledger.ui.RECONCILIATION_OPEN_LEG_LABEL
import com.unifiedledger.ui.RECONCILIATION_TITLE
import com.unifiedledger.ui.UiPresentationProfile
import com.unifiedledger.ui.cAmountText
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.reconciliationAuditDecisionLines
import com.unifiedledger.ui.reconciliationAuditEmptyHistoryText
import com.unifiedledger.ui.reconciliationAuditHeadlineText
import com.unifiedledger.ui.reconciliationAuditLinkHistoryText
import com.unifiedledger.ui.reconciliationAuditNoLinkText
import com.unifiedledger.ui.reconciliationAuditSourceText
import com.unifiedledger.ui.reconciliationAuditStatusHistoryText
import com.unifiedledger.ui.reconciliationCandidateText
import com.unifiedledger.ui.reconciliationCheckedPartitionText
import com.unifiedledger.ui.reconciliationConfirmLines
import com.unifiedledger.ui.reconciliationDispositionText
import com.unifiedledger.ui.reconciliationEvidenceText
import com.unifiedledger.ui.reconciliationFailureText
import com.unifiedledger.ui.reconciliationNoBindableEvidenceText
import com.unifiedledger.ui.reconciliationNoCandidateEvidenceText
import com.unifiedledger.ui.reconciliationQueueEmptyText
import com.unifiedledger.ui.reconciliationQueueRowText
import com.unifiedledger.ui.reconciliationStatusText
import com.unifiedledger.ui.reconciliationUncheckedPartitionText
import com.unifiedledger.ui.reconciliationUnresolvedCauseText
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.launch

private const val DARK_RECONCILIATION_SUMMARY_EMPTY_MESSAGE = "暂无对账合计。"
private const val DARK_RECONCILIATION_BIND_SECTION_TITLE = "绑定导入证据"
private const val DARK_RECONCILIATION_CONFIRM_ACTION_LABEL = "确认核对"
private const val DARK_RECONCILIATION_BIND_ACTION_LABEL = "绑定到该账户"
private val DARK_RECONCILIATION_PROFILE = UiPresentationProfile.ANDROID

private fun darkReconciliationMaskAmountSegment(
    text: String,
    amountText: String,
    masked: Boolean,
): String {
    if (!masked) return text
    if (amountText.isNotEmpty() && text.contains(amountText)) {
        return text.replace(amountText, maskAmountText(amountText))
    }
    return text
}

/** Queue-row line with the amount segment masked when [masked] is true. */
internal fun darkReconciliationQueueRowDisplayText(
    row: P801AccountReconciliationQueueRow,
    masked: Boolean = false,
    profile: UiPresentationProfile = DARK_RECONCILIATION_PROFILE,
): String =
    darkReconciliationMaskAmountSegment(
        text = reconciliationQueueRowText(row, profile),
        amountText = cAmountText(row.amountMinor, row.currency, profile),
        masked = masked,
    )

/** Candidate line with the exact amount segment masked when [masked] is true. */
internal fun darkReconciliationCandidateDisplayText(
    candidate: P408MatchCandidate,
    masked: Boolean = false,
    profile: UiPresentationProfile = DARK_RECONCILIATION_PROFILE,
): String {
    val posting = candidate.posting
    return darkReconciliationMaskAmountSegment(
        text = reconciliationCandidateText(candidate, profile),
        amountText =
            cAmountText(
                posting.amountMinor,
                CurrencyUnit(posting.currencyCode, posting.currencyPrecision),
                profile,
            ),
        masked = masked,
    )
}

/** Evidence line with the raw amount segment masked when [masked] is true. */
internal fun darkReconciliationEvidenceDisplayText(
    evidence: P801ReconciliationCandidateEvidence,
    masked: Boolean = false,
): String {
    val text = reconciliationEvidenceText(evidence)
    val amountMinor = evidence.rawAmountMinor
    val precision = evidence.rawCurrencyPrecision
    val code = evidence.rawCurrencyCode
    val amountText =
        if (amountMinor != null && precision != null && code != null) {
            formatMinorUnits(amountMinor, precision) + " " + code
        } else {
            ""
        }
    return darkReconciliationMaskAmountSegment(text, amountText, masked)
}

/** Confirmation line list with its evidence amount segment masked when [masked] is true. */
internal fun darkReconciliationConfirmDisplayLines(
    proposal: P801CandidateProposal,
    candidate: P408MatchCandidate,
    masked: Boolean = false,
    profile: UiPresentationProfile = DARK_RECONCILIATION_PROFILE,
): List<String> {
    val amountMinor = proposal.evidence.rawAmountMinor
    val precision = proposal.evidence.rawCurrencyPrecision
    val code = proposal.evidence.rawCurrencyCode
    val amountText =
        if (amountMinor != null && precision != null && code != null) {
            formatMinorUnits(amountMinor, precision) + " " + code
        } else {
            ""
        }
    return reconciliationConfirmLines(proposal, candidate, profile).map { line ->
        darkReconciliationMaskAmountSegment(line, amountText, masked)
    }
}

/** Summary amount text with masking applied when [masked] is true. */
internal fun darkReconciliationSummaryAmountDisplayText(
    totalMinorUnits: Long?,
    currency: CurrencyUnit,
    masked: Boolean = false,
): String {
    val amount =
        totalMinorUnits?.let { total ->
            formatMinorUnits(total, currency.precision) + " " + currency.code
        } ?: return "—"
    return if (masked) maskAmountText(amount) else amount
}

/**
 * The dark-shell account reconciliation surface: the per-currency × five-state summary, the
 * keyset-paged leg queue, the leg detail with its read-only audit trail and candidate proposals,
 * the explicit bind action and the explicit confirm action. Every write is gated on an explicit
 * user tap; the confirm identity is frozen across a manual retry of an uncertain outcome so a
 * replay hits the store's `NoChange` branch instead of minting a second link.
 */
@Composable
internal fun DarkReconciliationSheet(
    gateway: DarkReconciliationGateway?,
    account: DarkAssetAccountItem,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onChanged: () -> Unit = {},
    onBackHandlerChanged: ((() -> Boolean)?) -> Unit = {},
    confirmIdentityStore: DarkReconciliationConfirmIdentityStore? = null,
    ledgerIdProvider: (() -> LedgerId?)? = null,
    onBusyChanged: ((Boolean) -> Unit)? = null,
) {
    val colors = DarkLedgerTheme.colors
    val latestOnChanged = rememberUpdatedState(onChanged)
    val latestOnBusyChanged = rememberUpdatedState(onBusyChanged)
    val resolvedConfirmIdentityStore =
        remember(gateway, account.accountId, confirmIdentityStore) {
            confirmIdentityStore ?: InMemoryDarkReconciliationConfirmIdentityStore()
        }
    val controller =
        remember(gateway, account.accountId, resolvedConfirmIdentityStore) {
            DarkReconciliationController(
                gateway = gateway,
                accountId = account.accountId,
                onChanged = { latestOnChanged.value() },
                confirmIdentityStore = resolvedConfirmIdentityStore,
                ledgerIdProvider = ledgerIdProvider,
                onBusyChanged = { busy -> latestOnBusyChanged.value?.invoke(busy) },
            )
        }
    val scope = rememberCoroutineScope()
    val latestOnBackHandlerChanged = rememberUpdatedState(onBackHandlerChanged)
    LaunchedEffect(controller) {
        latestOnBusyChanged.value?.invoke(controller.isBusyForGuards)
        controller.loadQueue()
    }
    DisposableEffect(controller) {
        onDispose { latestOnBusyChanged.value?.invoke(false) }
    }
    val leg = controller.selectedLeg
    val backHandler =
        remember(
            controller,
            leg?.postingId,
            controller.confirming,
            controller.binding,
            controller.hasUnresolvedConfirm,
        ) {
            {
                when {
                    controller.isBusyForGuards -> true
                    controller.selectedLeg != null -> {
                        controller.closeLeg()
                        true
                    }
                    else -> false
                }
            }
        }
    DisposableEffect(backHandler) {
        latestOnBackHandlerChanged.value(backHandler)
        onDispose { latestOnBackHandlerChanged.value(null) }
    }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(colors.bg)
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars),
    ) {
        if (leg == null) {
            DarkReconciliationQueueTopBar(
                onDismiss = { if (!controller.isBusyForGuards) onDismiss() },
                onRefresh = { scope.launch { controller.loadQueue() } },
                dismissEnabled = !controller.isBusyForGuards,
            )
            DarkReconciliationQueueBody(
                controller = controller,
                account = account,
                onOpenLeg = { row -> scope.launch { controller.openLeg(row) } },
                onRetry = { scope.launch { controller.loadQueue() } },
                onLoadMore = { scope.launch { controller.loadMore() } },
            )
        } else {
            DarkReconciliationDetailTopBar(
                onBack = { if (controller.canDismissLeg) controller.closeLeg() },
            )
            DarkReconciliationDetailBody(
                controller = controller,
                leg = leg,
                onBind = { scope.launch { controller.bind() } },
                onConfirm = { scope.launch { controller.confirm() } },
            )
        }
    }
}

@Composable
private fun DarkReconciliationQueueTopBar(
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    dismissEnabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkBackButton(onClick = onDismiss, enabled = dismissEnabled)
        Spacer(Modifier.width(12.dp))
        Text(
            text = RECONCILIATION_TITLE,
            color = colors.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        DarkReconciliationActionButton(
            text = "刷新",
            onClick = onRefresh,
            modifier = Modifier.width(76.dp),
        )
    }
}

@Composable
private fun DarkReconciliationDetailTopBar(onBack: () -> Unit) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkBackButton(onClick = onBack)
        Spacer(Modifier.width(12.dp))
        Text(
            text = "核对详情",
            color = colors.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun DarkReconciliationQueueBody(
    controller: DarkReconciliationController,
    account: DarkAssetAccountItem,
    onOpenLeg: (P801AccountReconciliationQueueRow) -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    var checkedExpanded by remember(controller) { mutableStateOf(false) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "rec-account") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = account.displayName,
                    color = colors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "${account.kindLabel} · ${account.currency.code}",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
        }
        item(key = "rec-summary") {
            DarkReconciliationSummaryCard(controller = controller)
        }
        val summaryError = controller.summaryError
        if (summaryError != null) {
            item(key = "rec-rows-error") {
                DarkReconciliationNotice(text = summaryError, isError = true)
            }
        }
        when {
            controller.loading && controller.rows.isEmpty() ->
                item(key = "rec-loading") {
                    DarkReconciliationMessage("正在读取待对账列表…")
                }
            controller.rowsError != null && controller.rows.isEmpty() ->
                item(key = "rec-queue-error") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DarkReconciliationNotice(text = controller.rowsError.orEmpty(), isError = true)
                        DarkReconciliationActionButton(text = "重试", onClick = onRetry)
                    }
                }
            !controller.loading && controller.isEmptyQueue ->
                item(key = "rec-empty") {
                    DarkReconciliationMessage(reconciliationQueueEmptyText())
                }
            else -> {
                val uncheckedRows = controller.rows.filter { row -> row.status != P408ReconciliationStatus.CHECKED }
                val checkedRows = controller.rows.filter { row -> row.status == P408ReconciliationStatus.CHECKED }
                item(key = "rec-unchecked-title") {
                    Text(
                        text = reconciliationUncheckedPartitionText(uncheckedRows.size),
                        color = colors.muted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                items(uncheckedRows, key = { row -> "unchecked-${row.postingId.value}" }) { row ->
                    DarkReconciliationRow(row = row, onClick = { onOpenLeg(row) })
                }
                if (checkedRows.isNotEmpty()) {
                    item(key = "rec-checked-toggle") {
                        val shape = RoundedCornerShape(12.dp)
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clip(shape)
                                    .background(colors.surface2)
                                    .border(1.dp, colors.line2, shape)
                                    .clickable(role = Role.Button) { checkedExpanded = !checkedExpanded }
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                text = reconciliationCheckedPartitionText(checkedRows.size, checkedExpanded),
                                color = colors.ink2,
                                fontSize = 12.sp,
                            )
                        }
                    }
                    if (checkedExpanded) {
                        items(checkedRows, key = { row -> "checked-${row.postingId.value}" }) { row ->
                            DarkReconciliationRow(row = row, onClick = { onOpenLeg(row) })
                        }
                    }
                }
                if (controller.rowsError != null) {
                    item(key = "rec-rows-inline-error") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            DarkReconciliationNotice(text = controller.rowsError.orEmpty(), isError = true)
                            DarkReconciliationActionButton(text = "重试读取列表", onClick = onRetry)
                        }
                    }
                }
                if (controller.nextCursor != null || controller.loadingMore || controller.loadMoreError != null) {
                    item(key = "rec-footer") {
                        DarkReconciliationQueueFooter(controller = controller, onLoadMore = onLoadMore)
                    }
                }
            }
        }
    }
}

@Composable
private fun DarkReconciliationSummaryCard(controller: DarkReconciliationController) {
    val colors = DarkLedgerTheme.colors
    val amountMasked = LocalAppearancePreferences.current.amountMasked()
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "对账合计",
            color = colors.muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        if (controller.summaryError != null) {
            Text(
                text = controller.summaryError.orEmpty(),
                color = colors.signal,
                fontSize = 13.sp,
            )
            return@Column
        }
        val rows = controller.summaryRows
        if (rows.isEmpty()) {
            Text(
                text = if (controller.loading) "正在读取对账合计…" else DARK_RECONCILIATION_SUMMARY_EMPTY_MESSAGE,
                color = colors.muted,
                fontSize = 13.sp,
            )
            return@Column
        }
        rows.forEach { row ->
            val amountText =
                darkReconciliationSummaryAmountDisplayText(
                    totalMinorUnits = row.totalMinorUnits,
                    currency = row.currency,
                    masked = amountMasked,
                )
            val countText = row.rowCount?.let { count -> "$count 条" } ?: "—"
            Text(
                text = "${row.currency.code} · ${reconciliationStatusText(row.status)} · $amountText · $countText",
                color = if (row.status == P408ReconciliationStatus.CHECKED) colors.ink else colors.ink2,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun DarkReconciliationRow(
    row: P801AccountReconciliationQueueRow,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val amountMasked = LocalAppearancePreferences.current.amountMasked()
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line, shape)
                .clickable(
                    role = Role.Button,
                    onClickLabel = RECONCILIATION_OPEN_LEG_LABEL,
                    onClick = onClick,
                ).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = darkReconciliationQueueRowDisplayText(row, amountMasked),
            color = colors.ink,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun DarkReconciliationQueueFooter(
    controller: DarkReconciliationController,
    onLoadMore: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        controller.loadMoreError?.let { error ->
            Text(
                text = error,
                color = colors.signal,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
        }
        when {
            controller.loadingMore -> {
                Text(
                    text = "正在加载更多…",
                    color = colors.muted,
                    fontSize = 13.sp,
                )
            }
            controller.nextCursor != null -> {
                DarkReconciliationActionButton(
                    text = if (controller.loadMoreError != null) "重试" else "加载更多",
                    onClick = onLoadMore,
                )
            }
        }
    }
}

@Composable
private fun DarkReconciliationDetailBody(
    controller: DarkReconciliationController,
    leg: P801AccountReconciliationQueueRow,
    onBind: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val amountMasked = LocalAppearancePreferences.current.amountMasked()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "rec-detail-leg") {
            Text(
                text = darkReconciliationQueueRowDisplayText(leg, amountMasked),
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        controller.detailNotice?.let { notice ->
            item(key = "rec-detail-notice") {
                DarkReconciliationNotice(text = notice, isError = controller.detailNoticeIsError)
            }
        }
        if (controller.detailLoading) {
            item(key = "rec-detail-loading") {
                DarkReconciliationMessage("正在读取核对详情…")
            }
        }
        item(key = "rec-audit") {
            DarkReconciliationAuditCard(controller = controller)
        }
        item(key = "rec-candidates") {
            DarkReconciliationProposalsCard(
                controller = controller,
                onConfirm = onConfirm,
            )
        }
        item(key = "rec-bind") {
            DarkReconciliationBindCard(
                controller = controller,
                onBind = onBind,
            )
        }
    }
}

@Composable
private fun DarkReconciliationAuditCard(controller: DarkReconciliationController) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = RECONCILIATION_AUDIT_HEADER,
            color = colors.muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        val audit = controller.audit
        val auditError = controller.auditError
        if (auditError != null) {
            Text(
                text = auditError,
                color = if (controller.auditNotFound) colors.muted else colors.signal,
                fontSize = 13.sp,
            )
        } else if (audit == null) {
            Text(
                text = if (controller.detailLoading) "正在读取对账记录…" else "—",
                color = colors.muted,
                fontSize = 13.sp,
            )
        } else {
            DarkReconciliationAuditLines(audit = audit)
        }
    }
}

@Composable
private fun DarkReconciliationAuditLines(audit: P801ReconciledLegAudit) {
    val colors = DarkLedgerTheme.colors
    Text(
        text = reconciliationAuditHeadlineText(audit, DARK_RECONCILIATION_PROFILE),
        color = colors.ink,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
    )
    if (audit.evidence.isEmpty()) {
        Text(
            text = reconciliationAuditNoLinkText(),
            color = colors.ink2,
            fontSize = 12.sp,
        )
    } else {
        audit.evidence.forEach { link ->
            Text(
                text = reconciliationAuditSourceText(link),
                color = colors.ink2,
                fontSize = 12.sp,
            )
            reconciliationAuditDecisionLines(link, DARK_RECONCILIATION_PROFILE).forEach { line ->
                Text(
                    text = line,
                    color = colors.ink2,
                    fontSize = 12.sp,
                )
            }
            if (link.history.isEmpty()) {
                Text(
                    text = "—（尚无关联记录）",
                    color = colors.muted,
                    fontSize = 11.sp,
                )
            } else {
                link.history.forEach { entry ->
                    Text(
                        text = reconciliationAuditLinkHistoryText(entry, DARK_RECONCILIATION_PROFILE),
                        color = colors.muted,
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
    val reconciliation = audit.reconciliation
    if (reconciliation == null) {
        Text(
            text = "—（尚无对账记录）",
            color = colors.muted,
            fontSize = 11.sp,
        )
    } else if (reconciliation.history.isEmpty()) {
        Text(
            text = reconciliationAuditEmptyHistoryText(),
            color = colors.muted,
            fontSize = 11.sp,
        )
    } else {
        reconciliation.history.forEach { entry ->
            Text(
                text = reconciliationAuditStatusHistoryText(entry, DARK_RECONCILIATION_PROFILE),
                color = colors.muted,
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun DarkReconciliationProposalsCard(
    controller: DarkReconciliationController,
    onConfirm: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = RECONCILIATION_CANDIDATES_HEADER,
            color = colors.muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        val proposalsError = controller.proposalsError
        if (proposalsError != null) {
            Text(
                text = proposalsError,
                color = colors.signal,
                fontSize = 13.sp,
            )
            return@Column
        }
        if (controller.proposals.isEmpty()) {
            Text(
                text = if (controller.detailLoading) "正在读取候选证据…" else reconciliationNoCandidateEvidenceText(),
                color = colors.muted,
                fontSize = 13.sp,
            )
            return@Column
        }
        controller.proposals.forEachIndexed { proposalIndex, proposal ->
            DarkReconciliationProposalBlock(
                controller = controller,
                proposalIndex = proposalIndex,
                proposal = proposal,
                onConfirm = onConfirm,
            )
        }
    }
}

@Composable
private fun DarkReconciliationProposalBlock(
    controller: DarkReconciliationController,
    proposalIndex: Int,
    proposal: P801CandidateProposal,
    onConfirm: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val amountMasked = LocalAppearancePreferences.current.amountMasked()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = darkReconciliationEvidenceDisplayText(proposal.evidence, amountMasked),
            color = colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        val disposition = proposal.match.disposition
        val reason = proposal.match.reason
        Text(
            text = reconciliationDispositionText(disposition, reason),
            color = if (disposition == P408MatchDisposition.UNRESOLVED) colors.signal else colors.ink2,
            fontSize = 12.sp,
        )
        if (disposition == P408MatchDisposition.UNRESOLVED) {
            Text(
                text = reconciliationUnresolvedCauseText(reason),
                color = colors.muted,
                fontSize = 11.sp,
            )
        }
        proposal.match.candidates.forEachIndexed { candidateIndex, candidate ->
            val isSelected =
                controller.selectedProposalIndex == proposalIndex &&
                    controller.selectedCandidateIndex == candidateIndex
            val rowShape = RoundedCornerShape(10.dp)
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(rowShape)
                        .background(if (isSelected) colors.accentSoft else colors.surface2)
                        .border(1.dp, if (isSelected) colors.accent else colors.line, rowShape)
                        .semantics { selected = isSelected }
                        .clickable(
                            enabled = !controller.selectionLocked,
                            role = Role.Button,
                        ) {
                            controller.selectCandidate(proposalIndex, candidateIndex)
                        }.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = darkReconciliationCandidateDisplayText(candidate, amountMasked),
                    color = colors.ink,
                    fontSize = 12.sp,
                )
            }
            if (isSelected) {
                DarkReconciliationConfirmBlock(
                    controller = controller,
                    proposal = proposal,
                    candidate = candidate,
                    onConfirm = onConfirm,
                )
            }
        }
    }
}

@Composable
private fun DarkReconciliationConfirmBlock(
    controller: DarkReconciliationController,
    proposal: P801CandidateProposal,
    candidate: P408MatchCandidate,
    onConfirm: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val amountMasked = LocalAppearancePreferences.current.amountMasked()
    val blockReason = controller.selectedConfirmBlockReason
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.bg)
                .border(1.dp, colors.line2, RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        darkReconciliationConfirmDisplayLines(proposal, candidate, amountMasked).forEach { line ->
            Text(
                text = line,
                color = colors.ink2,
                fontSize = 11.sp,
            )
        }
        if (blockReason != null) {
            Text(
                text = blockReason,
                color = colors.muted,
                fontSize = 11.sp,
            )
        }
        DarkReconciliationActionButton(
            text = if (controller.confirming) "正在核对…" else DARK_RECONCILIATION_CONFIRM_ACTION_LABEL,
            onClick = onConfirm,
            enabled = controller.confirmEnabled,
        )
    }
}

@Composable
private fun DarkReconciliationBindCard(
    controller: DarkReconciliationController,
    onBind: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = DARK_RECONCILIATION_BIND_SECTION_TITLE,
            color = colors.muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = RECONCILIATION_BIND_IRREVERSIBLE_WARNING,
            color = colors.signal,
            fontSize = 12.sp,
        )
        val bindableError = controller.bindableError
        if (bindableError != null) {
            Text(
                text = bindableError,
                color = colors.signal,
                fontSize = 13.sp,
            )
            return@Column
        }
        if (controller.bindableEvidence.isEmpty()) {
            Text(
                text = if (controller.detailLoading) "正在读取待绑定证据…" else reconciliationNoBindableEvidenceText(),
                color = colors.muted,
                fontSize = 13.sp,
            )
            return@Column
        }
        controller.bindableEvidence.forEach { evidence ->
            DarkReconciliationBindEvidenceRow(controller = controller, evidence = evidence)
        }
        DarkReconciliationActionButton(
            text = if (controller.binding) "正在绑定…" else DARK_RECONCILIATION_BIND_ACTION_LABEL,
            onClick = onBind,
            enabled = controller.bindEnabled,
        )
    }
}

@Composable
private fun DarkReconciliationBindEvidenceRow(
    controller: DarkReconciliationController,
    evidence: P801ReconciliationCandidateEvidence,
) {
    val colors = DarkLedgerTheme.colors
    val amountMasked = LocalAppearancePreferences.current.amountMasked()
    val isSelected = controller.selectedBindEvidenceId == evidence.evidenceId
    val rowShape = RoundedCornerShape(10.dp)
    val visibleText =
        darkReconciliationEvidenceDisplayText(evidence, amountMasked) +
            (evidence.projection?.rejectionCode?.let { code -> " · " + reconciliationFailureText(code) } ?: "")
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(rowShape)
                .background(if (isSelected) colors.accentSoft else colors.surface2)
                .border(1.dp, if (isSelected) colors.accent else colors.line, rowShape)
                .semantics { selected = isSelected }
                .clickable(
                    enabled = !controller.selectionLocked,
                    role = Role.Button,
                ) { controller.selectBindEvidence(evidence.evidenceId) }
                .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = visibleText,
            color = colors.ink,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun DarkReconciliationNotice(
    text: String,
    isError: Boolean,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (isError) colors.signalSoft else colors.surface2)
                .border(1.dp, if (isError) colors.signal else colors.line2, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text = text,
            color = if (isError) colors.signal else colors.ink2,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun DarkReconciliationActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(13.dp)
    Box(
        modifier =
            modifier
                .height(42.dp)
                .clip(shape)
                .background(if (enabled) colors.surface2 else colors.surface)
                .border(1.dp, if (enabled) colors.line2 else colors.line, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (enabled) colors.accentText else colors.faint,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkReconciliationMessage(text: String) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = colors.muted,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
    }
}
