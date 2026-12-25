package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportBatchItemOutcome
import com.unifiedledger.ui.ImportBatchRouteSnapshot
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.shell.DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE
import com.unifiedledger.ui.shell.DarkImportAccountLinksResult
import com.unifiedledger.ui.shell.DarkImportAccountOption
import com.unifiedledger.ui.shell.DarkImportBatchOutcome
import com.unifiedledger.ui.shell.DarkImportBatchResult
import com.unifiedledger.ui.shell.DarkImportConfirmResult
import com.unifiedledger.ui.shell.DarkImportIntakeResult
import com.unifiedledger.ui.shell.DarkImportUnknownCheckResult
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineSavedState
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.DarkMineUnknownState
import com.unifiedledger.ui.shell.DarkReadableExportController
import com.unifiedledger.ui.shell.darkMineSavedStateFromSaveable
import com.unifiedledger.ui.shell.darkMineSavedStateToSaveable
import com.unifiedledger.ui.shell.darkMineUnknownStateFromSaveable
import com.unifiedledger.ui.shell.darkMineUnknownStateToSaveable
import com.unifiedledger.ui.shell.dispatchDarkMineSystemBack
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DarkMineUnknownRecoveryTest : DarkMineTestFixtures() {
    @Test
    fun unknownCommitKeepsTheOriginalRequestAndRecheckReplaysItVerbatim() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val pendingItem = item()
            gateway.pendingResult = pendingPage(pendingItem)
            val savedRequest =
                ImportCandidateConfirmRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-saved")),
                    candidateId = candidateId,
                    expectedContentHash = "sha256:candidate-1",
                    explicitConfirmedAt = "2026-12-17T08:00:00Z",
                    decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(categoryId, accountId),
                    routeSequence = null,
                    displayNote = "楼下便利店 · 矿泉水",
                )
            gateway.confirmResults += DarkImportConfirmResult.UnknownCommit(savedRequest, "提交结果未确认，请点「核对状态」确认，不要重复提交")
            var confirmSuccessCount = 0
            val controller = DarkMineController(gateway) { confirmSuccessCount += 1 }
            controller.load()

            controller.confirmCandidate(pendingItem)
            assertEquals(1, gateway.confirmCalls.size)
            assertNull(gateway.confirmCalls[0].existingRequest)
            assertEquals(0, confirmSuccessCount)
            assertSame(savedRequest, controller.unknownRequests[candidateId])
            assertTrue(controller.pendingItems.contains(pendingItem))
            assertEquals(1, gateway.confirmCalls.size)

            // A repeated confirm while the outcome is unknown must replay the SAME request, never mint a new one.
            gateway.confirmResults +=
                DarkImportConfirmResult.UnknownCommit(savedRequest, "提交结果仍未确认，请稍后再核对")
            controller.confirmCandidate(pendingItem)
            assertEquals(2, gateway.confirmCalls.size)
            assertSame(savedRequest, gateway.confirmCalls[1].existingRequest)
            assertSame(savedRequest, controller.unknownRequests[candidateId])
            assertEquals(0, confirmSuccessCount)

            // The inline 「核对状态」 action replays the retained request and resolves the success path.
            gateway.confirmResults += acceptedResult("receipt-recheck")
            controller.recheckUnknown(pendingItem)
            assertEquals(3, gateway.confirmCalls.size)
            assertSame(savedRequest, gateway.confirmCalls[2].existingRequest)
            assertEquals(1, confirmSuccessCount)
            assertTrue(controller.pendingItems.isEmpty())
            assertFalse(controller.unknownRequests.containsKey(candidateId))
        }

    @Test
    fun recheckUnknownBatchItemConfirmedRemovesItemFromPendingAndSelection() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val previewItem = item()
            val batchItem = ImportBatchItem(candidateId = previewItem.candidateId, requestId = ImportRequestId("req-batch-unknown"))
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(
                    links = emptyList(),
                    accounts = listOf(DarkImportAccountOption(accountId, "现金", AccountKind.ASSET)),
                    unlinkedRowCount = 0,
                )
            gateway.pendingResult = pendingPage(previewItem)
            gateway.batchResult =
                DarkImportBatchResult.PausedAtUnknown(
                    results =
                        listOf(
                            DarkImportBatchOutcome(
                                item = batchItem,
                                outcome = ImportBatchItemOutcome.Unknown,
                            ),
                        ),
                    unknownItem = batchItem,
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-18T05:00:00Z",
                    message = "请核对状态",
                )
            gateway.recheckResult = DarkImportUnknownCheckResult.Confirmed(receipt("receipt-batch-confirmed"))
            var confirmSuccessCount = 0
            val controller = DarkMineController(gateway) { confirmSuccessCount += 1 }
            controller.beginImportSession(sessionInputRef, format.value)

            controller.confirmBatch()
            assertEquals(batchItem, controller.batchUnknownItem)
            assertTrue(previewItem.candidateId in controller.selectedCandidateIds)
            assertEquals(listOf(previewItem), controller.pendingItems)

            controller.recheckUnknownBatchItem()
            assertNull(controller.batchUnknownItem)
            assertFalse(previewItem.candidateId in controller.selectedCandidateIds)
            assertTrue(controller.pendingItems.isEmpty())
            assertEquals(1, confirmSuccessCount)
        }

    @Test
    fun routePreAppendUnknownRecheckKeepsRequestAndNeverReplaysFormalConfirm() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val pendingItem = item()
            gateway.pendingResult = pendingPage(pendingItem)
            val savedRequest =
                ImportCandidateConfirmRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-route-saved")),
                    candidateId = candidateId,
                    expectedContentHash = "sha256:candidate-1",
                    explicitConfirmedAt = "2026-12-17T08:00:00Z",
                    decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(categoryId, accountId),
                    routeSequence = null,
                    displayNote = "楼下便利店 · 矿泉水",
                )
            val routeRequestId = ImportRequestId("route-saved")
            gateway.confirmResults +=
                DarkImportConfirmResult.UnknownCommit(
                    savedRequest = savedRequest,
                    message = DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE,
                    routeRequestId = routeRequestId,
                    routePreAppendUnknown = true,
                )
            val controller = DarkMineController(gateway)
            controller.load()

            controller.confirmCandidate(pendingItem)
            assertEquals(1, gateway.confirmCalls.size)
            assertSame(savedRequest, controller.unknownRequests[candidateId])
            assertEquals(routeRequestId, controller.unknownRouteRequests[candidateId])

            controller.recheckUnknown(pendingItem)
            // The stale pre-append request must not be sent to the formal confirm entry.
            assertEquals(1, gateway.confirmCalls.size)
            assertSame(savedRequest, controller.unknownRequests[candidateId])
            assertEquals(routeRequestId, controller.unknownRouteRequests[candidateId])
            assertEquals(DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE, controller.itemMessages[candidateId])
        }

    @Test
    fun unknownRequestsAndBatchUnknownItemSurviveSaveableRoundTripAndBlockRedispatch() =
        runBlocking {
            val savedRequest =
                ImportCandidateConfirmRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-unknown-restore")),
                    candidateId = candidateId,
                    expectedContentHash = "sha256:candidate-1",
                    explicitConfirmedAt = "2026-12-17T08:00:00Z",
                    decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(categoryId, accountId),
                    routeSequence = null,
                    displayNote = "楼下便利店 | 矿泉水",
                )
            val routeRequestId = ImportRequestId("route-restore")
            val pendingItem = item()
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(pendingItem)
            gateway.confirmResults +=
                DarkImportConfirmResult.UnknownCommit(
                    savedRequest = savedRequest,
                    message = DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE,
                    routeRequestId = routeRequestId,
                    routePreAppendUnknown = true,
                )
            val controller = DarkMineController(gateway)
            controller.load()
            controller.confirmCandidate(pendingItem)
            assertEquals(1, gateway.confirmCalls.size)

            val snapshot = controller.snapshotForSave()
            val decoded = darkMineSavedStateFromSaveable(darkMineSavedStateToSaveable(snapshot))
            assertEquals(savedRequest, decoded.unknownRequests[candidateId])
            assertEquals(routeRequestId, decoded.unknownRouteRequests[candidateId])

            val restoredController =
                DarkMineController(gateway).apply {
                    applySavedState(decoded)
                }
            restoredController.startOrRestore()
            assertEquals(savedRequest, restoredController.unknownRequests[candidateId])
            restoredController.confirmCandidate(pendingItem)
            // Protection preserved: the replay still uses the original request id, no fresh call.
            assertEquals(1, gateway.confirmCalls.size)
            assertEquals(savedRequest, restoredController.unknownRequests[candidateId])
            assertEquals(routeRequestId, restoredController.unknownRouteRequests[candidateId])

            val batchItem =
                ImportBatchItem(
                    candidateId = candidateId,
                    requestId = ImportRequestId("req-batch-restore"),
                    route =
                        ImportBatchRouteSnapshot(
                            sequence = 2,
                            kind = ImportRouteKind.ORDINARY_EXPENSE,
                            categoryId = categoryId,
                            fundingAccountId = accountId,
                            fromAccountId = null,
                            toAccountId = null,
                            reviewFlags = "flag",
                        ),
                    draft =
                        ImportDecisionDraft(
                            categoryId = categoryId,
                            fundingAccountId = accountId,
                            confirmedAtText = "2026-12-17T04:00:00Z",
                        ),
                    expectedContentHash = "sha256:candidate-1",
                    rowPresentAtAuthorization = true,
                    routeRequestId = ImportRequestId("route-batch"),
                    mixedTargetPrecision = 2,
                )
            val batchState =
                DarkMineSavedState(
                    step = DarkMineStep.ENTRY,
                    batchUnknownItem = batchItem,
                    batchConfirmedAt = "2026-12-17T04:00:00Z",
                )
            val decodedBatch = darkMineSavedStateFromSaveable(darkMineSavedStateToSaveable(batchState))
            assertEquals(batchItem, decodedBatch.batchUnknownItem)
            assertEquals("2026-12-17T04:00:00Z", decodedBatch.batchConfirmedAt)

            val batchGateway = DarkMineScriptedImportGateway()
            batchGateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            batchGateway.recheckBatchResult =
                DarkImportUnknownCheckResult.Confirmed(receipt("receipt-batch-restored"))
            val batchController =
                DarkMineController(batchGateway).apply {
                    applySavedState(
                        DarkMineSavedState(
                            step = DarkMineStep.ENTRY,
                            activeSessionInputRef = sessionInputRef,
                            activeSessionFormatId = format.value,
                            batchUnknownItem = batchItem,
                            batchConfirmedAt = "2026-12-17T04:00:00Z",
                        ),
                    )
                }
            assertFalse(batchController.batchRunning)
            assertEquals(batchItem, batchController.batchUnknownItem)
            batchController.confirmBatch()
            assertTrue(batchGateway.confirmBatchCalls.isEmpty())
            batchController.recheckUnknownBatchItem()
            assertEquals(batchItem, batchGateway.recheckBatchCalls.single().first)
            assertEquals("2026-12-17T04:00:00Z", batchGateway.recheckBatchCalls.single().second)
            assertNull(batchController.batchUnknownItem)
        }

    @Test
    fun batchUnknownItemBlocksSingleActionsAndSurvivesNewIntake(): Unit =
        runBlocking {
            val pendingItem = item()
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(pendingItem)
            gateway.intakeResult =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
                    sessionInputRef = "session-handle-2",
                )
            val batchUnknown =
                ImportBatchItem(
                    candidateId = candidateId,
                    requestId = ImportRequestId("req-batch-unknown-block"),
                    draft = ImportDecisionDraft(categoryId = categoryId, fundingAccountId = accountId),
                    expectedContentHash = pendingItem.row.contentHash,
                    rowPresentAtAuthorization = true,
                )
            val controller = DarkMineController(gateway)
            controller.applySavedState(
                DarkMineSavedState(
                    batchUnknownItem = batchUnknown,
                    batchConfirmedAt = "2026-12-17T04:00:00Z",
                ),
            )
            controller.load()
            assertTrue(controller.hasUnknownFor(candidateId))

            controller.confirmCandidate(pendingItem)
            assertTrue(gateway.confirmCalls.isEmpty())
            controller.ignoreCandidate(pendingItem)
            assertTrue(gateway.ignoreCalls.isEmpty())
            controller.confirmAllReadyPending()
            assertTrue(gateway.confirmCalls.isEmpty())

            controller.handlePickResult(ImportFilePickResult.Picked(pickedFile()))
            assertEquals(1, gateway.intakeCalls.size)
            assertEquals(batchUnknown, controller.batchUnknownItem)
            assertTrue(controller.hasUnknownFor(candidateId))
        }

    @Test
    fun unknownCommitIsHoistedOutOfMineAndStillBlocksFreshConfirmAfterReturning() =
        runBlocking {
            val pendingItem = item()
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(pendingItem)
            val savedRequest =
                ImportCandidateConfirmRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-unknown-entry")),
                    candidateId = candidateId,
                    expectedContentHash = pendingItem.row.contentHash,
                    explicitConfirmedAt = "2026-12-17T08:00:00Z",
                    decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(categoryId, accountId),
                )
            val routeRequestId = ImportRequestId("route-unknown-hoisted")
            gateway.confirmResults +=
                DarkImportConfirmResult.UnknownCommit(
                    savedRequest = savedRequest,
                    message = DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE,
                    routeRequestId = routeRequestId,
                    routePreAppendUnknown = true,
                )
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            controller.confirmCandidate(controller.pendingItems.single())
            assertTrue(controller.hasUnknownCommitState)

            assertTrue(controller.goBackStep())
            assertEquals(DarkMineStep.ENTRY, controller.step)
            // M-04: Unknown state is hoisted to the shell instead of trapping the user in Mine,
            // including ROUTE_PRE_APPEND which always stays StillUnknown.
            assertTrue(controller.canLeaveMine)
            assertNull(controller.leaveBlockMessage())
            val hoisted = darkMineUnknownStateFromSaveable(darkMineUnknownStateToSaveable(controller.currentUnknownState()))
            assertEquals(savedRequest, hoisted.unknownRequests[candidateId])
            assertEquals(routeRequestId, hoisted.unknownRouteRequests[candidateId])
            var backRequested = false
            dispatchDarkMineSystemBack(
                controller,
                DarkReadableExportController(null),
                onBack = { backRequested = true },
            )
            assertTrue(backRequested)

            // Returning to Mine with the hoisted Unknown state restores protection: the candidate
            // can never be freshly confirmed with a new requestId.
            val returnedGateway = DarkMineScriptedImportGateway()
            returnedGateway.pendingResult = pendingPage(pendingItem)
            val returnedController =
                DarkMineController(returnedGateway).apply {
                    applyHoistedUnknownState(hoisted)
                }
            returnedController.load()
            assertTrue(returnedController.hasUnknownFor(candidateId))
            returnedController.confirmCandidate(returnedController.pendingItems.single())
            assertEquals(0, returnedGateway.confirmCalls.size)
            assertEquals(savedRequest, returnedController.unknownRequests[candidateId])
            assertEquals(routeRequestId, returnedController.unknownRouteRequests[candidateId])
            assertTrue(returnedController.canLeaveMine)
            assertNull(returnedController.leaveBlockMessage())

            // ROUTE_PRE_APPEND remains StillUnknown on recheck but never traps the user.
            returnedController.recheckAllUnknown()
            assertTrue(returnedController.hasUnknownCommitState)
            assertTrue(returnedController.canLeaveMine)
        }

    @Test
    fun hoistedBatchUnknownSurvivesAndBlocksFreshDispatchOnReturn() =
        runBlocking {
            val batchItem =
                ImportBatchItem(
                    candidateId = candidateId,
                    requestId = ImportRequestId("req-batch-hoisted"),
                    draft = ImportDecisionDraft(categoryId = categoryId, fundingAccountId = accountId),
                    expectedContentHash = "sha256:candidate-1",
                    rowPresentAtAuthorization = true,
                )
            val encoded =
                darkMineUnknownStateToSaveable(
                    DarkMineUnknownState(
                        batchUnknownItem = batchItem,
                        batchConfirmedAt = "2026-12-17T04:00:00Z",
                    ),
                )
            val decoded = darkMineUnknownStateFromSaveable(encoded)
            assertEquals(batchItem, decoded.batchUnknownItem)
            assertEquals("2026-12-17T04:00:00Z", decoded.batchConfirmedAt)

            val pendingItem = item()
            val gateway = DarkMineScriptedImportGateway()
            gateway.pendingResult = pendingPage(pendingItem)
            val controller =
                DarkMineController(gateway).apply {
                    applyHoistedUnknownState(decoded)
                    applySavedState(
                        DarkMineSavedState(
                            activeSessionInputRef = sessionInputRef,
                            activeSessionFormatId = format.value,
                        ),
                    )
                }
            controller.load()
            assertTrue(controller.hasUnknownFor(candidateId))
            controller.confirmCandidate(controller.pendingItems.single())
            assertTrue(gateway.confirmCalls.isEmpty())
            controller.confirmBatch()
            assertTrue(gateway.confirmBatchCalls.isEmpty())
            assertTrue(controller.canLeaveMine)
            assertNull(controller.leaveBlockMessage())
        }

    @Test
    fun resolvedCandidateUnknownIsNotResurrectedByReappliedHoistedStateDuringPendingRestore() =
        runBlocking {
            val pendingItem = item()
            val unresolvedId = ImportCandidateId("candidate-unresolved")
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(pendingItem)
            val savedRequest =
                ImportCandidateConfirmRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-hoisted-resolved")),
                    candidateId = candidateId,
                    expectedContentHash = pendingItem.row.contentHash,
                    explicitConfirmedAt = "2026-12-17T08:00:00Z",
                    decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(categoryId, accountId),
                )
            val unresolvedRequest =
                ImportCandidateConfirmRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-hoisted-still-unknown")),
                    candidateId = unresolvedId,
                    expectedContentHash = "sha256:$unresolvedId",
                    explicitConfirmedAt = "2026-12-17T08:05:00Z",
                    decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(categoryId, accountId),
                )
            val hoisted =
                DarkMineUnknownState(
                    unknownRequests =
                        linkedMapOf(
                            candidateId to savedRequest,
                            unresolvedId to unresolvedRequest,
                        ),
                )
            gateway.confirmResults += acceptedResult("receipt-resolved-during-restore")
            gateway.confirmResults +=
                DarkImportConfirmResult.UnknownCommit(
                    savedRequest = unresolvedRequest,
                    message = "仍未确认入账状态",
                )
            gateway.accountLinksStarted = CompletableDeferred()
            gateway.accountLinksGate = CompletableDeferred()
            val controller =
                DarkMineController(gateway).apply {
                    applyHoistedUnknownState(hoisted)
                    applySavedState(
                        DarkMineSavedState(
                            activeSessionInputRef = sessionInputRef,
                            activeSessionFormatId = format.value,
                        ),
                    )
                }
            val restoreJob = launch { controller.startOrRestore() }
            gateway.accountLinksStarted!!.await()
            assertTrue(controller.isImportWorkBusy)

            // While the pending restore is suspended, recheck genuinely resolves candidateId and
            // leaves the other hoisted candidate genuinely Unknown.
            controller.recheckAllUnknown()
            assertFalse(controller.hasUnknownFor(candidateId))
            assertTrue(controller.hasUnknownFor(unresolvedId))
            assertEquals(2, gateway.confirmCalls.size)
            assertSame(savedRequest, gateway.confirmCalls.first().existingRequest)
            assertSame(unresolvedRequest, gateway.confirmCalls.last().existingRequest)

            gateway.accountLinksGate!!.complete(Unit)
            restoreJob.join()

            // The composable reapplies its captured initial hoisted state in the finally block;
            // the resolved candidate must stay gone while the genuinely unresolved one survives.
            controller.applyHoistedUnknownState(
                DarkMineUnknownState(
                    unknownRequests = hoisted.unknownRequests,
                    unknownRouteRequests = mapOf(candidateId to ImportRequestId("route-stale-resolved")),
                ),
            )
            assertFalse(candidateId in controller.unknownRequests)
            assertFalse(candidateId in controller.unknownRouteRequests)
            assertFalse(controller.hasUnknownFor(candidateId))
            assertEquals(unresolvedRequest, controller.unknownRequests[unresolvedId])
            assertTrue(controller.hasUnknownFor(unresolvedId))
            assertEquals(2, gateway.confirmCalls.size)

            // A genuinely new UnknownCommit for the resolved candidate is still recorded directly;
            // the tombstone only filters stale incoming copies.
            gateway.confirmResults +=
                DarkImportConfirmResult.UnknownCommit(
                    savedRequest = savedRequest,
                    message = "再次未确认入账状态",
                )
            controller.confirmCandidate(controller.pendingItems.single())
            assertEquals(savedRequest, controller.unknownRequests[candidateId])
            assertTrue(controller.hasUnknownFor(candidateId))
            assertEquals(3, gateway.confirmCalls.size)
        }

    @Test
    fun orphanBatchConfirmedAtDoesNotBlockLaterHoistedBatchUnknownAdoption() =
        runBlocking {
            val batchItem =
                ImportBatchItem(
                    candidateId = candidateId,
                    requestId = ImportRequestId("req-batch-after-orphan"),
                    draft = ImportDecisionDraft(categoryId = categoryId, fundingAccountId = accountId),
                    expectedContentHash = "sha256:candidate-1",
                    rowPresentAtAuthorization = true,
                )
            val pendingItem = item()
            val gateway = DarkMineScriptedImportGateway()
            gateway.pendingResult = pendingPage(pendingItem)
            val controller =
                DarkMineController(gateway).apply {
                    applySavedState(
                        DarkMineSavedState(
                            activeSessionInputRef = sessionInputRef,
                            activeSessionFormatId = format.value,
                            batchConfirmedAt = "2026-12-17T04:00:00Z",
                        ),
                    )
                }
            // The legacy orphan timestamp is still restored when no batch Unknown item exists.
            assertNull(controller.batchUnknownItem)
            assertTrue(controller.batchResults.isEmpty())
            assertEquals("2026-12-17T04:00:00Z", controller.batchConfirmedAt)

            val hoistedConfirmedAt = "2026-12-18T05:00:00Z"
            controller.applyHoistedUnknownState(
                DarkMineUnknownState(
                    batchUnknownItem = batchItem,
                    batchConfirmedAt = hoistedConfirmedAt,
                ),
            )
            assertEquals(batchItem, controller.batchUnknownItem)
            assertEquals(hoistedConfirmedAt, controller.batchConfirmedAt)
            assertEquals(1, controller.batchResults.size)
            assertEquals(ImportBatchItemOutcome.Unknown, controller.batchResults.single().outcome)
            controller.load()
            assertTrue(controller.hasUnknownFor(candidateId))
            controller.confirmBatch()
            assertTrue(gateway.confirmBatchCalls.isEmpty())
        }

    @Test
    fun resolvedBatchUnknownStillResistsStaleHoistedReapplication() =
        runBlocking {
            val batchItem =
                ImportBatchItem(
                    candidateId = candidateId,
                    requestId = ImportRequestId("req-batch-resolved"),
                    draft = ImportDecisionDraft(categoryId = categoryId, fundingAccountId = accountId),
                    expectedContentHash = "sha256:candidate-1",
                    rowPresentAtAuthorization = true,
                )
            val gateway = DarkMineScriptedImportGateway()
            gateway.recheckBatchResult = DarkImportUnknownCheckResult.Confirmed(receipt("receipt-batch-resolved"))
            val controller =
                DarkMineController(gateway).apply {
                    applySavedState(
                        DarkMineSavedState(
                            batchUnknownItem = batchItem,
                            batchConfirmedAt = "2026-12-17T04:00:00Z",
                        ),
                    )
                }
            controller.recheckUnknownBatchItem()
            assertNull(controller.batchUnknownItem)
            assertEquals(1, controller.batchResults.size)
            assertTrue(controller.batchResults.single().outcome is ImportBatchItemOutcome.Confirmed)

            controller.applyHoistedUnknownState(
                DarkMineUnknownState(
                    batchUnknownItem = batchItem,
                    batchConfirmedAt = "2026-12-18T05:00:00Z",
                ),
            )
            assertNull(controller.batchUnknownItem)
            assertEquals("2026-12-17T04:00:00Z", controller.batchConfirmedAt)
            assertEquals(1, controller.batchResults.size)
            assertTrue(controller.batchResults.single().outcome is ImportBatchItemOutcome.Confirmed)
            assertFalse(controller.hasUnknownFor(candidateId))
        }

    @Test
    fun completedBatchStateStillResistsStaleHoistedBatchUnknown() =
        runBlocking {
            val pendingItem = item()
            val gateway = DarkMineScriptedImportGateway()
            gateway.pendingResult = pendingPage(pendingItem)
            val completedItem =
                ImportBatchItem(candidateId = candidateId, requestId = ImportRequestId("req-batch-completed"))
            gateway.batchResult =
                DarkImportBatchResult.Completed(
                    results =
                        listOf(
                            DarkImportBatchOutcome(
                                item = completedItem,
                                outcome = ImportBatchItemOutcome.Confirmed(receipt("receipt-batch-completed")),
                            ),
                        ),
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-19T04:00:00Z",
                )
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            controller.confirmBatch()
            assertNull(controller.batchUnknownItem)
            assertEquals("2026-12-19T04:00:00Z", controller.batchConfirmedAt)
            assertEquals(1, controller.batchResults.size)

            controller.applyHoistedUnknownState(
                DarkMineUnknownState(
                    batchUnknownItem =
                        ImportBatchItem(candidateId = candidateId, requestId = ImportRequestId("req-batch-stale-hoist")),
                    batchConfirmedAt = "2026-12-17T04:00:00Z",
                ),
            )
            assertNull(controller.batchUnknownItem)
            assertEquals("2026-12-19T04:00:00Z", controller.batchConfirmedAt)
            assertEquals(1, controller.batchResults.size)
            assertTrue(controller.batchResults.single().outcome is ImportBatchItemOutcome.Confirmed)
            assertFalse(controller.hasUnknownFor(candidateId))
        }

    @Test
    fun recheckAllUnknownWorksWhenCandidateIsAbsentFromCurrentPage() =
        runBlocking {
            val pendingItem = item()
            val gateway = DarkMineScriptedImportGateway()
            gateway.pendingResult = pendingPage(pendingItem)
            val savedRequest =
                ImportCandidateConfirmRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-unknown-absent")),
                    candidateId = candidateId,
                    expectedContentHash = pendingItem.row.contentHash,
                    explicitConfirmedAt = "2026-12-17T08:00:00Z",
                    decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(categoryId, accountId),
                )
            gateway.confirmResults +=
                DarkImportConfirmResult.UnknownCommit(
                    savedRequest = savedRequest,
                    message = "提交结果未确认",
                )
            val controller = DarkMineController(gateway)
            controller.load()
            controller.confirmCandidate(pendingItem)
            assertEquals(1, gateway.confirmCalls.size)

            // The candidate drops off the current pending page (pagination / status change).
            gateway.pendingResult = pendingPage(emptyList())
            controller.loadPending()
            assertTrue(controller.pendingItems.isEmpty())
            assertTrue(controller.hasUnknownFor(candidateId))

            gateway.confirmResults += acceptedResult("receipt-recheck-absent")
            controller.recheckAllUnknown()
            assertEquals(2, gateway.confirmCalls.size)
            assertSame(savedRequest, gateway.confirmCalls.last().existingRequest)
            assertFalse(controller.hasUnknownCommitState)
        }

    @Test
    fun unknownReturnedAfterSessionChangeIsNeverDiscarded(): Unit =
        runBlocking {
            val pendingItem = item()
            val gateway = DarkMineScriptedImportGateway()
            gateway.pendingResult = pendingPage(pendingItem)
            gateway.confirmStarted = CompletableDeferred()
            gateway.confirmGate = CompletableDeferred()
            val savedRequest =
                ImportCandidateConfirmRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-session-race")),
                    candidateId = candidateId,
                    expectedContentHash = pendingItem.row.contentHash,
                    explicitConfirmedAt = "2026-12-17T08:00:00Z",
                    decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(categoryId, accountId),
                )
            gateway.confirmResults +=
                DarkImportConfirmResult.UnknownCommit(
                    savedRequest = savedRequest,
                    message = "提交结果未确认",
                )
            val controller = DarkMineController(gateway)
            controller.load()
            val job = async { controller.confirmCandidate(pendingItem) }
            gateway.confirmStarted!!.await()
            // Simulate the active session changing while the formal confirm was suspended.
            controller.applySavedState(
                DarkMineSavedState(
                    activeSessionInputRef = "session-other",
                    activeSessionFormatId = format.value,
                ),
            )
            gateway.confirmGate!!.complete(Unit)
            job.await()
            assertEquals(1, gateway.confirmCalls.size)
            assertSame(savedRequest, controller.unknownRequests[candidateId])
            assertNull(controller.leaveBlockMessage())
        }

    @Test
    fun recheckConfirmedUnknownClearsStaleUnknownPreviewNotice() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val previewItem = item()
            val batchItem = ImportBatchItem(candidateId = previewItem.candidateId, requestId = ImportRequestId("req-batch-unknown-confirmed"))
            gateway.pendingResult = pendingPage(previewItem)
            gateway.batchResult =
                DarkImportBatchResult.PausedAtUnknown(
                    results =
                        listOf(
                            DarkImportBatchOutcome(
                                item = batchItem,
                                outcome = ImportBatchItemOutcome.Unknown,
                            ),
                        ),
                    unknownItem = batchItem,
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-18T05:00:00Z",
                    message = "请核对状态",
                )
            gateway.recheckResult = DarkImportUnknownCheckResult.Confirmed(receipt("receipt-batch-resolved"))
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)

            controller.confirmBatch()
            assertEquals("已入账 0 · 跳过 0 · 拒绝 0 · 未知 1", controller.previewNotice)

            controller.recheckUnknownBatchItem()

            assertNull(controller.batchUnknownItem)
            assertEquals(1, controller.batchSummary?.confirmed)
            assertNull(controller.previewNotice)
        }

    @Test
    fun recheckConflictRecomputesBatchPreviewNoticeWithoutUnknown() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val previewItem = item()
            val batchItem = ImportBatchItem(candidateId = previewItem.candidateId, requestId = ImportRequestId("req-batch-unknown-conflict"))
            gateway.pendingResult = pendingPage(previewItem)
            gateway.batchResult =
                DarkImportBatchResult.PausedAtUnknown(
                    results =
                        listOf(
                            DarkImportBatchOutcome(
                                item = batchItem,
                                outcome = ImportBatchItemOutcome.Unknown,
                            ),
                        ),
                    unknownItem = batchItem,
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-18T05:00:00Z",
                    message = "请核对状态",
                )
            gateway.recheckResult = DarkImportUnknownCheckResult.Conflict("IMPORT_REQUEST_CONFLICT")
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)

            controller.confirmBatch()
            assertEquals("已入账 0 · 跳过 0 · 拒绝 0 · 未知 1", controller.previewNotice)

            controller.recheckUnknownBatchItem()

            assertNull(controller.batchUnknownItem)
            assertEquals(1, controller.batchSummary?.rejected)
            assertEquals("已入账 0 · 跳过 0 · 拒绝 1 · 未知 0", controller.previewNotice)
        }
}
