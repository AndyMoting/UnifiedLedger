package com.unifiedledger.ui.shell

import com.unifiedledger.application.CatalogCommandResult
import com.unifiedledger.application.CatalogFailureCode
import com.unifiedledger.application.ImportAccountLinkReadPort
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal suspend fun darkImportLoadAccountLinks(
    leaseScope: LedgerLeaseScope,
    sessionInputRef: String,
): DarkImportAccountLinksResult =
    withContext(Dispatchers.IO) {
        try {
            when (val outcome = leaseScope.leased { facade, _ -> darkImportLoadAccountLinksInLease(facade, sessionInputRef) }) {
                is LeaseOutcome.Completed -> outcome.value
                LeaseOutcome.NotReady -> DarkImportAccountLinksResult.Unavailable(DARK_IMPORT_NOT_READY_MESSAGE)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            DarkImportAccountLinksResult.Unavailable("账户关联读取失败，请稍后再试")
        }
    }

internal suspend fun darkImportSaveAccountLink(
    leaseScope: LedgerLeaseScope,
    onWriteSuccess: () -> Unit,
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

internal suspend fun darkImportCreateAndLinkAccount(
    leaseScope: LedgerLeaseScope,
    onWriteSuccess: () -> Unit,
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
                            darkImportCreateAndLinkInLease(facade, formatId, accountLinkKey, trimmed, kind)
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

private fun darkImportLoadAccountLinksInLease(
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

private fun darkImportCreateAndLinkInLease(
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
                    darkImportFindCreatedAccountId(facade, kind, name)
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

private fun darkImportFindCreatedAccountId(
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
