package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportSessionDetail
import com.unifiedledger.application.ImportSessionListItem
import com.unifiedledger.application.ImportSessionUndoPreviewResult
import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.application.ImportSessionUndoResult
import com.unifiedledger.ui.Generation

// ---- Feature #6A: import-session management & whole-batch undo seam ----

public const val DARK_IMPORT_SESSION_PAGE_SIZE: Int = 20

internal const val DARK_IMPORT_SESSION_UNAVAILABLE_MESSAGE = "当前版本暂不支持导入记录管理"
internal const val DARK_IMPORT_SESSION_READ_FAILED_MESSAGE = "导入记录读取失败，请稍后再试"
internal const val DARK_IMPORT_SESSION_DETAIL_READ_FAILED_MESSAGE = "导入记录详情读取失败，请稍后再试"
internal const val DARK_IMPORT_SESSION_UNDO_PREVIEW_FAILED_MESSAGE = "整批撤销校验失败，请稍后再试"
internal const val DARK_IMPORT_SESSION_UNDO_UNAVAILABLE_MESSAGE = "当前版本暂不支持整批撤销"
internal const val DARK_IMPORT_UNKNOWN_SAFETY_WARNING = "提交结果尚未确认，请先点「核对状态」，不要重复提交。"
internal const val DARK_IMPORT_SESSION_UNDO_UNKNOWN_MESSAGE = DARK_IMPORT_UNKNOWN_SAFETY_WARNING
internal const val DARK_IMPORT_SESSION_UNDO_FAILED_MESSAGE = "整批撤销失败，请稍后再试"
internal const val DARK_IMPORT_GENERATION_CHANGED_MESSAGE = "账本数据已更新，请重新读取后再试"
internal const val DARK_IMPORT_STALE_PREVIEW_MESSAGE = "账本已更新，本次提交未发出，请重新读取后再试"
internal const val DARK_IMPORT_LEDGER_CHANGED_MESSAGE = "当前账本已切换，请切回原账本后再核对状态"
internal const val DARK_IMPORT_SESSION_UNDO_CANCELLED_MESSAGE = "已取消提交，未发出请求，请重新确认"
internal const val DARK_ROUTE_REPLACEMENT_CANCELLED_MESSAGE = "已取消提交，未发出请求，请重新确认"

sealed interface DarkImportSessionsResult {
    data class Loaded(
        val sessions: List<ImportSessionListItem>,
        val nextAfterInputRef: String?,
        val generation: Generation? = null,
    ) : DarkImportSessionsResult

    data class Unavailable(
        val message: String,
    ) : DarkImportSessionsResult
}

sealed interface DarkImportSessionDetailResult {
    data class Found(
        val detail: ImportSessionDetail,
        val generation: Generation? = null,
    ) : DarkImportSessionDetailResult

    data object Absent : DarkImportSessionDetailResult

    data class Unavailable(
        val message: String,
    ) : DarkImportSessionDetailResult
}

sealed interface DarkImportSessionUndoPreviewResult {
    data class Loaded(
        val preview: ImportSessionUndoPreviewResult,
        val previewGeneration: Generation? = null,
    ) : DarkImportSessionUndoPreviewResult

    data class Unavailable(
        val message: String,
    ) : DarkImportSessionUndoPreviewResult
}

sealed interface DarkImportSessionUndoExecutionResult {
    data class Completed(
        val result: ImportSessionUndoResult,
        val executionGeneration: Generation? = null,
    ) : DarkImportSessionUndoExecutionResult

    data class UnknownCommit(
        val savedRequest: ImportSessionUndoRequest,
        val message: String,
        val diagnostic: String? = null,
    ) : DarkImportSessionUndoExecutionResult

    /** The runtime proved nothing was sent (not Ready, the ledger changed, or the commit use case is unwired). */
    data class NotSent(
        val message: String,
    ) : DarkImportSessionUndoExecutionResult

    /** The preview generation was stale BEFORE any command ran: proven zero writes. */
    data class StalePreview(
        val message: String = DARK_IMPORT_STALE_PREVIEW_MESSAGE,
    ) : DarkImportSessionUndoExecutionResult
}
