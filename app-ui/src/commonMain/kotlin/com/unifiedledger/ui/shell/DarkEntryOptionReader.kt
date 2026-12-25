package com.unifiedledger.ui.shell

import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.occurredAtLocalDateText
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

internal suspend fun readOptions(
    leaseScope: LedgerLeaseScope,
    facade: P503LedgerFacade,
    generation: Int,
): DarkEntryOptionsResult {
    if (!leaseScope.isCurrentGeneration(generation)) return DarkEntryOptionsResult.Unavailable(NOT_READY_MESSAGE)
    val (expenseOptions, incomeOptions, transferOptions, lendingOptions, selectionOptions) =
        coroutineScope {
            val expenseDeferred = async { facade.optionsProvider.queryOptions() }
            val incomeDeferred = async { facade.incomeOptionsProvider.queryOptions() }
            val transferDeferred = async { facade.transferOptionsProvider.queryOptions() }
            val lendingDeferred = async { facade.lendingOptionsProvider.queryOptions() }
            val selectionDeferred = async { facade.tagMerchantSelectionOptions() }
            ParallelEntryCatalogQueries(
                expenseOptions = expenseDeferred.await(),
                incomeOptions = incomeDeferred.await(),
                transferOptions = transferDeferred.await(),
                lendingOptions = lendingDeferred.await(),
                selectionOptions = selectionDeferred.await(),
            )
        }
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

private data class ParallelEntryCatalogQueries<A, B, C, D, E>(
    val expenseOptions: A,
    val incomeOptions: B,
    val transferOptions: C,
    val lendingOptions: D,
    val selectionOptions: E,
)
