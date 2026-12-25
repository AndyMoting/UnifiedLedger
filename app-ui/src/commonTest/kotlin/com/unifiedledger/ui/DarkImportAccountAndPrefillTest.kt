package com.unifiedledger.ui

import com.unifiedledger.application.ImportAccountLinkSummary
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDecisionDraftInput
import com.unifiedledger.application.ImportDecisionDraftShape
import com.unifiedledger.application.ImportFallbackCategories
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.ui.shell.DarkImportAccountLinkStatus
import com.unifiedledger.ui.shell.DarkImportAccountLinksResult
import com.unifiedledger.ui.shell.DarkImportBatchResult
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkImportLinkWriteResult
import com.unifiedledger.ui.shell.DarkImportPreviewResult
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.LedgerLeaseDarkLedgerReadGateway
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkImportAccountAndPrefillTest : DarkImportTestSupport() {
    @Test
    fun accountLinksClassifyLinkedMissingAndInactive() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            world.accountLinkRead.summaries =
                listOf(
                    ImportAccountLinkSummary("statement", 3L, cashId),
                    ImportAccountLinkSummary("wechat", 2L, oldId),
                    ImportAccountLinkSummary("alipay", 1L, null),
                )
            world.accountLinkRead.unlinkedCount = 4

            val result = assertIs<DarkImportAccountLinksResult.Loaded>(world.gateway.loadAccountLinks("sess"))

            assertEquals(2, result.unmappedCount)
            assertEquals(4, result.unlinkedRowCount)
            val statement = result.links.single { it.accountLinkKey == "statement" }
            assertEquals("账单账户", statement.label)
            assertEquals(DarkImportAccountLinkStatus.LINKED, statement.status)
            assertEquals(DarkImportAccountLinkStatus.INACTIVE, result.links.single { it.accountLinkKey == "wechat" }.status)
            assertEquals(DarkImportAccountLinkStatus.MISSING, result.links.single { it.accountLinkKey == "alipay" }.status)
            assertTrue(result.accounts.any { it.accountId == oldId && !it.active })
        }

    @Test
    fun createAndLinkAccountCreatesThenSavesMappingAndFailureDoesNotSave() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            world.accountLinkWrite.events = world.events

            world.failCreateAccount = true
            val failed = world.gateway.createAndLinkAccount("wechat-xlsx", "alipay", "新卡", AccountKind.ASSET)
            assertIs<DarkImportLinkWriteResult.Failed>(failed)
            assertTrue(world.accountLinkWrite.saved.isEmpty())
            assertFalse("save" in world.events)
            assertTrue("create" in world.events)

            world.events.clear()
            world.failCreateAccount = false
            val saved = world.gateway.createAndLinkAccount("wechat-xlsx", "alipay", "新卡", AccountKind.ASSET)
            assertIs<DarkImportLinkWriteResult.Saved>(saved)
            assertEquals(world.createdAccountId, saved.accountId)
            assertEquals(
                mapOf("alipay" to world.createdAccountId),
                world.accountLinkWrite.saved
                    .single()
                    .second,
            )
            assertEquals(listOf("create", "save"), world.events)

            val saveResult = world.gateway.saveAccountLink("wechat-xlsx", "statement", bankId)
            assertIs<DarkImportLinkWriteResult.Saved>(saveResult)
            assertEquals(bankId, saveResult.accountId)
            assertEquals(
                mapOf("statement" to bankId),
                world.accountLinkWrite.saved
                    .last()
                    .second,
            )
        }

    @Test
    fun previewPrefillFollowsPriorityAndRequestsOnlyNeededFallbacks() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val rowMemory = row("cand-1", counterparty = "楼下便利店", accountLinkKey = "wechat")
            val rowSaved = row("cand-2", counterparty = "咖啡店", accountLinkKey = "wechat")
            val rowFallback = row("cand-3", counterparty = "新商户", accountLinkKey = "wechat")
            val rowIncome = row("cand-4", direction = "in", counterparty = "公司", accountLinkKey = "wechat")
            world.readPort.rows = listOf(rowMemory, rowSaved, rowFallback, rowIncome)
            world.accountLinkRead.mappings = mapOf("wechat" to bankId)
            world.merchantMemory.categories =
                mapOf(
                    "楼下便利店" to snackLeafId,
                    "咖啡店" to snackLeafId,
                    "公司" to salaryLeafId,
                )
            world.prefillRead.drafts =
                mapOf(
                    rowSaved.candidateId to
                        ImportDecisionDraftInput(
                            shape = ImportDecisionDraftShape.ORDINARY_FLOW,
                            categoryId = foodLeafId,
                            fundingAccountId = cashId,
                        ),
                )
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val loaded = assertIs<DarkImportPreviewResult.Loaded>(world.gateway.loadPreviewSession("sess", "wechat-xlsx"))
            val byId = loaded.session.items.associateBy { it.candidateId.value }

            assertEquals(snackLeafId, byId.getValue("cand-1").defaultDecision.categoryId)
            assertEquals(bankId, byId.getValue("cand-1").defaultDecision.fundingAccountId)

            // The saved draft beats the merchant memory and the account mapping.
            assertEquals(foodLeafId, byId.getValue("cand-2").defaultDecision.categoryId)
            assertEquals(cashId, byId.getValue("cand-2").defaultDecision.fundingAccountId)

            // No memory/draft: the standard expense fallback fills the category.
            assertEquals(otherLeafId, byId.getValue("cand-3").defaultDecision.categoryId)
            assertEquals(bankId, byId.getValue("cand-3").defaultDecision.fundingAccountId)

            assertEquals(salaryLeafId, byId.getValue("cand-4").defaultDecision.categoryId)

            val fallbackRequest = world.fallbackPort.requests.single()
            assertTrue(fallbackRequest.expenseOther)
            assertFalse(fallbackRequest.incomeOther)
            assertFalse(fallbackRequest.redPacketExpense)
            assertFalse(fallbackRequest.redPacketIncome)
            assertTrue(world.refreshCalls > 0)
            assertTrue(otherLeafId in loaded.session.fallbackCategoryIds)
        }

    @Test
    fun userEditedMerchantMemoriesExcludeFallbackCategories() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val rowFallbackEdited = row("cand-a", counterparty = "新商户", accountLinkKey = "wechat")
            val rowEdited = row("cand-b", counterparty = "咖啡店", accountLinkKey = "wechat")
            world.readPort.rows = listOf(rowFallbackEdited, rowEdited)

            val decisions =
                mapOf(
                    rowFallbackEdited.candidateId to DarkImportConfirmDecision(categoryId = otherLeafId, fundingAccountId = cashId),
                    rowEdited.candidateId to DarkImportConfirmDecision(categoryId = foodLeafId, fundingAccountId = cashId),
                )
            val result =
                world.gateway.confirmBatch(
                    sessionInputRef = "sess",
                    formatId = "wechat-xlsx",
                    candidateIds = setOf(rowFallbackEdited.candidateId, rowEdited.candidateId),
                    decisions = decisions,
                    userEditedCategoryCandidateIds = setOf(rowFallbackEdited.candidateId, rowEdited.candidateId),
                    fallbackCategoryIds = setOf(otherLeafId),
                )
            assertIs<DarkImportBatchResult.Completed>(result)

            assertEquals(1, world.merchantMemory.saved.size)
            assertEquals(
                mapOf("咖啡店" to foodLeafId),
                world.merchantMemory.saved
                    .single()
                    .second,
            )
            assertFalse(
                world.merchantMemory.saved
                    .single()
                    .second
                    .containsKey("新商户"),
            )
        }

    @Test
    fun previewFillsPlatformFallbackForUnlinkedRowsButNeverTouchesTransferFlow() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val unlinked = row("cand-unlinked", counterparty = "新商户", accountLinkKey = "/")
            val transfer = row("cand-transfer", candidateKind = "transfer_flow", direction = "out", accountLinkKey = "/")
            world.readPort.rows = listOf(unlinked, transfer)
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)

            val loaded =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx"),
                )
            val items = loaded.session.items.associateBy { it.candidateId.value }
            val filled = items.getValue("cand-unlinked").defaultDecision
            assertEquals(cashId, filled.fundingAccountId)
            assertEquals(otherLeafId, filled.categoryId)

            val untouched = items.getValue("cand-transfer").defaultDecision
            assertNull(untouched.fundingAccountId)
            assertNull(untouched.categoryId)
            assertNull(untouched.fromAccountId)
            assertNull(untouched.toAccountId)

            val preferred =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx", bankId),
                )
            assertEquals(
                bankId,
                preferred.session.items
                    .single { it.candidateId.value == "cand-unlinked" }
                    .defaultDecision
                    .fundingAccountId,
            )
        }

    @Test
    fun refundWithPrefilledFallbackIsSelectedByDefaultInPreview() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            val ordinaryRow = row("cand-ordinary", counterparty = "楼下便利店")
            val refundRow =
                row(
                    "cand-refund",
                    direction = "in",
                    statusToken = "refund_settled",
                    fundingRuleId = "wechat-refund-income-v1",
                    counterparty = "退款",
                )
            world.readPort.rows = listOf(ordinaryRow, refundRow)
            world.accountLinkRead.mappings = mapOf("wechat" to bankId)
            world.fallbackPort.result =
                ImportFallbackCategories(
                    otherExpenseCategoryId = otherLeafId,
                    otherIncomeCategoryId = salaryLeafId,
                )
            val controller = DarkMineController(world.gateway)

            controller.beginImportSession("sess", "wechat-xlsx")

            assertEquals(DarkMineStep.PREVIEW, controller.step)
            val refundItem = controller.pendingItems.single { it.candidateId.value == "cand-refund" }
            assertTrue(refundItem.needsRoutePreAppend)
            assertEquals(salaryLeafId, refundItem.defaultDecision.categoryId)
            assertEquals(bankId, refundItem.defaultDecision.fundingAccountId)
            assertEquals(
                setOf(ImportCandidateId("cand-ordinary"), ImportCandidateId("cand-refund")),
                controller.selectedCandidateIds,
            )
        }

    @Test
    fun wechatWithdrawalPrincipalAndFeePrefillConfirmAndDedupeEndToEnd() =
        runBlocking {
            val world = newWorld()
            val wechatBalanceId = AccountId("a-wechat-balance")
            val feeLeafId = CategoryId("c-fee")
            seedWechatSnapshot(world, wechatBalanceId, active = true)
            val principalRow =
                row(
                    id = "cand-withdraw-principal",
                    candidateKind = "transfer_flow",
                    direction = "out",
                    amountMinor = 20_000L,
                    counterparty = "零钱提现",
                    accountLinkKey = "示例银行(0001)",
                )
            val topUpRow =
                row(
                    id = "cand-topup-principal",
                    candidateKind = "transfer_flow",
                    direction = "in",
                    amountMinor = 5_000L,
                    counterparty = "零钱充值",
                    accountLinkKey = "示例银行(0001)",
                )
            val feeRow =
                row(
                    id = "cand-withdraw-fee",
                    candidateKind = "ordinary_flow",
                    direction = "out",
                    amountMinor = 10L,
                    counterparty = "微信提现手续费",
                    accountLinkKey = "零钱",
                    sessionReviewMarker = "review:transfer-fee",
                )
            val qianbaoRow =
                row(
                    id = "cand-qianbao-bank",
                    candidateKind = "transfer_flow",
                    direction = "out",
                    amountMinor = 8_000L,
                    counterparty = "/",
                    itemText = "零钱通",
                    accountLinkKey = "示例银行(0001)",
                )
            world.readPort.rows = listOf(principalRow, topUpRow, feeRow, qianbaoRow)
            world.accountLinkRead.mappings = mapOf("示例银行(0001)" to bankId)
            world.fallbackPort.result = ImportFallbackCategories(otherExpenseCategoryId = otherLeafId)
            world.fallbackPort.fallbackByName = mapOf("手续费" to feeLeafId)

            val loaded =
                assertIs<DarkImportPreviewResult.Loaded>(
                    world.gateway.loadPreviewSession("sess", "wechat-xlsx", bankId),
                )
            assertTrue(world.fallbackPort.ensureFallbackCalls.contains(CategoryKind.EXPENSE to "手续费"))
            assertTrue(feeLeafId in loaded.session.fallbackCategoryIds)

            val items = loaded.session.items.associateBy { it.candidateId.value }
            val feeItem = items.getValue("cand-withdraw-fee")
            assertEquals(feeLeafId, feeItem.defaultDecision.categoryId)
            assertEquals(wechatBalanceId, feeItem.defaultDecision.fundingAccountId)
            val principalItem = items.getValue("cand-withdraw-principal")
            assertEquals(wechatBalanceId, principalItem.defaultDecision.fromAccountId)
            assertEquals(bankId, principalItem.defaultDecision.toAccountId)
            val topUpItem = items.getValue("cand-topup-principal")
            assertEquals(bankId, topUpItem.defaultDecision.fromAccountId)
            assertEquals(wechatBalanceId, topUpItem.defaultDecision.toAccountId)
            val qianbaoItem = items.getValue("cand-qianbao-bank")
            // No 零钱通 account exists in this fixture, so the linked bank leg still prefills
            // partially (never both legs unselected) and the 零钱通 target stays for the user.
            assertEquals(bankId, qianbaoItem.defaultDecision.fromAccountId)
            assertNull(qianbaoItem.defaultDecision.toAccountId)

            val controller = DarkMineController(world.gateway)
            controller.beginImportSession("sess", "wechat-xlsx")
            assertEquals(DarkMineStep.PREVIEW, controller.step)
            // Fee row is visible and selected by default under OnlyExpenseAndIncome.
            assertEquals(listOf(ImportCandidateId("cand-withdraw-fee")), controller.visiblePreviewItems.map { it.candidateId })
            assertEquals(setOf(ImportCandidateId("cand-withdraw-fee")), controller.selectedCandidateIds)

            // Toggling off OnlyExpenseAndIncome exposes transfer_flow principal rows with prefilled legs.
            controller.toggleFilterOnlyExpenseAndIncome()
            assertEquals(4, controller.visiblePreviewItems.size)
            controller.togglePreviewSelection(ImportCandidateId("cand-withdraw-principal"))
            assertTrue(ImportCandidateId("cand-withdraw-principal") in controller.selectedCandidateIds)

            // Batch-confirm both the fee expense and withdrawal principal transfer.
            controller.confirmBatch()
            assertEquals(2, controller.batchSummary?.confirmed)
            assertEquals(0, controller.batchSummary?.rejected)
            assertEquals(0, controller.batchSummary?.unknown)
            assertTrue(controller.selectedCandidateIds.isEmpty())

            // Re-importing in a fresh session with CONFIRMED_DUPLICATE genuinely loads both rows and keeps selection empty.
            world.readPort.rows =
                listOf(
                    principalRow.copy(
                        sourceInputRef = "sess-2",
                        duplicateStatus = com.unifiedledger.application.ImportDuplicateStatus.CONFIRMED_DUPLICATE,
                    ),
                    feeRow.copy(
                        sourceInputRef = "sess-2",
                        duplicateStatus = com.unifiedledger.application.ImportDuplicateStatus.CONFIRMED_DUPLICATE,
                    ),
                )
            val dedupedController = DarkMineController(world.gateway)
            dedupedController.beginImportSession("sess-2", "wechat-xlsx")
            assertEquals(2, dedupedController.pendingItems.size)
            assertTrue(dedupedController.selectedCandidateIds.isEmpty())
        }

    @Test
    fun controllerStepOnePreferredDefaultOverridesWechatBalanceForUnlinkedIncome() =
        runBlocking {
            val world = newWorld()
            val wechatBalanceId = AccountId("a-wechat-balance")
            seedWechatSnapshot(world, wechatBalanceId, active = true)
            val incomeRow = row("cand-wechat-in", direction = "in", counterparty = "红包收入", accountLinkKey = "/")
            val expenseRow = row("cand-wechat-out", direction = "out", counterparty = "普通支出", accountLinkKey = "/")
            world.readPort.rows = listOf(incomeRow, expenseRow)
            world.accountLinkRead.unlinkedCount = 2
            world.fallbackPort.result =
                ImportFallbackCategories(
                    otherExpenseCategoryId = otherLeafId,
                    otherIncomeCategoryId = salaryLeafId,
                )
            val controller = DarkMineController(world.gateway)

            controller.beginImportSession("sess", "wechat-xlsx")
            assertEquals(DarkMineStep.ACCOUNT_LINK, controller.step)

            controller.selectUnlinkedDefaultAccount(bankId)
            controller.proceedToPreview()

            assertEquals(DarkMineStep.PREVIEW, controller.step)
            val items = controller.pendingItems.associateBy { it.candidateId.value }
            assertEquals(bankId, items.getValue("cand-wechat-in").defaultDecision.fundingAccountId)
            assertEquals(bankId, items.getValue("cand-wechat-out").defaultDecision.fundingAccountId)
        }

    @Test
    fun stepOneCreateUnlinkedDefaultAccountAddsAndSelectsNewAssetAccount() =
        runBlocking {
            val world = newWorld()
            seedCatalogSnapshot(world)
            world.accountLinkRead.unlinkedCount = 2
            var catalogChanges = 0
            val controller =
                DarkMineController(
                    gateway = world.gateway,
                    readGateway = LedgerLeaseDarkLedgerReadGateway(world.scope),
                    onCatalogChanged = { catalogChanges += 1 },
                )

            controller.beginImportSession("sess", "wechat-xlsx")
            assertEquals(DarkMineStep.ACCOUNT_LINK, controller.step)

            controller.createUnlinkedDefaultAccount("   ")
            assertEquals("请填写账户名称", controller.linkMessage)

            controller.createUnlinkedDefaultAccount("现金")
            assertEquals("已有同名账户", controller.linkMessage)

            world.createdAccountId = AccountId("a-wallet")
            controller.createUnlinkedDefaultAccount("新钱包")

            assertNull(controller.linkMessage)
            assertEquals(world.createdAccountId, controller.unlinkedDefaultAccountId)
            assertTrue(controller.accountLinkAccounts.any { it.accountId == world.createdAccountId && it.label == "新钱包" })
            assertTrue(controller.accounts.any { it.accountId == world.createdAccountId && it.label == "新钱包" })
            assertEquals(1, catalogChanges)
        }
}
