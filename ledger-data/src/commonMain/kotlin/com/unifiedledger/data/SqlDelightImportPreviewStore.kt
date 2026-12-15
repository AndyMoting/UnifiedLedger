package com.unifiedledger.data

import com.unifiedledger.application.ImportAccountLinkReadPort
import com.unifiedledger.application.ImportAccountLinkSummary
import com.unifiedledger.application.ImportAccountLinkWritePort
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDecisionDraftInput
import com.unifiedledger.application.ImportDecisionDraftShape
import com.unifiedledger.application.ImportLatestMonthReadPort
import com.unifiedledger.application.ImportMappingDimension
import com.unifiedledger.application.ImportMappingRecord
import com.unifiedledger.application.ImportMerchantMemoryPort
import com.unifiedledger.application.ImportSessionPrefillReadPort
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.application.budgetMonthKey
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import kotlin.time.Instant

/**
 * D-376 batch 2: the data-layer owner of the import preview's read/write seams.
 *
 * Every method is a bounded whole-batch operation on the EXISTING owners:
 * - `import_payment_account_mapping` (format-scoped account-link mapping),
 * - `import_merchant_category_memory` (format-scoped merchant memory),
 * - `import_candidate_decision_draft` (the session's saved drafts),
 * - `import_mapping` (the provider-neutral semantic families).
 *
 * The reads never probe per row: one statement reads a session's account-link summaries, one
 * reads a format's account mappings, one the merchant memories, one the session's drafts and one
 * the ledger's semantic mappings. Both write halves run one native atomic upsert per supplied key
 * inside ONE transaction (M-4), so a concurrent reader never observes a half-applied batch and a
 * mixed update/insert batch needs no per-key read.
 */
class SqlDelightImportPreviewStore(
    private val database: LedgerDatabase,
) : ImportAccountLinkReadPort,
    ImportAccountLinkWritePort,
    ImportMerchantMemoryPort,
    ImportSessionPrefillReadPort,
    ImportLatestMonthReadPort {
    /**
     * D-376 batch 3A: the latest imported transaction's `YYYY-MM` month, or null when this ledger
     * has no EFFECTIVE import-created transaction. The pure conversion follows the ONE frozen
     * reporting rule (`MonthlyBuckets.bucketKey` in Asia/Shanghai → `budgetMonthKey`); the
     * projection is used when present and the raw ISO text is the declared fallback for a legacy
     * row whose `statistics_at_epoch_nanos` backfill never ran. Neither fallback invents a month.
     */
    override fun latestImportedStatisticsMonth(ledgerId: LedgerId): String? {
        val row =
            database.ledgerQueries
                .latestImportStatistics(ledgerId.value)
                .executeAsOneOrNull()
                ?: return null
        val instant =
            StatisticsAtProjection.toInstant(row.statistics_at_epoch_nanos)
                ?: runCatching { Instant.parse(row.statistics_at) }.getOrNull()
                ?: return null
        return budgetMonthKey(MonthlyBuckets.bucketKey(instant))
    }

    override fun loadSessionAccountLinks(
        ledgerId: LedgerId,
        inputRef: String,
    ): List<ImportAccountLinkSummary> =
        database.ledgerQueries
            .selectSessionAccountLinkSummaries(ledgerId.value, inputRef)
            .executeAsList()
            .map { row ->
                ImportAccountLinkSummary(
                    accountLinkKey = row.account_link_key,
                    rowCount = row.row_count,
                    mappedAccountId = row.mapped_account_id?.let(::AccountId),
                )
            }

    override fun loadAccountMappings(
        ledgerId: LedgerId,
        formatId: String,
    ): Map<String, AccountId> =
        database.ledgerQueries
            .selectPaymentAccountMappingsForFormat(ledgerId.value, formatId)
            .executeAsList()
            .associate { row -> row.account_link_key to AccountId(row.account_id) }

    override fun countUnlinkedSessionPaymentCandidates(
        ledgerId: LedgerId,
        inputRef: String,
    ): Int =
        database.ledgerQueries
            .unlinkedSessionPaymentCandidateCount(ledgerId.value, inputRef)
            .executeAsOne()
            .toInt()

    override fun loadUnlinkedSessionPaymentCandidateIds(
        ledgerId: LedgerId,
        inputRef: String,
    ): List<String> =
        database.ledgerQueries
            .unlinkedSessionPaymentCandidateIds(ledgerId.value, inputRef)
            .executeAsList()

    override fun saveAccountMappings(
        ledgerId: LedgerId,
        formatId: String,
        mappings: Map<String, AccountId>,
        updatedAt: String,
    ) {
        if (mappings.isEmpty()) return
        database.transaction {
            mappings.forEach { (accountLinkKey, accountId) ->
                // One atomic SQLite upsert per key (M-4): no read-then-write decision, and the
                // whole batch still lands in the single enclosing transaction.
                database.ledgerQueries.upsertPaymentAccountMapping(
                    ledger_id = ledgerId.value,
                    format_id = formatId,
                    account_link_key = accountLinkKey,
                    account_id = accountId.value,
                    updated_at = updatedAt,
                )
            }
        }
    }

    override fun loadMerchantCategories(
        ledgerId: LedgerId,
        formatId: String,
    ): Map<String, CategoryId> =
        database.ledgerQueries
            .selectMerchantCategoryMemoryForFormat(ledgerId.value, formatId)
            .executeAsList()
            .associate { row -> row.merchant_key to CategoryId(row.category_id) }

    override fun saveMerchantCategories(
        ledgerId: LedgerId,
        formatId: String,
        mappings: Map<String, CategoryId>,
        updatedAt: String,
    ) {
        if (mappings.isEmpty()) return
        database.transaction {
            mappings.forEach { (merchantKey, categoryId) ->
                database.ledgerQueries.upsertMerchantCategoryMemory(
                    ledger_id = ledgerId.value,
                    format_id = formatId,
                    merchant_key = merchantKey,
                    category_id = categoryId.value,
                    updated_at = updatedAt,
                )
            }
        }
    }

    override fun loadSessionDecisionDrafts(
        ledgerId: LedgerId,
        inputRef: String,
    ): Map<ImportCandidateId, ImportDecisionDraftInput> {
        val drafts = LinkedHashMap<ImportCandidateId, ImportDecisionDraftInput>()
        database.ledgerQueries
            .selectSessionDecisionDrafts(ledgerId.value, inputRef)
            .executeAsList()
            .forEach { row ->
                // A shape token outside this build's six is a row from a newer build; it is skipped
                // rather than coerced into a form the user never chose.
                val shape = ImportDecisionDraftShape.fromStorage(row.decision_shape) ?: return@forEach
                val candidateId = ImportCandidateId(row.candidate_id)
                drafts[candidateId] =
                    ImportDecisionDraftInput(
                        shape = shape,
                        categoryId = row.category_id?.let(::CategoryId),
                        fundingAccountId = row.funding_account_id?.let(::AccountId),
                        fromAccountId = row.from_account_id?.let(::AccountId),
                        toAccountId = row.to_account_id?.let(::AccountId),
                        creditLiabilityAccountId = row.credit_liability_account_id?.let(::AccountId),
                        assetAccountId = row.asset_account_id?.let(::AccountId),
                        originalTransactionId = row.original_transaction_id?.let(::TransactionId),
                        assetLegMinor = row.asset_leg_minor,
                        creditLegMinor = row.credit_leg_minor,
                        explicitConfirmedAt = row.explicit_confirmed_at,
                    )
            }
        return drafts
    }

    override fun loadAllImportMappings(ledgerId: LedgerId): List<ImportMappingRecord> =
        database.ledgerQueries
            .selectAllImportMappingsForLedger(ledgerId.value)
            .executeAsList()
            .mapNotNull { row ->
                val dimension = ImportMappingDimension.fromStorage(row.dimension) ?: return@mapNotNull null
                ImportMappingRecord(
                    dimension = dimension,
                    semanticKey = row.semantic_key,
                    accountId = row.account_id?.let(::AccountId),
                    categoryId = row.category_id?.let(::CategoryId),
                    updatedAt = row.updated_at,
                )
            }
}
