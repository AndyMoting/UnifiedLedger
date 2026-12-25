package com.unifiedledger.ui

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
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ExplicitlyConfirmedTransactionCorrection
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
import com.unifiedledger.application.SummarizeLedgerActivity
import com.unifiedledger.application.TransactionCorrectionCommitRecord
import com.unifiedledger.application.TransactionReconciliationLegRow
import com.unifiedledger.application.TransactionVoidCommitPort
import com.unifiedledger.application.TransactionVoidCommitRecord
import com.unifiedledger.application.TransactionVoidFactIdSource
import com.unifiedledger.application.TransactionVoidFactIds
import com.unifiedledger.application.TransactionVoidPlan
import com.unifiedledger.application.TransactionVoidReceipt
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
import com.unifiedledger.domain.P705FailureCode
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.PostingSetId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionTimes
import com.unifiedledger.domain.TransactionVersion
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.ui.shell.DARK_DETAIL_NOT_FOUND_MESSAGE
import com.unifiedledger.ui.shell.DARK_RESTORE_SNAPSHOT_UNAVAILABLE_MESSAGE
import com.unifiedledger.ui.shell.DARK_VOID_IDENTITY_CONFLICT_MESSAGE
import com.unifiedledger.ui.shell.DARK_VOID_RECHECK_ABSENT_MESSAGE
import com.unifiedledger.ui.shell.DarkAssetsData
import com.unifiedledger.ui.shell.DarkAssetsResult
import com.unifiedledger.ui.shell.DarkLedgerMonthData
import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkLedgerPageResult
import com.unifiedledger.ui.shell.DarkLedgerReadGateway
import com.unifiedledger.ui.shell.DarkTransactionDetailResult
import com.unifiedledger.ui.shell.DarkVersionHistoryItem
import com.unifiedledger.ui.shell.DarkVoidResult
import com.unifiedledger.ui.shell.LedgerLeaseDarkLedgerReadGateway
import com.unifiedledger.ui.shell.darkCheckedAdd
import com.unifiedledger.ui.shell.darkCheckedSubtract
import com.unifiedledger.ui.shell.darkEmptyMonthSuggestion
import com.unifiedledger.ui.shell.darkGroupEntryItemsByDay
import com.unifiedledger.ui.shell.darkSortEntryItemsForDisplay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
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

class DarkLedgerReadTest {
    private val ledgerId = LedgerId("ledger-dark-test")
    private val cny = CurrencyUnit("CNY", 2)
    private val usd = CurrencyUnit("USD", 2)

    private val bankId = AccountId("a-bank")
    private val usdAccountId = AccountId("a-usd")
    private val cardId = AccountId("l-card")
    private val usdCardId = AccountId("l-usd")
    private val inactiveCardId = AccountId("l-old")
    private val hiddenEquityId = AccountId("h-equity")
    private val foodExpenseAccountId = AccountId("a-food")

    private val fixedNow = Instant.parse("2026-12-17T04:00:00Z")
    private val clock = LedgerClock { fixedNow }

    private val catalog: LedgerCatalog =
        (
            LedgerCatalog.create(
                accounts =
                    listOf(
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
                            id = usdAccountId,
                            ledgerId = ledgerId,
                            kind = AccountKind.ASSET,
                            currency = usd,
                            ownedByUser = true,
                            realAccount = true,
                            name = "美元现金",
                        ),
                        Account(
                            id = cardId,
                            ledgerId = ledgerId,
                            kind = AccountKind.LIABILITY,
                            currency = cny,
                            ownedByUser = true,
                            realAccount = true,
                            name = "信用卡",
                        ),
                        Account(
                            id = usdCardId,
                            ledgerId = ledgerId,
                            kind = AccountKind.LIABILITY,
                            currency = usd,
                            ownedByUser = true,
                            realAccount = true,
                            name = "美元卡",
                        ),
                        Account(
                            id = inactiveCardId,
                            ledgerId = ledgerId,
                            kind = AccountKind.LIABILITY,
                            currency = cny,
                            ownedByUser = true,
                            realAccount = true,
                            name = "旧卡",
                            active = false,
                        ),
                        Account(
                            id = hiddenEquityId,
                            ledgerId = ledgerId,
                            kind = AccountKind.EQUITY,
                            currency = cny,
                            ownedByUser = false,
                            realAccount = false,
                            name = "权益",
                        ),
                        Account(
                            id = foodExpenseAccountId,
                            ledgerId = ledgerId,
                            kind = AccountKind.EXPENSE,
                            currency = cny,
                            ownedByUser = false,
                            realAccount = false,
                            name = "餐饮支出",
                        ),
                    ),
                categories =
                    listOf(
                        Category(
                            id = CategoryId("c-food"),
                            ledgerId = ledgerId,
                            parentId = null,
                            postingAccountId = foodExpenseAccountId,
                            active = true,
                            kind = CategoryKind.EXPENSE,
                            name = "餐饮",
                        ),
                    ),
            ) as DomainResult.Success
        ).value

    private val snapshot =
        CatalogSnapshotView(
            catalogVersion = 7L,
            manageableAccounts =
                listOf(
                    ManageableAccountView(bankId, "银行卡", AccountKind.ASSET, cny, true, null),
                    ManageableAccountView(usdAccountId, "美元现金", AccountKind.ASSET, usd, true, null),
                    ManageableAccountView(cardId, "信用卡", AccountKind.LIABILITY, cny, true, null),
                    ManageableAccountView(usdCardId, "美元卡", AccountKind.LIABILITY, usd, true, null),
                    ManageableAccountView(inactiveCardId, "旧卡", AccountKind.LIABILITY, cny, false, null),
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
                        postingAccountId = foodExpenseAccountId,
                    ),
                ),
        )

    private class FakeReadPort(
        var rows: List<LedgerEntryRow>,
    ) : LedgerCurrentStateReadPort {
        var balanceSums: List<LedgerCurrentStateReadPort.AccountBalanceSum> = emptyList()
        var voidRecord: TransactionVoidCommitRecord? = null
        var manualCreatedIds: Set<String> = emptySet()
        var importCreatedIds: Set<String> = emptySet()
        var failUnboundedFlowPage: Boolean = false
        var versions: List<TransactionVersion> = emptyList()
        var correctionRequestFailure: Exception? = null

        override fun loadTransactionVersions(
            ledgerId: LedgerId,
            transactionId: TransactionId,
        ): List<TransactionVersion> = versions.filter { it.transactionId == transactionId }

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

    private class FakeVoidCommitPort : TransactionVoidCommitPort {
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

    private class FakeDarkLedgerReadGateway(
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

    private class Graph(
        val facade: com.unifiedledger.ui.P503LedgerFacade,
    )

    private fun scopeFor(facade: com.unifiedledger.ui.P503LedgerFacade): LedgerLeaseScope {
        val owner =
            LedgerRuntimeOwner(
                openGeneration = { Graph(facade) },
                closeGraph = {},
                facadeOf = { it.facade },
            )
        owner.startup()
        return LedgerLeaseScope(owner)
    }

    private fun facadeFor(
        port: FakeReadPort,
        voidPort: FakeVoidCommitPort? = null,
        correctionPort: CorrectTransactionVersionCommitPort? = null,
        restorePort: TransactionVoidCommitPort? = null,
    ): com.unifiedledger.ui.P503LedgerFacade {
        val resolver = ResolveManualExpenseCommitStatus(port)
        val commitPort =
            ConfirmedManualExpenseCommitPort { _, _, _, _ ->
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
                    clock = clock,
                )
            }
        val correctionUseCase =
            ExecuteCorrectTransactionVersion(
                commitPort =
                    correctionPort ?: CorrectTransactionVersionCommitPort { _, _, _ ->
                        error("unused correction commit")
                    },
                idSource = CorrectTransactionVersionIdSource { error("unused correction id source") },
                admissionReader = CatalogAdmissionReader { catalog },
            )
        val restoreUseCase =
            restorePort?.let {
                ExecuteRestoreTransaction(
                    commitPort = it,
                    idSource =
                        TransactionVoidFactIdSource {
                            TransactionVoidFactIds(ConfirmationId("conf-restore"), "fact-restore")
                        },
                    clock = clock,
                    admissionReader = CatalogAdmissionReader { catalog },
                )
            }
        return com.unifiedledger.ui.P503LedgerFacade(
            ledgerId = ledgerId,
            currency = cny,
            catalog = catalog,
            parseAmount = ParseManualExpenseAmount(),
            baseOptionsProvider = QueryManualExpenseOptions(ledgerId, catalog),
            baseQueryCurrentState = QueryLedgerCurrentState(port, ledgerId, catalog),
            resolveCommitStatus = resolver,
            submitExpense = submission,
            requestIdSource = ManualExpenseRequestIdSource { RequestId("req-expense") },
            ledgerClock = clock,
            baseSummarizeActivity = SummarizeLedgerActivity(catalog),
            catalogSnapshot = { snapshot },
            baseQueryLedgerFlowPage = QueryLedgerFlowPage(port, ledgerId),
            baseQueryMonthlyActivity = QueryMonthlyActivity(port, ledgerId, catalog, clock),
            baseQueryTransactionDetail = QueryTransactionDetail(port, ledgerId, catalog),
            baseQueryTransactionVersionHistory = QueryTransactionVersionHistory(port, ledgerId),
            voidTransaction = voidUseCase,
            resolveVoidCommitStatus = ResolveTransactionVoidCommitStatus(port),
            correctTransactionVersion = correctionUseCase,
            resolveCorrectionCommitStatus = ResolveTransactionCorrectionCommitStatus(port),
            restoreTransaction = restoreUseCase,
        )
    }

    private fun expenseRow(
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
                        accountId = foodExpenseAccountId,
                        amount = Money.ofMinor(amountMinor, cny),
                    ),
                    Posting(
                        id = PostingId("p-bank-$id"),
                        accountId = bankId,
                        amount = Money.ofMinor(-amountMinor, cny),
                    ),
                ),
        )

    // ---------------------------------------------------------------- monthly read

    @Test
    fun loadLedgerMonthReadsSummaryGroupsAndSelectableMonths() =
        runBlocking {
            val port =
                FakeReadPort(
                    rows =
                        listOf(
                            expenseRow(
                                id = "t-dec-a",
                                statisticsAt = Instant.parse("2026-12-10T02:00:00Z"),
                                occurredAt = Instant.parse("2026-12-10T01:00:00Z"),
                                amountMinor = 1_000L,
                                note = "午饭",
                            ),
                            expenseRow(
                                id = "t-dec-b",
                                statisticsAt = Instant.parse("2026-12-12T02:00:00Z"),
                                occurredAt = Instant.parse("2026-12-12T01:00:00Z"),
                                amountMinor = 2_500L,
                                note = "晚饭",
                            ),
                            expenseRow(
                                id = "t-nov-a",
                                statisticsAt = Instant.parse("2026-11-30T02:00:00Z"),
                                amountMinor = 500L,
                                note = "上月",
                            ),
                        ),
                )
            port.manualCreatedIds = setOf("t-dec-a", "t-dec-b", "t-nov-a")
            val gateway = LedgerLeaseDarkLedgerReadGateway(scopeFor(facadeFor(port)))

            val loaded = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(null)).data
            assertEquals(YearMonth(2026, 12), loaded.month)
            assertEquals(YearMonth(2026, 12), loaded.currentMonth)
            assertEquals(listOf(YearMonth(2026, 11), YearMonth(2026, 12)), loaded.selectableMonths)
            assertEquals(2, loaded.total)
            assertNull(loaded.nextCursor)
            assertNull(loaded.budgetProgress)

            val summary = loaded.summaries.single()
            assertEquals(cny, summary.currency)
            assertEquals(3_500L, summary.netExpenseMinorUnits)
            assertEquals(0L, summary.ordinaryIncomeMinorUnits)
            assertEquals(-3_500L, summary.balanceMinorUnits)
            assertEquals(2, summary.transactionCount)
            assertEquals("-35.00 CNY", summary.balanceText)

            assertEquals(2, loaded.dayGroups.size)
            assertEquals("12月12日", loaded.dayGroups[0].label)
            assertEquals(
                "晚饭",
                loaded.dayGroups[0]
                    .items
                    .single()
                    .title,
            )
            assertEquals("12月10日", loaded.dayGroups[1].label)
            assertEquals(
                "午饭",
                loaded.dayGroups[1]
                    .items
                    .single()
                    .title,
            )
            val newestItem =
                loaded.dayGroups
                    .first()
                    .items
                    .single()
            assertEquals("2026-12-12 10:00", newestItem.statisticsText)
            assertEquals(-2_500L, newestItem.amountLines.single().minorUnits)
            assertEquals("银行卡 -25.00 CNY", "${newestItem.amountLines.single().accountName} ${newestItem.amountLines.single().text}")

            val november = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(YearMonth(2026, 11))).data
            assertEquals(YearMonth(2026, 11), november.month)
            assertEquals(1, november.total)
            assertEquals(500L, november.summaries.single().netExpenseMinorUnits)
        }

    @Test
    fun loadLedgerMonthRecordsLatestActivityMonthAndSuggestsItForEmptyMonths() =
        runBlocking {
            val octoberRow =
                expenseRow(
                    id = "t-oct",
                    statisticsAt = Instant.parse("2026-10-05T02:00:00Z"),
                    amountMinor = 1_000L,
                    note = "十月",
                )
            val port = FakeReadPort(listOf(octoberRow))
            port.manualCreatedIds = setOf("t-oct")
            val gateway = LedgerLeaseDarkLedgerReadGateway(scopeFor(facadeFor(port)))

            val december = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(YearMonth(2026, 12))).data
            assertTrue(december.isEmptyMonth)
            assertEquals(
                listOf(YearMonth(2026, 10), YearMonth(2026, 11), YearMonth(2026, 12)),
                december.selectableMonths,
            )
            assertEquals(YearMonth(2026, 10), december.latestActivityMonth)
            assertEquals(YearMonth(2026, 10), darkEmptyMonthSuggestion(december))

            val october = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(YearMonth(2026, 10))).data
            assertEquals(YearMonth(2026, 10), october.latestActivityMonth)
            assertFalse(october.isEmptyMonth)
            assertNull(darkEmptyMonthSuggestion(october))

            port.failUnboundedFlowPage = true
            val failedLatest = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(YearMonth(2026, 12))).data
            assertNull(failedLatest.latestActivityMonth)
            assertNull(darkEmptyMonthSuggestion(failedLatest))

            val emptyGateway = LedgerLeaseDarkLedgerReadGateway(scopeFor(facadeFor(FakeReadPort(emptyList()))))
            val emptyLoaded = assertIs<DarkLedgerMonthResult.Loaded>(emptyGateway.loadLedgerMonth(YearMonth(2026, 12))).data
            assertNull(emptyLoaded.latestActivityMonth)
            assertNull(darkEmptyMonthSuggestion(emptyLoaded))
        }

    @Test
    fun loadNextLedgerPageContinuesAfterTheReturnedCursorAndSortsForDisplay() =
        runBlocking {
            val base = Instant.parse("2026-12-01T00:00:00Z")
            val rows =
                (0 until 201).map { index ->
                    val instant = Instant.fromEpochSeconds(base.epochSeconds + index.toLong())
                    expenseRow(
                        id = "t-${index.toString().padStart(3, '0')}",
                        statisticsAt = instant,
                        amountMinor = 100L,
                        note = "note-$index",
                    )
                }
            val port = FakeReadPort(rows)
            port.manualCreatedIds = rows.map { it.transactionId.value }.toSet()
            val gateway = LedgerLeaseDarkLedgerReadGateway(scopeFor(facadeFor(port)))

            val first = assertIs<DarkLedgerMonthResult.Loaded>(gateway.loadLedgerMonth(null)).data
            assertEquals(201, first.total)
            assertEquals(200, first.items.size)
            assertEquals(
                "t-200",
                first.items
                    .first()
                    .transactionId.value,
            )
            val cursor = assertNotNull(first.nextCursor)

            val next = assertIs<DarkLedgerPageResult.Loaded>(gateway.loadNextLedgerPage(first.month, cursor))
            assertEquals(1, next.items.size)
            assertEquals(
                "t-000",
                next.items
                    .single()
                    .transactionId.value,
            )
            assertNull(next.nextCursor)

            val merged = darkSortEntryItemsForDisplay(first.items + next.items)
            val grouped = darkGroupEntryItemsByDay(merged)
            assertEquals(201, grouped.sumOf { it.count })
            assertEquals("t-200", merged.first().transactionId.value)
            assertEquals("t-000", merged.last().transactionId.value)
            assertEquals(201, merged.map { it.transactionId }.distinct().size)
        }

    // ---------------------------------------------------------------- detail and void

    @Test
    fun loadTransactionDetailProjectsLegsTimesAndVoidEligibility() =
        runBlocking {
            val manualRow =
                expenseRow(
                    id = "t-manual",
                    statisticsAt = Instant.parse("2026-12-10T02:00:00Z"),
                    amountMinor = 1_234L,
                    note = "午饭",
                )
            val importRow =
                expenseRow(
                    id = "t-import",
                    statisticsAt = Instant.parse("2026-12-11T02:00:00Z"),
                    amountMinor = 2_000L,
                    note = "导入",
                )
            val port = FakeReadPort(listOf(manualRow, importRow))
            port.manualCreatedIds = setOf("t-manual")
            port.importCreatedIds = setOf("t-import")
            port.versions =
                listOf(
                    TransactionVersion(
                        id = TransactionVersionId("v-t-manual-old"),
                        transactionId = TransactionId("t-manual"),
                        versionNumber = 1,
                        postingSetId = PostingSetId("ps-old"),
                        times =
                            TransactionTimes(
                                occurredAt = Instant.parse("2026-12-09T02:00:00Z"),
                                statisticsAt = Instant.parse("2026-12-09T02:00:00Z"),
                                effectiveAt = Instant.parse("2026-12-09T02:00:00Z"),
                            ),
                        note = "旧备注",
                    ),
                    TransactionVersion(
                        id = TransactionVersionId("v-t-manual"),
                        transactionId = TransactionId("t-manual"),
                        versionNumber = 2,
                        postingSetId = PostingSetId("ps-new"),
                        times =
                            TransactionTimes(
                                occurredAt = Instant.parse("2026-12-10T02:00:00Z"),
                                statisticsAt = Instant.parse("2026-12-10T02:00:00Z"),
                                effectiveAt = Instant.parse("2026-12-10T02:00:00Z"),
                            ),
                        note = "午饭",
                    ),
                )
            val voidPort = FakeVoidCommitPort()
            val gateway = LedgerLeaseDarkLedgerReadGateway(scopeFor(facadeFor(port, voidPort)))

            val manual = assertIs<DarkTransactionDetailResult.Loaded>(gateway.loadTransactionDetail(TransactionId("t-manual"))).data
            assertEquals(TransactionId("t-manual"), manual.transactionId)
            assertEquals("支出", manual.kindLabel)
            assertEquals("手工创建", manual.creationEntryLabel)
            assertEquals("午饭", manual.note)
            assertTrue(manual.canVoid)
            assertEquals("2026-12-10 10:00", manual.occurredAtText)
            assertEquals("2026-12-10 10:00", manual.statisticsAtText)
            assertEquals(2, manual.legs.size)
            assertEquals("餐饮支出", manual.legs.first().accountName)
            assertEquals("餐饮", manual.legs.first().categoryText)
            assertEquals("12.34 CNY", manual.legs.first().amountText)
            assertEquals("-12.34 CNY", manual.legs.last().amountText)

            assertTrue(manual.canEdit)
            assertEquals(TransactionVersionId("v-t-manual"), manual.currentVersionId)
            val origin = assertNotNull(manual.editOrigin)
            assertEquals(TransactionId("t-manual"), origin.transactionId)
            assertEquals(TransactionVersionId("v-t-manual"), origin.currentVersionId)
            assertEquals("午饭", origin.note)
            assertEquals(Instant.parse("2026-12-10T02:00:00Z"), origin.statisticsAt)
            assertEquals("12.34", origin.amountText)
            assertEquals(CategoryId("c-food"), origin.categoryId)
            assertEquals(bankId, origin.fundingAccountId)
            assertEquals(cny, origin.currency)
            assertEquals(listOf(CategoryId("c-food") to "餐饮"), manual.editCategoryOptions)
            assertEquals(
                listOf(bankId to "银行卡", usdAccountId to "美元现金"),
                manual.editAccountOptions,
            )
            assertEquals(
                listOf(
                    DarkVersionHistoryItem(
                        versionNumber = 1,
                        isCurrent = false,
                        occurredAtText = "2026-12-09 10:00",
                        statisticsAtText = "2026-12-09 10:00",
                        noteText = "旧备注",
                    ),
                    DarkVersionHistoryItem(
                        versionNumber = 2,
                        isCurrent = true,
                        occurredAtText = "2026-12-10 10:00",
                        statisticsAtText = "2026-12-10 10:00",
                        noteText = "午饭",
                    ),
                ),
                manual.versionHistory,
            )
            assertNull(manual.versionHistoryError)

            val imported = assertIs<DarkTransactionDetailResult.Loaded>(gateway.loadTransactionDetail(TransactionId("t-import"))).data
            assertEquals("导入创建", imported.creationEntryLabel)
            assertFalse(imported.canVoid)
            assertFalse(imported.canEdit)
            assertNull(imported.editOrigin)
            assertTrue(imported.editCategoryOptions.isEmpty())
            assertTrue(imported.editAccountOptions.isEmpty())
            assertTrue(imported.versionHistory.isEmpty())
            assertEquals("版本历史不可用：交易数据不一致。", imported.versionHistoryError)

            val missing = assertIs<DarkTransactionDetailResult.Unavailable>(gateway.loadTransactionDetail(TransactionId("missing")))
            assertEquals(DARK_DETAIL_NOT_FOUND_MESSAGE, missing.message)
            assertTrue(voidPort.calls.isEmpty())
        }

    @Test
    fun voidTransactionReportsCreatedRejectedAndUnknownCommitWithoutLoggingTheReason() =
        runBlocking {
            val row =
                expenseRow(
                    id = "t-void",
                    statisticsAt = Instant.parse("2026-12-10T02:00:00Z"),
                    amountMinor = 1_000L,
                    note = "午饭",
                )
            val port = FakeReadPort(listOf(row))
            port.manualCreatedIds = setOf("t-void")
            val voidPort = FakeVoidCommitPort()
            var writes = 0
            val gateway =
                LedgerLeaseDarkLedgerReadGateway(
                    leaseScope = scopeFor(facadeFor(port, voidPort)),
                    onWriteSuccess = { writes += 1 },
                )
            val reason = VoidReason(VoidReasonCode.MIS_ENTERED, "手滑写错")

            val receipt =
                TransactionVoidReceipt(
                    confirmationId = ConfirmationId("conf-1"),
                    transactionId = TransactionId("t-void"),
                    factId = "fact-1",
                    factKind = TransactionVoidFactKind.VOID,
                )
            voidPort.onCommit = { _, _ -> VoidTransactionResult.Created(receipt) }
            val created = gateway.voidTransaction(TransactionId("t-void"), reason, RequestId("req-created"))
            assertEquals(DarkVoidResult.Created, created)
            assertEquals(1, writes)
            val createdCall = voidPort.calls.single()
            assertEquals(RequestId("req-created"), createdCall.first.requestId)
            assertEquals(TransactionVoidFactKind.VOID, createdCall.second.factKind)
            assertEquals(reason, createdCall.second.reason)

            voidPort.onCommit = { _, _ -> VoidTransactionResult.Rejected(P705FailureCode.P705_TRANSACTION_NOT_FOUND) }
            val rejected = assertIs<DarkVoidResult.Rejected>(gateway.voidTransaction(TransactionId("t-void"), reason, RequestId("req-rejected")))
            assertTrue(rejected.message.contains("无法作废"))
            assertTrue(rejected.message.contains("交易不存在或不在当前账本"))
            assertFalse(rejected.message.contains("P705_"))
            assertFalse(rejected.message.contains("手滑"))
            assertEquals(1, writes)

            voidPort.onCommit = { _, _ -> error("commit transport lost") }
            val unknown = assertIs<DarkVoidResult.UnknownCommit>(gateway.voidTransaction(TransactionId("t-void"), reason, RequestId("req-unknown")))
            assertEquals(RequestId("req-unknown"), unknown.requestId)
            assertEquals(
                TransactionVoidRequestSnapshot(
                    ledgerId = ledgerId,
                    transactionId = TransactionId("t-void"),
                    factKind = TransactionVoidFactKind.VOID,
                    reason = reason,
                ),
                unknown.snapshot,
            )
            assertFalse(unknown.message.contains("手滑"))
            assertEquals(1, writes)
            val commitCalls = voidPort.calls.size

            val absent = assertIs<DarkVoidResult.UnknownCommit>(gateway.recheckVoid(unknown.requestId, unknown.snapshot))
            assertEquals(DARK_VOID_RECHECK_ABSENT_MESSAGE, absent.message)
            assertEquals(unknown.requestId, absent.requestId)
            assertEquals(unknown.snapshot, absent.snapshot)
            assertEquals(commitCalls, voidPort.calls.size)
            assertEquals(1, writes)

            port.voidRecord =
                TransactionVoidCommitRecord(
                    ledgerId = ledgerId,
                    requestId = unknown.requestId,
                    snapshot = unknown.snapshot,
                    receipt = receipt,
                )
            assertEquals(DarkVoidResult.Created, gateway.recheckVoid(unknown.requestId, unknown.snapshot))
            assertEquals(commitCalls, voidPort.calls.size)
            assertEquals(2, writes)
        }

    @Test
    fun gatewayPropagatesCancellationOnCorrectionSubmitAndRecheck() =
        runBlocking<Unit> {
            val cancelled = CancellationException("cancelled in gateway")
            val port = FakeReadPort(emptyList())
            val correctionPort = CorrectTransactionVersionCommitPort { _, _, _ -> throw cancelled }
            val gateway =
                LedgerLeaseDarkLedgerReadGateway(
                    scopeFor(facadeFor(port, correctionPort = correctionPort)),
                )
            val request =
                ExplicitlyConfirmedTransactionCorrection(
                    ledgerId = ledgerId,
                    requestId = RequestId("req-cancel-edit"),
                    transactionId = TransactionId("t-cancel"),
                    expectedCurrentVersionId = TransactionVersionId("v-1"),
                    note = null,
                    statisticsAt = Instant.parse("2026-12-10T02:00:00Z"),
                    amount = Money.ofMinor(1_000L, cny),
                    categoryId = CategoryId("c-food"),
                    fundingAccountId = bankId,
                    confirmation = ExplicitManualSave,
                )
            assertFailsWith<CancellationException> {
                gateway.correctTransaction(request)
            }

            port.correctionRequestFailure = cancelled
            assertFailsWith<CancellationException> {
                gateway.recheckCorrection(request.requestId, request.toRequestSnapshot())
            }
        }

    @Test
    fun gatewayPreservesFrozenRestoreSnapshotOnFailureAndPropagatesCancellation() =
        runBlocking<Unit> {
            val port = FakeReadPort(emptyList())
            val restorePort = FakeVoidCommitPort()
            val gateway =
                LedgerLeaseDarkLedgerReadGateway(
                    scopeFor(facadeFor(port, restorePort = restorePort)),
                )
            val restoreTransactionId = TransactionId("t-restore")
            val reason = VoidReason(VoidReasonCode.MIS_ENTERED, "手滑写错")
            val frozenSnapshot =
                TransactionVoidRequestSnapshot(
                    ledgerId = ledgerId,
                    transactionId = restoreTransactionId,
                    factKind = TransactionVoidFactKind.RESTORE,
                    reason = reason,
                )

            restorePort.onCommit = { _, _ -> error("restore transport lost") }
            val unknown =
                assertIs<DarkVoidResult.UnknownCommit>(
                    gateway.restoreTransaction(restoreTransactionId, reason, RequestId("req-restore"), frozenSnapshot),
                )
            assertEquals(RequestId("req-restore"), unknown.requestId)
            assertSame(frozenSnapshot, unknown.snapshot)
            assertFalse(unknown.message.contains("手滑"))

            restorePort.onCommit = { _, _ -> throw CancellationException("restore cancelled") }
            assertFailsWith<CancellationException> {
                gateway.restoreTransaction(restoreTransactionId, reason, RequestId("req-restore-cancel"), frozenSnapshot)
            }
        }

    @Test
    fun gatewayRejectsMismatchedFrozenRestoreSnapshotBeforeWriting() =
        runBlocking {
            val port = FakeReadPort(emptyList())
            val restorePort = FakeVoidCommitPort()
            restorePort.onCommit = { _, _ ->
                VoidTransactionResult.Rejected(
                    com.unifiedledger.domain.P705FailureCode.P705_TRANSACTION_NOT_FOUND,
                )
            }
            val gateway =
                LedgerLeaseDarkLedgerReadGateway(
                    scopeFor(facadeFor(port, restorePort = restorePort)),
                )
            val restoreTransactionId = TransactionId("t-restore")
            val reason = VoidReason(VoidReasonCode.MIS_ENTERED, "手滑写错")
            val baseSnapshot =
                TransactionVoidRequestSnapshot(
                    ledgerId = ledgerId,
                    transactionId = restoreTransactionId,
                    factKind = TransactionVoidFactKind.RESTORE,
                    reason = reason,
                )
            val mismatches =
                listOf(
                    baseSnapshot.copy(ledgerId = LedgerId("other-ledger")),
                    baseSnapshot.copy(transactionId = TransactionId("t-other")),
                    baseSnapshot.copy(factKind = TransactionVoidFactKind.VOID),
                    baseSnapshot.copy(reason = VoidReason(VoidReasonCode.MIS_ENTERED, "其他原因")),
                )
            mismatches.forEachIndexed { index, snapshot ->
                val rejected =
                    assertIs<DarkVoidResult.Rejected>(
                        gateway.restoreTransaction(
                            restoreTransactionId,
                            reason,
                            RequestId("req-restore-mismatch-$index"),
                            snapshot,
                        ),
                    )
                assertEquals(DARK_VOID_IDENTITY_CONFLICT_MESSAGE, rejected.message)
            }
            val missing =
                assertIs<DarkVoidResult.Rejected>(
                    gateway.restoreTransaction(
                        restoreTransactionId,
                        reason,
                        RequestId("req-restore-missing"),
                        null,
                    ),
                )
            assertEquals(DARK_RESTORE_SNAPSHOT_UNAVAILABLE_MESSAGE, missing.message)
            assertTrue(restorePort.calls.isEmpty())

            val accepted = gateway.restoreTransaction(restoreTransactionId, reason, RequestId("req-restore-match"), baseSnapshot)
            assertIs<DarkVoidResult.Rejected>(accepted)
            assertEquals(1, restorePort.calls.size)
        }

    // ---------------------------------------------------------------- assets

    @Test
    fun loadAssetsKeepsCurrenciesSeparateAndComputesNetWorthInExactMinorUnits() =
        runBlocking {
            val port = FakeReadPort(emptyList())
            port.balanceSums =
                listOf(
                    LedgerCurrentStateReadPort.AccountBalanceSum(bankId, cny, 500_000L),
                    LedgerCurrentStateReadPort.AccountBalanceSum(usdAccountId, usd, 100_000L),
                    LedgerCurrentStateReadPort.AccountBalanceSum(cardId, cny, -200_000L),
                    LedgerCurrentStateReadPort.AccountBalanceSum(usdCardId, usd, -20_000L),
                    LedgerCurrentStateReadPort.AccountBalanceSum(hiddenEquityId, cny, 999_999L),
                )
            val gateway = LedgerLeaseDarkLedgerReadGateway(scopeFor(facadeFor(port)))

            val data = assertIs<DarkAssetsResult.Loaded>(gateway.loadAssets()).data
            assertEquals(2, data.currencyBlocks.size)
            assertTrue(data.currencyBlocks.none { it.currency == usd && it.netMinorUnits == 500_000L - 200_000L })
            val cnyBlock = data.currencyBlocks.first { it.currency == cny }
            assertEquals(500_000L, cnyBlock.assetMinorUnits)
            assertEquals(200_000L, cnyBlock.liabilityMinorUnits)
            assertEquals(300_000L, cnyBlock.netMinorUnits)
            assertEquals("3000.00 CNY", cnyBlock.netText)
            val usdBlock = data.currencyBlocks.first { it.currency == usd }
            assertEquals(100_000L, usdBlock.assetMinorUnits)
            assertEquals(20_000L, usdBlock.liabilityMinorUnits)
            assertEquals(80_000L, usdBlock.netMinorUnits)
            assertEquals("800.00 USD", usdBlock.netText)

            assertEquals(listOf(bankId, usdAccountId), data.assetAccounts.map { it.accountId })
            assertEquals("5000.00 CNY", data.assetAccounts.first().balanceText)
            assertEquals("1000.00 USD", data.assetAccounts.last().balanceText)
            assertEquals(listOf(cardId, usdCardId, inactiveCardId), data.liabilityAccounts.map { it.accountId })
            assertEquals("2000.00 CNY", data.liabilityAccounts.first().balanceText)
            assertEquals("旧卡（已停用）", data.liabilityAccounts.last().displayName)
            assertFalse(data.liabilityAccounts.last().active)
            assertEquals("0.00 CNY", data.liabilityAccounts.last().balanceText)
            assertFalse(data.isEmpty)

            assertNull(darkCheckedAdd(Long.MAX_VALUE, 1L))
            assertNull(darkCheckedAdd(Long.MIN_VALUE, -1L))
            assertNull(darkCheckedSubtract(Long.MAX_VALUE, -1L))
            assertNull(darkCheckedSubtract(Long.MIN_VALUE, 1L))
            assertEquals(30L, darkCheckedAdd(10L, 20L))
            assertEquals(10L, darkCheckedSubtract(30L, 20L))
        }

    // ---------------------------------------------------------------- fake gateway seam

    @Test
    fun fakeGatewaySeamCarriesTheSameModelsWithoutAnyLease() =
        runBlocking {
            val item =
                com.unifiedledger.ui.shell.DarkLedgerEntryItem(
                    transactionId = TransactionId("t-fake"),
                    statisticsAt = Instant.parse("2026-12-01T02:00:00Z"),
                    occurredAt = Instant.parse("2026-12-01T02:00:00Z"),
                    title = "假数据",
                    kindLabel = "支出",
                    categoryBadges = emptyList(),
                    remainingBadgesText = null,
                    hasUnclassified = false,
                    amountLines = emptyList(),
                    amountAbsenceText = "未加载",
                    statisticsText = "2026-12-01 10:00",
                    occurredText = "2026-12-01 10:00",
                )
            val monthData =
                DarkLedgerMonthData(
                    month = YearMonth(2026, 12),
                    currentMonth = YearMonth(2026, 12),
                    selectableMonths = listOf(YearMonth(2026, 12)),
                    summaries = emptyList(),
                    budgetProgress = null,
                    dayGroups = darkGroupEntryItemsByDay(listOf(item)),
                    total = 1,
                    nextCursor = null,
                )
            val fake =
                FakeDarkLedgerReadGateway(
                    monthResult = DarkLedgerMonthResult.Loaded(monthData),
                    assetsResult = DarkAssetsResult.Loaded(DarkAssetsData(emptyList(), emptyList(), emptyList())),
                )

            val loaded = assertIs<DarkLedgerMonthResult.Loaded>(fake.loadLedgerMonth(null)).data
            assertEquals("假数据", loaded.items.single().title)
            assertEquals(1, loaded.dayGroups.single().count)
            assertTrue(assertIs<DarkAssetsResult.Loaded>(fake.loadAssets()).data.isEmpty)
            val detail = assertIs<DarkTransactionDetailResult.Unavailable>(fake.loadTransactionDetail(TransactionId("t")))
            assertEquals("fake detail", detail.message)
        }
}
