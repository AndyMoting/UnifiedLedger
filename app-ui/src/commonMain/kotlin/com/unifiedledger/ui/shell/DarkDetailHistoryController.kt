package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.Generation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.datetime.YearMonth

internal const val DARK_DETAIL_MERCHANT_HISTORY_PAGE_SIZE: Int = 20

private enum class DarkDetailHistoryLanding {
    Land,
    Superseded,
    GenerationChanged,
}

private fun darkDetailFilterUnavailable(): DarkTagMerchantFilterResult =
    DarkTagMerchantFilterResult.Failed(
        TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
        DARK_DETAIL_MERCHANT_HISTORY_UNAVAILABLE_TEXT,
    )

/**
 * B09-13-03: same-merchant history pagination and monthly accumulation, keyed strictly by the
 * stable [DarkDetailHistoryKey]. A key change invalidates every loaded page and in-flight request
 * immediately; late responses are dropped and bound CancellationException is propagated untouched.
 * Generation validation happens at the coroutine landing site on the caller's dispatcher, never
 * inside a withContext(Dispatchers.IO) block.
 */
internal class DarkDetailMerchantHistoryController(
    private val gateway: DarkTagMerchantGateway?,
    private val leaseGeneration: () -> Generation? = { null },
    private val isCurrentLeaseGeneration: (Generation?) -> Boolean = { true },
) {
    var key by mutableStateOf<DarkDetailHistoryKey?>(null)
        private set
    var entries by mutableStateOf<List<DarkTagMerchantFilterEntry>>(emptyList())
        private set
    var totalCount by mutableStateOf<Long?>(null)
        private set
    var nextCursor by mutableStateOf<TagMerchantFilterCursor?>(null)
        private set
    var hasMore by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var loadingMore by mutableStateOf(false)
        private set
    var failure by mutableStateOf<String?>(null)
        private set
    var loadMoreFailure by mutableStateOf<String?>(null)
        private set
    var accumulation by mutableStateOf<DarkMerchantMonthlyAccumulation?>(null)
        private set
    var accumulationLoading by mutableStateOf(false)
        private set
    var accumulationFailure by mutableStateOf<String?>(null)
        private set
    private var pageToken: Long = 0L
    private var accumulationToken: Long = 0L

    fun syncKey(newKey: DarkDetailHistoryKey) {
        if (key == newKey) return
        key = newKey
        invalidate()
    }

    fun invalidate() {
        pageToken += 1L
        accumulationToken += 1L
        entries = emptyList()
        totalCount = null
        nextCursor = null
        hasMore = false
        loading = false
        loadingMore = false
        failure = null
        loadMoreFailure = null
        accumulation = null
        accumulationLoading = false
        accumulationFailure = null
    }

    fun loadFirstPage(scope: CoroutineScope): Boolean {
        val activeKey = key ?: return false
        val merchantId = activeKey.merchantId
        if (merchantId == null) {
            invalidate()
            return false
        }
        val active = gateway
        if (active == null) {
            entries = emptyList()
            totalCount = null
            nextCursor = null
            hasMore = false
            loading = false
            loadingMore = false
            failure = DARK_DETAIL_MERCHANT_HISTORY_UNAVAILABLE_TEXT
            loadMoreFailure = null
            return false
        }
        val requestToken = ++pageToken
        val requestGeneration = leaseGeneration()
        loading = true
        loadingMore = false
        failure = null
        loadMoreFailure = null
        entries = emptyList()
        totalCount = null
        nextCursor = null
        hasMore = false
        scope.launch {
            val result =
                try {
                    active.filterByTagMerchant(
                        condition = darkDetailMerchantFilterCondition(merchantId),
                        pageSize = DARK_DETAIL_MERCHANT_HISTORY_PAGE_SIZE,
                        cursor = null,
                    )
                } catch (cancelled: CancellationException) {
                    if (key == activeKey && pageToken == requestToken) loading = false
                    throw cancelled
                } catch (_: Exception) {
                    darkDetailFilterUnavailable()
                }
            when (landingOutcome(activeKey, requestToken, accumulationRequest = false, generation = requestGeneration)) {
                DarkDetailHistoryLanding.Superseded -> return@launch
                DarkDetailHistoryLanding.GenerationChanged -> {
                    loading = false
                    loadingMore = false
                    entries = emptyList()
                    totalCount = null
                    nextCursor = null
                    hasMore = false
                    failure = DARK_LEDGER_GENERATION_CHANGED_MESSAGE
                    loadMoreFailure = null
                    return@launch
                }
                DarkDetailHistoryLanding.Land -> Unit
            }
            loading = false
            when (result) {
                is DarkTagMerchantFilterResult.Loaded -> applyFirstPage(result.page, merchantId)
                is DarkTagMerchantFilterResult.Failed -> {
                    entries = emptyList()
                    totalCount = null
                    nextCursor = null
                    hasMore = false
                    failure = result.message
                }
            }
        }
        return true
    }

    fun loadMore(scope: CoroutineScope): Boolean {
        val activeKey = key ?: return false
        val merchantId = activeKey.merchantId ?: return false
        val active = gateway ?: return false
        if (loading || loadingMore || !hasMore) return false
        val cursor = nextCursor ?: return false
        val existingIds = entries.mapTo(HashSet()) { it.row.transactionId }
        val requestToken = ++pageToken
        val requestGeneration = leaseGeneration()
        loadingMore = true
        loadMoreFailure = null
        scope.launch {
            val result =
                try {
                    active.filterByTagMerchant(
                        condition = darkDetailMerchantFilterCondition(merchantId),
                        pageSize = DARK_DETAIL_MERCHANT_HISTORY_PAGE_SIZE,
                        cursor = cursor,
                    )
                } catch (cancelled: CancellationException) {
                    if (key == activeKey && pageToken == requestToken) loadingMore = false
                    throw cancelled
                } catch (_: Exception) {
                    darkDetailFilterUnavailable()
                }
            when (landingOutcome(activeKey, requestToken, accumulationRequest = false, generation = requestGeneration)) {
                DarkDetailHistoryLanding.Superseded -> return@launch
                DarkDetailHistoryLanding.GenerationChanged -> {
                    loadingMore = false
                    loadMoreFailure = DARK_LEDGER_GENERATION_CHANGED_MESSAGE
                    return@launch
                }
                DarkDetailHistoryLanding.Land -> Unit
            }
            loadingMore = false
            when (result) {
                is DarkTagMerchantFilterResult.Loaded -> applyNextPage(result.page, merchantId, existingIds)
                is DarkTagMerchantFilterResult.Failed -> {
                    loadMoreFailure = result.message
                }
            }
        }
        return true
    }

    fun loadAccumulation(
        scope: CoroutineScope,
        month: YearMonth,
    ): Boolean {
        val activeKey = key ?: return false
        val merchantId = activeKey.merchantId
        if (merchantId == null) {
            accumulation = null
            accumulationLoading = false
            accumulationFailure = null
            return false
        }
        val active = gateway
        if (active == null) {
            accumulation = null
            accumulationLoading = false
            accumulationFailure = DARK_DETAIL_MERCHANT_ACCUMULATION_UNAVAILABLE_TEXT
            return false
        }
        val requestToken = ++accumulationToken
        val requestGeneration = leaseGeneration()
        accumulation = null
        accumulationLoading = true
        accumulationFailure = null
        scope.launch {
            val result =
                try {
                    active.loadMerchantMonthlyAccumulation(merchantId, month)
                } catch (cancelled: CancellationException) {
                    if (key == activeKey && accumulationToken == requestToken) accumulationLoading = false
                    throw cancelled
                } catch (_: Exception) {
                    DarkMerchantMonthlyAccumulationResult.Failed(
                        TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                        DARK_DETAIL_MERCHANT_ACCUMULATION_UNAVAILABLE_TEXT,
                    )
                }
            when (landingOutcome(activeKey, requestToken, accumulationRequest = true, generation = requestGeneration)) {
                DarkDetailHistoryLanding.Superseded -> return@launch
                DarkDetailHistoryLanding.GenerationChanged -> {
                    accumulationLoading = false
                    accumulation = null
                    accumulationFailure = DARK_LEDGER_GENERATION_CHANGED_MESSAGE
                    return@launch
                }
                DarkDetailHistoryLanding.Land -> Unit
            }
            accumulationLoading = false
            when (result) {
                is DarkMerchantMonthlyAccumulationResult.Loaded -> {
                    val loaded = result.accumulation
                    if (loaded.merchantId == merchantId && loaded.month == month) {
                        accumulation = loaded
                        accumulationFailure = null
                    } else {
                        accumulation = null
                        accumulationFailure = DARK_DETAIL_MERCHANT_ACCUMULATION_UNAVAILABLE_TEXT
                    }
                }
                is DarkMerchantMonthlyAccumulationResult.Failed -> {
                    accumulation = null
                    accumulationFailure = result.message
                }
            }
        }
        return true
    }

    private fun applyFirstPage(
        page: DarkTagMerchantFilterPage,
        merchantId: MerchantId,
    ) {
        val incoming = page.entries.filter { it.merchantId == merchantId }
        val ids = incoming.map { it.row.transactionId }
        if (ids.size != ids.toSet().size) {
            entries = emptyList()
            totalCount = null
            nextCursor = null
            hasMore = false
            failure = DARK_SEARCH_TAG_MERCHANT_OVERLAP_MESSAGE
            return
        }
        entries = incoming
        totalCount = page.totalCount
        nextCursor = page.nextCursor.takeIf { page.hasMore }
        hasMore = page.hasMore && page.nextCursor != null
        failure = null
        loadMoreFailure = null
    }

    private fun applyNextPage(
        page: DarkTagMerchantFilterPage,
        merchantId: MerchantId,
        existingIds: Set<TransactionId>,
    ) {
        val incoming = page.entries.filter { it.merchantId == merchantId }
        val incomingIds = incoming.map { it.row.transactionId }
        val hasIntraPageDuplicate = incomingIds.size != incomingIds.toSet().size
        val hasOverlap = incomingIds.any { it in existingIds }
        if (hasIntraPageDuplicate || hasOverlap) {
            loadMoreFailure = DARK_SEARCH_TAG_MERCHANT_OVERLAP_MESSAGE
            nextCursor = null
            hasMore = false
            return
        }
        entries = entries + incoming
        totalCount = page.totalCount ?: totalCount
        nextCursor = page.nextCursor.takeIf { page.hasMore }
        hasMore = page.hasMore && page.nextCursor != null
        loadMoreFailure = null
    }

    private fun landingOutcome(
        activeKey: DarkDetailHistoryKey,
        requestToken: Long,
        accumulationRequest: Boolean,
        generation: Generation?,
    ): DarkDetailHistoryLanding {
        if (key != activeKey) return DarkDetailHistoryLanding.Superseded
        val currentToken = if (accumulationRequest) accumulationToken else pageToken
        if (currentToken != requestToken) return DarkDetailHistoryLanding.Superseded
        if (generation != null && !isCurrentLeaseGeneration(generation)) {
            return DarkDetailHistoryLanding.GenerationChanged
        }
        return DarkDetailHistoryLanding.Land
    }
}

/**
 * B09-13-02: section-local related-records read state. A missing carrier is an honest "not wired"
 * state (no fabricated relations), a failing loader becomes a retryable section error and a late
 * response never overwrites the current transaction.
 */
internal class DarkDetailRelatedRecordsController(
    private val loadRelations: (suspend (TransactionId) -> List<DarkDetailRelationInput>)? = null,
    private val leaseGeneration: () -> Generation? = { null },
    private val isCurrentLeaseGeneration: (Generation?) -> Boolean = { true },
) {
    val wired: Boolean
        get() = loadRelations != null

    var transactionId by mutableStateOf<TransactionId?>(null)
        private set
    var relations by mutableStateOf<List<DarkDetailRelationInput>>(emptyList())
        private set
    var loading by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var token: Long = 0L

    fun syncTransaction(id: TransactionId) {
        if (transactionId == id) return
        transactionId = id
        invalidate()
    }

    fun invalidate() {
        token += 1L
        relations = emptyList()
        loading = false
        error = null
    }

    fun load(scope: CoroutineScope): Boolean {
        val id = transactionId ?: return false
        val loader = loadRelations
        if (loader == null) {
            relations = emptyList()
            loading = false
            error = null
            return true
        }
        val requestToken = ++token
        val requestGeneration = leaseGeneration()
        relations = emptyList()
        loading = true
        error = null
        scope.launch {
            val loaded =
                try {
                    loader(id)
                } catch (cancelled: CancellationException) {
                    if (transactionId == id && token == requestToken) loading = false
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            if (transactionId != id || token != requestToken) return@launch
            if (requestGeneration != null && !isCurrentLeaseGeneration(requestGeneration)) {
                loading = false
                error = DARK_LEDGER_GENERATION_CHANGED_MESSAGE
                relations = emptyList()
                return@launch
            }
            loading = false
            if (loaded == null) {
                error = DARK_DETAIL_RELATED_ERROR_TEXT
                relations = emptyList()
            } else {
                relations = loaded
                error = null
            }
        }
        return true
    }
}
