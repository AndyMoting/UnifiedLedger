package com.unifiedledger.application

import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId

/**
 * D-372 route revision: the user's appended decision about where an imported record belongs.
 *
 * A route revision never edits the source facts or the candidate kind. It is an append-only
 * statement that this candidate should be formalized as a specific business shape, which is what
 * lets a semantic gap (a transfer with a missing leg, an unrecognised settled type) become an
 * ordinary income/expense without deleting the original evidence.
 */
enum class ImportRouteKind(
    val storageValue: String,
) {
    ORDINARY_EXPENSE("ordinary_expense"),
    ORDINARY_INCOME("ordinary_income"),
    ACCOUNT_TRANSFER("account_transfer"),
    REFUND_FALLBACK_INCOME("refund_fallback_income"),
    ;

    companion object {
        fun fromStorage(value: String?): ImportRouteKind? = entries.firstOrNull { it.storageValue == value }
    }
}

/**
 * One appended route decision. The shape carries exactly the fields its [routeKind] needs and no
 * others, mirroring the table's CHECK; [ImportRouteShapeValid] is the single predicate both the
 * application and the store rely on.
 */
data class ImportRouteRevisionRequest(
    val identity: ImportRequestIdentity,
    val candidateId: ImportCandidateId,
    val expectedContentHash: String,
    val routeKind: ImportRouteKind,
    val categoryId: CategoryId? = null,
    val fundingAccountId: AccountId? = null,
    val fromAccountId: AccountId? = null,
    val toAccountId: AccountId? = null,
    /** Free-form review markers (for example an externalized-transfer flag); never identity. */
    val reviewFlags: String? = null,
    val createdAt: String,
)

/** True when the fields present are exactly the ones [kind] requires. */
fun importRouteShapeValid(
    kind: ImportRouteKind,
    categoryId: CategoryId?,
    fundingAccountId: AccountId?,
    fromAccountId: AccountId?,
    toAccountId: AccountId?,
): Boolean =
    when (kind) {
        // A refund fallback is an ordinary income at the ledger level: it carries the income
        // category and the destination account, and deliberately no original-transaction link.
        ImportRouteKind.ORDINARY_EXPENSE,
        ImportRouteKind.ORDINARY_INCOME,
        ImportRouteKind.REFUND_FALLBACK_INCOME,
        -> categoryId != null && fundingAccountId != null && fromAccountId == null && toAccountId == null

        ImportRouteKind.ACCOUNT_TRANSFER ->
            categoryId == null && fundingAccountId == null && fromAccountId != null && toAccountId != null
    }

/**
 * The source direction a route kind asserts, or null when the kind is direction-neutral.
 *
 * D-372: the ledger effect follows the row's actual direction, so an expense route is only
 * meaningful on an outbound row and an income route only on an inbound one. A transfer names both
 * legs of one event, so either direction token describes it and it carries no assertion.
 */
fun importRouteRequiredDirection(kind: ImportRouteKind): String? =
    when (kind) {
        ImportRouteKind.ORDINARY_EXPENSE -> "out"
        ImportRouteKind.ORDINARY_INCOME,
        ImportRouteKind.REFUND_FALLBACK_INCOME,
        -> "in"
        ImportRouteKind.ACCOUNT_TRANSFER -> null
    }

/**
 * True when [kind] asserts a direction the source row does not have. A null token cannot satisfy
 * an asserting kind, so it fails closed; an unknown or neutral kind asserts nothing and is left to
 * the shape gates.
 */
fun importRouteDirectionMismatch(
    kind: ImportRouteKind?,
    directionToken: String?,
): Boolean {
    val required = kind?.let(::importRouteRequiredDirection) ?: return false
    return directionToken != required
}

/** The decision shape a stored route authorizes during confirmation. */
sealed interface ImportRouteDecisionShape {
    data class Ordinary(
        val categoryId: CategoryId,
        val fundingAccountId: AccountId,
    ) : ImportRouteDecisionShape

    data class Transfer(
        val fromAccountId: AccountId,
        val toAccountId: AccountId,
    ) : ImportRouteDecisionShape
}

/**
 * Maps a route kind plus the stored route's string columns to the decision shape it authorizes.
 * Returns null for a route kind this build cannot confirm yet, so the caller rejects instead of
 * guessing.
 */
fun importRouteDecisionShape(
    kind: ImportRouteKind,
    categoryId: String?,
    fundingAccountId: String?,
    fromAccountId: String?,
    toAccountId: String?,
): ImportRouteDecisionShape? =
    when (kind) {
        ImportRouteKind.ORDINARY_EXPENSE,
        ImportRouteKind.ORDINARY_INCOME,
        ImportRouteKind.REFUND_FALLBACK_INCOME,
        ->
            if (categoryId != null && fundingAccountId != null) {
                ImportRouteDecisionShape.Ordinary(CategoryId(categoryId), AccountId(fundingAccountId))
            } else {
                null
            }

        ImportRouteKind.ACCOUNT_TRANSFER ->
            if (fromAccountId != null && toAccountId != null) {
                ImportRouteDecisionShape.Transfer(AccountId(fromAccountId), AccountId(toAccountId))
            } else {
                null
            }
    }

sealed interface ImportRouteRevisionResult {
    /** First acceptance: the revision was appended at [sequence]. */
    data class Accepted(
        val sequence: Int,
    ) : ImportRouteRevisionResult

    /** Equivalent replay of an already-accepted request: nothing new was written. */
    data class NoChange(
        val sequence: Int,
        val reasonCode: String,
    ) : ImportRouteRevisionResult

    data class Rejected(
        val diagnostic: ImportDiagnostic,
    ) : ImportRouteRevisionResult
}

/**
 * Appends one route revision. Implementations claim the request first, resolve the next sequence
 * inside the same transaction (never pre-computed by the caller), validate the source hash, the
 * route shape and the source direction the kind asserts ([importRouteDirectionMismatch]), and
 * leave zero residue on rejection so the request id stays reusable.
 */
fun interface ImportRouteRevisionCommitPort {
    fun commitRouteOnce(request: ImportRouteRevisionRequest): ImportRouteRevisionResult
}

const val SPINE_ROUTE_NO_CHANGE_REASON_CODE = "equivalent_replay"

class ReplaceImportCandidateRoute(
    private val commitPort: ImportRouteRevisionCommitPort,
) {
    fun execute(request: ImportRouteRevisionRequest): ImportRouteRevisionResult {
        if (!importRouteShapeValid(request.routeKind, request.categoryId, request.fundingAccountId, request.fromAccountId, request.toAccountId)) {
            return ImportRouteRevisionResult.Rejected(SpineDiagnostics.routeShapeInvalid(request.candidateId))
        }
        return commitPort.commitRouteOnce(request)
    }
}
