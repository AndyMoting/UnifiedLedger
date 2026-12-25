package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.ui.shell.DARK_BACKUP_EXPORT_INTERRUPTED_NOTICE
import com.unifiedledger.ui.shell.DARK_RESTORE_PREFLIGHT_INTERRUPTED_NOTICE
import com.unifiedledger.ui.shell.DARK_TEMPLATE_DOWNLOAD_INTERRUPTED_NOTICE
import com.unifiedledger.ui.shell.DarkBackupRestoreController
import com.unifiedledger.ui.shell.DarkImportCandidateItem
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkImportConfirmResult
import com.unifiedledger.ui.shell.DarkImportFormatOption
import com.unifiedledger.ui.shell.DarkImportGateway
import com.unifiedledger.ui.shell.DarkImportIgnoreResult
import com.unifiedledger.ui.shell.DarkImportIntakeResult
import com.unifiedledger.ui.shell.DarkImportPendingPageResult
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.DarkReadableExportController
import com.unifiedledger.ui.shell.darkBackupExportInterruptedNotice
import com.unifiedledger.ui.shell.darkRestorePreflightInterruptedNotice
import com.unifiedledger.ui.shell.darkTemplateDownloadInterruptedNotice
import com.unifiedledger.ui.shell.dispatchDarkMineSystemBack
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkBackupLifecycleTest {
    @Test
    fun exportLifecycleValidatesPasswordClearsOnSuccessAndPropagatesCancel() {
        runBlocking {
            val started = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            var sawCancelSignal = false
            val gateway =
                DarkBackupFakeRestoreGateway(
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
            val summary = darkBackupSampleSummary()
            val token = darkBackupSampleToken(generation = 1)
            var committedCalls = 0
            val gateway =
                DarkBackupFakeRestoreGateway(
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
            val summary = darkBackupSampleSummary()
            val token = darkBackupSampleToken(generation = 1)
            var committedCalls = 0
            val gateway =
                DarkBackupFakeRestoreGateway(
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

        val fakeGateway = DarkBackupMinimalImportGateway(templateDownloadAvailable = true, launchTemplateResult = false)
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
    fun nonCommittedSwitchOutcomesNeverFireRestoreCommittedCallback() =
        runBlocking {
            val summary = darkBackupSampleSummary()
            val token = darkBackupSampleToken(generation = 1)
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
                    DarkBackupFakeRestoreGateway(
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
    fun closingBackupRestoreClearsSecretsAndPreflightButPreservesTerminalAndRunningConfirm() =
        runBlocking {
            val summary = darkBackupSampleSummary()
            val token = darkBackupSampleToken(generation = 1)
            val gateway =
                DarkBackupFakeRestoreGateway(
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
                DarkBackupFakeRestoreGateway(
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
                DarkBackupFakeRestoreGateway(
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
    fun templateDownloadSingleFlightReleasesOnEveryOutcomeAndReportsInterruption() {
        val gateway = DarkBackupMinimalImportGateway(templateDownloadAvailable = true, launchTemplateResult = true)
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
                DarkBackupMinimalImportGateway(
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
}
