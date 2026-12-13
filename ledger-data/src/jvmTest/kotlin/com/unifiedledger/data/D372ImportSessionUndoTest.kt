package com.unifiedledger.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.CatalogAdmissionReader
import com.unifiedledger.application.ConfirmationId
import com.unifiedledger.application.ExecuteRestoreTransaction
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ImportSessionUndoBlock
import com.unifiedledger.application.ImportSessionUndoBlockKind
import com.unifiedledger.application.ImportSessionUndoIdSource
import com.unifiedledger.application.ImportSessionUndoMember
import com.unifiedledger.application.ImportSessionUndoPreviewResult
import com.unifiedledger.application.ImportSessionUndoRefundDependency
import com.unifiedledger.application.ImportSessionUndoRefundDependencyReader
import com.unifiedledger.application.ImportSessionUndoRejectionCode
import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.application.ImportSessionUndoResult
import com.unifiedledger.application.ImportSessionUndoVoidIds
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.QueryRecycleBin
import com.unifiedledger.application.RecycleBinResult
import com.unifiedledger.application.RecycleBinRow
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.VoidTransactionRequest
import com.unifiedledger.application.VoidTransactionResult
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.P705FailureCode
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.domain.VoidReasonCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * D-372 batch 5 whole-session undo against a real SQLite database.
 *
 * Every test seeds the persisted import chain directly (session header and items, source,
 * candidate, creation confirmation, transaction/version/posting) so the undo path is exercised
 * without the parser or the confirmation use cases. The assertions cover member enumeration of a
 * partially successful session, the fixed void reason, current history untouched, equivalent
 * replay, every blocking dependency, fail-closed refund seam, the write transaction's member-set
 * CAS, all-or-nothing rollback when a member write fails after earlier members already wrote
 * inside the transaction, the three zero-write defensive verdicts (unknown session, zero-member
 * authorization, repeated commit of one session), and the product-written undo → recycle-bin →
 * restore chain of an import refund.
 */
class D372ImportSessionUndoTest {
    private val ledgerId = LedgerId("ledger-import-undo")
    private val inputRef = "session-undo-1"
    private val occurredAt = "2026-08-21T09:00:00Z"
    private val clock = LedgerClock { Instant.parse("2026-12-03T00:00:00Z") }

    private fun newDatabase(): LedgerDatabase {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        LedgerDatabase.Schema.create(driver)
        return LedgerDatabase(driver)
    }

    private fun store(
        database: LedgerDatabase,
        refundDependencyReader: ImportSessionUndoRefundDependencyReader = knownRefundReader(),
    ): SqlDelightImportSessionUndoStore = SqlDelightImportSessionUndoStore(database, refundDependencyReader, clock)

    private fun failClosedRefundReader(): ImportSessionUndoRefundDependencyReader = ImportSessionUndoRefundDependencyReader { _, _ -> ImportSessionUndoRefundDependency.Unavailable }

    private fun knownRefundReader(
        vararg links: Pair<String, String>,
    ): ImportSessionUndoRefundDependencyReader =
        ImportSessionUndoRefundDependencyReader { _, originalTransactionIds ->
            ImportSessionUndoRefundDependency.Known(
                originalTransactionIds.associateWith { originalTransactionId ->
                    links.filter { it.first == originalTransactionId }.map { it.second }
                },
            )
        }

    private data class MemberSeed(
        val suffix: String,
        val confirmed: Boolean = true,
        val extraVersions: Int = 0,
        val routeSequence: Long = 0L,
        val annotationRevision: Boolean = false,
        val voided: Boolean = false,
        val restored: Boolean = false,
        val reconciliationStatus: String? = null,
        val activeEvidence: Boolean = false,
        val persistSessionItem: Boolean = true,
        val receiptProof: Boolean = false,
        val itemInputRef: String? = null,
        val itemOrdinal: Int? = null,
        val itemRequestId: String? = null,
        val itemDisposition: String = "intaken",
        val skipCurrentVersion: Boolean = false,
        val skipInitialVersion: Boolean = false,
        val kind: String = "EXPENSE",
    )

    private fun seedHeader(
        database: LedgerDatabase,
        expectedRecordCount: Int,
    ) {
        database.ledgerQueries.insertImportSession(
            ledgerId.value,
            inputRef,
            "wechat_xlsx",
            expectedRecordCount.toLong(),
            occurredAt,
        )
    }

    private fun seedMember(
        database: LedgerDatabase,
        ordinal: Int,
        seed: MemberSeed,
    ) {
        val suffix = seed.suffix
        val intakeRequestId = "intake-$suffix"
        val confirmRequestId = "confirm-$suffix"
        val sourceId = "source-$suffix"
        val candidateId = "candidate-$suffix"
        val statusId = "status-$suffix-1"
        val confirmedStatusId = "status-$suffix-2"
        val transactionId = "transaction-$suffix"
        val initialVersionId = "version-$suffix-1"
        val initialPostingSetId = "set-$suffix-1"
        val initialPostingId = "posting-$suffix-1"
        database.ledgerQueries.claimImportRequest(ledgerId.value, intakeRequestId, "intake")
        database.ledgerQueries.insertImportSourceRecord(
            ledgerId.value,
            sourceId,
            intakeRequestId,
            inputRef,
            ordinal.toLong(),
            "ordinary_flow_source",
            "hash-$suffix",
            1L,
            "valid_complete",
            1_000L,
            "CNY",
            2L,
            occurredAt,
            "out",
            "交易成功",
            "SETTLED",
            "seed-rule",
            1L,
            occurredAt,
            // D-376 batch 1: the readable columns stay NULL for this synthetic seed.
            null,
            null,
            null,
            null,
            null,
        )
        database.ledgerQueries.insertImportCandidate(
            ledgerId.value,
            candidateId,
            sourceId,
            "ordinary_flow",
            "1.00",
            "ordinary_flow_source",
            1L,
        )
        database.ledgerQueries.insertImportStatusHistory(
            ledgerId.value,
            candidateId,
            1L,
            statusId,
            "pending_confirmation",
            intakeRequestId,
            "creation",
        )
        if (seed.confirmed) {
            database.ledgerQueries.claimImportRequest(ledgerId.value, confirmRequestId, "confirm_candidate")
            database.ledgerQueries.insertImportDecisionSnapshot(
                ledgerId.value,
                confirmRequestId,
                "confirm",
                candidateId,
                "hash-$suffix",
                "category-$suffix",
                "account-$suffix",
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                occurredAt,
                seed.routeSequence,
            )
            database.ledgerQueries.insertImportStatusHistory(
                ledgerId.value,
                candidateId,
                2L,
                confirmedStatusId,
                "confirmed",
                confirmRequestId,
                "creation",
            )
            database.ledgerQueries.insertTransaction(transactionId, ledgerId.value, seed.kind)
            database.ledgerQueries.insertImportConfirmation(
                ledgerId.value,
                "confirmation-$suffix",
                confirmRequestId,
                candidateId,
                confirmedStatusId,
                transactionId,
                "creation",
                occurredAt,
            )
            // A corrupted creation lineage can have no version 1 while another version exists.
            // The row is kept readable so the precheck must report MEMBER_NOT_CREATED instead of
            // dropping the member or tripping a foreign-key edge.
            val initialVersionNumber = if (seed.skipInitialVersion) 2L else 1L
            database.ledgerQueries.insertPostingSet(initialPostingSetId, ledgerId.value)
            database.ledgerQueries.insertTransactionVersion(
                initialVersionId,
                transactionId,
                ledgerId.value,
                initialVersionNumber,
                initialPostingSetId,
                occurredAt,
                occurredAt,
                occurredAt,
                "imported",
            )
            database.ledgerQueries.insertPosting(
                initialPostingId,
                initialPostingSetId,
                ledgerId.value,
                0L,
                "account-$suffix",
                -1_000L,
                "CNY",
                2L,
            )
            var currentVersionId = initialVersionId
            for (number in (initialVersionNumber + 1)..(1 + seed.extraVersions)) {
                val versionId = "version-$suffix-$number"
                val postingSetId = "set-$suffix-$number"
                database.ledgerQueries.insertPostingSet(postingSetId, ledgerId.value)
                database.ledgerQueries.insertTransactionVersion(
                    versionId,
                    transactionId,
                    ledgerId.value,
                    number.toLong(),
                    postingSetId,
                    occurredAt,
                    occurredAt,
                    occurredAt,
                    "corrected",
                )
                database.ledgerQueries.insertPosting(
                    "posting-$suffix-$number",
                    postingSetId,
                    ledgerId.value,
                    0L,
                    "account-$suffix",
                    -900L,
                    "CNY",
                    2L,
                )
                currentVersionId = versionId
            }
            if (!seed.skipCurrentVersion) {
                database.ledgerQueries.insertTransactionCurrentVersion(
                    transactionId,
                    ledgerId.value,
                    currentVersionId,
                )
            }
            if (seed.annotationRevision) {
                database.ledgerQueries.insertTransactionAnnotationRevision(
                    ledgerId.value,
                    transactionId,
                    1L,
                    initialVersionId,
                    null,
                    "annotation-request-$suffix",
                    occurredAt,
                )
            }
            if (seed.voided) {
                val voidRequestId = "seed-void-request-$suffix"
                database.ledgerQueries.claimTransactionVoidRequest(
                    ledgerId.value,
                    voidRequestId,
                    transactionId,
                    "void",
                    "mis_entered",
                    "seed void",
                    "explicit_manual_save",
                )
                database.ledgerQueries.insertTransactionVoidFact(
                    ledgerId.value,
                    transactionId,
                    1L,
                    "seed-void-fact-$suffix",
                    "void",
                    "mis_entered",
                    "seed void",
                    voidRequestId,
                    "seed-void-confirmation-$suffix",
                    occurredAt,
                )
                database.ledgerQueries.insertTransactionVoidReceipt(
                    ledgerId.value,
                    voidRequestId,
                    "seed-void-confirmation-$suffix",
                    transactionId,
                    "seed-void-fact-$suffix",
                    "void",
                )
            }
            if (seed.restored) {
                val voidRequestId = "seed-void-request-$suffix"
                database.ledgerQueries.claimTransactionVoidRequest(
                    ledgerId.value,
                    voidRequestId,
                    transactionId,
                    "void",
                    "mis_entered",
                    "seed void",
                    "explicit_manual_save",
                )
                database.ledgerQueries.insertTransactionVoidFact(
                    ledgerId.value,
                    transactionId,
                    1L,
                    "seed-void-fact-$suffix",
                    "void",
                    "mis_entered",
                    "seed void",
                    voidRequestId,
                    "seed-void-confirmation-$suffix",
                    occurredAt,
                )
                database.ledgerQueries.insertTransactionVoidReceipt(
                    ledgerId.value,
                    voidRequestId,
                    "seed-void-confirmation-$suffix",
                    transactionId,
                    "seed-void-fact-$suffix",
                    "void",
                )
                val restoreRequestId = "seed-restore-request-$suffix"
                database.ledgerQueries.claimTransactionVoidRequest(
                    ledgerId.value,
                    restoreRequestId,
                    transactionId,
                    "restore",
                    "mis_entered",
                    "seed restore",
                    "explicit_manual_save",
                )
                database.ledgerQueries.insertTransactionVoidFact(
                    ledgerId.value,
                    transactionId,
                    2L,
                    "seed-restore-fact-$suffix",
                    "restore",
                    "mis_entered",
                    "seed restore",
                    restoreRequestId,
                    "seed-restore-confirmation-$suffix",
                    occurredAt,
                )
                database.ledgerQueries.insertTransactionVoidReceipt(
                    ledgerId.value,
                    restoreRequestId,
                    "seed-restore-confirmation-$suffix",
                    transactionId,
                    "seed-restore-fact-$suffix",
                    "restore",
                )
            }
            seed.reconciliationStatus?.let { status ->
                database.ledgerQueries.insertP408PostingReconciliation(
                    ledgerId.value,
                    "reconciliation-$suffix",
                    initialPostingId,
                )
                // The projection's guard requires the history row for the sequence it claims, so the
                // seed writes the same rows the reconciliation store writes before it moves the
                // projection: the (1, PENDING) creation row, then the (2, target) transition.
                database.ledgerQueries.insertP408PostingReconciliationHistory(
                    ledgerId.value,
                    "reconciliation-$suffix",
                    1L,
                    "PENDING",
                    null,
                    "reconciliation-request-$suffix",
                    occurredAt,
                )
                if (status != "PENDING") {
                    database.ledgerQueries.insertP408PostingReconciliationHistory(
                        ledgerId.value,
                        "reconciliation-$suffix",
                        2L,
                        status,
                        null,
                        "reconciliation-request-$suffix",
                        occurredAt,
                    )
                    database.ledgerQueries.updateP408PostingReconciliation(
                        status,
                        2L,
                        ledgerId.value,
                        "reconciliation-$suffix",
                    )
                }
            }
            if (seed.activeEvidence) {
                val linkRequestId = "link-request-$suffix"
                database.ledgerQueries.claimP408ReconciliationRequest(
                    ledgerId.value,
                    linkRequestId,
                    "confirm_link",
                    "fingerprint-$suffix",
                )
                database.ledgerQueries.insertImportEvidence(
                    ledgerId.value,
                    "evidence-$suffix",
                    sourceId,
                    "source_observation",
                    occurredAt,
                )
                database.ledgerQueries.insertP408EvidenceLink(
                    ledgerId.value,
                    "link-$suffix",
                    "evidence-$suffix",
                    initialPostingId,
                    transactionId,
                    "real_account_posting",
                    1L,
                    "exact",
                    candidateId,
                    linkRequestId,
                    occurredAt,
                )
                database.ledgerQueries.insertP408EvidenceLinkHistory(
                    ledgerId.value,
                    "link-$suffix",
                    1L,
                    "active",
                    "confirmed",
                    linkRequestId,
                    occurredAt,
                )
            }
            if (seed.receiptProof) {
                // The authoritative intake receipt the batch-5 recovery projection trusts: it is
                // accepted and names this very source, so the source proves its own commit even
                // when no session item was ever flushed.
                database.ledgerQueries.insertImportReceipt(
                    ledgerId.value,
                    intakeRequestId,
                    "accepted",
                    sourceId,
                    "evidence-$suffix",
                    candidateId,
                    null,
                    null,
                )
            }
        }
        if (seed.persistSessionItem) {
            database.ledgerQueries.insertImportSessionItem(
                ledgerId.value,
                seed.itemInputRef ?: inputRef,
                (seed.itemOrdinal ?: ordinal).toLong(),
                seed.itemRequestId ?: intakeRequestId,
                sourceId,
                seed.itemDisposition,
                1L,
                null,
                null,
                null,
                null,
            )
        }
    }

    private fun seedParserRejectedRow(
        database: LedgerDatabase,
        ordinal: Int,
    ) {
        database.ledgerQueries.insertImportSessionItem(
            ledgerId.value,
            inputRef,
            ordinal.toLong(),
            null,
            null,
            "parser_rejected",
            0L,
            "IMPORT_ROW_NOT_RECOGNIZED",
            "ERROR",
            "ROW",
            null,
        )
    }

    private fun seedRouteRevision(
        database: LedgerDatabase,
        suffix: String,
    ) {
        database.ledgerQueries.claimImportRequest(ledgerId.value, "route-request-$suffix", "confirm_candidate")
        database.ledgerQueries.insertImportRouteRevision(
            ledgerId.value,
            "candidate-$suffix",
            1L,
            "route-request-$suffix",
            null,
            "ordinary_expense",
            "hash-$suffix",
            "category-$suffix",
            "account-$suffix",
            null,
            null,
            null,
            null,
            occurredAt,
        )
    }

    private fun requestOf(
        preview: ImportSessionUndoPreviewResult.Available,
        requestId: String,
    ): ImportSessionUndoRequest =
        ImportSessionUndoRequest(
            ledgerId = ledgerId,
            requestId = RequestId(requestId),
            inputRef = preview.scopeId,
            members = preview.members,
            confirmation = ExplicitManualSave,
        )

    private class SequentialIdSource(
        private val prefix: String = "member",
    ) : ImportSessionUndoIdSource {
        private var next = 0

        override fun next(count: Int): List<ImportSessionUndoVoidIds> =
            List(count) {
                next += 1
                ImportSessionUndoVoidIds(
                    memberRequestId = RequestId("$prefix-request-$next"),
                    confirmationId = ConfirmationId("$prefix-confirmation-$next"),
                    factId = "$prefix-fact-$next",
                )
            }
    }

    /**
     * Restore fixture: one import session holding a confirmed `EXPENSE` member and the canonical
     * `REFUND_RECEIPT` the import spine links to it (one positive arrival leg on the refund's credit
     * liability account, one negative mirror on the original's inherited expense account). Both
     * sources, intaken items and creation confirmations live under [sessionRef], so the undo store
     * enumerates exactly these two members and the refund relation names a member (no external
     * dependency). The rows are the same named writes the product writers use; only the test-local
     * session shell is assembled here.
     */
    private fun seedBatchUndoRefundSession(
        harness: P705Database,
        sessionRef: String,
        originalTransactionId: String,
        refundTransactionId: String,
        refundAmountMinor: Long,
    ) {
        val ledger = P705Fixture.ledgerId
        harness.database.ledgerQueries.insertImportSession(
            ledger.value,
            sessionRef,
            "wechat_xlsx",
            2L,
            P705Fixture.marchStatistics.toString(),
        )
        harness.insertOrdinaryExpense(originalTransactionId, amountMinor = 10_000L)
        harness.insertImportCreationConfirmation(
            originalTransactionId,
            inputRef = sessionRef,
            recordOrdinal = 0L,
        )

        val refundSuffix = refundTransactionId.removePrefix("tx-")
        val postingSetId = "$refundTransactionId-posting-set-1"
        val versionId = "$refundTransactionId-version-1"
        val liabilityAccountId = "liability-p705-$refundSuffix"
        harness.database.ledgerQueries.insertTransaction(
            refundTransactionId,
            ledger.value,
            TransactionKind.REFUND_RECEIPT.name,
        )
        harness.database.ledgerQueries.insertPostingSet(postingSetId, ledger.value)
        harness.database.ledgerQueries.insertTransactionVersion(
            versionId,
            refundTransactionId,
            ledger.value,
            1L,
            postingSetId,
            P705Fixture.marchStatistics.toString(),
            P705Fixture.marchStatistics.toString(),
            P705Fixture.marchStatistics.toString(),
            "refund receipt",
        )
        listOf(
            liabilityAccountId to refundAmountMinor,
            P705Fixture.expenseAccount.value to -refundAmountMinor,
        ).forEachIndexed { index, (accountId, amountMinor) ->
            harness.database.ledgerQueries.insertPosting(
                "$refundTransactionId-posting-$index",
                postingSetId,
                ledger.value,
                index.toLong(),
                accountId,
                amountMinor,
                P705Fixture.cny.code,
                P705Fixture.cny.precision.toLong(),
            )
        }
        harness.database.ledgerQueries.insertTransactionCurrentVersion(refundTransactionId, ledger.value, versionId)
        harness.insertImportCreationConfirmation(
            refundTransactionId,
            inputRef = sessionRef,
            recordOrdinal = 1L,
            recordKind = "credit_expense_source",
            contractVersion = 3L,
            candidateKind = "credit_expense",
        )
        harness.database.ledgerQueries.insertImportCandidatePaymentProfile(
            ledger_id = ledger.value,
            candidate_id = "candidate-p705-$refundSuffix",
            variant = "credit_expense_refund",
            asset_leg_kind_token = null,
            credit_leg_kind_token = "credit",
        )
        // The legacy creation snapshot (route 0) is the shape the batch-3 effective-refund relation
        // reads: that arm only counts a decision whose route_sequence is 0.
        harness.database.ledgerQueries.insertImportDecisionSnapshot(
            ledger_id = ledger.value,
            request_id = "request-p705-$refundSuffix",
            decision = "confirm",
            candidate_id = "candidate-p705-$refundSuffix",
            expected_content_hash = "content-hash-p705",
            category_id = P705Fixture.food.value,
            funding_account_id = null,
            from_account_id = null,
            to_account_id = null,
            credit_liability_account_id = liabilityAccountId,
            asset_account_id = null,
            original_transaction_id = originalTransactionId,
            asset_leg_minor = null,
            credit_leg_minor = null,
            explicit_confirmed_at = P705Fixture.marchStatistics.toString(),
            route_sequence = 0L,
        )

        // The items mirror each source's physical ordinal and owner request, which is what the undo
        // precheck compares to decide that each claim proves the very source row it names.
        val originalSuffix = originalTransactionId.removePrefix("tx-")
        harness.database.ledgerQueries.insertImportSessionItem(
            ledger.value,
            sessionRef,
            0L,
            "request-p705-$originalSuffix",
            "source-p705-$originalSuffix",
            "intaken",
            1L,
            null,
            null,
            null,
            null,
        )
        harness.database.ledgerQueries.insertImportSessionItem(
            ledger.value,
            sessionRef,
            1L,
            "request-p705-$refundSuffix",
            "source-p705-$refundSuffix",
            "intaken",
            1L,
            null,
            null,
            null,
            null,
        )
    }

    private fun qr01Catalog(liabilityAccountId: AccountId): LedgerCatalog {
        val fixture = P705Fixture.catalog()
        return when (
            val result =
                LedgerCatalog.create(
                    accounts =
                        fixture.accounts +
                            Account(
                                liabilityAccountId,
                                P705Fixture.ledgerId,
                                AccountKind.LIABILITY,
                                P705Fixture.cny,
                                ownedByUser = true,
                                realAccount = true,
                                name = "退款信用",
                            ),
                    categories = fixture.categories,
                )
        ) {
            is DomainResult.Success -> result.value
            is DomainResult.Failure -> error("the refund restore catalog must be valid")
        }
    }

    private fun restoreTransaction(
        harness: P705Database,
        ledger: LedgerId,
        ids: P705Ids,
        transactionId: String,
        catalog: LedgerCatalog,
    ): VoidTransactionResult =
        ExecuteRestoreTransaction(
            harness.voidPort,
            ids.voidSource,
            fixedClock(Instant.parse("2026-12-04T00:00:00Z")),
            CatalogAdmissionReader { catalog },
        ).execute(
            VoidTransactionRequest(
                ledgerId = ledger,
                requestId = ids.requestId(),
                transactionId = TransactionId(transactionId),
                reason = VoidReason(VoidReasonCode.VOIDED_IN_ERROR, "restore after batch undo"),
                confirmation = ExplicitManualSave,
            ),
        )

    private fun recycleBinRows(
        harness: P705Database,
        ledger: LedgerId,
        catalog: LedgerCatalog,
    ): List<RecycleBinRow> = assertIs<RecycleBinResult.Success>(QueryRecycleBin(harness.readAdapter, ledger, catalog).query()).rows

    private fun voidFactKinds(
        harness: P705Database,
        transactionId: String,
    ): List<String> =
        harness.ledgerQueryTexts(
            "SELECT fact_kind FROM transaction_void_fact WHERE transaction_id = '$transactionId' ORDER BY sequence",
        )

    @Test
    fun previewEnumeratesOnlyFormalMembersOfAPartiallySuccessfulSession() {
        val database = newDatabase()
        seedHeader(database, 3)
        seedMember(database, 0, MemberSeed("confirmed"))
        seedMember(database, 1, MemberSeed("pending", confirmed = false))
        seedParserRejectedRow(database, 2)

        val preview =
            assertIs<ImportSessionUndoPreviewResult.Available>(
                store(database).preview(ledgerId, inputRef),
            )

        assertEquals(listOf("candidate-confirmed"), preview.members.map { it.candidateId })
        assertEquals(emptyList<ImportSessionUndoBlock>(), preview.blocks)
        assertTrue(preview.fingerprint.startsWith("sha256:"))
        assertEquals(0, database.ledgerQueries.countTransactionVoidRequests().executeAsOne())
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoCommandRequests(ledgerId.value).executeAsOne())
    }

    @Test
    fun undoAppendsFixedReasonVoidAndLeavesCandidateSourceAndBalanceHistoryIntact() {
        val database = newDatabase()
        seedHeader(database, 1)
        seedMember(database, 0, MemberSeed("confirmed"))
        val store = store(database)
        val sessionItems = SqlDelightImportSessionItemStore(database)
        // Restore evidence: before the undo the confirmed row's transaction is effective.
        val beforeUndo = sessionItems.readSession(ledgerId, inputRef)!!
        assertEquals(true, beforeUndo.items.single().confirmedEffective)
        assertEquals(1, beforeUndo.confirmedCount)
        assertEquals(1, beforeUndo.effectiveConfirmedCount)
        assertEquals(0, beforeUndo.voidedConfirmedCount)
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))
        val request = requestOf(preview, "undo-request-1")
        val balanceBefore = database.ledgerQueries.currentAccountBalanceSums(ledgerId.value).executeAsList()
        val statusesBefore =
            database.ledgerQueries
                .selectImportStatusHistoryByCandidate(ledgerId.value, "candidate-confirmed")
                .executeAsList()

        val result = store.commitOnce(request) { count -> SequentialIdSource().next(count) }

        val receipt = assertIs<ImportSessionUndoResult.Created>(result).receipt
        assertEquals(listOf("transaction-confirmed"), receipt.voidedTransactionIds)
        assertEquals(Instant.parse("2026-12-03T00:00:00Z"), receipt.createdAt)

        val facts =
            database.ledgerQueries
                .transactionVoidFactsForTransaction(ledgerId.value, "transaction-confirmed")
                .executeAsList()
        assertEquals(1, facts.size)
        assertEquals(1L, facts.single().sequence)
        assertEquals("void", facts.single().fact_kind)
        assertEquals("mis_entered", facts.single().reason_code)
        assertEquals("撤销错误导入", facts.single().reason_note)
        assertEquals("member-request-1", facts.single().request_id)
        assertEquals("member-confirmation-1", facts.single().confirmation_id)

        assertEquals(
            0L,
            database.ledgerQueries.transactionEffectiveState(ledgerId.value, "transaction-confirmed").executeAsOne(),
        )
        assertEquals(
            emptyList(),
            database.ledgerQueries.currentAccountBalanceSums(ledgerId.value).executeAsList(),
        )
        assertTrue(balanceBefore.isNotEmpty())
        assertTrue(
            database.ledgerQueries
                .voidedTransactionRowsForLedger(ledgerId.value)
                .executeAsList()
                .any { it.transaction_id == "transaction-confirmed" },
        )
        assertFalse(
            database.ledgerQueries
                .effectiveTransactionIdsForLedger(ledgerId.value)
                .executeAsList()
                .contains("transaction-confirmed"),
        )

        // Candidate and source stay byte-identical: undo appends void facts only.
        assertEquals(
            statusesBefore,
            database.ledgerQueries
                .selectImportStatusHistoryByCandidate(ledgerId.value, "candidate-confirmed")
                .executeAsList(),
        )
        val source =
            database.ledgerQueries
                .selectImportSourceForCandidate(ledgerId.value, "candidate-confirmed")
                .executeAsOne()
        assertEquals("hash-confirmed", source.content_hash)
        assertEquals(
            2,
            database.ledgerQueries
                .selectImportStatusHistoryByCandidate(ledgerId.value, "candidate-confirmed")
                .executeAsList()
                .size,
        )

        val command =
            database.importSessionUndoQueries
                .selectImportSessionUndoCommandRequest(ledgerId.value, "undo-request-1")
                .executeAsOne()
        assertEquals("session_undo", command.kind)
        assertEquals(inputRef, command.scope_id)
        assertEquals(preview.fingerprint, command.request_fingerprint)

        val items =
            database.importSessionUndoQueries
                .selectImportSessionUndoCommandItems(ledgerId.value, "undo-request-1")
                .executeAsList()
        assertEquals(1, items.size)
        assertEquals("candidate-confirmed", items.single().candidate_id)
        assertEquals("version-confirmed-1", items.single().expected_current_version_id)
        assertEquals(0L, items.single().expected_route_sequence)
        assertEquals(0L, items.single().expected_void_sequence)
        assertEquals(1, database.importSessionUndoQueries.countImportSessionUndoItemResults(ledgerId.value).executeAsOne())
        assertEquals(1, database.importSessionUndoQueries.countImportSessionUndoCommandReceipts(ledgerId.value).executeAsOne())

        // The undo appends a void fact, so the same recovery read now reports the row's
        // confirmation as no longer effective while the confirmation itself never changed.
        val afterUndo = sessionItems.readSession(ledgerId, inputRef)!!
        assertEquals(false, afterUndo.items.single().confirmedEffective)
        assertEquals(1, afterUndo.confirmedCount)
        assertEquals(0, afterUndo.effectiveConfirmedCount)
        assertEquals(1, afterUndo.voidedConfirmedCount)
    }

    @Test
    fun equivalentReplayReturnsTheOriginalReceiptWithoutWritingAndAChangedBatchConflicts() {
        val database = newDatabase()
        seedHeader(database, 2)
        seedMember(database, 0, MemberSeed("alpha"))
        seedMember(database, 1, MemberSeed("beta"))
        val store = store(database)
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))
        val request = requestOf(preview, "undo-replay")
        assertIs<ImportSessionUndoResult.Created>(store.commitOnce(request) { count -> SequentialIdSource().next(count) })

        val replay =
            assertIs<ImportSessionUndoResult.NoChange>(
                store.commitOnce(request) { error("a replay must not allocate ids") },
            )
        assertEquals(setOf("transaction-alpha", "transaction-beta"), replay.receipt.voidedTransactionIds.toSet())
        assertEquals(2, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
        assertEquals(1, database.importSessionUndoQueries.countImportSessionUndoCommandRequests(ledgerId.value).executeAsOne())

        // A same-id request with a different member snapshot is an identity conflict, not a wider undo.
        val narrowed = request.copy(members = request.members.filter { it.candidateId == "candidate-alpha" })
        assertIs<ImportSessionUndoResult.RequestIdentityConflict>(store.commitOnce(narrowed) { count -> SequentialIdSource().next(count) })
        assertEquals(2, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
        assertEquals(1, database.importSessionUndoQueries.countImportSessionUndoCommandRequests(ledgerId.value).executeAsOne())
    }

    @Test
    fun previewReportsEveryBlockingReasonAndCommitWritesNothing() {
        val database = newDatabase()
        seedHeader(database, 8)
        seedMember(database, 0, MemberSeed("later-version", extraVersions = 1))
        seedMember(database, 1, MemberSeed("route-changed"))
        seedRouteRevision(database, "route-changed")
        seedMember(database, 2, MemberSeed("annotated", annotationRevision = true))
        seedMember(database, 3, MemberSeed("voided", voided = true))
        seedMember(database, 4, MemberSeed("reconciled", reconciliationStatus = "CHECKED"))
        seedMember(database, 5, MemberSeed("evidenced", activeEvidence = true))
        seedMember(database, 6, MemberSeed("refunded"))
        seedMember(database, 7, MemberSeed("clean"))
        val store = store(database, knownRefundReader("transaction-refunded" to "transaction-outside"))
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))

        assertEquals(
            setOf(
                ImportSessionUndoBlockKind.LATER_VERSION,
                ImportSessionUndoBlockKind.ROUTE_SEQUENCE_CHANGED,
                ImportSessionUndoBlockKind.ANNOTATION_ADDED,
                ImportSessionUndoBlockKind.ALREADY_VOIDED,
                ImportSessionUndoBlockKind.RECONCILIATION_DEPENDENCY,
                ImportSessionUndoBlockKind.EXTERNAL_REFUND_DEPENDENCY,
            ),
            preview.blocks.map { it.kind }.toSet(),
        )

        // The seed already writes ONE void fact for the ALREADY_VOIDED member; the rejected
        // batch adds none, so the total must stay at its pre-commit baseline.
        val voidFactsBeforeCommit = database.ledgerQueries.countTransactionVoidFacts().executeAsOne()

        val result =
            store.commitOnce(requestOf(preview, "undo-blocked")) { count ->
                SequentialIdSource().next(count)
            }

        val rejected = assertIs<ImportSessionUndoResult.Rejected>(result)
        assertEquals(ImportSessionUndoRejectionCode.BLOCKED_BY_DEPENDENCIES, rejected.code)
        assertEquals(preview.blocks.toSet(), rejected.blocks.toSet())
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoCommandRequests(ledgerId.value).executeAsOne())
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoCommandItems(ledgerId.value).executeAsOne())
        assertEquals(voidFactsBeforeCommit, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
        listOf("clean", "later-version", "route-changed", "annotated", "reconciled", "evidenced").forEach { suffix ->
            assertEquals(
                1L,
                database.ledgerQueries.transactionEffectiveState(ledgerId.value, "transaction-$suffix").executeAsOne(),
            )
        }
        assertEquals(
            0L,
            database.ledgerQueries.transactionEffectiveState(ledgerId.value, "transaction-voided").executeAsOne(),
        )
    }

    @Test
    fun aMemberKindTheRestoreGateNeverAdmitsBlocksTheWholeBatch() {
        val database = newDatabase()
        seedHeader(database, 3)
        seedMember(database, 0, MemberSeed("clean"))
        // insertTransaction stores a newer kind in canonical_kind and leaves the legacy five-kind
        // column at EXPENSE; the evidence read must resolve the authoritative kind, or this row
        // would look restorable and be voided as a one-way loss.
        seedMember(database, 1, MemberSeed("lend", kind = "LEND"))
        seedMember(database, 2, MemberSeed("refund", kind = "REFUND_RECEIPT"))
        val store = store(database)
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))

        // REFUND_RECEIPT is inside the restore matrix, so only the LEND member blocks; both stay
        // enumerated as members because a block never drops a formal row from the snapshot.
        assertEquals(
            listOf(
                ImportSessionUndoBlock(
                    ImportSessionUndoBlockKind.MEMBER_KIND_NOT_RESTORABLE,
                    candidateId = "candidate-lend",
                    transactionId = "transaction-lend",
                ),
            ),
            preview.blocks,
        )
        assertEquals(
            setOf("transaction-clean", "transaction-lend", "transaction-refund"),
            preview.members.map { it.transactionId }.toSet(),
        )

        val rejected =
            assertIs<ImportSessionUndoResult.Rejected>(
                store.commitOnce(requestOf(preview, "undo-unrestorable-kind")) { count ->
                    SequentialIdSource().next(count)
                },
            )
        assertEquals(ImportSessionUndoRejectionCode.BLOCKED_BY_DEPENDENCIES, rejected.code)
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoCommandRequests(ledgerId.value).executeAsOne())
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoCommandItems(ledgerId.value).executeAsOne())
        assertEquals(0, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
        listOf("clean", "lend", "refund").forEach { suffix ->
            assertEquals(
                1L,
                database.ledgerQueries.transactionEffectiveState(ledgerId.value, "transaction-$suffix").executeAsOne(),
            )
        }
    }

    @Test
    fun restoredTransactionStillBlocksTheBatch() {
        val database = newDatabase()
        seedHeader(database, 1)
        seedMember(database, 0, MemberSeed("restored", restored = true))
        val store = store(database)
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))

        // A restored transaction is effective again, but its void/restore cycle is already spent:
        // one more void would violate the depth/alternation guard, so the whole batch blocks.
        assertEquals(
            listOf(ImportSessionUndoBlockKind.ALREADY_VOIDED),
            preview.blocks.map { it.kind },
        )
        assertIs<ImportSessionUndoResult.Rejected>(
            store.commitOnce(requestOf(preview, "undo-restored")) { count -> SequentialIdSource().next(count) },
        )
        assertEquals(2, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
        assertEquals(
            1L,
            database.ledgerQueries.transactionEffectiveState(ledgerId.value, "transaction-restored").executeAsOne(),
        )
    }

    @Test
    fun pendingReconciliationAndAnInBatchRefundDoNotBlock() {
        val database = newDatabase()
        seedHeader(database, 2)
        seedMember(database, 0, MemberSeed("original", reconciliationStatus = "PENDING"))
        seedMember(database, 1, MemberSeed("refund"))
        val store = store(database, knownRefundReader("transaction-original" to "transaction-refund"))
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))

        assertEquals(emptyList<ImportSessionUndoBlock>(), preview.blocks)
        val result = store.commitOnce(requestOf(preview, "undo-with-in-batch-refund")) { count -> SequentialIdSource().next(count) }
        val receipt = assertIs<ImportSessionUndoResult.Created>(result).receipt
        assertEquals(setOf("transaction-original", "transaction-refund"), receipt.voidedTransactionIds.toSet())
        assertEquals(2, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
    }

    @Test
    fun refundSeamUnavailableFailsClosed() {
        val database = newDatabase()
        seedHeader(database, 1)
        seedMember(database, 0, MemberSeed("clean"))
        val store = store(database, failClosedRefundReader())
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))

        assertEquals(
            listOf(ImportSessionUndoBlockKind.REFUND_DEPENDENCY_UNAVAILABLE),
            preview.blocks.map { it.kind },
        )
        val rejected =
            assertIs<ImportSessionUndoResult.Rejected>(
                store.commitOnce(requestOf(preview, "undo-unwired-seam")) { count -> SequentialIdSource().next(count) },
            )
        assertEquals(ImportSessionUndoRejectionCode.BLOCKED_BY_DEPENDENCIES, rejected.code)
        assertEquals(0, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
    }

    @Test
    fun refundSeamExceptionFailsClosed() {
        val database = newDatabase()
        seedHeader(database, 1)
        seedMember(database, 0, MemberSeed("clean"))
        val throwingReader =
            ImportSessionUndoRefundDependencyReader { _, _ ->
                error("batch 3 reader failed")
            }
        val store = store(database, throwingReader)
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))

        assertEquals(
            listOf(ImportSessionUndoBlockKind.REFUND_DEPENDENCY_UNAVAILABLE),
            preview.blocks.map { it.kind },
        )
        assertIs<ImportSessionUndoResult.Rejected>(
            store.commitOnce(requestOf(preview, "undo-throwing-seam")) { count -> SequentialIdSource().next(count) },
        )
        assertEquals(0, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
    }

    @Test
    fun memberWriteFailureRollsBackClaimItemsAndEveryEarlierVoid() {
        val database = newDatabase()
        seedHeader(database, 2)
        seedMember(database, 0, MemberSeed("alpha"))
        seedMember(database, 1, MemberSeed("beta"))
        val store = store(database, knownRefundReader())
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))
        val duplicateConfirmationIds =
            object : ImportSessionUndoIdSource {
                override fun next(count: Int): List<ImportSessionUndoVoidIds> =
                    List(count) { index ->
                        ImportSessionUndoVoidIds(
                            memberRequestId = RequestId("duplicate-request-$index"),
                            confirmationId = ConfirmationId("duplicate-confirmation"),
                            factId = "duplicate-fact-$index",
                        )
                    }
            }

        val rejected =
            assertIs<ImportSessionUndoResult.Rejected>(
                store.commitOnce(requestOf(preview, "undo-rollback")) { count ->
                    duplicateConfirmationIds.next(count)
                },
            )

        assertEquals(ImportSessionUndoRejectionCode.CONSTRAINT_VIOLATION, rejected.code)
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoCommandRequests(ledgerId.value).executeAsOne())
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoCommandItems(ledgerId.value).executeAsOne())
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoItemResults(ledgerId.value).executeAsOne())
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoCommandReceipts(ledgerId.value).executeAsOne())
        assertEquals(0, database.ledgerQueries.countTransactionVoidRequests().executeAsOne())
        assertEquals(0, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
        assertEquals(0, database.ledgerQueries.countTransactionVoidReceipts().executeAsOne())
        assertEquals(1L, database.ledgerQueries.transactionEffectiveState(ledgerId.value, "transaction-alpha").executeAsOne())
        assertEquals(1L, database.ledgerQueries.transactionEffectiveState(ledgerId.value, "transaction-beta").executeAsOne())
    }

    @Test
    fun undoOnlyTouchesItsOwnSessionAndLeavesAPendingCandidatePending() {
        val database = newDatabase()
        seedHeader(database, 2)
        seedMember(database, 0, MemberSeed("created"))
        seedMember(database, 1, MemberSeed("still-pending", confirmed = false))
        val store = store(database, knownRefundReader())
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))
        assertIs<ImportSessionUndoResult.Created>(
            store.commitOnce(requestOf(preview, "undo-own-session")) { count -> SequentialIdSource().next(count) },
        )

        assertEquals(0L, database.ledgerQueries.transactionEffectiveState(ledgerId.value, "transaction-created").executeAsOne())
        val pendingStatuses =
            database.ledgerQueries
                .selectImportStatusHistoryByCandidate(ledgerId.value, "candidate-still-pending")
                .executeAsList()
        assertEquals(1, pendingStatuses.size)
        assertEquals("pending_confirmation", pendingStatuses.single().status)
        assertEquals(
            0,
            database.ledgerQueries
                .transactionVoidFactsForTransaction(ledgerId.value, "transaction-still-pending")
                .executeAsList()
                .size,
        )
    }

    @Test
    fun lateWriteAfterPreviewChangesTheSnapshotAndIsRejectedWithoutWrites() {
        val database = newDatabase()
        seedHeader(database, 1)
        seedMember(database, 0, MemberSeed("late"))
        val store = store(database, knownRefundReader())
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))
        val frozen = requestOf(preview, "undo-late-write")

        // A route revision lands after the preview froze the batch.
        seedRouteRevision(database, "late")

        val rejected =
            assertIs<ImportSessionUndoResult.Rejected>(
                store.commitOnce(frozen) { count -> SequentialIdSource().next(count) },
            )

        assertEquals(ImportSessionUndoRejectionCode.BLOCKED_BY_DEPENDENCIES, rejected.code)
        assertEquals(
            listOf(ImportSessionUndoBlockKind.ROUTE_SEQUENCE_CHANGED),
            rejected.blocks.map { it.kind },
        )
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoCommandRequests(ledgerId.value).executeAsOne())
        assertEquals(0, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
        assertEquals(1L, database.ledgerQueries.transactionEffectiveState(ledgerId.value, "transaction-late").executeAsOne())
    }

    @Test
    fun anEditedMemberSnapshotIsRejectedWithZeroWritesAndItsClaimRollsBack() {
        val database = newDatabase()
        seedHeader(database, 1)
        seedMember(database, 0, MemberSeed("cas"))
        val store = store(database, knownRefundReader())
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))
        val authorized = requestOf(preview, "undo-cas")
        // Same request id and same single member; only the authorizing route sequence is edited. The
        // write transaction re-enumerates the real member (route 0, no blocks) and must refuse the
        // edited snapshot instead of voiding the transaction this caller did not authorize.
        val edited =
            authorized.copy(
                members = authorized.members.map { it.copy(authorizedRouteSequence = it.authorizedRouteSequence + 1L) },
            )

        val rejected = store.commitOnce(edited) { count -> SequentialIdSource().next(count) }

        // The cursor below is the member-set CAS itself. Delete the `precheck.members != ordered`
        // comparison at SqlDelightImportSessionUndoStore.kt:145 (or the throw under it) and this case
        // turns red: the real member is voided even though the authorized snapshot does not match it.
        assertEquals(
            ImportSessionUndoResult.Rejected(ImportSessionUndoRejectionCode.MEMBER_SET_CHANGED),
            rejected,
        )
        // The claim is written before the comparison and must roll back with the rejected batch, so
        // no command row, item row or void fact survives the attempt.
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoCommandRequests(ledgerId.value).executeAsOne())
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoCommandItems(ledgerId.value).executeAsOne())
        assertEquals(0, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
        assertEquals(
            1L,
            database.ledgerQueries.transactionEffectiveState(ledgerId.value, "transaction-cas").executeAsOne(),
        )

        // A rolled-back claim leaves the request id free: the exact authorized snapshot still commits.
        assertIs<ImportSessionUndoResult.Created>(
            store.commitOnce(authorized) { count -> SequentialIdSource().next(count) },
        )
        assertEquals(1, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
    }

    @Test
    fun recoveredSourceAndReceiptMemberIsIncludedEvenWithoutASessionItem() {
        val database = newDatabase()
        seedHeader(database, 2)
        seedMember(database, 0, MemberSeed("flushed"))
        // The source and its accepted intake receipt survived, but the session item never flushed.
        // The batch-5 recovery projection calls this row recovered, so undo must treat it as a
        // member of this session instead of silently undoing only the flushed row.
        seedMember(database, 1, MemberSeed("recovered", persistSessionItem = false, receiptProof = true))
        val store = store(database)
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))

        assertEquals(
            setOf("candidate-flushed", "candidate-recovered"),
            preview.members.map { it.candidateId }.toSet(),
        )
        assertEquals(emptyList<ImportSessionUndoBlock>(), preview.blocks)

        val receipt =
            assertIs<ImportSessionUndoResult.Created>(
                store.commitOnce(requestOf(preview, "undo-recovered")) { count -> SequentialIdSource().next(count) },
            ).receipt
        assertEquals(setOf("transaction-flushed", "transaction-recovered"), receipt.voidedTransactionIds.toSet())
        assertEquals(2, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
        assertEquals(
            0L,
            database.ledgerQueries.transactionEffectiveState(ledgerId.value, "transaction-recovered").executeAsOne(),
        )
    }

    @Test
    fun confirmedMemberWithoutItemOrReceiptProofBlocksTheWholeBatch() {
        val database = newDatabase()
        seedHeader(database, 2)
        seedMember(database, 0, MemberSeed("clean"))
        seedMember(database, 1, MemberSeed("unproven", persistSessionItem = false))
        val store = store(database)
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))

        // Not dropped: the member stays visible and the missing intake proof is the block. The
        // clean member may not be voided on its own, because that would be a half undo.
        assertEquals(
            setOf("candidate-clean", "candidate-unproven"),
            preview.members.map { it.candidateId }.toSet(),
        )
        assertEquals(
            listOf(ImportSessionUndoBlockKind.MEMBER_EVIDENCE_UNPROVEN),
            preview.blocks.map { it.kind },
        )

        val rejected =
            assertIs<ImportSessionUndoResult.Rejected>(
                store.commitOnce(requestOf(preview, "undo-unproven")) { count -> SequentialIdSource().next(count) },
            )
        assertEquals(ImportSessionUndoRejectionCode.BLOCKED_BY_DEPENDENCIES, rejected.code)
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoCommandRequests(ledgerId.value).executeAsOne())
        assertEquals(0, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
        assertEquals(
            1L,
            database.ledgerQueries.transactionEffectiveState(ledgerId.value, "transaction-clean").executeAsOne(),
        )
        assertEquals(
            1L,
            database.ledgerQueries.transactionEffectiveState(ledgerId.value, "transaction-unproven").executeAsOne(),
        )
    }

    @Test
    fun confirmedMemberMissingCurrentVersionBlocksInsteadOfDisappearing() {
        val database = newDatabase()
        seedHeader(database, 2)
        seedMember(database, 0, MemberSeed("no-current", skipCurrentVersion = true))
        seedMember(database, 1, MemberSeed("clean"))
        val store = store(database)
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))

        assertEquals(
            setOf("candidate-no-current", "candidate-clean"),
            preview.members.map { it.candidateId }.toSet(),
        )
        assertEquals(
            listOf(ImportSessionUndoBlockKind.MEMBER_STATE_INCOMPLETE),
            preview.blocks.map { it.kind },
        )

        val rejected =
            assertIs<ImportSessionUndoResult.Rejected>(
                store.commitOnce(requestOf(preview, "undo-missing-current")) { count -> SequentialIdSource().next(count) },
            )
        assertEquals(ImportSessionUndoRejectionCode.BLOCKED_BY_DEPENDENCIES, rejected.code)
        assertEquals(0, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
        assertEquals(
            1L,
            database.ledgerQueries.transactionEffectiveState(ledgerId.value, "transaction-clean").executeAsOne(),
        )
    }

    @Test
    fun confirmedMemberMissingInitialVersionBlocksAsNotCreated() {
        val database = newDatabase()
        seedHeader(database, 1)
        seedMember(database, 0, MemberSeed("no-initial", skipInitialVersion = true))
        val store = store(database)
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))

        assertEquals(listOf("candidate-no-initial"), preview.members.map { it.candidateId })
        assertEquals(
            listOf(ImportSessionUndoBlockKind.MEMBER_NOT_CREATED),
            preview.blocks.map { it.kind },
        )
        assertIs<ImportSessionUndoResult.Rejected>(
            store.commitOnce(requestOf(preview, "undo-missing-initial")) { count -> SequentialIdSource().next(count) },
        )
        assertEquals(0, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
        assertEquals(
            1L,
            database.ledgerQueries.transactionEffectiveState(ledgerId.value, "transaction-no-initial").executeAsOne(),
        )
    }

    @Test
    fun anotherSessionClaimingThisSessionSourceBlocksTheBatch() {
        val database = newDatabase()
        seedHeader(database, 1)
        database.ledgerQueries.insertImportSession(ledgerId.value, "session-other", "wechat_xlsx", 1L, occurredAt)
        // The only item claiming this source belongs to another session; it may not authorize here.
        seedMember(database, 0, MemberSeed("foreign", itemInputRef = "session-other"))
        val store = store(database)
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))

        assertTrue(preview.blocks.any { it.kind == ImportSessionUndoBlockKind.MEMBER_CLAIM_CONFLICT })
        val rejected =
            assertIs<ImportSessionUndoResult.Rejected>(
                store.commitOnce(requestOf(preview, "undo-foreign-claim")) { count -> SequentialIdSource().next(count) },
            )
        assertEquals(ImportSessionUndoRejectionCode.BLOCKED_BY_DEPENDENCIES, rejected.code)
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoCommandRequests(ledgerId.value).executeAsOne())
        assertEquals(0, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
        assertEquals(
            1L,
            database.ledgerQueries.transactionEffectiveState(ledgerId.value, "transaction-foreign").executeAsOne(),
        )
    }

    @Test
    fun pendingVoidClaimOnAMemberBlocksTheWholeBatch() {
        val database = newDatabase()
        seedHeader(database, 1)
        seedMember(database, 0, MemberSeed("claimed"))
        // A claim without a committed fact is an in-flight conflicting void; undo must not race it.
        database.ledgerQueries.claimTransactionVoidRequest(
            ledgerId.value,
            "pending-void-request",
            "transaction-claimed",
            "void",
            "mis_entered",
            "pending",
            "explicit_manual_save",
        )
        val store = store(database)
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))

        assertEquals(
            listOf(ImportSessionUndoBlockKind.MEMBER_CLAIM_CONFLICT),
            preview.blocks.map { it.kind },
        )
        val rejected =
            assertIs<ImportSessionUndoResult.Rejected>(
                store.commitOnce(requestOf(preview, "undo-pending-void-claim")) { count -> SequentialIdSource().next(count) },
            )
        assertEquals(ImportSessionUndoRejectionCode.BLOCKED_BY_DEPENDENCIES, rejected.code)
        assertEquals(0, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
        assertEquals(
            1L,
            database.ledgerQueries.transactionEffectiveState(ledgerId.value, "transaction-claimed").executeAsOne(),
        )
    }

    @Test
    fun refundSeamReadsTheWholeMemberSetOncePerAttempt() {
        val database = newDatabase()
        seedHeader(database, 3)
        seedMember(database, 0, MemberSeed("alpha"))
        seedMember(database, 1, MemberSeed("beta"))
        seedMember(database, 2, MemberSeed("gamma"))
        var calls = 0
        var requested: Set<String> = emptySet()
        val reader =
            ImportSessionUndoRefundDependencyReader { _, originalTransactionIds ->
                calls += 1
                requested = originalTransactionIds
                ImportSessionUndoRefundDependency.Known(
                    originalTransactionIds.associateWith { emptyList<String>() },
                )
            }
        val store = store(database, reader)
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))

        // One ledger-wide request for the whole member set, never one scan per member.
        assertEquals(1, calls)
        assertEquals(setOf("transaction-alpha", "transaction-beta", "transaction-gamma"), requested)
        assertIs<ImportSessionUndoResult.Created>(
            store.commitOnce(requestOf(preview, "undo-one-refund-read")) { count -> SequentialIdSource().next(count) },
        )
        assertEquals(2, calls)
    }

    @Test
    fun refundSeamOmittingAMemberFailsClosed() {
        val database = newDatabase()
        seedHeader(database, 1)
        seedMember(database, 0, MemberSeed("clean"))
        val incompleteReader =
            ImportSessionUndoRefundDependencyReader { _, _ ->
                ImportSessionUndoRefundDependency.Known(emptyMap<String, List<String>>())
            }
        val store = store(database, incompleteReader)
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))

        assertEquals(
            listOf(ImportSessionUndoBlockKind.REFUND_DEPENDENCY_UNAVAILABLE),
            preview.blocks.map { it.kind },
        )
        assertIs<ImportSessionUndoResult.Rejected>(
            store.commitOnce(requestOf(preview, "undo-incomplete-refund-read")) { count -> SequentialIdSource().next(count) },
        )
        assertEquals(0, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
    }

    @Test
    fun pendingReconciliationWithALaterHumanDispositionBlocks() {
        val database = newDatabase()
        seedHeader(database, 1)
        seedMember(database, 0, MemberSeed("pending-touched", reconciliationStatus = "PENDING"))
        // The initial row is sequence 1; a later disposition that keeps PENDING still proves a
        // human touched the reconciliation and is a dependency. The projection guard requires the
        // history row of the sequence it claims, so the disposition appends (2, PENDING) first.
        database.ledgerQueries.insertP408PostingReconciliationHistory(
            ledgerId.value,
            "reconciliation-pending-touched",
            2L,
            "PENDING",
            null,
            "reconciliation-request-pending-touched",
            occurredAt,
        )
        database.ledgerQueries.updateP408PostingReconciliation(
            "PENDING",
            2L,
            ledgerId.value,
            "reconciliation-pending-touched",
        )
        val store = store(database)
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))

        assertEquals(
            listOf(ImportSessionUndoBlockKind.RECONCILIATION_DEPENDENCY),
            preview.blocks.map { it.kind },
        )
        assertIs<ImportSessionUndoResult.Rejected>(
            store.commitOnce(requestOf(preview, "undo-pending-touched")) { count -> SequentialIdSource().next(count) },
        )
        assertEquals(0, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
        assertEquals(
            1L,
            database
                .ledgerQueries
                .transactionEffectiveState(ledgerId.value, "transaction-pending-touched")
                .executeAsOne(),
        )
    }

    @Test
    fun largeSessionUndoDoesNotBindTheMemberCount() {
        val database = newDatabase()
        val memberCount = 1_050
        seedHeader(database, memberCount)
        repeat(memberCount) { index -> seedMember(database, index, MemberSeed("bulk-$index")) }
        val store = store(database, knownRefundReader())
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))
        assertEquals(memberCount, preview.members.size)

        val receipt =
            assertIs<ImportSessionUndoResult.Created>(
                store.commitOnce(requestOf(preview, "undo-large")) { count -> SequentialIdSource("bulk").next(count) },
            ).receipt

        assertEquals(memberCount, receipt.voidedTransactionIds.size)
        assertEquals(memberCount.toLong(), database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
        assertEquals(
            0L,
            database.ledgerQueries
                .transactionEffectiveState(ledgerId.value, "transaction-bulk-0")
                .executeAsOne(),
        )
    }

    @Test
    fun emptyAuthorizationAgainstANonEmptySessionIsRejectedAsAChangedMemberSet() {
        val database = newDatabase()
        seedHeader(database, 1)
        seedMember(database, 0, MemberSeed("omitted"))
        val store = store(database)
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))
        assertEquals(listOf("candidate-omitted"), preview.members.map { it.candidateId })

        // The caller authorizes no member at all although the session holds this one formal member.
        // The store never trusts the empty list: it re-enumerates the session itself.
        val request =
            ImportSessionUndoRequest(
                ledgerId = ledgerId,
                requestId = RequestId("undo-empty-authorization"),
                inputRef = inputRef,
                members = emptyList(),
                confirmation = ExplicitManualSave,
            )
        val voidsBefore = database.ledgerQueries.countTransactionVoidFacts().executeAsOne()
        val claimsBefore = database.importSessionUndoQueries.countImportSessionUndoCommandRequests(ledgerId.value).executeAsOne()
        val itemsBefore = database.importSessionUndoQueries.countImportSessionUndoCommandItems(ledgerId.value).executeAsOne()

        val rejected = store.commitOnce(request) { error("a zero-member authorization must not allocate ids") }

        // The clean precheck has no block and one member, so it takes the
        // `precheck.members.isNotEmpty()` arm at SqlDelightImportSessionUndoStore.kt:115-116 and
        // answers MEMBER_SET_CHANGED. Replace that arm with the 117 `NOTHING_TO_UNDO` fall-through
        // and this case turns red: the omitted member would be reported as "nothing to undo" while
        // it stays effective.
        assertEquals(
            ImportSessionUndoResult.Rejected(ImportSessionUndoRejectionCode.MEMBER_SET_CHANGED),
            rejected,
        )
        // Zero writes: this branch returns before the command claim (line 123) and before the id
        // allocation (line 157), so not even a claim that a rollback could hide was attempted.
        assertEquals(voidsBefore, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
        assertEquals(claimsBefore, database.importSessionUndoQueries.countImportSessionUndoCommandRequests(ledgerId.value).executeAsOne())
        assertEquals(itemsBefore, database.importSessionUndoQueries.countImportSessionUndoCommandItems(ledgerId.value).executeAsOne())
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoItemResults(ledgerId.value).executeAsOne())
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoCommandReceipts(ledgerId.value).executeAsOne())
        assertEquals(0, database.ledgerQueries.countTransactionVoidRequests().executeAsOne())
        assertEquals(
            null,
            database.importSessionUndoQueries
                .selectImportSessionUndoCommandRequest(ledgerId.value, "undo-empty-authorization")
                .executeAsOneOrNull(),
        )
        assertEquals(
            1L,
            database.ledgerQueries.transactionEffectiveState(ledgerId.value, "transaction-omitted").executeAsOne(),
        )
    }

    @Test
    fun commitOfAMissingSessionIsRejectedAsSessionNotFoundBeforeTheZeroMemberBranch() {
        val database = newDatabase()
        // No session header is seeded, so this handle is unknown to the ledger.
        assertEquals(
            null,
            database.importSessionUndoQueries
                .importSessionUndoHeader(ledgerId.value, "session-ghost")
                .executeAsOneOrNull(),
        )
        val store = store(database)
        assertEquals(
            ImportSessionUndoPreviewResult.SessionNotFound(ledgerId, "session-ghost"),
            store.preview(ledgerId, "session-ghost"),
        )
        // A stale caller still holds the member snapshot it previewed before the header vanished.
        val ghostMember =
            ImportSessionUndoMember(
                candidateId = "candidate-ghost",
                transactionId = "transaction-ghost",
                initialVersionId = "version-ghost-1",
                authorizedRouteSequence = 0L,
                voidSequence = 0L,
            )
        val staleRequest =
            ImportSessionUndoRequest(
                ledgerId = ledgerId,
                requestId = RequestId("undo-missing-session"),
                inputRef = "session-ghost",
                members = listOf(ghostMember),
                confirmation = ExplicitManualSave,
            )

        val rejected = store.commitOnce(staleRequest) { error("a missing session must not allocate ids") }

        // Existence is checked before the command claim (line 123), so the committed verdict is
        // SESSION_NOT_FOUND from lines 102-104. Delete that guard and this case turns red: the
        // claim would be written first and the empty re-read snapshot of the ghost handle would
        // reject as MEMBER_SET_CHANGED instead.
        assertEquals(
            ImportSessionUndoResult.Rejected(ImportSessionUndoRejectionCode.SESSION_NOT_FOUND),
            rejected,
        )
        // An empty authorization on the same missing handle keeps the same verdict rather than the
        // zero-member branch's NOTHING_TO_UNDO: the existence guard at 102-104 precedes the
        // `ordered.isEmpty()` branch at 107-119.
        assertEquals(
            ImportSessionUndoResult.Rejected(ImportSessionUndoRejectionCode.SESSION_NOT_FOUND),
            store.commitOnce(staleRequest.copy(requestId = RequestId("undo-missing-session-empty"), members = emptyList())) {
                error("a missing session must not allocate ids")
            },
        )

        // Zero writes for either attempt.
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoCommandRequests(ledgerId.value).executeAsOne())
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoCommandItems(ledgerId.value).executeAsOne())
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoItemResults(ledgerId.value).executeAsOne())
        assertEquals(0, database.importSessionUndoQueries.countImportSessionUndoCommandReceipts(ledgerId.value).executeAsOne())
        assertEquals(0, database.ledgerQueries.countTransactionVoidRequests().executeAsOne())
        assertEquals(0, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
        assertEquals(0, database.ledgerQueries.countTransactionVoidReceipts().executeAsOne())
    }

    @Test
    fun aSecondCommitOfTheSameSessionIsBlockedWithoutASecondVoidFact() {
        val database = newDatabase()
        seedHeader(database, 1)
        seedMember(database, 0, MemberSeed("twice"))
        val store = store(database)
        val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledgerId, inputRef))
        val first = requestOf(preview, "undo-twice-1")
        val receipt =
            assertIs<ImportSessionUndoResult.Created>(
                store.commitOnce(first) { count -> SequentialIdSource("first").next(count) },
            ).receipt
        assertEquals(listOf("transaction-twice"), receipt.voidedTransactionIds)

        // The same frozen member snapshot arrives again under a fresh request id, which is the
        // shape a caller's retry produces: a new command identity, the same authorization.
        val second = first.copy(requestId = RequestId("undo-twice-2"))

        val rejected = store.commitOnce(second) { error("a blocked re-commit must not allocate ids") }

        // The re-read snapshot now reports void_sequence = 1, so the store rejects at the dependency
        // gate (SqlDelightImportSessionUndoStore.kt:137-144) with the block evaluate() derives from
        // that column (lines 372-374). Delete the gate or that ALREADY_VOIDED arm and this case
        // turns red: the verdict degrades to MEMBER_SET_CHANGED from the member-set CAS at 145-149,
        // because the re-read member carries void_sequence 1 while the frozen authorization carries
        // 0. The append behind it is refused as well: a second void fact cannot exist, since
        // transaction_void_fact's primary key and sequence guard cap the member at sequence 1.
        assertEquals(
            ImportSessionUndoResult.Rejected(
                ImportSessionUndoRejectionCode.BLOCKED_BY_DEPENDENCIES,
                listOf(
                    ImportSessionUndoBlock(
                        kind = ImportSessionUndoBlockKind.ALREADY_VOIDED,
                        candidateId = "candidate-twice",
                        transactionId = "transaction-twice",
                    ),
                ),
            ),
            rejected,
        )

        // Exactly one void fact survives for the member, at sequence 1 and under the FIRST member
        // request id: the blocked re-commit produced no second void fact.
        val facts =
            database.ledgerQueries
                .transactionVoidFactsForTransaction(ledgerId.value, "transaction-twice")
                .executeAsList()
        assertEquals(1, facts.size)
        assertEquals(1L, facts.single().sequence)
        assertEquals("void", facts.single().fact_kind)
        assertEquals("first-request-1", facts.single().request_id)
        assertEquals(1, database.ledgerQueries.countTransactionVoidFacts().executeAsOne())
        assertEquals(1, database.ledgerQueries.countTransactionVoidReceipts().executeAsOne())
        assertEquals(1, database.ledgerQueries.countTransactionVoidRequests().executeAsOne())
        // The second claim rolled back together with its blocks: one command, item, result and
        // receipt, and the second request id owns no command row at all.
        assertEquals(1, database.importSessionUndoQueries.countImportSessionUndoCommandRequests(ledgerId.value).executeAsOne())
        assertEquals(1, database.importSessionUndoQueries.countImportSessionUndoCommandItems(ledgerId.value).executeAsOne())
        assertEquals(1, database.importSessionUndoQueries.countImportSessionUndoItemResults(ledgerId.value).executeAsOne())
        assertEquals(1, database.importSessionUndoQueries.countImportSessionUndoCommandReceipts(ledgerId.value).executeAsOne())
        assertEquals(
            null,
            database.importSessionUndoQueries
                .selectImportSessionUndoCommandRequest(ledgerId.value, "undo-twice-2")
                .executeAsOneOrNull(),
        )
        // The effective state the first commit wrote is unchanged by the blocked retry.
        assertEquals(
            0L,
            database.ledgerQueries.transactionEffectiveState(ledgerId.value, "transaction-twice").executeAsOne(),
        )
    }

    /**
     * The end-to-end chain the restore-face vectors only simulate with a raw void fact.
     *
     * One real batch undo writes both void facts; the recycle bin reads that product-written void
     * state; restoring the original then the refund brings the session back without rewriting a
     * version, a posting, a confirmation or a void history.
     */
    @Test
    fun batchUndoOfAnImportRefundFeedsTheRecycleBinWithAnOriginalFirstRestoreChain() {
        P705Database.create("d372-qr01-").use { harness ->
            val ledger = P705Fixture.ledgerId
            val sessionRef = "session-qr01"
            val originalId = "tx-qr01-original"
            val refundId = "tx-qr01-refund"
            val liabilityAccountId = AccountId("liability-p705-qr01-refund")
            val catalog = qr01Catalog(liabilityAccountId)
            seedBatchUndoRefundSession(
                harness = harness,
                sessionRef = sessionRef,
                originalTransactionId = originalId,
                refundTransactionId = refundId,
                refundAmountMinor = 3_000L,
            )
            // The refund-restore evidence reads the DB-side catalog rows the product joins.
            harness.seedRefundRestoreCatalog()
            val originalPostingsBefore = harness.currentPostings(originalId)
            val sessionItems = SqlDelightImportSessionItemStore(harness.database)
            // Restore evidence: both confirmed rows are effective before the batch undo.
            val beforeUndo = sessionItems.readSession(ledger, sessionRef)!!
            assertEquals(2, beforeUndo.confirmedCount)
            assertEquals(2, beforeUndo.effectiveConfirmedCount)
            assertEquals(0, beforeUndo.voidedConfirmedCount)
            val refundPostingsBefore = harness.currentPostings(refundId)
            val refundKindBefore = harness.ledgerQueryText("SELECT kind FROM ledger_transaction WHERE transaction_id = '$refundId'")
            val entriesBefore = harness.readAdapter.loadLedgerEntryRows(ledger).size
            assertEquals(2, entriesBefore)
            assertEquals(true, harness.readAdapter.hasEffectiveRefundLink(ledger, TransactionId(originalId)))

            // The real batch-3 refund relation: the in-batch refund is a member, so it is voided with
            // its original instead of blocking the batch as an external dependency.
            val store =
                SqlDelightImportSessionUndoStore(
                    harness.database,
                    sessionUndoRefundDependencyReader(SqlDelightEffectiveRefunds(harness.database)),
                    clock,
                )
            val preview = assertIs<ImportSessionUndoPreviewResult.Available>(store.preview(ledger, sessionRef))
            assertEquals(
                setOf("candidate-p705-qr01-original", "candidate-p705-qr01-refund"),
                preview.members.map { it.candidateId }.toSet(),
            )
            assertEquals(emptyList<ImportSessionUndoBlock>(), preview.blocks)
            val request =
                ImportSessionUndoRequest(
                    ledgerId = ledger,
                    requestId = RequestId("undo-qr01"),
                    inputRef = preview.scopeId,
                    members = preview.members,
                    confirmation = ExplicitManualSave,
                )

            val receipt =
                assertIs<ImportSessionUndoResult.Created>(
                    store.commitOnce(request) { count -> SequentialIdSource().next(count) },
                ).receipt
            assertEquals(setOf(originalId, refundId), receipt.voidedTransactionIds.toSet())
            assertEquals(2L, harness.ledgerQueryCount("SELECT count(*) FROM transaction_void_fact"))
            assertEquals(0, harness.readAdapter.loadLedgerEntryRows(ledger).size)
            val afterUndo = sessionItems.readSession(ledger, sessionRef)!!
            assertEquals(0, afterUndo.effectiveConfirmedCount)
            assertEquals(2, afterUndo.voidedConfirmedCount)
            assertEquals(listOf(false, false), afterUndo.items.map { it.confirmedEffective })

            // Both members are voided by the same batch, so the refund's reverse evidence cannot be
            // proven yet: the original is in the bin too and `selectManualRefundableOriginal` demands
            // an effective original. The refund row therefore reads the frozen rejection here, NOT
            // null; restoring the original first is the product constraint this chain freezes. If a
            // batch undo ever left the original alive, this assertion is the one that turns red.
            val bin = recycleBinRows(harness, ledger, catalog)
            assertEquals(2, bin.size)
            val originalRow = bin.single { it.voided.transactionId == TransactionId(originalId) }
            val refundRow = bin.single { it.voided.transactionId == TransactionId(refundId) }
            assertEquals(TransactionKind.REFUND_RECEIPT, refundRow.voided.kind)
            assertEquals(null, originalRow.restoreRejectionCode)
            assertEquals(P705FailureCode.P705_CATALOG_REFERENCE_NOT_ADMISSIBLE, refundRow.restoreRejectionCode)
            // The refund is voided, so the original currently backs no EFFECTIVE refund link.
            assertEquals(false, originalRow.hasEffectiveRefundLink)

            val ids = P705Ids("d372-qr01")
            val restoredOriginal =
                assertIs<VoidTransactionResult.Created>(restoreTransaction(harness, ledger, ids, originalId, catalog))
            assertEquals(TransactionVoidFactKind.RESTORE, restoredOriginal.receipt.factKind)
            // The original is effective again; the still-voided refund still backs no link.
            assertEquals(false, harness.readAdapter.hasEffectiveRefundLink(ledger, TransactionId(originalId)))
            assertEquals(
                null,
                recycleBinRows(harness, ledger, catalog).single { it.voided.transactionId == TransactionId(refundId) }.restoreRejectionCode,
            )

            val restoredRefund =
                assertIs<VoidTransactionResult.Created>(restoreTransaction(harness, ledger, ids, refundId, catalog))
            assertEquals(TransactionVoidFactKind.RESTORE, restoredRefund.receipt.factKind)
            assertEquals(true, harness.readAdapter.hasEffectiveRefundLink(ledger, TransactionId(originalId)))
            // Restoring both members turns the same two rows back to effective; the
            // confirmation count never moved, so only the effective split changed.
            val afterRestore = sessionItems.readSession(ledger, sessionRef)!!
            assertEquals(2, afterRestore.confirmedCount)
            assertEquals(2, afterRestore.effectiveConfirmedCount)
            assertEquals(0, afterRestore.voidedConfirmedCount)
            assertEquals(listOf(true, true), afterRestore.items.map { it.confirmedEffective })

            // The restore chain appends exactly one RESTORE fact per member and rewrites nothing:
            // the current entries return to the pre-undo baseline, and every version, posting,
            // kind and confirmation is byte-identical to the pre-undo fixture.
            assertEquals(entriesBefore, harness.readAdapter.loadLedgerEntryRows(ledger).size)
            assertEquals(listOf(1L, 2L), harness.ledgerQueryLongs("SELECT sequence FROM transaction_void_fact WHERE transaction_id = '$originalId' ORDER BY sequence"))
            assertEquals(listOf(1L, 2L), harness.ledgerQueryLongs("SELECT sequence FROM transaction_void_fact WHERE transaction_id = '$refundId' ORDER BY sequence"))
            assertEquals(listOf("void", "restore"), voidFactKinds(harness, originalId))
            assertEquals(listOf("void", "restore"), voidFactKinds(harness, refundId))
            assertEquals(originalPostingsBefore, harness.currentPostings(originalId))
            assertEquals(refundPostingsBefore, harness.currentPostings(refundId))
            assertEquals(1L, harness.versionCount(originalId))
            assertEquals(1L, harness.versionCount(refundId))
            // The batch undo and the restores never rewrite kind: this pins the pre-undo fixture value.
            assertEquals(
                refundKindBefore,
                harness.ledgerQueryText("SELECT kind FROM ledger_transaction WHERE transaction_id = '$refundId'"),
            )
            assertEquals(2L, harness.ledgerQueryCount("SELECT count(*) FROM import_confirmation"))
        }
    }
}
