package com.unifiedledger.ui

import com.unifiedledger.application.ConfirmationId
import com.unifiedledger.application.ENTRY_NOTE_MAX_CODE_POINTS
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ExplicitlyConfirmedTransactionCorrection
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionCorrectionCommitResolution
import com.unifiedledger.application.TransactionCorrectionReceipt
import com.unifiedledger.application.TransactionCorrectionRequestSnapshot
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.ui.shell.DARK_EDIT_STALE_VERSION_MESSAGE
import com.unifiedledger.ui.shell.DARK_EDIT_UNKNOWN_COMMIT_MESSAGE
import com.unifiedledger.ui.shell.DARK_VOID_IDENTITY_CONFLICT_MESSAGE
import com.unifiedledger.ui.shell.DARK_VOID_RECHECK_ABSENT_MESSAGE
import com.unifiedledger.ui.shell.DARK_VOID_RECHECK_UNAVAILABLE_MESSAGE
import com.unifiedledger.ui.shell.DarkAssetsResult
import com.unifiedledger.ui.shell.DarkCorrectionResult
import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkLedgerPageResult
import com.unifiedledger.ui.shell.DarkLedgerReadGateway
import com.unifiedledger.ui.shell.DarkTransactionDetailResult
import com.unifiedledger.ui.shell.DarkTransactionEditController
import com.unifiedledger.ui.shell.DarkUnresolvedOperationHolder
import com.unifiedledger.ui.shell.DarkVoidResult
import com.unifiedledger.ui.shell.darkCorrectionRequest
import com.unifiedledger.ui.shell.darkCorrectionResultFromResolution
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkTransactionEditControllerTest {
    private val ledgerId = LedgerId("ledger-edit-test")
    private val transactionId = TransactionId("tx-edit-1")
    private val cny = CurrencyUnit("CNY", 2)
    private val categoryId = CategoryId("c-food")
    private val otherCategoryId = CategoryId("c-transport")
    private val accountId = AccountId("a-bank")
    private val otherAccountId = AccountId("a-cash")
    private val currentVersionId = TransactionVersionId("v-2")
    private val statisticsAt = Instant.parse("2026-12-10T02:00:00Z")

    private fun editOrigin(): TransactionEditOrigin =
        TransactionEditOrigin(
            transactionId = transactionId,
            currentVersionId = currentVersionId,
            note = "午饭",
            statisticsAt = statisticsAt,
            amountText = "12.34",
            categoryId = categoryId,
            fundingAccountId = accountId,
            currency = cny,
        )

    private fun noteRequest(
        requestId: RequestId = RequestId("req-note-1"),
        note: String = "新备注",
    ): ExplicitlyConfirmedTransactionCorrection =
        assertNotNull(
            darkCorrectionRequest(
                ledgerId = ledgerId,
                requestId = requestId,
                origin = editOrigin(),
                amountText = "12.34",
                categoryId = categoryId,
                fundingAccountId = accountId,
                note = note,
            ),
        )

    private class FakeEditGateway(
        private val ledgerIdValue: LedgerId,
    ) : DarkLedgerReadGateway {
        var correctFailure: Exception? = null
        var correctResult: DarkCorrectionResult = DarkCorrectionResult.Created
        val corrected = mutableListOf<ExplicitlyConfirmedTransactionCorrection>()
        var recheckResult: DarkCorrectionResult = DarkCorrectionResult.Created
        val rechecks = mutableListOf<Pair<RequestId, TransactionCorrectionRequestSnapshot>>()

        override val ledgerId: LedgerId
            get() = ledgerIdValue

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

        override suspend fun correctTransaction(request: ExplicitlyConfirmedTransactionCorrection): DarkCorrectionResult {
            corrected += request
            correctFailure?.let { throw it }
            return correctResult
        }

        override suspend fun recheckCorrection(
            requestId: RequestId,
            snapshot: TransactionCorrectionRequestSnapshot,
        ): DarkCorrectionResult {
            rechecks += requestId to snapshot
            return recheckResult
        }
    }

    @Test
    fun noteOnlyAndFullOrdinaryEditsBuildAndSubmitSuccessfully() =
        runBlocking {
            val origin = editOrigin()
            val noteOnly =
                assertNotNull(
                    darkCorrectionRequest(
                        ledgerId = ledgerId,
                        requestId = RequestId("req-note"),
                        origin = origin,
                        amountText = origin.amountText,
                        categoryId = origin.categoryId,
                        fundingAccountId = origin.fundingAccountId,
                        note = "新备注",
                    ),
                )
            assertEquals(transactionId, noteOnly.transactionId)
            assertEquals(currentVersionId, noteOnly.expectedCurrentVersionId)
            assertEquals(Money.ofMinor(1_234L, cny), noteOnly.amount)
            assertEquals(categoryId, noteOnly.categoryId)
            assertEquals(accountId, noteOnly.fundingAccountId)
            assertEquals("新备注", noteOnly.note)
            assertEquals(statisticsAt, noteOnly.statisticsAt)
            assertEquals(ExplicitManualSave, noteOnly.confirmation)

            val full =
                assertNotNull(
                    darkCorrectionRequest(
                        ledgerId = ledgerId,
                        requestId = RequestId("req-full"),
                        origin = origin,
                        amountText = "56.78",
                        categoryId = otherCategoryId,
                        fundingAccountId = otherAccountId,
                        note = "",
                    ),
                )
            assertEquals(Money.ofMinor(5_678L, cny), full.amount)
            assertEquals(otherCategoryId, full.categoryId)
            assertEquals(otherAccountId, full.fundingAccountId)
            assertNull(full.note)
            assertEquals(statisticsAt, full.statisticsAt)

            val lenient =
                assertNotNull(
                    darkCorrectionRequest(
                        ledgerId = ledgerId,
                        requestId = RequestId("req-lenient"),
                        origin = origin,
                        amountText = "12.3",
                        categoryId = categoryId,
                        fundingAccountId = accountId,
                        note = "",
                    ),
                )
            assertEquals(Money.ofMinor(1_230L, cny), lenient.amount)

            assertNull(
                darkCorrectionRequest(
                    ledgerId = ledgerId,
                    requestId = RequestId("req-bad-amount"),
                    origin = origin,
                    amountText = "12.345",
                    categoryId = categoryId,
                    fundingAccountId = accountId,
                    note = "",
                ),
            )
            assertNull(
                darkCorrectionRequest(
                    ledgerId = ledgerId,
                    requestId = RequestId("req-zero"),
                    origin = origin,
                    amountText = "0.00",
                    categoryId = categoryId,
                    fundingAccountId = accountId,
                    note = "",
                ),
            )
            assertNull(
                darkCorrectionRequest(
                    ledgerId = ledgerId,
                    requestId = RequestId("req-long-note"),
                    origin = origin,
                    amountText = "12.34",
                    categoryId = categoryId,
                    fundingAccountId = accountId,
                    note = "a".repeat(ENTRY_NOTE_MAX_CODE_POINTS + 1),
                ),
            )

            val gateway = FakeEditGateway(ledgerId)
            val controller = DarkTransactionEditController(gateway)
            val scope = CoroutineScope(Dispatchers.Unconfined)
            var successes = 0
            assertTrue(controller.submit(noteOnly, scope) { successes += 1 })
            assertEquals(listOf(noteOnly), gateway.corrected)
            assertEquals(1, successes)
            assertFalse(controller.submitting)
            assertNull(controller.editMessage)
            assertNull(controller.unknownRequestId)

            assertTrue(controller.submit(full, scope) { successes += 1 })
            assertEquals(listOf(noteOnly, full), gateway.corrected)
            assertEquals(2, successes)
            scope.cancel()
        }

    @Test
    fun staleCurrentVersionStaysDistinctFromRejected() =
        runBlocking {
            val gateway = FakeEditGateway(ledgerId)
            val controller = DarkTransactionEditController(gateway)
            val request = noteRequest()

            gateway.correctResult = DarkCorrectionResult.StaleCurrentVersion(DARK_EDIT_STALE_VERSION_MESSAGE)
            controller.executeCorrection(request)
            assertTrue(controller.staleVersion)
            assertEquals(DARK_EDIT_STALE_VERSION_MESSAGE, controller.editMessage)
            assertNull(controller.unknownRequestId)
            assertNull(controller.unknownSnapshot)
            assertFalse(controller.submitting)

            gateway.correctResult = DarkCorrectionResult.Rejected("无法更正：字段不可用")
            controller.executeCorrection(request.copy(requestId = RequestId("req-rejected")))
            assertFalse(controller.staleVersion)
            assertEquals("无法更正：字段不可用", controller.editMessage)
        }

    @Test
    fun exceptionRetainsRequestAndSnapshotAndRecheckResolvesCreatedConflictAndAbsent() =
        runBlocking {
            val gateway = FakeEditGateway(ledgerId)
            val controller = DarkTransactionEditController(gateway)
            val request = noteRequest()
            val snapshot = request.toRequestSnapshot()

            gateway.correctFailure = IllegalStateException("commit transport lost")
            controller.executeCorrection(request)
            assertEquals(request.requestId, controller.unknownRequestId)
            assertEquals(snapshot, controller.unknownSnapshot)
            assertEquals(DARK_EDIT_UNKNOWN_COMMIT_MESSAGE, controller.editMessage)
            assertFalse(controller.submitting)
            assertEquals(listOf(request), gateway.corrected)

            gateway.recheckResult = DarkCorrectionResult.Created
            var successes = 0
            controller.executeRecheck(request.requestId, snapshot) { successes += 1 }
            assertEquals(1, successes)
            assertNull(controller.unknownRequestId)
            assertNull(controller.unknownSnapshot)
            assertNull(controller.editMessage)
            assertEquals(listOf(request.requestId to snapshot), gateway.rechecks)
            assertEquals(1, gateway.corrected.size)

            controller.executeCorrection(request)
            assertNotNull(controller.unknownRequestId)
            gateway.recheckResult = DarkCorrectionResult.Rejected(DARK_VOID_IDENTITY_CONFLICT_MESSAGE)
            controller.executeRecheck(request.requestId, snapshot)
            assertNull(controller.unknownRequestId)
            assertNull(controller.unknownSnapshot)
            assertEquals(DARK_VOID_IDENTITY_CONFLICT_MESSAGE, controller.editMessage)

            controller.executeCorrection(request)
            assertNotNull(controller.unknownRequestId)
            gateway.recheckResult =
                DarkCorrectionResult.UnknownCommit(DARK_VOID_RECHECK_ABSENT_MESSAGE, request.requestId, snapshot)
            controller.executeRecheck(request.requestId, snapshot)
            assertEquals(request.requestId, controller.unknownRequestId)
            assertEquals(snapshot, controller.unknownSnapshot)
            assertEquals(DARK_VOID_RECHECK_ABSENT_MESSAGE, controller.editMessage)
            assertFalse(controller.rechecking)
        }

    @Test
    fun recheckResolutionMapsCreatedSnapshotConflictAbsentAndUnavailable() {
        val request = noteRequest()
        val snapshot = request.toRequestSnapshot()
        val receipt =
            TransactionCorrectionReceipt(
                confirmationId = ConfirmationId("conf-edit"),
                transactionId = transactionId,
                versionId = TransactionVersionId("v-3"),
                expectedCurrentVersionId = currentVersionId,
            )
        assertEquals(
            DarkCorrectionResult.Created,
            darkCorrectionResultFromResolution(
                requestId = request.requestId,
                snapshot = snapshot,
                resolution = TransactionCorrectionCommitResolution.MatchingReceipt(receipt),
            ),
        )
        assertEquals(
            DarkCorrectionResult.Rejected(DARK_VOID_IDENTITY_CONFLICT_MESSAGE),
            darkCorrectionResultFromResolution(
                requestId = request.requestId,
                snapshot = snapshot,
                resolution = TransactionCorrectionCommitResolution.SnapshotConflict,
            ),
        )
        assertEquals(
            DarkCorrectionResult.UnknownCommit(DARK_VOID_RECHECK_ABSENT_MESSAGE, request.requestId, snapshot),
            darkCorrectionResultFromResolution(
                requestId = request.requestId,
                snapshot = snapshot,
                resolution = TransactionCorrectionCommitResolution.Absent,
            ),
        )
        assertEquals(
            DarkCorrectionResult.UnknownCommit(DARK_VOID_RECHECK_UNAVAILABLE_MESSAGE, request.requestId, snapshot),
            darkCorrectionResultFromResolution(
                requestId = request.requestId,
                snapshot = snapshot,
                resolution = TransactionCorrectionCommitResolution.Unavailable,
            ),
        )
    }

    @Test
    fun correctionCancellationPropagatesInsteadOfBecomingUnknownCommit() =
        runBlocking {
            val gateway = FakeEditGateway(ledgerId)
            gateway.correctFailure = CancellationException("cancelled")
            val controller = DarkTransactionEditController(gateway)

            assertFailsWith<CancellationException> {
                controller.executeCorrection(noteRequest())
            }
            assertNull(controller.unknownRequestId)
            assertNull(controller.unknownSnapshot)
            assertNull(controller.editMessage)
            assertFalse(controller.submitting)
        }

    @Test
    fun unresolvedEditSurvivesSheetReopenViaHolderAndBlocksDuplicateSubmit() =
        runBlocking {
            val holder = DarkUnresolvedOperationHolder()
            val gateway = FakeEditGateway(ledgerId)
            gateway.correctFailure = IllegalStateException("commit transport lost")
            val request = noteRequest()
            val first =
                DarkTransactionEditController(
                    gateway = gateway,
                    onUnknownRetained = { id, snapshot -> holder.putEdit(id, snapshot) },
                    onUnknownCleared = { _, snapshot -> holder.removeEdit(snapshot) },
                )
            val scope = CoroutineScope(Dispatchers.Unconfined)
            assertTrue(first.submit(request, scope))
            val pending = assertNotNull(holder.pendingEdit(ledgerId, transactionId))
            assertEquals(request.requestId, pending.requestId)
            assertEquals(request.toRequestSnapshot(), pending.snapshot)
            assertNull(holder.pendingEdit(null, transactionId))

            val reopened =
                DarkTransactionEditController(
                    gateway = gateway,
                    onUnknownRetained = { id, snapshot -> holder.putEdit(id, snapshot) },
                    onUnknownCleared = { _, snapshot -> holder.removeEdit(snapshot) },
                )
            holder.pendingEdit(ledgerId, transactionId)?.let { reopened.seedUnknown(it.requestId, it.snapshot) }
            assertEquals(request.requestId, reopened.unknownRequestId)
            assertEquals(request.toRequestSnapshot(), reopened.unknownSnapshot)
            assertEquals(DARK_EDIT_UNKNOWN_COMMIT_MESSAGE, reopened.editMessage)
            assertFalse(reopened.submit(noteRequest(requestId = RequestId("req-duplicate")), scope))
            assertEquals(1, gateway.corrected.size)

            gateway.correctFailure = null
            gateway.recheckResult = DarkCorrectionResult.Created
            reopened.executeRecheck(request.requestId, pending.snapshot)
            assertNull(reopened.unknownRequestId)
            assertNull(holder.pendingEdit(ledgerId, transactionId))
            scope.cancel()
        }

    @Test
    fun submissionLifecycleReportsStartAndCompletionDirectly() =
        runBlocking {
            val gateway = FakeEditGateway(ledgerId)
            val changes = mutableListOf<Boolean>()
            val controller =
                DarkTransactionEditController(
                    gateway = gateway,
                    onSubmittingChange = { changes += it },
                )
            val scope = CoroutineScope(Dispatchers.Unconfined)

            assertTrue(controller.submit(noteRequest(), scope))
            assertEquals(listOf(true, false), changes)
            assertFalse(controller.submitting)
            scope.cancel()
        }
}
