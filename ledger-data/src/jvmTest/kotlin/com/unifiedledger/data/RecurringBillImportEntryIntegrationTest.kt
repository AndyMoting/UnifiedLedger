package com.unifiedledger.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.BindReconciliationEvidence
import com.unifiedledger.application.CatalogAdmissionReader
import com.unifiedledger.application.ConfirmImportCandidate
import com.unifiedledger.application.ConfirmReconciliationLink
import com.unifiedledger.application.ConfirmationId
import com.unifiedledger.application.ConfirmedExpenseTransactionFactory
import com.unifiedledger.application.ConfirmedManualExpenseCommit
import com.unifiedledger.application.ConfirmedManualExpenseCommitIds
import com.unifiedledger.application.ConfirmedManualExpenseIdSource
import com.unifiedledger.application.DecideRecurringBillMatchCandidate
import com.unifiedledger.application.ExecuteConfirmedManualExpense
import com.unifiedledger.application.ExecuteImportIntake
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateDecisionResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCandidateRejectRequest
import com.unifiedledger.application.ImportCommitIds
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportConfirmationId
import com.unifiedledger.application.ImportContentFingerprint
import com.unifiedledger.application.ImportDuplicateCandidateId
import com.unifiedledger.application.ImportDuplicateIntakeIds
import com.unifiedledger.application.ImportEvidenceId
import com.unifiedledger.application.ImportFormalIds
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportIdSource
import com.unifiedledger.application.ImportIntakeIdSource
import com.unifiedledger.application.ImportIntakeIds
import com.unifiedledger.application.ImportIntakeRequest
import com.unifiedledger.application.ImportIntakeResult
import com.unifiedledger.application.ImportRecordKind
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportResolvedSourceFacts
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportSessionUndoIdSource
import com.unifiedledger.application.ImportSessionUndoPreviewResult
import com.unifiedledger.application.ImportSessionUndoRefundDependency
import com.unifiedledger.application.ImportSessionUndoRefundDependencyReader
import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.application.ImportSessionUndoResult
import com.unifiedledger.application.ImportSessionUndoVoidIds
import com.unifiedledger.application.ImportSourceFacts
import com.unifiedledger.application.ImportSourceId
import com.unifiedledger.application.ImportStatusHistoryId
import com.unifiedledger.application.ImportStatusIdSource
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.LinkRecurringBillOccurrence
import com.unifiedledger.application.LinkRecurringBillOccurrenceRequest
import com.unifiedledger.application.OrdinaryFlowFormalFactory
import com.unifiedledger.application.P801AccountReconciliationPageResult
import com.unifiedledger.application.P801BindEvidenceRequest
import com.unifiedledger.application.P801BindEvidenceResult
import com.unifiedledger.application.P801CandidateProposalResult
import com.unifiedledger.application.P801ConfirmLinkInput
import com.unifiedledger.application.P801ConfirmLinkResult
import com.unifiedledger.application.ProposeReconciliationCandidates
import com.unifiedledger.application.RecurringBillAutoPostResult
import com.unifiedledger.application.RecurringBillEvidenceKind
import com.unifiedledger.application.RecurringBillImportMatchFacts
import com.unifiedledger.application.RecurringBillImportMatchOccurrence
import com.unifiedledger.application.RecurringBillImportMatchPlan
import com.unifiedledger.application.RecurringBillMatchCandidateRecord
import com.unifiedledger.application.RecurringBillMatchCandidateState
import com.unifiedledger.application.RecurringBillOccurrenceRecord
import com.unifiedledger.application.RecurringBillOperationResult
import com.unifiedledger.application.RecurringBillOperations
import com.unifiedledger.application.RecurringBillPlanInput
import com.unifiedledger.application.RefreshRecurringBillOccurrences
import com.unifiedledger.application.RefreshRecurringBillOccurrencesRequest
import com.unifiedledger.application.RejectImportCandidate
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.ResolveManualExpenseCommitStatus
import com.unifiedledger.application.SetRecurringBillAutoPostAuthorization
import com.unifiedledger.application.UnlinkRecurringBillOccurrence
import com.unifiedledger.application.UnlinkRecurringBillOccurrenceRequest
import com.unifiedledger.application.UpdateRecurringBillPlan
import com.unifiedledger.application.isSettledImportReview
import com.unifiedledger.application.recurringBillAcceptedImportCandidateIsTrusted
import com.unifiedledger.application.recurringBillImportEvidenceRef
import com.unifiedledger.application.recurringBillImportMatchFacts
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.AssetPaidOrdinaryExpenseCommand
import com.unifiedledger.domain.AssetPaidOrdinaryExpenseIds
import com.unifiedledger.domain.Category
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.PostingSetId
import com.unifiedledger.domain.RecurringBillAmountKind
import com.unifiedledger.domain.RecurringBillCadence
import com.unifiedledger.domain.RecurringBillDate
import com.unifiedledger.domain.RecurringBillHandlingMode
import com.unifiedledger.domain.RecurringBillOccurrenceKey
import com.unifiedledger.domain.RecurringBillOccurrenceStage
import com.unifiedledger.domain.RecurringBillPlanId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionTimes
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.createAssetPaidOrdinaryExpense
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * B14 F01/F02 end-to-end import confirmation evidence against real SQLite: pure matching is
 * evaluated inside the same confirm transaction that writes the formal transaction, candidates
 * and claims roll back with any failure, replay returns the original receipt, and session undo
 * releases the link/claim and returns the occurrence to manual review.
 */
class RecurringBillImportEntryIntegrationTest {
    private val ledgerId = LedgerId("ledger-b14-import")
    private val cny = CurrencyUnit("CNY", 2)
    private val expenseCategory = CategoryId("category-food")
    private val incomeCategory = CategoryId("category-salary")
    private val assetAccount = AccountId("account-asset-a")
    private val assetAccountB = AccountId("account-asset-b")
    private val expenseAccount = AccountId("expense-account-food")
    private val incomeAccount = AccountId("income-account-salary")
    private val fingerprint = ImportContentFingerprint()

    private data class Imported(
        val candidateId: ImportCandidateId,
        val contentHash: String,
        val requestId: String,
        val sourceId: String,
        val inputRef: String,
        val ordinal: Int,
    )

    private fun newDriver(): JdbcSqliteDriver {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        LedgerDatabase.Schema.create(driver)
        return driver
    }

    private fun exec(
        driver: JdbcSqliteDriver,
        sql: String,
    ) {
        driver.execute(null, sql, 0)
    }

    private fun seedCatalogRows(driver: JdbcSqliteDriver) {
        val ledger = ledgerId.value
        exec(driver, "INSERT INTO catalog_version VALUES ('$ledger', 1)")
        exec(driver, "INSERT INTO catalog_account VALUES ('$ledger','${assetAccount.value}','asset','ASSET','CNY',2,1,1,NULL,0,1)")
        exec(driver, "INSERT INTO catalog_account VALUES ('$ledger','${assetAccountB.value}','asset','ASSET','CNY',2,1,1,NULL,0,1)")
        exec(driver, "INSERT INTO catalog_account VALUES ('$ledger','${expenseAccount.value}','expense','EXPENSE','CNY',2,0,0,NULL,1,1)")
        exec(driver, "INSERT INTO catalog_account VALUES ('$ledger','${incomeAccount.value}','income','INCOME','CNY',2,0,0,NULL,1,1)")
        exec(driver, "INSERT INTO catalog_category VALUES ('$ledger','category-primary-food','EXPENSE',NULL,NULL,1)")
        exec(driver, "INSERT INTO catalog_category VALUES ('$ledger','${expenseCategory.value}','EXPENSE','category-primary-food','${expenseAccount.value}',1)")
        exec(driver, "INSERT INTO catalog_category VALUES ('$ledger','category-primary-salary','INCOME',NULL,NULL,1)")
        exec(driver, "INSERT INTO catalog_category VALUES ('$ledger','category-salary','INCOME','category-primary-salary','${incomeAccount.value}',1)")
    }

    private fun catalog(): LedgerCatalog =
        when (
            val result =
                LedgerCatalog.create(
                    accounts =
                        listOf(
                            Account(assetAccount, ledgerId, AccountKind.ASSET, cny, ownedByUser = true, realAccount = true),
                            Account(assetAccountB, ledgerId, AccountKind.ASSET, cny, ownedByUser = true, realAccount = true),
                            Account(expenseAccount, ledgerId, AccountKind.EXPENSE, cny, ownedByUser = false, realAccount = false),
                            Account(incomeAccount, ledgerId, AccountKind.INCOME, cny, ownedByUser = false, realAccount = false),
                        ),
                    categories =
                        listOf(
                            Category(CategoryId("category-primary-food"), ledgerId, parentId = null, postingAccountId = null, active = true, kind = CategoryKind.EXPENSE),
                            Category(expenseCategory, ledgerId, parentId = CategoryId("category-primary-food"), postingAccountId = expenseAccount, active = true, kind = CategoryKind.EXPENSE),
                            Category(CategoryId("category-primary-salary"), ledgerId, parentId = null, postingAccountId = null, active = true, kind = CategoryKind.INCOME),
                            Category(CategoryId("category-salary"), ledgerId, parentId = CategoryId("category-primary-salary"), postingAccountId = incomeAccount, active = true, kind = CategoryKind.INCOME),
                        ),
                )
        ) {
            is DomainResult.Success -> result.value
            is DomainResult.Failure -> error("catalog failure: ${result.violation}")
        }

    private fun parseDate(text: String): RecurringBillDate {
        val parts = text.split('-')
        return RecurringBillDate(parts[0].toInt(), parts[1].toInt(), parts[2].toInt())
    }

    private fun occurrenceKey(
        planId: String,
        cadence: String,
        creationDate: String,
    ): String =
        RecurringBillOccurrenceKey
            .forPeriod(
                ledgerId = ledgerId,
                planId = RecurringBillPlanId(planId),
                cadence = RecurringBillCadence.valueOf(cadence),
                scheduledDate = parseDate(creationDate),
            ).value

    private fun seedPlan(
        driver: JdbcSqliteDriver,
        planId: String = "plan-rent",
        anchorDate: String = "2026-11-02",
        occurrenceDate: String = anchorDate,
        occurrenceStage: String = "UPCOMING",
        amountMinor: Long = 5_000L,
        cadence: String = "MONTHLY",
        currencyCode: String = "CNY",
        currencyPrecision: Int = 2,
        paused: Int = 0,
        handlingMode: String = "REMIND_ONLY",
        autoPostAuthorized: Int = 0,
        categoryId: String = expenseCategory.value,
        accountId: String = assetAccount.value,
    ) {
        val ledger = ledgerId.value
        exec(
            driver,
            "INSERT INTO recurring_bill_plan(ledger_id, plan_id, name, current_revision, created_at, updated_at) " +
                "VALUES ('$ledger','$planId','房租',1,'2026-11-01T00:00:00Z','2026-11-01T00:00:00Z')",
        )
        exec(
            driver,
            "INSERT INTO recurring_bill_plan_revision(ledger_id, plan_id, revision, cadence, anchor_date, " +
                "amount_kind, fixed_amount_minor, currency_code, currency_precision, handling_mode, " +
                "auto_post_authorized, paused, effective_from, effective_until, payment_account_id, " +
                "category_id, note, created_at) VALUES ('$ledger','$planId',1,'$cadence','$anchorDate'," +
                "'FIXED',$amountMinor,'$currencyCode',$currencyPrecision,'$handlingMode',$autoPostAuthorized,$paused," +
                "'$anchorDate',NULL,'$accountId','$categoryId','','2026-11-01T00:00:00Z')",
        )
        val key = occurrenceKey(planId, cadence, anchorDate)
        exec(
            driver,
            "INSERT INTO recurring_bill_occurrence(ledger_id, plan_id, occurrence_key, scheduled_date, " +
                "plan_revision, stage, auto_post_eligible, is_overdue_no_backfill, created_at, updated_at) " +
                "VALUES ('$ledger','$planId','$key','$occurrenceDate',1,'$occurrenceStage',0,0," +
                "'2026-11-01T00:00:00Z','2026-11-01T00:00:00Z')",
        )
    }

    private fun sourceFacts(
        amountMinor: Long,
        occurredAt: String,
        direction: String,
        currencyCode: String = "CNY",
        currencyPrecision: Int = 2,
        statusToken: String = "settled",
        fundingRuleId: String = "b14-test-rule",
    ): ImportSourceFacts =
        ImportSourceFacts(
            amountMinor = amountMinor,
            currencyCode = currencyCode,
            currencyPrecision = currencyPrecision,
            occurredAt = occurredAt,
            directionToken = direction,
            statusToken = statusToken,
            fundingState = ImportFundingState.SETTLED,
            fundingRuleId = fundingRuleId,
            fundingRuleVersion = 1,
        )

    private fun intake(
        store: SqlDelightImportSpineStore,
        requestId: String,
        ordinal: Int,
        amountMinor: Long = 5_000L,
        inputRef: String = "pick-b14",
        occurredAt: String = "2026-11-02T09:00:00+08:00",
        direction: String = "out",
        currencyCode: String = "CNY",
        currencyPrecision: Int = 2,
        statusToken: String = "settled",
        fundingRuleId: String = "b14-test-rule",
    ): Imported {
        val facts =
            sourceFacts(
                amountMinor = amountMinor,
                occurredAt = occurredAt,
                direction = direction,
                currencyCode = currencyCode,
                currencyPrecision = currencyPrecision,
                statusToken = statusToken,
                fundingRuleId = fundingRuleId,
            )
        val intake =
            ExecuteImportIntake(
                store,
                object : ImportIntakeIdSource {
                    override fun next(requiredDuplicateIds: Int): ImportIntakeIds =
                        ImportIntakeIds(
                            sourceId = ImportSourceId("source-$ordinal"),
                            evidenceId = ImportEvidenceId("evidence-$ordinal"),
                            candidateId = ImportCandidateId("candidate-$ordinal"),
                            statusHistoryId = ImportStatusHistoryId("status-intake-$ordinal"),
                            duplicateIds =
                                List(requiredDuplicateIds) { index ->
                                    ImportDuplicateIntakeIds(
                                        candidateId = ImportDuplicateCandidateId("duplicate-candidate-$ordinal-$index"),
                                        statusHistoryId = ImportStatusHistoryId("status-duplicate-$ordinal-$index"),
                                    )
                                },
                        )
                },
                fingerprint,
            ).execute(
                ImportIntakeRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId(requestId)),
                    inputRef = inputRef,
                    recordOrdinal = ordinal,
                    recordKind = ImportRecordKind.ORDINARY_FLOW_SOURCE,
                    facts = facts,
                    completeness = ImportCompleteness.VALID_COMPLETE,
                    candidateGeneratedAt = "2026-11-30T10:00:00+08:00",
                ),
            )
        val accepted = assertIs<ImportIntakeResult.Accepted>(intake)
        return Imported(
            candidateId = accepted.receipt.candidateId,
            contentHash = fingerprint.digest(ImportRecordKind.ORDINARY_FLOW_SOURCE, facts, null),
            requestId = requestId,
            sourceId = "source-$ordinal",
            inputRef = inputRef,
            ordinal = ordinal,
        )
    }

    private fun confirm(
        store: SqlDelightImportSpineStore,
        catalog: LedgerCatalog = catalog(),
        imported: Imported,
        confirmRequestId: String,
        categoryId: CategoryId = expenseCategory,
        fundingAccountId: AccountId = assetAccount,
        explicitConfirmedAt: String = "2026-11-30T10:05:00+08:00",
        routeSequence: Int? = null,
    ): ImportCandidateDecisionResult {
        val commitIds =
            ImportCommitIds(
                confirmationId = ImportConfirmationId("confirmation-$confirmRequestId"),
                statusHistoryId = ImportStatusHistoryId("status-confirm-$confirmRequestId"),
                formalIds =
                    ImportFormalIds(
                        transactionId = TransactionId("tx-$confirmRequestId"),
                        versionId = TransactionVersionId("tx-$confirmRequestId-v1"),
                        postingSetId = PostingSetId("posting-set-$confirmRequestId"),
                        postingIds =
                            listOf(
                                PostingId("posting-$confirmRequestId-0"),
                                PostingId("posting-$confirmRequestId-1"),
                            ),
                    ),
            )
        return ConfirmImportCandidate(
            store,
            ImportIdSource { commitIds },
            OrdinaryFlowFormalFactory(catalog),
            catalog,
        ).execute(
            ImportCandidateConfirmRequest(
                identity = ImportRequestIdentity(ledgerId, ImportRequestId(confirmRequestId)),
                candidateId = imported.candidateId,
                expectedContentHash = imported.contentHash,
                explicitConfirmedAt = explicitConfirmedAt,
                decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(categoryId, fundingAccountId),
                routeSequence = routeSequence,
            ),
        )
    }

    private fun autoPostDueBill(
        driver: JdbcSqliteDriver,
        database: LedgerDatabase,
    ): Pair<RecurringBillOperations, RecurringBillOccurrenceRecord> {
        seedPlan(driver)
        val recurring = SqlDelightRecurringBillStore(database)
        val clock = LedgerClock { Instant.parse("2026-11-02T01:00:00Z") }
        val executeExpense =
            ExecuteConfirmedManualExpense(
                SqlDelightConfirmedManualExpenseCommitPort(database, driver),
                ConfirmedManualExpenseIdSource {
                    ConfirmedManualExpenseCommitIds(
                        confirmationId = ConfirmationId("auto-confirmation"),
                        expenseIds =
                            AssetPaidOrdinaryExpenseIds(
                                transactionId = TransactionId("auto-tx"),
                                versionId = TransactionVersionId("auto-version"),
                                postingSetId = PostingSetId("auto-postings"),
                                expensePostingId = PostingId("auto-expense-leg"),
                                paymentPostingId = PostingId("auto-payment-leg"),
                            ),
                    )
                },
                ConfirmedExpenseTransactionFactory { request, ids ->
                    when (
                        val result =
                            createAssetPaidOrdinaryExpense(
                                catalog(),
                                AssetPaidOrdinaryExpenseCommand(
                                    ledgerId = request.ledgerId,
                                    amount = request.amount,
                                    categoryId = request.categoryId,
                                    paymentAccountId = request.paymentAccountId,
                                    times = TransactionTimes.collapsed(request.occurredAt),
                                ),
                                ids.expenseIds,
                            )
                    ) {
                        is DomainResult.Success -> DomainResult.Success(ConfirmedManualExpenseCommit(ids.confirmationId, result.value))
                        is DomainResult.Failure -> result
                    }
                },
            )
        val operations =
            RecurringBillOperations(
                recurring,
                clock,
                executeExpense,
                ResolveManualExpenseCommitStatus(SqlDelightLedgerCurrentStateReadAdapter(database)),
            )
        val planId = RecurringBillPlanId("plan-rent")
        assertIs<RecurringBillOperationResult.Success<*>>(operations.setAutoPostAuthorization(ledgerId, planId, 1, true))
        val date = parseDate("2026-11-02")
        val due =
            assertIs<RecurringBillOperationResult.Success<List<RecurringBillOccurrenceRecord>>>(
                operations.refreshOccurrences(
                    RefreshRecurringBillOccurrencesRequest(ledgerId, planId, date, date, date),
                ),
            ).value.single()
        assertTrue(due.autoPostEligible)
        assertIs<RecurringBillAutoPostResult.Committed>(operations.executeAutoPost(ledgerId, planId, due.key))
        return operations to due
    }

    private fun assertAutoPostOnly(database: LedgerDatabase) {
        assertEquals(1L, database.ledgerQueries.countTransactions().executeAsOne())
        assertEquals(2L, database.ledgerQueries.countPostings().executeAsOne())
        assertEquals(
            -5_000L,
            database.ledgerQueries
                .currentAccountBalanceSums(ledgerId.value)
                .executeAsList()
                .single {
                    it.account_id == assetAccount.value
                }.total_minor,
        )
    }

    @Test
    fun autoPostFirstThenImportRequiresReviewAndExplicitIndependentDecisionCanStillImport() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            val (operations, due) = autoPostDueBill(driver, database)
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "intake-after-auto", 1, occurredAt = "2026-11-02T01:00:00Z")
            val result =
                assertIs<ImportCandidateDecisionResult.Rejected>(
                    confirm(store, imported = imported, confirmRequestId = "confirm-after-auto"),
                )
            assertEquals("RECURRING_BILL_SETTLED_IMPORT_REVIEW_REQUIRED", result.diagnostic.code)
            assertAutoPostOnly(database)
            assertEquals(0L, database.ledgerQueries.countImportConfirmations().executeAsOne())
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_request"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_source_record"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim WHERE claim_state = 'COMMITTED'"))
            val review =
                operations
                    .overview(ledgerId)
                    .occurrences
                    .single()
                    .candidates
                    .single()
            assertTrue(review.isSettledImportReview)
            assertEquals(TransactionId("auto-tx"), review.transactionId)
            assertEquals(imported.candidateId.value, review.importCandidateId)
            assertEquals(RecurringBillMatchCandidateState.PENDING, review.state)
            assertTrue(operations.store.loadAutoPostReadiness(ledgerId, due.planId).ready)
            assertIs<RecurringBillOperationResult.Rejected>(operations.acceptMatchCandidate(ledgerId, review.candidateId))
            assertIs<ImportCandidateDecisionResult.Rejected>(
                confirm(store, imported = imported, confirmRequestId = "confirm-after-auto"),
            )
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM recurring_bill_match_candidate"))
            // A user confirms that the two same-day/same-amount items are separate actual payments.
            assertIs<RecurringBillOperationResult.Success<*>>(operations.rejectMatchCandidate(ledgerId, review.candidateId))
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(store, imported = imported, confirmRequestId = "confirm-independent"),
            )
            assertEquals(2L, database.ledgerQueries.countTransactions().executeAsOne())
            assertEquals(4L, database.ledgerQueries.countPostings().executeAsOne())
            assertEquals(
                -10_000L,
                database.ledgerQueries
                    .currentAccountBalanceSums(ledgerId.value)
                    .executeAsList()
                    .single {
                        it.account_id == assetAccount.value
                    }.total_minor,
            )
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_link WHERE link_state = 'ACTIVE'"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun autoPostFirstThenActualReconciliationKeepsOneFormalTransactionAndClearsVisibleReview() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            val (operations, due) = autoPostDueBill(driver, database)
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "intake-reconcile-auto", 1, occurredAt = "2026-11-02T01:00:00Z")
            assertIs<ImportCandidateDecisionResult.Rejected>(
                confirm(store, imported = imported, confirmRequestId = "confirm-before-reconcile"),
            )
            val review =
                operations
                    .overview(ledgerId)
                    .occurrences
                    .single()
                    .candidates
                    .single()
            assertTrue(review.isSettledImportReview)
            val projections = SqlDelightEvidenceProjectionStore(database, driver)
            val reconciliation = SqlDelightP408ReconciliationStore(database, driver)
            val read = SqlDelightP801AccountReconciliationReadAdapter(database, projections)
            val ids = P801SequentialIds()
            val clock = LedgerClock { Instant.parse("2026-11-02T02:00:00Z") }
            val binder = BindReconciliationEvidence(read, projections, CatalogAdmissionReader { catalog() }, ids)
            assertIs<P801BindEvidenceResult.Bound>(binder.bind(P801BindEvidenceRequest(ledgerId, "evidence-1", assetAccount, clock.now())))
            val leg =
                assertIs<P801AccountReconciliationPageResult.Success>(
                    read.loadAccountReconciliationPage(ledgerId, assetAccount, after = null),
                ).page.rows.single { it.postingId.value == "auto-payment-leg" }
            val proposal =
                assertIs<P801CandidateProposalResult.Success>(
                    ProposeReconciliationCandidates(read).proposeForAccountLeg(ledgerId, leg),
                ).proposals.single { it.evidence.evidenceId == "evidence-1" }
            assertIs<P801ConfirmLinkResult.Linked>(
                ConfirmReconciliationLink(projections, reconciliation, clock, ids).confirm(
                    P801ConfirmLinkInput(ledgerId, proposal.evidence, proposal.match.candidates.single()),
                ),
            )
            val blocked =
                assertIs<ImportCandidateDecisionResult.Rejected>(
                    confirm(store, imported = imported, confirmRequestId = "confirm-after-reconcile"),
                )
            assertEquals("IMPORT_EVIDENCE_ALREADY_RECONCILED", blocked.diagnostic.code)
            assertAutoPostOnly(database)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM evidence_link WHERE transaction_id = 'auto-tx'"))
            assertTrue(
                operations
                    .overview(ledgerId)
                    .occurrences
                    .single()
                    .candidates
                    .isEmpty(),
            )
            assertIs<RecurringBillOperationResult.Rejected>(operations.rejectMatchCandidate(ledgerId, review.candidateId))
            assertTrue(operations.store.loadAutoPostReadiness(ledgerId, due.planId).ready)
        } finally {
            driver.close()
        }
    }

    @Test
    fun oldReviewCannotAuthorizeImportAfterLinkReplacementAndTerminalSourceHidesReview() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            val (operations, due) = autoPostDueBill(driver, database)
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "intake-replaced-link", 1, occurredAt = "2026-11-02T01:00:00Z")
            assertIs<ImportCandidateDecisionResult.Rejected>(
                confirm(store, imported = imported, confirmRequestId = "before-relink"),
            )
            val old =
                operations
                    .overview(ledgerId)
                    .occurrences
                    .single()
                    .candidates
                    .single()
            assertIs<RecurringBillOperationResult.Success<*>>(operations.rejectMatchCandidate(ledgerId, old.candidateId))
            val link = assertNotNull(operations.store.loadActiveLinkForOccurrence(ledgerId, due.planId, due.key))
            assertIs<RecurringBillOperationResult.Success<*>>(operations.unlinkOccurrence(ledgerId, link.linkId))
            assertTrue(
                operations
                    .overview(ledgerId)
                    .occurrences
                    .single()
                    .candidates
                    .isEmpty(),
            )
            assertIs<RecurringBillOperationResult.Success<*>>(
                operations.linkOccurrence(
                    LinkRecurringBillOccurrenceRequest(
                        ledgerId = ledgerId,
                        planId = due.planId,
                        occurrenceKey = due.key,
                        transactionId = link.transactionId,
                    ),
                ),
            )
            assertIs<ImportCandidateDecisionResult.Rejected>(
                confirm(store, imported = imported, confirmRequestId = "after-relink"),
            )
            val newReview =
                operations
                    .overview(ledgerId)
                    .occurrences
                    .single()
                    .candidates
                    .single()
            assertEquals(RecurringBillMatchCandidateState.PENDING, newReview.state)
            assertFalse(newReview.candidateId == old.candidateId)
            assertAutoPostOnly(database)
            // An explicitly discarded import row no longer needs a duplicate-review decision.
            assertIs<ImportCandidateDecisionResult.Accepted>(
                RejectImportCandidate(store, ImportStatusIdSource { ImportStatusHistoryId("reject-source-status") }).execute(
                    ImportCandidateRejectRequest(
                        identity = ImportRequestIdentity(ledgerId, ImportRequestId("reject-source")),
                        candidateId = imported.candidateId,
                        expectedContentHash = imported.contentHash,
                    ),
                ),
            )
            assertTrue(
                operations
                    .overview(ledgerId)
                    .occurrences
                    .single()
                    .candidates
                    .isEmpty(),
            )
            assertIs<RecurringBillOperationResult.Rejected>(operations.rejectMatchCandidate(ledgerId, newReview.candidateId))
            assertAutoPostOnly(database)
        } finally {
            driver.close()
        }
    }

    @Test
    fun settledReviewUsesTwoShanghaiNaturalDaysButNotThree() {
        // UTC 16:00 is midnight the next Shanghai day. Exercise that boundary explicitly.
        val cases =
            listOf(
                "2026-10-30T16:00:00Z" to true, // -2 (Oct 31 local)
                "2026-11-01T16:00:00Z" to true, // same local day
                "2026-11-02T16:00:00Z" to true, // +1
                "2026-11-03T16:00:00Z" to true, // +2
                "2026-11-04T16:00:00Z" to false, // +3
            )
        for ((occurredAt, inWindow) in cases) {
            val driver = newDriver()
            try {
                val database = LedgerDatabase(driver)
                seedCatalogRows(driver)
                val (operations, _) = autoPostDueBill(driver, database)
                val store = SqlDelightImportSpineStore(database, driver)
                val imported = intake(store, "intake-window", 1, occurredAt = occurredAt)
                val result = confirm(store, imported = imported, confirmRequestId = "confirm-window")
                if (inWindow) {
                    assertEquals(
                        "RECURRING_BILL_SETTLED_IMPORT_REVIEW_REQUIRED",
                        assertIs<ImportCandidateDecisionResult.Rejected>(result).diagnostic.code,
                        occurredAt,
                    )
                    assertAutoPostOnly(database)
                    assertTrue(
                        operations
                            .overview(ledgerId)
                            .occurrences
                            .single()
                            .candidates
                            .single()
                            .isSettledImportReview,
                    )
                } else {
                    assertIs<ImportCandidateDecisionResult.Accepted>(result)
                    assertEquals(2L, database.ledgerQueries.countTransactions().executeAsOne())
                    assertTrue(
                        operations
                            .overview(ledgerId)
                            .occurrences
                            .single()
                            .candidates
                            .isEmpty(),
                    )
                }
            } finally {
                driver.close()
            }
        }
    }

    @Test
    fun settledReviewNormalizesExactSourceScaleAndDoesNotRoundUnrepresentableAmounts() {
        // Source 50/0 and 50.000/3 both become 5,000 minor units in CNY/2.
        val cases = listOf(50L to 0, 50_000L to 3, 50_001L to 3, 51_000L to 3)
        for ((rawMinor, precision) in cases) {
            val driver = newDriver()
            try {
                val database = LedgerDatabase(driver)
                seedCatalogRows(driver)
                val (operations, _) = autoPostDueBill(driver, database)
                val store = SqlDelightImportSpineStore(database, driver)
                val imported =
                    intake(
                        store,
                        "intake-scale",
                        1,
                        amountMinor = rawMinor,
                        currencyPrecision = precision,
                        occurredAt = "2026-11-02T01:00:00Z",
                    )
                val result = confirm(store, imported = imported, confirmRequestId = "confirm-scale")
                val reviews =
                    operations
                        .overview(ledgerId)
                        .occurrences
                        .single()
                        .candidates
                when (rawMinor) {
                    50L, 50_000L -> {
                        assertEquals(
                            "RECURRING_BILL_SETTLED_IMPORT_REVIEW_REQUIRED",
                            assertIs<ImportCandidateDecisionResult.Rejected>(result).diagnostic.code,
                        )
                        assertTrue(reviews.single().isSettledImportReview)
                        assertAutoPostOnly(database)
                    }
                    50_001L -> {
                        assertFalse(assertIs<ImportCandidateDecisionResult.Rejected>(result).diagnostic.code == "RECURRING_BILL_SETTLED_IMPORT_REVIEW_REQUIRED")
                        assertTrue(reviews.isEmpty())
                        assertAutoPostOnly(database)
                    }
                    else -> {
                        assertIs<ImportCandidateDecisionResult.Accepted>(result)
                        assertTrue(reviews.isEmpty())
                        assertEquals(2L, database.ledgerQueries.countTransactions().executeAsOne())
                    }
                }
                val source =
                    database.ledgerQueries
                        .selectImportSourceByOwnerRequest(ledgerId.value, "intake-scale")
                        .executeAsOne()
                assertEquals(rawMinor, source.amount_minor)
                assertEquals(precision.toLong(), source.currency_precision)
            } finally {
                driver.close()
            }
        }
    }

    @Test
    fun editedFundingDraftHidesOldSettledReviewWithoutAuthorizingIt() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            val (operations, _) = autoPostDueBill(driver, database)
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "intake-edit-account", 1)
            val drafts = SqlDelightImportDecisionDraftStore(database)
            val input =
                com.unifiedledger.application.ImportDecisionDraftInput(
                    shape = com.unifiedledger.application.ImportDecisionDraftShape.ORDINARY_FLOW,
                    categoryId = expenseCategory,
                    fundingAccountId = assetAccount,
                )
            val saved =
                assertIs<com.unifiedledger.application.ImportDecisionDraftWriteResult.Saved>(
                    drafts.save(ledgerId, imported.candidateId, input, null, "2026-11-02T00:00:00Z"),
                )
            assertIs<ImportCandidateDecisionResult.Rejected>(
                confirm(store, imported = imported, confirmRequestId = "before-draft-edit"),
            )
            val old =
                operations
                    .overview(ledgerId)
                    .occurrences
                    .single()
                    .candidates
                    .single()
            val changed =
                assertIs<com.unifiedledger.application.ImportDecisionDraftWriteResult.Saved>(
                    drafts.save(ledgerId, imported.candidateId, input.copy(fundingAccountId = assetAccountB), saved.revision, "2026-11-02T01:00:00Z"),
                )
            assertTrue(
                operations
                    .overview(ledgerId)
                    .occurrences
                    .single()
                    .candidates
                    .isEmpty(),
            )
            assertIs<RecurringBillOperationResult.Rejected>(operations.rejectMatchCandidate(ledgerId, old.candidateId))
            assertIs<com.unifiedledger.application.ImportDecisionDraftWriteResult.Saved>(
                drafts.save(ledgerId, imported.candidateId, input, changed.revision, "2026-11-02T02:00:00Z"),
            )
            assertEquals(
                old.candidateId,
                operations
                    .overview(ledgerId)
                    .occurrences
                    .single()
                    .candidates
                    .single()
                    .candidateId,
            )
            assertIs<ImportCandidateDecisionResult.Rejected>(
                confirm(store, imported = imported, confirmRequestId = "after-draft-edit"),
            )
            assertAutoPostOnly(database)
        } finally {
            driver.close()
        }
    }

    @Test
    fun authoritativeRouteHidesOnlyMismatchedReviewsRegardlessOfOlderDraft() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            val (operations, _) = autoPostDueBill(driver, database)
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "intake-authoritative-route", 1)
            val drafts = SqlDelightImportDecisionDraftStore(database)
            val routes = com.unifiedledger.application.ReplaceImportCandidateRoute(SqlDelightImportRouteStore(database))
            assertIs<com.unifiedledger.application.ImportDecisionDraftWriteResult.Saved>(
                drafts.save(
                    ledgerId,
                    imported.candidateId,
                    com.unifiedledger.application.ImportDecisionDraftInput(
                        shape = com.unifiedledger.application.ImportDecisionDraftShape.ORDINARY_FLOW,
                        categoryId = expenseCategory,
                        fundingAccountId = assetAccountB,
                    ),
                    null,
                    "2026-11-02T00:00:00Z",
                ),
            )

            fun appendRoute(
                accountId: AccountId,
                expected: Int,
            ): Int =
                assertIs<com.unifiedledger.application.ImportRouteRevisionResult.Accepted>(
                    routes.execute(
                        com.unifiedledger.application.ImportRouteRevisionRequest(
                            identity = ImportRequestIdentity(ledgerId, ImportRequestId("route-${expected + 1}")),
                            candidateId = imported.candidateId,
                            expectedContentHash = imported.contentHash,
                            routeKind = ImportRouteKind.ORDINARY_EXPENSE,
                            categoryId = expenseCategory,
                            fundingAccountId = accountId,
                            expectedLatestSequence = expected,
                            createdAt = "2026-11-02T01:00:00Z",
                        ),
                    ),
                ).sequence
            val routeA = appendRoute(assetAccount, 0)
            val blocked =
                assertIs<ImportCandidateDecisionResult.Rejected>(
                    confirm(store, imported = imported, confirmRequestId = "confirm-route-a", routeSequence = routeA),
                )
            assertEquals("RECURRING_BILL_SETTLED_IMPORT_REVIEW_REQUIRED", blocked.diagnostic.code)
            // The persisted route is authoritative even while an older account-B draft survives.
            val review =
                operations
                    .overview(ledgerId)
                    .occurrences
                    .single()
                    .candidates
                    .single()
            assertTrue(review.isSettledImportReview)
            assertAutoPostOnly(database)
            val routeB = appendRoute(assetAccountB, routeA)
            assertTrue(
                operations
                    .overview(ledgerId)
                    .occurrences
                    .single()
                    .candidates
                    .isEmpty(),
            )
            assertIs<RecurringBillOperationResult.Rejected>(operations.rejectMatchCandidate(ledgerId, review.candidateId))
            // Switching the authoritative route back makes the same source/leg suspicion visible.
            val restored = appendRoute(assetAccount, routeB)
            assertEquals(
                review.candidateId,
                operations
                    .overview(ledgerId)
                    .occurrences
                    .single()
                    .candidates
                    .single()
                    .candidateId,
            )
            assertIs<RecurringBillOperationResult.Success<*>>(operations.rejectMatchCandidate(ledgerId, review.candidateId))
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(store, imported = imported, confirmRequestId = "confirm-separate", routeSequence = restored),
            )
            assertEquals(2L, database.ledgerQueries.countTransactions().executeAsOne())
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim WHERE claim_state = 'COMMITTED'"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun autoPostFirstDoesNotBlockSameAmountOnAnotherAccount() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            val (operations, _) = autoPostDueBill(driver, database)
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "intake-other-account", 1, occurredAt = "2026-11-02T01:00:00Z")
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(store, imported = imported, confirmRequestId = "other-account", fundingAccountId = assetAccountB),
            )
            assertEquals(2L, database.ledgerQueries.countTransactions().executeAsOne())
            assertTrue(
                operations
                    .overview(ledgerId)
                    .occurrences
                    .single()
                    .candidates
                    .isEmpty(),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun uniqueStrongMatchIsAcceptedClaimedLinkedAndSettledInTheConfirmTransaction() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            seedPlan(driver)
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "req-intake-unique", 1)
            val result = confirm(store, imported = imported, confirmRequestId = "req-unique")
            val accepted = assertIs<ImportCandidateDecisionResult.Accepted>(result)
            assertEquals(TransactionId("tx-req-unique"), accepted.receipt.transactionId)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE transaction_id = 'tx-req-unique'"))
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence WHERE stage = 'LINKED_CONFIRMED' " +
                        "AND scheduled_date = '2026-11-02'",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence_claim WHERE claim_id = 'recurring-bill-import-claim:v1:req-unique' " +
                        "AND claimant_kind = 'IMPORT' AND request_id = 'req-unique' AND claim_state = 'COMMITTED' " +
                        "AND resulting_transaction_id = 'tx-req-unique'",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence_link WHERE link_state = 'ACTIVE' " +
                        "AND link_source = 'IMPORT_CONFIRM' AND transaction_id = 'tx-req-unique'",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_match_candidate WHERE state = 'ACCEPTED' " +
                        "AND evidence_kind = 'DATE_AMOUNT' AND import_candidate_id = 'candidate-1' " +
                        "AND transaction_id = 'tx-req-unique' AND evidence_ref LIKE 'recurring-bill-import-evidence:v1:%'",
                ),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun multipleStrongMatchesBecomePendingReviewCandidatesBoundToTheFormalTransaction() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            seedPlan(driver, planId = "plan-rent-a")
            seedPlan(driver, planId = "plan-rent-b")
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "req-intake-multi", 1)
            val result = confirm(store, imported = imported, confirmRequestId = "req-multi")
            assertIs<ImportCandidateDecisionResult.Accepted>(result)
            assertEquals(
                2L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_match_candidate WHERE state = 'PENDING' " +
                        "AND evidence_kind = 'DATE_AMOUNT' AND transaction_id = 'tx-req-multi'",
                ),
            )
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_match_candidate WHERE state = 'ACCEPTED'"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_link"))
            assertEquals(
                2L,
                queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence WHERE stage = 'UPCOMING'"),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun amountOnlyWeakMatchStaysPendingWithoutEvidenceAndConfirmReplayCreatesNoSecondTransaction() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            seedPlan(driver, anchorDate = "2026-11-15", occurrenceDate = "2026-11-15")
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "req-intake-weak", 1)
            val first = confirm(store, imported = imported, confirmRequestId = "req-weak")
            assertIs<ImportCandidateDecisionResult.Accepted>(first)
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_match_candidate WHERE state = 'PENDING' " +
                        "AND evidence_kind = 'AMOUNT_ONLY' AND evidence_ref IS NULL " +
                        "AND transaction_id = 'tx-req-weak' AND candidate_id LIKE 'recurring-bill-import-candidate:v1:%'",
                ),
            )
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_link"))
            val replay = confirm(store, imported = imported, confirmRequestId = "req-weak")
            assertIs<ImportCandidateDecisionResult.NoChange>(replay)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM recurring_bill_match_candidate"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_confirmation"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun pausedPlanIsIneligibleSoOrdinaryConfirmationLeavesRecurringStateUnchanged() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            seedPlan(driver, paused = 1)
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "req-intake-paused", 1)
            val result = confirm(store, imported = imported, confirmRequestId = "req-paused")
            assertIs<ImportCandidateDecisionResult.Accepted>(result)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE transaction_id = 'tx-req-paused'"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_match_candidate"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_link"))
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence WHERE stage = 'UPCOMING'"),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun preexistingActiveLinkRejectsWithClaimConflictAndZeroResidue() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            seedPlan(driver)
            val key = occurrenceKey("plan-rent", "MONTHLY", "2026-11-02")
            exec(
                driver,
                "INSERT INTO ledger_transaction(transaction_id, ledger_id, kind, canonical_kind) " +
                    "VALUES ('tx-existing','${ledgerId.value}','EXPENSE',NULL)",
            )
            exec(
                driver,
                "INSERT INTO recurring_bill_occurrence_link(ledger_id, link_id, plan_id, occurrence_key, " +
                    "transaction_id, link_state, link_source, match_candidate_id, linked_at, revoked_at) " +
                    "VALUES ('${ledgerId.value}','link-existing','plan-rent','$key','tx-existing','ACTIVE'," +
                    "'MANUAL_LINK',NULL,'2026-11-02T00:00:00Z',NULL)",
            )
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "req-intake-conflict", 1)
            val result = confirm(store, imported = imported, confirmRequestId = "req-conflict")
            val rejected = assertIs<ImportCandidateDecisionResult.Rejected>(result)
            assertEquals("RECURRING_BILL_OCCURRENCE_CLAIM_CONFLICT", rejected.diagnostic.code)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_request"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_source_record"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_candidate"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_confirmation"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_receipt"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_match_candidate"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_link"))
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence WHERE stage = 'UPCOMING'"),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun injectedFailuresAfterRecurringClaimAndSettleRollBackEveryRowAndRetrySucceedsOnce() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            seedPlan(driver)
            val normal = SqlDelightImportSpineStore(database, driver)
            val imported = intake(normal, "req-intake-failure", 1)
            val claimFailure =
                SqlDelightImportSpineStore(
                    database,
                    driver,
                    ImportSpineFailureInjector {
                        if (it == ImportSpineFailurePoint.CONFIRM_AFTER_RECURRING_BILL_CLAIM) error("injected claim failure")
                    },
                )
            assertFailsWith<IllegalStateException> {
                confirm(claimFailure, imported = imported, confirmRequestId = "req-retry")
            }
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_request"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_match_candidate"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_link"))
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence WHERE stage = 'UPCOMING'"),
            )
            val settleFailure =
                SqlDelightImportSpineStore(
                    database,
                    driver,
                    ImportSpineFailureInjector {
                        if (it == ImportSpineFailurePoint.CONFIRM_AFTER_RECURRING_BILL_SETTLE) error("injected settle failure")
                    },
                )
            assertFailsWith<IllegalStateException> {
                confirm(settleFailure, imported = imported, confirmRequestId = "req-retry")
            }
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_request"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_match_candidate"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_link"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_confirmation"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_receipt"))
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence WHERE stage = 'UPCOMING'"),
            )
            val retry = confirm(normal, imported = imported, confirmRequestId = "req-retry")
            assertIs<ImportCandidateDecisionResult.Accepted>(retry)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE transaction_id = 'tx-req-retry'"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_link WHERE link_state = 'ACTIVE'"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim WHERE claim_state = 'COMMITTED'"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun importSessionUndoReleasesRecurringLinkAndClaimAndReturnsOccurrenceToManualReview() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            seedPlan(driver)
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "req-intake-undo", 1)
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(store, imported = imported, confirmRequestId = "req-undo"),
            )
            database.ledgerQueries.insertImportSession(
                ledgerId.value,
                imported.inputRef,
                "wechat_xlsx",
                1L,
                "2026-11-30T10:00:00+08:00",
            )
            database.ledgerQueries.insertImportSessionItem(
                ledgerId.value,
                imported.inputRef,
                imported.ordinal.toLong(),
                imported.requestId,
                imported.sourceId,
                "intaken",
                1L,
                null,
                null,
                null,
                null,
            )
            val clock = LedgerClock { Instant.parse("2026-12-03T00:00:00Z") }
            val undoStore =
                SqlDelightImportSessionUndoStore(
                    database,
                    ImportSessionUndoRefundDependencyReader { _, originalIds ->
                        ImportSessionUndoRefundDependency.Known(originalIds.associateWith { emptyList<String>() })
                    },
                    clock,
                )
            val preview = assertIs<ImportSessionUndoPreviewResult.Available>(undoStore.preview(ledgerId, imported.inputRef))
            val request =
                ImportSessionUndoRequest(
                    ledgerId = ledgerId,
                    requestId = RequestId("undo-b14-1"),
                    inputRef = preview.scopeId,
                    members = preview.members,
                    confirmation = ExplicitManualSave,
                )
            var next = 0
            val idSource =
                object : ImportSessionUndoIdSource {
                    override fun next(count: Int): List<ImportSessionUndoVoidIds> =
                        List(count) {
                            next += 1
                            ImportSessionUndoVoidIds(
                                memberRequestId = RequestId("undo-member-$next"),
                                confirmationId = ConfirmationId("undo-confirmation-$next"),
                                factId = "undo-fact-$next",
                            )
                        }
                }
            val undone = assertIs<ImportSessionUndoResult.Created>(undoStore.commitOnce(request) { count -> idSource.next(count) })
            assertEquals(1, undone.receipt.voidedTransactionIds.size)
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence_link WHERE transaction_id = 'tx-req-undo' " +
                        "AND link_state = 'REVOKED' AND revoked_at IS NOT NULL",
                ),
            )
            assertEquals(
                0L,
                queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_link WHERE link_state = 'ACTIVE'"),
            )
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"))
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence WHERE stage = 'OVERDUE_PENDING_REVIEW' " +
                        "AND auto_post_eligible = 0 AND is_overdue_no_backfill = 1",
                ),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun rescheduledOccurrenceKeepsItsStableKeyAndMatchesImportOnTheMovedMatchingDate() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            seedPlan(driver, anchorDate = "2026-11-02", occurrenceDate = "2026-11-02")
            val recurringStore = SqlDelightRecurringBillStore(database)
            val clock = LedgerClock { Instant.parse("2026-11-05T04:00:00Z") }
            val updated =
                UpdateRecurringBillPlan(recurringStore, clock).execute(
                    RecurringBillPlanInput(
                        ledgerId = ledgerId,
                        planId = RecurringBillPlanId("plan-rent"),
                        name = "房租",
                        cadence = RecurringBillCadence.MONTHLY,
                        anchorDate = RecurringBillDate(2026, 11, 5),
                        amountKind = RecurringBillAmountKind.FIXED,
                        fixedAmount = Money.ofMinor(5_000L, cny),
                        currency = cny,
                        handlingMode = RecurringBillHandlingMode.REMIND_ONLY,
                        autoPostAuthorized = false,
                        paused = false,
                        effectiveFrom = RecurringBillDate(2026, 11, 1),
                        paymentAccountId = assetAccount,
                        categoryId = expenseCategory,
                        note = "",
                    ),
                    expectedRevision = 1,
                )
            when (updated) {
                is RecurringBillOperationResult.Success -> Unit
                is RecurringBillOperationResult.Rejected -> error("update rejected: ${updated.failure}")
            }
            val refreshed =
                when (
                    val result =
                        RefreshRecurringBillOccurrences(recurringStore, clock).execute(
                            RefreshRecurringBillOccurrencesRequest(
                                ledgerId = ledgerId,
                                planId = RecurringBillPlanId("plan-rent"),
                                windowStart = RecurringBillDate(2026, 11, 1),
                                windowEnd = RecurringBillDate(2026, 11, 30),
                                today = RecurringBillDate(2026, 11, 5),
                            ),
                        )
                ) {
                    is RecurringBillOperationResult.Success -> result.value
                    is RecurringBillOperationResult.Rejected -> error("refresh rejected: ${result.failure}")
                }
            val rescheduled = refreshed.single()
            assertEquals(RecurringBillDate(2026, 11, 5), rescheduled.scheduledDate)
            assertEquals("2026-11", rescheduled.key.period?.token)
            assertEquals(RecurringBillDate(2026, 11, 2), rescheduled.key.scheduledDate)
            val stableKey = rescheduled.key
            assertEquals(
                0L,
                queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_supersession"),
            )

            val store = SqlDelightImportSpineStore(database, driver)
            val imported =
                intake(
                    store,
                    requestId = "req-intake-rescheduled",
                    ordinal = 1,
                    occurredAt = "2026-11-05T09:00:00+08:00",
                )
            val result = confirm(store, imported = imported, confirmRequestId = "req-rescheduled")
            assertIs<ImportCandidateDecisionResult.Accepted>(result)
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence WHERE occurrence_key = '${stableKey.value}' " +
                        "AND scheduled_date = '2026-11-05' AND stage = 'LINKED_CONFIRMED'",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence_claim WHERE request_id = 'req-rescheduled' " +
                        "AND claimant_kind = 'IMPORT' AND claim_state = 'COMMITTED' " +
                        "AND resulting_transaction_id = 'tx-req-rescheduled'",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_match_candidate WHERE evidence_kind = 'DATE_AMOUNT' " +
                        "AND state = 'ACCEPTED' AND transaction_id = 'tx-req-rescheduled'",
                ),
            )
        } finally {
            driver.close()
        }
    }

    private fun undoImportSession(
        database: LedgerDatabase,
        imported: Imported,
        undoRequestId: String,
    ): ImportSessionUndoResult {
        database.ledgerQueries.insertImportSession(
            ledgerId.value,
            imported.inputRef,
            "wechat_xlsx",
            1L,
            "2026-11-30T10:00:00+08:00",
        )
        database.ledgerQueries.insertImportSessionItem(
            ledgerId.value,
            imported.inputRef,
            imported.ordinal.toLong(),
            imported.requestId,
            imported.sourceId,
            "intaken",
            1L,
            null,
            null,
            null,
            null,
        )
        val clock = LedgerClock { Instant.parse("2026-12-03T00:00:00Z") }
        val undoStore =
            SqlDelightImportSessionUndoStore(
                database,
                ImportSessionUndoRefundDependencyReader { _, originalIds ->
                    ImportSessionUndoRefundDependency.Known(originalIds.associateWith { emptyList<String>() })
                },
                clock,
            )
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(undoStore.preview(ledgerId, imported.inputRef))
        val request =
            ImportSessionUndoRequest(
                ledgerId = ledgerId,
                requestId = RequestId(undoRequestId),
                inputRef = preview.scopeId,
                members = preview.members,
                confirmation = ExplicitManualSave,
            )
        var next = 0
        return undoStore.commitOnce(request) { count ->
            List(count) {
                next += 1
                ImportSessionUndoVoidIds(
                    memberRequestId = RequestId("undo-$undoRequestId-member-$next"),
                    confirmationId = ConfirmationId("undo-$undoRequestId-confirmation-$next"),
                    factId = "undo-fact-$undoRequestId-$next",
                )
            }
        }
    }

    @Test
    fun preAcceptedCandidateWithWrongEvidenceIsRejectedWithZeroResidue() {
        // The schema CHECK forbids an ACCEPTED AMOUNT_ONLY row, so only the wrong/missing
        // canonical evidence token can be seeded here; the pure test below still proves an
        // in-memory ACCEPTED AMOUNT_ONLY candidate is untrusted.
        listOf(
            "DATE_AMOUNT" to "'recurring-bill-import-evidence:v1:wrong'",
            "DATE_AMOUNT" to "NULL",
        ).forEach { (evidenceKind, evidenceRefSql) ->
            val driver = newDriver()
            try {
                val database = LedgerDatabase(driver)
                seedCatalogRows(driver)
                seedPlan(driver)
                val store = SqlDelightImportSpineStore(database, driver)
                val imported = intake(store, "req-intake-accepted-bad", 1)
                val key = occurrenceKey("plan-rent", "MONTHLY", "2026-11-02")
                exec(
                    driver,
                    "INSERT INTO recurring_bill_match_candidate(ledger_id, candidate_id, plan_id, occurrence_key, " +
                        "transaction_id, import_candidate_id, evidence_kind, state, evidence_ref, created_at, decided_at) " +
                        "VALUES ('${ledgerId.value}','accepted-seeded','plan-rent','$key',NULL,'candidate-1'," +
                        "'$evidenceKind','ACCEPTED',$evidenceRefSql,'2026-11-30T10:00:00+08:00','2026-11-30T10:00:00+08:00')",
                )
                val result = confirm(store, imported = imported, confirmRequestId = "req-confirm-accepted-bad")
                val rejected = assertIs<ImportCandidateDecisionResult.Rejected>(result)
                assertEquals("RECURRING_BILL_OCCURRENCE_CLAIM_CONFLICT", rejected.diagnostic.code)
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_request"))
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_source_record"))
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_candidate"))
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_confirmation"))
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_receipt"))
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"))
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_link"))
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM recurring_bill_match_candidate"))
                assertEquals(
                    1L,
                    queryCount(
                        driver,
                        "SELECT count(*) FROM recurring_bill_match_candidate WHERE candidate_id = 'accepted-seeded' " +
                            "AND state = 'ACCEPTED' AND transaction_id IS NULL",
                    ),
                )
                assertEquals(
                    1L,
                    queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence WHERE stage = 'UPCOMING'"),
                )
            } finally {
                driver.close()
            }
        }
    }

    @Test
    fun acceptedCandidateValidationRejectsWrongLedgerEvidenceRouteStageAndStalePeriod() {
        val resolved =
            ImportResolvedSourceFacts(
                amountMinor = 5_000L,
                currencyCode = "CNY",
                currencyPrecision = 2,
                occurredAt = "2026-11-02T09:00:00+08:00",
                directionToken = "out",
                statusToken = "settled",
            )
        val ordinaryFields = ImportConfirmDecisionFields.OrdinaryFlow(expenseCategory, assetAccount)
        assertNull(
            recurringBillImportMatchFacts(
                ledgerId,
                "source-1",
                "candidate-1",
                resolved,
                ordinaryFields,
                ImportRouteKind.REFUND_FALLBACK_INCOME,
                "ordinary_flow",
            ),
            "a refund route carrying OrdinaryFlow fields never produces recurring match facts",
        )
        assertNull(
            recurringBillImportMatchFacts(
                ledgerId,
                "source-1",
                "candidate-1",
                resolved,
                ordinaryFields,
                ImportRouteKind.ACCOUNT_TRANSFER,
                "ordinary_flow",
            ),
        )
        assertNotNull(
            recurringBillImportMatchFacts(
                ledgerId,
                "source-1",
                "candidate-1",
                resolved,
                ordinaryFields,
                ImportRouteKind.ORDINARY_EXPENSE,
                "ordinary_flow",
            ),
        )
        val planId = RecurringBillPlanId("plan-rent")
        val key =
            RecurringBillOccurrenceKey.forPeriod(
                ledgerId = ledgerId,
                planId = planId,
                cadence = RecurringBillCadence.MONTHLY,
                scheduledDate = parseDate("2026-11-02"),
            )
        val plan =
            RecurringBillImportMatchPlan(
                ledgerId = ledgerId,
                planId = planId,
                currentRevision = 1,
                cadence = RecurringBillCadence.MONTHLY,
                anchorDate = parseDate("2026-11-02"),
                amountKind = RecurringBillAmountKind.FIXED,
                fixedAmountMinor = 5_000L,
                currency = cny,
                handlingMode = RecurringBillHandlingMode.REMIND_ONLY,
                autoPostAuthorized = false,
                paused = false,
                effectiveFrom = parseDate("2026-11-02"),
                effectiveUntil = null,
                paymentAccountId = assetAccount,
                categoryKind = CategoryKind.EXPENSE,
            )
        val facts =
            RecurringBillImportMatchFacts(
                ledgerId = ledgerId,
                importSourceId = "source-1",
                importCandidateId = "candidate-1",
                amountMinor = 5_000L,
                currencyCode = "CNY",
                currencyPrecision = 2,
                occurredAt = "2026-11-02T09:00:00+08:00",
                directionToken = "out",
                fundingAccountId = assetAccount,
            )
        val occurrence =
            RecurringBillImportMatchOccurrence(
                ledgerId = ledgerId,
                planId = planId,
                occurrenceKey = key.value,
                scheduledDate = parseDate("2026-11-02"),
                stage = RecurringBillOccurrenceStage.UPCOMING,
            )
        val ref = recurringBillImportEvidenceRef(facts, planId, key.value, parseDate("2026-11-02"))
        val candidate =
            RecurringBillMatchCandidateRecord(
                ledgerId = ledgerId,
                candidateId = "accepted-seeded",
                planId = planId,
                occurrenceKey = key.value,
                transactionId = null,
                importCandidateId = "candidate-1",
                evidenceKind = RecurringBillEvidenceKind.DATE_AMOUNT,
                state = RecurringBillMatchCandidateState.ACCEPTED,
                evidenceRef = ref,
                createdAt = Instant.parse("2026-11-30T02:00:00Z"),
                decidedAt = Instant.parse("2026-11-30T02:05:00Z"),
            )
        assertTrue(recurringBillAcceptedImportCandidateIsTrusted(candidate, facts, listOf(plan), occurrence))
        assertFalse(
            recurringBillAcceptedImportCandidateIsTrusted(
                candidate.copy(ledgerId = LedgerId("ledger-other")),
                facts,
                listOf(plan),
                occurrence,
            ),
            "a candidate from another ledger is untrusted",
        )
        assertFalse(
            recurringBillAcceptedImportCandidateIsTrusted(
                candidate.copy(evidenceRef = "recurring-bill-import-evidence:v1:wrong"),
                facts,
                listOf(plan),
                occurrence,
            ),
            "a non-canonical evidence reference is untrusted",
        )
        assertFalse(
            recurringBillAcceptedImportCandidateIsTrusted(
                candidate.copy(evidenceKind = RecurringBillEvidenceKind.AMOUNT_ONLY, evidenceRef = null),
                facts,
                listOf(plan),
                occurrence,
            ),
            "an AMOUNT_ONLY candidate can never drive an import claim",
        )
        assertFalse(
            recurringBillAcceptedImportCandidateIsTrusted(
                candidate.copy(state = RecurringBillMatchCandidateState.PENDING),
                facts,
                listOf(plan),
                occurrence,
            ),
        )
        val refundFacts = facts.copy(routeKind = ImportRouteKind.REFUND_FALLBACK_INCOME, candidateKind = "ordinary_flow")
        val refundRef = recurringBillImportEvidenceRef(refundFacts, planId, key.value, parseDate("2026-11-02"))
        assertFalse(
            recurringBillAcceptedImportCandidateIsTrusted(
                candidate.copy(evidenceRef = refundRef),
                refundFacts,
                listOf(plan),
                occurrence,
            ),
            "a refund route never participates in recurring matching",
        )
        assertFalse(
            recurringBillAcceptedImportCandidateIsTrusted(
                candidate,
                facts,
                listOf(plan),
                occurrence.copy(stage = RecurringBillOccurrenceStage.DRAFT_READY),
            ),
            "DRAFT_READY is terminal for import",
        )
        assertFalse(
            recurringBillAcceptedImportCandidateIsTrusted(
                candidate,
                facts,
                listOf(plan),
                occurrence.copy(scheduledDate = parseDate("2026-11-03")),
            ),
            "an observed date different from the occurrence date is untrusted",
        )
        assertFalse(
            recurringBillAcceptedImportCandidateIsTrusted(
                candidate,
                facts,
                listOf(plan.copy(anchorDate = parseDate("2026-11-20"))),
                occurrence,
            ),
            "an unrefreshed stale occurrence no longer maps to the current anchor",
        )
        val legacyDuplicate =
            occurrence.copy(
                occurrenceKey =
                    RecurringBillOccurrenceKey(
                        ledgerId = ledgerId,
                        planId = planId,
                        scheduledDate = parseDate("2026-11-02"),
                    ).value,
                scheduledDate = parseDate("2026-11-20"),
            )
        assertFalse(
            recurringBillAcceptedImportCandidateIsTrusted(
                candidate,
                facts,
                listOf(plan),
                occurrence,
                listOf(occurrence, legacyDuplicate),
            ),
            "an unconverged duplicate period is not import-claimable",
        )
    }

    @Test
    fun preAcceptedCandidateWithCanonicalEvidenceIsClaimedAndSettled() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            seedPlan(driver, anchorDate = "2026-11-02", occurrenceDate = "2026-11-02")
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "req-intake-accepted-ok", 1)
            val planId = RecurringBillPlanId("plan-rent")
            val key = occurrenceKey("plan-rent", "MONTHLY", "2026-11-02")
            val facts =
                RecurringBillImportMatchFacts(
                    ledgerId = ledgerId,
                    importSourceId = "source-1",
                    importCandidateId = "candidate-1",
                    amountMinor = 5_000L,
                    currencyCode = "CNY",
                    currencyPrecision = 2,
                    occurredAt = "2026-11-02T09:00:00+08:00",
                    directionToken = "out",
                    fundingAccountId = assetAccount,
                    candidateKind = "ordinary_flow",
                )
            val ref = recurringBillImportEvidenceRef(facts, planId, key, parseDate("2026-11-02"))
            exec(
                driver,
                "INSERT INTO recurring_bill_match_candidate(ledger_id, candidate_id, plan_id, occurrence_key, " +
                    "transaction_id, import_candidate_id, evidence_kind, state, evidence_ref, created_at, decided_at) " +
                    "VALUES ('${ledgerId.value}','accepted-seeded','plan-rent','$key',NULL,'candidate-1'," +
                    "'DATE_AMOUNT','ACCEPTED','$ref','2026-11-30T10:00:00+08:00','2026-11-30T10:00:00+08:00')",
            )
            val result = confirm(store, imported = imported, confirmRequestId = "req-accepted-ok")
            assertIs<ImportCandidateDecisionResult.Accepted>(result)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM recurring_bill_match_candidate"))
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_match_candidate WHERE candidate_id = 'accepted-seeded' " +
                        "AND state = 'ACCEPTED' AND transaction_id = 'tx-req-accepted-ok'",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence_link WHERE link_state = 'ACTIVE' " +
                        "AND link_source = 'IMPORT_CONFIRM' AND match_candidate_id = 'accepted-seeded' " +
                        "AND transaction_id = 'tx-req-accepted-ok'",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence WHERE stage = 'LINKED_CONFIRMED' " +
                        "AND scheduled_date = '2026-11-02'",
                ),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun refundFallbackIncomeRouteCreatesNoCandidateOrLinkAndImportsNormally() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            seedPlan(driver, categoryId = incomeCategory.value, anchorDate = "2026-11-02", occurrenceDate = "2026-11-02")
            val store = SqlDelightImportSpineStore(database, driver)
            val imported =
                intake(
                    store,
                    requestId = "req-intake-refund",
                    ordinal = 1,
                    occurredAt = "2026-11-02T09:00:00+08:00",
                    direction = "in",
                    statusToken = "refund_settled",
                    fundingRuleId = "wechat-refund-income-v1",
                )
            exec(
                driver,
                "INSERT INTO import_request VALUES ('${ledgerId.value}','req-route-refund','confirm_candidate')",
            )
            exec(
                driver,
                "INSERT INTO import_candidate_route_revision(ledger_id, candidate_id, sequence, request_id, " +
                    "previous_sequence, route_kind, expected_content_hash, category_id, funding_account_id, created_at) " +
                    "VALUES ('${ledgerId.value}','candidate-1',1,'req-route-refund',NULL,'refund_fallback_income'," +
                    "'${imported.contentHash}','${incomeCategory.value}','${assetAccount.value}','2026-11-30T10:01:00+08:00')",
            )
            val result =
                confirm(
                    store,
                    imported = imported,
                    confirmRequestId = "req-confirm-refund",
                    categoryId = incomeCategory,
                    routeSequence = 1,
                )
            val accepted = assertIs<ImportCandidateDecisionResult.Accepted>(result)
            assertEquals(TransactionId("tx-req-confirm-refund"), accepted.receipt.transactionId)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_match_candidate"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_link"))
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence WHERE stage = 'UPCOMING'"),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun draftReadyOccurrenceIsTerminalForImportAndKeepsTheOpenDraft() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            seedPlan(driver, anchorDate = "2026-11-02", occurrenceDate = "2026-11-02", occurrenceStage = "DRAFT_READY")
            val key = occurrenceKey("plan-rent", "MONTHLY", "2026-11-02")
            exec(
                driver,
                "INSERT INTO recurring_bill_draft(ledger_id, draft_id, plan_id, occurrence_key, request_id, " +
                    "amount_minor, currency_code, currency_precision, category_id, payment_account_id, occurred_at, " +
                    "note, draft_state, created_at, updated_at) VALUES ('${ledgerId.value}','draft-open','plan-rent'," +
                    "'$key','req-draft-open',5000,'CNY',2,'${expenseCategory.value}','${assetAccount.value}'," +
                    "'2026-11-02T00:00:00+08:00','','OPEN','2026-11-02T00:00:00+08:00','2026-11-02T00:00:00+08:00')",
            )
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "req-intake-draft-ready", 1)
            val result = confirm(store, imported = imported, confirmRequestId = "req-draft-ready-import")
            assertIs<ImportCandidateDecisionResult.Accepted>(result)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_match_candidate"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_link"))
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence WHERE stage = 'DRAFT_READY' " +
                        "AND scheduled_date = '2026-11-02'",
                ),
            )
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM recurring_bill_draft WHERE draft_id = 'draft-open' AND draft_state = 'OPEN'"),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun planEditWithoutRefreshIsStaleForImportAndRefreshMakesTheNewDateLinkable() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            seedPlan(driver, anchorDate = "2026-11-15", occurrenceDate = "2026-11-15")
            val recurringStore = SqlDelightRecurringBillStore(database)
            val clock = LedgerClock { Instant.parse("2026-11-05T04:00:00Z") }
            val updated =
                UpdateRecurringBillPlan(recurringStore, clock).execute(
                    RecurringBillPlanInput(
                        ledgerId = ledgerId,
                        planId = RecurringBillPlanId("plan-rent"),
                        name = "房租",
                        cadence = RecurringBillCadence.MONTHLY,
                        anchorDate = RecurringBillDate(2026, 11, 20),
                        amountKind = RecurringBillAmountKind.FIXED,
                        fixedAmount = Money.ofMinor(5_000L, cny),
                        currency = cny,
                        handlingMode = RecurringBillHandlingMode.REMIND_ONLY,
                        autoPostAuthorized = false,
                        paused = false,
                        effectiveFrom = RecurringBillDate(2026, 11, 1),
                        paymentAccountId = assetAccount,
                        categoryId = expenseCategory,
                        note = "",
                    ),
                    expectedRevision = 1,
                )
            when (updated) {
                is RecurringBillOperationResult.Success -> Unit
                is RecurringBillOperationResult.Rejected -> error("update rejected: ${updated.failure}")
            }
            val store = SqlDelightImportSpineStore(database, driver)
            val staleImport =
                intake(
                    store,
                    requestId = "req-intake-stale",
                    ordinal = 1,
                    occurredAt = "2026-11-15T09:00:00+08:00",
                )
            val staleConfirm = confirm(store, imported = staleImport, confirmRequestId = "req-stale-import")
            assertIs<ImportCandidateDecisionResult.Accepted>(staleConfirm)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE transaction_id = 'tx-req-stale-import'"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_match_candidate"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_link"))
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence WHERE scheduled_date = '2026-11-15' AND stage = 'UPCOMING'",
                ),
                "the stale pre-refresh row is neither matched nor rewritten by the import",
            )

            val refreshed =
                when (
                    val result =
                        RefreshRecurringBillOccurrences(recurringStore, clock).execute(
                            RefreshRecurringBillOccurrencesRequest(
                                ledgerId = ledgerId,
                                planId = RecurringBillPlanId("plan-rent"),
                                windowStart = RecurringBillDate(2026, 11, 1),
                                windowEnd = RecurringBillDate(2026, 11, 30),
                                today = RecurringBillDate(2026, 11, 5),
                            ),
                        )
                ) {
                    is RecurringBillOperationResult.Success -> result.value
                    is RecurringBillOperationResult.Rejected -> error("refresh rejected: ${result.failure}")
                }
            val rescheduled = refreshed.single()
            assertEquals(RecurringBillDate(2026, 11, 20), rescheduled.scheduledDate)
            assertEquals("2026-11", rescheduled.key.period?.token)

            val freshImport =
                intake(
                    store,
                    requestId = "req-intake-fresh",
                    ordinal = 2,
                    occurredAt = "2026-11-20T09:00:00+08:00",
                )
            val freshConfirm = confirm(store, imported = freshImport, confirmRequestId = "req-fresh-import")
            assertIs<ImportCandidateDecisionResult.Accepted>(freshConfirm)
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence WHERE occurrence_key = '${rescheduled.key.value}' " +
                        "AND scheduled_date = '2026-11-20' AND stage = 'LINKED_CONFIRMED'",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence_link WHERE link_state = 'ACTIVE' " +
                        "AND transaction_id = 'tx-req-fresh-import'",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence_claim WHERE request_id = 'req-fresh-import' " +
                        "AND claim_state = 'COMMITTED' AND resulting_transaction_id = 'tx-req-fresh-import'",
                ),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun preexistingUnresolvedOccurrenceClaimConflictLeavesZeroImportResidue() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            seedPlan(driver, anchorDate = "2026-11-02", occurrenceDate = "2026-11-02")
            val key = occurrenceKey("plan-rent", "MONTHLY", "2026-11-02")
            exec(
                driver,
                "INSERT INTO recurring_bill_occurrence_claim(ledger_id, plan_id, occurrence_key, claim_id, " +
                    "claimant_kind, request_id, claim_state, resulting_transaction_id, claimed_at, updated_at) " +
                    "VALUES ('${ledgerId.value}','plan-rent','$key','claim-existing','MANUAL','request-existing'," +
                    "'CLAIMED',NULL,'2026-11-01T00:00:00Z','2026-11-01T00:00:00Z')",
            )
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "req-intake-claimed", 1)
            val result = confirm(store, imported = imported, confirmRequestId = "req-claimed-conflict")
            val rejected = assertIs<ImportCandidateDecisionResult.Rejected>(result)
            assertEquals("RECURRING_BILL_OCCURRENCE_CLAIM_CONFLICT", rejected.diagnostic.code)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_request"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_source_record"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_candidate"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM import_confirmation"))
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM import_receipt"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_match_candidate"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_link"))
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence_claim WHERE claim_id = 'claim-existing' " +
                        "AND claim_state = 'CLAIMED'",
                ),
            )
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence WHERE stage = 'UPCOMING'"),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun unknownFrozenOccurrenceIsTerminalForImportAndImportsOrdinaryWithoutLink() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            seedPlan(driver, anchorDate = "2026-11-02", occurrenceDate = "2026-11-02", occurrenceStage = "UNKNOWN_COMMIT_FROZEN")
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "req-intake-unknown", 1)
            val result = confirm(store, imported = imported, confirmRequestId = "req-unknown-import")
            assertIs<ImportCandidateDecisionResult.Accepted>(result)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_match_candidate"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_link"))
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence WHERE stage = 'UNKNOWN_COMMIT_FROZEN' " +
                        "AND scheduled_date = '2026-11-02'",
                ),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun mismatchVariantsImportNormallyWithoutAutoLink() {
        data class Variant(
            val planAnchor: String = "2026-11-02",
            val planOccurrenceDate: String = "2026-11-02",
            val planAmount: Long = 5_000L,
            val planCurrencyCode: String = "CNY",
            val planCurrencyPrecision: Int = 2,
            val planCategory: String = expenseCategory.value,
            val planAccount: String = assetAccount.value,
            val sourceAmount: Long = 5_000L,
            val sourceCurrencyCode: String = "CNY",
            val sourceCurrencyPrecision: Int = 2,
            val sourceOccurredAt: String = "2026-11-02T09:00:00+08:00",
            val sourceDirection: String = "out",
            val confirmCategory: CategoryId = expenseCategory,
            val expectedPending: Long = 0L,
        )

        val variants =
            listOf(
                Variant(planCurrencyCode = "USD"),
                Variant(planCurrencyPrecision = 0),
                Variant(sourceDirection = "in", confirmCategory = incomeCategory),
                Variant(planAccount = assetAccountB.value),
                Variant(planAmount = 5_001L),
                Variant(
                    planAnchor = "2026-11-15",
                    planOccurrenceDate = "2026-11-15",
                    expectedPending = 1L,
                ),
            )
        variants.forEach { variant ->
            val driver = newDriver()
            try {
                val database = LedgerDatabase(driver)
                seedCatalogRows(driver)
                seedPlan(
                    driver,
                    anchorDate = variant.planAnchor,
                    occurrenceDate = variant.planOccurrenceDate,
                    amountMinor = variant.planAmount,
                    currencyCode = variant.planCurrencyCode,
                    currencyPrecision = variant.planCurrencyPrecision,
                    categoryId = variant.planCategory,
                    accountId = variant.planAccount,
                )
                val store = SqlDelightImportSpineStore(database, driver)
                val imported =
                    intake(
                        store,
                        requestId = "req-intake-mismatch",
                        ordinal = 1,
                        amountMinor = variant.sourceAmount,
                        occurredAt = variant.sourceOccurredAt,
                        direction = variant.sourceDirection,
                        currencyCode = variant.sourceCurrencyCode,
                        currencyPrecision = variant.sourceCurrencyPrecision,
                    )
                val result =
                    confirm(
                        store,
                        imported = imported,
                        confirmRequestId = "req-confirm-mismatch",
                        categoryId = variant.confirmCategory,
                    )
                assertIs<ImportCandidateDecisionResult.Accepted>(result)
                assertEquals(1L, queryCount(driver, "SELECT count(*) FROM ledger_transaction"))
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"))
                assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_link"))
                assertEquals(
                    0L,
                    queryCount(driver, "SELECT count(*) FROM recurring_bill_match_candidate WHERE state = 'ACCEPTED'"),
                )
                assertEquals(
                    variant.expectedPending,
                    queryCount(driver, "SELECT count(*) FROM recurring_bill_match_candidate"),
                )
                if (variant.expectedPending == 1L) {
                    assertEquals(
                        1L,
                        queryCount(
                            driver,
                            "SELECT count(*) FROM recurring_bill_match_candidate WHERE state = 'PENDING' " +
                                "AND evidence_kind = 'AMOUNT_ONLY' AND evidence_ref IS NULL " +
                                "AND transaction_id = 'tx-req-confirm-mismatch'",
                        ),
                        "a different-date amount-only plan is only a weak PENDING review candidate",
                    )
                }
                assertEquals(
                    1L,
                    queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence WHERE stage = 'UPCOMING'"),
                )
            } finally {
                driver.close()
            }
        }
    }

    @Test
    fun undoOfLinkedImportStalesAcceptedCandidateDetachesTransactionAndAllowsReimport() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            seedPlan(driver, anchorDate = "2026-11-02", occurrenceDate = "2026-11-02")
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "req-intake-undo-reimport", 1)
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(store, imported = imported, confirmRequestId = "req-undo-reimport"),
            )
            val key = occurrenceKey("plan-rent", "MONTHLY", "2026-11-02")
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_match_candidate WHERE state = 'ACCEPTED' " +
                        "AND transaction_id = 'tx-req-undo-reimport'",
                ),
            )
            val undone = undoImportSession(database, imported, "undo-linked-reimport")
            assertIs<ImportSessionUndoResult.Created>(undone)
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_match_candidate WHERE occurrence_key = '$key' " +
                        "AND state = 'STALE' AND transaction_id IS NULL AND decided_at IS NOT NULL",
                ),
                "the accepted candidate row is retained as STALE, detached from the voided transaction",
            )
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_match_candidate WHERE state = 'ACCEPTED'"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_link WHERE link_state = 'ACTIVE'"))
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence WHERE stage = 'OVERDUE_PENDING_REVIEW'"),
            )
            val recurringStore = SqlDelightRecurringBillStore(database)
            val readiness = recurringStore.loadAutoPostReadiness(ledgerId, RecurringBillPlanId("plan-rent"))
            assertTrue(readiness.crossEntryDedupeReady)
            assertTrue(readiness.manualConflictReviewReady)

            val reimport = intake(store, "req-intake-reimport", 2, inputRef = "pick-b14")
            val reimported = confirm(store, imported = reimport, confirmRequestId = "req-reimport")
            assertIs<ImportCandidateDecisionResult.Accepted>(reimported)
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_match_candidate WHERE occurrence_key = '$key' " +
                        "AND state = 'STALE' AND transaction_id IS NULL",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_match_candidate WHERE occurrence_key = '$key' " +
                        "AND state = 'ACCEPTED' AND transaction_id = 'tx-req-reimport'",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence_link WHERE link_state = 'ACTIVE' " +
                        "AND transaction_id = 'tx-req-reimport' AND occurrence_key = '$key'",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence_claim WHERE request_id = 'req-reimport' " +
                        "AND claim_state = 'COMMITTED' AND resulting_transaction_id = 'tx-req-reimport'",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence WHERE occurrence_key = '$key' " +
                        "AND stage = 'LINKED_CONFIRMED'",
                ),
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun undoOfMultiStrongPendingCandidatesStalesRowsAndUnblocksAutoPostReadiness() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            seedPlan(driver, planId = "plan-rent-a", anchorDate = "2026-11-02", occurrenceDate = "2026-11-02")
            seedPlan(driver, planId = "plan-rent-b", anchorDate = "2026-11-02", occurrenceDate = "2026-11-02")
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "req-intake-undo-multi", 1)
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(store, imported = imported, confirmRequestId = "req-undo-multi"),
            )
            assertEquals(
                2L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_match_candidate WHERE state = 'PENDING' " +
                        "AND transaction_id = 'tx-req-undo-multi'",
                ),
            )
            val undone = undoImportSession(database, imported, "undo-multi")
            assertIs<ImportSessionUndoResult.Created>(undone)
            assertEquals(
                2L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_match_candidate WHERE state = 'STALE' " +
                        "AND transaction_id IS NULL AND decided_at IS NOT NULL",
                ),
                "both pending candidates are retained as STALE and detached from the voided transaction",
            )
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_match_candidate WHERE state = 'PENDING'"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_link"))
            val recurringStore = SqlDelightRecurringBillStore(database)
            val clock = LedgerClock { Instant.parse("2026-12-03T00:00:00Z") }
            listOf("plan-rent-a", "plan-rent-b").forEach { planName ->
                val readiness = recurringStore.loadAutoPostReadiness(ledgerId, RecurringBillPlanId(planName))
                assertTrue(readiness.fixedAmountReady)
                assertTrue(readiness.crossEntryDedupeReady)
                assertTrue(readiness.manualConflictReviewReady)
            }
            val authorized =
                SetRecurringBillAutoPostAuthorization(recurringStore, clock)
                    .execute(ledgerId, RecurringBillPlanId("plan-rent-a"), expectedRevision = 1, authorized = true)
            when (authorized) {
                is RecurringBillOperationResult.Success -> Unit
                is RecurringBillOperationResult.Rejected -> error("authorization rejected: ${authorized.failure}")
            }
        } finally {
            driver.close()
        }
    }

    @Test
    fun undoReleasesLinkSoOccurrenceCanBeRescheduled() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            seedPlan(driver, anchorDate = "2026-11-02", occurrenceDate = "2026-11-02")
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "req-intake-undo-reschedule", 1)
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(store, imported = imported, confirmRequestId = "req-undo-reschedule"),
            )
            assertIs<ImportSessionUndoResult.Created>(undoImportSession(database, imported, "undo-reschedule"))
            val recurringStore = SqlDelightRecurringBillStore(database)
            val stableKey = occurrenceKey("plan-rent", "MONTHLY", "2026-11-02")
            val released = recurringStore.loadOccurrences(ledgerId, RecurringBillPlanId("plan-rent")).single()
            assertFalse(released.isProtected, "undo must release protection so the occurrence can be rescheduled")
            val clock = LedgerClock { Instant.parse("2026-12-03T00:00:00Z") }
            val updated =
                UpdateRecurringBillPlan(recurringStore, clock).execute(
                    RecurringBillPlanInput(
                        ledgerId = ledgerId,
                        planId = RecurringBillPlanId("plan-rent"),
                        name = "房租",
                        cadence = RecurringBillCadence.MONTHLY,
                        anchorDate = RecurringBillDate(2026, 11, 20),
                        amountKind = RecurringBillAmountKind.FIXED,
                        fixedAmount = Money.ofMinor(5_000L, cny),
                        currency = cny,
                        handlingMode = RecurringBillHandlingMode.REMIND_ONLY,
                        autoPostAuthorized = false,
                        paused = false,
                        effectiveFrom = RecurringBillDate(2026, 11, 1),
                        paymentAccountId = assetAccount,
                        categoryId = expenseCategory,
                        note = "",
                    ),
                    expectedRevision = 1,
                )
            when (updated) {
                is RecurringBillOperationResult.Success -> Unit
                is RecurringBillOperationResult.Rejected -> error("update rejected: ${updated.failure}")
            }
            val refreshed =
                when (
                    val result =
                        RefreshRecurringBillOccurrences(recurringStore, clock).execute(
                            RefreshRecurringBillOccurrencesRequest(
                                ledgerId = ledgerId,
                                planId = RecurringBillPlanId("plan-rent"),
                                windowStart = RecurringBillDate(2026, 11, 1),
                                windowEnd = RecurringBillDate(2026, 11, 30),
                                today = RecurringBillDate(2026, 12, 3),
                            ),
                        )
                ) {
                    is RecurringBillOperationResult.Success -> result.value
                    is RecurringBillOperationResult.Rejected -> error("refresh rejected: ${result.failure}")
                }
            val moved = refreshed.single()
            assertEquals(stableKey, moved.key.value)
            assertEquals(RecurringBillDate(2026, 11, 20), moved.scheduledDate)
            assertEquals(RecurringBillOccurrenceStage.OVERDUE_PENDING_REVIEW, moved.stage)
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_supersession"))
        } finally {
            driver.close()
        }
    }

    @Test
    fun explicitUnlinkThenRelinkSameOccurrenceStalesOldCandidateAndAcceptsReplacement() {
        val driver = newDriver()
        try {
            val database = LedgerDatabase(driver)
            seedCatalogRows(driver)
            seedPlan(driver, anchorDate = "2026-11-02", occurrenceDate = "2026-11-02")
            val store = SqlDelightImportSpineStore(database, driver)
            val imported = intake(store, "req-intake-unlink", 1)
            assertIs<ImportCandidateDecisionResult.Accepted>(
                confirm(store, imported = imported, confirmRequestId = "req-unlink"),
            )
            val planId = RecurringBillPlanId("plan-rent")
            val key = RecurringBillOccurrenceKey.parse(occurrenceKey("plan-rent", "MONTHLY", "2026-11-02"))!!
            val recurringStore = SqlDelightRecurringBillStore(database)
            val clock = LedgerClock { Instant.parse("2026-12-03T00:00:00Z") }
            val activeLink =
                assertNotNull(recurringStore.loadActiveLinkForOccurrence(ledgerId, planId, key))
            val unlinked =
                UnlinkRecurringBillOccurrence(recurringStore, clock)
                    .execute(UnlinkRecurringBillOccurrenceRequest(ledgerId = ledgerId, linkId = activeLink.linkId))
            when (unlinked) {
                is RecurringBillOperationResult.Success -> Unit
                is RecurringBillOperationResult.Rejected -> error("unlink rejected: ${unlinked.failure}")
            }
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_link WHERE link_state = 'ACTIVE'"))
            assertEquals(0L, queryCount(driver, "SELECT count(*) FROM recurring_bill_occurrence_claim"))
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_match_candidate WHERE state = 'STALE' " +
                        "AND transaction_id IS NULL AND decided_at = '2026-12-03T00:00:00Z'",
                ),
                "explicit unlink demotes the accepted candidate and clears its transaction binding",
            )
            val transactionId = TransactionId("tx-req-unlink")
            exec(
                driver,
                "INSERT INTO recurring_bill_match_candidate(ledger_id, candidate_id, plan_id, occurrence_key, " +
                    "transaction_id, import_candidate_id, evidence_kind, state, evidence_ref, created_at, decided_at) " +
                    "VALUES ('${ledgerId.value}','candidate-replacement','plan-rent','${key.value}',NULL,NULL," +
                    "'DATE_AMOUNT','PENDING','replacement-evidence','2026-12-03T01:00:00Z',NULL)",
            )
            val accepted =
                DecideRecurringBillMatchCandidate(recurringStore, clock).accept(ledgerId, "candidate-replacement")
            when (accepted) {
                is RecurringBillOperationResult.Success -> Unit
                is RecurringBillOperationResult.Rejected -> error("accept rejected: ${accepted.failure}")
            }
            val relinked =
                LinkRecurringBillOccurrence(recurringStore, clock)
                    .execute(
                        LinkRecurringBillOccurrenceRequest(
                            ledgerId = ledgerId,
                            planId = planId,
                            occurrenceKey = key,
                            transactionId = transactionId,
                            matchCandidateId = "candidate-replacement",
                        ),
                    )
            when (relinked) {
                is RecurringBillOperationResult.Success -> Unit
                is RecurringBillOperationResult.Rejected -> error("relink rejected: ${relinked.failure}")
            }
            val newLink =
                assertNotNull(recurringStore.loadActiveLinkForOccurrence(ledgerId, planId, key))
            assertEquals(transactionId, newLink.transactionId)
            assertEquals("candidate-replacement", newLink.matchCandidateId)
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_match_candidate WHERE state = 'STALE' " +
                        "AND transaction_id IS NULL",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_match_candidate WHERE candidate_id = 'candidate-replacement' " +
                        "AND state = 'ACCEPTED' AND transaction_id = 'tx-req-unlink'",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM recurring_bill_occurrence WHERE occurrence_key = '${key.value}' " +
                        "AND stage = 'LINKED_CONFIRMED'",
                ),
            )
        } finally {
            driver.close()
        }
    }
}
