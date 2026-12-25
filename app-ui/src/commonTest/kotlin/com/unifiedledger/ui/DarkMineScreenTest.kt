package com.unifiedledger.ui

import com.unifiedledger.application.ExplicitManualSave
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
import com.unifiedledger.application.ImportIntakeRecordDisposition
import com.unifiedledger.application.ImportIntakeRecordSummary
import com.unifiedledger.application.ImportReadableFields
import com.unifiedledger.application.ImportReceipt
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportSessionUndoRequest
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
import com.unifiedledger.ui.ImportBatchRouteSnapshot
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.shell.DARK_IMPORT_DRAFT_SAVE_FAILED_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE
import com.unifiedledger.ui.shell.DARK_IMPORT_SHARE_UNAVAILABLE_MESSAGE
import com.unifiedledger.ui.shell.DARK_MINE_APPEARANCE_CARD_KEY
import com.unifiedledger.ui.shell.DARK_MINE_READABLE_EXPORT_CARD_KEY
import com.unifiedledger.ui.shell.DARK_MINE_SETTINGS_CARD_ORDER
import com.unifiedledger.ui.shell.DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE
import com.unifiedledger.ui.shell.DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE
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
import com.unifiedledger.ui.shell.DarkImportRefundOptionsResult
import com.unifiedledger.ui.shell.DarkImportRefundOriginalOption
import com.unifiedledger.ui.shell.DarkImportSessionController
import com.unifiedledger.ui.shell.DarkImportSessionUndoOperationSnapshot
import com.unifiedledger.ui.shell.DarkImportSessionUndoOperationStore
import com.unifiedledger.ui.shell.DarkImportUnknownCheckResult
import com.unifiedledger.ui.shell.DarkInlineCreateErrorTarget
import com.unifiedledger.ui.shell.DarkLedgerMonthResult
import com.unifiedledger.ui.shell.DarkLedgerPageResult
import com.unifiedledger.ui.shell.DarkLedgerReadGateway
import com.unifiedledger.ui.shell.DarkMineController
import com.unifiedledger.ui.shell.DarkMineSavedState
import com.unifiedledger.ui.shell.DarkMineStep
import com.unifiedledger.ui.shell.DarkMineUnknownState
import com.unifiedledger.ui.shell.DarkPreviewSelectionChange
import com.unifiedledger.ui.shell.DarkReadableExportController
import com.unifiedledger.ui.shell.DarkReadableExportGateway
import com.unifiedledger.ui.shell.DarkTransactionDetailResult
import com.unifiedledger.ui.shell.DarkVoidResult
import com.unifiedledger.ui.shell.darkExistingAccountLinkActionText
import com.unifiedledger.ui.shell.darkExportInterruptedNotice
import com.unifiedledger.ui.shell.darkExportNoticeOnRestore
import com.unifiedledger.ui.shell.darkImportFormatsEmptyHint
import com.unifiedledger.ui.shell.darkImportRejectedDisclosureLabel
import com.unifiedledger.ui.shell.darkImportRejectedRecordCount
import com.unifiedledger.ui.shell.darkImportRejectedRecordLines
import com.unifiedledger.ui.shell.darkMatchingExistingAccount
import com.unifiedledger.ui.shell.darkMineSavedStateFromSaveable
import com.unifiedledger.ui.shell.darkMineSavedStateToSaveable
import com.unifiedledger.ui.shell.darkMineUnknownStateFromSaveable
import com.unifiedledger.ui.shell.darkMineUnknownStateToSaveable
import com.unifiedledger.ui.shell.darkNonSelectableHint
import com.unifiedledger.ui.shell.darkPendingCandidateReady
import com.unifiedledger.ui.shell.darkPlatformDefaultAssetAccount
import com.unifiedledger.ui.shell.darkPreviewFooterAction
import com.unifiedledger.ui.shell.darkPreviewHiddenHint
import com.unifiedledger.ui.shell.darkPreviewHiddenSelectedHint
import com.unifiedledger.ui.shell.darkPreviewIncompleteSelectionHint
import com.unifiedledger.ui.shell.darkPreviewIsCompletionFooter
import com.unifiedledger.ui.shell.darkPreviewItemMetaLine
import com.unifiedledger.ui.shell.darkPreviewSelectionReadiness
import com.unifiedledger.ui.shell.darkPreviewShouldAutoScrollOnBatchCompletion
import com.unifiedledger.ui.shell.darkPreviewShowEmptyFilterNotice
import com.unifiedledger.ui.shell.darkPreviewShowFilterAndBatchControls
import com.unifiedledger.ui.shell.darkPreviewShowResultCardOpenLedgerAction
import com.unifiedledger.ui.shell.darkPreviewUseTightCompletionLayout
import com.unifiedledger.ui.shell.darkShanghaiYearMonthOf
import com.unifiedledger.ui.shell.darkUnlinkedDefaultSelectedLabel
import com.unifiedledger.ui.shell.darkUnlinkedFooterHint
import com.unifiedledger.ui.shell.darkUnlinkedFooterHintFor
import com.unifiedledger.ui.shell.dispatchDarkMineSystemBack
import com.unifiedledger.ui.shell.launchGuardedMineLeave
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.YearMonth
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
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
        var intakeStarted: CompletableDeferred<Unit>? = null
        var intakeGate: CompletableDeferred<Unit>? = null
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
        val confirmBatchCalls = mutableListOf<Set<ImportCandidateId>>()
        var progressToReport: Pair<Int, Int>? = null
        var observedProgressState: Pair<Int, Int>? = null
        var onProgressStateProbe: (() -> Pair<Int, Int>)? = null
        var recheckResult: DarkImportUnknownCheckResult = DarkImportUnknownCheckResult.StillUnknown("unused")
        var linkWriteResult: DarkImportLinkWriteResult = DarkImportLinkWriteResult.Failed("unused")
        var previewSessionProvider: ((String, String, AccountId?) -> DarkImportPreviewResult)? = null
        var refundOriginalOptionsResult: List<DarkImportRefundOriginalOption> = emptyList()
        var refundOptionsLoadResult: DarkImportRefundOptionsResult? = null
        var restoredDraftsResult: Map<ImportCandidateId, DarkImportConfirmDecision>? = null
        var selectionOverridesResult: Map<ImportCandidateId, Boolean> = emptyMap()
        var saveDecisionDraftResult: Boolean = true
        var saveSelectionOverrideResult: Boolean = true
        var restoredDraftsGate: CompletableDeferred<Unit>? = null
        var restoredDraftsStarted: CompletableDeferred<Unit>? = null
        var saveDraftGate: CompletableDeferred<Unit>? = null
        var saveDraftStarted: CompletableDeferred<Unit>? = null
        var saveSelectionGate: CompletableDeferred<Unit>? = null
        var saveSelectionStarted: CompletableDeferred<Unit>? = null
        var saveSelectionGateCandidate: ImportCandidateId? = null
        var confirmStarted: CompletableDeferred<Unit>? = null
        var confirmGate: CompletableDeferred<Unit>? = null
        val flushLookup = mutableMapOf<ImportCandidateId, DarkImportCandidateItem>()
        var accountLinksGate: CompletableDeferred<Unit>? = null
        var accountLinksStarted: CompletableDeferred<Unit>? = null
        var takeShareGate: CompletableDeferred<Unit>? = null
        var takeShareStarted: CompletableDeferred<Unit>? = null
        var recheckBatchResult: DarkImportUnknownCheckResult? = null
        val recheckBatchCalls = mutableListOf<Pair<ImportBatchItem, String>>()
        val takenShareDeliveryIds = mutableListOf<String>()
        val releasedShareDeliveryIds = mutableListOf<String>()
        val sharedImportFiles = mutableMapOf<String, PickedImportFile>()
        val savedDraftCalls = mutableListOf<Pair<ImportCandidateId, DarkImportConfirmDecision>>()
        val savedSelectionCalls = mutableListOf<Pair<ImportCandidateId, Boolean>>()
        val restoredDraftSessions = mutableListOf<String>()
        val restoredSelectionSessions = mutableListOf<String>()

        override suspend fun loadRefundOriginalOptions(): List<DarkImportRefundOriginalOption> =
            refundOptionsLoadResult?.let { result ->
                (result as? DarkImportRefundOptionsResult.Loaded)?.options ?: emptyList()
            } ?: refundOriginalOptionsResult

        override suspend fun loadRefundOriginalOptionsResult(): DarkImportRefundOptionsResult =
            refundOptionsLoadResult
                ?: DarkImportRefundOptionsResult.Loaded(refundOriginalOptionsResult)

        override suspend fun takeSharedImportFile(deliveryId: String): PickedImportFile? {
            takenShareDeliveryIds += deliveryId
            takeShareStarted?.complete(Unit)
            takeShareGate?.await()
            return sharedImportFiles.remove(deliveryId)
        }

        override fun releaseSharedImport(deliveryId: String) {
            releasedShareDeliveryIds += deliveryId
            sharedImportFiles.remove(deliveryId)
        }

        override suspend fun loadSavedDecisionDrafts(
            sessionInputRef: String,
            items: List<DarkImportCandidateItem>,
        ): Map<ImportCandidateId, DarkImportConfirmDecision> {
            restoredDraftSessions += sessionInputRef
            restoredDraftsStarted?.complete(Unit)
            restoredDraftsGate?.await()
            return restoredDraftsResult ?: emptyMap()
        }

        override suspend fun saveDecisionDraft(
            item: DarkImportCandidateItem,
            decision: DarkImportConfirmDecision,
        ): Boolean {
            savedDraftCalls += item.candidateId to decision
            saveDraftStarted?.complete(Unit)
            saveDraftGate?.await()
            return saveDecisionDraftResult
        }

        override suspend fun loadSessionSelectionOverrides(
            sessionInputRef: String,
            items: List<DarkImportCandidateItem>,
        ): Map<ImportCandidateId, Boolean> {
            restoredSelectionSessions += sessionInputRef
            return selectionOverridesResult
        }

        override suspend fun saveSessionSelectionOverride(
            item: DarkImportCandidateItem,
            selected: Boolean,
        ): Boolean {
            savedSelectionCalls += item.candidateId to selected
            if (saveSelectionGateCandidate == null || saveSelectionGateCandidate == item.candidateId) {
                saveSelectionStarted?.complete(Unit)
                saveSelectionGate?.await()
            }
            return saveSelectionOverrideResult
        }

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

        override suspend fun loadAccountLinks(sessionInputRef: String): DarkImportAccountLinksResult {
            accountLinksStarted?.complete(Unit)
            accountLinksGate?.await()
            return accountLinksResult
        }

        override suspend fun recheckUnknownBatchItem(
            item: ImportBatchItem,
            decisions: Map<ImportCandidateId, DarkImportConfirmDecision>,
            confirmedAt: String,
        ): DarkImportUnknownCheckResult {
            recheckBatchCalls += item to confirmedAt
            return recheckBatchResult ?: recheckResult
        }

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
            confirmBatchCalls += candidateIds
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
            intakeStarted?.complete(Unit)
            intakeGate?.await()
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
            confirmStarted?.complete(Unit)
            confirmGate?.await()
            return if (confirmResults.isNotEmpty()) confirmResults.removeAt(0) else acceptedResult("receipt-default")
        }

        override suspend fun loadCandidateForFlush(
            sessionInputRef: String?,
            formatId: String?,
            candidateId: ImportCandidateId,
        ): DarkImportCandidateItem? = flushLookup[candidateId]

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

    private fun item(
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

    private fun pendingPage(item: DarkImportCandidateItem): DarkImportPendingPageResult.Loaded = pendingPage(listOf(item))

    private fun pendingPage(items: List<DarkImportCandidateItem>): DarkImportPendingPageResult.Loaded =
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
            assertEquals(
                listOf(accountId, AccountId("account-wechat"), AccountId("account-credit")),
                controller.accounts.map { it.accountId },
            )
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

    @Test
    fun mixedPaymentLegInputsSyncDraftValidateSplitAndConfirm() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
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
            val gateway = FakeDarkImportGateway()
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
    fun savedMineStateRoundTripsThroughSaveableEncodingAndControllerSnapshot() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            val defaultAccountId = AccountId("account-default")
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(
                    links =
                        listOf(
                            DarkImportAccountLink(
                                accountLinkKey = "wechat",
                                label = "微信零钱",
                                rowCount = 1,
                                mappedAccountId = null,
                                status = DarkImportAccountLinkStatus.MISSING,
                            ),
                        ),
                    accounts =
                        listOf(
                            DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, active = true),
                            DarkImportAccountOption(defaultAccountId, "微信零钱", AccountKind.ASSET, active = true),
                        ),
                    unlinkedRowCount = 2,
                )
            val controller = DarkMineController(gateway)
            controller.load()
            controller.beginImportSession(sessionInputRef, format.value)
            controller.selectUnlinkedDefaultAccount(defaultAccountId)
            controller.toggleFilterUnbooked()
            controller.toggleFilterUnlinkedAccounts()
            controller.toggleFilterUnselected()
            controller.toggleFilterOnlyExpenseAndIncome()

            val saved = controller.snapshotForSave()
            assertEquals(DarkMineStep.ACCOUNT_LINK, saved.step)
            assertEquals(sessionInputRef, saved.activeSessionInputRef)
            assertEquals(format.value, saved.activeSessionFormatId)
            assertEquals(defaultAccountId, saved.unlinkedDefaultAccountId)
            assertTrue(saved.filterUnbooked)
            assertTrue(saved.filterUnlinkedAccounts)
            assertTrue(saved.filterUnselected)
            assertFalse(saved.filterOnlyExpenseAndIncome)
            assertEquals(format, saved.selectedFormatId)

            val encoded = darkMineSavedStateToSaveable(saved)
            val decoded = darkMineSavedStateFromSaveable(encoded)
            assertEquals(saved, decoded)
            assertEquals(saved, darkMineSavedStateFromSaveable(darkMineSavedStateToSaveable(decoded)))

            val restoredController = DarkMineController(gateway)
            restoredController.applySavedState(decoded)
            assertEquals(decoded.step, restoredController.step)
            assertEquals(decoded.activeSessionInputRef, restoredController.activeSessionInputRef)
            assertEquals(decoded.activeSessionFormatId, restoredController.activeSessionFormatId)
            assertEquals(decoded.unlinkedDefaultAccountId, restoredController.unlinkedDefaultAccountId)
            assertEquals(decoded.filterUnbooked, restoredController.filterUnbooked)
            assertEquals(decoded.filterUnlinkedAccounts, restoredController.filterUnlinkedAccounts)
            assertEquals(decoded.filterUnselected, restoredController.filterUnselected)
            assertEquals(decoded.filterOnlyExpenseAndIncome, restoredController.filterOnlyExpenseAndIncome)
            assertEquals(decoded.selectedFormatId, restoredController.selectedFormatId)

            // Malformed/empty lists fall back safely instead of throwing.
            assertEquals(DarkMineSavedState(), darkMineSavedStateFromSaveable(emptyList()))
        }

    @Test
    fun restoreAfterRecreationRehydratesSessionDraftsAndSelectionFromGatewayPorts() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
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
            val gateway = FakeDarkImportGateway()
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
            val gateway = FakeDarkImportGateway()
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
            val dynamicGateway = FakeDarkImportGateway()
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
            val gateway = FakeDarkImportGateway()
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
            val gateway = FakeDarkImportGateway()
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
    fun batchActionsReturnAppliedIdsAndDraftSaveFailureKeepsDirtyStateForRetry() =
        runBlocking {
            val firstId = ImportCandidateId("cand-batch-assign-1")
            val secondId = ImportCandidateId("cand-batch-assign-2")
            val accounts = listOf(DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, currencyPrecision = 2))
            val first =
                item(
                    candidateId = firstId,
                    reviewRow = row(candidateId = firstId),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId),
                )
            val second =
                item(
                    candidateId = secondId,
                    reviewRow = row(candidateId = secondId),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId),
                )
            val gateway = FakeDarkImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = accounts, unlinkedRowCount = 0)
            gateway.pendingResult =
                DarkImportPendingPageResult.Loaded(
                    items = listOf(first, second),
                    accounts = accounts,
                    expenseCategories = listOf(DarkImportCategoryOption(categoryId, "餐饮")),
                    incomeCategories = emptyList(),
                    nextAfterCandidateId = null,
                )
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            controller.toggleFilterUnlinkedAccounts()
            val appliedIds = controller.batchSelectPreviewAccount(accountId)
            assertEquals(setOf(firstId, secondId), appliedIds)
            controller.persistDecisionDrafts(appliedIds)
            assertEquals(setOf(firstId, secondId), gateway.savedDraftCalls.map { it.first }.toSet())

            gateway.saveDecisionDraftResult = false
            controller.selectPreviewCategory(firstId, CategoryId("category-other"))
            assertTrue(firstId in controller.draftDirtyCandidateIds)
            assertFalse(controller.persistDecisionDraft(firstId))
            assertTrue(firstId in controller.draftDirtyCandidateIds)
            assertTrue(controller.previewNotice?.contains("失败") == true)
            gateway.saveDecisionDraftResult = true
            assertTrue(controller.flushPendingDecisionDrafts())
            assertTrue(controller.draftDirtyCandidateIds.isEmpty())
            assertTrue(gateway.savedDraftCalls.last().first == firstId)

            // "仅未勾选" select-all reports the changed candidates and the target value.
            val selectGateway = FakeDarkImportGateway()
            val selectItem =
                item(
                    candidateId = firstId,
                    reviewRow = row(candidateId = firstId, sessionDefaultSelected = false),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = accountId),
                )
            selectGateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = accounts, unlinkedRowCount = 0)
            selectGateway.pendingResult = pendingPage(listOf(selectItem))
            val selectController = DarkMineController(selectGateway)
            selectController.beginImportSession(sessionInputRef, format.value)
            selectController.toggleFilterUnselected()
            val change = selectController.selectAllPreview(true)
            assertEquals(DarkPreviewSelectionChange(setOf(firstId), true), change)
            val clearChange = selectController.selectAllPreview(false)
            assertEquals(DarkPreviewSelectionChange(setOf(firstId), false), clearChange)
        }

    @Test
    fun restoreKeepsPreviewLockedUntilDoneAndDropsStaleRestoreOnBack() =
        runBlocking {
            val accounts = listOf(DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, currencyPrecision = 2))
            val pendingItem =
                item(
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = accountId),
                )
            val gateway = FakeDarkImportGateway()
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
            val gateway = FakeDarkImportGateway()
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
    fun unknownRequestsAndBatchUnknownItemSurviveSaveableRoundTripAndBlockRedispatch() =
        runBlocking {
            val savedRequest =
                ImportCandidateConfirmRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-unknown-restore")),
                    candidateId = candidateId,
                    expectedContentHash = "sha256:candidate-1",
                    explicitConfirmedAt = "2026-12-17T08:00:00Z",
                    decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(categoryId, accountId),
                    routeSequence = null,
                    displayNote = "楼下便利店 | 矿泉水",
                )
            val routeRequestId = ImportRequestId("route-restore")
            val pendingItem = item()
            val gateway = FakeDarkImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(pendingItem)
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

            val snapshot = controller.snapshotForSave()
            val decoded = darkMineSavedStateFromSaveable(darkMineSavedStateToSaveable(snapshot))
            assertEquals(savedRequest, decoded.unknownRequests[candidateId])
            assertEquals(routeRequestId, decoded.unknownRouteRequests[candidateId])

            val restoredController =
                DarkMineController(gateway).apply {
                    applySavedState(decoded)
                }
            restoredController.startOrRestore()
            assertEquals(savedRequest, restoredController.unknownRequests[candidateId])
            restoredController.confirmCandidate(pendingItem)
            // Protection preserved: the replay still uses the original request id, no fresh call.
            assertEquals(1, gateway.confirmCalls.size)
            assertEquals(savedRequest, restoredController.unknownRequests[candidateId])
            assertEquals(routeRequestId, restoredController.unknownRouteRequests[candidateId])

            val batchItem =
                ImportBatchItem(
                    candidateId = candidateId,
                    requestId = ImportRequestId("req-batch-restore"),
                    route =
                        ImportBatchRouteSnapshot(
                            sequence = 2,
                            kind = ImportRouteKind.ORDINARY_EXPENSE,
                            categoryId = categoryId,
                            fundingAccountId = accountId,
                            fromAccountId = null,
                            toAccountId = null,
                            reviewFlags = "flag",
                        ),
                    draft =
                        ImportDecisionDraft(
                            categoryId = categoryId,
                            fundingAccountId = accountId,
                            confirmedAtText = "2026-12-17T04:00:00Z",
                        ),
                    expectedContentHash = "sha256:candidate-1",
                    rowPresentAtAuthorization = true,
                    routeRequestId = ImportRequestId("route-batch"),
                    mixedTargetPrecision = 2,
                )
            val batchState =
                DarkMineSavedState(
                    step = DarkMineStep.ENTRY,
                    batchUnknownItem = batchItem,
                    batchConfirmedAt = "2026-12-17T04:00:00Z",
                )
            val decodedBatch = darkMineSavedStateFromSaveable(darkMineSavedStateToSaveable(batchState))
            assertEquals(batchItem, decodedBatch.batchUnknownItem)
            assertEquals("2026-12-17T04:00:00Z", decodedBatch.batchConfirmedAt)

            val batchGateway = FakeDarkImportGateway()
            batchGateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            batchGateway.recheckBatchResult =
                DarkImportUnknownCheckResult.Confirmed(receipt("receipt-batch-restored"))
            val batchController =
                DarkMineController(batchGateway).apply {
                    applySavedState(
                        DarkMineSavedState(
                            step = DarkMineStep.ENTRY,
                            activeSessionInputRef = sessionInputRef,
                            activeSessionFormatId = format.value,
                            batchUnknownItem = batchItem,
                            batchConfirmedAt = "2026-12-17T04:00:00Z",
                        ),
                    )
                }
            assertFalse(batchController.batchRunning)
            assertEquals(batchItem, batchController.batchUnknownItem)
            batchController.confirmBatch()
            assertTrue(batchGateway.confirmBatchCalls.isEmpty())
            batchController.recheckUnknownBatchItem()
            assertEquals(batchItem, batchGateway.recheckBatchCalls.single().first)
            assertEquals("2026-12-17T04:00:00Z", batchGateway.recheckBatchCalls.single().second)
            assertNull(batchController.batchUnknownItem)
        }

    @Test
    fun shareImportConsumesWithoutSafHandlesMissingDuplicateAndRelease() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(emptyList())
            val file = pickedFile()
            gateway.sharedImportFiles["delivery-1"] = file
            gateway.intakeResult =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
                    sessionInputRef = sessionInputRef,
                )
            val controller = DarkMineController(gateway)
            controller.load()

            controller.acceptShareDelivery("delivery-1")
            assertTrue(controller.hasPendingShareDelivery)
            assertTrue(controller.consumeShareImport(format))
            assertEquals(listOf("delivery-1"), gateway.takenShareDeliveryIds)
            assertTrue(gateway.launchedFormats.isEmpty())
            assertEquals(1, gateway.intakeCalls.size)
            assertEquals(format, gateway.intakeCalls.single().first)
            assertFalse(controller.hasPendingShareDelivery)

            // Duplicate delivery: the one-shot source is gone, so the user is asked to re-share.
            controller.acceptShareDelivery("delivery-1")
            assertFalse(controller.consumeShareImport(format))
            assertEquals(DARK_IMPORT_SHARE_UNAVAILABLE_MESSAGE, controller.importMessage)
            assertEquals(1, gateway.intakeCalls.size)

            controller.acceptShareDelivery("delivery-abandoned")
            controller.releasePendingShareDelivery()
            assertTrue("delivery-abandoned" in gateway.releasedShareDeliveryIds)
            assertFalse(controller.hasPendingShareDelivery)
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
            val gateway = FakeDarkImportGateway()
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

    @Test
    fun malformedSavedStateKeepsOnlyExpenseAndIncomeOn() {
        val decoded =
            darkMineSavedStateFromSaveable(
                listOf("ENTRY", "", "", "", "false", "false", "false", "not-a-boolean", ""),
            )
        assertTrue(decoded.filterOnlyExpenseAndIncome)
        val explicitOff =
            darkMineSavedStateFromSaveable(
                listOf("ENTRY", "", "", "", "false", "false", "false", "false", ""),
            )
        assertFalse(explicitOff.filterOnlyExpenseAndIncome)
    }

    @Test
    fun doubleTapSingleConfirmDuringSuspendedDraftFlushDispatchesOnce(): Unit =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            gateway.pendingResult = pendingPage(item())
            gateway.saveDraftStarted = CompletableDeferred()
            gateway.saveDraftGate = CompletableDeferred()
            val controller = DarkMineController(gateway)
            controller.load()
            controller.selectCategory(candidateId, CategoryId("category-other"))

            val first = async { controller.confirmCandidate(controller.pendingItems.single()) }
            gateway.saveDraftStarted!!.await()
            assertTrue(candidateId in controller.confirmBusyIds)
            controller.confirmCandidate(controller.pendingItems.single())
            assertTrue(gateway.confirmCalls.isEmpty())

            gateway.saveDraftGate!!.complete(Unit)
            first.await()
            assertEquals(1, gateway.confirmCalls.size)
            assertTrue(controller.confirmBusyIds.isEmpty())
        }

    @Test
    fun doubleTapBatchConfirmDuringSuspendedDraftFlushDispatchesOnce(): Unit =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            gateway.pendingResult = pendingPage(item())
            gateway.batchResult =
                DarkImportBatchResult.Completed(
                    results = emptyList(),
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-17T04:00:00Z",
                )
            gateway.saveDraftStarted = CompletableDeferred()
            gateway.saveDraftGate = CompletableDeferred()
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            assertEquals(setOf(candidateId), controller.selectedCandidateIds)
            controller.selectPreviewCategory(candidateId, CategoryId("category-other"))

            val first = async { controller.confirmBatch() }
            gateway.saveDraftStarted!!.await()
            assertTrue(controller.batchRunning)
            controller.confirmBatch()
            assertTrue(gateway.confirmBatchCalls.isEmpty())

            gateway.saveDraftGate!!.complete(Unit)
            first.await()
            assertEquals(1, gateway.confirmBatchCalls.size)
            assertFalse(controller.batchRunning)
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
            val gateway = FakeDarkImportGateway()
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
    fun batchUnknownItemBlocksSingleActionsAndSurvivesNewIntake(): Unit =
        runBlocking {
            val pendingItem = item()
            val gateway = FakeDarkImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(pendingItem)
            gateway.intakeResult =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
                    sessionInputRef = "session-handle-2",
                )
            val batchUnknown =
                ImportBatchItem(
                    candidateId = candidateId,
                    requestId = ImportRequestId("req-batch-unknown-block"),
                    draft = ImportDecisionDraft(categoryId = categoryId, fundingAccountId = accountId),
                    expectedContentHash = pendingItem.row.contentHash,
                    rowPresentAtAuthorization = true,
                )
            val controller = DarkMineController(gateway)
            controller.applySavedState(
                DarkMineSavedState(
                    batchUnknownItem = batchUnknown,
                    batchConfirmedAt = "2026-12-17T04:00:00Z",
                ),
            )
            controller.load()
            assertTrue(controller.hasUnknownFor(candidateId))

            controller.confirmCandidate(pendingItem)
            assertTrue(gateway.confirmCalls.isEmpty())
            controller.ignoreCandidate(pendingItem)
            assertTrue(gateway.ignoreCalls.isEmpty())
            controller.confirmAllReadyPending()
            assertTrue(gateway.confirmCalls.isEmpty())

            controller.handlePickResult(ImportFilePickResult.Picked(pickedFile()))
            assertEquals(1, gateway.intakeCalls.size)
            assertEquals(batchUnknown, controller.batchUnknownItem)
            assertTrue(controller.hasUnknownFor(candidateId))
        }

    @Test
    fun batchRoutePreAppendUnknownPhasePersistsThroughSaveable() {
        val item =
            ImportBatchItem(
                candidateId = candidateId,
                requestId = ImportRequestId("req-route-phase"),
                draft = ImportDecisionDraft(categoryId = categoryId, fundingAccountId = accountId),
                expectedContentHash = "sha256:candidate-1",
                rowPresentAtAuthorization = true,
                routeRequestId = ImportRequestId("route-phase"),
                unknownPhase = ImportBatchUnknownPhase.ROUTE_PRE_APPEND,
            )
        val state =
            DarkMineSavedState(
                batchUnknownItem = item,
                batchConfirmedAt = "2026-12-17T04:00:00Z",
            )
        val decoded = darkMineSavedStateFromSaveable(darkMineSavedStateToSaveable(state))
        assertEquals(ImportBatchUnknownPhase.ROUTE_PRE_APPEND, decoded.batchUnknownItem?.unknownPhase)
        assertEquals(item, decoded.batchUnknownItem)

        val formal =
            item.copy(
                candidateId = ImportCandidateId("candidate-formal"),
                unknownPhase = ImportBatchUnknownPhase.FORMAL_CONFIRM,
            )
        val decodedFormal =
            darkMineSavedStateFromSaveable(
                darkMineSavedStateToSaveable(DarkMineSavedState(batchUnknownItem = formal)),
            )
        assertEquals(ImportBatchUnknownPhase.FORMAL_CONFIRM, decodedFormal.batchUnknownItem?.unknownPhase)
        assertEquals(formal, decodedFormal.batchUnknownItem)
    }

    @Test
    fun staleSelectAllDoesNotOverwriteANewerUncheck(): Unit =
        runBlocking {
            val firstId = ImportCandidateId("candidate-select-a")
            val secondId = ImportCandidateId("candidate-select-b")
            val firstItem =
                item(
                    candidateId = firstId,
                    reviewRow = row(candidateId = firstId, sessionDefaultSelected = false),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = accountId),
                )
            val secondItem =
                item(
                    candidateId = secondId,
                    reviewRow = row(candidateId = secondId, sessionDefaultSelected = false),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = accountId),
                )
            val gateway = FakeDarkImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(listOf(firstItem, secondItem))
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            gateway.saveSelectionStarted = CompletableDeferred()
            gateway.saveSelectionGate = CompletableDeferred()
            gateway.saveSelectionGateCandidate = firstId

            val change = controller.selectAllPreview(true)
            assertEquals(setOf(firstId, secondId), change.candidateIds)
            val bulk = launch { controller.persistSelectionOverrides(change.candidateIds, change.selected) }
            gateway.saveSelectionStarted!!.await()

            controller.togglePreviewSelection(secondId)
            assertFalse(secondId in controller.selectedCandidateIds)
            val single = launch { controller.persistSelectionOverride(secondId) }

            gateway.saveSelectionGate!!.complete(Unit)
            bulk.join()
            single.join()

            assertFalse(gateway.savedSelectionCalls.any { it.first == secondId && it.second })
            assertEquals(false, gateway.savedSelectionCalls.last { it.first == secondId }.second)
        }

    @Test
    fun backDuringSuspendedAccountLinkRestoreClearsLoadingAndBusy(): Unit =
        runBlocking {
            val accounts = listOf(DarkImportAccountOption(accountId, "现金", AccountKind.ASSET, currencyPrecision = 2))
            val gateway = FakeDarkImportGateway()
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
    fun shareReplacementReleasesOldDeliveryAndDoubleTapNeverFallsBackToSaf(): Unit =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(emptyList())
            gateway.intakeResult =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
                    sessionInputRef = sessionInputRef,
                )
            gateway.sharedImportFiles["delivery-1"] = pickedFile()
            gateway.takeShareStarted = CompletableDeferred()
            gateway.takeShareGate = CompletableDeferred()
            val controller = DarkMineController(gateway)
            controller.load()

            controller.acceptShareDelivery("delivery-old")
            controller.acceptShareDelivery("delivery-1")
            assertEquals(listOf("delivery-old"), gateway.releasedShareDeliveryIds)
            assertTrue(controller.beginShareImportConsumption())
            assertTrue(controller.importing)
            val first = async { controller.consumeShareImport(format) }
            gateway.takeShareStarted!!.await()
            assertTrue(controller.isImportWorkBusy)
            assertFalse(controller.consumeShareImport(format))
            assertTrue(gateway.launchedFormats.isEmpty())

            gateway.takeShareGate!!.complete(Unit)
            assertTrue(first.await())
            assertEquals(listOf("delivery-1"), gateway.takenShareDeliveryIds)
            assertTrue(gateway.launchedFormats.isEmpty())
            assertFalse(controller.hasPendingShareDelivery)

            // A missing delivery on the share path never implicitly starts SAF.
            val missing = DarkMineController(gateway)
            assertFalse(missing.consumeShareImport(format))
            assertTrue(gateway.launchedFormats.isEmpty())
        }

    @Test
    fun draftFlushFailureBlocksLeaveSwitchIntakeAndConfirmWithRetryableMessage(): Unit =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(item())
            gateway.intakeResult =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
                    sessionInputRef = "session-handle-2",
                )
            gateway.saveDecisionDraftResult = false
            val controller = DarkMineController(gateway)
            controller.load()
            controller.beginImportSession(sessionInputRef, format.value)
            controller.selectPreviewCategory(candidateId, CategoryId("category-other"))
            assertTrue(candidateId in controller.draftDirtyCandidateIds)

            controller.confirmCandidate(controller.pendingItems.single())
            assertTrue(gateway.confirmCalls.isEmpty())
            assertTrue(candidateId in controller.draftDirtyCandidateIds)
            assertTrue(controller.itemMessages[candidateId]?.contains("暂存修改保存失败") == true)

            controller.confirmBatch()
            assertTrue(gateway.confirmBatchCalls.isEmpty())
            assertTrue(controller.batchMessage?.contains("暂存修改保存失败") == true)

            controller.beginImportSession("session-other", format.value)
            assertEquals(sessionInputRef, controller.activeSessionInputRef)
            assertTrue(candidateId in controller.draftDirtyCandidateIds)
            assertTrue(controller.previewNotice?.contains("暂存修改保存失败") == true)

            controller.handlePickResult(ImportFilePickResult.Picked(pickedFile()))
            assertEquals(1, gateway.intakeCalls.size)
            assertEquals(sessionInputRef, controller.activeSessionInputRef)
            assertTrue(candidateId in controller.draftDirtyCandidateIds)
            assertTrue(controller.importMessage?.contains("暂存修改保存失败") == true)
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
    fun batchConfirmFlushRejectsConcurrentSelectionAndEditMutation(): Unit =
        runBlocking {
            val firstId = ImportCandidateId("cand-freeze-a")
            val secondId = ImportCandidateId("cand-freeze-b")
            val firstItem =
                item(
                    candidateId = firstId,
                    reviewRow = row(candidateId = firstId),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = accountId),
                )
            val secondItem =
                item(
                    candidateId = secondId,
                    reviewRow = row(candidateId = secondId),
                    defaultDecision = DarkImportConfirmDecision(categoryId = categoryId, fundingAccountId = accountId),
                )
            val gateway = FakeDarkImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(listOf(firstItem, secondItem))
            gateway.batchResult =
                DarkImportBatchResult.Completed(
                    results = emptyList(),
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-17T04:00:00Z",
                )
            gateway.saveDraftStarted = CompletableDeferred()
            gateway.saveDraftGate = CompletableDeferred()
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            assertEquals(setOf(firstId, secondId), controller.selectedCandidateIds)
            controller.selectPreviewCategory(firstId, CategoryId("category-other"))

            val job = launch { controller.confirmBatch() }
            gateway.saveDraftStarted!!.await()
            assertTrue(controller.batchRunning)
            // Mutations attempted mid-flush must be rejected and must not expand the snapshot.
            controller.togglePreviewSelection(secondId)
            assertTrue(secondId in controller.selectedCandidateIds)
            controller.selectPreviewCategory(firstId, CategoryId("category-third"))
            assertEquals(CategoryId("category-other"), controller.decisionFor(firstId).categoryId)
            assertTrue(controller.selectAllPreview(false).candidateIds.isEmpty())
            controller.updatePreviewAssetLegAmount(firstId, "9.99")
            assertEquals("", controller.decisionFor(firstId).assetLegAmountText)

            gateway.saveDraftGate!!.complete(Unit)
            job.join()
            assertEquals(listOf(setOf(firstId, secondId)), gateway.confirmBatchCalls)
            assertFalse(controller.batchRunning)
        }

    @Test
    fun unknownCommitIsHoistedOutOfMineAndStillBlocksFreshConfirmAfterReturning() =
        runBlocking {
            val pendingItem = item()
            val gateway = FakeDarkImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(pendingItem)
            val savedRequest =
                ImportCandidateConfirmRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-unknown-entry")),
                    candidateId = candidateId,
                    expectedContentHash = pendingItem.row.contentHash,
                    explicitConfirmedAt = "2026-12-17T08:00:00Z",
                    decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(categoryId, accountId),
                )
            val routeRequestId = ImportRequestId("route-unknown-hoisted")
            gateway.confirmResults +=
                DarkImportConfirmResult.UnknownCommit(
                    savedRequest = savedRequest,
                    message = DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE,
                    routeRequestId = routeRequestId,
                    routePreAppendUnknown = true,
                )
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            controller.confirmCandidate(controller.pendingItems.single())
            assertTrue(controller.hasUnknownCommitState)

            assertTrue(controller.goBackStep())
            assertEquals(DarkMineStep.ENTRY, controller.step)
            // M-04: Unknown state is hoisted to the shell instead of trapping the user in Mine,
            // including ROUTE_PRE_APPEND which always stays StillUnknown.
            assertTrue(controller.canLeaveMine)
            assertNull(controller.leaveBlockMessage())
            val hoisted = darkMineUnknownStateFromSaveable(darkMineUnknownStateToSaveable(controller.currentUnknownState()))
            assertEquals(savedRequest, hoisted.unknownRequests[candidateId])
            assertEquals(routeRequestId, hoisted.unknownRouteRequests[candidateId])
            var backRequested = false
            dispatchDarkMineSystemBack(
                controller,
                DarkReadableExportController(null),
                onBack = { backRequested = true },
            )
            assertTrue(backRequested)

            // Returning to Mine with the hoisted Unknown state restores protection: the candidate
            // can never be freshly confirmed with a new requestId.
            val returnedGateway = FakeDarkImportGateway()
            returnedGateway.pendingResult = pendingPage(pendingItem)
            val returnedController =
                DarkMineController(returnedGateway).apply {
                    applyHoistedUnknownState(hoisted)
                }
            returnedController.load()
            assertTrue(returnedController.hasUnknownFor(candidateId))
            returnedController.confirmCandidate(returnedController.pendingItems.single())
            assertEquals(0, returnedGateway.confirmCalls.size)
            assertEquals(savedRequest, returnedController.unknownRequests[candidateId])
            assertEquals(routeRequestId, returnedController.unknownRouteRequests[candidateId])
            assertTrue(returnedController.canLeaveMine)
            assertNull(returnedController.leaveBlockMessage())

            // ROUTE_PRE_APPEND remains StillUnknown on recheck but never traps the user.
            returnedController.recheckAllUnknown()
            assertTrue(returnedController.hasUnknownCommitState)
            assertTrue(returnedController.canLeaveMine)
        }

    @Test
    fun hoistedBatchUnknownSurvivesAndBlocksFreshDispatchOnReturn() =
        runBlocking {
            val batchItem =
                ImportBatchItem(
                    candidateId = candidateId,
                    requestId = ImportRequestId("req-batch-hoisted"),
                    draft = ImportDecisionDraft(categoryId = categoryId, fundingAccountId = accountId),
                    expectedContentHash = "sha256:candidate-1",
                    rowPresentAtAuthorization = true,
                )
            val encoded =
                darkMineUnknownStateToSaveable(
                    DarkMineUnknownState(
                        batchUnknownItem = batchItem,
                        batchConfirmedAt = "2026-12-17T04:00:00Z",
                    ),
                )
            val decoded = darkMineUnknownStateFromSaveable(encoded)
            assertEquals(batchItem, decoded.batchUnknownItem)
            assertEquals("2026-12-17T04:00:00Z", decoded.batchConfirmedAt)

            val pendingItem = item()
            val gateway = FakeDarkImportGateway()
            gateway.pendingResult = pendingPage(pendingItem)
            val controller =
                DarkMineController(gateway).apply {
                    applyHoistedUnknownState(decoded)
                    applySavedState(
                        DarkMineSavedState(
                            activeSessionInputRef = sessionInputRef,
                            activeSessionFormatId = format.value,
                        ),
                    )
                }
            controller.load()
            assertTrue(controller.hasUnknownFor(candidateId))
            controller.confirmCandidate(controller.pendingItems.single())
            assertTrue(gateway.confirmCalls.isEmpty())
            controller.confirmBatch()
            assertTrue(gateway.confirmBatchCalls.isEmpty())
            assertTrue(controller.canLeaveMine)
            assertNull(controller.leaveBlockMessage())
        }

    @Test
    fun resolvedCandidateUnknownIsNotResurrectedByReappliedHoistedStateDuringPendingRestore() =
        runBlocking {
            val pendingItem = item()
            val unresolvedId = ImportCandidateId("candidate-unresolved")
            val gateway = FakeDarkImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(pendingItem)
            val savedRequest =
                ImportCandidateConfirmRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-hoisted-resolved")),
                    candidateId = candidateId,
                    expectedContentHash = pendingItem.row.contentHash,
                    explicitConfirmedAt = "2026-12-17T08:00:00Z",
                    decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(categoryId, accountId),
                )
            val unresolvedRequest =
                ImportCandidateConfirmRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-hoisted-still-unknown")),
                    candidateId = unresolvedId,
                    expectedContentHash = "sha256:$unresolvedId",
                    explicitConfirmedAt = "2026-12-17T08:05:00Z",
                    decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(categoryId, accountId),
                )
            val hoisted =
                DarkMineUnknownState(
                    unknownRequests =
                        linkedMapOf(
                            candidateId to savedRequest,
                            unresolvedId to unresolvedRequest,
                        ),
                )
            gateway.confirmResults += acceptedResult("receipt-resolved-during-restore")
            gateway.confirmResults +=
                DarkImportConfirmResult.UnknownCommit(
                    savedRequest = unresolvedRequest,
                    message = "仍未确认入账状态",
                )
            gateway.accountLinksStarted = CompletableDeferred()
            gateway.accountLinksGate = CompletableDeferred()
            val controller =
                DarkMineController(gateway).apply {
                    applyHoistedUnknownState(hoisted)
                    applySavedState(
                        DarkMineSavedState(
                            activeSessionInputRef = sessionInputRef,
                            activeSessionFormatId = format.value,
                        ),
                    )
                }
            val restoreJob = launch { controller.startOrRestore() }
            gateway.accountLinksStarted!!.await()
            assertTrue(controller.isImportWorkBusy)

            // While the pending restore is suspended, recheck genuinely resolves candidateId and
            // leaves the other hoisted candidate genuinely Unknown.
            controller.recheckAllUnknown()
            assertFalse(controller.hasUnknownFor(candidateId))
            assertTrue(controller.hasUnknownFor(unresolvedId))
            assertEquals(2, gateway.confirmCalls.size)
            assertSame(savedRequest, gateway.confirmCalls.first().existingRequest)
            assertSame(unresolvedRequest, gateway.confirmCalls.last().existingRequest)

            gateway.accountLinksGate!!.complete(Unit)
            restoreJob.join()

            // The composable reapplies its captured initial hoisted state in the finally block;
            // the resolved candidate must stay gone while the genuinely unresolved one survives.
            controller.applyHoistedUnknownState(
                DarkMineUnknownState(
                    unknownRequests = hoisted.unknownRequests,
                    unknownRouteRequests = mapOf(candidateId to ImportRequestId("route-stale-resolved")),
                ),
            )
            assertFalse(candidateId in controller.unknownRequests)
            assertFalse(candidateId in controller.unknownRouteRequests)
            assertFalse(controller.hasUnknownFor(candidateId))
            assertEquals(unresolvedRequest, controller.unknownRequests[unresolvedId])
            assertTrue(controller.hasUnknownFor(unresolvedId))
            assertEquals(2, gateway.confirmCalls.size)

            // A genuinely new UnknownCommit for the resolved candidate is still recorded directly;
            // the tombstone only filters stale incoming copies.
            gateway.confirmResults +=
                DarkImportConfirmResult.UnknownCommit(
                    savedRequest = savedRequest,
                    message = "再次未确认入账状态",
                )
            controller.confirmCandidate(controller.pendingItems.single())
            assertEquals(savedRequest, controller.unknownRequests[candidateId])
            assertTrue(controller.hasUnknownFor(candidateId))
            assertEquals(3, gateway.confirmCalls.size)
        }

    @Test
    fun orphanBatchConfirmedAtDoesNotBlockLaterHoistedBatchUnknownAdoption() =
        runBlocking {
            val batchItem =
                ImportBatchItem(
                    candidateId = candidateId,
                    requestId = ImportRequestId("req-batch-after-orphan"),
                    draft = ImportDecisionDraft(categoryId = categoryId, fundingAccountId = accountId),
                    expectedContentHash = "sha256:candidate-1",
                    rowPresentAtAuthorization = true,
                )
            val pendingItem = item()
            val gateway = FakeDarkImportGateway()
            gateway.pendingResult = pendingPage(pendingItem)
            val controller =
                DarkMineController(gateway).apply {
                    applySavedState(
                        DarkMineSavedState(
                            activeSessionInputRef = sessionInputRef,
                            activeSessionFormatId = format.value,
                            batchConfirmedAt = "2026-12-17T04:00:00Z",
                        ),
                    )
                }
            // The legacy orphan timestamp is still restored when no batch Unknown item exists.
            assertNull(controller.batchUnknownItem)
            assertTrue(controller.batchResults.isEmpty())
            assertEquals("2026-12-17T04:00:00Z", controller.batchConfirmedAt)

            val hoistedConfirmedAt = "2026-12-18T05:00:00Z"
            controller.applyHoistedUnknownState(
                DarkMineUnknownState(
                    batchUnknownItem = batchItem,
                    batchConfirmedAt = hoistedConfirmedAt,
                ),
            )
            assertEquals(batchItem, controller.batchUnknownItem)
            assertEquals(hoistedConfirmedAt, controller.batchConfirmedAt)
            assertEquals(1, controller.batchResults.size)
            assertEquals(ImportBatchItemOutcome.Unknown, controller.batchResults.single().outcome)
            controller.load()
            assertTrue(controller.hasUnknownFor(candidateId))
            controller.confirmBatch()
            assertTrue(gateway.confirmBatchCalls.isEmpty())
        }

    @Test
    fun resolvedBatchUnknownStillResistsStaleHoistedReapplication() =
        runBlocking {
            val batchItem =
                ImportBatchItem(
                    candidateId = candidateId,
                    requestId = ImportRequestId("req-batch-resolved"),
                    draft = ImportDecisionDraft(categoryId = categoryId, fundingAccountId = accountId),
                    expectedContentHash = "sha256:candidate-1",
                    rowPresentAtAuthorization = true,
                )
            val gateway = FakeDarkImportGateway()
            gateway.recheckBatchResult = DarkImportUnknownCheckResult.Confirmed(receipt("receipt-batch-resolved"))
            val controller =
                DarkMineController(gateway).apply {
                    applySavedState(
                        DarkMineSavedState(
                            batchUnknownItem = batchItem,
                            batchConfirmedAt = "2026-12-17T04:00:00Z",
                        ),
                    )
                }
            controller.recheckUnknownBatchItem()
            assertNull(controller.batchUnknownItem)
            assertEquals(1, controller.batchResults.size)
            assertTrue(controller.batchResults.single().outcome is ImportBatchItemOutcome.Confirmed)

            controller.applyHoistedUnknownState(
                DarkMineUnknownState(
                    batchUnknownItem = batchItem,
                    batchConfirmedAt = "2026-12-18T05:00:00Z",
                ),
            )
            assertNull(controller.batchUnknownItem)
            assertEquals("2026-12-17T04:00:00Z", controller.batchConfirmedAt)
            assertEquals(1, controller.batchResults.size)
            assertTrue(controller.batchResults.single().outcome is ImportBatchItemOutcome.Confirmed)
            assertFalse(controller.hasUnknownFor(candidateId))
        }

    @Test
    fun completedBatchStateStillResistsStaleHoistedBatchUnknown() =
        runBlocking {
            val pendingItem = item()
            val gateway = FakeDarkImportGateway()
            gateway.pendingResult = pendingPage(pendingItem)
            val completedItem =
                ImportBatchItem(candidateId = candidateId, requestId = ImportRequestId("req-batch-completed"))
            gateway.batchResult =
                DarkImportBatchResult.Completed(
                    results =
                        listOf(
                            DarkImportBatchOutcome(
                                item = completedItem,
                                outcome = ImportBatchItemOutcome.Confirmed(receipt("receipt-batch-completed")),
                            ),
                        ),
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-19T04:00:00Z",
                )
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            controller.confirmBatch()
            assertNull(controller.batchUnknownItem)
            assertEquals("2026-12-19T04:00:00Z", controller.batchConfirmedAt)
            assertEquals(1, controller.batchResults.size)

            controller.applyHoistedUnknownState(
                DarkMineUnknownState(
                    batchUnknownItem =
                        ImportBatchItem(candidateId = candidateId, requestId = ImportRequestId("req-batch-stale-hoist")),
                    batchConfirmedAt = "2026-12-17T04:00:00Z",
                ),
            )
            assertNull(controller.batchUnknownItem)
            assertEquals("2026-12-19T04:00:00Z", controller.batchConfirmedAt)
            assertEquals(1, controller.batchResults.size)
            assertTrue(controller.batchResults.single().outcome is ImportBatchItemOutcome.Confirmed)
            assertFalse(controller.hasUnknownFor(candidateId))
        }

    @Test
    fun recheckAllUnknownWorksWhenCandidateIsAbsentFromCurrentPage() =
        runBlocking {
            val pendingItem = item()
            val gateway = FakeDarkImportGateway()
            gateway.pendingResult = pendingPage(pendingItem)
            val savedRequest =
                ImportCandidateConfirmRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-unknown-absent")),
                    candidateId = candidateId,
                    expectedContentHash = pendingItem.row.contentHash,
                    explicitConfirmedAt = "2026-12-17T08:00:00Z",
                    decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(categoryId, accountId),
                )
            gateway.confirmResults +=
                DarkImportConfirmResult.UnknownCommit(
                    savedRequest = savedRequest,
                    message = "提交结果未确认",
                )
            val controller = DarkMineController(gateway)
            controller.load()
            controller.confirmCandidate(pendingItem)
            assertEquals(1, gateway.confirmCalls.size)

            // The candidate drops off the current pending page (pagination / status change).
            gateway.pendingResult = pendingPage(emptyList())
            controller.loadPending()
            assertTrue(controller.pendingItems.isEmpty())
            assertTrue(controller.hasUnknownFor(candidateId))

            gateway.confirmResults += acceptedResult("receipt-recheck-absent")
            controller.recheckAllUnknown()
            assertEquals(2, gateway.confirmCalls.size)
            assertSame(savedRequest, gateway.confirmCalls.last().existingRequest)
            assertFalse(controller.hasUnknownCommitState)
        }

    @Test
    fun dirtyDraftAndSelectionMissingFromPendingFlushViaFallbackLookup() =
        runBlocking {
            val pendingItem = item()
            val gateway = FakeDarkImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(pendingItem)
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            controller.selectPreviewCategory(candidateId, CategoryId("category-other"))
            controller.togglePreviewSelection(candidateId)
            assertTrue(candidateId in controller.draftDirtyCandidateIds)
            assertTrue(controller.hasUnsavedSelectionChanges)

            // Refresh drops the candidate from the current pending list.
            gateway.pendingResult = pendingPage(emptyList())
            controller.loadPending()
            assertTrue(controller.pendingItems.isEmpty())

            // Without a fallback row the dirty state stays retryable.
            assertFalse(controller.flushPendingChanges())
            assertTrue(candidateId in controller.draftDirtyCandidateIds)
            assertTrue(controller.hasUnsavedSelectionChanges)

            // The independent lookup resolves the candidate so both saves can complete.
            gateway.flushLookup[candidateId] = pendingItem
            assertTrue(controller.flushPendingChanges())
            assertTrue(controller.draftDirtyCandidateIds.isEmpty())
            assertFalse(controller.hasUnsavedSelectionChanges)
            assertTrue(gateway.savedDraftCalls.any { it.first == candidateId })
            assertTrue(gateway.savedSelectionCalls.any { it.first == candidateId && !it.second })
        }

    @Test
    fun dirtyDraftSnapshotRestoresOnlyActuallyEditedFields() =
        runBlocking {
            val pendingItem = item()
            val gateway = FakeDarkImportGateway()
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

    @Test
    fun concurrentConfirmDuringSuspendedLeaveFlushBlocksLeaveAfterFlushReturns(): Unit =
        runBlocking {
            val pendingItem = item()
            val gateway = FakeDarkImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(pendingItem)
            gateway.saveDraftStarted = CompletableDeferred()
            gateway.saveDraftGate = CompletableDeferred()
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            controller.selectPreviewCategory(candidateId, CategoryId("category-other"))
            assertTrue(controller.beginLeave())
            val leaveJob = async { controller.flushPreparedLeave() }
            gateway.saveDraftStarted!!.await()
            assertTrue(controller.leavePending)

            // A concurrent confirm is rejected while leaving AND invalidates the pending leave.
            controller.confirmCandidate(pendingItem)
            assertTrue(gateway.confirmCalls.isEmpty())

            gateway.saveDraftGate!!.complete(Unit)
            assertFalse(leaveJob.await())
            assertFalse(controller.leavePending)
            assertTrue(gateway.confirmCalls.isEmpty())
        }

    @Test
    fun unknownReturnedAfterSessionChangeIsNeverDiscarded(): Unit =
        runBlocking {
            val pendingItem = item()
            val gateway = FakeDarkImportGateway()
            gateway.pendingResult = pendingPage(pendingItem)
            gateway.confirmStarted = CompletableDeferred()
            gateway.confirmGate = CompletableDeferred()
            val savedRequest =
                ImportCandidateConfirmRequest(
                    identity = ImportRequestIdentity(ledgerId, ImportRequestId("req-session-race")),
                    candidateId = candidateId,
                    expectedContentHash = pendingItem.row.contentHash,
                    explicitConfirmedAt = "2026-12-17T08:00:00Z",
                    decisionFields = ImportConfirmDecisionFields.OrdinaryFlow(categoryId, accountId),
                )
            gateway.confirmResults +=
                DarkImportConfirmResult.UnknownCommit(
                    savedRequest = savedRequest,
                    message = "提交结果未确认",
                )
            val controller = DarkMineController(gateway)
            controller.load()
            val job = async { controller.confirmCandidate(pendingItem) }
            gateway.confirmStarted!!.await()
            // Simulate the active session changing while the formal confirm was suspended.
            controller.applySavedState(
                DarkMineSavedState(
                    activeSessionInputRef = "session-other",
                    activeSessionFormatId = format.value,
                ),
            )
            gateway.confirmGate!!.complete(Unit)
            job.await()
            assertEquals(1, gateway.confirmCalls.size)
            assertSame(savedRequest, controller.unknownRequests[candidateId])
            assertNull(controller.leaveBlockMessage())
        }

    @Test
    fun dirtyDraftMissingFromRefreshedPendingStaysDirtyAndSurvivesSaver(): Unit =
        runBlocking {
            val pendingItem = item()
            val gateway = FakeDarkImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(pendingItem)
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            controller.selectPreviewCategory(candidateId, CategoryId("category-other"))
            assertTrue(candidateId in controller.draftDirtyCandidateIds)

            val saved = controller.snapshotForSave()
            val decoded = darkMineSavedStateFromSaveable(darkMineSavedStateToSaveable(saved))
            val dirtySnapshot = decoded.dirtyDrafts[candidateId]
            assertEquals(1L, dirtySnapshot?.editVersion)
            assertEquals(CategoryId("category-other"), dirtySnapshot?.decision?.categoryId)

            val restored = DarkMineController(gateway).apply { applySavedState(decoded) }
            restored.startOrRestore()
            assertTrue(candidateId in restored.draftDirtyCandidateIds)
            assertEquals(CategoryId("category-other"), restored.decisionFor(candidateId).categoryId)

            // A pagination refresh no longer carries the row: flush must fail and keep dirty state.
            gateway.pendingResult = pendingPage(emptyList())
            restored.loadPending()
            assertFalse(restored.flushPendingDecisionDrafts())
            assertTrue(candidateId in restored.draftDirtyCandidateIds)
            assertTrue(restored.previewNotice?.contains("暂存修改保存失败") == true)
            assertEquals(CategoryId("category-other"), restored.decisionFor(candidateId).categoryId)
        }

    @Test
    fun dirtySelectionSurvivesSaverAndBlocksSwitchUntilFlushed(): Unit =
        runBlocking {
            val pendingItem = item()
            val gateway = FakeDarkImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(pendingItem)
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)
            controller.togglePreviewSelection(candidateId)
            assertFalse(candidateId in controller.selectedCandidateIds)
            assertTrue(controller.hasUnsavedSelectionChanges)
            assertTrue(controller.hasUnsavedDraftChanges)

            val decoded = darkMineSavedStateFromSaveable(darkMineSavedStateToSaveable(controller.snapshotForSave()))
            assertEquals(false, decoded.localSelectionOverrides[candidateId]?.selected)
            assertEquals(true, decoded.localSelectionOverrides[candidateId]?.dirty)

            val restored = DarkMineController(gateway).apply { applySavedState(decoded) }
            restored.startOrRestore()
            assertFalse(candidateId in restored.selectedCandidateIds)
            assertTrue(restored.hasUnsavedSelectionChanges)
            assertTrue(restored.hasUnsavedDraftChanges)

            gateway.saveSelectionOverrideResult = false
            restored.beginImportSession("session-other", format.value)
            assertEquals(sessionInputRef, restored.activeSessionInputRef)
            assertTrue(restored.hasUnsavedSelectionChanges)
            assertTrue(restored.previewNotice?.contains("勾选状态失败") == true)

            gateway.saveSelectionOverrideResult = true
            restored.beginImportSession("session-other", format.value)
            assertEquals("session-other", restored.activeSessionInputRef)
            assertTrue(gateway.savedSelectionCalls.any { it.first == candidateId && !it.second })
            assertFalse(restored.hasUnsavedSelectionChanges)
        }

    @Test
    fun shareDeliveryRetainedUntilTakeCompletesAndUnavailableNeverFallsBack(): Unit =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(emptyList())
            gateway.intakeResult =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
                    sessionInputRef = sessionInputRef,
                )
            gateway.sharedImportFiles["delivery-retained"] = pickedFile()
            gateway.takeShareStarted = CompletableDeferred()
            gateway.takeShareGate = CompletableDeferred()
            val controller = DarkMineController(gateway)
            controller.load()

            controller.acceptShareDelivery("delivery-retained")
            val job = async { controller.consumeShareImport(format) }
            gateway.takeShareStarted!!.await()
            assertTrue(controller.hasPendingShareDelivery)
            assertEquals("delivery-retained", controller.pendingShareIdForUi)
            gateway.takeShareGate!!.complete(Unit)
            assertTrue(job.await())
            assertFalse(controller.hasPendingShareDelivery)

            // Restored delivery whose retained source is gone shows re-share copy and never SAF.
            gateway.takeShareGate = null
            gateway.takeShareStarted = null
            controller.acceptShareDelivery("delivery-gone")
            assertFalse(controller.consumeShareImport(format))
            assertEquals(DARK_IMPORT_SHARE_UNAVAILABLE_MESSAGE, controller.importMessage)
            assertFalse(controller.hasPendingShareDelivery)
            assertTrue(gateway.launchedFormats.isEmpty())
        }

    @Test
    fun incomingShareWhileCurrentShareIsClaimedNeverReleasesTheClaimedShare(): Unit =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(emptyList())
            gateway.intakeResult =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
                    sessionInputRef = sessionInputRef,
                )
            gateway.sharedImportFiles["delivery-A"] = pickedFile()
            gateway.takeShareStarted = CompletableDeferred()
            gateway.takeShareGate = CompletableDeferred()
            val controller = DarkMineController(gateway)
            controller.load()
            controller.acceptShareDelivery("delivery-A")
            assertTrue(controller.beginShareImportConsumption())
            val job = async { controller.consumeShareImport(format) }
            gateway.takeShareStarted!!.await()

            controller.acceptShareDelivery("delivery-B")
            assertFalse("delivery-A" in gateway.releasedShareDeliveryIds)
            assertEquals("delivery-A", controller.pendingShareIdForUi)

            gateway.takeShareGate!!.complete(Unit)
            assertTrue(job.await())
            assertFalse(controller.hasPendingShareDelivery)
            assertFalse("delivery-A" in gateway.releasedShareDeliveryIds)
        }

    private suspend fun controllerAfterPartialBatchLeavingEditableCandidate(): Triple<FakeDarkImportGateway, DarkMineController, ImportCandidateId> {
        val gateway = FakeDarkImportGateway()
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
            val gateway = FakeDarkImportGateway()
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

    @Test
    fun partialBatchPopulatesPreviewNoticeAndAdvancesCompletionVersion() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            val confirmedId = ImportCandidateId("candidate-partial-confirmed")
            val skippedId = ImportCandidateId("candidate-partial-skipped")
            gateway.pendingResult =
                pendingPage(
                    listOf(
                        item(candidateId = confirmedId, reviewRow = row(candidateId = confirmedId)),
                        item(candidateId = skippedId, reviewRow = row(candidateId = skippedId)),
                    ),
                )
            gateway.batchResult =
                DarkImportBatchResult.Completed(
                    results =
                        listOf(
                            DarkImportBatchOutcome(
                                item = ImportBatchItem(confirmedId, ImportRequestId("req-1")),
                                outcome = ImportBatchItemOutcome.Confirmed(receipt("receipt-partial-1")),
                            ),
                            DarkImportBatchOutcome(
                                item = ImportBatchItem(skippedId, ImportRequestId("req-2")),
                                outcome = ImportBatchItemOutcome.Skipped("IMPORT_BATCH_DECISION_INCOMPLETE"),
                            ),
                        ),
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-17T04:00:00Z",
                )
            val controller = DarkMineController(gateway)
            assertEquals(0L, controller.batchCompletionVersion)

            controller.beginImportSession(sessionInputRef, format.value)
            controller.confirmBatch()

            assertEquals(1L, controller.batchCompletionVersion)
            assertEquals("已入账 1 · 跳过 1 · 拒绝 0 · 未知 0", controller.previewNotice)
            assertEquals(skippedId, controller.pendingItems.single().candidateId)
            assertTrue(skippedId in controller.selectedCandidateIds)

            // The completion counter keeps advancing monotonically for a follow-up partial batch.
            gateway.batchResult =
                DarkImportBatchResult.Completed(
                    results =
                        listOf(
                            DarkImportBatchOutcome(
                                item = ImportBatchItem(skippedId, ImportRequestId("req-3")),
                                outcome = ImportBatchItemOutcome.Rejected("SPINE_IMPORT_REJECTED"),
                            ),
                        ),
                    remainingItems = emptyList(),
                    confirmedAt = "2026-12-17T04:01:00Z",
                )
            controller.confirmBatch()

            assertEquals(2L, controller.batchCompletionVersion)
            assertEquals("已入账 0 · 跳过 0 · 拒绝 1 · 未知 0", controller.previewNotice)

            // Initial composition/restore (previous == current) never auto-scrolls.
            assertFalse(
                darkPreviewShouldAutoScrollOnBatchCompletion(
                    previousVersion = 0,
                    currentVersion = 0,
                    hasBatchSummary = true,
                ),
            )
            assertTrue(
                darkPreviewShouldAutoScrollOnBatchCompletion(
                    previousVersion = 0,
                    currentVersion = 1,
                    hasBatchSummary = true,
                ),
            )
            assertFalse(
                darkPreviewShouldAutoScrollOnBatchCompletion(
                    previousVersion = 0,
                    currentVersion = 1,
                    hasBatchSummary = false,
                ),
            )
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
            val gateway = FakeDarkImportGateway()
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
    fun rejectedRecordLinesFilterAndShowDiagnosticCodesThenClearOnSessionReset() =
        runBlocking {
            val records =
                listOf(
                    ImportIntakeRecordSummary(
                        recordOrdinal = 1,
                        disposition = ImportIntakeRecordDisposition.INTAKE_ACCEPTED,
                    ),
                    ImportIntakeRecordSummary(
                        recordOrdinal = 2,
                        disposition = ImportIntakeRecordDisposition.PARSER_REJECTED,
                        diagnosticCode = "ALIPAY_ROW_UNRECOGNIZED",
                        diagnosticSeverity = "error",
                        diagnosticScope = "row",
                        diagnosticFieldRole = "amount",
                    ),
                    ImportIntakeRecordSummary(
                        recordOrdinal = 3,
                        disposition = ImportIntakeRecordDisposition.INTAKE_REJECTED,
                        diagnosticCode = "AMOUNT_MISSING",
                    ),
                )
            val result =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = records, newCandidateIds = emptyList()),
                    sessionInputRef = sessionInputRef,
                )
            val expectedLines =
                listOf(
                    "第 2 条：单行无法解析（诊断码 ALIPAY_ROW_UNRECOGNIZED）。",
                    "第 3 条：提交前校验未通过（诊断码 AMOUNT_MISSING）。",
                )
            assertEquals(expectedLines, darkImportRejectedRecordLines(result))

            val gateway = FakeDarkImportGateway()
            gateway.intakeResult = result
            gateway.pendingResult = pendingPage(emptyList())
            val controller = DarkMineController(gateway)
            controller.load()
            controller.beginPick(format)
            controller.handlePickResult(ImportFilePickResult.Picked(pickedFile()))

            assertEquals(expectedLines, controller.intakeRejectedLines)
            assertEquals(2, controller.intakeRejectedCount)
            assertTrue(controller.intakeSummaryLines.any { it.contains("格式未识别 1 条") })
            assertTrue(controller.intakeSummaryLines.any { it.contains("提交前校验未通过 1 条") })

            gateway.intakeResult =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
                    sessionInputRef = sessionInputRef,
                )
            controller.beginPick(format)
            controller.handlePickResult(ImportFilePickResult.Picked(pickedFile()))

            assertTrue(controller.intakeRejectedLines.isEmpty())
            assertEquals(0, controller.intakeRejectedCount)
        }

    @Test
    fun rejectedRecordLinesCapAtFiftyAndAddOverflowNote() {
        val records =
            (1..55).map { ordinal ->
                ImportIntakeRecordSummary(
                    recordOrdinal = ordinal,
                    disposition = ImportIntakeRecordDisposition.PARSER_REJECTED,
                    diagnosticCode = "ROW_BAD",
                )
            }
        val result =
            DarkImportIntakeResult.Intaken(
                outcome = ImportFileIntakeOutcome.Accepted(records = records, newCandidateIds = emptyList()),
                sessionInputRef = sessionInputRef,
            )

        val lines = darkImportRejectedRecordLines(result)
        val rejectedCount = darkImportRejectedRecordCount(result)

        assertEquals(51, lines.size)
        assertEquals(55, rejectedCount)
        assertEquals("第 1 条：单行无法解析（诊断码 ROW_BAD）。", lines.first())
        assertEquals("第 50 条：单行无法解析（诊断码 ROW_BAD）。", lines[49])
        assertEquals("其余 5 条见上方计数。", lines.last())
        assertEquals("查看未识别原因（55 条）", darkImportRejectedDisclosureLabel(rejectedCount, expanded = false))
        assertEquals("收起未识别原因（55 条）", darkImportRejectedDisclosureLabel(rejectedCount, expanded = true))
        assertTrue(darkImportRejectedRecordLines(DarkImportIntakeResult.ExceedsLimit(1L)).isEmpty())
        assertTrue(darkImportRejectedRecordLines(DarkImportIntakeResult.Unavailable("x")).isEmpty())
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

    @Test
    fun recheckConfirmedUnknownClearsStaleUnknownPreviewNotice() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            val previewItem = item()
            val batchItem = ImportBatchItem(candidateId = previewItem.candidateId, requestId = ImportRequestId("req-batch-unknown-confirmed"))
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
            gateway.recheckResult = DarkImportUnknownCheckResult.Confirmed(receipt("receipt-batch-resolved"))
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)

            controller.confirmBatch()
            assertEquals("已入账 0 · 跳过 0 · 拒绝 0 · 未知 1", controller.previewNotice)

            controller.recheckUnknownBatchItem()

            assertNull(controller.batchUnknownItem)
            assertEquals(1, controller.batchSummary?.confirmed)
            assertNull(controller.previewNotice)
        }

    @Test
    fun recheckConflictRecomputesBatchPreviewNoticeWithoutUnknown() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            val previewItem = item()
            val batchItem = ImportBatchItem(candidateId = previewItem.candidateId, requestId = ImportRequestId("req-batch-unknown-conflict"))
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
            gateway.recheckResult = DarkImportUnknownCheckResult.Conflict("IMPORT_REQUEST_CONFLICT")
            val controller = DarkMineController(gateway)
            controller.beginImportSession(sessionInputRef, format.value)

            controller.confirmBatch()
            assertEquals("已入账 0 · 跳过 0 · 拒绝 0 · 未知 1", controller.previewNotice)

            controller.recheckUnknownBatchItem()

            assertNull(controller.batchUnknownItem)
            assertEquals(1, controller.batchSummary?.rejected)
            assertEquals("已入账 0 · 跳过 0 · 拒绝 1 · 未知 0", controller.previewNotice)
        }

    @Test
    fun appearanceCardSitsAtTheTopOfTheMineSettingsCards() {
        assertEquals(DARK_MINE_APPEARANCE_CARD_KEY, DARK_MINE_SETTINGS_CARD_ORDER.first())
        assertEquals(
            DARK_MINE_SETTINGS_CARD_ORDER.indexOf(DARK_MINE_APPEARANCE_CARD_KEY) + 1,
            DARK_MINE_SETTINGS_CARD_ORDER.indexOf(DARK_MINE_READABLE_EXPORT_CARD_KEY),
        )
        assertEquals(
            listOf(
                "dark-appearance-card",
                "dark-readable-export-card",
                "dark-backup-restore-card",
                "dark-category-management-card",
                "dark-tag-merchant-card",
                "dark-catalog-bootstrap",
            ),
            DARK_MINE_SETTINGS_CARD_ORDER,
        )
    }

    @Test
    fun tagMerchantWriteBusyBlocksMineBackRestoreAndGuardedLeave() =
        runBlocking {
            val controller = DarkMineController(gateway = null)
            controller.openTagMerchantManager()
            var backs = 0
            dispatchDarkMineSystemBack(
                controller = controller,
                exportController = DarkReadableExportController(null),
                backupRestoreController = null,
                onBack = { backs += 1 },
                tagMerchantBusy = true,
            )
            assertEquals(DarkMineStep.TAG_MERCHANT_MANAGER, controller.step)
            assertEquals(0, backs)

            controller.updateTagMerchantBusy(true)
            assertEquals(DARK_RESTORE_ENTRY_BUSY_BLOCKED_MESSAGE, controller.restoreEntryBlockMessage())
            assertFalse(controller.openBackupRestore())
            assertEquals(DarkMineStep.TAG_MERCHANT_MANAGER, controller.step)
            assertFalse(controller.canLeaveMine)
            var navigations = 0
            assertNull(
                launchGuardedMineLeave(
                    controller = controller,
                    scope = this,
                    tagMerchantBusy = true,
                    navigate = { navigations += 1 },
                ),
            )
            assertEquals(0, navigations)

            controller.updateTagMerchantBusy(false)
            dispatchDarkMineSystemBack(
                controller = controller,
                exportController = DarkReadableExportController(null),
                backupRestoreController = null,
                onBack = { backs += 1 },
                tagMerchantBusy = false,
            )
            assertEquals(DarkMineStep.ENTRY, controller.step)
            assertEquals(0, backs)
            dispatchDarkMineSystemBack(
                controller = controller,
                exportController = DarkReadableExportController(null),
                backupRestoreController = null,
                onBack = { backs += 1 },
                tagMerchantBusy = false,
            )
            assertEquals(1, backs)
        }

    @Test
    fun managementPanelsGuardOpenAndCloseAgainstActiveProtectedOperations() {
        val controller = DarkMineController(gateway = null)

        controller.updateSessionUndoGuard(busy = false, unknown = true)
        assertFalse(controller.importSessionEntryEnabled)
        assertFalse(controller.tagMerchantEntryEnabled)
        controller.openImportSessionManagement()
        assertEquals(DarkMineStep.ENTRY, controller.step)
        controller.openTagMerchantManager()
        assertEquals(DarkMineStep.ENTRY, controller.step)

        controller.updateSessionUndoGuard(busy = false, unknown = false)
        controller.updateTagMerchantBusy(true)
        controller.openImportSessionManagement()
        controller.openTagMerchantManager()
        assertEquals(DarkMineStep.ENTRY, controller.step)
        controller.updateTagMerchantBusy(false)

        controller.updateRouteReplacementGuard(busy = true, unresolved = false)
        controller.openImportSessionManagement()
        controller.openTagMerchantManager()
        assertEquals(DarkMineStep.ENTRY, controller.step)
        controller.updateRouteReplacementGuard(busy = false, unresolved = true)
        controller.openImportSessionManagement()
        controller.openTagMerchantManager()
        assertEquals(DarkMineStep.ENTRY, controller.step)
        controller.updateRouteReplacementGuard(busy = false, unresolved = false)

        controller.updateBackupRestoreGuard(busy = true, confirming = false, terminal = false)
        controller.openImportSessionManagement()
        controller.openTagMerchantManager()
        assertEquals(DarkMineStep.ENTRY, controller.step)
        controller.updateBackupRestoreGuard(busy = false, confirming = true, terminal = false)
        controller.openImportSessionManagement()
        assertEquals(DarkMineStep.ENTRY, controller.step)
        controller.updateBackupRestoreGuard(busy = false, confirming = false, terminal = false)
        assertTrue(controller.importSessionEntryEnabled)
        assertTrue(controller.tagMerchantEntryEnabled)

        controller.openTagMerchantManager()
        assertEquals(DarkMineStep.TAG_MERCHANT_MANAGER, controller.step)
        controller.updateTagMerchantBusy(true)
        controller.closeTagMerchantManager()
        assertEquals(DarkMineStep.TAG_MERCHANT_MANAGER, controller.step)
        controller.updateTagMerchantBusy(false)
        controller.closeTagMerchantManager()
        assertEquals(DarkMineStep.ENTRY, controller.step)

        controller.openImportSessionManagement()
        assertEquals(DarkMineStep.IMPORT_SESSION_MANAGEMENT, controller.step)
        controller.updateSessionUndoGuard(busy = false, unknown = true)
        controller.closeImportSessionManagement()
        assertEquals(DarkMineStep.IMPORT_SESSION_MANAGEMENT, controller.step)
        controller.updateSessionUndoGuard(busy = false, unknown = false)
        controller.closeImportSessionManagement()
        assertEquals(DarkMineStep.ENTRY, controller.step)
    }

    @Test
    fun lateIntakeCompletionDoesNotDestroyActivePanelAndAppliesAfterPanelCloses() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(emptyList())
            gateway.intakeResult =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
                    sessionInputRef = "session-late",
                )
            gateway.intakeStarted = CompletableDeferred()
            gateway.intakeGate = CompletableDeferred()
            val controller = DarkMineController(gateway)
            controller.load()
            controller.openImportSessionManagement()
            assertEquals(DarkMineStep.IMPORT_SESSION_MANAGEMENT, controller.step)
            controller.updateSessionUndoGuard(busy = false, unknown = true)

            val job = launch { controller.handlePickResult(ImportFilePickResult.Picked(pickedFile())) }
            gateway.intakeStarted!!.await()
            gateway.intakeGate!!.complete(Unit)
            job.join()

            // The active ImportSession panel with an unresolved undo is NOT destroyed.
            assertEquals(DarkMineStep.IMPORT_SESSION_MANAGEMENT, controller.step)
            assertNotNull(controller.pendingCompletedImport)
            assertNull(controller.activeSessionInputRef)
            assertFalse(controller.consumePendingCompletedImportIfReady())

            // While the unresolved undo is still pending, closing the panel is guarded too.
            controller.closeImportSessionManagement()
            assertEquals(DarkMineStep.IMPORT_SESSION_MANAGEMENT, controller.step)

            controller.updateSessionUndoGuard(busy = false, unknown = false)
            controller.closeImportSessionManagement()
            assertEquals(DarkMineStep.ENTRY, controller.step)
            assertTrue(controller.canApplyPendingCompletedImport())
            assertTrue(controller.consumePendingCompletedImportIfReady())
            assertEquals(DarkMineStep.PREVIEW, controller.step)
            assertEquals("session-late", controller.activeSessionInputRef)
            assertEquals(format.value, controller.activeSessionFormatId)
            assertNull(controller.pendingCompletedImport)
        }

    @Test
    fun lateIntakeCompletionStashesWhileTagMerchantPanelBusyAndAppliesOnClose() =
        runBlocking {
            val gateway = FakeDarkImportGateway()
            gateway.accountLinksResult =
                DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)
            gateway.pendingResult = pendingPage(emptyList())
            gateway.intakeResult =
                DarkImportIntakeResult.Intaken(
                    outcome = ImportFileIntakeOutcome.Accepted(records = emptyList(), newCandidateIds = emptyList()),
                    sessionInputRef = "session-tag-late",
                )
            gateway.intakeStarted = CompletableDeferred()
            gateway.intakeGate = CompletableDeferred()
            val controller = DarkMineController(gateway)
            controller.load()
            controller.openTagMerchantManager()
            assertEquals(DarkMineStep.TAG_MERCHANT_MANAGER, controller.step)
            controller.updateTagMerchantBusy(true)

            val job = launch { controller.handlePickResult(ImportFilePickResult.Picked(pickedFile())) }
            gateway.intakeStarted!!.await()
            gateway.intakeGate!!.complete(Unit)
            job.join()

            assertEquals(DarkMineStep.TAG_MERCHANT_MANAGER, controller.step)
            assertNotNull(controller.pendingCompletedImport)
            assertNull(controller.activeSessionInputRef)
            // Busy finishes, but the panel is still open: do not switch yet.
            controller.updateTagMerchantBusy(false)
            assertFalse(controller.canApplyPendingCompletedImport())
            assertFalse(controller.consumePendingCompletedImportIfReady())
            assertEquals(DarkMineStep.TAG_MERCHANT_MANAGER, controller.step)

            controller.closeTagMerchantManager()
            assertEquals(DarkMineStep.ENTRY, controller.step)
            assertTrue(controller.consumePendingCompletedImportIfReady())
            assertEquals(DarkMineStep.PREVIEW, controller.step)
            assertEquals("session-tag-late", controller.activeSessionInputRef)
            assertNull(controller.pendingCompletedImport)
        }

    @Test
    fun lockedImportSessionUndoBlocksMineBackAndBackupRestoreEntry() =
        runBlocking {
            val request =
                ImportSessionUndoRequest(
                    ledgerId = ledgerId,
                    requestId = RequestId("undo-request-locked"),
                    inputRef = sessionInputRef,
                    members = emptyList(),
                    confirmation = ExplicitManualSave,
                )
            val store =
                DarkImportSessionUndoOperationStore(
                    DarkImportSessionUndoOperationSnapshot(
                        request = request,
                        selectedInputRef = sessionInputRef,
                    ),
                )
            val sessionController = DarkImportSessionController(gateway = null, operationStore = store)
            assertTrue(sessionController.isNavigationLocked)
            assertFalse(sessionController.canDismiss)

            val controller = DarkMineController(gateway = null)
            controller.openImportSessionManagement()
            assertEquals(DarkMineStep.IMPORT_SESSION_MANAGEMENT, controller.step)
            var backs = 0
            dispatchDarkMineSystemBack(
                controller = controller,
                exportController = DarkReadableExportController(null),
                backupRestoreController = null,
                onBack = { backs += 1 },
                importSessionController = sessionController,
            )
            assertEquals(DarkMineStep.IMPORT_SESSION_MANAGEMENT, controller.step)
            assertEquals(0, backs)

            controller.updateSessionUndoGuard(
                busy = sessionController.isBusy,
                unknown = sessionController.unknownUndoRequest != null,
            )
            assertEquals(DARK_RESTORE_ENTRY_UNKNOWN_BLOCKED_MESSAGE, controller.restoreEntryBlockMessage())
            assertFalse(controller.openBackupRestore())
            assertEquals(DarkMineStep.IMPORT_SESSION_MANAGEMENT, controller.step)
            assertNull(
                launchGuardedMineLeave(
                    controller = controller,
                    scope = this,
                    importSessionBusy = sessionController.isBusy,
                    importSessionUnknown = sessionController.unknownUndoRequest != null,
                    navigate = { backs += 1 },
                ),
            )
            assertEquals(0, backs)
        }
}
