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
import com.unifiedledger.application.ImportIntakeCommitPort
import com.unifiedledger.application.ImportIntakeIds
import com.unifiedledger.application.ImportIntakeRecordDisposition
import com.unifiedledger.application.ImportIntakeResult
import com.unifiedledger.application.ImportIntakeSessionIdentity
import com.unifiedledger.application.ImportIntakeSnapshot
import com.unifiedledger.application.ImportPlatformKind
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportReturnedId
import com.unifiedledger.application.ImportReturnedIdKind
import com.unifiedledger.application.ImportSessionItemDisposition
import com.unifiedledger.application.ImportSessionItemPort
import com.unifiedledger.application.ImportSessionItemWrite
import com.unifiedledger.application.SPINE_NO_CHANGE_REASON_CODE
import com.unifiedledger.application.UuidV7Generator
import com.unifiedledger.application.UuidV7ImportIntakeIdSource
import com.unifiedledger.application.import.JvmImportFileIntake
import com.unifiedledger.application.import.wechat.WechatSourceTokens
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.LedgerId
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * D-372 batch 2b orchestrator wiring: the WeChat row review marker reaches
 * `import_session_item.diagnostic_code` while the row itself keeps `VALID_COMPLETE`, so the
 * candidate still lands `pending_confirmation` and stays confirmable.
 *
 * The workbook is hand-crafted OOXML (zip + inline-string sheet XML) so this module stays
 * POI-free. One row is an original 商户消费 expense whose status reports a later refund.
 */
class D372ImportSessionItemReviewFlagTest {
    private val ledgerId = LedgerId("ledger-import-2b")
    private val randomCounter = AtomicInteger(0)

    private fun generator(): UuidV7Generator =
        UuidV7Generator(
            randomBytes = { count -> ByteArray(count) { randomCounter.getAndIncrement().toByte() } },
            timestampMillis = { 1_780_000_000_000L },
        )

    private sealed interface CellXml

    private data class XmlText(
        val value: String,
    ) : CellXml

    private data class XmlNumber(
        val raw: String,
    ) : CellXml

    private fun escapeXml(text: String): String =
        text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

    private fun serialText(
        date: LocalDate,
        hour: Int,
        minute: Int,
    ): String {
        val days = ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), date).toDouble()
        return (days + (hour * 3600 + minute * 60) / 86400.0).toString()
    }

    private fun rowXml(
        rowIndex: Int,
        cells: List<Pair<Int, CellXml>>,
    ): String =
        "<row r=\"${rowIndex + 1}\">" +
            cells.joinToString("") { (column, cell) ->
                val ref = "${('A'.code + column).toChar()}${rowIndex + 1}"
                when (cell) {
                    is XmlText -> "<c r=\"$ref\" t=\"inlineStr\"><is><t>${escapeXml(cell.value)}</t></is></c>"
                    is XmlNumber -> "<c r=\"$ref\"><v>${cell.raw}</v></c>"
                }
            } + "</row>"

    private fun dataRow(
        date: LocalDate,
        hour: Int,
        minute: Int,
        type: String,
        direction: String,
        amount: String,
        status: String,
    ): List<Pair<Int, CellXml>> =
        listOf(
            0 to XmlNumber(serialText(date, hour, minute)),
            1 to XmlText(type),
            2 to XmlText("SYN-SECRET-COUNTERPARTY"),
            3 to XmlText("SYN-SECRET-PRODUCT"),
            4 to XmlText(direction),
            5 to XmlNumber(amount),
            6 to XmlText("SYN-SECRET-METHOD"),
            7 to XmlText(status),
            8 to XmlText("SYN-SECRET-TXNO"),
            9 to XmlText("SYN-SECRET-MERCHNO"),
            10 to XmlText("SYN-SECRET-NOTE"),
        )

    private fun workbook(rows: List<List<Pair<Int, CellXml>>>): ByteArray {
        val sheetRows = mutableListOf<String>()
        for (r in 0..16) {
            sheetRows += rowXml(r, listOf(0 to XmlText("SYN-META-PII-EXPORT-$r"), 1 to XmlText("SYN-META-PII-NICK-$r")))
        }
        sheetRows += rowXml(17, WechatSourceTokens.HEADER_TOKENS.mapIndexed { index, token -> index to XmlText(token) })
        rows.forEachIndexed { index, cells -> sheetRows += rowXml(18 + index, cells) }
        val sheetXml =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
                "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
                "<sheetData>" + sheetRows.joinToString("") + "</sheetData></worksheet>"
        val entries =
            listOf(
                "[Content_Types].xml" to
                    "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                    "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                    "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                    "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" +
                    "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" +
                    "</Types>",
                "_rels/.rels" to
                    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>" +
                    "</Relationships>",
                "xl/workbook.xml" to
                    "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" " +
                    "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">" +
                    "<sheets><sheet name=\"Sheet1\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
                "xl/_rels/workbook.xml.rels" to
                    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>" +
                    "</Relationships>",
                "xl/worksheets/sheet1.xml" to sheetXml,
            )
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            entries.forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private fun refundMarkedExpenseWorkbook(): ByteArray =
        workbook(
            listOf(
                dataRow(LocalDate.of(2026, 8, 21), 9, 0, "商户消费", "支出", "40.00", "已退款(40.00)"),
            ),
        )

    @Test
    fun reviewFlagLandsOnTheSessionItemWhileTheRowStaysPendingConfirmation() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val session = ImportIntakeSessionIdentity.forFilePick(generator())
            val intake =
                JvmImportFileIntake(
                    ledgerId = ledgerId,
                    executeIntake =
                        ExecuteImportIntake(
                            commitPort = SqlDelightImportSpineStore(database, driver),
                            idSource = UuidV7ImportIntakeIdSource(generator()),
                            fingerprint = ImportContentFingerprint(),
                        ),
                    candidateGeneratedAt = { "2026-09-01T00:00:00Z" },
                    sessionItems = SqlDelightImportSessionItemStore(database),
                )

            val outcome =
                intake.intake(
                    ImportFileIntakeInput(
                        format = ImportFormatCapabilities.WECHAT_XLSX.identifier,
                        platform = ImportPlatformKind.DESKTOP,
                        session = session,
                        bytes = refundMarkedExpenseWorkbook(),
                    ),
                )

            val accepted = assertIs<ImportFileIntakeOutcome.Accepted>(outcome)
            assertEquals(1, accepted.records.size)
            assertEquals(ImportIntakeRecordDisposition.INTAKE_ACCEPTED, accepted.records.single().disposition)

            // The parser flag is carried on the session item's diagnostic_code slot only.
            assertEquals(
                listOf("wechat-xlsx", "live_intake", "1"),
                queryRow(
                    driver,
                    "SELECT format_id, session_origin, expected_record_count FROM import_session " +
                        "WHERE ledger_id = '${ledgerId.value}'",
                    columns = 3,
                ).single(),
            )

            assertEquals(
                listOf("0", "intaken", "review:refund-marker", "", "", "", "1"),
                queryRow(
                    driver,
                    "SELECT record_ordinal, intake_disposition, diagnostic_code, diagnostic_severity, " +
                        "diagnostic_scope, diagnostic_field_role, selected FROM import_session_item " +
                        "WHERE ledger_id = '${ledgerId.value}'",
                    columns = 7,
                ).single(),
            )

            // The row itself stays complete: its candidate status is pending_confirmation.
            assertEquals(
                listOf("pending_confirmation"),
                queryColumn(
                    driver,
                    "SELECT status FROM import_candidate_status_history WHERE ledger_id = '${ledgerId.value}'",
                ),
            )
            assertEquals(
                listOf("valid_complete"),
                queryColumn(
                    driver,
                    "SELECT completeness FROM import_source_record WHERE ledger_id = '${ledgerId.value}'",
                ),
            )
            assertNull(accepted.records.single().diagnosticCode)
        } finally {
            driver.close()
        }
    }

    /**
     * The writer is not optional decoration: a failed marker write surfaces as the same typed
     * storage failure the per-record dispatch uses, so the caller never sees a successful import
     * whose row lost its review flag.
     */
    @Test
    fun sessionItemWriterFailureSurfacesAsTheTypedStorageFailure() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val failingWriter =
                object : ImportSessionItemPort {
                    // D-372 batch 5: the header lands (that is what makes the pick recoverable) and
                    // the item write is the one that fails.
                    override fun recordSessionHeader(
                        ledgerId: LedgerId,
                        inputRef: String,
                        formatId: String,
                        expectedRecordCount: Int,
                        createdAt: String,
                    ) = Unit

                    override fun recordSessionItems(
                        ledgerId: LedgerId,
                        inputRef: String,
                        formatId: String,
                        expectedRecordCount: Int,
                        createdAt: String,
                        items: List<ImportSessionItemWrite>,
                    ): Unit = throw IllegalStateException("database or disk is full (code 13 SQLITE_FULL)")

                    override fun recordSessionItemProgress(
                        ledgerId: LedgerId,
                        inputRef: String,
                        items: List<ImportSessionItemWrite>,
                    ): Unit = throw IllegalStateException("database or disk is full (code 13 SQLITE_FULL)")

                    override fun ownerRequestId(
                        ledgerId: LedgerId,
                        sourceId: String,
                    ): String? = null
                }
            val intake =
                JvmImportFileIntake(
                    ledgerId = ledgerId,
                    executeIntake =
                        ExecuteImportIntake(
                            commitPort = SqlDelightImportSpineStore(database, driver),
                            idSource = UuidV7ImportIntakeIdSource(generator()),
                            fingerprint = ImportContentFingerprint(),
                        ),
                    candidateGeneratedAt = { "2026-09-01T00:00:00Z" },
                    sessionItems = failingWriter,
                )

            val outcome =
                intake.intake(
                    ImportFileIntakeInput(
                        format = ImportFormatCapabilities.WECHAT_XLSX.identifier,
                        platform = ImportPlatformKind.DESKTOP,
                        session = ImportIntakeSessionIdentity.forFilePick(generator()),
                        bytes = refundMarkedExpenseWorkbook(),
                    ),
                )

            val rejected = assertIs<ImportFileIntakeOutcome.Rejected>(outcome)
            assertEquals(ImportIntakeBatchFailure.StorageUnavailable, rejected.failure)
            assertEquals("StorageUnavailable", rejected.failure.toString())
        } finally {
            driver.close()
        }
    }

    /**
     * SPEC-03/QUALITY-01: the first dispatch commits the spine rows while its session-item write
     * fails; the retry returns NoChange for every accepted row and must still complete the
     * session record from the original receipt (session-stable requestId), with one header
     * carrying the physical row count and exactly one spine effect per row.
     */
    @Test
    fun aRetryAfterASessionItemFailureCompletesEveryRowFromTheNoChangeReceipt() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val session = ImportIntakeSessionIdentity.forFilePick(generator())
            val writer = FlakySessionItemWriter(SqlDelightImportSessionItemStore(database))
            val intake =
                JvmImportFileIntake(
                    ledgerId = ledgerId,
                    executeIntake =
                        ExecuteImportIntake(
                            commitPort = SqlDelightImportSpineStore(database, driver),
                            idSource = UuidV7ImportIntakeIdSource(generator()),
                            fingerprint = ImportContentFingerprint(),
                        ),
                    candidateGeneratedAt = { "2026-09-01T00:00:00Z" },
                    sessionItems = writer,
                )
            val bytes =
                workbook(
                    listOf(
                        dataRow(LocalDate.of(2026, 8, 21), 9, 0, "商户消费", "支出", "40.00", "已退款(40.00)"),
                        dataRow(LocalDate.of(2026, 8, 21), 10, 0, "SYN-UNKNOWN-TYPE", "支出", "5.00", "未证明"),
                        dataRow(LocalDate.of(2026, 8, 21), 11, 0, "商户消费", "支出", "6.00", "支付成功"),
                    ),
                )
            val input =
                ImportFileIntakeInput(
                    format = ImportFormatCapabilities.WECHAT_XLSX.identifier,
                    platform = ImportPlatformKind.DESKTOP,
                    session = session,
                    bytes = bytes,
                )

            val first = assertIs<ImportFileIntakeOutcome.Rejected>(intake.intake(input))
            assertEquals(ImportIntakeBatchFailure.StorageUnavailable, first.failure)
            assertEquals(0, writer.remainingFailures)
            assertEquals(listOf("0"), queryColumn(driver, "SELECT COUNT(*) FROM import_session_item WHERE ledger_id = '${ledgerId.value}'"))

            val retry = assertIs<ImportFileIntakeOutcome.Accepted>(intake.intake(input))
            assertEquals(
                listOf(
                    ImportIntakeRecordDisposition.INTAKE_NO_CHANGE,
                    ImportIntakeRecordDisposition.PARSER_REJECTED,
                    ImportIntakeRecordDisposition.INTAKE_NO_CHANGE,
                ),
                retry.records.map { it.disposition },
            )
            assertEquals(
                listOf("3"),
                queryColumn(driver, "SELECT expected_record_count FROM import_session WHERE ledger_id = '${ledgerId.value}'"),
            )
            val items =
                queryRow(
                    driver,
                    "SELECT record_ordinal, intake_disposition, diagnostic_code, intake_request_id, source_id, selected " +
                        "FROM import_session_item WHERE ledger_id = '${ledgerId.value}' ORDER BY record_ordinal",
                    columns = 6,
                )
            assertEquals(3, items.size)
            assertEquals(listOf("0", "intaken", "review:refund-marker", "1"), items[0].take(3) + items[0][5])
            assertTrue(items[0][3].isNotEmpty())
            assertTrue(items[0][4].isNotEmpty())
            assertEquals(listOf("1", "parser_rejected", "SPINE_WEIXIN_UNKNOWN_TOKEN", "0"), items[1].take(3) + items[1][5])
            assertEquals("", items[1][3])
            assertEquals("", items[1][4])
            assertEquals(listOf("2", "intaken", "", "1"), items[2].take(3) + items[2][5])
            assertTrue(items[2][3].isNotEmpty())
            assertTrue(items[2][4].isNotEmpty())
            // Exactly one spine effect per accepted row: the retry added nothing new.
            assertEquals(listOf("2", "2", "2", "2"), sessionSpineCounts(driver))

            // A third dispatch replays every accepted row as NoChange and keeps the first rows.
            assertIs<ImportFileIntakeOutcome.Accepted>(intake.intake(input))
            assertEquals(
                items,
                queryRow(
                    driver,
                    "SELECT record_ordinal, intake_disposition, diagnostic_code, intake_request_id, source_id, selected " +
                        "FROM import_session_item WHERE ledger_id = '${ledgerId.value}' ORDER BY record_ordinal",
                    columns = 6,
                ),
            )
            assertEquals(listOf("2", "2", "2", "2"), sessionSpineCounts(driver))
        } finally {
            driver.close()
        }
    }

    /**
     * SPEC-01/QUALITY-02: all three registered red-packet expense spellings with a refund marker
     * become pending-confirmation originals; D-376 batch 1 additionally admits the markerless
     * settled red-packet expense with a `red-packet` review marker while a refund-marked
     * red-packet income stays on the refund-family rejection.
     */
    @Test
    fun refundMarkedRedPacketExpenseRowsBecomePendingConfirmationOriginals() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val intake =
                JvmImportFileIntake(
                    ledgerId = ledgerId,
                    executeIntake =
                        ExecuteImportIntake(
                            commitPort = SqlDelightImportSpineStore(database, driver),
                            idSource = UuidV7ImportIntakeIdSource(generator()),
                            fingerprint = ImportContentFingerprint(),
                        ),
                    candidateGeneratedAt = { "2026-09-01T00:00:00Z" },
                    sessionItems = SqlDelightImportSessionItemStore(database),
                )
            val bytes =
                workbook(
                    listOf(
                        dataRow(LocalDate.of(2026, 8, 25), 9, 0, "微信红包（单发）", "支出", "21.00", "已退款(21.00)"),
                        dataRow(LocalDate.of(2026, 8, 25), 10, 0, "微信红包（群红包）", "支出", "31.00", "已退款(31.00)"),
                        dataRow(LocalDate.of(2026, 8, 25), 11, 0, "微信红包", "支出", "11.00", "已退款(11.00)"),
                        dataRow(LocalDate.of(2026, 8, 25), 12, 0, "微信红包", "收入", "12.00", "已退款(12.00)"),
                        dataRow(LocalDate.of(2026, 8, 25), 13, 0, "微信红包（单发）", "支出", "22.00", "支付成功"),
                    ),
                )

            val accepted =
                assertIs<ImportFileIntakeOutcome.Accepted>(
                    intake.intake(
                        ImportFileIntakeInput(
                            format = ImportFormatCapabilities.WECHAT_XLSX.identifier,
                            platform = ImportPlatformKind.DESKTOP,
                            session = ImportIntakeSessionIdentity.forFilePick(generator()),
                            bytes = bytes,
                        ),
                    ),
                )
            assertEquals(
                listOf(
                    ImportIntakeRecordDisposition.INTAKE_ACCEPTED,
                    ImportIntakeRecordDisposition.INTAKE_ACCEPTED,
                    ImportIntakeRecordDisposition.INTAKE_ACCEPTED,
                    ImportIntakeRecordDisposition.PARSER_REJECTED,
                    // D-376 batch 1: a normally settled red-packet row is no longer rejected; it
                    // lands as an ordinary candidate with the red-packet review marker.
                    ImportIntakeRecordDisposition.INTAKE_ACCEPTED,
                ),
                accepted.records.map { it.disposition },
            )
            assertEquals(
                listOf("5"),
                queryColumn(driver, "SELECT expected_record_count FROM import_session WHERE ledger_id = '${ledgerId.value}'"),
            )
            val items =
                queryRow(
                    driver,
                    "SELECT record_ordinal, intake_disposition, diagnostic_code, selected " +
                        "FROM import_session_item WHERE ledger_id = '${ledgerId.value}' ORDER BY record_ordinal",
                    columns = 4,
                )
            assertEquals(
                listOf(
                    listOf("0", "intaken", "review:refund-marker", "1"),
                    listOf("1", "intaken", "review:refund-marker", "1"),
                    listOf("2", "intaken", "review:refund-marker", "1"),
                    listOf("3", "parser_rejected", "SPINE_WEIXIN_REFUND_UNSUPPORTED", "0"),
                    listOf("4", "intaken", "review:red-packet", "1"),
                ),
                items,
            )
            assertEquals(
                List(4) { "pending_confirmation" },
                queryColumn(driver, "SELECT status FROM import_candidate_status_history WHERE ledger_id = '${ledgerId.value}'"),
            )
            assertEquals(
                List(4) { "valid_complete" },
                queryColumn(driver, "SELECT completeness FROM import_source_record WHERE ledger_id = '${ledgerId.value}'"),
            )
        } finally {
            driver.close()
        }
    }

    /**
     * SPEC-R2-01: the raw-identity replay result carries no receipt, so the session item's
     * request id must come from the source row's own claim instead of an invented ordinal id
     * that has no `import_request` row. The lookup runs against the real DB and the recovered
     * owner satisfies the item's foreign key; a second replay keeps the single row.
     */
    @Test
    fun rawIdentityNoChangeRecoversTheOwnerRequestFromTheSourceRow() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val workbook = refundMarkedExpenseWorkbook()

            // Seed the source through the real spine (owner request + source row exist).
            val seed =
                JvmImportFileIntake(
                    ledgerId = ledgerId,
                    executeIntake =
                        ExecuteImportIntake(
                            commitPort = SqlDelightImportSpineStore(database, driver),
                            idSource = UuidV7ImportIntakeIdSource(generator()),
                            fingerprint = ImportContentFingerprint(),
                        ),
                    candidateGeneratedAt = { "2026-09-01T00:00:00Z" },
                )
            assertIs<ImportFileIntakeOutcome.Accepted>(
                seed.intake(
                    ImportFileIntakeInput(
                        format = ImportFormatCapabilities.WECHAT_XLSX.identifier,
                        platform = ImportPlatformKind.DESKTOP,
                        session = ImportIntakeSessionIdentity.forFilePick(generator()),
                        bytes = workbook,
                    ),
                ),
            )
            val sourceId = queryColumn(driver, "SELECT source_id FROM import_source_record WHERE ledger_id = '${ledgerId.value}'").single()
            val ownerRequestId = queryColumn(driver, "SELECT owner_request_id FROM import_source_record WHERE ledger_id = '${ledgerId.value}'").single()
            assertTrue(sourceId.isNotEmpty())
            assertTrue(ownerRequestId.isNotEmpty())

            // The raw-identity replay: NoChange with a returned SOURCE id and no receipt.
            val replayPort =
                object : ImportIntakeCommitPort {
                    override fun commitIntake(
                        identity: ImportRequestIdentity,
                        snapshot: ImportIntakeSnapshot,
                        allocateIds: (requiredDuplicateIds: Int) -> ImportIntakeIds,
                    ): ImportIntakeResult =
                        ImportIntakeResult.NoChange(
                            returnedIds = listOf(ImportReturnedId(ImportReturnedIdKind.SOURCE, sourceId)),
                            receipt = null,
                            reasonCode = SPINE_NO_CHANGE_REASON_CODE,
                        )
                }
            val replay =
                JvmImportFileIntake(
                    ledgerId = ledgerId,
                    executeIntake =
                        ExecuteImportIntake(
                            commitPort = replayPort,
                            idSource = UuidV7ImportIntakeIdSource(generator()),
                            fingerprint = ImportContentFingerprint(),
                        ),
                    candidateGeneratedAt = { "2026-09-01T00:00:00Z" },
                    sessionItems = SqlDelightImportSessionItemStore(database),
                )
            val replaySession = ImportIntakeSessionIdentity.forFilePick(generator())
            val replayInput =
                ImportFileIntakeInput(
                    format = ImportFormatCapabilities.WECHAT_XLSX.identifier,
                    platform = ImportPlatformKind.DESKTOP,
                    session = replaySession,
                    bytes = workbook,
                )

            val outcome = assertIs<ImportFileIntakeOutcome.NoChangeAll>(replay.intake(replayInput))
            assertEquals(ImportIntakeRecordDisposition.INTAKE_NO_CHANGE, outcome.records.single().disposition)
            assertEquals(
                listOf(ownerRequestId, sourceId, "intaken"),
                queryRow(
                    driver,
                    "SELECT intake_request_id, source_id, intake_disposition FROM import_session_item " +
                        "WHERE ledger_id = '${ledgerId.value}' AND input_ref = '${replaySession.inputRef}'",
                    columns = 3,
                ).single(),
            )

            // Replay again: the first session row is kept and nothing new is written.
            assertIs<ImportFileIntakeOutcome.NoChangeAll>(replay.intake(replayInput))
            assertEquals(
                listOf("1"),
                queryColumn(
                    driver,
                    "SELECT COUNT(*) FROM import_session_item WHERE ledger_id = '${ledgerId.value}' AND input_ref = '${replaySession.inputRef}'",
                ),
            )
        } finally {
            driver.close()
        }
    }

    /** The same raw-identity path with an id that no source row owns fails closed, zero writes. */
    @Test
    fun rawIdentityNoChangeWithAMissingSourceFailsClosedBeforeWriting() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val replayPort =
                object : ImportIntakeCommitPort {
                    override fun commitIntake(
                        identity: ImportRequestIdentity,
                        snapshot: ImportIntakeSnapshot,
                        allocateIds: (requiredDuplicateIds: Int) -> ImportIntakeIds,
                    ): ImportIntakeResult =
                        ImportIntakeResult.NoChange(
                            returnedIds = listOf(ImportReturnedId(ImportReturnedIdKind.SOURCE, "source-does-not-exist")),
                            receipt = null,
                            reasonCode = SPINE_NO_CHANGE_REASON_CODE,
                        )
                }
            val replay =
                JvmImportFileIntake(
                    ledgerId = ledgerId,
                    executeIntake =
                        ExecuteImportIntake(
                            commitPort = replayPort,
                            idSource = UuidV7ImportIntakeIdSource(generator()),
                            fingerprint = ImportContentFingerprint(),
                        ),
                    candidateGeneratedAt = { "2026-09-01T00:00:00Z" },
                    sessionItems = SqlDelightImportSessionItemStore(database),
                )

            val outcome =
                assertIs<ImportFileIntakeOutcome.Rejected>(
                    replay.intake(
                        ImportFileIntakeInput(
                            format = ImportFormatCapabilities.WECHAT_XLSX.identifier,
                            platform = ImportPlatformKind.DESKTOP,
                            session = ImportIntakeSessionIdentity.forFilePick(generator()),
                            bytes = refundMarkedExpenseWorkbook(),
                        ),
                    ),
                )
            assertEquals(ImportIntakeBatchFailure.StorageUnavailable, outcome.failure)
            // D-372 batch 5: the header commits before the first source dispatch, so the failed
            // pick still states its physical-row count. No item row was written, so recovery sees
            // one row it cannot explain instead of an unexplained pick with no header at all.
            assertEquals(listOf("0"), queryColumn(driver, "SELECT COUNT(*) FROM import_session_item"))
            assertEquals(listOf("1"), queryColumn(driver, "SELECT expected_record_count FROM import_session"))
            assertEquals(listOf("0"), queryColumn(driver, "SELECT COUNT(*) FROM import_source_record"))
        } finally {
            driver.close()
        }
    }

    /**
     * SPEC-R2-06: a real WeChat-bytes original transfer whose counterparty returned the money
     * keeps its record, carries the review marker on its session item, and lands
     * pending_confirmation.
     */
    @Test
    fun returnedOriginalTransferLandsPendingConfirmationWithItsReviewMarker() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val intake =
                JvmImportFileIntake(
                    ledgerId = ledgerId,
                    executeIntake =
                        ExecuteImportIntake(
                            commitPort = SqlDelightImportSpineStore(database, driver),
                            idSource = UuidV7ImportIntakeIdSource(generator()),
                            fingerprint = ImportContentFingerprint(),
                        ),
                    candidateGeneratedAt = { "2026-09-01T00:00:00Z" },
                    sessionItems = SqlDelightImportSessionItemStore(database),
                )
            val bytes =
                workbook(
                    listOf(
                        dataRow(LocalDate.of(2026, 8, 26), 9, 0, "转账", "支出", "30.00", "对方已退还"),
                    ),
                )

            val accepted =
                assertIs<ImportFileIntakeOutcome.Accepted>(
                    intake.intake(
                        ImportFileIntakeInput(
                            format = ImportFormatCapabilities.WECHAT_XLSX.identifier,
                            platform = ImportPlatformKind.DESKTOP,
                            session = ImportIntakeSessionIdentity.forFilePick(generator()),
                            bytes = bytes,
                        ),
                    ),
                )
            assertEquals(ImportIntakeRecordDisposition.INTAKE_ACCEPTED, accepted.records.single().disposition)
            assertEquals(
                listOf(listOf("0", "intaken", "review:refund-marker", "1")),
                queryRow(
                    driver,
                    "SELECT record_ordinal, intake_disposition, diagnostic_code, selected FROM import_session_item " +
                        "WHERE ledger_id = '${ledgerId.value}'",
                    columns = 4,
                ),
            )
            assertEquals(
                listOf("pending_confirmation"),
                queryColumn(driver, "SELECT status FROM import_candidate_status_history WHERE ledger_id = '${ledgerId.value}'"),
            )
        } finally {
            driver.close()
        }
    }

    /** SPEC-R2-08: a header count that disagrees with the item count fails closed, zero writes. */
    @Test
    fun theStoreRejectsAnItemCountThatDisagreesWithTheHeader() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val store = SqlDelightImportSessionItemStore(database)

            assertFailsWith<IllegalArgumentException> {
                store.recordSessionItems(
                    ledgerId = ledgerId,
                    inputRef = "session-count-mismatch",
                    formatId = "wechat-xlsx",
                    expectedRecordCount = 2,
                    createdAt = "2026-09-01T00:00:00Z",
                    items = listOf(ImportSessionItemWrite(0, ImportSessionItemDisposition.PARSER_REJECTED, selected = false)),
                )
            }
            assertEquals(listOf("0"), queryColumn(driver, "SELECT COUNT(*) FROM import_session"))
            assertEquals(listOf("0"), queryColumn(driver, "SELECT COUNT(*) FROM import_session_item"))
        } finally {
            driver.close()
        }
    }

    /** SPEC-R2-08: duplicate ordinals in one write are a programming error and write nothing. */
    @Test
    fun theStoreRejectsDuplicateRecordOrdinals() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val store = SqlDelightImportSessionItemStore(database)

            assertFailsWith<IllegalArgumentException> {
                store.recordSessionItems(
                    ledgerId = ledgerId,
                    inputRef = "session-duplicate-ordinal",
                    formatId = "wechat-xlsx",
                    expectedRecordCount = 2,
                    createdAt = "2026-09-01T00:00:00Z",
                    items =
                        listOf(
                            ImportSessionItemWrite(0, ImportSessionItemDisposition.PARSER_REJECTED, selected = false),
                            ImportSessionItemWrite(0, ImportSessionItemDisposition.PARSER_REJECTED, selected = false),
                        ),
                )
            }
            assertEquals(listOf("0"), queryColumn(driver, "SELECT COUNT(*) FROM import_session"))
            assertEquals(listOf("0"), queryColumn(driver, "SELECT COUNT(*) FROM import_session_item"))
        } finally {
            driver.close()
        }
    }

    /** SPEC-R2-12: a bare review marker (no `review:` prefix) is rejected before any write. */
    @Test
    fun theStoreRejectsAReviewMarkerWithoutThePrefix() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            LedgerDatabase.Schema.create(driver)
            val database = LedgerDatabase(driver)
            val store = SqlDelightImportSessionItemStore(database)

            assertFailsWith<IllegalArgumentException> {
                store.recordSessionItems(
                    ledgerId = ledgerId,
                    inputRef = "session-bare-marker",
                    formatId = "wechat-xlsx",
                    expectedRecordCount = 1,
                    createdAt = "2026-09-01T00:00:00Z",
                    items =
                        listOf(
                            ImportSessionItemWrite(
                                recordOrdinal = 0,
                                disposition = ImportSessionItemDisposition.PARSER_REJECTED,
                                selected = false,
                                reviewMarker = "refund-marker",
                            ),
                        ),
                )
            }
            assertEquals(listOf("0"), queryColumn(driver, "SELECT COUNT(*) FROM import_session"))
            assertEquals(listOf("0"), queryColumn(driver, "SELECT COUNT(*) FROM import_session_item"))
        } finally {
            driver.close()
        }
    }

    /** request, source, evidence and candidate rows of the spine for one ledger. */
    private fun sessionSpineCounts(driver: JdbcSqliteDriver): List<String> =
        listOf(
            "import_request",
            "import_source_record",
            "import_evidence",
            "import_candidate",
        ).map { table ->
            queryColumn(driver, "SELECT COUNT(*) FROM $table WHERE ledger_id = '${ledgerId.value}'").single()
        }

    /**
     * D-372 batch 5: fails the item-progress write (the header still lands, which is what makes
     * the retry a NoChange replay of an already committed pick) until [remainingFailures] runs out.
     */
    private class FlakySessionItemWriter(
        private val delegate: ImportSessionItemPort,
        var remainingFailures: Int = 1,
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
        ) {
            if (remainingFailures > 0) {
                remainingFailures--
                throw IllegalStateException("database or disk is full (code 13 SQLITE_FULL)")
            }
            delegate.recordSessionItems(ledgerId, inputRef, formatId, expectedRecordCount, createdAt, items)
        }

        override fun recordSessionItemProgress(
            ledgerId: LedgerId,
            inputRef: String,
            items: List<ImportSessionItemWrite>,
        ) {
            if (remainingFailures > 0) {
                remainingFailures--
                throw IllegalStateException("database or disk is full (code 13 SQLITE_FULL)")
            }
            delegate.recordSessionItemProgress(ledgerId, inputRef, items)
        }

        override fun ownerRequestId(
            ledgerId: LedgerId,
            sourceId: String,
        ): String? = delegate.ownerRequestId(ledgerId, sourceId)
    }

    /** One result column as text; a SQL NULL becomes the empty string so the row is comparable. */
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

    /** Every row of a fixed-width result as its column texts. */
    private fun queryRow(
        driver: JdbcSqliteDriver,
        sql: String,
        columns: Int,
    ): List<List<String>> =
        driver
            .executeQuery(
                identifier = null,
                sql = sql,
                mapper = { cursor: SqlCursor ->
                    val rows = mutableListOf<List<String>>()
                    var hasRow = cursor.next().value
                    while (hasRow) {
                        rows += (0 until columns).map { cursor.getString(it) ?: "" }
                        hasRow = cursor.next().value
                    }
                    QueryResult.Value(rows)
                },
                parameters = 0,
            ).value
}
