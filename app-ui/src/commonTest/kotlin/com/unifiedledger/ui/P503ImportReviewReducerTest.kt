package com.unifiedledger.ui

import com.unifiedledger.application.EntryPinTarget
import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateDetailRow
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportDuplicateCandidateId
import com.unifiedledger.application.ImportDuplicateReviewId
import com.unifiedledger.application.ImportDuplicateReviewReceipt
import com.unifiedledger.application.ImportDuplicateReviewResult
import com.unifiedledger.application.ImportDuplicateReviewRow
import com.unifiedledger.application.ImportDuplicateReviewsResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportIntakeBatchFailure
import com.unifiedledger.application.ImportIntakeRecordDisposition
import com.unifiedledger.application.ImportIntakeRecordSummary
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportReviewRowsPageResult
import com.unifiedledger.application.ImportReviewRowsResult
import com.unifiedledger.application.ImportStatusHistoryId
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.MonthlyActivityResult
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.SelfEntryMatchBasis
import com.unifiedledger.application.SelfEntryPrefill
import com.unifiedledger.application.TransactionDetailResult
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * P7-04.C state-machine extension tests (D-146; spec sections 6.1/6.2, table 6.2a): every new
 * import event has its designed effect only in OverviewEmpty/ImportCandidateDetail and is
 * absorbed in every other state; no new event throws anywhere; every pre-existing ISE path stays
 * locked (G-B, including `Exit` on the new state, spec section 6.3). The request-intent events
 * (`StartImportFilePick`/`RefreshImportReview`) and the host-channel pick events are
 * reducer-absorbed everywhere by design — their effect is the coordinator-owned host action
 * (pinned in P503ImportReviewHostCoordinatorTest); intake/review result events carry the
 * preserve-previous-payload discipline (读失败不篡改， 失败条 + 保留上一清单, F1) and the detail
 * keeps the in-session decision draft across close/re-enter (表单字段保留, SPEC:283).
 */
class P503ImportReviewReducerTest {
    private val ledgerId = LedgerId("ledger-local-test")
    private val cny = CurrencyUnit("CNY", 2)
    private val reducer: P503Reducer = P503ReducerImpl(ParseManualExpenseAmount(), cny)
    private val emptyState = LedgerCurrentState(ledgerId, transactions = emptyList(), balances = emptyList())
    private val occurredAt = Instant.parse("2026-03-15T02:00:00Z")

    // ---- fixtures ----

    private val pendingRow = importRow("candidate-pending", candidateStatus = "pending_confirmation")
    private val suspectedRow =
        importRow("candidate-suspected", candidateStatus = "pending_confirmation", duplicateStatus = ImportDuplicateStatus.DEFERRED)
    private val retainableRow =
        importRow("candidate-retainable", candidateStatus = "pending_confirmation", duplicateStatus = ImportDuplicateStatus.CONFIRMED_DISTINCT)
    private val incompleteRow =
        importRow(
            "candidate-incomplete",
            candidateStatus = "incomplete",
            candidateKind = "transfer_flow_missing_leg",
            fundingState = ImportFundingState.UNRESOLVED,
            completeness = ImportCompleteness.VALID_INCOMPLETE,
        )

    private fun importRow(
        candidateId: String,
        candidateStatus: String,
        candidateKind: String = "ordinary_flow",
        duplicateStatus: ImportDuplicateStatus? = null,
        fundingState: ImportFundingState = ImportFundingState.SETTLED,
        completeness: ImportCompleteness = ImportCompleteness.VALID_COMPLETE,
        sourceInputRef: String = "pick-handle-1",
        directionToken: String = "expense",
        statusToken: String = "trade_success",
        fundingRuleId: String? = null,
        sessionFormatId: String? = null,
        usedForReconciliation: Boolean = false,
    ): ImportReviewRow =
        ImportReviewRow(
            candidateId = ImportCandidateId(candidateId),
            candidateKind = candidateKind,
            sourceInputRef = sourceInputRef,
            amountMinor = 3_580L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = "2026-03-15T02:00:00Z",
            directionToken = directionToken,
            statusToken = statusToken,
            fundingState = fundingState,
            completeness = completeness,
            contentHash = "sha256:fixed-$candidateId",
            candidateStatus = candidateStatus,
            requiresConfirmation = true,
            confidence = "high",
            duplicateStatus = duplicateStatus,
            paymentProfileVariant = null,
            paymentProfileAssetLegKindToken = null,
            paymentProfileCreditLegKindToken = null,
            sessionFormatId = sessionFormatId,
            fundingRuleId = fundingRuleId,
            usedForReconciliation = usedForReconciliation,
        )

    private fun overview(
        rows: List<ImportReviewRow> = listOf(pendingRow, suspectedRow, retainableRow, incompleteRow),
        selection: Set<ImportCandidateId> = emptySet(),
        drafts: Map<ImportCandidateId, ImportDecisionDraft> = emptyMap(),
        session: ImportIntakeSessionSummary? = null,
        notice: ImportReviewNotice? = null,
    ): P503AppState.OverviewEmpty =
        P503AppState.OverviewEmpty(
            state = emptyState,
            // P8-00 shell (D-301): the import surface is the state-internal importSurface route,
            // no longer the IMPORT tab (removed from the bottom-bar enum); the HOME tab cursor
            // stays underneath so a bottom-bar tap returns to it.
            selectedTab = P503Tab.HOME,
            importSurface = true,
            importReview =
                ImportReviewView(
                    rows = rows,
                    selectedCandidateIds = selection,
                    decisionDrafts = drafts,
                    lastIntakeSession = session,
                    notice = notice,
                ),
        )

    private fun detailResult(row: ImportReviewRow): ImportCandidateDetailResult = ImportCandidateDetailResult.Found(ImportCandidateDetailRow(row = row, statusHistoryCount = 1L))

    private fun deferredReview(duplicateId: String): ImportDuplicateReviewRow =
        ImportDuplicateReviewRow(
            duplicateCandidateId = ImportDuplicateCandidateId(duplicateId),
            kind = "EXACT_BUSINESS_TUPLE",
            comparisonFingerprint = "sha256:fixed-fingerprint-$duplicateId",
            comparisonSnapshot = "{\"amount_minor\":3580}",
            latestStatus = ImportDuplicateStatus.DEFERRED,
            reviewDecision = null,
            reviewReasonToken = null,
            reviewedAt = null,
            possibleExistingSource = null,
        )

    private fun detail(
        candidateId: String = "candidate-suspected",
        row: ImportReviewRow = suspectedRow,
        overviewState: P503AppState.OverviewEmpty = overview(),
        duplicates: com.unifiedledger.application.ImportDuplicateReviewsResult =
            ImportDuplicateReviewsResult.Reviews(listOf(deferredReview("duplicate-1"))),
        form: ImportDecisionDraft = ImportDecisionDraft(),
        reviewPending: Boolean = false,
    ): P503AppState.ImportCandidateDetail =
        P503AppState.ImportCandidateDetail(
            overview = overviewState,
            candidateId = ImportCandidateId(candidateId),
            detail = detailResult(row),
            duplicates = duplicates,
            form = form,
            reviewPending = reviewPending,
        )

    private fun acceptedReview(): ImportDuplicateReviewResult =
        ImportDuplicateReviewResult.Accepted(
            ImportDuplicateReviewReceipt(
                requestId = ImportRequestId("request-review-1"),
                candidateId = ImportDuplicateCandidateId("duplicate-1"),
                reviewId = ImportDuplicateReviewId("review-1"),
                historyId = ImportStatusHistoryId("history-1"),
                outcome = ImportDuplicateStatus.CONFIRMED_DUPLICATE,
            ),
        )

    /**
     * The mid-batch storage failure of DEF-IMPORT-ENOSPC-CRASH-01 (D-276 item 2, ruling B): the
     * pipeline reports a typed failure, NOT a zero-write batch.
     */
    private fun storageUnavailableSession(inputRef: String = "pick-handle-3"): ImportIntakeSessionSummary =
        ImportIntakeSessionSummary(
            displayName = "synthetic-bill.csv",
            inputRef = inputRef,
            outcome =
                ImportIntakePipelineOutcome.Intaken(
                    ImportFileIntakeOutcome.Rejected(ImportIntakeBatchFailure.StorageUnavailable),
                ),
        )

    /** One enumerated group item (B6 paging fixtures; the snapshot/fingerprint pair is synthetic). */
    private fun groupItem(duplicateId: String): ImportDuplicateGroupDispositionItem =
        ImportDuplicateGroupDispositionItem(
            candidateId = ImportCandidateId("candidate-suspected"),
            duplicateCandidateId = ImportDuplicateCandidateId(duplicateId),
            comparisonSnapshot = "{\"amount_minor\":3580}",
            expectedComparisonFingerprint = "sha256:fixed-fingerprint-$duplicateId",
        )

    /** One ALREADY-LANDED card item carrying its whole-group ordinal (B6 paging, D-280). */
    private fun landedItem(
        duplicateId: String,
        ordinal: Int,
    ): ImportDuplicateGroupItemState = ImportDuplicateGroupItemState(item = groupItem(duplicateId), ordinal = ordinal)

    /**
     * The overview with an open group card on the given landed prefix (the host's post-window
     * shape). `totalCount` is required: it is the count query's WHOLE-group total, which the
     * page model defaults to `items.size`. Leaving the default in place would build a card whose
     * header claims the landed prefix IS the whole group — masking exactly the distinction the
     * paging tests exist to pin.
     */
    private fun overviewWithOpenGroup(
        items: List<ImportDuplicateGroupItemState>,
        totalCount: Int,
        inputRef: String = "pick-handle-1",
    ): P503AppState.OverviewEmpty {
        val base = overview(session = acceptedSession(inputRef))
        return base.copy(
            importReview =
                base.importReview?.copy(
                    groupDisposition = ImportDuplicateGroupDispositionPage(inputRef, items, totalCount),
                ),
        )
    }

    private fun acceptedSession(inputRef: String = "pick-handle-1"): ImportIntakeSessionSummary =
        ImportIntakeSessionSummary(
            displayName = "synthetic-bill.csv",
            inputRef = inputRef,
            outcome =
                ImportIntakePipelineOutcome.Intaken(
                    ImportFileIntakeOutcome.Accepted(
                        records = listOf(ImportIntakeRecordSummary(0, ImportIntakeRecordDisposition.INTAKE_ACCEPTED)),
                        newCandidateIds = listOf(ImportCandidateId("candidate-pending")),
                    ),
                ),
        )

    /** Every state of the machine (the P7-04.C import states and the P7-04.D batch states included), for the absorbed columns. */
    private fun allStates(): List<P503AppState> {
        val draft = ManualExpenseDraft(AccountId("asset-payment-local"), null, "35.80", occurredAt)
        val requestId = RequestId("request-1")
        return listOf(
            P503AppState.Ready(),
            overview(),
            P503AppState.TransactionDetail(overview(), P503Tab.HOME, TransactionId("tx-1"), TransactionDetailResult.NotFound),
            detail(),
            P503AppState.ImportBatchConfirm(overview()),
            P503AppState.ImportBatchSubmitting(
                overview(),
                "2026-09-14T08:00:00Z",
                listOf(
                    ImportBatchSubmittingItem(
                        ImportBatchItem(ImportCandidateId("candidate-pending"), ImportRequestId("request-batch-1")),
                    ),
                ),
            ),
            P503AppState.Editing(draft, requestId),
            P503AppState.AwaitingConfirmation(draft, requestId),
            P503AppState.Submitting(draft, requestId),
            P503AppState.Created,
            P503AppState.NoChange,
            P503AppState.Recovered,
            P503AppState.RequestIdentityConflict(draft, requestId),
            P503AppState.DomainRejected(draft, requestId),
            P503AppState.InfrastructureFailure(InfrastructureFailureContext.SUBMISSION, draft, requestId),
            P503AppState.InfrastructureFailure(InfrastructureFailureContext.READ),
            P503AppState.UnknownCommit(draft, requestId),
        )
    }

    private fun everyStateExcept(vararg excluded: P503AppState): List<P503AppState> = allStates().filterNot { it in excluded }

    // ---- SelectImportCandidate / Close / Back (table 6.2a rows 6/5 + SPEC:281/283) ----

    @Test
    fun anAppendedPageExtendsTheListAndAdvancesTheCursor() {
        // A-PERF (D-293): appending must EXTEND, never replace — the whole point is that the user
        // keeps the rows already read while the next page lands.
        val firstPage =
            reducer.reduce(
                overview(),
                P503UiEvent.ImportReviewResult(
                    ImportReviewRowsResult.Rows(listOf(pendingRow, suspectedRow)),
                    nextAfterCandidateId = "cursor-1",
                ),
            ) as P503AppState.OverviewEmpty
        assertEquals("cursor-1", firstPage.importReview?.nextAfterCandidateId)

        val appended =
            reducer.reduce(
                firstPage,
                P503UiEvent.AppendImportReviewPage(
                    ImportReviewRowsPageResult.Page(listOf(retainableRow), nextAfterCandidateId = null),
                ),
            ) as P503AppState.OverviewEmpty

        assertEquals(
            listOf(pendingRow, suspectedRow, retainableRow),
            appended.importReview?.rows,
            "the appended page must extend the rows already on screen",
        )
        assertNull(appended.importReview?.nextAfterCandidateId, "a null cursor means the list is complete")
    }

    @Test
    fun aFailedAppendKeepsTheRowsAndRaisesTheSameBanner() {
        // An append failure must never look like "the list ends here": the rows stay and the SAME
        // failure banner a first-page failure uses is raised.
        val firstPage =
            reducer.reduce(
                overview(),
                P503UiEvent.ImportReviewResult(
                    ImportReviewRowsResult.Rows(listOf(pendingRow)),
                    nextAfterCandidateId = "cursor-1",
                ),
            ) as P503AppState.OverviewEmpty

        val failed =
            reducer.reduce(
                firstPage,
                P503UiEvent.AppendImportReviewPage(ImportReviewRowsPageResult.Unavailable),
            ) as P503AppState.OverviewEmpty

        assertEquals(listOf(pendingRow), failed.importReview?.rows, "a failed append keeps every row already read")
        assertEquals(ImportReviewNotice.ReviewReadFailed, failed.importReview?.notice)
        assertEquals("cursor-1", failed.importReview?.nextAfterCandidateId, "the cursor must survive so a retry is possible")
    }

    @Test
    fun selectImportCandidateEntersTheDetailWithThePreservedOverviewAndARestoredDraft() {
        val restored =
            ImportDecisionDraft(categoryId = CategoryId("category-food"), fundingAccountId = AccountId("asset-1"))
        val source = overview(drafts = mapOf(ImportCandidateId("candidate-suspected") to restored))
        val entered =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(source, P503UiEvent.SelectImportCandidate(ImportCandidateId("candidate-suspected"), detailResult(suspectedRow), ImportDuplicateReviewsResult.Reviews(listOf(deferredReview("duplicate-1"))))),
            )
        assertSame(source, entered.overview)
        assertEquals(ImportCandidateId("candidate-suspected"), entered.candidateId)
        // SPEC:283 表单字段保留: the in-session draft is restored on re-entry.
        assertEquals(restored, entered.form)

        val fresh = reducer.reduce(overview(), P503UiEvent.SelectImportCandidate(ImportCandidateId("candidate-pending"), detailResult(pendingRow), ImportDuplicateReviewsResult.NoDuplicates))
        assertEquals(ImportDecisionDraft(), assertIs<P503AppState.ImportCandidateDetail>(fresh).form)
    }

    @Test
    fun closeImportCandidateDetailReturnsToTheOverviewWritingTheDraftBack() {
        val source = overview()
        val entered = assertIs<P503AppState.ImportCandidateDetail>(reducer.reduce(source, P503UiEvent.SelectImportCandidate(ImportCandidateId("candidate-suspected"), detailResult(suspectedRow), ImportDuplicateReviewsResult.Reviews(listOf(deferredReview("duplicate-1"))))))
        val edited =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(entered, P503UiEvent.UpdateImportDecisionField(ImportDecisionFieldUpdate.Category(CategoryId("category-food")))),
            )
        val closed = reducer.reduce(edited, P503UiEvent.CloseImportCandidateDetail)
        val returned = assertIs<P503AppState.OverviewEmpty>(closed)
        // P8-00 shell (D-301): the import surface returns with its route flag intact (the tab
        // cursor underneath stays HOME).
        assertTrue(returned.importSurface)
        assertEquals(P503Tab.HOME, returned.selectedTab)
        // The selection set and rows are preserved; the edited draft is written back (SPEC:283).
        assertSame(source.state, returned.state)
        val stored = returned.importReview!!.decisionDrafts[ImportCandidateId("candidate-suspected")]
        assertEquals(CategoryId("category-food"), stored?.categoryId)
        // Re-entering the same candidate keeps the draft within the session.
        val reentered = assertIs<P503AppState.ImportCandidateDetail>(reducer.reduce(returned, P503UiEvent.SelectImportCandidate(ImportCandidateId("candidate-suspected"), detailResult(suspectedRow), ImportDuplicateReviewsResult.Reviews(listOf(deferredReview("duplicate-1"))))))
        assertEquals(stored, reentered.form)
    }

    @Test
    fun backOnTheDetailClosesWithTheSameSemantics() {
        val source = overview(selection = setOf(ImportCandidateId("candidate-retainable")))
        val entered = assertIs<P503AppState.ImportCandidateDetail>(reducer.reduce(source, P503UiEvent.SelectImportCandidate(ImportCandidateId("candidate-suspected"), detailResult(suspectedRow), ImportDuplicateReviewsResult.Reviews(listOf(deferredReview("duplicate-1"))))))
        val closed = reducer.reduce(entered, P503UiEvent.Back)
        // SPEC:281: 返回 OverviewEmpty(导入面) 保留清单/勾选集. P8-00 shell (D-301): the surface
        // route rides importSurface, not a tab.
        val returned = assertIs<P503AppState.OverviewEmpty>(closed)
        assertTrue(returned.importSurface)
        assertEquals(setOf(ImportCandidateId("candidate-retainable")), returned.importReview?.selectedCandidateIds)
    }

    @Test
    fun updateImportDecisionFieldIsAPureFormWrite() {
        val state = detail(candidateId = "candidate-pending", row = pendingRow, duplicates = ImportDuplicateReviewsResult.NoDuplicates)
        val updated =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(state, P503UiEvent.UpdateImportDecisionField(ImportDecisionFieldUpdate.FundingAccount(AccountId("asset-1")))),
            )
        assertEquals(AccountId("asset-1"), updated.form.fundingAccountId)
    }

    // ---- ToggleImportCandidateSelection (先审后勾门, R-Q10-1/R-Q10-3) ----

    @Test
    fun selectionTogglesOnlySelectableClassesOnTheOverview() {
        val base = overview()
        val selected =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(base, P503UiEvent.ToggleImportCandidateSelection(ImportCandidateId("candidate-pending"))),
            )
        assertEquals(setOf(ImportCandidateId("candidate-pending")), selected.importReview?.selectedCandidateIds)
        val unselected = reducer.reduce(selected, P503UiEvent.ToggleImportCandidateSelection(ImportCandidateId("candidate-pending")))
        assertEquals(emptySet(), assertIs<P503AppState.OverviewEmpty>(unselected).importReview?.selectedCandidateIds)

        // 先审后勾: the suspected-duplicate and incomplete rows absorb the toggle.
        assertSame(base, reducer.reduce(base, P503UiEvent.ToggleImportCandidateSelection(ImportCandidateId("candidate-suspected"))))
        assertSame(base, reducer.reduce(base, P503UiEvent.ToggleImportCandidateSelection(ImportCandidateId("candidate-incomplete"))))
        // An unknown candidate id and a missing projection absorb it too.
        assertSame(base, reducer.reduce(base, P503UiEvent.ToggleImportCandidateSelection(ImportCandidateId("candidate-unknown"))))
        val bareOverview = P503AppState.OverviewEmpty(emptyState)
        assertSame(bareOverview, reducer.reduce(bareOverview, P503UiEvent.ToggleImportCandidateSelection(ImportCandidateId("candidate-pending"))))
    }

    @Test
    fun selectionTogglesOnTheDetailThroughTheCarriedOverview() {
        val state = detail(candidateId = "candidate-pending", row = pendingRow, overviewState = overview(), duplicates = ImportDuplicateReviewsResult.NoDuplicates)
        val updated = reducer.reduce(state, P503UiEvent.ToggleImportCandidateSelection(ImportCandidateId("candidate-pending")))
        val detailUpdated = assertIs<P503AppState.ImportCandidateDetail>(updated)
        assertEquals(setOf(ImportCandidateId("candidate-pending")), detailUpdated.overview.importReview?.selectedCandidateIds)
        // The gate holds inside the detail: a suspected row on the carried overview absorbs it.
        val suspectedDetail = detail(candidateId = "candidate-suspected", row = suspectedRow)
        assertSame(suspectedDetail, reducer.reduce(suspectedDetail, P503UiEvent.ToggleImportCandidateSelection(ImportCandidateId("candidate-suspected"))))
    }

    /**
     * B-1: the batch's route pre-append admits an explicit selection of a WeChat/Alipay settled
     * refund that the FROZEN classification matrix still calls 来源事实不完整. The plain
     * unroutable incomplete row keeps its original rejection, and the toggle writes only
     * `userTouchedCandidateIds` — never the edited-draft set (M-2).
     */
    @Test
    fun selectionTogglesAllowARoutePreAppendableRefundButNotAPlainIncompleteRow() {
        val refundRow =
            importRow(
                "candidate-refund",
                candidateStatus = "incomplete",
                directionToken = "in",
                statusToken = "refund_settled",
                fundingRuleId = "wechat-refund-income-v1",
                sessionFormatId = "wechat-xlsx",
            )
        val base = overview(rows = listOf(refundRow, incompleteRow))

        val selected =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(base, P503UiEvent.ToggleImportCandidateSelection(refundRow.candidateId)),
            )

        assertEquals(setOf(refundRow.candidateId), selected.importReview?.selectedCandidateIds)
        assertTrue(refundRow.candidateId in selected.importReview!!.userTouchedCandidateIds)
        assertTrue(selected.importReview!!.userEditedDraftCandidateIds.isEmpty())
        // The ordinary incomplete row (no provable route facts) is still rejected by the gate.
        assertSame(base, reducer.reduce(base, P503UiEvent.ToggleImportCandidateSelection(ImportCandidateId("candidate-incomplete"))))
    }

    /** M-2: a selection toggle is not a draft edit; only a real field change marks the candidate. */
    @Test
    fun onlyARealDraftFieldEditMarksTheCandidateEdited() {
        val state =
            detail(
                candidateId = "candidate-pending",
                row = pendingRow,
                overviewState = overview(),
                duplicates = ImportDuplicateReviewsResult.NoDuplicates,
            )

        val toggled =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(state, P503UiEvent.ToggleImportCandidateSelection(ImportCandidateId("candidate-pending"))),
            )
        val toggledOverview = toggled.overview
        val toggledView = toggledOverview.importReview!!
        assertTrue(ImportCandidateId("candidate-pending") in toggledView.userTouchedCandidateIds)
        assertTrue(toggledView.userEditedDraftCandidateIds.isEmpty())

        val edited =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(
                    state,
                    P503UiEvent.UpdateImportDecisionField(ImportDecisionFieldUpdate.FundingAccount(AccountId("asset-1"))),
                ),
            )
        val editedOverview = edited.overview
        val editedView = editedOverview.importReview!!
        assertTrue(ImportCandidateId("candidate-pending") in editedView.userEditedDraftCandidateIds)
    }

    /**
     * N-1: the prefill landing only protects a HAND-EDITED draft. A row the user merely checked
     * still receives the generated fields, while an edited row keeps its own form untouched.
     */
    @Test
    fun thePrefillLandingSkipsOnlyHandEditedRows() {
        val pendingId = pendingRow.candidateId
        val editedId = retainableRow.candidateId
        val incoming =
            ImportDecisionDraft(
                categoryId = CategoryId("category-incoming"),
                fundingAccountId = AccountId("asset-incoming"),
            )
        val kept = ImportDecisionDraft(categoryId = CategoryId("category-kept"))
        val base = overview(rows = listOf(pendingRow, retainableRow), drafts = mapOf(editedId to kept))
        val withToggles =
            base.copy(
                importReview =
                    base.importReview!!.copy(
                        selectedCandidateIds = setOf(pendingId, editedId),
                        userTouchedCandidateIds = setOf(pendingId, editedId),
                        userEditedDraftCandidateIds = setOf(editedId),
                    ),
            )

        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    withToggles,
                    P503UiEvent.ApplyImportPreviewPrefill(
                        inputRef = null,
                        drafts = mapOf(pendingId to incoming, editedId to incoming),
                    ),
                ),
            )

        val drafts = landed.importReview!!.decisionDrafts
        assertEquals(incoming, drafts[pendingId], "a mere selection toggle still receives the prefill")
        assertEquals(kept, drafts[editedId], "a hand-edited draft is never overwritten")
    }

    // ---- SubmitImportDuplicateReview / ImportDuplicateReviewResult (期间禁重复提交) ----

    @Test
    fun submitImportDuplicateReviewMarksTheDetailPendingAndAbsorbsDuplicates() {
        val state = detail()
        val submitted =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(state, P503UiEvent.SubmitImportDuplicateReview(ImportDuplicateReviewUiDecision.CONFIRMED_DUPLICATE, "user-reviewed")),
            )
        assertTrue(submitted.reviewPending)
        // 期间禁重复提交: a duplicate submit while in flight is absorbed.
        assertSame(submitted, reducer.reduce(submitted, P503UiEvent.SubmitImportDuplicateReview(ImportDuplicateReviewUiDecision.CONFIRMED_DISTINCT, "user-reviewed")))
    }

    @Test
    fun submitImportDuplicateReviewWithoutAReviewableTargetIsAbsorbed() {
        val noTarget = detail(candidateId = "candidate-pending", row = pendingRow, duplicates = ImportDuplicateReviewsResult.NoDuplicates)
        assertSame(noTarget, reducer.reduce(noTarget, P503UiEvent.SubmitImportDuplicateReview(ImportDuplicateReviewUiDecision.CONFIRMED_DUPLICATE, "user-reviewed")))
    }

    @Test
    fun importDuplicateReviewResultOnTheDetailClearsPendingAndRefreshesTheDuplicateState() {
        val state = detail(reviewPending = true)
        val refreshedRows = listOf(retainableRow)
        val freshDuplicates = ImportDuplicateReviewsResult.Reviews(emptyList())
        val freshDetail = detailResult(suspectedRow)
        val updated =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(
                    state,
                    P503UiEvent.ImportDuplicateReviewResult(acceptedReview(), ImportDuplicateReviewRefresh(ImportReviewRowsResult.Rows(refreshedRows), freshDetail, freshDuplicates)),
                ),
            )
        assertFalse(updated.reviewPending)
        assertSame(freshDuplicates, updated.duplicates)
        assertSame(freshDetail, updated.detail)
        assertNull(updated.notice)
        assertEquals(refreshedRows, updated.overview.importReview?.rows)
    }

    @Test
    fun importDuplicateReviewRejectionIsPresentedTypedOnTheDetail() {
        val state = detail(reviewPending = true)
        val rejection = ImportDuplicateReviewResult.Rejected(importReviewDiagnostic("SPINE_DUPLICATE_NOT_PENDING"))
        val updated =
            assertIs<P503AppState.ImportCandidateDetail>(
                reducer.reduce(state, P503UiEvent.ImportDuplicateReviewResult(rejection, ImportDuplicateReviewRefresh(ImportReviewRowsResult.Unavailable))),
            )
        assertFalse(updated.reviewPending)
        val notice = assertIs<ImportReviewNotice.ReviewRejected>(updated.notice)
        assertEquals("SPINE_DUPLICATE_NOT_PENDING", notice.code)
    }

    @Test
    fun importDuplicateReviewResultOnTheOverviewRefreshesTheListAfterTheDetailClosed() {
        val state = overview()
        val refreshedRows = listOf(retainableRow)
        val updated =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(state, P503UiEvent.ImportDuplicateReviewResult(acceptedReview(), ImportDuplicateReviewRefresh(ImportReviewRowsResult.Rows(refreshedRows)))),
            )
        assertEquals(refreshedRows, updated.importReview?.rows)
        // A typed rejection surfaces the banner instead (the fresh equal read replaces the rows,
        // a rejection writes nothing so the two lists are identical in practice).
        val rejected =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(state, P503UiEvent.ImportDuplicateReviewResult(ImportDuplicateReviewResult.Rejected(importReviewDiagnostic("SPINE_DUPLICATE_STALE_FINGERPRINT")), ImportDuplicateReviewRefresh(ImportReviewRowsResult.Rows(refreshedRows)))),
            )
        assertIs<ImportReviewNotice.ReviewRejected>(rejected.importReview?.notice)
    }

    // ---- P704D-SPEC-02: the UI-owned review-submit infrastructure failure ----

    @Test
    fun aUiOwnedReviewSubmitFailureClearsPendingSurfacesTheTypedBannerAndKeepsPayloads() {
        val state = detail(reviewPending = true)
        val failure = P503UiEvent.ImportDuplicateReviewResult(review = null, refresh = null, uiFailureCode = IMPORT_REVIEW_SUBMIT_UNAVAILABLE)
        val updated = assertIs<P503AppState.ImportCandidateDetail>(reducer.reduce(state, failure))
        // reviewPending clears (期间禁重复提交 is over — the action is retryable), the typed
        // banner lands, and the previous payloads all stay (F1 保留旧载荷； the core never
        // returned a verdict and the store's claim transaction rolled back — zero writes).
        assertFalse(updated.reviewPending)
        val notice = assertIs<ImportReviewNotice.ReviewSubmitFailed>(updated.notice)
        assertEquals(IMPORT_REVIEW_SUBMIT_UNAVAILABLE, notice.code)
        assertSame(state.detail, updated.detail)
        assertSame(state.duplicates, updated.duplicates)
        assertSame(state.overview.importReview?.rows, updated.overview.importReview?.rows)

        // The overview takes the same typed banner with the rows kept.
        val overviewSource = overview()
        val overviewFailure = reducer.reduce(overviewSource, failure)
        val overviewUpdated = assertIs<P503AppState.OverviewEmpty>(overviewFailure)
        assertIs<ImportReviewNotice.ReviewSubmitFailed>(overviewUpdated.importReview?.notice)
        assertSame(overviewSource.importReview?.rows, overviewUpdated.importReview?.rows)

        // Host contract: a verdict-less, failure-less event is a defensive no-op.
        val bare = P503UiEvent.ImportDuplicateReviewResult(review = null, refresh = null)
        assertSame(state, reducer.reduce(state, bare))
    }

    // ---- ImportFileIntakeResult / ImportReviewResult (F1: 失败条 + 保留上一清单) ----

    @Test
    fun intakeSuccessReplacesTheRowsAndTheSessionAndClosesAStaleGroupPage() {
        val stalePage = ImportDuplicateGroupDispositionPage("pick-handle-1", listOf(ImportDuplicateGroupItemState(ImportDuplicateGroupDispositionItem(ImportCandidateId("candidate-suspected"), ImportDuplicateCandidateId("duplicate-1"), "snapshot", "sha256:fixed-fingerprint-duplicate-1"))))
        val source = overview(session = acceptedSession("pick-handle-old")).let { P503AppState.OverviewEmpty(it.state, it.selectedTab, importReview = it.importReview?.copy(groupDisposition = stalePage)) }
        val freshRows = listOf(pendingRow, retainableRow)
        val updated =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(source, P503UiEvent.ImportFileIntakeResult(acceptedSession("pick-handle-1"), ImportReviewRowsResult.Rows(freshRows))),
            )
        val view = updated.importReview
        assertEquals("pick-handle-1", view?.lastIntakeSession?.inputRef)
        assertEquals(freshRows, view?.rows)
        assertNull(view?.notice)
        assertNull(view?.groupDisposition)
    }

    @Test
    fun typedIntakeFailureWithAFailedRereadKeepsThePreviousListAndSurfacesTheBanner() {
        val stalePage =
            ImportDuplicateGroupDispositionPage(
                "pick-handle-old",
                listOf(
                    ImportDuplicateGroupItemState(
                        ImportDuplicateGroupDispositionItem(
                            ImportCandidateId("candidate-suspected"),
                            ImportDuplicateCandidateId("duplicate-1"),
                            "snapshot",
                            "sha256:fixed-fingerprint-duplicate-1",
                        ),
                    ),
                ),
            )
        val source =
            overview().let {
                P503AppState.OverviewEmpty(it.state, it.selectedTab, importReview = it.importReview?.copy(groupDisposition = stalePage))
            }
        val failedSession =
            ImportIntakeSessionSummary(
                displayName = "ccb-bill.xls",
                inputRef = "pick-handle-2",
                outcome =
                    ImportIntakePipelineOutcome.ReadExceedsLimit(IMPORT_FILE_PICK_MAX_READ_BYTES + 1),
            )
        val updated =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(source, P503UiEvent.ImportFileIntakeResult(failedSession, ImportReviewRowsResult.Unavailable)),
            )
        val view = updated.importReview
        // 失败条 + 保留上一清单 — for THIS case only: the re-read itself came back Unavailable, so
        // there are no fresh rows to adopt; the previous list stays and the banner shows. (A failed
        // intake whose re-read DID answer replaces the list — see the test above.)
        assertSame(source.importReview?.rows, view?.rows)
        assertEquals("pick-handle-2", view?.lastIntakeSession?.inputRef)
        assertIs<ImportReviewNotice.IntakeFailed>(view?.notice)
        // P704C-SPEC-08: ANY intake result landing closes the open group page — the old handle's
        // page must not coexist with the new session summary even on a failed pipeline.
        assertNull(view?.groupDisposition)
    }

    /**
     * DEF-IMPORT-ENOSPC-CRASH-01 (D-276 item 2, ruling B): a mid-batch failure is NOT a zero-write
     * batch. The event's re-read rows carry every record the batch already committed, so they must
     * land even though the operation failed — otherwise the failure copy 「已成功的记录保留」 would
     * have no rows behind it. A selection whose row is gone is dropped with that row.
     */
    @Test
    fun aFailedIntakeStillAdoptsTheRereadRowsAndDropsOnlyTheVanishedSelection() {
        val source =
            overview(
                rows = listOf(pendingRow, retainableRow),
                selection = setOf(pendingRow.candidateId, retainableRow.candidateId),
            )
        // The abort's re-read list is the committed prefix: pendingRow survived, retainableRow is gone.
        val reread = ImportReviewRowsResult.Rows(listOf(pendingRow))
        val updated =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(source, P503UiEvent.ImportFileIntakeResult(storageUnavailableSession(), reread)),
            )
        val view = updated.importReview
        assertEquals(listOf(pendingRow), view?.rows, "the committed prefix must be visible on a failed intake")
        assertIs<ImportReviewNotice.IntakeFailed>(view?.notice)
        assertEquals(
            setOf(pendingRow.candidateId),
            view?.selectedCandidateIds,
            "a vanished row's selection must not survive the row",
        )
        assertNull(view?.groupDisposition)
    }

    @Test
    fun intakeSuccessWithAFailedListReReadKeepsTheRowsWithTheReadBanner() {
        val source = overview()
        val updated =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(source, P503UiEvent.ImportFileIntakeResult(acceptedSession(), ImportReviewRowsResult.Unavailable)),
            )
        val view = updated.importReview
        assertSame(source.importReview?.rows, view?.rows)
        assertEquals(ImportReviewNotice.ReviewReadFailed, view?.notice)
    }

    /**
     * P7-04 D-4 (B4 接治落地读有界; V-5): the landing re-read is ONE page, so the event carries
     * that page's keyset cursor and the reducer lands it together with the rows. This is the
     * 加载更多 resume point — without it the bounded landing would look like a complete list.
     */
    @Test
    fun anIntakeLandingLandsThePageAndItsCursorInOneEvent() {
        val source = overview(rows = listOf(pendingRow, retainableRow))
        val page = listOf(suspectedRow, incompleteRow)
        val updated =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    source,
                    P503UiEvent.ImportFileIntakeResult(
                        acceptedSession(),
                        ImportReviewRowsResult.Rows(page),
                        nextAfterCandidateId = "cursor-page-2",
                    ),
                ),
            )
        val view = updated.importReview
        assertEquals(page, view?.rows)
        assertEquals("cursor-page-2", view?.nextAfterCandidateId)
        // One event: the intake summary and the rows land together — the result line never waits for
        // a second read.
        assertEquals("pick-handle-1", view?.lastIntakeSession?.inputRef)
        assertNull(view?.notice)
    }

    /**
     * P7-04 D-4 (V-5; F1): a failed page read keeps BOTH the previous rows and the previous cursor.
     * Clearing the cursor would silently send 加载更多 back to page one over the same stale rows.
     */
    @Test
    fun aFailedIntakePageKeepsThePreviousRowsAndCursor() {
        val source =
            overview(rows = listOf(pendingRow, retainableRow), session = acceptedSession("pick-handle-old"))
                .let { it.copy(importReview = it.importReview?.copy(nextAfterCandidateId = "cursor-page-2")) }
        val updated =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(source, P503UiEvent.ImportFileIntakeResult(acceptedSession(), ImportReviewRowsResult.Unavailable)),
            )
        val view = updated.importReview
        assertSame(source.importReview?.rows, view?.rows)
        assertEquals("cursor-page-2", view?.nextAfterCandidateId)
        assertEquals(ImportReviewNotice.ReviewReadFailed, view?.notice)
    }

    /**
     * P7-04 D-4 (V-5): a FIRST-EVER failed landing (no rows, no cursor yet) still materializes the
     * projection so the typed failure banner has a place to live — never a bare empty list.
     */
    @Test
    fun aFirstEverFailedIntakePageStillRendersTheFailureBanner() {
        val updated =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    P503AppState.OverviewEmpty(emptyState),
                    P503UiEvent.ImportFileIntakeResult(acceptedSession(), ImportReviewRowsResult.Unavailable),
                ),
            )
        val view = updated.importReview
        assertEquals(emptyList<ImportReviewRow>(), view?.rows)
        assertNull(view?.nextAfterCandidateId, "no page was ever landed, so there is no cursor to keep")
        assertEquals(ImportReviewNotice.ReviewReadFailed, view?.notice)
        assertEquals("pick-handle-1", view?.lastIntakeSession?.inputRef)
    }

    // ---- D-322 count 驱动组入口 (spec `docs/specs/archive/2026-11-14-d322-count-driven-group-entry-design.md`) ----

    /**
     * D-322 D-2 (V-1): the landing's count lands UNCONDITIONALLY in BOTH page branches — the count
     * was read in the landing lease right after the intake committed, so it describes the NEW
     * session's committed state and is independent of the rows/cursor F1 retention. Here the
     * `Rows` branch lands the real value while replacing rows and cursor.
     */
    @Test
    fun anIntakeLandingLandsTheSessionCountOnTheRowsBranch() {
        val source = overview(rows = listOf(pendingRow, retainableRow))
        val updated =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    source,
                    P503UiEvent.ImportFileIntakeResult(
                        acceptedSession(),
                        ImportReviewRowsResult.Rows(listOf(suspectedRow, incompleteRow)),
                        nextAfterCandidateId = "cursor-page-2",
                        currentSessionDuplicateGroupCount = 3L,
                    ),
                ),
            )
        val view = updated.importReview
        assertEquals(3L, view?.currentSessionDuplicateGroupCount)
        assertEquals("pick-handle-1", view?.lastIntakeSession?.inputRef)
        assertNull(view?.notice)
    }

    /**
     * D-322 D-2 (V-1): the `Unavailable` page branch still lands the count — the branch governs
     * ONLY the rows/cursor F1 retention and never suppresses the count the caller read. The
     * previous session's count is not resurrected either: a new event with no reading lands null.
     */
    @Test
    fun anIntakeLandingLandsTheSessionCountOnTheUnavailableBranch() {
        val source =
            overview(rows = listOf(pendingRow, retainableRow), session = acceptedSession("pick-handle-old"))
                .let { it.copy(importReview = it.importReview?.copy(currentSessionDuplicateGroupCount = 7L)) }
        val updated =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    source,
                    P503UiEvent.ImportFileIntakeResult(
                        acceptedSession("pick-handle-2"),
                        ImportReviewRowsResult.Unavailable,
                        currentSessionDuplicateGroupCount = 3L,
                    ),
                ),
            )
        val view = updated.importReview
        assertEquals(3L, view?.currentSessionDuplicateGroupCount, "the count lands even on a failed page read")
        assertEquals("pick-handle-2", view?.lastIntakeSession?.inputRef, "the event describes the NEW session")
        assertSame(source.importReview?.rows, view?.rows)
        assertEquals(ImportReviewNotice.ReviewReadFailed, view?.notice)
    }

    /**
     * D-322 D-2 (V-4): a failed count read lands as null = "no reading" — it NEVER masquerades as
     * a zero (null ≠ 0), and the landing is UNCONDITIONAL: the event always describes the newest
     * session, so a null reading REPLACES the previous session's value (the old count is never
     * resurrected) and the gate falls back to the legacy loaded-rows enumeration instead of
     * reading the landing as "this session has no duplicate group".
     */
    @Test
    fun aFailedCountReadLandsNullAndNeverMasqueradesAsZero() {
        val source =
            overview(rows = listOf(pendingRow, retainableRow))
                .let { it.copy(importReview = it.importReview?.copy(currentSessionDuplicateGroupCount = 7L)) }
        val updated =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    source,
                    P503UiEvent.ImportFileIntakeResult(
                        acceptedSession(),
                        ImportReviewRowsResult.Rows(emptyList()),
                        currentSessionDuplicateGroupCount = null,
                    ),
                ),
            )
        assertNull(
            updated.importReview?.currentSessionDuplicateGroupCount,
            "the new session's null reading replaces the previous value — never resurrected, never read as zero",
        )
    }

    /**
     * D-322 D-2 (V-4): a REAL zero lands as zero — the SQL COUNT(*) true zero of a session without
     * a duplicate group — and does NOT collapse into the null fallback. The zero is what hides the
     * 整组标记为重复 entry for a group-less session.
     */
    @Test
    fun aRealZeroCountLandsAsZeroAndNotAsNull() {
        val source = overview(rows = listOf(pendingRow, retainableRow))
        val updated =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    source,
                    P503UiEvent.ImportFileIntakeResult(
                        acceptedSession(),
                        ImportReviewRowsResult.Rows(emptyList()),
                        currentSessionDuplicateGroupCount = 0L,
                    ),
                ),
            )
        assertEquals(0L, updated.importReview?.currentSessionDuplicateGroupCount)
    }

    /**
     * D-322 D-2 (V-3): append and refresh land through the existing `view.copy`, which preserves
     * the landed count untouched — a page append and a review-list refresh never drop it (and the
     * append branch never resurrects an old value: it keeps exactly what the newest landing wrote).
     */
    @Test
    fun appendAndRefreshPreserveTheLandedSessionCount() {
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    overview(rows = listOf(pendingRow)),
                    P503UiEvent.ImportFileIntakeResult(
                        acceptedSession(),
                        ImportReviewRowsResult.Rows(listOf(pendingRow)),
                        nextAfterCandidateId = "cursor-1",
                        currentSessionDuplicateGroupCount = 3L,
                    ),
                ),
            )
        assertEquals(3L, landed.importReview?.currentSessionDuplicateGroupCount)

        val appended =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    landed,
                    P503UiEvent.AppendImportReviewPage(
                        ImportReviewRowsPageResult.Page(listOf(retainableRow), nextAfterCandidateId = null),
                    ),
                ),
            )
        assertEquals(3L, appended.importReview?.currentSessionDuplicateGroupCount)

        val refreshed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    appended,
                    P503UiEvent.ImportReviewResult(
                        ImportReviewRowsResult.Rows(listOf(retainableRow)),
                        nextAfterCandidateId = "cursor-2",
                    ),
                ),
            )
        assertEquals(3L, refreshed.importReview?.currentSessionDuplicateGroupCount)
    }

    // ---- P8-04 i3b: the self-entry session display data landing (D-18/D-19/D-7/D-017) ----

    /**
     * One accepted self-entry record: a candidate id (the accepted branch's uniform carry), the
     * D-19 basis, the D-7 note and the D-017 prefill, each independently null-able per record.
     */
    private fun selfEntryRecord(
        ordinal: Int,
        candidateId: String,
        withPrefill: Boolean = true,
        withBasis: Boolean = true,
        noteText: String? = null,
        matchMethod: String? = "exact",
    ): ImportIntakeRecordSummary {
        val prefill =
            if (withPrefill) {
                SelfEntryPrefill(
                    categoryId = CategoryId("category-food"),
                    fundingAccountId = AccountId("acc-cash"),
                    fromAccountId = null,
                    toAccountId = null,
                )
            } else {
                null
            }
        val basis =
            if (withBasis) {
                SelfEntryMatchBasis(
                    categorySourceText = "餐饮",
                    categoryTargetName = if (withPrefill) "餐饮" else null,
                    categoryUnmatchedReason = if (withPrefill) null else "CATEGORY_NOT_FOUND",
                    fundingAccountSourceText = "现金",
                    fundingAccountTargetName = if (withPrefill) "现金" else null,
                    fundingAccountUnmatchedReason = if (withPrefill) null else "ACCOUNT_NOT_FOUND",
                    fromAccountSourceText = "",
                    fromAccountTargetName = null,
                    fromAccountUnmatchedReason = null,
                    toAccountSourceText = "",
                    toAccountTargetName = null,
                    toAccountUnmatchedReason = null,
                    unconsumedCategoryText = false,
                    categoryMatchMethod = matchMethod,
                )
            } else {
                null
            }
        return ImportIntakeRecordSummary(
            recordOrdinal = ordinal,
            disposition = ImportIntakeRecordDisposition.INTAKE_ACCEPTED,
            matchBasis = basis,
            candidateId = ImportCandidateId(candidateId),
            noteText = noteText,
            selfEntryPrefill = prefill,
        )
    }

    private fun selfEntrySession(
        vararg records: ImportIntakeRecordSummary,
        inputRef: String = "pick-handle-1",
    ): ImportIntakeSessionSummary =
        ImportIntakeSessionSummary(
            displayName = "synthetic-self-entry.xlsx",
            inputRef = inputRef,
            outcome =
                ImportIntakePipelineOutcome.Intaken(
                    ImportFileIntakeOutcome.Accepted(
                        records = records.toList(),
                        newCandidateIds = records.mapNotNull { it.candidateId },
                    ),
                ),
        )

    /** D-18/D-017: a landed prefill seeds the session decision drafts as INITIAL VALUES. */
    @Test
    fun aLandedSelfEntryPrefillSeedsTheDecisionDraft() {
        val source = overview(rows = listOf(pendingRow))
        val updated =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    source,
                    P503UiEvent.ImportFileIntakeResult(selfEntrySession(selfEntryRecord(0, "candidate-pending")), ImportReviewRowsResult.Rows(listOf(pendingRow))),
                ),
            )
        val view = updated.importReview
        val draft = view?.decisionDrafts?.get(ImportCandidateId("candidate-pending"))
        assertEquals(CategoryId("category-food"), draft?.categoryId)
        assertEquals(AccountId("acc-cash"), draft?.fundingAccountId)
        assertNull(draft?.fromAccountId)
        assertNull(draft?.toAccountId)
        // Only the four id slots prefill; the text fields stay empty (D-017: a draft, not a
        // decision — the amounts and the confirmation time remain the user's).
        assertEquals("", draft?.assetLegAmountText)
        assertEquals("", draft?.confirmedAtText)
    }

    /** D-19/D-7: the basis and the note land in their session-memory maps keyed by candidate. */
    @Test
    fun aLandedSelfEntryBasisAndNoteLandInTheSessionMaps() {
        val source = overview(rows = listOf(pendingRow))
        val updated =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    source,
                    P503UiEvent.ImportFileIntakeResult(
                        selfEntrySession(selfEntryRecord(0, "candidate-pending", noteText = "网上买菜")),
                        ImportReviewRowsResult.Rows(listOf(pendingRow)),
                    ),
                ),
            )
        val view = updated.importReview
        assertEquals("餐饮", view?.sessionMatchBases?.get(ImportCandidateId("candidate-pending"))?.categoryTargetName)
        assertEquals("exact", view?.sessionMatchBases?.get(ImportCandidateId("candidate-pending"))?.categoryMatchMethod)
        assertEquals("网上买菜", view?.sessionNotes?.get(ImportCandidateId("candidate-pending")))
    }

    /** D-017: a draft the user already edited is NEVER overwritten by a landed prefill. */
    @Test
    fun aLandedPrefillNeverOverwritesAnExistingUserDraft() {
        val userDraft = ImportDecisionDraft(categoryId = CategoryId("category-user-pick"), confirmedAtText = "2026-03-15 10:00")
        val source = overview(rows = listOf(pendingRow), drafts = mapOf(ImportCandidateId("candidate-pending") to userDraft))
        val updated =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    source,
                    P503UiEvent.ImportFileIntakeResult(selfEntrySession(selfEntryRecord(0, "candidate-pending")), ImportReviewRowsResult.Rows(listOf(pendingRow))),
                ),
            )
        assertEquals(userDraft, updated.importReview?.decisionDrafts?.get(ImportCandidateId("candidate-pending")))
    }

    /**
     * No prefill → no draft seeding (an unmatched row carries no prefill; every other format's
     * records carry neither prefill nor basis/note) — and the non-self-entry formats leave the
     * session maps empty.
     */
    @Test
    fun recordsWithoutPrefillOrCandidateIdSeedNothing() {
        val source = overview(rows = listOf(pendingRow, suspectedRow, retainableRow))
        // candidate-pending: a matched-failure self-entry row (basis only); candidate-suspected:
        // an accepted record of another format (no id → no seeding); candidate-retainable: not
        // in the session at all.
        val unmatchedSelfEntry = selfEntryRecord(0, "candidate-pending", withPrefill = false, matchMethod = null)
        val otherFormatRecord = ImportIntakeRecordSummary(1, ImportIntakeRecordDisposition.INTAKE_ACCEPTED)
        val updated =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    source,
                    P503UiEvent.ImportFileIntakeResult(selfEntrySession(unmatchedSelfEntry, otherFormatRecord), ImportReviewRowsResult.Rows(listOf(pendingRow, suspectedRow, retainableRow))),
                ),
            )
        val view = updated.importReview
        assertTrue(view?.decisionDrafts.isNullOrEmpty(), "no prefill anywhere → no draft seeded")
        val unmatchedBasis = view?.sessionMatchBases?.get(ImportCandidateId("candidate-pending"))
        assertEquals("CATEGORY_NOT_FOUND", unmatchedBasis?.categoryUnmatchedReason)
        assertTrue(view?.sessionNotes.isNullOrEmpty())
        // The other-format record carries no candidate id, so nothing is keyed for it.
        assertNull(view?.sessionMatchBases?.get(ImportCandidateId("candidate-suspected")))
        assertNull(view?.sessionNotes?.get(ImportCandidateId("candidate-retainable")))
    }

    /** A typed-failure landing (Rejected outcome) seeds nothing — the maps replace with empty. */
    @Test
    fun aFailedIntakeLandingSeedsNoSessionDisplayData() {
        val source = overview(rows = listOf(pendingRow))
        val failed =
            ImportIntakeSessionSummary(
                displayName = "synthetic-self-entry.xlsx",
                inputRef = "pick-handle-2",
                outcome = ImportIntakePipelineOutcome.ReadExceedsLimit(IMPORT_FILE_PICK_MAX_READ_BYTES + 1),
            )
        val updated =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(source, P503UiEvent.ImportFileIntakeResult(failed, ImportReviewRowsResult.Rows(listOf(pendingRow)))),
            )
        val view = updated.importReview
        assertTrue(view?.decisionDrafts.isNullOrEmpty())
        assertTrue(view?.sessionMatchBases.isNullOrEmpty())
        assertTrue(view?.sessionNotes.isNullOrEmpty())
    }

    /**
     * F-12 (评审 F-3 语义): a REPEATED landing of the same session never overwrites the
     * user's edited draft. The edit is PRE-SEEDED on the source state — the decision-field
     * event belongs to the detail state (the overview absorbs it, table 6.2a), so a draft
     * the user has touched arrives here as an existing decisionDrafts entry.
     */
    @Test
    fun aRepeatedLandingNeverOverwritesAUserEditedDraft() {
        val editedDraft = ImportDecisionDraft(categoryId = CategoryId("category-user-pick"))
        val source =
            overview(
                rows = listOf(pendingRow),
                drafts = mapOf(ImportCandidateId("candidate-pending") to editedDraft),
            )
        val firstLanding =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    source,
                    P503UiEvent.ImportFileIntakeResult(selfEntrySession(selfEntryRecord(0, "candidate-pending")), ImportReviewRowsResult.Rows(listOf(pendingRow))),
                ),
            )
        // The SAME landing event arrives again (an equivalent re-dispatch of the session).
        val reLanded =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    firstLanding,
                    P503UiEvent.ImportFileIntakeResult(selfEntrySession(selfEntryRecord(0, "candidate-pending")), ImportReviewRowsResult.Rows(listOf(pendingRow))),
                ),
            )
        val view = reLanded.importReview
        assertEquals(CategoryId("category-user-pick"), view?.decisionDrafts?.get(ImportCandidateId("candidate-pending"))?.categoryId)
        // The display maps refresh with the re-landed session's data (same session here).
        assertEquals("餐饮", view?.sessionMatchBases?.get(ImportCandidateId("candidate-pending"))?.categoryTargetName)
        assertNull(view?.sessionNotes?.get(ImportCandidateId("candidate-pending")))
    }

    /** F-12 (评审 F-4 语义): a NEW session REPLACES the display maps whole (most recent session). */
    @Test
    fun aNewSessionReplacesThePreviousSessionDisplayMaps() {
        val source = overview(rows = listOf(pendingRow, suspectedRow))
        val firstSession =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    source,
                    P503UiEvent.ImportFileIntakeResult(
                        selfEntrySession(selfEntryRecord(0, "candidate-pending", noteText = "旧会话备注"), inputRef = "pick-handle-old"),
                        ImportReviewRowsResult.Rows(listOf(pendingRow, suspectedRow)),
                    ),
                ),
            )
        assertEquals("旧会话备注", firstSession.importReview?.sessionNotes?.get(ImportCandidateId("candidate-pending")))
        // The new session's pick only carries candidate-suspected: the whole maps replace.
        val newSession =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    firstSession,
                    P503UiEvent.ImportFileIntakeResult(
                        selfEntrySession(selfEntryRecord(0, "candidate-suspected", noteText = "新会话备注"), inputRef = "pick-handle-new"),
                        ImportReviewRowsResult.Rows(listOf(pendingRow, suspectedRow)),
                    ),
                ),
            )
        val view = newSession.importReview
        assertEquals(listOf(ImportCandidateId("candidate-suspected")), view?.sessionMatchBases?.keys?.toList())
        assertEquals(listOf(ImportCandidateId("candidate-suspected")), view?.sessionNotes?.keys?.toList())
        assertEquals("新会话备注", view?.sessionNotes?.get(ImportCandidateId("candidate-suspected")))
        // The old session's candidate is gone from the maps (the KDoc's "most recent
        // session" semantics) — while its user decision draft survives (session memory,
        // never session-scoped).
        assertNull(view?.sessionMatchBases?.get(ImportCandidateId("candidate-pending")))
        assertNull(view?.sessionNotes?.get(ImportCandidateId("candidate-pending")))
        assertEquals(CategoryId("category-food"), view?.decisionDrafts?.get(ImportCandidateId("candidate-pending"))?.categoryId)
    }

    @Test
    fun reviewListSuccessReplacesTheRowsAndClearsTheBanner() {
        val source = overview(notice = ImportReviewNotice.ReviewReadFailed)
        val fresh = listOf(retainableRow)
        val updated = assertIs<P503AppState.OverviewEmpty>(reducer.reduce(source, P503UiEvent.ImportReviewResult(ImportReviewRowsResult.Rows(fresh))))
        assertEquals(fresh, updated.importReview?.rows)
        assertNull(updated.importReview?.notice)
    }

    @Test
    fun reviewListFailureKeepsThePreviousSuccessfulList() {
        val source = overview()
        val failed = assertIs<P503AppState.OverviewEmpty>(reducer.reduce(source, P503UiEvent.ImportReviewResult(ImportReviewRowsResult.Unavailable)))
        assertSame(source.importReview?.rows, failed.importReview?.rows)
        assertEquals(ImportReviewNotice.ReviewReadFailed, failed.importReview?.notice)
        // A first-ever failure still materializes the projection so the banner has a place to live.
        val firstEver = reducer.reduce(P503AppState.OverviewEmpty(emptyState), P503UiEvent.ImportReviewResult(ImportReviewRowsResult.Unavailable))
        val view = assertIs<P503AppState.OverviewEmpty>(firstEver).importReview
        assertEquals(ImportReviewNotice.ReviewReadFailed, view?.notice)
        assertEquals(emptyList(), view?.rows)
    }

    /** P704C-SPEC-06: a non-empty selection survives a successful review-list refresh. */
    @Test
    fun selectionSurvivesAReviewListSuccessRefresh() {
        val selected = setOf(ImportCandidateId("candidate-pending"), ImportCandidateId("candidate-retainable"))
        val source = overview(selection = selected)
        val refreshed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    source,
                    P503UiEvent.ImportReviewResult(ImportReviewRowsResult.Rows(listOf(pendingRow, suspectedRow, retainableRow))),
                ),
            )
        assertEquals(selected, refreshed.importReview?.selectedCandidateIds)
        assertEquals(listOf(pendingRow, suspectedRow, retainableRow), refreshed.importReview?.rows)
    }

    // ---- request-intent events: the reducer state is unchanged (host-action effects) ----

    @Test
    fun requestIntentAndChannelEventsLeaveTheReducerStateUnchangedEverywhere() {
        val events =
            listOf<P503UiEvent>(
                P503UiEvent.StartImportFilePick(ImportFormatId("wechat-xlsx")),
                P503UiEvent.RefreshImportReview,
                P503UiEvent.ImportFilePicked(PickedImportFile("synthetic-bill.csv", null) { BoundedFileRead.Bytes(ByteArray(0)) }),
                P503UiEvent.ImportFilePickCancelled,
                P503UiEvent.ImportFilePickFailed(ImportFilePickFailure.PICKER_LAUNCH_FAILED),
            )
        allStates().forEach { state ->
            events.forEach { event -> assertSame(state, reducer.reduce(state, event)) }
        }
    }

    // ---- group disposition lifecycle (P704SPEC-12 registered mechanism) ----

    @Test
    fun groupDispositionLifecycleOpensMarksAndCloses() {
        val source = overview(session = acceptedSession())
        val item = ImportDuplicateGroupDispositionItem(ImportCandidateId("candidate-suspected"), ImportDuplicateCandidateId("duplicate-1"), "{\"amount_minor\":3580}", "sha256:fixed-fingerprint-duplicate-1")
        val opened =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(source, P503UiEvent.StartImportDuplicateGroupDisposition("pick-handle-1", listOf(item), totalCount = 1)),
            )
        val page = opened.importReview?.groupDisposition
        assertEquals("pick-handle-1", page?.inputRef)
        assertNull(page?.items?.single()?.outcome)

        val outcome = ImportDuplicateGroupItemOutcome(ImportDuplicateCandidateId("duplicate-1"), ImportDuplicateGroupItemResult.Reviewed(ImportDuplicateStatus.CONFIRMED_DUPLICATE))
        val marked =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(opened, P503UiEvent.ImportDuplicateGroupDispositionResult(listOf(outcome), ImportReviewRowsResult.Rows(listOf(retainableRow)))),
            )
        // 可见部分成功: the item carries its verdict; the rows refresh.
        val markedPage = marked.importReview?.groupDisposition
        val markedOutcome = assertIs<ImportDuplicateGroupItemResult.Reviewed>(markedPage?.items?.single()?.outcome)
        assertEquals(ImportDuplicateStatus.CONFIRMED_DUPLICATE, markedOutcome.outcome)
        assertEquals(listOf(retainableRow), marked.importReview?.rows)

        val closed = assertIs<P503AppState.OverviewEmpty>(reducer.reduce(marked, P503UiEvent.CloseImportDuplicateGroupDisposition))
        assertNull(closed.importReview?.groupDisposition)
    }

    /**
     * D-333 landing decouple, outcomes hop: rows = null means "this event carries no rows" — the
     * previous rows are kept AND the notice is left untouched (never fabricated: only an
     * [ImportReviewRowsResult.Unavailable] payload may surface ReviewReadFailed). The verdicts
     * still land (可见部分成功, rig run 43707047398: outcomes were computed but invisible behind
     * the whole-list re-read).
     */
    @Test
    fun aNullRowsDispositionResultKeepsThePreviousRowsAndNoticeWhileLandingTheOutcomes() {
        val source = overview(session = acceptedSession(), notice = ImportReviewNotice.ReviewReadFailed)
        val item = ImportDuplicateGroupDispositionItem(ImportCandidateId("candidate-suspected"), ImportDuplicateCandidateId("duplicate-1"), "{\"amount_minor\":3580}", "sha256:fixed-fingerprint-duplicate-1")
        val opened =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(source, P503UiEvent.StartImportDuplicateGroupDisposition("pick-handle-1", listOf(item), totalCount = 1)),
            )
        val outcome = ImportDuplicateGroupItemOutcome(ImportDuplicateCandidateId("duplicate-1"), ImportDuplicateGroupItemResult.Reviewed(ImportDuplicateStatus.CONFIRMED_DUPLICATE))
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(opened, P503UiEvent.ImportDuplicateGroupDispositionResult(listOf(outcome), null)),
            )
        val page = landed.importReview?.groupDisposition
        val verdict = assertIs<ImportDuplicateGroupItemResult.Reviewed>(page?.items?.single()?.outcome)
        assertEquals(ImportDuplicateStatus.CONFIRMED_DUPLICATE, verdict.outcome)
        // rows = null keeps the previous rows exactly.
        assertEquals(source.importReview?.rows, landed.importReview?.rows)
        // rows = null never touches the notice — the pre-existing banner survives as-is.
        assertEquals(ImportReviewNotice.ReviewReadFailed, landed.importReview?.notice)
    }

    /**
     * D-333 landing decouple, rows hop: outcomes = emptyList() is the landing-only event by
     * convention — the firstOrNull merge matches nothing, so zero item verdicts are overwritten
     * (idempotent) while the fresh rows land and a previous banner clears (a Rows payload, F1).
     */
    @Test
    fun anEmptyOutcomesRowsLandingWritesOnlyTheRowsWithZeroOutcomeOverwrites() {
        val source = overview(session = acceptedSession(), notice = ImportReviewNotice.ReviewReadFailed)
        val item = ImportDuplicateGroupDispositionItem(ImportCandidateId("candidate-suspected"), ImportDuplicateCandidateId("duplicate-1"), "{\"amount_minor\":3580}", "sha256:fixed-fingerprint-duplicate-1")
        val opened =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(source, P503UiEvent.StartImportDuplicateGroupDisposition("pick-handle-1", listOf(item), totalCount = 1)),
            )
        // Give the item a verdict first (the outcomes hop has landed).
        val reviewed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(opened, P503UiEvent.ImportDuplicateGroupDispositionResult(listOf(ImportDuplicateGroupItemOutcome(ImportDuplicateCandidateId("duplicate-1"), ImportDuplicateGroupItemResult.Reviewed(ImportDuplicateStatus.CONFIRMED_DUPLICATE))), null)),
            )
        // The rows hop: fresh rows, no outcomes.
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(reviewed, P503UiEvent.ImportDuplicateGroupDispositionResult(emptyList(), ImportReviewRowsResult.Rows(listOf(retainableRow)))),
            )
        // The verdict survives untouched.
        val verdict =
            assertIs<ImportDuplicateGroupItemResult.Reviewed>(
                landed
                    .importReview
                    ?.groupDisposition
                    ?.items
                    ?.single()
                    ?.outcome,
            )
        assertEquals(ImportDuplicateStatus.CONFIRMED_DUPLICATE, verdict.outcome)
        // The rows land and the banner clears (a Rows payload, F1 unchanged).
        assertEquals(listOf(retainableRow), landed.importReview?.rows)
        assertNull(landed.importReview?.notice)
    }

    /**
     * Regression pin (pre-D-333 F1 semantics, unchanged): rows = Unavailable keeps the previous
     * rows AND surfaces the typed ReviewReadFailed banner — the Unavailable branch is distinct
     * from the D-333 null carrier, which never fabricates a notice.
     */
    @Test
    fun anUnavailableRowsDispositionResultKeepsTheRowsAndSurfacesReviewReadFailed() {
        val source = overview(session = acceptedSession())
        val item = ImportDuplicateGroupDispositionItem(ImportCandidateId("candidate-suspected"), ImportDuplicateCandidateId("duplicate-1"), "{\"amount_minor\":3580}", "sha256:fixed-fingerprint-duplicate-1")
        val opened =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(source, P503UiEvent.StartImportDuplicateGroupDisposition("pick-handle-1", listOf(item), totalCount = 1)),
            )
        val outcome = ImportDuplicateGroupItemOutcome(ImportDuplicateCandidateId("duplicate-1"), ImportDuplicateGroupItemResult.Reviewed(ImportDuplicateStatus.CONFIRMED_DUPLICATE))
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(opened, P503UiEvent.ImportDuplicateGroupDispositionResult(listOf(outcome), ImportReviewRowsResult.Unavailable)),
            )
        // F1: the previous rows are preserved and the banner is raised.
        assertEquals(source.importReview?.rows, landed.importReview?.rows)
        assertEquals(ImportReviewNotice.ReviewReadFailed, landed.importReview?.notice)
        // The verdict still lands (可见部分成功 is independent of the row-read outcome).
        val verdict =
            assertIs<ImportDuplicateGroupItemResult.Reviewed>(
                landed
                    .importReview
                    ?.groupDisposition
                    ?.items
                    ?.single()
                    ?.outcome,
            )
        assertEquals(ImportDuplicateStatus.CONFIRMED_DUPLICATE, verdict.outcome)
    }

    @Test
    fun groupDispositionEventsWithoutAProjectionOrPageAreAbsorbed() {
        val bare = P503AppState.OverviewEmpty(emptyState)
        assertSame(bare, reducer.reduce(bare, P503UiEvent.StartImportDuplicateGroupDisposition("pick-handle-1", emptyList(), totalCount = 0)))
        assertSame(bare, reducer.reduce(bare, P503UiEvent.CloseImportDuplicateGroupDisposition))
        // P7-05: the enumeration progress events are absorbed without a projection (a bare
        // overview must not materialize one for a progress marker).
        assertSame(bare, reducer.reduce(bare, P503UiEvent.ImportGroupEnumerationStarted))
        assertSame(bare, reducer.reduce(bare, P503UiEvent.ImportGroupEnumerationCompleted))
        val withoutPage = overview(session = acceptedSession())
        assertSame(withoutPage, reducer.reduce(withoutPage, P503UiEvent.ImportDuplicateGroupDispositionResult(emptyList(), ImportReviewRowsResult.Unavailable)))
    }

    // ---- B6 group-card paging: ImportGroupEnumerationPageLanded append semantics (D-280) ----

    @Test
    fun theFirstWindowLandsWithSequentialOrdinalsAndTheWholeGroupTotal() {
        val source = overview(session = acceptedSession())
        val firstWindow = listOf(groupItem("duplicate-1"), groupItem("duplicate-2"), groupItem("duplicate-3"))
        val opened =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(source, P503UiEvent.StartImportDuplicateGroupDisposition("pick-handle-1", firstWindow, totalCount = 20_001)),
            )
        val page = opened.importReview?.groupDisposition
        assertEquals("pick-handle-1", page?.inputRef)
        assertEquals(listOf(1, 2, 3), page?.items?.map { it.ordinal })
        assertEquals(firstWindow, page?.items?.map { it.item })
        // The header count is the count query's whole-group total — never the landed window size
        // (P704GP-ACC-COUNT-01 at the reducer level): 20,001 stored data rows vs 3 landed items.
        assertEquals(20_001, page?.totalCount)
        assertEquals(3, page?.items?.size)
    }

    @Test
    fun aContinuationPageAppendsToThePrefixAndKeepsTheWholeGroupTotal() {
        // The host's first window of a 20,001-item group, then one continuation page.
        val source = overview(session = acceptedSession())
        val opened =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(source, P503UiEvent.StartImportDuplicateGroupDisposition("pick-handle-1", listOf(groupItem("duplicate-1"), groupItem("duplicate-2"), groupItem("duplicate-3")), totalCount = 20_001)),
            )
        val appended =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(opened, P503UiEvent.ImportGroupEnumerationPageLanded("pick-handle-1", listOf(groupItem("duplicate-4"), groupItem("duplicate-5")), firstOrdinal = 4)),
            )
        val page = appended.importReview?.groupDisposition
        // Same session handle, prefix preserved, the page appended after it.
        assertEquals("pick-handle-1", page?.inputRef)
        assertEquals(listOf("duplicate-1", "duplicate-2", "duplicate-3", "duplicate-4", "duplicate-5"), page?.items?.map { it.item.duplicateCandidateId.value })
        // The whole-group ordinals continue 1..5 across the window boundary.
        assertEquals(listOf(1, 2, 3, 4, 5), page?.items?.map { it.ordinal })
        // The total is NOT recomputed from the landed items (the count query owns it).
        assertEquals(20_001, page?.totalCount)
    }

    /**
     * P704GP-ACC-COUNT-01 (the header N = the whole-group total, head and tail alike): through a
     * whole round of page landings the total stays the count query's value — strictly larger than
     * the landed prefix while pages are still in flight — and only equals `items.size` once the
     * last page has landed. A reducer that wrote `totalCount = page.items.size` at the start or at
     * any landing turns the intermediate `(size, totalCount)` pairs red (2/5, then 4/5); one that
     * dropped or duplicated a landed item turns the final equality red.
     */
    @Test
    fun theWholeGroupTotalOvershootsTheLandedPrefixUntilTheLastPageLands() {
        val source = overview(session = acceptedSession())
        val firstWindow = listOf(groupItem("duplicate-1"), groupItem("duplicate-2"))
        val opened =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(source, P503UiEvent.StartImportDuplicateGroupDisposition("pick-handle-1", firstWindow, totalCount = 5)),
            )
        // Intermediate: the card is open on a 2-item prefix of a 5-item group — the prefix is
        // still short of the total, which the count query alone supplies.
        val head = opened.importReview?.groupDisposition
        assertEquals(2, head?.items?.size)
        assertEquals(5, head?.totalCount)

        val second =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(opened, P503UiEvent.ImportGroupEnumerationPageLanded("pick-handle-1", listOf(groupItem("duplicate-3"), groupItem("duplicate-4")), firstOrdinal = 3)),
            )
        // Still intermediate: 4 landed, the total untouched.
        val middle = second.importReview?.groupDisposition
        assertEquals(4, middle?.items?.size)
        assertEquals(5, middle?.totalCount)

        val last =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(second, P503UiEvent.ImportGroupEnumerationPageLanded("pick-handle-1", listOf(groupItem("duplicate-5")), firstOrdinal = 5)),
            )
        // Tail: the count and the landed list agree exactly (the spec's COUNT-01 criterion).
        val page = last.importReview?.groupDisposition
        assertEquals(5, page?.items?.size)
        assertEquals(page?.items?.size, page?.totalCount)
        assertEquals(listOf(1, 2, 3, 4, 5), page?.items?.map { it.ordinal })
    }

    /**
     * P704GP-ACC-COUNT-01 at the registered 20k magnitude (`P704GP-D-PERF-01` uses
     * `itemCount=20001`): landing the whole group as 101 keyset pages of 200 (the last page holds
     * the remaining 1) keeps the total and the ordinal bookkeeping exact end to end. The fixture is
     * built by a range comprehension, not literal lines, and every assertion is a computed invariant
     * rather than a re-statement:
     * - the total stays the count query's 20,001 through every intermediate page (a reducer writing
     *   `totalCount = items.size` per landing fails at the first page, where 200 != 20,001);
     * - the final landed list is exactly 20,001 items in landing order (a dropped, duplicated or
     *   reordered append fails the id sequence);
     * - the ordinals are exactly 1..20,001 (a per-landing ordinal restart, or an ordinal derived
     *   from a page-local index instead of `firstOrdinal`, fails);
     * - `totalCount == items.size` only at the tail — that is COUNT-01's criterion.
     * The reduce count is O(pages), but each append re-copies the grown prefix (`page.items +
     * landed`), so the run is O(pages²·pageSize) reference copies (~1 M here, well under a second):
     * a scale correctness pin, not a timing benchmark.
     */
    @Test
    fun landingOneHundredAndOnePagesKeepsTheTotalAndOrdinalsExactAtTwentyThousandItems() {
        val pageSize = 200
        val total = 20_001
        val pageCount = (total + pageSize - 1) / pageSize

        fun duplicateId(index: Int): String = "dup-" + index.toString().padStart(5, '0')

        fun pageItems(page: Int): List<ImportDuplicateGroupDispositionItem> {
            val first = page * pageSize
            val last = minOf(first + pageSize, total)
            return (first until last).map { index -> groupItem(duplicateId(index)) }
        }

        var state: P503AppState.OverviewEmpty =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(overview(session = acceptedSession()), P503UiEvent.StartImportDuplicateGroupDisposition("pick-handle-1", pageItems(0), totalCount = total)),
            )
        val firstPage = state.importReview?.groupDisposition
        assertEquals(pageSize, firstPage?.items?.size)
        assertEquals(total, firstPage?.totalCount)

        for (page in 1 until pageCount) {
            val landed = pageItems(page)
            state =
                assertIs<P503AppState.OverviewEmpty>(
                    reducer.reduce(state, P503UiEvent.ImportGroupEnumerationPageLanded("pick-handle-1", landed, firstOrdinal = page * pageSize + 1)),
                )
            val landedSoFar = state.importReview?.groupDisposition
            // Intermediate invariant: the total never moves, and the prefix grows by exactly one
            // page (short of the total until the final page) — an exact pair, so a recomputed
            // total or a lost/duplicated append fails here and not only at the tail.
            assertEquals(total, landedSoFar?.totalCount)
            assertEquals(minOf((page + 1) * pageSize, total), landedSoFar?.items?.size)
        }

        val page = state.importReview?.groupDisposition
        // COUNT-01's tail criterion, verbatim: the disclosed count equals the final landed
        // `items.size`. The size check below is the independent half — it fails on item loss.
        assertEquals(page?.items?.size, page?.totalCount)
        assertEquals(total, page?.items?.size)
        // The whole-group ordinals are exactly 1..20,001 — no restart, no page-local offset.
        assertEquals((1..total).toList(), page?.items?.map { it.ordinal })
        // Landing order preserved across all 101 page boundaries; the distinct id list also proves
        // no item was dropped or duplicated by the append.
        assertEquals(
            (0 until total).map { duplicateId(it) },
            page?.items?.map { it.item.duplicateCandidateId.value },
        )
    }

    @Test
    fun aLandedPageKeepsItsLandingOrderAfterTheExistingPrefix() {
        // P704GP-ACC-ORDER-01 at the reducer level: the landed page's items appear after the
        // existing prefix in landing order — keyset order is never re-sorted or interleaved.
        // The fixture is deliberately NOT lexicographically ascending: the landed prefix runs
        // duplicate-d, duplicate-c and the continuation page lands duplicate-b, duplicate-a. A
        // regression that sorts the accumulated list (`.sortedBy { it.duplicateCandidateId }`) or
        // re-orders by list index would produce a, b, c, d and fail the literal below; with an
        // already-ascending fixture that regression would be invisible.
        val opened =
            overviewWithOpenGroup(
                items = listOf(landedItem("duplicate-d", 1), landedItem("duplicate-c", 2)),
                totalCount = 4,
            )
        val appended =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(opened, P503UiEvent.ImportGroupEnumerationPageLanded("pick-handle-1", listOf(groupItem("duplicate-b"), groupItem("duplicate-a")), firstOrdinal = 3)),
            )
        val landed = appended.importReview?.groupDisposition
        assertEquals(
            listOf("duplicate-d", "duplicate-c", "duplicate-b", "duplicate-a"),
            landed?.items?.map { it.item.duplicateCandidateId.value },
        )
        // The whole-group ordinals follow the same landing order 1..4 — an ordinal re-derived
        // from a re-sorted position would disagree with the ids above.
        assertEquals(listOf(1, 2, 3, 4), landed?.items?.map { it.ordinal })
    }

    @Test
    fun aPageLandedForADifferentInputRefIsAbsorbed() {
        val opened = overviewWithOpenGroup(items = listOf(landedItem("duplicate-1", 1), landedItem("duplicate-2", 2)), totalCount = 3)
        // The same-inputRef gate: another session's page must not leak into the open card.
        assertSame(
            opened,
            reducer.reduce(opened, P503UiEvent.ImportGroupEnumerationPageLanded("pick-handle-other", listOf(groupItem("duplicate-9")), firstOrdinal = 3)),
        )
    }

    @Test
    fun aPageLandedAfterTheCardClosedIsAbsorbedAndDoesNotReopenIt() {
        val opened = overviewWithOpenGroup(items = listOf(landedItem("duplicate-1", 1)), totalCount = 2)
        val closed = assertIs<P503AppState.OverviewEmpty>(reducer.reduce(opened, P503UiEvent.CloseImportDuplicateGroupDisposition))
        assertNull(closed.importReview?.groupDisposition)
        // A late landing for the closed card's own inputRef is still absorbed (stale-landing
        // discipline: the generation gate closes the round host-side, mirrored here) — the
        // assertSame already proves the card was not reopened.
        assertSame(
            closed,
            reducer.reduce(closed, P503UiEvent.ImportGroupEnumerationPageLanded("pick-handle-1", listOf(groupItem("duplicate-2")), firstOrdinal = 2)),
        )
    }

    @Test
    fun aPageLandedWithoutAProjectionOrAnOpenCardIsAbsorbed() {
        val bare = P503AppState.OverviewEmpty(emptyState)
        assertSame(bare, reducer.reduce(bare, P503UiEvent.ImportGroupEnumerationPageLanded("pick-handle-1", listOf(groupItem("duplicate-1")), firstOrdinal = 1)))
        // A projection without an open card must not materialize one for a landing page.
        val withoutPage = overview(session = acceptedSession())
        assertSame(withoutPage, reducer.reduce(withoutPage, P503UiEvent.ImportGroupEnumerationPageLanded("pick-handle-1", listOf(groupItem("duplicate-1")), firstOrdinal = 1)))
    }

    @Test
    fun landingPagesAssignTheEventsWholeGroupOrdinalsRatherThanTheListIndex() {
        val opened = overviewWithOpenGroup(items = listOf(landedItem("duplicate-1", 1), landedItem("duplicate-2", 2)), totalCount = 1_003)
        // firstOrdinal is deliberately far from the landed prefix size (2): the reducer must
        // take the event's whole-group position, never re-derive it from the list index.
        val appended =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(opened, P503UiEvent.ImportGroupEnumerationPageLanded("pick-handle-1", listOf(groupItem("duplicate-3"), groupItem("duplicate-4")), firstOrdinal = 1_001)),
            )
        val page = appended.importReview?.groupDisposition
        assertEquals(listOf(1, 2, 1_001, 1_002), page?.items?.map { it.ordinal })
    }

    // ---- P7-05 enumeration progress events (session-level batch read in-flight marker) ----

    @Test
    fun enumerationProgressEventsSetAndClearTheInProgressMarkerOnTheOverview() {
        val source = overview(session = acceptedSession())
        assertEquals(false, source.importReview?.groupEnumerationInProgress)
        val started =
            assertIs<P503AppState.OverviewEmpty>(reducer.reduce(source, P503UiEvent.ImportGroupEnumerationStarted))
        assertEquals(true, started.importReview?.groupEnumerationInProgress)
        // The marker survives unrelated overview events while the enumeration runs.
        val stillInProgress =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(started, P503UiEvent.RefreshImportReview),
            )
        assertEquals(true, stillInProgress.importReview?.groupEnumerationInProgress)
        // Completed clears it (the host dispatches it on every outcome — Ready or ReadFailed).
        val completed =
            assertIs<P503AppState.OverviewEmpty>(reducer.reduce(stillInProgress, P503UiEvent.ImportGroupEnumerationCompleted))
        assertEquals(false, completed.importReview?.groupEnumerationInProgress)
    }

    @Test
    fun enumerationProgressEventsAreAbsorbedOutsideTheOverview() {
        val states = everyStateExcept(overview())
        states.forEach { state ->
            assertSame(state, reducer.reduce(state, P503UiEvent.ImportGroupEnumerationStarted))
            assertSame(state, reducer.reduce(state, P503UiEvent.ImportGroupEnumerationCompleted))
        }
    }

    /**
     * P704C-QUAL-01/SPEC-03 re-run idempotency: a Reviewed item verdict is never overwritten —
     * the host loop never re-submits a Reviewed item, and even a spurious late Rejected outcome
     * for it (exactly what the core produces for an already-disposed item) cannot relabel it
     * 失败； a still-pending or previously-Rejected item takes the fresh verdict.
     */
    @Test
    fun aGroupReRunResultNeverOverwritesAReviewedItemVerdict() {
        val source = overview(session = acceptedSession())
        val itemOne =
            ImportDuplicateGroupDispositionItem(
                ImportCandidateId("candidate-suspected"),
                ImportDuplicateCandidateId("duplicate-1"),
                "{\"amount_minor\":3580}",
                "sha256:fixed-fingerprint-duplicate-1",
            )
        val itemTwo = itemOne.copy(duplicateCandidateId = ImportDuplicateCandidateId("duplicate-2"), expectedComparisonFingerprint = "sha256:fixed-fingerprint-duplicate-2")
        val opened =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(source, P503UiEvent.StartImportDuplicateGroupDisposition("pick-handle-1", listOf(itemOne, itemTwo), totalCount = 2)),
            )
        // First run: duplicate-1 reviewed, duplicate-2 typed-rejected.
        val first =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    opened,
                    P503UiEvent.ImportDuplicateGroupDispositionResult(
                        listOf(
                            ImportDuplicateGroupItemOutcome(ImportDuplicateCandidateId("duplicate-1"), ImportDuplicateGroupItemResult.Reviewed(ImportDuplicateStatus.CONFIRMED_DUPLICATE)),
                            ImportDuplicateGroupItemOutcome(ImportDuplicateCandidateId("duplicate-2"), ImportDuplicateGroupItemResult.Rejected("SPINE_DUPLICATE_NOT_PENDING")),
                        ),
                        ImportReviewRowsResult.Rows(listOf(retainableRow)),
                    ),
                ),
            )
        val firstPage = first.importReview?.groupDisposition
        val firstItems = firstPage?.items.orEmpty()
        assertIs<ImportDuplicateGroupItemResult.Reviewed>(firstItems[0].outcome)
        assertIs<ImportDuplicateGroupItemResult.Rejected>(firstItems[1].outcome)

        // Re-run: only duplicate-2 is re-attempted; the spurious late rejection for the already
        // reviewed duplicate-1 must not overwrite its true verdict.
        val second =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    first,
                    P503UiEvent.ImportDuplicateGroupDispositionResult(
                        listOf(
                            ImportDuplicateGroupItemOutcome(ImportDuplicateCandidateId("duplicate-1"), ImportDuplicateGroupItemResult.Rejected("SPINE_DUPLICATE_NOT_PENDING")),
                            ImportDuplicateGroupItemOutcome(ImportDuplicateCandidateId("duplicate-2"), ImportDuplicateGroupItemResult.Reviewed(ImportDuplicateStatus.CONFIRMED_DUPLICATE)),
                        ),
                        ImportReviewRowsResult.Rows(listOf(retainableRow)),
                    ),
                ),
            )
        val secondPage = second.importReview?.groupDisposition
        val secondItems = secondPage?.items.orEmpty()
        val kept = assertIs<ImportDuplicateGroupItemResult.Reviewed>(secondItems[0].outcome)
        assertEquals(ImportDuplicateStatus.CONFIRMED_DUPLICATE, kept.outcome)
        val retried = assertIs<ImportDuplicateGroupItemResult.Reviewed>(secondItems[1].outcome)
        assertEquals(ImportDuplicateStatus.CONFIRMED_DUPLICATE, retried.outcome)
    }

    // ---- absorbed columns (table 6.2a: every new event absorbed outside its effect states) ----

    @Test
    fun intakeAndListResultEventsAreAbsorbedOutsideTheOverview() {
        val states = everyStateExcept(overview())
        states.forEach { state ->
            assertSame(state, reducer.reduce(state, P503UiEvent.ImportFileIntakeResult(acceptedSession(), ImportReviewRowsResult.Rows(emptyList()))))
            assertSame(state, reducer.reduce(state, P503UiEvent.ImportReviewResult(ImportReviewRowsResult.Rows(emptyList()))))
        }
    }

    @Test
    fun selectImportCandidateIsAbsorbedOutsideTheOverview() {
        // A1: Step 3 的「去候选补全」 also enters the detail from ImportBatchConfirm.
        val states = everyStateExcept(overview(), P503AppState.ImportBatchConfirm(overview()))
        states.forEach { state ->
            assertSame(state, reducer.reduce(state, P503UiEvent.SelectImportCandidate(ImportCandidateId("candidate-pending"), detailResult(pendingRow), ImportDuplicateReviewsResult.NoDuplicates)))
        }
    }

    @Test
    fun closeDetailAndFormEventsAreAbsorbedOutsideTheDetail() {
        val detailState = detail()
        val states = everyStateExcept(detailState)
        states.forEach { state ->
            assertSame(state, reducer.reduce(state, P503UiEvent.CloseImportCandidateDetail))
            assertSame(state, reducer.reduce(state, P503UiEvent.UpdateImportDecisionField(ImportDecisionFieldUpdate.Category(CategoryId("category-food")))))
            assertSame(state, reducer.reduce(state, P503UiEvent.SubmitImportDuplicateReview(ImportDuplicateReviewUiDecision.CONFIRMED_DUPLICATE, "user-reviewed")))
        }
    }

    @Test
    fun selectionTogglesOfNonSelectableCandidatesAreAbsorbedEverywhere() {
        // 先审后勾门: the suspected row's id absorbs in every state (the gate has no live targets).
        val states = allStates().filterNot { it is P503AppState.OverviewEmpty && it.importReview != null }
        states.forEach { state ->
            assertSame(state, reducer.reduce(state, P503UiEvent.ToggleImportCandidateSelection(ImportCandidateId("candidate-suspected"))))
        }
    }

    @Test
    fun reviewResultEventsAreAbsorbedOutsideOverviewAndDetail() {
        val states = everyStateExcept(overview(), detail())
        states.forEach { state ->
            assertSame(state, reducer.reduce(state, P503UiEvent.ImportDuplicateReviewResult(acceptedReview(), ImportDuplicateReviewRefresh(ImportReviewRowsResult.Unavailable))))
        }
    }

    @Test
    fun groupDispositionEventsAreAbsorbedOutsideTheOverview() {
        val item = ImportDuplicateGroupDispositionItem(ImportCandidateId("candidate-suspected"), ImportDuplicateCandidateId("duplicate-1"), "snapshot", "sha256:fixed-fingerprint-duplicate-1")
        val states = everyStateExcept(overview())
        states.forEach { state ->
            assertSame(state, reducer.reduce(state, P503UiEvent.StartImportDuplicateGroupDisposition("pick-handle-1", listOf(item), totalCount = 1)))
            assertSame(state, reducer.reduce(state, P503UiEvent.ImportDuplicateGroupDispositionResult(emptyList(), ImportReviewRowsResult.Unavailable)))
            assertSame(state, reducer.reduce(state, P503UiEvent.CloseImportDuplicateGroupDisposition))
            assertSame(state, reducer.reduce(state, P503UiEvent.ImportGroupEnumerationPageLanded("pick-handle-1", listOf(item), 1)))
        }
    }

    /**
     * The paged-enumeration landing is absorbed on every state this fixture enumerates outside the
     * overview: the reducer returns the SAME instance, so a landing can neither switch the machine
     * nor reopen a card. (The bare OverviewEmpty and the no-open-card overview absorb it too —
     * `aPageLandedWithoutAProjectionOrAnOpenCardIsAbsorbed`.)
     *
     * Scope note: `allStates()` enumerates a representative set, not the full sealed hierarchy. The
     * un-enumerated surfaces are absorbed structurally — each `P503Reducer` arm for this event
     * falls through to its own `else ->`/absorb arm, which returns the receiver unchanged — but
     * this test does not claim to cover them. It proves state-machine absorption; it does NOT test
     * P704GP-ACC-FAIL-01 (a typed page failure must abort the whole round with zero landing), which
     * lives host-side.
     */
    @Test
    fun groupEnumerationPageLandedIsAbsorbedOutsideTheOverviewForEveryStateThisFixtureEnumerates() {
        allStates().filterNot { it is P503AppState.OverviewEmpty }.forEach { state ->
            assertSame(
                state,
                reducer.reduce(state, P503UiEvent.ImportGroupEnumerationPageLanded("pick-handle-1", listOf(groupItem("duplicate-1")), firstOrdinal = 1)),
            )
        }
    }

    // ---- pre-existing events on the new state: absorbed except Exit (§6.2/6.3) ----
    @Test
    fun preExistingEventsAreAbsorbedOnTheImportDetail() {
        val state = detail()
        val events =
            listOf(
                P503UiEvent.StartNewExpense,
                P503UiEvent.Confirm,
                P503UiEvent.Cancel,
                P503UiEvent.Continue(RequestId("request-2")),
                P503UiEvent.SelectTab(P503Tab.HOME),
                P503UiEvent.RetryRefresh,
                P503UiEvent.RetrySubmission,
                P503UiEvent.RefreshResult(emptyState),
                P503UiEvent.RefreshFailed(),
                P503UiEvent.SelectTransaction(TransactionId("tx-1"), TransactionDetailResult.NotFound),
                P503UiEvent.SelectMonth(kotlinx.datetime.YearMonth(2026, 3)),
                P503UiEvent.MonthlyActivityResult(MonthlyActivityResult.Unavailable, emptyList()),
                P503UiEvent.TogglePin(EntryPinTarget.AccountTarget(ledgerId, AccountId("asset-payment-local")), pinned = true),
            )
        for (event in events) {
            assertSame(state, reducer.reduce(state, event))
        }
    }

    // ---- locked ISE behavior (G-B: unlisted combinations stay programming errors) ----

    @Test
    fun exitStaysIllegalStateOnTheNewDetailState() {
        // Spec section 6.3 (P7-02 §6.2b): `Exit` is not absorbed by the new state either.
        assertFailsWith<IllegalStateException> { reducer.reduce(detail(), P503UiEvent.Exit) }
    }

    @Test
    fun backOnTheImportSurfaceFollowsTheShellRouteAndTheFloorStaysIllegal() {
        // P8-00 shell (D-301): Back on the import surface closes the surface (the new designed
        // effect, table 6.2a); the overview ROOT floor stays the unhandled ISE — Back on
        // HOME/ANALYSIS without a surface is still unlisted (no ISE reversal anywhere).
        val closed = assertIs<P503AppState.OverviewEmpty>(reducer.reduce(overview(), P503UiEvent.Back))
        assertFalse(closed.importSurface)
        assertFailsWith<IllegalStateException> { reducer.reduce(closed, P503UiEvent.Back) }
        // The pre-existing locked path is untouched.
        assertFailsWith<IllegalStateException> { reducer.reduce(overview(), P503UiEvent.RetryRefresh) }
    }
}

private fun importReviewDiagnostic(code: String): com.unifiedledger.application.ImportDiagnostic =
    com.unifiedledger.application.ImportDiagnosticRecord(
        code = code,
        severity = "conflict",
        scope = "request",
        location = com.unifiedledger.application.ImportDiagnosticLocation(null, null, ImportRequestId("request-review-1"), null),
    )
