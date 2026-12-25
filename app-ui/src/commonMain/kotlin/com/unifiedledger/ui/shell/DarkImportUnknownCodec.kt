package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId

internal fun darkEncodeUnknownRequests(requests: Map<ImportCandidateId, ImportCandidateConfirmRequest>): String =
    if (requests.isEmpty()) {
        ""
    } else {
        requests.entries.joinToString("\n") { (candidateId, request) ->
            darkSaveEscape(candidateId.value) + "=" + darkEncodeConfirmRequest(request)
        }
    }

internal fun darkDecodeUnknownRequests(value: String): Map<ImportCandidateId, ImportCandidateConfirmRequest> {
    if (value.isBlank()) return emptyMap()
    val result = LinkedHashMap<ImportCandidateId, ImportCandidateConfirmRequest>()
    for (line in value.split('\n')) {
        if (line.isEmpty()) continue
        val separator = line.indexOf('=')
        if (separator <= 0) continue
        val key = ImportCandidateId(darkSaveUnescape(line.substring(0, separator)))
        val request = darkDecodeConfirmRequest(line.substring(separator + 1)) ?: continue
        result[key] = request
    }
    return result
}

internal fun darkEncodeUnknownRouteRequests(requests: Map<ImportCandidateId, ImportRequestId?>): String =
    if (requests.isEmpty()) {
        ""
    } else {
        requests.entries.joinToString("\n") { (candidateId, requestId) ->
            darkSaveEscape(candidateId.value) + "=" + darkSaveEscape(requestId?.value.orEmpty())
        }
    }

internal fun darkDecodeUnknownRouteRequests(value: String): Map<ImportCandidateId, ImportRequestId?> {
    if (value.isBlank()) return emptyMap()
    val result = LinkedHashMap<ImportCandidateId, ImportRequestId?>()
    for (line in value.split('\n')) {
        if (line.isEmpty()) continue
        val separator = line.indexOf('=')
        if (separator <= 0) continue
        val key = ImportCandidateId(darkSaveUnescape(line.substring(0, separator)))
        val routeId = darkSaveUnescape(line.substring(separator + 1)).takeIf { it.isNotEmpty() }?.let(::ImportRequestId)
        result[key] = routeId
    }
    return result
}
