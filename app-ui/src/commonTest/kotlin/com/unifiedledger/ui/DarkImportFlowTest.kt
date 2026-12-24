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
import com.unifiedledger.application.IMPORT_ROUTE_REVIEW_FLAG_MISSING_LEG_AS_ORDINARY
import com.unifiedledger.application.ImportAccountLinkReadPort
import com.unifiedledger.application.ImportAccountLinkSummary
import com.unifiedledger.application.ImportAccountLinkWritePort
import com.unifiedledger.application.ImportCandidateCommitPort
import com.unifiedledger.application.ImportCandidateDecisionResult
import com.unifiedledger.application.ImportCandidateDecisionSnapshot
import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateDetailRow
import com.unifiedledger.application.ImportCandidateFormalFactory
import com.unifiedledger.application.ImportCandidateFormalizationInput
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCommitIds
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportDecisionDraftClearResult
import com.unifiedledger.application.ImportDecisionDraftInput
import com.unifiedledger.application.ImportDecisionDraftPort
import com.unifiedledger.application.ImportDecisionDraftReadResult
import com.unifiedledger.application.ImportDecisionDraftShape
import com.unifiedledger.application.ImportDecisionDraftWriteResult
import com.unifiedledger.application.ImportFallbackCategories
import com.unifiedledger.application.ImportFallbackCategoryPort
import com.unifiedledger.application.ImportFormalCommit
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportIdSource
import com.unifiedledger.application.ImportMappingDimension
import com.unifiedledger.application.ImportMappingPort
import com.unifiedledger.application.ImportMappingRecord
import com.unifiedledger.application.ImportMappingWriteResult
import com.unifiedledger.application.ImportMerchantMemoryPort
import com.unifiedledger.application.ImportReadableFields
import com.unifiedledger.application.ImportReceipt
import com.unifiedledger.application.ImportRefundRouting
import com.unifiedledger.application.ImportRefundUnlinkedReason
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportReviewReadPort
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportReviewRowsPage
import com.unifiedledger.application.ImportReviewRowsResult
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteProjection
import com.unifiedledger.application.ImportRouteRevisionCommitPort
import com.unifiedledger.application.ImportRouteRevisionRequest
import com.unifiedledger.application.ImportRouteRevisionResult
import com.unifiedledger.application.ImportSessionPrefillReadPort
import com.unifiedledger.application.ImportSessionSelectionPort
import com.unifiedledger.application.ImportSessionSelectionRecord
import com.unifiedledger.application.ImportSessionSelectionWriteResult
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.ManualExpenseCommitRecord
import com.unifiedledger.application.ManualExpenseRequestIdSource
import com.unifiedledger.application.ManualIncomeCommitRecord
import com.unifiedledger.application.ManualTransferCommitRecord
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.QueryImportCandidateDetail
import com.unifiedledger.application.QueryImportReviewRows
import com.unifiedledger.application.QueryLedgerCurrentState
import com.unifiedledger.application.QueryManualExpenseOptions
import com.unifiedledger.application.QueryManualIncomeOptions
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.ResolveManualExpenseCommitStatus
import com.unifiedledger.application.SpineDiagnostics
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
import com.unifiedledger.ui.shell.DARK_IMPORT_NOT_READY_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_READ_FAILED_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_ROUTE_HASH_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_ROUTE_MISMATCH_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_ROUTE_ROW_MISSING_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_SAME_MINUTE_TRANSFER_HINT
import com.unifiedledger.ui.shell.DarkImportAccountLinkStatus
import com.unifiedledger.ui.shell.DarkImportAccountLinksResult
import com.unifiedledger.ui.shell.DarkImportAccountOption
import com.unifiedledger.ui.shell.DarkImportBatchResult
import com.unifiedledger.ui.shell.DarkImportCategoryOption
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkImportConfirmResult
import com.unifiedledger.ui.shell.DarkImportLinkWriteResult
import com.unifiedledger.ui.shell.DarkImportPendingPageResult
import com.unifiedledger.ui.shell.DarkImportPreviewResult
import com.unifiedledger.ui.shell.DarkImportRefundOptionsResult
import com.unifiedledger.ui.shell.DarkImportUnknownCheckResult
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.LedgerLeaseDarkImportGateway
import com.unifiedledger.ui.shell.LedgerLeaseDarkLedgerReadGateway
import com.unifiedledger.ui.shell.darkApplyPlatformImportFallbacks
import com.unifiedledger.ui.shell.darkSameMinuteSameAmountTransferCandidateIds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

class DarkImportFlowTest {
    private val ledgerId = LedgerId("ledger-dark-import")
    private val cny = CurrencyUnit("CNY", 2)
    private val fixedNow = Instant.parse("2026-12-17T04:00:00Z")
    private val clock = LedgerClock { fixedNow }

    private val cashId = AccountId("a-cash")
    private val bankId = AccountId("a-bank")
    private val oldId = AccountId("a-old")
    private val expensePostingId = AccountId("p-exp")
    private val incomePostingId = AccountId("p-inc")

    private val foodGroupId = CategoryId("c-food-group")
    private val foodLeafId = CategoryId("c-food")
    private val snackLeafId = CategoryId("c-snack")
    private val otherGroupId = CategoryId("c-other-group")
    private val otherLeafId = CategoryId("c-other-exp")
    private val salaryGroupId = CategoryId("c-salary-group")
    private val salaryLeafId = CategoryId("c-salary")

    private val catalog: LedgerCatalog =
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

    private inner class World(
        private val candidateDetailBoundary: ((LedgerId, ImportCandidateId) -> ImportCandidateDetailResult)? = null,
        private val shareImportSource: ShareImportSourcePort? = null,
        private val manualRefundRead: com.unifiedledger.application.ManualRefundCandidatesReadPort? = null,
    ) {
        var snapshot: CatalogSnapshotView =
            CatalogSnapshotView(
                catalogVersion = 5L,
                manageableAccounts = emptyList(),
                categories = emptyList(),
            )
        val events = mutableListOf<String>()
        var failCreateAccount = false
        var writeSuccessCount = 0
        var createdAccountId = AccountId("a-created")
        val readPort = FakeImportReadPort()
        val stateReadPort = FakeStateReadPort()
        val accountLinkRead = FakeAccountLinkRead()
        val accountLinkWrite = FakeAccountLinkWrite()
        val merchantMemory = FakeMerchantMemory()
        val fallbackPort = FakeFallbackPort()
        val prefillRead = FakePrefillRead()
        val decisionDraftPort = FakeDecisionDraftPort()
        val selectionPort = FakeSelectionPort()
        val mappingPort = FakeMappingPort()
        val routeCommit = FakeRouteCommitPort()
        val confirmCommit = FakeImportCommitPort()
        var confirmUseCasesProvider: (() -> ImportConfirmUseCaseSet?)? = null
        var refreshCalls = 0
        private var confirmRequestCounter = 0
        private var routeRequestCounter = 0
        private var catalogRequestCounter = 0

        val confirmUseCases: ImportConfirmUseCaseSet
        val facade: P503LedgerFacade
        val owner: LedgerRuntimeOwner<Graph>
        val scope: LedgerLeaseScope
        val gateway: LedgerLeaseDarkImportGateway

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
                    ConfirmedManualExpenseCommitPort { _, _, _, _ ->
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
            val graph = Graph(facade)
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

    private class Graph(
        val facade: P503LedgerFacade,
    )

    private class FakeStateReadPort : LedgerCurrentStateReadPort {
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

    private class FakeImportReadPort : ImportReviewReadPort {
        var rows: List<ImportReviewRow> = emptyList()
        var sessionPageBehavior: ((String, Long, String?) -> ImportReviewRowsPage)? = null
        var ledgerPageBehavior: ((Long, String?) -> ImportReviewRowsPage)? = null
        var candidateIdQueryCount = 0
        var candidateIdQueryError: Throwable? = null
        var ledgerCountCalls = 0
        var sessionCountCalls = 0
        val details = mutableMapOf<ImportCandidateId, ImportCandidateDetailRow>()

        override fun loadImportReviewRows(ledgerId: LedgerId): List<ImportReviewRow> = rows

        override fun countImportReviewRows(
            ledgerId: LedgerId,
            onlyExpenseAndIncome: Boolean,
        ): Int? {
            ledgerCountCalls += 1
            return null
        }

        override fun countImportReviewRowsForSession(
            ledgerId: LedgerId,
            sessionInputRef: String,
            onlyExpenseAndIncome: Boolean,
        ): Int? {
            sessionCountCalls += 1
            return null
        }

        override fun loadImportReviewPage(
            ledgerId: LedgerId,
            pageSize: Long,
            afterCandidateId: String?,
        ): ImportReviewRowsPage =
            ledgerPageBehavior?.invoke(pageSize, afterCandidateId)
                ?: throw UnsupportedOperationException("ledger page read is not stubbed in this test")

        override fun loadImportReviewRowsForSessionPage(
            ledgerId: LedgerId,
            sessionInputRef: String,
            pageSize: Long,
            afterCandidateId: String?,
        ): ImportReviewRowsPage =
            sessionPageBehavior?.invoke(sessionInputRef, pageSize, afterCandidateId)
                ?: ImportReviewRowsPage(rows.filter { it.sourceInputRef == sessionInputRef }, null)

        override fun loadImportReviewRowsForCandidateIds(
            ledgerId: LedgerId,
            candidateIds: Collection<String>,
        ): List<ImportReviewRow> {
            candidateIdQueryCount += 1
            candidateIdQueryError?.let { throw it }
            return rows.filter { it.candidateId.value in candidateIds }
        }

        override fun loadImportCandidateDetail(
            ledgerId: LedgerId,
            candidateId: ImportCandidateId,
        ): ImportCandidateDetailRow? = details[candidateId]
    }

    private class FakeAccountLinkRead : ImportAccountLinkReadPort {
        var summaries: List<ImportAccountLinkSummary> = emptyList()
        var mappings: Map<String, AccountId> = emptyMap()
        var unlinkedCount = 0

        override fun loadSessionAccountLinks(
            ledgerId: LedgerId,
            inputRef: String,
        ): List<ImportAccountLinkSummary> = summaries

        override fun loadAccountMappings(
            ledgerId: LedgerId,
            formatId: String,
        ): Map<String, AccountId> = mappings

        override fun countUnlinkedSessionPaymentCandidates(
            ledgerId: LedgerId,
            inputRef: String,
        ): Int = unlinkedCount
    }

    private class FakeAccountLinkWrite : ImportAccountLinkWritePort {
        val saved = mutableListOf<Pair<String, Map<String, AccountId>>>()
        var events: MutableList<String>? = null

        override fun saveAccountMappings(
            ledgerId: LedgerId,
            formatId: String,
            mappings: Map<String, AccountId>,
            updatedAt: String,
        ) {
            events?.add("save")
            saved += formatId to mappings
        }
    }

    private class FakeMerchantMemory : ImportMerchantMemoryPort {
        var categories: Map<String, CategoryId> = emptyMap()
        val saved = mutableListOf<Pair<String, Map<String, CategoryId>>>()

        override fun loadMerchantCategories(
            ledgerId: LedgerId,
            formatId: String,
        ): Map<String, CategoryId> = categories

        override fun saveMerchantCategories(
            ledgerId: LedgerId,
            formatId: String,
            mappings: Map<String, CategoryId>,
            updatedAt: String,
        ) {
            saved += formatId to mappings
        }
    }

    private class FakeFallbackPort : ImportFallbackCategoryPort {
        data class Request(
            val expenseOther: Boolean,
            val incomeOther: Boolean,
            val redPacketExpense: Boolean,
            val redPacketIncome: Boolean,
        )

        val requests = mutableListOf<Request>()
        var result = ImportFallbackCategories()
        val ensureFallbackCalls = mutableListOf<Pair<CategoryKind, String>>()
        var fallbackByName: Map<String, CategoryId> = emptyMap()

        override fun ensureFallbackCategory(
            ledgerId: LedgerId,
            kind: CategoryKind,
            name: String,
        ): CategoryId? {
            ensureFallbackCalls += kind to name
            return fallbackByName[name]
        }

        override fun ensureStandardFallbacks(
            ledgerId: LedgerId,
            needExpenseOther: Boolean,
            needIncomeOther: Boolean,
            needRedPacketExpense: Boolean,
            needRedPacketIncome: Boolean,
        ): ImportFallbackCategories {
            requests += Request(needExpenseOther, needIncomeOther, needRedPacketExpense, needRedPacketIncome)
            return result
        }
    }

    private class FakePrefillRead : ImportSessionPrefillReadPort {
        var drafts: Map<ImportCandidateId, ImportDecisionDraftInput> = emptyMap()
        var mappings: List<ImportMappingRecord> = emptyList()

        override fun loadSessionDecisionDrafts(
            ledgerId: LedgerId,
            inputRef: String,
        ): Map<ImportCandidateId, ImportDecisionDraftInput> = drafts

        override fun loadAllImportMappings(ledgerId: LedgerId): List<ImportMappingRecord> = mappings
    }

    private class FakeDecisionDraftPort : ImportDecisionDraftPort {
        val stored = mutableMapOf<ImportCandidateId, com.unifiedledger.application.ImportDecisionDraft>()
        private var nextRevision = 1L
        var beforeSave: ((ImportCandidateId, ImportDecisionDraftInput, Long?) -> Unit)? = null

        override fun load(
            ledgerId: LedgerId,
            candidateId: ImportCandidateId,
        ): ImportDecisionDraftReadResult =
            stored[candidateId]?.let { ImportDecisionDraftReadResult.Found(it) }
                ?: ImportDecisionDraftReadResult.Absent

        override fun save(
            ledgerId: LedgerId,
            candidateId: ImportCandidateId,
            input: ImportDecisionDraftInput,
            expectedRevision: Long?,
            updatedAt: String,
        ): ImportDecisionDraftWriteResult {
            beforeSave?.invoke(candidateId, input, expectedRevision)
            val existing = stored[candidateId]
            if (expectedRevision == null && existing != null) return ImportDecisionDraftWriteResult.RevisionConflict
            if (expectedRevision != null && existing?.revision != expectedRevision) {
                return ImportDecisionDraftWriteResult.RevisionConflict
            }
            val revision = nextRevision++
            stored[candidateId] =
                com.unifiedledger.application.ImportDecisionDraft(
                    candidateId = candidateId,
                    input = input,
                    revision = revision,
                    updatedAt = updatedAt,
                )
            return ImportDecisionDraftWriteResult.Saved(revision)
        }

        override fun clear(
            ledgerId: LedgerId,
            candidateId: ImportCandidateId,
            expectedRevision: Long,
        ): ImportDecisionDraftClearResult {
            val existing = stored[candidateId] ?: return ImportDecisionDraftClearResult.Absent
            if (existing.revision != expectedRevision) return ImportDecisionDraftClearResult.RevisionConflict
            stored.remove(candidateId)
            return ImportDecisionDraftClearResult.Cleared
        }
    }

    private class FakeSelectionPort : ImportSessionSelectionPort {
        val records = mutableMapOf<Triple<LedgerId, String, Int>, ImportSessionSelectionRecord>()

        override fun readSelection(
            ledgerId: LedgerId,
            inputRef: String,
            recordOrdinal: Int,
        ): ImportSessionSelectionRecord? = records[Triple(ledgerId, inputRef, recordOrdinal)]

        override fun recordSelection(
            ledgerId: LedgerId,
            inputRef: String,
            recordOrdinal: Int,
            selected: Boolean,
        ): ImportSessionSelectionWriteResult {
            val key = Triple(ledgerId, inputRef, recordOrdinal)
            val existing = records[key]
            records[key] = ImportSessionSelectionRecord(defaultSelected = existing?.defaultSelected ?: selected, overrideSelected = selected)
            return ImportSessionSelectionWriteResult.Recorded(selected)
        }
    }

    private class FakeMappingPort : ImportMappingPort {
        val records = mutableMapOf<Pair<ImportMappingDimension, String>, ImportMappingRecord>()

        override fun readMapping(
            ledgerId: LedgerId,
            dimension: ImportMappingDimension,
            semanticKey: String,
        ): ImportMappingRecord? = records[dimension to semanticKey]

        override fun recordMapping(
            ledgerId: LedgerId,
            record: ImportMappingRecord,
        ): ImportMappingWriteResult {
            records[record.dimension to record.semanticKey] = record
            return ImportMappingWriteResult.Recorded
        }

        override fun recordMappings(
            ledgerId: LedgerId,
            records: List<ImportMappingRecord>,
        ): ImportMappingWriteResult {
            records.forEach { record -> this.records[record.dimension to record.semanticKey] = record }
            return ImportMappingWriteResult.Recorded
        }
    }

    private class FakeRouteCommitPort : ImportRouteRevisionCommitPort {
        val requests = mutableListOf<ImportRouteRevisionRequest>()
        var behavior: (ImportRouteRevisionRequest) -> ImportRouteRevisionResult = { ImportRouteRevisionResult.Accepted(1) }

        override fun commitRouteOnce(request: ImportRouteRevisionRequest): ImportRouteRevisionResult {
            requests += request
            return behavior(request)
        }
    }

    private class FakeImportCommitPort : ImportCandidateCommitPort {
        val calls = mutableListOf<Pair<ImportRequestIdentity, ImportCandidateDecisionSnapshot>>()
        var behavior: (ImportRequestIdentity, ImportCandidateDecisionSnapshot) -> ImportCandidateDecisionResult = { identity, snapshot ->
            ImportCandidateDecisionResult.Accepted(
                receipt = ImportReceipt(identity.requestId, null, null, snapshot.candidateId, null, null),
                returnedIds = emptyList(),
            )
        }

        override fun commitOnce(
            identity: ImportRequestIdentity,
            snapshot: ImportCandidateDecisionSnapshot,
            allocateIds: () -> ImportCommitIds,
            catalog: LedgerCatalog,
            createFormalTransaction: (input: ImportCandidateFormalizationInput, ids: ImportCommitIds) -> DomainResult<ImportFormalCommit>,
        ): ImportCandidateDecisionResult {
            calls += identity to snapshot
            return behavior(identity, snapshot)
        }

        override fun commitRejectOnce(
            identity: ImportRequestIdentity,
            snapshot: ImportCandidateDecisionSnapshot,
            allocateStatusId: () -> com.unifiedledger.application.ImportStatusHistoryId,
        ): ImportCandidateDecisionResult = error("unused")
    }

    private fun seedCatalogSnapshot(world: World) {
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

    private fun seedWechatSnapshot(
        world: World,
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

    private fun row(
        id: String,
        candidateKind: String = "ordinary_flow",
        direction: String = "out",
        statusToken: String = "settled",
        fundingRuleId: String? = null,
        amountMinor: Long = 1_000L,
        counterparty: String = "楼下便利店",
        itemText: String? = null,
        accountLinkKey: String? = "wechat",
        sessionFormatId: String = "wechat-xlsx",
        sessionDefaultSelected: Boolean = true,
        sourceInputRef: String = "sess",
        duplicateStatus: com.unifiedledger.application.ImportDuplicateStatus? = null,
        sessionReviewMarker: String? = null,
        currencyPrecision: Int = 2,
    ): ImportReviewRow =
        ImportReviewRow(
            candidateId = ImportCandidateId(id),
            candidateKind = candidateKind,
            sourceInputRef = sourceInputRef,
            amountMinor = amountMinor,
            currencyCode = "CNY",
            currencyPrecision = currencyPrecision,
            occurredAt = "2026-12-16T02:00:00Z",
            directionToken = direction,
            statusToken = statusToken,
            fundingState = ImportFundingState.SETTLED,
            completeness = ImportCompleteness.VALID_COMPLETE,
            contentHash = "sha256:$id",
            candidateStatus = "pending_confirmation",
            requiresConfirmation = true,
            confidence = "high",
            duplicateStatus = duplicateStatus,
            paymentProfileVariant = null,
            paymentProfileAssetLegKindToken = null,
            paymentProfileCreditLegKindToken = null,
            sessionFormatId = sessionFormatId,
            sessionDefaultSelected = sessionDefaultSelected,
            sessionRecordOrdinal = 1,
            sessionReviewMarker = sessionReviewMarker,
            fundingRuleId = fundingRuleId,
            readableFields =
                ImportReadableFields(
                    counterpartyText = counterparty,
                    itemText = itemText,
                    accountLinkKey = accountLinkKey,
                ),
        )

    @Test
    fun accountLinksClassifyLinkedMissingAndInactive() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            world.accountLinkRead.summaries =
                listOf(
                    ImportAccountLinkSummary("statement", 3L, cashId),
                    ImportAccountLinkSummary("wechat", 2L, oldId),
                    ImportAccountLinkSummary("alipay", 1L, null),
                )
            world.accountLinkRead.unlinkedCount = 4

            val result = assertIs<DarkImportAccountLinksResult.Loaded>(world.gateway.loadAccountLinks("sess"))

            assertEquals(2, result.unmappedCount)
            assertEquals(4, result.unlinkedRowCount)
            val statement = result.links.single { it.accountLinkKey == "statement" }
            assertEquals("账单账户", statement.label)
            assertEquals(DarkImportAccountLinkStatus.LINKED, statement.status)
            assertEquals(DarkImportAccountLinkStatus.INACTIVE, result.links.single { it.accountLinkKey == "wechat" }.status)
            assertEquals(DarkImportAccountLinkStatus.MISSING, result.links.single { it.accountLinkKey == "alipay" }.status)
            assertTrue(result.accounts.any { it.accountId == oldId && !it.active })
        }

    @Test
    fun createAndLinkAccountCreatesThenSavesMappingAndFailureDoesNotSave() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            world.accountLinkWrite.events = world.events

            world.failCreateAccount = true
            val failed = world.gateway.createAndLinkAccount("wechat-xlsx", "alipay", "新卡", AccountKind.ASSET)
            assertIs<DarkImportLinkWriteResult.Failed>(failed)
            assertTrue(world.accountLinkWrite.saved.isEmpty())
            assertFalse("save" in world.events)
            assertTrue("create" in world.events)

            world.events.clear()
            world.failCreateAccount = false
            val saved = world.gateway.createAndLinkAccount("wechat-xlsx", "alipay", "新卡", AccountKind.ASSET)
            assertIs<DarkImportLinkWriteResult.Saved>(saved)
            assertEquals(world.createdAccountId, saved.accountId)
            assertEquals(
                mapOf("alipay" to world.createdAccountId),
                world.accountLinkWrite.saved
                    .single()
                    .second,
            )
            assertEquals(listOf("create", "save"), world.events)

            val saveResult = world.gateway.saveAccountLink("wechat-xlsx", "statement", bankId)
            assertIs<DarkImportLinkWriteResult.Saved>(saveResult)
            assertEquals(bankId, saveResult.accountId)
            assertEquals(
                mapOf("statement" to bankId),
                world.accountLinkWrite.saved
                    .last()
                    .second,
            )
        }

    @Test
    fun previewPrefillFollowsPriorityAndRequestsOnlyNeededFallbacks() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val rowMemory = row("cand-1", counterparty = "楼下便利店", accountLinkKey = "wechat")
            val rowSaved = row("cand-2", counterparty = "咖啡店", accountLinkKey = "wechat")
            val rowFallback = row("cand-3", counterparty = "新商户", accountLinkKey = "wechat")
            val rowIncome = row("cand-4", direction = "in", counterparty = "公司", accountLinkKey = "wechat")
            world.readPort.rows = listOf(rowMemory, rowSaved, rowFallback, rowIncome)
            world.accountLinkRead.mappings = mapOf("wechat" to bankId)
            world.merchantMemory.categories =
                mapOf(
                    "楼下便利店" to snackLeafId,
                    "咖啡店" to snackLeafId,
                    "公司" to salaryLeafId,
                )
            world.prefillRead.drafts =
                mapOf(
                    rowSaved.candidateId to
                        ImportDecisionDraftInput(
                            shape = ImportDecisionDraftShape.ORDINARY_FLOW,
                            categoryId = foodLeafId,
                            fundingAccountId = cashId,
                        ),
                )
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val loaded = assertIs<DarkImportPreviewResult.Loaded>(world.gateway.loadPreviewSession("sess", "wechat-xlsx"))
            val byId = loaded.session.items.associateBy { it.candidateId.value }

            assertEquals(snackLeafId, byId.getValue("cand-1").defaultDecision.categoryId)
            assertEquals(bankId, byId.getValue("cand-1").defaultDecision.fundingAccountId)

            // The saved draft beats the merchant memory and the account mapping.
            assertEquals(foodLeafId, byId.getValue("cand-2").defaultDecision.categoryId)
            assertEquals(cashId, byId.getValue("cand-2").defaultDecision.fundingAccountId)

            // No memory/draft: the standard expense fallback fills the category.
            assertEquals(otherLeafId, byId.getValue("cand-3").defaultDecision.categoryId)
            assertEquals(bankId, byId.getValue("cand-3").defaultDecision.fundingAccountId)

            assertEquals(salaryLeafId, byId.getValue("cand-4").defaultDecision.categoryId)

            val fallbackRequest = world.fallbackPort.requests.single()
            assertTrue(fallbackRequest.expenseOther)
            assertFalse(fallbackRequest.incomeOther)
            assertFalse(fallbackRequest.redPacketExpense)
            assertFalse(fallbackRequest.redPacketIncome)
            assertTrue(world.refreshCalls > 0)
            assertTrue(otherLeafId in loaded.session.fallbackCategoryIds)
        }

    @Test
    fun userEditedMerchantMemoriesExcludeFallbackCategories() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val rowFallbackEdited = row("cand-a", counterparty = "新商户", accountLinkKey = "wechat")
            val rowEdited = row("cand-b", counterparty = "咖啡店", accountLinkKey = "wechat")
            world.readPort.rows = listOf(rowFallbackEdited, rowEdited)

            val decisions =
                mapOf(
                    rowFallbackEdited.candidateId to DarkImportConfirmDecision(categoryId = otherLeafId, fundingAccountId = cashId),
                    rowEdited.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId),
                )
            val result =
                world.gateway.confirmBatch(
                    sessionInputRef = "sess",
                    formatId = "wechat-xlsx",
                    candidateIds = setOf(rowFallbackEdited.candidateId, rowEdited.candidateId),
                    decisions = decisions,
                    userEditedCategoryCandidateIds = setOf(rowFallbackEdited.candidateId, rowEdited.candidateId),
                    fallbackCategoryIds = setOf(otherLeafId),
                )
            assertIs<DarkImportBatchResult.Completed>(result)

            assertEquals(1, world.merchantMemory.saved.size)
            assertEquals(
                mapOf("咖啡店" to foodLeafId),
                world.merchantMemory.saved
                    .single()
                    .second,
            )
            assertFalse(
                world.merchantMemory.saved
                    .single()
                    .second
                    .containsKey("新商户"),
            )
        }

    @Test
    fun missingLegTransferAndRefundUseTwoStepRouteThenConfirm() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out", counterparty = "转账")
            val refundRow =
                row(
                    "cand-refund",
                    candidateKind = "ordinary_flow",
                    direction = "in",
                    statusToken = "refund_settled",
                    fundingRuleId = "wechat-refund-income-v1",
                    counterparty = "退款",
                )
            world.readPort.rows = listOf(transferRow, refundRow)
            world.readPort.details[refundRow.candidateId] =
                ImportCandidateDetailRow(
                    row = refundRow,
                    statusHistoryCount = 0,
                    refundRouting = ImportRefundRouting.Unlinked(ImportRefundUnlinkedReason.NO_TRUSTED_ORIGINAL),
                )
            val decisions =
                mapOf(
                    transferRow.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId),
                    refundRow.candidateId to DarkImportConfirmDecision(categoryId = salaryLeafId, fundingAccountId = cashId),
                )

            val result =
                world.gateway.confirmBatch(
                    sessionInputRef = "sess",
                    formatId = "wechat-xlsx",
                    candidateIds = setOf(transferRow.candidateId, refundRow.candidateId),
                    decisions = decisions,
                )
            val completed = assertIs<DarkImportBatchResult.Completed>(result)
            assertEquals(2, completed.results.count { it.outcome is com.unifiedledger.ui.ImportBatchItemOutcome.Confirmed })
            assertEquals(2, world.routeCommit.requests.size)
            assertEquals(2, world.confirmCommit.calls.size)

            val transferRoute = world.routeCommit.requests.single { it.candidateId == transferRow.candidateId }
            assertEquals(com.unifiedledger.application.ImportRouteKind.ORDINARY_EXPENSE, transferRoute.routeKind)
            assertEquals(foodLeafId, transferRoute.categoryId)
            assertEquals(cashId, transferRoute.fundingAccountId)
            assertTrue(
                transferRoute.identity.requestId.value
                    .startsWith("route-"),
            )
            assertNotNull(transferRoute.reviewFlags)
            assertTrue(transferRoute.reviewFlags!!.contains("missing-leg-as-ordinary"))

            val refundRoute = world.routeCommit.requests.single { it.candidateId == refundRow.candidateId }
            assertEquals(com.unifiedledger.application.ImportRouteKind.REFUND_FALLBACK_INCOME, refundRoute.routeKind)
            assertEquals(salaryLeafId, refundRoute.categoryId)
            assertEquals(cashId, refundRoute.fundingAccountId)
            assertTrue(
                refundRoute.identity.requestId.value
                    .startsWith("route-"),
            )
            assertTrue(transferRoute.identity.requestId != refundRoute.identity.requestId)
            assertTrue(refundRoute.reviewFlags!!.contains("refund-fallback-unlinked"))

            world.confirmCommit.calls.forEach { (_, snapshot) ->
                assertEquals(1, snapshot.routeSequence)
                assertIs<ImportConfirmDecisionFields.OrdinaryFlow>(snapshot.confirmDecisionFields)
            }
            // Confirm requests use their own request ids, never the route append ids.
            val confirmIds = world.confirmCommit.calls.map { it.first.requestId.value }
            assertTrue(confirmIds.none { it.startsWith("route-") })
        }

    @Test
    fun failedRoutePreAppendNeverConfirmsTheItem() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out")
            world.readPort.rows = listOf(transferRow)
            world.routeCommit.behavior = { request ->
                ImportRouteRevisionResult.Rejected(SpineDiagnostics.routeShapeInvalid(request.candidateId))
            }

            val result =
                world.gateway.confirmBatch(
                    sessionInputRef = "sess",
                    formatId = "wechat-xlsx",
                    candidateIds = setOf(transferRow.candidateId),
                    decisions = mapOf(transferRow.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)),
                )
            val completed = assertIs<DarkImportBatchResult.Completed>(result)
            assertEquals(1, world.routeCommit.requests.size)
            assertTrue(world.confirmCommit.calls.isEmpty())
            val outcome = assertIs<com.unifiedledger.ui.ImportBatchItemOutcome.Rejected>(completed.results.single().outcome)
            assertEquals("SPINE_ROUTE_SHAPE_INVALID", outcome.code)
        }

    @Test
    fun unknownCommitPausesAndRecheckReplaysTheSameRequestId() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val row1 = row("cand-1", counterparty = "商户一")
            val row2 = row("cand-2", counterparty = "商户二")
            world.readPort.rows = listOf(row1, row2)
            var failedOnce = false
            world.confirmCommit.behavior = { identity, snapshot ->
                if (!failedOnce) {
                    failedOnce = true
                    error("lost verdict")
                }
                ImportCandidateDecisionResult.Accepted(
                    receipt = ImportReceipt(identity.requestId, null, null, snapshot.candidateId, null, null),
                    returnedIds = emptyList(),
                )
            }
            val decisions =
                mapOf(
                    row1.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId),
                    row2.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId),
                )

            val paused =
                assertIs<DarkImportBatchResult.PausedAtUnknown>(
                    world.gateway.confirmBatch(
                        sessionInputRef = "sess",
                        formatId = "wechat-xlsx",
                        candidateIds = setOf(row1.candidateId, row2.candidateId),
                        decisions = decisions,
                    ),
                )
            assertEquals(1, paused.results.size)
            assertIs<com.unifiedledger.ui.ImportBatchItemOutcome.Unknown>(paused.results.single().outcome)
            assertEquals(row1.candidateId, paused.unknownItem.candidateId)
            assertEquals("req-1", paused.unknownItem.requestId.value)
            assertEquals(1, paused.remainingItems.size)
            assertEquals(row2.candidateId, paused.remainingItems.single().candidateId)
            assertEquals(
                "req-2",
                paused.remainingItems
                    .single()
                    .requestId.value,
            )

            val recheck =
                world.gateway.recheckUnknownBatchItem(
                    item = paused.unknownItem,
                    decisions = decisions,
                    confirmedAt = paused.confirmedAt,
                )
            val confirmed = assertIs<DarkImportUnknownCheckResult.Confirmed>(recheck)
            assertEquals("req-1", confirmed.receipt.requestId.value)
            assertEquals(2, world.confirmCommit.calls.size)
            assertEquals(
                "req-1",
                world.confirmCommit.calls[1]
                    .first.requestId.value,
            )
            assertEquals(
                row1.candidateId,
                world.confirmCommit.calls[1]
                    .second.candidateId,
            )

            val resumed =
                assertIs<DarkImportBatchResult.Completed>(
                    world.gateway.confirmBatch(
                        sessionInputRef = "sess",
                        formatId = "wechat-xlsx",
                        candidateIds = setOf(row2.candidateId),
                        decisions = decisions,
                        existingItems = paused.remainingItems,
                        confirmedAt = paused.confirmedAt,
                    ),
                )
            assertEquals(1, resumed.results.size)
            assertIs<com.unifiedledger.ui.ImportBatchItemOutcome.Confirmed>(resumed.results.single().outcome)
            assertTrue(resumed.remainingItems.isEmpty())
            assertEquals(3, world.confirmCommit.calls.size)
            assertEquals(
                "req-2",
                world.confirmCommit.calls[2]
                    .first.requestId.value,
            )
            assertNull(
                resumed.results
                    .single()
                    .item.route,
            )
        }

    @Test
    fun previewFillsPlatformFallbackForUnlinkedRowsButNeverTouchesTransferFlow() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val unlinked = row("cand-unlinked", counterparty = "新商户", accountLinkKey = "/")
            val transfer = row("cand-transfer", candidateKind = "transfer_flow", direction = "out", accountLinkKey = "/")
            world.readPort.rows = listOf(unlinked, transfer)
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val loaded =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx"),
                )
            val items = loaded.session.items.associateBy { it.candidateId.value }
            val filled = items.getValue("cand-unlinked").defaultDecision
            assertEquals(cashId, filled.fundingAccountId)
            assertEquals(otherLeafId, filled.categoryId)

            val untouched = items.getValue("cand-transfer").defaultDecision
            assertNull(untouched.fundingAccountId)
            assertNull(untouched.categoryId)
            assertNull(untouched.fromAccountId)
            assertNull(untouched.toAccountId)

            val preferred =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx", bankId),
                )
            assertEquals(
                bankId,
                preferred.session.items
                    .single { it.candidateId.value == "cand-unlinked" }
                    .defaultDecision
                    .fundingAccountId,
            )
        }

    @Test
    fun pendingLoadPrefillsFallbacksAndConfirmPreAppendsRouteBeforeConfirming() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val transferRow =
                row(
                    "cand-pending-transfer",
                    candidateKind = "transfer_flow_missing_leg",
                    direction = "out",
                    counterparty = "转账",
                    accountLinkKey = "/",
                )
            world.readPort.rows = listOf(transferRow)
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val loaded = assertIs<DarkImportPendingPageResult.Loaded>(world.gateway.loadPendingCandidates("sess", null))
            val item = loaded.items.single()
            assertTrue(item.selectable)
            assertTrue(item.needsRoutePreAppend)
            assertEquals(cashId, item.defaultDecision.fundingAccountId)
            assertEquals(otherLeafId, item.defaultDecision.categoryId)

            val confirmed =
                assertIs<DarkImportConfirmResult.Accepted>(
                    world.gateway.confirmCandidate(transferRow.candidateId, item.defaultDecision),
                )
            assertEquals(1, world.routeCommit.requests.size)
            assertEquals(1, world.confirmCommit.calls.size)
            val route = world.routeCommit.requests.single()
            assertEquals(com.unifiedledger.application.ImportRouteKind.ORDINARY_EXPENSE, route.routeKind)
            assertEquals(otherLeafId, route.categoryId)
            assertEquals(cashId, route.fundingAccountId)
            assertEquals(
                1,
                world.confirmCommit.calls
                    .single()
                    .second.routeSequence,
            )
            assertTrue(confirmed.receipt.candidateId == transferRow.candidateId)
        }

    @Test
    fun previewLoadsAllPagesBeyond200RowsIncludingEarlierMonths() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val allRows =
                (1..250).map { index ->
                    val month = if (index <= 200) "2026-12" else "2026-10"
                    row(
                        id = "cand-$index",
                        counterparty = "示例商户$index",
                        accountLinkKey = "wechat",
                    ).copy(occurredAt = "$month-15T02:00:00Z")
                }
            world.readPort.rows = allRows
            val requestedCursors = mutableListOf<String?>()
            world.readPort.sessionPageBehavior = { sessionInputRef, pageSize, afterCandidateId ->
                requestedCursors += afterCandidateId
                val matching = allRows.filter { it.sourceInputRef == sessionInputRef }
                val startIndex =
                    if (afterCandidateId == null) {
                        0
                    } else {
                        matching.indexOfFirst { it.candidateId.value == afterCandidateId } + 1
                    }
                val slice = matching.drop(startIndex).take(pageSize.toInt())
                val nextCursor =
                    if (startIndex + slice.size < matching.size) {
                        slice.lastOrNull()?.candidateId?.value
                    } else {
                        null
                    }
                ImportReviewRowsPage(slice, nextCursor)
            }
            world.accountLinkRead.mappings = mapOf("wechat" to bankId)
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val loaded =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx"),
                )

            assertEquals(250, loaded.session.items.size)
            assertNull(loaded.session.nextAfterCandidateId)
            assertEquals(listOf(null, "cand-200"), requestedCursors)
            assertTrue(loaded.session.items.any { it.candidateId.value == "cand-250" })
        }

    @Test
    fun previewPaginationDeduplicatesCandidatesAcrossOverlappingPages() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val firstRow = row("cand-1", counterparty = "示例商户一")
            val secondRow = row("cand-2", counterparty = "示例商户二")
            val thirdRow = row("cand-3", counterparty = "示例商户三")
            world.readPort.rows = listOf(firstRow, secondRow, thirdRow)
            world.readPort.sessionPageBehavior = { _, _, afterCandidateId ->
                when (afterCandidateId) {
                    null -> ImportReviewRowsPage(listOf(firstRow, secondRow), "cand-2")
                    "cand-2" -> ImportReviewRowsPage(listOf(secondRow, thirdRow), null)
                    else -> ImportReviewRowsPage(emptyList(), null)
                }
            }
            world.accountLinkRead.mappings = mapOf("wechat" to bankId)
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val loaded =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx"),
                )

            val ids = loaded.session.items.map { it.candidateId.value }
            assertEquals(listOf("cand-1", "cand-2", "cand-3"), ids)
            assertEquals(ids.size, ids.toSet().size)
        }

    @Test
    fun previewPaginationFailsClosedWhenEmptyPageStillHasCursor() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val firstRow = row("cand-1", counterparty = "示例商户")
            world.readPort.rows = listOf(firstRow)
            var calls = 0
            world.readPort.sessionPageBehavior = { _, _, afterCandidateId ->
                calls += 1
                if (afterCandidateId == null) {
                    ImportReviewRowsPage(listOf(firstRow), "cand-1")
                } else {
                    ImportReviewRowsPage(emptyList(), "cand-1")
                }
            }
            world.accountLinkRead.mappings = mapOf("wechat" to bankId)
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val result = world.gateway.loadPreviewSession("sess", "wechat-xlsx")

            assertEquals(2, calls)
            val unavailable = assertIs<DarkImportPreviewResult.Unavailable>(result)
            assertEquals(DARK_IMPORT_READ_FAILED_MESSAGE, unavailable.message)
        }

    @Test
    fun previewPaginationGuardsAgainstRepeatedCursor() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val firstRow = row("cand-1", counterparty = "示例商户", accountLinkKey = "wechat")
            world.readPort.rows = listOf(firstRow)
            var calls = 0
            world.readPort.sessionPageBehavior = { _, _, _ ->
                calls += 1
                ImportReviewRowsPage(listOf(firstRow), "cand-1")
            }
            world.accountLinkRead.mappings = mapOf("wechat" to bankId)
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val result = world.gateway.loadPreviewSession("sess", "wechat-xlsx")

            assertEquals(2, calls)
            val unavailable = assertIs<DarkImportPreviewResult.Unavailable>(result)
            assertEquals(DARK_IMPORT_READ_FAILED_MESSAGE, unavailable.message)
        }

    @Test
    fun previewPaginationFailsClosedWhenPageBoundExceeded() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            var calls = 0
            world.readPort.sessionPageBehavior = { _, _, _ ->
                calls += 1
                ImportReviewRowsPage(
                    listOf(row("cand-$calls", counterparty = "示例商户$calls")),
                    "cursor-$calls",
                )
            }
            world.accountLinkRead.mappings = mapOf("wechat" to bankId)
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val result = world.gateway.loadPreviewSession("sess", "wechat-xlsx")

            assertEquals(500, calls)
            val unavailable = assertIs<DarkImportPreviewResult.Unavailable>(result)
            assertEquals(DARK_IMPORT_READ_FAILED_MESSAGE, unavailable.message)
        }

    @Test
    fun wechatUnlinkedIncomePrefersWechatBalanceAndFallsBackToPreferredDefault() {
        val wechatBalanceId = AccountId("a-wechat-balance")
        val accountsWithWechat =
            listOf(
                DarkImportAccountOption(cashId, "现金", AccountKind.ASSET, active = true),
                DarkImportAccountOption(bankId, "银行卡", AccountKind.ASSET, active = true),
                DarkImportAccountOption(wechatBalanceId, "微信零钱", AccountKind.ASSET, active = true),
            )
        val accountsWithoutWechat =
            listOf(
                DarkImportAccountOption(cashId, "现金", AccountKind.ASSET, active = true),
                DarkImportAccountOption(bankId, "银行卡", AccountKind.ASSET, active = true),
            )
        val expenseCategories = listOf(DarkImportCategoryOption(otherLeafId, "其他支出"))
        val incomeCategories = listOf(DarkImportCategoryOption(salaryLeafId, "工资"))
        val incomeRow = row("cand-wechat-in", direction = "in", counterparty = "红包收入", accountLinkKey = "/")
        val expenseRow = row("cand-wechat-out", direction = "out", counterparty = "普通支出", accountLinkKey = "/")

        val withPreferred =
            darkApplyPlatformImportFallbacks(
                rows = listOf(incomeRow, expenseRow),
                drafts = emptyMap(),
                accounts = accountsWithWechat,
                expenseCategories = expenseCategories,
                incomeCategories = incomeCategories,
                fallbackCategories = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId, otherIncomeCategoryId = salaryLeafId),
                formatId = "wechat-xlsx",
                preferredFundingAccountId = bankId,
            )
        assertEquals(bankId, withPreferred.getValue(incomeRow.candidateId).fundingAccountId)
        assertEquals(bankId, withPreferred.getValue(expenseRow.candidateId).fundingAccountId)

        val withoutPreferred =
            darkApplyPlatformImportFallbacks(
                rows = listOf(incomeRow),
                drafts = emptyMap(),
                accounts = accountsWithWechat,
                expenseCategories = expenseCategories,
                incomeCategories = incomeCategories,
                fallbackCategories = ImportFallbackCategories(otherIncomeCategoryId = salaryLeafId),
                formatId = "wechat-xlsx",
                preferredFundingAccountId = null,
            )
        assertEquals(wechatBalanceId, withoutPreferred.getValue(incomeRow.candidateId).fundingAccountId)

        val withoutWechat =
            darkApplyPlatformImportFallbacks(
                rows = listOf(incomeRow),
                drafts = emptyMap(),
                accounts = accountsWithoutWechat,
                expenseCategories = expenseCategories,
                incomeCategories = incomeCategories,
                fallbackCategories = ImportFallbackCategories(otherIncomeCategoryId = salaryLeafId),
                formatId = "wechat-xlsx",
                preferredFundingAccountId = bankId,
            )
        assertEquals(bankId, withoutWechat.getValue(incomeRow.candidateId).fundingAccountId)
    }

    @Test
    fun gatewayWechatPrefillsUnlinkedIncomeToWechatBalanceButNotOrdinaryExpense() =
        runBlocking {
            val world = World()
            val wechatBalanceId = AccountId("a-wechat-balance")
            seedWechatSnapshot(world, wechatBalanceId, active = true)
            val incomeRow = row("cand-wechat-in", direction = "in", counterparty = "红包收入", accountLinkKey = "/")
            val expenseRow = row("cand-wechat-out", direction = "out", counterparty = "普通支出", accountLinkKey = "/")
            world.readPort.rows = listOf(incomeRow, expenseRow)
            world.fallbackPort.result =
                ImportFallbackCategories(
                    otherExpenseCategoryId = otherLeafId,
                    otherIncomeCategoryId = salaryLeafId,
                )

            val withPreferred =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx", bankId),
                )
            val preferredItems = withPreferred.session.items.associateBy { it.candidateId.value }
            assertEquals(bankId, preferredItems.getValue("cand-wechat-in").defaultDecision.fundingAccountId)
            assertEquals(bankId, preferredItems.getValue("cand-wechat-out").defaultDecision.fundingAccountId)

            val withoutPreferred =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx", null),
                )
            val defaultItems = withoutPreferred.session.items.associateBy { it.candidateId.value }
            assertEquals(wechatBalanceId, defaultItems.getValue("cand-wechat-in").defaultDecision.fundingAccountId)
        }

    @Test
    fun gatewayWechatKeepsExplicitPaymentMethodAndSkipsNonWechatFormats() =
        runBlocking {
            val world = World()
            val wechatBalanceId = AccountId("a-wechat-balance")
            seedWechatSnapshot(world, wechatBalanceId, active = true)
            val linkedIncome = row("cand-linked-in", direction = "in", counterparty = "红包收入", accountLinkKey = "wechat")
            world.readPort.rows = listOf(linkedIncome)
            world.accountLinkRead.mappings = mapOf("wechat" to cashId)
            world.fallbackPort.result =
                ImportFallbackCategories(
                    otherExpenseCategoryId = otherLeafId,
                    otherIncomeCategoryId = salaryLeafId,
                )

            val linkedLoaded =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx", bankId),
                )
            assertEquals(
                cashId,
                linkedLoaded.session.items
                    .single { it.candidateId.value == "cand-linked-in" }
                    .defaultDecision
                    .fundingAccountId,
            )

            val alipayIncome =
                row(
                    "cand-alipay-in",
                    direction = "in",
                    counterparty = "红包收入",
                    accountLinkKey = "/",
                    sessionFormatId = "alipay-csv",
                )
            world.readPort.rows = listOf(alipayIncome)
            world.accountLinkRead.mappings = emptyMap()
            val alipayLoaded =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "alipay-csv", bankId),
                )
            assertEquals(
                bankId,
                alipayLoaded.session.items
                    .single { it.candidateId.value == "cand-alipay-in" }
                    .defaultDecision
                    .fundingAccountId,
            )
        }

    @Test
    fun gatewayWechatFallsBackToSelectedDefaultWhenWechatBalanceInactive() =
        runBlocking {
            val world = World()
            val wechatBalanceId = AccountId("a-wechat-balance")
            seedWechatSnapshot(world, wechatBalanceId, active = false)
            val incomeRow = row("cand-wechat-in", direction = "in", counterparty = "红包收入", accountLinkKey = "/")
            world.readPort.rows = listOf(incomeRow)
            world.fallbackPort.result =
                ImportFallbackCategories(
                    otherExpenseCategoryId = otherLeafId,
                    otherIncomeCategoryId = salaryLeafId,
                )

            val loaded =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx", bankId),
                )

            assertEquals(
                bankId,
                loaded.session.items
                    .single()
                    .defaultDecision.fundingAccountId,
            )
            assertTrue(loaded.session.accounts.any { it.accountId == wechatBalanceId && !it.active })
        }

    @Test
    fun refundWithPrefilledFallbackIsSelectedByDefaultInPreview() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val ordinaryRow = row("cand-ordinary", counterparty = "楼下便利店")
            val refundRow =
                row(
                    "cand-refund",
                    direction = "in",
                    statusToken = "refund_settled",
                    fundingRuleId = "wechat-refund-income-v1",
                    counterparty = "退款",
                )
            world.readPort.rows = listOf(ordinaryRow, refundRow)
            world.accountLinkRead.mappings = mapOf("wechat" to bankId)
            world.fallbackPort.result =
                ImportFallbackCategories(
                    otherExpenseCategoryId = otherLeafId,
                    otherIncomeCategoryId = salaryLeafId,
                )
            val controller = DarkMineController(world.gateway)

            controller.beginImportSession("sess", "wechat-xlsx")

            assertEquals(DarkMineStep.PREVIEW, controller.step)
            val refundItem = controller.pendingItems.single { it.candidateId.value == "cand-refund" }
            assertTrue(refundItem.needsRoutePreAppend)
            assertEquals(salaryLeafId, refundItem.defaultDecision.categoryId)
            assertEquals(bankId, refundItem.defaultDecision.fundingAccountId)
            assertEquals(
                setOf(ImportCandidateId("cand-ordinary"), ImportCandidateId("cand-refund")),
                controller.selectedCandidateIds,
            )
        }

    @Test
    fun wechatWithdrawalPrincipalAndFeePrefillConfirmAndDedupeEndToEnd() =
        runBlocking {
            val world = World()
            val wechatBalanceId = AccountId("a-wechat-balance")
            val feeLeafId = CategoryId("c-fee")
            seedWechatSnapshot(world, wechatBalanceId, active = true)
            val principalRow =
                row(
                    id = "cand-withdraw-principal",
                    candidateKind = "transfer_flow",
                    direction = "out",
                    amountMinor = 20_000L,
                    counterparty = "零钱提现",
                    accountLinkKey = "示例银行(0001)",
                )
            val topUpRow =
                row(
                    id = "cand-topup-principal",
                    candidateKind = "transfer_flow",
                    direction = "in",
                    amountMinor = 5_000L,
                    counterparty = "零钱充值",
                    accountLinkKey = "示例银行(0001)",
                )
            val feeRow =
                row(
                    id = "cand-withdraw-fee",
                    candidateKind = "ordinary_flow",
                    direction = "out",
                    amountMinor = 10L,
                    counterparty = "微信提现手续费",
                    accountLinkKey = "零钱",
                    sessionReviewMarker = "review:transfer-fee",
                )
            val qianbaoRow =
                row(
                    id = "cand-qianbao-bank",
                    candidateKind = "transfer_flow",
                    direction = "out",
                    amountMinor = 8_000L,
                    counterparty = "/",
                    itemText = "零钱通",
                    accountLinkKey = "示例银行(0001)",
                )
            world.readPort.rows = listOf(principalRow, topUpRow, feeRow, qianbaoRow)
            world.accountLinkRead.mappings = mapOf("示例银行(0001)" to bankId)
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)
            world.fallbackPort.fallbackByName = mapOf("手续费" to feeLeafId)

            val loaded =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx", bankId),
                )
            assertTrue(world.fallbackPort.ensureFallbackCalls.contains(CategoryKind.EXPENSE to "手续费"))
            assertTrue(feeLeafId in loaded.session.fallbackCategoryIds)

            val items = loaded.session.items.associateBy { it.candidateId.value }
            val feeItem = items.getValue("cand-withdraw-fee")
            assertEquals(feeLeafId, feeItem.defaultDecision.categoryId)
            assertEquals(wechatBalanceId, feeItem.defaultDecision.fundingAccountId)
            val principalItem = items.getValue("cand-withdraw-principal")
            assertEquals(wechatBalanceId, principalItem.defaultDecision.fromAccountId)
            assertEquals(bankId, principalItem.defaultDecision.toAccountId)
            val topUpItem = items.getValue("cand-topup-principal")
            assertEquals(bankId, topUpItem.defaultDecision.fromAccountId)
            assertEquals(wechatBalanceId, topUpItem.defaultDecision.toAccountId)
            val qianbaoItem = items.getValue("cand-qianbao-bank")
            // No 零钱通 account exists in this fixture, so the linked bank leg still prefills
            // partially (never both legs unselected) and the 零钱通 target stays for the user.
            assertEquals(bankId, qianbaoItem.defaultDecision.fromAccountId)
            assertNull(qianbaoItem.defaultDecision.toAccountId)

            val controller = DarkMineController(world.gateway)
            controller.beginImportSession("sess", "wechat-xlsx")
            assertEquals(DarkMineStep.PREVIEW, controller.step)
            // Fee row is visible and selected by default under OnlyExpenseAndIncome.
            assertEquals(listOf(ImportCandidateId("cand-withdraw-fee")), controller.visiblePreviewItems.map { it.candidateId })
            assertEquals(setOf(ImportCandidateId("cand-withdraw-fee")), controller.selectedCandidateIds)

            // Toggling off OnlyExpenseAndIncome exposes transfer_flow principal rows with prefilled legs.
            controller.toggleFilterOnlyExpenseAndIncome()
            assertEquals(4, controller.visiblePreviewItems.size)
            controller.togglePreviewSelection(ImportCandidateId("cand-withdraw-principal"))
            assertTrue(ImportCandidateId("cand-withdraw-principal") in controller.selectedCandidateIds)

            // Batch-confirm both the fee expense and withdrawal principal transfer.
            controller.confirmBatch()
            assertEquals(2, controller.batchSummary?.confirmed)
            assertEquals(0, controller.batchSummary?.rejected)
            assertEquals(0, controller.batchSummary?.unknown)
            assertTrue(controller.selectedCandidateIds.isEmpty())

            // Re-importing in a fresh session with CONFIRMED_DUPLICATE genuinely loads both rows and keeps selection empty.
            world.readPort.rows =
                listOf(
                    principalRow.copy(
                        sourceInputRef = "sess-2",
                        duplicateStatus = com.unifiedledger.application.ImportDuplicateStatus.CONFIRMED_DUPLICATE,
                    ),
                    feeRow.copy(
                        sourceInputRef = "sess-2",
                        duplicateStatus = com.unifiedledger.application.ImportDuplicateStatus.CONFIRMED_DUPLICATE,
                    ),
                )
            val dedupedController = DarkMineController(world.gateway)
            dedupedController.beginImportSession("sess-2", "wechat-xlsx")
            assertEquals(2, dedupedController.pendingItems.size)
            assertTrue(dedupedController.selectedCandidateIds.isEmpty())
        }

    @Test
    fun wechatQianbaoTransferPrefillsQianbaoAndExplicitlyLinkedLegs() {
        val wechatBalanceId = AccountId("a-wechat-balance")
        val qianbaoId = AccountId("a-qianbao")
        val accounts =
            listOf(
                DarkImportAccountOption(bankId, "银行卡", AccountKind.ASSET, active = true),
                DarkImportAccountOption(wechatBalanceId, "微信零钱", AccountKind.ASSET, active = true),
                DarkImportAccountOption(qianbaoId, "零钱通", AccountKind.ASSET, active = true),
            )
        val expenseCategories = listOf(DarkImportCategoryOption(otherLeafId, "其他支出"))
        val outUnlinked =
            row(
                "cand-qb-out",
                candidateKind = "transfer_flow",
                direction = "out",
                itemText = "零钱通",
                accountLinkKey = "/",
            )
        val inUnlinked =
            row(
                "cand-qb-in",
                candidateKind = "transfer_flow",
                direction = "in",
                itemText = "零钱通",
                accountLinkKey = "/",
            )
        val outLinked =
            row(
                "cand-qb-bank-out",
                candidateKind = "transfer_flow",
                direction = "out",
                itemText = "零钱通",
                accountLinkKey = "示例银行(0001)",
            )
        val inPaymentText =
            row(
                "cand-qb-payment-in",
                candidateKind = "transfer_flow",
                direction = "in",
                accountLinkKey = "/",
            ).copy(readableFields = ImportReadableFields(paymentMethodText = "零钱通", accountLinkKey = "/"))

        val drafts =
            darkApplyPlatformImportFallbacks(
                rows = listOf(outUnlinked, inUnlinked, outLinked, inPaymentText),
                drafts = emptyMap(),
                accounts = accounts,
                expenseCategories = expenseCategories,
                incomeCategories = emptyList(),
                fallbackCategories = ImportFallbackCategories(),
                formatId = "wechat-xlsx",
                accountMappings = mapOf("示例银行(0001)" to bankId),
            )

        val outDecision = drafts.getValue(outUnlinked.candidateId)
        assertNull(outDecision.fromAccountId)
        assertEquals(qianbaoId, outDecision.toAccountId)
        val inDecision = drafts.getValue(inUnlinked.candidateId)
        assertEquals(qianbaoId, inDecision.fromAccountId)
        assertNull(inDecision.toAccountId)
        val outLinkedDecision = drafts.getValue(outLinked.candidateId)
        assertEquals(bankId, outLinkedDecision.fromAccountId)
        assertEquals(qianbaoId, outLinkedDecision.toAccountId)
        val inPaymentDecision = drafts.getValue(inPaymentText.candidateId)
        assertEquals(qianbaoId, inPaymentDecision.fromAccountId)
        assertNull(inPaymentDecision.toAccountId)
    }

    @Test
    fun wechatQianbaoUnlinkedBankTransferDoesNotFallBackToWechatBalance() {
        val wechatBalanceId = AccountId("a-wechat-balance")
        val qianbaoId = AccountId("a-qianbao")
        val accounts =
            listOf(
                DarkImportAccountOption(wechatBalanceId, "微信零钱", AccountKind.ASSET, active = true),
                DarkImportAccountOption(qianbaoId, "零钱通", AccountKind.ASSET, active = true),
            )
        val bankFundedOut =
            row(
                "cand-qb-bank-unlinked-out",
                candidateKind = "transfer_flow",
                direction = "out",
                itemText = "零钱通",
                accountLinkKey = "/",
            ).copy(readableFields = ImportReadableFields(itemText = "零钱通", paymentMethodText = "/", accountLinkKey = "/"))
        val bankFundedIn =
            row(
                "cand-qb-bank-unlinked-in",
                candidateKind = "transfer_flow",
                direction = "in",
                itemText = "零钱通",
                accountLinkKey = "/",
            ).copy(readableFields = ImportReadableFields(itemText = "零钱通", paymentMethodText = "/", accountLinkKey = "/"))

        val drafts =
            darkApplyPlatformImportFallbacks(
                rows = listOf(bankFundedOut, bankFundedIn),
                drafts = emptyMap(),
                accounts = accounts,
                expenseCategories = emptyList(),
                incomeCategories = emptyList(),
                fallbackCategories = ImportFallbackCategories(),
                formatId = "wechat-xlsx",
            )

        val outDecision = drafts.getValue(bankFundedOut.candidateId)
        assertNull(outDecision.fromAccountId, "an unlinked 零钱通 row must not be silently funded from 微信零钱")
        assertEquals(qianbaoId, outDecision.toAccountId)
        val inDecision = drafts.getValue(bankFundedIn.candidateId)
        assertEquals(qianbaoId, inDecision.fromAccountId)
        assertNull(inDecision.toAccountId, "an unlinked 零钱通 outflow must not be silently landed in 微信零钱")
    }

    @Test
    fun wechatQianbaoTransferAllowsPartialPrefillAndMappedQianbaoAccount() {
        val wechatBalanceId = AccountId("a-wechat-balance")
        val qianbaoId = AccountId("a-mapped-qianbao")
        val accountsWithoutQianbao =
            listOf(
                DarkImportAccountOption(bankId, "银行卡", AccountKind.ASSET, active = true),
                DarkImportAccountOption(wechatBalanceId, "微信零钱", AccountKind.ASSET, active = true),
            )
        val accountsWithMappedQianbao =
            accountsWithoutQianbao +
                DarkImportAccountOption(qianbaoId, "示例理财", AccountKind.ASSET, active = true)
        val outLinked =
            row(
                "cand-qb-bank-out",
                candidateKind = "transfer_flow",
                direction = "out",
                itemText = "零钱通",
                accountLinkKey = "示例银行(0001)",
            )
        val inLinked =
            row(
                "cand-qb-bank-in",
                candidateKind = "transfer_flow",
                direction = "in",
                itemText = "零钱通",
                accountLinkKey = "示例银行(0001)",
            )
        val outUnlinked =
            row(
                "cand-qb-mapped-out",
                candidateKind = "transfer_flow",
                direction = "out",
                itemText = "零钱通",
                accountLinkKey = "/",
            )

        val mappedDrafts =
            darkApplyPlatformImportFallbacks(
                rows = listOf(outLinked, inLinked, outUnlinked),
                drafts = emptyMap(),
                accounts = accountsWithMappedQianbao,
                expenseCategories = emptyList(),
                incomeCategories = emptyList(),
                fallbackCategories = ImportFallbackCategories(),
                formatId = "wechat-xlsx",
                accountMappings = mapOf("示例银行(0001)" to bankId, "零钱通" to qianbaoId),
            )
        val outLinkedDecision = mappedDrafts.getValue(outLinked.candidateId)
        assertEquals(bankId, outLinkedDecision.fromAccountId)
        assertEquals(qianbaoId, outLinkedDecision.toAccountId)
        val inLinkedDecision = mappedDrafts.getValue(inLinked.candidateId)
        assertEquals(qianbaoId, inLinkedDecision.fromAccountId)
        assertEquals(bankId, inLinkedDecision.toAccountId)
        val mappedOutDecision = mappedDrafts.getValue(outUnlinked.candidateId)
        assertNull(mappedOutDecision.fromAccountId)
        assertEquals(qianbaoId, mappedOutDecision.toAccountId)

        val partialDrafts =
            darkApplyPlatformImportFallbacks(
                rows = listOf(outLinked, inLinked),
                drafts = emptyMap(),
                accounts = accountsWithoutQianbao,
                expenseCategories = emptyList(),
                incomeCategories = emptyList(),
                fallbackCategories = ImportFallbackCategories(),
                formatId = "wechat-xlsx",
                accountMappings = mapOf("示例银行(0001)" to bankId),
            )
        val partialOut = partialDrafts.getValue(outLinked.candidateId)
        assertEquals(bankId, partialOut.fromAccountId)
        assertNull(partialOut.toAccountId)
        val partialIn = partialDrafts.getValue(inLinked.candidateId)
        assertNull(partialIn.fromAccountId)
        assertEquals(bankId, partialIn.toAccountId)

        val sameLegGuardDraft =
            ImportDecisionDraft(
                fromAccountId = qianbaoId,
                toAccountId = null,
            )
        val guardedDrafts =
            darkApplyPlatformImportFallbacks(
                rows = listOf(outUnlinked),
                drafts = mapOf(outUnlinked.candidateId to sameLegGuardDraft),
                accounts = accountsWithoutQianbao + DarkImportAccountOption(qianbaoId, "零钱通", AccountKind.ASSET, active = true),
                expenseCategories = emptyList(),
                incomeCategories = emptyList(),
                fallbackCategories = ImportFallbackCategories(),
                formatId = "wechat-xlsx",
                accountMappings = mapOf("零钱通" to qianbaoId),
            )
        val guardedDecision = guardedDrafts.getValue(outUnlinked.candidateId)
        assertEquals(qianbaoId, guardedDecision.fromAccountId)
        assertNull(guardedDecision.toAccountId)
    }

    @Test
    fun sameMinuteSameAmountTransferCandidateIdsGroupsMatchingTransferRowsOnly() {
        val base = row("cand-t1", candidateKind = "transfer_flow", amountMinor = 5_000L)
        val first = base.copy(occurredAt = "2026-12-16T10:00:10+08:00")
        val second =
            base.copy(
                candidateId = ImportCandidateId("cand-t2"),
                occurredAt = "2026-12-16T02:00:49Z",
                contentHash = "sha256:cand-t2",
            )
        val nextMinute =
            base.copy(
                candidateId = ImportCandidateId("cand-t3"),
                occurredAt = "2026-12-16T02:01:00Z",
                contentHash = "sha256:cand-t3",
            )
        val otherAmount =
            base.copy(
                candidateId = ImportCandidateId("cand-t4"),
                amountMinor = 5_001L,
                contentHash = "sha256:cand-t4",
            )
        val otherCurrency =
            base.copy(
                candidateId = ImportCandidateId("cand-t5"),
                currencyCode = "USD",
                contentHash = "sha256:cand-t5",
            )
        val missingLeg =
            base.copy(
                candidateId = ImportCandidateId("cand-t6"),
                candidateKind = "transfer_flow_missing_leg",
                contentHash = "sha256:cand-t6",
            )
        val ordinary =
            base.copy(
                candidateId = ImportCandidateId("cand-o1"),
                candidateKind = "ordinary_flow",
                contentHash = "sha256:cand-o1",
            )
        val badTime =
            base.copy(
                candidateId = ImportCandidateId("cand-t7"),
                occurredAt = "not-a-time",
                contentHash = "sha256:cand-t7",
            )
        val badTimeSecond =
            badTime.copy(
                candidateId = ImportCandidateId("cand-t8"),
                contentHash = "sha256:cand-t8",
            )

        assertEquals(
            setOf(first.candidateId, second.candidateId),
            darkSameMinuteSameAmountTransferCandidateIds(
                listOf(
                    first,
                    second,
                    nextMinute,
                    otherAmount,
                    otherCurrency,
                    missingLeg,
                    ordinary,
                    badTime,
                    badTimeSecond,
                ),
            ),
        )
        assertEquals("同分钟同金额转账，请核对是否重复", DARK_IMPORT_SAME_MINUTE_TRANSFER_HINT)
    }

    @Test
    fun pendingPagingAdvancesPastNonPendingPagesAndClearsStaleCursor() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val pendingRow = row("cand-pending", counterparty = "示例商户", accountLinkKey = "wechat")
            val confirmedRow =
                row("cand-confirmed", counterparty = "已确认", accountLinkKey = "wechat")
                    .copy(candidateStatus = "confirmed")
            val requests = mutableListOf<String?>()
            world.readPort.ledgerPageBehavior = { _, afterCandidateId ->
                requests += afterCandidateId
                when (afterCandidateId) {
                    null -> ImportReviewRowsPage(listOf(pendingRow), "cand-pending")
                    "cand-pending" -> ImportReviewRowsPage(listOf(confirmedRow), null)
                    else -> ImportReviewRowsPage(emptyList(), null)
                }
            }
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val loaded =
                assertIs<DarkImportPendingPageResult.Loaded>(
                    world.gateway.loadPendingCandidates(null, null),
                )

            assertEquals(listOf("cand-pending"), loaded.items.map { it.candidateId.value })
            assertNull(loaded.nextAfterCandidateId)
            assertEquals(listOf(null, "cand-pending"), requests)
            assertEquals(0, world.readPort.ledgerCountCalls, "the pending paging loop must not pay for an unused total count")
        }

    @Test
    fun pendingPagingTreatsRepeatedCursorAsEnd() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val pendingRow = row("cand-pending", counterparty = "示例商户", accountLinkKey = "wechat")
            val requests = mutableListOf<String?>()
            world.readPort.ledgerPageBehavior = { _, afterCandidateId ->
                requests += afterCandidateId
                if (afterCandidateId == null) {
                    ImportReviewRowsPage(listOf(pendingRow), "cand-pending")
                } else {
                    ImportReviewRowsPage(emptyList(), "cand-pending")
                }
            }
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val loaded =
                assertIs<DarkImportPendingPageResult.Loaded>(
                    world.gateway.loadPendingCandidates(null, null),
                )

            assertEquals(listOf("cand-pending"), loaded.items.map { it.candidateId.value })
            assertNull(loaded.nextAfterCandidateId)
            assertEquals(listOf(null, "cand-pending"), requests)
        }

    @Test
    fun pendingPagingDeduplicatesRepeatedNonEmptyPageRows() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val pendingRow = row("cand-pending", counterparty = "示例商户", accountLinkKey = "wechat")
            val requests = mutableListOf<String?>()
            world.readPort.ledgerPageBehavior = { _, afterCandidateId ->
                requests += afterCandidateId
                when (afterCandidateId) {
                    null -> ImportReviewRowsPage(listOf(pendingRow), "cand-pending")
                    "cand-pending" -> ImportReviewRowsPage(listOf(pendingRow), "cand-next")
                    else -> ImportReviewRowsPage(emptyList(), null)
                }
            }
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val loaded =
                assertIs<DarkImportPendingPageResult.Loaded>(
                    world.gateway.loadPendingCandidates(null, null),
                )

            assertEquals(listOf("cand-pending"), loaded.items.map { it.candidateId.value })
            assertNull(loaded.nextAfterCandidateId)
            assertEquals(listOf(null, "cand-pending", "cand-next"), requests)
        }

    @Test
    fun pendingPagingStopsOncePendingPageIsFull() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val pendingRows =
                (1..50).map { index ->
                    row("cand-$index", counterparty = "示例商户$index", accountLinkKey = "wechat")
                }
            var requests = 0
            world.readPort.ledgerPageBehavior = { _, _ ->
                requests += 1
                ImportReviewRowsPage(pendingRows, "cand-next")
            }
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val loaded =
                assertIs<DarkImportPendingPageResult.Loaded>(
                    world.gateway.loadPendingCandidates(null, null),
                )

            assertEquals(50, loaded.items.size)
            assertEquals("cand-next", loaded.nextAfterCandidateId)
            assertEquals(1, requests)
        }

    @Test
    fun shortWechatBalanceLabelMatchesAndExplicitMerchantMemoryIsNotOverwritten() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val shortWechatId = AccountId("a-wechat-short")
            world.snapshot =
                CatalogSnapshotView(
                    catalogVersion = 5L,
                    manageableAccounts =
                        listOf(
                            com.unifiedledger.application.ManageableAccountView(bankId, "银行卡", AccountKind.ASSET, cny, true, null),
                            com.unifiedledger.application.ManageableAccountView(shortWechatId, "零钱", AccountKind.ASSET, cny, true, null),
                        ),
                    categories = emptyList(),
                )
            val principalRow =
                row(
                    id = "cand-short-principal",
                    candidateKind = "transfer_flow",
                    direction = "out",
                    amountMinor = 10_000L,
                    counterparty = "/",
                    itemText = "零钱提现",
                    accountLinkKey = "示例银行(0001)",
                )
            val feeRow =
                row(
                    id = "cand-explicit-memory-fee",
                    candidateKind = "ordinary_flow",
                    direction = "out",
                    amountMinor = 10L,
                    counterparty = "微信提现手续费",
                    accountLinkKey = "零钱",
                    sessionReviewMarker = "review:transfer-fee",
                )
            world.readPort.rows = listOf(principalRow, feeRow)
            world.accountLinkRead.mappings = mapOf("示例银行(0001)" to bankId)
            world.merchantMemory.categories = mapOf("微信提现手续费" to otherLeafId)
            world.fallbackPort.result =
                ImportFallbackCategories(
                    otherExpenseCategoryId = otherLeafId,
                    transferFeeExpenseCategoryId = CategoryId("c-fee"),
                )

            val loaded =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx", bankId),
                )
            val byId = loaded.session.items.associateBy { it.candidateId.value }
            assertEquals(shortWechatId, byId.getValue("cand-short-principal").defaultDecision.fromAccountId)
            assertEquals(bankId, byId.getValue("cand-short-principal").defaultDecision.toAccountId)
            // Explicit merchant memory choosing otherLeafId must not be overwritten by fallback fee category.
            assertEquals(otherLeafId, byId.getValue("cand-explicit-memory-fee").defaultDecision.categoryId)
        }

    @Test
    fun controllerStepOnePreferredDefaultOverridesWechatBalanceForUnlinkedIncome() =
        runBlocking {
            val world = World()
            val wechatBalanceId = AccountId("a-wechat-balance")
            seedWechatSnapshot(world, wechatBalanceId, active = true)
            val incomeRow = row("cand-wechat-in", direction = "in", counterparty = "红包收入", accountLinkKey = "/")
            val expenseRow = row("cand-wechat-out", direction = "out", counterparty = "普通支出", accountLinkKey = "/")
            world.readPort.rows = listOf(incomeRow, expenseRow)
            world.accountLinkRead.unlinkedCount = 2
            world.fallbackPort.result =
                ImportFallbackCategories(
                    otherExpenseCategoryId = otherLeafId,
                    otherIncomeCategoryId = salaryLeafId,
                )
            val controller = DarkMineController(world.gateway)

            controller.beginImportSession("sess", "wechat-xlsx")
            assertEquals(DarkMineStep.ACCOUNT_LINK, controller.step)

            controller.selectUnlinkedDefaultAccount(bankId)
            controller.proceedToPreview()

            assertEquals(DarkMineStep.PREVIEW, controller.step)
            val items = controller.pendingItems.associateBy { it.candidateId.value }
            assertEquals(bankId, items.getValue("cand-wechat-in").defaultDecision.fundingAccountId)
            assertEquals(bankId, items.getValue("cand-wechat-out").defaultDecision.fundingAccountId)
        }

    @Test
    fun stepOneCreateUnlinkedDefaultAccountAddsAndSelectsNewAssetAccount() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            world.accountLinkRead.unlinkedCount = 2
            var catalogChanges = 0
            val controller =
                DarkMineController(
                    gateway = world.gateway,
                    readGateway = LedgerLeaseDarkLedgerReadGateway(world.scope),
                    onCatalogChanged = { catalogChanges += 1 },
                )

            controller.beginImportSession("sess", "wechat-xlsx")
            assertEquals(DarkMineStep.ACCOUNT_LINK, controller.step)

            controller.createUnlinkedDefaultAccount("   ")
            assertEquals("请填写账户名称", controller.linkMessage)

            controller.createUnlinkedDefaultAccount("现金")
            assertEquals("已有同名账户", controller.linkMessage)

            world.createdAccountId = AccountId("a-wallet")
            controller.createUnlinkedDefaultAccount("新钱包")

            assertNull(controller.linkMessage)
            assertEquals(world.createdAccountId, controller.unlinkedDefaultAccountId)
            assertTrue(controller.accountLinkAccounts.any { it.accountId == world.createdAccountId && it.label == "新钱包" })
            assertTrue(controller.accounts.any { it.accountId == world.createdAccountId && it.label == "新钱包" })
            assertEquals(1, catalogChanges)
        }

    @Test
    fun confirmBatchChunksDispatchReportsProgressAndKeepsFixedRequestIds() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val rows =
                (1..45).map { index ->
                    val suffix = index.toString().padStart(2, '0')
                    row(id = "cand-$suffix", counterparty = "示例商户$index", accountLinkKey = "wechat")
                }
            world.readPort.rows = rows
            val decisions =
                rows.associate {
                    it.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)
                }
            val progress = mutableListOf<Pair<Int, Int>>()

            val result =
                world.gateway.confirmBatch(
                    sessionInputRef = "sess",
                    formatId = "wechat-xlsx",
                    candidateIds = rows.map { it.candidateId }.toSet(),
                    decisions = decisions,
                    onProgress = { done, total -> progress += done to total },
                )

            val completed = assertIs<DarkImportBatchResult.Completed>(result)
            assertEquals(45, completed.results.count { it.outcome is com.unifiedledger.ui.ImportBatchItemOutcome.Confirmed })
            assertTrue(completed.remainingItems.isEmpty())
            assertEquals(listOf(20 to 45, 40 to 45, 45 to 45), progress)
            assertEquals(1, world.readPort.candidateIdQueryCount)
            assertEquals(45, world.confirmCommit.calls.size)
            val requestIds = world.confirmCommit.calls.map { it.first.requestId.value }
            assertEquals(45, requestIds.toSet().size)
            assertEquals(1, world.writeSuccessCount)
        }

    @Test
    fun confirmBatchPauseAtUnknownStopsLaterChunksAndResumesWithSameRequestIds() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val rows =
                (1..45).map { index ->
                    val suffix = index.toString().padStart(2, '0')
                    row(id = "cand-$suffix", counterparty = "示例商户$index", accountLinkKey = "wechat")
                }
            world.readPort.rows = rows
            val decisions =
                rows.associate {
                    it.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)
                }
            var failingCandidate: ImportCandidateId? = ImportCandidateId("cand-25")
            world.confirmCommit.behavior = { identity, snapshot ->
                if (snapshot.candidateId == failingCandidate) error("lost verdict")
                ImportCandidateDecisionResult.Accepted(
                    receipt = ImportReceipt(identity.requestId, null, null, snapshot.candidateId, null, null),
                    returnedIds = emptyList(),
                )
            }
            val progress = mutableListOf<Pair<Int, Int>>()

            val paused =
                assertIs<DarkImportBatchResult.PausedAtUnknown>(
                    world.gateway.confirmBatch(
                        sessionInputRef = "sess",
                        formatId = "wechat-xlsx",
                        candidateIds = rows.map { it.candidateId }.toSet(),
                        decisions = decisions,
                        onProgress = { done, total -> progress += done to total },
                    ),
                )

            assertEquals(listOf(20 to 45, 25 to 45), progress)
            assertEquals(25, paused.results.size)
            assertEquals(ImportCandidateId("cand-25"), paused.unknownItem.candidateId)
            assertEquals("req-25", paused.unknownItem.requestId.value)
            assertEquals(20, paused.remainingItems.size)
            assertEquals(ImportCandidateId("cand-26"), paused.remainingItems.first().candidateId)
            assertEquals(
                "req-26",
                paused.remainingItems
                    .first()
                    .requestId.value,
            )
            assertEquals(ImportCandidateId("cand-45"), paused.remainingItems.last().candidateId)
            assertEquals(
                "req-45",
                paused.remainingItems
                    .last()
                    .requestId.value,
            )
            assertEquals(25, world.confirmCommit.calls.size)
            assertEquals(1, world.writeSuccessCount)

            failingCandidate = null
            world.readPort.candidateIdQueryCount = 0
            val resumedProgress = mutableListOf<Pair<Int, Int>>()
            val resumed =
                assertIs<DarkImportBatchResult.Completed>(
                    world.gateway.confirmBatch(
                        sessionInputRef = "sess",
                        formatId = "wechat-xlsx",
                        candidateIds = paused.remainingItems.map { it.candidateId }.toSet(),
                        decisions = decisions,
                        existingItems = paused.remainingItems,
                        confirmedAt = paused.confirmedAt,
                        onProgress = { done, total -> resumedProgress += done to total },
                    ),
                )

            assertEquals(1, world.readPort.candidateIdQueryCount)
            assertEquals(listOf(20 to 20), resumedProgress)
            assertEquals(20, resumed.results.count { it.outcome is com.unifiedledger.ui.ImportBatchItemOutcome.Confirmed })
            assertTrue(resumed.remainingItems.isEmpty())
            assertEquals(45, world.confirmCommit.calls.size)
            val resumedRequestIds =
                world.confirmCommit.calls
                    .drop(25)
                    .map { it.first.requestId.value }
            assertEquals((26..45).map { "req-$it" }, resumedRequestIds)
            assertEquals(2, world.writeSuccessCount)
        }

    @Test
    fun confirmBatchSubsequentChunkFailurePreservesConfirmedOutcomesRemainingItemsAndRefreshesBalance() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val rows =
                (1..25).map { index ->
                    val suffix = index.toString().padStart(2, '0')
                    row(id = "cand-$suffix", counterparty = "示例商户$index", accountLinkKey = "wechat")
                }
            world.readPort.rows = rows
            val decisions =
                rows.associate {
                    it.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)
                }

            val triggerQuiesce = CompletableDeferred<Unit>()
            val quiesceJob =
                launch(Dispatchers.Default) {
                    triggerQuiesce.await()
                    world.owner.quiesce()
                }
            val result =
                world.gateway.confirmBatch(
                    sessionInputRef = "sess",
                    formatId = "wechat-xlsx",
                    candidateIds = rows.map { it.candidateId }.toSet(),
                    decisions = decisions,
                    onProgress = { done, _ ->
                        if (done == 20) {
                            triggerQuiesce.complete(Unit)
                            runBlocking { quiesceJob.join() }
                        }
                    },
                )

            val partial = assertIs<DarkImportBatchResult.PartialFailure>(result)
            assertEquals(1, world.writeSuccessCount)
            assertEquals(20, partial.results.size)
            assertTrue(partial.results.all { it.outcome is com.unifiedledger.ui.ImportBatchItemOutcome.Confirmed })
            assertEquals(5, partial.remainingItems.size)
            assertEquals(
                (21..25).map { ImportCandidateId("cand-$it") },
                partial.remainingItems.map { it.candidateId },
            )
            assertTrue(partial.message.contains("已入账 20 笔"))
            assertTrue(partial.message.contains("剩余 5 笔待处理"))
        }

    @Test
    fun confirmBatchSubsequentChunkFailureWithAllSkippedFirstChunkReportsZeroConfirmed() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val rows =
                (1..25).map { index ->
                    val suffix = index.toString().padStart(2, '0')
                    row(
                        id = "cand-$suffix",
                        counterparty = "示例商户$index",
                        accountLinkKey = "wechat",
                        duplicateStatus =
                            if (index <= 20) {
                                com.unifiedledger.application.ImportDuplicateStatus.CONFIRMED_DUPLICATE
                            } else {
                                null
                            },
                    )
                }
            world.readPort.rows = rows
            val decisions =
                rows.associate {
                    it.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)
                }

            val triggerQuiesce = CompletableDeferred<Unit>()
            val quiesceJob =
                launch(Dispatchers.Default) {
                    triggerQuiesce.await()
                    world.owner.quiesce()
                }
            val result =
                world.gateway.confirmBatch(
                    sessionInputRef = "sess",
                    formatId = "wechat-xlsx",
                    candidateIds = rows.map { it.candidateId }.toSet(),
                    decisions = decisions,
                    onProgress = { done, _ ->
                        if (done == 20) {
                            triggerQuiesce.complete(Unit)
                            runBlocking { quiesceJob.join() }
                        }
                    },
                )

            val partial = assertIs<DarkImportBatchResult.PartialFailure>(result)
            assertEquals(0, world.confirmCommit.calls.size)
            assertEquals(0, world.writeSuccessCount)
            assertEquals(20, partial.results.size)
            assertTrue(partial.results.all { it.outcome is com.unifiedledger.ui.ImportBatchItemOutcome.Skipped })
            assertEquals(5, partial.remainingItems.size)
            assertTrue(partial.message.contains("已入账 0 笔"))
            assertTrue(partial.message.contains("跳过 20 笔"))
            assertTrue(partial.message.contains("剩余 5 笔待处理"))
            assertFalse(partial.message.contains("已完成部分已入账"))
        }

    @Test
    fun confirmCandidateRoutePreAppendUnknownReturnsUnknownCommitWithRequestIdentity() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out")
            world.readPort.rows = listOf(transferRow)
            world.routeCommit.behavior = { error("route commit outcome unknown") }

            val result =
                world.gateway.confirmCandidate(
                    candidateId = transferRow.candidateId,
                    decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId),
                )

            val unknown = assertIs<DarkImportConfirmResult.UnknownCommit>(result)
            assertEquals(transferRow.candidateId, unknown.savedRequest.candidateId)
            assertEquals("req-1", unknown.savedRequest.identity.requestId.value)
            assertEquals("route-1", unknown.routeRequestId?.value)
            assertTrue(unknown.routePreAppendUnknown)
            assertTrue(unknown.message.isNotBlank())
            assertTrue(world.confirmCommit.calls.isEmpty())
        }

    @Test
    fun routePreAppendUnknownRecheckKeepsRequestIdentityAndNeverExecutesConfirm() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out")
            world.readPort.rows = listOf(transferRow)
            world.routeCommit.behavior = { error("route commit outcome unknown") }
            val decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)

            val unknown =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.confirmCandidate(candidateId = transferRow.candidateId, decision = decision),
                )
            assertEquals("req-1", unknown.savedRequest.identity.requestId.value)
            assertEquals("route-1", unknown.routeRequestId?.value)
            assertTrue(unknown.routePreAppendUnknown)

            val rechecked =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.recheckUnknownCandidate(
                        candidateId = transferRow.candidateId,
                        decision = decision,
                        existingRequest = unknown.savedRequest,
                        routeRequestId = unknown.routeRequestId,
                        routePreAppendUnknown = true,
                    ),
                )
            assertTrue(world.confirmCommit.calls.isEmpty())
            assertEquals(unknown.savedRequest, rechecked.savedRequest)
            assertEquals("req-1", rechecked.savedRequest.identity.requestId.value)
            assertEquals("route-1", rechecked.routeRequestId?.value)
            assertTrue(rechecked.routePreAppendUnknown)

            // Even the legacy replay entry must not send the stale request to formal confirm.
            val legacyRecheck =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.confirmCandidate(
                        candidateId = transferRow.candidateId,
                        decision = decision,
                        existingRequest = unknown.savedRequest,
                    ),
                )
            assertTrue(world.confirmCommit.calls.isEmpty())
            assertEquals(unknown.savedRequest, legacyRecheck.savedRequest)
            assertEquals("route-1", legacyRecheck.routeRequestId?.value)
            assertTrue(legacyRecheck.routePreAppendUnknown)
        }

    @Test
    fun routePreAppendCancellationPropagatesAndDoesNotBecomeUnknownCommit() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out")
            world.readPort.rows = listOf(transferRow)
            world.routeCommit.behavior = { throw CancellationException("route pre-append cancelled") }

            assertFailsWith<CancellationException> {
                world.gateway.confirmCandidate(
                    candidateId = transferRow.candidateId,
                    decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId),
                )
            }
            assertEquals(1, world.routeCommit.requests.size)
            assertTrue(world.confirmCommit.calls.isEmpty())
        }

    @Test
    fun chunkUseCaseFactoryCancellationPropagatesOutOfConfirmBatch() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val rows = listOf(row(id = "cand-01", counterparty = "示例商户", accountLinkKey = "wechat"))
            world.readPort.rows = rows
            world.confirmUseCasesProvider = { throw CancellationException("use cases cancelled") }

            assertFailsWith<CancellationException> {
                world.gateway.confirmBatch(
                    sessionInputRef = "sess",
                    formatId = "wechat-xlsx",
                    candidateIds = rows.map { it.candidateId }.toSet(),
                    decisions =
                        rows.associate {
                            it.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)
                        },
                )
            }
            assertTrue(world.confirmCommit.calls.isEmpty())
        }

    @Test
    fun confirmExecutionCancellationPropagatesInsteadOfBecomingUnknownCommit() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val ordinaryRow = row(id = "cand-01", counterparty = "示例商户", accountLinkKey = "wechat")
            world.readPort.rows = listOf(ordinaryRow)
            world.confirmCommit.behavior = { _, _ -> throw CancellationException("confirm cancelled") }

            assertFailsWith<CancellationException> {
                world.gateway.confirmCandidate(
                    candidateId = ordinaryRow.candidateId,
                    decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId),
                )
            }
            assertEquals(1, world.confirmCommit.calls.size)
        }

    private fun matchedTransferRouteProjection(): ImportRouteProjection =
        ImportRouteProjection(
            sequence = 1,
            kind = ImportRouteKind.ORDINARY_EXPENSE,
            categoryId = foodLeafId.value,
            fundingAccountId = cashId.value,
            fromAccountId = null,
            toAccountId = null,
            reviewFlags = IMPORT_ROUTE_REVIEW_FLAG_MISSING_LEG_AS_ORDINARY,
        )

    @Test
    fun routeRecheckOverwrittenByOtherRouteStaysUnknownAndNeverConfirms() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out")
            world.readPort.rows = listOf(transferRow)
            world.routeCommit.behavior = { error("route commit outcome unknown") }
            val decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)

            val unknown =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.confirmCandidate(transferRow.candidateId, decision),
                )
            world.readPort.rows =
                listOf(
                    transferRow.copy(
                        route =
                            ImportRouteProjection(
                                sequence = 2,
                                kind = ImportRouteKind.ORDINARY_INCOME,
                                categoryId = salaryLeafId.value,
                                fundingAccountId = bankId.value,
                                fromAccountId = null,
                                toAccountId = null,
                                reviewFlags = null,
                            ),
                    ),
                )

            val rechecked =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.recheckUnknownCandidate(
                        candidateId = transferRow.candidateId,
                        decision = decision,
                        existingRequest = unknown.savedRequest,
                        routeRequestId = unknown.routeRequestId,
                        routePreAppendUnknown = true,
                    ),
                )
            assertTrue(world.confirmCommit.calls.isEmpty())
            assertTrue(rechecked.routePreAppendUnknown)
            assertEquals(DARK_IMPORT_ROUTE_MISMATCH_MESSAGE, rechecked.message)
            assertEquals(unknown.routeRequestId, rechecked.routeRequestId)
            assertEquals(unknown.savedRequest, rechecked.savedRequest)
        }

    @Test
    fun routeRecheckChangedContentHashStaysUnknownAndNeverConfirms() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out")
            world.readPort.rows = listOf(transferRow)
            world.routeCommit.behavior = { error("route commit outcome unknown") }
            val decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)

            val unknown =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.confirmCandidate(transferRow.candidateId, decision),
                )
            world.readPort.rows =
                listOf(
                    transferRow.copy(
                        contentHash = "sha256:changed-content",
                        route = matchedTransferRouteProjection(),
                    ),
                )

            val rechecked =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.recheckUnknownCandidate(
                        candidateId = transferRow.candidateId,
                        decision = decision,
                        existingRequest = unknown.savedRequest,
                        routeRequestId = unknown.routeRequestId,
                        routePreAppendUnknown = true,
                    ),
                )
            assertTrue(world.confirmCommit.calls.isEmpty())
            assertTrue(rechecked.routePreAppendUnknown)
            assertEquals(DARK_IMPORT_ROUTE_HASH_CHANGED_MESSAGE, rechecked.message)
            assertEquals(unknown.routeRequestId, rechecked.routeRequestId)
            assertEquals(unknown.savedRequest, rechecked.savedRequest)
            assertEquals("sha256:cand-transfer", rechecked.savedRequest.expectedContentHash)
        }

    @Test
    fun routeRecheckMatchingFieldsWithoutRequestIdProofFailsClosedAndKeepsAuthorization() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out")
            world.readPort.rows = listOf(transferRow)
            world.routeCommit.behavior = { error("route commit outcome unknown") }
            val decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)

            val unknown =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.confirmCandidate(transferRow.candidateId, decision),
                )
            world.readPort.rows = listOf(transferRow.copy(route = matchedTransferRouteProjection()))

            val rechecked =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.recheckUnknownCandidate(
                        candidateId = transferRow.candidateId,
                        decision = decision,
                        existingRequest = unknown.savedRequest,
                        routeRequestId = unknown.routeRequestId,
                        routePreAppendUnknown = true,
                    ),
                )
            assertTrue(world.confirmCommit.calls.isEmpty())
            assertTrue(rechecked.routePreAppendUnknown)
            assertEquals(DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE, rechecked.message)
            assertEquals(unknown.routeRequestId, rechecked.routeRequestId)
            assertEquals(unknown.savedRequest, rechecked.savedRequest)
            assertEquals("sha256:cand-transfer", rechecked.savedRequest.expectedContentHash)
            assertEquals(unknown.savedRequest.explicitConfirmedAt, rechecked.savedRequest.explicitConfirmedAt)
        }

    @Test
    fun cacheLostLegacyConfirmReplayWithMissingOrMatchingRowFailsClosed() =
        runBlocking {
            val source = World()
            seedCatalogSnapshot(source)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out")
            source.readPort.rows = listOf(transferRow)
            source.routeCommit.behavior = { error("route commit outcome unknown") }
            val decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)
            val unknown =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    source.gateway.confirmCandidate(transferRow.candidateId, decision),
                )

            // Cache lost and the candidate row vanished: old confirmCandidate must not confirm.
            val missingWorld = World()
            seedCatalogSnapshot(missingWorld)
            missingWorld.readPort.rows = emptyList()
            val missing =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    missingWorld.gateway.confirmCandidate(
                        candidateId = transferRow.candidateId,
                        decision = decision,
                        existingRequest = unknown.savedRequest,
                    ),
                )
            assertTrue(missingWorld.confirmCommit.calls.isEmpty())
            assertTrue(missing.routePreAppendUnknown)
            assertEquals(unknown.savedRequest, missing.savedRequest)
            assertEquals(DARK_IMPORT_ROUTE_ROW_MISSING_MESSAGE, missing.message)

            // Cache lost but matching route/hash still cannot prove the route request id: fail closed.
            val matchingWorld = World()
            seedCatalogSnapshot(matchingWorld)
            matchingWorld.readPort.rows = listOf(transferRow.copy(route = matchedTransferRouteProjection()))
            val matching =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    matchingWorld.gateway.confirmCandidate(
                        candidateId = transferRow.candidateId,
                        decision = decision,
                        existingRequest = unknown.savedRequest,
                    ),
                )
            assertTrue(matchingWorld.confirmCommit.calls.isEmpty())
            assertTrue(matching.routePreAppendUnknown)
            assertEquals(unknown.savedRequest, matching.savedRequest)
            assertEquals(DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE, matching.message)
        }

    @Test
    fun cacheLostOldConfirmReplayCannotSkipRouteCheckViaRowPreAppendHeuristic() =
        runBlocking {
            val source = World()
            seedCatalogSnapshot(source)
            val transferRow = row("cand-transfer", candidateKind = "transfer_flow_missing_leg", direction = "out")
            source.readPort.rows = listOf(transferRow)
            source.routeCommit.behavior = { error("route commit outcome unknown") }
            val decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)
            val unknown =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    source.gateway.confirmCandidate(transferRow.candidateId, decision),
                )

            // The current row no longer needs route pre-append, and its hash still matches the
            // saved request; the old heuristic would have skipped the route gate and confirmed.
            val nonPreAppendRow =
                row(
                    id = "cand-transfer",
                    candidateKind = "ordinary_flow",
                    direction = "out",
                    statusToken = "settled",
                    fundingRuleId = null,
                    accountLinkKey = "wechat",
                )
            assertFalse(importBatchNeedsRoutePreAppend(nonPreAppendRow))
            val cacheLostWorld = World()
            seedCatalogSnapshot(cacheLostWorld)
            cacheLostWorld.readPort.rows = listOf(nonPreAppendRow)

            val rechecked =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    cacheLostWorld.gateway.confirmCandidate(
                        candidateId = transferRow.candidateId,
                        decision = decision,
                        existingRequest = unknown.savedRequest,
                    ),
                )
            assertTrue(cacheLostWorld.confirmCommit.calls.isEmpty())
            assertTrue(cacheLostWorld.routeCommit.requests.isEmpty())
            assertTrue(rechecked.routePreAppendUnknown)
            assertEquals(unknown.savedRequest, rechecked.savedRequest)
            assertEquals(DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE, rechecked.message)
        }

    @Test
    fun formalConfirmUnknownReplayWithStageProofRemainsAllowed() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val ordinaryRow = row(id = "cand-01", counterparty = "示例商户", accountLinkKey = "wechat")
            world.readPort.rows = listOf(ordinaryRow)
            var calls = 0
            world.confirmCommit.behavior = { identity, snapshot ->
                calls += 1
                if (calls == 1) error("formal commit outcome unknown")
                ImportCandidateDecisionResult.Accepted(
                    receipt = ImportReceipt(identity.requestId, null, null, snapshot.candidateId, null, null),
                    returnedIds = emptyList(),
                )
            }
            val decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)

            val unknown =
                assertIs<DarkImportConfirmResult.UnknownCommit>(
                    world.gateway.confirmCandidate(ordinaryRow.candidateId, decision),
                )
            assertEquals(1, world.confirmCommit.calls.size)

            val accepted =
                assertIs<DarkImportConfirmResult.Accepted>(
                    world.gateway.confirmCandidate(
                        candidateId = ordinaryRow.candidateId,
                        decision = decision,
                        existingRequest = unknown.savedRequest,
                    ),
                )
            assertEquals(2, world.confirmCommit.calls.size)
            assertEquals(unknown.savedRequest.identity.requestId, accepted.receipt.requestId)
            assertEquals(world.confirmCommit.calls[0].first, world.confirmCommit.calls[1].first)
        }

    @Test
    fun refundDetailQueryCancellationPropagatesOutOfRoutePreAppend() =
        runBlocking {
            val world =
                World(
                    candidateDetailBoundary = { _, _ ->
                        throw CancellationException("refund detail query cancelled")
                    },
                )
            seedCatalogSnapshot(world)
            val refundRow =
                row(
                    id = "cand-refund",
                    candidateKind = "ordinary_flow",
                    direction = "in",
                    statusToken = "refund_settled",
                    fundingRuleId = "wechat-refund-income-v1",
                    counterparty = "退款",
                    accountLinkKey = "wechat",
                )
            world.readPort.rows = listOf(refundRow)

            assertFailsWith<CancellationException> {
                world.gateway.confirmCandidate(
                    candidateId = refundRow.candidateId,
                    decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId),
                )
            }
            assertTrue(world.confirmCommit.calls.isEmpty())
            assertTrue(world.routeCommit.requests.isEmpty())
        }

    @Test
    fun resumedBatchRebuildsUndeliveredItemsFromLatestDecisionsAndSkipsConfirmedRows() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val pendingRow = row("cand-pending", counterparty = "仍待确认", accountLinkKey = "wechat")
            val confirmedRow = row("cand-confirmed", counterparty = "已入账", accountLinkKey = "wechat").copy(candidateStatus = "confirmed")
            world.readPort.rows = listOf(pendingRow, confirmedRow)
            val staleDraft =
                ImportDecisionDraft(
                    categoryId = foodLeafId,
                    fundingAccountId = cashId,
                )
            val existingItems =
                listOf(
                    ImportBatchItem(
                        candidateId = pendingRow.candidateId,
                        requestId = ImportRequestId("req-pending"),
                        draft = staleDraft,
                        expectedContentHash = pendingRow.contentHash,
                        rowPresentAtAuthorization = true,
                    ),
                    ImportBatchItem(
                        candidateId = confirmedRow.candidateId,
                        requestId = ImportRequestId("req-confirmed"),
                        draft = staleDraft,
                        expectedContentHash = confirmedRow.contentHash,
                        rowPresentAtAuthorization = true,
                    ),
                )

            val result =
                assertIs<DarkImportBatchResult.Completed>(
                    world.gateway.confirmBatch(
                        sessionInputRef = "sess",
                        formatId = "wechat-xlsx",
                        candidateIds = existingItems.map { it.candidateId }.toSet(),
                        decisions =
                            mapOf(
                                pendingRow.candidateId to
                                    DarkImportConfirmDecision(
                                        categoryId = snackLeafId,
                                        fundingAccountId = bankId,
                                    ),
                                confirmedRow.candidateId to
                                    DarkImportConfirmDecision(
                                        categoryId = snackLeafId,
                                        fundingAccountId = bankId,
                                    ),
                            ),
                        existingItems = existingItems,
                        confirmedAt = "2026-12-17T04:00:00Z",
                    ),
                )

            // Only the still-pending item is dispatched, reusing its request id but NOT its stale draft.
            assertEquals(1, world.confirmCommit.calls.size)
            val call = world.confirmCommit.calls.single()
            assertEquals(pendingRow.candidateId, call.second.candidateId)
            assertEquals("req-pending", call.first.requestId.value)
            val fields = assertIs<ImportConfirmDecisionFields.OrdinaryFlow>(call.second.confirmDecisionFields)
            assertEquals(snackLeafId, fields.categoryId)
            assertEquals(bankId, fields.fundingAccountId)

            val pendingOutcome =
                result.results.single { it.item.candidateId == pendingRow.candidateId }.outcome
            assertIs<com.unifiedledger.ui.ImportBatchItemOutcome.Confirmed>(pendingOutcome)
            assertEquals(1, result.results.size)
            assertTrue(result.results.none { it.item.candidateId == confirmedRow.candidateId })
            assertTrue(result.remainingItems.isEmpty())
        }

    @Test
    fun resumedBatchUsesSavedSessionDraftWhenNoCurrentDecisionIsProvided(): Unit =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val pendingRow = row("cand-saved", counterparty = "使用保存草稿", accountLinkKey = "wechat")
            world.readPort.rows = listOf(pendingRow)
            world.prefillRead.drafts =
                mapOf(
                    pendingRow.candidateId to
                        ImportDecisionDraftInput(
                            shape = ImportDecisionDraftShape.ORDINARY_FLOW,
                            categoryId = snackLeafId,
                            fundingAccountId = bankId,
                        ),
                )
            val existingItems =
                listOf(
                    ImportBatchItem(
                        candidateId = pendingRow.candidateId,
                        requestId = ImportRequestId("req-saved"),
                        draft =
                            ImportDecisionDraft(
                                categoryId = foodLeafId,
                                fundingAccountId = cashId,
                            ),
                        expectedContentHash = pendingRow.contentHash,
                        rowPresentAtAuthorization = true,
                    ),
                )

            val result =
                assertIs<DarkImportBatchResult.Completed>(
                    world.gateway.confirmBatch(
                        sessionInputRef = "sess",
                        formatId = "wechat-xlsx",
                        candidateIds = setOf(pendingRow.candidateId),
                        decisions = emptyMap(),
                        existingItems = existingItems,
                    ),
                )

            assertEquals(1, world.confirmCommit.calls.size)
            val fields =
                assertIs<ImportConfirmDecisionFields.OrdinaryFlow>(
                    world.confirmCommit.calls
                        .single()
                        .second.confirmDecisionFields,
                )
            assertEquals(snackLeafId, fields.categoryId)
            assertEquals(bankId, fields.fundingAccountId)
            assertEquals(
                "req-saved",
                world.confirmCommit.calls
                    .single()
                    .first.requestId.value,
            )
            assertIs<com.unifiedledger.ui.ImportBatchItemOutcome.Confirmed>(result.results.single().outcome)
        }

    @Test
    fun resumedBatchPropagatesCancellationWhileReadingCurrentRows() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val pendingRow = row("cand-cancel", counterparty = "取消测试", accountLinkKey = "wechat")
            world.readPort.rows = listOf(pendingRow)
            world.readPort.candidateIdQueryError = CancellationException("resume row read cancelled")
            val existingItems =
                listOf(
                    ImportBatchItem(
                        candidateId = pendingRow.candidateId,
                        requestId = ImportRequestId("req-cancel"),
                        draft = ImportDecisionDraft(categoryId = foodLeafId, fundingAccountId = cashId),
                        expectedContentHash = pendingRow.contentHash,
                        rowPresentAtAuthorization = true,
                    ),
                )

            assertFailsWith<CancellationException> {
                world.gateway.confirmBatch(
                    sessionInputRef = "sess",
                    formatId = "wechat-xlsx",
                    candidateIds = setOf(pendingRow.candidateId),
                    decisions =
                        mapOf(
                            pendingRow.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId),
                        ),
                    existingItems = existingItems,
                )
            }
            assertTrue(world.confirmCommit.calls.isEmpty())
        }

    @Test
    fun gatewayRestoresAndPersistsDraftsSelectionAndMappingThroughLedgerPorts() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val pendingRow = row("cand-persist", counterparty = "持久化商户", accountLinkKey = "/")
            world.readPort.rows = listOf(pendingRow)
            val fundingKey =
                requireNotNull(
                    importMappingSemanticKey(
                        pendingRow,
                        ImportMappingDimension.FUNDING_ACCOUNT,
                    ),
                )
            world.mappingPort.recordMapping(
                ledgerId,
                ImportMappingRecord(
                    dimension = ImportMappingDimension.FUNDING_ACCOUNT,
                    semanticKey = fundingKey,
                    accountId = bankId,
                    updatedAt = "2026-12-17T04:00:00Z",
                ),
            )
            world.decisionDraftPort.stored[pendingRow.candidateId] =
                com.unifiedledger.application.ImportDecisionDraft(
                    candidateId = pendingRow.candidateId,
                    input =
                        ImportDecisionDraftInput(
                            shape = ImportDecisionDraftShape.ORDINARY_FLOW,
                            categoryId = snackLeafId,
                            fundingAccountId = cashId,
                        ),
                    revision = 1L,
                    updatedAt = "2026-12-17T04:00:00Z",
                )
            world.selectionPort.records[Triple(ledgerId, pendingRow.sourceInputRef, 1)] =
                ImportSessionSelectionRecord(defaultSelected = true, overrideSelected = false)

            val loaded = assertIs<DarkImportPreviewResult.Loaded>(world.gateway.loadPreviewSession("sess", "wechat-xlsx"))
            val item = loaded.session.items.single { it.candidateId == pendingRow.candidateId }
            // The import_mapping port supplies the remembered funding account during preview prefill.
            assertEquals(bankId, item.defaultDecision.fundingAccountId)

            val restoredDrafts = world.gateway.loadSavedDecisionDrafts("sess", listOf(item))
            val restored = restoredDrafts.getValue(pendingRow.candidateId)
            assertEquals(snackLeafId, restored.categoryId)
            assertEquals(cashId, restored.fundingAccountId)

            val overrides = world.gateway.loadSessionSelectionOverrides("sess", listOf(item))
            assertEquals(false, overrides[pendingRow.candidateId])

            assertTrue(
                world.gateway.saveDecisionDraft(
                    item,
                    DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = bankId),
                ),
            )
            val persisted = world.decisionDraftPort.stored.getValue(pendingRow.candidateId)
            assertEquals(foodLeafId, persisted.input.categoryId)
            assertEquals(bankId, persisted.input.fundingAccountId)

            assertTrue(world.gateway.saveSessionSelectionOverride(item, true))
            assertEquals(
                true,
                world.selectionPort.records
                    .getValue(Triple(ledgerId, pendingRow.sourceInputRef, 1))
                    .overrideSelected,
            )
        }

    @Test
    fun queryRowsForCandidatesMapsOrdinaryFailureToUnavailableAndPropagatesCancellation() {
        val readPort = FakeImportReadPort()
        val query = QueryImportReviewRows(readPort)
        readPort.candidateIdQueryError = IllegalStateException("read failed")
        assertEquals(
            ImportReviewRowsResult.Unavailable,
            query.queryRowsForCandidates(ledgerId, listOf("cand-1")),
        )
        readPort.candidateIdQueryError = CancellationException("cancelled")
        assertFailsWith<CancellationException> {
            query.queryRowsForCandidates(ledgerId, listOf("cand-1"))
        }
    }

    @Test
    fun resumedBatchRequiresUnchangedHashRouteSessionAndMatchingCandidateIds() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val pendingRow = row("cand-resume-guard", counterparty = "续跑校验", accountLinkKey = "wechat")
            world.readPort.rows = listOf(pendingRow)
            val draft = ImportDecisionDraft(categoryId = foodLeafId, fundingAccountId = cashId)
            val decision = DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId)

            suspend fun attempt(
                existing: List<ImportBatchItem>,
                ids: Set<ImportCandidateId> = existing.map { it.candidateId }.toSet(),
                session: String = "sess",
            ): DarkImportBatchResult =
                world.gateway.confirmBatch(
                    sessionInputRef = session,
                    formatId = "wechat-xlsx",
                    candidateIds = ids,
                    decisions = mapOf(pendingRow.candidateId to decision),
                    existingItems = existing,
                    confirmedAt = "2026-12-17T04:00:00Z",
                )
            val baseItem =
                ImportBatchItem(
                    candidateId = pendingRow.candidateId,
                    requestId = ImportRequestId("req-resume-guard"),
                    draft = draft,
                    expectedContentHash = pendingRow.contentHash,
                    rowPresentAtAuthorization = true,
                )

            assertIs<DarkImportBatchResult.Unavailable>(attempt(listOf(baseItem.copy(expectedContentHash = null))))
            assertIs<DarkImportBatchResult.Unavailable>(attempt(listOf(baseItem.copy(expectedContentHash = "sha256:stale"))))
            assertIs<DarkImportBatchResult.Unavailable>(attempt(listOf(baseItem), session = ""))
            assertIs<DarkImportBatchResult.Unavailable>(attempt(listOf(baseItem), session = "other-session"))
            assertIs<DarkImportBatchResult.Unavailable>(
                attempt(
                    listOf(baseItem),
                    ids = setOf(pendingRow.candidateId, ImportCandidateId("extra-candidate")),
                ),
            )
            val emptyScope = assertIs<DarkImportBatchResult.Completed>(attempt(listOf(baseItem), ids = emptySet()))
            assertTrue(emptyScope.results.isEmpty())
            assertTrue(world.confirmCommit.calls.isEmpty())

            val routeProjection =
                ImportRouteProjection(
                    sequence = 2,
                    kind = ImportRouteKind.ORDINARY_EXPENSE,
                    categoryId = foodLeafId.value,
                    fundingAccountId = cashId.value,
                    fromAccountId = null,
                    toAccountId = null,
                    reviewFlags = null,
                )
            val routedRow = pendingRow.copy(route = routeProjection)
            world.readPort.rows = listOf(routedRow)
            val staleRoute =
                ImportBatchRouteSnapshot(
                    sequence = 1,
                    kind = ImportRouteKind.ORDINARY_EXPENSE,
                    categoryId = foodLeafId,
                    fundingAccountId = cashId,
                    fromAccountId = null,
                    toAccountId = null,
                    reviewFlags = null,
                )
            assertIs<DarkImportBatchResult.Unavailable>(
                attempt(listOf(baseItem.copy(route = staleRoute, expectedContentHash = routedRow.contentHash))),
            )
            assertTrue(world.confirmCommit.calls.isEmpty())
        }

    @Test
    fun gatewayMixedPaymentConfirmUsesTargetAccountPrecisionAndBlocksUnknownTarget() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val mixedRow =
                row(
                    id = "cand-mixed-gateway",
                    candidateKind = "mixed_payment",
                    amountMinor = 100L,
                    counterparty = "混合支付",
                    accountLinkKey = "wechat",
                    currencyPrecision = 1,
                )
            world.readPort.rows = listOf(mixedRow)
            val decision =
                DarkImportConfirmDecision(
                    categoryId = foodLeafId,
                    assetAccountId = cashId,
                    creditLiabilityAccountId = bankId,
                    assetLegAmountText = "4",
                    creditLegAmountText = "6",
                )
            val accepted = assertIs<DarkImportConfirmResult.Accepted>(world.gateway.confirmCandidate(mixedRow.candidateId, decision))
            assertEquals("req-1", accepted.receipt.requestId.value)
            val fields =
                assertIs<ImportConfirmDecisionFields.MixedPaymentFlow>(
                    world.confirmCommit.calls
                        .single()
                        .second.confirmDecisionFields,
                )
            assertEquals(400L, fields.assetLegMinor)
            assertEquals(600L, fields.creditLegMinor)

            val unknownTargetWorld = World()
            seedCatalogSnapshot(unknownTargetWorld)
            val row2 =
                row(
                    id = "cand-mixed-no-precision",
                    candidateKind = "mixed_payment",
                    amountMinor = 100L,
                    counterparty = "混合支付",
                    accountLinkKey = "wechat",
                    currencyPrecision = 1,
                )
            unknownTargetWorld.readPort.rows = listOf(row2)
            val rejected =
                assertIs<DarkImportConfirmResult.Rejected>(
                    unknownTargetWorld.gateway.confirmCandidate(
                        row2.candidateId,
                        decision.copy(assetAccountId = AccountId("missing-asset")),
                    ),
                )
            assertTrue(rejected.message.contains("精度"))
            assertTrue(unknownTargetWorld.confirmCommit.calls.isEmpty())
        }

    @Test
    fun decisionDraftRevisionConflictIsReportedWithoutOverwritingTheNewerDraft() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val pendingRow = row("cand-draft-conflict", counterparty = "草稿冲突", accountLinkKey = "wechat")
            world.readPort.rows = listOf(pendingRow)
            val initialInput =
                ImportDecisionDraftInput(
                    shape = ImportDecisionDraftShape.ORDINARY_FLOW,
                    categoryId = foodLeafId,
                    fundingAccountId = cashId,
                )
            world.decisionDraftPort.stored[pendingRow.candidateId] =
                com.unifiedledger.application.ImportDecisionDraft(
                    candidateId = pendingRow.candidateId,
                    input = initialInput,
                    revision = 1L,
                    updatedAt = "2026-12-17T04:00:00Z",
                )
            val externalInput =
                ImportDecisionDraftInput(
                    shape = ImportDecisionDraftShape.ORDINARY_FLOW,
                    categoryId = snackLeafId,
                    fundingAccountId = bankId,
                )
            var injected = false
            world.decisionDraftPort.beforeSave = { candidateId, _, _ ->
                if (!injected && candidateId == pendingRow.candidateId) {
                    injected = true
                    world.decisionDraftPort.stored[candidateId] =
                        com.unifiedledger.application.ImportDecisionDraft(
                            candidateId = candidateId,
                            input = externalInput,
                            revision = 2L,
                            updatedAt = "2026-12-17T05:00:00Z",
                        )
                }
            }
            val loaded = assertIs<DarkImportPreviewResult.Loaded>(world.gateway.loadPreviewSession("sess", "wechat-xlsx"))
            val item = loaded.session.items.single { it.candidateId == pendingRow.candidateId }
            val saved =
                world.gateway.saveDecisionDraft(
                    item,
                    DarkImportConfirmDecision(categoryId = otherLeafId, fundingAccountId = cashId),
                )
            assertFalse(saved)
            val stored = world.decisionDraftPort.stored.getValue(pendingRow.candidateId)
            assertEquals(2L, stored.revision)
            assertEquals(snackLeafId, stored.input.categoryId)
            assertEquals(bankId, stored.input.fundingAccountId)
        }

    @Test
    fun gatewayTakesAndReleasesShareSourceAndDistinguishesRefundReadFailureFromEmpty() =
        runBlocking {
            val sharePort = FakeShareImportSourcePort()
            val world = World(shareImportSource = sharePort)
            val file =
                PickedImportFile(
                    displayName = "分享账单.xlsx",
                    sizeBytes = 3L,
                    readBoundedBytes = { BoundedFileRead.Bytes(byteArrayOf(1, 2, 3)) },
                )
            sharePort.retained["delivery-share"] = file
            val taken = assertNotNull(world.gateway.takeSharedImportFile("delivery-share"))
            assertEquals("分享账单.xlsx", taken.displayName)
            assertNull(world.gateway.takeSharedImportFile("delivery-share"))
            world.gateway.releaseSharedImport("delivery-abandoned")
            assertTrue("delivery-abandoned" in sharePort.released)

            val unavailableWorld =
                World(
                    manualRefundRead =
                        object : com.unifiedledger.application.ManualRefundCandidatesReadPort {
                            override fun readPage(
                                ledgerId: LedgerId,
                                pageSize: Int,
                                pageOffset: Int,
                            ): com.unifiedledger.application.ManualRefundCandidatesResult = com.unifiedledger.application.ManualRefundCandidatesResult.Unavailable
                        },
                )
            assertIs<DarkImportRefundOptionsResult.Unavailable>(unavailableWorld.gateway.loadRefundOriginalOptionsResult())

            val emptyWorld =
                World(
                    manualRefundRead =
                        object : com.unifiedledger.application.ManualRefundCandidatesReadPort {
                            override fun readPage(
                                ledgerId: LedgerId,
                                pageSize: Int,
                                pageOffset: Int,
                            ): com.unifiedledger.application.ManualRefundCandidatesResult =
                                com.unifiedledger.application.ManualRefundCandidatesResult.Loaded(
                                    candidates = emptyList(),
                                    hasMore = false,
                                )
                        },
                )
            val loaded = assertIs<DarkImportRefundOptionsResult.Loaded>(emptyWorld.gateway.loadRefundOriginalOptionsResult())
            assertTrue(loaded.options.isEmpty())
        }

    @Test
    fun mixedPaymentDraftSaveRestoreUsesTargetPrecisionAndKeepsLegacySourceDrafts(): Unit =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val mixedRow =
                row(
                    id = "cand-mixed-draft",
                    candidateKind = "mixed_payment",
                    amountMinor = 100L,
                    counterparty = "混合支付",
                    accountLinkKey = "wechat",
                    currencyPrecision = 1,
                )
            world.readPort.rows = listOf(mixedRow)
            val loaded = assertIs<DarkImportPreviewResult.Loaded>(world.gateway.loadPreviewSession("sess", "wechat-xlsx"))
            val item = loaded.session.items.single { it.candidateId == mixedRow.candidateId }
            val decision =
                DarkImportConfirmDecision(
                    categoryId = foodLeafId,
                    assetAccountId = cashId,
                    creditLiabilityAccountId = bankId,
                    assetLegAmountText = "4.05",
                    creditLegAmountText = "5.95",
                )
            assertTrue(world.gateway.saveDecisionDraft(item, decision))
            val stored =
                world.decisionDraftPort.stored
                    .getValue(mixedRow.candidateId)
                    .input
            assertEquals(ImportDecisionDraftShape.MIXED_PAYMENT, stored.shape)
            assertEquals(405L, stored.assetLegMinor)
            assertEquals(595L, stored.creditLegMinor)

            val restored = world.gateway.loadSavedDecisionDrafts("sess", listOf(item))
            val restoredMixed = restored.getValue(mixedRow.candidateId)
            assertEquals("4.05", restoredMixed.assetLegAmountText)
            assertEquals("5.95", restoredMixed.creditLegAmountText)
            assertEquals(405L, restoredMixed.assetLegMinor)
            assertEquals(595L, restoredMixed.creditLegMinor)

            // A leg that cannot be represented losslessly is refused rather than reported saved.
            assertFalse(
                world.gateway.saveDecisionDraft(
                    item,
                    decision.copy(assetLegAmountText = "4.055", creditLegAmountText = "5.945"),
                ),
            )
            assertEquals(
                405L,
                world.decisionDraftPort.stored
                    .getValue(mixedRow.candidateId)
                    .input.assetLegMinor,
            )

            // Legacy untagged cross-precision drafts are ambiguous and stay unparsed instead of
            // being guessed from the sum (which could silently rescale 0.40/0.60 to 4.0/6.0).
            world.decisionDraftPort.stored[mixedRow.candidateId] =
                com.unifiedledger.application.ImportDecisionDraft(
                    candidateId = mixedRow.candidateId,
                    input =
                        ImportDecisionDraftInput(
                            shape = ImportDecisionDraftShape.MIXED_PAYMENT,
                            categoryId = foodLeafId,
                            assetAccountId = cashId,
                            creditLiabilityAccountId = bankId,
                            assetLegMinor = 40L,
                            creditLegMinor = 60L,
                            explicitConfirmedAt = "2026-12-17T04:00:00Z",
                        ),
                    revision = 2L,
                    updatedAt = "2026-12-17T04:00:00Z",
                )
            val legacyRestored = world.gateway.loadSavedDecisionDrafts("sess", listOf(item)).getValue(mixedRow.candidateId)
            assertEquals("", legacyRestored.assetLegAmountText)
            assertEquals("", legacyRestored.creditLegAmountText)
            assertNull(legacyRestored.assetLegMinor)
            assertNull(legacyRestored.creditLegMinor)

            // Counterexample: source 10.0 (prec 1), target prec 2, partial 0.40 + 0.60 stores
            // 40 + 60 (sum == source total 100) and must restore at target precision, not as 4.0/6.0.
            val partialDecision =
                decision.copy(
                    assetLegAmountText = "0.40",
                    creditLegAmountText = "0.60",
                )
            assertTrue(world.gateway.saveDecisionDraft(item, partialDecision))
            val partialStored =
                world.decisionDraftPort.stored
                    .getValue(mixedRow.candidateId)
                    .input
            assertEquals(40L, partialStored.assetLegMinor)
            assertEquals(60L, partialStored.creditLegMinor)
            assertTrue(partialStored.explicitConfirmedAt?.startsWith("ULMP1:2:") == true)
            val partialRestored = world.gateway.loadSavedDecisionDrafts("sess", listOf(item)).getValue(mixedRow.candidateId)
            assertEquals("0.40", partialRestored.assetLegAmountText)
            assertEquals("0.60", partialRestored.creditLegAmountText)
            assertEquals(40L, partialRestored.assetLegMinor)
            assertEquals(60L, partialRestored.creditLegMinor)
        }

    @Test
    fun batchRoutePreAppendUnknownPersistsPhaseAndRecheckStaysStillUnknown(): Unit =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val transferRow = row("cand-route-unknown", candidateKind = "transfer_flow_missing_leg", direction = "out", counterparty = "转账")
            world.readPort.rows = listOf(transferRow)
            world.routeCommit.behavior = { throw IllegalStateException("lost route verdict") }
            val decisions = mapOf(transferRow.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId))
            val paused =
                assertIs<DarkImportBatchResult.PausedAtUnknown>(
                    world.gateway.confirmBatch(
                        sessionInputRef = "sess",
                        formatId = "wechat-xlsx",
                        candidateIds = setOf(transferRow.candidateId),
                        decisions = decisions,
                    ),
                )
            assertEquals(ImportBatchUnknownPhase.ROUTE_PRE_APPEND, paused.unknownItem.unknownPhase)
            assertTrue(world.confirmCommit.calls.isEmpty())
            assertTrue(world.routeCommit.requests.isNotEmpty())

            val recheck =
                world.gateway.recheckUnknownBatchItem(
                    item = paused.unknownItem,
                    decisions = decisions,
                    confirmedAt = paused.confirmedAt,
                )
            assertIs<DarkImportUnknownCheckResult.StillUnknown>(recheck)
            assertTrue(world.confirmCommit.calls.isEmpty())

            // Missing phase proof also fails closed instead of replaying a formal confirm.
            val missingPhase = paused.unknownItem.copy(unknownPhase = null)
            assertIs<DarkImportUnknownCheckResult.StillUnknown>(
                world.gateway.recheckUnknownBatchItem(
                    item = missingPhase,
                    decisions = decisions,
                    confirmedAt = paused.confirmedAt,
                ),
            )
            assertTrue(world.confirmCommit.calls.isEmpty())
        }

    @Test
    fun releaseSharedImportPropagatesCancellationException() {
        val port =
            object : ShareImportSourcePort {
                override fun take(deliveryId: String): PickedImportFile? = null

                override fun release(deliveryId: String): Unit = throw CancellationException("release cancelled")
            }
        val world = World(shareImportSource = port)
        assertFailsWith<CancellationException> {
            world.gateway.releaseSharedImport("delivery-cancel")
        }
    }

    private class FakeShareImportSourcePort : ShareImportSourcePort {
        val retained = mutableMapOf<String, PickedImportFile>()
        val released = mutableListOf<String>()

        override fun take(deliveryId: String): PickedImportFile? = retained.remove(deliveryId)

        override fun release(deliveryId: String) {
            released += deliveryId
            retained.remove(deliveryId)
        }
    }

    @Test
    fun formalUnknownRecheckOnUnavailableLeaseKeepsOriginalRequestAndBlocksFreshDispatch() =
        runBlocking {
            val world = World()
            seedCatalogSnapshot(world)
            val ordinaryRow = row(id = "cand-a02-formal", counterparty = "示例商户", accountLinkKey = "wechat")
            world.readPort.rows = listOf(ordinaryRow)
            world.accountLinkRead.mappings = mapOf("wechat" to bankId)
            world.fallbackPort.result =
                ImportFallbackCategories(
                    otherExpenseCategoryId = otherLeafId,
                    otherIncomeCategoryId = salaryLeafId,
                )
            var commitAttempts = 0
            world.confirmCommit.behavior = { identity, snapshot ->
                commitAttempts += 1
                if (commitAttempts == 1) error("formal commit outcome unknown")
                ImportCandidateDecisionResult.Accepted(
                    receipt = ImportReceipt(identity.requestId, null, null, snapshot.candidateId, null, null),
                    returnedIds = emptyList(),
                )
            }
            val controller = DarkMineController(world.gateway)
            controller.beginImportSession("sess", "wechat-xlsx")
            assertEquals(DarkMineStep.PREVIEW, controller.step)
            val item = controller.pendingItems.single()
            assertEquals(ordinaryRow.candidateId, item.candidateId)

            controller.confirmCandidate(item)

            val savedRequest = assertNotNull(controller.unknownRequests[ordinaryRow.candidateId])
            assertTrue(controller.hasUnknownFor(ordinaryRow.candidateId))
            assertEquals("req-1", savedRequest.identity.requestId.value)
            assertEquals(1, world.confirmCommit.calls.size)
            assertTrue(controller.pendingItems.any { it.candidateId == ordinaryRow.candidateId })

            // Actual production lease-unavailable outcome: every acquisition is refused with
            // LeaseOutcome.NotReady (the real LedgerLeaseDarkImportGateway, not a stub result).
            assertEquals(QuiesceResult.Quiesced, world.owner.quiesce())

            controller.recheckUnknown(item)

            // Before the fix the formal branch called confirmCandidate(existingRequest = existing),
            // which maps NotReady to Rejected; the controller then cleared/tombstoned the Unknown.
            // recheckUnknownCandidate maps NotReady to UnknownCommit and keeps the frozen request.
            assertSame(savedRequest, controller.unknownRequests[ordinaryRow.candidateId])
            assertTrue(controller.hasUnknownFor(ordinaryRow.candidateId))
            assertEquals(DARK_IMPORT_NOT_READY_MESSAGE, controller.itemMessages[ordinaryRow.candidateId])
            assertEquals(1, world.confirmCommit.calls.size)
            assertTrue(ordinaryRow.candidateId in controller.pendingItems.map { it.candidateId })

            // The surviving Unknown still blocks a fresh confirmation: the tap only re-enters the
            // recheck path, which keeps returning Unknown while the lease is unavailable.
            controller.confirmCandidate(item)
            assertEquals(1, world.confirmCommit.calls.size)
            assertSame(savedRequest, controller.unknownRequests[ordinaryRow.candidateId])
            assertTrue(controller.hasUnknownFor(ordinaryRow.candidateId))
            assertTrue(ordinaryRow.candidateId in controller.pendingItems.map { it.candidateId })

            // Re-applying hoisted Unknown state neither erases nor resurrects a tombstoned request.
            controller.applyHoistedUnknownState(controller.currentUnknownState())
            assertSame(savedRequest, controller.unknownRequests[ordinaryRow.candidateId])

            // Once the runtime recovers, the candidate is still eligible for recheck and the replay
            // re-executes the ORIGINAL frozen request identity; no fresh request id is minted.
            assertEquals(ReopenResult.Reopened(2), world.owner.reopen())
            controller.recheckUnknown(item)
            assertEquals(2, world.confirmCommit.calls.size)
            assertEquals(world.confirmCommit.calls[0].first, world.confirmCommit.calls[1].first)
            assertEquals(
                "req-1",
                world.confirmCommit.calls
                    .last()
                    .first.requestId.value,
            )
            assertFalse(controller.hasUnknownFor(ordinaryRow.candidateId))
            assertTrue(controller.pendingItems.isEmpty())
        }
}
