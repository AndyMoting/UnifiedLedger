package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportDecisionDraft
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportReceipt
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.LedgerCurrentStateResult
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertSame

class ImportBatchAndRefreshRepairTest {
    private val ledgerId = LedgerId("ledger-local-test")
    private val cny = CurrencyUnit("CNY", 2)
    private val parseAmount = ParseManualExpenseAmount()
    private val currentState = LedgerCurrentState(ledgerId, transactions = emptyList(), balances = emptyList())

    private fun row(
        candidateId: String,
        candidateStatus: String = "pending_confirmation",
    ): ImportReviewRow =
        ImportReviewRow(
            candidateId = ImportCandidateId(candidateId),
            candidateKind = "ordinary_flow",
            sourceInputRef = "pick-handle-1",
            amountMinor = 3_580L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = "2026-03-15T02:00:00Z",
            directionToken = "expense",
            statusToken = "trade_success",
            fundingState = ImportFundingState.SETTLED,
            completeness = ImportCompleteness.VALID_COMPLETE,
            contentHash = "sha256:fixed-$candidateId",
            candidateStatus = candidateStatus,
            requiresConfirmation = true,
            confidence = "high",
            duplicateStatus = null,
            paymentProfileVariant = null,
            paymentProfileAssetLegKindToken = null,
            paymentProfileCreditLegKindToken = null,
        )

    private val completeDraft =
        ImportDecisionDraft(
            categoryId = CategoryId("category-food"),
            fundingAccountId = AccountId("asset-payment"),
        )

    @Test
    fun outcomeReasonTextMapsInternalCodesToHumanCopy() {
        val codes =
            listOf(
                IMPORT_BATCH_DECISION_INCOMPLETE,
                IMPORT_BATCH_ITEM_NOT_CONFIRMABLE,
                IMPORT_BATCH_REVALIDATION_UNAVAILABLE,
                IMPORT_BATCH_DISPATCH_UNAVAILABLE,
                IMPORT_BATCH_CONFIRM_UNWIRED,
                "SPINE_DUPLICATE_NOT_CONFIRMABLE",
                "SPINE_UNKNOWN_NEW_CODE",
            )
        codes.forEach { code ->
            val text = importBatchOutcomeReasonText(code)
            assertEquals(false, text.contains("IMPORT_BATCH_"), "no internal batch code in: $text")
            assertEquals(false, text.contains("SPINE_"), "no internal spine code in: $text")
            assertEquals(true, text.isNotBlank())
        }
        assertEquals(
            "已跳过：决策信息未补齐。",
            importBatchItemProgressText(
                ImportBatchSubmittingItem(
                    ImportBatchItem(ImportCandidateId("c-1"), ImportRequestId("r-1")),
                    ImportBatchItemOutcome.Skipped(IMPORT_BATCH_DECISION_INCOMPLETE),
                ),
            ),
        )
    }

    @Test
    fun confirmGroupsCountOnlyReadyItemsAndExposeSkipNote() {
        val items =
            listOf(
                ImportBatchConfirmItem(ImportCandidateId("c-ready"), row("c-ready"), completeDraft),
                ImportBatchConfirmItem(ImportCandidateId("c-needs"), row("c-needs"), ImportDecisionDraft()),
                ImportBatchConfirmItem(ImportCandidateId("c-absent"), null, ImportDecisionDraft()),
            )
        val groups = importBatchConfirmGroups(items, parseAmount, cny)
        assertEquals(listOf("c-ready"), groups.ready.map { it.candidateId.value })
        assertEquals(listOf("c-needs"), groups.needsDecision.map { it.candidateId.value })
        assertEquals(listOf("c-absent"), groups.autoSkipped.map { it.candidateId.value })
        assertEquals(listOf("c-needs", "c-absent"), groups.nonReady.map { it.candidateId.value })
        assertEquals("可入账 1 项 · 需补决策 1 项 · 不可入账 1 项", importBatchConfirmSummaryText(groups))
        assertEquals("以上 1 项尚未补齐决策，另有 1 项不可入账，若直接确认将跳过，不会入账。", importBatchConfirmSkipNoteText(groups))
        val readySummary = importBatchConfirmItemSummary(items.first(), parseAmount, cny)
        assertFalse(readySummary.startsWith("需补决策"))
        assertEquals("可直接入账。", readySummary)
    }

    @Test
    fun confirmSkipNotesDistinguishMissingDecisionFromAutoSkipped() {
        val item = ImportBatchConfirmItem(ImportCandidateId("c-needs"), row("c-needs"), ImportDecisionDraft())
        val missingOnly = ImportBatchConfirmGroups(ready = emptyList(), needsDecision = listOf(item), autoSkipped = emptyList(), nonReady = listOf(item))
        assertEquals("可入账 0 项 · 需补决策 1 项 · 不可入账 0 项", importBatchConfirmSummaryText(missingOnly))
        assertEquals("以上 1 项尚未补齐决策，若直接确认将跳过，不会入账。", importBatchConfirmSkipNoteText(missingOnly))
        val absent = ImportBatchConfirmItem(ImportCandidateId("c-absent"), null, ImportDecisionDraft())
        val autoOnly = ImportBatchConfirmGroups(ready = emptyList(), needsDecision = emptyList(), autoSkipped = listOf(absent), nonReady = listOf(absent))
        assertEquals("另有 1 项不可入账，不会入账。", importBatchConfirmSkipNoteText(autoOnly))
        assertEquals(setOf(ImportCandidateId("c-needs")), importBatchConfirmMissingFundingIds(missingOnly, parseAmount, cny))
    }

    @Test
    fun bulkExclusionRemovesAllRequestedItemsAndPinsThemTouched() {
        val reducer = P503ReducerImpl(parseAmount, cny)
        val overview =
            P503AppState.OverviewEmpty(
                state = currentState,
                importReview =
                    ImportReviewView(
                        rows = listOf(row("c-1"), row("c-2"), row("c-3")),
                        selectedCandidateIds =
                            setOf(
                                ImportCandidateId("c-1"),
                                ImportCandidateId("c-2"),
                                ImportCandidateId("c-3"),
                            ),
                    ),
            )
        val confirm = P503AppState.ImportBatchConfirm(overview)
        val reduced =
            assertIs<P503AppState.ImportBatchConfirm>(
                reducer.reduce(
                    confirm,
                    P503UiEvent.ExcludeImportBatchItems(
                        setOf(
                            ImportCandidateId("c-1"),
                            ImportCandidateId("c-2"),
                        ),
                    ),
                ),
            )
        assertEquals(setOf(ImportCandidateId("c-3")), reduced.overview.importReview?.selectedCandidateIds)
        assertEquals(
            setOf(ImportCandidateId("c-1"), ImportCandidateId("c-2")),
            reduced.overview.importReview?.userTouchedCandidateIds,
        )
        // The bulk event is absorbed outside the confirm page.
        assertSame(overview, reducer.reduce(overview, P503UiEvent.ExcludeImportBatchItems(setOf(ImportCandidateId("c-1")))))
    }

    @Test
    fun inconsistentRefreshFailureIsDistinguishedFromDatabaseUnavailable() {
        val reducer = P503ReducerImpl(parseAmount, cny)
        val overview = assertIs<P503AppState.OverviewEmpty>(reducer.reduce(P503AppState.Ready(), P503UiEvent.InitialLoadResult(currentState)))
        val failure =
            assertIs<P503AppState.InfrastructureFailure>(
                reducer.reduce(overview, P503UiEvent.RefreshFailed(inconsistentState = true)),
            )
        assertEquals(InfrastructureFailureContext.READ, failure.context)
        assertEquals(ReadFailureKind.INCONSISTENT, failure.readFailure)
        assertFalse(readFailureMessage(failure.readFailure).contains("本地数据库不可用"))
        val unavailable =
            assertIs<P503AppState.InfrastructureFailure>(
                reducer.reduce(overview, P503UiEvent.RefreshFailed()),
            )
        assertEquals(ReadFailureKind.UNAVAILABLE, unavailable.readFailure)
        assertEquals("无法读取账本数据（本地数据库不可用）", readFailureMessage(unavailable.readFailure))
    }

    @Test
    fun invalidStateRefreshesCatalogOnceAndRetriesTheQuery() {
        var refreshes = 0
        var queries = 0
        val result =
            queryCurrentStateWithCatalogRepair(
                query = {
                    queries += 1
                    if (queries == 1) LedgerCurrentStateResult.InvalidState else LedgerCurrentStateResult.Success(currentState)
                },
                refreshCatalog = { refreshes += 1 },
            )
        assertEquals(1, refreshes)
        assertEquals(2, queries)
        assertIs<LedgerCurrentStateResult.Success>(result)
    }

    @Test
    fun unavailableDoesNotRefreshCatalogAndStillInvalidKeepsInvalidState() {
        var refreshes = 0
        val unavailable =
            queryCurrentStateWithCatalogRepair(
                query = { LedgerCurrentStateResult.Unavailable },
                refreshCatalog = { refreshes += 1 },
            )
        assertEquals(0, refreshes)
        assertEquals(LedgerCurrentStateResult.Unavailable, unavailable)

        var attempts = 0
        val stillInvalid =
            queryCurrentStateWithCatalogRepair(
                query = {
                    attempts += 1
                    LedgerCurrentStateResult.InvalidState
                },
                refreshCatalog = { refreshes += 1 },
            )
        assertEquals(1, refreshes)
        assertEquals(2, attempts)
        assertEquals(LedgerCurrentStateResult.InvalidState, stillInvalid)
    }

    @Test
    fun progressSummaryCountsBucketsAndCollapsesByDefault() {
        val pending = ImportBatchItem(ImportCandidateId("c-p"), ImportRequestId("r-p"))
        val confirmed = ImportBatchItem(ImportCandidateId("c-ok"), ImportRequestId("r-ok"))
        val skipped = ImportBatchItem(ImportCandidateId("c-skip"), ImportRequestId("r-skip"))
        val unknown = ImportBatchItem(ImportCandidateId("c-u"), ImportRequestId("r-u"))
        val state =
            P503AppState.ImportBatchSubmitting(
                overview = P503AppState.OverviewEmpty(state = currentState),
                confirmedAt = "2026-09-14T08:00:00Z",
                items =
                    listOf(
                        ImportBatchSubmittingItem(pending),
                        ImportBatchSubmittingItem(confirmed, ImportBatchItemOutcome.Confirmed(receipt("c-ok"))),
                        ImportBatchSubmittingItem(skipped, ImportBatchItemOutcome.Skipped(IMPORT_BATCH_DECISION_INCOMPLETE)),
                        ImportBatchSubmittingItem(unknown, ImportBatchItemOutcome.Unknown),
                    ),
                dispatchPaused = true,
            )
        val summary = importBatchProgressSummary(state)
        assertEquals(4, summary.total)
        assertEquals(3, summary.processed)
        assertEquals(1, summary.confirmed)
        assertEquals(1, summary.skipped)
        assertEquals(1, summary.unknown)
        assertEquals(1, summary.pending)
        assertEquals(
            "正在入账 3 / 4 · 已入账 1 · 跳过 1 · 待处理 1 · 需核对 1",
            importBatchProgressText(summary),
        )
        assertEquals(null, importBatchSubmittingCurrentItem(state))
        assertEquals(listOf("c-p"), importBatchSubmittingPendingItems(state).map { it.item.candidateId.value })
        assertEquals(listOf("c-skip", "c-u"), importBatchSubmittingAttentionItems(state).map { it.item.candidateId.value })
        assertEquals(listOf("c-ok"), importBatchSubmittingConfirmedItems(state).map { it.item.candidateId.value })
    }

    private fun receipt(candidateId: String): ImportReceipt =
        ImportReceipt(
            requestId = ImportRequestId("request-$candidateId"),
            sourceId = null,
            evidenceId = null,
            candidateId = ImportCandidateId(candidateId),
            confirmationId = com.unifiedledger.application.ImportConfirmationId("confirmation-$candidateId"),
            transactionId = com.unifiedledger.domain.TransactionId("tx-$candidateId"),
        )
}
