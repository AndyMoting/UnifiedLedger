package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.ImportFilePickResult
import com.unifiedledger.ui.ImportTemplateDownloadResult
import kotlinx.datetime.YearMonth

/**
 * Internal mutation surface handed to the focused [DarkMineController] collaborators. It wraps
 * the single shared state instances (so every collaborator observes and mutates the same state)
 * while keeping the controller's own API read-only where the original controller exposed
 * `var ... private set` / `private` members.
 */
internal class DarkMineCoordinatorState(
    private val controller: DarkMineController,
    val gateway: DarkImportGateway?,
    val readGateway: DarkLedgerReadGateway?,
    val onCatalogChanged: () -> Unit,
    val onCatalogBootstrapChanged: () -> Unit,
    val onConfirmSuccess: (YearMonth?) -> Unit,
    sessionState: DarkMineSessionState,
    previewState: DarkMinePreviewState,
    pendingState: DarkMinePendingState,
    batchState: DarkMineBatchState,
    intakeState: DarkMineIntakeState,
    persistenceState: DarkMinePersistenceState,
) : DarkMineSessionState by sessionState,
    DarkMinePreviewState by previewState,
    DarkMinePendingState by pendingState,
    DarkMineBatchState by batchState,
    DarkMineIntakeState by intakeState,
    DarkMinePersistenceState by persistenceState {
    val leave: DarkMineLeaveCoordinator get() = controller.leave
    val previewPolicy: DarkMinePreviewPolicy get() = controller.previewPolicy
    val restoration: DarkMineRestoration get() = controller.restoration
    val refundOptions: DarkMineRefundOptions get() = controller.refundOptions
    val stepCoordinator: DarkMineStepCoordinator get() = controller.stepCoordinator
    val sessionCoordinator: DarkMineSessionCoordinator get() = controller.sessionCoordinator
    val accountLinksCoordinator: DarkMineAccountLinks get() = controller.accountLinksCoordinator
    val previewLoader: DarkMinePreviewLoader get() = controller.previewLoader
    val previewSelection: DarkMinePreviewSelection get() = controller.previewSelection
    val decisionEditor: DarkMineDecisionEditor get() = controller.decisionEditor
    val draftPersistence: DarkMineDraftPersistence get() = controller.draftPersistence
    val selectionPersistence: DarkMineSelectionPersistence get() = controller.selectionPersistence
    val batchCoordinator: DarkMineBatchCoordinator get() = controller.batchCoordinator
    val batchResultsCoordinator: DarkMineBatchResults get() = controller.batchResultsCoordinator
    val batchRecovery: DarkMineBatchRecovery get() = controller.batchRecovery
    val intakeCoordinator: DarkMineIntakeCoordinator get() = controller.intakeCoordinator
    val pendingLoader: DarkMinePendingLoader get() = controller.pendingLoader
    val candidateCommands: DarkMineCandidateCommands get() = controller.candidateCommands
    val unknownRecovery: DarkMineUnknownRecovery get() = controller.unknownRecovery

    val hasActiveProtectedOperation: Boolean get() = controller.hasActiveProtectedOperation
    val importSessionEntryEnabled: Boolean get() = controller.importSessionEntryEnabled
    val tagMerchantEntryEnabled: Boolean get() = controller.tagMerchantEntryEnabled
    val hasPendingShareDelivery: Boolean get() = controller.hasPendingShareDelivery
    val pendingShareIdForUi: String? get() = controller.pendingShareIdForUi
    val intakeRunning: Boolean get() = controller.intakeRunning
    val hasUnsavedSelectionChanges: Boolean get() = controller.hasUnsavedSelectionChanges
    val hasUnsavedDraftChanges: Boolean get() = controller.hasUnsavedDraftChanges
    val hasUnknownCommitState: Boolean get() = controller.hasUnknownCommitState
    val isFormalCommitHandoffActive: Boolean get() = controller.isFormalCommitHandoffActive
    val canLeaveMine: Boolean get() = controller.canLeaveMine
    val isImportWorkBusy: Boolean get() = controller.isImportWorkBusy
    val unmappedCount: Int get() = controller.unmappedCount
    val accountLinksBusy: Boolean get() = controller.accountLinksBusy
    val footerLinkMessage: String? get() = controller.footerLinkMessage
    val batchSummary: DarkImportBatchSummary? get() = controller.batchSummary
    val canContinueRemaining: Boolean get() = controller.canContinueRemaining
    val readyPendingCount: Int get() = controller.readyPendingCount
    val visiblePreviewItems: List<DarkImportCandidateItem> get() = controller.visiblePreviewItems
    val previewHiddenHint: String? get() = controller.previewHiddenHint
    val unlinkedFooterHint: String? get() = controller.unlinkedFooterHint
    val selectableVisibleItems: List<DarkImportCandidateItem> get() = controller.selectableVisibleItems
    val templateDownloadAvailable: Boolean get() = controller.templateDownloadAvailable

    fun updateShellRestoreGuard(kind: DarkShellRestoreBlockKind?) = controller.updateShellRestoreGuard(kind)

    fun updateSessionUndoGuard(
        busy: Boolean,
        unknown: Boolean,
    ) = controller.updateSessionUndoGuard(busy, unknown)

    fun updateTagMerchantBusy(busy: Boolean) = controller.updateTagMerchantBusy(busy)

    fun updateBackupRestoreGuard(
        busy: Boolean,
        confirming: Boolean = false,
        terminal: Boolean = false,
    ) = controller.updateBackupRestoreGuard(busy, confirming, terminal)

    fun updateRouteReplacementGuard(
        busy: Boolean,
        unresolved: Boolean = false,
    ) = controller.updateRouteReplacementGuard(busy, unresolved)

    fun leaveBlockMessage(): String? = controller.leaveBlockMessage()

    fun reportLeaveBlocked() = controller.reportLeaveBlocked()

    fun currentUnknownState(): DarkMineUnknownState = controller.currentUnknownState()

    fun applyHoistedUnknownState(state: DarkMineUnknownState) = controller.applyHoistedUnknownState(state)

    fun beginLeave(): Boolean = controller.beginLeave()

    suspend fun flushPreparedLeave(): Boolean = controller.flushPreparedLeave()

    fun finishLeave() = controller.finishLeave()

    fun cancelLeave() = controller.cancelLeave()

    fun hasUnknownFor(id: ImportCandidateId): Boolean = controller.hasUnknownFor(id)

    fun inlineCreateErrorFor(target: DarkInlineCreateErrorTarget): String? = controller.inlineCreateErrorFor(target)

    fun clearInlineCreateError(target: DarkInlineCreateErrorTarget? = null) = controller.clearInlineCreateError(target)

    suspend fun load() = controller.load()

    fun snapshotForSave(): DarkMineSavedState = controller.snapshotForSave()

    fun applySavedState(snapshot: DarkMineSavedState): DarkMineController = controller.applySavedState(snapshot)

    suspend fun startOrRestore() = controller.startOrRestore()

    suspend fun restoreAfterRecreation(snapshot: DarkMineSavedState) = controller.restoreAfterRecreation(snapshot)

    suspend fun retryRefundOriginalOptions() = controller.retryRefundOriginalOptions()

    fun goBackStep(): Boolean = controller.goBackStep()

    fun launchTemplateDownload() = controller.launchTemplateDownload()

    fun handleTemplateDownloadResult(result: ImportTemplateDownloadResult) = controller.handleTemplateDownloadResult(result)

    fun noteTemplateDownloadInterrupted() = controller.noteTemplateDownloadInterrupted()

    fun restoreEntryBlockMessage(): String? = controller.restoreEntryBlockMessage()

    fun openBackupRestore(): Boolean = controller.openBackupRestore()

    fun closeBackupRestore(backupRestoreController: DarkBackupRestoreController? = null) = controller.closeBackupRestore(backupRestoreController)

    fun openReadableExport() = controller.openReadableExport()

    fun closeReadableExport() = controller.closeReadableExport()

    fun openCategoryManagement() = controller.openCategoryManagement()

    fun closeCategoryManagement() = controller.closeCategoryManagement()

    fun openTagMerchantManager() = controller.openTagMerchantManager()

    fun closeTagMerchantManager() = controller.closeTagMerchantManager()

    fun openImportSessionManagement() = controller.openImportSessionManagement()

    fun closeImportSessionManagement() = controller.closeImportSessionManagement()

    fun canApplyPendingCompletedImport(): Boolean = controller.canApplyPendingCompletedImport()

    suspend fun consumePendingCompletedImportIfReady(): Boolean = controller.consumePendingCompletedImportIfReady()

    suspend fun beginImportSession(
        sessionInputRef: String,
        formatId: String,
    ) = controller.beginImportSession(sessionInputRef, formatId)

    suspend fun retryAccountLinks() = controller.retryAccountLinks()

    fun selectUnlinkedDefaultAccount(accountId: AccountId) = controller.selectUnlinkedDefaultAccount(accountId)

    fun accountLinkSelectedId(accountLinkKey: String): AccountId? = controller.accountLinkSelectedId(accountLinkKey)

    suspend fun enterPreview() = controller.enterPreview()

    suspend fun selectAccountLink(
        accountLinkKey: String,
        accountId: AccountId,
    ) = controller.selectAccountLink(accountLinkKey, accountId)

    suspend fun createAndLinkAccount(
        accountLinkKey: String,
        name: String,
        kind: AccountKind,
    ) = controller.createAndLinkAccount(accountLinkKey, name, kind)

    suspend fun createUnlinkedDefaultAccount(
        name: String,
        kind: AccountKind = AccountKind.ASSET,
    ) = controller.createUnlinkedDefaultAccount(name, kind)

    suspend fun proceedToPreview() = controller.proceedToPreview()

    fun togglePreviewSelection(candidateId: ImportCandidateId) = controller.togglePreviewSelection(candidateId)

    fun selectAllPreview(selectAll: Boolean): DarkPreviewSelectionChange = controller.selectAllPreview(selectAll)

    fun toggleFilterUnbooked() = controller.toggleFilterUnbooked()

    fun toggleFilterUnlinkedAccounts() = controller.toggleFilterUnlinkedAccounts()

    fun toggleFilterUnselected() = controller.toggleFilterUnselected()

    fun toggleFilterOnlyExpenseAndIncome() = controller.toggleFilterOnlyExpenseAndIncome()

    fun selectPreviewCategory(
        candidateId: ImportCandidateId,
        categoryId: CategoryId,
    ) = controller.selectPreviewCategory(candidateId, categoryId)

    fun selectPreviewAccount(
        candidateId: ImportCandidateId,
        slot: DarkImportAccountSlot,
        accountId: AccountId,
    ) = controller.selectPreviewAccount(candidateId, slot, accountId)

    fun selectOriginalTransaction(
        candidateId: ImportCandidateId,
        text: String,
    ) = controller.selectOriginalTransaction(candidateId, text)

    fun selectPreviewOriginalTransaction(
        candidateId: ImportCandidateId,
        text: String,
    ) = controller.selectPreviewOriginalTransaction(candidateId, text)

    fun updateAssetLegAmount(
        candidateId: ImportCandidateId,
        text: String,
    ) = controller.updateAssetLegAmount(candidateId, text)

    fun updateCreditLegAmount(
        candidateId: ImportCandidateId,
        text: String,
    ) = controller.updateCreditLegAmount(candidateId, text)

    fun updatePreviewAssetLegAmount(
        candidateId: ImportCandidateId,
        text: String,
    ) = controller.updatePreviewAssetLegAmount(candidateId, text)

    fun updatePreviewCreditLegAmount(
        candidateId: ImportCandidateId,
        text: String,
    ) = controller.updatePreviewCreditLegAmount(candidateId, text)

    suspend fun persistDecisionDraft(candidateId: ImportCandidateId): Boolean = controller.persistDecisionDraft(candidateId)

    suspend fun persistDecisionDrafts(candidateIds: Collection<ImportCandidateId>) = controller.persistDecisionDrafts(candidateIds)

    suspend fun flushPendingDecisionDrafts(): Boolean = controller.flushPendingDecisionDrafts()

    suspend fun flushPendingChanges(): Boolean = controller.flushPendingChanges()

    suspend fun persistSelectionOverride(
        candidateId: ImportCandidateId,
        selectedOverride: Boolean? = null,
    ): Boolean = controller.persistSelectionOverride(candidateId, selectedOverride)

    suspend fun persistSelectionOverrides(
        candidateIds: Collection<ImportCandidateId>,
        selected: Boolean,
        expectedVersions: Map<ImportCandidateId, Long>? = null,
    ) = controller.persistSelectionOverrides(candidateIds, selected, expectedVersions)

    suspend fun persistVisibleSelectionOverrides() = controller.persistVisibleSelectionOverrides()

    fun batchSelectPreviewAccount(accountId: AccountId): Set<ImportCandidateId> = controller.batchSelectPreviewAccount(accountId)

    suspend fun confirmBatch() = controller.confirmBatch()

    suspend fun continueRemainingBatch() = controller.continueRemainingBatch()

    suspend fun recheckUnknownBatchItem() = controller.recheckUnknownBatchItem()

    suspend fun bootstrapCatalog() = controller.bootstrapCatalog()

    suspend fun loadFormats() = controller.loadFormats()

    fun selectFormat(formatId: ImportFormatId) = controller.selectFormat(formatId)

    fun beginPick(format: ImportFormatId): Boolean = controller.beginPick(format)

    fun acceptShareDelivery(deliveryId: String) = controller.acceptShareDelivery(deliveryId)

    fun releasePendingShareDelivery() = controller.releasePendingShareDelivery()

    fun beginShareImportConsumption(): Boolean = controller.beginShareImportConsumption()

    suspend fun consumeShareImport(format: ImportFormatId): Boolean = controller.consumeShareImport(format)

    suspend fun handlePickResult(result: ImportFilePickResult) = controller.handlePickResult(result)

    suspend fun loadPending(
        sessionInputRef: String? = null,
        afterCandidateId: String? = null,
        append: Boolean = false,
    ) = controller.loadPending(sessionInputRef, afterCandidateId, append)

    suspend fun loadMore() = controller.loadMore()

    fun decisionFor(candidateId: ImportCandidateId): DarkImportConfirmDecision = controller.decisionFor(candidateId)

    fun selectCategory(
        candidateId: ImportCandidateId,
        categoryId: CategoryId,
    ) = controller.selectCategory(candidateId, categoryId)

    fun selectAccount(
        candidateId: ImportCandidateId,
        slot: DarkImportAccountSlot,
        accountId: AccountId,
    ) = controller.selectAccount(candidateId, slot, accountId)

    fun clearItemMessage(candidateId: ImportCandidateId) = controller.clearItemMessage(candidateId)

    suspend fun confirmAllReadyPending() = controller.confirmAllReadyPending()

    suspend fun confirmCandidate(item: DarkImportCandidateItem) = controller.confirmCandidate(item)

    suspend fun recheckAllUnknown() = controller.recheckAllUnknown()

    suspend fun recheckUnknown(item: DarkImportCandidateItem) = controller.recheckUnknown(item)

    suspend fun ignoreCandidate(item: DarkImportCandidateItem) = controller.ignoreCandidate(item)
}
