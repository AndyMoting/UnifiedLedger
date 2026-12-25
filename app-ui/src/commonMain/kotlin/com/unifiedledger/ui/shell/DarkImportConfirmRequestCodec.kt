package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity

internal fun darkEncodeConfirmRequest(request: ImportCandidateConfirmRequest): String =
    darkJoinFields(
        buildList {
            add(request.identity.ledgerId.value)
            add(request.identity.requestId.value)
            add(request.candidateId.value)
            add(request.expectedContentHash)
            add(request.explicitConfirmedAt.orEmpty())
            add(request.routeSequence?.toString().orEmpty())
            add(request.displayNote.orEmpty())
            addAll(darkEncodeDecisionFields(request.decisionFields))
        },
    )

internal fun darkDecodeConfirmRequest(value: String): ImportCandidateConfirmRequest? {
    if (value.isEmpty()) return null
    val fields = darkSplitFields(value)
    if (fields.size < 8) return null
    val decisionFields = darkDecodeDecisionFields(fields.subList(7, fields.size)) ?: return null
    return try {
        ImportCandidateConfirmRequest(
            identity = ImportRequestIdentity(com.unifiedledger.domain.LedgerId(fields[0]), ImportRequestId(fields[1])),
            candidateId = ImportCandidateId(fields[2]),
            expectedContentHash = fields[3],
            explicitConfirmedAt = fields[4].takeIf { it.isNotEmpty() },
            decisionFields = decisionFields,
            routeSequence = fields[5].toIntOrNull(),
            displayNote = fields[6].takeIf { it.isNotEmpty() },
        )
    } catch (_: Exception) {
        null
    }
}
