package com.unifiedledger.ui.shell

import com.unifiedledger.application.ENTRY_NOTE_MAX_CODE_POINTS
import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.VOID_REASON_NOTE_MAX_LENGTH
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.ui.VoidReasonDraft
import com.unifiedledger.ui.voidReasonDraftRejection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope

internal fun darkConfirmVoidAction(
    gateway: DarkLedgerReadGateway?,
    detail: DarkTransactionDetailData?,
    selectedReason: VoidReasonCode?,
    note: String,
    voidController: DarkTransactionVoidController,
    editController: DarkTransactionEditController,
    newRequestId: () -> RequestId,
    scope: CoroutineScope,
    onVoidSuccess: () -> Unit,
) {
    val code = selectedReason
    val active = gateway
    val data = detail
    if (
        code != null &&
        active != null &&
        data != null &&
        !voidController.submitting &&
        voidController.unknownRequestId == null &&
        !editController.submitting &&
        editController.unknownRequestId == null
    ) {
        val draft = VoidReasonDraft(code = code, note = note)
        val rejection = voidReasonDraftRejection(draft)
        if (rejection != null) {
            voidController.voidMessage = "请选择作废原因，且说明不超过 $VOID_REASON_NOTE_MAX_LENGTH 字"
        } else {
            val reason = VoidReason(code, note.ifEmpty { null })
            voidController.submit(
                transactionId = data.transactionId,
                reason = reason,
                newRequestId = newRequestId,
                scope = scope,
                onVoidSuccess = onVoidSuccess,
            )
        }
    }
}

internal fun darkRecheckVoidAction(
    voidController: DarkTransactionVoidController,
    scope: CoroutineScope,
    onVoidSuccess: () -> Unit,
) {
    voidController.recheck(scope = scope, onVoidSuccess = onVoidSuccess)
}

internal fun darkConfirmEditAction(
    gateway: DarkLedgerReadGateway?,
    detail: DarkTransactionDetailData?,
    editAmount: String,
    editCategoryId: CategoryId?,
    editFundingAccountId: AccountId?,
    editNote: String,
    editController: DarkTransactionEditController,
    voidController: DarkTransactionVoidController,
    newRequestId: () -> RequestId,
    scope: CoroutineScope,
    onEditLanded: () -> Unit,
) {
    val active = gateway
    val data = detail
    val origin = data?.editOrigin
    val ledger = active?.ledgerId
    if (
        active != null &&
        data != null &&
        origin != null &&
        ledger != null &&
        !editController.submitting &&
        editController.unknownRequestId == null &&
        !voidController.submitting &&
        voidController.unknownRequestId == null
    ) {
        val request =
            darkCorrectionRequest(
                ledgerId = ledger,
                requestId = newRequestId(),
                origin = origin,
                amountText = editAmount,
                categoryId = editCategoryId,
                fundingAccountId = editFundingAccountId,
                note = editNote,
                fallbackCurrency =
                    data.legs
                        .firstOrNull()
                        ?.amount
                        ?.currency,
            )
        if (request == null) {
            editController.editMessage =
                "请填写有效的金额、分类与资金账户（备注不超过 $ENTRY_NOTE_MAX_CODE_POINTS 字）"
        } else {
            editController.submit(request, scope, onEditLanded)
        }
    }
}

internal fun darkRecheckEditAction(
    editController: DarkTransactionEditController,
    scope: CoroutineScope,
    onEditSuccess: () -> Unit,
) {
    editController.recheck(scope = scope, onEditSuccess = onEditSuccess)
}

internal fun darkRefreshEditDetailAction(
    editController: DarkTransactionEditController,
    onReload: () -> Unit,
) {
    editController.clearForReload()
    onReload()
}

/** Inline detail-sheet annotation save; reuses the same gateway write contract as the full editor. */
internal suspend fun darkSubmitAnnotationEditAction(
    gateway: DarkTagMerchantGateway,
    transactionId: TransactionId,
    tagIds: Set<TagId>,
    merchantId: MerchantId?,
    expectedAnnotationRevision: Long,
    expectedCurrentVersionId: TransactionVersionId,
    retainedTagIds: Set<TagId>,
    retainedMerchantId: MerchantId?,
    originalAmountInfo: OriginalAmountInfo? = null,
): DarkAnnotationUpdateOutcome =
    try {
        gateway.updateTransactionAnnotation(
            transactionId = transactionId,
            tagIds = tagIds,
            merchantId = merchantId,
            expectedAnnotationRevision = expectedAnnotationRevision,
            expectedCurrentVersionId = expectedCurrentVersionId,
            retainedTagIds = retainedTagIds,
            retainedMerchantId = retainedMerchantId,
            originalAmountInfo = originalAmountInfo,
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        DarkAnnotationUpdateOutcome.Unavailable("保存标签与商家失败，请稍后再试")
    }

/** Creates one tag or merchant from the inline detail picker before linking it to the transaction. */
internal suspend fun darkCreateCatalogItemAction(
    gateway: DarkTagMerchantGateway,
    kind: CatalogItemKind,
    name: String,
): DarkTagMerchantCommandOutcome =
    try {
        gateway.createCatalogItem(kind, name)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        DarkTagMerchantCommandOutcome.Unavailable("操作未生效，请稍后再试")
    }
