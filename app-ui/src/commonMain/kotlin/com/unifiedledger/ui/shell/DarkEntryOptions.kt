package com.unifiedledger.ui.shell

import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.CounterpartyId as DomainCounterpartyId

data class DarkEntryAccountOption(
    val accountId: AccountId,
    val label: String,
)

data class DarkEntryCategoryOption(
    val categoryId: CategoryId,
    val label: String,
)

data class DarkEntryCounterpartyOption(
    val counterpartyId: DomainCounterpartyId,
    val label: String,
)

data class DarkEntryTagOption(
    val tagId: TagId,
    val label: String,
)

data class DarkEntryMerchantOption(
    val merchantId: MerchantId,
    val label: String,
)

data class DarkEntryOptions(
    val currency: CurrencyUnit,
    val accounts: List<DarkEntryAccountOption>,
    val expenseCategories: List<DarkEntryCategoryOption>,
    val incomeCategories: List<DarkEntryCategoryOption>,
    val todayText: String,
    val ledgerId: LedgerId? = null,
    val lendingAccounts: List<DarkEntryAccountOption> = emptyList(),
    val interestCategories: List<DarkEntryCategoryOption> = emptyList(),
    val counterparties: List<DarkEntryCounterpartyOption> = emptyList(),
    val activeTags: List<DarkEntryTagOption> = emptyList(),
    val activeMerchants: List<DarkEntryMerchantOption> = emptyList(),
    val refundAvailable: Boolean = false,
    val lendingAvailable: Boolean = false,
)

/** Minimal options for rendering the unresolved one-tap recovery strip when options failed to load. */
internal fun darkQuickEntryRecoveryOptions(): DarkEntryOptions =
    DarkEntryOptions(
        currency = CurrencyUnit("CNY", 2),
        accounts = emptyList(),
        expenseCategories = emptyList(),
        incomeCategories = emptyList(),
        todayText = "",
    )
