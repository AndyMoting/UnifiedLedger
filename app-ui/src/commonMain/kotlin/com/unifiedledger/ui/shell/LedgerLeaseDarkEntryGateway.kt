package com.unifiedledger.ui.shell

import com.unifiedledger.application.CounterpartyCommandResult
import com.unifiedledger.application.ManualLendingCommitResolution
import com.unifiedledger.application.ManualLendingRequestSnapshot
import com.unifiedledger.application.ManualRefundCandidatesResult
import com.unifiedledger.application.ManualRefundReceiptCommitResolution
import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile

class LedgerLeaseDarkEntryGateway(
    private val leaseScope: LedgerLeaseScope,
    private val onWriteSuccess: () -> Unit,
) : DarkEntryGateway {
    private data class CachedEntryOptions(
        val generation: Int,
        val ledgerId: LedgerId?,
        val options: DarkEntryOptions,
    )

    @Volatile
    private var cachedOptions: CachedEntryOptions? = null

    override val refundEntryAvailable: Boolean
        get() =
            leaseScope.probe { facade ->
                facade.readManualRefundCandidates != null &&
                    facade.submitEntry?.hasRefundDelegate == true &&
                    facade.resolveManualRefundCommitStatus != null
            } == true

    override val currentLedgerId: LedgerId?
        get() = runCatching { leaseScope.ledgerId }.getOrNull()

    override fun peekCachedOptions(): DarkEntryOptions? {
        val cached = cachedOptions ?: return null
        if (!leaseScope.isCurrentGeneration(cached.generation)) {
            cachedOptions = null
            return null
        }
        val currentId = currentLedgerId
        if (currentId != null && cached.ledgerId != currentId) {
            cachedOptions = null
            return null
        }
        return cached.options
    }

    override suspend fun prewarmOptions() {
        try {
            loadOptions()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Prewarm is best-effort; foreground open falls back to normal loadOptions().
        }
    }

    override fun invalidateOptionsCache() {
        cachedOptions = null
    }

    override suspend fun loadOptions(): DarkEntryOptionsResult {
        val outcome =
            try {
                withContext(Dispatchers.IO) {
                    leaseScope.leasedCurrentGraphSuspend { facade, generation ->
                        if (!leaseScope.isCurrentGeneration(generation)) {
                            DarkEntryOptionsResult.Unavailable(NOT_READY_MESSAGE)
                        } else {
                            readOptions(leaseScope, facade, generation)
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return DarkEntryOptionsResult.Unavailable("暂时读不到账户和分类，请稍后再试")
            }
        return when (outcome) {
            is LeaseOutcome.Completed ->
                if (leaseScope.isCurrentGeneration(outcome.generation)) {
                    val value = outcome.value
                    if (value is DarkEntryOptionsResult.Loaded) {
                        cachedOptions = CachedEntryOptions(outcome.generation, value.options.ledgerId, value.options)
                    }
                    value
                } else {
                    cachedOptions = null
                    DarkEntryOptionsResult.Unavailable(NOT_READY_MESSAGE)
                }
            LeaseOutcome.NotReady -> DarkEntryOptionsResult.Unavailable(NOT_READY_MESSAGE)
        }
    }

    override suspend fun submit(request: DarkEntrySubmitRequest): DarkEntrySubmitResult {
        if (request is DarkEntrySubmitRequest.Transfer && request.sourceAccountId == request.destinationAccountId) {
            return DarkEntrySubmitResult.Rejected("转出和转入账户不能是同一个")
        }
        if (request is DarkEntrySubmitRequest.Refund ||
            request is DarkEntrySubmitRequest.Lend ||
            request is DarkEntrySubmitRequest.Collect
        ) {
            return when (val prepared = prepareSubmission(request)) {
                is DarkEntryPrepareOutcome.Prepared ->
                    executePreparedSubmission(prepared.submission, DarkEntryDispatchTracker())
                is DarkEntryPrepareOutcome.Rejected -> DarkEntrySubmitResult.Rejected(prepared.message)
                DarkEntryPrepareOutcome.Fallback -> DarkEntrySubmitResult.Rejected(NOT_READY_MESSAGE)
            }
        }
        val result = submitPlain(request)
        if (result == DarkEntrySubmitResult.Success) {
            invalidateOptionsCache()
            onWriteSuccess()
        }
        return result
    }

    override suspend fun prepareSubmission(request: DarkEntrySubmitRequest): DarkEntryPrepareOutcome {
        if (request !is DarkEntrySubmitRequest.Refund &&
            request !is DarkEntrySubmitRequest.Lend &&
            request !is DarkEntrySubmitRequest.Collect
        ) {
            return DarkEntryPrepareOutcome.Fallback
        }
        val outcome =
            try {
                withContext(Dispatchers.IO) {
                    leaseScope.leasedCurrentGraph { facade, generation ->
                        if (!leaseScope.isCurrentGeneration(generation)) {
                            DarkEntryPrepareOutcome.Rejected(NOT_READY_MESSAGE)
                        } else {
                            prepareInLease(facade, generation, request)
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return DarkEntryPrepareOutcome.Rejected("这笔账没有保存成功，请稍后再试")
            }
        return when (outcome) {
            is LeaseOutcome.Completed ->
                if (leaseScope.isCurrentGeneration(outcome.generation)) {
                    outcome.value
                } else {
                    DarkEntryPrepareOutcome.Rejected(NOT_READY_MESSAGE)
                }
            LeaseOutcome.NotReady -> DarkEntryPrepareOutcome.Rejected(NOT_READY_MESSAGE)
        }
    }

    override suspend fun executePreparedSubmission(
        prepared: DarkEntryPreparedSubmission,
        tracker: DarkEntryDispatchTracker,
    ): DarkEntrySubmitResult {
        val write =
            prepared.write
                ?: return DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
        tracker.markWaitingForLease()
        val outcome =
            try {
                withContext(Dispatchers.IO) {
                    leaseScope.leasedCurrentGraph { facade, generation ->
                        val sameGraph =
                            leaseScope.isCurrentGeneration(generation) &&
                                (prepared.generation == null || prepared.generation == generation) &&
                                facade.ledgerId == prepared.ledgerId
                        if (!sameGraph) {
                            LeasePreparedOutcome.StaleBeforeDispatch
                        } else {
                            tracker.markValidated()
                            LeasePreparedOutcome.Completed(
                                generation = generation,
                                result = executePreparedWrite(facade, prepared, write, tracker),
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return if (tracker.dispatched) {
                    DarkEntrySubmitResult.UnknownCommit(UNKNOWN_COMMIT_MESSAGE, prepared.frozen)
                } else {
                    DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
                }
            }
        val landed =
            when (outcome) {
                is LeaseOutcome.Completed -> outcome.value
                LeaseOutcome.NotReady -> LeasePreparedOutcome.StaleBeforeDispatch
            }
        return when (landed) {
            LeasePreparedOutcome.StaleBeforeDispatch ->
                if (tracker.dispatched) {
                    DarkEntrySubmitResult.UnknownCommit(UNKNOWN_COMMIT_MESSAGE, prepared.frozen)
                } else {
                    DarkEntrySubmitResult.Rejected(NOT_READY_MESSAGE)
                }
            is LeasePreparedOutcome.Completed -> {
                if (!leaseScope.isCurrentGeneration(landed.generation)) {
                    if (tracker.dispatched) {
                        DarkEntrySubmitResult.UnknownCommit(UNKNOWN_COMMIT_MESSAGE, prepared.frozen)
                    } else {
                        DarkEntrySubmitResult.Rejected(NOT_READY_MESSAGE)
                    }
                } else {
                    if (landed.result == DarkEntrySubmitResult.Success) {
                        invalidateOptionsCache()
                        onWriteSuccess()
                    }
                    landed.result
                }
            }
        }
    }

    override suspend fun loadRefundCandidates(
        pageSize: Int,
        pageOffset: Int,
    ): ManualRefundCandidatesResult {
        if (pageSize <= 0 || pageOffset < 0) return ManualRefundCandidatesResult.Unavailable
        return leasedRead(
            notReady = { ManualRefundCandidatesResult.Unavailable },
            failed = { ManualRefundCandidatesResult.Unavailable },
        ) { facade, _ ->
            val port =
                facade.readManualRefundCandidates
                    ?: return@leasedRead ManualRefundCandidatesResult.Unavailable
            port.readPage(facade.ledgerId, pageSize, pageOffset)
        }
    }

    override suspend fun recheckRefund(
        requestId: RequestId,
        attemptedFingerprint: String,
    ): DarkEntryRecheckResult {
        val result =
            leasedRead(
                notReady = { DarkEntryRecheckResult.Unavailable },
                failed = { DarkEntryRecheckResult.Unavailable },
            ) { facade, _ ->
                val resolver =
                    facade.resolveManualRefundCommitStatus
                        ?: return@leasedRead DarkEntryRecheckResult.Unavailable
                when (resolver.resolve(facade.ledgerId, requestId, attemptedFingerprint)) {
                    is ManualRefundReceiptCommitResolution.MatchingReceipt ->
                        DarkEntryRecheckResult.Confirmed
                    ManualRefundReceiptCommitResolution.SnapshotConflict ->
                        DarkEntryRecheckResult.SnapshotConflict
                    ManualRefundReceiptCommitResolution.Absent -> DarkEntryRecheckResult.Absent
                    ManualRefundReceiptCommitResolution.Unavailable ->
                        DarkEntryRecheckResult.Unavailable
                }
            }
        if (result == DarkEntryRecheckResult.Confirmed) onWriteSuccess()
        return result
    }

    override suspend fun recheckLending(
        requestId: RequestId,
        snapshot: ManualLendingRequestSnapshot,
    ): DarkEntryRecheckResult {
        val result =
            leasedRead(
                notReady = { DarkEntryRecheckResult.Unavailable },
                failed = { DarkEntryRecheckResult.Unavailable },
            ) { facade, _ ->
                val resolver =
                    facade.resolveLendingCommitStatus
                        ?: return@leasedRead DarkEntryRecheckResult.Unavailable
                when (resolver.resolve(facade.ledgerId, requestId, snapshot)) {
                    is ManualLendingCommitResolution.MatchingReceipt ->
                        DarkEntryRecheckResult.Confirmed
                    ManualLendingCommitResolution.SnapshotConflict ->
                        DarkEntryRecheckResult.SnapshotConflict
                    ManualLendingCommitResolution.Absent -> DarkEntryRecheckResult.Absent
                    ManualLendingCommitResolution.Unavailable -> DarkEntryRecheckResult.Unavailable
                }
            }
        if (result == DarkEntryRecheckResult.Confirmed) onWriteSuccess()
        return result
    }

    override suspend fun createCounterparty(name: String): DarkCounterpartyCreateResult {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return DarkCounterpartyCreateResult.Failed("名称不能为空")
        val result =
            leasedRead(
                notReady = { DarkCounterpartyCreateResult.Failed(NOT_READY_MESSAGE) },
                failed = { DarkCounterpartyCreateResult.Failed("新建往来对象失败，请稍后再试") },
            ) { facade, _ ->
                val commands =
                    facade.counterpartyCommands
                        ?: return@leasedRead DarkCounterpartyCreateResult.Failed("当前暂不支持新建往来对象")
                when (val commandResult = commands.create.execute(facade.ledgerId, trimmed)) {
                    is CounterpartyCommandResult.Created ->
                        DarkCounterpartyCreateResult.Created(
                            commandResult.counterparty.id,
                            commandResult.counterparty.name,
                        )
                    is CounterpartyCommandResult.NoChange ->
                        DarkCounterpartyCreateResult.Created(
                            commandResult.counterparty.id,
                            commandResult.counterparty.name,
                        )
                    is CounterpartyCommandResult.Rejected ->
                        DarkCounterpartyCreateResult.Failed(domainViolationMessage(commandResult.violation))
                    is CounterpartyCommandResult.Renamed,
                    is CounterpartyCommandResult.ActiveChanged,
                    -> DarkCounterpartyCreateResult.Failed("新建往来对象失败，请稍后再试")
                }
            }
        if (result is DarkCounterpartyCreateResult.Created) {
            invalidateOptionsCache()
            onWriteSuccess()
        }
        return result
    }

    /**
     * Acquire-first operation lease on [Dispatchers.IO] with cancellation propagation and a
     * generation re-check on the caller side before the result is allowed to land.
     */
    private suspend fun <T> leasedRead(
        notReady: () -> T,
        failed: () -> T,
        block: (P503LedgerFacade, Int) -> T,
    ): T {
        val outcome =
            try {
                withContext(Dispatchers.IO) {
                    leaseScope.leasedCurrentGraph { facade, generation ->
                        if (!leaseScope.isCurrentGeneration(generation)) notReady() else block(facade, generation)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return failed()
            }
        return when (outcome) {
            is LeaseOutcome.Completed ->
                if (leaseScope.isCurrentGeneration(outcome.generation)) outcome.value else notReady()
            LeaseOutcome.NotReady -> notReady()
        }
    }

    private suspend fun submitPlain(request: DarkEntrySubmitRequest): DarkEntrySubmitResult {
        val outcome =
            try {
                withContext(Dispatchers.IO) {
                    leaseScope.leasedCurrentGraph { facade, generation ->
                        if (!leaseScope.isCurrentGeneration(generation)) {
                            DarkEntrySubmitResult.Rejected(NOT_READY_MESSAGE)
                        } else {
                            submitInLease(facade, request)
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
            }
        return when (outcome) {
            is LeaseOutcome.Completed ->
                if (leaseScope.isCurrentGeneration(outcome.generation)) {
                    outcome.value
                } else {
                    DarkEntrySubmitResult.Rejected(NOT_READY_MESSAGE)
                }
            LeaseOutcome.NotReady -> DarkEntrySubmitResult.Rejected(NOT_READY_MESSAGE)
        }
    }
}

private sealed interface LeasePreparedOutcome {
    data object StaleBeforeDispatch : LeasePreparedOutcome

    data class Completed(
        val generation: Int,
        val result: DarkEntrySubmitResult,
    ) : LeasePreparedOutcome
}
