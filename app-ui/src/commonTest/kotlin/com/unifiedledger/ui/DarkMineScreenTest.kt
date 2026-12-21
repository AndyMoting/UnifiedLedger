package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportConfirmationId
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportEvidenceId
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportReadableFields
import com.unifiedledger.application.ImportReceipt
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportSourceId
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportBatchItemOutcome
import com.unifiedledger.ui.shell.DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE
import com.unifiedledger.ui.shell.DarkAssetsResult
import com.unifiedledger.ui.shell.DarkCreateAccountResult
import com.unifiedledger.ui.shell.DarkImportAccountLink
import com.unifiedledger.ui.shell.DarkImportAccountLinkStatus
import com.unifiedledger.ui.shell.DarkImportAccountLinksResult
import com.unifiedledger.ui.shell.DarkImportAccountOption
import com.unifiedledger.ui.shell.DarkImportAccountSlot
import com.unifiedledger.ui.shell.DarkImportBatchOutcome
import com.unifiedledger.ui.shell.DarkImportBatchResult
import com.unifiedledger.ui.shell.DarkImportCandidateItem
import com.unifiedledger.ui.shell.DarkImportCandidateStatus
import com.unifiedledger.ui.shell.DarkImportCategoryOption
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkImportConfirmResult
import com.unifiedledger.ui.shell.DarkImportFormatOption
import com.unifiedledger.ui.shell.DarkImportGateway
import com.unifiedledger.ui.shell.DarkImportIgnoreResult
import com.unifiedledger.ui.shell.DarkImportIntakeResult
import com.unifiedledger.ui.shell.DarkImportLinkWriteResult
import com.unifiedledger.ui.shell.DarkImportPendingPageResult
import com.unifiedledger.ui.shell.DarkImportPreviewResult
import com.unifiedledger.ui.shell.DarkImportPreviewSession
import com.unifiedledger.ui.shell.DarkImportUnknownCheckResult
import com.unifiedledger.ui.shell.DarkInlineCreateErrorTarget
import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkLedgerPageResult
import com.unifiedledger.ui.shell.DarkLedgerReadGateway
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.DarkReadableExportController
import com.unifiedledger.ui.shell.DarkReadableExportGateway
import com.unifiedledger.ui.shell.DarkTransactionDetailResult
import com.unifiedledger.ui.shell.DarkVoidResult
import com.unifiedledger.ui.shell.darkImportFormatsEmptyHint
import com.unifiedledger.ui.shell.darkNonSelectableHint
import com.unifiedledger.ui.shell.darkPlatformDefaultAssetAccount
import com.unifiedledger.ui.shell.darkPreviewFooterAction
import com.unifiedledger.ui.shell.darkPreviewHiddenHint
import com.unifiedledger.ui.shell.darkPreviewHiddenSelectedHint
import com.unifiedledger.ui.shell.darkPreviewIsCompletionFooter
import com.unifiedledger.ui.shell.darkPreviewItemMetaLine
import com.unifiedledger.ui.shell.darkPreviewShowFilterAndBatchControls
import com.unifiedledger.ui.shell.darkPreviewShowResultCardOpenLedgerAction
import com.unifiedledger.ui.shell.darkShanghaiYearMonthOf
import com.unifiedledger.ui.shell.darkUnlinkedDefaultSelectedLabel
import com.unifiedledger.ui.shell.darkUnlinkedFooterHint
import com.unifiedledger.ui.shell.darkUnlinkedFooterHintFor
import com.unifiedledger.ui.shell.dispatchDarkMineSystemBack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DarkMineScreenTest {
    private val format = ImportFormatId("wechat-xlsx")
    private val ledgerId = LedgerId("ledger-test")
    private val candidateId = ImportCandidateId("candidate-1")
    private val categoryId = CategoryId("category-food")
    private val accountId = AccountId("account-cash")
    private val sessionInputRef = "session-handle-1"

    private class ConfirmCall(
        val candidateId: ImportCandidateId,
        val decision: DarkImportConfirmDecision,
        val existingRequest: ImportCandidateConfirmRequest?,
    )

    private inner class FakeDarkImportGateway : DarkImportGateway {
        val formats =
            listOf(
                DarkImportFormatOption(ImportFormatId("wechat-xlsx"), "微信账单（XLSX）", available = true),
            )
        val launchedFormats = mutableListOf<ImportFormatId>()
        var listener: ((ImportFilePickResult) -> Unit)? = null
        var unsubscribed = 0
        val intakeCalls = mutableListOf<Pair<ImportFormatId, PickedImportFile>>()
        var intakeResult: DarkImportIntakeResult =
            DarkImportIntakeResult.Intaken(
                outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
                sessionInputRef = "session-handle-1",
            )
        var pendingResult: DarkImportPendingPageResult =
            DarkImportPendingPageResult.Loaded(
                items = emptyList(),
                accounts = emptyList(),
                expenseCategories = emptyList(),
                incomeCategories = emptyList(),
                nextAfterCandidateId = null,
            )
        val pendingRequests = mutableListOf<Pair<String?, String?>>()
        val confirmCalls = mutableListOf<ConfirmCall>()
        val confirmResults = mutableListOf<DarkImportConfirmResult>()
        val ignoreCalls = mutableListOf<Pair<ImportCandidateId, DarkImportCandidateItem>>()
        var ignoreResult: DarkImportIgnoreResult = DarkImportIgnoreResult.Ignored
        var accountLinksResult: DarkImportAccountLinksResult =
            DarkImportAccountLinksResult.Loaded(
                links = emptyList(),
                accounts = emptyList(),
                unlinkedRowCount = 0,
            )
        var batchResult: DarkImportBatchResult = DarkImportBatchResult.Unavailable("unused")
        var progressToReport: Pair<Int, Int>? = null
        var observedProgressState: Pair<Int, Int>? = null
        var onProgressStateProbe: (() -> Pair<Int, Int>)? = null
        var recheckResult: DarkImportUnknownCheckResult = DarkImportUnknownCheckResult.StillUnknown("unused")
        var linkWriteResult: DarkImportLinkWriteResult = DarkImportLinkWriteResult.Failed("unused")
        var previewSessionProvider: ((String, String, AccountId?) -> DarkImportPreviewResult)? = null

        override suspend fun loadPreviewSession(
            sessionInputRef: String,
            formatId: String,
            preferredFundingAccountId: AccountId?,
        ): DarkImportPreviewResult =
            previewSessionProvider?.invoke(sessionInputRef, formatId, preferredFundingAccountId)
                ?: super.loadPreviewSession(sessionInputRef, formatId, preferredFundingAccountId)

        override suspend fun createAndLinkAccount(
            formatId: String,
            accountLinkKey: String,
            name: String,
            kind: AccountKind,
        ): DarkImportLinkWriteResult = linkWriteResult

        override suspend fun saveAccountLink(
            formatId: String,
            accountLinkKey: String,
            accountId: AccountId,
        ): DarkImportLinkWriteResult = linkWriteResult

        override suspend fun loadAccountLinks(sessionInputRef: String): DarkImportAccountLinksResult = accountLinksResult

        override suspend fun recheckUnknownBatchItem(
            item: ImportBatchItem,
            decisions: Map<ImportCandidateId, DarkImportConfirmDecision>,
            confirmedAt: String,
        ): DarkImportUnknownCheckResult = recheckResult

        override suspend fun confirmBatch(
            sessionInputRef: String,
            formatId: String,
            candidateIds: Set<ImportCandidateId>,
            decisions: Map<ImportCandidateId, DarkImportConfirmDecision>,
            existingItems: List<ImportBatchItem>?,
            confirmedAt: String?,
            userEditedCategoryCandidateIds: Set<ImportCandidateId>,
            fallbackCategoryIds: Set<CategoryId>,
            onProgress: (done: Int, total: Int) -> Unit,
        ): DarkImportBatchResult {
            progressToReport?.let { (done, total) ->
                onProgress(done, total)
                observedProgressState = onProgressStateProbe?.invoke()
            }
            return batchResult
        }

        override fun availableFormats(): List<DarkImportFormatOption> = formats

        override fun subscribePickResults(listener: ((ImportFilePickResult) -> Unit)?): () -> Unit {
            this.listener = listener
            return {
                this.listener = null
                unsubscribed += 1
            }
        }

        override fun launchFilePick(format: ImportFormatId): Boolean {
            launchedFormats += format
            return true
        }

        override suspend fun intakePickedFile(
            format: ImportFormatId,
            file: PickedImportFile,
        ): DarkImportIntakeResult {
            intakeCalls += format to file
            return intakeResult
        }

        override suspend fun loadPendingCandidates(
            sessionInputRef: String?,
            afterCandidateId: String?,
        ): DarkImportPendingPageResult {
            pendingRequests += sessionInputRef to afterCandidateId
            return pendingResult
        }

        override suspend fun confirmCandidate(
            candidateId: ImportCandidateId,
            decision: DarkImportConfirmDecision,
            existingRequest: ImportCandidateConfirmRequest?,
        ): DarkImportConfirmResult {
            confirmCalls += ConfirmCall(candidateId, decision, existingRequest)
            return if (confirmResults.isNotEmpty()) confirmResults.removeAt(0) else acceptedResult("receipt-default")
        }

        override suspend fun ignoreCandidate(
            candidateId: ImportCandidateId,
            item: DarkImportCandidateItem,
        ): DarkImportIgnoreResult {
            ignoreCalls += candidateId to item
            return ignoreResult
        }
    }

    private fun receipt(requestId: String): ImportReceipt =
        ImportReceipt(
            requestId = ImportRequestId(requestId),
            sourceId = ImportSourceId("source-1"),
            evidenceId = ImportEvidenceId("evidence-1"),
            candidateId = candidateId,
            confirmationId = ImportConfirmationId("confirmation-1"),
            transactionId = null,
        )

    private fun acceptedResult(requestId: String): DarkImportConfirmResult.Accepted = DarkImportConfirmResult.Accepted(receipt(requestId))

    private fun row(
        duplicateStatus: ImportDuplicateStatus? = null,
        sessionSelectedOverride: Boolean? = null,
        candidateId: ImportCandidateId = this.candidateId,
        candidateKind: String = "ordinary_flow",
        directionToken: String = "out",
        statusToken: String = "settled",
        fundingRuleId: String? = null,
        completeness: ImportCompleteness = ImportCompleteness.VALID_COMPLETE,
        candidateStatus: String = "pending_confirmation",
        sourceInputRef: String = sessionInputRef,
        counterpartyText: String = "楼下便利店",
        itemText: String? = "矿泉水",
        remarkText: String? = null,
        sessionDefaultSelected: Boolean = true,
        sessionFormatId: String? = null,
    ): ImportReviewRow =
        ImportReviewRow(
            candidateId = candidateId,
            candidateKind = candidateKind,
            sourceInputRef = sourceInputRef,
            amountMinor = 3_580L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = "2026-03-15T02:00:00Z",
            directionToken = directionToken,
            statusToken = statusToken,
            fundingState = ImportFundingState.SETTLED,
            completeness = completeness,
            contentHash = "sha256:${candidateId.value}",
            candidateStatus = candidateStatus,
            requiresConfirmation = true,
            confidence = "high",
            duplicateStatus = duplicateStatus,
            paymentProfileVariant = null,
            paymentProfileAssetLegKindToken = null,
            paymentProfileCreditLegKindToken = null,
            sessionFormatId = sessionFormatId,
            sessionDefaultSelected = sessionDefaultSelected,
            sessionSelectedOverride = sessionSelectedOverride,
            sessionRecordOrdinal = 1,
            fundingRuleId = fundingRuleId,
            readableFields =
                ImportReadableFields(
                    counterpartyText = counterpartyText,
                    itemText = itemText,
                    remarkText = remarkText,
                ),
        )

    private fun item(
        status: DarkImportCandidateStatus = DarkImportCandidateStatus.CONFIRMABLE,
        duplicateStatus: ImportDuplicateStatus? = null,
        defaultDecision: DarkImportConfirmDecision =
            DarkImportConfirmDecision(
                categoryId = categoryId,
                fundingAccountId = accountId,
            ),
        candidateId: ImportCandidateId = this.candidateId,
        reviewRow: ImportReviewRow = row(candidateId = candidateId, duplicateStatus = duplicateStatus),
        summaryText: String = "楼下便利店 · 矿泉水",
        directionLabel: String = "支出",
        candidateKindLabel: String = "普通收支",
        usesIncomeCategory: Boolean = false,
        needsCategory: Boolean = true,
        accountSlots: List<DarkImportAccountSlot> = listOf(DarkImportAccountSlot.FUNDING),
        selectable: Boolean = status == DarkImportCandidateStatus.CONFIRMABLE,
        needsRoutePreAppend: Boolean = false,
        statusHint: String? = if (status == DarkImportCandidateStatus.CONFIRMABLE) null else "来源事实不完整，不可确认。",
    ): DarkImportCandidateItem =
        DarkImportCandidateItem(
            candidateId = candidateId,
            row = reviewRow,
            summaryText = summaryText,
            amountText = "35.80 CNY",
            timeText = "2026-03-15 10:00",
            directionLabel = directionLabel,
            candidateKindLabel = candidateKindLabel,
            status = status,
            statusLabel = if (status == DarkImportCandidateStatus.CONFIRMABLE) "可确认" else "信息不足，不可直接确认",
            statusHint = statusHint,
            duplicateStatus = duplicateStatus,
            duplicateStatusLabel = duplicateStatus?.let(::importDuplicateStatusLabel),
            sourceInputRef = sessionInputRef,
            sessionRecordOrdinal = 1,
            usesIncomeCategory = usesIncomeCategory,
            needsCategory = needsCategory,
            accountSlots = accountSlots,
            routeSequence = null,
            defaultDecision = defaultDecision,
            selectable = selectable,
            needsRoutePreAppend = needsRoutePreAppend,
        )

    private fun pendingPage(item: DarkImportCandidateItem): DarkImportPendingPageResult.Loaded = pendingPage(listOf(item))

    private fun pendingPage(items: List<DarkImportCandidateItem>): DarkImportPendingPageResult.Loaded =
        DarkImportPendingPageResult.Loaded(
            items = items,
            accounts =
                listOf(
                    DarkImportAccountOption(accountId, "现金", AccountKind.ASSET),
                    DarkImportAccountOption(AccountId("account-wechat"), "微信零钱", AccountKind.ASSET),
                ),
            expenseCategories = listOf(DarkImportCategoryOption(categoryId, "餐饮"), DarkImportCategoryOption(CategoryId("category-other"), "其他支出")),
            incomeCategories = listOf(DarkImportCategoryOption(CategoryId("category-salary"), "工资"), DarkImportCategoryOption(CategoryId("category-refund"), "报销退款")),
            nextAfterCandidateId = null,
        )

    private fun pickedFile(): PickedImportFile =
        PickedImportFile(
            displayName = "微信账单.xlsx",
            sizeBytes = 128L,
            readBoundedBytes = { BoundedFileRead.Bytes(byteArrayOf(1, 2, 3)) },
        )

    @Test
    fun pickingAFileImportsAndShowsPendingCandidates() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            val pendingItem = item(defaultDecision = DarkImportConfirmDecision())
            gateway.pendingResult = pendingPage(pendingItem)
            var confirmSuccessCount = 0
            val controller = DarkMineController(gateway) { confirmSuccessCount += 1 }

            controller.load()
            assertEquals(gateway.formats, controller.formats)
            assertEquals(format, controller.selectedFormatId)
            assertEquals(listOf(pendingItem), controller.pendingItems)
            assertEquals(listOf(accountId, AccountId("account-wechat")), controller.accounts.map { it.accountId })
            assertEquals(listOf(categoryId, CategoryId("category-other")), controller.expenseCategories.map { it.categoryId })
            assertEquals(0, confirmSuccessCount)
            assertEquals(1, controller.pendingItems.single().sessionRecordOrdinal)

            assertTrue(controller.beginPick(format))
            assertEquals(listOf(format), gateway.launchedFormats)
            assertEquals(format, controller.activePickFormatId)

            controller.handlePickResult(ImportFilePickResult.Picked(pickedFile()))
            assertEquals(1, gateway.intakeCalls.size)
            assertEquals(format, gateway.intakeCalls.single().first)
            assertEquals(
                "微信账单.xlsx",
                gateway.intakeCalls
                    .single()
                    .second.displayName,
            )
            assertNull(controller.activePickFormatId)
            assertTrue(controller.intakeSummaryLines.isNotEmpty())
            assertEquals(sessionInputRef, gateway.pendingRequests.last().first)
            assertEquals(listOf(pendingItem), controller.pendingItems)
            assertFalse(controller.importing)
        }

    @Test
    fun selectingAccountAndCategoryFeedsTheConfirmDecision() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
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
            val gateway = FakeDarkImportGateway()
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
            val gateway = FakeDarkImportGateway()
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
    fun unknownCommitKeepsTheOriginalRequestAndRecheckReplaysItVerbatim() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            val pendingItem = item()
            gateway.pendingResult = pendingPage(pendingItem)
            val savedRequest =
                ImportCandidateConfirmRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-saved")),
                    candidateId = candidateId,
                    expectedContentHash = "sha256:candidate-1",
                    explicitConfirmedAt = "2026-12-17T08:00:00Z",
                    decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(categoryId, accountId),
                    routeSequence = null,
                    displayNote = "楼下便利店 · 矿泉水",
                )
            gateway.confirmResults += DarkImportConfirmResult.UnknownCommit(savedRequest, "提交结果未确认，请点「核对状态」确认，不要重复提交")
            var confirmSuccessCount = 0
            val controller = DarkMineController(gateway) { confirmSuccessCount += 1 }
            controller.load()

            controller.confirmCandidate(pendingItem)
            assertEquals(1, gateway.confirmCalls.size)
            assertNull(gateway.confirmCalls[0].existingRequest)
            assertEquals(0, confirmSuccessCount)
            assertSame(savedRequest, controller.unknownRequests[candidateId])
            assertTrue(controller.pendingItems.contains(pendingItem))
            assertEquals(1, gateway.confirmCalls.size)

            // A repeated confirm while the outcome is unknown must replay the SAME request, never mint a new one.
            gateway.confirmResults +=
                DarkImportConfirmResult.UnknownCommit(savedRequest, "提交结果仍未确认，请稍后再核对")
            controller.confirmCandidate(pendingItem)
            assertEquals(2, gateway.confirmCalls.size)
            assertSame(savedRequest, gateway.confirmCalls[1].existingRequest)
            assertSame(savedRequest, controller.unknownRequests[candidateId])
            assertEquals(0, confirmSuccessCount)

            // The inline 「核对状态」 action replays the retained request and resolves the success path.
            gateway.confirmResults += acceptedResult("receipt-recheck")
            controller.recheckUnknown(pendingItem)
            assertEquals(3, gateway.confirmCalls.size)
            assertSame(savedRequest, gateway.confirmCalls[2].existingRequest)
            assertEquals(1, confirmSuccessCount)
            assertTrue(controller.pendingItems.isEmpty())
            assertFalse(controller.unknownRequests.containsKey(candidateId))
        }

    @Test
    fun nonConfirmableCandidateDoesNotCallGateway() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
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
    fun pickResultListenerCanBeUnsubscribed() {
        val gateway = FakeDarkImportGateway()
        var received: ImportFilePickResult? = null
        val unbind = gateway.subscribePickResults { received = it }
        gateway.listener?.invoke(ImportFilePickResult.Cancelled)
        assertEquals(ImportFilePickResult.Cancelled, received)
        unbind()
        assertNull(gateway.listener)
        assertEquals(1, gateway.unsubscribed)
    }

    @Test
    fun stepOneAutoSelectsSameNameAccountAndSafeUnlinkedDefault() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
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
    fun confirmSuccessReportsTheShanghaiMonthOfTheConfirmedRow() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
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
    fun skippedBatchItemStaysSelectedWithItsFeedback() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            val pendingItem = item()
            gateway.pendingResult = pendingPage(pendingItem)
            val batchItem = ImportBatchItem(candidateId = candidateId, requestId = ImportRequestId("req-1"))
            gateway.batchResult =
                DarkImportBatchResult.Completed(
                    results =
                        listOf(
                            DarkImportBatchOutcome(
                                item = batchItem,
                                outcome = ImportBatchItemOutcome.Skipped("IMPORT_BATCH_DECISION_INCOMPLETE"),
                            ),
                        ),
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-17T04:00:00Z",
                )
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            assertTrue(candidateId in controller.selectedCandidateIds)

            controller.confirmBatch()

            assertTrue(candidateId in controller.selectedCandidateIds)
            assertTrue(controller.pendingItems.any { it.candidateId == candidateId })
            assertNull(controller.batchLatestConfirmedMonth)
        }

    @Test
    fun refundNeedsRoutePreAppendIsSelectedByDefaultInPreview() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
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
            val gateway = FakeDarkImportGateway()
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
            val gateway = FakeDarkImportGateway()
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
    fun batchConfirmCompletionSwitchesFooterToOpenLedgerMonth() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            val pendingItem = item()
            gateway.pendingResult = pendingPage(pendingItem)
            val batchItem = ImportBatchItem(candidateId = candidateId, requestId = ImportRequestId("req-1"))
            gateway.batchResult =
                DarkImportBatchResult.Completed(
                    results =
                        listOf(
                            DarkImportBatchOutcome(
                                item = batchItem,
                                outcome = ImportBatchItemOutcome.Confirmed(receipt("receipt-1")),
                            ),
                        ),
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-17T04:00:00Z",
                )
            val controller = DarkMineController(gateway)

            controller.beginImportSession(sessionInputRef, format.value)
            assertTrue(candidateId in controller.selectedCandidateIds)

            controller.confirmBatch()

            assertEquals(1, controller.batchSummary?.confirmed)
            assertTrue(controller.pendingItems.isEmpty())
            assertTrue(controller.selectedCandidateIds.isEmpty())
            assertEquals(YearMonth(2026, 3), controller.batchLatestConfirmedMonth)
            val action =
                darkPreviewFooterAction(
                    batchRunning = controller.batchRunning,
                    previewLoading = controller.previewLoading,
                    batchUnknownPending = controller.batchUnknownItem != null,
                    selectedCount = controller.selectedCandidateIds.size,
                    visibleSelectableCount = controller.visiblePreviewItems.count { it.selectable },
                    batchConfirmed = controller.batchSummary?.confirmed ?: 0,
                    latestConfirmedMonth = controller.batchLatestConfirmedMonth,
                )
            assertTrue(action.completion)
            assertTrue(action.enabled)
            assertEquals("查看账本（2026年3月）", action.text)
            assertEquals(YearMonth(2026, 3), action.openMonth)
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
            val gateway = FakeDarkImportGateway()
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
            val gateway = FakeDarkImportGateway()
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
    fun stepOneFooterHintUpdatesSynchronouslyWithSelectedDefaultAccount() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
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
            val gateway = FakeDarkImportGateway()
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
    fun recheckUnknownBatchItemConfirmedRemovesItemFromPendingAndSelection() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            val previewItem = item()
            val batchItem = ImportBatchItem(candidateId = previewItem.candidateId, requestId = ImportRequestId("req-batch-unknown"))
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(
                    links = emptyList(),
                    accounts = listOf(DarkImportAccountOption(accountId, "现金", AccountKind.ASSET)),
                    unlinkedRowCount = 0,
                )
            gateway.pendingResult = pendingPage(previewItem)
            gateway.batchResult =
                DarkImportBatchResult.PausedAtUnknown(
                    results =
                        listOf(
                            DarkImportBatchOutcome(
                                item = batchItem,
                                outcome = ImportBatchItemOutcome.Unknown,
                            ),
                        ),
                    unknownItem = batchItem,
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-18T05:00:00Z",
                    message = "请核对状态",
                )
            gateway.recheckResult = DarkImportUnknownCheckResult.Confirmed(receipt("receipt-batch-confirmed"))
            var confirmSuccessCount = 0
            val controller = DarkMineController(gateway) { confirmSuccessCount += 1 }
            controller.beginImportSession(sessionInputRef, format.value)

            controller.confirmBatch()
            assertEquals(batchItem, controller.batchUnknownItem)
            assertTrue(previewItem.candidateId in controller.selectedCandidateIds)
            assertEquals(listOf(previewItem), controller.pendingItems)

            controller.recheckUnknownBatchItem()
            assertNull(controller.batchUnknownItem)
            assertFalse(previewItem.candidateId in controller.selectedCandidateIds)
            assertTrue(controller.pendingItems.isEmpty())
            assertEquals(1, confirmSuccessCount)
        }

    @Test
    fun unlinkedOnlySessionReturnsFromPreviewToStepOne() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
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
    fun unselectedFilterKeepsSelectionAndBatchAssignUpdatesMatchingVisibleSlots() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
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
    fun batchConfirmReportsProgressToControllerAndResetsProgressState() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            val pendingItem = item()
            gateway.pendingResult = pendingPage(pendingItem)
            gateway.batchResult =
                DarkImportBatchResult.Completed(
                    results = emptyList(),
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-17T04:00:00Z",
                )
            gateway.progressToReport = 5 to 10
            val controller = DarkMineController(gateway)
            gateway.onProgressStateProbe = { controller.batchProgressDone to controller.batchProgressTotal }

            controller.beginImportSession(sessionInputRef, format.value)
            controller.confirmBatch()

            assertEquals(5 to 10, gateway.observedProgressState)
            assertEquals(0, controller.batchProgressDone)
            assertEquals(0, controller.batchProgressTotal)
        }

    @Test
    fun resultCardHidesDuplicateOpenLedgerButtonWhenFooterAlreadyCompletes() {
        val month = YearMonth(2026, 3)
        assertTrue(darkPreviewIsCompletionFooter(batchRunning = false, batchConfirmed = 2, visibleSelectableCount = 0))
        assertFalse(
            darkPreviewShowResultCardOpenLedgerAction(
                footerActionCompletion = true,
                batchConfirmed = 2,
                latestConfirmedMonth = month,
            ),
        )
        assertTrue(
            darkPreviewShowResultCardOpenLedgerAction(
                footerActionCompletion = false,
                batchConfirmed = 2,
                latestConfirmedMonth = month,
            ),
        )
        assertFalse(
            darkPreviewShowResultCardOpenLedgerAction(
                footerActionCompletion = false,
                batchConfirmed = 0,
                latestConfirmedMonth = month,
            ),
        )
        assertFalse(
            darkPreviewShowResultCardOpenLedgerAction(
                footerActionCompletion = false,
                batchConfirmed = 2,
                latestConfirmedMonth = null,
            ),
        )
    }

    @Test
    fun filterAndBatchControlsHideWhileBatchRunningOrAfterAllSelectableConfirmed() {
        assertTrue(darkPreviewShowFilterAndBatchControls(batchRunning = false, batchConfirmed = 0, selectableCount = 3))
        assertTrue(darkPreviewShowFilterAndBatchControls(batchRunning = false, batchConfirmed = 0, selectableCount = 0))
        assertTrue(darkPreviewShowFilterAndBatchControls(batchRunning = false, batchConfirmed = 2, selectableCount = 1))
        assertFalse(darkPreviewShowFilterAndBatchControls(batchRunning = true, batchConfirmed = 0, selectableCount = 3))
        assertFalse(darkPreviewShowFilterAndBatchControls(batchRunning = false, batchConfirmed = 2, selectableCount = 0))
    }

    @Test
    fun hiddenSelectedHintWarnsWhenSelectionExistsOutsideCurrentFilter() =
        runBlocking {
            assertNull(darkPreviewHiddenSelectedHint(selectedCount = 0, visibleSelectedCount = 0))
            assertNull(darkPreviewHiddenSelectedHint(selectedCount = 3, visibleSelectedCount = 3))
            val hint = darkPreviewHiddenSelectedHint(selectedCount = 3, visibleSelectedCount = 1)
            assertEquals("共已选 3 笔（当前显示 1 笔，含筛选条件之外的 2 笔已选记录）", hint)

            val gateway = FakeDarkImportGateway()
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
    fun createAccountSuccessVersionIncrementsOnlyOnActualCreationSuccess() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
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
    fun formatsEmptyHintShowsLoadingBeforeLoadAndEmptyAfterLoad() =
        runBlocking {
            val controller = DarkMineController(gateway = null)
            assertFalse(controller.formatsLoaded)
            assertEquals("正在加载账单格式…", darkImportFormatsEmptyHint(controller.formatsLoaded))

            controller.loadFormats()
            assertTrue(controller.formatsLoaded)
            assertTrue(controller.formats.isEmpty())
            assertEquals("当前没有可用的账单格式。", darkImportFormatsEmptyHint(controller.formatsLoaded))
        }

    @Test
    fun inlineCreateErrorsStayScopedToFormAndClearImmediately() =
        runBlocking {
            val sessionInputRef = "session-inline-err"
            val cashId = AccountId("a-cash")
            val gateway =
                FakeDarkImportGateway().apply {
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
    fun systemBackStepsBackThroughImportWizardReadableExportAndBlocksWhileExportRunning() =
        runBlocking {
            val cashId = AccountId("a-cash")
            val gateway =
                FakeDarkImportGateway().apply {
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
                FakeDarkImportGateway().apply {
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
                FakeDarkImportGateway().apply {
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
    fun routePreAppendUnknownRecheckKeepsRequestAndNeverReplaysFormalConfirm() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            val pendingItem = item()
            gateway.pendingResult = pendingPage(pendingItem)
            val savedRequest =
                ImportCandidateConfirmRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-route-saved")),
                    candidateId = candidateId,
                    expectedContentHash = "sha256:candidate-1",
                    explicitConfirmedAt = "2026-12-17T08:00:00Z",
                    decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(categoryId, accountId),
                    routeSequence = null,
                    displayNote = "楼下便利店 · 矿泉水",
                )
            val routeRequestId = ImportRequestId("route-saved")
            gateway.confirmResults +=
                DarkImportConfirmResult.UnknownCommit(
                    savedRequest = savedRequest,
                    message = DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE,
                    routeRequestId = routeRequestId,
                    routePreAppendUnknown = true,
                )
            val controller = DarkMineController(gateway)
            controller.load()

            controller.confirmCandidate(pendingItem)
            assertEquals(1, gateway.confirmCalls.size)
            assertSame(savedRequest, controller.unknownRequests[candidateId])
            assertEquals(routeRequestId, controller.unknownRouteRequests[candidateId])

            controller.recheckUnknown(pendingItem)
            // The stale pre-append request must not be sent to the formal confirm entry.
            assertEquals(1, gateway.confirmCalls.size)
            assertSame(savedRequest, controller.unknownRequests[candidateId])
            assertEquals(routeRequestId, controller.unknownRouteRequests[candidateId])
            assertEquals(DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE, controller.itemMessages[candidateId])
        }
}
