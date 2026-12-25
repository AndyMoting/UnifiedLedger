package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportIntakeRecordDisposition
import com.unifiedledger.application.ImportIntakeRecordSummary
import com.unifiedledger.application.SelfEntryPrefill
import com.unifiedledger.ui.ImportIntakePipelineOutcome
import com.unifiedledger.ui.ImportIntakeSessionSummary
import com.unifiedledger.ui.importIntakeRecordLines
import com.unifiedledger.ui.importIntakeSessionLines

internal fun darkSelfEntryPrefillsFromOutcome(
    outcome: ImportFileIntakeOutcome,
): Map<ImportCandidateId, SelfEntryPrefill> {
    val records =
        when (outcome) {
            is ImportFileIntakeOutcome.Accepted -> outcome.records
            is ImportFileIntakeOutcome.NoChangeAll -> outcome.records
            is ImportFileIntakeOutcome.Rejected -> emptyList()
        }
    return records
        .mapNotNull { record ->
            val candidateId = record.candidateId ?: return@mapNotNull null
            val prefill = record.selfEntryPrefill ?: return@mapNotNull null
            candidateId to prefill
        }.toMap()
}

internal fun darkImportIntakeSummaryLines(
    displayName: String,
    result: DarkImportIntakeResult,
): List<String> =
    when (result) {
        is DarkImportIntakeResult.Intaken ->
            importIntakeSessionLines(
                ImportIntakeSessionSummary(
                    displayName = displayName,
                    inputRef = result.sessionInputRef.orEmpty(),
                    outcome = ImportIntakePipelineOutcome.Intaken(result.outcome),
                ),
            )
        is DarkImportIntakeResult.ExceedsLimit ->
            importIntakeSessionLines(
                ImportIntakeSessionSummary(
                    displayName = displayName,
                    inputRef = "",
                    outcome = ImportIntakePipelineOutcome.ReadExceedsLimit(result.actualBytes),
                ),
            )
        is DarkImportIntakeResult.ReadFailed ->
            importIntakeSessionLines(
                ImportIntakeSessionSummary(
                    displayName = displayName,
                    inputRef = "",
                    outcome = ImportIntakePipelineOutcome.ReadFailed(result.reason),
                ),
            )
        is DarkImportIntakeResult.Unavailable -> listOf(result.message)
    }

internal fun darkImportRejectedRecordLines(
    result: DarkImportIntakeResult,
    displayLimit: Int = 50,
): List<String> {
    val rejected = darkImportRejectedRecords(result)
    if (rejected.isEmpty()) return emptyList()
    return importIntakeRecordLines(rejected, displayLimit = displayLimit)
}

internal fun darkImportRejectedRecordCount(result: DarkImportIntakeResult): Int = darkImportRejectedRecords(result).size

private fun darkImportRejectedRecords(result: DarkImportIntakeResult): List<ImportIntakeRecordSummary> {
    val records =
        when (result) {
            is DarkImportIntakeResult.Intaken ->
                when (val outcome = result.outcome) {
                    is ImportFileIntakeOutcome.Accepted -> outcome.records
                    is ImportFileIntakeOutcome.NoChangeAll -> outcome.records
                    is ImportFileIntakeOutcome.Rejected -> emptyList()
                }
            is DarkImportIntakeResult.ExceedsLimit,
            is DarkImportIntakeResult.ReadFailed,
            is DarkImportIntakeResult.Unavailable,
            -> emptyList()
        }
    return records.filter {
        it.disposition == ImportIntakeRecordDisposition.PARSER_REJECTED ||
            it.disposition == ImportIntakeRecordDisposition.INTAKE_REJECTED
    }
}
