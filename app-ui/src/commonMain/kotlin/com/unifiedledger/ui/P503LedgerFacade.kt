package com.unifiedledger.ui

import com.unifiedledger.application.AnnotationRequestIdSource
import com.unifiedledger.application.BudgetAuthorityReader
import com.unifiedledger.application.CatalogConsumerSession
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.CountImportDuplicateCandidatesForSession
import com.unifiedledger.application.CounterpartyCommands
import com.unifiedledger.application.EntryPreferenceStore
import com.unifiedledger.application.ExecuteCatalogCommand
import com.unifiedledger.application.ExecuteCorrectTransactionVersion
import com.unifiedledger.application.ExecuteImportSessionUndo
import com.unifiedledger.application.ExecuteManualEntrySubmission
import com.unifiedledger.application.ExecuteManualExpenseSubmission
import com.unifiedledger.application.ExecuteManualIncomeSubmission
import com.unifiedledger.application.ExecuteRestoreTransaction
import com.unifiedledger.application.ExecuteTagMerchantCommand
import com.unifiedledger.application.ExecuteVoidTransaction
import com.unifiedledger.application.ImportAccountLinkReadPort
import com.unifiedledger.application.ImportAccountLinkWritePort
import com.unifiedledger.application.ImportDecisionDraftPort
import com.unifiedledger.application.ImportFallbackCategoryPort
import com.unifiedledger.application.ImportFileIntakePort
import com.unifiedledger.application.ImportIntakeSessionIdentity
import com.unifiedledger.application.ImportLatestMonthReadPort
import com.unifiedledger.application.ImportMappingPort
import com.unifiedledger.application.ImportMerchantMemoryPort
import com.unifiedledger.application.ImportPlatformKind
import com.unifiedledger.application.ImportRouteReplacementIdSource
import com.unifiedledger.application.ImportRouteReplacementPreviewReadPort
import com.unifiedledger.application.ImportSessionManagementPort
import com.unifiedledger.application.ImportSessionPrefillReadPort
import com.unifiedledger.application.ImportSessionSelectionPort
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.LendingPositionReadPort
import com.unifiedledger.application.ManualExpenseOptionsProvider
import com.unifiedledger.application.ManualExpenseRequestIdSource
import com.unifiedledger.application.ManualIncomeOptions
import com.unifiedledger.application.ManualIncomeOptionsProvider
import com.unifiedledger.application.ManualIncomeRequestIdSource
import com.unifiedledger.application.ManualLendingOptions
import com.unifiedledger.application.ManualLendingOptionsProvider
import com.unifiedledger.application.ManualLendingRequestIdSource
import com.unifiedledger.application.ManualRefundCandidatesReadPort
import com.unifiedledger.application.ManualTransferOptions
import com.unifiedledger.application.ManualTransferOptionsProvider
import com.unifiedledger.application.ManualTransferRequestIdSource
import com.unifiedledger.application.P806AccountPostingsQuery
import com.unifiedledger.application.P806CalendarQuery
import com.unifiedledger.application.P806CashflowForecastQuery
import com.unifiedledger.application.P806DrilldownQuery
import com.unifiedledger.application.P806ReportQuery
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.ParseManualExpenseOccurredAt
import com.unifiedledger.application.PreviewImportSessionUndo
import com.unifiedledger.application.QueryBudgetMonth
import com.unifiedledger.application.QueryImportCandidateDetail
import com.unifiedledger.application.QueryImportDuplicateReviews
import com.unifiedledger.application.QueryImportDuplicateReviewsForSession
import com.unifiedledger.application.QueryImportDuplicateReviewsForSessionMemberPage
import com.unifiedledger.application.QueryImportDuplicateReviewsForSessionPage
import com.unifiedledger.application.QueryImportReviewRows
import com.unifiedledger.application.QueryLedgerCurrentState
import com.unifiedledger.application.QueryLedgerEntryRows
import com.unifiedledger.application.QueryLedgerFlowPage
import com.unifiedledger.application.QueryMerchantMonthlyAccumulation
import com.unifiedledger.application.QueryMonthlyActivity
import com.unifiedledger.application.QueryRecycleBin
import com.unifiedledger.application.QueryTagMerchantFilterPage
import com.unifiedledger.application.QueryTransactionDetail
import com.unifiedledger.application.QueryTransactionVersionHistory
import com.unifiedledger.application.QueryWidgetMonthlySnapshot
import com.unifiedledger.application.QueryYearActiveDays
import com.unifiedledger.application.QuickEntryOneTapCoordinator
import com.unifiedledger.application.QuickEntryTemplatePort
import com.unifiedledger.application.RecurringBillOperations
import com.unifiedledger.application.ReplaceConfirmedImportRoute
import com.unifiedledger.application.ReplaceImportCandidateRoute
import com.unifiedledger.application.ResolveImportRouteReplacementCommitStatus
import com.unifiedledger.application.ResolveManualExpenseCommitStatus
import com.unifiedledger.application.ResolveManualIncomeCommitStatus
import com.unifiedledger.application.ResolveManualLendingCommitStatus
import com.unifiedledger.application.ResolveManualRefundReceiptCommitStatus
import com.unifiedledger.application.ResolveManualTransferCommitStatus
import com.unifiedledger.application.ResolveTransactionCorrectionCommitStatus
import com.unifiedledger.application.ResolveTransactionVoidCommitStatus
import com.unifiedledger.application.ReviewImportDuplicateCandidate
import com.unifiedledger.application.SaveBudgetConfiguration
import com.unifiedledger.application.SuggestionStateStore
import com.unifiedledger.application.SummarizeLedgerActivity
import com.unifiedledger.application.TagMerchantAuthority
import com.unifiedledger.application.TagMerchantCatalogReader
import com.unifiedledger.application.TransactionAnnotationHistoryEntry
import com.unifiedledger.application.TransactionAnnotationReader
import com.unifiedledger.application.TransactionAnnotationResult
import com.unifiedledger.application.TransactionAnnotationSnapshot
import com.unifiedledger.application.UpdateTransactionAnnotation
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId

/**
 * P5-03 composition-root facade (spec section 4.7). Assembled by each platform composition
 * root and handed to the shared UI. The facade contains application-layer types only; the
 * UI never sees a driver, a database handle or SQL.
 *
 * P7-01.D (D-143) adds the catalog-management surface: [catalogSnapshot] is the current
 * authoritative projection (names replacing bare ids, including `catalogVersion`),
 * [executeCatalogCommand] is the nine-command entry point (it mints each command's request id
 * internally, so equivalent replay stays deterministic), and [refreshCatalog] reloads the
 * shared catalog session so options/reads/summaries continue from the same authoritative
 * version without a restart.
 *
 * P7-02.A extends the manual-entry surface: [submitEntry] is the typed EXPENSE/INCOME submit
 * entry point, [resolveIncomeCommitStatus] the income snapshot-aware resolver, and
 * [incomeOptionsProvider] the authoritative income option projection. The income request id
 * source [incomeRequestIdSource] stays independent from the expense source so no consumption
 * count is shared.
 *
 * When a [catalogSession] is injected (spec 6.2), [optionsProvider], [queryCurrentState] and
 * [summarizeActivity] are read through it, so `refreshCatalog()` reaches every consumer of the
 * authoritative catalog and not just the management projection. The `base*` parameters remain
 * as the construction-time fallback for pre-P7-01 composition sites (startup tests) that have
 * no session; product roots always inject the session.
 */
class P503LedgerFacade(
    val ledgerId: LedgerId,
    val currency: CurrencyUnit,
    val catalog: LedgerCatalog,
    val parseAmount: ParseManualExpenseAmount,
    // D-138: lenient occurred-at parser, injected alongside parseAmount (spec 3). The
    // default exists only so the Android startup test keeps constructing the facade
    // unchanged; product roots always inject the real instance.
    val parseOccurredAt: ParseManualExpenseOccurredAt = ParseManualExpenseOccurredAt(),
    baseOptionsProvider: ManualExpenseOptionsProvider,
    baseQueryCurrentState: QueryLedgerCurrentState,
    val resolveCommitStatus: ResolveManualExpenseCommitStatus,
    val submitExpense: ExecuteManualExpenseSubmission,
    val requestIdSource: ManualExpenseRequestIdSource,
    val ledgerClock: LedgerClock,
    baseSummarizeActivity: SummarizeLedgerActivity,
    // P7-02.A typed-entry surface; null/empty defaults keep legacy constructions valid.
    val submitEntry: ExecuteManualEntrySubmission? = null,
    val submitIncome: ExecuteManualIncomeSubmission? = null,
    val resolveIncomeCommitStatus: ResolveManualIncomeCommitStatus? = null,
    val incomeRequestIdSource: ManualIncomeRequestIdSource? = null,
    baseIncomeOptionsProvider: ManualIncomeOptionsProvider? = null,
    // P7-02.B transfer surface.
    val resolveTransferCommitStatus: ResolveManualTransferCommitStatus? = null,
    val transferRequestIdSource: ManualTransferRequestIdSource? = null,
    baseTransferOptionsProvider: ManualTransferOptionsProvider? = null,
    // P7-02.C lending surface.
    val resolveLendingCommitStatus: ResolveManualLendingCommitStatus? = null,
    val lendingRequestIdSource: ManualLendingRequestIdSource? = null,
    baseLendingOptionsProvider: ManualLendingOptionsProvider? = null,
    val lendingPositions: LendingPositionReadPort? = null,
    val counterpartyCommands: CounterpartyCommands? = null,
    // P7-02.D E-4 manual pin surface; null keeps legacy constructions valid (no pin UI).
    val entryPreferences: EntryPreferenceStore? = null,
    // P7-01.D catalog management surface; null/empty defaults keep legacy constructions valid.
    val catalogSnapshot: () -> CatalogSnapshotView? = { null },
    val executeCatalogCommand: ExecuteCatalogCommand? = null,
    val refreshCatalog: () -> Unit = {},
    // P7-03.C/D ledger-view read surface (D-145); null defaults keep legacy constructions valid
    // (no month card, no flow list, no detail). The product roots wire the session-built models,
    // so every query follows refreshCatalog onto the same authoritative catalog version.
    baseQueryLedgerEntryRows: QueryLedgerEntryRows? = null,
    // DEF-B (D-268): the bounded page source for the HOME flow list.
    baseQueryLedgerFlowPage: QueryLedgerFlowPage? = null,
    baseQueryMonthlyActivity: QueryMonthlyActivity? = null,
    baseQueryTransactionDetail: QueryTransactionDetail? = null,
    // P8-00 b3 (V-6): the read-only version-chain projection for the detail's history block;
    // null keeps legacy constructions valid (no history block).
    baseQueryTransactionVersionHistory: QueryTransactionVersionHistory? = null,
    catalogSession: CatalogConsumerSession? = null,
    // P7-04.A/B import surface (D-146; spec sections 4.1/4.2); null defaults keep legacy
    // constructions valid (startup tests). The product roots inject the platform pick port,
    // the jvmMain intake orchestration, the platform kind, and a per-pick session factory
    // (one fresh opaque UUIDv7 handle per file pick, R-Q09-1 — never a shared session across
    // concurrent dispatches). Unlike the P7-03 read surface there is no catalog-session
    // following here: the import surface is not catalog-versioned, so these stay plain
    // nullable values; the P7-04.C host consumes them to launch picks and build the typed
    // intake input (format + platform + session + bounded bytes).
    val importFilePickPort: ImportFilePickPort? = null,
    val importFileIntake: ImportFileIntakePort? = null,
    val importPlatformKind: ImportPlatformKind? = null,
    val importIntakeSessionFactory: () -> ImportIntakeSessionIdentity? = { null },
    // D-372 batch 5: the import-session management read (keyset page + one opened
    // session). Plain nullable default keeps every legacy construction (startup tests) compiling
    // with the entry simply absent, per the same no-dead-affordance discipline as the rest of the
    // import surface; both product roots pass the store that already writes the session rows.
    val importSessionManagement: ImportSessionManagementPort? = null,
    // D-372 batch 5: the opened session's whole-batch undo — the same-lease read that proves the
    // member snapshot and every block, the commit use case behind the one explicit authorization,
    // and the fresh-request-id mint for that authorization. All plain nullable defaults so every
    // legacy construction keeps compiling with the undo affordance simply absent. The commit's
    // void ids are minted by the composition root's ImportSessionUndoIdSource; the request id is
    // minted ONCE per explicit confirmation and reused verbatim by a 重新核对.
    val importSessionUndoPreview: PreviewImportSessionUndo? = null,
    val importSessionUndoCommit: ExecuteImportSessionUndo? = null,
    val importSessionUndoRequestIdSource: (() -> String)? = null,
    // P8-04 i4 (D-18 supply seam; spec `docs/specs/archive/2026-11-14-p8-04-self-entry-import-design.md`):
    // the per-dispatch authoritative catalog for the SELF_ENTRY intake arm's name matching —
    // D-18's supply seam, wired exactly like [tagMerchantCatalogReader]'s composition-root
    // supplier (the R-222-4 nullable-default discipline). Null = matching simply absent (the
    // honest pre-i4 face every startup test and the instrumented graph keep compiling with);
    // non-null = the host invokes it INSIDE the intake lease — once per dispatch, like the
    // confirm-factory discipline — and the returned snapshot is the fresh authoritative catalog
    // (the composition roots read `session.authority.catalog`, which `refresh()` rebuilds).
    val importIntakeCatalog: (() -> LedgerCatalog?)? = null,
    // P8-04 i1 (D-11; spec `docs/specs/archive/2026-11-14-p8-04-self-entry-import-design.md`): the
    // platform save port for the generated import template (the ImportFilePickPort shape: a
    // commonMain interface, each platform implements SAF CreateDocument / JFileChooser). The
    // template bytes are generated in jvmMain (`SelfEntryTemplateGenerator`) — shared by Android
    // and desktop — so the bytes cross this boundary, never a platform file handle. Plain
    // nullable default keeps every legacy construction (startup tests) valid with the surface
    // simply absent; the host renders no template row without it (the no-dead-affordance
    // convention).
    val importTemplateTargetPort: ImportTemplateTargetPort? = null,
    // P7-09 09.A share-import closed loop (spec sections 2.3/4; D-225): the port that yields the
    // RETAINED share source for an opaque `deliveryId` (no `Uri` crosses this boundary). Plain
    // nullable default so every legacy construction and the desktop root keep compiling with the
    // closed loop simply absent; the Android root implements it from its process-scoped registry.
    val shareImportSource: ShareImportSourcePort? = null,
    // P7-04.C (D-146; spec sections 4.5/6.1): the import review read surface (the three read use
    // cases over the fail-loud read port), the core duplicate-review use case, its per-intent id
    // mint (requestId/reviewId/historyId, fresh UUIDv7 per review intent, R-Q09-2), and the
    // platform pick-result channel the composition root wires into its pick port's onResult. All
    // nullable with plain defaults so legacy constructions (startup tests) keep compiling; like
    // the P7-04.A/B surface there is no catalog-session following here (the import surface is not
    // catalog-versioned).
    baseQueryImportReviewRows: QueryImportReviewRows? = null,
    baseQueryImportCandidateDetail: QueryImportCandidateDetail? = null,
    baseQueryImportDuplicateReviews: QueryImportDuplicateReviews? = null,
    // P7-05 enumeration performance batch: the session-level duplicate-review batch query (the
    // 整组确认页 enumeration's one-read replacement of the per-candidate N+1 loop). Plain
    // nullable with a default so legacy constructions (startup tests) keep compiling; like the
    // rest of the import surface there is no catalog-session following.
    baseQueryImportDuplicateReviewsForSession: QueryImportDuplicateReviewsForSession? = null,
    // B6 group-card paging batch (D-280): the paged variant of the session-level read plus the
    // whole-group count. Null keeps legacy constructions on the whole-session read path (the
    // host's batch branch requires all three).
    baseQueryImportDuplicateReviewsForSessionPage: QueryImportDuplicateReviewsForSessionPage? = null,
    // P7-04 B1/B4 windowed read (D-5/D-6): the MEMBER-major paged session duplicate-review read —
    // the 整组确认页's member source. Null keeps an unwired root on the pre-D-5 list-state round
    // (legacy test constructions wire not all of the three); both product roots wire it — Android
    // at the D-5 batch, desktop at the D-5 handoff wiring. The host selects the round's path off
    // this, the member candidate page read and the count read together.
    baseQueryImportDuplicateReviewsForSessionMemberPage: QueryImportDuplicateReviewsForSessionMemberPage? = null,
    baseCountImportDuplicateCandidatesForSession: CountImportDuplicateCandidatesForSession? = null,
    val importDuplicateReview: ReviewImportDuplicateCandidate? = null,
    val importDuplicateReviewIds: () -> ImportDuplicateReviewIds? = { null },
    val importPickResultChannel: ImportFilePickResultChannel? = null,
    // P8-04 i1 (D-11): the typed channel the template download's outcome flows back through
    // (the pick-result channel shape: the port signature stays fire-and-forget about the
    // result; deliveries happen on the platform callback thread — the UI thread on both ends).
    // Nullable default so legacy constructions keep compiling with the channel absent.
    val importTemplateResultChannel: ImportTemplateResultChannel? = null,
    // A-PERF (P7-04 read-governance batch, spec section 2.1): the shared statistics-refresh hook
    // the host runs on the intake pipeline's background thread right after the intake transaction
    // completes (the ~10x row-growth trigger point of SQLite's PRAGMA optimize semantics). The
    // composition roots inject their platform's controlled execution entry (the Android handle's
    // runQueryStatisticsOptimize / the desktop graph's driver-backed method); null keeps legacy
    // constructions (startup tests) compiling with the hook simply absent — statistics refresh is
    // a maintenance concern, never a product behavior input.
    val importIntakeStatisticsRefresh: () -> Unit = {},
    // P7-04.D (D-146; spec sections 3.2.3/3.3.2/6.1): the batch confirmation surface. The
    // composition root owns the per-kind ConfirmImportCandidate wiring (commitPort = the spine
    // store, an ImportCommitIds mint with the kind's frozen posting count, the existing
    // per-kind formal factories, the catalog) and hands it over as a FACTORY so every dispatch
    // run constructs its set from the CURRENT catalog (the manual-flow V-2 admission precedent:
    // fresh admission data per dispatch run, within the frozen use-case's construction-time
    // catalog parameter). The per-item requestId mint is a plain nullable function (a fresh
    // UUIDv7 per item, minted once per authorization intent by the host; claim-gated, replay
    // paths never consume). Plain nullable defaults keep legacy constructions (startup tests)
    // compiling.
    //
    // P7-06 06.1 fix: the FACTORY itself is nullable (a null factory = the surface is unwired).
    // The factory INVOCATION reads the catalog, so it must never run outside a lease; making the
    // wiring itself a null check lets the host's lease-free [LedgerSurfaces.importBatchConfirm]
    // probe report the real wiring (a pure null check) instead of a tautology over a sibling
    // field.
    val importConfirmUseCases: (() -> ImportConfirmUseCaseSet?)? = null,
    val importConfirmRequestIdSource: (() -> String)? = null,
    // D-372 batch 2c: the candidate-repair route entry. The composition root wires the
    // claim-first route store behind [ReplaceImportCandidateRoute]; a fresh request id is minted
    // per append intent. Plain null defaults keep every legacy construction (startup tests)
    // compiling, and the detail renders no route affordance while it is unwired.
    val replaceImportCandidateRoute: ReplaceImportCandidateRoute? = null,
    val importRouteRequestIdSource: (() -> String)? = null,
    // D-372 batch 4: the READ-ONLY route-replacement preview seam behind the transaction detail.
    // The composition root wires the bounded read port; a plain null default keeps every legacy
    // construction (startup tests, unwired roots) compiling with the entry simply absent. The
    // field is a pure value: the host invokes [ImportRouteReplacementPreviewReadPort.preview] ONLY
    // under a read lease on the detail's captured graph generation, never during
    // composition and never on the main thread. The answer is a preview, never commit permission.
    val importRouteReplacementPreview: ImportRouteReplacementPreviewReadPort? = null,
    // D-372 batch 4: the WRITE half of the route replacement (the two approved one-way shapes) and
    // its standalone READ-ONLY lost-commit resolver. [replaceImportRoute] is the application use case
    // over the claim-first `route_replace` store. [importRouteReplacementIdSource] mints the
    // 4 formal ids of ONE allocation (version + posting set + two postings) for exactly one explicit
    // confirmation; [resolveRouteReplacementCommitStatus] answers "did my frozen request land" from
    // the stored command binding — it never calls the commit port, never replays and never retries.
    // All three are plain nullable defaults (the R-222-4 discipline) so every legacy construction
    // keeps compiling. The host commits only when ALL of them (plus the preview) are wired, so an
    // unwired root never opens a surface whose Unknown state could not be checked by hand.
    val replaceImportRoute: ReplaceConfirmedImportRoute? = null,
    val importRouteReplacementIdSource: ImportRouteReplacementIdSource? = null,
    // D-372 batch 4: the ONE request-id mint of the replacement's explicit confirmation. A plain
    // String-shaped source (the batch-2c `importRouteRequestIdSource` precedent) because the frozen
    // request identity is a single UUIDv7 STRING, while [importRouteReplacementIdSource] mints the
    // four FORMAL ids inside the commit transaction. They are different id families and the
    // composition root wires them from two independent generators; the host calls this source
    // exactly once per explicit confirm and never swaps the id afterwards.
    val importRouteReplacementRequestIdSource: (() -> String)? = null,
    val resolveRouteReplacementCommitStatus: ResolveImportRouteReplacementCommitStatus? = null,
    // D-372 batch 5: the three persisted halves of a reopen. The composition roots wire the
    // candidate-keyed draft, the explicit session-row selection override and the provider-neutral
    // mapping. Plain null defaults keep legacy constructions (startup tests) compiling; the host
    // restores and persists only when the corresponding port is present, so an unwired root keeps
    // its in-memory behavior instead of pretending a write landed.
    val importDecisionDraft: ImportDecisionDraftPort? = null,
    val importSessionSelection: ImportSessionSelectionPort? = null,
    val importMapping: ImportMappingPort? = null,
    // P7-05.B/C (D-156/D-158 slice 1b): the correction and void/restore product surface. The
    // composition roots wire the three execute use cases (correction, void, restore) over the
    // platform's commit ports and the two snapshot-aware unknown-commit resolvers; all nullable
    // with plain defaults so legacy constructions (startup tests) keep compiling. The recycle-bin
    // read follows the catalog session exactly like [queryTransactionDetail], so [refreshCatalog]
    // rebuilds it from the reloaded catalog.
    val correctTransactionVersion: ExecuteCorrectTransactionVersion? = null,
    val voidTransaction: ExecuteVoidTransaction? = null,
    val restoreTransaction: ExecuteRestoreTransaction? = null,
    val resolveCorrectionCommitStatus: ResolveTransactionCorrectionCommitStatus? = null,
    val resolveVoidCommitStatus: ResolveTransactionVoidCommitStatus? = null,
    baseQueryRecycleBin: QueryRecycleBin? = null,
    // P7-07 07.D (D-184; spec sections 4/5/5.1) budget surface. Null defaults keep legacy
    // constructions (startup tests) valid. [queryBudgetMonth] is the bounded month read +
    // one-fold use case (one [MonthlyContributionReadPort] read, never a read per budget);
    // [saveBudgetConfiguration] is the 07.B claim-first write; [budgetAuthorityReader] is the
    // current-revision lookup a setLimit/close needs (unconfigured = revision 0);
    // [budgetExpectedCatalogVersion] resolves the session's authoritative catalog version per
    // request (composition ruling B: a read whose snapshot generation differs fails typed and
    // is never rendered as a zero execution amount).
    val queryBudgetMonth: QueryBudgetMonth? = null,
    val saveBudgetConfiguration: SaveBudgetConfiguration? = null,
    val budgetAuthorityReader: BudgetAuthorityReader? = null,
    val budgetExpectedCatalogVersion: () -> Long? = { null },
    // P7-08 08.B-2 (D-221 §8 open item R-221-1; spec sections 4.1/4.4). The tag/merchant
    // selection surface: [tagMerchantCatalogReader] is the READ-ONLY catalog-authority port the
    // editor's optional selectors project from (the composition roots wire the platform-configured
    // store; a null keeps legacy constructions and every pre-08.B-2 startup test compiling), and
    // [updateTransactionAnnotation] is the §4.4 explicit-confirmation edit command for an existing
    // not-yet-voided transaction. Both are plain nullable defaults: no new lease model is invented
    // here — [tagMerchantCatalogReader] is read through the same composition-root supplier pattern
    // as [catalogSnapshot], and the command shares the caller's existing lease discipline.
    val tagMerchantCatalogReader: (() -> TagMerchantCatalogReader?)? = null,
    val updateTransactionAnnotation: UpdateTransactionAnnotation? = null,
    // The pre-commit read the §4.4 edit entry needs (the current annotation revision + financial
    // version the CAS compares against) and the independent request-id source the command consumes.
    // Both default to null so every legacy construction keeps compiling; the entry renders no
    // affordance until the composition root wires them together.
    val transactionAnnotationReader: TransactionAnnotationReader? = null,
    val annotationRequestIdSource: AnnotationRequestIdSource? = null,
    // P7-08 08.C (spec sections 5.1-5.5): the filter/accumulation read surface and the catalog
    // command surface. All nullable with plain defaults (the R-222-4 discipline): legacy
    // constructions and every pre-08.C startup test keep compiling, and the host renders no
    // dead affordance while a surface is unwired. The expected tag/merchant catalog generation
    // resolves from the host's cached authority (the adapter compares it inside its single read
    // snapshot — the D-186 mechanism on the dedicated catalog_item_version counter).
    val queryTagMerchantFilterPage: QueryTagMerchantFilterPage? = null,
    val queryMerchantAccumulation: QueryMerchantMonthlyAccumulation? = null,
    val tagMerchantExpectedCatalogItemVersion: () -> Long? = { null },
    val executeTagMerchantCommand: ExecuteTagMerchantCommand? = null,
    // P7-09 09.C (D-225 Q20; spec section 6.2): the monthly-widget snapshot surface. Both are plain
    // nullable/defaulted values (the R-222-4 discipline) so every legacy construction — the
    // desktop root, the startup tests and the app-ui owner fixtures — keeps compiling with the
    // widget surface simply absent (a device widget then reads the typed 不可用 state instead of a
    // fabricated zero). [queryWidgetMonthlySnapshot] is the bounded read + one-fold use case;
    // [widgetExpectedCatalogVersion] resolves the session's authoritative catalog version per
    // request, exactly like [budgetExpectedCatalogVersion], so a read whose snapshot generation
    // differs fails closed rather than rendering an incoherent amount.
    val queryWidgetMonthlySnapshot: QueryWidgetMonthlySnapshot? = null,
    val widgetExpectedCatalogVersion: () -> Long? = { null },
    // P8-03 i2b (D-312; spec sections 2.2/4): the manual refund-receipt entry surface, built ONCE per
    // graph and therefore a plain facade field rather than a lease-scope binding: the bounded
    // refundable-original candidate read, the submit use case and the unknown-commit read-back
    // resolver. All plain nullable defaults (the R-222-4 discipline) so every legacy construction,
    // the startup tests and the app-ui owner fixtures keep compiling with the entry simply absent —
    // and the host then renders no refund choice at all.
    val readManualRefundCandidates: ManualRefundCandidatesReadPort? = null,
    val resolveManualRefundCommitStatus: ResolveManualRefundReceiptCommitStatus? = null,
    // D-376 batch 2: the import preview's bounded seams. All five are plain nullable defaults
    // (the R-222-4 discipline) so every legacy construction — startup tests, the Android wiring
    // fixture, the desktop pre-batch roots — keeps compiling with the surface simply absent. The
    // two mapping halves are separate ports because the read feeds a preview and the write is the
    // user's explicit "remember" action; the prefill read, the merchant memory and the lazy
    // fallback creator each stay independent so an unwired root never pretends a read or a write
    // landed.
    val importAccountLinkRead: ImportAccountLinkReadPort? = null,
    val importAccountLinkWrite: ImportAccountLinkWritePort? = null,
    val importMerchantMemory: ImportMerchantMemoryPort? = null,
    val importFallbackCategory: ImportFallbackCategoryPort? = null,
    val importSessionPrefillRead: ImportSessionPrefillReadPort? = null,
    /**
     * D-376 batch 3A: the bounded latest-effective-imported-month read. Plain nullable default
     * (the R-222-4 discipline) so every legacy construction and startup test keeps compiling with
     * the read simply absent; both product roots pass the same preview store.
     */
    val importLatestMonth: ImportLatestMonthReadPort? = null,
    // B12 quick entry templates: the durable template store, the one-tap coordinator and the
    // template id mint. All plain nullable defaults keep legacy constructions compiling and let
    // the gateway hide the surface while unwired.
    val quickEntryTemplates: QuickEntryTemplatePort? = null,
    val quickEntryOneTap: QuickEntryOneTapCoordinator? = null,
    val quickEntryTemplateIdSource: (() -> String)? = null,
    /** B14 (T19): recurring bill plan/occurrence operations, wired by both product roots. */
    val recurringBills: RecurringBillOperations? = null,
    // B16 (T18): ledger-scoped local suggestion dismiss/snooze/dedupe persistence. Plain nullable
    // default keeps legacy constructions valid; an unwired root simply has no persisted state.
    val suggestionStateStore: SuggestionStateStore? = null,
) {
    private val session = catalogSession
    private val fallbackOptionsProvider = baseOptionsProvider
    private val fallbackQueryCurrentState = baseQueryCurrentState
    private val fallbackSummarizeActivity = baseSummarizeActivity
    private val fallbackQueryLedgerEntryRows = baseQueryLedgerEntryRows
    private val fallbackQueryLedgerFlowPage = baseQueryLedgerFlowPage
    private val fallbackQueryMonthlyActivity = baseQueryMonthlyActivity
    private val fallbackQueryTransactionDetail = baseQueryTransactionDetail
    private val fallbackQueryTransactionVersionHistory = baseQueryTransactionVersionHistory
    private val fallbackQueryRecycleBin = baseQueryRecycleBin
    private val fallbackQueryImportReviewRows = baseQueryImportReviewRows
    private val fallbackQueryImportCandidateDetail = baseQueryImportCandidateDetail
    private val fallbackQueryImportDuplicateReviews = baseQueryImportDuplicateReviews
    private val fallbackQueryImportDuplicateReviewsForSession = baseQueryImportDuplicateReviewsForSession
    private val fallbackQueryImportDuplicateReviewsForSessionPage = baseQueryImportDuplicateReviewsForSessionPage
    private val fallbackQueryImportDuplicateReviewsForSessionMemberPage = baseQueryImportDuplicateReviewsForSessionMemberPage
    private val fallbackCountImportDuplicateCandidatesForSession = baseCountImportDuplicateCandidatesForSession
    private val fallbackIncomeOptionsProvider =
        baseIncomeOptionsProvider ?: ManualIncomeOptionsProvider { ManualIncomeOptions(emptyList(), emptyList()) }
    private val fallbackTransferOptionsProvider =
        baseTransferOptionsProvider ?: ManualTransferOptionsProvider { ManualTransferOptions(emptyList(), emptyList()) }

    /** D-372 batch 4: the constructor's own base provider presence (the fallback is not wiring). */
    private val transferOptionsBaseProviderWired = baseTransferOptionsProvider != null
    private val fallbackLendingOptionsProvider =
        baseLendingOptionsProvider ?: ManualLendingOptionsProvider { ManualLendingOptions(emptyList(), emptyList()) }

    /** Current authoritative options provider; follows [refreshCatalog] when a session is injected. */
    val optionsProvider: ManualExpenseOptionsProvider
        get() = session?.optionsProvider ?: fallbackOptionsProvider

    /** P7-02.A: current authoritative income options projection; follows [refreshCatalog]. */
    val incomeOptionsProvider: ManualIncomeOptionsProvider
        get() = session?.incomeOptionsProvider ?: fallbackIncomeOptionsProvider

    /** P7-02.B: current authoritative transfer options projection; follows [refreshCatalog]. */
    val transferOptionsProvider: ManualTransferOptionsProvider
        get() = session?.transferOptionsProvider ?: fallbackTransferOptionsProvider

    /**
     * D-372 batch 4: whether the composition root actually WIRED an authoritative transfer-options
     * provider. The empty lambda fallback above keeps legacy constructions compiling, but it is not
     * a wiring proof: an unwired root would otherwise look exactly like a successfully loaded empty
     * directory. The route-replacement options read consults this probe so an unwired root answers
     * "unavailable" instead of "no eligible account".
     */
    val transferOptionsWired: Boolean
        get() = session != null || transferOptionsBaseProviderWired

    /** P7-02.C: current authoritative lending options projection; follows [refreshCatalog]. */
    val lendingOptionsProvider: ManualLendingOptionsProvider
        get() = session?.lendingOptionsProvider ?: fallbackLendingOptionsProvider

    /** Current authoritative read model; follows [refreshCatalog] when a session is injected. */
    val queryCurrentState: QueryLedgerCurrentState
        get() = session?.queryCurrentState ?: fallbackQueryCurrentState

    /** Current authoritative summary model; follows [refreshCatalog] when a session is injected. */
    val summarizeActivity: SummarizeLedgerActivity
        get() = session?.summarizeActivity ?: fallbackSummarizeActivity

    /**
     * P7-03.C: display-ordered ledger entry rows for the HOME flow list (spec section 4.2.5);
     * follows [refreshCatalog] when a session is injected. `null` when neither the session nor
     * the construction site provides the P7-03 read surface (legacy facades).
     */
    val queryLedgerEntryRows: QueryLedgerEntryRows?
        get() = session?.queryLedgerEntryRows ?: fallbackQueryLedgerEntryRows

    /**
     * DEF-B (D-268): the bounded keyset page source for the HOME flow list; follows
     * [refreshCatalog] when a session is injected, so page reads stay on the same catalog version.
     */
    val queryLedgerFlowPage: QueryLedgerFlowPage?
        get() = session?.queryLedgerFlowPage ?: fallbackQueryLedgerFlowPage

    /**
     * B10-T16 (B10-16-02): the bounded annual active-day presence query. Session-only, like the
     * P8-06 reads: a legacy facade without a session exposes no year read (typing Unavailable
     * instead of pretending an empty year).
     */
    val queryYearActiveDays: QueryYearActiveDays?
        get() = session?.queryYearActiveDays

    /** P7-03.B/C: the unified monthly projection; follows [refreshCatalog] when a session is injected. */
    val queryMonthlyActivity: QueryMonthlyActivity?
        get() = session?.queryMonthlyActivity ?: fallbackQueryMonthlyActivity

    /** P7-03.C/D: the read-only transaction detail projection; follows [refreshCatalog] when a session is injected. */
    val queryTransactionDetail: QueryTransactionDetail?
        get() = session?.queryTransactionDetail ?: fallbackQueryTransactionDetail

    /**
     * P8-00 b3 (V-6): the read-only financial version chain of one transaction; follows
     * [refreshCatalog] when a session is injected (no catalog dependency, so the session
     * rebuild is a no-op for it). `null` renders no history block (legacy facades).
     */
    val queryTransactionVersionHistory: QueryTransactionVersionHistory?
        get() = session?.queryTransactionVersionHistory ?: fallbackQueryTransactionVersionHistory

    /**
     * P7-05.C (D-156/D-158 slice 1b): the read-only recycle-bin projection; follows
     * [refreshCatalog] when a session is injected, so restore revalidation and dependency names
     * use the current authoritative catalog. `null` when neither the session nor the construction
     * site provides it (legacy facades).
     */
    val queryRecycleBin: QueryRecycleBin?
        get() = session?.queryRecycleBin ?: fallbackQueryRecycleBin

    /**
     * P8-06 foundation (D-343; spec sections 3.5.1/3.8): the session's report read surface.
     * Session-only: `null` when no session is injected or the reporting clock is absent (Unwired),
     * never a fallback read. The returned query carries its own construction-time catalog version.
     */
    val p806ReportQuery: P806ReportQuery?
        get() = session?.p806ReportQuery

    /** P8-06 foundation: the session's calendar read surface; `null` without a session or clock. */
    val p806CalendarQuery: P806CalendarQuery?
        get() = session?.p806CalendarQuery

    /** P8-06 foundation: the session's detail-list surface; `null` only without a session. */
    val p806DrilldownQuery: P806DrilldownQuery?
        get() = session?.p806DrilldownQuery

    /** P8-06 foundation: the session's account-postings surface; `null` only without a session. */
    val p806AccountPostingsQuery: P806AccountPostingsQuery?
        get() = session?.p806AccountPostingsQuery

    /** B15 (T20): the session's single-snapshot cashflow forecast surface; `null` without a session or clock. */
    val p806CashflowForecastQuery: P806CashflowForecastQuery?
        get() = session?.p806CashflowForecastQuery

    /**
     * P8-06 foundation: the session's catalog version for comparison only. Never a payload label
     * and never used to stamp a view; `null` when no session is injected.
     */
    val currentCatalogVersion: Long?
        get() = session?.authority?.catalogVersion

    /**
     * D-369 B: the catalog the CURRENT session holds, for a display projection that must agree with
     * the [catalogSnapshot] read beside it.
     *
     * This is not a replacement for the construction-time [catalog]: it prefers the session's
     * authoritative catalog (which `refreshCatalog()` rebuilds, so a rename or a new account shows
     * up without a restart) and falls back to the injected catalog only when no session exists
     * (legacy constructions and startup tests).
     *
     * Call it ONLY paired with [catalogSnapshot] inside an existing read wrapper: the leased
     * background snapshot read (`leased { }`), or the synchronous `probe { }` wrapper the catalog
     * command success and manual/pin refresh paths already use. Land the pair together — the main
     * thread must never query the session or the database, and a screen must never read this
     * during composition. A failed catalog read there is a failed PAIR: keep the previous
     * successful snapshot+catalog pair instead of mixing a fresh snapshot with a stale catalog.
     */
    fun currentAuthoritativeCatalog(): LedgerCatalog = session?.authority?.catalog ?: catalog

    /** P7-04.C: the ledger-scoped import review list projection (plain nullable, no session following). */
    val queryImportReviewRows: QueryImportReviewRows?
        get() = fallbackQueryImportReviewRows

    /** P7-04.C: the single-candidate detail projection (plain nullable, no session following). */
    val queryImportCandidateDetail: QueryImportCandidateDetail?
        get() = fallbackQueryImportCandidateDetail

    /** P7-04.C: the candidate's duplicate comparison projection (plain nullable, no session following). */
    val queryImportDuplicateReviews: QueryImportDuplicateReviews?
        get() = fallbackQueryImportDuplicateReviews

    /**
     * P7-05 enumeration performance batch: the session-level duplicate-review batch projection
     * (plain nullable, no session following). Consumed by the 整组确认页 enumeration; null keeps
     * legacy constructions on the per-candidate read path.
     */
    val queryImportDuplicateReviewsForSession: QueryImportDuplicateReviewsForSession?
        get() = fallbackQueryImportDuplicateReviewsForSession

    /**
     * B6 group-card paging batch (D-280): the keyset-paged session-level duplicate-review
     * projection (plain nullable, no session following). Consumed by the 整组确认页 enumeration
     * together with [countImportDuplicateCandidatesForSession]; null (with the count null)
     * keeps legacy constructions on the whole-session read path.
     */
    val queryImportDuplicateReviewsForSessionPage: QueryImportDuplicateReviewsForSessionPage?
        get() = fallbackQueryImportDuplicateReviewsForSessionPage

    /**
     * P7-04 B1/B4 windowed read (D-5/D-6): the MEMBER-major paged session duplicate-review
     * projection — the read the 整组确认页 enumerates its members from when it is wired (plain
     * nullable, no session following, the rest of the import surface unchanged). Null keeps an
     * unwired root on the pre-D-5 list-state round; the host selects the path off this, the member
     * candidate page read and [countImportDuplicateCandidatesForSession] together.
     */
    val queryImportDuplicateReviewsForSessionMemberPage: QueryImportDuplicateReviewsForSessionMemberPage?
        get() = fallbackQueryImportDuplicateReviewsForSessionMemberPage

    /** B6 group-card paging batch (D-280): the whole-group duplicate-candidate count (共 N 条). */
    val countImportDuplicateCandidatesForSession: CountImportDuplicateCandidatesForSession?
        get() = fallbackCountImportDuplicateCandidatesForSession

    /**
     * B6 group-card paging batch (D-280, review R2-7): the implementation's fixed keyset page
     * bound, read through the paged query so the host's exhaustion check uses the SAME value
     * the pages are cut with (a smaller injected page size must not break the host loop after
     * page one). Null when the paging surface is unwired (legacy path needs no bound).
     */
    val importDuplicateGroupPageSize: Long?
        get() = fallbackQueryImportDuplicateReviewsForSessionPage?.pageSize()

    /**
     * P7-08 08.B-2 (R-222-1; spec section 4.1): the current authoritative tag/merchant selection
     * options for this ledger, ALREADY FILTERED to selectable rows (`active && !tombstoned`).
     *
     * The raw [TagMerchantCatalogReader] authority includes disabled AND tombstoned rows (spec
     * section 2.2: the authority is the full audit surface); the selector must never present them,
     * so the filter lives here — the single place the UI reads the catalog through — mirroring the
     * existing counterparty-option `.filter { it.active }` precedent on the edit screen. A
     * disable/tombstone therefore removes the item from every future selection without touching the
     * historical references the authority still carries.
     *
     * `null` when the surface is unwired (legacy facades and startup tests): the editor then renders
     * no selector, never a dead empty picker.
     */
    fun tagMerchantSelectionOptions(): TagMerchantSelectionOptions? {
        val reader = tagMerchantCatalogReader?.invoke() ?: return null
        val authority: TagMerchantAuthority = reader.load(ledgerId) ?: return TagMerchantSelectionOptions(emptyList(), emptyList())
        return TagMerchantSelectionOptions(
            tags = authority.tags.filter { it.kind == CatalogItemKind.TAG && it.active && !it.tombstoned },
            merchants = authority.merchants.filter { it.kind == CatalogItemKind.MERCHANT && it.active && !it.tombstoned },
        )
    }

    /**
     * P7-08 08.C (spec section 5.1): the filter surface's option projection is derived by the
     * host from its single cached [TagMerchantAuthority] load (one authority read feeds the
     * selection options, the filter options, the management sections and the per-item CAS
     * revisions). The filter's own rule — DISABLED items included, tombstoned excluded (a
     * disabled tag still matches its historical annotations; a tombstoned item can never match
     * anything) — lives at that derivation point.
     *
     * P7-08 08.B-2 (spec section 4.4): the pre-commit annotation projection for one transaction —
     * the current annotation revision (sentinel `0` == no annotation) and current financial version
     * the edit's CAS will compare against, plus the current selection as the form's starting point.
     * `null` when the read port is unwired or the transaction cannot be resolved: the detail then
     * renders no annotation-edit entry rather than a form with fabricated CAS tokens.
     */
    fun transactionAnnotationSnapshot(transactionId: TransactionId): TransactionAnnotationSnapshot? = transactionAnnotationReader?.load(ledgerId, transactionId)

    /**
     * P7-08 08.D (spec section 3.5): the transaction's read-only annotation history through the
     * SAME wired reader as [transactionAnnotationSnapshot] — no new facade parameter (the R-222-4
     * discipline), so unwired constructions render no history block. `null` = the read is
     * unavailable (unwired port or unreadable transaction); an EMPTY list is the honest
     * "never annotated" and the detail block renders that line.
     */
    fun transactionAnnotationHistory(transactionId: TransactionId): List<TransactionAnnotationHistoryEntry>? = transactionAnnotationReader?.loadHistory(ledgerId, transactionId)
}

/**
 * P7-08 08.B-2 (R-222-1; spec section 4.1): the selectable tag/merchant option projection the
 * editor renders. Both lists are already filtered to `active && !tombstoned` by
 * [P503LedgerFacade.tagMerchantSelectionOptions]; [CatalogItem.id] is the stable id the draft
 * association stores, and [CatalogItem.name] is the display name resolved from the current catalog
 * (spec section 2.2: rename keeps the id and shows the current name).
 */
data class TagMerchantSelectionOptions(
    val tags: List<com.unifiedledger.domain.CatalogItem>,
    val merchants: List<com.unifiedledger.domain.CatalogItem>,
)

/**
 * P7-08 08.B-2 (spec section 4.4): one annotation-edit attempt captured by the host for a
 * transaction-detail surface. [transactionId]/[expectedAnnotationRevision]/[expectedCurrentVersionId]
 * are the values read from the transaction the edit targets; the local [tagIds]/[merchantId] are the
 * user's pending selection. Kept in the shared UI so the reducer carries no IO — the host dispatches
 * its result back as a typed event.
 */
data class TransactionAnnotationEditIntent(
    val transactionId: TransactionId,
    val expectedAnnotationRevision: Long,
    val expectedCurrentVersionId: TransactionVersionId,
    val tagIds: Set<TagId> = emptySet(),
    val merchantId: MerchantId? = null,
    // P7-08 08.D (spec section 2.2 停用保留语义; plan :273): the association the edit KEEPS,
    // captured at open from the pre-commit read — an inactive (disabled, never tombstoned)
    // reference already on the transaction stays allowed when the whole set is replaced, while any
    // inactive reference NOT in this set is still the frozen typed rejection. Empty defaults keep
    // the strict fail-closed behavior for constructions that carry no kept association.
    val retainedTagIds: Set<TagId> = emptySet(),
    val retainedMerchantId: MerchantId? = null,
    // The display names of the retained-but-inactive items, resolved from the authority in the
    // same lease that read the snapshot; the edit screen renders them checked and disabled with
    // the （已停用） marker (the 08.C filter-screen precedent) and never offers them as a new pick.
    val inactiveTagLabels: Map<String, String> = emptyMap(),
    val inactiveMerchantLabel: String? = null,
)

/**
 * P7-08 08.B-2 (spec section 4.4): the surfaced outcome of one [UpdateTransactionAnnotation] call.
 * The four states mirror the frozen four-state result family, so the page renders an honest
 * accepted / no-change / rejected-with-code / conflict line — the result is never silently
 * swallowed. [failureCode] is the stable literal (`AnnotationFailureCode.code`) for the rejected and
 * conflict states; the no-change state carries the original receipt's new revision.
 */
sealed interface TransactionAnnotationEditOutcome {
    data class Accepted(
        val newAnnotationRevision: Long,
    ) : TransactionAnnotationEditOutcome

    data class NoChange(
        val newAnnotationRevision: Long,
    ) : TransactionAnnotationEditOutcome

    data class Rejected(
        val failureCode: String,
    ) : TransactionAnnotationEditOutcome

    data class Conflict(
        val failureCode: String,
    ) : TransactionAnnotationEditOutcome
}

/** P7-08 08.B-2 (spec section 4.4): maps the application four-state result to the surfaced outcome. */
fun TransactionAnnotationResult.toEditOutcome(): TransactionAnnotationEditOutcome =
    when (this) {
        is TransactionAnnotationResult.Accepted -> TransactionAnnotationEditOutcome.Accepted(receipt.newAnnotationRevision)
        is TransactionAnnotationResult.NoChange -> TransactionAnnotationEditOutcome.NoChange(receipt.newAnnotationRevision)
        is TransactionAnnotationResult.Rejected -> TransactionAnnotationEditOutcome.Rejected(failureCode.code)
        is TransactionAnnotationResult.Conflict -> TransactionAnnotationEditOutcome.Conflict(failureCode.code)
    }
