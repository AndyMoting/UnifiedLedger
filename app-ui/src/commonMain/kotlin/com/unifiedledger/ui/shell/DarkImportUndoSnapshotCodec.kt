package com.unifiedledger.ui.shell

import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ImportSessionUndoBlock
import com.unifiedledger.application.ImportSessionUndoBlockKind
import com.unifiedledger.application.ImportSessionUndoMember
import com.unifiedledger.application.ImportSessionUndoPreviewResult
import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.LedgerId

// ---- import-session undo snapshot

/**
 * Tiny bounded handoff for an authorized whole-batch undo operation. The Android Bundle only ever
 * carries this ~200-byte handle (never the up-to-10,000 member authorization list); the exact
 * request/detail/preview stay inside [DarkPendingOperationsHost] memory.
 */
internal data class DarkImportSessionUndoRestoreHandle(
    val opId: String,
    val ledgerId: String,
    val requestId: String,
    val sessionId: String,
    val previewGeneration: Int?,
    val memberCount: Int,
    val authMarker: String,
)

internal fun darkEncodeImportSessionUndoRestoreHandle(handle: DarkImportSessionUndoRestoreHandle): String =
    shellCodecJoin(
        listOf(
            "UOS2",
            handle.opId,
            handle.ledgerId,
            handle.requestId,
            handle.sessionId,
            shellCodecNullable(handle.previewGeneration?.toString()),
            handle.memberCount.toString(),
            handle.authMarker,
        ),
    )

internal fun darkDecodeImportSessionUndoRestoreHandle(encoded: String): DarkImportSessionUndoRestoreHandle? {
    if (encoded.isEmpty()) return null
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 8 || fields[0] != "UOS2") return null
    val opId = fields[1]
    val ledgerId = fields[2]
    val requestId = fields[3]
    val sessionId = fields[4]
    if (opId.isEmpty() || ledgerId.isEmpty() || requestId.isEmpty() || sessionId.isEmpty()) return null
    if (opId != requestId) return null
    if (!shellCodecIsValidNullable(fields[5])) return null
    val previewGeneration =
        shellCodecDecodeNullable(fields[5])?.let { token ->
            token.toIntOrNull()?.takeIf { it >= 0 } ?: return null
        }
    val memberCount = fields[6].toIntOrNull() ?: return null
    if (memberCount <= 0) return null
    if (fields[7] != DARK_IMPORT_SESSION_UNDO_AUTH_MARKER) return null
    return DarkImportSessionUndoRestoreHandle(
        opId = opId,
        ledgerId = ledgerId,
        requestId = requestId,
        sessionId = sessionId,
        previewGeneration = previewGeneration,
        memberCount = memberCount,
        authMarker = fields[7],
    )
}

internal fun darkImportSessionUndoHandleForSnapshot(
    snapshot: DarkImportSessionUndoOperationSnapshot,
): DarkImportSessionUndoRestoreHandle? {
    val request = snapshot.request
    if (request.ledgerId.value.isEmpty() || request.requestId.value.isEmpty() || request.inputRef.isEmpty()) {
        return null
    }
    if (request.members.isEmpty() || !request.members.all(::darkImportSessionUndoMemberValid)) return null
    return DarkImportSessionUndoRestoreHandle(
        opId = request.requestId.value,
        ledgerId = request.ledgerId.value,
        requestId = request.requestId.value,
        sessionId = request.inputRef,
        previewGeneration = snapshot.previewGeneration,
        memberCount = request.members.size,
        authMarker = DARK_IMPORT_SESSION_UNDO_AUTH_MARKER,
    )
}

internal fun darkImportSessionUndoHandleMatchesSnapshot(
    handle: DarkImportSessionUndoRestoreHandle,
    snapshot: DarkImportSessionUndoOperationSnapshot,
): Boolean {
    if (handle.authMarker != DARK_IMPORT_SESSION_UNDO_AUTH_MARKER) return false
    val request = snapshot.request
    if (request.ledgerId.value != handle.ledgerId) return false
    if (request.requestId.value != handle.requestId || request.requestId.value != handle.opId) return false
    if (request.inputRef != handle.sessionId) return false
    if (snapshot.previewGeneration != handle.previewGeneration) return false
    if (request.members.size != handle.memberCount || request.members.isEmpty()) return false
    return request.members.all(::darkImportSessionUndoMemberValid)
}

internal fun darkImportSessionUndoMemberValid(member: ImportSessionUndoMember): Boolean =
    member.candidateId.isNotBlank() &&
        member.transactionId.isNotBlank() &&
        member.authorizedRouteSequence >= 0L &&
        member.voidSequence >= 0L &&
        member.initialVersionId?.isNotEmpty() != false

internal fun darkEncodeImportSessionUndoOperationSnapshot(
    snapshot: DarkImportSessionUndoOperationSnapshot,
): String =
    shellCodecJoin(
        listOf(
            "UOS1",
            encodeImportSessionUndoRequest(snapshot.request),
            shellCodecNullable(snapshot.previewGeneration?.toString()),
            shellCodecNullable(snapshot.message),
            snapshot.selectedInputRef,
            shellCodecNullable(snapshot.detail?.let(::encodeImportSessionDetail)),
            shellCodecNullable(snapshot.undoPreview?.let(::encodeImportSessionUndoPreview)),
        ),
    )

internal fun darkDecodeImportSessionUndoOperationSnapshot(
    encoded: String,
): DarkImportSessionUndoOperationSnapshot? {
    if (encoded.isEmpty()) return null
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 7 || fields[0] != "UOS1") return null
    val request = decodeImportSessionUndoRequest(fields[1]) ?: return null
    if (!shellCodecIsValidNullable(fields[2]) || !shellCodecIsValidNullable(fields[3])) return null
    val previewGeneration =
        shellCodecDecodeNullable(fields[2])?.let { token -> token.toIntOrNull()?.takeIf { it >= 0 } ?: return null }
    val message = shellCodecDecodeNullable(fields[3])
    if (!shellCodecIsValidNullable(fields[5]) || !shellCodecIsValidNullable(fields[6])) return null
    val detail = shellCodecDecodeNullable(fields[5])?.let { token -> decodeImportSessionDetail(token) ?: return null }
    val undoPreview =
        shellCodecDecodeNullable(fields[6])?.let { token -> decodeImportSessionUndoPreview(token) ?: return null }
    return DarkImportSessionUndoOperationSnapshot(
        request = request,
        previewGeneration = previewGeneration,
        message = message,
        selectedInputRef = fields[4],
        detail = detail,
        undoPreview = undoPreview,
    )
}

private fun encodeImportSessionUndoRequest(request: ImportSessionUndoRequest): String =
    shellCodecJoin(
        listOf(
            "ur",
            request.ledgerId.value,
            request.requestId.value,
            request.inputRef,
            shellCodecJoinList(request.members.map(::encodeImportSessionUndoMember)),
            DARK_IMPORT_SESSION_UNDO_AUTH_MARKER,
        ),
    )

private fun decodeImportSessionUndoRequest(encoded: String): ImportSessionUndoRequest? {
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 6 || fields[0] != "ur") return null
    if (fields[1].isEmpty() || fields[2].isEmpty() || fields[3].isEmpty()) return null
    if (fields[5] != DARK_IMPORT_SESSION_UNDO_AUTH_MARKER) return null
    val memberTokens = shellCodecSplitList(fields[4]) ?: return null
    if (memberTokens.isEmpty()) return null
    val members = ArrayList<ImportSessionUndoMember>()
    for (token in memberTokens) {
        members += decodeImportSessionUndoMember(token) ?: return null
    }
    if (!members.all(::darkImportSessionUndoMemberValid)) return null
    return ImportSessionUndoRequest(
        ledgerId = LedgerId(fields[1]),
        requestId = RequestId(fields[2]),
        inputRef = fields[3],
        members = members,
        confirmation = ExplicitManualSave,
    )
}

private fun encodeImportSessionUndoMember(member: ImportSessionUndoMember): String =
    shellCodecJoin(
        listOf(
            member.candidateId,
            member.transactionId,
            shellCodecNullable(member.initialVersionId),
            member.authorizedRouteSequence.toString(),
            member.voidSequence.toString(),
        ),
    )

private fun decodeImportSessionUndoMember(encoded: String): ImportSessionUndoMember? {
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 5 || !shellCodecIsValidNullable(fields[2])) return null
    return ImportSessionUndoMember(
        candidateId = fields[0],
        transactionId = fields[1],
        initialVersionId = shellCodecDecodeNullable(fields[2]),
        authorizedRouteSequence = fields[3].toLongOrNull() ?: return null,
        voidSequence = fields[4].toLongOrNull() ?: return null,
    )
}

private fun encodeImportSessionUndoBlock(block: ImportSessionUndoBlock): String =
    shellCodecJoin(
        listOf(
            block.kind.name,
            shellCodecNullable(block.candidateId),
            shellCodecNullable(block.transactionId),
        ),
    )

private fun decodeImportSessionUndoBlock(encoded: String): ImportSessionUndoBlock? {
    val fields = shellCodecSplit(encoded) ?: return null
    if (fields.size != 3 || !shellCodecIsValidNullable(fields[1]) || !shellCodecIsValidNullable(fields[2])) return null
    val kind = ImportSessionUndoBlockKind.entries.firstOrNull { it.name == fields[0] } ?: return null
    return ImportSessionUndoBlock(
        kind = kind,
        candidateId = shellCodecDecodeNullable(fields[1]),
        transactionId = shellCodecDecodeNullable(fields[2]),
    )
}

private fun encodeImportSessionUndoPreview(preview: ImportSessionUndoPreviewResult): String =
    when (preview) {
        is ImportSessionUndoPreviewResult.Available ->
            shellCodecJoin(
                listOf(
                    "uA",
                    preview.scopeId,
                    preview.fingerprint,
                    shellCodecJoinList(preview.members.map(::encodeImportSessionUndoMember)),
                    shellCodecJoinList(preview.blocks.map(::encodeImportSessionUndoBlock)),
                ),
            )
        is ImportSessionUndoPreviewResult.SessionNotFound ->
            shellCodecJoin(listOf("uS", preview.ledgerId.value, preview.inputRef))
        ImportSessionUndoPreviewResult.NothingToUndo -> shellCodecJoin(listOf("uN"))
    }

private fun decodeImportSessionUndoPreview(encoded: String): ImportSessionUndoPreviewResult? {
    val fields = shellCodecSplit(encoded) ?: return null
    return when {
        fields.size == 5 && fields[0] == "uA" -> {
            val memberTokens = shellCodecSplitList(fields[3]) ?: return null
            val members = ArrayList<ImportSessionUndoMember>()
            for (token in memberTokens) {
                members += decodeImportSessionUndoMember(token) ?: return null
            }
            val blockTokens = shellCodecSplitList(fields[4]) ?: return null
            val blocks = ArrayList<ImportSessionUndoBlock>()
            for (token in blockTokens) {
                blocks += decodeImportSessionUndoBlock(token) ?: return null
            }
            ImportSessionUndoPreviewResult.Available(
                scopeId = fields[1],
                fingerprint = fields[2],
                members = members,
                blocks = blocks,
            )
        }
        fields.size == 3 && fields[0] == "uS" ->
            ImportSessionUndoPreviewResult.SessionNotFound(
                ledgerId = LedgerId(fields[1]),
                inputRef = fields[2],
            )
        fields.size == 1 && fields[0] == "uN" -> ImportSessionUndoPreviewResult.NothingToUndo
        else -> null
    }
}
