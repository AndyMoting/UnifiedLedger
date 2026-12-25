package com.unifiedledger.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.TransactionId
import kotlinx.coroutines.CancellationException

@Composable
internal fun DarkTransactionDetailEffects(
    gateway: DarkLedgerReadGateway?,
    transactionId: TransactionId,
    reloadKey: Int,
    reloadNonce: Int,
    tagMerchantGateway: DarkTagMerchantGateway?,
    importGateway: DarkImportGateway?,
    detailIsVoided: Boolean,
    editController: DarkTransactionEditController,
    seededEditKey: String?,
    submittingTracker: DarkSubmittingTracker,
    onLoadingChange: (Boolean) -> Unit,
    onDetailChange: (DarkTransactionDetailData?) -> Unit,
    onLoadErrorChange: (String?) -> Unit,
    onEditSeeded: (String, String, String, CategoryId?, AccountId?) -> Unit,
    onEditExpandedChange: (Boolean) -> Unit,
    onAnnotationChange: (DarkTransactionAnnotation?) -> Unit,
    onAnnotationCatalogChange: (DarkTagMerchantCatalog?) -> Unit,
    onRouteReplacementAvailableChange: (Boolean) -> Unit,
) {
    LaunchedEffect(editController.unknownRequestId) {
        if (editController.unknownRequestId != null) onEditExpandedChange(true)
    }
    DisposableEffect(Unit) {
        onDispose { submittingTracker.reset() }
    }

    LaunchedEffect(gateway, transactionId, reloadKey, reloadNonce) {
        val active = gateway
        if (active == null) {
            onLoadingChange(false)
            onDetailChange(null)
            onLoadErrorChange(DARK_DETAIL_UNWIRED_MESSAGE)
            return@LaunchedEffect
        }
        onLoadingChange(true)
        onLoadErrorChange(null)
        val result =
            try {
                active.loadTransactionDetail(transactionId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkTransactionDetailResult.Unavailable(DARK_DETAIL_READ_FAILED_MESSAGE)
            }
        onLoadingChange(false)
        when (result) {
            is DarkTransactionDetailResult.Loaded -> {
                onDetailChange(result.data)
                val origin = result.data.editOrigin
                val editKey = "${result.data.transactionId.value}:${origin?.currentVersionId?.value}"
                if (editKey != seededEditKey) {
                    onEditSeeded(
                        editKey,
                        origin?.amountText.orEmpty(),
                        origin?.note.orEmpty(),
                        origin?.categoryId,
                        origin?.fundingAccountId,
                    )
                }
                editController.clearForReload()
            }
            is DarkTransactionDetailResult.Unavailable -> {
                onDetailChange(null)
                onLoadErrorChange(result.message)
            }
        }
    }

    LaunchedEffect(tagMerchantGateway, transactionId, reloadKey, reloadNonce) {
        val active = tagMerchantGateway
        if (active == null || !active.annotationAvailable) {
            onAnnotationChange(null)
            onAnnotationCatalogChange(null)
            return@LaunchedEffect
        }
        val annotationResult =
            try {
                active.loadTransactionAnnotation(transactionId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        val catalogResult =
            try {
                active.loadCatalog()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        if (annotationResult is DarkTransactionAnnotationResult.Loaded) {
            onAnnotationChange(annotationResult.annotation)
            onAnnotationCatalogChange((catalogResult as? DarkTagMerchantCatalogResult.Loaded)?.catalog)
        } else {
            onAnnotationChange(null)
            onAnnotationCatalogChange(null)
        }
    }

    LaunchedEffect(importGateway, transactionId, reloadKey, reloadNonce, detailIsVoided) {
        val active = importGateway
        if (active == null || !active.routeReplacementAvailable || detailIsVoided) {
            onRouteReplacementAvailableChange(false)
            return@LaunchedEffect
        }
        onRouteReplacementAvailableChange(
            try {
                when (active.previewRouteReplacement(transactionId)) {
                    is DarkRouteReplacementPreviewResult.Available -> true
                    is DarkRouteReplacementPreviewResult.NotOffered,
                    is DarkRouteReplacementPreviewResult.InvalidRead,
                    -> false
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            },
        )
    }
}
