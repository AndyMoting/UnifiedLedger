package com.unifiedledger.ui

import com.unifiedledger.application.ExpenseCategoryOption
import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDuplicateCandidateId
import com.unifiedledger.application.ImportDuplicateReviewId
import com.unifiedledger.application.ImportDuplicateReviewsResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportReviewRowsResult
import com.unifiedledger.application.ImportStatusHistoryId
import com.unifiedledger.application.IncomeCategoryOption
import com.unifiedledger.application.SelfEntryMatchBasis
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.TransactionId

// P7-04.C / P7-04.D import review value models and pure helpers (D-146; spec sections
// 3.3.1/4.5/4.6/6.1/6.2). No Compose, no IO and no platform API.

/**
 * Typed outcome of one full pick pipeline (spec 4.1.2/4.6): the L0 bounded read first, then (only
 * on `Bytes`) the intake orchestration.
 */
sealed interface ImportIntakePipelineOutcome {
    /** The bounded read produced bytes and the intake orchestration ran (Accepted/NoChangeAll/Rejected). */
    data class Intaken(
        val outcome: ImportFileIntakeOutcome,
    ) : ImportIntakePipelineOutcome

    /** L0: the pick exceeded the 16 MiB bound; carries the actual byte count (zero parse, zero intake). */
    data class ReadExceedsLimit(
        val actualBytes: Long,
    ) : ImportIntakePipelineOutcome

    /** L0: the typed stream failure (revoked permission, open/read/close failure); zero parse, zero intake. */
    data class ReadFailed(
        val reason: ImportPickReadFailure,
    ) : ImportIntakePipelineOutcome
}

/**
 * The most recent import session summary (spec section 6.1): the display name (D06: session
 * display/diagnostic only, never identity, never persisted) plus the pick session's opaque
 * UUIDv7 handle and the typed per-record outcome.
 */
data class ImportIntakeSessionSummary(
    val displayName: String,
    val inputRef: String,
    val outcome: ImportIntakePipelineOutcome,
)

/** The explicit failure banners of the IMPORT overview (spec 6.2 读失败不篡改 + section 4.6). */
sealed interface ImportReviewNotice {
    /** A review-list read failed; the previous successful list stays on screen (F1, R-Q06-4). */
    data object ReviewReadFailed : ImportReviewNotice

    /** The latest pick pipeline failed typed; the previous list stays on screen (失败条 + 保留上一清单). */
    data class IntakeFailed(
        val outcome: ImportIntakePipelineOutcome,
    ) : ImportReviewNotice

    /** The core duplicate review came back typed-rejected; nothing was written (拒绝类型化呈现). */
    data class ReviewRejected(
        val code: String,
    ) : ImportReviewNotice

    /**
     * P704D-SPEC-02 (final delta): the duplicate-review submission failed at the infrastructure
     * level — the execution threw, the core never returned a verdict and the store's claim
     * transaction rolled back (zero writes, retryable after the in-flight marker clears).
     */
    data class ReviewSubmitFailed(
        val code: String,
    ) : ImportReviewNotice
}

/** One enumerated item of the batch duplicate disposition (P704SPEC-12; spec section 3.3.1). */
data class ImportDuplicateGroupDispositionItem(
    /** The import candidate whose subject source the duplicate belongs to (display/grouping). */
    val candidateId: ImportCandidateId,
    /** The core review target: the duplicate candidate id. */
    val duplicateCandidateId: ImportDuplicateCandidateId,
    /** The privacy-safe frozen comparison snapshot (P4-07 projection), read as persisted. */
    val comparisonSnapshot: String,
    /** The expected comparison fingerprint taken from the duplicate review row. */
    val expectedComparisonFingerprint: String,
    /**
     * D-372 batch 5: the physical `record_ordinal` of the member's own session row, or
     * null for a legacy/source-only member. The persisted selection is keyed on
     * `(ledger, input_ref, record_ordinal)`, so the whole-group keep-importing action persists the
     * retained members' explicit selection through this authoritative ordinal instead of guessing
     * one from the source. Defaulted so the pre-existing item fixtures and call sites stay
     * source-compatible; the production enumeration fills it from the review row.
     */
    val sessionRecordOrdinal: Int? = null,
)

/** The per-item disposition outcome of one batch duplicate disposition run. */
sealed interface ImportDuplicateGroupItemResult {
    /** Accepted or NoChange: the review is recorded (an equivalent replay is the same verdict). */
    data class Reviewed(
        val outcome: ImportDuplicateStatus,
    ) : ImportDuplicateGroupItemResult

    /** A typed core rejection (stale fingerprint, not pending, kind mismatch); zero writes for the item. */
    data class Rejected(
        val code: String,
    ) : ImportDuplicateGroupItemResult
}

/** One per-item outcome, matched back to its duplicate candidate (可见部分成功, spec section 3.3.1). */
data class ImportDuplicateGroupItemOutcome(
    val duplicateCandidateId: ImportDuplicateCandidateId,
    val result: ImportDuplicateGroupItemResult,
)

/** The state of one item inside the open group disposition page. */
data class ImportDuplicateGroupItemState(
    val item: ImportDuplicateGroupDispositionItem,
    /** `null` = 待处置； a recorded outcome after the loop reported back. */
    val outcome: ImportDuplicateGroupItemResult? = null,
    /**
     * B6 group-card paging batch (D-280): the item's 1-based position in the WHOLE group,
     * assigned when its page lands (keyset prefix order keeps it stable).
     */
    val ordinal: Int = 0,
)

/**
 * The 整组确认页 sub-state (P704SPEC-12 registered mechanism): the group's session handle and the
 * per-item enumeration. The confirm action authorizes the host's sequential per-item core review
 * loop; each item carries an independent requestId/reviewId (claim-gated, replayable), one item's
 * typed rejection never stops the others, and re-opening the action recomputes the group so
 * already-disposed (non-DEFERRED) items are never re-disposed.
 */
data class ImportDuplicateGroupDispositionPage(
    val inputRef: String,
    val items: List<ImportDuplicateGroupItemState>,
    /**
     * B6 group-card paging batch (D-280): the WHOLE-group item total for the header's 共 N 条
     * disclosure — never the landed count. Defaults to `items.size`, so an unpaged construction
     * stays self-consistent.
     */
    val totalCount: Int = items.size,
    /**
     * D-372 batch 5 (整组「仍然导入」): true once the explicit keep-all-importing action was
     * authorized for THIS card. It makes the action one-per-session: a second tap is absorbed by
     * the reducer and the affordance renders disabled, so one group never runs two decisions.
     */
    val keepImportRequested: Boolean = false,
    /**
     * D-372 batch 5: the IDENTITY of the last authorized keep-importing intent, bumped only when
     * the reducer really authorizes one.
     */
    val keepImportIntentId: Long = 0L,
    /**
     * The retained-success set of that action, or null while it has not run. This is the ONE
     * recognizable payload the persisted selection is derived from
     * ([ImportGroupKeepImportRun.retainedCandidateIds]).
     */
    val keepImportRun: ImportGroupKeepImportRun? = null,
) {
    /** D-372 batch 5: the group is FULLY visible — every counted member is landed and no round is running. */
    val isWholeGroupVisible: Boolean get() = totalCount > 0 && items.size >= totalCount
}

/**
 * D-372 batch 5: the outcome of one 整组「仍然导入」 run, in the only shape the UI and the persisted
 * selection write need — which members the core actually RETAINED.
 */
data class ImportGroupKeepImportRun(
    val retainedCandidateIds: Set<ImportCandidateId>,
    /** Members whose per-item review came back rejected (typed code kept on the item itself). */
    val rejectedCount: Int,
    /** Members the action skipped because the core already holds them as confirmed duplicates. */
    val confirmedDuplicateCount: Int,
    /** The whole-group total the run was authorized for. */
    val totalCount: Int,
    /** The session handle the run was bound to. */
    val inputRef: String,
    /** The scope epoch the run was bound to (the landing guard's other half). */
    val scopeEpoch: Long,
    /** The authorized intent this run belongs to. */
    val intentId: Long,
)

/**
 * D-372 batch 5: which group decision one per-item review loop submits.
 */
enum class ImportDuplicateGroupDecision {
    MARK_DUPLICATE,
    KEEP_IMPORTING,
}

/**
 * D-372 batch 5: the ONE retaining verdict the 整组「仍然导入」 action submits.
 */
internal val IMPORT_GROUP_KEEP_IMPORT_DECISION: ImportDuplicateStatus = ImportDuplicateStatus.DISMISSED_LOOKALIKE

/** Whether one per-item core verdict RETAINS the member for import. */
internal fun importDuplicateStatusRetainsImport(status: ImportDuplicateStatus): Boolean =
    status == ImportDuplicateStatus.DISMISSED_LOOKALIKE ||
        status == ImportDuplicateStatus.CONFIRMED_DISTINCT

/**
 * D-372 batch 5: persists ONE member's explicit selection after a whole-group keep-importing review
 * retained it. The retained verdict ([importDuplicateStatusRetainsImport]) is the only gate: a
 * rejected member, a confirmed duplicate, and a member with no session ordinal write nothing.
 */
internal fun recordImportGroupKeepImportSelection(
    item: ImportDuplicateGroupDispositionItem,
    result: ImportDuplicateGroupItemResult,
    recordSelection: (recordOrdinal: Int, selected: Boolean) -> Unit,
) {
    val reviewed = result as? ImportDuplicateGroupItemResult.Reviewed ?: return
    if (!importDuplicateStatusRetainsImport(reviewed.outcome)) return
    val ordinal = item.sessionRecordOrdinal ?: return
    recordSelection(ordinal, true)
}

/**
 * D-372 batch 5: the explicit scope one review-list read was issued under.
 */
sealed interface ImportReviewScope {
    /** The ordinary ledger-wide list. */
    data object All : ImportReviewScope

    /** The one opened session's candidates (`source.input_ref == inputRef`). */
    data class Session(
        val inputRef: String,
    ) : ImportReviewScope
}

/** The scope the current view is showing: [ImportReviewView.openSessionInputRef] decides. */
internal fun ImportReviewView.currentImportReviewScope(): ImportReviewScope = openSessionInputRef?.let { ImportReviewScope.Session(it) } ?: ImportReviewScope.All

/**
 * Whether a landing read issued under this scope may land on [view]. A null scope is a dispatch
 * site that does not track scope: it carries no rows from another session, so it lands as before.
 */
internal fun ImportReviewScope?.admits(view: ImportReviewView): Boolean = this == null || this == view.currentImportReviewScope()

/**
 * Whether a landing read issued under this scope at [scopeEpoch] may land on this view.
 */
internal fun ImportReviewScope?.admits(
    view: ImportReviewView,
    scopeEpoch: Long?,
): Boolean = admits(view) && (scopeEpoch == null || scopeEpoch == view.sessionScopeEpoch)

/**
 * The IMPORT tab's authoritative projection on the overview (spec section 6.1): the candidate list
 * (presented through the section 3.3.1 classification matrix, a pure projection), the selection
 * set (勾选集, gated by the same matrix), the in-session decision drafts, the most recent intake
 * session summary and the typed failure banner. `null` on the overview means the projection has
 * not been loaded yet (the host requests it on the first IMPORT entry).
 */
data class ImportReviewView(
    val rows: List<ImportReviewRow> = emptyList(),
    val selectedCandidateIds: Set<ImportCandidateId> = emptySet(),
    /**
     * D-372 batch 2c: the candidate ids the user explicitly selected or deselected in this view.
     * Their choice always wins over the authoritative default seeding, including across a later
     * page landing or a successful refresh.
     */
    val userTouchedCandidateIds: Set<ImportCandidateId> = emptySet(),
    /**
     * D-372 batch 2c: the pick session whose rows seed the default selection. Only that session's
     * rows are (re)seeded; a row of another session, or a pre-session legacy load, keeps its
     * previous selection. Null before any intake in this process.
     */
    val seedingSessionInputRef: String? = null,
    val decisionDrafts: Map<ImportCandidateId, ImportDecisionDraft> = emptyMap(),
    /**
     * P8-04 i3b (D-19): the most recent self-entry session's match basis per candidate — the
     * detail's read-only match-basis area's display data. Session memory only, never persisted.
     */
    val sessionMatchBases: Map<ImportCandidateId, SelfEntryMatchBasis> = emptyMap(),
    /**
     * P8-04 i3b (D-7): the most recent self-entry session's 备注 cell text per candidate —
     * display-only; session memory only, never persisted.
     */
    val sessionNotes: Map<ImportCandidateId, String> = emptyMap(),
    val lastIntakeSession: ImportIntakeSessionSummary? = null,
    /**
     * D-322: the committed duplicate-group count of the CURRENT pick session, read in the landing
     * lease right after the intake commits. `null` is "no reading"; it NEVER reads as zero. A real
     * `0` is the SQL COUNT(*) true zero of a session without a duplicate group and hides the entry.
     */
    val currentSessionDuplicateGroupCount: Long? = null,
    val notice: ImportReviewNotice? = null,
    val groupDisposition: ImportDuplicateGroupDispositionPage? = null,
    /**
     * P7-04.D (D-146; spec sections 6.1/6.2): the most recent batch's per-item result summary
     * (批量结果不设独立顶层态——逐项结果内联于 importReview; D04 半提交不误报). An Unknown item keeps
     * its check entry here.
     */
    val batchResult: ImportBatchResultSummary? = null,
    /**
     * P7-05 enumeration performance batch: true while the host's session-level enumeration behind
     * the 整组确认页 is in flight. B6 first-window: the flag stays true through the continuation
     * pages; only the round's completed event clears it.
     */
    val groupEnumerationInProgress: Boolean = false,
    /**
     * A-PERF (D-293): the keyset cursor for the NEXT page of the review list, or null when the list
     * is complete. A failed read must never land as null-with-no-rows.
     */
    val nextAfterCandidateId: String? = null,
    /**
     * D-372 batch 5: the session the list is filtered to, or null for the whole ledger. Opening a
     * session in the management entry sets it and every subsequent page of the list is read through
     * the same session-scoped query; only an explicit 切回全部 clears it.
     */
    val openSessionInputRef: String? = null,
    /**
     * D-372 batch 5: the scope EPOCH — a round token for the list's scope, advanced by every scope
     * transition (opening a session, 切回全部, and an intake landing that replaces the list). A
     * landing from another epoch is absorbed (see [ImportReviewScope.admits]).
     */
    val sessionScopeEpoch: Long = 0L,
    /**
     * D-372 batch 5: the management entry's panel state; null while the IMPORT surface shows the
     * candidate list alone.
     */
    val sessionManagement: ImportSessionManagementView? = null,
    /**
     * D-376 batch 2 rework (M-2): the candidate ids whose DRAFT FIELDS the user actually edited.
     * Deliberately separate from [userTouchedCandidateIds], which also pins a mere selection
     * toggle. Prefill must not overwrite a hand-edited field.
     */
    val userEditedDraftCandidateIds: Set<ImportCandidateId> = emptySet(),
    /**
     * A3: the exact total candidate count of the current session/list window, read through the
     * matching COUNT(*) query. `null` means no authoritative total was read; the preview title then
     * falls back to the loaded row count.
     */
    val totalCount: Int? = null,
    /**
     * A1: 用户明确要求「加载并导入全部」— Step 2 主按钮或全选触发的拉完剩余页模式.
     */
    val importAllRequested: Boolean = false,
    /** A1: 剩余页拉取正在进行中（带进度反馈）。 */
    val importAllInProgress: Boolean = false,
    /** A1: 已累计加载的可导入/候选数量，用于进度文案。 */
    val importAllLoadedCount: Int = 0,
    /**
     * A1: 全量加载已触达单次上限（但仍留有游标）。为 true 时停止自动翻页并放行当前已加载明细。
     */
    val importAllCapReached: Boolean = false,
)

/** The host's post-review re-read payload. */
data class ImportDuplicateReviewRefresh(
    val rows: ImportReviewRowsResult,
    val detail: ImportCandidateDetailResult? = null,
    val duplicates: ImportDuplicateReviewsResult? = null,
)

/**
 * The pure decision draft of one import candidate (spec section 4.5.3): the six
 * `ImportConfirmDecisionFields` variants projected onto typed fields; leg amounts stay text
 * (parsed at submit time, D batch) and the mixed confirmation time is the E13-required field.
 * Session memory only (spec section 6.2 表单字段保留): kept across a detail close/re-enter of the
 * same candidate, never persisted, lost on restart.
 */
data class ImportDecisionDraft(
    val categoryId: CategoryId? = null,
    val fundingAccountId: AccountId? = null,
    val fromAccountId: AccountId? = null,
    val toAccountId: AccountId? = null,
    val creditLiabilityAccountId: AccountId? = null,
    val originalTransactionId: TransactionId? = null,
    val assetAccountId: AccountId? = null,
    val assetLegAmountText: String = "",
    val creditLegAmountText: String = "",
    val confirmedAtText: String = "",
)

/** The typed `UpdateImportDecisionField(field, value)` payload (spec section 6.1). */
sealed interface ImportDecisionFieldUpdate {
    data class Category(
        val categoryId: CategoryId,
    ) : ImportDecisionFieldUpdate

    data class FundingAccount(
        val accountId: AccountId,
    ) : ImportDecisionFieldUpdate

    data class FromAccount(
        val accountId: AccountId,
    ) : ImportDecisionFieldUpdate

    data class ToAccount(
        val accountId: AccountId,
    ) : ImportDecisionFieldUpdate

    data class CreditAccount(
        val accountId: AccountId,
    ) : ImportDecisionFieldUpdate

    data class OriginalTransaction(
        val transactionId: TransactionId,
    ) : ImportDecisionFieldUpdate

    data class AssetAccount(
        val accountId: AccountId,
    ) : ImportDecisionFieldUpdate

    data class AssetLegAmountText(
        val text: String,
    ) : ImportDecisionFieldUpdate

    data class CreditLegAmountText(
        val text: String,
    ) : ImportDecisionFieldUpdate

    data class ConfirmedAtText(
        val text: String,
    ) : ImportDecisionFieldUpdate
}

/** Applies one typed field update; a field the current kind does not read is simply never read. */
internal fun ImportDecisionDraft.withImportDecisionUpdate(
    update: ImportDecisionFieldUpdate,
): ImportDecisionDraft =
    when (update) {
        is ImportDecisionFieldUpdate.Category -> copy(categoryId = update.categoryId)
        is ImportDecisionFieldUpdate.FundingAccount -> copy(fundingAccountId = update.accountId)
        is ImportDecisionFieldUpdate.FromAccount -> copy(fromAccountId = update.accountId)
        is ImportDecisionFieldUpdate.ToAccount -> copy(toAccountId = update.accountId)
        is ImportDecisionFieldUpdate.CreditAccount -> copy(creditLiabilityAccountId = update.accountId)
        is ImportDecisionFieldUpdate.OriginalTransaction -> copy(originalTransactionId = update.transactionId)
        is ImportDecisionFieldUpdate.AssetAccount -> copy(assetAccountId = update.accountId)
        is ImportDecisionFieldUpdate.AssetLegAmountText -> copy(assetLegAmountText = update.text)
        is ImportDecisionFieldUpdate.CreditLegAmountText -> copy(creditLegAmountText = update.text)
        is ImportDecisionFieldUpdate.ConfirmedAtText -> copy(confirmedAtText = update.text)
    }

/**
 * FIX-INCOME-FACE-1 (D-154): one rendered 分类 option of the import decision form, the common
 * shape of the expense and the income catalog option (both expose categoryId + label).
 */
internal data class ImportDecisionCategoryOption(
    val categoryId: CategoryId,
    val label: String,
)

/**
 * FIX-INCOME-FACE-1 (D-154, review F1): the decision face's category source is face-matched to
 * what the commit path will actually require. ONLY the ordinary_flow face is direction dependent
 * (`directionToken == "in"` → income options; every other kind/token, including a null token, keeps
 * the expense options).
 */
internal fun importDecisionCategoryOptions(
    candidateKind: String,
    directionToken: String?,
    incomeCategories: List<IncomeCategoryOption>,
    expenseCategories: List<ExpenseCategoryOption>,
): List<ImportDecisionCategoryOption> =
    if (candidateKind == "ordinary_flow" && directionToken == "in") {
        incomeCategories.map { ImportDecisionCategoryOption(it.categoryId, it.label) }
    } else {
        expenseCategories.map { ImportDecisionCategoryOption(it.categoryId, it.label) }
    }

/**
 * The frozen UI review decision set (P704SPEC-09): exactly three values; the core vocabulary's
 * `REJECTED` stays unreachable from the UI (保留 core 值域、UI 不可达).
 */
enum class ImportDuplicateReviewUiDecision(
    val coreStatus: ImportDuplicateStatus,
) {
    CONFIRMED_DUPLICATE(ImportDuplicateStatus.CONFIRMED_DUPLICATE),
    CONFIRMED_DISTINCT(ImportDuplicateStatus.CONFIRMED_DISTINCT),
    DISMISSED_LOOKALIKE(ImportDuplicateStatus.DISMISSED_LOOKALIKE),
}

/**
 * The composition-root result channel for platform pick results (spec section 4.1.1): the pick
 * port's `onResult` delivers here and the shared host subscribes via [subscribe]; the channel is a
 * plain app-ui value type so both composition roots wire it without touching the frozen port
 * signature. Deliveries happen on the platform's pick-callback thread (the UI thread on both
 * ends: SAF main-thread callback; the desktop modal chooser runs inside the UI event handler).
 */
class ImportFilePickResultChannel {
    private var forward: ((ImportFilePickResult) -> Unit)? = null

    /** Delivers one typed pick result to the subscribed listener (absorbed with no listener). */
    fun deliver(result: ImportFilePickResult) {
        forward?.invoke(result)
    }

    /**
     * The shared host's subscription point: the composition subscribes through the facade for its
     * lifetime and unsubscribes (`null`) on dispose. Last subscription wins.
     */
    fun subscribe(listener: ((ImportFilePickResult) -> Unit)?) {
        forward = listener
    }
}

/**
 * The per-intent fresh id triple of one duplicate review (R-Q09-2/P7-04.B wiring): a new
 * requestId/reviewId/historyId (UUIDv7, minted by the composition root's id source) for every
 * review intent; replay/conflict paths never persist and never consume ids.
 */
class ImportDuplicateReviewIds(
    val requestId: ImportRequestId,
    val reviewId: ImportDuplicateReviewId,
    val historyId: ImportStatusHistoryId,
)

/** The fixed reviewer reference of UI-originated duplicate reviews (no personal identifier, D06). */
internal const val IMPORT_DUPLICATE_REVIEWER_REFERENCE = "p704-import-review-ui"

/** The fixed reason token of UI-originated duplicate reviews (spec leaves the token choice open). */
internal const val IMPORT_DUPLICATE_REVIEW_REASON_TOKEN = "user-reviewed"

/**
 * P704D-SPEC-02 (final delta): the UI-owned infrastructure-failure code of a duplicate-review
 * submission whose execution threw (the core never returned a verdict; the store's claim
 * transaction rolled back — zero writes). Never a fabricated `SPINE_` diagnostic
 * (the P704C-SPEC-07 namespace discipline).
 */
internal const val IMPORT_REVIEW_SUBMIT_UNAVAILABLE = "IMPORT_REVIEW_SUBMIT_UNAVAILABLE"
