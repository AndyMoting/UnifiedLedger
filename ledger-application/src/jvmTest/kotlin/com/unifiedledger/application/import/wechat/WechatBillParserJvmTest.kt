package com.unifiedledger.application.import.wechat

import com.unifiedledger.application.IMPORT_FUNDING_RULE_LEGACY_SETTLED
import com.unifiedledger.application.IMPORT_FUNDING_RULE_WECHAT_SETTLED_MISSING_LEG_ORDINARY
import com.unifiedledger.application.IMPORT_REFUND_SETTLED_STATUS_TOKEN
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportReadableFields
import com.unifiedledger.application.ImportRecordKind
import com.unifiedledger.application.ImportSourceFacts
import org.apache.poi.xssf.usermodel.XSSFSheet
import org.apache.poi.xssf.usermodel.XSSFWorkbook
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * P4-03 parser oracle (frozen spec section 1.3, P-01..P-21 and T-16..T-20).
 *
 * All workbooks are synthetic and provider-neutral, generated in-test with POI. Amount
 * cells whose frozen raw text needs trailing zeros ("128.50", "0.0", "0.00") use
 * numeric marker values that are rewritten in the sheet XML after generation, so the
 * parser always sees the exact frozen cell text.
 */
class WechatBillParserJvmTest {
    private val inputRef = "batch-p403-a"

    private sealed interface CellSpec

    private data class TextSpec(
        val value: String,
    ) : CellSpec

    private data class NumSpec(
        val value: Double,
    ) : CellSpec

    private fun num(value: Double) = NumSpec(value)

    private fun text(value: String) = TextSpec(value)

    private fun serialOf(
        date: LocalDate,
        hour: Int,
        minute: Int,
    ): Double {
        val days = ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), date).toDouble()
        return days + (hour * 3600 + minute * 60) / 86400.0
    }

    private inner class WorkbookBuilder {
        private val workbook = XSSFWorkbook()
        val sheet: XSSFSheet = workbook.createSheet()

        fun metadataRows() {
            for (r in 0..16) {
                val row = sheet.createRow(r)
                row.createCell(0).setCellValue("SYN-META-PII-EXPORT-$r")
                row.createCell(1).setCellValue("SYN-META-PII-NICK-$r")
            }
        }

        fun header() {
            val row = sheet.createRow(WechatSourceTokens.HEADER_ROW_INDEX)
            WechatSourceTokens.HEADER_TOKENS.forEachIndexed { index, token ->
                row.createCell(index).setCellValue(token)
            }
        }

        fun headerVariant(cells: List<Pair<Int, String>>) {
            val row = sheet.createRow(WechatSourceTokens.HEADER_ROW_INDEX)
            cells.forEach { (index, value) -> row.createCell(index).setCellValue(value) }
        }

        fun dataRow(
            rowIndex: Int,
            cells: List<Pair<Int, CellSpec>>,
        ) {
            val row = sheet.createRow(rowIndex)
            cells.forEach { (index, spec) ->
                val cell = row.createCell(index)
                when (spec) {
                    is TextSpec -> cell.setCellValue(spec.value)
                    is NumSpec -> cell.setCellValue(spec.value)
                }
            }
        }

        fun bytes(replacements: Map<String, String> = emptyMap()): ByteArray {
            val raw = ByteArrayOutputStream()
            workbook.write(raw)
            workbook.close()
            if (replacements.isEmpty()) return raw.toByteArray()
            return rewriteSheetXml(raw.toByteArray(), replacements)
        }
    }

    private fun rewriteSheetXml(
        bytes: ByteArray,
        replacements: Map<String, String>,
    ): ByteArray =
        rewriteZip(bytes) { entryName, content ->
            if (entryName == "xl/worksheets/sheet1.xml") {
                var text = content.toString(Charsets.UTF_8)
                replacements.forEach { (old, new) -> text = text.replace(old, new) }
                text.toByteArray(Charsets.UTF_8)
            } else {
                content
            }
        }

    private fun rewriteZip(
        bytes: ByteArray,
        transform: (String, ByteArray) -> ByteArray,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val transformed = transform(entry.name, zis.readBytes())
                    zos.putNextEntry(ZipEntry(entry.name))
                    zos.write(transformed)
                    zos.closeEntry()
                    zis.closeEntry()
                }
            }
        }
        return out.toByteArray()
    }

    private fun addZipEntry(
        bytes: ByteArray,
        entryName: String,
        content: ByteArray,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    zos.putNextEntry(ZipEntry(entry.name))
                    zos.write(zis.readBytes())
                    zos.closeEntry()
                    zis.closeEntry()
                }
            }
            zos.putNextEntry(ZipEntry(entryName))
            zos.write(content)
            zos.closeEntry()
        }
        return out.toByteArray()
    }

    private fun rowCells(
        time: CellSpec,
        type: String,
        direction: String,
        amount: CellSpec,
        status: String,
        counterparty: String = "SYN-SECRET-COUNTERPARTY",
        product: String = "SYN-SECRET-PRODUCT",
        method: String = "SYN-SECRET-METHOD",
        txNo: String? = "SYN-SECRET-TXNO",
        merchNo: String? = "SYN-SECRET-MERCHNO",
        note: String? = "SYN-SECRET-NOTE",
    ): List<Pair<Int, CellSpec>> =
        listOfNotNull(
            0 to time,
            1 to TextSpec(type),
            2 to TextSpec(counterparty),
            3 to TextSpec(product),
            4 to TextSpec(direction),
            5 to amount,
            6 to TextSpec(method),
            7 to TextSpec(status),
            txNo?.let { 8 to TextSpec(it) },
            merchNo?.let { 9 to TextSpec(it) },
            note?.let { 10 to TextSpec(it) },
        )

    private fun workbookA(): ByteArray {
        val builder = WorkbookBuilder()
        builder.metadataRows()
        builder.header()
        // W1: accepted expense, raw "128.50", tx order id empty, valid time.
        builder.dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 1), 12, 30)), "商户消费", "支出", num(111.11), "支付成功", txNo = null))
        // W2: accepted expense, raw "12.5".
        builder.dataRow(19, rowCells(num(serialOf(LocalDate.of(2026, 8, 5), 9, 0)), "扫二维码付款", "支出", num(12.5), "支付成功"))
        // W3: accepted income, raw "88", merchant order id empty.
        builder.dataRow(20, rowCells(num(serialOf(LocalDate.of(2026, 8, 6), 18, 45)), "二维码收款", "收入", num(100.3), "已存入零钱", merchNo = null))
        // W4: accepted income, raw "3.00".
        builder.dataRow(21, rowCells(num(serialOf(LocalDate.of(2026, 8, 8), 10, 0)), "赞赏码", "收入", num(222.22), "已到账"))
        // W5: accepted expense, raw "45.6", both order id columns empty.
        builder.dataRow(22, rowCells(num(serialOf(LocalDate.of(2026, 8, 9), 21, 15)), "其他", "支出", num(45.6), "支付成功", txNo = null, merchNo = null))
        // W6: neutral direction "/", raw "0.00".
        builder.dataRow(23, rowCells(num(serialOf(LocalDate.of(2026, 8, 10), 8, 0)), "商户消费", "/", num(333.33), "支付成功"))
        // W7: out-of-scope type 零钱提现.
        builder.dataRow(24, rowCells(num(serialOf(LocalDate.of(2026, 8, 10), 9, 30)), "零钱提现", "支出", num(444.44), "提现已到账"))
        // W8: refund type variant 商户消费-退款 + refund status 已退款¥128.50.
        builder.dataRow(25, rowCells(num(serialOf(LocalDate.of(2026, 8, 11), 11, 0)), "商户消费-退款", "收入", num(555.55), "已退款¥128.50"))
        // W9: accepted type but refund status 已退款(10.00).
        builder.dataRow(26, rowCells(num(serialOf(LocalDate.of(2026, 8, 11), 12, 0)), "商户消费", "支出", num(666.66), "已退款(10.00)"))
        // W10: unknown direction token 出账, raw "20.00".
        builder.dataRow(27, rowCells(num(serialOf(LocalDate.of(2026, 8, 11), 13, 0)), "商户消费", "出账", num(777.77), "支付成功"))
        // W11: amount cell is text.
        builder.dataRow(28, rowCells(num(serialOf(LocalDate.of(2026, 8, 12), 7, 30)), "商户消费", "支出", text("abc"), "支付成功"))
        // W12: unknown type token.
        builder.dataRow(29, rowCells(num(serialOf(LocalDate.of(2026, 8, 12), 8, 45)), "神秘交易类型", "支出", num(9.9), "支付成功"))
        // W13: time cell is text.
        builder.dataRow(30, rowCells(text("不是时间"), "商户消费", "支出", num(888.88), "支付成功"))
        // W14: unmapped status token 交易关闭, raw "7.00".
        builder.dataRow(31, rowCells(num(serialOf(LocalDate.of(2026, 8, 12), 9, 0)), "商户消费", "支出", num(999.99), "交易关闭"))
        return builder.bytes(
            mapOf(
                "111.11" to "128.50",
                "222.22" to "3.00",
                "333.33" to "0.00",
                "444.44" to "100.00",
                "555.55" to "128.50",
                "666.66" to "10.00",
                "777.77" to "20.00",
                "888.88" to "10.00",
                "999.99" to "7.00",
                "100.3" to "88",
            ),
        )
    }

    private fun accepted(
        rows: List<WechatRowResult>,
        ordinal: Int,
    ): WechatRowResult.Accepted {
        val row = rows.first { it.recordOrdinal == ordinal }
        return assertIs<WechatRowResult.Accepted>(row)
    }

    private fun rejected(
        rows: List<WechatRowResult>,
        ordinal: Int,
    ): WechatRowResult.Rejected {
        val row = rows.first { it.recordOrdinal == ordinal }
        return assertIs<WechatRowResult.Rejected>(row)
    }

    private fun assertDiagnostic(
        diagnostic: WechatDiagnostic,
        code: String,
        severity: String,
        scope: String,
        ordinal: Int? = null,
        fieldRole: String? = null,
        expectedInputRef: String = inputRef,
    ) {
        assertEquals(code, diagnostic.code)
        assertEquals(severity, diagnostic.severity)
        assertEquals(scope, diagnostic.scope)
        assertEquals(expectedInputRef, diagnostic.inputRef)
        assertEquals(ordinal, diagnostic.recordOrdinal)
        assertEquals(fieldRole, diagnostic.fieldRole)
    }

    @Test
    fun acceptedOrdinaryRowsW1ToW5MatchFrozenFacts() {
        val result = WechatBillParser.parse(inputRef, workbookA())
        assertEquals(WechatBatchOutcome.PARTIAL, result.outcome)

        val w1 = accepted(result.rows, 0)
        assertEquals(ImportSourceFacts(12850, "CNY", 2, "2026-08-01T12:30:00+08:00", "out", "settled", ImportFundingState.SETTLED, IMPORT_FUNDING_RULE_LEGACY_SETTLED, 1), w1.facts)
        assertEquals(ImportCompleteness.VALID_COMPLETE, w1.completeness)
        assertEquals(emptyList(), w1.diagnostics)

        val w2 = accepted(result.rows, 1)
        assertEquals(ImportSourceFacts(125, "CNY", 1, "2026-08-05T09:00:00+08:00", "out", "settled", ImportFundingState.SETTLED, IMPORT_FUNDING_RULE_LEGACY_SETTLED, 1), w2.facts)
        assertEquals(ImportCompleteness.VALID_COMPLETE, w2.completeness)

        val w3 = accepted(result.rows, 2)
        assertEquals(ImportSourceFacts(88, "CNY", 0, "2026-08-06T18:45:00+08:00", "in", "settled", ImportFundingState.SETTLED, IMPORT_FUNDING_RULE_LEGACY_SETTLED, 1), w3.facts)
        assertEquals(ImportCompleteness.VALID_COMPLETE, w3.completeness)

        val w4 = accepted(result.rows, 3)
        assertEquals(ImportSourceFacts(300, "CNY", 2, "2026-08-08T10:00:00+08:00", "in", "settled", ImportFundingState.SETTLED, IMPORT_FUNDING_RULE_LEGACY_SETTLED, 1), w4.facts)
        assertEquals(ImportCompleteness.VALID_COMPLETE, w4.completeness)

        val w5 = accepted(result.rows, 4)
        assertEquals(ImportSourceFacts(456, "CNY", 1, "2026-08-09T21:15:00+08:00", "out", "settled", ImportFundingState.SETTLED, IMPORT_FUNDING_RULE_LEGACY_SETTLED, 1), w5.facts)
        assertEquals(ImportCompleteness.VALID_COMPLETE, w5.completeness)
    }

    @Test
    fun zeroAmountNeedsNoEntryAndUnknownDirectionRemainsIncomplete() {
        val result = WechatBillParser.parse(inputRef, workbookA())

        val w6 = accepted(result.rows, 5)
        assertEquals(ImportSourceFacts(0, "CNY", 2, "2026-08-10T08:00:00+08:00", "/", "no_funds", ImportFundingState.NO_FUNDS, WechatSourceTokens.FUNDING_RULE_ZERO_AMOUNT, 1), w6.facts)
        assertEquals(ImportCompleteness.VALID_COMPLETE, w6.completeness)
        assertTrue(w6.diagnostics.isEmpty())

        val w10 = accepted(result.rows, 9)
        assertEquals(ImportSourceFacts(2000, "CNY", 2, "2026-08-11T13:00:00+08:00", "出账", "settled", ImportFundingState.SETTLED, IMPORT_FUNDING_RULE_LEGACY_SETTLED, 1), w10.facts)
        assertEquals(ImportCompleteness.VALID_INCOMPLETE, w10.completeness)
        assertEquals(1, w10.diagnostics.size)
        assertDiagnostic(w10.diagnostics[0], "REQUIRED_FACT_UNRESOLVED", "incomplete", "field", 9, "direction")
    }

    @Test
    fun unmappedStatusTokenRowIsValidIncompleteWithUnresolvedStatus() {
        val result = WechatBillParser.parse(inputRef, workbookA())

        val w14 = accepted(result.rows, 13)
        assertEquals(ImportSourceFacts(700, "CNY", 2, "2026-08-12T09:00:00+08:00", "out", "交易关闭", ImportFundingState.UNRESOLVED, WechatSourceTokens.FUNDING_RULE_UNRESOLVED_STATUS, 1), w14.facts)
        assertEquals(ImportCompleteness.VALID_INCOMPLETE, w14.completeness)
        assertEquals(1, w14.diagnostics.size)
        assertDiagnostic(w14.diagnostics[0], "REQUIRED_FACT_UNRESOLVED", "incomplete", "field", 13, "status")
    }

    @Test
    fun closedRowWithoutAPaymentMethodIsSkippedButAPaymentMethodKeepsItUnresolved() {
        val time = num(serialOf(LocalDate.of(2026, 8, 23), 12, 0))
        val result =
            WechatBillParser.parse(
                inputRef,
                WorkbookBuilder()
                    .apply {
                        metadataRows()
                        header()
                        dataRow(18, rowCells(time, "商户消费", "支出", num(2.0), "交易关闭", method = ""))
                        dataRow(19, rowCells(time, "商户消费", "支出", num(2.0), "交易关闭"))
                        dataRow(20, rowCells(time, "商户消费", "支出", num(0.01), "支付成功"))
                    }.bytes(),
            )
        val skipped = accepted(result.rows, 0)
        assertEquals(ImportFundingState.NO_FUNDS, skipped.facts.fundingState)
        assertEquals(WechatSourceTokens.FUNDING_RULE_CLOSED_NO_FUNDS, skipped.facts.fundingRuleId)
        assertTrue(skipped.diagnostics.isEmpty())
        assertEquals(ImportFundingState.UNRESOLVED, accepted(result.rows, 1).facts.fundingState)
        assertEquals(ImportFundingState.SETTLED, accepted(result.rows, 2).facts.fundingState)
    }

    @Test
    fun closedRowWithSlashPaymentMethodIsNoFunds() {
        val time = num(serialOf(LocalDate.of(2026, 8, 23), 13, 0))
        val result =
            WechatBillParser.parse(
                inputRef,
                WorkbookBuilder()
                    .apply {
                        metadataRows()
                        header()
                        dataRow(18, rowCells(time, "商户消费", "支出", num(2.0), "交易关闭", method = "/"))
                    }.bytes(),
            )
        val skipped = accepted(result.rows, 0)
        assertEquals(ImportFundingState.NO_FUNDS, skipped.facts.fundingState)
        assertEquals(WechatSourceTokens.FUNDING_RULE_CLOSED_NO_FUNDS, skipped.facts.fundingRuleId)
        assertEquals(WechatSourceTokens.STATUS_NO_FUNDS, skipped.facts.statusToken)
        assertTrue(skipped.diagnostics.isEmpty())
    }

    @Test
    fun ordinaryRepairsAndHardRejectionsKeepTheirSeparateFacts() {
        val result = WechatBillParser.parse(inputRef, workbookA())

        val w8 = accepted(result.rows, 7)
        assertEquals(IMPORT_REFUND_SETTLED_STATUS_TOKEN, w8.facts.statusToken)
        assertEquals(12_850L, w8.facts.amountMinor)
        assertEquals(ImportCompleteness.VALID_INCOMPLETE, w8.completeness)
        assertEquals(WechatSourceTokens.REVIEW_FLAG_REFUND_INBOUND, w8.reviewFlags)

        // D-372 batch 2b: W9 is an ORIGINAL expense (direction out, accepted type) whose status
        // reports a later refund, so it keeps its own row; the marker rides the review flag and
        // never a diagnostic (a diagnostic would demote the row and block confirmation).
        val w9 = accepted(result.rows, 8)
        assertEquals(ImportRecordKind.ORDINARY_FLOW_SOURCE, w9.recordKind)
        assertEquals(WechatSourceTokens.REVIEW_FLAG_REFUND_MARKER, w9.reviewFlags)
        assertEquals(emptyList(), w9.diagnostics)
        assertEquals(ImportCompleteness.VALID_COMPLETE, w9.completeness)

        val w11 = rejected(result.rows, 10)
        assertDiagnostic(w11.diagnostics.single(), "FIELD_AMOUNT_INVALID", "record_error", "field", 10, "amount")

        val w12 = accepted(result.rows, 11)
        assertEquals(ImportRecordKind.ORDINARY_FLOW_SOURCE, w12.recordKind)
        assertEquals("out", w12.facts.directionToken)
        assertEquals(WechatSourceTokens.REVIEW_FLAG_UNRECOGNIZED_TYPE, w12.reviewFlags)
        assertEquals(ImportCompleteness.VALID_COMPLETE, w12.completeness)

        val w13 = rejected(result.rows, 12)
        assertDiagnostic(w13.diagnostics.single(), "FIELD_TIME_INVALID", "record_error", "field", 12, "occurred_at")
    }

    @Test
    fun wholeBatchSeparatesUnresolvedFactsAndHardRejectionsFromAcceptedRows() {
        val result = WechatBillParser.parse(inputRef, workbookA())
        assertEquals(WechatBatchOutcome.PARTIAL, result.outcome)
        assertNull(result.diagnostic)
        assertEquals(14, result.rows.size)
        assertEquals(12, result.rows.count { it is WechatRowResult.Accepted })
        assertEquals(2, result.rows.count { it is WechatRowResult.Rejected })
        val byCode =
            result.rows
                .flatMap { it.diagnostics }
                .groupingBy { it.code }
                .eachCount()
        assertEquals(
            mapOf(
                "FIELD_AMOUNT_INVALID" to 1,
                "FIELD_TIME_INVALID" to 1,
                "REQUIRED_FACT_UNRESOLVED" to 2,
            ),
            byCode,
        )
    }

    // ------------------------------------------------- D-372 batch 2b (widened WeChat groups)

    @Test
    fun extendedSettledStatusTokensMakeTheirRowValidCompleteAndReturnedTransferKeepsTheRow() {
        val builder =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    header()
                    // Group 2: 扫码付款 with the newly settled 已转账 token.
                    dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 20), 10, 0)), "扫二维码付款", "支出", num(20.0), "已转账"))
                    // 对方已退还 is a returned-transfer marker: not a refund, not settled, and the
                    // row keeps its own transfer record because the counterparty leg stays unknown.
                    dataRow(19, rowCells(num(serialOf(LocalDate.of(2026, 8, 20), 11, 0)), "转账", "支出", num(30.0), "对方已退还"))
                    // Group 12: the 零钱通 outflow row reports 资金已到账, this batch's new settled token.
                    dataRow(20, rowCells(num(serialOf(LocalDate.of(2026, 8, 20), 11, 30)), "零钱通转出-到零钱", "收入", num(40.0), "资金已到账"))
                }
        val result = WechatBillParser.parse(inputRef, builder.bytes(mapOf("20.0" to "20.00", "30.0" to "30.00", "40.0" to "40.00")))

        val settled = accepted(result.rows, 0)
        assertEquals(WechatSourceTokens.STATUS_SETTLED, settled.facts.statusToken)
        assertEquals(ImportCompleteness.VALID_COMPLETE, settled.completeness)
        assertEquals(emptyList(), settled.diagnostics)
        assertNull(settled.reviewFlags)

        val returned = accepted(result.rows, 1)
        assertEquals(ImportRecordKind.TRANSFER_FLOW_SOURCE_MISSING_LEG, returned.recordKind)
        // The raw status text stays on the facts; the settled token is never claimed.
        assertEquals("对方已退还", returned.facts.statusToken)
        assertEquals(ImportCompleteness.VALID_COMPLETE, returned.completeness)
        assertEquals(emptyList(), returned.diagnostics)
        assertEquals(WechatSourceTokens.REVIEW_FLAG_REFUND_MARKER, returned.reviewFlags)

        // 资金已到账 resolves the status slot: the row completes and keeps its transfer kind.
        val arrived = accepted(result.rows, 2)
        assertEquals(ImportRecordKind.TRANSFER_FLOW_SOURCE, arrived.recordKind)
        assertEquals("in", arrived.facts.directionToken)
        assertEquals(WechatSourceTokens.STATUS_SETTLED, arrived.facts.statusToken)
        assertEquals(ImportCompleteness.VALID_COMPLETE, arrived.completeness)
        assertEquals(emptyList(), arrived.diagnostics)
        assertNull(arrived.reviewFlags)

        // The plan's two negative constraints on this token: not settled, not a refund marker.
        assertTrue(WechatSourceTokens.RETURNED_TRANSFER_STATUS !in WechatSourceTokens.SETTLED_STATUS_TOKENS)
        assertTrue(!WechatSourceTokens.RETURNED_TRANSFER_STATUS.contains(WechatSourceTokens.REFUND_MARKER))
    }

    @Test
    fun returnedStatusOnAnIncomingTransferKeepsItsStatusUnresolvedAndStaysUnflagged() {
        val builder =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    header()
                    // Plan group 20 keeps the ORIGINAL outgoing transfer. An incoming row carrying
                    // the same status text has no original expense to keep, so it must stay
                    // incomplete instead of becoming a confirmable unflagged row.
                    dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 20), 13, 0)), "转账", "收入", num(30.0), "对方已退还"))
                }
        val result = WechatBillParser.parse(inputRef, builder.bytes(mapOf("30.0" to "30.00")))

        val incoming = accepted(result.rows, 0)
        assertEquals(ImportRecordKind.TRANSFER_FLOW_SOURCE_MISSING_LEG, incoming.recordKind)
        assertEquals(ImportCompleteness.VALID_INCOMPLETE, incoming.completeness)
        assertDiagnostic(incoming.diagnostics.single(), "REQUIRED_FACT_UNRESOLVED", "incomplete", "field", 0, "status")
        assertNull(incoming.reviewFlags)
    }

    @Test
    fun fullRefundStatusOnATransferStillRejectsAsRefundUnsupported() {
        val builder =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    header()
                    // Plan group 20: the 已全额退款 rows carry `退款`, so they stay in the
                    // refund-income family and reject instead of keeping the original expense.
                    dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 20), 12, 0)), "转账", "支出", num(30.0), "已全额退款"))
                }
        val result = WechatBillParser.parse(inputRef, builder.bytes(mapOf("30.0" to "30.00")))

        assertDiagnostic(rejected(result.rows, 0).diagnostics.single(), "SPINE_WEIXIN_REFUND_UNSUPPORTED", "unsupported", "record", 0)
    }

    @Test
    fun refundMarkerOnAnOriginalExpenseKeepsTheRowWhileIncomeRefundBecomesGenericSource() {
        val builder =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    header()
                    // Original 商户消费 expense whose status reports the later refund.
                    dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 21), 9, 0)), "商户消费", "支出", num(40.0), "已退款(40.00)"))
                    // D-372 batch 3: an inbound `-退款` row with a verified success status is the
                    // generic refund income source, not a rejection.
                    dataRow(19, rowCells(num(serialOf(LocalDate.of(2026, 8, 21), 10, 0)), "转账-退款", "收入", num(40.0), "已全额退款"))
                    dataRow(20, rowCells(num(serialOf(LocalDate.of(2026, 8, 21), 11, 0)), "微信红包-退款", "收入", num(12.0), "已退款"))
                }
        val result = WechatBillParser.parse(inputRef, builder.bytes(mapOf("40.0" to "40.00", "12.0" to "12.00")))

        val original = accepted(result.rows, 0)
        assertEquals(ImportRecordKind.ORDINARY_FLOW_SOURCE, original.recordKind)
        assertEquals(WechatSourceTokens.REVIEW_FLAG_REFUND_MARKER, original.reviewFlags)
        assertEquals(ImportCompleteness.VALID_COMPLETE, original.completeness)
        assertEquals(emptyList(), original.diagnostics)

        val refund = accepted(result.rows, 1)
        assertEquals(ImportRecordKind.ORDINARY_FLOW_SOURCE, refund.recordKind)
        assertEquals("in", refund.facts.directionToken)
        assertEquals(IMPORT_REFUND_SETTLED_STATUS_TOKEN, refund.facts.statusToken)
        assertEquals(ImportFundingState.SETTLED, refund.facts.fundingState)
        assertEquals(WechatSourceTokens.FUNDING_RULE_REFUND_INCOME, refund.facts.fundingRuleId)
        assertEquals(ImportCompleteness.VALID_INCOMPLETE, refund.completeness)
        assertTrue(refund.reviewFlags!!.contains(WechatSourceTokens.REVIEW_FLAG_REFUND_INBOUND))
        assertTrue(refund.reviewFlags!!.contains(WechatSourceTokens.REVIEW_FLAG_REFUND_ORIGINAL_ROLE_PENDING))

        // The exact red-packet refund token follows the same generic source path and keeps its
        // original red-packet role under review.
        val redPacketRefund = accepted(result.rows, 2)
        assertEquals(ImportRecordKind.ORDINARY_FLOW_SOURCE, redPacketRefund.recordKind)
        assertEquals(IMPORT_REFUND_SETTLED_STATUS_TOKEN, redPacketRefund.facts.statusToken)
        assertEquals(WechatSourceTokens.FUNDING_RULE_REFUND_INCOME, redPacketRefund.facts.fundingRuleId)
        assertTrue(redPacketRefund.reviewFlags!!.contains(WechatSourceTokens.REVIEW_FLAG_REFUND_ORIGINAL_ROLE_PENDING))
    }

    @Test
    fun partialRefundStatusUsesTheAmountCellAndDoesNotAcceptAnUnpaidOrContradictoryRow() {
        val time = num(serialOf(LocalDate.of(2026, 8, 23), 12, 0))
        val result =
            WechatBillParser.parse(
                inputRef,
                WorkbookBuilder()
                    .apply {
                        metadataRows()
                        header()
                        dataRow(18, rowCells(time, "商户消费-退款", "收入", num(13.57), "已退款(13.570)"))
                        dataRow(19, rowCells(time, "微信红包-退款", "收入", num(13.57), "已退款￥13.57"))
                        dataRow(20, rowCells(time, "商户消费-退款", "收入", num(13.57), "已退款关闭"))
                        dataRow(21, rowCells(time, "转入零钱通-来自零钱-退款", "收入", num(13.57), "已全额退款"))
                        dataRow(22, rowCells(time, "商户消费", "收入", num(13.57), "已退款(12.00)"))
                        dataRow(23, rowCells(time, "商户消费-退款", "收入", num(13.57), "已退款(12.00)"))
                    }.bytes(),
            )
        for (ordinal in 0..1) {
            val row = accepted(result.rows, ordinal)
            assertEquals(1_357L, row.facts.amountMinor)
            assertEquals(IMPORT_REFUND_SETTLED_STATUS_TOKEN, row.facts.statusToken)
            assertEquals(ImportCompleteness.VALID_INCOMPLETE, row.completeness)
        }
        assertEquals("SPINE_WEIXIN_REFUND_UNSUPPORTED", rejected(result.rows, 2).diagnostics.single().code)
        assertEquals("CONFLICTING_SOURCE_FACTS", rejected(result.rows, 3).diagnostics.single().code)
        assertEquals("SPINE_WEIXIN_REFUND_UNSUPPORTED", rejected(result.rows, 4).diagnostics.single().code)
        assertEquals("CONFLICTING_SOURCE_FACTS", rejected(result.rows, 5).diagnostics.single().code)
    }

    @Test
    fun settledExternalTransfersKeepTheirSourceKindAndProposeAnOrdinaryRoute() {
        val time = num(serialOf(LocalDate.of(2026, 8, 23), 12, 0))
        val result =
            WechatBillParser.parse(
                inputRef,
                WorkbookBuilder()
                    .apply {
                        metadataRows()
                        header()
                        dataRow(18, rowCells(time, "转账", "支出", num(1.25), "对方已收钱"))
                        dataRow(19, rowCells(time, "群收款", "收入", num(1.25), "已存入零钱"))
                        dataRow(20, rowCells(time, "新类型", "支出", num(1.25), "未证明"))
                    }.bytes(),
            )
        assertEquals(listOf("out", "in"), (0..1).map { accepted(result.rows, it).facts.directionToken })
        for (ordinal in 0..1) {
            val row = accepted(result.rows, ordinal)
            assertEquals(ImportRecordKind.TRANSFER_FLOW_SOURCE_MISSING_LEG, row.recordKind)
            assertEquals(IMPORT_FUNDING_RULE_WECHAT_SETTLED_MISSING_LEG_ORDINARY, row.facts.fundingRuleId)
            assertEquals(ImportCompleteness.VALID_COMPLETE, row.completeness)
            assertEquals(WechatSourceTokens.REVIEW_FLAG_MISSING_LEG, row.reviewFlags)
        }
        assertEquals("SPINE_WEIXIN_UNKNOWN_TOKEN", rejected(result.rows, 2).diagnostics.single().code)
    }

    @Test
    fun qianbaoTokensRouteToTransferFlowWithTheirOwnDirectionAndRejectWrongDirection() {
        val builder =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    header()
                    // 转入零钱通-来自零钱 = out of 零钱; column 6 agrees.
                    dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 22), 9, 0)), "转入零钱通-来自零钱", "支出", num(50.0), "支付成功"))
                    // 零钱通转出-到零钱 = into 零钱; column 6 agrees.
                    dataRow(19, rowCells(num(serialOf(LocalDate.of(2026, 8, 22), 10, 0)), "零钱通转出-到零钱", "收入", num(50.0), "支付成功"))
                    // 转入零钱通-来自招商银行(<masked>) = out of the bank card, matched by prefix.
                    dataRow(20, rowCells(num(serialOf(LocalDate.of(2026, 8, 22), 11, 0)), "转入零钱通-来自招商银行(0000)", "支出", num(60.0), "支付成功"))
                    // Wrong-direction variants: the type token states the direction, so these reject.
                    dataRow(21, rowCells(num(serialOf(LocalDate.of(2026, 8, 22), 12, 0)), "零钱通转出-到零钱", "支出", num(70.0), "支付成功"))
                    dataRow(22, rowCells(num(serialOf(LocalDate.of(2026, 8, 22), 13, 0)), "转入零钱通-来自招商银行(0001)", "收入", num(80.0), "支付成功"))
                    // A neutral column 6 does not matter: the type token supplies the direction.
                    dataRow(23, rowCells(num(serialOf(LocalDate.of(2026, 8, 22), 14, 0)), "转入零钱通-来自零钱", "/", num(90.0), "支付成功"))
                }
        val result =
            WechatBillParser.parse(
                inputRef,
                builder.bytes(
                    mapOf("50.0" to "50.00", "60.0" to "60.00", "70.0" to "70.00", "80.0" to "80.00", "90.0" to "90.00"),
                ),
            )

        assertEquals(ImportRecordKind.TRANSFER_FLOW_SOURCE, accepted(result.rows, 0).recordKind)
        assertEquals("out", accepted(result.rows, 0).facts.directionToken)
        assertEquals(ImportRecordKind.TRANSFER_FLOW_SOURCE, accepted(result.rows, 1).recordKind)
        assertEquals("in", accepted(result.rows, 1).facts.directionToken)
        assertEquals(ImportRecordKind.TRANSFER_FLOW_SOURCE, accepted(result.rows, 2).recordKind)
        assertEquals("out", accepted(result.rows, 2).facts.directionToken)
        assertEquals(ImportCompleteness.VALID_COMPLETE, accepted(result.rows, 2).completeness)

        assertDiagnostic(rejected(result.rows, 3).diagnostics.single(), "CONFLICTING_SOURCE_FACTS", "record_error", "record", 3)
        assertDiagnostic(rejected(result.rows, 4).diagnostics.single(), "CONFLICTING_SOURCE_FACTS", "record_error", "record", 4)
        // The type token supplies the direction even when column 6 maps to neither side.
        assertEquals("out", accepted(result.rows, 5).facts.directionToken)
        assertEquals(ImportCompleteness.VALID_COMPLETE, accepted(result.rows, 5).completeness)
        assertEquals(emptyList(), accepted(result.rows, 5).diagnostics)

        // The masked card digits never reach any output field.
        val outputText =
            result.rows.flatMap { row ->
                when (row) {
                    is WechatRowResult.Accepted -> listOf(row.facts.directionToken, row.facts.statusToken ?: "", row.reviewFlags ?: "")
                    is WechatRowResult.Rejected -> emptyList()
                } + row.diagnostics.flatMap { listOf(it.code, it.scope, it.fieldRole ?: "") }
            }
        assertTrue(outputText.none { it.contains("(0000)") || it.contains("(0001)") })
    }

    /**
     * 零钱提现/零钱充值 fee (手续费) rows keep the parent type token but carry a neutral "/" in
     * the direction column. The type token owns their direction (提现 = out of 零钱,
     * 充值 = into 零钱), so both principal and fee rows resolve completely with exact amounts
     * instead of staying deadlocked as incomplete on the unmapped "/" direction.
     */
    @Test
    fun selfTransferFeeRowsTakeTheirDirectionFromTheTypeToken() {
        val builder =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    header()
                    // 零钱提现 principal and its fee row, both with neutral direction "/".
                    dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 27), 9, 0)), "零钱提现", "/", num(500.4), "提现已到账"))
                    dataRow(19, rowCells(num(serialOf(LocalDate.of(2026, 8, 27), 9, 0)), "零钱提现", "/", num(11.11), "提现已到账"))
                    // 零钱充值 principal and its fee row, both with neutral direction "/".
                    dataRow(20, rowCells(num(serialOf(LocalDate.of(2026, 8, 27), 10, 0)), "零钱充值", "/", num(600.4), "充值完成"))
                    dataRow(21, rowCells(num(serialOf(LocalDate.of(2026, 8, 27), 10, 0)), "零钱充值", "/", num(22.22), "充值完成"))
                }
        val result =
            WechatBillParser.parse(
                inputRef,
                builder.bytes(
                    mapOf(
                        "500.4" to "500.00",
                        "11.11" to "0.10",
                        "600.4" to "600.00",
                        "22.22" to "0.20",
                    ),
                ),
            )

        val expected =
            listOf(
                0 to Triple("out", 50_000L, 2),
                1 to Triple("out", 10L, 2),
                2 to Triple("in", 60_000L, 2),
                3 to Triple("in", 20L, 2),
            )
        expected.forEach { (ordinal, facts) ->
            val row = accepted(result.rows, ordinal)
            assertEquals(ImportRecordKind.TRANSFER_FLOW_SOURCE, row.recordKind)
            assertEquals(facts.first, row.facts.directionToken)
            assertEquals(facts.second, row.facts.amountMinor)
            assertEquals(facts.third, row.facts.currencyPrecision)
            assertEquals(WechatSourceTokens.STATUS_SETTLED, row.facts.statusToken)
            assertEquals(ImportFundingState.SETTLED, row.facts.fundingState)
            assertEquals(ImportCompleteness.VALID_COMPLETE, row.completeness)
            assertEquals(emptyList(), row.diagnostics)
        }
    }

    /**
     * 零钱提现 is an outflow and 零钱充值 is an inflow. A raw direction token that maps to the
     * opposite side is a factual conflict and rejects; agreeing raw tokens still accept.
     */
    @Test
    fun selfTransferDirectionConflictRejectsWhenRawDirectionContradictsTheTypeToken() {
        val builder =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    header()
                    dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 27), 11, 0)), "零钱提现", "收入", num(10.0), "提现已到账"))
                    dataRow(19, rowCells(num(serialOf(LocalDate.of(2026, 8, 27), 11, 0)), "零钱充值", "支出", num(10.0), "充值完成"))
                    dataRow(20, rowCells(num(serialOf(LocalDate.of(2026, 8, 27), 11, 0)), "零钱提现", "支出", num(10.0), "提现已到账"))
                    dataRow(21, rowCells(num(serialOf(LocalDate.of(2026, 8, 27), 11, 0)), "零钱充值", "收入", num(10.0), "充值完成"))
                }
        val result = WechatBillParser.parse(inputRef, builder.bytes(mapOf("10.0" to "10.00")))

        assertDiagnostic(rejected(result.rows, 0).diagnostics.single(), "CONFLICTING_SOURCE_FACTS", "record_error", "record", 0)
        assertDiagnostic(rejected(result.rows, 1).diagnostics.single(), "CONFLICTING_SOURCE_FACTS", "record_error", "record", 1)

        val withdraw = accepted(result.rows, 2)
        assertEquals(ImportRecordKind.TRANSFER_FLOW_SOURCE, withdraw.recordKind)
        assertEquals("out", withdraw.facts.directionToken)
        assertEquals(ImportCompleteness.VALID_COMPLETE, withdraw.completeness)
        val topUp = accepted(result.rows, 3)
        assertEquals(ImportRecordKind.TRANSFER_FLOW_SOURCE, topUp.recordKind)
        assertEquals("in", topUp.facts.directionToken)
        assertEquals(ImportCompleteness.VALID_COMPLETE, topUp.completeness)
    }

    /**
     * An unmapped raw direction token on a 零钱提现/零钱充值 row is not a conflict: the type
     * token alone resolves the direction, so the row accepts as a complete self-transfer and
     * the unknown raw text never leaks into the facts.
     */
    @Test
    fun selfTransferUnknownRawDirectionResolvesFromTheTypeToken() {
        val builder =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    header()
                    dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 27), 12, 0)), "零钱提现", "出账", num(10.0), "提现已到账"))
                    dataRow(19, rowCells(num(serialOf(LocalDate.of(2026, 8, 27), 12, 0)), "零钱充值", "出账", num(10.0), "充值完成"))
                }
        val result = WechatBillParser.parse(inputRef, builder.bytes(mapOf("10.0" to "10.00")))

        val withdraw = accepted(result.rows, 0)
        assertEquals(ImportRecordKind.TRANSFER_FLOW_SOURCE, withdraw.recordKind)
        assertEquals("out", withdraw.facts.directionToken)
        assertEquals(WechatSourceTokens.STATUS_SETTLED, withdraw.facts.statusToken)
        assertEquals(ImportFundingState.SETTLED, withdraw.facts.fundingState)
        assertEquals(ImportCompleteness.VALID_COMPLETE, withdraw.completeness)
        assertEquals(emptyList(), withdraw.diagnostics)

        val topUp = accepted(result.rows, 1)
        assertEquals(ImportRecordKind.TRANSFER_FLOW_SOURCE, topUp.recordKind)
        assertEquals("in", topUp.facts.directionToken)
        assertEquals(WechatSourceTokens.STATUS_SETTLED, topUp.facts.statusToken)
        assertEquals(ImportFundingState.SETTLED, topUp.facts.fundingState)
        assertEquals(ImportCompleteness.VALID_COMPLETE, topUp.completeness)
        assertEquals(emptyList(), topUp.diagnostics)
    }

    /**
     * A 零钱通 row is an internal own-asset transfer: its two legs are both the user's, so an
     * external counterparty refund is a contradiction. Every direction and the masked-card
     * prefix variant reject with the factual-conflict code, and the row is never rewritten
     * into an ordinary income/expense (plan group 10-12, user ruling 2026-12-03).
     */
    @Test
    fun qianbaoRefundMarkedRowsRejectAsConflictingSourceFactsAcrossEveryDirectionAndCardVariant() {
        val builder =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    header()
                    // 转入零钱通-来自零钱 = out of 零钱 (a refund marker here is a contradiction).
                    dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 24), 9, 0)), "转入零钱通-来自零钱", "支出", num(10.0), "已退款(10.00)"))
                    // 零钱通转出-到零钱 = into 零钱.
                    dataRow(19, rowCells(num(serialOf(LocalDate.of(2026, 8, 24), 10, 0)), "零钱通转出-到零钱", "收入", num(10.0), "已退款(10.00)"))
                    // 招商银行 masked-card variant: matched by prefix, still an internal transfer.
                    dataRow(20, rowCells(num(serialOf(LocalDate.of(2026, 8, 24), 11, 0)), "转入零钱通-来自招商银行(0000)", "支出", num(10.0), "已退款(10.00)"))
                    // A 零钱通 type token that itself carries 「退款」 is the same contradiction,
                    // even though the status column is an ordinary settled token.
                    dataRow(21, rowCells(num(serialOf(LocalDate.of(2026, 8, 24), 12, 0)), "转入零钱通-来自招商银行(0000)-退款", "支出", num(10.0), "支付成功"))
                    // A non-零钱通 original transfer with a refund marker keeps the old refund-family
                    // rejection instead: this pins the conflict to the internal-transfer family.
                    dataRow(22, rowCells(num(serialOf(LocalDate.of(2026, 8, 24), 13, 0)), "转账", "支出", num(10.0), "已全额退款"))
                }
        val result = WechatBillParser.parse(inputRef, builder.bytes(mapOf("10.0" to "10.00")))

        (0..3).forEach { ordinal ->
            assertDiagnostic(
                rejected(result.rows, ordinal).diagnostics.single(),
                "CONFLICTING_SOURCE_FACTS",
                "record_error",
                "record",
                ordinal,
            )
        }
        assertDiagnostic(rejected(result.rows, 4).diagnostics.single(), "SPINE_WEIXIN_REFUND_UNSUPPORTED", "unsupported", "record", 4)
    }

    /**
     * 对方已退还 describes a counterparty returning money. An internal 零钱通 transfer has no
     * external counterparty, so the same contradiction applies; a non-零钱通 outgoing original
     * transfer keeps its own record with the review flag (plan group 20).
     */
    @Test
    fun qianbaoReturnedStatusRejectsWhileANonQianbaoReturnedTransferKeepsItsRow() {
        val builder =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    header()
                    dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 24), 13, 0)), "转入零钱通-来自零钱", "支出", num(10.0), "对方已退还"))
                    dataRow(19, rowCells(num(serialOf(LocalDate.of(2026, 8, 24), 14, 0)), "零钱通转出-到零钱", "收入", num(10.0), "对方已退还"))
                    dataRow(20, rowCells(num(serialOf(LocalDate.of(2026, 8, 24), 15, 0)), "转入零钱通-来自招商银行(0000)", "支出", num(10.0), "对方已退还"))
                    // Group 20 boundary: this one is a real outgoing transfer to a counterparty.
                    dataRow(21, rowCells(num(serialOf(LocalDate.of(2026, 8, 24), 16, 0)), "转账", "支出", num(10.0), "对方已退还"))
                }
        val result = WechatBillParser.parse(inputRef, builder.bytes(mapOf("10.0" to "10.00")))

        (0..2).forEach { ordinal ->
            assertDiagnostic(
                rejected(result.rows, ordinal).diagnostics.single(),
                "CONFLICTING_SOURCE_FACTS",
                "record_error",
                "record",
                ordinal,
            )
        }
        val originalTransfer = accepted(result.rows, 3)
        assertEquals(ImportRecordKind.TRANSFER_FLOW_SOURCE_MISSING_LEG, originalTransfer.recordKind)
        assertEquals(WechatSourceTokens.REVIEW_FLAG_REFUND_MARKER, originalTransfer.reviewFlags)
        assertEquals(ImportCompleteness.VALID_COMPLETE, originalTransfer.completeness)
    }

    /**
     * `对方已退还` keeps the original outgoing transfer only as the exact frozen token. A
     * suffixed or otherwise unknown form is not a new token: it stays raw + unresolved, the
     * row keeps no checkable status fact (`valid_incomplete`), and no review flag is invented.
     */
    @Test
    fun onlyTheExactReturnedStatusTokenKeepsTheOriginalTransfer() {
        val builder =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    header()
                    dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 26), 9, 0)), "转账", "支出", num(30.0), "对方已退还"))
                    dataRow(19, rowCells(num(serialOf(LocalDate.of(2026, 8, 26), 10, 0)), "转账", "支出", num(30.0), "对方已退还(30.00)"))
                    dataRow(20, rowCells(num(serialOf(LocalDate.of(2026, 8, 26), 11, 0)), "转账", "支出", num(30.0), "对方已退还部分"))
                }
        val result = WechatBillParser.parse(inputRef, builder.bytes(mapOf("30.0" to "30.00")))

        val exact = accepted(result.rows, 0)
        assertEquals(ImportCompleteness.VALID_COMPLETE, exact.completeness)
        assertEquals(WechatSourceTokens.REVIEW_FLAG_REFUND_MARKER, exact.reviewFlags)
        assertEquals(emptyList(), exact.diagnostics)

        (1..2).forEach { ordinal ->
            val unknownStatus = accepted(result.rows, ordinal)
            assertEquals(ImportCompleteness.VALID_INCOMPLETE, unknownStatus.completeness)
            assertNull(unknownStatus.reviewFlags)
            assertDiagnostic(unknownStatus.diagnostics.single(), "REQUIRED_FACT_UNRESOLVED", "incomplete", "field", ordinal, "status")
        }
    }

    /**
     * Plan group 21 (user ruling 2026-12-03), relaxed by D-376 batch 1: a red-packet EXPENSE row
     * carrying `退款` keeps its own original expense plus the review marker; red-packet income
     * carrying a refund marker stays a refund-family rejection; a markerless settled red-packet
     * expense now routes as an ordinary candidate with the red-packet review marker.
     */
    @Test
    fun refundMarkedRedPacketExpenseKeepsTheOriginalExpenseWhileIncomeStaysUnsupported() {
        val builder =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    header()
                    // All three registered red-packet type spellings, direction out, marker present.
                    dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 25), 9, 0)), "微信红包（单发）", "支出", num(21.0), "已退款(21.00)"))
                    dataRow(19, rowCells(num(serialOf(LocalDate.of(2026, 8, 25), 10, 0)), "微信红包（群红包）", "支出", num(31.0), "已退款(31.00)"))
                    dataRow(20, rowCells(num(serialOf(LocalDate.of(2026, 8, 25), 11, 0)), "微信红包", "支出", num(11.0), "已退款(11.00)"))
                    // Red-packet income with a marker stays on the registered refund-family rejection.
                    dataRow(21, rowCells(num(serialOf(LocalDate.of(2026, 8, 25), 12, 0)), "微信红包", "收入", num(12.0), "已退款(12.00)"))
                    // D-376 batch 1: a markerless settled red-packet expense is admitted as an
                    // ordinary candidate with the red-packet review marker.
                    dataRow(22, rowCells(num(serialOf(LocalDate.of(2026, 8, 25), 13, 0)), "微信红包（单发）", "支出", num(22.0), "支付成功"))
                }
        val result =
            WechatBillParser.parse(
                inputRef,
                builder.bytes(mapOf("21.0" to "21.00", "31.0" to "31.00", "11.0" to "11.00", "12.0" to "12.00", "22.0" to "22.00")),
            )

        (0..2).forEach { ordinal ->
            val original = accepted(result.rows, ordinal)
            assertEquals(ImportRecordKind.ORDINARY_FLOW_SOURCE, original.recordKind)
            assertEquals("out", original.facts.directionToken)
            assertEquals(WechatSourceTokens.REVIEW_FLAG_REFUND_MARKER, original.reviewFlags)
            assertEquals(ImportCompleteness.VALID_COMPLETE, original.completeness)
            assertEquals(emptyList(), original.diagnostics)
        }
        assertDiagnostic(rejected(result.rows, 3).diagnostics.single(), "SPINE_WEIXIN_REFUND_UNSUPPORTED", "unsupported", "record", 3)
        val settledRedPacket = accepted(result.rows, 4)
        assertEquals(ImportRecordKind.ORDINARY_FLOW_SOURCE, settledRedPacket.recordKind)
        assertEquals("out", settledRedPacket.facts.directionToken)
        assertEquals(WechatSourceTokens.REVIEW_FLAG_RED_PACKET, settledRedPacket.reviewFlags)
        assertEquals(ImportCompleteness.VALID_COMPLETE, settledRedPacket.completeness)
        assertEquals(emptyList(), settledRedPacket.diagnostics)
    }

    @Test
    fun settledRedPacketTypeVariantsRouteAsOrdinaryWithReviewMarker() {
        val builder =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    header()
                    dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 23), 9, 0)), "微信红包", "收入", num(10.0), "已存入零钱"))
                    dataRow(19, rowCells(num(serialOf(LocalDate.of(2026, 8, 23), 10, 0)), "微信红包（单发）", "支出", num(20.0), "支付成功"))
                    dataRow(20, rowCells(num(serialOf(LocalDate.of(2026, 8, 23), 11, 0)), "微信红包（群红包）", "支出", num(30.0), "支付成功"))
                }
        val result = WechatBillParser.parse(inputRef, builder.bytes(mapOf("10.0" to "10.00", "20.0" to "20.00", "30.0" to "30.00")))

        assertEquals(listOf("in", "out", "out"), (0..2).map { accepted(result.rows, it).facts.directionToken })
        (0..2).forEach { ordinal ->
            val row = accepted(result.rows, ordinal)
            assertEquals(ImportRecordKind.ORDINARY_FLOW_SOURCE, row.recordKind)
            assertEquals(WechatSourceTokens.REVIEW_FLAG_RED_PACKET, row.reviewFlags)
            assertEquals(ImportCompleteness.VALID_COMPLETE, row.completeness)
            assertEquals(emptyList(), row.diagnostics)
        }
    }

    @Test
    fun metadataAreaNeverLeaksIntoOutputAndNonPersistedColumnsStayOutOfDiagnostics() {
        val result = WechatBillParser.parse(inputRef, workbookA())
        val outputStrings =
            result.rows.flatMap { row ->
                when (row) {
                    is WechatRowResult.Accepted ->
                        listOf(
                            row.facts.amountMinor.toString(),
                            row.facts.currencyCode,
                            row.facts.currencyPrecision.toString(),
                            row.facts.occurredAt,
                            row.facts.directionToken,
                            row.facts.statusToken ?: "",
                        )
                    is WechatRowResult.Rejected -> emptyList()
                } + row.diagnostics.flatMap { listOf(it.code, it.severity, it.scope, it.inputRef, it.recordOrdinal?.toString() ?: "", it.fieldRole ?: "") }
            }
        val forbidden =
            (0..16).flatMap { listOf("SYN-META-PII-EXPORT-$it", "SYN-META-PII-NICK-$it") } +
                listOf("SYN-SECRET-COUNTERPARTY", "SYN-SECRET-PRODUCT", "SYN-SECRET-METHOD", "SYN-SECRET-TXNO", "SYN-SECRET-MERCHNO", "SYN-SECRET-NOTE")
        forbidden.forEach { secret ->
            assertTrue(outputStrings.none { it == secret || it.contains(secret) }, "forbidden value leaked: $secret")
        }
        // D-376 batch 1: the same texts ARE captured on the display-only carrier, which is never
        // part of the facts, the content fingerprint or the diagnostics asserted above.
        assertEquals(
            ImportReadableFields(
                counterpartyText = "SYN-SECRET-COUNTERPARTY",
                itemText = "SYN-SECRET-PRODUCT",
                paymentMethodText = "SYN-SECRET-METHOD",
                remarkText = "SYN-SECRET-NOTE",
                accountLinkKey = "SYN-SECRET-METHOD",
            ),
            accepted(result.rows, 0).readableFields,
        )
    }

    @Test
    fun headerMismatchVariantsRejectTheBatchWithStructureMismatch() {
        // 缺列: only ten header cells.
        val missing =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    headerVariant(WechatSourceTokens.HEADER_TOKENS.dropLast(1).mapIndexed { i, t -> i to t })
                }.bytes()
        val missingResult = WechatBillParser.parse("batch-p403-b1", missing)
        assertEquals(WechatBatchOutcome.REJECTED, missingResult.outcome)
        assertDiagnostic(assertIs(missingResult.diagnostic), "STRUCTURE_MISMATCH", "fatal", "structure", expectedInputRef = "batch-p403-b1")

        // 多列: twelve header cells.
        val extra =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    headerVariant(WechatSourceTokens.HEADER_TOKENS.mapIndexed { i, t -> i to t } + (11 to "多余"))
                }.bytes()
        val extraResult = WechatBillParser.parse("batch-p403-b2", extra)
        assertEquals(WechatBatchOutcome.REJECTED, extraResult.outcome)
        assertDiagnostic(assertIs(extraResult.diagnostic), "STRUCTURE_MISMATCH", "fatal", "structure", expectedInputRef = "batch-p403-b2")

        // 错位: direction and amount headers swapped.
        val swapped =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    headerVariant(
                        WechatSourceTokens.HEADER_TOKENS.mapIndexed { i, t ->
                            i to
                                when (i) {
                                    4 -> "金额(元)"
                                    5 -> "收/支"
                                    else -> t
                                }
                        },
                    )
                }.bytes()
        val swappedResult = WechatBillParser.parse("batch-p403-b3", swapped)
        assertEquals(WechatBatchOutcome.REJECTED, swappedResult.outcome)
        assertDiagnostic(assertIs(swappedResult.diagnostic), "STRUCTURE_MISMATCH", "fatal", "structure", expectedInputRef = "batch-p403-b3")

        // 差一字: amount header token differs by one character.
        val offByOne =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    headerVariant(
                        WechatSourceTokens.HEADER_TOKENS.mapIndexed { i, t -> i to if (i == 5) "金额(圆)" else t },
                    )
                }.bytes()
        val offByOneResult = WechatBillParser.parse("batch-p403-b4", offByOne)
        assertEquals(WechatBatchOutcome.REJECTED, offByOneResult.outcome)
        assertDiagnostic(assertIs(offByOneResult.diagnostic), "STRUCTURE_MISMATCH", "fatal", "structure", expectedInputRef = "batch-p403-b4")
    }

    @Test
    fun rowStructureVariantsRejectAtRecordLevelWhileTrailingEmptyCellsAreValid() {
        // 12-column data row.
        val tooWide =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    header()
                    dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 1), 12, 30)), "商户消费", "支出", num(10.0), "支付成功") + (11 to TextSpec("多余列")))
                }.bytes()
        val tooWideResult = WechatBillParser.parse("batch-p403-f", tooWide)
        assertEquals(WechatBatchOutcome.PARTIAL, tooWideResult.outcome)
        val tooWideRow = rejected(tooWideResult.rows, 0)
        assertDiagnostic(tooWideRow.diagnostics.single(), "STRUCTURE_MISMATCH", "fatal", "record", 0, expectedInputRef = "batch-p403-f")

        // 10-column row missing a required column (col 7, 当前状态).
        val missingStatus =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    header()
                    dataRow(
                        18,
                        listOf(
                            0 to num(serialOf(LocalDate.of(2026, 8, 1), 12, 30)),
                            1 to TextSpec("商户消费"),
                            2 to TextSpec("SYN-SECRET-COUNTERPARTY"),
                            3 to TextSpec("SYN-SECRET-PRODUCT"),
                            4 to TextSpec("支出"),
                            5 to num(10.0),
                            6 to TextSpec("SYN-SECRET-METHOD"),
                            8 to TextSpec("SYN-SECRET-TXNO"),
                            9 to TextSpec("SYN-SECRET-MERCHNO"),
                        ),
                    )
                }.bytes()
        val missingStatusResult = WechatBillParser.parse("batch-p403-f", missingStatus)
        assertEquals(WechatBatchOutcome.PARTIAL, missingStatusResult.outcome)
        val missingStatusRow = rejected(missingStatusResult.rows, 0)
        assertDiagnostic(missingStatusRow.diagnostics.single(), "STRUCTURE_MISMATCH", "fatal", "record", 0, expectedInputRef = "batch-p403-f")

        // Trailing empty cells in columns 8/9/10 are valid empty values.
        val trailing =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    header()
                    dataRow(
                        18,
                        listOf(
                            0 to num(serialOf(LocalDate.of(2026, 8, 1), 12, 30)),
                            1 to TextSpec("商户消费"),
                            2 to TextSpec("SYN-SECRET-COUNTERPARTY"),
                            3 to TextSpec("SYN-SECRET-PRODUCT"),
                            4 to TextSpec("支出"),
                            5 to num(10.0),
                            6 to TextSpec("SYN-SECRET-METHOD"),
                            7 to TextSpec("支付成功"),
                        ),
                    )
                }.bytes()
        val trailingResult = WechatBillParser.parse("batch-p403-f", trailing)
        assertEquals(WechatBatchOutcome.COMPLETE, trailingResult.outcome)
        val trailingRow = accepted(trailingResult.rows, 0)
        assertEquals(ImportCompleteness.VALID_COMPLETE, trailingRow.completeness)
        assertEquals(100, trailingRow.facts.amountMinor)
    }

    @Test
    fun xlsmContainerIsRejectedAsUnsafeOrOverLimitWithContainerScope() {
        val valid =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    header()
                }.bytes()
        val xlsm = addZipEntry(valid, "xl/vbaProject.bin", byteArrayOf(0, 1, 2, 3))
        val result = WechatBillParser.parse("batch-p403-c", xlsm)
        assertEquals(WechatBatchOutcome.REJECTED, result.outcome)
        assertDiagnostic(assertIs(result.diagnostic), "INPUT_UNSAFE_OR_OVER_LIMIT", "fatal", "container", expectedInputRef = "batch-p403-c")
    }

    @Test
    fun corruptAndUnsupportedContainersMapToFrozenInputCodes() {
        // Truncated zip: PK header with garbage.
        val corrupt = byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4, 0x14, 0, 0, 0) + ByteArray(64) { 7 }
        val corruptResult = WechatBillParser.parse("batch-p403-d", corrupt)
        assertEquals(WechatBatchOutcome.REJECTED, corruptResult.outcome)
        assertDiagnostic(assertIs(corruptResult.diagnostic), "INPUT_DECODE_FAILED", "fatal", "input", expectedInputRef = "batch-p403-d")

        // Plain garbage is not a supported container.
        val garbage = "hello world, not a spreadsheet".toByteArray(Charsets.UTF_8)
        val garbageResult = WechatBillParser.parse("batch-p403-d", garbage)
        assertEquals(WechatBatchOutcome.REJECTED, garbageResult.outcome)
        assertDiagnostic(assertIs(garbageResult.diagnostic), "INPUT_DECODE_FAILED", "fatal", "input", expectedInputRef = "batch-p403-d")

        // OLE2 container (.xls-shaped) is an unsupported format.
        val ole2 = byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(), 0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte()) + ByteArray(64) { 0 }
        val ole2Result = WechatBillParser.parse("batch-p403-d", ole2)
        assertEquals(WechatBatchOutcome.REJECTED, ole2Result.outcome)
        assertDiagnostic(assertIs(ole2Result.diagnostic), "INPUT_UNSUPPORTED", "fatal", "input", expectedInputRef = "batch-p403-d")

        // Empty input is a decode failure.
        val emptyResult = WechatBillParser.parse("batch-p403-d", ByteArray(0))
        assertEquals(WechatBatchOutcome.REJECTED, emptyResult.outcome)
        assertDiagnostic(assertIs(emptyResult.diagnostic), "INPUT_DECODE_FAILED", "fatal", "input", expectedInputRef = "batch-p403-d")
    }

    @Test
    fun emptyRowsAreSkippedWithoutRenumberingOrdinals() {
        val builder = WorkbookBuilder()
        builder.metadataRows()
        builder.header()
        builder.dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 1), 12, 30)), "商户消费", "支出", num(100.4), "支付成功"))
        // Row 19 is left empty (no row object at all).
        builder.dataRow(20, rowCells(num(serialOf(LocalDate.of(2026, 8, 5), 9, 0)), "扫二维码付款", "支出", num(12.5), "支付成功"))
        val result = WechatBillParser.parse("batch-p403-g", builder.bytes(mapOf("100.4" to "128.50")))

        assertEquals(WechatBatchOutcome.COMPLETE, result.outcome)
        assertEquals(2, result.rows.size)
        assertEquals(0, result.rows[0].recordOrdinal)
        assertEquals(2, result.rows[1].recordOrdinal)
        assertEquals(12850, accepted(result.rows, 0).facts.amountMinor)
        assertEquals(125, accepted(result.rows, 2).facts.amountMinor)
    }

    @Test
    fun amountPrecisionVectorsDeriveMinorUnitsFromExactCellText() {
        val builder = WorkbookBuilder()
        builder.metadataRows()
        builder.header()
        // "0", "0.0" and "0.00" (markers), "12.5" and "128.50".
        builder.dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 1), 8, 0)), "商户消费", "支出", num(200.3), "支付成功"))
        builder.dataRow(19, rowCells(num(serialOf(LocalDate.of(2026, 8, 1), 8, 1)), "商户消费", "支出", num(100.1), "支付成功"))
        builder.dataRow(20, rowCells(num(serialOf(LocalDate.of(2026, 8, 1), 8, 2)), "商户消费", "支出", num(100.2), "支付成功"))
        builder.dataRow(21, rowCells(num(serialOf(LocalDate.of(2026, 8, 1), 8, 3)), "商户消费", "支出", num(12.5), "支付成功"))
        builder.dataRow(22, rowCells(num(serialOf(LocalDate.of(2026, 8, 1), 8, 4)), "商户消费", "支出", num(100.4), "支付成功"))
        val bytes = builder.bytes(mapOf("200.3" to "0", "100.1" to "0.0", "100.2" to "0.00", "100.4" to "128.50"))

        val result = WechatBillParser.parse(inputRef, bytes)
        assertEquals(0, accepted(result.rows, 0).facts.amountMinor)
        assertEquals(0, accepted(result.rows, 0).facts.currencyPrecision)
        assertEquals(0, accepted(result.rows, 1).facts.amountMinor)
        assertEquals(1, accepted(result.rows, 1).facts.currencyPrecision)
        assertEquals(0, accepted(result.rows, 2).facts.amountMinor)
        assertEquals(2, accepted(result.rows, 2).facts.currencyPrecision)
        assertEquals(125, accepted(result.rows, 3).facts.amountMinor)
        assertEquals(1, accepted(result.rows, 3).facts.currencyPrecision)
        assertEquals(12850, accepted(result.rows, 4).facts.amountMinor)
        assertEquals(2, accepted(result.rows, 4).facts.currencyPrecision)

        // Negative amounts are outside the frozen domain.
        val negative =
            WorkbookBuilder()
                .apply {
                    metadataRows()
                    header()
                    dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 1), 8, 0)), "商户消费", "支出", num(-5.0), "支付成功"))
                }.bytes()
        val negativeResult = WechatBillParser.parse(inputRef, negative)
        val negativeRow = rejected(negativeResult.rows, 0)
        assertDiagnostic(negativeRow.diagnostics.single(), "FIELD_AMOUNT_INVALID", "record_error", "field", 0, "amount")
    }

    @Test
    fun emptyRowObjectWithNoCellsProducesNoRecordAndDoesNotRenumberOrdinals() {
        val builder = WorkbookBuilder()
        builder.metadataRows()
        builder.header()
        builder.dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 1), 12, 30)), "商户消费", "支出", num(100.4), "支付成功"))
        builder.dataRow(20, rowCells(num(serialOf(LocalDate.of(2026, 8, 5), 9, 0)), "扫二维码付款", "支出", num(12.5), "支付成功"))
        // Inject an empty <row> element (row object present, width <= 0) between the
        // two data rows; POI writes 1-based r attributes, so the gap row is r="20".
        val bytes =
            rewriteZip(builder.bytes(mapOf("100.4" to "128.50"))) { entryName, content ->
                if (entryName == "xl/worksheets/sheet1.xml") {
                    content
                        .toString(Charsets.UTF_8)
                        .replace("<row r=\"21\">", "<row r=\"20\"/><row r=\"21\">")
                        .toByteArray(Charsets.UTF_8)
                } else {
                    content
                }
            }
        val result = WechatBillParser.parse(inputRef, bytes)
        assertEquals(WechatBatchOutcome.COMPLETE, result.outcome)
        assertEquals(2, result.rows.size)
        assertEquals(0, result.rows[0].recordOrdinal)
        assertEquals(2, result.rows[1].recordOrdinal)
        assertEquals(12850, accepted(result.rows, 0).facts.amountMinor)
        assertEquals(125, accepted(result.rows, 2).facts.amountMinor)
    }

    @Test
    fun timeSerialVectorsConvertToFrozenOffsetIsoText() {
        val builder = WorkbookBuilder()
        builder.metadataRows()
        builder.header()
        builder.dataRow(18, rowCells(num(serialOf(LocalDate.of(2026, 8, 1), 12, 30)), "商户消费", "支出", num(10.0), "支付成功"))
        builder.dataRow(19, rowCells(num(0.0), "商户消费", "支出", num(10.0), "支付成功"))
        builder.dataRow(20, rowCells(num(61.0), "商户消费", "支出", num(10.0), "支付成功"))
        builder.dataRow(21, rowCells(num(-1.0), "商户消费", "支出", num(10.0), "支付成功"))
        builder.dataRow(22, rowCells(text("不是时间"), "商户消费", "支出", num(10.0), "支付成功"))
        val bytes = builder.bytes()

        val result = WechatBillParser.parse(inputRef, bytes)
        assertEquals("2026-08-01T12:30:00+08:00", accepted(result.rows, 0).facts.occurredAt)
        assertEquals("1899-12-30T00:00:00+08:00", accepted(result.rows, 1).facts.occurredAt)
        assertEquals("1900-03-01T00:00:00+08:00", accepted(result.rows, 2).facts.occurredAt)
        assertDiagnostic(rejected(result.rows, 3).diagnostics.single(), "FIELD_TIME_INVALID", "record_error", "field", 3, "occurred_at")
        assertDiagnostic(rejected(result.rows, 4).diagnostics.single(), "FIELD_TIME_INVALID", "record_error", "field", 4, "occurred_at")

        // Determinism: identical bytes always produce the identical result.
        assertEquals(result, WechatBillParser.parse(inputRef, bytes))
    }

    @Test
    fun withdrawalRemarkFeeSplitsNonZeroFeeAndSkipsZeroFee() {
        val time = num(serialOf(LocalDate.of(2026, 8, 28), 10, 15))
        val builder =
            WorkbookBuilder().apply {
                metadataRows()
                header()
                // Row 0: zero fee -> only 1 principal row.
                dataRow(
                    18,
                    rowCells(
                        time = time,
                        type = "零钱提现",
                        direction = "/",
                        amount = num(100.0),
                        status = "提现已到账",
                        counterparty = "/",
                        product = "/",
                        method = "示例银行(0001)",
                        note = "服务费¥0.00",
                    ),
                )
                // Row 1: non-zero fee with "/" counterparty -> splits into principal + derived fee row.
                dataRow(
                    19,
                    rowCells(
                        time = time,
                        type = "零钱提现",
                        direction = "/",
                        amount = num(200.0),
                        status = "提现已到账",
                        counterparty = "/",
                        product = "/",
                        method = "示例银行(0001)",
                        note = "服务费¥0.10",
                    ),
                )
                // Row 2: non-zero fee with explicit counterparty -> preserves counterparty on derived fee row.
                dataRow(
                    20,
                    rowCells(
                        time = time,
                        type = "零钱提现",
                        direction = "支出",
                        amount = num(50.0),
                        status = "提现已到账",
                        counterparty = "示例银行",
                        product = "/",
                        method = "示例银行(0002)",
                        note = "服务费￥0.25",
                    ),
                )
                dataRow(
                    21,
                    rowCells(
                        time = time,
                        type = "零钱提现",
                        direction = "/",
                        amount = num(10.0),
                        status = "提现已到账",
                        counterparty = "/",
                        product = "/",
                        method = "示例银行(0003)",
                        note = "服务费¥0.100",
                    ),
                )
            }
        val bytes = builder.bytes(mapOf("100.0" to "100.00", "200.0" to "200.00", "50.0" to "50.00", "10.0" to "10.00"))
        val result = WechatBillParser.parse(inputRef, bytes)
        assertEquals(WechatBatchOutcome.COMPLETE, result.outcome)
        assertEquals(6, result.rows.size)
        assertTrue(result.rows.none { it.recordOrdinal == WechatSourceTokens.TRANSFER_FEE_ORDINAL_OFFSET + 3 })

        val zeroFeePrincipal = accepted(result.rows, 0)
        assertEquals(ImportRecordKind.TRANSFER_FLOW_SOURCE, zeroFeePrincipal.recordKind)
        assertEquals(10000L, zeroFeePrincipal.facts.amountMinor)
        assertTrue(result.rows.none { it.recordOrdinal == WechatSourceTokens.TRANSFER_FEE_ORDINAL_OFFSET + 0 })

        val splitPrincipal = accepted(result.rows, 1)
        assertEquals(ImportRecordKind.TRANSFER_FLOW_SOURCE, splitPrincipal.recordKind)
        assertEquals(20000L, splitPrincipal.facts.amountMinor)
        assertEquals("out", splitPrincipal.facts.directionToken)

        val splitFee = accepted(result.rows, WechatSourceTokens.TRANSFER_FEE_ORDINAL_OFFSET + 1)
        assertEquals(ImportRecordKind.ORDINARY_FLOW_SOURCE, splitFee.recordKind)
        assertEquals(ImportCompleteness.VALID_COMPLETE, splitFee.completeness)
        assertEquals(WechatSourceTokens.REVIEW_FLAG_TRANSFER_FEE, splitFee.reviewFlags)
        assertEquals(
            ImportSourceFacts(
                amountMinor = 10L,
                currencyCode = WechatSourceTokens.CURRENCY_CNY,
                currencyPrecision = 2,
                occurredAt = splitPrincipal.facts.occurredAt,
                directionToken = "out",
                statusToken = WechatSourceTokens.STATUS_SETTLED,
                fundingState = ImportFundingState.SETTLED,
                fundingRuleId = IMPORT_FUNDING_RULE_LEGACY_SETTLED,
                fundingRuleVersion = 1,
            ),
            splitFee.facts,
        )
        assertEquals(
            ImportReadableFields(
                counterpartyText = "微信提现手续费",
                itemText = "零钱提现手续费",
                paymentMethodText = "零钱",
                remarkText = "服务费¥0.10",
                accountLinkKey = "零钱",
            ),
            splitFee.readableFields,
        )
        assertTrue(!splitFee.facts.toString().contains("服务费"))

        val namedCounterpartyFee = accepted(result.rows, WechatSourceTokens.TRANSFER_FEE_ORDINAL_OFFSET + 2)
        assertEquals(25L, namedCounterpartyFee.facts.amountMinor)
        assertEquals("示例银行", namedCounterpartyFee.readableFields?.counterpartyText)
    }

    @Test
    fun standaloneWithdrawalFeeRowRoutesAsOrdinaryExpenseAndRejectsIncomingDirection() {
        val time = num(serialOf(LocalDate.of(2026, 8, 28), 11, 0))
        val builder =
            WorkbookBuilder().apply {
                metadataRows()
                header()
                dataRow(
                    18,
                    rowCells(
                        time = time,
                        type = "零钱提现手续费",
                        direction = "/",
                        amount = num(0.1),
                        status = "支付成功",
                        counterparty = "/",
                        product = "/",
                        method = "零钱",
                        note = "/",
                    ),
                )
                dataRow(
                    19,
                    rowCells(
                        time = time,
                        type = "零钱提现手续费",
                        direction = "收入",
                        amount = num(0.1),
                        status = "支付成功",
                        counterparty = "/",
                        product = "/",
                        method = "零钱",
                        note = "/",
                    ),
                )
            }
        val bytes = builder.bytes(mapOf("0.1" to "0.10"))
        val result = WechatBillParser.parse(inputRef, bytes)
        assertEquals(WechatBatchOutcome.PARTIAL, result.outcome)
        assertEquals(2, result.rows.size)

        val fee = accepted(result.rows, 0)
        assertEquals(ImportRecordKind.ORDINARY_FLOW_SOURCE, fee.recordKind)
        assertEquals("out", fee.facts.directionToken)
        assertEquals(10L, fee.facts.amountMinor)
        assertEquals(ImportFundingState.SETTLED, fee.facts.fundingState)
        assertEquals(ImportCompleteness.VALID_COMPLETE, fee.completeness)
        assertEquals(WechatSourceTokens.REVIEW_FLAG_TRANSFER_FEE, fee.reviewFlags)

        assertDiagnostic(rejected(result.rows, 1).diagnostics.single(), "CONFLICTING_SOURCE_FACTS", "record_error", "record", 1)
    }

    @Test
    fun oversizedInputAndZipBombMapToUnsafeOrOverLimit() {
        val oversized = ByteArray(WechatSourceTokens.MAX_INPUT_BYTES + 1)
        val oversizedResult = WechatBillParser.parse(inputRef, oversized)
        assertEquals(WechatBatchOutcome.REJECTED, oversizedResult.outcome)
        assertDiagnostic(assertIs(oversizedResult.diagnostic), "INPUT_UNSAFE_OR_OVER_LIMIT", "fatal", "input")

        // A zip whose sheet part expands far beyond its compressed size triggers the
        // untouched ZipSecureFile defaults during the POI open.
        val bomb = zipBombWorkbook()
        val bombResult = WechatBillParser.parse(inputRef, bomb)
        assertEquals(WechatBatchOutcome.REJECTED, bombResult.outcome)
        assertDiagnostic(assertIs(bombResult.diagnostic), "INPUT_UNSAFE_OR_OVER_LIMIT", "fatal", "container")
    }

    private fun zipBombWorkbook(): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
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
            ).forEach { (name, content) ->
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
            zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            zos.write(ByteArray(10 * 1024 * 1024))
            zos.closeEntry()
        }
        return out.toByteArray()
    }
}
