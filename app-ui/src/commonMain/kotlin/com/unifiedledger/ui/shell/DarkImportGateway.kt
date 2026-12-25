package com.unifiedledger.ui.shell

import com.unifiedledger.application.CatalogCommandResult
import com.unifiedledger.application.CatalogFailureCode
import com.unifiedledger.application.ConfirmImportCandidate
import com.unifiedledger.application.IMPORT_FALLBACK_FEE_CATEGORY_NAME
import com.unifiedledger.application.ImportAccountLinkReadPort
import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateDecisionResult
import com.unifiedledger.application.ImportCandidateDetailResult
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportDecisionDraftInput
import com.unifiedledger.application.ImportDecisionDraftReadResult
import com.unifiedledger.application.ImportDecisionDraftWriteResult
import com.unifiedledger.application.ImportDuplicateCandidateKind
import com.unifiedledger.application.ImportDuplicateReviewRequest
import com.unifiedledger.application.ImportDuplicateReviewResult
import com.unifiedledger.application.ImportDuplicateReviewsResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFallbackCategories
import com.unifiedledger.application.ImportFileIntakeInput
import com.unifiedledger.application.ImportFileIntakeOutcome
import com.unifiedledger.application.ImportFormatAvailability
import com.unifiedledger.application.ImportFormatCapabilities
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportFundingState
import com.unifiedledger.application.ImportMappingDimension
import com.unifiedledger.application.ImportMappingRecord
import com.unifiedledger.application.ImportReceipt
import com.unifiedledger.application.ImportRefundRouting
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ImportReviewRowsPageResult
import com.unifiedledger.application.ImportReviewRowsResult
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteProjection
import com.unifiedledger.application.ImportRouteReplacementCommitResolution
import com.unifiedledger.application.ImportRouteReplacementPreview
import com.unifiedledger.application.ImportRouteReplacementPreviewFailure
import com.unifiedledger.application.ImportRouteReplacementPreviewOffer
import com.unifiedledger.application.ImportRouteReplacementPreviewReason
import com.unifiedledger.application.ImportRouteReplacementPreviewResult
import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ImportRouteReplacementResult
import com.unifiedledger.application.ImportRouteRevisionRequest
import com.unifiedledger.application.ImportRouteRevisionResult
import com.unifiedledger.application.ImportSessionDetail
import com.unifiedledger.application.ImportSessionListItem
import com.unifiedledger.application.ImportSessionSelectionWriteResult
import com.unifiedledger.application.ImportSessionUndoPreviewResult
import com.unifiedledger.application.ImportSessionUndoRequest
import com.unifiedledger.application.ImportSessionUndoResult
import com.unifiedledger.application.ManualExpenseOptions
import com.unifiedledger.application.ManualIncomeOptions
import com.unifiedledger.application.ManualRefundCandidate
import com.unifiedledger.application.ManualRefundCandidatesResult
import com.unifiedledger.application.ManualTransferOptions
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.application.QueryImportReviewRows
import com.unifiedledger.application.QueryManualExpenseOptions
import com.unifiedledger.application.QueryManualIncomeOptions
import com.unifiedledger.application.buildImportDisplayNote
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.BoundedFileRead
import com.unifiedledger.ui.Generation
import com.unifiedledger.ui.IMPORT_BATCH_DECISION_INCOMPLETE
import com.unifiedledger.ui.IMPORT_BATCH_DISPATCH_UNAVAILABLE
import com.unifiedledger.ui.IMPORT_BATCH_ITEM_NOT_CONFIRMABLE
import com.unifiedledger.ui.IMPORT_DUPLICATE_REVIEWER_REFERENCE
import com.unifiedledger.ui.IMPORT_DUPLICATE_REVIEW_REASON_TOKEN
import com.unifiedledger.ui.ImportAccountSlot
import com.unifiedledger.ui.ImportBatchDispatchLoop
import com.unifiedledger.ui.ImportBatchDispatchResult
import com.unifiedledger.ui.ImportBatchDispatchRun
import com.unifiedledger.ui.ImportBatchItem
import com.unifiedledger.ui.ImportBatchItemOutcome
import com.unifiedledger.ui.ImportBatchRoutePreAppendOutcome
import com.unifiedledger.ui.ImportBatchRouteSnapshot
import com.unifiedledger.ui.ImportBatchUnknownPhase
import com.unifiedledger.ui.ImportCandidateClass
import com.unifiedledger.ui.ImportConfirmUseCaseSet
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.ImportDuplicateReviewIds
import com.unifiedledger.ui.ImportFilePickRequest
import com.unifiedledger.ui.ImportFilePickResult
import com.unifiedledger.ui.ImportPickReadFailure
import com.unifiedledger.ui.ImportTemplateDownloadResult
import com.unifiedledger.ui.ImportUnknownCheckOutcome
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.PickedImportFile
import com.unifiedledger.ui.classifyImportCandidate
import com.unifiedledger.ui.collectUserMerchantCategoryMemories
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.importBatchCanPreAppendSelect
import com.unifiedledger.ui.importBatchNeedsRoutePreAppend
import com.unifiedledger.ui.importBatchOutcomeReasonText
import com.unifiedledger.ui.importBatchRouteDecisionFields
import com.unifiedledger.ui.importBatchRouteSnapshot
import com.unifiedledger.ui.importCandidateAccountSlots
import com.unifiedledger.ui.importCandidateAmountText
import com.unifiedledger.ui.importCandidateKindLabel
import com.unifiedledger.ui.importCandidateUsesIncomeCategory
import com.unifiedledger.ui.importConfirmUseCaseFor
import com.unifiedledger.ui.importConfirmUseCaseForRoute
import com.unifiedledger.ui.importDecisionDraftInputForRow
import com.unifiedledger.ui.importDecisionDraftMixedLegError
import com.unifiedledger.ui.importDecisionFormFace
import com.unifiedledger.ui.importDirectionLabel
import com.unifiedledger.ui.importDuplicateStatusLabel
import com.unifiedledger.ui.importIncompleteSourceFactsExplanation
import com.unifiedledger.ui.importLocalTimeText
import com.unifiedledger.ui.importMappingSemanticKey
import com.unifiedledger.ui.importRouteRepairReviewFlags
import com.unifiedledger.ui.importRowIsRefundFallbackCandidate
import com.unifiedledger.ui.importUnknownCheckContext
import com.unifiedledger.ui.occurredAtTimeZone
import com.unifiedledger.ui.prefillImportReviewDrafts
import com.unifiedledger.ui.requiredImportFallbackNeeds
import com.unifiedledger.ui.restoreImportDecisionDraftForm
import com.unifiedledger.ui.restoreImportDecisionDrafts
import com.unifiedledger.ui.runImportUnknownItemCheck
import com.unifiedledger.ui.selectable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toLocalDateTime
import kotlin.concurrent.Volatile
import kotlin.time.Instant

// Round 4 dark-shell import seam: the platform-neutral bridge between the 「我的」 screen and the
// existing P7-04 import spine. Nothing here bypasses the application layer: intake lands only
// pending_confirmation candidates, confirmation always goes through ConfirmImportCandidate with
// an explicit user action, and a thrown submit keeps the exact ImportCandidateConfirmRequest so
// the inline 「核对状态」 action replays the SAME request id/hash/time/fields/route sequence.

internal const val DARK_IMPORT_NOT_READY_MESSAGE = "账本还没准备好，请稍后再试"
internal const val DARK_IMPORT_UNAVAILABLE_MESSAGE = "当前版本暂不支持导入账单"
internal const val DARK_IMPORT_READ_FAILED_MESSAGE = "待确认明细读取失败，请稍后再试"
internal const val DARK_IMPORT_UNKNOWN_COMMIT_MESSAGE = "提交结果未确认，请点「核对状态」确认，不要重复提交"
internal const val DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE = "修改入账方式的结果未确认，请稍后再核对；确认前不会重复提交入账"
internal const val DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE = "未能确认原入账方式修改已入账，暂不自动入账，请核查明细详情"
internal const val DARK_IMPORT_ROUTE_HASH_CHANGED_MESSAGE = "明细内容已变化，未能确认原入账方式修改已入账，暂不自动入账，请核查明细详情"
internal const val DARK_IMPORT_ROUTE_MISMATCH_MESSAGE = "入账方式与原操作不一致，未能确认修改已入账，暂不自动入账，请核查明细详情"
internal const val DARK_IMPORT_ROUTE_ROW_MISSING_MESSAGE = "未找到该条明细，未能确认原入账方式修改已入账，暂不自动入账，请核查明细详情"
internal const val DARK_IMPORT_CONFIRM_FAILED_MESSAGE = "暂时无法确认入账，请稍后再试"
internal const val DARK_IMPORT_IGNORE_FAILED_MESSAGE = "暂时无法忽略这条明细，请稍后再试"
internal const val DARK_IMPORT_PENDING_PAGE_SIZE: Long = 50L
internal const val DARK_IMPORT_PREVIEW_PAGE_SIZE: Long = 200L
private const val DARK_IMPORT_CREATE_MAX_RETRIES = 2
private const val DARK_IMPORT_PREVIEW_MAX_PAGES = 500
private const val DARK_IMPORT_PENDING_MAX_PAGES = 2_000
private const val DARK_IMPORT_REFUND_OPTION_PAGE_SIZE = 50
internal const val DARK_IMPORT_ACCOUNT_LINK_FAILED_MESSAGE = "保存账户关联失败，请稍后再试"
internal const val DARK_IMPORT_CREATE_ACCOUNT_FAILED_MESSAGE = "新建账户失败，请稍后再试"
internal const val DARK_IMPORT_SHARE_UNAVAILABLE_MESSAGE = "分享文件已失效，请重新分享"
internal const val DARK_IMPORT_REFUND_OPTIONS_FAILED_MESSAGE = "退款原交易列表读取失败，请稍后重试"
internal const val DARK_IMPORT_RESUME_REAUTH_REQUIRED_MESSAGE = "明细或入账方式已变化，请返回确认页重新选择后再入账"
internal const val DARK_IMPORT_BATCH_SELECTION_MISMATCH_MESSAGE = "所选明细与待处理批次不一致，请重新选择后重试"
internal const val DARK_IMPORT_MIXED_TARGET_PRECISION_MESSAGE = "无法获取目标账户精度，请检查账户设置后重试"

enum class DarkImportAccountLinkStatus {
    LINKED,
    MISSING,
    INACTIVE,
}

data class DarkImportAccountLink(
    val accountLinkKey: String,
    val label: String,
    val rowCount: Long,
    val mappedAccountId: AccountId?,
    val status: DarkImportAccountLinkStatus,
) {
    val isLinked: Boolean get() = status == DarkImportAccountLinkStatus.LINKED

    val statusLabel: String
        get() =
            when (status) {
                DarkImportAccountLinkStatus.LINKED -> "已关联"
                DarkImportAccountLinkStatus.INACTIVE -> "关联账户已停用"
                DarkImportAccountLinkStatus.MISSING -> "未关联"
            }
}

internal fun darkImportAccountLinkLabel(accountLinkKey: String): String = if (accountLinkKey == "statement") "账单账户" else accountLinkKey

sealed interface DarkImportAccountLinksResult {
    data class Loaded(
        val links: List<DarkImportAccountLink>,
        val accounts: List<DarkImportAccountOption>,
        val unlinkedRowCount: Int = 0,
    ) : DarkImportAccountLinksResult {
        val unmappedCount: Int get() = links.count { !it.isLinked }
    }

    data class Unavailable(
        val message: String,
    ) : DarkImportAccountLinksResult
}

sealed interface DarkImportLinkWriteResult {
    data class Saved(
        val accountId: AccountId,
    ) : DarkImportLinkWriteResult

    data class Failed(
        val message: String,
    ) : DarkImportLinkWriteResult
}

data class DarkImportPreviewSession(
    val sessionInputRef: String,
    val formatId: String,
    val items: List<DarkImportCandidateItem>,
    val accounts: List<DarkImportAccountOption>,
    val expenseCategories: List<DarkImportCategoryOption>,
    val incomeCategories: List<DarkImportCategoryOption>,
    val nextAfterCandidateId: String?,
    val fallbackCategoryIds: Set<CategoryId> = emptySet(),
)

sealed interface DarkImportPreviewResult {
    data class Loaded(
        val session: DarkImportPreviewSession,
    ) : DarkImportPreviewResult

    data class Unavailable(
        val message: String,
    ) : DarkImportPreviewResult
}

data class DarkImportBatchSummary(
    val confirmed: Int,
    val skipped: Int,
    val rejected: Int,
    val unknown: Int,
) {
    val text: String get() = "已入账 $confirmed · 跳过 $skipped · 拒绝 $rejected · 未知 $unknown"
}

data class DarkImportBatchOutcome(
    val item: ImportBatchItem,
    val outcome: ImportBatchItemOutcome,
)

internal fun darkImportBatchSummary(results: List<DarkImportBatchOutcome>): DarkImportBatchSummary {
    var confirmed = 0
    var skipped = 0
    var rejected = 0
    var unknown = 0
    for (result in results) {
        when (result.outcome) {
            is ImportBatchItemOutcome.Confirmed -> confirmed += 1
            is ImportBatchItemOutcome.Skipped -> skipped += 1
            is ImportBatchItemOutcome.Rejected,
            is ImportBatchItemOutcome.CheckConflict,
            -> rejected += 1
            ImportBatchItemOutcome.Unknown -> unknown += 1
        }
    }
    return DarkImportBatchSummary(confirmed, skipped, rejected, unknown)
}

sealed interface DarkImportBatchResult {
    data class Completed(
        val results: List<DarkImportBatchOutcome>,
        val remainingItems: List<ImportBatchItem>,
        val confirmedAt: String,
    ) : DarkImportBatchResult

    data class PausedAtUnknown(
        val results: List<DarkImportBatchOutcome>,
        val unknownItem: ImportBatchItem,
        val remainingItems: List<ImportBatchItem>,
        val confirmedAt: String,
        val message: String,
    ) : DarkImportBatchResult

    data class PartialFailure(
        val results: List<DarkImportBatchOutcome>,
        val remainingItems: List<ImportBatchItem>,
        val confirmedAt: String,
        val message: String,
    ) : DarkImportBatchResult

    data class Unavailable(
        val message: String,
    ) : DarkImportBatchResult
}

sealed interface DarkImportUnknownCheckResult {
    data class Confirmed(
        val receipt: ImportReceipt,
    ) : DarkImportUnknownCheckResult

    data class Conflict(
        val code: String,
    ) : DarkImportUnknownCheckResult

    data class StillUnknown(
        val message: String,
    ) : DarkImportUnknownCheckResult
}

/** Converts the presentation decision to the UI draft shape (leg texts are parsed in the gateway). */
internal fun DarkImportConfirmDecision.toImportDecisionDraft(): ImportDecisionDraft =
    ImportDecisionDraft(
        categoryId = categoryId,
        fundingAccountId = fundingAccountId,
        fromAccountId = fromAccountId,
        toAccountId = toAccountId,
        creditLiabilityAccountId = creditLiabilityAccountId,
        originalTransactionId = originalTransactionId,
        assetAccountId = assetAccountId,
        assetLegAmountText = assetLegAmountText,
        creditLegAmountText = creditLegAmountText,
        confirmedAtText = confirmedAtText,
    )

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
    ASSET("资产账户", AccountKind.ASSET),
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
    val active: Boolean = true,
    val currencyPrecision: Int? = null,
)

data class DarkImportCategoryOption(
    val categoryId: CategoryId,
    val label: String,
)

data class DarkImportRefundOriginalOption(
    val transactionId: String,
    val label: String,
)

sealed interface DarkImportRefundOptionsResult {
    data class Loaded(
        val options: List<DarkImportRefundOriginalOption>,
    ) : DarkImportRefundOptionsResult

    data class Unavailable(
        val message: String,
    ) : DarkImportRefundOptionsResult
}

// ---- Round 4.6: wide-entry fallback helpers (pure, shared by Step 1, Step 2 and 待确认) ----

internal fun darkActiveAssetAccounts(accounts: List<DarkImportAccountOption>): List<DarkImportAccountOption> = accounts.filter { it.kind == AccountKind.ASSET && it.active }

/**
 * The safe platform default asset account: only `ASSET && active` accounts qualify. 微信 prefers
 * 微信零钱/微信, 支付宝 prefers 支付宝, then the first asset account already bound in this session,
 * then the first active asset account.
 */
internal fun darkPlatformDefaultAssetAccount(
    formatId: String?,
    accounts: List<DarkImportAccountOption>,
    sessionBoundAssetAccountIds: List<AccountId> = emptyList(),
): AccountId? {
    val activeAssets = darkActiveAssetAccounts(accounts)
    if (activeAssets.isEmpty()) return null
    val preferredNames =
        when {
            darkImportFormatIsWechat(formatId) -> listOf("微信零钱", "微信")
            darkImportFormatIsAlipay(formatId) -> listOf("支付宝")
            else -> emptyList()
        }
    preferredNames.forEach { name ->
        activeAssets.firstOrNull { it.label.contains(name) }?.let { return it.accountId }
    }
    sessionBoundAssetAccountIds.forEach { accountId ->
        activeAssets.firstOrNull { it.accountId == accountId }?.let { return it.accountId }
    }
    return activeAssets.first().accountId
}

private fun darkImportFormatToken(formatId: String?): String = formatId?.trim()?.lowercase().orEmpty()

internal fun darkImportFormatIsWechat(formatId: String?): Boolean = darkImportFormatToken(formatId).contains("wechat")

private fun darkImportFormatIsAlipay(formatId: String?): Boolean = darkImportFormatToken(formatId).contains("alipay")

internal fun darkFallbackCategoryIdForDirection(
    directionToken: String?,
    fallbackCategories: ImportFallbackCategories,
    expenseCategories: List<DarkImportCategoryOption>,
    incomeCategories: List<DarkImportCategoryOption>,
): CategoryId? =
    when (directionToken) {
        "out" -> fallbackCategories.other(CategoryKind.EXPENSE) ?: expenseCategories.firstOrNull()?.categoryId
        "in" -> fallbackCategories.other(CategoryKind.INCOME) ?: incomeCategories.firstOrNull()?.categoryId
        else -> null
    }

/**
 * Step 2 / 待确认 wide-entry fill: for confirmable or route-preappend-able non-transfer rows that
 * still lack a funding account or category, seed the platform default active asset account and the
 * direction's fallback category (else the first active category). Transfer rows only get
 * direction-safe leg prefills from the platform's own accounts (WeChat balance / linked bank /
 * 零钱通, never the same account on both legs) and never a fallback category; the result is only a
 * default draft — the caller never marks these candidates as user-edited.
 */
internal fun darkApplyPlatformImportFallbacks(
    rows: List<ImportReviewRow>,
    drafts: Map<ImportCandidateId, ImportDecisionDraft>,
    accounts: List<DarkImportAccountOption>,
    expenseCategories: List<DarkImportCategoryOption>,
    incomeCategories: List<DarkImportCategoryOption>,
    fallbackCategories: ImportFallbackCategories,
    formatId: String?,
    savedDrafts: Map<ImportCandidateId, ImportDecisionDraft> = emptyMap(),
    sessionBoundAssetAccountIds: List<AccountId> = emptyList(),
    preferredFundingAccountId: AccountId? = null,
    accountMappings: Map<String, AccountId> = emptyMap(),
): Map<ImportCandidateId, ImportDecisionDraft> {
    val activeAssets = darkActiveAssetAccounts(accounts)
    val activeAssetIds = activeAssets.map { it.accountId }.toSet()
    val validPreferred = preferredFundingAccountId?.takeIf { it in activeAssetIds }
    val wechatBalanceId = darkActiveWechatBalanceAccountId(activeAssets)
    val feeExpenseCategoryId =
        fallbackCategories.transferFeeExpenseCategoryId
            ?: expenseCategories
                .firstOrNull { option ->
                    val label = option.label.trim()
                    label == "手续费" || label == "转账手续费"
                }?.categoryId
    val result = LinkedHashMap<ImportCandidateId, ImportDecisionDraft>()
    result.putAll(drafts)
    for (row in rows) {
        if (row.route != null) continue
        val selectable = runCatching { classifyImportCandidate(row).selectable }.getOrDefault(false)
        val needsPreAppend = runCatching { importBatchNeedsRoutePreAppend(row) }.getOrDefault(false)
        if (!selectable && !needsPreAppend) continue
        val effectiveFormat = row.sessionFormatId?.takeIf { it.isNotBlank() } ?: formatId
        val savedDraft = savedDrafts[row.candidateId]
        var draft = result[row.candidateId] ?: savedDraft ?: ImportDecisionDraft()
        if (row.candidateKind == "transfer_flow") {
            if (!darkImportFormatIsWechat(effectiveFormat)) continue
            val itemText =
                row.readableFields
                    ?.itemText
                    ?.trim()
                    .orEmpty()
            val paymentText =
                row.readableFields
                    ?.paymentMethodText
                    ?.trim()
                    .orEmpty()
            val linkKey =
                row.readableFields
                    ?.accountLinkKey
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() && it != "/" }
            if (itemText.contains("零钱通") || paymentText.contains("零钱通")) {
                val qianbaoAccountId =
                    accountMappings["零钱通"]?.takeIf { it in activeAssetIds }
                        ?: activeAssets.firstOrNull { it.label.trim() == "零钱通" }?.accountId
                val linkedAccountId = linkKey?.let { accountMappings[it] }?.takeIf { it in activeAssetIds }
                val (defaultFrom, defaultTo) =
                    when (row.directionToken) {
                        "out" -> linkedAccountId?.takeIf { it != qianbaoAccountId } to qianbaoAccountId
                        "in" -> qianbaoAccountId to linkedAccountId?.takeIf { it != qianbaoAccountId }
                        else -> continue
                    }
                val nextFrom = draft.fromAccountId ?: defaultFrom
                val nextTo = draft.toAccountId ?: defaultTo
                // Partial prefill is intentional: only the resolved 零钱通 account and an explicitly
                // linked leg are used. An unlinked row (e.g. a bank-funded 零钱通 transfer whose
                // payment method is "/") leaves its other leg null instead of guessing 微信零钱.
                if (
                    (nextFrom != null || nextTo != null) &&
                    (nextFrom == null || nextTo == null || nextFrom != nextTo)
                ) {
                    result[row.candidateId] = draft.copy(fromAccountId = nextFrom, toAccountId = nextTo)
                }
                continue
            }
            val balanceId = wechatBalanceId ?: continue
            val resolvedLinkKey = linkKey ?: continue
            val mappedBankId = accountMappings[resolvedLinkKey]?.takeIf { it in activeAssetIds } ?: continue
            if (mappedBankId == balanceId) continue
            val (defaultFrom, defaultTo) =
                when (row.directionToken) {
                    "out" -> balanceId to mappedBankId
                    "in" -> mappedBankId to balanceId
                    else -> continue
                }
            val nextFrom = draft.fromAccountId ?: defaultFrom
            val nextTo = draft.toAccountId ?: defaultTo
            if (nextFrom != nextTo) {
                result[row.candidateId] = draft.copy(fromAccountId = nextFrom, toAccountId = nextTo)
            }
            continue
        }
        val isTransferFeeExpense =
            row.candidateKind == "ordinary_flow" &&
                row.directionToken == "out" &&
                row.sessionReviewMarker?.contains("transfer-fee") == true
        if (isTransferFeeExpense && savedDraft?.fundingAccountId == null) {
            val feeFundingAccountId =
                accountMappings["零钱"]?.takeIf { it in activeAssetIds }
                    ?: wechatBalanceId?.takeIf { darkImportFormatIsWechat(effectiveFormat) }
            if (feeFundingAccountId != null && draft.fundingAccountId == null) {
                draft = draft.copy(fundingAccountId = feeFundingAccountId)
            }
        }
        if (draft.fundingAccountId == null) {
            val fundingAccountId =
                validPreferred
                    ?: darkWechatUnlinkedIncomeAccount(row, formatId, activeAssets)
                    ?: darkPlatformDefaultAssetAccount(
                        formatId = row.sessionFormatId?.takeIf { it.isNotBlank() } ?: formatId,
                        accounts = accounts,
                        sessionBoundAssetAccountIds = sessionBoundAssetAccountIds,
                    )
            if (fundingAccountId != null) draft = draft.copy(fundingAccountId = fundingAccountId)
        }
        if (isTransferFeeExpense && savedDraft?.categoryId == null && feeExpenseCategoryId != null) {
            if (draft.categoryId == null) {
                draft = draft.copy(categoryId = feeExpenseCategoryId)
            }
        }
        if (draft.categoryId == null) {
            val categoryId =
                darkFallbackCategoryIdForDirection(
                    directionToken = row.directionToken,
                    fallbackCategories = fallbackCategories,
                    expenseCategories = expenseCategories,
                    incomeCategories = incomeCategories,
                )
            if (categoryId != null) draft = draft.copy(categoryId = categoryId)
        }
        result[row.candidateId] = draft
    }
    return result
}

private fun darkActiveWechatBalanceAccountId(activeAssets: List<DarkImportAccountOption>): AccountId? =
    activeAssets.firstOrNull { it.label.trim() == "微信零钱" }?.accountId
        ?: activeAssets.firstOrNull { it.label.contains("微信零钱") }?.accountId
        ?: activeAssets.firstOrNull { it.label.trim() == "零钱" }?.accountId

private fun darkWechatUnlinkedIncomeAccount(
    row: ImportReviewRow,
    formatId: String?,
    activeAssets: List<DarkImportAccountOption>,
): AccountId? {
    if (row.directionToken != "in") return null
    val effectiveFormat = row.sessionFormatId?.takeIf { it.isNotBlank() } ?: formatId
    if (!darkImportFormatIsWechat(effectiveFormat)) return null
    val rawKey =
        row.readableFields
            ?.accountLinkKey
            ?.trim()
            .orEmpty()
    if (rawKey.isNotEmpty() && rawKey != "/") return null
    return activeAssets.firstOrNull { it.label.trim() == "微信零钱" }?.accountId
        ?: activeAssets.firstOrNull { it.label.contains("微信零钱") }?.accountId
}

internal fun darkShanghaiYearMonthOf(occurredAt: String?): YearMonth? {
    if (occurredAt.isNullOrBlank()) return null
    val instant = runCatching { Instant.parse(occurredAt) }.getOrNull() ?: return null
    val date = instant.toLocalDateTime(occurredAtTimeZone).date
    return YearMonth(date.year, date.monthNumber)
}

internal fun darkLatestShanghaiYearMonth(rows: List<ImportReviewRow>): YearMonth? = rows.mapNotNull { darkShanghaiYearMonthOf(it.occurredAt) }.maxOrNull()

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
    val confirmedAtText: String = "",
    val assetLegAmountText: String = "",
    val creditLegAmountText: String = "",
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
    val selectable: Boolean = status == DarkImportCandidateStatus.CONFIRMABLE,
    val needsRoutePreAppend: Boolean = false,
    /**
     * The prefill decision computed WITHOUT the saved draft layer; restoration compares a
     * persisted draft against this value instead of the merged default so manual account/category
     * edits are not silently misclassified. Null falls back to [defaultDecision].
     */
    val baseDefaultDecision: DarkImportConfirmDecision? = null,
) {
    val canConfirm: Boolean get() = status == DarkImportCandidateStatus.CONFIRMABLE
}

internal const val DARK_IMPORT_SAME_MINUTE_TRANSFER_HINT: String = "同分钟同金额转账，请核对是否重复"

private data class DarkImportTransferDuplicateKey(
    val year: Int,
    val month: Int,
    val day: Int,
    val hour: Int,
    val minute: Int,
    val amountMinor: Long,
    val currencyCode: String,
)

/**
 * Non-blocking same-minute/same-amount transfer hint: groups transfer_flow rows by the minute of
 * occurredAt (in the display timezone) plus amountMinor and currencyCode, returning every candidate
 * in a group of two or more. This is display guidance only and never changes dedup or selection.
 */
internal fun darkSameMinuteSameAmountTransferCandidateIds(
    rows: List<ImportReviewRow>,
): Set<ImportCandidateId> {
    val groups = LinkedHashMap<DarkImportTransferDuplicateKey, MutableList<ImportCandidateId>>()
    for (row in rows) {
        if (row.candidateKind != "transfer_flow") continue
        val occurredAt = row.occurredAt?.takeIf { it.isNotBlank() } ?: continue
        val instant = runCatching { Instant.parse(occurredAt) }.getOrNull() ?: continue
        val amountMinor = row.amountMinor ?: continue
        val currencyCode = row.currencyCode?.trim()?.takeIf { it.isNotEmpty() } ?: continue
        val local = instant.toLocalDateTime(occurredAtTimeZone)
        val key =
            DarkImportTransferDuplicateKey(
                year = local.year,
                month = local.monthNumber,
                day = local.dayOfMonth,
                hour = local.hour,
                minute = local.minute,
                amountMinor = amountMinor,
                currencyCode = currencyCode,
            )
        groups.getOrPut(key) { mutableListOf() }.add(row.candidateId)
    }
    val duplicateIds = LinkedHashSet<ImportCandidateId>()
    for (ids in groups.values) {
        if (ids.size >= 2) duplicateIds.addAll(ids)
    }
    return duplicateIds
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
        val routeRequestId: ImportRequestId? = null,
        val routePreAppendUnknown: Boolean = routeRequestId != null,
    ) : DarkImportConfirmResult
}

sealed interface DarkImportIgnoreResult {
    data object Ignored : DarkImportIgnoreResult

    data class Failed(
        val message: String,
    ) : DarkImportIgnoreResult
}

// ---- Feature #6A: import-session management & whole-batch undo seam ----

public const val DARK_IMPORT_SESSION_PAGE_SIZE: Int = 20

internal const val DARK_IMPORT_SESSION_UNAVAILABLE_MESSAGE = "当前版本暂不支持导入记录管理"
internal const val DARK_IMPORT_SESSION_READ_FAILED_MESSAGE = "导入记录读取失败，请稍后再试"
internal const val DARK_IMPORT_SESSION_DETAIL_READ_FAILED_MESSAGE = "导入记录详情读取失败，请稍后再试"
internal const val DARK_IMPORT_SESSION_UNDO_PREVIEW_FAILED_MESSAGE = "整批撤销校验失败，请稍后再试"
internal const val DARK_IMPORT_SESSION_UNDO_UNAVAILABLE_MESSAGE = "当前版本暂不支持整批撤销"
internal const val DARK_IMPORT_UNKNOWN_SAFETY_WARNING = "提交结果尚未确认，请先点「核对状态」，不要重复提交。"
internal const val DARK_IMPORT_SESSION_UNDO_UNKNOWN_MESSAGE = DARK_IMPORT_UNKNOWN_SAFETY_WARNING
internal const val DARK_IMPORT_SESSION_UNDO_FAILED_MESSAGE = "整批撤销失败，请稍后再试"
internal const val DARK_IMPORT_GENERATION_CHANGED_MESSAGE = "账本数据已更新，请重新读取后再试"
internal const val DARK_IMPORT_STALE_PREVIEW_MESSAGE = "账本已更新，本次提交未发出，请重新读取后再试"
internal const val DARK_IMPORT_LEDGER_CHANGED_MESSAGE = "当前账本已切换，请切回原账本后再核对状态"
internal const val DARK_IMPORT_SESSION_UNDO_CANCELLED_MESSAGE = "已取消提交，未发出请求，请重新确认"
internal const val DARK_ROUTE_REPLACEMENT_CANCELLED_MESSAGE = "已取消提交，未发出请求，请重新确认"

sealed interface DarkImportSessionsResult {
    data class Loaded(
        val sessions: List<ImportSessionListItem>,
        val nextAfterInputRef: String?,
        val generation: Generation? = null,
    ) : DarkImportSessionsResult

    data class Unavailable(
        val message: String,
    ) : DarkImportSessionsResult
}

sealed interface DarkImportSessionDetailResult {
    data class Found(
        val detail: ImportSessionDetail,
        val generation: Generation? = null,
    ) : DarkImportSessionDetailResult

    data object Absent : DarkImportSessionDetailResult

    data class Unavailable(
        val message: String,
    ) : DarkImportSessionDetailResult
}

sealed interface DarkImportSessionUndoPreviewResult {
    data class Loaded(
        val preview: ImportSessionUndoPreviewResult,
        val previewGeneration: Generation? = null,
    ) : DarkImportSessionUndoPreviewResult

    data class Unavailable(
        val message: String,
    ) : DarkImportSessionUndoPreviewResult
}

sealed interface DarkImportSessionUndoExecutionResult {
    data class Completed(
        val result: ImportSessionUndoResult,
        val executionGeneration: Generation? = null,
    ) : DarkImportSessionUndoExecutionResult

    data class UnknownCommit(
        val savedRequest: ImportSessionUndoRequest,
        val message: String,
        val diagnostic: String? = null,
    ) : DarkImportSessionUndoExecutionResult

    /** The runtime proved nothing was sent (not Ready, the ledger changed, or the commit use case is unwired). */
    data class NotSent(
        val message: String,
    ) : DarkImportSessionUndoExecutionResult

    /** The preview generation was stale BEFORE any command ran: proven zero writes. */
    data class StalePreview(
        val message: String = DARK_IMPORT_STALE_PREVIEW_MESSAGE,
    ) : DarkImportSessionUndoExecutionResult
}

// ---- Feature #6B: confirmed import route-replacement seam ----

public const val DARK_ROUTE_REPLACEMENT_REFUND_PAGE_SIZE: Int = 50

internal const val DARK_ROUTE_REPLACEMENT_UNAVAILABLE_MESSAGE = "当前版本暂不支持修改入账方式"
internal const val DARK_ROUTE_REPLACEMENT_PREVIEW_FAILED_MESSAGE = "入账方式预览读取失败，请稍后再试"
internal const val DARK_ROUTE_REPLACEMENT_REFUND_READ_FAILED_MESSAGE = "可退交易读取失败，请重试"
internal const val DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE = DARK_IMPORT_UNKNOWN_SAFETY_WARNING

sealed interface DarkRouteReplacementPreviewResult {
    data class Available(
        val preview: ImportRouteReplacementPreview,
        val transferAccounts: List<PaymentAccountOption> = emptyList(),
        val transferAccountsUnavailable: Boolean = false,
        val previewGeneration: Generation? = null,
    ) : DarkRouteReplacementPreviewResult

    data class NotOffered(
        val reason: ImportRouteReplacementPreviewReason,
    ) : DarkRouteReplacementPreviewResult

    data class InvalidRead(
        val reason: ImportRouteReplacementPreviewFailure = ImportRouteReplacementPreviewFailure.LEDGER_READ_UNAVAILABLE,
        val message: String = DARK_ROUTE_REPLACEMENT_PREVIEW_FAILED_MESSAGE,
    ) : DarkRouteReplacementPreviewResult
}

sealed interface DarkRouteReplacementRefundCandidatesResult {
    data class Loaded(
        val candidates: List<ManualRefundCandidate>,
        val hasMore: Boolean,
    ) : DarkRouteReplacementRefundCandidatesResult

    data class Unavailable(
        val message: String,
    ) : DarkRouteReplacementRefundCandidatesResult
}

sealed interface DarkRouteReplacementExecutionResult {
    data class Completed(
        val result: ImportRouteReplacementResult,
        val executionGeneration: Generation? = null,
    ) : DarkRouteReplacementExecutionResult

    data class UnknownCommit(
        val savedRequest: ImportRouteReplacementRequest,
        val message: String,
        val diagnostic: String? = null,
    ) : DarkRouteReplacementExecutionResult

    /** The runtime proved nothing was sent (not Ready, the ledger changed, or the commit use case is unwired). */
    data class NotSent(
        val message: String,
    ) : DarkRouteReplacementExecutionResult

    /** The preview generation was stale BEFORE any command ran: proven zero writes. */
    data class StalePreview(
        val message: String = DARK_IMPORT_STALE_PREVIEW_MESSAGE,
    ) : DarkRouteReplacementExecutionResult
}

/** Structured key for write-success callback dedup (never a delimiter-joined string). */
internal data class RouteReplacementNotificationKey(
    val ledgerId: LedgerId,
    val requestId: ImportRequestId,
)

/** Thread-safe dispatch-phase marker shared between the gateway callback and controller. */
internal class DarkDispatchTracker {
    @Volatile
    var dispatched: Boolean = false
        private set

    fun markDispatched() {
        dispatched = true
    }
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

    /**
     * Replays an unresolved candidate through the right check path. When the unknown outcome came
     * from the route pre-append leg, the route result must be re-read first and a formal confirm is
     * never executed from the stale pre-append request. Implementations without route wiring keep
     * the old replay behavior.
     */
    suspend fun recheckUnknownCandidate(
        candidateId: ImportCandidateId,
        decision: DarkImportConfirmDecision,
        existingRequest: ImportCandidateConfirmRequest,
        routeRequestId: ImportRequestId? = null,
        routePreAppendUnknown: Boolean = false,
    ): DarkImportConfirmResult =
        if (routePreAppendUnknown || routeRequestId != null) {
            DarkImportConfirmResult.UnknownCommit(
                savedRequest = existingRequest,
                message = DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE,
                routeRequestId = routeRequestId,
                routePreAppendUnknown = true,
            )
        } else {
            confirmCandidate(candidateId, decision, existingRequest = existingRequest)
        }

    suspend fun ignoreCandidate(
        candidateId: ImportCandidateId,
        item: DarkImportCandidateItem,
    ): DarkImportIgnoreResult

    // ---- Round 4.5 three-step import seam; defaults keep pre-Round-4.5 fakes source-compatible ----

    suspend fun loadAccountLinks(sessionInputRef: String): DarkImportAccountLinksResult = DarkImportAccountLinksResult.Loaded(links = emptyList(), accounts = emptyList(), unlinkedRowCount = 0)

    suspend fun saveAccountLink(
        formatId: String,
        accountLinkKey: String,
        accountId: AccountId,
    ): DarkImportLinkWriteResult = DarkImportLinkWriteResult.Failed("当前版本暂不支持账户关联")

    suspend fun createAndLinkAccount(
        formatId: String,
        accountLinkKey: String,
        name: String,
        kind: AccountKind,
    ): DarkImportLinkWriteResult = DarkImportLinkWriteResult.Failed("当前版本暂不支持新建账户")

    suspend fun loadPreviewSession(
        sessionInputRef: String,
        formatId: String,
    ): DarkImportPreviewResult =
        when (val page = loadPendingCandidates(sessionInputRef, null)) {
            is DarkImportPendingPageResult.Loaded ->
                DarkImportPreviewResult.Loaded(
                    DarkImportPreviewSession(
                        sessionInputRef = sessionInputRef,
                        formatId = formatId,
                        items = page.items,
                        accounts = page.accounts,
                        expenseCategories = page.expenseCategories,
                        incomeCategories = page.incomeCategories,
                        nextAfterCandidateId = page.nextAfterCandidateId,
                    ),
                )

            is DarkImportPendingPageResult.Unavailable ->
                DarkImportPreviewResult.Unavailable(page.message)
        }

    /**
     * Step 2 overload carrying the Step 1 「未标明支付方式默认账户」 choice. The default keeps
     * pre-Round-4.6 fakes source-compatible and falls back to the two-argument read.
     */
    suspend fun loadPreviewSession(
        sessionInputRef: String,
        formatId: String,
        preferredFundingAccountId: AccountId?,
    ): DarkImportPreviewResult = loadPreviewSession(sessionInputRef, formatId)

    suspend fun confirmBatch(
        sessionInputRef: String,
        formatId: String,
        candidateIds: Set<ImportCandidateId>,
        decisions: Map<ImportCandidateId, DarkImportConfirmDecision>,
        existingItems: List<ImportBatchItem>? = null,
        confirmedAt: String? = null,
        userEditedCategoryCandidateIds: Set<ImportCandidateId> = emptySet(),
        fallbackCategoryIds: Set<CategoryId> = emptySet(),
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): DarkImportBatchResult = DarkImportBatchResult.Unavailable("当前版本暂不支持批量导入")

    suspend fun recheckUnknownBatchItem(
        item: ImportBatchItem,
        decisions: Map<ImportCandidateId, DarkImportConfirmDecision>,
        confirmedAt: String,
    ): DarkImportUnknownCheckResult = DarkImportUnknownCheckResult.StillUnknown("当前版本暂不支持核对状态")

    // ---- Batch 2A state restore / persistence seam; defaults keep older fakes source-compatible ----

    /** Refundable original-transaction choices for a credit refund candidate; empty when unwired. */
    suspend fun loadRefundOriginalOptions(): List<DarkImportRefundOriginalOption> = emptyList()

    /** Typed refund-candidate read: distinguishes a failed read from a genuinely empty list. */
    suspend fun loadRefundOriginalOptionsResult(): DarkImportRefundOptionsResult = DarkImportRefundOptionsResult.Loaded(loadRefundOriginalOptions())

    /**
     * Takes the retained shared source for [deliveryId] (one-shot) as a neutral picked file so
     * the dark import flow reuses the existing bounded read and intake without launching SAF.
     * Null means the source expired/was revoked or the harness is unwired.
     */
    suspend fun takeSharedImportFile(deliveryId: String): PickedImportFile? = null

    /** Releases a retained-but-unused shared source when the user abandons the import. */
    fun releaseSharedImport(deliveryId: String) {}

    /** Reads the persisted decision drafts for one restored session; absent ports return empty. */
    suspend fun loadSavedDecisionDrafts(
        sessionInputRef: String,
        items: List<DarkImportCandidateItem>,
    ): Map<ImportCandidateId, DarkImportConfirmDecision> = emptyMap()

    /** Persists one candidate's latest decision draft; false when unwired or the write did not land. */
    suspend fun saveDecisionDraft(
        item: DarkImportCandidateItem,
        decision: DarkImportConfirmDecision,
    ): Boolean = false

    /** Reads explicit session-row selection overrides for one restored session. */
    suspend fun loadSessionSelectionOverrides(
        sessionInputRef: String,
        items: List<DarkImportCandidateItem>,
    ): Map<ImportCandidateId, Boolean> = emptyMap()

    /** Persists one explicit session-row selection override; false when unwired or not recorded. */
    suspend fun saveSessionSelectionOverride(
        item: DarkImportCandidateItem,
        selected: Boolean,
    ): Boolean = false

    /**
     * M-04: reads one candidate's row/candidate metadata independently of the paginated pending
     * list so a dirty draft/selection that fell out of the current page can still be flushed
     * instead of permanently blocking exit. Null when the candidate is genuinely unavailable.
     */
    suspend fun loadCandidateForFlush(
        sessionInputRef: String?,
        formatId: String?,
        candidateId: ImportCandidateId,
    ): DarkImportCandidateItem? = null

    val templateDownloadAvailable: Boolean
        get() = false

    fun launchTemplateDownload(): Boolean = false

    fun subscribeTemplateResults(listener: (ImportTemplateDownloadResult) -> Unit): () -> Unit = {}

    // ---- Feature #6: availability flags & shared read-only context; defaults keep old fakes compatible ----

    /** The import-session management list and whole-batch undo surface is fully wired. */
    val sessionManagementAvailable: Boolean
        get() = false

    /** The confirmed import route-replacement surface (preview + commit + recovery) is fully wired. */
    val routeReplacementAvailable: Boolean
        get() = false

    /** The ledger the current runtime serves, or null when the composition is not ready yet. */
    val ledgerId: LedgerId?
        get() = null

    /**
     * Whether [generation] is still the active runtime graph generation. Fakes/legacy gateways
     * that never captured a runtime generation answer `true`; the production lease gateway checks
     * the owner's active generation and fails closed for a missing/superseded capture.
     */
    fun isCurrentGeneration(generation: Generation?): Boolean = true

    /** The audit instant text the facade clock reports, or null when unavailable (fail closed). */
    fun currentTimeText(): String? = null

    // ---- Feature #6A: import-session management & whole-batch undo ----

    suspend fun loadImportSessions(
        pageSize: Int = DARK_IMPORT_SESSION_PAGE_SIZE,
        afterInputRef: String? = null,
    ): DarkImportSessionsResult = DarkImportSessionsResult.Unavailable(DARK_IMPORT_SESSION_UNAVAILABLE_MESSAGE)

    suspend fun loadImportSessionDetail(inputRef: String): DarkImportSessionDetailResult = DarkImportSessionDetailResult.Unavailable(DARK_IMPORT_SESSION_UNAVAILABLE_MESSAGE)

    suspend fun previewImportSessionUndo(inputRef: String): DarkImportSessionUndoPreviewResult = DarkImportSessionUndoPreviewResult.Unavailable(DARK_IMPORT_SESSION_UNAVAILABLE_MESSAGE)

    fun nextImportSessionUndoRequestId(): String? = null

    suspend fun executeImportSessionUndo(request: ImportSessionUndoRequest): DarkImportSessionUndoExecutionResult = DarkImportSessionUndoExecutionResult.NotSent(DARK_IMPORT_SESSION_UNDO_UNAVAILABLE_MESSAGE)

    /**
     * Generation-guarded undo commit/recheck. A pre-dispatch generation mismatch is a proven
     * zero-write [DarkImportSessionUndoExecutionResult.StalePreview]; a generation change AFTER
     * dispatch is [DarkImportSessionUndoExecutionResult.UnknownCommit] retaining [request].
     * Older gateways without generation capture keep the legacy [executeImportSessionUndo] behavior.
     */
    suspend fun executeImportSessionUndoAt(
        request: ImportSessionUndoRequest,
        expectedGeneration: Generation?,
    ): DarkImportSessionUndoExecutionResult = executeImportSessionUndo(request)

    /**
     * Dispatch-boundary-aware variant: [onDispatched] fires immediately before the command port
     * is invoked, so the controller can prove a cancellation before it was never sent. The
     * default keeps legacy gateways source-compatible (they are treated as pre-dispatch until
     * they opt in).
     */
    suspend fun executeImportSessionUndoAt(
        request: ImportSessionUndoRequest,
        expectedGeneration: Generation?,
        onDispatched: () -> Unit,
    ): DarkImportSessionUndoExecutionResult = executeImportSessionUndoAt(request, expectedGeneration)

    // ---- Feature #6B: confirmed import route replacement ----

    suspend fun previewRouteReplacement(transactionId: TransactionId): DarkRouteReplacementPreviewResult =
        DarkRouteReplacementPreviewResult.InvalidRead(
            reason = ImportRouteReplacementPreviewFailure.LEDGER_READ_UNAVAILABLE,
            message = DARK_ROUTE_REPLACEMENT_UNAVAILABLE_MESSAGE,
        )

    suspend fun loadRouteReplacementRefundCandidates(
        pageSize: Int = DARK_ROUTE_REPLACEMENT_REFUND_PAGE_SIZE,
        pageOffset: Int = 0,
    ): DarkRouteReplacementRefundCandidatesResult = DarkRouteReplacementRefundCandidatesResult.Unavailable(DARK_ROUTE_REPLACEMENT_UNAVAILABLE_MESSAGE)

    fun nextRouteReplacementRequestId(): String? = null

    suspend fun executeRouteReplacement(request: ImportRouteReplacementRequest): DarkRouteReplacementExecutionResult = DarkRouteReplacementExecutionResult.NotSent(DARK_ROUTE_REPLACEMENT_UNAVAILABLE_MESSAGE)

    /**
     * Generation-guarded route-replacement commit. A pre-dispatch generation mismatch is a proven
     * zero-write [DarkRouteReplacementExecutionResult.StalePreview]; a generation change AFTER
     * dispatch is [DarkRouteReplacementExecutionResult.UnknownCommit] retaining [request].
     */
    suspend fun executeRouteReplacementAt(
        request: ImportRouteReplacementRequest,
        expectedGeneration: Generation?,
    ): DarkRouteReplacementExecutionResult = executeRouteReplacement(request)

    /**
     * Dispatch-boundary-aware variant: [onDispatched] fires immediately before the command port
     * is invoked so a cancellation before it is proven unsent.
     */
    suspend fun executeRouteReplacementAt(
        request: ImportRouteReplacementRequest,
        expectedGeneration: Generation?,
        onDispatched: () -> Unit,
    ): DarkRouteReplacementExecutionResult = executeRouteReplacementAt(request, expectedGeneration)

    suspend fun recheckRouteReplacement(retainedRequest: ImportRouteReplacementRequest): ImportRouteReplacementCommitResolution = ImportRouteReplacementCommitResolution.Unavailable

    /**
     * Ledger-identity read-only recheck. The production gateway resolves the frozen request on the
     * ledger named by the request even after a post-dispatch generation swap, and answers
     * [ImportRouteReplacementCommitResolution.Unavailable] (without touching the new ledger) when
     * a different ledger is active or the read lands on a superseded graph.
     */
    suspend fun recheckRouteReplacementAt(
        retainedRequest: ImportRouteReplacementRequest,
        expectedGeneration: Generation?,
    ): ImportRouteReplacementCommitResolution = recheckRouteReplacement(retainedRequest)
}

private const val DARK_IMPORT_BATCH_CHUNK_SIZE = 20

class LedgerLeaseDarkImportGateway(
    private val leaseScope: LedgerLeaseScope,
    private val onWriteSuccess: () -> Unit = {},
    // Test seam for the candidate-detail read boundary; production keeps null and reads through
    // facade.queryImportCandidateDetail. Never used to bypass any ledger authorization.
    private val candidateDetailBoundary: ((LedgerId, ImportCandidateId) -> ImportCandidateDetailResult)? = null,
) : DarkImportGateway {
    // Preserves the original route request id, authorization snapshot and expected route across
    // UI recheck calls even when the route pre-append outcome was unknown; keyed by ledger +
    // original confirm request id.
    private val routeUnknownRequests = MutableStateFlow<Map<String, DarkRouteUnknownSnapshot>>(emptyMap())

    // Positive stage proof: confirm request ids observed entering a formal confirm execution in
    // this gateway instance. Cache-missing replays without this proof stay fail-closed.
    private val formalConfirmAttempts = MutableStateFlow<Set<String>>(emptySet())

    // Receipts whose write-success callback already fired in this gateway instance. Structured
    // key + Mutex-guarded check-and-insert: atomic, never a delimiter-joined string collision.
    private val routeReplacementNotificationMutex = Mutex()
    private val routeReplacementWriteSuccessNotified = mutableSetOf<RouteReplacementNotificationKey>()

    private fun routeUnknownKey(
        ledgerId: LedgerId,
        confirmRequestId: ImportRequestId,
    ): String = "${ledgerId.value}:${confirmRequestId.value}"

    private fun markFormalConfirmAttempt(
        ledgerId: LedgerId,
        requestId: ImportRequestId,
    ) {
        val key = routeUnknownKey(ledgerId, requestId)
        formalConfirmAttempts.update { it + key }
    }

    private fun clearFormalConfirmAttempt(
        ledgerId: LedgerId,
        requestId: ImportRequestId,
    ) {
        val key = routeUnknownKey(ledgerId, requestId)
        formalConfirmAttempts.update { it - key }
    }

    private fun hasFormalConfirmAttempt(
        ledgerId: LedgerId,
        requestId: ImportRequestId,
    ): Boolean = formalConfirmAttempts.value.contains(routeUnknownKey(ledgerId, requestId))

    private fun queryCandidateDetailBoundary(
        facade: P503LedgerFacade,
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
    ): ImportCandidateDetailResult? =
        candidateDetailBoundary?.invoke(ledgerId, candidateId)
            ?: facade.queryImportCandidateDetail?.query(ledgerId, candidateId)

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

    override val templateDownloadAvailable: Boolean
        get() = leaseScope.importTemplateTargetPort != null

    override fun launchTemplateDownload(): Boolean {
        val port = leaseScope.importTemplateTargetPort ?: return false
        return try {
            port.writeTemplate()
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            false
        }
    }

    override fun subscribeTemplateResults(listener: (ImportTemplateDownloadResult) -> Unit): () -> Unit {
        val channel = leaseScope.importTemplateResultChannel ?: return {}
        channel.subscribe(listener)
        return { channel.subscribe(null) }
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
        } catch (cancelled: CancellationException) {
            throw cancelled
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
            } catch (cancelled: CancellationException) {
                throw cancelled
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
            } catch (cancelled: CancellationException) {
                throw cancelled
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
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    if (existingRequest != null) {
                        val routeKey =
                            routeUnknownKey(existingRequest.identity.ledgerId, existingRequest.identity.requestId)
                        val snapshot = routeUnknownRequests.value[routeKey]
                        DarkImportConfirmResult.UnknownCommit(
                            savedRequest = snapshot?.savedRequest ?: existingRequest,
                            message = if (snapshot != null) DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE else DARK_IMPORT_UNKNOWN_COMMIT_MESSAGE,
                            routeRequestId = snapshot?.routeRequestId,
                            routePreAppendUnknown = snapshot != null,
                        )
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

    override suspend fun recheckUnknownCandidate(
        candidateId: ImportCandidateId,
        decision: DarkImportConfirmDecision,
        existingRequest: ImportCandidateConfirmRequest,
        routeRequestId: ImportRequestId?,
        routePreAppendUnknown: Boolean,
    ): DarkImportConfirmResult {
        val result =
            withContext(Dispatchers.IO) {
                try {
                    when (
                        val outcome =
                            leaseScope.leased { facade, _ ->
                                if (routePreAppendUnknown || routeRequestId != null) {
                                    recheckRouteUnknownInLease(
                                        facade = facade,
                                        candidateId = candidateId,
                                        existingRequest = existingRequest,
                                        routeRequestId = routeRequestId,
                                    )
                                } else {
                                    confirmInLease(facade, candidateId, decision, existingRequest)
                                }
                            }
                    ) {
                        is LeaseOutcome.Completed -> outcome.value
                        LeaseOutcome.NotReady ->
                            DarkImportConfirmResult.UnknownCommit(
                                savedRequest = existingRequest,
                                message = if (routePreAppendUnknown) DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE else DARK_IMPORT_NOT_READY_MESSAGE,
                                routeRequestId = routeRequestId,
                                routePreAppendUnknown = routePreAppendUnknown,
                            )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportConfirmResult.UnknownCommit(
                        savedRequest = existingRequest,
                        message = if (routePreAppendUnknown) DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE else "暂时无法核对入账状态，请稍后再试",
                        routeRequestId = routeRequestId,
                        routePreAppendUnknown = routePreAppendUnknown,
                    )
                }
            }
        if (result is DarkImportConfirmResult.Accepted || result is DarkImportConfirmResult.NoChange) {
            onWriteSuccess()
        }
        return result
    }

    private fun rememberRouteUnknown(
        ledgerId: LedgerId,
        snapshot: DarkRouteUnknownSnapshot,
    ) {
        val key = routeUnknownKey(ledgerId, snapshot.confirmRequestId)
        routeUnknownRequests.update { current ->
            if (current[key] != null) current else current + (key to snapshot)
        }
    }

    private fun routeUnknownFailure(
        snapshot: DarkRouteUnknownSnapshot?,
        existingRequest: ImportCandidateConfirmRequest,
        message: String,
        routePreAppendUnknown: Boolean = true,
    ): DarkImportConfirmResult.UnknownCommit =
        DarkImportConfirmResult.UnknownCommit(
            savedRequest = snapshot?.savedRequest ?: existingRequest,
            message = message,
            routeRequestId = snapshot?.routeRequestId,
            routePreAppendUnknown = routePreAppendUnknown,
        )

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
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkImportIgnoreResult.Failed(DARK_IMPORT_IGNORE_FAILED_MESSAGE)
            }
        }

    override suspend fun loadAccountLinks(sessionInputRef: String): DarkImportAccountLinksResult =
        withContext(Dispatchers.IO) {
            try {
                when (val outcome = leaseScope.leased { facade, _ -> loadAccountLinksInLease(facade, sessionInputRef) }) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> DarkImportAccountLinksResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkImportAccountLinksResult.Unavailable("账户关联读取失败，请稍后再试")
            }
        }

    override suspend fun saveAccountLink(
        formatId: String,
        accountLinkKey: String,
        accountId: AccountId,
    ): DarkImportLinkWriteResult {
        val result =
            withContext(Dispatchers.IO) {
                try {
                    when (
                        val outcome =
                            leaseScope.leased { facade, _ ->
                                val write = facade.importAccountLinkWrite
                                if (write == null) {
                                    DarkImportLinkWriteResult.Failed("当前版本暂不支持账户关联")
                                } else {
                                    try {
                                        write.saveAccountMappings(
                                            ledgerId = facade.ledgerId,
                                            formatId = formatId,
                                            mappings = mapOf(accountLinkKey to accountId),
                                            updatedAt = facade.ledgerClock.now().toString(),
                                        )
                                        DarkImportLinkWriteResult.Saved(accountId)
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (failure: Exception) {
                                        DarkImportLinkWriteResult.Failed(DARK_IMPORT_ACCOUNT_LINK_FAILED_MESSAGE)
                                    }
                                }
                            }
                    ) {
                        is LeaseOutcome.Completed -> outcome.value
                        LeaseOutcome.NotReady -> DarkImportLinkWriteResult.Failed(DARK_IMPORT_NOT_READY_MESSAGE)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportLinkWriteResult.Failed(DARK_IMPORT_ACCOUNT_LINK_FAILED_MESSAGE)
                }
            }
        if (result is DarkImportLinkWriteResult.Saved) onWriteSuccess()
        return result
    }

    override suspend fun createAndLinkAccount(
        formatId: String,
        accountLinkKey: String,
        name: String,
        kind: AccountKind,
    ): DarkImportLinkWriteResult {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return DarkImportLinkWriteResult.Failed("请填写账户名称")
        val result =
            withContext(Dispatchers.IO) {
                try {
                    when (
                        val outcome =
                            leaseScope.leased { facade, _ ->
                                createAndLinkInLease(facade, formatId, accountLinkKey, trimmed, kind)
                            }
                    ) {
                        is LeaseOutcome.Completed -> outcome.value
                        LeaseOutcome.NotReady -> DarkImportLinkWriteResult.Failed(DARK_IMPORT_NOT_READY_MESSAGE)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportLinkWriteResult.Failed(DARK_IMPORT_CREATE_ACCOUNT_FAILED_MESSAGE)
                }
            }
        if (result is DarkImportLinkWriteResult.Saved) onWriteSuccess()
        return result
    }

    override suspend fun loadPreviewSession(
        sessionInputRef: String,
        formatId: String,
    ): DarkImportPreviewResult = loadPreviewSession(sessionInputRef, formatId, null)

    override suspend fun loadPreviewSession(
        sessionInputRef: String,
        formatId: String,
        preferredFundingAccountId: AccountId?,
    ): DarkImportPreviewResult =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leased { facade, _ ->
                            loadPreviewSessionInLease(facade, sessionInputRef, formatId, preferredFundingAccountId)
                        }
                ) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> DarkImportPreviewResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkImportPreviewResult.Unavailable(DARK_IMPORT_READ_FAILED_MESSAGE)
            }
        }

    override suspend fun loadRefundOriginalOptions(): List<DarkImportRefundOriginalOption> =
        when (val result = loadRefundOriginalOptionsResult()) {
            is DarkImportRefundOptionsResult.Loaded -> result.options
            is DarkImportRefundOptionsResult.Unavailable -> emptyList()
        }

    override suspend fun loadRefundOriginalOptionsResult(): DarkImportRefundOptionsResult =
        withContext(Dispatchers.IO) {
            try {
                when (val outcome = leaseScope.leased { facade, _ -> loadRefundOriginalOptionsInLease(facade) }) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> DarkImportRefundOptionsResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkImportRefundOptionsResult.Unavailable(DARK_IMPORT_REFUND_OPTIONS_FAILED_MESSAGE)
            }
        }

    override suspend fun takeSharedImportFile(deliveryId: String): PickedImportFile? =
        withContext(Dispatchers.IO) {
            val port = leaseScope.shareImportSource ?: return@withContext null
            try {
                port.take(deliveryId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        }

    override fun releaseSharedImport(deliveryId: String) {
        val port = leaseScope.shareImportSource ?: return
        try {
            port.release(deliveryId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Best-effort release of an abandoned retained source.
        }
    }

    override suspend fun loadSavedDecisionDrafts(
        sessionInputRef: String,
        items: List<DarkImportCandidateItem>,
    ): Map<ImportCandidateId, DarkImportConfirmDecision> =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leased { facade, _ ->
                            loadSavedDecisionDraftsInLease(facade, sessionInputRef, items)
                        }
                ) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> emptyMap()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                emptyMap()
            }
        }

    override suspend fun saveDecisionDraft(
        item: DarkImportCandidateItem,
        decision: DarkImportConfirmDecision,
    ): Boolean =
        withContext(Dispatchers.IO) {
            try {
                when (val outcome = leaseScope.leased { facade, _ -> saveDecisionDraftInLease(facade, item, decision) }) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> false
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                false
            }
        }

    override suspend fun loadSessionSelectionOverrides(
        sessionInputRef: String,
        items: List<DarkImportCandidateItem>,
    ): Map<ImportCandidateId, Boolean> =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leased { facade, _ ->
                            loadSessionSelectionOverridesInLease(facade, sessionInputRef, items)
                        }
                ) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> emptyMap()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                emptyMap()
            }
        }

    override suspend fun saveSessionSelectionOverride(
        item: DarkImportCandidateItem,
        selected: Boolean,
    ): Boolean =
        withContext(Dispatchers.IO) {
            try {
                when (val outcome = leaseScope.leased { facade, _ -> saveSessionSelectionInLease(facade, item, selected) }) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> false
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                false
            }
        }

    override suspend fun loadCandidateForFlush(
        sessionInputRef: String?,
        formatId: String?,
        candidateId: ImportCandidateId,
    ): DarkImportCandidateItem? =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leased { facade, _ ->
                            loadCandidateForFlushInLease(facade, candidateId)
                        }
                ) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        }

    // ---- Feature #6: availability, context and session management / route replacement ----

    override val sessionManagementAvailable: Boolean
        get() {
            val surfaces = leaseScope.surfaces
            return surfaces.importSessionManagement && surfaces.importSessionUndo
        }

    override val routeReplacementAvailable: Boolean
        get() {
            val surfaces = leaseScope.surfaces
            return surfaces.routeReplacement && surfaces.manualRefundCandidateRead
        }

    override val ledgerId: LedgerId?
        get() =
            try {
                leaseScope.ledgerId
            } catch (_: Exception) {
                null
            }

    override fun currentTimeText(): String? =
        try {
            leaseScope.ledgerClock.now().toString()
        } catch (_: Exception) {
            null
        }

    override fun nextImportSessionUndoRequestId(): String? = leaseScope.importSessionUndoRequestIdSource?.invoke()

    override fun nextRouteReplacementRequestId(): String? = leaseScope.importRouteReplacementRequestId()

    override suspend fun loadImportSessions(
        pageSize: Int,
        afterInputRef: String?,
    ): DarkImportSessionsResult {
        val loaded =
            withContext(Dispatchers.IO) {
                try {
                    when (
                        val outcome =
                            leaseScope.leasedCurrentGraph { facade, generation ->
                                val port = facade.importSessionManagement
                                if (port == null) {
                                    DarkImportSessionsResult.Unavailable(DARK_IMPORT_SESSION_UNAVAILABLE_MESSAGE)
                                } else {
                                    val size = if (pageSize > 0) pageSize.toLong() else DARK_IMPORT_SESSION_PAGE_SIZE.toLong()
                                    val cursor = afterInputRef?.takeIf { it.isNotEmpty() } ?: ""
                                    val page = port.loadSessionPage(facade.ledgerId, size, cursor)
                                    DarkImportSessionsResult.Loaded(
                                        sessions = page.sessions,
                                        nextAfterInputRef = page.nextAfterInputRef,
                                        generation = generation,
                                    )
                                }
                            }
                    ) {
                        LeaseOutcome.NotReady -> DarkImportSessionsResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)
                        is LeaseOutcome.Completed -> {
                            val value = outcome.value
                            if (value is DarkImportSessionsResult.Loaded && !leaseScope.isCurrentGeneration(outcome.generation)) {
                                DarkImportSessionsResult.Unavailable(DARK_IMPORT_GENERATION_CHANGED_MESSAGE)
                            } else {
                                value
                            }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportSessionsResult.Unavailable(DARK_IMPORT_SESSION_READ_FAILED_MESSAGE)
                }
            }
        return if (
            loaded is DarkImportSessionsResult.Loaded &&
            loaded.generation != null &&
            !leaseScope.isCurrentGeneration(loaded.generation)
        ) {
            DarkImportSessionsResult.Unavailable(DARK_IMPORT_GENERATION_CHANGED_MESSAGE)
        } else {
            loaded
        }
    }

    override suspend fun loadImportSessionDetail(inputRef: String): DarkImportSessionDetailResult {
        val loaded =
            withContext(Dispatchers.IO) {
                try {
                    when (
                        val outcome =
                            leaseScope.leasedCurrentGraph { facade, generation ->
                                val port = facade.importSessionManagement
                                if (port == null) {
                                    DarkImportSessionDetailResult.Unavailable(DARK_IMPORT_SESSION_UNAVAILABLE_MESSAGE)
                                } else {
                                    when (val detail = port.loadSessionDetail(facade.ledgerId, inputRef)) {
                                        null -> DarkImportSessionDetailResult.Absent
                                        else -> DarkImportSessionDetailResult.Found(detail, generation = generation)
                                    }
                                }
                            }
                    ) {
                        LeaseOutcome.NotReady -> DarkImportSessionDetailResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)
                        is LeaseOutcome.Completed -> {
                            val value = outcome.value
                            if (value is DarkImportSessionDetailResult.Found && !leaseScope.isCurrentGeneration(outcome.generation)) {
                                DarkImportSessionDetailResult.Unavailable(DARK_IMPORT_GENERATION_CHANGED_MESSAGE)
                            } else {
                                value
                            }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportSessionDetailResult.Unavailable(DARK_IMPORT_SESSION_DETAIL_READ_FAILED_MESSAGE)
                }
            }
        return if (
            loaded is DarkImportSessionDetailResult.Found &&
            loaded.generation != null &&
            !leaseScope.isCurrentGeneration(loaded.generation)
        ) {
            DarkImportSessionDetailResult.Unavailable(DARK_IMPORT_GENERATION_CHANGED_MESSAGE)
        } else {
            loaded
        }
    }

    override fun isCurrentGeneration(generation: Generation?): Boolean = leaseScope.isCurrentGeneration(generation)

    override suspend fun previewImportSessionUndo(inputRef: String): DarkImportSessionUndoPreviewResult =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedCurrentGraph { facade, generation ->
                            val useCase = facade.importSessionUndoPreview
                            if (useCase == null) {
                                DarkImportSessionUndoPreviewResult.Unavailable(DARK_IMPORT_SESSION_UNDO_UNAVAILABLE_MESSAGE)
                            } else {
                                DarkImportSessionUndoPreviewResult.Loaded(
                                    preview = useCase.execute(facade.ledgerId, inputRef),
                                    previewGeneration = generation,
                                )
                            }
                        }
                ) {
                    LeaseOutcome.NotReady -> DarkImportSessionUndoPreviewResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)
                    is LeaseOutcome.Completed -> {
                        val result = outcome.value
                        if (
                            result is DarkImportSessionUndoPreviewResult.Loaded &&
                            !leaseScope.isCurrentGeneration(outcome.generation)
                        ) {
                            DarkImportSessionUndoPreviewResult.Unavailable(DARK_IMPORT_GENERATION_CHANGED_MESSAGE)
                        } else {
                            result
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkImportSessionUndoPreviewResult.Unavailable(DARK_IMPORT_SESSION_UNDO_PREVIEW_FAILED_MESSAGE)
            }
        }

    override suspend fun executeImportSessionUndo(request: ImportSessionUndoRequest): DarkImportSessionUndoExecutionResult =
        executeImportSessionUndoAt(request, null) {}

    override suspend fun executeImportSessionUndoAt(
        request: ImportSessionUndoRequest,
        expectedGeneration: Generation?,
    ): DarkImportSessionUndoExecutionResult = executeImportSessionUndoAt(request, expectedGeneration) {}

    override suspend fun executeImportSessionUndoAt(
        request: ImportSessionUndoRequest,
        expectedGeneration: Generation?,
        onDispatched: () -> Unit,
    ): DarkImportSessionUndoExecutionResult {
        val raw =
            withContext(Dispatchers.IO) {
                try {
                    when (
                        val outcome =
                            leaseScope.leasedCurrentGraph { facade, generation ->
                                when {
                                    // A stale preview BEFORE dispatch is proven zero-write: never Unknown.
                                    expectedGeneration != null && generation != expectedGeneration ->
                                        DarkImportSessionUndoExecutionResult.StalePreview(DARK_IMPORT_STALE_PREVIEW_MESSAGE)

                                    // Never execute an unresolved request against a different ledger.
                                    facade.ledgerId != request.ledgerId ->
                                        DarkImportSessionUndoExecutionResult.NotSent(DARK_IMPORT_LEDGER_CHANGED_MESSAGE)

                                    else -> {
                                        val useCase = facade.importSessionUndoCommit
                                        if (useCase == null) {
                                            DarkImportSessionUndoExecutionResult.NotSent(DARK_IMPORT_SESSION_UNDO_UNAVAILABLE_MESSAGE)
                                        } else {
                                            onDispatched()
                                            DarkImportSessionUndoExecutionResult.Completed(
                                                result = useCase.execute(request),
                                                executionGeneration = generation,
                                            )
                                        }
                                    }
                                }
                            }
                    ) {
                        LeaseOutcome.NotReady ->
                            DarkImportSessionUndoExecutionResult.NotSent(DARK_IMPORT_NOT_READY_MESSAGE)
                        is LeaseOutcome.Completed -> {
                            val value = outcome.value
                            if (
                                value is DarkImportSessionUndoExecutionResult.Completed &&
                                !leaseScope.isCurrentGeneration(outcome.generation)
                            ) {
                                DarkImportSessionUndoExecutionResult.UnknownCommit(
                                    savedRequest = request,
                                    message = DARK_IMPORT_SESSION_UNDO_UNKNOWN_MESSAGE,
                                    diagnostic = DARK_IMPORT_GENERATION_CHANGED_MESSAGE,
                                )
                            } else {
                                value
                            }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportSessionUndoExecutionResult.UnknownCommit(request, DARK_IMPORT_SESSION_UNDO_UNKNOWN_MESSAGE)
                }
            }
        // Main-thread landing hop: re-verify the execution generation right before applying state
        // or firing the write-success callback on the current ledger graph.
        val result =
            if (
                raw is DarkImportSessionUndoExecutionResult.Completed &&
                raw.executionGeneration != null &&
                !leaseScope.isCurrentGeneration(raw.executionGeneration)
            ) {
                DarkImportSessionUndoExecutionResult.UnknownCommit(
                    savedRequest = request,
                    message = DARK_IMPORT_SESSION_UNDO_UNKNOWN_MESSAGE,
                    diagnostic = DARK_IMPORT_GENERATION_CHANGED_MESSAGE,
                )
            } else {
                raw
            }
        if (result is DarkImportSessionUndoExecutionResult.Completed) {
            val generationCurrent =
                result.executionGeneration?.let { leaseScope.isCurrentGeneration(it) } ?: true
            if (generationCurrent) {
                when (result.result) {
                    is ImportSessionUndoResult.Created,
                    is ImportSessionUndoResult.NoChange,
                    -> onWriteSuccess()

                    is ImportSessionUndoResult.Rejected,
                    is ImportSessionUndoResult.RequestIdentityConflict,
                    -> Unit
                }
            }
        }
        return result
    }

    override suspend fun previewRouteReplacement(transactionId: TransactionId): DarkRouteReplacementPreviewResult =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedCurrentGraph { facade, generation ->
                            val port = facade.importRouteReplacementPreview
                            if (port == null) {
                                DarkRouteReplacementPreviewResult.InvalidRead(
                                    reason = ImportRouteReplacementPreviewFailure.LEDGER_READ_UNAVAILABLE,
                                    message = DARK_ROUTE_REPLACEMENT_UNAVAILABLE_MESSAGE,
                                )
                            } else {
                                when (val result = port.preview(facade.ledgerId, transactionId)) {
                                    is ImportRouteReplacementPreviewResult.NotOffered ->
                                        DarkRouteReplacementPreviewResult.NotOffered(result.reason)

                                    is ImportRouteReplacementPreviewResult.InvalidRead ->
                                        DarkRouteReplacementPreviewResult.InvalidRead(result.reason)

                                    is ImportRouteReplacementPreviewResult.Available ->
                                        routeReplacementAvailablePreview(facade, result.preview, generation)
                                }
                            }
                        }
                ) {
                    LeaseOutcome.NotReady ->
                        DarkRouteReplacementPreviewResult.InvalidRead(
                            reason = ImportRouteReplacementPreviewFailure.LEDGER_READ_UNAVAILABLE,
                            message = DARK_IMPORT_NOT_READY_MESSAGE,
                        )
                    is LeaseOutcome.Completed -> {
                        val value = outcome.value
                        if (value is DarkRouteReplacementPreviewResult.Available && !leaseScope.isCurrentGeneration(outcome.generation)) {
                            DarkRouteReplacementPreviewResult.InvalidRead(
                                reason = ImportRouteReplacementPreviewFailure.LEDGER_READ_UNAVAILABLE,
                                message = DARK_IMPORT_GENERATION_CHANGED_MESSAGE,
                            )
                        } else {
                            value
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkRouteReplacementPreviewResult.InvalidRead(
                    reason = ImportRouteReplacementPreviewFailure.LEDGER_READ_UNAVAILABLE,
                    message = DARK_ROUTE_REPLACEMENT_PREVIEW_FAILED_MESSAGE,
                )
            }
        }

    private fun routeReplacementAvailablePreview(
        facade: P503LedgerFacade,
        preview: ImportRouteReplacementPreview,
        generation: Generation?,
    ): DarkRouteReplacementPreviewResult.Available {
        if (preview.offer !is ImportRouteReplacementPreviewOffer.CompleteOwnTransfer) {
            return DarkRouteReplacementPreviewResult.Available(
                preview = preview,
                transferAccounts = emptyList(),
                transferAccountsUnavailable = false,
                previewGeneration = generation,
            )
        }
        val accounts =
            if (!facade.transferOptionsWired) {
                null
            } else {
                try {
                    facade.transferOptionsProvider.queryOptionsOrNull()?.ownedAssetAccounts
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            }
        return DarkRouteReplacementPreviewResult.Available(
            preview = preview,
            transferAccounts = accounts.orEmpty(),
            transferAccountsUnavailable = accounts == null,
            previewGeneration = generation,
        )
    }

    override suspend fun loadRouteReplacementRefundCandidates(
        pageSize: Int,
        pageOffset: Int,
    ): DarkRouteReplacementRefundCandidatesResult =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedCurrentGraph { facade, _ ->
                            val port = facade.readManualRefundCandidates
                            if (port == null) {
                                DarkRouteReplacementRefundCandidatesResult.Unavailable(DARK_ROUTE_REPLACEMENT_UNAVAILABLE_MESSAGE)
                            } else {
                                val size = if (pageSize > 0) pageSize else DARK_ROUTE_REPLACEMENT_REFUND_PAGE_SIZE
                                val offset = if (pageOffset >= 0) pageOffset else 0
                                when (val page = port.readPage(facade.ledgerId, size, offset)) {
                                    is ManualRefundCandidatesResult.Loaded ->
                                        DarkRouteReplacementRefundCandidatesResult.Loaded(page.candidates, page.hasMore)

                                    ManualRefundCandidatesResult.Unavailable ->
                                        DarkRouteReplacementRefundCandidatesResult.Unavailable(DARK_ROUTE_REPLACEMENT_REFUND_READ_FAILED_MESSAGE)
                                }
                            }
                        }
                ) {
                    LeaseOutcome.NotReady ->
                        DarkRouteReplacementRefundCandidatesResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)
                    is LeaseOutcome.Completed ->
                        if (!leaseScope.isCurrentGeneration(outcome.generation)) {
                            DarkRouteReplacementRefundCandidatesResult.Unavailable(DARK_IMPORT_GENERATION_CHANGED_MESSAGE)
                        } else {
                            outcome.value
                        }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkRouteReplacementRefundCandidatesResult.Unavailable(DARK_ROUTE_REPLACEMENT_REFUND_READ_FAILED_MESSAGE)
            }
        }

    override suspend fun executeRouteReplacement(request: ImportRouteReplacementRequest): DarkRouteReplacementExecutionResult =
        executeRouteReplacementAt(request, null) {}

    override suspend fun executeRouteReplacementAt(
        request: ImportRouteReplacementRequest,
        expectedGeneration: Generation?,
    ): DarkRouteReplacementExecutionResult = executeRouteReplacementAt(request, expectedGeneration) {}

    override suspend fun executeRouteReplacementAt(
        request: ImportRouteReplacementRequest,
        expectedGeneration: Generation?,
        onDispatched: () -> Unit,
    ): DarkRouteReplacementExecutionResult {
        val raw =
            withContext(Dispatchers.IO) {
                try {
                    when (
                        val outcome =
                            leaseScope.leasedCurrentGraph { facade, generation ->
                                when {
                                    expectedGeneration != null && generation != expectedGeneration ->
                                        DarkRouteReplacementExecutionResult.StalePreview(DARK_IMPORT_STALE_PREVIEW_MESSAGE)

                                    facade.ledgerId != request.identity.ledgerId ->
                                        DarkRouteReplacementExecutionResult.NotSent(DARK_IMPORT_LEDGER_CHANGED_MESSAGE)

                                    else -> {
                                        val useCase = facade.replaceImportRoute
                                        val idSource = facade.importRouteReplacementIdSource
                                        if (useCase == null || idSource == null) {
                                            DarkRouteReplacementExecutionResult.NotSent(DARK_ROUTE_REPLACEMENT_UNAVAILABLE_MESSAGE)
                                        } else {
                                            onDispatched()
                                            DarkRouteReplacementExecutionResult.Completed(
                                                result = useCase.execute(request) { idSource.next() },
                                                executionGeneration = generation,
                                            )
                                        }
                                    }
                                }
                            }
                    ) {
                        LeaseOutcome.NotReady ->
                            DarkRouteReplacementExecutionResult.NotSent(DARK_IMPORT_NOT_READY_MESSAGE)
                        is LeaseOutcome.Completed -> {
                            val value = outcome.value
                            if (
                                value is DarkRouteReplacementExecutionResult.Completed &&
                                !leaseScope.isCurrentGeneration(outcome.generation)
                            ) {
                                DarkRouteReplacementExecutionResult.UnknownCommit(
                                    savedRequest = request,
                                    message = DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE,
                                    diagnostic = DARK_IMPORT_GENERATION_CHANGED_MESSAGE,
                                )
                            } else {
                                value
                            }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkRouteReplacementExecutionResult.UnknownCommit(request, DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE)
                }
            }
        // Main-thread landing hop: never apply a result or fire write success on a superseded graph.
        val result =
            if (
                raw is DarkRouteReplacementExecutionResult.Completed &&
                raw.executionGeneration != null &&
                !leaseScope.isCurrentGeneration(raw.executionGeneration)
            ) {
                DarkRouteReplacementExecutionResult.UnknownCommit(
                    savedRequest = request,
                    message = DARK_ROUTE_REPLACEMENT_UNKNOWN_MESSAGE,
                    diagnostic = DARK_IMPORT_GENERATION_CHANGED_MESSAGE,
                )
            } else {
                raw
            }
        if (result is DarkRouteReplacementExecutionResult.Completed) {
            val generationCurrent =
                result.executionGeneration?.let { leaseScope.isCurrentGeneration(it) } ?: true
            if (generationCurrent) {
                when (val routeResult = result.result) {
                    is ImportRouteReplacementResult.Replaced ->
                        notifyRouteReplacementWriteSuccess(request.identity.ledgerId, routeResult.receipt.requestId)

                    is ImportRouteReplacementResult.NoChange ->
                        notifyRouteReplacementWriteSuccess(request.identity.ledgerId, routeResult.receipt.requestId)

                    is ImportRouteReplacementResult.Rejected -> Unit
                }
            }
        }
        return result
    }

    override suspend fun recheckRouteReplacement(retainedRequest: ImportRouteReplacementRequest): ImportRouteReplacementCommitResolution =
        recheckRouteReplacementAt(retainedRequest, null)

    @Suppress("UNUSED_PARAMETER")
    override suspend fun recheckRouteReplacementAt(
        retainedRequest: ImportRouteReplacementRequest,
        expectedGeneration: Generation?,
    ): ImportRouteReplacementCommitResolution {
        // Recheck is a ledger-identity read, not a preview-generation gate: a post-dispatch graph
        // swap (same ledger, new generation) must still be queryable, while a different ledger is
        // refused without touching it.
        val resolvedPair: Pair<ImportRouteReplacementCommitResolution, Generation?> =
            withContext(Dispatchers.IO) {
                try {
                    when (
                        val outcome =
                            leaseScope.leasedCurrentGraph { facade, resolvedGeneration ->
                                if (facade.ledgerId != retainedRequest.identity.ledgerId) {
                                    ImportRouteReplacementCommitResolution.Unavailable to resolvedGeneration
                                } else {
                                    val resolved =
                                        facade.resolveRouteReplacementCommitStatus?.resolve(retainedRequest)
                                            ?: ImportRouteReplacementCommitResolution.Unavailable
                                    resolved to resolvedGeneration
                                }
                            }
                    ) {
                        LeaseOutcome.NotReady -> ImportRouteReplacementCommitResolution.Unavailable to null
                        is LeaseOutcome.Completed -> {
                            val value = outcome.value
                            if (!leaseScope.isCurrentGeneration(outcome.generation)) {
                                ImportRouteReplacementCommitResolution.Unavailable to outcome.generation
                            } else {
                                value
                            }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    ImportRouteReplacementCommitResolution.Unavailable to null
                }
            }
        val resolution = resolvedPair.first
        val generation = resolvedPair.second
        if (
            resolution is ImportRouteReplacementCommitResolution.MatchingReceipt &&
            generation != null &&
            !leaseScope.isCurrentGeneration(generation)
        ) {
            return ImportRouteReplacementCommitResolution.Unavailable
        }
        if (resolution is ImportRouteReplacementCommitResolution.MatchingReceipt) {
            notifyRouteReplacementWriteSuccess(retainedRequest.identity.ledgerId, resolution.receipt.requestId)
        }
        return resolution
    }

    /**
     * Atomically deduplicated write-success callback for route-replacement receipts: both the
     * direct execute path and a manual recheck that resolves to a matching receipt invalidate
     * widgets/insights/ledger exactly once per structured (ledgerId, requestId) key.
     */
    private suspend fun notifyRouteReplacementWriteSuccess(
        ledgerId: LedgerId,
        requestId: ImportRequestId,
    ) {
        val key = RouteReplacementNotificationKey(ledgerId, requestId)
        val first =
            routeReplacementNotificationMutex.withLock {
                routeReplacementWriteSuccessNotified.add(key)
            }
        if (first) onWriteSuccess()
    }

    private fun loadRefundOriginalOptionsInLease(facade: P503LedgerFacade): DarkImportRefundOptionsResult {
        val read = facade.readManualRefundCandidates ?: return DarkImportRefundOptionsResult.Loaded(emptyList())
        val page =
            try {
                read.readPage(facade.ledgerId, DARK_IMPORT_REFUND_OPTION_PAGE_SIZE, 0)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ManualRefundCandidatesResult.Unavailable
            }
        return when (page) {
            is ManualRefundCandidatesResult.Loaded ->
                DarkImportRefundOptionsResult.Loaded(
                    page.candidates.map { candidate ->
                        val amount = formatMinorUnits(candidate.remaining.minorUnits, candidate.remaining.currency.precision)
                        DarkImportRefundOriginalOption(
                            transactionId = candidate.transactionId.value,
                            label = "${candidate.categoryName} · $amount · ${importLocalTimeText(candidate.occurredAt.toString())}",
                        )
                    },
                )

            ManualRefundCandidatesResult.Unavailable ->
                DarkImportRefundOptionsResult.Unavailable(DARK_IMPORT_REFUND_OPTIONS_FAILED_MESSAGE)
        }
    }

    private fun loadSavedDecisionDraftsInLease(
        facade: P503LedgerFacade,
        sessionInputRef: String,
        items: List<DarkImportCandidateItem>,
    ): Map<ImportCandidateId, DarkImportConfirmDecision> {
        if (items.isEmpty()) return emptyMap()
        val rows = items.map { it.row }
        val legacy = restoreSavedDrafts(facade, sessionInputRef, rows)
        val port = facade.importDecisionDraft
        val result = LinkedHashMap<ImportCandidateId, DarkImportConfirmDecision>()
        for (item in items) {
            val row = item.row
            var form: ImportDecisionDraft? = null
            if (port != null) {
                val read =
                    try {
                        port.load(facade.ledgerId, item.candidateId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        null
                    }
                if (read is ImportDecisionDraftReadResult.Found) {
                    val input = read.draft.input
                    val targetPrecision =
                        if (row.candidateKind == "mixed_payment") {
                            darkMixedTargetPrecisionForIds(facade, input.assetAccountId, input.creditLiabilityAccountId)
                        } else {
                            null
                        }
                    val precision =
                        if (input.shape == com.unifiedledger.application.ImportDecisionDraftShape.MIXED_PAYMENT) {
                            targetPrecision
                        } else {
                            null
                        }
                    form = restoreImportDecisionDraftForm(row, input, precision)
                }
            }
            val resolved = form ?: legacy[item.candidateId] ?: continue
            val mixedPrecision =
                if (row.candidateKind == "mixed_payment") {
                    darkMixedTargetPrecisionForIds(facade, resolved.assetAccountId, resolved.creditLiabilityAccountId)
                } else {
                    null
                }
            result[item.candidateId] =
                darkDecisionFromDraft(
                    resolved,
                    row,
                    facade.parseAmount,
                    facade.currency,
                    mixedTargetPrecision = mixedPrecision,
                )
        }
        return result
    }

    private fun loadCandidateForFlushInLease(
        facade: P503LedgerFacade,
        candidateId: ImportCandidateId,
    ): DarkImportCandidateItem? {
        val query = facade.queryImportReviewRows ?: return null
        val result =
            try {
                query.queryRowsForCandidates(facade.ledgerId, listOf(candidateId.value))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        val rows = (result as? ImportReviewRowsResult.Rows)?.rows ?: return null
        val row = rows.firstOrNull { it.candidateId == candidateId } ?: return null
        return darkImportPreviewItem(facade, row, draft = null)
    }

    private fun saveDecisionDraftInLease(
        facade: P503LedgerFacade,
        item: DarkImportCandidateItem,
        decision: DarkImportConfirmDecision,
    ): Boolean {
        val port = facade.importDecisionDraft ?: return false
        val row = item.row
        val currency = darkRowCurrency(row) ?: facade.currency
        val mixedTargetPrecision =
            if (row.candidateKind == "mixed_payment") {
                darkMixedTargetPrecisionForIds(facade, decision.assetAccountId, decision.creditLiabilityAccountId)
                    ?: run {
                        if (decision.assetLegAmountText.isNotBlank() || decision.creditLegAmountText.isNotBlank()) {
                            return false
                        }
                        null
                    }
            } else {
                null
            }
        val form = darkDraftFor(row, decision, facade, mixedTargetPrecision)
        // A non-blank leg must be representable losslessly at the target precision; refusing
        // the save keeps the local draft dirty instead of silently erasing the user input.
        if (importDecisionDraftMixedLegError(row, form, facade.parseAmount, currency, mixedTargetPrecision) != null) {
            return false
        }
        val input =
            importDecisionDraftInputForRow(
                row,
                form,
                facade.parseAmount,
                currency,
                mixedTargetPrecision = mixedTargetPrecision,
            ) ?: return false
        if (mixedTargetPrecision != null) {
            if (form.assetLegAmountText.isNotBlank() && input.assetLegMinor == null) return false
            if (form.creditLegAmountText.isNotBlank() && input.creditLegMinor == null) return false
        }
        val now = facade.ledgerClock.now().toString()
        val read =
            try {
                port.load(facade.ledgerId, item.candidateId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return false
            }
        val expectedRevision = (read as? ImportDecisionDraftReadResult.Found)?.draft?.revision
        val write =
            try {
                port.save(facade.ledgerId, item.candidateId, input, expectedRevision, now)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return false
            }
        // A revision conflict means another editor advanced the stored revision; blindly retrying
        // with this stale input would overwrite that newer edit. Keep the local draft dirty and
        // let the user retry from the latest state instead.
        return write is ImportDecisionDraftWriteResult.Saved
    }

    private fun loadSessionSelectionOverridesInLease(
        facade: P503LedgerFacade,
        sessionInputRef: String,
        items: List<DarkImportCandidateItem>,
    ): Map<ImportCandidateId, Boolean> {
        val port = facade.importSessionSelection ?: return emptyMap()
        val result = LinkedHashMap<ImportCandidateId, Boolean>()
        for (item in items) {
            val ordinal = item.sessionRecordOrdinal ?: continue
            val ref = item.sourceInputRef.ifBlank { sessionInputRef }
            if (ref.isBlank()) continue
            val record =
                try {
                    port.readSelection(facade.ledgerId, ref, ordinal)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    null
                } ?: continue
            val overrideSelected = record.overrideSelected ?: continue
            result[item.candidateId] = overrideSelected
        }
        return result
    }

    private fun saveSessionSelectionInLease(
        facade: P503LedgerFacade,
        item: DarkImportCandidateItem,
        selected: Boolean,
    ): Boolean {
        val port = facade.importSessionSelection ?: return false
        val ordinal = item.sessionRecordOrdinal ?: return false
        val ref = item.sourceInputRef
        if (ref.isBlank()) return false
        val result =
            try {
                port.recordSelection(facade.ledgerId, ref, ordinal, selected)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        return result is ImportSessionSelectionWriteResult.Recorded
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
        val prepared =
            runIoLease(
                notReady = { PreparedBatchOutcome.Immediate(DarkImportBatchResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)) },
                failed = { PreparedBatchOutcome.Immediate(DarkImportBatchResult.Unavailable(DARK_IMPORT_CONFIRM_FAILED_MESSAGE)) },
            ) { facade ->
                prepareBatchInLease(
                    facade = facade,
                    sessionInputRef = sessionInputRef,
                    formatId = formatId,
                    candidateIds = candidateIds,
                    decisions = decisions,
                    existingItems = existingItems,
                    confirmedAt = confirmedAt,
                    userEditedCategoryCandidateIds = userEditedCategoryCandidateIds,
                    fallbackCategoryIds = fallbackCategoryIds,
                )
            }
        val batch =
            when (prepared) {
                is PreparedBatchOutcome.Immediate -> return prepared.result
                is PreparedBatchOutcome.Ready -> prepared.batch
            }
        return dispatchPreparedBatch(batch, onProgress)
    }

    private suspend fun <T> runIoLease(
        notReady: () -> T,
        failed: () -> T,
        block: (P503LedgerFacade) -> T,
    ): T =
        withContext(Dispatchers.IO) {
            try {
                when (val outcome = leaseScope.leased { facade, _ -> block(facade) }) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> notReady()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                failed()
            }
        }

    private suspend fun dispatchPreparedBatch(
        batch: PreparedDarkBatch,
        onProgress: (done: Int, total: Int) -> Unit,
    ): DarkImportBatchResult {
        val totalCount = batch.items.size
        val chunks = batch.items.chunked(DARK_IMPORT_BATCH_CHUNK_SIZE)
        val allOutcomes = mutableListOf<DarkImportBatchOutcome>()
        val accumulatedRemaining = mutableListOf<ImportBatchItem>()
        for ((chunkIndex, chunk) in chunks.withIndex()) {
            val chunkResult =
                runIoLease(
                    notReady = { ChunkLeaseResult.Failed(DARK_IMPORT_NOT_READY_MESSAGE) },
                    failed = { ChunkLeaseResult.Failed(DARK_IMPORT_CONFIRM_FAILED_MESSAGE) },
                ) { facade ->
                    ChunkLeaseResult.Done(dispatchChunkInLease(facade, batch, chunk))
                }
            val outcome =
                when (chunkResult) {
                    is ChunkLeaseResult.Failed -> {
                        if (allOutcomes.isEmpty()) {
                            return DarkImportBatchResult.Unavailable(chunkResult.message)
                        }
                        val remaining =
                            buildList {
                                addAll(accumulatedRemaining)
                                for (nextIndex in chunkIndex until chunks.size) {
                                    addAll(chunks[nextIndex])
                                }
                            }
                        val confirmedCount = allOutcomes.count { it.outcome is ImportBatchItemOutcome.Confirmed }
                        val rejectedCount =
                            allOutcomes.count {
                                it.outcome is ImportBatchItemOutcome.Rejected ||
                                    it.outcome is ImportBatchItemOutcome.CheckConflict
                            }
                        val skippedCount = allOutcomes.count { it.outcome is ImportBatchItemOutcome.Skipped }
                        val unknownCount = allOutcomes.count { it.outcome == ImportBatchItemOutcome.Unknown }
                        val counts =
                            buildList {
                                add("已入账 $confirmedCount 笔")
                                if (rejectedCount > 0) add("未入账 $rejectedCount 笔")
                                if (skippedCount > 0) add("跳过 $skippedCount 笔")
                                if (unknownCount > 0) add("未知 $unknownCount 笔")
                                add("剩余 ${remaining.size} 笔待处理")
                            }.joinToString("，")
                        notifyBatchWriteSuccess(allOutcomes)
                        return DarkImportBatchResult.PartialFailure(
                            results = allOutcomes,
                            remainingItems = remaining,
                            confirmedAt = batch.confirmedAt,
                            message = "${chunkResult.message}，$counts",
                        )
                    }
                    is ChunkLeaseResult.Done -> chunkResult.outcome
                }
            allOutcomes += outcome.outcomes
            if (outcome.pausedUnknownItem != null) {
                val remaining =
                    buildList {
                        addAll(outcome.remaining)
                        for (nextIndex in (chunkIndex + 1) until chunks.size) {
                            addAll(chunks[nextIndex])
                        }
                    }
                onProgress(allOutcomes.size, totalCount)
                notifyBatchWriteSuccess(allOutcomes)
                return DarkImportBatchResult.PausedAtUnknown(
                    results = allOutcomes,
                    unknownItem = outcome.pausedUnknownItem,
                    remainingItems = remaining,
                    confirmedAt = batch.confirmedAt,
                    message = DARK_IMPORT_UNKNOWN_COMMIT_MESSAGE,
                )
            }
            accumulatedRemaining += outcome.remaining
            onProgress(allOutcomes.size, totalCount)
        }
        notifyBatchWriteSuccess(allOutcomes)
        return DarkImportBatchResult.Completed(
            results = allOutcomes,
            remainingItems = accumulatedRemaining,
            confirmedAt = batch.confirmedAt,
        )
    }

    private fun notifyBatchWriteSuccess(outcomes: List<DarkImportBatchOutcome>) {
        if (outcomes.any { it.outcome is ImportBatchItemOutcome.Confirmed }) {
            onWriteSuccess()
        }
    }

    private fun prepareBatchInLease(
        facade: P503LedgerFacade,
        sessionInputRef: String,
        formatId: String,
        candidateIds: Set<ImportCandidateId>,
        decisions: Map<ImportCandidateId, DarkImportConfirmDecision>,
        existingItems: List<ImportBatchItem>?,
        confirmedAt: String?,
        userEditedCategoryCandidateIds: Set<ImportCandidateId>,
        fallbackCategoryIds: Set<CategoryId>,
    ): PreparedBatchOutcome {
        val query =
            facade.queryImportReviewRows
                ?: return PreparedBatchOutcome.Immediate(DarkImportBatchResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE))
        val now = facade.ledgerClock.now().toString()
        val confirmedAtValue = confirmedAt ?: now
        if (existingItems != null && existingItems.isEmpty()) {
            return PreparedBatchOutcome.Immediate(DarkImportBatchResult.Completed(emptyList(), emptyList(), confirmedAtValue))
        }
        if (existingItems != null) {
            // B04: every cancelled remaining item means zero authorization scope; never dispatch.
            if (candidateIds.isEmpty()) {
                return PreparedBatchOutcome.Immediate(DarkImportBatchResult.Completed(emptyList(), emptyList(), confirmedAtValue))
            }
            val existingIds = existingItems.mapTo(HashSet()) { it.candidateId }
            if (existingIds != candidateIds) {
                return PreparedBatchOutcome.Immediate(
                    DarkImportBatchResult.Unavailable(DARK_IMPORT_BATCH_SELECTION_MISMATCH_MESSAGE),
                )
            }
        }
        if (existingItems == null && candidateIds.isEmpty()) {
            return PreparedBatchOutcome.Immediate(DarkImportBatchResult.Completed(emptyList(), emptyList(), confirmedAtValue))
        }
        val requestIdSource =
            if (existingItems == null) {
                facade.importConfirmRequestIdSource
                    ?: return PreparedBatchOutcome.Immediate(DarkImportBatchResult.Unavailable("当前版本暂不支持确认入账"))
            } else {
                null
            }
        val idsForQuery =
            if (existingItems != null) {
                existingItems.map { it.candidateId.value }
            } else {
                candidateIds.map { it.value }
            }
        val rowsResult =
            try {
                query.queryRowsForCandidates(facade.ledgerId, idsForQuery)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ImportReviewRowsResult.Unavailable
            }
        if (rowsResult !is ImportReviewRowsResult.Rows) {
            return PreparedBatchOutcome.Immediate(DarkImportBatchResult.Unavailable(DARK_IMPORT_READ_FAILED_MESSAGE))
        }
        val rowsById = rowsResult.rows.associateBy { it.candidateId }
        val items =
            if (existingItems != null) {
                val savedDrafts = restoreSavedDrafts(facade, sessionInputRef, rowsResult.rows)
                when (
                    val rebuilt =
                        rebuildResumeBatchItems(
                            facade = facade,
                            existingItems = existingItems,
                            rowsById = rowsById,
                            decisions = decisions,
                            savedDrafts = savedDrafts,
                            sessionInputRef = sessionInputRef,
                            now = now,
                        )
                ) {
                    is ResumeBatchRebuildOutcome.Reject ->
                        return PreparedBatchOutcome.Immediate(DarkImportBatchResult.Unavailable(rebuilt.message))

                    is ResumeBatchRebuildOutcome.Ready -> rebuilt.items
                }
            } else {
                val source =
                    requestIdSource
                        ?: return PreparedBatchOutcome.Immediate(DarkImportBatchResult.Unavailable("当前版本暂不支持确认入账"))
                val freshItems = mutableListOf<ImportBatchItem>()
                for (candidateId in candidateIds.sortedBy { it.value }) {
                    val row = rowsById[candidateId]
                    val decision = decisions[candidateId]
                    val mixedTargetPrecision =
                        if (row?.candidateKind == "mixed_payment") {
                            darkMixedTargetPrecisionForIds(facade, decision?.assetAccountId, decision?.creditLiabilityAccountId)
                                ?: return PreparedBatchOutcome.Immediate(
                                    DarkImportBatchResult.Unavailable(DARK_IMPORT_MIXED_TARGET_PRECISION_MESSAGE),
                                )
                        } else {
                            null
                        }
                    val routeRequestId =
                        if (row != null && importBatchNeedsRoutePreAppend(row)) {
                            facade.importRouteRequestIdSource?.invoke()?.let(::ImportRequestId)
                        } else {
                            null
                        }
                    freshItems +=
                        ImportBatchItem(
                            candidateId = candidateId,
                            requestId = ImportRequestId(source()),
                            route = row?.let { importBatchRouteSnapshot(it) },
                            draft = darkBatchDraftFor(row, decision, facade, now, mixedTargetPrecision),
                            expectedContentHash = row?.contentHash,
                            rowPresentAtAuthorization = row != null,
                            routeRequestId = routeRequestId,
                            mixedTargetPrecision = mixedTargetPrecision,
                        )
                }
                freshItems
            }
        val drafts =
            items.associate { item ->
                item.candidateId to (item.draft ?: darkDraftFor(rowsById[item.candidateId], decisions[item.candidateId], facade))
            }
        saveEditedMerchantMemories(
            facade = facade,
            formatId = formatId,
            rows = rowsResult.rows,
            drafts = drafts,
            userEditedCategoryCandidateIds = userEditedCategoryCandidateIds,
            fallbackCategoryIds = fallbackCategoryIds,
            updatedAt = now,
        )
        return PreparedBatchOutcome.Ready(
            PreparedDarkBatch(
                items = items,
                rowsResult = rowsResult,
                drafts = drafts,
                confirmedAt = confirmedAtValue,
                routeCreatedAt = now,
            ),
        )
    }

    private fun darkBatchDraftFor(
        row: ImportReviewRow?,
        decision: DarkImportConfirmDecision?,
        facade: P503LedgerFacade,
        now: String,
        mixedTargetPrecision: Int? = null,
    ): ImportDecisionDraft {
        val draft = darkDraftFor(row, decision, facade, mixedTargetPrecision)
        // The mixed-payment E13 completeness marker has no separate dark-UI field; the batch
        // authorization clock sample is the honest marker for an explicit batch submit.
        return if (row?.candidateKind == "mixed_payment" && draft.confirmedAtText.isBlank()) {
            draft.copy(confirmedAtText = now)
        } else {
            draft
        }
    }

    /**
     * Rebuilds the undelivered items of a resumed batch from the LATEST rows and the caller's
     * current decisions. The route revision and content hash frozen at authorization are
     * authoritative: a changed route/hash or a missing authorization hash/session identity stops
     * the whole resume and asks the user to re-authorize instead of dispatching under new facts.
     * A candidate that is gone, already confirmed/rejected, or deselected is excluded. The
     * original requestId is preserved via `old.copy` so the 不换 ID contract holds.
     */
    private fun rebuildResumeBatchItems(
        facade: P503LedgerFacade,
        existingItems: List<ImportBatchItem>,
        rowsById: Map<ImportCandidateId, ImportReviewRow>,
        decisions: Map<ImportCandidateId, DarkImportConfirmDecision>,
        savedDrafts: Map<ImportCandidateId, ImportDecisionDraft>,
        sessionInputRef: String,
        now: String,
    ): ResumeBatchRebuildOutcome {
        val rebuilt = mutableListOf<ImportBatchItem>()
        for (old in existingItems) {
            if (!old.rowPresentAtAuthorization) continue
            val row = rowsById[old.candidateId] ?: continue
            if (row.candidateStatus != "pending_confirmation" && row.candidateStatus != "incomplete") {
                continue
            }
            if (row.sessionSelectedOverride == false) continue
            if (sessionInputRef.isBlank() || row.sourceInputRef.isBlank() || row.sourceInputRef != sessionInputRef) {
                return ResumeBatchRebuildOutcome.Reject(DARK_IMPORT_RESUME_REAUTH_REQUIRED_MESSAGE)
            }
            val expectedHash =
                old.expectedContentHash
                    ?: return ResumeBatchRebuildOutcome.Reject(DARK_IMPORT_RESUME_REAUTH_REQUIRED_MESSAGE)
            if (row.contentHash != expectedHash) {
                return ResumeBatchRebuildOutcome.Reject(DARK_IMPORT_RESUME_REAUTH_REQUIRED_MESSAGE)
            }
            val unknownResultRequest =
                hasFormalConfirmAttempt(facade.ledgerId, old.requestId) ||
                    routeUnknownRequests.value.values.any { it.confirmRequestId == old.requestId }
            if (unknownResultRequest) {
                return ResumeBatchRebuildOutcome.Reject("该明细提交结果未确认，请先核对状态后再继续")
            }
            val frozenRoute = old.route
            val currentRoute = row.route
            if (frozenRoute == null && currentRoute != null) {
                return ResumeBatchRebuildOutcome.Reject(DARK_IMPORT_RESUME_REAUTH_REQUIRED_MESSAGE)
            }
            if (frozenRoute != null && (currentRoute == null || !darkRouteSnapshotMatchesProjection(frozenRoute, currentRoute))) {
                return ResumeBatchRebuildOutcome.Reject(DARK_IMPORT_RESUME_REAUTH_REQUIRED_MESSAGE)
            }
            val currentDecision = decisions[old.candidateId]
            val savedDraft = savedDrafts[old.candidateId]
            val freshDraft =
                when {
                    currentDecision != null -> {
                        val mixedTargetPrecision =
                            if (row.candidateKind == "mixed_payment") {
                                darkMixedTargetPrecisionForIds(
                                    facade,
                                    currentDecision.assetAccountId,
                                    currentDecision.creditLiabilityAccountId,
                                ) ?: return ResumeBatchRebuildOutcome.Reject(DARK_IMPORT_MIXED_TARGET_PRECISION_MESSAGE)
                            } else {
                                null
                            }
                        darkBatchDraftFor(row, currentDecision, facade, now, mixedTargetPrecision)
                    }
                    savedDraft != null -> {
                        val savedMixedTargetPrecision =
                            if (row.candidateKind == "mixed_payment") {
                                darkMixedTargetPrecisionForIds(
                                    facade,
                                    savedDraft.assetAccountId,
                                    savedDraft.creditLiabilityAccountId,
                                ) ?: return ResumeBatchRebuildOutcome.Reject(DARK_IMPORT_MIXED_TARGET_PRECISION_MESSAGE)
                            } else {
                                null
                            }
                        val savedDecision =
                            darkDecisionFromDraft(
                                savedDraft,
                                row,
                                facade.parseAmount,
                                facade.currency,
                                mixedTargetPrecision = savedMixedTargetPrecision,
                            )
                        darkBatchDraftFor(
                            row = row,
                            decision = savedDecision,
                            facade = facade,
                            now = now,
                            mixedTargetPrecision = savedMixedTargetPrecision,
                        )
                    }
                    else -> ImportDecisionDraft()
                }
            val mixedTargetPrecision =
                if (row.candidateKind == "mixed_payment") {
                    darkMixedTargetPrecisionForIds(facade, freshDraft.assetAccountId, freshDraft.creditLiabilityAccountId)
                        ?: return ResumeBatchRebuildOutcome.Reject(DARK_IMPORT_MIXED_TARGET_PRECISION_MESSAGE)
                } else {
                    null
                }
            val routeRequestId =
                if (frozenRoute == null && importBatchNeedsRoutePreAppend(row)) {
                    old.routeRequestId ?: facade.importRouteRequestIdSource?.invoke()?.let(::ImportRequestId)
                } else {
                    null
                }
            rebuilt +=
                old.copy(
                    // Keep the authorization-frozen route snapshot; never adopt a fresher row route.
                    route = frozenRoute,
                    draft = freshDraft,
                    expectedContentHash = expectedHash,
                    rowPresentAtAuthorization = true,
                    routeRequestId = routeRequestId,
                    mixedTargetPrecision = mixedTargetPrecision,
                )
        }
        return ResumeBatchRebuildOutcome.Ready(rebuilt)
    }

    private fun darkMixedTargetPrecisionForIds(
        facade: P503LedgerFacade,
        assetAccountId: AccountId?,
        creditLiabilityAccountId: AccountId?,
    ): Int? {
        val assetId = assetAccountId ?: return null
        val snapshot =
            try {
                facade.catalogSnapshot()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        val snapshotAccounts = snapshot?.manageableAccounts.orEmpty()
        val snapshotAsset = snapshotAccounts.firstOrNull { it.accountId == assetId }
        val snapshotPrecision = snapshotAsset?.currency?.precision?.takeIf { it in 0..18 }
        if (snapshotPrecision != null) {
            if (creditLiabilityAccountId != null) {
                val credit = snapshotAccounts.firstOrNull { it.accountId == creditLiabilityAccountId }
                if (credit != null) {
                    val creditPrecision = credit.currency.precision.takeIf { it in 0..18 } ?: return null
                    if (creditPrecision != snapshotPrecision) return null
                }
            }
            return snapshotPrecision
        }
        val catalog =
            try {
                facade.currentAuthoritativeCatalog()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            } ?: return null
        val asset =
            catalog.accounts.firstOrNull { it.id == assetId && it.ledgerId == facade.ledgerId }
                ?: return null
        val precision = asset.currency.precision.takeIf { it in 0..18 } ?: return null
        if (creditLiabilityAccountId != null) {
            val credit =
                catalog.accounts.firstOrNull {
                    it.id == creditLiabilityAccountId && it.ledgerId == facade.ledgerId
                }
            val creditPrecision = credit?.currency?.precision
            if (creditPrecision != null && creditPrecision != precision) return null
        }
        return precision
    }

    private fun dispatchChunkInLease(
        facade: P503LedgerFacade,
        batch: PreparedDarkBatch,
        chunk: List<ImportBatchItem>,
    ): ChunkDispatchOutcome {
        val useCases =
            try {
                facade.importConfirmUseCases?.invoke()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        val preAppendRoute: ((ImportBatchItem, ImportReviewRow, ImportDecisionDraft) -> ImportBatchRoutePreAppendOutcome)? =
            if (facade.replaceImportCandidateRoute != null) {
                { item, row, draft -> preAppendDarkBatchRoute(facade, facade.ledgerId, item, row, draft, batch.routeCreatedAt) }
            } else {
                null
            }
        val results = mutableListOf<ImportBatchDispatchResult>()
        val loop =
            ImportBatchDispatchLoop(
                items = chunk,
                rows = batch.rowsResult,
                drafts = batch.drafts,
                confirmedAt = batch.confirmedAt,
                useCases = useCases,
                ledgerId = facade.ledgerId,
                parseAmount = facade.parseAmount,
                defaultCurrency = facade.currency,
                preAppendRoute = preAppendRoute,
            )
        val run =
            loop.run(
                dispatch = { result -> results += result },
                execute = { useCase, request -> useCase.execute(request) },
            )
        val outcomes = results.map { DarkImportBatchOutcome(it.item, it.outcome) }
        val producedIds = outcomes.mapTo(HashSet()) { it.item.candidateId }
        val remaining = chunk.filter { it.candidateId !in producedIds }
        val pausedUnknownItem = (run as? ImportBatchDispatchRun.PausedAtUnknown)?.unknownItem
        return ChunkDispatchOutcome(
            outcomes = outcomes,
            remaining = remaining,
            pausedUnknownItem = pausedUnknownItem,
        )
    }

    override suspend fun recheckUnknownBatchItem(
        item: ImportBatchItem,
        decisions: Map<ImportCandidateId, DarkImportConfirmDecision>,
        confirmedAt: String,
    ): DarkImportUnknownCheckResult {
        val result =
            withContext(Dispatchers.IO) {
                try {
                    when (
                        val outcome =
                            leaseScope.leased { facade, _ ->
                                recheckUnknownInLease(facade, item, decisions, confirmedAt)
                            }
                    ) {
                        is LeaseOutcome.Completed -> outcome.value
                        LeaseOutcome.NotReady -> DarkImportUnknownCheckResult.StillUnknown(DARK_IMPORT_NOT_READY_MESSAGE)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportUnknownCheckResult.StillUnknown("暂时无法核对入账状态，请稍后再试")
                }
            }
        if (result is DarkImportUnknownCheckResult.Confirmed) onWriteSuccess()
        return result
    }

    // ---- Round 4.5 step 1 / step 2 helpers ----

    private fun loadAccountLinksInLease(
        facade: P503LedgerFacade,
        sessionInputRef: String,
    ): DarkImportAccountLinksResult {
        val read: ImportAccountLinkReadPort =
            facade.importAccountLinkRead ?: return DarkImportAccountLinksResult.Unavailable("当前版本暂不支持账户关联")
        val summaries =
            try {
                read.loadSessionAccountLinks(facade.ledgerId, sessionInputRef)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return DarkImportAccountLinksResult.Unavailable("账户关联读取失败，请稍后再试")
            }
        val unlinked =
            try {
                read.countUnlinkedSessionPaymentCandidates(facade.ledgerId, sessionInputRef)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                0
            }
        val accounts = darkImportAccountsForLinks(facade)
        val byId = accounts.associateBy { it.accountId }
        val links =
            summaries.map { summary ->
                val mappedId = summary.mappedAccountId
                val option = mappedId?.let(byId::get)
                val status =
                    when {
                        mappedId == null -> DarkImportAccountLinkStatus.MISSING
                        option == null -> DarkImportAccountLinkStatus.MISSING
                        !option.active -> DarkImportAccountLinkStatus.INACTIVE
                        else -> DarkImportAccountLinkStatus.LINKED
                    }
                DarkImportAccountLink(
                    accountLinkKey = summary.accountLinkKey,
                    label = darkImportAccountLinkLabel(summary.accountLinkKey),
                    rowCount = summary.rowCount,
                    mappedAccountId = mappedId,
                    status = status,
                )
            }
        return DarkImportAccountLinksResult.Loaded(links = links, accounts = accounts, unlinkedRowCount = unlinked)
    }

    private fun darkImportAccountsForLinks(facade: P503LedgerFacade): List<DarkImportAccountOption> {
        val accounts = LinkedHashMap<AccountId, DarkImportAccountOption>()
        val snapshot =
            try {
                facade.catalogSnapshot()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        snapshot?.manageableAccounts.orEmpty().forEach { account ->
            accounts[account.accountId] =
                DarkImportAccountOption(
                    accountId = account.accountId,
                    label = account.name.ifEmpty { account.accountId.value },
                    kind = account.kind,
                    active = account.active,
                    currencyPrecision = account.currency.precision,
                )
        }
        val expenseOptions =
            try {
                facade.optionsProvider.queryOptions()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        val incomeOptions =
            try {
                facade.incomeOptionsProvider.queryOptions()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        val transferOptions =
            try {
                facade.transferOptionsProvider.queryOptions()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }

        fun add(option: PaymentAccountOption) {
            if (option.accountId !in accounts) {
                accounts[option.accountId] =
                    DarkImportAccountOption(
                        accountId = option.accountId,
                        label = option.label,
                        kind = AccountKind.ASSET,
                        currencyPrecision = option.currency.precision,
                    )
            }
        }
        expenseOptions?.paymentAccounts.orEmpty().forEach(::add)
        incomeOptions?.receivingAccounts.orEmpty().forEach(::add)
        transferOptions?.ownedAssetAccounts.orEmpty().forEach(::add)
        return accounts.values.toList()
    }

    private fun createAndLinkInLease(
        facade: P503LedgerFacade,
        formatId: String,
        accountLinkKey: String,
        name: String,
        kind: AccountKind,
    ): DarkImportLinkWriteResult {
        val command = facade.executeCatalogCommand ?: return DarkImportLinkWriteResult.Failed("当前版本暂不支持新建账户")
        val write = facade.importAccountLinkWrite ?: return DarkImportLinkWriteResult.Failed("当前版本暂不支持账户关联")
        var attempts = 0
        while (attempts <= DARK_IMPORT_CREATE_MAX_RETRIES) {
            val snapshot =
                try {
                    facade.catalogSnapshot()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    null
                } ?: return DarkImportLinkWriteResult.Failed(DARK_IMPORT_NOT_READY_MESSAGE)
            val result =
                try {
                    command.createAccount(facade.ledgerId, name, kind, snapshot.catalogVersion)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    return DarkImportLinkWriteResult.Failed(DARK_IMPORT_CREATE_ACCOUNT_FAILED_MESSAGE)
                }
            when (result) {
                is CatalogCommandResult.Accepted,
                is CatalogCommandResult.NoChange,
                -> {
                    facade.refreshCatalog()
                    val accountId =
                        findCreatedAccountId(facade, kind, name)
                            ?: return DarkImportLinkWriteResult.Failed("账户已新建，但没能读取到它，请刷新后重试")
                    return try {
                        write.saveAccountMappings(
                            ledgerId = facade.ledgerId,
                            formatId = formatId,
                            mappings = mapOf(accountLinkKey to accountId),
                            updatedAt = facade.ledgerClock.now().toString(),
                        )
                        DarkImportLinkWriteResult.Saved(accountId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        DarkImportLinkWriteResult.Failed("账户已新建，但没能记住关联，请再选一次")
                    }
                }

                is CatalogCommandResult.Conflict -> {
                    if (result.failureCode == CatalogFailureCode.CATALOG_VERSION_CONFLICT && attempts < DARK_IMPORT_CREATE_MAX_RETRIES) {
                        attempts += 1
                        facade.refreshCatalog()
                        continue
                    }
                    return DarkImportLinkWriteResult.Failed(darkCatalogFailureMessage(result.failureCode))
                }

                is CatalogCommandResult.Rejected ->
                    return DarkImportLinkWriteResult.Failed(darkCatalogFailureMessage(result.failureCode))
            }
        }
        return DarkImportLinkWriteResult.Failed(DARK_IMPORT_CREATE_ACCOUNT_FAILED_MESSAGE)
    }

    private fun findCreatedAccountId(
        facade: P503LedgerFacade,
        kind: AccountKind,
        name: String,
    ): AccountId? {
        val snapshot =
            try {
                facade.catalogSnapshot()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        snapshot
            ?.manageableAccounts
            ?.firstOrNull { it.kind == kind && it.name == name }
            ?.let { return it.accountId }
        val catalog =
            try {
                facade.currentAuthoritativeCatalog()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            } ?: return null
        return catalog.accounts
            .firstOrNull { account ->
                account.ledgerId == facade.ledgerId &&
                    account.kind == kind &&
                    account.name == name &&
                    account.realAccount &&
                    account.ownedByUser &&
                    account.systemRole == null
            }?.id
    }

    private data class DarkImportOptionBundle(
        val expenseOptions: ManualExpenseOptions?,
        val incomeOptions: ManualIncomeOptions?,
        val transferOptions: ManualTransferOptions?,
    )

    private data class DarkImportAllowedScope(
        val assetAccountIds: Set<AccountId>,
        val expenseCategoryIds: Set<CategoryId>,
        val incomeCategoryIds: Set<CategoryId>,
    )

    private data class DarkImportPrefillOutcome(
        val drafts: Map<ImportCandidateId, ImportDecisionDraft>,
        val baseDrafts: Map<ImportCandidateId, ImportDecisionDraft>,
        val accounts: List<DarkImportAccountOption>,
        val expenseCategories: List<DarkImportCategoryOption>,
        val incomeCategories: List<DarkImportCategoryOption>,
        val fallbackCategories: ImportFallbackCategories,
    )

    private fun loadInitialImportOptions(facade: P503LedgerFacade): DarkImportOptionBundle {
        val catalog =
            try {
                facade.currentAuthoritativeCatalog()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        val expenseOptions =
            try {
                catalog?.let { QueryManualExpenseOptions(facade.ledgerId, it).queryOptions() }
                    ?: facade.optionsProvider.queryOptions()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        val incomeOptions =
            try {
                catalog?.let { QueryManualIncomeOptions(facade.ledgerId, it).queryOptions() }
                    ?: facade.incomeOptionsProvider.queryOptions()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        return DarkImportOptionBundle(expenseOptions, incomeOptions, transferOptions = null)
    }

    private fun loadRefreshedImportOptions(
        facade: P503LedgerFacade,
        initial: DarkImportOptionBundle,
    ): DarkImportOptionBundle {
        val expenseOptions =
            try {
                facade.optionsProvider.queryOptions()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        val incomeOptions =
            try {
                facade.incomeOptionsProvider.queryOptions()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        val transferOptions =
            try {
                facade.transferOptionsProvider.queryOptions()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        return DarkImportOptionBundle(
            expenseOptions = expenseOptions ?: initial.expenseOptions,
            incomeOptions = incomeOptions ?: initial.incomeOptions,
            transferOptions = transferOptions,
        )
    }

    private fun loadFinalImportOptions(facade: P503LedgerFacade): DarkImportOptionBundle {
        val expenseOptions =
            try {
                facade.optionsProvider.queryOptions()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        val incomeOptions =
            try {
                facade.incomeOptionsProvider.queryOptions()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        val transferOptions =
            try {
                facade.transferOptionsProvider.queryOptions()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        return DarkImportOptionBundle(expenseOptions, incomeOptions, transferOptions)
    }

    private fun darkImportAllowedScope(options: DarkImportOptionBundle): DarkImportAllowedScope =
        DarkImportAllowedScope(
            assetAccountIds =
                options.expenseOptions
                    ?.paymentAccounts
                    .orEmpty()
                    .map { it.accountId }
                    .toSet(),
            expenseCategoryIds =
                options.expenseOptions
                    ?.expenseCategories
                    .orEmpty()
                    .map { it.categoryId }
                    .toSet(),
            incomeCategoryIds =
                options.incomeOptions
                    ?.incomeCategories
                    .orEmpty()
                    .map { it.categoryId }
                    .toSet(),
        )

    private fun darkImportCategoryOptionLists(
        options: DarkImportOptionBundle,
    ): Pair<List<DarkImportCategoryOption>, List<DarkImportCategoryOption>> {
        val expenseCategories =
            options.expenseOptions?.expenseCategories.orEmpty().map { option ->
                DarkImportCategoryOption(categoryId = option.categoryId, label = option.label)
            }
        val incomeCategories =
            options.incomeOptions?.incomeCategories.orEmpty().map { option ->
                DarkImportCategoryOption(categoryId = option.categoryId, label = option.label)
            }
        return expenseCategories to incomeCategories
    }

    private fun darkImportFallbackCategoryIds(fallbackCategories: ImportFallbackCategories): Set<CategoryId> =
        setOfNotNull(
            fallbackCategories.otherExpenseCategoryId,
            fallbackCategories.otherIncomeCategoryId,
            fallbackCategories.wechatRedPacketExpenseCategoryId,
            fallbackCategories.wechatRedPacketIncomeCategoryId,
            fallbackCategories.transferFeeExpenseCategoryId,
        )

    private fun darkImportAllowedCategoriesWithFallbacks(
        allowedScope: DarkImportAllowedScope,
        fallbackCategories: ImportFallbackCategories,
    ): Pair<Set<CategoryId>, Set<CategoryId>> =
        (
            allowedScope.expenseCategoryIds +
                listOfNotNull(
                    fallbackCategories.otherExpenseCategoryId,
                    fallbackCategories.wechatRedPacketExpenseCategoryId,
                    fallbackCategories.transferFeeExpenseCategoryId,
                )
        ) to
            (
                allowedScope.incomeCategoryIds +
                    listOfNotNull(fallbackCategories.otherIncomeCategoryId, fallbackCategories.wechatRedPacketIncomeCategoryId)
            )

    private fun darkPrefillImportDrafts(
        facade: P503LedgerFacade,
        rows: List<ImportReviewRow>,
        formatId: String?,
        savedDrafts: Map<ImportCandidateId, ImportDecisionDraft>,
        allowedScope: DarkImportAllowedScope,
        initialOptions: DarkImportOptionBundle,
        accountMappings: Map<String, AccountId>,
        sessionBoundAssetAccountIds: List<AccountId>,
        preferredFundingAccountId: AccountId? = null,
    ): DarkImportPrefillOutcome {
        val merchantCategories = if (formatId != null) loadPreviewMerchantCategories(facade, formatId) else emptyMap()
        val legacyMappings = loadPreviewLegacyMappings(facade, rows)
        val linkedRefundCandidateIds = linkedRefundCandidateIds(facade, rows)
        val needs =
            requiredImportFallbackNeeds(
                rows = rows,
                existingDrafts = emptyMap(),
                userEditedDraftCandidateIds = emptySet(),
                savedDrafts = savedDrafts,
                merchantCategoriesByKey = merchantCategories,
                legacyMappings = legacyMappings,
                allowedExpenseCategories = allowedScope.expenseCategoryIds,
                allowedIncomeCategories = allowedScope.incomeCategoryIds,
                linkedRefundCandidateIds = linkedRefundCandidateIds,
            )
        val fallbackCategories = ensurePreviewFallbacks(facade, needs)
        val options = loadRefreshedImportOptions(facade, initialOptions)
        val (allowedExpenseCategories, allowedIncomeCategories) =
            darkImportAllowedCategoriesWithFallbacks(allowedScope, fallbackCategories)
        val prefillDrafts =
            prefillImportReviewDrafts(
                rows = rows,
                existingDrafts = emptyMap(),
                userEditedDraftCandidateIds = emptySet(),
                savedDrafts = savedDrafts,
                accountMappingsByKey = accountMappings,
                merchantCategoriesByKey = merchantCategories,
                legacyMappings = legacyMappings,
                fallbackCategories = fallbackCategories,
                allowedAssetAccounts = allowedScope.assetAccountIds,
                allowedExpenseCategories = allowedExpenseCategories,
                allowedIncomeCategories = allowedIncomeCategories,
                linkedRefundCandidateIds = linkedRefundCandidateIds,
            )
        val accounts = darkImportAccounts(options.expenseOptions, options.incomeOptions, options.transferOptions, facade)
        val (expenseCategories, incomeCategories) = darkImportCategoryOptionLists(options)
        val drafts =
            darkApplyPlatformImportFallbacks(
                rows = rows,
                drafts = prefillDrafts,
                accounts = accounts,
                expenseCategories = expenseCategories,
                incomeCategories = incomeCategories,
                fallbackCategories = fallbackCategories,
                formatId = formatId,
                savedDrafts = savedDrafts,
                sessionBoundAssetAccountIds = sessionBoundAssetAccountIds,
                preferredFundingAccountId = preferredFundingAccountId,
                accountMappings = accountMappings,
            )
        // Compute the unmerged prefill baseline (without the saved-draft layer) purely from the
        // already-read inputs so restored drafts can be compared against the true intake default.
        val basePrefillDrafts =
            prefillImportReviewDrafts(
                rows = rows,
                existingDrafts = emptyMap(),
                userEditedDraftCandidateIds = emptySet(),
                savedDrafts = emptyMap(),
                accountMappingsByKey = accountMappings,
                merchantCategoriesByKey = merchantCategories,
                legacyMappings = legacyMappings,
                fallbackCategories = fallbackCategories,
                allowedAssetAccounts = allowedScope.assetAccountIds,
                allowedExpenseCategories = allowedExpenseCategories,
                allowedIncomeCategories = allowedIncomeCategories,
                linkedRefundCandidateIds = linkedRefundCandidateIds,
            )
        val baseDrafts =
            darkApplyPlatformImportFallbacks(
                rows = rows,
                drafts = basePrefillDrafts,
                accounts = accounts,
                expenseCategories = expenseCategories,
                incomeCategories = incomeCategories,
                fallbackCategories = fallbackCategories,
                formatId = formatId,
                savedDrafts = emptyMap(),
                sessionBoundAssetAccountIds = sessionBoundAssetAccountIds,
                preferredFundingAccountId = preferredFundingAccountId,
                accountMappings = accountMappings,
            )
        return DarkImportPrefillOutcome(
            drafts = drafts,
            baseDrafts = baseDrafts,
            accounts = accounts,
            expenseCategories = expenseCategories,
            incomeCategories = incomeCategories,
            fallbackCategories = fallbackCategories,
        )
    }

    private fun loadAllPreviewSessionPage(
        query: QueryImportReviewRows,
        ledgerId: LedgerId,
        sessionInputRef: String,
    ): ImportReviewRowsPageResult {
        val allRows = mutableListOf<ImportReviewRow>()
        val seenCandidateIds = mutableSetOf<ImportCandidateId>()
        val seenCursors = mutableSetOf<String>()
        var afterCandidateId: String? = null
        var pageCount = 0
        while (true) {
            if (pageCount >= DARK_IMPORT_PREVIEW_MAX_PAGES) return ImportReviewRowsPageResult.Unavailable
            pageCount += 1
            val page =
                try {
                    query.querySessionPage(
                        ledgerId,
                        sessionInputRef,
                        DARK_IMPORT_PREVIEW_PAGE_SIZE,
                        afterCandidateId,
                        includeTotalCount = false,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    ImportReviewRowsPageResult.Unavailable
                }
            if (page !is ImportReviewRowsPageResult.Page) return ImportReviewRowsPageResult.Unavailable
            val nextCursor = page.nextAfterCandidateId?.takeIf { it.isNotBlank() }
            if (page.rows.isEmpty()) {
                if (nextCursor != null) return ImportReviewRowsPageResult.Unavailable
                break
            }
            for (row in page.rows) {
                if (seenCandidateIds.add(row.candidateId)) {
                    allRows += row
                }
            }
            if (nextCursor == null) break
            if (nextCursor == afterCandidateId || !seenCursors.add(nextCursor)) {
                return ImportReviewRowsPageResult.Unavailable
            }
            afterCandidateId = nextCursor
        }
        return ImportReviewRowsPageResult.Page(rows = allRows, nextAfterCandidateId = null)
    }

    private fun loadPreviewSessionInLease(
        facade: P503LedgerFacade,
        sessionInputRef: String,
        formatId: String,
        preferredFundingAccountId: AccountId? = null,
    ): DarkImportPreviewResult {
        val query =
            facade.queryImportReviewRows
                ?: return DarkImportPreviewResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)
        val page =
            try {
                loadAllPreviewSessionPage(query, facade.ledgerId, sessionInputRef)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ImportReviewRowsPageResult.Unavailable
            }
        if (page !is ImportReviewRowsPageResult.Page) {
            return DarkImportPreviewResult.Unavailable(DARK_IMPORT_READ_FAILED_MESSAGE)
        }
        // Keep explicitly deselected rows visible in preview so the user can re-select them; the
        // selection seeding below still honors sessionSelectedOverride = false as a deselection.
        val rows = page.rows
        val savedDrafts = restoreSavedDrafts(facade, sessionInputRef, rows)
        val sessionLinks =
            try {
                facade.importAccountLinkRead?.loadSessionAccountLinks(facade.ledgerId, sessionInputRef)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }.orEmpty()
        val accountMappings = LinkedHashMap<String, AccountId>()
        val inlineMappings =
            try {
                facade.importAccountLinkRead?.loadAccountMappings(facade.ledgerId, formatId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        inlineMappings?.let(accountMappings::putAll)
        sessionLinks.forEach { link ->
            link.mappedAccountId?.let { accountMappings[link.accountLinkKey] = it }
        }
        val initialOptions = loadInitialImportOptions(facade)
        val outcome =
            darkPrefillImportDrafts(
                facade = facade,
                rows = rows,
                formatId = formatId,
                savedDrafts = savedDrafts,
                allowedScope = darkImportAllowedScope(initialOptions),
                initialOptions = initialOptions,
                accountMappings = accountMappings,
                sessionBoundAssetAccountIds = sessionLinks.mapNotNull { it.mappedAccountId },
                preferredFundingAccountId = preferredFundingAccountId,
            )
        val items =
            rows.mapNotNull { row ->
                val draft = outcome.drafts[row.candidateId] ?: savedDrafts[row.candidateId]
                darkImportPreviewItem(
                    facade = facade,
                    row = row,
                    draft = draft,
                    baseDraft = outcome.baseDrafts[row.candidateId],
                )
            }
        return DarkImportPreviewResult.Loaded(
            DarkImportPreviewSession(
                sessionInputRef = sessionInputRef,
                formatId = formatId,
                items = items,
                accounts = outcome.accounts,
                expenseCategories = outcome.expenseCategories,
                incomeCategories = outcome.incomeCategories,
                nextAfterCandidateId = page.nextAfterCandidateId,
                fallbackCategoryIds = darkImportFallbackCategoryIds(outcome.fallbackCategories),
            ),
        )
    }

    private fun restoreSavedDrafts(
        facade: P503LedgerFacade,
        sessionInputRef: String,
        rows: List<ImportReviewRow>,
    ): Map<ImportCandidateId, ImportDecisionDraft> {
        val inputs =
            try {
                facade.importSessionPrefillRead?.loadSessionDecisionDrafts(facade.ledgerId, sessionInputRef)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }.orEmpty()
        return restoreImportDecisionDrafts(rows, inputs) { row, input ->
            if (row.candidateKind == "mixed_payment") {
                darkMixedTargetPrecisionForIds(facade, input.assetAccountId, input.creditLiabilityAccountId)
            } else {
                null
            }
        }
    }

    private fun loadPreviewMerchantCategories(
        facade: P503LedgerFacade,
        formatId: String,
    ): Map<String, CategoryId> =
        try {
            facade.importMerchantMemory?.loadMerchantCategories(facade.ledgerId, formatId)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }.orEmpty()

    private fun loadPreviewLegacyMappings(
        facade: P503LedgerFacade,
        rows: List<ImportReviewRow>,
    ): List<ImportMappingRecord> {
        val legacy =
            try {
                facade.importSessionPrefillRead?.loadAllImportMappings(facade.ledgerId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }.orEmpty()
        val port = facade.importMapping ?: return legacy
        val seen = LinkedHashSet<Pair<ImportMappingDimension, String>>()
        val records =
            legacy +
                buildList {
                    for (row in rows) {
                        for (dimension in ImportMappingDimension.entries) {
                            val key = importMappingSemanticKey(row, dimension) ?: continue
                            if (!seen.add(dimension to key)) continue
                            val record =
                                try {
                                    port.readMapping(facade.ledgerId, dimension, key)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (failure: Exception) {
                                    null
                                } ?: continue
                            add(record)
                        }
                    }
                }
        return records
    }

    private fun linkedRefundCandidateIds(
        facade: P503LedgerFacade,
        rows: List<ImportReviewRow>,
    ): Set<ImportCandidateId> =
        buildSet {
            for (row in rows) {
                if (row.route != null || !importRowIsRefundFallbackCandidate(row)) continue
                val detail =
                    try {
                        queryCandidateDetailBoundary(facade, facade.ledgerId, row.candidateId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        null
                    }
                val routing = (detail as? ImportCandidateDetailResult.Found)?.detail?.refundRouting
                if (routing is ImportRefundRouting.Linked) add(row.candidateId)
            }
        }

    private fun ensurePreviewFallbacks(
        facade: P503LedgerFacade,
        needs: com.unifiedledger.ui.ImportFallbackNeeds,
    ): ImportFallbackCategories {
        val requested =
            needs.expenseOther ||
                needs.incomeOther ||
                needs.redPacketExpense ||
                needs.redPacketIncome ||
                needs.transferFeeExpense
        if (!requested) return ImportFallbackCategories()
        val standard =
            try {
                facade.importFallbackCategory?.ensureStandardFallbacks(
                    ledgerId = facade.ledgerId,
                    needExpenseOther = needs.expenseOther,
                    needIncomeOther = needs.incomeOther,
                    needRedPacketExpense = needs.redPacketExpense,
                    needRedPacketIncome = needs.redPacketIncome,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            } ?: ImportFallbackCategories()
        val categories =
            if (needs.transferFeeExpense && standard.transferFeeExpenseCategoryId == null) {
                val feeCategoryId =
                    try {
                        facade.importFallbackCategory?.ensureFallbackCategory(
                            ledgerId = facade.ledgerId,
                            kind = CategoryKind.EXPENSE,
                            name = IMPORT_FALLBACK_FEE_CATEGORY_NAME,
                        )
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        null
                    }
                if (feeCategoryId != null) {
                    standard.copy(transferFeeExpenseCategoryId = feeCategoryId)
                } else {
                    standard
                }
            } else {
                standard
            }
        try {
            facade.refreshCatalog()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Best-effort catalog refresh after creating fallback categories.
        }
        return categories
    }

    private fun darkImportPreviewItem(
        facade: P503LedgerFacade,
        row: ImportReviewRow,
        draft: ImportDecisionDraft?,
        baseDraft: ImportDecisionDraft? = null,
    ): DarkImportCandidateItem? {
        val classToken = runCatching { classifyImportCandidate(row) }.getOrNull() ?: return null
        val face = importDecisionFormFace(row)
        val canPreAppendSelect = runCatching { importBatchCanPreAppendSelect(row) }.getOrDefault(false)
        val needsPreAppend = runCatching { importBatchNeedsRoutePreAppend(row) }.getOrDefault(false)
        val noFunds = row.fundingState == ImportFundingState.NO_FUNDS
        val selectable = !noFunds && (classToken.selectable || canPreAppendSelect)
        val status =
            when {
                noFunds -> DarkImportCandidateStatus.INCOMPLETE
                canPreAppendSelect && !classToken.selectable -> DarkImportCandidateStatus.CONFIRMABLE
                else -> darkImportCandidateStatus(classToken)
            }
        val statusLabel =
            when {
                noFunds -> "无资金变动"
                canPreAppendSelect && !classToken.selectable -> "可修正后入账"
                else -> darkImportStatusLabel(classToken)
            }
        val statusHint =
            when {
                noFunds -> "来源显示没有资金变动，不会入账"
                canPreAppendSelect && !classToken.selectable -> "将按所选分类与账户修正后入账"
                else -> darkImportStatusHint(classToken, row)
            }
        val draftMixedPrecision =
            if (row.candidateKind == "mixed_payment") {
                darkMixedTargetPrecisionForIds(facade, draft?.assetAccountId, draft?.creditLiabilityAccountId)
            } else {
                null
            }
        val baseMixedPrecision =
            if (row.candidateKind == "mixed_payment") {
                darkMixedTargetPrecisionForIds(facade, baseDraft?.assetAccountId, baseDraft?.creditLiabilityAccountId)
            } else {
                null
            }
        val draftDecision =
            draft?.let {
                darkDecisionFromDraft(
                    it,
                    row,
                    facade.parseAmount,
                    facade.currency,
                    mixedTargetPrecision = draftMixedPrecision,
                )
            }
                ?: DarkImportConfirmDecision()
        val defaultDecision = draftDecision.withRouteDefaults(row.route)
        val baseDefaultDecision =
            baseDraft?.let { base ->
                darkDecisionFromDraft(
                    base,
                    row,
                    facade.parseAmount,
                    facade.currency,
                    mixedTargetPrecision = baseMixedPrecision,
                ).withRouteDefaults(row.route)
            }
        return DarkImportCandidateItem(
            candidateId = row.candidateId,
            row = row,
            summaryText = buildImportDisplayNote(row.readableFields),
            amountText = importCandidateAmountText(row),
            timeText = importLocalTimeText(row.occurredAt),
            directionLabel = row.directionToken?.let { direction -> importDirectionLabel(row.candidateKind, direction) } ?: "方向未知",
            candidateKindLabel = importCandidateKindLabel(row),
            status = status,
            statusLabel = statusLabel,
            statusHint = statusHint,
            duplicateStatus = row.duplicateStatus,
            duplicateStatusLabel = row.duplicateStatus?.let(::importDuplicateStatusLabel),
            sourceInputRef = row.sourceInputRef,
            sessionRecordOrdinal = row.sessionRecordOrdinal,
            usesIncomeCategory = importCandidateUsesIncomeCategory(row) || (needsPreAppend && row.directionToken == "in"),
            needsCategory = face?.requiresCategory == true || needsPreAppend,
            accountSlots = importCandidateAccountSlots(row).mapNotNull(::darkImportAccountSlot),
            routeSequence = row.route?.sequence,
            defaultDecision = defaultDecision,
            selectable = selectable,
            needsRoutePreAppend = needsPreAppend,
            baseDefaultDecision = baseDefaultDecision,
        )
    }

    private fun saveEditedMerchantMemories(
        facade: P503LedgerFacade,
        formatId: String,
        rows: List<ImportReviewRow>,
        drafts: Map<ImportCandidateId, ImportDecisionDraft>,
        userEditedCategoryCandidateIds: Set<ImportCandidateId>,
        fallbackCategoryIds: Set<CategoryId>,
        updatedAt: String,
    ) {
        if (userEditedCategoryCandidateIds.isEmpty()) return
        val memory = facade.importMerchantMemory ?: return
        val catalog =
            try {
                facade.currentAuthoritativeCatalog()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            } ?: return
        val expenseAllowed =
            try {
                QueryManualExpenseOptions(facade.ledgerId, catalog)
                    .queryOptions()
                    .expenseCategories
                    .map { it.categoryId }
                    .toSet()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                emptySet()
            }
        val incomeAllowed =
            try {
                QueryManualIncomeOptions(facade.ledgerId, catalog)
                    .queryOptions()
                    .incomeCategories
                    .map { it.categoryId }
                    .toSet()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                emptySet()
            }
        val memories =
            collectUserMerchantCategoryMemories(
                rows = rows,
                userEditedDraftCandidateIds = userEditedCategoryCandidateIds,
                existingDrafts = drafts,
                allowedExpenseCategories = expenseAllowed,
                allowedIncomeCategories = incomeAllowed,
                excludedFallbackCategoryIds = fallbackCategoryIds,
            )
        if (memories.isEmpty()) return
        try {
            memory.saveMerchantCategories(facade.ledgerId, formatId, memories, updatedAt)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Best-effort memory write; the already-confirmed decision is unaffected.
        }
    }

    private fun preAppendDarkBatchRoute(
        facade: P503LedgerFacade,
        ledgerId: LedgerId,
        item: ImportBatchItem,
        row: ImportReviewRow,
        draft: ImportDecisionDraft,
        createdAt: String,
        onRequestBuilt: ((ImportRouteRevisionRequest, String?) -> Unit)? = null,
    ): ImportBatchRoutePreAppendOutcome {
        if (!importBatchNeedsRoutePreAppend(row)) return ImportBatchRoutePreAppendOutcome.NotNeeded
        val requestId =
            item.routeRequestId
                ?: return ImportBatchRoutePreAppendOutcome.Skipped(IMPORT_BATCH_DISPATCH_UNAVAILABLE)
        val replace =
            facade.replaceImportCandidateRoute
                ?: return ImportBatchRoutePreAppendOutcome.Skipped(IMPORT_BATCH_DISPATCH_UNAVAILABLE)
        val isRefund = importRowIsRefundFallbackCandidate(row)
        val routing =
            if (isRefund) {
                val detail =
                    try {
                        queryCandidateDetailBoundary(facade, ledgerId, item.candidateId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        null
                    }
                (detail as? ImportCandidateDetailResult.Found)?.detail?.refundRouting
            } else {
                null
            }
        val fundingAccountId = draft.fundingAccountId
        val kind: ImportRouteKind
        val categoryId: CategoryId?
        val originalTransactionId: TransactionId?
        val inheritedCategoryId: String?
        when {
            isRefund ->
                when (routing) {
                    is ImportRefundRouting.Linked -> {
                        kind = ImportRouteKind.REFUND_RECEIPT
                        categoryId = null
                        originalTransactionId = TransactionId(routing.originalTransactionId)
                        inheritedCategoryId = routing.categoryId
                    }

                    is ImportRefundRouting.Unlinked -> {
                        kind = ImportRouteKind.REFUND_FALLBACK_INCOME
                        categoryId =
                            draft.categoryId
                                ?: return ImportBatchRoutePreAppendOutcome.Skipped(IMPORT_BATCH_DECISION_INCOMPLETE)
                        originalTransactionId = null
                        inheritedCategoryId = null
                    }

                    is ImportRefundRouting.Blocked,
                    null,
                    -> return ImportBatchRoutePreAppendOutcome.Skipped(IMPORT_BATCH_ITEM_NOT_CONFIRMABLE)
                }

            else -> {
                kind =
                    if (row.directionToken == "out") {
                        ImportRouteKind.ORDINARY_EXPENSE
                    } else {
                        ImportRouteKind.ORDINARY_INCOME
                    }
                categoryId =
                    draft.categoryId
                        ?: return ImportBatchRoutePreAppendOutcome.Skipped(IMPORT_BATCH_DECISION_INCOMPLETE)
                originalTransactionId = null
                inheritedCategoryId = null
            }
        }
        if (fundingAccountId == null) {
            return ImportBatchRoutePreAppendOutcome.Skipped(IMPORT_BATCH_DECISION_INCOMPLETE)
        }
        val reviewFlags = importRouteRepairReviewFlags(row, routing)
        val request =
            ImportRouteRevisionRequest(
                identity = ImportRequestIdentity(ledgerId, requestId),
                candidateId = item.candidateId,
                expectedContentHash = item.expectedContentHash ?: row.contentHash,
                routeKind = kind,
                categoryId = categoryId,
                fundingAccountId = fundingAccountId,
                originalTransactionId = originalTransactionId,
                reviewFlags = reviewFlags,
                expectedLatestSequence = item.route?.sequence ?: 0,
                createdAt = createdAt,
            )
        val result =
            try {
                onRequestBuilt?.invoke(request, inheritedCategoryId)
                replace.execute(request)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return ImportBatchRoutePreAppendOutcome.Unknown
            }
        return when (result) {
            is ImportRouteRevisionResult.Accepted ->
                ImportBatchRoutePreAppendOutcome.Ready(
                    ImportBatchRouteSnapshot(
                        sequence = result.sequence,
                        kind = kind,
                        categoryId = categoryId,
                        fundingAccountId = fundingAccountId,
                        fromAccountId = null,
                        toAccountId = null,
                        reviewFlags = reviewFlags,
                        originalTransactionId = originalTransactionId?.value,
                        inheritedCategoryId = inheritedCategoryId,
                    ),
                )

            is ImportRouteRevisionResult.NoChange ->
                ImportBatchRoutePreAppendOutcome.Ready(
                    ImportBatchRouteSnapshot(
                        sequence = result.sequence,
                        kind = kind,
                        categoryId = categoryId,
                        fundingAccountId = fundingAccountId,
                        fromAccountId = null,
                        toAccountId = null,
                        reviewFlags = reviewFlags,
                        originalTransactionId = originalTransactionId?.value,
                        inheritedCategoryId = inheritedCategoryId,
                    ),
                )

            is ImportRouteRevisionResult.Rejected -> ImportBatchRoutePreAppendOutcome.Rejected(result.diagnostic.code)
        }
    }

    private fun recheckUnknownInLease(
        facade: P503LedgerFacade,
        item: ImportBatchItem,
        decisions: Map<ImportCandidateId, DarkImportConfirmDecision>,
        confirmedAt: String,
    ): DarkImportUnknownCheckResult {
        if (item.unknownPhase != ImportBatchUnknownPhase.FORMAL_CONFIRM) {
            return DarkImportUnknownCheckResult.StillUnknown(DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE)
        }
        val query =
            facade.queryImportReviewRows
                ?: return DarkImportUnknownCheckResult.StillUnknown(DARK_IMPORT_UNAVAILABLE_MESSAGE)
        val rowsResult =
            try {
                query.queryRowsForCandidates(facade.ledgerId, listOf(item.candidateId.value))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ImportReviewRowsResult.Unavailable
            }
        if (rowsResult !is ImportReviewRowsResult.Rows) {
            return DarkImportUnknownCheckResult.StillUnknown(DARK_IMPORT_READ_FAILED_MESSAGE)
        }
        val row = rowsResult.rows.firstOrNull { it.candidateId == item.candidateId }
        val drafts =
            mapOf(
                item.candidateId to (item.draft ?: darkDraftFor(row, decisions[item.candidateId], facade)),
            )
        val useCases =
            try {
                facade.importConfirmUseCases?.invoke()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        val context =
            importUnknownCheckContext(
                item = item,
                rows = rowsResult,
                drafts = drafts,
                confirmedAt = confirmedAt,
                useCases = useCases,
                ledgerId = facade.ledgerId,
                parseAmount = facade.parseAmount,
                defaultCurrency = facade.currency,
            )
        return when (val outcome = runImportUnknownItemCheck(context) { useCase, request -> useCase.execute(request) }) {
            is ImportUnknownCheckOutcome.Confirmed -> DarkImportUnknownCheckResult.Confirmed(outcome.receipt)
            is ImportUnknownCheckOutcome.Conflict -> DarkImportUnknownCheckResult.Conflict(outcome.code)
            ImportUnknownCheckOutcome.StillUnknown ->
                DarkImportUnknownCheckResult.StillUnknown("暂时无法核对入账状态，请稍后再试")
        }
    }

    private fun darkDecisionFromDraft(
        draft: ImportDecisionDraft,
        row: ImportReviewRow,
        parseAmount: ParseManualExpenseAmount,
        defaultCurrency: CurrencyUnit,
        mixedTargetPrecision: Int? = null,
    ): DarkImportConfirmDecision {
        val rowCurrency = darkRowCurrency(row) ?: defaultCurrency
        val currency =
            if (row.candidateKind == "mixed_payment" && mixedTargetPrecision != null && mixedTargetPrecision in 0..18) {
                rowCurrency.copy(precision = mixedTargetPrecision)
            } else {
                rowCurrency
            }

        fun legMinor(text: String): Long? =
            if (text.isBlank()) {
                null
            } else {
                when (val parsed = parseAmount.parse(text, currency)) {
                    is ParseManualExpenseAmount.Result.Valid -> parsed.minorUnits
                    is ParseManualExpenseAmount.Result.Invalid -> null
                }
            }
        return DarkImportConfirmDecision(
            categoryId = draft.categoryId,
            fundingAccountId = draft.fundingAccountId,
            fromAccountId = draft.fromAccountId,
            toAccountId = draft.toAccountId,
            creditLiabilityAccountId = draft.creditLiabilityAccountId,
            originalTransactionId = draft.originalTransactionId,
            assetAccountId = draft.assetAccountId,
            assetLegMinor = legMinor(draft.assetLegAmountText),
            creditLegMinor = legMinor(draft.creditLegAmountText),
            confirmedAtText = draft.confirmedAtText,
            assetLegAmountText = draft.assetLegAmountText,
            creditLegAmountText = draft.creditLegAmountText,
        )
    }

    private fun darkDraftFor(
        row: ImportReviewRow?,
        decision: DarkImportConfirmDecision?,
        facade: P503LedgerFacade,
        mixedTargetPrecision: Int? = null,
    ): ImportDecisionDraft {
        if (decision == null) return ImportDecisionDraft()
        val currency = row?.let(::darkRowCurrency) ?: facade.currency
        val legPrecision =
            if (row?.candidateKind == "mixed_payment") {
                (
                    mixedTargetPrecision
                        ?: darkMixedTargetPrecisionForIds(facade, decision.assetAccountId, decision.creditLiabilityAccountId)
                )?.takeIf { it in 0..18 }
                    ?: currency.precision
            } else {
                currency.precision
            }

        fun legText(
            text: String,
            minor: Long?,
        ): String = darkLegAmountText(text, minor, legPrecision)
        return ImportDecisionDraft(
            categoryId = decision.categoryId,
            fundingAccountId = decision.fundingAccountId,
            fromAccountId = decision.fromAccountId,
            toAccountId = decision.toAccountId,
            creditLiabilityAccountId = decision.creditLiabilityAccountId,
            originalTransactionId = decision.originalTransactionId,
            assetAccountId = decision.assetAccountId,
            assetLegAmountText = legText(decision.assetLegAmountText, decision.assetLegMinor),
            creditLegAmountText = legText(decision.creditLegAmountText, decision.creditLegMinor),
            confirmedAtText = decision.confirmedAtText,
        )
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
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return DarkImportIntakeResult.Unavailable("导入失败，请稍后再试")
            }
        try {
            facade.importIntakeStatisticsRefresh()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Best-effort statistics refresh after an accepted intake.
        }
        return DarkImportIntakeResult.Intaken(outcome = outcome, sessionInputRef = session.inputRef)
    }

    private fun loadPendingInLease(
        facade: P503LedgerFacade,
        sessionInputRef: String?,
        afterCandidateId: String?,
    ): DarkImportPendingPageResult {
        val query = facade.queryImportReviewRows ?: return DarkImportPendingPageResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)
        val pendingRows = ArrayList<ImportReviewRow>()
        val seenCandidateIds = HashSet<ImportCandidateId>()
        val seenCursors = HashSet<String>()
        var cursor = afterCandidateId?.takeIf { it.isNotBlank() }
        cursor?.let(seenCursors::add)
        var nextAfterCandidateId: String? = null
        var reachedKeysetEnd = false
        var pagesRead = 0
        while (true) {
            if (pagesRead >= DARK_IMPORT_PENDING_MAX_PAGES) break
            pagesRead += 1
            val page =
                try {
                    if (sessionInputRef != null) {
                        query.querySessionPage(
                            facade.ledgerId,
                            sessionInputRef,
                            DARK_IMPORT_PENDING_PAGE_SIZE,
                            cursor,
                            includeTotalCount = false,
                        )
                    } else {
                        query.queryPage(
                            facade.ledgerId,
                            DARK_IMPORT_PENDING_PAGE_SIZE,
                            cursor,
                            includeTotalCount = false,
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    ImportReviewRowsPageResult.Unavailable
                }
            if (page !is ImportReviewRowsPageResult.Page) {
                return DarkImportPendingPageResult.Unavailable(DARK_IMPORT_READ_FAILED_MESSAGE)
            }
            pendingRows.addAll(
                page.rows.filter { row ->
                    row.candidateStatus == "pending_confirmation" &&
                        row.sessionSelectedOverride != false &&
                        seenCandidateIds.add(row.candidateId)
                },
            )
            val pageCursor = page.nextAfterCandidateId?.takeIf { it.isNotBlank() }
            if (pageCursor == null || !seenCursors.add(pageCursor)) {
                // The keyset ended, or a cursor that fails to advance would otherwise loop forever
                // and leave a stale 「加载更多」 affordance: stop with no next cursor.
                nextAfterCandidateId = null
                reachedKeysetEnd = true
                break
            }
            nextAfterCandidateId = pageCursor
            if (pendingRows.size.toLong() >= DARK_IMPORT_PENDING_PAGE_SIZE) break
            cursor = pageCursor
        }
        val resolvedNextAfterCandidateId = if (reachedKeysetEnd) null else nextAfterCandidateId
        val sessionRefs =
            (listOfNotNull(sessionInputRef) + pendingRows.map { it.sourceInputRef })
                .filter { it.isNotBlank() }
                .distinct()
        val savedDraftInputs = LinkedHashMap<ImportCandidateId, ImportDecisionDraftInput>()
        sessionRefs.forEach { ref ->
            savedDraftInputs.putAll(loadSessionDrafts(facade, ref))
        }
        val savedDrafts =
            restoreImportDecisionDrafts(pendingRows, savedDraftInputs) { row, input ->
                if (row.candidateKind == "mixed_payment") {
                    darkMixedTargetPrecisionForIds(facade, input.assetAccountId, input.creditLiabilityAccountId)
                } else {
                    null
                }
            }
        val drafts = LinkedHashMap<ImportCandidateId, ImportDecisionDraft>()
        val baseDrafts = LinkedHashMap<ImportCandidateId, ImportDecisionDraft>()
        val groups = pendingRows.groupBy { row -> row.sessionFormatId?.trim()?.takeIf { it.isNotEmpty() } }
        for ((formatId, groupRows) in groups) {
            val (accountMappings, boundAssetIds) =
                loadPendingAccountMappings(facade, formatId, sessionRefs, groupRows)
            val initialOptions = loadInitialImportOptions(facade)
            val outcome =
                darkPrefillImportDrafts(
                    facade = facade,
                    rows = groupRows,
                    formatId = formatId,
                    savedDrafts = savedDrafts,
                    allowedScope = darkImportAllowedScope(initialOptions),
                    initialOptions = initialOptions,
                    accountMappings = accountMappings,
                    sessionBoundAssetAccountIds = boundAssetIds,
                )
            drafts.putAll(outcome.drafts)
            baseDrafts.putAll(outcome.baseDrafts)
        }
        val finalOptions = loadFinalImportOptions(facade)
        val (finalExpenseCategories, finalIncomeCategories) = darkImportCategoryOptionLists(finalOptions)
        val items =
            pendingRows.mapNotNull { row ->
                val draft = drafts[row.candidateId] ?: savedDrafts[row.candidateId]
                darkImportPreviewItem(
                    facade = facade,
                    row = row,
                    draft = draft,
                    baseDraft = baseDrafts[row.candidateId],
                )
            }
        return DarkImportPendingPageResult.Loaded(
            items = items,
            accounts = darkImportAccounts(finalOptions.expenseOptions, finalOptions.incomeOptions, finalOptions.transferOptions, facade),
            expenseCategories = finalExpenseCategories,
            incomeCategories = finalIncomeCategories,
            nextAfterCandidateId = resolvedNextAfterCandidateId,
        )
    }

    private fun loadPendingAccountMappings(
        facade: P503LedgerFacade,
        formatId: String?,
        sessionRefs: List<String>,
        rows: List<ImportReviewRow>,
    ): Pair<Map<String, AccountId>, List<AccountId>> {
        val mappings = LinkedHashMap<String, AccountId>()
        val boundAssetIds = ArrayList<AccountId>()
        if (formatId != null) {
            val formatMappings =
                try {
                    facade.importAccountLinkRead?.loadAccountMappings(facade.ledgerId, formatId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    null
                }
            formatMappings?.let(mappings::putAll)
        }
        val refs = (sessionRefs + rows.map { it.sourceInputRef }).filter { it.isNotBlank() }.distinct()
        refs.forEach { ref ->
            val sessionLinks =
                try {
                    facade.importAccountLinkRead?.loadSessionAccountLinks(facade.ledgerId, ref)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    null
                }.orEmpty()
            sessionLinks.forEach { link ->
                val mapped = link.mappedAccountId ?: return@forEach
                mappings[link.accountLinkKey] = mapped
                boundAssetIds += mapped
            }
        }
        return mappings to boundAssetIds.distinct()
    }

    private fun confirmInLease(
        facade: P503LedgerFacade,
        candidateId: ImportCandidateId,
        decision: DarkImportConfirmDecision,
        existingRequest: ImportCandidateConfirmRequest?,
    ): DarkImportConfirmResult {
        val row = findReviewRow(facade, candidateId)
        var routeKindOverride: ImportRouteKind? = null
        if (existingRequest != null) {
            val routeSnapshots = routeUnknownRequests.value
            val routeKey = routeUnknownKey(facade.ledgerId, existingRequest.identity.requestId)
            val snapshot = routeSnapshots[routeKey]
            val rowRoute = row?.route
            if (snapshot != null) {
                if (row == null) {
                    return routeUnknownFailure(snapshot, existingRequest, DARK_IMPORT_ROUTE_ROW_MISSING_MESSAGE)
                }
                if (rowRoute == null) {
                    return routeUnknownFailure(snapshot, existingRequest, DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE)
                }
                val reason =
                    when {
                        row.contentHash != snapshot.contentHash -> DARK_IMPORT_ROUTE_HASH_CHANGED_MESSAGE
                        !darkRouteProjectionMatches(rowRoute, snapshot.expectedRoute) ->
                            if (snapshot.expectedRoute == null) {
                                DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE
                            } else {
                                DARK_IMPORT_ROUTE_MISMATCH_MESSAGE
                            }
                        else -> DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE
                    }
                return routeUnknownFailure(snapshot, existingRequest, reason)
            }
            // Cache lost: without positive stage proof that this exact request id entered the
            // formal confirm stage, fail closed. Do not use the current row's
            // importBatchNeedsRoutePreAppend() heuristics to decide whether the route check may
            // be skipped.
            if (!hasFormalConfirmAttempt(facade.ledgerId, existingRequest.identity.requestId)) {
                val reason =
                    if (row == null) {
                        DARK_IMPORT_ROUTE_ROW_MISSING_MESSAGE
                    } else {
                        DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE
                    }
                return routeUnknownFailure(
                    snapshot = null,
                    existingRequest = existingRequest,
                    message = reason,
                    routePreAppendUnknown = true,
                )
            }
            // Formal stage proven: still require the current row/hash/route to bind the replay.
            if (row == null) {
                return routeUnknownFailure(
                    snapshot = null,
                    existingRequest = existingRequest,
                    message = "暂未读取到该条明细，无法核对上次确认结果，请稍后重试核对",
                    routePreAppendUnknown = false,
                )
            }
            val requestHasRoute = existingRequest.routeSequence != null
            val rowHashMatches = row.contentHash == existingRequest.expectedContentHash
            val rowRouteSequence = rowRoute?.sequence
            val routeMatches =
                if (requestHasRoute) {
                    rowRouteSequence != null && rowRouteSequence == existingRequest.routeSequence
                } else {
                    rowRoute == null
                }
            if (!rowHashMatches || !routeMatches) {
                val reason =
                    when {
                        !rowHashMatches -> "明细内容已变化，暂不重复提交，请核查明细详情"
                        else -> "入账方式与原操作不一致，暂不重复提交，请核查明细详情"
                    }
                return routeUnknownFailure(
                    snapshot = null,
                    existingRequest = existingRequest,
                    message = reason,
                    routePreAppendUnknown = false,
                )
            }
        }
        val savedRequest =
            existingRequest
                ?: if (row != null && importBatchNeedsRoutePreAppend(row)) {
                    val now = facade.ledgerClock.now().toString()
                    val confirmRequestId =
                        facade.importConfirmRequestIdSource?.invoke()
                            ?: return DarkImportConfirmResult.Rejected("当前版本暂不支持确认入账")
                    val draft = darkDraftFor(row, decision, facade)
                    val item =
                        ImportBatchItem(
                            candidateId = candidateId,
                            requestId = ImportRequestId(confirmRequestId),
                            route = importBatchRouteSnapshot(row),
                            draft = draft,
                            expectedContentHash = row.contentHash,
                            rowPresentAtAuthorization = true,
                            routeRequestId = facade.importRouteRequestIdSource?.invoke()?.let(::ImportRequestId),
                        )
                    var attemptedRouteRequest: ImportRouteRevisionRequest? = null
                    var attemptedInheritedCategoryId: String? = null
                    val routeSnapshot =
                        when (
                            val pre =
                                preAppendDarkBatchRoute(
                                    facade = facade,
                                    ledgerId = facade.ledgerId,
                                    item = item,
                                    row = row,
                                    draft = draft,
                                    createdAt = now,
                                    onRequestBuilt = { request, inheritedCategoryId ->
                                        attemptedRouteRequest = request
                                        attemptedInheritedCategoryId = inheritedCategoryId
                                    },
                                )
                        ) {
                            ImportBatchRoutePreAppendOutcome.NotNeeded -> null
                            is ImportBatchRoutePreAppendOutcome.Ready -> {
                                routeKindOverride = pre.route.kind
                                pre.route
                            }
                            is ImportBatchRoutePreAppendOutcome.Rejected ->
                                return DarkImportConfirmResult.Rejected(importBatchOutcomeReasonText(pre.code))
                            is ImportBatchRoutePreAppendOutcome.Skipped ->
                                return DarkImportConfirmResult.Rejected(importBatchOutcomeReasonText(pre.code))
                            ImportBatchRoutePreAppendOutcome.Unknown -> {
                                val unknownRequest =
                                    buildPreAppendUnknownRequest(
                                        facade = facade,
                                        candidateId = candidateId,
                                        row = row,
                                        decision = decision,
                                        draft = draft,
                                        confirmRequestId = confirmRequestId,
                                        confirmedAt = now,
                                    )
                                val snapshot =
                                    DarkRouteUnknownSnapshot(
                                        confirmRequestId = ImportRequestId(confirmRequestId),
                                        routeRequestId = item.routeRequestId,
                                        contentHash = row.contentHash,
                                        expectedRoute =
                                            attemptedRouteRequest?.let { request ->
                                                darkRouteTargetSnapshotOf(request, attemptedInheritedCategoryId)
                                            },
                                        confirmedAtText = now,
                                        savedRequest = unknownRequest,
                                    )
                                rememberRouteUnknown(facade.ledgerId, snapshot)
                                return DarkImportConfirmResult.UnknownCommit(
                                    savedRequest = snapshot.savedRequest,
                                    message = DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE,
                                    routeRequestId = snapshot.routeRequestId,
                                    routePreAppendUnknown = true,
                                )
                            }
                        }
                    when (
                        val built =
                            buildConfirmRequest(
                                facade = facade,
                                candidateId = candidateId,
                                row = row,
                                decision = decision,
                                routeSnapshot = routeSnapshot,
                                requestIdValue = confirmRequestId,
                                explicitConfirmedAt = now,
                            )
                    ) {
                        is DarkConfirmRequestBuild.Ready -> built.request
                        is DarkConfirmRequestBuild.Failed -> return DarkImportConfirmResult.Rejected(built.message)
                    }
                } else {
                    when (val built = buildConfirmRequest(facade, candidateId, row, decision)) {
                        is DarkConfirmRequestBuild.Ready -> built.request
                        is DarkConfirmRequestBuild.Failed -> return DarkImportConfirmResult.Rejected(built.message)
                    }
                }
        val useCases =
            try {
                facade.importConfirmUseCases?.invoke()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return if (existingRequest != null) {
                    val snapshot =
                        routeUnknownRequests.value[
                            routeUnknownKey(facade.ledgerId, existingRequest.identity.requestId),
                        ]
                    routeUnknownFailure(
                        snapshot = snapshot,
                        existingRequest = existingRequest,
                        message =
                            if (snapshot != null) {
                                DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE
                            } else {
                                "暂时无法核对入账状态，请稍后再试"
                            },
                        routePreAppendUnknown = snapshot != null,
                    )
                } else {
                    DarkImportConfirmResult.Rejected(DARK_IMPORT_CONFIRM_FAILED_MESSAGE)
                }
            }
        val useCase =
            darkConfirmUseCase(useCases, row, savedRequest, routeKindOverride)
                ?: return if (existingRequest != null) {
                    DarkImportConfirmResult.UnknownCommit(existingRequest, "当前版本暂不支持该类型入账")
                } else {
                    DarkImportConfirmResult.Rejected("当前版本暂不支持该类型入账")
                }
        markFormalConfirmAttempt(facade.ledgerId, savedRequest.identity.requestId)
        return try {
            val result =
                when (val decisionResult = useCase.execute(savedRequest)) {
                    is ImportCandidateDecisionResult.Accepted -> DarkImportConfirmResult.Accepted(decisionResult.receipt)
                    is ImportCandidateDecisionResult.NoChange -> DarkImportConfirmResult.NoChange(decisionResult.receipt)
                    is ImportCandidateDecisionResult.Rejected ->
                        DarkImportConfirmResult.Rejected(importBatchOutcomeReasonText(decisionResult.diagnostic.code))
                }
            clearFormalConfirmAttempt(facade.ledgerId, savedRequest.identity.requestId)
            result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            DarkImportConfirmResult.UnknownCommit(savedRequest, DARK_IMPORT_UNKNOWN_COMMIT_MESSAGE)
        }
    }

    private fun recheckRouteUnknownInLease(
        facade: P503LedgerFacade,
        candidateId: ImportCandidateId,
        existingRequest: ImportCandidateConfirmRequest,
        routeRequestId: ImportRequestId?,
    ): DarkImportConfirmResult {
        val confirmRequestId = existingRequest.identity.requestId
        val stored = routeUnknownRequests.value[routeUnknownKey(facade.ledgerId, confirmRequestId)]
        val snapshot =
            stored
                ?: DarkRouteUnknownSnapshot(
                    confirmRequestId = confirmRequestId,
                    routeRequestId = routeRequestId,
                    contentHash = existingRequest.expectedContentHash,
                    expectedRoute = null,
                    confirmedAtText = existingRequest.explicitConfirmedAt.orEmpty(),
                    savedRequest = existingRequest,
                )
        rememberRouteUnknown(facade.ledgerId, snapshot)
        val row = findReviewRow(facade, candidateId)
        val rowRoute = row?.route
        if (row == null) {
            return routeUnknownFailure(snapshot, existingRequest, DARK_IMPORT_ROUTE_ROW_MISSING_MESSAGE)
        }
        if (rowRoute == null) {
            return routeUnknownFailure(snapshot, existingRequest, DARK_IMPORT_ROUTE_UNKNOWN_MESSAGE)
        }
        val reason =
            when {
                row.contentHash != snapshot.contentHash -> DARK_IMPORT_ROUTE_HASH_CHANGED_MESSAGE
                !darkRouteProjectionMatches(rowRoute, snapshot.expectedRoute) ->
                    if (snapshot.expectedRoute == null) {
                        DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE
                    } else {
                        DARK_IMPORT_ROUTE_MISMATCH_MESSAGE
                    }
                else -> DARK_IMPORT_ROUTE_UNVERIFIED_MESSAGE
            }
        // Fail closed: ImportRouteProjection exposes no route request id, so even matching route
        // fields/hash cannot prove the landed route is the exact original route request. Never
        // auto-execute a formal confirm from here; keep the original authorization snapshot intact.
        return routeUnknownFailure(snapshot, existingRequest, reason)
    }

    private fun buildPreAppendUnknownRequest(
        facade: P503LedgerFacade,
        candidateId: ImportCandidateId,
        row: ImportReviewRow,
        decision: DarkImportConfirmDecision,
        draft: ImportDecisionDraft,
        confirmRequestId: String,
        confirmedAt: String,
    ): ImportCandidateConfirmRequest {
        val existingRouteFields =
            row.route?.let { importBatchRouteSnapshot(row)?.let(::importBatchRouteDecisionFields) }
        val mixedPrecision =
            if (row.candidateKind == "mixed_payment") {
                darkMixedTargetPrecisionForIds(facade, decision.assetAccountId, decision.creditLiabilityAccountId)
            } else {
                null
            }
        val decisionFields =
            existingRouteFields
                ?: darkDecisionFieldsFor(row, decision, mixedPrecision)
                ?: ImportConfirmDecisionFields.OrdinaryFlow(
                    categoryId = draft.categoryId ?: decision.categoryId ?: CategoryId(""),
                    fundingAccountId = draft.fundingAccountId ?: decision.fundingAccountId ?: AccountId(""),
                )
        return ImportCandidateConfirmRequest(
            identity = ImportRequestIdentity(facade.ledgerId, ImportRequestId(confirmRequestId)),
            candidateId = candidateId,
            expectedContentHash = row.contentHash,
            explicitConfirmedAt = confirmedAt,
            decisionFields = decisionFields,
            routeSequence = row.route?.sequence,
            displayNote = buildImportDisplayNote(row.readableFields),
        )
    }

    private fun findReviewRow(
        facade: P503LedgerFacade,
        candidateId: ImportCandidateId,
    ): ImportReviewRow? {
        val result =
            try {
                facade.queryImportReviewRows?.query(facade.ledgerId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            } as? ImportReviewRowsResult.Rows
        return result?.rows?.firstOrNull { it.candidateId == candidateId }
    }

    private fun buildConfirmRequest(
        facade: P503LedgerFacade,
        candidateId: ImportCandidateId,
        row: ImportReviewRow?,
        decision: DarkImportConfirmDecision,
        routeSnapshot: ImportBatchRouteSnapshot? = null,
        requestIdValue: String? = null,
        explicitConfirmedAt: String? = null,
    ): DarkConfirmRequestBuild {
        if (row == null) return DarkConfirmRequestBuild.Failed("找不到这条待确认明细，请刷新后重试")
        val route = row.route
        val decisionFields: ImportConfirmDecisionFields
        val routeSequence: Int?
        if (routeSnapshot != null) {
            decisionFields =
                importBatchRouteDecisionFields(routeSnapshot)
                    ?: return DarkConfirmRequestBuild.Failed("入账方式信息不完整，请刷新后重试")
            routeSequence = routeSnapshot.sequence
        } else if (route != null) {
            val snapshot =
                importBatchRouteSnapshot(row)
                    ?: return DarkConfirmRequestBuild.Failed("入账方式信息不完整，请刷新后重试")
            decisionFields =
                importBatchRouteDecisionFields(snapshot)
                    ?: return DarkConfirmRequestBuild.Failed("入账方式信息不完整，请刷新后重试")
            routeSequence = snapshot.sequence
        } else {
            val mixedPrecision =
                if (row.candidateKind == "mixed_payment") {
                    darkMixedTargetPrecisionForIds(facade, decision.assetAccountId, decision.creditLiabilityAccountId)
                        ?: return DarkConfirmRequestBuild.Failed(DARK_IMPORT_MIXED_TARGET_PRECISION_MESSAGE)
                } else {
                    null
                }
            decisionFields =
                darkDecisionFieldsFor(row, decision, mixedPrecision)
                    ?: return DarkConfirmRequestBuild.Failed(darkDecisionMissingMessage(row))
            routeSequence = null
        }
        val resolvedRequestId =
            requestIdValue
                ?: facade.importConfirmRequestIdSource?.invoke()
                ?: return DarkConfirmRequestBuild.Failed("当前版本暂不支持确认入账")
        val request =
            ImportCandidateConfirmRequest(
                identity = ImportRequestIdentity(facade.ledgerId, ImportRequestId(resolvedRequestId)),
                candidateId = candidateId,
                expectedContentHash = row.contentHash,
                explicitConfirmedAt = explicitConfirmedAt ?: facade.ledgerClock.now().toString(),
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
                    } catch (cancelled: CancellationException) {
                        throw cancelled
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
                } catch (cancelled: CancellationException) {
                    throw cancelled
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
        val port = facade.importSessionSelection ?: return DarkImportIgnoreResult.Failed("当前版本暂不支持忽略这条明细")
        val ordinal = item.sessionRecordOrdinal ?: return DarkImportIgnoreResult.Failed("找不到这条待确认明细，请刷新后重试")
        if (item.sourceInputRef.isBlank()) return DarkImportIgnoreResult.Failed("找不到这条待确认明细，请刷新后重试")
        val result =
            try {
                port.recordSelection(facade.ledgerId, item.sourceInputRef, ordinal, selected = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                null
            }
        return when (result) {
            is ImportSessionSelectionWriteResult.Recorded -> DarkImportIgnoreResult.Ignored
            ImportSessionSelectionWriteResult.RowNotFound -> DarkImportIgnoreResult.Failed("找不到这条待确认明细，请刷新后重试")
            ImportSessionSelectionWriteResult.ConfirmedDuplicateBlocked -> DarkImportIgnoreResult.Failed("该明细已确认为重复，不会入账")
            null -> DarkImportIgnoreResult.Failed(DARK_IMPORT_IGNORE_FAILED_MESSAGE)
        }
    }
}

private data class DarkRouteTargetSnapshot(
    val routeKind: ImportRouteKind,
    val categoryId: CategoryId? = null,
    val fundingAccountId: AccountId? = null,
    val fromAccountId: AccountId? = null,
    val toAccountId: AccountId? = null,
    val originalTransactionId: TransactionId? = null,
    val reviewFlags: String? = null,
    val inheritedCategoryId: String? = null,
)

private data class DarkRouteUnknownSnapshot(
    val confirmRequestId: ImportRequestId,
    val routeRequestId: ImportRequestId?,
    val contentHash: String,
    val expectedRoute: DarkRouteTargetSnapshot?,
    val confirmedAtText: String,
    val savedRequest: ImportCandidateConfirmRequest,
)

private fun darkRouteTargetSnapshotOf(
    request: ImportRouteRevisionRequest,
    inheritedCategoryId: String?,
): DarkRouteTargetSnapshot =
    DarkRouteTargetSnapshot(
        routeKind = request.routeKind,
        categoryId = request.categoryId,
        fundingAccountId = request.fundingAccountId,
        fromAccountId = request.fromAccountId,
        toAccountId = request.toAccountId,
        originalTransactionId = request.originalTransactionId,
        reviewFlags = request.reviewFlags,
        inheritedCategoryId = inheritedCategoryId,
    )

/**
 * Compares every route field the read projection exposes with the original request. The current
 * read model (`ImportRouteProjection`) does NOT expose a route request id, so a field match alone
 * can never prove the landed route came from the exact original request; callers must still fail
 * closed until a read model carries comparable request identity.
 */
private fun darkRouteProjectionMatches(
    route: ImportRouteProjection,
    expected: DarkRouteTargetSnapshot?,
): Boolean {
    if (expected == null) return false
    return route.kind == expected.routeKind &&
        route.categoryId == expected.categoryId?.value &&
        route.fundingAccountId == expected.fundingAccountId?.value &&
        route.fromAccountId == expected.fromAccountId?.value &&
        route.toAccountId == expected.toAccountId?.value &&
        route.originalTransactionId == expected.originalTransactionId?.value &&
        route.reviewFlags == expected.reviewFlags &&
        (expected.inheritedCategoryId == null || route.inheritedCategoryId == expected.inheritedCategoryId)
}

private sealed interface DarkConfirmRequestBuild {
    data class Ready(
        val request: ImportCandidateConfirmRequest,
    ) : DarkConfirmRequestBuild

    data class Failed(
        val message: String,
    ) : DarkConfirmRequestBuild
}

private sealed interface ResumeBatchRebuildOutcome {
    data class Ready(
        val items: List<ImportBatchItem>,
    ) : ResumeBatchRebuildOutcome

    data class Reject(
        val message: String,
    ) : ResumeBatchRebuildOutcome
}

private fun darkRouteSnapshotMatchesProjection(
    snapshot: ImportBatchRouteSnapshot,
    route: ImportRouteProjection,
): Boolean =
    snapshot.sequence == route.sequence &&
        snapshot.kind == route.kind &&
        snapshot.categoryId?.value == route.categoryId &&
        snapshot.fundingAccountId?.value == route.fundingAccountId &&
        snapshot.fromAccountId?.value == route.fromAccountId &&
        snapshot.toAccountId?.value == route.toAccountId &&
        snapshot.reviewFlags == route.reviewFlags &&
        snapshot.originalTransactionId == route.originalTransactionId &&
        snapshot.inheritedCategoryId == route.inheritedCategoryId

private data class PreparedDarkBatch(
    val items: List<ImportBatchItem>,
    val rowsResult: ImportReviewRowsResult,
    val drafts: Map<ImportCandidateId, ImportDecisionDraft>,
    val confirmedAt: String,
    val routeCreatedAt: String,
)

private sealed interface PreparedBatchOutcome {
    data class Ready(
        val batch: PreparedDarkBatch,
    ) : PreparedBatchOutcome

    data class Immediate(
        val result: DarkImportBatchResult,
    ) : PreparedBatchOutcome
}

private sealed interface ChunkLeaseResult {
    data class Done(
        val outcome: ChunkDispatchOutcome,
    ) : ChunkLeaseResult

    data class Failed(
        val message: String,
    ) : ChunkLeaseResult
}

private data class ChunkDispatchOutcome(
    val outcomes: List<DarkImportBatchOutcome>,
    val remaining: List<ImportBatchItem>,
    val pausedUnknownItem: ImportBatchItem?,
)

private fun loadSessionDrafts(
    facade: P503LedgerFacade,
    sessionInputRef: String?,
): Map<ImportCandidateId, ImportDecisionDraftInput> {
    if (sessionInputRef == null) return emptyMap()
    val port = facade.importSessionPrefillRead ?: return emptyMap()
    return try {
        port.loadSessionDecisionDrafts(facade.ledgerId, sessionInputRef)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        emptyMap()
    }
}

private fun darkImportAccounts(
    expenseOptions: ManualExpenseOptions?,
    incomeOptions: ManualIncomeOptions?,
    transferOptions: ManualTransferOptions?,
    facade: P503LedgerFacade,
): List<DarkImportAccountOption> {
    val accounts = LinkedHashMap<AccountId, DarkImportAccountOption>()
    val snapshot =
        try {
            facade.catalogSnapshot()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }
    snapshot
        ?.manageableAccounts
        .orEmpty()
        .forEach { account ->
            accounts[account.accountId] =
                DarkImportAccountOption(
                    accountId = account.accountId,
                    label = account.name.ifEmpty { account.accountId.value },
                    kind = account.kind,
                    active = account.active,
                    currencyPrecision = account.currency.precision,
                )
        }

    fun add(option: PaymentAccountOption) {
        if (option.accountId !in accounts) {
            accounts[option.accountId] =
                DarkImportAccountOption(
                    accountId = option.accountId,
                    label = option.label,
                    kind = AccountKind.ASSET,
                    currencyPrecision = option.currency.precision,
                )
        }
    }
    expenseOptions?.paymentAccounts.orEmpty().forEach(::add)
    incomeOptions?.receivingAccounts.orEmpty().forEach(::add)
    transferOptions?.ownedAssetAccounts.orEmpty().forEach(::add)
    return accounts.values.toList()
}

private fun darkRowCurrency(row: ImportReviewRow): CurrencyUnit? =
    row.currencyCode?.let { code ->
        row.currencyPrecision?.let { precision -> CurrencyUnit(code, precision) }
    }

private fun DarkImportConfirmDecision.withRouteDefaults(route: ImportRouteProjection?): DarkImportConfirmDecision {
    if (route == null) return this
    return copy(
        categoryId = categoryId ?: route.categoryId?.let(::CategoryId) ?: route.inheritedCategoryId?.let(::CategoryId),
        fundingAccountId = fundingAccountId ?: route.fundingAccountId?.let(::AccountId),
        fromAccountId = fromAccountId ?: route.fromAccountId?.let(::AccountId),
        toAccountId = toAccountId ?: route.toAccountId?.let(::AccountId),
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

internal fun darkDecisionFieldsFor(
    row: ImportReviewRow,
    decision: DarkImportConfirmDecision,
    mixedTargetPrecision: Int? = null,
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
            val sourcePrecision = darkImportAmountPrecision(row)
            val targetPrecision = mixedTargetPrecision?.takeIf { it in 0..18 } ?: return null
            val assetLegMinor =
                darkResolveDecisionLegMinor(
                    text = decision.assetLegAmountText,
                    minorUnits = decision.assetLegMinor,
                    precision = targetPrecision,
                )
            val creditLegMinor =
                darkResolveDecisionLegMinor(
                    text = decision.creditLegAmountText,
                    minorUnits = decision.creditLegMinor,
                    precision = targetPrecision,
                )
            val totalMinor =
                row.amountMinor?.let { darkNormalizeMinorPrecisionExact(it, sourcePrecision, targetPrecision) }
            if (
                categoryId != null &&
                assetAccountId != null &&
                creditAccountId != null &&
                assetLegMinor != null &&
                creditLegMinor != null &&
                totalMinor != null &&
                darkMixedLegsMatchTotal(assetLegMinor, creditLegMinor, totalMinor)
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
    routeKindOverride: ImportRouteKind? = null,
): ConfirmImportCandidate? {
    if (useCases == null) return null
    val routeKind = routeKindOverride ?: row?.route?.kind
    if (request.routeSequence != null) {
        if (routeKind != null) {
            importConfirmUseCaseForRoute(useCases, routeKind)?.let { return it }
        }
    } else if (row != null) {
        importConfirmUseCaseFor(useCases, row)?.let { return it }
    }
    return when (request.decisionFields) {
        is ImportConfirmDecisionFields.TransferFlow -> useCases.transferFlow
        is ImportConfirmDecisionFields.OrdinaryFlow ->
            if (request.routeSequence != null && routeKind == ImportRouteKind.REFUND_RECEIPT) {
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

/**
 * Lightweight default fake for the dark import seam. Untouched callers and tests can extend it and
 * override only the surface they exercise; every Feature #6 method keeps the interface's safe
 * fail-closed default unless overridden, and the availability flags default to false.
 */
open class FakeDarkImportGateway : DarkImportGateway {
    override var sessionManagementAvailable: Boolean = false

    override var routeReplacementAvailable: Boolean = false

    override var ledgerId: LedgerId? = null

    override fun currentTimeText(): String? = null

    override fun availableFormats(): List<DarkImportFormatOption> = emptyList()

    override fun subscribePickResults(listener: ((ImportFilePickResult) -> Unit)?): () -> Unit = {}

    override fun launchFilePick(format: ImportFormatId): Boolean = false

    override suspend fun intakePickedFile(
        format: ImportFormatId,
        file: PickedImportFile,
    ): DarkImportIntakeResult = DarkImportIntakeResult.Unavailable(DARK_IMPORT_UNAVAILABLE_MESSAGE)

    override suspend fun loadPendingCandidates(
        sessionInputRef: String?,
        afterCandidateId: String?,
    ): DarkImportPendingPageResult = DarkImportPendingPageResult.Unavailable(DARK_IMPORT_READ_FAILED_MESSAGE)

    override suspend fun confirmCandidate(
        candidateId: ImportCandidateId,
        decision: DarkImportConfirmDecision,
        existingRequest: ImportCandidateConfirmRequest?,
    ): DarkImportConfirmResult = DarkImportConfirmResult.Rejected(DARK_IMPORT_CONFIRM_FAILED_MESSAGE)

    override suspend fun ignoreCandidate(
        candidateId: ImportCandidateId,
        item: DarkImportCandidateItem,
    ): DarkImportIgnoreResult = DarkImportIgnoreResult.Failed(DARK_IMPORT_IGNORE_FAILED_MESSAGE)
}
