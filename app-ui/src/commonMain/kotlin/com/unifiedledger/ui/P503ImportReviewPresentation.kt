package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDuplicateCandidateId
import com.unifiedledger.application.ImportDuplicateCandidateKind
import com.unifiedledger.application.ImportDuplicateReviewRow
import com.unifiedledger.application.ImportDuplicateReviewsForSessionMemberPageResult
import com.unifiedledger.application.ImportDuplicateReviewsResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportFormatAvailability
import com.unifiedledger.application.ImportFormatCapabilities
import com.unifiedledger.application.ImportFormatDescriptor
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportIntakeBatchFailure
import com.unifiedledger.application.ImportIntakeRecordDisposition
import com.unifiedledger.application.ImportIntakeRecordSummary
import com.unifiedledger.application.ImportPlatformKind
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportReviewRowsPageResult
import com.unifiedledger.application.ManualExpenseAmountFormatError
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.PresentationTimeRole
import com.unifiedledger.application.SelfEntryMatchBasis
import com.unifiedledger.domain.CurrencyUnit
import kotlin.time.Instant

// P7-04.C pure presentation decisions (D-146; spec sections 3.3.1/4.5/4.6/6.4, P704SPEC-12).
// The composables in P503ImportReview.kt stay thin renderers; every load-bearing decision —
// the six-class candidate classification (with the incomplete-first red line), the selection
// gate (先审后勾), the missing-source-fact explanation, the format matrix entries, the session
// summary copy, the decision form face and its validation, and the batch-disposition group
// boundary — is a pure function here, assertable in the app-ui JVM tests without a Compose
// UI-test harness. No Compose or platform API is used in this file.

/**
 * The six presentation classes of the candidate classification matrix (spec section 3.3.1; a pure
 * projection over the persisted fields, zero writes). The classification keys are
 * candidateStatus/candidateKind/completeness/fundingState/requiresConfirmation/duplicateStatus:
 * candidateStatus decides the class boundaries, kind/completeness/fundingState drive the
 * INCOMPLETE explanation (R-Q10-3), and duplicateStatus drives the review/block/retain branches.
 */
internal enum class ImportCandidateClass {
    /** 待确认——缺用户决策（可勾选，须先补决策字段）。 */
    PENDING_USER_DECISION,

    /** 疑似重复——待审核（不可勾选，R-Q10-1 UI 门；呈现比较快照与审核动作）。 */
    SUSPECTED_DUPLICATE_PENDING_REVIEW,

    /** 重复已确认——阻断（不可勾选，core 既有门，D-104/D-105）。 */
    DUPLICATE_CONFIRMED_BLOCKED,

    /** 可保留的相似记录（CONFIRMED_DISTINCT/DISMISSED_LOOKALIKE 且 pending；可勾选）。 */
    RETAINABLE_SIMILAR,

    /** 来源事实不完整——不可确认（R-Q10-3；呈现缺什么来源事实，无编辑入口）。 */
    INCOMPLETE_SOURCE_FACTS,

    /** 已确认/已拒绝（历史呈现）。 */
    RESOLVED,
}

/** The selection gate of the classification matrix: only the two user-decidable classes may be checked. */
internal val ImportCandidateClass.selectable: Boolean
    get() = this == ImportCandidateClass.PENDING_USER_DECISION || this == ImportCandidateClass.RETAINABLE_SIMILAR

/**
 * Classifies one review row (spec section 3.3.1 matrix, pure projection). RED LINE (评审裁决):
 * `candidateStatus == "incomplete"` is decided FIRST — a NO_FUNDS candidate carries a folded
 * `DEFERRED` duplicate status (from its CLOSED_OR_FAILED_NO_FUNDS group) and must never be
 * presented as 疑似重复待审核; it is 来源事实不完整 — not selectable, with an explanation and no
 * edit entry. A pending candidate's folded duplicate status then decides the review/block/retain
 * branch; the core-block gate stays `CONFIRMED_DUPLICATE` only (P4-07 narrow formalization gate).
 */
internal fun classifyImportCandidate(row: ImportReviewRow): ImportCandidateClass =
    when (row.candidateStatus) {
        // D-372 batch 2c: a candidate carrying a resolved route is no longer "source facts
        // incomplete" — the route is the user's decision, so it goes through the SAME duplicate
        // priority/decision matrix as a pending row (suspected duplicates stay review-first, a
        // confirmed duplicate stays blocked). An unrouted incomplete row keeps the red line.
        "incomplete" ->
            if (row.route != null && importRouteProjectionDataGateAllows(row)) {
                importCandidateDecisionClass(row.duplicateStatus)
            } else {
                ImportCandidateClass.INCOMPLETE_SOURCE_FACTS
            }
        "confirmed", "rejected" -> ImportCandidateClass.RESOLVED
        "pending_confirmation" ->
            if (row.route != null && !importRouteProjectionDataGateAllows(row)) {
                // A seeded route on a credit/mixed/no-funds shape would be rejected by the data
                // gate; present it as non-selectable instead of selectable-then-rejected.
                ImportCandidateClass.INCOMPLETE_SOURCE_FACTS
            } else {
                importCandidateDecisionClass(row.duplicateStatus)
            }
        else -> throw IllegalStateException("unknown import candidate status token: ${row.candidateStatus}")
    }

/** The duplicate-status branch shared by a pending row and a routed (repaired) candidate. */
private fun importCandidateDecisionClass(duplicateStatus: ImportDuplicateStatus?): ImportCandidateClass =
    when (duplicateStatus) {
        ImportDuplicateStatus.CONFIRMED_DUPLICATE -> ImportCandidateClass.DUPLICATE_CONFIRMED_BLOCKED
        ImportDuplicateStatus.DEFERRED -> ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW
        ImportDuplicateStatus.CONFIRMED_DISTINCT,
        ImportDuplicateStatus.DISMISSED_LOOKALIKE,
        -> ImportCandidateClass.RETAINABLE_SIMILAR
        // No duplicate candidate, or a folded terminal review verdict the UI never issues
        // (REJECTED 保留 core 值域、UI 不可达): nothing unreviewed remains, and the core blocks
        // confirmation on CONFIRMED_DUPLICATE only, so the candidate stays the ordinary
        // user-decision class.
        null,
        ImportDuplicateStatus.REJECTED,
        -> ImportCandidateClass.PENDING_USER_DECISION
    }

/**
 * The frozen display order of the classification groups (a presentation choice, registered; the
 * class boundaries themselves are the frozen matrix above).
 */
internal val IMPORT_CANDIDATE_CLASS_DISPLAY_ORDER: List<ImportCandidateClass> =
    listOf(
        ImportCandidateClass.PENDING_USER_DECISION,
        ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW,
        ImportCandidateClass.RETAINABLE_SIMILAR,
        ImportCandidateClass.DUPLICATE_CONFIRMED_BLOCKED,
        ImportCandidateClass.INCOMPLETE_SOURCE_FACTS,
        ImportCandidateClass.RESOLVED,
    )

/** One classification group of the IMPORT candidate list. */
internal data class ImportCandidateClassGroup(
    val classToken: ImportCandidateClass,
    val rows: List<ImportReviewRow>,
)

/**
 * D-372 batch 3: the user-facing text of one or more comma-joined session-row review markers.
 * Only the `review:`-prefixed fact ever reaches this function (the adapter drops real
 * diagnostics), so a diagnostic can never render as a review explanation. Each fixed token has
 * its own business meaning; an unknown token shows its token behind the same label.
 */
internal fun importSessionReviewMarkerText(marker: String?): String? {
    if (marker == null) return null
    val tokens = marker.removePrefix("review:").split(",").filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return null
    return "复核标记：" + tokens.joinToString("；") { importSessionReviewTokenText(it) }
}

/**
 * D-376 batch 3A: the short user-facing badges of one review row. A missing `red-packet`
 * mapping previously rendered the raw token (or nothing); it now shows 红包. A refund marker, a
 * refund inbound row or a generic refund fallback candidate shows 退款, and any stored route flags
 * keep their business meaning through [importRouteReviewFlagText]. Stable order, de-duplicated.
 */
internal fun importReviewRowFlagBadges(row: ImportReviewRow): List<String> {
    val badges = mutableListOf<String>()
    val marker = row.sessionReviewMarker.orEmpty()
    if (marker.contains("red-packet")) badges += "红包"
    if (marker.contains("transfer-fee")) badges += "手续费"
    if (marker.contains("refund-marker") || marker.contains("refund-inbound") || importRowIsRefundFallbackCandidate(row)) {
        badges += "退款"
    }
    importRouteReviewFlagText(row.route?.reviewFlags)?.let { text -> badges += text }
    return badges.distinct()
}

private fun importSessionReviewTokenText(token: String): String =
    when (token) {
        "red-packet" -> "红包"
        "transfer-fee" -> "手续费"
        "refund-marker" -> "原支出后发生退款/退还，请核对后确认"
        "refund-inbound" -> "退款到账来源，须经关联退款或明示返款入账"
        "refund-original-role-pending" -> "原转账/红包角色待复核"
        "third-party-payment" -> "他人代付，未证明本人资金承担，暂不入账"
        "account-access-unverified" -> "账户存取方向未证明，补证据后再决定"
        "closed-with-payment" -> "交易关闭但有支付方式，先核实是否发生资金变动"
        "unknown-payment-method" -> "未知支付方式，仅建议账户，不改变入账结果"
        "multiple-funding-legs" -> "存在多个疑似资金腿，需人工确认付款组成"
        "credit-leg-direction-unproven" -> "信用支付腿的收支方向未证明"
        "unknown-investment-subtype" -> "未识别的投资理财子类型，暂不按转账入账"
        "income-distribution-not-transfer" -> "收益发放不是转账，请按收入类决定"
        "unrecognized-settled-type" -> "未识别的已结算类型，按实际方向计入普通收支，请复核"
        "missing-leg-as-ordinary" -> "由缺腿转账修正为普通收支"
        else -> token
    }

/**
 * D-376 batch 3A: the HIG OnlyExpenseAndIncome predicate. Kept byte-identical to the SQL page
 * filter in Ledger.sq (`importReviewRowsForSessionPage`'s candidate-boundary subquery): the three
 * kinds cover ordinary expense/income, red packets, credit expenses, missing-leg ordinary repairs
 * and settled refunds (a settled refund keeps its ordinary_flow kind). `transfer_flow`,
 * `credit_repayment` and `mixed_payment` are excluded.
 */
internal val IMPORT_EXPENSE_AND_INCOME_KINDS: Set<String> =
    setOf("ordinary_flow", "credit_expense", "transfer_flow_missing_leg")

/** Whether one loaded row belongs to the HIG OnlyExpenseAndIncome projection. */
internal fun importExpenseAndIncomeFilterIncludes(row: ImportReviewRow): Boolean = row.candidateKind in IMPORT_EXPENSE_AND_INCOME_KINDS

/**
 * D-372 batch 2c: the authoritative default selection of one row.
 *
 * A resolved route is the user's repair decision, so a routed pending/incomplete row is selected
 * by default. Without a route only a pending row whose session row started selected qualifies;
 * an unrepaired `incomplete` row or a terminal row is never preselected just because the persisted
 * `selected` fact is 1. The authoritative duplicate status overrides both: a `DEFERRED` (suspected)
 * or `CONFIRMED_DUPLICATE` row is never selected by default.
 */
internal fun importReviewRowSelectedByDefault(
    row: ImportReviewRow,
    /**
     * D-376 batch 3A: the HIG 「只看支出/收入」 projection. False (the default) is every pre-B3
     * caller's unfiltered decision; true admits the same three kinds the SQL page filter admits.
     */
    onlyExpenseAndIncome: Boolean = false,
): Boolean {
    if (onlyExpenseAndIncome && !importExpenseAndIncomeFilterIncludes(row)) return false
    if (row.duplicateStatus == com.unifiedledger.application.ImportDuplicateStatus.DEFERRED ||
        row.duplicateStatus == com.unifiedledger.application.ImportDuplicateStatus.CONFIRMED_DUPLICATE
    ) {
        return false
    }
    // A candidate already bound to an existing entry must never be preselected for a new one.
    if (row.usedForReconciliation) return false
    // A persisted explicit choice survives a reopen (D-372 batch 5). It is still subject to the
    // duplicate authority, the route data gate and the route branch's unexecuted-status rule, but
    // it beats the projection default and the route preselection: a user's deselection is a
    // decision, not a default.
    val explicit = row.sessionSelectedOverride
    // A resolved route can repair either an undecided pending row or the legacy incomplete one,
    // but only when the data gate can confirm that shape: a seeded credit/mixed route or a
    // NO_FUNDS row must never be preselected.
    if (row.route != null) {
        if (!importRouteProjectionDataGateAllows(row)) return false
        // 已入账无需再授权: whatever the persisted override says, a row that already executed
        // (any terminal status) is never preselected, so a reopen cannot re-authorize a formal entry.
        val unexecuted = row.candidateStatus == "pending_confirmation" || row.candidateStatus == "incomplete"
        if (explicit != null) return explicit && unexecuted
        return unexecuted
    }
    if (row.fundingState == com.unifiedledger.application.ImportFundingState.NO_FUNDS) return false
    // D-372 batch 3 C1: a generic refund source is never preselected without a stored refund
    // route; its only confirmable path is the explicit linked/fallback route append.
    if (importRowIsRefundFallbackCandidate(row)) return false
    // Without a route only a still-pending row the session started selected qualifies: an
    // unrepaired incomplete row must never be preselected from the persisted selected fact.
    // The explicit override wins over that intake default.
    return row.candidateStatus == "pending_confirmation" && (explicit ?: row.sessionDefaultSelected) == true
}

/**
 * D-372 batch 2c: after a successful repair, re-seeds ONLY the repaired row. An explicit user
 * toggle (including a deselection) always wins; otherwise the row follows the authoritative
 * default (a resolved route is selected unless a duplicate blocks it). No cursor or other row is
 * touched.
 */
internal fun reseedImportRouteRowSelection(
    view: ImportReviewView,
    row: ImportReviewRow?,
): Set<ImportCandidateId> {
    if (row == null) return view.selectedCandidateIds
    // A late refresh for a row outside the loaded range (another page/session) must not add a
    // selection with no corresponding row on screen.
    if (view.rows.none { it.candidateId == row.candidateId }) return view.selectedCandidateIds
    if (row.candidateId in view.userTouchedCandidateIds || row.sessionSelectedOverride != null) return view.selectedCandidateIds
    return if (importReviewRowSelectedByDefault(row)) {
        view.selectedCandidateIds + row.candidateId
    } else {
        view.selectedCandidateIds - row.candidateId
    }
}

/**
 * D-372 batch 2c: page-by-page selection seeding for the CURRENT import session. Only rows whose
 * source belongs to [sessionInputRef] are (re)seeded from their authoritative default; a row the
 * user explicitly toggled keeps the user's choice; rows of another session keep their previous
 * selection. When no session is being seeded (the ordinary open/refresh path after a restart), the
 * selection follows the CURRENT range and selected ids that have not landed stay selected.
 */
internal fun reseedImportReviewSelection(
    view: ImportReviewView,
    rows: List<ImportReviewRow>,
    sessionInputRef: String?,
    /**
     * D-376 batch 3A: the HIG OnlyExpenseAndIncome projection. False is the unfiltered default
     * every pre-B3 caller reads; true excludes the three non-ordinary kinds from the seeding.
     */
    onlyExpenseAndIncome: Boolean = false,
): Set<ImportCandidateId> {
    val seeded =
        rows
            .mapNotNull { row ->
                val candidateId = row.candidateId
                when {
                    candidateId in view.userTouchedCandidateIds -> candidateId.takeIf { it in view.selectedCandidateIds }
                    // D-372 batch 5: an explicit persisted choice restores across a restart even
                    // when no session is being seeded; the intake default still seeds only its own
                    // session (below), so a legacy default never masquerades as a decision.
                    row.sessionSelectedOverride != null -> candidateId.takeIf { importReviewRowSelectedByDefault(row, onlyExpenseAndIncome) }
                    sessionInputRef != null && row.sourceInputRef == sessionInputRef -> candidateId.takeIf { importReviewRowSelectedByDefault(row, onlyExpenseAndIncome) }
                    else -> candidateId.takeIf { it in view.selectedCandidateIds }
                }
            }.toSet()
    // The freshly-intaken session is the authoritative range: a selection whose row vanished is
    // invalid there. An ordinary list load has no such range, so unlanded selections survive.
    if (sessionInputRef != null) return seeded
    val present = rows.map { it.candidateId }.toSet()
    return seeded + view.selectedCandidateIds.filter { it !in present }
}

/** Groups the rows by the classification matrix in the frozen display order (empty groups omitted). */
internal fun importCandidateClassGroups(rows: List<ImportReviewRow>): List<ImportCandidateClassGroup> =
    IMPORT_CANDIDATE_CLASS_DISPLAY_ORDER.mapNotNull { classToken ->
        val classRows = rows.filter { classifyImportCandidate(it) == classToken }
        if (classRows.isEmpty()) null else ImportCandidateClassGroup(classToken, classRows)
    }

/** The header copy of one classification group. */
internal fun importCandidateClassLabel(classToken: ImportCandidateClass): String =
    when (classToken) {
        ImportCandidateClass.PENDING_USER_DECISION -> "待确认——缺用户决策"
        ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW -> "疑似重复——待审核"
        ImportCandidateClass.DUPLICATE_CONFIRMED_BLOCKED -> "重复已确认——阻断"
        ImportCandidateClass.RETAINABLE_SIMILAR -> "可保留的相似记录"
        ImportCandidateClass.INCOMPLETE_SOURCE_FACTS -> "来源事实不完整——不可确认"
        ImportCandidateClass.RESOLVED -> "已确认 / 已拒绝"
    }

/**
 * R-Q10-3: what source fact is missing, derived from candidate_kind + completeness + funding_state
 * (spec section 3.3.1 来源事实不完整 row). Presentation copy only; the candidate facts themselves
 * are never editable and the row never offers an edit entry.
 */
internal fun importIncompleteSourceFactsExplanation(row: ImportReviewRow): String =
    when {
        row.fundingState == ImportFundingState.NO_FUNDS ->
            "来源事实不完整：交易已关闭或失败，且没有可入账的资金变化（NO_FUNDS），不可确认。"
        row.candidateKind == "transfer_flow_missing_leg" ->
            "来源事实不完整：转账记录缺少对方腿（转出/转入信息不全），不可确认。"
        row.fundingState == ImportFundingState.UNRESOLVED ->
            "来源事实不完整：来源交易状态未解，不可确认。"
        else -> "来源事实不完整：缺少必要的事实字段，不可确认。"
    }

// ------------------------------------------------------------------ P8-04 i3b match-basis area (D-19/D-7)

/**
 * Whether the detail's read-only match-basis area renders at all for one candidate: a basis
 * must exist in the session-memory map (a self-entry intake with a catalog in this session).
 * No basis — a non-self-entry format, a catalog-less session, or a restart — leaves the whole
 * area unrendered (D-19: the area is session display data, never persisted).
 */
internal fun importDetailShowsMatchBasis(
    sessionMatchBases: Map<ImportCandidateId, SelfEntryMatchBasis>,
    candidateId: ImportCandidateId,
): Boolean = sessionMatchBases[candidateId] != null

/** One rendered line of the match-basis area's category slot (D-19: 源文本 → 目标显示名 + 匹配方式). */
internal fun importMatchBasisCategoryLine(basis: SelfEntryMatchBasis): String {
    val matched =
        basis.categoryTargetName?.let { target ->
            val method =
                when (basis.categoryMatchMethod) {
                    MATCH_METHOD_PATH -> "路径消歧"
                    MATCH_METHOD_EXACT -> "精确"
                    else -> null
                }
            val suffix = if (method == null) "" else "（$method）"
            " → $target$suffix"
        } ?: basis.categoryUnmatchedReason?.let { reason -> " —— 未匹配（$reason）" } ?: ""
    return "分类：${basis.categorySourceText}$matched"
}

/** One rendered line of the match-basis area's account slot (a source text and its resolution). */
internal fun importMatchBasisAccountLine(
    label: String,
    sourceText: String,
    targetName: String?,
    unmatchedReason: String?,
): String {
    val matched =
        targetName?.let { target -> " → $target" }
            ?: unmatchedReason?.let { reason -> " —— 未匹配（$reason）" }
            ?: ""
    return "$label：$sourceText$matched"
}

/**
 * The match-basis area's lines for one candidate (the pure copy the detail screen renders). A
 * slot line renders only when that slot actually resolved or failed (a target or a reason):
 * a blank cell is no match and no failure (nothing to show), and a transfer's category text
 * is carried by its own 不消费 line while the transfer's 账户1 text lives on the 转出 line —
 * the basis structurally mirrors it into the funding slot, which stays unrendered there.
 */
internal fun importMatchBasisLines(basis: SelfEntryMatchBasis): List<String> =
    buildList {
        if (basis.unconsumedCategoryText) {
            add("转账行不消费类别文本")
        }
        if (basis.categoryTargetName != null || basis.categoryUnmatchedReason != null) {
            add(importMatchBasisCategoryLine(basis))
        }
        if (basis.fundingAccountTargetName != null || basis.fundingAccountUnmatchedReason != null) {
            add(
                importMatchBasisAccountLine(
                    "资金账户",
                    basis.fundingAccountSourceText,
                    basis.fundingAccountTargetName,
                    basis.fundingAccountUnmatchedReason,
                ),
            )
        }
        if (basis.fromAccountTargetName != null || basis.fromAccountUnmatchedReason != null) {
            add(
                importMatchBasisAccountLine(
                    "转出账户",
                    basis.fromAccountSourceText,
                    basis.fromAccountTargetName,
                    basis.fromAccountUnmatchedReason,
                ),
            )
        }
        if (basis.toAccountTargetName != null || basis.toAccountUnmatchedReason != null) {
            add(
                importMatchBasisAccountLine(
                    "转入账户",
                    basis.toAccountSourceText,
                    basis.toAccountTargetName,
                    basis.toAccountUnmatchedReason,
                ),
            )
        }
    }

/** The detail's note display line for one candidate's 备注 cell (D-7; blank text renders nothing). */
internal fun importDetailNoteLine(
    sessionNotes: Map<ImportCandidateId, String>,
    candidateId: ImportCandidateId,
): String? = sessionNotes[candidateId]?.takeIf { it.isNotBlank() }?.let { "备注：$it" }

/**
 * D-7 (F-L1): whether the detail renders the note slot for one candidate — INDEPENDENTLY of
 * the match-basis area's own predicate ([importDetailShowsMatchBasis]): a catalog-less
 * self-entry session carries the note without any basis, so the note must survive the
 * basis's absence and render alone. The screen keeps the two `if`s separate on exactly this
 * seam.
 */
internal fun importDetailShowsNote(
    sessionNotes: Map<ImportCandidateId, String>,
    candidateId: ImportCandidateId,
): Boolean = importDetailNoteLine(sessionNotes, candidateId) != null

/** The match-method tokens the self-entry arm projects onto the basis (D-19 display vocabulary). */
private const val MATCH_METHOD_PATH: String = "path"
private const val MATCH_METHOD_EXACT: String = "exact"

/** The amount line of one candidate row (exact minor units; sign and currency preserved, spec 6.4). */
internal fun importCandidateAmountText(row: ImportReviewRow): String {
    val amountMinor = row.amountMinor
    val currencyCode = row.currencyCode
    return if (amountMinor != null && currencyCode != null) {
        val rawPrecision = row.currencyPrecision ?: 0
        "${formatSourceMinorUnits(amountMinor, rawPrecision, currencyCode)} $currencyCode"
    } else {
        "金额未解"
    }
}

/**
 * D-376 batch 3A: a readable row title for user-visible copy. Prefers the source's own item text
 * (then counterparty) and falls back to the amount alone; the raw candidate UUID never becomes a
 * user-facing label. Blank and the parser's `"/"` placeholder are not names.
 */
internal fun importCandidateReadableTitle(row: ImportReviewRow): String {
    val name =
        row.readableFields
            ?.let { fields -> listOfNotNull(fields.itemText, fields.counterpartyText) }
            ?.firstOrNull { text -> text.isNotBlank() && text.trim() != "/" }
            ?.trim()
    return if (name == null) importCandidateAmountText(row) else "$name · ${importCandidateAmountText(row)}"
}

/**
 * D-376 batch 3A: the red-line tone of one classification. Only a non-selectable class is an
 * error EXCEPT [ImportCandidateClass.RESOLVED]: an already confirmed/rejected historical row is a
 * neutral outcome, never an error. Pure, so both the P8 and HIG row renderers agree.
 */
internal fun importCandidateClassUsesErrorTone(rowClass: ImportCandidateClass): Boolean = rowClass != ImportCandidateClass.RESOLVED && !rowClass.selectable

/**
 * The metadata line of one candidate row under a presentation profile.
 *
 * LEGACY is the frozen line byte for byte: the raw kind token, the stored ISO text and the raw
 * direction/status tokens plus the duplicate enum name. ANDROID renders the same facts as Chinese
 * business labels — the candidate kind, the `Asia/Shanghai` wall clock (no bare ISO instant), the
 * direction under the kind's own vocabulary (转入/转出 for a transfer, 收入/支出 otherwise), the
 * normalized settled status and the duplicate disposition — while an unknown persisted token is
 * echoed verbatim instead of being invented into a label.
 */
internal fun importCandidateMetaText(
    row: ImportReviewRow,
    profile: UiPresentationProfile = UiPresentationProfile.LEGACY,
): String =
    when (profile) {
        UiPresentationProfile.LEGACY -> importCandidateMetaLegacyText(row)
        UiPresentationProfile.ANDROID -> {
            val parts = mutableListOf("类型 ${importCandidateKindLabel(row)}")
            row.occurredAt?.let { parts += "发生 ${importOccurredAtText(it, profile)}" }
            row.directionToken?.let { parts += "方向 ${importDirectionLabel(row.candidateKind, it)}" }
            row.statusToken?.let { parts += "状态 ${importStatusLabel(it)}" }
            parts += "重复 ${row.duplicateStatus?.let(::importDuplicateStatusLabel) ?: "无"}"
            parts.joinToString("；")
        }
    }

/** The pre-D-369 metadata line, kept verbatim for the desktop (LEGACY) profile. */
private fun importCandidateMetaLegacyText(row: ImportReviewRow): String {
    val parts = mutableListOf("类型 ${row.candidateKind}")
    row.occurredAt?.let { parts += "发生 ${importOccurredAtText(it, UiPresentationProfile.LEGACY)}" }
    row.directionToken?.let { parts += "方向 $it" }
    row.statusToken?.let { parts += "状态 $it" }
    parts += "重复 ${row.duplicateStatus?.name ?: "无"}"
    return parts.joinToString("；")
}

/**
 * One persisted import timestamp as display text: parsed and rendered as the `Asia/Shanghai`
 * business wall clock (`yyyy-MM-dd HH:mm`) on every profile, never a bare ISO instant. A value that
 * is not a parseable instant is echoed verbatim — the stored fact is never replaced by a guess.
 */
internal fun importOccurredAtText(
    raw: String,
    profile: UiPresentationProfile,
): String =
    runCatching { Instant.parse(raw.trim()) }.getOrNull()?.let { instant ->
        cBusinessTimeText(instant, PresentationTimeRole.OCCURRED, profile)
    } ?: "时间未解析"

/** 无 `T` 的本地墙钟时间文本；无法解析时显示「时间未解析」，绝不回显原始 ISO。 */
internal fun importLocalTimeText(raw: String?): String {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return "时间未解析"
    return runCatching { Instant.parse(text) }.getOrNull()?.let { instant ->
        com.unifiedledger.application.presentationWallClockText(instant)
    } ?: "时间未解析"
}

/**
 * The Chinese business label of one persisted candidate kind token (the store's `candidate_kind`
 * vocabulary derived from `ImportRecordKind`). A credit-expense source whose stored payment profile
 * is the refund variant says so; every other token keeps its kind. An unknown token is echoed
 * verbatim rather than silently relabelled.
 */
internal fun importCandidateKindLabel(row: ImportReviewRow): String =
    when (row.candidateKind) {
        "ordinary_flow" -> "普通收支"
        "transfer_flow" -> "转账"
        "transfer_flow_missing_leg" -> "转账（缺少对方腿）"
        "credit_expense" -> if (row.paymentProfileVariant == "credit_expense_refund") "信用退款" else "信用消费"
        "credit_repayment" -> "信用还款"
        "mixed_payment" -> "混合支付"
        else -> row.candidateKind
    }

/**
 * The Chinese business label of one source direction token under the candidate's own kind. A
 * transfer's `in`/`out` is 转入/转出; every other kind's `in`/`out` is 收入/支出 (the product's
 * existing income/expense vocabulary). An unknown token is echoed verbatim.
 */
internal fun importDirectionLabel(
    candidateKind: String,
    token: String,
): String =
    when (token) {
        "in" -> if (candidateKind.startsWith("transfer_flow")) "转入" else "收入"
        "out" -> if (candidateKind.startsWith("transfer_flow")) "转出" else "支出"
        else -> token
    }

/**
 * The Chinese label of the normalized source status token. `settled` is the frozen value every
 * parser normalizes a successful transaction to, and its source-token meaning is 交易成功; any
 * other token is echoed verbatim.
 */
internal fun importStatusLabel(token: String): String =
    when (token) {
        "settled" -> "交易成功"
        else -> token
    }

/**
 * The Chinese business label of one folded duplicate disposition. The blocking and review labels
 * reuse the classification groups' frozen copy; the two retained verdicts state the reviewer's own
 * decision. The `when` is exhaustive, so a new [ImportDuplicateStatus] must choose its label.
 */
internal fun importDuplicateStatusLabel(status: ImportDuplicateStatus): String =
    when (status) {
        ImportDuplicateStatus.DEFERRED -> "疑似重复——待审核"
        ImportDuplicateStatus.CONFIRMED_DUPLICATE -> "重复已确认——阻断"
        ImportDuplicateStatus.CONFIRMED_DISTINCT -> "已确认不重复"
        ImportDuplicateStatus.DISMISSED_LOOKALIKE -> "已忽略相似"
        ImportDuplicateStatus.REJECTED -> "已拒绝"
    }

// ------------------------------------------------------------------ format capability matrix

/** One rendered import entry of the capability matrix (spec sections 3.1.1/4.2.1). */
internal data class ImportFormatEntry(
    val descriptor: ImportFormatDescriptor,
    val availability: ImportFormatAvailability,
)

/**
 * The import entries the UI renders for a platform: every matrix format appears (不静默省略),
 * each with its declared availability on that platform. A format whose matrix unit is still
 * [ImportFormatAvailability.PENDING_DEVICE_VERIFICATION] would render with that honest status
 * (R-Q08-3); after A-04.1's instrumented verification the CCB XLS Android unit flipped to
 * AVAILABLE (A-04.2), and P8-04 i4 flipped the self-entry XLSX Android unit on its own
 * on-device SAF full-chain instrumented evidence, so all five formats currently render as
 * available on both platforms.
 */
internal fun importFormatEntries(platform: ImportPlatformKind): List<ImportFormatEntry> = ImportFormatCapabilities.ALL.map { ImportFormatEntry(descriptor = it, availability = it.availabilityOn(platform)) }

// ------------------------------------------------------------------ intake session summary / failures

/**
 * The copy lines of the most recent session summary（显示名 + 逐项结果计数）, including the typed
 * failure text when the pipeline failed (spec sections 6.1/4.6). The display name is
 * session-only (D06); nothing here leaks raw rows, paths, or personal identifiers.
 */
internal fun importIntakeSessionLines(session: ImportIntakeSessionSummary): List<String> {
    val lines = mutableListOf<String>()
    lines += "最近导入：${session.displayName.ifBlank { "（未提供文件名）" }}"
    when (val outcome = session.outcome) {
        is ImportIntakePipelineOutcome.Intaken ->
            when (val intaken = outcome.outcome) {
                is com.unifiedledger.application.ImportFileIntakeOutcome.Accepted -> {
                    val counts = importIntakeDispositionCounts(intaken.records)
                    lines +=
                        "读取完成：新增 ${counts[ImportIntakeRecordDisposition.INTAKE_ACCEPTED] ?: 0} 条" +
                        "，与上次相同 ${counts[ImportIntakeRecordDisposition.INTAKE_NO_CHANGE] ?: 0} 条" +
                        "，格式未识别 ${counts[ImportIntakeRecordDisposition.PARSER_REJECTED] ?: 0} 条" +
                        "，提交前校验未通过 ${counts[ImportIntakeRecordDisposition.INTAKE_REJECTED] ?: 0} 条。"
                }
                is com.unifiedledger.application.ImportFileIntakeOutcome.NoChangeAll -> {
                    val counts = importIntakeDispositionCounts(intaken.records)
                    lines +=
                        "全部记录与上次相同，无需重复提交（共 ${counts[ImportIntakeRecordDisposition.INTAKE_NO_CHANGE] ?: 0} 条）。"
                }
                is com.unifiedledger.application.ImportFileIntakeOutcome.Rejected -> lines += importIntakeFailureText(intaken.failure)
            }
        is ImportIntakePipelineOutcome.ReadExceedsLimit ->
            lines += "文件超过读取上限（16 MiB），实际 ${outcome.actualBytes} 字节；本次未解析、未读取任何记录。"
        is ImportIntakePipelineOutcome.ReadFailed -> lines += importPickReadFailureText(outcome.reason)
    }
    return lines
}

/** The per-record result lines (逐项结果), disclosed-capped for rendering (a display choice, registered). */
internal fun importIntakeRecordLines(
    records: List<ImportIntakeRecordSummary>,
    displayLimit: Int = 200,
): List<String> {
    val rendered =
        records.take(displayLimit).map { record ->
            when (record.disposition) {
                ImportIntakeRecordDisposition.INTAKE_ACCEPTED -> "第 ${record.recordOrdinal} 条：已读取（新增候选）。"
                ImportIntakeRecordDisposition.INTAKE_NO_CHANGE -> "第 ${record.recordOrdinal} 条：与上次相同，无需重复提交。"
                ImportIntakeRecordDisposition.PARSER_REJECTED -> "第 ${record.recordOrdinal} 条：单行无法解析（诊断码 ${record.diagnosticCode.orEmpty()}）。"
                ImportIntakeRecordDisposition.INTAKE_REJECTED -> "第 ${record.recordOrdinal} 条：提交前校验未通过（诊断码 ${record.diagnosticCode.orEmpty()}）。"
            }
        }
    val remaining = records.size - rendered.size
    return if (remaining > 0) rendered + "其余 $remaining 条见上方计数。" else rendered
}

/** The typed batch-failure copy (spec section 4.6 failure family; code tokens only, D06). */
internal fun importIntakeFailureText(failure: ImportIntakeBatchFailure): String =
    when (failure) {
        is ImportIntakeBatchFailure.FormatUnavailable ->
            when (failure.reason) {
                com.unifiedledger.application.ImportFormatUnavailableReason.PENDING_DEVICE_VERIFICATION ->
                    "该格式在 ${failure.formatDisplayName} 当前平台待运行验证，本次未解析、未读取任何记录。"
                com.unifiedledger.application.ImportFormatUnavailableReason.CHARSET_UNSUPPORTED ->
                    "运行环境缺少 ${failure.formatDisplayName} 所需字符集（GB18030），本次未解析、未读取任何记录。"
            }
        is ImportIntakeBatchFailure.BatchExceedsLimit ->
            "单次导入最多 10,000 条已接受记录，本次 ${failure.actualAcceptedRecords} 条；已中止，未写入任何记录。"
        is ImportIntakeBatchFailure.ParserRejected ->
            "文件解析失败（诊断码 ${failure.diagnostic.code}），本次导入已中止。"
        // DEF-IMPORT-ENOSPC-CRASH-01 (D-276 item 2): a mid-batch storage failure is scoped to the
        // aborted record. "已成功的记录保留" is literally true for every prefix, including a
        // first-record failure (the kept prefix is then empty, so the sentence claims nothing
        // false); the copy never says the file wrote nothing and carries no exception text,
        // path, or URI (D06).
        is ImportIntakeBatchFailure.StorageUnavailable ->
            "导入已中止；已成功的记录保留。"
        // D-372 batch 5: the handle already names a different session. Nothing was
        // written, so the copy never borrows StorageUnavailable's "kept records" sentence, and it
        // offers no retry of this handle — only a fresh pick can produce a different session id.
        is ImportIntakeBatchFailure.SessionIdentityConflict ->
            "本次导入的会话标识与已保存的另一份导入不一致，未写入任何记录。请重新选择文件后再导入。"
    }

/** The typed L0 stream-failure copy (no raw exception text, path, or URI; D06). */
internal fun importPickReadFailureText(reason: ImportPickReadFailure): String =
    when (reason) {
        ImportPickReadFailure.STREAM_OPEN_FAILED -> "文件读取失败（无法打开文件流，可能权限已撤销）。"
        ImportPickReadFailure.STREAM_READ_FAILED -> "文件读取失败（读取中途失败）。"
    }

/** The banner copy of one IMPORT overview notice (spec 6.2 读失败不篡改 + section 4.6). */
internal fun importReviewNoticeText(notice: ImportReviewNotice): String =
    when (notice) {
        ImportReviewNotice.ReviewReadFailed ->
            "导入清单读取失败；以下保留上一次成功加载的清单，可重新刷新。"
        is ImportReviewNotice.IntakeFailed ->
            when (val outcome = notice.outcome) {
                is ImportIntakePipelineOutcome.Intaken ->
                    (outcome.outcome as? com.unifiedledger.application.ImportFileIntakeOutcome.Rejected)
                        ?.let { importIntakeFailureText(it.failure) }
                        ?: "本次导入失败；未写入任何记录。"
                is ImportIntakePipelineOutcome.ReadExceedsLimit ->
                    "文件超过读取上限（16 MiB），实际 ${outcome.actualBytes} 字节；本次未解析、未读取任何记录。"
                is ImportIntakePipelineOutcome.ReadFailed -> importPickReadFailureText(outcome.reason)
            }
        is ImportReviewNotice.ReviewRejected ->
            "重复审核未通过（诊断码 ${notice.code}），未写入任何记录。"
        // P704D-SPEC-02: an infrastructure failure is NOT a verdict — the copy never claims
        // 审核未通过； the core never returned, zero writes happened and the action is retryable.
        is ImportReviewNotice.ReviewSubmitFailed ->
            "重复审核提交失败（原因码 ${notice.code}），未写入任何记录；可重新提交。"
    }

private fun importIntakeDispositionCounts(records: List<ImportIntakeRecordSummary>): Map<ImportIntakeRecordDisposition, Int> = records.groupingBy { it.disposition }.eachCount()

// ------------------------------------------------------------------ duplicate review target / group boundary

/**
 * The single review target of the detail page: the first comparison row that is both
 * `EXACT_BUSINESS_TUPLE` and latest `DEFERRED` (multi-unreviewed rows are dispositioned one at a
 * time; the UI presents the first unreviewed row's actions). A CLOSED_OR_FAILED_NO_FUNDS row is
 * never a review target: the core rejects CONFIRMED_DUPLICATE on it with decisionKindMismatch
 * and its subject candidate belongs to 来源事实不完整 (D-105).
 */
internal fun importDuplicateReviewTarget(duplicates: ImportDuplicateReviewsResult): ImportDuplicateReviewRow? =
    (duplicates as? ImportDuplicateReviewsResult.Reviews)
        ?.reviews
        ?.firstOrNull {
            it.kind == ImportDuplicateCandidateKind.EXACT_BUSINESS_TUPLE.name && it.latestStatus == ImportDuplicateStatus.DEFERRED
        }

/**
 * P704SPEC-12 group boundary (frozen): a duplicate review row joins the batch disposition group
 * iff its kind is `EXACT_BUSINESS_TUPLE`, its subject source's `input_ref` equals the current
 * pick session handle, and its latest duplicate status is `DEFERRED`. The comparison fingerprint
 * is never a grouping key (its input contains subject_source_id, unique per candidate); the
 * comparison snapshot is the 整组确认页's per-item presentation duty, not a query condition.
 */
internal fun isImportDuplicateBatchGroupMember(
    sessionInputRef: String,
    subjectInputRef: String,
    reviewRow: ImportDuplicateReviewRow,
): Boolean =
    subjectInputRef == sessionInputRef &&
        reviewRow.kind == ImportDuplicateCandidateKind.EXACT_BUSINESS_TUPLE.name &&
        reviewRow.latestStatus == ImportDuplicateStatus.DEFERRED

/**
 * The row-level view of the batch disposition group: the current session's suspected-duplicate
 * candidates (the classification matrix + the subject handle). Under the spine's branch
 * invariants a pending candidate's folded `DEFERRED` status can only come from an
 * `EXACT_BUSINESS_TUPLE` duplicate (NO_FUNDS subjects are `incomplete` and never reach here),
 * so this row-level group equals the P704SPEC-12 duplicate-row group's subjects.
 */
internal fun importDuplicateGroupRows(
    rows: List<ImportReviewRow>,
    sessionInputRef: String,
): List<ImportReviewRow> =
    rows.filter {
        classifyImportCandidate(it) == ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW &&
            it.sourceInputRef == sessionInputRef
    }

/** The typed outcome of one 整组确认页 enumeration (P704C-SPEC-05; never a silent partial group). */
internal sealed interface ImportDuplicateGroupEnumeration {
    /** Every group member with its privacy-safe comparison snapshot, in row order. */
    data class Ready(
        val items: List<ImportDuplicateGroupDispositionItem>,
    ) : ImportDuplicateGroupEnumeration

    /**
     * At least one per-candidate duplicate-review read failed typed: the enumeration aborts
     * wholesale — a partial group must never be presented; the host surfaces the typed
     * list-failure banner instead (F1/G6).
     */
    data object ReadFailed : ImportDuplicateGroupEnumeration
}

/**
 * P704C-SPEC-05: enumerates the current pick session's suspected-duplicate group as a testable
 * pure function (the @Composable host only wires the read callback). Per row-level group member
 * every comparison row that satisfies the P704SPEC-12 boundary becomes one item; a
 * [ImportDuplicateReviewsResult.Absent]/[NoDuplicates] verdict contributes nothing without
 * failing; the FIRST [ImportDuplicateReviewsResult.Unavailable] aborts the whole enumeration
 * ([ImportDuplicateGroupEnumeration.ReadFailed]) — never a silently partial group.
 */
internal fun enumerateImportDuplicateGroupItems(
    sessionInputRef: String,
    rows: List<ImportReviewRow>,
    loadReviews: (com.unifiedledger.application.ImportCandidateId) -> ImportDuplicateReviewsResult,
): ImportDuplicateGroupEnumeration {
    val items = mutableListOf<ImportDuplicateGroupDispositionItem>()
    for (row in importDuplicateGroupRows(rows, sessionInputRef)) {
        when (val reviews = loadReviews(row.candidateId)) {
            is ImportDuplicateReviewsResult.Reviews ->
                reviews.reviews
                    .filter { isImportDuplicateBatchGroupMember(sessionInputRef, row.sourceInputRef, it) }
                    .forEach { reviewRow ->
                        items +=
                            ImportDuplicateGroupDispositionItem(
                                candidateId = row.candidateId,
                                duplicateCandidateId = reviewRow.duplicateCandidateId,
                                comparisonSnapshot = reviewRow.comparisonSnapshot,
                                expectedComparisonFingerprint = reviewRow.comparisonFingerprint,
                                // D-372 batch 5: the member's own session-row ordinal, so the keep-import
                                // landing can persist its explicit selection without guessing it.
                                sessionRecordOrdinal = row.sessionRecordOrdinal,
                            )
                    }
            ImportDuplicateReviewsResult.NoDuplicates,
            ImportDuplicateReviewsResult.Absent,
            -> Unit
            ImportDuplicateReviewsResult.Unavailable -> return ImportDuplicateGroupEnumeration.ReadFailed
        }
    }
    return ImportDuplicateGroupEnumeration.Ready(items)
}

/**
 * P7-04 B1/B4 windowed read (design `docs/specs/archive/2026-11-13-p7-04-b1-b4-windowed-read-design.md`
 * D-5/D-6, acceptance V-7): ONE member window of the 整组确认页 enumeration, assembled from the two
 * session-scoped page reads instead of the review list state. The member rows are the window's
 * session candidates ([ImportReviewRowsPageResult.Page.rows]); the duplicate-review rows are the
 * SAME cursor's member-major rows, folded per member ONCE (one `groupBy`, never a full-page scan
 * per member) and handed to the unchanged [enumerateImportDuplicateGroupItems] through its
 * `loadReviews` callback. A member the candidate page carries but the review page has no row for
 * consumes its turn and contributes nothing — an empty review list, not a failed read.
 *
 * [nextAfterCandidateId] is the MEMBER candidate page's keyset cursor, never a row count. The page
 * is cut over CANDIDATES, so a window may hold fewer members than the page size — or none at all,
 * when its candidates carry no duplicate — while the keyset is NOT exhausted. The host therefore
 * drives the round on this cursor alone, and `rows.size < pageSize` must never read as the end.
 *
 * Either page failing typed ([ImportReviewRowsPageResult.Unavailable] /
 * [ImportDuplicateReviewsForSessionMemberPageResult.Unavailable]) is
 * [ImportDuplicateGroupEnumeration.ReadFailed]: the round voids wholesale, exactly like a failing
 * per-candidate read.
 *
 * A window here is a READ window, not a LANDING window: the page's item sequence is split by
 * [importDuplicateGroupItemWindows] before the host lands it, because one member page can hold the
 * whole group (a single member with 20 000 duplicate rows).
 */
internal data class ImportDuplicateGroupMemberWindow(
    val enumeration: ImportDuplicateGroupEnumeration,
    val nextAfterCandidateId: String?,
)

/**
 * D-5/D-6: assembles ONE member window — the page's items, through the unchanged pure enumeration
 * over the page's members, plus the cursor the next window resumes from. See
 * [ImportDuplicateGroupMemberWindow] for the contract.
 */
internal fun enumerateImportDuplicateGroupMemberWindow(
    sessionInputRef: String,
    memberPage: ImportReviewRowsPageResult,
    reviewPage: ImportDuplicateReviewsForSessionMemberPageResult,
): ImportDuplicateGroupMemberWindow {
    if (memberPage !is ImportReviewRowsPageResult.Page ||
        reviewPage !is ImportDuplicateReviewsForSessionMemberPageResult.Page
    ) {
        return ImportDuplicateGroupMemberWindow(ImportDuplicateGroupEnumeration.ReadFailed, null)
    }
    val reviewsByMember =
        reviewPage.page.rows.groupBy { it.subjectCandidateId.value }
    val enumeration =
        enumerateImportDuplicateGroupItems(sessionInputRef, memberPage.rows) { candidateId ->
            ImportDuplicateReviewsResult.Reviews(
                reviewsByMember[candidateId.value].orEmpty().map { it.review },
            )
        }
    return ImportDuplicateGroupMemberWindow(enumeration, memberPage.nextAfterCandidateId)
}

/**
 * P7-04 B1/B4 windowed read (D-5 follow-up): splits ONE member page's items into the windows the
 * host lands. The member page bounds the READ; this bound decides what one main-dispatcher hop
 * pushes into the render tree, because the visible first-response budget is spent in ITEMS, not in
 * members — a page whose single member carries the whole group is still one page, and must not land
 * as one window.
 *
 * [windowItems] is an item count and must be at least 1. The result never contains an empty window:
 * an empty page yields NO window (the host then lands nothing, so `anyPageLanded` stays false and
 * the round-end seam reports the count/page contract violation instead of opening a 0-row card),
 * an exact multiple yields exactly n windows, and a page shorter than the bound yields one.
 */
internal fun importDuplicateGroupItemWindows(
    items: List<ImportDuplicateGroupDispositionItem>,
    windowItems: Int,
): List<List<ImportDuplicateGroupDispositionItem>> {
    require(windowItems >= 1) { "a group enumeration window must hold at least one item, was $windowItems" }
    return items.chunked(windowItems)
}

/**
 * P704C-SPEC-04 (spec section 4.5.4): the possibly-existing source facts of one comparison row —
 * amount/time/direction/status, privacy-safe, exact minor units — or the explicit no-target copy
 * for a CLOSED_OR_FAILED_NO_FUNDS row (D-105: no directed target).
 */
internal fun importPossibleExistingSourceText(
    facts: com.unifiedledger.application.ImportDuplicatePossibleExistingSourceFacts?,
): String {
    if (facts == null) return "无既有来源事实（该重复候选无指向目标）。"
    val amountMinor = facts.amountMinor
    val amount =
        if (amountMinor != null) {
            "${formatMinorUnits(amountMinor, facts.currencyPrecision ?: 0)} ${facts.currencyCode.orEmpty()}"
        } else {
            "金额未解"
        }
    val parts = mutableListOf("既有来源：$amount")
    facts.occurredAt?.let { parts += "发生 ${importOccurredAtText(it, UiPresentationProfile.LEGACY)}" }
    facts.directionToken?.let { parts += "方向 $it" }
    facts.statusToken?.let { parts += "状态 $it" }
    return parts.joinToString("；")
}

// ------------------------------------------------------------------ decision form face + validation

/**
 * The decision form face of one candidate kind (spec section 4.5.3): the six
 * `ImportConfirmDecisionFields` variants mapped one-to-one, zero new semantics. The refund
 * variant of a credit expense is distinguished by the persisted payment profile variant
 * (`credit_expense` kind + `credit_expense_refund` profile), exactly like the core's confirm
 * kind gate. `null` for kinds without a decision form (missing-leg transfers and every
 * non-selectable shape).
 */
internal data class ImportDecisionFormFace(
    val requiresCategory: Boolean,
    val requiresFundingAccount: Boolean,
    val requiresFromAccount: Boolean,
    val requiresToAccount: Boolean,
    val requiresCreditAccount: Boolean,
    val requiresOriginalTransaction: Boolean,
    val requiresAssetAccount: Boolean,
    /** Mixed payment: the two leg amounts are editable and nullable (incomplete decision data stays pending). */
    val legAmountsEditable: Boolean,
    /** Mixed payment E13 gate: the confirmation time is required (missing = 不可提交). */
    val requiresConfirmedAt: Boolean,
)

internal fun importDecisionFormFace(row: ImportReviewRow): ImportDecisionFormFace? =
    when (row.candidateKind) {
        "ordinary_flow" ->
            ImportDecisionFormFace(
                requiresCategory = true,
                requiresFundingAccount = true,
                requiresFromAccount = false,
                requiresToAccount = false,
                requiresCreditAccount = false,
                requiresOriginalTransaction = false,
                requiresAssetAccount = false,
                legAmountsEditable = false,
                requiresConfirmedAt = false,
            )
        "transfer_flow" ->
            ImportDecisionFormFace(
                requiresCategory = false,
                requiresFundingAccount = false,
                requiresFromAccount = true,
                requiresToAccount = true,
                requiresCreditAccount = false,
                requiresOriginalTransaction = false,
                requiresAssetAccount = false,
                legAmountsEditable = false,
                requiresConfirmedAt = false,
            )
        "credit_expense" ->
            if (row.paymentProfileVariant == "credit_expense_refund") {
                ImportDecisionFormFace(
                    requiresCategory = true,
                    requiresFundingAccount = false,
                    requiresFromAccount = false,
                    requiresToAccount = false,
                    requiresCreditAccount = true,
                    requiresOriginalTransaction = true,
                    requiresAssetAccount = false,
                    legAmountsEditable = false,
                    requiresConfirmedAt = false,
                )
            } else {
                ImportDecisionFormFace(
                    requiresCategory = true,
                    requiresFundingAccount = false,
                    requiresFromAccount = false,
                    requiresToAccount = false,
                    requiresCreditAccount = true,
                    requiresOriginalTransaction = false,
                    requiresAssetAccount = false,
                    legAmountsEditable = false,
                    requiresConfirmedAt = false,
                )
            }
        "credit_repayment" ->
            ImportDecisionFormFace(
                requiresCategory = false,
                requiresFundingAccount = false,
                requiresFromAccount = false,
                requiresToAccount = false,
                requiresCreditAccount = true,
                requiresOriginalTransaction = false,
                requiresAssetAccount = true,
                legAmountsEditable = false,
                requiresConfirmedAt = false,
            )
        "mixed_payment" ->
            ImportDecisionFormFace(
                requiresCategory = true,
                requiresFundingAccount = false,
                requiresFromAccount = false,
                requiresToAccount = false,
                requiresCreditAccount = true,
                requiresOriginalTransaction = false,
                requiresAssetAccount = true,
                legAmountsEditable = true,
                requiresConfirmedAt = true,
            )
        else -> null
    }

/**
 * The one-shot decision-form errors (the [P503DraftValidation] pattern: evaluated once, read per
 * field). Missing booleans mirror the form face; the mixed leg amounts are OPTIONAL (a blank is
 * valid null decision data — the candidate stays pending) but a non-blank text must parse
 * exactly at the currency precision; the mixed confirmation time is required (E13).
 */
internal data class ImportDecisionErrors(
    val missingCategory: Boolean,
    val missingFundingAccount: Boolean,
    val missingFromAccount: Boolean,
    val missingToAccount: Boolean,
    val missingCreditAccount: Boolean,
    val missingOriginalTransaction: Boolean,
    val missingAssetAccount: Boolean,
    val assetLegAmountError: ManualExpenseAmountFormatError?,
    val creditLegAmountError: ManualExpenseAmountFormatError?,
    val missingConfirmedAt: Boolean,
) {
    val hasErrors: Boolean
        get() =
            missingCategory ||
                missingFundingAccount ||
                missingFromAccount ||
                missingToAccount ||
                missingCreditAccount ||
                missingOriginalTransaction ||
                missingAssetAccount ||
                assetLegAmountError != null ||
                creditLegAmountError != null ||
                missingConfirmedAt
}

/** The pure decision-form validation shared by the detail screen and the D-batch submit gate. */
internal class P503ImportDecisionValidation(
    private val parseAmount: ParseManualExpenseAmount,
) {
    fun errors(
        draft: ImportDecisionDraft,
        face: ImportDecisionFormFace,
        currency: CurrencyUnit,
    ): ImportDecisionErrors =
        ImportDecisionErrors(
            missingCategory = face.requiresCategory && draft.categoryId == null,
            missingFundingAccount = face.requiresFundingAccount && draft.fundingAccountId == null,
            missingFromAccount = face.requiresFromAccount && draft.fromAccountId == null,
            missingToAccount = face.requiresToAccount && draft.toAccountId == null,
            missingCreditAccount = face.requiresCreditAccount && draft.creditLiabilityAccountId == null,
            missingOriginalTransaction = face.requiresOriginalTransaction && draft.originalTransactionId == null,
            missingAssetAccount = face.requiresAssetAccount && draft.assetAccountId == null,
            assetLegAmountError = if (face.legAmountsEditable) draft.assetLegAmountText.amountError(currency) else null,
            creditLegAmountError = if (face.legAmountsEditable) draft.creditLegAmountText.amountError(currency) else null,
            missingConfirmedAt = face.requiresConfirmedAt && draft.confirmedAtText.isBlank(),
        )

    /** Mixed 确认时间缺失 = 不可提交 (E13); every other required field must be present too. */
    fun isSubmittable(
        draft: ImportDecisionDraft,
        face: ImportDecisionFormFace,
        currency: CurrencyUnit,
    ): Boolean = !errors(draft, face, currency).hasErrors

    /**
     * M-02: the shared resolved-target-precision mixed leg gate. Non-blank legs must parse
     * losslessly at the target account precision; null means the form is valid.
     */
    fun mixedLegPrecisionError(
        row: ImportReviewRow,
        draft: ImportDecisionDraft,
        currency: CurrencyUnit,
        mixedTargetPrecision: Int?,
    ): String? = importDecisionDraftMixedLegError(row, draft, parseAmount, currency, mixedTargetPrecision)

    private fun String.amountError(currency: CurrencyUnit): ManualExpenseAmountFormatError? =
        if (isBlank()) {
            null
        } else {
            when (val parsed = parseAmount.parse(this, currency)) {
                is ParseManualExpenseAmount.Result.Valid -> null
                is ParseManualExpenseAmount.Result.Invalid -> parsed.error
            }
        }
}

// ------------------------------------------------------------------ flattened disposition-card copy (Option A)

/** The title copy of the open 整组确认页 card header (frozen verbatim from the pre-windowing card). */
internal fun groupDispositionCardHeaderTitle(): String = "整组标记为重复（逐条核对）"

/** The disclosure copy of the open card header: the per-item manual-review semantics + the item count. */
internal fun groupDispositionCardHeaderDisclosure(itemCount: Int): String = "将逐条提交人工审核判定为重复，每条独立生效；某一条失败不影响其余各条。共 $itemCount 条。"

/** The session-handle copy of the open card header (the opaque pick session handle, R-Q09-1). */
internal fun groupDispositionCardHeaderSessionText(inputRef: String): String = "本次会话：$inputRef"

/** The confirm-button copy of the open card footer (frozen verbatim from the pre-windowing card). */
internal fun groupDispositionCardFooterConfirmText(): String = "确认整组标记"

/**
 * The `contentDescription` of the in-flight confirm affordance (D-332 approved v2, Q3): while
 * the enumeration round is still landing pages, the disabled confirm button names WHY it is
 * unusable and WHEN it returns — the J4 discipline (the state lives in a dedicated, described
 * surface). The VISIBLE text stays the frozen 「确认整组标记」 and the round-end state carries NO
 * description (the enabled button is self-explanatory; the frozen copy face never widens).
 */
internal fun groupDispositionCardFooterInFlightDescription(): String = "轮次整理中，完成后可确认"

/** The close-button copy of the open card footer (frozen verbatim from the pre-windowing card). */
internal fun groupDispositionCardFooterCloseText(): String = "关闭"

// ------------------------------------------------------- 整组「仍然导入」 (D-372 batch 5)

/**
 * The session the import surface is acting on: the explicitly OPENED handle, else the last pick in
 * this process.
 *
 * Opening a session from the management entry is what makes a RESTORED pick actionable again: after
 * a restart `lastIntakeSession` is null, and the group card (and its two decisions) must still bind
 * to the session the user opened. The order is deliberate — the explicit open handle wins, so a
 * restored session's group is never conflated with a newer pick's.
 */
internal fun activeImportSessionInputRef(view: ImportReviewView): String? = view.openSessionInputRef ?: view.lastIntakeSession?.inputRef

/** Why the 整组「仍然导入」 action is not enabled right now. */
enum class ImportGroupKeepImportBlock {
    /** The whole counted group is not on screen yet (pages still landing) — never a half-group decision. */
    GROUP_INCOMPLETE,

    /** The enumeration round is still running; its pages are the group. */
    ENUMERATION_IN_PROGRESS,

    /** This card already ran its keep-importing decision (one action per session). */
    ALREADY_DECIDED,

    /** Every member is either already retained or already confirmed — nothing left to keep. */
    NO_DEFERRED_MEMBER,
}

/**
 * The 整组「仍然导入」 affordance of the OPEN card: whether it is enabled, why not, and the counts
 * the user is deciding on. `null` means there is nothing to offer — no card is open.
 *
 * Enabled requires ALL of: the whole counted group is visible ([ImportDuplicateGroupDispositionPage
 * .isWholeGroupVisible] — "只有完整总组显现后启用", never a half group), no enumeration round running,
 * no earlier keep-importing decision on this card, and at least one member the core can still review
 * (a member whose outcome is already `Reviewed` is not re-reviewed; a confirmed duplicate is never a
 * target).
 */
data class ImportGroupKeepImportState(
    val enabled: Boolean,
    val block: ImportGroupKeepImportBlock?,
    /** Members this action would submit for a retaining review. */
    val retainableCount: Int,
    /** Members the core already holds as confirmed duplicates — never touched, never importable. */
    val confirmedDuplicateCount: Int,
    /** The recognized outcome of a completed run, or null before it ran. */
    val run: ImportGroupKeepImportRun? = null,
)

/** One open card's affordance; null when no card is open. */
internal fun importGroupKeepImportState(view: ImportReviewView?): ImportGroupKeepImportState? {
    val current = view ?: return null
    val page = current.groupDisposition ?: return null
    val confirmed =
        page.items.count {
            (it.outcome as? ImportDuplicateGroupItemResult.Reviewed)?.outcome ==
                com.unifiedledger.application.ImportDuplicateStatus.CONFIRMED_DUPLICATE
        }
    val retainable = page.items.count { it.outcome == null }
    val block =
        when {
            page.keepImportRun != null || page.keepImportRequested -> ImportGroupKeepImportBlock.ALREADY_DECIDED
            current.groupEnumerationInProgress -> ImportGroupKeepImportBlock.ENUMERATION_IN_PROGRESS
            !page.isWholeGroupVisible -> ImportGroupKeepImportBlock.GROUP_INCOMPLETE
            retainable == 0 -> ImportGroupKeepImportBlock.NO_DEFERRED_MEMBER
            else -> null
        }
    return ImportGroupKeepImportState(
        enabled = block == null,
        block = block,
        retainableCount = retainable,
        confirmedDuplicateCount = confirmed,
        run = page.keepImportRun,
    )
}

/** The visible label of the keep-importing action (names how many members it decides). */
internal fun importGroupKeepImportActionText(state: ImportGroupKeepImportState): String = "整组仍然导入（${state.retainableCount} 项）"

/** The `contentDescription` of the keep-importing action: what it does, and the blocking reason. */
internal fun groupKeepImportContentDescription(state: ImportGroupKeepImportState): String =
    when (val block = state.block) {
        null -> "整组仍然导入：逐条核对后保留 ${state.retainableCount} 条疑似重复，入账仍需另行确认"
        else -> "整组仍然导入不可用：${importGroupKeepImportBlockText(block)}"
    }

/** Why the action is blocked, in the user's words. */
internal fun importGroupKeepImportBlockText(block: ImportGroupKeepImportBlock): String =
    when (block) {
        ImportGroupKeepImportBlock.GROUP_INCOMPLETE -> "整组尚未完整显示，暂不可整组决定；请等待剩余成员显示后重试。"
        ImportGroupKeepImportBlock.ENUMERATION_IN_PROGRESS -> "正在整理重复组，完成后可整组决定。"
        ImportGroupKeepImportBlock.ALREADY_DECIDED -> "本次会话已做过整组决定，不能重复执行。"
        ImportGroupKeepImportBlock.NO_DEFERRED_MEMBER -> "没有待核对的疑似重复成员可保留。"
    }

/**
 * The run's result line: what the core RETAINED (the only members the action may tick), and what it
 * refused. It never claims a posting: retained members still need the separate batch authorization.
 */
internal fun importGroupKeepImportRunText(run: ImportGroupKeepImportRun): String {
    val retained = run.retainedCandidateIds.size
    val base = "整组仍然导入：已保留 $retained 条，仍需在批量确认中明确授权后入账"
    val refused = run.rejectedCount + run.confirmedDuplicateCount
    return if (refused == 0) base else "$base；$refused 条未保留（已确认重复或判定失败）"
}

/**
 * D-372 batch 5: whether a keep-importing round may REVIEW members and LAND its result.
 *
 * The graph generation is captured at the tap (`LedgerLeaseScope.activeGenerationForLanding`, the
 * backup-export precedent) and must equal the generation the lease actually ran on — checked at the
 * lease ENTRY, before the first per-item review, and again on the landing hop. A ledger switch or a
 * reopen between the tap and the lease means the click belongs to a dead graph: reviewing there
 * would post decisions into the NEW graph under an old click and then land them onto a state that
 * never asked for them, so such a round neither reviews nor lands. A null capture ("the runtime was
 * not Ready at the tap") is refused for the same reason.
 */
internal fun importGroupKeepImportRoundLands(
    intentGeneration: Generation?,
    leaseGeneration: Generation?,
): Boolean = intentGeneration != null && leaseGeneration == intentGeneration

/**
 * D-330 (Q1 案 C), recoupled by D-331 (恒默认零行不记忆): the production initial member-row form
 * of the open 整组确认页 card — always the ZERO-MEMBER-ROW shape (header + the 查看全部 entry +
 * footer), never remembered. The composable calls this function — not a bare literal — so the
 * zero-row default is one named, JVM-testable product decision: every card (re)open resets to it
 * (presentation-local `remember` keyed on the card handle, the comparisonExpansion precedent,
 * P503ImportReview.kt), and no state carries the previous expansion across rounds.
 */
internal fun initialGroupCardRowsExpanded(): Boolean = false

/** The visible label of the 查看全部 entry row (D-330): names the count the one action lists — D-331: the whole-group total. */
internal fun groupCardViewAllRowsText(beyondCount: Int): String = "查看全部 $beyondCount 条"

/**
 * The `contentDescription` of the 查看全部 entry row (D-330, the J4 discipline): names the
 * subject (组成员行), the WHOLE-group count being revealed (共 $totalCount 条), and that the
 * action lists every member one by one — the A-VIS frozen duty's reachability promise.
 */
internal fun groupCardViewAllRowsDescription(totalCount: Int): String = "查看全部组成员行：整组共 $totalCount 条，逐条列出"

/** The visible label of the post-expansion collapse row (D-330): the exact reverse affordance. */
internal fun groupCardCollapseRowsText(): String = "收起成员行"

/**
 * The `contentDescription` of the post-expansion collapse row (D-330, the J4 discipline): names
 * the subject (组成员行) and the restore-to-default effect. D-331 review P1-2: the copy names NO
 * count — the D-330 restore-count constant is retired with its 0-vs-200 ambiguity (the restored
 * default is the zero-member-row shape; a number in this copy would re-ask which one), so the
 * copy states the effect without one.
 */
internal fun groupCardCollapseRowsDescription(): String = "收起组成员行：回到默认打开形态"

/**
 * The subject-candidate copy of one flattened card item under a presentation profile.
 *
 * LEGACY keeps the frozen raw identifier line. ANDROID names the candidate by its 1-based position
 * in the whole group instead, so the normal rows carry no raw id; the id itself stays complete in
 * the item's 技术信息 area ([groupDispositionItemTechnicalRows]), never deleted.
 */
internal fun groupDispositionItemCandidateText(
    state: ImportDuplicateGroupItemState,
    profile: UiPresentationProfile = UiPresentationProfile.LEGACY,
): String =
    when (profile) {
        UiPresentationProfile.LEGACY -> "候选 ${state.item.candidateId.value}"
        UiPresentationProfile.ANDROID -> candidateOrdinalLabel(state.ordinal)
    }

/** The ANDROID subject label of a candidate: its whole-group ordinal, else the bare noun. */
internal fun candidateOrdinalLabel(ordinal: Int): String = if (ordinal > 0) "候选第 $ordinal 项" else "候选"

/**
 * One flattened card item's identifiers, kept complete behind 技术信息 on ANDROID: the subject
 * candidate and the duplicate candidate the per-item review targets. Both are original values.
 */
internal fun groupDispositionItemTechnicalRows(state: ImportDuplicateGroupItemState): List<TechnicalInfoRow> =
    listOf(
        TechnicalInfoRow("候选 ID", state.item.candidateId.value),
        TechnicalInfoRow("重复候选 ID", state.item.duplicateCandidateId.value),
    )

// ------------------------------------------------------------------ comparison disclosure (A-VIS)

/**
 * A-VIS (J1–J4, R1): the disclosure state of the comparison snapshots inside one open 整组确认页
 * card. The card defaults to **all comparisons expanded** — the frozen 执行前逐条列出 duty
 * (PRODUCT_REQUIREMENTS:79, spec:181, D-146 obligation ①) applies to this surface, so the
 * confirm-whole-group action is never one tap away from an unexpanded payload. The card-level
 * [batchToggle] is therefore the user's own density reduction (收起 all, then 展开 all again),
 * never a system default that hides anything. Pure, immutable session state: no persistence, no
 * accounting semantics, and the collapsed payload is never a truncation of the persisted string.
 *
 * State is the set of explicitly collapsed items; the empty set means "everything expanded" and
 * is also the default for rows the card has not seen. (D-330 bounds the card's member-row LIST
 * separately; this state governs only the comparison disclosure WITHIN the listed rows — the
 * two levels are independent.)
 */
internal data class ImportComparisonExpansion(
    private val collapsed: Set<ImportDuplicateCandidateId> = emptySet(),
) {
    fun isExpanded(duplicateCandidateId: ImportDuplicateCandidateId): Boolean = duplicateCandidateId !in collapsed

    /** Returns a new state with exactly one item flipped (the original is never mutated). */
    fun toggle(duplicateCandidateId: ImportDuplicateCandidateId): ImportComparisonExpansion =
        ImportComparisonExpansion(
            if (duplicateCandidateId in collapsed) collapsed - duplicateCandidateId else collapsed + duplicateCandidateId,
        )

    /** True iff the card has at least one item and every one of them is explicitly collapsed. */
    fun allCollapsed(duplicateCandidateIds: List<ImportDuplicateCandidateId>): Boolean = duplicateCandidateIds.isNotEmpty() && duplicateCandidateIds.all { it in collapsed }

    /**
     * The card-level switch: when every listed item is already collapsed it clears the collapsed
     * set (back to the default 全展开); otherwise it collapses every listed item. An empty card is
     * a no-op (never a phantom 展开 state).
     */
    fun batchToggle(duplicateCandidateIds: List<ImportDuplicateCandidateId>): ImportComparisonExpansion =
        if (allCollapsed(duplicateCandidateIds)) {
            ImportComparisonExpansion(collapsed - duplicateCandidateIds.toSet())
        } else {
            ImportComparisonExpansion(collapsed + duplicateCandidateIds)
        }
}

/**
 * The production initial disclosure state of the 整组确认页 card (A-VIS R1): fully expanded. The
 * composable calls this function — not a bare constructor — so the frozen 执行前逐条列出 default
 * is one named, JVM-testable product decision rather than an incidental parameter default.
 */
internal fun initialGroupComparisonExpansion(): ImportComparisonExpansion = ImportComparisonExpansion()

/**
 * The production initial expansion set of the candidate-detail face (A-VIS R1): empty, i.e. every
 * duplicate row's comparison starts collapsed. Independent of [initialGroupComparisonExpansion]
 * by design: the detail face has no 逐条枚举 duty and is the narrow-screen dense surface.
 */
internal fun initialDetailExpandedRows(): Set<ImportDuplicateCandidateId> = emptySet()

/**
 * The privacy-safe comparison-snapshot copy of one flattened card item. A-VIS (J1/J2, R1): the
 * 整组确认页 defaults to EXPANDED (the frozen 执行前逐条列出 duty lives on this surface), and the
 * collapsed line discloses the EXACT hidden size instead of a bare ellipsis, so nothing is
 * silently dropped. The count is the Kotlin `String.length` UTF-16 code-unit count while the copy
 * says 个字符; the frozen P4-07 comparison snapshots are ASCII, so the two are equal in practice.
 * Expanded renders the persisted `comparisonSnapshot` verbatim: no normalization, no key
 * dropping, no truncation. This is presentation only; the candidate/outcome lines and the
 * confirm action never depend on it.
 */
internal fun groupDispositionItemComparisonText(
    state: ImportDuplicateGroupItemState,
    expanded: Boolean = true,
): String = importComparisonSnapshotText(state.item.comparisonSnapshot, expanded)

/**
 * A-VIS (J2): the one comparison-disclosure rendering rule shared by the 整组确认页 items and the
 * candidate-detail duplicate rows. Expanded = the persisted snapshot verbatim; collapsed = the
 * exact hidden length (UTF-16 code units; the frozen P4-07 snapshots are ASCII, so this equals
 * the character count), never an elided payload. The default is expanded because the 整组确认页
 * relies on it; the detail face derives its own per-row flag from
 * [initialDetailExpandedRows] (initially collapsed) and passes it explicitly. Pure, so both
 * surfaces are asserted against the same verbatim/normalization contract.
 */
internal fun importComparisonSnapshotText(
    snapshot: String,
    expanded: Boolean = true,
): String =
    if (expanded) {
        "比较信息：$snapshot"
    } else {
        "比较信息（已折叠）：原文 ${snapshot.length} 个字符，展开后原样显示。"
    }

/** The detail page's comparison disclosure label (A-VIS J4; one repeat row at a time). */
internal fun importDuplicateReviewComparisonToggleText(expanded: Boolean): String = if (expanded) "收起该条比较信息" else "展开该条比较信息"

/**
 * The detail page's comparison disclosure `contentDescription` (A-VIS J4): names the action and
 * the 1-based row ordinal, so a screen-reader user with several duplicate rows knows which
 * collapsed payload the control reveals.
 */
internal fun importDuplicateReviewComparisonToggleDescription(
    expanded: Boolean,
    itemOrdinal: Int,
): String = if (expanded) "收起第 $itemOrdinal 条比较信息" else "展开第 $itemOrdinal 条比较信息"

/** The visible label of one item's comparison disclosure control (J4). */
internal fun groupDispositionItemComparisonToggleText(expanded: Boolean): String = if (expanded) "收起比较信息" else "展开比较信息"

/**
 * The `contentDescription` of one item's comparison disclosure control (J4): names the acted-on
 * candidate and the 1-based ordinal of the comparison inside the open card, because one subject
 * candidate can contribute several duplicate rows to the same card.
 *
 * LEGACY keeps the frozen raw-id sentence. ANDROID names the candidate by its group ordinal (the
 * same subject the visible line uses), so the normal accessibility face carries no raw identifier
 * while the id stays readable in 技术信息.
 */
internal fun groupDispositionItemComparisonToggleDescription(
    expanded: Boolean,
    candidateId: ImportCandidateId,
    itemOrdinal: Int,
    groupOrdinal: Int = 0,
    profile: UiPresentationProfile = UiPresentationProfile.LEGACY,
): String {
    val subject =
        when (profile) {
            UiPresentationProfile.LEGACY -> "候选 ${candidateId.value}"
            UiPresentationProfile.ANDROID -> candidateOrdinalLabel(groupOrdinal)
        }
    // The separator is part of the copy per profile: after the Latin id LEGACY needs the frozen
    // space before 的, while the ANDROID subject already ends in the Chinese noun 项 and takes none.
    val separator =
        when (profile) {
            UiPresentationProfile.LEGACY -> " "
            UiPresentationProfile.ANDROID -> ""
        }
    return if (expanded) {
        "收起$subject${separator}的第 $itemOrdinal 条比较信息"
    } else {
        "展开$subject${separator}的第 $itemOrdinal 条比较信息"
    }
}

/**
 * The visible label of the card-level switch (J1, R1). The parameter names the CURRENT state
 * (whether every comparison is collapsed), not the action: the card defaults to expanded, so the
 * initial label is 收起全部比较信息 and the switch is a user-initiated density reduction.
 */
internal fun groupDispositionComparisonBatchToggleText(collapsedAll: Boolean): String = if (collapsedAll) "展开全部比较信息" else "收起全部比较信息"

/** The `contentDescription` of the card-level switch: names the action and the item count (J4). */
internal fun groupDispositionComparisonBatchToggleDescription(
    collapsedAll: Boolean,
    itemCount: Int,
): String = if (collapsedAll) "展开全部比较信息（共 $itemCount 条）" else "收起全部比较信息（共 $itemCount 条）"

/**
 * The per-item outcome copy of one flattened card item under a presentation profile.
 *
 * LEGACY keeps the frozen 待处置 / 已标记 / 失败 lines verbatim, including the raw disposition
 * name and the diagnostic code. ANDROID renders the recorded disposition with the same Chinese
 * vocabulary the classification groups use, and replaces the rejection's diagnostic code with the
 * existing explainable zero-write copy; the raw value stays readable in 技术信息
 * ([groupDispositionItemOutcomeTechnicalRows]).
 */
internal fun groupDispositionItemOutcomeText(
    state: ImportDuplicateGroupItemState,
    profile: UiPresentationProfile = UiPresentationProfile.LEGACY,
): String =
    when (val outcome = state.outcome) {
        null -> "待处置"
        is ImportDuplicateGroupItemResult.Reviewed ->
            when (profile) {
                UiPresentationProfile.LEGACY -> "已标记：${outcome.outcome.name}"
                UiPresentationProfile.ANDROID -> "已标记：${importDuplicateStatusLabel(outcome.outcome)}"
            }
        is ImportDuplicateGroupItemResult.Rejected ->
            when (profile) {
                UiPresentationProfile.LEGACY -> "失败（${outcome.code}）"
                UiPresentationProfile.ANDROID -> "失败：重复审核未通过，未写入任何记录。"
            }
    }

/**
 * The raw outcome fact of one flattened card item, kept complete behind 技术信息 on ANDROID once
 * the normal face stops printing it: the persisted disposition name or the rejection's diagnostic
 * code. A still-pending item (待处置) recorded nothing, so it contributes no row.
 */
internal fun groupDispositionItemOutcomeTechnicalRows(state: ImportDuplicateGroupItemState): List<TechnicalInfoRow> =
    when (val outcome = state.outcome) {
        null -> emptyList()
        is ImportDuplicateGroupItemResult.Reviewed -> listOf(TechnicalInfoRow("处置结果（原值）", outcome.outcome.name))
        is ImportDuplicateGroupItemResult.Rejected -> listOf(TechnicalInfoRow("诊断码", outcome.code))
    }

// ------------------------------------------------------------------ overview render model (FOUND-P704-D01-01)

/**
 * The flat, ordered render model of the IMPORT overview (spec sections 6.1/6.4), consumed by the
 * LazyColumn in P503ImportScreen. FOUND-P704-D01-01 showed that eagerly composing every candidate
 * row inside a scrolling Column exhausts memory fatally at the registered intake cap (10,000
 * candidates, four device reproductions), so the overview renders a lazy window over this list
 * instead. Every flattened section — the title bar, the notice banner, the dividers, the format
 * entries, the session summary (header lines + the disclosed 200-record per-record lines), the
 * 待确认 header with its two empty states, the group headers, the candidate rows, the disposition
 * affordances, the open disposition card (D-331 retired the D-330 prefix bound — the default is
 * one header + the 查看全部 entry + one footer, ZERO member rows, expanding to
 * one header + the collapse row + every item + one footer on the user's one action), the
 * batch-confirm entry and the per-item batch result expansion — is one item
 * carrying a unique [stableKey] and a [contentType] reuse token. Pure projection only: no Compose
 * API and no callbacks (the composable wires the typed intents). The candidate list itself is
 * never truncated (the D-331 zero-row default governs the CARD's member rows only, and even
 * there every row stays one action away — never silently dropped); the 200-record session披露 cap stays
 * exactly the registered display choice of [importIntakeRecordLines], reused verbatim.
 */
internal sealed interface ImportReviewRenderItem {
    /** The LazyColumn item key: deterministic for the same input, unique across the whole list. */
    val stableKey: String

    /** The LazyColumn contentType reuse token: one per rendered shape. */
    val contentType: String

    /** 标题栏（「导入」+ 刷新清单）。 */
    data object TitleBar : ImportReviewRenderItem {
        override val stableKey: String = "title-bar"
        override val contentType: String = "titleBar"
    }

    /** The typed failure banner (notice 有/无; spec 6.2 读失败不篡改). */
    data class NoticeBanner(
        val notice: ImportReviewNotice,
    ) : ImportReviewRenderItem {
        override val stableKey: String = "notice-banner"
        override val contentType: String = "notice"
    }

    /** One visual divider band (HorizontalDivider with its surrounding spacing). */
    data class SectionDivider(
        val slot: ImportReviewDividerSlot,
    ) : ImportReviewRenderItem {
        override val stableKey: String = "divider:${slot.name}"
        override val contentType: String = "divider"
    }

    /** 「选择账单文件」 section header. */
    data object FormatSectionHeader : ImportReviewRenderItem {
        override val stableKey: String = "format-header"
        override val contentType: String = "sectionHeader"
    }

    /** One capability-matrix format entry (name, honest availability, pick button). */
    data class FormatEntry(
        val entry: ImportFormatEntry,
    ) : ImportReviewRenderItem {
        override val stableKey: String = "format:${entry.descriptor.identifier.value}"
        override val contentType: String = "formatEntry"
    }

    /**
     * P8-04 i1 (D-11): the 「获取导入模板」 entry row. It renders directly after the format
     * matrix (the P8-00 entry's placement precedent: the template is the FIRST thing a user
     * without a self-entry sheet needs, before any picker), carries no availability semantics
     * (the template download is platform-independent) and dispatches the typed
     * [P503UiEvent.RequestImportTemplateDownload] via the composable's callback — zero
     * presentation state beyond its existence (reducer-absorbed everywhere; the host owns the
     * SAF launch).
     */
    data object TemplateDownloadEntry : ImportReviewRenderItem {
        override val stableKey: String = "template-download-entry"
        override val contentType: String = "templateDownloadEntry"
    }

    /** 「最近导入」 section header (spec section 6.1). */
    data object IntakeSessionHeader : ImportReviewRenderItem {
        override val stableKey: String = "intake-header"
        override val contentType: String = "sectionHeader"
    }

    /** One session-summary copy line ([importIntakeSessionLines], verbatim). */
    data class IntakeSessionLine(
        val ordinal: Int,
        val line: String,
    ) : ImportReviewRenderItem {
        override val stableKey: String = "intake-summary:$ordinal"
        override val contentType: String = "intakeSessionLine"
    }

    /**
     * One per-record intake line ([importIntakeRecordLines], verbatim — including the trailing
     * 「其余 $remaining 条见上方计数。」 disclosure line of the registered 200-record display cap).
     */
    data class IntakeRecordLine(
        val ordinal: Int,
        val line: String,
    ) : ImportReviewRenderItem {
        override val stableKey: String = "intake-record:$ordinal"
        override val contentType: String = "intakeRecordLine"
    }

    /** 「待确认草稿」 section header. */
    data object PendingSectionHeader : ImportReviewRenderItem {
        override val stableKey: String = "pending-header"
        override val contentType: String = "sectionHeader"
    }

    /** 导入清单尚未加载。 (projection not loaded yet). */
    data object UnloadedEmptyState : ImportReviewRenderItem {
        override val stableKey: String = "empty-unloaded"
        override val contentType: String = "emptyState"
    }

    /** 暂无导入候选。 (loaded, no active notice, zero rows). */
    data object NoCandidatesEmptyState : ImportReviewRenderItem {
        override val stableKey: String = "empty-no-candidates"
        override val contentType: String = "emptyState"
    }

    /** The 「标签（N）」 header of one classification group (frozen order, empty groups omitted). */
    data class GroupHeader(
        val classToken: ImportCandidateClass,
        val rowCount: Int,
    ) : ImportReviewRenderItem {
        override val stableKey: String = "group:${classToken.name}"
        override val contentType: String = "groupHeader"
    }

    /** One candidate row with its selection state (selected = 勾选集 membership). */
    data class CandidateItem(
        val row: ImportReviewRow,
        val selected: Boolean,
    ) : ImportReviewRenderItem {
        override val stableKey: String = "candidate:${row.candidateId.value}"
        override val contentType: String = "candidate"
    }

    /** 「整组标记为重复」 affordance (only while the current pick session has a P704SPEC-12 group). */
    data object GroupDispositionButton : ImportReviewRenderItem {
        override val stableKey: String = "group-disposition-button"
        override val contentType: String = "groupDispositionButton"
    }

    /**
     * P7-05 enumeration performance batch: the explicit 正在整理重复组…… progress line, rendered
     * while the session-level enumeration behind the 整组确认页 is in flight. B6 first-window
     * (D-280 spec §3.3) makes that span the WHOLE round: the card opens on its first window and the
     * remaining pages keep landing, so the line stays up above the growing card until the round's
     * completed event clears the flag. A presentation choice of the P7-05 batch, registered for
     * review — not a frozen spec surface.
     */
    data object GroupEnumerationInProgress : ImportReviewRenderItem {
        override val stableKey: String = "group-enumeration-in-progress"
        override val contentType: String = "groupEnumerationProgress"
    }

    /**
     * The header of the open 整组确认页 card (Option A windowing): the group's session handle and
     * its item count. D-330: the open card renders as one header + the bounded member rows (or
     * one header + the collapse row + every member row once expanded) + one footer, so the
     * LazyColumn windows the card's items exactly like the candidate list (no eager per-item
     * composition inside a single card item).
     */
    data class GroupDispositionCardHeader(
        val inputRef: String,
        val itemCount: Int,
    ) : ImportReviewRenderItem {
        override val stableKey: String = "group-disposition-card:header"
        override val contentType: String = "groupDispositionCardHeader"
    }

    /**
     * One member of the open 整组确认页 card, carrying the whole [ImportDuplicateGroupItemState]
     * (the frozen comparison snapshot + the per-item outcome). The key is the duplicate candidate
     * id — the same subject candidate can contribute multiple review rows to the group.
     */
    data class GroupDispositionItem(
        val state: ImportDuplicateGroupItemState,
    ) : ImportReviewRenderItem {
        override val stableKey: String = "group-disposition-item:${state.item.duplicateCandidateId.value}"
        override val contentType: String = "groupDispositionItem"
    }

    /**
     * D-330 (Q1 案 C; D-331 recoupled): the 「查看全部 N 条」 entry row of the open 整组确认页
     * card, rendered directly after the header and before the footer. `beyondCount` is the
     * WHOLE-group total (totalCount — D-331 retired the D-330 subtraction of the bounded
     * prefix) — the same whole-group 口径 as the header/footer counts, never a landed-prefix
     * count; the value is exactly the row count the one 查看全部 action lists.
     */
    data class GroupCardViewAllRows(
        val beyondCount: Int,
        val totalCount: Int,
    ) : ImportReviewRenderItem {
        override val stableKey: String = "group-disposition-card:view-all-rows"
        override val contentType: String = "groupCardViewAllRows"
    }

    /**
     * D-330 (Q1 案 C): the post-expansion 「收起成员行」 row of the open 整组确认页 card,
     * rendered directly after the header and before the first member row — deliberately NOT
     * after the tail member rows: a huge group must not bury the collapse control at the bottom
     * of the expanded list (the D-327 family lesson). Its PRESENCE (not its absence) marks the
     * expanded form, so the bounded/expanded forms are never ambiguous.
     */
    data object GroupCardCollapseRows : ImportReviewRenderItem {
        override val stableKey: String = "group-disposition-card:collapse-rows"
        override val contentType: String = "groupCardCollapseRows"
    }

    /**
     * The footer of the open 整组确认页 card: the 确认整组标记 / 关闭 affordance row.
     *
     * D-332 (approved v2, Q1 = ③+①): `enumerationInProgress` rides the render item so the
     * composable can disable the confirm affordance while the session-level enumeration round
     * is still landing pages — the visualized form of the D-280 §3.4 refusal gate
     * (`P503App.kt` `confirmImportDuplicateGroupDisposition`), whose semantics stay untouched:
     * the confirm is still refused until the round ends, the disabled state only makes the
     * refusal visible BEFORE the tap. The visible copy never changes (frozen); the in-flight
     * hint travels in `contentDescription` only (Q3). Default `false` keeps every pre-D-332
     * construction rendering the exact pre-D-332 item.
     */
    data class GroupDispositionCardFooter(
        val itemCount: Int,
        val enumerationInProgress: Boolean = false,
    ) : ImportReviewRenderItem {
        override val stableKey: String = "group-disposition-card:footer"
        override val contentType: String = "groupDispositionCardFooter"
    }

    /**
     * A-PERF (D-293): the 加载更多 affordance. Present only while the host still holds a cursor, so
     * its presence IS the "more pages exist" signal — a complete list renders no such item.
     */
    data object LoadMore : ImportReviewRenderItem {
        override val stableKey: String = "load-more"
        override val contentType: String = "loadMore"
    }

    /** 「进入批量确认（N 项）」 entry (P7-04.D; only for a non-empty selection). */
    data class BatchConfirmButton(
        val selectionCount: Int,
    ) : ImportReviewRenderItem {
        override val stableKey: String = "batch-confirm-button"
        override val contentType: String = "batchConfirmButton"
    }

    /** 「批量结果」 header of the retained per-item summary (批量结果不设独立顶层态). */
    data object BatchResultHeader : ImportReviewRenderItem {
        override val stableKey: String = "batch-result-header"
        override val contentType: String = "sectionHeader"
    }

    /** One per-item copy line of the retained batch summary ([importBatchResultLines], verbatim). */
    data class BatchResultLine(
        val ordinal: Int,
        val line: String,
    ) : ImportReviewRenderItem {
        override val stableKey: String = "batch-line:$ordinal"
        override val contentType: String = "batchResultLine"
    }

    /** The 核对 entry of one Unknown batch item (table 6.2a: 核对入口在 IMPORT 结果摘要内). */
    data class UnknownCheckItem(
        val candidateId: ImportCandidateId,
    ) : ImportReviewRenderItem {
        override val stableKey: String = "batch-unknown:${candidateId.value}"
        override val contentType: String = "unknownCheckButton"
    }
}

/** The placement slot of one [ImportReviewRenderItem.SectionDivider]. */
internal enum class ImportReviewDividerSlot {
    /** Between the title/notice block and the format matrix (divider then trailing spacing). */
    FORMATS,

    /** Between the format/session block and the 待确认草稿 section (spacing around the divider). */
    PENDING,

    /** Inside the batch result block, before the 批量结果 header (spacing around the divider). */
    BATCH_RESULT,
}

/**
 * Projects the IMPORT overview projection into the flat render model, preserving the frozen
 * presentation semantics exactly (C1–C6): the banner iff a notice is active and immediately after
 * the title bar; the 待确认 shell with the unloaded vs 暂无导入候选 empty states (an active notice
 * suppresses the no-candidates state); the six-class frozen group order with empty groups omitted
 * and counting headers; the candidate rows with their selection state; the current-session
 * batch-disposition entry (P704SPEC-12; D-327: it leads the list body, before the session's
 * IntakeRecordLine block and the 待确认 shell), the open disposition card (D-330 review P1: it
 * rides directly after the affordance/progress band, BEFORE the session's IntakeRecordLine
 * block — the D-327 family lesson: the 200-record disclosure lines would otherwise bury it out
 * of the never-scrolling await's reach), the non-empty-selection
 * batch confirmation entry (P7-04.D) and the retained batch result as one divider band + header,
 * every summary line as its own item and one check entry per Unknown item (table 6.2a). D-330
 * re-anchored by D-331 (the b6 regression disposition): the open disposition card's DEFAULT form
 * emits ZERO member rows — one header + the 查看全部 entry (when totalCount > 0) + one footer —
 * so the preamble never pays the in-viewport member-row measure/layout on window landings; the
 * one 查看全部 action lays out every landed member row (the form then equals
 * the pre-D-330 flat shape plus the collapse row).
 */
internal fun importReviewRenderItems(
    view: ImportReviewView?,
    platform: ImportPlatformKind?,
    // P8-04 i1 (D-11): whether the composition root wired the template download port (the
    // "no dead affordance" convention). Default false keeps every legacy call site compiling
    // and rendering the pre-P8-04 shape.
    templateDownloadWired: Boolean = false,
    // D-330 (Q1 案 C), recoupled by D-331: the open card's member rows expand from the
    // zero-row default. The default is the ZERO-MEMBER-ROW form — [initialGroupCardRowsExpanded],
    // the composable sources it from that named function (never a remembered preference, Q2
    // recoupled as 恒默认零行不记忆).
    groupCardRowsExpanded: Boolean = initialGroupCardRowsExpanded(),
): List<ImportReviewRenderItem> {
    val items = mutableListOf<ImportReviewRenderItem>()
    items += ImportReviewRenderItem.TitleBar
    view?.notice?.let { items += ImportReviewRenderItem.NoticeBanner(it) }
    items += ImportReviewRenderItem.SectionDivider(ImportReviewDividerSlot.FORMATS)
    items += ImportReviewRenderItem.FormatSectionHeader
    (platform?.let { importFormatEntries(it) } ?: emptyList()).forEach { entry ->
        items += ImportReviewRenderItem.FormatEntry(entry)
    }
    // P8-04 i1 (D-11): the 「获取导入模板」 entry renders directly after the format matrix —
    // the user without a self-entry sheet needs the template before any picker. The wiring
    // probe rides the render call (the P8-01a onUseForReconciliation null-wire precedent:
    // an unwired root renders neither the row nor a dead button).
    if (templateDownloadWired) {
        items += ImportReviewRenderItem.TemplateDownloadEntry
    }
    // P704SPEC-12: the affordance covers only the current pick session's suspected-duplicate
    // group (同次选择句柄 + EXACT_BUSINESS_TUPLE + DEFERRED via the folded row projection).
    // D-327: the button must sit BEFORE the IntakeRecordLine block — a maximum 10,000-record
    // session buries it at an unreachable LazyColumn depth (~10,030 in the D-326 probe run
    // `43578009152`: the count gate held `entry=true` while the button sat outside the composed
    // window), beyond the accessibility seek's reach — real users could not reach it either.
    // D-322 (spec `docs/specs/archive/2026-11-14-d322-count-driven-group-entry-design.md` D-3/D-4):
    // existence is COUNT-DRIVEN — the landing lease's committed count of the current session,
    // so reachability no longer depends on how many list pages are loaded (a count > 0 renders
    // the button with ZERO loaded rows). `null` is only "no reading" (a failed count read or a
    // pre-D-322 construction) and falls back to the legacy loaded-rows enumeration, the exact
    // pre-D-322 shape; a real `0` is the SQL COUNT(*) true zero of a session without a group
    // and hides the button (null ≠ 0). The count and the NoCandidatesEmptyState (which
    // describes the LOADED window) are independent intents and may co-render per D-4.
    if (view != null) {
        // D-372 batch 5: the group entry binds to the ACTIVE session — the explicitly
        // opened handle, else the last pick — so a restored session's group card (and its two
        // decisions) is reachable after a restart, where `lastIntakeSession` is null.
        val sessionInputRef = activeImportSessionInputRef(view)
        // D-322 D-3: two explicit arms, NOT an elvis-with-comparison — `Long?` and `Int` have no
        // common numeric supertype to compare against (the elvis infers `Number & Comparable<*>`,
        // whose star projection rejects `compareTo`; observed as MEMBER_PROJECTED_OUT on CI).
        // Semantics are unchanged: a real count (including SQL's true zero) decides by itself;
        // null falls back to the legacy loaded-rows enumeration.
        val groupEntryExists =
            when (val count = view.currentSessionDuplicateGroupCount) {
                null -> sessionInputRef != null && importDuplicateGroupRows(view.rows, sessionInputRef).isNotEmpty()
                else -> count > 0L
            }
        // D-326 probe (run 43561950134): the D-325 dispatch trace is the last observed span —
        // the gate's own recombination is unobserved, and the failure forensics' texts were
        // truncated. One line per recomposition at the gate's calculation (the
        // read.catalogSnapshot precedent: a trace on the composition path), SHAPE only per the
        // StartupTrace contract: the count's value/null, the inputRef's PRESENCE (never its
        // value), the gate's own verdict and — only where the gate itself enumerates (null
        // count + a present session ref) — the loaded group rows' size; the count arm never
        // enumerates, so its 0 means "not enumerated", not "no group rows".
        val gateCountText =
            when (val gateCount = view.currentSessionDuplicateGroupCount) {
                null -> "null"
                else -> "value=$gateCount"
            }
        val loadedGroupRowCount =
            if (view.currentSessionDuplicateGroupCount == null && sessionInputRef != null) {
                importDuplicateGroupRows(view.rows, sessionInputRef).size
            } else {
                0
            }
        StartupTrace.emit(
            "review.groupGate count=$gateCountText" +
                " inputRef=${if (sessionInputRef == null) "absent" else "present"}" +
                " entry=$groupEntryExists loadedGroupRows=$loadedGroupRowCount",
        )
        if (sessionInputRef != null && groupEntryExists) {
            items += ImportReviewRenderItem.GroupDispositionButton
        }
        // P7-05 + B6 first-window (D-280 spec §3.3): the enumeration progress line sits right
        // after the affordance while the session-level enumeration is in flight — INCLUDING
        // while the card is already open on its first window and the remaining pages are still
        // landing. The flag is what carries the 正在整理重复组…… line through the continuation,
        // so the round's Completed — never the card opening — is what clears it.
        if (view.groupEnumerationInProgress) {
            items += ImportReviewRenderItem.GroupEnumerationInProgress
        }
    }
    // Option A windowing + D-327 family (D-330 hoist, review P1): the open 整组确认页 card sits
    // directly after the affordance/progress band and BEFORE the session's IntakeRecordLine
    // block — the same lesson as D-327: the 200-record disclosure lines (and the 待确认 shell)
    // would otherwise bury the header ~5 screens below the first viewport, where the rig's
    // never-scrolling await (`ui.has`, AndroidScaleUi.kt cached root) can never reach it even
    // after the D-330 bounding. Hoisted, the header lands ~19th and is first-viewport reachable
    // with the card open; with NO card open the assembly is byte-identical to the pre-hoist
    // shape. The card expands flat as one header + one item per group member + one footer, so
    // the LazyColumn windows the card's per-item rows exactly like the candidate list (no eager
    // per-item composition inside a single card item).
    view?.groupDisposition?.let { page ->
        // B6 group-card paging batch (D-280): the header/footer counts bind to the
        // WHOLE-group total (page.totalCount, the count query's value) — never the landed
        // prefix size, so 共 N 条 stays the group's size while pages are still landing.
        // The per-item rows are the landed prefix (keyset order); the footer's confirm
        // still authorizes the whole group (the host completes the pages first, §3.4).
        items += ImportReviewRenderItem.GroupDispositionCardHeader(page.inputRef, page.totalCount)
        // D-331 (b6 regression disposition, the 2026-11-15 晨三 user-approved variant 1):
        // the zero-row default form emits ZERO member rows — header + (the entry row when the
        // group has rows) + footer. The D-330 take(K) prefix rode the review-P1 hoist into
        // the preamble, and the b6 rounds' 100 windows × 200 rows then paid REAL measure/
        // layout for the in-viewport member rows (4 Text + TextButton + semantics,
        // P503ImportReview.kt:719-757) on EVERY window landing — a measured +2.1s
        // (run 43642849357 vs the same-day control 43652308611), breaking
        // P704GP-D-PERF-01 (4991 > 3000ms). With zero member rows the card block's
        // in-viewport items are only the two light ones, so per-window recomposition no
        // longer pays them (the D-330 hoist's maximum-tier gain stays: the header is still
        // first-viewport reachable). The zero-row default governs the render tree ONLY: it
        // neither truncates nor reorders the landed keyset prefix (P704GP-ACC-ORDER-01) — one
        // user action still lists every landed row (the A-VIS frozen duty's reachability,
        // re-anchored Q3), nothing is silently dropped, and the header/footer counts keep
        // binding to page.totalCount unchanged.
        if (groupCardRowsExpanded) {
            // Expanded form: the collapse row leads (it must stay reachable above a huge
            // list), then every landed row — the pre-D-330 flat shape plus that one row.
            items += ImportReviewRenderItem.GroupCardCollapseRows
            page.items.forEach { items += ImportReviewRenderItem.GroupDispositionItem(it) }
        } else {
            // The entry row renders whenever the whole group HAS rows (totalCount > 0 —
            // the header/footer's whole-group 口径; D-331 decouples it from the retired K
            // prefix). beyondCount = totalCount: the exact number of rows the one
            // 查看全部 action lists, truthful while later pages are still landing and
            // equal once landed — the totalCount source (never a landed count) is what
            // keeps the copy from jittering while pages land (the D-330 §2.3a finding ②).
            // An empty group (totalCount == 0) renders header + footer only.
            if (page.totalCount > 0) {
                items +=
                    ImportReviewRenderItem.GroupCardViewAllRows(
                        beyondCount = page.totalCount,
                        totalCount = page.totalCount,
                    )
            }
        }
        // D-332 (approved v2, Q1 = ③+①): the footer carries the enumeration round's in-flight
        // flag — the same `view.groupEnumerationInProgress` source that carries the
        // 正在整理重复组…… progress line (:1359, cleared only by the round's Completed). The
        // composable disables the confirm affordance while the flag holds and re-enables it
        // when the round clears it; the refusal gate itself (P503App confirm) stays untouched.
        items +=
            ImportReviewRenderItem.GroupDispositionCardFooter(
                itemCount = page.totalCount,
                enumerationInProgress = view.groupEnumerationInProgress,
            )
    }
    view?.lastIntakeSession?.let { session ->
        items += ImportReviewRenderItem.IntakeSessionHeader
        importIntakeSessionLines(session).forEachIndexed { ordinal, line ->
            items += ImportReviewRenderItem.IntakeSessionLine(ordinal, line)
        }
        val intakeRecords =
            (session.outcome as? ImportIntakePipelineOutcome.Intaken)
                ?.let { outcome ->
                    when (val intaken = outcome.outcome) {
                        is ImportFileIntakeOutcome.Accepted -> intaken.records
                        is ImportFileIntakeOutcome.NoChangeAll -> intaken.records
                        is ImportFileIntakeOutcome.Rejected -> null
                    }
                }
        intakeRecords?.let { records ->
            importIntakeRecordLines(records).forEachIndexed { ordinal, line ->
                items += ImportReviewRenderItem.IntakeRecordLine(ordinal, line)
            }
        }
    }
    items += ImportReviewRenderItem.SectionDivider(ImportReviewDividerSlot.PENDING)
    items += ImportReviewRenderItem.PendingSectionHeader
    if (view == null) {
        items += ImportReviewRenderItem.UnloadedEmptyState
    } else if (view.notice == null && view.rows.isEmpty()) {
        items += ImportReviewRenderItem.NoCandidatesEmptyState
    }
    if (view != null) {
        importCandidateClassGroups(view.rows).forEach { group ->
            items += ImportReviewRenderItem.GroupHeader(group.classToken, group.rows.size)
            group.rows.forEach { row ->
                items += ImportReviewRenderItem.CandidateItem(row, selected = row.candidateId in view.selectedCandidateIds)
            }
        }
        // A-PERF (D-293): the next-page affordance sits after the landed rows and before the batch
        // entries, so a user who wants more does not have to scroll past the confirmation button.
        if (view.nextAfterCandidateId != null) {
            items += ImportReviewRenderItem.LoadMore
        }
        // P7-04.D: the batch confirmation entry is reached only with a non-empty selection.
        if (view.selectedCandidateIds.isNotEmpty()) {
            items += ImportReviewRenderItem.BatchConfirmButton(view.selectedCandidateIds.size)
        }
        // P7-04.D: the retained per-item summary expands line by line (批量结果不设独立顶层态; the
        // Unknown items keep their 核对入口 after the lines, table 6.2a).
        view.batchResult?.let { summary ->
            items += ImportReviewRenderItem.SectionDivider(ImportReviewDividerSlot.BATCH_RESULT)
            items += ImportReviewRenderItem.BatchResultHeader
            importBatchResultLines(summary).forEachIndexed { ordinal, line ->
                items += ImportReviewRenderItem.BatchResultLine(ordinal, line)
            }
            summary.items
                .filter { it.outcome is ImportBatchItemOutcome.Unknown }
                .forEach { entry ->
                    items += ImportReviewRenderItem.UnknownCheckItem(entry.item.candidateId)
                }
        }
    }
    return items
}

/**
 * A-PERF (P7-04 read-governance batch, spec section 2.3, rework path 2a): the detail screen's
 * decision-form face when the cached authoritative catalog snapshot is still loading. The pure
 * decision extracted from the screen composable so the S2-2 contract is JVM-testable (the
 * classifyImportCandidate presentation precedent): a loading catalog yields the explicit 载入中
 * placeholder copy — NEVER an empty option set presented as the authoritative catalog — while a
 * loaded catalog yields null (the decision form section renders its real options).
 */
internal fun importDecisionCatalogPlaceholder(catalogLoading: Boolean): String? = if (catalogLoading) "账户与分类目录载入中，稍候即可补齐决策。" else null
