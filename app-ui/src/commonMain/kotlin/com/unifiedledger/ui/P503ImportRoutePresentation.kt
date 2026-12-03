package com.unifiedledger.ui

import com.unifiedledger.application.IMPORT_ROUTE_LEGACY_POSITIVE_STATUS_TOKENS
import com.unifiedledger.application.IMPORT_ROUTE_REVIEW_FLAG_MISSING_LEG_AS_ORDINARY
import com.unifiedledger.application.IMPORT_ROUTE_REVIEW_FLAG_REFUND_FALLBACK_UNLINKED
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.importSourceIsGenericRefundIncome
import com.unifiedledger.application.importRouteFactsValid
import com.unifiedledger.application.importRouteStatusProvesSettlement

/**
 * D-372 batch 2c: the post-append state of one detail.
 *
 * - [NONE]: no append awaiting confirmation; an append is allowed.
 * - [APPENDED_UNCONFIRMED]: the append returned Accepted, but the detail re-read did not show the
 *   stored route. A second append is forbidden until a targeted re-read finds it.
 * - [OUTCOME_UNKNOWN]: the append call threw and no authoritative read has yet proven whether it
 *   landed. A targeted re-read either finds the route (clear) or proves none exists (clear), so
 *   only a failed read keeps this state.
 */
enum class ImportRouteWriteState {
    NONE,
    APPENDED_UNCONFIRMED,
    OUTCOME_UNKNOWN,
}

/**
 * UI-owned codes for the route append surface (never a `SPINE_` namespace borrow). A write whose
 * call threw may have landed; a failed re-read is a read verdict, not a write retry prompt.
 */
internal const val IMPORT_ROUTE_WRITE_OUTCOME_UNKNOWN = "IMPORT_ROUTE_WRITE_OUTCOME_UNKNOWN"
internal const val IMPORT_ROUTE_RELOAD_UNAVAILABLE = "IMPORT_ROUTE_RELOAD_UNAVAILABLE"
internal const val IMPORT_ROUTE_READ_AFTER_WRITE_FAILED = "IMPORT_ROUTE_READ_AFTER_WRITE_FAILED"

/**
 * The single gate the detail button, the reducer intent and the host check: no append while one is
 * in flight, while a maybe-landed append awaits confirmation, or when the row no longer qualifies.
 */
internal fun importRouteAppendAllowed(
    state: P503AppState.ImportCandidateDetail,
    row: ImportReviewRow?,
): Boolean =
    !state.routeSubmitting &&
        state.routeWriteState == ImportRouteWriteState.NONE &&
        row != null &&
        importRouteEntryAvailable(row)

/**
 * D-372 batch 2c: the candidate-detail repair-route entry.
 *
 * Only a fact-reliable candidate of a routable ordinary/transfer kind gets the entry. A known
 * session format must be WeChat or Alipay — a bank or self-entry format never repairs through a
 * route — while a pre-session legacy row needs a provable provider signal: an unrepaired
 * `transfer_flow_missing_leg` (the missing-leg shape itself, excluding `self_entry_v1`), an
 * explicit positive WeChat status that survives raw (`对方已退还` or the pre-2b positive tokens),
 * or nothing. A plain `settled` is NOT a provider signal: a bank parser emits it too, so a legacy
 * row whose only status is `settled` stays pending instead of being repaired as WeChat/Alipay.
 *
 * The route vocabulary has no two-ended transfer creation entry in this batch: an ordinary
 * income/expense is derived from the row's actual direction, and a stored `account_transfer` route
 * is confirmed through its stored shape (D-100 observed-leg gate) rather than created here.
 */
internal fun importRouteRepairKind(row: ImportReviewRow): ImportRouteKind? =
    when {
        // D-372 batch 3: a parser-proven generic refund income source has exactly one explicit
        // route here — the unlinked fallback income. The linked refund receipt route waits for C1.
        importRowIsRefundFallbackCandidate(row) -> ImportRouteKind.REFUND_FALLBACK_INCOME
        row.directionToken == "out" -> ImportRouteKind.ORDINARY_EXPENSE
        row.directionToken == "in" -> ImportRouteKind.ORDINARY_INCOME
        else -> null
    }

/**
 * The generic refund income source this UI may formalize through the explicit fallback route.
 * The discriminator is the same source-fact predicate the data gates use (candidate kind +
 * token + fixed funding-rule provenance); the session marker is wording-only and never the
 * sole fact, because a restored session or an older v40 row may have no item row.
 */
internal fun importRowIsRefundFallbackCandidate(row: ImportReviewRow): Boolean =
    importSourceIsGenericRefundIncome(row.candidateKind, row.statusToken, row.fundingRuleId) &&
        row.paymentProfileVariant == null

/** True when the detail may offer the append-route action for [row]. */
internal fun importRouteEntryAvailable(row: ImportReviewRow): Boolean {
    // A stored route is already the decision; the confirmation uses it, never a second entry.
    if (row.route != null) return false
    if (row.candidateKind !in IMPORT_ROUTE_REPAIRABLE_KINDS) return false
    val refundFallback = importRowIsRefundFallbackCandidate(row)
    val repairable =
        row.candidateStatus == "incomplete" ||
            (row.candidateStatus == "pending_confirmation" && row.candidateKind == "transfer_flow_missing_leg") ||
            (refundFallback && row.candidateStatus == "pending_confirmation")
    if (!repairable) return false
    // A no-funds row, a confirmed duplicate, or a candidate already bound to an existing entry
    // must never become a new formal entry through a route.
    if (row.fundingState == ImportFundingState.NO_FUNDS) return false
    if (row.duplicateStatus == ImportDuplicateStatus.CONFIRMED_DUPLICATE) return false
    if (row.usedForReconciliation) return false
    // Same fact rules as the append port (positive amount, domain currency, Instant time, actual
    // in/out); the funding state relay alone never proves settlement.
    if (!importRouteFactsValid(row.amountMinor, row.currencyCode, row.currencyPrecision?.toLong(), row.occurredAt, row.directionToken)) {
        return false
    }
    if (importRouteRepairKind(row) == null) return false
    if (!refundFallback && !importRouteStatusProvesSettlement(row.statusToken)) return false
    val format = row.sessionFormatId
    if (format != null) return format in IMPORT_ROUTE_REPAIR_FORMATS
    // Pre-session legacy: only the provable provider signals above. A refund fallback needs the
    // parser marker (above), so it always has a session format.
    if (row.candidateRule == "self_entry_v1") return false
    return row.candidateKind == "transfer_flow_missing_leg" ||
        row.statusToken == "对方已退还" ||
        row.statusToken in IMPORT_ROUTE_LEGACY_POSITIVE_STATUS_TOKENS
}

/** The review marker an append request carries for [row] (null when the route needs none). */
internal fun importRouteRepairReviewFlags(row: ImportReviewRow): String? =
    when {
        importRowIsRefundFallbackCandidate(row) -> IMPORT_ROUTE_REVIEW_FLAG_REFUND_FALLBACK_UNLINKED
        row.candidateKind == "transfer_flow_missing_leg" -> IMPORT_ROUTE_REVIEW_FLAG_MISSING_LEG_AS_ORDINARY
        else -> null
    }

/** User-facing business meaning of one route review flag (the raw token is never shown alone). */
internal fun importRouteReviewFlagText(flags: String?): String? =
    when {
        flags == null -> null
        flags.contains("refund-fallback-unlinked") -> "未唯一关联原支出，按普通收入「退款返款」入账，原交易未改写"
        flags.contains("missing-leg-as-ordinary") -> "由缺腿转账修正为普通收支"
        else -> flags
    }

/** The frozen WeChat/Alipay session formats that may repair through a route. */
private val IMPORT_ROUTE_REPAIR_FORMATS: Set<String> = setOf("wechat-xlsx", "alipay-csv")

/** The candidate kinds this batch may route (credit/mixed/no-funds shapes are never offered). */
private val IMPORT_ROUTE_REPAIRABLE_KINDS: Set<String> =
    setOf("ordinary_flow", "transfer_flow", "transfer_flow_missing_leg")

/**
 * The UI-side view of the persistent route gate: a stored route is only meaningful for the
 * ordinary/transfer shapes. A seeded credit/mixed route (or a NO_FUNDS row) must classify as
 * non-selectable and never seed a default selection, or the confirmation would submit a row the
 * data gate necessarily rejects.
 */
internal fun importRouteKindRoutable(candidateKind: String): Boolean = candidateKind in IMPORT_ROUTE_REPAIRABLE_KINDS

/**
 * The detail renders the candidate-kind decision form only when no stored route exists: a routed
 * candidate's confirmation reads the revision, so showing an editable draft beside it would
 * misrepresent what will be submitted.
 */
internal fun importRouteDetailShowsDraftForm(row: ImportReviewRow): Boolean = row.route == null && importDecisionFormFace(row) != null && classifyImportCandidate(row).selectable

/** True when a stored route projection can be confirmed at all under the data gate. */
internal fun importRouteProjectionDataGateAllows(row: ImportReviewRow): Boolean =
    row.route != null &&
        // D-372 batch 3: the linked refund confirmation is not reachable in this slice.
        row.route.kind != ImportRouteKind.REFUND_RECEIPT &&
        importRouteKindRoutable(row.candidateKind) &&
        row.fundingState != ImportFundingState.NO_FUNDS
