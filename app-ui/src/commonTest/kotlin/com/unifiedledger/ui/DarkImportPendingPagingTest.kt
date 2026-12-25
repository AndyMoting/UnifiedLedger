package com.unifiedledger.ui

import com.unifiedledger.application.ImportFallbackCategories
import com.unifiedledger.application.ImportReviewRowsPage
import com.unifiedledger.ui.shell.DarkImportConfirmResult
import com.unifiedledger.ui.shell.DarkImportPendingPageResult
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkImportPendingPagingTest : DarkImportTestSupport() {
    @Test
    fun pendingLoadPrefillsFallbacksAndConfirmPreAppendsRouteBeforeConfirming() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val transferRow =
                row(
                    "cand-pending-transfer",
                    candidateKind = "transfer_flow_missing_leg",
                    direction = "out",
                    counterparty = "转账",
                    accountLinkKey = "/",
                )
            world.readPort.rows = listOf(transferRow)
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val loaded = assertIs<DarkImportPendingPageResult.Loaded>(world.gateway.loadPendingCandidates("sess", null))
            val item = loaded.items.single()
            assertTrue(item.selectable)
            assertTrue(item.needsRoutePreAppend)
            assertEquals(cashId, item.defaultDecision.fundingAccountId)
            assertEquals(otherLeafId, item.defaultDecision.categoryId)

            val confirmed =
                assertIs<DarkImportConfirmResult.Accepted>(
                    world.gateway.confirmCandidate(transferRow.candidateId, item.defaultDecision),
                )
            assertEquals(1, world.routeCommit.requests.size)
            assertEquals(1, world.confirmCommit.calls.size)
            val route = world.routeCommit.requests.single()
            assertEquals(com.unifiedledger.application.ImportRouteKind.ORDINARY_EXPENSE, route.routeKind)
            assertEquals(otherLeafId, route.categoryId)
            assertEquals(cashId, route.fundingAccountId)
            assertEquals(
                1,
                world.confirmCommit.calls
                    .single()
                    .second.routeSequence,
            )
            assertTrue(confirmed.receipt.candidateId == transferRow.candidateId)
        }

    @Test
    fun pendingPagingAdvancesPastNonPendingPagesAndClearsStaleCursor() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val pendingRow = row("cand-pending", counterparty = "示例商户", accountLinkKey = "wechat")
            val confirmedRow =
                row("cand-confirmed", counterparty = "已确认", accountLinkKey = "wechat")
                    .copy(candidateStatus = "confirmed")
            val requests = mutableListOf<String?>()
            world.readPort.ledgerPageBehavior = { _, afterCandidateId ->
                requests += afterCandidateId
                when (afterCandidateId) {
                    null -> ImportReviewRowsPage(listOf(pendingRow), "cand-pending")
                    "cand-pending" -> ImportReviewRowsPage(listOf(confirmedRow), null)
                    else -> ImportReviewRowsPage(emptyList(), null)
                }
            }
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val loaded =
                assertIs<DarkImportPendingPageResult.Loaded>(
                    world.gateway.loadPendingCandidates(null, null),
                )

            assertEquals(listOf("cand-pending"), loaded.items.map { it.candidateId.value })
            assertNull(loaded.nextAfterCandidateId)
            assertEquals(listOf(null, "cand-pending"), requests)
            assertEquals(0, world.readPort.ledgerCountCalls, "the pending paging loop must not pay for an unused total count")
        }

    @Test
    fun pendingPagingTreatsRepeatedCursorAsEnd() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val pendingRow = row("cand-pending", counterparty = "示例商户", accountLinkKey = "wechat")
            val requests = mutableListOf<String?>()
            world.readPort.ledgerPageBehavior = { _, afterCandidateId ->
                requests += afterCandidateId
                if (afterCandidateId == null) {
                    ImportReviewRowsPage(listOf(pendingRow), "cand-pending")
                } else {
                    ImportReviewRowsPage(emptyList(), "cand-pending")
                }
            }
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val loaded =
                assertIs<DarkImportPendingPageResult.Loaded>(
                    world.gateway.loadPendingCandidates(null, null),
                )

            assertEquals(listOf("cand-pending"), loaded.items.map { it.candidateId.value })
            assertNull(loaded.nextAfterCandidateId)
            assertEquals(listOf(null, "cand-pending"), requests)
        }

    @Test
    fun pendingPagingDeduplicatesRepeatedNonEmptyPageRows() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val pendingRow = row("cand-pending", counterparty = "示例商户", accountLinkKey = "wechat")
            val requests = mutableListOf<String?>()
            world.readPort.ledgerPageBehavior = { _, afterCandidateId ->
                requests += afterCandidateId
                when (afterCandidateId) {
                    null -> ImportReviewRowsPage(listOf(pendingRow), "cand-pending")
                    "cand-pending" -> ImportReviewRowsPage(listOf(pendingRow), "cand-next")
                    else -> ImportReviewRowsPage(emptyList(), null)
                }
            }
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val loaded =
                assertIs<DarkImportPendingPageResult.Loaded>(
                    world.gateway.loadPendingCandidates(null, null),
                )

            assertEquals(listOf("cand-pending"), loaded.items.map { it.candidateId.value })
            assertNull(loaded.nextAfterCandidateId)
            assertEquals(listOf(null, "cand-pending", "cand-next"), requests)
        }

    @Test
    fun pendingPagingStopsOncePendingPageIsFull() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val pendingRows =
                (1..50).map { index ->
                    row("cand-$index", counterparty = "示例商户$index", accountLinkKey = "wechat")
                }
            var requests = 0
            world.readPort.ledgerPageBehavior = { _, _ ->
                requests += 1
                ImportReviewRowsPage(pendingRows, "cand-next")
            }
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val loaded =
                assertIs<DarkImportPendingPageResult.Loaded>(
                    world.gateway.loadPendingCandidates(null, null),
                )

            assertEquals(50, loaded.items.size)
            assertEquals("cand-next", loaded.nextAfterCandidateId)
            assertEquals(1, requests)
        }
}
