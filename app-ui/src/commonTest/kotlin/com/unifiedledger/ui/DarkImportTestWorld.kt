package com.unifiedledger.ui

import com.unifiedledger.application.CatalogAuthority
import com.unifiedledger.application.CatalogCategoryReferenceProbe
import com.unifiedledger.application.CatalogCommandPayload
import com.unifiedledger.application.CatalogCommandReceipt
import com.unifiedledger.application.CatalogCommandResult
import com.unifiedledger.application.CatalogEntityIdSource
import com.unifiedledger.application.CatalogEntityIds
import com.unifiedledger.application.CatalogFailureCode
import com.unifiedledger.application.CatalogManagementCommitPort
import com.unifiedledger.application.CatalogManagementRequestIdSource
import com.unifiedledger.application.CatalogReceiptOutcome
import com.unifiedledger.application.CatalogRequestId
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.CommitOnceInvocationTracker
import com.unifiedledger.application.ConfirmImportCandidate
import com.unifiedledger.application.ConfirmedExpenseTransactionFactory
import com.unifiedledger.application.ConfirmedManualExpenseCommitPort
import com.unifiedledger.application.ConfirmedManualExpenseIdSource
import com.unifiedledger.application.ConfirmedManualExpenseResult
import com.unifiedledger.application.ExecuteCatalogCommand
import com.unifiedledger.application.ExecuteConfirmedManualExpense
import com.unifiedledger.application.ExecuteManualExpenseSave
import com.unifiedledger.application.ExecuteManualExpenseSubmission
import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateFormalFactory
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportIdSource
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.ManualExpenseRequestIdSource
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.QueryImportCandidateDetail
import com.unifiedledger.application.QueryImportReviewRows
import com.unifiedledger.application.QueryLedgerCurrentState
import com.unifiedledger.application.QueryManualExpenseOptions
import com.unifiedledger.application.QueryManualIncomeOptions
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.ResolveManualExpenseCommitStatus
import com.unifiedledger.application.SummarizeLedgerActivity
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
import com.unifiedledger.ui.shell.LedgerLeaseDarkImportGateway
import kotlin.time.Instant

abstract class DarkImportTestSupport {
    protected val ledgerId = LedgerId("ledger-dark-import")
    protected val cny = CurrencyUnit("CNY", 2)
    protected val fixedNow = Instant.parse("2026-12-17T04:00:00Z")
    protected val clock = LedgerClock { fixedNow }

    protected val cashId = AccountId("a-cash")
    protected val bankId = AccountId("a-bank")
    protected val oldId = AccountId("a-old")
    protected val expensePostingId = AccountId("p-exp")
    protected val incomePostingId = AccountId("p-inc")

    protected val foodGroupId = CategoryId("c-food-group")
    protected val foodLeafId = CategoryId("c-food")
    protected val snackLeafId = CategoryId("c-snack")
    protected val otherGroupId = CategoryId("c-other-group")
    protected val otherLeafId = CategoryId("c-other-exp")
    protected val salaryGroupId = CategoryId("c-salary-group")
    protected val salaryLeafId = CategoryId("c-salary")

    protected val catalog: LedgerCatalog =
        (
            LedgerCatalog.create(
                accounts =
                    listOf(
                        Account(
                            id = cashId,
                            ledgerId = ledgerId,
                            kind = AccountKind.ASSET,
                            currency = cny,
                            ownedByUser = true,
                            realAccount = true,
                            name = "现金",
                        ),
                        Account(
                            id = bankId,
                            ledgerId = ledgerId,
                            kind = AccountKind.ASSET,
                            currency = cny,
                            ownedByUser = true,
                            realAccount = true,
                            name = "银行卡",
                        ),
                        Account(
                            id = oldId,
                            ledgerId = ledgerId,
                            kind = AccountKind.ASSET,
                            currency = cny,
                            ownedByUser = true,
                            realAccount = true,
                            name = "旧卡",
                            active = false,
                        ),
                        Account(
                            id = expensePostingId,
                            ledgerId = ledgerId,
                            kind = AccountKind.EXPENSE,
                            currency = cny,
                            ownedByUser = false,
                            realAccount = false,
                            name = "支出过账",
                        ),
                        Account(
                            id = incomePostingId,
                            ledgerId = ledgerId,
                            kind = AccountKind.INCOME,
                            currency = cny,
                            ownedByUser = false,
                            realAccount = false,
                            name = "收入过账",
                        ),
                    ),
                categories =
                    listOf(
                        Category(foodGroupId, ledgerId, null, null, true, CategoryKind.EXPENSE, "餐饮"),
                        Category(foodLeafId, ledgerId, foodGroupId, expensePostingId, true, CategoryKind.EXPENSE, "正餐"),
                        Category(snackLeafId, ledgerId, foodGroupId, expensePostingId, true, CategoryKind.EXPENSE, "饮品零食"),
                        Category(otherGroupId, ledgerId, null, null, true, CategoryKind.EXPENSE, "其他支出"),
                        Category(otherLeafId, ledgerId, otherGroupId, expensePostingId, true, CategoryKind.EXPENSE, "其他支出"),
                        Category(salaryGroupId, ledgerId, null, null, true, CategoryKind.INCOME, "工资薪酬"),
                        Category(salaryLeafId, ledgerId, salaryGroupId, incomePostingId, true, CategoryKind.INCOME, "工资"),
                    ),
            ) as DomainResult.Success
        ).value

    protected fun newWorld(
        candidateDetailBoundary: ((LedgerId, ImportCandidateId) -> ImportCandidateDetailResult)? = null,
        shareImportSource: ShareImportSourcePort? = null,
        manualRefundRead: com.unifiedledger.application.ManualRefundCandidatesReadPort? = null,
    ): DarkImportTestWorld =
        DarkImportTestWorld(
            ledgerId = ledgerId,
            cny = cny,
            catalog = catalog,
            clock = clock,
            candidateDetailBoundary = candidateDetailBoundary,
            shareImportSource = shareImportSource,
            manualRefundRead = manualRefundRead,
        )

    protected fun seedCatalogSnapshot(world: DarkImportTestWorld) {
        world.snapshot =
            CatalogSnapshotView(
                catalogVersion = 5L,
                manageableAccounts =
                    listOf(
                        com.unifiedledger.application.ManageableAccountView(cashId, "现金", AccountKind.ASSET, cny, true, null),
                        com.unifiedledger.application.ManageableAccountView(bankId, "银行卡", AccountKind.ASSET, cny, true, null),
                        com.unifiedledger.application.ManageableAccountView(oldId, "旧卡", AccountKind.ASSET, cny, false, null),
                    ),
                categories = emptyList(),
            )
    }

    protected fun seedWechatSnapshot(
        world: DarkImportTestWorld,
        wechatBalanceId: AccountId,
        active: Boolean,
    ) {
        world.snapshot =
            CatalogSnapshotView(
                catalogVersion = 5L,
                manageableAccounts =
                    listOf(
                        com.unifiedledger.application.ManageableAccountView(cashId, "现金", AccountKind.ASSET, cny, true, null),
                        com.unifiedledger.application.ManageableAccountView(bankId, "银行卡", AccountKind.ASSET, cny, true, null),
                        com.unifiedledger.application.ManageableAccountView(oldId, "旧卡", AccountKind.ASSET, cny, false, null),
                        com.unifiedledger.application.ManageableAccountView(wechatBalanceId, "微信零钱", AccountKind.ASSET, cny, active, null),
                    ),
                categories = emptyList(),
            )
    }
}

internal class DarkImportTestGraph(
    val facade: P503LedgerFacade,
)

class DarkImportTestWorld(
    private val ledgerId: LedgerId,
    private val cny: CurrencyUnit,
    private val catalog: LedgerCatalog,
    private val clock: LedgerClock,
    private val candidateDetailBoundary: ((LedgerId, ImportCandidateId) -> ImportCandidateDetailResult)? = null,
    private val shareImportSource: ShareImportSourcePort? = null,
    private val manualRefundRead: com.unifiedledger.application.ManualRefundCandidatesReadPort? = null,
) {
    internal var snapshot: CatalogSnapshotView =
        CatalogSnapshotView(
            catalogVersion = 5L,
            manageableAccounts = emptyList(),
            categories = emptyList(),
        )
    internal val events = mutableListOf<String>()
    internal var failCreateAccount = false
    internal var writeSuccessCount = 0
    internal var createdAccountId = AccountId("a-created")
    internal val readPort = FakeImportReadPort()
    internal val stateReadPort = FakeStateReadPort()
    internal val accountLinkRead = FakeAccountLinkRead()
    internal val accountLinkWrite = FakeAccountLinkWrite()
    internal val merchantMemory = FakeMerchantMemory()
    internal val fallbackPort = FakeFallbackPort()
    internal val prefillRead = FakePrefillRead()
    internal val decisionDraftPort = FakeDecisionDraftPort()
    internal val selectionPort = FakeSelectionPort()
    internal val mappingPort = FakeMappingPort()
    internal val routeCommit = FakeRouteCommitPort()
    internal val confirmCommit = FakeImportCommitPort()
    internal var confirmUseCasesProvider: (() -> ImportConfirmUseCaseSet?)? = null
    internal var refreshCalls = 0
    private var confirmRequestCounter = 0
    private var routeRequestCounter = 0
    private var catalogRequestCounter = 0

    internal val confirmUseCases: ImportConfirmUseCaseSet
    internal val facade: P503LedgerFacade
    internal val owner: LedgerRuntimeOwner<DarkImportTestGraph>
    internal val scope: LedgerLeaseScope
    internal val gateway: LedgerLeaseDarkImportGateway

    init {
        val catalogCommitPort =
            object : CatalogManagementCommitPort {
                override fun commitOnce(
                    request: com.unifiedledger.application.CatalogCommandRequest,
                    apply: (CatalogAuthority) -> DomainResult<List<com.unifiedledger.domain.CatalogWrite>>,
                ): CatalogCommandResult {
                    val payload = request.command
                    if (payload is CatalogCommandPayload.CreateAccount) {
                        events += "create"
                        if (failCreateAccount) {
                            return CatalogCommandResult.Rejected(CatalogFailureCode.CATALOG_NAME_CONFLICT)
                        }
                        snapshot =
                            snapshot.copy(
                                catalogVersion = snapshot.catalogVersion + 1,
                                manageableAccounts =
                                    snapshot.manageableAccounts +
                                        com.unifiedledger.application.ManageableAccountView(
                                            accountId = createdAccountId,
                                            name = payload.name,
                                            kind = payload.kind,
                                            currency = cny,
                                            active = true,
                                            balanceMinorUnits = null,
                                        ),
                            )
                        return CatalogCommandResult.Accepted(
                            CatalogCommandReceipt(
                                requestId = request.requestId,
                                outcome = CatalogReceiptOutcome.ACCEPTED,
                                newCatalogVersion = snapshot.catalogVersion,
                            ),
                        )
                    }
                    return CatalogCommandResult.Rejected(CatalogFailureCode.CATEGORY_LEVEL_NOT_SUPPORTED)
                }
            }
        val catalogEntityIds =
            CatalogEntityIdSource {
                CatalogEntityIds(
                    manageableAccountId = AccountId("e-acc"),
                    postingAccountId = AccountId("e-posting"),
                    parentCategoryId = CategoryId("e-parent"),
                    childCategoryId = CategoryId("e-child"),
                )
            }
        val executeCatalogCommand =
            ExecuteCatalogCommand(
                commitPort = catalogCommitPort,
                requestIdSource = CatalogManagementRequestIdSource { CatalogRequestId("cat-req-${catalogRequestCounter++}") },
                entityIdSource = catalogEntityIds,
                categoryReferenceProbe = CatalogCategoryReferenceProbe { _, _ -> false },
            )
        val detailQuery = QueryImportCandidateDetail(readPort)
        val useCase =
            ConfirmImportCandidate(
                commitPort = confirmCommit,
                idSource = ImportIdSource { error("unused id source") },
                createFormalTransaction = ImportCandidateFormalFactory { _, _ -> error("unused formal factory") },
                catalog = catalog,
            )
        confirmUseCases =
            ImportConfirmUseCaseSet(
                ordinaryFlow = useCase,
                transferFlow = useCase,
                creditExpense = useCase,
                creditRepayment = useCase,
                mixedPayment = useCase,
                refundReceipt = useCase,
            )
        val tracker =
            CommitOnceInvocationTracker(
                ConfirmedManualExpenseCommitPort { _, _, _, _, _ ->
                    ConfirmedManualExpenseResult.Rejected(DomainViolation.InvalidOrdinaryExpense)
                },
            )
        val baseFacade =
            P503LedgerFacade(
                ledgerId = ledgerId,
                currency = cny,
                catalog = catalog,
                parseAmount = ParseManualExpenseAmount(),
                baseOptionsProvider = QueryManualExpenseOptions(ledgerId, catalog),
                baseQueryCurrentState = QueryLedgerCurrentState(stateReadPort, ledgerId, catalog),
                resolveCommitStatus = ResolveManualExpenseCommitStatus(stateReadPort),
                submitExpense =
                    ExecuteManualExpenseSubmission(
                        ExecuteManualExpenseSave(
                            ExecuteConfirmedManualExpense(
                                tracker,
                                ConfirmedManualExpenseIdSource { error("unused") },
                                ConfirmedExpenseTransactionFactory { _, _ -> error("unused") },
                            ),
                        ),
                        tracker,
                        ResolveManualExpenseCommitStatus(stateReadPort),
                    ),
                requestIdSource = ManualExpenseRequestIdSource { RequestId("req-expense") },
                ledgerClock = clock,
                baseSummarizeActivity = SummarizeLedgerActivity(catalog),
                baseIncomeOptionsProvider = QueryManualIncomeOptions(ledgerId, catalog),
                catalogSnapshot = { snapshot },
                executeCatalogCommand = executeCatalogCommand,
                refreshCatalog = {
                    refreshCalls += 1
                },
                baseQueryImportReviewRows = QueryImportReviewRows(readPort),
                baseQueryImportCandidateDetail = detailQuery,
                importConfirmUseCases = { confirmUseCasesProvider?.invoke() ?: confirmUseCases },
                importConfirmRequestIdSource = { "req-${++confirmRequestCounter}" },
                replaceImportCandidateRoute = com.unifiedledger.application.ReplaceImportCandidateRoute(routeCommit),
                importRouteRequestIdSource = { "route-${++routeRequestCounter}" },
                importAccountLinkRead = accountLinkRead,
                importAccountLinkWrite = accountLinkWrite,
                importMerchantMemory = merchantMemory,
                importFallbackCategory = fallbackPort,
                importSessionPrefillRead = prefillRead,
                importDecisionDraft = decisionDraftPort,
                importSessionSelection = selectionPort,
                importMapping = mappingPort,
                shareImportSource = shareImportSource,
                readManualRefundCandidates = manualRefundRead,
            )
        facade = baseFacade
        val graph = DarkImportTestGraph(facade)
        owner =
            LedgerRuntimeOwner(
                openGeneration = { graph },
                closeGraph = {},
                facadeOf = { it.facade },
            )
        owner.startup()
        scope = LedgerLeaseScope(owner)
        gateway =
            LedgerLeaseDarkImportGateway(
                scope,
                onWriteSuccess = { writeSuccessCount += 1 },
                candidateDetailBoundary = candidateDetailBoundary,
            )
    }
}
