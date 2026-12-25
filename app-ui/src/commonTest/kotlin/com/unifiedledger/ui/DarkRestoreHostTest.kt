package com.unifiedledger.ui

import com.unifiedledger.ui.shell.DarkBackupRestoreController
import com.unifiedledger.ui.shell.DarkBackupRestoreHost
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.DarkReadableExportController
import com.unifiedledger.ui.shell.DarkRestoreTerminalState
import com.unifiedledger.ui.shell.DarkShellBusyState
import com.unifiedledger.ui.shell.darkShellRestoreTerminal
import com.unifiedledger.ui.shell.darkShellShouldDeferExternalNavigation
import com.unifiedledger.ui.shell.darkShellShouldDrainDeferredNavigation
import com.unifiedledger.ui.shell.dispatchDarkMineSystemBack
import com.unifiedledger.ui.shell.launchGuardedMineLeave
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkRestoreHostTest {
    @Test
    fun restoreConfirmHostSurvivesRecreationAndBlocksDuplicateStarts() =
        runBlocking {
            val summary = darkBackupSampleSummary()
            val token = darkBackupSampleToken(generation = 1)
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val gateway =
                DarkBackupFakeRestoreGateway(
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
            val summary = darkBackupSampleSummary()
            val token = darkBackupSampleToken(generation = 1)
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
                    DarkBackupFakeRestoreGateway(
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
                DarkBackupFakeRestoreGateway(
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
            val summary = darkBackupSampleSummary()
            val token = darkBackupSampleToken(generation = 1)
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
                    DarkBackupFakeRestoreGateway(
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
}
