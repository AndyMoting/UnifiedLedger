package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.application.SearchCondition
import com.unifiedledger.application.SearchTimeWindow
import com.unifiedledger.application.TagMerchantFilterCondition
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.application.TagMerchantTagMatchMode
import com.unifiedledger.application.sortTagMerchantFilterEntriesForDisplay
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.ui.P8_SEARCH_SUMMARY_RANGE_WORD
import com.unifiedledger.ui.P8_SEARCH_SUMMARY_SEPARATOR
import com.unifiedledger.ui.SearchWindowChoice
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.searchCustomWindowDateTexts
import com.unifiedledger.ui.searchWindowLabel
import com.unifiedledger.ui.searchWindowOf
import com.unifiedledger.ui.searchWindowSummaryLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.datetime.YearMonth
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant
import com.unifiedledger.application.TagMerchantFilterEntry as ApplicationFilterEntry

/*
 * Feature #4/#5 wiring for the dark search surface's tag/merchant mode. Pure state transitions and
 * fail-closed accumulation handling live here so `DarkSearchSheet` stays a thin renderer and the
 * behaviour is covered by commonTest without a Compose harness.
 */

internal const val DARK_SEARCH_TAG_MERCHANT_SECTION_TITLE = "标签 / 商家筛选"
internal const val DARK_SEARCH_TAG_MERCHANT_UNAVAILABLE_MESSAGE = "当前暂不支持按标签或商家筛选"
internal const val DARK_SEARCH_TAG_GROUP_NON_ADDITIVE_DISCLOSURE = "各标签分组成员独立统计，可能重叠，不可相加。"
internal const val DARK_SEARCH_TAG_MERCHANT_EMPTY_TEXT = "没有找到匹配的交易。"
internal const val DARK_SEARCH_TAG_MERCHANT_LOADING_TEXT = "正在筛选…"
internal const val DARK_SEARCH_TAG_MERCHANT_LOAD_MORE_TEXT = "加载更多"
internal const val DARK_SEARCH_TAG_MERCHANT_OVERLAP_MESSAGE = "分页数据出现重叠，已停止合并，请刷新后重试"
internal const val DARK_SEARCH_MERCHANT_MONTH_TITLE = "商家月度累计"
internal const val DARK_SEARCH_MERCHANT_MONTH_EMPTY_TEXT = "本月暂无累计"
internal const val DARK_SEARCH_MERCHANT_MONTH_LOADING_TEXT = "正在读取商家月度累计…"
internal const val DARK_SEARCH_MERCHANT_MONTH_SHIFT_PREVIOUS = "上一月"
internal const val DARK_SEARCH_MERCHANT_MONTH_SHIFT_NEXT = "下一月"

internal data class DarkTagGroupTotalDisplay(
    val tagId: TagId,
    val tagName: String,
    val amountLines: List<String>,
)

internal fun darkSearchCatalogTags(catalog: DarkTagMerchantCatalog?): List<DarkTagMerchantItem> = catalog?.tags?.filter { !it.tombstoned }.orEmpty()

internal fun darkSearchCatalogMerchants(catalog: DarkTagMerchantCatalog?): List<DarkTagMerchantItem> = catalog?.merchants?.filter { !it.tombstoned }.orEmpty()

internal fun darkSearchTagName(
    catalog: DarkTagMerchantCatalog?,
    tagId: TagId,
): String = catalog?.tags?.firstOrNull { it.id == tagId.value }?.name ?: tagId.value

internal fun darkSearchMerchantName(
    catalog: DarkTagMerchantCatalog?,
    merchantId: MerchantId,
): String = catalog?.merchants?.firstOrNull { it.id == merchantId.value }?.name ?: merchantId.value

internal fun darkSearchTagGroupAmountText(
    amounts: Map<CurrencyUnit, Long>,
    masked: Boolean = false,
): String =
    amounts.entries
        .sortedBy { (currency, _) -> currency.code }
        .joinToString(" · ") { (currency, minorUnits) ->
            darkSearchAmountText(minorUnits, currency, masked)
        }

internal fun darkSearchTagGroupTotalDisplays(
    totals: Map<TagId, Map<CurrencyUnit, Long>>,
    catalog: DarkTagMerchantCatalog?,
    masked: Boolean = false,
): List<DarkTagGroupTotalDisplay> =
    totals.entries
        .filter { (_, amounts) -> amounts.isNotEmpty() }
        .map { (tagId, amounts) ->
            DarkTagGroupTotalDisplay(
                tagId = tagId,
                tagName = darkSearchTagName(catalog, tagId),
                amountLines =
                    amounts.entries.sortedBy { (currency, _) -> currency.code }.map { (currency, minorUnits) ->
                        darkSearchAmountText(minorUnits, currency, masked)
                    },
            )
        }.sortedWith(compareBy<DarkTagGroupTotalDisplay> { it.tagName }.thenBy { it.tagId.value })

internal fun darkSearchMerchantAccumulationAmountLines(
    accumulation: DarkMerchantMonthlyAccumulation,
    masked: Boolean = false,
): List<String> =
    accumulation.netExpenseByCurrency.entries
        .sortedBy { (currency, _) -> currency.code }
        .map { (currency, minorUnits) ->
            darkSearchAmountText(minorUnits, currency, masked)
        }

private fun darkSearchAmountText(
    minorUnits: Long,
    currency: CurrencyUnit,
    masked: Boolean,
): String {
    val text = "${formatMinorUnits(minorUnits, currency.precision)} ${currency.code}"
    return if (masked) maskAmountText(text) else text
}

internal fun darkSearchMerchantAccumulationDisclosure(accumulation: DarkMerchantMonthlyAccumulation): String = accumulation.disclosure.ifBlank { DARK_MERCHANT_ACCUMULATION_DISCLOSURE }

internal fun darkSearchMonthLabel(month: YearMonth): String = "${month.year}年${month.month.ordinal + 1}月"

internal fun darkSearchTagMerchantFilterSummary(
    condition: TagMerchantFilterCondition,
    catalog: DarkTagMerchantCatalog?,
): String {
    val parts = ArrayList<String>()
    if (condition.tagIds.isNotEmpty()) {
        val names =
            condition.tagIds
                .map { tagId -> darkSearchTagName(catalog, tagId) }
                .sorted()
        parts += "标签：${names.joinToString("、")}"
    }
    condition.merchantId?.let { merchantId ->
        parts += "商家：${darkSearchMerchantName(catalog, merchantId)}"
    }
    return parts.joinToString(P8_SEARCH_SUMMARY_SEPARATOR)
}

private fun isLocalMidnight(instant: Instant): Boolean =
    instant ==
        instant
            .toLocalDateTime(MonthlyBuckets.REPORT_TIME_ZONE)
            .date
            .atStartOfDayIn(MonthlyBuckets.REPORT_TIME_ZONE)

/**
 * N14: date-only custom windows render as inclusive `YYYY-MM-DD` dates; exact ISO-Instant windows
 * render the exact instants so a same-day instant range never displays an inclusive end date that
 * falls before the start date.
 */
internal fun darkSearchWindowSummary(window: SearchTimeWindow): String =
    when (window) {
        SearchTimeWindow.LastNinetyDays -> searchWindowLabel(SearchWindowChoice.LAST_NINETY_DAYS)
        SearchTimeWindow.CurrentMonth -> searchWindowLabel(SearchWindowChoice.CURRENT_MONTH)
        is SearchTimeWindow.Custom -> {
            if (isLocalMidnight(window.startInclusive) && isLocalMidnight(window.endExclusive)) {
                val (start, end) = searchCustomWindowDateTexts(window)
                searchWindowSummaryLabel(SearchWindowChoice.CUSTOM, start, end)
            } else {
                "${window.startInclusive}$P8_SEARCH_SUMMARY_RANGE_WORD${window.endExclusive}"
            }
        }
    }

internal fun darkSearchWindowValid(window: SearchTimeWindow): Boolean =
    when (window) {
        is SearchTimeWindow.Custom -> window.startInclusive < window.endExclusive
        else -> true
    }

/**
 * Builds the full combined AND condition: keyword + validated mandatory window + tag ids + merchant.
 * Returns `null` when the custom range is not strictly increasing, so invalid dates always block
 * submission even when tags or a merchant are selected.
 */
internal fun darkCombinedSearchCondition(
    keyword: String,
    windowChoice: SearchWindowChoice,
    customStartText: String,
    customEndText: String,
    tagIds: Set<TagId> = emptySet(),
    tagMatch: TagMerchantTagMatchMode = TagMerchantTagMatchMode.Any,
    merchantId: MerchantId? = null,
): SearchCondition? {
    val window = searchWindowOf(windowChoice, customStartText, customEndText) ?: return null
    return SearchCondition(
        keyword = keyword.trim(),
        window = window,
        tagIds = tagIds,
        tagMatch = tagMatch,
        merchantFilterId = merchantId,
    )
}

internal fun darkCombinedSearchSummary(
    condition: SearchCondition,
    catalog: DarkTagMerchantCatalog?,
): String {
    val parts = ArrayList<String>()
    parts += darkSearchWindowSummary(condition.window)
    val trimmed = condition.keyword.trim()
    if (trimmed.isNotEmpty()) parts += "关键词「$trimmed」"
    val tagMerchant =
        darkSearchTagMerchantFilterSummary(
            TagMerchantFilterCondition(
                tagIds = condition.tagIds,
                tagMatch = condition.tagMatch,
                merchantId = condition.merchantFilterId,
            ),
            catalog,
        )
    if (tagMerchant.isNotEmpty()) parts += tagMerchant
    return parts.joinToString(P8_SEARCH_SUMMARY_SEPARATOR)
}

internal fun darkSortTagMerchantFilterEntries(
    entries: List<DarkTagMerchantFilterEntry>,
): List<DarkTagMerchantFilterEntry> {
    val sorted =
        sortTagMerchantFilterEntriesForDisplay(
            entries.map { ApplicationFilterEntry(row = it.row, tagIds = it.tagIds, merchantId = it.merchantId) },
        )
    val itemById = entries.associateBy { it.row.transactionId }
    return sorted.map { entry ->
        DarkTagMerchantFilterEntry(
            row = entry.row,
            tagIds = entry.tagIds,
            merchantId = entry.merchantId,
            searchItem = itemById[entry.row.transactionId]?.searchItem,
        )
    }
}

internal class DarkTagMerchantSearchController(
    private val gateway: DarkTagMerchantGateway?,
    initialMonth: YearMonth,
) {
    var catalog by mutableStateOf<DarkTagMerchantCatalog?>(null)
        private set
    var catalogLoading by mutableStateOf(false)
        private set
    var catalogError by mutableStateOf<String?>(null)
        private set
    var selectedTagIds by mutableStateOf<Set<TagId>>(emptySet())
        private set
    var selectedMerchantId by mutableStateOf<MerchantId?>(null)
        private set
    var month by mutableStateOf(initialMonth)
        private set

    var loading by mutableStateOf(false)
        private set
    var loadingMore by mutableStateOf(false)
        private set
    var submitted by mutableStateOf(false)
        private set
    var submittedCondition by mutableStateOf<TagMerchantFilterCondition?>(null)
        private set
    var submittedSearchCondition by mutableStateOf<SearchCondition?>(null)
        private set
    var entries by mutableStateOf<List<DarkTagMerchantFilterEntry>>(emptyList())
        private set
    var tagGroupTotals by mutableStateOf<Map<TagId, Map<CurrencyUnit, Long>>>(emptyMap())
        private set
    var nextCursor by mutableStateOf<TagMerchantFilterCursor?>(null)
        private set
    var hasMore by mutableStateOf(false)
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

    private var filterToken = 0
    private var accumulationToken = 0

    val filterAvailable: Boolean
        get() = gateway?.filterAvailable == true

    val filterActive: Boolean
        get() = selectedTagIds.isNotEmpty() || selectedMerchantId != null

    val submittedSummary: String
        get() = submittedSearchCondition?.let { darkCombinedSearchSummary(it, catalog) }.orEmpty()

    val condition: TagMerchantFilterCondition
        get() = TagMerchantFilterCondition(tagIds = selectedTagIds, tagMatch = TagMerchantTagMatchMode.Any, merchantId = selectedMerchantId)

    fun toggleTag(tagId: TagId) {
        selectedTagIds = if (tagId in selectedTagIds) selectedTagIds - tagId else selectedTagIds + tagId
    }

    fun selectMerchant(merchantId: MerchantId?) {
        if (selectedMerchantId == merchantId) return
        selectedMerchantId = merchantId
        accumulation = null
        accumulationFailure = null
        accumulationLoading = false
        accumulationToken += 1
    }

    fun selectMonth(month: YearMonth) {
        if (this.month == month) return
        this.month = month
        accumulation = null
        accumulationFailure = null
        accumulationLoading = false
        accumulationToken += 1
    }

    fun clearFilters() {
        selectedTagIds = emptySet()
        selectMerchant(null)
    }

    fun loadCatalog(scope: CoroutineScope): Boolean {
        if (catalogLoading || gateway == null || !gateway.filterAvailable) return false
        scope.launch { loadCatalog() }
        return true
    }

    suspend fun loadCatalog(): DarkTagMerchantCatalogResult {
        val active = gateway
        if (active == null || !active.filterAvailable) {
            val result = DarkTagMerchantCatalogResult.Unavailable(DARK_SEARCH_TAG_MERCHANT_UNAVAILABLE_MESSAGE)
            catalogError = DARK_SEARCH_TAG_MERCHANT_UNAVAILABLE_MESSAGE
            return result
        }
        catalogLoading = true
        catalogError = null
        val result =
            try {
                active.loadCatalog()
            } catch (cancelled: CancellationException) {
                catalogLoading = false
                throw cancelled
            } catch (_: Exception) {
                DarkTagMerchantCatalogResult.Unavailable(DARK_TAG_MERCHANT_CATALOG_UNAVAILABLE_MESSAGE)
            }
        catalogLoading = false
        when (result) {
            is DarkTagMerchantCatalogResult.Loaded -> {
                catalog = result.catalog
                catalogError = null
            }
            is DarkTagMerchantCatalogResult.Unavailable -> {
                catalogError = result.message
            }
        }
        return result
    }

    fun submit(
        scope: CoroutineScope,
        searchCondition: SearchCondition? = null,
    ): Boolean {
        if (loading || !filterAvailable) return false
        val current = condition
        if (current.tagIds.isEmpty() && current.merchantId == null) return false
        val base = searchCondition ?: SearchCondition(window = SearchTimeWindow.LastNinetyDays)
        if (!darkSearchWindowValid(base.window)) return false
        val combined =
            base.copy(
                keyword = base.keyword.trim(),
                tagIds = current.tagIds,
                tagMatch = if (searchCondition != null) base.tagMatch else current.tagMatch,
                merchantFilterId = current.merchantId,
            )
        startFilter(combined, scope)
        return true
    }

    fun refresh(scope: CoroutineScope): Boolean {
        val current = submittedSearchCondition ?: return false
        if (loading || !filterAvailable) return false
        startFilter(current, scope)
        return true
    }

    private fun startFilter(
        condition: SearchCondition,
        scope: CoroutineScope,
    ) {
        val token = ++filterToken
        submittedSearchCondition = condition
        submittedCondition =
            TagMerchantFilterCondition(
                tagIds = condition.tagIds,
                tagMatch = condition.tagMatch,
                merchantId = condition.merchantFilterId,
            )
        submitted = true
        loading = true
        loadingMore = false
        failure = null
        loadMoreFailure = null
        entries = emptyList()
        tagGroupTotals = emptyMap()
        nextCursor = null
        hasMore = false
        scope.launch {
            try {
                val result = runFilter(condition, cursor = null)
                if (filterToken != token) return@launch
                applyFilterResult(result, merge = false)
            } finally {
                if (filterToken == token) loading = false
            }
        }
    }

    fun loadMore(scope: CoroutineScope): Boolean {
        val condition = submittedSearchCondition ?: return false
        val cursor = nextCursor ?: return false
        if (loading || loadingMore || !filterAvailable) return false
        val token = filterToken
        loadingMore = true
        loadMoreFailure = null
        scope.launch {
            try {
                val result = runFilter(condition, cursor)
                if (filterToken != token) return@launch
                applyFilterResult(result, merge = true)
            } finally {
                if (filterToken == token) loadingMore = false
            }
        }
        return true
    }

    private suspend fun runFilter(
        condition: SearchCondition,
        cursor: TagMerchantFilterCursor?,
    ): DarkTagMerchantFilterResult =
        try {
            gateway?.filterBySearchCondition(condition, pageSize = DARK_SEARCH_TAG_MERCHANT_PAGE_SIZE, cursor = cursor)
                ?: DarkTagMerchantFilterResult.Failed(
                    TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                    darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            DarkTagMerchantFilterResult.Failed(
                TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
            )
        }

    private fun applyFilterResult(
        result: DarkTagMerchantFilterResult,
        merge: Boolean,
    ) {
        when (result) {
            is DarkTagMerchantFilterResult.Loaded -> {
                val page = result.page
                // Never double-count a transaction in the cumulative tag-group totals (and never
                // emit a duplicate LazyColumn key): intra-page duplicates are rejected on BOTH the
                // first page and appended pages, and cross-page overlap is rejected when merging.
                val incomingIds = page.entries.map { it.row.transactionId }
                val hasIntraPageDuplicate = incomingIds.size != incomingIds.toSet().size
                val existingIds = if (merge) entries.mapTo(HashSet()) { it.row.transactionId } else emptySet()
                val hasOverlap =
                    hasIntraPageDuplicate || (merge && incomingIds.any { it in existingIds })
                if (hasOverlap) {
                    if (merge) {
                        loadMoreFailure = DARK_SEARCH_TAG_MERCHANT_OVERLAP_MESSAGE
                        nextCursor = null
                        hasMore = false
                    } else {
                        failure = DARK_SEARCH_TAG_MERCHANT_OVERLAP_MESSAGE
                        entries = emptyList()
                        tagGroupTotals = emptyMap()
                        nextCursor = null
                        hasMore = false
                        loadMoreFailure = null
                    }
                    return
                }
                val combinedEntries =
                    if (merge) {
                        darkSortTagMerchantFilterEntries((entries + page.entries).distinctBy { it.row.transactionId })
                    } else {
                        darkSortTagMerchantFilterEntries(page.entries)
                    }
                val combinedTotals =
                    if (merge) {
                        mergeTagGroupTotals(tagGroupTotals, page.tagGroupTotals)
                    } else {
                        page.tagGroupTotals
                    }
                if (combinedTotals == null) {
                    val message = darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_BAD_CATALOG)
                    if (merge) loadMoreFailure = message else failure = message
                    return
                }
                entries = combinedEntries
                tagGroupTotals = combinedTotals
                nextCursor = page.nextCursor.takeIf { page.hasMore }
                hasMore = page.hasMore && page.nextCursor != null
                if (merge) loadMoreFailure = null else failure = null
            }
            is DarkTagMerchantFilterResult.Failed -> {
                if (merge) {
                    loadMoreFailure = result.message
                } else {
                    failure = result.message
                    entries = emptyList()
                    tagGroupTotals = emptyMap()
                    nextCursor = null
                    hasMore = false
                }
            }
        }
    }

    fun loadAccumulation(scope: CoroutineScope): Boolean {
        val merchantId = selectedMerchantId ?: return false
        val targetMonth = month
        val active = gateway
        if (active == null) {
            accumulation = null
            accumulationFailure = DARK_SEARCH_TAG_MERCHANT_UNAVAILABLE_MESSAGE
            return false
        }
        val token = ++accumulationToken
        accumulationLoading = true
        accumulationFailure = null
        scope.launch {
            try {
                val result =
                    try {
                        active.loadMerchantMonthlyAccumulation(merchantId, targetMonth)
                    } catch (cancelled: CancellationException) {
                        accumulationLoading = false
                        throw cancelled
                    } catch (_: Exception) {
                        DarkMerchantMonthlyAccumulationResult.Failed(
                            TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                            darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                        )
                    }
                if (accumulationToken != token || selectedMerchantId != merchantId || month != targetMonth) return@launch
                when (result) {
                    is DarkMerchantMonthlyAccumulationResult.Loaded -> {
                        accumulation = result.accumulation
                        accumulationFailure = null
                    }
                    is DarkMerchantMonthlyAccumulationResult.Failed -> {
                        accumulation = null
                        accumulationFailure = result.message
                    }
                }
            } finally {
                if (accumulationToken == token) accumulationLoading = false
            }
        }
        return true
    }

    private fun mergeTagGroupTotals(
        existing: Map<TagId, Map<CurrencyUnit, Long>>,
        incoming: Map<TagId, Map<CurrencyUnit, Long>>,
    ): Map<TagId, Map<CurrencyUnit, Long>>? {
        if (incoming.isEmpty()) return existing
        val merged = LinkedHashMap<TagId, Map<CurrencyUnit, Long>>()
        existing.forEach { (tagId, amounts) -> merged[tagId] = amounts }
        for ((tagId, amounts) in incoming) {
            val next = LinkedHashMap<CurrencyUnit, Long>()
            merged[tagId]?.let { next.putAll(it) }
            for ((currency, amount) in amounts) {
                val sum = checkedAddMinor(next[currency] ?: 0L, amount) ?: return null
                next[currency] = sum
            }
            merged[tagId] = next
        }
        return merged
    }

    private fun checkedAddMinor(
        left: Long,
        right: Long,
    ): Long? {
        if (right > 0 && left > Long.MAX_VALUE - right) return null
        if (right < 0 && left < Long.MIN_VALUE - right) return null
        return left + right
    }
}

internal const val DARK_SEARCH_TAG_MERCHANT_PAGE_SIZE: Int = 20
