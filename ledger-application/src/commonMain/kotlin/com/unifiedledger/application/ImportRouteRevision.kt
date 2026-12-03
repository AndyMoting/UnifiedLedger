package com.unifiedledger.application

import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.TransactionId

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
    REFUND_RECEIPT("refund_receipt"),
    REFUND_FALLBACK_INCOME("refund_fallback_income"),
    ;

    companion object {
        fun fromStorage(value: String?): ImportRouteKind? = entries.firstOrNull { it.storageValue == value }
    }
}

/** True for the two route kinds a `refund_settled` source is allowed to confirm through. */
fun importRouteKindIsRefund(kind: ImportRouteKind?): Boolean = kind == ImportRouteKind.REFUND_RECEIPT || kind == ImportRouteKind.REFUND_FALLBACK_INCOME

/**
 * D-372 batch 3: the fixed funding-rule provenance of a parser-produced generic refund income
 * source. The status token alone is NOT a discriminator (a legacy unrecognized WeChat status can
 * land as `refund_settled` verbatim, and a credit refund variant also stores it), so the kind,
 * token and rule must all agree before the refund route vocabulary unlocks.
 */
const val IMPORT_FUNDING_RULE_REFUND_ALIPAY = "alipay-asset-refund-income-v1"
const val IMPORT_FUNDING_RULE_REFUND_WECHAT = "wechat-refund-income-v1"
val IMPORT_REFUND_INCOME_FUNDING_RULES: Set<String> =
    setOf(IMPORT_FUNDING_RULE_REFUND_ALIPAY, IMPORT_FUNDING_RULE_REFUND_WECHAT)

/** True only for a parser-produced generic asset-refund income candidate. */
fun importSourceIsGenericRefundIncome(
    candidateKind: String?,
    statusToken: String?,
    fundingRuleId: String?,
): Boolean =
    candidateKind == "ordinary_flow" &&
        statusToken == IMPORT_REFUND_SETTLED_STATUS_TOKEN &&
        fundingRuleId in IMPORT_REFUND_INCOME_FUNDING_RULES

/**
 * D-372 batch 3 bidirectional refund gate: a generic refund source may ONLY use a refund route,
 * and every other source may NEVER use one. The same predicate runs at append and at confirmation.
 */
fun importRefundRouteGateViolated(
    kind: ImportRouteKind?,
    candidateKind: String?,
    statusToken: String?,
    fundingRuleId: String?,
): Boolean =
    importRouteKindIsRefund(kind) !=
        importSourceIsGenericRefundIncome(candidateKind, statusToken, fundingRuleId)

/**
 * Settlement proof for a routed confirmation. A generic refund source proves settlement through
 * its refund route; every other row keeps the frozen positive-status proof (a `refund_settled`
 * token is never accepted there, and the bidirectional gate has already refused a refund route).
 */
fun importRouteSettlementProven(
    kind: ImportRouteKind?,
    candidateKind: String?,
    statusToken: String?,
    fundingRuleId: String?,
): Boolean =
    if (importSourceIsGenericRefundIncome(candidateKind, statusToken, fundingRuleId)) {
        importRouteKindIsRefund(kind)
    } else {
        !importRouteKindIsRefund(kind) && importRouteStatusProvesSettlement(statusToken)
    }

/**
 * D-372 batch 2c: these candidate kinds describe a specialised funding shape (a credit liability
 * leg, two funding legs, or no funding at all) that the four-kind route vocabulary cannot express.
 * The route append port and the routed confirm gate both refuse them with
 * [SpineDiagnostics.routeNotAuthorized], so neither a seeded revision nor a caller can turn such a
 * candidate into an ordinary asset entry. Candidates without a route keep their existing kind
 * dispatch unchanged.
 */
val IMPORT_ROUTE_NOT_AUTHORIZED_CANDIDATE_KINDS: Set<String> =
    setOf("credit_expense", "credit_repayment", "mixed_payment")

/** True when [fundingState] is the spine's no-funds fact, which no route may formalize. */
fun importRouteFundingNotAuthorized(fundingState: String?): Boolean = fundingState == "NO_FUNDS"

/**
 * D-372 batch 2c: the review marker written when a `transfer_flow_missing_leg` candidate is
 * repaired into ordinary income/expense. The confirmation preview renders its business meaning;
 * the token itself is the persisted fact (route revision `review_flags`), separate from the
 * session row's `review:` marker vocabulary.
 */
const val IMPORT_ROUTE_REVIEW_FLAG_MISSING_LEG_AS_ORDINARY: String = "review:missing-leg-as-ordinary"

/**
 * D-372 batch 3: the review marker stored by an explicit refund-fallback route. The preview and
 * the review list render it as "未唯一关联原支出，按普通收入「退款返款」入账" — the fallback is
 * never silent and never rewrites the original transaction.
 */
const val IMPORT_ROUTE_REVIEW_FLAG_REFUND_FALLBACK_UNLINKED: String = "review:refund-fallback-unlinked"

/**
 * D-372 batch 2c: the WeChat positive statuses a PRE-2b candidate still carries raw (2b mapped
 * them to `settled` for new intakes). A legacy missing-leg or incomplete row whose status is one
 * of these has explicit positive provider evidence, so a repair route may rely on it. The set is
 * exactly the approved WeChat status whitelist; it never claims a provider for `settled` alone.
 */
val IMPORT_ROUTE_LEGACY_POSITIVE_STATUS_TOKENS: Set<String> =
    setOf(
        "支付成功",
        "已存入零钱",
        "已到账",
        "提现已到账",
        "已转账",
        "已收钱",
        "对方已收钱",
        "充值完成",
        "已转入零钱通",
        "朋友已收钱",
        "资金已到账",
    )

/** Status tokens that prove settlement for a repair route. The funding state alone is insufficient. */
val IMPORT_ROUTE_SETTLED_STATUS_TOKENS: Set<String> =
    setOf("settled", "对方已退还", "已全额退款", "已退款") + IMPORT_ROUTE_LEGACY_POSITIVE_STATUS_TOKENS

fun importRouteStatusProvesSettlement(statusToken: String?): Boolean = statusToken != null && statusToken in IMPORT_ROUTE_SETTLED_STATUS_TOKENS

/**
 * D-372 batch 2c: the one fact-shape predicate a repair route may rely on. The amount is a positive
 * magnitude, the currency parses through the domain [com.unifiedledger.domain.CurrencyUnit] rules,
 * the occurrence time parses as an [kotlin.time.Instant], and the direction is an explicit `in` or
 * `out`. A non-null value that does not satisfy these rules is not a reliable fact.
 */
fun importRouteFactsValid(
    amountMinor: Long?,
    currencyCode: String?,
    currencyPrecision: Long?,
    occurredAt: String?,
    directionToken: String?,
): Boolean {
    if (amountMinor == null || amountMinor <= 0L) return false
    if (directionToken != "in" && directionToken != "out") return false
    val code = currencyCode ?: return false
    val precisionLong = currencyPrecision ?: return false
    // Check the raw Long BEFORE narrowing: 4294967298 truncates to 2 and would otherwise pass as
    // a valid precision.
    if (precisionLong < 0L || precisionLong > 18L) return false
    val precision = precisionLong.toInt()
    try {
        com.unifiedledger.domain.CurrencyUnit(code, precision)
    } catch (_: IllegalArgumentException) {
        return false
    }
    val occurred = occurredAt ?: return false
    try {
        kotlin.time.Instant.parse(occurred)
    } catch (_: IllegalArgumentException) {
        return false
    }
    return true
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
    /**
     * D-372 batch 3: the original expense a `refund_receipt` route links. The append gate only
     * verifies the shape; the confirmation derives the authoritative relation inside its own
     * transaction and never treats this caller-supplied id as proof.
     */
    val originalTransactionId: TransactionId? = null,
    /** Free-form review markers (for example an externalized-transfer flag); never identity. */
    val reviewFlags: String? = null,
    /**
     * D-372 batch 2c: the latest route sequence the caller observed (0 = none) when it decided to
     * append. The store compares it inside the claim transaction before inserting, so a stale
     * detail that already lost the race cannot append a duplicate revision under a fresh request
     * id — it gets the typed stale rejection and zero writes. Null keeps every pre-2c request
     * byte-identical (no CAS claim). Replay equivalence includes this field when non-null: the
     * stored revision's `previous_sequence ?: 0` must equal it, so the same request shape replays
     * to its original sequence while a different observed sequence is a typed conflict.
     */
    val expectedLatestSequence: Int? = null,
    val createdAt: String,
)

/** True when the fields present are exactly the ones [kind] requires. */
fun importRouteShapeValid(
    kind: ImportRouteKind,
    categoryId: CategoryId?,
    fundingAccountId: AccountId?,
    fromAccountId: AccountId?,
    toAccountId: AccountId?,
    originalTransactionId: TransactionId? = null,
): Boolean =
    when (kind) {
        // A refund fallback is an ordinary income at the ledger level: it carries the income
        // category and the destination account, and deliberately no original-transaction link.
        ImportRouteKind.ORDINARY_EXPENSE,
        ImportRouteKind.ORDINARY_INCOME,
        ImportRouteKind.REFUND_FALLBACK_INCOME,
        -> categoryId != null && fundingAccountId != null && fromAccountId == null && toAccountId == null && originalTransactionId == null

        // A linked refund inherits the category at confirmation; the route stores only the
        // destination asset account and the original transaction the relation was proven on.
        ImportRouteKind.REFUND_RECEIPT ->
            categoryId == null &&
                fundingAccountId != null &&
                fromAccountId == null &&
                toAccountId == null &&
                originalTransactionId != null

        ImportRouteKind.ACCOUNT_TRANSFER ->
            categoryId == null && fundingAccountId == null && fromAccountId != null && toAccountId != null && originalTransactionId == null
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
        ImportRouteKind.REFUND_RECEIPT,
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

    /** D-372 batch 3 C1: the destination account plus the original the relation was proven on. */
    data class Refund(
        val destinationAccountId: AccountId,
        val originalTransactionId: TransactionId,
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
    originalTransactionId: String? = null,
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

        // D-372 batch 3 C1: the linked refund carries the destination account; the category is
        // inherited from the original inside the confirmation and never stored on the route row.
        ImportRouteKind.REFUND_RECEIPT ->
            if (fundingAccountId != null && originalTransactionId != null) {
                ImportRouteDecisionShape.Refund(AccountId(fundingAccountId), TransactionId(originalTransactionId))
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
        if (!importRouteShapeValid(request.routeKind, request.categoryId, request.fundingAccountId, request.fromAccountId, request.toAccountId, request.originalTransactionId)) {
            return ImportRouteRevisionResult.Rejected(SpineDiagnostics.routeShapeInvalid(request.candidateId))
        }
        return commitPort.commitRouteOnce(request)
    }
}
