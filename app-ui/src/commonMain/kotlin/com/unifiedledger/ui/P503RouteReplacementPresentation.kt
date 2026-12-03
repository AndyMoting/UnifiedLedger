package com.unifiedledger.ui

import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportRouteReplacementCommitResolution
import com.unifiedledger.application.ImportRouteReplacementPreview
import com.unifiedledger.application.ImportRouteReplacementPreviewOffer
import com.unifiedledger.application.ImportRouteReplacementPreviewResult
import com.unifiedledger.application.ImportRouteReplacementReceipt
import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ImportRouteReplacementResult
import com.unifiedledger.application.ImportRouteReplacementTarget
import com.unifiedledger.application.ManualRefundCandidate
import com.unifiedledger.application.ManualTransferOptions
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.application.SpineDiagnostics
import com.unifiedledger.application.TransactionAnnotationHistoryEntry
import com.unifiedledger.application.TransactionDetailResult
import com.unifiedledger.application.TransactionVersionHistoryResult
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import kotlin.concurrent.Volatile

/*
 * D-372 batch 4 (recovery §14-15) — the route-replacement surface's PURE layer.
 *
 * Everything here is a pure function of values the host already read: the entry gate, the request
 * builder (the ONE frozen request of an explicit confirm), the target filters, the result mapping and
 * the display copy. No Compose, no IO, no clock read beyond the value the caller passes, so
 * commonTest pins each rule without a Compose harness or a database.
 *
 * Two invariants this file exists to keep in ONE place:
 * - the FIXED side of both approved shapes always comes from the preview; only the MISSING side is a
 *   user choice, so no builder path can let the caller re-purpose the observed asset leg;
 * - a preview is display data, never commit permission: the request built here is still revalidated
 *   against the fresh catalog inside the `route_replace` claim transaction.
 *
 * Every asynchronous result of this surface is bound to BOTH the transaction id and the surface
 * token the host minted when the page opened, so a late page/refresh/result from one replacement can
 * never mutate another one (the reviewer's stale-instance blocker).
 */

/** The diagnostic severity of a typed STALE rejection (the frozen registry literal). */
internal const val ROUTE_REPLACEMENT_STALE_SEVERITY: String = "stale"

/** The spine code of a consumed request identity (the frozen registry literal). */
internal const val ROUTE_REPLACEMENT_IDENTITY_CONFLICT_CODE: String = "SPINE_REQUEST_IDENTITY_CONFLICT"

/**
 * The route-replacement refund-candidate page size: the SAME frozen constant the manual refund entry
 * uses, so the two surfaces read the identical bounded page shape and neither invents a second page
 * budget.
 */
internal const val ROUTE_REPLACEMENT_CANDIDATE_PAGE_SIZE: Int = 50

/**
 * The raw offset of the NEXT candidate page after a successful read at [pageOffset]. The offset
 * counts RAW rows consumed (the filtered display set is not the offset), which is why this is its
 * own function instead of a row count.
 */
internal fun routeReplacementNextPageOffset(pageOffset: Int): Int = pageOffset + ROUTE_REPLACEMENT_CANDIDATE_PAGE_SIZE

/**
 * D-372 batch 4: the monotonic surface-token mint of the replacement page. The host assigns ONE
 * token per explicit open; every read, page landing, result and read-back carries it, and the
 * reducer refuses anything minted for another token. The token lives outside the state, so a
 * close + reopen can never reuse one (the search surface's request-token discipline).
 */
internal class RouteReplacementSurfaceSequence {
    private var nextToken: Long = 0L

    /** Called on the UI thread only (the open handler), so no synchronization is needed. */
    fun next(): Long {
        nextToken += 1L
        return nextToken
    }
}

/**
 * D-372 batch 4: the request snapshot the surface retains when the user confirms. It carries the
 * ledger GENERATION captured at confirm time (the submit and its success re-read must both run on
 * that same graph) and the surface token, so a retained snapshot can never be re-checked or
 * re-used by another replacement instance.
 */
internal class RouteReplacementFrozenRequest(
    val request: ImportRouteReplacementRequest,
    val surfaceToken: Long,
    val expectedGeneration: Generation,
)

/**
 * D-372 batch 4: the retained frozen request after one landed transition.
 *
 * The reviewer's rulings: the FULL request is retained after the receipt AND after a read-back
 * failure (the user must still be able to check/re-read by hand), and it is released ONLY when the
 * replacement surface is left — replaced by a different surface instance (token mismatch) — or when
 * a typed outcome proves nothing can still need it (a no-write refusal / stale / rejection clears the
 * request id, and no receipt exists). A receipt therefore keeps it for the read-back retry; an
 * UNKNOWN submit keeps it for the manual status re-check.
 */
internal fun retainedRouteReplacementRequestAfterLanding(
    current: RouteReplacementFrozenRequest?,
    landed: P503AppState,
): RouteReplacementFrozenRequest? {
    if (current == null) return null
    val surface = landed as? P503AppState.RouteReplacement ?: return null
    if (surface.surfaceToken != current.surfaceToken) return null
    // Still useful while the submit is pending/unknown (re-check) or a receipt waits for its
    // read-back / read-back retry. A proven no-write or a cleared request id releases it.
    return if (surface.submitting || surface.receipt != null) current else null
}

/**
 * D-372 batch 4: how one commit attempt ended, BEFORE any state lands. The distinction the reviewer
 * asked for: [GenerationChanged] means the captured graph is gone and nothing was submitted;
 * [Unresolved] means the command may have committed and its outcome is still unknown (the manual
 * re-check applies); [Landed] is a determinate result.
 */
internal sealed interface RouteReplacementCommitOutcome {
    data class Landed(
        val result: ImportRouteReplacementResult,
    ) : RouteReplacementCommitOutcome

    /** The submitted command's result was lost: the SAME request stays, and only a re-check applies. */
    data object Unresolved : RouteReplacementCommitOutcome

    /** The ledger generation captured at confirm is no longer the leased one: nothing was sent. */
    data object GenerationChanged : RouteReplacementCommitOutcome
}

/**
 * The detail's replacement entry gate: `detailSubSurfaceEntriesVisible(returnTo).edit` (HOME-only —
 * no secondary read-only detail ever offers it, and the frozen triple is not extended), the five
 * composition-wiring probes, an AVAILABLE preview, and a CAPTURED ledger generation (a preview whose
 * generation is unknown can never be confirmed, so it must not offer an entry either). A
 * failed/unproven preview never renders the entry, and it is never presented as "no eligible target
 * account".
 */
internal fun routeReplacementEntryVisible(
    returnTo: TransactionDetailReturnTo?,
    wired: Boolean,
    preview: ImportRouteReplacementPreview?,
    graphGeneration: Generation?,
): Boolean = detailSubSurfaceEntriesVisible(returnTo).edit && wired && preview != null && graphGeneration != null

/** The observed owned/real ASSET leg of the preview (the fixed side of both approved shapes). */
internal fun ImportRouteReplacementPreview.observedAssetLeg() =
    legs.firstOrNull { leg -> leg.role == com.unifiedledger.application.ImportRouteReplacementPreviewLegRole.OWNED_REAL_ASSET }

/**
 * Whether the user's draft completes the preview's offer: a transfer needs exactly the missing
 * endpoint of a `CompleteOwnTransfer` offer, a linked refund needs the original expense of a
 * `LinkedRefund` offer. A draft of the other shape — or `None` — never completes.
 */
internal fun routeReplacementTargetComplete(
    offer: ImportRouteReplacementPreviewOffer,
    target: RouteReplacementTargetDraft,
): Boolean =
    when (offer) {
        is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer -> {
            val draft = target as? RouteReplacementTargetDraft.Transfer
            if (draft == null) {
                false
            } else if (offer.fixedFromAccountId != null) {
                // Money leaves the observed account: the user picks the destination, and it can
                // never be the observed account itself.
                draft.destinationAccountId != offer.fixedFromAccountId
            } else if (offer.fixedToAccountId != null) {
                draft.destinationAccountId != offer.fixedToAccountId
            } else {
                false
            }
        }
        is ImportRouteReplacementPreviewOffer.LinkedRefund -> target is RouteReplacementTargetDraft.LinkedRefund
    }

/**
 * D-372 batch 4: whether a background preview read may LAND. The detail payload and the preview are
 * two different reads; if the graph is switched between them, pairing a graph-A detail with a
 * graph-B preview would describe two different ledgers. The preview is therefore accepted only when
 * (a) its lease ran on the SAME generation the detail read ran on, and (b) that generation is still
 * the active one at landing time. Both halves are checked; neither substitutes for the other.
 */
internal fun routeReplacementPreviewReadAccepted(
    detailGeneration: Generation,
    leaseGeneration: Generation,
    stillCurrent: Boolean,
): Boolean = stillCurrent && leaseGeneration == detailGeneration

/**
 * D-372 batch 4: the success re-read's ATTEMPT seam. Any ordinary exception from the lease
 * machinery or the read itself answers `null` (the caller then dispatches the FAILED landing, so the
 * surface can never hang at “reading”); coroutine cancellation is rethrown untouched. `Error` is
 * deliberately not caught — the fail-loud ports keep their escape.
 */
internal fun <T> routeReplacementReadAttempt(block: () -> T): T? =
    try {
        block()
    } catch (failure: kotlinx.coroutines.CancellationException) {
        throw failure
    } catch (failure: Exception) {
        null
    }

/**
 * D-372 batch 4: whether the surface may offer an explicit READ-BACK retry.
 *
 * Why a read-back retry and NOT a commit-status re-check after a read-back failure:
 * - the receipt is already authoritative — the command DID land. The standalone resolver can only
 *   answer "matching receipt" (the same one) or a conflict, never re-read the detail, so it cannot
 *   repair a failed read-back;
 * - the reducer absorbs a repeated determinate result anyway (first-receipt dedupe), so a resolver
 *   check after a landed receipt would change nothing but would look like a control that works;
 * - the honest recovery is the SAME completeness-verified read (detail + histories + effective
 *   version) run again explicitly. This predicate is that retry's gate; the frozen request stays
 *   retained so its captured generation can bind the retry.
 */
internal fun routeReplacementReadbackRetryAllowed(state: P503AppState.RouteReplacement): Boolean =
    state.readbackFailed && state.receipt != null && !state.submitting && !state.submitUnknown

/**
 * Whether the surface may start a commit right now: an available preview, a completed target, no
 * commit in flight, no unresolved outcome, not stale, no read-back failure and no already-recorded
 * receipt. This is the reducer's gate AND the screen's disabled state, so the two can never agree.
 */
/**
 * D-372 batch 4: the monotonic READ-EPOCH mint for the asynchronous reads of ONE replacement
 * surface. Every options/candidate/refresh read stamps its landing with a strictly newer epoch, and
 * the reducer applies a landing only when it is not OLDER than the latest one already applied. That
 * is what keeps "latest request wins" true even when an older read finishes later, and it drops a
 * candidate page or a refresh that was started before a newer refresh reset the surface.
 */
internal class RouteReplacementReadEpochSequence {
    private var last = 0L

    /** Called on the UI thread only, one per read request. */
    fun next(): Long {
        last += 1L
        return last
    }
}

/** The eligible transfer accounts of the CURRENT options projection (empty when unavailable). */
internal fun routeReplacementEligibleTransferAccountIds(
    preview: ImportRouteReplacementPreview,
    options: RouteReplacementTargetOptions,
): Set<AccountId> {
    val observed =
        when (val offer = preview.offer) {
            is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer -> offer.fixedFromAccountId ?: offer.fixedToAccountId
            is ImportRouteReplacementPreviewOffer.LinkedRefund -> offer.destinationAccountId
        }
    return when (val choices = routeReplacementTransferChoices(preview, options, observed)) {
        RouteReplacementTransferChoices.Unavailable -> emptySet()
        is RouteReplacementTransferChoices.Available -> choices.accounts.map { it.accountId }.toSet()
    }
}

/** The eligible refundable originals of the CURRENT loaded candidate rows (display-filtered). */
internal fun routeReplacementEligibleOriginalIds(
    preview: ImportRouteReplacementPreview,
    rows: List<ManualRefundCandidate>,
): Set<TransactionId> = routeReplacementRefundCandidates(preview, rows).map { it.transactionId }.toSet()

/**
 * Whether the TRANSFER picker shows its "re-read the preview" escape: only when the eligible-account
 * projection read FAILED ([RouteReplacementTargetOptions.Unavailable]) and the surface is neither in
 * flight nor finished. The linked-refund shape has its own retry on the candidate footer, so this
 * must never be shown for it (and never as an account error for a refund).
 */
internal fun routeReplacementOptionsRefreshVisible(state: P503AppState.RouteReplacement): Boolean =
    state.preview?.offer is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer &&
        state.targetOptions == RouteReplacementTargetOptions.Unavailable &&
        !state.submitting &&
        !state.submitUnknown &&
        state.receipt == null

/**
 * Whether the surface may start a commit right now. Besides the state guards, the chosen target must
 * be a MEMBER of the set the user was actually shown: a transfer account from the loaded projection,
 * or an original expense from the loaded + capacity-filtered candidate rows. Membership is the ONE
 * authorization rule for both the confirm gate and the request builder, so a forged/stale draft can
 * never reach the commit port.
 */
internal fun routeReplacementCanConfirm(state: P503AppState.RouteReplacement): Boolean {
    val preview = state.preview ?: return false
    // A preview without a captured generation can never be submitted safely (fail-closed): the
    // confirm path has no active-generation fallback.
    if (state.graphGeneration == null) return false
    if (state.submitting || state.submitUnknown || state.stale || state.readbackFailed || state.receipt != null) return false
    return when (preview.offer) {
        is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer -> {
            if (state.targetOptions !is RouteReplacementTargetOptions.Loaded) return false
            val draft = state.target as? RouteReplacementTargetDraft.Transfer ?: return false
            draft.destinationAccountId in routeReplacementEligibleTransferAccountIds(preview, state.targetOptions)
        }
        is ImportRouteReplacementPreviewOffer.LinkedRefund -> {
            val draft = state.target as? RouteReplacementTargetDraft.LinkedRefund ?: return false
            draft.originalTransactionId in routeReplacementEligibleOriginalIds(preview, state.refundCandidates.rows)
        }
    }
}

/**
 * D-372 batch 4: the target-options READ seam — the reviewer's availability distinction.
 *
 * `null` from [query] (or a throwing/unwired read) is [RouteReplacementTargetOptions.Unavailable];
 * ONLY a successfully produced projection becomes [RouteReplacementTargetOptions.Loaded], even when
 * its account list is empty (a genuinely empty directory is a real answer, not a failed read).
 */
internal fun routeReplacementTargetOptionsFrom(
    wired: Boolean,
    query: () -> ManualTransferOptions?,
): RouteReplacementTargetOptions {
    if (!wired) return RouteReplacementTargetOptions.Unavailable
    val options =
        try {
            query()
        } catch (failure: kotlinx.coroutines.CancellationException) {
            throw failure
        } catch (failure: Exception) {
            return RouteReplacementTargetOptions.Unavailable
        }
    return options?.let { RouteReplacementTargetOptions.Loaded(it.ownedAssetAccounts) }
        ?: RouteReplacementTargetOptions.Unavailable
}

/**
 * The transfer picker's answer, which keeps the reviewer-required distinction:
 * [Available] with an EMPTY list means "the read succeeded and no eligible other account matches",
 * while [Unavailable] means the read did not produce a trustworthy projection at all. The screen
 * renders different copy for the two, so a failed options read can never masquerade as "none".
 */
internal sealed interface RouteReplacementTransferChoices {
    data class Available(
        val accounts: List<PaymentAccountOption>,
    ) : RouteReplacementTransferChoices

    data object Unavailable : RouteReplacementTransferChoices
}

/**
 * The same-currency transfer targets: the current owned/real/active ASSET projection filtered to the
 * fixed leg's exact currency (code AND precision) and excluding the observed account.
 */
internal fun routeReplacementTransferChoices(
    preview: ImportRouteReplacementPreview,
    options: RouteReplacementTargetOptions,
    observedAccountId: AccountId?,
): RouteReplacementTransferChoices {
    if (options !is RouteReplacementTargetOptions.Loaded) return RouteReplacementTransferChoices.Unavailable
    val leg = preview.observedAssetLeg() ?: return RouteReplacementTransferChoices.Unavailable
    return RouteReplacementTransferChoices.Available(
        options.accounts.filter { option ->
            option.currency.code == leg.currencyCode &&
                option.currency.precision == leg.currencyPrecision &&
                (observedAccountId == null || option.accountId != observedAccountId)
        },
    )
}

/**
 * The refundable-original candidates the linked-refund shape may offer: the RAW mixed-currency page
 * filtered to the fixed arrival leg's exact currency AND to a remaining capacity that still covers
 * the arrival amount. Both bounds are exact minor units; nothing is rounded, and the filter never
 * re-reads the ledger (the commit revalidates capacity inside its own transaction).
 */
internal fun routeReplacementRefundCandidates(
    preview: ImportRouteReplacementPreview,
    rows: List<ManualRefundCandidate>,
): List<ManualRefundCandidate> {
    val leg = preview.observedAssetLeg() ?: return emptyList()
    val arrivalMinor = leg.amountMinor
    if (arrivalMinor <= 0L) return emptyList()
    return rows.filter { candidate ->
        candidate.structuralCap.currency.code == leg.currencyCode &&
            candidate.structuralCap.currency.precision == leg.currencyPrecision &&
            candidate.remaining.minorUnits >= arrivalMinor
    }
}

/**
 * The empty/no-match line of the candidate section, honouring the bounded paging. While `hasMore`
 * is still true the page set is NOT exhaustive, so the copy must never claim there is no eligible
 * original anywhere: it says the loaded pages hold no match and offers 加载更多.
 */
internal fun routeReplacementRefundEmptyText(page: RouteReplacementRefundCandidatePage): String =
    when {
        page.loading -> ROUTE_REPLACEMENT_REFUND_LOADING_TEXT
        page.hasMore -> ROUTE_REPLACEMENT_REFUND_NO_MATCH_ON_LOADED_PAGES_TEXT
        else -> ROUTE_REPLACEMENT_REFUND_NO_MATCH_TEXT
    }

/**
 * Builds the ONE frozen request of an explicit confirmation. Returns `null` when the surface cannot
 * describe a legal target, INCLUDING when the target is not a MEMBER of the eligible set the user was
 * shown ([eligibleTransferAccountIds] / [eligibleRefundOriginalIds]). The same membership rule backs
 * the confirm gate ([routeReplacementCanConfirm]), so the request builder and the UI can never
 * disagree about what may be submitted.
 *
 * The frozen facts all come from the preview that the user saw: the source content hash, the route
 * sequence the creating confirmation authorized, the current version the CAS binds to, and the fixed
 * leg of the chosen shape. [createdAt] is the host's audit instant (a stored text) and never changes
 * afterwards — the request is immutable for its lifetime.
 */
internal fun importRouteReplacementRequest(
    ledgerId: LedgerId,
    requestId: ImportRequestId,
    preview: ImportRouteReplacementPreview,
    target: RouteReplacementTargetDraft,
    createdAt: String,
    eligibleTransferAccountIds: Set<AccountId>,
    eligibleRefundOriginalIds: Set<TransactionId>,
): ImportRouteReplacementRequest? {
    val routeTarget =
        when (val offer = preview.offer) {
            is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer -> {
                val draft = target as? RouteReplacementTargetDraft.Transfer ?: return null
                if (draft.destinationAccountId !in eligibleTransferAccountIds) return null
                val fixedFrom = offer.fixedFromAccountId
                val fixedTo = offer.fixedToAccountId
                // Exactly ONE side is fixed (the observed leg); the draft always names the other.
                if ((fixedFrom == null) == (fixedTo == null)) return null
                val from = fixedFrom ?: draft.destinationAccountId
                val to = fixedTo ?: draft.destinationAccountId
                if (from == to) return null
                ImportRouteReplacementTarget.CompleteOwnTransfer(fromAccountId = from, toAccountId = to)
            }
            is ImportRouteReplacementPreviewOffer.LinkedRefund -> {
                val draft = target as? RouteReplacementTargetDraft.LinkedRefund ?: return null
                if (draft.originalTransactionId !in eligibleRefundOriginalIds) return null
                ImportRouteReplacementTarget.LinkedRefund(
                    originalTransactionId = draft.originalTransactionId,
                    destinationAccountId = offer.destinationAccountId,
                )
            }
        }
    return ImportRouteReplacementRequest(
        identity = ImportRequestIdentity(ledgerId = ledgerId, requestId = requestId),
        candidateId = preview.candidateId,
        expectedContentHash = preview.expectedContentHash,
        expectedLatestRouteSequence = preview.latestRouteSequence,
        expectedCurrentVersionId = preview.currentVersionId,
        target = routeTarget,
        createdAt = createdAt,
    )
}

/**
 * The commit result of a LOST request, recovered from the standalone read-only resolver. A matching
 * receipt is the original success ([ImportRouteReplacementResult.NoChange], zero new entities); a
 * snapshot conflict is the stable identity conflict; `Absent`/`Unavailable` produce no result at all,
 * so the caller keeps the same request id and the manual re-check affordance (never a retry, never
 * a replay).
 */
internal fun routeReplacementResultFromResolution(
    request: ImportRouteReplacementRequest,
    resolution: ImportRouteReplacementCommitResolution,
): ImportRouteReplacementResult? =
    when (resolution) {
        is ImportRouteReplacementCommitResolution.MatchingReceipt ->
            ImportRouteReplacementResult.NoChange(
                receipt = resolution.receipt,
                reasonCode = com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_NO_CHANGE_REASON_CODE,
            )
        ImportRouteReplacementCommitResolution.SnapshotConflict ->
            ImportRouteReplacementResult.Rejected(SpineDiagnostics.requestIdentityConflict(request.identity.requestId))
        ImportRouteReplacementCommitResolution.Absent,
        ImportRouteReplacementCommitResolution.Unavailable,
        -> null
    }

/**
 * The landing event of one manual lost-commit re-check, resolved against the RETAINED request the
 * host froze at confirm time. A determinate hit lands as the existing result event (stamped with the
 * surface's transaction id + token); the resolver's `Absent`/`Unavailable` map to the still-unknown
 * marker on THIS surface's own enum. The request id is never re-minted here.
 */
internal fun routeReplacementRecheckEvent(
    transactionId: TransactionId,
    surfaceToken: Long,
    retained: ImportRouteReplacementRequest,
    resolve: (ImportRouteReplacementRequest) -> ImportRouteReplacementCommitResolution,
): P503UiEvent {
    val resolution = resolve(retained)
    return when (resolution) {
        is ImportRouteReplacementCommitResolution.MatchingReceipt ->
            P503UiEvent.RouteReplacementResult(
                transactionId = transactionId,
                surfaceToken = surfaceToken,
                result =
                    ImportRouteReplacementResult.NoChange(
                        receipt = resolution.receipt,
                        reasonCode = com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_NO_CHANGE_REASON_CODE,
                    ),
            )
        ImportRouteReplacementCommitResolution.SnapshotConflict ->
            P503UiEvent.RouteReplacementResult(
                transactionId = transactionId,
                surfaceToken = surfaceToken,
                result = ImportRouteReplacementResult.Rejected(SpineDiagnostics.requestIdentityConflict(retained.identity.requestId)),
            )
        ImportRouteReplacementCommitResolution.Absent ->
            P503UiEvent.RetryRouteReplacementStatusCheck(transactionId, surfaceToken, RouteReplacementCheckOutcome.ABSENT)
        ImportRouteReplacementCommitResolution.Unavailable ->
            P503UiEvent.RetryRouteReplacementStatusCheck(transactionId, surfaceToken, RouteReplacementCheckOutcome.UNAVAILABLE)
    }
}

/**
 * D-372 batch 4: the re-check landing when the check itself cannot run (resolver unwired, the
 * captured graph superseded, the store unreadable). It is deliberately NOT a "graph changed"/no-write
 * claim: the prior write MAY have landed, so this must stay the still-UNKNOWN marker — the request
 * is preserved and the surface remains re-checkable.
 */
internal fun routeReplacementUncheckableEvent(
    transactionId: TransactionId,
    surfaceToken: Long,
): P503UiEvent =
    P503UiEvent.RetryRouteReplacementStatusCheck(transactionId, surfaceToken, RouteReplacementCheckOutcome.UNAVAILABLE)

/**
 * The receipt of a determinate landing, `null` for every non-landing result. A helper so the host's
 * success re-read arms exactly on a landed replacement and never on a rejection/unknown.
 */
internal fun importRouteReplacementReceiptOf(result: ImportRouteReplacementResult): ImportRouteReplacementReceipt? =
    when (result) {
        is ImportRouteReplacementResult.Replaced -> result.receipt
        is ImportRouteReplacementResult.NoChange -> result.receipt
        is ImportRouteReplacementResult.Rejected -> null
    }

/**
 * Whether a success re-read may LAND: EVERY required read must have answered, and it must answer for
 * the exact transaction AFTER the replacement.
 *
 * - the detail must be a `Success` for this transaction;
 * - its current version must already BE the appended replacement version — that is the
 *   effective-state proof; a stale read (pre-replacement current version) or another transaction's
 *   payload is not a read-back;
 * - the version history must be a `Success` for the same transaction whose current pointer AND chain
 *   contain that version (a truncated chain is not a read-back);
 * - the annotation history read must have answered (a null read is "unavailable", never "empty").
 *
 * Any null/error/malformed/unavailable answer fails the whole verification, so the host keeps the
 * request + receipt and shows the read-only check state instead of landing a partially fresh detail.
 */
internal fun routeReplacementReadbackVerified(
    transactionId: TransactionId,
    expectedVersionId: TransactionVersionId,
    detail: TransactionDetailResult?,
    annotationHistory: List<TransactionAnnotationHistoryEntry>?,
    versionHistory: TransactionVersionHistoryResult?,
): Boolean {
    val detailSuccess = detail as? TransactionDetailResult.Success ?: return false
    if (detailSuccess.detail.transactionId != transactionId) return false
    if (detailSuccess.detail.currentVersionId != expectedVersionId) return false
    if (annotationHistory == null) return false
    val historySuccess = versionHistory as? TransactionVersionHistoryResult.Success ?: return false
    if (historySuccess.history.transactionId != transactionId) return false
    if (historySuccess.history.currentVersionId != expectedVersionId) return false
    return historySuccess.history.versions.any { version -> version.id == expectedVersionId }
}

// ---------------------------------------------------------------------------------------------
// Display copy. Every literal is frozen here so the screen holds no strings of its own and a test
// can pin the exact wording; none of them carries personal data.
// ---------------------------------------------------------------------------------------------

internal const val ROUTE_REPLACEMENT_TITLE: String = "路线替换"
internal const val ROUTE_REPLACEMENT_TRANSFER_TITLE: String = "改为转账"
internal const val ROUTE_REPLACEMENT_LINKED_REFUND_TITLE: String = "关联退款"
internal const val ROUTE_REPLACEMENT_CONFIRM_TEXT: String = "确认替换"
internal const val ROUTE_REPLACEMENT_SUBMITTING_TEXT: String = "正在提交…"
internal const val ROUTE_REPLACEMENT_UNKNOWN_TEXT: String = "提交结果未知，可手动核对；请勿重复提交"
internal const val ROUTE_REPLACEMENT_READBACK_TEXT: String = "已提交，正在读取最新详情…"
internal const val ROUTE_REPLACEMENT_READBACK_FAILED_TEXT: String = "提交已受理，但回读失败；请手动核对当前详情，勿重复提交"
internal const val ROUTE_REPLACEMENT_PREVIEW_UNAVAILABLE_TEXT: String = "当前已不满足替换条件"
internal const val ROUTE_REPLACEMENT_GRAPH_CHANGED_TEXT: String = "账本运行代已切换，本次提交未发出；请重新读取预览后再确认"
/** A typed, PROVEN no-write outcome (the runtime refused the lease before anything was sent). */
internal const val ROUTE_REPLACEMENT_NOT_SENT_TEXT: String = "本次提交未发出（账本尚未就绪），可重新读取预览后再确认"
internal const val ROUTE_REPLACEMENT_REFRESH_PREVIEW_TEXT: String = "重新读取预览"
internal const val ROUTE_REPLACEMENT_RECHECK_TEXT: String = "重新核对结果"
internal const val ROUTE_REPLACEMENT_RETRY_READBACK_TEXT: String = "重新读取详情"
internal const val ROUTE_REPLACEMENT_CLOSE_TEXT: String = "返回"
internal const val ROUTE_REPLACEMENT_TRANSFER_ACCOUNT_LABEL: String = "转入/转出账户（同币种、非观察账户）"
internal const val ROUTE_REPLACEMENT_TRANSFER_NO_ACCOUNT_TEXT: String = "当前没有同币种的其它可用账户"
internal const val ROUTE_REPLACEMENT_TRANSFER_OPTIONS_LOADING_TEXT: String = "正在读取可用账户…"
internal const val ROUTE_REPLACEMENT_TRANSFER_OPTIONS_UNAVAILABLE_TEXT: String = "可用账户读取失败，请重新读取预览"
internal const val ROUTE_REPLACEMENT_REFUND_ORIGINAL_LABEL: String = "选择原支出（同币种、剩余可退不少于本笔金额）"
internal const val ROUTE_REPLACEMENT_REFUND_NO_MATCH_TEXT: String = "没有符合条件的原支出"
internal const val ROUTE_REPLACEMENT_REFUND_NO_MATCH_ON_LOADED_PAGES_TEXT: String = "已加载的可退交易中没有符合条件的原支出，可继续加载"
internal const val ROUTE_REPLACEMENT_REFUND_MORE_TEXT: String = "加载更多原支出"
internal const val ROUTE_REPLACEMENT_REFUND_LOADING_TEXT: String = "正在读取可退交易…"
internal const val ROUTE_REPLACEMENT_REFUND_FAILED_TEXT: String = "可退交易读取失败，请重试"
internal const val ROUTE_REPLACEMENT_STALE_TEXT: String = "预览已过期，请重新读取预览后再确认"
internal const val ROUTE_REPLACEMENT_PREVIEW_DISPLAY_NOTE: String =
    "预览仅用于显示，不构成提交授权；提交时服务端会重新校验账户、分类与退款额度"

/** The surface title of the shape the preview offers. */
internal fun routeReplacementOfferTitle(preview: ImportRouteReplacementPreview): String =
    when (preview.offer) {
        is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer -> ROUTE_REPLACEMENT_TRANSFER_TITLE
        is ImportRouteReplacementPreviewOffer.LinkedRefund -> ROUTE_REPLACEMENT_LINKED_REFUND_TITLE
    }

/** The one-line description of the shape the preview offers. */
internal fun routeReplacementOfferDescription(preview: ImportRouteReplacementPreview): String =
    when (preview.offer) {
        is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer ->
            "把这条导入的收支补成自有账户之间的完整转账；已观察到的账户腿固定不变"
        is ImportRouteReplacementPreviewOffer.LinkedRefund ->
            "把这笔退款到账关联到原支出；到账账户腿固定不变，分类沿用原支出"
    }

/**
 * The FIXED side of the offered shape, as one display line: which account leg is frozen and at what
 * amount/currency. The account name comes from [accountNameOf] (the current catalog projection); an
 * unknown id falls back to the raw id — a name is never invented.
 */
internal fun routeReplacementFixedLegText(
    preview: ImportRouteReplacementPreview,
    accountNameOf: (AccountId) -> String,
): String {
    val leg = preview.observedAssetLeg() ?: return ""
    if (leg.currencyPrecision !in 0..18) return ""
    // The line shows the leg's MAGNITUDE (the direction is carried by 转出/转入/到账): the stored
    // minor units are signed, Long.MIN_VALUE cannot be negated and is never a display input.
    val magnitude =
        when {
            leg.amountMinor == Long.MIN_VALUE -> 0L
            leg.amountMinor < 0L -> -leg.amountMinor
            else -> leg.amountMinor
        }
    val amount = formatMinorUnits(magnitude, leg.currencyPrecision)
    return when (val offer = preview.offer) {
        is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer -> {
            val from = offer.fixedFromAccountId
            val to = offer.fixedToAccountId
            when {
                from != null -> "固定转出：${accountNameOf(from)} · $amount ${leg.currencyCode}"
                to != null -> "固定转入：${accountNameOf(to)} · $amount ${leg.currencyCode}"
                else -> ""
            }
        }
        is ImportRouteReplacementPreviewOffer.LinkedRefund ->
            "固定到账：${accountNameOf(offer.destinationAccountId)} · $amount ${leg.currencyCode}"
    }
}

/** One renderable line for any notice (or `null` when there is nothing to show). */
internal fun routeReplacementNoticeText(notice: RouteReplacementNotice?): String? =
    when (notice) {
        null -> null
        is RouteReplacementNotice.Rejected ->
            notice.detailCode?.let { "替换未通过：${notice.code}（$it）" } ?: "替换未通过：${notice.code}"
        is RouteReplacementNotice.Stale -> "$ROUTE_REPLACEMENT_STALE_TEXT（${notice.code}）"
        is RouteReplacementNotice.RequestIdentityConflict ->
            "该请求与已有记录不一致，请关闭后重新进入（${notice.requestId.value}）"
        RouteReplacementNotice.ReadbackFailed -> ROUTE_REPLACEMENT_READBACK_FAILED_TEXT
        RouteReplacementNotice.PreviewUnavailable -> ROUTE_REPLACEMENT_PREVIEW_UNAVAILABLE_TEXT
        RouteReplacementNotice.GraphChanged -> ROUTE_REPLACEMENT_GRAPH_CHANGED_TEXT
        RouteReplacementNotice.NotSent -> ROUTE_REPLACEMENT_NOT_SENT_TEXT
    }

/** The manual re-check's still-unknown line; `null` while nothing has resolved. */
internal fun routeReplacementCheckText(outcome: RouteReplacementCheckOutcome): String? =
    when (outcome) {
        RouteReplacementCheckOutcome.NONE -> null
        RouteReplacementCheckOutcome.ABSENT -> "尚未查到该请求的记录，结果仍未知；可再次核对"
        RouteReplacementCheckOutcome.UNAVAILABLE -> "核对读取失败，结果仍未知；可再次核对"
    }

/**
 * Whether a typed notice may be cleared by a new target choice. A read-back failure and a graph
 * change are POST-submit states and survive (the surface is not editing a request any more); every
 * pre-submit notice is cleared as soon as the user changes the choice.
 */
internal fun RouteReplacementNotice?.clearedForNewChoice(): RouteReplacementNotice? =
    when (this) {
        RouteReplacementNotice.ReadbackFailed,
        RouteReplacementNotice.GraphChanged,
        RouteReplacementNotice.NotSent,
        -> this
        else -> null
    }

/** The transaction id display of a linked-refund candidate choice (the opaque id, never a name). */
internal fun routeReplacementOriginalLabel(candidate: ManualRefundCandidate): String = refundCandidateRowText(candidate)

/** The available preview of a typed read, or null for every non-`Available` answer. */
internal fun ImportRouteReplacementPreviewResult.availablePreview(): ImportRouteReplacementPreview? =
    (this as? ImportRouteReplacementPreviewResult.Available)?.preview

/**
 * D-372 batch 4: the route-replacement manual re-check's own single-flight slot.
 *
 * It is deliberately NOT snapshot/Compose state (composition never renders it) and NOT the P7-05
 * coordinator's marker: a correction re-check and a replacement re-check are independent reads, so
 * neither may block the other. `@Volatile` keeps the acquire/release pair visible across the main
 * thread and the background resolve hop.
 */
internal class RouteReplacementRecheckFlight {
    @Volatile
    private var inFlight: Boolean = false

    /** Starts one re-check; returns false when one is already running (the duplicate is dropped). */
    fun tryAcquire(): Boolean {
        if (inFlight) return false
        inFlight = true
        return true
    }

    /** Releases the slot once the landing event has been dispatched. */
    fun release() {
        inFlight = false
    }
}
