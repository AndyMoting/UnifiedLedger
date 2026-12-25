package com.unifiedledger.ui.shell

import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun darkImportLoadSessions(
    leaseScope: LedgerLeaseScope,
    pageSize: Int,
    afterInputRef: String?,
): DarkImportSessionsResult {
    val loaded =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedCurrentGraph { facade, generation ->
                            val port = facade.importSessionManagement
                            if (port == null) {
                                DarkImportSessionsResult.Unavailable(DARK_IMPORT_SESSION_UNAVAILABLE_MESSAGE)
                            } else {
                                val size = if (pageSize > 0) pageSize.toLong() else DARK_IMPORT_SESSION_PAGE_SIZE.toLong()
                                val cursor = afterInputRef?.takeIf { it.isNotEmpty() } ?: ""
                                val page = port.loadSessionPage(facade.ledgerId, size, cursor)
                                DarkImportSessionsResult.Loaded(
                                    sessions = page.sessions,
                                    nextAfterInputRef = page.nextAfterInputRef,
                                    generation = generation,
                                )
                            }
                        }
                ) {
                    LeaseOutcome.NotReady -> DarkImportSessionsResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)
                    is LeaseOutcome.Completed -> {
                        val value = outcome.value
                        if (value is DarkImportSessionsResult.Loaded && !leaseScope.isCurrentGeneration(outcome.generation)) {
                            DarkImportSessionsResult.Unavailable(DARK_IMPORT_GENERATION_CHANGED_MESSAGE)
                        } else {
                            value
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkImportSessionsResult.Unavailable(DARK_IMPORT_SESSION_READ_FAILED_MESSAGE)
            }
        }
    return if (
        loaded is DarkImportSessionsResult.Loaded &&
        loaded.generation != null &&
        !leaseScope.isCurrentGeneration(loaded.generation)
    ) {
        DarkImportSessionsResult.Unavailable(DARK_IMPORT_GENERATION_CHANGED_MESSAGE)
    } else {
        loaded
    }
}

internal suspend fun darkImportLoadSessionDetail(
    leaseScope: LedgerLeaseScope,
    inputRef: String,
): DarkImportSessionDetailResult {
    val loaded =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedCurrentGraph { facade, generation ->
                            val port = facade.importSessionManagement
                            if (port == null) {
                                DarkImportSessionDetailResult.Unavailable(DARK_IMPORT_SESSION_UNAVAILABLE_MESSAGE)
                            } else {
                                when (val detail = port.loadSessionDetail(facade.ledgerId, inputRef)) {
                                    null -> DarkImportSessionDetailResult.Absent
                                    else -> DarkImportSessionDetailResult.Found(detail, generation = generation)
                                }
                            }
                        }
                ) {
                    LeaseOutcome.NotReady -> DarkImportSessionDetailResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)
                    is LeaseOutcome.Completed -> {
                        val value = outcome.value
                        if (value is DarkImportSessionDetailResult.Found && !leaseScope.isCurrentGeneration(outcome.generation)) {
                            DarkImportSessionDetailResult.Unavailable(DARK_IMPORT_GENERATION_CHANGED_MESSAGE)
                        } else {
                            value
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkImportSessionDetailResult.Unavailable(DARK_IMPORT_SESSION_DETAIL_READ_FAILED_MESSAGE)
            }
        }
    return if (
        loaded is DarkImportSessionDetailResult.Found &&
        loaded.generation != null &&
        !leaseScope.isCurrentGeneration(loaded.generation)
    ) {
        DarkImportSessionDetailResult.Unavailable(DARK_IMPORT_GENERATION_CHANGED_MESSAGE)
    } else {
        loaded
    }
}

internal suspend fun darkImportPreviewSessionUndo(
    leaseScope: LedgerLeaseScope,
    inputRef: String,
): DarkImportSessionUndoPreviewResult =
    withContext(Dispatchers.IO) {
        try {
            when (
                val outcome =
                    leaseScope.leasedCurrentGraph { facade, generation ->
                        val useCase = facade.importSessionUndoPreview
                        if (useCase == null) {
                            DarkImportSessionUndoPreviewResult.Unavailable(DARK_IMPORT_SESSION_UNDO_UNAVAILABLE_MESSAGE)
                        } else {
                            DarkImportSessionUndoPreviewResult.Loaded(
                                preview = useCase.execute(facade.ledgerId, inputRef),
                                previewGeneration = generation,
                            )
                        }
                    }
            ) {
                LeaseOutcome.NotReady -> DarkImportSessionUndoPreviewResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)
                is LeaseOutcome.Completed -> {
                    val result = outcome.value
                    if (
                        result is DarkImportSessionUndoPreviewResult.Loaded &&
                        !leaseScope.isCurrentGeneration(outcome.generation)
                    ) {
                        DarkImportSessionUndoPreviewResult.Unavailable(DARK_IMPORT_GENERATION_CHANGED_MESSAGE)
                    } else {
                        result
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            DarkImportSessionUndoPreviewResult.Unavailable(DARK_IMPORT_SESSION_UNDO_PREVIEW_FAILED_MESSAGE)
        }
    }
