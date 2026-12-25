package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDecisionDraftClearResult
import com.unifiedledger.application.ImportDecisionDraftInput
import com.unifiedledger.application.ImportDecisionDraftPort
import com.unifiedledger.application.ImportDecisionDraftReadResult
import com.unifiedledger.application.ImportDecisionDraftWriteResult
import com.unifiedledger.application.ImportMappingDimension
import com.unifiedledger.application.ImportMappingPort
import com.unifiedledger.application.ImportMappingRecord
import com.unifiedledger.application.ImportMappingWriteResult
import com.unifiedledger.application.ImportSessionSelectionPort
import com.unifiedledger.application.ImportSessionSelectionRecord
import com.unifiedledger.application.ImportSessionSelectionWriteResult
import com.unifiedledger.domain.LedgerId

internal class FakeDecisionDraftPort : ImportDecisionDraftPort {
    val stored = mutableMapOf<ImportCandidateId, com.unifiedledger.application.ImportDecisionDraft>()
    private var nextRevision = 1L
    var beforeSave: ((ImportCandidateId, ImportDecisionDraftInput, Long?) -> Unit)? = null

    override fun load(
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
    ): ImportDecisionDraftReadResult =
        stored[candidateId]?.let { ImportDecisionDraftReadResult.Found(it) }
            ?: ImportDecisionDraftReadResult.Absent

    override fun save(
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
        input: ImportDecisionDraftInput,
        expectedRevision: Long?,
        updatedAt: String,
    ): ImportDecisionDraftWriteResult {
        beforeSave?.invoke(candidateId, input, expectedRevision)
        val existing = stored[candidateId]
        if (expectedRevision == null && existing != null) return ImportDecisionDraftWriteResult.RevisionConflict
        if (expectedRevision != null && existing?.revision != expectedRevision) {
            return ImportDecisionDraftWriteResult.RevisionConflict
        }
        val revision = nextRevision++
        stored[candidateId] =
            com.unifiedledger.application.ImportDecisionDraft(
                candidateId = candidateId,
                input = input,
                revision = revision,
                updatedAt = updatedAt,
            )
        return ImportDecisionDraftWriteResult.Saved(revision)
    }

    override fun clear(
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
        expectedRevision: Long,
    ): ImportDecisionDraftClearResult {
        val existing = stored[candidateId] ?: return ImportDecisionDraftClearResult.Absent
        if (existing.revision != expectedRevision) return ImportDecisionDraftClearResult.RevisionConflict
        stored.remove(candidateId)
        return ImportDecisionDraftClearResult.Cleared
    }
}

internal class FakeSelectionPort : ImportSessionSelectionPort {
    val records = mutableMapOf<Triple<LedgerId, String, Int>, ImportSessionSelectionRecord>()

    override fun readSelection(
        ledgerId: LedgerId,
        inputRef: String,
        recordOrdinal: Int,
    ): ImportSessionSelectionRecord? = records[Triple(ledgerId, inputRef, recordOrdinal)]

    override fun recordSelection(
        ledgerId: LedgerId,
        inputRef: String,
        recordOrdinal: Int,
        selected: Boolean,
    ): ImportSessionSelectionWriteResult {
        val key = Triple(ledgerId, inputRef, recordOrdinal)
        val existing = records[key]
        records[key] = ImportSessionSelectionRecord(defaultSelected = existing?.defaultSelected ?: selected, overrideSelected = selected)
        return ImportSessionSelectionWriteResult.Recorded(selected)
    }
}

internal class FakeMappingPort : ImportMappingPort {
    val records = mutableMapOf<Pair<ImportMappingDimension, String>, ImportMappingRecord>()

    override fun readMapping(
        ledgerId: LedgerId,
        dimension: ImportMappingDimension,
        semanticKey: String,
    ): ImportMappingRecord? = records[dimension to semanticKey]

    override fun recordMapping(
        ledgerId: LedgerId,
        record: ImportMappingRecord,
    ): ImportMappingWriteResult {
        records[record.dimension to record.semanticKey] = record
        return ImportMappingWriteResult.Recorded
    }

    override fun recordMappings(
        ledgerId: LedgerId,
        records: List<ImportMappingRecord>,
    ): ImportMappingWriteResult {
        records.forEach { record -> this.records[record.dimension to record.semanticKey] = record }
        return ImportMappingWriteResult.Recorded
    }
}
