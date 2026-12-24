package com.unifiedledger.ui

import com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_REFUND_ROUTE_KIND
import com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_TRANSFER_ROUTE_KIND
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportRouteReplacementCommitResolution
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
import com.unifiedledger.application.ManualRefundCandidate
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.application.RouteReplacementDiagnostics
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.shell.DARK_ROUTE_REPLACEMENT_SAME_ACCOUNT_MESSAGE
import com.unifiedledger.ui.shell.DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE
import com.unifiedledger.ui.shell.DarkImportGateway
import com.unifiedledger.ui.shell.DarkRouteReplacementController
import com.unifiedledger.ui.shell.DarkRouteReplacementExecutionResult
import com.unifiedledger.ui.shell.DarkRouteReplacementPreviewResult
import com.unifiedledger.ui.shell.DarkRouteReplacementRefundCandidatesResult
import com.unifiedledger.ui.shell.FakeDarkImportGateway
import kotlinx.coroutines.CancellationException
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
    ): DarkRouteReplacementPreviewResult.Available =
        DarkRouteReplacementPreviewResult.Available(
            preview = preview,
            transferAccounts = accounts,
            transferAccountsUnavailable = unavailable,
        )

    private fun refundPreviewResult(preview: ImportRouteReplacementPreview = refundPreview()): DarkRouteReplacementPreviewResult.Available =
        DarkRouteReplacementPreviewResult.Available(
            preview = preview,
            transferAccounts = emptyList(),
            transferAccountsUnavailable = false,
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
        val requestIds = ArrayDeque(listOf("route-req-1", "route-req-2", "route-req-3"))
        var requestIdCalls = 0
        var createdAt: String? = this@DarkRouteReplacementControllerTest.createdAt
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
            val controller = refundController(gateway, replaced = replaced)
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

            controller.loadRefundCandidates()
            assertEquals(listOf(50 to 0), gateway.refundCalls)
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
    fun linkedRefundRejectsBlankDestinationAccount() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            val controller = refundController(gateway, previewResult = refundPreviewResult(refundPreview(destination = AccountId(""))))
            gateway.refundPages +=
                DarkRouteReplacementRefundCandidatesResult.Loaded(
                    candidates = listOf(refundCandidate("original-1")),
                    hasMore = false,
                )
            controller.loadRefundCandidates()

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
            val controller = refundController(gateway)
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

            controller.loadRefundCandidates()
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
    fun confirmCancellationRestoresSubmittingAndClearsFrozenRequest() =
        runBlocking<Unit> {
            val gateway = ScriptedRouteGateway()
            val replaced = mutableListOf<Int>()
            val controller = transferController(gateway, replaced = replaced)
            gateway.executeHandler = { throw CancellationException("commit cancelled") }
            controller.selectTransferAccount(otherAccount)

            assertFailsWith<CancellationException> { controller.confirmReplacement() }

            assertFalse(controller.submitting)
            assertFalse(controller.submitUnknown)
            assertNull(controller.retainedRequest)
            assertEquals(transferPreviewResult().preview, controller.preview)
            assertTrue(controller.canConfirm)
            assertTrue(replaced.isEmpty())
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
