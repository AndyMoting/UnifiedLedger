package com.unifiedledger.ui

import com.unifiedledger.application.ImportFallbackCategories
import com.unifiedledger.application.ImportReviewRowsPage
import com.unifiedledger.ui.shell.DARK_IMPORT_READ_FAILED_MESSAGE
import com.unifiedledger.ui.shell.DarkImportPreviewResult
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkImportPreviewPagingTest : DarkImportTestSupport() {
    @Test
    fun previewLoadsAllPagesBeyond200RowsIncludingEarlierMonths() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val allRows =
                (1..250).map { index ->
                    val month = if (index <= 200) "2026-12" else "2026-10"
                    row(
                        id = "cand-$index",
                        counterparty = "示例商户$index",
                        accountLinkKey = "wechat",
                    ).copy(occurredAt = "$month-15T02:00:00Z")
                }
            world.readPort.rows = allRows
            val requestedCursors = mutableListOf<String?>()
            world.readPort.sessionPageBehavior = { sessionInputRef, pageSize, afterCandidateId ->
                requestedCursors += afterCandidateId
                val matching = allRows.filter { it.sourceInputRef == sessionInputRef }
                val startIndex =
                    if (afterCandidateId == null) {
                        0
                    } else {
                        matching.indexOfFirst { it.candidateId.value == afterCandidateId } + 1
                    }
                val slice = matching.drop(startIndex).take(pageSize.toInt())
                val nextCursor =
                    if (startIndex + slice.size < matching.size) {
                        slice.lastOrNull()?.candidateId?.value
                    } else {
                        null
                    }
                ImportReviewRowsPage(slice, nextCursor)
            }
            world.accountLinkRead.mappings = mapOf("wechat" to bankId)
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val loaded =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx"),
                )

            assertEquals(250, loaded.session.items.size)
            assertNull(loaded.session.nextAfterCandidateId)
            assertEquals(listOf(null, "cand-200"), requestedCursors)
            assertTrue(loaded.session.items.any { it.candidateId.value == "cand-250" })
        }

    @Test
    fun previewPaginationDeduplicatesCandidatesAcrossOverlappingPages() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val firstRow = row("cand-1", counterparty = "示例商户一")
            val secondRow = row("cand-2", counterparty = "示例商户二")
            val thirdRow = row("cand-3", counterparty = "示例商户三")
            world.readPort.rows = listOf(firstRow, secondRow, thirdRow)
            world.readPort.sessionPageBehavior = { _, _, afterCandidateId ->
                when (afterCandidateId) {
                    null -> ImportReviewRowsPage(listOf(firstRow, secondRow), "cand-2")
                    "cand-2" -> ImportReviewRowsPage(listOf(secondRow, thirdRow), null)
                    else -> ImportReviewRowsPage(emptyList(), null)
                }
            }
            world.accountLinkRead.mappings = mapOf("wechat" to bankId)
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val loaded =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx"),
                )

            val ids = loaded.session.items.map { it.candidateId.value }
            assertEquals(listOf("cand-1", "cand-2", "cand-3"), ids)
            assertEquals(ids.size, ids.toSet().size)
        }

    @Test
    fun previewPaginationFailsClosedWhenEmptyPageStillHasCursor() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val firstRow = row("cand-1", counterparty = "示例商户")
            world.readPort.rows = listOf(firstRow)
            var calls = 0
            world.readPort.sessionPageBehavior = { _, _, afterCandidateId ->
                calls += 1
                if (afterCandidateId == null) {
                    ImportReviewRowsPage(listOf(firstRow), "cand-1")
                } else {
                    ImportReviewRowsPage(emptyList(), "cand-1")
                }
            }
            world.accountLinkRead.mappings = mapOf("wechat" to bankId)
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val result = world.gateway.loadPreviewSession("sess", "wechat-xlsx")

            assertEquals(2, calls)
            val unavailable = assertIs<DarkImportPreviewResult.Unavailable>(result)
            assertEquals(DARK_IMPORT_READ_FAILED_MESSAGE, unavailable.message)
        }

    @Test
    fun previewPaginationGuardsAgainstRepeatedCursor() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val firstRow = row("cand-1", counterparty = "示例商户", accountLinkKey = "wechat")
            world.readPort.rows = listOf(firstRow)
            var calls = 0
            world.readPort.sessionPageBehavior = { _, _, _ ->
                calls += 1
                ImportReviewRowsPage(listOf(firstRow), "cand-1")
            }
            world.accountLinkRead.mappings = mapOf("wechat" to bankId)
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val result = world.gateway.loadPreviewSession("sess", "wechat-xlsx")

            assertEquals(2, calls)
            val unavailable = assertIs<DarkImportPreviewResult.Unavailable>(result)
            assertEquals(DARK_IMPORT_READ_FAILED_MESSAGE, unavailable.message)
        }

    @Test
    fun previewPaginationFailsClosedWhenPageBoundExceeded() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            var calls = 0
            world.readPort.sessionPageBehavior = { _, _, _ ->
                calls += 1
                ImportReviewRowsPage(
                    listOf(row("cand-$calls", counterparty = "示例商户$calls")),
                    "cursor-$calls",
                )
            }
            world.accountLinkRead.mappings = mapOf("wechat" to bankId)
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val result = world.gateway.loadPreviewSession("sess", "wechat-xlsx")

            assertEquals(500, calls)
            val unavailable = assertIs<DarkImportPreviewResult.Unavailable>(result)
            assertEquals(DARK_IMPORT_READ_FAILED_MESSAGE, unavailable.message)
        }
}
