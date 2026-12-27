package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TransactionId
import kotlinx.coroutines.CoroutineScope
import kotlinx.datetime.YearMonth

internal data class DarkDetailHistoryUiState(
    val merchantController: DarkDetailMerchantHistoryController,
    val relatedController: DarkDetailRelatedRecordsController,
    val merchantMonth: YearMonth?,
    val onRetryRelatedRecords: () -> Unit,
    val onRetryMerchantHistory: () -> Unit,
    val onLoadMoreMerchantHistory: () -> Unit,
    val onRetryMerchantAccumulation: () -> Unit,
)

internal data class DarkDetailHistoryPageEffectKey(
    val historyKey: DarkDetailHistoryKey,
    val reloadKey: Int,
    val reloadNonce: Int,
)

internal data class DarkDetailHistoryAccumulationEffectKey(
    val page: DarkDetailHistoryPageEffectKey,
    val month: YearMonth?,
)

/**
 * B09-13-03: composable state holder for the detail sheet's same-merchant history,
 * monthly accumulation and related-records reads. Key changes recreate/invalidate the controllers
 * immediately; generation validation is performed by the controller at the coroutine landing site.
 */
@Composable
internal fun rememberDarkDetailHistoryUiState(
    gateway: DarkLedgerReadGateway?,
    tagMerchantGateway: DarkTagMerchantGateway?,
    transactionId: TransactionId,
    merchantId: MerchantId?,
    ledgerGenerationKey: Int,
    reloadKey: Int,
    reloadNonce: Int,
    detail: DarkTransactionDetailData?,
    scope: CoroutineScope,
): DarkDetailHistoryUiState {
    val ledgerId = gateway?.ledgerId
    val month = darkDetailStatisticsMonth(detail)
    val historyKey =
        DarkDetailHistoryKey(
            transactionId = transactionId,
            merchantId = merchantId,
            ledgerId = ledgerId,
            ledgerGenerationKey = ledgerGenerationKey,
        )
    val pageEffectKey =
        DarkDetailHistoryPageEffectKey(
            historyKey = historyKey,
            reloadKey = reloadKey,
            reloadNonce = reloadNonce,
        )
    val accumulationEffectKey =
        DarkDetailHistoryAccumulationEffectKey(
            page = pageEffectKey,
            month = month,
        )
    val merchantController =
        remember(gateway, tagMerchantGateway, transactionId, merchantId, ledgerId, ledgerGenerationKey) {
            DarkDetailMerchantHistoryController(
                gateway = tagMerchantGateway,
                leaseGeneration = { gateway?.runtimeGeneration },
                isCurrentLeaseGeneration = { generation -> gateway?.isCurrentGeneration(generation) ?: true },
            )
        }
    LaunchedEffect(
        merchantController,
        pageEffectKey,
    ) {
        merchantController.syncKey(historyKey)
        if (merchantId != null) {
            merchantController.loadFirstPage(scope)
        }
    }
    LaunchedEffect(
        merchantController,
        accumulationEffectKey,
    ) {
        merchantController.syncKey(historyKey)
        if (merchantId != null && month != null) {
            merchantController.loadAccumulation(scope, month)
        }
    }
    val relatedController =
        remember(gateway, transactionId, ledgerId, ledgerGenerationKey) {
            DarkDetailRelatedRecordsController(
                leaseGeneration = { gateway?.runtimeGeneration },
                isCurrentLeaseGeneration = { generation -> gateway?.isCurrentGeneration(generation) ?: true },
            )
        }
    LaunchedEffect(relatedController, transactionId, ledgerId, ledgerGenerationKey, reloadKey, reloadNonce) {
        relatedController.syncTransaction(transactionId)
        relatedController.load(scope)
    }
    return DarkDetailHistoryUiState(
        merchantController = merchantController,
        relatedController = relatedController,
        merchantMonth = month,
        onRetryRelatedRecords = { relatedController.load(scope) },
        onRetryMerchantHistory = { merchantController.loadFirstPage(scope) },
        onLoadMoreMerchantHistory = { merchantController.loadMore(scope) },
        onRetryMerchantAccumulation = {
            month?.let { activeMonth -> merchantController.loadAccumulation(scope, activeMonth) }
        },
    )
}
