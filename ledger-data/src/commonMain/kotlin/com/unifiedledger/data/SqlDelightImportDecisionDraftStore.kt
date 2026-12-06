package com.unifiedledger.data

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDecisionDraft
import com.unifiedledger.application.ImportDecisionDraftClearResult
import com.unifiedledger.application.ImportDecisionDraftInput
import com.unifiedledger.application.ImportDecisionDraftPort
import com.unifiedledger.application.ImportDecisionDraftReadResult
import com.unifiedledger.application.ImportDecisionDraftShape
import com.unifiedledger.application.ImportDecisionDraftWriteResult
import com.unifiedledger.application.ImportMappingDimension
import com.unifiedledger.application.ImportMappingPort
import com.unifiedledger.application.ImportMappingRecord
import com.unifiedledger.application.ImportMappingWriteResult
import com.unifiedledger.application.ImportSessionSelectionPort
import com.unifiedledger.application.ImportSessionSelectionRecord
import com.unifiedledger.application.ImportSessionSelectionWriteResult
import com.unifiedledger.application.importDecisionDraftStrayFields
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId

/**
 * D-372 batch 5: the one owner of `import_candidate_decision_draft`.
 *
 * A draft is the user's in-progress decision for one candidate and nothing more: it carries no
 * authorization, no receipt and no formal accounting fact, so it is mutable (unlike every append-only
 * import owner) and never gates a confirm on its own.
 *
 * Isolation is structural: every statement is keyed on `(ledger_id, candidate_id)`, which is also
 * the row's primary key, so a caller holding another ledger's candidate id reads
 * [ImportDecisionDraftReadResult.Absent] and cannot write one. The declared shape is validated
 * before the database is touched ([importDecisionDraftStrayFields] is the same predicate the
 * table's CHECK enforces), and the candidate-existence probe runs inside the write transaction, so
 * an unknown or cross-ledger candidate id can never leave a dangling draft.
 *
 * `draft_revision` is the CAS token. A create (null expected revision) refuses to overwrite an
 * existing draft; an update must present the revision it read, so two editors of the same candidate
 * cannot silently replace each other.
 */
class SqlDelightImportDecisionDraftStore(
    private val database: LedgerDatabase,
) : ImportDecisionDraftPort {
    override fun load(
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
    ): ImportDecisionDraftReadResult = loadDecisionDraft(ledgerId, candidateId)

    override fun save(
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
        input: ImportDecisionDraftInput,
        expectedRevision: Long?,
        updatedAt: String,
    ): ImportDecisionDraftWriteResult {
        val assetLeg = input.assetLegMinor
        val creditLeg = input.creditLegMinor
        if ((assetLeg != null && assetLeg < 0L) || (creditLeg != null && creditLeg < 0L)) {
            return ImportDecisionDraftWriteResult.AmountInvalid
        }
        if (importDecisionDraftStrayFields(input).isNotEmpty()) {
            return ImportDecisionDraftWriteResult.StrayField
        }
        return database.transactionWithResult {
            val candidateExists =
                database.ledgerQueries
                    .selectImportCandidateInLedger(ledgerId.value, candidateId.value)
                    .executeAsOneOrNull()
            if (candidateExists == null) {
                return@transactionWithResult ImportDecisionDraftWriteResult.CandidateNotFound
            }
            val storedRevision =
                database.ledgerQueries
                    .selectImportDecisionDraftRevision(ledgerId.value, candidateId.value)
                    .executeAsOneOrNull()
            if (expectedRevision == null) {
                if (storedRevision != null) {
                    return@transactionWithResult ImportDecisionDraftWriteResult.RevisionConflict
                }
                database.ledgerQueries.insertImportDecisionDraft(
                    ledger_id = ledgerId.value,
                    candidate_id = candidateId.value,
                    decision_shape = input.shape.storageValue,
                    category_id = input.categoryId?.value,
                    funding_account_id = input.fundingAccountId?.value,
                    from_account_id = input.fromAccountId?.value,
                    to_account_id = input.toAccountId?.value,
                    credit_liability_account_id = input.creditLiabilityAccountId?.value,
                    asset_account_id = input.assetAccountId?.value,
                    original_transaction_id = input.originalTransactionId?.value,
                    asset_leg_minor = assetLeg,
                    credit_leg_minor = creditLeg,
                    explicit_confirmed_at = input.explicitConfirmedAt,
                    updated_at = updatedAt,
                )
                return@transactionWithResult ImportDecisionDraftWriteResult.Saved(NEW_DRAFT_REVISION)
            }
            if (storedRevision == null || storedRevision != expectedRevision) {
                return@transactionWithResult ImportDecisionDraftWriteResult.RevisionConflict
            }
            database.ledgerQueries.updateImportDecisionDraft(
                decision_shape = input.shape.storageValue,
                category_id = input.categoryId?.value,
                funding_account_id = input.fundingAccountId?.value,
                from_account_id = input.fromAccountId?.value,
                to_account_id = input.toAccountId?.value,
                credit_liability_account_id = input.creditLiabilityAccountId?.value,
                asset_account_id = input.assetAccountId?.value,
                original_transaction_id = input.originalTransactionId?.value,
                asset_leg_minor = assetLeg,
                credit_leg_minor = creditLeg,
                explicit_confirmed_at = input.explicitConfirmedAt,
                updated_at = updatedAt,
                ledger_id = ledgerId.value,
                candidate_id = candidateId.value,
                draft_revision = expectedRevision,
            )
            if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) {
                return@transactionWithResult ImportDecisionDraftWriteResult.RevisionConflict
            }
            // One increment per successful update, mirrored by the SQL (`draft_revision + 1`).
            ImportDecisionDraftWriteResult.Saved(expectedRevision + 1L)
        }
    }

    override fun clear(
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
        expectedRevision: Long,
    ): ImportDecisionDraftClearResult =
        database.transactionWithResult {
            val storedRevision =
                database.ledgerQueries
                    .selectImportDecisionDraftRevision(ledgerId.value, candidateId.value)
                    .executeAsOneOrNull()
                    ?: return@transactionWithResult ImportDecisionDraftClearResult.Absent
            if (storedRevision != expectedRevision) {
                return@transactionWithResult ImportDecisionDraftClearResult.RevisionConflict
            }
            database.ledgerQueries.deleteImportDecisionDraft(ledgerId.value, candidateId.value, expectedRevision)
            if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) {
                return@transactionWithResult ImportDecisionDraftClearResult.RevisionConflict
            }
            ImportDecisionDraftClearResult.Cleared
        }

    private fun loadDecisionDraft(
        ledgerId: LedgerId,
        candidateId: ImportCandidateId,
    ): ImportDecisionDraftReadResult {
        val row =
            database.ledgerQueries
                .selectImportDecisionDraft(ledgerId.value, candidateId.value)
                .executeAsOneOrNull()
                ?: return ImportDecisionDraftReadResult.Absent
        // The table's CHECK freezes the six shapes this build knows. A token outside them can only
        // come from a file written by a newer build, so the row is reported rather than dropped.
        val shape = ImportDecisionDraftShape.fromStorage(row.decision_shape) ?: return ImportDecisionDraftReadResult.UnsupportedShape
        return ImportDecisionDraftReadResult.Found(
            ImportDecisionDraft(
                candidateId = candidateId,
                input =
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
                    ),
                revision = row.draft_revision,
                updatedAt = row.updated_at,
            ),
        )
    }

    private companion object {
        /** The revision a freshly inserted draft carries; the SQL writes the same literal. */
        const val NEW_DRAFT_REVISION: Long = 1L
    }
}

/**
 * D-372 batch 5: the explicit selection of one physical session row.
 *
 * The read projection owns the default (an unresolved suspected duplicate starts unselected); this
 * store owns the user's override, so a reopen can tell a default from a decision. Both the row read
 * and the duplicate-authority check run in the same transaction as the UPDATE, keyed on
 * `(ledger_id, input_ref, record_ordinal)`: an ordinal from another session or another ledger is
 * [ImportSessionSelectionWriteResult.RowNotFound], and an authoritative `CONFIRMED_DUPLICATE` source
 * refuses an explicit "select" while still allowing the deselection that keeps it out of the batch.
 */
class SqlDelightImportSessionSelectionStore(
    private val database: LedgerDatabase,
) : ImportSessionSelectionPort {
    override fun readSelection(
        ledgerId: LedgerId,
        inputRef: String,
        recordOrdinal: Int,
    ): ImportSessionSelectionRecord? =
        database.ledgerQueries
            .selectImportSessionItemSelectionFacts(ledgerId.value, inputRef, recordOrdinal.toLong())
            .executeAsOneOrNull()
            ?.let { row ->
                ImportSessionSelectionRecord(
                    defaultSelected = row.selected != 0L,
                    overrideSelected = row.selected_override?.let { it != 0L },
                )
            }

    override fun recordSelection(
        ledgerId: LedgerId,
        inputRef: String,
        recordOrdinal: Int,
        selected: Boolean,
    ): ImportSessionSelectionWriteResult =
        database.transactionWithResult {
            val facts =
                database.ledgerQueries
                    .selectImportSessionItemSelectionFacts(ledgerId.value, inputRef, recordOrdinal.toLong())
                    .executeAsOneOrNull()
                    ?: return@transactionWithResult ImportSessionSelectionWriteResult.RowNotFound
            val sourceId = facts.source_id
            if (selected && sourceId != null) {
                val confirmedDuplicate =
                    database.ledgerQueries
                        .hasConfirmedDuplicateForSource(ledgerId.value, sourceId)
                        .executeAsOne()
                if (confirmedDuplicate) {
                    return@transactionWithResult ImportSessionSelectionWriteResult.ConfirmedDuplicateBlocked
                }
            }
            // Only the explicit override changes; the intake default in `selected` is never
            // rewritten, so a reopen keeps telling "never touched" from a user decision.
            database.ledgerQueries.updateImportSessionItemSelected(
                selected_override = if (selected) 1L else 0L,
                ledger_id = ledgerId.value,
                input_ref = inputRef,
                record_ordinal = recordOrdinal.toLong(),
            )
            if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) {
                return@transactionWithResult ImportSessionSelectionWriteResult.RowNotFound
            }
            ImportSessionSelectionWriteResult.Recorded(selected)
        }
}

/**
 * D-372 batch 5: the provider-neutral `import_mapping` read/write port.
 *
 * A mapping only steers future previews; an already-appended route revision keeps the ids it
 * resolved, so a mapping write never rewrites a decision and never touches a source fact. The two
 * writes run in one transaction (update, then insert when no row matched) so a reader can never see
 * a half-applied mapping, and the dimension/target pairing is validated before the database is
 * touched, mirroring the table's CHECK.
 */
class SqlDelightImportMappingStore(
    private val database: LedgerDatabase,
) : ImportMappingPort {
    override fun readMapping(
        ledgerId: LedgerId,
        dimension: ImportMappingDimension,
        semanticKey: String,
    ): ImportMappingRecord? =
        database.ledgerQueries
            .selectImportMappingForSemanticKey(ledgerId.value, dimension.storageValue, semanticKey)
            .executeAsOneOrNull()
            ?.let { row ->
                ImportMappingRecord(
                    dimension = dimension,
                    semanticKey = semanticKey,
                    accountId = row.account_id?.let(::AccountId),
                    categoryId = row.category_id?.let(::CategoryId),
                    updatedAt = row.updated_at,
                )
            }

    override fun recordMapping(
        ledgerId: LedgerId,
        record: ImportMappingRecord,
    ): ImportMappingWriteResult {
        if (!mappingTargetValid(record)) return ImportMappingWriteResult.InvalidTarget
        return database.transactionWithResult {
            upsertMapping(ledgerId, record)
            ImportMappingWriteResult.Recorded
        }
    }

    /**
     * One transaction for the whole explicit remember click. Every target is validated and the
     * `(dimension, semantic_key)` identities are checked for duplicates BEFORE the transaction, so
     * an invalid or repeated entry leaves every existing mapping untouched. A throw inside the
     * single transaction rolls the whole batch back; neither family can land alone.
     */
    override fun recordMappings(
        ledgerId: LedgerId,
        records: List<ImportMappingRecord>,
    ): ImportMappingWriteResult {
        if (records.isEmpty()) return ImportMappingWriteResult.InvalidTarget
        if (records.any { !mappingTargetValid(it) }) return ImportMappingWriteResult.InvalidTarget
        val identities = records.map { it.dimension to it.semanticKey }
        if (identities.size != identities.toSet().size) return ImportMappingWriteResult.InvalidTarget
        return database.transactionWithResult {
            records.forEach { record -> upsertMapping(ledgerId, record) }
            ImportMappingWriteResult.Recorded
        }
    }

    private fun upsertMapping(
        ledgerId: LedgerId,
        record: ImportMappingRecord,
    ) {
        database.ledgerQueries.updateImportMappingForSemanticKey(
            account_id = record.accountId?.value,
            category_id = record.categoryId?.value,
            updated_at = record.updatedAt,
            ledger_id = ledgerId.value,
            dimension = record.dimension.storageValue,
            semantic_key = record.semanticKey,
        )
        if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) {
            database.ledgerQueries.insertImportMappingForSemanticKey(
                ledger_id = ledgerId.value,
                dimension = record.dimension.storageValue,
                semantic_key = record.semanticKey,
                account_id = record.accountId?.value,
                category_id = record.categoryId?.value,
                updated_at = record.updatedAt,
            )
        }
    }

    private fun mappingTargetValid(record: ImportMappingRecord): Boolean =
        when (record.dimension) {
            ImportMappingDimension.FUNDING_ACCOUNT -> record.accountId != null && record.categoryId == null
            ImportMappingDimension.EXPENSE_CATEGORY,
            ImportMappingDimension.INCOME_CATEGORY,
            -> record.categoryId != null && record.accountId == null
        }
}
