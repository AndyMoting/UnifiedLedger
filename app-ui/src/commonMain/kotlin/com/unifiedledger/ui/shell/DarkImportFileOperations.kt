package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportFileIntakeInput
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

internal fun darkImportAvailableFormats(leaseScope: LedgerLeaseScope): List<DarkImportFormatOption> {
    val platform = leaseScope.importPlatformKind ?: return emptyList()
    return ImportFormatCapabilities.ALL.mapNotNull { descriptor ->
        val availability = runCatching { descriptor.availabilityOn(platform) }.getOrNull()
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
    val descriptor = runCatching { ImportFormatCapabilities.byIdentifier(format) }.getOrNull() ?: return false
    if (runCatching { descriptor.availabilityOn(platform) }.getOrNull() != ImportFormatAvailability.AVAILABLE) {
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
                leaseScope.leased { facade, _ -> darkImportIntakeInLease(facade, format, file, onProgress) }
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

private fun darkImportIntakeInLease(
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

private fun darkImportIntakeBytesInLease(
    facade: P503LedgerFacade,
    format: ImportFormatId,
    bytes: ByteArray,
    onProgress: (DarkImportProgress) -> Unit,
): DarkImportIntakeResult {
    val intake = facade.importFileIntake ?: return DarkImportIntakeResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)
    val platform = facade.importPlatformKind ?: return DarkImportIntakeResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)
    val session = facade.importIntakeSessionFactory() ?: return DarkImportIntakeResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)
    onProgress(DarkImportProgress(DarkImportParseStage.PARSING_ROWS))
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
    onProgress(DarkImportProgress(DarkImportParseStage.MATCHING_DUPLICATES))
    try {
        facade.importIntakeStatisticsRefresh()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Best-effort statistics refresh after an accepted intake.
    }
    onProgress(DarkImportProgress(DarkImportParseStage.PREPARING_PREVIEW))
    return DarkImportIntakeResult.Intaken(outcome = outcome, sessionInputRef = session.inputRef)
}
