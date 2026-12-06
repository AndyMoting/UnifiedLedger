package com.unifiedledger.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.ConfirmationId
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ImportSessionUndoBlock
import com.unifiedledger.application.ImportSessionUndoBlockKind
import com.unifiedledger.application.ImportSessionUndoIdSource
import com.unifiedledger.application.ImportSessionUndoPreviewResult
import com.unifiedledger.application.ImportSessionUndoRefundDependency
import com.unifiedledger.application.ImportSessionUndoRefundDependencyReader
import com.unifiedledger.application.ImportSessionUndoRejectionCode
import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.application.ImportSessionUndoResult
import com.unifiedledger.application.ImportSessionUndoVoidIds
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.RequestId
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.LedgerId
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
 * replay, every blocking dependency, fail-closed refund seam, and all-or-nothing rollback when a
 * member write fails after earlier members already wrote inside the transaction.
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
            database.ledgerQueries.insertTransaction(transactionId, ledgerId.value, "EXPENSE")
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
}
