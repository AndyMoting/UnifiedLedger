package com.unifiedledger.ui.shell

import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import kotlinx.coroutines.CancellationException

/** Account-link selection, creation and progression for [DarkMineController]. */
internal class DarkMineAccountLinks(
    private val state: DarkMineCoordinatorState,
) {
    fun inlineCreateErrorFor(target: DarkInlineCreateErrorTarget): String? = with(state) { if (linkMessageTarget == target) linkMessage else null }

    fun clearInlineCreateError(target: DarkInlineCreateErrorTarget? = null) {
        with(state) {
            if (linkMessageTarget != null && (target == null || linkMessageTarget == target)) {
                setLinkMessage(null)
            }
        }
    }

    private fun setLinkMessage(
        message: String?,
        target: DarkInlineCreateErrorTarget? = null,
    ) = with(state) {
        linkMessage = message
        linkMessageTarget = if (message == null) null else target
    }

    suspend fun selectAccountLink(
        accountLinkKey: String,
        accountId: AccountId,
    ) {
        with(state) {
            val currentGateway = gateway ?: return
            val format = activeSessionFormatId ?: return
            if (accountLinkKey in linkBusyKeys) return
            linkBusyKeys = linkBusyKeys + accountLinkKey
            linkMessage = null
            val result =
                try {
                    linkMessageTarget = null
                    currentGateway.saveAccountLink(format, accountLinkKey, accountId)
                } catch (cancelled: CancellationException) {
                    linkBusyKeys = linkBusyKeys - accountLinkKey
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportLinkWriteResult.Failed(DARK_IMPORT_ACCOUNT_LINK_FAILED_MESSAGE)
                }
            linkBusyKeys = linkBusyKeys - accountLinkKey
            when (result) {
                is DarkImportLinkWriteResult.Saved -> {
                    accountLinkSelections = accountLinkSelections + (accountLinkKey to result.accountId)
                    updateAccountLink(accountLinkKey, result.accountId)
                    refreshAccountLinksQuietly()
                }
                is DarkImportLinkWriteResult.Failed -> linkMessage = result.message
            }
        }
    }

    suspend fun createAndLinkAccount(
        accountLinkKey: String,
        name: String,
        kind: AccountKind,
    ) {
        with(state) {
            val currentGateway = gateway ?: return
            val format = activeSessionFormatId ?: return
            if (accountLinkKey in linkBusyKeys) return
            linkBusyKeys = linkBusyKeys + accountLinkKey
            linkMessage = null
            val result =
                try {
                    linkMessageTarget = null
                    currentGateway.createAndLinkAccount(format, accountLinkKey, name, kind).also { writeResult ->
                        if (writeResult is DarkImportLinkWriteResult.Failed) {
                            linkMessageTarget = DarkInlineCreateErrorTarget.AccountLink(accountLinkKey)
                        }
                        if (writeResult is DarkImportLinkWriteResult.Saved) {
                            linkCreateSuccessVersions =
                                linkCreateSuccessVersions + (accountLinkKey to ((linkCreateSuccessVersions[accountLinkKey] ?: 0) + 1))
                        }
                    }
                } catch (cancelled: CancellationException) {
                    linkBusyKeys = linkBusyKeys - accountLinkKey
                    throw cancelled
                } catch (failure: Exception) {
                    linkMessageTarget = DarkInlineCreateErrorTarget.AccountLink(accountLinkKey)
                    DarkImportLinkWriteResult.Failed(DARK_IMPORT_CREATE_ACCOUNT_FAILED_MESSAGE)
                }
            linkBusyKeys = linkBusyKeys - accountLinkKey
            when (result) {
                is DarkImportLinkWriteResult.Saved -> {
                    accountLinkSelections = accountLinkSelections + (accountLinkKey to result.accountId)
                    updateAccountLink(accountLinkKey, result.accountId)
                    refreshAccountLinksQuietly()
                }
                is DarkImportLinkWriteResult.Failed -> linkMessage = result.message
            }
        }
    }

    suspend fun createUnlinkedDefaultAccount(
        name: String,
        kind: AccountKind = AccountKind.ASSET,
    ) {
        with(state) {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) {
                setLinkMessage("请填写账户名称", DarkInlineCreateErrorTarget.UnlinkedDefault)
                return
            }
            val duplicate =
                accountLinkAccounts.any { it.kind == kind && it.label.trim() == trimmed } ||
                    accounts.any { it.kind == kind && it.label.trim() == trimmed }
            if (duplicate) {
                setLinkMessage("已有同名账户", DarkInlineCreateErrorTarget.UnlinkedDefault)
                return
            }
            val currentRead =
                readGateway
                    ?: run {
                        setLinkMessage("当前版本暂不支持新建账户", DarkInlineCreateErrorTarget.UnlinkedDefault)
                        return
                    }
            if (unlinkedAccountCreateBusy) return
            unlinkedAccountCreateBusy = true
            linkMessage = null
            val result =
                try {
                    currentRead.createAccount(kind, trimmed)
                } catch (cancelled: CancellationException) {
                    unlinkedAccountCreateBusy = false
                    throw cancelled
                } catch (failure: Exception) {
                    DarkCreateAccountResult.Failed("新建账户失败，请稍后再试")
                }
            unlinkedAccountCreateBusy = false
            when (result) {
                is DarkCreateAccountResult.Created -> {
                    val option =
                        DarkImportAccountOption(
                            accountId = result.accountId,
                            label = result.label.trim().ifEmpty { trimmed },
                            kind = kind,
                            active = true,
                        )
                    accountLinkAccounts = mergeAccountOption(accountLinkAccounts, option)
                    accounts = mergeAccountOption(accounts, option)
                    accountLinksError = null
                    linkMessage = null
                    if (kind == AccountKind.ASSET) {
                        unlinkedDefaultAccountId = result.accountId
                        unlinkedDefaultUserEdited = true
                    }
                    unlinkedCreateSuccessVersion += 1
                    onCatalogChanged()
                }
                is DarkCreateAccountResult.Failed ->
                    setLinkMessage(result.message, DarkInlineCreateErrorTarget.UnlinkedDefault)
            }
        }
    }

    private fun mergeAccountOption(
        current: List<DarkImportAccountOption>,
        option: DarkImportAccountOption,
    ): List<DarkImportAccountOption> =
        if (current.any { it.accountId == option.accountId }) {
            current.map { existing -> if (existing.accountId == option.accountId) option else existing }
        } else {
            current + option
        }

    private fun updateAccountLink(
        accountLinkKey: String,
        accountId: AccountId,
    ) {
        with(state) {
            val option = accountLinkAccounts.firstOrNull { it.accountId == accountId }
            accountLinks =
                accountLinks.map { link ->
                    if (link.accountLinkKey != accountLinkKey) {
                        link
                    } else {
                        val status =
                            when {
                                option == null -> DarkImportAccountLinkStatus.MISSING
                                !option.active -> DarkImportAccountLinkStatus.INACTIVE
                                else -> DarkImportAccountLinkStatus.LINKED
                            }
                        link.copy(mappedAccountId = accountId, status = status)
                    }
                }
        }
    }

    private suspend fun refreshAccountLinksQuietly() {
        with(state) {
            val ref = activeSessionInputRef ?: return
            val currentGateway = gateway ?: return
            val result =
                try {
                    currentGateway.loadAccountLinks(ref)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    return
                }
            if (result is DarkImportAccountLinksResult.Loaded) {
                accountLinks = result.links
                accountLinkAccounts = result.accounts
                unlinkedRowCount = result.unlinkedRowCount
                val keys = result.links.map { it.accountLinkKey }.toSet()
                accountLinkSelections = accountLinkSelections.filterKeys { it in keys }
                sessionCoordinator.updateUnlinkedDefaultAccount()
            }
        }
    }

    suspend fun proceedToPreview() {
        with(state) {
            if (unmappedCount > 0) {
                setLinkMessage("还有 $unmappedCount 个支付方式未关联账户")
                return
            }
            val currentGateway = gateway
            val format = activeSessionFormatId
            if (currentGateway != null && format != null) {
                val pendingSelections =
                    accountLinks.filter { link ->
                        val selected = accountLinkSelections[link.accountLinkKey] ?: return@filter false
                        !(link.isLinked && link.mappedAccountId == selected)
                    }
                for (link in pendingSelections) {
                    val selected = accountLinkSelections[link.accountLinkKey] ?: continue
                    linkBusyKeys = linkBusyKeys + link.accountLinkKey
                    val result =
                        try {
                            currentGateway.saveAccountLink(format, link.accountLinkKey, selected)
                        } catch (cancelled: CancellationException) {
                            linkBusyKeys = linkBusyKeys - link.accountLinkKey
                            throw cancelled
                        } catch (failure: Exception) {
                            DarkImportLinkWriteResult.Failed(DARK_IMPORT_ACCOUNT_LINK_FAILED_MESSAGE)
                        }
                    linkBusyKeys = linkBusyKeys - link.accountLinkKey
                    when (result) {
                        is DarkImportLinkWriteResult.Saved -> updateAccountLink(link.accountLinkKey, result.accountId)
                        is DarkImportLinkWriteResult.Failed -> {
                            setLinkMessage(result.message)
                            return
                        }
                    }
                }
            }
            enterPreview()
        }
    }
}
