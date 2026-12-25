package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportFilePickResult
import com.unifiedledger.ui.ImportTemplateDownloadResult
import kotlinx.datetime.YearMonth

/**
 * Compatibility façade of the dark 「我的」 screen controller. Presentation state lives in the
 * internal state holders below and behaviour is delegated to the focused coordinator modules;
 * every public/internal property and method keeps its original signature and semantics.
 *
 * State holders are private and only handed to collaborators through [DarkMineCoordinatorState];
 * the controller exposes read-only compatibility properties matching the original
 * `var ... private set` / `private` visibility.
 */
internal class DarkMineController private constructor(
    private val gateway: DarkImportGateway?,
    private val readGateway: DarkLedgerReadGateway?,
    private val onCatalogChanged: () -> Unit,
    private val onCatalogBootstrapChanged: () -> Unit,
    private val onConfirmSuccess: (YearMonth?) -> Unit,
    private val sessionState: DarkMineSessionState,
    private val previewState: DarkMinePreviewState,
    private val pendingState: DarkMinePendingState,
    private val batchState: DarkMineBatchState,
    private val intakeState: DarkMineIntakeState,
    private val persistenceState: DarkMinePersistenceState,
) {
    constructor(
        gateway: DarkImportGateway?,
        readGateway: DarkLedgerReadGateway? = null,
        onCatalogChanged: () -> Unit = {},
        onCatalogBootstrapChanged: () -> Unit = onCatalogChanged,
        onConfirmSuccess: (YearMonth?) -> Unit = {},
    ) : this(
        gateway,
        readGateway,
        onCatalogChanged,
        onCatalogBootstrapChanged,
        onConfirmSuccess,
        DarkMineSessionStateImpl(),
        DarkMinePreviewStateImpl(),
        DarkMinePendingStateImpl(),
        DarkMineBatchStateImpl(),
        DarkMineIntakeStateImpl(),
        DarkMinePersistenceStateImpl(),
    )

    private val coordinatorState: DarkMineCoordinatorState =
        DarkMineCoordinatorState(
            controller = this,
            gateway = gateway,
            readGateway = readGateway,
            onCatalogChanged = onCatalogChanged,
            onCatalogBootstrapChanged = onCatalogBootstrapChanged,
            onConfirmSuccess = onConfirmSuccess,
            sessionState = sessionState,
            previewState = previewState,
            pendingState = pendingState,
            batchState = batchState,
            intakeState = intakeState,
            persistenceState = persistenceState,
        )

    internal val leave: DarkMineLeaveCoordinator by lazy { DarkMineLeaveCoordinator(coordinatorState) }
    internal val previewPolicy: DarkMinePreviewPolicy by lazy { DarkMinePreviewPolicy(coordinatorState) }
    internal val restoration: DarkMineRestoration by lazy { DarkMineRestoration(this, coordinatorState) }
    internal val refundOptions: DarkMineRefundOptions by lazy { DarkMineRefundOptions(coordinatorState) }
    internal val stepCoordinator: DarkMineStepCoordinator by lazy { DarkMineStepCoordinator(coordinatorState) }
    internal val sessionCoordinator: DarkMineSessionCoordinator by lazy { DarkMineSessionCoordinator(coordinatorState) }
    internal val accountLinksCoordinator: DarkMineAccountLinks by lazy { DarkMineAccountLinks(coordinatorState) }
    internal val previewLoader: DarkMinePreviewLoader by lazy { DarkMinePreviewLoader(coordinatorState) }
    internal val previewSelection: DarkMinePreviewSelection by lazy { DarkMinePreviewSelection(coordinatorState) }
    internal val decisionEditor: DarkMineDecisionEditor by lazy { DarkMineDecisionEditor(coordinatorState) }
    internal val draftPersistence: DarkMineDraftPersistence by lazy { DarkMineDraftPersistence(coordinatorState) }
    internal val selectionPersistence: DarkMineSelectionPersistence by lazy { DarkMineSelectionPersistence(coordinatorState) }
    internal val batchCoordinator: DarkMineBatchCoordinator by lazy { DarkMineBatchCoordinator(coordinatorState) }
    internal val batchResultsCoordinator: DarkMineBatchResults by lazy { DarkMineBatchResults(coordinatorState) }
    internal val batchRecovery: DarkMineBatchRecovery by lazy { DarkMineBatchRecovery(coordinatorState) }
    internal val intakeCoordinator: DarkMineIntakeCoordinator by lazy { DarkMineIntakeCoordinator(coordinatorState) }
    internal val pendingLoader: DarkMinePendingLoader by lazy { DarkMinePendingLoader(coordinatorState) }
    internal val candidateCommands: DarkMineCandidateCommands by lazy { DarkMineCandidateCommands(coordinatorState) }
    internal val unknownRecovery: DarkMineUnknownRecovery by lazy { DarkMineUnknownRecovery(coordinatorState) }

    val step: DarkMineStep get() = sessionState.step
    val activeSessionInputRef: String? get() = sessionState.activeSessionInputRef
    val activeSessionFormatId: String? get() = sessionState.activeSessionFormatId
    val accountLinks: List<DarkImportAccountLink> get() = sessionState.accountLinks
    val accountLinkSelections: Map<String, AccountId> get() = sessionState.accountLinkSelections
    val accountLinkAccounts: List<DarkImportAccountOption> get() = sessionState.accountLinkAccounts
    val unlinkedDefaultAccountId: AccountId? get() = sessionState.unlinkedDefaultAccountId
    val unlinkedRowCount: Int get() = sessionState.unlinkedRowCount
    val accountLinksLoading: Boolean get() = sessionState.accountLinksLoading
    val accountLinksError: String? get() = sessionState.accountLinksError
    val unlinkedAccountCreateBusy: Boolean get() = sessionState.unlinkedAccountCreateBusy
    val unlinkedCreateSuccessVersion: Int get() = sessionState.unlinkedCreateSuccessVersion
    val linkBusyKeys: Set<String> get() = sessionState.linkBusyKeys
    val linkCreateSuccessVersions: Map<String, Int> get() = sessionState.linkCreateSuccessVersions
    val linkMessageTarget: DarkInlineCreateErrorTarget? get() = sessionState.linkMessageTarget
    val linkMessage: String? get() = sessionState.linkMessage
    val leavePending: Boolean get() = sessionState.leavePending
    val sessionSwitchPending: Boolean get() = sessionState.sessionSwitchPending

    val previewLoading: Boolean get() = previewState.previewLoading
    val selectedCandidateIds: Set<ImportCandidateId> get() = previewState.selectedCandidateIds
    val userEditedCategoryCandidateIds: Set<ImportCandidateId> get() = previewState.userEditedCategoryCandidateIds
    val fallbackCategoryIds: Set<CategoryId> get() = previewState.fallbackCategoryIds
    val filterUnbooked: Boolean get() = previewState.filterUnbooked
    val filterUnlinkedAccounts: Boolean get() = previewState.filterUnlinkedAccounts
    val filterUnselected: Boolean get() = previewState.filterUnselected
    val filterOnlyExpenseAndIncome: Boolean get() = previewState.filterOnlyExpenseAndIncome
    val previewNotice: String? get() = previewState.previewNotice
    val drafts: Map<ImportCandidateId, DarkImportConfirmDecision> get() = previewState.drafts

    val pendingItems: List<DarkImportCandidateItem> get() = pendingState.pendingItems
    val accounts: List<DarkImportAccountOption> get() = pendingState.accounts
    val expenseCategories: List<DarkImportCategoryOption> get() = pendingState.expenseCategories
    val incomeCategories: List<DarkImportCategoryOption> get() = pendingState.incomeCategories
    val pendingLoading: Boolean get() = pendingState.pendingLoading
    val pendingError: String? get() = pendingState.pendingError
    val nextAfterCandidateId: String? get() = pendingState.nextAfterCandidateId
    val confirmBusyIds: Set<ImportCandidateId> get() = pendingState.confirmBusyIds
    val ignoreBusyIds: Set<ImportCandidateId> get() = pendingState.ignoreBusyIds
    val recheckBusyIds: Set<ImportCandidateId> get() = pendingState.recheckBusyIds
    val unknownRequests: Map<ImportCandidateId, ImportCandidateConfirmRequest> get() = pendingState.unknownRequests
    val unknownRouteRequests: Map<ImportCandidateId, ImportRequestId?> get() = pendingState.unknownRouteRequests
    val itemMessages: Map<ImportCandidateId, String> get() = pendingState.itemMessages

    val batchRunning: Boolean get() = batchState.batchRunning
    val batchProgressDone: Int get() = batchState.batchProgressDone
    val batchProgressTotal: Int get() = batchState.batchProgressTotal
    val batchCompletionVersion: Long get() = batchState.batchCompletionVersion
    val batchResults: List<DarkImportBatchOutcome> get() = batchState.batchResults
    val batchConfirmedAt: String? get() = batchState.batchConfirmedAt
    val pendingBatchItems: List<ImportBatchItem> get() = batchState.pendingBatchItems
    val batchUnknownItem: ImportBatchItem? get() = batchState.batchUnknownItem
    val batchMessage: String? get() = batchState.batchMessage
    val batchLatestConfirmedMonth: YearMonth? get() = batchState.batchLatestConfirmedMonth
    val recheckingUnknown: Boolean get() = batchState.recheckingUnknown

    val importing: Boolean get() = intakeState.importing
    val importMessage: String? get() = intakeState.importMessage
    val intakeSummaryLines: List<String> get() = intakeState.intakeSummaryLines
    val intakeRejectedLines: List<String> get() = intakeState.intakeRejectedLines
    val intakeRejectedCount: Int get() = intakeState.intakeRejectedCount
    val activePickFormatId: ImportFormatId? get() = intakeState.activePickFormatId
    val pendingCompletedImport: DarkPendingCompletedImport? get() = intakeState.pendingCompletedImport
    val catalogBootstrapBusy: Boolean get() = intakeState.catalogBootstrapBusy
    val catalogBootstrapMessage: String? get() = intakeState.catalogBootstrapMessage
    val formatsLoaded: Boolean get() = intakeState.formatsLoaded
    val formats: List<DarkImportFormatOption> get() = intakeState.formats
    val selectedFormatId: ImportFormatId? get() = intakeState.selectedFormatId
    val refundOriginalOptions: List<DarkImportRefundOriginalOption> get() = intakeState.refundOriginalOptions
    val refundOriginalOptionsLoading: Boolean get() = intakeState.refundOriginalOptionsLoading
    val refundOriginalOptionsError: String? get() = intakeState.refundOriginalOptionsError
    val templateDownloadMessage: String? get() = intakeState.templateDownloadMessage
    val templateDownloadIsError: Boolean get() = intakeState.templateDownloadIsError
    val templateDownloadRunning: Boolean get() = intakeState.templateDownloadRunning

    val draftDirtyCandidateIds: Set<ImportCandidateId> get() = persistenceState.draftDirtyCandidateIds

    /** True when any protected operation would conflict with management-panel navigation. */
    val hasActiveProtectedOperation: Boolean
        get() =
            isFormalCommitHandoffActive ||
                sessionState.sessionSwitchPending ||
                sessionState.sessionUndoBusy ||
                sessionState.sessionUndoUnknown ||
                sessionState.tagMerchantBusy ||
                sessionState.backupRestoreBusy ||
                sessionState.backupRestoreConfirming ||
                sessionState.backupRestoreTerminal ||
                sessionState.routeReplacementBusy ||
                sessionState.routeReplacementUnresolved ||
                sessionState.shellRestoreBlockKind == DarkShellRestoreBlockKind.BUSY ||
                sessionState.shellRestoreBlockKind == DarkShellRestoreBlockKind.UNKNOWN

    val importSessionEntryEnabled: Boolean get() = !hasActiveProtectedOperation
    val tagMerchantEntryEnabled: Boolean get() = !hasActiveProtectedOperation

    val hasPendingShareDelivery: Boolean get() = intakeState.pendingShareDeliveryId != null
    val pendingShareIdForUi: String? get() = intakeState.pendingShareDeliveryId
    val intakeRunning: Boolean get() = importing
    val hasUnsavedSelectionChanges: Boolean get() = persistenceState.selectionDirtyCandidateIds.isNotEmpty()
    val hasUnsavedDraftChanges: Boolean get() = draftDirtyCandidateIds.isNotEmpty() || persistenceState.selectionDirtyCandidateIds.isNotEmpty()
    val hasUnknownCommitState: Boolean get() =
        unknownRequests.isNotEmpty() || unknownRouteRequests.isNotEmpty() || batchUnknownItem != null
    val isFormalCommitHandoffActive: Boolean
        get() =
            confirmBusyIds.isNotEmpty() ||
                batchRunning ||
                recheckBusyIds.isNotEmpty() ||
                recheckingUnknown ||
                importing
    val canLeaveMine: Boolean get() = !isFormalCommitHandoffActive && !sessionSwitchPending && !leavePending && !sessionState.tagMerchantBusy
    val isImportWorkBusy: Boolean
        get() =
            importing ||
                previewLoading ||
                batchRunning ||
                accountLinksLoading ||
                recheckingUnknown ||
                confirmBusyIds.isNotEmpty() ||
                ignoreBusyIds.isNotEmpty() ||
                recheckBusyIds.isNotEmpty() ||
                linkBusyKeys.isNotEmpty() ||
                unlinkedAccountCreateBusy ||
                sessionSwitchPending

    val unmappedCount: Int
        get() =
            accountLinks.count { link ->
                val selected = accountLinkSelections[link.accountLinkKey] ?: link.mappedAccountId
                val option = selected?.let { id -> accountLinkAccounts.firstOrNull { it.accountId == id } }
                option == null || !option.active
            }
    val accountLinksBusy: Boolean get() = linkBusyKeys.isNotEmpty()
    val footerLinkMessage: String? get() = if (linkMessageTarget == null) linkMessage else null

    val batchSummary: DarkImportBatchSummary?
        get() = if (batchResults.isEmpty()) null else darkImportBatchSummary(batchResults)
    val canContinueRemaining: Boolean get() = batchUnknownItem == null && pendingBatchItems.isNotEmpty()
    val readyPendingCount: Int
        get() = pendingItems.count { previewPolicy.isPendingConfirmEligible(it) }
    val visiblePreviewItems: List<DarkImportCandidateItem>
        get() = pendingItems.filter { previewPolicy.previewItemMatchesFilters(it) }
    val previewHiddenHint: String?
        get() =
            darkPreviewHiddenHint(
                allItems = pendingItems,
                visibleItems = visiblePreviewItems,
                filterOnlyExpenseAndIncome = filterOnlyExpenseAndIncome,
            )
    val unlinkedFooterHint: String?
        get() = darkUnlinkedFooterHintFor(unlinkedRowCount, unlinkedDefaultAccountId, accountLinkAccounts)
    val selectableVisibleItems: List<DarkImportCandidateItem>
        get() = visiblePreviewItems.filter { it.selectable }

    val templateDownloadAvailable: Boolean
        get() = gateway?.templateDownloadAvailable == true

    fun updateShellRestoreGuard(kind: DarkShellRestoreBlockKind?) = leave.updateShellRestoreGuard(kind)

    fun updateSessionUndoGuard(
        busy: Boolean,
        unknown: Boolean,
    ) = leave.updateSessionUndoGuard(busy, unknown)

    fun updateTagMerchantBusy(busy: Boolean) = leave.updateTagMerchantBusy(busy)

    fun updateBackupRestoreGuard(
        busy: Boolean,
        confirming: Boolean = false,
        terminal: Boolean = false,
    ) = leave.updateBackupRestoreGuard(busy, confirming, terminal)

    fun updateRouteReplacementGuard(
        busy: Boolean,
        unresolved: Boolean = false,
    ) = leave.updateRouteReplacementGuard(busy, unresolved)

    fun leaveBlockMessage(): String? = leave.leaveBlockMessage()

    fun reportLeaveBlocked() = leave.reportLeaveBlocked()

    fun currentUnknownState(): DarkMineUnknownState = leave.currentUnknownState()

    fun applyHoistedUnknownState(state: DarkMineUnknownState) = leave.applyHoistedUnknownState(state)

    fun beginLeave(): Boolean = leave.beginLeave()

    suspend fun flushPreparedLeave(): Boolean = leave.flushPreparedLeave()

    fun finishLeave() = leave.finishLeave()

    fun cancelLeave() = leave.cancelLeave()

    fun hasUnknownFor(id: ImportCandidateId): Boolean = unknownRecovery.hasUnknownFor(id)

    fun inlineCreateErrorFor(target: DarkInlineCreateErrorTarget): String? = accountLinksCoordinator.inlineCreateErrorFor(target)

    fun clearInlineCreateError(target: DarkInlineCreateErrorTarget? = null) = accountLinksCoordinator.clearInlineCreateError(target)

    suspend fun load() = previewLoader.load()

    fun snapshotForSave(): DarkMineSavedState = restoration.snapshotForSave()

    fun applySavedState(snapshot: DarkMineSavedState): DarkMineController = restoration.applySavedState(snapshot)

    suspend fun startOrRestore() = restoration.startOrRestore()

    suspend fun restoreAfterRecreation(snapshot: DarkMineSavedState) = restoration.restoreAfterRecreation(snapshot)

    suspend fun retryRefundOriginalOptions() = refundOptions.retryRefundOriginalOptions()

    fun goBackStep(): Boolean = stepCoordinator.goBackStep()

    fun launchTemplateDownload() = intakeCoordinator.launchTemplateDownload()

    fun handleTemplateDownloadResult(result: ImportTemplateDownloadResult) = intakeCoordinator.handleTemplateDownloadResult(result)

    fun noteTemplateDownloadInterrupted() = intakeCoordinator.noteTemplateDownloadInterrupted()

    fun restoreEntryBlockMessage(): String? = stepCoordinator.restoreEntryBlockMessage()

    fun openBackupRestore(): Boolean = stepCoordinator.openBackupRestore()

    fun closeBackupRestore(backupRestoreController: DarkBackupRestoreController? = null) = stepCoordinator.closeBackupRestore(backupRestoreController)

    fun openReadableExport() = stepCoordinator.openReadableExport()

    fun closeReadableExport() = stepCoordinator.closeReadableExport()

    fun openCategoryManagement() = stepCoordinator.openCategoryManagement()

    fun closeCategoryManagement() = stepCoordinator.closeCategoryManagement()

    fun openTagMerchantManager() = stepCoordinator.openTagMerchantManager()

    fun closeTagMerchantManager() = stepCoordinator.closeTagMerchantManager()

    fun openImportSessionManagement() = stepCoordinator.openImportSessionManagement()

    fun closeImportSessionManagement() = stepCoordinator.closeImportSessionManagement()

    /** True only when a stashed late intake can now switch safely without destroying a panel. */
    fun canApplyPendingCompletedImport(): Boolean = intakeCoordinator.canApplyPendingCompletedImport()

    /** Applies a stashed late intake completion once the panel closed and protected work finished. */
    suspend fun consumePendingCompletedImportIfReady(): Boolean = intakeCoordinator.consumePendingCompletedImportIfReady()

    suspend fun beginImportSession(
        sessionInputRef: String,
        formatId: String,
    ) = sessionCoordinator.beginImportSession(sessionInputRef, formatId)

    suspend fun retryAccountLinks() = sessionCoordinator.retryAccountLinks()

    fun selectUnlinkedDefaultAccount(accountId: AccountId) = sessionCoordinator.selectUnlinkedDefaultAccount(accountId)

    fun accountLinkSelectedId(accountLinkKey: String): AccountId? = sessionCoordinator.accountLinkSelectedId(accountLinkKey)

    suspend fun enterPreview() = previewLoader.enterPreview()

    suspend fun selectAccountLink(
        accountLinkKey: String,
        accountId: AccountId,
    ) = accountLinksCoordinator.selectAccountLink(accountLinkKey, accountId)

    suspend fun createAndLinkAccount(
        accountLinkKey: String,
        name: String,
        kind: AccountKind,
    ) = accountLinksCoordinator.createAndLinkAccount(accountLinkKey, name, kind)

    suspend fun createUnlinkedDefaultAccount(
        name: String,
        kind: AccountKind = AccountKind.ASSET,
    ) = accountLinksCoordinator.createUnlinkedDefaultAccount(name, kind)

    suspend fun proceedToPreview() = accountLinksCoordinator.proceedToPreview()

    fun togglePreviewSelection(candidateId: ImportCandidateId) = previewSelection.togglePreviewSelection(candidateId)

    fun selectAllPreview(selectAll: Boolean): DarkPreviewSelectionChange = previewSelection.selectAllPreview(selectAll)

    fun toggleFilterUnbooked() = previewSelection.toggleFilterUnbooked()

    fun toggleFilterUnlinkedAccounts() = previewSelection.toggleFilterUnlinkedAccounts()

    fun toggleFilterUnselected() = previewSelection.toggleFilterUnselected()

    fun toggleFilterOnlyExpenseAndIncome() = previewSelection.toggleFilterOnlyExpenseAndIncome()

    fun selectPreviewCategory(
        candidateId: ImportCandidateId,
        categoryId: CategoryId,
    ) = decisionEditor.selectPreviewCategory(candidateId, categoryId)

    fun selectPreviewAccount(
        candidateId: ImportCandidateId,
        slot: DarkImportAccountSlot,
        accountId: AccountId,
    ) = decisionEditor.selectPreviewAccount(candidateId, slot, accountId)

    /** Updates the linked original transaction of a credit refund candidate and syncs its draft. */
    fun selectOriginalTransaction(
        candidateId: ImportCandidateId,
        text: String,
    ) = decisionEditor.selectOriginalTransaction(candidateId, text)

    fun selectPreviewOriginalTransaction(
        candidateId: ImportCandidateId,
        text: String,
    ) = decisionEditor.selectPreviewOriginalTransaction(candidateId, text)

    /** Updates the asset leg amount text and its exact parsed minor units in the draft. */
    fun updateAssetLegAmount(
        candidateId: ImportCandidateId,
        text: String,
    ) = decisionEditor.updateAssetLegAmount(candidateId, text)

    /** Updates the credit leg amount text and its exact parsed minor units in the draft. */
    fun updateCreditLegAmount(
        candidateId: ImportCandidateId,
        text: String,
    ) = decisionEditor.updateCreditLegAmount(candidateId, text)

    fun updatePreviewAssetLegAmount(
        candidateId: ImportCandidateId,
        text: String,
    ) = decisionEditor.updatePreviewAssetLegAmount(candidateId, text)

    fun updatePreviewCreditLegAmount(
        candidateId: ImportCandidateId,
        text: String,
    ) = decisionEditor.updatePreviewCreditLegAmount(candidateId, text)

    suspend fun persistDecisionDraft(candidateId: ImportCandidateId): Boolean = draftPersistence.persistDecisionDraft(candidateId)

    suspend fun persistDecisionDrafts(candidateIds: Collection<ImportCandidateId>) = draftPersistence.persistDecisionDrafts(candidateIds)

    suspend fun flushPendingDecisionDrafts(): Boolean = draftPersistence.flushPendingDecisionDrafts()

    suspend fun flushPendingChanges(): Boolean = draftPersistence.flushPendingChanges()

    suspend fun persistSelectionOverride(
        candidateId: ImportCandidateId,
        selectedOverride: Boolean? = null,
    ): Boolean = selectionPersistence.persistSelectionOverride(candidateId, selectedOverride)

    suspend fun persistSelectionOverrides(
        candidateIds: Collection<ImportCandidateId>,
        selected: Boolean,
        expectedVersions: Map<ImportCandidateId, Long>? = null,
    ) = selectionPersistence.persistSelectionOverrides(candidateIds, selected, expectedVersions)

    suspend fun persistVisibleSelectionOverrides() = selectionPersistence.persistVisibleSelectionOverrides()

    fun batchSelectPreviewAccount(accountId: AccountId): Set<ImportCandidateId> = batchCoordinator.batchSelectPreviewAccount(accountId)

    suspend fun confirmBatch() = batchCoordinator.confirmBatch()

    suspend fun continueRemainingBatch() = batchCoordinator.continueRemainingBatch()

    suspend fun recheckUnknownBatchItem() = batchRecovery.recheckUnknownBatchItem()

    suspend fun bootstrapCatalog() = intakeCoordinator.bootstrapCatalog()

    suspend fun loadFormats() = previewLoader.loadFormats()

    fun selectFormat(formatId: ImportFormatId) = previewLoader.selectFormat(formatId)

    fun beginPick(format: ImportFormatId): Boolean = intakeCoordinator.beginPick(format)

    fun acceptShareDelivery(deliveryId: String) = intakeCoordinator.acceptShareDelivery(deliveryId)

    fun releasePendingShareDelivery() = intakeCoordinator.releasePendingShareDelivery()

    fun beginShareImportConsumption(): Boolean = intakeCoordinator.beginShareImportConsumption()

    suspend fun consumeShareImport(format: ImportFormatId): Boolean = intakeCoordinator.consumeShareImport(format)

    suspend fun handlePickResult(result: ImportFilePickResult) = intakeCoordinator.handlePickResult(result)

    suspend fun loadPending(
        sessionInputRef: String? = null,
        afterCandidateId: String? = null,
        append: Boolean = false,
    ) = pendingLoader.loadPending(sessionInputRef, afterCandidateId, append)

    suspend fun loadMore() = pendingLoader.loadMore()

    fun decisionFor(candidateId: ImportCandidateId): DarkImportConfirmDecision = decisionEditor.decisionFor(candidateId)

    fun selectCategory(
        candidateId: ImportCandidateId,
        categoryId: CategoryId,
    ) = decisionEditor.selectCategory(candidateId, categoryId)

    fun selectAccount(
        candidateId: ImportCandidateId,
        slot: DarkImportAccountSlot,
        accountId: AccountId,
    ) = decisionEditor.selectAccount(candidateId, slot, accountId)

    fun clearItemMessage(candidateId: ImportCandidateId) = decisionEditor.clearItemMessage(candidateId)

    suspend fun confirmAllReadyPending() = batchCoordinator.confirmAllReadyPending()

    suspend fun confirmCandidate(item: DarkImportCandidateItem) = candidateCommands.confirmCandidate(item)

    suspend fun recheckAllUnknown() = unknownRecovery.recheckAllUnknown()

    suspend fun recheckUnknown(item: DarkImportCandidateItem) = unknownRecovery.recheckUnknown(item)

    suspend fun ignoreCandidate(item: DarkImportCandidateItem) = candidateCommands.ignoreCandidate(item)
}
