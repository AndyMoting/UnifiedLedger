package com.unifiedledger.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.ImportRouteReplacementPreview
import com.unifiedledger.application.ImportRouteReplacementPreviewOffer
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.RouteReplacementNotice

/**
 * D-372 batch 4 (recovery §14-15): the route-replacement surface.
 *
 * It renders ONLY what the two approved shapes can honestly show and never mints anything itself:
 * - the preview's FIXED side (the observed asset leg) as read-only text;
 * - the MISSING side as a picker — the same-currency owned/real/active ASSET accounts for the
 *   transfer shape, the bounded page of same-currency, capacity-covering original expenses for the
 *   linked-refund shape;
 * - the typed notice (rejection code / stale / identity conflict / graph change / read-back failure)
 *   and, ONLY while the submit's outcome is unknown, the manual re-check;
 * - the explicit confirm, enabled only by [routeReplacementCanConfirm] (the reducer's own gate), so
 *   the button can never start a commit the reducer would refuse.
 *
 * The screen holds no strings of its own beyond the frozen copy in the presentation layer, reads no
 * ledger (the account name resolver is a value supplied by the host), and mutates nothing: every
 * action is a callback.
 */
@Composable
internal fun P503RouteReplacementScreen(
    state: P503AppState.RouteReplacement,
    accountNameOf: (AccountId) -> String,
    onClose: () -> Unit,
    onSelectDestinationAccount: (AccountId) -> Unit,
    onSelectOriginal: (TransactionId) -> Unit,
    onLoadMoreCandidates: () -> Unit,
    onConfirm: () -> Unit,
    onRefreshPreview: () -> Unit,
    onRecheckStatus: () -> Unit,
    onRetryReadback: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(ROUTE_REPLACEMENT_TITLE, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onClose, enabled = !state.submitting) { Text(ROUTE_REPLACEMENT_CLOSE_TEXT) }
        }
        Spacer(Modifier.height(8.dp))
        val preview = state.preview
        if (preview == null) {
            Text(ROUTE_REPLACEMENT_PREVIEW_UNAVAILABLE_TEXT, style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(routeReplacementOfferTitle(preview), style = MaterialTheme.typography.titleMedium)
            Text(routeReplacementOfferDescription(preview), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            val fixed = routeReplacementFixedLegText(preview, accountNameOf)
            if (fixed.isNotEmpty()) Text(fixed, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(12.dp))
            when (preview.offer) {
                is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer -> {
                    Text(ROUTE_REPLACEMENT_TRANSFER_ACCOUNT_LABEL, style = MaterialTheme.typography.labelLarge)
                    transferTargetSection(
                        preview,
                        state,
                        onSelectDestinationAccount,
                        // The failure copy promises a re-read, so the escape is shown with it — only
                        // for the transfer shape, never for a linked refund.
                        onRefreshPreview = if (routeReplacementOptionsRefreshVisible(state)) onRefreshPreview else null,
                    )
                }
                is ImportRouteReplacementPreviewOffer.LinkedRefund -> {
                    Text(ROUTE_REPLACEMENT_REFUND_ORIGINAL_LABEL, style = MaterialTheme.typography.labelLarge)
                    refundCandidateSection(preview, state, onSelectOriginal, onLoadMoreCandidates)
                }
            }
        }
        routeReplacementNoticeText(state.notice)?.let { notice ->
            Spacer(Modifier.height(8.dp))
            Text(notice, style = MaterialTheme.typography.bodyMedium)
        }
        if (state.notice == RouteReplacementNotice.NotSent && state.graphGeneration != null) {
            Spacer(Modifier.height(4.dp))
            OutlinedButton(onClick = onRefreshPreview) { Text(ROUTE_REPLACEMENT_REFRESH_PREVIEW_TEXT) }
        }
        // The stale exit: an explicit preview re-read (the old frozen request is discarded by the
        // reducer; a new confirmation is required afterwards).
        if (state.stale) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onRefreshPreview) { Text(ROUTE_REPLACEMENT_REFRESH_PREVIEW_TEXT) }
        }
        routeReplacementCheckText(state.checkOutcome)?.let { check ->
            Spacer(Modifier.height(8.dp))
            Text(check, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(12.dp))
        Text(ROUTE_REPLACEMENT_PREVIEW_DISPLAY_NOTE, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // The manual re-check is available ONLY while the submit's outcome is unknown (a
            // still-pending submit is not checkable: the command may not have finished yet).
            OutlinedButton(
                onClick = onRecheckStatus,
                enabled = state.submitUnknown,
            ) {
                Text(ROUTE_REPLACEMENT_RECHECK_TEXT)
            }
            Button(onClick = onConfirm, enabled = routeReplacementCanConfirm(state)) {
                Text(ROUTE_REPLACEMENT_CONFIRM_TEXT)
            }
        }
        // The in-flight / unknown / landed / read-back-failed bands.
        when {
            state.submitUnknown -> {
                Spacer(Modifier.height(8.dp))
                Text(ROUTE_REPLACEMENT_UNKNOWN_TEXT, style = MaterialTheme.typography.bodySmall)
            }
            state.submitting -> {
                Spacer(Modifier.height(8.dp))
                Text(ROUTE_REPLACEMENT_SUBMITTING_TEXT, style = MaterialTheme.typography.bodySmall)
            }
            state.readbackFailed -> {
                Spacer(Modifier.height(8.dp))
                Text(ROUTE_REPLACEMENT_READBACK_FAILED_TEXT, style = MaterialTheme.typography.bodySmall)
                // The receipt is authoritative, so the only honest recovery is the same verified
                // READ again (never a commit-status re-check, which could only return that receipt).
                if (routeReplacementReadbackRetryAllowed(state)) {
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(onClick = onRetryReadback) { Text(ROUTE_REPLACEMENT_RETRY_READBACK_TEXT) }
                }
            }
            state.receipt != null -> {
                Spacer(Modifier.height(8.dp))
                Text(ROUTE_REPLACEMENT_READBACK_TEXT, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun transferTargetSection(
    preview: ImportRouteReplacementPreview,
    state: P503AppState.RouteReplacement,
    onSelectDestinationAccount: (AccountId) -> Unit,
    onRefreshPreview: (() -> Unit)?,
) {
    val observed =
        when (val offer = preview.offer) {
            is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer -> offer.fixedFromAccountId ?: offer.fixedToAccountId
            is ImportRouteReplacementPreviewOffer.LinkedRefund -> offer.destinationAccountId
        }
    when (val options = state.targetOptions) {
        // The transfer surface opens with NO catalog read: the picker shows its loading state until
        // the on-open options landing arrives (or the typed failure, which is a different text).
        RouteReplacementTargetOptions.NotLoaded ->
            Text(ROUTE_REPLACEMENT_TRANSFER_OPTIONS_LOADING_TEXT, style = MaterialTheme.typography.bodySmall)
        RouteReplacementTargetOptions.Unavailable -> {
            Text(ROUTE_REPLACEMENT_TRANSFER_OPTIONS_UNAVAILABLE_TEXT, style = MaterialTheme.typography.bodySmall)
            // The failure line ("please re-read the preview") must ship with the way to do it.
            onRefreshPreview?.let { refresh ->
                Spacer(Modifier.height(4.dp))
                OutlinedButton(onClick = refresh) { Text(ROUTE_REPLACEMENT_REFRESH_PREVIEW_TEXT) }
            }
        }
        is RouteReplacementTargetOptions.Loaded -> {
            when (val choices = routeReplacementTransferChoices(preview, options, observed)) {
                RouteReplacementTransferChoices.Unavailable ->
                    Text(ROUTE_REPLACEMENT_TRANSFER_OPTIONS_UNAVAILABLE_TEXT, style = MaterialTheme.typography.bodySmall)
                is RouteReplacementTransferChoices.Available -> {
                    if (choices.accounts.isEmpty()) {
                        Text(ROUTE_REPLACEMENT_TRANSFER_NO_ACCOUNT_TEXT, style = MaterialTheme.typography.bodySmall)
                    } else {
                        val selected = (state.target as? RouteReplacementTargetDraft.Transfer)?.destinationAccountId
                        choices.accounts.forEach { option ->
                            OutlinedButton(
                                onClick = { onSelectDestinationAccount(option.accountId) },
                                enabled = !state.submitting,
                            ) {
                                Text(if (option.accountId == selected) "● ${option.label}" else "○ ${option.label}")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun refundCandidateSection(
    preview: ImportRouteReplacementPreview,
    state: P503AppState.RouteReplacement,
    onSelectOriginal: (TransactionId) -> Unit,
    onLoadMoreCandidates: () -> Unit,
) {
    val page = state.refundCandidates
    if (page.unavailable) {
        Text(ROUTE_REPLACEMENT_REFUND_FAILED_TEXT, style = MaterialTheme.typography.bodySmall)
    }
    val candidates = routeReplacementRefundCandidates(preview, page.rows)
    val selected = (state.target as? RouteReplacementTargetDraft.LinkedRefund)?.originalTransactionId
    if (candidates.isEmpty()) {
        // A FAILED read already renders its own failure line (and keeps the retry footer): never stack
        // a "no match" claim on top of a read that did not answer. The empty copy also never claims a
        // global "none" while more raw pages exist.
        if (!page.unavailable) {
            Text(routeReplacementRefundEmptyText(page), style = MaterialTheme.typography.bodySmall)
        }
    } else {
        candidates.forEach { candidate ->
            OutlinedButton(
                onClick = { onSelectOriginal(candidate.transactionId) },
                enabled = !state.submitting,
            ) {
                Text(
                    if (candidate.transactionId == selected) "● ${routeReplacementOriginalLabel(candidate)}" else "○ ${routeReplacementOriginalLabel(candidate)}",
                )
            }
        }
    }
    // The bounded page: more raw rows exist, or the last read failed (retry the SAME offset).
    if ((page.hasMore && !page.loading) || page.unavailable) {
        Spacer(Modifier.height(4.dp))
        OutlinedButton(onClick = onLoadMoreCandidates, enabled = !state.submitting && !page.loading) {
            Text(ROUTE_REPLACEMENT_REFUND_MORE_TEXT)
        }
    }
}
