package com.unifiedledger.ui

import com.unifiedledger.application.LendingPositionHistoryView
import com.unifiedledger.application.LendingPositionView
import com.unifiedledger.application.ManualLendingBehavior
import com.unifiedledger.application.ManualLendingRequestSnapshot
import com.unifiedledger.application.ManualRefundCandidate
import com.unifiedledger.application.ManualRefundCandidatesResult
import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.shell.DARK_RECHECK_ABSENT_MESSAGE
import com.unifiedledger.ui.shell.DARK_RECHECK_CONFIRMED_MESSAGE
import com.unifiedledger.ui.shell.DARK_RECHECK_CONFLICT_MESSAGE
import com.unifiedledger.ui.shell.DARK_RECHECK_UNAVAILABLE_MESSAGE
import com.unifiedledger.ui.shell.DarkCounterpartyCreateResult
import com.unifiedledger.ui.shell.DarkEntryAccountOption
import com.unifiedledger.ui.shell.DarkEntryCategoryOption
import com.unifiedledger.ui.shell.DarkEntryController
import com.unifiedledger.ui.shell.DarkEntryCounterpartyOption
import com.unifiedledger.ui.shell.DarkEntryDispatchPhase
import com.unifiedledger.ui.shell.DarkEntryDispatchTracker
import com.unifiedledger.ui.shell.DarkEntryFrozenSnapshot
import com.unifiedledger.ui.shell.DarkEntryFrozenSnapshotStore
import com.unifiedledger.ui.shell.DarkEntryFrozenUnknown
import com.unifiedledger.ui.shell.DarkEntryGateway
import com.unifiedledger.ui.shell.DarkEntryKind
import com.unifiedledger.ui.shell.DarkEntryMerchantOption
import com.unifiedledger.ui.shell.DarkEntryOptions
import com.unifiedledger.ui.shell.DarkEntryOptionsResult
import com.unifiedledger.ui.shell.DarkEntryPrepareOutcome
import com.unifiedledger.ui.shell.DarkEntryPreparedSubmission
import com.unifiedledger.ui.shell.DarkEntryRecheckOutcome
import com.unifiedledger.ui.shell.DarkEntryRecheckResult
import com.unifiedledger.ui.shell.DarkEntrySubmitOutcome
import com.unifiedledger.ui.shell.DarkEntrySubmitRequest
import com.unifiedledger.ui.shell.DarkEntrySubmitResult
import com.unifiedledger.ui.shell.DarkEntryTagOption
import com.unifiedledger.ui.shell.DarkExpressionDraft
import com.unifiedledger.ui.shell.DarkLendingGateway
import com.unifiedledger.ui.shell.DarkLendingPositionLookupResult
import com.unifiedledger.ui.shell.DarkLendingPositionsController
import com.unifiedledger.ui.shell.DarkLendingPositionsResult
import com.unifiedledger.ui.shell.InMemoryDarkEntryFrozenSnapshotStore
import com.unifiedledger.ui.shell.UNKNOWN_COMMIT_MESSAGE
import com.unifiedledger.ui.shell.capDarkEntryNote
import com.unifiedledger.ui.shell.darkCodePointCount
import com.unifiedledger.ui.shell.darkLendingAmountText
import com.unifiedledger.ui.shell.darkLendingHistoryLabel
import com.unifiedledger.ui.shell.darkLendingHistoryValueText
import com.unifiedledger.ui.shell.darkLendingPositionBalanceText
import com.unifiedledger.ui.shell.darkQuickEntryAvailableKinds
import com.unifiedledger.ui.shell.darkQuickEntryClearTypeScopedFields
import com.unifiedledger.ui.shell.darkQuickEntryHasUnsavedInput
import com.unifiedledger.ui.shell.darkQuickEntryLendingAccounts
import com.unifiedledger.ui.shell.darkQuickEntryRevalidateSelection
import com.unifiedledger.ui.shell.darkRefundRemainingCaption
import com.unifiedledger.ui.shell.toSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkRefundAndLendingControllerTest {
    private val cny = CurrencyUnit("CNY", 2)
    private val ledgerId = LedgerId("ledger-refund-lending")
    private val originalId = TransactionId("tx-original")
    private val counterpartyId = CounterpartyId("cp-1")
    private val accountId = AccountId("a1")
    private val account2 = AccountId("a2")
    private val expenseCategoryId = CategoryId("c-expense")
    private val interestCategoryId = CategoryId("c-interest")
    private val tagId = TagId("tag-1")
    private val merchantId = MerchantId("merchant-1")
    private val arrivedAt = Instant.parse("2026-03-01T03:00:00Z")

    private val options =
        DarkEntryOptions(
            currency = cny,
            accounts =
                listOf(
                    DarkEntryAccountOption(accountId, "现金"),
                    DarkEntryAccountOption(account2, "银行卡"),
                ),
            expenseCategories = listOf(DarkEntryCategoryOption(expenseCategoryId, "餐饮")),
            incomeCategories = listOf(DarkEntryCategoryOption(interestCategoryId, "利息")),
            todayText = "2026-03-01",
            ledgerId = ledgerId,
            lendingAccounts =
                listOf(
                    DarkEntryAccountOption(accountId, "现金"),
                    DarkEntryAccountOption(account2, "银行卡"),
                ),
            interestCategories = listOf(DarkEntryCategoryOption(interestCategoryId, "利息")),
            counterparties = listOf(DarkEntryCounterpartyOption(counterpartyId, "往来甲")),
            activeTags = listOf(DarkEntryTagOption(tagId, "日常")),
            activeMerchants = listOf(DarkEntryMerchantOption(merchantId, "商家甲")),
            refundAvailable = true,
            lendingAvailable = true,
        )

    private class FakeEntryGateway(
        var options: DarkEntryOptions,
    ) : DarkEntryGateway {
        val requests = mutableListOf<DarkEntrySubmitRequest>()
        var submitResult: DarkEntrySubmitResult = DarkEntrySubmitResult.Success
        var optionsResult: DarkEntryOptionsResult? = null
        var refundRecheckResult: DarkEntryRecheckResult = DarkEntryRecheckResult.Confirmed
        var lendingRecheckResult: DarkEntryRecheckResult = DarkEntryRecheckResult.Confirmed
        var refundCandidatesResult: ManualRefundCandidatesResult =
            ManualRefundCandidatesResult.Loaded(emptyList(), hasMore = false)
        var createCounterpartyResult: DarkCounterpartyCreateResult =
            DarkCounterpartyCreateResult.Created(CounterpartyId("cp-new"), "新往来")
        override var currentLedgerId: LedgerId? = null
        val refundRecheckCalls = mutableListOf<Pair<RequestId, String>>()
        val lendingRecheckCalls = mutableListOf<Pair<RequestId, ManualLendingRequestSnapshot>>()
        val refundPageCalls = mutableListOf<Pair<Int, Int>>()
        val createCounterpartyCalls = mutableListOf<String>()
        var loadCancellation: CancellationException? = null
        var submitCancellation: CancellationException? = null
        var recheckCancellation: CancellationException? = null
        var candidatesCancellation: CancellationException? = null
        var createCancellation: CancellationException? = null
        var submitGate: CompletableDeferred<Unit>? = null
        var refundRecheckGate: CompletableDeferred<Unit>? = null
        var createGate: CompletableDeferred<Unit>? = null

        override suspend fun loadOptions(): DarkEntryOptionsResult {
            loadCancellation?.let { throw it }
            return optionsResult ?: DarkEntryOptionsResult.Loaded(options)
        }

        override suspend fun submit(request: DarkEntrySubmitRequest): DarkEntrySubmitResult {
            submitCancellation?.let { throw it }
            requests += request
            submitGate?.await()
            return submitResult
        }

        override suspend fun loadRefundCandidates(
            pageSize: Int,
            pageOffset: Int,
        ): ManualRefundCandidatesResult {
            candidatesCancellation?.let { throw it }
            refundPageCalls += pageSize to pageOffset
            return refundCandidatesResult
        }

        override suspend fun recheckRefund(
            requestId: RequestId,
            attemptedFingerprint: String,
        ): DarkEntryRecheckResult {
            recheckCancellation?.let { throw it }
            refundRecheckCalls += requestId to attemptedFingerprint
            refundRecheckGate?.await()
            return refundRecheckResult
        }

        override suspend fun recheckLending(
            requestId: RequestId,
            snapshot: ManualLendingRequestSnapshot,
        ): DarkEntryRecheckResult {
            recheckCancellation?.let { throw it }
            lendingRecheckCalls += requestId to snapshot
            return lendingRecheckResult
        }

        override suspend fun createCounterparty(name: String): DarkCounterpartyCreateResult {
            createCancellation?.let { throw it }
            createCounterpartyCalls += name
            createGate?.await()
            return createCounterpartyResult
        }
    }

    private class PreparedEntryGateway(
        private val ledgerId: LedgerId,
    ) : DarkEntryGateway {
        enum class Mode {
            SUCCESS,
            UNKNOWN,
            CANCEL_BEFORE_DISPATCH,
            CANCEL_AFTER_DISPATCH,
            FAIL_BEFORE_DISPATCH,
            FAIL_AFTER_DISPATCH,
        }

        var options: DarkEntryOptions? = null
        var mode: Mode = Mode.SUCCESS
        var store: DarkEntryFrozenSnapshotStore? = null
        var refundRecheckResult: DarkEntryRecheckResult = DarkEntryRecheckResult.Confirmed
        var observedStoreSnapshotBeforeDispatch: DarkEntryFrozenSnapshot? = null
        var observedPhase: DarkEntryDispatchPhase? = null
        val preparedRequestIds = mutableListOf<RequestId>()
        val executedRequestIds = mutableListOf<RequestId>()
        val refundRecheckCalls = mutableListOf<Pair<RequestId, String>>()
        private var minted = 0

        override suspend fun loadOptions(): DarkEntryOptionsResult =
            DarkEntryOptionsResult.Loaded(checkNotNull(options))

        override suspend fun submit(request: DarkEntrySubmitRequest): DarkEntrySubmitResult =
            DarkEntrySubmitResult.Success

        override suspend fun prepareSubmission(request: DarkEntrySubmitRequest): DarkEntryPrepareOutcome {
            val frozen =
                when (request) {
                    is DarkEntrySubmitRequest.Refund -> {
                        val id = RequestId("req-${++minted}")
                        DarkEntryFrozenUnknown.Refund(id, "sha256:${id.value}")
                    }
                    is DarkEntrySubmitRequest.Lend -> {
                        val id = RequestId("req-${++minted}")
                        DarkEntryFrozenUnknown.Lending(
                            id,
                            ManualLendingRequestSnapshot(
                                ledgerId = ledgerId,
                                behavior = ManualLendingBehavior.LEND,
                                counterpartyId = request.counterpartyId,
                                principalAccountId = request.fundingAccountId,
                                amount = request.amount,
                                interest = Money.ofMinor(0L, request.amount.currency),
                                fee = Money.ofMinor(0L, request.amount.currency),
                                totalReceived = null,
                                interestCategoryId = null,
                                occurredAt = request.occurredAt ?: Instant.parse("2026-03-01T03:00:00Z"),
                                note = request.note,
                                tagIds = request.tagIds,
                                merchantId = request.merchantId,
                            ),
                        )
                    }
                    else -> return DarkEntryPrepareOutcome.Fallback
                }
            preparedRequestIds += frozen.requestId
            return DarkEntryPrepareOutcome.Prepared(
                DarkEntryPreparedSubmission(
                    request = request,
                    frozen = frozen,
                    ledgerId = ledgerId,
                    generation = 1,
                ),
            )
        }

        override suspend fun executePreparedSubmission(
            prepared: DarkEntryPreparedSubmission,
            tracker: DarkEntryDispatchTracker,
        ): DarkEntrySubmitResult {
            executedRequestIds += prepared.frozen.requestId
            tracker.markWaitingForLease()
            tracker.markValidated()
            observedStoreSnapshotBeforeDispatch = store?.read(ledgerId)
            if (mode == Mode.CANCEL_BEFORE_DISPATCH) throw CancellationException("pre-dispatch-cancel")
            if (mode == Mode.FAIL_BEFORE_DISPATCH) throw IllegalStateException("pre-dispatch-fail")
            tracker.markDispatched()
            observedPhase = tracker.phase
            return when (mode) {
                Mode.CANCEL_AFTER_DISPATCH -> throw CancellationException("post-dispatch-cancel")
                Mode.FAIL_AFTER_DISPATCH -> throw IllegalStateException("post-dispatch-fail")
                Mode.UNKNOWN -> DarkEntrySubmitResult.UnknownCommit(UNKNOWN_COMMIT_MESSAGE, prepared.frozen)
                else -> DarkEntrySubmitResult.Success
            }
        }

        override suspend fun recheckRefund(
            requestId: RequestId,
            attemptedFingerprint: String,
        ): DarkEntryRecheckResult {
            refundRecheckCalls += requestId to attemptedFingerprint
            return refundRecheckResult
        }
    }

    private fun candidate(
        remainingMinor: Long = 8_000L,
    ): ManualRefundCandidate =
        ManualRefundCandidate(
            transactionId = originalId,
            occurredAt = Instant.parse("2026-02-01T00:00:00Z"),
            categoryId = expenseCategoryId,
            categoryName = "餐饮",
            structuralCap = Money.ofMinor(10_000L, cny),
            remaining = Money.ofMinor(remainingMinor, cny),
        )

    private fun lendSnapshot(
        requestId: String = "req-lend-1",
        behavior: ManualLendingBehavior = ManualLendingBehavior.LEND,
    ): ManualLendingRequestSnapshot =
        ManualLendingRequestSnapshot(
            ledgerId = ledgerId,
            behavior = behavior,
            counterpartyId = counterpartyId,
            principalAccountId = accountId,
            amount = Money.ofMinor(10_000L, cny),
            interest = Money.ofMinor(0L, cny),
            fee = Money.ofMinor(0L, cny),
            totalReceived = if (behavior == ManualLendingBehavior.COLLECT) Money.ofMinor(10_000L, cny) else null,
            interestCategoryId = if (behavior == ManualLendingBehavior.COLLECT) interestCategoryId else null,
            occurredAt = arrivedAt,
            note = "借出",
        )

    @Test
    fun availableKindsAndRevalidationFollowWiringAndLendingAccounts() {
        assertEquals(
            listOf(
                DarkEntryKind.EXPENSE,
                DarkEntryKind.INCOME,
                DarkEntryKind.TRANSFER,
                DarkEntryKind.LEND,
                DarkEntryKind.COLLECT,
                DarkEntryKind.REFUND,
            ),
            darkQuickEntryAvailableKinds(options),
        )
        assertEquals(
            listOf(DarkEntryKind.EXPENSE, DarkEntryKind.INCOME, DarkEntryKind.TRANSFER),
            darkQuickEntryAvailableKinds(options.copy(refundAvailable = false, lendingAvailable = false)),
        )
        assertEquals(options.lendingAccounts, darkQuickEntryLendingAccounts(options))
        val selection =
            darkQuickEntryRevalidateSelection(
                options = options,
                kind = DarkEntryKind.LEND,
                selectedCategoryId = expenseCategoryId.value,
                sourceAccountId = account2.value,
                destinationAccountId = null,
            )
        assertNull(selection.categoryId)
        assertEquals(account2.value, selection.sourceAccountId)
    }

    @Test
    fun refundSubmitUsesExactMinorUnitsHidesNoteAndEnforcesRemainingCapacity() =
        runBlocking<Unit> {
            val gateway = FakeEntryGateway(options)
            val controller = DarkEntryController(gateway)
            assertIs<DarkEntryOptionsResult.Loaded>(controller.load())

            val accepted =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("12.34"),
                    categoryId = null,
                    accountId = accountId,
                    note = "退款不应带备注",
                    originalTransactionId = originalId,
                    arrivedAt = arrivedAt,
                    refundRemainingMinorUnits = 1_234L,
                )
            assertEquals(DarkEntrySubmitOutcome.Success, accepted)
            val request = assertIs<DarkEntrySubmitRequest.Refund>(gateway.requests.single())
            assertEquals(1_234L, request.amount.minorUnits)
            assertEquals(cny, request.amount.currency)
            assertEquals(originalId, request.originalTransactionId)
            assertEquals(accountId, request.destinationAccountId)
            assertEquals(arrivedAt, request.arrivedAt)
            assertEquals("", request.note)

            val overCapacity =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("12.35"),
                    categoryId = null,
                    accountId = accountId,
                    originalTransactionId = originalId,
                    refundRemainingMinorUnits = 1_234L,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(overCapacity).message.contains("剩余可退"))
            assertEquals(1, gateway.requests.size)

            val exhausted =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("0.01"),
                    categoryId = null,
                    accountId = accountId,
                    originalTransactionId = originalId,
                    refundRemainingMinorUnits = 0L,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(exhausted).message.contains("无可退"))
            assertEquals(1, gateway.requests.size)
        }

    @Test
    fun refundSubmitRequiresOriginalDestinationAndAvailabilityAndExactZeroRejected() =
        runBlocking<Unit> {
            val gateway = FakeEntryGateway(options)
            val controller = DarkEntryController(gateway)
            controller.load()

            val missingOriginal =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = accountId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(missingOriginal).message.contains("支出"))

            val missingDestination =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = null,
                    originalTransactionId = originalId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(missingDestination).message.contains("到账账户"))

            val zero =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("0"),
                    categoryId = null,
                    accountId = accountId,
                    originalTransactionId = originalId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(zero).message.contains("大于 0"))

            val ineligibleAccount =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = AccountId("foreign"),
                    originalTransactionId = originalId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(ineligibleAccount).message.contains("有效到账账户"))
            assertEquals(0, gateway.requests.size)

            gateway.options = options.copy(refundAvailable = false)
            controller.load()
            val unavailable =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = accountId,
                    originalTransactionId = originalId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(unavailable).message.contains("退款"))
            assertEquals(0, gateway.requests.size)
        }

    @Test
    fun refundUnknownCommitFreezesRequestIdAndFingerprintUntilRecheckConfirms() =
        runBlocking<Unit> {
            val gateway = FakeEntryGateway(options)
            val requestId = RequestId("req-refund-1")
            val fingerprint = "sha256:refund-fp"
            gateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Refund(requestId, fingerprint),
                )
            val controller = DarkEntryController(gateway)
            controller.load()

            val first =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("5.00"),
                    categoryId = null,
                    accountId = accountId,
                    originalTransactionId = originalId,
                )
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(first)
            val frozen = assertIs<DarkEntryFrozenUnknown.Refund>(controller.frozenUnknown)
            assertEquals(requestId, frozen.requestId)
            assertEquals(fingerprint, frozen.attemptedFingerprint)
            assertEquals(UNKNOWN_COMMIT_MESSAGE, controller.unknownCommitMessage)

            // A blocked re-submit must never call the gateway or mint a new request id.
            val blocked =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("5.00"),
                    categoryId = null,
                    accountId = accountId,
                    originalTransactionId = originalId,
                )
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(blocked)
            assertEquals(1, gateway.requests.size)

            gateway.refundRecheckResult = DarkEntryRecheckResult.Absent
            assertEquals(DarkEntryRecheckOutcome.Absent, controller.recheckUnknown())
            assertEquals(requestId to fingerprint, gateway.refundRecheckCalls.last())
            assertEquals(DARK_RECHECK_ABSENT_MESSAGE, controller.recheckMessage)
            assertIs<DarkEntryFrozenUnknown.Refund>(controller.frozenUnknown)

            gateway.refundRecheckResult = DarkEntryRecheckResult.SnapshotConflict
            assertEquals(DarkEntryRecheckOutcome.SnapshotConflict, controller.recheckUnknown())
            assertEquals(DARK_RECHECK_CONFLICT_MESSAGE, controller.recheckMessage)
            assertIs<DarkEntryFrozenUnknown.Refund>(controller.frozenUnknown)

            gateway.refundRecheckResult = DarkEntryRecheckResult.Unavailable
            assertEquals(DarkEntryRecheckOutcome.Unavailable, controller.recheckUnknown())
            assertEquals(DARK_RECHECK_UNAVAILABLE_MESSAGE, controller.recheckMessage)
            assertIs<DarkEntryFrozenUnknown.Refund>(controller.frozenUnknown)

            // The exact same frozen identity is used on every manual re-check.
            assertEquals(3, gateway.refundRecheckCalls.size)
            assertTrue(gateway.refundRecheckCalls.all { it == (requestId to fingerprint) })

            gateway.refundRecheckResult = DarkEntryRecheckResult.Confirmed
            assertEquals(DarkEntryRecheckOutcome.Confirmed, controller.recheckUnknown())
            assertEquals(DARK_RECHECK_CONFIRMED_MESSAGE, controller.recheckMessage)
            assertNull(controller.frozenUnknown)
            assertNull(controller.unknownCommitMessage)

            gateway.submitResult = DarkEntrySubmitResult.Success
            assertEquals(
                DarkEntrySubmitOutcome.Success,
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("5.00"),
                    categoryId = null,
                    accountId = accountId,
                    originalTransactionId = originalId,
                ),
            )
            assertEquals(2, gateway.requests.size)
        }

    @Test
    fun dismissalResetAndLedgerSwitchCannotClearFrozenUnknownCommit() =
        runBlocking<Unit> {
            val gateway = FakeEntryGateway(options)
            gateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Refund(RequestId("req-1"), "sha256:fp"),
                )
            val controller = DarkEntryController(gateway)
            controller.load()
            controller.submit(
                kind = DarkEntryKind.REFUND,
                draft = DarkExpressionDraft("5.00"),
                categoryId = null,
                accountId = accountId,
                originalTransactionId = originalId,
            )
            val frozen = assertIs<DarkEntryFrozenUnknown.Refund>(controller.frozenUnknown)
            assertFalse(controller.canDismiss)

            // Dismissal must never release a frozen request identity or allow a fresh request id.
            controller.dismissUnknownCommit()
            assertEquals(frozen, controller.frozenUnknown)
            assertEquals(UNKNOWN_COMMIT_MESSAGE, controller.unknownCommitMessage)
            assertFalse(controller.canDismiss)
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("5.00"),
                    categoryId = null,
                    accountId = accountId,
                    originalTransactionId = originalId,
                ),
            )
            assertEquals(1, gateway.requests.size)

            // Reset and ledger reload cannot clear frozen state either.
            controller.reset()
            assertNotNull(controller.options)
            assertEquals(frozen, controller.frozenUnknown)
            gateway.options = options.copy(ledgerId = LedgerId("ledger-other"))
            controller.load()
            assertEquals(frozen, controller.frozenUnknown)
            assertEquals(UNKNOWN_COMMIT_MESSAGE, controller.unknownCommitMessage)

            // Only an explicit manual recheck that confirms the landing releases the identity.
            gateway.refundRecheckResult = DarkEntryRecheckResult.Confirmed
            assertEquals(DarkEntryRecheckOutcome.Confirmed, controller.recheckUnknown())
            assertEquals(RequestId("req-1") to "sha256:fp", gateway.refundRecheckCalls.single())
            assertNull(controller.frozenUnknown)
            assertNull(controller.unknownCommitMessage)
            assertTrue(controller.canDismiss)

            controller.reset()
            assertNull(controller.options)
            assertNull(controller.frozenUnknown)
        }

    @Test
    fun frozenSnapshotRoundTripRehydratesRequestIdAndBlocksFreshSubmit() =
        runBlocking<Unit> {
            val gateway = FakeEntryGateway(options)
            gateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Refund(RequestId("req-snap"), "sha256:fp"),
                )
            val controller = DarkEntryController(gateway)
            controller.load()
            controller.submit(
                kind = DarkEntryKind.REFUND,
                draft = DarkExpressionDraft("5.00"),
                categoryId = null,
                accountId = accountId,
                originalTransactionId = originalId,
            )
            val snapshot = assertNotNull(controller.frozenSnapshot)
            assertIs<DarkEntryFrozenSnapshot.Refund>(snapshot)
            val decoded = assertNotNull(DarkEntryFrozenSnapshot.decodeOrNull(snapshot.encode()))
            assertEquals(snapshot, decoded)
            assertEquals(snapshot, snapshot.toFrozenUnknown()?.toSnapshot(ledgerId))

            // Activity recreation: the restored controller immediately rehydrates the frozen lock.
            val restoredGateway = FakeEntryGateway(options)
            restoredGateway.submitResult = DarkEntrySubmitResult.Success
            val restored = DarkEntryController(restoredGateway, initialFrozenSnapshot = decoded)
            assertFalse(restored.canDismiss)
            val rehydrated = assertIs<DarkEntryFrozenUnknown.Refund>(restored.frozenUnknown)
            assertEquals(RequestId("req-snap"), rehydrated.requestId)
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(
                restored.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("5.00"),
                    categoryId = null,
                    accountId = accountId,
                    originalTransactionId = originalId,
                ),
            )
            restored.load()
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(
                restored.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("5.00"),
                    categoryId = null,
                    accountId = accountId,
                    originalTransactionId = originalId,
                ),
            )
            assertEquals(0, restoredGateway.requests.size)

            restoredGateway.refundRecheckResult = DarkEntryRecheckResult.Confirmed
            assertEquals(DarkEntryRecheckOutcome.Confirmed, restored.recheckUnknown())
            assertEquals(RequestId("req-snap") to "sha256:fp", restoredGateway.refundRecheckCalls.single())
            assertNull(restored.frozenUnknown)
            assertTrue(restored.canDismiss)
            assertEquals(
                DarkEntrySubmitOutcome.Success,
                restored.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("5.00"),
                    categoryId = null,
                    accountId = accountId,
                    originalTransactionId = originalId,
                ),
            )
            assertEquals(1, restoredGateway.requests.size)
        }

    @Test
    fun lendingFrozenSnapshotRoundTripPreservesExactSnapshot() =
        runBlocking<Unit> {
            val frozenSnapshot = lendSnapshot()
            val gateway = FakeEntryGateway(options)
            gateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Lending(RequestId("req-lend-snap"), frozenSnapshot),
                )
            val controller = DarkEntryController(gateway)
            controller.load()
            controller.submit(
                kind = DarkEntryKind.LEND,
                draft = DarkExpressionDraft("100.00"),
                categoryId = null,
                accountId = accountId,
                counterpartyId = counterpartyId,
                note = "借出",
            )
            val snapshot = assertIs<DarkEntryFrozenSnapshot.Lending>(controller.frozenSnapshot)
            assertEquals(frozenSnapshot, snapshot.snapshot)
            val decoded = assertNotNull(DarkEntryFrozenSnapshot.decodeOrNull(snapshot.encode()))
            assertEquals(snapshot, decoded)
            val restoredGateway = FakeEntryGateway(options)
            restoredGateway.submitResult = DarkEntrySubmitResult.Success
            val restored = DarkEntryController(restoredGateway, initialFrozenSnapshot = decoded)
            val rehydrated = assertIs<DarkEntryFrozenUnknown.Lending>(restored.frozenUnknown)
            assertEquals(RequestId("req-lend-snap"), rehydrated.requestId)
            assertEquals(frozenSnapshot, rehydrated.snapshot)
            assertFalse(restored.canDismiss)
            restored.load()
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(
                restored.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("100.00"),
                    categoryId = null,
                    accountId = accountId,
                    counterpartyId = counterpartyId,
                ),
            )
            assertEquals(0, restoredGateway.requests.size)
            restoredGateway.lendingRecheckResult = DarkEntryRecheckResult.SnapshotConflict
            assertEquals(DarkEntryRecheckOutcome.SnapshotConflict, restored.recheckUnknown())
            assertEquals(RequestId("req-lend-snap") to frozenSnapshot, restoredGateway.lendingRecheckCalls.single())
            assertIs<DarkEntryFrozenUnknown.Lending>(restored.frozenUnknown)
        }

    @Test
    fun frozenSnapshotStoreIsLedgerScopedAndRestoresFrozenLockOnLoad() =
        runBlocking<Unit> {
            val store = InMemoryDarkEntryFrozenSnapshotStore()
            val gateway = FakeEntryGateway(options)
            gateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Refund(RequestId("req-store"), "sha256:fp"),
                )
            val controller = DarkEntryController(gateway, frozenSnapshotStore = store)
            controller.load()
            controller.submit(
                kind = DarkEntryKind.REFUND,
                draft = DarkExpressionDraft("5.00"),
                categoryId = null,
                accountId = accountId,
                originalTransactionId = originalId,
            )
            val saved = assertNotNull(store.read(ledgerId))
            assertEquals(RequestId("req-store"), saved.toFrozenUnknown()?.requestId)
            assertNull(store.read(LedgerId("ledger-other")))

            val reopenedGateway = FakeEntryGateway(options)
            reopenedGateway.submitResult = DarkEntrySubmitResult.Success
            val reopened = DarkEntryController(reopenedGateway, frozenSnapshotStore = store)
            // The pending snapshot is restored unconditionally at controller init.
            assertTrue(reopened.hasUnknownCommit)
            assertEquals(RequestId("req-store"), reopened.frozenUnknown?.requestId)
            reopened.load()
            assertTrue(reopened.hasUnknownCommit)
            assertEquals(RequestId("req-store"), reopened.frozenUnknown?.requestId)
            assertFalse(reopened.canDismiss)
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(
                reopened.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("5.00"),
                    categoryId = null,
                    accountId = accountId,
                    originalTransactionId = originalId,
                ),
            )
            assertEquals(0, reopenedGateway.requests.size)

            reopenedGateway.refundRecheckResult = DarkEntryRecheckResult.Confirmed
            assertEquals(DarkEntryRecheckOutcome.Confirmed, reopened.recheckUnknown())
            assertNull(store.read(ledgerId))
            assertNull(reopened.frozenUnknown)
            assertTrue(reopened.canDismiss)
        }

    @Test
    fun lendSubmitBuildsExactRequestWithAssociationAndPrefills() =
        runBlocking<Unit> {
            val gateway = FakeEntryGateway(options)
            val controller = DarkEntryController(gateway)
            controller.load()
            val outcome =
                controller.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("100.50"),
                    categoryId = null,
                    accountId = accountId,
                    note = "借出",
                    counterpartyId = counterpartyId,
                    arrivedAt = arrivedAt,
                    tagIds = setOf(tagId),
                    merchantId = merchantId,
                )
            assertEquals(DarkEntrySubmitOutcome.Success, outcome)
            val request = assertIs<DarkEntrySubmitRequest.Lend>(gateway.requests.single())
            assertEquals(10_050L, request.amount.minorUnits)
            assertEquals(counterpartyId, request.counterpartyId)
            assertEquals(accountId, request.fundingAccountId)
            assertEquals("借出", request.note)
            assertEquals(setOf(tagId), request.tagIds)
            assertEquals(merchantId, request.merchantId)
            assertEquals(arrivedAt, request.occurredAt)

            val missingCounterparty =
                controller.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = accountId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(missingCounterparty).message.contains("往来对象"))

            val badAccount =
                controller.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = AccountId("foreign"),
                    counterpartyId = counterpartyId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(badAccount).message.contains("资产账户"))
            assertEquals(1, gateway.requests.size)

            // Prefilled counterparty opens a Lend without re-selecting it.
            val prefilledController =
                DarkEntryController(
                    gateway = gateway,
                    prefillCounterpartyId = counterpartyId,
                    prefillOriginalTransactionId = originalId,
                )
            prefilledController.load()
            assertEquals(
                DarkEntrySubmitOutcome.Success,
                prefilledController.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("2.00"),
                    categoryId = null,
                    accountId = accountId,
                ),
            )
            val prefilled = assertIs<DarkEntrySubmitRequest.Lend>(gateway.requests.last())
            assertEquals(counterpartyId, prefilled.counterpartyId)

            // Refund prefill works the same way.
            assertEquals(
                DarkEntrySubmitOutcome.Success,
                prefilledController.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("2.00"),
                    categoryId = null,
                    accountId = accountId,
                ),
            )
            val prefilledRefund = assertIs<DarkEntrySubmitRequest.Refund>(gateway.requests.last())
            assertEquals(originalId, prefilledRefund.originalTransactionId)
        }

    @Test
    fun collectSubmitUsesExactInterestMinorUnitsAndRequiresCategory() =
        runBlocking<Unit> {
            val gateway = FakeEntryGateway(options)
            val controller = DarkEntryController(gateway)
            controller.load()

            val outcome =
                controller.submit(
                    kind = DarkEntryKind.COLLECT,
                    draft = DarkExpressionDraft("80.00"),
                    categoryId = null,
                    accountId = accountId,
                    note = "收回",
                    counterpartyId = counterpartyId,
                    interestDraft = DarkExpressionDraft("0.1+0.2"),
                    interestCategoryId = interestCategoryId,
                    arrivedAt = arrivedAt,
                    tagIds = setOf(tagId),
                    merchantId = merchantId,
                )
            assertEquals(DarkEntrySubmitOutcome.Success, outcome)
            val request = assertIs<DarkEntrySubmitRequest.Collect>(gateway.requests.single())
            assertEquals(8_000L, request.principal.minorUnits)
            assertEquals(30L, request.interest.minorUnits)
            assertEquals(interestCategoryId, request.interestCategoryId)
            assertEquals(counterpartyId, request.counterpartyId)
            assertEquals(accountId, request.destinationAccountId)
            assertEquals(setOf(tagId), request.tagIds)
            assertEquals(merchantId, request.merchantId)

            // Blank interest is a genuine exact zero.
            controller.submit(
                kind = DarkEntryKind.COLLECT,
                draft = DarkExpressionDraft("1.00"),
                categoryId = null,
                accountId = accountId,
                counterpartyId = counterpartyId,
                interestDraft = DarkExpressionDraft(""),
                interestCategoryId = interestCategoryId,
            )
            assertEquals(0L, assertIs<DarkEntrySubmitRequest.Collect>(gateway.requests.last()).interest.minorUnits)

            val negativeInterest =
                controller.submit(
                    kind = DarkEntryKind.COLLECT,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = accountId,
                    counterpartyId = counterpartyId,
                    interestDraft = DarkExpressionDraft("0-1"),
                    interestCategoryId = interestCategoryId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(negativeInterest).message.contains("负数"))
            assertEquals(2, gateway.requests.size)

            val missingCategory =
                controller.submit(
                    kind = DarkEntryKind.COLLECT,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = accountId,
                    counterpartyId = counterpartyId,
                    interestDraft = DarkExpressionDraft("0"),
                    interestCategoryId = null,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(missingCategory).message.contains("利息分类"))

            val wrongCategory =
                controller.submit(
                    kind = DarkEntryKind.COLLECT,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = accountId,
                    counterpartyId = counterpartyId,
                    interestDraft = DarkExpressionDraft("0"),
                    interestCategoryId = expenseCategoryId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(wrongCategory).message.contains("有效"))
            assertEquals(2, gateway.requests.size)
        }

    @Test
    fun lendingUnknownCommitFreezesSnapshotAndRechecksByExactSnapshot() =
        runBlocking<Unit> {
            val gateway = FakeEntryGateway(options)
            val requestId = RequestId("req-lend-1")
            val lendSnapshot = lendSnapshot(requestId = "req-lend-1")
            gateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Lending(requestId, lendSnapshot),
                )
            val controller = DarkEntryController(gateway)
            controller.load()
            val first =
                controller.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("100.00"),
                    categoryId = null,
                    accountId = accountId,
                    counterpartyId = counterpartyId,
                    note = "借出",
                )
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(first)
            val frozen = assertIs<DarkEntryFrozenUnknown.Lending>(controller.frozenUnknown)
            assertEquals(requestId, frozen.requestId)
            assertEquals(lendSnapshot, frozen.snapshot)
            assertEquals(ManualLendingBehavior.LEND, frozen.snapshot.behavior)
            assertEquals(1, gateway.requests.size)

            // Re-submit is blocked; no new request or request id.
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(
                controller.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("100.00"),
                    categoryId = null,
                    accountId = accountId,
                    counterpartyId = counterpartyId,
                ),
            )
            assertEquals(1, gateway.requests.size)

            gateway.lendingRecheckResult = DarkEntryRecheckResult.SnapshotConflict
            assertEquals(DarkEntryRecheckOutcome.SnapshotConflict, controller.recheckUnknown())
            assertEquals(requestId to lendSnapshot, gateway.lendingRecheckCalls.single())
            assertIs<DarkEntryFrozenUnknown.Lending>(controller.frozenUnknown)
            assertEquals(DARK_RECHECK_CONFLICT_MESSAGE, controller.recheckMessage)

            gateway.lendingRecheckResult = DarkEntryRecheckResult.Confirmed
            assertEquals(DarkEntryRecheckOutcome.Confirmed, controller.recheckUnknown())
            assertNull(controller.frozenUnknown)
            assertNull(controller.unknownCommitMessage)
            assertTrue(gateway.lendingRecheckCalls.all { it == (requestId to lendSnapshot) })
        }

    @Test
    fun collectUnknownCommitFreezesCollectSnapshot() =
        runBlocking<Unit> {
            val gateway = FakeEntryGateway(options)
            val collectSnapshot = lendSnapshot(behavior = ManualLendingBehavior.COLLECT)
            gateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Lending(RequestId("req-collect-1"), collectSnapshot),
                )
            val controller = DarkEntryController(gateway)
            controller.load()
            controller.submit(
                kind = DarkEntryKind.COLLECT,
                draft = DarkExpressionDraft("100.00"),
                categoryId = null,
                accountId = accountId,
                counterpartyId = counterpartyId,
                interestCategoryId = interestCategoryId,
            )
            val frozen = assertIs<DarkEntryFrozenUnknown.Lending>(controller.frozenUnknown)
            assertEquals(RequestId("req-collect-1"), frozen.requestId)
            assertEquals(ManualLendingBehavior.COLLECT, frozen.snapshot.behavior)
            assertEquals(interestCategoryId, frozen.snapshot.interestCategoryId)
        }

    @Test
    fun refundCandidatesPagingAndCounterpartyCreationDelegateWithCancellationPropagation() =
        runBlocking<Unit> {
            val gateway = FakeEntryGateway(options)
            val controller = DarkEntryController(gateway)
            val page = ManualRefundCandidatesResult.Loaded(listOf(candidate()), hasMore = true)
            gateway.refundCandidatesResult = page
            assertEquals(page, controller.loadRefundCandidates(pageSize = 5, pageOffset = 10))
            assertEquals(listOf(5 to 10), gateway.refundPageCalls)

            gateway.createCounterpartyResult =
                DarkCounterpartyCreateResult.Created(CounterpartyId("cp-9"), "新往来")
            val created = controller.createCounterparty("新往来")
            assertEquals(
                DarkCounterpartyCreateResult.Created(CounterpartyId("cp-9"), "新往来"),
                created,
            )
            assertEquals(listOf("新往来"), gateway.createCounterpartyCalls)

            gateway.refundCandidatesResult = ManualRefundCandidatesResult.Unavailable
            assertEquals(ManualRefundCandidatesResult.Unavailable, controller.loadRefundCandidates(3, 0))
            assertEquals(listOf(5 to 10, 3 to 0), gateway.refundPageCalls)

            val candidateToken = CancellationException("candidate-cancel")
            gateway.candidatesCancellation = candidateToken
            val candidateError = assertFailsWith<CancellationException> { controller.loadRefundCandidates(1, 0) }
            assertSame(candidateToken, candidateError)

            val createToken = CancellationException("create-cancel")
            gateway.createCancellation = createToken
            val createError = assertFailsWith<CancellationException> { controller.createCounterparty("x") }
            assertSame(createToken, createError)
        }

    @Test
    fun controllerRethrowsCancellationAndClearsBusyFlags() =
        runBlocking<Unit> {
            val gateway = FakeEntryGateway(options)
            val controller = DarkEntryController(gateway)

            val loadToken = CancellationException("load-cancel")
            gateway.loadCancellation = loadToken
            val loadError = assertFailsWith<CancellationException> { controller.load() }
            assertSame(loadToken, loadError)
            assertTrue(!controller.loading)

            gateway.loadCancellation = null
            controller.load()
            val submitToken = CancellationException("submit-cancel")
            gateway.submitCancellation = submitToken
            val submitError =
                assertFailsWith<CancellationException> {
                    controller.submit(
                        kind = DarkEntryKind.EXPENSE,
                        draft = DarkExpressionDraft("1.00"),
                        categoryId = expenseCategoryId,
                        accountId = accountId,
                    )
                }
            assertSame(submitToken, submitError)
            assertTrue(!controller.submitting)

            val recheckToken = CancellationException("recheck-cancel")
            gateway.submitCancellation = null
            gateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Refund(RequestId("req-c"), "sha256:fp"),
                )
            controller.submit(
                kind = DarkEntryKind.REFUND,
                draft = DarkExpressionDraft("1.00"),
                categoryId = null,
                accountId = accountId,
                originalTransactionId = originalId,
            )
            gateway.recheckCancellation = recheckToken
            val recheckError = assertFailsWith<CancellationException> { controller.recheckUnknown() }
            assertSame(recheckToken, recheckError)
            assertTrue(!controller.rechecking)
            assertIs<DarkEntryFrozenUnknown.Refund>(controller.frozenUnknown)
        }

    @Test
    fun lendCancellationPropagatesAndUnavailableOptionsKeepState() =
        runBlocking<Unit> {
            val gateway = FakeEntryGateway(options)
            val controller = DarkEntryController(gateway)
            gateway.optionsResult =
                DarkEntryOptionsResult.Unavailable("暂时读不到")
            val loaded = controller.load()
            assertIs<DarkEntryOptionsResult.Unavailable>(loaded)
            assertEquals("暂时读不到", controller.loadError)
            assertNull(controller.options)

            gateway.optionsResult = null
            controller.load()
            val token = CancellationException("lend-cancel")
            gateway.submitCancellation = token
            val error =
                assertFailsWith<CancellationException> {
                    controller.submit(
                        kind = DarkEntryKind.LEND,
                        draft = DarkExpressionDraft("1.00"),
                        categoryId = null,
                        accountId = accountId,
                        counterpartyId = counterpartyId,
                    )
                }
            assertSame(token, error)
            assertTrue(!controller.submitting)
            assertEquals(0, gateway.requests.size)
        }

    private class FakeLendingGateway : DarkLendingGateway {
        var listResult: DarkLendingPositionsResult = DarkLendingPositionsResult.Loaded(emptyList())
        var findResult: DarkLendingPositionLookupResult =
            DarkLendingPositionLookupResult.NotFound
        var listCancellation: CancellationException? = null
        var findCancellation: CancellationException? = null

        override suspend fun listPositions(): DarkLendingPositionsResult {
            listCancellation?.let { throw it }
            return listResult
        }

        override suspend fun findPosition(counterpartyId: CounterpartyId): DarkLendingPositionLookupResult {
            findCancellation?.let { throw it }
            return findResult
        }
    }

    private fun position(
        history: List<LendingPositionHistoryView> = emptyList(),
        balanceMinor: Long = 10_000L,
    ): LendingPositionView =
        LendingPositionView(
            counterpartyId = counterpartyId,
            name = "往来甲",
            currency = cny,
            principalBalanceMinor = balanceMinor,
            history = history,
        )

    @Test
    fun lendingPositionsControllerFailsClosedAndInspectsHistory() =
        runBlocking<Unit> {
            val gateway = FakeLendingGateway()
            val controller = DarkLendingPositionsController(gateway)

            gateway.listResult = DarkLendingPositionsResult.Unavailable("读取失败")
            assertEquals(DarkLendingPositionsResult.Unavailable("读取失败"), controller.load())
            assertNull(controller.positions)
            assertEquals("读取失败", controller.loadError)

            val history =
                listOf(
                    LendingPositionHistoryView(
                        occurredAt = arrivedAt,
                        entryId = "entry-1",
                        behavior = ManualLendingBehavior.LEND,
                        amountMinor = 10_000L,
                        principalBalanceAfterMinor = 10_000L,
                        transactionId = TransactionId("tx-1"),
                    ),
                )
            val loadedPosition = position(history = history)
            gateway.listResult = DarkLendingPositionsResult.Loaded(listOf(loadedPosition))
            assertIs<DarkLendingPositionsResult.Loaded>(controller.load())
            assertEquals(listOf(loadedPosition), controller.positions)
            assertNull(controller.loadError)

            gateway.findResult = DarkLendingPositionLookupResult.Found(loadedPosition)
            assertIs<DarkLendingPositionLookupResult.Found>(controller.inspect(counterpartyId))
            assertEquals(loadedPosition, controller.detail)
            assertEquals(counterpartyId, controller.selectedCounterpartyId)

            gateway.findResult = DarkLendingPositionLookupResult.NotFound
            assertIs<DarkLendingPositionLookupResult.NotFound>(controller.inspect(counterpartyId))
            assertNull(controller.detail)
            assertTrue(controller.detailError != null)

            controller.clearSelection()
            assertNull(controller.selectedCounterpartyId)
            assertNull(controller.detail)
            assertNull(controller.detailError)

            val listToken = CancellationException("list-cancel")
            gateway.listCancellation = listToken
            val listError = assertFailsWith<CancellationException> { controller.load() }
            assertSame(listToken, listError)
            assertTrue(!controller.loading)

            val findToken = CancellationException("find-cancel")
            gateway.findCancellation = findToken
            val findError = assertFailsWith<CancellationException> { controller.inspect(counterpartyId) }
            assertSame(findToken, findError)
            assertTrue(!controller.detailLoading)
        }

    @Test
    fun lendingPositionsControllerWithoutGatewayIsUnwiredFailClosed() =
        runBlocking<Unit> {
            val controller = DarkLendingPositionsController(null)
            assertEquals(
                DarkLendingPositionsResult.Unavailable("当前版本暂不支持借贷往来"),
                controller.load(),
            )
            assertNull(controller.positions)
            assertEquals("当前版本暂不支持借贷往来", controller.loadError)
            assertIs<DarkLendingPositionLookupResult.Unavailable>(controller.inspect(counterpartyId))
            assertNull(controller.detail)
        }

    @Test
    fun lendingDisplayHelpersMaskBalancesAndHistoryWithoutReformattingOrder() {
        val entry =
            LendingPositionHistoryView(
                occurredAt = arrivedAt,
                entryId = "entry-1",
                behavior = ManualLendingBehavior.COLLECT,
                amountMinor = 3_050L,
                principalBalanceAfterMinor = 6_950L,
                transactionId = TransactionId("tx-1"),
            )
        val position = position(history = listOf(entry), balanceMinor = 6_950L)
        assertEquals("69.50 CNY", darkLendingPositionBalanceText(position, masked = false))
        assertEquals("••••", darkLendingPositionBalanceText(position, masked = true))
        assertEquals("30.50 CNY", darkLendingAmountText(cny, 3_050L, masked = false))
        assertTrue(darkLendingHistoryLabel(entry).endsWith("收回"))
        assertTrue(darkLendingHistoryLabel(entry).startsWith("2026-03-01"))
        assertEquals(
            "30.50 CNY · 余额 69.50 CNY",
            darkLendingHistoryValueText(entry, cny, masked = false),
        )
        assertEquals("••••", darkLendingHistoryValueText(entry, cny, masked = true).substringBefore(" · "))
    }

    @Test
    fun lendingInspectRejectsStaleResponseAfterSelectionChanges() =
        runBlocking<Unit> {
            val counterpartyB = CounterpartyId("cp-2")
            val positionA = position(history = emptyList(), balanceMinor = 1_000L)
            val positionB =
                LendingPositionView(
                    counterpartyId = counterpartyB,
                    name = "往来乙",
                    currency = cny,
                    principalBalanceMinor = 2_000L,
                    history = emptyList(),
                )
            val startedA = CompletableDeferred<Unit>()
            val gateA = CompletableDeferred<Unit>()
            val cpA = counterpartyId
            val gateway =
                object : DarkLendingGateway {
                    override suspend fun listPositions(): DarkLendingPositionsResult = DarkLendingPositionsResult.Loaded(listOf(positionA, positionB))

                    override suspend fun findPosition(counterpartyId: CounterpartyId): DarkLendingPositionLookupResult =
                        when (counterpartyId) {
                            cpA -> {
                                startedA.complete(Unit)
                                gateA.await()
                                DarkLendingPositionLookupResult.Found(positionA)
                            }
                            counterpartyB -> DarkLendingPositionLookupResult.Found(positionB)
                            else -> DarkLendingPositionLookupResult.NotFound
                        }
                }
            val controller = DarkLendingPositionsController(gateway)
            val pendingA = async(Dispatchers.Unconfined) { controller.inspect(counterpartyId) }
            startedA.await()

            // Selecting B while A is still in flight must win.
            assertEquals(DarkLendingPositionLookupResult.Found(positionB), controller.inspect(counterpartyB))
            assertEquals(counterpartyB, controller.selectedCounterpartyId)
            assertEquals(positionB, controller.detail)

            gateA.complete(Unit)
            assertEquals(DarkLendingPositionLookupResult.Found(positionA), pendingA.await())
            // The stale A response must not overwrite B's detail or error state.
            assertEquals(counterpartyB, controller.selectedCounterpartyId)
            assertEquals(positionB, controller.detail)
            assertNull(controller.detailError)
            assertFalse(controller.detailLoading)
        }

    @Test
    fun lendingInspectRejectsStaleResponseAfterCollapse() =
        runBlocking<Unit> {
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val gateway =
                object : DarkLendingGateway {
                    override suspend fun listPositions(): DarkLendingPositionsResult = DarkLendingPositionsResult.Loaded(emptyList())

                    override suspend fun findPosition(counterpartyId: CounterpartyId): DarkLendingPositionLookupResult {
                        started.complete(Unit)
                        gate.await()
                        return DarkLendingPositionLookupResult.Found(position())
                    }
                }
            val controller = DarkLendingPositionsController(gateway)
            val pending = async(Dispatchers.Unconfined) { controller.inspect(counterpartyId) }
            started.await()
            controller.clearSelection()
            gate.complete(Unit)
            pending.await()
            assertNull(controller.selectedCounterpartyId)
            assertNull(controller.detail)
            assertNull(controller.detailError)
            assertFalse(controller.detailLoading)
        }

    @Test
    fun quickEntryUnsavedInputIncludesPendingCounterpartyName() {
        assertTrue(darkQuickEntryHasUnsavedInput(pendingCounterpartyName = "新往来"))
        assertFalse(darkQuickEntryHasUnsavedInput(pendingCounterpartyName = "   "))
        assertFalse(darkQuickEntryHasUnsavedInput())
    }

    private fun refundSubmit(controller: DarkEntryController) =
        controller.submit(
            kind = DarkEntryKind.REFUND,
            draft = DarkExpressionDraft("5.00"),
            categoryId = null,
            accountId = accountId,
            originalTransactionId = originalId,
        )

    @Test
    fun preDispatchCancellationReleasesTemporaryFreezeAndNeverLeavesStaleStoreEntry() =
        runBlocking<Unit> {
            val store = InMemoryDarkEntryFrozenSnapshotStore()
            val gateway = PreparedEntryGateway(ledgerId)
            gateway.options = options
            gateway.store = store
            gateway.mode = PreparedEntryGateway.Mode.CANCEL_BEFORE_DISPATCH
            val controller = DarkEntryController(gateway, frozenSnapshotStore = store)
            controller.load()

            val cancelled = assertFailsWith<CancellationException> { refundSubmit(controller) }
            assertEquals("pre-dispatch-cancel", cancelled.message)
            // The temporary freeze was persisted before the dispatch boundary...
            assertNotNull(gateway.observedStoreSnapshotBeforeDispatch)
            assertEquals(
                RequestId("req-1"),
                gateway.observedStoreSnapshotBeforeDispatch?.toFrozenUnknown()?.requestId,
            )
            // ...and released because the write was never dispatched.
            assertNull(controller.frozenUnknown)
            assertNull(controller.unknownCommitMessage)
            assertFalse(controller.hasUnknownCommit)
            assertTrue(controller.canDismiss)
            assertNull(store.read(ledgerId))
            assertNull(controller.frozenSnapshot)
            assertEquals(listOf(RequestId("req-1")), gateway.preparedRequestIds)

            gateway.mode = PreparedEntryGateway.Mode.SUCCESS
            assertEquals(DarkEntrySubmitOutcome.Success, refundSubmit(controller))
            assertEquals(listOf(RequestId("req-1"), RequestId("req-2")), gateway.preparedRequestIds)

            gateway.mode = PreparedEntryGateway.Mode.FAIL_BEFORE_DISPATCH
            val failed = assertIs<DarkEntrySubmitOutcome.Rejected>(refundSubmit(controller))
            assertTrue(failed.message.contains("没有保存成功"))
            assertNull(controller.frozenUnknown)
            assertNull(store.read(ledgerId))
            assertTrue(controller.canDismiss)
        }

    @Test
    fun postDispatchCancellationRetainsFrozenRefundIdentityAndRetryCannotMintNewRequest() =
        runBlocking<Unit> {
            val store = InMemoryDarkEntryFrozenSnapshotStore()
            val gateway = PreparedEntryGateway(ledgerId)
            gateway.options = options
            gateway.store = store
            gateway.mode = PreparedEntryGateway.Mode.CANCEL_AFTER_DISPATCH
            val savedSnapshots = mutableListOf<DarkEntryFrozenSnapshot?>()
            val controller =
                DarkEntryController(
                    gateway = gateway,
                    frozenSnapshotStore = store,
                    onFrozenSnapshotChanged = { snapshot -> savedSnapshots += snapshot },
                )
            controller.load()

            val cancelled = assertFailsWith<CancellationException> { refundSubmit(controller) }
            assertEquals("post-dispatch-cancel", cancelled.message)
            val frozen = assertIs<DarkEntryFrozenUnknown.Refund>(controller.frozenUnknown)
            assertEquals(RequestId("req-1"), frozen.requestId)
            assertEquals("sha256:req-1", frozen.attemptedFingerprint)
            assertFalse(controller.canDismiss)
            assertEquals(UNKNOWN_COMMIT_MESSAGE, controller.unknownCommitMessage)
            assertEquals(RequestId("req-1"), savedSnapshots.last()?.toFrozenUnknown()?.requestId)
            val stored = assertNotNull(store.read(ledgerId))
            assertEquals(RequestId("req-1"), stored.toFrozenUnknown()?.requestId)
            assertEquals(
                RequestId("req-1"),
                gateway.observedStoreSnapshotBeforeDispatch?.toFrozenUnknown()?.requestId,
            )
            assertEquals(DarkEntryDispatchPhase.DISPATCHED, gateway.observedPhase)

            // A retry must never mint R2 or re-enter the gateway.
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(refundSubmit(controller))
            assertEquals(listOf(RequestId("req-1")), gateway.preparedRequestIds)
            assertEquals(listOf(RequestId("req-1")), gateway.executedRequestIds)

            gateway.refundRecheckResult = DarkEntryRecheckResult.Confirmed
            assertEquals(DarkEntryRecheckOutcome.Confirmed, controller.recheckUnknown())
            assertEquals(RequestId("req-1") to "sha256:req-1", gateway.refundRecheckCalls.single())
            assertNull(controller.frozenUnknown)
            assertNull(store.read(ledgerId))
            assertTrue(controller.canDismiss)
        }

    @Test
    fun postDispatchFailureAfterLendingCancellationRetainsFrozenSnapshot() =
        runBlocking<Unit> {
            val store = InMemoryDarkEntryFrozenSnapshotStore()
            val gateway = PreparedEntryGateway(ledgerId)
            gateway.options = options
            gateway.store = store
            gateway.mode = PreparedEntryGateway.Mode.CANCEL_AFTER_DISPATCH
            val controller = DarkEntryController(gateway, frozenSnapshotStore = store)
            controller.load()

            val cancelled =
                assertFailsWith<CancellationException> {
                    controller.submit(
                        kind = DarkEntryKind.LEND,
                        draft = DarkExpressionDraft("100.00"),
                        categoryId = null,
                        accountId = accountId,
                        counterpartyId = counterpartyId,
                        note = "借出",
                    )
                }
            assertEquals("post-dispatch-cancel", cancelled.message)
            val frozen = assertIs<DarkEntryFrozenUnknown.Lending>(controller.frozenUnknown)
            assertEquals(RequestId("req-1"), frozen.requestId)
            assertEquals(ManualLendingBehavior.LEND, frozen.snapshot.behavior)
            assertEquals(10_000L, frozen.snapshot.amount.minorUnits)
            val stored = assertIs<DarkEntryFrozenSnapshot.Lending>(assertNotNull(store.read(ledgerId)))
            assertEquals(RequestId("req-1"), stored.toFrozenUnknown()?.requestId)
            assertFalse(controller.canDismiss)

            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(
                controller.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("100.00"),
                    categoryId = null,
                    accountId = accountId,
                    counterpartyId = counterpartyId,
                ),
            )
            assertEquals(1, gateway.preparedRequestIds.size)
            assertEquals(1, gateway.executedRequestIds.size)
        }

    @Test
    fun postDispatchGenericFailureEntersUnknownAndRetainsFrozenIdentity() =
        runBlocking<Unit> {
            val store = InMemoryDarkEntryFrozenSnapshotStore()
            val gateway = PreparedEntryGateway(ledgerId)
            gateway.options = options
            gateway.store = store
            gateway.mode = PreparedEntryGateway.Mode.FAIL_AFTER_DISPATCH
            val controller = DarkEntryController(gateway, frozenSnapshotStore = store)
            controller.load()

            val outcome = assertIs<DarkEntrySubmitOutcome.UnknownCommit>(refundSubmit(controller))
            assertEquals(UNKNOWN_COMMIT_MESSAGE, outcome.message)
            assertEquals(UNKNOWN_COMMIT_MESSAGE, controller.unknownCommitMessage)
            val frozen = assertIs<DarkEntryFrozenUnknown.Refund>(controller.frozenUnknown)
            assertEquals(RequestId("req-1"), frozen.requestId)
            assertNotNull(store.read(ledgerId))
            assertFalse(controller.canDismiss)
        }

    @Test
    fun frozenRecoveryStaysReachableWhenLoadOptionsFails() =
        runBlocking<Unit> {
            val store = InMemoryDarkEntryFrozenSnapshotStore()
            val snapshot =
                DarkEntryFrozenSnapshot.Refund(
                    ledgerId = ledgerId.value,
                    requestId = "req-frozen",
                    attemptedFingerprint = "sha256:fp",
                )
            store.write(ledgerId, snapshot)
            val gateway = FakeEntryGateway(options)
            gateway.optionsResult = DarkEntryOptionsResult.Unavailable("暂时读不到")
            val controller = DarkEntryController(gateway, frozenSnapshotStore = store)

            // Restored from the store before options load is attempted.
            assertTrue(controller.hasUnknownCommit)
            val loaded = controller.load()
            assertIs<DarkEntryOptionsResult.Unavailable>(loaded)
            assertEquals("暂时读不到", controller.loadError)
            assertNull(controller.options)
            assertTrue(controller.hasUnknownCommit)
            assertEquals(snapshot, controller.frozenSnapshot)
            assertFalse(controller.canDismiss)
            assertIs<DarkEntrySubmitOutcome.UnknownCommit>(refundSubmit(controller))
            assertEquals(0, gateway.requests.size)

            gateway.refundRecheckResult = DarkEntryRecheckResult.Confirmed
            assertEquals(DarkEntryRecheckOutcome.Confirmed, controller.recheckUnknown())
            assertEquals(RequestId("req-frozen") to "sha256:fp", gateway.refundRecheckCalls.single())
            assertNull(controller.frozenUnknown)
            assertNull(controller.unknownCommitMessage)
            assertNull(store.read(ledgerId))
            assertTrue(controller.canDismiss)
        }

    @Test
    fun frozenSnapshotRestoreValidatesVersionLedgerInnerLedgerAndGeneration() =
        runBlocking<Unit> {
            val gateway = FakeEntryGateway(options)
            gateway.currentLedgerId = ledgerId

            val otherLedger =
                DarkEntryFrozenSnapshot.Refund(
                    ledgerId = "ledger-other",
                    requestId = "req-other",
                    attemptedFingerprint = "sha256:fp",
                )
            val wrongLedgerController =
                DarkEntryController(
                    gateway = gateway,
                    initialFrozenSnapshot = otherLedger,
                    ledgerGenerationKey = "gen-1",
                )
            assertNull(wrongLedgerController.frozenUnknown)
            assertTrue(wrongLedgerController.canDismiss)

            val wrongGeneration =
                DarkEntryFrozenSnapshot.Refund(
                    ledgerId = ledgerId.value,
                    requestId = "req-gen",
                    attemptedFingerprint = "sha256:fp",
                    generationKey = "gen-old",
                )
            val wrongGenerationController =
                DarkEntryController(
                    gateway = gateway,
                    initialFrozenSnapshot = wrongGeneration,
                    ledgerGenerationKey = "gen-new",
                )
            assertNull(wrongGenerationController.frozenUnknown)
            assertTrue(wrongGenerationController.canDismiss)

            val mismatchedLending =
                DarkEntryFrozenSnapshot.Lending(
                    ledgerId = ledgerId.value,
                    requestId = "req-inner",
                    snapshot = lendSnapshot().copy(ledgerId = LedgerId("ledger-other")),
                    generationKey = "gen-1",
                )
            val innerMismatchController =
                DarkEntryController(
                    gateway = gateway,
                    initialFrozenSnapshot = mismatchedLending,
                    ledgerGenerationKey = "gen-1",
                )
            assertNull(innerMismatchController.frozenUnknown)
            assertTrue(innerMismatchController.canDismiss)

            val emptyFingerprint =
                DarkEntryFrozenSnapshot.Refund(
                    ledgerId = ledgerId.value,
                    requestId = "req-empty",
                    attemptedFingerprint = "",
                    generationKey = "gen-1",
                )
            val emptyFingerprintController =
                DarkEntryController(
                    gateway = gateway,
                    initialFrozenSnapshot = emptyFingerprint,
                    ledgerGenerationKey = "gen-1",
                )
            assertNull(emptyFingerprintController.frozenUnknown)
            assertTrue(emptyFingerprintController.canDismiss)

            val valid =
                DarkEntryFrozenSnapshot.Refund(
                    ledgerId = ledgerId.value,
                    requestId = "req-valid",
                    attemptedFingerprint = "sha256:fp",
                    generationKey = "gen-1",
                )
            val validController =
                DarkEntryController(
                    gateway = gateway,
                    initialFrozenSnapshot = valid,
                    ledgerGenerationKey = "gen-1",
                )
            assertNotNull(validController.frozenUnknown)
            assertFalse(validController.canDismiss)
            assertEquals(RequestId("req-valid"), validController.frozenUnknown?.requestId)
        }

    @Test
    fun frozenSnapshotCodecSeparatesTagSeparatorsMoneyColonsStrictUtf8AndEmptyFingerprints() {
        val lendBase = lendSnapshot()
        val singleTag =
            DarkEntryFrozenSnapshot.Lending(
                ledgerId = ledgerId.value,
                requestId = "req-tag",
                snapshot = lendBase.copy(tagIds = setOf(TagId("a\u001Fb"))),
                generationKey = "gen-1",
            )
        val twoTags =
            DarkEntryFrozenSnapshot.Lending(
                ledgerId = ledgerId.value,
                requestId = "req-tag",
                snapshot = lendBase.copy(tagIds = setOf(TagId("a"), TagId("b"))),
                generationKey = "gen-1",
            )
        val encodedSingle = singleTag.encode()
        val encodedTwo = twoTags.encode()
        assertTrue(encodedSingle.startsWith("L2"))
        assertNotEquals(encodedSingle, encodedTwo)
        val decodedSingle = assertIs<DarkEntryFrozenSnapshot.Lending>(DarkEntryFrozenSnapshot.decodeOrNull(encodedSingle))
        assertEquals(setOf(TagId("a\u001Fb")), decodedSingle.snapshot.tagIds)
        val decodedTwo = assertIs<DarkEntryFrozenSnapshot.Lending>(DarkEntryFrozenSnapshot.decodeOrNull(encodedTwo))
        assertEquals(setOf(TagId("a"), TagId("b")), decodedTwo.snapshot.tagIds)

        val colonCurrency = CurrencyUnit("A:B", 2)
        val colonSnapshot =
            DarkEntryFrozenSnapshot.Lending(
                ledgerId = ledgerId.value,
                requestId = "req-money",
                snapshot =
                    lendBase.copy(
                        amount = Money.ofMinor(1_234L, colonCurrency),
                        interest = Money.ofMinor(5L, colonCurrency),
                        fee = Money.ofMinor(0L, colonCurrency),
                        totalReceived = Money.ofMinor(1_239L, colonCurrency),
                    ),
                generationKey = "gen-1",
            )
        assertEquals(colonSnapshot, DarkEntryFrozenSnapshot.decodeOrNull(colonSnapshot.encode()))

        val unicodeSnapshot =
            DarkEntryFrozenSnapshot.Refund(
                ledgerId = ledgerId.value,
                requestId = "请求-中文",
                attemptedFingerprint = "指纹-中文",
                generationKey = "代-1",
            )
        assertEquals(unicodeSnapshot, DarkEntryFrozenSnapshot.decodeOrNull(unicodeSnapshot.encode()))

        // Invalid UTF-8 (%FF), malformed sequences and incomplete escapes fail closed.
        assertNull(DarkEntryFrozenSnapshot.decodeOrNull("R2|1ledger|req|%FF|"))
        assertNull(DarkEntryFrozenSnapshot.decodeOrNull("R2|1ledger|req|%C3%28|"))
        assertNull(DarkEntryFrozenSnapshot.decodeOrNull("R2|1ledger|req|%E0%80%80|"))
        assertNull(DarkEntryFrozenSnapshot.decodeOrNull("R2|1ledger|req|%1|"))
        assertNull(DarkEntryFrozenSnapshot.decodeOrNull("R2|1ledger|req|%ZZ|"))

        val emptyFingerprint =
            DarkEntryFrozenSnapshot.Refund(
                ledgerId = ledgerId.value,
                requestId = "req-empty",
                attemptedFingerprint = "",
            )
        assertNull(emptyFingerprint.toFrozenUnknown())
        assertNull(DarkEntryFrozenSnapshot.decodeOrNull(emptyFingerprint.encode()))
    }

    @Test
    fun noteCappingCountsUnicodeCodePointsWithoutSplittingEmoji() {
        val emoji = "\uD83D\uDE00"
        val capped = capDarkEntryNote(emoji.repeat(50))
        assertEquals(40, darkCodePointCount(capped))
        assertEquals(80, capped.length)
        assertEquals(emoji.repeat(40), capped)

        val mixed = capDarkEntryNote("a" + emoji.repeat(50))
        assertEquals(40, darkCodePointCount(mixed))
        assertEquals("a" + emoji.repeat(39), mixed)
        assertEquals("短备注", capDarkEntryNote("短备注"))
    }

    @Test
    fun refundRemainingCaptionMasksWhenAmountMaskingIsEnabled() {
        val candidate = candidate(remainingMinor = 8_000L)
        assertEquals("剩余可退 ¥80.00", darkRefundRemainingCaption(candidate, masked = false))
        val masked = darkRefundRemainingCaption(candidate, masked = true)
        assertEquals("剩余可退 ¥••••", masked)
        assertFalse(masked.contains("80"))
        assertEquals("请选择原支出", darkRefundRemainingCaption(null, masked = true))
    }

    @Test
    fun switchingTypeClearsTypeScopedFieldsAndConsumesOneShotPrefills() =
        runBlocking<Unit> {
            val cleared =
                darkQuickEntryClearTypeScopedFields(
                    previousKind = DarkEntryKind.LEND,
                    nextKind = DarkEntryKind.EXPENSE,
                    selectedCounterpartyId = counterpartyId.value,
                    selectedOriginalTransactionId = originalId.value,
                    destinationAccountId = account2.value,
                    selectedInterestCategoryId = interestCategoryId.value,
                    interestText = "1.00",
                )
            assertNull(cleared.selectedCounterpartyId)
            assertEquals(originalId.value, cleared.selectedOriginalTransactionId)
            assertEquals(account2.value, cleared.destinationAccountId)

            val fromRefund =
                darkQuickEntryClearTypeScopedFields(
                    previousKind = DarkEntryKind.REFUND,
                    nextKind = DarkEntryKind.EXPENSE,
                    selectedCounterpartyId = null,
                    selectedOriginalTransactionId = originalId.value,
                    destinationAccountId = null,
                    selectedInterestCategoryId = null,
                    interestText = "",
                )
            assertNull(fromRefund.selectedOriginalTransactionId)

            val fromTransfer =
                darkQuickEntryClearTypeScopedFields(
                    previousKind = DarkEntryKind.TRANSFER,
                    nextKind = DarkEntryKind.EXPENSE,
                    selectedCounterpartyId = null,
                    selectedOriginalTransactionId = null,
                    destinationAccountId = account2.value,
                    selectedInterestCategoryId = null,
                    interestText = "",
                )
            assertNull(fromTransfer.destinationAccountId)

            val fromCollect =
                darkQuickEntryClearTypeScopedFields(
                    previousKind = DarkEntryKind.COLLECT,
                    nextKind = DarkEntryKind.EXPENSE,
                    selectedCounterpartyId = counterpartyId.value,
                    selectedOriginalTransactionId = null,
                    destinationAccountId = null,
                    selectedInterestCategoryId = interestCategoryId.value,
                    interestText = "2.00",
                )
            assertNull(fromCollect.selectedCounterpartyId)
            assertNull(fromCollect.selectedInterestCategoryId)
            assertEquals("", fromCollect.interestText)

            // Switching back to lending does not resurrect the previous counterparty.
            val back =
                darkQuickEntryClearTypeScopedFields(
                    previousKind = DarkEntryKind.EXPENSE,
                    nextKind = DarkEntryKind.LEND,
                    selectedCounterpartyId = cleared.selectedCounterpartyId,
                    selectedOriginalTransactionId = cleared.selectedOriginalTransactionId,
                    destinationAccountId = cleared.destinationAccountId,
                    selectedInterestCategoryId = cleared.selectedInterestCategoryId,
                    interestText = cleared.interestText,
                )
            assertNull(back.selectedCounterpartyId)

            val gateway = FakeEntryGateway(options)
            val controller =
                DarkEntryController(
                    gateway = gateway,
                    prefillCounterpartyId = counterpartyId,
                    prefillOriginalTransactionId = originalId,
                )
            controller.load()
            // The untouched prefill still works before any type switch.
            assertEquals(
                DarkEntrySubmitOutcome.Success,
                controller.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = accountId,
                ),
            )
            controller.onEntryKindChanged(DarkEntryKind.LEND, DarkEntryKind.EXPENSE)
            val rejectedLend =
                controller.submit(
                    kind = DarkEntryKind.LEND,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = accountId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(rejectedLend).message.contains("往来对象"))

            controller.onEntryKindChanged(DarkEntryKind.REFUND, DarkEntryKind.EXPENSE)
            val rejectedRefund =
                controller.submit(
                    kind = DarkEntryKind.REFUND,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = null,
                    accountId = accountId,
                )
            assertTrue(assertIs<DarkEntrySubmitOutcome.Rejected>(rejectedRefund).message.contains("支出"))
        }

    @Test
    fun counterpartyCreationIsBlockedBySubmitRecheckUnknownAndCreationMutex() =
        runBlocking<Unit> {
            val submitGateway = FakeEntryGateway(options)
            submitGateway.submitGate = CompletableDeferred()
            val submitController = DarkEntryController(submitGateway)
            submitController.load()
            val submitJob =
                async(Dispatchers.Unconfined) {
                    submitController.submit(
                        kind = DarkEntryKind.EXPENSE,
                        draft = DarkExpressionDraft("1.00"),
                        categoryId = expenseCategoryId,
                        accountId = accountId,
                    )
                }
            while (!submitController.submitting) yield()
            val blockedDuringSubmit = submitController.createCounterparty("新往来")
            assertIs<DarkCounterpartyCreateResult.Failed>(blockedDuringSubmit)
            assertEquals(0, submitGateway.createCounterpartyCalls.size)
            submitGateway.submitGate?.complete(Unit)
            assertEquals(DarkEntrySubmitOutcome.Success, submitJob.await())

            val recheckGateway = FakeEntryGateway(options)
            recheckGateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Refund(RequestId("req-block"), "sha256:fp"),
                )
            val recheckController = DarkEntryController(recheckGateway)
            recheckController.load()
            refundSubmit(recheckController)
            val blockedByUnknown = recheckController.createCounterparty("新往来")
            assertIs<DarkCounterpartyCreateResult.Failed>(blockedByUnknown)
            recheckGateway.refundRecheckGate = CompletableDeferred()
            recheckGateway.refundRecheckResult = DarkEntryRecheckResult.Confirmed
            val recheckJob = async(Dispatchers.Unconfined) { recheckController.recheckUnknown() }
            while (!recheckController.rechecking) yield()
            val blockedByRecheck = recheckController.createCounterparty("另一个")
            assertIs<DarkCounterpartyCreateResult.Failed>(blockedByRecheck)
            assertEquals(0, recheckGateway.createCounterpartyCalls.size)
            recheckGateway.refundRecheckGate?.complete(Unit)
            assertEquals(DarkEntryRecheckOutcome.Confirmed, recheckJob.await())

            val createGateway = FakeEntryGateway(options)
            createGateway.createGate = CompletableDeferred()
            val createController = DarkEntryController(createGateway)
            createController.load()
            val createJob = async(Dispatchers.Unconfined) { createController.createCounterparty("新往来") }
            while (!createController.creatingCounterparty) yield()
            assertEquals(
                DarkEntrySubmitOutcome.Busy,
                createController.submit(
                    kind = DarkEntryKind.EXPENSE,
                    draft = DarkExpressionDraft("1.00"),
                    categoryId = expenseCategoryId,
                    accountId = accountId,
                ),
            )
            assertIs<DarkCounterpartyCreateResult.Failed>(createController.createCounterparty("第二个"))
            createGateway.createGate?.complete(Unit)
            assertIs<DarkCounterpartyCreateResult.Created>(createJob.await())
        }

    @Test
    fun onBusyChangedReportsTransitionsSynchronouslyAcrossSubmitRecheckAndFrozen() =
        runBlocking<Unit> {
            val events = mutableListOf<Boolean>()
            val gateway = FakeEntryGateway(options)
            gateway.submitGate = CompletableDeferred()
            val controller = DarkEntryController(gateway, onBusyChanged = { busy -> events += busy })
            controller.load()
            assertFalse(events.last())

            val submitJob =
                async(Dispatchers.Unconfined) {
                    controller.submit(
                        kind = DarkEntryKind.EXPENSE,
                        draft = DarkExpressionDraft("1.00"),
                        categoryId = expenseCategoryId,
                        accountId = accountId,
                    )
                }
            while (!controller.submitting) yield()
            assertTrue(events.last())
            gateway.submitGate?.complete(Unit)
            submitJob.await()
            assertFalse(events.last())

            gateway.submitGate = null
            gateway.submitResult =
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Refund(RequestId("req-busy"), "sha256:fp"),
                )
            refundSubmit(controller)
            assertTrue(controller.hasUnknownCommit)
            assertTrue(events.last())
            gateway.submitResult = DarkEntrySubmitResult.Success
            gateway.refundRecheckResult = DarkEntryRecheckResult.Confirmed
            controller.recheckUnknown()
            assertFalse(events.last())
        }

    @Test
    fun lendingReloadDuringInFlightInspectConvergesWithoutStuckDetailLoading() =
        runBlocking<Unit> {
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            val stale = position(balanceMinor = 100L)
            val fresh = position(balanceMinor = 200L)
            var findCalls = 0
            val gateway =
                object : DarkLendingGateway {
                    override suspend fun listPositions(): DarkLendingPositionsResult =
                        DarkLendingPositionsResult.Loaded(listOf(fresh))

                    override suspend fun findPosition(counterpartyId: CounterpartyId): DarkLendingPositionLookupResult {
                        findCalls += 1
                        return if (findCalls == 1) {
                            started.complete(Unit)
                            gate.await()
                            DarkLendingPositionLookupResult.Found(stale)
                        } else {
                            DarkLendingPositionLookupResult.Found(fresh)
                        }
                    }
                }
            val controller = DarkLendingPositionsController(gateway)
            val pendingInspect = async(Dispatchers.Unconfined) { controller.inspect(counterpartyId) }
            started.await()
            assertTrue(controller.detailLoading)

            val reloaded = controller.load()
            assertIs<DarkLendingPositionsResult.Loaded>(reloaded)
            assertFalse(controller.detailLoading)
            assertEquals(fresh, controller.detail)
            assertEquals(counterpartyId, controller.selectedCounterpartyId)

            gate.complete(Unit)
            pendingInspect.await()
            // The stale response must not overwrite the refreshed detail or restart loading.
            assertEquals(fresh, controller.detail)
            assertFalse(controller.detailLoading)
            assertEquals(2, findCalls)
        }
}
