package com.unifiedledger.ui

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
import com.unifiedledger.ui.shell.DarkEntryRecheckResult
import com.unifiedledger.ui.shell.DarkEntrySubmitRequest
import com.unifiedledger.ui.shell.DarkEntrySubmitResult
import com.unifiedledger.ui.shell.DarkEntryTagOption
import com.unifiedledger.ui.shell.DarkExpressionDraft
import com.unifiedledger.ui.shell.UNKNOWN_COMMIT_MESSAGE
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlin.time.Instant

internal val darkEntryCny = CurrencyUnit("CNY", 2)
internal val darkEntryLedgerId = LedgerId("ledger-refund-lending")
internal val darkEntryOriginalId = TransactionId("tx-original")
internal val darkEntryCounterpartyId = CounterpartyId("cp-1")
internal val darkEntryAccountId = AccountId("a1")
internal val darkEntryAccount2 = AccountId("a2")
internal val darkEntryExpenseCategoryId = CategoryId("c-expense")
internal val darkEntryInterestCategoryId = CategoryId("c-interest")
internal val darkEntryTagId = TagId("tag-1")
internal val darkEntryMerchantId = MerchantId("merchant-1")
internal val darkEntryArrivedAt = Instant.parse("2026-03-01T03:00:00Z")

internal fun darkEntryOptions(): DarkEntryOptions =
    DarkEntryOptions(
        currency = darkEntryCny,
        accounts =
            listOf(
                DarkEntryAccountOption(darkEntryAccountId, "现金"),
                DarkEntryAccountOption(darkEntryAccount2, "银行卡"),
            ),
        expenseCategories = listOf(DarkEntryCategoryOption(darkEntryExpenseCategoryId, "餐饮")),
        incomeCategories = listOf(DarkEntryCategoryOption(darkEntryInterestCategoryId, "利息")),
        todayText = "2026-03-01",
        ledgerId = darkEntryLedgerId,
        lendingAccounts =
            listOf(
                DarkEntryAccountOption(darkEntryAccountId, "现金"),
                DarkEntryAccountOption(darkEntryAccount2, "银行卡"),
            ),
        interestCategories = listOf(DarkEntryCategoryOption(darkEntryInterestCategoryId, "利息")),
        counterparties = listOf(DarkEntryCounterpartyOption(darkEntryCounterpartyId, "往来甲")),
        activeTags = listOf(DarkEntryTagOption(darkEntryTagId, "日常")),
        activeMerchants = listOf(DarkEntryMerchantOption(darkEntryMerchantId, "商家甲")),
        refundAvailable = true,
        lendingAvailable = true,
    )

internal class DarkEntryFakeGateway(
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

internal class DarkEntryPreparedGateway(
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

    override suspend fun loadOptions(): DarkEntryOptionsResult = DarkEntryOptionsResult.Loaded(checkNotNull(options))

    override suspend fun submit(request: DarkEntrySubmitRequest): DarkEntrySubmitResult = DarkEntrySubmitResult.Success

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

internal fun darkRefundCandidate(
    remainingMinor: Long = 8_000L,
): ManualRefundCandidate =
    ManualRefundCandidate(
        transactionId = darkEntryOriginalId,
        occurredAt = Instant.parse("2026-02-01T00:00:00Z"),
        categoryId = darkEntryExpenseCategoryId,
        categoryName = "餐饮",
        structuralCap = Money.ofMinor(10_000L, darkEntryCny),
        remaining = Money.ofMinor(remainingMinor, darkEntryCny),
    )

internal fun darkEntryLendSnapshot(
    requestId: String = "req-lend-1",
    behavior: ManualLendingBehavior = ManualLendingBehavior.LEND,
): ManualLendingRequestSnapshot =
    ManualLendingRequestSnapshot(
        ledgerId = darkEntryLedgerId,
        behavior = behavior,
        counterpartyId = darkEntryCounterpartyId,
        principalAccountId = darkEntryAccountId,
        amount = Money.ofMinor(10_000L, darkEntryCny),
        interest = Money.ofMinor(0L, darkEntryCny),
        fee = Money.ofMinor(0L, darkEntryCny),
        totalReceived = if (behavior == ManualLendingBehavior.COLLECT) Money.ofMinor(10_000L, darkEntryCny) else null,
        interestCategoryId = if (behavior == ManualLendingBehavior.COLLECT) darkEntryInterestCategoryId else null,
        occurredAt = darkEntryArrivedAt,
        note = "借出",
    )

internal suspend fun darkRefundSubmit(controller: DarkEntryController) =
    controller.submit(
        kind = DarkEntryKind.REFUND,
        draft = DarkExpressionDraft("5.00"),
        categoryId = null,
        accountId = darkEntryAccountId,
        originalTransactionId = darkEntryOriginalId,
    )
