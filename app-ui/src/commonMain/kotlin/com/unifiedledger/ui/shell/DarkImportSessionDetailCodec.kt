package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportSessionDetail
import com.unifiedledger.application.ImportSessionItemDisposition
import com.unifiedledger.application.ImportSessionItemProvenance
import com.unifiedledger.application.ImportSessionItemRecord
import com.unifiedledger.application.ImportSessionRecovery
import com.unifiedledger.application.ImportSessionUnprovenRow

internal fun encodeImportSessionDetail(detail: ImportSessionDetail): String =
    when (detail) {
        is ImportSessionDetail.Recorded ->
            shellCodecJoin(listOf("dR", encodeImportSessionRecovery(detail.recovery)))
        is ImportSessionDetail.Aggregated ->
            shellCodecJoin(
                listOf(
                    "dA",
                    detail.inputRef,
                    shellCodecJoinList(detail.items.map(::encodeImportSessionItemRecord)),
                    shellCodecJoinList(detail.unprovenRows.map(::encodeImportSessionUnprovenRow)),
                ),
            )
    }

internal fun decodeImportSessionDetail(encoded: String): ImportSessionDetail? {
    val fields = shellCodecSplit(encoded) ?: return null
    return when {
        fields.size == 2 && fields[0] == "dR" -> {
            val recovery = decodeImportSessionRecovery(fields[1]) ?: return null
            ImportSessionDetail.Recorded(recovery = recovery)
        }
        fields.size == 4 && fields[0] == "dA" -> {
            val itemTokens = shellCodecSplitList(fields[2]) ?: return null
            val items = ArrayList<ImportSessionItemRecord>()
            for (token in itemTokens) {
                items += decodeImportSessionItemRecord(token) ?: return null
            }
            val rowTokens = shellCodecSplitList(fields[3]) ?: return null
            val rows = ArrayList<ImportSessionUnprovenRow>()
            for (token in rowTokens) {
                rows += decodeImportSessionUnprovenRow(token) ?: return null
            }
            ImportSessionDetail.Aggregated(
                inputRef = fields[1],
                items = items,
                unprovenRows = rows,
            )
        }
        else -> null
    }
}

private fun encodeImportSessionRecovery(recovery: ImportSessionRecovery): String =
    shellCodecJoin(
        listOf(
            recovery.inputRef,
            recovery.formatId,
            shellCodecNullable(recovery.expectedRecordCount?.toString()),
            recovery.createdAt,
            shellCodecJoinList(recovery.items.map(::encodeImportSessionItemRecord)),
            shellCodecJoinList(recovery.unprovenRows.map(::encodeImportSessionUnprovenRow)),
            recovery.unlocatedRecordCount.toString(),
        ),
    )

private fun decodeImportSessionRecovery(encoded: String): ImportSessionRecovery? {
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 7 || !shellCodecIsValidNullable(fields[2])) return null
    val expectedRecordCount =
        shellCodecDecodeNullable(fields[2])?.let { token -> token.toLongOrNull() ?: return null }
    val itemTokens = shellCodecSplitList(fields[4]) ?: return null
    val items = ArrayList<ImportSessionItemRecord>()
    for (token in itemTokens) {
        items += decodeImportSessionItemRecord(token) ?: return null
    }
    val rowTokens = shellCodecSplitList(fields[5]) ?: return null
    val rows = ArrayList<ImportSessionUnprovenRow>()
    for (token in rowTokens) {
        rows += decodeImportSessionUnprovenRow(token) ?: return null
    }
    return ImportSessionRecovery(
        inputRef = fields[0],
        formatId = fields[1],
        expectedRecordCount = expectedRecordCount,
        createdAt = fields[3],
        items = items,
        unprovenRows = rows,
        unlocatedRecordCount = fields[6].toLongOrNull() ?: return null,
    )
}

private fun encodeImportSessionItemRecord(item: ImportSessionItemRecord): String =
    shellCodecJoin(
        listOf(
            item.recordOrdinal.toString(),
            item.disposition.name,
            shellCodecBool(item.selected),
            shellCodecNullable(item.intakeRequestId),
            shellCodecNullable(item.sourceId),
            shellCodecNullable(item.reviewMarker),
            shellCodecNullable(item.diagnosticCode),
            shellCodecNullable(item.diagnosticSeverity),
            shellCodecNullable(item.diagnosticScope),
            shellCodecNullable(item.diagnosticFieldRole),
            item.provenance.name,
            shellCodecNullable(item.confirmedTransactionId),
            shellCodecNullable(item.confirmedAt),
            shellCodecNullable(item.confirmedEffective?.let(::shellCodecBool)),
        ),
    )

private fun decodeImportSessionItemRecord(encoded: String): ImportSessionItemRecord? {
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 14) return null
    val nullableIndexes = listOf(3, 4, 5, 6, 7, 8, 9, 11, 12, 13)
    if (nullableIndexes.any { !shellCodecIsValidNullable(fields[it]) }) return null
    val disposition =
        ImportSessionItemDisposition.entries.firstOrNull { it.name == fields[1] } ?: return null
    val provenance =
        ImportSessionItemProvenance.entries.firstOrNull { it.name == fields[10] } ?: return null
    val selected = shellCodecDecodeBool(fields[2]) ?: return null
    val confirmedEffectiveField = shellCodecDecodeNullable(fields[13])
    val confirmedEffective = confirmedEffectiveField?.let { shellCodecDecodeBool(it) ?: return null }
    return ImportSessionItemRecord(
        recordOrdinal = fields[0].toIntOrNull() ?: return null,
        disposition = disposition,
        selected = selected,
        intakeRequestId = shellCodecDecodeNullable(fields[3]),
        sourceId = shellCodecDecodeNullable(fields[4]),
        reviewMarker = shellCodecDecodeNullable(fields[5]),
        diagnosticCode = shellCodecDecodeNullable(fields[6]),
        diagnosticSeverity = shellCodecDecodeNullable(fields[7]),
        diagnosticScope = shellCodecDecodeNullable(fields[8]),
        diagnosticFieldRole = shellCodecDecodeNullable(fields[9]),
        provenance = provenance,
        confirmedTransactionId = shellCodecDecodeNullable(fields[11]),
        confirmedAt = shellCodecDecodeNullable(fields[12]),
        confirmedEffective = confirmedEffective,
    )
}

private fun encodeImportSessionUnprovenRow(row: ImportSessionUnprovenRow): String = shellCodecJoin(listOf(row.recordOrdinal.toString(), row.sourceId))

private fun decodeImportSessionUnprovenRow(encoded: String): ImportSessionUnprovenRow? {
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 2) return null
    return ImportSessionUnprovenRow(
        recordOrdinal = fields[0].toIntOrNull() ?: return null,
        sourceId = fields[1],
    )
}
