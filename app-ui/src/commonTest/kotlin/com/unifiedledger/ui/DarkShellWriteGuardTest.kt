package com.unifiedledger.ui

import com.unifiedledger.domain.Money
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.ui.shell.DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE
import com.unifiedledger.ui.shell.DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE
import com.unifiedledger.ui.shell.DarkDetailCategoryPickerOnLoadGate
import com.unifiedledger.ui.shell.DarkDetailLeg
import com.unifiedledger.ui.shell.DarkImportActivityState
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.DarkReadableExportController
import com.unifiedledger.ui.shell.DarkShellBusyState
import com.unifiedledger.ui.shell.DarkShellOverlay
import com.unifiedledger.ui.shell.DarkShellRestoreBlockKind
import com.unifiedledger.ui.shell.DarkTransactionDetailData
import com.unifiedledger.ui.shell.darkDetailActionsEnabled
import com.unifiedledger.ui.shell.darkDetailAnnotationActionVisible
import com.unifiedledger.ui.shell.darkDetailRefundActionVisible
import com.unifiedledger.ui.shell.darkDetailRouteReplacementActionVisible
import com.unifiedledger.ui.shell.darkShellBusyStateFromActivity
import com.unifiedledger.ui.shell.darkShellOverlayDismissBlocked
import com.unifiedledger.ui.shell.darkShellResetRemaining6Busy
import com.unifiedledger.ui.shell.darkShellRestoreBlockKind
import com.unifiedledger.ui.shell.darkShellRestoreCommitTransition
import com.unifiedledger.ui.shell.darkShellShouldDeferExternalNavigation
import com.unifiedledger.ui.shell.darkShellShouldDrainDeferredNavigation
import com.unifiedledger.ui.shell.dispatchDarkMineSystemBack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkShellWriteGuardTest {
    private val cny = darkShellR6Cny

    private fun detail(
        kind: TransactionKind = TransactionKind.EXPENSE,
        isVoided: Boolean = false,
    ): DarkTransactionDetailData =
        DarkTransactionDetailData(
            transactionId = TransactionId("tx-1"),
            kind = kind,
            kindLabel = "支出",
            legs = listOf(DarkDetailLeg(accountName = "现金", categoryName = "餐饮", amount = Money.ofMinor(1_200L, cny))),
            occurredAtText = "2026-03-01 10:00",
            statisticsAtText = "2026-03-01 10:00",
            creationEntryLabel = "手工录入",
            note = null,
            canVoid = true,
            isVoided = isVoided,
        )

    // ---------------------------------------------------------------- shell wiring

    @Test
    fun newBusyFlagsDeferExternalNavigationAndResetOnRestoreOrLedgerSwitch() {
        val request = com.unifiedledger.ui.ExternalNavigationRequest.OpenCurrentMonth
        val busyStates =
            listOf(
                DarkShellBusyState(quickEntryUnknownCommit = true),
                DarkShellBusyState(annotationEditingBusy = true),
                DarkShellBusyState(routeReplacementBusy = true),
                DarkShellBusyState(routeReplacementUnresolved = true),
                DarkShellBusyState(importSessionBusy = true),
                DarkShellBusyState(importSessionUnknownPending = true),
                DarkShellBusyState(tagMerchantBusy = true),
            )
        busyStates.forEach { busy ->
            assertTrue(busy.isBusy)
            assertTrue(busy.anyBusy)
            assertTrue(busy.blocksExternalNavigation)
            assertTrue(busy.blocksRestore)
            assertTrue(darkShellShouldDeferExternalNavigation(request, busy))
            assertFalse(darkShellShouldDrainDeferredNavigation(busy, request))
            val reset = darkShellResetRemaining6Busy(busy)
            assertFalse(reset.isBusy)
        }
        val fromActivity =
            darkShellBusyStateFromActivity(
                current = DarkShellBusyState(),
                activity =
                    DarkImportActivityState(
                        importSessionBusy = true,
                        importSessionUnknownPending = true,
                        tagMerchantBusy = true,
                    ),
            )
        assertTrue(fromActivity.importSessionBusy)
        assertTrue(fromActivity.importSessionUnknownPending)
        assertTrue(fromActivity.tagMerchantBusy)
        assertTrue(fromActivity.isBusy)

        val restored =
            darkShellRestoreCommitTransition(
                dataVersion = 2,
                ledgerGenerationKey = 5,
                shellBusyState =
                    DarkShellBusyState(
                        quickEntryUnknownCommit = true,
                        annotationEditingBusy = true,
                        routeReplacementBusy = true,
                        routeReplacementUnresolved = true,
                        importSessionBusy = true,
                        importSessionUnknownPending = true,
                        tagMerchantBusy = true,
                    ),
            )
        assertEquals(3, restored.dataVersion)
        assertEquals(6, restored.ledgerGenerationKey)
        assertFalse(restored.shellBusyState.quickEntryUnknownCommit)
        assertFalse(restored.shellBusyState.annotationEditingBusy)
        assertFalse(restored.shellBusyState.routeReplacementBusy)
        assertFalse(restored.shellBusyState.routeReplacementUnresolved)
        assertFalse(restored.shellBusyState.importSessionBusy)
        assertFalse(restored.shellBusyState.importSessionUnknownPending)
        assertFalse(restored.shellBusyState.tagMerchantBusy)
    }

    @Test
    fun annotationAndTagMerchantBusyBlockDismissalExternalNavigationAndRestore() {
        val request = com.unifiedledger.ui.ExternalNavigationRequest.OpenCurrentMonth
        val annotationBusy = DarkShellBusyState(annotationEditingBusy = true)
        assertTrue(annotationBusy.blocksExternalNavigation)
        assertTrue(annotationBusy.blocksRestore)
        assertTrue(darkShellShouldDeferExternalNavigation(request, annotationBusy))
        assertTrue(
            darkShellOverlayDismissBlocked(
                DarkShellOverlay.ANNOTATION_EDIT,
                detailSubmitting = false,
                recycleSubmitting = false,
                annotationSubmitting = annotationBusy.annotationEditingBusy,
            ),
        )
        assertTrue(
            darkShellOverlayDismissBlocked(
                DarkShellOverlay.ENTRY_SHEET,
                detailSubmitting = false,
                recycleSubmitting = false,
                quickEntryBusy = true,
            ),
        )
        assertTrue(
            darkShellOverlayDismissBlocked(
                DarkShellOverlay.ENTRY_SHEET,
                detailSubmitting = false,
                recycleSubmitting = false,
                quickEntryUnknownCommit = true,
            ),
        )
        val tagMerchantBusy = DarkShellBusyState(tagMerchantBusy = true)
        assertTrue(tagMerchantBusy.isBusy)
        assertTrue(tagMerchantBusy.blocksExternalNavigation)
        assertTrue(tagMerchantBusy.blocksRestore)
        assertTrue(darkShellShouldDeferExternalNavigation(request, tagMerchantBusy))
        assertFalse(darkShellShouldDrainDeferredNavigation(tagMerchantBusy, request))
        val reset = darkShellResetRemaining6Busy(DarkShellBusyState(annotationEditingBusy = true, tagMerchantBusy = true))
        assertFalse(reset.annotationEditingBusy)
        assertFalse(reset.tagMerchantBusy)
        assertFalse(reset.isBusy)

        val controller = DarkMineController(gateway = null)
        controller.openTagMerchantManager()
        dispatchDarkMineSystemBack(
            controller = controller,
            exportController = DarkReadableExportController(null),
            backupRestoreController = null,
            onBack = {},
            tagMerchantBusy = true,
        )
        assertEquals(DarkMineStep.TAG_MERCHANT_MANAGER, controller.step)
        controller.updateTagMerchantBusy(true)
        assertEquals(DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE, controller.restoreEntryBlockMessage())
        assertFalse(controller.canLeaveMine)
        controller.updateTagMerchantBusy(false)
        dispatchDarkMineSystemBack(
            controller = controller,
            exportController = DarkReadableExportController(null),
            backupRestoreController = null,
            onBack = {},
            tagMerchantBusy = false,
        )
        assertEquals(DarkMineStep.ENTRY, controller.step)
    }

    @Test
    fun detailActionVisibilityKeepsRefundAnnotationAndRouteMutuallyGated() {
        val ordinaryExpense = detail()
        assertTrue(darkDetailRefundActionVisible(ordinaryExpense, entryRefundAvailable = true))
        assertFalse(darkDetailRefundActionVisible(ordinaryExpense, entryRefundAvailable = false))
        assertFalse(darkDetailRefundActionVisible(detail(kind = TransactionKind.INCOME), entryRefundAvailable = true))
        assertTrue(darkDetailAnnotationActionVisible(ordinaryExpense, annotationAvailable = true))
        assertFalse(darkDetailAnnotationActionVisible(ordinaryExpense, annotationAvailable = false))
        assertTrue(darkDetailRouteReplacementActionVisible(ordinaryExpense, routeReplacementPreviewAvailable = true))
        assertFalse(darkDetailRouteReplacementActionVisible(ordinaryExpense, routeReplacementPreviewAvailable = false))

        val voided = detail(isVoided = true)
        assertFalse(darkDetailRefundActionVisible(voided, entryRefundAvailable = true))
        assertFalse(darkDetailAnnotationActionVisible(voided, annotationAvailable = true))
        assertFalse(darkDetailRouteReplacementActionVisible(voided, routeReplacementPreviewAvailable = true))

        assertTrue(darkDetailActionsEnabled(anySubmitting = false, voidUnresolved = false, editUnresolved = false))
        assertFalse(darkDetailActionsEnabled(anySubmitting = true, voidUnresolved = false, editUnresolved = false))
        assertFalse(darkDetailActionsEnabled(anySubmitting = false, voidUnresolved = true, editUnresolved = false))
        assertFalse(darkDetailActionsEnabled(anySubmitting = false, voidUnresolved = false, editUnresolved = true))
        assertFalse(
            darkDetailActionsEnabled(
                anySubmitting = false,
                voidUnresolved = false,
                editUnresolved = false,
                anyRechecking = true,
            ),
        )
    }

    @Test
    fun categoryPickerOnLoadGateConsumesOnceAcrossInternalRecordSwitch() {
        val gate = DarkDetailCategoryPickerOnLoadGate()
        assertFalse(gate.consumeIfAllowed(allowed = false))
        assertFalse(gate.isConsumed)
        assertTrue(gate.consumeIfAllowed(allowed = true))
        assertTrue(gate.isConsumed)
        // A nested related record switch and a return to the root never re-trigger the picker.
        assertFalse(gate.consumeIfAllowed(allowed = true))
        assertFalse(gate.consumeIfAllowed(allowed = true))
    }

    // ---------------------------------------------------------------- Mine card order + restore guard

    @Test
    fun sessionUndoBusyOrUnknownBlocksBackupRestoreAndStepNavigation() {
        val controller = DarkMineController(gateway = null)
        controller.openImportSessionManagement()
        assertEquals(DarkMineStep.IMPORT_SESSION_MANAGEMENT, controller.step)
        dispatchDarkMineSystemBack(
            controller = controller,
            exportController = DarkReadableExportController(null),
            backupRestoreController = null,
            onBack = {},
        )
        assertEquals(DarkMineStep.ENTRY, controller.step)
        controller.openTagMerchantManager()
        assertEquals(DarkMineStep.TAG_MERCHANT_MANAGER, controller.step)
        controller.closeTagMerchantManager()
        assertEquals(DarkMineStep.ENTRY, controller.step)

        controller.updateSessionUndoGuard(busy = false, unknown = true)
        assertEquals(DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE, controller.restoreEntryBlockMessage())
        assertFalse(controller.openBackupRestore())
        assertEquals(DarkMineStep.ENTRY, controller.step)
        assertEquals(DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE, controller.importMessage)

        controller.updateSessionUndoGuard(busy = true, unknown = false)
        assertEquals(DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE, controller.restoreEntryBlockMessage())
        assertFalse(controller.openBackupRestore())
        assertEquals(DarkMineStep.ENTRY, controller.step)

        controller.updateSessionUndoGuard(busy = false, unknown = false)
        assertNull(controller.restoreEntryBlockMessage())
    }

    @Test
    fun shellBusyStateCoversBudgetAndReconciliationForEveryGuardAndRestoreClassification() {
        val request = com.unifiedledger.ui.ExternalNavigationRequest.OpenCurrentMonth
        val busyStates =
            listOf(
                DarkShellBusyState(budgetSubmitting = true),
                DarkShellBusyState(reconciliationBusy = true),
                DarkShellBusyState(reconciliationUnresolved = true),
            )
        busyStates.forEach { busy ->
            assertTrue(busy.isBusy)
            assertTrue(busy.blocksRestore)
            assertTrue(busy.blocksDock)
            assertTrue(busy.blocksMineEntry)
            assertTrue(busy.blocksAndroidBack)
            assertTrue(busy.blocksExternalNavigation)
            assertTrue(darkShellShouldDeferExternalNavigation(request, busy))
            assertFalse(darkShellShouldDrainDeferredNavigation(busy, request))
            val reset = darkShellResetRemaining6Busy(busy)
            assertFalse(reset.budgetSubmitting)
            assertFalse(reset.reconciliationBusy)
            assertFalse(reset.reconciliationUnresolved)
            assertFalse(reset.isBusy)
        }
        assertEquals(DarkShellRestoreBlockKind.BUSY, darkShellRestoreBlockKind(DarkShellBusyState(budgetSubmitting = true)))
        assertEquals(DarkShellRestoreBlockKind.BUSY, darkShellRestoreBlockKind(DarkShellBusyState(reconciliationBusy = true)))
        assertEquals(DarkShellRestoreBlockKind.UNKNOWN, darkShellRestoreBlockKind(DarkShellBusyState(reconciliationUnresolved = true)))
        assertEquals(DarkShellRestoreBlockKind.UNKNOWN, darkShellRestoreBlockKind(DarkShellBusyState(quickEntryUnknownCommit = true)))
        assertEquals(DarkShellRestoreBlockKind.DRAFT, darkShellRestoreBlockKind(DarkShellBusyState(quickEntryHasUnsavedInput = true)))
        assertNull(darkShellRestoreBlockKind(DarkShellBusyState()))

        assertTrue(darkShellOverlayDismissBlocked(DarkShellOverlay.ACCOUNT, detailSubmitting = false, recycleSubmitting = false, accountBusy = true))
        assertFalse(darkShellOverlayDismissBlocked(DarkShellOverlay.ACCOUNT, detailSubmitting = false, recycleSubmitting = false, accountBusy = false))

        // Mine's unified restore guard follows the same authoritative classification.
        val controller = DarkMineController(gateway = null)
        controller.updateShellRestoreGuard(darkShellRestoreBlockKind(DarkShellBusyState(budgetSubmitting = true)))
        assertEquals(DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE, controller.restoreEntryBlockMessage())
        assertFalse(controller.openBackupRestore())
        controller.updateShellRestoreGuard(darkShellRestoreBlockKind(DarkShellBusyState(reconciliationUnresolved = true)))
        assertEquals(DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE, controller.restoreEntryBlockMessage())
        controller.updateShellRestoreGuard(null)
        assertNull(controller.restoreEntryBlockMessage())
        assertTrue(controller.openBackupRestore())
    }
}
