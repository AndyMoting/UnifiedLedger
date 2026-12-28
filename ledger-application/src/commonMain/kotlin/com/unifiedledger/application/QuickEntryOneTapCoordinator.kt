package com.unifiedledger.application

import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.TransactionId

class QuickEntryOneTapCoordinator(
    private val templates: QuickEntryTemplatePort,
    private val confirmedExpense: ExecuteConfirmedManualExpense,
    private val confirmedIncome: ExecuteConfirmedManualIncome,
    private val resolveExpense: ResolveManualExpenseCommitStatus,
    private val resolveIncome: ResolveManualIncomeCommitStatus,
    private val clock: LedgerClock,
    private val nextIntentId: () -> String,
    private val nextRequestId: () -> RequestId,
) {
    fun execute(
        ledgerId: LedgerId,
        template: QuickEntryTemplate,
        catalog: LedgerCatalog,
        expectedTemplateRevision: Long = template.revision,
    ): QuickEntryOneTapOutcome {
        if (template.ledgerId != ledgerId) {
            return QuickEntryOneTapOutcome.Failed("模板不属于当前账本")
        }
        if (template.revision != expectedTemplateRevision) {
            return QuickEntryOneTapOutcome.NeedsEdit(listOf(QuickEntryTemplateIssue.TEMPLATE_CHANGED))
        }
        val issues = quickEntryOneTapExecutionIssues(ledgerId, template, catalog)
        if (issues.isNotEmpty()) return QuickEntryOneTapOutcome.NeedsEdit(issues)
        val accountId =
            template.accountId
                ?: return QuickEntryOneTapOutcome.NeedsEdit(listOf(QuickEntryTemplateIssue.ACCOUNT_REQUIRED))
        val categoryId =
            template.categoryId
                ?: return QuickEntryOneTapOutcome.NeedsEdit(listOf(QuickEntryTemplateIssue.CATEGORY_REQUIRED))
        val amountMinor =
            template.amountMinor
                ?: return QuickEntryOneTapOutcome.NeedsEdit(listOf(QuickEntryTemplateIssue.AMOUNT_REQUIRED))
        val currencyCode =
            template.currencyCode
                ?: return QuickEntryOneTapOutcome.NeedsEdit(listOf(QuickEntryTemplateIssue.CURRENCY_REQUIRED))
        if (intentCurrency(ledgerId, accountId, currencyCode, catalog) == null) {
            return QuickEntryOneTapOutcome.NeedsEdit(listOf(QuickEntryTemplateIssue.ACCOUNT_UNAVAILABLE))
        }
        val existing =
            try {
                templates.findUnresolvedOneTapIntentForTemplate(ledgerId, template.templateId)
            } catch (failure: Exception) {
                return QuickEntryOneTapOutcome.Failed("暂时无法开始一键记账，请稍后再试")
            }
        if (existing != null) return QuickEntryOneTapOutcome.BlockedByUnresolvedIntent(existing)

        val now = clock.now()
        val intent =
            QuickEntryOneTapIntent(
                ledgerId = ledgerId,
                intentId = nextIntentId(),
                templateId = template.templateId,
                requestId = nextRequestId(),
                entryKind = template.entryKind,
                accountId = accountId,
                categoryId = categoryId,
                amountMinor = amountMinor,
                currencyCode = currencyCode,
                note = template.note,
                occurredAt = now,
                state = QuickEntryOneTapIntentState.PENDING_DISPATCH,
                resultingTransactionId = null,
                createdAt = now,
                updatedAt = now,
            )
        val reserved =
            try {
                templates.reserveOneTapIntent(intent, expectedTemplateRevision)
            } catch (failure: Exception) {
                return QuickEntryOneTapOutcome.Failed("暂时无法开始一键记账，请稍后再试")
            }
        val durable =
            when (reserved) {
                is QuickEntryOneTapReserveResult.Reserved -> reserved.intent
                is QuickEntryOneTapReserveResult.Replayed -> {
                    val replay = reserved.intent
                    return when (replay.state) {
                        QuickEntryOneTapIntentState.COMMITTED -> QuickEntryOneTapOutcome.Committed(replay)
                        QuickEntryOneTapIntentState.FAILED_DEFINITE ->
                            QuickEntryOneTapOutcome.FailedDefinite(replay)
                        else -> QuickEntryOneTapOutcome.BlockedByUnresolvedIntent(replay)
                    }
                }
                is QuickEntryOneTapReserveResult.Conflict ->
                    return QuickEntryOneTapOutcome.Failed("这次一键记账的请求标识发生冲突，请稍后再试")
                is QuickEntryOneTapReserveResult.BlockedByUnresolvedIntent ->
                    return QuickEntryOneTapOutcome.BlockedByUnresolvedIntent(reserved.intent)
                is QuickEntryOneTapReserveResult.Rejected ->
                    return QuickEntryOneTapOutcome.NeedsEdit(reserved.issues)
            }
        return dispatch(durable, catalog)
    }

    fun recheck(
        ledgerId: LedgerId,
        intent: QuickEntryOneTapIntent,
        catalog: LedgerCatalog,
    ): QuickEntryOneTapRecheckOutcome {
        if (intent.state == QuickEntryOneTapIntentState.COMMITTED) {
            return QuickEntryOneTapRecheckOutcome.Committed(intent)
        }
        if (intent.state == QuickEntryOneTapIntentState.FAILED_DEFINITE) {
            return QuickEntryOneTapRecheckOutcome.FailedDefinite(intent)
        }
        if (intent.ledgerId != ledgerId || !intent.isUnresolved) {
            return QuickEntryOneTapRecheckOutcome.Unresolved(intent)
        }
        val currency =
            intentCurrency(ledgerId, intent.accountId, intent.currencyCode, catalog)
                ?: return QuickEntryOneTapRecheckOutcome.Unavailable(intent)
        return when (intent.entryKind) {
            QuickEntryKind.EXPENSE ->
                when (val resolution = resolveExpense.resolve(ledgerId, intent.requestId, expenseSnapshot(intent, currency))) {
                    is ManualExpenseCommitResolution.MatchingReceipt ->
                        markCommittedFromRecheck(intent, resolution.receipt.transactionId)
                    ManualExpenseCommitResolution.SnapshotConflict ->
                        QuickEntryOneTapRecheckOutcome.SnapshotConflict(intent)
                    ManualExpenseCommitResolution.Absent ->
                        QuickEntryOneTapRecheckOutcome.Unresolved(intent)
                    ManualExpenseCommitResolution.Unavailable ->
                        QuickEntryOneTapRecheckOutcome.Unavailable(intent)
                }
            QuickEntryKind.INCOME ->
                when (val resolution = resolveIncome.resolve(ledgerId, intent.requestId, incomeSnapshot(intent, currency))) {
                    is ManualIncomeCommitResolution.MatchingReceipt ->
                        markCommittedFromRecheck(intent, resolution.receipt.transactionId)
                    ManualIncomeCommitResolution.SnapshotConflict ->
                        QuickEntryOneTapRecheckOutcome.SnapshotConflict(intent)
                    ManualIncomeCommitResolution.Absent ->
                        QuickEntryOneTapRecheckOutcome.Unresolved(intent)
                    ManualIncomeCommitResolution.Unavailable ->
                        QuickEntryOneTapRecheckOutcome.Unavailable(intent)
                }
            else -> QuickEntryOneTapRecheckOutcome.Unresolved(intent)
        }
    }

    /**
     * Explicit, user-triggered recovery for a [QuickEntryOneTapIntentState.PENDING_DISPATCH] row
     * stranded between reservation and dispatch. It first re-checks for a receipt; only when that
     * check is still unresolved and a fresh read says the persisted row is still
     * PENDING_DISPATCH does it resume the existing claim-first request with the exact persisted
     * request id and frozen payload. It never mints a new id and never treats a missing receipt
     * as proof of rollback.
     */
    fun recoverPending(
        ledgerId: LedgerId,
        intent: QuickEntryOneTapIntent,
        catalog: LedgerCatalog,
    ): QuickEntryOneTapOutcome {
        if (intent.ledgerId != ledgerId) {
            return QuickEntryOneTapOutcome.Failed("这条一键记账不属于当前账本")
        }
        if (intent.state != QuickEntryOneTapIntentState.PENDING_DISPATCH) {
            return when (intent.state) {
                QuickEntryOneTapIntentState.COMMITTED -> QuickEntryOneTapOutcome.Committed(intent)
                QuickEntryOneTapIntentState.FAILED_DEFINITE ->
                    QuickEntryOneTapOutcome.FailedDefinite(intent)
                else -> QuickEntryOneTapOutcome.UnknownCommit(intent)
            }
        }
        when (val checked = recheck(ledgerId, intent, catalog)) {
            is QuickEntryOneTapRecheckOutcome.Committed -> return QuickEntryOneTapOutcome.Committed(checked.intent)
            is QuickEntryOneTapRecheckOutcome.SnapshotConflict ->
                return QuickEntryOneTapOutcome.Failed("记录与冻结内容不一致，请核对账户明细")
            is QuickEntryOneTapRecheckOutcome.Unavailable ->
                return QuickEntryOneTapOutcome.Failed("暂时无法核查，请稍后再试")
            is QuickEntryOneTapRecheckOutcome.FailedDefinite ->
                return QuickEntryOneTapOutcome.FailedDefinite(checked.intent)
            is QuickEntryOneTapRecheckOutcome.Unresolved -> Unit
        }
        val persisted =
            try {
                templates.findOneTapIntent(ledgerId, intent.intentId)
            } catch (failure: Exception) {
                return QuickEntryOneTapOutcome.Failed("暂时无法核对，请稍后再试")
            } ?: return QuickEntryOneTapOutcome.Failed("这条一键记账记录已不存在")
        if (persisted.state != QuickEntryOneTapIntentState.PENDING_DISPATCH) {
            return when (persisted.state) {
                QuickEntryOneTapIntentState.COMMITTED -> QuickEntryOneTapOutcome.Committed(persisted)
                QuickEntryOneTapIntentState.FAILED_DEFINITE ->
                    QuickEntryOneTapOutcome.FailedDefinite(persisted)
                else -> QuickEntryOneTapOutcome.UnknownCommit(persisted)
            }
        }
        val admissionIssues =
            quickEntryOneTapAdmissionIssues(
                ledgerId = ledgerId,
                draft =
                    QuickEntryTemplateDraft(
                        name = "one-tap-intent",
                        entryKind = persisted.entryKind,
                        accountId = persisted.accountId,
                        categoryId = persisted.categoryId,
                        amountMinor = persisted.amountMinor,
                        currencyCode = persisted.currencyCode,
                        note = persisted.note,
                        executionMode = QuickEntryExecutionMode.ONE_TAP,
                        oneTapAuthorized = true,
                    ),
                catalog = catalog,
            )
        if (admissionIssues.isNotEmpty()) return QuickEntryOneTapOutcome.NeedsEdit(admissionIssues)
        return dispatch(persisted, catalog)
    }

    private fun dispatch(
        intent: QuickEntryOneTapIntent,
        catalog: LedgerCatalog,
    ): QuickEntryOneTapOutcome {
        val currency =
            intentCurrency(intent.ledgerId, intent.accountId, intent.currencyCode, catalog)
                ?: return markFailedDefinite(intent, QuickEntryOneTapOutcome.Failed("账户币种不可用，请重新保存模板"))
        return try {
            when (intent.entryKind) {
                QuickEntryKind.EXPENSE -> dispatchExpense(intent, currency)
                QuickEntryKind.INCOME -> dispatchIncome(intent, currency)
                else -> markFailedDefinite(intent, QuickEntryOneTapOutcome.Failed("仅普通支出或收入可一键记账"))
            }
        } catch (failure: Exception) {
            markUnknown(intent)
        }
    }

    private fun dispatchExpense(
        intent: QuickEntryOneTapIntent,
        currency: CurrencyUnit,
    ): QuickEntryOneTapOutcome {
        val result =
            confirmedExpense.execute(
                ExplicitlyConfirmedManualExpense(
                    ledgerId = intent.ledgerId,
                    requestId = intent.requestId,
                    amount = Money.ofMinor(intent.amountMinor, currency),
                    categoryId = intent.categoryId,
                    paymentAccountId = intent.accountId,
                    occurredAt = intent.occurredAt,
                    note = intent.note.orEmpty(),
                    tagIds = emptySet(),
                    merchantId = null,
                    createdAt = intent.createdAt,
                    confirmation = ExplicitManualSave,
                ),
            )
        return when (result) {
            is ConfirmedManualExpenseResult.Created -> markCommitted(intent, result.receipt.transactionId)
            is ConfirmedManualExpenseResult.NoChange -> markCommitted(intent, result.receipt.transactionId)
            is ConfirmedManualExpenseResult.Rejected ->
                markFailedDefinite(intent, QuickEntryOneTapOutcome.Rejected(result.violation))
            is ConfirmedManualExpenseResult.RequestIdentityConflict ->
                markFailedDefinite(intent, QuickEntryOneTapOutcome.Failed("请求标识冲突，请重新保存模板"))
        }
    }

    private fun dispatchIncome(
        intent: QuickEntryOneTapIntent,
        currency: CurrencyUnit,
    ): QuickEntryOneTapOutcome {
        val result =
            confirmedIncome.execute(
                ExplicitlyConfirmedManualIncome(
                    ledgerId = intent.ledgerId,
                    requestId = intent.requestId,
                    amount = Money.ofMinor(intent.amountMinor, currency),
                    categoryId = intent.categoryId,
                    receivingAccountId = intent.accountId,
                    occurredAt = intent.occurredAt,
                    note = intent.note.orEmpty(),
                    tagIds = emptySet(),
                    merchantId = null,
                    createdAt = intent.createdAt,
                    confirmation = ExplicitManualSave,
                ),
            )
        return when (result) {
            is ConfirmedManualIncomeResult.Created -> markCommitted(intent, result.receipt.transactionId)
            is ConfirmedManualIncomeResult.NoChange -> markCommitted(intent, result.receipt.transactionId)
            is ConfirmedManualIncomeResult.Rejected ->
                markFailedDefinite(intent, QuickEntryOneTapOutcome.Rejected(result.violation))
            is ConfirmedManualIncomeResult.RequestIdentityConflict ->
                markFailedDefinite(intent, QuickEntryOneTapOutcome.Failed("请求标识冲突，请重新保存模板"))
        }
    }

    private fun markCommitted(
        intent: QuickEntryOneTapIntent,
        transactionId: TransactionId,
    ): QuickEntryOneTapOutcome {
        val updated = updateState(intent, QuickEntryOneTapIntentState.COMMITTED, transactionId)
        return when (updated?.state) {
            QuickEntryOneTapIntentState.COMMITTED -> QuickEntryOneTapOutcome.Committed(updated!!)
            QuickEntryOneTapIntentState.FAILED_DEFINITE ->
                QuickEntryOneTapOutcome.FailedDefinite(updated!!)
            else ->
                QuickEntryOneTapOutcome.UnknownCommit(
                    updated ?: intent.copy(state = QuickEntryOneTapIntentState.UNKNOWN_COMMIT),
                )
        }
    }

    private fun markFailedDefinite(
        intent: QuickEntryOneTapIntent,
        outcome: QuickEntryOneTapOutcome,
    ): QuickEntryOneTapOutcome {
        val updated = updateState(intent, QuickEntryOneTapIntentState.FAILED_DEFINITE, null)
        return if (updated?.state == QuickEntryOneTapIntentState.COMMITTED) {
            QuickEntryOneTapOutcome.Committed(updated!!)
        } else {
            outcome
        }
    }

    private fun markUnknown(intent: QuickEntryOneTapIntent): QuickEntryOneTapOutcome {
        val updated = updateState(intent, QuickEntryOneTapIntentState.UNKNOWN_COMMIT, null)
        return when (updated?.state) {
            QuickEntryOneTapIntentState.COMMITTED -> QuickEntryOneTapOutcome.Committed(updated!!)
            QuickEntryOneTapIntentState.FAILED_DEFINITE ->
                QuickEntryOneTapOutcome.FailedDefinite(updated!!)
            else ->
                QuickEntryOneTapOutcome.UnknownCommit(
                    updated ?: intent.copy(state = QuickEntryOneTapIntentState.UNKNOWN_COMMIT),
                )
        }
    }

    private fun updateState(
        intent: QuickEntryOneTapIntent,
        state: QuickEntryOneTapIntentState,
        resultingTransactionId: TransactionId?,
    ): QuickEntryOneTapIntent? =
        try {
            templates.updateOneTapIntentState(
                ledgerId = intent.ledgerId,
                intentId = intent.intentId,
                state = state,
                resultingTransactionId = resultingTransactionId,
                updatedAt = clock.now(),
            )
        } catch (failure: Exception) {
            null
        }

    private fun markCommittedFromRecheck(
        intent: QuickEntryOneTapIntent,
        transactionId: TransactionId,
    ): QuickEntryOneTapRecheckOutcome {
        val updated = updateState(intent, QuickEntryOneTapIntentState.COMMITTED, transactionId)
        return when (updated?.state) {
            QuickEntryOneTapIntentState.COMMITTED -> QuickEntryOneTapRecheckOutcome.Committed(updated!!)
            QuickEntryOneTapIntentState.FAILED_DEFINITE ->
                QuickEntryOneTapRecheckOutcome.FailedDefinite(updated!!)
            else -> QuickEntryOneTapRecheckOutcome.Unavailable(updated ?: intent)
        }
    }

    private fun expenseSnapshot(
        intent: QuickEntryOneTapIntent,
        currency: CurrencyUnit,
    ): ManualExpenseRequestSnapshot =
        ManualExpenseRequestSnapshot(
            ledgerId = intent.ledgerId,
            amount = Money.ofMinor(intent.amountMinor, currency),
            categoryId = intent.categoryId,
            paymentAccountId = intent.accountId,
            occurredAt = intent.occurredAt,
            note = intent.note.orEmpty(),
            tagIds = emptySet(),
            merchantId = null,
        )

    private fun incomeSnapshot(
        intent: QuickEntryOneTapIntent,
        currency: CurrencyUnit,
    ): ManualIncomeRequestSnapshot =
        ManualIncomeRequestSnapshot(
            ledgerId = intent.ledgerId,
            amount = Money.ofMinor(intent.amountMinor, currency),
            categoryId = intent.categoryId,
            receivingAccountId = intent.accountId,
            occurredAt = intent.occurredAt,
            note = intent.note.orEmpty(),
            tagIds = emptySet(),
            merchantId = null,
        )

    private fun intentCurrency(
        ledgerId: LedgerId,
        accountId: AccountId,
        currencyCode: String,
        catalog: LedgerCatalog,
    ): CurrencyUnit? {
        val account = catalog.accounts.firstOrNull { it.id == accountId && it.ledgerId == ledgerId } ?: return null
        if (account.currency.code != currencyCode) return null
        return account.currency
    }
}
