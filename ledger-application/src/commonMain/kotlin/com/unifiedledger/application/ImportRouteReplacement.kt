package com.unifiedledger.application

import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.PostingSetId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId

/**
 * D-372 batch 4: the two ONE-WAY replacements the approved scope allows after an import has been
 * booked. A plain ordinary asset entry may be completed into a self-owned asset transfer, and an
 * explicit refund-fallback income may be relinked to the eligible original expense the user picks.
 * The reverse directions are not part of this batch, so nothing here turns a transfer back into an
 * ordinary entry or a linked refund back into fallback income.
 *
 * The source facts, the confirmation history and the original transaction id are never rewritten:
 * one new formal version is appended to the SAME transaction, and the user's decision lands as one
 * appended route revision. Only this command may pair-update the transaction's `kind` /
 * `canonical_kind`; ordinary field correction continues to forbid a kind change.
 */
sealed interface ImportRouteReplacementTarget {
    /** The route revision kind this target appends (the frozen `route_kind` storage token). */
    val routeKindStorage: String

    /**
     * Ordinary real asset entry -> complete self-owned asset transfer. The direction-matched leg
     * is the transaction's existing real asset leg and must stay economically unchanged; the other
     * leg is the user's chosen own real asset account.
     */
    data class CompleteOwnTransfer(
        val fromAccountId: AccountId,
        val toAccountId: AccountId,
    ) : ImportRouteReplacementTarget {
        override val routeKindStorage: String get() = IMPORT_ROUTE_REPLACEMENT_TRANSFER_ROUTE_KIND
    }

    /**
     * Refund-fallback income -> linked `REFUND_RECEIPT` against one user-selected original expense.
     * The destination account must be the income's own current real asset leg, so the arrival leg
     * keeps its balance effect; the inherited expense category comes from the original, never from
     * the caller and never from the route revision (that row stores no category).
     */
    data class LinkedRefund(
        val originalTransactionId: TransactionId,
        val destinationAccountId: AccountId,
    ) : ImportRouteReplacementTarget {
        override val routeKindStorage: String get() = IMPORT_ROUTE_REPLACEMENT_REFUND_ROUTE_KIND
    }
}

/**
 * The frozen storage token of the transfer route revision. The route vocabulary keeps ONE
 * definition point in [ImportRouteKind], so a merge that adds a kind cannot silently drift from
 * the value this writer stores.
 */
val IMPORT_ROUTE_REPLACEMENT_TRANSFER_ROUTE_KIND: String = ImportRouteKind.ACCOUNT_TRANSFER.storageValue

/**
 * The frozen storage token of the linked-refund route revision (category NULL shape). Batch 3
 * adds [ImportRouteKind.REFUND_RECEIPT]; the route owner is the merge prerequisite for this file.
 */
val IMPORT_ROUTE_REPLACEMENT_REFUND_ROUTE_KIND: String = ImportRouteKind.REFUND_RECEIPT.storageValue

/** The one route kind an ordinary -> linked-refund replacement may start from. */
val IMPORT_ROUTE_REPLACEMENT_FALLBACK_SOURCE_ROUTE_KIND: String = ImportRouteKind.REFUND_FALLBACK_INCOME.storageValue

/** Replay reason code shared with the other append-and-replay owners. */
const val IMPORT_ROUTE_REPLACEMENT_NO_CHANGE_REASON_CODE: String = "equivalent_replay"

/**
 * D-372 batch 4 product scope, enforced by the SERVER: only the two provider formats whose
 * loose-routing semantics this plan approved may be route-replaced or field-corrected after
 * import. CMB/CCB keep their current parser/admission behaviour and a pre-session or
 * unverified-history source has no trusted format at all, so both are refused instead of
 * relying on the UI to hide the entry. The ledger-scoped `import_session` row proves the
 * format; a format string is never inferred from the parser rule.
 *
 * The batch-4 field-correction owner shares this SAME set instead of defining a second one.
 */
val IMPORT_D372_SESSION_FORMATS: Set<String> = setOf("wechat-xlsx", "alipay-csv")

/** True only for a trusted, session-proven D-372 provider format. A null format fails closed. */
fun importD372SessionFormatAllowed(formatId: String?): Boolean =
    formatId != null && formatId in IMPORT_D372_SESSION_FORMATS

/**
 * One authorized route replacement. Everything the replay must compare is frozen here: the source
 * content hash, the latest route sequence the caller observed (0 = no route), the current version
 * the version CAS is bound to, the complete target shape and the command audit time.
 *
 * This command authorizes ONLY the route shape change. It carries deliberately no `occurredAt`,
 * no amount, no note and no `statisticsAt`: the appended version copies the observed current
 * version's occurred_at, effective_at, note and statistics_at verbatim, so a route replacement can
 * never smuggle in a field modification (D-372 plan line 138).
 */
data class ImportRouteReplacementRequest(
    val identity: ImportRequestIdentity,
    val candidateId: ImportCandidateId,
    val expectedContentHash: String,
    val expectedLatestRouteSequence: Int,
    val expectedCurrentVersionId: TransactionVersionId,
    val target: ImportRouteReplacementTarget,
    val createdAt: String,
)

/** Fresh ids of one replacement: one appended version and its two-posting set. */
data class ImportRouteReplacementIds(
    val versionId: TransactionVersionId,
    val postingSetId: PostingSetId,
    val postingIds: List<PostingId>,
)

fun interface ImportRouteReplacementIdSource {
    fun next(): ImportRouteReplacementIds
}

/** The receipt of one accepted (or replayed) replacement. */
data class ImportRouteReplacementReceipt(
    val requestId: ImportRequestId,
    val candidateId: ImportCandidateId,
    val transactionId: TransactionId,
    val versionId: TransactionVersionId,
    val routeSequence: Int,
    val routeKindStorage: String,
)

sealed interface ImportRouteReplacementResult {
    /** First acceptance: the version and the route revision were appended together. */
    data class Replaced(
        val receipt: ImportRouteReplacementReceipt,
    ) : ImportRouteReplacementResult

    /** Equivalent replay of an already-accepted request: the first version/route is returned. */
    data class NoChange(
        val receipt: ImportRouteReplacementReceipt,
        val reasonCode: String,
    ) : ImportRouteReplacementResult

    /**
     * Typed rejection with zero writes. [detailCode] carries the underlying code for the cases
     * whose cause is a shared owner (the D-113 reconciliation pass, the effective-refund read), so
     * the caller can distinguish "capacity unavailable" from "the leg chain is ambiguous" without
     * inventing a second diagnostic registry.
     */
    data class Rejected(
        val diagnostic: ImportDiagnostic,
        val detailCode: String? = null,
    ) : ImportRouteReplacementResult
}

/**
 * Commits one route replacement atomically. Implementations claim the request id first (the same
 * request id replays to its first version and route; a changed request under that id is a typed
 * conflict), validate the frozen snapshot inside the claim transaction, append exactly one
 * version + posting set and one route revision, pair-update `kind`/`canonical_kind`, run the
 * shared D-113 invalidation/inheritance composition, and write the command item/result/receipt.
 * Any rejection rolls the whole transaction back so the request id stays reusable.
 *
 * The caller deliberately supplies no catalog snapshot: D-143 V-2 requires the write transaction
 * to re-read the current authoritative catalog itself, so a stale preview cannot admit an
 * inactive/deleted/mismatched account or category. The [ImportRouteReplacementTarget] names only
 * ids; the port decides admissibility against the database it is writing.
 */
fun interface ImportRouteReplacementCommitPort {
    fun commitOnce(
        request: ImportRouteReplacementRequest,
        allocateIds: () -> ImportRouteReplacementIds,
    ): ImportRouteReplacementResult
}

/**
 * The application entry point. It only rejects malformed requests synchronously; every fact about
 * the stored import AND the account/category admissibility is re-read inside the commit
 * transaction by the port.
 */
class ReplaceConfirmedImportRoute(
    private val commitPort: ImportRouteReplacementCommitPort,
) {
    fun execute(
        request: ImportRouteReplacementRequest,
        allocateIds: () -> ImportRouteReplacementIds,
    ): ImportRouteReplacementResult {
        validateImportRouteReplacementRequest(request)?.let {
            return ImportRouteReplacementResult.Rejected(it)
        }
        return commitPort.commitOnce(request, allocateIds)
    }
}

/** Synchronous shape validation; the stored facts are validated again inside the transaction. */
fun validateImportRouteReplacementRequest(request: ImportRouteReplacementRequest): ImportDiagnostic? {
    fun invalid(): ImportDiagnostic = RouteReplacementDiagnostics.shapeInvalid(request.candidateId)
    if (request.identity.ledgerId.value.isEmpty() || request.identity.requestId.value.isEmpty()) return invalid()
    if (request.candidateId.value.isEmpty()) return invalid()
    if (request.expectedContentHash.isEmpty()) return invalid()
    if (request.expectedLatestRouteSequence < 0) return invalid()
    if (request.expectedLatestRouteSequence == Int.MAX_VALUE) return invalid()
    if (request.expectedCurrentVersionId.value.isEmpty()) return invalid()
    if (request.createdAt.isEmpty()) return invalid()
    when (val target = request.target) {
        is ImportRouteReplacementTarget.CompleteOwnTransfer -> {
            if (target.fromAccountId.value.isEmpty() || target.toAccountId.value.isEmpty()) return invalid()
            if (target.fromAccountId == target.toAccountId) return invalid()
        }
        is ImportRouteReplacementTarget.LinkedRefund -> {
            if (target.originalTransactionId.value.isEmpty()) return invalid()
            if (target.destinationAccountId.value.isEmpty()) return invalid()
        }
    }
    return null
}

/**
 * The route-replacement diagnostic registry. It deliberately reuses the frozen spine codes where
 * the meaning is identical (request identity conflict, stale source hash) and adds only the codes
 * this batch needs. No existing code changes meaning.
 */
object RouteReplacementDiagnostics {
    private fun record(
        code: String,
        severity: String,
        candidateId: ImportCandidateId,
    ): ImportDiagnostic =
        ImportDiagnosticRecord(
            code = code,
            severity = severity,
            scope = "candidate",
            location = ImportDiagnosticLocation(null, null, null, candidateId),
        )

    /** The request itself is malformed (missing/blank ids, negative or saturated route sequence). */
    fun shapeInvalid(candidateId: ImportCandidateId): ImportDiagnostic =
        record("SPINE_ROUTE_REPLACEMENT_SHAPE_INVALID", "invalid", candidateId)

    /** The transaction is not an import-created ordinary/fallback entry, or carries a dependency. */
    fun notAuthorized(candidateId: ImportCandidateId): ImportDiagnostic =
        record("SPINE_ROUTE_REPLACEMENT_NOT_AUTHORIZED", "invalid", candidateId)

    /** The user's chosen target shape cannot be realized (accounts, direction, category, amount). */
    fun targetInvalid(candidateId: ImportCandidateId): ImportDiagnostic =
        record("SPINE_ROUTE_REPLACEMENT_TARGET_INVALID", "invalid", candidateId)

    /** The selected original expense is not currently effective/structurally refundable. */
    fun originalInvalid(candidateId: ImportCandidateId): ImportDiagnostic =
        record("SPINE_ROUTE_REPLACEMENT_ORIGINAL_INVALID", "invalid", candidateId)

    /** The linked refund would exceed the original's remaining refundable capacity. */
    fun capacityExceeded(candidateId: ImportCandidateId): ImportDiagnostic =
        record("SPINE_ROUTE_REPLACEMENT_CAPACITY_EXCEEDED", "invalid", candidateId)

    /** The frozen expected current version already lost the race; the whole command wrote nothing. */
    fun currentVersionStale(candidateId: ImportCandidateId): ImportDiagnostic =
        record("SPINE_ROUTE_REPLACEMENT_STALE_CURRENT_VERSION", "stale", candidateId)

    /** The caller observed a different latest route revision than the stored one. */
    fun routeStale(candidateId: ImportCandidateId): ImportDiagnostic =
        record("SPINE_ROUTE_REPLACEMENT_ROUTE_STALE", "stale", candidateId)

    /** A database constraint or guard aborted the write; the transaction rolled back in full. */
    fun constraintViolation(candidateId: ImportCandidateId): ImportDiagnostic =
        record("SPINE_ROUTE_REPLACEMENT_CONSTRAINT_VIOLATION", "conflict", candidateId)

    /** The shared D-113 invalidation/inheritance pass rejected the leg rewrite; zero writes. */
    fun reconciliationRejected(candidateId: ImportCandidateId): ImportDiagnostic =
        record("SPINE_ROUTE_REPLACEMENT_RECONCILIATION_REJECTED", "conflict", candidateId)
}

/**
 * Deterministic fingerprint of the frozen request snapshot. Length-prefixed fields keep the value
 * injective for arbitrary id text; it is not a secret and not a second identity, only the
 * `import_command_request.request_fingerprint` replay guard.
 */
fun importRouteReplacementFingerprint(request: ImportRouteReplacementRequest): String =
    buildString {
        append("import-route-replacement/1")
        append(fingerprintField(request.identity.ledgerId.value))
        append(fingerprintField(request.identity.requestId.value))
        append(fingerprintField(request.candidateId.value))
        append(fingerprintField(request.expectedContentHash))
        append(fingerprintField(request.expectedLatestRouteSequence.toString()))
        append(fingerprintField(request.expectedCurrentVersionId.value))
        append(fingerprintField(request.target.routeKindStorage))
        when (val target = request.target) {
            is ImportRouteReplacementTarget.CompleteOwnTransfer -> {
                append(fingerprintField(target.fromAccountId.value))
                append(fingerprintField(target.toAccountId.value))
                append(fingerprintField(null))
            }
            is ImportRouteReplacementTarget.LinkedRefund -> {
                append(fingerprintField(target.originalTransactionId.value))
                append(fingerprintField(target.destinationAccountId.value))
                append(fingerprintField(null))
            }
        }
        append(fingerprintField(request.createdAt))
    }

/** Length-prefixed field so the fingerprint stays injective for arbitrary id text. */
private fun fingerprintField(value: String?): String =
    if (value == null) {
        "|-1:"
    } else {
        "|${value.length}:$value"
    }
