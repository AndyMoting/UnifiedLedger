package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import com.unifiedledger.application.P408MatchCandidate
import com.unifiedledger.application.P801AccountReconciliationQueueRow
import com.unifiedledger.application.P801CandidateProposal
import com.unifiedledger.application.P801ReconciliationCandidateEvidence
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.UiPresentationProfile
import com.unifiedledger.ui.cAmountText
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.reconciliationCandidateText
import com.unifiedledger.ui.reconciliationConfirmLines
import com.unifiedledger.ui.reconciliationEvidenceText
import com.unifiedledger.ui.reconciliationQueueRowText
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.launch

internal val DARK_RECONCILIATION_PROFILE = UiPresentationProfile.ANDROID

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
