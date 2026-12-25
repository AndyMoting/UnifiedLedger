package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateDecisionResult
import com.unifiedledger.application.ImportFallbackCategories
import com.unifiedledger.application.ImportReceipt
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteProjection
import com.unifiedledger.ui.shell.DARK_IMPORT_NOT_READY_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_ROUTE_HASH_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_ROUTE_MISMATCH_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_ROUTE_ROW_MISSING_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE
import com.unifiedledger.ui.shell.DarkImportBatchResult
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkImportConfirmResult
import com.unifiedledger.ui.shell.DarkImportUnknownCheckResult
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DarkImportRouteRecoveryTest : DarkImportTestSupport() {
    @Test
    fun confirmCandidateRoutePreAppendUnknownReturnsUnknownCommitWithRequestIdentity() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out")
            world.readPort.rows = listOf(transferRow)
            world.routeCommit.behavior = { error("route commit outcome unknown") }

            val result =
                world.gateway.confirmCandidate(
                    candidateId = transferRow.candidateId,
                    decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId),
                )

            val unknown = assertIs<DarkImportConfirmResult.UnknownCommit>(result)
            assertEquals(transferRow.candidateId, unknown.savedRequest.candidateId)
            assertEquals("req-1", unknown.savedRequest.identity.requestId.value)
            assertEquals("route-1", unknown.routeRequestId?.value)
            assertTrue(unknown.routePreAppendUnknown)
            assertTrue(unknown.message.isNotBlank())
            assertTrue(world.confirmCommit.calls.isEmpty())
        }

    @Test
    fun routePreAppendUnknownRecheckKeepsRequestIdentityAndNeverExecutesConfirm() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out")
            world.readPort.rows = listOf(transferRow)
            world.routeCommit.behavior = { error("route commit outcome unknown") }
            val decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)

            val unknown =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.confirmCandidate(candidateId = transferRow.candidateId, decision = decision),
                )
            assertEquals("req-1", unknown.savedRequest.identity.requestId.value)
            assertEquals("route-1", unknown.routeRequestId?.value)
            assertTrue(unknown.routePreAppendUnknown)

            val rechecked =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.recheckUnknownCandidate(
                        candidateId = transferRow.candidateId,
                        decision = decision,
                        existingRequest = unknown.savedRequest,
                        routeRequestId = unknown.routeRequestId,
                        routePreAppendUnknown = true,
                    ),
                )
            assertTrue(world.confirmCommit.calls.isEmpty())
            assertEquals(unknown.savedRequest, rechecked.savedRequest)
            assertEquals("req-1", rechecked.savedRequest.identity.requestId.value)
            assertEquals("route-1", rechecked.routeRequestId?.value)
            assertTrue(rechecked.routePreAppendUnknown)

            // Even the legacy replay entry must not send the stale request to formal confirm.
            val legacyRecheck =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.confirmCandidate(
                        candidateId = transferRow.candidateId,
                        decision = decision,
                        existingRequest = unknown.savedRequest,
                    ),
                )
            assertTrue(world.confirmCommit.calls.isEmpty())
            assertEquals(unknown.savedRequest, legacyRecheck.savedRequest)
            assertEquals("route-1", legacyRecheck.routeRequestId?.value)
            assertTrue(legacyRecheck.routePreAppendUnknown)
        }

    @Test
    fun routePreAppendCancellationPropagatesAndDoesNotBecomeUnknownCommit() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out")
            world.readPort.rows = listOf(transferRow)
            world.routeCommit.behavior = { throw CancellationException("route pre-append cancelled") }

            assertFailsWith<CancellationException> {
                world.gateway.confirmCandidate(
                    candidateId = transferRow.candidateId,
                    decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId),
                )
            }
            assertEquals(1, world.routeCommit.requests.size)
            assertTrue(world.confirmCommit.calls.isEmpty())
        }

    @Test
    fun chunkUseCaseFactoryCancellationPropagatesOutOfConfirmBatch() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val rows = listOf(row(id = "cand-01", counterparty = "示例商户", accountLinkKey = "wechat"))
            world.readPort.rows = rows
            world.confirmUseCasesProvider = { throw CancellationException("use cases cancelled") }

            assertFailsWith<CancellationException> {
                world.gateway.confirmBatch(
                    sessionInputRef = "sess",
                    formatId = "wechat-xlsx",
                    candidateIds = rows.map { it.candidateId }.toSet(),
                    decisions =
                        rows.associate {
                            it.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)
                        },
                )
            }
            assertTrue(world.confirmCommit.calls.isEmpty())
        }

    @Test
    fun confirmExecutionCancellationPropagatesInsteadOfBecomingUnknownCommit() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val ordinaryRow = row(id = "cand-01", counterparty = "示例商户", accountLinkKey = "wechat")
            world.readPort.rows = listOf(ordinaryRow)
            world.confirmCommit.behavior = { _, _ -> throw CancellationException("confirm cancelled") }

            assertFailsWith<CancellationException> {
                world.gateway.confirmCandidate(
                    candidateId = ordinaryRow.candidateId,
                    decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId),
                )
            }
            assertEquals(1, world.confirmCommit.calls.size)
        }

    @Test
    fun routeRecheckOverwrittenByOtherRouteStaysUnknownAndNeverConfirms() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out")
            world.readPort.rows = listOf(transferRow)
            world.routeCommit.behavior = { error("route commit outcome unknown") }
            val decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)

            val unknown =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.confirmCandidate(transferRow.candidateId, decision),
                )
            world.readPort.rows =
                listOf(
                    transferRow.copy(
                        route =
                            ImportRouteProjection(
                                sequence = 2,
                                kind = ImportRouteKind.ORDINARY_INCOME,
                                categoryId = salaryLeafId.value,
                                fundingAccountId = bankId.value,
                                fromAccountId = null,
                                toAccountId = null,
                                reviewFlags = null,
                            ),
                    ),
                )

            val rechecked =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.recheckUnknownCandidate(
                        candidateId = transferRow.candidateId,
                        decision = decision,
                        existingRequest = unknown.savedRequest,
                        routeRequestId = unknown.routeRequestId,
                        routePreAppendUnknown = true,
                    ),
                )
            assertTrue(world.confirmCommit.calls.isEmpty())
            assertTrue(rechecked.routePreAppendUnknown)
            assertEquals(DARK_IMPORT_ROUTE_MISMATCH_MESSAGE, rechecked.message)
            assertEquals(unknown.routeRequestId, rechecked.routeRequestId)
            assertEquals(unknown.savedRequest, rechecked.savedRequest)
        }

    @Test
    fun routeRecheckChangedContentHashStaysUnknownAndNeverConfirms() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out")
            world.readPort.rows = listOf(transferRow)
            world.routeCommit.behavior = { error("route commit outcome unknown") }
            val decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)

            val unknown =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.confirmCandidate(transferRow.candidateId, decision),
                )
            world.readPort.rows =
                listOf(
                    transferRow.copy(
                        contentHash = "sha256:changed-content",
                        route = matchedTransferRouteProjection(foodLeafId, cashId),
                    ),
                )

            val rechecked =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.recheckUnknownCandidate(
                        candidateId = transferRow.candidateId,
                        decision = decision,
                        existingRequest = unknown.savedRequest,
                        routeRequestId = unknown.routeRequestId,
                        routePreAppendUnknown = true,
                    ),
                )
            assertTrue(world.confirmCommit.calls.isEmpty())
            assertTrue(rechecked.routePreAppendUnknown)
            assertEquals(DARK_IMPORT_ROUTE_HASH_CHANGED_MESSAGE, rechecked.message)
            assertEquals(unknown.routeRequestId, rechecked.routeRequestId)
            assertEquals(unknown.savedRequest, rechecked.savedRequest)
            assertEquals("sha256:cand-transfer", rechecked.savedRequest.expectedContentHash)
        }

    @Test
    fun routeRecheckMatchingFieldsWithoutRequestIdProofFailsClosedAndKeepsAuthorization() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out")
            world.readPort.rows = listOf(transferRow)
            world.routeCommit.behavior = { error("route commit outcome unknown") }
            val decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)

            val unknown =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.confirmCandidate(transferRow.candidateId, decision),
                )
            world.readPort.rows = listOf(transferRow.copy(route = matchedTransferRouteProjection(foodLeafId, cashId)))

            val rechecked =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.recheckUnknownCandidate(
                        candidateId = transferRow.candidateId,
                        decision = decision,
                        existingRequest = unknown.savedRequest,
                        routeRequestId = unknown.routeRequestId,
                        routePreAppendUnknown = true,
                    ),
                )
            assertTrue(world.confirmCommit.calls.isEmpty())
            assertTrue(rechecked.routePreAppendUnknown)
            assertEquals(DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE, rechecked.message)
            assertEquals(unknown.routeRequestId, rechecked.routeRequestId)
            assertEquals(unknown.savedRequest, rechecked.savedRequest)
            assertEquals("sha256:cand-transfer", rechecked.savedRequest.expectedContentHash)
            assertEquals(unknown.savedRequest.explicitConfirmedAt, rechecked.savedRequest.explicitConfirmedAt)
        }

    @Test
    fun cacheLostLegacyConfirmReplayWithMissingOrMatchingRowFailsClosed() =
        runBlocking {
            val source = newWorld()
            seedCatalogSnapshot(source)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out")
            source.readPort.rows = listOf(transferRow)
            source.routeCommit.behavior = { error("route commit outcome unknown") }
            val decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)
            val unknown =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    source.gateway.confirmCandidate(transferRow.candidateId, decision),
                )

            // Cache lost and the candidate row vanished: old confirmCandidate must not confirm.
            val missingWorld = newWorld()
            seedCatalogSnapshot(missingWorld)
            missingWorld.readPort.rows = emptyList()
            val missing =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    missingWorld.gateway.confirmCandidate(
                        candidateId = transferRow.candidateId,
                        decision = decision,
                        existingRequest = unknown.savedRequest,
                    ),
                )
            assertTrue(missingWorld.confirmCommit.calls.isEmpty())
            assertTrue(missing.routePreAppendUnknown)
            assertEquals(unknown.savedRequest, missing.savedRequest)
            assertEquals(DARK_IMPORT_ROUTE_ROW_MISSING_MESSAGE, missing.message)

            // Cache lost but matching route/hash still cannot prove the route request id: fail closed.
            val matchingWorld = newWorld()
            seedCatalogSnapshot(matchingWorld)
            matchingWorld.readPort.rows = listOf(transferRow.copy(route = matchedTransferRouteProjection(foodLeafId, cashId)))
            val matching =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    matchingWorld.gateway.confirmCandidate(
                        candidateId = transferRow.candidateId,
                        decision = decision,
                        existingRequest = unknown.savedRequest,
                    ),
                )
            assertTrue(matchingWorld.confirmCommit.calls.isEmpty())
            assertTrue(matching.routePreAppendUnknown)
            assertEquals(unknown.savedRequest, matching.savedRequest)
            assertEquals(DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE, matching.message)
        }

    @Test
    fun cacheLostOldConfirmReplayCannotSkipRouteCheckViaRowPreAppendHeuristic() =
        runBlocking {
            val source = newWorld()
            seedCatalogSnapshot(source)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out")
            source.readPort.rows = listOf(transferRow)
            source.routeCommit.behavior = { error("route commit outcome unknown") }
            val decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)
            val unknown =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    source.gateway.confirmCandidate(transferRow.candidateId, decision),
                )

            // The current row no longer needs route pre-append, and its hash still matches the
            // saved request; the old heuristic would have skipped the route gate and confirmed.
            val nonPreAppendRow =
                row(
                    id = "cand-transfer",
                    candidateKind = "ordinary_flow",
                    direction = "out",
                    statusToken = "settled",
                    fundingRuleId = null,
                    accountLinkKey = "wechat",
                )
            assertFalse(importBatchNeedsRoutePreAppend(nonPreAppendRow))
            val cacheLostWorld = newWorld()
            seedCatalogSnapshot(cacheLostWorld)
            cacheLostWorld.readPort.rows = listOf(nonPreAppendRow)

            val rechecked =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    cacheLostWorld.gateway.confirmCandidate(
                        candidateId = transferRow.candidateId,
                        decision = decision,
                        existingRequest = unknown.savedRequest,
                    ),
                )
            assertTrue(cacheLostWorld.confirmCommit.calls.isEmpty())
            assertTrue(cacheLostWorld.routeCommit.requests.isEmpty())
            assertTrue(rechecked.routePreAppendUnknown)
            assertEquals(unknown.savedRequest, rechecked.savedRequest)
            assertEquals(DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE, rechecked.message)
        }

    @Test
    fun formalConfirmUnknownReplayWithStageProofRemainsAllowed() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val ordinaryRow = row(id = "cand-01", counterparty = "示例商户", accountLinkKey = "wechat")
            world.readPort.rows = listOf(ordinaryRow)
            var calls = 0
            world.confirmCommit.behavior = { identity, snapshot ->
                calls += 1
                if (calls == 1) error("formal commit outcome unknown")
                ImportCandidateDecisionResult.Accepted(
                    receipt = ImportReceipt(identity.requestId, null, null, snapshot.candidateId, null, null),
                    returnedIds = emptyList(),
                )
            }
            val decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)

            val unknown =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.confirmCandidate(ordinaryRow.candidateId, decision),
                )
            assertEquals(1, world.confirmCommit.calls.size)

            val accepted =
                assertIs<DarkImportConfirmResult.Accepted>(
                    world.gateway.confirmCandidate(
                        candidateId = ordinaryRow.candidateId,
                        decision = decision,
                        existingRequest = unknown.savedRequest,
                    ),
                )
            assertEquals(2, world.confirmCommit.calls.size)
            assertEquals(unknown.savedRequest.identity.requestId, accepted.receipt.requestId)
            assertEquals(world.confirmCommit.calls[0].first, world.confirmCommit.calls[1].first)
        }

    @Test
    fun refundDetailQueryCancellationPropagatesOutOfRoutePreAppend() =
        runBlocking {
            val world =
                newWorld(
                    candidateDetailBoundary = { _, _ ->
                        throw CancellationException("refund detail query cancelled")
                    },
                )
            seedCatalogSnapshot(world)
            val refundRow =
                row(
                    id = "cand-refund",
                    candidateKind = "ordinary_flow",
                    direction = "in",
                    statusToken = "refund_settled",
                    fundingRuleId = "wechat-refund-income-v1",
                    counterparty = "退款",
                    accountLinkKey = "wechat",
                )
            world.readPort.rows = listOf(refundRow)

            assertFailsWith<CancellationException> {
                world.gateway.confirmCandidate(
                    candidateId = refundRow.candidateId,
                    decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId),
                )
            }
            assertTrue(world.confirmCommit.calls.isEmpty())
            assertTrue(world.routeCommit.requests.isEmpty())
        }

    @Test
    fun batchRoutePreAppendUnknownPersistsPhaseAndRecheckStaysStillUnknown(): Unit =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val transferRow = row("cand-route-unknown", candidateKind = "transfer_flow_missing_leg", direction = "out", counterparty = "转账")
            world.readPort.rows = listOf(transferRow)
            world.routeCommit.behavior = { throw IllegalStateException("lost route verdict") }
            val decisions = mapOf(transferRow.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId))
            val paused =
                assertIs<DarkImportBatchResult.PausedAtUnknown>(
                    world.gateway.confirmBatch(
                        sessionInputRef = "sess",
                        formatId = "wechat-xlsx",
                        candidateIds = setOf(transferRow.candidateId),
                        decisions = decisions,
                    ),
                )
            assertEquals(ImportBatchUnknownPhase.ROUTE_PRE_APPEND, paused.unknownItem.unknownPhase)
            assertTrue(world.confirmCommit.calls.isEmpty())
            assertTrue(world.routeCommit.requests.isNotEmpty())

            val recheck =
                world.gateway.recheckUnknownBatchItem(
                    item = paused.unknownItem,
                    decisions = decisions,
                    confirmedAt = paused.confirmedAt,
                )
            assertIs<DarkImportUnknownCheckResult.StillUnknown>(recheck)
            assertTrue(world.confirmCommit.calls.isEmpty())

            // Missing phase proof also fails closed instead of replaying a formal confirm.
            val missingPhase = paused.unknownItem.copy(unknownPhase = null)
            assertIs<DarkImportUnknownCheckResult.StillUnknown>(
                world.gateway.recheckUnknownBatchItem(
                    item = missingPhase,
                    decisions = decisions,
                    confirmedAt = paused.confirmedAt,
                ),
            )
            assertTrue(world.confirmCommit.calls.isEmpty())
        }

    @Test
    fun formalUnknownRecheckOnUnavailableLeaseKeepsOriginalRequestAndBlocksFreshDispatch() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val ordinaryRow = row(id = "cand-a02-formal", counterparty = "示例商户", accountLinkKey = "wechat")
            world.readPort.rows = listOf(ordinaryRow)
            world.accountLinkRead.mappings = mapOf("wechat" to bankId)
            world.fallbackPort.result =
                ImportFallbackCategories(
                    otherExpenseCategoryId = otherLeafId,
                    otherIncomeCategoryId = salaryLeafId,
                )
            var commitAttempts = 0
            world.confirmCommit.behavior = { identity, snapshot ->
                commitAttempts += 1
                if (commitAttempts == 1) error("formal commit outcome unknown")
                ImportCandidateDecisionResult.Accepted(
                    receipt = ImportReceipt(identity.requestId, null, null, snapshot.candidateId, null, null),
                    returnedIds = emptyList(),
                )
            }
            val controller = DarkMineController(world.gateway)
            controller.beginImportSession("sess", "wechat-xlsx")
            assertEquals(DarkMineStep.PREVIEW, controller.step)
            val item = controller.pendingItems.single()
            assertEquals(ordinaryRow.candidateId, item.candidateId)

            controller.confirmCandidate(item)

            val savedRequest = assertNotNull(controller.unknownRequests[ordinaryRow.candidateId])
            assertTrue(controller.hasUnknownFor(ordinaryRow.candidateId))
            assertEquals("req-1", savedRequest.identity.requestId.value)
            assertEquals(1, world.confirmCommit.calls.size)
            assertTrue(controller.pendingItems.any { it.candidateId == ordinaryRow.candidateId })

            // Actual production lease-unavailable outcome: every acquisition is refused with
            // LeaseOutcome.NotReady (the real LedgerLeaseDarkImportGateway, not a stub result).
            assertEquals(QuiesceResult.Quiesced, world.owner.quiesce())

            controller.recheckUnknown(item)

            // Before the fix the formal branch called confirmCandidate(existingRequest = existing),
            // which maps NotReady to Rejected; the controller then cleared/tombstoned the Unknown.
            // recheckUnknownCandidate maps NotReady to UnknownCommit and keeps the frozen request.
            assertSame(savedRequest, controller.unknownRequests[ordinaryRow.candidateId])
            assertTrue(controller.hasUnknownFor(ordinaryRow.candidateId))
            assertEquals(DARK_IMPORT_NOT_READY_MESSAGE, controller.itemMessages[ordinaryRow.candidateId])
            assertEquals(1, world.confirmCommit.calls.size)
            assertTrue(ordinaryRow.candidateId in controller.pendingItems.map { it.candidateId })

            // The surviving Unknown still blocks a fresh confirmation: the tap only re-enters the
            // recheck path, which keeps returning Unknown while the lease is unavailable.
            controller.confirmCandidate(item)
            assertEquals(1, world.confirmCommit.calls.size)
            assertSame(savedRequest, controller.unknownRequests[ordinaryRow.candidateId])
            assertTrue(controller.hasUnknownFor(ordinaryRow.candidateId))
            assertTrue(ordinaryRow.candidateId in controller.pendingItems.map { it.candidateId })

            // Re-applying hoisted Unknown state neither erases nor resurrects a tombstoned request.
            controller.applyHoistedUnknownState(controller.currentUnknownState())
            assertSame(savedRequest, controller.unknownRequests[ordinaryRow.candidateId])

            // Once the runtime recovers, the candidate is still eligible for recheck and the replay
            // re-executes the ORIGINAL frozen request identity; no fresh request id is minted.
            assertEquals(ReopenResult.Reopened(2), world.owner.reopen())
            controller.recheckUnknown(item)
            assertEquals(2, world.confirmCommit.calls.size)
            assertEquals(world.confirmCommit.calls[0].first, world.confirmCommit.calls[1].first)
            assertEquals(
                "req-1",
                world.confirmCommit.calls
                    .last()
                    .first.requestId.value,
            )
            assertFalse(controller.hasUnknownFor(ordinaryRow.candidateId))
            assertTrue(controller.pendingItems.isEmpty())
        }
}
