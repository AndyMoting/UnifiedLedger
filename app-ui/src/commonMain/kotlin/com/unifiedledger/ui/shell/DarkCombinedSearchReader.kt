package com.unifiedledger.ui.shell

import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.SearchCondition
import com.unifiedledger.application.SearchReadResult
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TagMerchantFilterEntry
import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.application.TagMerchantFilterPage
import com.unifiedledger.application.TagMerchantFilterReadResult
import com.unifiedledger.application.TransactionAnnotationReader
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import kotlinx.coroutines.CancellationException

/**
 * Attaches the current annotation association to each search row. A missing reader, a `null`
 * snapshot for a row that the search just returned, or any exception is an explicit failure — never
 * a silent empty-tag association that would undercount tag groups.
 */
internal fun darkTagMerchantAnnotatedEntries(
    ledgerId: LedgerId,
    rows: List<LedgerEntryRow>,
    reader: TransactionAnnotationReader?,
): DarkTagMerchantAnnotatedEntriesResult {
    val annotationReader =
        reader ?: return DarkTagMerchantAnnotatedEntriesResult.Failed(DARK_TAG_MERCHANT_ANNOTATION_UNAVAILABLE_MESSAGE)
    val entries = ArrayList<TagMerchantFilterEntry>(rows.size)
    for (row in rows) {
        val snapshot =
            try {
                annotationReader.load(ledgerId, row.transactionId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return DarkTagMerchantAnnotatedEntriesResult.Failed(DARK_TAG_MERCHANT_ANNOTATION_READ_FAILED_MESSAGE)
            }
        if (snapshot == null) {
            return DarkTagMerchantAnnotatedEntriesResult.Failed(DARK_TAG_MERCHANT_ANNOTATION_READ_FAILED_MESSAGE)
        }
        entries +=
            TagMerchantFilterEntry(
                row = row,
                tagIds = snapshot.tagIds,
                merchantId = snapshot.merchantId,
            )
    }
    return DarkTagMerchantAnnotatedEntriesResult.Loaded(entries)
}

/**
 * Reads the authoritative total count of the combined tag/merchant condition through the same
 * combined read path, asking for a single entry (`pageSize = 1`) so the count comes from the query
 * result rather than from an accumulated page. Returns `null` when unavailable or failed.
 */
internal suspend fun darkLoadCombinedSearchTotalCount(
    gateway: DarkTagMerchantGateway?,
    condition: SearchCondition,
): Long? {
    val active = gateway ?: return null
    if (!active.filterAvailable) return null
    val result =
        try {
            active.filterBySearchCondition(condition, pageSize = 1, cursor = null)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return null
        }
    return when (result) {
        is DarkTagMerchantFilterResult.Loaded -> result.page.totalCount
        is DarkTagMerchantFilterResult.Failed -> null
    }
}

internal fun filterBySearchConditionInLease(
    leaseScope: LedgerLeaseScope,
    facade: P503LedgerFacade,
    condition: SearchCondition,
    pageSize: Int,
    cursor: TagMerchantFilterCursor?,
): DarkTagMerchantFilterResult {
    val useCase =
        leaseScope.querySearchPage
            ?: return DarkTagMerchantFilterResult.Failed(
                TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
            )
    val search = useCase.query(facade.ledgerId, condition, pageSize, cursor)
    val page =
        when (search) {
            is SearchReadResult.Failed -> {
                val failureCode = darkTagMerchantFilterFailureCodeForSearch(search.failureCode)
                return DarkTagMerchantFilterResult.Failed(
                    failureCode,
                    darkTagMerchantFilterFailureMessage(failureCode),
                )
            }
            is SearchReadResult.Success -> search.page
        }
    val catalog =
        runCatching { facade.currentAuthoritativeCatalog() }.getOrNull()
            ?: return DarkTagMerchantFilterResult.Failed(
                TagMerchantFilterFailureCode.FILTER_BAD_CATALOG,
                darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_BAD_CATALOG),
            )
    val expectedVersion =
        facade.tagMerchantExpectedCatalogItemVersion()
            ?: return DarkTagMerchantFilterResult.Failed(
                TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
            )
    val annotated =
        when (
            val result =
                darkTagMerchantAnnotatedEntries(
                    ledgerId = facade.ledgerId,
                    rows = page.entries,
                    reader = facade.transactionAnnotationReader,
                )
        ) {
            is DarkTagMerchantAnnotatedEntriesResult.Loaded -> result.entries
            is DarkTagMerchantAnnotatedEntriesResult.Failed ->
                return DarkTagMerchantFilterResult.Failed(
                    TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                    result.message,
                )
        }
    val snapshot: CatalogSnapshotView? = runCatching { facade.catalogSnapshot() }.getOrNull()
    val readPage =
        TagMerchantFilterPage(
            catalogItemVersion = expectedVersion,
            entries = annotated,
            hasMore = page.hasMore,
            nextCursor = page.nextCursor,
            catalog = catalog,
        )
    return darkTagMerchantFilterResultFromRead(
        TagMerchantFilterReadResult.Success(readPage),
        condition.tagIds,
        facade.ledgerId,
        totalCount = page.totalCount,
    ) { entry -> darkSearchResultItem(entry.row, snapshot, catalog) }
}
