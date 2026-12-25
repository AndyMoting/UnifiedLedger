package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.shell.DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
import com.unifiedledger.ui.shell.DarkImportAccountLink
import com.unifiedledger.ui.shell.DarkImportAccountLinkStatus
import com.unifiedledger.ui.shell.DarkImportAccountLinksResult
import com.unifiedledger.ui.shell.DarkImportAccountOption
import com.unifiedledger.ui.shell.DarkImportAccountSlot
import com.unifiedledger.ui.shell.DarkImportCategoryOption
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkImportPreviewResult
import com.unifiedledger.ui.shell.DarkImportPreviewSession
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.DarkReadableExportController
import com.unifiedledger.ui.shell.DarkReadableExportGateway
import com.unifiedledger.ui.shell.darkUnlinkedFooterHintFor
import com.unifiedledger.ui.shell.dispatchDarkMineSystemBack
import com.unifiedledger.ui.shell.launchGuardedMineLeave
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkMineNavigationAndSessionTest : DarkMineTestFixtures() {
    @Test
    fun stepOneAutoSelectsSameNameAccountAndSafeUnlinkedDefault() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val bankId = AccountId("account-bank")
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(
                    links =
                        listOf(
                            DarkImportAccountLink(
                                accountLinkKey = "wechat",
                                label = "微信零钱",
                                rowCount = 2L,
                                mappedAccountId = null,
                                status = DarkImportAccountLinkStatus.MISSING,
                            ),
                        ),
                    accounts =
                        listOf(
                            DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, active = true),
                            DarkImportAccountOption(bankId, "微信零钱", AccountKind.ASSET, active = true),
                        ),
                    unlinkedRowCount = 3,
                )
            val controller = DarkMineController(gateway)
            assertTrue(controller.filterOnlyExpenseAndIncome)

            controller.beginImportSession(sessionInputRef, format.value)

            assertEquals(bankId, controller.accountLinkSelections["wechat"])
            assertEquals(0, controller.unmappedCount)
            assertEquals(bankId, controller.unlinkedDefaultAccountId)

            controller.selectUnlinkedDefaultAccount(accountId)
            assertEquals(accountId, controller.unlinkedDefaultAccountId)
        }

    @Test
    fun stepOneFooterHintUpdatesSynchronouslyWithSelectedDefaultAccount() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val wechatId = AccountId("account-wechat")
            val activeAccounts =
                listOf(
                    DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, active = true),
                    DarkImportAccountOption(wechatId, "微信零钱", AccountKind.ASSET, active = true),
                )
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(
                    links = emptyList(),
                    accounts = activeAccounts,
                    unlinkedRowCount = 3,
                )
            val controller = DarkMineController(gateway)

            controller.beginImportSession(sessionInputRef, format.value)

            assertEquals(DarkMineStep.ACCOUNT_LINK, controller.step)
            assertEquals(wechatId, controller.unlinkedDefaultAccountId)
            assertEquals("另有 3 笔未标明支付方式，将默认记入「微信零钱」", controller.unlinkedFooterHint)

            controller.selectUnlinkedDefaultAccount(accountId)
            assertEquals(accountId, controller.unlinkedDefaultAccountId)
            assertEquals("另有 3 笔未标明支付方式，将默认记入「现金」", controller.unlinkedFooterHint)

            val inactiveId = AccountId("account-old")
            controller.selectUnlinkedDefaultAccount(inactiveId)
            assertEquals(accountId, controller.unlinkedDefaultAccountId)
            assertEquals("另有 3 笔未标明支付方式，将默认记入「现金」", controller.unlinkedFooterHint)

            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(
                    links = emptyList(),
                    accounts =
                        listOf(
                            DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, active = false),
                            DarkImportAccountOption(wechatId, "微信零钱", AccountKind.ASSET, active = true),
                        ),
                    unlinkedRowCount = 3,
                )
            controller.retryAccountLinks()
            assertEquals(wechatId, controller.unlinkedDefaultAccountId)
            assertEquals("另有 3 笔未标明支付方式，将默认记入「微信零钱」", controller.unlinkedFooterHint)

            assertEquals(
                "另有 3 笔未标明支付方式，将在下一步选择账户",
                darkUnlinkedFooterHintFor(
                    3,
                    inactiveId,
                    activeAccounts + DarkImportAccountOption(inactiveId, "旧卡", AccountKind.ASSET, active = false),
                ),
            )
        }

    @Test
    fun stepOneFooterHintClearsWhenNoActiveDefaultAccount() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val inactiveId = AccountId("account-old")
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(
                    links = emptyList(),
                    accounts = listOf(DarkImportAccountOption(inactiveId, "旧卡", AccountKind.ASSET, active = false)),
                    unlinkedRowCount = 2,
                )
            val controller = DarkMineController(gateway)

            controller.beginImportSession(sessionInputRef, format.value)

            assertNull(controller.unlinkedDefaultAccountId)
            assertEquals("另有 2 笔未标明支付方式，将在下一步选择账户", controller.unlinkedFooterHint)

            controller.selectUnlinkedDefaultAccount(inactiveId)
            assertNull(controller.unlinkedDefaultAccountId)
            assertEquals("另有 2 笔未标明支付方式，将在下一步选择账户", controller.unlinkedFooterHint)
        }

    @Test
    fun unlinkedOnlySessionReturnsFromPreviewToStepOne() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val pendingItem = item()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(
                    links = emptyList(),
                    accounts = listOf(DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, active = true)),
                    unlinkedRowCount = 2,
                )
            gateway.pendingResult = pendingPage(pendingItem)
            val controller = DarkMineController(gateway)

            controller.beginImportSession(sessionInputRef, format.value)
            assertEquals(DarkMineStep.ACCOUNT_LINK, controller.step)

            controller.proceedToPreview()
            assertEquals(DarkMineStep.PREVIEW, controller.step)

            assertTrue(controller.goBackStep())
            assertEquals(DarkMineStep.ACCOUNT_LINK, controller.step)
        }

    @Test
    fun systemBackStepsBackThroughImportWizardReadableExportAndBlocksWhileExportRunning() =
        runBlocking {
            val cashId = AccountId("a-cash")
            val gateway =
                DarkMineScriptedImportGateway().apply {
                    accountLinksResult =
                        DarkImportAccountLinksResult.Loaded(
                            links =
                                listOf(
                                    DarkImportAccountLink(
                                        accountLinkKey = "零钱",
                                        label = "零钱",
                                        rowCount = 1,
                                        mappedAccountId = cashId,
                                        status = DarkImportAccountLinkStatus.LINKED,
                                    ),
                                ),
                            accounts = listOf(DarkImportAccountOption(cashId, "现金", AccountKind.ASSET)),
                            unlinkedRowCount = 0,
                        )
                    previewSessionProvider = { ref, fmt, _ ->
                        DarkImportPreviewResult.Loaded(
                            DarkImportPreviewSession(
                                sessionInputRef = ref,
                                formatId = fmt,
                                items = listOf(item(candidateId = candidateId)),
                                accounts = listOf(DarkImportAccountOption(cashId, "现金", AccountKind.ASSET)),
                                expenseCategories = listOf(DarkImportCategoryOption(categoryId, "餐饮")),
                                incomeCategories = emptyList(),
                                nextAfterCandidateId = null,
                            ),
                        )
                    }
                }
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
            val exportController = DarkReadableExportController(exportGateway)
            var mineClosedCount = 0

            controller.beginImportSession(sessionInputRef, format.value)
            assertEquals(DarkMineStep.ACCOUNT_LINK, controller.step)
            controller.proceedToPreview()
            assertEquals(DarkMineStep.PREVIEW, controller.step)

            dispatchDarkMineSystemBack(controller, exportController) { mineClosedCount += 1 }
            assertEquals(DarkMineStep.ACCOUNT_LINK, controller.step)
            assertEquals(0, mineClosedCount)

            dispatchDarkMineSystemBack(controller, exportController) { mineClosedCount += 1 }
            assertEquals(DarkMineStep.ENTRY, controller.step)
            assertEquals(0, mineClosedCount)

            controller.openReadableExport()
            assertEquals(DarkMineStep.READABLE_EXPORT, controller.step)
            exportController.start(CoroutineScope(EmptyCoroutineContext))
            assertTrue(exportController.running)

            dispatchDarkMineSystemBack(controller, exportController) { mineClosedCount += 1 }
            assertEquals(DarkMineStep.READABLE_EXPORT, controller.step)
            assertEquals(0, mineClosedCount)

            val idleExportController = DarkReadableExportController(exportGateway)
            dispatchDarkMineSystemBack(controller, idleExportController) { mineClosedCount += 1 }
            assertEquals(DarkMineStep.ENTRY, controller.step)
            assertEquals(0, mineClosedCount)

            dispatchDarkMineSystemBack(controller, idleExportController) { mineClosedCount += 1 }
            assertEquals(1, mineClosedCount)
        }

    @Test
    fun changingUnlinkedDefaultAccountInStep1UpdatesUneditedDraftsAndPreservesManualAccountEdits() =
        runBlocking {
            val accountA = AccountId("a-default-1")
            val accountB = AccountId("a-default-2")
            val accountCustom = AccountId("a-custom")
            val candUnedited = ImportCandidateId("cand-unedited")
            val candEdited = ImportCandidateId("cand-edited")
            val accountsList =
                listOf(
                    DarkImportAccountOption(accountA, "零钱", AccountKind.ASSET),
                    DarkImportAccountOption(accountB, "储蓄卡", AccountKind.ASSET),
                    DarkImportAccountOption(accountCustom, "现金", AccountKind.ASSET),
                )
            val gateway =
                DarkMineScriptedImportGateway().apply {
                    accountLinksResult =
                        DarkImportAccountLinksResult.Loaded(
                            links = emptyList(),
                            accounts = accountsList,
                            unlinkedRowCount = 2,
                        )
                    previewSessionProvider = { ref, fmt, defaultUnlinked ->
                        DarkImportPreviewResult.Loaded(
                            DarkImportPreviewSession(
                                sessionInputRef = ref,
                                formatId = fmt,
                                items =
                                    listOf(
                                        item(
                                            candidateId = candUnedited,
                                            defaultDecision =
                                                DarkImportConfirmDecision(
                                                    categoryId = categoryId,
                                                    fundingAccountId = defaultUnlinked,
                                                ),
                                        ),
                                        item(
                                            candidateId = candEdited,
                                            defaultDecision =
                                                DarkImportConfirmDecision(
                                                    categoryId = categoryId,
                                                    fundingAccountId = defaultUnlinked,
                                                ),
                                        ),
                                    ),
                                accounts = accountsList,
                                expenseCategories = listOf(DarkImportCategoryOption(categoryId, "餐饮")),
                                incomeCategories = emptyList(),
                                nextAfterCandidateId = null,
                            ),
                        )
                    }
                }
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            controller.selectUnlinkedDefaultAccount(accountA)
            controller.proceedToPreview()

            assertEquals(accountA, controller.decisionFor(candUnedited).fundingAccountId)
            assertEquals(accountA, controller.decisionFor(candEdited).fundingAccountId)

            controller.selectPreviewAccount(candEdited, DarkImportAccountSlot.FUNDING, accountCustom)
            assertEquals(accountCustom, controller.decisionFor(candEdited).fundingAccountId)

            assertTrue(controller.goBackStep())
            assertEquals(DarkMineStep.ACCOUNT_LINK, controller.step)
            controller.selectUnlinkedDefaultAccount(accountB)
            controller.proceedToPreview()

            assertEquals(accountB, controller.decisionFor(candUnedited).fundingAccountId)
            assertEquals(accountCustom, controller.decisionFor(candEdited).fundingAccountId)
        }

    @Test
    fun crossSessionSameCandidateIdDropsPreviousManualAccountSlotEdits() =
        runBlocking {
            val accountA = AccountId("a-session-1")
            val accountB = AccountId("a-session-2")
            val accountCustom = AccountId("a-session-custom")
            val candId = ImportCandidateId("cand-shared")
            val accountsList =
                listOf(
                    DarkImportAccountOption(accountA, "现金", AccountKind.ASSET),
                    DarkImportAccountOption(accountB, "银行卡", AccountKind.ASSET),
                    DarkImportAccountOption(accountCustom, "零钱", AccountKind.ASSET),
                )
            val gateway =
                DarkMineScriptedImportGateway().apply {
                    accountLinksResult =
                        DarkImportAccountLinksResult.Loaded(
                            links = emptyList(),
                            accounts = accountsList,
                            unlinkedRowCount = 1,
                        )
                    previewSessionProvider = { ref, fmt, preferred ->
                        DarkImportPreviewResult.Loaded(
                            DarkImportPreviewSession(
                                sessionInputRef = ref,
                                formatId = fmt,
                                items =
                                    listOf(
                                        item(
                                            candidateId = candId,
                                            reviewRow = row(candidateId = candId),
                                            defaultDecision =
                                                DarkImportConfirmDecision(
                                                    categoryId = categoryId,
                                                    fundingAccountId = preferred,
                                                ),
                                        ),
                                    ),
                                accounts = accountsList,
                                expenseCategories = listOf(DarkImportCategoryOption(categoryId, "餐饮")),
                                incomeCategories = emptyList(),
                                nextAfterCandidateId = null,
                            ),
                        )
                    }
                }
            val controller = DarkMineController(gateway)

            controller.beginImportSession("session-1", format.value)
            controller.selectUnlinkedDefaultAccount(accountA)
            controller.proceedToPreview()
            controller.selectPreviewAccount(candId, DarkImportAccountSlot.FUNDING, accountCustom)
            assertEquals(accountCustom, controller.decisionFor(candId).fundingAccountId)

            // Returning to an earlier step inside the SAME session preserves the manual slot edit.
            assertTrue(controller.goBackStep())
            controller.proceedToPreview()
            assertEquals(accountCustom, controller.decisionFor(candId).fundingAccountId)

            // A new session with the same candidate id must not inherit the previous manual edit.
            controller.beginImportSession("session-2", format.value)
            controller.selectUnlinkedDefaultAccount(accountB)
            controller.proceedToPreview()
            assertEquals(accountB, controller.decisionFor(candId).fundingAccountId)
        }

    @Test
    fun explicitlyDeselectedCandidateIsNotAutoReselectedAndConfirmAllSkipsIt(): Unit =
        runBlocking {
            val refundId = ImportCandidateId("candidate-refund-deselected")
            val refundRow =
                row(
                    candidateId = refundId,
                    directionToken = "in",
                    statusToken = "refund_settled",
                    fundingRuleId = "wechat-refund-income-v1",
                    counterpartyText = "退款",
                    sessionSelectedOverride = false,
                )
            val refundItem =
                item(
                    candidateId = refundId,
                    reviewRow = refundRow,
                    defaultDecision =
                        DarkImportConfirmDecision(
                            categoryId = CategoryId("category-refund"),
                            fundingAccountId = accountId,
                        ),
                    usesIncomeCategory = true,
                    needsCategory = true,
                    needsRoutePreAppend = true,
                )
            val gateway = DarkMineScriptedImportGateway()
            gateway.pendingResult = pendingPage(refundItem)
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)

            assertEquals(DarkMineStep.PREVIEW, controller.step)
            assertFalse(refundId in controller.selectedCandidateIds)
            assertTrue(controller.visiblePreviewItems.any { it.candidateId == refundId })

            // Re-entering the preview in the same session still honors the explicit deselection.
            assertTrue(controller.goBackStep())
            controller.enterPreview()
            assertFalse(refundId in controller.selectedCandidateIds)

            // One-click confirm skips the explicitly unchecked row.
            controller.confirmAllReadyPending()
            assertTrue(gateway.confirmCalls.isEmpty())
            assertFalse(refundId in controller.selectedCandidateIds)

            // A manual re-check is honored, then an explicit deselect stays off across re-entry.
            controller.togglePreviewSelection(refundId)
            assertTrue(refundId in controller.selectedCandidateIds)
            controller.togglePreviewSelection(refundId)
            assertTrue(controller.goBackStep())
            controller.enterPreview()
            assertFalse(refundId in controller.selectedCandidateIds)
        }

    @Test
    fun ledgerExitAfterPartialBatchSuccessDoesNotNavigateWhenDraftFlushFails() =
        runBlocking {
            val (gateway, controller, remainingId) = controllerAfterPartialBatchLeavingEditableCandidate()
            gateway.saveDecisionDraftResult = false
            var navigations = 0
            var unknownHoists = 0
            val settledShares = mutableListOf<String?>()

            launchGuardedMineLeave(
                controller = controller,
                scope = this,
                onShareDeliverySettled = { settledShares += it },
                onUnknownStateChange = { unknownHoists += 1 },
                navigate = { navigations += 1 },
            )?.join()

            assertEquals(0, navigations)
            assertEquals(0, unknownHoists)
            assertTrue(settledShares.isEmpty())
            assertFalse(controller.leavePending)
            assertTrue(controller.hasUnsavedDraftChanges)
            assertTrue(remainingId in controller.draftDirtyCandidateIds)
            assertEquals(CategoryId("category-other"), controller.decisionFor(remainingId).categoryId)
            assertEquals(DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE, controller.previewNotice)
            assertEquals(listOf(remainingId), gateway.savedDraftCalls.map { it.first })
            assertEquals(listOf(remainingId), controller.pendingItems.map { it.candidateId })
        }

    @Test
    fun ledgerExitAfterPartialBatchSuccessWaitsForSuspendedFlushThenNavigatesOnce() =
        runBlocking {
            val (gateway, controller, remainingId) = controllerAfterPartialBatchLeavingEditableCandidate()
            gateway.saveDecisionDraftResult = true
            gateway.saveDraftStarted = CompletableDeferred()
            gateway.saveDraftGate = CompletableDeferred()
            var navigations = 0
            var unknownHoists = 0
            val settledShares = mutableListOf<String?>()

            val job =
                launchGuardedMineLeave(
                    controller = controller,
                    scope = this,
                    onShareDeliverySettled = { settledShares += it },
                    onUnknownStateChange = { unknownHoists += 1 },
                    navigate = { navigations += 1 },
                )
            val launched = assertNotNull(job)
            gateway.saveDraftStarted!!.await()
            assertTrue(controller.leavePending)
            assertEquals(0, navigations)
            assertEquals(0, unknownHoists)
            assertTrue(controller.hasUnsavedDraftChanges)
            assertTrue(remainingId in controller.draftDirtyCandidateIds)
            assertEquals(listOf(remainingId), controller.pendingItems.map { it.candidateId })

            gateway.saveDraftGate!!.complete(Unit)
            launched.join()

            assertEquals(1, navigations)
            assertEquals(1, unknownHoists)
            assertTrue(settledShares.isEmpty())
            assertFalse(controller.leavePending)
            assertFalse(controller.hasUnsavedDraftChanges)
            assertEquals(CategoryId("category-other"), controller.decisionFor(remainingId).categoryId)
            assertEquals(listOf(remainingId), gateway.savedDraftCalls.map { it.first })
            assertEquals(listOf(remainingId), controller.pendingItems.map { it.candidateId })
        }

    @Test
    fun ledgerExitAfterPartialBatchSuccessCancelsNavigationWhenDraftChangesDuringSuspendedFlush() =
        runBlocking {
            val (gateway, controller, remainingId) = controllerAfterPartialBatchLeavingEditableCandidate()
            gateway.saveDecisionDraftResult = true
            gateway.saveDraftStarted = CompletableDeferred()
            gateway.saveDraftGate = CompletableDeferred()
            var navigations = 0
            var unknownHoists = 0

            val job =
                launchGuardedMineLeave(
                    controller = controller,
                    scope = this,
                    onUnknownStateChange = { unknownHoists += 1 },
                    navigate = { navigations += 1 },
                )
            val launched = assertNotNull(job)
            gateway.saveDraftStarted!!.await()
            assertTrue(controller.leavePending)

            // A newer edit lands while the older draft write is suspended: the post-suspension
            // validation must refuse to leave with the newer local edit still dirty.
            controller.selectPreviewCategory(remainingId, categoryId)
            gateway.saveDraftGate!!.complete(Unit)
            launched.join()

            assertEquals(0, navigations)
            assertEquals(0, unknownHoists)
            assertFalse(controller.leavePending)
            assertTrue(controller.hasUnsavedDraftChanges)
            assertTrue(remainingId in controller.draftDirtyCandidateIds)
            assertEquals(categoryId, controller.decisionFor(remainingId).categoryId)
            assertEquals(DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE, controller.previewNotice)
        }

    @Test
    fun guardedMineLeaveWithoutUnsavedDraftsNavigatesImmediatelyAndFinishesLeave() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            gateway.pendingResult = pendingPage(item())
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            var navigations = 0
            var unknownHoists = 0

            val job =
                launchGuardedMineLeave(
                    controller = controller,
                    scope = this,
                    onUnknownStateChange = { unknownHoists += 1 },
                    navigate = { navigations += 1 },
                )

            assertNull(job)
            assertEquals(1, navigations)
            assertEquals(1, unknownHoists)
            assertFalse(controller.leavePending)
            assertFalse(controller.hasUnsavedDraftChanges)
        }
}
