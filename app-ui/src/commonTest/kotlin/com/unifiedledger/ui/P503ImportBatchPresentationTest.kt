package com.unifiedledger.ui

import com.unifiedledger.application.ConfirmImportCandidate
import com.unifiedledger.application.ImportCandidateCommitPort
import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateDecisionResult
import com.unifiedledger.application.ImportCandidateFormalFactory
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCommitIds
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportConfirmationId
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportIdSource
import com.unifiedledger.application.ImportReceipt
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportReviewRowsResult
import com.unifiedledger.application.ImportStatusHistoryId
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.SpineDiagnostics
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * P7-04.D pure presentation tests (D-146; spec sections 3.2.3/3.3.2/4.5.3/6.2): the six-variant
 * decision-fields mapping, the dispatch-time admission (派发前按最新行重校验： stale selections
 * typed-skip without a submit), the sequential dispatch loop (逐项原子、可见部分成功、Unknown 暂停
 * 后续派发)， the equivalent replay rebuild (同 requestId + 等价 snapshot) and the result-summary copy
 * (D04: 半提交不误报 — the summary is per-item and never claims a whole-batch 成功/失败). Fake
 * commit-port/execute pattern: no Compose, no IO.
 */
class P503ImportBatchPresentationTest {
    private val ledgerId = LedgerId("ledger-local-test")
    private val cny = CurrencyUnit("CNY", 2)
    private val parseAmount = ParseManualExpenseAmount()
    private val confirmedAt = "2026-09-14T08:00:00Z"

    // ---- fixtures ----

    private fun row(
        candidateId: String,
        candidateKind: String = "ordinary_flow",
        candidateStatus: String = "pending_confirmation",
        duplicateStatus: ImportDuplicateStatus? = null,
        contentHash: String = "sha256:fixed-$candidateId",
        paymentProfileVariant: String? = null,
        route: com.unifiedledger.application.ImportRouteProjection? = null,
        sessionDefaultSelected: Boolean? = null,
        sessionFormatId: String? = null,
        candidateRule: String? = null,
        statusToken: String = "trade_success",
        directionToken: String = "expense",
        completeness: com.unifiedledger.application.ImportCompleteness = com.unifiedledger.application.ImportCompleteness.VALID_COMPLETE,
        fundingState: com.unifiedledger.application.ImportFundingState = com.unifiedledger.application.ImportFundingState.SETTLED,
        usedForReconciliation: Boolean = false,
        fundingRuleId: String? = null,
        readableFields: com.unifiedledger.application.ImportReadableFields? = null,
    ): ImportReviewRow =
        ImportReviewRow(
            candidateId = ImportCandidateId(candidateId),
            candidateKind = candidateKind,
            sourceInputRef = "pick-handle-1",
            amountMinor = 3_580L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = "2026-03-15T02:00:00Z",
            directionToken = directionToken,
            statusToken = statusToken,
            fundingState = fundingState,
            completeness = completeness,
            contentHash = contentHash,
            candidateStatus = candidateStatus,
            requiresConfirmation = true,
            confidence = "high",
            duplicateStatus = duplicateStatus,
            paymentProfileVariant = paymentProfileVariant,
            paymentProfileAssetLegKindToken = null,
            paymentProfileCreditLegKindToken = null,
            route = route,
            sessionDefaultSelected = sessionDefaultSelected,
            sessionFormatId = sessionFormatId,
            candidateRule = candidateRule,
            usedForReconciliation = usedForReconciliation,
            fundingRuleId = fundingRuleId,
            readableFields = readableFields,
        )

    private val stubCatalog: LedgerCatalog =
        (LedgerCatalog.create(emptyList(), emptyList()) as DomainResult.Success).value

    private fun stubUseCase(): ConfirmImportCandidate =
        ConfirmImportCandidate(
            commitPort =
                object : ImportCandidateCommitPort {
                    override fun commitOnce(
                        identity: com.unifiedledger.application.ImportRequestIdentity,
                        snapshot: com.unifiedledger.application.ImportCandidateDecisionSnapshot,
                        allocateIds: () -> ImportCommitIds,
                        catalog: LedgerCatalog,
                        createFormalTransaction: (com.unifiedledger.application.ImportCandidateFormalizationInput, ImportCommitIds) -> DomainResult<com.unifiedledger.application.ImportFormalCommit>,
                    ): ImportCandidateDecisionResult = error("the stub use case is a token; the loop's execute callback runs")

                    override fun commitRejectOnce(
                        identity: com.unifiedledger.application.ImportRequestIdentity,
                        snapshot: com.unifiedledger.application.ImportCandidateDecisionSnapshot,
                        allocateStatusId: () -> ImportStatusHistoryId,
                    ): ImportCandidateDecisionResult = error("the stub use case is a token; the loop's execute callback runs")
                },
            idSource = ImportIdSource { error("unused") },
            createFormalTransaction = ImportCandidateFormalFactory { _, _ -> error("unused") },
            catalog = stubCatalog,
        )

    private val wiredUseCases =
        ImportConfirmUseCaseSet(
            ordinaryFlow = stubUseCase(),
            transferFlow = stubUseCase(),
            creditExpense = stubUseCase(),
            creditRepayment = stubUseCase(),
            mixedPayment = stubUseCase(),
        )

    private fun completeOrdinaryDraft() =
        ImportDecisionDraft(
            categoryId = CategoryId("category-food"),
            fundingAccountId = AccountId("asset-payment"),
        )

    private fun receipt(candidateId: String): ImportReceipt =
        ImportReceipt(
            requestId = ImportRequestId("request-$candidateId"),
            sourceId = null,
            evidenceId = null,
            candidateId = ImportCandidateId(candidateId),
            confirmationId = ImportConfirmationId("confirmation-$candidateId"),
            transactionId = TransactionId("tx-$candidateId"),
        )

    private fun batchItem(
        candidateId: String,
        requestId: String = "request-$candidateId",
    ) = ImportBatchItem(ImportCandidateId(candidateId), ImportRequestId(requestId))

    private fun itemState(
        candidateId: String,
        outcome: ImportBatchItemOutcome? = null,
    ) = ImportBatchSubmittingItem(batchItem(candidateId), outcome)

    // ---- importBatchDecisionFields (六变体映射 + 完整性) ----

    @Test
    fun theSixDecisionFieldVariantsMapFromTheRowKindAndDraft() {
        assertEquals(
            ImportConfirmDecisionFields.OrdinaryFlow(CategoryId("category-food"), AccountId("asset-payment")),
            importBatchDecisionFields(row("c-1"), completeOrdinaryDraft(), parseAmount, cny),
        )
        assertEquals(
            ImportConfirmDecisionFields.TransferFlow(AccountId("asset-from"), AccountId("asset-to")),
            importBatchDecisionFields(
                row("c-2", candidateKind = "transfer_flow"),
                ImportDecisionDraft(fromAccountId = AccountId("asset-from"), toAccountId = AccountId("asset-to")),
                parseAmount,
                cny,
            ),
        )
        assertEquals(
            ImportConfirmDecisionFields.CreditExpenseFlow(CategoryId("category-food"), AccountId("credit-1")),
            importBatchDecisionFields(
                row("c-3", candidateKind = "credit_expense", paymentProfileVariant = "credit_expense_direct"),
                ImportDecisionDraft(categoryId = CategoryId("category-food"), creditLiabilityAccountId = AccountId("credit-1")),
                parseAmount,
                cny,
            ),
        )
        assertEquals(
            ImportConfirmDecisionFields.CreditExpenseRefundFlow(CategoryId("category-food"), AccountId("credit-1"), TransactionId("tx-orig")),
            importBatchDecisionFields(
                row("c-4", candidateKind = "credit_expense", paymentProfileVariant = "credit_expense_refund"),
                ImportDecisionDraft(categoryId = CategoryId("category-food"), creditLiabilityAccountId = AccountId("credit-1"), originalTransactionId = TransactionId("tx-orig")),
                parseAmount,
                cny,
            ),
        )
        assertEquals(
            ImportConfirmDecisionFields.CreditRepaymentFlow(AccountId("asset-payment"), AccountId("credit-1")),
            importBatchDecisionFields(
                row("c-5", candidateKind = "credit_repayment"),
                ImportDecisionDraft(assetAccountId = AccountId("asset-payment"), creditLiabilityAccountId = AccountId("credit-1")),
                parseAmount,
                cny,
            ),
        )
        assertEquals(
            ImportConfirmDecisionFields.MixedPaymentFlow(CategoryId("category-food"), AccountId("asset-payment"), AccountId("credit-1"), 2_000L, 1_580L),
            importBatchDecisionFields(
                row("c-6", candidateKind = "mixed_payment"),
                ImportDecisionDraft(
                    categoryId = CategoryId("category-food"),
                    assetAccountId = AccountId("asset-payment"),
                    creditLiabilityAccountId = AccountId("credit-1"),
                    assetLegAmountText = "20.00",
                    creditLegAmountText = "15.80",
                    confirmedAtText = "2026-09-14T08:00:00Z",
                ),
                parseAmount,
                cny,
            ),
        )
    }

    @Test
    fun incompleteDecisionDataMapsToNullNeverFabricated() {
        // A missing required field.
        assertNull(importBatchDecisionFields(row("c-1"), ImportDecisionDraft(), parseAmount, cny))
        // Mixed: a blank leg is incomplete decision data (两腿金额可空： 留空 = 未补全).
        assertNull(
            importBatchDecisionFields(
                row("c-6", candidateKind = "mixed_payment"),
                ImportDecisionDraft(
                    categoryId = CategoryId("category-food"),
                    assetAccountId = AccountId("asset-payment"),
                    creditLiabilityAccountId = AccountId("credit-1"),
                    assetLegAmountText = "",
                    creditLegAmountText = "15.80",
                    confirmedAtText = "2026-09-14T08:00:00Z",
                ),
                parseAmount,
                cny,
            ),
        )
        // Mixed E13: a blank confirmation-time marker is incomplete (提交时取授权取样值， C 批表单注).
        assertNull(
            importBatchDecisionFields(
                row("c-6", candidateKind = "mixed_payment"),
                ImportDecisionDraft(
                    categoryId = CategoryId("category-food"),
                    assetAccountId = AccountId("asset-payment"),
                    creditLiabilityAccountId = AccountId("credit-1"),
                    assetLegAmountText = "20.00",
                    creditLegAmountText = "15.80",
                    confirmedAtText = "",
                ),
                parseAmount,
                cny,
            ),
        )
        // An unparsable leg text is incomplete.
        assertNull(
            importBatchDecisionFields(
                row("c-6", candidateKind = "mixed_payment"),
                ImportDecisionDraft(
                    categoryId = CategoryId("category-food"),
                    assetAccountId = AccountId("asset-payment"),
                    creditLiabilityAccountId = AccountId("credit-1"),
                    assetLegAmountText = "abc",
                    creditLegAmountText = "15.80",
                    confirmedAtText = "2026-09-14T08:00:00Z",
                ),
                parseAmount,
                cny,
            ),
        )
        // A kind without a decision form.
        assertNull(importBatchDecisionFields(row("c-7", candidateKind = "transfer_flow_missing_leg"), completeOrdinaryDraft(), parseAmount, cny))
    }

    // ---- admitImportBatchItem (派发前按最新行重校验) ----

    @Test
    fun anAdmissibleItemBuildsTheConfirmRequestFromTheLatestRowAndTheSingleSample() {
        val admission =
            admitImportBatchItem(
                item = batchItem("c-1", "request-batch-1"),
                rows = ImportReviewRowsResult.Rows(listOf(row("c-1"))),
                drafts = mapOf(ImportCandidateId("c-1") to completeOrdinaryDraft()),
                confirmedAt = confirmedAt,
                useCases = wiredUseCases,
                ledgerId = ledgerId,
                parseAmount = parseAmount,
                defaultCurrency = cny,
            )
        val submit = assertIs<ImportBatchItemAdmission.Submit>(admission)
        assertEquals(ledgerId, submit.request.identity.ledgerId)
        assertEquals(ImportRequestId("request-batch-1"), submit.request.identity.requestId)
        assertEquals("sha256:fixed-c-1", submit.request.expectedContentHash)
        // Q09.4: the authorization clock sample is the explicitConfirmedAt of EVERY kind.
        assertEquals(confirmedAt, submit.request.explicitConfirmedAt)
        assertEquals(wiredUseCases.ordinaryFlow, submit.useCase)
    }

    @Test
    fun anAdmissibleItemCarriesTheDisplayNoteFromTheRowReadableFields() {
        val readable =
            com.unifiedledger.application.ImportReadableFields(
                counterpartyText = "某商户",
                itemText = "早餐",
                paymentMethodText = "某支付方式",
                remarkText = "备注",
            )
        val admission =
            admitImportBatchItem(
                item = batchItem("c-1", "request-batch-note"),
                rows = ImportReviewRowsResult.Rows(listOf(row("c-1", readableFields = readable))),
                drafts = mapOf(ImportCandidateId("c-1") to completeOrdinaryDraft()),
                confirmedAt = confirmedAt,
                useCases = wiredUseCases,
                ledgerId = ledgerId,
                parseAmount = parseAmount,
                defaultCurrency = cny,
            )
        val submit = assertIs<ImportBatchItemAdmission.Submit>(admission)
        assertEquals("某商户 · 早餐 · 备注", submit.request.displayNote)
    }

    @Test
    fun staleOrUnconfirmableSelectionsAreTypedSkippedWithoutASubmit() {
        val rows =
            ImportReviewRowsResult.Rows(
                listOf(
                    row("c-1"),
                    row("c-suspected", duplicateStatus = ImportDuplicateStatus.DEFERRED),
                    row("c-resolved", candidateStatus = "confirmed"),
                    row("c-incomplete", candidateKind = "transfer_flow_missing_leg", candidateStatus = "incomplete"),
                ),
            )
        val drafts = mapOf(ImportCandidateId("c-1") to completeOrdinaryDraft())

        // A selected id the latest rows no longer carry (刷新后勾选集可能含已不在 rows 的 id).
        val missing = admitImportBatchItem(batchItem("c-gone"), rows, drafts, confirmedAt, wiredUseCases, ledgerId, parseAmount, cny)
        assertEquals(ImportBatchItemAdmission.Skip(IMPORT_BATCH_ITEM_NOT_CONFIRMABLE), missing)

        // 疑似重复未审 / 已确认 / 来源事实不完整 — the section 3.3.1 gate holds at dispatch time.
        assertEquals(
            ImportBatchItemAdmission.Skip(IMPORT_BATCH_ITEM_NOT_CONFIRMABLE),
            admitImportBatchItem(batchItem("c-suspected"), rows, drafts, confirmedAt, wiredUseCases, ledgerId, parseAmount, cny),
        )
        assertEquals(
            ImportBatchItemAdmission.Skip(IMPORT_BATCH_ITEM_NOT_CONFIRMABLE),
            admitImportBatchItem(batchItem("c-resolved"), rows, drafts, confirmedAt, wiredUseCases, ledgerId, parseAmount, cny),
        )
        assertEquals(
            ImportBatchItemAdmission.Skip(IMPORT_BATCH_ITEM_NOT_CONFIRMABLE),
            admitImportBatchItem(batchItem("c-incomplete"), rows, drafts, confirmedAt, wiredUseCases, ledgerId, parseAmount, cny),
        )

        // An unreadable list (rows re-read failed) typed-skips every item instead of guessing.
        assertEquals(
            ImportBatchItemAdmission.Skip(IMPORT_BATCH_REVALIDATION_UNAVAILABLE),
            admitImportBatchItem(batchItem("c-1"), ImportReviewRowsResult.Unavailable, drafts, confirmedAt, wiredUseCases, ledgerId, parseAmount, cny),
        )

        // An unwired confirm surface typed-skips (IMPORT_* namespace, never a SPINE_ code).
        assertEquals(
            ImportBatchItemAdmission.Skip(IMPORT_BATCH_CONFIRM_UNWIRED),
            admitImportBatchItem(batchItem("c-1"), rows, drafts, confirmedAt, null, ledgerId, parseAmount, cny),
        )

        // Incomplete decision data typed-skips the item (不提交).
        assertEquals(
            ImportBatchItemAdmission.Skip(IMPORT_BATCH_DECISION_INCOMPLETE),
            admitImportBatchItem(batchItem("c-1"), rows, emptyMap(), confirmedAt, wiredUseCases, ledgerId, parseAmount, cny),
        )
    }

    // ---- the sequential dispatch loop (逐项原子、可见部分成功、Unknown 暂停) ----

    @Test
    fun theLoopIsSequentialWithVisiblePartialSuccessAndNeverSubmitsSkippedItems() {
        val rows =
            ImportReviewRowsResult.Rows(
                listOf(
                    row("c-ok"),
                    row("c-rejected"),
                ),
            )
        val drafts =
            mapOf(
                ImportCandidateId("c-ok") to completeOrdinaryDraft(),
                ImportCandidateId("c-rejected") to completeOrdinaryDraft(),
                ImportCandidateId("c-stale") to completeOrdinaryDraft(),
            )
        val submitted = mutableListOf<ImportCandidateConfirmRequest>()
        val loop =
            ImportBatchDispatchLoop(
                items = listOf(batchItem("c-ok"), batchItem("c-rejected"), batchItem("c-stale")),
                rows = rows,
                drafts = drafts,
                confirmedAt = confirmedAt,
                useCases = wiredUseCases,
                ledgerId = ledgerId,
                parseAmount = parseAmount,
                defaultCurrency = cny,
            )
        val results = mutableListOf<ImportBatchDispatchResult>()
        val run =
            loop.run(
                dispatch = { results += it },
                execute = { _, request ->
                    submitted += request
                    if (request.candidateId.value == "c-rejected") {
                        ImportCandidateDecisionResult.Rejected(SpineDiagnostics.candidateNotPending(request.candidateId))
                    } else {
                        ImportCandidateDecisionResult.Accepted(receipt(request.candidateId.value), emptyList())
                    }
                },
            )
        assertEquals(ImportBatchDispatchRun.Completed, run)
        // 顺序循环 + 可见部分成功： the stale item is typed-skipped and NEVER submitted; the
        // rejection never stops the later items (they were all evaluated in order).
        assertEquals(listOf("c-ok", "c-rejected"), submitted.map { it.candidateId.value })
        assertEquals(listOf("c-ok", "c-rejected", "c-stale"), results.map { it.item.candidateId.value })
        assertIs<ImportBatchItemOutcome.Confirmed>(results[0].outcome)
        val rejected = assertIs<ImportBatchItemOutcome.Rejected>(results[1].outcome)
        assertEquals("SPINE_CANDIDATE_NOT_PENDING", rejected.code)
        val skipped = assertIs<ImportBatchItemOutcome.Skipped>(results[2].outcome)
        assertEquals(IMPORT_BATCH_ITEM_NOT_CONFIRMABLE, skipped.code)
    }

    @Test
    fun anUnknownOutcomePausesTheLoopAndTheRemainingItemsAreNotDispatched() {
        val rows = ImportReviewRowsResult.Rows(listOf(row("c-1"), row("c-2"), row("c-3")))
        val drafts =
            mapOf(
                ImportCandidateId("c-1") to completeOrdinaryDraft(),
                ImportCandidateId("c-2") to completeOrdinaryDraft(),
                ImportCandidateId("c-3") to completeOrdinaryDraft(),
            )
        var executions = 0
        val loop =
            ImportBatchDispatchLoop(
                items = listOf(batchItem("c-1"), batchItem("c-2"), batchItem("c-3")),
                rows = rows,
                drafts = drafts,
                confirmedAt = confirmedAt,
                useCases = wiredUseCases,
                ledgerId = ledgerId,
                parseAmount = parseAmount,
                defaultCurrency = cny,
            )
        val results = mutableListOf<ImportBatchDispatchResult>()
        val run =
            loop.run(
                dispatch = { results += it },
                execute = { _, _ ->
                    executions += 1
                    if (executions == 2) throw IllegalStateException("synthetic infra failure after handover")
                    ImportCandidateDecisionResult.Accepted(receipt("executed-$executions"), emptyList())
                },
            )
        val paused = assertIs<ImportBatchDispatchRun.PausedAtUnknown>(run)
        assertEquals(ImportCandidateId("c-2"), paused.unknownItem.candidateId)
        // The first item confirmed; the second handed over unknown; the third was never
        // attempted (暂停后续派发 — no result, its snapshot outcome stays null).
        assertEquals(2, executions)
        assertEquals(2, results.size)
        assertIs<ImportBatchItemOutcome.Confirmed>(results[0].outcome)
        assertIs<ImportBatchItemOutcome.Unknown>(results[1].outcome)
    }

    @Test
    fun anUnresolvedMixedItemIsSkippedPerItemWhileOrdinaryItemsStillDispatch() {
        val mixedRow = row("c-mixed-unresolved", candidateKind = "mixed_payment")
        val ordinaryRow = row("c-ordinary-ready")
        val mixedDraft =
            ImportDecisionDraft(
                categoryId = CategoryId("category-food"),
                assetAccountId = AccountId("asset-mixed"),
                creditLiabilityAccountId = AccountId("credit-mixed"),
                assetLegAmountText = "20.00",
                creditLegAmountText = "15.80",
                confirmedAtText = confirmedAt,
            )
        val drafts =
            mapOf(
                ImportCandidateId("c-mixed-unresolved") to mixedDraft,
                ImportCandidateId("c-ordinary-ready") to completeOrdinaryDraft(),
            )
        val rows = ImportReviewRowsResult.Rows(listOf(mixedRow, ordinaryRow))
        val mixedItem = batchItem("c-mixed-unresolved", "req-mixed-unresolved")
        assertEquals(
            ImportBatchItemAdmission.Skip(IMPORT_BATCH_DECISION_INCOMPLETE),
            admitImportBatchItem(mixedItem, rows, drafts, confirmedAt, wiredUseCases, ledgerId, parseAmount, cny),
        )
        val ordinaryItem = batchItem("c-ordinary-ready", "req-ordinary-ready")
        assertIs<ImportBatchItemAdmission.Submit>(
            admitImportBatchItem(ordinaryItem, rows, drafts, confirmedAt, wiredUseCases, ledgerId, parseAmount, cny),
        )
        var executions = 0
        val results = mutableListOf<ImportBatchDispatchResult>()
        val loop =
            ImportBatchDispatchLoop(
                items = listOf(mixedItem, ordinaryItem),
                rows = rows,
                drafts = drafts,
                confirmedAt = confirmedAt,
                useCases = wiredUseCases,
                ledgerId = ledgerId,
                parseAmount = parseAmount,
                defaultCurrency = cny,
            )
        val run =
            loop.run(
                dispatch = { results += it },
                execute = { _, request ->
                    executions += 1
                    ImportCandidateDecisionResult.Accepted(receipt(request.candidateId.value), emptyList())
                },
            )
        assertEquals(ImportBatchDispatchRun.Completed, run)
        assertEquals(1, executions)
        val mixedResult = results.single { it.item.candidateId == ImportCandidateId("c-mixed-unresolved") }
        assertEquals(
            ImportBatchItemOutcome.Skipped(IMPORT_BATCH_DECISION_INCOMPLETE),
            mixedResult.outcome,
        )
        assertIs<ImportBatchItemOutcome.Confirmed>(
            results.single { it.item.candidateId == ImportCandidateId("c-ordinary-ready") }.outcome,
        )
    }

    // ---- the equivalent replay check (Q10.2: 同 requestId + 等价 snapshot) ----

    @Test
    fun theReplayRebuildsTheIdenticalRequestAndMapsTheVerdicts() {
        val rows = ImportReviewRowsResult.Rows(listOf(row("c-1", candidateStatus = "confirmed")))
        val drafts = mapOf(ImportCandidateId("c-1") to completeOrdinaryDraft())
        val context =
            importUnknownCheckContext(
                batchItem("c-1", "request-batch-1"),
                rows,
                drafts,
                confirmedAt,
                wiredUseCases,
                ledgerId,
                parseAmount,
                cny,
            )
        val rebuilt = assertIs<ImportBatchCheckContext>(context)
        // Explicit route pre-append or missing phase proof never rebuilds a formal confirm replay.
        assertNull(
            importUnknownCheckContext(
                batchItem("c-1", "request-batch-1").copy(unknownPhase = ImportBatchUnknownPhase.ROUTE_PRE_APPEND),
                rows,
                drafts,
                confirmedAt,
                wiredUseCases,
                ledgerId,
                parseAmount,
                cny,
            ),
        )
        assertNull(
            importUnknownCheckContext(
                batchItem("c-1", "request-batch-1").copy(unknownPhase = null),
                rows,
                drafts,
                confirmedAt,
                wiredUseCases,
                ledgerId,
                parseAmount,
                cny,
            ),
        )
        assertEquals(ImportRequestId("request-batch-1"), rebuilt.request.identity.requestId)
        assertEquals("sha256:fixed-c-1", rebuilt.request.expectedContentHash)
        assertEquals(confirmedAt, rebuilt.request.explicitConfirmedAt)
        assertEquals(wiredUseCases.ordinaryFlow, rebuilt.useCase)
        // The selectability gate is deliberately absent: a landed Unknown item reads
        // `confirmed` and still rebuilds (resolveConfirm returns the original receipt).

        // 原 receipt 判成功 (NoChange replay); a typed rejection 判冲突; a thrown replay 仍未知.
        val original = receipt("c-1")
        assertEquals(
            ImportUnknownCheckOutcome.Confirmed(original),
            runImportUnknownItemCheck(rebuilt) { _, _ -> ImportCandidateDecisionResult.NoChange(original, "SPINE_EQUIVALENT") },
        )
        assertEquals(
            ImportUnknownCheckOutcome.Confirmed(original),
            runImportUnknownItemCheck(rebuilt) { _, _ -> ImportCandidateDecisionResult.Accepted(original, emptyList()) },
        )
        assertEquals(
            ImportUnknownCheckOutcome.Conflict("SPINE_REQUEST_IDENTITY_CONFLICT"),
            runImportUnknownItemCheck(rebuilt) { _, _ ->
                ImportCandidateDecisionResult.Rejected(SpineDiagnostics.requestIdentityConflict(ImportRequestId("request-batch-1")))
            },
        )
        assertIs<ImportUnknownCheckOutcome.StillUnknown>(runImportUnknownItemCheck(rebuilt) { _, _ -> throw IllegalStateException("still failing") })
        // An unrebuildable context (unreadable rows) stays Unknown (仍未知， the entry stays).
        assertIs<ImportUnknownCheckOutcome.StillUnknown>(
            runImportUnknownItemCheck(
                importUnknownCheckContext(batchItem("c-gone"), ImportReviewRowsResult.Unavailable, drafts, confirmedAt, wiredUseCases, ledgerId, parseAmount, cny),
            ) { _, _ -> error("never executed") },
        )
    }

    @Test
    fun theCheckTargetResolvesFromTheSubmittingSnapshotAndTheOverviewSummary() {
        val submitting =
            P503AppState.ImportBatchSubmitting(
                overview = P503AppState.OverviewEmpty(com.unifiedledger.application.LedgerCurrentState(ledgerId, emptyList(), emptyList())),
                confirmedAt = confirmedAt,
                items = listOf(itemState("c-1", ImportBatchItemOutcome.Unknown), itemState("c-2")),
            )
        val (snapshotItem, sample) = resolveImportUnknownCheckTarget(submitting, ImportCandidateId("c-1"))!!
        assertEquals(ImportRequestId("request-c-1"), snapshotItem.requestId)
        assertEquals(confirmedAt, sample)
        assertNull(resolveImportUnknownCheckTarget(submitting, ImportCandidateId("c-2")))

        val summary =
            ImportBatchResultSummary(
                confirmedAt = confirmedAt,
                items = listOf(ImportBatchResultItem(batchItem("c-1"), ImportBatchItemOutcome.Unknown)),
            )
        val overview =
            P503AppState.OverviewEmpty(
                com.unifiedledger.application.LedgerCurrentState(ledgerId, emptyList(), emptyList()),
                // P8-00 shell (D-301): the import surface rides importSurface, not a tab.
                P503Tab.HOME,
                importSurface = true,
                importReview = ImportReviewView(batchResult = summary),
            )
        val (summaryItem, summarySample) = resolveImportUnknownCheckTarget(overview, ImportCandidateId("c-1"))!!
        assertEquals(ImportRequestId("request-c-1"), summaryItem.requestId)
        assertEquals(confirmedAt, summarySample)
        assertNull(resolveImportUnknownCheckTarget(overview, ImportCandidateId("c-none")))
    }

    // ---- the confirm-page enumeration ordering ----

    @Test
    fun theConfirmPageEnumeratesRowsOrderFirstThenTheSelectedButAbsentIds() {
        val view =
            ImportReviewView(
                rows = listOf(row("c-1"), row("c-2"), row("c-3")),
                selectedCandidateIds = setOf(ImportCandidateId("c-3"), ImportCandidateId("c-gone-b"), ImportCandidateId("c-1"), ImportCandidateId("c-gone-a")),
            )
        assertEquals(
            listOf("c-1", "c-3", "c-gone-a", "c-gone-b"),
            importBatchConfirmItems(view).map { it.candidateId.value },
        )
        assertEquals(
            listOf(
                ImportCandidateId("c-1"),
                ImportCandidateId("c-3"),
                ImportCandidateId("c-gone-a"),
                ImportCandidateId("c-gone-b"),
            ),
            importBatchSnapshotCandidateIds(view),
        )
        // The absent entries carry no row; the empty selection yields an empty page.
        assertNull(importBatchConfirmItems(view)[2].row)
        assertTrue(importBatchConfirmItems(ImportReviewView()).isEmpty())
        assertTrue(importBatchConfirmItems(null).isEmpty())
    }

    // ---- P704D-SPEC-01: the exit-affordance matrix of the dispatch state ----

    private fun submittingState(
        items: List<ImportBatchSubmittingItem>,
        paused: Boolean = false,
    ): P503AppState.ImportBatchSubmitting =
        P503AppState.ImportBatchSubmitting(
            // P8-00 shell (D-301): the import surface rides importSurface, not a tab.
            overview = P503AppState.OverviewEmpty(com.unifiedledger.application.LedgerCurrentState(ledgerId, emptyList(), emptyList()), P503Tab.HOME, importSurface = true),
            confirmedAt = confirmedAt,
            items = items,
            dispatchPaused = paused,
        )

    @Test
    fun theExitAffordancesFollowTheStoppedSubStates() {
        // An active run (undispatched items, not paused) renders no exits (沿既有 Submitting 语义).
        val active = submittingState(listOf(itemState("c-1"), itemState("c-2")))
        assertFalse(importBatchExitAvailable(active))
        // Paused (an Unknown landed): the exits render and Resume continues the remaining items.
        val paused = submittingState(listOf(itemState("c-1", ImportBatchItemOutcome.Unknown), itemState("c-2")), paused = true)
        assertTrue(importBatchExitAvailable(paused))
        assertEquals("继续派发剩余各项", importBatchResumeActionText(paused))
        assertTrue(importBatchExitBannerText(paused).contains("已暂停后续各项"))
        // P704D-SPEC-01: the residual stopped sub-state — the resumed run finished cleanly, no
        // item is undispatched, but an Unknown remains (its check came back 仍未知). The exits
        // MUST render here too, or a persistently failing check would strand the page (system
        // back is intercepted); Resume leaves carrying the Unknown into the retained summary.
        val residual =
            submittingState(
                listOf(
                    itemState("c-1", ImportBatchItemOutcome.Unknown),
                    itemState("c-2", ImportBatchItemOutcome.Skipped(IMPORT_BATCH_DECISION_INCOMPLETE)),
                ),
            )
        assertTrue(importBatchExitAvailable(residual))
        assertEquals("结束本次批量并查看结果", importBatchResumeActionText(residual))
        assertTrue(importBatchExitBannerText(residual).contains("结果未知"))
        // A fully terminal state never persists (the reducer auto-leaves on the last terminal
        // outcome): no exits.
        val terminal = submittingState(listOf(itemState("c-1", ImportBatchItemOutcome.Confirmed(receipt("c-1")))))
        assertFalse(importBatchExitAvailable(terminal))
    }

    // ---- P704D-QUAL-01/SPEC-02: the guarded pre-phase of one dispatch run ----

    @Test
    fun aThrowingPrePhaseLoaderYieldsTypedFailuresAndPerItemSkips() {
        val rows = ImportReviewRowsResult.Rows(emptyList())
        // Clean loaders pass both phases through unchanged.
        val ready = assertIs<ImportBatchDispatchPrePhase.Ready>(importBatchDispatchPrePhase({ rows }, { wiredUseCases }))
        assertEquals(rows, ready.rows)
        assertEquals(wiredUseCases, ready.useCases)
        // Cancellation propagates instead of turning into a typed failure.
        assertFailsWith<CancellationException> {
            importBatchDispatchPrePhase({ throw CancellationException("rows cancelled") }, { wiredUseCases })
        }
        assertFailsWith<CancellationException> {
            importBatchDispatchPrePhase({ rows }, { throw CancellationException("use cases cancelled") })
        }
        // A throwing list read maps to the existing revalidation code.
        assertEquals(
            ImportBatchDispatchPrePhase.Failed(IMPORT_BATCH_REVALIDATION_UNAVAILABLE),
            importBatchDispatchPrePhase({ throw IllegalStateException("rows read failed") }, { wiredUseCases }),
        )
        // A throwing use-case factory maps to the run-level code.
        assertEquals(
            ImportBatchDispatchPrePhase.Failed(IMPORT_BATCH_DISPATCH_UNAVAILABLE),
            importBatchDispatchPrePhase({ rows }, { throw IllegalStateException("factory failed") }),
        )
        // The typed results cover every still-undispatched item exactly once.
        val items = listOf(batchItem("c-1"), batchItem("c-2"))
        val results = importBatchRunLevelFailureResults(items, IMPORT_BATCH_DISPATCH_UNAVAILABLE)
        assertEquals(items, results.map { it.item })
        results.forEach { result ->
            val skipped = assertIs<ImportBatchItemOutcome.Skipped>(result.outcome)
            assertEquals(IMPORT_BATCH_DISPATCH_UNAVAILABLE, skipped.code)
        }
    }

    // ---- P704D-SPEC-03 (Q09.4): the confirm page's confirmation-time note ----

    @Test
    fun theConfirmTimeNoteStatesTheSingleSampleSemantics() {
        // The recorded confirmation time is the ONE authorization-action clock sample (reused
        // by every item through explicitConfirmedAt); the mixed form's confirmation-time text is
        // only the E13 completeness marker, the recorded value is always the authorization sample.
        assertTrue(IMPORT_BATCH_CONFIRM_TIME_NOTE.contains("授权动作"))
        assertTrue(IMPORT_BATCH_CONFIRM_TIME_NOTE.contains("取一次"))
        assertTrue(IMPORT_BATCH_CONFIRM_TIME_NOTE.contains("仅用于补全决策校验"))
    }

    // ---- the result-summary copy (D04: 半提交不误报) ----

    @Test
    fun theResultSummaryPresentsPerItemOutcomesAndNeverClaimsAWholeBatchVerdict() {
        val summary =
            ImportBatchResultSummary(
                confirmedAt = confirmedAt,
                items =
                    listOf(
                        ImportBatchResultItem(batchItem("c-ok"), ImportBatchItemOutcome.Confirmed(receipt("c-ok"))),
                        ImportBatchResultItem(batchItem("c-rej"), ImportBatchItemOutcome.Rejected("SPINE_DUPLICATE_NOT_CONFIRMABLE")),
                        ImportBatchResultItem(batchItem("c-conflict"), ImportBatchItemOutcome.CheckConflict("SPINE_REQUEST_IDENTITY_CONFLICT")),
                        ImportBatchResultItem(batchItem("c-skip"), ImportBatchItemOutcome.Skipped(IMPORT_BATCH_DECISION_INCOMPLETE)),
                        ImportBatchResultItem(batchItem("c-unknown"), ImportBatchItemOutcome.Unknown),
                    ),
            )
        val lines = importBatchResultLines(summary)
        // The counts line discloses every bucket; per-item lines present the typed results.
        assertTrue(lines.any { it.contains("已入账 1 项") && it.contains("拒绝 1 项") && it.contains("核对冲突 1 项") && it.contains("跳过 1 项") && it.contains("未知 1 项") })
        // D-376 batch 3A: the per-item lines name the 1-based ordinal, never the raw candidate UUID.
        assertTrue(lines.any { it.contains("第 1 条明细") && it.contains("已入账") })
        assertTrue(lines.any { it.contains("第 2 条明细") && it.contains("疑似重复的明细尚未审核完成，未入账") })
        assertFalse(lines.any { it.contains("SPINE_DUPLICATE_NOT_CONFIRMABLE") || it.contains("IMPORT_BATCH_DECISION_INCOMPLETE") })
        assertTrue(lines.any { it.contains("第 5 条明细") && it.contains("可核对") })
        assertFalse(lines.any { it.contains("c-ok") || it.contains("c-rej") || it.contains("c-unknown") })
        // 半提交不误报: a half-completed batch is NEVER presented as 整批成功 or 整批失败.
        assertFalse(lines.any { it.contains("整批成功") || it.contains("全部成功") || it.contains("整批失败") || it.contains("全部失败") })
        // An abandoned batch with nothing submitted says so honestly.
        assertEquals(listOf("最近批量结果：本次批量没有已提交的项。"), importBatchResultLines(ImportBatchResultSummary(confirmedAt, emptyList())))
    }

    // ---- D-372 batch 2c: route snapshot dispatch, replay equivalence and default selection ----

    private fun routedItem(
        candidateId: String,
        sequence: Int = 1,
        kind: com.unifiedledger.application.ImportRouteKind = com.unifiedledger.application.ImportRouteKind.ORDINARY_EXPENSE,
        categoryId: CategoryId? = CategoryId("category-food"),
        fundingAccountId: AccountId? = AccountId("asset-payment"),
        fromAccountId: AccountId? = null,
        toAccountId: AccountId? = null,
        draft: ImportDecisionDraft? = null,
        contentHash: String = "sha256:fixed-$candidateId",
    ) = ImportBatchItem(
        candidateId = ImportCandidateId(candidateId),
        requestId = ImportRequestId("request-$candidateId"),
        route =
            ImportBatchRouteSnapshot(
                sequence = sequence,
                kind = kind,
                categoryId = categoryId,
                fundingAccountId = fundingAccountId,
                fromAccountId = fromAccountId,
                toAccountId = toAccountId,
                reviewFlags = null,
            ),
        draft = draft,
        expectedContentHash = contentHash,
    )

    private fun routedRow(
        candidateId: String,
        sequence: Int = 1,
        status: String = "incomplete",
        kind: String = "transfer_flow_missing_leg",
        duplicateStatus: ImportDuplicateStatus? = null,
    ): ImportReviewRow =
        row(
            candidateId,
            candidateKind = kind,
            candidateStatus = status,
            duplicateStatus = duplicateStatus,
            route =
                com.unifiedledger.application.ImportRouteProjection(
                    sequence = sequence,
                    kind = com.unifiedledger.application.ImportRouteKind.ORDINARY_EXPENSE,
                    categoryId = "category-food",
                    fundingAccountId = "asset-payment",
                    fromAccountId = null,
                    toAccountId = null,
                    reviewFlags = "review:missing-leg-as-ordinary",
                ),
        )

    @Test
    fun aRoutedIncompleteItemDispatchesThroughTheStoredShapeNotTheCandidateKind() {
        val rows = ImportReviewRowsResult.Rows(listOf(routedRow("c-legacy")))
        val admission =
            assertIs<ImportBatchItemAdmission.Submit>(
                admitImportBatchItem(
                    routedItem("c-legacy"),
                    rows,
                    emptyMap(),
                    confirmedAt,
                    wiredUseCases,
                    ledgerId,
                    parseAmount,
                    cny,
                ),
            )
        assertEquals(
            ImportConfirmDecisionFields.OrdinaryFlow(CategoryId("category-food"), AccountId("asset-payment")),
            admission.request.decisionFields,
        )
        assertEquals(1, admission.request.routeSequence)
        assertEquals("sha256:fixed-c-legacy", admission.request.expectedContentHash)
        // The ordinary use case is the one a routed ordinary shape dispatches to.
        assertEquals(wiredUseCases.ordinaryFlow, admission.useCase)
    }

    @Test
    fun anAuthorizationSnapshotIgnoresALaterRouteRevisionAndAnEditedDraft() {
        // Route #1 was authorized; the row now carries route #2 and a live draft that was edited
        // afterwards. The dispatch must still submit the snapshot's route #1 shape.
        val rows =
            ImportReviewRowsResult.Rows(
                listOf(routedRow("c-legacy", sequence = 2)),
            )
        val item = routedItem("c-legacy", sequence = 1, draft = completeOrdinaryDraft())
        val admission =
            assertIs<ImportBatchItemAdmission.Submit>(
                admitImportBatchItem(item, rows, emptyMap(), confirmedAt, wiredUseCases, ledgerId, parseAmount, cny),
            )
        assertEquals(1, admission.request.routeSequence)
        // The live map cannot change a frozen snapshot either.
        val editedDraft = ImportDecisionDraft(categoryId = CategoryId("category-other"), fundingAccountId = AccountId("asset-other"))
        val replay =
            admitImportBatchItem(
                item,
                rows,
                mapOf(ImportCandidateId("c-legacy") to editedDraft),
                confirmedAt,
                wiredUseCases,
                ledgerId,
                parseAmount,
                cny,
            )
        assertEquals(admission.request, assertIs<ImportBatchItemAdmission.Submit>(replay).request)
    }

    @Test
    fun anUnknownRoutedItemReplaysTheFrozenRequestExactly() {
        val rows = ImportReviewRowsResult.Rows(listOf(routedRow("c-legacy")))
        val item = routedItem("c-legacy")
        val original =
            assertIs<ImportBatchItemAdmission.Submit>(
                admitImportBatchItem(item, rows, emptyMap(), confirmedAt, wiredUseCases, ledgerId, parseAmount, cny),
            ).request
        // The row has since become confirmed; the replay context must still rebuild the identical
        // request from the snapshot (the selectability gate is deliberately not applied).
        val confirmedRows = ImportReviewRowsResult.Rows(listOf(routedRow("c-legacy", status = "confirmed")))
        val replay =
            importUnknownCheckContext(item, confirmedRows, emptyMap(), confirmedAt, wiredUseCases, ledgerId, parseAmount, cny)
        assertEquals(original, replay?.request)
    }

    @Test
    fun theDefaultSelectionSeedsRoutedRowsAndRefusesUnrepairedOrTerminalOnes() {
        // A resolved route is the repair decision: the missing-leg incomplete row is preselected.
        assertTrue(importReviewRowSelectedByDefault(routedRow("c-routed")))
        // Unrepaired incomplete with a persisted selected=1 fact is NOT preselected.
        assertFalse(importReviewRowSelectedByDefault(row("c-unrepaired", candidateKind = "transfer_flow_missing_leg", candidateStatus = "incomplete", sessionDefaultSelected = true)))
        // A terminal row is never preselected.
        assertFalse(importReviewRowSelectedByDefault(row("c-done", candidateStatus = "confirmed", sessionDefaultSelected = true)))
        // A suspected/confirmed duplicate overrides both the session fact and the route.
        assertFalse(importReviewRowSelectedByDefault(row("c-dup", sessionDefaultSelected = true, duplicateStatus = ImportDuplicateStatus.DEFERRED)))
        assertFalse(importReviewRowSelectedByDefault(routedRow("c-dup-route", duplicateStatus = ImportDuplicateStatus.CONFIRMED_DUPLICATE)))
        // A pending complete row whose session row selected it is preselected.
        assertTrue(importReviewRowSelectedByDefault(row("c-pending", sessionDefaultSelected = true)))
    }

    @Test
    fun aRoutedRowIsPreselectedFromAPersistedOverrideOnlyWhileItIsUnexecuted() {
        // 已入账无需再授权: a routed revision whose row already executed (confirmed) must never be
        // reselected from the persisted override, or a reopen would re-authorize a formal entry.
        assertFalse(
            importReviewRowSelectedByDefault(
                routedRow("c-routed-done", status = "confirmed").copy(sessionSelectedOverride = true),
            ),
        )
        // The same explicit choice on a row that has not executed yet is the user's decision.
        assertTrue(
            importReviewRowSelectedByDefault(
                routedRow("c-routed-pending", status = "pending_confirmation").copy(sessionSelectedOverride = true),
            ),
        )
        assertTrue(
            importReviewRowSelectedByDefault(
                routedRow("c-routed-incomplete", status = "incomplete").copy(sessionSelectedOverride = true),
            ),
        )
        // A deselection stays a deselection on any routed status.
        assertFalse(
            importReviewRowSelectedByDefault(
                routedRow("c-routed-off", status = "pending_confirmation").copy(sessionSelectedOverride = false),
            ),
        )
        // The reopen path itself (no seeding session) reads the same decision for the override.
        val confirmed = routedRow("c-routed-done", status = "confirmed").copy(sessionSelectedOverride = true)
        val reopened =
            ImportReviewView(
                rows = listOf(confirmed),
                selectedCandidateIds = setOf(ImportCandidateId("c-routed-done")),
            )
        assertEquals(
            emptySet<ImportCandidateId>(),
            reseedImportReviewSelection(reopened, listOf(confirmed), null),
        )
    }

    @Test
    fun selectionSeedingKeepsExplicitTogglesAndUnlandedSelectionsOnAnOrdinaryLoad() {
        val routed = routedRow("c-routed")
        val base =
            ImportReviewView(
                rows = listOf(routed),
                selectedCandidateIds = setOf(ImportCandidateId("c-routed"), ImportCandidateId("c-touched"), ImportCandidateId("c-unlanded")),
                userTouchedCandidateIds = setOf(ImportCandidateId("c-touched")),
            )
        // The current session's page seeds untouched rows from the authority, keeps the explicit
        // deselection of a touched row (absent from the selection) and drops a vanished id.
        val touchedButDeselected = base.copy(selectedCandidateIds = setOf(ImportCandidateId("c-routed"), ImportCandidateId("c-unlanded")))
        assertEquals(
            setOf(ImportCandidateId("c-routed")),
            reseedImportReviewSelection(touchedButDeselected, listOf(routed), routed.sourceInputRef),
        )
        // An ordinary load has no seeding session: unlanded selections survive.
        assertEquals(
            setOf(ImportCandidateId("c-routed"), ImportCandidateId("c-touched"), ImportCandidateId("c-unlanded")),
            reseedImportReviewSelection(base, listOf(routed), null),
        )
    }

    @Test
    fun theRepairEntryAcceptsOnlyProvableWechatAlipayLegacyRows() {
        // A pre-2b legacy missing-leg row keeps its positive WeChat status raw.
        val legacyPositive =
            row(
                "c-legacy-raw",
                candidateKind = "transfer_flow_missing_leg",
                candidateStatus = "incomplete",
                directionToken = "out",
                statusToken = "已转账",
                completeness = com.unifiedledger.application.ImportCompleteness.VALID_INCOMPLETE,
            )
        assertTrue(importRouteEntryAvailable(legacyPositive))
        // The plain mapped token proves settlement but not the provider for a provider-neutral
        // legacy ordinary row, so no route entry is offered.
        val legacySettledOnly =
            row(
                "c-legacy-settled",
                candidateKind = "ordinary_flow",
                candidateStatus = "incomplete",
                directionToken = "out",
                statusToken = "settled",
                completeness = com.unifiedledger.application.ImportCompleteness.VALID_INCOMPLETE,
            )
        assertFalse(importRouteEntryAvailable(legacySettledOnly))
        // A known bank or self-entry format never repairs through a route.
        val bankRow =
            row(
                "c-bank",
                candidateKind = "transfer_flow_missing_leg",
                candidateStatus = "incomplete",
                directionToken = "out",
                statusToken = "settled",
                completeness = com.unifiedledger.application.ImportCompleteness.VALID_INCOMPLETE,
                sessionFormatId = "cmb-csv",
            )
        assertFalse(importRouteEntryAvailable(bankRow))
        val selfEntryBankRow = bankRow.copy(candidateId = ImportCandidateId("c-bank-self"), sessionFormatId = "self-entry-xlsx")
        assertFalse(importRouteEntryAvailable(selfEntryBankRow))
        // A legacy missing-leg row explicitly marked self_entry_v1 is excluded.
        assertFalse(importRouteEntryAvailable(legacyPositive.copy(candidateId = ImportCandidateId("c-legacy-self"), candidateRule = "self_entry_v1")))
        // NO_FUNDS, an unresolved status, a confirmed duplicate and a reconciled candidate are out.
        assertFalse(importRouteEntryAvailable(legacyPositive.copy(candidateId = ImportCandidateId("c-nofunds"), fundingState = com.unifiedledger.application.ImportFundingState.NO_FUNDS)))
        assertFalse(importRouteEntryAvailable(legacyPositive.copy(candidateId = ImportCandidateId("c-unknown-status"), statusToken = "交易关闭")))
        assertFalse(importRouteEntryAvailable(legacyPositive.copy(candidateId = ImportCandidateId("c-dup"), duplicateStatus = ImportDuplicateStatus.CONFIRMED_DUPLICATE)))
        assertFalse(importRouteEntryAvailable(legacyPositive.copy(candidateId = ImportCandidateId("c-reconciled"), usedForReconciliation = true)))
        // A known WeChat session format gets the entry for a fact-reliable incomplete row.
        assertTrue(importRouteEntryAvailable(legacySettledOnly.copy(candidateId = ImportCandidateId("c-wechat"), sessionFormatId = "wechat-xlsx")))
    }

    @Test
    fun aCandidateAbsentAtAuthorizationNeverBecomesDispatchable() {
        // Production freezes rowPresentAtAuthorization=false when the selected id had no row. Even
        // if a later re-read finds the row and a stored draft completes it, the item must stay
        // typed-skipped, exactly as the confirmation preview told the user.
        val rows = ImportReviewRowsResult.Rows(listOf(row("c-appeared")))
        val absentItem =
            ImportBatchItem(
                candidateId = ImportCandidateId("c-appeared"),
                requestId = ImportRequestId("request-c-appeared"),
                draft = completeOrdinaryDraft(),
                expectedContentHash = null,
                rowPresentAtAuthorization = false,
            )
        assertEquals(
            ImportBatchItemAdmission.Skip(IMPORT_BATCH_ITEM_NOT_CONFIRMABLE),
            admitImportBatchItem(absentItem, rows, emptyMap(), confirmedAt, wiredUseCases, ledgerId, parseAmount, cny),
        )
        assertNull(importUnknownCheckContext(absentItem, rows, emptyMap(), confirmedAt, wiredUseCases, ledgerId, parseAmount, cny))
    }

    @Test
    fun aRoutedIncompleteRowIsSelectableButADuplicateBlockStillWins() {
        // A resolved route moves the incomplete row into the normal decision matrix.
        assertTrue(classifyImportCandidate(routedRow("c-route-ready")).selectable)
        // A routed row with an unreviewed suspected duplicate stays review-first.
        assertFalse(classifyImportCandidate(routedRow("c-route-deferred", duplicateStatus = ImportDuplicateStatus.DEFERRED)).selectable)
        // A confirmed duplicate stays blocked even with a stored route.
        assertFalse(classifyImportCandidate(routedRow("c-route-confirmed", duplicateStatus = ImportDuplicateStatus.CONFIRMED_DUPLICATE)).selectable)
        // And the dispatch admission agrees with the classification for both duplicate states.
        listOf(ImportDuplicateStatus.DEFERRED, ImportDuplicateStatus.CONFIRMED_DUPLICATE).forEach { duplicate ->
            val rows = ImportReviewRowsResult.Rows(listOf(routedRow("c-route-dup", duplicateStatus = duplicate)))
            assertEquals(
                ImportBatchItemAdmission.Skip(IMPORT_BATCH_ITEM_NOT_CONFIRMABLE),
                admitImportBatchItem(
                    routedItem("c-route-dup"),
                    rows,
                    emptyMap(),
                    confirmedAt,
                    wiredUseCases,
                    ledgerId,
                    parseAmount,
                    cny,
                ),
            )
        }
        // An unrouted incomplete row keeps the red line and is not selectable.
        assertFalse(
            classifyImportCandidate(
                row(
                    "c-unrouted-incomplete",
                    candidateKind = "transfer_flow_missing_leg",
                    candidateStatus = "incomplete",
                    completeness = com.unifiedledger.application.ImportCompleteness.VALID_INCOMPLETE,
                ),
            ).selectable,
        )
    }

    @Test
    fun theConfirmationPreviewShowsTheStoredRouteInsteadOfTheCandidateKind() {
        val route =
            ImportBatchRouteSnapshot(
                sequence = 2,
                kind = com.unifiedledger.application.ImportRouteKind.ORDINARY_EXPENSE,
                categoryId = CategoryId("category-food"),
                fundingAccountId = AccountId("asset-payment"),
                fromAccountId = null,
                toAccountId = null,
                reviewFlags = com.unifiedledger.application.IMPORT_ROUTE_REVIEW_FLAG_MISSING_LEG_AS_ORDINARY,
            )
        val summary =
            importBatchConfirmItemSummary(
                ImportBatchConfirmItem(
                    candidateId = ImportCandidateId("c-legacy"),
                    row = routedRow("c-legacy"),
                    draft = ImportDecisionDraft(),
                    route = route,
                ),
                parseAmount,
                cny,
            )
        assertTrue(summary.contains("已存路线 #2"))
        assertTrue(summary.contains("普通支出"))
        assertTrue(summary.contains("category-food"))
        assertTrue(summary.contains("asset-payment"))
        assertTrue(summary.contains("由缺腿转账修正为普通收支"))
        assertFalse(summary.contains("无决策表单"))

        // The per-item session review marker is shown too, never hidden by the route summary.
        val markerSummary =
            importBatchConfirmItemSummary(
                ImportBatchConfirmItem(
                    candidateId = ImportCandidateId("c-legacy"),
                    row = routedRow("c-legacy").copy(sessionReviewMarker = "review:refund-marker"),
                    draft = ImportDecisionDraft(),
                    route = route,
                ),
                parseAmount,
                cny,
            )
        assertTrue(markerSummary.contains("复核标记：原支出后发生退款/退还"))
    }

    // ---- D-372 batch 3 C1: the linked refund / explicit fallback confirmation ----

    /** A parser-proven generic refund income row (the refund-settled token + fixed funding rule). */
    private fun refundRow(
        candidateId: String,
        route: com.unifiedledger.application.ImportRouteProjection? = null,
        status: String = "incomplete",
    ): ImportReviewRow =
        row(
            candidateId,
            candidateStatus = status,
            directionToken = "in",
            statusToken = "refund_settled",
            completeness = com.unifiedledger.application.ImportCompleteness.VALID_INCOMPLETE,
            sessionFormatId = "alipay-csv",
            fundingRuleId = com.unifiedledger.application.IMPORT_FUNDING_RULE_REFUND_ALIPAY,
            route = route,
        )

    private fun linkedRefundRoute(
        sequence: Int = 1,
        originalTransactionId: String? = "tx-original-1",
        inheritedCategoryId: String? = "category-food",
        fundingAccountId: String? = "asset-receipt",
    ) = com.unifiedledger.application.ImportRouteProjection(
        sequence = sequence,
        kind = com.unifiedledger.application.ImportRouteKind.REFUND_RECEIPT,
        categoryId = null,
        fundingAccountId = fundingAccountId,
        fromAccountId = null,
        toAccountId = null,
        reviewFlags = null,
        originalTransactionId = originalTransactionId,
        inheritedCategoryId = inheritedCategoryId,
    )

    private fun fallbackRoute(
        sequence: Int = 1,
        categoryId: String? = "category-income-refund",
        fundingAccountId: String? = "asset-receipt",
    ) = com.unifiedledger.application.ImportRouteProjection(
        sequence = sequence,
        kind = com.unifiedledger.application.ImportRouteKind.REFUND_FALLBACK_INCOME,
        categoryId = categoryId,
        fundingAccountId = fundingAccountId,
        fromAccountId = null,
        toAccountId = null,
        reviewFlags = com.unifiedledger.application.IMPORT_ROUTE_REVIEW_FLAG_REFUND_FALLBACK_UNLINKED,
    )

    private fun refundWiredUseCases(): Pair<ImportConfirmUseCaseSet, ConfirmImportCandidate> {
        val refundUseCase = stubUseCase()
        return ImportConfirmUseCaseSet(
            ordinaryFlow = stubUseCase(),
            transferFlow = stubUseCase(),
            creditExpense = stubUseCase(),
            creditRepayment = stubUseCase(),
            mixedPayment = stubUseCase(),
            refundReceipt = refundUseCase,
        ) to refundUseCase
    }

    @Test
    fun aLinkedRefundRouteFrozesTheOriginalAndInheritedCategoryAndDispatchesTheRefundUseCase() {
        val refundRoute = linkedRefundRoute()
        val refundRow = refundRow("c-refund", route = refundRoute)
        val snapshot = importBatchRouteSnapshot(refundRow)!!
        // The authorization freeze carries all three facts the confirmation re-checks; the
        // persisted route itself stores NO category (a refund inherits it at confirmation).
        assertEquals("tx-original-1", snapshot.originalTransactionId)
        assertEquals("category-food", snapshot.inheritedCategoryId)
        assertEquals("asset-receipt", snapshot.fundingAccountId?.value)
        assertNull(snapshot.categoryId)

        val (useCases, refundUseCase) = refundWiredUseCases()
        val rows = ImportReviewRowsResult.Rows(listOf(refundRow))
        val item =
            ImportBatchItem(
                candidateId = ImportCandidateId("c-refund"),
                requestId = ImportRequestId("request-c-refund"),
                route = snapshot,
                expectedContentHash = refundRow.contentHash,
            )
        val admission =
            assertIs<ImportBatchItemAdmission.Submit>(
                admitImportBatchItem(item, rows, emptyMap(), confirmedAt, useCases, ledgerId, parseAmount, cny),
            )
        assertSame(refundUseCase, admission.useCase)
        assertEquals(
            ImportConfirmDecisionFields.OrdinaryFlow(CategoryId("category-food"), AccountId("asset-receipt")),
            admission.request.decisionFields,
        )
        assertEquals(1, admission.request.routeSequence)
        // Q10.2: the Unknown replay rebuilds the identical request from the SAME frozen snapshot.
        assertEquals(
            admission.request,
            importUnknownCheckContext(item, rows, emptyMap(), confirmedAt, useCases, ledgerId, parseAmount, cny)?.request,
        )
        assertSame(
            refundUseCase,
            importUnknownCheckContext(item, rows, emptyMap(), confirmedAt, useCases, ledgerId, parseAmount, cny)?.useCase,
        )
    }

    @Test
    fun anUnwiredRefundSlotOrAnUnDerivedLinkSkipsTheItemTyped() {
        val refundRow = refundRow("c-refund", route = linkedRefundRoute())
        val rows = ImportReviewRowsResult.Rows(listOf(refundRow))
        val item =
            ImportBatchItem(
                candidateId = ImportCandidateId("c-refund"),
                requestId = ImportRequestId("request-c-refund"),
                route = importBatchRouteSnapshot(refundRow),
                expectedContentHash = refundRow.contentHash,
            )
        // The pre-C1 five-slot set cannot confirm a linked refund: typed skip, zero submit.
        assertEquals(
            ImportBatchItemAdmission.Skip(IMPORT_BATCH_CONFIRM_UNWIRED),
            admitImportBatchItem(item, rows, emptyMap(), confirmedAt, wiredUseCases, ledgerId, parseAmount, cny),
        )
        assertNull(importUnknownCheckContext(item, rows, emptyMap(), confirmedAt, wiredUseCases, ledgerId, parseAmount, cny))

        // A link the read can no longer derive (no original, or no inherited category) is not
        // confirmable and is never preselected — no silent downgrade to the fallback income.
        val unDerived = refundRow("c-refund-lost", route = linkedRefundRoute(originalTransactionId = null))
        assertFalse(importRouteProjectionDataGateAllows(unDerived))
        assertFalse(classifyImportCandidate(unDerived).selectable)
        assertFalse(importReviewRowSelectedByDefault(unDerived))
        assertEquals(
            ImportBatchItemAdmission.Skip(IMPORT_BATCH_ITEM_NOT_CONFIRMABLE),
            admitImportBatchItem(
                item.copy(candidateId = ImportCandidateId("c-refund-lost"), expectedContentHash = unDerived.contentHash),
                ImportReviewRowsResult.Rows(listOf(unDerived)),
                emptyMap(),
                confirmedAt,
                refundWiredUseCases().first,
                ledgerId,
                parseAmount,
                cny,
            ),
        )
    }

    @Test
    fun anExplicitRefundFallbackRouteStaysAnOrdinaryIncomeWithTheUnlinkedMarker() {
        val fallbackRow = refundRow("c-fallback", route = fallbackRoute())
        val snapshot = importBatchRouteSnapshot(fallbackRow)!!
        assertNull(snapshot.originalTransactionId)
        assertNull(snapshot.inheritedCategoryId)
        val rows = ImportReviewRowsResult.Rows(listOf(fallbackRow))
        val item =
            ImportBatchItem(
                candidateId = ImportCandidateId("c-fallback"),
                requestId = ImportRequestId("request-c-fallback"),
                route = snapshot,
                expectedContentHash = fallbackRow.contentHash,
            )
        val admission =
            assertIs<ImportBatchItemAdmission.Submit>(
                admitImportBatchItem(item, rows, emptyMap(), confirmedAt, wiredUseCases, ledgerId, parseAmount, cny),
            )
        // The fallback is an ordinary income at the ledger level, never a refund receipt.
        assertSame(wiredUseCases.ordinaryFlow, admission.useCase)
        assertEquals(
            ImportConfirmDecisionFields.OrdinaryFlow(CategoryId("category-income-refund"), AccountId("asset-receipt")),
            admission.request.decisionFields,
        )
        assertEquals(1, admission.request.routeSequence)
        val summary =
            importBatchConfirmItemSummary(
                ImportBatchConfirmItem(
                    candidateId = ImportCandidateId("c-fallback"),
                    row = fallbackRow,
                    draft = ImportDecisionDraft(),
                    route = snapshot,
                ),
                parseAmount,
                cny,
            )
        assertTrue(summary.contains("退款返款收入"))
        assertTrue(summary.contains("未唯一关联原支出"))
        assertFalse(summary.contains("关联退款（继承原支出分类）"))
    }

    @Test
    fun anUnroutedRefundSourceIsNeverPreselectedOrDispatched() {
        // A refund source has no no-route confirmation: the data gate refuses a plain ordinary
        // confirm, so the UI neither preselects nor dispatches it without a refund route.
        val pendingRefund = refundRow("c-refund-pending", status = "pending_confirmation")
        assertFalse(importReviewRowSelectedByDefault(pendingRefund.copy(sessionDefaultSelected = true)))
        assertEquals(
            ImportBatchItemAdmission.Skip(IMPORT_BATCH_ITEM_NOT_CONFIRMABLE),
            admitImportBatchItem(
                ImportBatchItem(
                    candidateId = ImportCandidateId("c-refund-pending"),
                    requestId = ImportRequestId("request-c-refund-pending"),
                    draft = completeOrdinaryDraft(),
                    expectedContentHash = pendingRefund.contentHash,
                ),
                ImportReviewRowsResult.Rows(listOf(pendingRefund)),
                emptyMap(),
                confirmedAt,
                wiredUseCases,
                ledgerId,
                parseAmount,
                cny,
            ),
        )
        // With a stored fallback route the same row becomes confirmable (the explicit decision).
        val routedRefund = refundRow("c-refund-routed", route = fallbackRoute(), status = "pending_confirmation")
        assertTrue(importReviewRowSelectedByDefault(routedRefund))
    }

    @Test
    fun aReSavedRefundRevisionPreviewsAndDispatchesLikeAPrimaryOne() {
        // D-372 route re-decision: once the user explicitly re-saves, the NEW revision is the authorization
        // input exactly like a first one — its sequence, inherited category and destination are
        // frozen into the snapshot and the linked-refund use case confirms it.
        val reSavedRow = refundRow("c-refund-resaved", route = linkedRefundRoute(sequence = 2))
        val snapshot = importBatchRouteSnapshot(reSavedRow)!!
        assertEquals(2, snapshot.sequence)
        val (useCases, refundUseCase) = refundWiredUseCases()
        val rows = ImportReviewRowsResult.Rows(listOf(reSavedRow))
        val item =
            ImportBatchItem(
                candidateId = ImportCandidateId("c-refund-resaved"),
                requestId = ImportRequestId("request-c-refund-resaved"),
                route = snapshot,
                expectedContentHash = reSavedRow.contentHash,
            )
        val admission =
            assertIs<ImportBatchItemAdmission.Submit>(
                admitImportBatchItem(item, rows, emptyMap(), confirmedAt, useCases, ledgerId, parseAmount, cny),
            )
        assertSame(refundUseCase, admission.useCase)
        assertEquals(2, admission.request.routeSequence)
        assertEquals(
            admission.request,
            importUnknownCheckContext(item, rows, emptyMap(), confirmedAt, useCases, ledgerId, parseAmount, cny)?.request,
        )
        assertTrue(
            importBatchConfirmItemSummary(
                ImportBatchConfirmItem(ImportCandidateId("c-refund-resaved"), reSavedRow, ImportDecisionDraft(), snapshot),
                parseAmount,
                cny,
            ).contains("已存路线 #2"),
        )
    }

    @Test
    fun theLinkedRefundPreviewNamesTheOriginalItsInheritedCategoryAndTheDestination() {
        val refundRoute = linkedRefundRoute(sequence = 3)
        val summary =
            importBatchConfirmItemSummary(
                ImportBatchConfirmItem(
                    candidateId = ImportCandidateId("c-refund"),
                    row = refundRow("c-refund", route = refundRoute),
                    draft = ImportDecisionDraft(),
                    route = importBatchRouteSnapshot(refundRow("c-refund", route = refundRoute)),
                ),
                parseAmount,
                cny,
            )
        assertTrue(summary.contains("已存路线 #3"))
        assertTrue(summary.contains("关联退款（继承原支出分类）"))
        assertTrue(summary.contains("原交易 tx-original-1"))
        assertTrue(summary.contains("继承分类 category-food"))
        assertTrue(summary.contains("到账账户 asset-receipt"))
        assertTrue(summary.contains("路线已完整"))
        assertTrue(summary.contains("不记普通收入"))
        // A missing derived category is visible in the preview as an incomplete route, and the
        // dispatch admission refuses it instead of submitting half-built decision fields.
        val incomplete =
            importBatchConfirmItemSummary(
                ImportBatchConfirmItem(
                    candidateId = ImportCandidateId("c-refund-lost"),
                    row = refundRow("c-refund-lost", route = linkedRefundRoute(inheritedCategoryId = null)),
                    draft = ImportDecisionDraft(),
                    route = importBatchRouteSnapshot(refundRow("c-refund-lost", route = linkedRefundRoute(inheritedCategoryId = null))),
                ),
                parseAmount,
                cny,
            )
        assertTrue(incomplete.contains("路线字段未补全"))
    }

    // ---- D-376 batch 2: the route pre-append + confirm two-step leg ----

    private fun preAppendRouteSnapshot(): ImportBatchRouteSnapshot =
        ImportBatchRouteSnapshot(
            sequence = 1,
            kind = com.unifiedledger.application.ImportRouteKind.ORDINARY_EXPENSE,
            categoryId = CategoryId("category-food"),
            fundingAccountId = AccountId("asset-payment"),
            fromAccountId = null,
            toAccountId = null,
            reviewFlags = null,
        )

    private fun missingLegRow(candidateId: String): ImportReviewRow = row(candidateId, candidateKind = "transfer_flow_missing_leg", directionToken = "out")

    private fun missingLegDrafts(candidateId: String): Map<ImportCandidateId, ImportDecisionDraft> = mapOf(ImportCandidateId(candidateId) to completeOrdinaryDraft())

    private fun assertConfirmedAfterPreAppend(
        useCases: ImportConfirmUseCaseSet? = wiredUseCases,
        execute: (ImportCandidateConfirmRequest) -> ImportCandidateDecisionResult,
    ): Pair<ImportBatchDispatchRun, List<ImportBatchDispatchResult>> {
        val candidateId = "c-route"
        val rows = ImportReviewRowsResult.Rows(listOf(missingLegRow(candidateId)))
        val loop =
            ImportBatchDispatchLoop(
                items = listOf(batchItem(candidateId)),
                rows = rows,
                drafts = missingLegDrafts(candidateId),
                confirmedAt = confirmedAt,
                useCases = useCases,
                ledgerId = ledgerId,
                parseAmount = parseAmount,
                defaultCurrency = cny,
                preAppendRoute = { _, _, _ -> ImportBatchRoutePreAppendOutcome.Ready(preAppendRouteSnapshot()) },
            )
        val results = mutableListOf<ImportBatchDispatchResult>()
        val run = loop.run(dispatch = { results += it }, execute = { _, request -> execute(request) })
        return run to results
    }

    @Test
    fun aPreAppendedRouteConfirmsAsConfirmed() {
        var executions = 0
        val (run, results) =
            assertConfirmedAfterPreAppend { request ->
                executions += 1
                ImportCandidateDecisionResult.Accepted(receipt(request.candidateId.value), emptyList())
            }

        assertEquals(ImportBatchDispatchRun.Completed, run)
        assertEquals(1, executions)
        val result = results.single()
        assertIs<ImportBatchItemOutcome.Confirmed>(result.outcome)
        assertEquals(preAppendRouteSnapshot(), result.item.route)
    }

    @Test
    fun aPreAppendedRouteFollowedByARejectedConfirmIsNeverConfirmed() {
        val (run, results) =
            assertConfirmedAfterPreAppend { request ->
                ImportCandidateDecisionResult.Rejected(SpineDiagnostics.candidateNotPending(request.candidateId))
            }

        assertEquals(ImportBatchDispatchRun.Completed, run)
        val result = results.single()
        assertIs<ImportBatchItemOutcome.Rejected>(result.outcome)
        assertEquals(0, results.count { it.outcome is ImportBatchItemOutcome.Confirmed })
        assertEquals(preAppendRouteSnapshot(), result.item.route)
    }

    @Test
    fun aPreAppendedRouteWithAnUnwiredConfirmIsSkippedAndNeverConfirmed() {
        var executions = 0
        val (run, results) =
            assertConfirmedAfterPreAppend(useCases = null) {
                executions += 1
                ImportCandidateDecisionResult.Accepted(receipt(it.candidateId.value), emptyList())
            }

        assertEquals(ImportBatchDispatchRun.Completed, run)
        assertEquals(0, executions)
        val skipped = assertIs<ImportBatchItemOutcome.Skipped>(results.single().outcome)
        assertEquals(IMPORT_BATCH_CONFIRM_UNWIRED, skipped.code)
        assertEquals(0, results.count { it.outcome is ImportBatchItemOutcome.Confirmed })
    }

    @Test
    fun aPreAppendedRouteWithAThrownConfirmIsUnknownAndReplayable() {
        val (run, results) =
            assertConfirmedAfterPreAppend {
                throw IllegalStateException("synthetic handover failure")
            }

        val paused = assertIs<ImportBatchDispatchRun.PausedAtUnknown>(run)
        assertEquals(preAppendRouteSnapshot(), paused.unknownItem.route)
        val result = results.single()
        assertSame(ImportBatchItemOutcome.Unknown, result.outcome)
        assertEquals(0, results.count { it.outcome is ImportBatchItemOutcome.Confirmed })

        val context =
            importUnknownCheckContext(
                item = result.item,
                rows = ImportReviewRowsResult.Rows(listOf(missingLegRow("c-route"))),
                drafts = missingLegDrafts("c-route"),
                confirmedAt = confirmedAt,
                useCases = wiredUseCases,
                ledgerId = ledgerId,
                parseAmount = parseAmount,
                defaultCurrency = cny,
            )
        assertEquals(1, context?.request?.routeSequence, "the replay must reuse the appended route sequence")
    }

    @Test
    fun aPreAppendRejectionFinishesTheItemWithoutCallingConfirm() {
        var executions = 0
        val rows = ImportReviewRowsResult.Rows(listOf(missingLegRow("c-route")))
        val loop =
            ImportBatchDispatchLoop(
                items = listOf(batchItem("c-route")),
                rows = rows,
                drafts = missingLegDrafts("c-route"),
                confirmedAt = confirmedAt,
                useCases = wiredUseCases,
                ledgerId = ledgerId,
                parseAmount = parseAmount,
                defaultCurrency = cny,
                preAppendRoute = { _, _, _ -> ImportBatchRoutePreAppendOutcome.Rejected("SPINE_ROUTE_SEQUENCE_STALE") },
            )
        val results = mutableListOf<ImportBatchDispatchResult>()
        val run =
            loop.run(
                dispatch = { results += it },
                execute = { _, _ ->
                    executions += 1
                    ImportCandidateDecisionResult.Accepted(receipt("c-route"), emptyList())
                },
            )

        assertEquals(ImportBatchDispatchRun.Completed, run)
        assertEquals(0, executions)
        val rejected = assertIs<ImportBatchItemOutcome.Rejected>(results.single().outcome)
        assertEquals("SPINE_ROUTE_SEQUENCE_STALE", rejected.code)
    }

    @Test
    fun aPreAppendSkipFinishesTheItemWithoutCallingConfirm() {
        var executions = 0
        val rows = ImportReviewRowsResult.Rows(listOf(missingLegRow("c-route")))
        val loop =
            ImportBatchDispatchLoop(
                items = listOf(batchItem("c-route")),
                rows = rows,
                drafts = missingLegDrafts("c-route"),
                confirmedAt = confirmedAt,
                useCases = wiredUseCases,
                ledgerId = ledgerId,
                parseAmount = parseAmount,
                defaultCurrency = cny,
                preAppendRoute = { _, _, _ -> ImportBatchRoutePreAppendOutcome.Skipped(IMPORT_BATCH_DECISION_INCOMPLETE) },
            )
        val results = mutableListOf<ImportBatchDispatchResult>()
        loop.run(
            dispatch = { results += it },
            execute = { _, _ ->
                executions += 1
                ImportCandidateDecisionResult.Accepted(receipt("c-route"), emptyList())
            },
        )

        assertEquals(0, executions)
        val skipped = assertIs<ImportBatchItemOutcome.Skipped>(results.single().outcome)
        assertEquals(IMPORT_BATCH_DECISION_INCOMPLETE, skipped.code)
    }

    @Test
    fun aPreAppendUnknownPausesWithoutCallingConfirm() {
        var executions = 0
        val rows = ImportReviewRowsResult.Rows(listOf(missingLegRow("c-route")))
        val loop =
            ImportBatchDispatchLoop(
                items = listOf(batchItem("c-route"), batchItem("c-later")),
                rows = rows,
                drafts = missingLegDrafts("c-route"),
                confirmedAt = confirmedAt,
                useCases = wiredUseCases,
                ledgerId = ledgerId,
                parseAmount = parseAmount,
                defaultCurrency = cny,
                preAppendRoute = { _, _, _ -> ImportBatchRoutePreAppendOutcome.Unknown },
            )
        val results = mutableListOf<ImportBatchDispatchResult>()
        val run =
            loop.run(
                dispatch = { results += it },
                execute = { _, _ ->
                    executions += 1
                    ImportCandidateDecisionResult.Accepted(receipt("c-route"), emptyList())
                },
            )

        assertIs<ImportBatchDispatchRun.PausedAtUnknown>(run)
        assertEquals(0, executions)
        assertEquals(1, results.size)
        assertSame(ImportBatchItemOutcome.Unknown, results.single().outcome)
    }

    // ---- D-376 batch 2 rework: incomplete refund rows enter the pre-append leg (B-1/B-2/B-3) ----

    private fun incompleteRefundRow(candidateId: String): ImportReviewRow =
        row(
            candidateId,
            candidateStatus = "incomplete",
            statusToken = com.unifiedledger.application.IMPORT_REFUND_SETTLED_STATUS_TOKEN,
            directionToken = "in",
            fundingRuleId = "wechat-refund-income-v1",
            sessionFormatId = "wechat-xlsx",
        )

    private fun refundUseCases(): ImportConfirmUseCaseSet =
        ImportConfirmUseCaseSet(
            ordinaryFlow = stubUseCase(),
            transferFlow = stubUseCase(),
            creditExpense = stubUseCase(),
            creditRepayment = stubUseCase(),
            mixedPayment = stubUseCase(),
            refundReceipt = stubUseCase(),
        )

    private fun refundFallbackSnapshot(): ImportBatchRouteSnapshot =
        ImportBatchRouteSnapshot(
            sequence = 1,
            kind = com.unifiedledger.application.ImportRouteKind.REFUND_FALLBACK_INCOME,
            categoryId = CategoryId("category-food"),
            fundingAccountId = AccountId("asset-payment"),
            fromAccountId = null,
            toAccountId = null,
            reviewFlags = null,
        )

    private fun refundReceiptSnapshot(): ImportBatchRouteSnapshot =
        ImportBatchRouteSnapshot(
            sequence = 1,
            kind = com.unifiedledger.application.ImportRouteKind.REFUND_RECEIPT,
            categoryId = null,
            fundingAccountId = AccountId("asset-payment"),
            fromAccountId = null,
            toAccountId = null,
            reviewFlags = null,
            originalTransactionId = "tx-original",
            inheritedCategoryId = "category-food",
        )

    private fun runIncompleteRefund(
        snapshot: ImportBatchRouteSnapshot,
        useCases: ImportConfirmUseCaseSet? = refundUseCases(),
        execute: (ImportCandidateConfirmRequest) -> ImportCandidateDecisionResult,
    ): Triple<ImportBatchDispatchRun, List<ImportBatchDispatchResult>, Int> {
        val candidateId = "c-refund-incomplete"
        val rows = ImportReviewRowsResult.Rows(listOf(incompleteRefundRow(candidateId)))
        var preAppendCalls = 0
        val loop =
            ImportBatchDispatchLoop(
                items = listOf(batchItem(candidateId)),
                rows = rows,
                drafts = mapOf(ImportCandidateId(candidateId) to ImportDecisionDraft(fundingAccountId = AccountId("asset-payment"), categoryId = CategoryId("category-food"))),
                confirmedAt = confirmedAt,
                useCases = useCases,
                ledgerId = ledgerId,
                parseAmount = parseAmount,
                defaultCurrency = cny,
                preAppendRoute = { _, _, _ ->
                    preAppendCalls += 1
                    ImportBatchRoutePreAppendOutcome.Ready(snapshot)
                },
            )
        val results = mutableListOf<ImportBatchDispatchResult>()
        val run = loop.run(dispatch = { results += it }, execute = { _, request -> execute(request) })
        return Triple(run, results, preAppendCalls)
    }

    @Test
    fun anIncompleteRefundRowPreAppendsTheFallbackRouteAndConfirms() {
        var executions = 0
        val (run, results, preAppendCalls) =
            runIncompleteRefund(refundFallbackSnapshot()) { request ->
                executions += 1
                ImportCandidateDecisionResult.Accepted(receipt(request.candidateId.value), emptyList())
            }

        assertEquals(ImportBatchDispatchRun.Completed, run)
        assertEquals(1, preAppendCalls)
        assertEquals(1, executions)
        val result = results.single()
        assertIs<ImportBatchItemOutcome.Confirmed>(result.outcome)
        assertEquals(refundFallbackSnapshot(), result.item.route)
    }

    @Test
    fun anIncompleteRefundRowPreAppendsTheLinkedReceiptRouteAndConfirms() {
        var executions = 0
        val (run, results, preAppendCalls) =
            runIncompleteRefund(refundReceiptSnapshot()) { request ->
                executions += 1
                ImportCandidateDecisionResult.Accepted(receipt(request.candidateId.value), emptyList())
            }

        assertEquals(ImportBatchDispatchRun.Completed, run)
        assertEquals(1, preAppendCalls)
        assertEquals(1, executions)
        val result = results.single()
        assertIs<ImportBatchItemOutcome.Confirmed>(result.outcome)
        val route = result.item.route
        assertEquals(refundReceiptSnapshot(), route)
        assertEquals(1, route?.sequence)
    }

    @Test
    fun anEffectiveRowWithAPreAppendedRouteClassifiesAsSelectable() {
        val row = incompleteRefundRow("c-route-effective")
        assertFalse(classifyImportCandidate(row).selectable, "an unrouted incomplete row keeps the red line")

        val projection = refundFallbackSnapshot().toImportRouteProjection()
        val effective = row.copy(route = projection)

        assertTrue(classifyImportCandidate(effective).selectable, "the effective routed row enters the decision matrix")
        assertEquals(1, projection.sequence)
        assertEquals("category-food", projection.categoryId)
        assertEquals("asset-payment", projection.fundingAccountId)
        assertEquals(com.unifiedledger.application.ImportRouteKind.REFUND_FALLBACK_INCOME, projection.kind)
    }

    @Test
    fun anIncompleteRefundRouteFollowedByARejectedConfirmIsNeverConfirmed() {
        val (run, results, _) =
            runIncompleteRefund(refundFallbackSnapshot()) { request ->
                ImportCandidateDecisionResult.Rejected(SpineDiagnostics.candidateNotPending(request.candidateId))
            }

        assertEquals(ImportBatchDispatchRun.Completed, run)
        val result = results.single()
        assertIs<ImportBatchItemOutcome.Rejected>(result.outcome)
        assertEquals(0, results.count { it.outcome is ImportBatchItemOutcome.Confirmed })
        assertEquals(refundFallbackSnapshot(), result.item.route)
    }

    @Test
    fun anIncompleteRefundRouteFollowedByAThrownConfirmIsUnknownAndReplayable() {
        val (run, results, _) =
            runIncompleteRefund(refundReceiptSnapshot()) {
                throw IllegalStateException("synthetic handover failure")
            }

        val paused = assertIs<ImportBatchDispatchRun.PausedAtUnknown>(run)
        assertEquals(refundReceiptSnapshot(), paused.unknownItem.route)
        assertSame(ImportBatchItemOutcome.Unknown, results.single().outcome)
        assertEquals(0, results.count { it.outcome is ImportBatchItemOutcome.Confirmed })

        val context =
            importUnknownCheckContext(
                item = results.single().item,
                rows = ImportReviewRowsResult.Rows(listOf(incompleteRefundRow("c-refund-incomplete"))),
                drafts = emptyMap(),
                confirmedAt = confirmedAt,
                useCases = refundUseCases(),
                ledgerId = ledgerId,
                parseAmount = parseAmount,
                defaultCurrency = cny,
            )
        assertEquals(1, context?.request?.routeSequence)
    }

    @Test
    fun ineligibleUnroutedRowsNeverReachThePreAppendCallback() {
        val noFunds =
            incompleteRefundRow("c-nofunds").copy(
                fundingState = ImportFundingState.NO_FUNDS,
                duplicateStatus = ImportDuplicateStatus.DEFERRED,
            )
        val confirmedDuplicate =
            row(
                "c-confirmed-duplicate",
                candidateKind = "transfer_flow_missing_leg",
                directionToken = "out",
                duplicateStatus = ImportDuplicateStatus.CONFIRMED_DUPLICATE,
            )
        val usedForReconciliation =
            row(
                "c-used",
                candidateKind = "transfer_flow_missing_leg",
                directionToken = "out",
                usedForReconciliation = true,
            )
        val unsupportedFormat =
            row(
                "c-unsupported",
                candidateStatus = "incomplete",
                statusToken = com.unifiedledger.application.IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                directionToken = "in",
                fundingRuleId = "wechat-refund-income-v1",
                sessionFormatId = "cmb-csv",
            )
        val rows = ImportReviewRowsResult.Rows(listOf(noFunds, confirmedDuplicate, usedForReconciliation, unsupportedFormat))
        var preAppendCalls = 0
        val loop =
            ImportBatchDispatchLoop(
                items = rows.rows.map { batchItem(it.candidateId.value) },
                rows = rows,
                drafts = emptyMap(),
                confirmedAt = confirmedAt,
                useCases = refundUseCases(),
                ledgerId = ledgerId,
                parseAmount = parseAmount,
                defaultCurrency = cny,
                preAppendRoute = { _, _, _ ->
                    preAppendCalls += 1
                    ImportBatchRoutePreAppendOutcome.Ready(refundFallbackSnapshot())
                },
            )
        val results = mutableListOf<ImportBatchDispatchResult>()
        val run = loop.run(dispatch = { results += it }, execute = { _, _ -> error("no confirm may run") })

        assertEquals(ImportBatchDispatchRun.Completed, run)
        assertEquals(0, preAppendCalls)
        assertEquals(4, results.size)
        assertTrue(results.all { it.outcome is ImportBatchItemOutcome.Skipped })
    }
}
