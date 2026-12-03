package com.unifiedledger.data

import com.unifiedledger.application.IMPORT_ROUTE_NOT_AUTHORIZED_CANDIDATE_KINDS
import com.unifiedledger.application.ImportRefundRouting
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteRevisionCommitPort
import com.unifiedledger.application.ImportRouteRevisionRequest
import com.unifiedledger.application.ImportRouteRevisionResult
import com.unifiedledger.application.SPINE_ROUTE_NO_CHANGE_REASON_CODE
import com.unifiedledger.application.SpineDiagnostics
import com.unifiedledger.application.importRefundRouteGateViolated
import com.unifiedledger.application.importRouteDirectionMismatch
import com.unifiedledger.application.importRouteFactsValid
import com.unifiedledger.application.importRouteFundingNotAuthorized
import com.unifiedledger.application.importRouteSettlementProven
import com.unifiedledger.data.db.LedgerDatabase

/**
 * D-372: appends one route revision for an import candidate.
 *
 * The revision is the user's decision about where a record belongs; it never edits the candidate
 * kind or the source facts. Claim-first semantics match every other import owner: the first
 * request writes, an equivalent replay returns the original sequence without writing, and a typed
 * rejection rolls the claim back so the request id stays reusable.
 *
 * `import_request.operation` is still the coarse frozen enum, so a route request claims under
 * `confirm_candidate`: it is a candidate decision request, and replay is disambiguated by the route
 * table's own request id, never by the operation token. Widening the enum needs a rebuild of a
 * table with many children and is deferred to the slice that also touches those children.
 */
class SqlDelightImportRouteStore(
    private val database: LedgerDatabase,
) : ImportRouteRevisionCommitPort {
    private val refundRouting = SqlDelightImportRefundRouting(database)
    private val ordinaryAdmission = SqlDelightImportOrdinaryAdmission(database)

    override fun commitRouteOnce(request: ImportRouteRevisionRequest): ImportRouteRevisionResult =
        try {
            database.transactionWithResult {
                database.ledgerQueries.claimImportRequest(
                    request.identity.ledgerId.value,
                    request.identity.requestId.value,
                    "confirm_candidate",
                )
                if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) {
                    replayOrConflict(request)
                } else {
                    claimValidated(request)
                }
            }
        } catch (failure: RouteFailure) {
            failure.result
        }

    /**
     * The request id was already claimed. An equivalent replay returns the original sequence; a
     * request that names a different candidate or a different route shape is a typed conflict,
     * never a silent overwrite. The comparison covers every shape column, not just the kind, so a
     * second request under the same id that points the same kind at another account is a conflict
     * instead of a replay.
     */
    private fun replayOrConflict(request: ImportRouteRevisionRequest): ImportRouteRevisionResult {
        val existing =
            database.ledgerQueries
                .selectImportRouteRevisionByRequest(
                    request.identity.ledgerId.value,
                    request.identity.requestId.value,
                ).executeAsOneOrNull()
                ?: throw RouteFailure(
                    ImportRouteRevisionResult.Rejected(
                        SpineDiagnostics.requestIdentityConflict(request.identity.requestId),
                    ),
                )
        // `expectedLatestSequence` is a public nullable property declared in another module; Kotlin
        // cannot smart-cast such a property across the `||`, so bind a stable local first (the same
        // SMARTCAST_IMPOSSIBLE fix as the batch 2b store).
        val expectedLatestSequence = request.expectedLatestSequence
        val equivalent =
            existing.candidate_id == request.candidateId.value &&
                existing.route_kind == request.routeKind.storageValue &&
                existing.expected_content_hash == request.expectedContentHash &&
                existing.category_id == request.categoryId?.value &&
                existing.funding_account_id == request.fundingAccountId?.value &&
                existing.from_account_id == request.fromAccountId?.value &&
                existing.to_account_id == request.toAccountId?.value &&
                existing.original_transaction_id == request.originalTransactionId?.value &&
                existing.review_flags == request.reviewFlags &&
                // D-372 batch 2c: an observed-sequence expectation is part of the replayed shape.
                // A request without the expectation keeps the pre-2c replay compatibility.
                (
                    expectedLatestSequence == null ||
                        (existing.previous_sequence ?: 0L) == expectedLatestSequence.toLong()
                )
        if (!equivalent) {
            throw RouteFailure(
                ImportRouteRevisionResult.Rejected(
                    SpineDiagnostics.requestIdentityConflict(request.identity.requestId),
                ),
            )
        }
        return ImportRouteRevisionResult.NoChange(
            existing.sequence.toInt(),
            SPINE_ROUTE_NO_CHANGE_REASON_CODE,
        )
    }

    private fun claimValidated(request: ImportRouteRevisionRequest): ImportRouteRevisionResult {
        val state =
            database.ledgerQueries
                .selectImportCandidateCurrentStatus(
                    request.identity.ledgerId.value,
                    request.candidateId.value,
                ).executeAsOneOrNull()
                ?: throw RouteFailure(
                    ImportRouteRevisionResult.Rejected(
                        SpineDiagnostics.candidateNotFound(request.candidateId),
                    ),
                )
        // A route may still be appended for a pending candidate and for the legacy `incomplete`
        // state D-372 repairs; a confirmed or rejected candidate is already decided.
        if (state.status != "pending_confirmation" && state.status != "incomplete") {
            throw RouteFailure(
                ImportRouteRevisionResult.Rejected(
                    SpineDiagnostics.candidateNotPending(request.candidateId),
                ),
            )
        }
        // D-372 batch 2c: the credit and mixed funding shapes cannot be expressed by the four-kind
        // route vocabulary, so appending a route for them is refused with the same typed code the
        // confirmation gate uses. Refusing here keeps the route table free of revisions the confirm
        // gate would have to reject anyway, and blocks a caller that pre-dates the entry gate.
        if (state.candidate_kind in IMPORT_ROUTE_NOT_AUTHORIZED_CANDIDATE_KINDS) {
            throw RouteFailure(
                ImportRouteRevisionResult.Rejected(
                    SpineDiagnostics.routeNotAuthorized(request.candidateId),
                ),
            )
        }
        val source =
            database.ledgerQueries
                .selectImportSourceForCandidate(
                    request.identity.ledgerId.value,
                    request.candidateId.value,
                ).executeAsOneOrNull()
                ?: throw RouteFailure(
                    ImportRouteRevisionResult.Rejected(
                        SpineDiagnostics.referenceIntegrityViolation(request.candidateId),
                    ),
                )
        if (source.content_hash != request.expectedContentHash) {
            throw RouteFailure(
                ImportRouteRevisionResult.Rejected(
                    SpineDiagnostics.staleFingerprint(request.candidateId),
                ),
            )
        }
        // D-372 batch 2c: a no-funds source describes no money movement, so a route may never turn
        // it into a formal entry. Checked BEFORE the direction comparison so a row whose direction
        // token never mapped still answers with the funding verdict, not a direction code. It
        // shares the forbidden-kind verdict rather than the shape error: the funding shape is not
        // authorized, not merely malformed.
        if (importRouteFundingNotAuthorized(source.funding_state)) {
            throw RouteFailure(
                ImportRouteRevisionResult.Rejected(
                    SpineDiagnostics.routeNotAuthorized(request.candidateId),
                ),
            )
        }
        // D-372 item 2: the ledger effect follows the row's actual direction, so a route kind that
        // asserts the opposite direction is a contradiction, not a repair. A null token satisfies
        // no asserting kind and therefore fails closed here instead of reaching the formal factory.
        if (importRouteDirectionMismatch(request.routeKind, source.direction_token)) {
            throw RouteFailure(
                ImportRouteRevisionResult.Rejected(
                    SpineDiagnostics.routeDirectionMismatch(request.candidateId),
                ),
            )
        }
        // D-372 batch 3 bidirectional refund gate: only a parser-proven generic refund income
        // source may use a refund route, and only through its own fixed funding-rule provenance;
        // every other source (including the credit-refund variant and a legacy row whose raw
        // status happens to be `refund_settled`) may never use one.
        if (importRefundRouteGateViolated(
                request.routeKind,
                state.candidate_kind,
                source.status_token,
                source.funding_rule_id,
            )
        ) {
            throw RouteFailure(
                ImportRouteRevisionResult.Rejected(
                    SpineDiagnostics.routeNotAuthorized(request.candidateId),
                ),
            )
        }
        // A repair route only formalizes a row whose amount is a positive magnitude, whose
        // currency parses through the domain rules, whose occurrence time parses as an Instant,
        // and whose direction is an explicit in/out. Null is not the same as valid.
        if (!importRouteFactsValid(
                amountMinor = source.amount_minor,
                currencyCode = source.currency_code,
                currencyPrecision = source.currency_precision,
                occurredAt = source.occurred_at,
                directionToken = source.direction_token,
            )
        ) {
            throw RouteFailure(
                ImportRouteRevisionResult.Rejected(
                    SpineDiagnostics.routeShapeInvalid(request.candidateId),
                ),
            )
        }
        // The funding state relay alone is never settlement evidence; a generic refund source
        // proves settlement through its authorized refund route, every other row through a
        // positive provider status token. A closed or unknown token fails closed.
        if (!importRouteSettlementProven(
                request.routeKind,
                state.candidate_kind,
                source.status_token,
                source.funding_rule_id,
            )
        ) {
            throw RouteFailure(
                ImportRouteRevisionResult.Rejected(
                    SpineDiagnostics.routeNotAuthorized(request.candidateId),
                ),
            )
        }
        // D-372 batch 3 C1: a refund route is bound to the SAME transaction-derived relation the
        // confirmation will re-derive. The revision table is append-only, so a wrong original must
        // never be persisted as a route the user would then have to "repair" with a second
        // revision. The same preview also stops the explicit fallback route from bypassing a
        // unique valid original (fallback is authorized only for zero/multiple trusted originals;
        // a unique-but-invalid original stays blocked for review instead of degrading).
        if (request.routeKind == ImportRouteKind.REFUND_RECEIPT ||
            request.routeKind == ImportRouteKind.REFUND_FALLBACK_INCOME
        ) {
            when (val preview = refundRouting.readForCandidate(request.identity.ledgerId, request.candidateId)) {
                is ImportRefundRouting.Linked -> {
                    val destination = request.fundingAccountId?.value
                    if (request.routeKind != ImportRouteKind.REFUND_RECEIPT ||
                        request.originalTransactionId?.value != preview.originalTransactionId ||
                        destination == null ||
                        refundRouting.linkedRefundDestinationCurrency(request.identity.ledgerId, preview.originalTransactionId, destination) == null
                    ) {
                        throw RouteFailure(
                            ImportRouteRevisionResult.Rejected(
                                SpineDiagnostics.routeNotAuthorized(request.candidateId),
                            ),
                        )
                    }
                }
                is ImportRefundRouting.Unlinked ->
                    if (request.routeKind != ImportRouteKind.REFUND_FALLBACK_INCOME) {
                        throw RouteFailure(
                            ImportRouteRevisionResult.Rejected(
                                SpineDiagnostics.routeNotAuthorized(request.candidateId),
                            ),
                        )
                    }
                is ImportRefundRouting.Blocked,
                null,
                ->
                    throw RouteFailure(
                        ImportRouteRevisionResult.Rejected(
                            SpineDiagnostics.routeNotAuthorized(request.candidateId),
                        ),
                    )
            }
        }
        // D-143 / D-372: an explicit ordinary route (and the explicit refund fallback) may only
        // select an account the CURRENT persisted catalog still admits — active, owned, real
        // ASSET. The injected catalog is never proof. The same shared decision runs inside the
        // confirmation transaction; a rejection here rolls the claim back with no revision.
        if (request.routeKind == ImportRouteKind.ORDINARY_EXPENSE ||
            request.routeKind == ImportRouteKind.ORDINARY_INCOME ||
            request.routeKind == ImportRouteKind.REFUND_FALLBACK_INCOME
        ) {
            val fundingAccount = request.fundingAccountId?.value
            if (fundingAccount == null ||
                ordinaryAdmission.decide(
                    request.identity.ledgerId,
                    request.candidateId,
                    source.source_id,
                    state.candidate_kind,
                    source.status_token,
                    fundingAccount,
                    fallback = request.routeKind == ImportRouteKind.REFUND_FALLBACK_INCOME,
                ) == SqlDelightImportOrdinaryAdmission.Decision.REJECTED
            ) {
                throw RouteFailure(
                    ImportRouteRevisionResult.Rejected(
                        SpineDiagnostics.routeNotAuthorized(request.candidateId),
                    ),
                )
            }
        }
        val latest =
            database.ledgerQueries
                .selectImportLatestRouteRevision(
                    request.identity.ledgerId.value,
                    request.candidateId.value,
                ).executeAsOneOrNull()
        // D-372 batch 2c: an atomic observed-sequence gate. A caller whose detail still showed no
        // route (expected 0) cannot append a second revision after another attempt already landed
        // one; the typed stale rejection rolls the claim back with zero writes.
        request.expectedLatestSequence?.let { expected ->
            // Compare in the stored Long domain: never narrow the sequence to make the check pass.
            val current = latest?.sequence ?: 0L
            if (current != expected.toLong()) {
                throw RouteFailure(
                    ImportRouteRevisionResult.Rejected(
                        SpineDiagnostics.routeSequenceStale(request.candidateId),
                    ),
                )
            }
        }
        val sequence = (latest?.sequence ?: 0L) + 1L
        database.ledgerQueries.insertImportRouteRevision(
            request.identity.ledgerId.value,
            request.candidateId.value,
            sequence,
            request.identity.requestId.value,
            latest?.sequence,
            request.routeKind.storageValue,
            request.expectedContentHash,
            request.categoryId?.value,
            request.fundingAccountId?.value,
            request.fromAccountId?.value,
            request.toAccountId?.value,
            request.originalTransactionId?.value,
            request.reviewFlags,
            request.createdAt,
        )
        return ImportRouteRevisionResult.Accepted(sequence.toInt())
    }
}

/** Rolls the transaction back while carrying the typed result out. */
private class RouteFailure(
    val result: ImportRouteRevisionResult,
) : RuntimeException()
