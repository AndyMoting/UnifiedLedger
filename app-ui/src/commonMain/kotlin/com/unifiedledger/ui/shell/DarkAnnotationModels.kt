package com.unifiedledger.ui.shell

import com.unifiedledger.application.AnnotationFailureCode
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId

data class DarkTransactionAnnotation(
    val transactionId: TransactionId,
    val tagIds: Set<TagId>,
    val merchantId: MerchantId?,
    val annotationRevision: Long,
    val currentVersionId: TransactionVersionId,
    val retainedTagIds: Set<TagId>,
    val retainedMerchantId: MerchantId?,
    val originalAmountInfo: OriginalAmountInfo? = null,
)

sealed interface DarkTransactionAnnotationResult {
    data class Loaded(
        val annotation: DarkTransactionAnnotation,
    ) : DarkTransactionAnnotationResult

    data class Unavailable(
        val message: String,
    ) : DarkTransactionAnnotationResult
}

sealed interface DarkAnnotationUpdateOutcome {
    data class Accepted(
        val newAnnotationRevision: Long,
    ) : DarkAnnotationUpdateOutcome

    data class NoChange(
        val newAnnotationRevision: Long,
    ) : DarkAnnotationUpdateOutcome

    data class Rejected(
        val failureCode: AnnotationFailureCode,
        val message: String,
    ) : DarkAnnotationUpdateOutcome

    data class Conflict(
        val failureCode: AnnotationFailureCode,
        val message: String,
    ) : DarkAnnotationUpdateOutcome

    data class Unavailable(
        val message: String,
    ) : DarkAnnotationUpdateOutcome
}

/** Record of one annotation update request, including the retained association passed through. */
internal data class DarkAnnotationUpdateRequest(
    val transactionId: TransactionId,
    val tagIds: Set<TagId>,
    val merchantId: MerchantId?,
    val expectedAnnotationRevision: Long,
    val expectedCurrentVersionId: TransactionVersionId,
    val retainedTagIds: Set<TagId>,
    val retainedMerchantId: MerchantId?,
    val originalAmountInfo: OriginalAmountInfo? = null,
)
