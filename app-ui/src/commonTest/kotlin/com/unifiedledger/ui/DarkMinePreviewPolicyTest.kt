package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.shell.DarkImportAccountOption
import com.unifiedledger.ui.shell.DarkImportAccountSlot
import com.unifiedledger.ui.shell.DarkImportCandidateStatus
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.darkNonSelectableHint
import com.unifiedledger.ui.shell.darkPlatformDefaultAssetAccount
import com.unifiedledger.ui.shell.darkPreviewFooterAction
import com.unifiedledger.ui.shell.darkPreviewHiddenHint
import com.unifiedledger.ui.shell.darkPreviewHiddenSelectedHint
import com.unifiedledger.ui.shell.darkPreviewIncompleteSelectionHint
import com.unifiedledger.ui.shell.darkPreviewItemMetaLine
import com.unifiedledger.ui.shell.darkPreviewSelectionReadiness
import com.unifiedledger.ui.shell.darkPreviewShowEmptyFilterNotice
import com.unifiedledger.ui.shell.darkPreviewUseTightCompletionLayout
import com.unifiedledger.ui.shell.darkShanghaiYearMonthOf
import com.unifiedledger.ui.shell.darkUnlinkedDefaultSelectedLabel
import com.unifiedledger.ui.shell.darkUnlinkedFooterHint
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DarkMinePreviewPolicyTest : DarkMineTestFixtures() {
    @Test
    fun platformDefaultAndShanghaiMonthHelpersFollowTheFrozenRules() {
        val cash = DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, active = true)
        val bank = DarkImportAccountOption(AccountId("bank"), "银行卡", AccountKind.ASSET, active = true)
        val wechat = DarkImportAccountOption(AccountId("wechat"), "微信零钱", AccountKind.ASSET, active = true)
        val alipay = DarkImportAccountOption(AccountId("alipay"), "支付宝", AccountKind.ASSET, active = true)
        val inactive =
            DarkImportAccountOption(AccountId("old"), "旧卡", AccountKind.ASSET, active = false)
        val liability =
            DarkImportAccountOption(AccountId("card"), "信用卡", AccountKind.LIABILITY, active = true)
        val accounts = listOf(cash, bank, wechat, alipay, inactive, liability)

        assertEquals(wechat.accountId, darkPlatformDefaultAssetAccount("wechat-xlsx", accounts))
        assertEquals(alipay.accountId, darkPlatformDefaultAssetAccount("alipay-csv", accounts))
        assertEquals(bank.accountId, darkPlatformDefaultAssetAccount("cmb-csv", accounts, listOf(bank.accountId)))
        assertEquals(cash.accountId, darkPlatformDefaultAssetAccount("cmb-csv", accounts))

        assertEquals(YearMonth(2026, 4), darkShanghaiYearMonthOf("2026-03-31T17:00:00Z"))
        assertNull(darkShanghaiYearMonthOf("not-a-time"))
    }

    @Test
    fun refundNeedsRoutePreAppendIsSelectedByDefaultInPreview() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val refundId = ImportCandidateId("candidate-refund")
            val refundRow =
                row(
                    candidateId = refundId,
                    directionToken = "in",
                    statusToken = "refund_settled",
                    fundingRuleId = "wechat-refund-income-v1",
                    counterpartyText = "退款",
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
                    needsRoutePreAppend = true,
                )
            val ordinaryItem = item()
            gateway.pendingResult = pendingPage(listOf(ordinaryItem, refundItem))
            val controller = DarkMineController(gateway)

            controller.beginImportSession(sessionInputRef, format.value)

            assertEquals(DarkMineStep.PREVIEW, controller.step)
            assertEquals(setOf(candidateId, refundId), controller.selectedCandidateIds)
        }

    @Test
    fun onlyExpenseFilterIncludesMissingLegTransferAndHidesNonExpenseKinds() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val transferId = ImportCandidateId("candidate-transfer")
            val transferRow =
                row(
                    candidateId = transferId,
                    candidateKind = "transfer_flow_missing_leg",
                    counterpartyText = "微信转账",
                )
            val transferItem =
                item(
                    candidateId = transferId,
                    reviewRow = transferRow,
                    candidateKindLabel = "转账（缺少对方腿）",
                    needsRoutePreAppend = true,
                    defaultDecision =
                        DarkImportConfirmDecision(
                            categoryId = categoryId,
                            fundingAccountId = accountId,
                        ),
                )
            val ordinaryItem = item()
            val fullTransferId = ImportCandidateId("candidate-full-transfer")
            val fullTransferItem =
                item(
                    candidateId = fullTransferId,
                    reviewRow =
                        row(
                            candidateId = fullTransferId,
                            candidateKind = "transfer_flow",
                            counterpartyText = "零钱通转入",
                        ),
                    candidateKindLabel = "转账",
                    needsCategory = false,
                    accountSlots = listOf(DarkImportAccountSlot.FROM, DarkImportAccountSlot.TO),
                    defaultDecision = DarkImportConfirmDecision(),
                )
            gateway.pendingResult = pendingPage(listOf(ordinaryItem, transferItem, fullTransferItem))
            val controller = DarkMineController(gateway)

            controller.beginImportSession(sessionInputRef, format.value)

            assertEquals(setOf(candidateId, transferId), controller.selectedCandidateIds)
            assertTrue(controller.visiblePreviewItems.any { it.candidateId == transferId })
            assertTrue(controller.visiblePreviewItems.none { it.candidateId == fullTransferId })

            controller.toggleFilterOnlyExpenseAndIncome()
            assertTrue(controller.visiblePreviewItems.any { it.candidateId == fullTransferId })
            controller.selectAllPreview(true)
            assertEquals(setOf(candidateId, transferId, fullTransferId), controller.selectedCandidateIds)

            controller.toggleFilterOnlyExpenseAndIncome()
            assertEquals(setOf(candidateId, transferId), controller.selectedCandidateIds)
            assertTrue(controller.visiblePreviewItems.any { it.candidateId == transferId })
            assertTrue(controller.visiblePreviewItems.none { it.candidateId == fullTransferId })
        }

    @Test
    fun unlinkedAccountsFilterPrunesHiddenSelectedItems() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val linkedId = ImportCandidateId("candidate-linked")
            val unlinkedId = ImportCandidateId("candidate-unlinked")
            val linkedItem =
                item(
                    candidateId = linkedId,
                    reviewRow = row(candidateId = linkedId),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = accountId),
                )
            val unlinkedItem =
                item(
                    candidateId = unlinkedId,
                    reviewRow = row(candidateId = unlinkedId),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = null),
                )
            gateway.pendingResult = pendingPage(listOf(linkedItem, unlinkedItem))
            val controller = DarkMineController(gateway)

            controller.beginImportSession(sessionInputRef, format.value)
            assertEquals(setOf(linkedId, unlinkedId), controller.selectedCandidateIds)

            controller.toggleFilterUnlinkedAccounts()

            assertEquals(setOf(unlinkedId), controller.selectedCandidateIds)
            assertTrue(controller.visiblePreviewItems.all { it.candidateId == unlinkedId })
        }

    @Test
    fun footerActionFallsBackToDoneAndBackAndKeepsImportDisabledWhenNothingSelected() {
        val doneWithoutMonth =
            darkPreviewFooterAction(
                batchRunning = false,
                previewLoading = false,
                batchUnknownPending = false,
                selectedCount = 0,
                visibleSelectableCount = 0,
                batchConfirmed = 2,
                latestConfirmedMonth = null,
            )
        assertTrue(doneWithoutMonth.completion)
        assertEquals("完成并返回", doneWithoutMonth.text)
        assertNull(doneWithoutMonth.openMonth)
        assertTrue(doneWithoutMonth.enabled)

        val remaining =
            darkPreviewFooterAction(
                batchRunning = false,
                previewLoading = false,
                batchUnknownPending = false,
                selectedCount = 0,
                visibleSelectableCount = 1,
                batchConfirmed = 1,
                latestConfirmedMonth = YearMonth(2026, 3),
            )
        assertFalse(remaining.completion)
        assertEquals("导入 0 笔", remaining.text)
        assertFalse(remaining.enabled)

        val running =
            darkPreviewFooterAction(
                batchRunning = true,
                previewLoading = false,
                batchUnknownPending = false,
                selectedCount = 2,
                visibleSelectableCount = 2,
                batchConfirmed = 0,
                latestConfirmedMonth = null,
            )
        assertEquals("正在导入…", running.text)
        assertFalse(running.enabled)

        val withProgress =
            darkPreviewFooterAction(
                batchRunning = true,
                previewLoading = false,
                batchUnknownPending = false,
                selectedCount = 2,
                visibleSelectableCount = 2,
                batchConfirmed = 0,
                latestConfirmedMonth = null,
                batchProgressDone = 2,
                batchProgressTotal = 5,
            )
        assertEquals("正在导入 2/5（40%）…", withProgress.text)
        assertFalse(withProgress.enabled)
    }

    @Test
    fun compactMetaLineShowsPrefilledCategoryAccountTimeAndTransferLegs() {
        val ordinary = item()
        val page = pendingPage(ordinary)
        val ordinaryLine =
            darkPreviewItemMetaLine(
                item = ordinary,
                decision = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = accountId),
                accounts = page.accounts,
                expenseCategories = page.expenseCategories,
                incomeCategories = page.incomeCategories,
            )
        assertEquals("餐饮 · 现金 · 2026-03-15 10:00", ordinaryLine)

        val transfer =
            item(
                accountSlots = listOf(DarkImportAccountSlot.FROM, DarkImportAccountSlot.TO),
                needsCategory = false,
                directionLabel = "转出",
                candidateKindLabel = "转账",
            )
        val transferLine =
            darkPreviewItemMetaLine(
                item = transfer,
                decision = DarkImportConfirmDecision(fromAccountId = accountId, toAccountId = AccountId("account-wechat")),
                accounts = page.accounts,
                expenseCategories = emptyList(),
                incomeCategories = emptyList(),
            )
        assertEquals("现金 → 微信零钱 · 2026-03-15 10:00", transferLine)
    }

    @Test
    fun previewHiddenHintSeparatesFilteredNonExpenseFromNonSelectable() {
        val visibleItem = item()
        val hiddenTransfer =
            item(
                candidateId = ImportCandidateId("cand-transfer"),
                reviewRow = row(candidateId = ImportCandidateId("cand-transfer"), candidateKind = "transfer_flow"),
                selectable = true,
            )
        val hiddenIncomplete =
            item(
                candidateId = ImportCandidateId("cand-incomplete"),
                reviewRow = row(candidateId = ImportCandidateId("cand-incomplete"), candidateKind = "transfer_flow"),
                status = DarkImportCandidateStatus.INCOMPLETE,
                selectable = false,
            )
        assertNull(darkPreviewHiddenHint(listOf(visibleItem), listOf(visibleItem)))
        assertEquals(
            "已隐藏 1 笔转账/还款等非收支",
            darkPreviewHiddenHint(listOf(visibleItem, hiddenTransfer), listOf(visibleItem)),
        )
        assertEquals(
            "已隐藏 1 笔不可入账记录",
            darkPreviewHiddenHint(listOf(visibleItem, hiddenIncomplete), listOf(visibleItem)),
        )
        assertEquals(
            "已隐藏 1 笔转账/还款等非收支、1 笔不可入账记录",
            darkPreviewHiddenHint(listOf(visibleItem, hiddenTransfer, hiddenIncomplete), listOf(visibleItem)),
        )
    }

    @Test
    fun unlinkedFooterHintReflectsSelectedDefaultAccount() {
        assertNull(darkUnlinkedFooterHint(0, "微信零钱"))
        assertEquals(
            "另有 3 笔未标明支付方式，将默认记入「微信零钱」",
            darkUnlinkedFooterHint(3, "微信零钱"),
        )
        assertEquals(
            "另有 3 笔未标明支付方式，将在下一步选择账户",
            darkUnlinkedFooterHint(3, null),
        )
    }

    @Test
    fun nonSelectableWithdrawalHintUsesReadableChineseCopy() {
        val withdrawalId = ImportCandidateId("candidate-withdraw")
        val withdrawalRow =
            row(
                candidateId = withdrawalId,
                candidateKind = "transfer_flow",
                completeness = ImportCompleteness.VALID_INCOMPLETE,
                counterpartyText = "零钱提现",
                itemText = "零钱提现",
                sessionFormatId = "wechat-xlsx",
            )
        val withdrawal =
            item(
                candidateId = withdrawalId,
                reviewRow = withdrawalRow,
                status = DarkImportCandidateStatus.INCOMPLETE,
                needsCategory = false,
                accountSlots = emptyList(),
                statusHint = "来源事实不完整：缺少必要的事实字段，不可确认。",
            )
        assertEquals("微信零钱提现/充值来源信息未补全，暂不支持自动入账，已自动跳过", darkNonSelectableHint(withdrawal))

        val otherId = ImportCandidateId("candidate-other")
        val otherRow =
            row(
                candidateId = otherId,
                completeness = ImportCompleteness.VALID_INCOMPLETE,
            )
        val other =
            item(
                candidateId = otherId,
                reviewRow = otherRow,
                status = DarkImportCandidateStatus.INCOMPLETE,
                statusHint = "来源事实不完整：缺少必要的事实字段，不可确认。",
            )
        assertEquals("这条记录来源信息不完整，暂不支持自动入账，已自动跳过", darkNonSelectableHint(other))
    }

    @Test
    fun nonSelectableHintKeepsStatusForNonWechatAndDuplicateRows() {
        val alipayId = ImportCandidateId("candidate-alipay-topup")
        val alipayRow =
            row(
                candidateId = alipayId,
                completeness = ImportCompleteness.VALID_INCOMPLETE,
                counterpartyText = "话费充值",
                itemText = "话费充值",
                sessionFormatId = "alipay-csv",
            )
        val alipay =
            item(
                candidateId = alipayId,
                reviewRow = alipayRow,
                status = DarkImportCandidateStatus.INCOMPLETE,
                needsCategory = false,
                accountSlots = emptyList(),
                statusHint = "来源事实不完整：缺少必要的事实字段，不可确认。",
            )
        assertEquals("这条记录来源信息不完整，暂不支持自动入账，已自动跳过", darkNonSelectableHint(alipay))

        val duplicateId = ImportCandidateId("candidate-duplicate-withdraw")
        val duplicateRow =
            row(
                candidateId = duplicateId,
                completeness = ImportCompleteness.VALID_INCOMPLETE,
                counterpartyText = "零钱提现",
                itemText = "零钱提现",
                duplicateStatus = ImportDuplicateStatus.CONFIRMED_DUPLICATE,
                sessionFormatId = "wechat-xlsx",
            )
        val duplicate =
            item(
                candidateId = duplicateId,
                duplicateStatus = ImportDuplicateStatus.CONFIRMED_DUPLICATE,
                reviewRow = duplicateRow,
                status = DarkImportCandidateStatus.SUSPECTED_DUPLICATE,
                needsCategory = false,
                accountSlots = emptyList(),
                statusHint = "重复已确认，不会入账",
            )
        assertEquals("重复已确认，不会入账", darkNonSelectableHint(duplicate))

        val completeId = ImportCandidateId("candidate-wechat-complete-topup")
        val completeRow =
            row(
                candidateId = completeId,
                completeness = ImportCompleteness.VALID_COMPLETE,
                counterpartyText = "充值",
                itemText = "充值",
                sessionFormatId = "wechat-xlsx",
            )
        val complete =
            item(
                candidateId = completeId,
                reviewRow = completeRow,
                status = DarkImportCandidateStatus.INCOMPLETE,
                needsCategory = false,
                accountSlots = emptyList(),
                statusHint = "该明细已处理",
            )
        assertEquals("该明细已处理", darkNonSelectableHint(complete))
    }

    @Test
    fun previewHiddenHintUsesActiveFiltersForMixedHiddenReasons() {
        val visibleItem = item()
        val hiddenTransfer =
            item(
                candidateId = ImportCandidateId("cand-transfer"),
                reviewRow = row(candidateId = ImportCandidateId("cand-transfer"), candidateKind = "transfer_flow"),
                selectable = true,
            )
        val hiddenOtherFiltered =
            item(
                candidateId = ImportCandidateId("cand-other"),
                reviewRow = row(candidateId = ImportCandidateId("cand-other")),
                selectable = true,
            )
        val hiddenIncomplete =
            item(
                candidateId = ImportCandidateId("cand-incomplete"),
                reviewRow = row(candidateId = ImportCandidateId("cand-incomplete"), candidateKind = "transfer_flow"),
                status = DarkImportCandidateStatus.INCOMPLETE,
                selectable = false,
            )

        assertEquals(
            "已隐藏 1 笔不符合筛选条件的记录",
            darkPreviewHiddenHint(
                allItems = listOf(visibleItem, hiddenTransfer),
                visibleItems = listOf(visibleItem),
                filterOnlyExpenseAndIncome = false,
            ),
        )

        val all = listOf(visibleItem, hiddenTransfer, hiddenOtherFiltered, hiddenIncomplete)
        assertEquals(
            "已隐藏 1 笔转账/还款等非收支、1 笔不符合筛选条件的记录、1 笔不可入账记录",
            darkPreviewHiddenHint(
                allItems = all,
                visibleItems = listOf(visibleItem),
                filterOnlyExpenseAndIncome = true,
            ),
        )
        assertEquals(
            "已隐藏 2 笔不符合筛选条件的记录、1 笔不可入账记录",
            darkPreviewHiddenHint(
                allItems = all,
                visibleItems = listOf(visibleItem),
                filterOnlyExpenseAndIncome = false,
            ),
        )
    }

    @Test
    fun controllerPreviewHiddenHintReflectsOnlyExpenseFilterState() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val transferId = ImportCandidateId("candidate-transfer")
            val transferItem =
                item(
                    candidateId = transferId,
                    reviewRow =
                        row(
                            candidateId = transferId,
                            candidateKind = "transfer_flow",
                            counterpartyText = "零钱通转入",
                        ),
                    candidateKindLabel = "转账",
                    needsCategory = false,
                    accountSlots = listOf(DarkImportAccountSlot.FROM, DarkImportAccountSlot.TO),
                    defaultDecision = DarkImportConfirmDecision(),
                )
            val ordinaryItem = item()
            gateway.pendingResult = pendingPage(listOf(ordinaryItem, transferItem))
            val controller = DarkMineController(gateway)

            controller.beginImportSession(sessionInputRef, format.value)
            assertEquals("已隐藏 1 笔转账/还款等非收支", controller.previewHiddenHint)

            controller.toggleFilterOnlyExpenseAndIncome()
            assertNull(controller.previewHiddenHint)
            assertTrue(controller.visiblePreviewItems.any { it.candidateId == transferId })
        }

    @Test
    fun controllerHiddenHintDoesNotCallOtherFilteredTransferNonExpenseWhenKindFilterOff() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val transferId = ImportCandidateId("candidate-linked-transfer")
            val transferItem =
                item(
                    candidateId = transferId,
                    reviewRow =
                        row(
                            candidateId = transferId,
                            candidateKind = "transfer_flow",
                            counterpartyText = "零钱通转入",
                        ),
                    candidateKindLabel = "转账",
                    needsCategory = false,
                    accountSlots = listOf(DarkImportAccountSlot.FROM, DarkImportAccountSlot.TO),
                    defaultDecision =
                        DarkImportConfirmDecision(
                            fromAccountId = accountId,
                            toAccountId = AccountId("account-wechat"),
                        ),
                )
            val missingTransferId = ImportCandidateId("candidate-missing-transfer")
            val missingTransferItem =
                item(
                    candidateId = missingTransferId,
                    reviewRow =
                        row(
                            candidateId = missingTransferId,
                            candidateKind = "transfer_flow",
                            counterpartyText = "零钱通转出",
                        ),
                    candidateKindLabel = "转账",
                    needsCategory = false,
                    accountSlots = listOf(DarkImportAccountSlot.FROM, DarkImportAccountSlot.TO),
                    defaultDecision = DarkImportConfirmDecision(),
                )
            gateway.pendingResult = pendingPage(listOf(transferItem, missingTransferItem))
            val controller = DarkMineController(gateway)

            controller.beginImportSession(sessionInputRef, format.value)
            assertEquals("已隐藏 2 笔转账/还款等非收支", controller.previewHiddenHint)

            controller.toggleFilterOnlyExpenseAndIncome()
            assertNull(controller.previewHiddenHint)

            controller.toggleFilterUnlinkedAccounts()
            assertTrue(controller.visiblePreviewItems.any { it.candidateId == missingTransferId })
            assertEquals("已隐藏 1 笔不符合筛选条件的记录", controller.previewHiddenHint)
        }

    @Test
    fun hiddenSelectedHintWarnsWhenSelectionExistsOutsideCurrentFilter() =
        runBlocking {
            assertNull(darkPreviewHiddenSelectedHint(selectedCount = 0, visibleSelectedCount = 0))
            assertNull(darkPreviewHiddenSelectedHint(selectedCount = 3, visibleSelectedCount = 3))
            val hint = darkPreviewHiddenSelectedHint(selectedCount = 3, visibleSelectedCount = 1)
            assertEquals("共已选 3 笔（当前显示 1 笔，含筛选条件之外的 2 笔已选记录）", hint)

            val gateway = DarkMineScriptedImportGateway()
            val firstId = ImportCandidateId("candidate-vis-1")
            val secondId = ImportCandidateId("candidate-vis-2")
            gateway.pendingResult =
                pendingPage(
                    listOf(
                        item(candidateId = firstId, reviewRow = row(candidateId = firstId)),
                        item(candidateId = secondId, reviewRow = row(candidateId = secondId)),
                    ),
                )
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            controller.togglePreviewSelection(secondId)
            controller.toggleFilterUnselected()

            val visibleSelected = controller.visiblePreviewItems.count { it.candidateId in controller.selectedCandidateIds }
            assertEquals(1, controller.selectedCandidateIds.size)
            assertEquals(0, visibleSelected)
            assertEquals(
                "共已选 1 笔（当前显示 0 笔，含筛选条件之外的 1 笔已选记录）",
                darkPreviewHiddenSelectedHint(controller.selectedCandidateIds.size, visibleSelected),
            )
        }

    @Test
    fun unlinkedDefaultSelectedLabelFormatsActiveAssetSelection() {
        val wechatId = AccountId("account-wechat")
        val inactiveId = AccountId("account-inactive")
        val accounts =
            listOf(
                DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, active = true),
                DarkImportAccountOption(wechatId, "微信零钱", AccountKind.ASSET, active = true),
                DarkImportAccountOption(inactiveId, "旧卡", AccountKind.ASSET, active = false),
            )
        assertEquals("已选默认：微信零钱", darkUnlinkedDefaultSelectedLabel(wechatId, accounts))
        assertNull(darkUnlinkedDefaultSelectedLabel(null, accounts))
        assertNull(darkUnlinkedDefaultSelectedLabel(inactiveId, accounts))
    }

    @Test
    fun footerActionFormatsProgressPercentageBoundaries() {
        val zero =
            darkPreviewFooterAction(
                batchRunning = true,
                previewLoading = false,
                batchUnknownPending = false,
                selectedCount = 5,
                visibleSelectableCount = 5,
                batchConfirmed = 0,
                latestConfirmedMonth = null,
                batchProgressDone = 0,
                batchProgressTotal = 5,
            )
        assertEquals("正在导入 0/5（0%）…", zero.text)

        val done =
            darkPreviewFooterAction(
                batchRunning = true,
                previewLoading = false,
                batchUnknownPending = false,
                selectedCount = 5,
                visibleSelectableCount = 5,
                batchConfirmed = 0,
                latestConfirmedMonth = null,
                batchProgressDone = 5,
                batchProgressTotal = 5,
            )
        assertEquals("正在导入 5/5（100%）…", done.text)
    }

    @Test
    fun incompleteSelectedRowsDisableConfirmAndCountHiddenSelection() =
        runBlocking {
            val readyId = ImportCandidateId("candidate-ready")
            val incompleteId = ImportCandidateId("candidate-incomplete")
            val readyItem =
                item(
                    candidateId = readyId,
                    reviewRow = row(candidateId = readyId),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = accountId),
                )
            val incompleteItem =
                item(
                    candidateId = incompleteId,
                    reviewRow = row(candidateId = incompleteId),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId),
                )
            val page = pendingPage(listOf(readyItem, incompleteItem))
            val gateway = DarkMineScriptedImportGateway()
            gateway.pendingResult = page
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            assertEquals(setOf(readyId, incompleteId), controller.selectedCandidateIds)

            // "未选" hides both selected rows without dropping them from the selection.
            controller.toggleFilterUnselected()
            assertTrue(controller.visiblePreviewItems.isEmpty())

            val readiness =
                darkPreviewSelectionReadiness(
                    selectedCandidateIds = controller.selectedCandidateIds,
                    pendingItems = controller.pendingItems,
                    decisionFor = controller::decisionFor,
                    accounts = controller.accounts,
                )
            assertEquals(1, readiness.readyCount)
            assertEquals(1, readiness.incompleteCount)
            assertEquals("还有 1 笔必填项未补齐", darkPreviewIncompleteSelectionHint(readiness.incompleteCount))
            assertNull(darkPreviewIncompleteSelectionHint(0))

            val blocked =
                darkPreviewFooterAction(
                    batchRunning = false,
                    previewLoading = false,
                    batchUnknownPending = false,
                    selectedCount = controller.selectedCandidateIds.size,
                    visibleSelectableCount = controller.visiblePreviewItems.count { it.selectable },
                    batchConfirmed = controller.batchSummary?.confirmed ?: 0,
                    latestConfirmedMonth = controller.batchLatestConfirmedMonth,
                    selectedIncompleteCount = readiness.incompleteCount,
                )
            assertFalse(blocked.enabled)
            assertEquals("导入 2 笔", blocked.text)

            val readyOnly =
                darkPreviewFooterAction(
                    batchRunning = false,
                    previewLoading = false,
                    batchUnknownPending = false,
                    selectedCount = 2,
                    visibleSelectableCount = 2,
                    batchConfirmed = 0,
                    latestConfirmedMonth = null,
                    selectedIncompleteCount = 0,
                )
            assertTrue(readyOnly.enabled)
            assertEquals("导入 2 笔", readyOnly.text)
        }

    @Test
    fun completionFooterSuppressesEmptyFilterNoticeAndUsesTightLayout() {
        assertFalse(
            darkPreviewShowEmptyFilterNotice(
                previewLoading = false,
                completionFooter = true,
                selectableCount = 0,
                nonSelectableCount = 0,
            ),
        )
        assertTrue(
            darkPreviewShowEmptyFilterNotice(
                previewLoading = false,
                completionFooter = false,
                selectableCount = 0,
                nonSelectableCount = 0,
            ),
        )
        assertFalse(
            darkPreviewShowEmptyFilterNotice(
                previewLoading = true,
                completionFooter = false,
                selectableCount = 0,
                nonSelectableCount = 0,
            ),
        )
        assertFalse(
            darkPreviewShowEmptyFilterNotice(
                previewLoading = false,
                completionFooter = false,
                selectableCount = 0,
                nonSelectableCount = 1,
            ),
        )

        assertTrue(
            darkPreviewUseTightCompletionLayout(
                completionFooter = true,
                nonSelectableCount = 0,
                batchUnknownPending = false,
            ),
        )
        // Non-selectable rows (or an unresolved unknown) keep the scrolling weight(1f) layout.
        assertFalse(
            darkPreviewUseTightCompletionLayout(
                completionFooter = true,
                nonSelectableCount = 1,
                batchUnknownPending = false,
            ),
        )
        assertFalse(
            darkPreviewUseTightCompletionLayout(
                completionFooter = true,
                nonSelectableCount = 0,
                batchUnknownPending = true,
            ),
        )
        assertFalse(
            darkPreviewUseTightCompletionLayout(
                completionFooter = false,
                nonSelectableCount = 0,
                batchUnknownPending = false,
            ),
        )
    }
}
