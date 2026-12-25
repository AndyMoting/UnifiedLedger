package com.unifiedledger.ui

import com.unifiedledger.ui.shell.DarkRestoreTerminalState
import com.unifiedledger.ui.shell.LedgerLeaseDarkBackupRestoreGateway
import com.unifiedledger.ui.shell.LedgerLeaseDarkImportGateway
import com.unifiedledger.ui.shell.darkRestoreTerminalStateFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkBackupRestoreGatewayTest {
    @Test
    fun ledgerLeaseImportGatewayWiresTemplatePortAndUnsubscribesCleanly() {
        var writeCalls = 0
        val channel = ImportTemplateResultChannel()
        val facade =
            darkBackupFacadeWithTemplatePorts(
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
            assertTrue(bareGateway.confirmRestore(darkBackupSampleToken(generation = 1)) is BackupRestoreSwitchResult.Stale)
            assertEquals(0, bareOwner.inFlightLeaseCount)

            // Real confirm wiring: while confirm executes no operation lease is held by the gateway.
            val fixture = darkBackupRealConfirmFixture(seedStaging = false)
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val snapshotPath = darkBackupConfirmSnapshotFile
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
            val layout = ledgerStorageLayout(gatedFs, darkBackupConfirmHostDirectory)
            val leaseScope = LedgerLeaseScope(fixture.owner)
            leaseScope.restoreWiring = darkBackupRestoreHostWiring(fixture.owner, gatedFs, layout)
            val gateway = LedgerLeaseDarkBackupRestoreGateway(leaseScope)
            val confirmJob = async { gateway.confirmRestore(darkBackupRestoreToken(generation = 1)) }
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
            val exportFixture = darkBackupRealConfirmFixture(seedStaging = false)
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
            val preflightFixture = darkBackupRealConfirmFixture(seedStaging = false)
            val preflightScope = LedgerLeaseScope(preflightFixture.owner)
            preflightScope.restoreWiring =
                RestoreHostWiring(
                    preflight =
                        darkBackupPreflightUseCase(
                            preflightFixture.owner,
                            preflightFixture.fileSystem,
                            preflightFixture.layout,
                        ) {
                            throw CancellationException("preflight-cancelled")
                        },
                    confirm =
                        darkBackupConfirmUseCase(
                            preflightFixture.owner,
                            preflightFixture.fileSystem,
                            preflightFixture.layout,
                        ),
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
            val confirmFixture = darkBackupRealConfirmFixture(seedStaging = false)
            val cancellingFs =
                object : LedgerFileSystem by confirmFixture.fileSystem {
                    override fun exists(path: String): Boolean = throw CancellationException("confirm-cancelled")
                }
            val layout = ledgerStorageLayout(cancellingFs, darkBackupConfirmHostDirectory)
            val confirmScope = LedgerLeaseScope(confirmFixture.owner)
            confirmScope.restoreWiring = darkBackupRestoreHostWiring(confirmFixture.owner, cancellingFs, layout)
            val confirmGateway = LedgerLeaseDarkBackupRestoreGateway(confirmScope)
            val confirmError =
                assertFailsWith<CancellationException> {
                    confirmGateway.confirmRestore(darkBackupRestoreToken(generation = 1))
                }
            assertEquals("confirm-cancelled", confirmError.message)
            assertEquals(0, confirmFixture.owner.inFlightLeaseCount)
        }

    @Test
    fun ledgerLeaseBackupRestoreGatewayCallbackCountsAndTerminalOutcomesWithRealWiring() =
        runBlocking {
            // Committed: callback fires exactly once and the new generation stays available.
            var committedCalls = 0
            val committedFixture = darkBackupRealConfirmFixture()
            val committedGateway = darkBackupRealConfirmGateway(committedFixture) { committedCalls += 1 }
            assertIs<BackupRestoreSwitchResult.Committed>(
                committedGateway.confirmRestore(darkBackupRestoreToken(generation = 1)),
            )
            assertEquals(1, committedCalls)
            assertTrue(committedGateway.restoreAvailable)

            // RolledBack: reopen after publish fails, rollback restores the old generation; no callback.
            var rolledBackCalls = 0
            val rolledBackFixture = darkBackupRealConfirmFixture(failOpens = 1)
            val rolledBackGateway = darkBackupRealConfirmGateway(rolledBackFixture) { rolledBackCalls += 1 }
            assertIs<BackupRestoreSwitchResult.RolledBack>(
                rolledBackGateway.confirmRestore(darkBackupRestoreToken(generation = 1)),
            )
            assertEquals(0, rolledBackCalls)
            assertTrue(rolledBackGateway.restoreAvailable)

            // Stale: missing staging artifact leaves the owner and the callback untouched.
            var staleCalls = 0
            val staleFixture = darkBackupRealConfirmFixture(seedStaging = false)
            val staleGateway = darkBackupRealConfirmGateway(staleFixture) { staleCalls += 1 }
            val stale =
                assertIs<BackupRestoreSwitchResult.Stale>(
                    staleGateway.confirmRestore(darkBackupRestoreToken(generation = 1)),
                )
            assertEquals(BackupRestoreStaleReason.StagingArtifactMissing, stale.reason)
            assertEquals(0, staleCalls)

            // AbortedBeforePublish with a restored runtime: insufficient space aborts before publish.
            var abortedCalls = 0
            val abortedFixture = darkBackupRealConfirmFixture(usableSpace = 1L)
            val abortedGateway = darkBackupRealConfirmGateway(abortedFixture) { abortedCalls += 1 }
            val aborted =
                assertIs<BackupRestoreSwitchResult.AbortedBeforePublish>(
                    abortedGateway.confirmRestore(darkBackupRestoreToken(generation = 1)),
                )
            assertEquals(BackupRestoreRuntimeOutcome.RestoredReady, aborted.runtime)
            assertEquals(0, abortedCalls)

            // RecoveryRequired: both the switch reopen and the rollback reopen fail; the owner
            // loses its facade, but the gateway still lands the terminal result unguarded.
            var recoveryCalls = 0
            val recoveryFixture = darkBackupRealConfirmFixture(failOpens = 2)
            val recoveryGateway = darkBackupRealConfirmGateway(recoveryFixture) { recoveryCalls += 1 }
            val recovery =
                assertIs<BackupRestoreSwitchResult.RecoveryRequired>(
                    recoveryGateway.confirmRestore(darkBackupRestoreToken(generation = 1)),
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
            val failClosedFixture = darkBackupRealConfirmFixture(validPayload = false, failOpens = 1)
            val failClosedGateway = darkBackupRealConfirmGateway(failClosedFixture) { failClosedCalls += 1 }
            val failClosed =
                assertIs<BackupRestoreSwitchResult.AbortedBeforePublish>(
                    failClosedGateway.confirmRestore(darkBackupRestoreToken(generation = 1)),
                )
            assertEquals(BackupRestoreAbortReason.StagingFailed, failClosed.reason)
            assertEquals(BackupRestoreRuntimeOutcome.FailClosed, failClosed.runtime)
            assertNull(failClosed.landingGeneration)
            assertEquals(0, failClosedCalls)
            assertFalse(failClosedGateway.restoreAvailable)
            assertEquals(DarkRestoreTerminalState.FailClosed, darkRestoreTerminalStateFor(failClosed))
        }
}
