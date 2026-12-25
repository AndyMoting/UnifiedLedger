package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.domain.AccountId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class DarkAssetAccountManageController(
    private val gateway: DarkCatalogGateway?,
    private val onCatalogChanged: () -> Unit = {},
) {
    val available: Boolean
        get() = gateway?.available == true

    var expandedAccountId by mutableStateOf<AccountId?>(null)
        private set

    var renameText by mutableStateOf("")
        private set

    var pendingToggleAccount by mutableStateOf<DarkAssetAccountItem?>(null)
        private set

    var busyAccountId by mutableStateOf<AccountId?>(null)
        private set

    val isBusy: Boolean
        get() = busyAccountId != null

    var feedbackAccountId by mutableStateOf<AccountId?>(null)
        private set

    var feedbackMessage by mutableStateOf<String?>(null)
        private set

    var feedbackIsError by mutableStateOf(false)
        private set

    fun toggleExpand(account: DarkAssetAccountItem) {
        if (!available || isBusy) return
        if (expandedAccountId == account.accountId) {
            expandedAccountId = null
            pendingToggleAccount = null
        } else {
            expandedAccountId = account.accountId
            renameText = account.name
            pendingToggleAccount = null
            if (feedbackAccountId != account.accountId) {
                feedbackMessage = null
                feedbackIsError = false
            }
        }
    }

    fun updateRenameText(text: String) {
        if (isBusy) return
        renameText = text
    }

    fun requestToggleActive(account: DarkAssetAccountItem) {
        if (!available || isBusy) return
        pendingToggleAccount = account
        feedbackAccountId = account.accountId
        feedbackMessage = null
        feedbackIsError = false
    }

    fun cancelToggleActive() {
        if (isBusy) return
        pendingToggleAccount = null
    }

    fun submitRename(
        scope: CoroutineScope,
        account: DarkAssetAccountItem,
    ): Job? {
        val active = gateway ?: return null
        if (!active.available || isBusy) return null
        val trimmed = renameText.trim()
        if (trimmed.isEmpty()) {
            feedbackAccountId = account.accountId
            feedbackMessage = "名称不能为空"
            feedbackIsError = true
            return null
        }
        busyAccountId = account.accountId
        feedbackAccountId = account.accountId
        feedbackMessage = null
        feedbackIsError = false
        return scope.launch {
            val result =
                try {
                    active.renameAccount(account.accountId, trimmed)
                } catch (cancelled: CancellationException) {
                    busyAccountId = null
                    throw cancelled
                } catch (failure: Exception) {
                    DarkCatalogCommandResult.Failed(DARK_CATALOG_COMMAND_FAILED_MESSAGE)
                }
            busyAccountId = null
            when (result) {
                is DarkCatalogCommandResult.Succeeded -> {
                    feedbackMessage = "已重命名账户"
                    feedbackIsError = false
                    pendingToggleAccount = null
                    onCatalogChanged()
                }
                is DarkCatalogCommandResult.Failed -> {
                    feedbackMessage = result.message
                    feedbackIsError = true
                }
            }
        }
    }

    fun confirmToggleActive(scope: CoroutineScope): Job? {
        val active = gateway ?: return null
        val target = pendingToggleAccount ?: return null
        if (!active.available || isBusy) return null
        val nextActive = !target.active
        busyAccountId = target.accountId
        feedbackAccountId = target.accountId
        feedbackMessage = null
        feedbackIsError = false
        return scope.launch {
            val result =
                try {
                    active.setAccountActive(target.accountId, nextActive)
                } catch (cancelled: CancellationException) {
                    busyAccountId = null
                    throw cancelled
                } catch (failure: Exception) {
                    DarkCatalogCommandResult.Failed(DARK_CATALOG_COMMAND_FAILED_MESSAGE)
                }
            busyAccountId = null
            when (result) {
                is DarkCatalogCommandResult.Succeeded -> {
                    pendingToggleAccount = null
                    feedbackMessage = if (nextActive) "账户已启用" else "账户已停用"
                    feedbackIsError = false
                    onCatalogChanged()
                }
                is DarkCatalogCommandResult.Failed -> {
                    feedbackMessage = result.message
                    feedbackIsError = true
                }
            }
        }
    }
}
