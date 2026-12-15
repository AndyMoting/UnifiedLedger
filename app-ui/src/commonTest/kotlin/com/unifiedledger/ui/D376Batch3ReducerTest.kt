package com.unifiedledger.ui

import com.unifiedledger.application.ImportAccountLinkSummary
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportReceipt
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * D-376 batch 3: the pure reducer transitions of the HIG three-step import. Every event here is
 * an OverviewEmpty-only transition; the absorbed columns live in the existing
 * [P503ImportReviewReducerTest], so this file pins the designed effects: the OnlyExpenseAndIncome
 * pruning, the account-link landing, the CreateAccount preparation, the Back unwinding, the
 * completion dismissal/acknowledgement and the latest-month landing.
 */
class D376Batch3ReducerTest {
    private val ledgerId = LedgerId("ledger-local-test")
    private val cny = CurrencyUnit("CNY", 2)
    private val parseAmount = ParseManualExpenseAmount()
    private val reducer: P503Reducer = P503ReducerImpl(parseAmount, cny)
    private val emptyState = LedgerCurrentState(ledgerId, transactions = emptyList(), balances = emptyList())

    private fun row(
        candidateId: String,
        candidateKind: String = "ordinary_flow",
        duplicateStatus: ImportDuplicateStatus? = null,
        occurredAt: String = "2026-11-02T02:00:00Z",
    ): ImportReviewRow =
        ImportReviewRow(
            candidateId = ImportCandidateId(candidateId),
            candidateKind = candidateKind,
            sourceInputRef = "pick-handle-1",
            amountMinor = 1_234L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = occurredAt,
            directionToken = "out",
            statusToken = "settled",
            fundingState = ImportFundingState.SETTLED,
            completeness = ImportCompleteness.VALID_COMPLETE,
            contentHash = "sha256:fixed-$candidateId",
            candidateStatus = "pending_confirmation",
            requiresConfirmation = true,
            confidence = "high",
            duplicateStatus = duplicateStatus,
            paymentProfileVariant = null,
            paymentProfileAssetLegKindToken = null,
            paymentProfileCreditLegKindToken = null,
        )

    private fun completion(): HigImportCompletionSummary =
        HigImportCompletionSummary(
            confirmedCount = 1,
            skippedCount = 0,
            unknownCount = 0,
            importedMonth = "2026-11",
            technicalLines = emptyList(),
        )

    private fun batchItem(
        candidateId: String,
        requestId: String,
    ): ImportBatchItem = ImportBatchItem(ImportCandidateId(candidateId), ImportRequestId(requestId))

    private fun confirmedReceipt(candidateId: String): ImportReceipt =
        ImportReceipt(
            requestId = ImportRequestId("request-$candidateId"),
            sourceId = null,
            evidenceId = null,
            candidateId = ImportCandidateId(candidateId),
            confirmationId = null,
            transactionId = TransactionId("tx-$candidateId"),
        )

    private fun overview(
        importReview: ImportReviewView? = ImportReviewView(),
        selection: Set<ImportCandidateId> = emptySet(),
        touched: Set<ImportCandidateId> = emptySet(),
        stage: HigImportStage = HigImportStage.ENTRY,
        links: List<ImportAccountLinkSummary> = emptyList(),
        completion: HigImportCompletionSummary? = null,
        onlyExpenseAndIncome: Boolean = false,
        selectableMonths: List<YearMonth> = emptyList(),
    ): P503AppState.OverviewEmpty =
        P503AppState.OverviewEmpty(
            state = emptyState,
            selectedTab = P503Tab.HOME,
            importSurface = true,
            selectableMonths = selectableMonths,
            importReview =
                importReview?.copy(
                    selectedCandidateIds = selection,
                    userTouchedCandidateIds = touched,
                ),
            higImportStage = stage,
            higAccountLinks = links,
            higImportCompletion = completion,
            importOnlyExpenseAndIncome = onlyExpenseAndIncome,
        )

    @Test
    fun enablingOnlyExpenseAndIncomePrunesTheLoadedExcludedSelectionOnly() {
        val ids =
            listOf(
                "candidate-ordinary",
                "candidate-missing-leg",
                "candidate-transfer",
                "candidate-repayment",
                "candidate-mixed",
            )
        val rows =
            listOf(
                row("candidate-ordinary"),
                row("candidate-missing-leg", candidateKind = "transfer_flow_missing_leg"),
                row("candidate-transfer", candidateKind = "transfer_flow"),
                row("candidate-repayment", candidateKind = "credit_repayment"),
                row("candidate-mixed", candidateKind = "mixed_payment"),
            )
        val allIds = ids.map(::ImportCandidateId).toSet()
        val hiddenId = ImportCandidateId("candidate-hidden-page")
        val state =
            overview(
                importReview = ImportReviewView(rows = rows),
                selection = allIds + hiddenId,
                touched = allIds + hiddenId,
                onlyExpenseAndIncome = false,
            )
        val enabled =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(state, P503UiEvent.ToggleImportOnlyExpenseAndIncome(enabled = true)),
            )
        assertTrue(enabled.importOnlyExpenseAndIncome)
        // The three excluded kinds leave the loaded selection; the two ordinary kinds stay, and a
        // selected id outside the loaded window cannot be judged and survives.
        assertEquals(
            setOf(ImportCandidateId("candidate-ordinary"), ImportCandidateId("candidate-missing-leg"), hiddenId),
            enabled.importReview?.selectedCandidateIds,
        )
        // The user's own toggle memory is never rewritten by the projection.
        assertEquals(allIds + hiddenId, enabled.importReview?.userTouchedCandidateIds)
        // Disabling the projection restores no pruned selection — it only clears the flag, so
        // the user's previous explicit deselections cannot be resurrected.
        val disabled =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(enabled, P503UiEvent.ToggleImportOnlyExpenseAndIncome(enabled = false)),
            )
        assertFalse(disabled.importOnlyExpenseAndIncome)
        assertEquals(enabled.importReview?.selectedCandidateIds, disabled.importReview?.selectedCandidateIds)
    }

    @Test
    fun theAccountLinkLandingTracksTheSessionAndLandsItsLinks() {
        val links = listOf(ImportAccountLinkSummary("statement", rowCount = 2, mappedAccountId = AccountId("asset-wallet")))
        val state = overview(importReview = ImportReviewView(), stage = HigImportStage.ACCOUNT_LINK)
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(state, P503UiEvent.HigAccountLinksLoaded("pick-handle-1", links)),
            )
        assertEquals(links, landed.higAccountLinks)
        assertEquals("pick-handle-1", landed.importReview?.openSessionInputRef)
        assertFalse(landed.higAccountLinkLoading)
        // A landing for a different tracked session is absorbed verbatim.
        val other =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(landed, P503UiEvent.HigAccountLinksLoaded("pick-handle-2", emptyList())),
            )
        assertSame(landed, other)
    }

    @Test
    fun linkingOneAccountKeyUpdatesTheMappingAndClearsThePendingIntent() {
        val state =
            overview(
                stage = HigImportStage.ACCOUNT_LINK,
                links =
                    listOf(
                        ImportAccountLinkSummary("statement", rowCount = 2, mappedAccountId = null),
                        ImportAccountLinkSummary("alipay-balance", rowCount = 1, mappedAccountId = null),
                    ),
            ).copy(higPendingAccountLinkKey = "statement")
        val result =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(state, P503UiEvent.HigLinkAccountKeyToLocal("statement", AccountId("asset-wallet"))),
            )
        assertEquals(AccountId("asset-wallet"), result.higAccountLinks.single { it.accountLinkKey == "statement" }.mappedAccountId)
        assertNull(result.higAccountLinks.single { it.accountLinkKey == "alipay-balance" }.mappedAccountId)
        // The new-account intent the landing resolves is cleared.
        assertNull(result.higPendingAccountLinkKey)
    }

    @Test
    fun anInlineCategoryChoiceUpdatesTheDraftAndTheUserTouchedMemory() {
        val state =
            overview(
                stage = HigImportStage.PREVIEW,
                importReview = ImportReviewView(rows = listOf(row("candidate-1"))),
            )
        val result =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(state, P503UiEvent.HigInlineUpdateCategory(ImportCandidateId("candidate-1"), CategoryId("category-food"))),
            )
        val review = checkNotNull(result.importReview)
        val draft = review.decisionDrafts[ImportCandidateId("candidate-1")]
        assertEquals(CategoryId("category-food"), draft?.categoryId)
        assertTrue(ImportCandidateId("candidate-1") in review.userEditedDraftCandidateIds)
        assertTrue(ImportCandidateId("candidate-1") in review.userTouchedCandidateIds)
    }

    @Test
    fun selectAllTouchesOnlyTheLoadedIncludedSelectableRows() {
        val rows =
            listOf(
                row("candidate-ordinary"),
                row("candidate-suspected", duplicateStatus = ImportDuplicateStatus.DEFERRED),
                row("candidate-transfer", candidateKind = "transfer_flow"),
            )
        val state =
            overview(
                stage = HigImportStage.PREVIEW,
                importReview = ImportReviewView(rows = rows),
                onlyExpenseAndIncome = true,
            )
        val selected =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(state, P503UiEvent.HigSelectAllImportCandidates(selectAll = true)),
            )
        assertEquals(setOf(ImportCandidateId("candidate-ordinary")), selected.importReview?.selectedCandidateIds)
        assertEquals(setOf(ImportCandidateId("candidate-ordinary")), selected.importReview?.userTouchedCandidateIds)
        val cleared =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(selected, P503UiEvent.HigSelectAllImportCandidates(selectAll = false)),
            )
        assertTrue(checkNotNull(cleared.importReview).selectedCandidateIds.isEmpty())
    }

    @Test
    fun preparingAnAccountCreateRemembersTheKeyAndOpensTheSharedForm() {
        val state = overview(importReview = ImportReviewView(), stage = HigImportStage.ACCOUNT_LINK)
        val prepared =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(state, P503UiEvent.HigPrepareAccountCreateForLink("statement")),
            )
        assertEquals("statement", prepared.higPendingAccountLinkKey)
        val dialog = assertIs<CatalogDialog.CreateAccount>(prepared.catalogDialog)
        assertEquals(AccountKind.ASSET, dialog.kind)
        assertNull(prepared.catalogNotice)
    }

    @Test
    fun backUnwindsTheCompletionThenTheStepsBeforeClosingTheSurface() {
        val link = ImportAccountLinkSummary("statement", rowCount = 2, mappedAccountId = AccountId("asset-wallet"))
        val withCompletion =
            overview(
                stage = HigImportStage.PREVIEW,
                links = listOf(link),
                completion = completion(),
            )
        // 1. The completion summary is dismissed first, returning to PREVIEW.
        val preview = assertIs<P503AppState.OverviewEmpty>(reducer.reduce(withCompletion, P503UiEvent.Back))
        assertNull(preview.higImportCompletion)
        assertEquals(HigImportStage.PREVIEW, preview.higImportStage)
        assertTrue(preview.importSurface)
        // 2. PREVIEW unwinds to ACCOUNT_LINK because the session carried link keys.
        val linkStep = assertIs<P503AppState.OverviewEmpty>(reducer.reduce(preview, P503UiEvent.Back))
        assertEquals(HigImportStage.ACCOUNT_LINK, linkStep.higImportStage)
        assertTrue(linkStep.importSurface)
        // 3. ACCOUNT_LINK returns to ENTRY, and only ENTRY closes the surface.
        val entry = assertIs<P503AppState.OverviewEmpty>(reducer.reduce(linkStep, P503UiEvent.Back))
        assertEquals(HigImportStage.ENTRY, entry.higImportStage)
        assertTrue(entry.importSurface)
        val closed = assertIs<P503AppState.OverviewEmpty>(reducer.reduce(entry, P503UiEvent.Back))
        assertFalse(closed.importSurface)
        // Without link keys, PREVIEW unwinds straight to ENTRY.
        val noLinks = overview(stage = HigImportStage.PREVIEW)
        val straight =
            assertIs<P503AppState.OverviewEmpty>(reducer.reduce(noLinks, P503UiEvent.Back))
        assertEquals(HigImportStage.ENTRY, straight.higImportStage)
        assertTrue(straight.importSurface)
    }

    @Test
    fun dismissingTheCompletionReturnsToPreview() {
        val state = overview(stage = HigImportStage.PREVIEW, completion = completion())
        val dismissed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(state, P503UiEvent.DismissHigImportCompletion),
            )
        assertNull(dismissed.higImportCompletion)
        assertEquals(HigImportStage.PREVIEW, dismissed.higImportStage)
    }

    @Test
    fun viewingTheImportedMonthMovesTheCursorInsideTheSelectableDomain() {
        val november = YearMonth(2026, 11)
        val state =
            overview(
                stage = HigImportStage.PREVIEW,
                completion = completion(),
                selectableMonths = listOf(YearMonth(2026, 10), november),
            )
        val moved =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(state, P503UiEvent.HigViewImportedMonthFromCompletion("2026-11")),
            )
        assertEquals(november, moved.selectedMonth)
        assertEquals(P503Tab.HOME, moved.selectedTab)
        assertFalse(moved.importSurface)
        assertNull(moved.higImportCompletion)
        // A month outside the selectable domain (and a malformed one) is absorbed verbatim.
        assertSame(state, reducer.reduce(state, P503UiEvent.HigViewImportedMonthFromCompletion("2026-09")))
        assertSame(state, reducer.reduce(state, P503UiEvent.HigViewImportedMonthFromCompletion("not-a-month")))
        assertSame(state, reducer.reduce(state, P503UiEvent.HigViewImportedMonthFromCompletion("2026-13")))
    }

    @Test
    fun theLatestImportMonthLandsVerbatimIncludingAGenuineNull() {
        val state = overview()
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(state, P503UiEvent.ImportLatestMonthLanded("2026-11")),
            )
        assertEquals("2026-11", landed.latestImportMonth)
        val cleared =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(landed, P503UiEvent.ImportLatestMonthLanded(null)),
            )
        assertNull(cleared.latestImportMonth)
    }

    @Test
    fun beginningANewHigSessionReplacesThePreviousScopeAndItsEpoch() {
        val stale =
            overview(
                stage = HigImportStage.ACCOUNT_LINK,
                importReview =
                    ImportReviewView(
                        rows = listOf(row("old-candidate")),
                        openSessionInputRef = "pick-handle-1",
                        sessionScopeEpoch = 4L,
                    ),
                links = listOf(ImportAccountLinkSummary("statement", rowCount = 2, mappedAccountId = AccountId("asset-wallet"))),
            )
        val begun =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(stale, P503UiEvent.HigBeginImportSession("pick-handle-2", "wechat-xlsx")),
            )
        // The new intake OWNS the tracked scope and the epoch advances.
        assertEquals("pick-handle-2", begun.importReview?.openSessionInputRef)
        assertEquals(5L, begun.importReview?.sessionScopeEpoch)
        assertEquals("wechat-xlsx", begun.higSessionFormatId)
        assertTrue(begun.higAccountLinks.isEmpty())
        assertTrue(checkNotNull(begun.importReview).rows.isEmpty())
        // The second import's landing is therefore ACCEPTED, never absorbed as the old scope.
        val second = listOf(ImportAccountLinkSummary("alipay-balance", rowCount = 1, mappedAccountId = null))
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(begun, P503UiEvent.HigAccountLinksLoaded("pick-handle-2", second, "wechat-xlsx")),
            )
        assertEquals(second, landed.higAccountLinks)
        assertEquals("wechat-xlsx", landed.higSessionFormatId)
        // Returning to ENTRY ends the scope, so the next intake starts clean.
        val entry =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(landed, P503UiEvent.SetHigImportStage(HigImportStage.ENTRY)),
            )
        assertNull(entry.importReview?.openSessionInputRef)
        assertEquals(6L, entry.importReview?.sessionScopeEpoch)
        assertNull(entry.higSessionFormatId)
    }

    @Test
    fun aFailedAccountLinkReadIsNotTheGenuineEmptyState() {
        val state =
            overview(
                stage = HigImportStage.ACCOUNT_LINK,
                importReview = ImportReviewView(openSessionInputRef = "pick-handle-1"),
            )
        val failed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    state,
                    P503UiEvent.HigAccountLinksLoaded("pick-handle-1", emptyList(), "wechat-xlsx", loadFailed = true),
                ),
            )
        assertTrue(failed.higAccountLinkLoadFailed)
        assertFalse(failed.higAccountLinkLoading)
        assertEquals("wechat-xlsx", failed.higSessionFormatId)
        // A later successful landing clears the failure flag.
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    failed,
                    P503UiEvent.HigAccountLinksLoaded(
                        "pick-handle-1",
                        listOf(ImportAccountLinkSummary("statement", rowCount = 2, mappedAccountId = null)),
                        "wechat-xlsx",
                    ),
                ),
            )
        assertFalse(landed.higAccountLinkLoadFailed)
        assertEquals("wechat-xlsx", landed.higSessionFormatId)
    }

    @Test
    fun theCompletionCountsRejectedAndConflictedItemsAndOnlyConfirmsTheMonth() {
        val confirmedId = "candidate-confirmed"
        val skippedId = "candidate-skipped"
        val rejectedId = "candidate-rejected"
        val conflictId = "candidate-conflict"
        val submitting =
            P503AppState.ImportBatchSubmitting(
                overview =
                    overview(
                        stage = HigImportStage.PREVIEW,
                        importReview =
                            ImportReviewView(
                                rows =
                                    listOf(
                                        row(confirmedId, occurredAt = "2026-09-10T02:00:00Z"),
                                        // Later months on NON-confirmed items must never win.
                                        row(skippedId, occurredAt = "2026-12-10T02:00:00Z"),
                                        row(rejectedId, occurredAt = "2026-12-11T02:00:00Z"),
                                        row(conflictId, occurredAt = "2026-12-12T02:00:00Z"),
                                    ),
                            ),
                    ),
                confirmedAt = "2026-12-14T00:00:00Z",
                items =
                    listOf(
                        ImportBatchSubmittingItem(batchItem(confirmedId, "request-1")),
                        ImportBatchSubmittingItem(batchItem(skippedId, "request-2")),
                        ImportBatchSubmittingItem(batchItem(rejectedId, "request-3")),
                        ImportBatchSubmittingItem(batchItem(conflictId, "request-4")),
                    ),
            )
        val afterConfirmed =
            reducer.reduce(
                submitting,
                P503UiEvent.ImportItemResult(batchItem(confirmedId, "request-1"), ImportBatchItemOutcome.Confirmed(confirmedReceipt(confirmedId))),
            )
        val afterSkipped =
            reducer.reduce(
                afterConfirmed,
                P503UiEvent.ImportItemResult(batchItem(skippedId, "request-2"), ImportBatchItemOutcome.Skipped("UI_NOT_DISPATCHABLE")),
            )
        val afterRejected =
            reducer.reduce(
                afterSkipped,
                P503UiEvent.ImportItemResult(batchItem(rejectedId, "request-3"), ImportBatchItemOutcome.Rejected("SPINE_CANDIDATE_NOT_PENDING")),
            )
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    afterRejected,
                    P503UiEvent.ImportItemResult(batchItem(conflictId, "request-4"), ImportBatchItemOutcome.CheckConflict("IDENTITY_CONFLICT")),
                ),
            )
        val summary = landed.higImportCompletion ?: error("the HIG completion must be present")
        assertEquals(1, summary.confirmedCount)
        assertEquals(1, summary.skippedCount)
        assertEquals(1, summary.rejectedCount)
        assertEquals(1, summary.conflictCount)
        assertEquals(0, summary.unknownCount)
        // B5: only the confirmed row (September) contributes a month.
        assertEquals("2026-09", summary.importedMonth)
        assertEquals("2026-09", landed.latestImportMonth)
        // A1: the technical details carry readable outcomes, never raw request/candidate UUIDs.
        assertTrue(summary.technicalLines.any { it.contains("授权时间") })
        assertTrue(summary.technicalLines.none { it.contains("request-1") || it.contains("candidate-confirmed") })
    }

    @Test
    fun unloadedPagesBlockThePartialSnapshotOnlyInAllLoadedSelectionMode() {
        val rows = listOf(row("candidate-1"), row("candidate-2"))
        val view =
            ImportReviewView(
                rows = rows,
                selectedCandidateIds = rows.map { it.candidateId }.toSet(),
                nextAfterCandidateId = "cursor-1",
                totalCount = 10,
            )
        val allSelected = rows.map { it.candidateId }.toSet()
        val allLoaded = overview(stage = HigImportStage.PREVIEW, importReview = view, selection = allSelected)
        assertTrue(importBatchSelectionCoversAllLoaded(view.copy(selectedCandidateIds = allSelected)))
        assertTrue(importBatchNeedsAllPages(view.copy(selectedCandidateIds = allSelected)))
        // RequestImportBatchConfirm refuses while the cursor still has unloaded pages.
        assertSame(allLoaded, reducer.reduce(allLoaded, P503UiEvent.RequestImportBatchConfirm))
        // A manual partial selection keeps the normal behavior.
        val partialView = view.copy(selectedCandidateIds = setOf(ImportCandidateId("candidate-1")))
        val partial = overview(stage = HigImportStage.PREVIEW, importReview = partialView, selection = partialView.selectedCandidateIds)
        assertFalse(importBatchNeedsAllPages(partialView))
        assertIs<P503AppState.ImportBatchConfirm>(reducer.reduce(partial, P503UiEvent.RequestImportBatchConfirm))
        // AuthorizeImportBatch also refuses a snapshot while import-all is pending with a live cursor.
        val pendingView = view.copy(selectedCandidateIds = allSelected, importAllRequested = true, importAllInProgress = true)
        val confirm =
            P503AppState.ImportBatchConfirm(
                overview(stage = HigImportStage.PREVIEW, importReview = pendingView, selection = allSelected),
            )
        val requestIds = rows.associate { it.candidateId to com.unifiedledger.application.ImportRequestId("req-${it.candidateId.value}") }
        assertSame(
            confirm,
            reducer.reduce(
                confirm,
                P503UiEvent.AuthorizeImportBatch(
                    "2026-12-14T00:00:00Z",
                    requestIds,
                    emptyMap<ImportCandidateId, com.unifiedledger.application.ImportRequestId>(),
                ),
            ),
        )
    }

    @Test
    fun importAllPagesLandingSelectsAllImportableRowsAndClearsTheWait() {
        val rows = listOf(row("candidate-1"), row("candidate-2"), row("candidate-3", duplicateStatus = ImportDuplicateStatus.CONFIRMED_DUPLICATE))
        val state =
            overview(
                stage = HigImportStage.PREVIEW,
                importReview =
                    ImportReviewView(
                        rows = emptyList(),
                        nextAfterCandidateId = "cursor-1",
                        importAllRequested = true,
                        importAllInProgress = true,
                    ),
            )
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    state,
                    P503UiEvent.HigImportAllPagesLanded(
                        rows = rows,
                        nextAfterCandidateId = null,
                        totalCount = 3,
                        scope = null,
                        scopeEpoch = 0L,
                    ),
                ),
            )
        assertEquals(rows, landed.importReview?.rows)
        assertNull(landed.importReview?.nextAfterCandidateId)
        assertEquals(
            setOf(ImportCandidateId("candidate-1"), ImportCandidateId("candidate-2")),
            landed.importReview?.selectedCandidateIds,
        )
        assertFalse(landed.importReview?.importAllRequested ?: true)
        assertFalse(landed.importReview?.importAllInProgress ?: true)
    }

    @Test
    fun inlineAccountWritesTheRealSlotAndCreditAccountMovesTheItemToReady() {
        val creditRow = row("candidate-credit", candidateKind = "credit_expense")
        val state =
            overview(
                stage = HigImportStage.PREVIEW,
                importReview = ImportReviewView(rows = listOf(creditRow)),
            )
        val categoryId = CategoryId("category-food")
        val liabilityId = AccountId("liability-1")
        val afterCategory =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(state, P503UiEvent.HigBulkUpdateCategory(setOf(creditRow.candidateId), categoryId)),
            )
        val beforeCredit =
            importBatchConfirmEntryStatus(
                ImportBatchConfirmItem(
                    creditRow.candidateId,
                    creditRow,
                    afterCategory.importReview!!.decisionDrafts[creditRow.candidateId] ?: ImportDecisionDraft(),
                ),
                parseAmount,
                cny,
            )
        assertIs<ImportBatchConfirmEntryStatus.NeedsDecision>(beforeCredit)
        val afterCredit =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    afterCategory,
                    P503UiEvent.HigInlineUpdateImportAccount(creditRow.candidateId, ImportAccountSlot.Credit, liabilityId),
                ),
            )
        val draft = afterCredit.importReview!!.decisionDrafts[creditRow.candidateId]!!
        assertEquals(liabilityId, draft.creditLiabilityAccountId)
        assertNull(draft.fundingAccountId)
        assertEquals(
            ImportBatchConfirmEntryStatus.Ready,
            importBatchConfirmEntryStatus(
                ImportBatchConfirmItem(creditRow.candidateId, creditRow, draft),
                parseAmount,
                cny,
            ),
        )
    }

    @Test
    fun bulkCategoryTargetsStayIsolatedByDirection() {
        val incomeRow = row("candidate-income").copy(directionToken = "in")
        val expenseRow = row("candidate-expense").copy(directionToken = "out")
        val entries =
            listOf(
                ImportBatchConfirmItem(incomeRow.candidateId, incomeRow, ImportDecisionDraft()),
                ImportBatchConfirmItem(expenseRow.candidateId, expenseRow, ImportDecisionDraft()),
            )
        val groups = importBatchConfirmGroups(entries, parseAmount, cny)
        val targets = importBatchConfirmMissingCategoryTargets(groups, parseAmount, cny)
        assertEquals(setOf(expenseRow.candidateId), targets.expense)
        assertEquals(setOf(incomeRow.candidateId), targets.income)
        // Step 2 bulk targets use the same direction mapping for selected rows.
        val previewTargets =
            importPreviewBulkTargets(
                rows = listOf(incomeRow, expenseRow),
                selectedIds = setOf(incomeRow.candidateId, expenseRow.candidateId),
                drafts = emptyMap(),
            )
        assertEquals(setOf(expenseRow.candidateId), previewTargets.expenseCategoryIds)
        assertEquals(setOf(incomeRow.candidateId), previewTargets.incomeCategoryIds)
        assertEquals(setOf(incomeRow.candidateId, expenseRow.candidateId), previewTargets.accountSlots[ImportAccountSlot.Funding])
    }

    @Test
    fun stepThreeCreditSlotBulkTargetAndMultiSlotMissingCount() {
        val mixed = row("candidate-mixed", candidateKind = "mixed_payment")
        val credit = row("candidate-credit", candidateKind = "credit_expense")
        val entries =
            listOf(
                ImportBatchConfirmItem(mixed.candidateId, mixed, ImportDecisionDraft(categoryId = CategoryId("category-food"))),
                ImportBatchConfirmItem(credit.candidateId, credit, ImportDecisionDraft(categoryId = CategoryId("category-food"))),
            )
        val groups = importBatchConfirmGroups(entries, parseAmount, cny)
        assertEquals(
            setOf(mixed.candidateId, credit.candidateId),
            importBatchConfirmMissingSlotIds(groups, ImportAccountSlot.Credit, parseAmount, cny),
        )
        assertTrue(importBatchConfirmMissingSlotIds(groups, ImportAccountSlot.Funding, parseAmount, cny).isEmpty())
        // Step 2 multi-account display reports 「还缺 N 个账户」 when several slots are missing.
        val display =
            com.unifiedledger.ui.hig.screens.higImportPreviewAccountDisplay(
                row = mixed,
                draft = ImportDecisionDraft(),
                links = emptyList(),
                catalogAccounts = emptyList(),
            )
        assertEquals("还缺 2 个账户", display.text)
    }

    @Test
    fun unlinkedRowsKeepStepOneOpenAndOnlyWriteSessionDrafts() {
        val state =
            overview(
                stage = HigImportStage.ACCOUNT_LINK,
                importReview =
                    ImportReviewView(
                        openSessionInputRef = "pick-handle-1",
                        rows = listOf(row("candidate-unlinked")),
                    ),
            )
        val landed =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    state,
                    P503UiEvent.HigAccountLinksLoaded(
                        inputRef = "pick-handle-1",
                        links = emptyList(),
                        formatId = "wechat-xlsx",
                        unlinkedRowCount = 2,
                    ),
                ),
            )
        assertEquals(2, landed.higAccountLinkUnlinkedCount)
        assertTrue(landed.higAccountLinksLoaded)
        assertFalse(landed.higAccountLinkLoading)
        // A2: returning from Step 2 to Step 1 with loaded data does not restart the loading marker.
        val preview = assertIs<P503AppState.OverviewEmpty>(reducer.reduce(landed, P503UiEvent.SetHigImportStage(HigImportStage.PREVIEW)))
        val backToLinks = assertIs<P503AppState.OverviewEmpty>(reducer.reduce(preview, P503UiEvent.SetHigImportStage(HigImportStage.ACCOUNT_LINK)))
        assertFalse(backToLinks.higAccountLinkLoading)
        // A1: the bulk funding choice writes only the in-session draft fields.
        val assigned =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    backToLinks,
                    P503UiEvent.HigBulkUpdateFundingAccount(
                        setOf(ImportCandidateId("candidate-unlinked")),
                        AccountId("asset-wallet"),
                    ),
                ),
            )
        val review = checkNotNull(assigned.importReview)
        assertEquals(AccountId("asset-wallet"), review.decisionDrafts[ImportCandidateId("candidate-unlinked")]?.fundingAccountId)
        assertTrue(ImportCandidateId("candidate-unlinked") in review.userEditedDraftCandidateIds)
    }

    @Test
    fun previewTotalCountLandsOnFirstPageAndSurvivesAppend() {
        val state =
            overview(
                stage = HigImportStage.PREVIEW,
                importReview = ImportReviewView(openSessionInputRef = "pick-handle-1"),
            )
        val first =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    state,
                    P503UiEvent.ImportReviewResult(
                        result =
                            com.unifiedledger.application.ImportReviewRowsResult
                                .Rows(listOf(row("candidate-1"))),
                        nextAfterCandidateId = "candidate-1",
                        scope = ImportReviewScope.Session("pick-handle-1"),
                        scopeEpoch = 0L,
                        totalCount = 150,
                    ),
                ),
            )
        assertEquals(150, first.importReview?.totalCount)
        val appended =
            assertIs<P503AppState.OverviewEmpty>(
                reducer.reduce(
                    first,
                    P503UiEvent.AppendImportReviewPage(
                        result =
                            com.unifiedledger.application.ImportReviewRowsPageResult.Page(
                                rows = listOf(row("candidate-2")),
                                nextAfterCandidateId = null,
                                totalCount = 150,
                            ),
                        scope = ImportReviewScope.Session("pick-handle-1"),
                        scopeEpoch = 0L,
                    ),
                ),
            )
        assertEquals(150, appended.importReview?.totalCount)
        assertEquals(listOf("candidate-1", "candidate-2"), appended.importReview?.rows?.map { it.candidateId.value })
    }

    @Test
    fun theHigStepFamilyIsAbsorbedOutsideTheOverview() {
        val events =
            listOf(
                P503UiEvent.ToggleImportOnlyExpenseAndIncome(enabled = true),
                P503UiEvent.HigBeginImportSession("pick-handle-1", "wechat-xlsx"),
                P503UiEvent.SetHigImportStage(HigImportStage.PREVIEW),
                P503UiEvent.HigAccountLinksLoaded("pick-handle-1", emptyList()),
                P503UiEvent.HigLinkAccountKeyToLocal("statement", AccountId("asset-wallet")),
                P503UiEvent.HigPrepareAccountCreateForLink("statement"),
                P503UiEvent.HigProceedFromAccountLinks,
                P503UiEvent.HigInlineUpdateCategory(ImportCandidateId("candidate-1"), CategoryId("category-food")),
                P503UiEvent.HigInlineUpdateFundingAccount(ImportCandidateId("candidate-1"), AccountId("asset-wallet")),
                P503UiEvent.HigBulkUpdateFundingAccount(setOf(ImportCandidateId("candidate-1")), AccountId("asset-wallet")),
                P503UiEvent.HigSelectAllImportCandidates(selectAll = true),
                P503UiEvent.HigViewImportedMonthFromCompletion("2026-11"),
                P503UiEvent.DismissHigImportCompletion,
                P503UiEvent.ImportLatestMonthLanded("2026-11"),
            )
        val ready = P503AppState.Ready()
        events.forEach { event -> assertSame(ready, reducer.reduce(ready, event)) }
    }
}
