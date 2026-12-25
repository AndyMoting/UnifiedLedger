package com.unifiedledger.ui

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportConfirmationId
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportEvidenceId
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportReadableFields
import com.unifiedledger.application.ImportReceipt
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportSourceId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportBatchItemOutcome
import com.unifiedledger.ui.shell.DarkImportAccountOption
import com.unifiedledger.ui.shell.DarkImportAccountSlot
import com.unifiedledger.ui.shell.DarkImportBatchOutcome
import com.unifiedledger.ui.shell.DarkImportBatchResult
import com.unifiedledger.ui.shell.DarkImportCandidateItem
import com.unifiedledger.ui.shell.DarkImportCandidateStatus
import com.unifiedledger.ui.shell.DarkImportCategoryOption
import com.unifiedledger.ui.shell.DarkImportConfirmDecision
import com.unifiedledger.ui.shell.DarkImportConfirmResult
import com.unifiedledger.ui.shell.DarkImportPendingPageResult
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineStep
import kotlinx.datetime.YearMonth
import kotlin.test.assertEquals
import kotlin.test.assertTrue

abstract class DarkMineTestFixtures {
    internal val format = ImportFormatId("wechat-xlsx")
    internal val ledgerId = LedgerId("ledger-test")
    internal val candidateId = ImportCandidateId("candidate-1")
    internal val categoryId = CategoryId("category-food")
    internal val accountId = AccountId("account-cash")
    internal val sessionInputRef = "session-handle-1"

    internal fun receipt(requestId: String): ImportReceipt =
        ImportReceipt(
            requestId = ImportRequestId(requestId),
            sourceId = ImportSourceId("source-1"),
            evidenceId = ImportEvidenceId("evidence-1"),
            candidateId = candidateId,
            confirmationId = ImportConfirmationId("confirmation-1"),
            transactionId = null,
        )

    internal fun acceptedResult(requestId: String): DarkImportConfirmResult.Accepted = DarkImportConfirmResult.Accepted(receipt(requestId))

    internal fun row(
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
        currencyPrecision: Int = 2,
        amountMinor: Long = 3_580L,
    ): ImportReviewRow =
        ImportReviewRow(
            candidateId = candidateId,
            candidateKind = candidateKind,
            sourceInputRef = sourceInputRef,
            amountMinor = amountMinor,
            currencyCode = "CNY",
            currencyPrecision = currencyPrecision,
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

    internal fun item(
        status: DarkImportCandidateStatus = DarkImportCandidateStatus.CONFIRMABLE,
        duplicateStatus: ImportDuplicateStatus? = null,
        defaultDecision: DarkImportConfirmDecision =
            DarkImportConfirmDecision(
                categoryId = categoryId,
                fundingAccountId = accountId,
            ),
        baseDefaultDecision: DarkImportConfirmDecision? = null,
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
            baseDefaultDecision = baseDefaultDecision,
        )

    internal fun pendingPage(item: DarkImportCandidateItem): DarkImportPendingPageResult.Loaded = pendingPage(listOf(item))

    internal fun pendingPage(items: List<DarkImportCandidateItem>): DarkImportPendingPageResult.Loaded =
        DarkImportPendingPageResult.Loaded(
            items = items,
            accounts =
                listOf(
                    DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, currencyPrecision = 2),
                    DarkImportAccountOption(AccountId("account-wechat"), "微信零钱", AccountKind.ASSET, currencyPrecision = 2),
                    DarkImportAccountOption(AccountId("account-credit"), "信用卡", AccountKind.LIABILITY, currencyPrecision = 2),
                ),
            expenseCategories = listOf(DarkImportCategoryOption(categoryId, "餐饮"), DarkImportCategoryOption(CategoryId("category-other"), "其他支出")),
            incomeCategories = listOf(DarkImportCategoryOption(CategoryId("category-salary"), "工资"), DarkImportCategoryOption(CategoryId("category-refund"), "报销退款")),
            nextAfterCandidateId = null,
        )

    internal fun pickedFile(): PickedImportFile =
        PickedImportFile(
            displayName = "微信账单.xlsx",
            sizeBytes = 128L,
            readBoundedBytes = { BoundedFileRead.Bytes(byteArrayOf(1, 2, 3)) },
        )

    internal suspend fun controllerAfterPartialBatchLeavingEditableCandidate(): Triple<DarkMineScriptedImportGateway, DarkMineController, ImportCandidateId> {
        val gateway = DarkMineScriptedImportGateway()
        val firstId = ImportCandidateId("candidate-batch-first")
        val remainingId = ImportCandidateId("candidate-batch-remaining")
        gateway.pendingResult = pendingPage(listOf(item(candidateId = firstId), item(candidateId = remainingId)))
        gateway.batchResult =
            DarkImportBatchResult.PartialFailure(
                results =
                    listOf(
                        DarkImportBatchOutcome(
                            item = ImportBatchItem(candidateId = firstId, requestId = ImportRequestId("req-batch-first")),
                            outcome = ImportBatchItemOutcome.Confirmed(receipt("receipt-partial-batch")),
                        ),
                    ),
                remainingItems = listOf(ImportBatchItem(candidateId = remainingId, requestId = ImportRequestId("req-batch-remaining"))),
                confirmedAt = "2026-12-17T08:00:00Z",
                message = "已入账 1 笔，剩余 1 笔待处理",
            )
        val controller = DarkMineController(gateway)
        controller.beginImportSession(sessionInputRef, format.value)
        controller.confirmBatch()

        assertEquals(DarkMineStep.PREVIEW, controller.step)
        assertEquals(1, controller.batchSummary?.confirmed)
        assertEquals(listOf(remainingId), controller.pendingItems.map { it.candidateId })
        assertEquals(YearMonth(2026, 3), controller.batchLatestConfirmedMonth)

        // The batch succeeded for the first item but left this one editable; the user changes its category.
        controller.selectPreviewCategory(remainingId, CategoryId("category-other"))
        assertEquals(CategoryId("category-other"), controller.decisionFor(remainingId).categoryId)
        assertTrue(remainingId in controller.draftDirtyCandidateIds)
        return Triple(gateway, controller, remainingId)
    }
}
