package com.unifiedledger.ui

import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.ui.shell.DARK_VOID_SNAPSHOT_UNAVAILABLE_MESSAGE
import com.unifiedledger.ui.shell.DARK_VOID_UNKNOWN_COMMIT_MESSAGE
import com.unifiedledger.ui.shell.DarkAssetsResult
import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkLedgerPageResult
import com.unifiedledger.ui.shell.DarkLedgerReadGateway
import com.unifiedledger.ui.shell.DarkTransactionDetailResult
import com.unifiedledger.ui.shell.DarkTransactionVoidController
import com.unifiedledger.ui.shell.DarkVoidRequestSnapshotProvider
import com.unifiedledger.ui.shell.DarkVoidResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkTransactionVoidControllerTest {
    private val ledgerId = LedgerId("ledger-void-test")
    private val transactionId = TransactionId("tx-void-1")
    private val reason = VoidReason(VoidReasonCode.MIS_ENTERED, "写错了")

    private abstract class StubDarkLedgerReadGateway : DarkLedgerReadGateway {
        override suspend fun loadLedgerMonth(month: YearMonth?): DarkLedgerMonthResult = DarkLedgerMonthResult.Unavailable("unused")

        override suspend fun loadNextLedgerPage(
            month: YearMonth,
            cursor: LedgerCurrentStateReadPort.LedgerFlowCursor,
        ): DarkLedgerPageResult = DarkLedgerPageResult.Unavailable("unused")

        override suspend fun loadTransactionDetail(transactionId: TransactionId): DarkTransactionDetailResult = DarkTransactionDetailResult.Unavailable("unused")

        override suspend fun voidTransaction(
            transactionId: TransactionId,
            reason: VoidReason,
            requestId: RequestId,
        ): DarkVoidResult = DarkVoidResult.Rejected("unused")

        override suspend fun recheckVoid(
            requestId: RequestId,
            snapshot: TransactionVoidRequestSnapshot,
        ): DarkVoidResult = DarkVoidResult.Rejected("unused")

        override suspend fun loadAssets(): DarkAssetsResult = DarkAssetsResult.Unavailable("unused")
    }

    private class ThrowingVoidGateway(
        failure: Exception,
    ) : StubDarkLedgerReadGateway() {
        var voidFailure: Exception = failure
        var recheckFailure: Exception? = null
        var voidCalls = 0
        val recheckCalls = mutableListOf<Pair<RequestId, TransactionVoidRequestSnapshot>>()
        var recheckResult: DarkVoidResult = DarkVoidResult.Created

        override suspend fun voidTransaction(
            transactionId: TransactionId,
            reason: VoidReason,
            requestId: RequestId,
        ): DarkVoidResult {
            voidCalls += 1
            throw voidFailure
        }

        override suspend fun recheckVoid(
            requestId: RequestId,
            snapshot: TransactionVoidRequestSnapshot,
        ): DarkVoidResult {
            recheckCalls += requestId to snapshot
            recheckFailure?.let { throw it }
            return recheckResult
        }
    }

    private fun snapshotProvider(): DarkVoidRequestSnapshotProvider =
        DarkVoidRequestSnapshotProvider { transactionId, reason ->
            TransactionVoidRequestSnapshot(
                ledgerId = ledgerId,
                transactionId = transactionId,
                factKind = TransactionVoidFactKind.VOID,
                reason = reason,
            )
        }

    @Test
    fun voidExceptionRetainsRequestIdSnapshotAndRemainsRecheckable() =
        runBlocking {
            val gateway = ThrowingVoidGateway(IllegalStateException("commit transport lost"))
            val controller = DarkTransactionVoidController(gateway, snapshotProvider())
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val requestId = RequestId("req-void-1")

            assertTrue(controller.submit(transactionId, reason, { requestId }, scope))
            val expectedSnapshot =
                TransactionVoidRequestSnapshot(
                    ledgerId = ledgerId,
                    transactionId = transactionId,
                    factKind = TransactionVoidFactKind.VOID,
                    reason = reason,
                )
            assertEquals(requestId, controller.unknownRequestId)
            assertEquals(expectedSnapshot, controller.unknownSnapshot)
            assertEquals(DARK_VOID_UNKNOWN_COMMIT_MESSAGE, controller.voidMessage)
            assertFalse(controller.submitting)

            assertTrue(controller.recheck(scope))
            assertEquals(listOf(requestId to expectedSnapshot), gateway.recheckCalls)
            assertFalse(controller.rechecking)
            scope.cancel()
        }

    @Test
    fun submissionLifecycleReportsStartAndCompletionDirectly() =
        runBlocking {
            val gateway = ThrowingVoidGateway(IllegalStateException("commit transport lost"))
            val changes = mutableListOf<Boolean>()
            val controller =
                DarkTransactionVoidController(
                    gateway = gateway,
                    snapshotProvider = snapshotProvider(),
                    onSubmittingChange = { changes += it },
                )
            val scope = CoroutineScope(Dispatchers.Unconfined)

            assertTrue(controller.submit(transactionId, reason, { RequestId("req-void-lifecycle") }, scope))
            assertEquals(listOf(true, false), changes)
            assertFalse(controller.submitting)
            scope.cancel()
        }

    @Test
    fun voidCancellationPropagatesInsteadOfBecomingUnknownCommit() =
        runBlocking {
            val gateway = ThrowingVoidGateway(CancellationException("cancelled"))
            val controller = DarkTransactionVoidController(gateway, snapshotProvider())

            assertFailsWith<CancellationException> {
                controller.executeVoid(transactionId, reason, RequestId("req-cancel"))
            }
            assertNull(controller.unknownRequestId)
            assertNull(controller.unknownSnapshot)
            assertNull(controller.voidMessage)
        }

    @Test
    fun nullSnapshotProviderRefusesSubmissionWithoutUnknowableState() =
        runBlocking {
            val gateway = ThrowingVoidGateway(IllegalStateException("must not be called"))
            val provider =
                DarkVoidRequestSnapshotProvider { _, _ -> null }
            val controller = DarkTransactionVoidController(gateway, provider)
            val scope = CoroutineScope(Dispatchers.Unconfined)

            assertFalse(controller.submit(transactionId, reason, { RequestId("req-null-snapshot") }, scope))
            assertEquals(0, gateway.voidCalls)
            assertEquals(DARK_VOID_SNAPSHOT_UNAVAILABLE_MESSAGE, controller.voidMessage)
            assertFalse(controller.submitting)
            assertNull(controller.unknownRequestId)
            assertNull(controller.unknownSnapshot)
            assertFalse(controller.recheck(scope))
            scope.cancel()
        }

    @Test
    fun throwingSnapshotProviderRefusesSubmissionWithoutUnknowableState() =
        runBlocking {
            val gateway = ThrowingVoidGateway(IllegalStateException("must not be called"))
            val provider =
                DarkVoidRequestSnapshotProvider { _, _ -> error("snapshot provider failed") }
            val controller = DarkTransactionVoidController(gateway, provider)
            val scope = CoroutineScope(Dispatchers.Unconfined)

            assertFalse(controller.submit(transactionId, reason, { RequestId("req-throw-snapshot") }, scope))
            assertEquals(0, gateway.voidCalls)
            assertEquals(DARK_VOID_SNAPSHOT_UNAVAILABLE_MESSAGE, controller.voidMessage)
            assertFalse(controller.submitting)
            assertNull(controller.unknownRequestId)
            assertNull(controller.unknownSnapshot)
            scope.cancel()
        }

    @Test
    fun cancellationDuringSubmitRestoresSubmittingSoButtonIsUsableAgain() =
        runBlocking {
            val gateway = ThrowingVoidGateway(CancellationException("cancelled submit"))
            val controller = DarkTransactionVoidController(gateway, snapshotProvider())
            val scope = CoroutineScope(Dispatchers.Unconfined)

            assertTrue(controller.submit(transactionId, reason, { RequestId("req-cancel-submit") }, scope))
            assertFalse(controller.submitting)
            assertNull(controller.unknownRequestId)
            assertTrue(controller.submit(transactionId, reason, { RequestId("req-cancel-submit-2") }, scope))
            assertFalse(controller.submitting)
            scope.cancel()
        }

    @Test
    fun cancellationDuringRecheckRestoresRecheckingSoButtonIsUsableAgain() =
        runBlocking {
            val gateway = ThrowingVoidGateway(IllegalStateException("commit transport lost"))
            val controller = DarkTransactionVoidController(gateway, snapshotProvider())
            val scope = CoroutineScope(Dispatchers.Unconfined)

            assertTrue(controller.submit(transactionId, reason, { RequestId("req-void-recheck") }, scope))
            assertTrue(controller.unknownRequestId != null)
            gateway.recheckFailure = CancellationException("cancelled recheck")
            assertTrue(controller.recheck(scope))
            assertFalse(controller.rechecking)
            assertTrue(controller.unknownRequestId != null)
            assertTrue(controller.unknownSnapshot != null)
            gateway.recheckFailure = null
            assertTrue(controller.recheck(scope))
            assertFalse(controller.rechecking)
            scope.cancel()
        }
}
