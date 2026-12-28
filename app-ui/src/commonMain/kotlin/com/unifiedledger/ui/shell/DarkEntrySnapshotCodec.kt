package com.unifiedledger.ui.shell

import com.unifiedledger.application.ManualLendingBehavior
import com.unifiedledger.application.ManualLendingRequestSnapshot
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.decodeOriginalAmountCanonical
import com.unifiedledger.domain.encodeOriginalAmountCanonical
import kotlin.time.Instant
import com.unifiedledger.domain.CounterpartyId as DomainCounterpartyId

internal const val SNAPSHOT_FIELD_SEPARATOR = "|"
internal const val SNAPSHOT_LIST_SEPARATOR = "\u001F"
private const val REFUND_SNAPSHOT_VERSION = "R2"
private const val REFUND_SNAPSHOT_LEGACY_VERSION = "R1"
private const val LENDING_SNAPSHOT_VERSION = "L3"
private const val LENDING_SNAPSHOT_V2_VERSION = "L2"
private const val LENDING_SNAPSHOT_LEGACY_VERSION = "L1"
private const val SNAPSHOT_NULL_MARKER = "0"
private const val SNAPSHOT_PRESENT_PREFIX = "1"
private const val HEX_DIGITS = "0123456789ABCDEF"

private fun encodeField(value: String): String =
    buildString {
        for (byte in value.encodeToByteArray()) {
            val code = byte.toInt() and 0xFF
            val ch = code.toChar()
            val safe =
                ch in 'A'..'Z' ||
                    ch in 'a'..'z' ||
                    ch in '0'..'9' ||
                    ch == '-' ||
                    ch == '_' ||
                    ch == '.' ||
                    ch == ':'
            if (safe) {
                append(ch)
            } else {
                append('%')
                append(HEX_DIGITS[code ushr 4])
                append(HEX_DIGITS[code and 0x0F])
            }
        }
    }

/** Encodes one component of the internal money representation; unlike [encodeField], `:` is escaped. */
private fun encodeMoneyComponent(value: String): String =
    buildString {
        for (byte in value.encodeToByteArray()) {
            val code = byte.toInt() and 0xFF
            val ch = code.toChar()
            val safe =
                ch in 'A'..'Z' ||
                    ch in 'a'..'z' ||
                    ch in '0'..'9' ||
                    ch == '-' ||
                    ch == '_' ||
                    ch == '.'
            if (safe) {
                append(ch)
            } else {
                append('%')
                append(HEX_DIGITS[code ushr 4])
                append(HEX_DIGITS[code and 0x0F])
            }
        }
    }

private fun encodeSnapshotTagSetV2(tagIds: Set<TagId>): String =
    tagIds
        .map { it.value }
        .distinct()
        .sorted()
        .joinToString(SNAPSHOT_LIST_SEPARATOR) { encodeField(it) }

private fun decodeTagSetV2(raw: String): Set<TagId>? {
    if (raw.isEmpty()) return emptySet()
    val result = LinkedHashSet<TagId>()
    for (segment in raw.split(SNAPSHOT_LIST_SEPARATOR)) {
        if (segment.isEmpty()) return null
        val decoded = decodeField(segment) ?: return null
        if (decoded.isEmpty()) return null
        result.add(TagId(decoded))
    }
    return result
}

private fun decodeLegacyTagSetV1(raw: String): Set<TagId>? {
    if (raw.isEmpty()) return emptySet()
    val result = LinkedHashSet<TagId>()
    for (segment in raw.split(SNAPSHOT_LIST_SEPARATOR)) {
        if (segment.isEmpty()) return null
        result.add(TagId(segment))
    }
    return result
}

private fun decodeField(text: String): String? {
    val bytes = ArrayList<Byte>()
    var index = 0
    while (index < text.length) {
        val ch = text[index]
        if (ch == '%') {
            if (index + 2 >= text.length) return null
            val high = hexValue(text[index + 1])
            val low = hexValue(text[index + 2])
            if (high < 0 || low < 0) return null
            bytes.add(((high shl 4) or low).toByte())
            index += 3
        } else {
            if (ch.code > 0x7F) return null
            bytes.add(ch.code.toByte())
            index += 1
        }
    }
    return decodeUtf8Strict(bytes)
}

/**
 * Strict RFC 3629 UTF-8 decoding. Unlike `ByteArray.decodeToString()` this rejects invalid,
 * overlong, surrogate and truncated byte sequences instead of silently substituting U+FFFD.
 */
private fun decodeUtf8Strict(bytes: List<Byte>): String? {
    val out = StringBuilder(bytes.size)
    var index = 0
    while (index < bytes.size) {
        val b0 = bytes[index].toInt() and 0xFF
        when {
            b0 < 0x80 -> {
                out.append(b0.toChar())
                index += 1
            }
            b0 in 0xC2..0xDF -> {
                if (index + 1 >= bytes.size) return null
                val b1 = bytes[index + 1].toInt() and 0xFF
                if (b1 !in 0x80..0xBF) return null
                val codePoint = ((b0 and 0x1F) shl 6) or (b1 and 0x3F)
                out.append(codePoint.toChar())
                index += 2
            }
            b0 in 0xE0..0xEF -> {
                if (index + 2 >= bytes.size) return null
                val b1 = bytes[index + 1].toInt() and 0xFF
                val b2 = bytes[index + 2].toInt() and 0xFF
                if (b1 !in 0x80..0xBF || b2 !in 0x80..0xBF) return null
                if (b0 == 0xE0 && b1 < 0xA0) return null
                if (b0 == 0xED && b1 >= 0xA0) return null
                val codePoint = ((b0 and 0x0F) shl 12) or ((b1 and 0x3F) shl 6) or (b2 and 0x3F)
                out.append(codePoint.toChar())
                index += 3
            }
            b0 in 0xF0..0xF4 -> {
                if (index + 3 >= bytes.size) return null
                val b1 = bytes[index + 1].toInt() and 0xFF
                val b2 = bytes[index + 2].toInt() and 0xFF
                val b3 = bytes[index + 3].toInt() and 0xFF
                if (b1 !in 0x80..0xBF || b2 !in 0x80..0xBF || b3 !in 0x80..0xBF) return null
                if (b0 == 0xF0 && b1 < 0x90) return null
                if (b0 == 0xF4 && b1 >= 0x90) return null
                val codePoint =
                    ((b0 and 0x07) shl 18) or ((b1 and 0x3F) shl 12) or ((b2 and 0x3F) shl 6) or (b3 and 0x3F)
                if (codePoint !in 0x10000..0x10FFFF) return null
                val offset = codePoint - 0x10000
                out.append(((offset shr 10) + 0xD800).toChar())
                out.append(((offset and 0x3FF) + 0xDC00).toChar())
                index += 4
            }
            else -> return null
        }
    }
    return out.toString()
}

private fun hexValue(ch: Char): Int =
    when (ch) {
        in '0'..'9' -> ch - '0'
        in 'A'..'F' -> ch - 'A' + 10
        in 'a'..'f' -> ch - 'a' + 10
        else -> -1
    }

private fun encodeNullableField(value: String?): String = if (value == null) SNAPSHOT_NULL_MARKER else SNAPSHOT_PRESENT_PREFIX + encodeField(value)

private sealed interface DecodedNullableField {
    val value: String?

    data object Null : DecodedNullableField {
        override val value: String? = null
    }

    data class Present(
        override val value: String,
    ) : DecodedNullableField
}

/** Returns `null` only for malformed input; an encoded null is [DecodedNullableField.Null]. */
private fun decodeNullableField(text: String): DecodedNullableField? =
    when {
        text == SNAPSHOT_NULL_MARKER -> DecodedNullableField.Null
        text.startsWith(SNAPSHOT_PRESENT_PREFIX) ->
            decodeField(text.substring(1))?.let(DecodedNullableField::Present)
        else -> null
    }

private fun encodeSnapshotMoney(money: Money): String = "${encodeMoneyComponent(money.minorUnits.toString())}:${encodeMoneyComponent(money.currency.code)}:${encodeMoneyComponent(money.currency.precision.toString())}"

private fun encodeSnapshotNullableMoney(money: Money?): String =
    if (money == null) {
        SNAPSHOT_NULL_MARKER
    } else {
        SNAPSHOT_PRESENT_PREFIX + encodeField(encodeSnapshotMoney(money))
    }

private fun decodeSnapshotMoney(encoded: String): Money? {
    val raw = decodeField(encoded) ?: return null
    val parts = raw.split(':')
    if (parts.size != 3) return null
    val minorText = decodeMoneyComponent(parts[0]) ?: return null
    val currencyCode = decodeMoneyComponent(parts[1]) ?: return null
    val precisionText = decodeMoneyComponent(parts[2]) ?: return null
    if (minorText.isEmpty() || currencyCode.isEmpty() || precisionText.isEmpty()) return null
    val minorUnits = minorText.toLongOrNull() ?: return null
    val precision = precisionText.toIntOrNull() ?: return null
    val currency = runCatching { CurrencyUnit(currencyCode, precision) }.getOrNull() ?: return null
    return Money.ofMinor(minorUnits, currency)
}

private fun decodeMoneyComponent(text: String): String? = if (text.indexOf('%') >= 0) decodeField(text) else text

internal fun encodeFrozenSnapshot(frozen: DarkEntryFrozenSnapshot): String =
    when (frozen) {
        is DarkEntryFrozenSnapshot.Refund ->
            listOf(
                REFUND_SNAPSHOT_VERSION,
                encodeNullableField(frozen.ledgerId),
                encodeField(frozen.requestId),
                encodeField(frozen.attemptedFingerprint),
                encodeField(frozen.generationKey),
            ).joinToString(SNAPSHOT_FIELD_SEPARATOR)
        is DarkEntryFrozenSnapshot.Lending ->
            listOf(
                LENDING_SNAPSHOT_VERSION,
                encodeNullableField(frozen.ledgerId),
                encodeField(frozen.requestId),
                encodeField(frozen.snapshot.ledgerId.value),
                encodeField(frozen.snapshot.behavior.name),
                encodeField(frozen.snapshot.counterpartyId.value),
                encodeField(frozen.snapshot.principalAccountId.value),
                encodeField(encodeSnapshotMoney(frozen.snapshot.amount)),
                encodeField(encodeSnapshotMoney(frozen.snapshot.interest)),
                encodeField(encodeSnapshotMoney(frozen.snapshot.fee)),
                encodeSnapshotNullableMoney(frozen.snapshot.totalReceived),
                encodeNullableField(frozen.snapshot.interestCategoryId?.value),
                encodeField(frozen.snapshot.occurredAt.toString()),
                encodeField(frozen.snapshot.note),
                encodeField(encodeSnapshotTagSetV2(frozen.snapshot.tagIds)),
                encodeNullableField(frozen.snapshot.merchantId?.value),
                encodeField(frozen.generationKey),
                encodeNullableField(encodeOriginalAmountCanonical(frozen.snapshot.originalAmountInfo)),
            ).joinToString(SNAPSHOT_FIELD_SEPARATOR)
    }

internal fun decodeFrozenSnapshotOrNull(encoded: String): DarkEntryFrozenSnapshot? {
    if (encoded.isEmpty()) return null
    val parts = encoded.split(SNAPSHOT_FIELD_SEPARATOR)
    return when (parts.firstOrNull()) {
        REFUND_SNAPSHOT_LEGACY_VERSION -> decodeRefund(parts, expectedParts = 4, generationKey = "")
        REFUND_SNAPSHOT_VERSION -> {
            if (parts.size != 5) return null
            val generationKey = decodeField(parts[4]) ?: return null
            decodeRefund(parts, expectedParts = 5, generationKey = generationKey)
        }
        LENDING_SNAPSHOT_LEGACY_VERSION ->
            decodeLending(parts, expectedParts = 16, legacyTags = true, generationKey = "", originalAmountInfo = null)
        LENDING_SNAPSHOT_V2_VERSION -> {
            if (parts.size != 17) return null
            val generationKey = decodeField(parts[16]) ?: return null
            // L2 snapshots predate the trailing original-amount field: decode with honest null.
            decodeLending(parts, expectedParts = 17, legacyTags = false, generationKey = generationKey, originalAmountInfo = null)
        }
        LENDING_SNAPSHOT_VERSION -> {
            if (parts.size != 18) return null
            val generationKey = decodeField(parts[16]) ?: return null
            val originalAmountField = decodeNullableField(parts[17]) ?: return null
            val originalAmountInfo =
                when (originalAmountField) {
                    DecodedNullableField.Null -> null
                    is DecodedNullableField.Present ->
                        decodeOriginalAmountCanonical(originalAmountField.value) ?: return null
                }
            decodeLending(
                parts,
                expectedParts = 18,
                legacyTags = false,
                generationKey = generationKey,
                originalAmountInfo = originalAmountInfo,
            )
        }
        else -> null
    }
}

private fun decodeRefund(
    parts: List<String>,
    expectedParts: Int,
    generationKey: String,
): DarkEntryFrozenSnapshot? {
    if (parts.size != expectedParts) return null
    val ledger = decodeNullableField(parts[1]) ?: return null
    val requestId = decodeField(parts[2]) ?: return null
    val fingerprint = decodeField(parts[3]) ?: return null
    if (requestId.isEmpty() || fingerprint.isEmpty()) return null
    return DarkEntryFrozenSnapshot.Refund(
        ledgerId = ledger.value,
        requestId = requestId,
        attemptedFingerprint = fingerprint,
        generationKey = generationKey,
    )
}

private fun decodeLending(
    parts: List<String>,
    expectedParts: Int,
    legacyTags: Boolean,
    generationKey: String,
    originalAmountInfo: OriginalAmountInfo?,
): DarkEntryFrozenSnapshot? {
    if (parts.size != expectedParts) return null
    val ledger = decodeNullableField(parts[1]) ?: return null
    val requestId = decodeField(parts[2]) ?: return null
    if (requestId.isEmpty()) return null
    val snapshotLedgerId = decodeField(parts[3]) ?: return null
    if (snapshotLedgerId.isEmpty()) return null
    val behaviorText = decodeField(parts[4]) ?: return null
    val behavior =
        runCatching { ManualLendingBehavior.valueOf(behaviorText) }.getOrNull()
            ?: return null
    val counterpartyId = decodeField(parts[5]) ?: return null
    val principalAccountId = decodeField(parts[6]) ?: return null
    val amount = decodeSnapshotMoney(parts[7]) ?: return null
    val interest = decodeSnapshotMoney(parts[8]) ?: return null
    val fee = decodeSnapshotMoney(parts[9]) ?: return null
    val totalReceived =
        when {
            parts[10] == SNAPSHOT_NULL_MARKER -> null
            parts[10].startsWith(SNAPSHOT_PRESENT_PREFIX) ->
                decodeSnapshotMoney(parts[10].substring(1)) ?: return null
            else -> return null
        }
    val interestCategory = decodeNullableField(parts[11]) ?: return null
    val occurredAtText = decodeField(parts[12]) ?: return null
    val occurredAt = runCatching { Instant.parse(occurredAtText) }.getOrNull() ?: return null
    val note = decodeField(parts[13]) ?: return null
    val tagsRaw = decodeField(parts[14]) ?: return null
    val tagIds =
        if (legacyTags) decodeLegacyTagSetV1(tagsRaw) ?: return null else decodeTagSetV2(tagsRaw) ?: return null
    val merchantId = decodeNullableField(parts[15]) ?: return null
    return DarkEntryFrozenSnapshot.Lending(
        ledgerId = ledger.value,
        requestId = requestId,
        snapshot =
            ManualLendingRequestSnapshot(
                ledgerId = LedgerId(snapshotLedgerId),
                behavior = behavior,
                counterpartyId = DomainCounterpartyId(counterpartyId),
                principalAccountId = AccountId(principalAccountId),
                amount = amount,
                interest = interest,
                fee = fee,
                totalReceived = totalReceived,
                interestCategoryId = interestCategory.value?.let(::CategoryId),
                occurredAt = occurredAt,
                note = note,
                tagIds = tagIds,
                merchantId = merchantId.value?.let(::MerchantId),
                originalAmountInfo = originalAmountInfo,
            ),
        generationKey = generationKey,
    )
}
