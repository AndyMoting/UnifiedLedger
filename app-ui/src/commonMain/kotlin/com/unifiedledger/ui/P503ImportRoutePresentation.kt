package com.unifiedledger.ui

import com.unifiedledger.application.ExpenseCategoryOption
import com.unifiedledger.application.IMPORT_ROUTE_LEGACY_POSITIVE_STATUS_TOKENS
import com.unifiedledger.application.IMPORT_ROUTE_REVIEW_FLAG_MISSING_LEG_AS_ORDINARY
import com.unifiedledger.application.IMPORT_ROUTE_REVIEW_FLAG_REFUND_FALLBACK_UNLINKED
import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportRefundBlockedReason
import com.unifiedledger.application.ImportRefundRouting
import com.unifiedledger.application.ImportRefundUnlinkedReason
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.importRouteFactsValid
import com.unifiedledger.application.importRouteStatusProvesSettlement
import com.unifiedledger.application.importSourceIsGenericRefundIncome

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
 * D-372 batch 3 C1: the ONE business preview of a generic refund row's relation, mapped to exactly
 * one authorized action. It comes from the detail read (`ImportCandidateDetailRow.refundRouting`),
 * never from a wide list row, and it is read-only: the append gate and the confirmation re-derive
 * the same facts inside their own transactions.
 *
 * - [Linked]: exactly one trusted original is refundable with enough remaining capacity. The only
 *   action is a `refund_receipt` route naming that original; the category is inherited (read-only)
 *   and the destination account is the user's choice.
 * - [Fallback]: zero or multiple trusted originals. The only action is the explicit
 *   `refund_fallback_income` route, whose copy states the reason.
 * - [Blocked]: exactly one trusted original that cannot be linked now. No action is offered and no
 *   automatic downgrade to the fallback happens.
 * - [RoutingUnread]: the detail read produced no verdict. Treated exactly like [Blocked]: no action.
 * - [NotRefund]: not a generic refund source; every other route rule is unchanged.
 */
internal sealed interface ImportRefundRouteOffer {
    data class Linked(
        val originalTransactionId: String,
        val inheritedCategoryId: String,
    ) : ImportRefundRouteOffer

    data class Fallback(
        val reason: ImportRefundUnlinkedReason,
    ) : ImportRefundRouteOffer

    data class Blocked(
        val reason: ImportRefundBlockedReason,
    ) : ImportRefundRouteOffer

    data object RoutingUnread : ImportRefundRouteOffer

    data object NotRefund : ImportRefundRouteOffer
}

/**
 * The relation verdict carried by one detail read. Only `Found` carries one; a missing/absent read
 * yields null, which the offer maps to "no action" rather than to a guess.
 */
internal fun importRefundRoutingOf(detail: ImportCandidateDetailResult?): ImportRefundRouting? = (detail as? ImportCandidateDetailResult.Found)?.detail?.refundRouting

/** Maps the detail read's verdict onto the one UI action the row may take (pure). */
internal fun importRefundRouteOffer(
    row: ImportReviewRow,
    routing: ImportRefundRouting?,
): ImportRefundRouteOffer =
    if (!importRowIsRefundFallbackCandidate(row)) {
        ImportRefundRouteOffer.NotRefund
    } else {
        when (routing) {
            is ImportRefundRouting.Linked ->
                ImportRefundRouteOffer.Linked(routing.originalTransactionId, routing.categoryId)
            is ImportRefundRouting.Unlinked -> ImportRefundRouteOffer.Fallback(routing.reason)
            is ImportRefundRouting.Blocked -> ImportRefundRouteOffer.Blocked(routing.reason)
            null -> ImportRefundRouteOffer.RoutingUnread
        }
    }

/** The route kind the offer authorizes, or null when it authorizes nothing. */
internal fun importRefundOfferKind(offer: ImportRefundRouteOffer): ImportRouteKind? =
    when (offer) {
        is ImportRefundRouteOffer.Linked -> ImportRouteKind.REFUND_RECEIPT
        is ImportRefundRouteOffer.Fallback -> ImportRouteKind.REFUND_FALLBACK_INCOME
        is ImportRefundRouteOffer.Blocked,
        ImportRefundRouteOffer.RoutingUnread,
        ImportRefundRouteOffer.NotRefund,
        -> null
    }

/** The user-facing reason a refund source could not be linked to one original (fallback copy). */
internal fun importRefundUnlinkedReasonText(reason: ImportRefundUnlinkedReason): String =
    when (reason) {
        ImportRefundUnlinkedReason.NO_TRUSTED_ORIGINAL -> "来源关系证据没有指向任何可信原支出"
        ImportRefundUnlinkedReason.MULTIPLE_TRUSTED_ORIGINALS -> "来源关系证据指向多个可信原支出，无法唯一确定"
    }

/** The user-facing reason a unique original cannot be linked now (no downgrade is allowed). */
internal fun importRefundBlockedReasonText(reason: ImportRefundBlockedReason): String =
    when (reason) {
        ImportRefundBlockedReason.ORIGINAL_NOT_STRUCTURALLY_REFUNDABLE -> "唯一原支出不是单分类、可退款的结构"
        ImportRefundBlockedReason.CURRENCY_MISMATCH -> "原支出与本次退款的币种不一致"
        ImportRefundBlockedReason.PRECISION_NOT_EXACT -> "退款金额无法用原支出的精度精确表示"
        ImportRefundBlockedReason.CAPACITY_EXCEEDED -> "退款金额超过原支出的剩余可退金额"
        ImportRefundBlockedReason.CAPACITY_UNAVAILABLE -> "原支出的剩余可退金额读取失败"
    }

/**
 * The detail's explanation of the offer: what will be appended and what the confirmation will
 * re-check. Null for [ImportRefundRouteOffer.NotRefund] (no refund section at all).
 */
internal fun importRefundOfferText(offer: ImportRefundRouteOffer): String? =
    when (offer) {
        is ImportRefundRouteOffer.Linked ->
            "来源关系证据唯一指向该原支出：将按关联退款入账，分类继承原支出（只读），到账账户由你选择。" +
                "确认时重新校验原交易有效、唯一分类、同币种与剩余可退金额；任一不满足即拒绝该项，不会自动改为返款收入。"
        is ImportRefundRouteOffer.Fallback ->
            "未能唯一关联原支出（${importRefundUnlinkedReasonText(offer.reason)}）：" +
                "将按普通收入「退款返款」入账，并保留未关联原支出的复核标记；原交易不被改写。"
        is ImportRefundRouteOffer.Blocked ->
            "暂不提供入账动作：${importRefundBlockedReasonText(offer.reason)}。" +
                "该项不会自动改为返款收入；请核对原支出后再决定。"
        ImportRefundRouteOffer.RoutingUnread ->
            "尚未读取到原交易关联判断，暂不提供入账动作；请重新读取详情后再决定。"
        ImportRefundRouteOffer.NotRefund -> null
    }

/**
 * The inherited exact expense category of a linked refund, resolved to its display label. The
 * category is never editable: a missing catalog entry shows the raw id so the user still sees
 * which category the confirmation will inherit.
 */
internal fun importRefundInheritedCategoryLabel(
    categoryId: String,
    expenseCategories: List<ExpenseCategoryOption>,
): String = expenseCategories.firstOrNull { it.categoryId.value == categoryId }?.label ?: categoryId

/**
 * True when the row already carries a stored `refund_receipt` route that this fresh detail read no
 * longer proves (a blocked/unlinked/unread verdict, or a different derived original/category).
 * Such a route is NEVER silently downgraded to the fallback income: the detail explains it and
 * offers a targeted re-review, and the confirmation gate refuses the stale revision.
 */
internal fun importRefundStoredRouteNeedsReview(
    row: ImportReviewRow,
    offer: ImportRefundRouteOffer,
): Boolean {
    val route = row.route ?: return false
    if (route.kind != ImportRouteKind.REFUND_RECEIPT) return false
    return when (offer) {
        is ImportRefundRouteOffer.Linked ->
            route.originalTransactionId != offer.originalTransactionId || route.inheritedCategoryId != offer.inheritedCategoryId
        is ImportRefundRouteOffer.Fallback,
        is ImportRefundRouteOffer.Blocked,
        ImportRefundRouteOffer.RoutingUnread,
        ImportRefundRouteOffer.NotRefund,
        -> true
    }
}

/**
 * D-372 route re-decision (visible): the ONE route kind a detail that ALREADY carries a stored
 * route may append now, or null when it may append nothing.
 *
 * Only the refund-revision narrow path is opened, and only where the fresh read contradicts the
 * stored revision:
 *
 * - stored linked refund + a DIFFERENT proven original/inherited category → an explicit new link;
 * - stored linked refund + an explicit Unlinked verdict → an explicit fallback income (the user
 *   sees the reason first; nothing is downgraded automatically);
 * - stored fallback income + a Linked verdict (the original became provable) → an explicit link;
 * - every Blocked/Unread verdict, every same-shape safe case, and every non-refund stored route
 *   authorize nothing.
 */
internal fun importRefundRouteResaveKind(
    row: ImportReviewRow,
    routing: ImportRefundRouting?,
): ImportRouteKind? {
    val route = row.route ?: return null
    if (!importRowIsRefundFallbackCandidate(row)) return null
    val offer = importRefundRouteOffer(row, routing)
    return when (route.kind) {
        ImportRouteKind.REFUND_RECEIPT ->
            when (offer) {
                is ImportRefundRouteOffer.Linked ->
                    if (route.originalTransactionId != offer.originalTransactionId ||
                        route.inheritedCategoryId != offer.inheritedCategoryId
                    ) {
                        ImportRouteKind.REFUND_RECEIPT
                    } else {
                        null
                    }
                is ImportRefundRouteOffer.Fallback -> ImportRouteKind.REFUND_FALLBACK_INCOME
                is ImportRefundRouteOffer.Blocked,
                ImportRefundRouteOffer.RoutingUnread,
                ImportRefundRouteOffer.NotRefund,
                -> null
            }
        ImportRouteKind.REFUND_FALLBACK_INCOME ->
            if (offer is ImportRefundRouteOffer.Linked) ImportRouteKind.REFUND_RECEIPT else null
        else -> null
    }
}

/**
 * The one route kind the open detail may append now: the no-route repair entry, or the explicit
 * refund re-save path. Every caller (button, reducer intent, host) reads this single answer, so a
 * second revision can never be written for a shape the verdict does not name.
 */
internal fun importRouteAuthorizedKind(
    row: ImportReviewRow,
    routing: ImportRefundRouting? = null,
): ImportRouteKind? = if (row.route == null) importRouteRepairKind(row, routing) else importRefundRouteResaveKind(row, routing)

/**
 * D-372 route re-decision: true when a stored route may be replaced by an explicit NEW revision. The
 * never-relaxed eligibility gates still apply (duplicate/reconciliation/no-funds/facts/status);
 * only the "no stored route" condition is lifted, and only for the refund re-save path.
 */
internal fun importRouteResaveAvailable(
    row: ImportReviewRow,
    routing: ImportRefundRouting? = null,
): Boolean = row.route != null && importRouteEligible(row) && importRefundRouteResaveKind(row, routing) != null

/**
 * The latest route sequence this detail observed, which an append must CAS against (0 = none).
 * A first revision CASes against 0; an explicit re-save CASes against the stored sequence, so a
 * concurrent writer still fails typed instead of stacking a stale revision.
 */
internal fun importRouteExpectedSequence(row: ImportReviewRow): Int = row.route?.sequence ?: 0

/**
 * The single gate the detail button, the reducer intent and the host check: no append while one is
 * in flight, while a maybe-landed append awaits confirmation, or when the row no longer qualifies.
 * The refund verdict comes from the open detail read, so an unread or blocked relation offers no
 * append at all.
 */
internal fun importRouteAppendAllowed(
    state: P503AppState.ImportCandidateDetail,
    row: ImportReviewRow?,
): Boolean =
    !state.routeSubmitting &&
        state.routeWriteState == ImportRouteWriteState.NONE &&
        row != null &&
        importRouteEligible(row) &&
        importRouteAuthorizedKind(row, importRefundRoutingOf(state.detail)) != null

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
 * D-372 batch 3 C1: a generic refund source has exactly two possible routes and both are decided
 * by the detail read's verdict — the linked refund receipt (one trusted original) or the explicit
 * unlinked fallback income. A blocked or unread verdict offers no route at all, and the row stays
 * pending review instead of degrading.
 *
 * The route vocabulary has no two-ended transfer creation entry in this batch: an ordinary
 * income/expense is derived from the row's actual direction, and a stored `account_transfer` route
 * is confirmed through its stored shape (D-100 observed-leg gate) rather than created here.
 */
internal fun importRouteRepairKind(
    row: ImportReviewRow,
    routing: ImportRefundRouting? = null,
): ImportRouteKind? =
    when {
        // D-372 batch 3: a parser-proven generic refund income source has exactly one authorized
        // route, decided by the detail read's relation verdict.
        importRowIsRefundFallbackCandidate(row) ->
            importRefundOfferKind(importRefundRouteOffer(row, routing))
        row.directionToken == "out" -> ImportRouteKind.ORDINARY_EXPENSE
        row.directionToken == "in" -> ImportRouteKind.ORDINARY_INCOME
        else -> null
    }

/**
 * The generic refund income source this UI may formalize through one of the two refund routes.
 * The discriminator is the same source-fact predicate the data gates use (candidate kind +
 * token + fixed funding-rule provenance); the session marker is wording-only and never the
 * sole fact, because a restored session or an older v40 row may have no item row.
 */
internal fun importRowIsRefundFallbackCandidate(row: ImportReviewRow): Boolean =
    importSourceIsGenericRefundIncome(row.candidateKind, row.statusToken, row.fundingRuleId) &&
        row.paymentProfileVariant == null

/** True when the detail may offer a FIRST route revision for [row]. */
internal fun importRouteEntryAvailable(
    row: ImportReviewRow,
    routing: ImportRefundRouting? = null,
): Boolean =
    row.route == null &&
        importRouteEligible(row) &&
        importRouteRepairKind(row, routing) != null

/**
 * The eligibility gates shared by the first-revision entry and the explicit refund re-save path.
 * None of them relaxes for a second revision: a no-funds row, a confirmed duplicate, a candidate
 * already bound to an existing entry, an unreliable fact set or an unproven provider never becomes
 * formal through a route.
 */
internal fun importRouteEligible(row: ImportReviewRow): Boolean {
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
    // A generic refund source proves settlement through its refund routes (the bidirectional gate
    // owns that); every other row keeps the frozen positive-status proof.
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

/**
 * D-376 batch 2 rework (B-1): whether a row that is NOT selectable under the ordinary
 * classification matrix may still be checked so the batch can PRE-APPEND its route and confirm the
 * repaired shape. This is deliberately narrower than [importRouteEligible]: a suspected duplicate
 * (`DEFERRED`) stays review-first even when a route could otherwise be appended.
 *
 * The classification matrix and the default-preselection projection stay untouched: this gate
 * only widens the explicit user toggle (and the batch dispatch admission), so the frozen
 * presentation tests keep their expected classes and defaults.
 */
internal fun importBatchCanPreAppendSelect(row: ImportReviewRow): Boolean =
    row.route == null &&
        importRouteEligible(row) &&
        row.duplicateStatus != ImportDuplicateStatus.DEFERRED

/** The review marker an append request carries for [row] (null when the route needs none). */
internal fun importRouteRepairReviewFlags(
    row: ImportReviewRow,
    routing: ImportRefundRouting? = null,
): String? =
    when {
        // A linked refund inherits its original, so it needs no unlinked marker; only the explicit
        // fallback records that the original was not linked.
        importRowIsRefundFallbackCandidate(row) ->
            when (importRefundOfferKind(importRefundRouteOffer(row, routing))) {
                ImportRouteKind.REFUND_FALLBACK_INCOME -> IMPORT_ROUTE_REVIEW_FLAG_REFUND_FALLBACK_UNLINKED
                else -> null
            }
        row.candidateKind == "transfer_flow_missing_leg" -> IMPORT_ROUTE_REVIEW_FLAG_MISSING_LEG_AS_ORDINARY
        else -> null
    }

/**
 * User-facing business meaning of one route review flag (the raw token is never shown alone).
 * D-376 batch 3A completes the badge vocabulary: `red-packet` is 红包 and the refund tokens
 * (`refund-marker`, `refund-inbound`, a refund fallback/candidate) are 退款, so a persisted
 * token can never leak into the row copy. A comma-joined flag string maps token by token.
 */
internal fun importRouteReviewFlagText(flags: String?): String? {
    if (flags == null) return null
    val meanings =
        flags
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { token ->
                when {
                    token.contains("refund-fallback-unlinked") -> "未唯一关联原支出，按普通收入「退款返款」入账，原交易未改写"
                    token.contains("missing-leg-as-ordinary") -> "由缺腿转账修正为普通收支"
                    token.contains("red-packet") -> "红包"
                    token.contains("transfer-fee") -> "手续费"
                    token.contains("refund") -> "退款"
                    else -> token
                }
            }
    return meanings.takeIf { it.isNotEmpty() }?.joinToString("；")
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
 * misrepresent what will be submitted. A generic refund source never shows it either: its only
 * authorized entries are the two refund routes (the data gate refuses a plain ordinary confirm).
 */
internal fun importRouteDetailShowsDraftForm(row: ImportReviewRow): Boolean = row.route == null && !importRowIsRefundFallbackCandidate(row) && importDecisionFormFace(row) != null && classifyImportCandidate(row).selectable

/** True when a stored route projection can be confirmed at all under the data gate. */
internal fun importRouteProjectionDataGateAllows(row: ImportReviewRow): Boolean {
    val route = row.route ?: return false
    // D-372 batch 3 C1: a linked refund is confirmable only when the projection proves BOTH the
    // authorized original and its inherited exact category; a route whose link the read can no
    // longer derive is presented as not confirmable instead of being silently downgraded.
    if (route.kind == ImportRouteKind.REFUND_RECEIPT &&
        (route.originalTransactionId == null || route.inheritedCategoryId == null)
    ) {
        return false
    }
    return importRouteKindRoutable(row.candidateKind) && row.fundingState != ImportFundingState.NO_FUNDS
}
