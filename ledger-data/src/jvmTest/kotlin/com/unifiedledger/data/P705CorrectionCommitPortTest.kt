package com.unifiedledger.data

import com.unifiedledger.application.CatalogAdmissionReader
import com.unifiedledger.application.CorrectTransactionVersionResult
import com.unifiedledger.application.ENTRY_NOTE_MAX_CODE_POINTS
import com.unifiedledger.application.ExecuteCorrectTransactionVersion
import com.unifiedledger.application.ExecuteVoidTransaction
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ExplicitlyConfirmedTransactionCorrection
import com.unifiedledger.application.IMPORT_FUNDING_RULE_LEGACY_SETTLED
import com.unifiedledger.application.LedgerCurrentStateResult
import com.unifiedledger.application.QueryLedgerCurrentState
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.SummarizeLedgerActivity
import com.unifiedledger.application.TransactionCorrectionPlan
import com.unifiedledger.application.TransactionCorrectionReceipt
import com.unifiedledger.application.TransactionCorrectionRequestIdentity
import com.unifiedledger.application.TransactionCorrectionRequestSnapshot
import com.unifiedledger.application.VoidTransactionRequest
import com.unifiedledger.application.VoidTransactionResult
import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.Category
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.P705FailureCode
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.domain.VoidReasonCode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * P7-05.B correction commit evidence (spec sections 3.2/4.3; acceptance vectors V-04..V-10,
 * V-12, V-13, V-18). Every expectation uses the spec's exact values: the corrected amount is
 * 80.00 where the original was 100.00, `occurred_at`/`effective_at` are copied verbatim, only
 * `statistics_at` follows the request, and the reconciliation/evidence/lending/import owners
 * stay at zero rows.
 */
class P705CorrectionCommitPortTest {
    private val ledgerId = P705Fixture.ledgerId
    private val catalog = P705Fixture.catalog()
    private val firstVersionId = TransactionVersionId("tx-expense-100-version-1")

    private fun correct(
        harness: P705Database,
        ids: P705Ids,
        requestId: RequestId,
        transactionId: String = "tx-expense-100",
        amountMinor: Long = 8_000L,
        statisticsAt: Instant = P705Fixture.marchStatistics,
        note: String? = "corrected",
        expectedVersionId: TransactionVersionId = firstVersionId,
        categoryId: com.unifiedledger.domain.CategoryId = P705Fixture.food,
        fundingAccountId: com.unifiedledger.domain.AccountId = P705Fixture.bankA,
        admissionReader: com.unifiedledger.application.CatalogAdmissionReader = P705Fixture.admissionReader,
    ): CorrectTransactionVersionResult =
        ExecuteCorrectTransactionVersion(harness.correctionPort, ids.correctSource, admissionReader)
            .execute(
                ExplicitlyConfirmedTransactionCorrection(
                    ledgerId = ledgerId,
                    requestId = requestId,
                    transactionId = TransactionId(transactionId),
                    expectedCurrentVersionId = expectedVersionId,
                    note = note,
                    statisticsAt = statisticsAt,
                    amount = Money.ofMinor(amountMinor, P705Fixture.cny),
                    categoryId = categoryId,
                    fundingAccountId = fundingAccountId,
                    confirmation = ExplicitManualSave,
                ),
            )

    private val ownerTables =
        listOf(
            "posting_reconciliation",
            "posting_reconciliation_history",
            "evidence_link",
            "evidence_link_history",
            "evidence_projection",
            "reconciliation_correction_snapshot",
            "lending_position",
            "lending_position_history",
            "import_confirmation",
            "import_receipt",
            "import_candidate_status_history",
        )

    private fun ownerCounts(harness: P705Database): Map<String, Long> = ownerTables.associateWith { table -> harness.ledgerQueryCount("SELECT count(*) FROM $table") }

    @Test
    fun amountCorrectionAppendsVersionTwoKeepsHistoryAndLeavesTheOwnersAtZero() {
        P705Database.create("p705-correct-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            val ids = P705Ids("p705-correct")
            val ownersBefore = ownerCounts(harness)
            assertEquals(0L, ownersBefore.values.sum())

            val result = correct(harness, ids, ids.requestId())
            val created = assertIs<CorrectTransactionVersionResult.Created>(result)

            // V-06: version_number + 1, a fresh posting set, and the old version untouched.
            assertEquals(2L, harness.versionCount("tx-expense-100"))
            assertEquals(created.receipt.versionId.value, harness.currentVersionId("tx-expense-100"))
            assertEquals(
                1L,
                harness.ledgerQueryCount("SELECT count(*) FROM transaction_version WHERE transaction_id = 'tx-expense-100' AND version_number = 2"),
            )
            assertEquals(
                1L,
                harness.ledgerQueryCount("SELECT count(*) FROM transaction_version WHERE version_id = 'tx-expense-100-version-1' AND version_number = 1 AND statistics_at = '2026-03-05T02:00:00Z'"),
            )
            // V-05: the new version carries 80.00 on both legs; the old posting set keeps 100.00.
            assertEquals(
                listOf(8_000L, -8_000L),
                harness.database.ledgerQueries
                    .currentVersionPostingsForTransaction(ledgerId.value, "tx-expense-100") { _, _, _, amountMinor, _, _ ->
                        amountMinor
                    }.executeAsList(),
            )
            assertEquals(
                listOf(10_000L, -10_000L),
                harness.ledgerQueryLongs(
                    "SELECT amount_minor FROM posting WHERE posting_set_id = 'tx-expense-100-posting-set-1' ORDER BY posting_index",
                ),
            )
            // The three time columns: occurred_at/effective_at verbatim, statistics_at from the request.
            assertEquals(
                "2026-03-05T02:00:00Z|2026-03-05T02:00:00Z|2026-03-05T02:00:00Z",
                harness.ledgerQueryText(
                    "SELECT occurred_at || '|' || effective_at || '|' || statistics_at FROM transaction_version " +
                        "WHERE version_id = '${created.receipt.versionId.value}'",
                ),
            )
            // Only 80 participates in the effective surfaces, and no new economic event appeared.
            assertEquals(
                listOf(8_000L, -8_000L),
                harness.readAdapter
                    .loadLedgerEntryRows(ledgerId)
                    .single()
                    .postings
                    .map { it.amount.minorUnits },
            )
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM ledger_transaction"))
            assertEquals(4L, harness.ledgerQueryCount("SELECT count(*) FROM posting"))
            val state =
                assertIs<LedgerCurrentStateResult.Success>(
                    QueryLedgerCurrentState(harness.readAdapter, ledgerId, catalog).query(),
                ).state
            assertEquals(-8_000L, state.balances.single { it.accountId == P705Fixture.bankA }.ledgerSignedMinorUnits)
            assertEquals(
                listOf(8_000L),
                SummarizeLedgerActivity(catalog).summarize(state).totalsByCurrency.map { it.expenseMinorUnits },
            )
            // V-12: the reconciliation/evidence/lending/import owners keep zero rows.
            assertEquals(ownersBefore, ownerCounts(harness))
        }
    }

    @Test
    fun crossMonthStatisticsCorrectionMovesOnlyTheBucketAndKeepsTheOccurredTime() {
        P705Database.create("p705-correct-month-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            val ids = P705Ids("p705-correct-month")
            assertIs<CorrectTransactionVersionResult.Created>(
                correct(harness, ids, ids.requestId(), statisticsAt = P705Fixture.aprilStatistics),
            )
            val row = harness.readAdapter.loadLedgerEntryRows(ledgerId).single()
            assertEquals(P705Fixture.aprilStatistics, row.statisticsAt)
            assertEquals(P705Fixture.marchStatistics, row.occurredAt)
            assertEquals(
                "2026-03-05T02:00:00Z",
                harness.ledgerQueryText("SELECT occurred_at FROM transaction_version WHERE version_id = '${ids.lastVersionId}'"),
            )
            // The month bucket key is the row's statistics_at (MonthlyBuckets is a pure
            // function of this value and is covered by the ledger-application suite), so the
            // cross-month correction lands the row in April only.
            assertEquals(
                listOf(P705Fixture.aprilStatistics),
                harness.readAdapter.loadLedgerEntryRows(ledgerId).map { it.statisticsAt },
            )
            assertEquals(
                "2026-04-05T02:00:00Z",
                harness.ledgerQueryText("SELECT statistics_at FROM transaction_version WHERE version_id = '${ids.lastVersionId}'"),
            )
        }
    }

    /**
     * V-07 through the real monthly projection (D-158 section 4): the row-set-layer assertion
     * above does not exercise `QueryMonthlyActivity`. Re-asserted here on the unified monthly use
     * case: after a cross-month `statistics_at` correction the effect is counted in April only,
     * March is zero, and `occurredAt` (the source-document time) is unchanged.
     */
    @Test
    fun crossMonthCorrectionMovesOnlyTheStatisticsMonthThroughTheMonthlyProjection() {
        P705Database.create("p705-correct-month-projection-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            val ids = P705Ids("p705-correct-month-projection")
            val clock = fixedClock(Instant.parse("2026-04-20T00:00:00Z"))
            val query = com.unifiedledger.application.QueryMonthlyActivity(harness.readAdapter, ledgerId, catalog, clock)
            val march = kotlinx.datetime.YearMonth(2026, 3)
            val april = kotlinx.datetime.YearMonth(2026, 4)

            fun activity(month: kotlinx.datetime.YearMonth) = assertIs<com.unifiedledger.application.MonthlyActivityResult.Success>(query.query(month)).activity

            // Before the correction the expense sits in March.
            assertEquals(1, activity(march).currencies.single().transactionCount)
            assertEquals(0, activity(april).currencies.single().transactionCount)

            assertIs<CorrectTransactionVersionResult.Created>(
                correct(harness, ids, ids.requestId(), amountMinor = 10_000L, statisticsAt = P705Fixture.aprilStatistics),
            )

            // After the cross-month correction the effect is counted in April only; March is zero.
            assertEquals(0, activity(march).currencies.single().transactionCount)
            assertEquals(1, activity(april).currencies.single().transactionCount)
            assertEquals(10_000L, activity(april).currencies.single().netExpenseMinorUnits)
            // The source-document time is unchanged: only statistics_at follows the request.
            val row = harness.readAdapter.loadLedgerEntryRows(ledgerId).single()
            assertEquals(P705Fixture.marchStatistics, row.occurredAt)
            assertEquals(P705Fixture.aprilStatistics, row.statisticsAt)
        }
    }

    @Test
    fun aNoteOnlyCorrectionReusesTheCurrentPostingSetAndKeepsPostingIdentity() {
        P705Database.create("p705-correct-note-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            val ids = P705Ids("p705-correct-note")
            val created =
                assertIs<CorrectTransactionVersionResult.Created>(
                    correct(harness, ids, ids.requestId(), amountMinor = 10_000L, note = "renamed"),
                )
            // Spec section 3.2's frozen write form: an unchanged (accountId, amount, currency)
            // leg set keeps the current posting set, so posting identity is not rebound and the
            // basis of "unchanged funding legs keep their reconciliation rows and evidence
            // links" holds. Version 2 binds the same set and the same posting rows.
            assertEquals(
                "tx-expense-100-posting-set-1",
                harness.ledgerQueryText("SELECT posting_set_id FROM transaction_version WHERE version_id = '${created.receipt.versionId.value}'"),
            )
            assertEquals(
                listOf("tx-expense-100-posting-0", "tx-expense-100-posting-1"),
                harness.ledgerQueryTexts("SELECT posting_id FROM posting ORDER BY posting_index"),
            )
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM posting_set"))
            assertEquals(2L, harness.versionCount("tx-expense-100"))
            assertEquals(
                "renamed",
                harness.ledgerQueryText("SELECT note FROM transaction_version WHERE version_id = '${created.receipt.versionId.value}'"),
            )
            // A real leg change still allocates a fresh posting set with fresh posting ids.
            assertIs<CorrectTransactionVersionResult.Created>(
                correct(
                    harness,
                    ids,
                    ids.requestId(),
                    amountMinor = 8_000L,
                    note = "renamed",
                    expectedVersionId = TransactionVersionId(created.receipt.versionId.value),
                ),
            )
            val secondVersionId = harness.currentVersionId("tx-expense-100")
            assertEquals(2L, harness.ledgerQueryCount("SELECT count(*) FROM posting_set"))
            assertEquals(4L, harness.ledgerQueryCount("SELECT count(*) FROM posting"))
            assertTrue(
                harness.ledgerQueryText("SELECT posting_set_id FROM transaction_version WHERE version_id = '$secondVersionId'") !=
                    "tx-expense-100-posting-set-1",
            )
            // The reused set is untouched by either correction.
            assertEquals(
                listOf(10_000L, -10_000L),
                harness.ledgerQueryLongs(
                    "SELECT amount_minor FROM posting WHERE posting_set_id = 'tx-expense-100-posting-set-1' ORDER BY posting_index",
                ),
            )
        }
    }

    @Test
    fun overLongNoteIsAFieldRejectionAtTheExistingEntryBound() {
        P705Database.create("p705-note-bound-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            val ids = P705Ids("p705-note-bound")
            // The frozen bound itself is admissible (spec section 3.2 "备注长度沿既有上限").
            val atBound = "x".repeat(ENTRY_NOTE_MAX_CODE_POINTS)
            assertIs<CorrectTransactionVersionResult.Created>(
                correct(harness, ids, ids.requestId(), amountMinor = 10_000L, note = atBound),
            )
            // One code point over is an inadmissible field value with zero writes; the claim is
            // discarded, so the identity is not left behind either.
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_FIELD_NOT_SUPPORTED),
                correct(
                    harness,
                    ids,
                    ids.requestId(),
                    amountMinor = 10_000L,
                    note = atBound + "x",
                    expectedVersionId = TransactionVersionId(harness.currentVersionId("tx-expense-100")),
                ),
            )
            assertEquals(2L, harness.versionCount("tx-expense-100"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_receipt"))
        }
    }

    /**
     * The plan callback is a public port, so the write boundary must enforce the ledger's
     * posting-set invariant itself instead of trusting the caller: an unbalanced plan is a
     * typed rejection with zero writes (no version, no posting set, no leftover claim).
     */
    @Test
    fun theWriteBoundaryRejectsAPlanWhosePostingsDoNotFormAPostingSet() {
        P705Database.create("p705-posting-boundary-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            val ids = P705Ids("p705-posting-boundary")
            val correctionIds = ids.correctIds()
            val requestId = ids.requestId()
            val snapshot =
                TransactionCorrectionRequestSnapshot(
                    ledgerId = ledgerId,
                    transactionId = TransactionId("tx-expense-100"),
                    expectedCurrentVersionId = TransactionVersionId("tx-expense-100-version-1"),
                    note = "unbalanced",
                    statisticsAt = P705Fixture.marchStatistics,
                    amount = Money.ofMinor(8_000L, P705Fixture.cny),
                    categoryId = P705Fixture.food,
                    fundingAccountId = P705Fixture.bankA,
                )
            val result =
                harness.correctionPort.commitOnce(
                    TransactionCorrectionRequestIdentity(ledgerId, requestId),
                    snapshot,
                ) {
                    TransactionCorrectionPlan.Commit(
                        receipt =
                            TransactionCorrectionReceipt(
                                confirmationId = correctionIds.confirmationId,
                                transactionId = TransactionId("tx-expense-100"),
                                versionId = correctionIds.versionId,
                                expectedCurrentVersionId = snapshot.expectedCurrentVersionId,
                            ),
                        postingSetId = correctionIds.postingSetId,
                        postings =
                            listOf(
                                Posting(correctionIds.categoryPostingId, P705Fixture.expenseAccount, Money.ofMinor(8_000L, P705Fixture.cny)),
                                Posting(correctionIds.fundingPostingId, P705Fixture.bankA, Money.ofMinor(-7_000L, P705Fixture.cny)),
                            ),
                        reuseCurrentPostingSet = false,
                    )
                }
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_CONSTRAINT_VIOLATION),
                result,
            )
            assertEquals(1L, harness.versionCount("tx-expense-100"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM posting_set"))
            assertEquals(2L, harness.ledgerQueryCount("SELECT count(*) FROM posting"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_receipt"))
        }
    }

    @Test
    fun staleExpectedVersionIsItsOwnVariantWithZeroWrites() {
        P705Database.create("p705-stale-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            val ids = P705Ids("p705-stale")
            val first = correct(harness, ids, ids.requestId())
            assertIs<CorrectTransactionVersionResult.Created>(first)

            // A new request id still carrying the superseded CAS token must not auto-advance.
            val stale =
                correct(
                    harness,
                    ids,
                    ids.requestId(),
                    amountMinor = 6_000L,
                    expectedVersionId = firstVersionId,
                )
            assertEquals(CorrectTransactionVersionResult.StaleCurrentVersion, stale)
            assertEquals(2L, harness.versionCount("tx-expense-100"))
            // The stale claim was discarded, so only the successful correction left a request row.
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_receipt"))
            // Re-reading the CAS token and retrying succeeds (no silent reuse of the latest version).
            val retried =
                correct(
                    harness,
                    ids,
                    ids.requestId(),
                    amountMinor = 6_000L,
                    expectedVersionId = TransactionVersionId(harness.currentVersionId("tx-expense-100")),
                )
            assertIs<CorrectTransactionVersionResult.Created>(retried)
            assertEquals(3L, harness.versionCount("tx-expense-100"))
        }
    }

    @Test
    fun equivalentReplayReturnsTheOriginalReceiptAndChangedReplayIsAConflict() {
        P705Database.create("p705-replay-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            val ids = P705Ids("p705-replay")
            val requestId = ids.requestId()
            val created = assertIs<CorrectTransactionVersionResult.Created>(correct(harness, ids, requestId))

            // Same request id, same snapshot: the original receipt, zero new entities.
            val replay = correct(harness, ids, requestId)
            assertEquals(CorrectTransactionVersionResult.NoChange(created.receipt), replay)
            assertEquals(2L, harness.versionCount("tx-expense-100"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_receipt"))

            // Same request id, changed snapshot: a conflict with zero writes.
            val conflict = correct(harness, ids, requestId, amountMinor = 7_000L)
            assertEquals(
                CorrectTransactionVersionResult.RequestIdentityConflict(
                    com.unifiedledger.application.TransactionCorrectionRequestIdentity(ledgerId, requestId),
                ),
                conflict,
            )
            assertEquals(2L, harness.versionCount("tx-expense-100"))

            // Replay after success carrying the newly read CAS token is an identity conflict,
            // never a stale: replay resolution precedes CAS evaluation.
            val newTokenReplay =
                correct(
                    harness,
                    ids,
                    requestId,
                    expectedVersionId = TransactionVersionId(harness.currentVersionId("tx-expense-100")),
                )
            assertIs<CorrectTransactionVersionResult.RequestIdentityConflict>(newTokenReplay)
            assertEquals(2L, harness.versionCount("tx-expense-100"))
        }
    }

    @Test
    fun rejectedCorrectionWritesNothing() {
        P705Database.create("p705-reject-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            val ids = P705Ids("p705-reject")
            val requestId = ids.requestId()

            // An inactive category is a typed rejection with zero writes (V-04/V-11 analogue).
            val inactiveCatalog =
                com.unifiedledger.domain.LedgerCatalog
                    .create(
                        accounts = catalog.accounts,
                        categories =
                            catalog.categories.map {
                                if (it.id == P705Fixture.food) it.copy(active = false) else it
                            },
                    ).let { assertIs<com.unifiedledger.domain.DomainResult.Success<com.unifiedledger.domain.LedgerCatalog>>(it).value }
            val rejected =
                correct(
                    harness,
                    ids,
                    requestId,
                    admissionReader = com.unifiedledger.application.CatalogAdmissionReader { inactiveCatalog },
                )
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE),
                rejected,
            )
            assertEquals(1L, harness.versionCount("tx-expense-100"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_receipt"))
            assertEquals(2L, harness.ledgerQueryCount("SELECT count(*) FROM posting"))

            // An unavailable catalog fails closed instead of admitting the stale snapshot.
            val unavailable =
                correct(
                    harness,
                    ids,
                    requestId,
                    admissionReader = com.unifiedledger.application.CatalogAdmissionReader { null },
                )
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE),
                unavailable,
            )
            assertEquals(1L, harness.versionCount("tx-expense-100"))

            // A non-positive amount is a rejected field with zero writes.
            val invalidAmount = correct(harness, ids, requestId, amountMinor = 0L)
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_FIELD_NOT_SUPPORTED),
                invalidAmount,
            )
            assertEquals(1L, harness.versionCount("tx-expense-100"))
        }
    }

    @Test
    fun unsupportedKindsLineagesAndVoidedTargetsAreTypedRejections() {
        P705Database.create("p705-unsupported-").use { harness ->
            // ACCOUNT_TRANSFER: the transfer slice's new behavior - the kind gate admits the row,
            // and this ordinary-shaped helper payload (no destination account) fails the transfer
            // row's write-time invariant as a typed zero-write rejection. The claim-first
            // transfer vectors live in P705TransferCorrectionInvalidationTest.
            harness.insertTransactionOfKind("tx-transfer", com.unifiedledger.domain.TransactionKind.ACCOUNT_TRANSFER)
            // The remaining later-slice matrix rows (D-158 section 4): REFUND_RECEIPT (DP-13),
            // CREDIT_REPAYMENT (product-reachable import lineage, DP-5) and a canonical-only kind
            // (LEND, persisted as kind=EXPENSE + canonical_kind) must all be typed rejections.
            harness.insertTransactionOfKind("tx-refund", com.unifiedledger.domain.TransactionKind.REFUND_RECEIPT)
            harness.insertTransactionOfKind("tx-credit", com.unifiedledger.domain.TransactionKind.CREDIT_REPAYMENT)
            harness.insertTransactionOfKind("tx-lend", com.unifiedledger.domain.TransactionKind.LEND)
            // An import-created EXPENSE: the lineage is a later slice (DP-5).
            harness.insertOrdinaryExpense("tx-imported", amountMinor = 10_000L)
            harness.insertImportCreationConfirmation("tx-imported")
            harness.insertOrdinaryExpense("tx-voided", amountMinor = 10_000L)
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)

            val ids = P705Ids("p705-unsupported")
            val transferVersionsBefore = harness.versionCount("tx-transfer")
            val transferRequestsBefore = harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request")
            assertEquals(1L, transferVersionsBefore)
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_FIELD_NOT_SUPPORTED),
                correct(harness, ids, ids.requestId(), transactionId = "tx-transfer"),
            )
            assertEquals(transferVersionsBefore, harness.versionCount("tx-transfer"))
            assertEquals(transferRequestsBefore, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
            val refundVersionsBefore = harness.versionCount("tx-refund")
            val refundRequestsBefore = harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request")
            assertEquals(1L, refundVersionsBefore)
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_KIND_NOT_SUPPORTED),
                correct(harness, ids, ids.requestId(), transactionId = "tx-refund"),
            )
            assertEquals(refundVersionsBefore, harness.versionCount("tx-refund"))
            assertEquals(refundRequestsBefore, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
            val creditVersionsBefore = harness.versionCount("tx-credit")
            val creditRequestsBefore = harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request")
            assertEquals(1L, creditVersionsBefore)
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_KIND_NOT_SUPPORTED),
                correct(harness, ids, ids.requestId(), transactionId = "tx-credit"),
            )
            assertEquals(creditVersionsBefore, harness.versionCount("tx-credit"))
            assertEquals(creditRequestsBefore, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
            val lendVersionsBefore = harness.versionCount("tx-lend")
            val lendRequestsBefore = harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request")
            assertEquals(1L, lendVersionsBefore)
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_KIND_NOT_SUPPORTED),
                correct(harness, ids, ids.requestId(), transactionId = "tx-lend"),
            )
            assertEquals(lendVersionsBefore, harness.versionCount("tx-lend"))
            assertEquals(lendRequestsBefore, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
            val importedVersionsBefore = harness.versionCount("tx-imported")
            val importedRequestsBefore = harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request")
            assertEquals(1L, importedVersionsBefore)
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_CREATION_LINEAGE_NOT_SUPPORTED),
                correct(harness, ids, ids.requestId(), transactionId = "tx-imported"),
            )
            assertEquals(importedVersionsBefore, harness.versionCount("tx-imported"))
            assertEquals(importedRequestsBefore, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
            // Load-bearing zero-write assertion: the call above rides the helper default CAS token
            // (tx-expense-100-version-1), so the claim's CAS copy would find zero rows and report
            // StaleCurrentVersion even without the lineage gate. This second request carries the
            // target's real current token, so the lineage gate is the only thing that can reject
            // it: without the gate the correction would append version 2, a request and a receipt.
            val importedCurrentVersionId = harness.currentVersionId("tx-imported")
            val importedLoadBearingVersionsBefore = harness.versionCount("tx-imported")
            val importedLoadBearingRequestsBefore = harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request")
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_CREATION_LINEAGE_NOT_SUPPORTED),
                correct(
                    harness,
                    ids,
                    ids.requestId(),
                    transactionId = "tx-imported",
                    amountMinor = 10_000L,
                    expectedVersionId = TransactionVersionId(importedCurrentVersionId),
                    categoryId = P705Fixture.food,
                    fundingAccountId = P705Fixture.bankA,
                ),
            )
            assertEquals(importedLoadBearingVersionsBefore, harness.versionCount("tx-imported"))
            assertEquals(importedLoadBearingRequestsBefore, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
            val missingVersionsBefore = harness.versionCount("tx-missing")
            val missingRequestsBefore = harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request")
            assertEquals(0L, missingVersionsBefore)
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_TRANSACTION_NOT_FOUND),
                correct(harness, ids, ids.requestId(), transactionId = "tx-missing"),
            )
            assertEquals(missingVersionsBefore, harness.versionCount("tx-missing"))
            assertEquals(missingRequestsBefore, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
            // A CAS token that is not the current version — including one that never existed
            // — is the stale variant, not a not-found: the transaction is in this ledger.
            val staleVersionsBefore = harness.versionCount("tx-expense-100")
            val staleRequestsBefore = harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request")
            assertEquals(1L, staleVersionsBefore)
            assertEquals(
                CorrectTransactionVersionResult.StaleCurrentVersion,
                correct(
                    harness,
                    ids,
                    ids.requestId(),
                    transactionId = "tx-expense-100",
                    expectedVersionId = TransactionVersionId("version-of-another-ledger"),
                ),
            )
            assertEquals(staleVersionsBefore, harness.versionCount("tx-expense-100"))
            assertEquals(staleRequestsBefore, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
            assertEquals(1L, harness.versionCount("tx-expense-100"))
            // Void the target and prove a voided transaction cannot be corrected (DP-8).
            assertIs<com.unifiedledger.application.VoidTransactionResult.Created>(
                com.unifiedledger.application
                    .ExecuteVoidTransaction(
                        harness.voidPort,
                        ids.voidSource,
                        fixedClock(P705Fixture.voidedAt),
                    ).execute(
                        com.unifiedledger.application.VoidTransactionRequest(
                            ledgerId = ledgerId,
                            requestId = ids.requestId(),
                            transactionId = TransactionId("tx-voided"),
                            reason = com.unifiedledger.domain.VoidReason(com.unifiedledger.domain.VoidReasonCode.MIS_ENTERED),
                            confirmation = ExplicitManualSave,
                        ),
                    ),
            )
            val voidedVersionsBefore = harness.versionCount("tx-voided")
            val voidedRequestsBefore = harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request")
            assertEquals(1L, voidedVersionsBefore)
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_TRANSACTION_VOIDED),
                correct(harness, ids, ids.requestId(), transactionId = "tx-voided"),
            )
            assertEquals(voidedVersionsBefore, harness.versionCount("tx-voided"))
            assertEquals(voidedRequestsBefore, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
            assertEquals(1L, harness.versionCount("tx-voided"))
            assertEquals(1L, harness.versionCount("tx-expense-100"))
        }
    }

    @Test
    fun concurrentCorrectionsOfTheSameVersionHaveExactlyOneWinner() {
        P705Database.create("p705-concurrent-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            val first = P705Ids("p705-concurrent-a")
            val second = P705Ids("p705-concurrent-b")
            val ready = CountDownLatch(2)
            val start = CountDownLatch(1)
            val executor = Executors.newFixedThreadPool(2)
            try {
                val requestIds = listOf(first.requestId(), second.requestId())
                val idSources = listOf(first.correctSource, second.correctSource)
                val futures =
                    listOf(0, 1).map { index ->
                        executor.submit<CorrectTransactionVersionResult> {
                            ready.countDown()
                            check(start.await(5, TimeUnit.SECONDS))
                            P705Database.open(harness.filePath).use { connection ->
                                ExecuteCorrectTransactionVersion(
                                    connection.correctionPort,
                                    idSources[index],
                                    P705Fixture.admissionReader,
                                ).execute(
                                    ExplicitlyConfirmedTransactionCorrection(
                                        ledgerId = ledgerId,
                                        requestId = requestIds[index],
                                        transactionId = TransactionId("tx-expense-100"),
                                        expectedCurrentVersionId = firstVersionId,
                                        note = "concurrent $index",
                                        statisticsAt = P705Fixture.marchStatistics,
                                        amount = Money.ofMinor(if (index == 0) 8_000L else 9_000L, P705Fixture.cny),
                                        categoryId = P705Fixture.food,
                                        fundingAccountId = P705Fixture.bankA,
                                        confirmation = ExplicitManualSave,
                                    ),
                                )
                            }
                        }
                    }
                assertTrue(ready.await(5, TimeUnit.SECONDS))
                start.countDown()
                val results = futures.map { it.get(20, TimeUnit.SECONDS) }
                assertEquals(1, results.count { it is CorrectTransactionVersionResult.Created })
                assertEquals(1, results.count { it == CorrectTransactionVersionResult.StaleCurrentVersion })
                assertEquals(2L, harness.versionCount("tx-expense-100"))
                assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_receipt"))
                assertEquals(4L, harness.ledgerQueryCount("SELECT count(*) FROM posting"))
                // The loser left no request claim behind, so its identity stays retryable.
                assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
            } finally {
                executor.shutdownNow()
            }
        }
    }

    @Test
    fun correctionOnALedgerWithoutAnyReconciliationRowsCannotReachTheMatchedLegCode() {
        // V-08: a transfer-free fixture has zero reconciliation and evidence rows before and
        // after the correction, so the defensive P705_MATCHED_FUNDING_LEG_CHANGED path is dead.
        P705Database.create("p705-v08-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            val ids = P705Ids("p705-v08")
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM posting_reconciliation"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM evidence_link"))
            assertIs<CorrectTransactionVersionResult.Created>(correct(harness, ids, ids.requestId()))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM posting_reconciliation"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM evidence_link"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM evidence_projection"))
        }
    }

    // ---- Batch 4 (D-372): qualified import-created field edits --------------------------------

    /**
     * A WeChat-session import creation opens the version-correction port: the amount change
     * appends version 2 while `occurred_at` and the import source/confirmation history stay
     * untouched, and the single-transaction void entry stays closed for the imported lineage.
     * The fixture is a REAL creation chain (request, source, evidence, candidate, status pair,
     * confirmation, decision snapshot, live-intake session and its item), not a bare confirmation
     * row.
     */
    @Test
    fun aQualifiedWechatImportExpenseIsCorrectableWithoutTouchingItsImportLineage() {
        P705Database.create("p705-import-edit-").use { harness ->
            harness.insertOrdinaryExpense("tx-import-expense", amountMinor = 10_000L)
            seedCorrectionCatalogRows(harness)
            seedQualifiedImportCreation(
                harness = harness,
                transactionId = "tx-import-expense",
                formatId = "wechat-xlsx",
                categoryId = P705Fixture.food,
                fundingAccountId = P705Fixture.bankA,
            )
            val ids = P705Ids("p705-import-edit")
            val created =
                assertIs<CorrectTransactionVersionResult.Created>(
                    correct(
                        harness = harness,
                        ids = ids,
                        requestId = ids.requestId(),
                        transactionId = "tx-import-expense",
                        expectedVersionId = TransactionVersionId("tx-import-expense-version-1"),
                        amountMinor = 8_000L,
                    ),
                )
            assertEquals(2L, harness.versionCount("tx-import-expense"))
            assertEquals(created.receipt.versionId.value, harness.currentVersionId("tx-import-expense"))
            assertEquals(
                listOf(8_000L, -8_000L),
                harness.ledgerQueryLongs(
                    "SELECT amount_minor FROM posting WHERE posting_set_id = " +
                        "(SELECT posting_set_id FROM transaction_version WHERE version_id = '${created.receipt.versionId.value}') " +
                        "ORDER BY posting_index",
                ),
            )
            // The source occurrence time is copied verbatim; the correction never re-dates the entry.
            assertEquals(
                P705Fixture.marchStatistics.toString(),
                harness.ledgerQueryText("SELECT occurred_at FROM transaction_version WHERE version_id = '${created.receipt.versionId.value}'"),
            )
            // Import history is retained row for row: one creation confirmation, one source row,
            // the session that carried the provider evidence.
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM import_confirmation WHERE transaction_id = 'tx-import-expense'"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM import_source_record WHERE source_id = 'source-import-import-expense'"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM import_session WHERE input_ref = 'input-ref-import-import-expense'"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM import_receipt WHERE transaction_id = 'tx-import-expense'"))
            // Single-transaction void of the imported lineage is still batch 5: zero writes.
            val voidIds = P705Ids("p705-import-edit-void")
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_CREATION_LINEAGE_NOT_SUPPORTED),
                ExecuteVoidTransaction(harness.voidPort, voidIds.voidSource, fixedClock(P705Fixture.voidedAt)).execute(
                    VoidTransactionRequest(
                        ledgerId = ledgerId,
                        requestId = voidIds.requestId(),
                        transactionId = TransactionId("tx-import-expense"),
                        reason = VoidReason(VoidReasonCode.MIS_ENTERED, "wrong"),
                        confirmation = ExplicitManualSave,
                    ),
                ),
            )
            assertEquals(2L, harness.versionCount("tx-import-expense"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
        }
    }

    /**
     * The provider gate is fail-closed: a bank-format session and a pre-session legacy row (no
     * session at all, so no explicit provider evidence) both keep the blanket rejection with zero
     * writes. These are the "history/bank fakes keep rejecting" vectors beside the qualified
     * control above.
     */
    @Test
    fun unqualifiedImportLineageStaysClosedWithZeroWrites() {
        listOf("cmb-csv", null).forEachIndexed { index, formatId ->
            P705Database.create("p705-import-closed-$index-").use { harness ->
                val transactionId = "tx-import-closed-$index"
                harness.insertOrdinaryExpense(transactionId, amountMinor = 10_000L)
                seedCorrectionCatalogRows(harness)
                seedQualifiedImportCreation(
                    harness = harness,
                    transactionId = transactionId,
                    formatId = formatId,
                    categoryId = P705Fixture.food,
                    fundingAccountId = P705Fixture.bankA,
                )
                val ids = P705Ids("p705-import-closed-$index")
                assertEquals(
                    CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_CREATION_LINEAGE_NOT_SUPPORTED),
                    correct(
                        harness = harness,
                        ids = ids,
                        requestId = ids.requestId(),
                        transactionId = transactionId,
                        expectedVersionId = TransactionVersionId("$transactionId-version-1"),
                    ),
                )
                assertEquals(1L, harness.versionCount(transactionId))
                assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
                assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_receipt"))
            }
        }
    }

    /**
     * The immutable provenance and the target-leg types both refuse the proprietary shapes: a
     * qualified ordinary lineage whose current version carries a LIABILITY leg (the mixed-payment
     * data shape under an EXPENSE kind) is refused by the leg probe, and a credit/mixed candidate
     * kind is refused by the creation admission before any plan exists. Neither may be rewritten
     * as a plain two-leg asset expense.
     */
    @Test
    fun aProprietaryLiabilityShapeCannotBeRewrittenAsAnOrdinaryAssetExpense() {
        P705Database.create("p705-import-mixed-leg-").use { harness ->
            val transactionId = "tx-import-mixed-leg"
            val liabilityAccountId = AccountId("liability-p705-mixed")
            insertMixedExpenseChain(harness, transactionId, liabilityAccountId)
            seedCorrectionCatalogRows(harness, liabilityAccountId = liabilityAccountId)
            seedQualifiedImportCreation(
                harness = harness,
                transactionId = transactionId,
                formatId = "alipay-csv",
                categoryId = P705Fixture.food,
                fundingAccountId = P705Fixture.bankA,
            )
            val ids = P705Ids("p705-import-mixed-leg")
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_KIND_NOT_SUPPORTED),
                correct(
                    harness = harness,
                    ids = ids,
                    requestId = ids.requestId(),
                    transactionId = transactionId,
                    expectedVersionId = TransactionVersionId("$transactionId-version-1"),
                    amountMinor = 10_000L,
                ),
            )
            assertEquals(1L, harness.versionCount(transactionId))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_receipt"))
        }
        P705Database.create("p705-import-mixed-provenance-").use { harness ->
            val transactionId = "tx-import-provenance"
            harness.insertOrdinaryExpense(transactionId, amountMinor = 10_000L)
            seedCorrectionCatalogRows(harness)
            seedQualifiedImportCreation(
                harness = harness,
                transactionId = transactionId,
                formatId = "alipay-csv",
                categoryId = P705Fixture.food,
                fundingAccountId = P705Fixture.bankA,
                candidateKind = "mixed_payment",
            )
            harness.database.ledgerQueries.insertImportCandidatePaymentProfile(
                ledger_id = ledgerId.value,
                candidate_id = "candidate-import-import-provenance",
                variant = "mixed_payment",
                asset_leg_kind_token = "asset_leg_token",
                credit_leg_kind_token = "credit_leg_token",
            )
            val ids = P705Ids("p705-import-mixed-provenance")
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_CREATION_LINEAGE_NOT_SUPPORTED),
                correct(
                    harness = harness,
                    ids = ids,
                    requestId = ids.requestId(),
                    transactionId = transactionId,
                    expectedVersionId = TransactionVersionId("$transactionId-version-1"),
                ),
            )
            assertEquals(1L, harness.versionCount(transactionId))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
        }
    }

    /**
     * Refund inheritance/capacity guard (D-372 batch 4): an original with an effective linked
     * refund may only be corrected note/statistics-only. The amount change and the category change
     * are typed zero-write rejections; the note-only change commits. This uses the ONE
     * effective-refund relation read ([SqlDelightEffectiveRefunds]) and the stored creation
     * category; the batch-3 capacity reader will later relax the amount half at the port's
     * documented guard point.
     */
    @Test
    fun aRefundLinkedOriginalOnlyAdmitsANoteOnlyCorrection() {
        P705Database.create("p705-refund-guard-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-origin", amountMinor = 10_000L)
            harness.insertManualExpenseCreationReceipt("tx-expense-origin")
            // The helper mints the canonical REFUND_RECEIPT itself (positive credit-liability
            // arrival leg), so only its amount is passed here.
            harness.insertProductLinkedRefund(
                originalTransactionId = "tx-expense-origin",
                refundTransactionId = "tx-refund",
                amountMinor = 4_000L,
            )
            val ids = P705Ids("p705-refund-guard")
            val originVersion = TransactionVersionId("tx-expense-origin-version-1")

            // Amount change: refused (the linked refund's capacity is derived from the original).
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_FIELD_NOT_SUPPORTED),
                correct(
                    harness = harness,
                    ids = ids,
                    requestId = ids.requestId(),
                    transactionId = "tx-expense-origin",
                    expectedVersionId = originVersion,
                    amountMinor = 8_000L,
                ),
            )
            assertEquals(1L, harness.versionCount("tx-expense-origin"))
            // Category change: refused (the refund inherited the creation category).
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_FIELD_NOT_SUPPORTED),
                correct(
                    harness = harness,
                    ids = ids,
                    requestId = ids.requestId(),
                    transactionId = "tx-expense-origin",
                    expectedVersionId = originVersion,
                    amountMinor = 10_000L,
                    categoryId = takeoutCategory,
                    admissionReader = admissionCatalogWithTakeoutCategory(),
                ),
            )
            assertEquals(1L, harness.versionCount("tx-expense-origin"))
            // Note-only: admitted, because the leg multiset and the creation category are unchanged.
            val created =
                assertIs<CorrectTransactionVersionResult.Created>(
                    correct(
                        harness = harness,
                        ids = ids,
                        requestId = ids.requestId(),
                        transactionId = "tx-expense-origin",
                        expectedVersionId = originVersion,
                        amountMinor = 10_000L,
                        note = "note only",
                    ),
                )
            assertEquals(2L, harness.versionCount("tx-expense-origin"))
            assertEquals(created.receipt.versionId.value, harness.currentVersionId("tx-expense-origin"))
            // The refund relationship itself is never touched by the correction.
            assertEquals(
                1L,
                harness.ledgerQueryCount(
                    "SELECT count(*) FROM import_candidate_decision_snapshot WHERE original_transaction_id = 'tx-expense-origin'",
                ),
            )
        }
    }

    /**
     * The detail read's single eligibility fact goes through the PRODUCTION read port (the same
     * admission helper the commit port runs), not a test-side copy of the SQL: qualified
     * WeChat/Alipay creation chains read true; bank-format, legacy (no session), proprietary
     * (liability leg) and manual rows read false. The commit-port vectors above prove the same
     * facts reject a write with the matching typed code.
     */
    @Test
    fun theDetailReadEligibilityFollowsTheProductionAdmission() {
        P705Database.create("p705-import-eligible-").use { harness ->
            harness.insertOrdinaryExpense("tx-import-wechat", amountMinor = 10_000L)
            seedCorrectionCatalogRows(harness)
            seedQualifiedImportCreation(harness, "tx-import-wechat", "wechat-xlsx", P705Fixture.food, P705Fixture.bankA)
            assertTrue(harness.readAdapter.isImportFieldCorrectionEligible(ledgerId, TransactionId("tx-import-wechat")))

            harness.insertOrdinaryExpense("tx-import-alipay", amountMinor = 10_000L)
            seedQualifiedImportCreation(harness, "tx-import-alipay", "alipay-csv", P705Fixture.food, P705Fixture.bankA)
            assertTrue(harness.readAdapter.isImportFieldCorrectionEligible(ledgerId, TransactionId("tx-import-alipay")))

            harness.insertOrdinaryExpense("tx-import-bank", amountMinor = 10_000L)
            seedQualifiedImportCreation(harness, "tx-import-bank", "cmb-csv", P705Fixture.food, P705Fixture.bankA)
            assertFalse(harness.readAdapter.isImportFieldCorrectionEligible(ledgerId, TransactionId("tx-import-bank")))

            harness.insertOrdinaryExpense("tx-import-legacy", amountMinor = 10_000L)
            seedQualifiedImportCreation(harness, "tx-import-legacy", null, P705Fixture.food, P705Fixture.bankA)
            assertFalse(harness.readAdapter.isImportFieldCorrectionEligible(ledgerId, TransactionId("tx-import-legacy")))

            harness.insertOrdinaryExpense("tx-manual-check", amountMinor = 10_000L)
            assertFalse(harness.readAdapter.isImportFieldCorrectionEligible(ledgerId, TransactionId("tx-manual-check")))
        }
        P705Database.create("p705-import-eligible-mixed-").use { harness ->
            val liability = AccountId("liability-p705-eligible-mixed")
            insertMixedExpenseChain(harness, "tx-import-mixed", liability)
            seedCorrectionCatalogRows(harness, liabilityAccountId = liability)
            seedQualifiedImportCreation(harness, "tx-import-mixed", "alipay-csv", P705Fixture.food, P705Fixture.bankA)
            assertFalse(harness.readAdapter.isImportFieldCorrectionEligible(ledgerId, TransactionId("tx-import-mixed")))
        }
    }

    private val takeoutCategory = CategoryId("category-p705-refund-takeout")
    private val takeoutAccount = AccountId("expense-p705-refund-takeout")

    private fun admissionCatalogWithTakeoutCategory(): CatalogAdmissionReader =
        CatalogAdmissionReader {
            when (
                val result =
                    LedgerCatalog.create(
                        accounts =
                            listOf(
                                Account(P705Fixture.bankA, ledgerId, AccountKind.ASSET, P705Fixture.cny, ownedByUser = true, realAccount = true),
                                Account(P705Fixture.expenseAccount, ledgerId, AccountKind.EXPENSE, P705Fixture.cny, ownedByUser = false, realAccount = false),
                                Account(takeoutAccount, ledgerId, AccountKind.EXPENSE, P705Fixture.cny, ownedByUser = false, realAccount = false),
                            ),
                        categories =
                            listOf(
                                Category(P705Fixture.foodParent, ledgerId, null, null, active = true),
                                Category(P705Fixture.food, ledgerId, P705Fixture.foodParent, P705Fixture.expenseAccount, active = true),
                                Category(takeoutCategory, ledgerId, P705Fixture.foodParent, takeoutAccount, active = true),
                            ),
                    )
            ) {
                is DomainResult.Success -> result.value
                is DomainResult.Failure -> error("refund-guard admission catalog must be valid")
            }
        }

    /** The catalog rows the proprietary-leg probe reads (its account-kind join needs them). */
    private fun seedCorrectionCatalogRows(
        harness: P705Database,
        liabilityAccountId: AccountId? = null,
    ) {
        fun account(
            accountId: AccountId,
            kind: String,
            realAccount: Long,
        ) {
            harness.database.ledgerQueries.insertCatalogAccount(
                ledger_id = ledgerId.value,
                account_id = accountId.value,
                name = "seed-${accountId.value}",
                kind = kind,
                currency_code = P705Fixture.cny.code,
                currency_precision = P705Fixture.cny.precision.toLong(),
                owned_by_user = 1L,
                real_account = realAccount,
                system_role = null,
                hidden = if (realAccount == 1L) 0L else 1L,
                active = 1L,
            )
        }
        account(P705Fixture.bankA, "ASSET", 1L)
        account(P705Fixture.expenseAccount, "EXPENSE", 0L)
        if (liabilityAccountId != null) account(liabilityAccountId, "LIABILITY", 1L)
    }

    /**
     * A real import creation chain for one already-created ordinary transaction: request, source,
     * evidence, candidate kind, the pending -> confirmed status pair, the creation confirmation,
     * the user's decision snapshot and (when the format is admitted) the live-intake session plus
     * the session item that carries the provider evidence. `formatId = null` seeds the legacy
     * no-session shape.
     */
    private fun seedQualifiedImportCreation(
        harness: P705Database,
        transactionId: String,
        formatId: String?,
        categoryId: CategoryId,
        fundingAccountId: AccountId,
        candidateKind: String = "ordinary_flow",
    ) {
        val suffix = transactionId.removePrefix("tx-")
        val requestId = "request-import-$suffix"
        val sourceId = "source-import-$suffix"
        val candidateId = "candidate-import-$suffix"
        val inputRef = "input-ref-import-$suffix"
        val occurredAt = P705Fixture.marchStatistics.toString()
        harness.database.ledgerQueries.claimImportRequest(ledgerId.value, requestId, "confirm_candidate")
        harness.database.ledgerQueries.insertImportSourceRecord(
            ledgerId.value,
            sourceId,
            requestId,
            inputRef,
            0L,
            "ordinary_flow_source",
            "content-hash-import-$suffix",
            1L,
            "valid_complete",
            10_000L,
            P705Fixture.cny.code,
            P705Fixture.cny.precision.toLong(),
            occurredAt,
            "out",
            "settled",
            "SETTLED",
            IMPORT_FUNDING_RULE_LEGACY_SETTLED,
            1L,
            occurredAt,
            // D-376 batch 1: the readable columns stay NULL for this synthetic seed.
            null,
            null,
            null,
            null,
            null,
        )
        harness.database.ledgerQueries.insertImportEvidence(
            ledgerId.value,
            "evidence-import-$suffix",
            sourceId,
            "source_observation",
            occurredAt,
        )
        harness.database.ledgerQueries.insertImportCandidate(
            ledgerId.value,
            candidateId,
            sourceId,
            candidateKind,
            "exact",
            "rule-import",
            1L,
        )
        harness.database.ledgerQueries.insertImportStatusHistory(
            ledgerId.value,
            candidateId,
            1L,
            "status-import-$suffix-pending",
            "pending_confirmation",
            requestId,
            "creation",
        )
        harness.database.ledgerQueries.insertImportStatusHistory(
            ledgerId.value,
            candidateId,
            2L,
            "status-import-$suffix",
            "confirmed",
            requestId,
            "creation",
        )
        harness.database.ledgerQueries.insertImportConfirmation(
            ledgerId.value,
            "confirmation-import-$suffix",
            requestId,
            candidateId,
            "status-import-$suffix",
            transactionId,
            "creation",
            occurredAt,
        )
        harness.database.ledgerQueries.insertImportReceipt(
            ledgerId.value,
            requestId,
            "accepted",
            sourceId,
            "evidence-import-$suffix",
            candidateId,
            "confirmation-import-$suffix",
            transactionId,
        )
        harness.database.ledgerQueries.insertImportDecisionSnapshot(
            ledger_id = ledgerId.value,
            request_id = requestId,
            decision = "confirm",
            candidate_id = candidateId,
            expected_content_hash = "content-hash-import-$suffix",
            category_id = categoryId.value,
            funding_account_id = fundingAccountId.value,
            from_account_id = null,
            to_account_id = null,
            credit_liability_account_id = null,
            asset_account_id = null,
            original_transaction_id = null,
            asset_leg_minor = null,
            credit_leg_minor = null,
            explicit_confirmed_at = occurredAt,
            route_sequence = 0L,
        )
        if (formatId != null) {
            harness.database.ledgerQueries.insertImportSession(
                ledger_id = ledgerId.value,
                input_ref = inputRef,
                format_id = formatId,
                expected_record_count = 1L,
                created_at = occurredAt,
            )
            harness.database.ledgerQueries.insertImportSessionItem(
                ledger_id = ledgerId.value,
                input_ref = inputRef,
                record_ordinal = 0L,
                intake_request_id = requestId,
                source_id = sourceId,
                intake_disposition = "intaken",
                selected = 1L,
                diagnostic_code = null,
                diagnostic_severity = null,
                diagnostic_scope = null,
                diagnostic_field_role = null,
            )
        }
    }

    /** One mixed-payment-shaped EXPENSE chain: category +, asset -, liability -. */
    private fun insertMixedExpenseChain(
        harness: P705Database,
        transactionId: String,
        liabilityAccountId: AccountId,
    ) {
        val postingSetId = "$transactionId-posting-set-1"
        val versionId = "$transactionId-version-1"
        harness.database.ledgerQueries.insertTransaction(transactionId, ledgerId.value, TransactionKind.EXPENSE.name)
        harness.database.ledgerQueries.insertPostingSet(postingSetId, ledgerId.value)
        harness.database.ledgerQueries.insertTransactionVersion(
            versionId,
            transactionId,
            ledgerId.value,
            1L,
            postingSetId,
            P705Fixture.marchStatistics.toString(),
            P705Fixture.marchStatistics.toString(),
            P705Fixture.marchStatistics.toString(),
            "mixed import",
        )
        listOf(
            P705Fixture.expenseAccount to 10_000L,
            P705Fixture.bankA to -4_000L,
            liabilityAccountId to -6_000L,
        ).forEachIndexed { index, (accountId, amount) ->
            harness.database.ledgerQueries.insertPosting(
                "$transactionId-posting-$index",
                postingSetId,
                ledgerId.value,
                index.toLong(),
                accountId.value,
                amount,
                P705Fixture.cny.code,
                P705Fixture.cny.precision.toLong(),
            )
        }
        harness.database.ledgerQueries.insertTransactionCurrentVersion(transactionId, ledgerId.value, versionId)
    }
}
