package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportFileIntakeInput
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportFormatAvailability
import com.unifiedledger.application.ImportFormatCapabilities
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.ui.BoundedFileRead
import com.unifiedledger.ui.ImportFilePickRequest
import com.unifiedledger.ui.ImportFilePickResult
import com.unifiedledger.ui.ImportTemplateDownloadResult
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.PickedImportFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

private inline fun <T> importCapabilityOrNull(read: () -> T): T? =
    try {
        read()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

internal fun darkImportAvailableFormats(leaseScope: LedgerLeaseScope): List<DarkImportFormatOption> {
    val platform = leaseScope.importPlatformKind ?: return emptyList()
    return ImportFormatCapabilities.ALL.mapNotNull { descriptor ->
        val availability = importCapabilityOrNull { descriptor.availabilityOn(platform) }
        if (availability == ImportFormatAvailability.AVAILABLE) {
            DarkImportFormatOption(
                formatId = descriptor.identifier,
                label = descriptor.displayName,
                available = true,
            )
        } else {
            null
        }
    }
}

internal fun darkImportSubscribePickResults(
    leaseScope: LedgerLeaseScope,
    listener: ((ImportFilePickResult) -> Unit)?,
): () -> Unit {
    val channel = leaseScope.importPickResultChannel ?: return {}
    channel.subscribe(listener)
    return { if (listener != null) channel.subscribe(null) }
}

internal fun darkImportTemplateDownloadAvailable(leaseScope: LedgerLeaseScope): Boolean = leaseScope.importTemplateTargetPort != null

internal fun darkImportLaunchTemplateDownload(leaseScope: LedgerLeaseScope): Boolean {
    val port = leaseScope.importTemplateTargetPort ?: return false
    return try {
        port.writeTemplate()
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        false
    }
}

internal fun darkImportSubscribeTemplateResults(
    leaseScope: LedgerLeaseScope,
    listener: (ImportTemplateDownloadResult) -> Unit,
): () -> Unit {
    val channel = leaseScope.importTemplateResultChannel ?: return {}
    channel.subscribe(listener)
    return { channel.subscribe(null) }
}

internal fun darkImportLaunchFilePick(
    leaseScope: LedgerLeaseScope,
    format: ImportFormatId,
): Boolean {
    val port = leaseScope.importFilePickPort ?: return false
    val platform = leaseScope.importPlatformKind ?: return false
    val descriptor = importCapabilityOrNull { ImportFormatCapabilities.byIdentifier(format) } ?: return false
    if (importCapabilityOrNull { descriptor.availabilityOn(platform) } != ImportFormatAvailability.AVAILABLE) {
        return false
    }
    return try {
        port.launch(ImportFilePickRequest(format, descriptor.mimeFilters))
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        false
    }
}

internal suspend fun darkImportIntakePickedFile(
    leaseScope: LedgerLeaseScope,
    format: ImportFormatId,
    file: PickedImportFile,
    onProgress: (DarkImportProgress) -> Unit = {},
): DarkImportIntakeResult {
    // Stage 1 is announced on the caller's dispatcher and yields so the intake card can repaint
    // before the bounded file read starts on the IO dispatcher.
    onProgress(DarkImportProgress(DarkImportParseStage.READING_FILE))
    yield()
    val outcome =
        withContext(Dispatchers.IO) {
            try {
                leaseScope.leasedCurrentGraphSuspend { facade, _ -> darkImportIntakeInLease(facade, format, file, onProgress) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        }
    // Yield once more so a staged transition (dedup / preview) can land before the result is
    // folded into the controller state on the caller's dispatcher.
    yield()
    return when (outcome) {
        is LeaseOutcome.Completed -> outcome.value
        LeaseOutcome.NotReady -> DarkImportIntakeResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)
        null -> DarkImportIntakeResult.Unavailable("导入失败，请稍后再试")
    }
}

internal suspend fun darkImportTakeSharedImportFile(
    leaseScope: LedgerLeaseScope,
    deliveryId: String,
): PickedImportFile? =
    withContext(Dispatchers.IO) {
        val port = leaseScope.shareImportSource ?: return@withContext null
        try {
            port.take(deliveryId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }
    }

internal fun darkImportReleaseSharedImport(
    leaseScope: LedgerLeaseScope,
    deliveryId: String,
) {
    val port = leaseScope.shareImportSource ?: return
    try {
        port.release(deliveryId)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Best-effort release of an abandoned retained source.
    }
}

private suspend fun darkImportIntakeInLease(
    facade: P503LedgerFacade,
    format: ImportFormatId,
    file: PickedImportFile,
    onProgress: (DarkImportProgress) -> Unit,
): DarkImportIntakeResult =
    when (val read = file.readBoundedBytes()) {
        is BoundedFileRead.Bytes -> darkImportIntakeBytesInLease(facade, format, read.bytes, onProgress)
        is BoundedFileRead.ExceedsLimit -> DarkImportIntakeResult.ExceedsLimit(read.actualBytes)
        is BoundedFileRead.ReadFailed -> DarkImportIntakeResult.ReadFailed(read.reason)
    }

/** Number of parsed rows reported by one intake outcome, or null when the batch was rejected. */
internal fun darkImportOutcomeRecordCount(outcome: ImportFileIntakeOutcome): Int? =
    when (outcome) {
        is ImportFileIntakeOutcome.Accepted -> outcome.records.size
        is ImportFileIntakeOutcome.NoChangeAll -> outcome.records.size
        is ImportFileIntakeOutcome.Rejected -> null
    }

private suspend fun darkImportIntakeBytesInLease(
    facade: P503LedgerFacade,
    format: ImportFormatId,
    bytes: ByteArray,
    onProgress: (DarkImportProgress) -> Unit,
): DarkImportIntakeResult {
    val intake = facade.importFileIntake ?: return DarkImportIntakeResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)
    val platform = facade.importPlatformKind ?: return DarkImportIntakeResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)
    val session = facade.importIntakeSessionFactory() ?: return DarkImportIntakeResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)
    // Reading is done; announce the parse stage (indeterminate — intake has no per-row callback)
    // and yield so the intake card can repaint before the synchronous parse begins.
    yield()
    onProgress(DarkImportProgress(DarkImportParseStage.PARSING_ROWS))
    yield()
    val outcome =
        try {
            intake.intake(
                ImportFileIntakeInput(
                    format = format,
                    platform = platform,
                    session = session,
                    bytes = bytes,
                    catalog = facade.importIntakeCatalog?.invoke(),
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            return DarkImportIntakeResult.Unavailable("导入失败，请稍后再试")
        }
    // Parsing produced the rows; the accepted intake has already recorded duplicate/status facts.
    // The outcome now exposes the truthful row count for the remaining stages.
    val recordCount =
        darkImportOutcomeRecordCount(outcome)
            ?: return DarkImportIntakeResult.Intaken(outcome = outcome, sessionInputRef = session.inputRef)
    yield()
    onProgress(DarkImportProgress(DarkImportParseStage.MATCHING_DUPLICATES, totalCount = recordCount))
    try {
        facade.importIntakeStatisticsRefresh()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Best-effort statistics refresh after an accepted intake.
    }
    yield()
    onProgress(DarkImportProgress(DarkImportParseStage.PREPARING_PREVIEW, totalCount = recordCount))
    return DarkImportIntakeResult.Intaken(outcome = outcome, sessionInputRef = session.inputRef)
}
