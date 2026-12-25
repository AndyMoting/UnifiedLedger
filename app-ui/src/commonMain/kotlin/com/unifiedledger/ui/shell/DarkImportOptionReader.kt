package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportFallbackCategories
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.ManualExpenseOptions
import com.unifiedledger.application.ManualIncomeOptions
import com.unifiedledger.application.ManualTransferOptions
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.application.QueryManualExpenseOptions
import com.unifiedledger.application.QueryManualIncomeOptions
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.P503LedgerFacade
import kotlinx.coroutines.CancellationException

internal fun darkImportLoadInitialOptions(facade: P503LedgerFacade): DarkImportOptionBundle {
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

internal fun darkImportLoadRefreshedOptions(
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

internal fun darkImportLoadFinalOptions(facade: P503LedgerFacade): DarkImportOptionBundle {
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

internal fun darkImportAllowedScopeOf(options: DarkImportOptionBundle): DarkImportAllowedScope =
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

internal fun darkImportCategoryOptionListsOf(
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

internal fun darkImportFallbackCategoryIdsOf(fallbackCategories: ImportFallbackCategories): Set<CategoryId> =
    setOfNotNull(
        fallbackCategories.otherExpenseCategoryId,
        fallbackCategories.otherIncomeCategoryId,
        fallbackCategories.wechatRedPacketExpenseCategoryId,
        fallbackCategories.wechatRedPacketIncomeCategoryId,
        fallbackCategories.transferFeeExpenseCategoryId,
    )

internal fun darkImportAllowedCategoriesWithFallbacks(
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

internal fun darkImportAccountOptionsFrom(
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

internal fun darkImportRowCurrency(row: ImportReviewRow): CurrencyUnit? =
    row.currencyCode?.let { code ->
        row.currencyPrecision?.let { precision -> CurrencyUnit(code, precision) }
    }
