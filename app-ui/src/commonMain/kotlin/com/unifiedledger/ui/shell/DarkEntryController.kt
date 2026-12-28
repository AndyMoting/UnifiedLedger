package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.EntryExpressionEvaluator
import com.unifiedledger.application.ManualRefundCandidatesResult
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.domain.OriginalAmountResult
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.validateOriginalAmountInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlin.time.Instant
import com.unifiedledger.domain.CounterpartyId as DomainCounterpartyId

class DarkEntryController(
    private val gateway: DarkEntryGateway,
    private val evaluator: EntryExpressionEvaluator = EntryExpressionEvaluator(),
    val prefillOriginalTransactionId: TransactionId? = null,
    val prefillCounterpartyId: DomainCounterpartyId? = null,
    val prefillAccountId: AccountId? = null,
    initialFrozenSnapshot: DarkEntryFrozenSnapshot? = null,
    private val frozenSnapshotStore: DarkEntryFrozenSnapshotStore? = null,
    private val onFrozenSnapshotChanged: (DarkEntryFrozenSnapshot?) -> Unit = {},
    private val ledgerGenerationKey: String = "",
    private val onBusyChanged: ((Boolean) -> Unit)? = null,
    initialOptions: DarkEntryOptions? = gateway.peekCachedOptions(),
) {
    var options by mutableStateOf<DarkEntryOptions?>(initialOptions)
        private set
    var loading by mutableStateOf(false)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var submitting by mutableStateOf(false)
        private set
    var rechecking by mutableStateOf(false)
        private set
    var creatingCounterparty by mutableStateOf(false)
        private set
    var unknownCommitMessage by mutableStateOf<String?>(null)
        private set
    var frozenUnknown by mutableStateOf<DarkEntryFrozenUnknown?>(null)
        private set
    var recheckMessage by mutableStateOf<String?>(null)
        private set

    private val submitMutex = Mutex()
    private val recheckMutex = Mutex()
    private val createCounterpartyMutex = Mutex()
    private var frozenLedgerId: LedgerId? = null
    private var frozenFromSnapshot: Boolean = false
    private var temporaryFrozen: DarkEntryFrozenUnknown? = null
    private var temporaryFrozenLedgerId: LedgerId? = null
    private var activePrefillOriginalTransactionId: TransactionId? = prefillOriginalTransactionId
    private var activePrefillCounterpartyId: DomainCounterpartyId? = prefillCounterpartyId

    init {
        restoreFrozenSnapshot(initialFrozenSnapshot)
        if (frozenUnknown == null) {
            frozenSnapshotStore?.readPending()?.let { snapshot ->
                restoreFrozenSnapshotInternal(
                    snapshot = snapshot,
                    currentLedgerId = resolveCurrentLedgerId(),
                    requireLedgerMatch = false,
                )
            }
        }
        notifyBusy()
    }

    val isSubmitting: Boolean
        get() = submitting

    /** True whenever any controller write operation (submit, recheck, counterparty create, frozen) is active. */
    val isBusy: Boolean
        get() = submitting || rechecking || creatingCounterparty || hasUnknownCommit

    /** True whenever an unresolved submission must block dismissal and reset. */
    val hasUnknownCommit: Boolean
        get() = frozenUnknown != null || unknownCommitMessage != null

    /** Unified dismissal predicate for toolbar close, cancel and reset affordances. */
    val canDismiss: Boolean
        get() = !submitting && !creatingCounterparty && !hasUnknownCommit

    val frozenSnapshot: DarkEntryFrozenSnapshot?
        get() =
            frozenUnknown?.toSnapshot(frozenLedgerId, ledgerGenerationKey)
                ?: temporaryFrozen?.toSnapshot(temporaryFrozenLedgerId, ledgerGenerationKey)

    /**
     * Rehydrates a filtered frozen snapshot without minting any request id. Idempotent: an existing
     * frozen identity is never overwritten by a late restore.
     */
    fun restoreFrozenSnapshot(snapshot: DarkEntryFrozenSnapshot?) {
        restoreFrozenSnapshotInternal(
            snapshot = snapshot,
            currentLedgerId = resolveCurrentLedgerId(),
            requireLedgerMatch = false,
        )
    }

    private fun resolveCurrentLedgerId(): LedgerId? = options?.ledgerId ?: gateway.currentLedgerId

    /**
     * Strict restore validation order: parse/validate version and fields, verify the current
     * ledger id (when known or required), verify the outer/inner ledger ids agree, verify the
     * ledger generation, and only then activate the frozen recovery lock.
     */
    private fun restoreFrozenSnapshotInternal(
        snapshot: DarkEntryFrozenSnapshot?,
        currentLedgerId: LedgerId?,
        requireLedgerMatch: Boolean,
    ): Boolean {
        if (snapshot == null) return false
        if (frozenUnknown != null) return true
        // 1. Parse & validate version/fields before trusting any identity.
        val frozen = snapshot.toFrozenUnknown() ?: return false
        val storedLedger = snapshot.ledgerId ?: return false
        if (storedLedger.isEmpty()) return false
        // 2. Verify the current ledger id is non-null when known/required, and matches the snapshot.
        if (requireLedgerMatch || currentLedgerId != null) {
            val current = currentLedgerId ?: return false
            if (storedLedger != current.value) return false
        }
        // 3. Verify outer and inner ledger ids match (lending carries its own ledger id).
        if (snapshot is DarkEntryFrozenSnapshot.Lending) {
            if (storedLedger != snapshot.snapshot.ledgerId.value) return false
        }
        // 4. Verify the ledger generation key matches this controller's generation.
        if (snapshot.generationKey != ledgerGenerationKey) return false
        // 5. Activate the frozen recovery lock.
        frozenUnknown = frozen
        frozenLedgerId = LedgerId(storedLedger)
        frozenFromSnapshot = true
        unknownCommitMessage = UNKNOWN_COMMIT_MESSAGE
        recheckMessage = null
        notifyBusy()
        return true
    }

    private fun validateRestoredSnapshotAgainstCurrentLedger(currentLedgerId: LedgerId?) {
        if (frozenUnknown == null || !frozenFromSnapshot) return
        val storedLedger = frozenSnapshot?.ledgerId
        if (currentLedgerId == null || storedLedger == null || storedLedger != currentLedgerId.value) {
            clearFrozenState()
        }
    }

    suspend fun load(): DarkEntryOptionsResult {
        if (options == null) {
            loading = true
        }
        loadError = null
        // Restore the frozen identity before touching options: recovery must stay reachable even
        // when loadOptions() fails.
        if (frozenUnknown == null) {
            frozenSnapshotStore?.readPending()?.let { snapshot ->
                restoreFrozenSnapshotInternal(
                    snapshot = snapshot,
                    currentLedgerId = resolveCurrentLedgerId(),
                    requireLedgerMatch = false,
                )
            }
        }
        val result =
            try {
                gateway.loadOptions()
            } catch (cancelled: CancellationException) {
                loading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkEntryOptionsResult.Unavailable("暂时读不到账户和分类，请稍后再试")
            }
        loading = false
        when (result) {
            is DarkEntryOptionsResult.Loaded -> {
                options = result.options
                if (frozenUnknown == null) {
                    frozenSnapshotStore?.read(result.options.ledgerId)?.let { snapshot ->
                        restoreFrozenSnapshotInternal(
                            snapshot = snapshot,
                            currentLedgerId = result.options.ledgerId,
                            requireLedgerMatch = true,
                        )
                    }
                } else {
                    validateRestoredSnapshotAgainstCurrentLedger(result.options.ledgerId)
                }
            }
            is DarkEntryOptionsResult.Unavailable -> {
                if (options == null) {
                    loadError = result.message
                }
            }
        }
        notifyBusy()
        return result
    }

    /** Reloads the current account/category options after the catalog changed elsewhere. */
    suspend fun reload(): DarkEntryOptionsResult = load()

    /**
     * Clears every controller state for an explicit ledger switch or a fresh sheet. An unresolved
     * UnknownCommit keeps the controller locked: frozen identity is never dropped by reset.
     */
    fun reset() {
        if (!canDismiss || rechecking) return
        options = null
        loading = false
        loadError = null
        clearFrozenState()
    }

    /**
     * Notification from the form when the entry type changes. One-shot navigation prefill values
     * belong to the type that opened the sheet: once the user switches away they are consumed and
     * never resurrected by switching back.
     */
    fun onEntryKindChanged(
        previousKind: DarkEntryKind,
        nextKind: DarkEntryKind,
    ) {
        val leftLending =
            previousKind == DarkEntryKind.LEND || previousKind == DarkEntryKind.COLLECT
        if (leftLending) {
            activePrefillCounterpartyId = null
        }
        if (previousKind == DarkEntryKind.REFUND && nextKind != DarkEntryKind.REFUND) {
            activePrefillOriginalTransactionId = null
        }
    }

    fun preview(draft: DarkExpressionDraft): DarkEntryAmountPreview {
        val currentOptions =
            options
                ?: return DarkEntryAmountPreview.Invalid(NOT_READY_MESSAGE)
        if (draft.expression.isBlank()) return DarkEntryAmountPreview.Empty
        return when (val result = draft.evaluate(currentOptions.currency, evaluator)) {
            is EntryExpressionEvaluator.Result.Valid ->
                DarkEntryAmountPreview.Valid(Money.ofMinor(result.minorUnits, currentOptions.currency))
            is EntryExpressionEvaluator.Result.Invalid ->
                DarkEntryAmountPreview.Invalid(darkExpressionErrorMessage(result.code))
        }
    }

    /** Preview alias for the optional COLLECT interest input; blank reads as a real 0.00. */
    fun previewInterest(draft: DarkExpressionDraft): DarkEntryAmountPreview {
        val currentOptions =
            options
                ?: return DarkEntryAmountPreview.Invalid(NOT_READY_MESSAGE)
        if (draft.expression.isBlank()) {
            return DarkEntryAmountPreview.Valid(Money.ofMinor(0L, currentOptions.currency))
        }
        return preview(draft)
    }

    suspend fun submit(
        kind: DarkEntryKind,
        draft: DarkExpressionDraft,
        categoryId: CategoryId?,
        accountId: AccountId?,
        destinationAccountId: AccountId? = null,
        note: String = "",
        originalTransactionId: TransactionId? = null,
        arrivedAt: Instant? = null,
        counterpartyId: DomainCounterpartyId? = null,
        interestDraft: DarkExpressionDraft = DarkExpressionDraft(),
        interestCategoryId: CategoryId? = null,
        tagIds: Set<TagId> = emptySet(),
        merchantId: MerchantId? = null,
        refundRemainingMinorUnits: Long? = null,
        originalAmountInfo: OriginalAmountInfo? = null,
        recurringTarget: com.unifiedledger.application.RecurringBillSuggestionTarget? = null,
    ): DarkEntrySubmitOutcome {
        if (!submitMutex.tryLock()) return DarkEntrySubmitOutcome.Busy
        try {
            if (creatingCounterparty) return DarkEntrySubmitOutcome.Busy
            frozenUnknown?.let {
                return DarkEntrySubmitOutcome.UnknownCommit(unknownCommitMessage ?: UNKNOWN_COMMIT_MESSAGE)
            }
            unknownCommitMessage?.let { return DarkEntrySubmitOutcome.UnknownCommit(it) }
            if (rechecking) return DarkEntrySubmitOutcome.Busy
            val currentOptions = options ?: return DarkEntrySubmitOutcome.Rejected(NOT_READY_MESSAGE)
            if (recurringTarget != null && kind != DarkEntryKind.EXPENSE) {
                return DarkEntrySubmitOutcome.Rejected("周期账单建议仅限确认该笔支出；如需其他类型，请重新打开普通记账。")
            }
            if (originalAmountInfo != null) {
                val validation = validateOriginalAmountInfo(originalAmountInfo)
                if (validation is OriginalAmountResult.Failure) {
                    return DarkEntrySubmitOutcome.Rejected(darkOriginalAmountViolationMessage(validation.violation))
                }
            }
            if (kind == DarkEntryKind.REFUND && !currentOptions.refundAvailable) {
                return DarkEntrySubmitOutcome.Rejected("当前暂不支持退款到账，请稍后再试")
            }
            if ((kind == DarkEntryKind.LEND || kind == DarkEntryKind.COLLECT) && !currentOptions.lendingAvailable) {
                return DarkEntrySubmitOutcome.Rejected("当前暂不支持借贷记账，请稍后再试")
            }
            val money =
                when (val previewResult = preview(draft)) {
                    DarkEntryAmountPreview.Empty -> return DarkEntrySubmitOutcome.Rejected("请先输入金额")
                    is DarkEntryAmountPreview.Invalid -> return DarkEntrySubmitOutcome.Rejected(previewResult.message)
                    is DarkEntryAmountPreview.Valid -> previewResult.money
                }
            if (money.minorUnits <= 0L) return DarkEntrySubmitOutcome.Rejected("金额要大于 0")
            val request =
                when (kind) {
                    DarkEntryKind.EXPENSE -> {
                        if (categoryId == null || accountId == null) {
                            return DarkEntrySubmitOutcome.Rejected("请选择分类和账户")
                        }
                        if (!isSelectableAccount(currentOptions, kind, accountId)) {
                            return DarkEntrySubmitOutcome.Rejected("请选择有效的账户")
                        }
                        DarkEntrySubmitRequest.Expense(money, categoryId, accountId, note, tagIds, merchantId, originalAmountInfo, recurringTarget)
                    }
                    DarkEntryKind.INCOME -> {
                        if (categoryId == null || accountId == null) {
                            return DarkEntrySubmitOutcome.Rejected("请选择分类和账户")
                        }
                        if (!isSelectableAccount(currentOptions, kind, accountId)) {
                            return DarkEntrySubmitOutcome.Rejected("请选择有效的账户")
                        }
                        DarkEntrySubmitRequest.Income(money, categoryId, accountId, note, tagIds, merchantId, originalAmountInfo)
                    }
                    DarkEntryKind.TRANSFER -> {
                        if (accountId == null || destinationAccountId == null) {
                            return DarkEntrySubmitOutcome.Rejected("请选择转出和转入账户")
                        }
                        if (accountId == destinationAccountId) {
                            return DarkEntrySubmitOutcome.Rejected("转出和转入账户不能是同一个")
                        }
                        if (!isSelectableAccount(currentOptions, kind, accountId)) {
                            return DarkEntrySubmitOutcome.Rejected("请选择有效的转出账户")
                        }
                        if (!isSelectableAccount(currentOptions, kind, destinationAccountId)) {
                            return DarkEntrySubmitOutcome.Rejected("请选择有效的转入账户")
                        }
                        DarkEntrySubmitRequest.Transfer(money, accountId, destinationAccountId, note, originalAmountInfo)
                    }
                    DarkEntryKind.REFUND -> {
                        val original =
                            originalTransactionId ?: activePrefillOriginalTransactionId
                                ?: return DarkEntrySubmitOutcome.Rejected("请选择要退款的支出")
                        val destination =
                            destinationAccountId ?: accountId
                                ?: return DarkEntrySubmitOutcome.Rejected("请选择到账账户")
                        if (!isSelectableAccount(currentOptions, kind, destination)) {
                            return DarkEntrySubmitOutcome.Rejected("请选择本人名下的有效到账账户")
                        }
                        if (refundRemainingMinorUnits != null) {
                            if (refundRemainingMinorUnits <= 0L) {
                                return DarkEntrySubmitOutcome.Rejected("原交易已无可退金额")
                            }
                            if (money.minorUnits > refundRemainingMinorUnits) {
                                return DarkEntrySubmitOutcome.Rejected("退款金额超过剩余可退金额")
                            }
                        }
                        DarkEntrySubmitRequest.Refund(original, money, destination, arrivedAt)
                    }
                    DarkEntryKind.LEND -> {
                        val counterparty =
                            counterpartyId ?: activePrefillCounterpartyId
                                ?: return DarkEntrySubmitOutcome.Rejected("请选择往来对象")
                        val funding =
                            accountId
                                ?: return DarkEntrySubmitOutcome.Rejected("请选择借出账户")
                        if (!isSelectableAccount(currentOptions, kind, funding)) {
                            return DarkEntrySubmitOutcome.Rejected("请选择本人名下的资产账户")
                        }
                        DarkEntrySubmitRequest.Lend(
                            counterpartyId = counterparty,
                            fundingAccountId = funding,
                            amount = money,
                            note = note,
                            tagIds = tagIds,
                            merchantId = merchantId,
                            occurredAt = arrivedAt,
                            originalAmountInfo = originalAmountInfo,
                        )
                    }
                    DarkEntryKind.COLLECT -> {
                        val counterparty =
                            counterpartyId ?: activePrefillCounterpartyId
                                ?: return DarkEntrySubmitOutcome.Rejected("请选择往来对象")
                        val destination =
                            destinationAccountId ?: accountId
                                ?: return DarkEntrySubmitOutcome.Rejected("请选择收回账户")
                        if (!isSelectableAccount(currentOptions, kind, destination)) {
                            return DarkEntrySubmitOutcome.Rejected("请选择本人名下的资产账户")
                        }
                        val interest =
                            when (val parsedInterest = parseInterest(currentOptions, interestDraft)) {
                                is InterestParse.Invalid -> return DarkEntrySubmitOutcome.Rejected(parsedInterest.message)
                                is InterestParse.Valid -> parsedInterest.money
                            }
                        if (interest.minorUnits < 0L) return DarkEntrySubmitOutcome.Rejected("利息不能是负数")
                        val selectedInterestCategory =
                            interestCategoryId ?: return DarkEntrySubmitOutcome.Rejected("请选择利息分类")
                        if (
                            currentOptions.interestCategories.isNotEmpty() &&
                            currentOptions.interestCategories.none { it.categoryId == selectedInterestCategory }
                        ) {
                            return DarkEntrySubmitOutcome.Rejected("请选择有效的利息分类")
                        }
                        if (checkedAddMinor(money.minorUnits, interest.minorUnits) == null) {
                            return DarkEntrySubmitOutcome.Rejected("金额太大了")
                        }
                        DarkEntrySubmitRequest.Collect(
                            counterpartyId = counterparty,
                            destinationAccountId = destination,
                            principal = money,
                            interest = interest,
                            interestCategoryId = selectedInterestCategory,
                            note = note,
                            tagIds = tagIds,
                            merchantId = merchantId,
                            occurredAt = arrivedAt,
                            originalAmountInfo = originalAmountInfo,
                        )
                    }
                }
            submitting = true
            notifyBusy()
            return try {
                submitRequest(request, currentOptions)
            } finally {
                submitting = false
                notifyBusy()
            }
        } finally {
            submitMutex.unlock()
        }
    }

    private suspend fun submitRequest(
        request: DarkEntrySubmitRequest,
        currentOptions: DarkEntryOptions,
    ): DarkEntrySubmitOutcome {
        val preparedOutcome =
            try {
                when (request) {
                    is DarkEntrySubmitRequest.Refund,
                    is DarkEntrySubmitRequest.Lend,
                    is DarkEntrySubmitRequest.Collect,
                    -> gateway.prepareSubmission(request)
                    else -> DarkEntryPrepareOutcome.Fallback
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkEntryPrepareOutcome.Rejected("这笔账没有保存成功，请稍后再试")
            }
        return when (preparedOutcome) {
            is DarkEntryPrepareOutcome.Rejected ->
                DarkEntrySubmitOutcome.Rejected(preparedOutcome.message)
            DarkEntryPrepareOutcome.Fallback -> submitLegacy(request, currentOptions)
            is DarkEntryPrepareOutcome.Prepared ->
                submitPrepared(preparedOutcome.submission)
        }
    }

    private suspend fun submitLegacy(
        request: DarkEntrySubmitRequest,
        currentOptions: DarkEntryOptions,
    ): DarkEntrySubmitOutcome {
        val result =
            try {
                gateway.submit(request)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
            }
        return when (result) {
            DarkEntrySubmitResult.Success -> DarkEntrySubmitOutcome.Success
            is DarkEntrySubmitResult.Rejected -> DarkEntrySubmitOutcome.Rejected(result.message)
            is DarkEntrySubmitResult.UnknownCommit -> {
                result.frozen?.let { frozen ->
                    recordFrozen(frozen = frozen, ledgerId = currentOptions.ledgerId)
                }
                unknownCommitMessage = result.message
                notifyBusy()
                DarkEntrySubmitOutcome.UnknownCommit(result.message)
            }
        }
    }

    private suspend fun submitPrepared(prepared: DarkEntryPreparedSubmission): DarkEntrySubmitOutcome {
        val tracker = DarkEntryDispatchTracker()
        recordTemporaryFreeze(prepared)
        val result =
            try {
                gateway.executePreparedSubmission(prepared, tracker)
            } catch (cancelled: CancellationException) {
                if (tracker.dispatched) {
                    promoteTemporaryFreezeToUnknown(prepared)
                } else {
                    releaseTemporaryFreeze()
                }
                throw cancelled
            } catch (failure: Exception) {
                if (tracker.dispatched) {
                    promoteTemporaryFreezeToUnknown(prepared)
                    return DarkEntrySubmitOutcome.UnknownCommit(UNKNOWN_COMMIT_MESSAGE)
                }
                releaseTemporaryFreeze()
                return DarkEntrySubmitOutcome.Rejected("这笔账没有保存成功，请稍后再试")
            }
        return when (result) {
            DarkEntrySubmitResult.Success -> {
                releaseTemporaryFreeze()
                DarkEntrySubmitOutcome.Success
            }
            is DarkEntrySubmitResult.Rejected -> {
                releaseTemporaryFreeze()
                DarkEntrySubmitOutcome.Rejected(result.message)
            }
            is DarkEntrySubmitResult.UnknownCommit -> {
                promoteTemporaryFreezeToUnknown(prepared)
                DarkEntrySubmitOutcome.UnknownCommit(UNKNOWN_COMMIT_MESSAGE)
            }
        }
    }

    private fun recordTemporaryFreeze(prepared: DarkEntryPreparedSubmission) {
        val snapshot = prepared.frozen.toSnapshot(prepared.ledgerId, ledgerGenerationKey)
        temporaryFrozen = prepared.frozen
        temporaryFrozenLedgerId = prepared.ledgerId
        onFrozenSnapshotChanged(snapshot)
        frozenSnapshotStore?.write(prepared.ledgerId, snapshot)
    }

    private fun releaseTemporaryFreeze() {
        val ledgerId = temporaryFrozenLedgerId
        val hadTemporary = temporaryFrozen != null
        temporaryFrozen = null
        temporaryFrozenLedgerId = null
        if (hadTemporary) {
            onFrozenSnapshotChanged(null)
            frozenSnapshotStore?.write(ledgerId, null)
        }
    }

    private fun promoteTemporaryFreezeToUnknown(prepared: DarkEntryPreparedSubmission) {
        temporaryFrozen = null
        temporaryFrozenLedgerId = null
        recordFrozen(frozen = prepared.frozen, ledgerId = prepared.ledgerId)
        unknownCommitMessage = UNKNOWN_COMMIT_MESSAGE
        notifyBusy()
    }

    /**
     * Explicit manual re-check of a frozen UnknownCommit. Never mints a request id and never
     * retries the write; only a confirmed receipt clears the frozen state.
     */
    suspend fun recheckUnknown(): DarkEntryRecheckOutcome {
        if (!recheckMutex.tryLock()) return DarkEntryRecheckOutcome.Busy
        try {
            if (submitting || creatingCounterparty) return DarkEntryRecheckOutcome.Busy
            val frozen = frozenUnknown ?: return DarkEntryRecheckOutcome.Idle
            rechecking = true
            recheckMessage = null
            notifyBusy()
            val result =
                try {
                    when (frozen) {
                        is DarkEntryFrozenUnknown.Refund ->
                            gateway.recheckRefund(frozen.requestId, frozen.attemptedFingerprint)
                        is DarkEntryFrozenUnknown.Lending ->
                            gateway.recheckLending(frozen.requestId, frozen.snapshot)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkEntryRecheckResult.Unavailable
                } finally {
                    rechecking = false
                    notifyBusy()
                }
            return when (result) {
                DarkEntryRecheckResult.Confirmed -> {
                    clearFrozenState()
                    recheckMessage = DARK_RECHECK_CONFIRMED_MESSAGE
                    DarkEntryRecheckOutcome.Confirmed
                }
                DarkEntryRecheckResult.SnapshotConflict -> {
                    recheckMessage = DARK_RECHECK_CONFLICT_MESSAGE
                    DarkEntryRecheckOutcome.SnapshotConflict
                }
                DarkEntryRecheckResult.Absent -> {
                    recheckMessage = DARK_RECHECK_ABSENT_MESSAGE
                    DarkEntryRecheckOutcome.Absent
                }
                DarkEntryRecheckResult.Unavailable -> {
                    recheckMessage = DARK_RECHECK_UNAVAILABLE_MESSAGE
                    DarkEntryRecheckOutcome.Unavailable
                }
                is DarkEntryRecheckResult.Failed -> {
                    recheckMessage = result.message
                    DarkEntryRecheckOutcome.Failed(result.message)
                }
            }
        } finally {
            recheckMutex.unlock()
        }
    }

    /**
     * Banner dismissal. Only a non-frozen UnknownCommit notice may be acknowledged here; a frozen
     * refund/lending identity is NEVER cleared by dismissal and can only be released by a manual
     * re-check that confirms the landing.
     */
    fun dismissUnknownCommit() {
        if (frozenUnknown != null) return
        if (submitting || rechecking || creatingCounterparty) return
        clearFrozenState()
    }

    suspend fun loadRefundCandidates(
        pageSize: Int = 20,
        pageOffset: Int = 0,
    ): ManualRefundCandidatesResult =
        try {
            gateway.loadRefundCandidates(pageSize, pageOffset)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            ManualRefundCandidatesResult.Unavailable
        }

    /**
     * Creates a counterparty under the unified write mutex: blocked while a formal submit, recheck,
     * frozen identity or another creation is active, and vice versa.
     */
    suspend fun createCounterparty(name: String): DarkCounterpartyCreateResult {
        if (submitting || rechecking || hasUnknownCommit || creatingCounterparty) {
            return DarkCounterpartyCreateResult.Failed("当前正在记账，请稍后再试")
        }
        if (!createCounterpartyMutex.tryLock()) {
            return DarkCounterpartyCreateResult.Failed("当前正在新建往来对象，请稍后再试")
        }
        try {
            if (submitting || rechecking || hasUnknownCommit || creatingCounterparty) {
                return DarkCounterpartyCreateResult.Failed("当前正在记账，请稍后再试")
            }
            creatingCounterparty = true
            notifyBusy()
            return try {
                gateway.createCounterparty(name)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkCounterpartyCreateResult.Failed("新建往来对象失败，请稍后再试")
            } finally {
                creatingCounterparty = false
                notifyBusy()
            }
        } finally {
            createCounterpartyMutex.unlock()
        }
    }

    private fun recordFrozen(
        frozen: DarkEntryFrozenUnknown,
        ledgerId: LedgerId?,
    ) {
        val effectiveLedger =
            ledgerId
                ?: when (frozen) {
                    is DarkEntryFrozenUnknown.Refund -> frozenLedgerId
                    is DarkEntryFrozenUnknown.Lending -> frozen.snapshot.ledgerId
                }
        frozenUnknown = frozen
        frozenLedgerId = effectiveLedger
        frozenFromSnapshot = false
        val snapshot = frozen.toSnapshot(effectiveLedger, ledgerGenerationKey)
        onFrozenSnapshotChanged(snapshot)
        frozenSnapshotStore?.write(effectiveLedger, snapshot)
        notifyBusy()
    }

    private fun clearFrozenState() {
        val ledgerId = frozenLedgerId ?: temporaryFrozenLedgerId
        val hadFrozen = frozenUnknown != null || temporaryFrozen != null
        frozenUnknown = null
        temporaryFrozen = null
        temporaryFrozenLedgerId = null
        frozenFromSnapshot = false
        unknownCommitMessage = null
        recheckMessage = null
        frozenLedgerId = null
        if (hadFrozen) {
            onFrozenSnapshotChanged(null)
            frozenSnapshotStore?.write(ledgerId, null)
        }
        notifyBusy()
    }

    private fun notifyBusy() {
        onBusyChanged?.invoke(isBusy)
    }

    private fun isSelectableAccount(
        currentOptions: DarkEntryOptions,
        kind: DarkEntryKind,
        accountId: AccountId,
    ): Boolean {
        val kindPool = darkQuickEntryAccounts(currentOptions, kind)
        val pool =
            if (kind == DarkEntryKind.EXPENSE || kind == DarkEntryKind.INCOME || kind == DarkEntryKind.TRANSFER) {
                kindPool
            } else {
                (kindPool + currentOptions.lendingAccounts).distinctBy { it.accountId }
            }
        return pool.any { it.accountId == accountId }
    }

    private sealed interface InterestParse {
        data class Valid(
            val money: Money,
        ) : InterestParse

        data class Invalid(
            val message: String,
        ) : InterestParse
    }

    private fun parseInterest(
        currentOptions: DarkEntryOptions,
        draft: DarkExpressionDraft,
    ): InterestParse {
        if (draft.expression.isBlank()) {
            return InterestParse.Valid(Money.ofMinor(0L, currentOptions.currency))
        }
        return when (val result = draft.evaluate(currentOptions.currency, evaluator)) {
            is EntryExpressionEvaluator.Result.Valid ->
                if (result.minorUnits < 0L) {
                    InterestParse.Invalid("利息不能是负数")
                } else {
                    InterestParse.Valid(Money.ofMinor(result.minorUnits, currentOptions.currency))
                }
            is EntryExpressionEvaluator.Result.Invalid ->
                InterestParse.Invalid(darkExpressionErrorMessage(result.code))
        }
    }
}
