package com.unifiedledger.ui

import com.unifiedledger.application.CatalogAuthority
import com.unifiedledger.application.CatalogCategoryReferenceProbe
import com.unifiedledger.application.CatalogCommandRequest
import com.unifiedledger.application.CatalogCommandResult
import com.unifiedledger.application.CatalogEntityIdSource
import com.unifiedledger.application.CatalogEntityIds
import com.unifiedledger.application.CatalogManagementCommitPort
import com.unifiedledger.application.CatalogManagementRequestIdSource
import com.unifiedledger.application.CatalogRequestId
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.CategoryTreeView
import com.unifiedledger.application.CommitOnceInvocationTracker
import com.unifiedledger.application.ConfirmedExpenseReceipt
import com.unifiedledger.application.ConfirmedExpenseTransactionFactory
import com.unifiedledger.application.ConfirmedIncomeReceipt
import com.unifiedledger.application.ConfirmedManualExpenseCommitPort
import com.unifiedledger.application.ConfirmedManualExpenseIdSource
import com.unifiedledger.application.ConfirmedManualExpenseResult
import com.unifiedledger.application.ConfirmedTransferReceipt
import com.unifiedledger.application.CurrentVersionRow
import com.unifiedledger.application.ExecuteCatalogCommand
import com.unifiedledger.application.ExecuteConfirmedManualExpense
import com.unifiedledger.application.ExecuteManualExpenseSave
import com.unifiedledger.application.ExecuteManualExpenseSubmission
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.application.ManualExpenseCommitRecord
import com.unifiedledger.application.ManualExpenseRequestIdSource
import com.unifiedledger.application.ManualIncomeCommitRecord
import com.unifiedledger.application.ManualTransferCommitRecord
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.QueryLedgerCurrentState
import com.unifiedledger.application.QueryManualExpenseOptions
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.ResolveManualExpenseCommitStatus
import com.unifiedledger.application.SummarizeLedgerActivity
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CatalogWrite
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.DomainViolation
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.shell.DarkCatalogCommandResult
import com.unifiedledger.ui.shell.DarkCatalogGateway
import com.unifiedledger.ui.shell.DarkCatalogSnapshotResult
import kotlin.time.Clock

internal val darkCatalogCny = CurrencyUnit("CNY", 2)

internal fun darkCatalogSampleSnapshot(version: Long = 3L): CatalogSnapshotView =
    CatalogSnapshotView(
        catalogVersion = version,
        manageableAccounts =
            listOf(
                ManageableAccountView(
                    accountId = AccountId("acc-cash"),
                    name = "现金账户",
                    kind = AccountKind.ASSET,
                    currency = darkCatalogCny,
                    active = true,
                    balanceMinorUnits = 12_500L,
                ),
            ),
        categories =
            listOf(
                CategoryTreeView(
                    categoryId = CategoryId("cat-food"),
                    parentId = null,
                    name = "餐饮",
                    kind = CategoryKind.EXPENSE,
                    active = true,
                    postingAccountId = null,
                ),
                CategoryTreeView(
                    categoryId = CategoryId("cat-food-lunch"),
                    parentId = CategoryId("cat-food"),
                    name = "午餐",
                    kind = CategoryKind.EXPENSE,
                    active = true,
                    postingAccountId = AccountId("post-food-lunch"),
                ),
                CategoryTreeView(
                    categoryId = CategoryId("cat-salary"),
                    parentId = null,
                    name = "薪资",
                    kind = CategoryKind.INCOME,
                    active = false,
                    postingAccountId = null,
                ),
                CategoryTreeView(
                    categoryId = CategoryId("cat-salary-base"),
                    parentId = CategoryId("cat-salary"),
                    name = "基本工资",
                    kind = CategoryKind.INCOME,
                    active = false,
                    postingAccountId = AccountId("post-salary-base"),
                ),
            ),
    )

internal class DarkCatalogFakeGateway(
    override val available: Boolean = true,
    var snapshot: CatalogSnapshotView =
        CatalogSnapshotView(
            catalogVersion = 1L,
            manageableAccounts = emptyList(),
            categories = emptyList(),
        ),
    var onCreateGroup: suspend (CategoryKind, String, String) -> DarkCatalogCommandResult = { _, _, _ ->
        DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
    },
    var onAppendChild: suspend (CategoryId, String) -> DarkCatalogCommandResult = { _, _ ->
        DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
    },
    var onRenameCategory: suspend (CategoryId, String) -> DarkCatalogCommandResult = { _, _ ->
        DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
    },
    var onSetCategoryActive: suspend (CategoryId, Boolean) -> DarkCatalogCommandResult = { _, _ ->
        DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
    },
    var onEnableCategoryGroup: suspend (CategoryId) -> DarkCatalogCommandResult = {
        DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
    },
    var onDeleteCategory: suspend (CategoryId) -> DarkCatalogCommandResult = {
        DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
    },
    var onRenameAccount: suspend (AccountId, String) -> DarkCatalogCommandResult = { _, _ ->
        DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
    },
    var onSetAccountActive: suspend (AccountId, Boolean) -> DarkCatalogCommandResult = { _, _ ->
        DarkCatalogCommandResult.Succeeded(CatalogNotice("已保存", error = false))
    },
    var onLoadSnapshot: (suspend () -> DarkCatalogSnapshotResult)? = null,
) : DarkCatalogGateway {
    override suspend fun loadCatalogSnapshot(): DarkCatalogSnapshotResult = onLoadSnapshot?.invoke() ?: DarkCatalogSnapshotResult.Loaded(snapshot)

    override suspend fun renameAccount(
        accountId: AccountId,
        newName: String,
    ): DarkCatalogCommandResult = onRenameAccount(accountId, newName)

    override suspend fun setAccountActive(
        accountId: AccountId,
        active: Boolean,
    ): DarkCatalogCommandResult = onSetAccountActive(accountId, active)

    override suspend fun createCategoryGroup(
        kind: CategoryKind,
        groupName: String,
        firstChildName: String,
    ): DarkCatalogCommandResult = onCreateGroup(kind, groupName, firstChildName)

    override suspend fun appendCategoryChild(
        parentId: CategoryId,
        name: String,
    ): DarkCatalogCommandResult = onAppendChild(parentId, name)

    override suspend fun renameCategory(
        categoryId: CategoryId,
        newName: String,
    ): DarkCatalogCommandResult = onRenameCategory(categoryId, newName)

    override suspend fun setCategoryActive(
        categoryId: CategoryId,
        active: Boolean,
    ): DarkCatalogCommandResult = onSetCategoryActive(categoryId, active)

    override suspend fun enableCategoryGroup(
        parentId: CategoryId,
    ): DarkCatalogCommandResult = onEnableCategoryGroup(parentId)

    override suspend fun deleteCategory(
        categoryId: CategoryId,
    ): DarkCatalogCommandResult = onDeleteCategory(categoryId)
}

internal fun darkCatalogOwnerForFacade(
    facade: P503LedgerFacade,
    depths: MutableList<Int>,
): Pair<LedgerLeaseScope, LedgerRuntimeOwner<P503LedgerFacade>> {
    val ownerHolder = arrayOfNulls<LedgerRuntimeOwner<P503LedgerFacade>>(1)
    val owner =
        LedgerRuntimeOwner(
            openGeneration = { facade },
            closeGraph = {},
            facadeOf = { graph ->
                val current = ownerHolder[0] ?: error("owner not initialized")
                depths += current.inFlightLeaseCount
                graph
            },
        )
    ownerHolder[0] = owner
    owner.startup()
    return LedgerLeaseScope(owner) to owner
}

internal fun darkCatalogTestFacade(
    catalogSnapshot: () -> CatalogSnapshotView?,
    commit: (CatalogCommandRequest, (CatalogAuthority) -> DomainResult<List<CatalogWrite>>) -> CatalogCommandResult,
    refreshCatalog: () -> Unit = {},
): P503LedgerFacade {
    val ledgerId = LedgerId("ledger-local-test")
    val catalog =
        (LedgerCatalog.create(accounts = emptyList(), categories = emptyList()) as DomainResult.Success).value
    val readPort = DarkCatalogEmptyReadPort()
    val resolver = ResolveManualExpenseCommitStatus(readPort)
    val tracker =
        CommitOnceInvocationTracker(
            ConfirmedManualExpenseCommitPort { _, _, _, _, _ ->
                ConfirmedManualExpenseResult.Rejected(DomainViolation.InvalidOrdinaryExpense)
            },
        )
    var requestCounter = 0
    val executeCatalogCommand =
        ExecuteCatalogCommand(
            commitPort = CatalogManagementCommitPort { request, apply -> commit(request, apply) },
            requestIdSource = CatalogManagementRequestIdSource { CatalogRequestId("cat-request-${requestCounter++}") },
            entityIdSource =
                CatalogEntityIdSource {
                    CatalogEntityIds(
                        manageableAccountId = AccountId("gen-account"),
                        postingAccountId = AccountId("gen-posting"),
                        parentCategoryId = CategoryId("gen-parent"),
                        childCategoryId = CategoryId("gen-child"),
                    )
                },
            categoryReferenceProbe = CatalogCategoryReferenceProbe { _, _ -> false },
        )
    val executeConfirmed =
        ExecuteConfirmedManualExpense(
            tracker,
            ConfirmedManualExpenseIdSource { error("unused id source") },
            ConfirmedExpenseTransactionFactory { _, _ -> error("unused factory") },
        )
    return P503LedgerFacade(
        ledgerId = ledgerId,
        currency = darkCatalogCny,
        catalog = catalog,
        parseAmount = ParseManualExpenseAmount(),
        baseOptionsProvider = QueryManualExpenseOptions(ledgerId, catalog),
        baseQueryCurrentState = QueryLedgerCurrentState(readPort, ledgerId, catalog),
        resolveCommitStatus = resolver,
        submitExpense = ExecuteManualExpenseSubmission(ExecuteManualExpenseSave(executeConfirmed), tracker, resolver),
        requestIdSource = ManualExpenseRequestIdSource { RequestId("req-catalog-test") },
        ledgerClock = LedgerClock { Clock.System.now() },
        baseSummarizeActivity = SummarizeLedgerActivity(catalog),
        catalogSnapshot = catalogSnapshot,
        executeCatalogCommand = executeCatalogCommand,
        refreshCatalog = refreshCatalog,
    )
}

internal class DarkCatalogEmptyReadPort : LedgerCurrentStateReadPort {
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
}
