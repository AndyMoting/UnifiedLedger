package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.ui.ImportFilePickResult
import com.unifiedledger.ui.ImportTemplateDownloadResult
import com.unifiedledger.ui.PickedImportFile
import kotlinx.coroutines.CancellationException

/** File-pick, share delivery, intake and catalog-bootstrap coordination for [DarkMineController]. */
internal class DarkMineIntakeCoordinator(
    private val state: DarkMineCoordinatorState,
) {
    /** Live staged progress for the running intake, or null when no intake is in flight. */
    val importProgress: DarkImportProgress?
        get() = state.importProgress

    fun launchTemplateDownload() {
        with(state) {
            val active = gateway ?: return
            if (!active.templateDownloadAvailable || templateDownloadRunning) return
            templateDownloadMessage = null
            templateDownloadIsError = false
            // Set running before launch: a synchronous callback may already settle the download and
            // clear this flag, so a later `true` return must never set it back to true.
            templateDownloadRunning = true
            val launched =
                try {
                    active.launchTemplateDownload()
                } catch (cancelled: CancellationException) {
                    templateDownloadRunning = false
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
            if (!launched) {
                templateDownloadRunning = false
                templateDownloadMessage = "暂时无法保存导入模板，请稍后再试"
                templateDownloadIsError = true
            }
        }
    }

    fun handleTemplateDownloadResult(result: ImportTemplateDownloadResult) {
        with(state) {
            templateDownloadRunning = false
            when (result) {
                is ImportTemplateDownloadResult.Succeeded -> {
                    templateDownloadMessage = "导入模板已保存（${result.bytes} 字节）"
                    templateDownloadIsError = false
                }
                ImportTemplateDownloadResult.Cancelled -> {
                    templateDownloadMessage = "已取消保存导入模板"
                    templateDownloadIsError = false
                }
                ImportTemplateDownloadResult.WriteFailed -> {
                    templateDownloadMessage = "导入模板写入失败，请重试"
                    templateDownloadIsError = true
                }
            }
        }
    }

    fun noteTemplateDownloadInterrupted() {
        with(state) {
            templateDownloadRunning = false
            templateDownloadMessage = DARK_TEMPLATE_DOWNLOAD_INTERRUPTED_NOTICE
            templateDownloadIsError = false
        }
    }

    suspend fun bootstrapCatalog() {
        with(state) {
            val currentRead =
                readGateway ?: run {
                    catalogBootstrapMessage = "当前版本暂不支持补齐分类和账户"
                    return
                }
            if (catalogBootstrapBusy) return
            catalogBootstrapBusy = true
            catalogBootstrapMessage = null
            val result =
                try {
                    currentRead.bootstrapCatalog(manual = true)
                } catch (cancelled: CancellationException) {
                    catalogBootstrapBusy = false
                    throw cancelled
                } catch (failure: Exception) {
                    DarkCatalogBootstrapResult()
                }
            catalogBootstrapBusy = false
            catalogBootstrapMessage = if (result.changed) "已补齐常用分类与账户" else "常用分类与账户已经齐全"
            if (result.changed) onCatalogBootstrapChanged()
        }
    }

    fun beginPick(format: ImportFormatId): Boolean {
        return with(state) {
            if (leave.noteLeaveConflictIfPending()) return@with false
            if (isFormalCommitHandoffActive || sessionSwitchPending) {
                importMessage = DARK_IMPORT_LEAVE_BUSY_BLOCKED_MESSAGE
                return@with false
            }
            val currentGateway =
                gateway
                    ?: run {
                        importMessage = "当前版本暂不支持导入账单"
                        return@with false
                    }
            activePickFormatId = format
            val launched =
                try {
                    currentGateway.launchFilePick(format)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    false
                }
            if (!launched) {
                activePickFormatId = null
                importMessage = "打不开文件选择器，请稍后再试"
            }
            launched
        }
    }

    fun acceptShareDelivery(deliveryId: String) {
        with(state) {
            val previous = pendingShareDeliveryId
            if (importing || shareConsumeClaimed) {
                // M-05: the claimed/in-flight share is consumed only by completion or explicit discard.
                // A late incoming delivery must not release or displace it.
                if (pendingShareDeliveryId == null) pendingShareDeliveryId = deliveryId
                return
            }
            if (previous != null && previous != deliveryId) {
                pendingShareDeliveryId = deliveryId
                gateway?.releaseSharedImport(previous)
            } else {
                pendingShareDeliveryId = deliveryId
            }
        }
    }

    fun releasePendingShareDelivery() {
        with(state) {
            val deliveryId = pendingShareDeliveryId ?: return
            pendingShareDeliveryId = null
            gateway?.releaseSharedImport(deliveryId)
        }
    }

    /**
     * Synchronously claims the pending share delivery and marks the import busy before the
     * suspending take starts; a second tap sees the busy flag instead of falling back to SAF.
     */
    fun beginShareImportConsumption(): Boolean {
        return with(state) {
            if (leave.noteLeaveConflictIfPending()) return@with false
            if (importing || leavePending || sessionSwitchPending || batchRunning || confirmBusyIds.isNotEmpty() || recheckBusyIds.isNotEmpty() || recheckingUnknown) return@with false
            if (pendingShareDeliveryId == null) {
                importMessage = DARK_IMPORT_SHARE_UNAVAILABLE_MESSAGE
                return@with false
            }
            importing = true
            shareConsumeClaimed = true
            true
        }
    }

    /**
     * Consumes the retained shared source for the currently accepted delivery id through the
     * existing bounded read and intake path. Never launches SAF. A missing/expired source shows
     * the typed re-share message; a successful take settles the pending delivery by id.
     */
    suspend fun consumeShareImport(format: ImportFormatId): Boolean {
        return with(state) {
            val currentGateway =
                gateway
                    ?: run {
                        importing = false
                        shareConsumeClaimed = false
                        importMessage = "当前版本暂不支持导入账单"
                        return@with false
                    }
            if (importing && !shareConsumeClaimed) return@with false
            if (leave.noteLeaveConflictIfPending()) {
                importing = false
                shareConsumeClaimed = false
                return@with false
            }
            if (!shareConsumeClaimed && (leavePending || sessionSwitchPending || batchRunning || confirmBusyIds.isNotEmpty() || recheckBusyIds.isNotEmpty() || recheckingUnknown)) {
                importing = false
                shareConsumeClaimed = false
                return@with false
            }
            val deliveryId =
                pendingShareDeliveryId
                    ?: run {
                        importing = false
                        shareConsumeClaimed = false
                        importMessage = DARK_IMPORT_SHARE_UNAVAILABLE_MESSAGE
                        return@with false
                    }
            if (!shareConsumeClaimed) {
                importing = true
            }
            shareConsumeClaimed = false
            try {
                val file =
                    try {
                        currentGateway.takeSharedImportFile(deliveryId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        null
                    }
                if (file == null) {
                    importMessage = DARK_IMPORT_SHARE_UNAVAILABLE_MESSAGE
                    return@with false
                }
                runIntake(format, file)
                true
            } finally {
                if (pendingShareDeliveryId == deliveryId) pendingShareDeliveryId = null
                importing = false
                shareConsumeClaimed = false
            }
        }
    }

    suspend fun handlePickResult(result: ImportFilePickResult) {
        with(state) {
            when (result) {
                is ImportFilePickResult.Picked -> {
                    val format = activePickFormatId ?: selectedFormatId
                    activePickFormatId = null
                    if (format == null) {
                        importMessage = "请先选择账单格式"
                    } else if (leave.noteLeaveConflictIfPending()) {
                        return
                    } else if (importing || sessionSwitchPending || batchRunning || confirmBusyIds.isNotEmpty() || recheckBusyIds.isNotEmpty() || recheckingUnknown) {
                        importMessage = DARK_IMPORT_LEAVE_BUSY_BLOCKED_MESSAGE
                        return
                    } else {
                        runIntake(format, result.file)
                    }
                }
                ImportFilePickResult.Cancelled -> {
                    activePickFormatId = null
                    importMessage = "已取消选择文件"
                }
                is ImportFilePickResult.Failed -> {
                    activePickFormatId = null
                    importMessage = "打不开文件选择器，请稍后再试"
                }
            }
        }
    }

    private suspend fun runIntake(
        format: ImportFormatId,
        file: PickedImportFile,
    ) {
        with(state) {
            val currentGateway = gateway ?: return
            importing = true
            importProgress = DarkImportProgress(DarkImportParseStage.READING_FILE)
            pendingCompletedImport = null
            importMessage = null
            intakeSummaryLines = emptyList()
            intakeRejectedLines = emptyList()
            intakeRejectedCount = 0
            try {
                val result =
                    try {
                        currentGateway.intakePickedFile(format, file) { progress ->
                            importProgress = progress
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        DarkImportIntakeResult.Unavailable("导入失败，请稍后再试")
                    }
                intakeSummaryLines = darkImportIntakeSummaryLines(file.displayName, result)
                val rejectedLines = darkImportRejectedRecordLines(result)
                val rejectedCount = darkImportRejectedRecordCount(result)
                intakeRejectedLines = rejectedLines
                intakeRejectedCount = rejectedCount
                when (result) {
                    is DarkImportIntakeResult.Intaken -> {
                        if (hasUnsavedDraftChanges && !flushPendingChanges()) {
                            val message =
                                if (draftDirtyCandidateIds.isNotEmpty()) {
                                    DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
                                } else {
                                    DARK_IMPORT_SELECTION_SAVE_FAILED_MESSAGE
                                }
                            importMessage = message
                            previewNotice = message
                            return
                        }
                        importMessage = null
                        sessionCoordinator.resetImportSessionState(preserveUnknown = true)
                        intakeRejectedLines = rejectedLines
                        intakeRejectedCount = rejectedCount
                        val sessionRef = result.sessionInputRef
                        val accepted =
                            result.outcome is ImportFileIntakeOutcome.Accepted ||
                                result.outcome is ImportFileIntakeOutcome.NoChangeAll
                        if (accepted && sessionRef != null) {
                            val prefills = darkSelfEntryPrefillsFromOutcome(result.outcome)
                            val protectedPanelActive =
                                step != DarkMineStep.ENTRY &&
                                    step != DarkMineStep.ACCOUNT_LINK &&
                                    step != DarkMineStep.PREVIEW
                            val protectedOperationActive =
                                sessionUndoBusy ||
                                    sessionUndoUnknown ||
                                    tagMerchantBusy ||
                                    backupRestoreBusy ||
                                    backupRestoreConfirming ||
                                    backupRestoreTerminal ||
                                    routeReplacementBusy ||
                                    routeReplacementUnresolved ||
                                    sessionSwitchPending ||
                                    confirmBusyIds.isNotEmpty() ||
                                    batchRunning ||
                                    recheckBusyIds.isNotEmpty() ||
                                    recheckingUnknown
                            if (protectedPanelActive || protectedOperationActive) {
                                // A protected sub-panel is still active: never destroy it / overwrite
                                // step = ACCOUNT_LINK. Stash the completion and apply it safely later.
                                pendingCompletedImport =
                                    DarkPendingCompletedImport(
                                        sessionInputRef = sessionRef,
                                        formatId = format.value,
                                        selfEntryPrefills = prefills,
                                        rejectedLines = rejectedLines,
                                        rejectedCount = rejectedCount,
                                    )
                                importMessage = null
                            } else {
                                intakeSelfEntryPrefills = prefills
                                // runIntake owns `importing`; switch the session directly so the intake
                                // completion is not rejected by the public session-switch guard.
                                sessionCoordinator.changeImportSession(sessionRef, format.value)
                            }
                        } else {
                            if (!accepted) importMessage = intakeSummaryLines.lastOrNull()
                            loadPending()
                        }
                    }
                    is DarkImportIntakeResult.ExceedsLimit,
                    is DarkImportIntakeResult.ReadFailed,
                    is DarkImportIntakeResult.Unavailable,
                    -> importMessage = intakeSummaryLines.lastOrNull() ?: "导入失败，请稍后再试"
                }
            } finally {
                importing = false
                importProgress = null
            }
        }
    }

    /** True only when a stashed late intake can now switch safely without destroying a panel. */
    fun canApplyPendingCompletedImport(): Boolean =
        with(state) {
            if (pendingCompletedImport == null) return@with false
            val onMainImportStep =
                step == DarkMineStep.ENTRY || step == DarkMineStep.ACCOUNT_LINK || step == DarkMineStep.PREVIEW
            onMainImportStep && !hasActiveProtectedOperation
        }

    /** Applies a stashed late intake completion once the panel closed and protected work finished. */
    suspend fun consumePendingCompletedImportIfReady(): Boolean {
        return with(state) {
            val pending = pendingCompletedImport ?: return@with false
            if (!canApplyPendingCompletedImport()) return@with false
            pendingCompletedImport = null
            intakeSelfEntryPrefills = pending.selfEntryPrefills
            intakeRejectedLines = pending.rejectedLines
            intakeRejectedCount = pending.rejectedCount
            sessionCoordinator.changeImportSession(pending.sessionInputRef, pending.formatId)
            true
        }
    }
}
