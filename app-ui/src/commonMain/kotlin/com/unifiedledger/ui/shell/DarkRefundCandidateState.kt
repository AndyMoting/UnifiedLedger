package com.unifiedledger.ui.shell

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.unifiedledger.application.ManualRefundCandidate
import com.unifiedledger.application.ManualRefundCandidatesResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class DarkRefundCandidateState(
    private val candidatesState: MutableState<List<ManualRefundCandidate>>,
    private val hasMoreState: MutableState<Boolean>,
    private val loadingState: MutableState<Boolean>,
    private val loadedState: MutableState<Boolean>,
    private val errorState: MutableState<String?>,
    private val nextOffsetState: MutableState<Int>,
) {
    var candidates by candidatesState
    var hasMore by hasMoreState
    var loading by loadingState
    var loaded by loadedState
    var error by errorState
    var nextOffset by nextOffsetState

    fun loadPage(
        pageOffset: Int,
        append: Boolean,
        controller: DarkEntryController,
        scope: CoroutineScope,
    ) {
        if (loading) return
        loading = true
        error = null
        scope.launch {
            val result =
                try {
                    controller.loadRefundCandidates(pageSize = REFUND_CANDIDATE_PAGE_SIZE, pageOffset = pageOffset)
                } catch (cancelled: CancellationException) {
                    loading = false
                    throw cancelled
                }
            loading = false
            loaded = true
            when (result) {
                is ManualRefundCandidatesResult.Loaded -> {
                    candidates = if (append) candidates + result.candidates else result.candidates
                    hasMore = result.hasMore
                    nextOffset = pageOffset + result.candidates.size
                }
                ManualRefundCandidatesResult.Unavailable -> {
                    error = "可退交易读取失败"
                    if (!append) {
                        candidates = emptyList()
                        hasMore = false
                        nextOffset = 0
                    }
                }
            }
        }
    }

    fun loadMore(
        controller: DarkEntryController,
        scope: CoroutineScope,
    ) {
        loadPage(pageOffset = nextOffset, append = true, controller = controller, scope = scope)
    }

    fun retry(
        controller: DarkEntryController,
        scope: CoroutineScope,
    ) {
        loadPage(
            pageOffset = if (candidates.isEmpty()) 0 else nextOffset,
            append = candidates.isNotEmpty(),
            controller = controller,
            scope = scope,
        )
    }
}
