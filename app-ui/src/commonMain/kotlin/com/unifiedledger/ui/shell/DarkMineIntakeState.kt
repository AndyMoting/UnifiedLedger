package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.SelfEntryPrefill

/** Intake, share-delivery, template, catalog-bootstrap and format state of [DarkMineController]. */
internal interface DarkMineIntakeState {
    var importing: Boolean
    var importProgress: DarkImportProgress?
    var importMessage: String?
    var intakeSummaryLines: List<String>
    var intakeRejectedLines: List<String>
    var intakeRejectedCount: Int
    var intakeSelfEntryPrefills: Map<ImportCandidateId, SelfEntryPrefill>
    var activePickFormatId: ImportFormatId?
    var pendingShareDeliveryId: String?
    var shareConsumeClaimed: Boolean
    var pendingCompletedImport: DarkPendingCompletedImport?
    var catalogBootstrapBusy: Boolean
    var catalogBootstrapMessage: String?
    var formatsLoaded: Boolean
    var formats: List<DarkImportFormatOption>
    var selectedFormatId: ImportFormatId?
    var refundOriginalOptions: List<DarkImportRefundOriginalOption>
    var refundOriginalOptionsLoading: Boolean
    var refundOriginalOptionsError: String?
    var templateDownloadMessage: String?
    var templateDownloadIsError: Boolean
    var templateDownloadRunning: Boolean
}

internal class DarkMineIntakeStateImpl : DarkMineIntakeState {
    override var importing by mutableStateOf(false)
    override var importProgress by mutableStateOf<DarkImportProgress?>(null)
    override var importMessage by mutableStateOf<String?>(null)
    override var intakeSummaryLines by mutableStateOf<List<String>>(emptyList())
    override var intakeRejectedLines by mutableStateOf<List<String>>(emptyList())
    override var intakeRejectedCount by mutableStateOf(0)
    override var intakeSelfEntryPrefills: Map<ImportCandidateId, SelfEntryPrefill> = emptyMap()
    override var activePickFormatId by mutableStateOf<ImportFormatId?>(null)
    override var pendingShareDeliveryId: String? = null
    override var shareConsumeClaimed = false
    override var pendingCompletedImport by mutableStateOf<DarkPendingCompletedImport?>(null)
    override var catalogBootstrapBusy by mutableStateOf(false)
    override var catalogBootstrapMessage by mutableStateOf<String?>(null)
    override var formatsLoaded by mutableStateOf(false)
    override var formats by mutableStateOf<List<DarkImportFormatOption>>(emptyList())
    override var selectedFormatId by mutableStateOf<ImportFormatId?>(null)
    override var refundOriginalOptions by mutableStateOf<List<DarkImportRefundOriginalOption>>(emptyList())
    override var refundOriginalOptionsLoading by mutableStateOf(false)
    override var refundOriginalOptionsError by mutableStateOf<String?>(null)
    override var templateDownloadMessage by mutableStateOf<String?>(null)
    override var templateDownloadIsError by mutableStateOf(false)
    override var templateDownloadRunning by mutableStateOf(false)
}

/**
 * Live staged intake progress read through the controller's existing [DarkMineIntakeCoordinator]
 * handle, keeping the compatibility façade untouched while Compose observes the snapshot state.
 */
internal val DarkMineController.importProgress: DarkImportProgress?
    get() = intakeCoordinator.importProgress
