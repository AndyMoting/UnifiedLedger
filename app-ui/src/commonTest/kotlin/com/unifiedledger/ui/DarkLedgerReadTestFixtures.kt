package com.unifiedledger.ui

import com.unifiedledger.application.BudgetAuthorityReader
import com.unifiedledger.application.CatalogAdmissionReader
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.CategoryTreeView
import com.unifiedledger.application.CommitOnceInvocationTracker
import com.unifiedledger.application.ConfirmationId
import com.unifiedledger.application.ConfirmedExpenseReceipt
import com.unifiedledger.application.ConfirmedExpenseTransactionFactory
import com.unifiedledger.application.ConfirmedIncomeReceipt
import com.unifiedledger.application.ConfirmedManualExpenseCommitPort
import com.unifiedledger.application.ConfirmedManualExpenseIdSource
import com.unifiedledger.application.ConfirmedManualExpenseResult
import com.unifiedledger.application.ConfirmedTransferReceipt
import com.unifiedledger.application.CorrectTransactionVersionCommitPort
import com.unifiedledger.application.CorrectTransactionVersionIdSource
import com.unifiedledger.application.CurrentVersionRow
import com.unifiedledger.application.ExecuteConfirmedManualExpense
import com.unifiedledger.application.ExecuteCorrectTransactionVersion
import com.unifiedledger.application.ExecuteManualExpenseSave
import com.unifiedledger.application.ExecuteManualExpenseSubmission
import com.unifiedledger.application.ExecuteRestoreTransaction
import com.unifiedledger.application.ExecuteVoidTransaction
import com.unifiedledger.application.ImportCreationConfirmationRow
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.application.ManualCreationChain
import com.unifiedledger.application.ManualCreationReceiptRow
import com.unifiedledger.application.ManualExpenseCommitRecord
import com.unifiedledger.application.ManualExpenseRequestIdSource
import com.unifiedledger.application.ManualIncomeCommitRecord
import com.unifiedledger.application.ManualTransferCommitRecord
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.QueryBudgetMonth
import com.unifiedledger.application.QueryLedgerCurrentState
import com.unifiedledger.application.QueryLedgerFlowPage
import com.unifiedledger.application.QueryManualExpenseOptions
import com.unifiedledger.application.QueryMonthlyActivity
import com.unifiedledger.application.QueryTransactionDetail
import com.unifiedledger.application.QueryTransactionVersionHistory
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.ResolveManualExpenseCommitStatus
import com.unifiedledger.application.ResolveTransactionCorrectionCommitStatus
import com.unifiedledger.application.ResolveTransactionVoidCommitStatus
import com.unifiedledger.application.SaveBudgetConfiguration
import com.unifiedledger.application.SummarizeLedgerActivity
import com.unifiedledger.application.TransactionCorrectionCommitRecord
import com.unifiedledger.application.TransactionReconciliationLegRow
import com.unifiedledger.application.TransactionVoidCommitPort
import com.unifiedledger.application.TransactionVoidCommitRecord
import com.unifiedledger.application.TransactionVoidFactIdSource
import com.unifiedledger.application.TransactionVoidFactIds
import com.unifiedledger.application.TransactionVoidPlan
import com.unifiedledger.application.TransactionVoidRequestIdentity
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.application.TransactionVoidTarget
import com.unifiedledger.application.VoidTransactionResult
import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.Category
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.DomainViolation
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersion
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.ui.shell.DarkAssetsResult
import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkLedgerPageResult
import com.unifiedledger.ui.shell.DarkLedgerReadGateway
import com.unifiedledger.ui.shell.DarkTransactionDetailResult
import com.unifiedledger.ui.shell.DarkVoidResult
import kotlinx.datetime.YearMonth
import kotlin.time.Instant

internal val darkLedgerReadLedgerId = LedgerId("ledger-dark-test")
internal val darkLedgerReadCny = CurrencyUnit("CNY", 2)
internal val darkLedgerReadUsd = CurrencyUnit("USD", 2)

internal val darkLedgerReadBankId = AccountId("a-bank")
internal val darkLedgerReadUsdAccountId = AccountId("a-usd")
internal val darkLedgerReadCardId = AccountId("l-card")
internal val darkLedgerReadUsdCardId = AccountId("l-usd")
internal val darkLedgerReadInactiveCardId = AccountId("l-old")
internal val darkLedgerReadHiddenEquityId = AccountId("h-equity")
internal val darkLedgerReadFoodExpenseAccountId = AccountId("a-food")

internal val darkLedgerReadFixedNow = Instant.parse("2026-12-17T04:00:00Z")
internal val darkLedgerReadClock = LedgerClock { darkLedgerReadFixedNow }

internal val darkLedgerReadCatalog: LedgerCatalog =
    (
        LedgerCatalog.create(
            accounts =
                listOf(
                    Account(
                        id = darkLedgerReadBankId,
                        ledgerId = darkLedgerReadLedgerId,
                        kind = AccountKind.ASSET,
                        currency = darkLedgerReadCny,
                        ownedByUser = true,
                        realAccount = true,
                        name = "银行卡",
                    ),
                    Account(
                        id = darkLedgerReadUsdAccountId,
                        ledgerId = darkLedgerReadLedgerId,
                        kind = AccountKind.ASSET,
                        currency = darkLedgerReadUsd,
                        ownedByUser = true,
                        realAccount = true,
                        name = "美元现金",
                    ),
                    Account(
                        id = darkLedgerReadCardId,
                        ledgerId = darkLedgerReadLedgerId,
                        kind = AccountKind.LIABILITY,
                        currency = darkLedgerReadCny,
                        ownedByUser = true,
                        realAccount = true,
                        name = "信用卡",
                    ),
                    Account(
                        id = darkLedgerReadUsdCardId,
                        ledgerId = darkLedgerReadLedgerId,
                        kind = AccountKind.LIABILITY,
                        currency = darkLedgerReadUsd,
                        ownedByUser = true,
                        realAccount = true,
                        name = "美元卡",
                    ),
                    Account(
                        id = darkLedgerReadInactiveCardId,
                        ledgerId = darkLedgerReadLedgerId,
                        kind = AccountKind.LIABILITY,
                        currency = darkLedgerReadCny,
                        ownedByUser = true,
                        realAccount = true,
                        name = "旧卡",
                        active = false,
                    ),
                    Account(
                        id = darkLedgerReadHiddenEquityId,
                        ledgerId = darkLedgerReadLedgerId,
                        kind = AccountKind.EQUITY,
                        currency = darkLedgerReadCny,
                        ownedByUser = false,
                        realAccount = false,
                        name = "权益",
                    ),
                    Account(
                        id = darkLedgerReadFoodExpenseAccountId,
                        ledgerId = darkLedgerReadLedgerId,
                        kind = AccountKind.EXPENSE,
                        currency = darkLedgerReadCny,
                        ownedByUser = false,
                        realAccount = false,
                        name = "餐饮支出",
                    ),
                ),
            categories =
                listOf(
                    Category(
                        id = CategoryId("c-food"),
                        ledgerId = darkLedgerReadLedgerId,
                        parentId = null,
                        postingAccountId = darkLedgerReadFoodExpenseAccountId,
                        active = true,
                        kind = CategoryKind.EXPENSE,
                        name = "餐饮",
                    ),
                ),
        ) as DomainResult.Success
    ).value

internal val darkLedgerReadSnapshot =
    CatalogSnapshotView(
        catalogVersion = 7L,
        manageableAccounts =
            listOf(
                ManageableAccountView(darkLedgerReadBankId, "银行卡", AccountKind.ASSET, darkLedgerReadCny, true, null),
                ManageableAccountView(darkLedgerReadUsdAccountId, "美元现金", AccountKind.ASSET, darkLedgerReadUsd, true, null),
                ManageableAccountView(darkLedgerReadCardId, "信用卡", AccountKind.LIABILITY, darkLedgerReadCny, true, null),
                ManageableAccountView(darkLedgerReadUsdCardId, "美元卡", AccountKind.LIABILITY, darkLedgerReadUsd, true, null),
                ManageableAccountView(darkLedgerReadInactiveCardId, "旧卡", AccountKind.LIABILITY, darkLedgerReadCny, false, null),
            ),
        categories =
            listOf(
                CategoryTreeView(
                    categoryId = CategoryId("c-food-root"),
                    parentId = null,
                    name = "饮食",
                    kind = CategoryKind.EXPENSE,
                    active = true,
                    postingAccountId = null,
                ),
                CategoryTreeView(
                    categoryId = CategoryId("c-food"),
                    parentId = CategoryId("c-food-root"),
                    name = "餐饮",
                    kind = CategoryKind.EXPENSE,
                    active = true,
                    postingAccountId = darkLedgerReadFoodExpenseAccountId,
                ),
            ),
    )

internal class DarkLedgerReadFakeReadPort(
    var rows: List<LedgerEntryRow>,
) : LedgerCurrentStateReadPort {
    var balanceSums: List<LedgerCurrentStateReadPort.AccountBalanceSum> = emptyList()
    var voidRecord: TransactionVoidCommitRecord? = null
    var manualCreatedIds: Set<String> = emptySet()
    var importCreatedIds: Set<String> = emptySet()
    var failUnboundedFlowPage: Boolean = false
    var versions: List<TransactionVersion> = emptyList()
    var versionReadFailure: Exception? = null
    var correctionRequestFailure: Exception? = null

    override fun loadTransactionVersions(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): List<TransactionVersion> {
        versionReadFailure?.let { throw it }
        return versions.filter { it.transactionId == transactionId }
    }

    override fun findTransactionCorrectionByRequest(
        ledgerId: LedgerId,
        requestId: RequestId,
    ): TransactionCorrectionCommitRecord? {
        correctionRequestFailure?.let { throw it }
        return null
    }

    override fun loadLedgerFlowPage(
        ledgerId: LedgerId,
        after: LedgerCurrentStateReadPort.LedgerFlowCursor?,
        pageSize: Int,
    ): LedgerCurrentStateReadPort.LedgerFlowPage {
        if (failUnboundedFlowPage) error("unbounded flow page read failed")
        return super<LedgerCurrentStateReadPort>.loadLedgerFlowPage(ledgerId, after, pageSize)
    }

    override fun loadCurrentRows(ledgerId: LedgerId): List<CurrentVersionRow> = emptyList()

    override fun findManualExpenseByRequest(
        ledgerId: LedgerId,
        requestId: RequestId,
    ): ManualExpenseCommitRecord? = null

    override fun findManualExpenseByReceipt(
        ledgerId: LedgerId,
        receipt: ConfirmedExpenseReceipt,
    ): ManualExpenseCommitRecord? = null

    override fun findManualIncomeByRequest(
        ledgerId: LedgerId,
        requestId: RequestId,
    ): ManualIncomeCommitRecord? = null

    override fun findManualIncomeByReceipt(
        ledgerId: LedgerId,
        receipt: ConfirmedIncomeReceipt,
    ): ManualIncomeCommitRecord? = null

    override fun findManualTransferByRequest(
        ledgerId: LedgerId,
        requestId: RequestId,
    ): ManualTransferCommitRecord? = null

    override fun findManualTransferByReceipt(
        ledgerId: LedgerId,
        receipt: ConfirmedTransferReceipt,
    ): ManualTransferCommitRecord? = null

    override fun accountBalanceSums(ledgerId: LedgerId): List<LedgerCurrentStateReadPort.AccountBalanceSum> = balanceSums

    override fun loadLedgerEntryRows(ledgerId: LedgerId): List<LedgerEntryRow> = rows

    override fun findImportCreationConfirmation(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): ImportCreationConfirmationRow? =
        if (transactionId.value in importCreatedIds) {
            ImportCreationConfirmationRow(
                confirmationId = "conf-import-${transactionId.value}",
                requestId = "req-import",
                candidateId = "cand-import",
                transactionId = transactionId,
                operationClass = "creation",
                confirmedAt = null,
            )
        } else {
            null
        }

    override fun findManualCreationReceipt(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): ManualCreationReceiptRow? =
        if (transactionId.value in manualCreatedIds) {
            ManualCreationReceiptRow(
                chain = ManualCreationChain.EXPENSE,
                confirmationId = "conf-manual-${transactionId.value}",
            )
        } else {
            null
        }

    override fun loadTransactionReconciliationLegs(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): List<TransactionReconciliationLegRow> = emptyList()

    override fun findTransactionVoidByRequest(
        ledgerId: LedgerId,
        requestId: RequestId,
    ): TransactionVoidCommitRecord? = voidRecord?.takeIf { it.ledgerId == ledgerId && it.requestId == requestId }
}

internal class DarkLedgerReadFakeVoidCommitPort : TransactionVoidCommitPort {
    var onCommit: (TransactionVoidRequestIdentity, TransactionVoidRequestSnapshot) -> VoidTransactionResult = { _, _ ->
        error("commit behavior not configured")
    }
    val calls = mutableListOf<Pair<TransactionVoidRequestIdentity, TransactionVoidRequestSnapshot>>()

    override fun commitOnce(
        identity: TransactionVoidRequestIdentity,
        requestSnapshot: TransactionVoidRequestSnapshot,
        plan: (TransactionVoidTarget) -> TransactionVoidPlan,
    ): VoidTransactionResult {
        calls += identity to requestSnapshot
        return onCommit(identity, requestSnapshot)
    }
}

internal class DarkLedgerReadFakeGateway(
    private val monthResult: DarkLedgerMonthResult,
    private val assetsResult: DarkAssetsResult,
) : DarkLedgerReadGateway {
    override suspend fun loadLedgerMonth(month: YearMonth?): DarkLedgerMonthResult = monthResult

    override suspend fun loadNextLedgerPage(
        month: YearMonth,
        cursor: LedgerCurrentStateReadPort.LedgerFlowCursor,
    ): DarkLedgerPageResult = DarkLedgerPageResult.Loaded(emptyList(), null)

    override suspend fun loadTransactionDetail(transactionId: TransactionId): DarkTransactionDetailResult = DarkTransactionDetailResult.Unavailable("fake detail")

    override suspend fun voidTransaction(
        transactionId: TransactionId,
        reason: VoidReason,
        requestId: RequestId,
    ): DarkVoidResult = DarkVoidResult.Rejected("fake void")

    override suspend fun recheckVoid(
        requestId: RequestId,
        snapshot: TransactionVoidRequestSnapshot,
    ): DarkVoidResult = DarkVoidResult.Rejected("fake recheck")

    override suspend fun loadAssets(): DarkAssetsResult = assetsResult
}

private class DarkLedgerReadGraph(
    val facade: P503LedgerFacade,
)

internal fun darkLedgerReadScopeFor(facade: P503LedgerFacade): LedgerLeaseScope {
    val owner =
        LedgerRuntimeOwner(
            openGeneration = { DarkLedgerReadGraph(facade) },
            closeGraph = {},
            facadeOf = { it.facade },
        )
    owner.startup()
    return LedgerLeaseScope(owner)
}

internal fun darkLedgerReadFacadeFor(
    port: DarkLedgerReadFakeReadPort,
    voidPort: DarkLedgerReadFakeVoidCommitPort? = null,
    correctionPort: CorrectTransactionVersionCommitPort? = null,
    restorePort: TransactionVoidCommitPort? = null,
    queryBudgetMonth: QueryBudgetMonth? = null,
    budgetAuthorityReader: BudgetAuthorityReader? = null,
    saveBudgetConfiguration: SaveBudgetConfiguration? = null,
    budgetExpectedCatalogVersion: () -> Long? = { null },
    ledgerClock: LedgerClock = darkLedgerReadClock,
): P503LedgerFacade {
    val resolver = ResolveManualExpenseCommitStatus(port)
    val commitPort =
        ConfirmedManualExpenseCommitPort { _, _, _, _, _ ->
            ConfirmedManualExpenseResult.Rejected(DomainViolation.InvalidOrdinaryExpense)
        }
    val tracker = CommitOnceInvocationTracker(commitPort)
    val executeConfirmed =
        ExecuteConfirmedManualExpense(
            tracker,
            ConfirmedManualExpenseIdSource { error("unused id source") },
            ConfirmedExpenseTransactionFactory { _, _ -> error("unused factory") },
        )
    val submission = ExecuteManualExpenseSubmission(ExecuteManualExpenseSave(executeConfirmed), tracker, resolver)
    val voidUseCase =
        voidPort?.let {
            ExecuteVoidTransaction(
                commitPort = it,
                idSource =
                    TransactionVoidFactIdSource {
                        TransactionVoidFactIds(ConfirmationId("conf-void"), "fact-void")
                    },
                clock = ledgerClock,
            )
        }
    val correctionUseCase =
        ExecuteCorrectTransactionVersion(
            commitPort =
                correctionPort ?: CorrectTransactionVersionCommitPort { _, _, _ ->
                    error("unused correction commit")
                },
            idSource = CorrectTransactionVersionIdSource { error("unused correction id source") },
            admissionReader = CatalogAdmissionReader { darkLedgerReadCatalog },
        )
    val restoreUseCase =
        restorePort?.let {
            ExecuteRestoreTransaction(
                commitPort = it,
                idSource =
                    TransactionVoidFactIdSource {
                        TransactionVoidFactIds(ConfirmationId("conf-restore"), "fact-restore")
                    },
                clock = ledgerClock,
                admissionReader = CatalogAdmissionReader { darkLedgerReadCatalog },
            )
        }
    return P503LedgerFacade(
        ledgerId = darkLedgerReadLedgerId,
        currency = darkLedgerReadCny,
        catalog = darkLedgerReadCatalog,
        parseAmount = ParseManualExpenseAmount(),
        baseOptionsProvider = QueryManualExpenseOptions(darkLedgerReadLedgerId, darkLedgerReadCatalog),
        baseQueryCurrentState = QueryLedgerCurrentState(port, darkLedgerReadLedgerId, darkLedgerReadCatalog),
        resolveCommitStatus = resolver,
        submitExpense = submission,
        requestIdSource = ManualExpenseRequestIdSource { RequestId("req-expense") },
        ledgerClock = ledgerClock,
        baseSummarizeActivity = SummarizeLedgerActivity(darkLedgerReadCatalog),
        catalogSnapshot = { darkLedgerReadSnapshot },
        baseQueryLedgerFlowPage = QueryLedgerFlowPage(port, darkLedgerReadLedgerId),
        baseQueryMonthlyActivity = QueryMonthlyActivity(port, darkLedgerReadLedgerId, darkLedgerReadCatalog, ledgerClock),
        queryBudgetMonth = queryBudgetMonth,
        saveBudgetConfiguration = saveBudgetConfiguration,
        budgetAuthorityReader = budgetAuthorityReader,
        budgetExpectedCatalogVersion = budgetExpectedCatalogVersion,
        baseQueryTransactionDetail = QueryTransactionDetail(port, darkLedgerReadLedgerId, darkLedgerReadCatalog),
        baseQueryTransactionVersionHistory = QueryTransactionVersionHistory(port, darkLedgerReadLedgerId),
        voidTransaction = voidUseCase,
        resolveVoidCommitStatus = ResolveTransactionVoidCommitStatus(port),
        correctTransactionVersion = correctionUseCase,
        resolveCorrectionCommitStatus = ResolveTransactionCorrectionCommitStatus(port),
        restoreTransaction = restoreUseCase,
    )
}

internal fun darkLedgerReadExpenseRow(
    id: String,
    statisticsAt: Instant,
    occurredAt: Instant = statisticsAt,
    amountMinor: Long,
    note: String,
): LedgerEntryRow =
    LedgerEntryRow(
        transactionId = TransactionId(id),
        currentVersionId = TransactionVersionId("v-$id"),
        kind = TransactionKind.EXPENSE,
        occurredAt = occurredAt,
        statisticsAt = statisticsAt,
        note = note,
        postings =
            listOf(
                Posting(
                    id = PostingId("p-food-$id"),
                    accountId = darkLedgerReadFoodExpenseAccountId,
                    amount = Money.ofMinor(amountMinor, darkLedgerReadCny),
                ),
                Posting(
                    id = PostingId("p-bank-$id"),
                    accountId = darkLedgerReadBankId,
                    amount = Money.ofMinor(-amountMinor, darkLedgerReadCny),
                ),
            ),
    )
