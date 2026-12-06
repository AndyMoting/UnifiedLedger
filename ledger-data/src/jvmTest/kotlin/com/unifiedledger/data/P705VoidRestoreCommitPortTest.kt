package com.unifiedledger.data

import com.unifiedledger.application.CatalogAdmissionReader
import com.unifiedledger.application.CreationEntry
import com.unifiedledger.application.ExecuteRestoreTransaction
import com.unifiedledger.application.ExecuteVoidTransaction
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.QueryRecycleBin
import com.unifiedledger.application.RecycleBinResult
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionVoidRequestIdentity
import com.unifiedledger.application.VoidTransactionRequest
import com.unifiedledger.application.VoidTransactionResult
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.P705FailureCode
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.domain.VoidReasonCode
import java.sql.SQLException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * P7-05.C void/restore commit and recycle-bin evidence (spec sections 3.3/3.4/4.3/4.4;
 * acceptance vectors V-02, V-03, V-10, V-11, V-12, V-13, V-14, V-15, V-21 and V-22).
 */
class P705VoidRestoreCommitPortTest {
    private val ledgerId = P705Fixture.ledgerId
    private val catalog = P705Fixture.catalog()

    private fun void(
        harness: P705Database,
        ids: P705Ids,
        requestId: RequestId,
        transactionId: String = "tx-expense-100",
        reason: VoidReason? = VoidReason(VoidReasonCode.MIS_ENTERED, "wrong amount"),
    ): VoidTransactionResult =
        ExecuteVoidTransaction(harness.voidPort, ids.voidSource, fixedClock(P705Fixture.voidedAt))
            .execute(
                VoidTransactionRequest(
                    ledgerId = ledgerId,
                    requestId = requestId,
                    transactionId = TransactionId(transactionId),
                    reason = reason,
                    confirmation = ExplicitManualSave,
                ),
            )

    private fun restore(
        harness: P705Database,
        ids: P705Ids,
        requestId: RequestId,
        transactionId: String = "tx-expense-100",
        reason: VoidReason? = VoidReason(VoidReasonCode.VOIDED_IN_ERROR, "restore"),
        admissionReader: CatalogAdmissionReader = P705Fixture.admissionReader,
    ): VoidTransactionResult =
        ExecuteRestoreTransaction(
            harness.voidPort,
            ids.voidSource,
            fixedClock(Instant.parse("2026-05-01T01:00:00Z")),
            admissionReader,
        ).execute(
            VoidTransactionRequest(
                ledgerId = ledgerId,
                requestId = requestId,
                transactionId = TransactionId(transactionId),
                reason = reason,
                confirmation = ExplicitManualSave,
            ),
        )

    private fun recycleBin(harness: P705Database): List<com.unifiedledger.application.RecycleBinRow> = assertIs<RecycleBinResult.Success>(QueryRecycleBin(harness.readAdapter, ledgerId, catalog).query()).rows

    /** The import rows of the linked refund plus the refund transaction's version count (V-14). */
    private fun refundSideRows(harness: P705Database): List<Long> =
        listOf(
            "SELECT count(*) FROM import_candidate_decision_snapshot",
            "SELECT count(*) FROM import_confirmation",
            "SELECT count(*) FROM import_receipt",
            "SELECT count(*) FROM import_candidate_status_history",
            "SELECT count(*) FROM transaction_version WHERE transaction_id = 'tx-refund-30'",
        ).map(harness::ledgerQueryCount)

    @Test
    fun voidKeepsEveryHistoricalRowAndTheCreationLineageReadable() {
        P705Database.create("p705-void-history-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            harness.insertManualExpenseCreationReceipt("tx-expense-100")
            val ids = P705Ids("p705-void-history")
            assertIs<VoidTransactionResult.Created>(void(harness, ids, ids.requestId()))

            // V-02: the version, its posting set and its postings are all still there, byte for byte.
            assertEquals(1L, harness.versionCount("tx-expense-100"))
            assertEquals(
                1L,
                harness.ledgerQueryCount(
                    "SELECT count(*) FROM transaction_version WHERE version_id = 'tx-expense-100-version-1' " +
                        "AND posting_set_id = 'tx-expense-100-posting-set-1' AND note = 'lunch'",
                ),
            )
            assertEquals(2L, harness.ledgerQueryCount("SELECT count(*) FROM posting"))
            assertEquals(
                listOf(10_000L, -10_000L),
                harness.ledgerQueryLongs(
                    "SELECT amount_minor FROM posting WHERE posting_set_id = 'tx-expense-100-posting-set-1' ORDER BY posting_index",
                ),
            )
            assertEquals(
                1L,
                harness.ledgerQueryCount("SELECT count(*) FROM confirmed_expense_receipt WHERE transaction_id = 'tx-expense-100'"),
            )
            // The creation entry stays readable through the recycle-bin path (V-21 dependency material).
            val row = recycleBin(harness).single()
            assertEquals(CreationEntry.MANUAL_CREATED, row.creationEntry)
            assertEquals(listOf(P705Fixture.expenseAccount, P705Fixture.bankA), row.dependencies.map { it.accountId })
            assertEquals(listOf("", "银行A"), row.dependencies.map { it.accountName })
            assertEquals(listOf(true, true), row.dependencies.map { it.accountActive })
            assertEquals(listOf("餐饮-午餐", null), row.dependencies.map { it.categoryName })
            assertEquals(listOf(true, null), row.dependencies.map { it.categoryActive })
            assertEquals(false, row.hasEffectiveRefundLink)
        }
    }

    @Test
    fun restoreHappensExactlyOnceAndASecondRestoreIsATypedRejection() {
        P705Database.create("p705-restore-once-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            val ids = P705Ids("p705-restore-once")
            assertIs<VoidTransactionResult.Created>(void(harness, ids, ids.requestId()))
            val restoreRequestId = ids.requestId()
            val restored = assertIs<VoidTransactionResult.Created>(restore(harness, ids, restoreRequestId))

            assertEquals(2L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
            assertEquals(
                listOf("void", "restore"),
                harness.database.ledgerQueries
                    .transactionVoidFactsForTransaction(ledgerId.value, "tx-expense-100") { _, factKind, _, _, _, _, _ ->
                        factKind
                    }.executeAsList(),
            )
            // V-10: replaying the restore with the same request id returns the original
            // receipt and adds nothing (the claim is lost, the stored snapshot matches).
            assertEquals(
                VoidTransactionResult.NoChange(restored.receipt),
                restore(harness, ids, restoreRequestId),
            )
            assertEquals(2L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
            assertEquals(2L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_receipt"))
            // A second restore with a fresh request id is a typed rejection with zero writes.
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_TRANSACTION_NOT_VOIDED),
                restore(harness, ids, ids.requestId()),
            )
            // A further void exhausts the slice's single void/restore cycle (DP-8).
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_VOID_CYCLE_EXHAUSTED),
                void(harness, ids, ids.requestId()),
            )
            assertEquals(2L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
            // The merged void/restore family stores one request/receipt pair per fact.
            assertEquals(2L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_request"))
            assertEquals(2L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_receipt"))
            assertEquals(TransactionVoidFactKind.RESTORE, restored.receipt.factKind)
        }
    }

    @Test
    fun voidingAVoidedTransactionIsATypedRejectionAndRestoringAnEffectiveOneToo() {
        P705Database.create("p705-void-preconditions-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            val ids = P705Ids("p705-void-preconditions")
            // Restoring a never-voided transaction is rejected (no state change).
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_TRANSACTION_NOT_VOIDED),
                restore(harness, ids, ids.requestId()),
            )
            assertIs<VoidTransactionResult.Created>(void(harness, ids, ids.requestId()))
            // Voiding it again is rejected (DP-8: restore first).
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_TRANSACTION_VOIDED),
                void(harness, ids, ids.requestId()),
            )
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
            // A missing reason and an over-long note are the same typed rejection.
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_VOID_REASON_REQUIRED),
                void(harness, ids, ids.requestId(), transactionId = "tx-expense-100", reason = null),
            )
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_VOID_REASON_REQUIRED),
                void(
                    harness,
                    ids,
                    ids.requestId(),
                    reason = VoidReason(VoidReasonCode.OTHER, "x".repeat(com.unifiedledger.domain.VOID_REASON_NOTE_MAX_LENGTH + 1)),
                ),
            )
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_request"))
        }
    }

    @Test
    fun unsupportedKindsAndLineagesAreTypedRejectionsWithZeroWrites() {
        P705Database.create("p705-void-unsupported-").use { harness ->
            harness.insertTransactionOfKind("tx-transfer", com.unifiedledger.domain.TransactionKind.ACCOUNT_TRANSFER)
            // D-158 section 4: extend the V-13 matrix beyond ACCOUNT_TRANSFER to REFUND_RECEIPT,
            // CREDIT_REPAYMENT and a canonical-only kind (LEND persisted as kind=EXPENSE +
            // canonical_kind). VOID keeps the three-row correction matrix, so REFUND_RECEIPT and LEND
            // stay typed void rejections; CREDIT_REPAYMENT is restore-supported since D-372 batch 5, and
            // REFUND_RECEIPT joins that same restore matrix. The refund's reverse evidence is loaded
            // in the transaction AFTER the state gate, so an unvoided bare refund still answers the
            // not-voided rejection rather than an evidence rejection.
            harness.insertTransactionOfKind("tx-refund", com.unifiedledger.domain.TransactionKind.REFUND_RECEIPT)
            harness.insertTransactionOfKind("tx-credit", com.unifiedledger.domain.TransactionKind.CREDIT_REPAYMENT)
            harness.insertTransactionOfKind("tx-lend", com.unifiedledger.domain.TransactionKind.LEND)
            harness.insertOrdinaryExpense("tx-imported", amountMinor = 10_000L)
            harness.insertImportCreationConfirmation("tx-imported")
            val ids = P705Ids("p705-void-unsupported")
            // Transfer slice's new behavior (D-228 J1 candidate A): the shared kind gate admits
            // ACCOUNT_TRANSFER, so a manual transfer voids transaction-granularly through the
            // unchanged void port - one fact, the three legs leave the effective surface
            // together. The transfer-aware restore revalidation is delivered (D-228 slice 3);
            // its end-to-end evidence lives in P705TransferRestorePathTest, because this
            // bare-kind fixture carries no postings and a restore here would only pin the
            // malformed-shape backstop rather than the restore path.
            assertIs<VoidTransactionResult.Created>(void(harness, ids, ids.requestId(), transactionId = "tx-transfer"))
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_KIND_NOT_SUPPORTED),
                void(harness, ids, ids.requestId(), transactionId = "tx-refund"),
            )
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_KIND_NOT_SUPPORTED),
                void(harness, ids, ids.requestId(), transactionId = "tx-credit"),
            )
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_KIND_NOT_SUPPORTED),
                void(harness, ids, ids.requestId(), transactionId = "tx-lend"),
            )
            // Restore dispatches by its own, wider matrix (D-372 batch 5, widened by the refund restore). The kind gate still
            // precedes the void-state precondition, so an unsupported kind stays a kind rejection while
            // a supported kind whose target is effective reaches the not-voided rejection — including
            // REFUND_RECEIPT, whose evidence is loaded only after that gate.
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_TRANSACTION_NOT_VOIDED),
                restore(harness, ids, ids.requestId(), transactionId = "tx-refund"),
            )
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_KIND_NOT_SUPPORTED),
                restore(harness, ids, ids.requestId(), transactionId = "tx-lend"),
            )
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_TRANSACTION_NOT_VOIDED),
                restore(harness, ids, ids.requestId(), transactionId = "tx-credit"),
            )
            // The import creation-lineage gate now gates VOID only: a RESTORE of an import-created
            // row passes it and reaches the state precondition instead of the lineage rejection.
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_TRANSACTION_NOT_VOIDED),
                restore(harness, ids, ids.requestId(), transactionId = "tx-imported"),
            )
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_CREATION_LINEAGE_NOT_SUPPORTED),
                void(harness, ids, ids.requestId(), transactionId = "tx-imported"),
            )
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_TRANSACTION_NOT_FOUND),
                void(harness, ids, ids.requestId(), transactionId = "tx-missing"),
            )
            // Exactly the transfer's void fact/request/receipt triple was written; every typed
            // rejection above stayed zero-write.
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_request"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_receipt"))
            // The import candidate keeps its terminal status: the void never touched it.
            assertEquals(
                1L,
                harness.ledgerQueryCount(
                    "SELECT count(*) FROM import_candidate_status_history WHERE status = 'confirmed' AND candidate_id = 'candidate-p705-imported'",
                ),
            )
        }
    }

    @Test
    fun aProductLinkedRefundMakesTheVoidATypedRejectionAndChangesNothingElse() {
        P705Database.create("p705-refund-linked-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            // The product linkage (DP-13): the import credit flow's decision snapshot carries
            // `original_transaction_id`, and the same request's confirmation carries a canonical
            // REFUND_RECEIPT with the positive credit-liability arrival leg. No rgXX_ silo row and
            // no ordinary-expense mirror are involved.
            harness.insertProductLinkedRefund(
                originalTransactionId = "tx-expense-100",
                refundTransactionId = "tx-refund-30",
                amountMinor = 3_000L,
            )
            val refundSideBefore = refundSideRows(harness)
            assertEquals(
                1L,
                harness.ledgerQueryCount(
                    "SELECT count(*) FROM import_candidate_decision_snapshot WHERE original_transaction_id = 'tx-expense-100'",
                ),
            )
            assertEquals(
                1L,
                harness.ledgerQueryCount("SELECT count(*) FROM import_confirmation WHERE transaction_id = 'tx-refund-30'"),
            )
            val ids = P705Ids("p705-refund-linked")
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_REFUND_LINKED_VOID_NOT_SUPPORTED),
                void(harness, ids, ids.requestId()),
            )
            // The target stays effective and the refund side is value-identical.
            assertEquals(2, harness.readAdapter.loadLedgerEntryRows(ledgerId).size)
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_request"))
            assertEquals(refundSideBefore, refundSideRows(harness))
            assertEquals(
                "tx-expense-100",
                harness.ledgerQueryText("SELECT original_transaction_id FROM import_candidate_decision_snapshot LIMIT 1"),
            )
            // The recycle bin reports the dependency instead of hiding it: nothing is voided yet.
            assertEquals(0, recycleBin(harness).size)
        }
    }

    /**
     * DP-13 asks about an *effective* linked refund. This slice cannot void an import-created
     * refund through the product port, so the raw fact below stands in for the later slice that
     * would append it; the probe's effective-predicate filter is what the vector proves.
     */
    @Test
    fun onlyAnEffectiveLinkedRefundBlocksTheVoid() {
        P705Database.create("p705-refund-effective-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            harness.insertProductLinkedRefund(
                originalTransactionId = "tx-expense-100",
                refundTransactionId = "tx-refund-30",
                amountMinor = 3_000L,
            )
            val ids = P705Ids("p705-refund-effective")
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_REFUND_LINKED_VOID_NOT_SUPPORTED),
                void(harness, ids, ids.requestId()),
            )
            harness.insertRawVoidFact(transactionId = "tx-refund-30", sequence = 1L, factKind = "void")
            assertEquals(false, harness.readAdapter.hasEffectiveRefundLink(ledgerId, TransactionId("tx-expense-100")))
            // With the refund voided the precondition no longer holds, so the original voids.
            assertIs<VoidTransactionResult.Created>(void(harness, ids, ids.requestId()))
            assertEquals(2L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
        }
    }

    @Test
    fun restoreRevalidatesTheCurrentCatalogAndKeepsTheTransactionVoidedOnRejection() {
        P705Database.create("p705-restore-revalidate-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            val ids = P705Ids("p705-restore-revalidate")
            assertIs<VoidTransactionResult.Created>(void(harness, ids, ids.requestId()))

            // A deactivated funding account blocks the restore; the transaction stays voided.
            val deactivated =
                catalogWith(
                    accounts = catalog.accounts.map { if (it.id == P705Fixture.bankA) it.copy(active = false) else it },
                )
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE),
                restore(harness, ids, ids.requestId(), admissionReader = CatalogAdmissionReader { deactivated }),
            )
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
            assertEquals(0, harness.readAdapter.loadLedgerEntryRows(ledgerId).size)
            // A deactivated category blocks it too.
            val deactivatedCategory =
                catalogWith(
                    categories = catalog.categories.map { if (it.id == P705Fixture.food) it.copy(active = false) else it },
                )
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE),
                restore(harness, ids, ids.requestId(), admissionReader = CatalogAdmissionReader { deactivatedCategory }),
            )
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
            // A rename that keeps the references active is admissible (D-156 DP-9 clarification).
            val renamed =
                catalogWith(
                    accounts = catalog.accounts.map { if (it.id == P705Fixture.bankA) it.copy(name = "银行A（新名）") else it },
                    categories = catalog.categories.map { if (it.id == P705Fixture.food) it.copy(name = "餐饮-新名") else it },
                )
            assertIs<VoidTransactionResult.Created>(
                restore(harness, ids, ids.requestId(), admissionReader = CatalogAdmissionReader { renamed }),
            )
            assertEquals(1, harness.readAdapter.loadLedgerEntryRows(ledgerId).size)
            // The recycle-bin dependency material reports the admissibility before a restore.
            assertEquals(2L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
        }
    }

    @Test
    fun recycleBinShowsTheFrozenReasonAndStableVoidTimeOrdering() {
        P705Database.create("p705-recycle-order-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-a", amountMinor = 1_000L)
            harness.insertOrdinaryExpense("tx-expense-b", amountMinor = 2_000L)
            harness.insertOrdinaryExpense("tx-expense-c", amountMinor = 3_000L)
            val ids = P705Ids("p705-recycle-order")
            // Same instant for a and b: the frozen order breaks the tie by transaction_id ASC.
            assertIs<VoidTransactionResult.Created>(
                void(harness, ids, ids.requestId(), transactionId = "tx-expense-b", reason = VoidReason(VoidReasonCode.DUPLICATE_ENTRY, "duplicate")),
            )
            assertIs<VoidTransactionResult.Created>(
                void(harness, ids, ids.requestId(), transactionId = "tx-expense-a", reason = VoidReason(VoidReasonCode.MIS_ENTERED, null)),
            )
            val later =
                ExecuteVoidTransaction(
                    harness.voidPort,
                    ids.voidSource,
                    fixedClock(Instant.parse("2026-05-02T00:00:00Z")),
                ).execute(
                    VoidTransactionRequest(
                        ledgerId = ledgerId,
                        requestId = ids.requestId(),
                        transactionId = TransactionId("tx-expense-c"),
                        reason = VoidReason(VoidReasonCode.NO_LONGER_APPLICABLE, "no longer needed"),
                        confirmation = ExplicitManualSave,
                    ),
                )
            assertIs<VoidTransactionResult.Created>(later)

            val rows = recycleBin(harness)
            assertEquals(listOf("tx-expense-c", "tx-expense-a", "tx-expense-b"), rows.map { it.voided.transactionId.value })
            assertEquals(
                listOf(Instant.parse("2026-05-02T00:00:00Z"), P705Fixture.voidedAt, P705Fixture.voidedAt),
                rows.map { it.voided.voidedAt },
            )
            assertEquals(
                listOf(
                    VoidReason(VoidReasonCode.NO_LONGER_APPLICABLE, "no longer needed"),
                    VoidReason(VoidReasonCode.MIS_ENTERED, null),
                    VoidReason(VoidReasonCode.DUPLICATE_ENTRY, "duplicate"),
                ),
                rows.map { it.voided.voidReason },
            )
            assertEquals(3L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
        }
    }

    @Test
    fun equivalentVoidReplayReturnsTheOriginalReceiptAndChangedReplayConflicts() {
        P705Database.create("p705-void-replay-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            val ids = P705Ids("p705-void-replay")
            val requestId = ids.requestId()
            val created = assertIs<VoidTransactionResult.Created>(void(harness, ids, requestId))

            assertEquals(
                VoidTransactionResult.NoChange(created.receipt),
                void(harness, ids, requestId),
            )
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
            assertEquals(
                VoidTransactionResult.RequestIdentityConflict(
                    TransactionVoidRequestIdentity(ledgerId, requestId),
                ),
                void(harness, ids, requestId, reason = VoidReason(VoidReasonCode.OTHER, "changed")),
            )
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
        }
    }

    @Test
    fun databaseGuardsRejectSequenceGapsNonAlternatingFactsAndHistoryRewrites() {
        P705Database.create("p705-guards-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            val ids = P705Ids("p705-guards")
            assertIs<VoidTransactionResult.Created>(void(harness, ids, ids.requestId()))

            // V-15: a sequence gap / a second void / a restore-then-void sequence all abort.
            assertFailsWith<SQLException> {
                harness.insertRawVoidFact(transactionId = "tx-expense-100", sequence = 3L, factKind = "restore")
            }
            assertFailsWith<SQLException> {
                harness.insertRawVoidFact(transactionId = "tx-expense-100", sequence = 2L, factKind = "void")
            }
            assertFailsWith<SQLException> {
                harness.insertRawVoidFact(transactionId = "tx-expense-100", sequence = 2L, factKind = "restore", reuseExistingRequest = true)
            }
            // Append-only: update and delete of a fact row abort.
            assertFailsWith<SQLException> {
                harness.driverExecute("UPDATE transaction_void_fact SET reason_note = 'rewritten' WHERE transaction_id = 'tx-expense-100'")
            }
            assertFailsWith<SQLException> {
                harness.driverExecute("DELETE FROM transaction_void_fact WHERE transaction_id = 'tx-expense-100'")
            }
            // One request yields at most one fact.
            assertFailsWith<SQLException> {
                harness.driverExecute(
                    "INSERT INTO transaction_void_fact(ledger_id, transaction_id, sequence, fact_id, fact_kind, reason_code, reason_note, request_id, confirmation_id, created_at) " +
                        "SELECT ledger_id, transaction_id, 2, 'raw-fact-2', 'restore', reason_code, reason_note, request_id, 'raw-confirmation', created_at FROM transaction_void_fact WHERE transaction_id = 'tx-expense-100'",
                )
            }
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
            assertEquals("wrong amount", harness.ledgerQueryText("SELECT reason_note FROM transaction_void_fact LIMIT 1"))
        }
    }

    @Test
    fun frozenIndexesAndUniqueKeysExistWithTheSpecifiedShape() {
        P705Database.create("p705-indexes-").use { harness ->
            // V-15: the recycle-bin ordering index and the two fact-table unique keys exist.
            assertEquals(
                1L,
                harness.ledgerQueryCount(
                    "SELECT count(*) FROM sqlite_master WHERE type = 'index' AND name = 'transaction_void_fact_recycle_bin_idx'",
                ),
            )
            assertEquals(
                "CREATE INDEX transaction_void_fact_recycle_bin_idx ON transaction_void_fact(ledger_id, created_at DESC, transaction_id)",
                harness.ledgerQueryText("SELECT sql FROM sqlite_master WHERE name = 'transaction_void_fact_recycle_bin_idx'"),
            )
            assertEquals(
                1L,
                harness.ledgerQueryCount("SELECT count(*) FROM sqlite_master WHERE type = 'index' AND name = 'sqlite_autoindex_transaction_void_fact_1'"),
            )
            val indexes =
                harness.ledgerQueryText(
                    "SELECT group_concat(name) FROM sqlite_master WHERE type = 'index' AND tbl_name = 'transaction_void_fact'",
                )
            assertTrue(indexes.contains("sqlite_autoindex_transaction_void_fact_1"))
            assertTrue(indexes.contains("sqlite_autoindex_transaction_void_fact_2"))
            assertTrue(indexes.contains("transaction_void_fact_recycle_bin_idx"))
            // The PK prefix (ledger_id, transaction_id) serves the latest-fact lookup: with two
            // facts the latest one is still selected deterministically.
            harness.insertOrdinaryExpense("tx-two-facts", amountMinor = 1_000L)
            val ids = P705Ids("p705-indexes")
            assertIs<VoidTransactionResult.Created>(void(harness, ids, ids.requestId(), transactionId = "tx-two-facts"))
            assertIs<VoidTransactionResult.Created>(restore(harness, ids, ids.requestId(), transactionId = "tx-two-facts"))
            assertEquals(
                listOf(1L, 2L),
                harness.ledgerQueryLongs("SELECT sequence FROM transaction_void_fact WHERE transaction_id = 'tx-two-facts' ORDER BY sequence"),
            )
            assertEquals(
                1L,
                harness.ledgerQueryCount(
                    "SELECT count(*) FROM transaction_effective_state WHERE transaction_id = 'tx-two-facts' AND is_effective = 1",
                ),
            )
        }
    }

    @Test
    fun voidAndRestoreNeverWriteTheReconciliationEvidenceLendingOrImportOwners() {
        P705Database.create("p705-owners-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            val owners =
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
                ).associateWith { table -> harness.ledgerQueryCount("SELECT count(*) FROM $table") }
            assertEquals(0L, owners.values.sum())

            val ids = P705Ids("p705-owners")
            assertIs<VoidTransactionResult.Created>(void(harness, ids, ids.requestId()))
            assertIs<VoidTransactionResult.Created>(restore(harness, ids, ids.requestId()))
            assertEquals(
                owners,
                owners.keys.associateWith { table -> harness.ledgerQueryCount("SELECT count(*) FROM $table") },
            )
        }
    }

    /** V-21: the recycle bin must not require (or expose) any log channel for the reason. */
    @Test
    fun recycleBinRowsCarryTheReasonWithoutASecondRepresentation() {
        P705Database.create("p705-reason-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            val ids = P705Ids("p705-reason")
            val reason = VoidReason(VoidReasonCode.NO_LONGER_APPLICABLE, "the trip was cancelled")
            assertIs<VoidTransactionResult.Created>(void(harness, ids, ids.requestId(), reason = reason))
            val row = recycleBin(harness).single()
            assertEquals(reason, row.voided.voidReason)
            // V-22: storage form and domain form are value-identical, with no third representation.
            assertEquals(
                reason.code.storageValue,
                harness.ledgerQueryText("SELECT reason_code FROM transaction_void_fact LIMIT 1"),
            )
            assertEquals(
                reason.note,
                harness.ledgerQueryText("SELECT reason_note FROM transaction_void_fact LIMIT 1"),
            )
            assertEquals(
                "void",
                harness.ledgerQueryText("SELECT fact_kind FROM transaction_void_fact LIMIT 1"),
            )
            // The request row carries the same two values, so the identity snapshot round-trips.
            assertEquals(
                reason.code.storageValue,
                harness.ledgerQueryText("SELECT reason_code FROM transaction_void_request LIMIT 1"),
            )
            assertEquals(
                reason.note,
                harness.ledgerQueryText("SELECT reason_note FROM transaction_void_request LIMIT 1"),
            )
        }
    }

    /**
     * V-15's claim-uniqueness single winner, applied to the merged void/restore family: two
     * connections race to void the same transaction under different request ids. Exactly one
     * wins; the loser's claim is discarded by its typed rejection, so it leaves zero writes and
     * its identity stays retryable.
     */
    @Test
    fun concurrentVoidsOfTheSameTransactionHaveExactlyOneWinner() {
        P705Database.create("p705-void-concurrent-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-100", amountMinor = 10_000L)
            val first = P705Ids("p705-void-concurrent-a")
            val second = P705Ids("p705-void-concurrent-b")
            val ready = CountDownLatch(2)
            val start = CountDownLatch(1)
            val executor = Executors.newFixedThreadPool(2)
            try {
                val requestIds = listOf(first.requestId(), second.requestId())
                val idSources = listOf(first.voidSource, second.voidSource)
                val futures =
                    listOf(0, 1).map { index ->
                        executor.submit<VoidTransactionResult> {
                            ready.countDown()
                            check(start.await(5, TimeUnit.SECONDS))
                            P705Database.open(harness.filePath).use { connection ->
                                ExecuteVoidTransaction(
                                    connection.voidPort,
                                    idSources[index],
                                    fixedClock(P705Fixture.voidedAt),
                                ).execute(
                                    VoidTransactionRequest(
                                        ledgerId = ledgerId,
                                        requestId = requestIds[index],
                                        transactionId = TransactionId("tx-expense-100"),
                                        reason = VoidReason(VoidReasonCode.MIS_ENTERED, "concurrent $index"),
                                        confirmation = ExplicitManualSave,
                                    ),
                                )
                            }
                        }
                    }
                assertTrue(ready.await(5, TimeUnit.SECONDS))
                start.countDown()
                val results = futures.map { it.get(20, TimeUnit.SECONDS) }
                assertEquals(1, results.count { it is VoidTransactionResult.Created })
                // The loser reads the winner's committed fact, so the append precondition
                // rejects it and the claim is discarded: one fact, one receipt, one request.
                assertEquals(
                    listOf(VoidTransactionResult.Rejected(P705FailureCode.P705_TRANSACTION_VOIDED)),
                    results.filterIsInstance<VoidTransactionResult.Rejected>(),
                )
                assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
                assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_receipt"))
                assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_request"))
                assertEquals(0, harness.readAdapter.loadLedgerEntryRows(ledgerId).size)
                assertEquals(1, recycleBin(harness).size)
            } finally {
                executor.shutdownNow()
            }
        }
    }

    /**
     * T-14 (transfer spec section 10 `:282`; D-228 J2): an import-created two-leg
     * `ACCOUNT_TRANSFER` keeps its creation lineage OPEN, so VOID is rejected by the lineage gate
     * (the void port has no row-shape gate between the kind gate and this one) with zero writes.
     * Without that gate the transaction-granular void would append one fact/request/receipt row
     * each; the version count is a standing guard because the void port never writes a
     * `transaction_version`.
     */
    @Test
    fun anImportCreatedTransferVoidIsALineageRejectionWithZeroWrites() {
        P705Database.create("p705-void-import-lineage-").use { harness ->
            harness.insertImportCreatedTransfer("tx-import-transfer")
            val ids = P705Ids("p705-void-import-lineage")
            val factCountBefore = harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact")
            val requestCountBefore = harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_request")
            val receiptCountBefore = harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_receipt")
            val versionCountBefore = harness.versionCount("tx-import-transfer")
            // Non-degenerate baseline: the voidable transaction is a two-leg ACCOUNT_TRANSFER whose
            // creation lineage and postings really exist.
            assertEquals(
                "ACCOUNT_TRANSFER",
                harness.ledgerQueryText("SELECT kind FROM ledger_transaction WHERE transaction_id = 'tx-import-transfer'"),
            )
            assertEquals(
                1L,
                harness.ledgerQueryCount(
                    "SELECT count(*) FROM import_confirmation " +
                        "WHERE transaction_id = 'tx-import-transfer' AND operation_class = 'creation'",
                ),
            )
            assertEquals(
                2L,
                harness.ledgerQueryCount("SELECT count(*) FROM posting WHERE posting_set_id = 'tx-import-transfer-posting-set-1'"),
            )
            assertEquals(1L, versionCountBefore)
            assertEquals(0L, factCountBefore)
            assertEquals(0L, requestCountBefore)
            assertEquals(0L, receiptCountBefore)

            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_CREATION_LINEAGE_NOT_SUPPORTED),
                void(harness, ids, ids.requestId(), transactionId = "tx-import-transfer"),
            )

            assertEquals(factCountBefore, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
            assertEquals(requestCountBefore, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_request"))
            assertEquals(receiptCountBefore, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_receipt"))
            assertEquals(versionCountBefore, harness.versionCount("tx-import-transfer"))
        }
    }

    /**
     * T-07 (transfer spec section 10 `:275`, sections 7.4/1.3; D-228 J1): voiding a three-leg
     * manual `ACCOUNT_TRANSFER` removes it from the effective surfaces without rewriting a
     * single historical row. The existing EXPENSE vector above reads back only
     * `confirmed_expense_receipt`, so it cannot stand in for the transfer seed; this vector
     * seeds the manual-transfer request/receipt pair and snapshots five tables as whole rows.
     *
     * The whole-row snapshots are the load-bearing assertion: any in-place column rewrite, row
     * deletion or row replacement across `transaction_version`, `posting_set`, `posting`,
     * `manual_transfer_request` or `confirmed_transfer_receipt` turns them red, which a count-only
     * check would miss (the same number of rows can be rewritten in place).
     *
     * The version and posting counts (`1`/`1`/`3`) and `versionCount == 1` are explicit GATE
     * assertions, not per-row targets: the void port never appends a version or a posting, so no
     * single-column ablation is expected to flip them; they exist to prove the baseline is
     * non-degenerate (the transfer really has its version, posting set and three legs).
     */
    @Test
    fun voidingAManualTransferKeepsEveryHistoricalAndRequestRowValueIdentical() {
        P705Database.create("p705-void-transfer-history-").use { harness ->
            val transactionId = "tx-transfer-void-history"
            val requestId = "request-transfer-void-history"
            val versionId = "$transactionId-version-1"
            harness.insertManualTransfer(transactionId)
            harness.insertManualTransferRequestAndReceipt(transactionId, requestId)

            val versionColumns =
                "version_id, transaction_id, ledger_id, version_number, posting_set_id, occurred_at, " +
                    "statistics_at, effective_at, note, confirmation_id, statistics_at_epoch_nanos"
            val postingSetColumns = "posting_set_id, ledger_id"
            val postingColumns =
                "posting_id, posting_set_id, ledger_id, posting_index, account_id, amount_minor, " +
                    "currency_code, currency_precision"
            val requestColumns =
                "ledger_id, request_id, source_account_id, destination_account_id, destination_credit_minor, " +
                    "currency_code, currency_precision, fee_minor, fee_category_id, occurred_at, note, " +
                    "confirmation_marker, annotation_tag_ids, annotation_merchant_id"
            val receiptColumns = "ledger_id, request_id, confirmation_id, transaction_id"

            fun versions(): List<List<String?>> = harness.ledgerQueryRows("SELECT $versionColumns FROM transaction_version ORDER BY version_id", 11)

            fun postingSets(): List<List<String?>> = harness.ledgerQueryRows("SELECT $postingSetColumns FROM posting_set ORDER BY posting_set_id", 2)

            fun postings(): List<List<String?>> = harness.ledgerQueryRows("SELECT $postingColumns FROM posting ORDER BY posting_id", 8)

            fun requests(): List<List<String?>> = harness.ledgerQueryRows("SELECT $requestColumns FROM manual_transfer_request ORDER BY request_id", 14)

            fun receipts(): List<List<String?>> = harness.ledgerQueryRows("SELECT $receiptColumns FROM confirmed_transfer_receipt ORDER BY request_id", 4)

            // Non-degenerate baseline: one version on one posting set with three legs, plus the
            // product request/receipt pair the manual transfer path wrote for the same chain.
            assertEquals(1, versions().size, "baseline: the transfer owns exactly one transaction_version")
            assertEquals(1, postingSets().size, "baseline: the transfer owns exactly one posting_set")
            assertEquals(3, postings().size, "baseline: the three-leg transfer has exactly three postings")
            assertEquals(1, requests().size, "baseline: exactly one manual_transfer_request")
            assertEquals(1, receipts().size, "baseline: exactly one confirmed_transfer_receipt")
            assertEquals(1L, harness.versionCount(transactionId))
            assertEquals(versionId, harness.currentVersionId(transactionId))
            // The request row is self-consistent with the seeded chain: source/destination align
            // legs 0/1, the credit aligns leg 1, the fee aligns leg 2 and the fee category owns
            // leg 2's EXPENSE posting account.
            assertEquals(
                listOf(
                    P705Fixture.ledgerId.value,
                    requestId,
                    P705Fixture.bankA.value,
                    P705Fixture.bankB.value,
                    "10000",
                    P705Fixture.cny.code,
                    P705Fixture.cny.precision.toString(),
                    "200",
                    P705Fixture.food.value,
                    P705Fixture.marchStatistics.toString(),
                    "rent",
                    "explicit_manual_save",
                    null,
                    null,
                ),
                requests().single(),
            )
            val recordBefore = requireNotNull(harness.readAdapter.findManualTransferByRequest(ledgerId, RequestId(requestId)))

            val versionBefore = versions()
            val postingSetBefore = postingSets()
            val postingBefore = postings()
            val requestBefore = requests()
            val receiptBefore = receipts()

            val ids = P705Ids("p705-void-transfer-history")
            assertIs<VoidTransactionResult.Created>(void(harness, ids, ids.requestId(), transactionId = transactionId))

            // T-07: every column of every historical/source row is value-identical after the void.
            assertEquals(versionBefore, versions())
            assertEquals(postingSetBefore, postingSets())
            assertEquals(postingBefore, postings())
            assertEquals(requestBefore, requests())
            assertEquals(receiptBefore, receipts())
            assertEquals(1L, harness.versionCount(transactionId))
            assertEquals(versionId, harness.currentVersionId(transactionId))
            assertEquals(
                recordBefore,
                requireNotNull(harness.readAdapter.findManualTransferByRequest(ledgerId, RequestId(requestId))),
            )
            // Exactly one void fact was appended, and only the derived effective state moved.
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
            assertEquals(
                0L,
                harness.ledgerQueryCount(
                    "SELECT is_effective FROM transaction_effective_state " +
                        "WHERE ledger_id = '${ledgerId.value}' AND transaction_id = '$transactionId'",
                ),
            )
        }
    }

    private fun catalogWith(
        accounts: List<com.unifiedledger.domain.Account> = catalog.accounts,
        categories: List<com.unifiedledger.domain.Category> = catalog.categories,
    ): LedgerCatalog = assertIs<DomainResult.Success<LedgerCatalog>>(LedgerCatalog.create(accounts, categories)).value
}
