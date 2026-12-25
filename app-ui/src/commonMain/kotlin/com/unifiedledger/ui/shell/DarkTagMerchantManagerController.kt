package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.TagMerchantFailureCode
import com.unifiedledger.domain.CatalogItemKind
import kotlinx.coroutines.CancellationException

internal enum class DarkTagMerchantManagerTab(
    val label: String,
) {
    TAGS("标签"),
    MERCHANTS("商家"),
    COUNTERPARTIES("往来对象"),
}

internal fun darkManagerSupportsDelete(tab: DarkTagMerchantManagerTab): Boolean = tab != DarkTagMerchantManagerTab.COUNTERPARTIES

internal fun darkManagerSupportsDelete(kind: CatalogItemKind?): Boolean = kind == CatalogItemKind.TAG || kind == CatalogItemKind.MERCHANT

internal class DarkTagMerchantManagerController(
    private val gateway: DarkTagMerchantGateway?,
    private val onBusyChanged: ((Boolean) -> Unit)? = null,
) {
    var catalog by mutableStateOf<DarkTagMerchantCatalog?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var feedbackMessage by mutableStateOf<String?>(null)
        private set
    var feedbackIsError by mutableStateOf(false)
        private set

    val catalogAvailable: Boolean
        get() = gateway?.catalogAvailable == true

    val counterpartyAvailable: Boolean
        get() = gateway?.counterpartyAvailable == true

    /** Dismissal and exit navigation are blocked while any catalog write is in flight. */
    val canDismiss: Boolean
        get() = !busy

    private fun updateBusy(value: Boolean) {
        if (busy == value) return
        busy = value
        onBusyChanged?.invoke(value)
    }

    suspend fun load(): DarkTagMerchantCatalogResult {
        loading = true
        loadError = null
        val active = gateway
        if (active == null) {
            loading = false
            loadError = "当前暂不支持标签与商家管理"
            catalog = null
            return DarkTagMerchantCatalogResult.Unavailable(loadError.orEmpty())
        }
        val result =
            try {
                active.loadCatalog()
            } catch (cancelled: CancellationException) {
                loading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkTagMerchantCatalogResult.Unavailable(DARK_TAG_MERCHANT_CATALOG_UNAVAILABLE_MESSAGE)
            } finally {
                loading = false
            }
        when (result) {
            is DarkTagMerchantCatalogResult.Loaded -> {
                catalog = result.catalog
                loadError = null
            }
            is DarkTagMerchantCatalogResult.Unavailable -> {
                catalog = null
                loadError = result.message
            }
        }
        return result
    }

    fun clearFeedback() {
        feedbackMessage = null
        feedbackIsError = false
    }

    suspend fun createTag(name: String): DarkTagMerchantCommandOutcome = runCatalogCommand { it.createCatalogItem(CatalogItemKind.TAG, name) }

    suspend fun createMerchant(name: String): DarkTagMerchantCommandOutcome = runCatalogCommand { it.createCatalogItem(CatalogItemKind.MERCHANT, name) }

    suspend fun renameItem(
        item: DarkTagMerchantItem,
        name: String,
    ): DarkTagMerchantCommandOutcome = runCatalogCommand { it.renameCatalogItem(item.id, name, item.revision, item.kind) }

    suspend fun setItemActive(
        item: DarkTagMerchantItem,
        active: Boolean,
    ): DarkTagMerchantCommandOutcome = runCatalogCommand { it.setCatalogItemActive(item.id, active, item.revision, item.kind) }

    suspend fun deleteItem(item: DarkTagMerchantItem): DarkTagMerchantCommandOutcome = runCatalogCommand { it.deleteCatalogItem(item.id, item.revision, item.kind) }

    suspend fun createCounterparty(name: String): DarkCounterpartyCommandOutcome = runCounterpartyCommand { it.createCounterparty(name) }

    suspend fun renameCounterparty(
        item: DarkCounterpartyItem,
        name: String,
    ): DarkCounterpartyCommandOutcome = runCounterpartyCommand { it.renameCounterparty(item.id, name) }

    suspend fun setCounterpartyActive(
        item: DarkCounterpartyItem,
        active: Boolean,
    ): DarkCounterpartyCommandOutcome = runCounterpartyCommand { it.setCounterpartyActive(item.id, active) }

    private suspend fun runCatalogCommand(
        operation: suspend (DarkTagMerchantGateway) -> DarkTagMerchantCommandOutcome,
    ): DarkTagMerchantCommandOutcome {
        val active =
            gateway
                ?: return DarkTagMerchantCommandOutcome.Unavailable("当前暂不支持标签与商家管理")
        if (busy) return DarkTagMerchantCommandOutcome.Unavailable("正在处理，请稍候")
        updateBusy(true)
        clearFeedback()
        val result =
            try {
                operation(active)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkTagMerchantCommandOutcome.Unavailable("操作未生效，请稍后再试")
            } finally {
                updateBusy(false)
            }
        when (result) {
            DarkTagMerchantCommandOutcome.Accepted -> {
                feedbackMessage = "已保存"
                feedbackIsError = false
                reloadAfterWrite()
            }
            DarkTagMerchantCommandOutcome.NoChange -> {
                feedbackMessage = "没有变化"
                feedbackIsError = false
                reloadAfterWrite()
            }
            is DarkTagMerchantCommandOutcome.Rejected -> {
                feedbackMessage = result.message
                feedbackIsError = true
            }
            is DarkTagMerchantCommandOutcome.Conflict -> {
                feedbackMessage =
                    if (
                        result.failureCode == TagMerchantFailureCode.TAG_MERCHANT_REVISION_CONFLICT ||
                        result.failureCode == TagMerchantFailureCode.REQUEST_IDENTITY_CONFLICT
                    ) {
                        "目录已变化，已刷新，请重试"
                    } else {
                        "${result.message}，请重试"
                    }
                feedbackIsError = true
                reloadAfterWrite()
            }
            is DarkTagMerchantCommandOutcome.Unavailable -> {
                feedbackMessage = result.message
                feedbackIsError = true
            }
        }
        return result
    }

    private suspend fun runCounterpartyCommand(
        operation: suspend (DarkTagMerchantGateway) -> DarkCounterpartyCommandOutcome,
    ): DarkCounterpartyCommandOutcome {
        val active =
            gateway
                ?: return DarkCounterpartyCommandOutcome.Unavailable("当前暂不支持往来对象管理")
        if (busy) return DarkCounterpartyCommandOutcome.Unavailable("正在处理，请稍候")
        updateBusy(true)
        clearFeedback()
        val result =
            try {
                operation(active)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkCounterpartyCommandOutcome.Unavailable("操作未生效，请稍后再试")
            } finally {
                updateBusy(false)
            }
        when (result) {
            is DarkCounterpartyCommandOutcome.Accepted -> {
                feedbackMessage = "已保存"
                feedbackIsError = false
                reloadAfterWrite()
            }
            is DarkCounterpartyCommandOutcome.NoChange -> {
                feedbackMessage = "没有变化"
                feedbackIsError = false
                reloadAfterWrite()
            }
            is DarkCounterpartyCommandOutcome.Rejected -> {
                feedbackMessage = result.message
                feedbackIsError = true
            }
            is DarkCounterpartyCommandOutcome.Unavailable -> {
                feedbackMessage = result.message
                feedbackIsError = true
            }
        }
        return result
    }

    private suspend fun reloadAfterWrite() {
        load()
    }
}
