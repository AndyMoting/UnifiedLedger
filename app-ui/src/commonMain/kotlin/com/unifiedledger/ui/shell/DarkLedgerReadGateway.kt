package com.unifiedledger.ui.shell

import com.unifiedledger.application.BudgetMonthViewResult
import com.unifiedledger.application.CatalogCommandResult
import com.unifiedledger.application.CatalogFailureCode
import com.unifiedledger.application.CorrectTransactionVersionResult
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ExplicitlyConfirmedTransactionCorrection
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.LedgerCurrentStateResult
import com.unifiedledger.application.LedgerFlowPageResult
import com.unifiedledger.application.LedgerFlowTotalResult
import com.unifiedledger.application.MonthlyActivityResult
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.application.P802_SEARCH_PAGE_SIZE
import com.unifiedledger.application.P806AccountCursor
import com.unifiedledger.application.P806SnapshotResult
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.SearchCondition
import com.unifiedledger.application.SelectableMonthsResult
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TransactionCorrectionCommitResolution
import com.unifiedledger.application.TransactionCorrectionRequestSnapshot
import com.unifiedledger.application.TransactionDetailResult
import com.unifiedledger.application.TransactionVersionHistoryResult
import com.unifiedledger.application.TransactionVoidCommitResolution
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.application.VoidTransactionRequest
import com.unifiedledger.application.VoidTransactionResult
import com.unifiedledger.application.sortLedgerEntryRowsForDisplay
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.TransactionEditEntrance
import com.unifiedledger.ui.accountFlowFailureText
import com.unifiedledger.ui.correctionAccountOptions
import com.unifiedledger.ui.correctionCategoryOptions
import com.unifiedledger.ui.detailCorrectionAffordancesVisible
import com.unifiedledger.ui.toRequestSnapshot
import com.unifiedledger.ui.transactionEditEntrance
import com.unifiedledger.ui.transactionVersionHistoryFailureText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.YearMonth

private const val DARK_ACCOUNT_CREATE_MAX_RETRIES = 2

private fun TransactionVoidRequestSnapshot.matchesLeasedRestore(
    ledgerId: LedgerId,
    transactionId: TransactionId,
    reason: VoidReason,
): Boolean =
    this.ledgerId == ledgerId &&
        this.transactionId == transactionId &&
        factKind == TransactionVoidFactKind.RESTORE &&
        this.reason == reason

sealed interface DarkCreateAccountResult {
    data class Created(
        val accountId: com.unifiedledger.domain.AccountId,
        val label: String,
    ) : DarkCreateAccountResult

    data class Failed(
        val message: String,
    ) : DarkCreateAccountResult
}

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

    /** Reads one account's posting flow page; an unwired graph fails closed as unavailable. */
    suspend fun loadAccountFlow(
        accountId: AccountId,
        cursor: P806AccountCursor? = null,
    ): DarkAccountFlowResult = DarkAccountFlowResult.Unavailable(DARK_ACCOUNT_FLOW_UNWIRED_MESSAGE)

    /** Creates a manageable asset/liability account through the catalog command surface. */
    suspend fun createAccount(
        kind: AccountKind,
        name: String,
    ): DarkCreateAccountResult = DarkCreateAccountResult.Failed("当前版本暂不支持新建账户")

    /**
     * Runs the out-of-box catalog bootstrapper. `manual = false` is the first-mount auto path
     * (minimal catalog only, once per ledger per process); `manual = true` is the explicit
     * 「补齐常用分类与账户」 action that only adds what is still missing.
     */
    suspend fun bootstrapCatalog(manual: Boolean): DarkCatalogBootstrapResult = DarkCatalogBootstrapResult()

    /** Whether the bounded search read is wired on this graph. */
    val searchAvailable: Boolean get() = false

    /** Reads one bounded search page under the standard operation lease. */
    suspend fun searchTransactions(
        condition: SearchCondition,
        cursor: TagMerchantFilterCursor? = null,
    ): DarkSearchPageResult = DarkSearchPageResult.Unavailable(DARK_SEARCH_UNWIRED_MESSAGE)

    /** The active ledger's id when known, used to freeze request snapshots before a write call. */
    val ledgerId: LedgerId? get() = null

    /** Whether the recycle-bin read is wired on this graph. */
    val recycleBinAvailable: Boolean get() = false

    /** Whether the restore write is wired on this graph. */
    val restoreAvailable: Boolean get() = false

    /** Commits one explicitly confirmed correction; note-only edits reuse the current posting set. */
    suspend fun correctTransaction(
        request: ExplicitlyConfirmedTransactionCorrection,
    ): DarkCorrectionResult = DarkCorrectionResult.Rejected(DARK_EDIT_UNSUPPORTED_MESSAGE)

    /**
     * Re-checks a lost correction commit against the retained [snapshot] and [requestId]. It never
     * re-submits and never mints a fresh request id.
     */
    suspend fun recheckCorrection(
        requestId: RequestId,
        snapshot: TransactionCorrectionRequestSnapshot,
    ): DarkCorrectionResult = DarkCorrectionResult.UnknownCommit(DARK_VOID_RECHECK_UNAVAILABLE_MESSAGE, requestId, snapshot)

    /** Reads the voided transactions in the query's frozen order. */
    suspend fun loadRecycleBin(): DarkRecycleBinResult = DarkRecycleBinResult.Unavailable(DARK_RECYCLE_BIN_UNWIRED_MESSAGE)

    /** Restores one voided transaction through the shared append-only restore use case. */
    suspend fun restoreTransaction(
        transactionId: TransactionId,
        reason: VoidReason,
        requestId: RequestId,
    ): DarkVoidResult = DarkVoidResult.Rejected(DARK_RESTORE_UNSUPPORTED_MESSAGE)

    /**
     * Restores one voided transaction using the exact frozen `RESTORE` snapshot captured before
     * dispatch. Any indeterminate post-dispatch failure keeps that snapshot and request id.
     */
    suspend fun restoreTransaction(
        transactionId: TransactionId,
        reason: VoidReason,
        requestId: RequestId,
        preResolvedSnapshot: TransactionVoidRequestSnapshot?,
    ): DarkVoidResult = restoreTransaction(transactionId, reason, requestId)

    /** Pre-resolves the recheckable `RESTORE` snapshot before a restore call is sent. */
    fun requestRestoreSnapshot(
        transactionId: TransactionId,
        reason: VoidReason,
    ): TransactionVoidRequestSnapshot? = null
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

    override val ledgerId: LedgerId?
        get() = runCatching { leaseScope.ledgerId }.getOrNull()

    override val recycleBinAvailable: Boolean
        get() = leaseScope.surfaces.recycleBin

    override val restoreAvailable: Boolean
        get() = leaseScope.surfaces.restore

    override suspend fun correctTransaction(request: ExplicitlyConfirmedTransactionCorrection): DarkCorrectionResult {
        val result =
            leasedOnIo(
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
            leasedOnIo(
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
        leasedOnIo(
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
            leasedOnIo(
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
        leasedOnIo(
            notReady = { DarkAssetsResult.Unavailable(DARK_LEDGER_NOT_READY_MESSAGE) },
            failed = { DarkAssetsResult.Unavailable(DARK_ASSETS_READ_FAILED_MESSAGE) },
        ) { facade ->
            loadAssetsInLease(facade)
        }

    override suspend fun loadAccountFlow(
        accountId: AccountId,
        cursor: P806AccountCursor?,
    ): DarkAccountFlowResult =
        leasedOnIo(
            notReady = { DarkAccountFlowResult.Unavailable(DARK_LEDGER_NOT_READY_MESSAGE) },
            failed = { DarkAccountFlowResult.Unavailable(DARK_ACCOUNT_FLOW_READ_FAILED_MESSAGE) },
        ) { facade ->
            loadAccountFlowInLease(facade, accountId, cursor)
        }

    override suspend fun createAccount(
        kind: AccountKind,
        name: String,
    ): DarkCreateAccountResult {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return DarkCreateAccountResult.Failed("请填写账户名称")
        val result =
            leasedOnIo(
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
            leasedOnIo(
                notReady = { DarkSearchPageResult.Unavailable(DARK_SEARCH_UNAVAILABLE_MESSAGE) },
                failed = { DarkSearchPageResult.Unavailable(DARK_SEARCH_UNAVAILABLE_MESSAGE) },
            ) { facade ->
                loadSearchPageInLease(facade, condition, cursor)
            }
        }

    private fun loadSearchPageInLease(
        facade: P503LedgerFacade,
        condition: SearchCondition,
        cursor: TagMerchantFilterCursor?,
    ): DarkSearchPageResult {
        val useCase =
            leaseScope.querySearchPage
                ?: return DarkSearchPageResult.Unavailable(DARK_SEARCH_UNWIRED_MESSAGE)
        val result = useCase.query(facade.ledgerId, condition, P802_SEARCH_PAGE_SIZE, cursor)
        val snapshot = runCatching { facade.catalogSnapshot() }.getOrNull()
        val catalog = runCatching { facade.currentAuthoritativeCatalog() }.getOrNull()
        return darkSearchPageResultFrom(result, snapshot, catalog)
    }

    private fun createAccountInLease(
        facade: P503LedgerFacade,
        kind: AccountKind,
        name: String,
    ): DarkCreateAccountResult {
        val command = facade.executeCatalogCommand ?: return DarkCreateAccountResult.Failed("当前版本暂不支持新建账户")
        var attempts = 0
        while (attempts <= DARK_ACCOUNT_CREATE_MAX_RETRIES) {
            val snapshot =
                runCatching { facade.catalogSnapshot() }.getOrNull()
                    ?: return DarkCreateAccountResult.Failed(DARK_LEDGER_NOT_READY_MESSAGE)
            if (snapshot.manageableAccounts.any { it.kind == kind && it.name == name }) {
                return DarkCreateAccountResult.Failed("已有同名账户")
            }
            val result =
                try {
                    command.createAccount(facade.ledgerId, name, kind, snapshot.catalogVersion)
                } catch (failure: Exception) {
                    return DarkCreateAccountResult.Failed("新建账户失败，请稍后再试")
                }
            when (result) {
                is CatalogCommandResult.Accepted,
                is CatalogCommandResult.NoChange,
                -> {
                    facade.refreshCatalog()
                    val created = findCreatedAccount(facade, kind, name)
                    return if (created != null) {
                        DarkCreateAccountResult.Created(created.first, created.second)
                    } else {
                        DarkCreateAccountResult.Failed("账户已创建，请刷新后查看")
                    }
                }

                is CatalogCommandResult.Conflict -> {
                    if (result.failureCode == CatalogFailureCode.CATALOG_VERSION_CONFLICT && attempts < DARK_ACCOUNT_CREATE_MAX_RETRIES) {
                        attempts += 1
                        facade.refreshCatalog()
                        continue
                    }
                    return DarkCreateAccountResult.Failed(darkCatalogFailureMessage(result.failureCode))
                }

                is CatalogCommandResult.Rejected ->
                    return DarkCreateAccountResult.Failed(darkCatalogFailureMessage(result.failureCode))
            }
        }
        return DarkCreateAccountResult.Failed("新建账户失败，请稍后再试")
    }

    private fun findCreatedAccount(
        facade: P503LedgerFacade,
        kind: AccountKind,
        name: String,
    ): Pair<com.unifiedledger.domain.AccountId, String>? {
        runCatching { facade.catalogSnapshot() }
            .getOrNull()
            ?.manageableAccounts
            ?.firstOrNull { it.kind == kind && it.name == name }
            ?.let { return it.accountId to it.name }
        val catalog = runCatching { facade.currentAuthoritativeCatalog() }.getOrNull() ?: return null
        val account =
            catalog.accounts.firstOrNull { candidate ->
                candidate.ledgerId == facade.ledgerId &&
                    candidate.kind == kind &&
                    candidate.name == name &&
                    candidate.realAccount &&
                    candidate.ownedByUser &&
                    candidate.systemRole == null
            } ?: return null
        return account.id to account.name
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
            } catch (cancelled: CancellationException) {
                throw cancelled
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
        val latestActivityMonth =
            try {
                when (val latest = flowQuery.firstPage(pageSize = 1)) {
                    is LedgerFlowPageResult.Success ->
                        latest.page.rows
                            .firstOrNull()
                            ?.statisticsAt
                            ?.let(MonthlyBuckets::bucketKey)
                    LedgerFlowPageResult.Unavailable -> null
                }
            } catch (failure: Exception) {
                null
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
                latestActivityMonth = latestActivityMonth,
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
                val snapshot = runCatching { facade.catalogSnapshot() }.getOrNull()
                val canVoid =
                    detailCorrectionAffordancesVisible(
                        kind = detail.kind,
                        creationEntry = detail.creationEntry,
                        isEffective = true,
                        hasCorrectionOrigin = false,
                        hasVoidTarget = facade.voidTransaction != null,
                        importFieldCorrectionEligible = detail.importFieldCorrectionEligible,
                    ).void
                val ordinaryOrigin =
                    snapshot
                        ?.let { transactionEditEntrance(detail, it) }
                        .let { it as? TransactionEditEntrance.Ordinary }
                        ?.origin
                val correctionWired =
                    facade.correctTransactionVersion != null && facade.resolveCorrectionCommitStatus != null
                val editVisible =
                    ordinaryOrigin != null &&
                        detailCorrectionAffordancesVisible(
                            kind = detail.kind,
                            creationEntry = detail.creationEntry,
                            isEffective = true,
                            hasCorrectionOrigin = true,
                            hasVoidTarget = facade.voidTransaction != null,
                            importFieldCorrectionEligible = detail.importFieldCorrectionEligible,
                        ).edit
                val canEdit = correctionWired && editVisible
                val editOrigin = if (canEdit) ordinaryOrigin else null
                val editCategoryOptions =
                    if (canEdit && snapshot != null) {
                        correctionCategoryOptions(snapshot, ordinaryOrigin?.categoryId)
                    } else {
                        emptyList()
                    }
                val editAccountOptions =
                    if (canEdit && snapshot != null) correctionAccountOptions(snapshot) else emptyList()
                val historyResult = facade.queryTransactionVersionHistory?.query(transactionId)
                val versionHistory =
                    (historyResult as? TransactionVersionHistoryResult.Success)
                        ?.history
                        ?.let(::darkVersionHistoryItems)
                        .orEmpty()
                val versionHistoryError =
                    historyResult
                        ?.let(::transactionVersionHistoryFailureText)
                        ?.takeIf { it.isNotEmpty() }
                DarkTransactionDetailResult.Loaded(
                    darkTransactionDetailData(
                        detail = detail,
                        canVoid = canVoid,
                        canEdit = canEdit,
                        editOrigin = editOrigin,
                        editCategoryOptions = editCategoryOptions,
                        editAccountOptions = editAccountOptions,
                        versionHistory = versionHistory,
                        versionHistoryError = versionHistoryError,
                    ),
                )
            }
            TransactionDetailResult.NotFound ->
                DarkTransactionDetailResult.Unavailable(DARK_DETAIL_NOT_FOUND_MESSAGE)
            TransactionDetailResult.InvalidState ->
                DarkTransactionDetailResult.Unavailable(DARK_DETAIL_INVALID_MESSAGE)
            TransactionDetailResult.Unavailable ->
                DarkTransactionDetailResult.Unavailable(DARK_DETAIL_READ_FAILED_MESSAGE)
        }
    }

    private fun correctInLease(
        facade: P503LedgerFacade,
        request: ExplicitlyConfirmedTransactionCorrection,
    ): DarkCorrectionResult {
        val useCase =
            facade.correctTransactionVersion
                ?: return DarkCorrectionResult.Rejected(DARK_EDIT_UNSUPPORTED_MESSAGE)
        val snapshot = request.toRequestSnapshot()
        return try {
            when (val result = useCase.execute(request)) {
                is CorrectTransactionVersionResult.Created,
                is CorrectTransactionVersionResult.NoChange,
                -> DarkCorrectionResult.Created
                CorrectTransactionVersionResult.StaleCurrentVersion ->
                    DarkCorrectionResult.StaleCurrentVersion(DARK_EDIT_STALE_VERSION_MESSAGE)
                is CorrectTransactionVersionResult.RequestIdentityConflict ->
                    DarkCorrectionResult.Rejected(DARK_VOID_IDENTITY_CONFLICT_MESSAGE)
                is CorrectTransactionVersionResult.Rejected ->
                    DarkCorrectionResult.Rejected(darkCorrectionRejectionMessage(result.code))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            DarkCorrectionResult.UnknownCommit(DARK_EDIT_UNKNOWN_COMMIT_MESSAGE, request.requestId, snapshot)
        }
    }

    private fun recheckCorrectionInLease(
        facade: P503LedgerFacade,
        requestId: RequestId,
        snapshot: TransactionCorrectionRequestSnapshot,
    ): DarkCorrectionResult {
        val resolver =
            facade.resolveCorrectionCommitStatus
                ?: return DarkCorrectionResult.UnknownCommit(
                    DARK_VOID_RECHECK_UNAVAILABLE_MESSAGE,
                    requestId,
                    snapshot,
                )
        return darkCorrectionResultFromResolution(
            requestId = requestId,
            snapshot = snapshot,
            resolution = resolver.resolve(facade.ledgerId, requestId, snapshot),
        )
    }

    private fun loadRecycleBinInLease(facade: P503LedgerFacade): DarkRecycleBinResult {
        val query =
            facade.queryRecycleBin
                ?: return DarkRecycleBinResult.Unavailable(DARK_RECYCLE_BIN_UNWIRED_MESSAGE)
        return darkRecycleBinResultFrom(query.query())
    }

    private fun restoreInLease(
        facade: P503LedgerFacade,
        transactionId: TransactionId,
        reason: VoidReason,
        requestId: RequestId,
        snapshot: TransactionVoidRequestSnapshot,
    ): DarkVoidResult {
        if (!snapshot.matchesLeasedRestore(facade.ledgerId, transactionId, reason)) {
            return DarkVoidResult.Rejected(DARK_VOID_IDENTITY_CONFLICT_MESSAGE)
        }
        val useCase =
            facade.restoreTransaction
                ?: return DarkVoidResult.Rejected(DARK_RESTORE_UNSUPPORTED_MESSAGE)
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
                    DarkVoidResult.Rejected(darkRestoreRejectionMessage(result.code))
                is VoidTransactionResult.RequestIdentityConflict ->
                    DarkVoidResult.Rejected(DARK_VOID_IDENTITY_CONFLICT_MESSAGE)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            DarkVoidResult.UnknownCommit(DARK_VOID_UNKNOWN_COMMIT_MESSAGE, requestId, snapshot)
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
        } catch (cancelled: CancellationException) {
            throw cancelled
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

    private fun loadAccountFlowInLease(
        facade: P503LedgerFacade,
        accountId: AccountId,
        cursor: P806AccountCursor?,
    ): DarkAccountFlowResult {
        val query =
            facade.p806AccountPostingsQuery
                ?: return DarkAccountFlowResult.Unavailable(DARK_ACCOUNT_FLOW_UNWIRED_MESSAGE)
        return when (val result = query.query(accountId, window = null, cursor = cursor)) {
            is P806SnapshotResult.Success -> {
                val view = result.snapshot
                if (view.ledgerId != facade.ledgerId || view.accountId != accountId) {
                    DarkAccountFlowResult.Unavailable(DARK_ACCOUNT_FLOW_READ_FAILED_MESSAGE)
                } else {
                    DarkAccountFlowResult.Loaded(
                        DarkAccountFlowPageData(
                            items = view.page.rows.map(::darkAccountPostingItem),
                            totalCount = view.totalCount,
                            nextCursor = view.page.nextCursor,
                        ),
                    )
                }
            }
            is P806SnapshotResult.Failed ->
                DarkAccountFlowResult.Unavailable(accountFlowFailureText(result.failure))
        }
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

/** Maps the snapshot-aware correction re-check resolution; never re-submits or swaps the id. */
internal fun darkCorrectionResultFromResolution(
    requestId: RequestId,
    snapshot: TransactionCorrectionRequestSnapshot,
    resolution: TransactionCorrectionCommitResolution,
): DarkCorrectionResult =
    when (resolution) {
        is TransactionCorrectionCommitResolution.MatchingReceipt -> DarkCorrectionResult.Created
        TransactionCorrectionCommitResolution.SnapshotConflict ->
            DarkCorrectionResult.Rejected(DARK_VOID_IDENTITY_CONFLICT_MESSAGE)
        TransactionCorrectionCommitResolution.Absent ->
            DarkCorrectionResult.UnknownCommit(DARK_VOID_RECHECK_ABSENT_MESSAGE, requestId, snapshot)
        TransactionCorrectionCommitResolution.Unavailable ->
            DarkCorrectionResult.UnknownCommit(
                DARK_VOID_RECHECK_UNAVAILABLE_MESSAGE,
                requestId,
                snapshot,
            )
    }
