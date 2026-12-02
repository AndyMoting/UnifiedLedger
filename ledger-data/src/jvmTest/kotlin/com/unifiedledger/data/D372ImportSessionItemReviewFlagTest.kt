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
import com.unifiedledger.application.ImportSessionItemPort
import com.unifiedledger.application.ImportSessionItemWrite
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
import kotlin.test.assertIs
import kotlin.test.assertNull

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

    private fun refundMarkedExpenseWorkbook(): ByteArray {
        val dataRow =
            listOf<Pair<Int, CellXml>>(
                0 to XmlNumber(serialText(LocalDate.of(2026, 8, 21), 9, 0)),
                1 to XmlText("商户消费"),
                2 to XmlText("SYN-SECRET-COUNTERPARTY"),
                3 to XmlText("SYN-SECRET-PRODUCT"),
                4 to XmlText("支出"),
                5 to XmlNumber("40.00"),
                6 to XmlText("SYN-SECRET-METHOD"),
                7 to XmlText("已退款(40.00)"),
                8 to XmlText("SYN-SECRET-TXNO"),
                9 to XmlText("SYN-SECRET-MERCHNO"),
                10 to XmlText("SYN-SECRET-NOTE"),
            )
        val sheetRows = mutableListOf<String>()
        for (r in 0..16) {
            sheetRows += rowXml(r, listOf(0 to XmlText("SYN-META-PII-EXPORT-$r"), 1 to XmlText("SYN-META-PII-NICK-$r")))
        }
        sheetRows += rowXml(17, WechatSourceTokens.HEADER_TOKENS.mapIndexed { index, token -> index to XmlText(token) })
        sheetRows += rowXml(18, dataRow)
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
                listOf("0", "intaken", "refund-marker", "", "", "", "1"),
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
                    override fun recordSessionItems(
                        ledgerId: LedgerId,
                        inputRef: String,
                        formatId: String,
                        expectedRecordCount: Int,
                        createdAt: String,
                        items: List<ImportSessionItemWrite>,
                    ): Unit = throw IllegalStateException("database or disk is full (code 13 SQLITE_FULL)")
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
