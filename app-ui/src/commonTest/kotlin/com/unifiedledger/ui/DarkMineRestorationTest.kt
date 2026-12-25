package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.shell.DarkImportAccountLinksResult
import com.unifiedledger.ui.shell.DarkImportAccountOption
import com.unifiedledger.ui.shell.DarkImportAccountSlot
import com.unifiedledger.ui.shell.DarkImportCategoryOption
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkImportPreviewResult
import com.unifiedledger.ui.shell.DarkImportPreviewSession
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineSavedState
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.DarkReadableExportController
import com.unifiedledger.ui.shell.DarkReadableExportGateway
import com.unifiedledger.ui.shell.darkExportInterruptedNotice
import com.unifiedledger.ui.shell.darkExportNoticeOnRestore
import com.unifiedledger.ui.shell.darkMineSavedStateFromSaveable
import com.unifiedledger.ui.shell.darkMineSavedStateToSaveable
import com.unifiedledger.ui.shell.dispatchDarkMineSystemBack
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkMineRestorationTest : DarkMineTestFixtures() {
    @Test
    fun restoreAfterRecreationRehydratesSessionDraftsAndSelectionFromGatewayPorts() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val otherCategoryId = CategoryId("category-other")
            val defaultAccountId = AccountId("account-wechat")
            val restoredCategory = CategoryId("category-restored")
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(
                    links = emptyList(),
                    accounts =
                        listOf(
                            DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, active = true),
                            DarkImportAccountOption(defaultAccountId, "微信零钱", AccountKind.ASSET, active = true),
                        ),
                    unlinkedRowCount = 1,
                )
            val previewItem =
                item(
                    defaultDecision =
                        DarkImportConfirmDecision(
                            categoryId = categoryId,
                            fundingAccountId = defaultAccountId,
                        ),
                )
            gateway.previewSessionProvider = { ref, fmt, preferred ->
                DarkImportPreviewResult.Loaded(
                    DarkImportPreviewSession(
                        sessionInputRef = ref,
                        formatId = fmt,
                        items =
                            listOf(
                                previewItem.copy(
                                    defaultDecision =
                                        DarkImportConfirmDecision(
                                            categoryId = otherCategoryId,
                                            fundingAccountId = preferred,
                                        ),
                                ),
                            ),
                        accounts =
                            listOf(
                                DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, active = true),
                                DarkImportAccountOption(defaultAccountId, "微信零钱", AccountKind.ASSET, active = true),
                            ),
                        expenseCategories =
                            listOf(
                                DarkImportCategoryOption(categoryId, "餐饮"),
                                DarkImportCategoryOption(otherCategoryId, "其他支出"),
                                DarkImportCategoryOption(restoredCategory, "恢复分类"),
                            ),
                        incomeCategories = emptyList(),
                        nextAfterCandidateId = null,
                    ),
                )
            }
            gateway.restoredDraftsResult =
                mapOf(
                    candidateId to
                        DarkImportConfirmDecision(
                            categoryId = restoredCategory,
                            fundingAccountId = accountId,
                            assetLegAmountText = "10.00",
                            assetLegMinor = 1_000L,
                        ),
                )
            gateway.selectionOverridesResult = mapOf(candidateId to false)
            val controller =
                DarkMineController(gateway).apply {
                    applySavedState(
                        DarkMineSavedState(
                            step = DarkMineStep.PREVIEW,
                            activeSessionInputRef = sessionInputRef,
                            activeSessionFormatId = format.value,
                            unlinkedDefaultAccountId = defaultAccountId,
                            filterUnbooked = true,
                            filterOnlyExpenseAndIncome = true,
                            selectedFormatId = format,
                        ),
                    )
                }

            controller.startOrRestore()

            assertEquals(DarkMineStep.PREVIEW, controller.step)
            assertEquals(listOf(sessionInputRef), gateway.restoredDraftSessions)
            assertEquals(listOf(sessionInputRef), gateway.restoredSelectionSessions)
            assertEquals(defaultAccountId, controller.unlinkedDefaultAccountId)
            assertTrue(controller.filterUnbooked)
            assertTrue(controller.filterOnlyExpenseAndIncome)
            val decision = controller.decisionFor(candidateId)
            assertEquals(restoredCategory, decision.categoryId)
            assertEquals(accountId, decision.fundingAccountId)
            assertEquals(1_000L, decision.assetLegMinor)
            assertEquals("10.00", decision.assetLegAmountText)
            assertFalse(candidateId in controller.selectedCandidateIds)
            assertTrue(controller.pendingItems.any { it.candidateId == candidateId })
        }

    @Test
    fun restoredExportRunningStateDoesNotBlockBackAndReportsInterruption() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val exportGateway =
                object : DarkReadableExportGateway {
                    override val available: Boolean = true

                    override fun launchExport(
                        scope: CoroutineScope,
                        cancelRequested: () -> Boolean,
                        onProgress: (exportedRows: Long, totalRows: Int) -> Unit,
                        onResult: (com.unifiedledger.application.export.readable.ReadableLedgerExportResult) -> Unit,
                    ): Boolean = true
                }
            val controller = DarkMineController(gateway)
            controller.applySavedState(DarkMineSavedState(step = DarkMineStep.READABLE_EXPORT))
            val freshExportController = DarkReadableExportController(exportGateway)
            assertFalse(freshExportController.running)
            assertFalse(freshExportController.goBack())
            assertEquals(
                "上次导出已中断，请重新开始导出",
                darkExportInterruptedNotice(savedWasRunning = true, running = freshExportController.running),
            )
            assertNull(darkExportInterruptedNotice(savedWasRunning = false, running = freshExportController.running))
            assertNull(darkExportInterruptedNotice(savedWasRunning = true, running = true))

            var closed = 0
            dispatchDarkMineSystemBack(controller, freshExportController) { closed += 1 }
            assertEquals(DarkMineStep.ENTRY, controller.step)
            assertEquals(0, closed)
        }

    @Test
    fun restoredSelectionDoesNotBypassStaticFiltersAndDynamicUnselectedViewStillRestores() =
        runBlocking {
            val ordinaryId = ImportCandidateId("cand-restore-ordinary")
            val transferId = ImportCandidateId("cand-restore-transfer")
            val ordinary =
                item(
                    candidateId = ordinaryId,
                    reviewRow = row(candidateId = ordinaryId, sessionDefaultSelected = false),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = accountId),
                )
            val transfer =
                item(
                    candidateId = transferId,
                    reviewRow = row(candidateId = transferId, candidateKind = "transfer_flow", sessionDefaultSelected = false),
                    defaultDecision = DarkImportConfirmDecision(),
                    needsCategory = false,
                    accountSlots = listOf(DarkImportAccountSlot.FROM, DarkImportAccountSlot.TO),
                    selectable = true,
                )
            val accounts = listOf(DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, currencyPrecision = 2))
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = accounts, unlinkedRowCount = 0)
            gateway.previewSessionProvider = { ref, fmt, _ ->
                DarkImportPreviewResult.Loaded(
                    DarkImportPreviewSession(
                        sessionInputRef = ref,
                        formatId = fmt,
                        items = listOf(ordinary, transfer),
                        accounts = accounts,
                        expenseCategories = listOf(DarkImportCategoryOption(categoryId, "餐饮")),
                        incomeCategories = emptyList(),
                        nextAfterCandidateId = null,
                    ),
                )
            }
            gateway.selectionOverridesResult = mapOf(ordinaryId to true, transferId to true)
            val controller =
                DarkMineController(gateway).apply {
                    applySavedState(
                        DarkMineSavedState(
                            step = DarkMineStep.PREVIEW,
                            activeSessionInputRef = sessionInputRef,
                            activeSessionFormatId = format.value,
                            filterOnlyExpenseAndIncome = true,
                        ),
                    )
                }
            controller.startOrRestore()
            assertTrue(ordinaryId in controller.selectedCandidateIds)
            assertFalse(transferId in controller.selectedCandidateIds)
            controller.confirmBatch()
            assertEquals(setOf(ordinaryId), gateway.confirmBatchCalls.last())

            // "仅未勾选" is a dynamic view: restoring a selection through it must still keep the item.
            val dynamicId = ImportCandidateId("cand-restore-dynamic")
            val dynamicItem =
                item(
                    candidateId = dynamicId,
                    reviewRow = row(candidateId = dynamicId, sessionDefaultSelected = false),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = accountId),
                )
            val dynamicGateway = DarkMineScriptedImportGateway()
            dynamicGateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = accounts, unlinkedRowCount = 0)
            dynamicGateway.previewSessionProvider = { ref, fmt, _ ->
                DarkImportPreviewResult.Loaded(
                    DarkImportPreviewSession(
                        sessionInputRef = ref,
                        formatId = fmt,
                        items = listOf(dynamicItem),
                        accounts = accounts,
                        expenseCategories = listOf(DarkImportCategoryOption(categoryId, "餐饮")),
                        incomeCategories = emptyList(),
                        nextAfterCandidateId = null,
                    ),
                )
            }
            dynamicGateway.selectionOverridesResult = mapOf(dynamicId to true)
            val dynamicController =
                DarkMineController(dynamicGateway).apply {
                    applySavedState(
                        DarkMineSavedState(
                            step = DarkMineStep.PREVIEW,
                            activeSessionInputRef = sessionInputRef,
                            activeSessionFormatId = format.value,
                            filterUnselected = true,
                            filterOnlyExpenseAndIncome = true,
                        ),
                    )
                }
            dynamicController.startOrRestore()
            assertTrue(dynamicId in dynamicController.selectedCandidateIds)
        }

    @Test
    fun restoreKeepsPreviewLockedUntilDoneAndDropsStaleRestoreOnBack() =
        runBlocking {
            val accounts = listOf(DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, currencyPrecision = 2))
            val pendingItem =
                item(
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = accountId),
                )
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = accounts, unlinkedRowCount = 0)
            gateway.previewSessionProvider = { ref, fmt, _ ->
                DarkImportPreviewResult.Loaded(
                    DarkImportPreviewSession(
                        sessionInputRef = ref,
                        formatId = fmt,
                        items = listOf(pendingItem),
                        accounts = accounts,
                        expenseCategories = listOf(DarkImportCategoryOption(categoryId, "餐饮")),
                        incomeCategories = emptyList(),
                        nextAfterCandidateId = null,
                    ),
                )
            }
            gateway.restoredDraftsResult =
                mapOf(
                    candidateId to
                        DarkImportConfirmDecision(
                            categoryId = categoryId,
                            fundingAccountId = AccountId("account-restored"),
                        ),
                )
            val started = CompletableDeferred<Unit>()
            val gate = CompletableDeferred<Unit>()
            gateway.restoredDraftsStarted = started
            gateway.restoredDraftsGate = gate
            val controller =
                DarkMineController(gateway).apply {
                    applySavedState(
                        DarkMineSavedState(
                            step = DarkMineStep.PREVIEW,
                            activeSessionInputRef = sessionInputRef,
                            activeSessionFormatId = format.value,
                        ),
                    )
                }
            val job = launch { controller.startOrRestore() }
            started.await()
            assertTrue(controller.previewLoading)
            controller.selectPreviewAccount(candidateId, DarkImportAccountSlot.FUNDING, AccountId("account-wechat"))
            assertEquals(accountId, controller.decisionFor(candidateId).fundingAccountId)
            assertTrue(controller.goBackStep())
            assertEquals(DarkMineStep.ENTRY, controller.step)
            gate.complete(Unit)
            job.join()
            assertEquals(DarkMineStep.ENTRY, controller.step)
            assertEquals(accountId, controller.decisionFor(candidateId).fundingAccountId)
        }

    @Test
    fun restoredDraftMarksManualEditsAgainstUnmergedBaseSoStepOneChangesDoNotOverwriteThem() =
        runBlocking {
            val customAccount = AccountId("account-custom")
            val otherDefault = AccountId("account-other")
            val accounts =
                listOf(
                    DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, currencyPrecision = 2),
                    DarkImportAccountOption(AccountId("account-wechat"), "微信零钱", AccountKind.ASSET, currencyPrecision = 2),
                    DarkImportAccountOption(otherDefault, "其他卡", AccountKind.ASSET, currencyPrecision = 2),
                    DarkImportAccountOption(customAccount, "自定义卡", AccountKind.ASSET, currencyPrecision = 2),
                )
            val restoredCategory = CategoryId("category-restored")
            val baseDefault = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = accountId)
            val previewItem =
                item(
                    baseDefaultDecision = baseDefault,
                    defaultDecision = DarkImportConfirmDecision(categoryId = CategoryId("category-other"), fundingAccountId = AccountId("account-wechat")),
                )
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = accounts, unlinkedRowCount = 1)
            gateway.previewSessionProvider = { ref, fmt, preferred ->
                DarkImportPreviewResult.Loaded(
                    DarkImportPreviewSession(
                        sessionInputRef = ref,
                        formatId = fmt,
                        items =
                            listOf(
                                previewItem.copy(
                                    defaultDecision =
                                        DarkImportConfirmDecision(
                                            categoryId = CategoryId("category-other"),
                                            fundingAccountId = preferred ?: accountId,
                                        ),
                                ),
                            ),
                        accounts = accounts,
                        expenseCategories = listOf(DarkImportCategoryOption(restoredCategory, "恢复分类")),
                        incomeCategories = emptyList(),
                        nextAfterCandidateId = null,
                    ),
                )
            }
            gateway.restoredDraftsResult =
                mapOf(
                    candidateId to
                        DarkImportConfirmDecision(
                            categoryId = restoredCategory,
                            fundingAccountId = customAccount,
                        ),
                )
            val controller =
                DarkMineController(gateway).apply {
                    applySavedState(
                        DarkMineSavedState(
                            step = DarkMineStep.PREVIEW,
                            activeSessionInputRef = sessionInputRef,
                            activeSessionFormatId = format.value,
                            unlinkedDefaultAccountId = AccountId("account-wechat"),
                        ),
                    )
                }
            controller.startOrRestore()
            assertEquals(customAccount, controller.decisionFor(candidateId).fundingAccountId)
            assertEquals(restoredCategory, controller.decisionFor(candidateId).categoryId)
            assertTrue(candidateId in controller.userEditedCategoryCandidateIds)

            assertTrue(controller.goBackStep())
            assertEquals(DarkMineStep.ACCOUNT_LINK, controller.step)
            controller.selectUnlinkedDefaultAccount(otherDefault)
            controller.proceedToPreview()
            assertEquals(customAccount, controller.decisionFor(candidateId).fundingAccountId)
            assertEquals(restoredCategory, controller.decisionFor(candidateId).categoryId)
        }

    @Test
    fun backDuringSuspendedAccountLinkRestoreClearsLoadingAndBusy(): Unit =
        runBlocking {
            val accounts = listOf(DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, currencyPrecision = 2))
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = accounts, unlinkedRowCount = 0)
            gateway.accountLinksStarted = CompletableDeferred()
            gateway.accountLinksGate = CompletableDeferred()
            val controller =
                DarkMineController(gateway).apply {
                    applySavedState(
                        DarkMineSavedState(
                            step = DarkMineStep.ACCOUNT_LINK,
                            activeSessionInputRef = sessionInputRef,
                            activeSessionFormatId = format.value,
                        ),
                    )
                }
            val job = launch { controller.startOrRestore() }
            gateway.accountLinksStarted!!.await()
            assertTrue(controller.accountLinksLoading)
            assertTrue(controller.isImportWorkBusy)

            assertTrue(controller.goBackStep())
            assertEquals(DarkMineStep.ENTRY, controller.step)
            assertFalse(controller.accountLinksLoading)
            assertFalse(controller.isImportWorkBusy)

            gateway.accountLinksGate!!.complete(Unit)
            job.join()
            assertFalse(controller.accountLinksLoading)
            assertEquals(DarkMineStep.ENTRY, controller.step)
            assertFalse(controller.isImportWorkBusy)
        }

    @Test
    fun interruptedExportNoticeIsConsumedOnceAndDoesNotRepeat() {
        val first = darkExportNoticeOnRestore(savedWasRunning = true, running = false)
        assertTrue(first.notice?.contains("导出") == true)
        assertFalse(first.savedExportRunningAfter)
        val second = darkExportNoticeOnRestore(savedWasRunning = first.savedExportRunningAfter, running = false)
        assertNull(second.notice)
        assertFalse(second.savedExportRunningAfter)
    }

    @Test
    fun dirtyDraftSnapshotRestoresOnlyActuallyEditedFields() =
        runBlocking {
            val pendingItem = item()
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(pendingItem)
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            controller.selectPreviewAccount(candidateId, DarkImportAccountSlot.FUNDING, AccountId("account-wechat"))
            assertTrue(candidateId in controller.draftDirtyCandidateIds)
            assertFalse(candidateId in controller.userEditedCategoryCandidateIds)

            val decoded =
                darkMineSavedStateFromSaveable(
                    darkMineSavedStateToSaveable(controller.snapshotForSave()),
                )
            val snapshot = decoded.dirtyDrafts.getValue(candidateId)
            assertFalse(snapshot.editedCategory)
            assertEquals(setOf(DarkImportAccountSlot.FUNDING), snapshot.editedSlots)
            assertFalse(snapshot.editedRefund)
            assertFalse(snapshot.editedAssetLeg)
            assertFalse(snapshot.editedCreditLeg)

            val restored = DarkMineController(gateway).apply { applySavedState(decoded) }
            restored.startOrRestore()
            assertFalse(candidateId in restored.userEditedCategoryCandidateIds)
            assertEquals(AccountId("account-wechat"), restored.decisionFor(candidateId).fundingAccountId)
        }
}
