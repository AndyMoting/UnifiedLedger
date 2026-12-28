package com.unifiedledger.ui.shell

import com.unifiedledger.application.RecurringBillSuggestionTarget
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import kotlin.time.Instant
import com.unifiedledger.domain.CounterpartyId as DomainCounterpartyId

sealed interface DarkEntrySubmitRequest {
    val note: String

    val tagIds: Set<TagId> get() = emptySet()

    val merchantId: MerchantId? get() = null

    val originalAmountInfo: OriginalAmountInfo? get() = null

    data class Expense(
        val amount: Money,
        val categoryId: CategoryId,
        val paymentAccountId: AccountId,
        override val note: String,
        override val tagIds: Set<TagId> = emptySet(),
        override val merchantId: MerchantId? = null,
        override val originalAmountInfo: OriginalAmountInfo? = null,
        val recurringTarget: RecurringBillSuggestionTarget? = null,
    ) : DarkEntrySubmitRequest

    data class Income(
        val amount: Money,
        val categoryId: CategoryId,
        val receivingAccountId: AccountId,
        override val note: String,
        override val tagIds: Set<TagId> = emptySet(),
        override val merchantId: MerchantId? = null,
        override val originalAmountInfo: OriginalAmountInfo? = null,
    ) : DarkEntrySubmitRequest

    data class Transfer(
        val amount: Money,
        val sourceAccountId: AccountId,
        val destinationAccountId: AccountId,
        override val note: String,
        override val originalAmountInfo: OriginalAmountInfo? = null,
    ) : DarkEntrySubmitRequest

    data class Refund(
        val originalTransactionId: TransactionId,
        val amount: Money,
        val destinationAccountId: AccountId,
        val arrivedAt: Instant? = null,
    ) : DarkEntrySubmitRequest {
        override val note: String get() = ""
    }

    data class Lend(
        val counterpartyId: DomainCounterpartyId,
        val fundingAccountId: AccountId,
        val amount: Money,
        override val note: String,
        override val tagIds: Set<TagId> = emptySet(),
        override val merchantId: MerchantId? = null,
        val occurredAt: Instant? = null,
        override val originalAmountInfo: OriginalAmountInfo? = null,
    ) : DarkEntrySubmitRequest

    data class Collect(
        val counterpartyId: DomainCounterpartyId,
        val destinationAccountId: AccountId,
        val principal: Money,
        val interest: Money,
        val interestCategoryId: CategoryId?,
        override val note: String,
        override val tagIds: Set<TagId> = emptySet(),
        override val merchantId: MerchantId? = null,
        val occurredAt: Instant? = null,
        override val originalAmountInfo: OriginalAmountInfo? = null,
    ) : DarkEntrySubmitRequest
}

sealed interface DarkEntryOptionsResult {
    data class Loaded(
        val options: DarkEntryOptions,
    ) : DarkEntryOptionsResult

    data class Unavailable(
        val message: String,
    ) : DarkEntryOptionsResult
}

sealed interface DarkEntrySubmitResult {
    data object Success : DarkEntrySubmitResult

    data class Rejected(
        val message: String,
    ) : DarkEntrySubmitResult

    data class UnknownCommit(
        val message: String,
        val frozen: DarkEntryFrozenUnknown? = null,
    ) : DarkEntrySubmitResult
}
