package com.unifiedledger.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.unifiedledger.application.CatalogAdmissionReader
import com.unifiedledger.application.ConfirmationId
import com.unifiedledger.application.CorrectTransactionVersionIdSource
import com.unifiedledger.application.CorrectTransactionVersionIds
import com.unifiedledger.application.CorrectTransactionVersionResult
import com.unifiedledger.application.ExecuteCorrectTransactionVersion
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ExplicitlyConfirmedTransactionCorrection
import com.unifiedledger.application.RequestId
import com.unifiedledger.data.createAndroidLedgerDatabase
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.Category
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.PostingSetId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.Instant

/**
 * Batch-4 first-slice device evidence: the D-113 invalidation composition is live on the
 * platform-configured correction commit port (D-228 J3 candidate (a)).
 *
 * The production handle factory [createAndroidLedgerDatabase] - the same call `App.kt` wires - is
 * what drives this test, so the port is the platform-configured one: it shares the handle's one
 * connection and reaches the D-113 store through its own platform factory without re-issuing the
 * JDBC `configureSqliteConnection` PRAGMAs (the Android `executeForChangedRowCount` path rejects
 * the row-returning `busy_timeout` statement; a successful open plus commit is the proof).
 *
 * The fixture is an anonymous manual `ACCOUNT_TRANSFER` whose two real-account legs carry active
 * evidence links and CHECKED reconciliation rows - the matched shape a product writer does not
 * produce yet. The correction changes the destination credit through the real claim-first use
 * case, so both principal legs are replaced. The assertions pin the batch-4 requirement: the
 * version CAS advances AND the changed legs' old matches are invalidated inside the same commit,
 * while the version and reconciliation histories are retained (never deleted or rewritten).
 * All ids, amounts and instants are synthetic.
 */
@RunWith(AndroidJUnit4::class)
class P408CorrectionCompositionInstrumentedTest {
    private val ledgerId = LedgerId("ledger-p408-composition")
    private val cny = CurrencyUnit("CNY", 2)
    private val bankA = AccountId("asset-p408-bank-a")
    private val bankB = AccountId("asset-p408-bank-b")
    private val expenseAccount = AccountId("expense-p408-fee-account")
    private val foodParent = CategoryId("category-p408-food-parent")
    private val food = CategoryId("category-p408-food")
    private val statisticsAt: Instant = Instant.parse("2026-03-05T02:00:00Z")
    private val createdDatabases = mutableListOf<String>()

    @After
    fun cleanUpTestDatabases() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (name in createdDatabases) {
            // Test-created files only; deleteDatabase also removes -wal/-shm companions.
            context.deleteDatabase(name)
        }
        createdDatabases.clear()
    }

    @Test
    fun productionHandleInvalidatesTheOldMatchWhenAFundingLegChanges() {
        val databaseName = "p408-composition.db"
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        // A left-over file from a previous run must not leak rows into this fixture.
        context.deleteDatabase(databaseName)
        createdDatabases += databaseName

        createAndroidLedgerDatabase(context, databaseName).use { handle ->
            seedMatchedTransfer(handle.database)

            val result =
                ExecuteCorrectTransactionVersion(
                    handle.correctionCommitPort,
                    CorrectTransactionVersionIdSource { correctionIds() },
                    CatalogAdmissionReader { admissionCatalog() },
                ).execute(
                    ExplicitlyConfirmedTransactionCorrection(
                        ledgerId = ledgerId,
                        requestId = RequestId(CORRECTION_REQUEST_ID),
                        transactionId = TransactionId(TRANSACTION_ID),
                        expectedCurrentVersionId = TransactionVersionId(ORIGINAL_VERSION_ID),
                        note = "corrected transfer",
                        statisticsAt = statisticsAt,
                        amount = Money.ofMinor(8_000L, cny),
                        categoryId = food,
                        fundingAccountId = bankA,
                        destinationAccountId = bankB,
                        feeMinor = 200L,
                        confirmation = ExplicitManualSave,
                    ),
                )
            val receipt =
                (result as? CorrectTransactionVersionResult.Created)?.receipt
                    ?: error("expected a committed correction, got $result")

            val queries = handle.database.ledgerQueries
            // The version CAS advanced: version 2 is current, version 1 is retained untouched.
            val current = queries.selectRg06FormalTransaction(ledgerId.value, TRANSACTION_ID).executeAsOne()
            assertEquals(REPLACEMENT_VERSION_ID, current.current_version_id)
            assertEquals(receipt.versionId.value, current.current_version_id)
            val versions = queries.selectRg06FormalVersions(ledgerId.value, TRANSACTION_ID).executeAsList()
            assertEquals(listOf(1L, 2L), versions.map { it.version_number })
            assertEquals("rent", versions.first().note)
            assertEquals("corrected transfer", versions.last().note)
            // The old posting set is byte-identical; the replacement carries the derived
            // source debit (destinationCredit + fee), the new credit and the unchanged fee leg.
            assertEquals(
                listOf(-10_200L, 10_000L, 200L),
                queries.selectPostingsForSet(ledgerId.value, ORIGINAL_POSTING_SET_ID).executeAsList().map { it.amount_minor },
            )
            assertEquals(
                listOf(-8_200L, 8_000L, 200L),
                queries.selectPostingsForSet(ledgerId.value, REPLACEMENT_POSTING_SET_ID).executeAsList().map { it.amount_minor },
            )

            // Both replaced legs' old matches are invalidated in the same commit: the link keeps
            // its active row plus the invalidation history, the derived D-113 request is ACCEPTED,
            // and the posting reconciliation advances from CHECKED to MISSING.
            assertLegInvalidated(handle.database, "$TRANSACTION_ID-posting-0", SOURCE_LINK_ID, SOURCE_EVIDENCE_ID)
            assertLegInvalidated(handle.database, "$TRANSACTION_ID-posting-1", DESTINATION_LINK_ID, DESTINATION_EVIDENCE_ID)
            // Rows are retained (no delete, no rewrite): two links, still two.
            assertEquals(2L, queries.countEvidenceLinkRows().executeAsOne())
            // No successor link and no projection: this slice is invalidation-only (MISSING).
            assertEquals(0L, queries.countEvidenceProjectionRows().executeAsOne())

            for (linkId in listOf(SOURCE_LINK_ID, DESTINATION_LINK_ID)) {
                val derived =
                    queries
                        .selectP408ReconciliationRequest(ledgerId.value, "$CORRECTION_REQUEST_ID:invalidate:$linkId")
                        .executeAsOneOrNull()
                assertEquals("ACCEPTED", derived?.outcome)
            }
        }
    }

    private fun correctionIds(): CorrectTransactionVersionIds =
        CorrectTransactionVersionIds(
            confirmationId = ConfirmationId("$CORRECTION_REQUEST_ID-confirmation"),
            versionId = TransactionVersionId(REPLACEMENT_VERSION_ID),
            postingSetId = PostingSetId(REPLACEMENT_POSTING_SET_ID),
            // The transfer slice reuses categoryPostingId/fundingPostingId as its destination
            // and source legs, plus the fee leg id.
            categoryPostingId = PostingId("$TRANSACTION_ID-destination-2"),
            fundingPostingId = PostingId("$TRANSACTION_ID-source-2"),
            feePostingId = PostingId("$TRANSACTION_ID-fee-2"),
        )

    private fun assertLegInvalidated(
        database: LedgerDatabase,
        postingId: String,
        linkId: String,
        evidenceId: String,
    ) {
        val queries = database.ledgerQueries
        val linkHistory =
            queries
                .p801ReconciledLegLinkHistory(ledger_id = ledgerId.value, posting_id = postingId)
                .executeAsList()
        assertEquals(listOf("active", "invalidated"), linkHistory.map { it.state })
        assertEquals(listOf("confirmed", "posting_replaced"), linkHistory.map { it.reason })
        val reconciliation =
            queries
                .p801ReconciledLegReconciliationHistory(ledger_id = ledgerId.value, posting_id = postingId)
                .executeAsList()
        assertEquals("MISSING", reconciliation.first().current_status)
        assertEquals(listOf("PENDING", "CHECKED", "MISSING"), reconciliation.map { it.status })
        assertEquals(listOf(null, linkId, null), reconciliation.map { it.evidence_link_id })
        assertTrue(
            "the invalidated link must no longer be active: $linkId",
            queries.selectP408ActiveLinksForEvidence(ledgerId.value, evidenceId).executeAsList().isEmpty(),
        )
    }

    /**
     * One manual three-leg `ACCOUNT_TRANSFER` chain in the creation factory's frozen leg order
     * (source debit, destination credit, fee), with a CHECKED evidence link on each real leg.
     * Every row goes through the same named queries the product writers use; only the matched
     * link fixture is written directly because no product writer creates links yet.
     */
    private fun seedMatchedTransfer(database: LedgerDatabase) {
        val queries = database.ledgerQueries
        queries.insertTransaction(TRANSACTION_ID, ledgerId.value, TransactionKind.ACCOUNT_TRANSFER.name)
        queries.insertPostingSet(ORIGINAL_POSTING_SET_ID, ledgerId.value)
        queries.insertTransactionVersion(
            version_id = ORIGINAL_VERSION_ID,
            transaction_id = TRANSACTION_ID,
            ledger_id = ledgerId.value,
            version_number = 1L,
            posting_set_id = ORIGINAL_POSTING_SET_ID,
            occurred_at = statisticsAt.toString(),
            statistics_at = statisticsAt.toString(),
            effective_at = statisticsAt.toString(),
            note = "rent",
        )
        listOf(bankA to -10_200L, bankB to 10_000L, expenseAccount to 200L).forEachIndexed { index, (accountId, amount) ->
            queries.insertPosting(
                posting_id = "$TRANSACTION_ID-posting-$index",
                posting_set_id = ORIGINAL_POSTING_SET_ID,
                ledger_id = ledgerId.value,
                posting_index = index.toLong(),
                account_id = accountId.value,
                amount_minor = amount,
                currency_code = cny.code,
                currency_precision = cny.precision.toLong(),
            )
        }
        queries.insertTransactionCurrentVersion(TRANSACTION_ID, ledgerId.value, ORIGINAL_VERSION_ID)
        seedCatalogAccounts(database)
        seedActiveLink(database, "$TRANSACTION_ID-posting-0", SOURCE_LINK_ID, SOURCE_EVIDENCE_ID)
        seedActiveLink(database, "$TRANSACTION_ID-posting-1", DESTINATION_LINK_ID, DESTINATION_EVIDENCE_ID)
    }

    /**
     * The `catalog_account` rows the narrowed DP-10 gate reads inside the port: the two real
     * asset endpoints plus the fee category's hidden non-real expense posting account.
     */
    private fun seedCatalogAccounts(database: LedgerDatabase) {
        val queries = database.ledgerQueries

        fun account(
            accountId: AccountId,
            kind: String,
            realAccount: Long,
            hidden: Long,
        ) {
            queries.insertCatalogAccount(
                ledger_id = ledgerId.value,
                account_id = accountId.value,
                name = "seed-${accountId.value}",
                kind = kind,
                currency_code = cny.code,
                currency_precision = cny.precision.toLong(),
                owned_by_user = 1L,
                real_account = realAccount,
                system_role = null,
                hidden = hidden,
                active = 1L,
            )
        }

        account(bankA, "ASSET", realAccount = 1L, hidden = 0L)
        account(bankB, "ASSET", realAccount = 1L, hidden = 0L)
        account(expenseAccount, "EXPENSE", realAccount = 0L, hidden = 1L)
    }

    /**
     * One active evidence link on a posting: the import evidence chain the link's foreign keys
     * need, an `evidence_link` with active/confirmed history, and the posting's reconciliation
     * row advanced to CHECKED exactly as a confirmLink commit leaves it.
     */
    private fun seedActiveLink(
        database: LedgerDatabase,
        postingId: String,
        linkId: String,
        evidenceId: String,
    ) {
        val queries = database.ledgerQueries
        val seedRequestId = "seed-request-$linkId"
        val reconciliationId = "reconciliation-$linkId"
        val sourceId = "source-$linkId"
        val importRequestId = "import-request-$linkId"
        queries.claimP408ReconciliationRequest(ledgerId.value, seedRequestId, "confirm_link", "seed-$linkId")
        queries.updateP408ReconciliationRequest("ACCEPTED", null, ledgerId.value, seedRequestId)
        queries.claimImportRequest(ledgerId.value, importRequestId, "confirm_candidate")
        queries.insertImportSourceRecord(
            ledger_id = ledgerId.value,
            source_id = sourceId,
            owner_request_id = importRequestId,
            input_ref = "input-ref-$linkId",
            record_ordinal = 0L,
            record_kind = "ordinary_flow_source",
            content_hash = "content-hash-$linkId",
            contract_version = 1L,
            completeness = "valid_incomplete",
            amount_minor = null,
            currency_code = null,
            currency_precision = null,
            occurred_at = null,
            direction_token = null,
            status_token = null,
            funding_state = "UNRESOLVED",
            funding_rule_id = "rule-$linkId",
            funding_rule_version = 1L,
            candidate_generated_at = statisticsAt.toString(),
            // D-376 batch 1: the readable columns stay NULL for this synthetic seed.
            counterparty_text = null,
            item_text = null,
            payment_method_text = null,
            remark_text = null,
            account_link_key = null,
        )
        queries.insertImportEvidence(ledgerId.value, evidenceId, sourceId, "source_observation", statisticsAt.toString())
        queries.insertP408PostingReconciliation(ledgerId.value, reconciliationId, postingId)
        queries.insertP408PostingReconciliationHistory(
            ledger_id = ledgerId.value,
            reconciliation_id = reconciliationId,
            sequence = 1L,
            status = "PENDING",
            evidence_link_id = null,
            request_id = seedRequestId,
            occurred_at = statisticsAt.toString(),
        )
        queries.insertP408EvidenceLink(
            ledger_id = ledgerId.value,
            link_id = linkId,
            evidence_id = evidenceId,
            posting_id = postingId,
            transaction_id = TRANSACTION_ID,
            responsibility = "real_account_posting",
            basis_version = 2L,
            match_basis = "exact",
            candidate_id = "candidate-$linkId",
            request_id = seedRequestId,
            created_at = statisticsAt.toString(),
        )
        queries.insertP408EvidenceLinkHistory(
            ledger_id = ledgerId.value,
            link_id = linkId,
            sequence = 1L,
            state = "active",
            reason = "confirmed",
            request_id = seedRequestId,
            occurred_at = statisticsAt.toString(),
        )
        queries.insertP408PostingReconciliationHistory(
            ledger_id = ledgerId.value,
            reconciliation_id = reconciliationId,
            sequence = 2L,
            status = "CHECKED",
            evidence_link_id = linkId,
            request_id = seedRequestId,
            occurred_at = statisticsAt.toString(),
        )
        queries.updateP408PostingReconciliation(
            status = "CHECKED",
            latest_sequence = 2L,
            ledger_id = ledgerId.value,
            reconciliation_id = reconciliationId,
        )
    }

    /**
     * The authoritative catalog the correction use case admits through its injected reader; the
     * account rows above are the same four facts the port reads for its real-account leg set.
     */
    private fun admissionCatalog(): LedgerCatalog =
        when (
            val result =
                LedgerCatalog.create(
                    accounts =
                        listOf(
                            Account(bankA, ledgerId, AccountKind.ASSET, cny, ownedByUser = true, realAccount = true, name = "银行A"),
                            Account(bankB, ledgerId, AccountKind.ASSET, cny, ownedByUser = true, realAccount = true, name = "银行B"),
                            Account(expenseAccount, ledgerId, AccountKind.EXPENSE, cny, ownedByUser = false, realAccount = false),
                        ),
                    categories =
                        listOf(
                            Category(foodParent, ledgerId, null, null, active = true, name = "餐饮"),
                            Category(food, ledgerId, foodParent, expenseAccount, active = true, name = "餐饮-午餐"),
                        ),
                )
        ) {
            is DomainResult.Success -> result.value
            is DomainResult.Failure -> error("fixture admission catalog must be valid")
        }

    private companion object {
        const val TRANSACTION_ID = "tx-p408-composition"
        const val ORIGINAL_VERSION_ID = "$TRANSACTION_ID-version-1"
        const val REPLACEMENT_VERSION_ID = "$TRANSACTION_ID-version-2"
        const val ORIGINAL_POSTING_SET_ID = "$TRANSACTION_ID-posting-set-1"
        const val REPLACEMENT_POSTING_SET_ID = "$TRANSACTION_ID-posting-set-2"
        const val CORRECTION_REQUEST_ID = "request-p408-composition"
        const val SOURCE_LINK_ID = "link-p408-source"
        const val DESTINATION_LINK_ID = "link-p408-destination"
        const val SOURCE_EVIDENCE_ID = "evidence-p408-source"
        const val DESTINATION_EVIDENCE_ID = "evidence-p408-destination"
    }
}
