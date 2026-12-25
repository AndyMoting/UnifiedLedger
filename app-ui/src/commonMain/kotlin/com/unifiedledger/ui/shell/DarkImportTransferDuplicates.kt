package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.ui.occurredAtTimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

internal const val DARK_IMPORT_SAME_MINUTE_TRANSFER_HINT: String = "同分钟同金额转账，请核对是否重复"

private data class DarkImportTransferDuplicateKey(
    val year: Int,
    val month: Int,
    val day: Int,
    val hour: Int,
    val minute: Int,
    val amountMinor: Long,
    val currencyCode: String,
)

/**
 * Non-blocking same-minute/same-amount transfer hint: groups transfer_flow rows by the minute of
 * occurredAt (in the display timezone) plus amountMinor and currencyCode, returning every candidate
 * in a group of two or more. This is display guidance only and never changes dedup or selection.
 */
internal fun darkSameMinuteSameAmountTransferCandidateIds(
    rows: List<ImportReviewRow>,
): Set<ImportCandidateId> {
    val groups = LinkedHashMap<DarkImportTransferDuplicateKey, MutableList<ImportCandidateId>>()
    for (row in rows) {
        if (row.candidateKind != "transfer_flow") continue
        val occurredAt = row.occurredAt?.takeIf { it.isNotBlank() } ?: continue
        val instant = runCatching { Instant.parse(occurredAt) }.getOrNull() ?: continue
        val amountMinor = row.amountMinor ?: continue
        val currencyCode = row.currencyCode?.trim()?.takeIf { it.isNotEmpty() } ?: continue
        val local = instant.toLocalDateTime(occurredAtTimeZone)
        val key =
            DarkImportTransferDuplicateKey(
                year = local.year,
                month = local.monthNumber,
                day = local.dayOfMonth,
                hour = local.hour,
                minute = local.minute,
                amountMinor = amountMinor,
                currencyCode = currencyCode,
            )
        groups.getOrPut(key) { mutableListOf() }.add(row.candidateId)
    }
    val duplicateIds = LinkedHashSet<ImportCandidateId>()
    for (ids in groups.values) {
        if (ids.size >= 2) duplicateIds.addAll(ids)
    }
    return duplicateIds
}
