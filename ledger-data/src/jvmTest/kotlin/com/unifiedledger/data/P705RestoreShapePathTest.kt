package com.unifiedledger.data

import com.unifiedledger.application.CatalogAdmissionReader
import com.unifiedledger.application.CreationEntry
import com.unifiedledger.application.ExecuteRestoreTransaction
import com.unifiedledger.application.ExecuteVoidTransaction
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.QueryRecycleBin
import com.unifiedledger.application.RecycleBinResult
import com.unifiedledger.application.RecycleBinRow
import com.unifiedledger.application.VoidTransactionRequest
import com.unifiedledger.application.VoidTransactionResult
import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.P705FailureCode
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.domain.VoidReasonCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant

/**
 * Recycle-bin restore shape coverage (D-372 batch 5): the import shapes the restore matrix
 * newly admits - mixed and pure-credit `EXPENSE`, `CREDIT_REPAYMENT`, and the import-created
 * `EXPENSE` - restore through the one shared restore judgment, and the recycle-bin read face and
 * the commit port agree on it. (`INCOME` keeps the first slice's asset-only shape and is pinned
 * by the unit vectors of `OrdinaryVersionRevalidationTest`.) The vectors drive the real read port,
 * the real void/restore port and the real current-state adapter over one file-backed fixture, so
 * a read face that admits while the commit rejects (or the reverse) turns a vector red.
 *
 * The `CREDIT_REPAYMENT` and import-created vectors seed their void side as a raw fact: the frozen
 * correction matrix does not open the single-transaction VOID for those rows (an import-created row
 * is voided by the batch-undo store, `SqlDelightImportSessionUndoStore`), so the raw fact is the only
 * way to reach the restore face this vector targets. Each vector asserts the same-row VOID judgment
 * separately where the walk rule matters. The refund-link vector pins that the void-only
 * `P705_REFUND_LINKED_VOID_NOT_SUPPORTED` code never folds into the restore judgment again.
 */
class P705RestoreShapePathTest {
    private val ledgerId = P705Fixture.ledgerId
    private val fixtureCatalog = P705Fixture.catalog()
    private val creditAccount = AccountId("liability-p705-credit")
    private val catalog: LedgerCatalog =
        when (
            val result =
                LedgerCatalog.create(
                    accounts =
                        fixtureCatalog.accounts +
                            Account(
                                creditAccount,
                                ledgerId,
                                AccountKind.LIABILITY,
                                P705Fixture.cny,
                                ownedByUser = true,
                                realAccount = true,
                                name = "信用",
                            ),
                    categories = fixtureCatalog.categories,
                )
        ) {
            is DomainResult.Success -> result.value
            is DomainResult.Failure -> error("restore-shape fixture catalog must be valid")
        }

    private fun void(
        harness: P705Database,
        ids: P705Ids,
        transactionId: String,
    ): VoidTransactionResult =
        ExecuteVoidTransaction(harness.voidPort, ids.voidSource, fixedClock(P705Fixture.voidedAt))
            .execute(
                VoidTransactionRequest(
                    ledgerId = ledgerId,
                    requestId = ids.requestId(),
                    transactionId = TransactionId(transactionId),
                    reason = VoidReason(VoidReasonCode.MIS_ENTERED, "wrong shape"),
                    confirmation = ExplicitManualSave,
                ),
            )

    private fun restore(
        harness: P705Database,
        ids: P705Ids,
        transactionId: String,
    ): VoidTransactionResult =
        ExecuteRestoreTransaction(
            harness.voidPort,
            ids.voidSource,
            fixedClock(Instant.parse("2026-05-01T01:00:00Z")),
            CatalogAdmissionReader { catalog },
        ).execute(
            VoidTransactionRequest(
                ledgerId = ledgerId,
                requestId = ids.requestId(),
                transactionId = TransactionId(transactionId),
                reason = VoidReason(VoidReasonCode.VOIDED_IN_ERROR, "restore"),
                confirmation = ExplicitManualSave,
            ),
        )

    private fun recycleBinRow(harness: P705Database): RecycleBinRow =
        assertIs<RecycleBinResult.Success>(QueryRecycleBin(harness.readAdapter, ledgerId, catalog).query())
            .rows
            .single()

    /**
     * One stored chain of the given kind: transaction, version 1, posting set, the legs in order and
     * the current-version pointer. The leg amounts are the signed amounts the import spine writes
     * (positive `EXPENSE`/`INCOME` posting accounts, negative asset legs, negative credit legs for a
     * borrowed expense and positive ones for a repayment); the restore judgment reads the reference
     * shape, not the sign.
     */
    private fun insertChain(
        harness: P705Database,
        transactionId: String,
        kind: TransactionKind,
        legs: List<Pair<AccountId, Long>>,
    ) {
        val postingSetId = "$transactionId-posting-set-1"
        val versionId = "$transactionId-version-1"
        harness.database.ledgerQueries.insertTransaction(transactionId, ledgerId.value, kind.name)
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
            "restore shape",
        )
        legs.forEachIndexed { index, (accountId, amountMinor) ->
            harness.database.ledgerQueries.insertPosting(
                "$transactionId-posting-$index",
                postingSetId,
                ledgerId.value,
                index.toLong(),
                accountId.value,
                amountMinor,
                P705Fixture.cny.code,
                P705Fixture.cny.precision.toLong(),
            )
        }
        harness.database.ledgerQueries.insertTransactionCurrentVersion(transactionId, ledgerId.value, versionId)
    }

    /**
     * The shared restore outcome of one row: exactly one appended `RESTORE` fact at sequence 2, and
     * the version, postings and kind byte-identical to the pre-void state. A restore that rewrote a
     * posting, appended a version or changed the kind turns one of these assertions red; a rejected
     * restore that left the fact count at one flips the sequence/fact-kind lists.
     */
    private fun assertRestoreOnlyAppendsOneFact(
        harness: P705Database,
        transactionId: String,
        kind: TransactionKind,
        postingsBefore: List<Pair<String, Long>>,
        versionBefore: String,
    ) {
        assertEquals(
            listOf(1L, 2L),
            harness.ledgerQueryLongs(
                "SELECT sequence FROM transaction_void_fact WHERE transaction_id = '$transactionId' ORDER BY sequence",
            ),
        )
        assertEquals(
            listOf("void", "restore"),
            harness.ledgerQueryTexts(
                "SELECT fact_kind FROM transaction_void_fact WHERE transaction_id = '$transactionId' ORDER BY sequence",
            ),
        )
        assertEquals(postingsBefore, harness.currentPostings(transactionId))
        assertEquals(1L, harness.versionCount(transactionId))
        assertEquals(versionBefore, harness.currentVersionId(transactionId))
        assertEquals(
            kind.name,
            harness.ledgerQueryText(
                "SELECT COALESCE(canonical_kind, kind) FROM ledger_transaction WHERE transaction_id = '$transactionId'",
            ),
        )
        assertEquals(
            1L,
            harness.ledgerQueryCount(
                "SELECT count(*) FROM transaction_effective_state " +
                    "WHERE ledger_id = '${ledgerId.value}' AND transaction_id = '$transactionId' AND is_effective = 1",
            ),
        )
    }

    @Test
    fun aVoidedMixedExpenseRestoresThroughTheSharedJudgment() {
        P705Database.create("p705-restore-mixed-").use { harness ->
            val transactionId = "tx-restore-mixed-expense"
            // The mixed import shape: category leg, the paying asset leg and the borrowed credit leg.
            insertChain(
                harness,
                transactionId,
                TransactionKind.EXPENSE,
                listOf(
                    P705Fixture.expenseAccount to 10_000L,
                    P705Fixture.bankA to -6_000L,
                    creditAccount to -4_000L,
                ),
            )
            val postingsBefore = harness.currentPostings(transactionId)
            val versionBefore = harness.currentVersionId(transactionId)
            val ids = P705Ids("p705-restore-mixed")
            assertIs<VoidTransactionResult.Created>(void(harness, ids, transactionId))

            val binned = recycleBinRow(harness)
            assertEquals(TransactionKind.EXPENSE, binned.voided.kind)
            assertEquals(3, binned.voided.postings.size)
            assertEquals(null, binned.restoreRejectionCode)

            val restored = assertIs<VoidTransactionResult.Created>(restore(harness, ids, transactionId))
            assertEquals(TransactionVoidFactKind.RESTORE, restored.receipt.factKind)
            assertRestoreOnlyAppendsOneFact(harness, transactionId, TransactionKind.EXPENSE, postingsBefore, versionBefore)
            assertEquals(1, harness.readAdapter.loadLedgerEntryRows(ledgerId).size)
        }
    }

    @Test
    fun aVoidedPureCreditExpenseRestoresThroughTheSharedJudgment() {
        P705Database.create("p705-restore-credit-expense-").use { harness ->
            val transactionId = "tx-restore-credit-expense"
            // The pure-credit import shape: category leg and the borrowed credit leg only.
            insertChain(
                harness,
                transactionId,
                TransactionKind.EXPENSE,
                listOf(P705Fixture.expenseAccount to 10_000L, creditAccount to -10_000L),
            )
            val postingsBefore = harness.currentPostings(transactionId)
            val versionBefore = harness.currentVersionId(transactionId)
            val ids = P705Ids("p705-restore-credit-expense")
            assertIs<VoidTransactionResult.Created>(void(harness, ids, transactionId))

            val binned = recycleBinRow(harness)
            assertEquals(TransactionKind.EXPENSE, binned.voided.kind)
            assertEquals(2, binned.voided.postings.size)
            assertEquals(null, binned.restoreRejectionCode)

            assertIs<VoidTransactionResult.Created>(restore(harness, ids, transactionId))
            assertRestoreOnlyAppendsOneFact(harness, transactionId, TransactionKind.EXPENSE, postingsBefore, versionBefore)
            assertEquals(1, harness.readAdapter.loadLedgerEntryRows(ledgerId).size)
        }
    }

    @Test
    fun aVoidedCreditRepaymentRestoresThroughTheSharedJudgment() {
        P705Database.create("p705-restore-credit-repayment-").use { harness ->
            val transactionId = "tx-restore-credit-repayment"
            // The repayment shape: the asset leg pays the credit account down; no category leg.
            insertChain(
                harness,
                transactionId,
                TransactionKind.CREDIT_REPAYMENT,
                listOf(P705Fixture.bankA to -10_000L, creditAccount to 10_000L),
            )
            val postingsBefore = harness.currentPostings(transactionId)
            val versionBefore = harness.currentVersionId(transactionId)
            val ids = P705Ids("p705-restore-credit-repayment")
            // The correction matrix stays three-valued: the single-transaction VOID of a repayment
            // is still a typed kind rejection with zero writes (D-372 batch 5 opens the restore face only).
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_KIND_NOT_SUPPORTED),
                void(harness, ids, transactionId),
            )
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))

            harness.insertRawVoidFact(transactionId = transactionId, sequence = 1L, factKind = "void")
            assertEquals(0, harness.readAdapter.loadLedgerEntryRows(ledgerId).size)

            val binned = recycleBinRow(harness)
            assertEquals(TransactionKind.CREDIT_REPAYMENT, binned.voided.kind)
            assertEquals(null, binned.restoreRejectionCode)

            assertIs<VoidTransactionResult.Created>(restore(harness, ids, transactionId))
            assertRestoreOnlyAppendsOneFact(
                harness,
                transactionId,
                TransactionKind.CREDIT_REPAYMENT,
                postingsBefore,
                versionBefore,
            )
            assertEquals(1, harness.readAdapter.loadLedgerEntryRows(ledgerId).size)
        }
    }

    @Test
    fun aVoidedOriginalWithAnEffectiveRefundLinkReadsAdmissibleAndRestores() {
        P705Database.create("p705-restore-refund-link-").use { harness ->
            val transactionId = "tx-restore-refund-original"
            harness.insertOrdinaryExpense(transactionId, amountMinor = 10_000L)
            val postingsBefore = harness.currentPostings(transactionId)
            val versionBefore = harness.currentVersionId(transactionId)
            val ids = P705Ids("p705-restore-refund-link")
            assertIs<VoidTransactionResult.Created>(void(harness, ids, transactionId))
            // The link appears after the void (the void itself is what the product blocks on an
            // effective refund, and that check is unchanged); only the restore face is asserted
            // here. The void-only code must not be folded into the restore judgment: if
            // QueryRecycleBin reintroduces the fold, the `null` below goes red.
            harness.insertProductLinkedRefund(
                originalTransactionId = transactionId,
                refundTransactionId = "tx-refund-read",
                amountMinor = 3_000L,
            )

            val binned = recycleBinRow(harness)
            assertEquals(TransactionId(transactionId), binned.voided.transactionId)
            assertEquals(true, binned.hasEffectiveRefundLink)
            assertEquals(null, binned.restoreRejectionCode)

            assertIs<VoidTransactionResult.Created>(restore(harness, ids, transactionId))
            assertRestoreOnlyAppendsOneFact(harness, transactionId, TransactionKind.EXPENSE, postingsBefore, versionBefore)
            assertEquals(2, harness.readAdapter.loadLedgerEntryRows(ledgerId).size)
        }
    }

    @Test
    fun anImportCreatedExpenseReadsAdmissibleAndRestoresWhileItsVoidStaysLineageRejected() {
        P705Database.create("p705-restore-imported-").use { harness ->
            val transactionId = "tx-restore-imported-expense"
            harness.insertOrdinaryExpense(transactionId, amountMinor = 7_500L)
            harness.insertImportCreationConfirmation(transactionId)
            val postingsBefore = harness.currentPostings(transactionId)
            val versionBefore = harness.currentVersionId(transactionId)
            val ids = P705Ids("p705-restore-imported")
            // The manual single-transaction VOID of an import-created row stays a lineage rejection
            // with zero writes; only the batch-undo store voids it, which the raw fact below stands
            // in for so the restore face is reachable.
            val freshId = "tx-restore-imported-fresh"
            harness.insertOrdinaryExpense(freshId, amountMinor = 7_500L)
            harness.insertImportCreationConfirmation(freshId, inputRef = "input-ref-p705-fresh")
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_CREATION_LINEAGE_NOT_SUPPORTED),
                void(harness, ids, freshId),
            )
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))

            // Both rows are effective here: the import-created row under test and the never-voided
            // probe above. The raw void fact must remove exactly the row under test from the
            // effective set, which is what the baseline minus one pins.
            val activeEntriesBeforeVoid = harness.readAdapter.loadLedgerEntryRows(ledgerId).size
            harness.insertRawVoidFact(transactionId = transactionId, sequence = 1L, factKind = "void")
            assertEquals(activeEntriesBeforeVoid - 1, harness.readAdapter.loadLedgerEntryRows(ledgerId).size)
            val binned = recycleBinRow(harness)
            assertEquals(CreationEntry.IMPORT_CREATED, binned.creationEntry)
            assertEquals(null, binned.restoreRejectionCode)

            assertIs<VoidTransactionResult.Created>(restore(harness, ids, transactionId))
            assertRestoreOnlyAppendsOneFact(harness, transactionId, TransactionKind.EXPENSE, postingsBefore, versionBefore)
            // The probe row never leaves the effective set; the restored row rejoins it, so the
            // current-entry count returns to the pre-void baseline.
            assertEquals(activeEntriesBeforeVoid, harness.readAdapter.loadLedgerEntryRows(ledgerId).size)
        }
    }
}
