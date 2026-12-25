package com.unifiedledger.ui

import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.TagMerchantFilterCondition
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.shell.DARK_MINE_CATEGORY_MANAGEMENT_CARD_KEY
import com.unifiedledger.ui.shell.DARK_MINE_IMPORT_SESSION_CARD_KEY
import com.unifiedledger.ui.shell.DARK_MINE_SETTINGS_CARD_ORDER
import com.unifiedledger.ui.shell.DARK_MINE_TAG_MERCHANT_CARD_KEY
import com.unifiedledger.ui.shell.DARK_SEARCH_MERCHANT_MONTH_EMPTY_TEXT
import com.unifiedledger.ui.shell.DARK_SEARCH_TAG_GROUP_NON_ADDITIVE_DISCLOSURE
import com.unifiedledger.ui.shell.DarkMerchantMonthlyAccumulation
import com.unifiedledger.ui.shell.DarkMerchantMonthlyAccumulationResult
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.DarkTagMerchantCatalog
import com.unifiedledger.ui.shell.DarkTagMerchantFilterEntry
import com.unifiedledger.ui.shell.DarkTagMerchantFilterPage
import com.unifiedledger.ui.shell.DarkTagMerchantFilterResult
import com.unifiedledger.ui.shell.DarkTagMerchantItem
import com.unifiedledger.ui.shell.DarkTagMerchantSearchController
import com.unifiedledger.ui.shell.FakeDarkTagMerchantGateway
import com.unifiedledger.ui.shell.darkSearchMerchantAccumulationAmountLines
import com.unifiedledger.ui.shell.darkSearchMerchantAccumulationDisclosure
import com.unifiedledger.ui.shell.darkSearchTagGroupTotalDisplays
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkSearchTagMerchantWiringTest {
    private val cny = darkShellR6Cny
    private val tagA = TagId("tag-a")
    private val tagB = TagId("tag-b")
    private val merchantId = MerchantId("merchant-1")
    private val month = YearMonth(2026, 3)

    private fun catalog(): DarkTagMerchantCatalog =
        DarkTagMerchantCatalog(
            tags =
                listOf(
                    DarkTagMerchantItem(CatalogItemKind.TAG, tagA.value, "餐饮", active = true, tombstoned = false, revision = 1L),
                    DarkTagMerchantItem(CatalogItemKind.TAG, tagB.value, "交通", active = true, tombstoned = false, revision = 1L),
                ),
            merchants =
                listOf(
                    DarkTagMerchantItem(CatalogItemKind.MERCHANT, merchantId.value, "商家甲", active = true, tombstoned = false, revision = 1L),
                ),
            counterparties = emptyList(),
            catalogItemVersion = 1L,
        )

    private fun entry(
        id: String,
        statisticsAt: String,
        tagIds: List<TagId> = listOf(tagA),
        merchant: MerchantId? = null,
    ): DarkTagMerchantFilterEntry {
        val instant = Instant.parse(statisticsAt)
        return DarkTagMerchantFilterEntry(
            row =
                LedgerEntryRow(
                    transactionId = TransactionId(id),
                    currentVersionId = TransactionVersionId("version-$id"),
                    kind = TransactionKind.EXPENSE,
                    occurredAt = instant,
                    statisticsAt = instant,
                    note = null,
                    postings =
                        listOf(
                            Posting(PostingId("p-$id-e"), AccountId("expense"), Money.ofMinor(1_200L, cny)),
                            Posting(PostingId("p-$id-a"), AccountId("asset"), Money.ofMinor(-1_200L, cny)),
                        ),
                ),
            tagIds = tagIds,
            merchantId = merchant,
        )
    }

    // ---------------------------------------------------------------- Mine card order + restore guard

    @Test
    fun mineSettingsCardsPlaceTagMerchantEntryRightBelowCategoryManagement() {
        assertEquals(
            DARK_MINE_SETTINGS_CARD_ORDER.indexOf(DARK_MINE_CATEGORY_MANAGEMENT_CARD_KEY) + 1,
            DARK_MINE_SETTINGS_CARD_ORDER.indexOf(DARK_MINE_TAG_MERCHANT_CARD_KEY),
        )
        assertNotNull(DARK_MINE_IMPORT_SESSION_CARD_KEY)
        assertTrue(DarkMineStep.TAG_MERCHANT_MANAGER in DarkMineStep.entries)
        assertTrue(DarkMineStep.IMPORT_SESSION_MANAGEMENT in DarkMineStep.entries)
    }

    // ---------------------------------------------------------------- search tag/merchant mode

    @Test
    fun tagMerchantFilterModeQueriesGatewayAccumulatesPagesAndKeepsTagGroupsNonAdditive() =
        runBlocking {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = catalog())
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val controller = DarkTagMerchantSearchController(gateway, month)
            assertTrue(controller.loadCatalog(scope))
            assertEquals(1, gateway.catalogLoads)
            assertEquals(listOf("餐饮", "交通"), controller.catalog!!.tags.map { it.name })

            val firstEntry = entry("tx-1", "2026-03-10T02:00:00Z", listOf(tagA, tagB), merchantId)
            val secondEntry = entry("tx-2", "2026-03-10T01:00:00Z", listOf(tagA))
            val calls = mutableListOf<Pair<TagMerchantFilterCondition, TagMerchantFilterCursor?>>()
            val nextCursor = TagMerchantFilterCursor(100L, "tx-2")
            gateway.filterResponder = { condition, _, cursor ->
                calls += condition to cursor
                if (cursor == null) {
                    DarkTagMerchantFilterResult.Loaded(
                        DarkTagMerchantFilterPage(
                            catalogItemVersion = 1L,
                            entries = listOf(secondEntry, firstEntry),
                            hasMore = true,
                            nextCursor = nextCursor,
                            tagGroupTotals = mapOf(tagA to mapOf(cny to 2_000L), tagB to mapOf(cny to 1_200L)),
                        ),
                    )
                } else {
                    val thirdEntry = entry("tx-3", "2026-03-09T00:00:00Z", listOf(tagA), merchantId)
                    DarkTagMerchantFilterResult.Loaded(
                        DarkTagMerchantFilterPage(
                            catalogItemVersion = 1L,
                            entries = listOf(thirdEntry),
                            hasMore = false,
                            nextCursor = null,
                            tagGroupTotals = mapOf(tagA to mapOf(cny to 1_200L)),
                        ),
                    )
                }
            }

            controller.toggleTag(tagA)
            controller.toggleTag(tagB)
            controller.selectMerchant(merchantId)
            assertTrue(controller.filterActive)
            assertTrue(controller.submit(scope))

            assertEquals(setOf(tagA, tagB), calls.first().first.tagIds)
            assertEquals(merchantId, calls.first().first.merchantId)
            assertEquals(listOf("tx-1", "tx-2"), controller.entries.map { it.row.transactionId.value })
            assertEquals(nextCursor, controller.nextCursor)
            assertEquals(2_000L, controller.tagGroupTotals.getValue(tagA).getValue(cny))
            assertEquals(1_200L, controller.tagGroupTotals.getValue(tagB).getValue(cny))
            val displays = darkSearchTagGroupTotalDisplays(controller.tagGroupTotals, controller.catalog)
            assertEquals(listOf("交通", "餐饮"), displays.map { it.tagName })
            assertTrue(displays.all { it.amountLines.isNotEmpty() })
            assertTrue(DARK_SEARCH_TAG_GROUP_NON_ADDITIVE_DISCLOSURE.contains("不可相加"))
            assertFalse(DARK_SEARCH_TAG_GROUP_NON_ADDITIVE_DISCLOSURE.isBlank())

            assertTrue(controller.loadMore(scope))
            assertEquals(nextCursor, calls.last().second)
            assertEquals(listOf("tx-1", "tx-2", "tx-3"), controller.entries.map { it.row.transactionId.value })
            assertEquals(3_200L, controller.tagGroupTotals.getValue(tagA).getValue(cny))
            assertEquals(1_200L, controller.tagGroupTotals.getValue(tagB).getValue(cny))
            assertTrue(controller.tagGroupTotals.getValue(tagA).getValue(cny)!! != 1_200L + 1_200L)
        }

    @Test
    fun searchTagMerchantFilterFailsClosedInsteadOfRenderingEmptyOrZero() =
        runBlocking {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = catalog())
            val scope = CoroutineScope(Dispatchers.Unconfined)
            gateway.filterResponder = { _, _, _ ->
                DarkTagMerchantFilterResult.Failed(
                    TagMerchantFilterFailureCode.FILTER_MISSING_PROJECTION,
                    "消费统计尚未就绪，暂时无法读取",
                )
            }
            val controller = DarkTagMerchantSearchController(gateway, month)
            controller.toggleTag(tagA)
            assertTrue(controller.submit(scope))
            assertTrue(controller.entries.isEmpty())
            assertEquals("消费统计尚未就绪，暂时无法读取", controller.failure)
            assertNull(controller.nextCursor)
        }

    @Test
    fun merchantMonthlyAccumulationShowsMandatoryDisclosureAndFailsClosedOnError() =
        runBlocking {
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = catalog())
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val asked = mutableListOf<Pair<MerchantId, YearMonth>>()
            gateway.accumulationResponder = { merchant, targetMonth ->
                asked += merchant to targetMonth
                DarkMerchantMonthlyAccumulationResult.Loaded(
                    DarkMerchantMonthlyAccumulation(
                        merchantId = merchant,
                        month = targetMonth,
                        netExpenseByCurrency = mapOf(cny to 1_234L),
                        transactionCount = 3,
                    ),
                )
            }
            val controller = DarkTagMerchantSearchController(gateway, month)
            controller.selectMerchant(merchantId)
            assertTrue(controller.loadAccumulation(scope))
            assertEquals(listOf(merchantId to month), asked)
            val loaded = assertNotNull(controller.accumulation)
            assertEquals("不含特殊消费", loaded.disclosure)
            assertEquals("不含特殊消费", darkSearchMerchantAccumulationDisclosure(loaded))
            assertEquals(listOf("12.34 CNY"), darkSearchMerchantAccumulationAmountLines(loaded))
            assertNull(controller.accumulationFailure)

            gateway.accumulationResponder = { _, _ ->
                DarkMerchantMonthlyAccumulationResult.Failed(
                    TagMerchantFilterFailureCode.FILTER_MISSING_PROJECTION,
                    "消费统计尚未就绪，暂时无法读取",
                )
            }
            controller.selectMonth(YearMonth(2026, 4))
            assertTrue(controller.loadAccumulation(scope))
            assertNull(controller.accumulation)
            assertEquals("消费统计尚未就绪，暂时无法读取", controller.accumulationFailure)
            assertTrue(controller.accumulation == null)
            assertTrue(controller.accumulationFailure != DARK_SEARCH_MERCHANT_MONTH_EMPTY_TEXT)
        }
}
