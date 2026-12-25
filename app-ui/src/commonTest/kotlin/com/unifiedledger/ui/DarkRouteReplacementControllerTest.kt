package com.unifiedledger.ui

import com.unifiedledger.application.CommitOnceInvocationTracker
import com.unifiedledger.application.ConfirmedExpenseReceipt
import com.unifiedledger.application.ConfirmedExpenseTransactionFactory
import com.unifiedledger.application.ConfirmedIncomeReceipt
import com.unifiedledger.application.ConfirmedManualExpenseCommitPort
import com.unifiedledger.application.ConfirmedManualExpenseIdSource
import com.unifiedledger.application.ConfirmedManualExpenseResult
import com.unifiedledger.application.ConfirmedTransferReceipt
import com.unifiedledger.application.CurrentVersionRow
import com.unifiedledger.application.ExecuteConfirmedManualExpense
import com.unifiedledger.application.ExecuteManualExpenseSave
import com.unifiedledger.application.ExecuteManualExpenseSubmission
import com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_REFUND_ROUTE_KIND
import com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_TRANSFER_ROUTE_KIND
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportRouteReplacementCommitBinding
import com.unifiedledger.application.ImportRouteReplacementCommitResolution
import com.unifiedledger.application.ImportRouteReplacementCommitStatusReadPort
import com.unifiedledger.application.ImportRouteReplacementPreview
import com.unifiedledger.application.ImportRouteReplacementPreviewDirection
import com.unifiedledger.application.ImportRouteReplacementPreviewFailure
import com.unifiedledger.application.ImportRouteReplacementPreviewLeg
import com.unifiedledger.application.ImportRouteReplacementPreviewLegRole
import com.unifiedledger.application.ImportRouteReplacementPreviewOffer
import com.unifiedledger.application.ImportRouteReplacementPreviewReason
import com.unifiedledger.application.ImportRouteReplacementReceipt
import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ImportRouteReplacementResult
import com.unifiedledger.application.ImportRouteReplacementTarget
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.ManualExpenseCommitRecord
import com.unifiedledger.application.ManualExpenseRequestIdSource
import com.unifiedledger.application.ManualIncomeCommitRecord
import com.unifiedledger.application.ManualRefundCandidate
import com.unifiedledger.application.ManualTransferCommitRecord
import com.unifiedledger.application.OccupiedImportCommand
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.application.QueryLedgerCurrentState
import com.unifiedledger.application.QueryManualExpenseOptions
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.ResolveImportRouteReplacementCommitStatus
import com.unifiedledger.application.ResolveManualExpenseCommitStatus
import com.unifiedledger.application.RouteReplacementDiagnostics
import com.unifiedledger.application.SummarizeLedgerActivity
import com.unifiedledger.application.importRouteReplacementFingerprint
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.DomainViolation
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.shell.DARK_IMPORT_GENERATION_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_LEDGER_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_STALE_PREVIEW_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_UNKNOWN_SAFETY_WARNING
import com.unifiedledger.ui.shell.DARK_ROUTE_REPLACEMENT_CANCELLED_MESSAGE
import com.unifiedledger.ui.shell.DARK_ROUTE_REPLACEMENT_SAME_ACCOUNT_MESSAGE
import com.unifiedledger.ui.shell.DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE
import com.unifiedledger.ui.shell.DarkImportGateway
import com.unifiedledger.ui.shell.DarkRouteReplacementController
import com.unifiedledger.ui.shell.DarkRouteReplacementExecutionResult
import com.unifiedledger.ui.shell.DarkRouteReplacementFrozenOperationSnapshot
import com.unifiedledger.ui.shell.DarkRouteReplacementFrozenOperationStore
import com.unifiedledger.ui.shell.DarkRouteReplacementPreviewResult
import com.unifiedledger.ui.shell.DarkRouteReplacementRefundCandidatesResult
import com.unifiedledger.ui.shell.FakeDarkImportGateway
import com.unifiedledger.ui.shell.LedgerLeaseDarkImportGateway
import com.unifiedledger.ui.shell.RouteReplacementNotificationKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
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
 * Feature #6B: route-replacement preview isolation, allowed one-way target shapes, explicit
 * confirm request freezing, and the manual read-only recheck of an Unknown commit.
 */
class DarkRouteReplacementControllerTest {
    private val ledgerId = LedgerId("ledger-route-test")
    private val transactionId = TransactionId("tx-route-1")
    private val versionId = TransactionVersionId("version-route-1")
    private val candidateId = ImportCandidateId("candidate-route-1")
    private val observedAccount = AccountId("asset-observed")
    private val otherAccount = AccountId("asset-other")
    private val thirdAccount = AccountId("asset-third")
    private val categoryId = CategoryId("category-food")
    private val cny = CurrencyUnit("CNY", 2)
    private val usd = CurrencyUnit("USD", 2)
    private val createdAt = "2026-12-07T00:00:00Z"

    private fun transferPreview(
        fixedFrom: AccountId? = observedAccount,
        fixedTo: AccountId? = null,
    ): ImportRouteReplacementPreview =
        ImportRouteReplacementPreview(
            candidateId = candidateId,
            transactionId = transactionId,
            candidateKind = "ordinary_flow",
            providerFormat = "wechat-xlsx",
            sourceId = "source-1",
            sourceRouteKind = null,
            currentVersionId = versionId,
            expectedContentHash = "content-hash-1",
            authorizedRouteSequence = 1,
            latestRouteSequence = 1,
            direction = ImportRouteReplacementPreviewDirection.OUT,
            legs =
                listOf(
                    ImportRouteReplacementPreviewLeg(
                        accountId = observedAccount,
                        amountMinor = -10000L,
                        currencyCode = "CNY",
                        currencyPrecision = 2,
                        role = ImportRouteReplacementPreviewLegRole.OWNED_REAL_ASSET,
                    ),
                    ImportRouteReplacementPreviewLeg(
                        accountId = AccountId("category-expense"),
                        amountMinor = 10000L,
                        currencyCode = "CNY",
                        currencyPrecision = 2,
                        role = ImportRouteReplacementPreviewLegRole.COUNTERPART,
                    ),
                ),
            offer = ImportRouteReplacementPreviewOffer.CompleteOwnTransfer(fixedFromAccountId = fixedFrom, fixedToAccountId = fixedTo),
        )

    private fun refundPreview(destination: AccountId = observedAccount): ImportRouteReplacementPreview =
        ImportRouteReplacementPreview(
            candidateId = candidateId,
            transactionId = transactionId,
            candidateKind = "ordinary_flow",
            providerFormat = "wechat-xlsx",
            sourceId = "source-1",
            sourceRouteKind = null,
            currentVersionId = versionId,
            expectedContentHash = "content-hash-1",
            authorizedRouteSequence = 1,
            latestRouteSequence = 1,
            direction = ImportRouteReplacementPreviewDirection.IN,
            legs =
                listOf(
                    ImportRouteReplacementPreviewLeg(
                        accountId = observedAccount,
                        amountMinor = 20000L,
                        currencyCode = "CNY",
                        currencyPrecision = 2,
                        role = ImportRouteReplacementPreviewLegRole.OWNED_REAL_ASSET,
                    ),
                    ImportRouteReplacementPreviewLeg(
                        accountId = AccountId("category-expense"),
                        amountMinor = -20000L,
                        currencyCode = "CNY",
                        currencyPrecision = 2,
                        role = ImportRouteReplacementPreviewLegRole.COUNTERPART,
                    ),
                ),
            offer = ImportRouteReplacementPreviewOffer.LinkedRefund(destinationAccountId = destination),
        )

    private fun accountOption(
        accountId: AccountId,
        label: String,
        currency: CurrencyUnit = cny,
    ): PaymentAccountOption = PaymentAccountOption(accountId = accountId, currency = currency, label = label)

    private fun transferPreviewResult(
        preview: ImportRouteReplacementPreview = transferPreview(),
        accounts: List<PaymentAccountOption> = listOf(accountOption(observedAccount, "观察账户"), accountOption(otherAccount, "其它账户")),
        unavailable: Boolean = false,
        previewGeneration: Int? = null,
    ): DarkRouteReplacementPreviewResult.Available =
        DarkRouteReplacementPreviewResult.Available(
            preview = preview,
            transferAccounts = accounts,
            transferAccountsUnavailable = unavailable,
            previewGeneration = previewGeneration,
        )

    private fun refundPreviewResult(
        preview: ImportRouteReplacementPreview = refundPreview(),
        previewGeneration: Int? = null,
    ): DarkRouteReplacementPreviewResult.Available =
        DarkRouteReplacementPreviewResult.Available(
            preview = preview,
            transferAccounts = emptyList(),
            transferAccountsUnavailable = false,
            previewGeneration = previewGeneration,
        )

    private fun refundCandidate(
        transactionId: String,
        remainingMinor: Long = 20000L,
        currency: CurrencyUnit = cny,
    ): ManualRefundCandidate =
        ManualRefundCandidate(
            transactionId = TransactionId(transactionId),
            occurredAt = Instant.parse("2026-12-01T04:00:00Z"),
            categoryId = categoryId,
            categoryName = "餐饮",
            structuralCap = Money.ofMinor(20000L, currency),
            remaining = Money.ofMinor(remainingMinor, currency),
        )

    private fun transferReceipt(requestId: String = "route-req-1"): ImportRouteReplacementReceipt =
        ImportRouteReplacementReceipt(
            requestId = ImportRequestId(requestId),
            candidateId = candidateId,
            transactionId = transactionId,
            versionId = TransactionVersionId("version-replacement-1"),
            routeSequence = 2,
            routeKindStorage = IMPORT_ROUTE_REPLACEMENT_TRANSFER_ROUTE_KIND,
        )

    private fun refundReceipt(requestId: String = "route-req-1"): ImportRouteReplacementReceipt =
        ImportRouteReplacementReceipt(
            requestId = ImportRequestId(requestId),
            candidateId = candidateId,
            transactionId = transactionId,
            versionId = TransactionVersionId("version-replacement-2"),
            routeSequence = 2,
            routeKindStorage = IMPORT_ROUTE_REPLACEMENT_REFUND_ROUTE_KIND,
        )

    private inner class ScriptedRouteGateway : FakeDarkImportGateway() {
        var previewResult: DarkRouteReplacementPreviewResult =
            DarkRouteReplacementPreviewResult.NotOffered(ImportRouteReplacementPreviewReason.NOT_IMPORT_CREATED)
        var previewThrow: Exception? = null
        val previewCalls = mutableListOf<TransactionId>()
        val refundPages = ArrayDeque<DarkRouteReplacementRefundCandidatesResult>()
        val refundCalls = mutableListOf<Pair<Int, Int>>()
        var refundGate: CompletableDeferred<Unit>? = null
        val requestIds = ArrayDeque(listOf("route-req-1", "route-req-2", "route-req-3"))
        var requestIdCalls = 0
        var createdAt: String? = this@DarkRouteReplacementControllerTest.createdAt
        var currentGeneration: Int? = null
        var preDispatchHook: (suspend () -> Unit)? = null
        val generationRejectedExecutions = mutableListOf<Int?>()
        val generationRejectedRechecks = mutableListOf<Int?>()
        var executeHandler: suspend (ImportRouteReplacementRequest) -> DarkRouteReplacementExecutionResult = { request ->
            DarkRouteReplacementExecutionResult.Completed(
                ImportRouteReplacementResult.Rejected(RouteReplacementDiagnostics.targetInvalid(request.candidateId)),
            )
        }
        val executeCalls = mutableListOf<ImportRouteReplacementRequest>()
        var recheckHandler: suspend (ImportRouteReplacementRequest) -> ImportRouteReplacementCommitResolution = {
            ImportRouteReplacementCommitResolution.Unavailable
        }
        val recheckCalls = mutableListOf<ImportRouteReplacementRequest>()

        init {
            routeReplacementAvailable = true
            ledgerId = this@DarkRouteReplacementControllerTest.ledgerId
        }

        override fun isCurrentGeneration(generation: Int?): Boolean = if (generation == null || currentGeneration == null) true else generation == currentGeneration

        override suspend fun executeRouteReplacementAt(
            request: ImportRouteReplacementRequest,
            expectedGeneration: Int?,
        ): DarkRouteReplacementExecutionResult = executeRouteReplacementAt(request, expectedGeneration) {}

        override suspend fun executeRouteReplacementAt(
            request: ImportRouteReplacementRequest,
            expectedGeneration: Int?,
            onDispatched: () -> Unit,
        ): DarkRouteReplacementExecutionResult {
            if (expectedGeneration != null && currentGeneration != null && expectedGeneration != currentGeneration) {
                generationRejectedExecutions += expectedGeneration
                return DarkRouteReplacementExecutionResult.StalePreview(DARK_IMPORT_STALE_PREVIEW_MESSAGE)
            }
            val currentLedger = ledgerId
            if (currentLedger != null && request.identity.ledgerId != currentLedger) {
                return DarkRouteReplacementExecutionResult.NotSent(DARK_IMPORT_LEDGER_CHANGED_MESSAGE)
            }
            preDispatchHook?.invoke()
            onDispatched()
            val dispatchedGeneration = currentGeneration
            val result = executeRouteReplacement(request)
            return if (result is DarkRouteReplacementExecutionResult.Completed) {
                result.copy(executionGeneration = result.executionGeneration ?: dispatchedGeneration)
            } else {
                result
            }
        }

        override suspend fun recheckRouteReplacementAt(
            retainedRequest: ImportRouteReplacementRequest,
            expectedGeneration: Int?,
        ): ImportRouteReplacementCommitResolution {
            val currentLedger = ledgerId
            if (currentLedger != null && retainedRequest.identity.ledgerId != currentLedger) {
                generationRejectedRechecks += expectedGeneration
                return ImportRouteReplacementCommitResolution.Unavailable
            }
            return recheckRouteReplacement(retainedRequest)
        }

        override fun currentTimeText(): String? = createdAt

        override suspend fun previewRouteReplacement(transactionId: TransactionId): DarkRouteReplacementPreviewResult {
            previewCalls += transactionId
            previewThrow?.let { throw it }
            return previewResult
        }

        override suspend fun loadRouteReplacementRefundCandidates(
            pageSize: Int,
            pageOffset: Int,
        ): DarkRouteReplacementRefundCandidatesResult {
            refundCalls += pageSize to pageOffset
            refundGate?.await()
            return refundPages.removeFirstOrNull() ?: DarkRouteReplacementRefundCandidatesResult.Unavailable("no page scripted")
        }

        override fun nextRouteReplacementRequestId(): String? {
            requestIdCalls += 1
            return requestIds.removeFirstOrNull()
        }

        override suspend fun executeRouteReplacement(request: ImportRouteReplacementRequest): DarkRouteReplacementExecutionResult {
            executeCalls += request
            return executeHandler(request)
        }

        override suspend fun recheckRouteReplacement(retainedRequest: ImportRouteReplacementRequest): ImportRouteReplacementCommitResolution {
            recheckCalls += retainedRequest
            return recheckHandler(retainedRequest)
        }
    }

    private suspend fun transferController(
        gateway: ScriptedRouteGateway,
        previewResult: DarkRouteReplacementPreviewResult = transferPreviewResult(),
        busy: MutableList<Boolean> = mutableListOf(),
        replaced: MutableList<Int> = mutableListOf(),
        operationStore: DarkRouteReplacementFrozenOperationStore? = null,
    ): DarkRouteReplacementController {
        gateway.previewResult = previewResult
        val controller =
            DarkRouteReplacementController(
                gateway = gateway,
                onBusyChange = { busy += it },
                onReplaced = { replaced += 1 },
                operationStore = operationStore,
            )
        controller.loadPreview(transactionId)
        return controller
    }

    private suspend fun refundController(
        gateway: ScriptedRouteGateway,
        previewResult: DarkRouteReplacementPreviewResult = refundPreviewResult(),
        busy: MutableList<Boolean> = mutableListOf(),
        replaced: MutableList<Int> = mutableListOf(),
    ): DarkRouteReplacementController {
        gateway.previewResult = previewResult
        val controller =
            DarkRouteReplacementController(
                gateway = gateway,
                onBusyChange = { busy += it },
                onReplaced = { replaced += 1 },
            )
        controller.loadPreview(transactionId)
        return controller
    }

    @Test
    fun notOfferedAndInvalidReadHideTheEntryWithoutFailingDetail() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            val controller = DarkRouteReplacementController(gateway)

            gateway.previewResult = DarkRouteReplacementPreviewResult.NotOffered(ImportRouteReplacementPreviewReason.NOT_IMPORT_CREATED)
            controller.loadPreview(transactionId)
            assertFalse(controller.entryVisible)
            assertNull(controller.preview)
            assertNull(controller.noticeText)
            assertFalse(controller.loading)
            assertFalse(controller.canConfirm)

            gateway.previewResult =
                DarkRouteReplacementPreviewResult.InvalidRead(
                    reason = ImportRouteReplacementPreviewFailure.CATALOG_UNAVAILABLE,
                    message = "预览读取失败",
                )
            controller.loadPreview(transactionId)
            assertFalse(controller.entryVisible)
            assertNull(controller.preview)
            assertNull(controller.noticeText)
            assertFalse(controller.loading)

            gateway.previewThrow = IllegalStateException("read failed")
            controller.loadPreview(transactionId)
            assertFalse(controller.entryVisible)
            assertTrue(controller.previewOutcome is DarkRouteReplacementPreviewResult.InvalidRead)
            assertFalse(controller.loading)
            assertEquals(3, gateway.previewCalls.size)
        }

    @Test
    fun transferPreviewRejectsSameAccountAndUnknownAccountAndAcceptsEligibleOne() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            val controller = transferController(gateway)

            assertTrue(controller.entryVisible)
            assertEquals(RouteReplacementTargetOptions.Loaded(listOf(accountOption(observedAccount, "观察账户"), accountOption(otherAccount, "其它账户"))), controller.targetOptions)
            assertFalse(controller.canConfirm)

            controller.selectTransferAccount(observedAccount)
            assertEquals(DARK_ROUTE_REPLACEMENT_SAME_ACCOUNT_MESSAGE, controller.targetError)
            assertEquals(RouteReplacementTargetDraft.None, controller.targetDraft)
            assertFalse(controller.canConfirm)

            controller.selectTransferAccount(AccountId("account-unknown"))
            assertNotNull(controller.targetError)
            assertEquals(RouteReplacementTargetDraft.None, controller.targetDraft)
            assertFalse(controller.canConfirm)

            controller.selectTransferAccount(otherAccount)
            assertNull(controller.targetError)
            assertEquals(RouteReplacementTargetDraft.Transfer(otherAccount), controller.targetDraft)
            assertTrue(controller.canConfirm)
        }

    @Test
    fun unwiredTransferOptionsFailClosed() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            val controller =
                transferController(
                    gateway,
                    previewResult = transferPreviewResult(accounts = emptyList(), unavailable = true),
                )

            assertEquals(RouteReplacementTargetOptions.Unavailable, controller.targetOptions)
            controller.selectTransferAccount(otherAccount)
            assertNotNull(controller.targetError)
            assertEquals(RouteReplacementTargetDraft.None, controller.targetDraft)
            assertFalse(controller.canConfirm)
            controller.confirmReplacement()
            assertEquals(0, gateway.requestIdCalls)
            assertTrue(gateway.executeCalls.isEmpty())
        }

    @Test
    fun transferConfirmMintsOneRequestIdBuildsFrozenRequestAndNotifiesOnce() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            val busy = mutableListOf<Boolean>()
            val replaced = mutableListOf<Int>()
            val controller = transferController(gateway, busy = busy, replaced = replaced)
            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.Completed(
                    ImportRouteReplacementResult.Replaced(transferReceipt(request.identity.requestId.value)),
                )
            }
            controller.selectTransferAccount(otherAccount)

            controller.confirmReplacement()

            assertEquals(1, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)
            val request = gateway.executeCalls.single()
            assertEquals(ledgerId, request.identity.ledgerId)
            assertEquals(ImportRequestId("route-req-1"), request.identity.requestId)
            assertEquals(candidateId, request.candidateId)
            assertEquals("content-hash-1", request.expectedContentHash)
            assertEquals(1, request.expectedLatestRouteSequence)
            assertEquals(versionId, request.expectedCurrentVersionId)
            assertEquals(ImportRouteReplacementTarget.CompleteOwnTransfer(observedAccount, otherAccount), request.target)
            assertEquals(createdAt, request.createdAt)
            assertEquals(transferReceipt(), controller.receipt)
            assertEquals(listOf(1), replaced)
            assertFalse(controller.submitting)
            assertFalse(controller.submitUnknown)
            assertFalse(controller.canConfirm)
            assertTrue(busy.first())
            assertFalse(busy.last())

            controller.confirmReplacement()
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)
            assertEquals(listOf(1), replaced)
        }

    @Test
    fun missingRequestIdOrTimeFailsClosedBeforeSending() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            gateway.requestIds.clear()
            val controller = transferController(gateway)
            controller.selectTransferAccount(otherAccount)

            controller.confirmReplacement()
            assertEquals(1, gateway.requestIdCalls)
            assertTrue(gateway.executeCalls.isEmpty())
            assertNotNull(controller.commitMessage)

            val timeGateway = ScriptedRouteGateway()
            timeGateway.createdAt = null
            val timeController = transferController(timeGateway)
            timeController.selectTransferAccount(otherAccount)
            timeController.confirmReplacement()
            assertEquals(0, timeGateway.requestIdCalls)
            assertTrue(timeGateway.executeCalls.isEmpty())
            assertNotNull(timeController.commitMessage)
        }

    @Test
    fun refundCandidatesPageBoundsFilterAndConfirmLinkedRefund() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            val replaced = mutableListOf<Int>()
            val firstOriginal = refundCandidate("original-1")
            val otherCurrency = refundCandidate("original-usd", currency = usd)
            val tooSmall = refundCandidate("original-small", remainingMinor = 1000L)
            val secondOriginal = refundCandidate("original-2")
            gateway.refundPages +=
                DarkRouteReplacementRefundCandidatesResult.Loaded(
                    candidates = listOf(firstOriginal, otherCurrency, tooSmall),
                    hasMore = true,
                )
            gateway.refundPages +=
                DarkRouteReplacementRefundCandidatesResult.Loaded(
                    candidates = listOf(secondOriginal),
                    hasMore = false,
                )
            val controller = refundController(gateway, replaced = replaced)

            // Opening the linked-refund mode auto-loads the first candidate page.
            assertEquals(listOf(50 to 0), gateway.refundCalls)
            assertTrue(controller.refundCandidatesLoaded)
            assertEquals(3, controller.refundCandidates.rows.size)
            assertEquals(50, controller.refundCandidates.pageOffset)
            assertTrue(controller.refundCandidates.hasMore)
            assertFalse(controller.refundCandidates.loading)

            controller.selectRefundOriginal(TransactionId(""))
            assertNotNull(controller.targetError)
            controller.selectRefundOriginal(TransactionId("original-usd"))
            assertNotNull(controller.targetError)
            controller.selectRefundOriginal(TransactionId("original-2"))
            assertNotNull(controller.targetError)
            assertEquals(RouteReplacementTargetDraft.None, controller.targetDraft)

            controller.selectRefundOriginal(firstOriginal.transactionId)
            assertNull(controller.targetError)
            assertEquals(RouteReplacementTargetDraft.LinkedRefund(firstOriginal.transactionId), controller.targetDraft)
            assertTrue(controller.canConfirm)

            controller.loadRefundCandidates()
            assertEquals(listOf(50 to 0, 50 to 50), gateway.refundCalls)
            assertEquals(4, controller.refundCandidates.rows.size)
            assertEquals(100, controller.refundCandidates.pageOffset)
            assertFalse(controller.refundCandidates.hasMore)

            controller.loadRefundCandidates()
            assertEquals(2, gateway.refundCalls.size)

            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.Completed(
                    ImportRouteReplacementResult.Replaced(refundReceipt(request.identity.requestId.value)),
                )
            }
            controller.confirmReplacement()

            val request = gateway.executeCalls.single()
            assertEquals(ImportRequestId("route-req-1"), request.identity.requestId)
            assertEquals(
                ImportRouteReplacementTarget.LinkedRefund(
                    originalTransactionId = firstOriginal.transactionId,
                    destinationAccountId = observedAccount,
                ),
                request.target,
            )
            assertEquals(refundReceipt(), controller.receipt)
            assertEquals(listOf(1), replaced)
        }

    @Test
    fun initialLinkedRefundLoadDistinguishesUnloadedFromEmptyAndAutoLoadsFirstPage() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            gateway.refundPages +=
                DarkRouteReplacementRefundCandidatesResult.Loaded(
                    candidates = listOf(refundCandidate("original-1")),
                    hasMore = false,
                )
            val controller = refundController(gateway)
            assertEquals(listOf(50 to 0), gateway.refundCalls)
            assertTrue(controller.refundCandidatesLoaded)
            assertEquals(1, controller.refundCandidates.rows.size)

            val emptyGateway = ScriptedRouteGateway()
            emptyGateway.refundPages +=
                DarkRouteReplacementRefundCandidatesResult.Loaded(
                    candidates = emptyList(),
                    hasMore = false,
                )
            val emptyController = refundController(emptyGateway)
            assertEquals(1, emptyGateway.refundCalls.size)
            assertTrue(emptyController.refundCandidatesLoaded)
            assertTrue(emptyController.refundCandidates.rows.isEmpty())

            // While the very first query is suspended, the result is still loading/unloaded,
            // never a completed empty result.
            val slowGateway = ScriptedRouteGateway()
            slowGateway.previewResult = refundPreviewResult()
            slowGateway.refundPages += DarkRouteReplacementRefundCandidatesResult.Loaded(emptyList(), false)
            slowGateway.refundGate = CompletableDeferred()
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val slowController = DarkRouteReplacementController(slowGateway)
            val job = scope.async { slowController.loadPreview(transactionId) }
            assertTrue(slowController.refundCandidates.loading)
            assertFalse(slowController.refundCandidatesLoaded)
            assertEquals(1, slowGateway.refundCalls.size)
            slowGateway.refundGate?.complete(Unit)
            job.await()
            assertFalse(slowController.refundCandidates.loading)
            assertTrue(slowController.refundCandidatesLoaded)
            scope.cancel()
        }

    @Test
    fun linkedRefundRejectsBlankDestinationAccount() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            gateway.refundPages +=
                DarkRouteReplacementRefundCandidatesResult.Loaded(
                    candidates = listOf(refundCandidate("original-1")),
                    hasMore = false,
                )
            val controller = refundController(gateway, previewResult = refundPreviewResult(refundPreview(destination = AccountId(""))))

            controller.selectRefundOriginal(TransactionId("original-1"))
            assertNotNull(controller.targetError)
            assertEquals(RouteReplacementTargetDraft.None, controller.targetDraft)
            assertFalse(controller.canConfirm)
            controller.confirmReplacement()
            assertEquals(0, gateway.requestIdCalls)
            assertTrue(gateway.executeCalls.isEmpty())
        }

    @Test
    fun refundCandidateReadFailureKeepsRowsAndAllowsRetry() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            gateway.refundPages +=
                DarkRouteReplacementRefundCandidatesResult.Loaded(
                    candidates = listOf(refundCandidate("original-1")),
                    hasMore = true,
                )
            gateway.refundPages += DarkRouteReplacementRefundCandidatesResult.Unavailable("可退交易读取失败")
            gateway.refundPages +=
                DarkRouteReplacementRefundCandidatesResult.Loaded(
                    candidates = listOf(refundCandidate("original-2")),
                    hasMore = false,
                )
            val controller = refundController(gateway)

            assertEquals(1, controller.refundCandidates.rows.size)
            assertEquals(50, controller.refundCandidates.pageOffset)
            assertTrue(controller.refundCandidates.hasMore)

            controller.loadRefundCandidates()
            assertEquals(1, controller.refundCandidates.rows.size)
            assertEquals(50, controller.refundCandidates.pageOffset)
            assertTrue(controller.refundCandidates.hasMore)
            assertTrue(controller.refundCandidates.unavailable)
            assertFalse(controller.refundCandidates.loading)

            controller.loadRefundCandidates()
            assertEquals(2, controller.refundCandidates.rows.size)
            assertFalse(controller.refundCandidates.unavailable)
            assertFalse(controller.refundCandidates.hasMore)
            assertEquals(100, controller.refundCandidates.pageOffset)
            assertEquals(listOf(50 to 0, 50 to 50, 50 to 50), gateway.refundCalls)
        }

    @Test
    fun unknownCommitFreezesRequestAndManualRecheckHandlesAbsentUnavailableAndReceipt() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            val replaced = mutableListOf<Int>()
            val busy = mutableListOf<Boolean>()
            val controller = transferController(gateway, busy = busy, replaced = replaced)
            gateway.executeHandler = { throw IllegalStateException("commit transport lost") }
            controller.selectTransferAccount(otherAccount)

            controller.confirmReplacement()

            val frozen = controller.retainedRequest
            assertNotNull(frozen)
            assertEquals(ImportRequestId("route-req-1"), frozen.identity.requestId)
            assertEquals("content-hash-1", frozen.expectedContentHash)
            assertEquals(1, frozen.expectedLatestRouteSequence)
            assertEquals(versionId, frozen.expectedCurrentVersionId)
            assertEquals(createdAt, frozen.createdAt)
            assertEquals(ImportRouteReplacementTarget.CompleteOwnTransfer(observedAccount, otherAccount), frozen.target)
            assertTrue(controller.submitUnknown)
            assertFalse(controller.submitting)
            assertFalse(controller.receipt != null)
            assertEquals(DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE, controller.commitMessage)
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)
            assertTrue(gateway.recheckCalls.isEmpty())
            assertTrue(replaced.isEmpty())
            assertFalse(controller.canConfirm)
            assertTrue(controller.canRecheck)

            controller.confirmReplacement()
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)

            gateway.recheckHandler = { ImportRouteReplacementCommitResolution.Absent }
            controller.recheckReplacement()
            assertEquals(1, gateway.recheckCalls.size)
            assertSame(frozen, gateway.recheckCalls.single())
            assertTrue(controller.submitUnknown)
            assertSame(frozen, controller.retainedRequest)
            assertEquals(RouteReplacementCheckOutcome.ABSENT, controller.checkOutcome)
            assertNotNull(controller.recheckMessage)
            assertTrue(controller.recheckMessage!!.contains("尚未查到"))
            assertTrue(replaced.isEmpty())
            assertEquals(1, gateway.requestIdCalls)

            gateway.recheckHandler = { ImportRouteReplacementCommitResolution.Unavailable }
            controller.recheckReplacement()
            assertTrue(controller.submitUnknown)
            assertSame(frozen, controller.retainedRequest)
            assertEquals(RouteReplacementCheckOutcome.UNAVAILABLE, controller.checkOutcome)
            assertNotNull(controller.recheckMessage)
            assertEquals(2, gateway.recheckCalls.size)
            assertEquals(1, gateway.requestIdCalls)

            gateway.recheckHandler = {
                ImportRouteReplacementCommitResolution.MatchingReceipt(transferReceipt("route-req-1"))
            }
            controller.recheckReplacement()
            assertFalse(controller.submitUnknown)
            assertFalse(controller.rechecking)
            assertEquals(transferReceipt(), controller.receipt)
            assertEquals(listOf(1), replaced)
            assertSame(frozen, controller.retainedRequest)
            assertEquals(RouteReplacementCheckOutcome.NONE, controller.checkOutcome)
            assertNull(controller.recheckMessage)
            assertEquals(3, gateway.recheckCalls.size)
            assertEquals(1, gateway.requestIdCalls)
            assertTrue(busy.first())
            assertFalse(busy.last())
        }

    @Test
    fun recheckSnapshotConflictIsTerminalAndNeverRetries() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            val replaced = mutableListOf<Int>()
            val controller = transferController(gateway, replaced = replaced)
            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.UnknownCommit(request, "结果未知")
            }
            controller.selectTransferAccount(otherAccount)
            controller.confirmReplacement()
            val frozen = controller.retainedRequest
            assertNotNull(frozen)

            gateway.recheckHandler = { ImportRouteReplacementCommitResolution.SnapshotConflict }
            controller.recheckReplacement()

            assertFalse(controller.submitUnknown)
            assertNull(controller.retainedRequest)
            assertTrue(controller.stale)
            assertTrue(controller.notice is RouteReplacementNotice.RequestIdentityConflict)
            assertFalse(controller.canConfirm)
            assertFalse(controller.canRecheck)
            assertTrue(replaced.isEmpty())
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)
            assertEquals(1, gateway.recheckCalls.size)

            controller.recheckReplacement()
            assertEquals(1, gateway.recheckCalls.size)
        }

    @Test
    fun staleRejectionRequiresExplicitPreviewReload() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            val controller = transferController(gateway)
            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.Completed(
                    ImportRouteReplacementResult.Rejected(RouteReplacementDiagnostics.routeStale(request.candidateId)),
                )
            }
            controller.selectTransferAccount(otherAccount)
            controller.confirmReplacement()

            assertFalse(controller.submitting)
            assertFalse(controller.submitUnknown)
            assertNull(controller.retainedRequest)
            assertTrue(controller.stale)
            assertTrue(controller.notice is RouteReplacementNotice.Stale)
            assertFalse(controller.canConfirm)
            assertEquals(1, gateway.requestIdCalls)
            assertEquals(1, gateway.executeCalls.size)

            controller.loadPreview(transactionId)
            assertFalse(controller.stale)
            assertNull(controller.notice)
            assertNull(controller.retainedRequest)
            assertEquals(RouteReplacementTargetDraft.None, controller.targetDraft)
            assertFalse(controller.canConfirm)
            controller.selectTransferAccount(otherAccount)
            assertTrue(controller.canConfirm)
            assertEquals(2, gateway.previewCalls.size)
        }

    @Test
    fun typedRejectionAllowsCorrectedChoiceWithFreshExplicitRequestId() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            val controller = transferController(gateway)
            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.Completed(
                    ImportRouteReplacementResult.Rejected(RouteReplacementDiagnostics.targetInvalid(request.candidateId)),
                )
            }
            controller.selectTransferAccount(otherAccount)
            controller.confirmReplacement()

            assertTrue(controller.notice is RouteReplacementNotice.Rejected)
            assertFalse(controller.stale)
            assertNull(controller.retainedRequest)
            assertFalse(controller.submitUnknown)
            assertTrue(controller.canConfirm)
            assertEquals(1, gateway.requestIdCalls)

            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.Completed(
                    ImportRouteReplacementResult.Replaced(transferReceipt(request.identity.requestId.value)),
                )
            }
            controller.confirmReplacement()
            assertEquals(2, gateway.requestIdCalls)
            assertEquals(
                listOf(ImportRequestId("route-req-1"), ImportRequestId("route-req-2")),
                gateway.executeCalls.map { it.identity.requestId },
            )
            assertEquals(transferReceipt("route-req-2"), controller.receipt)
        }

    @Test
    fun notSentIsProvedNoWriteAndPermitsFreshExplicitConfirmation() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            val controller = transferController(gateway)
            gateway.executeHandler = { DarkRouteReplacementExecutionResult.NotSent("本次提交未发出") }
            controller.selectTransferAccount(otherAccount)
            controller.confirmReplacement()

            assertEquals(RouteReplacementNotice.NotSent, controller.notice)
            assertFalse(controller.submitUnknown)
            assertNull(controller.retainedRequest)
            assertEquals("本次提交未发出", controller.commitMessage)
            assertTrue(controller.canConfirm)
            assertEquals(1, gateway.requestIdCalls)
        }

    @Test
    fun confirmCancellationAfterDispatchPreservesFrozenRequestUnknownAndBlocksDismiss() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            val replaced = mutableListOf<Int>()
            val controller = transferController(gateway, replaced = replaced)
            gateway.executeHandler = { throw CancellationException("commit cancelled") }
            controller.selectTransferAccount(otherAccount)

            assertFailsWith<CancellationException> { controller.confirmReplacement() }

            assertFalse(controller.submitting)
            assertTrue(controller.submitUnknown)
            assertTrue(controller.hasUnresolvedOperation)
            assertFalse(controller.canDismiss)
            val frozen = controller.retainedRequest
            assertNotNull(frozen)
            assertEquals(ImportRequestId("route-req-1"), frozen.identity.requestId)
            assertEquals(transferPreviewResult().preview, controller.preview)
            assertFalse(controller.canConfirm)
            assertTrue(controller.canRecheck)
            assertEquals(1, gateway.requestIdCalls)
            assertTrue(replaced.isEmpty())

            gateway.recheckHandler = {
                ImportRouteReplacementCommitResolution.MatchingReceipt(transferReceipt("route-req-1"))
            }
            controller.recheckReplacement()
            assertEquals(1, gateway.recheckCalls.size)
            assertSame(frozen, gateway.recheckCalls.single())
            assertFalse(controller.submitUnknown)
            assertTrue(controller.canDismiss)
            assertEquals(transferReceipt(), controller.receipt)
            assertEquals(listOf(1), replaced)
            assertEquals(1, gateway.requestIdCalls)
        }

    @Test
    fun confirmCancellationBeforeDispatchReleasesFreezeAndAllowsRetry() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            val replaced = mutableListOf<Int>()
            val store = DarkRouteReplacementFrozenOperationStore()
            val controller = transferController(gateway, replaced = replaced, operationStore = store)
            gateway.preDispatchHook = { throw CancellationException("cancelled before dispatch") }
            controller.selectTransferAccount(otherAccount)

            assertFailsWith<CancellationException> { controller.confirmReplacement() }

            assertFalse(controller.submitting)
            assertFalse(controller.submitUnknown)
            assertNull(controller.retainedRequest)
            assertNull(store.snapshot)
            assertTrue(controller.canDismiss)
            assertTrue(controller.canConfirm)
            assertEquals(DARK_ROUTE_REPLACEMENT_CANCELLED_MESSAGE, controller.commitMessage)
            assertEquals(1, gateway.requestIdCalls)
            assertTrue(gateway.executeCalls.isEmpty())
            assertTrue(replaced.isEmpty())

            gateway.preDispatchHook = null
            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.Completed(
                    ImportRouteReplacementResult.Replaced(transferReceipt(request.identity.requestId.value)),
                )
            }
            controller.confirmReplacement()
            assertEquals(transferReceipt("route-req-2"), controller.receipt)
            assertEquals(listOf(1), replaced)
            assertEquals(2, gateway.requestIdCalls)
        }

    @Test
    fun recheckOnDifferentLedgerDoesNotMutateItAndPreservesFrozenRequest() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            val replaced = mutableListOf<Int>()
            val store = DarkRouteReplacementFrozenOperationStore()
            val controller = transferController(gateway, replaced = replaced, operationStore = store)
            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.UnknownCommit(request, "结果未知")
            }
            controller.selectTransferAccount(otherAccount)
            controller.confirmReplacement()
            val frozen = controller.retainedRequest
            assertNotNull(frozen)
            val recheckCallsBefore = gateway.recheckCalls.size

            gateway.ledgerId = LedgerId("ledger-other")
            gateway.recheckHandler = {
                ImportRouteReplacementCommitResolution.MatchingReceipt(transferReceipt("route-req-1"))
            }
            controller.recheckReplacement()

            assertTrue(controller.submitUnknown)
            assertSame(frozen, controller.retainedRequest)
            assertFalse(controller.canDismiss)
            assertTrue(controller.canRecheck)
            assertEquals(RouteReplacementCheckOutcome.UNAVAILABLE, controller.checkOutcome)
            assertEquals(DARK_IMPORT_UNKNOWN_SAFETY_WARNING, controller.commitMessage)
            assertEquals(recheckCallsBefore, gateway.recheckCalls.size)
            assertTrue(replaced.isEmpty())
            assertNull(controller.receipt)
            assertEquals(1, gateway.requestIdCalls)
            assertNotNull(store.snapshot)

            // Back on the original ledger, the same frozen request resolves cleanly.
            gateway.ledgerId = ledgerId
            controller.recheckReplacement()
            assertFalse(controller.submitUnknown)
            assertTrue(controller.canDismiss)
            assertEquals(transferReceipt("route-req-1"), controller.receipt)
            assertEquals(listOf(1), replaced)
            assertNull(store.snapshot)
        }

    @Test
    fun frozenRecoveryUiIsReachableWithoutPreviewAndLinkedRefundShowsFrozenTarget() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            val transferReq =
                ImportRouteReplacementRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("route-frozen-transfer")),
                    candidateId = candidateId,
                    expectedContentHash = "content-hash-1",
                    expectedLatestRouteSequence = 1,
                    expectedCurrentVersionId = versionId,
                    target = ImportRouteReplacementTarget.CompleteOwnTransfer(observedAccount, otherAccount),
                    createdAt = createdAt,
                )
            val store =
                DarkRouteReplacementFrozenOperationStore(
                    DarkRouteReplacementFrozenOperationSnapshot(
                        request = transferReq,
                        transactionId = null,
                        preview = null,
                        previewGeneration = 3,
                    ),
                )
            val noPreview =
                DarkRouteReplacementController(
                    gateway = gateway,
                    operationStore = store,
                )
            assertTrue(noPreview.entryVisible)
            assertTrue(noPreview.frozenRecoveryVisible)
            assertTrue(noPreview.submitUnknown)
            assertNull(noPreview.preview)
            assertTrue(noPreview.canRecheck)
            assertFalse(noPreview.canDismiss)
            assertEquals("route-frozen-transfer", noPreview.frozenRequestIdText)
            assertTrue(noPreview.frozenTargetLines.any { it.contains(observedAccount.value) })
            assertEquals(RouteReplacementTargetDraft.Transfer(otherAccount), noPreview.targetDraft)

            // LinkedRefund frozen restore populates the original-expense target directly.
            val original = TransactionId("original-expense-1")
            val refundReq =
                ImportRouteReplacementRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("route-frozen-refund")),
                    candidateId = candidateId,
                    expectedContentHash = "content-hash-1",
                    expectedLatestRouteSequence = 1,
                    expectedCurrentVersionId = versionId,
                    target = ImportRouteReplacementTarget.LinkedRefund(original, observedAccount),
                    createdAt = createdAt,
                )
            val refundStore =
                DarkRouteReplacementFrozenOperationStore(
                    DarkRouteReplacementFrozenOperationSnapshot(
                        request = refundReq,
                        transactionId = transactionId,
                        preview = refundPreview(),
                        previewGeneration = 3,
                    ),
                )
            val refundController =
                DarkRouteReplacementController(
                    gateway = gateway,
                    operationStore = refundStore,
                )
            assertEquals(RouteReplacementTargetDraft.LinkedRefund(original), refundController.targetDraft)
            assertTrue(refundController.frozenTargetLines.any { it.contains(original.value) })
            assertTrue(refundController.refundCandidatesLoaded)
            assertTrue(refundController.canRecheck)
            assertTrue(refundController.entryVisible)
            assertFalse(refundController.canDismiss)
        }

    @Test
    fun unknownCommitBlocksDismissAndRestoresFrozenRequestThroughStore() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            val replaced = mutableListOf<Int>()
            val store = DarkRouteReplacementFrozenOperationStore()
            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.UnknownCommit(request, "结果未知")
            }
            val controller = transferController(gateway, replaced = replaced, operationStore = store)
            controller.selectTransferAccount(otherAccount)
            controller.confirmReplacement()

            val frozen = controller.retainedRequest
            assertNotNull(frozen)
            assertTrue(controller.submitUnknown)
            assertFalse(controller.canDismiss)
            assertTrue(controller.hasUnresolvedOperation)
            assertNotNull(store.snapshot)
            assertEquals(1, gateway.requestIdCalls)

            val restored =
                DarkRouteReplacementController(
                    gateway = gateway,
                    onReplaced = { replaced += 1 },
                    operationStore = store,
                )
            assertTrue(restored.submitUnknown)
            assertFalse(restored.canDismiss)
            assertTrue(restored.hasUnresolvedOperation)
            assertEquals(frozen, restored.retainedRequest)
            assertEquals(transactionId, restored.transactionId)
            assertTrue(restored.entryVisible)
            assertEquals(transferPreviewResult().preview, restored.preview)
            assertTrue(restored.canRecheck)
            assertFalse(restored.canConfirm)
            assertEquals(1, gateway.requestIdCalls)

            gateway.recheckHandler = {
                ImportRouteReplacementCommitResolution.MatchingReceipt(transferReceipt("route-req-1"))
            }
            restored.recheckReplacement()
            assertEquals(1, gateway.recheckCalls.size)
            assertSame(frozen, gateway.recheckCalls.single())
            assertEquals(1, gateway.requestIdCalls)
            assertFalse(restored.submitUnknown)
            assertTrue(restored.canDismiss)
            assertEquals(transferReceipt(), restored.receipt)
            assertEquals(listOf(1), replaced)
            assertNull(store.snapshot)
        }

    @Test
    fun runtimeGenerationMismatchIsStalePreviewBeforeDispatchAndPostDispatchStaysUnknown() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            gateway.currentGeneration = 1
            gateway.previewResult = transferPreviewResult(previewGeneration = 1)
            val controller = DarkRouteReplacementController(gateway)
            controller.loadPreview(transactionId)
            assertEquals(1, controller.previewGeneration)
            assertTrue(controller.entryVisible)

            gateway.currentGeneration = 2
            controller.selectTransferAccount(otherAccount)
            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.Completed(
                    ImportRouteReplacementResult.Replaced(transferReceipt(request.identity.requestId.value)),
                )
            }
            controller.confirmReplacement()

            // Pre-dispatch mismatch: proven zero-write stale preview, NOT permanent Unknown.
            assertFalse(controller.submitUnknown)
            assertNull(controller.retainedRequest)
            assertTrue(controller.stale)
            assertEquals(RouteReplacementNotice.GraphChanged, controller.notice)
            assertTrue(controller.canDismiss)
            assertFalse(controller.canConfirm)
            assertFalse(controller.canRecheck)
            assertEquals(1, gateway.requestIdCalls)
            assertTrue(gateway.executeCalls.isEmpty())
            assertEquals(listOf<Int?>(1), gateway.generationRejectedExecutions)
            assertNull(controller.commitDiagnostic)

            // A fresh preview on the current generation reloads and permits a new explicit confirm.
            gateway.previewResult = transferPreviewResult(previewGeneration = 2)
            controller.loadPreview(transactionId)
            assertFalse(controller.stale)
            assertNull(controller.notice)
            controller.selectTransferAccount(otherAccount)
            assertTrue(controller.canConfirm)
            controller.confirmReplacement()
            assertEquals(transferReceipt("route-req-2"), controller.receipt)
            assertEquals(1, gateway.executeCalls.size)

            // Post-dispatch generation change: write was already dispatched, so it stays Unknown.
            val postGateway = ScriptedRouteGateway()
            val replaced = mutableListOf<Int>()
            postGateway.currentGeneration = 1
            postGateway.previewResult = transferPreviewResult(previewGeneration = 1)
            val postController =
                DarkRouteReplacementController(postGateway, onReplaced = { replaced += 1 })
            postController.loadPreview(transactionId)
            postController.selectTransferAccount(otherAccount)
            postGateway.executeHandler = { request ->
                postGateway.currentGeneration = 2
                DarkRouteReplacementExecutionResult.Completed(
                    ImportRouteReplacementResult.Replaced(transferReceipt(request.identity.requestId.value)),
                )
            }
            postController.confirmReplacement()

            val frozen = postController.retainedRequest
            assertNotNull(frozen)
            assertTrue(postController.submitUnknown)
            assertFalse(postController.canDismiss)
            assertFalse(postController.canConfirm)
            assertTrue(postController.canRecheck)
            assertTrue(postController.entryVisible)
            assertEquals(DARK_IMPORT_UNKNOWN_SAFETY_WARNING, postController.commitMessage)
            assertEquals(DARK_IMPORT_GENERATION_CHANGED_MESSAGE, postController.commitDiagnostic)
            assertTrue(replaced.isEmpty())
            assertNull(postController.receipt)
            assertEquals(1, postGateway.requestIdCalls)
            assertEquals(1, postGateway.executeCalls.size)

            // Recheck on the SAME ledger identity works despite the old preview generation.
            postGateway.recheckHandler = {
                ImportRouteReplacementCommitResolution.MatchingReceipt(transferReceipt("route-req-1"))
            }
            postController.recheckReplacement()
            assertFalse(postController.submitUnknown)
            assertTrue(postController.canDismiss)
            assertEquals(transferReceipt("route-req-1"), postController.receipt)
            assertEquals(listOf(1), replaced)
            assertEquals(listOf(frozen), postGateway.recheckCalls)
            assertEquals(1, postGateway.requestIdCalls)

            // A preview read on generation 1 that lands after the runtime moved to generation 2 is
            // discarded as an invalid read rather than shown or used for a commit.
            val staleGateway = ScriptedRouteGateway()
            staleGateway.currentGeneration = 2
            staleGateway.previewResult = transferPreviewResult(previewGeneration = 1)
            val staleController = DarkRouteReplacementController(staleGateway)
            staleController.loadPreview(transactionId)
            assertFalse(staleController.entryVisible)
            val invalid = staleController.previewOutcome as DarkRouteReplacementPreviewResult.InvalidRead
            assertEquals(DARK_IMPORT_GENERATION_CHANGED_MESSAGE, invalid.message)
            assertFalse(staleController.canConfirm)
        }

    @Test
    fun recheckCancellationKeepsPendingFrozenRequest() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            val controller = transferController(gateway)
            gateway.executeHandler = { request ->
                DarkRouteReplacementExecutionResult.UnknownCommit(request, "结果未知")
            }
            controller.selectTransferAccount(otherAccount)
            controller.confirmReplacement()
            val frozen = controller.retainedRequest
            assertNotNull(frozen)
            gateway.recheckHandler = { throw CancellationException("recheck cancelled") }

            assertFailsWith<CancellationException> { controller.recheckReplacement() }

            assertTrue(controller.submitUnknown)
            assertSame(frozen, controller.retainedRequest)
            assertFalse(controller.rechecking)
            assertTrue(controller.canRecheck)
        }

    @Test
    fun busyCallbackTracksPreviewAndRecheckInFlight() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            val busy = mutableListOf<Boolean>()
            val controller = DarkRouteReplacementController(gateway, onBusyChange = { busy += it })
            gateway.previewResult = transferPreviewResult()
            val scope = CoroutineScope(Dispatchers.Unconfined)
            assertTrue(controller.loadPreview(transactionId, scope))
            assertTrue(busy.contains(true))
            assertFalse(busy.last())
            assertEquals(1, gateway.previewCalls.size)
            scope.cancel()
        }

    private class FakeRouteReplacementStatusReadPort(
        private val command: OccupiedImportCommand?,
    ) : ImportRouteReplacementCommitStatusReadPort {
        override fun find(
            ledgerId: LedgerId,
            requestId: ImportRequestId,
        ): OccupiedImportCommand? = command
    }

    private fun noopStateReadPort(): LedgerCurrentStateReadPort =
        object : LedgerCurrentStateReadPort {
            override fun loadCurrentRows(ledgerId: LedgerId): List<CurrentVersionRow> = emptyList()

            override fun findManualExpenseByRequest(
                ledgerId: LedgerId,
                requestId: RequestId,
            ): ManualExpenseCommitRecord? = null

            override fun findManualExpenseByReceipt(
                ledgerId: LedgerId,
                receipt: ConfirmedExpenseReceipt,
            ): ManualExpenseCommitRecord? = null

            override fun findManualIncomeByRequest(
                ledgerId: LedgerId,
                requestId: RequestId,
            ): ManualIncomeCommitRecord? = null

            override fun findManualIncomeByReceipt(
                ledgerId: LedgerId,
                receipt: ConfirmedIncomeReceipt,
            ): ManualIncomeCommitRecord? = null

            override fun findManualTransferByRequest(
                ledgerId: LedgerId,
                requestId: RequestId,
            ): ManualTransferCommitRecord? = null

            override fun findManualTransferByReceipt(
                ledgerId: LedgerId,
                receipt: ConfirmedTransferReceipt,
            ): ManualTransferCommitRecord? = null
        }

    private fun facadeWithRouteStatus(
        command: OccupiedImportCommand,
        facadeLedgerId: LedgerId = ledgerId,
    ): P503LedgerFacade {
        val catalog = (LedgerCatalog.create(accounts = emptyList(), categories = emptyList()) as DomainResult.Success).value
        val readPort = noopStateReadPort()
        val resolver = ResolveManualExpenseCommitStatus(readPort)
        val commitPort =
            ConfirmedManualExpenseCommitPort { _, _, _, _ ->
                ConfirmedManualExpenseResult.Rejected(DomainViolation.InvalidOrdinaryExpense)
            }
        val tracker = CommitOnceInvocationTracker(commitPort)
        val executeConfirmed =
            ExecuteConfirmedManualExpense(
                tracker,
                ConfirmedManualExpenseIdSource { error("unused id source") },
                ConfirmedExpenseTransactionFactory { _, _ -> error("unused transaction factory") },
            )
        val submission = ExecuteManualExpenseSubmission(ExecuteManualExpenseSave(executeConfirmed), tracker, resolver)
        return P503LedgerFacade(
            ledgerId = facadeLedgerId,
            currency = CurrencyUnit("CNY", 2),
            catalog = catalog,
            parseAmount = ParseManualExpenseAmount(),
            baseOptionsProvider = QueryManualExpenseOptions(facadeLedgerId, catalog),
            baseQueryCurrentState = QueryLedgerCurrentState(readPort, facadeLedgerId, catalog),
            resolveCommitStatus = resolver,
            submitExpense = submission,
            requestIdSource = ManualExpenseRequestIdSource { RequestId("request-route-test") },
            ledgerClock = LedgerClock { Instant.parse(createdAt) },
            baseSummarizeActivity = SummarizeLedgerActivity(catalog),
            resolveRouteReplacementCommitStatus =
                ResolveImportRouteReplacementCommitStatus(FakeRouteReplacementStatusReadPort(command)),
        )
    }

    private fun scopeFor(facade: P503LedgerFacade): LedgerLeaseScope {
        val owner =
            LedgerRuntimeOwner(
                openGeneration = { facade },
                closeGraph = {},
                facadeOf = { it },
            )
        owner.startup()
        return LedgerLeaseScope(owner)
    }

    @Test
    fun matchingRouteReplacementRecheckTriggersDeduplicatedGatewayWriteSuccess() =
        runBlocking<Unit> {
            val request =
                ImportRouteReplacementRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("route-req-1")),
                    candidateId = candidateId,
                    expectedContentHash = "content-hash-1",
                    expectedLatestRouteSequence = 1,
                    expectedCurrentVersionId = versionId,
                    target = ImportRouteReplacementTarget.CompleteOwnTransfer(observedAccount, otherAccount),
                    createdAt = createdAt,
                )
            val binding =
                ImportRouteReplacementCommitBinding(
                    commandKind = "route_replace",
                    scopeId = candidateId.value,
                    requestFingerprint = importRouteReplacementFingerprint(request),
                    candidateId = candidateId.value,
                    transactionId = transactionId.value,
                    createdTransactionId = transactionId.value,
                    expectedRouteSequence = 1,
                    expectedContentHash = request.expectedContentHash,
                    expectedCurrentVersionId = versionId.value,
                    resultKind = "accepted",
                    routeSequence = 2,
                    routeKind = IMPORT_ROUTE_REPLACEMENT_TRANSFER_ROUTE_KIND,
                    routeCategoryId = null,
                    routeFundingAccountId = null,
                    routeFromAccountId = observedAccount.value,
                    routeToAccountId = otherAccount.value,
                    routeOriginalTransactionId = null,
                    replacementVersionId = "version-replacement-1",
                )
            var writeSuccessCount = 0
            val gateway =
                LedgerLeaseDarkImportGateway(
                    leaseScope = scopeFor(facadeWithRouteStatus(OccupiedImportCommand(binding))),
                    onWriteSuccess = { writeSuccessCount += 1 },
                )

            val resolution = gateway.recheckRouteReplacementAt(request, expectedGeneration = 1)
            assertEquals(
                ImportRouteReplacementCommitResolution.MatchingReceipt(transferReceipt("route-req-1")),
                resolution,
            )
            assertEquals(1, writeSuccessCount)

            // The same frozen request rechecked again stays deduplicated.
            gateway.recheckRouteReplacementAt(request, expectedGeneration = 1)
            assertEquals(1, writeSuccessCount)

            // Recheck is ledger-identity based: an old previewGeneration on the SAME ledger still
            // resolves cleanly (and stays deduplicated).
            val sameLedgerOldGeneration = gateway.recheckRouteReplacementAt(request, expectedGeneration = 99)
            assertEquals(
                ImportRouteReplacementCommitResolution.MatchingReceipt(transferReceipt("route-req-1")),
                sameLedgerOldGeneration,
            )
            assertEquals(1, writeSuccessCount)

            // A DIFFERENT ledger loaded in the runtime is refused without touching it or firing writes.
            val otherLedgerGateway =
                LedgerLeaseDarkImportGateway(
                    leaseScope = scopeFor(facadeWithRouteStatus(OccupiedImportCommand(binding), LedgerId("ledger-other"))),
                    onWriteSuccess = { writeSuccessCount += 1 },
                )
            val wrongLedger = otherLedgerGateway.recheckRouteReplacementAt(request, expectedGeneration = 1)
            assertEquals(ImportRouteReplacementCommitResolution.Unavailable, wrongLedger)
            assertEquals(1, writeSuccessCount)
        }

    @Test
    fun routeReplacementNotificationKeyIsStructuredAndConcurrentDedupIsAtomic() =
        runBlocking<Unit> {
            // Structured key: delimiter-containing ids cannot collide.
            assertTrue(
                RouteReplacementNotificationKey(LedgerId("a:b"), ImportRequestId("c")) !=
                    RouteReplacementNotificationKey(LedgerId("a"), ImportRequestId("b:c")),
            )
            val request =
                ImportRouteReplacementRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("route-req-concurrent")),
                    candidateId = candidateId,
                    expectedContentHash = "content-hash-1",
                    expectedLatestRouteSequence = 1,
                    expectedCurrentVersionId = versionId,
                    target = ImportRouteReplacementTarget.CompleteOwnTransfer(observedAccount, otherAccount),
                    createdAt = createdAt,
                )
            val binding =
                ImportRouteReplacementCommitBinding(
                    commandKind = "route_replace",
                    scopeId = candidateId.value,
                    requestFingerprint = importRouteReplacementFingerprint(request),
                    candidateId = candidateId.value,
                    transactionId = transactionId.value,
                    createdTransactionId = transactionId.value,
                    expectedRouteSequence = 1,
                    expectedContentHash = request.expectedContentHash,
                    expectedCurrentVersionId = versionId.value,
                    resultKind = "accepted",
                    routeSequence = 2,
                    routeKind = IMPORT_ROUTE_REPLACEMENT_TRANSFER_ROUTE_KIND,
                    routeCategoryId = null,
                    routeFundingAccountId = null,
                    routeFromAccountId = observedAccount.value,
                    routeToAccountId = otherAccount.value,
                    routeOriginalTransactionId = null,
                    replacementVersionId = "version-replacement-1",
                )
            var writeSuccessCount = 0
            val gateway =
                LedgerLeaseDarkImportGateway(
                    leaseScope = scopeFor(facadeWithRouteStatus(OccupiedImportCommand(binding))),
                    onWriteSuccess = { writeSuccessCount += 1 },
                )
            val results =
                List(8) {
                    async(Dispatchers.Default) {
                        var resolution: ImportRouteReplacementCommitResolution =
                            ImportRouteReplacementCommitResolution.Unavailable
                        repeat(32) {
                            resolution = gateway.recheckRouteReplacementAt(request, expectedGeneration = 1)
                            if (resolution is ImportRouteReplacementCommitResolution.MatchingReceipt) return@async resolution
                            yield()
                        }
                        resolution
                    }
                }.map { it.await() }
            assertTrue(results.all { it is ImportRouteReplacementCommitResolution.MatchingReceipt })
            assertEquals(1, writeSuccessCount)
        }

    @Test
    fun gatewayDefaultsKeepOldImplementationsSourceCompatible() =
        runBlocking<Unit> {
            val gateway =
                object : DarkImportGateway {
                    override fun availableFormats(): List<com.unifiedledger.ui.shell.DarkImportFormatOption> = emptyList()

                    override fun subscribePickResults(listener: ((ImportFilePickResult) -> Unit)?): () -> Unit = {}

                    override fun launchFilePick(format: com.unifiedledger.application.ImportFormatId): Boolean = false

                    override suspend fun intakePickedFile(
                        format: com.unifiedledger.application.ImportFormatId,
                        file: PickedImportFile,
                    ): com.unifiedledger.ui.shell.DarkImportIntakeResult =
                        com.unifiedledger.ui.shell.DarkImportIntakeResult
                            .Unavailable("unused")

                    override suspend fun loadPendingCandidates(
                        sessionInputRef: String?,
                        afterCandidateId: String?,
                    ): com.unifiedledger.ui.shell.DarkImportPendingPageResult =
                        com.unifiedledger.ui.shell.DarkImportPendingPageResult
                            .Unavailable("unused")

                    override suspend fun confirmCandidate(
                        candidateId: ImportCandidateId,
                        decision: com.unifiedledger.ui.shell.DarkImportConfirmDecision,
                        existingRequest: com.unifiedledger.application.ImportCandidateConfirmRequest?,
                    ): com.unifiedledger.ui.shell.DarkImportConfirmResult =
                        com.unifiedledger.ui.shell.DarkImportConfirmResult
                            .Rejected("unused")

                    override suspend fun ignoreCandidate(
                        candidateId: ImportCandidateId,
                        item: com.unifiedledger.ui.shell.DarkImportCandidateItem,
                    ): com.unifiedledger.ui.shell.DarkImportIgnoreResult =
                        com.unifiedledger.ui.shell.DarkImportIgnoreResult
                            .Failed("unused")
                }
            assertFalse(gateway.sessionManagementAvailable)
            assertFalse(gateway.routeReplacementAvailable)
            assertNull(gateway.ledgerId)
            assertNull(gateway.currentTimeText())
            assertNull(gateway.nextImportSessionUndoRequestId())
            assertNull(gateway.nextRouteReplacementRequestId())
            assertTrue(gateway.loadImportSessions() is com.unifiedledger.ui.shell.DarkImportSessionsResult.Unavailable)
            assertTrue(gateway.previewRouteReplacement(transactionId) is DarkRouteReplacementPreviewResult.InvalidRead)
            assertEquals(
                ImportRouteReplacementCommitResolution.Unavailable,
                gateway.recheckRouteReplacement(
                    ImportRouteReplacementRequest(
                        identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-default")),
                        candidateId = candidateId,
                        expectedContentHash = "hash",
                        expectedLatestRouteSequence = 1,
                        expectedCurrentVersionId = versionId,
                        target = ImportRouteReplacementTarget.CompleteOwnTransfer(observedAccount, otherAccount),
                        createdAt = createdAt,
                    ),
                ),
            )
        }
}
