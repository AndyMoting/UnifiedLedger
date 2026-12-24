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
import com.unifiedledger.application.EntryType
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
import com.unifiedledger.ui.shell.DARK_BACKUP_EXPORT_INTERRUPTED_NOTICE
import com.unifiedledger.ui.shell.DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE
import com.unifiedledger.ui.shell.DARK_RESTORE_ENTRY_DRAFT_BLOCKED_MESSAGE
import com.unifiedledger.ui.shell.DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE
import com.unifiedledger.ui.shell.DARK_RESTORE_PREFLIGHT_INTERRUPTED_NOTICE
import com.unifiedledger.ui.shell.DARK_TEMPLATE_DOWNLOAD_INTERRUPTED_NOTICE
import com.unifiedledger.ui.shell.DarkBackupRestoreController
import com.unifiedledger.ui.shell.DarkBackupRestoreGateway
import com.unifiedledger.ui.shell.DarkBackupRestoreHost
import com.unifiedledger.ui.shell.DarkImportAccountOption
import com.unifiedledger.ui.shell.DarkImportAccountSlot
import com.unifiedledger.ui.shell.DarkImportActivityState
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
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.DarkMineUnknownState
import com.unifiedledger.ui.shell.DarkReadableExportController
import com.unifiedledger.ui.shell.DarkRestoreTerminalState
import com.unifiedledger.ui.shell.DarkShellBusyState
import com.unifiedledger.ui.shell.LedgerLeaseDarkBackupRestoreGateway
import com.unifiedledger.ui.shell.LedgerLeaseDarkImportGateway
import com.unifiedledger.ui.shell.darkBackupExportInterruptedNotice
import com.unifiedledger.ui.shell.darkDecodeBatchItem
import com.unifiedledger.ui.shell.darkDecodeRestoreTerminalState
import com.unifiedledger.ui.shell.darkDecodeUnknownRequests
import com.unifiedledger.ui.shell.darkDecodeUnknownRouteRequests
import com.unifiedledger.ui.shell.darkEncodeRestoreTerminalState
import com.unifiedledger.ui.shell.darkRestorePreflightInterruptedNotice
import com.unifiedledger.ui.shell.darkRestoreTerminalMessage
import com.unifiedledger.ui.shell.darkRestoreTerminalStateFor
import com.unifiedledger.ui.shell.darkShellBusyStateFromActivity
import com.unifiedledger.ui.shell.darkShellRestoreCommitTransition
import com.unifiedledger.ui.shell.darkShellRestoreTerminal
import com.unifiedledger.ui.shell.darkShellShouldDeferExternalNavigation
import com.unifiedledger.ui.shell.darkShellShouldDrainDeferredNavigation
import com.unifiedledger.ui.shell.darkTemplateDownloadInterruptedNotice
import com.unifiedledger.ui.shell.dispatchDarkMineSystemBack
import com.unifiedledger.ui.shell.launchGuardedMineLeave
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

class DarkBackupRestoreTest {
    private fun sampleSummary(): RestorePreflightSummary =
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

    private fun sampleToken(generation: Generation = 1): RestorePreflightToken =
        RestorePreflightToken(
            handle = "preflight-token-1",
            generation = generation,
            targetLedgerId = "ledger-target",
            authenticatedArtifactSha256 = ByteArray(32) { 1 },
            migratedArtifactSha256 = null,
        )

    private class FakeBackupRestoreGateway(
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

    private class MinimalImportGateway(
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

    private fun facadeWithTemplatePorts(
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
            ConfirmedManualExpenseCommitPort { _, _, _, _ ->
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

    private val confirmHostDirectory = "/host"
    private val confirmPointerFile = "/host/active-generation"
    private val confirmSnapshotFile = "/host/backup-staging/restore-snapshot-tok"
    private val confirmMigratedFile = "/host/backup-staging/restore-migrated-tok"

    private fun confirmMainFile(generation: Int): String = "/host/ledger-generations/gen-$generation/ledger.db"

    private class ConfirmOpenHandle {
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

    private class RealConfirmFixture(
        val fileSystem: LedgerFileSystemFake,
        val owner: LedgerRuntimeOwner<Any>,
        val layout: LedgerStorageLayout,
    )

    private fun realConfirmFixture(
        validPayload: Boolean = true,
        seedStaging: Boolean = true,
        failOpens: Int = 0,
        usableSpace: Long = 1L shl 40,
    ): RealConfirmFixture {
        val fileSystem = LedgerFileSystemFake()
        fileSystem.putFile(confirmMainFile(1), sqliteLikeBytes())
        fileSystem.putFile(confirmPointerFile, "gen-1")
        val payload = if (validPayload) sqliteLikeBytes() else ByteArray(4096) { 1 }
        if (seedStaging) {
            fileSystem.putFile(confirmSnapshotFile, payload)
            fileSystem.putFile(confirmMigratedFile, payload)
        }
        fileSystem.usableSpaceBytes = usableSpace
        val handle = ConfirmOpenHandle()
        val owner =
            LedgerRuntimeOwner<Any>(
                openGeneration = { handle.open() },
                closeGraph = {},
                facadeOf = { minimalP503LedgerFacade() },
            )
        assertTrue(owner.startup() is LedgerStartupResult.Started)
        handle.failNextOpens(failOpens)
        val layout = ledgerStorageLayout(fileSystem, confirmHostDirectory)
        return RealConfirmFixture(fileSystem, owner, layout)
    }

    private fun unusedIsolatedDatabasePort(): RestoreIsolatedDatabasePort =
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

    private fun preflightUseCase(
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
            isolatedDatabase = unusedIsolatedDatabasePort(),
            crypto = noopBackupCrypto(),
            newToken = newToken,
            nowMillis = { 0L },
        )

    private fun confirmUseCase(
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

    private fun restoreHostWiring(
        owner: LedgerRuntimeOwner<*>,
        fileSystem: LedgerFileSystem,
        layout: LedgerStorageLayout,
        newToken: () -> String = { "tok" },
    ): RestoreHostWiring =
        RestoreHostWiring(
            preflight = preflightUseCase(owner, fileSystem, layout, newToken),
            confirm = confirmUseCase(owner, fileSystem, layout),
            supportedSourceVersions = setOf(1L, 31L, 32L, 33L),
            currentSchemaVersion = 34L,
        )

    private fun realConfirmGateway(
        fixture: RealConfirmFixture,
        onRestoreCommitted: () -> Unit = {},
    ): LedgerLeaseDarkBackupRestoreGateway {
        val leaseScope = LedgerLeaseScope(fixture.owner)
        leaseScope.restoreWiring = restoreHostWiring(fixture.owner, fixture.fileSystem, fixture.layout)
        return LedgerLeaseDarkBackupRestoreGateway(leaseScope, onRestoreCommitted = onRestoreCommitted)
    }

    private fun restoreToken(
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

    private fun samplePendingPage(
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

    private fun sampleCandidate(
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

    private fun sampleConfirmRequest(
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

    @Test
    fun exportLifecycleValidatesPasswordClearsOnSuccessAndPropagatesCancel() {
        runBlocking {
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            var sawCancelSignal = false
            val gateway =
                FakeBackupRestoreGateway(
                    onExport = { _, cancelRequested ->
                        started.complete(Unit)
                        release.await()
                        sawCancelSignal = cancelRequested()
                        BackupExportResult.Cancelled
                    },
                )
            val controller = DarkBackupRestoreController(gateway)

            assertFalse(controller.exportConfirmEnabled)
            controller.updateExportPassword("short")
            assertFalse(controller.exportConfirmEnabled)
            controller.updateExportPassword("12345678")
            assertTrue(controller.exportConfirmEnabled)

            val cancelJob = controller.startExport(this)
            assertNotNull(cancelJob)
            started.await()
            assertTrue(controller.isBusy)
            assertTrue(controller.exportCancelEnabled)
            controller.requestCancelExport()
            assertFalse(controller.exportCancelEnabled)
            release.complete(Unit)
            cancelJob.join()

            assertTrue(sawCancelSignal)
            assertFalse(controller.isBusy)
            assertEquals(BackupExportResult.Cancelled, controller.exportOutcome)
            assertFalse(controller.exportOutcomeIsError)
            assertEquals("12345678", controller.exportPassword)

            gateway.onExport = { _, _ -> BackupExportResult.Succeeded(containerBytes = 4096L) }
            val successJob = controller.startExport(this)
            assertNotNull(successJob)
            successJob.join()

            assertEquals("", controller.exportPassword)
            assertFalse(controller.exportOutcomeIsError)
            assertNotNull(controller.exportOutcomeText)
        }
    }

    @Test
    fun restorePreflightAndConfirmCommittedTriggersCallbackAndClearsSecrets() =
        runBlocking {
            val summary = sampleSummary()
            val token = sampleToken(generation = 1)
            var committedCalls = 0
            val gateway =
                FakeBackupRestoreGateway(
                    onPreflight = { RestorePreflightResult.PreviewReady(summary, token) },
                    onConfirm = { BackupRestoreSwitchResult.Committed(runtimeGeneration = 2) },
                )
            val controller =
                DarkBackupRestoreController(
                    gateway = gateway,
                    onRestoreCommitted = { committedCalls += 1 },
                )

            controller.updateRestorePassword("pass1234")
            assertTrue(controller.preflightConfirmEnabled)
            assertFalse(controller.switchConfirmEnabled)

            controller.startPreflight(this)!!.join()
            assertEquals(summary, controller.preview)
            assertEquals(token, controller.token)
            assertTrue(controller.previewLines.isNotEmpty())
            assertTrue(controller.switchConfirmEnabled)

            controller.updateRestorePassword("pass12345")
            assertNull(controller.preview)
            assertNull(controller.token)
            assertFalse(controller.switchConfirmEnabled)

            controller.startPreflight(this)!!.join()
            assertTrue(controller.switchConfirmEnabled)

            controller.confirmRestore(this)!!.join()
            assertEquals(1, committedCalls)
            assertNull(controller.preview)
            assertNull(controller.token)
            assertEquals("", controller.restorePassword)
            assertFalse(controller.switchOutcomeIsError)
        }

    @Test
    fun restoreNonCommittedOutcomesNeverTriggerCallbackAndHandleRecoveryRequired() {
        runBlocking {
            val summary = sampleSummary()
            val token = sampleToken(generation = 1)
            var committedCalls = 0
            val gateway =
                FakeBackupRestoreGateway(
                    onPreflight = { RestorePreflightResult.PreviewReady(summary, token) },
                    onConfirm = {
                        BackupRestoreSwitchResult.Postponed(
                            reason = BackupRestorePostponeReason.QuiesceBlocked,
                            runtime = BackupRestoreRuntimeOutcome.RestoredReady,
                            runtimeGeneration = 1,
                        )
                    },
                )
            val controller =
                DarkBackupRestoreController(
                    gateway = gateway,
                    onRestoreCommitted = { committedCalls += 1 },
                )

            controller.updateRestorePassword("pass1234")
            controller.startPreflight(this)!!.join()
            controller.confirmRestore(this)!!.join()

            assertEquals(0, committedCalls)
            assertNotNull(controller.preview)
            assertNotNull(controller.token)
            assertTrue(controller.switchOutcomeIsError)

            gateway.onConfirm = {
                BackupRestoreSwitchResult.RecoveryRequired(
                    cause = BackupRestoreRecoveryCause.RollbackReopenFailed,
                )
            }
            controller.confirmRestore(this)!!.join()

            assertEquals(0, committedCalls)
            assertNull(controller.preview)
            assertNull(controller.token)
            assertTrue(controller.switchOutcomeIsError)
            assertNotNull(controller.switchOutcomeText)
        }
    }

    @Test
    fun backAndLeaveGuardsBlockWhileBackupOrRestoreIsBusy() =
        runBlocking {
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val gateway =
                FakeBackupRestoreGateway(
                    onExport = { _, _ ->
                        started.complete(Unit)
                        release.await()
                        BackupExportResult.Failed(BackupExportFailure.TARGET_WRITE_FAILED)
                    },
                )
            val backupController = DarkBackupRestoreController(gateway)
            val mineController = DarkMineController(gateway = null)
            val exportController = DarkReadableExportController(gateway = null)

            mineController.openBackupRestore()
            assertEquals(DarkMineStep.BACKUP_RESTORE, mineController.step)

            backupController.updateExportPassword("pass1234")
            val job = backupController.startExport(this)!!
            started.await()

            var leftMine = false
            dispatchDarkMineSystemBack(
                controller = mineController,
                exportController = exportController,
                backupRestoreController = backupController,
                onBack = { leftMine = true },
            )
            assertEquals(DarkMineStep.BACKUP_RESTORE, mineController.step)
            assertFalse(leftMine)

            val guardedJob =
                launchGuardedMineLeave(
                    controller = mineController,
                    scope = this,
                    backupRestoreBusy = backupController.isBusy,
                    navigate = { leftMine = true },
                )
            assertNull(guardedJob)
            assertFalse(leftMine)

            release.complete(Unit)
            job.join()

            dispatchDarkMineSystemBack(
                controller = mineController,
                exportController = exportController,
                backupRestoreController = backupController,
                onBack = { leftMine = true },
            )
            assertEquals(DarkMineStep.ENTRY, mineController.step)
            assertFalse(leftMine)
        }

    @Test
    fun templateDownloadDefaultWiringAndControllerOutcomes() {
        val defaultGateway =
            object : DarkImportGateway {
                override fun availableFormats(): List<DarkImportFormatOption> = emptyList()

                override fun subscribePickResults(listener: ((ImportFilePickResult) -> Unit)?): () -> Unit = {}

                override fun launchFilePick(format: ImportFormatId): Boolean = false

                override suspend fun intakePickedFile(
                    format: ImportFormatId,
                    file: PickedImportFile,
                ): DarkImportIntakeResult = DarkImportIntakeResult.Unavailable("unused")

                override suspend fun loadPendingCandidates(
                    sessionInputRef: String?,
                    afterCandidateId: String?,
                ): DarkImportPendingPageResult = DarkImportPendingPageResult.Unavailable("unused")

                override suspend fun confirmCandidate(
                    candidateId: ImportCandidateId,
                    decision: DarkImportConfirmDecision,
                    existingRequest: ImportCandidateConfirmRequest?,
                ): DarkImportConfirmResult = DarkImportConfirmResult.Rejected("unused")

                override suspend fun ignoreCandidate(
                    candidateId: ImportCandidateId,
                    item: DarkImportCandidateItem,
                ): DarkImportIgnoreResult = DarkImportIgnoreResult.Failed("unused")
            }
        assertFalse(defaultGateway.templateDownloadAvailable)
        assertFalse(defaultGateway.launchTemplateDownload())

        val fakeGateway = MinimalImportGateway(templateDownloadAvailable = true, launchTemplateResult = false)
        val mineController = DarkMineController(gateway = fakeGateway)
        assertTrue(mineController.templateDownloadAvailable)

        mineController.launchTemplateDownload()
        assertEquals(1, fakeGateway.launchTemplateCount)
        assertTrue(mineController.templateDownloadIsError)
        assertNotNull(mineController.templateDownloadMessage)

        mineController.handleTemplateDownloadResult(ImportTemplateDownloadResult.Succeeded(bytes = 2048))
        assertFalse(mineController.templateDownloadIsError)
        assertTrue(mineController.templateDownloadMessage!!.contains("2048"))

        mineController.handleTemplateDownloadResult(ImportTemplateDownloadResult.Cancelled)
        assertFalse(mineController.templateDownloadIsError)
        assertNotNull(mineController.templateDownloadMessage)

        mineController.handleTemplateDownloadResult(ImportTemplateDownloadResult.WriteFailed)
        assertTrue(mineController.templateDownloadIsError)
        assertNotNull(mineController.templateDownloadMessage)
    }

    @Test
    fun ledgerLeaseImportGatewayWiresTemplatePortAndUnsubscribesCleanly() {
        var writeCalls = 0
        val channel = ImportTemplateResultChannel()
        val facade =
            facadeWithTemplatePorts(
                targetPort = ImportTemplateTargetPort { writeCalls += 1 },
                resultChannel = channel,
            )
        val owner =
            LedgerRuntimeOwner(
                openGeneration = { facade },
                closeGraph = {},
                facadeOf = { it },
            )
        assertTrue(owner.startup() is LedgerStartupResult.Started)
        val leaseScope = LedgerLeaseScope(owner)
        val gateway = LedgerLeaseDarkImportGateway(leaseScope)

        assertTrue(gateway.templateDownloadAvailable)
        assertTrue(gateway.launchTemplateDownload())
        assertEquals(1, writeCalls)

        val received = mutableListOf<ImportTemplateDownloadResult>()
        val unbind = gateway.subscribeTemplateResults { received += it }
        channel.deliver(ImportTemplateDownloadResult.Succeeded(bytes = 512))
        assertEquals(listOf<ImportTemplateDownloadResult>(ImportTemplateDownloadResult.Succeeded(bytes = 512)), received)

        unbind()
        channel.deliver(ImportTemplateDownloadResult.WriteFailed)
        assertEquals(1, received.size)
    }

    @Test
    fun ledgerLeaseBackupRestoreGatewayConfirmHoldsNoExtraLeaseAndPassesCancellationThroughRealWiring() =
        runBlocking {
            // Unwired surfaces keep their typed not-ready behavior.
            val facade = minimalP503LedgerFacade()
            val bareOwner =
                LedgerRuntimeOwner(
                    openGeneration = { facade },
                    closeGraph = {},
                    facadeOf = { it },
                )
            assertTrue(bareOwner.startup() is LedgerStartupResult.Started)
            val bareGateway = LedgerLeaseDarkBackupRestoreGateway(LedgerLeaseScope(bareOwner))
            assertFalse(bareGateway.backupAvailable)
            assertFalse(bareGateway.restoreAvailable)
            assertEquals(
                BackupExportResult.Failed(BackupExportFailure.RUNTIME_NOT_READY),
                bareGateway.exportBackup("pass1234"),
            )
            assertEquals(
                RestorePreflightResult.RuntimeNotReady,
                bareGateway.runRestorePreflight("pass1234"),
            )
            assertTrue(bareGateway.confirmRestore(sampleToken(generation = 1)) is BackupRestoreSwitchResult.Stale)
            assertEquals(0, bareOwner.inFlightLeaseCount)

            // Real confirm wiring: while confirm executes no operation lease is held by the gateway.
            val fixture = realConfirmFixture(seedStaging = false)
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val snapshotPath = confirmSnapshotFile
            val gatedFs =
                object : LedgerFileSystem by fixture.fileSystem {
                    override fun exists(path: String): Boolean {
                        if (path == snapshotPath) {
                            entered.complete(Unit)
                            runBlocking { release.await() }
                        }
                        return fixture.fileSystem.exists(path)
                    }
                }
            val layout = ledgerStorageLayout(gatedFs, confirmHostDirectory)
            val leaseScope = LedgerLeaseScope(fixture.owner)
            leaseScope.restoreWiring = restoreHostWiring(fixture.owner, gatedFs, layout)
            val gateway = LedgerLeaseDarkBackupRestoreGateway(leaseScope)
            val confirmJob = async { gateway.confirmRestore(restoreToken(generation = 1)) }
            entered.await()
            assertEquals(0, fixture.owner.inFlightLeaseCount)
            release.complete(Unit)
            val result = confirmJob.await()
            val stale = assertIs<BackupRestoreSwitchResult.Stale>(result)
            assertEquals(BackupRestoreStaleReason.StagingArtifactMissing, stale.reason)
            assertEquals(0, fixture.owner.inFlightLeaseCount)
        }

    @Test
    fun ledgerLeaseBackupRestoreGatewayRethrowsCancellationFromAllThreeRealEntries() =
        runBlocking {
            // Export entry: real BackupExportUseCase; the snapshot surface throws CancellationException.
            val exportFixture = realConfirmFixture(seedStaging = false)
            val exportScope = LedgerLeaseScope(exportFixture.owner)
            exportScope.backupExport =
                BackupExportUseCase(
                    owner = exportFixture.owner,
                    fileSystem = exportFixture.fileSystem,
                    layout = exportFixture.layout,
                    snapshotProvider = { throw CancellationException("export-cancelled") },
                    target = BackupTargetPort { error("unused") },
                    crypto = noopBackupCrypto(),
                    newToken = { "export-tok" },
                )
            val exportGateway = LedgerLeaseDarkBackupRestoreGateway(exportScope)
            val exportError =
                assertFailsWith<CancellationException> {
                    exportGateway.exportBackup("pass1234")
                }
            assertEquals("export-cancelled", exportError.message)
            assertEquals(0, exportFixture.owner.inFlightLeaseCount)

            // Preflight entry: real RestorePreflightUseCase; newToken throws after the lease is taken.
            val preflightFixture = realConfirmFixture(seedStaging = false)
            val preflightScope = LedgerLeaseScope(preflightFixture.owner)
            preflightScope.restoreWiring =
                RestoreHostWiring(
                    preflight =
                        preflightUseCase(preflightFixture.owner, preflightFixture.fileSystem, preflightFixture.layout) {
                            throw CancellationException("preflight-cancelled")
                        },
                    confirm = confirmUseCase(preflightFixture.owner, preflightFixture.fileSystem, preflightFixture.layout),
                    supportedSourceVersions = setOf(1L, 31L, 32L, 33L),
                    currentSchemaVersion = 34L,
                )
            val preflightGateway = LedgerLeaseDarkBackupRestoreGateway(preflightScope)
            val preflightError =
                assertFailsWith<CancellationException> {
                    preflightGateway.runRestorePreflight("pass1234")
                }
            assertEquals("preflight-cancelled", preflightError.message)
            assertEquals(0, preflightFixture.owner.inFlightLeaseCount)

            // Confirm entry: real ConfirmBackupRestoreUseCase; the file-system probe throws.
            val confirmFixture = realConfirmFixture(seedStaging = false)
            val cancellingFs =
                object : LedgerFileSystem by confirmFixture.fileSystem {
                    override fun exists(path: String): Boolean = throw CancellationException("confirm-cancelled")
                }
            val layout = ledgerStorageLayout(cancellingFs, confirmHostDirectory)
            val confirmScope = LedgerLeaseScope(confirmFixture.owner)
            confirmScope.restoreWiring = restoreHostWiring(confirmFixture.owner, cancellingFs, layout)
            val confirmGateway = LedgerLeaseDarkBackupRestoreGateway(confirmScope)
            val confirmError =
                assertFailsWith<CancellationException> {
                    confirmGateway.confirmRestore(restoreToken(generation = 1))
                }
            assertEquals("confirm-cancelled", confirmError.message)
            assertEquals(0, confirmFixture.owner.inFlightLeaseCount)
        }

    @Test
    fun ledgerLeaseBackupRestoreGatewayCallbackCountsAndTerminalOutcomesWithRealWiring() =
        runBlocking {
            // Committed: callback fires exactly once and the new generation stays available.
            var committedCalls = 0
            val committedFixture = realConfirmFixture()
            val committedGateway = realConfirmGateway(committedFixture) { committedCalls += 1 }
            assertIs<BackupRestoreSwitchResult.Committed>(
                committedGateway.confirmRestore(restoreToken(generation = 1)),
            )
            assertEquals(1, committedCalls)
            assertTrue(committedGateway.restoreAvailable)

            // RolledBack: reopen after publish fails, rollback restores the old generation; no callback.
            var rolledBackCalls = 0
            val rolledBackFixture = realConfirmFixture(failOpens = 1)
            val rolledBackGateway = realConfirmGateway(rolledBackFixture) { rolledBackCalls += 1 }
            assertIs<BackupRestoreSwitchResult.RolledBack>(
                rolledBackGateway.confirmRestore(restoreToken(generation = 1)),
            )
            assertEquals(0, rolledBackCalls)
            assertTrue(rolledBackGateway.restoreAvailable)

            // Stale: missing staging artifact leaves the owner and the callback untouched.
            var staleCalls = 0
            val staleFixture = realConfirmFixture(seedStaging = false)
            val staleGateway = realConfirmGateway(staleFixture) { staleCalls += 1 }
            val stale = assertIs<BackupRestoreSwitchResult.Stale>(staleGateway.confirmRestore(restoreToken(generation = 1)))
            assertEquals(BackupRestoreStaleReason.StagingArtifactMissing, stale.reason)
            assertEquals(0, staleCalls)

            // AbortedBeforePublish with a restored runtime: insufficient space aborts before publish.
            var abortedCalls = 0
            val abortedFixture = realConfirmFixture(usableSpace = 1L)
            val abortedGateway = realConfirmGateway(abortedFixture) { abortedCalls += 1 }
            val aborted =
                assertIs<BackupRestoreSwitchResult.AbortedBeforePublish>(
                    abortedGateway.confirmRestore(restoreToken(generation = 1)),
                )
            assertEquals(BackupRestoreRuntimeOutcome.RestoredReady, aborted.runtime)
            assertEquals(0, abortedCalls)

            // RecoveryRequired: both the switch reopen and the rollback reopen fail; the owner
            // loses its facade, but the gateway still lands the terminal result unguarded.
            var recoveryCalls = 0
            val recoveryFixture = realConfirmFixture(failOpens = 2)
            val recoveryGateway = realConfirmGateway(recoveryFixture) { recoveryCalls += 1 }
            val recovery =
                assertIs<BackupRestoreSwitchResult.RecoveryRequired>(
                    recoveryGateway.confirmRestore(restoreToken(generation = 1)),
                )
            assertEquals(BackupRestoreRecoveryCause.RollbackReopenFailed, recovery.cause)
            assertEquals(0, recoveryCalls)
            assertFalse(recoveryGateway.restoreAvailable)
            assertEquals(
                DarkRestoreTerminalState.RecoveryRequired(BackupRestoreRecoveryCause.RollbackReopenFailed),
                darkRestoreTerminalStateFor(recovery),
            )

            // FailClosed: a staging-gate abort whose restoration reopen also fails lands unguarded
            // with no active generation; the host must show the restart prompt.
            var failClosedCalls = 0
            val failClosedFixture = realConfirmFixture(validPayload = false, failOpens = 1)
            val failClosedGateway = realConfirmGateway(failClosedFixture) { failClosedCalls += 1 }
            val failClosed =
                assertIs<BackupRestoreSwitchResult.AbortedBeforePublish>(
                    failClosedGateway.confirmRestore(restoreToken(generation = 1)),
                )
            assertEquals(BackupRestoreAbortReason.StagingFailed, failClosed.reason)
            assertEquals(BackupRestoreRuntimeOutcome.FailClosed, failClosed.runtime)
            assertNull(failClosed.landingGeneration)
            assertEquals(0, failClosedCalls)
            assertFalse(failClosedGateway.restoreAvailable)
            assertEquals(DarkRestoreTerminalState.FailClosed, darkRestoreTerminalStateFor(failClosed))
        }

    @Test
    fun nonCommittedSwitchOutcomesNeverFireRestoreCommittedCallback() =
        runBlocking {
            val summary = sampleSummary()
            val token = sampleToken(generation = 1)
            val outcomes =
                listOf(
                    BackupRestoreSwitchResult.RolledBack(runtimeGeneration = 2),
                    BackupRestoreSwitchResult.Stale(
                        reason = BackupRestoreStaleReason.GenerationSuperseded,
                        runtime = BackupRestoreRuntimeOutcome.RestoredReady,
                        runtimeGeneration = 1,
                    ),
                    BackupRestoreSwitchResult.AbortedBeforePublish(
                        reason = BackupRestoreAbortReason.InsufficientDiskSpace,
                        runtime = BackupRestoreRuntimeOutcome.RestoredReady,
                        runtimeGeneration = 1,
                    ),
                    BackupRestoreSwitchResult.Postponed(
                        reason = BackupRestorePostponeReason.QuiesceBlocked,
                        runtime = BackupRestoreRuntimeOutcome.RestoredReady,
                        runtimeGeneration = 1,
                    ),
                )
            outcomes.forEach { outcome ->
                var committedCalls = 0
                val gateway =
                    FakeBackupRestoreGateway(
                        onPreflight = { RestorePreflightResult.PreviewReady(summary, token) },
                        onConfirm = { outcome },
                    )
                val controller = DarkBackupRestoreController(gateway, onRestoreCommitted = { committedCalls += 1 })
                controller.updateRestorePassword("pass1234")
                controller.startPreflight(this)!!.join()
                controller.confirmRestore(this)!!.join()
                assertEquals(0, committedCalls)
                assertEquals(outcome, controller.switchOutcome)
            }
        }

    @Test
    fun recoveryRequiredAndFailClosedStayVisibleWithoutFacadeAndBlockBackOrBusinessNavigation() =
        runBlocking {
            val summary = sampleSummary()
            val token = sampleToken(generation = 1)
            val terminalCases =
                listOf<Pair<() -> BackupRestoreSwitchResult, DarkRestoreTerminalState>>(
                    {
                        BackupRestoreSwitchResult.RecoveryRequired(BackupRestoreRecoveryCause.RollbackReopenFailed)
                    } to DarkRestoreTerminalState.RecoveryRequired(BackupRestoreRecoveryCause.RollbackReopenFailed),
                    {
                        BackupRestoreSwitchResult.AbortedBeforePublish(
                            reason = BackupRestoreAbortReason.StagingFailed,
                            runtime = BackupRestoreRuntimeOutcome.FailClosed,
                            runtimeGeneration = null,
                        )
                    } to DarkRestoreTerminalState.FailClosed,
                )
            terminalCases.forEach { (resultProvider, expectedTerminal) ->
                val gateway =
                    FakeBackupRestoreGateway(
                        onPreflight = { RestorePreflightResult.PreviewReady(summary, token) },
                    )
                gateway.onConfirm = {
                    gateway.restoreAvailable = false
                    resultProvider()
                }
                val terminals = mutableListOf<DarkRestoreTerminalState>()
                val controller =
                    DarkBackupRestoreController(
                        gateway = gateway,
                        onRestoreTerminal = { terminals += it },
                    )
                controller.updateRestorePassword("pass1234")
                controller.startPreflight(this)!!.join()
                controller.confirmRestore(this)!!.join()

                assertEquals(listOf(expectedTerminal), terminals)
                assertFalse(controller.restoreAvailable)
                assertNotNull(controller.switchOutcomeText)
                assertTrue(controller.switchOutcomeIsError)
                assertTrue(controller.isTerminal)
                assertEquals(expectedTerminal, controller.restoreTerminal)
                assertTrue(controller.goBack())
                assertFalse(controller.switchConfirmEnabled)
                assertTrue(darkRestoreTerminalMessage(expectedTerminal).isNotBlank())
                if (expectedTerminal == DarkRestoreTerminalState.FailClosed) {
                    assertTrue(darkRestoreTerminalMessage(expectedTerminal).contains("重新启动"))
                }
                assertEquals(
                    expectedTerminal,
                    darkDecodeRestoreTerminalState(darkEncodeRestoreTerminalState(expectedTerminal)),
                )

                val mineController = DarkMineController(gateway = null)
                mineController.openBackupRestore()
                var leftMine = false
                dispatchDarkMineSystemBack(
                    controller = mineController,
                    exportController = DarkReadableExportController(gateway = null),
                    backupRestoreController = controller,
                    onBack = { leftMine = true },
                )
                assertEquals(DarkMineStep.BACKUP_RESTORE, mineController.step)
                assertFalse(leftMine)

                val guardedLeave =
                    launchGuardedMineLeave(
                        controller = mineController,
                        scope = this,
                        restoreTerminalActive = controller.isTerminal,
                        navigate = { leftMine = true },
                    )
                assertNull(guardedLeave)
                assertFalse(leftMine)

                val pendingRequest = ExternalNavigationRequest.OpenCurrentMonth
                assertFalse(
                    darkShellShouldDrainDeferredNavigation(
                        DarkShellBusyState(),
                        pendingRequest,
                        restoreTerminalActive = true,
                    ),
                )
                assertTrue(
                    darkShellShouldDeferExternalNavigation(
                        pendingRequest,
                        DarkShellBusyState(),
                        restoreTerminalActive = true,
                    ),
                )
            }
        }

    @Test
    fun restoreConfirmHostSurvivesRecreationAndBlocksDuplicateStarts() =
        runBlocking {
            val summary = sampleSummary()
            val token = sampleToken(generation = 1)
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val gateway =
                FakeBackupRestoreGateway(
                    onPreflight = { RestorePreflightResult.PreviewReady(summary, token) },
                    onConfirm = {
                        started.complete(Unit)
                        release.await()
                        BackupRestoreSwitchResult.Committed(runtimeGeneration = 2)
                    },
                )
            val hostJob = SupervisorJob()
            val host = DarkBackupRestoreHost(CoroutineScope(hostJob + Dispatchers.Default))
            var committedCalls = 0
            val first =
                DarkBackupRestoreController(
                    gateway = gateway,
                    onRestoreCommitted = { committedCalls += 1 },
                    host = host,
                )
            first.updateRestorePassword("pass1234")
            first.startPreflight(this)!!.join()
            val job = first.confirmRestore(this)
            assertNotNull(job)
            started.await()
            assertTrue(first.confirmRunning)
            assertTrue(first.isBusy)

            // A fresh composition (Activity recreation) shares the same host and cannot restart the
            // unsettled confirm, either through the controller or directly on the host.
            val recreated =
                DarkBackupRestoreController(
                    gateway = gateway,
                    onRestoreCommitted = { committedCalls += 1 },
                    host = host,
                )
            assertTrue(recreated.confirmRunning)
            assertTrue(recreated.isBusy)
            assertNull(host.startConfirm(token) { BackupRestoreSwitchResult.Committed(runtimeGeneration = 2) })

            release.complete(Unit)
            job!!.join()
            recreated.syncWithHost()
            assertEquals(1, committedCalls)
            assertTrue(recreated.switchOutcome is BackupRestoreSwitchResult.Committed)
            assertNull(recreated.restoreTerminal)
            assertFalse(recreated.confirmRunning)

            // The outcome is consumed once; a second sync cannot re-fire the committed callback.
            recreated.syncWithHost()
            assertEquals(1, committedCalls)
            host.clear()
            hostJob.cancel()
        }

    @Test
    fun restoreConfirmHostRetainsTerminalAndFailureOutcomesAcrossRecreation() =
        runBlocking {
            val summary = sampleSummary()
            val token = sampleToken(generation = 1)
            val terminalCases =
                listOf<Pair<BackupRestoreSwitchResult, DarkRestoreTerminalState>>(
                    BackupRestoreSwitchResult.RecoveryRequired(BackupRestoreRecoveryCause.RollbackReopenFailed) to
                        DarkRestoreTerminalState.RecoveryRequired(BackupRestoreRecoveryCause.RollbackReopenFailed),
                    BackupRestoreSwitchResult.AbortedBeforePublish(
                        reason = BackupRestoreAbortReason.StagingFailed,
                        runtime = BackupRestoreRuntimeOutcome.FailClosed,
                        runtimeGeneration = null,
                    ) to DarkRestoreTerminalState.FailClosed,
                )
            terminalCases.forEach { (outcome, expectedTerminal) ->
                val hostJob = SupervisorJob()
                val host = DarkBackupRestoreHost(CoroutineScope(hostJob + Dispatchers.Default))
                val gateway =
                    FakeBackupRestoreGateway(
                        onPreflight = { RestorePreflightResult.PreviewReady(summary, token) },
                        onConfirm = { outcome },
                    )
                val first = DarkBackupRestoreController(gateway = gateway, host = host)
                first.updateRestorePassword("pass1234")
                first.startPreflight(this)!!.join()
                first.confirmRestore(this)!!.join()

                val terminals = mutableListOf<DarkRestoreTerminalState>()
                val recreated =
                    DarkBackupRestoreController(
                        gateway = gateway,
                        onRestoreTerminal = { terminals += it },
                        host = host,
                    )
                // N-01: the recreated controller sees the host-pinned terminal state immediately.
                assertTrue(recreated.isTerminal)
                assertEquals(expectedTerminal, recreated.restoreTerminal)
                recreated.syncWithHost()
                assertEquals(listOf(expectedTerminal), terminals)
                assertTrue(recreated.isTerminal)
                assertNotNull(recreated.switchOutcomeText)
                hostJob.cancel()
            }

            val failedHostJob = SupervisorJob()
            val failedHost = DarkBackupRestoreHost(CoroutineScope(failedHostJob + Dispatchers.Default))
            val failingGateway =
                FakeBackupRestoreGateway(
                    onPreflight = { RestorePreflightResult.PreviewReady(summary, token) },
                    onConfirm = { throw IllegalStateException("confirm failed") },
                )
            val failedFirst = DarkBackupRestoreController(gateway = failingGateway, host = failedHost)
            failedFirst.updateRestorePassword("pass1234")
            failedFirst.startPreflight(this)!!.join()
            failedFirst.confirmRestore(this)!!.join()
            val failedRecreated = DarkBackupRestoreController(gateway = failingGateway, host = failedHost)
            failedRecreated.syncWithHost()
            assertNotNull(failedRecreated.switchOutcomeText)
            assertTrue(failedRecreated.switchOutcomeIsError)
            assertNull(failedRecreated.switchOutcome)
            assertFalse(failedRecreated.isTerminal)
            failedHostJob.cancel()
        }

    @Test
    fun consumedTerminalStateSurvivesWithoutSavedStateAndStillBlocksBusinessReturn() =
        runBlocking {
            val summary = sampleSummary()
            val token = sampleToken(generation = 1)
            val terminalCases =
                listOf<Pair<BackupRestoreSwitchResult, DarkRestoreTerminalState>>(
                    BackupRestoreSwitchResult.RecoveryRequired(BackupRestoreRecoveryCause.RollbackReopenFailed) to
                        DarkRestoreTerminalState.RecoveryRequired(BackupRestoreRecoveryCause.RollbackReopenFailed),
                    BackupRestoreSwitchResult.AbortedBeforePublish(
                        reason = BackupRestoreAbortReason.StagingFailed,
                        runtime = BackupRestoreRuntimeOutcome.FailClosed,
                        runtimeGeneration = null,
                    ) to DarkRestoreTerminalState.FailClosed,
                )
            terminalCases.forEach { (outcome, expectedTerminal) ->
                val hostJob = SupervisorJob()
                val host = DarkBackupRestoreHost(CoroutineScope(hostJob + Dispatchers.Default))
                val gateway =
                    FakeBackupRestoreGateway(
                        onPreflight = { RestorePreflightResult.PreviewReady(summary, token) },
                        onConfirm = { outcome },
                    )
                val oldController = DarkBackupRestoreController(gateway = gateway, host = host)
                oldController.updateRestorePassword("pass1234")
                oldController.startPreflight(this)!!.join()
                oldController.confirmRestore(this)!!.join()
                oldController.syncWithHost()
                assertTrue(oldController.isTerminal)
                assertEquals(expectedTerminal, oldController.restoreTerminal)
                assertEquals(expectedTerminal, host.terminalState)
                assertNull(host.confirmOutcome)

                // A fresh controller/shell bound to the same host without saved state stays terminal.
                val recreated = DarkBackupRestoreController(gateway = gateway, host = host)
                recreated.syncWithHost()
                assertTrue(recreated.isTerminal)
                assertEquals(expectedTerminal, recreated.restoreTerminal)
                assertEquals(expectedTerminal, darkShellRestoreTerminal(host.terminalState, savedEncoded = null))
                assertTrue(recreated.goBack())

                val mineController = DarkMineController(gateway = null)
                mineController.openBackupRestore()
                var leftMine = false
                dispatchDarkMineSystemBack(
                    controller = mineController,
                    exportController = DarkReadableExportController(gateway = null),
                    backupRestoreController = recreated,
                    onBack = { leftMine = true },
                )
                assertEquals(DarkMineStep.BACKUP_RESTORE, mineController.step)
                assertFalse(leftMine)
                val guardedLeave =
                    launchGuardedMineLeave(
                        controller = mineController,
                        scope = this,
                        restoreTerminalActive = recreated.isTerminal,
                        navigate = { leftMine = true },
                    )
                assertNull(guardedLeave)
                assertFalse(leftMine)
                val request = ExternalNavigationRequest.OpenCurrentMonth
                assertFalse(
                    darkShellShouldDrainDeferredNavigation(
                        DarkShellBusyState(),
                        request,
                        restoreTerminalActive = recreated.isTerminal,
                    ),
                )
                assertTrue(
                    darkShellShouldDeferExternalNavigation(
                        request,
                        DarkShellBusyState(),
                        restoreTerminalActive = recreated.isTerminal,
                    ),
                )
                hostJob.cancel()
            }
        }

    @Test
    fun closingBackupRestoreClearsSecretsAndPreflightButPreservesTerminalAndRunningConfirm() =
        runBlocking {
            val summary = sampleSummary()
            val token = sampleToken(generation = 1)
            val gateway =
                FakeBackupRestoreGateway(
                    onPreflight = { RestorePreflightResult.PreviewReady(summary, token) },
                )
            val controller = DarkBackupRestoreController(gateway)
            val mineController = DarkMineController(gateway = null)
            mineController.openBackupRestore()
            controller.updateExportPassword("pass1234")
            controller.updateRestorePassword("pass1234")
            controller.startPreflight(this)!!.join()
            assertNotNull(controller.preview)
            assertNotNull(controller.token)
            assertTrue(controller.switchConfirmEnabled)

            var leftMine = false
            dispatchDarkMineSystemBack(
                controller = mineController,
                exportController = DarkReadableExportController(gateway = null),
                backupRestoreController = controller,
                onBack = { leftMine = true },
            )
            assertEquals(DarkMineStep.ENTRY, mineController.step)
            assertFalse(leftMine)
            assertEquals("", controller.exportPassword)
            assertEquals("", controller.restorePassword)
            assertNull(controller.preview)
            assertNull(controller.token)
            assertNull(controller.preflightOutcome)
            assertNull(controller.exportOutcome)
            assertNull(controller.switchOutcome)
            assertFalse(controller.switchConfirmEnabled)
            assertFalse(controller.preflightConfirmEnabled)

            // An already-triggered terminal outcome is never cleared by closing the sub-page.
            val terminalGateway =
                FakeBackupRestoreGateway(
                    onPreflight = { RestorePreflightResult.PreviewReady(summary, token) },
                    onConfirm = {
                        BackupRestoreSwitchResult.RecoveryRequired(BackupRestoreRecoveryCause.RollbackReopenFailed)
                    },
                )
            val terminalController = DarkBackupRestoreController(terminalGateway)
            terminalController.updateRestorePassword("pass1234")
            terminalController.startPreflight(this)!!.join()
            terminalController.confirmRestore(this)!!.join()
            assertTrue(terminalController.isTerminal)
            terminalController.clearOnClose()
            assertTrue(terminalController.isTerminal)
            assertNotNull(terminalController.switchOutcome)

            // An in-flight confirm task is never cancelled or released by closing the sub-page.
            val confirmStarted = CompletableDeferred<Unit>()
            val confirmRelease = CompletableDeferred<Unit>()
            val runningGateway =
                FakeBackupRestoreGateway(
                    onPreflight = { RestorePreflightResult.PreviewReady(summary, token) },
                    onConfirm = {
                        confirmStarted.complete(Unit)
                        confirmRelease.await()
                        BackupRestoreSwitchResult.Postponed(
                            reason = BackupRestorePostponeReason.QuiesceBlocked,
                            runtime = BackupRestoreRuntimeOutcome.RestoredReady,
                            runtimeGeneration = 1,
                        )
                    },
                )
            val runningController = DarkBackupRestoreController(runningGateway)
            runningController.updateRestorePassword("pass1234")
            runningController.startPreflight(this)!!.join()
            val confirmJob = runningController.confirmRestore(this)!!
            confirmStarted.await()
            assertTrue(runningController.confirmRunning)
            runningController.clearOnClose()
            assertTrue(runningController.confirmRunning)
            confirmRelease.complete(Unit)
            confirmJob.join()
            assertFalse(runningController.confirmRunning)
        }

    @Test
    fun sameCandidateIdOldDraftCandidateAndUnknownDoNotSurviveLedgerGenerationSwitch() =
        runBlocking {
            val candidateId = ImportCandidateId("cand-same")
            val oldCategory = CategoryId("cat-old")
            val newCategory = CategoryId("cat-new")
            val oldItem = sampleCandidate(candidateId, oldCategory)
            val gateway =
                MinimalImportGateway(
                    availableFormatList =
                        listOf(DarkImportFormatOption(ImportFormatId("wechat-xlsx"), "微信账单（XLSX）", available = true)),
                    pendingPage = samplePendingPage(oldItem),
                )
            val oldController = DarkMineController(gateway)
            oldController.loadPending()
            assertEquals(oldCategory, oldController.decisionFor(candidateId).categoryId)
            oldController.selectCategory(candidateId, CategoryId("cat-edited"))
            assertTrue(oldController.hasUnsavedDraftChanges)
            oldController.applyHoistedUnknownState(
                DarkMineUnknownState(
                    unknownRequests = mapOf(candidateId to sampleConfirmRequest(candidateId, categoryId = CategoryId("cat-edited"))),
                    unknownRouteRequests = mapOf(candidateId to ImportRequestId("route-old")),
                ),
            )
            assertTrue(oldController.hasUnknownCommitState)
            assertTrue(oldController.hasUnknownFor(candidateId))

            // An old-generation coroutine is still in flight when the restore commit switches generation.
            gateway.pendingLoadStarted = CompletableDeferred()
            gateway.pendingLoadGate = CompletableDeferred()
            val staleJob = launch { oldController.loadPending() }
            gateway.pendingLoadStarted!!.await()
            val oldGate = gateway.pendingLoadGate!!
            gateway.pendingLoadStarted = null
            gateway.pendingLoadGate = null

            val transition =
                darkShellRestoreCommitTransition(
                    dataVersion = 7,
                    ledgerGenerationKey = 3,
                    shellBusyState =
                        DarkShellBusyState(
                            importInProgress = true,
                            importUnsavedDrafts = true,
                            importUnknownPending = true,
                            backupExportRunning = true,
                            restorePreflightRunning = true,
                            restoreConfirmRunning = true,
                            categoryManagementBusy = true,
                            templateDownloadRunning = true,
                        ),
                )
            assertEquals(8, transition.dataVersion)
            assertEquals(4, transition.ledgerGenerationKey)
            assertFalse(transition.shellBusyState.isBusy)
            assertEquals("", transition.hoistedUnknownRequestsEncoded)
            assertEquals("", transition.hoistedUnknownRouteRequestsEncoded)
            assertEquals("", transition.hoistedBatchUnknownItemEncoded)
            assertEquals("", transition.hoistedBatchConfirmedAt)

            // key(ledgerGenerationKey) recreates the controller for the new generation.
            gateway.pendingPage = samplePendingPage(sampleCandidate(candidateId, newCategory))
            val newController = DarkMineController(gateway)
            newController.applyHoistedUnknownState(
                DarkMineUnknownState(
                    unknownRequests = darkDecodeUnknownRequests(transition.hoistedUnknownRequestsEncoded),
                    unknownRouteRequests = darkDecodeUnknownRouteRequests(transition.hoistedUnknownRouteRequestsEncoded),
                    batchUnknownItem = darkDecodeBatchItem(transition.hoistedBatchUnknownItemEncoded),
                    batchConfirmedAt = transition.hoistedBatchConfirmedAt.takeIf { it.isNotBlank() },
                ),
            )
            newController.loadPending()
            assertEquals(newCategory, newController.decisionFor(candidateId).categoryId)
            assertFalse(newController.hasUnsavedDraftChanges)
            assertFalse(newController.hasUnknownCommitState)
            assertFalse(newController.hasUnknownFor(candidateId))

            oldGate.complete(Unit)
            staleJob.join()
            // The old controller's late result never pollutes the new generation controller.
            assertEquals(newCategory, newController.decisionFor(candidateId).categoryId)
            assertFalse(newController.hasUnsavedDraftChanges)
            assertFalse(newController.hasUnknownFor(candidateId))
            assertFalse(newController.hasUnknownCommitState)
        }

    @Test
    fun restoreEntryIsGuardedWhileDraftSubmitOrUnknownIsPending() =
        runBlocking {
            val candidateId = ImportCandidateId("cand-guard")
            val item = sampleCandidate(candidateId)
            val gateway =
                MinimalImportGateway(
                    availableFormatList =
                        listOf(DarkImportFormatOption(ImportFormatId("wechat-xlsx"), "微信账单（XLSX）", available = true)),
                    pendingPage = samplePendingPage(item),
                )

            val draftController = DarkMineController(gateway)
            draftController.loadPending()
            draftController.selectCategory(candidateId, CategoryId("cat-edited"))
            assertFalse(draftController.openBackupRestore())
            assertEquals(DarkMineStep.ENTRY, draftController.step)
            assertEquals(DARK_RESTORE_ENTRY_DRAFT_BLOCKED_MESSAGE, draftController.importMessage)

            val unknownController = DarkMineController(gateway = null)
            unknownController.applyHoistedUnknownState(
                DarkMineUnknownState(
                    unknownRequests = mapOf(candidateId to sampleConfirmRequest(candidateId)),
                ),
            )
            assertFalse(unknownController.openBackupRestore())
            assertEquals(DarkMineStep.ENTRY, unknownController.step)
            assertEquals(DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE, unknownController.importMessage)

            val busyGateway =
                MinimalImportGateway(
                    availableFormatList =
                        listOf(DarkImportFormatOption(ImportFormatId("wechat-xlsx"), "微信账单（XLSX）", available = true)),
                    pendingPage = samplePendingPage(item),
                )
            busyGateway.confirmStarted = CompletableDeferred()
            busyGateway.confirmGate = CompletableDeferred()
            val busyController = DarkMineController(busyGateway)
            busyController.loadPending()
            val confirmJob = launch { busyController.confirmCandidate(item) }
            busyGateway.confirmStarted!!.await()
            assertTrue(busyController.isFormalCommitHandoffActive)
            assertFalse(busyController.openBackupRestore())
            assertEquals(DarkMineStep.ENTRY, busyController.step)
            assertEquals(DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE, busyController.importMessage)
            busyGateway.confirmGate!!.complete(Unit)
            confirmJob.join()

            // The backup controller also refuses preflight/confirm behind the same guard.
            val summary = sampleSummary()
            val token = sampleToken(generation = 1)
            val backupGateway =
                FakeBackupRestoreGateway(
                    onPreflight = { RestorePreflightResult.PreviewReady(summary, token) },
                )
            val guardedBackupController =
                DarkBackupRestoreController(
                    gateway = backupGateway,
                    restoreGuard = { DARK_RESTORE_ENTRY_DRAFT_BLOCKED_MESSAGE },
                )
            guardedBackupController.updateRestorePassword("pass1234")
            assertNull(guardedBackupController.startPreflight(this))
            assertEquals(DARK_RESTORE_ENTRY_DRAFT_BLOCKED_MESSAGE, guardedBackupController.guardMessage)
        }

    @Test
    fun templateDownloadSingleFlightReleasesOnEveryOutcomeAndReportsInterruption() {
        val gateway = MinimalImportGateway(templateDownloadAvailable = true, launchTemplateResult = true)
        val controller = DarkMineController(gateway = gateway)
        controller.launchTemplateDownload()
        assertTrue(controller.templateDownloadRunning)
        assertEquals(1, gateway.launchTemplateCount)

        controller.launchTemplateDownload()
        assertEquals(1, gateway.launchTemplateCount)

        var leftMine = false
        dispatchDarkMineSystemBack(
            controller = controller,
            exportController = DarkReadableExportController(gateway = null),
            onBack = { leftMine = true },
        )
        assertFalse(leftMine)

        controller.handleTemplateDownloadResult(ImportTemplateDownloadResult.Succeeded(bytes = 1024))
        assertFalse(controller.templateDownloadRunning)
        assertFalse(controller.templateDownloadIsError)
        assertNotNull(controller.templateDownloadMessage)

        controller.launchTemplateDownload()
        assertEquals(2, gateway.launchTemplateCount)
        controller.handleTemplateDownloadResult(ImportTemplateDownloadResult.Cancelled)
        assertFalse(controller.templateDownloadRunning)

        controller.launchTemplateDownload()
        assertEquals(3, gateway.launchTemplateCount)
        controller.handleTemplateDownloadResult(ImportTemplateDownloadResult.WriteFailed)
        assertFalse(controller.templateDownloadRunning)
        assertTrue(controller.templateDownloadIsError)

        assertEquals(DARK_TEMPLATE_DOWNLOAD_INTERRUPTED_NOTICE, darkTemplateDownloadInterruptedNotice(true, false))
        assertNull(darkTemplateDownloadInterruptedNotice(true, true))
        assertNull(darkTemplateDownloadInterruptedNotice(false, false))
        controller.noteTemplateDownloadInterrupted()
        assertFalse(controller.templateDownloadRunning)
        assertEquals(DARK_TEMPLATE_DOWNLOAD_INTERRUPTED_NOTICE, controller.templateDownloadMessage)
    }

    @Test
    fun synchronousTemplateCallbackBeforeLaunchReturnDoesNotLockTheController() {
        val outcomes =
            listOf(
                ImportTemplateDownloadResult.Cancelled to false,
                ImportTemplateDownloadResult.Succeeded(bytes = 2048) to false,
                ImportTemplateDownloadResult.WriteFailed to true,
            )
        outcomes.forEach { (result, expectedError) ->
            val gateway =
                MinimalImportGateway(
                    templateDownloadAvailable = true,
                    launchTemplateResult = true,
                )
            gateway.templateResultOnLaunch = result
            val controller = DarkMineController(gateway)
            gateway.templateListener = controller::handleTemplateDownloadResult

            controller.launchTemplateDownload()
            assertEquals(1, gateway.launchTemplateCount)
            assertFalse(controller.templateDownloadRunning)
            assertEquals(expectedError, controller.templateDownloadIsError)

            var leftMine = false
            dispatchDarkMineSystemBack(
                controller = controller,
                exportController = DarkReadableExportController(gateway = null),
                onBack = { leftMine = true },
            )
            assertTrue(leftMine)

            controller.launchTemplateDownload()
            assertEquals(2, gateway.launchTemplateCount)
            assertFalse(controller.templateDownloadRunning)
        }
    }

    @Test
    fun restoredNonSensitiveOperationMarkersProduceInterruptionNotices() {
        assertEquals(DARK_BACKUP_EXPORT_INTERRUPTED_NOTICE, darkBackupExportInterruptedNotice(true, false))
        assertNull(darkBackupExportInterruptedNotice(true, true))
        assertNull(darkBackupExportInterruptedNotice(false, false))

        assertEquals(DARK_RESTORE_PREFLIGHT_INTERRUPTED_NOTICE, darkRestorePreflightInterruptedNotice(true, false))
        assertNull(darkRestorePreflightInterruptedNotice(true, true))
        assertNull(darkRestorePreflightInterruptedNotice(false, false))

        assertEquals(DARK_TEMPLATE_DOWNLOAD_INTERRUPTED_NOTICE, darkTemplateDownloadInterruptedNotice(true, false))
        assertNull(darkTemplateDownloadInterruptedNotice(false, false))

        val controller = DarkBackupRestoreController(gateway = null)
        controller.noteInterruptedOperation(DARK_BACKUP_EXPORT_INTERRUPTED_NOTICE)
        assertEquals(DARK_BACKUP_EXPORT_INTERRUPTED_NOTICE, controller.interruptionNotice)
        controller.clearOnClose()
        assertNull(controller.interruptionNotice)
    }

    @Test
    fun externalNavigationDefersDuringBackupRestoreCategoryAndTemplateWork() {
        val request = ExternalNavigationRequest.OpenNewEntry(EntryType.INCOME)
        assertTrue(darkShellShouldDeferExternalNavigation(request, DarkShellBusyState(backupExportRunning = true)))
        assertTrue(darkShellShouldDeferExternalNavigation(request, DarkShellBusyState(restorePreflightRunning = true)))
        assertTrue(darkShellShouldDeferExternalNavigation(request, DarkShellBusyState(restoreConfirmRunning = true)))
        assertTrue(darkShellShouldDeferExternalNavigation(request, DarkShellBusyState(categoryManagementBusy = true)))
        assertTrue(darkShellShouldDeferExternalNavigation(request, DarkShellBusyState(templateDownloadRunning = true)))

        val mapped =
            darkShellBusyStateFromActivity(
                current = DarkShellBusyState(exportRunning = true),
                activity =
                    DarkImportActivityState(
                        inProgress = true,
                        hasUnsavedDrafts = true,
                        hasUnknownRequests = true,
                        backupExportRunning = true,
                        restorePreflightRunning = true,
                        restoreConfirmRunning = true,
                        categoryManagementBusy = true,
                        templateDownloadRunning = true,
                    ),
            )
        assertTrue(mapped.importInProgress)
        assertTrue(mapped.importUnsavedDrafts)
        assertTrue(mapped.importUnknownPending)
        assertTrue(mapped.exportRunning)
        assertTrue(mapped.backupExportRunning)
        assertTrue(mapped.restorePreflightRunning)
        assertTrue(mapped.restoreConfirmRunning)
        assertTrue(mapped.categoryManagementBusy)
        assertTrue(mapped.templateDownloadRunning)
        assertTrue(mapped.isBusy)
        assertFalse(darkShellShouldDrainDeferredNavigation(mapped, request))
        assertFalse(darkShellShouldDrainDeferredNavigation(DarkShellBusyState(), request, restoreTerminalActive = true))
    }
}
