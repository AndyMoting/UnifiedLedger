package com.unifiedledger.ui.shell

import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.occurredAtLocalDateText

internal fun readOptions(
    leaseScope: LedgerLeaseScope,
    facade: P503LedgerFacade,
    generation: Int,
): DarkEntryOptionsResult {
    if (!leaseScope.isCurrentGeneration(generation)) return DarkEntryOptionsResult.Unavailable(NOT_READY_MESSAGE)
    val expenseOptions = facade.optionsProvider.queryOptions()
    val incomeOptions = facade.incomeOptionsProvider.queryOptions()
    val transferOptions = facade.transferOptionsProvider.queryOptions()
    val lendingOptions = facade.lendingOptionsProvider.queryOptions()
    val accounts = LinkedHashMap<AccountId, DarkEntryAccountOption>()

    fun addAccount(option: PaymentAccountOption) {
        if (option.accountId !in accounts) {
            accounts[option.accountId] =
                DarkEntryAccountOption(accountId = option.accountId, label = option.label)
        }
    }
    expenseOptions.paymentAccounts.forEach(::addAccount)
    transferOptions.ownedAssetAccounts.forEach(::addAccount)
    incomeOptions.receivingAccounts.forEach(::addAccount)
    lendingOptions.ownedAssetAccounts.forEach(::addAccount)

    val lendingAccounts =
        lendingOptions.ownedAssetAccounts
            .distinctBy { it.accountId }
            .map { DarkEntryAccountOption(it.accountId, it.label) }
    val interestCategories =
        lendingOptions.interestCategories.map { DarkEntryCategoryOption(it.categoryId, it.label) }
    val counterparties =
        lendingOptions.counterparties
            .filter { it.active }
            .map { DarkEntryCounterpartyOption(it.counterpartyId, it.name) }
    val selectionOptions = facade.tagMerchantSelectionOptions()
    val activeTags =
        selectionOptions?.tags.orEmpty().map { DarkEntryTagOption(TagId(it.id), it.name) }
    val activeMerchants =
        selectionOptions?.merchants.orEmpty().map { DarkEntryMerchantOption(MerchantId(it.id), it.name) }
    val refundAvailable =
        facade.readManualRefundCandidates != null &&
            facade.submitEntry?.hasRefundDelegate == true &&
            facade.resolveManualRefundCommitStatus != null
    val lendingAvailable =
        facade.submitEntry != null &&
            facade.lendingRequestIdSource != null &&
            facade.resolveLendingCommitStatus != null
    return DarkEntryOptionsResult.Loaded(
        DarkEntryOptions(
            currency = facade.currency,
            accounts = accounts.values.toList(),
            expenseCategories =
                expenseOptions.expenseCategories.map { option ->
                    DarkEntryCategoryOption(option.categoryId, option.label)
                },
            incomeCategories =
                incomeOptions.incomeCategories.map { option ->
                    DarkEntryCategoryOption(option.categoryId, option.label)
                },
            todayText = occurredAtLocalDateText(facade.ledgerClock.now()),
            ledgerId = facade.ledgerId,
            lendingAccounts = lendingAccounts,
            interestCategories = interestCategories,
            counterparties = counterparties,
            activeTags = activeTags,
            activeMerchants = activeMerchants,
            refundAvailable = refundAvailable,
            lendingAvailable = lendingAvailable,
        ),
    )
}
