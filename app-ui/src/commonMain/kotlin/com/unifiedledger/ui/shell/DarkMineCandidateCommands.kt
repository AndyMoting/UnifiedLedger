package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import kotlinx.coroutines.CancellationException

/** Per-candidate confirm/ignore commands for [DarkMineController]. */
internal class DarkMineCandidateCommands(
    private val state: DarkMineCoordinatorState,
) {
    suspend fun confirmCandidate(item: DarkImportCandidateItem) {
        with(state) {
            val candidateId = item.candidateId
            if (leave.noteLeaveConflictIfPending()) return
            if (importing || sessionSwitchPending || recheckingUnknown) return
            if (previewLoading) return
            if (recheckBusyIds.isNotEmpty()) return
            if (batchRunning && pendingSuccessMonths == null) return
            if (candidateId in confirmBusyIds || ignoreBusyIds.contains(candidateId)) return
            if (hasUnknownFor(candidateId)) {
                if (unknownRequests.containsKey(candidateId) || unknownRouteRequests.containsKey(candidateId)) {
                    recheckUnknown(item)
                } else {
                    unknownRecovery.setItemMessage(candidateId, "请先核对这笔的入账状态，再决定是否确认")
                }
                return
            }
            val currentGateway =
                gateway
                    ?: run {
                        unknownRecovery.setItemMessage(candidateId, "当前版本暂不支持确认入账")
                        return
                    }
            if (!item.canConfirm) {
                unknownRecovery.setItemMessage(candidateId, item.statusHint ?: "该明细当前不可确认")
                return
            }
            confirmBusyIds = confirmBusyIds + candidateId
            val sessionRef = activeSessionInputRef
            val sessionFormat = activeSessionFormatId
            val draftVersion = draftEditVersions[candidateId] ?: 0L
            try {
                if (draftDirtyCandidateIds.contains(candidateId)) {
                    val flushed = flushPendingDecisionDrafts()
                    if (!flushed) {
                        unknownRecovery.setItemMessage(candidateId, DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE)
                        return
                    }
                }
                // Re-verify the session, edit version and Unknown state after the suspension point.
                if (activeSessionInputRef != sessionRef || activeSessionFormatId != sessionFormat) return
                if ((draftEditVersions[candidateId] ?: 0L) != draftVersion) {
                    unknownRecovery.setItemMessage(candidateId, "暂存修改已变化，请重新确认")
                    return
                }
                if (hasUnknownFor(candidateId)) {
                    unknownRecovery.setItemMessage(candidateId, "请先核对这笔的入账状态，再决定是否确认")
                    return
                }
                val currentItem = pendingItems.firstOrNull { it.candidateId == candidateId } ?: return
                if (!currentItem.canConfirm) {
                    unknownRecovery.setItemMessage(candidateId, currentItem.statusHint ?: "该明细当前不可确认")
                    return
                }
                clearItemMessage(candidateId)
                val result =
                    try {
                        currentGateway.confirmCandidate(candidateId, decisionFor(candidateId), existingRequest = null)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        DarkImportConfirmResult.Rejected("暂时无法确认入账，请稍后再试")
                    }
                if (activeSessionInputRef == sessionRef && activeSessionFormatId == sessionFormat) {
                    unknownRecovery.handleConfirmResult(
                        candidateId = candidateId,
                        occurredAt = currentItem.row.occurredAt,
                        result = result,
                    )
                } else if (result is DarkImportConfirmResult.UnknownCommit) {
                    // B-01: an Unknown verdict belongs to the request/candidate identity; never discard
                    // it merely because the active session changed while the confirm was suspended.
                    unknownRecovery.recordUnknownCommit(candidateId, result)
                }
            } finally {
                confirmBusyIds = confirmBusyIds - candidateId
            }
        }
    }

    suspend fun ignoreCandidate(item: DarkImportCandidateItem) {
        with(state) {
            val candidateId = item.candidateId
            if (leave.noteLeaveConflictIfPending()) return
            if (importing || sessionSwitchPending || batchRunning || recheckingUnknown) return
            if (candidateId in ignoreBusyIds || candidateId in confirmBusyIds || candidateId in recheckBusyIds) return
            if (hasUnknownFor(candidateId)) {
                unknownRecovery.setItemMessage(candidateId, "请先核对这笔的入账状态，再决定是否忽略")
                return
            }
            val currentGateway =
                gateway
                    ?: run {
                        unknownRecovery.setItemMessage(candidateId, "当前版本暂不支持忽略这条明细")
                        return
                    }
            ignoreBusyIds = ignoreBusyIds + candidateId
            clearItemMessage(candidateId)
            try {
                val result =
                    try {
                        currentGateway.ignoreCandidate(candidateId, item)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        DarkImportIgnoreResult.Failed("暂时无法忽略这条明细，请稍后再试")
                    }
                when (result) {
                    DarkImportIgnoreResult.Ignored -> removeItem(candidateId)
                    is DarkImportIgnoreResult.Failed -> unknownRecovery.setItemMessage(candidateId, result.message)
                }
            } finally {
                ignoreBusyIds = ignoreBusyIds - candidateId
            }
        }
    }

    fun removeItem(candidateId: ImportCandidateId) {
        with(state) {
            pendingItems = pendingItems.filterNot { it.candidateId == candidateId }
            drafts = drafts - candidateId
            itemMessages = itemMessages - candidateId
            selectedCandidateIds = selectedCandidateIds - candidateId
            previewSelectionOverrides = previewSelectionOverrides - candidateId
            selectionEditVersions.remove(candidateId)
            selectionPersistLocks.remove(candidateId)
            selectionDirtyCandidateIds = selectionDirtyCandidateIds - candidateId
            userEditedCategoryCandidateIds = userEditedCategoryCandidateIds - candidateId
            userEditedAccountSlots = userEditedAccountSlots - candidateId
            userEditedOriginalTransactionCandidateIds = userEditedOriginalTransactionCandidateIds - candidateId
            userEditedAssetLegCandidateIds = userEditedAssetLegCandidateIds - candidateId
            userEditedCreditLegCandidateIds = userEditedCreditLegCandidateIds - candidateId
            draftEditVersions.remove(candidateId)
            draftPersistLocks.remove(candidateId)
            draftDirtyCandidateIds = draftDirtyCandidateIds - candidateId
            unknownRecovery.clearResolvedUnknown(candidateId)
        }
    }
}
