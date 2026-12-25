package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateConfirmRequest
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportReceipt
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.ImportDecisionDraft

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
