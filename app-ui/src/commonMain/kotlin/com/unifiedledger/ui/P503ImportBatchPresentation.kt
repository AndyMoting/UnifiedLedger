package com.unifiedledger.ui

import com.unifiedledger.application.ConfirmImportCandidate
import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateDecisionResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportReviewRowsResult
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteProjection
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId

// P7-04.D pure presentation decisions (D-146; spec sections 3.2.3/3.3.2/4.5.3/6.2 table 6.2a).
// The composables in P503ImportBatch.kt stay thin renderers; every load-bearing decision — the
// confirm-page item enumeration, the six-variant decision-fields mapping, the dispatch-time
// admission (派发前按最新行重校验), the sequential dispatch loop with its Unknown pause, the
// replay-check request rebuild, and the result-summary copy (半提交不误报， D04) — is a pure
// function here, assertable in the app-ui JVM tests without a Compose UI-test harness. No
// Compose or platform API is used in this file.

/** UI-owned typed skip codes (P704C-SPEC-07: never a `SPINE_` diagnostic namespace borrow). */
internal const val IMPORT_BATCH_REVALIDATION_UNAVAILABLE = "IMPORT_BATCH_REVALIDATION_UNAVAILABLE"
internal const val IMPORT_BATCH_ITEM_NOT_CONFIRMABLE = "IMPORT_BATCH_ITEM_NOT_CONFIRMABLE"
internal const val IMPORT_BATCH_CONFIRM_UNWIRED = "IMPORT_BATCH_CONFIRM_UNWIRED"
internal const val IMPORT_BATCH_DECISION_INCOMPLETE = "IMPORT_BATCH_DECISION_INCOMPLETE"

/**
 * P704D-SPEC-02: the per-run pre-phase (the review-list re-read or the per-kind use-case
 * factory) failed with an unexpected exception — a typed visible per-item result replaces a
 * stranded run (基础设施失败成为类型化/可见结果而非搁浅流程， spec section 3.3.2 posture): every
 * still-undispatched item records this skip, the batch determinately completes (all terminal →
 * the reducer auto-leaves with the typed summary) and the candidates stay `pending_confirmation`.
 */
internal const val IMPORT_BATCH_DISPATCH_UNAVAILABLE = "IMPORT_BATCH_DISPATCH_UNAVAILABLE"

/**
 * P704D-SPEC-03 (Q09.4): the authorization page's confirmation-time note — the recorded
 * confirmation time is the ONE LedgerClock sample of the authorization action (reused by every
 * item through `explicitConfirmedAt`); the mixed form's confirmation-time text is only the E13
 * completeness marker, the recorded value is always the authorization sample.
 */
internal val IMPORT_BATCH_CONFIRM_TIME_NOTE =
    "记录的确认时间为本次授权动作的时间（系统在授权时取一次时钟读数，逐项入账均复用该时间）；" +
        "混合支付表单中的确认时间文本仅用于补全决策校验，实际记录值仍为该授权时间。"

/** Resolves one row's currency for decision parsing; null when the row's currency facts are absent. */
private fun rowCurrency(row: ImportReviewRow): CurrencyUnit? =
    row.currencyCode?.let { code ->
        row.currencyPrecision?.let { precision -> CurrencyUnit(code, precision) }
    }

/**
 * One entry of the 授权快照确认页： the candidate, its current row (`null` when a refresh removed
 * the selected id from the list — the item will be typed-skipped at dispatch) and its in-session
 * decision draft (the summary the page presents).
 */
internal data class ImportBatchConfirmItem(
    val candidateId: ImportCandidateId,
    val row: ImportReviewRow?,
    val draft: ImportDecisionDraft,
    /** D-372 batch 2c: the stored route the authorization will use, or null for the draft path. */
    val route: ImportBatchRouteSnapshot? = null,
)

/**
 * The confirm-page enumeration (pure): the selected candidates in list-row order, with any
 * selected ids that no longer appear in the rows appended after them (sorted by id for a
 * deterministic page). `null` view (projection not loaded) or an empty selection yield an empty
 * page.
 */
internal fun importBatchConfirmItems(view: ImportReviewView?): List<ImportBatchConfirmItem> {
    if (view == null) return emptyList()
    val selected = view.selectedCandidateIds
    if (selected.isEmpty()) return emptyList()
    val present = view.rows.filter { it.candidateId in selected }
    val absentIds = selected - present.map { it.candidateId }.toSet()
    return present.map {
        ImportBatchConfirmItem(
            it.candidateId,
            it,
            view.decisionDrafts[it.candidateId] ?: ImportDecisionDraft(),
            route = importBatchRouteSnapshot(it),
        )
    } +
        absentIds.sortedBy { it.value }.map { ImportBatchConfirmItem(it, null, view.decisionDrafts[it] ?: ImportDecisionDraft()) }
}

/**
 * The same deterministic candidate ordering the reducer uses for the authorization snapshot
 * items (rows order first, then selected-but-absent ids by value).
 */
internal fun importBatchSnapshotCandidateIds(view: ImportReviewView): List<ImportCandidateId> {
    val selected = view.selectedCandidateIds
    val present = view.rows.filter { it.candidateId in selected }.map { it.candidateId }
    val absent = (selected - present.toSet()).sortedBy { it.value }
    return present + absent
}

/** The title line of one confirm-page item. */
internal fun importBatchConfirmItemTitle(entry: ImportBatchConfirmItem): String =
    if (entry.row == null) {
        "候选 ${entry.candidateId.value}（已不在当前清单）"
    } else {
        "候选 ${entry.candidateId.value}：${importCandidateAmountText(entry.row)}"
    }

/**
 * The decision summary of one confirm-page item: the per-kind face requirements and whether the
 * current draft completes them (the dispatch-time admission re-checks the same facts; an
 * incomplete item is typed-skipped, never submitted — 派发前重校验).
 */
internal fun importBatchConfirmItemSummary(
    entry: ImportBatchConfirmItem,
    parseAmount: ParseManualExpenseAmount,
    defaultCurrency: CurrencyUnit,
): String {
    val row = entry.row ?: return "该项已不在当前清单，派发时将以类型化结果跳过，不会提交。"
    val route = entry.route
    if (route != null) {
        // D-372 batch 2c: the confirmation preview presents the STORED route (its kind, category,
        // account or both legs and review marker), never the candidate kind's original form.
        val kindLabel =
            when (route.kind) {
                ImportRouteKind.ORDINARY_EXPENSE -> "普通支出"
                ImportRouteKind.ORDINARY_INCOME -> "普通收入"
                ImportRouteKind.REFUND_FALLBACK_INCOME -> "退款返款收入"
                ImportRouteKind.REFUND_RECEIPT -> "关联退款（继承原支出分类）"
                ImportRouteKind.ACCOUNT_TRANSFER -> "账户转账"
            }
        val legs =
            when (route.kind) {
                ImportRouteKind.ACCOUNT_TRANSFER ->
                    "转出账户 ${route.fromAccountId?.value ?: "未解"}；转入账户 ${route.toAccountId?.value ?: "未解"}"
                // D-372 batch 3 C1: the linked refund names the frozen original, its inherited
                // category and the chosen destination account — the three facts the confirmation
                // re-checks inside its own transaction.
                ImportRouteKind.REFUND_RECEIPT ->
                    "原交易 ${route.originalTransactionId ?: "未解"}；继承分类 ${route.inheritedCategoryId ?: "未解"}；" +
                        "到账账户 ${route.fundingAccountId?.value ?: "未解"}"
                else -> "分类 ${route.categoryId?.value ?: "未解"}；资金账户 ${route.fundingAccountId?.value ?: "未解"}"
            }
        val complete =
            when (route.kind) {
                ImportRouteKind.ACCOUNT_TRANSFER -> route.fromAccountId != null && route.toAccountId != null
                ImportRouteKind.REFUND_RECEIPT ->
                    route.originalTransactionId != null && route.inheritedCategoryId != null && route.fundingAccountId != null
                else -> route.categoryId != null && route.fundingAccountId != null
            }
        val review =
            route.reviewFlags
                ?.let { flags -> importRouteReviewFlagText(flags)?.let { "；复核标记：$it" } }
                .orEmpty()
        val sessionReview =
            importSessionReviewMarkerText(row.sessionReviewMarker)?.let { "；$it" }.orEmpty()
        // D-372 batch 3 C1: a linked refund is an ordinary-income fallback's counterpart: the
        // preview states which one the authorization produces, never a vague "route".
        val shapeNote =
            if (route.kind == ImportRouteKind.REFUND_RECEIPT) {
                "；确认按关联退款入账，分类继承原支出、不记普通收入。"
            } else {
                ""
            }
        return "已存路线 #${route.sequence}：$kindLabel；$legs$review$sessionReview$shapeNote" +
            if (complete) "路线已完整。" else "路线字段未补全，派发时将以类型化结果跳过。"
    }
    val face =
        importDecisionFormFace(row)
            ?: return "该候选无决策表单（来源事实不完整或不可确认），派发时将以类型化结果跳过。"
    val required =
        listOfNotNull(
            "分类".takeIf { face.requiresCategory },
            "资金账户".takeIf { face.requiresFundingAccount },
            "转出账户".takeIf { face.requiresFromAccount },
            "转入账户".takeIf { face.requiresToAccount },
            "信用账户".takeIf { face.requiresCreditAccount },
            "原交易".takeIf { face.requiresOriginalTransaction },
            "资产腿账户".takeIf { face.requiresAssetAccount },
            "两腿金额".takeIf { face.legAmountsEditable },
            "确认时间".takeIf { face.requiresConfirmedAt },
        )
    val sessionReview =
        importSessionReviewMarkerText(row.sessionReviewMarker)?.let { "；$it" }.orEmpty()
    return if (isImportBatchDecisionComplete(row, entry.draft, parseAmount, rowCurrency(row) ?: defaultCurrency)) {
        "需补决策：${required.joinToString("、")}；当前已补全$sessionReview。"
    } else {
        "需补决策：${required.joinToString("、")}；当前未补全，派发时将以类型化结果跳过$sessionReview。"
    }
}

/**
 * D-372 / PRODUCT_REQUIREMENTS L103 (确认页逐项可见、可单独排除): the per-item exclusion action
 * on the authorization page. It removes that ONE item from the authorization set before the
 * authorization action; an already authorized (in-flight) batch never offers it.
 */
internal fun importBatchExcludeItemText(): String = "本次不入账"

/** The progress copy of one submitting item. */
internal fun importBatchItemProgressText(itemState: ImportBatchSubmittingItem): String =
    when (val outcome = itemState.outcome) {
        null -> "待派发。"
        is ImportBatchItemOutcome.Confirmed -> "已入账。"
        is ImportBatchItemOutcome.Rejected -> "拒绝（诊断码 ${outcome.code}）；未写入。"
        is ImportBatchItemOutcome.CheckConflict -> "核对冲突（诊断码 ${outcome.code}）；未写入。"
        is ImportBatchItemOutcome.Skipped -> "已跳过，未提交（原因码 ${outcome.code}）。"
        ImportBatchItemOutcome.Unknown -> "结果未知，可核对。"
    }

/** A terminal per-item outcome: everything except `null` (awaiting dispatch) and [ImportBatchItemOutcome.Unknown]. */
internal fun isImportBatchOutcomeTerminal(outcome: ImportBatchItemOutcome?): Boolean = outcome != null && outcome !is ImportBatchItemOutcome.Unknown

/** Whether any snapshot item is still awaiting dispatch (null outcome). */
internal fun importBatchHasUndispatchedItems(state: P503AppState.ImportBatchSubmitting): Boolean = state.items.any { it.outcome == null }

/** Whether any snapshot item still carries an in-session Unknown outcome (Q10.2). */
internal fun importBatchHasUnknownItems(state: P503AppState.ImportBatchSubmitting): Boolean = state.items.any { it.outcome is ImportBatchItemOutcome.Unknown }

/**
 * P704D-SPEC-01: whether the dispatch screen must render the explicit Resume/Abandon exits.
 * Both render while the loop is paused (Unknown landed); they ALSO render in the residual
 * stopped sub-state — the loop finished a resumed run cleanly (no undispatched item) but an
 * earlier Unknown item remains (its check came back 仍未知)： the reducer cannot auto-leave (an
 * Unknown item is not terminal), so without these affordances the state would have no
 * in-session exit (system back is intercepted; a persistently failing check would deadlock the
 * UI until restart). An active run (undispatched items, not paused) renders no exits, and a
 * fully terminal state never persists (the reducer auto-leaves on the last terminal outcome).
 */
internal fun importBatchExitAvailable(state: P503AppState.ImportBatchSubmitting): Boolean =
    state.dispatchPaused ||
        (!importBatchHasUndispatchedItems(state) && importBatchHasUnknownItems(state))

/**
 * P704D-SPEC-01: the Resume affordance's copy follows its reducer effect — continuing the
 * remaining items while any exist, or ending the batch (leaving to the overview with the
 * still-Unknown items carried in the retained result summary, their check entries intact).
 */
internal fun importBatchResumeActionText(state: P503AppState.ImportBatchSubmitting): String = if (importBatchHasUndispatchedItems(state)) "继续派发剩余各项" else "结束本次批量并查看结果"

/** P704D-SPEC-01: the paused/residual banner copy (both render the explicit exits). */
internal fun importBatchExitBannerText(state: P503AppState.ImportBatchSubmitting): String =
    if (state.dispatchPaused) {
        "某项结果未知，已暂停后续各项；可核对该项后再继续，或放弃本次批量。"
    } else {
        "本次批量已派发完毕，仍有结果未知的项；可核对，或结束本次批量（未知项保留核对入口）。"
    }

/**
 * The per-kind confirm use case of one row (pure; the credit kinds share the credit use case —
 * the factory dispatches on the decision-fields type exactly like the core's confirm kind gate).
 * `null` for kinds without a decision form (they are not selectable to begin with) and for
 * unwired sets.
 */
internal fun importConfirmUseCaseFor(
    useCases: ImportConfirmUseCaseSet?,
    row: ImportReviewRow,
): ConfirmImportCandidate? =
    when (row.candidateKind) {
        "ordinary_flow" -> useCases?.ordinaryFlow
        "transfer_flow" -> useCases?.transferFlow
        "credit_expense" -> useCases?.creditExpense
        "credit_repayment" -> useCases?.creditRepayment
        "mixed_payment" -> useCases?.mixedPayment
        else -> null
    }

/**
 * D-372 batch 2c: the frozen route snapshot of one row, or null when the row carries no revision.
 * The authorization action stores this value in [ImportBatchItem.route]; nothing later re-reads
 * the row's route, so a route appended after authorization cannot change what was authorized.
 */
internal fun importBatchRouteSnapshot(row: ImportReviewRow): ImportBatchRouteSnapshot? =
    row.route?.let { route ->
        ImportBatchRouteSnapshot(
            sequence = route.sequence,
            kind = route.kind,
            categoryId = route.categoryId?.let(::CategoryId),
            fundingAccountId = route.fundingAccountId?.let(::AccountId),
            fromAccountId = route.fromAccountId?.let(::AccountId),
            toAccountId = route.toAccountId?.let(::AccountId),
            reviewFlags = route.reviewFlags,
            originalTransactionId = route.originalTransactionId,
            inheritedCategoryId = route.inheritedCategoryId,
        )
    }

/**
 * D-376 batch 2 rework (B-3): the review projection of a route pre-appended by THIS dispatch.
 *
 * A pre-appended route is not yet visible on the frozen row (the loop's `rows` is the run-start
 * read), so the admission classifier needs the effective decision it just authorized. Mapping the
 * snapshot back to the same [ImportRouteProjection] shape lets the FROZEN classification matrix
 * decide: an `incomplete` row with a route enters its routed branch and becomes selectable, while
 * an item without a route keeps `effectiveRow == row` and every existing verdict unchanged.
 */
internal fun ImportBatchRouteSnapshot.toImportRouteProjection(): ImportRouteProjection =
    ImportRouteProjection(
        sequence = sequence,
        kind = kind,
        categoryId = categoryId?.value,
        fundingAccountId = fundingAccountId?.value,
        fromAccountId = fromAccountId?.value,
        toAccountId = toAccountId?.value,
        reviewFlags = reviewFlags,
        originalTransactionId = originalTransactionId,
        inheritedCategoryId = inheritedCategoryId,
    )

/**
 * D-372 batch 2c: the use case a stored route shape dispatches to. The ordinary, transfer and
 * linked-refund shapes are all two-posting shapes; the linked refund has its own factory because
 * it re-derives the original and inherits the category, so it needs its own slot. A route kind
 * this build cannot confirm (an unwired refund slot) returns null and the item is skipped typed.
 */
internal fun importConfirmUseCaseForRoute(
    useCases: ImportConfirmUseCaseSet?,
    kind: ImportRouteKind,
): ConfirmImportCandidate? =
    when (kind) {
        ImportRouteKind.ORDINARY_EXPENSE,
        ImportRouteKind.ORDINARY_INCOME,
        ImportRouteKind.REFUND_FALLBACK_INCOME,
        -> useCases?.ordinaryFlow
        ImportRouteKind.REFUND_RECEIPT -> useCases?.refundReceipt
        ImportRouteKind.ACCOUNT_TRANSFER -> useCases?.transferFlow
    }

/**
 * D-372 batch 2c: the decision fields a frozen route snapshot authorizes. Null when the stored
 * shape is missing a required id, which is insufficient decision data and must skip typed rather
 * than submit a half-built request.
 */
internal fun importBatchRouteDecisionFields(route: ImportBatchRouteSnapshot): ImportConfirmDecisionFields? =
    when (route.kind) {
        ImportRouteKind.ORDINARY_EXPENSE,
        ImportRouteKind.ORDINARY_INCOME,
        ImportRouteKind.REFUND_FALLBACK_INCOME,
        -> {
            val categoryId = route.categoryId
            val fundingAccountId = route.fundingAccountId
            if (categoryId == null || fundingAccountId == null) {
                null
            } else {
                ImportConfirmDecisionFields.OrdinaryFlow(categoryId, fundingAccountId)
            }
        }
        // D-372 batch 3 C1: the linked refund's decision fields are the ordinary shape with the
        // INHERITED category (frozen at authorization) and the chosen destination account. The
        // original transaction stays on the route revision: the store derives the authoritative
        // one inside its transaction and compares the request's route sequence against it.
        ImportRouteKind.REFUND_RECEIPT -> {
            val inheritedCategoryId = route.inheritedCategoryId
            val fundingAccountId = route.fundingAccountId
            if (inheritedCategoryId == null || fundingAccountId == null) {
                null
            } else {
                ImportConfirmDecisionFields.OrdinaryFlow(CategoryId(inheritedCategoryId), fundingAccountId)
            }
        }
        ImportRouteKind.ACCOUNT_TRANSFER -> {
            val fromAccountId = route.fromAccountId
            val toAccountId = route.toAccountId
            if (fromAccountId == null || toAccountId == null) {
                null
            } else {
                ImportConfirmDecisionFields.TransferFlow(fromAccountId, toAccountId)
            }
        }
    }

/**
 * D-372 batch 2c: the snapshot's frozen draft (production authorizations always carry one), or the
 * live draft map for a pre-2c construction. Never reads a draft edited after authorization when the
 * snapshot froze one.
 */
private fun importBatchFrozenDraft(
    item: ImportBatchItem,
    drafts: Map<ImportCandidateId, ImportDecisionDraft>,
): ImportDecisionDraft = item.draft ?: drafts[item.candidateId] ?: ImportDecisionDraft()

/**
 * The six-variant decision-fields mapping (spec section 4.5.3; `ImportConfirmDecisionFields`
 * shapes, zero new semantics). `null` when a required field is missing or a mixed leg amount is
 * blank/unparsable or the mixed confirmation-time marker is blank — incomplete decision data,
 * never fabricated (E13: the candidate stays pending; the dispatch admission skips it typed).
 */
internal fun importBatchDecisionFields(
    row: ImportReviewRow,
    draft: ImportDecisionDraft,
    parseAmount: ParseManualExpenseAmount,
    currency: CurrencyUnit,
): ImportConfirmDecisionFields? =
    when (row.candidateKind) {
        "ordinary_flow" ->
            if (draft.categoryId == null || draft.fundingAccountId == null) {
                null
            } else {
                ImportConfirmDecisionFields.OrdinaryFlow(draft.categoryId, draft.fundingAccountId)
            }
        "transfer_flow" ->
            if (draft.fromAccountId == null || draft.toAccountId == null) {
                null
            } else {
                ImportConfirmDecisionFields.TransferFlow(draft.fromAccountId, draft.toAccountId)
            }
        "credit_expense" ->
            if (row.paymentProfileVariant == "credit_expense_refund") {
                if (draft.categoryId == null || draft.creditLiabilityAccountId == null || draft.originalTransactionId == null) {
                    null
                } else {
                    ImportConfirmDecisionFields.CreditExpenseRefundFlow(draft.categoryId, draft.creditLiabilityAccountId, draft.originalTransactionId)
                }
            } else {
                if (draft.categoryId == null || draft.creditLiabilityAccountId == null) {
                    null
                } else {
                    ImportConfirmDecisionFields.CreditExpenseFlow(draft.categoryId, draft.creditLiabilityAccountId)
                }
            }
        "credit_repayment" ->
            if (draft.assetAccountId == null || draft.creditLiabilityAccountId == null) {
                null
            } else {
                ImportConfirmDecisionFields.CreditRepaymentFlow(draft.assetAccountId, draft.creditLiabilityAccountId)
            }
        "mixed_payment" -> {
            if (draft.categoryId == null || draft.assetAccountId == null || draft.creditLiabilityAccountId == null) {
                null
            } else {
                val assetLeg = parseExactMinor(draft.assetLegAmountText, parseAmount, currency) ?: return null
                val creditLeg = parseExactMinor(draft.creditLegAmountText, parseAmount, currency) ?: return null
                // E13 completeness marker: a blank confirmation-time text is incomplete decision
                // data (the submitted value itself is the authorization clock sample, Q09.4 — the
                // C-batch form's own note: 「D 批提交时取值」).
                if (draft.confirmedAtText.isBlank()) {
                    null
                } else {
                    ImportConfirmDecisionFields.MixedPaymentFlow(draft.categoryId, draft.assetAccountId, draft.creditLiabilityAccountId, assetLeg, creditLeg)
                }
            }
        }
        else -> null
    }

private fun parseExactMinor(
    text: String,
    parseAmount: ParseManualExpenseAmount,
    currency: CurrencyUnit,
): Long? =
    if (text.isBlank()) {
        null
    } else {
        when (val parsed = parseAmount.parse(text, currency)) {
            is ParseManualExpenseAmount.Result.Valid -> parsed.minorUnits
            is ParseManualExpenseAmount.Result.Invalid -> null
        }
    }

/**
 * Whether the draft completes the row's decision face (the confirm-page summary and the
 * dispatch-time admission share it): every face-required field present, the mixed legs both
 * parse exactly, and the mixed confirmation-time marker non-blank.
 */
internal fun isImportBatchDecisionComplete(
    row: ImportReviewRow,
    draft: ImportDecisionDraft,
    parseAmount: ParseManualExpenseAmount,
    currency: CurrencyUnit,
): Boolean {
    val face = importDecisionFormFace(row) ?: return false
    val fieldsComplete =
        (!face.requiresCategory || draft.categoryId != null) &&
            (!face.requiresFundingAccount || draft.fundingAccountId != null) &&
            (!face.requiresFromAccount || draft.fromAccountId != null) &&
            (!face.requiresToAccount || draft.toAccountId != null) &&
            (!face.requiresCreditAccount || draft.creditLiabilityAccountId != null) &&
            (!face.requiresOriginalTransaction || draft.originalTransactionId != null) &&
            (!face.requiresAssetAccount || draft.assetAccountId != null) &&
            (!face.requiresConfirmedAt || draft.confirmedAtText.isNotBlank())
    if (!fieldsComplete) return false
    if (face.legAmountsEditable) {
        if (parseExactMinor(draft.assetLegAmountText, parseAmount, currency) == null) return false
        if (parseExactMinor(draft.creditLegAmountText, parseAmount, currency) == null) return false
    }
    return true
}

// ------------------------------------------------------------------ dispatch-time admission (派发前重校验)

/** The admission verdict of one snapshot item against the latest review rows. */
internal sealed interface ImportBatchItemAdmission {
    /** The item is admissible: the built confirm request plus the per-kind use case to execute. */
    data class Submit(
        val useCase: ConfirmImportCandidate,
        val request: ImportCandidateConfirmRequest,
    ) : ImportBatchItemAdmission

    /** A typed UI-owned skip; the item is never submitted and stays `pending_confirmation`. */
    data class Skip(
        val code: String,
    ) : ImportBatchItemAdmission
}

/**
 * The dispatch-time revalidation (frozen review-forward hint: a refreshed selection may contain
 * ids the latest rows no longer carry). Against the THEN-LATEST rows each item must still be a
 * confirmable candidate with a complete decision form; anything else is a typed skip, never a
 * submit. The `expectedContentHash` is the latest row's hash (spec: `row.contentHash`); the
 * `explicitConfirmedAt` is the authorization clock sample for every kind (Q09.4 — explicit
 * provenance, required for mixed).
 */
internal fun admitImportBatchItem(
    item: ImportBatchItem,
    rows: ImportReviewRowsResult,
    drafts: Map<ImportCandidateId, ImportDecisionDraft>,
    confirmedAt: String,
    useCases: ImportConfirmUseCaseSet?,
    ledgerId: LedgerId,
    parseAmount: ParseManualExpenseAmount,
    defaultCurrency: CurrencyUnit,
): ImportBatchItemAdmission {
    if (rows !is ImportReviewRowsResult.Rows) return ImportBatchItemAdmission.Skip(IMPORT_BATCH_REVALIDATION_UNAVAILABLE)
    // A candidate that had no row when the user authorized the batch was presented as skipped;
    // a later re-read that finds it must not turn it into a submit behind that verdict.
    if (!item.rowPresentAtAuthorization) return ImportBatchItemAdmission.Skip(IMPORT_BATCH_ITEM_NOT_CONFIRMABLE)
    val row =
        rows.rows.firstOrNull { it.candidateId == item.candidateId }
            ?: return ImportBatchItemAdmission.Skip(IMPORT_BATCH_ITEM_NOT_CONFIRMABLE)
    // D-372 batch 2c: the fresh bounded row re-checks eligibility and the immutable source hash
    // only. The decision (route revision or frozen draft) comes from the authorization snapshot,
    // never from the row's current route or an edited draft.
    val expectedHash = item.expectedContentHash
    if (expectedHash != null && row.contentHash != expectedHash) {
        return ImportBatchItemAdmission.Skip(IMPORT_BATCH_ITEM_NOT_CONFIRMABLE)
    }
    // D-372 batch 2c: the SAME classification gate applies to a routed row — a suspected
    // duplicate stays review-first and a confirmed duplicate stays blocked, exactly like an
    // unrouted pending candidate. A routed incomplete row classifies through the decision matrix
    // now that the route is the user's decision.
    //
    // D-376 batch 2 rework (B-3): a route PRE-APPENDED by this dispatch is not on the run-start
    // row yet, so classify the EFFECTIVE row carrying that route. Without a snapshot this is the
    // same row and every pre-existing verdict is byte-identical.
    val effectiveRow =
        if (item.route != null && row.route == null) {
            row.copy(route = item.route.toImportRouteProjection())
        } else {
            row
        }
    if (!classifyImportCandidate(effectiveRow).selectable) return ImportBatchItemAdmission.Skip(IMPORT_BATCH_ITEM_NOT_CONFIRMABLE)
    // D-372 batch 3 C1: a generic refund source has no no-route confirmation — the data gate
    // refuses a plain ordinary confirm for it — so an item without a refund route is typed as
    // skipped instead of being submitted to a guaranteed rejection.
    if (item.route == null && importRowIsRefundFallbackCandidate(row)) {
        return ImportBatchItemAdmission.Skip(IMPORT_BATCH_ITEM_NOT_CONFIRMABLE)
    }
    val route = item.route
    val useCase: ConfirmImportCandidate
    val decisionFields: ImportConfirmDecisionFields
    if (route != null) {
        // A routed repair path: the stored revision, not the candidate kind, decides the shape.
        // The candidate must still be undecided (pending or the legacy incomplete it repairs).
        if (row.candidateStatus != "pending_confirmation" && row.candidateStatus != "incomplete") {
            return ImportBatchItemAdmission.Skip(IMPORT_BATCH_ITEM_NOT_CONFIRMABLE)
        }
        useCase = importConfirmUseCaseForRoute(useCases, route.kind)
            ?: return ImportBatchItemAdmission.Skip(IMPORT_BATCH_CONFIRM_UNWIRED)
        decisionFields = importBatchRouteDecisionFields(route)
            ?: return ImportBatchItemAdmission.Skip(IMPORT_BATCH_DECISION_INCOMPLETE)
    } else {
        useCase = importConfirmUseCaseFor(useCases, row)
            ?: return ImportBatchItemAdmission.Skip(IMPORT_BATCH_CONFIRM_UNWIRED)
        if (importDecisionFormFace(row) == null) return ImportBatchItemAdmission.Skip(IMPORT_BATCH_ITEM_NOT_CONFIRMABLE)
        val currency = rowCurrency(row) ?: defaultCurrency
        decisionFields =
            importBatchDecisionFields(row, importBatchFrozenDraft(item, drafts), parseAmount, currency)
                ?: return ImportBatchItemAdmission.Skip(IMPORT_BATCH_DECISION_INCOMPLETE)
    }
    val request =
        ImportCandidateConfirmRequest(
            identity = ImportRequestIdentity(ledgerId, item.requestId),
            candidateId = item.candidateId,
            expectedContentHash = expectedHash ?: row.contentHash,
            explicitConfirmedAt = confirmedAt,
            decisionFields = decisionFields,
            routeSequence = route?.sequence,
        )
    return ImportBatchItemAdmission.Submit(useCase, request)
}

/** Maps one spine confirm result to the per-item outcome (an exception maps to Unknown at the caller). */
internal fun mapImportConfirmOutcome(result: ImportCandidateDecisionResult): ImportBatchItemOutcome =
    when (result) {
        is ImportCandidateDecisionResult.Accepted -> ImportBatchItemOutcome.Confirmed(result.receipt)
        is ImportCandidateDecisionResult.NoChange -> ImportBatchItemOutcome.Confirmed(result.receipt)
        is ImportCandidateDecisionResult.Rejected -> ImportBatchItemOutcome.Rejected(result.diagnostic.code)
    }

/** Maps one replay result to the check outcome (Q10.2: 原 receipt 判成功 / 冲突判冲突). */
internal fun mapImportUnknownCheckOutcome(result: ImportCandidateDecisionResult): ImportUnknownCheckOutcome =
    when (result) {
        is ImportCandidateDecisionResult.Accepted -> ImportUnknownCheckOutcome.Confirmed(result.receipt)
        is ImportCandidateDecisionResult.NoChange -> ImportUnknownCheckOutcome.Confirmed(result.receipt)
        is ImportCandidateDecisionResult.Rejected -> ImportUnknownCheckOutcome.Conflict(result.diagnostic.code)
    }

// ------------------------------------------------------------------ unknown-item replay check (Q10.2)

/** The rebuilt equivalent replay of one Unknown item: the per-kind use case plus the identical request. */
internal data class ImportBatchCheckContext(
    val useCase: ConfirmImportCandidate,
    val request: ImportCandidateConfirmRequest,
)

/**
 * Rebuilds the equivalent replay request for one Unknown item against the latest rows: the SAME
 * requestId (不换 ID)， the row's content hash (sources are immutable, so it equals the dispatched
 * hash), the unchanged in-session decision fields and the SAME authorization clock sample — the
 * request is equivalent to the original dispatch, so the spine's claim-gated `resolveConfirm`
 * returns the original receipt (判成功)， types the equivalence break (判冲突) or the attempt re-runs
 * cleanly on a never-landed claim. The selectability gate is deliberately NOT applied: an item
 * whose submission actually landed reads `confirmed` in the rows and must still replay to its
 * original receipt. `null` when the row is unreadable or the context cannot be rebuilt — the
 * caller keeps the item Unknown (仍未知， the check entry stays).
 */
internal fun importUnknownCheckContext(
    item: ImportBatchItem,
    rows: ImportReviewRowsResult,
    drafts: Map<ImportCandidateId, ImportDecisionDraft>,
    confirmedAt: String,
    useCases: ImportConfirmUseCaseSet?,
    ledgerId: LedgerId,
    parseAmount: ParseManualExpenseAmount,
    defaultCurrency: CurrencyUnit,
): ImportBatchCheckContext? {
    if (rows !is ImportReviewRowsResult.Rows) return null
    // Same rule as the dispatch admission: an item the user was told would be skipped because its
    // row was absent at authorization is never replayed into a submission.
    if (!item.rowPresentAtAuthorization) return null
    val row = rows.rows.firstOrNull { it.candidateId == item.candidateId } ?: return null
    // D-372 batch 2c: the replay is built from the SAME frozen authorization snapshot (route
    // revision or draft), never from the row's current route or a draft edited after the run.
    // The selectability gate is deliberately NOT applied: an item whose submission landed reads
    // `confirmed` in the rows and must still replay to its original receipt. The immutable hash
    // is the only fresh-row fact the request may be checked against.
    val expectedHash = item.expectedContentHash
    if (expectedHash != null && row.contentHash != expectedHash) return null
    val route = item.route
    val useCase: ConfirmImportCandidate
    val decisionFields: ImportConfirmDecisionFields
    if (route != null) {
        useCase = importConfirmUseCaseForRoute(useCases, route.kind) ?: return null
        decisionFields = importBatchRouteDecisionFields(route) ?: return null
    } else {
        useCase = importConfirmUseCaseFor(useCases, row) ?: return null
        val currency = rowCurrency(row) ?: defaultCurrency
        decisionFields =
            importBatchDecisionFields(row, importBatchFrozenDraft(item, drafts), parseAmount, currency)
                ?: return null
    }
    return ImportBatchCheckContext(
        useCase,
        ImportCandidateConfirmRequest(
            identity = ImportRequestIdentity(ledgerId, item.requestId),
            candidateId = item.candidateId,
            expectedContentHash = expectedHash ?: row.contentHash,
            explicitConfirmedAt = confirmedAt,
            decisionFields = decisionFields,
            routeSequence = route?.sequence,
        ),
    )
}

/**
 * Runs one replay check with the injected execute callback (the host supplies the real use-case
 * execution off the UI thread): a rebuilt context replays and maps the verdict; a null context
 * or a thrown execution stays Unknown (仍未知， the check entry stays; 不自动重试).
 */
internal fun runImportUnknownItemCheck(
    context: ImportBatchCheckContext?,
    execute: (ConfirmImportCandidate, ImportCandidateConfirmRequest) -> ImportCandidateDecisionResult,
): ImportUnknownCheckOutcome =
    if (context == null) {
        ImportUnknownCheckOutcome.StillUnknown
    } else {
        try {
            mapImportUnknownCheckOutcome(execute(context.useCase, context.request))
        } catch (failure: Exception) {
            ImportUnknownCheckOutcome.StillUnknown
        }
    }

/**
 * Resolves the check target for one candidate id from the current state: an Unknown item inside
 * the submitting snapshot, or an Unknown item inside the retained overview result summary
 * (table 6.2a: 核对入口在 IMPORT 结果摘要内)， paired with the authorization clock sample it must
 * replay with. `null` when no Unknown item matches.
 */
internal fun resolveImportUnknownCheckTarget(
    state: P503AppState,
    candidateId: ImportCandidateId,
): Pair<ImportBatchItem, String>? =
    when (state) {
        is P503AppState.ImportBatchSubmitting ->
            state.items
                .firstOrNull { it.item.candidateId == candidateId && it.outcome is ImportBatchItemOutcome.Unknown }
                ?.let { it.item to state.confirmedAt }
        is P503AppState.OverviewEmpty ->
            state.importReview
                ?.batchResult
                ?.items
                ?.firstOrNull { it.item.candidateId == candidateId && it.outcome is ImportBatchItemOutcome.Unknown }
                ?.let { summaryItem -> summaryItem.item to state.importReview!!.batchResult!!.confirmedAt }
        else -> null
    }

// ------------------------------------------------------------------ per-run pre-phase guard (P704D-QUAL-01/SPEC-02)

/**
 * P704D-QUAL-01/SPEC-02: the guarded pre-decision of one dispatch run. The list re-read and
 * the per-kind use-case factory run BEFORE the loop's execute-catch boundary; an unexpected
 * throw there must not kill the run's coroutine (the single-flight slot would leak and the
 * state would strand in the dispatch page). The loaders are injected so the guard is testable;
 * a throwing list read maps to the existing revalidation code and a throwing factory maps to
 * the run-level [IMPORT_BATCH_DISPATCH_UNAVAILABLE] code.
 */
internal sealed interface ImportBatchDispatchPrePhase {
    data class Ready(
        val rows: ImportReviewRowsResult,
        val useCases: ImportConfirmUseCaseSet?,
    ) : ImportBatchDispatchPrePhase

    data class Failed(
        val code: String,
    ) : ImportBatchDispatchPrePhase
}

internal fun importBatchDispatchPrePhase(
    loadRows: () -> ImportReviewRowsResult,
    loadUseCases: () -> ImportConfirmUseCaseSet?,
): ImportBatchDispatchPrePhase {
    val rows =
        try {
            loadRows()
        } catch (failure: Exception) {
            return ImportBatchDispatchPrePhase.Failed(IMPORT_BATCH_REVALIDATION_UNAVAILABLE)
        }
    val useCases =
        try {
            loadUseCases()
        } catch (failure: Exception) {
            return ImportBatchDispatchPrePhase.Failed(IMPORT_BATCH_DISPATCH_UNAVAILABLE)
        }
    return ImportBatchDispatchPrePhase.Ready(rows, useCases)
}

/**
 * P704D-QUAL-01/SPEC-02: the typed visible results of a failed pre-phase — one
 * [ImportBatchItemOutcome.Skipped] per still-undispatched item, dispatched through the
 * ordinary per-item channel so the batch determinately reaches the all-terminal leave (no
 * dead end; the candidates stay `pending_confirmation` and can be re-authorized).
 */
internal fun importBatchRunLevelFailureResults(
    items: List<ImportBatchItem>,
    code: String,
): List<ImportBatchDispatchResult> = items.map { ImportBatchDispatchResult(it, ImportBatchItemOutcome.Skipped(code)) }

// ------------------------------------------------------------------ route pre-append (D-376 batch 2)

/**
 * D-376 batch 2: whether one row needs a route revision BEFORE its confirm.
 *
 * Only three ordinary cases qualify: a missing-leg transfer, a parser-proven generic refund
 * source, and a routeable incomplete ordinary income/expense. Every other row keeps the frozen
 * draft path. The check is pure and reads only the row's own facts; the host still gates the
 * actual append on the wiring and the fresh-row admission.
 */
internal fun importBatchNeedsRoutePreAppend(row: ImportReviewRow): Boolean =
    row.route == null &&
        // M-1: the same persistent-route gate the append port enforces — NO_FUNDS, a confirmed
        // duplicate, a row already bound to an existing entry, invalid source facts, unproven
        // settlement or an unsupported format never enters the pre-append leg.
        importRouteEligible(row) &&
        (
            row.candidateKind == "transfer_flow_missing_leg" ||
                importRowIsRefundFallbackCandidate(row) ||
                row.candidateStatus == "incomplete"
        )

/**
 * D-376 batch 2: the verdict of one item's optional route pre-append.
 *
 * - [NotNeeded]: the item takes the ordinary frozen-draft path.
 * - [Ready]: a route revision was appended; [route] is the snapshot the confirm must use, and the
 *   item is dispatched with it even when the later confirm is rejected/skipped/unknown.
 * - [Rejected] / [Skipped]: the append failed typed; the item is finished WITHOUT calling the
 *   confirm use case.
 * - [Unknown]: the append call threw; the item is Unknown and PAUSES the loop (不自动重试).
 */
internal sealed interface ImportBatchRoutePreAppendOutcome {
    data object NotNeeded : ImportBatchRoutePreAppendOutcome

    data class Ready(
        val route: ImportBatchRouteSnapshot,
    ) : ImportBatchRoutePreAppendOutcome

    data class Rejected(
        val code: String,
    ) : ImportBatchRoutePreAppendOutcome

    data class Skipped(
        val code: String,
    ) : ImportBatchRoutePreAppendOutcome

    data object Unknown : ImportBatchRoutePreAppendOutcome
}

// ------------------------------------------------------------------ sequential dispatch loop (逐项原子派发)

/** One per-item result the loop dispatches back to the host (and the reducer event's payload). */
internal data class ImportBatchDispatchResult(
    val item: ImportBatchItem,
    val outcome: ImportBatchItemOutcome,
)

/** The loop run's terminal verdict. */
internal sealed interface ImportBatchDispatchRun {
    /** Every item was dispatched and got a determinate outcome; the host re-reads the list. */
    data object Completed : ImportBatchDispatchRun

    /** An Unknown outcome paused the loop at [unknownItem]; remaining items keep null outcomes. */
    data class PausedAtUnknown(
        val unknownItem: ImportBatchItem,
    ) : ImportBatchDispatchRun
}

/**
 * The sequential per-item dispatch loop (spec sections 3.2.3/3.3.2): strictly ordered, one
 * independent spine confirm per item (claim-first, atomic), visible partial success — a typed
 * rejection or skip never stops the later items; an Unknown outcome PAUSES the loop (后续派发暂停，
 * remaining items keep awaiting). The loop only ever receives the items still lacking an outcome
 * (已核对项/已终态项不重复派发)； the `rows` are the latest list read at the run's start (during a
 * run every row-changing reducer event is absorbed, so the loop itself is the only in-session
 * writer and the read is current for every remaining item).
 */
internal class ImportBatchDispatchLoop(
    private val items: List<ImportBatchItem>,
    private val rows: ImportReviewRowsResult,
    private val drafts: Map<ImportCandidateId, ImportDecisionDraft>,
    private val confirmedAt: String,
    private val useCases: ImportConfirmUseCaseSet?,
    private val ledgerId: LedgerId,
    private val parseAmount: ParseManualExpenseAmount,
    private val defaultCurrency: CurrencyUnit,
    /**
     * D-376 batch 2: the optional two-step leg. It runs BEFORE the confirm admission for a
     * no-route item that passes the basic fresh-row checks and returns either a new route snapshot
     * to confirm with or a typed terminal verdict. Null keeps every pre-batch construction and
     * every unrouted run byte-identical.
     */
    private val preAppendRoute: ((ImportBatchItem, ImportReviewRow, ImportDecisionDraft) -> ImportBatchRoutePreAppendOutcome)? = null,
) {
    /**
     * Runs the loop. [dispatch] receives every per-item result as it is produced (the host hops
     * each one back to the main dispatcher); [execute] runs one spine confirm (the host supplies
     * the real use-case call; an exception it throws maps to the Unknown pause). The return
     * verdict tells the host whether to re-read the list (Completed) or leave it paused.
     */
    fun run(
        dispatch: (ImportBatchDispatchResult) -> Unit,
        execute: (ConfirmImportCandidate, ImportCandidateConfirmRequest) -> ImportCandidateDecisionResult,
    ): ImportBatchDispatchRun {
        for (item in items) {
            var effectiveItem = item
            var preAppendOutcome: ImportBatchItemOutcome? = null
            if (preAppendRoute != null && item.route == null) {
                val row = (rows as? ImportReviewRowsResult.Rows)?.rows?.firstOrNull { it.candidateId == item.candidateId }
                val basicAdmission =
                    rows is ImportReviewRowsResult.Rows &&
                        item.rowPresentAtAuthorization &&
                        row != null &&
                        (item.expectedContentHash == null || row.contentHash == item.expectedContentHash) &&
                        (classifyImportCandidate(row).selectable || importBatchNeedsRoutePreAppend(row)) &&
                        row.duplicateStatus != ImportDuplicateStatus.DEFERRED &&
                        row.duplicateStatus != ImportDuplicateStatus.CONFIRMED_DUPLICATE &&
                        !row.usedForReconciliation
                if (basicAdmission && row != null) {
                    val preAppend =
                        try {
                            preAppendRoute.invoke(item, row, importBatchFrozenDraft(item, drafts))
                        } catch (failure: Exception) {
                            // The append call threw: the item is Unknown and the loop pauses, exactly
                            // like a confirm whose hand-over lost its verdict (不自动重试).
                            ImportBatchRoutePreAppendOutcome.Unknown
                        }
                    when (preAppend) {
                        ImportBatchRoutePreAppendOutcome.NotNeeded -> Unit
                        is ImportBatchRoutePreAppendOutcome.Ready -> effectiveItem = item.copy(route = preAppend.route)
                        is ImportBatchRoutePreAppendOutcome.Rejected -> preAppendOutcome = ImportBatchItemOutcome.Rejected(preAppend.code)
                        is ImportBatchRoutePreAppendOutcome.Skipped -> preAppendOutcome = ImportBatchItemOutcome.Skipped(preAppend.code)
                        ImportBatchRoutePreAppendOutcome.Unknown -> preAppendOutcome = ImportBatchItemOutcome.Unknown
                    }
                }
            }
            val outcome =
                if (preAppendOutcome != null) {
                    preAppendOutcome
                } else {
                    when (val admission = admitImportBatchItem(effectiveItem, rows, drafts, confirmedAt, useCases, ledgerId, parseAmount, defaultCurrency)) {
                        is ImportBatchItemAdmission.Skip -> ImportBatchItemOutcome.Skipped(admission.code)
                        is ImportBatchItemAdmission.Submit ->
                            try {
                                mapImportConfirmOutcome(execute(admission.useCase, admission.request))
                            } catch (failure: Exception) {
                                // 逐项提交未知：会话内 Unknown（提交交接后结果不可判）—— pause, never auto-retry.
                                ImportBatchItemOutcome.Unknown
                            }
                    }
                }
            // The effective item (with the just-appended route, when one landed) travels with the
            // verdict even on Rejected/Skipped/Unknown, so an Unknown replay can rebuild the SAME
            // request shape and the result summary shows what was actually authorized.
            dispatch(ImportBatchDispatchResult(effectiveItem, outcome))
            if (outcome is ImportBatchItemOutcome.Unknown) {
                return ImportBatchDispatchRun.PausedAtUnknown(effectiveItem)
            }
        }
        return ImportBatchDispatchRun.Completed
    }
}

// ------------------------------------------------------------------ result summary copy (D04: 半提交不误报)

/**
 * The copy lines of the retained batch result summary: a per-item breakdown only — the summary
 * never claims the whole batch 成功 or 失败 (R-10/D04: 可见部分成功). Unknown items keep their check
 * affordance note (核对入口在结果摘要内).
 */
internal fun importBatchResultLines(summary: ImportBatchResultSummary): List<String> {
    val confirmed = summary.items.count { it.outcome is ImportBatchItemOutcome.Confirmed }
    val rejected = summary.items.count { it.outcome is ImportBatchItemOutcome.Rejected }
    val conflicts = summary.items.count { it.outcome is ImportBatchItemOutcome.CheckConflict }
    val skipped = summary.items.count { it.outcome is ImportBatchItemOutcome.Skipped }
    val unknown = summary.items.count { it.outcome is ImportBatchItemOutcome.Unknown }
    val lines = mutableListOf<String>()
    if (summary.items.isEmpty()) {
        return listOf("最近批量结果：本次批量没有已提交的项。")
    }
    lines +=
        "最近批量结果（授权时间 ${summary.confirmedAt}）：已入账 $confirmed 项，拒绝 $rejected 项，核对冲突 $conflicts 项，跳过 $skipped 项，未知 $unknown 项。"
    summary.items.forEach { entry ->
        lines +=
            when (val outcome = entry.outcome) {
                is ImportBatchItemOutcome.Confirmed ->
                    "候选 ${entry.item.candidateId.value}：已入账。"
                is ImportBatchItemOutcome.Rejected ->
                    "候选 ${entry.item.candidateId.value}：拒绝（诊断码 ${outcome.code}），未写入。"
                is ImportBatchItemOutcome.CheckConflict ->
                    "候选 ${entry.item.candidateId.value}：核对冲突（诊断码 ${outcome.code}），未写入。"
                is ImportBatchItemOutcome.Skipped ->
                    "候选 ${entry.item.candidateId.value}：已跳过，未提交（原因码 ${outcome.code}）。"
                ImportBatchItemOutcome.Unknown ->
                    "候选 ${entry.item.candidateId.value}：结果未知，可核对。"
            }
    }
    return lines
}
