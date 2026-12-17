package com.unifiedledger.ui.shell

import com.unifiedledger.application.BudgetMonthViewResult
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.LedgerCurrentStateResult
import com.unifiedledger.application.LedgerFlowPageResult
import com.unifiedledger.application.LedgerFlowTotalResult
import com.unifiedledger.application.MonthlyActivityResult
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.SelectableMonthsResult
import com.unifiedledger.application.TransactionDetailResult
import com.unifiedledger.application.TransactionVoidCommitResolution
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.application.VoidTransactionRequest
import com.unifiedledger.application.VoidTransactionResult
import com.unifiedledger.application.sortLedgerEntryRowsForDisplay
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.detailCorrectionAffordancesVisible
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.YearMonth

/** Platform-independent dark ledger read/write seam consumed by the ledger, detail and assets tabs. */
interface DarkLedgerReadGateway {
    suspend fun loadLedgerMonth(month: YearMonth?): DarkLedgerMonthResult

    suspend fun loadNextLedgerPage(
        month: YearMonth,
        cursor: LedgerCurrentStateReadPort.LedgerFlowCursor,
    ): DarkLedgerPageResult

    suspend fun loadTransactionDetail(transactionId: TransactionId): DarkTransactionDetailResult

    suspend fun voidTransaction(
        transactionId: TransactionId,
        reason: VoidReason,
        requestId: RequestId,
    ): DarkVoidResult

    /**
     * Re-checks a lost void commit against the retained [snapshot] and [requestId]. It never
     * re-submits and never mints a fresh request id.
     */
    suspend fun recheckVoid(
        requestId: RequestId,
        snapshot: TransactionVoidRequestSnapshot,
    ): DarkVoidResult

    suspend fun loadAssets(): DarkAssetsResult
}

class LedgerLeaseDarkLedgerReadGateway(
    private val leaseScope: LedgerLeaseScope,
    private val onWriteSuccess: () -> Unit = {},
) : DarkLedgerReadGateway {
    override suspend fun loadLedgerMonth(month: YearMonth?): DarkLedgerMonthResult =
        leasedOnIo(
            notReady = { DarkLedgerMonthResult.Unavailable(DARK_LEDGER_NOT_READY_MESSAGE) },
            failed = { DarkLedgerMonthResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE) },
        ) { facade ->
            loadLedgerMonthInLease(facade, month)
        }

    override suspend fun loadNextLedgerPage(
        month: YearMonth,
        cursor: LedgerCurrentStateReadPort.LedgerFlowCursor,
    ): DarkLedgerPageResult =
        leasedOnIo(
            notReady = { DarkLedgerPageResult.Unavailable(DARK_LEDGER_NOT_READY_MESSAGE) },
            failed = { DarkLedgerPageResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE) },
        ) { facade ->
            loadNextLedgerPageInLease(facade, month, cursor)
        }

    override suspend fun loadTransactionDetail(transactionId: TransactionId): DarkTransactionDetailResult =
        leasedOnIo(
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
            leasedOnIo(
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
            leasedOnIo(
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

    override suspend fun loadAssets(): DarkAssetsResult =
        leasedOnIo(
            notReady = { DarkAssetsResult.Unavailable(DARK_LEDGER_NOT_READY_MESSAGE) },
            failed = { DarkAssetsResult.Unavailable(DARK_ASSETS_READ_FAILED_MESSAGE) },
        ) { facade ->
            loadAssetsInLease(facade)
        }

    private suspend fun <T> leasedOnIo(
        notReady: () -> T,
        failed: () -> T,
        block: (P503LedgerFacade) -> T,
    ): T =
        withContext(Dispatchers.IO) {
            try {
                when (val outcome = leaseScope.leased { facade, _ -> block(facade) }) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> notReady()
                }
            } catch (failure: Exception) {
                failed()
            }
        }

    private fun loadLedgerMonthInLease(
        facade: P503LedgerFacade,
        requestedMonth: YearMonth?,
    ): DarkLedgerMonthResult {
        val currentMonth =
            try {
                MonthlyBuckets.currentMonth(facade.ledgerClock)
            } catch (failure: Exception) {
                return DarkLedgerMonthResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)
            }
        val target = requestedMonth ?: currentMonth
        val monthlyQuery =
            facade.queryMonthlyActivity
                ?: return DarkLedgerMonthResult.Unavailable(DARK_LEDGER_UNWIRED_MESSAGE)
        val activity =
            when (val result = monthlyQuery.query(target)) {
                is MonthlyActivityResult.Success -> result.activity
                MonthlyActivityResult.InvalidState,
                MonthlyActivityResult.Unavailable,
                -> return DarkLedgerMonthResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)
            }
        val selectableMonths =
            when (val result = monthlyQuery.selectableMonths()) {
                is SelectableMonthsResult.Success -> result.months
                SelectableMonthsResult.Unavailable ->
                    return DarkLedgerMonthResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)
            }
        val flowQuery =
            facade.queryLedgerFlowPage
                ?: return DarkLedgerMonthResult.Unavailable(DARK_LEDGER_UNWIRED_MESSAGE)
        val page =
            when (val result = flowQuery.firstPage(target)) {
                is LedgerFlowPageResult.Success -> result.page
                LedgerFlowPageResult.Unavailable ->
                    return DarkLedgerMonthResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)
            }
        val total =
            when (val result = flowQuery.total(target)) {
                is LedgerFlowTotalResult.Success -> result.total
                LedgerFlowTotalResult.Unavailable ->
                    return DarkLedgerMonthResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)
            }
        val snapshot = facade.catalogSnapshot()
        val catalog = facade.currentAuthoritativeCatalog()
        val orderedRows = sortLedgerEntryRowsForDisplay(page.rows)
        return DarkLedgerMonthResult.Loaded(
            DarkLedgerMonthData(
                month = target,
                currentMonth = currentMonth,
                selectableMonths = selectableMonths,
                summaries = darkMonthlySummaries(activity),
                budgetProgress = readBudgetProgress(facade, target),
                dayGroups = darkLedgerDayGroups(orderedRows, snapshot, catalog),
                total = total,
                nextCursor = page.nextCursor,
            ),
        )
    }

    private fun loadNextLedgerPageInLease(
        facade: P503LedgerFacade,
        month: YearMonth,
        cursor: LedgerCurrentStateReadPort.LedgerFlowCursor,
    ): DarkLedgerPageResult {
        val flowQuery =
            facade.queryLedgerFlowPage
                ?: return DarkLedgerPageResult.Unavailable(DARK_LEDGER_UNWIRED_MESSAGE)
        val page =
            when (val result = flowQuery.pageAfter(month, cursor)) {
                is LedgerFlowPageResult.Success -> result.page
                LedgerFlowPageResult.Unavailable ->
                    return DarkLedgerPageResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)
            }
        val snapshot = facade.catalogSnapshot()
        val catalog = facade.currentAuthoritativeCatalog()
        val orderedRows = sortLedgerEntryRowsForDisplay(page.rows)
        return DarkLedgerPageResult.Loaded(
            items = orderedRows.map { row -> darkLedgerEntryItem(row, snapshot, catalog) },
            nextCursor = page.nextCursor,
        )
    }

    private fun loadTransactionDetailInLease(
        facade: P503LedgerFacade,
        transactionId: TransactionId,
    ): DarkTransactionDetailResult {
        val query =
            facade.queryTransactionDetail
                ?: return DarkTransactionDetailResult.Unavailable(DARK_DETAIL_UNWIRED_MESSAGE)
        return when (val result = query.query(transactionId)) {
            is TransactionDetailResult.Success -> {
                val detail = result.detail
                val canVoid =
                    detailCorrectionAffordancesVisible(
                        kind = detail.kind,
                        creationEntry = detail.creationEntry,
                        isEffective = true,
                        hasCorrectionOrigin = false,
                        hasVoidTarget = facade.voidTransaction != null,
                        importFieldCorrectionEligible = detail.importFieldCorrectionEligible,
                    ).void
                DarkTransactionDetailResult.Loaded(darkTransactionDetailData(detail, canVoid))
            }
            TransactionDetailResult.NotFound ->
                DarkTransactionDetailResult.Unavailable(DARK_DETAIL_NOT_FOUND_MESSAGE)
            TransactionDetailResult.InvalidState ->
                DarkTransactionDetailResult.Unavailable(DARK_DETAIL_INVALID_MESSAGE)
            TransactionDetailResult.Unavailable ->
                DarkTransactionDetailResult.Unavailable(DARK_DETAIL_READ_FAILED_MESSAGE)
        }
    }

    private fun voidInLease(
        facade: P503LedgerFacade,
        transactionId: TransactionId,
        reason: VoidReason,
        requestId: RequestId,
    ): DarkVoidResult {
        val snapshot =
            TransactionVoidRequestSnapshot(
                ledgerId = facade.ledgerId,
                transactionId = transactionId,
                factKind = TransactionVoidFactKind.VOID,
                reason = reason,
            )
        val useCase =
            facade.voidTransaction
                ?: return DarkVoidResult.Rejected(DARK_VOID_UNSUPPORTED_MESSAGE)
        val request =
            VoidTransactionRequest(
                ledgerId = facade.ledgerId,
                requestId = requestId,
                transactionId = transactionId,
                reason = reason,
                confirmation = ExplicitManualSave,
            )
        return try {
            when (val result = useCase.execute(request)) {
                is VoidTransactionResult.Created,
                is VoidTransactionResult.NoChange,
                -> DarkVoidResult.Created
                is VoidTransactionResult.Rejected ->
                    DarkVoidResult.Rejected(darkVoidRejectionMessage(result.code))
                is VoidTransactionResult.RequestIdentityConflict ->
                    DarkVoidResult.Rejected(DARK_VOID_IDENTITY_CONFLICT_MESSAGE)
            }
        } catch (failure: Exception) {
            DarkVoidResult.UnknownCommit(DARK_VOID_UNKNOWN_COMMIT_MESSAGE, requestId, snapshot)
        }
    }

    private fun recheckVoidInLease(
        facade: P503LedgerFacade,
        requestId: RequestId,
        snapshot: TransactionVoidRequestSnapshot,
    ): DarkVoidResult {
        val resolver =
            facade.resolveVoidCommitStatus
                ?: return DarkVoidResult.UnknownCommit(
                    DARK_VOID_RECHECK_UNAVAILABLE_MESSAGE,
                    requestId,
                    snapshot,
                )
        return when (val resolution = resolver.resolve(facade.ledgerId, requestId, snapshot)) {
            is TransactionVoidCommitResolution.MatchingReceipt -> DarkVoidResult.Created
            TransactionVoidCommitResolution.SnapshotConflict ->
                DarkVoidResult.Rejected(DARK_VOID_IDENTITY_CONFLICT_MESSAGE)
            TransactionVoidCommitResolution.Absent ->
                DarkVoidResult.UnknownCommit(DARK_VOID_RECHECK_ABSENT_MESSAGE, requestId, snapshot)
            TransactionVoidCommitResolution.Unavailable ->
                DarkVoidResult.UnknownCommit(
                    DARK_VOID_RECHECK_UNAVAILABLE_MESSAGE,
                    requestId,
                    snapshot,
                )
        }
    }

    private fun loadAssetsInLease(facade: P503LedgerFacade): DarkAssetsResult {
        val snapshot =
            facade.catalogSnapshot()
                ?: return DarkAssetsResult.Unavailable(DARK_ASSETS_UNWIRED_MESSAGE)
        val state =
            when (val result = facade.queryCurrentState.query()) {
                is LedgerCurrentStateResult.Success -> result.state
                LedgerCurrentStateResult.InvalidState ->
                    return DarkAssetsResult.Unavailable(DARK_ASSETS_INVALID_MESSAGE)
                LedgerCurrentStateResult.Unavailable ->
                    return DarkAssetsResult.Unavailable(DARK_ASSETS_UNAVAILABLE_MESSAGE)
            }
        val data =
            darkAssetsDataFrom(snapshot, state)
                ?: return DarkAssetsResult.Unavailable(DARK_ASSETS_INVALID_MESSAGE)
        return DarkAssetsResult.Loaded(data)
    }

    private fun readBudgetProgress(
        facade: P503LedgerFacade,
        month: YearMonth,
    ): DarkBudgetProgress? {
        val query = facade.queryBudgetMonth ?: return null
        val expectedCatalogVersion = facade.budgetExpectedCatalogVersion() ?: return null
        return try {
            when (val result = query.queryView(facade.ledgerId, month, expectedCatalogVersion)) {
                is BudgetMonthViewResult.Success -> darkBudgetProgressFrom(result.view)
                BudgetMonthViewResult.InvalidState,
                BudgetMonthViewResult.Unavailable,
                -> null
            }
        } catch (failure: Exception) {
            null
        }
    }
}
