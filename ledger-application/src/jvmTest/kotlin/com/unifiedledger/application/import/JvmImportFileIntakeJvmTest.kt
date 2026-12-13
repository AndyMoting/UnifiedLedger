package com.unifiedledger.application.import

import com.unifiedledger.application.ExecuteImportIntake
import com.unifiedledger.application.IMPORT_INTAKE_MAX_ACCEPTED_RECORDS
import com.unifiedledger.application.IMPORT_SESSION_ITEM_FLUSH_BATCH
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportContentFingerprint
import com.unifiedledger.application.ImportEvidenceId
import com.unifiedledger.application.ImportFileIntakeInput
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportFormatAvailability
import com.unifiedledger.application.ImportFormatCapabilities
import com.unifiedledger.application.ImportFormatUnavailableReason
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportIntakeBatchFailure
import com.unifiedledger.application.ImportIntakeCommitPort
import com.unifiedledger.application.ImportIntakeIdSource
import com.unifiedledger.application.ImportIntakeIds
import com.unifiedledger.application.ImportIntakeRecordDisposition
import com.unifiedledger.application.ImportIntakeResult
import com.unifiedledger.application.ImportIntakeSessionIdentity
import com.unifiedledger.application.ImportIntakeSnapshot
import com.unifiedledger.application.ImportPlatformKind
import com.unifiedledger.application.ImportReceipt
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportSessionHeaderConflictException
import com.unifiedledger.application.ImportSessionItemDisposition
import com.unifiedledger.application.ImportSessionItemPort
import com.unifiedledger.application.ImportSessionItemWrite
import com.unifiedledger.application.ImportSourceId
import com.unifiedledger.application.ImportStatusHistoryId
import com.unifiedledger.application.SPINE_NO_CHANGE_REASON_CODE
import com.unifiedledger.application.SelfEntryMatchBasis
import com.unifiedledger.application.SpineDiagnostics
import com.unifiedledger.application.UuidV7Generator
import com.unifiedledger.application.aggregateImportIntakeRecords
import com.unifiedledger.application.import.alipay.AlipaySourceTokens
import com.unifiedledger.application.import.selfentry.SelfEntryTemplateGenerator
import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.Category
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * P7-04.B intake-orchestration tests (D-146 Q09, spec sections 3.2.1/4.2.3).
 *
 * Covers: the pick-session identity (one opaque handle per file pick, one requestId per
 * ordinal memoized across retries), the per-record intake with a shared inputRef and
 * distinct requestIds, the L2 accepted-record bound (typed carrying the actual count, zero
 * intake writes), the format matrix gate, the GB18030 runtime probe, the whole-batch
 * parser rejection mapping, and the empty header-only aggregation branch. All inputs are
 * anonymous synthetic CMB CSV bytes; the commit port is a recording double, so no
 * persistence is involved.
 */
class JvmImportFileIntakeJvmTest {
    private val ledgerId = LedgerId("ledger-p704-intake")

    /**
     * Fixed timestamp keeps ids deterministic, while a monotonic stream keeps every call
     * (and therefore every session handle / requestId) distinct across picks.
     */
    private val randomCounter = AtomicInteger(0)

    private fun generator(): UuidV7Generator =
        UuidV7Generator(
            randomBytes = { count -> ByteArray(count) { randomCounter.getAndIncrement().toByte() } },
            timestampMillis = { 1_780_000_000_000L },
        )

    private fun newSession(): ImportIntakeSessionIdentity = ImportIntakeSessionIdentity.forFilePick(generator())

    /** Recording commit port: mints ids for each dispatched snapshot and returns them. */
    private class RecordingIntakePort(
        private val mode: Mode = Mode.ACCEPT,
        /** D-372 batch 5: shared call-order log, so a test can pin the header-before-dispatch order. */
        private val events: MutableList<String>? = null,
    ) : ImportIntakeCommitPort {
        enum class Mode { ACCEPT, NO_CHANGE }

        val snapshots = mutableListOf<ImportIntakeSnapshot>()

        override fun commitIntake(
            identity: ImportRequestIdentity,
            snapshot: ImportIntakeSnapshot,
            allocateIds: (requiredDuplicateIds: Int) -> ImportIntakeIds,
        ): ImportIntakeResult {
            snapshots += snapshot
            events?.add("dispatch-${snapshot.recordOrdinal}")
            if (mode == Mode.NO_CHANGE) {
                return ImportIntakeResult.NoChange(emptyList(), null, SPINE_NO_CHANGE_REASON_CODE)
            }
            val ids = allocateIds(0)
            return ImportIntakeResult.Accepted(
                receipt =
                    ImportReceipt(identity.requestId, ids.sourceId, ids.evidenceId, ids.candidateId, null, null),
                returnedIds = emptyList(),
            )
        }
    }

    private class CountingIntakeIdSource : ImportIntakeIdSource {
        var calls = 0

        override fun next(requiredDuplicateIds: Int): ImportIntakeIds {
            calls++
            return ImportIntakeIds(
                ImportSourceId("source-$calls"),
                ImportEvidenceId("evidence-$calls"),
                ImportCandidateId("candidate-$calls"),
                ImportStatusHistoryId("status-$calls"),
            )
        }
    }

    private fun orchestrator(
        port: ImportIntakeCommitPort,
        idSource: ImportIntakeIdSource = CountingIntakeIdSource(),
        charsetSupported: (String) -> Boolean = { true },
        sessionItems: ImportSessionItemPort? = null,
        sessionItemFlushBatch: Int = IMPORT_SESSION_ITEM_FLUSH_BATCH,
    ) = JvmImportFileIntake(
        ledgerId = ledgerId,
        executeIntake = ExecuteImportIntake(port, idSource, ImportContentFingerprint()),
        candidateGeneratedAt = { "2026-09-01T00:00:00Z" },
        charsetSupported = charsetSupported,
        sessionItems = sessionItems,
        sessionItemFlushBatch = sessionItemFlushBatch,
    )

    // ---------------------------------------------------------------- CMB CSV fixtures

    private fun cmbCsv(dataRows: List<String>): ByteArray {
        val comment = (0..5).map { "\"SYN-CMB-META-$it\"" }
        val lines =
            comment +
                listOf("\"\"") +
                listOf("\"交易日期\",\"交易时间\",\"收入\",\"支出\",\"余额\",\"交易类型\",\"交易备注\"") +
                dataRows +
                listOf("\"\"")
        return ("\uFEFF" + lines.joinToString("\r\n") + "\r\n").toByteArray(Charsets.UTF_8)
    }

    private fun cmbRow(
        date: String = "20260901",
        time: String = "08:30:00",
        expense: String = "1.00",
        balance: String = "1000000.00",
    ): String =
        listOf("\t$date", "\t$time", "", expense, balance, "网联协议支付", "")
            .joinToString(",") { "\"$it\"" }

    private fun cmbInput(
        session: ImportIntakeSessionIdentity,
        rows: List<String>,
    ) = ImportFileIntakeInput(
        format = ImportFormatCapabilities.CMB_CSV.identifier,
        platform = ImportPlatformKind.DESKTOP,
        session = session,
        bytes = cmbCsv(rows),
    )

    // ---------------------------------------------------------------- session identity

    @Test
    fun sessionIdentityMintsOneHandlePerPickAndMemoizesRequestIdsPerOrdinal() {
        val session = newSession()
        assertTrue(session.inputRef.isNotBlank())
        // One opaque handle for the whole pick; the two ordinals get distinct memoized ids.
        val first = session.requestIdFor(0)
        val second = session.requestIdFor(1)
        assertNotEquals(first, second)
        assertEquals(first, session.requestIdFor(0))
        assertEquals(second, session.requestIdFor(1))

        val otherSession = newSession()
        assertNotEquals(session.inputRef, otherSession.inputRef)
    }

    // ---------------------------------------------------------------- happy path

    @Test
    fun acceptedRecordsShareTheSessionHandleAndCarryDistinctRequestIds() {
        val session = newSession()
        val port = RecordingIntakePort()
        val idSource = CountingIntakeIdSource()
        val outcome =
            orchestrator(port, idSource).intake(cmbInput(session, listOf(cmbRow(), cmbRow(date = "20260902"))))

        val accepted = assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
        assertEquals(2, accepted.records.size)
        assertEquals(2, accepted.newCandidateIds.size)
        assertTrue(accepted.records.all { it.disposition == ImportIntakeRecordDisposition.INTAKE_ACCEPTED })
        assertEquals(2, idSource.calls)

        assertEquals(2, port.snapshots.size)
        assertTrue(port.snapshots.all { it.inputRef == session.inputRef })
        assertEquals(listOf(0, 1), port.snapshots.map { it.recordOrdinal })
        val requestIds = port.snapshots.map { it.identity.requestId }
        assertEquals(2, requestIds.toSet().size)
        assertEquals(setOf(ledgerId), port.snapshots.map { it.identity.ledgerId }.toSet())
    }

    @Test
    fun allNoChangeRedispatchAggregatesToNoChangeAll() {
        val session = newSession()
        val outcome =
            orchestrator(RecordingIntakePort(RecordingIntakePort.Mode.NO_CHANGE))
                .intake(cmbInput(session, listOf(cmbRow(), cmbRow(date = "20260902"))))

        val noChange = assertIs<ImportFileIntakeOutcome.NoChangeAll>(outcome)
        assertEquals(2, noChange.records.size)
        assertTrue(noChange.records.all { it.disposition == ImportIntakeRecordDisposition.INTAKE_NO_CHANGE })
    }

    @Test
    fun headerOnlyFileWithZeroDispatchedRecordsIsAcceptedEmptyNotNoChangeAll() {
        // AB-BE-QUAL-06 (registered deviation over the frozen fold's empty-set gap): a
        // header-only pick dispatches nothing, so it aggregates to an empty Accepted —
        // never to NoChangeAll ("session-level equivalent re-dispatch" would misreport a
        // first pick that simply carried no data rows).
        val port = RecordingIntakePort()
        val outcome = orchestrator(port).intake(cmbInput(newSession(), emptyList()))

        val accepted = assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
        assertEquals(0, accepted.records.size)
        assertEquals(0, accepted.newCandidateIds.size)
        assertEquals(0, port.snapshots.size)

        // The fold's empty branch pinned directly.
        val folded = assertIs<ImportFileIntakeOutcome.Accepted>(aggregateImportIntakeRecords(emptyList(), emptyList()))
        assertEquals(0, folded.records.size)
        assertEquals(0, folded.newCandidateIds.size)
    }

    @Test
    fun parserRejectedRowsAreSummarizedAsSafeLocationDigests() {
        val session = newSession()
        // An unknown 交易类型 token is a typed row rejection (zero intake, no renumbering).
        val unknownRow =
            listOf("\t20260901", "\t08:30:00", "", "1.00", "1000000.00", "SYN-UNKNOWN-TYPE", "")
                .joinToString(",") { "\"$it\"" }
        val port = RecordingIntakePort()
        val outcome = orchestrator(port).intake(cmbInput(session, listOf(cmbRow(), unknownRow)))

        val accepted = assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
        assertEquals(2, accepted.records.size)
        assertEquals(1, accepted.newCandidateIds.size)
        val rejected = accepted.records.single { it.disposition == ImportIntakeRecordDisposition.PARSER_REJECTED }
        assertEquals("SPINE_CMB_UNKNOWN_TOKEN", rejected.diagnosticCode)
        // The raw token never reaches the outcome summary (D06 safe location).
        assertTrue(accepted.records.none { it.diagnosticCode == "SYN-UNKNOWN-TYPE" })
        assertEquals(1, port.snapshots.size)
    }

    // ---------------------------------------------------------------- L2 accepted-record bound

    @Test
    fun acceptedRecordBoundIsTypedWithTheActualCountAndWritesNothing() {
        val rows = (1..(IMPORT_INTAKE_MAX_ACCEPTED_RECORDS + 1)).map { cmbRow() }
        val port = RecordingIntakePort()
        val idSource = CountingIntakeIdSource()
        val outcome =
            orchestrator(port, idSource).intake(cmbInput(newSession(), rows))

        val rejected = assertIs<ImportFileIntakeOutcome.Rejected>(outcome)
        val failure = assertIs<ImportIntakeBatchFailure.BatchExceedsLimit>(rejected.failure)
        assertEquals(IMPORT_INTAKE_MAX_ACCEPTED_RECORDS + 1, failure.actualAcceptedRecords)
        assertEquals(0, port.snapshots.size)
        assertEquals(0, idSource.calls)
    }

    @Test
    fun exactlyTheBoundStillDispatches() {
        val rows = (1..IMPORT_INTAKE_MAX_ACCEPTED_RECORDS).map { cmbRow() }
        val port = RecordingIntakePort()
        val outcome = orchestrator(port).intake(cmbInput(newSession(), rows))
        assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
        assertEquals(IMPORT_INTAKE_MAX_ACCEPTED_RECORDS, port.snapshots.size)
    }

    // ---------------------------------------------------------------- storage failure mid-batch

    /**
     * Fails the commit of the Nth dispatched record with the production face — a
     * SQLiteFullException raised inside the commit transaction (DEF-IMPORT-ENOSPC-CRASH-01).
     */
    private class FailingIntakePort(
        private val failOnDispatch: Int,
    ) : ImportIntakeCommitPort {
        val snapshots = mutableListOf<ImportIntakeSnapshot>()

        override fun commitIntake(
            identity: ImportRequestIdentity,
            snapshot: ImportIntakeSnapshot,
            allocateIds: (requiredDuplicateIds: Int) -> ImportIntakeIds,
        ): ImportIntakeResult {
            snapshots += snapshot
            if (snapshots.size == failOnDispatch) {
                throw IllegalStateException("database or disk is full (code 13 SQLITE_FULL)")
            }
            val ids = allocateIds(0)
            return ImportIntakeResult.Accepted(
                receipt = ImportReceipt(identity.requestId, ids.sourceId, ids.evidenceId, ids.candidateId, null, null),
                returnedIds = emptyList(),
            )
        }
    }

    /**
     * DEF-IMPORT-ENOSPC-CRASH-01 (D-276 item 2): an intake exception stops the dispatch instead
     * of escaping. The assertions are exactly this boundary's claims — the call returns rather
     * than throwing, every later record is never dispatched, and the batch comes back as the
     * payload-free typed rejection. Transaction rollback and same-requestId retry stay pinned by
     * the adapter-level injected-failure tests (P406 and the ImportSpine EndToEnd suites), not
     * re-proved here.
     */
    @Test
    fun midBatchIntakeFailureStopsTheDispatchAndIsTypedWithNoPayload() {
        val port = FailingIntakePort(failOnDispatch = 2)
        val idSource = CountingIntakeIdSource()
        val rows = listOf(cmbRow(), cmbRow(date = "20260902"), cmbRow(date = "20260903"))

        val outcome = orchestrator(port, idSource).intake(cmbInput(newSession(), rows))

        val rejected = assertIs<ImportFileIntakeOutcome.Rejected>(outcome)
        assertEquals(ImportIntakeBatchFailure.StorageUnavailable, rejected.failure)
        // Dispatch stopped at the failure: the third record never reached the spine, and the
        // record committed before it consumed exactly one id.
        assertEquals(2, port.snapshots.size)
        assertEquals(listOf(0, 1), port.snapshots.map { it.recordOrdinal })
        assertEquals(1, idSource.calls)
        // Zero payload (D06): no exception text reaches the outcome.
        assertEquals("StorageUnavailable", rejected.failure.toString())
        assertFalse(rejected.failure.toString().contains("SQLITE_FULL"))
    }

    /**
     * A commit port that always fails with the given throwable, so each test can pin what the
     * dispatch boundary must NOT convert into the typed storage failure.
     */
    private class ThrowingIntakePort(
        private val throwable: Throwable,
    ) : ImportIntakeCommitPort {
        val snapshots = mutableListOf<ImportIntakeSnapshot>()

        override fun commitIntake(
            identity: ImportRequestIdentity,
            snapshot: ImportIntakeSnapshot,
            allocateIds: (requiredDuplicateIds: Int) -> ImportIntakeIds,
        ): ImportIntakeResult {
            snapshots += snapshot
            throw throwable
        }
    }

    /**
     * The storage boundary converts `Exception` only (DEF-IMPORT-ENOSPC-CRASH-01, D-276 item 2):
     * a fatal `Error` is not a storage verdict and must escape. The `RestorePreflightUseCaseTest`
     * fatal-error precedent is the same rule on the restore path.
     */
    @Test
    fun aFatalErrorFromTheSpinePropagatesInsteadOfBecomingTheTypedFailure() {
        val port = ThrowingIntakePort(OutOfMemoryError("injected"))
        assertFailsWith<OutOfMemoryError> {
            orchestrator(port).intake(cmbInput(newSession(), listOf(cmbRow())))
        }
        assertEquals(1, port.snapshots.size)
    }

    /**
     * Coroutine cancellation is not a storage verdict either: the boundary rethrows it, so a
     * cancelled dispatch can never surface as a retryable typed "import aborted".
     */
    @Test
    fun aCancellationFromTheSpineIsRethrownInsteadOfBecomingTheTypedFailure() {
        val port = ThrowingIntakePort(CancellationException("cancelled"))
        assertFailsWith<CancellationException> {
            orchestrator(port).intake(cmbInput(newSession(), listOf(cmbRow())))
        }
        assertEquals(1, port.snapshots.size)
    }

    // ------------------------------------------------ D-372 batch 2b: the session-item writer

    private class RecordingSessionItemPort(
        /** D-372 batch 5: shared call-order log, so a test can pin the header-before-dispatch order. */
        private val events: MutableList<String>? = null,
    ) : ImportSessionItemPort {
        data class Header(
            val inputRef: String,
            val formatId: String,
            val expectedRecordCount: Int,
            val createdAt: String,
        )

        val headers = mutableListOf<Header>()
        val progressBatches = mutableListOf<List<ImportSessionItemWrite>>()

        /** The one-step form is preserved for callers that still write a whole session at once. */
        val singleShotBatches = mutableListOf<List<ImportSessionItemWrite>>()

        override fun recordSessionHeader(
            ledgerId: LedgerId,
            inputRef: String,
            formatId: String,
            expectedRecordCount: Int,
            createdAt: String,
        ) {
            headers += Header(inputRef, formatId, expectedRecordCount, createdAt)
            events?.add("header")
        }

        override fun recordSessionItems(
            ledgerId: LedgerId,
            inputRef: String,
            formatId: String,
            expectedRecordCount: Int,
            createdAt: String,
            items: List<ImportSessionItemWrite>,
        ) {
            singleShotBatches += items
        }

        override fun recordSessionItemProgress(
            ledgerId: LedgerId,
            inputRef: String,
            items: List<ImportSessionItemWrite>,
        ) {
            progressBatches += items
            events?.add("progress-${items.size}")
        }

        override fun ownerRequestId(
            ledgerId: LedgerId,
            sourceId: String,
        ): String? = null
    }

    /**
     * D-372 batch 5: a writer whose chosen call raises. [onHeader] picks the header write (the
     * first call of a pick) or the item-progress write (the first call after a committed batch).
     */
    private class ThrowingSessionItemPort(
        private val throwable: Throwable,
        private val onHeader: Boolean = true,
    ) : ImportSessionItemPort {
        override fun recordSessionHeader(
            ledgerId: LedgerId,
            inputRef: String,
            formatId: String,
            expectedRecordCount: Int,
            createdAt: String,
        ) {
            if (onHeader) throw throwable
        }

        override fun recordSessionItems(
            ledgerId: LedgerId,
            inputRef: String,
            formatId: String,
            expectedRecordCount: Int,
            createdAt: String,
            items: List<ImportSessionItemWrite>,
        ): Unit = throw throwable

        override fun recordSessionItemProgress(
            ledgerId: LedgerId,
            inputRef: String,
            items: List<ImportSessionItemWrite>,
        ) {
            if (!onHeader) throw throwable
        }

        override fun ownerRequestId(
            ledgerId: LedgerId,
            sourceId: String,
        ): String? = null
    }

    /** D-372 batch 5: writes the header, then raises on the first item-progress batch. */
    private class FailingProgressSessionPort : ImportSessionItemPort {
        var headers = 0

        override fun recordSessionHeader(
            ledgerId: LedgerId,
            inputRef: String,
            formatId: String,
            expectedRecordCount: Int,
            createdAt: String,
        ) {
            headers++
        }

        override fun recordSessionItems(
            ledgerId: LedgerId,
            inputRef: String,
            formatId: String,
            expectedRecordCount: Int,
            createdAt: String,
            items: List<ImportSessionItemWrite>,
        ): Unit = throw IllegalStateException("injected session write failure")

        override fun recordSessionItemProgress(
            ledgerId: LedgerId,
            inputRef: String,
            items: List<ImportSessionItemWrite>,
        ): Unit = throw IllegalStateException("injected session write failure")

        override fun ownerRequestId(
            ledgerId: LedgerId,
            sourceId: String,
        ): String? = null
    }

    private class RejectingIntakePort(
        private val rejectOrdinal: Int,
    ) : ImportIntakeCommitPort {
        override fun commitIntake(
            identity: ImportRequestIdentity,
            snapshot: ImportIntakeSnapshot,
            allocateIds: (requiredDuplicateIds: Int) -> ImportIntakeIds,
        ): ImportIntakeResult {
            if (snapshot.recordOrdinal == rejectOrdinal) {
                return ImportIntakeResult.Rejected(SpineDiagnostics.candidateNotPending(ImportCandidateId("candidate-rejected")))
            }
            val ids = allocateIds(0)
            return ImportIntakeResult.Accepted(
                receipt = ImportReceipt(identity.requestId, ids.sourceId, ids.evidenceId, ids.candidateId, null, null),
                returnedIds = emptyList(),
            )
        }
    }

    private class NullSourceAcceptedPort : ImportIntakeCommitPort {
        override fun commitIntake(
            identity: ImportRequestIdentity,
            snapshot: ImportIntakeSnapshot,
            allocateIds: (requiredDuplicateIds: Int) -> ImportIntakeIds,
        ): ImportIntakeResult {
            val ids = allocateIds(0)
            return ImportIntakeResult.Accepted(
                receipt = ImportReceipt(identity.requestId, null, ids.evidenceId, ids.candidateId, null, null),
                returnedIds = emptyList(),
            )
        }
    }

    /**
     * D-372 batch 2b: every physical row reaches the optional writer with the disposition its
     * own outcome produced — intaken, parser_rejected, intake_failed and skipped_no_funds —
     * and the header carries the parsed physical-row count. The NO_FUNDS row exists only on
     * the self-entry arm (a 转账 missing its second leg), so that format supplies it.
     */
    @Test
    fun theSessionWriterReceivesEveryPhysicalRowWithItsDisposition() {
        val writer = RecordingSessionItemPort()
        val session = newSession()
        val rows =
            listOf(
                listOf("支出", "2026-03-01 08:00:00", "5.00", "CNY", "餐饮", "", "现金", "", "ok"),
                listOf("未知类型", "2026-03-02 09:00:00", "6.00", "CNY", "", "", "", "", "bad"),
                listOf("转账", "2026-03-03 10:00:00", "7.00", "CNY", "", "", "现金", "", "missing-leg"),
                listOf("支出", "2026-03-04 11:00:00", "8.00", "", "餐饮", "", "现金", "", "no-currency"),
            )
        val outcome =
            orchestrator(RecordingIntakePort(), sessionItems = writer).intake(
                ImportFileIntakeInput(
                    format = ImportFormatCapabilities.SELF_ENTRY_XLSX.identifier,
                    platform = ImportPlatformKind.DESKTOP,
                    session = session,
                    bytes = selfEntryVariant(rows),
                ),
            )

        val accepted = assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
        assertEquals(
            listOf(
                ImportIntakeRecordDisposition.INTAKE_ACCEPTED,
                ImportIntakeRecordDisposition.PARSER_REJECTED,
                ImportIntakeRecordDisposition.INTAKE_ACCEPTED,
                ImportIntakeRecordDisposition.INTAKE_ACCEPTED,
            ),
            accepted.records.map { it.disposition },
        )
        // The header lands once, before the dispatch, with the parsed physical-row count.
        val header = writer.headers.single()
        assertEquals(session.inputRef, header.inputRef)
        assertEquals("self-entry-xlsx", header.formatId)
        assertEquals(4, header.expectedRecordCount)
        // The rows then leave in one bounded batch (the session is well under the batch size).
        val call = writer.progressBatches.single()
        assertEquals(4, call.size)
        assertEquals(emptyList(), writer.singleShotBatches)
        assertEquals(listOf(0, 1, 2, 3), call.map { it.recordOrdinal })
        assertEquals(
            listOf(
                ImportSessionItemDisposition.INTAKEN,
                ImportSessionItemDisposition.PARSER_REJECTED,
                ImportSessionItemDisposition.SKIPPED_NO_FUNDS,
                ImportSessionItemDisposition.INTAKEN,
            ),
            call.map { it.disposition },
        )
        // Initial selection: only the complete intaken row starts selected; the skipped row and
        // the incomplete intaken row (blank 币种) start unselected.
        assertEquals(listOf(true, false, false, false), call.map { it.selected })
        assertEquals("REQUIRED_FACT_MISSING", call[1].diagnosticCode)
        assertEquals("incomplete", call[1].diagnosticSeverity)
        assertEquals("field", call[1].diagnosticScope)
        assertEquals("type", call[1].diagnosticFieldRole)
        assertEquals(null, call[1].intakeRequestId)
        assertEquals(null, call[1].sourceId)
        assertEquals(null, call[0].reviewMarker)
        assertTrue(!call[0].intakeRequestId.isNullOrEmpty())
        assertTrue(!call[0].sourceId.isNullOrEmpty())
        assertTrue(!call[2].sourceId.isNullOrEmpty())
        assertTrue(!call[3].intakeRequestId.isNullOrEmpty())
        assertTrue(!call[3].sourceId.isNullOrEmpty())
    }

    /**
     * QUAL-R2-03: the session default follows the spine predicate — VALID_COMPLETE alone is not
     * enough, and a complete row with UNRESOLVED funding stays unselected (the future provider
     * path must not inherit a selectable default).
     */
    @Test
    fun aCompleteUnresolvedFundingRowStartsUnselected() {
        assertTrue(
            sessionItemSelectedByDefault(
                ImportSessionItemDisposition.INTAKEN,
                ImportCompleteness.VALID_COMPLETE,
                ImportFundingState.SETTLED,
            ),
        )
        assertFalse(
            sessionItemSelectedByDefault(
                ImportSessionItemDisposition.INTAKEN,
                ImportCompleteness.VALID_COMPLETE,
                ImportFundingState.UNRESOLVED,
            ),
        )
        assertFalse(
            sessionItemSelectedByDefault(
                ImportSessionItemDisposition.INTAKEN,
                ImportCompleteness.VALID_INCOMPLETE,
                ImportFundingState.SETTLED,
            ),
        )
        assertFalse(
            sessionItemSelectedByDefault(
                ImportSessionItemDisposition.SKIPPED_NO_FUNDS,
                ImportCompleteness.VALID_COMPLETE,
                ImportFundingState.NO_FUNDS,
            ),
        )
    }

    /**
     * D-372 batch 3: the Alipay row's safe review marker rides the session item exactly like
     * the WeChat marker does, and a held (UNRESOLVED funding) row starts unselected.
     */
    @Test
    fun theAlipayReviewMarkerReachesTheSessionWriter() {
        val writer = RecordingSessionItemPort()
        val session = newSession()
        val outcome =
            orchestrator(RecordingIntakePort(), sessionItems = writer).intake(
                ImportFileIntakeInput(
                    format = ImportFormatCapabilities.ALIPAY_CSV.identifier,
                    platform = ImportPlatformKind.DESKTOP,
                    session = session,
                    bytes = alipayCsvBytes(),
                ),
            )

        assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
        val writtenItems = writer.progressBatches.single()
        val item = writtenItems.single()
        assertEquals(ImportSessionItemDisposition.INTAKEN, item.disposition)
        assertEquals(false, item.selected)
        assertEquals("review:third-party-payment", item.reviewMarker)
    }

    /** Synthetic Alipay bytes: one 亲友代付 row whose payment came from another person. */
    private fun alipayCsvBytes(): ByteArray =
        buildString {
            (0..22).forEach { append("SYN-META-").append(it).append("\n") }
            append(AlipaySourceTokens.HEADER_TOKENS.joinToString(",")).append(",\n")
            append(
                listOf(
                    "2026-09-02 10:00:00",
                    "亲友代付",
                    "SYN-COUNTERPARTY",
                    "SYN-ACCOUNT",
                    "SYN-PRODUCT",
                    "支出",
                    "66.00",
                    "",
                    "代付成功",
                    "SYN-TXNO\t",
                    "",
                    "SYN-NOTE",
                ).joinToString(","),
            ).append(",\n")
        }.toByteArray(Charsets.UTF_8)

    /** A spine rejection is the row's `intake_failed` disposition, never a silent omission. */
    @Test
    fun aRejectedRowReachesTheSessionWriterAsIntakeFailed() {
        val writer = RecordingSessionItemPort()
        val session = newSession()
        val outcome =
            orchestrator(RejectingIntakePort(rejectOrdinal = 1), sessionItems = writer).intake(
                cmbInput(session, listOf(cmbRow(), cmbRow(date = "20260902"))),
            )

        val accepted = assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
        assertEquals(
            listOf(ImportIntakeRecordDisposition.INTAKE_ACCEPTED, ImportIntakeRecordDisposition.INTAKE_REJECTED),
            accepted.records.map { it.disposition },
        )
        assertEquals(2, writer.headers.single().expectedRecordCount)
        val call = writer.progressBatches.single()
        assertEquals(
            listOf(ImportSessionItemDisposition.INTAKEN, ImportSessionItemDisposition.INTAKE_FAILED),
            call.map { it.disposition },
        )
        assertEquals(listOf(true, false), call.map { it.selected })
        assertEquals("SPINE_CANDIDATE_NOT_PENDING", call[1].diagnosticCode)
    }

    /** An empty-record session still writes its `expected_record_count = 0` header. */
    @Test
    fun anEmptyRecordSessionStillWritesItsZeroExpectedCountHeader() {
        val writer = RecordingSessionItemPort()
        val outcome =
            orchestrator(RecordingIntakePort(), sessionItems = writer).intake(
                ImportFileIntakeInput(
                    format = ImportFormatCapabilities.SELF_ENTRY_XLSX.identifier,
                    platform = ImportPlatformKind.DESKTOP,
                    session = newSession(),
                    bytes = selfEntryVariant(emptyList()),
                ),
            )

        val accepted = assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
        assertEquals(0, accepted.records.size)
        // The header is the whole session here: zero physical rows, and no item batch at all.
        assertEquals(0, writer.headers.single().expectedRecordCount)
        assertEquals(emptyList(), writer.progressBatches)
        assertEquals(emptyList(), writer.singleShotBatches)
    }

    /**
     * A row that did reach the spine as intaken cannot be written without its source id (the
     * table's CHECK forbids it); losing the marker silently is worse, so the batch fails closed
     * with the existing payload-free typed storage failure and writes no session item. The header
     * has already committed by then (D-372 batch 5), which is what lets recovery state that the
     * pick had one physical row and could not explain it.
     */
    @Test
    fun anAcceptedRowWithoutASourceIdFailsClosed() {
        val writer = RecordingSessionItemPort()
        val outcome = orchestrator(NullSourceAcceptedPort(), sessionItems = writer).intake(cmbInput(newSession(), listOf(cmbRow())))

        val rejected = assertIs<ImportFileIntakeOutcome.Rejected>(outcome)
        assertEquals(ImportIntakeBatchFailure.StorageUnavailable, rejected.failure)
        assertEquals(1, writer.headers.single().expectedRecordCount)
        assertEquals(emptyList(), writer.progressBatches)
        assertEquals(emptyList(), writer.singleShotBatches)
    }

    /** The NoChange replay path has the same requirement: recover the source or fail closed. */
    @Test
    fun aNoChangeWithoutARecoverableSourceIdFailsClosed() {
        val writer = RecordingSessionItemPort()
        val outcome =
            orchestrator(RecordingIntakePort(RecordingIntakePort.Mode.NO_CHANGE), sessionItems = writer)
                .intake(cmbInput(newSession(), listOf(cmbRow())))

        val rejected = assertIs<ImportFileIntakeOutcome.Rejected>(outcome)
        assertEquals(ImportIntakeBatchFailure.StorageUnavailable, rejected.failure)
        assertEquals(1, writer.headers.single().expectedRecordCount)
        assertEquals(emptyList(), writer.progressBatches)
    }

    /**
     * D-372 batch 5: the header is the first thing a pick writes, so a cancellation raised there
     * is rethrown before any source dispatch — the call never starts a session it cannot describe.
     */
    @Test
    fun aCancellationFromTheHeaderWriteIsRethrownBeforeAnyDispatch() {
        val port = RecordingIntakePort()
        assertFailsWith<CancellationException> {
            orchestrator(port, sessionItems = ThrowingSessionItemPort(CancellationException("cancelled"), onHeader = true))
                .intake(cmbInput(newSession(), listOf(cmbRow())))
        }
        assertEquals(0, port.snapshots.size)
    }

    /**
     * A cancellation raised by the item-progress write is not a storage verdict either: it is
     * rethrown after the records of that batch already committed, so it can never surface as a
     * retryable typed "import aborted".
     */
    @Test
    fun aCancellationFromTheProgressWriteIsRethrown() {
        val port = RecordingIntakePort()
        assertFailsWith<CancellationException> {
            orchestrator(port, sessionItems = ThrowingSessionItemPort(CancellationException("cancelled"), onHeader = false))
                .intake(cmbInput(newSession(), listOf(cmbRow())))
        }
        assertEquals(1, port.snapshots.size)
    }

    @Test
    fun aFatalErrorFromTheSessionWriterPropagates() {
        val port = RecordingIntakePort()
        assertFailsWith<OutOfMemoryError> {
            orchestrator(port, sessionItems = ThrowingSessionItemPort(OutOfMemoryError("injected"), onHeader = true))
                .intake(cmbInput(newSession(), listOf(cmbRow())))
        }
        assertEquals(0, port.snapshots.size)
    }

    /**
     * D-372 batch 5: a header that disagrees with the stored session is an identity
     * conflict, so it lands as the family's own pre-dispatch member — zero source dispatches, zero
     * intake writes, and a normal rejected landing for the host (never an exception escaping the
     * coroutine, which would also strand the single-flight slot).
     */
    @Test
    fun aHeaderConflictBecomesThePreDispatchSessionIdentityRejection() {
        val port = RecordingIntakePort()
        val outcome =
            orchestrator(
                port,
                sessionItems = ThrowingSessionItemPort(ImportSessionHeaderConflictException("injected conflict"), onHeader = true),
            ).intake(cmbInput(newSession(), listOf(cmbRow())))

        val rejected = assertIs<ImportFileIntakeOutcome.Rejected>(outcome)
        assertEquals(ImportIntakeBatchFailure.SessionIdentityConflict, rejected.failure)
        assertEquals(0, port.snapshots.size)
    }

    /**
     * D-372 batch 5: the header commits after the parse and the bound and before the first source
     * dispatch. The shared event log pins the order rather than inferring it from counts.
     */
    @Test
    fun theSessionHeaderIsWrittenBeforeTheFirstSourceDispatch() {
        val events = mutableListOf<String>()
        val writer = RecordingSessionItemPort(events)
        val port = RecordingIntakePort(events = events)
        val outcome =
            orchestrator(port, sessionItems = writer)
                .intake(cmbInput(newSession(), listOf(cmbRow(), cmbRow(date = "20260902"))))

        assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
        assertEquals(listOf("header", "dispatch-0", "dispatch-1", "progress-2"), events)
    }

    /**
     * D-372 batch 5 (performance): a pick well past the batch bound leaves storage in bounded
     * batches instead of one commit per row or one commit for the whole session.
     */
    @Test
    fun knownDispositionsLeaveInBoundedBatchesWhileTheDispatchRuns() {
        val writer = RecordingSessionItemPort()
        val rows = (1..5).map { day -> cmbRow(date = "2026090$day") }
        val outcome = orchestrator(RecordingIntakePort(), sessionItems = writer, sessionItemFlushBatch = 2).intake(cmbInput(newSession(), rows))

        assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
        assertEquals(5, writer.headers.single().expectedRecordCount)
        assertEquals(
            listOf(listOf(0, 1), listOf(2, 3), listOf(4)),
            writer.progressBatches.map { batch -> batch.map { it.recordOrdinal } },
        )
        assertEquals(emptyList(), writer.singleShotBatches)
    }

    /**
     * D-372 batch 5: a failed item batch stops the dispatch with the typed storage failure. The
     * header stays, the rows of the failed batch keep their committed spine outcomes, and the
     * rows after it never reach the spine — so recovery can explain what exists and counts the
     * rest as unlocated.
     */
    @Test
    fun aProgressWriteFailureStopsTheDispatchAfterTheCommittedBatch() {
        val writer = FailingProgressSessionPort()
        val port = RecordingIntakePort()
        val outcome =
            orchestrator(port, sessionItems = writer, sessionItemFlushBatch = 2)
                .intake(cmbInput(newSession(), listOf(cmbRow(), cmbRow(date = "20260902"), cmbRow(date = "20260903"))))

        val rejected = assertIs<ImportFileIntakeOutcome.Rejected>(outcome)
        assertEquals(ImportIntakeBatchFailure.StorageUnavailable, rejected.failure)
        assertEquals(1, writer.headers)
        assertEquals(2, port.snapshots.size)
    }

    // ---------------------------------------------------------------- format / charset gates

    /**
     * A-04.2 flip: CCB XLS on Android is no longer a typed (a)-gate rejection — the matrix
     * unit flipped to AVAILABLE after A-04.1's instrumented verification, so the intake
     * dispatches the real fixture bytes to the parser. The dispatch face must equal the
     * P-49 oracle of tests/fixtures/batch-bp01-ccb-a.xls: 14 accepted records reach the
     * spine (the recording port's snapshots) and 4 parser-rejected rows never do. D-376
     * batch 1 admits the settled B10 refund row by its positive amount.
     */
    @Test
    fun ccbXlsOnAndroidNowDispatchesToTheParser() {
        val repositoryRoot =
            generateSequence(Path.of(System.getProperty("user.dir"))) { it.parent }
                .firstOrNull { Files.isRegularFile(it.resolve("settings.gradle.kts")) }
                ?: error("repository root not found")
        val fixtureBytes = Files.readAllBytes(repositoryRoot.resolve("tests/fixtures").resolve("batch-bp01-ccb-a.xls"))

        val port = RecordingIntakePort()
        val outcome =
            orchestrator(port).intake(
                ImportFileIntakeInput(
                    format = ImportFormatCapabilities.CCB_XLS.identifier,
                    platform = ImportPlatformKind.ANDROID,
                    session = newSession(),
                    bytes = fixtureBytes,
                ),
            )

        val accepted = assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
        assertEquals(18, accepted.records.size)
        assertEquals(14, accepted.records.count { it.disposition == ImportIntakeRecordDisposition.INTAKE_ACCEPTED })
        assertEquals(4, accepted.records.count { it.disposition == ImportIntakeRecordDisposition.PARSER_REJECTED })
        assertEquals(14, port.snapshots.size)
    }

    @Test
    fun unsupportedGb18030CharsetIsTypedAndNeverReachesTheParser() {
        val outcome =
            orchestrator(RecordingIntakePort(), charsetSupported = { false }).intake(
                ImportFileIntakeInput(
                    format = ImportFormatCapabilities.ALIPAY_CSV.identifier,
                    platform = ImportPlatformKind.DESKTOP,
                    session = newSession(),
                    bytes = ByteArray(0),
                ),
            )
        val rejected = assertIs<ImportFileIntakeOutcome.Rejected>(outcome)
        val failure = assertIs<ImportIntakeBatchFailure.FormatUnavailable>(rejected.failure)
        assertEquals(ImportFormatUnavailableReason.CHARSET_UNSUPPORTED, failure.reason)
        assertEquals(ImportFormatCapabilities.ALIPAY_CSV.identifier, failure.formatId)
    }

    @Test
    fun wholeBatchParserRejectionStaysTypedAndWritesNothing() {
        val port = RecordingIntakePort()
        val outcome =
            orchestrator(port).intake(
                ImportFileIntakeInput(
                    format = ImportFormatCapabilities.CMB_CSV.identifier,
                    platform = ImportPlatformKind.DESKTOP,
                    session = newSession(),
                    bytes = ByteArray(0),
                ),
            )
        val rejected = assertIs<ImportFileIntakeOutcome.Rejected>(outcome)
        val failure = assertIs<ImportIntakeBatchFailure.ParserRejected>(rejected.failure)
        assertEquals("INPUT_DECODE_FAILED", failure.diagnostic.code)
        assertEquals(0, port.snapshots.size)
    }

    // ---------------------------------------------------------------- P8-04 i2: the fifth matrix format (D-13/D-16)

    /**
     * The orchestrator dispatches SELF_ENTRY_XLSX to the new parser exactly like the four
     * frozen arms: the generated template's 3 example rows reach the spine as their D-16
     * facts (with the 币种-blank rows riding the incomplete-candidate path), and the
     * D-18 missing-leg pin is observable on the snapshot.
     */
    @Test
    fun selfEntryXlsxDispatchesToTheNewParserWithTheD16Facts() {
        val port = RecordingIntakePort()
        val templateBytes = SelfEntryTemplateGenerator.generateTemplate()
        val outcome =
            orchestrator(port).intake(
                ImportFileIntakeInput(
                    format = ImportFormatCapabilities.SELF_ENTRY_XLSX.identifier,
                    platform = ImportPlatformKind.DESKTOP,
                    session = newSession(),
                    bytes = templateBytes,
                ),
            )

        val accepted = assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
        assertEquals(3, accepted.records.size)
        assertTrue(accepted.records.all { it.disposition == ImportIntakeRecordDisposition.INTAKE_ACCEPTED })
        assertEquals(3, port.snapshots.size)
        val expense = port.snapshots[0]
        assertEquals(com.unifiedledger.application.ImportRecordKind.ORDINARY_FLOW_SOURCE, expense.recordKind)
        assertEquals("out", expense.facts.directionToken)
        assertEquals(1234L, expense.facts.amountMinor)
        assertEquals("2026-01-01T10:00:00+08:00", expense.facts.occurredAt)
        assertEquals(ImportFundingState.SETTLED, expense.facts.fundingState)
        val transfer = port.snapshots[2]
        assertEquals(com.unifiedledger.application.ImportRecordKind.TRANSFER_FLOW_SOURCE, transfer.recordKind)
        assertEquals(ImportFundingState.SETTLED, transfer.facts.fundingState)
    }

    /**
     * P8-04 i4: the fifth format flipped to AVAILABLE on Android (the on-device SAF
     * full-chain instrumented evidence of `SelfEntryAndroidInstrumentedTest`), so Android
     * input now dispatches into the parser exactly like a desktop input — the empty-bytes
     * batch rejection proves the dispatch really happened (the preserved (a) gate no longer
     * intercepts; that gate stays for any future format re-entering the matrix pending).
     */
    @Test
    fun selfEntryXlsxOnAndroidDispatchesIntoTheParserLikeAnyPlatform() {
        val port = RecordingIntakePort()
        val session = newSession()
        val outcome =
            orchestrator(port).intake(
                ImportFileIntakeInput(
                    format = ImportFormatCapabilities.SELF_ENTRY_XLSX.identifier,
                    platform = ImportPlatformKind.ANDROID,
                    session = session,
                    bytes = ByteArray(0),
                ),
            )

        val rejected = assertIs<ImportFileIntakeOutcome.Rejected>(outcome)
        val failure = assertIs<ImportIntakeBatchFailure.ParserRejected>(rejected.failure)
        assertEquals("INPUT_DECODE_FAILED", failure.diagnostic.code)
        assertEquals(session.inputRef, failure.diagnostic.inputRef)
        assertEquals(0, port.snapshots.size)
    }

    /** The matrix declaration itself (D-13 + i4 flip): five formats, AVAILABLE on both platforms. */
    @Test
    fun theMatrixCarriesTheFifthDescriptorAsAvailableOnBothPlatforms() {
        assertEquals(5, ImportFormatCapabilities.ALL.size)
        assertEquals("self-entry-xlsx", ImportFormatCapabilities.SELF_ENTRY_XLSX.identifier.value)
        assertEquals(
            ImportFormatAvailability.AVAILABLE,
            ImportFormatCapabilities.SELF_ENTRY_XLSX.availabilityOn(ImportPlatformKind.ANDROID),
        )
        assertEquals(
            ImportFormatAvailability.AVAILABLE,
            ImportFormatCapabilities.SELF_ENTRY_XLSX.availabilityOn(ImportPlatformKind.DESKTOP),
        )
    }

    /**
     * P8-04 i3a (D-18): with a catalog injected, the self-entry arm name-matches every
     * accepted row — the D-19 basis rides the summaries (source text -> target name), a
     * matched row keeps its parsed completeness, and a matched-failure row is demoted from
     * VALID_COMPLETE to VALID_INCOMPLETE (the D-6 semantics: low confidence, outside the
     * duplicate-family gate). Both rows fill the 币种 cell, so each parses VALID_COMPLETE
     * and only the match outcome separates them.
     */
    @Test
    fun selfEntryWithACatalogMatchesNamesCarriesTheBasisAndDemotesUnmatchedRows() {
        val port = RecordingIntakePort()
        val catalogLedgerId = LedgerId("ledger-p804-i3a-catalog")

        fun account(
            id: String,
            name: String,
        ): Account =
            Account(
                id = AccountId(id),
                ledgerId = catalogLedgerId,
                kind = AccountKind.ASSET,
                currency = CurrencyUnit("CNY", 2),
                ownedByUser = true,
                realAccount = true,
                name = name,
            )

        fun category(
            id: String,
            name: String,
            parentId: CategoryId?,
        ): Category =
            Category(
                id = CategoryId(id),
                ledgerId = catalogLedgerId,
                parentId = parentId,
                postingAccountId = null,
                active = true,
                name = name,
            )

        val catalog =
            when (
                val result =
                    LedgerCatalog.create(
                        accounts = listOf(account("acc-cash", "现金"), account("acc-bank", "银行卡")),
                        categories =
                            listOf(
                                category("cat-food-parent", "食品", null),
                                category("cat-food", "餐饮", CategoryId("cat-food-parent")),
                                category("cat-salary", "工资", null),
                            ),
                    )
            ) {
                is DomainResult.Success -> result.value
                is DomainResult.Failure -> throw IllegalStateException("fixture catalog rejected")
            }

        // Two fresh rows behind the pristine header: a matched expense (分类 餐饮, 账户 现金)
        // and a matched-failure expense (账户 不存在的账户 — demoted, basis carries the reason).
        val bytes =
            selfEntryVariant(
                listOf(
                    listOf("支出", "2026-03-01 08:00:00", "5.00", "CNY", "餐饮", "", "现金", "", "matched"),
                    listOf("支出", "2026-03-02 09:00:00", "6.00", "CNY", "餐饮", "", "不存在账户", "", "unmatched"),
                ),
            )
        val outcome =
            orchestrator(port).intake(
                ImportFileIntakeInput(
                    format = ImportFormatCapabilities.SELF_ENTRY_XLSX.identifier,
                    platform = ImportPlatformKind.DESKTOP,
                    session = newSession(),
                    bytes = bytes,
                    catalog = catalog,
                ),
            )

        val accepted = assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
        assertEquals(2, accepted.records.size)
        assertTrue(accepted.records.all { it.disposition == ImportIntakeRecordDisposition.INTAKE_ACCEPTED })
        assertTrue(port.snapshots.all { it.candidateRuleOverride == "self_entry_v1" })
        // Row 0: matched — the basis carries the verbatim source texts and the catalog
        // target names; the parsed VALID_COMPLETE stays untouched.
        val matchedBasis = assertIs<SelfEntryMatchBasis>(accepted.records[0].matchBasis)
        assertEquals("餐饮", matchedBasis.categorySourceText)
        assertEquals("餐饮", matchedBasis.categoryTargetName)
        assertNull(matchedBasis.categoryUnmatchedReason)
        assertEquals("现金", matchedBasis.fundingAccountSourceText)
        assertEquals("现金", matchedBasis.fundingAccountTargetName)
        assertFalse(matchedBasis.unconsumedCategoryText)
        // P8-04 i3b (D-19): the bare-leaf unique hit reports the 精确 match method.
        assertEquals("exact", matchedBasis.categoryMatchMethod)
        assertEquals(ImportCompleteness.VALID_COMPLETE, port.snapshots[0].completeness)
        // Row 1: matched-failure — the verbatim reason token rides the basis and the parsed
        // VALID_COMPLETE is DEMOTED to VALID_INCOMPLETE (the D-6 failure face: low
        // confidence, outside the duplicate-family gate).
        val unmatchedBasis = assertIs<SelfEntryMatchBasis>(accepted.records[1].matchBasis)
        assertEquals("不存在账户", unmatchedBasis.fundingAccountSourceText)
        assertNull(unmatchedBasis.fundingAccountTargetName)
        assertEquals("ACCOUNT_NOT_FOUND", unmatchedBasis.fundingAccountUnmatchedReason)
        assertEquals(ImportCompleteness.VALID_INCOMPLETE, port.snapshots[1].completeness)

        // P8-04 i3b (D-18/D-7): the accepted branch carries the candidate id on EVERY
        // accepted record (uniform across formats); the self-entry arm additionally carries
        // the note text and the matched prefill (the unmatched row carries none).
        val matchedRecord = accepted.records[0]
        val unmatchedRecord = accepted.records[1]
        assertEquals(accepted.newCandidateIds[0], matchedRecord.candidateId)
        assertEquals("matched", matchedRecord.noteText)
        val matchedPrefill = assertIs<com.unifiedledger.application.SelfEntryPrefill>(matchedRecord.selfEntryPrefill)
        assertEquals(CategoryId("cat-food"), matchedPrefill.categoryId)
        assertEquals(AccountId("acc-cash"), matchedPrefill.fundingAccountId)
        assertNull(matchedPrefill.fromAccountId)
        assertNull(matchedPrefill.toAccountId)
        assertEquals(accepted.newCandidateIds[1], unmatchedRecord.candidateId)
        assertEquals("unmatched", unmatchedRecord.noteText)
        assertNull(unmatchedRecord.selfEntryPrefill)
    }

    /**
     * P8-04 i3a (D-18): an input without a catalog (every pre-i3a construction) leaves the
     * self-entry arm's completeness untouched and carries no basis — matching is simply
     * absent, never a silent all-unmatched face. The row fills the 币种 cell, so it parses
     * VALID_COMPLETE and the absence of a catalog is exactly what keeps it there. The
     * arm's rule override still rides: every self-entry candidate lands as
     * `self_entry_v1`.
     */
    @Test
    fun selfEntryWithoutACatalogKeepsTheCompletenessAndCarriesNoBasis() {
        val port = RecordingIntakePort()
        val outcome =
            orchestrator(port).intake(
                ImportFileIntakeInput(
                    format = ImportFormatCapabilities.SELF_ENTRY_XLSX.identifier,
                    platform = ImportPlatformKind.DESKTOP,
                    session = newSession(),
                    bytes =
                        selfEntryVariant(
                            listOf(
                                listOf("支出", "2026-03-03 10:00:00", "7.00", "CNY", "餐饮", "", "现金", "", "no catalog"),
                            ),
                        ),
                ),
            )

        val accepted = assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
        assertEquals(1, accepted.records.size)
        assertEquals(1, port.snapshots.size)
        assertNull(accepted.records.single().matchBasis)
        // P8-04 i3b: no catalog → no match → no prefill; the note still rides (it needs no
        // catalog) and the accepted branch still carries the candidate id.
        assertNull(accepted.records.single().selfEntryPrefill)
        assertEquals("no catalog", accepted.records.single().noteText)
        assertEquals(accepted.newCandidateIds.single(), accepted.records.single().candidateId)
        assertEquals("self_entry_v1", port.snapshots.single().candidateRuleOverride)
        // The parsed VALID_COMPLETE is untouched: without a catalog nothing demotes it.
        assertEquals(ImportCompleteness.VALID_COMPLETE, port.snapshots.single().completeness)
    }

    /**
     * P8-04 i3b (D-19): a full-path disambiguated category reports the 路径消歧 match method on
     * the basis — the display twin of D-024's resolution semantics. The legs all match, so the
     * transfer also demonstrates the transfer slots (category null, no funding slot, the
     * legs filled, no prefill category/from-to beyond the legs).
     */
    @Test
    fun aPathDisambiguatedCategoryReportsThePathMatchMethod() {
        val port = RecordingIntakePort()
        val catalogLedgerId = LedgerId("ledger-p804-i3b-path")

        fun account(
            id: String,
            name: String,
        ): Account =
            Account(
                id = AccountId(id),
                ledgerId = catalogLedgerId,
                kind = AccountKind.ASSET,
                currency = CurrencyUnit("CNY", 2),
                ownedByUser = true,
                realAccount = true,
                name = name,
            )

        fun category(
            id: String,
            name: String,
            parentId: CategoryId?,
        ): Category =
            Category(
                id = CategoryId(id),
                ledgerId = catalogLedgerId,
                parentId = parentId,
                postingAccountId = null,
                active = true,
                name = name,
            )

        val catalog =
            when (
                val result =
                    LedgerCatalog.create(
                        accounts = listOf(account("acc-cash", "现金"), account("acc-bank", "银行卡")),
                        categories =
                            listOf(
                                category("cat-a", "父A", null),
                                category("cat-b", "父B", null),
                                category("cat-a-x", "子X", CategoryId("cat-a")),
                                category("cat-b-x", "子X", CategoryId("cat-b")),
                            ),
                    )
            ) {
                is DomainResult.Success -> result.value
                is DomainResult.Failure -> throw IllegalStateException("fixture catalog rejected")
            }

        // A transfer row whose legs resolve: 现金 → 银行卡. Its category text (父A/子X) is
        // never consumed by a transfer, so the method probe rides an expense row instead;
        // the second row carries the same-name leaf disambiguated by the full path.
        val bytes =
            selfEntryVariant(
                listOf(
                    listOf("支出", "2026-03-05 08:00:00", "8.00", "CNY", "父A", "子X", "现金", "", "path row"),
                    listOf("转账", "2026-03-06 09:00:00", "9.00", "CNY", "父B", "子X", "现金", "银行卡", "transfer row"),
                ),
            )
        val outcome =
            orchestrator(port).intake(
                ImportFileIntakeInput(
                    format = ImportFormatCapabilities.SELF_ENTRY_XLSX.identifier,
                    platform = ImportPlatformKind.DESKTOP,
                    session = newSession(),
                    bytes = bytes,
                    catalog = catalog,
                ),
            )

        val accepted = assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
        assertEquals(2, accepted.records.size)
        // Row 0: the same-name leaf 子X resolved through the full parent path → "path".
        val pathBasis = assertIs<SelfEntryMatchBasis>(accepted.records[0].matchBasis)
        assertEquals("父A/子X", pathBasis.categorySourceText)
        assertEquals("子X", pathBasis.categoryTargetName)
        assertEquals("path", pathBasis.categoryMatchMethod)
        val pathPrefill = assertIs<com.unifiedledger.application.SelfEntryPrefill>(accepted.records[0].selfEntryPrefill)
        assertEquals(CategoryId("cat-a-x"), pathPrefill.categoryId)
        assertEquals(AccountId("acc-cash"), pathPrefill.fundingAccountId)
        // Row 1: the transfer — legs matched (prefill from/to), no category consumed, and
        // the unconsumed category text flags the display area.
        val transferBasis = assertIs<SelfEntryMatchBasis>(accepted.records[1].matchBasis)
        assertTrue(transferBasis.unconsumedCategoryText)
        assertNull(transferBasis.categoryTargetName)
        assertEquals("现金", transferBasis.fromAccountTargetName)
        assertEquals("银行卡", transferBasis.toAccountTargetName)
        val transferPrefill = assertIs<com.unifiedledger.application.SelfEntryPrefill>(accepted.records[1].selfEntryPrefill)
        assertNull(transferPrefill.categoryId)
        assertNull(transferPrefill.fundingAccountId)
        assertEquals(AccountId("acc-cash"), transferPrefill.fromAccountId)
        assertEquals(AccountId("acc-bank"), transferPrefill.toAccountId)
    }

    /**
     * P8-04 i3b: the four frozen formats' accepted records stay untouched by the self-entry
     * display carry — note/prefill/basis all null while the candidate id rides the accepted
     * branch uniformly. A CMB pick is the cheapest shared-branch probe.
     */
    @Test
    fun theFrozenFormatsAcceptedRecordsCarryOnlyTheCandidateId() {
        val port = RecordingIntakePort()
        val outcome =
            orchestrator(port).intake(cmbInput(newSession(), listOf(cmbRow())))

        val accepted = assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
        val record = accepted.records.single()
        assertEquals(accepted.newCandidateIds.single(), record.candidateId)
        assertNull(record.matchBasis)
        assertNull(record.noteText)
        assertNull(record.selfEntryPrefill)
    }

    // ---------------------------------------------------------------- P8-04 i3a: the self-entry variant workbook

    /**
     * A self-entry workbook variant: the generated six parts with the sheet's data rows
     * replaced by the given 9-column string rows (the generated header row spliced
     * verbatim; new strings appended to the generated sharedStrings pool) — the
     * SelfEntryXlsxParserJvmTest string-editing fixture strategy, in its minimal form.
     */
    private fun selfEntryVariant(rows: List<List<String>>): ByteArray {
        val parts = LinkedHashMap<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(SelfEntryTemplateGenerator.generateTemplate())).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                parts[entry.name] = zip.readBytes()
                zip.closeEntry()
            }
        }
        val sheetPart = "xl/worksheets/sheet1.xml"
        val sharedStringsPart = "xl/sharedStrings.xml"
        val sheetXml = parts.getValue(sheetPart).toString(Charsets.UTF_8)
        val sharedStringsXml = parts.getValue(sharedStringsPart).toString(Charsets.UTF_8)

        fun escapeXml(value: String): String =
            value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")

        val pool = LinkedHashMap<String, Int>()
        sharedStringsXml
            .substringBefore("</sst>")
            .split("<si><t>")
            .drop(1)
            .forEachIndexed { index, item -> pool[item.substringBefore("</t>")] = index }
        val originalCount = pool.size

        val headerRow = sheetXml.substringAfter("<sheetData>").substringBefore("</row>") + "</row>"
        val dataRows =
            rows
                .mapIndexed { index, values ->
                    val rowIndex = index + 2
                    "<row r=\"$rowIndex\">" +
                        values
                            .mapIndexed { column, value ->
                                val reference = (('A' + column).toString()) + rowIndex
                                if (column == 2) {
                                    // The amount column: an exact-text numeric cell (the generator's own shape).
                                    "<c r=\"$reference\"><v>${escapeXml(value)}</v></c>"
                                } else {
                                    val sharedIndex = pool.getOrPut(value) { pool.size }
                                    "<c r=\"$reference\" t=\"s\"><v>$sharedIndex</v></c>"
                                }
                            }.joinToString("") +
                        "</row>"
                }.joinToString("")
        val additions =
            pool.entries
                .drop(originalCount)
                .joinToString("") { "<si><t>${escapeXml(it.key)}</t></si>" }
        val newSharedStrings =
            sharedStringsXml
                .replace("</sst>", additions + "</sst>")
                .replace("count=\"$originalCount\"", "count=\"${pool.size}\"")
                .replace("uniqueCount=\"$originalCount\"", "uniqueCount=\"${pool.size}\"")
        parts[sheetPart] =
            (
                sheetXml.substringBefore("<sheetData>") +
                    "<sheetData>" +
                    headerRow +
                    dataRows +
                    "</sheetData>" +
                    sheetXml.substringAfter("</sheetData>")
            ).toByteArray(Charsets.UTF_8)
        parts[sharedStringsPart] = newSharedStrings.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            parts.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    // ---------------------------------------------------------------- D06 sanitization (plan 6.3)

    /**
     * D06 (plan section 6.3, spec sections 6.4/7 D06): sanitized intake diagnostics never echo
     * the original file content. Sensitive-looking synthetic tokens — a personal-looking name,
     * a `file:///` URI with a path, and a card-like number — are injected into the parsed bytes
     * both in a row that parses (its free-text remark carries them, so the spine snapshot
     * legitimately holds the parsed facts) and in a row that is typed-rejected, plus into bytes
     * that fail decoding whole-batch; every string field of the SURFACED outcomes (record
     * summaries and the batch diagnostic) must contain none of them, and the only reference
     * field carries the session's opaque handle (R-Q09-1), never content. The display name never
     * enters this layer at all: [ImportFileIntakeInput] carries bytes only, so no file-name
     * channel exists here (the session display-name surface is covered in app-ui).
     */
    @Test
    fun intakeDiagnosticsNeverEchoInjectedSensitiveFileContent() {
        val sensitiveName = "张三"
        val sensitiveUri = "file:///vault/synthetic-user/个人账单-2026-08.csv"
        val sensitiveCard = "6222020200112233445"
        val tokens = listOf(sensitiveName, sensitiveUri, sensitiveCard)
        val sensitiveRemark = "转账给$sensitiveName 卡号$sensitiveCard $sensitiveUri"
        // The remark is free text inside the raw row; a non-empty CMB remark must carry the
        // frozen leading tab, and the injected content must not contain a comma (it does not).
        val remarkRow =
            listOf("\t20260903", "\t09:15:00", "", "2.00", "999.00", "网联协议支付", "\t$sensitiveRemark")
                .joinToString(",") { "\"$it\"" }
        // The rejected row carries the same sensitive tokens in its type token and remark.
        val rejectedTypeRow =
            listOf("\t20260904", "\t10:00:00", "", "3.00", "996.00", "消费-$sensitiveName", "\t$sensitiveUri")
                .joinToString(",") { "\"$it\"" }

        val outcome =
            orchestrator(RecordingIntakePort()).intake(cmbInput(newSession(), listOf(remarkRow, rejectedTypeRow)))
        val accepted = assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
        assertEquals(
            listOf(ImportIntakeRecordDisposition.INTAKE_ACCEPTED, ImportIntakeRecordDisposition.PARSER_REJECTED),
            accepted.records.map { it.disposition },
        )
        val recordFields =
            accepted.records
                .flatMap { record ->
                    listOf(record.diagnosticCode, record.diagnosticSeverity, record.diagnosticScope, record.diagnosticFieldRole)
                }.filterNotNull()
        // D-097 safe-location digests only: no raw row, name, URI or identifier text surfaces.
        tokens.forEach { token -> assertTrue(recordFields.none { it.contains(token) }) }

        // Whole-batch decode failure over poisoned bytes that embed the same tokens.
        val session = newSession()
        val poisonedBytes =
            ("\uFEFF日期,备注\n$sensitiveName,$sensitiveCard,").toByteArray(Charsets.UTF_8) +
                byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        val rejectedOutcome =
            orchestrator(RecordingIntakePort()).intake(
                ImportFileIntakeInput(
                    format = ImportFormatCapabilities.CMB_CSV.identifier,
                    platform = ImportPlatformKind.DESKTOP,
                    session = session,
                    bytes = poisonedBytes,
                ),
            )
        val rejected = assertIs<ImportFileIntakeOutcome.Rejected>(rejectedOutcome)
        val failure = assertIs<ImportIntakeBatchFailure.ParserRejected>(rejected.failure)
        assertEquals("INPUT_DECODE_FAILED", failure.diagnostic.code)
        val diagnosticFields =
            listOfNotNull(
                failure.diagnostic.code,
                failure.diagnostic.severity,
                failure.diagnostic.scope,
                failure.diagnostic.inputRef,
                failure.diagnostic.fieldRole,
            )
        tokens.forEach { token -> assertTrue(diagnosticFields.none { it.contains(token) }) }
        // The only reference field is the session's opaque pick handle (R-Q09-1: a random
        // UUIDv7, never derived from URI, file name or content).
        assertEquals(session.inputRef, failure.diagnostic.inputRef)
    }
}
