package com.unifiedledger.ui

import com.unifiedledger.application.CommitOnceInvocationTracker
import com.unifiedledger.application.ConfirmedExpenseReceipt
import com.unifiedledger.application.ConfirmedExpenseTransactionFactory
import com.unifiedledger.application.ConfirmedIncomeReceipt
import com.unifiedledger.application.ConfirmedManualExpenseCommitPort
import com.unifiedledger.application.ConfirmedManualExpenseIdSource
import com.unifiedledger.application.ConfirmedManualExpenseResult
import com.unifiedledger.application.ConfirmedTransferReceipt
import com.unifiedledger.application.CurrentVersionRow
import com.unifiedledger.application.ExecuteConfirmedManualExpense
import com.unifiedledger.application.ExecuteManualExpenseSave
import com.unifiedledger.application.ExecuteManualExpenseSubmission
import com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_REFUND_ROUTE_KIND
import com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_TRANSFER_ROUTE_KIND
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRouteReplacementCommitResolution
import com.unifiedledger.application.ImportRouteReplacementCommitStatusReadPort
import com.unifiedledger.application.ImportRouteReplacementPreview
import com.unifiedledger.application.ImportRouteReplacementPreviewDirection
import com.unifiedledger.application.ImportRouteReplacementPreviewLeg
import com.unifiedledger.application.ImportRouteReplacementPreviewLegRole
import com.unifiedledger.application.ImportRouteReplacementPreviewOffer
import com.unifiedledger.application.ImportRouteReplacementPreviewReason
import com.unifiedledger.application.ImportRouteReplacementReceipt
import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ImportRouteReplacementResult
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.ManualExpenseCommitRecord
import com.unifiedledger.application.ManualExpenseRequestIdSource
import com.unifiedledger.application.ManualIncomeCommitRecord
import com.unifiedledger.application.ManualRefundCandidate
import com.unifiedledger.application.ManualTransferCommitRecord
import com.unifiedledger.application.OccupiedImportCommand
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.application.QueryLedgerCurrentState
import com.unifiedledger.application.QueryManualExpenseOptions
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.ResolveImportRouteReplacementCommitStatus
import com.unifiedledger.application.ResolveManualExpenseCommitStatus
import com.unifiedledger.application.RouteReplacementDiagnostics
import com.unifiedledger.application.SummarizeLedgerActivity
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.DomainViolation
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.shell.DARK_IMPORT_LEDGER_CHANGED_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_STALE_PREVIEW_MESSAGE
import com.unifiedledger.ui.shell.DarkRouteReplacementController
import com.unifiedledger.ui.shell.DarkRouteReplacementExecutionResult
import com.unifiedledger.ui.shell.DarkRouteReplacementFrozenOperationStore
import com.unifiedledger.ui.shell.DarkRouteReplacementPreviewResult
import com.unifiedledger.ui.shell.DarkRouteReplacementRefundCandidatesResult
import com.unifiedledger.ui.shell.FakeDarkImportGateway
import kotlinx.coroutines.CompletableDeferred
import kotlin.time.Instant

internal val darkRouteLedgerId = LedgerId("ledger-route-test")
internal val darkRouteTransactionId = TransactionId("tx-route-1")
internal val darkRouteVersionId = TransactionVersionId("version-route-1")
internal val darkRouteCandidateId = ImportCandidateId("candidate-route-1")
internal val darkRouteObservedAccount = AccountId("asset-observed")
internal val darkRouteOtherAccount = AccountId("asset-other")
internal val darkRouteThirdAccount = AccountId("asset-third")
internal val darkRouteCategoryId = CategoryId("category-food")
internal val darkRouteCny = CurrencyUnit("CNY", 2)
internal val darkRouteUsd = CurrencyUnit("USD", 2)
internal val darkRouteCreatedAt = "2026-12-07T00:00:00Z"

internal fun darkRouteTransferPreview(
    fixedFrom: AccountId? = darkRouteObservedAccount,
    fixedTo: AccountId? = null,
): ImportRouteReplacementPreview =
    ImportRouteReplacementPreview(
        candidateId = darkRouteCandidateId,
        transactionId = darkRouteTransactionId,
        candidateKind = "ordinary_flow",
        providerFormat = "wechat-xlsx",
        sourceId = "source-1",
        sourceRouteKind = null,
        currentVersionId = darkRouteVersionId,
        expectedContentHash = "content-hash-1",
        authorizedRouteSequence = 1,
        latestRouteSequence = 1,
        direction = ImportRouteReplacementPreviewDirection.OUT,
        legs =
            listOf(
                ImportRouteReplacementPreviewLeg(
                    accountId = darkRouteObservedAccount,
                    amountMinor = -10000L,
                    currencyCode = "CNY",
                    currencyPrecision = 2,
                    role = ImportRouteReplacementPreviewLegRole.OWNED_REAL_ASSET,
                ),
                ImportRouteReplacementPreviewLeg(
                    accountId = AccountId("category-expense"),
                    amountMinor = 10000L,
                    currencyCode = "CNY",
                    currencyPrecision = 2,
                    role = ImportRouteReplacementPreviewLegRole.COUNTERPART,
                ),
            ),
        offer = ImportRouteReplacementPreviewOffer.CompleteOwnTransfer(fixedFromAccountId = fixedFrom, fixedToAccountId = fixedTo),
    )

internal fun darkRouteRefundPreview(destination: AccountId = darkRouteObservedAccount): ImportRouteReplacementPreview =
    ImportRouteReplacementPreview(
        candidateId = darkRouteCandidateId,
        transactionId = darkRouteTransactionId,
        candidateKind = "ordinary_flow",
        providerFormat = "wechat-xlsx",
        sourceId = "source-1",
        sourceRouteKind = null,
        currentVersionId = darkRouteVersionId,
        expectedContentHash = "content-hash-1",
        authorizedRouteSequence = 1,
        latestRouteSequence = 1,
        direction = ImportRouteReplacementPreviewDirection.IN,
        legs =
            listOf(
                ImportRouteReplacementPreviewLeg(
                    accountId = darkRouteObservedAccount,
                    amountMinor = 20000L,
                    currencyCode = "CNY",
                    currencyPrecision = 2,
                    role = ImportRouteReplacementPreviewLegRole.OWNED_REAL_ASSET,
                ),
                ImportRouteReplacementPreviewLeg(
                    accountId = AccountId("category-expense"),
                    amountMinor = -20000L,
                    currencyCode = "CNY",
                    currencyPrecision = 2,
                    role = ImportRouteReplacementPreviewLegRole.COUNTERPART,
                ),
            ),
        offer = ImportRouteReplacementPreviewOffer.LinkedRefund(destinationAccountId = destination),
    )

internal fun darkRouteAccountOption(
    accountId: AccountId,
    label: String,
    currency: CurrencyUnit = darkRouteCny,
): PaymentAccountOption = PaymentAccountOption(accountId = accountId, currency = currency, label = label)

internal fun darkRouteTransferPreviewResult(
    preview: ImportRouteReplacementPreview = darkRouteTransferPreview(),
    accounts: List<PaymentAccountOption> =
        listOf(
            darkRouteAccountOption(darkRouteObservedAccount, "观察账户"),
            darkRouteAccountOption(darkRouteOtherAccount, "其它账户"),
        ),
    unavailable: Boolean = false,
    previewGeneration: Int? = null,
): DarkRouteReplacementPreviewResult.Available =
    DarkRouteReplacementPreviewResult.Available(
        preview = preview,
        transferAccounts = accounts,
        transferAccountsUnavailable = unavailable,
        previewGeneration = previewGeneration,
    )

internal fun darkRouteRefundPreviewResult(
    preview: ImportRouteReplacementPreview = darkRouteRefundPreview(),
    previewGeneration: Int? = null,
): DarkRouteReplacementPreviewResult.Available =
    DarkRouteReplacementPreviewResult.Available(
        preview = preview,
        transferAccounts = emptyList(),
        transferAccountsUnavailable = false,
        previewGeneration = previewGeneration,
    )

internal fun darkRouteRefundCandidate(
    transactionId: String,
    remainingMinor: Long = 20000L,
    currency: CurrencyUnit = darkRouteCny,
): ManualRefundCandidate =
    ManualRefundCandidate(
        transactionId = TransactionId(transactionId),
        occurredAt = Instant.parse("2026-12-01T04:00:00Z"),
        categoryId = darkRouteCategoryId,
        categoryName = "餐饮",
        structuralCap = Money.ofMinor(20000L, currency),
        remaining = Money.ofMinor(remainingMinor, currency),
    )

internal fun darkRouteTransferReceipt(requestId: String = "route-req-1"): ImportRouteReplacementReceipt =
    ImportRouteReplacementReceipt(
        requestId = ImportRequestId(requestId),
        candidateId = darkRouteCandidateId,
        transactionId = darkRouteTransactionId,
        versionId = TransactionVersionId("version-replacement-1"),
        routeSequence = 2,
        routeKindStorage = IMPORT_ROUTE_REPLACEMENT_TRANSFER_ROUTE_KIND,
    )

internal fun darkRouteRefundReceipt(requestId: String = "route-req-1"): ImportRouteReplacementReceipt =
    ImportRouteReplacementReceipt(
        requestId = ImportRequestId(requestId),
        candidateId = darkRouteCandidateId,
        transactionId = darkRouteTransactionId,
        versionId = TransactionVersionId("version-replacement-2"),
        routeSequence = 2,
        routeKindStorage = IMPORT_ROUTE_REPLACEMENT_REFUND_ROUTE_KIND,
    )

internal class DarkRouteScriptedGateway(
    initialLedgerId: LedgerId = darkRouteLedgerId,
    initialCreatedAt: String? = darkRouteCreatedAt,
) : FakeDarkImportGateway() {
    var previewResult: DarkRouteReplacementPreviewResult =
        DarkRouteReplacementPreviewResult.NotOffered(ImportRouteReplacementPreviewReason.NOT_IMPORT_CREATED)
    var previewThrow: Exception? = null
    val previewCalls = mutableListOf<TransactionId>()
    val refundPages = ArrayDeque<DarkRouteReplacementRefundCandidatesResult>()
    val refundCalls = mutableListOf<Pair<Int, Int>>()
    var refundGate: CompletableDeferred<Unit>? = null
    val requestIds = ArrayDeque(listOf("route-req-1", "route-req-2", "route-req-3"))
    var requestIdCalls = 0
    var createdAt: String? = initialCreatedAt
    var currentGeneration: Int? = null
    var preDispatchHook: (suspend () -> Unit)? = null
    val generationRejectedExecutions = mutableListOf<Int?>()
    val generationRejectedRechecks = mutableListOf<Int?>()
    var executeHandler: suspend (ImportRouteReplacementRequest) -> DarkRouteReplacementExecutionResult = { request ->
        DarkRouteReplacementExecutionResult.Completed(
            ImportRouteReplacementResult.Rejected(RouteReplacementDiagnostics.targetInvalid(request.candidateId)),
        )
    }
    val executeCalls = mutableListOf<ImportRouteReplacementRequest>()
    var recheckHandler: suspend (ImportRouteReplacementRequest) -> ImportRouteReplacementCommitResolution = {
        ImportRouteReplacementCommitResolution.Unavailable
    }
    val recheckCalls = mutableListOf<ImportRouteReplacementRequest>()

    init {
        routeReplacementAvailable = true
        ledgerId = initialLedgerId
    }

    override fun isCurrentGeneration(generation: Int?): Boolean = if (generation == null || currentGeneration == null) true else generation == currentGeneration

    override suspend fun executeRouteReplacementAt(
        request: ImportRouteReplacementRequest,
        expectedGeneration: Int?,
    ): DarkRouteReplacementExecutionResult = executeRouteReplacementAt(request, expectedGeneration) {}

    override suspend fun executeRouteReplacementAt(
        request: ImportRouteReplacementRequest,
        expectedGeneration: Int?,
        onDispatched: () -> Unit,
    ): DarkRouteReplacementExecutionResult {
        if (expectedGeneration != null && currentGeneration != null && expectedGeneration != currentGeneration) {
            generationRejectedExecutions += expectedGeneration
            return DarkRouteReplacementExecutionResult.StalePreview(DARK_IMPORT_STALE_PREVIEW_MESSAGE)
        }
        val currentLedger = ledgerId
        if (currentLedger != null && request.identity.ledgerId != currentLedger) {
            return DarkRouteReplacementExecutionResult.NotSent(DARK_IMPORT_LEDGER_CHANGED_MESSAGE)
        }
        preDispatchHook?.invoke()
        onDispatched()
        val dispatchedGeneration = currentGeneration
        val result = executeRouteReplacement(request)
        return if (result is DarkRouteReplacementExecutionResult.Completed) {
            result.copy(executionGeneration = result.executionGeneration ?: dispatchedGeneration)
        } else {
            result
        }
    }

    override suspend fun recheckRouteReplacementAt(
        retainedRequest: ImportRouteReplacementRequest,
        expectedGeneration: Int?,
    ): ImportRouteReplacementCommitResolution {
        val currentLedger = ledgerId
        if (currentLedger != null && retainedRequest.identity.ledgerId != currentLedger) {
            generationRejectedRechecks += expectedGeneration
            return ImportRouteReplacementCommitResolution.Unavailable
        }
        return recheckRouteReplacement(retainedRequest)
    }

    override fun currentTimeText(): String? = createdAt

    override suspend fun previewRouteReplacement(transactionId: TransactionId): DarkRouteReplacementPreviewResult {
        previewCalls += transactionId
        previewThrow?.let { throw it }
        return previewResult
    }

    override suspend fun loadRouteReplacementRefundCandidates(
        pageSize: Int,
        pageOffset: Int,
    ): DarkRouteReplacementRefundCandidatesResult {
        refundCalls += pageSize to pageOffset
        refundGate?.await()
        return refundPages.removeFirstOrNull() ?: DarkRouteReplacementRefundCandidatesResult.Unavailable("no page scripted")
    }

    override fun nextRouteReplacementRequestId(): String? {
        requestIdCalls += 1
        return requestIds.removeFirstOrNull()
    }

    override suspend fun executeRouteReplacement(request: ImportRouteReplacementRequest): DarkRouteReplacementExecutionResult {
        executeCalls += request
        return executeHandler(request)
    }

    override suspend fun recheckRouteReplacement(retainedRequest: ImportRouteReplacementRequest): ImportRouteReplacementCommitResolution {
        recheckCalls += retainedRequest
        return recheckHandler(retainedRequest)
    }
}

internal suspend fun darkRouteTransferController(
    gateway: DarkRouteScriptedGateway,
    previewResult: DarkRouteReplacementPreviewResult = darkRouteTransferPreviewResult(),
    busy: MutableList<Boolean> = mutableListOf(),
    replaced: MutableList<Int> = mutableListOf(),
    operationStore: DarkRouteReplacementFrozenOperationStore? = null,
): DarkRouteReplacementController {
    gateway.previewResult = previewResult
    val controller =
        DarkRouteReplacementController(
            gateway = gateway,
            onBusyChange = { busy += it },
            onReplaced = { replaced += 1 },
            operationStore = operationStore,
        )
    controller.loadPreview(darkRouteTransactionId)
    return controller
}

internal suspend fun darkRouteRefundController(
    gateway: DarkRouteScriptedGateway,
    previewResult: DarkRouteReplacementPreviewResult = darkRouteRefundPreviewResult(),
    busy: MutableList<Boolean> = mutableListOf(),
    replaced: MutableList<Int> = mutableListOf(),
): DarkRouteReplacementController {
    gateway.previewResult = previewResult
    val controller =
        DarkRouteReplacementController(
            gateway = gateway,
            onBusyChange = { busy += it },
            onReplaced = { replaced += 1 },
        )
    controller.loadPreview(darkRouteTransactionId)
    return controller
}

internal class DarkRouteFakeStatusReadPort(
    private val command: OccupiedImportCommand?,
) : ImportRouteReplacementCommitStatusReadPort {
    override fun find(
        ledgerId: LedgerId,
        requestId: ImportRequestId,
    ): OccupiedImportCommand? = command
}

internal fun darkRouteNoopStateReadPort(): LedgerCurrentStateReadPort =
    object : LedgerCurrentStateReadPort {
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

internal fun darkRouteFacadeWithRouteStatus(
    command: OccupiedImportCommand,
    facadeLedgerId: LedgerId = darkRouteLedgerId,
): P503LedgerFacade {
    val catalog = (LedgerCatalog.create(accounts = emptyList(), categories = emptyList()) as DomainResult.Success).value
    val readPort = darkRouteNoopStateReadPort()
    val resolver = ResolveManualExpenseCommitStatus(readPort)
    val commitPort =
        ConfirmedManualExpenseCommitPort { _, _, _, _, _ ->
            ConfirmedManualExpenseResult.Rejected(DomainViolation.InvalidOrdinaryExpense)
        }
    val tracker = CommitOnceInvocationTracker(commitPort)
    val executeConfirmed =
        ExecuteConfirmedManualExpense(
            tracker,
            ConfirmedManualExpenseIdSource { error("unused id source") },
            ConfirmedExpenseTransactionFactory { _, _ -> error("unused transaction factory") },
        )
    val submission = ExecuteManualExpenseSubmission(ExecuteManualExpenseSave(executeConfirmed), tracker, resolver)
    return P503LedgerFacade(
        ledgerId = facadeLedgerId,
        currency = CurrencyUnit("CNY", 2),
        catalog = catalog,
        parseAmount = ParseManualExpenseAmount(),
        baseOptionsProvider = QueryManualExpenseOptions(facadeLedgerId, catalog),
        baseQueryCurrentState = QueryLedgerCurrentState(readPort, facadeLedgerId, catalog),
        resolveCommitStatus = resolver,
        submitExpense = submission,
        requestIdSource = ManualExpenseRequestIdSource { RequestId("request-route-test") },
        ledgerClock = LedgerClock { Instant.parse(darkRouteCreatedAt) },
        baseSummarizeActivity = SummarizeLedgerActivity(catalog),
        resolveRouteReplacementCommitStatus =
            ResolveImportRouteReplacementCommitStatus(DarkRouteFakeStatusReadPort(command)),
    )
}

internal fun darkRouteScopeFor(facade: P503LedgerFacade): LedgerLeaseScope {
    val owner =
        LedgerRuntimeOwner(
            openGeneration = { facade },
            closeGraph = {},
            facadeOf = { it },
        )
    owner.startup()
    return LedgerLeaseScope(owner)
}
