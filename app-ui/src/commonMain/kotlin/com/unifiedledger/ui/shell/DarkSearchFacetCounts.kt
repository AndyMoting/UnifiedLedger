package com.unifiedledger.ui.shell

import com.unifiedledger.application.SearchCondition
import com.unifiedledger.application.SearchTimeWindow
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.ui.P8_SEARCH_SUMMARY_SEPARATOR
import com.unifiedledger.ui.SearchWindowChoice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/*
 * Predicted match counts for the bounded time-window filter chips. Only count values are ever
 * carried here — no monetary sums — and a missing authoritative count stays `null` so the label
 * never fabricates a zero.
 */

internal const val DARK_SEARCH_FACET_DEBOUNCE_MILLIS: Long = 300L
internal const val DARK_SEARCH_FACET_MAX_CONCURRENCY: Int = 2

internal data class DarkSearchFacetCount(
    val key: String,
    val count: Long?,
)

/**
 * Cache identity of one facet-count round. Changing any leg (ledger, data version, base query text,
 * active tag/merchant filter ids, catalog version or custom-window draft) invalidates every cached
 * count and bumps the generation so a landing from an older round is rejected.
 */
internal data class DarkSearchFacetKey(
    val ledgerId: String?,
    val dataVersion: Long,
    val baseQueryText: String,
    val tagIds: List<String>,
    val merchantId: String?,
    val catalogVersion: Long?,
    val customWindowText: String,
)

internal fun darkSearchFacetKeyForWindow(choice: SearchWindowChoice): String = "window:${choice.name}"

internal fun darkSearchFacetKey(
    ledgerId: String?,
    dataVersion: Long,
    keyword: String,
    tagIds: Set<TagId>,
    merchantId: MerchantId?,
    catalogVersion: Long?,
    customStartText: String = "",
    customEndText: String = "",
): DarkSearchFacetKey =
    DarkSearchFacetKey(
        ledgerId = ledgerId,
        dataVersion = dataVersion,
        baseQueryText = keyword.trim(),
        tagIds = tagIds.map { it.value }.distinct().sorted(),
        merchantId = merchantId?.value,
        catalogVersion = catalogVersion,
        customWindowText = "${customStartText.trim()}|${customEndText.trim()}",
    )

internal class DarkSearchFacetCache {
    private var activeKey: DarkSearchFacetKey? = null
    private var activeGeneration: Long = 0L
    private val counts = LinkedHashMap<String, Long?>()

    /** Activates [key], clearing cached counts and bumping the generation when it changed. */
    fun activate(key: DarkSearchFacetKey): Long {
        if (key != activeKey) {
            activeKey = key
            activeGeneration += 1
            counts.clear()
        }
        return activeGeneration
    }

    fun currentKey(): DarkSearchFacetKey? = activeKey

    fun currentGeneration(): Long = activeGeneration

    fun isCurrent(
        generation: Long,
        key: DarkSearchFacetKey,
    ): Boolean = generation == activeGeneration && key == activeKey

    /**
     * Stores [values] only when [generation] is the active one and [key] still matches, so a stale
     * out-of-order response from a superseded query can never overwrite newer counts.
     */
    fun publish(
        generation: Long,
        key: DarkSearchFacetKey,
        values: List<DarkSearchFacetCount>,
    ): Boolean {
        if (!isCurrent(generation, key)) return false
        values.forEach { facet -> counts[facet.key] = facet.count }
        return true
    }

    fun countOf(key: String): Long? = counts[key]

    fun snapshot(): Map<String, Long?> = LinkedHashMap(counts)
}

/**
 * Formats a chip label as `本月 · 12`. A `null` (unavailable) or negative count hides the number
 * entirely instead of fabricating a zero.
 */
internal fun darkSearchFacetChipLabel(
    baseLabel: String,
    count: Long?,
): String {
    if (count == null || count < 0L) return baseLabel
    return "$baseLabel$P8_SEARCH_SUMMARY_SEPARATOR$count"
}

internal data class DarkSearchFacetTarget(
    val key: String,
    val window: SearchTimeWindow,
)

/** Replaces only the time window; every other leg of the base condition stays unchanged. */
internal fun darkSearchFacetCondition(
    baseCondition: SearchCondition,
    window: SearchTimeWindow,
): SearchCondition = baseCondition.copy(window = window)

/**
 * Loads predicted counts for [targets] with bounded concurrency. Each target keeps the base
 * condition (keyword, tag ids, merchant) constant and swaps only the time window. Any failed or
 * unavailable count is reported as `null`; the paginated `items` list is never used as a count.
 */
internal suspend fun darkLoadSearchFacetCounts(
    gateway: DarkLedgerReadGateway,
    baseCondition: SearchCondition,
    targets: List<DarkSearchFacetTarget>,
    maxConcurrency: Int = DARK_SEARCH_FACET_MAX_CONCURRENCY,
): List<DarkSearchFacetCount> {
    if (targets.isEmpty()) return emptyList()
    val permits = Semaphore(maxConcurrency.coerceAtLeast(1))
    return coroutineScope {
        val pending =
            targets.map { target ->
                async {
                    val condition = darkSearchFacetCondition(baseCondition, target.window)
                    val count = permits.withPermit { darkCountMatchingSearch(gateway, condition) }
                    DarkSearchFacetCount(key = target.key, count = count)
                }
            }
        pending.awaitAll()
    }
}

private suspend fun darkCountMatchingSearch(
    gateway: DarkLedgerReadGateway,
    condition: SearchCondition,
): Long? {
    val direct =
        try {
            gateway.countSearchMatches(condition)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    if (direct != null) return direct.takeIf { it >= 0L }
    val page =
        try {
            gateway.searchTransactions(condition, cursor = null)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    return when (page) {
        is DarkSearchPageResult.Loaded -> page.data.totalCount.takeIf { it >= 0L }
        is DarkSearchPageResult.Unavailable, null -> null
    }
}
