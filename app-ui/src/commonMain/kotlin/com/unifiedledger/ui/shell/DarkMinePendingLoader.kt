package com.unifiedledger.ui.shell

import kotlinx.coroutines.CancellationException

/** Pending candidate list loading and paging for [DarkMineController]. */
internal class DarkMinePendingLoader(
    private val state: DarkMineCoordinatorState,
) {
    suspend fun loadPending(
        sessionInputRef: String? = null,
        afterCandidateId: String? = null,
        append: Boolean = false,
    ) {
        with(state) {
            val currentGateway = gateway ?: return
            pendingLoading = true
            if (!append) pendingError = null
            val result =
                try {
                    currentGateway.loadPendingCandidates(sessionInputRef, afterCandidateId)
                } catch (cancelled: CancellationException) {
                    pendingLoading = false
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportPendingPageResult.Unavailable("暂时读不到待确认明细，请稍后再试")
                }
            pendingLoading = false
            when (result) {
                is DarkImportPendingPageResult.Loaded -> {
                    if (afterCandidateId == null) pendingSessionInputRef = sessionInputRef
                    pendingError = null
                    pendingItems =
                        if (append) {
                            (pendingItems + result.items).distinctBy { it.candidateId }
                        } else {
                            result.items
                        }
                    accounts = result.accounts
                    expenseCategories = result.expenseCategories
                    incomeCategories = result.incomeCategories
                    nextAfterCandidateId = result.nextAfterCandidateId
                    val defaults = result.items.associate { item -> item.candidateId to item.defaultDecision }
                    drafts = defaults + drafts
                    refundOptions.loadRefundOriginalOptionsIfNeeded()
                }
                is DarkImportPendingPageResult.Unavailable -> {
                    if (!append || pendingItems.isEmpty()) pendingError = result.message
                    if (!append) nextAfterCandidateId = null
                }
            }
        }
    }

    suspend fun loadMore() {
        with(state) {
            val cursor = nextAfterCandidateId ?: return
            loadPending(
                sessionInputRef = pendingSessionInputRef,
                afterCandidateId = cursor,
                append = true,
            )
        }
    }
}
