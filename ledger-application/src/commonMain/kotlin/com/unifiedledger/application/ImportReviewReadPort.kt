package com.unifiedledger.application

import com.unifiedledger.domain.LedgerId
import kotlin.coroutines.cancellation.CancellationException

/**
 * D-372 batch 2c: the latest appended route revision of one candidate, projected onto every review
 * read. Null on the row when the candidate has no revision. The shape fields are read as persisted;
 * [kind] names the confirmable decision the confirmation gate requires of the caller.
 */
data class ImportRouteProjection(
    val sequence: Int,
    val kind: ImportRouteKind,
    val categoryId: String?,
    val fundingAccountId: String?,
    val fromAccountId: String?,
    val toAccountId: String?,
    val reviewFlags: String?,
    /**
     * D-372 batch 3 C1: the original transaction a stored `refund_receipt` route links. Persisted on
     * the append-only revision and read back on all five review projections so the confirmation
     * preview need not re-derive it. Null for every other route kind.
     */
    val originalTransactionId: String? = null,
    /**
     * D-372 batch 3 C1: the inherited exact expense category of a stored `refund_receipt` route.
     * The persisted `route.category_id` stays NULL (a refund inherits its category at
     * confirmation); this derived value is projected from the authorised original under the same
     * unique-category conditions `selectManualRefundableOriginal` uses. Null for every other kind
     * and for an ambiguous derivation, so a reader never guesses.
     */
    val inheritedCategoryId: String? = null,
)

/**
 * D-372 batch 3 C1: the derived business preview of one generic refund source's relation. This is
 * READ-ONLY: the route append gate and the confirmation re-derive the same facts inside their own
 * transactions, so a preview is never proof. The next UI slice renders it and offers exactly the
 * action it names; the route itself stays an append-only revision.
 *
 * - [Linked]: exactly one trusted original is structurally refundable and has enough remaining
 *   capacity. The only authorized action is a `refund_receipt` route naming that original.
 * - [Unlinked]: zero or multiple trusted originals. The only authorized action is the explicit
 *   `refund_fallback_income` route, whose preview copy states the fallback reason.
 * - [Blocked]: exactly one trusted original that cannot currently be linked (shape, currency,
 *   exact precision, capacity, or a failed relation read). No route is authorized: the row stays
 *   pending review instead of silently degrading to the fallback income.
 */
sealed interface ImportRefundRouting {
    data class Linked(
        val originalTransactionId: String,
        val categoryId: String,
    ) : ImportRefundRouting

    data class Unlinked(
        val reason: ImportRefundUnlinkedReason,
    ) : ImportRefundRouting

    data class Blocked(
        val reason: ImportRefundBlockedReason,
    ) : ImportRefundRouting
}

/** Why no unique trusted original could be linked (the fallback preview's reason). */
enum class ImportRefundUnlinkedReason {
    NO_TRUSTED_ORIGINAL,
    MULTIPLE_TRUSTED_ORIGINALS,
}

/** Why the unique trusted original cannot be linked now; no downgrade to fallback is allowed. */
enum class ImportRefundBlockedReason {
    ORIGINAL_NOT_STRUCTURALLY_REFUNDABLE,
    CURRENCY_MISMATCH,
    PRECISION_NOT_EXACT,
    CAPACITY_EXCEEDED,
    CAPACITY_UNAVAILABLE,
}

/**
 * One ledger-scoped import-review list row (spec section 4.5.2; all fields are read-only).
 */
data class ImportReviewRow(
    val candidateId: ImportCandidateId,
    /** Candidate-layer kind token (`ordinary_flow`, `transfer_flow`, ..., frozen vocabulary). */
    val candidateKind: String,
    /**
     * The subject source's opaque pick-session handle (R-Q09-1: random UUIDv7, no personal
     * identifier, D06-safe). Batch-duplicate disposition grouping is parameterized by this
     * handle (P704SPEC-12); it is never a content fingerprint.
     */
    val sourceInputRef: String,
    /** Source-fact summary; nullable columns mirror the `import_source_record` shape. */
    val amountMinor: Long?,
    val currencyCode: String?,
    val currencyPrecision: Int?,
    val occurredAt: String?,
    val directionToken: String?,
    val statusToken: String?,
    val fundingState: ImportFundingState,
    val completeness: ImportCompleteness,
    /** Expected-content-hash source for confirm/reject requests. */
    val contentHash: String,
    /** Latest candidate status token (`pending_confirmation`/`confirmed`/`rejected`/`incomplete`). */
    val candidateStatus: String,
    val requiresConfirmation: Boolean,
    val confidence: String,
    /**
     * Latest duplicate disposition for the candidate's subject source, or null when the
     * source has no duplicate candidate. Folded across multiple duplicate candidates with
     * the blocking verdict first (any latest `CONFIRMED_DUPLICATE`, else any `DEFERRED`,
     * else any reviewed retain/dismiss verdict).
     */
    val duplicateStatus: ImportDuplicateStatus?,
    /** v3 payment profile summary (null for v1/v2 candidates). */
    val paymentProfileVariant: String?,
    val paymentProfileAssetLegKindToken: String?,
    val paymentProfileCreditLegKindToken: String?,
    /**
     * P8-01a i3a (spec section 2.7; D-308 item 4): the candidate's subject evidence id — the anchor
     * of the 「用于核对既有分录」 entry (spec section 2.2 entry B). `null` when the subject source
     * has no evidence row (never a fabricated id).
     *
     * Both fields default because eight existing test fixtures construct this row with the
     * pre-i3a field set; the one production constructor (the ledger-data read adapter) always
     * passes both explicitly from the query's own columns.
     */
    val evidenceId: String? = null,
    /**
     * P8-01a i3a derived flag (spec section 2.7): an ACTIVE `evidence_link` exists for the
     * candidate's evidence, so the import candidate is already used for reconciling an existing
     * entry and must not produce a second formal transaction. Derived from `evidence_link` — no new
     * status row is persisted anywhere (D-308 item 4).
     */
    val usedForReconciliation: Boolean = false,
    /**
     * D-372 batch 2c: the latest appended route revision (max `sequence` for this
     * `(ledger, candidate)`, resolved through the revision primary key). Null keeps every
     * pre-2c call site and every unrouted candidate byte-identical.
     */
    val route: ImportRouteProjection? = null,
    /**
     * D-372 batch 2c: the candidate's own rule token (`import_candidate.rule`). It names
     * `self_entry_v1` for a self-entry candidate, which a legacy (pre-session) row needs to tell
     * apart from a bank or provider row. Null keeps older fixtures compiling.
     */
    val candidateRule: String? = null,
    /**
     * D-372 batch 2c: the format identifier of the session that owns this candidate's source row
     * (`import_session.format_id` through the session item's source), or null for a pre-session
     * legacy row. The route entry is offered only for the WeChat/Alipay formats; a known bank or
     * self-entry format never gets one.
     */
    val sessionFormatId: String? = null,
    /**
     * D-372 batch 2c: the session row's authoritative initial `selected` fact, or null when the
     * source has no session row (pre-session legacy). The UI seeds its selection from this fact,
     * then applies the authoritative duplicate status.
     */
    val sessionDefaultSelected: Boolean? = null,
    /**
     * D-372 batch 5 (v41): the user's EXPLICIT selection override on the session row, or null when
     * the user never touched the row (every pre-v41 row included). `null` is not `false`: the
     * default in [sessionDefaultSelected] and the user's decision are different facts, so a reopen
     * can tell them apart. The effective selection is the override when present, the default
     * otherwise (still subject to the duplicate authority).
     */
    val sessionSelectedOverride: Boolean? = null,
    /**
     * D-372 batch 5: the physical `record_ordinal` of the owning session row, or null for a
     * legacy/source-only row. The persisted selection is keyed on
     * `(ledger, input_ref, record_ordinal)`, so a write from the list or the detail uses this
     * authoritative ordinal instead of guessing it from the source.
     */
    val sessionRecordOrdinal: Int? = null,
    /**
     * D-372 batch 2c: the session row's review marker, exposed ONLY when the stored
     * `diagnostic_code` carries the `review:` prefix. A real diagnostic code never lands here,
     * so a diagnostic can never render as a review explanation.
     */
    val sessionReviewMarker: String? = null,
    /**
     * D-372 batch 3: the subject source's fixed funding-rule provenance. The refund fallback
     * entry and every refund read reuse [importSourceIsGenericRefundIncome] on this fact, never
     * the session marker alone (the marker can be missing while the source and receipt exist).
     */
    val fundingRuleId: String? = null,
    /**
     * D-376 batch 1: the source row's display-only readable texts. Null for every legacy (pre-v43)
     * row whose five columns are all NULL, and for any row captured before this carrier existed;
     * never part of the content hash, the duplicate comparison or any diagnostic.
     */
    val readableFields: ImportReadableFields? = null,
)

/** Single-candidate detail (spec section 4.5.4): every list-row field plus the history count. */
data class ImportCandidateDetailRow(
    val row: ImportReviewRow,
    val statusHistoryCount: Long,
    /**
     * D-372 batch 3 C1: the current business preview of a generic refund source, computed only for
     * a detail read (never on the wide list, where it would run the relation/capacity read per
     * row). Null for every non-refund candidate and for a non-refund detail.
     */
    val refundRouting: ImportRefundRouting? = null,
)

/**
 * Facts of a possibly-existing source matched by a duplicate candidate. Null for
 * `CLOSED_OR_FAILED_NO_FUNDS` rows (D-105: no directed target).
 */
data class ImportDuplicatePossibleExistingSourceFacts(
    val sourceId: ImportSourceId,
    val amountMinor: Long?,
    val currencyCode: String?,
    val currencyPrecision: Int?,
    val occurredAt: String?,
    val directionToken: String?,
    val statusToken: String?,
)

/** One duplicate candidate of a subject source, with its latest state and review (Appendix A). */
data class ImportDuplicateReviewRow(
    val duplicateCandidateId: ImportDuplicateCandidateId,
    val kind: String,
    /** Privacy-safe frozen comparison snapshot (P4-07 projection), read as persisted. */
    val comparisonFingerprint: String,
    val comparisonSnapshot: String,
    val latestStatus: ImportDuplicateStatus,
    /** Latest review disposition + reason token, or null before any review. */
    val reviewDecision: String?,
    val reviewReasonToken: String?,
    val reviewedAt: String?,
    val possibleExistingSource: ImportDuplicatePossibleExistingSourceFacts?,
)

/**
 * P7-05 enumeration performance batch: one duplicate-review row of the session-level batch
 * read. The per-row shape of [ImportDuplicateReviewRow] plus the SUBJECT candidate the row
 * folds back to — the per-candidate read implies the subject through its parameter, so the
 * batch read must carry it per row for the caller's client-side fold.
 */
data class ImportDuplicateReviewsForSessionRow(
    /** The import candidate whose subject source the duplicate belongs to (the fold key). */
    val subjectCandidateId: ImportCandidateId,
    val review: ImportDuplicateReviewRow,
)

/**
 * B6 group-card paging batch (D-280, spec `docs/specs/archive/2026-11-04-b6-group-card-paged-
 * enumeration-design.md`): one page of the session-level duplicate-review read plus the
 * cursor the next page resumes from. The page rows are the same
 * [ImportDuplicateReviewsForSessionRow] shape as the whole-session read, restricted to
 * `duplicate.candidate_id > afterCandidateId` in ascending keyset order (the same ORDER BY
 * the whole-session query carries), so concatenating the pages reproduces the whole-session
 * list byte-identically. [nextAfterCandidateId] is the largest `duplicate.candidate_id` on
 * the page (the keyset cursor); a shorter-than-requested page means the keyset is exhausted.
 */
data class ImportDuplicateReviewsForSessionPage(
    val rows: List<ImportDuplicateReviewsForSessionRow>,
    val nextAfterCandidateId: ImportDuplicateCandidateId,
)

/**
 * P7-04 B1/B4 windowed read (design `docs/specs/archive/2026-11-13-p7-04-b1-b4-windowed-read-design.md`
 * D-5/D-6, acceptance V-8): one MEMBER-major page of the session-level duplicate-review read. The
 * rows are the whole-session read's [ImportDuplicateReviewsForSessionRow] values in member-major
 * order: members ascend by candidate id and, within one member, the duplicate candidates ascend by
 * their own candidate id. That is the item order the 整组确认页 produced from the list slice it
 * used to read, so paging cannot reorder the group card.
 *
 * `pageSize` counts MEMBERS and a member's duplicate run is never split, so a page holding FEWER
 * members than requested is the last one and [nextAfterCandidateId] is `null` there. Otherwise
 * [nextAfterCandidateId] is the page's largest member candidate id: it is the MEMBER keyset
 * cursor, not a duplicate cursor. A page with no row at all is the same exhausted state — an empty
 * session, an unknown session handle, or a cursor past the last member: this read has no absent
 * verdict, and the group total stays a count read (`CountImportDuplicateCandidatesForSession`),
 * never this page's member count.
 */
data class ImportDuplicateReviewsForSessionMemberPage(
    val rows: List<ImportDuplicateReviewsForSessionRow>,
    val nextAfterCandidateId: ImportCandidateId?,
)

/**
 * A-PERF (D-293): one page of the ledger-scoped review list plus the cursor for the next page.
 *
 * [nextAfterCandidateId] is the LAST candidate id of this page (`null` when this page exhausted the
 * list). It is a keyset cursor, not an offset: the whole-list read already walks candidates by
 * `candidate_id > after`, so a page cut with the same key reproduces the same order and cannot skip
 * or duplicate a candidate while writes land between pages.
 */
data class ImportReviewRowsPage(
    val rows: List<ImportReviewRow>,
    val nextAfterCandidateId: String?,
    val totalCount: Int? = null,
)

/**
 * Import review read port. The port expresses lookups by candidateId; the duplicate-review
 * granularity is the subject source, and implementations resolve candidate -> source via
 * `import_candidate.source_id` (UNIQUE `(ledger_id, source_id)`, Appendix A join note).
 * Unimplemented methods fail loudly so callers can distinguish a missing read from an empty result.
 */
interface ImportReviewReadPort {
    /**
     * A-PERF (D-293): reads ONE page of the review list. `pageSize` counts CANDIDATES, not rows —
     * one candidate contributes its base row plus one row per duplicate, so the returned [rows]
     * may exceed `pageSize` while never splitting a candidate's run.
     *
     * The default throws: a read port that cannot page must fail loud rather than silently fall
     * back to the whole-ledger read this change exists to avoid.
     */
    fun loadImportReviewPage(
        ledgerId: LedgerId,
        pageSize: Long,
        afterCandidateId: String?,
    ): ImportReviewRowsPage =
        throw UnsupportedOperationException(
            "loadImportReviewPage is not implemented by this read port; the paged list must fail " +
                "loud rather than fall back to a whole-ledger read (D-293)",
        )

    /**
     * A3: the exact total candidate count of the ledger-wide review list under the same filter.
     * The default null keeps pre-batch fakes source-compatible (the screen then falls back to the
     * loaded row count); the SQL adapter answers with one COUNT(*) query.
     */
    fun countImportReviewRows(
        ledgerId: LedgerId,
        onlyExpenseAndIncome: Boolean = false,
    ): Int? = null

    /** A3: the exact session-window candidate count under the same filter. */
    fun countImportReviewRowsForSession(
        ledgerId: LedgerId,
        sessionInputRef: String,
        onlyExpenseAndIncome: Boolean = false,
    ): Int? = null

    /**
     * P7-04 B1/B4 windowed read (design D-5): one page of the review rows whose subject source
     * belongs to the pick session [sessionInputRef] — the group card's member source, read without
     * the list state having loaded the whole ledger first.
     *
     * The keyset contract: `pageSize` counts CANDIDATES, a page never splits a candidate's run,
     * pages concatenate in ascending `candidate_id` order, and
     * [ImportReviewRowsPage.nextAfterCandidateId] is null EXACTLY when the page admitted fewer
     * candidates than `pageSize` — that page is the keyset's end. The exact boundary is owed here
     * because the group round ends on a null cursor only (a "short" page is no signal: a page's
     * projection rows can outnumber `pageSize` once candidates carry duplicates), which is
     * `P704B4-T-CURSOR-01`; [loadImportReviewPage] uses the same folded-candidate-count boundary. A
     * session with no candidate — including a handle that names no source on this ledger — is a
     * LEGAL EMPTY page (no rows, null cursor), never a failure: this read has no absent verdict, and
     * the group total is a count read, never this page's row count.
     *
     * The default throws: a missing session paged read must surface as a typed read failure, never
     * as an empty page (an empty page means "no members" and would silently shrink the group).
     */
    fun loadImportReviewRowsForSessionPage(
        ledgerId: LedgerId,
        sessionInputRef: String,
        pageSize: Long,
        afterCandidateId: String?,
    ): ImportReviewRowsPage =
        throw UnsupportedOperationException(
            "loadImportReviewRowsForSessionPage is not implemented by this read port; the missing " +
                "session paged read must surface as a typed read failure, never as an empty page (D-5)",
        )

    /**
     * D-376 batch 3A: the SAME session page read with the HIG OnlyExpenseAndIncome projection.
     *
     * When [onlyExpenseAndIncome] is true the page admits ONLY `ordinary_flow`, `credit_expense`
     * and `transfer_flow_missing_leg` candidates — ordinary expense/income, red packets, credit
     * expenses, missing-leg ordinary repairs and settled refunds (a settled refund keeps its
     * ordinary_flow kind) — and excludes `transfer_flow`, `credit_repayment` and `mixed_payment`.
     * The filter is applied INSIDE the candidate-boundary subquery, BEFORE `LIMIT`, so a page can
     * never be short merely because excluded kinds interleaved with included ones (the host's
     * length-based exhaustion check would otherwise stop early, ACC-COUNT-01).
     *
     * The default forwards to [loadImportReviewRowsForSessionPage] when false and fails loud when
     * true: an implementation that cannot filter must never silently return an unfiltered page
     * whose rows the UI then claims were excluded. Existing fakes keep compiling unchanged.
     */
    fun loadImportReviewRowsForSessionPageByFilter(
        ledgerId: LedgerId,
        sessionInputRef: String,
        pageSize: Long,
        afterCandidateId: String?,
        onlyExpenseAndIncome: Boolean,
    ): ImportReviewRowsPage =
        if (onlyExpenseAndIncome) {
            throw UnsupportedOperationException(
                "loadImportReviewRowsForSessionPageByFilter is not implemented by this read port; " +
                    "the OnlyExpenseAndIncome page must fail loud rather than return an unfiltered page (D-376 batch 3A)",
            )
        } else {
            loadImportReviewRowsForSessionPage(ledgerId, sessionInputRef, pageSize, afterCandidateId)
        }

    /**
     * P7-04 B1/B4 windowed read, D-8 second slice (design spec §14; D-321): the review rows of an
     * EXPLICIT candidate-id set, read in ONE ledger-scoped query. The semantic-equivalence basis
     * (why this replaces the whole-list read at the batch dispatch pre-phase and the Unknown-item
     * check): the pre-phase consumers look rows up ONLY by candidate id
     * (`admitImportBatchItem` at `P503ImportBatchPresentation.kt:344` and `importUnknownCheckContext`
     * at `:410`, both `rows.rows.firstOrNull { it.candidateId == item.candidateId }`), so a read
     * bounded to the requested ids returns exactly the rows those lookups can consume; the read has
     * no status and no session predicate, so row presence <=> the candidate exists — identical to
     * the whole-table read's answer for any of these ids. The returned list is folded with the SAME
     * blocking-first fold as every other list read, in the query's candidate-major order.
     *
     * An empty id set is a legal empty result (no SQL executed — the adapter's guard keeps the
     * SQLite `IN` expansion from ever receiving an empty collection).
     *
     * The default throws: a missing bounded read must surface as a typed read failure, never as a
     * definitive "no such candidate" verdict for every item (G6, the
     * [loadImportReviewRowsForSessionPage] precedent).
     */
    fun loadImportReviewRowsForCandidateIds(
        ledgerId: LedgerId,
        candidateIds: Collection<String>,
    ): List<ImportReviewRow> =
        throw UnsupportedOperationException(
            "loadImportReviewRowsForCandidateIds is not implemented by this read port; the missing " +
                "candidate-id-set read must surface as a typed read failure, never as an empty list " +
                "(D-8 second slice, G6)",
        )

    fun loadImportReviewRows(ledgerId: LedgerId): List<ImportReviewRow> =
        throw UnsupportedOperationException(
            "loadImportReviewRows is not implemented by this read port; a missing import-review " +
                "list read must surface as a typed read failure, never as an empty list (D-146, G6)",
        )

    fun loadImportCandidateDetail(
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
    ): ImportCandidateDetailRow? =
        throw UnsupportedOperationException(
            "loadImportCandidateDetail is not implemented by this read port; a missing candidate " +
                "detail read must surface as a typed read failure, never as a definitive " +
                "no-such-candidate verdict (D-146, G6)",
        )

    /**
     * The duplicate-review rows of the candidate's subject source, or null when the
     * candidate id has no row on the ledger (an explicit absent verdict, distinct from a
     * genuine empty comparison set). Implementations resolve candidate -> source via
     * `import_candidate.source_id` (UNIQUE `(ledger_id, source_id)`).
     */
    fun loadImportDuplicateReviews(
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
    ): List<ImportDuplicateReviewRow>? =
        throw UnsupportedOperationException(
            "loadImportDuplicateReviews is not implemented by this read port; a missing duplicate " +
                "review read must surface as a typed read failure, never as an empty comparison " +
                "(D-146, G6)",
        )

    /**
     * The duplicate-review rows of EVERY candidate whose subject source belongs to one pick
     * session ([sessionInputRef] = the session handle, R-Q09-1), read in one batch. The
     * session-level counterpart of [loadImportDuplicateReviews]: `null` means the session has
     * no candidate row on this ledger (the session-granularity form of the explicit absent
     * verdict), a genuinely empty list means no subject source of the session has any
     * duplicate candidate — a present-session read whose rows simply contain no duplicate.
     *
     * Each row carries its subject candidate ([ImportDuplicateReviewsForSessionRow.
     * subjectCandidateId]) so the caller can fold the batch per subject candidate; a session
     * with no candidate at all is behaviorally equivalent to every candidate yielding an
     * empty comparison set.
     */
    fun loadImportDuplicateReviewsForSession(
        ledgerId: LedgerId,
        sessionInputRef: String,
    ): List<ImportDuplicateReviewsForSessionRow>? =
        throw UnsupportedOperationException(
            "loadImportDuplicateReviewsForSession is not implemented by this read port; a missing " +
                "session duplicate-review read must surface as a typed read failure, never as an " +
                "empty comparison set (D-146, G6)",
        )

    /**
     * B6 group-card paging batch (D-280): one keyset page of [loadImportDuplicateReviewsForSession].
     * [afterCandidateId] is the previous page's [ImportDuplicateReviewsForSessionPage.
     * nextAfterCandidateId] (the FIRST page passes [ImportDuplicateCandidateId]("") — the
     * empty string is the frozen sentinel: real duplicate ids are non-empty UUIDv7 text, and
     * the implementation fails loud on any empty id row, so the keyset can never skip rows).
     * Returns null when the session has no candidate row on this ledger (the same explicit
     * absent verdict as the whole-session read); a present session whose page predicate
     * matches nothing returns an empty page (exhausted keyset), never null. The page size is
     * fixed by the implementation (spec §3.1: 200); the count companion
     * [countImportDuplicateCandidatesForSession] feeds the group card's 共 N 条 header with
     * the WHOLE-group total, never the landed-page count.
     */
    fun loadImportDuplicateReviewsForSessionPage(
        ledgerId: LedgerId,
        sessionInputRef: String,
        afterCandidateId: ImportDuplicateCandidateId,
    ): ImportDuplicateReviewsForSessionPage? =
        throw UnsupportedOperationException(
            "loadImportDuplicateReviewsForSessionPage is not implemented by this read port; a " +
                "missing paged session duplicate-review read must surface as a typed read " +
                "failure, never as a silently partial group (D-280)",
        )

    /**
     * P7-04 B1/B4 windowed read (design D-5/D-6): one MEMBER-major page of
     * [loadImportDuplicateReviewsForSession] — the group card's member source, read without the
     * list state having loaded the whole ledger first.
     *
     * The keyset is a MEMBER keyset: [afterCandidateId] is the previous page's
     * [ImportDuplicateReviewsForSessionMemberPage.nextAfterCandidateId] value and the FIRST page
     * passes `null`. A page admits at most `pageSize` members and carries every duplicate of each
     * admitted member, so driving the chain with that cursor reproduces the whole-session read row
     * for row once the caller orders it member-major; a null cursor means the keyset is exhausted.
     * A session with no member — an empty session or a handle that names no source on this ledger —
     * is a LEGAL EMPTY page, never a failure: this read has no absent verdict.
     *
     * The default throws: a missing member page read must surface as a typed read failure, never as
     * an empty page (an empty page means "no members" and would silently shrink the group).
     */
    fun loadImportDuplicateReviewsForSessionMemberPage(
        ledgerId: LedgerId,
        sessionInputRef: String,
        pageSize: Long,
        afterCandidateId: String?,
    ): ImportDuplicateReviewsForSessionMemberPage =
        throw UnsupportedOperationException(
            "loadImportDuplicateReviewsForSessionMemberPage is not implemented by this read port; " +
                "the missing member paged read must surface as a typed read failure, never as an " +
                "empty page (D-5/D-6)",
        )

    /**
     * B6 group-card paging batch (D-280): the WHOLE-GROUP member count of one pick session —
     * the rows the 整组确认页 enumerates (the P704SPEC-12 member predicate: the session's
     * EXACT_BUSINESS_TUPLE duplicates whose LATEST status is DEFERRED), NOT the session's raw
     * duplicate-candidate total (a duplicate disposed through the detail path is CONFIRMED
     * and must drop out of both the card and the header, or 共 N 条 overcounts and the
     * confirm set disagrees with the header). The header's 共 N 条 and the eventual per-item
     * confirm loop both bind to this total, so it must equal the concatenated page rows that
     * survive the pure function's member filter (JVM pin: count == the final landed
     * items.size).
     */
    fun countImportDuplicateCandidatesForSession(
        ledgerId: LedgerId,
        sessionInputRef: String,
    ): Long =
        throw UnsupportedOperationException(
            "countImportDuplicateCandidatesForSession is not implemented by this read port; a " +
                "missing group total must surface as a typed read failure, never as a zero " +
                "header (D-280)",
        )

    /**
     * B6 group-card paging batch (D-280): the implementation's fixed keyset page size (spec
     * §3.1: 200), so the HOST's exhaustion check (`pageRows.size < pageSize`) reads the SAME
     * value the pages are cut with instead of mirroring a constant (D-280 review R2-7 — a
     * smaller injected page size would otherwise break the host loop after page one).
     */
    fun importDuplicateGroupPageSize(): Long =
        throw UnsupportedOperationException(
            "importDuplicateGroupPageSize is not implemented by this read port; the host loop " +
                "needs the real page bound to detect keyset exhaustion (D-280)",
        )
}

/** Frozen result family of the review-row list query (P7-03 typed-read-failure precedent). */
sealed interface ImportReviewRowsResult {
    data class Rows(
        val rows: List<ImportReviewRow>,
    ) : ImportReviewRowsResult

    data object Unavailable : ImportReviewRowsResult
}

/** Frozen result family of the candidate-detail query. */
sealed interface ImportCandidateDetailResult {
    data class Found(
        val detail: ImportCandidateDetailRow,
    ) : ImportCandidateDetailResult

    /** The candidate id genuinely has no row on this ledger. */
    data object Absent : ImportCandidateDetailResult

    data object Unavailable : ImportCandidateDetailResult
}

/** Frozen result family of the duplicate-review query. */
sealed interface ImportDuplicateReviewsResult {
    data class Reviews(
        val reviews: List<ImportDuplicateReviewRow>,
    ) : ImportDuplicateReviewsResult

    /** The candidate id genuinely has no row on this ledger (so no duplicate reviews either). */
    data object Absent : ImportDuplicateReviewsResult

    /** A present candidate whose source genuinely has no duplicate candidate. */
    data object NoDuplicates : ImportDuplicateReviewsResult

    data object Unavailable : ImportDuplicateReviewsResult
}

/**
 * Frozen result family of the session-level duplicate-review query (the batch counterpart of
 * [ImportDuplicateReviewsResult]; the P7-05 enumeration performance batch). `Reviews` carries
 * the whole pick session's duplicate-review rows, each with its subject candidate; `Absent`
 * means the session has no candidate row on the ledger; `NoDuplicates` means a present
 * session whose subjects genuinely have no duplicate candidate. `Unavailable` is the typed
 * read failure (G6: never an empty verdict).
 */
sealed interface ImportDuplicateReviewsForSessionResult {
    data class Reviews(
        val reviews: List<ImportDuplicateReviewsForSessionRow>,
    ) : ImportDuplicateReviewsForSessionResult

    /** The session handle matches no candidate's subject source on this ledger. */
    data object Absent : ImportDuplicateReviewsForSessionResult

    /** A present session whose subject sources genuinely have no duplicate candidate. */
    data object NoDuplicates : ImportDuplicateReviewsForSessionResult

    data object Unavailable : ImportDuplicateReviewsForSessionResult
}

/**
 * P7-04.B application use cases over [ImportReviewReadPort] (fail-loud default). Read-port
 * exceptions map to [ImportReviewRowsResult.Unavailable] /
 * [ImportCandidateDetailResult.Unavailable] / [ImportDuplicateReviewsResult.Unavailable] —
 * never to empty lists, so an unimplemented or failing read can never clear an already
 * rendered review list (P7-03 F1 discipline).
 */
class QueryImportReviewRows(
    private val readPort: ImportReviewReadPort,
) {
    fun query(ledgerId: LedgerId): ImportReviewRowsResult =
        try {
            ImportReviewRowsResult.Rows(readPort.loadImportReviewRows(ledgerId))
        } catch (failure: Exception) {
            ImportReviewRowsResult.Unavailable
        }

    /**
     * A-PERF (D-293): one page of the review list. Same fail-loud mapping as [query] — a failing or
     * unimplemented paged read is [ImportReviewRowsResult.Unavailable], never an empty page (an empty
     * page means "exhausted" and would silently truncate the list). [includeTotalCount] false skips
     * the fallback total-count query for paging loops that consume only rows and cursor.
     */
    fun queryPage(
        ledgerId: LedgerId,
        pageSize: Long,
        afterCandidateId: String?,
        includeTotalCount: Boolean = true,
    ): ImportReviewRowsPageResult =
        try {
            val page = readPort.loadImportReviewPage(ledgerId, pageSize, afterCandidateId)
            val totalCount =
                page.totalCount
                    ?: if (includeTotalCount) {
                        runCatching { readPort.countImportReviewRows(ledgerId, onlyExpenseAndIncome = false) }.getOrNull()
                    } else {
                        null
                    }
            ImportReviewRowsPageResult.Page(page.rows, page.nextAfterCandidateId, totalCount)
        } catch (failure: Exception) {
            ImportReviewRowsPageResult.Unavailable
        }

    /**
     * P7-04 B1/B4 windowed read (design D-5): one SESSION-scoped page of the review list, the
     * group-card counterpart of [queryPage]. Same keyset driver contract (first page passes
     * `afterCandidateId = null`, the next passes the previous [ImportReviewRowsPageResult.Page.
     * nextAfterCandidateId]) and the same fail-loud mapping: a throwing or unimplemented paged read
     * is [ImportReviewRowsPageResult.Unavailable], never an empty page — an empty page means
     * "exhausted" here, which would silently truncate the group.
     */
    fun querySessionPage(
        ledgerId: LedgerId,
        sessionInputRef: String,
        pageSize: Long,
        afterCandidateId: String?,
        /**
         * D-376 batch 3A: the HIG OnlyExpenseAndIncome projection. False (the default) is the
         * unfiltered page every pre-batch caller already reads; true admits only the three
         * ordinary expense/income candidate kinds inside the candidate-boundary subquery (before
         * LIMIT), so paging cannot stop short (ACC-COUNT-01).
         */
        onlyExpenseAndIncome: Boolean = false,
        /**
         * The pending-list paging loop consumes rows and cursor only; false skips the unused
         * total-count query on every page. True preserves the existing counted-page behavior.
         */
        includeTotalCount: Boolean = true,
    ): ImportReviewRowsPageResult =
        try {
            val page =
                readPort.loadImportReviewRowsForSessionPageByFilter(
                    ledgerId,
                    sessionInputRef,
                    pageSize,
                    afterCandidateId,
                    onlyExpenseAndIncome,
                )
            val totalCount =
                page.totalCount
                    ?: if (includeTotalCount) {
                        runCatching {
                            readPort.countImportReviewRowsForSession(ledgerId, sessionInputRef, onlyExpenseAndIncome)
                        }.getOrNull()
                    } else {
                        null
                    }
            ImportReviewRowsPageResult.Page(page.rows, page.nextAfterCandidateId, totalCount)
        } catch (failure: Exception) {
            ImportReviewRowsPageResult.Unavailable
        }

    /**
     * P7-04 B1/B4 windowed read, D-8 second slice (design spec §14; D-321): the review rows of an
     * EXPLICIT candidate-id set — the bounded replacement of the batch dispatch pre-phase's and the
     * Unknown-item check's whole-list read. The equivalence argument is on the port method's KDoc
     * (the consumers look rows up only by candidate id; no status/session predicate, so presence ==
     * existence). Same fail-loud mapping as [query]: a throwing or unimplemented read is
     * [ImportReviewRowsResult.Unavailable] — the reducer keeps the previous rows and cursor on that
     * verdict and the pre-phase turns it into typed per-item skips, never a silently emptied list.
     */
    fun queryRowsForCandidates(
        ledgerId: LedgerId,
        candidateIds: Collection<String>,
    ): ImportReviewRowsResult =
        try {
            ImportReviewRowsResult.Rows(readPort.loadImportReviewRowsForCandidateIds(ledgerId, candidateIds))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            ImportReviewRowsResult.Unavailable
        }
}

/** Typed outcome of [QueryImportReviewRows.queryPage] (P7-03 typed-read-failure precedent). */
sealed interface ImportReviewRowsPageResult {
    data class Page(
        val rows: List<ImportReviewRow>,
        val nextAfterCandidateId: String?,
        val totalCount: Int? = null,
    ) : ImportReviewRowsPageResult

    data object Unavailable : ImportReviewRowsPageResult
}

class QueryImportCandidateDetail(
    private val readPort: ImportReviewReadPort,
) {
    fun query(
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
    ): ImportCandidateDetailResult =
        try {
            readPort
                .loadImportCandidateDetail(ledgerId, candidateId)
                ?.let(ImportCandidateDetailResult::Found)
                ?: ImportCandidateDetailResult.Absent
        } catch (failure: Exception) {
            ImportCandidateDetailResult.Unavailable
        }
}

class QueryImportDuplicateReviews(
    private val readPort: ImportReviewReadPort,
) {
    /**
     * The duplicate-review comparison set of the candidate's subject source. The candidate
     * itself must exist on the ledger: an absent candidate is [ImportDuplicateReviewsResult.Absent],
     * a present candidate without duplicates is [ImportDuplicateReviewsResult.NoDuplicates]
     * (both explicit verdicts, distinct from a read failure).
     */
    fun query(
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
    ): ImportDuplicateReviewsResult =
        try {
            when (val reviews = readPort.loadImportDuplicateReviews(ledgerId, candidateId)) {
                null -> ImportDuplicateReviewsResult.Absent
                emptyList<ImportDuplicateReviewRow>() -> ImportDuplicateReviewsResult.NoDuplicates
                else -> ImportDuplicateReviewsResult.Reviews(reviews)
            }
        } catch (failure: Exception) {
            ImportDuplicateReviewsResult.Unavailable
        }
}

/**
 * P7-05 enumeration performance batch: the session-level duplicate-review query use case,
 * the batch counterpart of [QueryImportDuplicateReviews]. One read replaces the per-candidate
 * read loop behind the 整组确认页 enumeration; read-port exceptions map to
 * [ImportDuplicateReviewsForSessionResult.Unavailable] — never to an empty list (the same
 * F1/G6 discipline, so a failing batch read can never present a silently partial group).
 */
class QueryImportDuplicateReviewsForSession(
    private val readPort: ImportReviewReadPort,
) {
    /**
     * The whole pick session's duplicate-review rows ([sessionInputRef] = the session handle).
     * An absent session is [ImportDuplicateReviewsForSessionResult.Absent], a present session
     * whose subjects have no duplicate candidate is
     * [ImportDuplicateReviewsForSessionResult.NoDuplicates] (both explicit verdicts, distinct
     * from a read failure).
     */
    fun query(
        ledgerId: LedgerId,
        sessionInputRef: String,
    ): ImportDuplicateReviewsForSessionResult =
        try {
            when (val reviews = readPort.loadImportDuplicateReviewsForSession(ledgerId, sessionInputRef)) {
                null -> ImportDuplicateReviewsForSessionResult.Absent
                emptyList<ImportDuplicateReviewsForSessionRow>() -> ImportDuplicateReviewsForSessionResult.NoDuplicates
                else -> ImportDuplicateReviewsForSessionResult.Reviews(reviews)
            }
        } catch (failure: Exception) {
            ImportDuplicateReviewsForSessionResult.Unavailable
        }
}

/**
 * Frozen result family of the paged session-level duplicate-review query (D-280). `Page`
 * carries the keyset page rows AND the resume cursor in one read (the caller never re-reads
 * a page to learn its cursor); `Absent` keeps the whole-session read's explicit absent
 * verdict; `Unavailable` is the typed read failure (G6 — never an empty page).
 */
sealed interface ImportDuplicateReviewsForSessionPageResult {
    data class Page(
        val page: ImportDuplicateReviewsForSessionPage,
    ) : ImportDuplicateReviewsForSessionPageResult

    /** The session handle matches no candidate's subject source on this ledger. */
    data object Absent : ImportDuplicateReviewsForSessionPageResult

    data object Unavailable : ImportDuplicateReviewsForSessionPageResult
}

/**
 * B6 group-card paging batch (D-280): the paged session-level duplicate-review query use
 * case. One read returns one keyset page of the whole-session batch — the rows plus the
 * resume cursor in the same result, so driving the pages costs exactly one query per page.
 * The caller drives the pages inside ONE lease so the whole paging round shares the
 * snapshot-consistency window of the unpaginated read (spec §2.5). Read-port exceptions map
 * to [ImportDuplicateReviewsForSessionPageResult.Unavailable] — never to an empty page, so
 * a failing page read can never present a silently partial group (G6, the same discipline
 * as [QueryImportDuplicateReviewsForSession]).
 */
class QueryImportDuplicateReviewsForSessionPage(
    private val readPort: ImportReviewReadPort,
) {
    /**
     * The next keyset page of the session's duplicate-review rows ([afterCandidateId] =
     * the previous page's [ImportDuplicateReviewsForSessionPage.nextAfterCandidateId]; the
     * FIRST page passes the smallest possible [ImportDuplicateCandidateId] value). An absent
     * session is [ImportDuplicateReviewsForSessionPageResult.Absent]; a page whose predicate
     * matches nothing is a `Page` with empty rows (the caller's exhaustion signal), never a
     * typed failure.
     */
    fun query(
        ledgerId: LedgerId,
        sessionInputRef: String,
        afterCandidateId: ImportDuplicateCandidateId,
    ): ImportDuplicateReviewsForSessionPageResult =
        try {
            val page = readPort.loadImportDuplicateReviewsForSessionPage(ledgerId, sessionInputRef, afterCandidateId)
            if (page == null) {
                ImportDuplicateReviewsForSessionPageResult.Absent
            } else {
                ImportDuplicateReviewsForSessionPageResult.Page(page)
            }
        } catch (failure: Exception) {
            ImportDuplicateReviewsForSessionPageResult.Unavailable
        }

    /** The implementation's fixed keyset page bound, for the host's exhaustion check (R2-7). */
    fun pageSize(): Long? =
        try {
            readPort.importDuplicateGroupPageSize()
        } catch (failure: UnsupportedOperationException) {
            null
        }
}

/**
 * Frozen result family of the MEMBER-major paged session duplicate-review query (D-5/D-6). It is
 * [ImportDuplicateReviewsForSessionPageResult]'s shape minus `Absent`: this read has no absent
 * verdict (an empty session is a legal empty page), so an `Absent` variant could never be produced.
 * `Page` carries the page and its resume cursor in one read; `Unavailable` is the typed read failure
 * (G6 — never an empty page).
 */
sealed interface ImportDuplicateReviewsForSessionMemberPageResult {
    data class Page(
        val page: ImportDuplicateReviewsForSessionMemberPage,
    ) : ImportDuplicateReviewsForSessionMemberPageResult

    data object Unavailable : ImportDuplicateReviewsForSessionMemberPageResult
}

/**
 * P7-04 B1/B4 windowed read (design D-5/D-6): the member-major paged session duplicate-review query
 * use case, the group card's counterpart of [QueryImportDuplicateReviewsForSessionPage]. One read
 * returns one page of members (each with its whole duplicate run) plus the resume cursor. Read-port
 * exceptions map to [ImportDuplicateReviewsForSessionMemberPageResult.Unavailable] — never to an
 * empty page, so a failing page read can never present a silently partial group (G6, the same
 * discipline as [QueryImportDuplicateReviewsForSession]).
 */
class QueryImportDuplicateReviewsForSessionMemberPage(
    private val readPort: ImportReviewReadPort,
) {
    /**
     * The next member page of the session's duplicate-review rows ([afterCandidateId] = the previous
     * page's [ImportDuplicateReviewsForSessionMemberPage.nextAfterCandidateId] value; the FIRST page
     * passes `null`). An empty session, an unknown session handle and an exhausted keyset are all a
     * `Page` with empty rows — this read has no absent verdict.
     */
    fun query(
        ledgerId: LedgerId,
        sessionInputRef: String,
        pageSize: Long,
        afterCandidateId: String?,
    ): ImportDuplicateReviewsForSessionMemberPageResult =
        try {
            ImportDuplicateReviewsForSessionMemberPageResult.Page(
                readPort.loadImportDuplicateReviewsForSessionMemberPage(
                    ledgerId,
                    sessionInputRef,
                    pageSize,
                    afterCandidateId,
                ),
            )
        } catch (failure: Exception) {
            ImportDuplicateReviewsForSessionMemberPageResult.Unavailable
        }
}

/**
 * B6 group-card paging batch (D-280): the whole-group duplicate-candidate count of one pick
 * session. The 整组确认页 header's 共 N 条 binds to this total (never the landed-page
 * count), and the confirm loop's completion gate compares the landed rows against it.
 * Read-port exceptions map to null (the caller surfaces the typed read failure) — a failing
 * count must never read as a zero-item group.
 */
class CountImportDuplicateCandidatesForSession(
    private val readPort: ImportReviewReadPort,
) {
    fun query(
        ledgerId: LedgerId,
        sessionInputRef: String,
    ): Long? =
        try {
            readPort.countImportDuplicateCandidatesForSession(ledgerId, sessionInputRef)
        } catch (failure: Exception) {
            null
        }
}
