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
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.shell.DarkImportAccountOption
import com.unifiedledger.ui.shell.DarkImportAccountSlot
import com.unifiedledger.ui.shell.DarkImportCandidateItem
import com.unifiedledger.ui.shell.DarkImportCandidateStatus
import com.unifiedledger.ui.shell.DarkImportCategoryOption
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkImportConfirmResult
import com.unifiedledger.ui.shell.DarkImportFormatOption
import com.unifiedledger.ui.shell.DarkImportGateway
import com.unifiedledger.ui.shell.DarkImportIgnoreResult
import com.unifiedledger.ui.shell.DarkImportIntakeResult
import com.unifiedledger.ui.shell.DarkImportPendingPageResult
import com.unifiedledger.ui.shell.DarkMineController
import kotlinx.coroutines.runBlocking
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
    ): ImportReviewRow =
        ImportReviewRow(
            candidateId = candidateId,
            candidateKind = "ordinary_flow",
            sourceInputRef = sessionInputRef,
            amountMinor = 3_580L,
            currencyCode = "CNY",
            currencyPrecision = 2,
            occurredAt = "2026-03-15T02:00:00Z",
            directionToken = "out",
            statusToken = "settled",
            fundingState = ImportFundingState.SETTLED,
            completeness = ImportCompleteness.VALID_COMPLETE,
            contentHash = "sha256:candidate-1",
            candidateStatus = "pending_confirmation",
            requiresConfirmation = true,
            confidence = "high",
            duplicateStatus = duplicateStatus,
            paymentProfileVariant = null,
            paymentProfileAssetLegKindToken = null,
            paymentProfileCreditLegKindToken = null,
            sessionSelectedOverride = sessionSelectedOverride,
            sessionRecordOrdinal = 1,
            readableFields =
                ImportReadableFields(
                    counterpartyText = "楼下便利店",
                    itemText = "矿泉水",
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
    ): DarkImportCandidateItem =
        DarkImportCandidateItem(
            candidateId = candidateId,
            row = row(duplicateStatus = duplicateStatus),
            summaryText = "楼下便利店 · 矿泉水",
            amountText = "35.80 CNY",
            timeText = "2026-03-15 10:00",
            directionLabel = "支出",
            candidateKindLabel = "普通收支",
            status = status,
            statusLabel = if (status == DarkImportCandidateStatus.CONFIRMABLE) "可确认" else "信息不足，不可直接确认",
            statusHint = if (status == DarkImportCandidateStatus.CONFIRMABLE) null else "来源事实不完整，不可确认。",
            duplicateStatus = duplicateStatus,
            duplicateStatusLabel = duplicateStatus?.let(::importDuplicateStatusLabel),
            sourceInputRef = sessionInputRef,
            sessionRecordOrdinal = 1,
            usesIncomeCategory = false,
            needsCategory = true,
            accountSlots = listOf(DarkImportAccountSlot.FUNDING),
            routeSequence = null,
            defaultDecision = defaultDecision,
        )

    private fun pendingPage(item: DarkImportCandidateItem): DarkImportPendingPageResult.Loaded =
        DarkImportPendingPageResult.Loaded(
            items = listOf(item),
            accounts = listOf(DarkImportAccountOption(accountId, "现金", AccountKind.ASSET)),
            expenseCategories = listOf(DarkImportCategoryOption(categoryId, "餐饮")),
            incomeCategories = listOf(DarkImportCategoryOption(CategoryId("category-salary"), "工资")),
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
            assertEquals(listOf(accountId), controller.accounts.map { it.accountId })
            assertEquals(listOf(categoryId), controller.expenseCategories.map { it.categoryId })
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
}
