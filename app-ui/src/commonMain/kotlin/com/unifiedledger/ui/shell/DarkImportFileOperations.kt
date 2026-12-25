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
): DarkImportIntakeResult =
    withContext(Dispatchers.IO) {
        try {
            when (val outcome = leaseScope.leased { facade, _ -> darkImportIntakeInLease(facade, format, file) }) {
                is LeaseOutcome.Completed -> outcome.value
                LeaseOutcome.NotReady -> DarkImportIntakeResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            DarkImportIntakeResult.Unavailable("导入失败，请稍后再试")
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
): DarkImportIntakeResult =
    when (val read = file.readBoundedBytes()) {
        is BoundedFileRead.Bytes -> darkImportIntakeBytesInLease(facade, format, read.bytes)
        is BoundedFileRead.ExceedsLimit -> DarkImportIntakeResult.ExceedsLimit(read.actualBytes)
        is BoundedFileRead.ReadFailed -> DarkImportIntakeResult.ReadFailed(read.reason)
    }

private fun darkImportIntakeBytesInLease(
    facade: P503LedgerFacade,
    format: ImportFormatId,
    bytes: ByteArray,
): DarkImportIntakeResult {
    val intake = facade.importFileIntake ?: return DarkImportIntakeResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)
    val platform = facade.importPlatformKind ?: return DarkImportIntakeResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)
    val session = facade.importIntakeSessionFactory() ?: return DarkImportIntakeResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)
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
    try {
        facade.importIntakeStatisticsRefresh()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // Best-effort statistics refresh after an accepted intake.
    }
    return DarkImportIntakeResult.Intaken(outcome = outcome, sessionInputRef = session.inputRef)
}
