package com.unifiedledger.data

import com.unifiedledger.application.QuickEntryExecutionMode
import com.unifiedledger.application.QuickEntryKind
import com.unifiedledger.application.QuickEntryOneTapIntent
import com.unifiedledger.application.QuickEntryOneTapIntentState
import com.unifiedledger.application.QuickEntryOneTapReceiptLookup
import com.unifiedledger.application.QuickEntryOneTapReserveResult
import com.unifiedledger.application.QuickEntryTemplate
import com.unifiedledger.application.QuickEntryTemplateDraft
import com.unifiedledger.application.QuickEntryTemplateIssue
import com.unifiedledger.application.QuickEntryTemplatePort
import com.unifiedledger.application.QuickEntryTemplateSaveResult
import com.unifiedledger.application.QuickEntryTemplateValidation
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.normalizedForStorage
import com.unifiedledger.application.quickEntryOneTapExecutionIssues
import com.unifiedledger.application.validateQuickEntryTemplateDraft
import com.unifiedledger.application.validateQuickEntryTemplateUpdateDraft
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.Category
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import kotlin.time.Instant

class SqlDelightQuickEntryTemplateAdapter(
    private val database: LedgerDatabase,
) : QuickEntryTemplatePort {
    override fun listTemplates(ledgerId: LedgerId): List<QuickEntryTemplate> =
        database.ledgerQueries
            .selectQuickEntryTemplates(ledgerId.value, ::mapQuickEntryTemplate)
            .executeAsList()

    override fun findTemplate(
        ledgerId: LedgerId,
        templateId: String,
    ): QuickEntryTemplate? =
        database.ledgerQueries
            .selectQuickEntryTemplate(ledgerId.value, templateId, ::mapQuickEntryTemplate)
            .executeAsOneOrNull()

    override fun createTemplate(
        ledgerId: LedgerId,
        draft: QuickEntryTemplateDraft,
        templateId: String,
        now: Instant,
    ): QuickEntryTemplateSaveResult =
        database.transactionWithResult {
            val normalized = draft.normalizedForStorage()
            val catalog =
                loadCatalog(ledgerId)
                    ?: return@transactionWithResult QuickEntryTemplateSaveResult.Rejected(
                        listOf(QuickEntryTemplateIssue.CATALOG_UNAVAILABLE),
                    )
            when (val validation = validateQuickEntryTemplateDraft(ledgerId, normalized, catalog)) {
                is QuickEntryTemplateValidation.Invalid ->
                    return@transactionWithResult QuickEntryTemplateSaveResult.Rejected(validation.issues)
                QuickEntryTemplateValidation.Valid -> Unit
            }
            val existing =
                database.ledgerQueries
                    .selectQuickEntryTemplate(ledgerId.value, templateId, ::mapQuickEntryTemplate)
                    .executeAsOneOrNull()
            if (existing != null) return@transactionWithResult QuickEntryTemplateSaveResult.RevisionConflict
            val timestamp = now.toString()
            database.ledgerQueries.insertQuickEntryTemplate(
                ledgerId.value,
                templateId,
                normalized.name,
                normalized.entryKind.name,
                normalized.accountId?.value,
                normalized.toAccountId?.value,
                normalized.categoryId?.value,
                normalized.amountMinor,
                normalized.currencyCode,
                normalized.note,
                normalized.executionMode.name,
                if (normalized.oneTapAuthorized) 1L else 0L,
                if (normalized.enabled) 1L else 0L,
                normalized.sortOrder,
                1L,
                timestamp,
                timestamp,
            )
            val saved =
                database.ledgerQueries
                    .selectQuickEntryTemplate(ledgerId.value, templateId, ::mapQuickEntryTemplate)
                    .executeAsOneOrNull()
            checkNotNull(saved)
            QuickEntryTemplateSaveResult.Saved(saved)
        }

    override fun updateTemplate(
        ledgerId: LedgerId,
        templateId: String,
        draft: QuickEntryTemplateDraft,
        expectedRevision: Long,
        now: Instant,
    ): QuickEntryTemplateSaveResult =
        database.transactionWithResult {
            val existing =
                database.ledgerQueries
                    .selectQuickEntryTemplate(ledgerId.value, templateId, ::mapQuickEntryTemplate)
                    .executeAsOneOrNull()
                    ?: return@transactionWithResult QuickEntryTemplateSaveResult.NotFound
            if (existing.revision != expectedRevision) {
                return@transactionWithResult QuickEntryTemplateSaveResult.RevisionConflict
            }
            val normalized = draft.normalizedForStorage()
            val catalog =
                loadCatalog(ledgerId)
                    ?: return@transactionWithResult QuickEntryTemplateSaveResult.Rejected(
                        listOf(QuickEntryTemplateIssue.CATALOG_UNAVAILABLE),
                    )
            when (val validation = validateQuickEntryTemplateUpdateDraft(ledgerId, existing, normalized, catalog)) {
                is QuickEntryTemplateValidation.Invalid ->
                    return@transactionWithResult QuickEntryTemplateSaveResult.Rejected(validation.issues)
                QuickEntryTemplateValidation.Valid -> Unit
            }
            database.ledgerQueries.updateQuickEntryTemplate(
                normalized.name,
                normalized.entryKind.name,
                normalized.accountId?.value,
                normalized.toAccountId?.value,
                normalized.categoryId?.value,
                normalized.amountMinor,
                normalized.currencyCode,
                normalized.note,
                normalized.executionMode.name,
                if (normalized.oneTapAuthorized) 1L else 0L,
                if (normalized.enabled) 1L else 0L,
                normalized.sortOrder,
                now.toString(),
                ledgerId.value,
                templateId,
                expectedRevision,
            )
            val saved =
                database.ledgerQueries
                    .selectQuickEntryTemplate(ledgerId.value, templateId, ::mapQuickEntryTemplate)
                    .executeAsOneOrNull()
            checkNotNull(saved)
            QuickEntryTemplateSaveResult.Saved(saved)
        }

    override fun deleteTemplate(
        ledgerId: LedgerId,
        templateId: String,
    ): Boolean =
        database.transactionWithResult {
            database.ledgerQueries.deleteQuickEntryTemplate(ledgerId.value, templateId).value > 0L
        }

    override fun listUnresolvedOneTapIntents(ledgerId: LedgerId): List<QuickEntryOneTapIntent> =
        database.ledgerQueries
            .selectUnresolvedQuickEntryOneTapIntents(ledgerId.value, ::mapQuickEntryOneTapIntent)
            .executeAsList()

    override fun findOneTapIntent(
        ledgerId: LedgerId,
        intentId: String,
    ): QuickEntryOneTapIntent? =
        database.ledgerQueries
            .selectQuickEntryOneTapIntent(ledgerId.value, intentId, ::mapQuickEntryOneTapIntent)
            .executeAsOneOrNull()

    override fun findOneTapIntentByRequest(
        ledgerId: LedgerId,
        requestId: RequestId,
    ): QuickEntryOneTapIntent? =
        database.ledgerQueries
            .selectQuickEntryOneTapIntentByRequest(ledgerId.value, requestId.value, ::mapQuickEntryOneTapIntent)
            .executeAsOneOrNull()

    override fun findOneTapIntentReceiptLookup(
        ledgerId: LedgerId,
        requestId: RequestId,
        entryKind: QuickEntryKind,
    ): QuickEntryOneTapReceiptLookup =
        database.transactionWithResult {
            val matching =
                database.ledgerQueries
                    .selectQuickEntryOneTapMatchingReceiptByRequest(
                        ledger_id = ledgerId.value,
                        request_id = requestId.value,
                        entry_kind = entryKind.name,
                    ).executeAsOneOrNull()
            if (matching != null) {
                return@transactionWithResult QuickEntryOneTapReceiptLookup.Matching(TransactionId(matching))
            }
            val any =
                database.ledgerQueries
                    .selectQuickEntryOneTapAnyReceiptByRequest(
                        ledger_id = ledgerId.value,
                        request_id = requestId.value,
                        entry_kind = entryKind.name,
                    ).executeAsOneOrNull()
            if (any != null) {
                QuickEntryOneTapReceiptLookup.Conflict
            } else {
                QuickEntryOneTapReceiptLookup.Absent
            }
        }

    override fun findOneTapIntentReceiptTransactionId(
        ledgerId: LedgerId,
        requestId: RequestId,
        entryKind: QuickEntryKind,
    ): TransactionId? =
        database.ledgerQueries
            .selectQuickEntryOneTapMatchingReceiptByRequest(
                ledger_id = ledgerId.value,
                request_id = requestId.value,
                entry_kind = entryKind.name,
            ).executeAsOneOrNull()
            ?.let(::TransactionId)

    override fun findUnresolvedOneTapIntentForTemplate(
        ledgerId: LedgerId,
        templateId: String,
    ): QuickEntryOneTapIntent? =
        database.ledgerQueries
            .selectUnresolvedQuickEntryOneTapIntentForTemplate(
                ledgerId.value,
                templateId,
                ::mapQuickEntryOneTapIntent,
            ).executeAsOneOrNull()

    override fun reserveOneTapIntent(
        intent: QuickEntryOneTapIntent,
        expectedTemplateRevision: Long,
    ): QuickEntryOneTapReserveResult =
        try {
            database.transactionWithResult {
                val existingByRequest =
                    database.ledgerQueries
                        .selectQuickEntryOneTapIntentByRequest(
                            intent.ledgerId.value,
                            intent.requestId.value,
                            ::mapQuickEntryOneTapIntent,
                        ).executeAsOneOrNull()
                if (existingByRequest != null) {
                    return@transactionWithResult if (sameIntentSnapshot(existingByRequest, intent)) {
                        QuickEntryOneTapReserveResult.Replayed(existingByRequest)
                    } else {
                        QuickEntryOneTapReserveResult.Conflict(existingByRequest)
                    }
                }
                val existingById =
                    database.ledgerQueries
                        .selectQuickEntryOneTapIntent(
                            intent.ledgerId.value,
                            intent.intentId,
                            ::mapQuickEntryOneTapIntent,
                        ).executeAsOneOrNull()
                if (existingById != null) {
                    return@transactionWithResult if (sameIntentSnapshot(existingById, intent)) {
                        QuickEntryOneTapReserveResult.Replayed(existingById)
                    } else {
                        QuickEntryOneTapReserveResult.Conflict(existingById)
                    }
                }
                val unresolved =
                    database.ledgerQueries
                        .selectUnresolvedQuickEntryOneTapIntentForTemplate(
                            intent.ledgerId.value,
                            intent.templateId,
                            ::mapQuickEntryOneTapIntent,
                        ).executeAsOneOrNull()
                if (unresolved != null) {
                    return@transactionWithResult QuickEntryOneTapReserveResult.BlockedByUnresolvedIntent(unresolved)
                }
                val catalog =
                    loadCatalog(intent.ledgerId)
                        ?: return@transactionWithResult QuickEntryOneTapReserveResult.Rejected(
                            listOf(QuickEntryTemplateIssue.CATALOG_UNAVAILABLE),
                        )
                val draft =
                    QuickEntryTemplateDraft(
                        name = "one-tap-intent",
                        entryKind = intent.entryKind,
                        accountId = intent.accountId,
                        categoryId = intent.categoryId,
                        amountMinor = intent.amountMinor,
                        currencyCode = intent.currencyCode,
                        note = intent.note,
                        executionMode = QuickEntryExecutionMode.ONE_TAP,
                        oneTapAuthorized = true,
                    )
                when (val validation = validateQuickEntryTemplateDraft(intent.ledgerId, draft, catalog)) {
                    is QuickEntryTemplateValidation.Invalid ->
                        return@transactionWithResult QuickEntryOneTapReserveResult.Rejected(validation.issues)
                    QuickEntryTemplateValidation.Valid -> Unit
                }
                val template =
                    database.ledgerQueries
                        .selectQuickEntryTemplate(
                            intent.ledgerId.value,
                            intent.templateId,
                            ::mapQuickEntryTemplate,
                        ).executeAsOneOrNull()
                        ?: return@transactionWithResult QuickEntryOneTapReserveResult.Rejected(
                            listOf(QuickEntryTemplateIssue.TEMPLATE_NOT_FOUND),
                        )
                if (template.revision != expectedTemplateRevision) {
                    return@transactionWithResult QuickEntryOneTapReserveResult.Rejected(
                        listOf(QuickEntryTemplateIssue.TEMPLATE_CHANGED),
                    )
                }
                val payloadMatches =
                    template.entryKind == intent.entryKind &&
                        template.accountId == intent.accountId &&
                        template.categoryId == intent.categoryId &&
                        template.amountMinor == intent.amountMinor &&
                        template.currencyCode == intent.currencyCode &&
                        template.note == intent.note
                if (!payloadMatches) {
                    return@transactionWithResult QuickEntryOneTapReserveResult.Rejected(
                        listOf(QuickEntryTemplateIssue.TEMPLATE_CHANGED),
                    )
                }
                val executionIssues = quickEntryOneTapExecutionIssues(intent.ledgerId, template, catalog)
                if (executionIssues.isNotEmpty()) {
                    return@transactionWithResult QuickEntryOneTapReserveResult.Rejected(executionIssues)
                }
                database.ledgerQueries.insertQuickEntryOneTapIntent(
                    intent.ledgerId.value,
                    intent.intentId,
                    intent.templateId,
                    intent.requestId.value,
                    intent.entryKind.name,
                    intent.accountId.value,
                    intent.categoryId.value,
                    intent.amountMinor,
                    intent.currencyCode,
                    intent.note,
                    intent.occurredAt.toString(),
                    intent.state.name,
                    intent.resultingTransactionId?.value,
                    intent.createdAt.toString(),
                    intent.updatedAt.toString(),
                )
                val inserted =
                    database.ledgerQueries
                        .selectQuickEntryOneTapIntent(
                            intent.ledgerId.value,
                            intent.intentId,
                            ::mapQuickEntryOneTapIntent,
                        ).executeAsOneOrNull()
                QuickEntryOneTapReserveResult.Reserved(checkNotNull(inserted))
            }
        } catch (failure: Exception) {
            val raced =
                database.ledgerQueries
                    .selectUnresolvedQuickEntryOneTapIntentForTemplate(
                        intent.ledgerId.value,
                        intent.templateId,
                        ::mapQuickEntryOneTapIntent,
                    ).executeAsOneOrNull()
            if (raced != null) {
                QuickEntryOneTapReserveResult.BlockedByUnresolvedIntent(raced)
            } else {
                throw failure
            }
        }

    override fun updateOneTapIntentState(
        ledgerId: LedgerId,
        intentId: String,
        state: QuickEntryOneTapIntentState,
        resultingTransactionId: TransactionId?,
        updatedAt: Instant,
    ): QuickEntryOneTapIntent? =
        database.transactionWithResult {
            val persisted =
                database.ledgerQueries
                    .selectQuickEntryOneTapIntent(ledgerId.value, intentId, ::mapQuickEntryOneTapIntent)
                    .executeAsOneOrNull()
                    ?: return@transactionWithResult null
            if (!persisted.isUnresolved) return@transactionWithResult persisted
            updateOneTapIntentStateGuarded(
                ledgerId = ledgerId,
                expected = persisted,
                expectedState = persisted.state,
                state = state,
                resultingTransactionId = resultingTransactionId,
                updatedAt = updatedAt,
            )
        }

    override fun <T> runOneTapTransaction(block: () -> T): T = database.transactionWithResult { block() }

    override fun claimOneTapIntentForDispatch(
        ledgerId: LedgerId,
        intent: QuickEntryOneTapIntent,
        expectedState: QuickEntryOneTapIntentState,
        claimedAt: Instant,
    ): Boolean =
        database.transactionWithResult {
            val claimToken =
                if (claimedAt == intent.updatedAt) {
                    Instant.fromEpochMilliseconds(intent.updatedAt.toEpochMilliseconds() + 1L)
                } else {
                    claimedAt
                }
            database.ledgerQueries.claimQuickEntryOneTapIntentDispatch(
                claimed_at = claimToken.toString(),
                ledger_id = ledgerId.value,
                intent_id = intent.intentId,
                template_id = intent.templateId,
                request_id = intent.requestId.value,
                entry_kind = intent.entryKind.name,
                account_id = intent.accountId.value,
                category_id = intent.categoryId.value,
                amount_minor = intent.amountMinor,
                currency_code = intent.currencyCode,
                note = intent.note,
                occurred_at = intent.occurredAt.toString(),
                created_at = intent.createdAt.toString(),
                expected_state = expectedState.name,
                expected_updated_at = intent.updatedAt.toString(),
            )
            database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() == 1L
        }

    override fun updateOneTapIntentStateGuarded(
        ledgerId: LedgerId,
        expected: QuickEntryOneTapIntent,
        expectedState: QuickEntryOneTapIntentState,
        state: QuickEntryOneTapIntentState,
        resultingTransactionId: TransactionId?,
        updatedAt: Instant,
    ): QuickEntryOneTapIntent? =
        database.transactionWithResult {
            database.ledgerQueries.updateQuickEntryOneTapIntentGuarded(
                next_state = state.name,
                resulting_transaction_id = resultingTransactionId?.value,
                updated_at = updatedAt.toString(),
                ledger_id = ledgerId.value,
                intent_id = expected.intentId,
                template_id = expected.templateId,
                request_id = expected.requestId.value,
                entry_kind = expected.entryKind.name,
                account_id = expected.accountId.value,
                category_id = expected.categoryId.value,
                amount_minor = expected.amountMinor,
                currency_code = expected.currencyCode,
                note = expected.note,
                occurred_at = expected.occurredAt.toString(),
                created_at = expected.createdAt.toString(),
                expected_state = expectedState.name,
            )
            val changed = database.ledgerQueries.lastStatementChangedRowCount().executeAsOne()
            if (changed == 0L && state == QuickEntryOneTapIntentState.COMMITTED && resultingTransactionId != null) {
                database.ledgerQueries.repairQuickEntryOneTapIntentCommitted(
                    resulting_transaction_id = resultingTransactionId.value,
                    updated_at = updatedAt.toString(),
                    ledger_id = ledgerId.value,
                    intent_id = expected.intentId,
                    template_id = expected.templateId,
                    request_id = expected.requestId.value,
                    entry_kind = expected.entryKind.name,
                    account_id = expected.accountId.value,
                    category_id = expected.categoryId.value,
                    amount_minor = expected.amountMinor,
                    currency_code = expected.currencyCode,
                    note = expected.note,
                    occurred_at = expected.occurredAt.toString(),
                    created_at = expected.createdAt.toString(),
                )
            }
            database.ledgerQueries
                .selectQuickEntryOneTapIntent(ledgerId.value, expected.intentId, ::mapQuickEntryOneTapIntent)
                .executeAsOneOrNull()
        }

    private fun loadCatalog(ledgerId: LedgerId): LedgerCatalog? {
        val ledger = ledgerId.value
        val accounts =
            database.ledgerQueries
                .selectCatalogAccounts(ledger) {
                    accountId,
                    name,
                    kind,
                    currencyCode,
                    currencyPrecision,
                    ownedByUser,
                    realAccount,
                    systemRole,
                    _,
                    active,
                    ->
                    Account(
                        id = AccountId(accountId),
                        ledgerId = ledgerId,
                        kind = AccountKind.valueOf(kind),
                        currency = CurrencyUnit(currencyCode, currencyPrecision.toInt()),
                        ownedByUser = ownedByUser == 1L,
                        realAccount = realAccount == 1L,
                        systemRole = systemRole,
                        name = name,
                        active = active == 1L,
                    )
                }.executeAsList()
        val categories =
            database.ledgerQueries
                .selectCatalogCategories(ledger) { categoryId, kind, parentId, postingAccountId, active ->
                    Category(
                        id = CategoryId(categoryId),
                        ledgerId = ledgerId,
                        parentId = parentId?.let(::CategoryId),
                        postingAccountId = postingAccountId?.let(::AccountId),
                        active = active == 1L,
                        kind = CategoryKind.valueOf(kind),
                        name = "",
                    )
                }.executeAsList()
        return when (val result = LedgerCatalog.create(accounts = accounts, categories = categories)) {
            is DomainResult.Success -> result.value
            is DomainResult.Failure -> null
        }
    }

    private fun sameIntentSnapshot(
        existing: QuickEntryOneTapIntent,
        incoming: QuickEntryOneTapIntent,
    ): Boolean =
        existing.ledgerId == incoming.ledgerId &&
            existing.intentId == incoming.intentId &&
            existing.templateId == incoming.templateId &&
            existing.requestId == incoming.requestId &&
            existing.entryKind == incoming.entryKind &&
            existing.accountId == incoming.accountId &&
            existing.categoryId == incoming.categoryId &&
            existing.amountMinor == incoming.amountMinor &&
            existing.currencyCode == incoming.currencyCode &&
            existing.note == incoming.note &&
            existing.occurredAt == incoming.occurredAt &&
            existing.createdAt == incoming.createdAt

    private fun mapQuickEntryTemplate(
        ledgerId: String,
        templateId: String,
        name: String,
        entryKind: String,
        accountId: String?,
        toAccountId: String?,
        categoryId: String?,
        amountMinor: Long?,
        currencyCode: String?,
        note: String?,
        executionMode: String,
        oneTapAuthorized: Long,
        enabled: Long,
        sortOrder: Long,
        revision: Long,
        createdAt: String,
        updatedAt: String,
    ): QuickEntryTemplate =
        QuickEntryTemplate(
            ledgerId = LedgerId(ledgerId),
            templateId = templateId,
            name = name,
            entryKind = QuickEntryKind.valueOf(entryKind),
            accountId = accountId?.let(::AccountId),
            toAccountId = toAccountId?.let(::AccountId),
            categoryId = categoryId?.let(::CategoryId),
            amountMinor = amountMinor,
            currencyCode = currencyCode,
            note = note,
            executionMode = QuickEntryExecutionMode.valueOf(executionMode),
            oneTapAuthorized = oneTapAuthorized == 1L,
            enabled = enabled == 1L,
            sortOrder = sortOrder,
            revision = revision,
            createdAt = Instant.parse(createdAt),
            updatedAt = Instant.parse(updatedAt),
        )

    private fun mapQuickEntryOneTapIntent(
        ledgerId: String,
        intentId: String,
        templateId: String,
        requestId: String,
        entryKind: String,
        accountId: String,
        categoryId: String,
        amountMinor: Long,
        currencyCode: String,
        note: String?,
        occurredAt: String,
        state: String,
        resultingTransactionId: String?,
        createdAt: String,
        updatedAt: String,
    ): QuickEntryOneTapIntent =
        QuickEntryOneTapIntent(
            ledgerId = LedgerId(ledgerId),
            intentId = intentId,
            templateId = templateId,
            requestId = RequestId(requestId),
            entryKind = QuickEntryKind.valueOf(entryKind),
            accountId = AccountId(accountId),
            categoryId = CategoryId(categoryId),
            amountMinor = amountMinor,
            currencyCode = currencyCode,
            note = note,
            occurredAt = Instant.parse(occurredAt),
            state = QuickEntryOneTapIntentState.valueOf(state),
            resultingTransactionId = resultingTransactionId?.let(::TransactionId),
            createdAt = Instant.parse(createdAt),
            updatedAt = Instant.parse(updatedAt),
        )
}
