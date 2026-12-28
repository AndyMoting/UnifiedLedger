package com.unifiedledger.data

import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.domain.decodeOriginalAmountCanonical
import com.unifiedledger.domain.encodeOriginalAmountCanonical

/** Request-kind discriminator for the pure additive manual-create replay side table. */
internal object ManualCreateRequestKind {
    const val EXPENSE: String = "EXPENSE"
    const val INCOME: String = "INCOME"
    const val TRANSFER: String = "TRANSFER"
    const val LENDING: String = "LENDING"
}

/** Writes the 1:0..1 original-amount row for one immutable annotation revision. */
internal fun LedgerDatabase.insertTransactionAnnotationOriginalAmountRow(
    ledgerId: String,
    transactionId: String,
    annotationRevision: Long,
    info: OriginalAmountInfo,
) {
    val settlement = info.sourceReportedSettlementAmount
    val quotedRate = info.quotedRate
    ledgerQueries.insertTransactionAnnotationOriginalAmount(
        ledger_id = ledgerId,
        transaction_id = transactionId,
        annotation_revision = annotationRevision,
        original_amount_minor = info.originalAmount.minorUnits,
        original_currency_code = info.originalAmount.currency.code,
        original_currency_precision =
            info.originalAmount.currency.precision
                .toLong(),
        source_reported_settlement_minor = settlement?.minorUnits,
        source_reported_settlement_currency_code = settlement?.currency?.code,
        source_reported_settlement_currency_precision = settlement?.currency?.precision?.toLong(),
        channel = info.channel,
        quoted_rate_numerator = quotedRate?.numerator,
        quoted_rate_denominator = quotedRate?.denominator,
        quoted_rate_direction = info.quotedRateDirection,
        original_amount_source = info.source.name,
        note = info.note,
        reference_id = info.referenceId,
    )
}

/** Writes the optional manual-create replay canonical side row; a null info writes nothing. */
internal fun LedgerDatabase.insertManualCreateRequestOriginalAmountIfPresent(
    ledgerId: String,
    requestKind: String,
    requestId: String,
    info: OriginalAmountInfo?,
) {
    val canonical = encodeOriginalAmountCanonical(info) ?: return
    ledgerQueries.insertManualCreateRequestOriginalAmount(
        ledger_id = ledgerId,
        request_kind = requestKind,
        request_id = requestId,
        original_amount_canonical = canonical,
    )
}

/** Stored canonical text for one manual-create request, null when no B13 row exists. */
internal fun LedgerDatabase.storedManualCreateRequestOriginalAmount(
    ledgerId: String,
    requestKind: String,
    requestId: String,
): String? =
    ledgerQueries
        .selectManualCreateRequestOriginalAmount(ledgerId, requestKind, requestId)
        .executeAsOneOrNull()

/** Rebuilds an [OriginalAmountInfo] from the stored columns, failing closed on malformed rows. */
internal fun originalAmountInfoFromColumns(
    originalAmountMinor: Long,
    originalCurrencyCode: String,
    originalCurrencyPrecision: Long,
    settlementMinor: Long?,
    settlementCurrencyCode: String?,
    settlementCurrencyPrecision: Long?,
    channel: String?,
    rateNumerator: String?,
    rateDenominator: String?,
    rateDirection: String?,
    sourceName: String,
    note: String?,
    referenceId: String?,
): OriginalAmountInfo? {
    val hasSettlement = settlementMinor != null || settlementCurrencyCode != null || settlementCurrencyPrecision != null
    val completeSettlement = settlementMinor != null && settlementCurrencyCode != null && settlementCurrencyPrecision != null
    if (hasSettlement != completeSettlement) return null
    val hasRate = rateNumerator != null || rateDenominator != null || rateDirection != null
    val completeRate = rateNumerator != null && rateDenominator != null && rateDirection != null
    if (hasRate != completeRate) return null
    val canonical =
        buildString {
            append("original-amount-info/v1")
            append("|originalMinor=").append(originalAmountMinor)
            append("|originalCurrency=").append(escapeOriginalAmountColumnText(originalCurrencyCode))
            append("|originalPrecision=").append(originalCurrencyPrecision)
            append("|settlementMinor=").append(settlementMinor?.toString() ?: "~")
            append("|settlementCurrency=").append(settlementCurrencyCode?.let(::escapeOriginalAmountColumnText) ?: "~")
            append("|settlementPrecision=").append(settlementCurrencyPrecision?.toString() ?: "~")
            append("|channel=").append(channel?.let(::escapeOriginalAmountColumnText) ?: "~")
            append("|quotedRate=").append(if (completeRate) "$rateNumerator/$rateDenominator" else "~")
            append("|quotedRateDirection=").append(rateDirection?.let(::escapeOriginalAmountColumnText) ?: "~")
            append("|source=").append(sourceName)
            append("|note=").append(note?.let(::escapeOriginalAmountColumnText) ?: "~")
            append("|referenceId=").append(referenceId?.let(::escapeOriginalAmountColumnText) ?: "~")
        }
    return decodeOriginalAmountCanonical(canonical)
}

internal fun decodeStoredOriginalAmountCanonical(encoded: String?): OriginalAmountInfo? = decodeOriginalAmountCanonical(encoded)

private fun escapeOriginalAmountColumnText(value: String): String {
    val builder = StringBuilder()
    for (character in value) {
        when (character) {
            '%' -> builder.append("%25")
            '|' -> builder.append("%7C")
            '=' -> builder.append("%3D")
            '~' -> builder.append("%7E")
            '\n' -> builder.append("%0A")
            '\r' -> builder.append("%0D")
            else ->
                if (character.code < 0x20 || character.code == 0x7f) {
                    builder.append('%')
                    builder.append(canonicalOriginalAmountHexDigit(character.code shr 4))
                    builder.append(canonicalOriginalAmountHexDigit(character.code and 0x0f))
                } else {
                    builder.append(character)
                }
        }
    }
    return builder.toString()
}

private fun canonicalOriginalAmountHexDigit(value: Int): Char = "0123456789ABCDEF"[value]
