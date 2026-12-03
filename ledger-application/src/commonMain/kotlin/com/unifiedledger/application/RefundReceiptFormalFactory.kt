package com.unifiedledger.application

import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.DomainViolation
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.RefundReceiptCommand
import com.unifiedledger.domain.RefundReceiptIds
import com.unifiedledger.domain.TransactionTimes
import com.unifiedledger.domain.createRefundReceipt

/**
 * D-372 batch 3 C1: the linked asset-refund confirmation factory.
 *
 * It reuses the frozen D-078 [createRefundReceipt] graph: the destination asset account comes from
 * the ordinary decision shape, the inherited category is the one the confirmation already verified
 * against the original, and the original transaction id is the value the store derived inside its
 * own transaction (never a caller-supplied id). The store rejects the confirmation before this
 * factory runs when the relation, category, currency or capacity is not proven.
 */
class RefundReceiptFormalFactory(
    private val catalog: LedgerCatalog,
) : ImportCandidateFormalFactory {
    override fun create(
        input: ImportCandidateFormalizationInput,
        ids: ImportCommitIds,
    ): DomainResult<ImportFormalCommit> {
        val fields =
            input.decisionFields as? ImportConfirmDecisionFields.OrdinaryFlow
                ?: return DomainResult.Failure(DomainViolation.InvalidRefundReceipt)
        val original =
            input.authorizedOriginalTransactionId
                ?: return DomainResult.Failure(DomainViolation.InvalidRefundReceipt)
        if (ids.formalIds.postingIds.size != 2) {
            return DomainResult.Failure(DomainViolation.InvalidRefundReceipt)
        }
        val targetCurrency =
            catalog.accounts
                .firstOrNull { it.id == fields.fundingAccountId && it.ledgerId == input.ledgerId }
                ?.currency
                ?: return DomainResult.Failure(DomainViolation.InvalidRefundReceipt)
        val money =
            when (val normalized = normalizeImportAmountExact(input.resolved, targetCurrency)) {
                is DomainResult.Success -> normalized.value
                is DomainResult.Failure -> return DomainResult.Failure(normalized.violation)
            }
        val occurredAt =
            when (val parsed = parseImportOccurredAt(input.resolved.occurredAt)) {
                is DomainResult.Success -> parsed.value
                is DomainResult.Failure -> return DomainResult.Failure(parsed.violation)
            }
        return when (
            val result =
                createRefundReceipt(
                    catalog,
                    RefundReceiptCommand(
                        ledgerId = input.ledgerId,
                        originalTransactionId = original,
                        amount = money,
                        categoryId = fields.categoryId,
                        destinationAccountId = fields.fundingAccountId,
                        times = TransactionTimes.collapsed(occurredAt),
                    ),
                    RefundReceiptIds(
                        transactionId = ids.formalIds.transactionId,
                        versionId = ids.formalIds.versionId,
                        postingSetId = ids.formalIds.postingSetId,
                        destinationPostingId = ids.formalIds.postingIds[0],
                        expensePostingId = ids.formalIds.postingIds[1],
                    ),
                )
        ) {
            is DomainResult.Success ->
                checkedImportFormalCommit(
                    input,
                    ids,
                    ImportFormalCommit(ids.confirmationId, ids.statusHistoryId, result.value.formalTransaction),
                    catalog,
                )
            is DomainResult.Failure -> DomainResult.Failure(result.violation)
        }
    }
}
