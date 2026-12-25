package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId

internal fun darkEncodeSelectionOverrides(overrides: Map<ImportCandidateId, DarkSelectionOverrideSnapshot>): String =
    if (overrides.isEmpty()) {
        ""
    } else {
        overrides.entries.joinToString("\n") { (candidateId, snapshot) ->
            darkSaveEscape(candidateId.value) +
                "=" +
                darkJoinFields(
                    listOf(
                        if (snapshot.selected) "1" else "0",
                        snapshot.editVersion.toString(),
                        if (snapshot.dirty) "1" else "0",
                    ),
                )
        }
    }

internal fun darkDecodeSelectionOverrides(value: String): Map<ImportCandidateId, DarkSelectionOverrideSnapshot> {
    if (value.isBlank()) return emptyMap()
    val result = LinkedHashMap<ImportCandidateId, DarkSelectionOverrideSnapshot>()
    for (line in value.split('\n')) {
        if (line.isEmpty()) continue
        val separator = line.indexOf('=')
        if (separator <= 0) continue
        val candidateId = ImportCandidateId(darkSaveUnescape(line.substring(0, separator)))
        val fields = darkSplitFields(line.substring(separator + 1))
        if (fields.size < 3) continue
        val editVersion = fields[1].toLongOrNull() ?: continue
        result[candidateId] =
            DarkSelectionOverrideSnapshot(
                selected = fields[0] == "1",
                editVersion = editVersion,
                dirty = fields[2] == "1",
            )
    }
    return result
}
