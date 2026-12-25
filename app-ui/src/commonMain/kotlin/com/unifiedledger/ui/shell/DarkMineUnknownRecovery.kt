package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import kotlinx.coroutines.CancellationException

/** Unknown-commit tracking and recheck coordination for [DarkMineController]. */
internal class DarkMineUnknownRecovery(
    private val state: DarkMineCoordinatorState,
) {
    fun hasUnknownFor(id: ImportCandidateId): Boolean = with(state) { id in unknownRequests || id in unknownRouteRequests || batchUnknownItem?.candidateId == id }

    suspend fun recheckAllUnknown() {
        with(state) {
            if (gateway == null) return
            if (leave.noteLeaveConflictIfPending()) return
            if (importing || sessionSwitchPending || batchRunning || confirmBusyIds.isNotEmpty() || recheckBusyIds.isNotEmpty() || recheckingUnknown) return
            if (batchUnknownItem != null) {
                recheckUnknownBatchItem()
                return
            }
            val unknownIds =
                LinkedHashSet<ImportCandidateId>().apply {
                    addAll(unknownRequests.keys)
                    addAll(unknownRouteRequests.keys)
                }
            for (candidateId in unknownIds) {
                val item = pendingItems.firstOrNull { it.candidateId == candidateId }
                recheckUnknownInternal(candidateId, item)
            }
        }
    }

    suspend fun recheckUnknown(item: DarkImportCandidateItem) {
        with(state) { recheckUnknownInternal(item.candidateId, item) }
    }

    private suspend fun recheckUnknownInternal(
        candidateId: ImportCandidateId,
        item: DarkImportCandidateItem?,
    ) {
        with(state) {
            if (leave.noteLeaveConflictIfPending()) return
            if (importing || sessionSwitchPending || batchRunning || recheckingUnknown) return
            if (confirmBusyIds.isNotEmpty()) return
            val existing =
                unknownRequests[candidateId]
                    ?: run {
                        if (batchUnknownItem?.candidateId == candidateId) {
                            recheckUnknownBatchItem()
                            return
                        }
                        if (unknownRouteRequests.containsKey(candidateId)) {
                            setItemMessage(candidateId, DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE)
                            return
                        }
                        if (item != null) {
                            confirmCandidate(item)
                        } else {
                            setItemMessage(candidateId, "找不到这条待确认明细，请刷新后重试")
                        }
                        return
                    }
            if (candidateId in recheckBusyIds || candidateId in confirmBusyIds || candidateId in ignoreBusyIds) return
            val currentGateway =
                gateway
                    ?: run {
                        setItemMessage(candidateId, "当前版本暂不支持确认入账")
                        return
                    }
            recheckBusyIds = recheckBusyIds + candidateId
            clearItemMessage(candidateId)
            val routeUnknown = unknownRouteRequests.containsKey(candidateId)
            val routeRequestId = unknownRouteRequests[candidateId]
            val result =
                try {
                    // B2-A02: both formal-confirm and route pre-append Unknown recovery go through
                    // the dedicated recheck entry. Its production implementation preserves Unknown on
                    // lease unavailability, while confirmCandidate(existingRequest = ...) maps
                    // LeaseOutcome.NotReady to Rejected and would tombstone an unresolved request.
                    currentGateway.recheckUnknownCandidate(
                        candidateId = candidateId,
                        decision = decisionFor(candidateId),
                        existingRequest = existing,
                        routeRequestId = routeRequestId,
                        routePreAppendUnknown = routeUnknown,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportConfirmResult.UnknownCommit(
                        savedRequest = existing,
                        message = if (routeUnknown) DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE else "暂时无法核对入账状态，请稍后再试",
                        routeRequestId = routeRequestId,
                        routePreAppendUnknown = routeUnknown,
                    )
                } finally {
                    recheckBusyIds = recheckBusyIds - candidateId
                }
            handleConfirmResult(
                candidateId = candidateId,
                occurredAt = item?.row?.occurredAt ?: pendingItems.firstOrNull { it.candidateId == candidateId }?.row?.occurredAt,
                result = result,
                recheck = true,
            )
        }
    }

    fun recordUnknownCommit(
        candidateId: ImportCandidateId,
        result: DarkImportConfirmResult.UnknownCommit,
    ) {
        with(state) {
            // A genuinely new Unknown fact is written directly to the controller maps; the tombstone
            // only filters incoming hoisted/snapshot copies, so it stays in force for this controller.
            unknownRequests = unknownRequests + (candidateId to result.savedRequest)
            if (result.routePreAppendUnknown || result.routeRequestId != null) {
                val preservedRouteRequestId =
                    result.routeRequestId
                        ?: unknownRouteRequests.takeIf { it.containsKey(candidateId) }?.get(candidateId)
                unknownRouteRequests = unknownRouteRequests + (candidateId to preservedRouteRequestId)
            } else {
                unknownRouteRequests = unknownRouteRequests - candidateId
            }
            setItemMessage(candidateId, result.message)
        }
    }

    fun handleConfirmResult(
        candidateId: ImportCandidateId,
        occurredAt: String?,
        result: DarkImportConfirmResult,
        recheck: Boolean = false,
    ) {
        with(state) {
            when (result) {
                is DarkImportConfirmResult.Accepted,
                is DarkImportConfirmResult.NoChange,
                -> {
                    val month = darkShanghaiYearMonthOf(occurredAt)
                    if (month != null) confirmedMonths[candidateId] = month
                    clearResolvedUnknown(candidateId)
                    candidateCommands.removeItem(candidateId)
                    val collector = pendingSuccessMonths
                    if (collector != null) {
                        if (month != null) collector += month
                    } else {
                        onConfirmSuccess(month)
                    }
                }
                is DarkImportConfirmResult.Rejected -> {
                    // A recheck only reports Rejected after the original request was authoritatively
                    // adjudicated: lease unavailability and every other unresolved outcome arrive as
                    // UnknownCommit (and unknown state never takes this branch). Only that
                    // authoritative verdict may resolve and tombstone the Unknown.
                    if (recheck) {
                        clearResolvedUnknown(candidateId)
                    }
                    setItemMessage(candidateId, result.message)
                }
                is DarkImportConfirmResult.UnknownCommit -> recordUnknownCommit(candidateId, result)
            }
        }
    }

    /**
     * Removes candidate-level Unknown facts and tombstones the id so a stale hoisted/snapshot copy
     * cannot bring them back. A genuinely new UnknownCommit writes the maps directly, bypassing
     * this filter, so the tombstone stays in force for the lifetime of this controller.
     */
    fun clearResolvedUnknown(candidateId: ImportCandidateId) {
        with(state) {
            if (candidateId in unknownRequests || candidateId in unknownRouteRequests) {
                resolvedUnknownCandidateIds += candidateId
            }
            unknownRequests = unknownRequests - candidateId
            unknownRouteRequests = unknownRouteRequests - candidateId
        }
    }

    fun setItemMessage(
        candidateId: ImportCandidateId,
        message: String,
    ) {
        with(state) {
            itemMessages = itemMessages + (candidateId to message)
        }
    }
}
