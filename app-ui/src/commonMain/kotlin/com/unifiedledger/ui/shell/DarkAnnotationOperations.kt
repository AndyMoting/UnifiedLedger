package com.unifiedledger.ui.shell

import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.P503LedgerFacade

internal fun loadTransactionAnnotationInLease(
    facade: P503LedgerFacade,
    transactionId: TransactionId,
): DarkTransactionAnnotationResult {
    val reader =
        facade.transactionAnnotationReader
            ?: return DarkTransactionAnnotationResult.Unavailable(
                "当前暂不支持修改标签与商家",
            )
    val snapshot =
        reader.load(facade.ledgerId, transactionId)
            ?: return DarkTransactionAnnotationResult.Unavailable(
                "交易不存在或无法读取标签与商家",
            )
    return DarkTransactionAnnotationResult.Loaded(
        DarkTransactionAnnotation(
            transactionId = transactionId,
            tagIds = snapshot.tagIds.toSet(),
            merchantId = snapshot.merchantId,
            annotationRevision = snapshot.currentAnnotationRevision,
            currentVersionId = snapshot.currentVersionId,
            retainedTagIds = snapshot.tagIds.toSet(),
            retainedMerchantId = snapshot.merchantId,
            originalAmountInfo = snapshot.originalAmountInfo,
        ),
    )
}

internal fun updateTransactionAnnotationInLease(
    facade: P503LedgerFacade,
    transactionId: TransactionId,
    tagIds: Set<TagId>,
    merchantId: MerchantId?,
    expectedAnnotationRevision: Long,
    expectedCurrentVersionId: TransactionVersionId,
    retainedTagIds: Set<TagId>,
    retainedMerchantId: MerchantId?,
    originalAmountInfo: OriginalAmountInfo? = null,
): DarkAnnotationUpdateOutcome {
    val command =
        facade.updateTransactionAnnotation
            ?: return DarkAnnotationUpdateOutcome.Unavailable(
                "当前暂不支持修改标签与商家",
            )
    return darkAnnotationUpdateOutcome(
        command.update(
            ledgerId = facade.ledgerId,
            transactionId = transactionId,
            tagIds = tagIds.toList(),
            merchantId = merchantId,
            expectedAnnotationRevision = expectedAnnotationRevision,
            expectedCurrentVersionId = expectedCurrentVersionId,
            retainedTagIds = retainedTagIds,
            retainedMerchantId = retainedMerchantId,
            originalAmountInfo = originalAmountInfo,
        ),
    )
}
