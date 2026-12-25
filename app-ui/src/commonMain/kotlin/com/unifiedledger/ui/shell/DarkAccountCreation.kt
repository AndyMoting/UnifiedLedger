package com.unifiedledger.ui.shell

import com.unifiedledger.application.CatalogCommandResult
import com.unifiedledger.application.CatalogFailureCode
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.P503LedgerFacade

private const val DARK_ACCOUNT_CREATE_MAX_RETRIES = 2

internal fun createAccountInLease(
    facade: P503LedgerFacade,
    kind: AccountKind,
    name: String,
): DarkCreateAccountResult {
    val command = facade.executeCatalogCommand ?: return DarkCreateAccountResult.Failed("当前版本暂不支持新建账户")
    var attempts = 0
    while (attempts <= DARK_ACCOUNT_CREATE_MAX_RETRIES) {
        val snapshot =
            runCatching { facade.catalogSnapshot() }.getOrNull()
                ?: return DarkCreateAccountResult.Failed(DARK_LEDGER_NOT_READY_MESSAGE)
        if (snapshot.manageableAccounts.any { it.kind == kind && it.name == name }) {
            return DarkCreateAccountResult.Failed("已有同名账户")
        }
        val result =
            try {
                command.createAccount(facade.ledgerId, name, kind, snapshot.catalogVersion)
            } catch (failure: Exception) {
                return DarkCreateAccountResult.Failed("新建账户失败，请稍后再试")
            }
        when (result) {
            is CatalogCommandResult.Accepted,
            is CatalogCommandResult.NoChange,
            -> {
                facade.refreshCatalog()
                val created = findCreatedAccount(facade, kind, name)
                return if (created != null) {
                    DarkCreateAccountResult.Created(created.first, created.second)
                } else {
                    DarkCreateAccountResult.Failed("账户已创建，请刷新后查看")
                }
            }

            is CatalogCommandResult.Conflict -> {
                if (result.failureCode == CatalogFailureCode.CATALOG_VERSION_CONFLICT && attempts < DARK_ACCOUNT_CREATE_MAX_RETRIES) {
                    attempts += 1
                    facade.refreshCatalog()
                    continue
                }
                return DarkCreateAccountResult.Failed(darkCatalogFailureMessage(result.failureCode))
            }

            is CatalogCommandResult.Rejected ->
                return DarkCreateAccountResult.Failed(darkCatalogFailureMessage(result.failureCode))
        }
    }
    return DarkCreateAccountResult.Failed("新建账户失败，请稍后再试")
}

private fun findCreatedAccount(
    facade: P503LedgerFacade,
    kind: AccountKind,
    name: String,
): Pair<com.unifiedledger.domain.AccountId, String>? {
    runCatching { facade.catalogSnapshot() }
        .getOrNull()
        ?.manageableAccounts
        ?.firstOrNull { it.kind == kind && it.name == name }
        ?.let { return it.accountId to it.name }
    val catalog = runCatching { facade.currentAuthoritativeCatalog() }.getOrNull() ?: return null
    val account =
        catalog.accounts.firstOrNull { candidate ->
            candidate.ledgerId == facade.ledgerId &&
                candidate.kind == kind &&
                candidate.name == name &&
                candidate.realAccount &&
                candidate.ownedByUser &&
                candidate.systemRole == null
        } ?: return null
    return account.id to account.name
}
