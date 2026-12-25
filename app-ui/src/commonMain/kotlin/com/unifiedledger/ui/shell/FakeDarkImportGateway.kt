package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.ImportFilePickResult
import com.unifiedledger.ui.PickedImportFile

/**
 * Lightweight default fake for the dark import seam. Untouched callers and tests can extend it and
 * override only the surface they exercise; every Feature #6 method keeps the interface's safe
 * fail-closed default unless overridden, and the availability flags default to false.
 */
open class FakeDarkImportGateway : DarkImportGateway {
    override var sessionManagementAvailable: Boolean = false

    override var routeReplacementAvailable: Boolean = false

    override var ledgerId: LedgerId? = null

    override fun currentTimeText(): String? = null

    override fun availableFormats(): List<DarkImportFormatOption> = emptyList()

    override fun subscribePickResults(listener: ((ImportFilePickResult) -> Unit)?): () -> Unit = {}

    override fun launchFilePick(format: ImportFormatId): Boolean = false

    override suspend fun intakePickedFile(
        format: ImportFormatId,
        file: PickedImportFile,
    ): DarkImportIntakeResult = DarkImportIntakeResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)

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
