package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportDecisionDraftInput
import com.unifiedledger.application.ImportDecisionDraftShape
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteProjection
import com.unifiedledger.ui.shell.DarkImportBatchResult
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DarkImportBatchResumeTest : DarkImportTestSupport() {
    @Test
    fun resumedBatchRebuildsUndeliveredItemsFromLatestDecisionsAndSkipsConfirmedRows() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val pendingRow = row("cand-pending", counterparty = "仍待确认", accountLinkKey = "wechat")
            val confirmedRow = row("cand-confirmed", counterparty = "已入账", accountLinkKey = "wechat").copy(candidateStatus = "confirmed")
            world.readPort.rows = listOf(pendingRow, confirmedRow)
            val staleDraft =
                ImportDecisionDraft(
                    categoryId = foodLeafId,
                    fundingAccountId = cashId,
                )
            val existingItems =
                listOf(
                    ImportBatchItem(
                        candidateId = pendingRow.candidateId,
                        requestId = ImportRequestId("req-pending"),
                        draft = staleDraft,
                        expectedContentHash = pendingRow.contentHash,
                        rowPresentAtAuthorization = true,
                    ),
                    ImportBatchItem(
                        candidateId = confirmedRow.candidateId,
                        requestId = ImportRequestId("req-confirmed"),
                        draft = staleDraft,
                        expectedContentHash = confirmedRow.contentHash,
                        rowPresentAtAuthorization = true,
                    ),
                )

            val result =
                assertIs<DarkImportBatchResult.Completed>(
                    world.gateway.confirmBatch(
                        sessionInputRef = "sess",
                        formatId = "wechat-xlsx",
                        candidateIds = existingItems.map { it.candidateId }.toSet(),
                        decisions =
                            mapOf(
                                pendingRow.candidateId to
                                    DarkImportConfirmDecision(
                                        categoryId = snackLeafId,
                                        fundingAccountId = bankId,
                                    ),
                                confirmedRow.candidateId to
                                    DarkImportConfirmDecision(
                                        categoryId = snackLeafId,
                                        fundingAccountId = bankId,
                                    ),
                            ),
                        existingItems = existingItems,
                        confirmedAt = "2026-12-17T04:00:00Z",
                    ),
                )

            // Only the still-pending item is dispatched, reusing its request id but NOT its stale draft.
            assertEquals(1, world.confirmCommit.calls.size)
            val call = world.confirmCommit.calls.single()
            assertEquals(pendingRow.candidateId, call.second.candidateId)
            assertEquals("req-pending", call.first.requestId.value)
            val fields = assertIs<ImportConfirmDecisionFields.OrdinaryFlow>(call.second.confirmDecisionFields)
            assertEquals(snackLeafId, fields.categoryId)
            assertEquals(bankId, fields.fundingAccountId)

            val pendingOutcome =
                result.results.single { it.item.candidateId == pendingRow.candidateId }.outcome
            assertIs<com.unifiedledger.ui.ImportBatchItemOutcome.Confirmed>(pendingOutcome)
            assertEquals(1, result.results.size)
            assertTrue(result.results.none { it.item.candidateId == confirmedRow.candidateId })
            assertTrue(result.remainingItems.isEmpty())
        }

    @Test
    fun resumedBatchUsesSavedSessionDraftWhenNoCurrentDecisionIsProvided(): Unit =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val pendingRow = row("cand-saved", counterparty = "使用保存草稿", accountLinkKey = "wechat")
            world.readPort.rows = listOf(pendingRow)
            world.prefillRead.drafts =
                mapOf(
                    pendingRow.candidateId to
                        ImportDecisionDraftInput(
                            shape = ImportDecisionDraftShape.ORDINARY_FLOW,
                            categoryId = snackLeafId,
                            fundingAccountId = bankId,
                        ),
                )
            val existingItems =
                listOf(
                    ImportBatchItem(
                        candidateId = pendingRow.candidateId,
                        requestId = ImportRequestId("req-saved"),
                        draft =
                            ImportDecisionDraft(
                                categoryId = foodLeafId,
                                fundingAccountId = cashId,
                            ),
                        expectedContentHash = pendingRow.contentHash,
                        rowPresentAtAuthorization = true,
                    ),
                )

            val result =
                assertIs<DarkImportBatchResult.Completed>(
                    world.gateway.confirmBatch(
                        sessionInputRef = "sess",
                        formatId = "wechat-xlsx",
                        candidateIds = setOf(pendingRow.candidateId),
                        decisions = emptyMap(),
                        existingItems = existingItems,
                    ),
                )

            assertEquals(1, world.confirmCommit.calls.size)
            val fields =
                assertIs<ImportConfirmDecisionFields.OrdinaryFlow>(
                    world.confirmCommit.calls
                        .single()
                        .second.confirmDecisionFields,
                )
            assertEquals(snackLeafId, fields.categoryId)
            assertEquals(bankId, fields.fundingAccountId)
            assertEquals(
                "req-saved",
                world.confirmCommit.calls
                    .single()
                    .first.requestId.value,
            )
            assertIs<com.unifiedledger.ui.ImportBatchItemOutcome.Confirmed>(result.results.single().outcome)
        }

    @Test
    fun resumedBatchPropagatesCancellationWhileReadingCurrentRows() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val pendingRow = row("cand-cancel", counterparty = "取消测试", accountLinkKey = "wechat")
            world.readPort.rows = listOf(pendingRow)
            world.readPort.candidateIdQueryError = CancellationException("resume row read cancelled")
            val existingItems =
                listOf(
                    ImportBatchItem(
                        candidateId = pendingRow.candidateId,
                        requestId = ImportRequestId("req-cancel"),
                        draft = ImportDecisionDraft(categoryId = foodLeafId, fundingAccountId = cashId),
                        expectedContentHash = pendingRow.contentHash,
                        rowPresentAtAuthorization = true,
                    ),
                )

            assertFailsWith<CancellationException> {
                world.gateway.confirmBatch(
                    sessionInputRef = "sess",
                    formatId = "wechat-xlsx",
                    candidateIds = setOf(pendingRow.candidateId),
                    decisions =
                        mapOf(
                            pendingRow.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId),
                        ),
                    existingItems = existingItems,
                )
            }
            assertTrue(world.confirmCommit.calls.isEmpty())
        }

    @Test
    fun resumedBatchRequiresUnchangedHashRouteSessionAndMatchingCandidateIds() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val pendingRow = row("cand-resume-guard", counterparty = "续跑校验", accountLinkKey = "wechat")
            world.readPort.rows = listOf(pendingRow)
            val draft = ImportDecisionDraft(categoryId = foodLeafId, fundingAccountId = cashId)
            val decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)

            suspend fun attempt(
                existing: List<ImportBatchItem>,
                ids: Set<ImportCandidateId> = existing.map { it.candidateId }.toSet(),
                session: String = "sess",
            ): DarkImportBatchResult =
                world.gateway.confirmBatch(
                    sessionInputRef = session,
                    formatId = "wechat-xlsx",
                    candidateIds = ids,
                    decisions = mapOf(pendingRow.candidateId to decision),
                    existingItems = existing,
                    confirmedAt = "2026-12-17T04:00:00Z",
                )
            val baseItem =
                ImportBatchItem(
                    candidateId = pendingRow.candidateId,
                    requestId = ImportRequestId("req-resume-guard"),
                    draft = draft,
                    expectedContentHash = pendingRow.contentHash,
                    rowPresentAtAuthorization = true,
                )

            assertIs<DarkImportBatchResult.Unavailable>(attempt(listOf(baseItem.copy(expectedContentHash = null))))
            assertIs<DarkImportBatchResult.Unavailable>(attempt(listOf(baseItem.copy(expectedContentHash = "sha256:stale"))))
            assertIs<DarkImportBatchResult.Unavailable>(attempt(listOf(baseItem), session = ""))
            assertIs<DarkImportBatchResult.Unavailable>(attempt(listOf(baseItem), session = "other-session"))
            assertIs<DarkImportBatchResult.Unavailable>(
                attempt(
                    listOf(baseItem),
                    ids = setOf(pendingRow.candidateId, ImportCandidateId("extra-candidate")),
                ),
            )
            val emptyScope = assertIs<DarkImportBatchResult.Completed>(attempt(listOf(baseItem), ids = emptySet()))
            assertTrue(emptyScope.results.isEmpty())
            assertTrue(world.confirmCommit.calls.isEmpty())

            val routeProjection =
                ImportRouteProjection(
                    sequence = 2,
                    kind = ImportRouteKind.ORDINARY_EXPENSE,
                    categoryId = foodLeafId.value,
                    fundingAccountId = cashId.value,
                    fromAccountId = null,
                    toAccountId = null,
                    reviewFlags = null,
                )
            val routedRow = pendingRow.copy(route = routeProjection)
            world.readPort.rows = listOf(routedRow)
            val staleRoute =
                ImportBatchRouteSnapshot(
                    sequence = 1,
                    kind = ImportRouteKind.ORDINARY_EXPENSE,
                    categoryId = foodLeafId,
                    fundingAccountId = cashId,
                    fromAccountId = null,
                    toAccountId = null,
                    reviewFlags = null,
                )
            assertIs<DarkImportBatchResult.Unavailable>(
                attempt(listOf(baseItem.copy(route = staleRoute, expectedContentHash = routedRow.contentHash))),
            )
            assertTrue(world.confirmCommit.calls.isEmpty())
        }
}
