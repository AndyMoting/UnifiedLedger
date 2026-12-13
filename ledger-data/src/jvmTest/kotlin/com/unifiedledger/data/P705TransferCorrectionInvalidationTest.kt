package com.unifiedledger.data

import com.unifiedledger.application.CatalogAdmissionReader
import com.unifiedledger.application.CorrectTransactionVersionResult
import com.unifiedledger.application.ExecuteCorrectTransactionVersion
import com.unifiedledger.application.ExecuteVoidTransaction
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ExplicitlyConfirmedTransactionCorrection
import com.unifiedledger.application.SummarizeLedgerActivity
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
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.domain.VoidReasonCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Instant

internal class P705TransferCorrectionInvalidationTest : P705TransferCorrectionTestSupport() {
    /**
     * Atomicity of the composition (D-228 J3, same-transaction requirement): a correction whose
     * CAS loses must not leave its invalidation behind. The first, note-only correction
     * advances the version without touching legs; the second, leg-changing correction carries
     * the superseded CAS token, runs its invalidation, then rolls the whole transaction back -
     * the link stays active and no derived D-113 request survives.
     */
    @Test
    fun aStaleCorrectionRollsBackItsInvalidationWrites() {
        P705Database.create("p705-t-j3-stale-").use { harness ->
            insertManualTransfer(harness, "tx-transfer-j3st", destinationCreditMinor = 10_000L, feeMinor = 200L)
            seedCatalogRows(harness)
            seedActiveLink(harness, "tx-transfer-j3st", "tx-transfer-j3st-posting-0", "link-j3st-src", "reconciliation-j3st-src")
            val ids = TransferIds("p705-t-j3-stale")

            // Version 2 via a note-only correction (reuse form: no invalidation, same postings).
            assertIs<CorrectTransactionVersionResult.Created>(
                correct(
                    harness,
                    ids,
                    ids.requestId(),
                    transactionId = "tx-transfer-j3st",
                    note = "first",
                    destinationCreditMinor = 10_000L,
                    feeMinor = 200L,
                    feeCategoryId = P705Fixture.food,
                ),
            )
            // The leg-changing retry carries the superseded version-1 CAS token.
            assertEquals(
                CorrectTransactionVersionResult.StaleCurrentVersion,
                correct(
                    harness,
                    ids,
                    ids.requestId(),
                    transactionId = "tx-transfer-j3st",
                    expectedVersionId = TransactionVersionId("tx-transfer-j3st-version-1"),
                    destinationCreditMinor = 8_000L,
                    feeMinor = 200L,
                    feeCategoryId = P705Fixture.food,
                ),
            )
            // No partial state: the match is still active, the reconciliation row still CHECKED,
            // the derived D-113 request rolled back with the transaction (only the seed request
            // survives), and the claim left no row.
            assertEquals(
                listOf("active"),
                harness.ledgerQueryTexts("SELECT state FROM evidence_link_history WHERE link_id = 'link-j3st-src' ORDER BY sequence"),
            )
            assertEquals("CHECKED", harness.ledgerQueryText("SELECT status FROM posting_reconciliation WHERE posting_id = 'tx-transfer-j3st-posting-0'"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_request"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_receipt"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_correction_snapshot"))
            assertEquals(2L, harness.versionCount("tx-transfer-j3st"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
        }
    }

    /**
     * All-or-nothing of the composition (review finding F-1): when a later leg's invalidation
     * fails after an earlier leg's already succeeded, the rejection must roll the whole
     * transaction back - the earlier leg's match stays active and no derived D-113 row survives.
     * The deterministic mid-loop failure: both principal legs are affected (endpoint swap), and
     * the SECOND derived request id is pre-seeded as a PENDING reconciliation_request with a
     * foreign fingerprint, so the D-113 store resolves that claim as a snapshot mismatch and
     * rejects only after the first invalidation has been applied.
     */
    @Test
    fun aMidInvalidationFailureRollsBackEveryInvalidationWrite() {
        P705Database.create("p705-t-j3-atomic-").use { harness ->
            insertManualTransfer(harness, "tx-transfer-j3at", destinationCreditMinor = 10_000L, feeMinor = 200L)
            seedCatalogRows(harness)
            seedActiveLink(harness, "tx-transfer-j3at", "tx-transfer-j3at-posting-0", "link-j3at-src", "reconciliation-j3at-src")
            seedActiveLink(harness, "tx-transfer-j3at", "tx-transfer-j3at-posting-1", "link-j3at-dst", "reconciliation-j3at-dst")
            val ids = TransferIds("p705-t-j3-atomic")
            val requestId = ids.requestId()
            harness.database.ledgerQueries.claimP408ReconciliationRequest(
                ledgerId.value,
                "${requestId.value}:invalidate:link-j3at-dst",
                "invalidate_link",
                "deliberately-foreign-fingerprint",
            )

            // The endpoint swap changes both principal tuples, so both links enter the loop in
            // posting_index order: the source leg's invalidation succeeds first, then the
            // destination leg's store call resolves the blocked claim and rejects.
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_CONSTRAINT_VIOLATION),
                correct(
                    harness,
                    ids,
                    requestId,
                    transactionId = "tx-transfer-j3at",
                    destinationCreditMinor = 10_000L,
                    feeMinor = 200L,
                    feeCategoryId = P705Fixture.food,
                    sourceAccountId = P705Fixture.bankB,
                    destinationAccountId = P705Fixture.bankA,
                ),
            )
            // All-or-nothing: the first link's invalidation rolled back with the transaction.
            assertEquals(1L, harness.versionCount("tx-transfer-j3at"))
            assertEquals(
                listOf("active"),
                harness.ledgerQueryTexts("SELECT state FROM evidence_link_history WHERE link_id = 'link-j3at-src' ORDER BY sequence"),
            )
            assertEquals(
                listOf("active"),
                harness.ledgerQueryTexts("SELECT state FROM evidence_link_history WHERE link_id = 'link-j3at-dst' ORDER BY sequence"),
            )
            assertEquals("CHECKED", harness.ledgerQueryText("SELECT status FROM posting_reconciliation WHERE posting_id = 'tx-transfer-j3at-posting-0'"))
            assertEquals("CHECKED", harness.ledgerQueryText("SELECT status FROM posting_reconciliation WHERE posting_id = 'tx-transfer-j3at-posting-1'"))
            // The derived request for the first leg rolled back too: only the two seed requests
            // and the pre-seeded blocker remain, and neither a receipt nor a snapshot exists.
            assertEquals(3L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_request"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_receipt"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_correction_snapshot"))
            // The rolled-back correction leaves no claim row behind: the identity is retryable.
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
        }
    }

    /**
     * Behavior-matrix row A (D-228 J3 rendering (i)/(iii)): a changed funding leg that carries
     * an active evidence link has that link invalidated through the reused D-113 store inside
     * the correction transaction - the correction itself succeeds. The changed leg is
     * invalidation-only (`posting_replaced`, `MISSING`, no successor), while the unchanged
     * destination leg is continued as a `CHECKED` successor (batch-4 inheritance) and the
     * non-real FEE leg - which never participates - keeps its placeholder. The destination's
     * active link is a complete v2 confirm chain, because the continuation reads the authority
     * class that link owns; the source fixture stays a legacy link because it is only
     * invalidated. Both are fixtures the product path cannot produce yet (rendering (iii)).
     */
    @Test
    fun changedLegWithAnActiveMatchIsInvalidatedAndTheCorrectionSucceeds() {
        P705Database.create("p705-t-j3-a-").use { harness ->
            insertManualTransfer(harness, "tx-transfer-j3a", destinationCreditMinor = 10_000L, feeMinor = 200L)
            seedCatalogRows(harness)
            seedActiveLink(harness, "tx-transfer-j3a", "tx-transfer-j3a-posting-0", "link-j3a-src", "reconciliation-j3a-src")
            seedCheckedChain(harness, "tx-transfer-j3a", "tx-transfer-j3a-posting-1", signedAmountMinor = 10_000L, accountId = P705Fixture.bankB)
            seedPendingPlaceholder(harness, "tx-transfer-j3a-posting-2", "reconciliation-j3a-fee")
            val ids = TransferIds("p705-t-j3a")
            val requestId = ids.requestId()

            // Only the fee moves (200 -> 300): the source principal leg's tuple changes (its
            // derived debit moves) while the destination principal leg keeps its exact tuple and
            // - being non-real - the FEE leg stays out of the affected set.
            assertIs<CorrectTransactionVersionResult.Created>(
                correct(
                    harness,
                    ids,
                    requestId,
                    transactionId = "tx-transfer-j3a",
                    destinationCreditMinor = 10_000L,
                    feeMinor = 300L,
                    feeCategoryId = P705Fixture.food,
                ),
            )
            assertEquals(2L, harness.versionCount("tx-transfer-j3a"))
            // The source leg's match was invalidated: history moves to invalidated/posting_replaced
            // and the posting's reconciliation advances to MISSING with a link-less history row.
            assertEquals(
                listOf("active", "invalidated"),
                harness.ledgerQueryTexts("SELECT state FROM evidence_link_history WHERE link_id = 'link-j3a-src' ORDER BY sequence"),
            )
            assertEquals(
                listOf("confirmed", "posting_replaced"),
                harness.ledgerQueryTexts("SELECT reason FROM evidence_link_history WHERE link_id = 'link-j3a-src' ORDER BY sequence"),
            )
            assertEquals("MISSING", harness.ledgerQueryText("SELECT status FROM posting_reconciliation WHERE posting_id = 'tx-transfer-j3a-posting-0'"))
            assertEquals(
                listOf("PENDING", "CHECKED", "MISSING"),
                harness.ledgerQueryTexts("SELECT status FROM posting_reconciliation_history WHERE reconciliation_id = 'reconciliation-j3a-src' ORDER BY sequence"),
            )
            assertEquals(
                listOf(-1L, 1L, -1L),
                harness.ledgerQueryLongs(
                    "SELECT CASE WHEN evidence_link_id IS NULL THEN -1 ELSE 1 END FROM posting_reconciliation_history WHERE reconciliation_id = 'reconciliation-j3a-src' ORDER BY sequence",
                ),
            )
            // The derived D-113 request committed as one more reconciliation request/receipt pair.
            assertEquals(
                "ACCEPTED",
                harness.ledgerQueryText("SELECT outcome FROM reconciliation_request WHERE request_id = '${requestId.value}:invalidate:link-j3a-src'"),
            )
            assertEquals(
                1L,
                harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_receipt WHERE request_id = '${requestId.value}:invalidate:link-j3a-src'"),
            )
            assertEquals(
                "posting_replaced",
                harness.ledgerQueryText("SELECT reason FROM reconciliation_correction_snapshot WHERE previous_link_id = 'link-j3a-src'"),
            )
            // The unchanged destination leg continues: its predecessor is invalidated and a
            // CHECKED successor points at the new destination posting. The old stale posting row
            // keeps its CHECKED state (D-113 UQ-7); the FEE leg's placeholder is untouched.
            val destinationSuccessorLink = "${requestId.value}:successor:link-j3a-posting-1:link"
            val newPostings = currentPostingIds(harness, "tx-transfer-j3a")
            assertEquals(
                listOf("active", "invalidated"),
                harness.ledgerQueryTexts("SELECT state FROM evidence_link_history WHERE link_id = 'link-j3a-posting-1' ORDER BY sequence"),
            )
            assertEquals(listOf(destinationSuccessorLink), linksOnPosting(harness, newPostings[1]))
            assertEquals("CHECKED", reconciliationStatus(harness, newPostings[1]))
            assertEquals("CHECKED", harness.ledgerQueryText("SELECT status FROM posting_reconciliation WHERE posting_id = 'tx-transfer-j3a-posting-1'"))
            assertEquals("PENDING", harness.ledgerQueryText("SELECT status FROM posting_reconciliation WHERE posting_id = 'tx-transfer-j3a-posting-2'"))
            assertEquals(emptyList<String>(), linksOnPosting(harness, "tx-transfer-j3a-posting-2"))
            assertEquals(
                5L,
                harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_request"),
            )
        }
    }

    /**
     * Behavior-matrix row B (D-228 J3 rendering (ii), T-12's negative pin): a genuinely changed
     * funding leg that carries only a PENDING placeholder (evidence_link_id NULL) has no
     * invalidation object - the correction succeeds, is never rejected, never reports
     * P408_INVALIDATE_LINK_NOT_ACTIVE, and the placeholder row survives verbatim.
     */
    @Test
    fun changedLegWithOnlyAPendingPlaceholderIsNeverRejectedAndKeepsTheRow() {
        P705Database.create("p705-t-j3-b-").use { harness ->
            insertManualTransfer(harness, "tx-transfer-j3b", destinationCreditMinor = 10_000L, feeMinor = 200L)
            seedCatalogRows(harness)
            seedPendingPlaceholder(harness, "tx-transfer-j3b-posting-0", "reconciliation-j3b-src")
            val ids = TransferIds("p705-t-j3b")

            val created =
                assertIs<CorrectTransactionVersionResult.Created>(
                    correct(harness, ids, ids.requestId(), transactionId = "tx-transfer-j3b", destinationCreditMinor = 8_000L, feeMinor = 200L, feeCategoryId = P705Fixture.food),
                )
            // The correction succeeded and rebound the posting set...
            assertEquals(2L, harness.versionCount("tx-transfer-j3b"))
            assertEquals(created.receipt.versionId.value, harness.currentVersionId("tx-transfer-j3b"))
            // ...and the placeholder on the replaced old posting is untouched, with no
            // invalidation side effects anywhere: no linked history row, no derived D-113
            // request beyond the seed, no receipt, no correction snapshot, no evidence link.
            assertEquals(
                listOf("PENDING"),
                harness.ledgerQueryTexts("SELECT status FROM posting_reconciliation_history WHERE reconciliation_id = 'reconciliation-j3b-src' ORDER BY sequence"),
            )
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM posting_reconciliation_history WHERE evidence_link_id IS NOT NULL"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_request"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_receipt"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_correction_snapshot"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM evidence_link"))
        }
    }

    /**
     * The platform factory wires the D-113 owner through the store's shared, PRAGMA-free
     * construction, so a correction that needs an invalidation succeeds on the platform
     * connection: the version CAS advances, the replaced leg's active match is invalidated
     * (`posting_replaced`, `MISSING`) inside the same transaction, and the derived request and
     * receipt exist. This is the JVM counterpart of the Android production-handle evidence.
     */
    @Test
    fun aPlatformConfiguredPortInvalidatesTheActiveMatchThroughTheSharedStore() {
        P705Database.create("p705-t-j3-platform-").use { harness ->
            insertManualTransfer(harness, "tx-transfer-j3p", destinationCreditMinor = 10_000L, feeMinor = 200L)
            seedCatalogRows(harness)
            seedActiveLink(harness, "tx-transfer-j3p", "tx-transfer-j3p-posting-0", "link-j3p-src", "reconciliation-j3p-src")
            val ids = TransferIds("p705-t-j3-platform")
            val platformPort = SqlDelightTransactionCorrectionCommitPort.forPlatformConfiguredDatabase(harness.database)

            val created =
                assertIs<CorrectTransactionVersionResult.Created>(
                    ExecuteCorrectTransactionVersion(platformPort, ids.correctSource, P705Fixture.admissionReader)
                        .execute(
                            ExplicitlyConfirmedTransactionCorrection(
                                ledgerId = ledgerId,
                                requestId = ids.requestId(),
                                transactionId = TransactionId("tx-transfer-j3p"),
                                expectedCurrentVersionId = TransactionVersionId("tx-transfer-j3p-version-1"),
                                note = "platform",
                                statisticsAt = P705Fixture.marchStatistics,
                                amount = Money.ofMinor(8_000L, P705Fixture.cny),
                                categoryId = P705Fixture.food,
                                fundingAccountId = P705Fixture.bankA,
                                destinationAccountId = P705Fixture.bankB,
                                feeMinor = 200L,
                                confirmation = ExplicitManualSave,
                            ),
                        ),
                )
            // The version CAS advanced and the replaced leg's match was invalidated atomically.
            assertEquals(2L, harness.versionCount("tx-transfer-j3p"))
            assertEquals(created.receipt.versionId.value, harness.currentVersionId("tx-transfer-j3p"))
            assertEquals(
                listOf("active", "invalidated"),
                harness.ledgerQueryTexts("SELECT state FROM evidence_link_history WHERE link_id = 'link-j3p-src' ORDER BY sequence"),
            )
            assertEquals(
                listOf("confirmed", "posting_replaced"),
                harness.ledgerQueryTexts("SELECT reason FROM evidence_link_history WHERE link_id = 'link-j3p-src' ORDER BY sequence"),
            )
            assertEquals("MISSING", harness.ledgerQueryText("SELECT status FROM posting_reconciliation WHERE posting_id = 'tx-transfer-j3p-posting-0'"))
            // The derived D-113 request and receipt exist, and one correction snapshot was written.
            assertEquals(2L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_request"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_receipt"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_correction_snapshot"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
        }
    }

    /**
     * T-14 (transfer spec section 10 `:282`; D-228 J2): an import-created two-leg
     * `ACCOUNT_TRANSFER` keeps its creation lineage OPEN, so a row-shape-valid note-only
     * correction (destination present, zero fee, no fee category, current CAS token) is rejected
     * by the lineage gate with zero writes. Without that gate the claim would succeed, the
     * row-shape gate would pass and the CAS copy would append version 2, a correction request and
     * a receipt; the baseline liveness below proves the lineage really is what rejects it.
     */
    @Test
    fun anImportCreatedTransferCorrectionIsALineageRejectionWithZeroWrites() {
        P705Database.create("p705-t-import-lineage-").use { harness ->
            harness.insertImportCreatedTransfer("tx-import-transfer")
            val ids = TransferIds("p705-t-import-lineage")
            val versionCountBefore = harness.versionCount("tx-import-transfer")
            val currentVersionIdBefore = harness.currentVersionId("tx-import-transfer")
            val requestCountBefore = harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request")
            val receiptCountBefore = harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_receipt")
            val postingCountBefore = harness.ledgerQueryCount("SELECT count(*) FROM posting")
            // Non-degenerate baseline: a version-1 two-leg transfer whose creation lineage exists.
            assertEquals(1L, versionCountBefore)
            assertEquals(2L, postingCountBefore)
            assertEquals(
                1L,
                harness.ledgerQueryCount(
                    "SELECT count(*) FROM import_confirmation " +
                        "WHERE transaction_id = 'tx-import-transfer' AND operation_class = 'creation'",
                ),
            )

            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_CREATION_LINEAGE_NOT_SUPPORTED),
                correct(
                    harness,
                    ids,
                    ids.requestId(),
                    transactionId = "tx-import-transfer",
                    destinationCreditMinor = 10_000L,
                    feeMinor = 0L,
                    feeCategoryId = null,
                ),
            )

            assertEquals(versionCountBefore, harness.versionCount("tx-import-transfer"))
            assertEquals(currentVersionIdBefore, harness.currentVersionId("tx-import-transfer"))
            assertEquals(0L, requestCountBefore)
            assertEquals(requestCountBefore, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
            assertEquals(0L, receiptCountBefore)
            assertEquals(receiptCountBefore, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_receipt"))
            assertEquals(postingCountBefore, harness.ledgerQueryCount("SELECT count(*) FROM posting"))
        }
    }

    @Test
    fun voidedTransferLeavesTheEffectiveSurfaceAndCannotBeCorrected() {
        P705Database.create("p705-t-voided-").use { harness ->
            // A second, unrelated ordinary expense keeps the ledger's activity currency and the
            // monthly projection non-degenerate, so the post-void zero assertions below cannot
            // pass merely because the whole read side collapsed to an empty ledger.
            harness.insertOrdinaryExpense("tx-expense-bystander", amountMinor = 5_000L)
            insertManualTransfer(harness, "tx-transfer-voided", destinationCreditMinor = 10_000L, feeMinor = 200L)

            // Baseline BEFORE the void (T-06 non-empty positive control): each surface the vector
            // later asserts must be observably non-degenerate with the transfer present.
            assertEquals(2, harness.readAdapter.loadLedgerEntryRows(ledgerId).size)
            val beforeBalances = state(harness).balances.associate { it.accountId.value to it.ledgerSignedMinorUnits }
            // The bystander expense also debits bankA (5_000) and credits the expense posting
            // account (5_000), so each baseline carries both transactions' effects.
            assertEquals(-15_200L, beforeBalances.getValue(P705Fixture.bankA.value))
            assertEquals(10_000L, beforeBalances.getValue(P705Fixture.bankB.value))
            assertEquals(5_200L, beforeBalances.getValue(P705Fixture.expenseAccount.value))
            val beforeSummary = SummarizeLedgerActivity(catalog).summarize(state(harness))
            assertEquals(2, beforeSummary.totalTransactionCount)
            assertEquals(1, beforeSummary.countByKind.getValue(TransactionKind.ACCOUNT_TRANSFER))
            val marchStart = requireNotNull(StatisticsAtProjection.project(Instant.parse("2026-03-01T00:00:00Z")))
            val aprilStart = requireNotNull(StatisticsAtProjection.project(Instant.parse("2026-04-01T00:00:00Z")))
            val projection = SqlDelightStatisticsAtProjectionReadPort(harness.database)
            assertEquals(
                listOf("tx-expense-bystander-version-1", "tx-transfer-voided-version-1").sorted(),
                projection
                    .projectedVersionsInWindow(ledgerId, marchStart, aprilStart)
                    .map { it.versionId.value }
                    .sorted(),
            )
            assertEquals(2, marchActivity(harness).currencies.single().transactionCount)

            val voidIds = P705Ids("p705-t-voided-v")
            assertIs<VoidTransactionResult.Created>(
                ExecuteVoidTransaction(harness.voidPort, voidIds.voidSource, fixedClock(P705Fixture.voidedAt))
                    .execute(
                        VoidTransactionRequest(
                            ledgerId = ledgerId,
                            requestId = voidIds.requestId(),
                            transactionId = TransactionId("tx-transfer-voided"),
                            reason = VoidReason(VoidReasonCode.MIS_ENTERED, "wrong account"),
                            confirmation = ExplicitManualSave,
                        ),
                    ),
            )
            // The transfer leaves the effective entry surface transaction-granularly (J1
            // candidate A): the version rows stay while every surface asserted below drops the
            // whole chain, and the bystander expense keeps the ledger itself non-degenerate.
            // Faces N2-N5 (the monthly-contribution, widget, and tag/merchant adapters) are NOT
            // asserted here; this vector covers #1-#5, N1, N10 and the monthly use case.
            assertEquals(1L, harness.versionCount("tx-transfer-voided"))
            // Faces #1-#3: the input row set.
            assertEquals(listOf("tx-expense-bystander"), harness.readAdapter.loadLedgerEntryRows(ledgerId).map { it.transactionId.value })
            // Face #4: HOME balances - both principal legs leave and the fee leg leaves ordinary
            // expense, leaving only the bystander's effects (bankA -5_000, expense 5_000).
            val afterBalances = state(harness).balances.associate { it.accountId.value to it.ledgerSignedMinorUnits }
            assertEquals(-5_000L, afterBalances.getValue(P705Fixture.bankA.value))
            assertNull(afterBalances[P705Fixture.bankB.value])
            assertEquals(5_000L, afterBalances.getValue(P705Fixture.expenseAccount.value))
            // Face #5: the activity summary drops the transfer and its kind count.
            val afterSummary = SummarizeLedgerActivity(catalog).summarize(state(harness))
            assertEquals(1, afterSummary.totalTransactionCount)
            assertEquals(0, afterSummary.countByKind[TransactionKind.ACCOUNT_TRANSFER] ?: 0)
            // Face N1: the statistics projection window drops the voided version. Sorted on both
            // sides so the comparison never depends on the query's row order.
            assertEquals(
                listOf("tx-expense-bystander-version-1"),
                projection
                    .projectedVersionsInWindow(ledgerId, marchStart, aprilStart)
                    .map { it.versionId.value }
                    .sorted(),
            )
            // The monthly surface also drops the transfer (count and kind count) while keeping the
            // bystander's currency row alive.
            val afterActivity = marchActivity(harness)
            val monthCurrency = afterActivity.currencies.single()
            assertEquals(1, monthCurrency.transactionCount)
            assertEquals(0, monthCurrency.countByKind[TransactionKind.ACCOUNT_TRANSFER] ?: 0)
            // Face N10: the DP-13 refund probe is structurally insensitive to voiding a transfer
            // (spec section 5.2, DP-T5): its effective predicate joins on the refund
            // transaction's confirmation, while the filter is the voided original. The assertion
            // records the frozen no-op invariant and is deliberately NOT counted as T-06
            // red-able coverage; the liveness control below proves the probe is wired.
            assertEquals(false, harness.readAdapter.hasEffectiveRefundLink(ledgerId, TransactionId("tx-transfer-voided")))
            // Liveness positive control: the same probe DOES answer true for a real
            // product-linked refund, so a broken join would red here.
            harness.insertOrdinaryExpense("tx-expense-refunded", amountMinor = 1_000L)
            harness.insertProductLinkedRefund(
                originalTransactionId = "tx-expense-refunded",
                refundTransactionId = "tx-refund-linked",
                amountMinor = 400L,
            )
            assertEquals(true, harness.readAdapter.hasEffectiveRefundLink(ledgerId, TransactionId("tx-expense-refunded")))
            // A correction of the voided transfer is a typed zero-write rejection.
            val ids = TransferIds("p705-t-voided")
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_TRANSACTION_VOIDED),
                correct(harness, ids, ids.requestId(), transactionId = "tx-transfer-voided", destinationCreditMinor = 8_000L, feeMinor = 200L, feeCategoryId = P705Fixture.food),
            )
            assertEquals(1L, harness.versionCount("tx-transfer-voided"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
        }
    }

    @Test
    fun replayConflictsAndStaleCasBehaveLikeTheOrdinaryFamily() {
        P705Database.create("p705-t-replay-").use { harness ->
            insertManualTransfer(harness, "tx-transfer-replay", destinationCreditMinor = 10_000L, feeMinor = 200L)
            val ids = TransferIds("p705-t-replay")
            val requestId = ids.requestId()

            val created =
                assertIs<CorrectTransactionVersionResult.Created>(
                    correct(harness, ids, requestId, transactionId = "tx-transfer-replay", destinationCreditMinor = 8_000L, feeMinor = 200L, feeCategoryId = P705Fixture.food),
                )
            // T-13: the same request id with the same snapshot replays onto the original
            // receipt, zero new entities. The replay passes the superseded CAS token
            // `tx-transfer-replay-version-1` explicitly, the same value the helper would default
            // to; the successful correction above already advanced the current version past it.
            // A CAS-first implementation would therefore answer `StaleCurrentVersion`; the
            // observed `NoChange(created.receipt)` proves the replay judgment runs before any CAS
            // evaluation (CorrectTransactionVersion.kt:205-211).
            assertEquals(
                CorrectTransactionVersionResult.NoChange(created.receipt),
                correct(
                    harness,
                    ids,
                    requestId,
                    transactionId = "tx-transfer-replay",
                    expectedVersionId = TransactionVersionId("tx-transfer-replay-version-1"),
                    destinationCreditMinor = 8_000L,
                    feeMinor = 200L,
                    feeCategoryId = P705Fixture.food,
                ),
            )
            assertEquals(2L, harness.versionCount("tx-transfer-replay"))
            // The superseded token the replay carried really was superseded: the current-version
            // pointer has advanced to the receipt's version, so the assertion above is not
            // passing merely because the token was still current.
            assertEquals(created.receipt.versionId.value, harness.currentVersionId("tx-transfer-replay"))
            // The same request id with a different snapshot is an identity conflict, zero writes.
            assertIs<CorrectTransactionVersionResult.RequestIdentityConflict>(
                correct(harness, ids, requestId, transactionId = "tx-transfer-replay", note = "different", destinationCreditMinor = 8_000L, feeMinor = 200L, feeCategoryId = P705Fixture.food),
            )
            assertEquals(2L, harness.versionCount("tx-transfer-replay"))
            // A fresh request id carrying the superseded CAS token is stale, zero writes.
            assertEquals(
                CorrectTransactionVersionResult.StaleCurrentVersion,
                correct(
                    harness,
                    ids,
                    ids.requestId(),
                    transactionId = "tx-transfer-replay",
                    expectedVersionId = TransactionVersionId("tx-transfer-replay-version-1"),
                    destinationCreditMinor = 6_000L,
                    feeMinor = 200L,
                    feeCategoryId = P705Fixture.food,
                ),
            )
            assertEquals(2L, harness.versionCount("tx-transfer-replay"))
            // Every rejected attempt above left the request journal at exactly one row: no
            // rejection wrote a request.
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
            assertEquals(
                listOf(P705Fixture.bankA.value to -8_200L, P705Fixture.bankB.value to 8_000L, P705Fixture.expenseAccount.value to 200L),
                harness.currentPostings("tx-transfer-replay"),
            )
        }
    }

    /**
     * Evidence inheritance (D-228 J3 / batch 4): a fee-category change rebuilds the
     * posting set while both real legs keep their `(account, signed amount, currency, precision)`
     * tuple. Each unchanged matched leg must gain a CHECKED successor pointing at its NEW posting,
     * with the predecessor invalidated in the same commit; the projection stays on the same
     * evidence and the original source time keeps proving the window.
     */
    @Test
    fun feeCategoryChangeKeepsBothRealLegsCheckedThroughSuccessors() {
        P705Database.create("p705-t-j3v-inherit-").use { harness ->
            insertManualTransfer(harness, "tx-transfer-v1", destinationCreditMinor = 10_000L, feeMinor = 200L)
            seedCatalogRows(harness)
            seedCheckedChain(harness, "tx-transfer-v1", "tx-transfer-v1-posting-0", signedAmountMinor = -10_200L, accountId = P705Fixture.bankA)
            seedCheckedChain(harness, "tx-transfer-v1", "tx-transfer-v1-posting-1", signedAmountMinor = 10_000L, accountId = P705Fixture.bankB)
            val ids = TransferIds("p705-t-j3v-inherit")
            val requestId = ids.requestId()

            val created =
                assertIs<CorrectTransactionVersionResult.Created>(
                    correct(
                        harness,
                        ids,
                        requestId,
                        transactionId = "tx-transfer-v1",
                        destinationCreditMinor = 10_000L,
                        feeMinor = 200L,
                        feeCategoryId = takeoutFeeCategory,
                        admissionReader = admissionCatalogWithTakeoutFeeAccount(),
                    ),
                )
            assertEquals(2L, harness.versionCount("tx-transfer-v1"))
            assertEquals(created.receipt.versionId.value, harness.currentVersionId("tx-transfer-v1"))

            val newPostings = currentPostingIds(harness, "tx-transfer-v1")
            assertEquals(3, newPostings.size)
            val sourceOldLink = "link-v1-posting-0"
            val destinationOldLink = "link-v1-posting-1"
            val sourceRequest = "${requestId.value}:successor:$sourceOldLink"
            val destinationRequest = "${requestId.value}:successor:$destinationOldLink"

            // Both predecessors keep their history and gain exactly one invalidation event.
            assertEquals(listOf("active", "invalidated"), linkStates(harness, sourceOldLink))
            assertEquals(listOf("confirmed", "posting_replaced"), linkReasons(harness, sourceOldLink))
            assertEquals(listOf("active", "invalidated"), linkStates(harness, destinationOldLink))
            assertEquals(listOf("confirmed", "posting_replaced"), linkReasons(harness, destinationOldLink))

            // Each successor link is born active/confirmed on the NEW posting, same evidence.
            assertEquals(listOf("$sourceRequest:link"), linksOnPosting(harness, newPostings[0]))
            assertEquals(listOf("active"), linkStates(harness, "$sourceRequest:link"))
            assertEquals("real_account_posting", linkResponsibility(harness, "$sourceRequest:link"))
            assertEquals(listOf("$destinationRequest:link"), linksOnPosting(harness, newPostings[1]))
            assertEquals("destination_asset_posting", linkResponsibility(harness, "$destinationRequest:link"))
            assertEquals("CHECKED", reconciliationStatus(harness, newPostings[0]))
            assertEquals("CHECKED", reconciliationStatus(harness, newPostings[1]))
            // The non-real FEE leg never participates.
            assertEquals(emptyList<String>(), linksOnPosting(harness, newPostings[2]))

            // The old stale posting rows are unchanged (D-113 UQ-7) and nothing became MISSING.
            assertEquals("CHECKED", reconciliationStatus(harness, "tx-transfer-v1-posting-0"))
            assertEquals("CHECKED", reconciliationStatus(harness, "tx-transfer-v1-posting-1"))
            assertEquals(
                0L,
                harness.ledgerQueryCount("SELECT count(*) FROM posting_reconciliation WHERE status = 'MISSING'"),
            )

            // Same-evidence projection authority, no supersede: one READY row per evidence.
            assertEquals(
                listOf(P705Fixture.bankA.value to 10_200L, P705Fixture.bankB.value to 10_000L),
                harness
                    .ledgerQueryRows(
                        "SELECT target_account_id, normalized_amount_minor FROM evidence_projection ORDER BY target_account_id",
                        2,
                    ).map { row -> row[0] to row[1]!!.toLong() },
            )
            assertEquals(
                0L,
                harness.ledgerQueryCount("SELECT count(*) FROM evidence_projection WHERE superseded_by_projection_id IS NOT NULL"),
            )

            // The original source time and the frozen window/distance keep proving the successor.
            val successorSnapshots =
                harness.ledgerQueryRows(
                    "SELECT request_id, result_state, successor_link_id, successor_source_occurred_at, " +
                        "successor_window_days, successor_natural_day_distance FROM reconciliation_correction_snapshot " +
                        "WHERE result_state = 'CHECKED' ORDER BY request_id",
                    6,
                )
            assertEquals(2, successorSnapshots.size)
            for (row in successorSnapshots) {
                assertEquals("CHECKED", row[1])
                assertEquals(P705Fixture.marchStatistics.toString(), row[3])
                assertEquals("2", row[4])
                assertEquals("0", row[5])
            }
        }
    }

    /**
     * Mixed change/inheritance: keeping the source leg's signed amount while the destination
     * changes must inherit ONLY the unchanged source leg as CHECKED and invalidate the changed
     * destination leg as MISSING - the two outcomes coexist in one commit.
     */
    @Test
    fun partialRetainAndPartialChangeInOneCommit() {
        P705Database.create("p705-t-j3v-mixed-").use { harness ->
            // destinationCredit + fee stays -10_200 for the source leg; the destination moves.
            insertManualTransfer(harness, "tx-transfer-v2", destinationCreditMinor = 10_000L, feeMinor = 200L)
            seedCatalogRows(harness)
            seedCheckedChain(harness, "tx-transfer-v2", "tx-transfer-v2-posting-0", signedAmountMinor = -10_200L, accountId = P705Fixture.bankA)
            seedCheckedChain(harness, "tx-transfer-v2", "tx-transfer-v2-posting-1", signedAmountMinor = 10_000L, accountId = P705Fixture.bankB)
            val ids = TransferIds("p705-t-j3v-mixed")
            val requestId = ids.requestId()

            assertIs<CorrectTransactionVersionResult.Created>(
                correct(
                    harness,
                    ids,
                    requestId,
                    transactionId = "tx-transfer-v2",
                    destinationCreditMinor = 8_000L,
                    feeMinor = 2_200L,
                    feeCategoryId = P705Fixture.food,
                ),
            )
            val newPostings = currentPostingIds(harness, "tx-transfer-v2")
            val sourceOldLink = "link-v2-posting-0"
            val destinationOldLink = "link-v2-posting-1"

            // Source: unchanged tuple -> CHECKED successor on the new source posting.
            assertEquals(listOf("active", "invalidated"), linkStates(harness, sourceOldLink))
            assertEquals(listOf("${requestId.value}:successor:$sourceOldLink:link"), linksOnPosting(harness, newPostings[0]))
            assertEquals("CHECKED", reconciliationStatus(harness, newPostings[0]))
            // Destination: changed tuple -> invalidation-only MISSING, no successor link.
            assertEquals(listOf("active", "invalidated"), linkStates(harness, destinationOldLink))
            assertEquals(emptyList<String>(), linksOnPosting(harness, newPostings[1]))
            assertEquals("MISSING", reconciliationStatus(harness, "tx-transfer-v2-posting-1"))
            assertEquals(
                1L,
                harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_correction_snapshot WHERE result_state = 'MISSING'"),
            )
            assertEquals(
                1L,
                harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_correction_snapshot WHERE result_state = 'CHECKED'"),
            )
        }
    }

    /**
     * Continuous inheritance across TWO posting-set rebuilds of the same transaction (batch 4):
     * each hop changes the fee category, so the posting set is rebound while both real
     * legs keep their exact `(account, signed amount, currency, precision)` tuple. The second hop
     * can only continue if it reads the authority the target link ALREADY has - the D-113
     * correction snapshot written by the first hop - because a successor link never owns a
     * confirmation snapshot. Every layer of the old chain stays readable and retained.
     */
    @Test
    fun twoSuccessiveRebuildsKeepTheSameRealLegCheckedHopByHop() {
        P705Database.create("p705-t-j3v-chain-").use { harness ->
            insertManualTransfer(harness, "tx-transfer-v6", destinationCreditMinor = 10_000L, feeMinor = 200L)
            seedCatalogRows(harness)
            seedCheckedChain(harness, "tx-transfer-v6", "tx-transfer-v6-posting-0", signedAmountMinor = -10_200L, accountId = P705Fixture.bankA)
            seedCheckedChain(harness, "tx-transfer-v6", "tx-transfer-v6-posting-1", signedAmountMinor = 10_000L, accountId = P705Fixture.bankB)
            val ids = TransferIds("p705-t-j3v-chain")

            // Hop 1: fee account changes (food -> takeout); both real legs are unchanged.
            val firstRequest = ids.requestId()
            val first =
                assertIs<CorrectTransactionVersionResult.Created>(
                    correct(
                        harness,
                        ids,
                        firstRequest,
                        transactionId = "tx-transfer-v6",
                        destinationCreditMinor = 10_000L,
                        feeMinor = 200L,
                        feeCategoryId = takeoutFeeCategory,
                        admissionReader = admissionCatalogWithTakeoutFeeAccount(),
                    ),
                )
            val sourceHop1 = "${firstRequest.value}:successor:link-v6-posting-0:link"
            val destinationHop1 = "${firstRequest.value}:successor:link-v6-posting-1:link"
            assertEquals(listOf("active", "invalidated"), linkStates(harness, "link-v6-posting-0"))
            assertEquals(listOf("active"), linkStates(harness, sourceHop1))

            // Hop 2: fee account changes back (takeout -> food). The predecessor links are hop 1's
            // D-113 successors, whose only authority is their correction snapshot.
            val secondRequest = ids.requestId()
            val second =
                assertIs<CorrectTransactionVersionResult.Created>(
                    correct(
                        harness,
                        ids,
                        secondRequest,
                        transactionId = "tx-transfer-v6",
                        expectedVersionId = first.receipt.versionId,
                        destinationCreditMinor = 10_000L,
                        feeMinor = 200L,
                        feeCategoryId = P705Fixture.food,
                        admissionReader = P705Fixture.admissionReader,
                    ),
                )
            val sourceHop2 = "${secondRequest.value}:successor:$sourceHop1:link"
            val destinationHop2 = "${secondRequest.value}:successor:$destinationHop1:link"

            // The version chain advanced twice and the current set is the exact hop-2 shape.
            assertEquals(3L, harness.versionCount("tx-transfer-v6"))
            assertEquals(second.receipt.versionId.value, harness.currentVersionId("tx-transfer-v6"))
            assertEquals(
                listOf(
                    P705Fixture.bankA.value to -10_200L,
                    P705Fixture.bankB.value to 10_000L,
                    P705Fixture.expenseAccount.value to 200L,
                ),
                harness.currentPostings("tx-transfer-v6"),
            )

            // Every layer of the chain is retained: three 3-leg posting sets, six links and ten
            // history events (each predecessor keeps birth + one invalidation, each newest link
            // its birth row).
            assertEquals(9L, harness.ledgerQueryCount("SELECT count(*) FROM posting"))
            assertEquals(6L, harness.ledgerQueryCount("SELECT count(*) FROM evidence_link"))
            assertEquals(10L, harness.ledgerQueryCount("SELECT count(*) FROM evidence_link_history"))
            assertEquals(4L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_correction_snapshot"))
            // Two seed requests plus one request per hop and real leg: no claim was lost or
            // silently replayed away.
            assertEquals(6L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_request"))
            // The invalidated predecessors keep their stale CHECKED reconciliation row (UQ-7);
            // nothing was downgraded to MISSING anywhere.
            assertEquals(
                0L,
                harness.ledgerQueryCount("SELECT count(*) FROM posting_reconciliation WHERE status = 'MISSING'"),
            )

            // Each hop keeps one current link per real leg, and the old chain is readable layer by
            // layer through the unchanged P801 audit read (one posting set per version).
            val versionOnePostings = postingIdsOfVersion(harness, "tx-transfer-v6", 1L)
            val versionTwoPostings = postingIdsOfVersion(harness, "tx-transfer-v6", 2L)
            val versionThreePostings = postingIdsOfVersion(harness, "tx-transfer-v6", 3L)
            assertEquals(3, versionOnePostings.size)
            assertEquals(3, versionTwoPostings.size)
            assertEquals(3, versionThreePostings.size)
            assertEquals(listOf("link-v6-posting-0"), linksOnPosting(harness, versionOnePostings[0]))
            assertEquals(listOf(sourceHop1), linksOnPosting(harness, versionTwoPostings[0]))
            assertEquals(listOf(sourceHop2), linksOnPosting(harness, versionThreePostings[0]))
            assertEquals(listOf("link-v6-posting-1"), linksOnPosting(harness, versionOnePostings[1]))
            assertEquals(listOf(destinationHop1), linksOnPosting(harness, versionTwoPostings[1]))
            assertEquals(listOf(destinationHop2), linksOnPosting(harness, versionThreePostings[1]))
            assertEquals(listOf("active", "invalidated"), linkStates(harness, "link-v6-posting-1"))
            assertEquals(listOf("active", "invalidated"), linkStates(harness, destinationHop1))
            assertEquals(listOf("active"), linkStates(harness, destinationHop2))
            assertEquals("CHECKED", reconciliationStatus(harness, versionOnePostings[0]))
            assertEquals("CHECKED", reconciliationStatus(harness, versionTwoPostings[0]))
            assertEquals("CHECKED", reconciliationStatus(harness, versionThreePostings[0]))
            assertEquals("CHECKED", reconciliationStatus(harness, versionOnePostings[1]))
            assertEquals("CHECKED", reconciliationStatus(harness, versionTwoPostings[1]))
            assertEquals("CHECKED", reconciliationStatus(harness, versionThreePostings[1]))

            // The two authority classes are exclusive and chosen by what the target link owns: the
            // direct link reads its request snapshot, each successor reads its own correction
            // snapshot - including hop 2, which must not invent a confirmation snapshot.
            assertEquals("request_snapshot", linkAuthority(harness, "link-v6-posting-0").authority_kind)
            assertEquals("correction_snapshot", linkAuthority(harness, sourceHop1).authority_kind)
            assertEquals("correction_snapshot", linkAuthority(harness, sourceHop2).authority_kind)
            assertEquals("request_snapshot", linkAuthority(harness, "link-v6-posting-1").authority_kind)
            assertEquals("correction_snapshot", linkAuthority(harness, destinationHop2).authority_kind)
            for (hopLink in listOf("link-v6-posting-0", sourceHop1, sourceHop2)) {
                val authority = linkAuthority(harness, hopLink)
                assertEquals(2L, authority.basis_version)
                assertEquals("account,amount,currency,direction,occurred_at_window", authority.match_basis)
                assertEquals(2L, authority.window_days)
                assertEquals(0L, authority.natural_day_distance)
                assertEquals(P705Fixture.marchStatistics.toString(), authority.source_occurred_at)
            }

            // The window proof rides the ORIGINAL source time through both hops; no snapshot was
            // rewritten and the exact normalized amounts stay paired with their accounts.
            assertEquals(
                listOf(P705Fixture.marchStatistics.toString()),
                harness.ledgerQueryTexts("SELECT DISTINCT successor_source_occurred_at FROM reconciliation_correction_snapshot"),
            )
            assertEquals(
                listOf(10_000L, 10_000L, 10_200L, 10_200L),
                harness.ledgerQueryLongs(
                    "SELECT normalized_amount_minor FROM reconciliation_correction_snapshot ORDER BY normalized_amount_minor",
                ),
            )
            assertEquals(
                listOf(0L, 0L, 0L, 0L),
                harness.ledgerQueryLongs("SELECT successor_natural_day_distance FROM reconciliation_correction_snapshot"),
            )
        }
    }

    /**
     * Kind-neutral eligibility (batch 4, ②), run through the existing committed
     * correction port: the transaction is an ordinary `EXPENSE` (never an `ACCOUNT_TRANSFER`
     * row). Changing the category to one with another non-real posting account rebinds the
     * posting set while the real funding leg keeps `(bankA, -10,000, CNY 2)`. The transfer-only
     * P408 gate can never resolve that leg; only the P801 kind-neutral current-effective leg can,
     * so the predecessor link is invalidated and its CHECKED successor re-proved on the new
     * funding posting. Reverting the gate to the P408 query turns this vector red (the whole
     * correction is then rejected).
     */
    @Test
    fun anOrdinaryExpenseInheritsItsUnchangedFundingLegThroughTheKindNeutralGate() {
        P705Database.create("p705-t-j3v-ordinary-").use { harness ->
            harness.insertOrdinaryExpense("tx-expense-v8", amountMinor = 10_000L)
            seedCatalogRows(harness)
            val predecessorLinkId = "link-tx-expense-v8-posting-1"
            seedCheckedChain(harness, "tx-expense-v8", "tx-expense-v8-posting-1", signedAmountMinor = -10_000L, accountId = P705Fixture.bankA)
            val ids = TransferIds("p705-t-j3v-ordinary")
            val requestId = ids.requestId()

            val created =
                assertIs<CorrectTransactionVersionResult.Created>(
                    ExecuteCorrectTransactionVersion(
                        harness.correctionPort,
                        ids.correctSource,
                        admissionCatalogWithTakeoutFeeAccount(),
                    ).execute(
                        ExplicitlyConfirmedTransactionCorrection(
                            ledgerId = ledgerId,
                            requestId = requestId,
                            transactionId = TransactionId("tx-expense-v8"),
                            expectedCurrentVersionId = TransactionVersionId("tx-expense-v8-version-1"),
                            note = "corrected",
                            statisticsAt = P705Fixture.marchStatistics,
                            amount = Money.ofMinor(10_000L, P705Fixture.cny),
                            categoryId = takeoutFeeCategory,
                            fundingAccountId = P705Fixture.bankA,
                            confirmation = ExplicitManualSave,
                        ),
                    ),
                )
            val successorLinkId = "${requestId.value}:successor:$predecessorLinkId:link"

            // The ordinary chain advanced, the kind never changed, and the real leg is exact.
            assertEquals(2L, harness.versionCount("tx-expense-v8"))
            assertEquals(created.receipt.versionId.value, harness.currentVersionId("tx-expense-v8"))
            assertEquals(
                "EXPENSE",
                harness.ledgerQueryText("SELECT kind FROM ledger_transaction WHERE transaction_id = 'tx-expense-v8'"),
            )
            val newPostings = currentPostingIds(harness, "tx-expense-v8")
            assertEquals(2, newPostings.size)
            assertEquals(
                listOf(takeoutFeeAccount.value to 10_000L, P705Fixture.bankA.value to -10_000L),
                harness.currentPostings("tx-expense-v8"),
            )

            // The predecessor link is invalidated and the successor CHECKED on the new funding
            // posting, through the kind-neutral gate.
            assertEquals(listOf("active", "invalidated"), linkStates(harness, predecessorLinkId))
            assertEquals(listOf("confirmed", "posting_replaced"), linkReasons(harness, predecessorLinkId))
            assertEquals(listOf(successorLinkId), linksOnPosting(harness, newPostings[1]))
            assertEquals("real_account_posting", linkResponsibility(harness, successorLinkId))
            assertEquals("CHECKED", reconciliationStatus(harness, newPostings[1]))
            // The replaced old posting keeps its stale CHECKED row (UQ-7); the non-real category
            // leg never participates.
            assertEquals("CHECKED", reconciliationStatus(harness, "tx-expense-v8-posting-1"))
            assertEquals(emptyList<String>(), linksOnPosting(harness, newPostings[0]))
            assertEquals(emptyList<String>(), linksOnPosting(harness, "tx-expense-v8-posting-0"))

            // The successor's correction snapshot re-proves the ORIGINAL source time and exact
            // normalized amount against the new posting.
            assertEquals(
                1L,
                harness.ledgerQueryCount(
                    "SELECT count(*) FROM reconciliation_correction_snapshot " +
                        "WHERE successor_link_id = '$successorLinkId' AND successor_posting_id = '${newPostings[1]}' " +
                        "AND result_state = 'CHECKED' AND normalized_amount_minor = 10000 " +
                        "AND successor_source_occurred_at = '${P705Fixture.marchStatistics}'",
                ),
            )
            // No truncation: both 2-leg sets, both links, one receipt and one claim survive.
            assertEquals(4L, harness.ledgerQueryCount("SELECT count(*) FROM posting"))
            assertEquals(2L, harness.ledgerQueryCount("SELECT count(*) FROM evidence_link"))
            assertEquals(2L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_request"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_receipt"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
        }
    }

    /**
     * Post-CAS internal failure: the deferred successor's projection cannot be materialized
     * because the evidence source lacks its amount. The correction must roll the whole commit
     * back - the appended version and postings disappear with it - leaving every boundary row
     * exactly as the seed left it.
     */
    @Test
    fun aPostCasSuccessorFailureLeavesNoBoundaryEffects() {
        P705Database.create("p705-t-j3v-postcas-").use { harness ->
            insertManualTransfer(harness, "tx-transfer-v3", destinationCreditMinor = 10_000L, feeMinor = 200L)
            seedCatalogRows(harness)
            seedCheckedChain(
                harness,
                "tx-transfer-v3",
                "tx-transfer-v3-posting-0",
                signedAmountMinor = -10_200L,
                accountId = P705Fixture.bankA,
                sourceAmountMinor = null,
            )
            val ids = TransferIds("p705-t-j3v-postcas")
            val before = journalSnapshot(harness, "tx-transfer-v3")

            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_CONSTRAINT_VIOLATION),
                correct(
                    harness,
                    ids,
                    ids.requestId(),
                    transactionId = "tx-transfer-v3",
                    destinationCreditMinor = 10_000L,
                    feeMinor = 200L,
                    feeCategoryId = takeoutFeeCategory,
                    admissionReader = admissionCatalogWithTakeoutFeeAccount(),
                ),
            )
            val after = journalSnapshot(harness, "tx-transfer-v3")
            assertEquals(before, after)
            assertEquals(1L, harness.versionCount("tx-transfer-v3"))
            assertEquals(listOf("active"), linkStates(harness, "link-v3-posting-0"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM evidence_link"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_correction_snapshot"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_receipt"))
        }
    }

    /**
     * Real boundary injection at the successor link (batch 4, ③): a test-only BEFORE
     * INSERT trigger on `evidence_link` aborts only when the inserted link's posting already
     * belongs to the CURRENT version, i.e. only after the version CAS advanced. Its other branch
     * raises a message the store deliberately does not classify as a constraint failure, so a
     * successor reached before the CAS fails this test loudly instead of passing on the same
     * rejection code. The assertions below therefore mean: the CAS ran, the successor hit a real
     * boundary, and the whole correction - version, postings, invalidation and receipts - rolled
     * back. The same fixture without the trigger is the positive control
     * (`feeCategoryChangeKeepsBothRealLegsCheckedThroughSuccessors`, which observes `Created` and
     * the successor link), so the injection is the only difference.
     */
    @Test
    fun aSuccessorInsertReachedOnlyAfterTheCasRollsTheWholeCorrectionBack() {
        P705Database.create("p705-t-j3v-cas-").use { harness ->
            insertManualTransfer(harness, "tx-transfer-v7", destinationCreditMinor = 10_000L, feeMinor = 200L)
            seedCatalogRows(harness)
            seedCheckedChain(harness, "tx-transfer-v7", "tx-transfer-v7-posting-0", signedAmountMinor = -10_200L, accountId = P705Fixture.bankA)
            val ids = TransferIds("p705-t-j3v-cas")
            val requestId = ids.requestId()
            val predecessorLinkId = "link-v7-posting-0"
            val successorLinkId = "${requestId.value}:successor:$predecessorLinkId:link"
            harness.driverExecute(
                """
                CREATE TRIGGER version_successor_after_cas_probe
                BEFORE INSERT ON evidence_link
                WHEN NEW.link_id = '$successorLinkId'
                BEGIN
                  SELECT CASE
                    WHEN EXISTS (
                      SELECT 1
                      FROM posting AS p
                      JOIN transaction_version AS v
                        ON v.ledger_id = p.ledger_id AND v.posting_set_id = p.posting_set_id
                      JOIN ledger_transaction_current_version AS c
                        ON c.ledger_id = v.ledger_id AND c.transaction_id = v.transaction_id
                       AND c.current_version_id = v.version_id
                      WHERE p.ledger_id = NEW.ledger_id AND p.posting_id = NEW.posting_id
                    )
                    THEN RAISE(ABORT, 'constraint failed: injected post-CAS successor insert')
                    ELSE RAISE(ABORT, 'successor insert reached before the version CAS')
                  END;
                END;
                """.trimIndent(),
            )

            val before = journalSnapshot(harness, "tx-transfer-v7")
            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_CONSTRAINT_VIOLATION),
                correct(
                    harness,
                    ids,
                    requestId,
                    transactionId = "tx-transfer-v7",
                    destinationCreditMinor = 10_000L,
                    feeMinor = 200L,
                    feeCategoryId = takeoutFeeCategory,
                    admissionReader = admissionCatalogWithTakeoutFeeAccount(),
                ),
            )
            // The injected boundary existed, and the rollback is total.
            assertEquals(
                1L,
                harness.ledgerQueryCount(
                    "SELECT count(*) FROM sqlite_master WHERE type = 'trigger' AND name = 'version_successor_after_cas_probe'",
                ),
            )
            assertEquals(before, journalSnapshot(harness, "tx-transfer-v7"))
            assertEquals(1L, harness.versionCount("tx-transfer-v7"))
            assertEquals("tx-transfer-v7-version-1", harness.currentVersionId("tx-transfer-v7"))
            assertEquals(3L, harness.ledgerQueryCount("SELECT count(*) FROM posting"))
            assertEquals(listOf("active"), linkStates(harness, predecessorLinkId))
            assertEquals("CHECKED", reconciliationStatus(harness, "tx-transfer-v7-posting-0"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM evidence_link"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_correction_snapshot"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_receipt"))
            assertEquals(1L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_request"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_correction_request"))
        }
    }

    /**
     * Legacy-chain negative case: an active link without its v2 confirm snapshot (no basis
     * tokens, window proof or projection authority) cannot be safely inherited. The composition
     * rejects the correction instead of silently downgrading CHECKED to MISSING.
     */
    @Test
    fun aLegacyActiveLinkWithoutSnapshotRejectsRatherThanDowngradeChecked() {
        P705Database.create("p705-t-j3v-legacy-").use { harness ->
            insertManualTransfer(harness, "tx-transfer-v4", destinationCreditMinor = 10_000L, feeMinor = 200L)
            seedCatalogRows(harness)
            // The legacy seed has no reconciliation_request_snapshot row.
            seedActiveLink(harness, "tx-transfer-v4", "tx-transfer-v4-posting-0", "link-p705-t-j3v-legacy-posting-0", "reconciliation-p705-t-j3v-legacy-posting-0")
            val ids = TransferIds("p705-t-j3v-legacy")

            assertEquals(
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_CONSTRAINT_VIOLATION),
                correct(
                    harness,
                    ids,
                    ids.requestId(),
                    transactionId = "tx-transfer-v4",
                    destinationCreditMinor = 10_000L,
                    feeMinor = 200L,
                    feeCategoryId = takeoutFeeCategory,
                    admissionReader = admissionCatalogWithTakeoutFeeAccount(),
                ),
            )
            assertEquals(1L, harness.versionCount("tx-transfer-v4"))
            assertEquals(listOf("active"), linkStates(harness, "link-p705-t-j3v-legacy-posting-0"))
            assertEquals(0L, harness.ledgerQueryCount("SELECT count(*) FROM reconciliation_correction_snapshot"))
        }
    }

    /** The second fee category / posting account that forces a posting-set rebuild. */
    private val takeoutFeeCategory = CategoryId("category-p705-takeout")
    private val takeoutFeeAccount = AccountId("expense-p705-takeout-account")

    private fun admissionCatalogWithTakeoutFeeAccount(): CatalogAdmissionReader =
        CatalogAdmissionReader {
            when (
                val result =
                    LedgerCatalog.create(
                        accounts =
                            listOf(
                                Account(P705Fixture.bankA, ledgerId, AccountKind.ASSET, P705Fixture.cny, ownedByUser = true, realAccount = true),
                                Account(P705Fixture.bankB, ledgerId, AccountKind.ASSET, P705Fixture.cny, ownedByUser = true, realAccount = true),
                                Account(P705Fixture.expenseAccount, ledgerId, AccountKind.EXPENSE, P705Fixture.cny, ownedByUser = false, realAccount = false),
                                Account(takeoutFeeAccount, ledgerId, AccountKind.EXPENSE, P705Fixture.cny, ownedByUser = false, realAccount = false),
                            ),
                        categories =
                            listOf(
                                Category(P705Fixture.foodParent, ledgerId, null, null, active = true),
                                Category(P705Fixture.food, ledgerId, P705Fixture.foodParent, P705Fixture.expenseAccount, active = true),
                                Category(takeoutFeeCategory, ledgerId, P705Fixture.foodParent, takeoutFeeAccount, active = true),
                            ),
                    )
            ) {
                is DomainResult.Success -> result.value
                is DomainResult.Failure -> error("takeout admission catalog must be valid")
            }
        }

    private fun currentPostingIds(
        harness: P705Database,
        transactionId: String,
    ): List<String> {
        val postingSetId =
            requireNotNull(
                harness.ledgerQueryTextOrNull(
                    "SELECT v.posting_set_id FROM transaction_version v " +
                        "JOIN ledger_transaction_current_version c ON c.ledger_id = v.ledger_id " +
                        "AND c.transaction_id = v.transaction_id AND c.current_version_id = v.version_id " +
                        "WHERE v.ledger_id = '${ledgerId.value}' AND v.transaction_id = '$transactionId'",
                ),
            )
        return harness.ledgerQueryTexts(
            "SELECT posting_id FROM posting WHERE ledger_id = '${ledgerId.value}' " +
                "AND posting_set_id = '$postingSetId' ORDER BY posting_index",
        )
    }

    /** One version's postings in frozen leg order, so each chain layer can be read by posting. */
    private fun postingIdsOfVersion(
        harness: P705Database,
        transactionId: String,
        versionNumber: Long,
    ): List<String> =
        harness.ledgerQueryTexts(
            "SELECT p.posting_id FROM transaction_version v " +
                "JOIN posting p ON p.ledger_id = v.ledger_id AND p.posting_set_id = v.posting_set_id " +
                "WHERE v.ledger_id = '${ledgerId.value}' AND v.transaction_id = '$transactionId' " +
                "AND v.version_number = $versionNumber ORDER BY p.posting_index",
        )

    /** The single authority row the batch-4 read resolves for one existing link. */
    private fun linkAuthority(
        harness: P705Database,
        linkId: String,
    ) = harness.database.versionCorrectionReconciliationQueries
        .versionCorrectionLinkAuthority(ledgerId.value, linkId)
        .executeAsList()
        .single()

    private fun linkStates(
        harness: P705Database,
        linkId: String,
    ): List<String> =
        harness.ledgerQueryTexts(
            "SELECT state FROM evidence_link_history WHERE ledger_id = '${ledgerId.value}' " +
                "AND link_id = '$linkId' ORDER BY sequence",
        )

    private fun linkReasons(
        harness: P705Database,
        linkId: String,
    ): List<String> =
        harness.ledgerQueryTexts(
            "SELECT reason FROM evidence_link_history WHERE ledger_id = '${ledgerId.value}' " +
                "AND link_id = '$linkId' ORDER BY sequence",
        )

    private fun linksOnPosting(
        harness: P705Database,
        postingId: String,
    ): List<String> =
        harness.ledgerQueryTexts(
            "SELECT link_id FROM evidence_link WHERE ledger_id = '${ledgerId.value}' " +
                "AND posting_id = '$postingId' ORDER BY link_id",
        )

    private fun linkResponsibility(
        harness: P705Database,
        linkId: String,
    ): String =
        requireNotNull(
            harness.ledgerQueryTextOrNull(
                "SELECT responsibility FROM evidence_link WHERE ledger_id = '${ledgerId.value}' AND link_id = '$linkId'",
            ),
        )

    private fun reconciliationStatus(
        harness: P705Database,
        postingId: String,
    ): String? =
        harness.ledgerQueryTextOrNull(
            "SELECT status FROM posting_reconciliation WHERE ledger_id = '${ledgerId.value}' AND posting_id = '$postingId'",
        )

    /**
     * One complete v2 confirm chain on a real posting: import request/source/evidence, the
     * CHECKED reconciliation row, the active link and its v2 confirm snapshot (basis tokens,
     * window proof, source time). Synthetic values only; the amounts mirror the seeded posting.
     * [sourceAmountMinor] is overridable so a post-CAS projection failure can be provoked.
     */
    private fun seedCheckedChain(
        harness: P705Database,
        transactionId: String,
        postingId: String,
        signedAmountMinor: Long,
        accountId: AccountId,
        sourceAmountMinor: Long? = kotlin.math.abs(signedAmountMinor),
    ) {
        val suffix = postingId.removePrefix("tx-transfer-")
        val direction = if (signedAmountMinor < 0L) "out" else "in"
        val responsibility = if (signedAmountMinor < 0L) "real_account_posting" else "destination_asset_posting"
        val seedRequestId = "seed-request-link-$suffix"
        val candidateId = "candidate-link-$suffix"
        val evidenceId = "evidence-link-$suffix"
        val sourceId = "source-link-$suffix"
        val importRequestId = "import-request-link-$suffix"
        val linkId = "link-$suffix"
        val rawAmountMinor = kotlin.math.abs(signedAmountMinor)
        val occurredAt = P705Fixture.marchStatistics.toString()
        val basis = "account,amount,currency,direction,occurred_at_window"

        harness.database.ledgerQueries.claimP408ReconciliationRequest(ledgerId.value, seedRequestId, "confirm_link", "seed-$linkId")
        harness.database.ledgerQueries.updateP408ReconciliationRequest("ACCEPTED", null, ledgerId.value, seedRequestId)
        harness.database.ledgerQueries.claimImportRequest(ledgerId.value, importRequestId, "confirm_candidate")
        harness.database.ledgerQueries.insertImportSourceRecord(
            ledgerId.value,
            sourceId,
            importRequestId,
            "input-ref-$linkId",
            0L,
            "ordinary_flow_source",
            "content-hash-$linkId",
            1L,
            "valid_incomplete",
            sourceAmountMinor,
            P705Fixture.cny.code,
            P705Fixture.cny.precision.toLong(),
            occurredAt,
            direction,
            null,
            "UNRESOLVED",
            "rule-$linkId",
            1L,
            occurredAt,
            // D-376 batch 1: the readable columns stay NULL for this synthetic seed.
            null,
            null,
            null,
            null,
            null,
        )
        harness.database.ledgerQueries.insertImportEvidence(ledgerId.value, evidenceId, sourceId, "source_observation", occurredAt)
        harness.database.ledgerQueries.insertP408PostingReconciliation(ledgerId.value, "reconciliation-$linkId", postingId)
        harness.database.ledgerQueries.insertP408PostingReconciliationHistory(
            ledger_id = ledgerId.value,
            reconciliation_id = "reconciliation-$linkId",
            sequence = 1L,
            status = "PENDING",
            evidence_link_id = null,
            request_id = seedRequestId,
            occurred_at = occurredAt,
        )
        harness.database.ledgerQueries.insertP408EvidenceLink(
            ledger_id = ledgerId.value,
            link_id = linkId,
            evidence_id = evidenceId,
            posting_id = postingId,
            transaction_id = transactionId,
            responsibility = responsibility,
            basis_version = 2L,
            match_basis = basis,
            candidate_id = candidateId,
            request_id = seedRequestId,
            created_at = occurredAt,
        )
        harness.database.ledgerQueries.insertP408EvidenceLinkHistory(
            ledger_id = ledgerId.value,
            link_id = linkId,
            sequence = 1L,
            state = "active",
            reason = "confirmed",
            request_id = seedRequestId,
            occurred_at = occurredAt,
        )
        harness.database.ledgerQueries.insertP408PostingReconciliationHistory(
            ledger_id = ledgerId.value,
            reconciliation_id = "reconciliation-$linkId",
            sequence = 2L,
            status = "CHECKED",
            evidence_link_id = linkId,
            request_id = seedRequestId,
            occurred_at = occurredAt,
        )
        harness.database.ledgerQueries.updateP408PostingReconciliation(
            status = "CHECKED",
            latest_sequence = 2L,
            ledger_id = ledgerId.value,
            reconciliation_id = "reconciliation-$linkId",
        )
        harness.database.ledgerQueries.insertP408ReconciliationSnapshot(
            ledger_id = ledgerId.value,
            request_id = seedRequestId,
            evidence_id = evidenceId,
            candidate_id = candidateId,
            posting_id = postingId,
            transaction_id = transactionId,
            amount_minor = rawAmountMinor,
            currency_code = P705Fixture.cny.code,
            currency_precision = P705Fixture.cny.precision.toLong(),
            direction = direction,
            account_id = accountId.value,
            responsibility = responsibility,
            basis_version = 2L,
            match_basis = basis,
            window_days = 2L,
            natural_day_distance = 0L,
            source_occurred_at = occurredAt,
            confirmed_at = occurredAt,
            human_decision = "confirm_match",
            projection_id = null,
            projection_rule_id = null,
            projection_rule_version = null,
            normalized_amount_minor = null,
            raw_amount_minor = rawAmountMinor,
            raw_currency_precision = P705Fixture.cny.precision.toLong(),
        )
    }
}
