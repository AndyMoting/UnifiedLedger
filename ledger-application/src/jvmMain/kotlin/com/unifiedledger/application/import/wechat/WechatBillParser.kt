package com.unifiedledger.application.import.wechat

import com.unifiedledger.application.IMPORT_FUNDING_RULE_LEGACY_SETTLED
import com.unifiedledger.application.IMPORT_FUNDING_RULE_WECHAT_SETTLED_MISSING_LEG_ORDINARY
import com.unifiedledger.application.IMPORT_REFUND_SETTLED_STATUS_TOKEN
import com.unifiedledger.application.IMPORT_ROUTE_SETTLED_STATUS_TOKENS
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportReadableFields
import com.unifiedledger.application.ImportRecordKind
import com.unifiedledger.application.ImportSourceFacts
import java.io.ByteArrayInputStream
import java.io.IOException
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalTime
import java.util.zip.ZipInputStream

/**
 * P4-03 WeChat bill XLSX parser (frozen spec sections 2-5).
 *
 * Deterministic pure function over an in-memory byte stream: no file/network I/O, no
 * Clock, no randomness, no path dependencies. Input = xlsx bytes + opaque synthetic
 * input ref; output = per-row Accepted(facts)/Rejected(diagnostic) results plus the
 * batch outcome. Money is derived only from the exact decimal text of the amount cell
 * (never through binary floating point). Container/input/structure diagnostics reuse
 * the D-097:1459 codes; SPINE_WEIXIN_* are the three provider-specific codes.
 *
 * P7-04.A (D-146, D-099 production-read revision): the production read is the bounded
 * minimal XLSX reader [BoundedXlsxReader] (java.util.zip + javax.xml.parsers SAX, dual
 * platform); POI XSSF remains the jvmTest fixture generator only (spec section 3.1.3).
 * The frozen format contract (0-based header row 17, 11-column tokens, five-fact mapping,
 * reject sets, diagnostic codes) is unchanged — the parser oracle expectations are the
 * equivalence proof.
 */
object WechatBillParser {
    fun parse(
        inputRef: String,
        bytes: ByteArray,
    ): WechatBatchResult {
        if (bytes.size > WechatSourceTokens.MAX_INPUT_BYTES) {
            return rejected(WechatDiagnostics.unsafeOrOverLimit(inputRef))
        }
        containerViolation(inputRef, bytes)?.let { return rejected(it) }
        return try {
            parseWorkbook(inputRef, BoundedXlsxReader.read(bytes))
        } catch (failure: Exception) {
            classifiedOpenFailure(inputRef, failure)
        }
    }

    // Container-level checks run before the reader opens the package. The bounded reader's
    // inflate-ratio guard mirrors the untouched POI ZipSecureFile defaults (no inflate-ratio
    // or entry-size relaxation anywhere).
    private fun containerViolation(
        inputRef: String,
        bytes: ByteArray,
    ): WechatDiagnostic? {
        if (bytes.isEmpty()) return WechatDiagnostics.decodeFailed(inputRef)
        if (isOle2Container(bytes)) return WechatDiagnostics.unsupportedInput(inputRef)
        if (!looksLikeZipContainer(bytes)) return WechatDiagnostics.decodeFailed(inputRef)
        var hasContentTypes = false
        var hasWorkbookXml = false
        var hasVbaProject = false
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    when (entry.name) {
                        "[Content_Types].xml" -> hasContentTypes = true
                        "xl/workbook.xml" -> hasWorkbookXml = true
                        "xl/vbaProject.bin" -> hasVbaProject = true
                    }
                    zip.closeEntry()
                }
            }
        } catch (failure: IOException) {
            return WechatDiagnostics.decodeFailed(inputRef)
        }
        if (hasVbaProject) return WechatDiagnostics.unsafeOrOverLimitContainer(inputRef)
        if (!hasContentTypes || !hasWorkbookXml) return WechatDiagnostics.unsupportedInput(inputRef)
        return null
    }

    private fun parseWorkbook(
        inputRef: String,
        workbook: BoundedXlsxReader.Workbook,
    ): WechatBatchResult {
        if (workbook.numberOfSheets == 0) {
            return rejected(WechatDiagnostics.structureMismatchHeader(inputRef))
        }
        val sheet = workbook.firstSheet
        val headerRow =
            sheet.getRow(WechatSourceTokens.HEADER_ROW_INDEX)
                ?: return rejected(WechatDiagnostics.structureMismatchHeader(inputRef))
        if (headerRow.lastCellNum != WechatSourceTokens.HEADER_TOKENS.size) {
            return rejected(WechatDiagnostics.structureMismatchHeader(inputRef))
        }
        WechatSourceTokens.HEADER_TOKENS.forEachIndexed { index, token ->
            val cell = headerRow.getCell(index) ?: return rejected(WechatDiagnostics.structureMismatchHeader(inputRef))
            if (textOf(cell) != token) return rejected(WechatDiagnostics.structureMismatchHeader(inputRef))
        }
        if (sheet.lastRowNum >= WechatSourceTokens.FIRST_DATA_ROW_INDEX &&
            sheet.lastRowNum - WechatSourceTokens.FIRST_DATA_ROW_INDEX + 1 > WechatSourceTokens.MAX_DATA_ROWS
        ) {
            return rejected(WechatDiagnostics.unsafeOrOverLimit(inputRef))
        }
        val rows = mutableListOf<WechatRowResult>()
        if (sheet.lastRowNum >= WechatSourceTokens.FIRST_DATA_ROW_INDEX) {
            for (rowIndex in WechatSourceTokens.FIRST_DATA_ROW_INDEX..sheet.lastRowNum) {
                val ordinal = rowIndex - WechatSourceTokens.FIRST_DATA_ROW_INDEX
                val row = sheet.getRow(rowIndex) ?: continue // fully empty row: no record, no renumbering
                val width = row.lastCellNum
                if (width <= 0) continue // all-empty row: no record, no renumbering
                if (width > WechatSourceTokens.HEADER_TOKENS.size) {
                    rows +=
                        WechatRowResult.Rejected(
                            ordinal,
                            listOf(WechatDiagnostics.structureMismatchRecord(inputRef, ordinal)),
                        )
                    continue
                }
                if ((0..7).any { row.getCell(it) == null }) {
                    rows +=
                        WechatRowResult.Rejected(
                            ordinal,
                            listOf(WechatDiagnostics.structureMismatchRecord(inputRef, ordinal)),
                        )
                    continue
                }
                rows += parseDataRow(inputRef, ordinal, row)
            }
        }
        val diagnostics = rows.flatMap { it.diagnostics }
        val outcome = if (diagnostics.isEmpty()) WechatBatchOutcome.COMPLETE else WechatBatchOutcome.PARTIAL
        return WechatBatchResult(outcome, rows, null)
    }

    // Frozen judgment order (spec section 2.1): refund first, then self-transfer,
    // missing-leg, rejected, ordinary, unknown.
    private fun parseDataRow(
        inputRef: String,
        ordinal: Int,
        row: BoundedXlsxReader.Row,
    ): List<WechatRowResult> {
        val typeToken = textOf(row.getCell(1))
        val principal = parseSingleDataRow(inputRef, ordinal, row)
        if (typeToken == "零钱提现" &&
            principal is WechatRowResult.Accepted &&
            principal.completeness == ImportCompleteness.VALID_COMPLETE &&
            principal.facts.fundingState == ImportFundingState.SETTLED
        ) {
            val derivedFee =
                principal.readableFields?.let { fields ->
                    deriveWithdrawalFeeRow(ordinal, principal, fields)
                }
            if (derivedFee != null) return listOf(principal, derivedFee)
        }
        return listOf(principal)
    }

    private fun deriveWithdrawalFeeRow(
        ordinal: Int,
        principal: WechatRowResult.Accepted,
        principalReadableFields: ImportReadableFields,
    ): WechatRowResult.Accepted? {
        val feeText = WechatSourceTokens.withdrawalFeeAmountText(principalReadableFields.remarkText.orEmpty()) ?: return null
        val feeAmount = parseAmountText(feeText) ?: return null
        if (feeAmount.minor <= 0L) return null
        return WechatRowResult.Accepted(
            recordOrdinal = WechatSourceTokens.TRANSFER_FEE_ORDINAL_OFFSET + ordinal,
            recordKind = ImportRecordKind.ORDINARY_FLOW_SOURCE,
            facts =
                ImportSourceFacts(
                    amountMinor = feeAmount.minor,
                    currencyCode = principal.facts.currencyCode,
                    currencyPrecision = feeAmount.precision,
                    occurredAt = principal.facts.occurredAt,
                    directionToken = "out",
                    statusToken = WechatSourceTokens.STATUS_SETTLED,
                    fundingState = ImportFundingState.SETTLED,
                    fundingRuleId = IMPORT_FUNDING_RULE_LEGACY_SETTLED,
                    fundingRuleVersion = 1,
                ),
            completeness = ImportCompleteness.VALID_COMPLETE,
            diagnostics = emptyList(),
            reviewFlags = WechatSourceTokens.REVIEW_FLAG_TRANSFER_FEE,
            readableFields =
                ImportReadableFields(
                    counterpartyText = principalReadableFields.counterpartyText ?: "微信提现手续费",
                    itemText = "零钱提现手续费",
                    paymentMethodText = "零钱",
                    remarkText = principalReadableFields.remarkText,
                    accountLinkKey = "零钱",
                ),
        )
    }

    private fun parseSingleDataRow(
        inputRef: String,
        ordinal: Int,
        row: BoundedXlsxReader.Row,
    ): WechatRowResult {
        val typeToken = textOf(row.getCell(1))
        val statusTokenRaw = textOf(row.getCell(7))
        val directionRaw = textOf(row.getCell(4))
        val directionMapped = WechatSourceTokens.DIRECTION_TOKEN_MAP[directionRaw]
        // D-376 batch 1: display-only readable texts, computed once per row and carried beside
        // (never inside) the source facts.
        val readableFields = readableFieldsOf(row, typeToken)
        val refundTypePrefix =
            typeToken.removeSuffix(WechatSourceTokens.REFUND_TYPE_SUFFIX).takeIf { it.isNotEmpty() && it != typeToken }
        val qianbaoTxType = isQianbaoTxType(typeToken)
        val carriesRefundMarker =
            typeToken.contains(WechatSourceTokens.REFUND_MARKER) ||
                statusTokenRaw.contains(WechatSourceTokens.REFUND_MARKER)
        // A 零钱通 row is an internal own-asset transfer: both legs are the user's, so a refund or
        // counterparty-return message on it is a contradiction, never a business fact. Both
        // marker families reject here, before any routing, so no direction or masked-card
        // variant can re-route the row into an ordinary income/expense (plan groups 10-12,
        // user ruling 2026-12-03).
        if ((qianbaoTxType || refundTypePrefix?.let(::isQianbaoTxType) == true) &&
            (carriesRefundMarker || statusTokenRaw == WechatSourceTokens.RETURNED_TRANSFER_STATUS)
        ) {
            return WechatRowResult.Rejected(
                ordinal,
                listOf(WechatDiagnostics.conflictingSourceFacts(inputRef, ordinal)),
            )
        }
        // The suffix and successful status prove a refund arrival, not a relationship to an
        // original transaction. The amount comes from its own cell, not the status text.
        if (refundTypePrefix != null && directionMapped == "in" && WechatSourceTokens.isSuccessfulRefundStatus(statusTokenRaw)) {
            val occurredAt =
                parseTime(row.getCell(0))
                    ?: return WechatRowResult.Rejected(ordinal, listOf(WechatDiagnostics.fieldTimeInvalid(inputRef, ordinal)))
            val amount =
                parseAmount(row.getCell(5))
                    ?: return WechatRowResult.Rejected(ordinal, listOf(WechatDiagnostics.fieldAmountInvalid(inputRef, ordinal)))
            val statusAmount = WechatSourceTokens.refundStatusAmount(statusTokenRaw)
            if (statusAmount != null &&
                BigDecimal(statusAmount).compareTo(BigDecimal.valueOf(amount.minor, amount.precision)) != 0
            ) {
                return WechatRowResult.Rejected(ordinal, listOf(WechatDiagnostics.conflictingSourceFacts(inputRef, ordinal)))
            }
            if (amount.minor == 0L) {
                return noFundsRow(ordinal, ImportRecordKind.ORDINARY_FLOW_SOURCE, amount, occurredAt, "in", WechatSourceTokens.FUNDING_RULE_ZERO_AMOUNT, readableFields)
            }
            val reviewFlags =
                buildList {
                    add(WechatSourceTokens.REVIEW_FLAG_REFUND_INBOUND)
                    if (refundTypePrefix in WechatSourceTokens.REFUND_ORIGINAL_ROLE_PREFIXES) {
                        add(WechatSourceTokens.REVIEW_FLAG_REFUND_ORIGINAL_ROLE_PENDING)
                    }
                }.joinToString(",")
            return WechatRowResult.Accepted(
                ordinal,
                ImportRecordKind.ORDINARY_FLOW_SOURCE,
                ImportSourceFacts(
                    amountMinor = amount.minor,
                    currencyCode = WechatSourceTokens.CURRENCY_CNY,
                    currencyPrecision = amount.precision,
                    occurredAt = occurredAt,
                    directionToken = "in",
                    statusToken = IMPORT_REFUND_SETTLED_STATUS_TOKEN,
                    fundingState = ImportFundingState.SETTLED,
                    fundingRuleId = WechatSourceTokens.FUNDING_RULE_REFUND_INCOME,
                    fundingRuleVersion = 1,
                ),
                // A generic refund source is never confirmable without an authorized refund route.
                ImportCompleteness.VALID_INCOMPLETE,
                emptyList(),
                reviewFlags = reviewFlags,
                readableFields = readableFields,
            )
        }
        // Judgment order 1 (D-372 batch 2b): an ORIGINAL expense row that merely reports a later
        // refund keeps its own row and lands as an ordinary expense with a review flag. The
        // original-expense family covers the accepted ordinary types and the registered
        // red-packet types (plan group 21); every other refund row is still the refund-income
        // family and rejects fail-closed.
        val originalExpenseWithRefund =
            carriesRefundMarker &&
                directionMapped == "out" &&
                (
                    typeToken in WechatSourceTokens.ACCEPTED_TX_TYPES ||
                        typeToken in WechatSourceTokens.RED_PACKET_TX_TYPES
                )
        if (carriesRefundMarker && !originalExpenseWithRefund) {
            return WechatRowResult.Rejected(ordinal, listOf(WechatDiagnostics.refundUnsupported(inputRef, ordinal)))
        }
        // D-372 batch 2b: an outgoing transfer whose counterparty later returned the money is the
        // original transfer event, still a transfer whose leg is unknown — never a refund income
        // row. The status text is not settled, so it is resolved like a refund-marked original
        // expense: the row keeps its own record and lands pending_confirmation with a review flag.
        // The 零钱通 family is excluded: it has no external counterparty and already rejected above.
        val returnedTransferOriginal =
            typeToken in WechatSourceTokens.TRANSFER_MISSING_LEG_TX_TYPES &&
                directionMapped == "out" &&
                statusTokenRaw == WechatSourceTokens.RETURNED_TRANSFER_STATUS
        val transferFeeTxType = typeToken in WechatSourceTokens.TRANSFER_FEE_TX_TYPES
        if (transferFeeTxType && directionMapped == "in") {
            return WechatRowResult.Rejected(
                ordinal,
                listOf(WechatDiagnostics.conflictingSourceFacts(inputRef, ordinal)),
            )
        }
        val statusMapped = statusTokenRaw in WechatSourceTokens.SETTLED_STATUS_TOKENS
        val missingTransferLeg = typeToken in WechatSourceTokens.TRANSFER_MISSING_LEG_TX_TYPES
        val settledMissingTransferLeg = missingTransferLeg && statusMapped && directionMapped != null
        val unknownSettledType =
            typeToken.isNotBlank() &&
                typeToken !in WechatSourceTokens.ACCEPTED_TX_TYPES &&
                !transferFeeTxType &&
                !typeToken.startsWith("转入零钱通-来自") &&
                statusMapped &&
                directionMapped != null
        val recordKind =
            when {
                originalExpenseWithRefund -> ImportRecordKind.ORDINARY_FLOW_SOURCE
                transferFeeTxType -> ImportRecordKind.ORDINARY_FLOW_SOURCE
                typeToken in WechatSourceTokens.TRANSFER_SELF_TX_TYPES || qianbaoTxType ->
                    ImportRecordKind.TRANSFER_FLOW_SOURCE
                missingTransferLeg -> ImportRecordKind.TRANSFER_FLOW_SOURCE_MISSING_LEG
                typeToken in WechatSourceTokens.ACCEPTED_TX_TYPES ||
                    typeToken in WechatSourceTokens.RED_PACKET_TX_TYPES ||
                    unknownSettledType -> ImportRecordKind.ORDINARY_FLOW_SOURCE
                else -> return WechatRowResult.Rejected(ordinal, listOf(WechatDiagnostics.unknownToken(inputRef, ordinal)))
            }
        val occurredAt =
            parseTime(row.getCell(0))
                ?: return WechatRowResult.Rejected(ordinal, listOf(WechatDiagnostics.fieldTimeInvalid(inputRef, ordinal)))
        val amount =
            parseAmount(row.getCell(5))
                ?: return WechatRowResult.Rejected(ordinal, listOf(WechatDiagnostics.fieldAmountInvalid(inputRef, ordinal)))
        // The type owns the direction of a known self-transfer leg (零钱提现/零钱充值 and the
        // 零钱通 family); keep the raw direction solely as a cross-check. Their fee (手续费) rows
        // carry a neutral "/" in the direction column, so the token is the direction source there.
        val tokenDirection = expectedSelfTransferDirection(typeToken)
        val effectiveDirection = if (transferFeeTxType) "out" else tokenDirection ?: directionMapped
        val sourceDirection = effectiveDirection ?: directionRaw.takeUnless { it.isBlank() || it == "in" || it == "out" } ?: "unresolved_direction"
        // Self-transfer direction matrix check (spec section 2.2; D-372 batch 2b extends the same
        // matrix with the 零钱通 family: the type token text states the direction).
        if (recordKind == ImportRecordKind.TRANSFER_FLOW_SOURCE &&
            directionMapped != null &&
            tokenDirection != null &&
            directionMapped != tokenDirection
        ) {
            return WechatRowResult.Rejected(
                ordinal,
                listOf(WechatDiagnostics.conflictingSourceFacts(inputRef, ordinal)),
            )
        }
        val noFundsRule =
            when {
                amount.minor == 0L -> WechatSourceTokens.FUNDING_RULE_ZERO_AMOUNT
                statusTokenRaw == WechatSourceTokens.STATUS_CLOSED && textOf(row.getCell(6)).let { it.isBlank() || it.trim() == "/" } -> WechatSourceTokens.FUNDING_RULE_CLOSED_NO_FUNDS
                else -> null
            }
        if (noFundsRule != null) return noFundsRow(ordinal, recordKind, amount, occurredAt, sourceDirection, noFundsRule, readableFields)
        val diagnostics = mutableListOf<WechatDiagnostic>()
        if (effectiveDirection == null) {
            diagnostics += WechatDiagnostics.requiredFactUnresolved(inputRef, ordinal, WechatSourceTokens.FIELD_ROLE_DIRECTION)
        }
        // A refund-marked ORIGINAL expense or a returned-transfer original is already settled: its
        // status text describes the later return of money that did move, so the status slot is
        // resolved without claiming a settled token (the raw text stays on the facts). Every other
        // unmapped status keeps the unresolved diagnostic.
        val settled = statusMapped || originalExpenseWithRefund || returnedTransferOriginal
        if (!settled) {
            diagnostics +=
                WechatDiagnostics.requiredFactUnresolved(
                    inputRef,
                    ordinal,
                    WechatSourceTokens.FIELD_ROLE_STATUS,
                )
        }
        val completeness = if (diagnostics.isEmpty()) ImportCompleteness.VALID_COMPLETE else ImportCompleteness.VALID_INCOMPLETE
        val status =
            when {
                statusMapped -> WechatSourceTokens.STATUS_SETTLED
                originalExpenseWithRefund || returnedTransferOriginal -> statusTokenRaw
                statusTokenRaw in IMPORT_ROUTE_SETTLED_STATUS_TOKENS || statusTokenRaw == IMPORT_REFUND_SETTLED_STATUS_TOKEN -> null
                else -> statusTokenRaw.ifEmpty { null }
            }
        val facts =
            ImportSourceFacts(
                amountMinor = amount.minor,
                currencyCode = WechatSourceTokens.CURRENCY_CNY,
                currencyPrecision = amount.precision,
                occurredAt = occurredAt,
                directionToken = sourceDirection,
                statusToken = status,
                fundingState = if (settled) ImportFundingState.SETTLED else ImportFundingState.UNRESOLVED,
                fundingRuleId =
                    when {
                        settledMissingTransferLeg -> IMPORT_FUNDING_RULE_WECHAT_SETTLED_MISSING_LEG_ORDINARY
                        settled -> IMPORT_FUNDING_RULE_LEGACY_SETTLED
                        else -> WechatSourceTokens.FUNDING_RULE_UNRESOLVED_STATUS
                    },
                fundingRuleVersion = 1,
            )
        val reviewFlags =
            when {
                originalExpenseWithRefund || returnedTransferOriginal -> WechatSourceTokens.REVIEW_FLAG_REFUND_MARKER
                transferFeeTxType -> WechatSourceTokens.REVIEW_FLAG_TRANSFER_FEE
                settledMissingTransferLeg -> WechatSourceTokens.REVIEW_FLAG_MISSING_LEG
                typeToken in WechatSourceTokens.RED_PACKET_TX_TYPES && recordKind == ImportRecordKind.ORDINARY_FLOW_SOURCE ->
                    WechatSourceTokens.REVIEW_FLAG_RED_PACKET
                unknownSettledType && recordKind == ImportRecordKind.ORDINARY_FLOW_SOURCE -> WechatSourceTokens.REVIEW_FLAG_UNRECOGNIZED_TYPE
                else -> null
            }
        return WechatRowResult.Accepted(ordinal, recordKind, facts, completeness, diagnostics, reviewFlags, readableFields)
    }

    private fun noFundsRow(
        ordinal: Int,
        recordKind: ImportRecordKind,
        amount: ParsedAmount,
        occurredAt: String,
        directionToken: String,
        fundingRuleId: String,
        readableFields: ImportReadableFields,
    ): WechatRowResult.Accepted =
        WechatRowResult.Accepted(
            ordinal,
            recordKind,
            ImportSourceFacts(
                amountMinor = amount.minor,
                currencyCode = WechatSourceTokens.CURRENCY_CNY,
                currencyPrecision = amount.precision,
                occurredAt = occurredAt,
                directionToken = directionToken,
                statusToken = WechatSourceTokens.STATUS_NO_FUNDS,
                fundingState = ImportFundingState.NO_FUNDS,
                fundingRuleId = fundingRuleId,
                fundingRuleVersion = 1,
            ),
            ImportCompleteness.VALID_COMPLETE,
            emptyList(),
            readableFields = readableFields,
        )

    /**
     * D-376 batch 1: the five display-only readable texts. Whitespace is trimmed, and a blank
     * cell or the WeChat placeholder `/` normalizes to null. The account link key is the same
     * normalized payment-method text (null when the method is absent).
     */
    private fun readableFieldsOf(
        row: BoundedXlsxReader.Row,
        typeToken: String = textOf(row.getCell(1)),
    ): ImportReadableFields {
        val paymentMethod = normalizedReadableText(textOf(row.getCell(6)))
        val rawItem = normalizedReadableText(textOf(row.getCell(3)))
        val resolvedItem =
            rawItem ?: when {
                isQianbaoTxType(typeToken) -> "零钱通"
                typeToken == "零钱提现" || typeToken == "零钱充值" -> typeToken
                else -> null
            }
        return ImportReadableFields(
            counterpartyText = normalizedReadableText(textOf(row.getCell(2))),
            itemText = resolvedItem,
            paymentMethodText = paymentMethod,
            remarkText = normalizedReadableText(textOf(row.getCell(10))),
            accountLinkKey = paymentMethod,
        )
    }

    private fun normalizedReadableText(raw: String): String? = raw.trim().takeUnless { it.isEmpty() || it == "/" }

    /**
     * The expected direction of one self-transfer type token, or null when the token makes no
     * direction claim. `转入零钱通-来自零钱` moves funds out of 零钱; the 零钱通 outflow form moves
     * funds into 零钱; the 招商银行 form moves funds out of the bank card. The bank variant matches
     * by prefix so a differently masked card still routes — the digits are never read.
     */
    private fun expectedSelfTransferDirection(typeToken: String): String? =
        when {
            typeToken == "零钱提现" -> "out"
            typeToken == "零钱充值" -> "in"
            typeToken == "转入零钱通-来自零钱" -> "out"
            typeToken == "零钱通转出-到零钱" -> "in"
            typeToken.startsWith(WechatSourceTokens.TRANSFER_QIANBAO_BANK_PREFIX) -> "out"
            else -> null
        }

    /** The 零钱通 type family: the two frozen tokens plus any 招商银行 masked-card variant. */
    private fun isQianbaoTxType(typeToken: String): Boolean =
        typeToken in WechatSourceTokens.TRANSFER_QIANBAO_TX_TYPES ||
            typeToken.startsWith(WechatSourceTokens.TRANSFER_QIANBAO_BANK_PREFIX)

    private data class ParsedAmount(
        val minor: Long,
        val precision: Int,
    )

    // Amount: NUMERIC cell, cached raw decimal text only. Precision = fractional digit
    // count of the exact cell text; negative values are out of the frozen domain.
    private fun parseAmount(cell: BoundedXlsxReader.Cell?): ParsedAmount? {
        if (cell == null || cell.type != BoundedXlsxReader.CellType.NUMERIC) return null
        return parseAmountText(rawTextOf(cell))
    }

    private fun parseAmountText(raw: String): ParsedAmount? {
        if (raw.isEmpty() || !AMOUNT_DECIMAL.matches(raw)) return null
        val precision = if (raw.contains('.')) raw.length - raw.indexOf('.') - 1 else 0
        val minor =
            try {
                BigDecimal(raw).movePointRight(precision).longValueExact()
            } catch (failure: ArithmeticException) {
                return null
            } catch (failure: NumberFormatException) {
                return null
            }
        return ParsedAmount(minor, precision)
    }

    // Time: NUMERIC cell (excel datetime serial), exact BigDecimal conversion at second
    // resolution, frozen +08:00 offset. No Clock, no timezone read from the file.
    private fun parseTime(cell: BoundedXlsxReader.Cell?): String? {
        if (cell == null || cell.type != BoundedXlsxReader.CellType.NUMERIC) return null
        return excelSerialToIso(rawTextOf(cell))
    }

    private fun excelSerialToIso(raw: String): String? {
        val serial =
            try {
                BigDecimal(raw.trim())
            } catch (failure: NumberFormatException) {
                return null
            }
        if (serial.signum() < 0 || serial >= MAX_EXCEL_SERIAL) return null
        val totalSeconds =
            try {
                serial.multiply(SECONDS_PER_DAY).setScale(0, RoundingMode.HALF_UP).toBigInteger()
            } catch (failure: ArithmeticException) {
                return null
            }
        val days = totalSeconds.divide(SECONDS_PER_DAY_BIG)
        val secondsOfDay = totalSeconds.mod(SECONDS_PER_DAY_BIG).toLong()
        val date =
            try {
                EXCEL_EPOCH.plusDays(days.toLong())
            } catch (failure: DateTimeException) {
                return null
            } catch (failure: ArithmeticException) {
                return null
            }
        val time = LocalTime.ofSecondOfDay(secondsOfDay)
        val hh = time.hour.toString().padStart(2, '0')
        val mm = time.minute.toString().padStart(2, '0')
        val ss = time.second.toString().padStart(2, '0')
        return "${date}T$hh:$mm:$ss${WechatSourceTokens.UTC_OFFSET}"
    }

    // STRING cells read via the shared string table (or the inline/formula-cached string);
    // every other type via the raw cached value text. Per D-376, display-only columns 2/3/6/10
    // are extracted into ImportReadableFields (never into ImportSourceFacts or diagnostics),
    // and column 10's strict `服务费¥X.YY` pattern on settled 零钱提现 rows feeds the controlled
    // derived fee amount; columns 8/9 are never materialized.

    private fun textOf(cell: BoundedXlsxReader.Cell?): String =
        when {
            cell == null -> ""
            cell.type == BoundedXlsxReader.CellType.STRING -> cell.string ?: ""
            else -> rawTextOf(cell)
        }

    private fun rawTextOf(cell: BoundedXlsxReader.Cell): String = cell.rawValue ?: ""

    // Reader open failures: the bounded reader's inflate-ratio guard triggers with the
    // frozen `Zip bomb detected!` IOException marker (POI ZipSecureFile default mirror),
    // mapped to INPUT_UNSAFE_OR_OVER_LIMIT with container scope; every other container or
    // structure failure maps to INPUT_DECODE_FAILED. The cause chain is walked so wrapper
    // exceptions do not change the classification.
    private fun classifiedOpenFailure(
        inputRef: String,
        failure: Exception,
    ): WechatBatchResult {
        var current: Throwable? = failure
        while (current != null) {
            if (current is IOException) {
                val message = current.message ?: ""
                if (message.contains("zip bomb", ignoreCase = true)) {
                    return rejected(WechatDiagnostics.unsafeOrOverLimitContainer(inputRef))
                }
            }
            current = current.cause
        }
        return rejected(WechatDiagnostics.decodeFailed(inputRef))
    }

    private fun rejected(diagnostic: WechatDiagnostic): WechatBatchResult = WechatBatchResult(WechatBatchOutcome.REJECTED, emptyList(), diagnostic)

    private fun isOle2Container(bytes: ByteArray): Boolean =
        bytes.size >= 8 &&
            bytes[0] == 0xD0.toByte() &&
            bytes[1] == 0xCF.toByte() &&
            bytes[2] == 0x11.toByte() &&
            bytes[3] == 0xE0.toByte() &&
            bytes[4] == 0xA1.toByte() &&
            bytes[5] == 0xB1.toByte() &&
            bytes[6] == 0x1A.toByte() &&
            bytes[7] == 0xE1.toByte()

    private fun looksLikeZipContainer(bytes: ByteArray): Boolean =
        bytes.size >= 4 &&
            bytes[0] == 'P'.code.toByte() &&
            bytes[1] == 'K'.code.toByte() &&
            (
                (bytes[2] == 3.toByte() && bytes[3] == 4.toByte()) ||
                    (bytes[2] == 5.toByte() && bytes[3] == 6.toByte()) ||
                    (bytes[2] == 7.toByte() && bytes[3] == 8.toByte())
            )

    private val AMOUNT_DECIMAL = Regex("\\d+(\\.\\d+)?")

    private val EXCEL_EPOCH: LocalDate = LocalDate.of(1899, 12, 30)
    private val SECONDS_PER_DAY = BigDecimal("86400")
    private val SECONDS_PER_DAY_BIG = BigInteger.valueOf(86400)
    private val MAX_EXCEL_SERIAL = BigDecimal("2958466") // 9999-12-31 in the Excel epoch
}
