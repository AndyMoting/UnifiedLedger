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
import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportReadableFields
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.LedgerCurrentStateReadPort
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
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.DomainViolation
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.shell.DarkBackupRestoreGateway
import com.unifiedledger.ui.shell.DarkImportAccountOption
import com.unifiedledger.ui.shell.DarkImportAccountSlot
import com.unifiedledger.ui.shell.DarkImportCandidateItem
import com.unifiedledger.ui.shell.DarkImportCandidateStatus
import com.unifiedledger.ui.shell.DarkImportCategoryOption
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkImportConfirmResult
import com.unifiedledger.ui.shell.DarkImportFormatOption
import com.unifiedledger.ui.shell.DarkImportGateway
import com.unifiedledger.ui.shell.DarkImportIgnoreResult
import com.unifiedledger.ui.shell.DarkImportIntakeResult
import com.unifiedledger.ui.shell.DarkImportPendingPageResult
import com.unifiedledger.ui.shell.LedgerLeaseDarkBackupRestoreGateway
import kotlinx.coroutines.CompletableDeferred
import kotlin.test.assertTrue
import kotlin.time.Clock

internal fun darkBackupSampleSummary(): RestorePreflightSummary =
    RestorePreflightSummary(
        containerFormatVersion = 2,
        containerSize = 2048L,
        sourceSchemaVersion = 34L,
        migratedSchemaVersion = 34L,
        sourceLedgerId = "ledger-source",
        targetLedgerId = "ledger-target",
        authenticatedArtifactSha256Hex = "a".repeat(64),
        integrityOk = true,
        foreignKeyOk = true,
        domainOk = true,
        ledgerIdentityCount = 1,
        formalTableCount = 12,
        postingImbalanceCount = 0,
        accountsCount = 4,
        categoriesCount = 10,
        transactionsCount = 42,
        preflightEpochMillis = 1_700_000_000_000L,
    )

internal fun darkBackupSampleToken(generation: Generation = 1): RestorePreflightToken =
    RestorePreflightToken(
        handle = "preflight-token-1",
        generation = generation,
        targetLedgerId = "ledger-target",
        authenticatedArtifactSha256 = ByteArray(32) { 1 },
        migratedArtifactSha256 = null,
    )

internal class DarkBackupFakeRestoreGateway(
    override var backupAvailable: Boolean = true,
    override var restoreAvailable: Boolean = true,
    var onExport: suspend (String, () -> Boolean) -> BackupExportResult = { _, _ ->
        BackupExportResult.Succeeded(containerBytes = 1024L)
    },
    var onPreflight: suspend (String) -> RestorePreflightResult = {
        RestorePreflightResult.Cancelled
    },
    var onConfirm: suspend (RestorePreflightToken) -> BackupRestoreSwitchResult = {
        BackupRestoreSwitchResult.Committed(runtimeGeneration = 2)
    },
) : DarkBackupRestoreGateway {
    override suspend fun exportBackup(
        password: String,
        cancelRequested: () -> Boolean,
    ): BackupExportResult = onExport(password, cancelRequested)

    override suspend fun runRestorePreflight(password: String): RestorePreflightResult = onPreflight(password)

    override suspend fun confirmRestore(token: RestorePreflightToken): BackupRestoreSwitchResult = onConfirm(token)
}

internal class DarkBackupMinimalImportGateway(
    override val templateDownloadAvailable: Boolean = false,
    var launchTemplateResult: Boolean = true,
    var availableFormatList: List<DarkImportFormatOption> = emptyList(),
    var pendingPage: DarkImportPendingPageResult = DarkImportPendingPageResult.Unavailable("unused"),
) : DarkImportGateway {
    var launchTemplateCount: Int = 0
    var templateListener: ((ImportTemplateDownloadResult) -> Unit)? = null
    var templateResultOnLaunch: ImportTemplateDownloadResult? = null
    var pendingLoadStarted: CompletableDeferred<Unit>? = null
    var pendingLoadGate: CompletableDeferred<Unit>? = null
    var confirmStarted: CompletableDeferred<Unit>? = null
    var confirmGate: CompletableDeferred<Unit>? = null
    var confirmResult: DarkImportConfirmResult = DarkImportConfirmResult.Rejected("unused")

    override fun availableFormats(): List<DarkImportFormatOption> = availableFormatList

    override fun subscribePickResults(listener: ((ImportFilePickResult) -> Unit)?): () -> Unit = {}

    override fun launchFilePick(format: ImportFormatId): Boolean = false

    override suspend fun intakePickedFile(
        format: ImportFormatId,
        file: PickedImportFile,
    ): DarkImportIntakeResult = DarkImportIntakeResult.Unavailable("unused")

    override suspend fun loadPendingCandidates(
        sessionInputRef: String?,
        afterCandidateId: String?,
    ): DarkImportPendingPageResult {
        val page = pendingPage
        pendingLoadStarted?.complete(Unit)
        pendingLoadGate?.await()
        return page
    }

    override suspend fun confirmCandidate(
        candidateId: ImportCandidateId,
        decision: DarkImportConfirmDecision,
        existingRequest: ImportCandidateConfirmRequest?,
    ): DarkImportConfirmResult {
        confirmStarted?.complete(Unit)
        confirmGate?.await()
        return confirmResult
    }

    override suspend fun ignoreCandidate(
        candidateId: ImportCandidateId,
        item: DarkImportCandidateItem,
    ): DarkImportIgnoreResult = DarkImportIgnoreResult.Failed("unused")

    override fun launchTemplateDownload(): Boolean {
        launchTemplateCount += 1
        templateResultOnLaunch?.let { result -> templateListener?.invoke(result) }
        return launchTemplateResult
    }

    override fun subscribeTemplateResults(listener: (ImportTemplateDownloadResult) -> Unit): () -> Unit {
        templateListener = listener
        return { templateListener = null }
    }
}

internal fun darkBackupFacadeWithTemplatePorts(
    targetPort: ImportTemplateTargetPort?,
    resultChannel: ImportTemplateResultChannel?,
): P503LedgerFacade {
    val ledgerId = LedgerId("ledger-template-test")
    val currency = CurrencyUnit("CNY", 2)
    val catalog =
        (LedgerCatalog.create(accounts = emptyList(), categories = emptyList()) as DomainResult.Success).value
    val readPort =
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
    val resolver = ResolveManualExpenseCommitStatus(readPort)
    val commitPort =
        ConfirmedManualExpenseCommitPort { _, _, _, _, _ ->
            ConfirmedManualExpenseResult.Rejected(DomainViolation.InvalidOrdinaryExpense)
        }
    val tracker = CommitOnceInvocationTracker(commitPort)
    val idSource = ConfirmedManualExpenseIdSource { error("unused") }
    val transactionFactory = ConfirmedExpenseTransactionFactory { _, _ -> error("unused") }
    val executeConfirmed = ExecuteConfirmedManualExpense(tracker, idSource, transactionFactory)
    val executeSave = ExecuteManualExpenseSave(executeConfirmed)
    val submission = ExecuteManualExpenseSubmission(executeSave, tracker, resolver)

    return P503LedgerFacade(
        ledgerId = ledgerId,
        currency = currency,
        catalog = catalog,
        parseAmount = ParseManualExpenseAmount(),
        baseOptionsProvider = QueryManualExpenseOptions(ledgerId, catalog),
        baseQueryCurrentState = QueryLedgerCurrentState(readPort, ledgerId, catalog),
        resolveCommitStatus = resolver,
        submitExpense = submission,
        requestIdSource = ManualExpenseRequestIdSource { RequestId("req-template-test") },
        ledgerClock = LedgerClock { Clock.System.now() },
        baseSummarizeActivity = SummarizeLedgerActivity(catalog),
        importTemplateTargetPort = targetPort,
        importTemplateResultChannel = resultChannel,
    )
}

internal val darkBackupConfirmHostDirectory = "/host"
internal val darkBackupConfirmPointerFile = "/host/active-generation"
internal val darkBackupConfirmSnapshotFile = "/host/backup-staging/restore-snapshot-tok"
internal val darkBackupConfirmMigratedFile = "/host/backup-staging/restore-migrated-tok"

internal fun darkBackupConfirmMainFile(generation: Int): String = "/host/ledger-generations/gen-$generation/ledger.db"

internal class DarkBackupConfirmOpenHandle {
    private var failOpensRemaining = 0

    fun failNextOpens(count: Int) {
        failOpensRemaining = count
    }

    fun open(): Any {
        if (failOpensRemaining > 0) {
            failOpensRemaining -= 1
            throw IllegalStateException("injected open failure")
        }
        return Any()
    }
}

internal class DarkBackupRealConfirmFixture(
    val fileSystem: LedgerFileSystemFake,
    val owner: LedgerRuntimeOwner<Any>,
    val layout: LedgerStorageLayout,
)

internal fun darkBackupRealConfirmFixture(
    validPayload: Boolean = true,
    seedStaging: Boolean = true,
    failOpens: Int = 0,
    usableSpace: Long = 1L shl 40,
): DarkBackupRealConfirmFixture {
    val fileSystem = LedgerFileSystemFake()
    fileSystem.putFile(darkBackupConfirmMainFile(1), sqliteLikeBytes())
    fileSystem.putFile(darkBackupConfirmPointerFile, "gen-1")
    val payload = if (validPayload) sqliteLikeBytes() else ByteArray(4096) { 1 }
    if (seedStaging) {
        fileSystem.putFile(darkBackupConfirmSnapshotFile, payload)
        fileSystem.putFile(darkBackupConfirmMigratedFile, payload)
    }
    fileSystem.usableSpaceBytes = usableSpace
    val handle = DarkBackupConfirmOpenHandle()
    val owner =
        LedgerRuntimeOwner<Any>(
            openGeneration = { handle.open() },
            closeGraph = {},
            facadeOf = { minimalP503LedgerFacade() },
        )
    assertTrue(owner.startup() is LedgerStartupResult.Started)
    handle.failNextOpens(failOpens)
    val layout = ledgerStorageLayout(fileSystem, darkBackupConfirmHostDirectory)
    return DarkBackupRealConfirmFixture(fileSystem, owner, layout)
}

internal fun darkBackupUnusedIsolatedDatabasePort(): RestoreIsolatedDatabasePort =
    object : RestoreIsolatedDatabasePort {
        override fun readAuthoritativeUserVersion(snapshotPath: String): Long = error("unused")

        override fun readObservedLedgerIdentities(snapshotPath: String): List<String> = error("unused")

        override fun migrateStrictly(
            snapshotPath: String,
            fromVersion: Long,
            supportedVersions: Set<Long>,
        ): RestoreMigrationOutcome = error("unused")

        override fun validate(snapshotPath: String): RestoreValidationFacts = error("unused")

        override fun integrityCheckOk(snapshotPath: String): Boolean = error("unused")

        override fun readOwnerCounts(snapshotPath: String): RestoreOwnerCounts = error("unused")
    }

internal fun darkBackupPreflightUseCase(
    owner: LedgerRuntimeOwner<*>,
    fileSystem: LedgerFileSystem,
    layout: LedgerStorageLayout,
    newToken: () -> String = { "tok" },
): RestorePreflightUseCase =
    RestorePreflightUseCase(
        owner = owner,
        fileSystem = fileSystem,
        layout = layout,
        source = BackupSourcePort { error("unused") },
        isolatedDatabase = darkBackupUnusedIsolatedDatabasePort(),
        crypto = noopBackupCrypto(),
        newToken = newToken,
        nowMillis = { 0L },
    )

internal fun darkBackupConfirmUseCase(
    owner: LedgerRuntimeOwner<*>,
    fileSystem: LedgerFileSystem,
    layout: LedgerStorageLayout,
): ConfirmBackupRestoreUseCase =
    ConfirmBackupRestoreUseCase(
        owner = owner,
        fileSystem = fileSystem,
        layout = layout,
        crypto = noopBackupCrypto(),
        targetLedgerId = "ledger-local-test",
        reDrainAttempts = 2,
        reopenRetryPauseMillis = 10L,
    )

internal fun darkBackupRestoreHostWiring(
    owner: LedgerRuntimeOwner<*>,
    fileSystem: LedgerFileSystem,
    layout: LedgerStorageLayout,
    newToken: () -> String = { "tok" },
): RestoreHostWiring =
    RestoreHostWiring(
        preflight = darkBackupPreflightUseCase(owner, fileSystem, layout, newToken),
        confirm = darkBackupConfirmUseCase(owner, fileSystem, layout),
        supportedSourceVersions = setOf(1L, 31L, 32L, 33L),
        currentSchemaVersion = 34L,
    )

internal fun darkBackupRealConfirmGateway(
    fixture: DarkBackupRealConfirmFixture,
    onRestoreCommitted: () -> Unit = {},
): LedgerLeaseDarkBackupRestoreGateway {
    val leaseScope = LedgerLeaseScope(fixture.owner)
    leaseScope.restoreWiring =
        darkBackupRestoreHostWiring(fixture.owner, fixture.fileSystem, fixture.layout)
    return LedgerLeaseDarkBackupRestoreGateway(leaseScope, onRestoreCommitted = onRestoreCommitted)
}

internal fun darkBackupRestoreToken(
    handle: String = "tok",
    generation: Generation = 1,
    targetLedgerId: String = "ledger-local-test",
    snapshotDigest: ByteArray = ByteArray(32),
    migratedDigest: ByteArray? = ByteArray(32),
): RestorePreflightToken =
    RestorePreflightToken(
        handle = handle,
        generation = generation,
        targetLedgerId = targetLedgerId,
        authenticatedArtifactSha256 = snapshotDigest,
        migratedArtifactSha256 = migratedDigest,
    )

internal fun darkBackupSamplePendingPage(
    item: DarkImportCandidateItem,
): DarkImportPendingPageResult.Loaded =
    DarkImportPendingPageResult.Loaded(
        items = listOf(item),
        accounts =
            listOf(
                DarkImportAccountOption(AccountId("acc-cash"), "现金", AccountKind.ASSET, currencyPrecision = 2),
            ),
        expenseCategories = listOf(DarkImportCategoryOption(CategoryId("cat-old"), "餐饮"), DarkImportCategoryOption(CategoryId("cat-new"), "交通")),
        incomeCategories = listOf(DarkImportCategoryOption(CategoryId("cat-income"), "工资")),
        nextAfterCandidateId = null,
    )

internal fun darkBackupSampleCandidate(
    candidateId: ImportCandidateId = ImportCandidateId("cand-same"),
    categoryId: CategoryId = CategoryId("cat-old"),
    fundingAccountId: AccountId = AccountId("acc-cash"),
): DarkImportCandidateItem {
    val row =
        ImportReviewRow(
            candidateId = candidateId,
            candidateKind = "ordinary_flow",
            sourceInputRef = "session-1",
            amountMinor = 3580L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = "2026-12-16T02:00:00Z",
            directionToken = "out",
            statusToken = "pending_confirmation",
            fundingState = ImportFundingState.SETTLED,
            completeness = ImportCompleteness.VALID_COMPLETE,
            contentHash = "sha256:${candidateId.value}",
            candidateStatus = "pending_confirmation",
            requiresConfirmation = true,
            confidence = "high",
            duplicateStatus = null,
            paymentProfileVariant = null,
            paymentProfileAssetLegKindToken = null,
            paymentProfileCreditLegKindToken = null,
            sessionFormatId = "wechat-xlsx",
            sessionDefaultSelected = true,
            sessionSelectedOverride = null,
            sessionRecordOrdinal = 1,
            fundingRuleId = null,
            readableFields = ImportReadableFields(counterpartyText = "测试商户", itemText = "测试项目", remarkText = ""),
        )
    return DarkImportCandidateItem(
        candidateId = candidateId,
        row = row,
        summaryText = "测试商户",
        amountText = "35.80 CNY",
        timeText = "2026-12-16 10:00",
        directionLabel = "支出",
        candidateKindLabel = "普通收支",
        status = DarkImportCandidateStatus.CONFIRMABLE,
        statusLabel = "可确认",
        statusHint = null,
        duplicateStatus = null,
        duplicateStatusLabel = null,
        sourceInputRef = "session-1",
        sessionRecordOrdinal = 1,
        usesIncomeCategory = false,
        needsCategory = true,
        accountSlots = listOf(DarkImportAccountSlot.FUNDING),
        routeSequence = null,
        defaultDecision = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = fundingAccountId),
        selectable = true,
        needsRoutePreAppend = false,
        baseDefaultDecision = null,
    )
}

internal fun darkBackupSampleConfirmRequest(
    candidateId: ImportCandidateId,
    requestId: String = "req-unknown",
    categoryId: CategoryId = CategoryId("cat-old"),
): ImportCandidateConfirmRequest =
    ImportCandidateConfirmRequest(
        identity = ImportRequestIdentity(LedgerId("ledger-test"), ImportRequestId(requestId)),
        candidateId = candidateId,
        expectedContentHash = "sha256:${candidateId.value}",
        explicitConfirmedAt = "2026-12-16T00:00:00Z",
        decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(categoryId = categoryId, fundingAccountId = AccountId("acc-cash")),
        routeSequence = null,
        displayNote = null,
    )
