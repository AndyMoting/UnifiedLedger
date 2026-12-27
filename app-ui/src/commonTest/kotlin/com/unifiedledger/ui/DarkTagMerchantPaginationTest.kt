package com.unifiedledger.ui

import com.unifiedledger.application.TagMerchantFilterCondition
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TagMerchantTagMatchMode
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.shell.DARK_DETAIL_MERCHANT_HISTORY_PAGE_SIZE
import com.unifiedledger.ui.shell.DARK_DETAIL_RELATED_ERROR_TEXT
import com.unifiedledger.ui.shell.DARK_LEDGER_GENERATION_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DARK_SEARCH_TAG_MERCHANT_OVERLAP_MESSAGE
import com.unifiedledger.ui.shell.DarkDetailHistoryAccumulationEffectKey
import com.unifiedledger.ui.shell.DarkDetailHistoryKey
import com.unifiedledger.ui.shell.DarkDetailHistoryPageEffectKey
import com.unifiedledger.ui.shell.DarkDetailMerchantHistoryController
import com.unifiedledger.ui.shell.DarkDetailRelatedRecordsController
import com.unifiedledger.ui.shell.DarkDetailRelationInput
import com.unifiedledger.ui.shell.DarkDetailRelationKind
import com.unifiedledger.ui.shell.DarkMerchantMonthlyAccumulation
import com.unifiedledger.ui.shell.DarkMerchantMonthlyAccumulationResult
import com.unifiedledger.ui.shell.DarkTagMerchantCatalog
import com.unifiedledger.ui.shell.DarkTagMerchantFilterEntry
import com.unifiedledger.ui.shell.DarkTagMerchantFilterPage
import com.unifiedledger.ui.shell.DarkTagMerchantFilterResult
import com.unifiedledger.ui.shell.DarkTagMerchantGateway
import com.unifiedledger.ui.shell.DarkTagMerchantSearchController
import com.unifiedledger.ui.shell.FakeDarkTagMerchantGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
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

    // ---- B09-13-03: detail same-merchant history / related records controllers ----

    private fun detailEntry(
        id: String,
        merchantId: MerchantId?,
        amountMinor: Long = 1_000L,
    ): DarkTagMerchantFilterEntry =
        DarkTagMerchantFilterEntry(
            row = filterEntry(id, amountMinor, emptyList(), "2026-03-10T02:00:00Z").row,
            tagIds = emptyList(),
            merchantId = merchantId,
        )

    private fun detailPage(
        entries: List<DarkTagMerchantFilterEntry>,
        hasMore: Boolean = false,
        nextCursor: TagMerchantFilterCursor? = null,
        totalCount: Long? = entries.size.toLong(),
    ): DarkTagMerchantFilterResult =
        DarkTagMerchantFilterResult.Loaded(
            DarkTagMerchantFilterPage(
                catalogItemVersion = 1L,
                entries = entries,
                hasMore = hasMore,
                nextCursor = nextCursor,
                tagGroupTotals = emptyMap(),
                totalCount = totalCount,
            ),
        )

    private fun detailKey(
        merchantId: MerchantId?,
        transactionId: String = "tx-1",
        ledgerId: LedgerId = darkTagMerchantLedgerId,
        generationKey: Int = 1,
    ): DarkDetailHistoryKey =
        DarkDetailHistoryKey(
            transactionId = TransactionId(transactionId),
            merchantId = merchantId,
            ledgerId = ledgerId,
            ledgerGenerationKey = generationKey,
        )

    @Test
    fun sameMerchantHistoryQueriesOnlyStableMerchantIdAndPaginatesStrictly() =
        runBlocking {
            val merchantA = MerchantId("m-a")
            val merchantB = MerchantId("m-b")
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            val calls = mutableListOf<Triple<TagMerchantFilterCondition, Int, TagMerchantFilterCursor?>>()
            gateway.filterResponder = { condition, pageSize, cursor ->
                calls += Triple(condition, pageSize, cursor)
                if (cursor == null) {
                    detailPage(
                        entries =
                            listOf(
                                detailEntry("tx-a1", merchantA),
                                // A same-display-name merchant B row must never leak into A's history.
                                detailEntry("tx-b1", merchantB),
                                detailEntry("tx-a2", merchantA),
                            ),
                        hasMore = true,
                        nextCursor = TagMerchantFilterCursor(100L, "tx-a2"),
                        totalCount = 3L,
                    )
                } else {
                    detailPage(entries = listOf(detailEntry("tx-a3", merchantA)), totalCount = 3L)
                }
            }
            val accumulationCalls = mutableListOf<Pair<MerchantId, YearMonth>>()
            gateway.accumulationResponder = { merchantId, month ->
                accumulationCalls += merchantId to month
                DarkMerchantMonthlyAccumulationResult.Loaded(
                    DarkMerchantMonthlyAccumulation(
                        merchantId = merchantId,
                        month = month,
                        netExpenseByCurrency = mapOf(cny to 20_000L),
                        transactionCount = 2,
                    ),
                )
            }
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val controller = DarkDetailMerchantHistoryController(gateway)
            controller.syncKey(detailKey(merchantA))
            assertTrue(controller.loadFirstPage(scope))
            assertEquals(listOf("tx-a1", "tx-a2"), controller.entries.map { it.row.transactionId.value })
            assertTrue(controller.entries.all { it.merchantId == merchantA })
            assertTrue(controller.entries.none { it.merchantId == merchantB })
            assertTrue(controller.hasMore)
            assertEquals(TagMerchantFilterCursor(100L, "tx-a2"), controller.nextCursor)
            assertEquals(3L, controller.totalCount)

            assertTrue(controller.loadMore(scope))
            assertEquals(listOf("tx-a1", "tx-a2", "tx-a3"), controller.entries.map { it.row.transactionId.value })
            assertFalse(controller.hasMore)
            assertNull(controller.nextCursor)
            assertNull(controller.loadMoreFailure)
            assertEquals(2, calls.size)
            assertTrue(
                calls.all { (condition, pageSize, _) ->
                    condition.merchantId == merchantA &&
                        condition.tagIds.isEmpty() &&
                        condition.tagMatch == TagMerchantTagMatchMode.Any &&
                        pageSize == DARK_DETAIL_MERCHANT_HISTORY_PAGE_SIZE
                },
            )
            assertEquals(listOf(null, TagMerchantFilterCursor(100L, "tx-a2")), calls.map { it.third })

            assertTrue(controller.loadAccumulation(scope, march))
            assertEquals(merchantA, controller.accumulation?.merchantId)
            assertEquals(march, controller.accumulation?.month)
            assertEquals(listOf(merchantA to march), accumulationCalls)
            assertNull(controller.accumulationFailure)
            assertFalse(controller.accumulationLoading)
        }

    @Test
    fun resolvingStatisticsMonthNeverRefetchesHistoryAndReloadKeyRefreshesBoth() =
        runBlocking {
            val merchantA = MerchantId("m-a")
            val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
            var filterCalls = 0
            gateway.filterResponder = { _, _, _ ->
                filterCalls += 1
                detailPage(entries = listOf(detailEntry("tx-a1", merchantA)), totalCount = 1L)
            }
            var accumulationCalls = 0
            gateway.accumulationResponder = { merchantId, month ->
                accumulationCalls += 1
                DarkMerchantMonthlyAccumulationResult.Loaded(
                    DarkMerchantMonthlyAccumulation(
                        merchantId = merchantId,
                        month = month,
                        netExpenseByCurrency = mapOf(cny to 1_500L),
                        transactionCount = 1,
                    ),
                )
            }
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val controller = DarkDetailMerchantHistoryController(gateway)
            val historyKey = detailKey(merchantA)
            val pageKey =
                DarkDetailHistoryPageEffectKey(
                    historyKey = historyKey,
                    reloadKey = 0,
                    reloadNonce = 0,
                )
            controller.syncKey(pageKey.historyKey)
            assertTrue(controller.loadFirstPage(scope))
            assertEquals(listOf("tx-a1"), controller.entries.map { it.row.transactionId.value })
            assertEquals(1, filterCalls)

            // Resolving month null -> YearMonth keeps the first-page effect key identical, so
            // history is neither cleared nor queried a second time.
            val accumulationKey = DarkDetailHistoryAccumulationEffectKey(page = pageKey, month = march)
            assertEquals(pageKey, DarkDetailHistoryAccumulationEffectKey(page = pageKey, month = null).page)
            assertEquals(pageKey, accumulationKey.page)
            controller.syncKey(accumulationKey.page.historyKey)
            assertTrue(controller.loadAccumulation(scope, march))
            assertEquals(1, filterCalls)
            assertEquals(listOf("tx-a1"), controller.entries.map { it.row.transactionId.value })
            assertEquals(1, accumulationCalls)
            assertEquals(march, controller.accumulation?.month)

            // An external mutation bumps reloadKey: both effect keys change and both loads refresh.
            val reloadedPageKey =
                DarkDetailHistoryPageEffectKey(
                    historyKey = historyKey,
                    reloadKey = 1,
                    reloadNonce = 0,
                )
            val reloadedAccumulationKey = DarkDetailHistoryAccumulationEffectKey(page = reloadedPageKey, month = march)
            assertFalse(reloadedPageKey == pageKey)
            assertFalse(reloadedAccumulationKey == accumulationKey)
            controller.syncKey(reloadedPageKey.historyKey)
            assertTrue(controller.loadFirstPage(scope))
            assertTrue(controller.loadAccumulation(scope, march))
            assertEquals(2, filterCalls)
            assertEquals(2, accumulationCalls)
            assertEquals(1, controller.entries.size)
        }

    @Test
    fun noMerchantIdIssuesZeroGatewayQueries() {
        val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
        var filterCalls = 0
        var accumulationCalls = 0
        gateway.filterResponder = { _, _, _ ->
            filterCalls += 1
            detailPage(entries = emptyList())
        }
        gateway.accumulationResponder = { merchantId, month ->
            accumulationCalls += 1
            DarkMerchantMonthlyAccumulationResult.Loaded(
                DarkMerchantMonthlyAccumulation(merchantId, month, mapOf(cny to 100L), 1),
            )
        }
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val controller = DarkDetailMerchantHistoryController(gateway)
        controller.syncKey(detailKey(null))
        assertFalse(controller.loadFirstPage(scope))
        assertFalse(controller.loadMore(scope))
        assertFalse(controller.loadAccumulation(scope, march))
        assertEquals(0, filterCalls)
        assertEquals(0, accumulationCalls)
        assertTrue(controller.entries.isEmpty())
        assertNull(controller.accumulation)
        assertNull(controller.failure)
    }

    @Test
    fun keyChangesClearStateImmediatelyAndDropLateMerchantAndAccumulationResponses() {
        val merchantA = MerchantId("m-a")
        val merchantB = MerchantId("m-b")
        val delegate = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
        val filterGate = CompletableDeferred<Unit>()
        val accumulationGate = CompletableDeferred<Unit>()
        var filterAttempt = 0
        var accumulationAttempt = 0
        val gateway =
            DetailHistorySuspendingGateway(
                delegate = delegate,
                filter = { condition, _, _ ->
                    if (condition.merchantId == merchantA && filterAttempt == 0) {
                        filterAttempt = 1
                        filterGate.await()
                        detailPage(entries = listOf(detailEntry("tx-a-late", merchantA)))
                    } else {
                        detailPage(entries = listOf(detailEntry("tx-b", merchantB)))
                    }
                },
                accumulation = { merchantId, month ->
                    if (merchantId == merchantA && accumulationAttempt == 0) {
                        accumulationAttempt = 1
                        accumulationGate.await()
                        DarkMerchantMonthlyAccumulationResult.Loaded(
                            DarkMerchantMonthlyAccumulation(merchantId, month, mapOf(cny to 111L), 1),
                        )
                    } else {
                        DarkMerchantMonthlyAccumulationResult.Loaded(
                            DarkMerchantMonthlyAccumulation(merchantId, month, mapOf(cny to 222L), 2),
                        )
                    }
                },
            )
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val controller = DarkDetailMerchantHistoryController(gateway)
        controller.syncKey(detailKey(merchantA))
        assertTrue(controller.loadFirstPage(scope))
        assertTrue(controller.loading)
        assertTrue(controller.loadAccumulation(scope, march))
        assertTrue(controller.accumulationLoading)

        // Changing any key component clears pages/accumulation synchronously.
        controller.syncKey(detailKey(merchantB))
        assertFalse(controller.loading)
        assertFalse(controller.accumulationLoading)
        assertTrue(controller.entries.isEmpty())
        assertNull(controller.accumulation)
        assertNull(controller.totalCount)
        assertNull(controller.nextCursor)
        assertFalse(controller.hasMore)

        assertTrue(controller.loadFirstPage(scope))
        assertEquals(listOf("tx-b"), controller.entries.map { it.row.transactionId.value })
        assertTrue(controller.loadAccumulation(scope, march))
        assertEquals(222L, controller.accumulation?.netExpenseByCurrency?.get(cny))

        // Late responses for A land after B has already loaded and must be ignored.
        filterGate.complete(Unit)
        accumulationGate.complete(Unit)
        assertEquals(listOf("tx-b"), controller.entries.map { it.row.transactionId.value })
        assertEquals(222L, controller.accumulation?.netExpenseByCurrency?.get(cny))
        assertFalse(controller.loading)
        assertFalse(controller.accumulationLoading)
        assertNull(controller.failure)
        assertNull(controller.accumulationFailure)

        // Transaction id, ledger id and ledger generation key changes also clear immediately.
        controller.syncKey(detailKey(merchantB, transactionId = "tx-other"))
        assertTrue(controller.entries.isEmpty())
        assertNull(controller.accumulation)
        assertTrue(controller.loadFirstPage(scope))
        assertEquals(listOf("tx-b"), controller.entries.map { it.row.transactionId.value })
        controller.syncKey(detailKey(merchantB, transactionId = "tx-other", ledgerId = LedgerId("ledger-other")))
        assertTrue(controller.entries.isEmpty())
        assertTrue(controller.loadFirstPage(scope))
        assertEquals(listOf("tx-b"), controller.entries.map { it.row.transactionId.value })
        controller.syncKey(
            detailKey(merchantB, transactionId = "tx-other", ledgerId = LedgerId("ledger-other"), generationKey = 2),
        )
        assertTrue(controller.entries.isEmpty())
        assertNull(controller.totalCount)
        assertNull(controller.nextCursor)
        assertFalse(controller.hasMore)
    }

    @Test
    fun leaseGenerationChangeDuringRequestRejectsResultAndRetrySucceeds() {
        val merchantA = MerchantId("m-a")
        var generation = 1
        val delegate = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
        val filterGate = CompletableDeferred<Unit>()
        val accumulationGate = CompletableDeferred<Unit>()
        var filterAttempts = 0
        var accumulationAttempts = 0
        val gateway =
            DetailHistorySuspendingGateway(
                delegate = delegate,
                filter = { _, _, _ ->
                    filterAttempts += 1
                    if (filterAttempts == 1) filterGate.await()
                    detailPage(entries = listOf(detailEntry("tx-a", merchantA)))
                },
                accumulation = { merchantId, month ->
                    accumulationAttempts += 1
                    if (accumulationAttempts == 1) accumulationGate.await()
                    DarkMerchantMonthlyAccumulationResult.Loaded(
                        DarkMerchantMonthlyAccumulation(merchantId, month, mapOf(cny to 500L), 1),
                    )
                },
            )
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val controller =
            DarkDetailMerchantHistoryController(
                gateway = gateway,
                leaseGeneration = { generation },
                isCurrentLeaseGeneration = { it == generation },
            )
        controller.syncKey(detailKey(merchantA))
        assertTrue(controller.loadFirstPage(scope))
        assertTrue(controller.loading)
        generation = 2
        filterGate.complete(Unit)
        assertFalse(controller.loading)
        assertTrue(controller.entries.isEmpty())
        assertEquals(DARK_LEDGER_GENERATION_CHANGED_MESSAGE, controller.failure)

        // Retry under the current generation succeeds.
        assertTrue(controller.loadFirstPage(scope))
        assertEquals(listOf("tx-a"), controller.entries.map { it.row.transactionId.value })
        assertNull(controller.failure)

        assertTrue(controller.loadAccumulation(scope, march))
        assertTrue(controller.accumulationLoading)
        generation = 3
        accumulationGate.complete(Unit)
        assertFalse(controller.accumulationLoading)
        assertNull(controller.accumulation)
        assertEquals(DARK_LEDGER_GENERATION_CHANGED_MESSAGE, controller.accumulationFailure)

        assertTrue(controller.loadAccumulation(scope, march))
        assertEquals(merchantA, controller.accumulation?.merchantId)
        assertEquals(500L, controller.accumulation?.netExpenseByCurrency?.get(cny))
        assertNull(controller.accumulationFailure)
        assertFalse(controller.accumulationLoading)
    }

    @Test
    fun duplicateAndOverlappingDetailPagesAreRejected() {
        val merchantA = MerchantId("m-a")
        val gateway = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
        var call = 0
        gateway.filterResponder = { _, _, cursor ->
            call += 1
            when {
                call == 1 -> {
                    detailPage(entries = listOf(detailEntry("tx-a1", merchantA), detailEntry("tx-a1", merchantA)))
                }
                cursor == null -> {
                    detailPage(
                        entries = listOf(detailEntry("tx-a1", merchantA)),
                        hasMore = true,
                        nextCursor = TagMerchantFilterCursor(100L, "tx-a1"),
                    )
                }
                else -> {
                    detailPage(entries = listOf(detailEntry("tx-a1", merchantA)), totalCount = 2L)
                }
            }
        }
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val controller = DarkDetailMerchantHistoryController(gateway)
        controller.syncKey(detailKey(merchantA))
        assertTrue(controller.loadFirstPage(scope))
        assertTrue(controller.entries.isEmpty())
        assertEquals(DARK_SEARCH_TAG_MERCHANT_OVERLAP_MESSAGE, controller.failure)
        assertFalse(controller.hasMore)
        assertNull(controller.nextCursor)

        // Fresh key: overlap on the second page keeps the first page and stops pagination.
        controller.syncKey(detailKey(merchantA, generationKey = 2))
        assertTrue(controller.loadFirstPage(scope))
        assertEquals(listOf("tx-a1"), controller.entries.map { it.row.transactionId.value })
        assertTrue(controller.loadMore(scope))
        assertEquals(listOf("tx-a1"), controller.entries.map { it.row.transactionId.value })
        assertEquals(DARK_SEARCH_TAG_MERCHANT_OVERLAP_MESSAGE, controller.loadMoreFailure)
        assertNull(controller.nextCursor)
        assertFalse(controller.hasMore)
    }

    @Test
    fun cancellationPropagatesUntouchedFromMerchantHistoryAndAccumulation() {
        val merchantA = MerchantId("m-a")
        val delegate = FakeDarkTagMerchantGateway(initialCatalog = baseCatalog())
        val filterGate = CompletableDeferred<Unit>()
        val accumulationGate = CompletableDeferred<Unit>()
        val gateway =
            DetailHistorySuspendingGateway(
                delegate = delegate,
                filter = { _, _, _ ->
                    filterGate.await()
                    throw CancellationException("cancelled history")
                },
                accumulation = { _, _ ->
                    accumulationGate.await()
                    throw CancellationException("cancelled accumulation")
                },
            )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val controller = DarkDetailMerchantHistoryController(gateway)
        controller.syncKey(detailKey(merchantA))
        assertTrue(controller.loadFirstPage(scope))
        val historyJob = scope.coroutineContext[kotlinx.coroutines.Job]!!.children.single()
        filterGate.complete(Unit)
        assertTrue(historyJob.isCancelled)
        assertFalse(controller.loading)
        assertNull(controller.failure)

        assertTrue(controller.loadAccumulation(scope, march))
        val accumulationJob = scope.coroutineContext[kotlinx.coroutines.Job]!!.children.single()
        accumulationGate.complete(Unit)
        assertTrue(accumulationJob.isCancelled)
        assertFalse(controller.accumulationLoading)
        assertNull(controller.accumulationFailure)
    }

    @Test
    fun relatedRecordsControllerIsHonestWhenUnwiredIsolatesFailuresAndRetries() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val unwired = DarkDetailRelatedRecordsController()
        unwired.syncTransaction(TransactionId("tx-1"))
        assertFalse(unwired.wired)
        assertTrue(unwired.load(scope))
        assertTrue(unwired.relations.isEmpty())
        assertNull(unwired.error)
        assertFalse(unwired.loading)

        var attempt = 0
        val wired =
            DarkDetailRelatedRecordsController(
                loadRelations = {
                    attempt += 1
                    if (attempt == 1) error("relation read failed")
                    listOf(
                        DarkDetailRelationInput(
                            relationKind = DarkDetailRelationKind.REFUND_LINKED,
                            targetTransactionId = TransactionId("tx-2"),
                            occurredAtText = "2026-03-10 10:00",
                        ),
                    )
                },
            )
        wired.syncTransaction(TransactionId("tx-1"))
        assertTrue(wired.wired)
        assertTrue(wired.load(scope))
        assertTrue(wired.relations.isEmpty())
        assertEquals(DARK_DETAIL_RELATED_ERROR_TEXT, wired.error)
        assertFalse(wired.loading)

        // Retry after the section-local failure succeeds.
        assertTrue(wired.load(scope))
        assertEquals(1, wired.relations.size)
        assertNull(wired.error)
        assertFalse(wired.loading)

        // A late response for a stale transaction is dropped.
        val gate = CompletableDeferred<Unit>()
        val late =
            DarkDetailRelatedRecordsController(
                loadRelations = {
                    gate.await()
                    listOf(
                        DarkDetailRelationInput(
                            relationKind = DarkDetailRelationKind.RELATED,
                            targetTransactionId = TransactionId("tx-stale"),
                            occurredAtText = "2026-03-10 10:00",
                        ),
                    )
                },
            )
        late.syncTransaction(TransactionId("tx-old"))
        assertTrue(late.load(scope))
        late.syncTransaction(TransactionId("tx-new"))
        gate.complete(Unit)
        assertTrue(late.relations.isEmpty())
        assertNull(late.error)
        assertFalse(late.loading)
    }
}

private class DetailHistorySuspendingGateway(
    private val delegate: FakeDarkTagMerchantGateway,
    private val filter: suspend (TagMerchantFilterCondition, Int, TagMerchantFilterCursor?) -> DarkTagMerchantFilterResult,
    private val accumulation: suspend (MerchantId, YearMonth) -> DarkMerchantMonthlyAccumulationResult,
) : DarkTagMerchantGateway by delegate {
    override suspend fun filterByTagMerchant(
        condition: TagMerchantFilterCondition,
        pageSize: Int,
        cursor: TagMerchantFilterCursor?,
    ): DarkTagMerchantFilterResult = filter(condition, pageSize, cursor)

    override suspend fun loadMerchantMonthlyAccumulation(
        merchantId: MerchantId,
        month: YearMonth,
    ): DarkMerchantMonthlyAccumulationResult = accumulation(merchantId, month)
}
