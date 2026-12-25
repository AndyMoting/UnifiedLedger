package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import kotlinx.coroutines.CancellationException

/** Batch account assignment and confirmation dispatch for [DarkMineController]. */
internal class DarkMineBatchCoordinator(
    private val state: DarkMineCoordinatorState,
) {
    fun batchSelectPreviewAccount(accountId: AccountId): Set<ImportCandidateId> {
        return with(state) {
            if (previewLoading || batchRunning) return@with emptySet()
            val account = accounts.firstOrNull { it.accountId == accountId && it.active && it.kind != AccountKind.EXPENSE && it.kind != AccountKind.INCOME }
            if (account == null) {
                previewNotice = "请选择可用账户"
                return@with emptySet()
            }
            val switchable = visiblePreviewItems.filter { it.selectable }
            val selectedVisible = switchable.filter { it.candidateId in selectedCandidateIds }
            val targets =
                when {
                    selectedVisible.isNotEmpty() -> selectedVisible
                    filterUnselected -> switchable
                    else -> emptyList()
                }
            if (targets.isEmpty()) {
                previewNotice = "请先选中要指定账户的明细"
                return@with emptySet()
            }
            val updated = LinkedHashMap(drafts)
            val editedSlots = LinkedHashMap(userEditedAccountSlots)
            val appliedIds = linkedSetOf<ImportCandidateId>()
            var applied = 0
            for (item in targets) {
                val slot = item.accountSlots.filter { it.accountKind == account.kind }.singleOrNull() ?: continue
                val current = updated[item.candidateId] ?: item.defaultDecision
                updated[item.candidateId] = current.withAccountSlot(slot, account.accountId)
                editedSlots[item.candidateId] = (editedSlots[item.candidateId] ?: emptySet()) + slot
                appliedIds += item.candidateId
                applied += 1
            }
            if (applied == 0) {
                previewNotice = "当前明细没有匹配「${account.label}」的指定位置"
                return@with emptySet()
            }
            drafts = updated
            userEditedAccountSlots = editedSlots
            appliedIds.forEach { decisionEditor.markDecisionEdited(it) }
            if (appliedIds.isNotEmpty()) itemMessages = itemMessages - appliedIds
            previewNotice = "已为 $applied 笔明细指定「${account.label}」"
            appliedIds
        }
    }

    suspend fun confirmBatch() {
        with(state) {
            val currentGateway =
                gateway ?: run {
                    batchMessage = "当前版本暂不支持确认入账"
                    return
                }
            val ref = activeSessionInputRef ?: return
            val format = activeSessionFormatId ?: return
            if (leave.noteLeaveConflictIfPending()) return
            if (previewLoading) return
            if (batchRunning || batchUnknownItem != null) return
            if (importing || sessionSwitchPending || confirmBusyIds.isNotEmpty() || recheckBusyIds.isNotEmpty() || recheckingUnknown) return
            batchRunning = true
            try {
                val frozenSelected = selectedCandidateIds
                val frozenAllowedSelection =
                    frozenSelected.filterTo(linkedSetOf()) { candidateId ->
                        pendingItems.firstOrNull { it.candidateId == candidateId }?.let(previewPolicy::previewItemSelectableUnderStaticFilters) == true
                    }
                val frozenDraftVersions =
                    frozenAllowedSelection.associateWith { draftEditVersions[it] ?: 0L }
                val frozenSelectionVersions =
                    frozenAllowedSelection.associateWith { selectionEditVersions[it] ?: 0L }
                val flushed =
                    if (draftDirtyCandidateIds.isNotEmpty()) flushPendingDecisionDrafts() else true
                if (!flushed) {
                    batchMessage = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                    previewNotice = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                    return
                }
                val selectionFlushed = selectionPersistence.flushPendingSelectionOverrides()
                if (!selectionFlushed) {
                    batchMessage = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                    previewNotice = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                    return
                }
                val snapshotChanged =
                    activeSessionInputRef != ref ||
                        activeSessionFormatId != format ||
                        selectedCandidateIds != frozenSelected ||
                        frozenAllowedSelection.any { (draftEditVersions[it] ?: 0L) != frozenDraftVersions[it] } ||
                        frozenAllowedSelection.any { (selectionEditVersions[it] ?: 0L) != frozenSelectionVersions[it] }
                if (snapshotChanged) {
                    batchMessage = DARK_IMPORT_BATCH_SNAPSHOT_CHANGED_MESSAGE
                    previewNotice = DARK_IMPORT_BATCH_SNAPSHOT_CHANGED_MESSAGE
                    return
                }
                val unknownSelected =
                    frozenSelected.filter { candidateId -> hasUnknownFor(candidateId) }
                if (unknownSelected.isNotEmpty()) {
                    batchMessage = "有提交结果未确认的明细，请先核对状态"
                    return
                }
                if (frozenSelected.isEmpty()) {
                    batchMessage = "请先选择要导入的明细"
                    return
                }
                val allowedSelection = frozenAllowedSelection
                if (allowedSelection != frozenSelected) {
                    selectedCandidateIds = allowedSelection
                }
                if (allowedSelection.isEmpty()) {
                    batchMessage = "请先选择要导入的明细"
                    return
                }
                if (allowedSelection.any { it in confirmBusyIds || it in ignoreBusyIds || it in recheckBusyIds }) {
                    batchMessage = "有明细正在处理，请稍后再试"
                    return
                }
                batchMessage = null
                previewNotice = null
                batchProgressDone = 0
                batchProgressTotal = 0
                val defaultsById = pendingItems.associate { it.candidateId to it.defaultDecision }
                val decisions =
                    allowedSelection.associateWith { candidateId ->
                        drafts[candidateId] ?: defaultsById[candidateId] ?: DarkImportConfirmDecision()
                    }
                val result =
                    try {
                        currentGateway.confirmBatch(
                            sessionInputRef = ref,
                            formatId = format,
                            candidateIds = allowedSelection,
                            decisions = decisions,
                            existingItems = null,
                            confirmedAt = null,
                            userEditedCategoryCandidateIds = userEditedCategoryCandidateIds,
                            fallbackCategoryIds = fallbackCategoryIds,
                            onProgress = { done, total ->
                                batchProgressDone = done
                                batchProgressTotal = total
                            },
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        DarkImportBatchResult.Unavailable(DARK_IMPORT_CONFIRM_FAILED_MESSAGE)
                    }
                if (activeSessionInputRef == ref && activeSessionFormatId == format) {
                    batchResultsCoordinator.applyBatchResult(result, append = false)
                } else {
                    batchRecovery.recordUnknownBatchResult(result)
                }
            } finally {
                batchRunning = false
                batchProgressDone = 0
                batchProgressTotal = 0
            }
        }
    }

    suspend fun continueRemainingBatch() {
        with(state) {
            val currentGateway = gateway ?: return
            val ref = activeSessionInputRef ?: return
            val format = activeSessionFormatId ?: return
            if (leave.noteLeaveConflictIfPending()) return
            if (previewLoading) return
            if (batchRunning || batchUnknownItem != null) return
            if (importing || sessionSwitchPending || confirmBusyIds.isNotEmpty() || recheckBusyIds.isNotEmpty() || recheckingUnknown) return
            batchRunning = true
            try {
                val frozenSelected = selectedCandidateIds
                val frozenPendingBatchIds = pendingBatchItems.mapTo(linkedSetOf()) { it.candidateId }
                val frozenRemaining =
                    pendingBatchItems.filter { item ->
                        item.candidateId in frozenSelected &&
                            pendingItems
                                .firstOrNull { it.candidateId == item.candidateId }
                                ?.let(previewPolicy::previewItemSelectableUnderStaticFilters) == true
                    }
                val frozenRemainingIds = frozenRemaining.map { it.candidateId }.toSet()
                val frozenDraftVersions =
                    frozenRemainingIds.associateWith { draftEditVersions[it] ?: 0L }
                val frozenSelectionVersions =
                    frozenRemainingIds.associateWith { selectionEditVersions[it] ?: 0L }
                val flushed =
                    if (draftDirtyCandidateIds.isNotEmpty()) flushPendingDecisionDrafts() else true
                if (!flushed) {
                    batchMessage = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                    previewNotice = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                    return
                }
                val selectionFlushed = selectionPersistence.flushPendingSelectionOverrides()
                if (!selectionFlushed) {
                    batchMessage = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                    previewNotice = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                    return
                }
                val snapshotChanged =
                    activeSessionInputRef != ref ||
                        activeSessionFormatId != format ||
                        selectedCandidateIds != frozenSelected ||
                        pendingBatchItems.mapTo(linkedSetOf()) { it.candidateId } != frozenPendingBatchIds ||
                        frozenRemainingIds.any { (draftEditVersions[it] ?: 0L) != frozenDraftVersions[it] } ||
                        frozenRemainingIds.any { (selectionEditVersions[it] ?: 0L) != frozenSelectionVersions[it] }
                if (snapshotChanged) {
                    batchMessage = DARK_IMPORT_BATCH_SNAPSHOT_CHANGED_MESSAGE
                    previewNotice = DARK_IMPORT_BATCH_SNAPSHOT_CHANGED_MESSAGE
                    return
                }
                val remaining = frozenRemaining
                if (remaining.isEmpty()) {
                    pendingBatchItems = emptyList()
                    batchMessage = "已全部取消勾选，未发起入账"
                    return
                }
                val remainingIds = frozenRemainingIds
                val unknownSelected =
                    remainingIds.filter { candidateId -> hasUnknownFor(candidateId) }
                if (unknownSelected.isNotEmpty()) {
                    batchMessage = "有提交结果未确认的明细，请先核对状态"
                    return
                }
                if (remainingIds.any { it in confirmBusyIds || it in ignoreBusyIds || it in recheckBusyIds }) {
                    batchMessage = "有明细正在处理，请稍后再试"
                    return
                }
                batchMessage = null
                previewNotice = null
                batchProgressDone = 0
                batchProgressTotal = 0
                // Only pass explicit drafts; a missing/cleared draft falls through to the gateway's saved
                // draft fallback instead of being overridden by an empty decision.
                val decisions =
                    remaining
                        .mapNotNull { item ->
                            drafts[item.candidateId]?.let { decision -> item.candidateId to decision }
                        }.toMap()
                val result =
                    try {
                        currentGateway.confirmBatch(
                            sessionInputRef = ref,
                            formatId = format,
                            candidateIds = remainingIds,
                            decisions = decisions,
                            existingItems = remaining,
                            confirmedAt = batchConfirmedAt,
                            userEditedCategoryCandidateIds = userEditedCategoryCandidateIds,
                            fallbackCategoryIds = fallbackCategoryIds,
                            onProgress = { done, total ->
                                batchProgressDone = done
                                batchProgressTotal = total
                            },
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        DarkImportBatchResult.Unavailable(DARK_IMPORT_CONFIRM_FAILED_MESSAGE)
                    }
                if (activeSessionInputRef == ref && activeSessionFormatId == format) {
                    batchResultsCoordinator.applyBatchResult(result, append = true)
                } else {
                    batchRecovery.recordUnknownBatchResult(result)
                }
            } finally {
                batchRunning = false
                batchProgressDone = 0
                batchProgressTotal = 0
            }
        }
    }

    suspend fun confirmAllReadyPending() {
        with(state) {
            if (gateway == null) return
            if (leave.noteLeaveConflictIfPending()) return
            if (previewLoading) return
            if (batchRunning || batchUnknownItem != null) return
            if (importing || sessionSwitchPending || confirmBusyIds.isNotEmpty() || recheckBusyIds.isNotEmpty() || recheckingUnknown) return
            val sessionRef = activeSessionInputRef
            val sessionFormat = activeSessionFormatId
            val frozenTargets = pendingItems.filter { previewPolicy.isPendingConfirmEligible(it) }
            val frozenTargetIds = frozenTargets.mapTo(linkedSetOf()) { it.candidateId }
            val frozenDraftVersions = frozenTargetIds.associateWith { draftEditVersions[it] ?: 0L }
            batchRunning = true
            val collector = mutableListOf<kotlinx.datetime.YearMonth>()
            try {
                val flushed =
                    if (draftDirtyCandidateIds.isNotEmpty()) flushPendingDecisionDrafts() else true
                if (!flushed) {
                    batchMessage = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                    previewNotice = DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                    return
                }
                val selectionFlushed = selectionPersistence.flushPendingSelectionOverrides()
                if (!selectionFlushed) {
                    batchMessage = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                    previewNotice = DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                    return
                }
                val snapshotChanged =
                    activeSessionInputRef != sessionRef ||
                        activeSessionFormatId != sessionFormat ||
                        frozenTargetIds.any { id ->
                            pendingItems.none { it.candidateId == id } ||
                                (draftEditVersions[id] ?: 0L) != frozenDraftVersions[id]
                        }
                if (snapshotChanged) {
                    batchMessage = DARK_IMPORT_BATCH_SNAPSHOT_CHANGED_MESSAGE
                    previewNotice = DARK_IMPORT_BATCH_SNAPSHOT_CHANGED_MESSAGE
                    return
                }
                if (frozenTargetIds.isEmpty()) return
                pendingSuccessMonths = collector
                for (candidateId in frozenTargetIds) {
                    val item = pendingItems.firstOrNull { it.candidateId == candidateId } ?: continue
                    confirmCandidate(item)
                }
            } finally {
                pendingSuccessMonths = null
                batchRunning = false
                batchProgressDone = 0
                batchProgressTotal = 0
            }
            if (collector.isNotEmpty()) onConfirmSuccess(collector.maxOrNull())
        }
    }
}
