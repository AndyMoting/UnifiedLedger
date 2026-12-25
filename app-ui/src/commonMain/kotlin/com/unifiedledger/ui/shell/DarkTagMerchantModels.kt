package com.unifiedledger.ui.shell

import com.unifiedledger.application.TagMerchantFailureCode
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.domain.CounterpartyId

internal const val DARK_TAG_MERCHANT_CATALOG_UNAVAILABLE_MESSAGE = "暂时读不到标签与商家目录，请稍后再试"
internal const val DARK_TAG_MERCHANT_GENERATION_CHANGED_MESSAGE = "账本数据已更新，请刷新后重试"
internal const val DARK_TAG_MERCHANT_ANNOTATION_UNAVAILABLE_MESSAGE = "当前暂不支持按标签或商家筛选"
internal const val DARK_TAG_MERCHANT_ANNOTATION_READ_FAILED_MESSAGE = "标签与商家数据读取失败，请稍后再试"

/** Mandatory disclosure carried by every merchant monthly accumulation projection. */
internal const val DARK_MERCHANT_ACCUMULATION_DISCLOSURE: String = "不含特殊消费"

data class DarkTagMerchantItem(
    val kind: CatalogItemKind,
    val id: String,
    val name: String,
    val active: Boolean,
    val tombstoned: Boolean,
    val revision: Long,
)

data class DarkCounterpartyItem(
    val id: CounterpartyId,
    val name: String,
    val active: Boolean,
)

data class DarkTagMerchantCatalog(
    val tags: List<DarkTagMerchantItem>,
    val merchants: List<DarkTagMerchantItem>,
    val counterparties: List<DarkCounterpartyItem>,
    val catalogItemVersion: Long,
)

sealed interface DarkTagMerchantCatalogResult {
    data class Loaded(
        val catalog: DarkTagMerchantCatalog,
    ) : DarkTagMerchantCatalogResult

    data class Unavailable(
        val message: String,
    ) : DarkTagMerchantCatalogResult
}

sealed interface DarkTagMerchantCommandOutcome {
    data object Accepted : DarkTagMerchantCommandOutcome

    data object NoChange : DarkTagMerchantCommandOutcome

    data class Rejected(
        val failureCode: TagMerchantFailureCode,
        val message: String,
    ) : DarkTagMerchantCommandOutcome

    data class Conflict(
        val failureCode: TagMerchantFailureCode,
        val message: String,
    ) : DarkTagMerchantCommandOutcome

    data class Unavailable(
        val message: String,
    ) : DarkTagMerchantCommandOutcome
}

sealed interface DarkCounterpartyCommandOutcome {
    data class Accepted(
        val counterparty: DarkCounterpartyItem? = null,
    ) : DarkCounterpartyCommandOutcome

    data class NoChange(
        val counterparty: DarkCounterpartyItem? = null,
    ) : DarkCounterpartyCommandOutcome

    data class Rejected(
        val message: String,
    ) : DarkCounterpartyCommandOutcome

    data class Unavailable(
        val message: String,
    ) : DarkCounterpartyCommandOutcome
}
