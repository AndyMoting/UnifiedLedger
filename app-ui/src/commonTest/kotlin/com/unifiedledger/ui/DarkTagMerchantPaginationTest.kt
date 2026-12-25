package com.unifiedledger.ui

import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.TagId
import com.unifiedledger.ui.shell.DARK_SEARCH_TAG_MERCHANT_OVERLAP_MESSAGE
import com.unifiedledger.ui.shell.DarkTagMerchantCatalog
import com.unifiedledger.ui.shell.DarkTagMerchantFilterEntry
import com.unifiedledger.ui.shell.DarkTagMerchantFilterPage
import com.unifiedledger.ui.shell.DarkTagMerchantFilterResult
import com.unifiedledger.ui.shell.DarkTagMerchantSearchController
import com.unifiedledger.ui.shell.FakeDarkTagMerchantGateway
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkTagMerchantPaginationTest {
    private val cny = darkTagMerchantCny
    private val tagA = darkTagMerchantTagA
    private val march = darkTagMerchantMarch
    private val expenseId = darkTagMerchantExpenseId

    private fun baseCatalog(): DarkTagMerchantCatalog = darkTagMerchantBaseCatalog()

    private fun filterEntry(
        transactionId: String,
        amountMinor: Long,
        tagIds: List<TagId>,
        statisticsAt: String,
        expenseAccountId: AccountId = expenseId,
    ): com.unifiedledger.application.TagMerchantFilterEntry =
        darkTagMerchantFilterEntry(
            transactionId = transactionId,
            amountMinor = amountMinor,
            tagIds = tagIds,
            statisticsAt = statisticsAt,
            expenseAccountId = expenseAccountId,
        )

    // ---- overlapping cursor pages / write dismissal guards ----

    @Test
    fun overlappingCursorPageIsRejectedWithoutDoubleCountingTagGroupTotals() =
        runBlocking {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val controller = DarkTagMerchantSearchController(gateway, march)
            controller.toggleTag(tagA)
            val nextCursor = TagMerchantFilterCursor(100L, "tx-2")
            val firstPage =
                listOf(
                    DarkTagMerchantFilterEntry(
                        row = filterEntry("tx-1", 10_000L, listOf(tagA), "2026-03-10T02:00:00Z").row,
                        tagIds = listOf(tagA),
                        merchantId = null,
                    ),
                    DarkTagMerchantFilterEntry(
                        row = filterEntry("tx-2", 10_000L, listOf(tagA), "2026-03-10T01:00:00Z").row,
                        tagIds = listOf(tagA),
                        merchantId = null,
                    ),
                )
            val overlappingSecondPage =
                listOf(
                    // tx-2 repeats a previously loaded transaction: totals must never count it twice.
                    DarkTagMerchantFilterEntry(
                        row = filterEntry("tx-2", 10_000L, listOf(tagA), "2026-03-10T01:00:00Z").row,
                        tagIds = listOf(tagA),
                        merchantId = null,
                    ),
                    DarkTagMerchantFilterEntry(
                        row = filterEntry("tx-3", 10_000L, listOf(tagA), "2026-03-09T00:00:00Z").row,
                        tagIds = listOf(tagA),
                        merchantId = null,
                    ),
                )
            gateway.combinedFilterResponder = { _, _, cursor ->
                if (cursor == null) {
                    DarkTagMerchantFilterResult.Loaded(
                        DarkTagMerchantFilterPage(
                            catalogItemVersion = 1L,
                            entries = firstPage,
                            hasMore = true,
                            nextCursor = nextCursor,
                            tagGroupTotals = mapOf(tagA to mapOf(cny to 20_000L)),
                        ),
                    )
                } else {
                    DarkTagMerchantFilterResult.Loaded(
                        DarkTagMerchantFilterPage(
                            catalogItemVersion = 1L,
                            entries = overlappingSecondPage,
                            hasMore = false,
                            nextCursor = null,
                            tagGroupTotals = mapOf(tagA to mapOf(cny to 20_000L)),
                        ),
                    )
                }
            }
            assertTrue(controller.submit(scope))
            assertEquals(20_000L, controller.tagGroupTotals.getValue(tagA).getValue(cny))
            assertEquals(listOf("tx-1", "tx-2"), controller.entries.map { it.row.transactionId.value })

            assertTrue(controller.loadMore(scope))
            // Overlapping page was rejected: totals stay at the first page's value (not 40_000).
            assertEquals(20_000L, controller.tagGroupTotals.getValue(tagA).getValue(cny))
            assertEquals(listOf("tx-1", "tx-2"), controller.entries.map { it.row.transactionId.value })
            assertEquals(DARK_SEARCH_TAG_MERCHANT_OVERLAP_MESSAGE, controller.loadMoreFailure)
            assertNull(controller.nextCursor)
        }

    @Test
    fun firstPageDuplicateTransactionIdsAreRejectedBeforeAggregation() =
        runBlocking {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val controller = DarkTagMerchantSearchController(gateway, march)
            controller.toggleTag(tagA)
            val duplicate =
                DarkTagMerchantFilterEntry(
                    row = filterEntry("tx-1", 10_000L, listOf(tagA), "2026-03-10T02:00:00Z").row,
                    tagIds = listOf(tagA),
                    merchantId = null,
                )
            gateway.combinedFilterResponder = { _, _, _ ->
                DarkTagMerchantFilterResult.Loaded(
                    DarkTagMerchantFilterPage(
                        catalogItemVersion = 1L,
                        entries = listOf(duplicate, duplicate),
                        hasMore = true,
                        nextCursor = TagMerchantFilterCursor(100L, "tx-1"),
                        tagGroupTotals = mapOf(tagA to mapOf(cny to 10_000L)),
                    ),
                )
            }
            assertTrue(controller.submit(scope))
            assertTrue(controller.entries.isEmpty())
            assertEquals(DARK_SEARCH_TAG_MERCHANT_OVERLAP_MESSAGE, controller.failure)
            assertTrue(controller.tagGroupTotals.isEmpty())
            assertNull(controller.nextCursor)
            assertFalse(controller.hasMore)
            assertNull(controller.loadMoreFailure)
        }
}
