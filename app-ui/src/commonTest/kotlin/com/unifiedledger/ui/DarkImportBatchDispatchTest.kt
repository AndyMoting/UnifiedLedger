package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateDecisionResult
import com.unifiedledger.application.ImportCandidateDetailRow
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportReceipt
import com.unifiedledger.application.ImportRefundRouting
import com.unifiedledger.application.ImportRefundUnlinkedReason
import com.unifiedledger.application.ImportRouteRevisionResult
import com.unifiedledger.application.SpineDiagnostics
import com.unifiedledger.ui.shell.DarkImportBatchResult
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkImportUnknownCheckResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkImportBatchDispatchTest : DarkImportTestSupport() {
    @Test
    fun missingLegTransferAndRefundUseTwoStepRouteThenConfirm() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out", counterparty = "转账")
            val refundRow =
                row(
                    "cand-refund",
                    candidateKind = "ordinary_flow",
                    direction = "in",
                    statusToken = "refund_settled",
                    fundingRuleId = "wechat-refund-income-v1",
                    counterparty = "退款",
                )
            world.readPort.rows = listOf(transferRow, refundRow)
            world.readPort.details[refundRow.candidateId] =
                ImportCandidateDetailRow(
                    row = refundRow,
                    statusHistoryCount = 0,
                    refundRouting = ImportRefundRouting.Unlinked(ImportRefundUnlinkedReason.NO_TRUSTED_ORIGINAL),
                )
            val decisions =
                mapOf(
                    transferRow.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId),
                    refundRow.candidateId to DarkImportConfirmDecision(categoryId = salaryLeafId, fundingAccountId = cashId),
                )

            val result =
                world.gateway.confirmBatch(
                    sessionInputRef = "sess",
                    formatId = "wechat-xlsx",
                    candidateIds = setOf(transferRow.candidateId, refundRow.candidateId),
                    decisions = decisions,
                )
            val completed = assertIs<DarkImportBatchResult.Completed>(result)
            assertEquals(2, completed.results.count { it.outcome is com.unifiedledger.ui.ImportBatchItemOutcome.Confirmed })
            assertEquals(2, world.routeCommit.requests.size)
            assertEquals(2, world.confirmCommit.calls.size)

            val transferRoute = world.routeCommit.requests.single { it.candidateId == transferRow.candidateId }
            assertEquals(com.unifiedledger.application.ImportRouteKind.ORDINARY_EXPENSE, transferRoute.routeKind)
            assertEquals(foodLeafId, transferRoute.categoryId)
            assertEquals(cashId, transferRoute.fundingAccountId)
            assertTrue(
                transferRoute.identity.requestId.value
                    .startsWith("route-"),
            )
            assertNotNull(transferRoute.reviewFlags)
            assertTrue(transferRoute.reviewFlags!!.contains("missing-leg-as-ordinary"))

            val refundRoute = world.routeCommit.requests.single { it.candidateId == refundRow.candidateId }
            assertEquals(com.unifiedledger.application.ImportRouteKind.REFUND_FALLBACK_INCOME, refundRoute.routeKind)
            assertEquals(salaryLeafId, refundRoute.categoryId)
            assertEquals(cashId, refundRoute.fundingAccountId)
            assertTrue(
                refundRoute.identity.requestId.value
                    .startsWith("route-"),
            )
            assertTrue(transferRoute.identity.requestId != refundRoute.identity.requestId)
            assertTrue(refundRoute.reviewFlags!!.contains("refund-fallback-unlinked"))

            world.confirmCommit.calls.forEach { (_, snapshot) ->
                assertEquals(1, snapshot.routeSequence)
                assertIs<ImportConfirmDecisionFields.OrdinaryFlow>(snapshot.confirmDecisionFields)
            }
            // Confirm requests use their own request ids, never the route append ids.
            val confirmIds = world.confirmCommit.calls.map { it.first.requestId.value }
            assertTrue(confirmIds.none { it.startsWith("route-") })
        }

    @Test
    fun failedRoutePreAppendNeverConfirmsTheItem() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out")
            world.readPort.rows = listOf(transferRow)
            world.routeCommit.behavior = { request ->
                ImportRouteRevisionResult.Rejected(SpineDiagnostics.routeShapeInvalid(request.candidateId))
            }

            val result =
                world.gateway.confirmBatch(
                    sessionInputRef = "sess",
                    formatId = "wechat-xlsx",
                    candidateIds = setOf(transferRow.candidateId),
                    decisions = mapOf(transferRow.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)),
                )
            val completed = assertIs<DarkImportBatchResult.Completed>(result)
            assertEquals(1, world.routeCommit.requests.size)
            assertTrue(world.confirmCommit.calls.isEmpty())
            val outcome = assertIs<com.unifiedledger.ui.ImportBatchItemOutcome.Rejected>(completed.results.single().outcome)
            assertEquals("SPINE_ROUTE_SHAPE_INVALID", outcome.code)
        }

    @Test
    fun unknownCommitPausesAndRecheckReplaysTheSameRequestId() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val row1 = row("cand-1", counterparty = "商户一")
            val row2 = row("cand-2", counterparty = "商户二")
            world.readPort.rows = listOf(row1, row2)
            var failedOnce = false
            world.confirmCommit.behavior = { identity, snapshot ->
                if (!failedOnce) {
                    failedOnce = true
                    error("lost verdict")
                }
                ImportCandidateDecisionResult.Accepted(
                    receipt = ImportReceipt(identity.requestId, null, null, snapshot.candidateId, null, null),
                    returnedIds = emptyList(),
                )
            }
            val decisions =
                mapOf(
                    row1.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId),
                    row2.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId),
                )

            val paused =
                assertIs<DarkImportBatchResult.PausedAtUnknown>(
                    world.gateway.confirmBatch(
                        sessionInputRef = "sess",
                        formatId = "wechat-xlsx",
                        candidateIds = setOf(row1.candidateId, row2.candidateId),
                        decisions = decisions,
                    ),
                )
            assertEquals(1, paused.results.size)
            assertIs<com.unifiedledger.ui.ImportBatchItemOutcome.Unknown>(paused.results.single().outcome)
            assertEquals(row1.candidateId, paused.unknownItem.candidateId)
            assertEquals("req-1", paused.unknownItem.requestId.value)
            assertEquals(1, paused.remainingItems.size)
            assertEquals(row2.candidateId, paused.remainingItems.single().candidateId)
            assertEquals(
                "req-2",
                paused.remainingItems
                    .single()
                    .requestId.value,
            )

            val recheck =
                world.gateway.recheckUnknownBatchItem(
                    item = paused.unknownItem,
                    decisions = decisions,
                    confirmedAt = paused.confirmedAt,
                )
            val confirmed = assertIs<DarkImportUnknownCheckResult.Confirmed>(recheck)
            assertEquals("req-1", confirmed.receipt.requestId.value)
            assertEquals(2, world.confirmCommit.calls.size)
            assertEquals(
                "req-1",
                world.confirmCommit.calls[1]
                    .first.requestId.value,
            )
            assertEquals(
                row1.candidateId,
                world.confirmCommit.calls[1]
                    .second.candidateId,
            )

            val resumed =
                assertIs<DarkImportBatchResult.Completed>(
                    world.gateway.confirmBatch(
                        sessionInputRef = "sess",
                        formatId = "wechat-xlsx",
                        candidateIds = setOf(row2.candidateId),
                        decisions = decisions,
                        existingItems = paused.remainingItems,
                        confirmedAt = paused.confirmedAt,
                    ),
                )
            assertEquals(1, resumed.results.size)
            assertIs<com.unifiedledger.ui.ImportBatchItemOutcome.Confirmed>(resumed.results.single().outcome)
            assertTrue(resumed.remainingItems.isEmpty())
            assertEquals(3, world.confirmCommit.calls.size)
            assertEquals(
                "req-2",
                world.confirmCommit.calls[2]
                    .first.requestId.value,
            )
            assertNull(
                resumed.results
                    .single()
                    .item.route,
            )
        }

    @Test
    fun confirmBatchChunksDispatchReportsProgressAndKeepsFixedRequestIds() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val rows =
                (1..45).map { index ->
                    val suffix = index.toString().padStart(2, '0')
                    row(id = "cand-$suffix", counterparty = "示例商户$index", accountLinkKey = "wechat")
                }
            world.readPort.rows = rows
            val decisions =
                rows.associate {
                    it.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)
                }
            val progress = mutableListOf<Pair<Int, Int>>()

            val result =
                world.gateway.confirmBatch(
                    sessionInputRef = "sess",
                    formatId = "wechat-xlsx",
                    candidateIds = rows.map { it.candidateId }.toSet(),
                    decisions = decisions,
                    onProgress = { done, total -> progress += done to total },
                )

            val completed = assertIs<DarkImportBatchResult.Completed>(result)
            assertEquals(45, completed.results.count { it.outcome is com.unifiedledger.ui.ImportBatchItemOutcome.Confirmed })
            assertTrue(completed.remainingItems.isEmpty())
            assertEquals(listOf(20 to 45, 40 to 45, 45 to 45), progress)
            assertEquals(1, world.readPort.candidateIdQueryCount)
            assertEquals(45, world.confirmCommit.calls.size)
            val requestIds = world.confirmCommit.calls.map { it.first.requestId.value }
            assertEquals(45, requestIds.toSet().size)
            assertEquals(1, world.writeSuccessCount)
        }

    @Test
    fun confirmBatchPauseAtUnknownStopsLaterChunksAndResumesWithSameRequestIds() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val rows =
                (1..45).map { index ->
                    val suffix = index.toString().padStart(2, '0')
                    row(id = "cand-$suffix", counterparty = "示例商户$index", accountLinkKey = "wechat")
                }
            world.readPort.rows = rows
            val decisions =
                rows.associate {
                    it.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)
                }
            var failingCandidate: ImportCandidateId? = ImportCandidateId("cand-25")
            world.confirmCommit.behavior = { identity, snapshot ->
                if (snapshot.candidateId == failingCandidate) error("lost verdict")
                ImportCandidateDecisionResult.Accepted(
                    receipt = ImportReceipt(identity.requestId, null, null, snapshot.candidateId, null, null),
                    returnedIds = emptyList(),
                )
            }
            val progress = mutableListOf<Pair<Int, Int>>()

            val paused =
                assertIs<DarkImportBatchResult.PausedAtUnknown>(
                    world.gateway.confirmBatch(
                        sessionInputRef = "sess",
                        formatId = "wechat-xlsx",
                        candidateIds = rows.map { it.candidateId }.toSet(),
                        decisions = decisions,
                        onProgress = { done, total -> progress += done to total },
                    ),
                )

            assertEquals(listOf(20 to 45, 25 to 45), progress)
            assertEquals(25, paused.results.size)
            assertEquals(ImportCandidateId("cand-25"), paused.unknownItem.candidateId)
            assertEquals("req-25", paused.unknownItem.requestId.value)
            assertEquals(20, paused.remainingItems.size)
            assertEquals(ImportCandidateId("cand-26"), paused.remainingItems.first().candidateId)
            assertEquals(
                "req-26",
                paused.remainingItems
                    .first()
                    .requestId.value,
            )
            assertEquals(ImportCandidateId("cand-45"), paused.remainingItems.last().candidateId)
            assertEquals(
                "req-45",
                paused.remainingItems
                    .last()
                    .requestId.value,
            )
            assertEquals(25, world.confirmCommit.calls.size)
            assertEquals(1, world.writeSuccessCount)

            failingCandidate = null
            world.readPort.candidateIdQueryCount = 0
            val resumedProgress = mutableListOf<Pair<Int, Int>>()
            val resumed =
                assertIs<DarkImportBatchResult.Completed>(
                    world.gateway.confirmBatch(
                        sessionInputRef = "sess",
                        formatId = "wechat-xlsx",
                        candidateIds = paused.remainingItems.map { it.candidateId }.toSet(),
                        decisions = decisions,
                        existingItems = paused.remainingItems,
                        confirmedAt = paused.confirmedAt,
                        onProgress = { done, total -> resumedProgress += done to total },
                    ),
                )

            assertEquals(1, world.readPort.candidateIdQueryCount)
            assertEquals(listOf(20 to 20), resumedProgress)
            assertEquals(20, resumed.results.count { it.outcome is com.unifiedledger.ui.ImportBatchItemOutcome.Confirmed })
            assertTrue(resumed.remainingItems.isEmpty())
            assertEquals(45, world.confirmCommit.calls.size)
            val resumedRequestIds =
                world.confirmCommit.calls
                    .drop(25)
                    .map { it.first.requestId.value }
            assertEquals((26..45).map { "req-$it" }, resumedRequestIds)
            assertEquals(2, world.writeSuccessCount)
        }

    @Test
    fun confirmBatchSubsequentChunkFailurePreservesConfirmedOutcomesRemainingItemsAndRefreshesBalance() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val rows =
                (1..25).map { index ->
                    val suffix = index.toString().padStart(2, '0')
                    row(id = "cand-$suffix", counterparty = "示例商户$index", accountLinkKey = "wechat")
                }
            world.readPort.rows = rows
            val decisions =
                rows.associate {
                    it.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)
                }

            val triggerQuiesce = CompletableDeferred<Unit>()
            val quiesceJob =
                launch(Dispatchers.Default) {
                    triggerQuiesce.await()
                    world.owner.quiesce()
                }
            val result =
                world.gateway.confirmBatch(
                    sessionInputRef = "sess",
                    formatId = "wechat-xlsx",
                    candidateIds = rows.map { it.candidateId }.toSet(),
                    decisions = decisions,
                    onProgress = { done, _ ->
                        if (done == 20) {
                            triggerQuiesce.complete(Unit)
                            runBlocking { quiesceJob.join() }
                        }
                    },
                )

            val partial = assertIs<DarkImportBatchResult.PartialFailure>(result)
            assertEquals(1, world.writeSuccessCount)
            assertEquals(20, partial.results.size)
            assertTrue(partial.results.all { it.outcome is com.unifiedledger.ui.ImportBatchItemOutcome.Confirmed })
            assertEquals(5, partial.remainingItems.size)
            assertEquals(
                (21..25).map { ImportCandidateId("cand-$it") },
                partial.remainingItems.map { it.candidateId },
            )
            assertTrue(partial.message.contains("已入账 20 笔"))
            assertTrue(partial.message.contains("剩余 5 笔待处理"))
        }

    @Test
    fun confirmBatchSubsequentChunkFailureWithAllSkippedFirstChunkReportsZeroConfirmed() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val rows =
                (1..25).map { index ->
                    val suffix = index.toString().padStart(2, '0')
                    row(
                        id = "cand-$suffix",
                        counterparty = "示例商户$index",
                        accountLinkKey = "wechat",
                        duplicateStatus =
                            if (index <= 20) {
                                com.unifiedledger.application.ImportDuplicateStatus.CONFIRMED_DUPLICATE
                            } else {
                                null
                            },
                    )
                }
            world.readPort.rows = rows
            val decisions =
                rows.associate {
                    it.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)
                }

            val triggerQuiesce = CompletableDeferred<Unit>()
            val quiesceJob =
                launch(Dispatchers.Default) {
                    triggerQuiesce.await()
                    world.owner.quiesce()
                }
            val result =
                world.gateway.confirmBatch(
                    sessionInputRef = "sess",
                    formatId = "wechat-xlsx",
                    candidateIds = rows.map { it.candidateId }.toSet(),
                    decisions = decisions,
                    onProgress = { done, _ ->
                        if (done == 20) {
                            triggerQuiesce.complete(Unit)
                            runBlocking { quiesceJob.join() }
                        }
                    },
                )

            val partial = assertIs<DarkImportBatchResult.PartialFailure>(result)
            assertEquals(0, world.confirmCommit.calls.size)
            assertEquals(0, world.writeSuccessCount)
            assertEquals(20, partial.results.size)
            assertTrue(partial.results.all { it.outcome is com.unifiedledger.ui.ImportBatchItemOutcome.Skipped })
            assertEquals(5, partial.remainingItems.size)
            assertTrue(partial.message.contains("已入账 0 笔"))
            assertTrue(partial.message.contains("跳过 20 笔"))
            assertTrue(partial.message.contains("剩余 5 笔待处理"))
            assertFalse(partial.message.contains("已完成部分已入账"))
        }
}
