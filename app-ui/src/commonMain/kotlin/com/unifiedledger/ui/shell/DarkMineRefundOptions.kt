package com.unifiedledger.ui.shell

import kotlinx.coroutines.CancellationException

/** Refund original-transaction option loading for [DarkMineController]. */
internal class DarkMineRefundOptions(
    private val state: DarkMineCoordinatorState,
) {
    suspend fun loadRefundOriginalOptionsIfNeeded(force: Boolean = false) =
        with(state) {
            if (refundOriginalOptionsLoading) return@with
            if (!force && (refundOriginalOptions.isNotEmpty() || refundOriginalOptionsError != null)) return@with
            val hasRefund =
                pendingItems.any { item ->
                    item.row.candidateKind == "credit_expense" && item.row.paymentProfileVariant == "credit_expense_refund"
                }
            if (!hasRefund) return@with
            val currentGateway = gateway ?: return@with
            refundOriginalOptionsLoading = true
            refundOriginalOptionsError = null
            val result =
                try {
                    currentGateway.loadRefundOriginalOptionsResult()
                } catch (cancelled: CancellationException) {
                    refundOriginalOptionsLoading = false
                    throw cancelled
                } catch (failure: Exception) {
                    DarkImportRefundOptionsResult.Unavailable(DARK_IMPORT_REFUND_OPTIONS_FAILED_MESSAGE)
                }
            refundOriginalOptionsLoading = false
            when (result) {
                is DarkImportRefundOptionsResult.Loaded -> {
                    refundOriginalOptionsError = null
                    if (result.options.isNotEmpty() || refundOriginalOptions.isEmpty()) {
                        refundOriginalOptions = result.options
                    }
                }
                is DarkImportRefundOptionsResult.Unavailable -> {
                    refundOriginalOptionsError = result.message
                }
            }
        }

    suspend fun retryRefundOriginalOptions() =
        with(state) {
            refundOriginalOptionsError = null
            loadRefundOriginalOptionsIfNeeded(force = true)
        }
}
