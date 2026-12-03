package com.unifiedledger.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_FALLBACK_SOURCE_ROUTE_KIND
import com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_REFUND_ROUTE_KIND
import com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_TRANSFER_ROUTE_KIND
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportRouteReplacementIds
import com.unifiedledger.application.ImportRouteReplacementPreview
import com.unifiedledger.application.ImportRouteReplacementPreviewDirection
import com.unifiedledger.application.ImportRouteReplacementPreviewFailure
import com.unifiedledger.application.ImportRouteReplacementPreviewLegRole
import com.unifiedledger.application.ImportRouteReplacementPreviewOffer
import com.unifiedledger.application.ImportRouteReplacementPreviewReason
import com.unifiedledger.application.ImportRouteReplacementPreviewResult
import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ImportRouteReplacementResult
import com.unifiedledger.application.ImportRouteReplacementTarget
import com.unifiedledger.application.ReplaceConfirmedImportRoute
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.PostingSetId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * D-372 batch 4: the READ-ONLY route-replacement preview over the REAL SQLite schema.
 *
 * Every vector seeds the frozen v40 tables directly (no writer runs) so the read seam is judged on
 * stored facts alone: the creation lineage, the current version/posting set, the direction legs,
 * the current persisted catalog and the provider session evidence. The positives pin the two
 * approved shapes — ordinary income/expense -> complete own transfer and refund-fallback -> linked
 * refund — plus the exact bounded projection the detail freezes. The negatives pin fail-closed
 * behaviour for bank/untrusted sessions (CMB/CCB, missing session, non-intaken item, wrong ordinal,
 * cross-session replay), non-confirmed status, unconfirmed/unauthorized route sequences, missing
 * current version/catalog, refund dependency, specialised funding shapes, unprovable leg shapes,
 * malformed source currency precision and source-amount drift. The positive vectors also count the
 * request/command/route/version/posting-set/posting footprint before and after the read: the
 * preview must never write or allocate. Finally, same-fixture parity vectors drive the REAL
 * claim-first `SqlDelightImportRouteReplacementStore` from the preview projection alone (accepted
 * transfer and linked refund) and pin that representative gate denials answer the same literal in
 * the preview reason and the store's `detailCode`; the store stays the authoritative validator, so
 * the parity is a regression pin, never preview authorization.
 */
class D372ImportRouteReplacementPreviewDataTest {
    private val ledgerId = LedgerId("ledger-d372-preview")
    private val assetAccount = AccountId("account-asset-a")
    private val secondAssetAccount = AccountId("account-asset-b")
    private val expenseAccount = AccountId("expense-account-food")
    private val incomeAccount = AccountId("income-account-salary")

    private fun newDatabase(): Pair<JdbcSqliteDriver, LedgerDatabase> {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        LedgerDatabase.Schema.create(driver)
        return driver to LedgerDatabase(driver)
    }

    private fun previewAdapter(
        driver: JdbcSqliteDriver,
        database: LedgerDatabase,
    ): SqlDelightImportRouteReplacementPreviewAdapter =
        SqlDelightImportRouteReplacementPreviewAdapter(database, driver)

    // ------------------------------------------------------------------ seeding

    /** Catalog authority rows the preview classifies the current legs against. */
    private fun seedCatalog(driver: JdbcSqliteDriver) {
        val ledger = ledgerId.value
        listOf(
            "INSERT INTO catalog_version VALUES ('$ledger', 1)",
            "INSERT INTO catalog_account VALUES ('$ledger','${assetAccount.value}','asset a','ASSET','CNY',2,1,1,NULL,0,1)",
            "INSERT INTO catalog_account VALUES ('$ledger','${secondAssetAccount.value}','asset b','ASSET','CNY',2,1,1,NULL,0,1)",
            "INSERT INTO catalog_account VALUES ('$ledger','${expenseAccount.value}','food','EXPENSE','CNY',2,0,0,NULL,1,1)",
            "INSERT INTO catalog_account VALUES ('$ledger','${incomeAccount.value}','salary','INCOME','CNY',2,0,0,NULL,1,1)",
            // The leaf categories and their hidden posting accounts are what the REAL replacement
            // store's V-2 admission and refund-original read join; the preview itself never needs
            // them, so they live only in this shared fixture.
            "INSERT INTO catalog_category VALUES ('$ledger','category-primary-food','EXPENSE',NULL,NULL,1)",
            "INSERT INTO catalog_category VALUES ('$ledger','category-food','EXPENSE','category-primary-food','${expenseAccount.value}',1)",
            "INSERT INTO catalog_category VALUES ('$ledger','category-primary-salary','INCOME',NULL,NULL,1)",
            "INSERT INTO catalog_category VALUES ('$ledger','category-salary','INCOME','category-primary-salary','${incomeAccount.value}',1)",
        ).forEach { driver.execute(null, it, 0) }
    }

    private fun setAssetActive(
        driver: JdbcSqliteDriver,
        active: Int,
    ) {
        driver.execute(
            null,
            "UPDATE catalog_account SET active=$active WHERE ledger_id='${ledgerId.value}' AND account_id='${assetAccount.value}'",
            0,
        )
    }

    private data class PostingSeed(
        val accountId: String,
        val amountMinor: Long,
        val currencyCode: String = "CNY",
        val currencyPrecision: Long = 2L,
    )

    /**
     * One formal transaction with its initial version/posting set, exactly the shape the preview
     * reads. `withCurrentVersion = false` leaves the reverse current-version pointer missing (the
     * "current version unreadable" fixture).
     */
    private fun seedFormalTransaction(
        driver: JdbcSqliteDriver,
        transactionId: String,
        kind: String,
        canonicalKind: String?,
        legs: List<PostingSeed>,
        withCurrentVersion: Boolean = true,
    ) {
        val ledger = ledgerId.value
        val versionId = "$transactionId-v1"
        val postingSetId = "posting-set-$transactionId"
        driver.execute(
            null,
            "INSERT INTO ledger_transaction(transaction_id, ledger_id, kind, canonical_kind) " +
                "VALUES ('$transactionId','$ledger','$kind',${sqlString(canonicalKind)})",
            0,
        )
        driver.execute(null, "INSERT INTO posting_set(posting_set_id, ledger_id) VALUES ('$postingSetId','$ledger')", 0)
        driver.execute(
            null,
            "INSERT INTO transaction_version(version_id, transaction_id, ledger_id, version_number, posting_set_id, " +
                "occurred_at, statistics_at, effective_at, note) VALUES ('$versionId','$transactionId','$ledger',1," +
                "'$postingSetId','2026-11-02T09:00:00+08:00','2026-11-02T09:00:00+08:00','2026-11-02T09:00:00+08:00',NULL)",
            0,
        )
        legs.forEachIndexed { index, leg ->
            driver.execute(
                null,
                "INSERT INTO posting(posting_id, posting_set_id, ledger_id, posting_index, account_id, amount_minor, " +
                    "currency_code, currency_precision) VALUES ('posting-$transactionId-$index','$postingSetId','$ledger'," +
                    "$index,'${leg.accountId}',${leg.amountMinor},'${leg.currencyCode}',${leg.currencyPrecision})",
                0,
            )
        }
        if (withCurrentVersion) {
            driver.execute(
                null,
                "INSERT INTO ledger_transaction_current_version(transaction_id, ledger_id, current_version_id) " +
                    "VALUES ('$transactionId','$ledger','$versionId')",
                0,
            )
        }
    }

    /** Seeds one ordinary two-leg formal transaction; [assetAccountId] is the owned real asset leg. */
    private fun seedOrdinaryFormal(
        driver: JdbcSqliteDriver,
        transactionId: String,
        kind: String,
        direction: String,
        amountMinor: Long,
        assetAccountId: String = assetAccount.value,
        counterpartAccountId: String = expenseAccount.value,
        canonicalKind: String? = null,
        withCurrentVersion: Boolean = true,
    ) {
        val counterpartAmount = if (direction == "out") amountMinor else -amountMinor
        val assetAmount = if (direction == "out") -amountMinor else amountMinor
        seedFormalTransaction(
            driver = driver,
            transactionId = transactionId,
            kind = kind,
            canonicalKind = canonicalKind,
            legs =
                listOf(
                    PostingSeed(assetAccountId, assetAmount),
                    PostingSeed(counterpartAccountId, counterpartAmount),
                ),
            withCurrentVersion = withCurrentVersion,
        )
    }

    private data class RouteSeed(
        val kind: String,
        val categoryId: String? = null,
        val fundingAccountId: String? = null,
        val fromAccountId: String? = null,
        val toAccountId: String? = null,
        val originalTransactionId: String? = null,
    )

    private data class Lineage(
        val candidateId: String,
        val sourceId: String,
    )

    /**
     * One import-created candidate lineage: source -> candidate -> status -> decision snapshot ->
     * creation confirmation, plus the provider session evidence and (optionally) one appended route
     * revision. The transaction is seeded separately because two vectors share one transaction.
     */
    private fun seedImportLineage(
        driver: JdbcSqliteDriver,
        transactionId: String,
        suffix: String,
        status: String = "confirmed",
        candidateKind: String = "ordinary_flow",
        recordKind: String = "ordinary_flow_source",
        contractVersion: Long = 1L,
        direction: String = "out",
        sourceAmountMinor: Long? = 1_234L,
        sourceCurrencyCode: String = "CNY",
        sourceCurrencyPrecision: Long = 2L,
        decisionCategory: String = "category-food",
        decisionFundingAccount: String = assetAccount.value,
        authorizedRouteSequence: Long = 0L,
        route: RouteSeed? = null,
        sessionFormat: String? = "wechat-xlsx",
        sourceInputRef: String = "pick-$suffix",
        sessionInputRef: String = "pick-$suffix",
        withSession: Boolean = true,
        withSessionItem: Boolean = true,
        itemOrdinal: Int = 0,
        itemSourceId: String? = null,
        itemDisposition: String = "intaken",
        paymentVariant: String? = null,
        withConfirmation: Boolean = true,
    ): Lineage {
        val ledger = ledgerId.value
        val candidateId = "candidate-$suffix"
        val sourceId = "source-$suffix"
        // A null source amount is the genuine `valid_incomplete` shape: completeness is the source's
        // own flag, so the fixture never rewrites an append-only row to fake it.
        val sourceCompleteness = if (sourceAmountMinor == null) "valid_incomplete" else "valid_complete"
        val sourceAmountSql =
            if (sourceAmountMinor == null) {
                "NULL,NULL,NULL"
            } else {
                "$sourceAmountMinor,'$sourceCurrencyCode',$sourceCurrencyPrecision"
            }
        driver.execute(
            null,
            "INSERT INTO import_request(ledger_id, request_id, operation) VALUES ('$ledger','req-$suffix-source','intake')",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_source_record(ledger_id, source_id, owner_request_id, input_ref, record_ordinal, " +
                "record_kind, content_hash, contract_version, completeness, amount_minor, currency_code, " +
                "currency_precision, occurred_at, direction_token, status_token, funding_state, funding_rule_id, " +
                "funding_rule_version, candidate_generated_at) VALUES ('$ledger','$sourceId','req-$suffix-source'," +
                "'$sourceInputRef',0,'$recordKind','sha256:$suffix',$contractVersion,'$sourceCompleteness',$sourceAmountSql," +
                "'2026-11-02T09:00:00+08:00','$direction','settled','SETTLED'," +
                "'d372-preview-rule',1,'2026-11-30T10:00:00+08:00')",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_candidate(ledger_id, candidate_id, source_id, candidate_kind, confidence, rule, " +
                "rule_version) VALUES ('$ledger','$candidateId','$sourceId','$candidateKind','0.90','$recordKind',1)",
            0,
        )
        // The frozen `import_status_history_transition_guard` only admits a first row in
        // `pending_confirmation`/`incomplete`; a confirmed lineage therefore needs the legal
        // pending_confirmation -> confirmed pair. `status-id` keeps pointing at the CURRENT row.
        if (status == "confirmed") {
            driver.execute(
                null,
                "INSERT INTO import_candidate_status_history(ledger_id, candidate_id, sequence, status_id, status, " +
                    "request_id, operation_class) VALUES ('$ledger','$candidateId',1,'status-$suffix-pending'," +
                    "'pending_confirmation','req-$suffix-source','creation')",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO import_candidate_status_history(ledger_id, candidate_id, sequence, status_id, status, " +
                    "request_id, operation_class) VALUES ('$ledger','$candidateId',2,'status-$suffix','$status'," +
                    "'req-$suffix-source','creation')",
                0,
            )
        } else {
            driver.execute(
                null,
                "INSERT INTO import_candidate_status_history(ledger_id, candidate_id, sequence, status_id, status, " +
                    "request_id, operation_class) VALUES ('$ledger','$candidateId',1,'status-$suffix','$status'," +
                    "'req-$suffix-source','creation')",
                0,
            )
        }
        driver.execute(
            null,
            "INSERT INTO import_request(ledger_id, request_id, operation) VALUES ('$ledger','req-$suffix-confirm','confirm_candidate')",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO import_candidate_decision_snapshot(ledger_id, request_id, decision, candidate_id, " +
                "expected_content_hash, category_id, funding_account_id, from_account_id, to_account_id, " +
                "credit_liability_account_id, asset_account_id, original_transaction_id, asset_leg_minor, " +
                "credit_leg_minor, explicit_confirmed_at, route_sequence) VALUES ('$ledger','req-$suffix-confirm'," +
                "'confirm','$candidateId','sha256:$suffix','$decisionCategory','$decisionFundingAccount',NULL,NULL," +
                "NULL,NULL,NULL,NULL,NULL,'2026-11-30T10:05:00+08:00',$authorizedRouteSequence)",
            0,
        )
        if (withConfirmation) {
            driver.execute(
                null,
                "INSERT INTO import_confirmation(ledger_id, confirmation_id, request_id, candidate_id, status_id, " +
                    "transaction_id, operation_class, confirmed_at) VALUES ('$ledger','confirmation-$suffix'," +
                    "'req-$suffix-confirm','$candidateId','status-$suffix','$transactionId','creation'," +
                    "'2026-11-30T10:05:00+08:00')",
                0,
            )
        }
        if (paymentVariant != null) {
            driver.execute(
                null,
                "INSERT INTO import_candidate_payment_profile(ledger_id, candidate_id, variant, asset_leg_kind_token, " +
                    "credit_leg_kind_token) VALUES ('$ledger','$candidateId','$paymentVariant',NULL,NULL)",
                0,
            )
        }
        if (route != null) {
            driver.execute(
                null,
                "INSERT INTO import_request(ledger_id, request_id, operation) VALUES ('$ledger','req-$suffix-route','confirm_candidate')",
                0,
            )
            driver.execute(
                null,
                "INSERT INTO import_candidate_route_revision(ledger_id, candidate_id, sequence, request_id, " +
                    "previous_sequence, route_kind, expected_content_hash, category_id, funding_account_id, " +
                    "from_account_id, to_account_id, original_transaction_id, review_flags, created_at) VALUES " +
                    "('$ledger','$candidateId',1,'req-$suffix-route',NULL,'${route.kind}','sha256:$suffix'," +
                    "${sqlString(route.categoryId)},${sqlString(route.fundingAccountId)}," +
                    "${sqlString(route.fromAccountId)},${sqlString(route.toAccountId)}," +
                    "${sqlString(route.originalTransactionId)},NULL,'2026-11-30T10:01:00+08:00')",
                0,
            )
        }
        if (withSession) {
            driver.execute(
                null,
                "INSERT INTO import_session(ledger_id, input_ref, format_id, session_origin, expected_record_count, " +
                    "created_at) VALUES ('$ledger','$sessionInputRef','${sessionFormat ?: "wechat-xlsx"}'," +
                    "'live_intake',8,'2026-11-30T10:00:00+08:00')",
                0,
            )
        }
        if (withSessionItem) {
            driver.execute(
                null,
                "INSERT INTO import_session_item(ledger_id, input_ref, record_ordinal, intake_request_id, source_id, " +
                    "intake_disposition, selected) VALUES ('$ledger','$sessionInputRef',$itemOrdinal," +
                    "'req-$suffix-source','${itemSourceId ?: sourceId}','$itemDisposition',1)",
                0,
            )
        }
        return Lineage(candidateId, sourceId)
    }

    /**
     * One EFFECTIVE manual refund link on [originalTransactionId]: a canonical `REFUND_RECEIPT`
     * transaction with exactly one positive arrival leg plus its manual receipt. The preview's
     * transfer guard reads this through the ONE effective-refund relation.
     */
    private fun seedEffectiveManualRefund(
        driver: JdbcSqliteDriver,
        originalTransactionId: String,
        refundTransactionId: String,
        refundAmountMinor: Long,
        canonicalKind: String? = "REFUND_RECEIPT",
    ) {
        seedFormalTransaction(
            driver = driver,
            transactionId = refundTransactionId,
            kind = "EXPENSE",
            canonicalKind = canonicalKind,
            legs =
                listOf(
                    PostingSeed(assetAccount.value, refundAmountMinor),
                    PostingSeed(expenseAccount.value, -refundAmountMinor),
                ),
        )
        driver.execute(
            null,
            "INSERT INTO manual_refund_receipt(ledger_id, relationship_id, request_id, request_fingerprint, " +
                "original_transaction_id, refund_transaction_id, amount_minor, currency_code, currency_precision, " +
                "destination_account_id, category_id, arrived_at, confirmed_at, created_at, confirmation_marker) " +
                "VALUES ('${ledgerId.value}','relationship-$refundTransactionId','request-$refundTransactionId'," +
                "'fingerprint-$refundTransactionId','$originalTransactionId','$refundTransactionId',$refundAmountMinor," +
                "'CNY',2,'${assetAccount.value}','category-food','2026-12-01T09:00:00+08:00'," +
                "'2026-12-01T09:00:00+08:00','2026-12-01T09:00:00+08:00','explicit_manual_confirm')",
            0,
        )
    }

    /** Seeds one void fact so the transaction is logically not effective. */
    private fun seedVoid(
        driver: JdbcSqliteDriver,
        transactionId: String,
    ) {
        val ledger = ledgerId.value
        driver.execute(
            null,
            "INSERT INTO transaction_void_request(ledger_id, request_id, transaction_id, fact_kind, reason_code, " +
                "reason_note, confirmation_marker) VALUES ('$ledger','void-request-$transactionId'," +
                "'$transactionId','void','mis_entered',NULL,'explicit_manual_save')",
            0,
        )
        driver.execute(
            null,
            "INSERT INTO transaction_void_fact(ledger_id, transaction_id, sequence, fact_id, fact_kind, " +
                "reason_code, reason_note, request_id, confirmation_id, created_at) VALUES ('$ledger'," +
                "'$transactionId',1,'void-fact-$transactionId','void','mis_entered',NULL," +
                "'void-request-$transactionId','void-confirmation-$transactionId','2026-12-03T00:00:00Z')",
            0,
        )
    }

    // ------------------------------------------------------------------ helpers

    private fun sqlString(value: String?): String = if (value == null) "NULL" else "'$value'"

    /** The write footprint a read-only preview must leave byte-for-byte unchanged. */
    private fun writeFootprint(driver: JdbcSqliteDriver): List<Long> =
        listOf(
            queryCount(driver, "SELECT count(*) FROM import_request"),
            queryCount(driver, "SELECT count(*) FROM import_command_request"),
            queryCount(driver, "SELECT count(*) FROM import_command_item"),
            queryCount(driver, "SELECT count(*) FROM import_command_item_result"),
            queryCount(driver, "SELECT count(*) FROM import_command_receipt"),
            queryCount(driver, "SELECT count(*) FROM import_candidate_route_revision"),
            queryCount(driver, "SELECT count(*) FROM transaction_version"),
            queryCount(driver, "SELECT count(*) FROM ledger_transaction_current_version"),
            queryCount(driver, "SELECT count(*) FROM posting_set"),
            queryCount(driver, "SELECT count(*) FROM posting"),
        )

    private fun preview(
        adapter: SqlDelightImportRouteReplacementPreviewAdapter,
        transactionId: String,
    ): ImportRouteReplacementPreviewResult = adapter.preview(ledgerId, TransactionId(transactionId))

    private fun available(
        adapter: SqlDelightImportRouteReplacementPreviewAdapter,
        transactionId: String,
    ) = assertIs<ImportRouteReplacementPreviewResult.Available>(preview(adapter, transactionId)).preview

    private fun notOffered(
        adapter: SqlDelightImportRouteReplacementPreviewAdapter,
        transactionId: String,
    ): ImportRouteReplacementPreviewReason =
        assertIs<ImportRouteReplacementPreviewResult.NotOffered>(preview(adapter, transactionId)).reason

    private fun invalidRead(
        adapter: SqlDelightImportRouteReplacementPreviewAdapter,
        transactionId: String,
    ): ImportRouteReplacementPreviewFailure =
        assertIs<ImportRouteReplacementPreviewResult.InvalidRead>(preview(adapter, transactionId)).reason

    // ------------------------------------------------------------------ positives

    /**
     * Ordinary EXPENSE -> complete own transfer offer. The OUT leg keeps the observed asset account
     * as the FROM side; the projection freezes the current version, the source hash, the route
     * sequence and the exact direction legs, and the read writes nothing.
     */
    @Test
    fun anOrdinaryExpenseOffersACompleteOwnTransferWithTheResolvedLegAsTheSource() {
        val (driver, database) = newDatabase()
        try {
            seedCatalog(driver)
            seedOrdinaryFormal(driver, "tx-out", "EXPENSE", "out", 1_234L)
            seedImportLineage(driver, "tx-out", "out", direction = "out", sourceAmountMinor = 1_234L)
            val adapter = previewAdapter(driver, database)
            val footprint = writeFootprint(driver)

            val result = available(adapter, "tx-out")
            assertEquals("candidate-out", result.candidateId.value)
            assertEquals(TransactionId("tx-out"), result.transactionId)
            assertEquals("ordinary_flow", result.candidateKind)
            assertEquals("wechat-xlsx", result.providerFormat)
            assertEquals("source-out", result.sourceId)
            assertNull(result.sourceRouteKind, "the creation confirmed no route change")
            assertEquals(TransactionVersionId("tx-out-v1"), result.currentVersionId)
            assertEquals("sha256:out", result.expectedContentHash)
            assertEquals(0, result.authorizedRouteSequence)
            assertEquals(0, result.latestRouteSequence)
            assertEquals(ImportRouteReplacementPreviewDirection.OUT, result.direction)
            assertEquals(2, result.legs.size)
            assertEquals(AccountId(assetAccount.value), result.legs[0].accountId)
            assertEquals(-1_234L, result.legs[0].amountMinor)
            assertEquals("CNY", result.legs[0].currencyCode)
            assertEquals(2, result.legs[0].currencyPrecision)
            assertEquals(ImportRouteReplacementPreviewLegRole.OWNED_REAL_ASSET, result.legs[0].role)
            assertEquals(AccountId(expenseAccount.value), result.legs[1].accountId)
            assertEquals(1_234L, result.legs[1].amountMinor)
            assertEquals(ImportRouteReplacementPreviewLegRole.COUNTERPART, result.legs[1].role)

            val offer = assertIs<ImportRouteReplacementPreviewOffer.CompleteOwnTransfer>(result.offer)
            assertEquals(IMPORT_ROUTE_REPLACEMENT_TRANSFER_ROUTE_KIND, offer.routeKindStorage)
            assertEquals(assetAccount, offer.fixedFromAccountId)
            assertNull(offer.fixedToAccountId, "the outbound row fixes the source; the user picks the destination")

            assertEquals(footprint, writeFootprint(driver), "a preview must never write or allocate")
        } finally {
            driver.close()
        }
    }

    /** Ordinary INCOME -> complete own transfer offer: the arrival asset leg is the fixed TO side. */
    @Test
    fun anOrdinaryIncomeOffersACompleteOwnTransferWithTheArrivalLegFixed() {
        val (driver, database) = newDatabase()
        try {
            seedCatalog(driver)
            seedOrdinaryFormal(
                driver = driver,
                transactionId = "tx-in",
                kind = "INCOME",
                direction = "in",
                amountMinor = 4_321L,
                counterpartAccountId = incomeAccount.value,
            )
            seedImportLineage(
                driver = driver,
                transactionId = "tx-in",
                suffix = "in",
                direction = "in",
                sourceAmountMinor = 4_321L,
            )
            val adapter = previewAdapter(driver, database)

            val result = available(adapter, "tx-in")
            assertEquals(ImportRouteReplacementPreviewDirection.IN, result.direction)
            assertEquals(0, result.authorizedRouteSequence)
            assertEquals(0, result.latestRouteSequence)
            assertEquals(4_321L, result.legs[0].amountMinor)
            assertEquals(ImportRouteReplacementPreviewLegRole.OWNED_REAL_ASSET, result.legs[0].role)
            assertEquals(-4_321L, result.legs[1].amountMinor)
            val offer = assertIs<ImportRouteReplacementPreviewOffer.CompleteOwnTransfer>(result.offer)
            assertNull(offer.fixedFromAccountId, "the inbound row fixes the arrival side; the user picks the source")
            assertEquals(assetAccount, offer.fixedToAccountId)
        } finally {
            driver.close()
        }
    }

    /**
     * Refund-fallback income -> linked refund offer. The source route must be the
     * `refund_fallback_income` the creation confirmation authorized, the arrival asset leg stays
     * fixed, and the immutable source amount must still equal that leg.
     */
    @Test
    fun aRefundFallbackIncomeOffersALinkedRefundOnTheArrivalLeg() {
        val (driver, database) = newDatabase()
        try {
            seedCatalog(driver)
            seedOrdinaryFormal(
                driver = driver,
                transactionId = "tx-refund",
                kind = "INCOME",
                direction = "in",
                amountMinor = 3_000L,
                counterpartAccountId = incomeAccount.value,
            )
            seedImportLineage(
                driver = driver,
                transactionId = "tx-refund",
                suffix = "refund",
                direction = "in",
                sourceAmountMinor = 3_000L,
                decisionCategory = "category-salary",
                authorizedRouteSequence = 1L,
                route =
                    RouteSeed(
                        kind = IMPORT_ROUTE_REPLACEMENT_FALLBACK_SOURCE_ROUTE_KIND,
                        categoryId = "category-salary",
                        fundingAccountId = assetAccount.value,
                    ),
            )
            val adapter = previewAdapter(driver, database)
            val footprint = writeFootprint(driver)

            val result = available(adapter, "tx-refund")
            assertEquals(IMPORT_ROUTE_REPLACEMENT_FALLBACK_SOURCE_ROUTE_KIND, result.sourceRouteKind)
            assertEquals(1, result.authorizedRouteSequence)
            assertEquals(1, result.latestRouteSequence)
            assertEquals(ImportRouteReplacementPreviewDirection.IN, result.direction)
            val offer = assertIs<ImportRouteReplacementPreviewOffer.LinkedRefund>(result.offer)
            assertEquals(IMPORT_ROUTE_REPLACEMENT_REFUND_ROUTE_KIND, offer.routeKindStorage)
            assertEquals(assetAccount, offer.destinationAccountId)

            assertEquals(footprint, writeFootprint(driver), "a preview must never write or allocate")
        } finally {
            driver.close()
        }
    }

    // ------------------------------------------------------------------ provider evidence negatives

    /**
     * The provider-format proof is server-side and bound to the source's OWN session item triple:
     * CMB/CCB headers, a missing session, a non-intaken item, an item at another ordinal and another
     * session's replay of the same `source_id` can never prove this source.
     */
    @Test
    fun thePreviewRefusesBankAndUntrustedSessionEvidence() {
        val (driver, database) = newDatabase()
        try {
            seedCatalog(driver)
            val adapter = previewAdapter(driver, database)

            // 1) No session at all: a pre-session/unverified source.
            seedOrdinaryFormal(driver, "tx-no-session", "EXPENSE", "out", 100L)
            seedImportLineage(
                driver,
                "tx-no-session",
                "no-session",
                withSession = false,
                withSessionItem = false,
            )
            assertEquals(
                ImportRouteReplacementPreviewReason.SESSION_FORMAT_UNVERIFIED,
                notOffered(adapter, "tx-no-session"),
            )

            // 2) CMB and 3) CCB sessions carry their own non-whitelisted formats.
            seedOrdinaryFormal(driver, "tx-cmb", "EXPENSE", "out", 100L)
            seedImportLineage(driver, "tx-cmb", "cmb", sessionFormat = "cmb-csv")
            assertEquals(
                ImportRouteReplacementPreviewReason.SESSION_FORMAT_NOT_ALLOWED,
                notOffered(adapter, "tx-cmb"),
            )
            seedOrdinaryFormal(driver, "tx-ccb", "EXPENSE", "out", 100L)
            seedImportLineage(driver, "tx-ccb", "ccb", sessionFormat = "ccb-xls")
            assertEquals(
                ImportRouteReplacementPreviewReason.SESSION_FORMAT_NOT_ALLOWED,
                notOffered(adapter, "tx-ccb"),
            )

            // 4) The exact triple exists but the item was not intaken.
            seedOrdinaryFormal(driver, "tx-skipped", "EXPENSE", "out", 100L)
            seedImportLineage(driver, "tx-skipped", "skipped", itemDisposition = "skipped_no_funds")
            assertEquals(
                ImportRouteReplacementPreviewReason.SESSION_FORMAT_UNVERIFIED,
                notOffered(adapter, "tx-skipped"),
            )

            // 5) The own session holds the same source_id at ANOTHER ordinal, never at the source's
            //    ordinal 0: a source_id-only join would borrow it, the triple must not.
            seedOrdinaryFormal(driver, "tx-ordinal", "EXPENSE", "out", 100L)
            seedImportLineage(driver, "tx-ordinal", "ordinal", itemOrdinal = 7)
            assertEquals(
                ImportRouteReplacementPreviewReason.SESSION_FORMAT_UNVERIFIED,
                notOffered(adapter, "tx-ordinal"),
            )

            // 6) Another session replays the same source_id at the exact ordinal while the source's
            //    own input_ref has no session; a cross-session join must not stand in for it.
            seedOrdinaryFormal(driver, "tx-cross", "EXPENSE", "out", 100L)
            seedImportLineage(
                driver = driver,
                transactionId = "tx-cross",
                suffix = "cross",
                sourceInputRef = "pick-cross-own",
                sessionInputRef = "pick-cross-other",
                sessionFormat = "wechat-xlsx",
            )
            assertEquals(
                ImportRouteReplacementPreviewReason.SESSION_FORMAT_UNVERIFIED,
                notOffered(adapter, "tx-cross"),
            )

            // 7) The trusted format on the source's own triple is offered again (positive control).
            seedOrdinaryFormal(driver, "tx-wechat", "EXPENSE", "out", 100L)
            seedImportLineage(driver, "tx-wechat", "wechat", sessionFormat = "wechat-xlsx")
            assertEquals(
                "wechat-xlsx",
                available(adapter, "tx-wechat").providerFormat,
            )
        } finally {
            driver.close()
        }
    }

    // ------------------------------------------------------------------ status / route negatives

    /**
     * A transaction that only LOOKS import-created is refused: a non-confirmed candidate status,
     * and a route revision that is newer than the creation confirmation's authorized sequence.
     */
    @Test
    fun thePreviewRefusesUnconfirmedStatusAndUnconfirmedRouteSequences() {
        val (driver, database) = newDatabase()
        try {
            seedCatalog(driver)
            val adapter = previewAdapter(driver, database)

            // The confirmation exists but the candidate's current status is not `confirmed`.
            seedOrdinaryFormal(driver, "tx-pending", "EXPENSE", "out", 100L)
            seedImportLineage(driver, "tx-pending", "pending", status = "pending_confirmation")
            assertEquals(
                ImportRouteReplacementPreviewReason.CANDIDATE_NOT_CONFIRMED,
                notOffered(adapter, "tx-pending"),
            )

            // `incomplete` is equally not confirmed.
            seedOrdinaryFormal(driver, "tx-incomplete", "EXPENSE", "out", 100L)
            seedImportLineage(driver, "tx-incomplete", "incomplete", status = "incomplete")
            assertEquals(
                ImportRouteReplacementPreviewReason.CANDIDATE_NOT_CONFIRMED,
                notOffered(adapter, "tx-incomplete"),
            )

            // The latest revision is sequence 1 while the creation confirmation authorized 0: the
            // later revision is not a confirmed fact and must never be relied on.
            seedOrdinaryFormal(driver, "tx-route-mismatch", "EXPENSE", "out", 100L)
            seedImportLineage(
                driver = driver,
                transactionId = "tx-route-mismatch",
                suffix = "route-mismatch",
                authorizedRouteSequence = 0L,
                route =
                    RouteSeed(
                        kind = "ordinary_expense",
                        categoryId = "category-food",
                        fundingAccountId = assetAccount.value,
                    ),
            )
            assertEquals(
                ImportRouteReplacementPreviewReason.LATEST_ROUTE_NOT_CONFIRMED,
                notOffered(adapter, "tx-route-mismatch"),
            )

            // A confirmed revision whose kind is a legal source: offered with the authorized/latest
            // sequence pair both equal to 1.
            seedOrdinaryFormal(driver, "tx-route-ok", "EXPENSE", "out", 100L)
            seedImportLineage(
                driver = driver,
                transactionId = "tx-route-ok",
                suffix = "route-ok",
                authorizedRouteSequence = 1L,
                route =
                    RouteSeed(
                        kind = "ordinary_expense",
                        categoryId = "category-food",
                        fundingAccountId = assetAccount.value,
                    ),
            )
            val routed = available(adapter, "tx-route-ok")
            assertEquals(1, routed.authorizedRouteSequence)
            assertEquals(1, routed.latestRouteSequence)
            assertEquals("ordinary_expense", routed.sourceRouteKind)

            // A confirmed route that cannot be a source for either approved shape is refused.
            seedOrdinaryFormal(driver, "tx-route-invalid", "EXPENSE", "out", 100L)
            seedImportLineage(
                driver = driver,
                transactionId = "tx-route-invalid",
                suffix = "route-invalid",
                authorizedRouteSequence = 1L,
                route =
                    RouteSeed(
                        kind = "account_transfer",
                        fromAccountId = assetAccount.value,
                        toAccountId = secondAssetAccount.value,
                    ),
            )
            assertEquals(
                ImportRouteReplacementPreviewReason.SOURCE_ROUTE_KIND,
                notOffered(adapter, "tx-route-invalid"),
            )
        } finally {
            driver.close()
        }
    }

    // ------------------------------------------------------------------ lineage negatives

    /** Non-import transactions, ambiguous lineage and voided transactions are all refused. */
    @Test
    fun thePreviewRefusesNonImportAmbiguousAndVoidedTransactions() {
        val (driver, database) = newDatabase()
        try {
            seedCatalog(driver)
            val adapter = previewAdapter(driver, database)

            // A plain formal transaction with no import creation confirmation.
            seedOrdinaryFormal(driver, "tx-manual", "EXPENSE", "out", 100L)
            assertEquals(
                ImportRouteReplacementPreviewReason.NOT_IMPORT_CREATED,
                notOffered(adapter, "tx-manual"),
            )

            // Two creation confirmations name the same transaction: the lineage is ambiguous and is
            // never resolved by picking a row.
            seedOrdinaryFormal(driver, "tx-ambiguous", "EXPENSE", "out", 100L)
            seedImportLineage(driver, "tx-ambiguous", "ambiguous-a", sourceInputRef = "pick-ambiguous-a")
            seedImportLineage(driver, "tx-ambiguous", "ambiguous-b", sourceInputRef = "pick-ambiguous-b")
            assertEquals(
                ImportRouteReplacementPreviewFailure.CREATION_LINEAGE_UNREADABLE,
                invalidRead(adapter, "tx-ambiguous"),
            )

            // A voided transaction is not effective.
            seedOrdinaryFormal(driver, "tx-void", "EXPENSE", "out", 100L)
            seedImportLineage(driver, "tx-void", "void")
            seedVoid(driver, "tx-void")
            assertEquals(
                ImportRouteReplacementPreviewReason.TRANSACTION_NOT_EFFECTIVE,
                notOffered(adapter, "tx-void"),
            )
        } finally {
            driver.close()
        }
    }

    // ------------------------------------------------------------------ fail-closed read / shape negatives

    /**
     * The preview never degrades an unprovable read into "not offered" or into an available shape:
     * a missing current version/catalog and malformed currency/source/leg evidence stay typed;
     * existing refund dependency and specialised funding shapes are refused before an offer.
     */
    @Test
    fun thePreviewFailsClosedOnUnprovableReadsAndUnsupportedShapes() {
        val (driver, database) = newDatabase()
        try {
            seedCatalog(driver)
            val adapter = previewAdapter(driver, database)

            // 1) The current version pointer is missing: the lineage/current snapshot is unreadable.
            seedOrdinaryFormal(driver, "tx-no-version", "EXPENSE", "out", 100L, withCurrentVersion = false)
            seedImportLineage(driver, "tx-no-version", "no-version")
            assertEquals(
                ImportRouteReplacementPreviewFailure.CURRENT_STATE_UNREADABLE,
                invalidRead(adapter, "tx-no-version"),
            )

            // 2) A ledger without a loadable catalog fails closed; it is never an empty catalog.
            seedOrdinaryFormal(driver, "tx-no-catalog", "EXPENSE", "out", 100L)
            seedImportLineage(driver, "tx-no-catalog", "no-catalog")
            driver.execute(
                null,
                "DELETE FROM catalog_version WHERE ledger_id='${ledgerId.value}'",
                0,
            )
            assertEquals(
                ImportRouteReplacementPreviewFailure.CATALOG_UNAVAILABLE,
                invalidRead(adapter, "tx-no-catalog"),
            )
            driver.execute(
                null,
                "INSERT INTO catalog_version VALUES ('${ledgerId.value}', 1)",
                0,
            )

            // 3) An effective refund already depends on the transaction: it can never become a
            //    transfer (the ONE relation read covers the manual receipt owner).
            seedOrdinaryFormal(driver, "tx-dependency", "EXPENSE", "out", 5_000L)
            seedImportLineage(driver, "tx-dependency", "dependency")
            seedEffectiveManualRefund(
                driver = driver,
                originalTransactionId = "tx-dependency",
                refundTransactionId = "tx-dependency-refund",
                refundAmountMinor = 2_000L,
            )
            assertEquals(
                ImportRouteReplacementPreviewReason.REFUND_DEPENDENCY,
                notOffered(adapter, "tx-dependency"),
            )

            // 4) Credit / mixed shapes are outside the approved loose-routing scope.
            seedOrdinaryFormal(driver, "tx-credit", "EXPENSE", "out", 100L)
            seedImportLineage(
                driver = driver,
                transactionId = "tx-credit",
                suffix = "credit",
                candidateKind = "credit_expense",
                recordKind = "credit_expense_source",
                contractVersion = 3L,
            )
            assertEquals(
                ImportRouteReplacementPreviewReason.SPECIALISED_FUNDING_SHAPE,
                notOffered(adapter, "tx-credit"),
            )

            // 5) A payment profile row means the candidate kind and route shape are not same-sourced.
            seedOrdinaryFormal(driver, "tx-profile", "EXPENSE", "out", 100L)
            seedImportLineage(driver, "tx-profile", "profile", paymentVariant = "credit_repayment")
            assertEquals(
                ImportRouteReplacementPreviewReason.PAYMENT_PROFILE_NOT_ROUTABLE,
                notOffered(adapter, "tx-profile"),
            )

            // 6) A three-leg current version is not the ordinary two-leg shape.
            seedFormalTransaction(
                driver = driver,
                transactionId = "tx-three-legs",
                kind = "EXPENSE",
                canonicalKind = null,
                legs =
                    listOf(
                        PostingSeed(assetAccount.value, -600L),
                        PostingSeed(expenseAccount.value, 300L),
                        PostingSeed(expenseAccount.value, 300L),
                    ),
            )
            seedImportLineage(driver, "tx-three-legs", "three-legs")
            assertEquals(
                ImportRouteReplacementPreviewReason.CURRENT_LEG_COUNT,
                notOffered(adapter, "tx-three-legs"),
            )

            // 7) Two owned real asset legs: no single fixed side can be resolved.
            seedFormalTransaction(
                driver = driver,
                transactionId = "tx-two-assets",
                kind = "EXPENSE",
                canonicalKind = null,
                legs =
                    listOf(
                        PostingSeed(assetAccount.value, -500L),
                        PostingSeed(secondAssetAccount.value, 500L),
                    ),
            )
            seedImportLineage(driver, "tx-two-assets", "two-assets")
            assertEquals(
                ImportRouteReplacementPreviewReason.OWN_REAL_ASSET_LEG_COUNT,
                notOffered(adapter, "tx-two-assets"),
            )

            // 8) An unbalanced pair is not an ordinary transaction.
            seedFormalTransaction(
                driver = driver,
                transactionId = "tx-unbalanced",
                kind = "EXPENSE",
                canonicalKind = null,
                legs =
                    listOf(
                        PostingSeed(assetAccount.value, -500L),
                        PostingSeed(expenseAccount.value, 400L),
                    ),
            )
            seedImportLineage(driver, "tx-unbalanced", "unbalanced")
            assertEquals(
                ImportRouteReplacementPreviewReason.CURRENT_LEGS_NOT_ORDINARY,
                notOffered(adapter, "tx-unbalanced"),
            )

            // 9) The fixed asset leg was deactivated after the import: the entry must disappear.
            seedOrdinaryFormal(driver, "tx-inactive", "EXPENSE", "out", 100L)
            seedImportLineage(driver, "tx-inactive", "inactive")
            setAssetActive(driver, 0)
            assertEquals(
                ImportRouteReplacementPreviewReason.OWN_REAL_ASSET_LEG_INACTIVE,
                notOffered(adapter, "tx-inactive"),
            )
            setAssetActive(driver, 1)

            // 10) The immutable source amount no longer matches the current arrival leg.
            seedOrdinaryFormal(
                driver = driver,
                transactionId = "tx-drift",
                kind = "INCOME",
                direction = "in",
                amountMinor = 2_500L,
                counterpartAccountId = incomeAccount.value,
            )
            seedImportLineage(
                driver = driver,
                transactionId = "tx-drift",
                suffix = "drift",
                direction = "in",
                sourceAmountMinor = 3_000L,
                decisionCategory = "category-salary",
                authorizedRouteSequence = 1L,
                route =
                    RouteSeed(
                        kind = IMPORT_ROUTE_REPLACEMENT_FALLBACK_SOURCE_ROUTE_KIND,
                        categoryId = "category-salary",
                        fundingAccountId = assetAccount.value,
                    ),
            )
            assertEquals(
                ImportRouteReplacementPreviewReason.SOURCE_AMOUNT_UNPROVABLE,
                notOffered(adapter, "tx-drift"),
            )

            // 11) A non-`in` direction can never become a linked refund. The effective kind is the
            //     legal INCOME but the stored direction contradicts the shape.
            seedOrdinaryFormal(driver, "tx-fallback-out", "INCOME", "out", 1_000L)
            seedImportLineage(
                driver = driver,
                transactionId = "tx-fallback-out",
                suffix = "fallback-out",
                direction = "out",
                authorizedRouteSequence = 1L,
                route =
                    RouteSeed(
                        kind = IMPORT_ROUTE_REPLACEMENT_FALLBACK_SOURCE_ROUTE_KIND,
                        categoryId = "category-food",
                        fundingAccountId = assetAccount.value,
                    ),
            )
            assertEquals(
                ImportRouteReplacementPreviewReason.REFUND_INCOME_LEG,
                notOffered(adapter, "tx-fallback-out"),
            )

            // 12) A missing source amount cannot prove the linked-refund amount. The source is a
            //     genuine `valid_incomplete` row (the append-only source is never rewritten).
            seedOrdinaryFormal(
                driver = driver,
                transactionId = "tx-no-source-amount",
                kind = "INCOME",
                direction = "in",
                amountMinor = 1_000L,
                counterpartAccountId = incomeAccount.value,
            )
            seedImportLineage(
                driver = driver,
                transactionId = "tx-no-source-amount",
                suffix = "no-source-amount",
                direction = "in",
                sourceAmountMinor = null,
                decisionCategory = "category-salary",
                authorizedRouteSequence = 1L,
                route =
                    RouteSeed(
                        kind = IMPORT_ROUTE_REPLACEMENT_FALLBACK_SOURCE_ROUTE_KIND,
                        categoryId = "category-salary",
                        fundingAccountId = assetAccount.value,
                    ),
            )
            assertEquals(
                ImportRouteReplacementPreviewReason.SOURCE_AMOUNT_UNPROVABLE,
                notOffered(adapter, "tx-no-source-amount"),
            )

            // 13) A malformed stored source currency precision is an unprovable CURRENCY read, not
            //     a proven amount mismatch: it stays in the typed InvalidRead taxonomy.
            seedOrdinaryFormal(
                driver = driver,
                transactionId = "tx-bad-precision",
                kind = "INCOME",
                direction = "in",
                amountMinor = 1_000L,
                counterpartAccountId = incomeAccount.value,
            )
            seedImportLineage(
                driver = driver,
                transactionId = "tx-bad-precision",
                suffix = "bad-precision",
                direction = "in",
                sourceAmountMinor = 1_000L,
                sourceCurrencyPrecision = 19L,
                decisionCategory = "category-salary",
                authorizedRouteSequence = 1L,
                route =
                    RouteSeed(
                        kind = IMPORT_ROUTE_REPLACEMENT_FALLBACK_SOURCE_ROUTE_KIND,
                        categoryId = "category-salary",
                        fundingAccountId = assetAccount.value,
                    ),
            )
            assertEquals(
                ImportRouteReplacementPreviewFailure.CURRENCY_INVALID,
                invalidRead(adapter, "tx-bad-precision"),
            )
        } finally {
            driver.close()
        }
    }

    // ------------------------------------------------------------------ same-fixture real-store parity

    /**
     * Same-fixture parity: build the `route_replace` request ONLY from the preview projection and
     * run the REAL claim-first store. The user-chosen side (the transfer counterparty or the linked
     * refund's original) is supplied by the vector because the preview names only the fixed side.
     * The store's own transaction validation stays authoritative; this is a regression pin, never a
     * preview authorization.
     */
    private fun replaceFromPreview(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
        preview: ImportRouteReplacementPreview,
        requestId: String,
        transferCounterpartyId: AccountId? = null,
        refundOriginalTransactionId: TransactionId? = null,
    ): ImportRouteReplacementResult {
        val target =
            when (val offer = preview.offer) {
                is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer -> {
                    val counterparty =
                        requireNotNull(transferCounterpartyId) {
                            "the transfer vector must supply the user-chosen counterparty"
                        }
                    val from = offer.fixedFromAccountId ?: counterparty
                    val to = offer.fixedToAccountId ?: counterparty
                    ImportRouteReplacementTarget.CompleteOwnTransfer(from, to)
                }
                is ImportRouteReplacementPreviewOffer.LinkedRefund ->
                    ImportRouteReplacementTarget.LinkedRefund(
                        originalTransactionId =
                            requireNotNull(refundOriginalTransactionId) {
                                "the linked-refund vector must supply the user-chosen original"
                            },
                        destinationAccountId = offer.destinationAccountId,
                    )
            }
        return replaceRaw(
            database = database,
            driver = driver,
            requestId = requestId,
            candidateId = ImportCandidateId(preview.candidateId.value),
            contentHash = preview.expectedContentHash,
            expectedLatestRouteSequence = preview.latestRouteSequence,
            expectedCurrentVersionId = preview.currentVersionId.value,
            target = target,
        )
    }

    private fun replaceRaw(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
        requestId: String,
        candidateId: ImportCandidateId,
        contentHash: String,
        expectedLatestRouteSequence: Int,
        expectedCurrentVersionId: String,
        target: ImportRouteReplacementTarget,
    ): ImportRouteReplacementResult =
        ReplaceConfirmedImportRoute(SqlDelightImportRouteReplacementStore(database, driver)).execute(
            ImportRouteReplacementRequest(
                identity = ImportRequestIdentity(ledgerId, ImportRequestId(requestId)),
                candidateId = candidateId,
                expectedContentHash = contentHash,
                expectedLatestRouteSequence = expectedLatestRouteSequence,
                expectedCurrentVersionId = TransactionVersionId(expectedCurrentVersionId),
                target = target,
                createdAt = "2026-12-02T10:00:00+08:00",
            ),
        ) {
            ImportRouteReplacementIds(
                versionId = TransactionVersionId("version-$requestId"),
                postingSetId = PostingSetId("posting-set-$requestId"),
                postingIds = listOf(PostingId("posting-$requestId-0"), PostingId("posting-$requestId-1")),
            )
        }

    /**
     * The exact request a detail page freezes from an Available preview, run through the REAL store
     * with a COUNTING id source. A gate denial must allocate zero formal ids as well as write
     * nothing; the plain parity helper cannot prove the allocation count.
     */
    private fun replaceTransferFromPreviewCountingIds(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
        preview: ImportRouteReplacementPreview,
        requestId: String,
        transferCounterpartyId: AccountId,
    ): Pair<ImportRouteReplacementResult, Int> {
        val offer = assertIs<ImportRouteReplacementPreviewOffer.CompleteOwnTransfer>(preview.offer)
        val from = offer.fixedFromAccountId ?: transferCounterpartyId
        val to = offer.fixedToAccountId ?: transferCounterpartyId
        var allocations = 0
        val result =
            ReplaceConfirmedImportRoute(SqlDelightImportRouteReplacementStore(database, driver)).execute(
                ImportRouteReplacementRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId(requestId)),
                    candidateId = preview.candidateId,
                    expectedContentHash = preview.expectedContentHash,
                    expectedLatestRouteSequence = preview.latestRouteSequence,
                    expectedCurrentVersionId = preview.currentVersionId,
                    target = ImportRouteReplacementTarget.CompleteOwnTransfer(from, to),
                    createdAt = "2026-12-02T10:00:00+08:00",
                ),
            ) {
                allocations += 1
                ImportRouteReplacementIds(
                    versionId = TransactionVersionId("version-$requestId"),
                    postingSetId = PostingSetId("posting-set-$requestId"),
                    postingIds = listOf(PostingId("posting-$requestId-0"), PostingId("posting-$requestId-1")),
                )
            }
        return result to allocations
    }

    /**
     * Gate-denial parity for the represented `NOT_AUTHORIZED` fixtures: the preview's `NotOffered`
     * reason and the real store's typed `Rejected.detailCode` are the SAME literal for each fixture,
     * and the denied attempt must leave the version baseline and the claim untouched. This helper does
     * not claim literal parity for preview-only account-leg reasons, which the writer maps through its
     * target-invalid diagnostic family.
     */
    private fun assertGateDenialParity(
        adapter: SqlDelightImportRouteReplacementPreviewAdapter,
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
        requestId: String,
        transactionId: String,
        candidateSuffix: String,
        expectedLatestRouteSequence: Int,
        expectedCurrentVersionId: String,
        expectedReason: ImportRouteReplacementPreviewReason,
    ) {
        assertEquals(expectedReason, notOffered(adapter, transactionId))
        val rejection =
            assertIs<ImportRouteReplacementResult.Rejected>(
                replaceRaw(
                    database = database,
                    driver = driver,
                    requestId = requestId,
                    candidateId = ImportCandidateId("candidate-$candidateSuffix"),
                    contentHash = "sha256:$candidateSuffix",
                    expectedLatestRouteSequence = expectedLatestRouteSequence,
                    expectedCurrentVersionId = expectedCurrentVersionId,
                    target = ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                ),
            )
        assertEquals("SPINE_ROUTE_REPLACEMENT_NOT_AUTHORIZED", rejection.diagnostic.code)
        assertEquals(expectedReason.code, rejection.detailCode, "the preview reason and the write gate must agree")
        assertEquals(
            1L,
            queryCount(driver, "SELECT count(*) FROM transaction_version WHERE transaction_id='$transactionId'"),
            "a denied replacement appends no version",
        )
        assertEquals(
            0L,
            queryCount(driver, "SELECT count(*) FROM import_command_request WHERE request_id='$requestId'"),
            "a denied replacement leaves no claimed command row",
        )
    }

    /**
     * Accepted transfer parity: the preview projection alone (current version, source hash, route
     * sequence, fixed leg) drives the real store to `Replaced` on the same transaction, and the
     * receipt agrees with what the preview promised. After the write the preview's own gate hides
     * the entry again, matching the writer's one-replacement rule.
     */
    @Test
    fun thePreviewProjectionDrivesTheRealStoreToAnAcceptedTransfer() {
        val (driver, database) = newDatabase()
        try {
            seedCatalog(driver)
            seedOrdinaryFormal(driver, "tx-parity-transfer", "EXPENSE", "out", 1_234L)
            seedImportLineage(
                driver = driver,
                transactionId = "tx-parity-transfer",
                suffix = "parity-transfer",
                direction = "out",
                sourceAmountMinor = 1_234L,
            )
            val adapter = previewAdapter(driver, database)
            val preview = available(adapter, "tx-parity-transfer")

            val result =
                replaceFromPreview(
                    database = database,
                    driver = driver,
                    preview = preview,
                    requestId = "req-parity-transfer",
                    transferCounterpartyId = secondAssetAccount,
                )
            val receipt = assertIs<ImportRouteReplacementResult.Replaced>(result).receipt
            assertEquals(preview.transactionId, receipt.transactionId, "the same transaction id is kept")
            assertEquals(preview.candidateId, receipt.candidateId)
            assertEquals(preview.latestRouteSequence + 1, receipt.routeSequence)
            assertEquals(preview.offer.routeKindStorage, receipt.routeKindStorage)
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM transaction_version WHERE transaction_id='${preview.transactionId.value}' AND version_number=2"))
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM ledger_transaction WHERE transaction_id='${preview.transactionId.value}' " +
                        "AND kind='ACCOUNT_TRANSFER' AND canonical_kind IS NULL",
                ),
            )
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_candidate_route_revision WHERE ledger_id='${ledgerId.value}' " +
                        "AND candidate_id='${preview.candidateId.value}' AND sequence=1 AND route_kind='account_transfer' " +
                        "AND from_account_id='${assetAccount.value}' AND to_account_id='${secondAssetAccount.value}'",
                ),
            )
            // The post-write gate: the latest route is no longer the creation-authorized one, so the
            // preview hides the entry exactly like the store refuses a second replacement.
            assertEquals(
                ImportRouteReplacementPreviewReason.LATEST_ROUTE_NOT_CONFIRMED,
                notOffered(adapter, "tx-parity-transfer"),
            )
        } finally {
            driver.close()
        }
    }

    /**
     * Accepted linked-refund parity: the preview's fixed arrival account and source amount drive
     * the real store to `Replaced`, the kind pair becomes `EXPENSE`/`REFUND_RECEIPT`, and the ONE
     * effective-refund relation records the new link (the existing read is the only relation read).
     */
    @Test
    fun thePreviewProjectionDrivesTheRealStoreToAnAcceptedLinkedRefund() {
        val (driver, database) = newDatabase()
        try {
            seedCatalog(driver)
            seedOrdinaryFormal(driver, "tx-parity-original", "EXPENSE", "out", 10_000L)
            seedImportLineage(
                driver = driver,
                transactionId = "tx-parity-original",
                suffix = "parity-original",
                direction = "out",
                sourceAmountMinor = 10_000L,
            )
            seedOrdinaryFormal(
                driver = driver,
                transactionId = "tx-parity-refund",
                kind = "INCOME",
                direction = "in",
                amountMinor = 3_000L,
                counterpartAccountId = incomeAccount.value,
            )
            seedImportLineage(
                driver = driver,
                transactionId = "tx-parity-refund",
                suffix = "parity-refund",
                direction = "in",
                sourceAmountMinor = 3_000L,
                decisionCategory = "category-salary",
                authorizedRouteSequence = 1L,
                route =
                    RouteSeed(
                        kind = IMPORT_ROUTE_REPLACEMENT_FALLBACK_SOURCE_ROUTE_KIND,
                        categoryId = "category-salary",
                        fundingAccountId = assetAccount.value,
                    ),
            )
            val adapter = previewAdapter(driver, database)
            val preview = available(adapter, "tx-parity-refund")

            val result =
                replaceFromPreview(
                    database = database,
                    driver = driver,
                    preview = preview,
                    requestId = "req-parity-refund",
                    refundOriginalTransactionId = TransactionId("tx-parity-original"),
                )
            val receipt = assertIs<ImportRouteReplacementResult.Replaced>(result).receipt
            assertEquals(preview.transactionId, receipt.transactionId)
            assertEquals(preview.latestRouteSequence + 1, receipt.routeSequence)
            assertEquals(IMPORT_ROUTE_REPLACEMENT_REFUND_ROUTE_KIND, receipt.routeKindStorage)
            assertEquals(
                1L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM ledger_transaction WHERE transaction_id='${preview.transactionId.value}' " +
                        "AND kind='EXPENSE' AND canonical_kind='REFUND_RECEIPT'",
                ),
            )
            val links =
                assertIs<EffectiveRefundLinksResult.Links>(
                    SqlDelightEffectiveRefunds(database)
                        .linkedRefunds(ledgerId, TransactionId("tx-parity-original")),
                ).links
            assertEquals(
                listOf(EffectiveRefundSource.ROUTE_REPLACEMENT to "tx-parity-refund"),
                links.map { link -> link.source to link.refundTransactionId.value },
            )
            assertEquals(
                ImportRouteReplacementPreviewReason.LATEST_ROUTE_NOT_CONFIRMED,
                notOffered(adapter, "tx-parity-refund"),
            )
        } finally {
            driver.close()
        }
    }

    /** Representative typed denials agree between the preview reason and the real store's code. */
    @Test
    fun thePreviewAndTheRealStoreAgreeOnRepresentativeGateDenials() {
        val (driver, database) = newDatabase()
        try {
            seedCatalog(driver)
            val adapter = previewAdapter(driver, database)

            // 1) Untrusted provider format (CMB): the server-side scope gate is shared.
            seedOrdinaryFormal(driver, "tx-deny-cmb", "EXPENSE", "out", 100L)
            seedImportLineage(driver, "tx-deny-cmb", "deny-cmb", sessionFormat = "cmb-csv")
            assertGateDenialParity(
                adapter = adapter,
                database = database,
                driver = driver,
                requestId = "req-deny-cmb",
                transactionId = "tx-deny-cmb",
                candidateSuffix = "deny-cmb",
                expectedLatestRouteSequence = 0,
                expectedCurrentVersionId = "tx-deny-cmb-v1",
                expectedReason = ImportRouteReplacementPreviewReason.SESSION_FORMAT_NOT_ALLOWED,
            )

            // 2) A newer route revision the creation confirmation did not authorize.
            seedOrdinaryFormal(driver, "tx-deny-route", "EXPENSE", "out", 100L)
            seedImportLineage(
                driver = driver,
                transactionId = "tx-deny-route",
                suffix = "deny-route",
                authorizedRouteSequence = 0L,
                route =
                    RouteSeed(
                        kind = "ordinary_expense",
                        categoryId = "category-food",
                        fundingAccountId = assetAccount.value,
                    ),
            )
            assertGateDenialParity(
                adapter = adapter,
                database = database,
                driver = driver,
                requestId = "req-deny-route",
                transactionId = "tx-deny-route",
                candidateSuffix = "deny-route",
                expectedLatestRouteSequence = 0,
                expectedCurrentVersionId = "tx-deny-route-v1",
                expectedReason = ImportRouteReplacementPreviewReason.LATEST_ROUTE_NOT_CONFIRMED,
            )

            // 3) A confirmed route kind that neither approved shape may start from.
            seedOrdinaryFormal(driver, "tx-deny-source", "EXPENSE", "out", 100L)
            seedImportLineage(
                driver = driver,
                transactionId = "tx-deny-source",
                suffix = "deny-source",
                authorizedRouteSequence = 1L,
                route =
                    RouteSeed(
                        kind = "account_transfer",
                        fromAccountId = assetAccount.value,
                        toAccountId = secondAssetAccount.value,
                    ),
            )
            assertGateDenialParity(
                adapter = adapter,
                database = database,
                driver = driver,
                requestId = "req-deny-source",
                transactionId = "tx-deny-source",
                candidateSuffix = "deny-source",
                expectedLatestRouteSequence = 1,
                expectedCurrentVersionId = "tx-deny-source-v1",
                expectedReason = ImportRouteReplacementPreviewReason.SOURCE_ROUTE_KIND,
            )
        } finally {
            driver.close()
        }
    }

    /**
     * The preview is bounded to the requested ledger: a transaction id from another ledger never
     * resolves through the ledger id the host passes.
     */
    @Test
    fun thePreviewIsLedgerScoped() {
        val (driver, database) = newDatabase()
        try {
            seedCatalog(driver)
            seedOrdinaryFormal(driver, "tx-scope", "EXPENSE", "out", 100L)
            seedImportLineage(driver, "tx-scope", "scope")
            val adapter = previewAdapter(driver, database)

            assertEquals(
                ImportRouteReplacementPreviewReason.NOT_IMPORT_CREATED,
                assertIs<ImportRouteReplacementPreviewResult.NotOffered>(
                    adapter.preview(LedgerId("ledger-other"), TransactionId("tx-scope")),
                ).reason,
            )
        } finally {
            driver.close()
        }
    }

    /** The exact codes the UI may key on are frozen; a rename is a breaking change. */
    @Test
    fun thePreviewCodesAreFrozenUiSafeLiterals() {
        assertEquals("NOT_IMPORT_CREATED", ImportRouteReplacementPreviewReason.NOT_IMPORT_CREATED.code)
        assertEquals("SESSION_FORMAT_UNVERIFIED", ImportRouteReplacementPreviewReason.SESSION_FORMAT_UNVERIFIED.code)
        assertEquals("REFUND_DEPENDENCY", ImportRouteReplacementPreviewReason.REFUND_DEPENDENCY.code)
        assertEquals("CURRENT_STATE_UNREADABLE", ImportRouteReplacementPreviewFailure.CURRENT_STATE_UNREADABLE.code)
        assertEquals("CATALOG_UNAVAILABLE", ImportRouteReplacementPreviewFailure.CATALOG_UNAVAILABLE.code)
        assertEquals("REFUND_RELATION_UNAVAILABLE", ImportRouteReplacementPreviewFailure.REFUND_RELATION_UNAVAILABLE.code)
        assertTrue(
            ImportRouteReplacementPreviewFailure.entries.all { it.code.none { ch -> ch.isWhitespace() } },
            "failure codes stay stable literal identifiers",
        )
    }

    /**
     * The reverse creation lineage is part of the commit gate, not just the preview: after a
     * healthy preview froze the request, a SECOND candidate confirmation naming the same
     * transaction makes the lineage ambiguous. The preview answers InvalidRead and the real store
     * rejects with zero allocated ids and zero request/command/version/kind/route mutation — the
     * writer never picks a confirmation row.
     */
    @Test
    fun aSecondCreationConfirmationForTheSameTransactionRejectsTheFrozenCommit() {
        val (driver, database) = newDatabase()
        try {
            seedCatalog(driver)
            seedOrdinaryFormal(driver, "tx-dup-lineage", "EXPENSE", "out", 1_234L)
            seedImportLineage(
                driver = driver,
                transactionId = "tx-dup-lineage",
                suffix = "dup-lineage",
                direction = "out",
                sourceAmountMinor = 1_234L,
            )
            val adapter = previewAdapter(driver, database)
            // The detail page's preview succeeds and freezes the commit request.
            val preview = available(adapter, "tx-dup-lineage")

            // A second candidate is confirmed into the SAME transaction (a real confirmation row
            // under its own request/candidate/status, so every FK and uniqueness constraint holds).
            seedImportLineage(
                driver = driver,
                transactionId = "tx-dup-lineage",
                suffix = "dup-lineage-extra",
                direction = "out",
                sourceAmountMinor = 1_234L,
            )
            assertEquals(
                ImportRouteReplacementPreviewFailure.CREATION_LINEAGE_UNREADABLE,
                invalidRead(adapter, "tx-dup-lineage"),
            )

            val (result, allocations) =
                replaceTransferFromPreviewCountingIds(
                    database = database,
                    driver = driver,
                    preview = preview,
                    requestId = "req-dup-lineage-commit",
                    transferCounterpartyId = secondAssetAccount,
                )
            val rejection = assertIs<ImportRouteReplacementResult.Rejected>(result)
            assertEquals("SPINE_ROUTE_REPLACEMENT_NOT_AUTHORIZED", rejection.diagnostic.code)
            assertEquals("CREATION_LINEAGE_AMBIGUOUS", rejection.detailCode)
            assertEquals(0, allocations, "the ambiguity is refused before any formal id is allocated")
            assertEquals(
                0L,
                queryCount(driver, "SELECT count(*) FROM import_request WHERE request_id='req-dup-lineage-commit'"),
                "the rejected claim rolled back",
            )
            listOf(
                "import_command_request",
                "import_command_item",
                "import_command_item_result",
                "import_command_receipt",
            ).forEach { table ->
                assertEquals(
                    0L,
                    queryCount(driver, "SELECT count(*) FROM $table WHERE request_id='req-dup-lineage-commit'"),
                    "$table must not retain the rejected attempt",
                )
            }
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM transaction_version WHERE transaction_id='tx-dup-lineage'"),
                "the transaction still carries only its initial version",
            )
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM ledger_transaction WHERE transaction_id='tx-dup-lineage' AND kind='EXPENSE'"),
                "the kind pair is untouched",
            )
            assertEquals(
                0L,
                queryCount(
                    driver,
                    "SELECT count(*) FROM import_candidate_route_revision WHERE candidate_id='candidate-dup-lineage'",
                ),
                "no route revision is appended",
            )
            assertEquals(1L, queryCount(driver, "SELECT count(*) FROM posting_set"))
            assertEquals(2L, queryCount(driver, "SELECT count(*) FROM posting"))
        } finally {
            driver.close()
        }
    }

    /**
     * Linked-refund source evidence is gated twice on the SAME rules: the preview refuses to offer
     * (or reports a typed invalid read) and the real store rejects the frozen request. Equal minor
     * units across a different ISO code are not the same money, and a stored Long precision outside
     * 0..18 must be range-checked before `.toInt()` instead of wrapping into a plausible scale.
     */
    @Test
    fun theLinkedRefundSourceCurrencyAndPrecisionAreExactAtBothGates() {
        val (driver, database) = newDatabase()
        try {
            seedCatalog(driver)
            val adapter = previewAdapter(driver, database)

            // (a) Same numeric minor units and precision, different currency CODE: an ordinary
            //     preview gate refusal plus the store's own currency gate.
            seedOrdinaryFormal(driver, "tx-cur-original", "EXPENSE", "out", 10_000L)
            seedOrdinaryFormal(
                driver = driver,
                transactionId = "tx-cur-fallback",
                kind = "INCOME",
                direction = "in",
                amountMinor = 3_000L,
                counterpartAccountId = incomeAccount.value,
            )
            seedImportLineage(
                driver = driver,
                transactionId = "tx-cur-fallback",
                suffix = "cur",
                direction = "in",
                sourceAmountMinor = 3_000L,
                sourceCurrencyCode = "USD",
                sourceCurrencyPrecision = 2L,
                decisionCategory = "category-salary",
                authorizedRouteSequence = 1L,
                route =
                    RouteSeed(
                        kind = IMPORT_ROUTE_REPLACEMENT_FALLBACK_SOURCE_ROUTE_KIND,
                        categoryId = "category-salary",
                        fundingAccountId = assetAccount.value,
                    ),
            )
            assertEquals(
                ImportRouteReplacementPreviewReason.SOURCE_AMOUNT_UNPROVABLE,
                notOffered(adapter, "tx-cur-fallback"),
            )
            val currencyCommit =
                replaceRaw(
                    database = database,
                    driver = driver,
                    requestId = "req-cur-commit",
                    candidateId = ImportCandidateId("candidate-cur"),
                    contentHash = "sha256:cur",
                    expectedLatestRouteSequence = 1,
                    expectedCurrentVersionId = "tx-cur-fallback-v1",
                    target = ImportRouteReplacementTarget.LinkedRefund(TransactionId("tx-cur-original"), assetAccount),
                )
            val currencyRejection = assertIs<ImportRouteReplacementResult.Rejected>(currencyCommit)
            assertEquals("SPINE_ROUTE_REPLACEMENT_TARGET_INVALID", currencyRejection.diagnostic.code)
            assertEquals("SOURCE_CURRENCY_NOT_EXACT", currencyRejection.detailCode)
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM transaction_version WHERE transaction_id='tx-cur-fallback'"),
            )
            assertEquals(
                0L,
                queryCount(driver, "SELECT count(*) FROM import_command_request WHERE request_id='req-cur-commit'"),
            )

            // (b) A malformed Long precision beyond the Int range: the preview answers the typed
            //     InvalidRead and the store rejects before any narrowing.
            seedOrdinaryFormal(driver, "tx-pre-original", "EXPENSE", "out", 10_000L)
            seedOrdinaryFormal(
                driver = driver,
                transactionId = "tx-pre-fallback",
                kind = "INCOME",
                direction = "in",
                amountMinor = 3_000L,
                counterpartAccountId = incomeAccount.value,
            )
            seedImportLineage(
                driver = driver,
                transactionId = "tx-pre-fallback",
                suffix = "pre",
                direction = "in",
                sourceAmountMinor = 3_000L,
                sourceCurrencyCode = "CNY",
                sourceCurrencyPrecision = 4_294_967_298L, // Narrows to the valid CNY precision 2.
                decisionCategory = "category-salary",
                authorizedRouteSequence = 1L,
                route =
                    RouteSeed(
                        kind = IMPORT_ROUTE_REPLACEMENT_FALLBACK_SOURCE_ROUTE_KIND,
                        categoryId = "category-salary",
                        fundingAccountId = assetAccount.value,
                    ),
            )
            assertEquals(
                ImportRouteReplacementPreviewFailure.CURRENCY_INVALID,
                invalidRead(adapter, "tx-pre-fallback"),
            )
            val precisionCommit =
                replaceRaw(
                    database = database,
                    driver = driver,
                    requestId = "req-pre-commit",
                    candidateId = ImportCandidateId("candidate-pre"),
                    contentHash = "sha256:pre",
                    expectedLatestRouteSequence = 1,
                    expectedCurrentVersionId = "tx-pre-fallback-v1",
                    target = ImportRouteReplacementTarget.LinkedRefund(TransactionId("tx-pre-original"), assetAccount),
                )
            val precisionRejection = assertIs<ImportRouteReplacementResult.Rejected>(precisionCommit)
            assertEquals("SPINE_ROUTE_REPLACEMENT_TARGET_INVALID", precisionRejection.diagnostic.code)
            assertEquals("SOURCE_PRECISION_OUT_OF_RANGE", precisionRejection.detailCode)
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM transaction_version WHERE transaction_id='tx-pre-fallback'"),
            )
            assertEquals(
                0L,
                queryCount(driver, "SELECT count(*) FROM import_command_request WHERE request_id='req-pre-commit'"),
            )
            // No route revision was appended by either denied attempt.
            assertEquals(
                0L,
                queryCount(driver, "SELECT count(*) FROM import_candidate_route_revision WHERE request_id IN ('req-cur-commit','req-pre-commit')"),
            )
        } finally {
            driver.close()
        }
    }

    /**
     * The preview's refund-dependency guard is a BOUNDED existence probe over the ONE relation
     * query (`LIMIT 1`), and it observes the same effective filter as the full read: an effective
     * link is Present, a voided link is Absent (the transfer is offered again), a malformed link is
     * Present (still fail-closed), and a failed read is Rejected — never Absent. The write gate
     * keeps the full validation, so a malformed link is still diagnosed as
     * `REFUND_DEPENDENCY_MALFORMED_LINK`.
     */
    @Test
    fun thePreviewRefundDependencyProbeIsBoundedAndFailClosed() {
        val (driver, database) = newDatabase()
        try {
            seedCatalog(driver)
            seedOrdinaryFormal(driver, "tx-probe-transfer", "EXPENSE", "out", 1_234L)
            seedImportLineage(
                driver = driver,
                transactionId = "tx-probe-transfer",
                suffix = "probe-transfer",
                direction = "out",
                sourceAmountMinor = 1_234L,
            )
            val adapter = previewAdapter(driver, database)
            val refunds = SqlDelightEffectiveRefunds(database)

            // No relation yet: Absent, and the transfer preview is available.
            assertEquals(
                EffectiveRefundPresenceResult.Absent,
                refunds.hasEffectiveRefundLink(ledgerId, TransactionId("tx-probe-transfer")),
            )
            assertIs<ImportRouteReplacementPreviewOffer.CompleteOwnTransfer>(available(adapter, "tx-probe-transfer").offer)

            // One effective manual link: Present (well-formed) and the preview hides the entry.
            seedEffectiveManualRefund(driver, "tx-probe-transfer", "tx-probe-refund", 3_000L)
            assertEquals(
                EffectiveRefundPresenceResult.Present,
                refunds.hasEffectiveRefundLink(ledgerId, TransactionId("tx-probe-transfer")),
            )
            assertEquals(
                ImportRouteReplacementPreviewReason.REFUND_DEPENDENCY,
                notOffered(adapter, "tx-probe-transfer"),
            )

            // The effective predicate is observed: voiding the refund releases the dependency.
            seedVoid(driver, "tx-probe-refund")
            assertEquals(
                EffectiveRefundPresenceResult.Absent,
                refunds.hasEffectiveRefundLink(ledgerId, TransactionId("tx-probe-transfer")),
            )
            assertIs<ImportRouteReplacementPreviewOffer.CompleteOwnTransfer>(available(adapter, "tx-probe-transfer").offer)

            // A malformed link (canonical kind is not REFUND_RECEIPT) is still PRESENT for the
            // bounded probe — the fanout never becomes "no dependency" — while the full write gate
            // keeps its exact malformed diagnostic.
            seedEffectiveManualRefund(
                driver = driver,
                originalTransactionId = "tx-probe-transfer",
                refundTransactionId = "tx-probe-malformed-refund",
                refundAmountMinor = 1_000L,
                canonicalKind = null,
            )
            assertEquals(
                EffectiveRefundPresenceResult.Present,
                refunds.hasEffectiveRefundLink(ledgerId, TransactionId("tx-probe-transfer")),
            )
            assertEquals(
                EffectiveRefundLinksResult.Rejected(EffectiveRefundFailureCode.MALFORMED_LINK),
                refunds.linkedRefunds(ledgerId, TransactionId("tx-probe-transfer")),
            )
            assertEquals(
                ImportRouteReplacementPreviewReason.REFUND_DEPENDENCY,
                notOffered(adapter, "tx-probe-transfer"),
            )
            val malformedCommit =
                replaceRaw(
                    database = database,
                    driver = driver,
                    requestId = "req-malformed-transfer",
                    candidateId = ImportCandidateId("candidate-probe-transfer"),
                    contentHash = "sha256:probe-transfer",
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = "tx-probe-transfer-v1",
                    target = ImportRouteReplacementTarget.CompleteOwnTransfer(assetAccount, secondAssetAccount),
                )
            val malformedRejection = assertIs<ImportRouteReplacementResult.Rejected>(malformedCommit)
            assertEquals("SPINE_ROUTE_REPLACEMENT_NOT_AUTHORIZED", malformedRejection.diagnostic.code)
            assertEquals("REFUND_DEPENDENCY_MALFORMED_LINK", malformedRejection.detailCode)
            assertEquals(
                1L,
                queryCount(driver, "SELECT count(*) FROM transaction_version WHERE transaction_id='tx-probe-transfer'"),
            )

            // A failed relation read is Rejected, never Absent.
            val brokenDriver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
            LedgerDatabase.Schema.create(brokenDriver)
            val brokenDatabase = LedgerDatabase(brokenDriver)
            brokenDriver.close()
            assertIs<EffectiveRefundPresenceResult.Rejected>(
                SqlDelightEffectiveRefunds(brokenDatabase).hasEffectiveRefundLink(ledgerId, TransactionId("tx-probe-transfer")),
            )
        } finally {
            driver.close()
        }
    }
}
