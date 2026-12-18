package com.unifiedledger.application.import.alipay

import com.unifiedledger.application.IMPORT_FUNDING_RULE_LEGACY_SETTLED
import com.unifiedledger.application.IMPORT_ROUTE_SETTLED_STATUS_TOKENS
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportPaymentProfile
import com.unifiedledger.application.ImportPaymentVariant
import com.unifiedledger.application.ImportReadableFields
import com.unifiedledger.application.ImportRecordKind
import com.unifiedledger.application.ImportSourceFacts
import java.math.BigDecimal
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.time.DateTimeException
import java.time.LocalDateTime

/**
 * P4-05 Alipay CSV parser (frozen spec sections 2-4).
 *
 * Deterministic pure function over an in-memory byte stream: no file/network I/O, no
 * Clock, no randomness, no path dependencies. Input = csv bytes + opaque synthetic
 * input ref; output = per-row Accepted(facts)/Rejected(diagnostic) results plus the
 * batch outcome. Decoding is strict UTF-8 first with a GB18030 fallback; the header is
 * frozen at 0-based line 23 with a byte-exact 13-field match (no line scanning, no
 * drift tolerance). The metadata area (lines 0-22) is never read. Money is derived
 * only from the exact decimal text of the amount field (never through binary floating
 * point). Container/input/structure diagnostics reuse the D-097:1459 codes;
 * SPINE_ALIPAY_* are the three provider-specific codes.
 */
object AlipayCsvParser {
    fun parse(
        inputRef: String,
        bytes: ByteArray,
    ): AlipayBatchResult {
        bytePrecheck(inputRef, bytes)?.let { return rejected(it) }
        val text = decode(bytes) ?: return rejected(AlipayDiagnostics.decodeFailed(inputRef))
        val lines = text.split("\n")
        val physicalLineCount = lines.size - if (text.endsWith("\n")) 1 else 0
        if (physicalLineCount <= AlipaySourceTokens.HEADER_ROW_INDEX) {
            return rejected(AlipayDiagnostics.structureMismatchHeader(inputRef))
        }
        headerViolation(inputRef, lines[AlipaySourceTokens.HEADER_ROW_INDEX])?.let { return rejected(it) }
        if (physicalLineCount - AlipaySourceTokens.FIRST_DATA_ROW_INDEX > AlipaySourceTokens.MAX_DATA_ROWS) {
            return rejected(AlipayDiagnostics.unsafeOrOverLimit(inputRef))
        }
        val rows = mutableListOf<AlipayRowResult>()
        for (lineIndex in AlipaySourceTokens.FIRST_DATA_ROW_INDEX until lines.size) {
            val ordinal = lineIndex - AlipaySourceTokens.FIRST_DATA_ROW_INDEX
            val line = lines[lineIndex]
            if (line.replace("\r", "").isEmpty()) continue // fully empty row / EOF blank: no record, no renumbering
            if (line.contains('\r')) {
                rows +=
                    AlipayRowResult.Rejected(
                        ordinal,
                        listOf(AlipayDiagnostics.structureMismatchRecord(inputRef, ordinal)),
                    )
                continue
            }
            rows += parseDataRow(inputRef, ordinal, line)
        }
        val diagnostics = rows.flatMap { it.diagnostics }
        val outcome = if (diagnostics.isEmpty()) AlipayBatchOutcome.COMPLETE else AlipayBatchOutcome.PARTIAL
        return AlipayBatchResult(outcome, rows, null)
    }

    // Frozen byte pre-check order (spec section 2.1): empty, over-limit, PK zip, OLE2.
    // Encrypted-zip unpacking and the password channel belong to the platform adapter
    // layer; the parser never opens containers.
    private fun bytePrecheck(
        inputRef: String,
        bytes: ByteArray,
    ): AlipayDiagnostic? {
        if (bytes.isEmpty()) return AlipayDiagnostics.decodeFailed(inputRef)
        if (bytes.size > AlipaySourceTokens.MAX_INPUT_BYTES) return AlipayDiagnostics.unsafeOrOverLimit(inputRef)
        if (isZipContainer(bytes) || isOle2Container(bytes)) return AlipayDiagnostics.unsupportedInput(inputRef)
        return null
    }

    // Frozen decode order (spec section 2.1): strict UTF-8 first, GB18030 fallback.
    // No BOM tolerance: a U+FEFF prefix simply fails the byte-exact header match.
    private fun decode(bytes: ByteArray): String? {
        strictDecode(Charsets.UTF_8, bytes)?.let { return it }
        return strictDecode(GB18030, bytes)
    }

    private fun strictDecode(
        charset: Charset,
        bytes: ByteArray,
    ): String? =
        try {
            charset
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (failure: CharacterCodingException) {
            null
        }

    // Header: frozen 0-based line 23, exactly 13 comma-separated fields (12 frozen
    // tokens in fixed order + empty trailing-comma field), byte-exact. No line-number
    // scanning and no drift tolerance (D-099:1536).
    private fun headerViolation(
        inputRef: String,
        headerLine: String,
    ): AlipayDiagnostic? {
        if (headerLine.contains('\r')) return AlipayDiagnostics.structureMismatchHeader(inputRef)
        val fields = headerLine.split(",")
        if (fields.size != AlipaySourceTokens.FIELD_COUNT) return AlipayDiagnostics.structureMismatchHeader(inputRef)
        if (fields.last().isNotEmpty()) return AlipayDiagnostics.structureMismatchHeader(inputRef)
        AlipaySourceTokens.HEADER_TOKENS.forEachIndexed { index, token ->
            if (fields[index] != token) return AlipayDiagnostics.structureMismatchHeader(inputRef)
        }
        return null
    }

    // Judgment order (D-372 batch 3 amends the frozen D-107 order): (1) refund marker,
    // (2) 投资理财 routing, (3) the 信用借还 credit family, (4) the two pending-review
    // categories (账户存取/亲友代付), (5) every other category as an ordinary flow whose payment
    // composition is identified before the status/funding gate. Structure, amount and time
    // errors still hard-reject; only business routing is relaxed.
    private fun parseDataRow(
        inputRef: String,
        ordinal: Int,
        line: String,
    ): AlipayRowResult {
        // D-376 batch 1: attach the display-only readable texts to every accepted row. A rejected
        // row carries no carrier; the wrapper only copies an Already-Accepted result (never facts,
        // never a diagnostic), so the content fingerprint and dedup are unchanged.
        val routed = routeDataRow(inputRef, ordinal, line)
        if (routed !is AlipayRowResult.Accepted) return routed
        return routed.copy(readableFields = readableFieldsFor(line.split(",")))
    }

    private fun routeDataRow(
        inputRef: String,
        ordinal: Int,
        line: String,
    ): AlipayRowResult {
        val fields = line.split(",")
        if (fields.size != AlipaySourceTokens.FIELD_COUNT || fields.last().isNotEmpty() || !tabShapeValid(fields)) {
            return AlipayRowResult.Rejected(
                ordinal,
                listOf(AlipayDiagnostics.structureMismatchRecord(inputRef, ordinal)),
            )
        }
        val typeToken = fields[1]
        val statusRaw = fields[8]
        // These families do not prove a self-funded leg, even if their status mentions a refund.
        if (typeToken in AlipaySourceTokens.PENDING_REVIEW_TX_TYPES) {
            return parsePendingReviewRow(inputRef, ordinal, fields, statusRaw, typeToken)
        }
        // Refund marker in category or status (reads columns 5/7/8).
        if (typeToken.contains(AlipaySourceTokens.REFUND_MARKER) ||
            statusRaw.contains(AlipaySourceTokens.REFUND_MARKER)
        ) {
            return parseRefundRow(inputRef, ordinal, fields, statusRaw)
        }
        // Judgment order 2: 投资理财 -> 余额宝 transfer routing branch (RL-04, frozen;
        // never reads column 7).
        if (typeToken == AlipaySourceTokens.INVESTMENT_CATEGORY) {
            return parseInvestmentRow(inputRef, ordinal, fields, statusRaw)
        }
        // Judgment order 3: 信用借还 credit family (P4-06): family membership = category
        // 信用借还 + column 5 不计收支; leg composition and status steer the in-family gates.
        if (typeToken == AlipaySourceTokens.CREDIT_TX_TYPE) {
            return parseCreditBorrowRepayRow(inputRef, ordinal, fields, statusRaw)
        }
        // Every remaining category is an ordinary flow. The payment
        // composition is identified as a whole before any route decision (D-372 batch 3): the
        // known credit family keeps its dedicated gates, a suspected credit leg (known or
        // unknown) is a typed rejection, and an unknown ordinary payment token never rejects the
        // row on its own — it only produces a safe review marker.
        val composition =
            parsePaymentComposition(fields[7])
                ?: return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.unknownPaymentLeg(inputRef, ordinal)))
        if (composition.suspectedCredit) {
            return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.unknownPaymentLeg(inputRef, ordinal)))
        }
        if (composition.creditTokens.isNotEmpty()) {
            // D-372 batch 3: a known credit leg with any unrecognised sibling leg is still a
            // typed rejection — the composition is credit-bearing and cannot be proven.
            if (composition.unknownLegCount > 0) {
                return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.unknownPaymentLeg(inputRef, ordinal)))
            }
            when (AlipaySourceTokens.DIRECTION_TOKEN_MAP[fields[5]]) {
                "in" -> return AlipayRowResult.Rejected(
                    ordinal,
                    listOf(AlipayDiagnostics.creditIncomeUnsupported(inputRef, ordinal)),
                )
                "out" -> {
                    if (composition.assetTokens.isNotEmpty()) {
                        // Judgment order 6d (D-108 section 3.1): exactly one asset leg +
                        // one credit leg; any other mixed composition is a typed
                        // rejection (fail-closed, zero writes).
                        if (composition.assetTokens.size > 1 || composition.creditTokens.size > 1) {
                            return AlipayRowResult.Rejected(
                                ordinal,
                                listOf(AlipayDiagnostics.mixedPaymentUnsupported(inputRef, ordinal)),
                            )
                        }
                        return parseMixedPaymentRow(inputRef, ordinal, fields, statusRaw, composition)
                    }
                    // Judgment order 6e (D-108 section 3.1): exactly one credit leg;
                    // more than one distinct credit token is a typed rejection.
                    if (composition.creditTokens.size > 1) {
                        return AlipayRowResult.Rejected(
                            ordinal,
                            listOf(AlipayDiagnostics.mixedPaymentUnsupported(inputRef, ordinal)),
                        )
                    }
                    return parseCreditExpenseRow(inputRef, ordinal, fields, statusRaw, composition)
                }
                // Unmapped direction (不计收支 or any other token): a pure credit composition
                // cannot fall back to an ordinary flow with no payment profile (that would
                // fabricate an asset funding leg). It stays held with a safe token and an
                // explicit unproven-credit marker; every other composition keeps the ordinary
                // path.
                else -> return parseUnprovenCreditCompositionRow(inputRef, ordinal, fields, statusRaw)
            }
        }
        return parseOrdinaryRow(inputRef, ordinal, fields, statusRaw, composition)
    }

    // D-372 batch 3 quality gate: a known credit leg whose direction is missing or neutral is not
    // an ordinary asset flow. It is a held (H) ordinary-kind candidate with the safe non-settlement
    // token and review marker; confirmation needs a repair route, and no route can claim the
    // missing credit shape because the marker and funding state keep it unproven.
    private fun parseUnprovenCreditCompositionRow(
        inputRef: String,
        ordinal: Int,
        fields: List<String>,
        statusRaw: String,
    ): AlipayRowResult {
        val occurredAt =
            parseTime(fields[0])
                ?: return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.fieldTimeInvalid(inputRef, ordinal)))
        val amountMinor =
            parseAmount(fields[6])
                ?: return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.fieldAmountInvalid(inputRef, ordinal)))
        val directionRaw = fields[5]
        val directionMapped = AlipaySourceTokens.DIRECTION_TOKEN_MAP[directionRaw]
        val base = fundingDecision(statusRaw, fields[7], amountMinor, directionMapped)
        // A genuinely unfunded row (closed without a payment method, zero amount, failed
        // repayment) keeps its no-funds verdict; every other unproven credit composition is held.
        val decision =
            if (base.fundingState == ImportFundingState.NO_FUNDS) {
                base
            } else {
                FundingDecision(
                    statusToken = AlipaySourceTokens.STATUS_PENDING_REVIEW,
                    fundingState = ImportFundingState.UNRESOLVED,
                    fundingRuleId = AlipaySourceTokens.FUNDING_RULE_PENDING_REVIEW,
                    resolved = base.resolved,
                )
            }
        val diagnostics =
            if (directionMapped == null) {
                listOf(AlipayDiagnostics.requiredFactUnresolved(inputRef, ordinal, AlipaySourceTokens.FIELD_ROLE_DIRECTION))
            } else {
                emptyList()
            }
        return AlipayRowResult.Accepted(
            ordinal,
            ImportRecordKind.ORDINARY_FLOW_SOURCE,
            factsFor(amountMinor, occurredAt, persistedDirectionToken(directionMapped, directionRaw), decision),
            if (diagnostics.isEmpty()) ImportCompleteness.VALID_COMPLETE else ImportCompleteness.VALID_INCOMPLETE,
            diagnostics,
            reviewFlags = AlipaySourceTokens.REVIEW_FLAG_CREDIT_LEG_UNPROVEN.takeIf { decision.fundingState != ImportFundingState.NO_FUNDS },
        )
    }

    // D-372 batch 3: the ordinary flow's status/funding gate. The returned decision is the
    // single place a persisted status token is chosen, so a suspended row can never expose a
    // raw positive column value to the route settlement guard.
    private data class FundingDecision(
        val statusToken: String?,
        val fundingState: ImportFundingState,
        val fundingRuleId: String,
        /** True when the status fact itself is resolved (no status diagnostic). */
        val resolved: Boolean,
    )

    private fun fundingDecision(
        statusRaw: String,
        paymentMethodRaw: String,
        amountMinor: Long,
        directionToken: String?,
    ): FundingDecision =
        when {
            amountMinor == 0L ->
                FundingDecision(AlipaySourceTokens.STATUS_NO_FUNDS, ImportFundingState.NO_FUNDS, AlipaySourceTokens.FUNDING_RULE_ZERO_AMOUNT, true)
            statusRaw == AlipaySourceTokens.STATUS_TRANSACTION_SUCCESS ->
                FundingDecision(AlipaySourceTokens.STATUS_SETTLED, ImportFundingState.SETTLED, IMPORT_FUNDING_RULE_LEGACY_SETTLED, true)
            statusRaw == AlipaySourceTokens.STATUS_PAID ->
                FundingDecision(AlipaySourceTokens.STATUS_SETTLED, ImportFundingState.SETTLED, IMPORT_FUNDING_RULE_LEGACY_SETTLED, true)
            // 等待确认收货 only proves a settled payment for a recognized outbound ordinary
            // purchase; on an inbound or neutral row the token says nothing about money arriving.
            statusRaw == AlipaySourceTokens.STATUS_AWAITING_RECEIPT && directionToken == "out" ->
                FundingDecision(AlipaySourceTokens.STATUS_SETTLED, ImportFundingState.SETTLED, IMPORT_FUNDING_RULE_LEGACY_SETTLED, true)
            statusRaw == AlipaySourceTokens.STATUS_REPAYMENT_FAILED ->
                FundingDecision(AlipaySourceTokens.STATUS_NO_FUNDS, ImportFundingState.NO_FUNDS, AlipaySourceTokens.FUNDING_RULE_REPAYMENT_FAILED, true)
            statusRaw == AlipaySourceTokens.STATUS_CLOSED ->
                if (paymentMethodRaw.isEmpty()) {
                    FundingDecision(AlipaySourceTokens.STATUS_NO_FUNDS, ImportFundingState.NO_FUNDS, AlipaySourceTokens.FUNDING_RULE_CLOSED_NO_FUNDS, true)
                } else {
                    FundingDecision(AlipaySourceTokens.STATUS_PENDING_REVIEW, ImportFundingState.UNRESOLVED, AlipaySourceTokens.FUNDING_RULE_PENDING_REVIEW, true)
                }
            statusRaw == AlipaySourceTokens.STATUS_PROXY_PAID ->
                FundingDecision(AlipaySourceTokens.STATUS_PENDING_REVIEW, ImportFundingState.UNRESOLVED, AlipaySourceTokens.FUNDING_RULE_PENDING_REVIEW, true)
            else ->
                FundingDecision(safeUnresolvedStatusToken(statusRaw), ImportFundingState.UNRESOLVED, AlipaySourceTokens.FUNDING_RULE_PENDING_REVIEW, false)
        }

    /** The only direction token a parser branch may persist for a non-internal direction. */
    private fun persistedDirectionToken(
        directionMapped: String?,
        directionRaw: String,
    ): String =
        when {
            directionMapped != null -> directionMapped
            directionRaw.isBlank() ||
                directionRaw == "in" ||
                directionRaw == "out" ||
                directionRaw == "settled" ->
                AlipaySourceTokens.DIRECTION_UNRESOLVED
            else -> directionRaw
        }

    /**
     * D-372 batch 3 (B3-02): the funding verdict of a v3 credit/mixed/credit-refund branch. The
     * family's own success token keeps the family's settled status value; a zero amount is no-funds
     * in every family (the variant/source kind is preserved by the caller); a closed row without a
     * payment leg is no-funds, and every other closed/unknown token stays held with the safe token.
     */
    private fun v3FundingDecision(
        statusRaw: String,
        paymentMethodRaw: String,
        amountMinor: Long,
        successToken: Set<String>,
        settledStatusToken: String,
        settledFundingRuleId: String = IMPORT_FUNDING_RULE_LEGACY_SETTLED,
    ): FundingDecision {
        if (amountMinor == 0L) {
            return FundingDecision(AlipaySourceTokens.STATUS_NO_FUNDS, ImportFundingState.NO_FUNDS, AlipaySourceTokens.FUNDING_RULE_ZERO_AMOUNT, true)
        }
        if (statusRaw in successToken) {
            return FundingDecision(settledStatusToken, ImportFundingState.SETTLED, settledFundingRuleId, true)
        }
        if (statusRaw == AlipaySourceTokens.STATUS_CLOSED && paymentMethodRaw.isEmpty()) {
            return FundingDecision(AlipaySourceTokens.STATUS_NO_FUNDS, ImportFundingState.NO_FUNDS, AlipaySourceTokens.FUNDING_RULE_CLOSED_NO_FUNDS, true)
        }
        if (statusRaw == AlipaySourceTokens.STATUS_REPAYMENT_FAILED) {
            return FundingDecision(AlipaySourceTokens.STATUS_NO_FUNDS, ImportFundingState.NO_FUNDS, AlipaySourceTokens.FUNDING_RULE_REPAYMENT_FAILED, true)
        }
        // A closed-but-funded or unknown status is held with the safe non-settlement token; an
        // unknown status keeps its unresolved diagnostic.
        val known = statusRaw == AlipaySourceTokens.STATUS_CLOSED
        return FundingDecision(AlipaySourceTokens.STATUS_PENDING_REVIEW, ImportFundingState.UNRESOLVED, AlipaySourceTokens.FUNDING_RULE_PENDING_REVIEW, known)
    }

    /** The one fact assembly shared by the batch-3 status-gated ordinary and held rows. */
    private fun factsFor(
        amountMinor: Long,
        occurredAt: String,
        directionToken: String,
        decision: FundingDecision,
    ): ImportSourceFacts =
        ImportSourceFacts(
            amountMinor = amountMinor,
            currencyCode = AlipaySourceTokens.CURRENCY_CNY,
            currencyPrecision = AlipaySourceTokens.AMOUNT_PRECISION,
            occurredAt = occurredAt,
            directionToken = directionToken,
            statusToken = decision.statusToken,
            fundingState = decision.fundingState,
            fundingRuleId = decision.fundingRuleId,
            fundingRuleVersion = 1,
        )

    // A raw status token that the global route guard treats as settlement proof must never be
    // relayed from a row whose funds are not proven: replace it with the safe token. Every other
    // raw token stays (an unresolved status is a source fact) and the status diagnostic demotes
    // the row to VALID_INCOMPLETE.
    private fun safeUnresolvedStatusToken(statusRaw: String): String? =
        when {
            statusRaw.isEmpty() -> null
            statusRaw == "settled" || statusRaw == "refund_settled" -> AlipaySourceTokens.STATUS_PENDING_REVIEW
            statusRaw in IMPORT_ROUTE_SETTLED_STATUS_TOKENS -> AlipaySourceTokens.STATUS_PENDING_REVIEW
            else -> statusRaw
        }

    // D-372 batch 3: an ordinary row. The status/funding gate decides the funding state; the
    // payment composition contributes review markers (and can force pending review) but never
    // changes the row's business direction or its facts.
    private fun parseOrdinaryRow(
        inputRef: String,
        ordinal: Int,
        fields: List<String>,
        statusRaw: String,
        composition: PaymentComposition,
    ): AlipayRowResult {
        val occurredAt =
            parseTime(fields[0])
                ?: return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.fieldTimeInvalid(inputRef, ordinal)))
        val amountMinor =
            parseAmount(fields[6])
                ?: return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.fieldAmountInvalid(inputRef, ordinal)))
        val directionRaw = fields[5]
        val directionMapped = AlipaySourceTokens.DIRECTION_TOKEN_MAP[directionRaw]
        val reviewFlags = mutableListOf<String>()
        var decision = fundingDecision(statusRaw, fields[7], amountMinor, directionMapped)
        // D-372 batch 3: a composition with one recognized asset leg plus ANY unrecognised leg,
        // or more than one unrecognised leg, is not provably one funding leg. An unknown token is
        // never assumed to be a non-funding qualifier; the row stays pending review. A no-funds
        // decision wins over the ambiguity (the row moved no money at all).
        val ambiguousComposition =
            composition.assetTokens.size > 1 ||
                composition.unknownLegCount > 1 ||
                (composition.unknownLegCount > 0 && composition.assetTokens.isNotEmpty()) ||
                (composition.assetTokens.isNotEmpty() && composition.creditTokens.isNotEmpty())
        if (ambiguousComposition && decision.fundingState != ImportFundingState.NO_FUNDS) {
            decision =
                FundingDecision(
                    statusToken = AlipaySourceTokens.STATUS_PENDING_REVIEW,
                    fundingState = ImportFundingState.UNRESOLVED,
                    fundingRuleId = AlipaySourceTokens.FUNDING_RULE_PENDING_REVIEW,
                    // Keep the status resolution verdict: an unknown status must still carry its
                    // pending diagnostic and never be relabelled complete by the composition gate.
                    resolved = decision.resolved,
                )
            reviewFlags += AlipaySourceTokens.REVIEW_FLAG_MULTIPLE_FUNDING_LEGS
        }
        if (composition.unknownLegCount > 0) {
            reviewFlags += AlipaySourceTokens.REVIEW_FLAG_UNKNOWN_PAYMENT_METHOD
        }
        if (decision.fundingState == ImportFundingState.SETTLED &&
            directionMapped != null &&
            fields[1] !in AlipaySourceTokens.ORDINARY_CATEGORY_WITH_KNOWN_ROUTE
        ) {
            reviewFlags += AlipaySourceTokens.REVIEW_FLAG_UNRECOGNIZED_TYPE
        }
        val diagnostics = mutableListOf<AlipayDiagnostic>()
        if (directionMapped == null) {
            diagnostics +=
                AlipayDiagnostics.requiredFactUnresolved(
                    inputRef,
                    ordinal,
                    AlipaySourceTokens.FIELD_ROLE_DIRECTION,
                )
        }
        if (!decision.resolved) {
            diagnostics +=
                AlipayDiagnostics.requiredFactUnresolved(
                    inputRef,
                    ordinal,
                    AlipaySourceTokens.FIELD_ROLE_STATUS,
                )
        }
        val completeness = if (diagnostics.isEmpty()) ImportCompleteness.VALID_COMPLETE else ImportCompleteness.VALID_INCOMPLETE
        val facts =
            factsFor(
                amountMinor,
                occurredAt,
                persistedDirectionToken(directionMapped, directionRaw),
                decision,
            )
        return AlipayRowResult.Accepted(
            ordinal,
            ImportRecordKind.ORDINARY_FLOW_SOURCE,
            facts,
            completeness,
            diagnostics,
            reviewFlags = reviewFlags.joinToString(",").takeIf { it.isNotEmpty() },
        )
    }

    // D-372 batch 3: 账户存取 / 亲友代付 keep their facts but stay pending review. The status
    // gate still recognises a genuinely unfunded row (closed without a payment method, zero
    // amount, failed repayment) as no-funds; every other row is H with a safe non-settlement
    // token. The category token is never a direction or funding claim.
    private fun parsePendingReviewRow(
        inputRef: String,
        ordinal: Int,
        fields: List<String>,
        statusRaw: String,
        typeToken: String,
    ): AlipayRowResult {
        val occurredAt =
            parseTime(fields[0])
                ?: return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.fieldTimeInvalid(inputRef, ordinal)))
        val amountMinor =
            parseAmount(fields[6])
                ?: return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.fieldAmountInvalid(inputRef, ordinal)))
        val directionRaw = fields[5]
        val directionMapped = AlipaySourceTokens.DIRECTION_TOKEN_MAP[directionRaw]
        val base = fundingDecision(statusRaw, fields[7], amountMinor, directionMapped)
        val noFunds = base.fundingState == ImportFundingState.NO_FUNDS
        val decision =
            if (noFunds) {
                base
            } else {
                FundingDecision(
                    statusToken = AlipaySourceTokens.STATUS_PENDING_REVIEW,
                    fundingState = ImportFundingState.UNRESOLVED,
                    fundingRuleId = AlipaySourceTokens.FUNDING_RULE_PENDING_REVIEW,
                    resolved = true,
                )
            }
        val diagnostics = mutableListOf<AlipayDiagnostic>()
        if (directionMapped == null) {
            diagnostics +=
                AlipayDiagnostics.requiredFactUnresolved(
                    inputRef,
                    ordinal,
                    AlipaySourceTokens.FIELD_ROLE_DIRECTION,
                )
        }
        val completeness = if (diagnostics.isEmpty()) ImportCompleteness.VALID_COMPLETE else ImportCompleteness.VALID_INCOMPLETE
        val facts =
            factsFor(
                amountMinor,
                occurredAt,
                persistedDirectionToken(directionMapped, directionRaw),
                decision,
            )
        val flag =
            if (noFunds) {
                null
            } else if (typeToken == AlipaySourceTokens.ACCOUNT_ACCESS_TX_TYPE) {
                AlipaySourceTokens.REVIEW_FLAG_ACCOUNT_ACCESS_UNVERIFIED
            } else {
                AlipaySourceTokens.REVIEW_FLAG_THIRD_PARTY_PAYMENT
            }
        return AlipayRowResult.Accepted(
            ordinal,
            ImportRecordKind.ORDINARY_FLOW_SOURCE,
            facts,
            completeness,
            diagnostics,
            reviewFlags = flag,
        )
    }

    // P4-06 section 2.1: the strict refund-path payment-leg parse. Empty column = no legs; a
    // non-empty column splits on '&', normalizes each leg (frozen bracket stripping) and fails
    // the whole row closed on any non-whitelist token. Kept separate from the batch-3 ordinary
    // composition parser so the refund branch's frozen leg gate is unchanged.
    private data class PaymentLegs(
        val creditTokens: Set<String>,
        val assetTokens: Set<String>,
    )

    private fun parsePaymentLegs(field7: String): PaymentLegs? {
        if (field7.isEmpty()) return PaymentLegs(emptySet(), emptySet())
        val credit = mutableSetOf<String>()
        val asset = mutableSetOf<String>()
        for (rawLeg in field7.split("&")) {
            val normalized = AlipaySourceTokens.normalizePaymentLegToken(rawLeg) ?: return null
            if (normalized in AlipaySourceTokens.CREDIT_LEG_TOKENS) credit += normalized else asset += normalized
        }
        return PaymentLegs(credit, asset)
    }

    /**
     * D-376 batch 1: the five display-only readable texts of one accepted row. Whitespace is
     * trimmed; a blank cell or the Alipay placeholder `/` normalizes to null. [accountLinkKey] is
     * the first normalized asset leg of column 7 when the composition has one; a pure credit
     * composition or a blank column stays null (a credit leg is never an account link key).
     */
    private fun readableFieldsFor(fields: List<String>): ImportReadableFields {
        val paymentMethod = normalizedReadableText(fields[7])
        return ImportReadableFields(
            counterpartyText = normalizedReadableText(fields[2]),
            itemText = normalizedReadableText(fields[4]),
            paymentMethodText = paymentMethod,
            remarkText = normalizedReadableText(fields[11]),
            accountLinkKey = paymentMethod?.let(::firstAssetLegToken),
        )
    }

    private fun normalizedReadableText(raw: String): String? = raw.trim().takeUnless { it.isEmpty() || it == "/" }

    private fun firstAssetLegToken(paymentMethodText: String): String? {
        val legs = parsePaymentLegs(paymentMethodText)
        if (legs != null) return legs.assetTokens.firstOrNull()
        return AlipaySourceTokens.singleBankSavingsCardLinkKey(paymentMethodText)
    }

    // D-372 batch 3: the whole payment composition of an ordinary row. Unlike the strict refund
    // parse, an unrecognised leg does not fail the row here; it becomes either a suspected
    // credit leg (typed rejection) or an anonymous unknown leg that only yields a review marker.
    // A blank leg inside an otherwise valid composition stays a structure failure.
    private data class PaymentComposition(
        val creditTokens: Set<String>,
        val assetTokens: Set<String>,
        val unknownLegCount: Int,
        val suspectedCredit: Boolean,
    )

    private fun parsePaymentComposition(field7: String): PaymentComposition? {
        if (field7.isEmpty()) return PaymentComposition(emptySet(), emptySet(), 0, false)
        val credit = mutableSetOf<String>()
        val asset = mutableSetOf<String>()
        var unknown = 0
        var suspectedCredit = false
        for (rawLeg in field7.split("&")) {
            if (rawLeg.isBlank()) return null
            val stripped = AlipaySourceTokens.strippedPaymentLegToken(rawLeg) ?: return null
            val normalized = AlipaySourceTokens.normalizePaymentLegToken(rawLeg)
            if (normalized == null) {
                // A structurally valid leg whose stripped text is not whitelisted (for example a
                // valid 4-digit mask on an unknown bank) is an UNKNOWN leg, never a rejected row.
                // Suspected credit text still fails closed: no frozen credit shape exists for it.
                if (AlipaySourceTokens.SUSPECTED_CREDIT_LEG_MARKERS.any { stripped.contains(it) }) {
                    suspectedCredit = true
                } else {
                    unknown += 1
                }
            } else if (normalized in AlipaySourceTokens.CREDIT_LEG_TOKENS) {
                credit += normalized
            } else {
                asset += normalized
            }
        }
        return PaymentComposition(credit, asset, unknown, suspectedCredit)
    }

    // Judgment order 1 (D-372 batch 3): leg gate, then the 不计收支 gate, then the refund-shape
    // split. A credit-only composition keeps the frozen CREDIT_EXPENSE_SOURCE refund variant; an
    // asset-only composition becomes an ordinary-kind generic refund income source with the fixed
    // funding-rule provenance and the safe review marker. Every other refund shape keeps the
    // P4-05 typed rejection. Direction derives from the frozen refund rule ("in"), never from
    // column 5.
    private fun parseRefundRow(
        inputRef: String,
        ordinal: Int,
        fields: List<String>,
        statusRaw: String,
    ): AlipayRowResult {
        val legs = parsePaymentLegs(fields[7])
        val fallbackBankCard = if (legs == null) AlipaySourceTokens.singleBankSavingsCardLinkKey(fields[7]) else null
        if (legs == null && fallbackBankCard == null) {
            return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.unknownPaymentLeg(inputRef, ordinal)))
        }
        if (fields[5] != AlipaySourceTokens.NEUTRAL_DIRECTION_TOKEN) {
            return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.refundUnsupported(inputRef, ordinal)))
        }
        val creditOnly = legs != null && legs.creditTokens.size == 1 && legs.assetTokens.isEmpty()
        val assetOnly = legs != null && legs.creditTokens.isEmpty() && legs.assetTokens.size == 1
        val assetRefund = assetOnly || fallbackBankCard != null
        if (!creditOnly && !assetRefund) {
            return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.refundUnsupported(inputRef, ordinal)))
        }
        val occurredAt =
            parseTime(fields[0])
                ?: return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.fieldTimeInvalid(inputRef, ordinal)))
        val amountMinor =
            parseAmount(fields[6])
                ?: return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.fieldAmountInvalid(inputRef, ordinal)))
        if (assetRefund) {
            // A proven inbound asset refund (whitelist asset or single explicit bank savings card):
            // only the frozen success status is accepted; any other status keeps the frozen typed
            // rejection. Non-whitelist bank cards keep unknown-payment-method without leaking the
            // raw institution/mask into facts or paymentProfile.
            if (statusRaw != AlipaySourceTokens.CREDIT_REFUND_STATUS_SUCCESS) {
                return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.refundUnsupported(inputRef, ordinal)))
            }
            val decision =
                v3FundingDecision(
                    statusRaw,
                    fields[7],
                    amountMinor,
                    setOf(AlipaySourceTokens.CREDIT_REFUND_STATUS_SUCCESS),
                    AlipaySourceTokens.STATUS_REFUND_SETTLED_VALUE,
                    AlipaySourceTokens.FUNDING_RULE_REFUND_INCOME,
                )
            val flags =
                buildList {
                    if (decision.fundingState != ImportFundingState.NO_FUNDS) {
                        add(AlipaySourceTokens.REVIEW_FLAG_REFUND_INBOUND)
                    }
                    if (fallbackBankCard != null) {
                        add(AlipaySourceTokens.REVIEW_FLAG_UNKNOWN_PAYMENT_METHOD)
                    }
                }
            return AlipayRowResult.Accepted(
                ordinal,
                ImportRecordKind.ORDINARY_FLOW_SOURCE,
                factsFor(amountMinor, occurredAt, "in", decision),
                // A generic refund source is never confirmable without an authorized refund route:
                // the candidate stays incomplete even though its facts are resolved.
                ImportCompleteness.VALID_INCOMPLETE,
                emptyList(),
                reviewFlags = flags.joinToString(",").takeIf { it.isNotEmpty() },
            )
        }
        val creditLegs = requireNotNull(legs)
        val profile =
            ImportPaymentProfile(
                variant = ImportPaymentVariant.CREDIT_EXPENSE_REFUND,
                assetLegKindToken = null,
                creditLegKindToken = creditLegs.creditTokens.single(),
            )
        val decision =
            v3FundingDecision(
                statusRaw,
                fields[7],
                amountMinor,
                setOf(AlipaySourceTokens.CREDIT_REFUND_STATUS_SUCCESS),
                AlipaySourceTokens.STATUS_REFUND_SETTLED_VALUE,
            )
        val diagnostics =
            if (decision.resolved) {
                emptyList()
            } else {
                listOf(AlipayDiagnostics.requiredFactUnresolved(inputRef, ordinal, AlipaySourceTokens.FIELD_ROLE_STATUS))
            }
        val flag =
            AlipaySourceTokens.REVIEW_FLAG_CLOSED_WITH_PAYMENT.takeIf {
                statusRaw == AlipaySourceTokens.STATUS_CLOSED && fields[7].isNotEmpty()
            }
        return AlipayRowResult.Accepted(
            ordinal,
            ImportRecordKind.CREDIT_EXPENSE_SOURCE,
            factsFor(amountMinor, occurredAt, "in", decision),
            if (diagnostics.isEmpty()) ImportCompleteness.VALID_COMPLETE else ImportCompleteness.VALID_INCOMPLETE,
            diagnostics,
            profile,
            reviewFlags = flag,
        )
    }

    // Judgment order 3 (P4-06 section 2.3 3a-3e): the 信用借还 family. Leg gate, the
    // 不计收支 family gate, then the credit-leg exclusion and the >1 distinct asset-leg
    // pre-gate; a single asset leg or an empty column 7 with status 还款 routes to the
    // CREDIT_REPAYMENT_SOURCE (direction derived "out", never from column 5; the asset
    // leg token persists as the advisory repayment input). Any other status token keeps
    // the row valid_incomplete with the raw status preserved; zero rejection upgrades.
    private fun parseCreditBorrowRepayRow(
        inputRef: String,
        ordinal: Int,
        fields: List<String>,
        statusRaw: String,
    ): AlipayRowResult {
        val legs = parsePaymentLegs(fields[7])
        val fallbackBankCard = if (legs == null) AlipaySourceTokens.singleBankSavingsCardLinkKey(fields[7]) else null
        if (legs == null && fallbackBankCard == null) {
            return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.unknownPaymentLeg(inputRef, ordinal)))
        }
        if (fields[5] != AlipaySourceTokens.NEUTRAL_DIRECTION_TOKEN) {
            return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.unsupportedTxType(inputRef, ordinal)))
        }
        if (legs != null && legs.creditTokens.isNotEmpty()) {
            return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.unsupportedTxType(inputRef, ordinal)))
        }
        if (legs != null && legs.assetTokens.size > 1) {
            return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.unknownPaymentLeg(inputRef, ordinal)))
        }
        val occurredAt =
            parseTime(fields[0])
                ?: return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.fieldTimeInvalid(inputRef, ordinal)))
        val amountMinor =
            parseAmount(fields[6])
                ?: return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.fieldAmountInvalid(inputRef, ordinal)))
        // A single explicit bank savings card that misses the whitelist is held for preview: the
        // unknown institution never enters the payment profile (asset leg stays null), only the
        // safe review flag and the display-side stripped account link key.
        val profile =
            ImportPaymentProfile(
                variant = ImportPaymentVariant.CREDIT_REPAYMENT,
                assetLegKindToken = legs?.assetTokens?.singleOrNull(),
                creditLegKindToken = null,
            )
        // D-372 batch 3: 还款成功 is accepted alongside the frozen 还款 token; zero amount,
        // failed repayment and a closed-without-payment row are no-funds (Z), and every other
        // status stays held (H) with the safe non-settlement token.
        val decision =
            v3FundingDecision(
                statusRaw,
                fields[7],
                amountMinor,
                setOf(
                    AlipaySourceTokens.CREDIT_REPAYMENT_STATUS_SUCCESS,
                    AlipaySourceTokens.STATUS_REPAYMENT_SUCCESS,
                ),
                AlipaySourceTokens.STATUS_SETTLED_VALUE,
            )
        val diagnostics =
            if (decision.resolved) {
                emptyList()
            } else {
                listOf(AlipayDiagnostics.requiredFactUnresolved(inputRef, ordinal, AlipaySourceTokens.FIELD_ROLE_STATUS))
            }
        val flags =
            buildList {
                if (statusRaw == AlipaySourceTokens.STATUS_CLOSED && fields[7].isNotEmpty()) {
                    add(AlipaySourceTokens.REVIEW_FLAG_CLOSED_WITH_PAYMENT)
                }
                if (fallbackBankCard != null) {
                    add(AlipaySourceTokens.REVIEW_FLAG_UNKNOWN_PAYMENT_METHOD)
                }
            }
        return AlipayRowResult.Accepted(
            ordinal,
            ImportRecordKind.CREDIT_REPAYMENT_SOURCE,
            factsFor(amountMinor, occurredAt, "out", decision),
            if (diagnostics.isEmpty()) ImportCompleteness.VALID_COMPLETE else ImportCompleteness.VALID_INCOMPLETE,
            diagnostics,
            profile,
            reviewFlags = flags.joinToString(",").takeIf { it.isNotEmpty() },
        )
    }

    // Judgment order 6e (P4-06 section 2.3): exactly one credit leg with column 5
    // resolved as 支出 -> the CREDIT_EXPENSE_SOURCE direct variant. Direction follows the
    // existing 支出 -> "out" mapping; the family status gate is 交易成功 (mapped value
    // "settled", a family-internal mapping that never extends the ordinary map).
    private fun parseCreditExpenseRow(
        inputRef: String,
        ordinal: Int,
        fields: List<String>,
        statusRaw: String,
        legs: PaymentComposition,
    ): AlipayRowResult {
        val occurredAt =
            parseTime(fields[0])
                ?: return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.fieldTimeInvalid(inputRef, ordinal)))
        val amountMinor =
            parseAmount(fields[6])
                ?: return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.fieldAmountInvalid(inputRef, ordinal)))
        val profile =
            ImportPaymentProfile(
                variant = ImportPaymentVariant.CREDIT_EXPENSE_DIRECT,
                assetLegKindToken = null,
                creditLegKindToken = legs.creditTokens.single(),
            )
        val decision =
            v3FundingDecision(
                statusRaw,
                fields[7],
                amountMinor,
                setOf(AlipaySourceTokens.CREDIT_EXPENSE_STATUS_SUCCESS),
                AlipaySourceTokens.STATUS_SETTLED_VALUE,
            )
        val diagnostics =
            if (decision.resolved) {
                emptyList()
            } else {
                listOf(AlipayDiagnostics.requiredFactUnresolved(inputRef, ordinal, AlipaySourceTokens.FIELD_ROLE_STATUS))
            }
        val flag =
            AlipaySourceTokens.REVIEW_FLAG_CLOSED_WITH_PAYMENT.takeIf {
                statusRaw == AlipaySourceTokens.STATUS_CLOSED && fields[7].isNotEmpty()
            }
        return AlipayRowResult.Accepted(
            ordinal,
            ImportRecordKind.CREDIT_EXPENSE_SOURCE,
            factsFor(amountMinor, occurredAt, "out", decision),
            if (diagnostics.isEmpty()) ImportCompleteness.VALID_COMPLETE else ImportCompleteness.VALID_INCOMPLETE,
            diagnostics,
            profile,
            reviewFlags = flag,
        )
    }

    // Judgment order 6d (P4-06 slice 2, D-108 section 3.2): exactly one asset leg +
    // one credit leg with column 5 resolved as 支出 -> the MIXED_PAYMENT_SOURCE. The
    // status gate mirrors the family rule: 交易成功 -> settled/valid_complete, any
    // other status token stays raw + unresolved (valid_incomplete, zero upgrades).
    private fun parseMixedPaymentRow(
        inputRef: String,
        ordinal: Int,
        fields: List<String>,
        statusRaw: String,
        legs: PaymentComposition,
    ): AlipayRowResult {
        val occurredAt =
            parseTime(fields[0])
                ?: return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.fieldTimeInvalid(inputRef, ordinal)))
        val amountMinor =
            parseAmount(fields[6])
                ?: return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.fieldAmountInvalid(inputRef, ordinal)))
        val profile =
            ImportPaymentProfile(
                variant = ImportPaymentVariant.MIXED_PAYMENT,
                assetLegKindToken = legs.assetTokens.single(),
                creditLegKindToken = legs.creditTokens.single(),
            )
        val decision =
            v3FundingDecision(
                statusRaw,
                fields[7],
                amountMinor,
                setOf(AlipaySourceTokens.CREDIT_EXPENSE_STATUS_SUCCESS),
                AlipaySourceTokens.STATUS_SETTLED_VALUE,
            )
        val diagnostics =
            if (decision.resolved) {
                emptyList()
            } else {
                listOf(AlipayDiagnostics.requiredFactUnresolved(inputRef, ordinal, AlipaySourceTokens.FIELD_ROLE_STATUS))
            }
        val flag =
            AlipaySourceTokens.REVIEW_FLAG_CLOSED_WITH_PAYMENT.takeIf {
                statusRaw == AlipaySourceTokens.STATUS_CLOSED && fields[7].isNotEmpty()
            }
        return AlipayRowResult.Accepted(
            ordinal,
            ImportRecordKind.MIXED_PAYMENT_SOURCE,
            factsFor(amountMinor, occurredAt, "out", decision),
            if (diagnostics.isEmpty()) ImportCompleteness.VALID_COMPLETE else ImportCompleteness.VALID_INCOMPLETE,
            diagnostics,
            profile,
            reviewFlags = flag,
        )
    }

    // Judgment order 2 (RL-04 branch, amended by D-372 batch 3): 商品说明 (field 4) is read
    // exactly here and only for 投资理财 rows (abstract subtype token, exact match; never
    // persisted; provider DTO zero). A frozen subtype keeps the existing transfer routing
    // (direction derives only from the subtype map, never from column 5):
    //   (2a) frozen subtype + successful status -> TRANSFER_FLOW_SOURCE, settled, complete.
    //   (2b) frozen subtype + closed without a payment method -> no-funds (Z) facts; the row
    //        moved no money, so it never becomes a confirmable transfer.
    //   (2c) frozen subtype + closed with a payment method -> pending review (H) with the safe
    //        non-settlement token, never the raw status text.
    //   (2d) frozen subtype + any other status -> raw (sanitised) status + unresolved diagnostic,
    //        as the frozen branch did.
    // Any unknown subtype (including the registered 余额宝-单次转入 / 余额宝-转出到银行卡 /
    // 余额宝-收益发放 families) stays pending review (H) instead of being rejected; 收益发放 is
    // never routed as a transfer, and without a proven direction it stays an incomplete H row.
    private fun parseInvestmentRow(
        inputRef: String,
        ordinal: Int,
        fields: List<String>,
        statusRaw: String,
    ): AlipayRowResult {
        val subtype = fields[4]
        val occurredAt =
            parseTime(fields[0])
                ?: return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.fieldTimeInvalid(inputRef, ordinal)))
        val amountMinor =
            parseAmount(fields[6])
                ?: return AlipayRowResult.Rejected(ordinal, listOf(AlipayDiagnostics.fieldAmountInvalid(inputRef, ordinal)))
        if (subtype !in AlipaySourceTokens.YUEBAO_TRANSFER_SUBTYPES) {
            return parseUnknownInvestmentRow(inputRef, ordinal, fields, statusRaw, subtype, occurredAt, amountMinor)
        }
        val directionMapped = AlipaySourceTokens.YUEBAO_SUBTYPE_DIRECTION_MAP.getValue(subtype)
        val decision = fundingDecision(statusRaw, fields[7], amountMinor, null)
        if (decision.fundingState == ImportFundingState.NO_FUNDS) {
            return AlipayRowResult.Accepted(
                ordinal,
                ImportRecordKind.TRANSFER_FLOW_SOURCE,
                factsFor(amountMinor, occurredAt, directionMapped, decision),
                ImportCompleteness.VALID_COMPLETE,
                emptyList(),
            )
        }
        if (decision.fundingState == ImportFundingState.UNRESOLVED) {
            val held =
                decision.copy(
                    statusToken = AlipaySourceTokens.STATUS_PENDING_REVIEW,
                    fundingRuleId = AlipaySourceTokens.FUNDING_RULE_PENDING_REVIEW,
                )
            val diagnostics =
                if (held.resolved) {
                    emptyList()
                } else {
                    listOf(AlipayDiagnostics.requiredFactUnresolved(inputRef, ordinal, AlipaySourceTokens.FIELD_ROLE_STATUS))
                }
            val flag =
                if (statusRaw == AlipaySourceTokens.STATUS_CLOSED) {
                    AlipaySourceTokens.REVIEW_FLAG_CLOSED_WITH_PAYMENT
                } else {
                    null
                }
            return AlipayRowResult.Accepted(
                ordinal,
                ImportRecordKind.TRANSFER_FLOW_SOURCE,
                factsFor(amountMinor, occurredAt, directionMapped, held),
                if (diagnostics.isEmpty()) ImportCompleteness.VALID_COMPLETE else ImportCompleteness.VALID_INCOMPLETE,
                diagnostics,
                reviewFlags = flag,
            )
        }
        return AlipayRowResult.Accepted(
            ordinal,
            ImportRecordKind.TRANSFER_FLOW_SOURCE,
            factsFor(amountMinor, occurredAt, directionMapped, decision),
            ImportCompleteness.VALID_COMPLETE,
            emptyList(),
        )
    }

    // D-372 batch 3: an unknown 投资理财 subtype is evidence that the row is NOT a frozen
    // self-transfer. It stays an ordinary-flow candidate pending review; 收益发放 is never a
    // transfer. The direction column is only used when it maps to a frozen in/out token, so a
    // neutral column never becomes an invented direction.
    private fun parseUnknownInvestmentRow(
        inputRef: String,
        ordinal: Int,
        fields: List<String>,
        statusRaw: String,
        subtype: String,
        occurredAt: String,
        amountMinor: Long,
    ): AlipayRowResult {
        val directionMapped = AlipaySourceTokens.DIRECTION_TOKEN_MAP[fields[5]]
        val decision = fundingDecision(statusRaw, fields[7], amountMinor, null)
        // The investment branch never persists a raw 收/支 column value: a neutral cell becomes
        // the safe unresolved token (privacy invariant), a mapped cell stays in/out.
        val directionToken = directionMapped ?: AlipaySourceTokens.DIRECTION_UNRESOLVED
        if (decision.fundingState == ImportFundingState.NO_FUNDS) {
            return AlipayRowResult.Accepted(
                ordinal,
                ImportRecordKind.ORDINARY_FLOW_SOURCE,
                factsFor(amountMinor, occurredAt, directionToken, decision),
                ImportCompleteness.VALID_COMPLETE,
                emptyList(),
            )
        }
        val pending =
            FundingDecision(
                statusToken = AlipaySourceTokens.STATUS_PENDING_REVIEW,
                fundingState = ImportFundingState.UNRESOLVED,
                fundingRuleId = AlipaySourceTokens.FUNDING_RULE_PENDING_REVIEW,
                resolved = decision.resolved,
            )
        val diagnostics =
            if (directionMapped == null) {
                listOf(AlipayDiagnostics.requiredFactUnresolved(inputRef, ordinal, AlipaySourceTokens.FIELD_ROLE_DIRECTION))
            } else if (!pending.resolved) {
                listOf(AlipayDiagnostics.requiredFactUnresolved(inputRef, ordinal, AlipaySourceTokens.FIELD_ROLE_STATUS))
            } else {
                emptyList()
            }
        val flag =
            if (subtype == AlipaySourceTokens.INCOME_DISTRIBUTION_SUBTYPE) {
                AlipaySourceTokens.REVIEW_FLAG_INCOME_DISTRIBUTION
            } else {
                AlipaySourceTokens.REVIEW_FLAG_UNKNOWN_INVESTMENT_SUBTYPE
            }
        return AlipayRowResult.Accepted(
            ordinal,
            ImportRecordKind.ORDINARY_FLOW_SOURCE,
            factsFor(amountMinor, occurredAt, directionToken, pending),
            if (diagnostics.isEmpty()) ImportCompleteness.VALID_COMPLETE else ImportCompleteness.VALID_INCOMPLETE,
            diagnostics,
            reviewFlags = flag,
        )
    }

    // Frozen tab invariant (spec section 2.3), amended by the D-372 follow-up lone-tab rule:
    // field 9 (交易订单号) = non-empty value + single trailing tab; field 10 (商家订单号) =
    // non-empty value + single trailing tab, or an empty cell. A real Alipay export writes the
    // empty merchant-order cell as a lone tab (Excel's protection character for an empty cell),
    // so that cell normalises to empty instead of failing the structure gate; a non-empty value
    // still needs its single trailing tab. Apart from this normalisation the rules are
    // unchanged: two or more trailing tabs, a tab inside a value, a missing trailing tab, a tab
    // in any other field, the 13-field count and the trailing comma all still fail closed. The
    // order-number values are shape-checked only and never materialized into output, diagnostics
    // or persistence (zero provider DTO).
    private fun tabShapeValid(fields: List<String>): Boolean {
        for (index in intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 11)) {
            if (fields[index].contains('\t')) return false
        }
        if (normalizedTabValue(fields[9]).isNullOrEmpty()) return false
        return normalizedTabValue(fields[10]) != null
    }

    /**
     * Normalisation of the two order-number cells: the empty cell ("") and the lone tab
     * ("\t", the Excel empty-cell protection character) both mean "no value" and normalise to
     * "". A non-empty value followed by exactly one tab normalises to that value. Every other
     * shape returns null and fails the row closed. The normalised text stays internal: it is
     * never written into facts, diagnostics or persistence.
     */
    private fun normalizedTabValue(field: String): String? {
        if (field.isEmpty() || field == "\t") return ""
        if (!field.endsWith('\t')) return null
        return field.dropLast(1).takeIf { it.isNotEmpty() && !it.contains('\t') }
    }

    // Time: frozen shape YYYY-MM-DD HH:mm:ss, strict calendar validation, frozen
    // +08:00 offset, second granularity, deterministic byte-equal output text. No
    // Clock, no timezone read from any region of the file.
    private fun parseTime(raw: String): String? {
        if (!TIME_SHAPE.matches(raw)) return null
        val isoLocal = raw.replace(' ', 'T')
        return try {
            LocalDateTime.parse(isoLocal)
            isoLocal + AlipaySourceTokens.UTC_OFFSET
        } catch (failure: DateTimeException) {
            null
        }
    }

    // Amount: frozen shape \d+\.\d{2} (non-negative, exactly two decimals; the signed
    // community domain is fail-closed to non-negative). Exact decimal arithmetic only,
    // never binary floating point; currency precision is the frozen constant 2.
    private fun parseAmount(raw: String): Long? {
        if (!AMOUNT_SHAPE.matches(raw)) return null
        return try {
            BigDecimal(raw).movePointRight(AlipaySourceTokens.AMOUNT_PRECISION).longValueExact()
        } catch (failure: ArithmeticException) {
            null
        } catch (failure: NumberFormatException) {
            null
        }
    }

    private fun rejected(diagnostic: AlipayDiagnostic): AlipayBatchResult = AlipayBatchResult(AlipayBatchOutcome.REJECTED, emptyList(), diagnostic)

    private fun isZipContainer(bytes: ByteArray): Boolean =
        bytes.size >= 4 &&
            bytes[0] == 'P'.code.toByte() &&
            bytes[1] == 'K'.code.toByte() &&
            (
                (bytes[2] == 3.toByte() && bytes[3] == 4.toByte()) ||
                    (bytes[2] == 5.toByte() && bytes[3] == 6.toByte()) ||
                    (bytes[2] == 7.toByte() && bytes[3] == 8.toByte())
            )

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

    private val TIME_SHAPE = Regex("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}")
    private val AMOUNT_SHAPE = Regex("\\d+\\.\\d{2}")

    private val GB18030: Charset = Charset.forName("GB18030")
}
