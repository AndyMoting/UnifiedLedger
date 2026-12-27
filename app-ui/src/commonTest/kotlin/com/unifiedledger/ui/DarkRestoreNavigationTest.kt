package com.unifiedledger.ui

import com.unifiedledger.application.EntryType
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.P806CalendarView
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.shell.CalendarController
import com.unifiedledger.ui.shell.CalendarMonthResult
import com.unifiedledger.ui.shell.CalendarReadResult
import com.unifiedledger.ui.shell.DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE
import com.unifiedledger.ui.shell.DARK_RESTORE_ENTRY_DRAFT_BLOCKED_MESSAGE
import com.unifiedledger.ui.shell.DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE
import com.unifiedledger.ui.shell.DarkBackupRestoreController
import com.unifiedledger.ui.shell.DarkImportActivityState
import com.unifiedledger.ui.shell.DarkImportFormatOption
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.DarkMineUnknownState
import com.unifiedledger.ui.shell.DarkReadableExportController
import com.unifiedledger.ui.shell.DarkRestoreTerminalState
import com.unifiedledger.ui.shell.DarkShellBusyState
import com.unifiedledger.ui.shell.darkDecodeBatchItem
import com.unifiedledger.ui.shell.darkDecodeRestoreTerminalState
import com.unifiedledger.ui.shell.darkDecodeUnknownRequests
import com.unifiedledger.ui.shell.darkDecodeUnknownRouteRequests
import com.unifiedledger.ui.shell.darkEncodeRestoreTerminalState
import com.unifiedledger.ui.shell.darkRestoreTerminalMessage
import com.unifiedledger.ui.shell.darkShellBusyStateFromActivity
import com.unifiedledger.ui.shell.darkShellRestoreCommitTransition
import com.unifiedledger.ui.shell.darkShellShouldDeferExternalNavigation
import com.unifiedledger.ui.shell.darkShellShouldDrainDeferredNavigation
import com.unifiedledger.ui.shell.dispatchDarkMineSystemBack
import com.unifiedledger.ui.shell.launchGuardedMineLeave
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkRestoreNavigationTest {
    @Test
    fun calendarControllerRejectsAPreviousLedgerGenerationMonthResult(): Unit =
        runBlocking {
            val month = YearMonth(2026, 11)
            val staleResponse = CompletableDeferred<CalendarReadResult<P806CalendarView>>()
            val gateway = CalendarFakeGateway()
            gateway.monthAnswer = { _ -> staleResponse.await() }
            val controller = CalendarController(gateway, initialRecoveryGeneration = 1L, initialMonth = month)
            val job = launch { controller.loadMonth() }
            yield()
            controller.updateIdentity(
                newLedgerId = darkInsightsOtherLedgerId,
                newRecoveryGeneration = 2L,
            )
            assertEquals(darkInsightsOtherLedgerId, controller.ledgerId)
            assertEquals(2L, controller.recoveryGeneration)

            staleResponse.complete(
                CalendarReadResult.Ready(calendarViewWithCurrencies(month, listOf(darkInsightsCny))),
            )
            job.join()
            assertIs<CalendarMonthResult.Loading>(controller.monthResult)
        }

    @Test
    fun backAndLeaveGuardsBlockWhileBackupOrRestoreIsBusy() =
        runBlocking {
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val gateway =
                DarkBackupFakeRestoreGateway(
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
    fun recoveryRequiredAndFailClosedStayVisibleWithoutFacadeAndBlockBackOrBusinessNavigation() =
        runBlocking {
            val summary = darkBackupSampleSummary()
            val token = darkBackupSampleToken(generation = 1)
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
                    DarkBackupFakeRestoreGateway(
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
    fun sameCandidateIdOldDraftCandidateAndUnknownDoNotSurviveLedgerGenerationSwitch() =
        runBlocking {
            val candidateId = ImportCandidateId("cand-same")
            val oldCategory = CategoryId("cat-old")
            val newCategory = CategoryId("cat-new")
            val oldItem = darkBackupSampleCandidate(candidateId, oldCategory)
            val gateway =
                DarkBackupMinimalImportGateway(
                    availableFormatList =
                        listOf(DarkImportFormatOption(ImportFormatId("wechat-xlsx"), "微信账单（XLSX）", available = true)),
                    pendingPage = darkBackupSamplePendingPage(oldItem),
                )
            val oldController = DarkMineController(gateway)
            oldController.loadPending()
            assertEquals(oldCategory, oldController.decisionFor(candidateId).categoryId)
            oldController.selectCategory(candidateId, CategoryId("cat-edited"))
            assertTrue(oldController.hasUnsavedDraftChanges)
            oldController.applyHoistedUnknownState(
                DarkMineUnknownState(
                    unknownRequests = mapOf(candidateId to darkBackupSampleConfirmRequest(candidateId, categoryId = CategoryId("cat-edited"))),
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
            gateway.pendingPage = darkBackupSamplePendingPage(darkBackupSampleCandidate(candidateId, newCategory))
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
            val item = darkBackupSampleCandidate(candidateId)
            val gateway =
                DarkBackupMinimalImportGateway(
                    availableFormatList =
                        listOf(DarkImportFormatOption(ImportFormatId("wechat-xlsx"), "微信账单（XLSX）", available = true)),
                    pendingPage = darkBackupSamplePendingPage(item),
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
                    unknownRequests = mapOf(candidateId to darkBackupSampleConfirmRequest(candidateId)),
                ),
            )
            assertFalse(unknownController.openBackupRestore())
            assertEquals(DarkMineStep.ENTRY, unknownController.step)
            assertEquals(DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE, unknownController.importMessage)

            val busyGateway =
                DarkBackupMinimalImportGateway(
                    availableFormatList =
                        listOf(DarkImportFormatOption(ImportFormatId("wechat-xlsx"), "微信账单（XLSX）", available = true)),
                    pendingPage = darkBackupSamplePendingPage(item),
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
            val summary = darkBackupSampleSummary()
            val token = darkBackupSampleToken(generation = 1)
            val backupGateway =
                DarkBackupFakeRestoreGateway(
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
