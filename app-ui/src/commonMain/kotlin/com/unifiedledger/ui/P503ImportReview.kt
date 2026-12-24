package com.unifiedledger.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.ExpenseCategoryOption
import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDuplicateCandidateId
import com.unifiedledger.application.ImportDuplicateReviewId
import com.unifiedledger.application.ImportDuplicateReviewsResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportReviewRowsResult
import com.unifiedledger.application.ImportStatusHistoryId
import com.unifiedledger.application.IncomeCategoryOption
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.application.SelfEntryMatchBasis
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.hig.screens.HigImportCandidateScreen
import com.unifiedledger.ui.hig.screens.HigImportStepsScreen
import com.unifiedledger.ui.hig.screens.HigImportStepsWiring
import com.unifiedledger.ui.theme.LocalUiDesignFamily
import com.unifiedledger.ui.theme.UiDesignFamily

/**
 * P7-04.C import review shared value types and screens (D-146; spec sections 3.3.1/4.5/6.1/6.2/6.4).
 *
 * The IMPORT overview projection ([ImportReviewView]) is pure reducer state: the authoritative
 * candidate rows the host read, the selection set, the in-session decision drafts (kept across a
 * detail close/re-enter of the same candidate, spec section 6.2 表单字段保留), the most recent
 * intake session summary and the typed failure banners. All classification, grouping, form-face
 * and copy decisions are pure functions in [P503ImportReviewPresentation] so they are assertable
 * in the app-ui JVM tests; this file only renders state and forwards typed intents.
 *
 * [ImportIntakePipelineOutcome] is the typed outcome of one full pick pipeline (spec 4.1.2/4.6):
 * the L0 bounded read first, then (only on [Bytes][com.unifiedledger.ui.BoundedFileRead.Bytes])
 * the intake orchestration.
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
 * UUIDv7 handle (R-Q09-1; the batch-disposition group parameter, P704SPEC-12) and the typed
 * per-record outcome.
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
     * assigned when its page lands (keyset prefix order keeps it stable). Replaces the
     * per-visible-row `groupDuplicateCandidateIds.indexOf(...) + 1` scan — the D-235
     * registered residual (`itemOrdinal` O(visible×n), DECISIONS :4966) — with an O(1) read.
     */
    val ordinal: Int = 0,
)

/**
 * The 整组确认页 reducer sub-state (P704SPEC-12 registered mechanism): the group's session handle
 * and the per-item enumeration. The confirm action authorizes the host's sequential per-item core
 * review loop; each item carries an independent requestId/reviewId (claim-gated, replayable), one
 * item's typed rejection never stops the others, and re-opening the action recomputes the group
 * so already-disposed (non-DEFERRED) items are never re-disposed.
 */
data class ImportDuplicateGroupDispositionPage(
    val inputRef: String,
    val items: List<ImportDuplicateGroupItemState>,
    /**
     * B6 group-card paging batch (D-280): the WHOLE-group item total for the header's 共 N 条
     * disclosure — never the landed count. `items` is the landed keyset prefix; the confirm
     * action still authorizes the whole group (it waits for the remaining pages to land,
     * spec §3.4). Defaults to `items.size`, so an unpaged construction (a fully landed card,
     * the pre-paging tests) stays self-consistent; the paged path passes the count query's
     * whole-group total explicitly.
     */
    val totalCount: Int = items.size,
    /**
     * D-372 batch 5 (整组「仍然导入」): true once the explicit keep-all-importing action
     * was authorized for THIS card. It makes the action one-per-session: a second tap is absorbed
     * by the reducer and the affordance renders disabled, so one group never runs two decisions.
     */
    val keepImportRequested: Boolean = false,
    /**
     * D-372 batch 5: the IDENTITY of the last authorized keep-importing intent, bumped only when the
     * reducer really authorizes one. The host captures it before the tap's dispatch and requires it
     * to ADVANCE before it reviews anything, so a `keepImportRequested` already true from an earlier
     * attempt can never be mistaken for this tap's authorization; the landing then carries the id
     * back, so a result from another intent is absorbed instead of merged.
     */
    val keepImportIntentId: Long = 0L,
    /**
     * The retained-success set of that action, or null while it has not run. This is the ONE
     * recognizable payload the persisted selection is derived from
     * ([ImportGroupKeepImportRun.retainedCandidateIds]); the host writes each retained member's
     * explicit selection in the same action (D-372 batch 5), so the run and the stored overrides agree.
     */
    val keepImportRun: ImportGroupKeepImportRun? = null,
) {
    /** D-372 batch 5: the group is FULLY visible — every counted member is landed and no round is running. */
    val isWholeGroupVisible: Boolean get() = totalCount > 0 && items.size >= totalCount
}

/**
 * D-372 batch 5: the outcome of one 整组「仍然导入」 run, in the only shape the UI and
 * the persisted-selection write need — which members the core actually RETAINED.
 *
 * [retainedCandidateIds] holds the subject candidates of the members whose per-item review returned a
 * retaining verdict ([importDuplicateStatusRetainsImport]). A member whose review was rejected, and a
 * member the core already holds as `CONFIRMED_DUPLICATE`, is never in this set: the explicit action
 * may tick only what the core proved retainable, and everything else stays where the duplicate gate
 * put it. Being retained is not an authorization — the batch confirm (still an explicit user grant)
 * is what produces postings.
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
    /** The authorized intent this run belongs to ([ImportDuplicateGroupDispositionPage.keepImportIntentId]). */
    val intentId: Long,
)

/**
 * D-372 batch 5: which group decision one per-item review loop submits.
 *
 * [MARK_DUPLICATE] is the frozen 整组标记为重复 (CONFIRMED_DUPLICATE, blocking). [KEEP_IMPORTING] is
 * this batch's 整组「仍然导入」: every still-DEFERRED member is reviewed with
 * [IMPORT_GROUP_KEEP_IMPORT_DECISION], so the member becomes retainable and importable, while an
 * already-confirmed duplicate is never touched.
 */
enum class ImportDuplicateGroupDecision {
    MARK_DUPLICATE,
    KEEP_IMPORTING,
}

/**
 * D-372 batch 5: the ONE retaining verdict the 整组「仍然导入」 action submits.
 *
 * `DISMISSED_LOOKALIKE` states exactly what the action means — the resemblance was reviewed and is
 * deliberately not treated as a duplicate, so the row may be imported. The stronger
 * `CONFIRMED_DISTINCT` ("不是重复") stays the single-pair detail decision: a group of
 * `EXACT_BUSINESS_TUPLE` matches does not become "not the same tuple" because the user chose to
 * import it. Both are RETAIN verdicts for the gate ([importDuplicateStatusRetainsImport]); core
 * refuses to review a pair that is no longer `DEFERRED` (`candidateNotPending`), so this action can
 * never resurrect an already-confirmed duplicate, and `CONFIRMED_DUPLICATE` is never a retain.
 */
internal val IMPORT_GROUP_KEEP_IMPORT_DECISION: com.unifiedledger.application.ImportDuplicateStatus =
    com.unifiedledger.application.ImportDuplicateStatus.DISMISSED_LOOKALIKE

/** Whether one per-item core verdict RETAINS the member for import. */
internal fun importDuplicateStatusRetainsImport(
    status: com.unifiedledger.application.ImportDuplicateStatus,
): Boolean =
    status == com.unifiedledger.application.ImportDuplicateStatus.DISMISSED_LOOKALIKE ||
        status == com.unifiedledger.application.ImportDuplicateStatus.CONFIRMED_DISTINCT

/**
 * D-372 batch 5: persists ONE member's explicit selection after a whole-group
 * keep-importing review retained it. The retained verdict ([importDuplicateStatusRetainsImport]) is
 * the only gate: a rejected member, a member the core still holds as `CONFIRMED_DUPLICATE`, and a
 * member with no session ordinal (a legacy/source-only row) write nothing — the kept member's
 * `DISMISSED_LOOKALIKE` intake default is unselected, so its tick can only survive a reopen as the
 * user's explicit override. The host's sequential per-item loop calls this seam for every item it
 * reviewed, inside the review lease, so the recorded choices share that round's generation; the
 * typed write result is handled exactly like the per-row selection path (no new UI event), and a
 * write that throws aborts the remaining loop exactly like any other core write in that loop.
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
 *
 * Opening a session in the management entry filters the list to that session; only an explicit
 * 切回全部 returns to [All]. Every review-list read names its scope on the landing event, so a page
 * that arrives after the user changed scope is absorbed instead of replacing the visible rows with
 * another session's (or the whole ledger's).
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
 * Whether a landing read issued under [scope] may land on this view. A null scope is a dispatch
 * site that does not track scope (the coordinator's lease-never-ran failure path and every
 * pre-batch construction): it carries no rows from another session, so it lands as before.
 */
internal fun ImportReviewScope?.admits(view: ImportReviewView): Boolean = this == null || this == view.currentImportReviewScope()

/**
 * Whether a landing read issued under [scope] at [scopeEpoch] may land on this view.
 *
 * The scope alone is not enough: the A→B→A race re-enters a scope whose value compares equal to the
 * abandoned visit's, so a page captured before the switch would still look in-scope and could
 * replace (or be appended to) the new visit's rows. [view]'s
 * [ImportReviewView.sessionScopeEpoch] advances on every scope transition — the same round-token
 * idea the management list uses — and a landing from another epoch is absorbed. A null epoch is a
 * dispatch site that does not track the epoch (the pre-batch constructions), and only the scope
 * check applies to it.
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
    val rows: List<com.unifiedledger.application.ImportReviewRow> = emptyList(),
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
     * detail's read-only match-basis area's display data (source cell texts → target names +
     * the match method). Session memory only, like [decisionDrafts]: never persisted, lost on
     * restart, never part of any fingerprint (D-016); a restart (or a non-self-entry format)
     * simply leaves the area unrendered.
     */
    val sessionMatchBases: Map<ImportCandidateId, SelfEntryMatchBasis> = emptyMap(),
    /**
     * P8-04 i3b (D-7): the most recent self-entry session's 备注 cell text per candidate —
     * the detail's note display area's data (display-only; import_source_record has no note
     * column, D-016). Session memory only, like [decisionDrafts]: never persisted, lost on
     * restart.
     */
    val sessionNotes: Map<ImportCandidateId, String> = emptyMap(),
    val lastIntakeSession: ImportIntakeSessionSummary? = null,
    /**
     * D-322 (spec `docs/specs/archive/2026-11-14-d322-count-driven-group-entry-design.md` D-2): the
     * committed duplicate-group count of the CURRENT pick session, read in the landing lease right
     * after the intake commits. It carries the 整组标记为重复 entry's existence (D-3) so reachability
     * no longer depends on how many list pages are loaded. `null` is "no reading" — a failed count
     * read or a pre-D-322 construction — and only ever falls back to the legacy loaded-rows
     * enumeration; it NEVER reads as zero. A real `0` is the SQL COUNT(*) true zero of a session
     * without a duplicate group and hides the entry. The reducer lands it unconditionally from the
     * newest session's event; append/refresh preserve it via `view.copy`.
     */
    val currentSessionDuplicateGroupCount: Long? = null,
    val notice: ImportReviewNotice? = null,
    val groupDisposition: ImportDuplicateGroupDispositionPage? = null,
    /**
     * P7-04.D (D-146; spec sections 6.1/6.2): the most recent batch's per-item result summary
     * (批量结果不设独立顶层态——逐项结果内联于 importReview; D04 半提交不误报 — the summary is
     * per-item, never a whole-batch 成功/失败 verdict). An Unknown item keeps its check entry
     * here (table 6.2a: 核对入口在 IMPORT 结果摘要内).
     */
    val batchResult: ImportBatchResultSummary? = null,
    /**
     * P7-05 enumeration performance batch: true while the host's session-level enumeration
     * behind the 整组确认页 is in flight (the single-flight read the coordinator guards). The
     * overview then renders the explicit 正在整理重复组…… progress line — a progress
     * presentation choice of this batch (registered for review), not a frozen spec surface.
     * B6 first-window (D-280 spec §3.3): the flag stays true through the continuation pages, so the
     * line is up while the card is already open on its first window; only the round's completed
     * event clears it. Default `false` keeps every pre-P7-05 constructor site compiling.
     */
    val groupEnumerationInProgress: Boolean = false,
    /**
     * A-PERF (D-293): the keyset cursor for the NEXT page of the review list, or null when the list
     * is complete. The list is read page by page so the first screen no longer materializes 61k
     * candidates; `null` here is the host's "nothing more to load" signal, so a failed read must
     * never land as null-with-no-rows (see ImportReviewRowsPageResult.Unavailable).
     */
    val nextAfterCandidateId: String? = null,
    /**
     * D-372 batch 5: the session the list is filtered to, or null for the whole ledger. Opening a
     * session in the management entry sets it and every subsequent page of the list is read through
     * the same session-scoped query; only an explicit 切回全部 clears it. A read issued under
     * another scope is absorbed on landing (see [ImportReviewScope.admits]).
     */
    val openSessionInputRef: String? = null,
    /**
     * D-372 batch 5: the scope EPOCH — a round token for the list's scope, advanced by every scope
     * transition (opening a session, 切回全部, and an intake landing that replaces the list).
     *
     * It exists because a scope VALUE cannot tell two visits apart: in the A→B→A race the second A
     * compares equal to the abandoned first one, so a page captured under the first A would pass a
     * scope test and could replace the new A's rows or be appended to them, and a stale next-page
     * cursor could win over the new one. Every landing event carries the epoch it was captured
     * under, and a landing from another epoch is absorbed (see [ImportReviewScope.admits]). The
     * shape is the same round token the management list keeps
     * ([ImportSessionManagementView.requestId]) — no second queue, no host-side capture window.
     */
    val sessionScopeEpoch: Long = 0L,
    /**
     * D-372 batch 5: the management entry's panel state; null while the IMPORT surface shows the
     * candidate list alone. Opening the panel, refreshing it and opening one session are the only
     * transitions that touch it, and none of them writes anything.
     */
    val sessionManagement: ImportSessionManagementView? = null,
    /**
     * D-376 batch 2 rework (M-2): the candidate ids whose DRAFT FIELDS the user actually edited.
     *
     * This is deliberately separate from [userTouchedCandidateIds], which also pins a mere
     * selection toggle. Prefill must not overwrite a hand-edited field, but a checked row that the
     * user never edited still receives the preview expansion — and only a hand-edited category may
     * be remembered as a merchant memory. Default empty keeps every existing construction valid.
     */
    val userEditedDraftCandidateIds: Set<ImportCandidateId> = emptySet(),
    /**
     * A3: the exact total candidate count of the current session/list window, read through the
     * matching COUNT(*) query. `null` means no authoritative total was read (pre-batch fixtures and
     * fakes); the preview title then falls back to the loaded row count.
     */
    val totalCount: Int? = null,
    /**
     * A1: 用户明确要求「加载并导入全部」— Step 2 主按钮或全选触发的拉完剩余页模式。
     * 该模式下游标未耗尽前禁止生成批量快照，防止静默漏掉未加载页。
     */
    val importAllRequested: Boolean = false,
    /** A1: 剩余页拉取正在进行中（带进度反馈）。 */
    val importAllInProgress: Boolean = false,
    /** A1: 已累计加载的可导入/候选数量，用于进度文案。 */
    val importAllLoadedCount: Int = 0,
    /**
     * A1: 全量加载已触达单次上限（但仍留有游标）。为 true 时停止自动翻页并放行当前已加载明细，
     * 否则「全选全部」形态会反复尝试全量加载而死循环。切换会话/筛选或重载预览页时归零。
     */
    val importAllCapReached: Boolean = false,
)

/** The host's post-review re-read payload of [P503UiEvent.ImportDuplicateReviewResult]. */
data class ImportDuplicateReviewRefresh(
    val rows: ImportReviewRowsResult,
    val detail: ImportCandidateDetailResult? = null,
    val duplicates: ImportDuplicateReviewsResult? = null,
)

/**
 * The pure-reducer decision draft of one import candidate (spec section 4.5.3): the six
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
     * The shared host's subscription point: [P503App] subscribes through the facade for the
     * composition's lifetime and unsubscribes (`null`) on dispose. Last subscription wins.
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

/**
 * The IMPORT tab content (spec sections 6.1/6.4): format entries from the capability matrix (a
 * pending-device-verification entry is shown but never labeled 可用 — CCB XLS on Android),
 * the most recent session summary, the candidate list grouped by the section 3.3.1 classification
 * matrix with the selection checkboxes (先审后勾门: non-selectable classes render no live
 * checkbox), and the batch duplicate disposition affordance of the current pick session.
 *
 * FOUND-P704-D01-01: the overview is a LazyColumn over the pure [importReviewRenderItems] model so
 * the cap-scale candidate list (the registered 10,000 intake cap) composes only the visible window;
 * the previous eager `Column + verticalScroll` composed every row and OOM'd on device. The section
 * copy, order, conditionals and semantics are unchanged — they are projected exactly by the model
 * ([P503ImportReviewRenderItemsTest] pins the mapping, the key contract and the cap-scale shape).
 */
@Composable
internal fun P503ImportScreen(
    view: ImportReviewView?,
    platform: com.unifiedledger.application.ImportPlatformKind?,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onStartFilePick: (ImportFormatId) -> Unit,
    /**
     * P8-04 i1 (D-11): the 「获取导入模板」 entry's intent. Null when the composition root
     * wired no template download port — the row then renders neither the action nor a dead
     * button (the onUseForReconciliation null-wire convention).
     */
    onRequestTemplateDownload: (() -> Unit)? = null,
    onSelectCandidate: (ImportCandidateId) -> Unit,
    onToggleSelection: (ImportCandidateId) -> Unit,
    onGroupDisposition: () -> Unit,
    onGroupConfirm: () -> Unit,
    onGroupClose: () -> Unit,
    onRequestBatchConfirm: () -> Unit,
    onCheckUnknownItem: (ImportCandidateId) -> Unit,
    /**
     * P8-01a i3a (spec section 2.2 entry B): the evidence-focused reconciliation entry. Null when the
     * composition did not wire it, in which case the row renders neither the action nor a dead
     * button.
     */
    onUseForReconciliation: ((String) -> Unit)? = null,
    /**
     * D-372 batch 5: the import-session management entry's callbacks. Null when the composition
     * wired no session-management read (a startup test, a platform without the store), and the
     * surface then renders neither the entry nor a dead button — the same null-wire convention as
     * [onUseForReconciliation].
     */
    sessions: ImportSessionManagementWiring? = null,
    /**
     * D-376 batch 3B: the HIG three-step import shell's state and callbacks. Required because the
     * composition root is the only caller; the P8 body below never reads it, so the desktop surface
     * stays byte-identical.
     */
    higImportSteps: HigImportStepsWiring,
    /**
     * D-372 batch 5: the 整组「仍然导入」 intent — the explicit keep-all action on the
     * OPEN group card. Null when the composition wired no duplicate review, and the card then
     * renders only the frozen 整组标记 action (never a dead button).
     */
    onGroupKeepImport: (() -> Unit)? = null,
) {
    // D-S4-4-1 (spec §10.7): the family dispatches inside the screen, so the P8 body below stays
    // byte-identical and the desktop root and every existing test keep their current output.
    if (LocalUiDesignFamily.current == UiDesignFamily.HIG) {
        HigImportStepsScreen(
            wiring = higImportSteps,
            view = view,
            platform = platform,
            sessions = sessions,
            onRefresh = onRefresh,
            onLoadMore = onLoadMore,
            onRequestTemplateDownload = onRequestTemplateDownload,
            onStartFilePick = onStartFilePick,
            onSelectCandidate = onSelectCandidate,
            onToggleSelection = onToggleSelection,
            onRequestBatchConfirm = onRequestBatchConfirm,
        )
        return
    }
    // A-VIS (J1/J4, R1; D-330 Q3 re-anchor): the 整组确认页's comparison payloads still default
    // to fully expanded — one R1 product decision the re-anchoring keeps — and one card-level
    // switch lets the user collapse them all as a density reduction. (The D-330 bounding governs
    // the member-row LIST only, never the comparison disclosure.) Closing the card (inputRef
    // becomes null) or a new pick session handle resets it; re-enumerating the group under the
    // SAME handle keeps the user's chosen collapse state. The initial value comes from
    // [initialGroupComparisonExpansion] so the production default is itself assertable. Pure
    // presentation state: no reducer event, no persistence, no accounting semantics.
    val openGroupInputRef = view?.groupDisposition?.inputRef
    var comparisonExpansion by remember(openGroupInputRef) { mutableStateOf(initialGroupComparisonExpansion()) }
    // D-330 (Q1 案 C / Q2, recoupled by D-331 as 恒默认零行不记忆): the card's member rows start
    // with the ZERO-MEMBER-ROW default (header + the 查看全部 entry + footer — the retired
    // D-330 bounded prefix's in-viewport measure cost broke P704GP-D-PERF-01 on the b6 shape)
    // and expand only after the user's one action; the expanded state is presentation-local with
    // the same comparisonExpansion discipline — remember keyed on the card handle, so closing the
    // card or a new pick session handle resets it to the zero-row default on the next (re)open.
    // No reducer event, no persistence, no view field. The comparison duty above is untouched:
    // when the rows are listed (expanded), their comparison payloads still default to fully
    // expanded — bounding the LIST is a render-tree measure, not a payload disclosure change.
    var groupCardRowsExpanded by remember(openGroupInputRef) { mutableStateOf(initialGroupCardRowsExpanded()) }
    // P8-04 i1 (D-11): the render gate IS the callback's presence — a null-wired composition
    // renders neither the row nor a dead button (the onUseForReconciliation convention).
    val templateDownloadWired = onRequestTemplateDownload != null
    val groupDuplicateCandidateIds =
        view
            ?.groupDisposition
            ?.items
            ?.map { it.item.duplicateCandidateId }
            .orEmpty()
    // D-372 batch 5: the open card's 整组「仍然导入」 affordance, computed ONCE per
    // composition from the pure state function (enabled only on a fully visible group).
    val groupKeepImport = importGroupKeepImportState(view)
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
    ) {
        // D-372 batch 5: the session-management entry and the filtered-list banner ride
        // the SAME LazyColumn as one extra leading item, so the panel and the candidate list share
        // one scroll container on Android and desktop. The review render model
        // ([importReviewRenderItems]) is untouched: an unwired surface (`sessions == null`) renders
        // exactly the pre-batch item sequence.
        if (sessions != null) {
            item(key = "import-session-management-entry", contentType = "importSessionManagement") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val management = view?.sessionManagement
                    if (management == null) {
                        TextButton(onClick = sessions.open) { Text("导入会话管理") }
                    } else {
                        ImportSessionManagementPanel(management, sessions)
                    }
                    val openScope = view?.openSessionInputRef
                    if (openScope != null) {
                        ImportSessionScopeBanner(openScope, sessions.returnToAll)
                    }
                }
            }
        }
        items(
            items =
                importReviewRenderItems(
                    view,
                    platform,
                    templateDownloadWired,
                    groupCardRowsExpanded = groupCardRowsExpanded,
                ),
            key = { it.stableKey },
            contentType = { it.contentType },
        ) { item ->
            ImportReviewOverviewItem(
                item = item,
                groupDuplicateCandidateIds = groupDuplicateCandidateIds,
                comparisonExpansion = comparisonExpansion,
                onToggleItemComparison = { duplicateCandidateId -> comparisonExpansion = comparisonExpansion.toggle(duplicateCandidateId) },
                onToggleAllComparisons = { comparisonExpansion = comparisonExpansion.batchToggle(groupDuplicateCandidateIds) },
                onExpandGroupCardRows = { groupCardRowsExpanded = true },
                onCollapseGroupCardRows = { groupCardRowsExpanded = false },
                onRefresh = onRefresh,
                onLoadMore = onLoadMore,
                onStartFilePick = onStartFilePick,
                onRequestTemplateDownload = onRequestTemplateDownload,
                onSelectCandidate = onSelectCandidate,
                onToggleSelection = onToggleSelection,
                onGroupDisposition = onGroupDisposition,
                onGroupConfirm = onGroupConfirm,
                onGroupClose = onGroupClose,
                onRequestBatchConfirm = onRequestBatchConfirm,
                onCheckUnknownItem = onCheckUnknownItem,
                onUseForReconciliation = onUseForReconciliation,
                onGroupKeepImport = onGroupKeepImport,
                groupKeepImport = groupKeepImport,
            )
        }
    }
}

/**
 * Renders one flattened [ImportReviewRenderItem] of the IMPORT overview. Every branch keeps the
 * copy, order, semantics labels and accessibility descriptions the pre-lazy screen had (the
 * conditional inclusion itself already happened inside [importReviewRenderItems]), with two
 * main-agent-approved intentional deltas on the open disposition card header: the disclosure
 * copy gains the「共 N 条。」item-count suffix, and a new「本次会话：<inputRef>」line surfaces the
 * opaque pick session handle (the P704SPEC-12/R-Q09-1 sanctioned surface).
 */
@Composable
private fun ImportReviewOverviewItem(
    item: ImportReviewRenderItem,
    groupDuplicateCandidateIds: List<ImportDuplicateCandidateId>,
    comparisonExpansion: ImportComparisonExpansion,
    onToggleItemComparison: (ImportDuplicateCandidateId) -> Unit,
    onToggleAllComparisons: () -> Unit,
    onExpandGroupCardRows: () -> Unit,
    onCollapseGroupCardRows: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onStartFilePick: (ImportFormatId) -> Unit,
    onRequestTemplateDownload: (() -> Unit)? = null,
    onSelectCandidate: (ImportCandidateId) -> Unit,
    onToggleSelection: (ImportCandidateId) -> Unit,
    onGroupDisposition: () -> Unit,
    onGroupConfirm: () -> Unit,
    onGroupClose: () -> Unit,
    onRequestBatchConfirm: () -> Unit,
    onCheckUnknownItem: (ImportCandidateId) -> Unit,
    onUseForReconciliation: ((String) -> Unit)? = null,
    /** D-372 batch 5: the open group card's 整组「仍然导入」 intent; null = unwired. */
    onGroupKeepImport: (() -> Unit)? = null,
    /** D-372 batch 5: the keep-import affordance of the open card (enabled/blocked + counts). */
    groupKeepImport: ImportGroupKeepImportState? = null,
) {
    when (item) {
        ImportReviewRenderItem.TitleBar ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("导入", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = onRefresh) { Text("刷新清单") }
            }
        is ImportReviewRenderItem.NoticeBanner -> {
            Text(
                importReviewNoticeText(item.notice),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(8.dp))
        }
        is ImportReviewRenderItem.SectionDivider ->
            when (item.slot) {
                ImportReviewDividerSlot.FORMATS -> {
                    HorizontalDivider()
                    Spacer(Modifier.height(8.dp))
                }
                ImportReviewDividerSlot.PENDING,
                ImportReviewDividerSlot.BATCH_RESULT,
                -> {
                    Spacer(Modifier.height(8.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(8.dp))
                }
            }
        ImportReviewRenderItem.FormatSectionHeader ->
            Text("选择账单文件", style = MaterialTheme.typography.titleMedium)
        is ImportReviewRenderItem.FormatEntry ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.entry.descriptor.displayName, style = MaterialTheme.typography.bodyMedium)
                    if (item.entry.availability != com.unifiedledger.application.ImportFormatAvailability.AVAILABLE) {
                        // R-Q08-3: honest 待设备运行验证 — never presented as 可用, never silently omitted.
                        Text(
                            "待设备运行验证，暂不可用",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                Button(onClick = { onStartFilePick(item.entry.descriptor.identifier) }) {
                    Text("选择文件")
                }
            }
        // P8-04 i1 (D-11): the 「获取导入模板」 row — one typed dispatch, no availability
        // semantics. The null-wired composition renders no dead action (the row itself is
        // already absent from the render model when the port is unwired).
        ImportReviewRenderItem.TemplateDownloadEntry ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("获取导入模板", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "生成自填导入模板（.xlsx）并保存",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (onRequestTemplateDownload != null) {
                    Button(onClick = onRequestTemplateDownload) {
                        Text("保存")
                    }
                }
            }
        ImportReviewRenderItem.IntakeSessionHeader -> {
            Spacer(Modifier.height(8.dp))
            Text("最近导入", style = MaterialTheme.typography.titleMedium)
        }
        is ImportReviewRenderItem.IntakeSessionLine ->
            Text(item.line, style = MaterialTheme.typography.bodyMedium)
        is ImportReviewRenderItem.IntakeRecordLine ->
            Text(item.line, style = MaterialTheme.typography.bodySmall)
        ImportReviewRenderItem.PendingSectionHeader ->
            Text("待确认草稿", style = MaterialTheme.typography.titleMedium)
        ImportReviewRenderItem.UnloadedEmptyState ->
            Text("导入清单尚未加载。", style = MaterialTheme.typography.bodyMedium)
        ImportReviewRenderItem.NoCandidatesEmptyState ->
            Text("暂无导入候选。", style = MaterialTheme.typography.bodyMedium)
        is ImportReviewRenderItem.GroupHeader -> {
            Spacer(Modifier.height(8.dp))
            Text(
                "${importCandidateClassLabel(item.classToken)}（${item.rowCount}）",
                style = MaterialTheme.typography.titleSmall,
            )
        }
        is ImportReviewRenderItem.CandidateItem ->
            ImportCandidateRow(
                row = item.row,
                selected = item.selected,
                onToggleSelection = onToggleSelection,
                onSelectCandidate = onSelectCandidate,
                onUseForReconciliation = onUseForReconciliation,
            )
        ImportReviewRenderItem.LoadMore -> {
            Spacer(Modifier.height(8.dp))
            Button(onClick = onLoadMore, modifier = Modifier.semantics { contentDescription = "加载更多导入候选" }) {
                Text("加载更多")
            }
        }
        ImportReviewRenderItem.GroupDispositionButton -> {
            Spacer(Modifier.height(8.dp))
            Button(onClick = onGroupDisposition, modifier = Modifier.semantics { contentDescription = "整组标记为重复" }) {
                Text("整组标记为重复")
            }
        }
        ImportReviewRenderItem.GroupEnumerationInProgress ->
            Text("正在整理重复组……", style = MaterialTheme.typography.bodySmall)
        is ImportReviewRenderItem.GroupDispositionCardHeader -> {
            Spacer(Modifier.height(8.dp))
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text(groupDispositionCardHeaderTitle(), style = MaterialTheme.typography.titleMedium)
                Text(
                    groupDispositionCardHeaderDisclosure(item.itemCount),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    groupDispositionCardHeaderSessionText(item.inputRef),
                    style = MaterialTheme.typography.bodySmall,
                )
                // A-VIS (J1, R1; re-anchored D-330 Q3): the frozen 执行前逐条列出 duty is about
                // the payload's REACHABILITY — every comparison text stays reachable in full,
                // never truncated, never silently dropped — not about the system pre-listing
                // every row by default. The card lists ZERO member rows by default (D-331; the
                // D-330 bounded prefix is retired with the b6 regression it caused) and one user
                // action (查看全部) lists every row one by one; within the listed rows the
                // comparisons still default to fully expanded, and this switch remains the
                // user's own density reduction — 收起 all, then 展开 all again.
                val collapsedAll = comparisonExpansion.allCollapsed(groupDuplicateCandidateIds)
                TextButton(
                    onClick = onToggleAllComparisons,
                    modifier =
                        Modifier.semantics {
                            contentDescription =
                                groupDispositionComparisonBatchToggleDescription(
                                    collapsedAll = collapsedAll,
                                    itemCount = item.itemCount,
                                )
                        },
                ) {
                    Text(groupDispositionComparisonBatchToggleText(collapsedAll))
                }
            }
        }
        is ImportReviewRenderItem.GroupCardViewAllRows -> {
            Spacer(Modifier.height(4.dp))
            // D-330 (Q1 案 C): the one action that lists every landed member row — the A-VIS
            // reachability promise. J4: a dedicated, described control.
            TextButton(
                onClick = onExpandGroupCardRows,
                modifier =
                    Modifier.semantics {
                        contentDescription = groupCardViewAllRowsDescription(item.totalCount)
                    },
            ) {
                Text(groupCardViewAllRowsText(item.beyondCount))
            }
        }
        ImportReviewRenderItem.GroupCardCollapseRows -> {
            Spacer(Modifier.height(4.dp))
            // D-330: the exact reverse affordance (展开后可收回, Q1/Q2 闭合项) — back to the
            // default form. D-331: the default is the zero-member-row shape, and the copy
            // names NO count (review P1-2: the restore-count constant is retired with its
            // 0-vs-200 ambiguity — the copy states the effect without one). J4: a dedicated,
            // described control.
            TextButton(
                onClick = onCollapseGroupCardRows,
                modifier =
                    Modifier.semantics {
                        contentDescription = groupCardCollapseRowsDescription()
                    },
            ) {
                Text(groupCardCollapseRowsText())
            }
        }
        is ImportReviewRenderItem.GroupDispositionItem -> {
            // A-VIS (J3): candidate identity and the 待处置/已标记/失败 outcome are unconditional —
            // only the comparison payload discloses.
            val presentationProfile = LocalUiPresentationProfile.current
            val expanded = comparisonExpansion.isExpanded(item.state.item.duplicateCandidateId)
            // B6 group-card paging batch (D-280): the ordinal is assigned when the item's page
            // lands (whole-group 1-based, keyset prefix order) — the O(visible×n) indexOf scan
            // over the landed id list is gone (the D-235 registered residual, DECISIONS :4966).
            val itemOrdinal = item.state.ordinal
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Text(
                    groupDispositionItemCandidateText(item.state, presentationProfile),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    groupDispositionItemComparisonText(item.state, expanded),
                    style = MaterialTheme.typography.bodySmall,
                )
                // J4: a dedicated, described control so the collapsed payload is reachable by
                // assistive technology (expanding renders it verbatim, never merely truncated).
                TextButton(
                    onClick = { onToggleItemComparison(item.state.item.duplicateCandidateId) },
                    modifier =
                        Modifier.semantics {
                            contentDescription =
                                groupDispositionItemComparisonToggleDescription(
                                    expanded = expanded,
                                    candidateId = item.state.item.candidateId,
                                    itemOrdinal = itemOrdinal,
                                    groupOrdinal = item.state.ordinal,
                                    profile = presentationProfile,
                                )
                        },
                ) {
                    Text(groupDispositionItemComparisonToggleText(expanded))
                }
                Text(
                    groupDispositionItemOutcomeText(item.state, presentationProfile),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (presentationProfile == UiPresentationProfile.ANDROID) {
                    // D-369 C: the subject and duplicate candidate ids AND the raw recorded
                    // outcome (disposition name / diagnostic code) leave the normal rows and stay
                    // complete behind 技术信息 (the shared disclosure control).
                    TechnicalInfoSection(
                        rows = groupDispositionItemTechnicalRows(item.state) + groupDispositionItemOutcomeTechnicalRows(item.state),
                        toggleKey = item.state.item.duplicateCandidateId,
                    )
                }
            }
        }
        is ImportReviewRenderItem.GroupDispositionCardFooter -> {
            Spacer(Modifier.height(4.dp))
            Row {
                // D-332 (approved v2, Q1 = ③+① / Q3): while the enumeration round is still
                // landing pages, the confirm affordance is DISABLED — the visualized form of
                // the refusal gate (P503App confirmImportDuplicateGroupDisposition), which
                // stays untouched: the confirm is still refused until the round ends, the
                // disabled state only makes the refusal visible BEFORE the tap (a programmatic
                // tap path still passes the gate). The visible copy never changes (frozen
                // 「确认整组标记」); the in-flight hint lives in contentDescription only (Q3),
                // and the round-end state carries no description at all (the enabled button is
                // self-explanatory — the pre-D-332 a11y face). The 关闭 button stays clickable
                // in both states (case ③'s boundary).
                val inFlight = item.enumerationInProgress
                Button(
                    onClick = onGroupConfirm,
                    enabled = !inFlight,
                    modifier =
                        if (inFlight) {
                            Modifier.semantics {
                                contentDescription = groupDispositionCardFooterInFlightDescription()
                            }
                        } else {
                            Modifier
                        },
                ) { Text(groupDispositionCardFooterConfirmText()) }
                Spacer(Modifier.width(8.dp))
                // D-372 batch 5: 整组「仍然导入」 — the ONE explicit action that keeps the
                // whole reviewed group importable. It sits beside the frozen 整组标记 action and
                // changes nothing about it. The action is enabled only when the WHOLE group is
                // visible ([ImportGroupKeepImportState.enabled]: every counted member landed, no
                // enumeration round running, no earlier decision on this card), so a half-landed
                // group can never be authorized; the disabled face says WHY (no dead button).
                if (onGroupKeepImport != null && groupKeepImport != null) {
                    OutlinedButton(
                        onClick = onGroupKeepImport,
                        enabled = groupKeepImport.enabled,
                        modifier =
                            Modifier.semantics {
                                contentDescription = groupKeepImportContentDescription(groupKeepImport)
                            },
                    ) {
                        Text(importGroupKeepImportActionText(groupKeepImport))
                    }
                    Spacer(Modifier.width(8.dp))
                }
                OutlinedButton(onClick = onGroupClose) { Text(groupDispositionCardFooterCloseText()) }
            }
            groupKeepImport?.let { state ->
                state.block?.let { block ->
                    Text(
                        importGroupKeepImportBlockText(block),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                state.run?.let { run ->
                    Text(importGroupKeepImportRunText(run), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        is ImportReviewRenderItem.BatchConfirmButton -> {
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = onRequestBatchConfirm,
                modifier = Modifier.semantics { contentDescription = "进入批量确认" },
            ) {
                Text("进入批量确认（${item.selectionCount} 项）")
            }
        }
        ImportReviewRenderItem.BatchResultHeader ->
            Text("批量结果", style = MaterialTheme.typography.titleMedium)
        is ImportReviewRenderItem.BatchResultLine ->
            Text(item.line, style = MaterialTheme.typography.bodySmall)
        is ImportReviewRenderItem.UnknownCheckItem ->
            Button(
                onClick = { onCheckUnknownItem(item.candidateId) },
                modifier = Modifier.semantics { contentDescription = "核对未知项" },
            ) {
                Text("核对该项")
            }
    }
}

@Composable
private fun ImportCandidateRow(
    row: com.unifiedledger.application.ImportReviewRow,
    selected: Boolean,
    onToggleSelection: (ImportCandidateId) -> Unit,
    onSelectCandidate: (ImportCandidateId) -> Unit,
    onUseForReconciliation: ((String) -> Unit)? = null,
) {
    val rowClass = classifyImportCandidate(row)
    val presentationProfile = LocalUiPresentationProfile.current
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = "查看候选详情") { onSelectCandidate(row.candidateId) }
                .padding(vertical = 4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // A routed repair row classifies through the decision matrix, so the same gate also
            // renders its checkbox (and lets the seeded default be unchecked). B-1: a row the
            // batch can pre-append a route for is explicitly selectable even while the frozen
            // matrix still calls it 来源事实不完整.
            if (rowClass.selectable || importBatchCanPreAppendSelect(row)) {
                Checkbox(
                    checked = selected,
                    onCheckedChange = { onToggleSelection(row.candidateId) },
                    modifier = Modifier.semantics { contentDescription = "勾选候选" },
                )
            } else {
                Spacer(Modifier.width(48.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    importCandidateAmountText(row),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    importCandidateMetaText(row, presentationProfile),
                    style = MaterialTheme.typography.bodySmall,
                )
                importSessionReviewMarkerText(row.sessionReviewMarker)?.let { markerText ->
                    Text(markerText, style = MaterialTheme.typography.bodySmall)
                }
                if (rowClass == ImportCandidateClass.INCOMPLETE_SOURCE_FACTS) {
                    // R-Q10-3: 说明缺什么来源事实，不以通用错误掩盖；无编辑入口。
                    Text(
                        importIncompleteSourceFactsExplanation(row),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                // P8-01a i3a (spec sections 2.2 entry B / 2.7; D-308 item 4): the derived
                // 「已用于核对既有分录」 marker (an active evidence_link exists — no import status row
                // is written for it), and the evidence-focused reconciliation entry only while the
                // candidate's evidence is UNLINKED. The two are mutually exclusive by construction.
                if (row.usedForReconciliation) {
                    Text(
                        IMPORT_USED_FOR_RECONCILIATION_TEXT,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.semantics { contentDescription = IMPORT_USED_FOR_RECONCILIATION_TEXT },
                    )
                } else {
                    val evidenceId = row.evidenceId
                    val useForReconciliation = onUseForReconciliation
                    if (useForReconciliation != null && evidenceId != null) {
                        TextButton(
                            onClick = { useForReconciliation(evidenceId) },
                            modifier = Modifier.semantics { contentDescription = RECONCILIATION_EVIDENCE_ENTRY_TITLE },
                        ) {
                            Text(RECONCILIATION_EVIDENCE_ENTRY_TITLE)
                        }
                    }
                }
            }
        }
    }
}

/**
 * The import candidate detail (spec sections 3.3.1/4.5.3/6.1): the candidate's class banner and
 * source facts, the decision form derived from the candidate kind (the six
 * `ImportConfirmDecisionFields` variants, D-143 same-source catalog options), the duplicate
 * comparison set with the three-value review actions (审核期间禁重复提交), and the same
 * selection gate as the list. The form is a pure reducer draft; P7-04.D adds the 批量确认 entry
 * (table 6.2a: 携详情决策进入确认页).
 */
@Composable
internal fun P503ImportCandidateDetailScreen(
    state: P503AppState.ImportCandidateDetail,
    defaultCurrency: com.unifiedledger.domain.CurrencyUnit,
    validation: P503ImportDecisionValidation,
    catalogAccounts: List<ManageableAccountView>,
    expenseCategories: List<ExpenseCategoryOption>,
    // FIX-INCOME-FACE-1 (D-154, review F1): the income-side catalog options, the same
    // authoritative leaf INCOME categories the entry income flow consumes (D-143 同源). Rendered
    // by the decision form's 分类 block ONLY for the direction-dependent ordinary_flow face
    // ("in" → OrdinaryFlowFormalFactory's income commit); every other requiresCategory face
    // (credit_expense direct and refund profiles, mixed_payment) commits an EXPENSE category
    // and keeps the expense options. The kind and direction tokens live on the candidate
    // detail row, already in scope below, so neither argument crosses the host call site.
    incomeCategories: List<IncomeCategoryOption>,
    // A-PERF (P7-04 read-governance batch, spec section 2.3): true while the cached authoritative
    // catalog snapshot has not loaded yet (the honest 载入中 window). The decision form presents
    // the explicit placeholder instead of an empty-but-authoritative-looking catalog (S2-2);
    // the batch-confirmation entry stays disabled in the window (必填 null 不提交).
    catalogLoading: Boolean,
    onUpdateDecisionField: (ImportDecisionFieldUpdate) -> Unit,
    onToggleSelection: (ImportCandidateId) -> Unit,
    onSubmitDuplicateReview: (ImportDuplicateReviewUiDecision) -> Unit,
    /** D-372 batch 2c: true when the composition root wired the route append surface. */
    routeRepairWired: Boolean,
    onSubmitImportRoute: (com.unifiedledger.application.ImportRouteKind) -> Unit,
    /** D-372 batch 2c: targeted detail re-read after a maybe-landed append. */
    onReloadImportRouteDetail: () -> Unit,
    /** D-372 batch 5: the explicit "remember account/category mapping" action. */
    onRememberImportMapping: (com.unifiedledger.domain.AccountId?, com.unifiedledger.domain.CategoryId?) -> Unit,
    /** D-372 batch 5: reopen the candidate after a real draft-write conflict. */
    onReopenImportCandidate: () -> Unit,
    onRequestBatchConfirm: () -> Unit,
    onClose: () -> Unit,
) {
    // D-S4-4-1 (spec §10.7): the family dispatches inside the screen; the P8 body below stays
    // byte-identical, so the desktop root and every existing test keep their current output.
    if (LocalUiDesignFamily.current == UiDesignFamily.HIG) {
        HigImportCandidateScreen(
            state = state,
            defaultCurrency = defaultCurrency,
            validation = validation,
            catalogAccounts = catalogAccounts,
            expenseCategories = expenseCategories,
            incomeCategories = incomeCategories,
            catalogLoading = catalogLoading,
            onUpdateDecisionField = onUpdateDecisionField,
            onToggleSelection = onToggleSelection,
            onSubmitDuplicateReview = onSubmitDuplicateReview,
            routeRepairWired = routeRepairWired,
            onSubmitImportRoute = onSubmitImportRoute,
            onReloadImportRouteDetail = onReloadImportRouteDetail,
            onRememberImportMapping = onRememberImportMapping,
            onReopenImportCandidate = onReopenImportCandidate,
            onRequestBatchConfirm = onRequestBatchConfirm,
            onClose = onClose,
        )
        return
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
    ) {
        val presentationProfile = LocalUiPresentationProfile.current
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("候选详情", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onClose) { Text("返回") }
        }
        state.notice?.let { notice ->
            Text(
                importReviewNoticeText(notice),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(8.dp))
        }
        state.mappingNotice?.let { notice ->
            Text(
                when (notice) {
                    ImportMappingNotice.REMEMBERED -> "已记住本次明确选择的账户／分类，仅用于未来同类单据的空白预填。"
                    ImportMappingNotice.READ_FAILED -> "无法读取已保存的草稿或已记住的账户／分类映射；本次未自动填充，其他字段不受影响。"
                    ImportMappingNotice.WRITE_FAILED -> "未能保存映射；已记住的旧映射保持不变，请稍后重试。"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (notice == ImportMappingNotice.REMEMBERED) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(8.dp))
        }
        state.importDraftSaveError?.let { error ->
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(8.dp))
        }
        if (state.importDraftConflict) {
            Text(
                "草稿已被其他编辑更新，本次输入未保存；当前输入仍保留。请重新打开候选后再保存，避免覆盖外部编辑。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            Button(
                onClick = onReopenImportCandidate,
                modifier = Modifier.semantics { contentDescription = "重新打开候选" },
            ) {
                Text("重新打开候选")
            }
            Spacer(Modifier.height(8.dp))
        }
        // D-372 batch 2c: after an Accepted append whose detail re-read failed (or a write whose
        // outcome is unknown), the carried row is stale. Block a second append and offer a
        // targeted re-read that confirms whether the route already landed.
        if (state.routeWriteState != ImportRouteWriteState.NONE || state.routeReloadPending) {
            Text(
                "本次保存可能已生效，但详情未能确认；请重新读取详情核对，勿直接再次保存。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            if (state.routeReloadPending) {
                Text("正在重新读取详情……", style = MaterialTheme.typography.bodySmall)
            } else {
                Button(
                    onClick = onReloadImportRouteDetail,
                    modifier = Modifier.semantics { contentDescription = "重新读取详情" },
                ) {
                    Text("重新读取详情")
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        val row = (state.detail as? ImportCandidateDetailResult.Found)?.detail?.row
        when {
            state.detail is ImportCandidateDetailResult.Unavailable ->
                Text("无法读取候选详情（本地数据库不可用）。", color = MaterialTheme.colorScheme.error)
            state.detail is ImportCandidateDetailResult.Absent ->
                Text("该候选不存在或不在当前账本。", color = MaterialTheme.colorScheme.error)
            row != null -> {
                val rowClass = classifyImportCandidate(row)
                Text(
                    importCandidateClassLabel(rowClass),
                    style = MaterialTheme.typography.titleMedium,
                    color =
                        when {
                            // D-376 batch 3A: RESOLVED (confirmed/rejected) is a neutral historical
                            // outcome, never the error red the other non-selectable red lines use.
                            rowClass == ImportCandidateClass.RESOLVED -> MaterialTheme.colorScheme.onSurfaceVariant
                            rowClass.selectable -> MaterialTheme.colorScheme.primary
                            importCandidateClassUsesErrorTone(rowClass) -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
                Spacer(Modifier.height(4.dp))
                Text(importCandidateAmountText(row), style = MaterialTheme.typography.bodyMedium)
                Text(importCandidateMetaText(row, presentationProfile), style = MaterialTheme.typography.bodySmall)
                importSessionReviewMarkerText(row.sessionReviewMarker)?.let { markerText ->
                    Text(markerText, style = MaterialTheme.typography.bodySmall)
                }
                if (rowClass == ImportCandidateClass.INCOMPLETE_SOURCE_FACTS) {
                    Text(
                        importIncompleteSourceFactsExplanation(row),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                // P8-04 i3b (D-19): the read-only match-basis area, fed ONLY from the
                // session-memory map (ImportReviewView.sessionMatchBases). No basis in this
                // session — a non-self-entry format, a catalog-less session, or a restart —
                // leaves the area unrendered; it is display-only and never persists anything
                // (D-016).
                // P8-04 i3b (D-7, F-L1): the note display slot is INDEPENDENT of the basis —
                // a catalog-less self-entry session carries noteText without any matchBasis,
                // so the note renders whenever the session map has it, alone if need be.
                val overviewView = state.overview.importReview
                if (overviewView != null && importDetailShowsMatchBasis(overviewView.sessionMatchBases, row.candidateId)) {
                    Spacer(Modifier.height(8.dp))
                    Text("匹配依据", style = MaterialTheme.typography.titleSmall)
                    importMatchBasisLines(overviewView.sessionMatchBases.getValue(row.candidateId)).forEach { line ->
                        Text(line, style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (overviewView != null && importDetailShowsNote(overviewView.sessionNotes, row.candidateId)) {
                    importDetailNoteLine(overviewView.sessionNotes, row.candidateId)?.let { note ->
                        Spacer(Modifier.height(4.dp))
                        Text(note, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.height(8.dp))
                ImportDetailSelectionRow(rowClass, row, state, onToggleSelection)
                Spacer(Modifier.height(8.dp))
                val face = importDecisionFormFace(row)
                // A stored route is the authoritative decision: the candidate-kind form must not
                // stay editable beside it (confirm reads the route, not the draft).
                if (face != null && importRouteDetailShowsDraftForm(row)) {
                    // A-PERF (S2-2): the loading window's presentation decision is the pure,
                    // JVM-tested [importDecisionCatalogPlaceholder] — the explicit 载入中
                    // placeholder, never an empty option set presented as the authoritative
                    // catalog. The form section renders once the loaded snapshot recomposes this
                    // screen.
                    importDecisionCatalogPlaceholder(catalogLoading)?.let { placeholder ->
                        Text(
                            placeholder,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                    } ?: ImportDecisionFormSection(
                        form = state.form,
                        face = face,
                        catalogAccounts = catalogAccounts,
                        expenseCategories = expenseCategories,
                        incomeCategories = incomeCategories,
                        // FIX-INCOME-FACE-1 (D-154, review F1): the structured kind + direction
                        // tokens from the candidate detail row (the same fields the commit
                        // path reads), not display strings.
                        candidateKind = row.candidateKind,
                        directionToken = row.directionToken,
                        onUpdate = onUpdateDecisionField,
                    )
                    // P503DraftValidation pattern: the errors are evaluated once per render and the
                    // missing-field summary is read from them (mixed 确认时间缺失 = 不可提交, E13).
                    val mixedTargetPrecision =
                        if (row.candidateKind == "mixed_payment") {
                            importDraftMixedTargetPrecisionForAccounts(
                                catalogAccounts,
                                state.form.assetAccountId,
                                state.form.creditLiabilityAccountId,
                            )
                        } else {
                            null
                        }
                    val currency = importDraftCurrencyForValidation(row, state.form, catalogAccounts, defaultCurrency)
                    val errors = validation.errors(state.form, face, currency)
                    val mixedLegError =
                        validation.mixedLegPrecisionError(row, state.form, currency, mixedTargetPrecision)
                    if (mixedLegError != null) {
                        Text(
                            mixedLegError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else if (errors.hasErrors) {
                        Text(
                            "决策未补全，尚不可提交确认${if (errors.missingConfirmedAt) "（须填写确认时间）" else ""}。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        Text("决策已补全。", style = MaterialTheme.typography.bodySmall)
                    }
                }
                // D-372 batch 5: an explicit, click-only "remember mapping" action. The button is
                // rendered ONLY when at least one current form value is a real active asset account
                // or a direction-matched catalog category; nothing is stored merely by opening the
                // detail or filling the form. A credit-liability leg never appears here, and the
                // route/confirmation rows are untouched.
                if (row.route == null) {
                    val shape = importDecisionDraftShapeForRow(row)
                    val editable =
                        shape?.let { com.unifiedledger.application.importDecisionDraftEditableFields(it) }.orEmpty()
                    val fundingTarget =
                        if (com.unifiedledger.application.ImportDecisionDraftField.FUNDING_ACCOUNT in editable) {
                            catalogAccounts.firstOrNull {
                                it.kind == com.unifiedledger.domain.AccountKind.ASSET &&
                                    it.active &&
                                    it.accountId == state.form.fundingAccountId
                            }
                        } else {
                            null
                        }
                    val categoryTarget =
                        if (com.unifiedledger.application.ImportDecisionDraftField.CATEGORY in editable) {
                            importDecisionCategoryOptions(row.candidateKind, row.directionToken, incomeCategories, expenseCategories)
                                .firstOrNull { it.categoryId == state.form.categoryId }
                        } else {
                            null
                        }
                    if (fundingTarget != null || categoryTarget != null) {
                        Spacer(Modifier.height(8.dp))
                        Text("记住账户／分类映射", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "只记住本次明确选择的账户与分类；未来同类空白预填，不覆盖已填内容，也不改变已存路线或确认。",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Button(
                            onClick = { onRememberImportMapping(fundingTarget?.accountId, categoryTarget?.categoryId) },
                            modifier = Modifier.semantics { contentDescription = "记住账户／分类映射" },
                        ) {
                            Text("记住账户／分类映射")
                        }
                    }
                }
                // D-372 batch 2c: the stored route is shown read-only; confirmation uses it.
                // D-372 batch 3 C1: the detail read's relation verdict is computed from the SAME
                // payload, so a stored linked refund can be checked against the fresh derivation.
                val detailRow = (state.detail as? ImportCandidateDetailResult.Found)?.detail
                val refundOffer = importRefundRouteOffer(row, detailRow?.refundRouting)
                row.route?.let { storedRoute ->
                    Spacer(Modifier.height(8.dp))
                    Text("已存路线 #${storedRoute.sequence}", style = MaterialTheme.typography.titleMedium)
                    val storedKind =
                        when (storedRoute.kind) {
                            com.unifiedledger.application.ImportRouteKind.ORDINARY_EXPENSE -> "普通支出"
                            com.unifiedledger.application.ImportRouteKind.ORDINARY_INCOME -> "普通收入"
                            com.unifiedledger.application.ImportRouteKind.REFUND_FALLBACK_INCOME -> "退款返款收入"
                            com.unifiedledger.application.ImportRouteKind.REFUND_RECEIPT -> "关联退款"
                            com.unifiedledger.application.ImportRouteKind.ACCOUNT_TRANSFER -> "账户转账"
                        }
                    val storedLegs =
                        when (storedRoute.kind) {
                            com.unifiedledger.application.ImportRouteKind.ACCOUNT_TRANSFER ->
                                "转出账户 ${storedRoute.fromAccountId ?: "未解"}；转入账户 ${storedRoute.toAccountId ?: "未解"}"
                            com.unifiedledger.application.ImportRouteKind.REFUND_RECEIPT ->
                                "原交易 ${storedRoute.originalTransactionId ?: "未解"}；" +
                                    "继承分类 ${storedRoute.inheritedCategoryId?.let { importRefundInheritedCategoryLabel(it, expenseCategories) } ?: "未解"}（随原支出，不记普通收入）；" +
                                    "到账账户 ${storedRoute.fundingAccountId ?: "未解"}"
                            else -> "分类 ${storedRoute.categoryId ?: "未解"}；资金账户 ${storedRoute.fundingAccountId ?: "未解"}"
                        }
                    Text("$storedKind；$storedLegs", style = MaterialTheme.typography.bodySmall)
                    importRouteReviewFlagText(storedRoute.reviewFlags)?.let { flagText ->
                        Text("复核标记：$flagText", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("确认将按该已存路线入账。", style = MaterialTheme.typography.bodySmall)
                }
                // D-372 batch 3 C1: a stored linked refund whose relation the fresh read no longer
                // proves is NEVER silently downgraded to the fallback income. The detail explains
                // it and offers a targeted re-review; the stale revision stays untouched until the
                // user decides again.
                if (importRefundStoredRouteNeedsReview(row, refundOffer)) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        importRefundOfferText(refundOffer)
                            ?.let { "已存关联退款路线与当前读取不一致：$it" }
                            ?: "已存关联退款路线与当前读取不一致，请重新复核后再决定。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    Text("不会自动改为返款收入，也不会自动切换旧路线。", style = MaterialTheme.typography.bodySmall)
                    if (state.routeReloadPending) {
                        Text("正在重新读取详情……", style = MaterialTheme.typography.bodySmall)
                    } else {
                        Button(
                            onClick = onReloadImportRouteDetail,
                            modifier = Modifier.semantics { contentDescription = "重新复核原交易关联" },
                        ) {
                            Text("重新复核原交易关联")
                        }
                    }
                }
                // D-372 batch 3 C1: an unrouted refund row whose verdict authorizes no route still
                // shows WHY — the reason is visible while no confirmation action is offered.
                if (row.route == null &&
                    (refundOffer is ImportRefundRouteOffer.Blocked || refundOffer is ImportRefundRouteOffer.RoutingUnread)
                ) {
                    Spacer(Modifier.height(8.dp))
                    importRefundOfferText(refundOffer)?.let { text ->
                        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
                // D-372 batch 2c: the explicit repair-route action. It reuses the SAME catalog
                // selectors the decision form uses (real asset accounts, direction-matched
                // categories) and writes an append-only revision; the confirmation page then
                // presents the stored route instead of the candidate's original kind.
                // D-372 batch 3 C1: a generic refund source is decided by the detail read's
                // relation verdict — linked (inherited category, read-only) or explicit fallback.
                // D-372 route re-decision: a stored refund revision the fresh read contradicts can be
                // replaced by ONE explicit new decision (never automatically); every other stored
                // route keeps its single-revision rule.
                val repairKind = importRouteAuthorizedKind(row, detailRow?.refundRouting)
                if (routeRepairWired && repairKind != null && importRouteAppendAllowed(state, row)) {
                    Spacer(Modifier.height(8.dp))
                    if (refundOffer is ImportRefundRouteOffer.Linked || refundOffer is ImportRefundRouteOffer.Fallback) {
                        ImportRefundRouteSection(
                            offer = refundOffer,
                            form = state.form,
                            catalogAccounts = catalogAccounts,
                            expenseCategories = expenseCategories,
                            incomeCategories = incomeCategories,
                            routeSubmitting = state.routeSubmitting,
                            isResave = row.route != null,
                            onUpdateDecisionField = onUpdateDecisionField,
                            onSubmitImportRoute = onSubmitImportRoute,
                        )
                    } else {
                        Text("修正入账路线", style = MaterialTheme.typography.titleMedium)
                        val kindLabel =
                            when (repairKind) {
                                com.unifiedledger.application.ImportRouteKind.ORDINARY_INCOME -> "普通收入"
                                com.unifiedledger.application.ImportRouteKind.REFUND_FALLBACK_INCOME -> "退款返款收入"
                                else -> "普通支出"
                            }
                        Text(
                            if (repairKind == com.unifiedledger.application.ImportRouteKind.REFUND_FALLBACK_INCOME) {
                                "未唯一关联原支出：将按普通收入「退款返款」入账，原交易不改写，并保留复核标记。"
                            } else {
                                "将按实际方向记为$kindLabel（追加一条只读决定，不改写来源事实）。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (row.candidateKind == "transfer_flow_missing_leg") {
                            Text(
                                "确认预览会显示复核标记：由缺腿转账修正为普通收支。",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Text("分类", style = MaterialTheme.typography.titleSmall)
                        importDecisionCategoryOptions("ordinary_flow", row.directionToken, incomeCategories, expenseCategories).forEach { option ->
                            TextButton(onClick = { onUpdateDecisionField(ImportDecisionFieldUpdate.Category(option.categoryId)) }) {
                                Text(if (option.categoryId == state.form.categoryId) "● ${option.label}" else "○ ${option.label}")
                            }
                        }
                        Text("资金账户", style = MaterialTheme.typography.titleSmall)
                        catalogAccounts
                            .filter { it.kind == com.unifiedledger.domain.AccountKind.ASSET && it.active }
                            .forEach { option ->
                                TextButton(onClick = { onUpdateDecisionField(ImportDecisionFieldUpdate.FundingAccount(option.accountId)) }) {
                                    Text(if (option.accountId == state.form.fundingAccountId) "● ${option.name}" else "○ ${option.name}")
                                }
                            }
                        if (state.routeSubmitting) {
                            Text("路线保存中……", style = MaterialTheme.typography.bodyMedium)
                        } else {
                            Button(
                                onClick = { onSubmitImportRoute(repairKind) },
                                enabled = state.form.categoryId != null && state.form.fundingAccountId != null,
                                modifier = Modifier.semantics { contentDescription = "保存修正路线" },
                            ) {
                                Text("保存修正路线")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                ImportDuplicateReviewSection(
                    state = state,
                    onSubmitDuplicateReview = onSubmitDuplicateReview,
                )
                // P7-04.D (table 6.2a: ImportCandidateDetail effect 携详情决策进入确认页)： the
                // entry is afforded only for a non-empty selection (the reducer effect itself is
                // unconditional — the SelectTransaction precedent).
                if (
                    state.overview.importReview
                        ?.selectedCandidateIds
                        ?.isNotEmpty() == true
                ) {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onRequestBatchConfirm,
                        modifier = Modifier.semantics { contentDescription = "进入批量确认" },
                    ) {
                        Text("进入批量确认")
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportDetailSelectionRow(
    rowClass: ImportCandidateClass,
    row: com.unifiedledger.application.ImportReviewRow,
    state: P503AppState.ImportCandidateDetail,
    onToggleSelection: (ImportCandidateId) -> Unit,
) {
    val selected =
        state.overview.importReview
            ?.selectedCandidateIds
            ?.contains(row.candidateId) == true
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (rowClass.selectable || importBatchCanPreAppendSelect(row)) {
            Checkbox(
                checked = selected,
                onCheckedChange = { onToggleSelection(row.candidateId) },
                modifier = Modifier.semantics { contentDescription = "勾选候选" },
            )
            Text("勾选进入批量确认（须先补齐决策）", style = MaterialTheme.typography.bodySmall)
        } else {
            Text("该候选当前不可勾选${if (rowClass == ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW) "（疑似重复须先完成人工处置）" else ""}。", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * D-372 batch 3 C1: the one refund-route section of the candidate detail. It renders EXACTLY the
 * action the detail read authorizes:
 *
 * - linked: the original is shown read-only, the inherited exact expense category is shown
 *   read-only (the user never picks a category for a linked refund), and the user picks the real
 *   own receiving account;
 * - unlinked: the fallback reason is stated and the user picks the income category plus the
 *   receiving account (the route keeps the unlinked review marker).
 *
 * A blocked or unread verdict never reaches this composable: the caller renders the explanation
 * without an action, so no confirmation entry exists for it.
 */
@Composable
private fun ImportRefundRouteSection(
    offer: ImportRefundRouteOffer,
    form: ImportDecisionDraft,
    catalogAccounts: List<ManageableAccountView>,
    expenseCategories: List<ExpenseCategoryOption>,
    incomeCategories: List<IncomeCategoryOption>,
    routeSubmitting: Boolean,
    isResave: Boolean,
    onUpdateDecisionField: (ImportDecisionFieldUpdate) -> Unit,
    onSubmitImportRoute: (com.unifiedledger.application.ImportRouteKind) -> Unit,
) {
    Text(
        if (offer is ImportRefundRouteOffer.Linked) "关联退款" else "退款返款（未关联原支出）",
        style = MaterialTheme.typography.titleMedium,
    )
    if (isResave) {
        // D-372: an explicit re-decision over a stored revision. The stored revision is
        // append-only history and is never rewritten; the new one becomes the confirmation input.
        Text(
            "已存路线保留在历史，不会被改写；下面的决定将作为一条新修订追加，确认时以最新修订为准。",
            style = MaterialTheme.typography.bodySmall,
        )
    }
    importRefundOfferText(offer)?.let { text ->
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
    if (offer is ImportRefundRouteOffer.Linked) {
        // The original and the inherited category are FACTS of the link: display-only. The user
        // picks the receiving account, which is the one field a link does not determine.
        Text("原交易 ${offer.originalTransactionId}", style = MaterialTheme.typography.bodySmall)
        Text(
            "继承分类 ${importRefundInheritedCategoryLabel(offer.inheritedCategoryId, expenseCategories)}（只读，随原支出）",
            style = MaterialTheme.typography.bodySmall,
        )
    } else {
        Text("收款分类（普通收入）", style = MaterialTheme.typography.titleSmall)
        importDecisionCategoryOptions("ordinary_flow", "in", incomeCategories, expenseCategories).forEach { option ->
            TextButton(onClick = { onUpdateDecisionField(ImportDecisionFieldUpdate.Category(option.categoryId)) }) {
                Text(if (option.categoryId == form.categoryId) "● ${option.label}" else "○ ${option.label}")
            }
        }
    }
    Text("到账账户", style = MaterialTheme.typography.titleSmall)
    catalogAccounts
        .filter { it.kind == com.unifiedledger.domain.AccountKind.ASSET && it.active }
        .forEach { option ->
            TextButton(onClick = { onUpdateDecisionField(ImportDecisionFieldUpdate.FundingAccount(option.accountId)) }) {
                Text(if (option.accountId == form.fundingAccountId) "● ${option.name}" else "○ ${option.name}")
            }
        }
    if (routeSubmitting) {
        Text("路线保存中……", style = MaterialTheme.typography.bodyMedium)
    } else {
        val enabled =
            if (offer is ImportRefundRouteOffer.Linked) {
                form.fundingAccountId != null
            } else {
                form.categoryId != null && form.fundingAccountId != null
            }
        val kind = importRefundOfferKind(offer) ?: return
        Button(
            onClick = { onSubmitImportRoute(kind) },
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = "保存退款路线" },
        ) {
            Text(
                when {
                    isResave && offer is ImportRefundRouteOffer.Linked -> "另存关联退款路线"
                    isResave -> "另存返款路线"
                    offer is ImportRefundRouteOffer.Linked -> "保存关联退款路线"
                    else -> "保存返款路线"
                },
            )
        }
    }
}

/**
 * FIX-INCOME-FACE-1 (D-154): one rendered 分类 option of the import decision form, the common
 * shape of the expense and the income catalog option (both expose categoryId + label; the
 * posting account stays a commit-path concern, never rendered here).
 */
internal data class ImportDecisionCategoryOption(
    val categoryId: CategoryId,
    val label: String,
)

/**
 * FIX-INCOME-FACE-1 (D-154, review F1): the decision face's category source is face-matched to
 * what the commit path will actually require. ONLY the ordinary_flow face is direction
 * dependent — OrdinaryFlowFormalFactory dispatches on the candidate's structured direction
 * token ("in" → income commit requiring an INCOME category, "out" → expense commit). Every
 * other requiresCategory face commits an EXPENSE category regardless of the direction token:
 * credit_expense (direct profile) via the credit-expense commit; credit_expense with the
 * refund profile via createCreditRefundReceipt, which requires the ORIGINAL expense's exact
 * secondary EXPENSE category (RefundReceipt rejects kind != EXPENSE with InvalidRefundReceipt)
 * and whose rows carry a hardcoded "in" direction token that must NOT flip the source; and
 * mixed_payment via the mixed commit. So the arm decision is
 * `candidateKind == "ordinary_flow" && directionToken == "in"` → income options; every other
 * kind/token (including a null token) keeps the expense options, the pre-fix behavior. Pure so
 * the face×direction matrix vectors are JVM-asserted (spec section 3).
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

@Composable
private fun ImportDecisionFormSection(
    form: ImportDecisionDraft,
    face: ImportDecisionFormFace,
    catalogAccounts: List<ManageableAccountView>,
    expenseCategories: List<ExpenseCategoryOption>,
    incomeCategories: List<IncomeCategoryOption>,
    candidateKind: String,
    directionToken: String?,
    onUpdate: (ImportDecisionFieldUpdate) -> Unit,
) {
    Text("补齐决策", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
    val assetAccounts = catalogAccounts.filter { it.kind == com.unifiedledger.domain.AccountKind.ASSET && it.active }
    val creditAccounts = catalogAccounts.filter { it.kind == com.unifiedledger.domain.AccountKind.LIABILITY && it.active }
    if (face.requiresCategory) {
        Text("分类", style = MaterialTheme.typography.titleSmall)
        // FIX-INCOME-FACE-1 (D-154, review F1): the 分类 block renders the face-matched
        // category source — only the ordinary_flow face is direction-dependent ("in" → income
        // leaf options, satisfying SecondaryCategoryRequired); the credit_expense (direct and
        // refund profiles) and mixed_payment faces always render expense options. The transfer
        // faces (转出/转入) have no 分类 section and are untouched.
        importDecisionCategoryOptions(candidateKind, directionToken, incomeCategories, expenseCategories).forEach { option ->
            TextButton(onClick = { onUpdate(ImportDecisionFieldUpdate.Category(option.categoryId)) }) {
                Text(if (option.categoryId == form.categoryId) "● ${option.label}" else "○ ${option.label}")
            }
        }
    }
    if (face.requiresFundingAccount) {
        Text("资金账户", style = MaterialTheme.typography.titleSmall)
        assetAccounts.forEach { option ->
            TextButton(onClick = { onUpdate(ImportDecisionFieldUpdate.FundingAccount(option.accountId)) }) {
                Text(if (option.accountId == form.fundingAccountId) "● ${option.name}" else "○ ${option.name}")
            }
        }
    }
    if (face.requiresFromAccount) {
        Text("转出账户", style = MaterialTheme.typography.titleSmall)
        assetAccounts.forEach { option ->
            TextButton(onClick = { onUpdate(ImportDecisionFieldUpdate.FromAccount(option.accountId)) }) {
                Text(if (option.accountId == form.fromAccountId) "● ${option.name}" else "○ ${option.name}")
            }
        }
    }
    if (face.requiresToAccount) {
        Text("转入账户", style = MaterialTheme.typography.titleSmall)
        assetAccounts.forEach { option ->
            TextButton(onClick = { onUpdate(ImportDecisionFieldUpdate.ToAccount(option.accountId)) }) {
                Text(if (option.accountId == form.toAccountId) "● ${option.name}" else "○ ${option.name}")
            }
        }
    }
    if (face.requiresAssetAccount) {
        Text("资产腿账户", style = MaterialTheme.typography.titleSmall)
        assetAccounts.forEach { option ->
            TextButton(onClick = { onUpdate(ImportDecisionFieldUpdate.AssetAccount(option.accountId)) }) {
                Text(if (option.accountId == form.assetAccountId) "● ${option.name}" else "○ ${option.name}")
            }
        }
    }
    if (face.requiresCreditAccount) {
        Text("信用账户", style = MaterialTheme.typography.titleSmall)
        creditAccounts.forEach { option ->
            TextButton(onClick = { onUpdate(ImportDecisionFieldUpdate.CreditAccount(option.accountId)) }) {
                Text(if (option.accountId == form.creditLiabilityAccountId) "● ${option.name}" else "○ ${option.name}")
            }
        }
    }
    if (face.requiresOriginalTransaction) {
        OutlinedTextField(
            value = form.originalTransactionId?.value ?: "",
            onValueChange = { text -> onUpdate(ImportDecisionFieldUpdate.OriginalTransaction(TransactionId(text))) },
            label = { Text("原交易标识") },
            singleLine = true,
        )
    }
    if (face.legAmountsEditable) {
        // 两腿金额可空：留空 = 决策数据未补全（候选保持待确认，E13 门在提交时拒绝）。
        OutlinedTextField(
            value = form.assetLegAmountText,
            onValueChange = { text -> onUpdate(ImportDecisionFieldUpdate.AssetLegAmountText(text)) },
            label = { Text("资产腿金额（可空）") },
            singleLine = true,
        )
        OutlinedTextField(
            value = form.creditLegAmountText,
            onValueChange = { text -> onUpdate(ImportDecisionFieldUpdate.CreditLegAmountText(text)) },
            label = { Text("信用腿金额（可空）") },
            singleLine = true,
        )
    }
    if (face.requiresConfirmedAt) {
        // E13 门：mixed 候选的确认时间必填（用户确认动作时间语义；D 批提交时取值）。
        OutlinedTextField(
            value = form.confirmedAtText,
            onValueChange = { text -> onUpdate(ImportDecisionFieldUpdate.ConfirmedAtText(text)) },
            label = { Text("确认时间（必填）") },
            isError = form.confirmedAtText.isBlank(),
            supportingText = { if (form.confirmedAtText.isBlank()) Text("mixed 候选必须填写确认时间") },
            singleLine = true,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportDuplicateReviewSection(
    state: P503AppState.ImportCandidateDetail,
    onSubmitDuplicateReview: (ImportDuplicateReviewUiDecision) -> Unit,
) {
    // A-VIS (J1/J2/J4, R1): the candidate-detail face is a user-opened single-candidate inspection
    // surface — the frozen 执行前逐条列出 duty binds the 整组确认页 only — so each duplicate row's
    // comparison payload starts COLLAPSED here. The initial set comes from
    // [initialDetailExpandedRows] (empty = nothing expanded), deliberately independent of
    // [initialGroupComparisonExpansion]; expanding renders the persisted snapshot verbatim.
    var expandedReviewRows by remember(state.detail) { mutableStateOf(initialDetailExpandedRows()) }
    when (val duplicates = state.duplicates) {
        ImportDuplicateReviewsResult.NoDuplicates -> Text("无重复候选。", style = MaterialTheme.typography.bodyMedium)
        ImportDuplicateReviewsResult.Absent -> Text("该候选不存在或不在当前账本。", color = MaterialTheme.colorScheme.error)
        ImportDuplicateReviewsResult.Unavailable ->
            Text("无法读取重复比较信息（本地数据库不可用）。", color = MaterialTheme.colorScheme.error)
        is ImportDuplicateReviewsResult.Reviews -> {
            Text("重复比较", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            duplicates.reviews.forEachIndexed { reviewIndex, reviewRow ->
                val rowExpanded = reviewRow.duplicateCandidateId in expandedReviewRows
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text("类型：${reviewRow.kind}", style = MaterialTheme.typography.bodySmall)
                    Text("最新状态：${reviewRow.latestStatus.name}", style = MaterialTheme.typography.bodySmall)
                    Text(
                        importComparisonSnapshotText(reviewRow.comparisonSnapshot, rowExpanded),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    // J4: the disclosure control carries an explicit description so the full
                    // comparison stays reachable for assistive technology while collapsed.
                    TextButton(
                        onClick = {
                            expandedReviewRows =
                                if (rowExpanded) {
                                    expandedReviewRows - reviewRow.duplicateCandidateId
                                } else {
                                    expandedReviewRows + reviewRow.duplicateCandidateId
                                }
                        },
                        modifier =
                            Modifier.semantics {
                                contentDescription =
                                    importDuplicateReviewComparisonToggleDescription(
                                        expanded = rowExpanded,
                                        itemOrdinal = reviewIndex + 1,
                                    )
                            },
                    ) {
                        Text(importDuplicateReviewComparisonToggleText(rowExpanded))
                    }
                    // P704C-SPEC-04 (spec 4.5.4): the possibly-existing source facts projection —
                    // exact amounts, privacy-safe tokens, and the explicit no-target copy for a
                    // CLOSED_OR_FAILED_NO_FUNDS row.
                    Text(
                        importPossibleExistingSourceText(reviewRow.possibleExistingSource),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    reviewRow.reviewDecision?.let { decision ->
                        Text(
                            "已处置：$decision（理由 token：${reviewRow.reviewReasonToken.orEmpty()}）",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            val target = importDuplicateReviewTarget(state.duplicates)
            if (target != null) {
                if (state.reviewPending) {
                    Text("审核提交中……", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text("人工处置（三值）", style = MaterialTheme.typography.titleSmall)
                    // A-VIS (J5): a wrap layout keeps each button at its intrinsic size — on a
                    // narrow screen the row wraps instead of squeezing 略过相似 into vertical
                    // characters. Same three decisions and the same callbacks, no new dependency
                    // (Compose foundation 1.12.0 ships FlowRow).
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Button(onClick = { onSubmitDuplicateReview(ImportDuplicateReviewUiDecision.CONFIRMED_DUPLICATE) }) {
                            Text("确认重复")
                        }
                        OutlinedButton(onClick = { onSubmitDuplicateReview(ImportDuplicateReviewUiDecision.CONFIRMED_DISTINCT) }) {
                            Text("不是重复")
                        }
                        OutlinedButton(onClick = { onSubmitDuplicateReview(ImportDuplicateReviewUiDecision.DISMISSED_LOOKALIKE) }) {
                            Text("略过相似")
                        }
                    }
                }
            }
        }
    }
}
