package com.unifiedledger.ui

import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.application.RequestId
import com.unifiedledger.ui.shell.DARK_MINE_APPEARANCE_CARD_KEY
import com.unifiedledger.ui.shell.DARK_MINE_READABLE_EXPORT_CARD_KEY
import com.unifiedledger.ui.shell.DARK_MINE_SETTINGS_CARD_ORDER
import com.unifiedledger.ui.shell.DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE
import com.unifiedledger.ui.shell.DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE
import com.unifiedledger.ui.shell.DarkImportAccountLinksResult
import com.unifiedledger.ui.shell.DarkImportIntakeResult
import com.unifiedledger.ui.shell.DarkImportSessionController
import com.unifiedledger.ui.shell.DarkImportSessionUndoOperationSnapshot
import com.unifiedledger.ui.shell.DarkImportSessionUndoOperationStore
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.DarkReadableExportController
import com.unifiedledger.ui.shell.dispatchDarkMineSystemBack
import com.unifiedledger.ui.shell.launchGuardedMineLeave
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkMineManagementGuardTest : DarkMineTestFixtures() {
    @Test
    fun appearanceCardSitsAtTheTopOfTheMineSettingsCards() {
        assertEquals(DARK_MINE_APPEARANCE_CARD_KEY, DARK_MINE_SETTINGS_CARD_ORDER.first())
        assertEquals(
            DARK_MINE_SETTINGS_CARD_ORDER.indexOf(DARK_MINE_APPEARANCE_CARD_KEY) + 1,
            DARK_MINE_SETTINGS_CARD_ORDER.indexOf(DARK_MINE_READABLE_EXPORT_CARD_KEY),
        )
        assertEquals(
            listOf(
                "dark-appearance-card",
                "dark-readable-export-card",
                "dark-backup-restore-card",
                "dark-category-management-card",
                "dark-tag-merchant-card",
                "dark-catalog-bootstrap",
            ),
            DARK_MINE_SETTINGS_CARD_ORDER,
        )
    }

    @Test
    fun tagMerchantWriteBusyBlocksMineBackRestoreAndGuardedLeave() =
        runBlocking {
            val controller = DarkMineController(gateway = null)
            controller.openTagMerchantManager()
            var backs = 0
            dispatchDarkMineSystemBack(
                controller = controller,
                exportController = DarkReadableExportController(null),
                backupRestoreController = null,
                onBack = { backs += 1 },
                tagMerchantBusy = true,
            )
            assertEquals(DarkMineStep.TAG_MERCHANT_MANAGER, controller.step)
            assertEquals(0, backs)

            controller.updateTagMerchantBusy(true)
            assertEquals(DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE, controller.restoreEntryBlockMessage())
            assertFalse(controller.openBackupRestore())
            assertEquals(DarkMineStep.TAG_MERCHANT_MANAGER, controller.step)
            assertFalse(controller.canLeaveMine)
            var navigations = 0
            assertNull(
                launchGuardedMineLeave(
                    controller = controller,
                    scope = this,
                    tagMerchantBusy = true,
                    navigate = { navigations += 1 },
                ),
            )
            assertEquals(0, navigations)

            controller.updateTagMerchantBusy(false)
            dispatchDarkMineSystemBack(
                controller = controller,
                exportController = DarkReadableExportController(null),
                backupRestoreController = null,
                onBack = { backs += 1 },
                tagMerchantBusy = false,
            )
            assertEquals(DarkMineStep.ENTRY, controller.step)
            assertEquals(0, backs)
            dispatchDarkMineSystemBack(
                controller = controller,
                exportController = DarkReadableExportController(null),
                backupRestoreController = null,
                onBack = { backs += 1 },
                tagMerchantBusy = false,
            )
            assertEquals(1, backs)
        }

    @Test
    fun managementPanelsGuardOpenAndCloseAgainstActiveProtectedOperations() {
        val controller = DarkMineController(gateway = null)

        controller.updateSessionUndoGuard(busy = false, unknown = true)
        assertFalse(controller.importSessionEntryEnabled)
        assertFalse(controller.tagMerchantEntryEnabled)
        controller.openImportSessionManagement()
        assertEquals(DarkMineStep.ENTRY, controller.step)
        controller.openTagMerchantManager()
        assertEquals(DarkMineStep.ENTRY, controller.step)

        controller.updateSessionUndoGuard(busy = false, unknown = false)
        controller.updateTagMerchantBusy(true)
        controller.openImportSessionManagement()
        controller.openTagMerchantManager()
        assertEquals(DarkMineStep.ENTRY, controller.step)
        controller.updateTagMerchantBusy(false)

        controller.updateRouteReplacementGuard(busy = true, unresolved = false)
        controller.openImportSessionManagement()
        controller.openTagMerchantManager()
        assertEquals(DarkMineStep.ENTRY, controller.step)
        controller.updateRouteReplacementGuard(busy = false, unresolved = true)
        controller.openImportSessionManagement()
        controller.openTagMerchantManager()
        assertEquals(DarkMineStep.ENTRY, controller.step)
        controller.updateRouteReplacementGuard(busy = false, unresolved = false)

        controller.updateBackupRestoreGuard(busy = true, confirming = false, terminal = false)
        controller.openImportSessionManagement()
        controller.openTagMerchantManager()
        assertEquals(DarkMineStep.ENTRY, controller.step)
        controller.updateBackupRestoreGuard(busy = false, confirming = true, terminal = false)
        controller.openImportSessionManagement()
        assertEquals(DarkMineStep.ENTRY, controller.step)
        controller.updateBackupRestoreGuard(busy = false, confirming = false, terminal = false)
        assertTrue(controller.importSessionEntryEnabled)
        assertTrue(controller.tagMerchantEntryEnabled)

        controller.openTagMerchantManager()
        assertEquals(DarkMineStep.TAG_MERCHANT_MANAGER, controller.step)
        controller.updateTagMerchantBusy(true)
        controller.closeTagMerchantManager()
        assertEquals(DarkMineStep.TAG_MERCHANT_MANAGER, controller.step)
        controller.updateTagMerchantBusy(false)
        controller.closeTagMerchantManager()
        assertEquals(DarkMineStep.ENTRY, controller.step)

        controller.openImportSessionManagement()
        assertEquals(DarkMineStep.IMPORT_SESSION_MANAGEMENT, controller.step)
        controller.updateSessionUndoGuard(busy = false, unknown = true)
        controller.closeImportSessionManagement()
        assertEquals(DarkMineStep.IMPORT_SESSION_MANAGEMENT, controller.step)
        controller.updateSessionUndoGuard(busy = false, unknown = false)
        controller.closeImportSessionManagement()
        assertEquals(DarkMineStep.ENTRY, controller.step)
    }

    @Test
    fun lateIntakeCompletionDoesNotDestroyActivePanelAndAppliesAfterPanelCloses() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(emptyList())
            gateway.intakeResult =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
                    sessionInputRef = "session-late",
                )
            gateway.intakeStarted = CompletableDeferred()
            gateway.intakeGate = CompletableDeferred()
            val controller = DarkMineController(gateway)
            controller.load()
            controller.openImportSessionManagement()
            assertEquals(DarkMineStep.IMPORT_SESSION_MANAGEMENT, controller.step)
            controller.updateSessionUndoGuard(busy = false, unknown = true)

            val job = launch { controller.handlePickResult(ImportFilePickResult.Picked(pickedFile())) }
            gateway.intakeStarted!!.await()
            gateway.intakeGate!!.complete(Unit)
            job.join()

            // The active ImportSession panel with an unresolved undo is NOT destroyed.
            assertEquals(DarkMineStep.IMPORT_SESSION_MANAGEMENT, controller.step)
            assertNotNull(controller.pendingCompletedImport)
            assertNull(controller.activeSessionInputRef)
            assertFalse(controller.consumePendingCompletedImportIfReady())

            // While the unresolved undo is still pending, closing the panel is guarded too.
            controller.closeImportSessionManagement()
            assertEquals(DarkMineStep.IMPORT_SESSION_MANAGEMENT, controller.step)

            controller.updateSessionUndoGuard(busy = false, unknown = false)
            controller.closeImportSessionManagement()
            assertEquals(DarkMineStep.ENTRY, controller.step)
            assertTrue(controller.canApplyPendingCompletedImport())
            assertTrue(controller.consumePendingCompletedImportIfReady())
            assertEquals(DarkMineStep.PREVIEW, controller.step)
            assertEquals("session-late", controller.activeSessionInputRef)
            assertEquals(format.value, controller.activeSessionFormatId)
            assertNull(controller.pendingCompletedImport)
        }

    @Test
    fun lateIntakeCompletionStashesWhileTagMerchantPanelBusyAndAppliesOnClose() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(emptyList())
            gateway.intakeResult =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
                    sessionInputRef = "session-tag-late",
                )
            gateway.intakeStarted = CompletableDeferred()
            gateway.intakeGate = CompletableDeferred()
            val controller = DarkMineController(gateway)
            controller.load()
            controller.openTagMerchantManager()
            assertEquals(DarkMineStep.TAG_MERCHANT_MANAGER, controller.step)
            controller.updateTagMerchantBusy(true)

            val job = launch { controller.handlePickResult(ImportFilePickResult.Picked(pickedFile())) }
            gateway.intakeStarted!!.await()
            gateway.intakeGate!!.complete(Unit)
            job.join()

            assertEquals(DarkMineStep.TAG_MERCHANT_MANAGER, controller.step)
            assertNotNull(controller.pendingCompletedImport)
            assertNull(controller.activeSessionInputRef)
            // Busy finishes, but the panel is still open: do not switch yet.
            controller.updateTagMerchantBusy(false)
            assertFalse(controller.canApplyPendingCompletedImport())
            assertFalse(controller.consumePendingCompletedImportIfReady())
            assertEquals(DarkMineStep.TAG_MERCHANT_MANAGER, controller.step)

            controller.closeTagMerchantManager()
            assertEquals(DarkMineStep.ENTRY, controller.step)
            assertTrue(controller.consumePendingCompletedImportIfReady())
            assertEquals(DarkMineStep.PREVIEW, controller.step)
            assertEquals("session-tag-late", controller.activeSessionInputRef)
            assertNull(controller.pendingCompletedImport)
        }

    @Test
    fun lockedImportSessionUndoBlocksMineBackAndBackupRestoreEntry() =
        runBlocking {
            val request =
                ImportSessionUndoRequest(
                    ledgerId = ledgerId,
                    requestId = RequestId("undo-request-locked"),
                    inputRef = sessionInputRef,
                    members = emptyList(),
                    confirmation = ExplicitManualSave,
                )
            val store =
                DarkImportSessionUndoOperationStore(
                    DarkImportSessionUndoOperationSnapshot(
                        request = request,
                        selectedInputRef = sessionInputRef,
                    ),
                )
            val sessionController = DarkImportSessionController(gateway = null, operationStore = store)
            assertTrue(sessionController.isNavigationLocked)
            assertFalse(sessionController.canDismiss)

            val controller = DarkMineController(gateway = null)
            controller.openImportSessionManagement()
            assertEquals(DarkMineStep.IMPORT_SESSION_MANAGEMENT, controller.step)
            var backs = 0
            dispatchDarkMineSystemBack(
                controller = controller,
                exportController = DarkReadableExportController(null),
                backupRestoreController = null,
                onBack = { backs += 1 },
                importSessionController = sessionController,
            )
            assertEquals(DarkMineStep.IMPORT_SESSION_MANAGEMENT, controller.step)
            assertEquals(0, backs)

            controller.updateSessionUndoGuard(
                busy = sessionController.isBusy,
                unknown = sessionController.unknownUndoRequest != null,
            )
            assertEquals(DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE, controller.restoreEntryBlockMessage())
            assertFalse(controller.openBackupRestore())
            assertEquals(DarkMineStep.IMPORT_SESSION_MANAGEMENT, controller.step)
            assertNull(
                launchGuardedMineLeave(
                    controller = controller,
                    scope = this,
                    importSessionBusy = sessionController.isBusy,
                    importSessionUnknown = sessionController.unknownUndoRequest != null,
                    navigate = { backs += 1 },
                ),
            )
            assertEquals(0, backs)
        }
}
