package com.unifiedledger.ui.shell

import com.unifiedledger.application.ConfirmImportCandidate
import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateDecisionResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportDecisionDraftInput
import com.unifiedledger.application.ImportDecisionDraftReadResult
import com.unifiedledger.application.ImportDuplicateCandidateKind
import com.unifiedledger.application.ImportDuplicateReviewRequest
import com.unifiedledger.application.ImportDuplicateReviewResult
import com.unifiedledger.application.ImportDuplicateReviewsResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFileIntakeInput
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportFormatAvailability
import com.unifiedledger.application.ImportFormatCapabilities
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportReceipt
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportReviewRowsPageResult
import com.unifiedledger.application.ImportReviewRowsResult
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteProjection
import com.unifiedledger.application.ImportSessionSelectionWriteResult
import com.unifiedledger.application.ManualExpenseOptions
import com.unifiedledger.application.ManualIncomeOptions
import com.unifiedledger.application.ManualTransferOptions
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.application.buildImportDisplayNote
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.BoundedFileRead
import com.unifiedledger.ui.IMPORT_DUPLICATE_REVIEWER_REFERENCE
import com.unifiedledger.ui.IMPORT_DUPLICATE_REVIEW_REASON_TOKEN
import com.unifiedledger.ui.ImportAccountSlot
import com.unifiedledger.ui.ImportCandidateClass
import com.unifiedledger.ui.ImportConfirmUseCaseSet
import com.unifiedledger.ui.ImportDuplicateReviewIds
import com.unifiedledger.ui.ImportFilePickRequest
import com.unifiedledger.ui.ImportFilePickResult
import com.unifiedledger.ui.ImportPickReadFailure
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.PickedImportFile
import com.unifiedledger.ui.classifyImportCandidate
import com.unifiedledger.ui.importBatchOutcomeReasonText
import com.unifiedledger.ui.importBatchRouteDecisionFields
import com.unifiedledger.ui.importBatchRouteSnapshot
import com.unifiedledger.ui.importCandidateAccountSlots
import com.unifiedledger.ui.importCandidateAmountText
import com.unifiedledger.ui.importCandidateKindLabel
import com.unifiedledger.ui.importCandidateUsesIncomeCategory
import com.unifiedledger.ui.importConfirmUseCaseFor
import com.unifiedledger.ui.importConfirmUseCaseForRoute
import com.unifiedledger.ui.importDecisionFormFace
import com.unifiedledger.ui.importDirectionLabel
import com.unifiedledger.ui.importDuplicateStatusLabel
import com.unifiedledger.ui.importIncompleteSourceFactsExplanation
import com.unifiedledger.ui.importLocalTimeText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Round 4 dark-shell import seam: the platform-neutral bridge between the 「我的」 screen and the
// existing P7-04 import spine. Nothing here bypasses the application layer: intake lands only
// pending_confirmation candidates, confirmation always goes through ConfirmImportCandidate with
// an explicit user action, and a thrown submit keeps the exact ImportCandidateConfirmRequest so
// the inline 「核对状态」 action replays the SAME request id/hash/time/fields/route sequence.

internal const val DARK_IMPORT_NOT_READY_MESSAGE = "账本还没准备好，请稍后再试"
internal const val DARK_IMPORT_UNAVAILABLE_MESSAGE = "当前版本暂不支持导入账单"
internal const val DARK_IMPORT_READ_FAILED_MESSAGE = "待确认清单读取失败，请稍后再试"
internal const val DARK_IMPORT_UNKNOWN_COMMIT_MESSAGE = "提交结果未确认，请点「核对状态」确认，不要重复提交"
internal const val DARK_IMPORT_CONFIRM_FAILED_MESSAGE = "暂时无法确认入账，请稍后再试"
internal const val DARK_IMPORT_IGNORE_FAILED_MESSAGE = "暂时无法忽略这条候选，请稍后再试"
internal const val DARK_IMPORT_PENDING_PAGE_SIZE: Long = 50L

/** The coarse presentation state derived from the existing classification matrix. */
enum class DarkImportCandidateStatus {
    CONFIRMABLE,
    SUSPECTED_DUPLICATE,
    INCOMPLETE,
}

/** One platform account slot the confirm decision may fill (mirrors the batch slots). */
enum class DarkImportAccountSlot(
    val label: String,
    val accountKind: AccountKind,
) {
    FUNDING("资金账户", AccountKind.ASSET),
    CREDIT("信用账户", AccountKind.LIABILITY),
    FROM("转出账户", AccountKind.ASSET),
    TO("转入账户", AccountKind.ASSET),
    ASSET("资产腿账户", AccountKind.ASSET),
}

data class DarkImportFormatOption(
    val formatId: ImportFormatId,
    val label: String,
    val available: Boolean,
)

data class DarkImportAccountOption(
    val accountId: AccountId,
    val label: String,
    val kind: AccountKind = AccountKind.ASSET,
)

data class DarkImportCategoryOption(
    val categoryId: CategoryId,
    val label: String,
)

/** The user's explicit decision input for one candidate's confirm request. */
data class DarkImportConfirmDecision(
    val categoryId: CategoryId? = null,
    val fundingAccountId: AccountId? = null,
    val fromAccountId: AccountId? = null,
    val toAccountId: AccountId? = null,
    val creditLiabilityAccountId: AccountId? = null,
    val assetAccountId: AccountId? = null,
    val originalTransactionId: TransactionId? = null,
    val assetLegMinor: Long? = null,
    val creditLegMinor: Long? = null,
)

data class DarkImportCandidateItem(
    val candidateId: ImportCandidateId,
    val row: ImportReviewRow,
    val summaryText: String?,
    val amountText: String,
    val timeText: String,
    val directionLabel: String,
    val candidateKindLabel: String,
    val status: DarkImportCandidateStatus,
    val statusLabel: String,
    val statusHint: String?,
    val duplicateStatus: ImportDuplicateStatus?,
    val duplicateStatusLabel: String?,
    val sourceInputRef: String,
    val sessionRecordOrdinal: Int?,
    val usesIncomeCategory: Boolean,
    val needsCategory: Boolean,
    val accountSlots: List<DarkImportAccountSlot>,
    val routeSequence: Int?,
    val defaultDecision: DarkImportConfirmDecision,
) {
    val canConfirm: Boolean get() = status == DarkImportCandidateStatus.CONFIRMABLE
}

sealed interface DarkImportIntakeResult {
    data class Intaken(
        val outcome: ImportFileIntakeOutcome,
        val sessionInputRef: String? = null,
    ) : DarkImportIntakeResult

    data class ExceedsLimit(
        val actualBytes: Long,
    ) : DarkImportIntakeResult

    data class ReadFailed(
        val reason: ImportPickReadFailure,
    ) : DarkImportIntakeResult

    data class Unavailable(
        val message: String,
    ) : DarkImportIntakeResult
}

sealed interface DarkImportPendingPageResult {
    data class Loaded(
        val items: List<DarkImportCandidateItem>,
        val accounts: List<DarkImportAccountOption>,
        val expenseCategories: List<DarkImportCategoryOption>,
        val incomeCategories: List<DarkImportCategoryOption>,
        val nextAfterCandidateId: String?,
    ) : DarkImportPendingPageResult

    data class Unavailable(
        val message: String,
    ) : DarkImportPendingPageResult
}

sealed interface DarkImportConfirmResult {
    data class Accepted(
        val receipt: ImportReceipt,
    ) : DarkImportConfirmResult

    data class NoChange(
        val receipt: ImportReceipt,
    ) : DarkImportConfirmResult

    data class Rejected(
        val message: String,
    ) : DarkImportConfirmResult

    data class UnknownCommit(
        val savedRequest: ImportCandidateConfirmRequest,
        val message: String,
    ) : DarkImportConfirmResult
}

sealed interface DarkImportIgnoreResult {
    data object Ignored : DarkImportIgnoreResult

    data class Failed(
        val message: String,
    ) : DarkImportIgnoreResult
}

/** Platform-independent import seam consumed by the dark 「我的」 screen. */
interface DarkImportGateway {
    fun availableFormats(): List<DarkImportFormatOption>

    fun subscribePickResults(listener: ((ImportFilePickResult) -> Unit)?): () -> Unit

    fun launchFilePick(format: ImportFormatId): Boolean

    suspend fun intakePickedFile(
        format: ImportFormatId,
        file: PickedImportFile,
    ): DarkImportIntakeResult

    suspend fun loadPendingCandidates(
        sessionInputRef: String? = null,
        afterCandidateId: String? = null,
    ): DarkImportPendingPageResult

    suspend fun confirmCandidate(
        candidateId: ImportCandidateId,
        decision: DarkImportConfirmDecision,
        existingRequest: ImportCandidateConfirmRequest? = null,
    ): DarkImportConfirmResult

    suspend fun ignoreCandidate(
        candidateId: ImportCandidateId,
        item: DarkImportCandidateItem,
    ): DarkImportIgnoreResult
}

class LedgerLeaseDarkImportGateway(
    private val leaseScope: LedgerLeaseScope,
    private val onWriteSuccess: () -> Unit = {},
) : DarkImportGateway {
    override fun availableFormats(): List<DarkImportFormatOption> {
        val platform = leaseScope.importPlatformKind ?: return emptyList()
        return ImportFormatCapabilities.ALL.mapNotNull { descriptor ->
            val availability = runCatching { descriptor.availabilityOn(platform) }.getOrNull()
            if (availability == ImportFormatAvailability.AVAILABLE) {
                DarkImportFormatOption(
                    formatId = descriptor.identifier,
                    label = descriptor.displayName,
                    available = true,
                )
            } else {
                null
            }
        }
    }

    override fun subscribePickResults(listener: ((ImportFilePickResult) -> Unit)?): () -> Unit {
        val channel = leaseScope.importPickResultChannel ?: return {}
        channel.subscribe(listener)
        return { if (listener != null) channel.subscribe(null) }
    }

    override fun launchFilePick(format: ImportFormatId): Boolean {
        val port = leaseScope.importFilePickPort ?: return false
        val platform = leaseScope.importPlatformKind ?: return false
        val descriptor = runCatching { ImportFormatCapabilities.byIdentifier(format) }.getOrNull() ?: return false
        if (runCatching { descriptor.availabilityOn(platform) }.getOrNull() != ImportFormatAvailability.AVAILABLE) {
            return false
        }
        return try {
            port.launch(ImportFilePickRequest(format, descriptor.mimeFilters))
            true
        } catch (failure: Exception) {
            false
        }
    }

    override suspend fun intakePickedFile(
        format: ImportFormatId,
        file: PickedImportFile,
    ): DarkImportIntakeResult =
        withContext(Dispatchers.IO) {
            try {
                when (val outcome = leaseScope.leased { facade, _ -> intakeInLease(facade, format, file) }) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> DarkImportIntakeResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)
                }
            } catch (failure: Exception) {
                DarkImportIntakeResult.Unavailable("导入失败，请稍后再试")
            }
        }

    override suspend fun loadPendingCandidates(
        sessionInputRef: String?,
        afterCandidateId: String?,
    ): DarkImportPendingPageResult =
        withContext(Dispatchers.IO) {
            try {
                when (val outcome = leaseScope.leased { facade, _ -> loadPendingInLease(facade, sessionInputRef, afterCandidateId) }) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> DarkImportPendingPageResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)
                }
            } catch (failure: Exception) {
                DarkImportPendingPageResult.Unavailable(DARK_IMPORT_READ_FAILED_MESSAGE)
            }
        }

    override suspend fun confirmCandidate(
        candidateId: ImportCandidateId,
        decision: DarkImportConfirmDecision,
        existingRequest: ImportCandidateConfirmRequest?,
    ): DarkImportConfirmResult {
        val result =
            withContext(Dispatchers.IO) {
                try {
                    when (val outcome = leaseScope.leased { facade, _ -> confirmInLease(facade, candidateId, decision, existingRequest) }) {
                        is LeaseOutcome.Completed -> outcome.value
                        LeaseOutcome.NotReady -> DarkImportConfirmResult.Rejected(DARK_IMPORT_NOT_READY_MESSAGE)
                    }
                } catch (failure: Exception) {
                    if (existingRequest != null) {
                        DarkImportConfirmResult.UnknownCommit(existingRequest, DARK_IMPORT_UNKNOWN_COMMIT_MESSAGE)
                    } else {
                        DarkImportConfirmResult.Rejected(DARK_IMPORT_CONFIRM_FAILED_MESSAGE)
                    }
                }
            }
        if (result is DarkImportConfirmResult.Accepted || result is DarkImportConfirmResult.NoChange) {
            onWriteSuccess()
        }
        return result
    }

    override suspend fun ignoreCandidate(
        candidateId: ImportCandidateId,
        item: DarkImportCandidateItem,
    ): DarkImportIgnoreResult =
        withContext(Dispatchers.IO) {
            try {
                when (val outcome = leaseScope.leased { facade, _ -> ignoreInLease(facade, candidateId, item) }) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> DarkImportIgnoreResult.Failed(DARK_IMPORT_NOT_READY_MESSAGE)
                }
            } catch (failure: Exception) {
                DarkImportIgnoreResult.Failed(DARK_IMPORT_IGNORE_FAILED_MESSAGE)
            }
        }

    private fun intakeInLease(
        facade: P503LedgerFacade,
        format: ImportFormatId,
        file: PickedImportFile,
    ): DarkImportIntakeResult =
        when (val read = file.readBoundedBytes()) {
            is BoundedFileRead.Bytes -> intakeBytesInLease(facade, format, read.bytes)
            is BoundedFileRead.ExceedsLimit -> DarkImportIntakeResult.ExceedsLimit(read.actualBytes)
            is BoundedFileRead.ReadFailed -> DarkImportIntakeResult.ReadFailed(read.reason)
        }

    private fun intakeBytesInLease(
        facade: P503LedgerFacade,
        format: ImportFormatId,
        bytes: ByteArray,
    ): DarkImportIntakeResult {
        val intake = facade.importFileIntake ?: return DarkImportIntakeResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)
        val platform = facade.importPlatformKind ?: return DarkImportIntakeResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)
        val session = facade.importIntakeSessionFactory() ?: return DarkImportIntakeResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)
        val outcome =
            try {
                intake.intake(
                    ImportFileIntakeInput(
                        format = format,
                        platform = platform,
                        session = session,
                        bytes = bytes,
                        catalog = facade.importIntakeCatalog?.invoke(),
                    ),
                )
            } catch (failure: Exception) {
                return DarkImportIntakeResult.Unavailable("导入失败，请稍后再试")
            }
        runCatching { facade.importIntakeStatisticsRefresh() }
        return DarkImportIntakeResult.Intaken(outcome = outcome, sessionInputRef = session.inputRef)
    }

    private fun loadPendingInLease(
        facade: P503LedgerFacade,
        sessionInputRef: String?,
        afterCandidateId: String?,
    ): DarkImportPendingPageResult {
        val query = facade.queryImportReviewRows ?: return DarkImportPendingPageResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)
        val page =
            try {
                if (sessionInputRef != null) {
                    query.querySessionPage(facade.ledgerId, sessionInputRef, DARK_IMPORT_PENDING_PAGE_SIZE, afterCandidateId)
                } else {
                    query.queryPage(facade.ledgerId, DARK_IMPORT_PENDING_PAGE_SIZE, afterCandidateId)
                }
            } catch (failure: Exception) {
                ImportReviewRowsPageResult.Unavailable
            }
        if (page !is ImportReviewRowsPageResult.Page) {
            return DarkImportPendingPageResult.Unavailable(DARK_IMPORT_READ_FAILED_MESSAGE)
        }
        val pendingRows =
            page.rows.filter { row ->
                row.candidateStatus == "pending_confirmation" && row.sessionSelectedOverride != false
            }
        val expenseOptions = runCatching { facade.optionsProvider.queryOptions() }.getOrNull()
        val incomeOptions = runCatching { facade.incomeOptionsProvider.queryOptions() }.getOrNull()
        val transferOptions = runCatching { facade.transferOptionsProvider.queryOptions() }.getOrNull()
        val accounts = darkImportAccounts(expenseOptions, incomeOptions, transferOptions, facade)
        val expenseCategories =
            expenseOptions?.expenseCategories.orEmpty().map { option ->
                DarkImportCategoryOption(categoryId = option.categoryId, label = option.label)
            }
        val incomeCategories =
            incomeOptions?.incomeCategories.orEmpty().map { option ->
                DarkImportCategoryOption(categoryId = option.categoryId, label = option.label)
            }
        val sessionDrafts = loadSessionDrafts(facade, sessionInputRef)
        val items = pendingRows.mapNotNull { row -> darkImportCandidateItem(facade, row, sessionDrafts) }
        return DarkImportPendingPageResult.Loaded(
            items = items,
            accounts = accounts,
            expenseCategories = expenseCategories,
            incomeCategories = incomeCategories,
            nextAfterCandidateId = page.nextAfterCandidateId,
        )
    }

    private fun confirmInLease(
        facade: P503LedgerFacade,
        candidateId: ImportCandidateId,
        decision: DarkImportConfirmDecision,
        existingRequest: ImportCandidateConfirmRequest?,
    ): DarkImportConfirmResult {
        val row = findReviewRow(facade, candidateId)
        val savedRequest =
            existingRequest
                ?: when (val built = buildConfirmRequest(facade, candidateId, row, decision)) {
                    is DarkConfirmRequestBuild.Ready -> built.request
                    is DarkConfirmRequestBuild.Failed -> return DarkImportConfirmResult.Rejected(built.message)
                }
        val useCases =
            try {
                facade.importConfirmUseCases?.invoke()
            } catch (failure: Exception) {
                return if (existingRequest != null) {
                    DarkImportConfirmResult.UnknownCommit(existingRequest, "暂时无法核对入账状态，请稍后再试")
                } else {
                    DarkImportConfirmResult.Rejected(DARK_IMPORT_CONFIRM_FAILED_MESSAGE)
                }
            }
        val useCase =
            darkConfirmUseCase(useCases, row, savedRequest)
                ?: return if (existingRequest != null) {
                    DarkImportConfirmResult.UnknownCommit(existingRequest, "当前版本暂不支持该类型入账")
                } else {
                    DarkImportConfirmResult.Rejected("当前版本暂不支持该类型入账")
                }
        return try {
            when (val result = useCase.execute(savedRequest)) {
                is ImportCandidateDecisionResult.Accepted -> DarkImportConfirmResult.Accepted(result.receipt)
                is ImportCandidateDecisionResult.NoChange -> DarkImportConfirmResult.NoChange(result.receipt)
                is ImportCandidateDecisionResult.Rejected ->
                    DarkImportConfirmResult.Rejected(importBatchOutcomeReasonText(result.diagnostic.code))
            }
        } catch (failure: Exception) {
            DarkImportConfirmResult.UnknownCommit(savedRequest, DARK_IMPORT_UNKNOWN_COMMIT_MESSAGE)
        }
    }

    private fun findReviewRow(
        facade: P503LedgerFacade,
        candidateId: ImportCandidateId,
    ): ImportReviewRow? {
        val result =
            runCatching { facade.queryImportReviewRows?.query(facade.ledgerId) }.getOrNull()
                as? ImportReviewRowsResult.Rows
        return result?.rows?.firstOrNull { it.candidateId == candidateId }
    }

    private fun buildConfirmRequest(
        facade: P503LedgerFacade,
        candidateId: ImportCandidateId,
        row: ImportReviewRow?,
        decision: DarkImportConfirmDecision,
    ): DarkConfirmRequestBuild {
        if (row == null) return DarkConfirmRequestBuild.Failed("找不到这条待确认明细，请刷新后重试")
        val route = row.route
        val decisionFields: ImportConfirmDecisionFields
        val routeSequence: Int?
        if (route != null) {
            val snapshot =
                importBatchRouteSnapshot(row)
                    ?: return DarkConfirmRequestBuild.Failed("入账路线信息不完整，请刷新后重试")
            decisionFields =
                importBatchRouteDecisionFields(snapshot)
                    ?: return DarkConfirmRequestBuild.Failed("入账路线信息不完整，请刷新后重试")
            routeSequence = snapshot.sequence
        } else {
            decisionFields =
                darkDecisionFieldsFor(row, decision)
                    ?: return DarkConfirmRequestBuild.Failed(darkDecisionMissingMessage(row))
            routeSequence = null
        }
        val requestIdValue =
            facade.importConfirmRequestIdSource?.invoke()
                ?: return DarkConfirmRequestBuild.Failed("当前版本暂不支持确认入账")
        val request =
            ImportCandidateConfirmRequest(
                identity = ImportRequestIdentity(facade.ledgerId, ImportRequestId(requestIdValue)),
                candidateId = candidateId,
                expectedContentHash = row.contentHash,
                explicitConfirmedAt = facade.ledgerClock.now().toString(),
                decisionFields = decisionFields,
                routeSequence = routeSequence,
                displayNote = buildImportDisplayNote(row.readableFields),
            )
        return DarkConfirmRequestBuild.Ready(request)
    }

    private fun ignoreInLease(
        facade: P503LedgerFacade,
        candidateId: ImportCandidateId,
        item: DarkImportCandidateItem,
    ): DarkImportIgnoreResult =
        if (item.duplicateStatus == ImportDuplicateStatus.DEFERRED) {
            ignoreDeferredDuplicateInLease(facade, candidateId)
        } else {
            ignorePendingSelectionInLease(facade, item)
        }

    private fun ignoreDeferredDuplicateInLease(
        facade: P503LedgerFacade,
        candidateId: ImportCandidateId,
    ): DarkImportIgnoreResult {
        val query = facade.queryImportDuplicateReviews ?: return DarkImportIgnoreResult.Failed(DARK_IMPORT_IGNORE_FAILED_MESSAGE)
        val reviewUseCase = facade.importDuplicateReview ?: return DarkImportIgnoreResult.Failed(DARK_IMPORT_IGNORE_FAILED_MESSAGE)
        val reviews =
            when (
                val result =
                    try {
                        query.query(facade.ledgerId, candidateId)
                    } catch (failure: Exception) {
                        ImportDuplicateReviewsResult.Unavailable
                    }
            ) {
                is ImportDuplicateReviewsResult.Reviews -> result.reviews
                ImportDuplicateReviewsResult.Unavailable -> return DarkImportIgnoreResult.Failed("暂时读不到疑似重复明细，请稍后再试")
                ImportDuplicateReviewsResult.Absent -> return DarkImportIgnoreResult.Failed("找不到这条待确认明细，请刷新后重试")
                ImportDuplicateReviewsResult.NoDuplicates -> return DarkImportIgnoreResult.Failed("疑似重复状态已变化，请刷新后重试")
            }
        val targets =
            reviews.filter { review ->
                review.kind == ImportDuplicateCandidateKind.EXACT_BUSINESS_TUPLE.name &&
                    review.latestStatus == ImportDuplicateStatus.DEFERRED
            }
        if (targets.isEmpty()) return DarkImportIgnoreResult.Failed("没有待审核的疑似重复项，请刷新后重试")
        for (review in targets) {
            val ids: ImportDuplicateReviewIds =
                facade.importDuplicateReviewIds()
                    ?: return DarkImportIgnoreResult.Failed(DARK_IMPORT_IGNORE_FAILED_MESSAGE)
            val now = facade.ledgerClock.now().toString()
            val request =
                ImportDuplicateReviewRequest(
                    identity = ImportRequestIdentity(facade.ledgerId, ids.requestId),
                    candidateId = review.duplicateCandidateId,
                    expectedComparisonFingerprint = review.comparisonFingerprint,
                    decision = ImportDuplicateStatus.CONFIRMED_DUPLICATE,
                    reasonToken = IMPORT_DUPLICATE_REVIEW_REASON_TOKEN,
                    reviewedAt = now,
                    reviewerReference = IMPORT_DUPLICATE_REVIEWER_REFERENCE,
                    generatedAt = now,
                    reviewId = ids.reviewId,
                    historyId = ids.historyId,
                )
            val outcome =
                try {
                    reviewUseCase.execute(request)
                } catch (failure: Exception) {
                    return DarkImportIgnoreResult.Failed("忽略失败，请稍后再试")
                }
            if (outcome is ImportDuplicateReviewResult.Rejected) {
                return DarkImportIgnoreResult.Failed(importBatchOutcomeReasonText(outcome.diagnostic.code))
            }
        }
        return DarkImportIgnoreResult.Ignored
    }

    private fun ignorePendingSelectionInLease(
        facade: P503LedgerFacade,
        item: DarkImportCandidateItem,
    ): DarkImportIgnoreResult {
        val port = facade.importSessionSelection ?: return DarkImportIgnoreResult.Failed("当前版本暂不支持忽略这条候选")
        val ordinal = item.sessionRecordOrdinal ?: return DarkImportIgnoreResult.Failed("找不到这条明细的会话记录，请刷新后重试")
        if (item.sourceInputRef.isBlank()) return DarkImportIgnoreResult.Failed("找不到这条明细的会话记录，请刷新后重试")
        val result =
            try {
                port.recordSelection(facade.ledgerId, item.sourceInputRef, ordinal, selected = false)
            } catch (failure: Exception) {
                null
            }
        return when (result) {
            is ImportSessionSelectionWriteResult.Recorded -> DarkImportIgnoreResult.Ignored
            ImportSessionSelectionWriteResult.RowNotFound -> DarkImportIgnoreResult.Failed("找不到这条明细的会话记录，请刷新后重试")
            ImportSessionSelectionWriteResult.ConfirmedDuplicateBlocked -> DarkImportIgnoreResult.Failed("该明细已确认为重复，不会入账")
            null -> DarkImportIgnoreResult.Failed(DARK_IMPORT_IGNORE_FAILED_MESSAGE)
        }
    }
}

private sealed interface DarkConfirmRequestBuild {
    data class Ready(
        val request: ImportCandidateConfirmRequest,
    ) : DarkConfirmRequestBuild

    data class Failed(
        val message: String,
    ) : DarkConfirmRequestBuild
}

private fun loadSessionDrafts(
    facade: P503LedgerFacade,
    sessionInputRef: String?,
): Map<ImportCandidateId, ImportDecisionDraftInput> {
    if (sessionInputRef == null) return emptyMap()
    val port = facade.importSessionPrefillRead ?: return emptyMap()
    return runCatching { port.loadSessionDecisionDrafts(facade.ledgerId, sessionInputRef) }.getOrDefault(emptyMap())
}

private fun loadPersistedDraft(
    facade: P503LedgerFacade,
    candidateId: ImportCandidateId,
): ImportDecisionDraftInput? {
    val port = facade.importDecisionDraft ?: return null
    return when (val result = runCatching { port.load(facade.ledgerId, candidateId) }.getOrNull()) {
        is ImportDecisionDraftReadResult.Found -> result.draft.input
        else -> null
    }
}

private fun darkImportAccounts(
    expenseOptions: ManualExpenseOptions?,
    incomeOptions: ManualIncomeOptions?,
    transferOptions: ManualTransferOptions?,
    facade: P503LedgerFacade,
): List<DarkImportAccountOption> {
    val accounts = LinkedHashMap<AccountId, DarkImportAccountOption>()

    fun add(option: PaymentAccountOption) {
        if (option.accountId !in accounts) {
            accounts[option.accountId] =
                DarkImportAccountOption(accountId = option.accountId, label = option.label, kind = AccountKind.ASSET)
        }
    }
    expenseOptions?.paymentAccounts.orEmpty().forEach(::add)
    incomeOptions?.receivingAccounts.orEmpty().forEach(::add)
    transferOptions?.ownedAssetAccounts.orEmpty().forEach(::add)
    val liabilities =
        runCatching { facade.catalogSnapshot() }
            .getOrNull()
            ?.manageableAccounts
            .orEmpty()
            .filter { it.kind == AccountKind.LIABILITY && it.active }
    liabilities.forEach { account ->
        if (account.accountId !in accounts) {
            accounts[account.accountId] =
                DarkImportAccountOption(
                    accountId = account.accountId,
                    label = account.name.ifEmpty { account.accountId.value },
                    kind = AccountKind.LIABILITY,
                )
        }
    }
    return accounts.values.toList()
}

private fun darkImportCandidateItem(
    facade: P503LedgerFacade,
    row: ImportReviewRow,
    sessionDrafts: Map<ImportCandidateId, ImportDecisionDraftInput>,
): DarkImportCandidateItem? {
    val classToken = runCatching { classifyImportCandidate(row) }.getOrNull() ?: return null
    val draft = sessionDrafts[row.candidateId] ?: loadPersistedDraft(facade, row.candidateId)
    val face = importDecisionFormFace(row)
    return DarkImportCandidateItem(
        candidateId = row.candidateId,
        row = row,
        summaryText = buildImportDisplayNote(row.readableFields),
        amountText = importCandidateAmountText(row),
        timeText = importLocalTimeText(row.occurredAt),
        directionLabel = row.directionToken?.let { direction -> importDirectionLabel(row.candidateKind, direction) } ?: "方向未解",
        candidateKindLabel = importCandidateKindLabel(row),
        status = darkImportCandidateStatus(classToken),
        statusLabel = darkImportStatusLabel(classToken),
        statusHint = darkImportStatusHint(classToken, row),
        duplicateStatus = row.duplicateStatus,
        duplicateStatusLabel = row.duplicateStatus?.let(::importDuplicateStatusLabel),
        sourceInputRef = row.sourceInputRef,
        sessionRecordOrdinal = row.sessionRecordOrdinal,
        usesIncomeCategory = importCandidateUsesIncomeCategory(row),
        needsCategory = face?.requiresCategory == true,
        accountSlots = importCandidateAccountSlots(row).mapNotNull(::darkImportAccountSlot),
        routeSequence = row.route?.sequence,
        defaultDecision = darkImportDefaultDecision(draft, row.route),
    )
}

private fun darkImportCandidateStatus(classToken: ImportCandidateClass): DarkImportCandidateStatus =
    when (classToken) {
        ImportCandidateClass.PENDING_USER_DECISION,
        ImportCandidateClass.RETAINABLE_SIMILAR,
        -> DarkImportCandidateStatus.CONFIRMABLE
        ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW,
        ImportCandidateClass.DUPLICATE_CONFIRMED_BLOCKED,
        -> DarkImportCandidateStatus.SUSPECTED_DUPLICATE
        ImportCandidateClass.INCOMPLETE_SOURCE_FACTS,
        ImportCandidateClass.RESOLVED,
        -> DarkImportCandidateStatus.INCOMPLETE
    }

private fun darkImportStatusLabel(classToken: ImportCandidateClass): String =
    when (classToken) {
        ImportCandidateClass.PENDING_USER_DECISION,
        ImportCandidateClass.RETAINABLE_SIMILAR,
        -> "可确认"
        ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW -> "疑似重复"
        ImportCandidateClass.DUPLICATE_CONFIRMED_BLOCKED -> "重复已确认"
        ImportCandidateClass.INCOMPLETE_SOURCE_FACTS -> "信息不足，不可直接确认"
        ImportCandidateClass.RESOLVED -> "已处理"
    }

private fun darkImportStatusHint(
    classToken: ImportCandidateClass,
    row: ImportReviewRow,
): String? =
    when (classToken) {
        ImportCandidateClass.PENDING_USER_DECISION,
        ImportCandidateClass.RETAINABLE_SIMILAR,
        -> null
        ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW -> "疑似重复，请先核对重复明细；也可直接忽略"
        ImportCandidateClass.DUPLICATE_CONFIRMED_BLOCKED -> "重复已确认，不会入账"
        ImportCandidateClass.INCOMPLETE_SOURCE_FACTS -> importIncompleteSourceFactsExplanation(row)
        ImportCandidateClass.RESOLVED -> "该明细已处理"
    }

private fun darkImportAccountSlot(slot: ImportAccountSlot): DarkImportAccountSlot? =
    when (slot) {
        ImportAccountSlot.Funding -> DarkImportAccountSlot.FUNDING
        ImportAccountSlot.Credit -> DarkImportAccountSlot.CREDIT
        ImportAccountSlot.From -> DarkImportAccountSlot.FROM
        ImportAccountSlot.To -> DarkImportAccountSlot.TO
        ImportAccountSlot.Asset -> DarkImportAccountSlot.ASSET
    }

private fun darkImportDefaultDecision(
    draft: ImportDecisionDraftInput?,
    route: ImportRouteProjection?,
): DarkImportConfirmDecision {
    val routeCategory = route?.categoryId ?: route?.inheritedCategoryId
    return DarkImportConfirmDecision(
        categoryId = draft?.categoryId ?: routeCategory?.let(::CategoryId),
        fundingAccountId = draft?.fundingAccountId ?: route?.fundingAccountId?.let(::AccountId),
        fromAccountId = draft?.fromAccountId ?: route?.fromAccountId?.let(::AccountId),
        toAccountId = draft?.toAccountId ?: route?.toAccountId?.let(::AccountId),
        creditLiabilityAccountId = draft?.creditLiabilityAccountId,
        assetAccountId = draft?.assetAccountId,
        originalTransactionId = draft?.originalTransactionId,
        assetLegMinor = draft?.assetLegMinor,
        creditLegMinor = draft?.creditLegMinor,
    )
}

internal fun darkDecisionFieldsFor(
    row: ImportReviewRow,
    decision: DarkImportConfirmDecision,
): ImportConfirmDecisionFields? =
    when (row.candidateKind) {
        "ordinary_flow" -> {
            val categoryId = decision.categoryId
            val fundingAccountId = decision.fundingAccountId
            if (categoryId != null && fundingAccountId != null) {
                ImportConfirmDecisionFields.OrdinaryFlow(categoryId, fundingAccountId)
            } else {
                null
            }
        }
        "transfer_flow" -> {
            val fromAccountId = decision.fromAccountId
            val toAccountId = decision.toAccountId
            if (fromAccountId != null && toAccountId != null && fromAccountId != toAccountId) {
                ImportConfirmDecisionFields.TransferFlow(fromAccountId, toAccountId)
            } else {
                null
            }
        }
        "credit_expense" ->
            if (row.paymentProfileVariant == "credit_expense_refund") {
                val categoryId = decision.categoryId
                val creditAccountId = decision.creditLiabilityAccountId
                val originalTransactionId = decision.originalTransactionId
                if (categoryId != null && creditAccountId != null && originalTransactionId != null) {
                    ImportConfirmDecisionFields.CreditExpenseRefundFlow(categoryId, creditAccountId, originalTransactionId)
                } else {
                    null
                }
            } else {
                val categoryId = decision.categoryId
                val creditAccountId = decision.creditLiabilityAccountId
                if (categoryId != null && creditAccountId != null) {
                    ImportConfirmDecisionFields.CreditExpenseFlow(categoryId, creditAccountId)
                } else {
                    null
                }
            }
        "credit_repayment" -> {
            val assetAccountId = decision.assetAccountId
            val creditAccountId = decision.creditLiabilityAccountId
            if (assetAccountId != null && creditAccountId != null) {
                ImportConfirmDecisionFields.CreditRepaymentFlow(assetAccountId, creditAccountId)
            } else {
                null
            }
        }
        "mixed_payment" -> {
            val categoryId = decision.categoryId
            val assetAccountId = decision.assetAccountId
            val creditAccountId = decision.creditLiabilityAccountId
            val assetLegMinor = decision.assetLegMinor
            val creditLegMinor = decision.creditLegMinor
            if (
                categoryId != null &&
                assetAccountId != null &&
                creditAccountId != null &&
                assetLegMinor != null &&
                creditLegMinor != null
            ) {
                ImportConfirmDecisionFields.MixedPaymentFlow(categoryId, assetAccountId, creditAccountId, assetLegMinor, creditLegMinor)
            } else {
                null
            }
        }
        else -> null
    }

private fun darkDecisionMissingMessage(row: ImportReviewRow): String =
    when (row.candidateKind) {
        "ordinary_flow" -> "请先选择分类和资金账户"
        "transfer_flow", "transfer_flow_missing_leg" -> "请先选择转出和转入账户"
        "credit_expense" -> "请先补全分类、信用账户及原交易信息"
        "credit_repayment" -> "请先选择资产账户和信用账户"
        "mixed_payment" -> "请先补全混合支付所需信息"
        else -> "请先补全确认信息"
    }

private fun darkConfirmUseCase(
    useCases: ImportConfirmUseCaseSet?,
    row: ImportReviewRow?,
    request: ImportCandidateConfirmRequest,
): ConfirmImportCandidate? {
    if (useCases == null) return null
    if (request.routeSequence != null) {
        val routeKind = row?.route?.kind
        if (routeKind != null) {
            importConfirmUseCaseForRoute(useCases, routeKind)?.let { return it }
        }
    } else if (row != null) {
        importConfirmUseCaseFor(useCases, row)?.let { return it }
    }
    return when (request.decisionFields) {
        is ImportConfirmDecisionFields.TransferFlow -> useCases.transferFlow
        is ImportConfirmDecisionFields.OrdinaryFlow ->
            if (request.routeSequence != null && row?.route?.kind == ImportRouteKind.REFUND_RECEIPT) {
                useCases.refundReceipt
            } else {
                useCases.ordinaryFlow
            }
        is ImportConfirmDecisionFields.CreditExpenseFlow,
        is ImportConfirmDecisionFields.CreditExpenseRefundFlow,
        -> useCases.creditExpense
        is ImportConfirmDecisionFields.CreditRepaymentFlow -> useCases.creditRepayment
        is ImportConfirmDecisionFields.MixedPaymentFlow -> useCases.mixedPayment
    }
}
