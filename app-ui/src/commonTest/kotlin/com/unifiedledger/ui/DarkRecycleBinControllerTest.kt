package com.unifiedledger.ui

import com.unifiedledger.application.CreationEntry
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.RecycleBinResult
import com.unifiedledger.application.RecycleBinRow
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.application.VoidedTransactionRow
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.P705FailureCode
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.ui.shell.DARK_RESTORE_SNAPSHOT_UNAVAILABLE_MESSAGE
import com.unifiedledger.ui.shell.DARK_VOID_RECHECK_ABSENT_MESSAGE
import com.unifiedledger.ui.shell.DARK_VOID_UNKNOWN_COMMIT_MESSAGE
import com.unifiedledger.ui.shell.DarkAssetsResult
import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkLedgerPageResult
import com.unifiedledger.ui.shell.DarkLedgerReadGateway
import com.unifiedledger.ui.shell.DarkRecycleBinResult
import com.unifiedledger.ui.shell.DarkTransactionDetailResult
import com.unifiedledger.ui.shell.DarkTransactionRestoreController
import com.unifiedledger.ui.shell.DarkUnresolvedOperationHolder
import com.unifiedledger.ui.shell.DarkVoidResult
import com.unifiedledger.ui.shell.darkRecycleBinItem
import com.unifiedledger.ui.shell.darkRecycleBinRestoreAllowed
import com.unifiedledger.ui.shell.darkRecycleBinResultFrom
import com.unifiedledger.ui.shell.darkRecycleBinToggleTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkRecycleBinControllerTest {
    private val ledgerId = LedgerId("ledger-recycle-test")
    private val transactionId = TransactionId("tx-bin-1")
    private val cny = CurrencyUnit("CNY", 2)
    private val reason = VoidReason(VoidReasonCode.MIS_ENTERED, "写错了")

    private class FakeRecycleGateway(
        private val ledgerIdValue: LedgerId,
    ) : DarkLedgerReadGateway {
        var snapshotAvailable = true
        var restoreFailure: Exception? = null
        var restoreResult: DarkVoidResult = DarkVoidResult.Created
        var recheckResult: DarkVoidResult = DarkVoidResult.Created
        val restored = mutableListOf<Triple<TransactionId, VoidReason, RequestId>>()
        val restoreSnapshots = mutableListOf<TransactionVoidRequestSnapshot?>()
        val rechecks = mutableListOf<Pair<RequestId, TransactionVoidRequestSnapshot>>()

        override val ledgerId: LedgerId
            get() = ledgerIdValue

        override val recycleBinAvailable: Boolean
            get() = true

        override val restoreAvailable: Boolean
            get() = true

        override fun requestRestoreSnapshot(
            transactionId: TransactionId,
            reason: VoidReason,
        ): TransactionVoidRequestSnapshot? =
            if (!snapshotAvailable) {
                null
            } else {
                TransactionVoidRequestSnapshot(
                    ledgerId = ledgerIdValue,
                    transactionId = transactionId,
                    factKind = TransactionVoidFactKind.RESTORE,
                    reason = reason,
                )
            }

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
        ): DarkVoidResult {
            rechecks += requestId to snapshot
            return recheckResult
        }

        override suspend fun loadAssets(): DarkAssetsResult = DarkAssetsResult.Unavailable("unused")

        override suspend fun restoreTransaction(
            transactionId: TransactionId,
            reason: VoidReason,
            requestId: RequestId,
        ): DarkVoidResult = restoreTransaction(transactionId, reason, requestId, null)

        override suspend fun restoreTransaction(
            transactionId: TransactionId,
            reason: VoidReason,
            requestId: RequestId,
            preResolvedSnapshot: TransactionVoidRequestSnapshot?,
        ): DarkVoidResult {
            restored += Triple(transactionId, reason, requestId)
            restoreSnapshots += preResolvedSnapshot
            restoreFailure?.let { throw it }
            return restoreResult
        }
    }

    private fun recycleRow(
        id: String,
        restoreRejectionCode: P705FailureCode?,
    ): RecycleBinRow {
        val occurredAt = Instant.parse("2026-12-10T02:00:00Z")
        val voided =
            VoidedTransactionRow(
                transactionId = TransactionId(id),
                currentVersionId = TransactionVersionId("v-$id"),
                kind = TransactionKind.EXPENSE,
                occurredAt = occurredAt,
                statisticsAt = occurredAt,
                note = null,
                postings =
                    listOf(
                        Posting(
                            id = PostingId("p-exp-$id"),
                            accountId = com.unifiedledger.domain.AccountId("a-exp"),
                            amount = Money.ofMinor(1_234L, cny),
                        ),
                        Posting(
                            id = PostingId("p-fund-$id"),
                            accountId = com.unifiedledger.domain.AccountId("a-bank"),
                            amount = Money.ofMinor(-1_234L, cny),
                        ),
                    ),
                voidFactKind = TransactionVoidFactKind.VOID,
                voidReason = reason,
                voidedAt = Instant.parse("2026-12-11T02:00:00Z"),
            )
        return RecycleBinRow(
            voided = voided,
            creationEntry = CreationEntry.MANUAL_CREATED,
            dependencies = emptyList(),
            hasEffectiveRefundLink = false,
            restoreRejectionCode = restoreRejectionCode,
        )
    }

    @Test
    fun emptySuccessIsLoadedWhileReadFailureIsUnavailable() {
        val loaded =
            assertIs<DarkRecycleBinResult.Loaded>(
                darkRecycleBinResultFrom(RecycleBinResult.Success(emptyList())),
            )
        assertTrue(loaded.items.isEmpty())

        val invalid =
            assertIs<DarkRecycleBinResult.Unavailable>(
                darkRecycleBinResultFrom(RecycleBinResult.InvalidState),
            )
        assertEquals("回收站数据不一致，无法展示。", invalid.message)

        val unavailable =
            assertIs<DarkRecycleBinResult.Unavailable>(
                darkRecycleBinResultFrom(RecycleBinResult.Unavailable),
            )
        assertEquals("无法读取回收站（本地数据库不可用）。", unavailable.message)
    }

    @Test
    fun inadmissibleRowBlocksRestoreAndAdmissibleRowAllowsItOnlyWhenWired() {
        val admissible = darkRecycleBinItem(recycleRow(id = "tx-ok", restoreRejectionCode = null))
        assertTrue(admissible.restoreAdmissible)
        assertEquals("可恢复", admissible.restoreStatusText)
        assertTrue(darkRecycleBinRestoreAllowed(admissible, restoreAvailable = true))
        assertFalse(darkRecycleBinRestoreAllowed(admissible, restoreAvailable = false))
        assertEquals("支出", admissible.kindLabel)
        assertEquals("12.34 CNY", admissible.amountText)
        assertTrue(admissible.title.contains("tx-ok"))
        assertTrue(admissible.reasonText.contains("录入错误"))
        assertTrue(admissible.voidedAtText.contains("2026-12-11 10:00"))

        val blocked =
            darkRecycleBinItem(
                recycleRow(
                    id = "tx-blocked",
                    restoreRejectionCode = P705FailureCode.P705_KIND_NOT_SUPPORTED,
                ),
            )
        assertFalse(blocked.restoreAdmissible)
        assertTrue(blocked.restoreStatusText.startsWith("不可恢复："))
        assertFalse(darkRecycleBinRestoreAllowed(blocked, restoreAvailable = true))
        assertFalse(darkRecycleBinRestoreAllowed(blocked, restoreAvailable = false))
    }

    @Test
    fun restoreExceptionRetainsRestoreSnapshotAndManualRecheckResolves() =
        runBlocking {
            val gateway = FakeRecycleGateway(ledgerId)
            gateway.restoreFailure = IllegalStateException("restore transport lost")
            val controller = DarkTransactionRestoreController(gateway)
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val requestId = RequestId("req-restore-1")

            assertTrue(controller.submit(transactionId, reason, { requestId }, scope))
            val expectedSnapshot =
                TransactionVoidRequestSnapshot(
                    ledgerId = ledgerId,
                    transactionId = transactionId,
                    factKind = TransactionVoidFactKind.RESTORE,
                    reason = reason,
                )
            assertEquals(requestId, controller.unknownRequestId)
            assertEquals(expectedSnapshot, controller.unknownSnapshot)
            assertSame(controller.unknownSnapshot, gateway.restoreSnapshots.single())
            assertEquals(TransactionVoidFactKind.RESTORE, controller.unknownSnapshot?.factKind)
            assertEquals(DARK_VOID_UNKNOWN_COMMIT_MESSAGE, controller.restoreMessage)
            assertFalse(controller.submitting)
            assertEquals(listOf(Triple(transactionId, reason, requestId)), gateway.restored)

            gateway.recheckResult =
                DarkVoidResult.UnknownCommit(DARK_VOID_RECHECK_ABSENT_MESSAGE, requestId, expectedSnapshot)
            assertTrue(controller.recheck(scope))
            assertEquals(listOf(requestId to expectedSnapshot), gateway.rechecks)
            assertEquals(expectedSnapshot, controller.unknownSnapshot)
            assertEquals(DARK_VOID_RECHECK_ABSENT_MESSAGE, controller.restoreMessage)
            assertFalse(controller.rechecking)

            gateway.recheckResult = DarkVoidResult.Created
            var restoreSuccesses = 0
            assertTrue(controller.recheck(scope) { restoreSuccesses += 1 })
            assertEquals(1, restoreSuccesses)
            assertNull(controller.unknownRequestId)
            assertNull(controller.unknownSnapshot)
            assertNull(controller.restoreMessage)
            assertEquals(listOf(requestId, requestId), gateway.rechecks.map { it.first })
            assertEquals(listOf(expectedSnapshot, expectedSnapshot), gateway.rechecks.map { it.second })
            scope.cancel()
        }

    @Test
    fun missingRestoreSnapshotRefusesSubmissionWithoutUnknowableState() =
        runBlocking {
            val gateway = FakeRecycleGateway(ledgerId)
            gateway.snapshotAvailable = false
            val controller = DarkTransactionRestoreController(gateway)
            val scope = CoroutineScope(Dispatchers.Unconfined)

            assertFalse(controller.submit(transactionId, reason, { RequestId("req-no-snapshot") }, scope))
            assertTrue(gateway.restored.isEmpty())
            assertEquals(DARK_RESTORE_SNAPSHOT_UNAVAILABLE_MESSAGE, controller.restoreMessage)
            assertFalse(controller.submitting)
            assertNull(controller.unknownRequestId)
            assertNull(controller.unknownSnapshot)
            assertFalse(controller.recheck(scope))
            scope.cancel()
        }

    @Test
    fun restoreUnknownCommitKeepsFrozenRequestIdAndSnapshotForManualRecheck() =
        runBlocking {
            val gateway = FakeRecycleGateway(ledgerId)
            val frozenSnapshot =
                TransactionVoidRequestSnapshot(
                    ledgerId = ledgerId,
                    transactionId = transactionId,
                    factKind = TransactionVoidFactKind.RESTORE,
                    reason = reason,
                )
            val otherSnapshot =
                TransactionVoidRequestSnapshot(
                    ledgerId = ledgerId,
                    transactionId = TransactionId("tx-other"),
                    factKind = TransactionVoidFactKind.RESTORE,
                    reason = reason,
                )
            gateway.restoreResult =
                DarkVoidResult.UnknownCommit(
                    message = "result lost",
                    requestId = RequestId("req-from-gateway"),
                    snapshot = otherSnapshot,
                )
            val controller = DarkTransactionRestoreController(gateway)

            controller.executeRestore(
                transactionId = transactionId,
                reason = reason,
                requestId = RequestId("req-frozen"),
                preResolvedSnapshot = frozenSnapshot,
            )
            assertEquals(RequestId("req-frozen"), controller.unknownRequestId)
            assertSame(frozenSnapshot, controller.unknownSnapshot)
            assertSame(frozenSnapshot, gateway.restoreSnapshots.single())
            assertEquals("result lost", controller.restoreMessage)
        }

    @Test
    fun unresolvedRestoreSurvivesReopenViaHolderAndBlocksDuplicateSubmit() =
        runBlocking {
            val holder = DarkUnresolvedOperationHolder()
            val gateway = FakeRecycleGateway(ledgerId)
            gateway.restoreFailure = IllegalStateException("restore transport lost")
            val first =
                DarkTransactionRestoreController(
                    gateway = gateway,
                    onUnknownRetained = { requestId, snapshot -> holder.putRestore(requestId, snapshot) },
                    onUnknownCleared = { _, snapshot -> holder.removeRestore(snapshot) },
                )
            val scope = CoroutineScope(Dispatchers.Unconfined)
            val requestId = RequestId("req-hoisted")
            assertTrue(first.submit(transactionId, reason, { requestId }, scope))
            val pending = assertNotNull(holder.pendingRestore(ledgerId, transactionId))
            assertEquals(requestId, pending.requestId)
            assertNull(holder.pendingRestore(LedgerId("other-ledger"), transactionId))
            assertNull(holder.pendingRestore(null, transactionId))
            assertNull(holder.pendingRestore(ledgerId, TransactionId("other-tx")))
            assertNull(holder.firstPendingRestore(null))

            val reopened =
                DarkTransactionRestoreController(
                    gateway = gateway,
                    onUnknownRetained = { id, snapshot -> holder.putRestore(id, snapshot) },
                    onUnknownCleared = { _, snapshot -> holder.removeRestore(snapshot) },
                )
            holder.firstPendingRestore(ledgerId)?.let { reopened.seedUnknown(it.requestId, it.snapshot) }
            assertEquals(requestId, reopened.unknownRequestId)
            assertEquals(pending.snapshot, reopened.unknownSnapshot)
            assertFalse(reopened.submit(transactionId, reason, { RequestId("req-duplicate") }, scope))
            assertEquals(1, gateway.restored.size)

            gateway.recheckResult = DarkVoidResult.Created
            reopened.executeRecheck(requestId, pending.snapshot)
            assertNull(reopened.unknownRequestId)
            assertNull(holder.pendingRestore(ledgerId, transactionId))
            scope.cancel()
        }

    @Test
    fun lockedRestoreToggleCannotSwitchRows() {
        assertEquals("tx-a", darkRecycleBinToggleTarget(currentExpandedId = "tx-a", targetId = "tx-b", locked = true))
        assertEquals("tx-a", darkRecycleBinToggleTarget(currentExpandedId = "tx-a", targetId = "tx-a", locked = true))
        assertEquals("tx-b", darkRecycleBinToggleTarget(currentExpandedId = "tx-a", targetId = "tx-b", locked = false))
        assertNull(darkRecycleBinToggleTarget(currentExpandedId = "tx-a", targetId = "tx-a", locked = false))
    }

    @Test
    fun restoreSubmissionLifecycleReportsStartAndCompletionDirectly() =
        runBlocking {
            val gateway = FakeRecycleGateway(ledgerId)
            val changes = mutableListOf<Boolean>()
            val controller =
                DarkTransactionRestoreController(
                    gateway = gateway,
                    onSubmittingChange = { changes += it },
                )
            val scope = CoroutineScope(Dispatchers.Unconfined)

            assertTrue(controller.submit(transactionId, reason, { RequestId("req-restore-lifecycle") }, scope))
            assertEquals(listOf(true, false), changes)
            assertFalse(controller.submitting)
            scope.cancel()
        }
}
