package com.unifiedledger.data

import com.unifiedledger.application.ImportSessionUndoRefundDependency
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TransactionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * D-372 batch 5 (task-7): the refund-dependency adapter that makes the whole-batch undo reachable
 * on a real ledger.
 *
 * These tests pin the four properties the store relies on, without a database: the ledger-wide
 * relation is read exactly ONCE per attempt regardless of member count; every requested original
 * gets an entry (so a missing key can never be read as "no refund"); an effective refund is
 * projected whether it sits inside the undo batch or outside it — membership filtering is the
 * store's single decision point, pinned in `D372ImportSessionUndoTest`
 * (`pendingReconciliationAndAnInBatchRefundDoNotBlock`, `refundSeamUnavailableFailsClosed`);
 * and both typed failures answer [ImportSessionUndoRefundDependency.Unavailable].
 */
class D372ImportSessionUndoRefundDependencyTest {
    private val ledgerId = LedgerId("ledger-import-undo-refunds")
    private val cny = CurrencyUnit("CNY", 2)

    private fun link(
        original: String,
        refund: String,
    ): EffectiveRefundLink =
        EffectiveRefundLink(
            originalTransactionId = TransactionId(original),
            refundTransactionId = TransactionId(refund),
            source = EffectiveRefundSource.MANUAL_RECEIPT,
            destinationPostingId = PostingId("posting-$refund"),
            destinationAccountId = AccountId("account-asset-refund"),
            amount = Money.ofMinor(100L, cny),
        )

    @Test
    fun theLedgerRelationIsReadOnceForTheWholeMemberSet() {
        var reads = 0
        val reader =
            sessionUndoRefundDependencyReader { _ ->
                reads += 1
                EffectiveRefundLedgerLinksResult.Loaded(
                    linksByOriginal =
                        mapOf(
                            TransactionId("transaction-a") to listOf(link("transaction-a", "refund-b")),
                        ),
                    malformedOriginals = emptySet(),
                )
            }

        val dependency =
            reader.effectiveRefundTransactionIds(
                ledgerId,
                setOf("transaction-a", "transaction-b", "transaction-c"),
            )

        assertEquals(1, reads, "one undo attempt reads the ledger-wide relation exactly once")
        val known = assertIs<ImportSessionUndoRefundDependency.Known>(dependency)
        assertEquals(
            setOf("transaction-a", "transaction-b", "transaction-c"),
            known.refundTransactionIdsByOriginal.keys,
            "every requested original keeps an entry so the store never reads a missing key",
        )
    }

    @Test
    fun aRefundInsideTheBatchAndOneOutsideItAreBothProjected() {
        val reader =
            sessionUndoRefundDependencyReader { _ ->
                EffectiveRefundLedgerLinksResult.Loaded(
                    linksByOriginal =
                        mapOf(
                            TransactionId("transaction-a") to listOf(link("transaction-a", "transaction-b")),
                            TransactionId("transaction-c") to listOf(link("transaction-c", "transaction-outside")),
                        ),
                    malformedOriginals = emptySet(),
                )
            }

        val dependency =
            reader.effectiveRefundTransactionIds(
                ledgerId,
                setOf("transaction-a", "transaction-b", "transaction-c"),
            )

        val known = assertIs<ImportSessionUndoRefundDependency.Known>(dependency)
        assertEquals(
            listOf("transaction-b"),
            known.refundTransactionIdsByOriginal["transaction-a"],
            "a refund that is itself a member is still projected; the store owns the in-batch exemption",
        )
        assertEquals(
            listOf("transaction-outside"),
            known.refundTransactionIdsByOriginal["transaction-c"],
            "an effective refund outside the batch stays visible so the store can block the whole batch",
        )
        assertEquals(
            emptyList<String>(),
            known.refundTransactionIdsByOriginal["transaction-b"],
            "a member with no effective refund carries an empty list, never a missing key",
        )
    }

    @Test
    fun anOriginalWithoutAnyEffectiveRefundKeepsAnEmptyEntry() {
        var reads = 0
        val reader =
            sessionUndoRefundDependencyReader { _ ->
                reads += 1
                EffectiveRefundLedgerLinksResult.Loaded(
                    linksByOriginal = emptyMap(),
                    malformedOriginals = emptySet(),
                )
            }

        val dependency = reader.effectiveRefundTransactionIds(ledgerId, setOf("transaction-a", "transaction-b"))

        assertEquals(1, reads)
        val known = assertIs<ImportSessionUndoRefundDependency.Known>(dependency)
        assertEquals(
            mapOf("transaction-a" to emptyList<String>(), "transaction-b" to emptyList<String>()),
            known.refundTransactionIdsByOriginal,
        )
    }

    @Test
    fun aMalformedOriginalInsideTheRequestedSetIsUnavailable() {
        val reader =
            sessionUndoRefundDependencyReader { _ ->
                EffectiveRefundLedgerLinksResult.Loaded(
                    linksByOriginal = emptyMap(),
                    malformedOriginals = setOf(TransactionId("transaction-a")),
                )
            }

        val dependency = reader.effectiveRefundTransactionIds(ledgerId, setOf("transaction-a", "transaction-b"))

        assertIs<ImportSessionUndoRefundDependency.Unavailable>(
            dependency,
            "a malformed relation on a requested original must block, never read as no refund",
        )
    }

    @Test
    fun aMalformedOriginalOutsideTheRequestedSetDoesNotBlock() {
        val reader =
            sessionUndoRefundDependencyReader { _ ->
                EffectiveRefundLedgerLinksResult.Loaded(
                    linksByOriginal = emptyMap(),
                    malformedOriginals = setOf(TransactionId("transaction-unrelated")),
                )
            }

        val dependency = reader.effectiveRefundTransactionIds(ledgerId, setOf("transaction-a"))

        val known = assertIs<ImportSessionUndoRefundDependency.Known>(dependency)
        assertEquals(emptyList<String>(), known.refundTransactionIdsByOriginal["transaction-a"])
    }

    @Test
    fun aRejectedLedgerReadIsUnavailable() {
        val reader =
            sessionUndoRefundDependencyReader { _ ->
                EffectiveRefundLedgerLinksResult.Rejected(EffectiveRefundFailureCode.UNAVAILABLE)
            }

        val dependency = reader.effectiveRefundTransactionIds(ledgerId, setOf("transaction-a"))

        assertIs<ImportSessionUndoRefundDependency.Unavailable>(
            dependency,
            "a relation read failure must block the batch instead of assuming no external refund",
        )
    }

    @Test
    fun theUnwiredSeamFailsClosed() {
        val dependency =
            failClosedImportSessionUndoRefundDependency.effectiveRefundTransactionIds(
                ledgerId,
                setOf("transaction-a"),
            )

        assertIs<ImportSessionUndoRefundDependency.Unavailable>(dependency)
        assertTrue(
            dependency !is ImportSessionUndoRefundDependency.Known,
            "an unwired construction must never report proven absences",
        )
    }
}
