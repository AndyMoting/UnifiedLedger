package com.unifiedledger.data

import com.unifiedledger.application.ImportRouteRevisionCommitPort
import com.unifiedledger.application.ImportRouteRevisionRequest
import com.unifiedledger.application.ImportRouteRevisionResult
import com.unifiedledger.application.SPINE_ROUTE_NO_CHANGE_REASON_CODE
import com.unifiedledger.application.SpineDiagnostics
import com.unifiedledger.application.importRouteDirectionMismatch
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
        val equivalent =
            existing.candidate_id == request.candidateId.value &&
                existing.route_kind == request.routeKind.storageValue &&
                existing.expected_content_hash == request.expectedContentHash &&
                existing.category_id == request.categoryId?.value &&
                existing.funding_account_id == request.fundingAccountId?.value &&
                existing.from_account_id == request.fromAccountId?.value &&
                existing.to_account_id == request.toAccountId?.value &&
                existing.review_flags == request.reviewFlags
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
        val latest =
            database.ledgerQueries
                .selectImportLatestRouteRevision(
                    request.identity.ledgerId.value,
                    request.candidateId.value,
                ).executeAsOneOrNull()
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
