package com.unifiedledger.android

import android.app.Activity
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.unifiedledger.application.BindReconciliationEvidence
import com.unifiedledger.application.BudgetMonthConfigReader
import com.unifiedledger.application.CATALOG_MANAGED_CURRENCY
import com.unifiedledger.application.CatalogAdmissionExpenseTransactionFactory
import com.unifiedledger.application.CatalogAdmissionIncomeTransactionFactory
import com.unifiedledger.application.CatalogAdmissionTransferTransactionFactory
import com.unifiedledger.application.CatalogBootstrapFailedException
import com.unifiedledger.application.CatalogConsumerSession
import com.unifiedledger.application.CommitOnceInvocationTracker
import com.unifiedledger.application.CommitOnceInvocationTrackerIncome
import com.unifiedledger.application.CommitOnceInvocationTrackerLending
import com.unifiedledger.application.CommitOnceInvocationTrackerTransfer
import com.unifiedledger.application.ConfirmImportCandidate
import com.unifiedledger.application.ConfirmReconciliationLink
import com.unifiedledger.application.ConfirmationId
import com.unifiedledger.application.ConfirmedExpenseTransactionFactory
import com.unifiedledger.application.ConfirmedIncomeTransactionFactory
import com.unifiedledger.application.ConfirmedLendingTransactionFactory
import com.unifiedledger.application.ConfirmedManualExpenseCommit
import com.unifiedledger.application.ConfirmedManualIncomeCommit
import com.unifiedledger.application.ConfirmedTransferTransactionFactory
import com.unifiedledger.application.CountImportDuplicateCandidatesForSession
import com.unifiedledger.application.CounterpartyCommands
import com.unifiedledger.application.CreditFlowFormalFactory
import com.unifiedledger.application.DEFAULT_EXPENSE_LEAF_ID
import com.unifiedledger.application.DEFAULT_MANAGEABLE_ACCOUNT_ID
import com.unifiedledger.application.EnsureImportFallbackCategory
import com.unifiedledger.application.ExecuteCatalogCommand
import com.unifiedledger.application.ExecuteConfirmedManualExpense
import com.unifiedledger.application.ExecuteConfirmedManualIncome
import com.unifiedledger.application.ExecuteConfirmedManualLending
import com.unifiedledger.application.ExecuteConfirmedManualTransfer
import com.unifiedledger.application.ExecuteCorrectTransactionVersion
import com.unifiedledger.application.ExecuteCreateCounterparty
import com.unifiedledger.application.ExecuteImportIntake
import com.unifiedledger.application.ExecuteImportSessionUndo
import com.unifiedledger.application.ExecuteLendingSubmission
import com.unifiedledger.application.ExecuteManualEntrySubmission
import com.unifiedledger.application.ExecuteManualExpenseSave
import com.unifiedledger.application.ExecuteManualExpenseSubmission
import com.unifiedledger.application.ExecuteManualIncomeSave
import com.unifiedledger.application.ExecuteManualIncomeSubmission
import com.unifiedledger.application.ExecuteManualLendingSave
import com.unifiedledger.application.ExecuteManualLendingSubmission
import com.unifiedledger.application.ExecuteManualTransferSave
import com.unifiedledger.application.ExecuteManualTransferSubmission
import com.unifiedledger.application.ExecuteRenameCounterparty
import com.unifiedledger.application.ExecuteRestoreTransaction
import com.unifiedledger.application.ExecuteSetCounterpartyActive
import com.unifiedledger.application.ExecuteTagMerchantCommand
import com.unifiedledger.application.ExecuteVoidTransaction
import com.unifiedledger.application.ImportContentFingerprint
import com.unifiedledger.application.ImportDuplicateReviewId
import com.unifiedledger.application.ImportIntakeSessionIdentity
import com.unifiedledger.application.ImportPlatformKind
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportSessionUndoIdSource
import com.unifiedledger.application.ImportSessionUndoVoidIds
import com.unifiedledger.application.ImportStatusHistoryId
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.ManualLendingTransactionFactory
import com.unifiedledger.application.ManualRefundCandidatesReadPort
import com.unifiedledger.application.ManualTransferTransactionFactory
import com.unifiedledger.application.MixedPaymentFlowFormalFactory
import com.unifiedledger.application.OrdinaryFlowFormalFactory
import com.unifiedledger.application.P408EvidenceProjectionPort
import com.unifiedledger.application.P801AccountReconciliationReadPort
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.ParseManualExpenseOccurredAt
import com.unifiedledger.application.PreviewImportSessionUndo
import com.unifiedledger.application.ProposeReconciliationCandidates
import com.unifiedledger.application.QueryBudgetMonth
import com.unifiedledger.application.QueryCatalogSnapshot
import com.unifiedledger.application.QueryImportCandidateDetail
import com.unifiedledger.application.QueryImportDuplicateReviews
import com.unifiedledger.application.QueryImportDuplicateReviewsForSession
import com.unifiedledger.application.QueryImportDuplicateReviewsForSessionMemberPage
import com.unifiedledger.application.QueryImportDuplicateReviewsForSessionPage
import com.unifiedledger.application.QueryImportReviewRows
import com.unifiedledger.application.QueryMerchantMonthlyAccumulation
import com.unifiedledger.application.QuerySearchPage
import com.unifiedledger.application.QueryTagMerchantFilterPage
import com.unifiedledger.application.QueryWidgetMonthlySnapshot
import com.unifiedledger.application.RefundReceiptFormalFactory
import com.unifiedledger.application.ReplaceConfirmedImportRoute
import com.unifiedledger.application.ReplaceImportCandidateRoute
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.ResolveImportRouteReplacementCommitStatus
import com.unifiedledger.application.ResolveManualExpenseCommitStatus
import com.unifiedledger.application.ResolveManualIncomeCommitStatus
import com.unifiedledger.application.ResolveManualLendingCommitStatus
import com.unifiedledger.application.ResolveManualRefundReceiptCommitStatus
import com.unifiedledger.application.ResolveManualTransferCommitStatus
import com.unifiedledger.application.ResolveTransactionCorrectionCommitStatus
import com.unifiedledger.application.ResolveTransactionVoidCommitStatus
import com.unifiedledger.application.ReviewImportDuplicateCandidate
import com.unifiedledger.application.SaveBudgetConfiguration
import com.unifiedledger.application.SubmitManualRefundReceipt
import com.unifiedledger.application.TransferFlowFormalFactory
import com.unifiedledger.application.UpdateTransactionAnnotation
import com.unifiedledger.application.UuidV7AnnotationRequestIdSource
import com.unifiedledger.application.UuidV7BudgetIdSource
import com.unifiedledger.application.UuidV7BudgetRequestIdSource
import com.unifiedledger.application.UuidV7CatalogEntityIdSource
import com.unifiedledger.application.UuidV7CatalogItemIdSource
import com.unifiedledger.application.UuidV7CatalogManagementRequestIdSource
import com.unifiedledger.application.UuidV7ConfirmedManualExpenseIdSource
import com.unifiedledger.application.UuidV7ConfirmedManualIncomeIdSource
import com.unifiedledger.application.UuidV7ConfirmedManualLendingIdSource
import com.unifiedledger.application.UuidV7ConfirmedManualTransferIdSource
import com.unifiedledger.application.UuidV7CounterpartyIdSource
import com.unifiedledger.application.UuidV7Generator
import com.unifiedledger.application.UuidV7ImportIntakeIdSource
import com.unifiedledger.application.UuidV7ImportRouteReplacementIdSource
import com.unifiedledger.application.UuidV7ManualExpenseRequestIdSource
import com.unifiedledger.application.UuidV7ManualIncomeRequestIdSource
import com.unifiedledger.application.UuidV7ManualLendingRequestIdSource
import com.unifiedledger.application.UuidV7ManualRefundReceiptIdSource
import com.unifiedledger.application.UuidV7ManualTransferRequestIdSource
import com.unifiedledger.application.UuidV7P801ReconciliationIdSource
import com.unifiedledger.application.UuidV7TagMerchantRequestIdSource
import com.unifiedledger.application.UuidV7TransactionCorrectionIdSource
import com.unifiedledger.application.UuidV7TransactionVoidFactIdSource
import com.unifiedledger.application.backup.BackupCryptoPrimitives
import com.unifiedledger.application.backup.JvmBackupCryptoPrimitives
import com.unifiedledger.application.budgetMonthConfigKey
import com.unifiedledger.application.export.readable.ReadableExportCancellation
import com.unifiedledger.application.export.readable.ReadableLedgerExport
import com.unifiedledger.application.export.readable.ReadableLedgerExportProgressListener
import com.unifiedledger.application.import.JvmImportFileIntake
import com.unifiedledger.data.AndroidLedgerDatabaseHandle
import com.unifiedledger.data.CatalogBootstrapResult
import com.unifiedledger.data.SqlDelightCreationEntryBatchReader
import com.unifiedledger.data.SqlDelightEffectiveRefunds
import com.unifiedledger.data.SqlDelightEvidenceProjectionStore
import com.unifiedledger.data.SqlDelightImportDecisionDraftStore
import com.unifiedledger.data.SqlDelightImportMappingStore
import com.unifiedledger.data.SqlDelightImportPreviewStore
import com.unifiedledger.data.SqlDelightImportReviewReadAdapter
import com.unifiedledger.data.SqlDelightImportRouteReplacementCommitStatusAdapter
import com.unifiedledger.data.SqlDelightImportRouteReplacementPreviewAdapter
import com.unifiedledger.data.SqlDelightImportRouteStore
import com.unifiedledger.data.SqlDelightImportSessionItemStore
import com.unifiedledger.data.SqlDelightImportSessionSelectionStore
import com.unifiedledger.data.SqlDelightImportSessionUndoStore
import com.unifiedledger.data.SqlDelightLedgerCurrentStateReadAdapter
import com.unifiedledger.data.SqlDelightManualRefundCandidatesReadAdapter
import com.unifiedledger.data.SqlDelightManualRefundReceiptStore
import com.unifiedledger.data.SqlDelightMonthlyContributionReadAdapter
import com.unifiedledger.data.SqlDelightP408ReconciliationStore
import com.unifiedledger.data.SqlDelightP801AccountReconciliationReadAdapter
import com.unifiedledger.data.SqlDelightSearchReadAdapter
import com.unifiedledger.data.SqlDelightTagMerchantFilterReadAdapter
import com.unifiedledger.data.createAndroidLedgerDatabase
import com.unifiedledger.data.currentSupportedSchemaVersion
import com.unifiedledger.data.defaultCatalogSeed
import com.unifiedledger.data.sessionUndoRefundDependencyReader
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AssetPaidOrdinaryExpenseCommand
import com.unifiedledger.domain.AssetReceivedOrdinaryIncomeCommand
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.DomainViolation
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionTimes
import com.unifiedledger.domain.createAssetPaidOrdinaryExpense
import com.unifiedledger.domain.createAssetReceivedOrdinaryIncome
import com.unifiedledger.ui.BackupExportUseCase
import com.unifiedledger.ui.BackupSnapshotPort
import com.unifiedledger.ui.BackupSourcePort
import com.unifiedledger.ui.BackupTargetPort
import com.unifiedledger.ui.CloseResult
import com.unifiedledger.ui.ConfirmBackupRestoreUseCase
import com.unifiedledger.ui.GenerationSelection
import com.unifiedledger.ui.ImportConfirmUseCaseSet
import com.unifiedledger.ui.ImportDuplicateReviewIds
import com.unifiedledger.ui.ImportFilePickResultChannel
import com.unifiedledger.ui.ImportTemplateResultChannel
import com.unifiedledger.ui.LedgerFileSystem
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.LedgerOpenTarget
import com.unifiedledger.ui.LedgerRuntimeOwner
import com.unifiedledger.ui.LedgerRuntimeOwnerLeasePort
import com.unifiedledger.ui.LedgerStartupResult
import com.unifiedledger.ui.LedgerStorageFailure
import com.unifiedledger.ui.LedgerStorageLayout
import com.unifiedledger.ui.LedgerStorageRejectedException
import com.unifiedledger.ui.LocalAppVersion
import com.unifiedledger.ui.P503App
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.P503StartupScreen
import com.unifiedledger.ui.P503StartupState
import com.unifiedledger.ui.PointerMissingRecoveryProbe
import com.unifiedledger.ui.PointerMissingRecoveryState
import com.unifiedledger.ui.PointerMissingRecoveryUseCase
import com.unifiedledger.ui.PointerRecoveryAdoptionResult
import com.unifiedledger.ui.PointerRecoveryDiscardResult
import com.unifiedledger.ui.ReadableExportFactoryBinding
import com.unifiedledger.ui.ReadableExportGraphFactory
import com.unifiedledger.ui.RestoreHostWiring
import com.unifiedledger.ui.RestoreIsolatedDatabasePort
import com.unifiedledger.ui.RestorePreflightUseCase
import com.unifiedledger.ui.ShareImportSourcePort
import com.unifiedledger.ui.UiPresentationProfile
import com.unifiedledger.ui.UuidV7ImportCommitIdSource
import com.unifiedledger.ui.WidgetInvalidationObserver
import com.unifiedledger.ui.importCreditRefundOriginalExpenseProvider
import com.unifiedledger.ui.isUsableSqliteMainFile
import com.unifiedledger.ui.ledgerStorageLayout
import com.unifiedledger.ui.openExplicitGeneration
import com.unifiedledger.ui.openGenerationForSelection
import com.unifiedledger.ui.openStableStorageLedger
import com.unifiedledger.ui.theme.LocalUiDesignFamily
import com.unifiedledger.ui.theme.UiDesignFamily
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.SecureRandom
import kotlin.time.Clock

/**
 * Android composition root (P5-03 spec sections 8/10.2). Uses the application-private
 * `ledger.db` through the existing AndroidSqliteDriver handle pattern, assembles the same
 * object graph as the desktop root (only the driver and random source differ) and calls the
 * shared [P503App]. Startup is fail-closed: only Retry and Exit are offered on failure.
 *
 * D-374 sections 3.2/3.6: this root is the one Android place that selects the HIG design family. The
 * appearance port, the resolved appearance mode and the persisted glass level are published one level
 * ABOVE (the Activity), so the pre-Ready startup screen and this surface read ONE appearance state.
 */
@Composable
fun app() {
    // D-203 startup trace: composition-root assembly window begins (the launcher registrations below).
    StartupTrace.emit("compositionRoot.begin")
    val context = LocalContext.current
    val activity = context as? Activity
    // P7-09 09.0 (spec section 6.3; D-225 Q19 P1): the runtime owner is now PROCESS-scoped. The
    // composition no longer constructs a controller of its own; it resolves the ONE holder owned by
    // UnifiedLedgerApplication and reads the same controller every non-composition entry reaches
    // (spec section 6.3: at most one owner/active graph per process; no buildLedgerGraph). The
    // holder is absent only when the process runs without the Application subclass (a plain unit
    // test); the composition then fails closed rather than constructing a second owner.
    val holder = ledgerProcessHolderFor(context)
    // P7-04.A (D-146 R-Q08-1): the SAF launchers must be registered in composition before the
    // activity is RESUMED; they stay Activity-scoped, while the owner they feed is process-scoped.
    // The holder's launch slot decouples the two: the composition re-points the launchers here on
    // every composition (so an Activity recreation re-points them), and the process-scoped ports
    // read them at launch time.
    val importSafLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            holder?.safSlot?.deliverOpenDocumentResult?.invoke(uri)
        }
    // P7-06 06.B (D-177; spec section 3.5 phase 2): the SAF CreateDocument launcher for the backup
    // export target, registered in composition like the import picker.
    val backupSaveLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            holder?.safSlot?.deliverCreateDocumentResult?.invoke(uri)
        }
    // P8-04 i1 (D-11): the SAF CreateDocument launcher for the import template save, registered
    // in composition like the backup-export launcher (same contract, XLSX MIME).
    val templateSaveLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) { uri ->
            holder?.safSlot?.deliverTemplateCreateDocumentResult?.invoke(uri)
        }
    // P8-05 批 b (D-331 spec D-E12): the SAF CreateDocument launcher for the readable-export
    // target, registered in composition like the backup-export and template launchers — its OWN
    // launcher, so the three CreateDocument flows never consume each other's results.
    val readableExportSaveLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) { uri ->
            holder?.safSlot?.deliverReadableExportCreateDocumentResult?.invoke(uri)
        }
    // P7-06 06.D (D-182; spec section 6, P2-7): the SAF OpenDocument launcher for the restore
    // SOURCE, registered in composition like the import/export launchers.
    val restoreSourceLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            holder?.safSlot?.deliverRestoreSourceResult?.invoke(uri)
        }
    // Point the process-scoped holder's slot at THIS composition's launchers. Re-pointed on every
    // composition so an Activity recreation cannot leave a stale launcher behind.
    DisposableEffect(holder, importSafLauncher, backupSaveLauncher, templateSaveLauncher, readableExportSaveLauncher, restoreSourceLauncher) {
        val slot = holder?.safSlot
        if (slot != null) {
            slot.launchOpenDocument = importSafLauncher::launch
            slot.launchCreateDocument = backupSaveLauncher::launch
            slot.launchTemplateCreateDocument = templateSaveLauncher::launch
            slot.launchReadableExportCreateDocument = readableExportSaveLauncher::launch
            slot.launchRestoreSource = restoreSourceLauncher::launch
        }
        onDispose {
            // Deliberately does NOT clear the slot: the launchers themselves are disposed with the
            // composition, and clearing here would race a recreation that re-points them.
        }
    }
    // D-203 startup trace: composition root assembled (launchers registered).
    StartupTrace.emit("compositionRoot.controllerCreated")
    // Start the process's ONE controller at most once for the whole process (idempotent across
    // re-compositions, Activity recreations and any non-composition entry).
    LaunchedEffect(holder) {
        holder?.ensureStarted()
    }

    val controller = holder?.controller
    val facade = controller?.ledger
    // D-S5f-1 (spec §10.7): the ONE application-version fact this process publishes. `PackageManager`
    // is the only honest source here — the repository has no `BuildConfig` field and this slice adds no
    // Gradle configuration. Read once per composition identity and fail closed to `null` on a missing
    // package or an empty name, so the about page renders NO version section rather than a placeholder.
    val appVersion: String? =
        remember(context) {
            runCatching {
                context.packageManager
                    .getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
                    .versionName
            }.getOrNull()?.takeIf { it.isNotBlank() }
        }
    // Enforced edge-to-edge draws content behind the status bar; a root-level statusBarsPadding
    // keeps every screen's top controls reachable without touching the shared UI (D-128).
    Box(Modifier.fillMaxSize().statusBarsPadding()) {
        when {
            controller != null && controller.state == P503StartupState.Ready && facade != null ->
                // D-S5f-1 (spec §10.7): publish the version fact this process read from
                // `PackageManager`. The about page is the one consumer, and `null` (a missing package
                // or a blank name) renders no version section rather than a placeholder.
                CompositionLocalProvider(LocalAppVersion provides appVersion) {
                    P503App(
                        facade,
                        onExit = { activity?.finish() },
                        backHandler = { enabled, onBack ->
                            val modalBackDispatcher = com.unifiedledger.ui.LocalHigModalBackDispatcher.current
                            BackHandler(enabled || modalBackDispatcher.hasHandlers, onBack)
                        },
                        // P7-09 09.0 (spec sections 2.1/2.2; D-225 Q19): the process-scoped
                        // inbound-navigation channel, so the shared host subscribes and routes the
                        // neutral requests the Activity's share intake delivers.
                        externalNavigationChannel = holder?.externalNavigationChannel,
                        // P7-09 09.A delivery order (spec section 2.2; ACC-D-SHARE-01): this Activity is
                        // the host the channel may deliver to. A second instance in the same process
                        // binds its own token, and the previous instance is refused until it resumes.
                        inboundHostToken = activity,
                        // P7-09 09.C (spec section 6.4; D-225 Q20): the first refresh leg — a confirmed
                        // formal write/restore invalidates every widget. The composition reports the
                        // determinate landing through this platform-neutral observer and the
                        // process-scoped holder fans it out to the widgets (the same holder the receiver
                        // reads through, spec section 6.3). A null holder leaves the no-op default.
                        widgetInvalidation =
                            WidgetInvalidationObserver { holder?.invalidateAllWidgets() },
                        // D-369 A: Android opts into the new presentation contract explicitly; the
                        // shared default remains LEGACY so the desktop root and every test keep their
                        // existing output.
                        uiPresentationProfile = ANDROID_UI_PRESENTATION_PROFILE,
                        // D-374 section 3.2: Android is the one composition that renders the HIG visual
                        // family; the shared default stays P8 so the desktop root and every test keep
                        // their existing output.
                        uiDesignFamily = UiDesignFamily.HIG,
                        // D-S2-5/G6 (spec section 3.4): the predictive-back bridge. The shared host decides
                        // whether the current surface intercepts the gesture (its `enabled` fact), runs the
                        // same back action the plain `BackHandler` path runs, and receives the gesture's two
                        // reports; `higPredictiveBackBridge` is the one place `PredictiveBackHandler` is used.
                        higBackBridge = { enabled, onBack, onProgress, onCancel ->
                            higPredictiveBackBridge(
                                enabled = enabled,
                                onBack = onBack,
                                onProgress = onProgress,
                                onCancel = onCancel,
                            )
                        },
                    )
                }
            else ->
                // S4-2 (P1-1 fix): this root is ALWAYS the HIG family, but the pre-Ready startup
                // screen is composed OUTSIDE `P503App` — the only other place that publishes
                // `LocalUiDesignFamily` — so without this provider the shared screen would read the
                // P8 default and the startup surface's HIG face (loading, failure and the pointer
                // recovery face) would be unreachable dead code on the one path that renders it.
                // Providing the root's own constant here does not branch any behaviour: the P8 body
                // of `P503StartupScreen` is untouched and the desktop root (which publishes nothing)
                // keeps its P8 output.
                CompositionLocalProvider(LocalUiDesignFamily provides UiDesignFamily.HIG) {
                    P503StartupScreen(
                        state = controller?.state ?: P503StartupState.StartupError,
                        onRetry = { controller?.start() },
                        onExit = { activity?.finish() },
                        // P7-06 06.D (spec section 5.3): the user-confirmed recovery actions; the
                        // face itself decides which affordances exist (a verified candidate, the
                        // legacy guard), so the callbacks can always be handed over.
                        onAdoptPointer = controller?.let { { it.adoptPointerRecovery() } },
                        onDiscardAndReUpgrade = controller?.let { { it.discardPointerRecoveryAndReUpgrade() } },
                    )
                }
        }
    }
}

/**
 * Testable composition-root startup state (spec section 8) with P5-04.4 fail-closed retry
 * resource-safety (spec sections 4/5). Exposes the shared [P503StartupState] transitions and
 * never exposes a business graph after a failed start. The ledger connection is carried as a
 * [CloseableLedgerGraph] so a retry can close the previous connection and a mid-failure open
 * is closed too.
 *
 * P0 hotfix (defect 2): [start] stays non-suspend, but the blocking [LedgerRuntimeOwner.startup]
 * open now runs on [backgroundDispatcher] instead of the caller/main thread. On the
 * legacy-upgrade plan that open performs a full copy of the legacy database, which on a large
 * ledger exceeded the input-dispatch timeout and ANR'd the app. The state writes resume on
 * [startScope] (the composition main dispatcher), matching the established
 * `scope.launch(Dispatchers.Default) { ... }` precedent in `P503App.requestCatalogSnapshotLoad`.
 * The reentrancy guard is still a synchronous caller-thread decision taken before the launch.
 *
 * Lifecycle (MUST FIX 2 / MUST FIX C): because the open now outlives a single composition pass,
 * the controller has an explicit [dispose] that the composition root calls from `DisposableEffect`.
 * [dispose] and the post-open decision are serialized on one monitor, so a completed open reaches a
 * decision — the state is published (dispose not yet called) or [dispose]/the disposed branch
 * attempts to close the owner's graph. That close is BEST EFFORT, not an unconditional guarantee:
 * [LedgerRuntimeOwner.closeActiveGraph] returns the typed `TransitionInProgress` without closing
 * when another transition holds the owner's mutex, and `QuiesceBlocked(inFlight)` without closing
 * when a business lease is in flight. Both are logged here (never silently dropped), but the graph
 * is left open in those two cases — a residual leak class that is partly pre-existing (the pre-fix
 * controller had no dispose at all) and is disclosed rather than overclaimed. Separately, the
 * process-wide open lock (see [withAndroidStableStorageOpenLock]) serializes the OPEN SEQUENCES of
 * different owner instances; it does not itself cap live graphs, and the first owner's best-effort
 * close runs after that lock is released, so two owner instances can hold connections to the same
 * ledger concurrently for a short window. This removes the ANR trigger only: a process kill or power
 * loss mid-copy still leaves a pointerless generation that fail-closes with `POINTER_MISSING` on
 * the next start, and 06.1 has no recovery for that (registered as the 06.D residual in
 * [openStableStorageLedger]); this hotfix does not change that.
 */
internal class AndroidStartupController(
    private val openDatabase: () -> CloseableLedgerGraph,
    // P0 hotfix (defect 2): the scope the non-blocking start launches on. Deliberately has NO
    // default: this scope must be a main-dispatcher scope (the state writes resume on it), so the
    // caller is required to inject one explicitly rather than silently writing mutableStateOf
    // off the main thread.
    private val startScope: CoroutineScope,
    // P5-04.4 I-002: the default channel logs the full stack via the three-argument
    // Log.w overload; tests inject a counting/recording lambda (never android.util.Log).
    private val logFailure: (Exception) -> Unit = { failure -> Log.w(LOG_TAG, "startup failed", failure) },
// P0 hotfix (defect 2): the dispatcher the blocking open hops to. Dispatchers.IO is the
    // correct class for the blocking ~370 MB legacy file copy plus its fsyncs (it is bounded to
    // the I/O pool rather than the CPU pool); injectable so tests run deterministically.
    private val backgroundDispatcher: CoroutineDispatcher = Dispatchers.IO,
    // P7-06 06.B (D-177): the optional backup-export wiring. Null keeps the surface absent (the
    // existing startup tests construct the controller with the two base parameters only).
    private val backupWiring: AndroidBackupWiring? = null,
    // P7-06 06.D (D-182; spec section 6, P2-7): the optional restore wiring. Null keeps the whole
    // restore + recovery surface absent; present, it binds exactly one set of use-case instances
    // (the single-flight guard assumes one confirm instance per runtime).
    private val restoreWiring: AndroidRestoreWiring? = null,
    // P7-06 06.D (D-182; spec section 3 step 8 (with 3.8)): the explicit-generation opener the confirm
    // switch's step-8 reopen needs. Null (the existing startup tests) keeps the owner on the
    // pointer path only; a production root wires it so the two selections are honoured.
    private val openExplicitGeneration: ((Int) -> CloseableLedgerGraph)? = null,
) {
    var state by mutableStateOf<P503StartupState>(P503StartupState.Starting)
        private set

    /**
     * P7-06 06.1 (D-176; spec section 4): the single runtime owner of the active graph. The
     * controller no longer holds a graph itself — every open, close and generation increment goes
     * through the owner, so "at most one active graph" is the owner's invariant rather than the
     * controller's bookkeeping. [openDatabase] is the injected graph builder the tests already use.
     *
     * P7-06 06.D (D-182; spec section 3 step 8 (with 3.8)): both [GenerationSelection]s are honoured.
     * ActivePointer keeps the full startup sequence (pointer + journal gate, so a crashed
     * session's journal still rolls back at startup); Explicit opens the named generation directly
     * with the SAME non-fresh usability guard, which is what the confirm switch's step-8 reopen
     * needs while its own `switched` journal is still on disk. An Explicit request with no wired
     * opener fails LOUDLY rather than silently falling back to the pointer path (the fallback is
     * exactly the defect that rolled the switch back).
     */
    private val owner =
        LedgerRuntimeOwner(
            openGeneration = { selection ->
                openGenerationForSelection(
                    selection = selection,
                    openActivePointer = {
                        openDatabase().also { graph ->
                            lastOpenedGraph = graph
                            bindReconciliationPorts(graph)
                        }
                    },
                    openExplicit = wiredExplicitOpener,
                )
            },
            closeGraph = { graph -> graph.close() },
            facadeOf = { graph -> graph.facade },
        )

    /**
     * The owner's Explicit route, tracking the opened graph like the pointer route. Null stays
     * null so [openGenerationForSelection] owns the single fail-loud check (never a silent
     * fallback to the pointer path, which is the defect that rolled the switch back).
     */
    private val wiredExplicitOpener: ((Int) -> CloseableLedgerGraph)? =
        openExplicitGeneration?.let { opener ->
            { generation: Int ->
                opener(generation).also { graph ->
                    lastOpenedGraph = graph
                    bindReconciliationPorts(graph)
                }
            }
        }

    /**
     * P8-01a i3a (D-308; spec section 2.2) / P8-02 i2a (D7-7; spec section 2.4): binds the read ports
     * of the graph that just opened onto the lease scope the product reads them from. They live on
     * the graph (they are built over its database), so they are re-bound on EVERY open — a 06.D
     * reopen must not keep the previous graph's handles.
     */
    private fun bindReconciliationPorts(graph: CloseableLedgerGraph) {
        leaseScope.accountReconciliationRead = graph.accountReconciliationRead
        leaseScope.proposeReconciliationCandidates = graph.proposeReconciliationCandidates
        leaseScope.bindReconciliationEvidence = graph.bindReconciliationEvidence
        leaseScope.confirmReconciliationLink = graph.confirmReconciliationLink
        leaseScope.querySearchPage = graph.querySearchPage
        // P8-05 批 b (D-331 spec D-E12): the readable-export binding is re-bound on EVERY open like
        // the other graph-owned ports — a 06.D reopen must not keep the previous graph's page
        // source/catalog. The graph-local factory lambda is completed here with the two
        // composition-level pieces: the sheet-writer bridge over the readable export's OWN
        // CreateDocument port (D-E12; the backup port implementation stays reused UNCHANGED, the
        // suggestion name rides the new port class) and the operation-lease bridge over THIS
        // controller's owner (D-E11). The launch-time generation capture lives with the shared
        // host/launch face, never at bind time.
        val targetPort = backupWiring?.readableExportTargetPort
        val graphFactory = graph.readableExportFactory
        leaseScope.readableExportFactory =
            if (targetPort == null || graphFactory == null) {
                // The wiring probe stays false when either composition piece is absent (tests,
                // legacy graphs): no dead 导出账目 row (the D-E8 three-state discipline).
                null
            } else {
                ReadableExportFactoryBinding(
                    newExport = { cancellation, progressListener ->
                        graphFactory(
                            readableExportSheetWriterFactory(targetPort),
                            LedgerRuntimeOwnerLeasePort(owner),
                            cancellation,
                            progressListener,
                        )
                    },
                )
            }
    }

    /**
     * P7-06 06.B (D-177): the most recently opened graph, captured so the export use case can
     * resolve the CURRENT graph's controlled snapshot surface. A pure field read, never a lease.
     */
    private var lastOpenedGraph: CloseableLedgerGraph? = null

    /**
     * P7-06 06.B (D-177; spec section 3): the shared backup-export use case, built over this
     * controller's owner and the injected wiring. The snapshot surface is resolved from the live
     * graph at export time (the driver is replaced on a reopen); the layout comes from the wiring.
     */
    private val backupExportUseCase: BackupExportUseCase? =
        backupWiring?.let { wiring ->
            BackupExportUseCase(
                owner = owner,
                fileSystem = wiring.fileSystem,
                layout = wiring.layout,
                snapshotProvider = { lastOpenedGraph?.snapshotPort },
                target = wiring.targetPort,
                crypto = wiring.crypto,
                newToken = wiring.newToken,
            )
        }

    /**
     * P7-06 06.D (D-182; spec sections 5.3/6): the restore use cases and the POINTER_MISSING
     * recovery use case, built over this controller's owner and the injected wiring. The recovery
     * use case never touches the owner (a pointerless start never reached Ready); it is invoked
     * only by the explicit user confirmations on the recovery face.
     */
    private val restoreUseCases: AndroidRestoreUseCases? =
        restoreWiring?.let { wiring ->
            val preflight =
                RestorePreflightUseCase(
                    owner = owner,
                    fileSystem = wiring.fileSystem,
                    layout = wiring.layout,
                    source = wiring.sourcePort,
                    isolatedDatabase = wiring.isolatedDatabase,
                    crypto = wiring.crypto,
                    newToken = wiring.newToken,
                    nowMillis = wiring.nowMillis,
                )
            val confirm =
                ConfirmBackupRestoreUseCase(
                    owner = owner,
                    fileSystem = wiring.fileSystem,
                    layout = wiring.layout,
                    crypto = wiring.crypto,
                    targetLedgerId = wiring.targetLedgerId,
                )
            val recovery =
                PointerMissingRecoveryUseCase(
                    fileSystem = wiring.fileSystem,
                    layout = wiring.layout,
                    isolatedDatabase = wiring.isolatedDatabase,
                    currentSchemaVersion = currentSupportedSchemaVersion(),
                    legacyMainFile = wiring.legacyMainFile,
                )
            AndroidRestoreUseCases(preflight, confirm, recovery)
        }

    /**
     * P7-06 06.1 fix (review REJECT): the product surface handed to [P503App] is the LEASE-SCOPED
     * accessor, never the raw facade. [LedgerRuntimeOwner.facade] is `internal` (module-private),
     * so this composition root cannot obtain the raw projection at all; every `facade.*` business
     * call P503App makes therefore goes through [LedgerLeaseScope.withFacade]/`probe`, which
     * acquire and release an operation lease. The lease is non-vacuous by construction.
     */
    val ledger: LedgerLeaseScope?
        get() = if (state == P503StartupState.Ready) leaseScope else null

    private val leaseScope =
        LedgerLeaseScope(owner).also { scope ->
            scope.backupExport = backupExportUseCase
            // P7-06 06.D (D-182; spec section 6): the section 5.4 ruling injects the wiring
            // whitelist {1, 31, 32, 33} (v1/v32/v33 conditionally admitted on their strict-migration
            // legs; A04 outstanding for all three) and the current schema version from ledger-data.
            scope.restoreWiring =
                restoreUseCases?.let { cases ->
                    RestoreHostWiring(
                        preflight = cases.preflight,
                        confirm = cases.confirm,
                        supportedSourceVersions = RESTORE_SUPPORTED_SOURCE_VERSIONS,
                        currentSchemaVersion = currentSupportedSchemaVersion(),
                    )
                }
        }

    /**
     * True once [start] has been invoked. The state already starts as [P503StartupState.Starting]
     * so the guard needs this flag to distinguish the initial call (which must proceed) from a
     * reentrant call while an open is in flight (which is dropped).
     */
    private var startedOnce = false

    /**
     * MUST FIX 2 lifecycle state: serializes [dispose] against the post-open decision so a
     * completed open always reaches exactly one outcome (state published, or graph closed). See
     * the class note.
     */
    private val lifecycleLock = Any()

    private var disposed = false

    /**
     * P0 hotfix (defect 2): starts the ledger open without blocking the caller. The reentrancy
     * guard and the [P503StartupState.Starting] publish are SYNCHRONOUS caller-thread decisions
     * taken before the launch, so a second "Retry" tap while a start is in flight is still
     * dropped here and neither rebuilds nor double-closes. The blocking
     * [LedgerRuntimeOwner.startup] then runs on [backgroundDispatcher]; its result is applied on
     * [startScope].
     *
     * MUST FIX 2: the open and the result application run under [NonCancellable], so if
     * [startScope] is cancelled mid-open (composition teardown) the decision is still reached and
     * [applyStartupResult] ATTEMPTS to close the just-opened graph (best effort — the class note
     * discloses the paths where the close is declined and the graph is left open).
     */
    fun start() {
        // D-203 startup trace: dispatch window (the open itself is traced by the owner).
        StartupTrace.emit("startupController.start begin")
        // P5-04.4 reentrancy guard: a double "Retry" tap while already starting is ignored so
        // it neither rebuilds the graph nor double-closes a connection.
        if (startedOnce && state == P503StartupState.Starting) {
            // D-203 startup trace: guard hit (a second tap while a start is in flight).
            StartupTrace.emit("startupController.start guardHit=true")
            return
        }
        startedOnce = true
        state = P503StartupState.Starting
        // D-203 startup trace: the open coroutine is dispatched.
        StartupTrace.emit("startupController.start dispatched=true")
        startScope.launch {
            // MUST FIX 2: NonCancellable is established BEFORE the blocking open, so cancelling
            // startScope mid-open cannot discard the result. The open runs on the background
            // dispatcher; control returns to this (state) dispatcher for the decision, which is
            // therefore still applied on the main thread.
            withContext(NonCancellable) {
                // The owner closes any connection left over from a previous Ready or an
                // interrupted mid-open before it opens the next one (the "close before open"
                // resource-safety rule). P7-06 06.1 fix: the owner applies the spec section 4.2
                // in-flight precondition, so a retry racing in-flight business work is refused
                // (typed Blocked) rather than closing the graph under a running call. This is the
                // blocking call that must not run on the main thread (defect 2).
                val result = withContext(backgroundDispatcher) { owner.startup() }
                applyStartupResult(result)
            }
        }
    }

    /**
     * MUST FIX 2 / MUST FIX C: releases the owner's active graph when the composition is torn
     * down. Serialized with [applyStartupResult] on [lifecycleLock]; a start whose scope was
     * cancelled mid-open still reaches [applyStartupResult] (NonCancellable) and attempts the close
     * there. BEST EFFORT, not an unconditional guarantee: [LedgerRuntimeOwner.closeActiveGraph]
     * can decline (mutex contention or an in-flight business lease); both outcomes are logged, and
     * the residual is disclosed on the class note. Idempotent.
     */
    fun dispose() {
        synchronized(lifecycleLock) {
            disposed = true
            closeActiveGraphBestEffort("dispose")
        }
    }

    /**
     * MUST FIX C: attempts to close the owner's active graph and logs every outcome. A `Closed`
     * result is silent; `TransitionInProgress` / `QuiesceBlocked` mean the graph was NOT closed
     * (best-effort close, residual disclosed on the class note). Never throws.
     */
    private fun closeActiveGraphBestEffort(origin: String) {
        when (val result = owner.closeActiveGraph()) {
            CloseResult.Closed -> Unit
            CloseResult.TransitionInProgress ->
                logFailure(IllegalStateException("$origin could not close the active graph: a runtime transition is in progress; graph left open"))
            is CloseResult.QuiesceBlocked ->
                logFailure(IllegalStateException("$origin could not close the active graph: ${result.inFlightLeases} in-flight lease(s); graph left open"))
        }
    }

    /**
     * P7-06 06.D (D-182; spec sections 5.3/6): applies the owner outcome to the observable startup
     * state (runs on [startScope]), probing the recovery shape
     * when the failure is the pointerless one. The startup gates themselves are UNTOUCHED — the
     * probe only classifies the failure and reports what is on disk; nothing is adopted, deleted or
     * published until the user confirms an action on the recovery face. Runs on [startScope]; the
     * probe's file/SQLite work hops to [backgroundDispatcher] (container-format spec section 4.8).
     */
    private suspend fun applyStartupResult(result: LedgerStartupResult) {
        // D-203 startup trace: the owner outcome arrived (Failed carries only the cause class).
        StartupTrace.emit(
            when (result) {
                is LedgerStartupResult.Started -> "startupController.result kind=Started"
                is LedgerStartupResult.Failed -> "startupController.result kind=Failed causeClass=${result.cause::class.simpleName}"
                is LedgerStartupResult.Blocked -> "startupController.result kind=Blocked inFlightLeases=${result.inFlightLeases}"
                LedgerStartupResult.TransitionInProgress -> "startupController.result kind=TransitionInProgress"
            },
        )
        // The recovery probe (a possible suspension) runs BEFORE the serialized decision section,
        // so no suspension point ever sits inside the lifecycle-critical section.
        val recoveryState = if (result is LedgerStartupResult.Failed) probePointerRecovery(result) else null
        synchronized(lifecycleLock) {
            if (disposed) {
                // The composition was torn down while the open was in flight. Do not publish state
                // (nobody observes it). MUST FIX D1: the outcome is still logged so a teardown race
                // never swallows the cause. The close is best effort (see [dispose]).
                logStartupResult(result)
                closeActiveGraphBestEffort("teardown-after-open")
                return
            }
            logStartupResult(result)
            when (result) {
                is LedgerStartupResult.Started -> state = P503StartupState.Ready
                is LedgerStartupResult.Failed ->
                    state =
                        if (recoveryState != null) {
                            P503StartupState.PointerRecovery(recoveryState)
                        } else {
                            P503StartupState.StartupError
                        }
                is LedgerStartupResult.Blocked,
                LedgerStartupResult.TransitionInProgress,
                -> state = P503StartupState.StartupError
            }
            // D-203 startup trace: the observable startup state was published.
            StartupTrace.emit("startupController.state state=$state")
        }
    }

    /**
     * P7-06 06.D (spec section 5.3): the read-only recovery probe after a pointerless start. The
     * recovery face exists ONLY for the `POINTER_MISSING` shape (a journal-failed or other start
     * stays the plain StartupError); null when the shape does not match or no wiring exists.
     */
    private suspend fun probePointerRecovery(result: LedgerStartupResult.Failed): PointerMissingRecoveryState? {
        val cause = result.cause as? LedgerStorageRejectedException ?: return null
        if (cause.failure != LedgerStorageFailure.POINTER_MISSING) return null
        val recovery = restoreUseCases?.recovery ?: return null
        return withContext(backgroundDispatcher) {
            when (val probe = recovery.probe()) {
                is PointerMissingRecoveryProbe.Recoverable -> probe.state
                PointerMissingRecoveryProbe.NotPointerMissing -> null
            }
        }
    }

    /**
     * P7-06 06.D (spec section 5.3, first branch): the user-confirmed ADOPTION of a verified
     * candidate. Calling this IS the confirmation. On success the normal startup re-runs and opens
     * the adopted generation; any refusal republishes the recovery face from a FRESH probe so the
     * user always sees the current disk truth. The work runs off the UI thread; the state decision
     * lands on [startScope].
     */
    fun adoptPointerRecovery() {
        val recovery = restoreUseCases?.recovery ?: return
        if (state !is P503StartupState.PointerRecovery) return
        startScope.launch {
            withContext(NonCancellable) {
                val outcome = withContext(backgroundDispatcher) { recovery.adopt() }
                when (outcome) {
                    is PointerRecoveryAdoptionResult.Adopted -> start()
                    else -> republishRecoveryFace()
                }
            }
        }
    }

    /**
     * P7-06 06.D (spec section 5.3, second branch): the user-confirmed DISCARD-AND-RE-UPGRADE.
     * On success the normal startup re-runs the frozen `UpgradeLegacy` sequence from the user's
     * real legacy database; any refusal republishes the face from a fresh probe.
     */
    fun discardPointerRecoveryAndReUpgrade() {
        val recovery = restoreUseCases?.recovery ?: return
        if (state !is P503StartupState.PointerRecovery) return
        startScope.launch {
            withContext(NonCancellable) {
                val outcome = withContext(backgroundDispatcher) { recovery.discardUnvalidatableAndReUpgrade() }
                when (outcome) {
                    PointerRecoveryDiscardResult.DiscardedAwaitingUpgrade -> start()
                    else -> republishRecoveryFace()
                }
            }
        }
    }

    /** Re-probes after a refused recovery action and republishes the face (or the plain error). */
    private suspend fun republishRecoveryFace() {
        val recovery = restoreUseCases?.recovery
        val next =
            if (recovery != null) {
                withContext(backgroundDispatcher) {
                    when (val probe = recovery.probe()) {
                        is PointerMissingRecoveryProbe.Recoverable -> probe.state
                        PointerMissingRecoveryProbe.NotPointerMissing -> null
                    }
                }
            } else {
                null
            }
        synchronized(lifecycleLock) {
            if (!disposed) state = if (next != null) P503StartupState.PointerRecovery(next) else P503StartupState.StartupError
        }
    }

    /**
     * MUST FIX D1: logs the failure-shaped outcomes of one startup attempt (Started is silent).
     * Extracted so both the published path and the disposed (teardown-race) path log identically
     * and never drop the cause.
     */
    private fun logStartupResult(result: LedgerStartupResult) {
        when (result) {
            is LedgerStartupResult.Started -> Unit
            is LedgerStartupResult.Failed -> {
                val cause = result.cause
                logFailure(if (cause is Exception) cause else RuntimeException(cause))
            }
            is LedgerStartupResult.Blocked ->
                logFailure(IllegalStateException("startup blocked by ${result.inFlightLeases} in-flight lease(s)"))
            LedgerStartupResult.TransitionInProgress ->
                logFailure(IllegalStateException("startup rejected: a runtime transition is in progress"))
        }
    }
}

/**
 * P5-04.4 S3: a freshly-built ledger graph wrapped with its close action so the composition
 * root can release the underlying driver connection on retry or mid-failure without leaking
 * it. `close` is idempotent for the underlying drivers (SQLDelight / JDBC).
 *
 * P7-01.C (D-143): [catalogSession] and [catalogCommands] are the host-layer entry P7-01.D
 * consumes: run a management command through [catalogCommands], then
 * [CatalogConsumerSession.refresh] to reload the authoritative catalog and rebuild the
 * option/read/summary models without a restart.
 *
 * A-PERF (P7-04 read-governance batch, spec section 2.1): [runQueryStatisticsOptimize] is the
 * controlled statistics-refresh entry of the freshly built graph (the Android handle's method
 * over its private driver). The composition root runs it exactly once, off the UI thread, at
 * the bootstrap-completion trigger point below; tests may keep it unset (the default runs
 * nothing). [runFullAnalyze] (rework 3) is the intake-completion trigger's entry — the
 * explicit full-schema ANALYZE behind the shared facade hook.
 */
internal data class CloseableLedgerGraph(
    val facade: P503LedgerFacade,
    val close: () -> Unit,
    val catalogSession: CatalogConsumerSession? = null,
    val catalogCommands: ExecuteCatalogCommand? = null,
    val runQueryStatisticsOptimize: () -> Unit = {},
    val runFullAnalyze: () -> Unit = {},
    // P7-06 06.B (D-177; spec sections 3.3/3.4): the controlled snapshot surface over the graph's
    // private driver. Null when the composition root wired none (tests, legacy graphs).
    val snapshotPort: BackupSnapshotPort? = null,
    // P8-01a (D-308 items 6/8; spec section 2.3): the account-scoped reconciliation read face over
    // this graph's database, read-only and null when a graph wired none (tests, legacy graphs).
    val accountReconciliationRead: P801AccountReconciliationReadPort? = null,
    // P8-01a i2 (D-308 items 2/3/10; spec sections 2.2/2.4/2.5): the candidate, bind and confirm use
    // cases over that same read face and the two existing P408 ports. Null when a graph wired none.
    val proposeReconciliationCandidates: ProposeReconciliationCandidates? = null,
    val bindReconciliationEvidence: BindReconciliationEvidence? = null,
    val confirmReconciliationLink: ConfirmReconciliationLink? = null,
    // P8-02 i2a (D7-7; spec section 2.4): the search result surface's bounded read use case. Null
    // when a graph wired none (tests, legacy graphs).
    val querySearchPage: QuerySearchPage? = null,
    // P8-05 批 b (D-331 spec D-E12): the graph-local readable-export factory (page source, catalog,
    // lineage reader, clock). Null when a graph wired none (tests, legacy graphs) — the composition
    // root then renders no dead 导出账目 row (the wiring probe stays false).
    val readableExportFactory: ReadableExportGraphFactory? = null,
)

/**
 * P8-05 批 b (D-331 spec D-E12): the graph-local readable-export factory the controller's binding
 * completes with the composition-level pieces (the sheet-writer bridge over the readable export's
 * own CreateDocument port, D-E12; the operation-lease bridge over the owner, D-E11). Named so the
 * graph member, the binding and the tests share one type (the R-222-4 one-named-shape discipline).
 */
internal typealias ReadableExportGraphFactory =
    (
        writerProvider: () -> com.unifiedledger.application.export.readable.ReadableExportSheetWriter?,
        leasePort: com.unifiedledger.application.export.readable.LedgerRuntimeLeasePort,
        cancellation: com.unifiedledger.application.export.readable.ReadableExportCancellation,
        progressListener: com.unifiedledger.application.export.readable.ReadableLedgerExportProgressListener?,
    ) -> com.unifiedledger.application.export.readable.ReadableLedgerExport

private const val LOG_TAG = "UnifiedLedger"

/**
 * MUST FIX B: the process-wide lock that serializes the whole stable-storage open (plan
 * resolution + legacy copy + driver open + pointer publish). Without it, a rotation during the
 * multi-second legacy copy runs the OLD composition's NonCancellable open concurrently with the
 * recreated composition's open: both resolve `UpgradeLegacy`/`FreshInstall` (the pointer is not
 * yet published, the legacy file is still present), both copy into the SAME
 * `databases/ledger-generations/gen-1/ledger.db` and both open a driver — two concurrent writers
 * to one ledger file (the spec section 6 / P706-A06 "at most one active graph" vector). Holding
 * this lock across the open makes the second open WAIT for the first to finish. What the second
 * then resolves depends on how the first ended: if the first published the pointer, the second
 * resolves `OpenGeneration` on the now-complete file; if the first aborted (its copy/open threw),
 * the second re-resolves the original plan and fail-closes the same way rather than racing it.
 * The lock serializes the open SEQUENCES; it does not by itself cap the number of live graphs
 * (the first owner's best-effort close runs after this lock is released).
 *
 * The lock is held only on the IO dispatcher (the open always runs under
 * [AndroidStartupController]'s background dispatcher), so the current wiring never blocks the main
 * thread. It is process-wide (one instance per process) because the two opens belong to different
 * controller and owner instances, whose own mutexes cannot see each other. It is a plain monitor
 * with no timeout, so a hung copy (e.g. a stuck filesystem) would stall a recreated composition's
 * startup at `Starting` until the first open returns.
 */
private val ANDROID_STABLE_STORAGE_OPEN_LOCK = Any()

/**
 * MUST FIX B: runs [open] while holding [ANDROID_STABLE_STORAGE_OPEN_LOCK]. Extracted so the
 * mutual-exclusion mechanism is JVM-testable without an Android Context (the production
 * [openAndroidStableStorageLedger] calls this around its whole sequence, so the wiring is one
 * call and the mechanism is what the test pins).
 */
internal fun <T> withAndroidStableStorageOpenLock(open: () -> T): T = synchronized(ANDROID_STABLE_STORAGE_OPEN_LOCK) { open() }

/**
 * P7-06 06.B (D-177; spec section 3): the composition-root backup-export wiring handed to
 * [AndroidStartupController]. Kept as one value so the controller's constructor stays backward
 * compatible (the existing startup tests pass only [openDatabase] and the log channel).
 */
internal class AndroidBackupWiring(
    val fileSystem: LedgerFileSystem,
    val layout: LedgerStorageLayout,
    val targetPort: BackupTargetPort,
    // P8-05 批 b (D-331 spec D-E12): the readable export's OWN CreateDocument port — a separate
    // launcher slot pair, so a backup launch in flight can never consume its SAF result (the
    // P8-04 template-port precedent). The backup port implementation itself stays reused
    // UNCHANGED (D-E12: 两端口平台实现零改动); the readable suggestion name rides the new port.
    val readableExportTargetPort: AndroidReadableExportTargetPort<Uri>,
    val crypto: BackupCryptoPrimitives = JvmBackupCryptoPrimitives(),
    val newToken: () -> String = { randomUuidText() },
)

/**
 * P7-06 06.D (D-182; spec section 6, P2-7): the composition-root restore wiring handed to
 * [AndroidStartupController]. One value, so the controller's constructor stays backward compatible
 * (the existing startup tests pass nothing for it). The use cases themselves are constructed by the
 * controller over ITS owner — exactly one preflight/confirm/recovery instance per runtime (the
 * section 6 single-instance wiring, and the confirm flow's single-flight guard assumes it).
 * `targetLedgerId` is the product's fixed single-ledger identity, the same value
 * [buildLedgerGraph] bootstraps.
 */
internal class AndroidRestoreWiring(
    val fileSystem: LedgerFileSystem,
    val layout: LedgerStorageLayout,
    val sourcePort: BackupSourcePort,
    /** The platform's legacy product database path (spec section 5.3 guard 1); never null on Android. */
    val legacyMainFile: String,
    val isolatedDatabase: RestoreIsolatedDatabasePort = AndroidRestoreIsolatedDatabasePort(),
    val crypto: BackupCryptoPrimitives = JvmBackupCryptoPrimitives(),
    val newToken: () -> String = { randomUuidText() },
    val nowMillis: () -> Long = { System.currentTimeMillis() },
    val targetLedgerId: String = RESTORE_TARGET_LEDGER_ID,
)

/** The controller-built restore use-case set (exactly one instance set per runtime). */
internal class AndroidRestoreUseCases(
    val preflight: RestorePreflightUseCase,
    val confirm: ConfirmBackupRestoreUseCase,
    val recovery: PointerMissingRecoveryUseCase,
)

/**
 * P7-06 06.D (D-182; spec section 5.4): the wiring whitelist injected into the preflight request —
 * v1 is a CONDITIONALLY admitted old version (device-evidenced strict migration 1 -> current plus
 * validation — `AndroidFrameworkSqlDriverInstrumentedTest.aSupportedV1FixtureStrictMigratesOnDeviceThroughTheAdapter`;
 * its A04 round-trip-equivalence leg is outstanding and a falsification removes it), 31 is an
 * admitted OLD version — the direct pass-through entry of the frozen section 5.4 set (the ruling
 * recorded 31 as the then-current schema, i.e. the no-migration pass-through at freeze time; it now
 * migrates to current through the P7-07 07.T `31.sqm` edge) — and
 * 32 is the immediately preceding version whose strict migration is the P7-07 07.B `32.sqm` budget
 * edge. v32 carries the SAME conditional-admission status as v1: its strict migration 32 -> 33 plus
 * validation is proven (the `P707BudgetConfigMigrationV32ToV33Test` strict-migration leg) but its
 * A04 round-trip-equivalence leg is likewise not yet proven, so a falsification removes it exactly
 * as it would remove v1. 33 is the immediately preceding version whose strict migration is the
 * P7-08 08.A `33.sqm` tag/merchant edge; it is likewise CONDITIONALLY admitted — its strict
 * migration 33 -> 34 plus validation is proven (`P708TagMerchantV33ToV34MigrationTest`) but its A04
 * round-trip-equivalence leg is not yet proven and a falsification removes it too. 34 is the
 * immediately preceding version whose strict migration is the P7-08 08.B-1 `34.sqm` manual-create
 * annotation-column edge; it is likewise CONDITIONALLY admitted (D-221 item 6) — its strict
 * migration 34 -> 35 plus validation is proven (`P708ManualCreateAnnotationV34ToV35MigrationTest`)
 * and its A04 round-trip-equivalence leg is delivered by the 08.D restore round-trip test
 * (`P708RestoreRoundtripEquivalenceTest`), with the final admission registration staying with the
 * main agent's acceptance. The current schema version (`LedgerDatabase.Schema.version`)
 * passes through WITHOUT consulting this set (`needsMigration == false`), so this set names only
 * old versions that must be migrated. The recovery validation set is deliberately DIFFERENT:
 * `{currentSchemaVersion()}` only (spec 5.3).
 *
 * D-182 section 5.4 froze the literal `{1, 31}` when 31 was the current schema; D-185 supersedes that
 * literal for the WIRING set (the approved 06.D spec section 5.4 ruling text itself is unchanged and
 * remains the record for v1's conditional admission). The 07.T slice left it unchanged to avoid
 * stopping v31 restores. The 07.B slice extends it to `{1, 31, 32}` (D-185); the 08.A slice extends
 * it to `{1, 31, 32, 33}` (D-187) so the immediately preceding v33 backup keeps restoring through its
 * `33.sqm` migration, mirroring the v32 preservation the 07.B slice relied on; the 08.B-1 slice
 * extends it to `{1, 31, 32, 33, 34}` (D-221) on the same immediately-preceding-version
 * preservation; the P7-05 transfer slice extends it to `{1, 31, 32, 33, 34, 35}` (D-228) on the
 * same immediately-preceding-version preservation; the D-372 v41 decision-draft slice extends it to
 * `{1, 31, 32, 33, 34, 35, 36, 37, 38, 39, 40}` — v40's own version was missing from the v40 batch's
 * set, so a v40 backup was typed-rejected until this slice closed the gap (the same omission the
 * v39 batch repaired for v39). The D-372 batch-7 v42 selection-guard slice extends it to
 * `{1, 31, 32, 33, 34, 35, 36, 37, 38, 39, 40, 41}`: 41 is the immediately preceding version, whose
 * `41.sqm` guard edge is the one a v41 backup must pass, so admitting it keeps that backup
 * restorable through its own migration instead of a typed rejection. The D-376 batch-1 v43
 * readable-fields slice extends it to include 42, the immediately preceding version whose
 * `42.sqm` edge a v42 backup must pass. The set remains a spec-recognised EXPLICIT set, never
 * automatically derived.
 */
internal val RESTORE_SUPPORTED_SOURCE_VERSIONS: Set<Long> = setOf(1L, 31L, 32L, 33L, 34L, 35L, 36L, 37L, 38L, 39L, 40L, 41L, 42L)

/**
 * The product's fixed single-ledger identity. F-8: ONE constant, used both by [buildLedgerGraph]
 * to bootstrap the catalog and by the restore wiring as the confirm target identity, so the
 * confirm's target-identity check (spec section 3.1 item 4) cannot drift from the graph's actual
 * ledger id.
 */
internal const val PRODUCT_LEDGER_ID: String = "ledger-local-test"

/** The restore target ledger identity — the same fixed product identity the graph bootstraps. */
internal const val RESTORE_TARGET_LEDGER_ID: String = PRODUCT_LEDGER_ID

/**
 * D-369 A: the Android composition root's explicit presentation contract. Kept as one value so the
 * JVM test can prove the root selects the Android profile while the shared default stays LEGACY.
 */
internal val ANDROID_UI_PRESENTATION_PROFILE: UiPresentationProfile = UiPresentationProfile.ANDROID

/** P7-06 06.B: one random token text (kept out of the data-class default so ktlint's chain rule is satisfied). */
private fun randomUuidText(): String {
    val uuid = java.util.UUID.randomUUID()
    return uuid.toString()
}

/**
 * P7-06 06.1 (D-176; spec sections 3.2/4.5/5.1): the Android stable-storage open. The host
 * directory and the legacy `databases/ledger.db` path are resolved from the platform API here (the
 * handle deliberately does not expose a path, so this resolution cannot come from the handle).
 *
 * The shared [openStableStorageLedger] sequence resolves the plan, runs the non-destructive legacy
 * upgrade when needed, and only then builds the graph. The generation directory is created by the
 * sequence before the open, and the pre-open guard rejects a zero-length/invalid main file, so the
 * create-on-open driver only ever runs on the genuine fresh-install path (section 4.5).
 *
 * MUST FIX B: the whole sequence runs under [withAndroidStableStorageOpenLock], so two opens
 * (e.g. a rotation racing the NonCancellable open) cannot concurrently copy into and open the same
 * generation. See that lock's note.
 *
 * [openDriver] is the injectable driver-open seam: production passes the default
 * ([createAndroidLedgerDatabase] with the resolved name), and the instrumented regression suite
 * injects a recording lambda to observe the EXACT name the production sequence hands to the
 * driver for both generation plans (the defect-1 guard). The default preserves production
 * behaviour unchanged.
 */
internal fun openAndroidStableStorageLedger(
    context: android.content.Context,
    importFilePickPort: AndroidImportFilePickPort<Uri>,
    importPickChannel: ImportFilePickResultChannel,
    openDriver: (String) -> AndroidLedgerDatabaseHandle = { name -> createAndroidLedgerDatabase(context, name) },
    // P7-09 09.A (spec sections 2.3/4; D-225): the retained-share source port threaded to the graph
    // build (the facade's closed-loop port). Defaulted null so every pre-P7-09.A call site keeps
    // compiling; the product root passes the process-scoped port.
    shareImportSource: ShareImportSourcePort? = null,
    // P8-04 i1 (D-11): the import-template save port + its outcome channel, threaded to the graph
    // build (the facade's template surface). Defaulted null so every pre-P8-04 call site (tests,
    // instrumented helpers) keeps compiling with the surface simply absent.
    importTemplateTargetPort: AndroidImportTemplateTargetPort<Uri>? = null,
    importTemplateChannel: ImportTemplateResultChannel? = null,
): CloseableLedgerGraph =
    withAndroidStableStorageOpenLock {
        openAndroidStableStorageLedgerLocked(context, importFilePickPort, importPickChannel, openDriver, shareImportSource, importTemplateTargetPort, importTemplateChannel)
    }

/** The body of [openAndroidStableStorageLedger]; the caller holds the process-wide open lock. */
private fun openAndroidStableStorageLedgerLocked(
    context: android.content.Context,
    importFilePickPort: AndroidImportFilePickPort<Uri>,
    importPickChannel: ImportFilePickResultChannel,
    openDriver: (String) -> AndroidLedgerDatabaseHandle,
    shareImportSource: ShareImportSourcePort? = null,
    importTemplateTargetPort: AndroidImportTemplateTargetPort<Uri>? = null,
    importTemplateChannel: ImportTemplateResultChannel? = null,
): CloseableLedgerGraph {
    val databasePath = context.getDatabasePath(LEGACY_ANDROID_DATABASE_NAME)
    val (hostDirectory, legacyMainFile) = androidStableStoragePaths(databasePath)
    // P7-06 06.B: the file-system adapter and layout are resolved HERE (the single place that
    // derives the host directory) so the graph build can wire the private staging host and the
    // snapshot port to the same host the startup sequence used.
    val fileSystem = AndroidLedgerFileSystem()
    val layout = ledgerStorageLayout(fileSystem, hostDirectory)
    return openStableStorageLedger(
        fileSystem = fileSystem,
        layout = layout,
        legacyMainFile = legacyMainFile,
        closeGraph = { graph -> graph.close() },
    ) { target ->
        buildAndroidGenerationGraph(fileSystem, target, importFilePickPort, importPickChannel, openDriver, shareImportSource, importTemplateTargetPort, importTemplateChannel)
    }
}

/**
 * P7-06 06.D (D-182; spec section 3 step 8 (with 3.8)): the Android confirm switch's step-8 reopen — the
 * named generation is opened DIRECTLY, without the startup sequence's pointer resolution and
 * WITHOUT its switch-journal gate. The gate would consume this flow's own live `switched` journal
 * and roll the switch back (see [openExplicitGeneration]); the explicit route is safe because
 * step 6 already staged/fsynced/gated the generation and step 7 published the pointer to it.
 *
 * It still runs under [withAndroidStableStorageOpenLock] for the same reason the startup open
 * does: the pointer was published just before this call, so a concurrent composition open could
 * resolve the SAME generation and race this one onto the same database file. The lock is taken
 * while the owner mutex is held (the established order — [openAndroidStableStorageLedger] takes
 * it the same way), so the two never invert.
 */
internal fun openAndroidExplicitGeneration(
    context: android.content.Context,
    importFilePickPort: AndroidImportFilePickPort<Uri>,
    importPickChannel: ImportFilePickResultChannel,
    generation: Int,
    openDriver: (String) -> AndroidLedgerDatabaseHandle = { name -> createAndroidLedgerDatabase(context, name) },
    shareImportSource: ShareImportSourcePort? = null,
    importTemplateTargetPort: AndroidImportTemplateTargetPort<Uri>? = null,
    importTemplateChannel: ImportTemplateResultChannel? = null,
): CloseableLedgerGraph =
    withAndroidStableStorageOpenLock {
        val databasePath = context.getDatabasePath(LEGACY_ANDROID_DATABASE_NAME)
        val (hostDirectory, _) = androidStableStoragePaths(databasePath)
        val fileSystem = AndroidLedgerFileSystem()
        val layout = ledgerStorageLayout(fileSystem, hostDirectory)
        openAndroidExplicitGenerationWith(fileSystem, layout, generation, importFilePickPort, importPickChannel, openDriver, shareImportSource, importTemplateTargetPort, importTemplateChannel)
    }

/**
 * The platform-independent body of [openAndroidExplicitGeneration] over an already-resolved
 * filesystem and layout. Extracted so the explicit route's gate bypass and non-fresh guard are
 * JVM-testable without a Context (the [AndroidStableStorageTest] pattern); production always
 * arrives through [openAndroidExplicitGeneration], which resolves the paths from the platform.
 */
internal fun openAndroidExplicitGenerationWith(
    fileSystem: LedgerFileSystem,
    layout: LedgerStorageLayout,
    generation: Int,
    importFilePickPort: AndroidImportFilePickPort<Uri>,
    importPickChannel: ImportFilePickResultChannel,
    openDriver: (String) -> AndroidLedgerDatabaseHandle,
    shareImportSource: ShareImportSourcePort? = null,
    importTemplateTargetPort: AndroidImportTemplateTargetPort<Uri>? = null,
    importTemplateChannel: ImportTemplateResultChannel? = null,
): CloseableLedgerGraph =
    openExplicitGeneration(fileSystem, layout, generation) { target ->
        buildAndroidGenerationGraph(fileSystem, target, importFilePickPort, importPickChannel, openDriver, shareImportSource, importTemplateTargetPort, importTemplateChannel)
    }

/**
 * Builds one Android graph for an already-resolved open target: the non-fresh usability guard,
 * the driver open at the absolute generation main file, and the graph build (closing the handle
 * on a mid-open failure). Shared by the startup sequence and the explicit confirm reopen so the
 * two routes cannot drift.
 */
private fun buildAndroidGenerationGraph(
    fileSystem: LedgerFileSystem,
    target: LedgerOpenTarget,
    importFilePickPort: AndroidImportFilePickPort<Uri>,
    importPickChannel: ImportFilePickResultChannel,
    openDriver: (String) -> AndroidLedgerDatabaseHandle,
    shareImportSource: ShareImportSourcePort? = null,
    importTemplateTargetPort: AndroidImportTemplateTargetPort<Uri>? = null,
    importTemplateChannel: ImportTemplateResultChannel? = null,
): CloseableLedgerGraph {
    // P7-06 06.1 fix (review Fix 7; spec section 4.5): the AndroidSqliteDriver creates on
    // open, so a NON-fresh target must be re-guarded here exactly like the desktop root's JDBC
    // guard — otherwise a missing/zero-length/invalid main file would be silently created as an
    // empty ledger instead of failing closed (the silent-empty-DB prohibition).
    requireUsableNonFreshTarget(fileSystem, target)
    // P5-04.4 S3: a failure mid-open (after the handle exists) must not leak the driver, so
    // the handle is closed before rethrowing; the controller additionally closes any graph it
    // already holds in its catch block.
    //
    // P0 hotfix (defect 1): the driver name is the ABSOLUTE generation main file. A relative
    // name containing a path separator (e.g. "ledger-generations/gen-1/ledger.db") is rejected
    // by the framework: androidx FrameworkSQLiteOpenHelper passes the raw name to
    // Context.getDatabasePath, whose non-separator-prefixed branch calls makeFilename, which
    // throws IllegalArgumentException("File " + name + " contains a path separator"). The
    // absolute branch resolves the parent directory itself and works. target.mainFile is
    // already absolute (built by fileSystem.join over the absolute host directory), so
    // androidGenerationDriverName returns it unchanged and openDriver receives an absolute path.
    val handle = openDriver(androidGenerationDriverName(target.mainFile))
    return try {
        buildLedgerGraph(handle, importFilePickPort, importPickChannel, AndroidBackupSnapshotPort(handle), shareImportSource, importTemplateTargetPort, importTemplateChannel)
    } catch (failure: Exception) {
        handle.close()
        throw failure
    }
}

/**
 * P0 hotfix (defect 1): the driver name handed to [createAndroidLedgerDatabase] is the ABSOLUTE
 * generation main file. It is passed through unchanged (the shared sequence already builds it via
 * `fileSystem.join` over the absolute host directory), and the absolute precondition is asserted
 * here so a future regression that reintroduces a relative name fails loudly at this seam instead
 * of being silently accepted. A relative name containing a path separator is rejected deeper by
 * the framework: androidx FrameworkSQLiteOpenHelper passes the raw name to
 * `Context.getDatabasePath`, whose non-separator-prefixed branch calls `ContextImpl.makeFilename`,
 * which throws `IllegalArgumentException("File " + name + " contains a path separator")`; the
 * absolute branch resolves the parent directory itself and works.
 */
internal fun androidGenerationDriverName(mainFile: String): String {
    require(File(mainFile).isAbsolute) { "the Android generation driver name must be absolute: $mainFile" }
    return mainFile
}

/**
 * P7-06 06.1 (D-176; spec section 4.5): the shared non-fresh create-on-open guard both composition
 * roots apply immediately before their platform driver construction (the AndroidSqliteDriver and
 * the desktop JDBC driver both create on open). A non-fresh target whose main file is missing,
 * zero-length or not a valid SQLite database must fail closed instead of being silently created as
 * an empty ledger. Extracted so the Android guard is unit-testable without a Context.
 */
internal fun requireUsableNonFreshTarget(
    fileSystem: LedgerFileSystem,
    target: LedgerOpenTarget,
) {
    if (!target.allowCreateOnOpen && !isUsableSqliteMainFile(fileSystem, target.mainFile)) {
        throw LedgerStorageRejectedException(LedgerStorageFailure.ACTIVE_GENERATION_UNUSABLE)
    }
}

/** The legacy product database name (spec section 3.2; the pre-06.1 fixed location). */
private const val LEGACY_ANDROID_DATABASE_NAME = "ledger.db"

/**
 * The single composition-root assembler: it bootstraps the catalog, builds the ledger session and
 * every port/use case over the given platform handle, and returns the closeable graph.
 *
 * `internal` (not `private`) so the instrumented graph-assembly test can execute THIS function
 * over a real [AndroidLedgerDatabaseHandle] instead of pinning its source text; the body and every
 * wire stay exactly as production builds them.
 */
internal fun buildLedgerGraph(
    handle: AndroidLedgerDatabaseHandle,
    importFilePickPort: AndroidImportFilePickPort<Uri>,
    importPickChannel: ImportFilePickResultChannel,
    snapshotPort: BackupSnapshotPort? = null,
    shareImportSource: ShareImportSourcePort? = null,
    importTemplateTargetPort: AndroidImportTemplateTargetPort<Uri>? = null,
    importTemplateChannel: ImportTemplateResultChannel? = null,
): CloseableLedgerGraph {
    // D-203 startup trace: graph assembly window (includes the catalog bootstrap below).
    StartupTrace.emit("graph.assemble begin")
    val database = handle.database
    val store = handle.catalogStore

    val ledgerId = LedgerId(PRODUCT_LEDGER_ID)
    val currency = CATALOG_MANAGED_CURRENCY
    val paymentAccountId = AccountId(DEFAULT_MANAGEABLE_ACCOUNT_ID)
    val categoryId = CategoryId(DEFAULT_EXPENSE_LEAF_ID)

    val authority =
        when (val bootstrapped = store.bootstrap(ledgerId, defaultCatalogSeed())) {
            is CatalogBootstrapResult.Seeded -> bootstrapped.authority
            is CatalogBootstrapResult.AlreadyInitialized -> bootstrapped.authority
            CatalogBootstrapResult.UnknownReference -> throw CatalogBootstrapFailedException(ledgerId)
        }
    val readAdapter = SqlDelightLedgerCurrentStateReadAdapter(database)
    // P8-01a (D-308 items 6/8): the account reconciliation queue/summary read face. Read-only and
    // wired beside the current-state adapter. The candidate reads attach the current projection
    // row through the projection authority port (D-112) instead of re-deriving it.
    val evidenceProjection: P408EvidenceProjectionPort = SqlDelightEvidenceProjectionStore.forCompositionRoot(database)
    val accountReconciliationRead = SqlDelightP801AccountReconciliationReadAdapter(database, evidenceProjection)
    val counterpartyStore = handle.counterpartyStore
    val entryPreferenceStore = handle.entryPreferenceStore
    // P7-03.C/D: the reporting clock is injected into the session so the unified monthly
    // projection resolves 本月 (R-Q06-2) on the same authoritative catalog version.
    val ledgerClock = LedgerClock { Clock.System.now() }
    // P8-01a i2 (D-308 items 2/3/10; spec sections 2.4/2.5): the headless bind/candidate/confirm
    // path. Both writes are the existing P408 ports; the ids come from this ledger's own generator.
    val reconciliationIds = UuidV7P801ReconciliationIdSource(UuidV7Generator(::secureRandomBytes))
    val proposeReconciliationCandidates = ProposeReconciliationCandidates(accountReconciliationRead)
    val bindReconciliationEvidence =
        BindReconciliationEvidence(accountReconciliationRead, evidenceProjection, store, reconciliationIds)
    val confirmReconciliationLink =
        ConfirmReconciliationLink(
            evidenceProjection,
            SqlDelightP408ReconciliationStore.forCompositionRoot(database),
            ledgerClock,
            reconciliationIds,
        )
    val session =
        CatalogConsumerSession(
            reader = store,
            ledgerId = ledgerId,
            initialAuthority = authority,
            readPort = readAdapter,
            counterpartyReader = counterpartyStore,
            clock = ledgerClock,
        )

    val tracker = CommitOnceInvocationTracker(handle.commitPort)
    val delegate =
        ConfirmedExpenseTransactionFactory { request, ids ->
            val catalog =
                store.loadCurrent(request.ledgerId)
                    ?: return@ConfirmedExpenseTransactionFactory DomainResult.Failure(DomainViolation.InvalidCatalog)
            when (
                val result =
                    createAssetPaidOrdinaryExpense(
                        catalog = catalog,
                        command =
                            AssetPaidOrdinaryExpenseCommand(
                                ledgerId = request.ledgerId,
                                amount = request.amount,
                                categoryId = request.categoryId,
                                paymentAccountId = request.paymentAccountId,
                                // P7-02.A S-4 (P702IMPL-01): the draft note must reach the formal
                                // version exactly like the income delegate does.
                                note = request.note,
                                times = TransactionTimes.collapsed(request.occurredAt),
                            ),
                        ids = ids.expenseIds,
                    )
            ) {
                is DomainResult.Success ->
                    DomainResult.Success(
                        ConfirmedManualExpenseCommit(
                            confirmationId = ids.confirmationId,
                            transaction = result.value,
                        ),
                    )
                is DomainResult.Failure -> result
            }
        }
    // V-2 (spec 3.3/6.2): the production commit factory revalidates account/category admission
    // against the persisted catalog before any formal write.
    val factory = CatalogAdmissionExpenseTransactionFactory(admissionReader = store, delegate = delegate)
    val idSource = UuidV7ConfirmedManualExpenseIdSource(UuidV7Generator(::secureRandomBytes))
    val requestIdSource = UuidV7ManualExpenseRequestIdSource(UuidV7Generator(::secureRandomBytes))
    // P7-08 08.B-2 (spec section 3.1): the annotation command's INDEPENDENT request-id counter —
    // its own generator so consumption never shares a count with the manual-expense requests.
    val annotationRequestIdSource = UuidV7AnnotationRequestIdSource(UuidV7Generator(::secureRandomBytes))
    val executeConfirmed = ExecuteConfirmedManualExpense(tracker, idSource, factory)
    val executeSave = ExecuteManualExpenseSave(executeConfirmed)
    val resolver = ResolveManualExpenseCommitStatus(readAdapter)
    val submission = ExecuteManualExpenseSubmission(executeSave, tracker, resolver)

    // P7-02.A income product chain, symmetric to the expense chain: its own tracker/port/id
    // sources (no shared consumption count), an income admission wrapper (V-2) and its own
    // snapshot-aware resolver.
    val incomeTracker = CommitOnceInvocationTrackerIncome(handle.incomeCommitPort)
    val incomeDelegate =
        ConfirmedIncomeTransactionFactory { request, ids ->
            val catalog =
                store.loadCurrent(request.ledgerId)
                    ?: return@ConfirmedIncomeTransactionFactory DomainResult.Failure(DomainViolation.InvalidCatalog)
            when (
                val result =
                    createAssetReceivedOrdinaryIncome(
                        catalog = catalog,
                        command =
                            AssetReceivedOrdinaryIncomeCommand(
                                ledgerId = request.ledgerId,
                                amount = request.amount,
                                categoryId = request.categoryId,
                                receivingAccountId = request.receivingAccountId,
                                times = TransactionTimes.collapsed(request.occurredAt),
                                note = request.note,
                            ),
                        ids = ids.incomeIds,
                    )
            ) {
                is DomainResult.Success ->
                    DomainResult.Success(
                        ConfirmedManualIncomeCommit(
                            confirmationId = ids.confirmationId,
                            transaction = result.value,
                        ),
                    )
                is DomainResult.Failure -> result
            }
        }
    val incomeFactory = CatalogAdmissionIncomeTransactionFactory(admissionReader = store, delegate = incomeDelegate)
    val incomeIdSource = UuidV7ConfirmedManualIncomeIdSource(UuidV7Generator(::secureRandomBytes))
    val incomeRequestIdSource = UuidV7ManualIncomeRequestIdSource(UuidV7Generator(::secureRandomBytes))
    val executeConfirmedIncome = ExecuteConfirmedManualIncome(incomeTracker, incomeIdSource, incomeFactory)
    val executeIncomeSave = ExecuteManualIncomeSave(executeConfirmedIncome)
    val incomeResolver = ResolveManualIncomeCommitStatus(readAdapter)
    val incomeSubmission = ExecuteManualIncomeSubmission(executeIncomeSave, incomeTracker, incomeResolver)

    // P7-02.B transfer product chain: its own tracker/port/id sources (no shared consumption),
    // a transfer admission wrapper (V-2) and its own snapshot-aware resolver. The delegate reads
    // the current catalog inside the write transaction, exactly like the expense/income delegates.
    val transferTracker = CommitOnceInvocationTrackerTransfer(handle.transferCommitPort)
    val transferDelegate =
        ConfirmedTransferTransactionFactory { request, ids ->
            val catalog =
                store.loadCurrent(request.ledgerId)
                    ?: return@ConfirmedTransferTransactionFactory DomainResult.Failure(DomainViolation.InvalidCatalog)
            ManualTransferTransactionFactory(catalog).create(request, ids)
        }
    val transferFactory = CatalogAdmissionTransferTransactionFactory(admissionReader = store, delegate = transferDelegate)
    val transferIdSource = UuidV7ConfirmedManualTransferIdSource(UuidV7Generator(::secureRandomBytes))
    val transferRequestIdSource = UuidV7ManualTransferRequestIdSource(UuidV7Generator(::secureRandomBytes))
    val executeConfirmedTransfer = ExecuteConfirmedManualTransfer(transferTracker, transferIdSource, transferFactory)
    val executeTransferSave = ExecuteManualTransferSave(executeConfirmedTransfer)
    val transferResolver = ResolveManualTransferCommitStatus(readAdapter)
    val transferSubmission = ExecuteManualTransferSubmission(executeTransferSave, transferTracker, transferResolver)
    // P7-02.C manual lending product chain: its own tracker/port/id sources, a V-2 +
    // counterparty + position admission wrapper and its own snapshot-aware resolver. The store
    // is also the counterparty directory and the per-object position read model.
    val lendingTracker = CommitOnceInvocationTrackerLending(handle.lendingCommitPort)
    val lendingDelegate =
        ConfirmedLendingTransactionFactory { request, ids ->
            ManualLendingTransactionFactory(
                admissionReader = store,
                counterpartyReader = counterpartyStore,
                positionReader = counterpartyStore,
            ).create(request, ids)
        }
    val lendingIdSource = UuidV7ConfirmedManualLendingIdSource(UuidV7Generator(::secureRandomBytes))
    val lendingRequestIdSource = UuidV7ManualLendingRequestIdSource(UuidV7Generator(::secureRandomBytes))
    val executeConfirmedLending = ExecuteConfirmedManualLending(lendingTracker, lendingIdSource, lendingDelegate)
    val executeLendingSave = ExecuteManualLendingSave(executeConfirmedLending)
    val lendingResolver = ResolveManualLendingCommitStatus(readAdapter)
    val lendingSubmission = ExecuteManualLendingSubmission(executeLendingSave, lendingTracker, lendingResolver)
    val counterpartyCommands =
        CounterpartyCommands(
            create = ExecuteCreateCounterparty(counterpartyStore, UuidV7CounterpartyIdSource(UuidV7Generator(::secureRandomBytes)), currency),
            rename = ExecuteRenameCounterparty(counterpartyStore),
            setActive = ExecuteSetCounterpartyActive(counterpartyStore),
            reader = counterpartyStore,
        )
    // P8-03 i2b (D-312; spec sections 2.2/4): the manual refund-receipt surfaces. The receipt store
    // comes from its public driver-free constructor (the Android handle owns the driver, and the
    // `(database, driver)` constructor's connection configuration is not valid on Android). The
    // store is BOTH the atomic commit port and the unknown-commit read port, so one instance backs
    // the submit use case and the resolver.
    val manualRefundReceiptStore = SqlDelightManualRefundReceiptStore(database)
    val readManualRefundCandidates: ManualRefundCandidatesReadPort =
        SqlDelightManualRefundCandidatesReadAdapter(database)
    val resolveManualRefundCommitStatus = ResolveManualRefundReceiptCommitStatus(manualRefundReceiptStore)
    val submitManualRefundReceipt =
        SubmitManualRefundReceipt(
            commitPort = manualRefundReceiptStore,
            idSource = UuidV7ManualRefundReceiptIdSource(UuidV7Generator(::secureRandomBytes)),
            resolver = resolveManualRefundCommitStatus,
        )
    val entrySubmission =
        ExecuteManualEntrySubmission(
            submission,
            incomeSubmission,
            transferSubmission,
            ExecuteLendingSubmission(lendingSubmission),
            refund = submitManualRefundReceipt,
        )

    val catalogCommands =
        ExecuteCatalogCommand(
            commitPort = store,
            requestIdSource = UuidV7CatalogManagementRequestIdSource(UuidV7Generator(::secureRandomBytes)),
            entityIdSource = UuidV7CatalogEntityIdSource(UuidV7Generator(::secureRandomBytes)),
            categoryReferenceProbe = store,
        )
    val snapshotQuery = QueryCatalogSnapshot(store)

    // P7-04.A/B (D-146): the import spine store comes from the handle's platform-configured
    // connection (the driver is private to the data-assembly handle); the intake id source
    // is the production UUIDv7 id source (R-Q09-2: ids are minted only inside the store's
    // winning claim transaction); the candidate audit-time source is the injected LedgerClock
    // (the processing clock supplies processing times only, never source times). The session
    // factory mints one fresh opaque UUIDv7 handle per file pick (R-Q09-1) — a new session
    // per pick, never shared across concurrent dispatches.
    val importIntakeGenerator = UuidV7Generator(::secureRandomBytes)
    val executeImportIntake =
        ExecuteImportIntake(
            commitPort = handle.importSpineStore,
            idSource = UuidV7ImportIntakeIdSource(UuidV7Generator(::secureRandomBytes)),
            fingerprint = ImportContentFingerprint(),
        )
    val importSessionStore = SqlDelightImportSessionItemStore(database)
    val importFileIntake =
        JvmImportFileIntake(
            ledgerId = ledgerId,
            executeIntake = executeImportIntake,
            candidateGeneratedAt = { ledgerClock.now().toString() },
            sessionItems = importSessionStore,
        )
    // P7-04.C (D-146; spec sections 4.5/6.1): the import review read surface over the same
    // database — the adapter over the handle's platform-configured connection, the three read
    // use cases, and the core duplicate-review use case (commit port = the spine store) with a
    // per-intent UUIDv7 id mint: a fresh requestId/reviewId/historyId triple for every review
    // intent (R-Q09-2; claim-gated, replay/conflict paths never consume ids).
    val importReviewReadAdapter = SqlDelightImportReviewReadAdapter(database)
    val importReviewIdGenerator = UuidV7Generator(::secureRandomBytes)
    val importDuplicateReview = ReviewImportDuplicateCandidate(commitPort = handle.importSpineStore)
    // D-372 batch 2c: the candidate-repair route append over the same connection, with one fresh
    // UUIDv7 request id per append intent.
    val importRouteStore = SqlDelightImportRouteStore(database)
    val importRouteRequestIdGenerator = UuidV7Generator(::secureRandomBytes)
    // D-372 batch 4: the route-replacement surface on the SAME platform-configured connection the
    // transaction detail reads. The preview/resolver adapters are driver-free reads over the
    // handle's database; the commit port is the typed store the handle created from its private
    // driver; the request id and the formal version/posting ids come from two INDEPENDENT UUIDv7
    // generators (never the batch-2c route-append or import-confirm counters). The commit port is
    // claim-first, so one explicit confirmation consumes exactly one request id and one four-id
    // allocation, and the resolver receives the frozen request itself, never a re-derivation.
    val importRouteReplacementPreview = SqlDelightImportRouteReplacementPreviewAdapter(database)
    val importRouteReplacementRequestIdGenerator = UuidV7Generator(::secureRandomBytes)
    val importRouteReplacementIdSource = UuidV7ImportRouteReplacementIdSource(UuidV7Generator(::secureRandomBytes))
    val replaceImportRoute = ReplaceConfirmedImportRoute(handle.importRouteReplacementStore)
    val resolveRouteReplacementCommitStatus =
        ResolveImportRouteReplacementCommitStatus(
            SqlDelightImportRouteReplacementCommitStatusAdapter(database),
        )
    // D-372 batch 5: the shared host's persisted draft/selection/mapping ports over the same
    // connection, mirroring the desktop root so both products restore the same pending work.
    val importDecisionDraftStore = SqlDelightImportDecisionDraftStore(database)
    val importSessionSelectionStore = SqlDelightImportSessionSelectionStore(database)
    val importMappingStore = SqlDelightImportMappingStore(database)
    // D-376 batch 2: the bounded preview store (account links, merchant memory, session prefill
    // reads) over the SAME connection, and the lazy fallback creator over the catalog authority
    // and the already-wired catalog command surface.
    val importPreviewStore = SqlDelightImportPreviewStore(database)
    val ensureImportFallbackCategory = EnsureImportFallbackCategory(store, catalogCommands)
    // D-372 batch 5 (seam C1): the whole-batch undo over the handle's same connection, mirroring
    // the desktop root. The refund dependency is the batch-3 owner's ledger-wide relation, read
    // ONCE per attempt through the adapter beside SqlDelightEffectiveRefunds; the store keeps its
    // claim-first command and appends every member's void fact in that one transaction. The
    // request id and the per-member void ids come from two independent UUIDv7 mints, and the void
    // ids are allocated inside the commit only after every gate passed.
    val importSessionUndoStore =
        SqlDelightImportSessionUndoStore(
            database,
            sessionUndoRefundDependencyReader(SqlDelightEffectiveRefunds(database)),
            ledgerClock,
        )
    val previewImportSessionUndo = PreviewImportSessionUndo(importSessionUndoStore)
    val importSessionUndoRequestIdGenerator = UuidV7Generator(::secureRandomBytes)
    val importSessionUndoVoidIdGenerator = UuidV7Generator(::secureRandomBytes)
    val importSessionUndoIdSource =
        ImportSessionUndoIdSource { count ->
            List(count) {
                ImportSessionUndoVoidIds(
                    memberRequestId = RequestId(importSessionUndoVoidIdGenerator.next()),
                    confirmationId = ConfirmationId(importSessionUndoVoidIdGenerator.next()),
                    factId = importSessionUndoVoidIdGenerator.next(),
                )
            }
        }
    val executeImportSessionUndo = ExecuteImportSessionUndo(importSessionUndoStore, importSessionUndoIdSource)
    // P7-04.D (D-146; spec section 9 P7-04.D row): the per-kind ConfirmImportCandidate wiring
    // over the handle's platform-configured spine store — commitPort = the spine store, an
    // ImportCommitIds mint with the kind's frozen posting count (the shape-gated 3/2 split),
    // the existing per-kind formal factories and the catalog. The set is built FRESH on every
    // dispatch run (the facade calls this factory per run) so the frozen use case's
    // construction-time catalog parameter is always the CURRENT catalog — the manual-flow V-2
    // admission precedent (fresh admission data per write attempt). The credit kinds share one
    // CreditFlowFormalFactory (the direct/refund/repayment variants dispatch on the
    // decision-fields type, exactly like the core's confirm kind gate); its refund
    // original-expense reader resolves through the P7-03 read model. The transfer direction
    // gate observes the ledger's seed real asset account (the demo composition's single payment
    // account; the wallet/bank factory variants share the identical predicate and differ only
    // in the observed account identity).
    val importCommitIdGenerator = UuidV7Generator(::secureRandomBytes)
    val importConfirmRequestIdGenerator = UuidV7Generator(::secureRandomBytes)
    val importConfirmUseCasesFactory: () -> ImportConfirmUseCaseSet = {
        val currentCatalog = store.loadCurrent(ledgerId) ?: authority.catalog
        val creditFormalFactory =
            CreditFlowFormalFactory(currentCatalog, importCreditRefundOriginalExpenseProvider(session.queryTransactionDetail))
        val twoPostingIds = UuidV7ImportCommitIdSource(importCommitIdGenerator, postingCount = 2)
        val threePostingIds = UuidV7ImportCommitIdSource(importCommitIdGenerator, postingCount = 3)
        ImportConfirmUseCaseSet(
            ordinaryFlow = ConfirmImportCandidate(handle.importSpineStore, twoPostingIds, OrdinaryFlowFormalFactory(currentCatalog), currentCatalog),
            transferFlow =
                ConfirmImportCandidate(
                    handle.importSpineStore,
                    twoPostingIds,
                    TransferFlowFormalFactory(currentCatalog, AccountId(DEFAULT_MANAGEABLE_ACCOUNT_ID)),
                    currentCatalog,
                ),
            creditExpense = ConfirmImportCandidate(handle.importSpineStore, twoPostingIds, creditFormalFactory, currentCatalog),
            creditRepayment = ConfirmImportCandidate(handle.importSpineStore, twoPostingIds, creditFormalFactory, currentCatalog),
            mixedPayment = ConfirmImportCandidate(handle.importSpineStore, threePostingIds, MixedPaymentFlowFormalFactory(currentCatalog), currentCatalog),
            // D-372 batch 3 C1: the linked asset-refund confirmation. Same store, the two-posting
            // mint (destination asset leg + inherited expense leg) and the refund factory, which
            // re-reads the original and inherits its exact category; the store derives and
            // verifies the original inside its own transaction before this factory runs.
            refundReceipt = ConfirmImportCandidate(handle.importSpineStore, twoPostingIds, RefundReceiptFormalFactory(currentCatalog), currentCatalog),
        )
    }
    // P7-05.B/C (D-156/D-158 slice 1b): the correction and void/restore product surface. The
    // commit ports come from the handle's platform-configured connection (the driver stays
    // private to the data-assembly handle), the id sources are the production UUIDv7 mints
    // (claim-gated: replays and identity conflicts consume no ids, though the correction/restore
    // path may discard ids minted before a lost CAS or an in-plan rejection), and the catalog
    // admission reader is the same store the manual flows revalidate against. The two
    // snapshot-aware resolvers read the same read adapter as the P7-03/P7-04 read surface.
    val executeCorrectTransactionVersion =
        ExecuteCorrectTransactionVersion(
            commitPort = handle.correctionCommitPort,
            idSource = UuidV7TransactionCorrectionIdSource(UuidV7Generator(::secureRandomBytes)),
            admissionReader = store,
        )
    val voidFactIdSource = UuidV7TransactionVoidFactIdSource(UuidV7Generator(::secureRandomBytes))
    val executeVoidTransaction =
        ExecuteVoidTransaction(
            commitPort = handle.voidCommitPort,
            idSource = voidFactIdSource,
            clock = ledgerClock,
        )
    val executeRestoreTransaction =
        ExecuteRestoreTransaction(
            commitPort = handle.voidCommitPort,
            idSource = voidFactIdSource,
            clock = ledgerClock,
            admissionReader = store,
        )
    // P7-07 07.D (D-184; spec sections 4/5/5.1): the budget surface on the same
    // platform-configured connection — the 07.B claim-first write, the bounded month read
    // (ONE MonthlyContributionReadPort read folded once over every configured scope) and the
    // current-revision reader a setLimit/close needs. The config-reader lambda adapts the
    // store's canonical month-key read to the application port (ledger-data keeps
    // kotlinx-datetime TEST-only). The expected catalog version resolves from the session's
    // current authority, so a read whose snapshot generation differs fails typed (ruling B).
    val budgetStore = handle.budgetStore
    val saveBudgetConfiguration =
        SaveBudgetConfiguration(
            commitPort = budgetStore,
            requestIdSource = UuidV7BudgetRequestIdSource(UuidV7Generator(::secureRandomBytes)),
            budgetIdSource = UuidV7BudgetIdSource(UuidV7Generator(::secureRandomBytes)),
            catalogReader = store,
            clock = ledgerClock,
        )
    val queryBudgetMonth =
        QueryBudgetMonth(
            readPort = SqlDelightMonthlyContributionReadAdapter(database, store),
            authorityReader = budgetStore,
            configReader =
                BudgetMonthConfigReader { configLedgerId, configMonth ->
                    budgetStore.configsForMonth(configLedgerId, budgetMonthConfigKey(configMonth))
                },
        )
    // P7-09 09.C (D-225 Q20; spec section 6.2): the monthly-widget snapshot read. It reuses the
    // SAME bounded contribution port the budget month read uses (one read + one P7-03 fold, never a
    // second money formula, never the whole-ledger path) and the graph's reporting clock.
    val queryWidgetMonthlySnapshot =
        QueryWidgetMonthlySnapshot(
            readPort = SqlDelightMonthlyContributionReadAdapter(database, store),
            clock = ledgerClock,
        )
    // P8-05 批 b (D-331 spec sections 4 批 b / D-E12): the GRAPH-LOCAL half of the readable-export
    // use-case factory — everything that lives on this graph (the session's bounded page source
    // (D-268), the session's CURRENT authoritative catalog — rebuilt by refreshCatalog, the real
    // SQLDelight lineage reader (D-E6) and the graph's clock, whose Shanghai wall-clock date names
    // the suggested file) built per RUN (never shared across concurrent runs). The controller's
    // binding supplies the two composition-level pieces: the sheet-writer bridge over the readable
    // export's own CreateDocument port (D-E12) and the operation-lease bridge over the owner
    // (D-E11). Nothing runs at wiring time; everything runs inside the use case's own lease.
    val readableExportFactory: ReadableExportGraphFactory =
        { writerProvider, leasePort, cancellation, progressListener ->
            ReadableLedgerExport(
                leasePort = leasePort,
                flowPage = session.queryLedgerFlowPage,
                creationEntries = SqlDelightCreationEntryBatchReader(database),
                catalogProvider = { session.authority.catalog },
                writerProvider = writerProvider,
                clock = ledgerClock,
                cancellation = cancellation,
                progressListener = progressListener,
            )
        }
    // P7-08 08.C (spec sections 5.1-5.5): the bounded filter/accumulation read surface and the
    // catalog-item command surface, on the handle's platform-configured stores (the same
    // connection every owner binds to). The read adapter carries BOTH ports; its generation
    // gate compares the dedicated catalog_item_version counter inside one read snapshot. The
    // command source's request-id and item-id counters are the 08.A owner's own.
    val tagMerchantFilterReadAdapter =
        SqlDelightTagMerchantFilterReadAdapter(
            database = database,
            accountCatalogReader = store,
            tagMerchantCatalogReader = handle.tagMerchantCatalogStore,
        )
    val queryTagMerchantFilterPage = QueryTagMerchantFilterPage(tagMerchantFilterReadAdapter)
    val queryMerchantAccumulation = QueryMerchantMonthlyAccumulation(tagMerchantFilterReadAdapter)
    // P8-02 i2a (D7-7; spec sections 2.1/2.3): the search read surface — one bounded keyset page
    // plus the same condition group's "共 N 笔" count per read, on the handle's platform-configured
    // stores. The keyword's two name arms resolve through the catalog readers above and the
    // mandatory window through the injected clock, so no new read port is invented here.
    val querySearchPage =
        QuerySearchPage(
            readPort = SqlDelightSearchReadAdapter(database),
            catalogReader = store,
            tagMerchantCatalogReader = handle.tagMerchantCatalogStore,
            clock = ledgerClock,
        )
    val executeTagMerchantCommand =
        ExecuteTagMerchantCommand(
            commitPort = handle.tagMerchantCatalogStore,
            requestIdSource = UuidV7TagMerchantRequestIdSource(UuidV7Generator(::secureRandomBytes)),
            idSource = UuidV7CatalogItemIdSource(UuidV7Generator(::secureRandomBytes)),
            referenceProbe = handle.tagMerchantCatalogStore,
        )
    val facade =
        P503LedgerFacade(
            ledgerId = ledgerId,
            currency = currency,
            catalog = authority.catalog,
            parseAmount = ParseManualExpenseAmount(),
            parseOccurredAt = ParseManualExpenseOccurredAt(),
            baseOptionsProvider = session.optionsProvider,
            baseQueryCurrentState = session.queryCurrentState,
            resolveCommitStatus = resolver,
            submitExpense = submission,
            requestIdSource = requestIdSource,
            ledgerClock = ledgerClock,
            baseSummarizeActivity = session.summarizeActivity,
            // P7-02.A typed entry surface.
            submitEntry = entrySubmission,
            submitIncome = incomeSubmission,
            resolveIncomeCommitStatus = incomeResolver,
            incomeRequestIdSource = incomeRequestIdSource,
            baseIncomeOptionsProvider = session.incomeOptionsProvider,
            resolveTransferCommitStatus = transferResolver,
            transferRequestIdSource = transferRequestIdSource,
            baseTransferOptionsProvider = session.transferOptionsProvider,
            resolveLendingCommitStatus = lendingResolver,
            lendingRequestIdSource = lendingRequestIdSource,
            baseLendingOptionsProvider = session.lendingOptionsProvider,
            lendingPositions = counterpartyStore,
            counterpartyCommands = counterpartyCommands,
            // P7-02.D: the manual pin preference surface.
            entryPreferences = entryPreferenceStore,
            // P7-01.D: management reads the same session and refreshes it after every command.
            catalogSnapshot = { snapshotQuery.query(ledgerId) },
            executeCatalogCommand = catalogCommands,
            refreshCatalog = { session.refresh() },
            // P7-03.C/D: the ledger-view read surface on the same authoritative session.
            baseQueryLedgerEntryRows = session.queryLedgerEntryRows,
            baseQueryLedgerFlowPage = session.queryLedgerFlowPage,
            baseQueryMonthlyActivity = session.queryMonthlyActivity,
            baseQueryTransactionDetail = session.queryTransactionDetail,
            baseQueryTransactionVersionHistory = session.queryTransactionVersionHistory,
            catalogSession = session,
            // P7-04.A/B (D-146): the import surface — the SAF pick port and the jvmMain
            // intake orchestration on the same ledger; the P7-04.C host consumes both
            // through the facade to build the typed intake input.
            importFilePickPort = importFilePickPort,
            importFileIntake = importFileIntake,
            // D-372 batch 5: the management read over the same session rows the intake
            // writes, so the entry lists exactly what this ledger persisted.
            importSessionManagement = importSessionStore,
            importPlatformKind = ImportPlatformKind.ANDROID,
            importIntakeSessionFactory = { ImportIntakeSessionIdentity.forFilePick(importIntakeGenerator) },
            // P8-04 i4 (D-18 supply seam): the per-dispatch authoritative catalog — the supplier
            // reads the session's CURRENT authority, so every intake dispatch (invoked inside the
            // lease) sees the fresh post-refresh snapshot, never a construction-time stale one.
            importIntakeCatalog = { session.authority.catalog },
            // P8-04 i1 (D-11): the template save port + its outcome channel — the Android
            // CreateDocument adapter beside the pick port; nullable so test/instrumented graph
            // builds (which omit both) keep compiling with the surface simply absent.
            importTemplateTargetPort = importTemplateTargetPort,
            importTemplateResultChannel = importTemplateChannel,
            // P7-09 09.A closed loop (spec sections 2.3/4; D-225): the retained-share source port —
            // the Android implementation over the process-scoped registry. Null on pre-P7-09.A call
            // sites that build a graph without a share surface (tests/instrumented helpers).
            shareImportSource = shareImportSource,
            // P7-04.C: the review read surface + the duplicate-review use case + its id mint +
            // the shared pick-result channel (the SAF onResult above delivers into it).
            baseQueryImportReviewRows = QueryImportReviewRows(importReviewReadAdapter),
            baseQueryImportCandidateDetail = QueryImportCandidateDetail(importReviewReadAdapter),
            baseQueryImportDuplicateReviews = QueryImportDuplicateReviews(importReviewReadAdapter),
            // P7-05: the session-level batch read behind the 整组确认页 enumeration.
            baseQueryImportDuplicateReviewsForSession = QueryImportDuplicateReviewsForSession(importReviewReadAdapter),
            // B6 group-card paging batch (D-280): the keyset-paged read + whole-group count
            // behind the paged 整组确认页 enumeration (the host's batch branch requires all three).
            baseQueryImportDuplicateReviewsForSessionPage = QueryImportDuplicateReviewsForSessionPage(importReviewReadAdapter),
            // P7-04 B1/B4 windowed read (D-5/D-6): the member-major page read behind the group
            // card's member source, so the card no longer depends on how much of the review list
            // the intake landing loaded.
            baseQueryImportDuplicateReviewsForSessionMemberPage = QueryImportDuplicateReviewsForSessionMemberPage(importReviewReadAdapter),
            baseCountImportDuplicateCandidatesForSession = CountImportDuplicateCandidatesForSession(importReviewReadAdapter),
            importDuplicateReview = importDuplicateReview,
            importDuplicateReviewIds = {
                ImportDuplicateReviewIds(
                    ImportRequestId(importReviewIdGenerator.next()),
                    ImportDuplicateReviewId(importReviewIdGenerator.next()),
                    ImportStatusHistoryId(importReviewIdGenerator.next()),
                )
            },
            importPickResultChannel = importPickChannel,
            // P7-04.D: the batch confirmation surface — the per-kind confirm use case factory
            // (fresh catalog per dispatch run) and the per-item requestId mint (a fresh UUIDv7
            // per item, minted once per authorization intent by the host).
            importConfirmUseCases = importConfirmUseCasesFactory,
            importConfirmRequestIdSource = { importConfirmRequestIdGenerator.next() },
            replaceImportCandidateRoute = ReplaceImportCandidateRoute(importRouteStore),
            importRouteRequestIdSource = { importRouteRequestIdGenerator.next() },
            // D-372 batch 4: the route-replacement five-field surface. The preview and resolver
            // are read-only adapters over the same database the transaction detail reads; the
            // commit is the claim-first store from the handle; the request id and formal ids are
            // two independent UUIDv7 mints. All five fields are wired so the host's composite
            // probe opens the entry and a lost commit's Unknown state is always checkable by hand.
            importRouteReplacementPreview = importRouteReplacementPreview,
            replaceImportRoute = replaceImportRoute,
            importRouteReplacementIdSource = importRouteReplacementIdSource,
            importRouteReplacementRequestIdSource = { importRouteReplacementRequestIdGenerator.next() },
            resolveRouteReplacementCommitStatus = resolveRouteReplacementCommitStatus,
            importDecisionDraft = importDecisionDraftStore,
            importSessionSelection = importSessionSelectionStore,
            importMapping = importMappingStore,
            // D-376 batch 2: the preview prefill / account-linking seams over the same store.
            importAccountLinkRead = importPreviewStore,
            importAccountLinkWrite = importPreviewStore,
            importMerchantMemory = importPreviewStore,
            importFallbackCategory = ensureImportFallbackCategory,
            importSessionPrefillRead = importPreviewStore,
            // D-376 batch 3A: the latest effective imported month for the HIG completion/home.
            importLatestMonth = importPreviewStore,
            // D-372 batch 5 (seam C1): all three undo entries are real here too, so the opened
            // session's whole-batch undo is reachable from the product path instead of hidden.
            importSessionUndoPreview = previewImportSessionUndo,
            importSessionUndoCommit = executeImportSessionUndo,
            importSessionUndoRequestIdSource = { importSessionUndoRequestIdGenerator.next() },
            // A-PERF (P7-04 read-governance batch, spec section 2.1): the shared
            // intake-completion statistics refresh — the handle's controlled driver entry,
            // invoked by the shared P503App host pipeline off the UI thread right after the
            // intake transaction (the ~10x row-growth trigger point).
            // A-PERF rework 3: the intake-completion trigger runs the explicit full-schema
            // ANALYZE (PRAGMA optimize does not grant first-time analysis to tables without a
            // stat1 planning history — the device-evidenced stuck list).
            importIntakeStatisticsRefresh = handle::runFullAnalyze,
            // P7-05.B/C (D-156/D-158 slice 1b): the correction/void/restore surface. The
            // recycle-bin read follows the catalog session (it is rebuilt by refreshCatalog like
            // queryTransactionDetail), so restore revalidation and dependency names stay on the
            // current authoritative version.
            correctTransactionVersion = executeCorrectTransactionVersion,
            voidTransaction = executeVoidTransaction,
            restoreTransaction = executeRestoreTransaction,
            resolveCorrectionCommitStatus = ResolveTransactionCorrectionCommitStatus(readAdapter),
            resolveVoidCommitStatus = ResolveTransactionVoidCommitStatus(readAdapter),
            baseQueryRecycleBin = session.queryRecycleBin,
            // P7-07 07.D: the budget surface (read + write + revision reader + session version).
            queryBudgetMonth = queryBudgetMonth,
            saveBudgetConfiguration = saveBudgetConfiguration,
            budgetAuthorityReader = budgetStore,
            budgetExpectedCatalogVersion = { session.authority.catalogVersion },
            // P7-09 09.C (D-225 Q20; spec section 6.2): the monthly-widget snapshot surface on the
            // same session version the budget read uses, so a widget read whose catalog generation
            // differs from the authoritative session fails closed (never an incoherent amount).
            queryWidgetMonthlySnapshot = queryWidgetMonthlySnapshot,
            widgetExpectedCatalogVersion = { session.authority.catalogVersion },
            // P7-08 08.B-2 (spec sections 4.1/4.4): the tag/merchant selection surface and the
            // annotation-edit command. The reads share the handle's platform-configured stores
            // (the same connection the other owners bind to); the request id source is the
            // INDEPENDENT annotation counter (spec section 3.1 — never the manual-expense counter).
            tagMerchantCatalogReader = { handle.tagMerchantCatalogStore },
            // P7-08 08.C: the filter/accumulation reads and the catalog-item command surface.
            // The expected generation resolves from the tag/merchant authority itself (the
            // adapter re-compares it inside its single read snapshot, so a write landing
            // between request assembly and the read fails typed — never a stale page).
            queryTagMerchantFilterPage = queryTagMerchantFilterPage,
            queryMerchantAccumulation = queryMerchantAccumulation,
            tagMerchantExpectedCatalogItemVersion = { handle.tagMerchantCatalogStore.load(ledgerId)?.catalogItemVersion },
            executeTagMerchantCommand = executeTagMerchantCommand,
            transactionAnnotationReader = handle.annotationStore,
            updateTransactionAnnotation =
                UpdateTransactionAnnotation(
                    commitPort = handle.annotationStore,
                    requestIdSource = annotationRequestIdSource,
                    clock = ledgerClock,
                ),
            annotationRequestIdSource = annotationRequestIdSource,
            // P8-03 i2b (D-312; spec sections 2.2/4): the manual refund-receipt surface.
            readManualRefundCandidates = readManualRefundCandidates,
            resolveManualRefundCommitStatus = resolveManualRefundCommitStatus,
        )
    // A-PERF (spec section 2.1): the Android bootstrap-completion trigger point — the graph is
    // built (catalog bootstrap done), so SQLite's official open-time pattern runs once here, in
    // the background (the graph build itself is on the UI thread inside the startup controller;
    // PRAGMA optimize must not add its cost to first frame). A daemon one-shot thread is the
    // minimal background surface at this composition-root layer; a refresh failure never
    // surfaces to the user (statistics are a planner concern, zero product semantics).
    // D-203 startup trace: graph assembly complete (facade and use cases wired).
    StartupTrace.emit("graph.assembled")
    kotlin.concurrent.thread(isDaemon = true, name = "ul-query-statistics-optimize") {
        // D-203 startup trace: the background statistics-refresh window (the suspect lane).
        StartupTrace.emit("optimize.thread begin")
        val optimizeOutcome = runCatching { handle.runQueryStatisticsOptimize() }
        StartupTrace.emit("optimize.thread end ok=${optimizeOutcome.isSuccess}")
    }
    return CloseableLedgerGraph(
        facade,
        handle::close,
        session,
        catalogCommands,
        handle::runQueryStatisticsOptimize,
        handle::runFullAnalyze,
        snapshotPort = snapshotPort,
        accountReconciliationRead = accountReconciliationRead,
        proposeReconciliationCandidates = proposeReconciliationCandidates,
        bindReconciliationEvidence = bindReconciliationEvidence,
        confirmReconciliationLink = confirmReconciliationLink,
        querySearchPage = querySearchPage,
        readableExportFactory = readableExportFactory,
    )
}

private val secureRandom = SecureRandom()

private fun secureRandomBytes(count: Int): ByteArray = ByteArray(count).also(secureRandom::nextBytes)

/**
 * P7-06 06.B (D-177; spec section 3.5 phase 2): posts [block] onto the process main looper. SAF
 * `ActivityResultLauncher.launch` is main-thread only, while the export use case runs on a
 * background dispatcher; this is the hop that makes the launch legal. When already on the main
 * thread the block runs inline (the desktop chooser's own `EventQueue.isDispatchThread` precedent).
 * A dead looper surfaces as a thrown `RuntimeException`, which the target port treats as a
 * cancelled choice rather than a crash.
 */
internal fun mainThreadPoster(): (() -> Unit) -> Unit {
    val handler = android.os.Handler(android.os.Looper.getMainLooper())
    return { block ->
        dispatchToMainThread(
            onMainLooper = android.os.Looper.myLooper() === android.os.Looper.getMainLooper(),
            post = { block -> handler.post(block) },
            block = block,
        )
    }
}

/**
 * P7-09 09.0 (spec section 6.3; D-225 Q19 P1): builds the ONE Android startup controller for the
 * PROCESS, from an application context and the Activity-composition SAF launcher slot.
 *
 * This is the same wiring the composition used to build inside its `remember(context)` block, moved
 * out so a NON-composition entry (a widget receiver, a shortcut cold start) reaches the SAME owner
 * instead of opening a graph of its own or calling the bootstrap/migrate builder. The SAF launchers
 * stay Activity-scoped: they are read from [safSlot] at launch time (the composition re-points them
 * on every composition), and the blocking ledger open does NOT depend on them (the slot is only
 * consulted by the pick/target/source ports when a pick is actually launched).
 *
 * The blocking open runs on [Dispatchers.IO] and the state writes on a process-lifetime main
 * dispatcher, so the open never blocks the process's main thread regardless of which entry
 * triggered it.
 */
internal fun buildAndroidStartupController(
    context: android.content.Context,
    safSlot: AndroidSafLaunchSlot,
    // P7-09 09.A (spec sections 2.3/4; D-225): the process-scoped retained-share registry the
    // composition root reads through the [ShareImportSourcePort]. Defaulted so a test/helper that
    // builds a controller without a share surface keeps compiling (the closed loop is then absent).
    shareImportRegistry: ShareImportSourceRegistry<Uri> = ShareImportSourceRegistry(),
): AndroidStartupController {
    val importPickChannel = ImportFilePickResultChannel()
    // P8-04 i1 (D-11): the template download's typed outcome channel (the pick-channel shape).
    val importTemplateChannel = ImportTemplateResultChannel()
    val shareImportSource = androidShareImportSourcePort(shareImportRegistry, context.contentResolver)
    val importFilePickPort =
        AndroidImportFilePickPort<Uri>(
            launchOpenDocument = { mimeFilters -> safSlot.launchOpenDocument?.invoke(mimeFilters) ?: throw IllegalStateException("no import SAF launcher registered") },
            resolveMetadata = { uri -> resolveSafFileMetadata(context.contentResolver, uri) },
            openInputStream = { uri -> context.contentResolver.openInputStream(uri) },
            onResult = importPickChannel::deliver,
        )
    safSlot.deliverOpenDocumentResult = { uri -> importFilePickPort.onOpenDocumentResult(uri) }
    val mainThreadPoster = mainThreadPoster()
    val databasePath = context.getDatabasePath(LEGACY_ANDROID_DATABASE_NAME)
    val (hostDirectory, _) = androidStableStoragePaths(databasePath)
    val fileSystem = AndroidLedgerFileSystem(backupHeapCaptureHook(context))
    val layout = ledgerStorageLayout(fileSystem, hostDirectory)
    val backupTargetPort =
        AndroidBackupTargetPort<Uri>(
            postToMainThread = mainThreadPoster,
            launchCreateDocument = { name -> safSlot.launchCreateDocument?.invoke(name) ?: throw IllegalStateException("no backup SAF launcher registered") },
            openOutputStream = { uri -> context.contentResolver.openOutputStream(uri) },
        )
    safSlot.deliverCreateDocumentResult = { uri -> backupTargetPort.onCreateDocumentResult(uri) }
    // P8-05 批 b (D-331 spec D-E12): the readable export's own CreateDocument port — the same
    // latch shape beside the backup export's and the template's, with its OWN launcher slot pair
    // (the P8-04 template-port precedent) so the three SAF flows can never consume each other's
    // results. The suggested name rides the port class (D-E7 display shape).
    val readableExportTargetPort =
        AndroidReadableExportTargetPort<Uri>(
            postToMainThread = mainThreadPoster,
            launchCreateDocument = { name -> safSlot.launchReadableExportCreateDocument?.invoke(name) ?: throw IllegalStateException("no readable-export SAF launcher registered") },
            openWriter = { uri -> context.contentResolver.openOutputStream(uri)?.let(::safTargetWriter) },
        )
    safSlot.deliverReadableExportCreateDocumentResult = { uri -> readableExportTargetPort.onCreateDocumentResult(uri) }
    // P8-04 i1 (D-11): the import-template save port — the CreateDocument flow beside the backup
    // export's, generating the template bytes from jvmMain and writing them to the SAF target.
    val importTemplateTargetPort =
        AndroidImportTemplateTargetPort<Uri>(
            postToMainThread = mainThreadPoster,
            launchCreateDocument = { name -> safSlot.launchTemplateCreateDocument?.invoke(name) ?: throw IllegalStateException("no template SAF launcher registered") },
            openOutputStream = { uri -> context.contentResolver.openOutputStream(uri) },
            onResult = importTemplateChannel::deliver,
        )
    safSlot.deliverTemplateCreateDocumentResult = { uri -> importTemplateTargetPort.onCreateDocumentResult(uri) }
    val legacyMainFile = androidStableStoragePaths(databasePath).second
    val restoreSourcePort =
        AndroidBackupSourcePort<Uri>(
            postToMainThread = mainThreadPoster,
            launchOpenDocument = { mimeTypes -> safSlot.launchRestoreSource?.invoke(mimeTypes) ?: throw IllegalStateException("no restore SAF launcher registered") },
            openInputStream = { uri -> context.contentResolver.openInputStream(uri) },
            sizeOf = { uri -> queryDocumentSize(context.contentResolver, uri) },
        )
    safSlot.deliverRestoreSourceResult = { uri -> restoreSourcePort.onOpenDocumentResult(uri) }
    val restoreWiring =
        AndroidRestoreWiring(
            fileSystem = fileSystem,
            layout = layout,
            sourcePort = restoreSourcePort,
            legacyMainFile = legacyMainFile,
        )
    return AndroidStartupController(
        openDatabase = {
            openAndroidStableStorageLedger(context, importFilePickPort, importPickChannel, shareImportSource = shareImportSource, importTemplateTargetPort = importTemplateTargetPort, importTemplateChannel = importTemplateChannel)
        },
        openExplicitGeneration = { generation ->
            openAndroidExplicitGeneration(context, importFilePickPort, importPickChannel, generation, shareImportSource = shareImportSource, importTemplateTargetPort = importTemplateTargetPort, importTemplateChannel = importTemplateChannel)
        },
        startScope = processMainDispatcher(),
        backgroundDispatcher = Dispatchers.IO,
        backupWiring = AndroidBackupWiring(fileSystem, layout, backupTargetPort, readableExportTargetPort),
        restoreWiring = restoreWiring,
    )
}

/**
 * P7-09 09.0 (spec section 6.3): a process-lifetime main-dispatcher [CoroutineScope] for the
 * process-scoped controller's state writes. A `SupervisorJob` + `Dispatchers.Main` scope never
 * cancels with any composition, matching the holder's process lifecycle; the state writes it
 * carries are `mutableStateOf` writes observed by whatever composition is currently attached.
 */
internal fun processMainDispatcher(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

/**
 * P3-L fix (06.B review): the pure dispatch decision of [mainThreadPoster], extracted so it is
 * JVM-testable without android.os (the poster's actual Handler is an android.jar stub off-device).
 * On the main looper the block runs inline; otherwise it is handed to [post]. The production poster
 * passes `Handler(getMainLooper())::post`; the tests pass a recording poster.
 */
internal fun dispatchToMainThread(
    onMainLooper: Boolean,
    post: (() -> Unit) -> Unit,
    block: () -> Unit,
) {
    if (onMainLooper) {
        block()
    } else {
        post(block)
    }
}

/**
 * DEF-EXPORT-OOM (D-269 item 7): the opt-in ART heap-dump hook handed to the production
 * [AndroidLedgerFileSystem]. The gates live in [heapCaptureEnabled] (debuggable build AND an
 * operator-created sentinel, resolved once here) and [heapCaptureDue] (heap above 49% of the limit,
 * evaluated per chunk), so a release build — where `FLAG_DEBUGGABLE` is clear — never captures, and
 * the hook itself never throws. Returns null for a null context or an un-opted-in build, leaving the
 * adapter with no hook at all.
 *
 * SCOPE (deliberate): this instance is the one the composition root also passes to
 * `AndroidRestoreWiring`, so a sentinel build samples EVERY bounded read — the export's snapshot
 * passes AND the restore preflight's container/digest/migration passes. The broader sampling is
 * wanted: the same fixed request also fails on the restore leg (the 60,456,988-byte OOM in the A06
 * run), so an export-only hook would miss half the evidence. No product read is altered; the hook
 * only decides whether to dump.
 */
internal fun backupHeapCaptureHook(context: android.content.Context?): (() -> Unit)? = BackupHeapCapture.resolveHook(context)
