package com.unifiedledger.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.ManualRefundCandidatesResult
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.TransactionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * D-372 batch 3/4 refund-capacity vectors, against the real JVM SQLite driver and the shipped
 * schema.
 *
 * The single relation read `selectEffectiveRefundLinks` is exercised through every product owner:
 * the manual refund receipt, the legacy credit confirmation (decision snapshot original +
 * confirmation of the same request), the C1 route confirmation (the route revision the
 * snapshot's `route_sequence` actually points at) and the batch-4 route replacement (the accepted
 * `route_replace` command chain). Coverage: the four sources summing into one capacity, a voided
 * refund releasing its share, an unsuccessful replacement command contributing nothing, a route
 * revision that the confirmation did not point at being ignored, currency/precision disagreement
 * and `Long` overflow failing closed, and a malformed (non-REFUND_RECEIPT) linked refund never
 * being read as zero — neither by the read API nor by the manual candidate page, which drops that
 * original instead.
 */
class D372EffectiveRefundCapacityTest {
    @Test
    fun theFourProductSourcesSumIntoOneCapacity() {
        RefundCapacityWorld.inMemory().use { world ->
            world.seedCatalog()
            world.seedOriginal(REFUND_CAPACITY_ORIGINAL, 100_00L)
            world.seedManualReceipt(manualRefund = "refund-manual", amountMinor = 100L)
            world.seedCreditConfirmation(candidate = "candidate-credit", refund = "refund-credit", amountMinor = 50L)
            world.seedRouteConfirmation(
                candidate = "candidate-route",
                request = "request-route",
                confirmRequest = "request-route-confirm",
                routeSequence = 1L,
                confirmationSequence = 1L,
                refund = "refund-route",
                amountMinor = 25L,
            )
            world.seedRouteReplacementRefund(refund = "refund-replacement", amountMinor = 25L)

            val linked = world.refunds.linkedRefunds(LedgerId(REFUND_CAPACITY_LEDGER), TransactionId(REFUND_CAPACITY_ORIGINAL))
            val links = assertIs<EffectiveRefundLinksResult.Links>(linked).links
            assertEquals(
                setOf(
                    EffectiveRefundSource.MANUAL_RECEIPT,
                    EffectiveRefundSource.CREDIT_CONFIRMATION,
                    EffectiveRefundSource.ROUTE_CONFIRMATION,
                    EffectiveRefundSource.ROUTE_REPLACEMENT,
                ),
                links.map { it.source }.toSet(),
            )
            assertEquals(4, links.size)
            assertEquals(200L, world.refundedTotal(REFUND_CAPACITY_ORIGINAL, REFUND_CAPACITY_CNY))
            assertEquals(
                100_00L - 200L,
                assertIs<EffectiveRefundCapacityResult.Available>(
                    world.refunds.remainingCapacity(
                        LedgerId(REFUND_CAPACITY_LEDGER),
                        TransactionId(REFUND_CAPACITY_ORIGINAL),
                        Money.ofMinor(100_00L, REFUND_CAPACITY_CNY),
                    ),
                ).remaining.minorUnits,
            )
            val exceeded =
                assertIs<EffectiveRefundCapacityResult.Exceeded>(
                    world.refunds.remainingCapacity(
                        LedgerId(REFUND_CAPACITY_LEDGER),
                        TransactionId(REFUND_CAPACITY_ORIGINAL),
                        Money.ofMinor(150L, REFUND_CAPACITY_CNY),
                    ),
                )
            assertEquals(50L, exceeded.overage.minorUnits)
        }
    }

    @Test
    fun aRouteReplacementRefundCountsAndItsVoidReleasesCapacity() {
        RefundCapacityWorld.inMemory().use { world ->
            world.seedCatalog()
            world.seedOriginal(REFUND_CAPACITY_ORIGINAL, 100_00L)
            world.seedRouteReplacementRefund(refund = "refund-replacement", amountMinor = 3_000L)

            val links =
                assertIs<EffectiveRefundLinksResult.Links>(
                    world.refunds.linkedRefunds(LedgerId(REFUND_CAPACITY_LEDGER), TransactionId(REFUND_CAPACITY_ORIGINAL)),
                ).links
            assertEquals(
                listOf(EffectiveRefundSource.ROUTE_REPLACEMENT to "refund-replacement"),
                links.map { it.source to it.refundTransactionId.value },
            )
            assertEquals(3_000L, world.refundedTotal(REFUND_CAPACITY_ORIGINAL, REFUND_CAPACITY_CNY))
            assertEquals(
                100_00L - 3_000L,
                assertIs<EffectiveRefundCapacityResult.Available>(
                    world.refunds.remainingCapacity(
                        LedgerId(REFUND_CAPACITY_LEDGER),
                        TransactionId(REFUND_CAPACITY_ORIGINAL),
                        Money.ofMinor(100_00L, REFUND_CAPACITY_CNY),
                    ),
                ).remaining.minorUnits,
            )

            // Logical void: the refund transaction stops being effective, so the replacement
            // relation drops out and its share returns to the original.
            world.seedVoid("refund-replacement")
            assertEquals(
                emptyList(),
                assertIs<EffectiveRefundLinksResult.Links>(
                    world.refunds.linkedRefunds(LedgerId(REFUND_CAPACITY_LEDGER), TransactionId(REFUND_CAPACITY_ORIGINAL)),
                ).links,
            )
            assertEquals(0L, world.refundedTotal(REFUND_CAPACITY_ORIGINAL, REFUND_CAPACITY_CNY))
            assertEquals(
                100_00L,
                assertIs<EffectiveRefundCapacityResult.Available>(
                    world.refunds.remainingCapacity(
                        LedgerId(REFUND_CAPACITY_LEDGER),
                        TransactionId(REFUND_CAPACITY_ORIGINAL),
                        Money.ofMinor(100_00L, REFUND_CAPACITY_CNY),
                    ),
                ).remaining.minorUnits,
            )
        }
    }

    @Test
    fun anUnsuccessfulRouteReplacementCountsNothing() {
        RefundCapacityWorld.inMemory().use { world ->
            world.seedCatalog()
            world.seedOriginal(REFUND_CAPACITY_ORIGINAL, 100_00L)
            // Each variant breaks exactly one link of the successful command chain: an attempt
            // whose writes rolled back leaves no receipt; a rejected item result never passes the
            // accepted predicate; a revision written under another request cannot be claimed by
            // the command; a non-route_replace command kind, and a creation confirmation naming a
            // different transaction, both fail their identity joins.
            world.seedRouteReplacementRefund(
                refund = "refund-rolled-back",
                amountMinor = 1_000L,
                commandRequest = "request-replace-rolled-back",
                insertReceipt = false,
            )
            world.seedRouteReplacementRefund(
                refund = "refund-rejected",
                amountMinor = 1_000L,
                commandRequest = "request-replace-rejected",
                resultKind = "rejected",
            )
            world.seedRouteReplacementRefund(
                refund = "refund-other-request",
                amountMinor = 1_000L,
                commandRequest = "request-replace-committed",
                routeRequest = "request-later-unconfirmed-revision",
            )
            world.seedRouteReplacementRefund(
                refund = "refund-undo-command",
                amountMinor = 1_000L,
                commandRequest = "request-undo",
                commandKind = "session_undo",
            )
            world.seedRouteReplacementRefund(
                refund = "refund-wrong-confirmation",
                amountMinor = 1_000L,
                commandRequest = "request-replace-wrong-confirmation",
                confirmationTransaction = "tx-some-other-transaction",
            )
            assertEquals(
                emptyList(),
                assertIs<EffectiveRefundLinksResult.Links>(
                    world.refunds.linkedRefunds(LedgerId(REFUND_CAPACITY_LEDGER), TransactionId(REFUND_CAPACITY_ORIGINAL)),
                ).links,
            )
            assertEquals(0L, world.refundedTotal(REFUND_CAPACITY_ORIGINAL, REFUND_CAPACITY_CNY))

            // The same rows count only after the chain is complete and successful.
            world.seedRouteReplacementRefund(
                refund = "refund-success",
                amountMinor = 2_500L,
                commandRequest = "request-replace-success",
            )
            assertEquals(2_500L, world.refundedTotal(REFUND_CAPACITY_ORIGINAL, REFUND_CAPACITY_CNY))
        }
    }

    @Test
    fun aVoidedRefundReleasesItsCapacityAgain() {
        RefundCapacityWorld.inMemory().use { world ->
            world.seedCatalog()
            world.seedOriginal(REFUND_CAPACITY_ORIGINAL, 100_00L)
            world.seedManualReceipt(manualRefund = "refund-manual", amountMinor = 100L)
            world.seedCreditConfirmation(candidate = "candidate-credit", refund = "refund-credit", amountMinor = 50L)
            assertEquals(150L, world.refundedTotal(REFUND_CAPACITY_ORIGINAL, REFUND_CAPACITY_CNY))

            world.seedVoid("refund-manual")
            val links =
                assertIs<EffectiveRefundLinksResult.Links>(world.refunds.linkedRefunds(LedgerId(REFUND_CAPACITY_LEDGER), TransactionId(REFUND_CAPACITY_ORIGINAL))).links
            assertEquals(listOf("refund-credit"), links.map { it.refundTransactionId.value })
            assertEquals(50L, world.refundedTotal(REFUND_CAPACITY_ORIGINAL, REFUND_CAPACITY_CNY))
        }
    }

    @Test
    fun aRouteRevisionTheConfirmationDidNotPointAtIsIgnored() {
        RefundCapacityWorld.inMemory().use { world ->
            world.seedCatalog()
            world.seedOriginal(REFUND_CAPACITY_ORIGINAL, 100_00L)
            // The confirmation snapshot names route sequence 1; a later revision 2 exists without a
            // confirmation of its own, so only the confirmed relation may count.
            world.seedRouteConfirmation(
                candidate = "candidate-route",
                request = "request-route-1",
                confirmRequest = "request-route-1-confirm",
                routeSequence = 1L,
                confirmationSequence = 1L,
                refund = "refund-route-1",
                amountMinor = 25L,
            )
            world.seedRouteRevisionOnly(
                candidate = "candidate-route",
                request = "request-route-2",
                routeSequence = 2L,
                original = REFUND_CAPACITY_ORIGINAL,
            )
            assertEquals(25L, world.refundedTotal(REFUND_CAPACITY_ORIGINAL, REFUND_CAPACITY_CNY))
        }
    }

    @Test
    fun currencyAndPrecisionDisagreementRejectTheTotal() {
        RefundCapacityWorld.inMemory().use { world ->
            world.seedCatalog()
            world.seedOriginal(REFUND_CAPACITY_ORIGINAL, 100_00L)
            world.seedRouteRefund(amountMinor = 100L, refund = "refund-usd", currencyCode = "USD", precision = 2)
            assertEquals(
                EffectiveRefundFailureCode.CURRENCY_MISMATCH,
                world.refundedTotalRejection(REFUND_CAPACITY_ORIGINAL, REFUND_CAPACITY_CNY),
            )

            RefundCapacityWorld.inMemory().use { precisionWorld ->
                precisionWorld.seedCatalog()
                precisionWorld.seedOriginal(REFUND_CAPACITY_ORIGINAL, 100_00L)
                precisionWorld.seedRouteRefund(amountMinor = 100L, refund = "refund-precision", precision = 0)
                assertEquals(
                    EffectiveRefundFailureCode.PRECISION_MISMATCH,
                    precisionWorld.refundedTotalRejection(REFUND_CAPACITY_ORIGINAL, REFUND_CAPACITY_CNY),
                )
            }
        }
    }

    @Test
    fun anOverflowingTotalRejectsInsteadOfWrapping() {
        RefundCapacityWorld.inMemory().use { world ->
            world.seedCatalog()
            world.seedOriginal(REFUND_CAPACITY_ORIGINAL, Long.MAX_VALUE)
            world.seedRouteRefund(amountMinor = Long.MAX_VALUE, refund = "refund-max")
            world.seedRouteRefund(amountMinor = 1L, refund = "refund-one")
            assertEquals(
                EffectiveRefundFailureCode.AMOUNT_OVERFLOW,
                world.refundedTotalRejection(REFUND_CAPACITY_ORIGINAL, REFUND_CAPACITY_CNY),
            )
        }
    }

    @Test
    fun aMalformedLinkedRefundFailsClosedAndDropsTheManualCandidate() {
        RefundCapacityWorld.inMemory().use { world ->
            world.seedCatalog()
            world.seedOriginal(REFUND_CAPACITY_ORIGINAL, 100_00L)
            // A manual receipt whose refund transaction is a generic INCOME: the receipt proves a
            // relation but the transaction is not a canonical REFUND_RECEIPT, so the relation is
            // malformed. It must never be read as zero refunds.
            world.seedManualReceipt(
                manualRefund = "refund-malformed",
                amountMinor = 100L,
                canonicalKind = "INCOME",
            )
            assertEquals(
                EffectiveRefundFailureCode.MALFORMED_LINK,
                assertIs<EffectiveRefundLinksResult.Rejected>(
                    world.refunds.linkedRefunds(LedgerId(REFUND_CAPACITY_LEDGER), TransactionId(REFUND_CAPACITY_ORIGINAL)),
                ).code,
            )
            assertEquals(
                EffectiveRefundFailureCode.MALFORMED_LINK,
                world.refundedTotalRejection(REFUND_CAPACITY_ORIGINAL, REFUND_CAPACITY_CNY),
            )

            val page =
                assertIs<ManualRefundCandidatesResult.Loaded>(
                    SqlDelightManualRefundCandidatesReadAdapter(world.database)
                        .readPage(LedgerId(REFUND_CAPACITY_LEDGER), pageSize = 50, pageOffset = 0),
                )
            assertTrue(page.candidates.isEmpty(), "a malformed relation must not surface as zero refunds")
        }
    }

    @Test
    fun aPartiallyRefundedOriginalKeepsOnlyItsProvenRemaining() {
        RefundCapacityWorld.inMemory().use { world ->
            world.seedCatalog()
            world.seedOriginal(REFUND_CAPACITY_ORIGINAL, 100_00L)
            world.seedManualReceipt(manualRefund = "refund-manual", amountMinor = 250L)
            val page =
                assertIs<ManualRefundCandidatesResult.Loaded>(
                    SqlDelightManualRefundCandidatesReadAdapter(world.database)
                        .readPage(LedgerId(REFUND_CAPACITY_LEDGER), pageSize = 50, pageOffset = 0),
                )
            assertEquals(1, page.candidates.size)
            val candidate = page.candidates.single()
            assertEquals(100_00L - 250L, candidate.remaining.minorUnits)
            assertEquals(100_00L, candidate.structuralCap.minorUnits)
        }
    }
}

/**
 * One in-memory database with the shipped schema, plus the relation/candidate adapters. The rows
 * are deliberately inserted without their import graph parents (this driver keeps foreign keys
 * off), so the vectors stay focused on the relation read rather than on the intake chain.
 */
private class RefundCapacityWorld(
    private val driver: JdbcSqliteDriver,
) : AutoCloseable {
    val database = LedgerDatabase(driver)
    val refunds = SqlDelightEffectiveRefunds(database)

    override fun close() {
        driver.close()
    }

    fun refundedTotal(
        original: String,
        currency: CurrencyUnit,
    ): Long =
        when (val total = refunds.refundedTotal(LedgerId(REFUND_CAPACITY_LEDGER), TransactionId(original), currency)) {
            is EffectiveRefundTotalResult.Total -> total.refundedMinorUnits
            is EffectiveRefundTotalResult.Rejected -> error("total must be provable: ${total.code}")
        }

    fun refundedTotalRejection(
        original: String,
        currency: CurrencyUnit,
    ): EffectiveRefundFailureCode =
        assertIs<EffectiveRefundTotalResult.Rejected>(
            refunds.refundedTotal(LedgerId(REFUND_CAPACITY_LEDGER), TransactionId(original), currency),
        ).code

    /** One canonical EXPENSE original with a single positive expense leg and its asset leg. */
    fun seedOriginal(
        original: String,
        amountMinor: Long,
    ) {
        insertTransaction(original, ledgerKind = "EXPENSE", canonicalKind = null)
        insertVersionAndPostings(
            transaction = original,
            version = "version-$original",
            postingSet = "ps-$original",
            occurredAt = "2026-01-10T02:00:00Z",
            positiveAccount = EXPENSE_ACCOUNT,
            amountMinor = amountMinor,
            currencyCode = REFUND_CAPACITY_CNY.code,
            precision = REFUND_CAPACITY_CNY.precision,
            negativeAccount = ASSET_ACCOUNT,
        )
    }

    fun seedManualReceipt(
        manualRefund: String,
        amountMinor: Long,
        canonicalKind: String = "REFUND_RECEIPT",
    ) {
        ensureRefundTransaction(manualRefund, amountMinor, ASSET_ACCOUNT, REFUND_CAPACITY_CNY.code, REFUND_CAPACITY_CNY.precision, canonicalKind)
        insertManualReceipt(
            request = "request-$manualRefund",
            relationship = "relationship-$manualRefund",
            refund = manualRefund,
            amountMinor = amountMinor,
            currencyCode = REFUND_CAPACITY_CNY.code,
            precision = REFUND_CAPACITY_CNY.precision,
            destination = ASSET_ACCOUNT,
        )
    }

    /** A legacy credit confirmation: snapshot original + confirmation of the same request. */
    fun seedCreditConfirmation(
        candidate: String,
        refund: String,
        amountMinor: Long,
    ) {
        ensureRefundTransaction(refund, amountMinor, LIABILITY_ACCOUNT, REFUND_CAPACITY_CNY.code, REFUND_CAPACITY_CNY.precision, "REFUND_RECEIPT")
        executeSql(
            "INSERT INTO import_candidate_payment_profile(ledger_id, candidate_id, variant, asset_leg_kind_token, credit_leg_kind_token) " +
                "VALUES ('$REFUND_CAPACITY_LEDGER', '$candidate', 'credit_expense_refund', NULL, 'credit')",
        )
        executeSql(
            "INSERT INTO import_candidate_decision_snapshot(ledger_id, request_id, decision, candidate_id, expected_content_hash, " +
                "category_id, funding_account_id, from_account_id, to_account_id, credit_liability_account_id, asset_account_id, " +
                "original_transaction_id, asset_leg_minor, credit_leg_minor, explicit_confirmed_at, route_sequence) " +
                "VALUES ('$REFUND_CAPACITY_LEDGER', 'request-$candidate', 'confirm', '$candidate', 'hash-$candidate', '$LEAF', NULL, NULL, NULL, " +
                "'$LIABILITY_ACCOUNT', NULL, '$REFUND_CAPACITY_ORIGINAL', NULL, NULL, '2026-02-02T02:00:05Z', 0)",
        )
        executeSql(
            "INSERT INTO import_confirmation(ledger_id, confirmation_id, request_id, candidate_id, status_id, transaction_id, operation_class, confirmed_at) " +
                "VALUES ('$REFUND_CAPACITY_LEDGER', 'confirmation-$candidate', 'request-$candidate', '$candidate', 'status-$candidate', '$refund', 'creation', '2026-02-02T02:00:05Z')",
        )
    }

    /** The D-372 C1 route: appended under its own request, confirmed later under another. */
    fun seedRouteConfirmation(
        candidate: String,
        request: String,
        confirmRequest: String,
        routeSequence: Long,
        confirmationSequence: Long,
        refund: String,
        amountMinor: Long,
    ) {
        ensureRefundTransaction(refund, amountMinor, ASSET_ACCOUNT, REFUND_CAPACITY_CNY.code, REFUND_CAPACITY_CNY.precision, "REFUND_RECEIPT")
        executeSql(
            "INSERT INTO import_candidate_decision_snapshot(ledger_id, request_id, decision, candidate_id, expected_content_hash, " +
                "category_id, funding_account_id, from_account_id, to_account_id, credit_liability_account_id, asset_account_id, " +
                "original_transaction_id, asset_leg_minor, credit_leg_minor, explicit_confirmed_at, route_sequence) " +
                "VALUES ('$REFUND_CAPACITY_LEDGER', '$confirmRequest', 'confirm', '$candidate', 'hash-$candidate', '$LEAF', '$ASSET_ACCOUNT', NULL, NULL, " +
                "NULL, NULL, NULL, NULL, NULL, '2026-02-03T02:00:05Z', $confirmationSequence)",
        )
        val previousSequenceSql = if (routeSequence == 1L) "NULL" else (routeSequence - 1).toString()
        executeSql(
            "INSERT INTO import_candidate_route_revision(ledger_id, candidate_id, sequence, request_id, previous_sequence, route_kind, " +
                "expected_content_hash, category_id, funding_account_id, from_account_id, to_account_id, original_transaction_id, " +
                "review_flags, created_at) VALUES ('$REFUND_CAPACITY_LEDGER', '$candidate', $routeSequence, '$request', " +
                "$previousSequenceSql, 'refund_receipt', 'hash-$candidate', NULL, " +
                "'$ASSET_ACCOUNT', NULL, NULL, '$REFUND_CAPACITY_ORIGINAL', NULL, '2026-02-03T02:00:00Z')",
        )
        executeSql(
            "INSERT INTO import_confirmation(ledger_id, confirmation_id, request_id, candidate_id, status_id, transaction_id, operation_class, confirmed_at) " +
                "VALUES ('$REFUND_CAPACITY_LEDGER', 'confirmation-$confirmRequest', '$confirmRequest', '$candidate', 'status-$confirmRequest', '$refund', 'creation', '2026-02-03T02:00:05Z')",
        )
    }

    fun seedRouteRevisionOnly(
        candidate: String,
        request: String,
        routeSequence: Long,
        original: String,
    ) {
        val previousSequenceSql = if (routeSequence == 1L) "NULL" else (routeSequence - 1).toString()
        executeSql(
            "INSERT INTO import_candidate_route_revision(ledger_id, candidate_id, sequence, request_id, previous_sequence, route_kind, " +
                "expected_content_hash, category_id, funding_account_id, from_account_id, to_account_id, original_transaction_id, " +
                "review_flags, created_at) VALUES ('$REFUND_CAPACITY_LEDGER', '$candidate', $routeSequence, '$request', " +
                "$previousSequenceSql, " +
                "'refund_receipt', 'hash-$candidate', NULL, '$ASSET_ACCOUNT', NULL, NULL, '$original', NULL, '2026-02-03T02:00:00Z')",
        )
    }

    /**
     * One batch-4 `route_replace` command chain, exactly as the product writer materializes it:
     * command request -> accepted receipt -> frozen item -> accepted item result -> the revision
     * appended under the command's own request -> the creation confirmation of the same candidate
     * naming the same transaction. A vector can break one default to prove that an unfinished,
     * rejected or unrelated attempt contributes nothing to the relation.
     */
    fun seedRouteReplacementRefund(
        refund: String,
        amountMinor: Long,
        candidate: String = "candidate-replacement-$refund",
        commandRequest: String = "request-replace-$refund",
        original: String = REFUND_CAPACITY_ORIGINAL,
        routeSequence: Long = 2L,
        previousRouteSequence: Long = 1L,
        resultKind: String = "accepted",
        commandKind: String = "route_replace",
        insertReceipt: Boolean = true,
        routeRequest: String = commandRequest,
        confirmationTransaction: String? = refund,
    ) {
        ensureRefundTransaction(refund, amountMinor, ASSET_ACCOUNT, REFUND_CAPACITY_CNY.code, REFUND_CAPACITY_CNY.precision, "REFUND_RECEIPT")
        executeSql(
            "INSERT INTO import_command_request(ledger_id, request_id, kind, scope_id, request_fingerprint, created_at) " +
                "VALUES ('$REFUND_CAPACITY_LEDGER', '$commandRequest', '$commandKind', '$candidate', " +
                "'fingerprint-$commandRequest', '2026-02-04T02:00:00Z')",
        )
        if (insertReceipt) {
            executeSql(
                "INSERT INTO import_command_receipt(ledger_id, request_id, outcome, created_at) " +
                    "VALUES ('$REFUND_CAPACITY_LEDGER', '$commandRequest', 'accepted', '2026-02-04T02:00:01Z')",
            )
        }
        executeSql(
            "INSERT INTO import_command_item(ledger_id, request_id, item_index, member_request_id, candidate_id, transaction_id, " +
                "expected_route_sequence, expected_content_hash, expected_current_version_id, expected_void_sequence) " +
                "VALUES ('$REFUND_CAPACITY_LEDGER', '$commandRequest', 0, 'request-creation-$candidate', '$candidate', " +
                "'$refund', $previousRouteSequence, 'hash-$candidate', 'version-$refund', NULL)",
        )
        executeSql(
            "INSERT INTO import_command_item_result(ledger_id, request_id, item_index, result_kind, diagnostic_code, " +
                "member_receipt_request_id, transaction_id) VALUES ('$REFUND_CAPACITY_LEDGER', '$commandRequest', 0, " +
                "'$resultKind', NULL, 'request-creation-$candidate', '$refund')",
        )
        executeSql(
            "INSERT INTO import_candidate_route_revision(ledger_id, candidate_id, sequence, request_id, previous_sequence, route_kind, " +
                "expected_content_hash, category_id, funding_account_id, from_account_id, to_account_id, original_transaction_id, " +
                "review_flags, created_at) VALUES ('$REFUND_CAPACITY_LEDGER', '$candidate', $routeSequence, '$routeRequest', " +
                "$previousRouteSequence, 'refund_receipt', 'hash-$candidate', NULL, '$ASSET_ACCOUNT', NULL, NULL, '$original', " +
                "NULL, '2026-02-04T02:00:00Z')",
        )
        if (confirmationTransaction != null) {
            executeSql(
                "INSERT INTO import_confirmation(ledger_id, confirmation_id, request_id, candidate_id, status_id, transaction_id, " +
                    "operation_class, confirmed_at) VALUES ('$REFUND_CAPACITY_LEDGER', 'confirmation-$candidate', " +
                    "'request-creation-$candidate', '$candidate', 'status-$candidate', '$confirmationTransaction', 'creation', " +
                    "'2026-02-04T02:00:05Z')",
            )
        }
    }

    /** A route-confirmed refund whose own leg shape is what the vector needs. */
    fun seedRouteRefund(
        amountMinor: Long,
        refund: String,
        currencyCode: String = REFUND_CAPACITY_CNY.code,
        precision: Int = REFUND_CAPACITY_CNY.precision,
    ) {
        ensureRefundTransaction(refund, amountMinor, ASSET_ACCOUNT, currencyCode, precision, "REFUND_RECEIPT")
        seedRouteRevisionOnly(
            candidate = "candidate-route-$refund",
            request = "request-route-$refund",
            routeSequence = 1L,
            original = REFUND_CAPACITY_ORIGINAL,
        )
        // The confirmation is what binds the relation; the snapshot points at the revision
        // sequence, while the append request and the confirmation request stay different (the
        // product appends the route first and confirms later).
        executeSql(
            "INSERT INTO import_candidate_decision_snapshot(ledger_id, request_id, decision, candidate_id, expected_content_hash, " +
                "category_id, funding_account_id, from_account_id, to_account_id, credit_liability_account_id, asset_account_id, " +
                "original_transaction_id, asset_leg_minor, credit_leg_minor, explicit_confirmed_at, route_sequence) " +
                "VALUES ('$REFUND_CAPACITY_LEDGER', 'request-confirm-$refund', 'confirm', 'candidate-route-$refund', 'hash-$refund', '$LEAF', " +
                "'$ASSET_ACCOUNT', NULL, NULL, NULL, NULL, NULL, NULL, NULL, '2026-02-03T02:00:05Z', 1)",
        )
        executeSql(
            "INSERT INTO import_confirmation(ledger_id, confirmation_id, request_id, candidate_id, status_id, transaction_id, operation_class, confirmed_at) " +
                "VALUES ('$REFUND_CAPACITY_LEDGER', 'confirmation-$refund', 'request-confirm-$refund', 'candidate-route-$refund', 'status-$refund', '$refund', 'creation', '2026-02-03T02:00:05Z')",
        )
    }

    fun seedVoid(transaction: String) {
        executeSql(
            "INSERT INTO transaction_void_fact(ledger_id, transaction_id, sequence, fact_id, fact_kind, reason_code, reason_note, request_id, confirmation_id, created_at) " +
                "VALUES ('$REFUND_CAPACITY_LEDGER', '$transaction', 1, 'fact-$transaction', 'void', 'mis_entered', NULL, 'void-request-$transaction', 'void-confirmation-$transaction', '2026-03-01T00:00:00Z')",
        )
    }

    /** Catalog rows the manual candidate SQL needs (one active secondary EXPENSE category). */
    fun seedCatalog() {
        executeSql("INSERT INTO catalog_version VALUES ('$REFUND_CAPACITY_LEDGER', 1)")
        executeSql(
            "INSERT INTO catalog_account VALUES ('$REFUND_CAPACITY_LEDGER', '$ASSET_ACCOUNT', 'asset', 'ASSET', 'CNY', 2, 1, 1, NULL, 0, 1)",
        )
        executeSql(
            "INSERT INTO catalog_account VALUES ('$REFUND_CAPACITY_LEDGER', '$EXPENSE_ACCOUNT', 'expense', 'EXPENSE', 'CNY', 2, 0, 0, NULL, 1, 1)",
        )
        executeSql(
            "INSERT INTO catalog_account VALUES ('$REFUND_CAPACITY_LEDGER', '$LIABILITY_ACCOUNT', 'credit', 'LIABILITY', 'CNY', 2, 1, 1, NULL, 0, 1)",
        )
        executeSql("INSERT INTO catalog_category VALUES ('$REFUND_CAPACITY_LEDGER', '$ROOT', 'EXPENSE', NULL, NULL, 1)")
        executeSql(
            "INSERT INTO catalog_category VALUES ('$REFUND_CAPACITY_LEDGER', '$LEAF', 'EXPENSE', '$ROOT', '$EXPENSE_ACCOUNT', 1)",
        )
    }

    private fun insertTransaction(
        transaction: String,
        ledgerKind: String,
        canonicalKind: String?,
    ) {
        executeSql(
            "INSERT INTO ledger_transaction(transaction_id, ledger_id, kind, canonical_kind) VALUES " +
                "('$transaction', '$REFUND_CAPACITY_LEDGER', '$ledgerKind', ${canonicalKind?.let { "'$it'" } ?: "NULL"})",
        )
    }

    private fun ensureRefundTransaction(
        refund: String,
        amountMinor: Long,
        positiveAccount: String,
        currencyCode: String,
        precision: Int,
        canonicalKind: String,
    ) {
        insertTransaction(refund, ledgerKind = "EXPENSE", canonicalKind = canonicalKind)
        insertVersionAndPostings(
            transaction = refund,
            version = "version-$refund",
            postingSet = "ps-$refund",
            occurredAt = "2026-02-02T02:00:00Z",
            positiveAccount = positiveAccount,
            amountMinor = amountMinor,
            currencyCode = currencyCode,
            precision = precision,
            negativeAccount = EXPENSE_ACCOUNT,
        )
    }

    private fun insertVersionAndPostings(
        transaction: String,
        version: String,
        postingSet: String,
        occurredAt: String,
        positiveAccount: String,
        amountMinor: Long,
        currencyCode: String,
        precision: Int,
        negativeAccount: String,
    ) {
        executeSql("INSERT INTO posting_set VALUES ('$postingSet', '$REFUND_CAPACITY_LEDGER')")
        executeSql(
            "INSERT INTO transaction_version(version_id, transaction_id, ledger_id, version_number, posting_set_id, occurred_at, " +
                "statistics_at, effective_at, note) VALUES ('$version', '$transaction', '$REFUND_CAPACITY_LEDGER', 1, '$postingSet', '$occurredAt', " +
                "'$occurredAt', '$occurredAt', NULL)",
        )
        executeSql(
            "INSERT INTO ledger_transaction_current_version VALUES ('$transaction', '$REFUND_CAPACITY_LEDGER', '$version')",
        )
        executeSql(
            "INSERT INTO posting VALUES ('$postingSet-0', '$postingSet', '$REFUND_CAPACITY_LEDGER', 0, '$positiveAccount', $amountMinor, " +
                "'$currencyCode', $precision)",
        )
        executeSql(
            "INSERT INTO posting VALUES ('$postingSet-1', '$postingSet', '$REFUND_CAPACITY_LEDGER', 1, '$negativeAccount', ${-amountMinor}, " +
                "'$currencyCode', $precision)",
        )
    }

    private fun insertManualReceipt(
        request: String,
        relationship: String,
        refund: String,
        amountMinor: Long,
        currencyCode: String,
        precision: Int,
        destination: String,
    ) {
        executeSql(
            "INSERT INTO manual_refund_receipt(ledger_id, relationship_id, request_id, request_fingerprint, " +
                "original_transaction_id, refund_transaction_id, amount_minor, currency_code, currency_precision, " +
                "destination_account_id, category_id, arrived_at, confirmed_at, created_at, confirmation_marker) VALUES " +
                "('$REFUND_CAPACITY_LEDGER', '$relationship', '$request', 'fingerprint-$request', '$REFUND_CAPACITY_ORIGINAL', '$refund', $amountMinor, " +
                "'$currencyCode', $precision, '$destination', '$LEAF', '2026-02-02T02:00:00Z', '2026-02-02T02:00:05Z', " +
                "'2026-02-02T02:00:05Z', 'explicit_manual_confirm')",
        )
    }

    private fun executeSql(sql: String) {
        driver.execute(null, sql, 0)
    }

    companion object {
        fun inMemory(): RefundCapacityWorld {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
            LedgerDatabase.Schema.create(driver)
            return RefundCapacityWorld(driver)
        }
    }
}

private const val REFUND_CAPACITY_LEDGER = "ledger-d372-refund-capacity"
private const val REFUND_CAPACITY_ORIGINAL = "tx-refund-original"
private const val ASSET_ACCOUNT = "account-refund-asset"
private const val EXPENSE_ACCOUNT = "account-refund-expense"
private const val LIABILITY_ACCOUNT = "account-refund-credit"
private const val ROOT = "category-refund-root"
private const val LEAF = "category-refund-leaf"
private const val CNY_CODE = "CNY"
private const val CNY_PRECISION = 2
private val REFUND_CAPACITY_CNY = CurrencyUnit(CNY_CODE, CNY_PRECISION)
