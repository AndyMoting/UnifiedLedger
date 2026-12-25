package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.ui.shell.DarkAssetsResult
import com.unifiedledger.ui.shell.DarkCreateAccountResult
import com.unifiedledger.ui.shell.DarkImportAccountLink
import com.unifiedledger.ui.shell.DarkImportAccountLinkStatus
import com.unifiedledger.ui.shell.DarkImportAccountLinksResult
import com.unifiedledger.ui.shell.DarkImportAccountOption
import com.unifiedledger.ui.shell.DarkImportAccountSlot
import com.unifiedledger.ui.shell.DarkImportCandidateStatus
import com.unifiedledger.ui.shell.DarkImportCategoryOption
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkImportLinkWriteResult
import com.unifiedledger.ui.shell.DarkImportPendingPageResult
import com.unifiedledger.ui.shell.DarkImportPreviewResult
import com.unifiedledger.ui.shell.DarkImportPreviewSession
import com.unifiedledger.ui.shell.DarkImportRefundOptionsResult
import com.unifiedledger.ui.shell.DarkImportRefundOriginalOption
import com.unifiedledger.ui.shell.DarkInlineCreateErrorTarget
import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkLedgerPageResult
import com.unifiedledger.ui.shell.DarkLedgerReadGateway
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkTransactionDetailResult
import com.unifiedledger.ui.shell.DarkVoidResult
import com.unifiedledger.ui.shell.darkExistingAccountLinkActionText
import com.unifiedledger.ui.shell.darkMatchingExistingAccount
import com.unifiedledger.ui.shell.darkPendingCandidateReady
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DarkMinePreviewActionsTest : DarkMineTestFixtures() {
    @Test
    fun selectingAccountAndCategoryFeedsTheConfirmDecision() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val pendingItem = item(defaultDecision = DarkImportConfirmDecision())
            gateway.pendingResult = pendingPage(pendingItem)
            val controller = DarkMineController(gateway)
            controller.load()

            controller.selectAccount(candidateId, DarkImportAccountSlot.FUNDING, accountId)
            controller.selectCategory(candidateId, categoryId)

            val decision = controller.decisionFor(candidateId)
            assertEquals(accountId, decision.fundingAccountId)
            assertEquals(categoryId, decision.categoryId)
        }

    @Test
    fun confirmingCandidateInvokesRefreshCallbackAndRemovesItem() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val pendingItem = item()
            gateway.pendingResult = pendingPage(pendingItem)
            gateway.confirmResults += acceptedResult("receipt-1")
            var confirmSuccessCount = 0
            val controller = DarkMineController(gateway) { confirmSuccessCount += 1 }
            controller.load()

            controller.confirmCandidate(pendingItem)

            assertEquals(1, gateway.confirmCalls.size)
            val call = gateway.confirmCalls.single()
            assertEquals(candidateId, call.candidateId)
            assertNull(call.existingRequest)
            assertEquals(categoryId, call.decision.categoryId)
            assertEquals(accountId, call.decision.fundingAccountId)
            assertEquals(1, confirmSuccessCount)
            assertTrue(controller.pendingItems.isEmpty())
            assertFalse(controller.unknownRequests.containsKey(candidateId))
            assertNull(controller.itemMessages[candidateId])
        }

    @Test
    fun ignoringCandidateNotifiesGatewayAndRemovesItem() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val pendingItem = item()
            gateway.pendingResult = pendingPage(pendingItem)
            var confirmSuccessCount = 0
            val controller = DarkMineController(gateway) { confirmSuccessCount += 1 }
            controller.load()

            controller.ignoreCandidate(pendingItem)

            assertEquals(1, gateway.ignoreCalls.size)
            assertEquals(candidateId, gateway.ignoreCalls.single().first)
            assertSame(pendingItem, gateway.ignoreCalls.single().second)
            assertTrue(controller.pendingItems.isEmpty())
            assertEquals(0, confirmSuccessCount)
        }

    @Test
    fun nonConfirmableCandidateDoesNotCallGateway() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val pendingItem = item(status = DarkImportCandidateStatus.INCOMPLETE)
            gateway.pendingResult = pendingPage(pendingItem)
            var confirmSuccessCount = 0
            val controller = DarkMineController(gateway) { confirmSuccessCount += 1 }
            controller.load()

            controller.confirmCandidate(pendingItem)

            assertTrue(gateway.confirmCalls.isEmpty())
            assertEquals(0, confirmSuccessCount)
            assertEquals(pendingItem.statusHint, controller.itemMessages[candidateId])
        }

    @Test
    fun confirmSuccessReportsTheShanghaiMonthOfTheConfirmedRow() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val pendingItem = item()
            gateway.pendingResult = pendingPage(pendingItem)
            gateway.confirmResults += acceptedResult("receipt-month")
            val months = mutableListOf<YearMonth?>()
            val controller = DarkMineController(gateway) { months += it }
            controller.load()

            controller.confirmCandidate(pendingItem)

            assertEquals(listOf<YearMonth?>(YearMonth(2026, 3)), months)
        }

    @Test
    fun unselectedFilterKeepsSelectionAndBatchAssignUpdatesMatchingVisibleSlots() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val firstId = ImportCandidateId("candidate-a")
            val secondId = ImportCandidateId("candidate-b")
            val creditItemId = ImportCandidateId("candidate-c")
            val transferId = ImportCandidateId("candidate-d")
            val cashId = accountId
            val wechatId = AccountId("account-wechat")
            val creditId = AccountId("account-credit")
            val firstItem =
                item(
                    candidateId = firstId,
                    reviewRow = row(candidateId = firstId),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId),
                    accountSlots = listOf(DarkImportAccountSlot.FUNDING),
                )
            val secondItem =
                item(
                    candidateId = secondId,
                    reviewRow = row(candidateId = secondId),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId),
                    accountSlots = listOf(DarkImportAccountSlot.FUNDING),
                )
            val creditItem =
                item(
                    candidateId = creditItemId,
                    reviewRow = row(candidateId = creditItemId),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId),
                    accountSlots = listOf(DarkImportAccountSlot.CREDIT),
                )
            val transferItem =
                item(
                    candidateId = transferId,
                    reviewRow = row(candidateId = transferId),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId),
                    accountSlots = listOf(DarkImportAccountSlot.FROM, DarkImportAccountSlot.TO),
                )
            gateway.pendingResult =
                DarkImportPendingPageResult.Loaded(
                    items = listOf(firstItem, secondItem, creditItem, transferItem),
                    accounts =
                        listOf(
                            DarkImportAccountOption(cashId, "现金", AccountKind.ASSET, active = true),
                            DarkImportAccountOption(wechatId, "微信零钱", AccountKind.ASSET, active = true),
                            DarkImportAccountOption(creditId, "信用卡", AccountKind.LIABILITY, active = true),
                        ),
                    expenseCategories = listOf(DarkImportCategoryOption(categoryId, "餐饮")),
                    incomeCategories = emptyList(),
                    nextAfterCandidateId = null,
                )
            val controller = DarkMineController(gateway)

            controller.beginImportSession(sessionInputRef, format.value)
            assertEquals(setOf(firstId, secondId, creditItemId, transferId), controller.selectedCandidateIds)

            controller.togglePreviewSelection(secondId)
            assertEquals(setOf(firstId, creditItemId, transferId), controller.selectedCandidateIds)

            controller.toggleFilterUnselected()
            assertTrue(controller.filterUnselected)
            assertEquals(setOf(firstId, creditItemId, transferId), controller.selectedCandidateIds)
            assertEquals(listOf(secondId), controller.visiblePreviewItems.map { it.candidateId })

            controller.toggleFilterUnselected()
            assertEquals(4, controller.visiblePreviewItems.size)

            controller.batchSelectPreviewAccount(cashId)
            assertEquals(cashId, controller.decisionFor(firstId).fundingAccountId)
            assertNull(controller.decisionFor(secondId).fundingAccountId)
            assertNull(controller.decisionFor(creditItemId).creditLiabilityAccountId)
            assertNull(controller.decisionFor(transferId).fromAccountId)
            assertNull(controller.decisionFor(transferId).toAccountId)
            assertEquals("已为 1 笔明细指定「现金」", controller.previewNotice)

            controller.toggleFilterUnselected()
            assertEquals(listOf(secondId), controller.visiblePreviewItems.map { it.candidateId })
            controller.batchSelectPreviewAccount(wechatId)
            assertEquals(wechatId, controller.decisionFor(secondId).fundingAccountId)
            assertEquals(setOf(firstId, creditItemId, transferId), controller.selectedCandidateIds)
            assertEquals("已为 1 笔明细指定「微信零钱」", controller.previewNotice)

            controller.toggleFilterUnselected()
            controller.selectAllPreview(false)
            controller.togglePreviewSelection(creditItemId)
            controller.batchSelectPreviewAccount(creditId)
            assertEquals(creditId, controller.decisionFor(creditItemId).creditLiabilityAccountId)
        }

    @Test
    fun existingAccountNameConflictOffersOneTapLinkAction() {
        val walletId = AccountId("account-wallet")
        val cashId = AccountId("account-cash")
        val accounts =
            listOf(
                DarkImportAccountOption(accountId = walletId, label = "Wallet A", kind = AccountKind.ASSET, active = true),
                DarkImportAccountOption(cashId, "现金", AccountKind.ASSET, active = true),
            )

        assertEquals(walletId, darkMatchingExistingAccount(accounts, "  wallet a  ")?.accountId)
        assertEquals(cashId, darkMatchingExistingAccount(accounts, "现金")?.accountId)
        assertNull(darkMatchingExistingAccount(accounts, "不存在的账户"))
        assertNull(darkMatchingExistingAccount(accounts, "   "))
        assertEquals("直接关联已有账户「Wallet A」", darkExistingAccountLinkActionText("Wallet A"))
    }

    @Test
    fun createAccountSuccessVersionIncrementsOnlyOnActualCreationSuccess() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val wechatId = AccountId("account-wechat")
            val createdId = AccountId("account-created-new")
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(
                    links =
                        listOf(
                            DarkImportAccountLink(
                                accountLinkKey = "零钱",
                                label = "微信零钱",
                                rowCount = 2,
                                mappedAccountId = null,
                                status = DarkImportAccountLinkStatus.MISSING,
                            ),
                        ),
                    accounts = listOf(DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, active = true)),
                    unlinkedRowCount = 1,
                )
            gateway.linkWriteResult = DarkImportLinkWriteResult.Failed("账户名称已存在")
            val readGateway =
                object : DarkLedgerReadGateway {
                    var nextCreateResult: DarkCreateAccountResult = DarkCreateAccountResult.Failed("创建失败")

                    override suspend fun loadLedgerMonth(month: YearMonth?): DarkLedgerMonthResult = error("unused")

                    override suspend fun loadNextLedgerPage(
                        month: YearMonth,
                        cursor: LedgerCurrentStateReadPort.LedgerFlowCursor,
                    ): DarkLedgerPageResult = error("unused")

                    override suspend fun loadTransactionDetail(transactionId: TransactionId): DarkTransactionDetailResult = error("unused")

                    override suspend fun voidTransaction(
                        transactionId: TransactionId,
                        reason: VoidReason,
                        requestId: RequestId,
                    ): DarkVoidResult = error("unused")

                    override suspend fun recheckVoid(
                        requestId: RequestId,
                        snapshot: TransactionVoidRequestSnapshot,
                    ): DarkVoidResult = error("unused")

                    override suspend fun loadAssets(): DarkAssetsResult = error("unused")

                    override suspend fun createAccount(
                        kind: AccountKind,
                        name: String,
                    ): DarkCreateAccountResult = nextCreateResult
                }
            val controller = DarkMineController(gateway, readGateway)
            controller.beginImportSession(sessionInputRef, format.value)

            controller.createAndLinkAccount("零钱", "微信零钱", AccountKind.ASSET)
            assertEquals(0, controller.linkCreateSuccessVersions["零钱"] ?: 0)
            assertEquals("账户名称已存在", controller.linkMessage)

            gateway.linkWriteResult = DarkImportLinkWriteResult.Saved(wechatId)
            controller.createAndLinkAccount("零钱", "微信零钱", AccountKind.ASSET)
            assertEquals(1, controller.linkCreateSuccessVersions["零钱"])
            assertNull(controller.linkMessage)

            controller.createUnlinkedDefaultAccount("   ", AccountKind.ASSET)
            assertEquals(0, controller.unlinkedCreateSuccessVersion)
            assertEquals("请填写账户名称", controller.linkMessage)

            controller.createUnlinkedDefaultAccount("现金", AccountKind.ASSET)
            assertEquals(0, controller.unlinkedCreateSuccessVersion)
            assertEquals("已有同名账户", controller.linkMessage)

            controller.createUnlinkedDefaultAccount("招行储蓄卡", AccountKind.ASSET)
            assertEquals(0, controller.unlinkedCreateSuccessVersion)
            assertEquals("创建失败", controller.linkMessage)

            readGateway.nextCreateResult = DarkCreateAccountResult.Created(createdId, "招行储蓄卡")
            controller.createUnlinkedDefaultAccount("招行储蓄卡", AccountKind.ASSET)
            assertEquals(1, controller.unlinkedCreateSuccessVersion)
            assertNull(controller.linkMessage)
            assertEquals(createdId, controller.unlinkedDefaultAccountId)
        }

    @Test
    fun inlineCreateErrorsStayScopedToFormAndClearImmediately() =
        runBlocking {
            val sessionInputRef = "session-inline-err"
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
                                        mappedAccountId = null,
                                        status = DarkImportAccountLinkStatus.MISSING,
                                    ),
                                ),
                            accounts = listOf(DarkImportAccountOption(cashId, "现金", AccountKind.ASSET)),
                            unlinkedRowCount = 2,
                        )
                    linkWriteResult = DarkImportLinkWriteResult.Failed("已有同名账户")
                }
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)

            val linkTarget = DarkInlineCreateErrorTarget.AccountLink("零钱")
            controller.createAndLinkAccount("零钱", "现金", AccountKind.ASSET)
            assertEquals("已有同名账户", controller.inlineCreateErrorFor(linkTarget))
            assertNull(controller.inlineCreateErrorFor(DarkInlineCreateErrorTarget.UnlinkedDefault))
            assertNull(controller.footerLinkMessage)

            controller.clearInlineCreateError(linkTarget)
            assertNull(controller.linkMessage)
            assertNull(controller.inlineCreateErrorFor(linkTarget))

            controller.createUnlinkedDefaultAccount("现金", AccountKind.ASSET)
            assertEquals("已有同名账户", controller.inlineCreateErrorFor(DarkInlineCreateErrorTarget.UnlinkedDefault))
            assertNull(controller.inlineCreateErrorFor(linkTarget))
            assertNull(controller.footerLinkMessage)

            controller.clearInlineCreateError(DarkInlineCreateErrorTarget.UnlinkedDefault)
            assertNull(controller.linkMessage)
            assertNull(controller.inlineCreateErrorFor(DarkInlineCreateErrorTarget.UnlinkedDefault))

            gateway.linkWriteResult = DarkImportLinkWriteResult.Failed("保存关联失败")
            controller.selectAccountLink("零钱", cashId)
            assertEquals("保存关联失败", controller.footerLinkMessage)
            assertNull(controller.inlineCreateErrorFor(linkTarget))

            controller.clearInlineCreateError(linkTarget)
            assertEquals("保存关联失败", controller.footerLinkMessage)
        }

    @Test
    fun mixedPaymentLegInputsSyncDraftValidateSplitAndConfirm() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val mixedId = ImportCandidateId("candidate-mixed")
            val mixedRow = row(candidateId = mixedId, candidateKind = "mixed_payment")
            val mixedItem =
                item(
                    candidateId = mixedId,
                    reviewRow = mixedRow,
                    defaultDecision =
                        DarkImportConfirmDecision(
                            categoryId = categoryId,
                            assetAccountId = accountId,
                            creditLiabilityAccountId = AccountId("account-credit"),
                        ),
                    needsCategory = true,
                    accountSlots = listOf(DarkImportAccountSlot.CREDIT, DarkImportAccountSlot.ASSET),
                )
            gateway.pendingResult = pendingPage(mixedItem)
            gateway.confirmResults += acceptedResult("receipt-mixed")
            val controller = DarkMineController(gateway)
            controller.load()

            assertFalse(darkPendingCandidateReady(mixedItem, controller.decisionFor(mixedId), controller.accounts))
            controller.updatePreviewAssetLegAmount(mixedId, "10.00")
            controller.updatePreviewCreditLegAmount(mixedId, "25.81")
            assertEquals(1_000L, controller.decisionFor(mixedId).assetLegMinor)
            assertEquals(2_581L, controller.decisionFor(mixedId).creditLegMinor)
            assertFalse(darkPendingCandidateReady(mixedItem, controller.decisionFor(mixedId), controller.accounts))

            controller.updatePreviewCreditLegAmount(mixedId, "25.80")
            val synced = controller.decisionFor(mixedId)
            assertEquals(1_000L, synced.assetLegMinor)
            assertEquals(2_580L, synced.creditLegMinor)
            assertEquals("10.00", synced.assetLegAmountText)
            assertEquals("25.80", synced.creditLegAmountText)
            assertTrue(darkPendingCandidateReady(mixedItem, synced, controller.accounts))

            controller.updatePreviewAssetLegAmount(mixedId, "-1.00")
            assertNull(controller.decisionFor(mixedId).assetLegMinor)
            assertEquals("-1.00", controller.decisionFor(mixedId).assetLegAmountText)
            controller.updatePreviewAssetLegAmount(mixedId, "10.00")

            controller.confirmCandidate(mixedItem)

            val call = gateway.confirmCalls.single()
            assertEquals(mixedId, call.candidateId)
            assertEquals(1_000L, call.decision.assetLegMinor)
            assertEquals(2_580L, call.decision.creditLegMinor)
            assertEquals("10.00", call.decision.assetLegAmountText)
            assertEquals("25.80", call.decision.creditLegAmountText)
        }

    @Test
    fun creditRefundOriginalTransactionSelectsFromOptionsOrManualInputAndConfirms() =
        runBlocking {
            val gateway = DarkMineScriptedImportGateway()
            val refundId = ImportCandidateId("candidate-credit-refund")
            val creditId = AccountId("account-credit")
            val refundRow =
                row(
                    candidateId = refundId,
                    candidateKind = "credit_expense",
                    directionToken = "out",
                    statusToken = "refund_settled",
                ).copy(paymentProfileVariant = "credit_expense_refund")
            val refundItem =
                item(
                    candidateId = refundId,
                    reviewRow = refundRow,
                    defaultDecision =
                        DarkImportConfirmDecision(
                            categoryId = categoryId,
                            creditLiabilityAccountId = creditId,
                        ),
                    needsCategory = true,
                    accountSlots = listOf(DarkImportAccountSlot.CREDIT),
                )
            gateway.refundOriginalOptionsResult =
                listOf(DarkImportRefundOriginalOption(transactionId = "txn-original-1", label = "餐饮 · 35.80"))
            gateway.pendingResult = pendingPage(listOf(refundItem))
            gateway.confirmResults += acceptedResult("receipt-refund")
            val controller = DarkMineController(gateway)
            controller.load()

            assertEquals(gateway.refundOriginalOptionsResult, controller.refundOriginalOptions)
            assertFalse(darkPendingCandidateReady(refundItem, controller.decisionFor(refundId)))

            controller.selectPreviewOriginalTransaction(refundId, "  txn-original-1  ")
            val synced = controller.decisionFor(refundId)
            assertEquals(TransactionId("txn-original-1"), synced.originalTransactionId)
            assertTrue(darkPendingCandidateReady(refundItem, synced))

            controller.confirmCandidate(refundItem)
            val call = gateway.confirmCalls.single()
            assertEquals(TransactionId("txn-original-1"), call.decision.originalTransactionId)
            assertEquals(creditId, call.decision.creditLiabilityAccountId)

            controller.selectPreviewOriginalTransaction(refundId, "   ")
            assertNull(controller.decisionFor(refundId).originalTransactionId)
        }

    @Test
    fun mixedLegInputsParseAtTheTargetAccountPrecision() =
        runBlocking {
            val mixedId = ImportCandidateId("cand-mixed-precision")
            val creditId = AccountId("account-credit")
            val mixedRow =
                row(
                    candidateId = mixedId,
                    candidateKind = "mixed_payment",
                    currencyPrecision = 1,
                    amountMinor = 100L,
                )
            val mixedItem =
                item(
                    candidateId = mixedId,
                    reviewRow = mixedRow,
                    defaultDecision =
                        DarkImportConfirmDecision(
                            categoryId = categoryId,
                            assetAccountId = accountId,
                            creditLiabilityAccountId = creditId,
                        ),
                    accountSlots = listOf(DarkImportAccountSlot.ASSET, DarkImportAccountSlot.CREDIT),
                )
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(
                    links = emptyList(),
                    accounts =
                        listOf(
                            DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, currencyPrecision = 2),
                            DarkImportAccountOption(creditId, "信用卡", AccountKind.LIABILITY, currencyPrecision = 2),
                        ),
                    unlinkedRowCount = 0,
                )
            gateway.pendingResult = pendingPage(listOf(mixedItem))
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            controller.updatePreviewAssetLegAmount(mixedId, "4")
            controller.updatePreviewCreditLegAmount(mixedId, "6")
            assertEquals(400L, controller.decisionFor(mixedId).assetLegMinor)
            assertEquals(600L, controller.decisionFor(mixedId).creditLegMinor)
            assertTrue(darkPendingCandidateReady(mixedItem, controller.decisionFor(mixedId), controller.accounts))
        }

    @Test
    fun clearedRefundOriginalAndInvalidLegAmountAreNotRevivedByDefaults() =
        runBlocking {
            val refundId = ImportCandidateId("cand-refund-merge")
            val creditId = AccountId("account-credit")
            val mixedId = ImportCandidateId("cand-mixed-merge")
            val accounts =
                listOf(
                    DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, currencyPrecision = 2),
                    DarkImportAccountOption(creditId, "信用卡", AccountKind.LIABILITY, currencyPrecision = 2),
                )
            val refundRow =
                row(
                    candidateId = refundId,
                    candidateKind = "credit_expense",
                    directionToken = "out",
                    statusToken = "refund_settled",
                ).copy(paymentProfileVariant = "credit_expense_refund")
            val refundItem =
                item(
                    candidateId = refundId,
                    reviewRow = refundRow,
                    defaultDecision =
                        DarkImportConfirmDecision(
                            categoryId = categoryId,
                            creditLiabilityAccountId = creditId,
                            originalTransactionId = TransactionId("txn-old"),
                        ),
                    accountSlots = listOf(DarkImportAccountSlot.CREDIT),
                )
            val mixedRow = row(candidateId = mixedId, candidateKind = "mixed_payment")
            val mixedItem =
                item(
                    candidateId = mixedId,
                    reviewRow = mixedRow,
                    defaultDecision =
                        DarkImportConfirmDecision(
                            categoryId = categoryId,
                            assetAccountId = accountId,
                            creditLiabilityAccountId = creditId,
                            assetLegAmountText = "10.00",
                            assetLegMinor = 1_000L,
                            creditLegAmountText = "25.80",
                            creditLegMinor = 2_580L,
                        ),
                    accountSlots = listOf(DarkImportAccountSlot.ASSET, DarkImportAccountSlot.CREDIT),
                )
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(
                    links = emptyList(),
                    accounts = accounts,
                    unlinkedRowCount = 1,
                )
            gateway.previewSessionProvider = { ref, fmt, _ ->
                DarkImportPreviewResult.Loaded(
                    DarkImportPreviewSession(
                        sessionInputRef = ref,
                        formatId = fmt,
                        items = listOf(refundItem, mixedItem),
                        accounts = accounts,
                        expenseCategories = listOf(DarkImportCategoryOption(categoryId, "餐饮")),
                        incomeCategories = emptyList(),
                        nextAfterCandidateId = null,
                    ),
                )
            }
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            controller.proceedToPreview()
            controller.selectPreviewOriginalTransaction(refundId, "   ")
            assertNull(controller.decisionFor(refundId).originalTransactionId)
            controller.updatePreviewAssetLegAmount(mixedId, "abc")
            assertNull(controller.decisionFor(mixedId).assetLegMinor)

            assertTrue(controller.goBackStep())
            controller.proceedToPreview()
            assertNull(controller.decisionFor(refundId).originalTransactionId)
            assertEquals("abc", controller.decisionFor(mixedId).assetLegAmountText)
            assertNull(controller.decisionFor(mixedId).assetLegMinor)
        }

    @Test
    fun refundOptionsFailureIsDistinctFromEmptyAndRetryClearsError() =
        runBlocking {
            val refundId = ImportCandidateId("cand-refund-options")
            val creditId = AccountId("account-credit")
            val refundRow =
                row(
                    candidateId = refundId,
                    candidateKind = "credit_expense",
                    directionToken = "out",
                    statusToken = "refund_settled",
                ).copy(paymentProfileVariant = "credit_expense_refund")
            val refundItem =
                item(
                    candidateId = refundId,
                    reviewRow = refundRow,
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId, creditLiabilityAccountId = creditId),
                    accountSlots = listOf(DarkImportAccountSlot.CREDIT),
                )
            val gateway = DarkMineScriptedImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(listOf(refundItem))
            gateway.refundOptionsLoadResult = DarkImportRefundOptionsResult.Unavailable("读取失败")
            val controller = DarkMineController(gateway)
            controller.load()
            assertEquals("读取失败", controller.refundOriginalOptionsError)
            assertTrue(controller.refundOriginalOptions.isEmpty())

            gateway.refundOptionsLoadResult =
                DarkImportRefundOptionsResult.Loaded(
                    listOf(DarkImportRefundOriginalOption("txn-1", "餐饮 · 10.00")),
                )
            controller.retryRefundOriginalOptions()
            assertNull(controller.refundOriginalOptionsError)
            assertEquals(1, controller.refundOriginalOptions.size)
        }
}
