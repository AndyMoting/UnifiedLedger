package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.ImportFilePickResult
import com.unifiedledger.ui.PickedImportFile
import kotlinx.coroutines.yield

/**
 * Lightweight default fake for the dark import seam. Untouched callers and tests can extend it and
 * override only the surface they exercise; every Feature #6 method keeps the interface's safe
 * fail-closed default unless overridden, and the availability flags default to false.
 */
open class FakeDarkImportGateway : DarkImportGateway {
    override var sessionManagementAvailable: Boolean = false

    override var routeReplacementAvailable: Boolean = false

    override var ledgerId: LedgerId? = null

    /** Result returned by the two-argument intake seam; subclasses may override it. */
    var intakeResult: DarkImportIntakeResult = DarkImportIntakeResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)

    /**
     * Test seam invoked after each staged progress emission and before the intake completes, so a
     * test can hold the run at a chosen stage and observe the live progress state.
     */
    var intakeStageProbe: (suspend (DarkImportProgress) -> Unit)? = null

    override fun currentTimeText(): String? = null

    override fun availableFormats(): List<DarkImportFormatOption> = emptyList()

    override fun subscribePickResults(listener: ((ImportFilePickResult) -> Unit)?): () -> Unit = {}

    override fun launchFilePick(format: ImportFormatId): Boolean = false

    override suspend fun intakePickedFile(
        format: ImportFormatId,
        file: PickedImportFile,
    ): DarkImportIntakeResult = intakeResult

    override suspend fun intakePickedFile(
        format: ImportFormatId,
        file: PickedImportFile,
        onProgress: (DarkImportProgress) -> Unit,
    ): DarkImportIntakeResult {
        for (stage in DarkImportParseStage.entries) {
            val progress = DarkImportProgress(stage)
            onProgress(progress)
            intakeStageProbe?.invoke(progress)
            yield()
        }
        return intakePickedFile(format, file)
    }

    override suspend fun loadPendingCandidates(
        sessionInputRef: String?,
        afterCandidateId: String?,
    ): DarkImportPendingPageResult = DarkImportPendingPageResult.Unavailable(DARK_IMPORT_READ_FAILED_MESSAGE)

    override suspend fun confirmCandidate(
        candidateId: ImportCandidateId,
        decision: DarkImportConfirmDecision,
        existingRequest: ImportCandidateConfirmRequest?,
    ): DarkImportConfirmResult = DarkImportConfirmResult.Rejected(DARK_IMPORT_CONFIRM_FAILED_MESSAGE)

    override suspend fun ignoreCandidate(
        candidateId: ImportCandidateId,
        item: DarkImportCandidateItem,
    ): DarkImportIgnoreResult = DarkImportIgnoreResult.Failed(DARK_IMPORT_IGNORE_FAILED_MESSAGE)
}
