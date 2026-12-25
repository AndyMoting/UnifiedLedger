package com.unifiedledger.ui.shell

/** Wizard/management step navigation for [DarkMineController]. */
internal class DarkMineStepCoordinator(
    private val state: DarkMineCoordinatorState,
) {
    fun goBackStep(): Boolean =
        with(state) {
            restoration.invalidateRestore()
            when (step) {
                DarkMineStep.ENTRY -> false
                DarkMineStep.ACCOUNT_LINK -> {
                    resetToEntry()
                    true
                }
                DarkMineStep.PREVIEW -> {
                    if (accountLinks.isNotEmpty() || unlinkedRowCount > 0) {
                        step = DarkMineStep.ACCOUNT_LINK
                    } else {
                        resetToEntry()
                    }
                    true
                }
                DarkMineStep.BACKUP_RESTORE -> {
                    resetToEntry()
                    true
                }
                DarkMineStep.READABLE_EXPORT -> {
                    resetToEntry()
                    true
                }
                DarkMineStep.CATEGORY_MANAGEMENT -> {
                    resetToEntry()
                    true
                }
                DarkMineStep.TAG_MERCHANT_MANAGER -> {
                    resetToEntry()
                    true
                }
                DarkMineStep.IMPORT_SESSION_MANAGEMENT -> {
                    resetToEntry()
                    true
                }
            }
        }

    fun restoreEntryBlockMessage(): String? =
        with(state) {
            when {
                shellRestoreBlockKind == DarkShellRestoreBlockKind.UNKNOWN ->
                    DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE
                shellRestoreBlockKind == DarkShellRestoreBlockKind.DRAFT ->
                    DARK_RESTORE_ENTRY_DRAFT_BLOCKED_MESSAGE
                shellRestoreBlockKind == DarkShellRestoreBlockKind.BUSY ->
                    DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE
                isFormalCommitHandoffActive ||
                    sessionSwitchPending ||
                    tagMerchantBusy ||
                    backupRestoreBusy ||
                    backupRestoreConfirming ||
                    backupRestoreTerminal ||
                    routeReplacementBusy ||
                    routeReplacementUnresolved ->
                    DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE
                sessionUndoUnknown -> DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE
                sessionUndoBusy -> DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE
                hasUnknownCommitState -> DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE
                hasUnsavedDraftChanges -> DARK_RESTORE_ENTRY_DRAFT_BLOCKED_MESSAGE
                else -> null
            }
        }

    fun openBackupRestore(): Boolean =
        with(state) {
            val blocked = restoreEntryBlockMessage()
            if (blocked != null) {
                importMessage = blocked
                return@with false
            }
            importMessage = null
            restoration.invalidateRestore()
            step = DarkMineStep.BACKUP_RESTORE
            true
        }

    fun closeBackupRestore(backupRestoreController: DarkBackupRestoreController? = null) =
        with(state) {
            backupRestoreController?.clearOnClose()
            restoration.invalidateRestore()
            resetToEntry()
        }

    fun openReadableExport() =
        with(state) {
            restoration.invalidateRestore()
            step = DarkMineStep.READABLE_EXPORT
        }

    fun closeReadableExport() =
        with(state) {
            restoration.invalidateRestore()
            resetToEntry()
        }

    fun openCategoryManagement() =
        with(state) {
            restoration.invalidateRestore()
            step = DarkMineStep.CATEGORY_MANAGEMENT
        }

    fun closeCategoryManagement() =
        with(state) {
            restoration.invalidateRestore()
            resetToEntry()
        }

    private fun rejectManagementTransition(): Boolean =
        with(state) {
            if (!hasActiveProtectedOperation) return@with false
            importMessage = DARK_MINE_MANAGEMENT_BLOCKED_MESSAGE
            true
        }

    fun openTagMerchantManager() =
        with(state) {
            if (rejectManagementTransition()) return@with
            restoration.invalidateRestore()
            step = DarkMineStep.TAG_MERCHANT_MANAGER
        }

    fun closeTagMerchantManager() =
        with(state) {
            if (rejectManagementTransition()) return@with
            restoration.invalidateRestore()
            resetToEntry()
        }

    fun openImportSessionManagement() =
        with(state) {
            if (rejectManagementTransition()) return@with
            restoration.invalidateRestore()
            step = DarkMineStep.IMPORT_SESSION_MANAGEMENT
        }

    fun closeImportSessionManagement() =
        with(state) {
            if (rejectManagementTransition()) return@with
            restoration.invalidateRestore()
            resetToEntry()
        }

    private fun resetToEntry() =
        with(state) {
            step = DarkMineStep.ENTRY
            linkMessage = null
        }
}
