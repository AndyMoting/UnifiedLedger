package com.unifiedledger.data

import com.unifiedledger.application.CatalogAdmissionReader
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
import com.unifiedledger.domain.Category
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
 * Refund restore shape coverage (D-372 batch 5): a voided `REFUND_RECEIPT` comes back only
 * when its reverse evidence — one effective original, that original's still-active inherited
 * category, the same-currency structural cap and enough remaining capacity — is provable inside the
 * write transaction, and the recycle-bin read face reports the very same code because both go
 * through one loader and one shared restore judgment.
 *
 * The vectors drive the real read port, the real void/restore port and the real current-state
 * adapter over one file-backed fixture. A refund cannot be voided through the correction matrix
 * (VOID keeps its three-row matrix), so its void side is always a raw fact, while the original is
 * voided through the real port wherever the vector needs a normal void. The refund's positive leg is
 * a credit liability (`liability-p705-<suffix>`) and its negative leg is the inherited expense
 * posting account, exactly the shape `insertProductLinkedRefund` writes.
 */
class P705RefundRestorePathTest {
    private val ledgerId = P705Fixture.ledgerId
    private val fixtureCatalog = P705Fixture.catalog()
    private val refundALiability = AccountId("liability-p705-refund-a")
    private val refundBLiability = AccountId("liability-p705-refund-b")
    private val catalog: LedgerCatalog = catalogWith(fixtureCatalog.categories)

    private fun catalogWith(categories: List<Category>): LedgerCatalog =
        when (
            val result =
                LedgerCatalog.create(
                    accounts =
                        fixtureCatalog.accounts +
                            Account(
                                refundALiability,
                                ledgerId,
                                AccountKind.LIABILITY,
                                P705Fixture.cny,
                                ownedByUser = true,
                                realAccount = true,
                            ) +
                            Account(
                                refundBLiability,
                                ledgerId,
                                AccountKind.LIABILITY,
                                P705Fixture.cny,
                                ownedByUser = true,
                                realAccount = true,
                            ),
                    categories = categories,
                )
        ) {
            is DomainResult.Success -> result.value
            is DomainResult.Failure -> error("refund restore fixture catalog must be valid")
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
        catalog: LedgerCatalog = this.catalog,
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

    private fun recycleBinRow(
        harness: P705Database,
        catalog: LedgerCatalog = this.catalog,
    ): RecycleBinRow =
        assertIs<RecycleBinResult.Success>(QueryRecycleBin(harness.readAdapter, ledgerId, catalog).query())
            .rows
            .single()

    private fun recycleBinRowFor(
        harness: P705Database,
        transactionId: String,
        catalog: LedgerCatalog = this.catalog,
    ): RecycleBinRow =
        assertIs<RecycleBinResult.Success>(QueryRecycleBin(harness.readAdapter, ledgerId, catalog).query())
            .rows
            .single { it.voided.transactionId == TransactionId(transactionId) }

    private fun factKinds(
        harness: P705Database,
        transactionId: String,
    ): List<String> =
        harness.ledgerQueryTexts(
            "SELECT fact_kind FROM transaction_void_fact WHERE transaction_id = '$transactionId' ORDER BY sequence",
        )

    private fun factSequences(
        harness: P705Database,
        transactionId: String,
    ): List<Long> =
        harness.ledgerQueryLongs(
            "SELECT sequence FROM transaction_void_fact WHERE transaction_id = '$transactionId' ORDER BY sequence",
        )

    @Test
    fun aVoidedRefundRestoresAgainstItsEffectiveOriginal() {
        P705Database.create("p705-refund-restore-").use { harness ->
            val originalId = "tx-refund-original"
            val refundId = "tx-refund-a"
            harness.insertOrdinaryExpense(originalId, amountMinor = 10_000L)
            harness.insertProductLinkedRefund(originalId, refundId, amountMinor = 3_000L)
            harness.seedRefundRestoreCatalog()
            val postingsBefore = harness.currentPostings(refundId)
            harness.insertRawVoidFact(transactionId = refundId, sequence = 1L, factKind = "void")
            val ids = P705Ids("p705-refund-restore")

            val binned = recycleBinRow(harness)
            assertEquals(TransactionId(refundId), binned.voided.transactionId)
            assertEquals(TransactionKind.REFUND_RECEIPT, binned.voided.kind)
            assertEquals(null, binned.restoreRejectionCode)
            assertEquals(1, harness.readAdapter.loadLedgerEntryRows(ledgerId).size)

            val restored = assertIs<VoidTransactionResult.Created>(restore(harness, ids, refundId))
            assertEquals(TransactionVoidFactKind.RESTORE, restored.receipt.factKind)
            assertEquals(listOf(1L, 2L), factSequences(harness, refundId))
            assertEquals(listOf("void", "restore"), factKinds(harness, refundId))
            assertEquals(1L, harness.versionCount(refundId))
            assertEquals(postingsBefore, harness.currentPostings(refundId))
            assertEquals(true, harness.readAdapter.hasEffectiveRefundLink(ledgerId, TransactionId(originalId)))
            assertEquals(2, harness.readAdapter.loadLedgerEntryRows(ledgerId).size)
        }
    }

    @Test
    fun aVoidedOriginalRejectsTheRefundRestore() {
        P705Database.create("p705-refund-restore-original-voided-").use { harness ->
            val originalId = "tx-refund-original"
            val refundId = "tx-refund-a"
            harness.insertOrdinaryExpense(originalId, amountMinor = 10_000L)
            harness.insertProductLinkedRefund(originalId, refundId, amountMinor = 3_000L)
            harness.seedRefundRestoreCatalog()
            harness.insertRawVoidFact(transactionId = refundId, sequence = 1L, factKind = "void")
            val ids = P705Ids("p705-refund-restore-original-voided")
            // The refund is already voided, so the original carries no effective refund link and the
            // real port voids it; that is the state the refund restore must refuse.
            assertIs<VoidTransactionResult.Created>(void(harness, ids, originalId))

            val factsBefore = harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact")
            val requestsBefore = harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_request")
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE),
                restore(harness, ids, refundId),
            )
            assertEquals(
                P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE,
                recycleBinRowFor(harness, refundId).restoreRejectionCode,
            )
            assertEquals(factsBefore, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
            assertEquals(requestsBefore, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_request"))
            assertEquals(listOf("void"), factKinds(harness, refundId))
        }
    }

    @Test
    fun aRefundThatNoLongerFitsTheRemainingCapacityIsRejected() {
        P705Database.create("p705-refund-restore-capacity-").use { harness ->
            val originalId = "tx-refund-original"
            val refundA = "tx-refund-a"
            val refundB = "tx-refund-b"
            harness.insertOrdinaryExpense(originalId, amountMinor = 10_000L)
            harness.insertProductLinkedRefund(originalId, refundA, amountMinor = 3_000L)
            harness.insertProductLinkedRefund(originalId, refundB, amountMinor = 8_000L)
            harness.seedRefundRestoreCatalog()
            harness.insertRawVoidFact(transactionId = refundA, sequence = 1L, factKind = "void")
            val ids = P705Ids("p705-refund-restore-capacity")
            // The voided refund A releases its capacity, but B still holds 8_000 of the 10_000 cap:
            // 2_000 remains, which cannot carry A's 3_000.
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE),
                restore(harness, ids, refundA),
            )
            assertEquals(
                P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE,
                recycleBinRow(harness).restoreRejectionCode,
            )
            assertEquals(listOf("void"), factKinds(harness, refundA))
        }
    }

    @Test
    fun aDeactivatedInheritedCategoryInTheCurrentCatalogRejectsTheRefundRestore() {
        P705Database.create("p705-refund-restore-category-").use { harness ->
            val originalId = "tx-refund-original"
            val refundId = "tx-refund-a"
            harness.insertOrdinaryExpense(originalId, amountMinor = 10_000L)
            harness.insertProductLinkedRefund(originalId, refundId, amountMinor = 3_000L)
            // The DB-side category stays active, so the loader admits the evidence: only the
            // in-memory catalog's deactivation may reject this vector.
            harness.seedRefundRestoreCatalog()
            harness.insertRawVoidFact(transactionId = refundId, sequence = 1L, factKind = "void")
            val inactiveCatalog =
                catalogWith(
                    fixtureCatalog.categories.map {
                        if (it.id == P705Fixture.food) it.copy(active = false) else it
                    },
                )
            val ids = P705Ids("p705-refund-restore-category")
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE),
                restore(harness, ids, refundId, inactiveCatalog),
            )
            assertEquals(
                P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE,
                recycleBinRowFor(harness, refundId, inactiveCatalog).restoreRejectionCode,
            )
            assertEquals(listOf("void"), factKinds(harness, refundId))
        }
    }

    @Test
    fun theLoaderRejectsADbDeactivatedInheritedCategoryOnItsOwn() {
        P705Database.create("p705-refund-restore-loader-category-").use { harness ->
            val originalId = "tx-refund-original"
            val refundId = "tx-refund-a"
            harness.insertOrdinaryExpense(originalId, amountMinor = 10_000L)
            harness.insertProductLinkedRefund(originalId, refundId, amountMinor = 3_000L)
            harness.seedRefundRestoreCatalog()
            harness.setRefundRestoreCategoryActive(false)
            harness.insertRawVoidFact(transactionId = refundId, sequence = 1L, factKind = "void")
            val ids = P705Ids("p705-refund-restore-loader-category")
            // The in-memory catalog is fully active here, so only the loader's own re-read of
            // `selectManualRefundableOriginal` can reject.
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE),
                restore(harness, ids, refundId),
            )
            assertEquals(
                P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE,
                recycleBinRowFor(harness, refundId).restoreRejectionCode,
            )
        }
    }

    @Test
    fun theRefundRestoreWaitsUntilItsOriginalComesBack() {
        P705Database.create("p705-refund-restore-order-").use { harness ->
            val originalId = "tx-refund-original"
            val refundId = "tx-refund-a"
            harness.insertOrdinaryExpense(originalId, amountMinor = 10_000L)
            harness.insertProductLinkedRefund(originalId, refundId, amountMinor = 3_000L)
            harness.seedRefundRestoreCatalog()
            harness.insertRawVoidFact(transactionId = refundId, sequence = 1L, factKind = "void")
            val ids = P705Ids("p705-refund-restore-order")
            assertIs<VoidTransactionResult.Created>(void(harness, ids, originalId))

            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE),
                restore(harness, ids, refundId),
            )
            assertEquals(listOf("void"), factKinds(harness, refundId))

            assertIs<VoidTransactionResult.Created>(restore(harness, ids, originalId))
            assertEquals(listOf("void", "restore"), factKinds(harness, originalId))

            assertIs<VoidTransactionResult.Created>(restore(harness, ids, refundId))
            // Each successful restore appends exactly one fact; the rejected attempt appended none.
            assertEquals(listOf("void", "restore"), factKinds(harness, refundId))
            assertEquals(2, harness.readAdapter.loadLedgerEntryRows(ledgerId).size)
        }
    }

    /**
     * One stored refund chain WITHOUT any ownership relation: the transaction, its version, the two-leg
     * mirror and the current-version pointer, so the recycle bin can project the row while the reverse
     * relation probe finds nothing.
     */
    private fun insertLooseRefundChain(
        harness: P705Database,
        transactionId: String,
    ) {
        val postingSetId = "$transactionId-posting-set-1"
        val versionId = "$transactionId-version-1"
        harness.database.ledgerQueries.insertTransaction(
            transactionId,
            ledgerId.value,
            TransactionKind.REFUND_RECEIPT.name,
        )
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
            "loose refund",
        )
        listOf(refundALiability to 3_000L, P705Fixture.expenseAccount to -3_000L).forEachIndexed { index, (accountId, amountMinor) ->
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

    @Test
    fun aRefundWithNoOriginalRelationIsRejectedWithZeroWrites() {
        P705Database.create("p705-refund-restore-loose-").use { harness ->
            val refundId = "tx-loose-refund"
            insertLooseRefundChain(harness, refundId)
            harness.insertRawVoidFact(transactionId = refundId, sequence = 1L, factKind = "void")
            val ids = P705Ids("p705-refund-restore-loose")
            val factsBefore = harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact")
            val requestsBefore = harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_request")
            assertEquals(
                VoidTransactionResult.Rejected(P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE),
                restore(harness, ids, refundId),
            )
            assertEquals(
                P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE,
                recycleBinRow(harness).restoreRejectionCode,
            )
            assertEquals(factsBefore, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
            assertEquals(requestsBefore, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_request"))
        }
    }
}
