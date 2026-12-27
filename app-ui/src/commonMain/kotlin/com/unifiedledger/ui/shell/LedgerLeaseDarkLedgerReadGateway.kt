package com.unifiedledger.ui.shell

import com.unifiedledger.application.ExplicitlyConfirmedTransactionCorrection
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.P806AccountCursor
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.SearchCondition
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TransactionCorrectionRequestSnapshot
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.ui.Generation
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.toRequestSnapshot
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.time.Instant

class LedgerLeaseDarkLedgerReadGateway(
    private val leaseScope: LedgerLeaseScope,
    private val onWriteSuccess: () -> Unit = {},
) : DarkLedgerReadGateway {
    override suspend fun loadLedgerMonth(month: YearMonth?): DarkLedgerMonthResult =
        darkLeasedOnIoWithGeneration(
            leaseScope = leaseScope,
            notReady = { DarkLedgerMonthResult.Unavailable(DARK_LEDGER_NOT_READY_MESSAGE) },
            failed = { DarkLedgerMonthResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE) },
            stale = { DarkLedgerMonthResult.Unavailable(DARK_LEDGER_GENERATION_CHANGED_MESSAGE) },
        ) { facade, generation ->
            when (val result = loadLedgerMonthInLease(facade, month)) {
                is DarkLedgerMonthResult.Loaded -> result.copy(generation = generation)
                is DarkLedgerMonthResult.Unavailable -> result
            }
        }

    override fun reportingNow(): Instant? = runCatching { leaseScope.ledgerClock.now() }.getOrNull()

    override val runtimeGeneration: Generation?
        get() = runCatching { leaseScope.activeGenerationForLanding() }.getOrNull()

    override fun isCurrentGeneration(generation: Generation?): Boolean =
        generation == null ||
            runCatching { leaseScope.isCurrentGeneration(generation) }.getOrDefault(false)

    override suspend fun loadNextLedgerPage(
        month: YearMonth,
        cursor: LedgerCurrentStateReadPort.LedgerFlowCursor,
    ): DarkLedgerPageResult =
        darkLeasedOnIo(
            leaseScope = leaseScope,
            notReady = { DarkLedgerPageResult.Unavailable(DARK_LEDGER_NOT_READY_MESSAGE) },
            failed = { DarkLedgerPageResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE) },
        ) { facade ->
            loadNextLedgerPageInLease(facade, month, cursor)
        }

    override suspend fun loadLedgerDay(
        date: LocalDate,
        cursor: LedgerCurrentStateReadPort.LedgerFlowCursor?,
    ): DarkLedgerPageResult =
        darkLeasedOnIo(
            leaseScope = leaseScope,
            notReady = { DarkLedgerPageResult.Unavailable(DARK_LEDGER_NOT_READY_MESSAGE) },
            failed = { DarkLedgerPageResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE) },
        ) { facade ->
            loadLedgerDayPageInLease(facade, date, cursor)
        }

    override suspend fun loadTransactionDetail(transactionId: TransactionId): DarkTransactionDetailResult =
        darkLeasedOnIo(
            leaseScope = leaseScope,
            notReady = { DarkTransactionDetailResult.Unavailable(DARK_DETAIL_READ_FAILED_MESSAGE) },
            failed = { DarkTransactionDetailResult.Unavailable(DARK_DETAIL_READ_FAILED_MESSAGE) },
        ) { facade ->
            loadTransactionDetailInLease(facade, transactionId)
        }

    override suspend fun voidTransaction(
        transactionId: TransactionId,
        reason: VoidReason,
        requestId: RequestId,
    ): DarkVoidResult {
        val result =
            darkLeasedOnIo(
                leaseScope = leaseScope,
                notReady = { DarkVoidResult.Rejected(DARK_LEDGER_NOT_READY_MESSAGE) },
                failed = {
                    val ledgerId = runCatching { leaseScope.ledgerId }.getOrNull()
                    if (ledgerId != null) {
                        DarkVoidResult.UnknownCommit(
                            message = DARK_VOID_UNKNOWN_COMMIT_MESSAGE,
                            requestId = requestId,
                            snapshot =
                                TransactionVoidRequestSnapshot(
                                    ledgerId = ledgerId,
                                    transactionId = transactionId,
                                    factKind = TransactionVoidFactKind.VOID,
                                    reason = reason,
                                ),
                        )
                    } else {
                        DarkVoidResult.Rejected(DARK_VOID_UNSUPPORTED_MESSAGE)
                    }
                },
            ) { facade ->
                voidInLease(facade, transactionId, reason, requestId)
            }
        if (result is DarkVoidResult.Created) onWriteSuccess()
        return result
    }

    override suspend fun recheckVoid(
        requestId: RequestId,
        snapshot: TransactionVoidRequestSnapshot,
    ): DarkVoidResult {
        val result =
            darkLeasedOnIo(
                leaseScope = leaseScope,
                notReady = {
                    DarkVoidResult.UnknownCommit(DARK_LEDGER_NOT_READY_MESSAGE, requestId, snapshot)
                },
                failed = {
                    DarkVoidResult.UnknownCommit(DARK_VOID_RECHECK_UNAVAILABLE_MESSAGE, requestId, snapshot)
                },
            ) { facade ->
                recheckVoidInLease(facade, requestId, snapshot)
            }
        if (result is DarkVoidResult.Created) onWriteSuccess()
        return result
    }

    override val ledgerId: LedgerId?
        get() = runCatching { leaseScope.ledgerId }.getOrNull()

    override val recycleBinAvailable: Boolean
        get() = leaseScope.surfaces.recycleBin

    override val restoreAvailable: Boolean
        get() = leaseScope.surfaces.restore

    override suspend fun correctTransaction(request: ExplicitlyConfirmedTransactionCorrection): DarkCorrectionResult {
        val result =
            darkLeasedOnIo(
                leaseScope = leaseScope,
                notReady = { DarkCorrectionResult.Rejected(DARK_LEDGER_NOT_READY_MESSAGE) },
                failed = {
                    DarkCorrectionResult.UnknownCommit(
                        message = DARK_EDIT_UNKNOWN_COMMIT_MESSAGE,
                        requestId = request.requestId,
                        snapshot = request.toRequestSnapshot(),
                    )
                },
            ) { facade ->
                correctInLease(facade, request)
            }
        if (result is DarkCorrectionResult.Created) onWriteSuccess()
        return result
    }

    override suspend fun recheckCorrection(
        requestId: RequestId,
        snapshot: TransactionCorrectionRequestSnapshot,
    ): DarkCorrectionResult {
        val result =
            darkLeasedOnIo(
                leaseScope = leaseScope,
                notReady = {
                    DarkCorrectionResult.UnknownCommit(DARK_LEDGER_NOT_READY_MESSAGE, requestId, snapshot)
                },
                failed = {
                    DarkCorrectionResult.UnknownCommit(DARK_VOID_RECHECK_UNAVAILABLE_MESSAGE, requestId, snapshot)
                },
            ) { facade ->
                recheckCorrectionInLease(facade, requestId, snapshot)
            }
        if (result is DarkCorrectionResult.Created) onWriteSuccess()
        return result
    }

    override suspend fun loadRecycleBin(): DarkRecycleBinResult =
        darkLeasedOnIo(
            leaseScope = leaseScope,
            notReady = { DarkRecycleBinResult.Unavailable(DARK_LEDGER_NOT_READY_MESSAGE) },
            failed = { DarkRecycleBinResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE) },
        ) { facade ->
            loadRecycleBinInLease(facade)
        }

    override suspend fun restoreTransaction(
        transactionId: TransactionId,
        reason: VoidReason,
        requestId: RequestId,
    ): DarkVoidResult = restoreTransaction(transactionId, reason, requestId, requestRestoreSnapshot(transactionId, reason))

    override suspend fun restoreTransaction(
        transactionId: TransactionId,
        reason: VoidReason,
        requestId: RequestId,
        preResolvedSnapshot: TransactionVoidRequestSnapshot?,
    ): DarkVoidResult {
        val snapshot =
            preResolvedSnapshot?.takeIf {
                it.factKind == TransactionVoidFactKind.RESTORE &&
                    it.transactionId == transactionId &&
                    it.reason == reason
            }
        if (snapshot == null) {
            return DarkVoidResult.Rejected(
                if (preResolvedSnapshot == null) {
                    DARK_RESTORE_SNAPSHOT_UNAVAILABLE_MESSAGE
                } else {
                    DARK_VOID_IDENTITY_CONFLICT_MESSAGE
                },
            )
        }
        val currentLedgerId = runCatching { leaseScope.ledgerId }.getOrNull()
        if (currentLedgerId != null && snapshot.ledgerId != currentLedgerId) {
            return DarkVoidResult.Rejected(DARK_VOID_IDENTITY_CONFLICT_MESSAGE)
        }
        val result =
            darkLeasedOnIo(
                leaseScope = leaseScope,
                notReady = { DarkVoidResult.Rejected(DARK_LEDGER_NOT_READY_MESSAGE) },
                failed = {
                    DarkVoidResult.UnknownCommit(
                        message = DARK_VOID_UNKNOWN_COMMIT_MESSAGE,
                        requestId = requestId,
                        snapshot = snapshot,
                    )
                },
            ) { facade ->
                restoreInLease(facade, transactionId, reason, requestId, snapshot)
            }
        if (result is DarkVoidResult.Created) onWriteSuccess()
        return result
    }

    override fun requestRestoreSnapshot(
        transactionId: TransactionId,
        reason: VoidReason,
    ): TransactionVoidRequestSnapshot? =
        runCatching { leaseScope.ledgerId }.getOrNull()?.let { id ->
            TransactionVoidRequestSnapshot(
                ledgerId = id,
                transactionId = transactionId,
                factKind = TransactionVoidFactKind.RESTORE,
                reason = reason,
            )
        }

    override suspend fun loadAssets(): DarkAssetsResult =
        darkLeasedCurrentGraphOnIo(
            leaseScope = leaseScope,
            notReady = { DarkAssetsResult.Unavailable(DARK_LEDGER_NOT_READY_MESSAGE) },
            failed = { DarkAssetsResult.Unavailable(DARK_ASSETS_READ_FAILED_MESSAGE) },
            stale = { DarkAssetsResult.Unavailable(DARK_LEDGER_GENERATION_CHANGED_MESSAGE) },
        ) { facade, _ ->
            loadAssetsInLease(facade)
        }

    override suspend fun loadAccountFlow(
        accountId: AccountId,
        cursor: P806AccountCursor?,
    ): DarkAccountFlowResult =
        darkLeasedCurrentGraphOnIo(
            leaseScope = leaseScope,
            notReady = { DarkAccountFlowResult.Unavailable(DARK_LEDGER_NOT_READY_MESSAGE) },
            failed = { DarkAccountFlowResult.Unavailable(DARK_ACCOUNT_FLOW_READ_FAILED_MESSAGE) },
            stale = { DarkAccountFlowResult.Unavailable(DARK_LEDGER_GENERATION_CHANGED_MESSAGE) },
        ) { facade, _ ->
            loadAccountFlowInLease(facade, accountId, cursor)
        }

    override suspend fun loadAccountStats(accountId: AccountId): DarkAccountStatsResult =
        darkLeasedCurrentGraphOnIo(
            leaseScope = leaseScope,
            notReady = { DarkAccountStatsResult.Unavailable(DARK_LEDGER_NOT_READY_MESSAGE) },
            failed = { DarkAccountStatsResult.Unavailable(DARK_ACCOUNT_STATS_READ_FAILED_MESSAGE) },
            stale = { DarkAccountStatsResult.Unavailable(DARK_LEDGER_GENERATION_CHANGED_MESSAGE) },
        ) { facade, _ ->
            loadAccountStatsInLease(facade, accountId)
        }

    override suspend fun createAccount(
        kind: AccountKind,
        name: String,
    ): DarkCreateAccountResult {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return DarkCreateAccountResult.Failed("请填写账户名称")
        val result =
            darkLeasedOnIo(
                leaseScope = leaseScope,
                notReady = { DarkCreateAccountResult.Failed(DARK_LEDGER_NOT_READY_MESSAGE) },
                failed = { DarkCreateAccountResult.Failed("新建账户失败，请稍后再试") },
            ) { facade ->
                createAccountInLease(facade, kind, trimmed)
            }
        if (result is DarkCreateAccountResult.Created) onWriteSuccess()
        return result
    }

    override suspend fun bootstrapCatalog(manual: Boolean): DarkCatalogBootstrapResult =
        if (manual) {
            DarkCatalogBootstrapper.onManualRequest(leaseScope)
        } else {
            DarkCatalogBootstrapper.onShellMounted(leaseScope)
        }

    override val searchAvailable: Boolean
        get() = leaseScope.surfaces.search

    override suspend fun searchTransactions(
        condition: SearchCondition,
        cursor: TagMerchantFilterCursor?,
    ): DarkSearchPageResult =
        if (!searchAvailable) {
            DarkSearchPageResult.Unavailable(DARK_SEARCH_UNWIRED_MESSAGE)
        } else {
            darkLeasedOnIo(
                leaseScope = leaseScope,
                notReady = { DarkSearchPageResult.Unavailable(DARK_SEARCH_UNAVAILABLE_MESSAGE) },
                failed = { DarkSearchPageResult.Unavailable(DARK_SEARCH_UNAVAILABLE_MESSAGE) },
            ) { facade ->
                loadSearchPageInLease(leaseScope, facade, condition, cursor)
            }
        }
}
