package com.unifiedledger.data

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.ExecuteImportIntake
import com.unifiedledger.application.ImportContentFingerprint
import com.unifiedledger.application.ImportFileIntakeInput
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportFormatCapabilities
import com.unifiedledger.application.ImportIntakeBatchFailure
import com.unifiedledger.application.ImportIntakeRecordDisposition
import com.unifiedledger.application.ImportIntakeSessionIdentity
import com.unifiedledger.application.ImportPlatformKind
import com.unifiedledger.application.ImportSessionHeaderConflictException
import com.unifiedledger.application.ImportSessionItemDisposition
import com.unifiedledger.application.ImportSessionItemPort
import com.unifiedledger.application.ImportSessionItemProvenance
import com.unifiedledger.application.ImportSessionItemWrite
import com.unifiedledger.application.UuidV7Generator
import com.unifiedledger.application.UuidV7ImportIntakeIdSource
import com.unifiedledger.application.import.JvmImportFileIntake
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.LedgerId
import java.util.Properties
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * D-372 batch 5: the restartable-session base on the existing v40 tables.
 *
 * The three writes are pinned here: the header commits after the parse and before the first
 * source dispatch, the known row dispositions follow in bounded batches, and the read rebuilds a
 * session from what it stored plus the spine receipts that prove the rest. A row whose
 * disposition never reached storage is counted, never invented, and a row the spine did commit is
 * explained from its own source and receipt — so a crash costs at most the not-yet-flushed rows,
 * and the read never turns a count into an ordinal list.
 *
 * All fixtures are anonymous synthetic CMB CSV bytes; the real spine store and the real session
 * store run against an in-memory database opened with foreign keys ON, as the product does.
 */
class D372ImportSessionProgressTest {
    private val ledgerId = LedgerId("ledger-import-5-progress")
    private val randomCounter = AtomicInteger(0)

    private fun generator(): UuidV7Generator =
        UuidV7Generator(
            randomBytes = { count -> ByteArray(count) { randomCounter.getAndIncrement().toByte() } },
            timestampMillis = { 1_790_000_000_000L },
        )

    private fun newSession(): ImportIntakeSessionIdentity = ImportIntakeSessionIdentity.forFilePick(generator())

    private fun sqliteProperties(): Properties = Properties().apply { setProperty("foreign_keys", "true") }

    private fun withSessionDatabase(block: (LedgerDatabase, JdbcSqliteDriver) -> Unit) {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, sqliteProperties())
        try {
            LedgerDatabase.Schema.create(driver)
            block(LedgerDatabase(driver), driver)
        } finally {
            driver.close()
        }
    }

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

    private fun cmbRow(date: String = "20260901"): String =
        listOf("\t$date", "\t08:30:00", "", "1.00", "1000000.00", "网联协议支付", "")
            .joinToString(",") { "\"$it\"" }

    /** An unknown 交易类型 token is a typed row rejection: it never reaches the spine. */
    private fun unknownTypeRow(date: String): String =
        listOf("\t$date", "\t08:30:00", "", "2.00", "1000000.00", "SYN-UNKNOWN-TYPE", "")
            .joinToString(",") { "\"$it\"" }

    private fun intake(
        database: LedgerDatabase,
        driver: JdbcSqliteDriver,
        sessionItems: ImportSessionItemPort,
    ): JvmImportFileIntake =
        JvmImportFileIntake(
            ledgerId = ledgerId,
            executeIntake =
                ExecuteImportIntake(
                    commitPort = SqlDelightImportSpineStore(database, driver),
                    idSource = UuidV7ImportIntakeIdSource(generator()),
                    fingerprint = ImportContentFingerprint(),
                ),
            candidateGeneratedAt = { "2026-09-01T00:00:00Z" },
            sessionItems = sessionItems,
        )

    private fun input(
        session: ImportIntakeSessionIdentity,
        rows: List<String>,
    ) = ImportFileIntakeInput(
        format = ImportFormatCapabilities.CMB_CSV.identifier,
        platform = ImportPlatformKind.DESKTOP,
        session = session,
        bytes = cmbCsv(rows),
    )

    private fun rejectedWrite(
        ordinal: Int,
        selected: Boolean = false,
    ) = ImportSessionItemWrite(
        recordOrdinal = ordinal,
        disposition = ImportSessionItemDisposition.PARSER_REJECTED,
        selected = selected,
    )

    /** Writes the header, then refuses every item batch — the interrupted-pick shape. */
    private class FailingProgressWriter(
        private val delegate: ImportSessionItemPort,
    ) : ImportSessionItemPort {
        override fun recordSessionHeader(
            ledgerId: LedgerId,
            inputRef: String,
            formatId: String,
            expectedRecordCount: Int,
            createdAt: String,
        ) = delegate.recordSessionHeader(ledgerId, inputRef, formatId, expectedRecordCount, createdAt)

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
        ): String? = delegate.ownerRequestId(ledgerId, sourceId)
    }

    /**
     * The completed shape: every physical row persisted with its own disposition, the count
     * criterion met, and the stored selection reported as stored — not re-derived on read.
     */
    @Test
    fun aCompletedSessionIsTerminalWithEveryPhysicalRowPersisted() {
        withSessionDatabase { database, driver ->
            val store = SqlDelightImportSessionItemStore(database)
            val session = newSession()
            val outcome =
                intake(database, driver, store).intake(
                    input(session, listOf(cmbRow("20260901"), unknownTypeRow("20260902"), cmbRow("20260903"))),
                )

            val accepted = assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
            assertEquals(
                listOf(
                    ImportIntakeRecordDisposition.INTAKE_ACCEPTED,
                    ImportIntakeRecordDisposition.PARSER_REJECTED,
                    ImportIntakeRecordDisposition.INTAKE_ACCEPTED,
                ),
                accepted.records.map { it.disposition },
            )

            val recovery = store.readSession(ledgerId, session.inputRef)!!
            assertEquals(3L, recovery.expectedRecordCount)
            assertEquals(listOf(0, 1, 2), recovery.items.map { it.recordOrdinal })
            assertEquals(
                listOf(
                    ImportSessionItemDisposition.INTAKEN,
                    ImportSessionItemDisposition.PARSER_REJECTED,
                    ImportSessionItemDisposition.INTAKEN,
                ),
                recovery.items.map { it.disposition },
            )
            assertTrue(recovery.items.all { it.provenance == ImportSessionItemProvenance.PERSISTED })
            assertEquals(listOf(true, false, true), recovery.items.map { it.selected })
            assertEquals("SPINE_CMB_UNKNOWN_TOKEN", recovery.items[1].diagnosticCode)
            assertEquals(emptyList(), recovery.unprovenRows)
            assertEquals(0L, recovery.unlocatedRecordCount)
            assertTrue(recovery.isTerminal)
        }
    }

    /** An empty pick is a header with `expected_record_count = 0` and no item row at all. */
    @Test
    fun anEmptySessionWritesOnlyItsHeader() {
        withSessionDatabase { database, driver ->
            val store = SqlDelightImportSessionItemStore(database)
            val session = newSession()
            val outcome = intake(database, driver, store).intake(input(session, emptyList()))

            assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
            val recovery = store.readSession(ledgerId, session.inputRef)!!
            assertEquals(0L, recovery.expectedRecordCount)
            assertEquals(emptyList(), recovery.items)
            assertEquals(emptyList(), recovery.unprovenRows)
            assertEquals(0L, recovery.unlocatedRecordCount)
            assertTrue(recovery.isTerminal)
            assertEquals(emptyList(), queryColumn(driver, "SELECT record_ordinal FROM import_session_item"))
        }
    }

    /**
     * The header commits before the first source dispatch, so a pick whose item write then fails
     * still states how many physical rows it had. The row the spine committed is rebuilt from its
     * own receipt; its selection is not recovered, because none was ever stored.
     */
    @Test
    fun theHeaderLandsBeforeTheDispatchAndTheCommittedRowIsRebuiltFromItsReceipt() {
        withSessionDatabase { database, driver ->
            val store = SqlDelightImportSessionItemStore(database)
            val session = newSession()
            val outcome = intake(database, driver, FailingProgressWriter(store)).intake(input(session, listOf(cmbRow())))

            val rejected = assertIs<ImportFileIntakeOutcome.Rejected>(outcome)
            assertEquals(ImportIntakeBatchFailure.StorageUnavailable, rejected.failure)
            assertEquals(listOf("1"), queryColumn(driver, "SELECT expected_record_count FROM import_session WHERE input_ref = '${session.inputRef}'"))
            assertEquals(listOf("0"), queryColumn(driver, "SELECT COUNT(*) FROM import_session_item WHERE input_ref = '${session.inputRef}'"))

            val recovery = store.readSession(ledgerId, session.inputRef)!!
            assertEquals(1L, recovery.expectedRecordCount)
            val recovered = recovery.items.single()
            assertEquals(ImportSessionItemProvenance.RECOVERED_FROM_RECEIPT, recovered.provenance)
            assertEquals(ImportSessionItemDisposition.INTAKEN, recovered.disposition)
            assertFalse(recovered.selected)
            assertTrue(!recovered.sourceId.isNullOrEmpty())
            assertTrue(!recovered.intakeRequestId.isNullOrEmpty())
            assertEquals(emptyList(), recovery.unprovenRows)
            assertEquals(0L, recovery.unlocatedRecordCount)
            assertTrue(recovery.isTerminal)
        }
    }

    /**
     * The decisive vector: a row whose disposition never reached storage and which the spine never
     * took (a parser rejection) can only be counted as unlocated — nothing locates it — while the
     * committed rows around it come back from their receipts. The projection never fabricates a
     * rejection for the lost row.
     */
    @Test
    fun anUnstoredParserRejectedRowIsCountedNotInvented() {
        withSessionDatabase { database, driver ->
            val store = SqlDelightImportSessionItemStore(database)
            val session = newSession()
            val outcome =
                intake(database, driver, FailingProgressWriter(store))
                    .intake(input(session, listOf(unknownTypeRow("20260901"), cmbRow("20260902"), cmbRow("20260903"))))

            assertIs<ImportFileIntakeOutcome.Rejected>(outcome)
            val recovery = store.readSession(ledgerId, session.inputRef)!!
            assertEquals(3L, recovery.expectedRecordCount)
            assertEquals(listOf(1, 2), recovery.items.map { it.recordOrdinal })
            assertTrue(recovery.items.all { it.provenance == ImportSessionItemProvenance.RECOVERED_FROM_RECEIPT })
            assertEquals(emptyList(), recovery.unprovenRows)
            // One parsed record is unaccounted for and cannot be named by any ordinal.
            assertEquals(1L, recovery.unlocatedRecordCount)
            assertFalse(recovery.isTerminal)
            assertEquals(3L, recovery.accountedCount.toLong() + recovery.unlocatedRecordCount)
        }
    }

    /**
     * A source row without its receipt is located but not proven: the ordinal is listed instead of
     * being claimed as intaken or hidden inside the unlocated count.
     */
    @Test
    fun aSourceRowWithoutItsReceiptIsListedButNotClaimed() {
        withSessionDatabase { database, driver ->
            val store = SqlDelightImportSessionItemStore(database)
            val session = newSession()
            assertIs<ImportFileIntakeOutcome.Rejected>(
                intake(database, driver, FailingProgressWriter(store)).intake(input(session, listOf(cmbRow("20260901"), cmbRow("20260902")))),
            )
            driver.execute(
                null,
                "DELETE FROM import_receipt WHERE request_id = " +
                    "(SELECT owner_request_id FROM import_source_record WHERE input_ref = '${session.inputRef}' AND record_ordinal = 0)",
                0,
            )

            val recovery = store.readSession(ledgerId, session.inputRef)!!
            assertEquals(listOf(0), recovery.unprovenRows.map { it.recordOrdinal })
            assertEquals(listOf(1), recovery.items.map { it.recordOrdinal })
            assertEquals(2L, recovery.expectedRecordCount)
            assertEquals(0L, recovery.unlocatedRecordCount)
            assertFalse(recovery.isTerminal)
        }
    }

    /**
     * Sparse physical ordinals stay sparse: the parsers keep a record's physical ordinal and skip
     * blank lines without renumbering, so one session can hold ordinals 0, 2 and 7 with three
     * parsed records. The read reports exactly those ordinals and invents none.
     */
    @Test
    fun sparsePhysicalOrdinalsAreReportedExactly() {
        withSessionDatabase { database, _ ->
            val store = SqlDelightImportSessionItemStore(database)
            val inputRef = "session-sparse"
            store.recordSessionHeader(ledgerId, inputRef, "alipay-csv", 3, "2026-09-01T00:00:00Z")
            store.recordSessionItemProgress(ledgerId, inputRef, listOf(rejectedWrite(0), rejectedWrite(2, selected = true), rejectedWrite(7)))

            val recovery = store.readSession(ledgerId, inputRef)!!
            assertEquals(listOf(0, 2, 7), recovery.items.map { it.recordOrdinal })
            assertEquals(3L, recovery.expectedRecordCount)
            assertEquals(3, recovery.knownCount)
            assertEquals(emptyList(), recovery.unprovenRows)
            assertEquals(0L, recovery.unlocatedRecordCount)
            assertTrue(recovery.isTerminal)
        }
    }

    /**
     * A count an external database inflated is counted, never enumerated: the unlocated records
     * are one number, so the read costs nothing beyond the rows it can actually see.
     */
    @Test
    fun anOversizedExternalCountIsCountedNotEnumerated() {
        withSessionDatabase { database, driver ->
            val store = SqlDelightImportSessionItemStore(database)
            val inputRef = "session-oversized"
            store.recordSessionHeader(ledgerId, inputRef, "cmb-csv", 1, "2026-09-01T00:00:00Z")
            store.recordSessionItemProgress(ledgerId, inputRef, listOf(rejectedWrite(0)))
            driver.execute(
                null,
                "UPDATE import_session SET expected_record_count = 1000000000000 WHERE input_ref = '$inputRef'",
                0,
            )

            val recovery = store.readSession(ledgerId, inputRef)!!
            assertEquals(1_000_000_000_000L, recovery.expectedRecordCount)
            assertEquals(1, recovery.items.size)
            assertEquals(999_999_999_999L, recovery.unlocatedRecordCount)
            assertFalse(recovery.isTerminal)
        }
    }

    /**
     * A repeated write is a replay, not an overwrite: the first stored selection, the first
     * diagnostic and the first header stay, while a row the first batch never reached is filled
     * in by the next one.
     */
    @Test
    fun aRepeatedWriteKeepsTheFirstSelectionAndHeader() {
        withSessionDatabase { database, driver ->
            val store = SqlDelightImportSessionItemStore(database)
            val inputRef = "session-repeat"
            store.recordSessionHeader(ledgerId, inputRef, "cmb-csv", 2, "2026-09-01T00:00:00Z")
            store.recordSessionItemProgress(
                ledgerId,
                inputRef,
                listOf(
                    ImportSessionItemWrite(
                        recordOrdinal = 0,
                        disposition = ImportSessionItemDisposition.PARSER_REJECTED,
                        selected = false,
                        diagnosticCode = "SPINE_CMB_UNKNOWN_TOKEN",
                    ),
                ),
            )
            store.recordSessionItemProgress(
                ledgerId,
                inputRef,
                listOf(
                    ImportSessionItemWrite(
                        recordOrdinal = 0,
                        disposition = ImportSessionItemDisposition.PARSER_REJECTED,
                        selected = true,
                        diagnosticCode = "SPINE_OTHER_CODE",
                    ),
                    ImportSessionItemWrite(
                        recordOrdinal = 1,
                        disposition = ImportSessionItemDisposition.PARSER_REJECTED,
                        selected = true,
                    ),
                ),
            )

            assertEquals(
                listOf("0", "1"),
                queryColumn(driver, "SELECT selected FROM import_session_item WHERE input_ref = '$inputRef' ORDER BY record_ordinal"),
            )
            assertEquals(
                listOf("SPINE_CMB_UNKNOWN_TOKEN"),
                queryColumn(driver, "SELECT diagnostic_code FROM import_session_item WHERE input_ref = '$inputRef' AND record_ordinal = 0"),
            )

            // The same header again is a replay: the first count and creation time stay.
            store.recordSessionHeader(ledgerId, inputRef, "cmb-csv", 2, "2026-09-02T00:00:00Z")
            assertEquals(
                listOf("2|2026-09-01T00:00:00Z"),
                queryColumn(driver, "SELECT expected_record_count || '|' || created_at FROM import_session WHERE input_ref = '$inputRef'"),
            )

            val recovery = store.readSession(ledgerId, inputRef)!!
            assertEquals(listOf(false, true), recovery.items.map { it.selected })
            assertEquals(emptyList(), recovery.unprovenRows)
            assertTrue(recovery.isTerminal)
        }
    }

    /**
     * A header write that disagrees with the stored session is an identity conflict: the same
     * handle would otherwise describe two different picks, so it fails closed and the stored
     * header keeps describing the pick it was written for.
     */
    @Test
    fun aHeaderConflictIsRejectedWithoutRewritingTheSession() {
        withSessionDatabase { database, driver ->
            val store = SqlDelightImportSessionItemStore(database)
            val inputRef = "session-conflict"
            store.recordSessionHeader(ledgerId, inputRef, "cmb-csv", 2, "2026-09-01T00:00:00Z")

            assertFailsWith<ImportSessionHeaderConflictException> {
                store.recordSessionHeader(ledgerId, inputRef, "cmb-csv", 3, "2026-09-01T00:00:00Z")
            }
            assertFailsWith<ImportSessionHeaderConflictException> {
                store.recordSessionHeader(ledgerId, inputRef, "wechat-xlsx", 2, "2026-09-01T00:00:00Z")
            }
            assertEquals(
                listOf("2|cmb-csv"),
                queryColumn(driver, "SELECT expected_record_count || '|' || format_id FROM import_session WHERE input_ref = '$inputRef'"),
            )
            assertNull(store.readSession(ledgerId, "session-never-written"))
        }
    }

    /** An item batch cannot exist without its header: the foreign key closes that door. */
    @Test
    fun aProgressBatchWithoutAHeaderFailsClosed() {
        withSessionDatabase { database, driver ->
            val store = SqlDelightImportSessionItemStore(database)
            assertFailsWith<Throwable> {
                store.recordSessionItemProgress(ledgerId, "session-no-header", listOf(rejectedWrite(0)))
            }
            assertEquals(listOf("0"), queryColumn(driver, "SELECT COUNT(*) FROM import_session_item"))
        }
    }

    /** One result column as text; a SQL NULL becomes the empty string so rows stay comparable. */
    private fun queryColumn(
        driver: JdbcSqliteDriver,
        sql: String,
    ): List<String> =
        driver
            .executeQuery(
                identifier = null,
                sql = sql,
                mapper = { cursor: SqlCursor ->
                    val rows = mutableListOf<String>()
                    var hasRow = cursor.next().value
                    while (hasRow) {
                        rows += cursor.getString(0) ?: ""
                        hasRow = cursor.next().value
                    }
                    QueryResult.Value(rows)
                },
                parameters = 0,
            ).value
}
