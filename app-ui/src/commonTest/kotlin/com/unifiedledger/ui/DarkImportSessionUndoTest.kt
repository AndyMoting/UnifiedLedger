package com.unifiedledger.ui

import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ImportSessionDetail
import com.unifiedledger.application.ImportSessionItemDisposition
import com.unifiedledger.application.ImportSessionItemProvenance
import com.unifiedledger.application.ImportSessionItemRecord
import com.unifiedledger.application.ImportSessionListItem
import com.unifiedledger.application.ImportSessionRecovery
import com.unifiedledger.application.ImportSessionUndoBlock
import com.unifiedledger.application.ImportSessionUndoBlockKind
import com.unifiedledger.application.ImportSessionUndoMember
import com.unifiedledger.application.ImportSessionUndoPreviewResult
import com.unifiedledger.application.ImportSessionUndoReceipt
import com.unifiedledger.application.ImportSessionUndoRejectionCode
import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.application.ImportSessionUndoResult
import com.unifiedledger.application.ImportSessionUnprovenRow
import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.shell.DARK_IMPORT_GENERATION_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_LEDGER_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_SESSION_UNDO_CANCELLED_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_SESSION_UNDO_REQUEST_ID_UNAVAILABLE_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_SESSION_UNDO_UNKNOWN_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_STALE_PREVIEW_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_UNKNOWN_SAFETY_WARNING
import com.unifiedledger.ui.shell.DarkImportSessionController
import com.unifiedledger.ui.shell.DarkImportSessionDetailResult
import com.unifiedledger.ui.shell.DarkImportSessionUndoExecutionResult
import com.unifiedledger.ui.shell.DarkImportSessionUndoOperationSnapshot
import com.unifiedledger.ui.shell.DarkImportSessionUndoOperationStore
import com.unifiedledger.ui.shell.DarkImportSessionUndoPhase
import com.unifiedledger.ui.shell.DarkImportSessionUndoPreviewResult
import com.unifiedledger.ui.shell.DarkImportSessionsResult
import com.unifiedledger.ui.shell.FakeDarkImportGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Feature #6A: import-session list paging, opened session detail + undo precheck, explicit
 * whole-batch undo, and the UnknownCommit invariant (freeze exact request id + frozen request; the
 * only recovery is the manual 「核对状态」 replay of the SAME request).
 */
class DarkImportSessionUndoTest {
    private val ledgerId = LedgerId("ledger-session-test")

    private fun listItem(
        handle: String,
        formatId: String = "wechat-xlsx",
    ): ImportSessionListItem =
        ImportSessionListItem(
            inputRef = handle,
            formatId = formatId,
            expectedRecordCount = 2L,
            createdAt = "2026-12-07T00:00:00Z",
            recordedItemCount = 2,
            sourceRecordCount = 2,
            headerBacked = true,
        )

    private fun itemRecord(
        ordinal: Int,
        transactionId: String,
    ): ImportSessionItemRecord =
        ImportSessionItemRecord(
            recordOrdinal = ordinal,
            disposition = ImportSessionItemDisposition.INTAKEN,
            selected = true,
            intakeRequestId = "intake-$ordinal",
            sourceId = "source-$ordinal",
            provenance = ImportSessionItemProvenance.PERSISTED,
            confirmedTransactionId = transactionId,
            confirmedAt = "2026-12-07T00:01:00Z",
            confirmedEffective = true,
        )

    private fun recordedDetail(
        handle: String,
        transactionIds: List<String>,
    ): ImportSessionDetail.Recorded =
        ImportSessionDetail.Recorded(
            ImportSessionRecovery(
                inputRef = handle,
                formatId = "wechat-xlsx",
                expectedRecordCount = transactionIds.size.toLong(),
                createdAt = "2026-12-07T00:00:00Z",
                items = transactionIds.mapIndexed { index, tx -> itemRecord(index, tx) },
                unprovenRows = emptyList(),
                unlocatedRecordCount = 0L,
            ),
        )

    private fun aggregatedDetail(handle: String): ImportSessionDetail.Aggregated =
        ImportSessionDetail.Aggregated(
            inputRef = handle,
            items = listOf(itemRecord(0, "tx-agg-1")),
            unprovenRows = listOf(ImportSessionUnprovenRow(1, "source-unproven")),
        )

    private fun member(
        candidateId: String,
        transactionId: String,
    ): ImportSessionUndoMember =
        ImportSessionUndoMember(
            candidateId = candidateId,
            transactionId = transactionId,
            initialVersionId = "version-$transactionId",
            authorizedRouteSequence = 0L,
            voidSequence = 0L,
        )

    private fun availablePreview(
        handle: String,
        members: List<ImportSessionUndoMember>,
        blocks: List<ImportSessionUndoBlock> = emptyList(),
    ): ImportSessionUndoPreviewResult.Available =
        ImportSessionUndoPreviewResult.Available(
            scopeId = handle,
            fingerprint = "sha256:fp",
            members = members,
            blocks = blocks,
        )

    private fun receipt(requestId: String): ImportSessionUndoReceipt =
        ImportSessionUndoReceipt(
            requestId = RequestId(requestId),
            voidedTransactionIds = listOf("tx-1", "tx-2"),
            createdAt = Instant.parse("2026-12-07T00:05:00Z"),
        )

    private inner class ScriptedSessionGateway : FakeDarkImportGateway() {
        val pages = ArrayDeque<DarkImportSessionsResult>()
        val sessionCalls = mutableListOf<Pair<Int, String?>>()
        var detailResult: DarkImportSessionDetailResult = DarkImportSessionDetailResult.Absent
        var previewResult: DarkImportSessionUndoPreviewResult = DarkImportSessionUndoPreviewResult.Unavailable("unused")
        val previewCalls = mutableListOf<String>()
        val requestIds = ArrayDeque(listOf("undo-req-1", "undo-req-2", "undo-req-3"))
        var requestIdCalls = 0
        var currentGeneration: Int? = null
        var preDispatchHook: (suspend () -> Unit)? = null
        var executeHandler: suspend (ImportSessionUndoRequest) -> DarkImportSessionUndoExecutionResult = { request ->
            DarkImportSessionUndoExecutionResult.Completed(
                ImportSessionUndoResult.Rejected(ImportSessionUndoRejectionCode.NOTHING_TO_UNDO),
            )
        }
        val executeCalls = mutableListOf<ImportSessionUndoRequest>()
        val generationRejections = mutableListOf<Int?>()

        override fun isCurrentGeneration(generation: Int?): Boolean = if (generation == null || currentGeneration == null) true else generation == currentGeneration

        override suspend fun executeImportSessionUndoAt(
            request: ImportSessionUndoRequest,
            expectedGeneration: Int?,
        ): DarkImportSessionUndoExecutionResult = executeImportSessionUndoAt(request, expectedGeneration) {}

        override suspend fun executeImportSessionUndoAt(
            request: ImportSessionUndoRequest,
            expectedGeneration: Int?,
            onDispatched: () -> Unit,
        ): DarkImportSessionUndoExecutionResult {
            if (expectedGeneration != null && currentGeneration != null && expectedGeneration != currentGeneration) {
                generationRejections += expectedGeneration
                return DarkImportSessionUndoExecutionResult.StalePreview(DARK_IMPORT_STALE_PREVIEW_MESSAGE)
            }
            val currentLedger = ledgerId
            if (currentLedger != null && request.ledgerId != currentLedger) {
                return DarkImportSessionUndoExecutionResult.NotSent(DARK_IMPORT_LEDGER_CHANGED_MESSAGE)
            }
            preDispatchHook?.invoke()
            onDispatched()
            val dispatchedGeneration = currentGeneration
            val result = executeImportSessionUndo(request)
            return if (result is DarkImportSessionUndoExecutionResult.Completed) {
                result.copy(executionGeneration = result.executionGeneration ?: dispatchedGeneration)
            } else {
                result
            }
        }

        init {
            sessionManagementAvailable = true
            ledgerId = this@DarkImportSessionUndoTest.ledgerId
        }

        override suspend fun loadImportSessions(
            pageSize: Int,
            afterInputRef: String?,
        ): DarkImportSessionsResult {
            sessionCalls += pageSize to afterInputRef
            return pages.removeFirstOrNull() ?: DarkImportSessionsResult.Unavailable("no page scripted")
        }

        override suspend fun loadImportSessionDetail(inputRef: String): DarkImportSessionDetailResult = detailResult

        override suspend fun previewImportSessionUndo(inputRef: String): DarkImportSessionUndoPreviewResult {
            previewCalls += inputRef
            return previewResult
        }

        override fun nextImportSessionUndoRequestId(): String? {
            requestIdCalls += 1
            return requestIds.removeFirstOrNull()
        }

        override suspend fun executeImportSessionUndo(request: ImportSessionUndoRequest): DarkImportSessionUndoExecutionResult {
            executeCalls += request
            return executeHandler(request)
        }
    }

    private suspend fun readyController(
        gateway: ScriptedSessionGateway,
        handle: String = "session-a",
        members: List<ImportSessionUndoMember> = listOf(member("cand-1", "tx-1"), member("cand-2", "tx-2")),
        blocks: List<ImportSessionUndoBlock> = emptyList(),
        busy: MutableList<Boolean> = mutableListOf(),
        succeeded: MutableList<Int> = mutableListOf(),
        previewGeneration: Int? = null,
        operationStore: DarkImportSessionUndoOperationStore? = null,
    ): DarkImportSessionController {
        gateway.detailResult = DarkImportSessionDetailResult.Found(recordedDetail(handle, listOf("tx-1", "tx-2")))
        gateway.previewResult =
            DarkImportSessionUndoPreviewResult.Loaded(
                availablePreview(handle, members, blocks),
                previewGeneration = previewGeneration,
            )
        val controller =
            DarkImportSessionController(
                gateway = gateway,
                pageSize = 20,
                onBusyChange = { busy += it },
                onUndoSucceeded = { succeeded += 1 },
                operationStore = operationStore,
            )
        controller.openSession(handle)
        return controller
    }

    @Test
    fun sessionListPagesWithKeysetCursorDedupesAndStopsAtEnd() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            gateway.pages += DarkImportSessionsResult.Loaded(listOf(listItem("s-1"), listItem("s-2")), "s-2")
            gateway.pages += DarkImportSessionsResult.Loaded(listOf(listItem("s-2"), listItem("s-3")), null)
            val controller = DarkImportSessionController(gateway, pageSize = 20)

            controller.loadFirstPage()
            assertEquals(listOf("s-1", "s-2"), controller.sessions.map { it.inputRef })
            assertEquals("s-2", controller.nextAfterInputRef)
            assertTrue(controller.listLoaded)
            assertNull(controller.listMessage)
            assertFalse(controller.listLoading)

            controller.loadNextPage()
            assertEquals(listOf("s-1", "s-2", "s-3"), controller.sessions.map { it.inputRef })
            assertNull(controller.nextAfterInputRef)
            assertFalse(controller.listLoadingMore)

            controller.loadNextPage()
            assertEquals(
                listOf(20 to (null as String?), 20 to "s-2"),
                gateway.sessionCalls,
            )
        }

    @Test
    fun sessionListFailureKeepsLoadedRowsAndOffersMessage() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            gateway.pages += DarkImportSessionsResult.Loaded(listOf(listItem("s-1")), "s-1")
            gateway.pages += DarkImportSessionsResult.Unavailable("导入记录读取失败")
            val controller = DarkImportSessionController(gateway)

            controller.loadFirstPage()
            controller.loadNextPage()
            assertEquals(listOf("s-1"), controller.sessions.map { it.inputRef })
            assertEquals("s-1", controller.nextAfterInputRef)
            assertEquals("导入记录读取失败", controller.listMessage)
            assertFalse(controller.listLoadingMore)

            val unwired = DarkImportSessionController(gateway = null)
            unwired.loadFirstPage()
            assertTrue(unwired.listLoaded)
            assertNotNull(unwired.listMessage)
        }

    @Test
    fun openingSessionLoadsAuthoritativeDetailAndUndoSnapshot() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            val busy = mutableListOf<Boolean>()
            val controller = readyController(gateway, busy = busy)

            assertEquals("session-a", controller.selectedInputRef)
            assertTrue(controller.detail is ImportSessionDetail.Recorded)
            assertTrue(controller.undoOffered)
            assertTrue(controller.undoPreview is ImportSessionUndoPreviewResult.Available)
            assertEquals(2, controller.undoMemberCount)
            assertEquals(listOf("tx-1", "tx-2"), controller.undoMembers.map { it.transactionId })
            assertEquals(DarkImportSessionUndoPhase.READY, controller.undoPhase)
            assertTrue(controller.canConfirmUndo)
            assertEquals(listOf("session-a"), gateway.previewCalls)
            assertTrue(busy.contains(true))
            assertFalse(controller.isBusy)
        }

    @Test
    fun blockedPreviewListsEveryDependencyAndBlocksConfirmation() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            val block =
                ImportSessionUndoBlock(
                    kind = ImportSessionUndoBlockKind.EXTERNAL_REFUND_DEPENDENCY,
                    candidateId = "cand-2",
                    transactionId = "tx-2",
                )
            val controller = readyController(gateway, blocks = listOf(block))

            assertEquals(DarkImportSessionUndoPhase.BLOCKED, controller.undoPhase)
            assertFalse(controller.canConfirmUndo)
            assertEquals(1, controller.undoBlocks.size)
            assertEquals(listOf(block), controller.undoBlocks)
            assertTrue(controller.undoBlockLines().single().contains("关联退款"))
            assertFalse(controller.confirmUndo(CoroutineScope(Dispatchers.Unconfined)))
            assertEquals(0, gateway.requestIdCalls)
            assertEquals(0, gateway.executeCalls.size)
        }

    @Test
    fun aggregatedHeaderlessSessionWithholdsUndoEvenWithPreview() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            gateway.detailResult = DarkImportSessionDetailResult.Found(aggregatedDetail("session-agg"))
            gateway.previewResult = DarkImportSessionUndoPreviewResult.Loaded(availablePreview("session-agg", listOf(member("c-1", "tx-1"))))
            val controller = DarkImportSessionController(gateway)

            controller.openSession("session-agg")
            assertTrue(controller.detail is ImportSessionDetail.Aggregated)
            assertFalse(controller.undoOffered)
            assertNotNull(controller.withheldNotice)
            assertTrue(controller.withheldNotice!!.contains("暂时不能整批撤销"))
            assertFalse(controller.canConfirmUndo)
        }

    @Test
    fun previewReadFailureIsBlockedNotEmptyAndRepreviewRecovers() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            gateway.detailResult = DarkImportSessionDetailResult.Found(recordedDetail("session-a", listOf("tx-1", "tx-2")))
            gateway.previewResult = DarkImportSessionUndoPreviewResult.Unavailable("整批撤销校验失败，请稍后再试")
            val controller = DarkImportSessionController(gateway)

            controller.openSession("session-a")
            assertNull(controller.undoPreview)
            assertTrue(controller.undoPreviewUnavailable)
            assertEquals(DarkImportSessionUndoPhase.BLOCKED, controller.undoPhase)
            assertFalse(controller.canConfirmUndo)
            assertTrue(controller.canRepreviewUndo)
            assertEquals(1, gateway.previewCalls.size)

            gateway.previewResult =
                DarkImportSessionUndoPreviewResult.Loaded(
                    availablePreview("session-a", listOf(member("cand-1", "tx-1"))),
                )
            controller.repreviewUndo()
            assertEquals(DarkImportSessionUndoPhase.READY, controller.undoPhase)
            assertFalse(controller.undoPreviewUnavailable)
            assertTrue(controller.canConfirmUndo)
            assertEquals(2, gateway.previewCalls.size)
        }

    @Test
    fun confirmUndoMintsOneRequestIdExecutesExactSnapshotAndNotifiesOnce() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            val busy = mutableListOf<Boolean>()
            val succeeded = mutableListOf<Int>()
            val controller = readyController(gateway, busy = busy, succeeded = succeeded)
            val expectedMembers = controller.undoMembers
            gateway.executeHandler = { request ->
                DarkImportSessionUndoExecutionResult.Completed(ImportSessionUndoResult.Created(receipt(request.requestId.value)))
            }

            controller.confirmUndo()

            assertEquals(1, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)
            val request = gateway.executeCalls.single()
            assertEquals(ledgerId, request.ledgerId)
            assertEquals(RequestId("undo-req-1"), request.requestId)
            assertEquals("session-a", request.inputRef)
            assertEquals(expectedMembers, request.members)
            assertEquals(ExplicitManualSave, request.confirmation)
            assertEquals(DarkImportSessionUndoPhase.SUCCEEDED, controller.undoPhase)
            assertEquals(RequestId("undo-req-1"), controller.undoReceipt?.requestId)
            assertEquals(listOf(1), succeeded)
            assertFalse(controller.undoing)
            assertTrue(busy.first())
            assertFalse(busy.last())
            assertFalse(controller.canConfirmUndo)

            controller.confirmUndo()
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)
            assertEquals(listOf(1), succeeded)
        }

    @Test
    fun unknownUndoCommitFreezesExactRequestAndRecheckReplaysSameRequestId() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            val busy = mutableListOf<Boolean>()
            val succeeded = mutableListOf<Int>()
            val controller = readyController(gateway, busy = busy, succeeded = succeeded)
            var firstRequest: ImportSessionUndoRequest? = null
            gateway.executeHandler = { request ->
                firstRequest = request
                DarkImportSessionUndoExecutionResult.UnknownCommit(request, "撤销结果未确认")
            }

            controller.confirmUndo()

            val frozen = controller.frozenUndoRequest
            assertNotNull(frozen)
            expectFrozenRequest(frozen, firstRequest, expectedRequestId = "undo-req-1")
            assertEquals(DarkImportSessionUndoPhase.UNKNOWN, controller.undoPhase)
            assertEquals(frozen, controller.unknownUndoRequest)
            assertTrue(controller.canRecheckUndo)
            assertFalse(controller.canConfirmUndo)
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)
            assertTrue(succeeded.isEmpty())
            assertFalse(controller.undoing)
            assertFalse(controller.isBusy)

            // No automatic retry, no second request id, and confirmation is closed while unknown.
            controller.confirmUndo()
            assertFalse(controller.confirmUndo(CoroutineScope(Dispatchers.Unconfined)))
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)

            // Navigation to another session is blocked while the frozen outcome is unresolved.
            controller.openSession("session-b")
            assertEquals("session-a", controller.selectedInputRef)
            assertEquals(frozen, controller.frozenUndoRequest)

            // Manual 「核对状态」 replays the SAME frozen request; a replay NoChange lands the success.
            gateway.executeHandler = { request ->
                DarkImportSessionUndoExecutionResult.Completed(
                    ImportSessionUndoResult.NoChange(receipt(request.requestId.value)),
                )
            }
            controller.recheckUndo()

            assertEquals(2, gateway.executeCalls.size)
            assertEquals(firstRequest, gateway.executeCalls[1])
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(DarkImportSessionUndoPhase.SUCCEEDED, controller.undoPhase)
            assertEquals(RequestId("undo-req-1"), controller.undoReceipt?.requestId)
            assertEquals(listOf(1), succeeded)
            assertFalse(controller.canRecheckUndo)
            assertTrue(busy.first())
            assertFalse(busy.last())
        }

    @Test
    fun thrownUndoCommitIsUnknownAndRecheckRemainsFrozenUntilResolved() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            val succeeded = mutableListOf<Int>()
            val controller = readyController(gateway, succeeded = succeeded)
            gateway.executeHandler = { throw IllegalStateException("transport lost") }

            controller.confirmUndo()

            val frozen = controller.frozenUndoRequest
            assertNotNull(frozen)
            assertEquals(RequestId("undo-req-1"), frozen.requestId)
            assertEquals(DarkImportSessionUndoPhase.UNKNOWN, controller.undoPhase)
            assertEquals(DARK_IMPORT_SESSION_UNDO_UNKNOWN_MESSAGE, controller.undoMessage)
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)
            assertTrue(succeeded.isEmpty())

            // A second failed recheck keeps the same frozen request and pending marker.
            gateway.executeHandler = { request ->
                DarkImportSessionUndoExecutionResult.UnknownCommit(request, "仍未确认")
            }
            controller.recheckUndo()
            assertEquals(DarkImportSessionUndoPhase.UNKNOWN, controller.undoPhase)
            assertSame(frozen, controller.frozenUndoRequest)
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(2, gateway.executeCalls.size)
            assertEquals(DarkImportSessionUndoPhase.UNKNOWN, controller.undoPhase)

            // NotSent on recheck is still unresolved: keep the pending marker, never swap ids.
            // The fixed safety warning stays primary; the diagnostic renders separately.
            gateway.executeHandler = { DarkImportSessionUndoExecutionResult.NotSent("账本尚未就绪") }
            controller.recheckUndo()
            assertEquals(DarkImportSessionUndoPhase.UNKNOWN, controller.undoPhase)
            assertSame(frozen, controller.frozenUndoRequest)
            assertEquals(DARK_IMPORT_UNKNOWN_SAFETY_WARNING, controller.undoMessage)
            assertEquals("账本尚未就绪", controller.undoDiagnostic)
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(3, gateway.executeCalls.size)

            // Manual recheck finally lands Created with the SAME request id.
            gateway.executeHandler = { request ->
                DarkImportSessionUndoExecutionResult.Completed(ImportSessionUndoResult.Created(receipt(request.requestId.value)))
            }
            controller.recheckUndo()
            assertEquals(DarkImportSessionUndoPhase.SUCCEEDED, controller.undoPhase)
            assertEquals(RequestId("undo-req-1"), controller.undoReceipt?.requestId)
            assertEquals(listOf(1), succeeded)
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(4, gateway.executeCalls.size)
            assertEquals(gateway.executeCalls.first(), gateway.executeCalls.last())
        }

    @Test
    fun rejectedUndoIsDeterminateFailureAndAllowsNewPreviewRound() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            val succeeded = mutableListOf<Int>()
            val controller = readyController(gateway, succeeded = succeeded)
            gateway.executeHandler = { request ->
                DarkImportSessionUndoExecutionResult.Completed(
                    ImportSessionUndoResult.Rejected(ImportSessionUndoRejectionCode.MEMBER_SET_CHANGED),
                )
            }

            controller.confirmUndo()

            assertEquals(DarkImportSessionUndoPhase.FAILED, controller.undoPhase)
            assertNull(controller.frozenUndoRequest)
            assertTrue(succeeded.isEmpty())
            val message = controller.undoMessage
            assertNotNull(message)
            assertTrue(message.contains("成员") || message.contains("重新预检"), message)
            assertTrue(controller.canRepreviewUndo)

            gateway.previewResult =
                DarkImportSessionUndoPreviewResult.Loaded(
                    availablePreview("session-a", listOf(member("cand-1", "tx-1"))),
                )
            controller.repreviewUndo()
            assertEquals(DarkImportSessionUndoPhase.READY, controller.undoPhase)
            assertTrue(controller.canConfirmUndo)
        }

    @Test
    fun identityConflictUndoIsDeterminateFailure() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            val controller = readyController(gateway)
            gateway.executeHandler = { request ->
                DarkImportSessionUndoExecutionResult.Completed(
                    ImportSessionUndoResult.RequestIdentityConflict(ledgerId, request.requestId),
                )
            }

            controller.confirmUndo()

            assertEquals(DarkImportSessionUndoPhase.FAILED, controller.undoPhase)
            assertNull(controller.frozenUndoRequest)
            val message = controller.undoMessage
            assertNotNull(message)
            assertTrue(message.contains("请求 ID"), message)
        }

    @Test
    fun undoCancellationAfterDispatchPreservesFrozenRequestUnknownWithoutFreshRequestId() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            val succeeded = mutableListOf<Int>()
            val controller = readyController(gateway, succeeded = succeeded)
            gateway.executeHandler = { throw CancellationException("cancelled") }

            assertFailsWith<CancellationException> { controller.confirmUndo() }

            assertEquals(DarkImportSessionUndoPhase.UNKNOWN, controller.undoPhase)
            val frozen = controller.frozenUndoRequest
            assertNotNull(frozen)
            assertEquals(RequestId("undo-req-1"), frozen.requestId)
            assertEquals("session-a", frozen.inputRef)
            assertFalse(controller.undoing)
            assertFalse(controller.canConfirmUndo)
            assertTrue(controller.canRecheckUndo)
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)
            assertTrue(succeeded.isEmpty())

            // Manual recheck replays the SAME frozen request id and lands the success.
            gateway.executeHandler = { request ->
                DarkImportSessionUndoExecutionResult.Completed(
                    ImportSessionUndoResult.NoChange(receipt(request.requestId.value)),
                )
            }
            controller.recheckUndo()
            assertEquals(DarkImportSessionUndoPhase.SUCCEEDED, controller.undoPhase)
            assertEquals(2, gateway.executeCalls.size)
            assertEquals(frozen, gateway.executeCalls[1])
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(listOf(1), succeeded)
        }

    @Test
    fun frozenUndoOperationSurvivesRecreationThroughOperationStore() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            val store = DarkImportSessionUndoOperationStore()
            val first = readyController(gateway, previewGeneration = 3, operationStore = store)
            gateway.executeHandler = { request ->
                DarkImportSessionUndoExecutionResult.UnknownCommit(request, "撤销结果未确认")
            }

            first.confirmUndo()
            val frozen = first.frozenUndoRequest
            assertNotNull(frozen)
            assertEquals(DarkImportSessionUndoPhase.UNKNOWN, first.undoPhase)
            assertFalse(first.canDismiss)
            assertNotNull(store.snapshot)

            val restored = DarkImportSessionController(gateway, operationStore = store)
            assertEquals(DarkImportSessionUndoPhase.UNKNOWN, restored.undoPhase)
            assertEquals(frozen, restored.frozenUndoRequest)
            assertEquals(3, restored.previewGeneration)
            assertEquals("session-a", restored.selectedInputRef)
            assertTrue(restored.detail is ImportSessionDetail.Recorded)
            assertTrue(restored.canRecheckUndo)
            assertFalse(restored.canConfirmUndo)
            assertFalse(restored.canDismiss)

            gateway.executeHandler = { request ->
                DarkImportSessionUndoExecutionResult.Completed(
                    ImportSessionUndoResult.NoChange(receipt(request.requestId.value)),
                )
            }
            restored.recheckUndo()
            assertEquals(DarkImportSessionUndoPhase.SUCCEEDED, restored.undoPhase)
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(2, gateway.executeCalls.size)
            assertEquals(frozen, gateway.executeCalls[1])
            assertNull(store.snapshot)
        }

    @Test
    fun stalePreviewGenerationBlocksLandingAndPreDispatchMismatchIsStaleNotSent() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            gateway.currentGeneration = 2
            val controller = readyController(gateway, previewGeneration = 1)
            // The preview belonged to a superseded graph generation: the result is not landed.
            assertEquals(DarkImportSessionUndoPhase.BLOCKED, controller.undoPhase)
            assertFalse(controller.canConfirmUndo)
            assertTrue(controller.undoPreviewUnavailable)
            assertEquals(DARK_IMPORT_GENERATION_CHANGED_MESSAGE, controller.undoMessage)

            val current = ScriptedSessionGateway()
            current.currentGeneration = 1
            val store = DarkImportSessionUndoOperationStore()
            val live = readyController(current, previewGeneration = 1, operationStore = store)
            assertEquals(DarkImportSessionUndoPhase.READY, live.undoPhase)
            current.currentGeneration = 2
            current.executeHandler = { request ->
                DarkImportSessionUndoExecutionResult.Completed(
                    ImportSessionUndoResult.Created(receipt(request.requestId.value)),
                )
            }
            live.confirmUndo()
            // Pre-dispatch generation mismatch is proven zero-write: NOT permanent Unknown.
            assertEquals(DarkImportSessionUndoPhase.BLOCKED, live.undoPhase)
            assertNull(live.frozenUndoRequest)
            assertFalse(live.canConfirmUndo)
            assertTrue(live.canRepreviewUndo)
            assertTrue(live.canDismiss)
            assertFalse(live.canRecheckUndo)
            assertEquals(DARK_IMPORT_STALE_PREVIEW_MESSAGE, live.undoMessage)
            assertNull(live.undoDiagnostic)
            assertNull(store.snapshot)
            assertEquals(1, current.requestIdCalls)
            assertTrue(current.executeCalls.isEmpty())
            assertEquals(listOf<Int?>(1), current.generationRejections)

            // A fresh preview on the current generation reloads cleanly and allows a new submit.
            current.previewResult =
                DarkImportSessionUndoPreviewResult.Loaded(
                    availablePreview("session-a", listOf(member("cand-1", "tx-1"), member("cand-2", "tx-2"))),
                    previewGeneration = 2,
                )
            live.repreviewUndo()
            assertEquals(DarkImportSessionUndoPhase.READY, live.undoPhase)
            assertTrue(live.canConfirmUndo)
            live.confirmUndo()
            assertEquals(DarkImportSessionUndoPhase.SUCCEEDED, live.undoPhase)
            assertEquals(2, current.requestIdCalls)
            assertEquals(1, current.executeCalls.size)
            assertEquals(RequestId("undo-req-2"), current.executeCalls.single().requestId)
        }

    @Test
    fun postDispatchGenerationChangePreservesFrozenRequestAndRecheckUsesLedgerIdentity() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            val succeeded = mutableListOf<Int>()
            val store = DarkImportSessionUndoOperationStore()
            gateway.currentGeneration = 1
            val controller = readyController(gateway, previewGeneration = 1, succeeded = succeeded, operationStore = store)
            gateway.executeHandler = { request ->
                // Dispatch already ran; the graph swaps before the result lands.
                gateway.currentGeneration = 2
                DarkImportSessionUndoExecutionResult.Completed(
                    ImportSessionUndoResult.Created(receipt(request.requestId.value)),
                )
            }
            controller.confirmUndo()

            assertEquals(DarkImportSessionUndoPhase.UNKNOWN, controller.undoPhase)
            val frozen = controller.frozenUndoRequest
            assertNotNull(frozen)
            assertEquals(RequestId("undo-req-1"), frozen.requestId)
            assertFalse(controller.canDismiss)
            assertTrue(controller.canRecheckUndo)
            assertEquals(DARK_IMPORT_UNKNOWN_SAFETY_WARNING, controller.undoMessage)
            assertEquals(DARK_IMPORT_GENERATION_CHANGED_MESSAGE, controller.undoDiagnostic)
            assertTrue(succeeded.isEmpty())
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)
            assertNotNull(store.snapshot)

            // Recheck after the post-dispatch graph swap must succeed on the SAME ledger identity
            // rather than permanently failing on the old previewGeneration.
            gateway.executeHandler = { request ->
                DarkImportSessionUndoExecutionResult.Completed(
                    ImportSessionUndoResult.NoChange(receipt(request.requestId.value)),
                )
            }
            controller.recheckUndo()
            assertEquals(DarkImportSessionUndoPhase.SUCCEEDED, controller.undoPhase)
            assertEquals(2, gateway.executeCalls.size)
            assertSame(frozen, gateway.executeCalls[1])
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(listOf(1), succeeded)
            assertNull(store.snapshot)
        }

    @Test
    fun recheckOnDifferentLedgerKeepsFrozenRequestWithoutMutatingNewLedger() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            gateway.currentGeneration = 1
            val controller = readyController(gateway, previewGeneration = 1)
            gateway.executeHandler = { request ->
                DarkImportSessionUndoExecutionResult.UnknownCommit(request, "结果未知")
            }
            controller.confirmUndo()
            val frozen = controller.frozenUndoRequest
            assertNotNull(frozen)
            val callsBefore = gateway.executeCalls.size

            gateway.ledgerId = LedgerId("ledger-other")
            gateway.executeHandler = { request ->
                DarkImportSessionUndoExecutionResult.Completed(
                    ImportSessionUndoResult.NoChange(receipt(request.requestId.value)),
                )
            }
            controller.recheckUndo()

            assertEquals(DarkImportSessionUndoPhase.UNKNOWN, controller.undoPhase)
            assertSame(frozen, controller.frozenUndoRequest)
            assertFalse(controller.canDismiss)
            assertTrue(controller.canRecheckUndo)
            assertEquals(DARK_IMPORT_UNKNOWN_SAFETY_WARNING, controller.undoMessage)
            assertEquals(DARK_IMPORT_LEDGER_CHANGED_MESSAGE, controller.undoDiagnostic)
            assertEquals(callsBefore, gateway.executeCalls.size)

            // Returning to the original ledger lets the same frozen request resolve.
            gateway.ledgerId = ledgerId
            controller.recheckUndo()
            assertEquals(DarkImportSessionUndoPhase.SUCCEEDED, controller.undoPhase)
            assertEquals(1, gateway.requestIdCalls)
        }

    @Test
    fun undoCancellationBeforeDispatchReleasesTemporaryFreezeAndAllowsRetry() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            val store = DarkImportSessionUndoOperationStore()
            val controller = readyController(gateway, operationStore = store)
            gateway.preDispatchHook = { throw CancellationException("cancelled before dispatch") }

            assertFailsWith<CancellationException> { controller.confirmUndo() }

            assertEquals(DarkImportSessionUndoPhase.READY, controller.undoPhase)
            assertNull(controller.frozenUndoRequest)
            assertFalse(controller.undoing)
            assertFalse(controller.canRecheckUndo)
            assertTrue(controller.canConfirmUndo)
            assertTrue(controller.canDismiss)
            assertEquals(DARK_IMPORT_SESSION_UNDO_CANCELLED_MESSAGE, controller.undoMessage)
            assertNull(store.snapshot)
            assertEquals(1, gateway.requestIdCalls)
            assertTrue(gateway.executeCalls.isEmpty())

            gateway.preDispatchHook = null
            gateway.executeHandler = { request ->
                DarkImportSessionUndoExecutionResult.Completed(
                    ImportSessionUndoResult.Created(receipt(request.requestId.value)),
                )
            }
            controller.confirmUndo()
            assertEquals(DarkImportSessionUndoPhase.SUCCEEDED, controller.undoPhase)
            assertEquals(2, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)
        }

    @Test
    fun readyPhaseSurfacesRequestIdUnavailableMessageForPanelDisplay() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            val controller = readyController(gateway)
            gateway.requestIds.clear()
            controller.confirmUndo()
            assertEquals(DarkImportSessionUndoPhase.READY, controller.undoPhase)
            assertEquals(DARK_IMPORT_SESSION_UNDO_REQUEST_ID_UNAVAILABLE_MESSAGE, controller.undoMessage)
            assertNull(controller.undoDiagnostic)
            assertNull(controller.frozenUndoRequest)
            assertEquals(0, gateway.executeCalls.size)
        }

    @Test
    fun undoRecoveryStateIsReachableWhenDetailIsAbsentOrAggregated() =
        runBlocking<Unit> {
            val request =
                ImportSessionUndoRequest(
                    ledgerId = ledgerId,
                    requestId = RequestId("undo-req-restored"),
                    inputRef = "session-a",
                    members = listOf(member("cand-1", "tx-1")),
                    confirmation = ExplicitManualSave,
                )
            val absentStore =
                DarkImportSessionUndoOperationStore(
                    DarkImportSessionUndoOperationSnapshot(
                        request = request,
                        selectedInputRef = "session-a",
                        detail = null,
                    ),
                )
            val absentGateway = ScriptedSessionGateway()
            val absentController = DarkImportSessionController(absentGateway, operationStore = absentStore)
            assertTrue(absentController.undoRecoveryVisible)
            assertTrue(absentController.canRecheckUndo)
            assertFalse(absentController.canDismiss)
            assertNull(absentController.detail)
            absentGateway.executeHandler = { req ->
                DarkImportSessionUndoExecutionResult.Completed(
                    ImportSessionUndoResult.NoChange(receipt(req.requestId.value)),
                )
            }
            absentController.recheckUndo()
            assertEquals(DarkImportSessionUndoPhase.SUCCEEDED, absentController.undoPhase)

            val aggregatedStore =
                DarkImportSessionUndoOperationStore(
                    DarkImportSessionUndoOperationSnapshot(
                        request = request.copy(requestId = RequestId("undo-req-aggregated")),
                        selectedInputRef = "session-agg",
                        detail = aggregatedDetail("session-agg"),
                    ),
                )
            val aggregatedGateway = ScriptedSessionGateway()
            val aggregatedController = DarkImportSessionController(aggregatedGateway, operationStore = aggregatedStore)
            assertTrue(aggregatedController.detail is ImportSessionDetail.Aggregated)
            assertTrue(aggregatedController.undoRecoveryVisible)
            assertTrue(aggregatedController.canRecheckUndo)
            aggregatedGateway.executeHandler = { req ->
                DarkImportSessionUndoExecutionResult.Completed(
                    ImportSessionUndoResult.NoChange(receipt(req.requestId.value)),
                )
            }
            aggregatedController.recheckUndo()
            assertEquals(DarkImportSessionUndoPhase.SUCCEEDED, aggregatedController.undoPhase)
        }

    @Test
    fun recheckCancellationKeepsUnknownFrozenRequest() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            val controller = readyController(gateway)
            gateway.executeHandler = { request ->
                DarkImportSessionUndoExecutionResult.UnknownCommit(request, "结果未知")
            }
            controller.confirmUndo()
            val frozen = controller.frozenUndoRequest
            assertNotNull(frozen)
            gateway.executeHandler = { throw CancellationException("recheck cancelled") }

            assertFailsWith<CancellationException> { controller.recheckUndo() }

            assertEquals(DarkImportSessionUndoPhase.UNKNOWN, controller.undoPhase)
            assertSame(frozen, controller.frozenUndoRequest)
            assertFalse(controller.rechecking)
            assertTrue(controller.canRecheckUndo)
        }

    @Test
    fun busyCallbackStaysTrueWhileUndoCommitIsInFlight() =
        runBlocking<Unit> {
            val gateway = ScriptedSessionGateway()
            val busy = mutableListOf<Boolean>()
            val controller = readyController(gateway, busy = busy)
            val gate = CompletableDeferred<Unit>()
            gateway.executeHandler = { request ->
                gate.await()
                DarkImportSessionUndoExecutionResult.Completed(ImportSessionUndoResult.Created(receipt(request.requestId.value)))
            }
            val scope = CoroutineScope(Dispatchers.Unconfined)

            assertTrue(controller.confirmUndo(scope))
            assertEquals(DarkImportSessionUndoPhase.SUBMITTING, controller.undoPhase)
            assertTrue(controller.undoing)
            assertTrue(controller.isBusy)
            assertTrue(busy.last())

            gate.complete(Unit)
            assertEquals(DarkImportSessionUndoPhase.SUCCEEDED, controller.undoPhase)
            assertFalse(controller.isBusy)
            assertFalse(busy.last())
            scope.cancel()
        }

    private fun expectFrozenRequest(
        actual: ImportSessionUndoRequest,
        expected: ImportSessionUndoRequest?,
        expectedRequestId: String,
    ) {
        assertNotNull(expected)
        assertEquals(expected, actual)
        assertEquals(RequestId(expectedRequestId), actual.requestId)
        assertEquals(expected.ledgerId, actual.ledgerId)
        assertEquals(expected.inputRef, actual.inputRef)
        assertEquals(expected.members, actual.members)
        assertEquals(ExplicitManualSave, actual.confirmation)
    }
}
