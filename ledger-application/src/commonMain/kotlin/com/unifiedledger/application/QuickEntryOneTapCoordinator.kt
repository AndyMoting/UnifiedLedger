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
    private enum class DispatchMode {
        AUTO,
        EXPLICIT_RECONFIRM,
    }

    private sealed interface PersistedLookup {
        data class Found(
            val intent: QuickEntryOneTapIntent,
        ) : PersistedLookup

        data object Missing : PersistedLookup

        data object Unavailable : PersistedLookup
    }

    private sealed interface ReceiptCheck {
        data class Committed(
            val transactionId: TransactionId,
        ) : ReceiptCheck

        data object Absent : ReceiptCheck

        data object SnapshotConflict : ReceiptCheck

        data object Unavailable : ReceiptCheck
    }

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
        return dispatch(durable, catalog, DispatchMode.AUTO)
    }

    /**
     * Receipt recheck. The persisted row is reloaded by intent id and the caller-supplied
     * request id and frozen snapshot must match it exactly before any receipt may be associated
     * with the intent or written back. Mismatches are rejected without touching persisted state.
     */
    fun recheck(
        ledgerId: LedgerId,
        intent: QuickEntryOneTapIntent,
        catalog: LedgerCatalog,
    ): QuickEntryOneTapRecheckOutcome {
        if (intent.ledgerId != ledgerId) {
            return QuickEntryOneTapRecheckOutcome.IdentityConflict(intent)
        }
        return when (val lookup = loadPersisted(ledgerId, intent.intentId)) {
            PersistedLookup.Missing -> QuickEntryOneTapRecheckOutcome.IdentityConflict(intent)
            PersistedLookup.Unavailable -> QuickEntryOneTapRecheckOutcome.Unavailable(intent)
            is PersistedLookup.Found -> {
                val persisted = lookup.intent
                if (!sameFrozenIdentity(persisted, intent)) {
                    QuickEntryOneTapRecheckOutcome.IdentityConflict(persisted)
                } else {
                    recheckPersisted(persisted, catalog)
                }
            }
        }
    }

    private fun recheckPersisted(
        intent: QuickEntryOneTapIntent,
        catalog: LedgerCatalog,
    ): QuickEntryOneTapRecheckOutcome {
        if (intent.state == QuickEntryOneTapIntentState.COMMITTED) {
            return QuickEntryOneTapRecheckOutcome.Committed(intent)
        }
        val currency = intentCurrency(intent.ledgerId, intent.accountId, intent.currencyCode, catalog)
        val receipt =
            if (currency == null) {
                when (val probe = probeReceipt(intent)) {
                    is ReceiptCheck.Committed -> probe
                    ReceiptCheck.SnapshotConflict -> ReceiptCheck.SnapshotConflict
                    ReceiptCheck.Absent, ReceiptCheck.Unavailable ->
                        if (intent.state == QuickEntryOneTapIntentState.FAILED_DEFINITE) {
                            return QuickEntryOneTapRecheckOutcome.FailedDefinite(intent)
                        } else {
                            return QuickEntryOneTapRecheckOutcome.Unavailable(intent)
                        }
                }
            } else {
                checkReceipt(intent, currency)
            }
        return when (receipt) {
            is ReceiptCheck.Committed -> {
                if (intent.state == QuickEntryOneTapIntentState.FAILED_DEFINITE) {
                    val repaired = updateStateGuarded(intent, intent.state, QuickEntryOneTapIntentState.COMMITTED, receipt.transactionId)
                    when (repaired?.state) {
                        QuickEntryOneTapIntentState.COMMITTED ->
                            QuickEntryOneTapRecheckOutcome.Committed(repaired)
                        else -> QuickEntryOneTapRecheckOutcome.FailedDefinite(repaired ?: intent)
                    }
                } else {
                    markCommittedFromRecheck(intent, receipt.transactionId)
                }
            }
            ReceiptCheck.SnapshotConflict ->
                if (intent.state == QuickEntryOneTapIntentState.FAILED_DEFINITE) {
                    QuickEntryOneTapRecheckOutcome.FailedDefinite(intent)
                } else {
                    QuickEntryOneTapRecheckOutcome.SnapshotConflict(intent)
                }
            ReceiptCheck.Absent ->
                if (intent.state == QuickEntryOneTapIntentState.FAILED_DEFINITE) {
                    QuickEntryOneTapRecheckOutcome.FailedDefinite(intent)
                } else {
                    QuickEntryOneTapRecheckOutcome.Unresolved(intent)
                }
            ReceiptCheck.Unavailable ->
                if (intent.state == QuickEntryOneTapIntentState.FAILED_DEFINITE) {
                    QuickEntryOneTapRecheckOutcome.FailedDefinite(intent)
                } else {
                    QuickEntryOneTapRecheckOutcome.Unavailable(intent)
                }
        }
    }

    /**
     * Explicit, user-triggered recovery for a [QuickEntryOneTapIntentState.PENDING_DISPATCH] row.
     * Receipt recheck always runs first. A new accounting write is issued only while the persisted
     * template still exists, is enabled and still has one-tap authorization; otherwise the caller
     * gets a revocation/manual-confirmation outcome and must explicitly reconfirm or abandon.
     */
    fun recoverPending(
        ledgerId: LedgerId,
        intent: QuickEntryOneTapIntent,
        catalog: LedgerCatalog,
    ): QuickEntryOneTapOutcome {
        if (intent.ledgerId != ledgerId) {
            return QuickEntryOneTapOutcome.Failed("这条一键记账不属于当前账本")
        }
        return when (val lookup = loadPersisted(ledgerId, intent.intentId)) {
            PersistedLookup.Missing -> QuickEntryOneTapOutcome.Failed("这条一键记账记录已不存在")
            PersistedLookup.Unavailable -> QuickEntryOneTapOutcome.Failed("暂时无法核对，请稍后再试")
            is PersistedLookup.Found -> {
                val persisted = lookup.intent
                if (!sameFrozenIdentity(persisted, intent)) {
                    return QuickEntryOneTapOutcome.IdentityConflict(persisted)
                }
                when (persisted.state) {
                    QuickEntryOneTapIntentState.COMMITTED -> QuickEntryOneTapOutcome.Committed(persisted)
                    QuickEntryOneTapIntentState.FAILED_DEFINITE ->
                        when (val checked = recheckPersisted(persisted, catalog)) {
                            is QuickEntryOneTapRecheckOutcome.Committed ->
                                QuickEntryOneTapOutcome.Committed(checked.intent)
                            else -> QuickEntryOneTapOutcome.FailedDefinite(persisted)
                        }
                    QuickEntryOneTapIntentState.UNKNOWN_COMMIT ->
                        when (val checked = recheckPersisted(persisted, catalog)) {
                            is QuickEntryOneTapRecheckOutcome.Committed ->
                                QuickEntryOneTapOutcome.Committed(checked.intent)
                            is QuickEntryOneTapRecheckOutcome.SnapshotConflict ->
                                QuickEntryOneTapOutcome.Failed("记录与冻结内容不一致，请核对账户明细")
                            else -> QuickEntryOneTapOutcome.UnknownCommit(persisted)
                        }
                    QuickEntryOneTapIntentState.PENDING_DISPATCH ->
                        when (val checked = recheckPersisted(persisted, catalog)) {
                            is QuickEntryOneTapRecheckOutcome.Committed ->
                                QuickEntryOneTapOutcome.Committed(checked.intent)
                            is QuickEntryOneTapRecheckOutcome.SnapshotConflict ->
                                QuickEntryOneTapOutcome.Failed("记录与冻结内容不一致，请核对账户明细")
                            is QuickEntryOneTapRecheckOutcome.Unavailable ->
                                QuickEntryOneTapOutcome.Failed("暂时无法核查，请稍后再试")
                            is QuickEntryOneTapRecheckOutcome.FailedDefinite ->
                                QuickEntryOneTapOutcome.FailedDefinite(checked.intent)
                            is QuickEntryOneTapRecheckOutcome.IdentityConflict ->
                                QuickEntryOneTapOutcome.IdentityConflict(checked.intent)
                            is QuickEntryOneTapRecheckOutcome.Unresolved -> {
                                val template =
                                    try {
                                        templates.findTemplate(ledgerId, persisted.templateId)
                                    } catch (failure: Exception) {
                                        return QuickEntryOneTapOutcome.Failed("暂时无法核对模板，请稍后再试")
                                    }
                                val revocationIssues = oneTapTemplateRevocationIssues(ledgerId, template)
                                if (revocationIssues.isNotEmpty()) {
                                    return QuickEntryOneTapOutcome.NeedsReconfirmation(persisted, revocationIssues)
                                }
                                val admissionIssues =
                                    quickEntryOneTapAdmissionIssues(
                                        ledgerId = ledgerId,
                                        draft = draftFor(persisted),
                                        catalog = catalog,
                                    )
                                if (admissionIssues.isNotEmpty()) return QuickEntryOneTapOutcome.NeedsEdit(admissionIssues)
                                dispatch(persisted, catalog, DispatchMode.AUTO)
                            }
                        }
                }
            }
        }
    }

    /**
     * Explicit user reconfirmation of a frozen pending/unknown intent. It re-checks for a receipt
     * first and only then retries the exact original frozen payload with the original request id.
     * This is the only path that may retry [QuickEntryOneTapIntentState.UNKNOWN_COMMIT]; automatic
     * recheck/recovery never retries it.
     */
    fun reconfirmIntent(
        ledgerId: LedgerId,
        intent: QuickEntryOneTapIntent,
        catalog: LedgerCatalog,
    ): QuickEntryOneTapOutcome {
        if (intent.ledgerId != ledgerId) {
            return QuickEntryOneTapOutcome.Failed("这条一键记账不属于当前账本")
        }
        return dispatch(intent, catalog, DispatchMode.EXPLICIT_RECONFIRM)
    }

    /**
     * Explicit user abandonment of a pending/unknown intent. A snapshot-equivalent real receipt
     * always wins and is settled as COMMITTED first; a conflicting receipt for the same request
     * id never settles COMMITTED and the row becomes terminal FAILED_DEFINITE; otherwise the row
     * becomes terminal FAILED_DEFINITE so the template is unblocked.
     */
    fun abandonIntent(
        ledgerId: LedgerId,
        intent: QuickEntryOneTapIntent,
    ): QuickEntryOneTapOutcome {
        if (intent.ledgerId != ledgerId) {
            return QuickEntryOneTapOutcome.Failed("这条一键记账不属于当前账本")
        }
        return try {
            templates.runOneTapTransaction {
                val persisted =
                    when (val lookup = loadPersisted(ledgerId, intent.intentId)) {
                        PersistedLookup.Missing ->
                            return@runOneTapTransaction QuickEntryOneTapOutcome.Failed("这条一键记账记录已不存在")
                        PersistedLookup.Unavailable ->
                            return@runOneTapTransaction QuickEntryOneTapOutcome.Failed("暂时无法核对，请稍后再试")
                        is PersistedLookup.Found -> lookup.intent
                    }
                if (!sameFrozenIdentity(persisted, intent)) {
                    return@runOneTapTransaction QuickEntryOneTapOutcome.IdentityConflict(persisted)
                }
                if (persisted.state == QuickEntryOneTapIntentState.COMMITTED) {
                    return@runOneTapTransaction QuickEntryOneTapOutcome.Committed(persisted)
                }
                when (val receipt = probeReceipt(persisted)) {
                    is ReceiptCheck.Committed ->
                        return@runOneTapTransaction settleCommitted(persisted, receipt.transactionId)
                    ReceiptCheck.SnapshotConflict -> {
                        if (persisted.state == QuickEntryOneTapIntentState.FAILED_DEFINITE) {
                            return@runOneTapTransaction QuickEntryOneTapOutcome.FailedDefinite(persisted)
                        }
                        val conflictUpdated =
                            updateStateGuarded(
                                intent = persisted,
                                expectedState = persisted.state,
                                state = QuickEntryOneTapIntentState.FAILED_DEFINITE,
                                resultingTransactionId = null,
                            )
                        return@runOneTapTransaction when (conflictUpdated?.state) {
                            QuickEntryOneTapIntentState.FAILED_DEFINITE ->
                                QuickEntryOneTapOutcome.FailedDefinite(conflictUpdated)
                            QuickEntryOneTapIntentState.COMMITTED ->
                                QuickEntryOneTapOutcome.Committed(conflictUpdated)
                            else -> {
                                val current = conflictUpdated ?: persisted
                                when (val late = probeReceipt(current)) {
                                    is ReceiptCheck.Committed ->
                                        settleCommitted(current, late.transactionId)
                                    ReceiptCheck.SnapshotConflict ->
                                        QuickEntryOneTapOutcome.Failed("记录与冻结内容不一致，请核对账户明细")
                                    ReceiptCheck.Absent, ReceiptCheck.Unavailable ->
                                        QuickEntryOneTapOutcome.UnknownCommit(
                                            current.copy(state = QuickEntryOneTapIntentState.UNKNOWN_COMMIT),
                                        )
                                }
                            }
                        }
                    }
                    ReceiptCheck.Absent, ReceiptCheck.Unavailable -> Unit
                }
                if (persisted.state == QuickEntryOneTapIntentState.FAILED_DEFINITE) {
                    return@runOneTapTransaction QuickEntryOneTapOutcome.Abandoned(persisted)
                }
                val updated =
                    updateStateGuarded(
                        intent = persisted,
                        expectedState = persisted.state,
                        state = QuickEntryOneTapIntentState.FAILED_DEFINITE,
                        resultingTransactionId = null,
                    )
                when (updated?.state) {
                    QuickEntryOneTapIntentState.FAILED_DEFINITE ->
                        QuickEntryOneTapOutcome.Abandoned(updated)
                    QuickEntryOneTapIntentState.COMMITTED ->
                        QuickEntryOneTapOutcome.Committed(updated)
                    else -> {
                        val current = updated ?: persisted.copy(state = QuickEntryOneTapIntentState.UNKNOWN_COMMIT)
                        when (val late = probeReceipt(current)) {
                            is ReceiptCheck.Committed -> settleCommitted(current, late.transactionId)
                            ReceiptCheck.SnapshotConflict ->
                                QuickEntryOneTapOutcome.Failed("记录与冻结内容不一致，请核对账户明细")
                            ReceiptCheck.Absent, ReceiptCheck.Unavailable ->
                                QuickEntryOneTapOutcome.UnknownCommit(current)
                        }
                    }
                }
            }
        } catch (failure: Exception) {
            when (val lookup = loadPersisted(ledgerId, intent.intentId)) {
                is PersistedLookup.Found ->
                    if (sameFrozenIdentity(lookup.intent, intent)) {
                        when (lookup.intent.state) {
                            QuickEntryOneTapIntentState.COMMITTED ->
                                QuickEntryOneTapOutcome.Committed(lookup.intent)
                            QuickEntryOneTapIntentState.FAILED_DEFINITE ->
                                QuickEntryOneTapOutcome.Abandoned(lookup.intent)
                            else -> QuickEntryOneTapOutcome.Failed("暂时无法处理，请稍后再试")
                        }
                    } else {
                        QuickEntryOneTapOutcome.IdentityConflict(lookup.intent)
                    }
                PersistedLookup.Missing -> QuickEntryOneTapOutcome.Failed("这条一键记账记录已不存在")
                PersistedLookup.Unavailable -> QuickEntryOneTapOutcome.Failed("暂时无法处理，请稍后再试")
            }
        }
    }

    private fun dispatch(
        caller: QuickEntryOneTapIntent,
        catalog: LedgerCatalog,
        mode: DispatchMode,
    ): QuickEntryOneTapOutcome {
        val outcome =
            try {
                templates.runOneTapTransaction {
                    dispatchInsideTransaction(caller, catalog, mode)
                }
            } catch (failure: Exception) {
                return reconcileDispatchFailure(caller, catalog)
            }
        return if (outcome is QuickEntryOneTapOutcome.UnknownCommit) {
            reconcileUnknownOutcome(caller, outcome)
        } else {
            outcome
        }
    }

    private fun dispatchInsideTransaction(
        caller: QuickEntryOneTapIntent,
        catalog: LedgerCatalog,
        mode: DispatchMode,
    ): QuickEntryOneTapOutcome {
        val persisted =
            when (val lookup = loadPersisted(caller.ledgerId, caller.intentId)) {
                PersistedLookup.Missing -> return QuickEntryOneTapOutcome.Failed("这条一键记账记录已不存在")
                PersistedLookup.Unavailable -> return QuickEntryOneTapOutcome.Failed("暂时无法核对，请稍后再试")
                is PersistedLookup.Found -> lookup.intent
            }
        if (!sameFrozenIdentity(persisted, caller)) {
            return QuickEntryOneTapOutcome.IdentityConflict(persisted)
        }
        if (persisted.state == QuickEntryOneTapIntentState.COMMITTED) {
            return QuickEntryOneTapOutcome.Committed(persisted)
        }
        if (persisted.state == QuickEntryOneTapIntentState.FAILED_DEFINITE) {
            return when (val checked = recheckPersisted(persisted, catalog)) {
                is QuickEntryOneTapRecheckOutcome.Committed -> QuickEntryOneTapOutcome.Committed(checked.intent)
                else -> QuickEntryOneTapOutcome.FailedDefinite(persisted)
            }
        }
        if (mode == DispatchMode.AUTO && persisted.state == QuickEntryOneTapIntentState.UNKNOWN_COMMIT) {
            return QuickEntryOneTapOutcome.UnknownCommit(persisted)
        }
        val currency = intentCurrency(persisted.ledgerId, persisted.accountId, persisted.currencyCode, catalog)
        if (currency == null) {
            when (val probe = probeReceipt(persisted)) {
                is ReceiptCheck.Committed -> return settleCommitted(persisted, probe.transactionId)
                ReceiptCheck.SnapshotConflict ->
                    return QuickEntryOneTapOutcome.Failed("记录与冻结内容不一致，请核对账户明细")
                ReceiptCheck.Absent, ReceiptCheck.Unavailable -> Unit
            }
            return if (mode == DispatchMode.AUTO) {
                markFailedDefinite(
                    intent = persisted,
                    expectedState = persisted.state,
                    outcome = QuickEntryOneTapOutcome.Failed("账户币种不可用，请重新保存模板"),
                    currency = null,
                )
            } else {
                QuickEntryOneTapOutcome.NeedsEdit(listOf(QuickEntryTemplateIssue.ACCOUNT_UNAVAILABLE))
            }
        }
        when (val receipt = checkReceipt(persisted, currency)) {
            is ReceiptCheck.Committed -> return settleCommitted(persisted, receipt.transactionId)
            ReceiptCheck.SnapshotConflict ->
                return QuickEntryOneTapOutcome.Failed("记录与冻结内容不一致，请核对账户明细")
            ReceiptCheck.Unavailable -> return QuickEntryOneTapOutcome.UnknownCommit(persisted)
            ReceiptCheck.Absent -> Unit
        }
        if (mode == DispatchMode.AUTO) {
            val template =
                try {
                    templates.findTemplate(persisted.ledgerId, persisted.templateId)
                } catch (failure: Exception) {
                    return QuickEntryOneTapOutcome.Failed("暂时无法核对模板，请稍后再试")
                }
            val revocationIssues = oneTapTemplateRevocationIssues(ledgerId = persisted.ledgerId, template = template)
            if (revocationIssues.isNotEmpty()) {
                return QuickEntryOneTapOutcome.NeedsReconfirmation(persisted, revocationIssues)
            }
        }
        val admissionIssues =
            quickEntryOneTapAdmissionIssues(
                ledgerId = persisted.ledgerId,
                draft = draftFor(persisted),
                catalog = catalog,
            )
        if (admissionIssues.isNotEmpty()) return QuickEntryOneTapOutcome.NeedsEdit(admissionIssues)
        if (persisted.entryKind != QuickEntryKind.EXPENSE && persisted.entryKind != QuickEntryKind.INCOME) {
            return markFailedDefinite(
                intent = persisted,
                expectedState = persisted.state,
                outcome = QuickEntryOneTapOutcome.Failed("仅普通支出或收入可一键记账"),
                currency = currency,
            )
        }
        val expectedState = persisted.state
        val claimed =
            templates.claimOneTapIntentForDispatch(
                ledgerId = persisted.ledgerId,
                intent = persisted,
                expectedState = expectedState,
                claimedAt = clock.now(),
            )
        if (!claimed) {
            return reloadAfterLostClaim(persisted, catalog)
        }
        return try {
            when (persisted.entryKind) {
                QuickEntryKind.EXPENSE -> dispatchExpense(persisted, currency)
                QuickEntryKind.INCOME -> dispatchIncome(persisted, currency)
                else -> QuickEntryOneTapOutcome.Failed("仅普通支出或收入可一键记账")
            }
        } catch (failure: Exception) {
            // A real receipt written before the failure proves the accounting commit landed;
            // keep it together with the UNKNOWN outcome. Otherwise rethrow so the enclosing
            // transaction rolls back the claim and every partial accounting write; the caller
            // then records UNKNOWN_COMMIT in a fresh transaction.
            if (probeReceipt(persisted) is ReceiptCheck.Committed) {
                settleUnknownInsideTransaction(persisted)
            } else {
                throw failure
            }
        }
    }

    private fun reloadAfterLostClaim(
        expected: QuickEntryOneTapIntent,
        catalog: LedgerCatalog,
    ): QuickEntryOneTapOutcome =
        when (val lookup = loadPersisted(expected.ledgerId, expected.intentId)) {
            PersistedLookup.Missing -> QuickEntryOneTapOutcome.Failed("这条一键记账记录已不存在")
            PersistedLookup.Unavailable -> QuickEntryOneTapOutcome.UnknownCommit(expected.copy(state = QuickEntryOneTapIntentState.UNKNOWN_COMMIT))
            is PersistedLookup.Found -> {
                val current = lookup.intent
                if (!sameFrozenIdentity(current, expected)) {
                    return QuickEntryOneTapOutcome.IdentityConflict(current)
                }
                when (current.state) {
                    QuickEntryOneTapIntentState.COMMITTED -> QuickEntryOneTapOutcome.Committed(current)
                    QuickEntryOneTapIntentState.FAILED_DEFINITE ->
                        when (val checked = recheckPersisted(current, catalog)) {
                            is QuickEntryOneTapRecheckOutcome.Committed ->
                                QuickEntryOneTapOutcome.Committed(checked.intent)
                            else -> QuickEntryOneTapOutcome.FailedDefinite(current)
                        }
                    QuickEntryOneTapIntentState.PENDING_DISPATCH,
                    QuickEntryOneTapIntentState.UNKNOWN_COMMIT,
                    -> QuickEntryOneTapOutcome.UnknownCommit(current)
                }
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
            is ConfirmedManualExpenseResult.Created ->
                markCommitted(intent, QuickEntryOneTapIntentState.UNKNOWN_COMMIT, result.receipt.transactionId)
            is ConfirmedManualExpenseResult.NoChange ->
                markCommitted(intent, QuickEntryOneTapIntentState.UNKNOWN_COMMIT, result.receipt.transactionId)
            is ConfirmedManualExpenseResult.Rejected ->
                markFailedDefinite(
                    intent = intent,
                    expectedState = QuickEntryOneTapIntentState.UNKNOWN_COMMIT,
                    outcome = QuickEntryOneTapOutcome.Rejected(result.violation),
                    currency = currency,
                )
            is ConfirmedManualExpenseResult.RequestIdentityConflict ->
                markFailedDefinite(
                    intent = intent,
                    expectedState = QuickEntryOneTapIntentState.UNKNOWN_COMMIT,
                    outcome = QuickEntryOneTapOutcome.Failed("请求标识冲突，请重新保存模板"),
                    currency = currency,
                )
            is ConfirmedManualExpenseResult.OccurrenceClaimConflict ->
                markFailedDefinite(
                    intent = intent,
                    expectedState = QuickEntryOneTapIntentState.UNKNOWN_COMMIT,
                    outcome = QuickEntryOneTapOutcome.Failed("这一期周期账单已被其他记录占用或关联"),
                    currency = currency,
                )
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
            is ConfirmedManualIncomeResult.Created ->
                markCommitted(intent, QuickEntryOneTapIntentState.UNKNOWN_COMMIT, result.receipt.transactionId)
            is ConfirmedManualIncomeResult.NoChange ->
                markCommitted(intent, QuickEntryOneTapIntentState.UNKNOWN_COMMIT, result.receipt.transactionId)
            is ConfirmedManualIncomeResult.Rejected ->
                markFailedDefinite(
                    intent = intent,
                    expectedState = QuickEntryOneTapIntentState.UNKNOWN_COMMIT,
                    outcome = QuickEntryOneTapOutcome.Rejected(result.violation),
                    currency = currency,
                )
            is ConfirmedManualIncomeResult.RequestIdentityConflict ->
                markFailedDefinite(
                    intent = intent,
                    expectedState = QuickEntryOneTapIntentState.UNKNOWN_COMMIT,
                    outcome = QuickEntryOneTapOutcome.Failed("请求标识冲突，请重新保存模板"),
                    currency = currency,
                )
            is ConfirmedManualIncomeResult.OccurrenceClaimConflict ->
                markFailedDefinite(
                    intent = intent,
                    expectedState = QuickEntryOneTapIntentState.UNKNOWN_COMMIT,
                    outcome = QuickEntryOneTapOutcome.Failed("这一期周期账单已被其他记录占用或关联"),
                    currency = currency,
                )
        }
    }

    private fun markCommitted(
        intent: QuickEntryOneTapIntent,
        expectedState: QuickEntryOneTapIntentState,
        transactionId: TransactionId,
    ): QuickEntryOneTapOutcome {
        val updated = updateStateGuarded(intent, expectedState, QuickEntryOneTapIntentState.COMMITTED, transactionId)
        return when (updated?.state) {
            QuickEntryOneTapIntentState.COMMITTED -> QuickEntryOneTapOutcome.Committed(updated)
            QuickEntryOneTapIntentState.FAILED_DEFINITE -> QuickEntryOneTapOutcome.FailedDefinite(updated)
            else ->
                QuickEntryOneTapOutcome.UnknownCommit(
                    updated ?: intent.copy(state = QuickEntryOneTapIntentState.UNKNOWN_COMMIT),
                )
        }
    }

    private fun markFailedDefinite(
        intent: QuickEntryOneTapIntent,
        expectedState: QuickEntryOneTapIntentState,
        outcome: QuickEntryOneTapOutcome,
        currency: CurrencyUnit?,
    ): QuickEntryOneTapOutcome {
        if (currency != null) {
            when (val receipt = checkReceipt(intent, currency)) {
                is ReceiptCheck.Committed -> return settleCommitted(intent, receipt.transactionId)
                ReceiptCheck.SnapshotConflict ->
                    return QuickEntryOneTapOutcome.Failed("记录与冻结内容不一致，请核对账户明细")
                ReceiptCheck.Unavailable -> {
                    when (val probe = probeReceipt(intent)) {
                        is ReceiptCheck.Committed -> return settleCommitted(intent, probe.transactionId)
                        ReceiptCheck.SnapshotConflict ->
                            return QuickEntryOneTapOutcome.Failed("记录与冻结内容不一致，请核对账户明细")
                        ReceiptCheck.Absent, ReceiptCheck.Unavailable -> Unit
                    }
                    return QuickEntryOneTapOutcome.UnknownCommit(intent.copy(state = QuickEntryOneTapIntentState.UNKNOWN_COMMIT))
                }
                ReceiptCheck.Absent -> Unit
            }
        }
        val updated = updateStateGuarded(intent, expectedState, QuickEntryOneTapIntentState.FAILED_DEFINITE, null)
        return when (updated?.state) {
            QuickEntryOneTapIntentState.COMMITTED -> QuickEntryOneTapOutcome.Committed(updated)
            QuickEntryOneTapIntentState.FAILED_DEFINITE -> outcome
            else -> {
                val current = updated ?: intent.copy(state = QuickEntryOneTapIntentState.UNKNOWN_COMMIT)
                when (val late = probeReceipt(current)) {
                    is ReceiptCheck.Committed -> settleCommitted(current, late.transactionId)
                    ReceiptCheck.SnapshotConflict ->
                        QuickEntryOneTapOutcome.Failed("记录与冻结内容不一致，请核对账户明细")
                    ReceiptCheck.Absent, ReceiptCheck.Unavailable ->
                        QuickEntryOneTapOutcome.UnknownCommit(current)
                }
            }
        }
    }

    private fun settleCommitted(
        intent: QuickEntryOneTapIntent,
        transactionId: TransactionId,
    ): QuickEntryOneTapOutcome {
        val updated = updateStateGuarded(intent, intent.state, QuickEntryOneTapIntentState.COMMITTED, transactionId)
        return when (updated?.state) {
            QuickEntryOneTapIntentState.COMMITTED -> QuickEntryOneTapOutcome.Committed(updated)
            QuickEntryOneTapIntentState.FAILED_DEFINITE -> QuickEntryOneTapOutcome.FailedDefinite(updated)
            else ->
                QuickEntryOneTapOutcome.UnknownCommit(
                    updated ?: intent.copy(state = QuickEntryOneTapIntentState.UNKNOWN_COMMIT),
                )
        }
    }

    private fun settleUnknownInsideTransaction(intent: QuickEntryOneTapIntent): QuickEntryOneTapOutcome {
        val updated =
            updateStateGuarded(
                intent = intent,
                expectedState = QuickEntryOneTapIntentState.UNKNOWN_COMMIT,
                state = QuickEntryOneTapIntentState.UNKNOWN_COMMIT,
                resultingTransactionId = null,
            )
        return when (updated?.state) {
            QuickEntryOneTapIntentState.COMMITTED -> QuickEntryOneTapOutcome.Committed(updated)
            QuickEntryOneTapIntentState.FAILED_DEFINITE -> QuickEntryOneTapOutcome.FailedDefinite(updated)
            else ->
                QuickEntryOneTapOutcome.UnknownCommit(
                    updated ?: intent.copy(state = QuickEntryOneTapIntentState.UNKNOWN_COMMIT),
                )
        }
    }

    private fun reconcileUnknownOutcome(
        caller: QuickEntryOneTapIntent,
        outcome: QuickEntryOneTapOutcome.UnknownCommit,
    ): QuickEntryOneTapOutcome =
        when (val lookup = loadPersisted(caller.ledgerId, caller.intentId)) {
            PersistedLookup.Missing -> outcome
            PersistedLookup.Unavailable -> outcome
            is PersistedLookup.Found -> {
                val persisted = lookup.intent
                if (!sameFrozenIdentity(persisted, caller)) {
                    return QuickEntryOneTapOutcome.IdentityConflict(persisted)
                }
                when (persisted.state) {
                    QuickEntryOneTapIntentState.COMMITTED -> QuickEntryOneTapOutcome.Committed(persisted)
                    QuickEntryOneTapIntentState.FAILED_DEFINITE -> QuickEntryOneTapOutcome.FailedDefinite(persisted)
                    QuickEntryOneTapIntentState.UNKNOWN_COMMIT -> QuickEntryOneTapOutcome.UnknownCommit(persisted)
                    QuickEntryOneTapIntentState.PENDING_DISPATCH -> markUnknownInFreshTransaction(persisted)
                }
            }
        }

    private fun reconcileDispatchFailure(
        caller: QuickEntryOneTapIntent,
        catalog: LedgerCatalog,
    ): QuickEntryOneTapOutcome =
        when (val lookup = loadPersisted(caller.ledgerId, caller.intentId)) {
            PersistedLookup.Missing -> QuickEntryOneTapOutcome.Failed("这条一键记账记录已不存在")
            PersistedLookup.Unavailable ->
                QuickEntryOneTapOutcome.UnknownCommit(caller.copy(state = QuickEntryOneTapIntentState.UNKNOWN_COMMIT))
            is PersistedLookup.Found -> {
                val persisted = lookup.intent
                if (!sameFrozenIdentity(persisted, caller)) {
                    return QuickEntryOneTapOutcome.IdentityConflict(persisted)
                }
                when (persisted.state) {
                    QuickEntryOneTapIntentState.COMMITTED -> QuickEntryOneTapOutcome.Committed(persisted)
                    QuickEntryOneTapIntentState.FAILED_DEFINITE ->
                        when (val checked = recheckPersisted(persisted, catalog)) {
                            is QuickEntryOneTapRecheckOutcome.Committed ->
                                QuickEntryOneTapOutcome.Committed(checked.intent)
                            else -> QuickEntryOneTapOutcome.FailedDefinite(persisted)
                        }
                    QuickEntryOneTapIntentState.UNKNOWN_COMMIT -> QuickEntryOneTapOutcome.UnknownCommit(persisted)
                    QuickEntryOneTapIntentState.PENDING_DISPATCH -> markUnknownInFreshTransaction(persisted)
                }
            }
        }

    private fun markUnknownInFreshTransaction(persisted: QuickEntryOneTapIntent): QuickEntryOneTapOutcome =
        try {
            templates.runOneTapTransaction {
                val updated =
                    updateStateGuarded(
                        intent = persisted,
                        expectedState = QuickEntryOneTapIntentState.PENDING_DISPATCH,
                        state = QuickEntryOneTapIntentState.UNKNOWN_COMMIT,
                        resultingTransactionId = null,
                    )
                when (updated?.state) {
                    QuickEntryOneTapIntentState.COMMITTED -> QuickEntryOneTapOutcome.Committed(updated)
                    QuickEntryOneTapIntentState.FAILED_DEFINITE -> QuickEntryOneTapOutcome.FailedDefinite(updated)
                    else ->
                        QuickEntryOneTapOutcome.UnknownCommit(
                            updated ?: persisted.copy(state = QuickEntryOneTapIntentState.UNKNOWN_COMMIT),
                        )
                }
            }
        } catch (failure: Exception) {
            QuickEntryOneTapOutcome.UnknownCommit(persisted.copy(state = QuickEntryOneTapIntentState.UNKNOWN_COMMIT))
        }

    private fun markCommittedFromRecheck(
        intent: QuickEntryOneTapIntent,
        transactionId: TransactionId,
    ): QuickEntryOneTapRecheckOutcome {
        val updated = updateStateGuarded(intent, intent.state, QuickEntryOneTapIntentState.COMMITTED, transactionId)
        return when (updated?.state) {
            QuickEntryOneTapIntentState.COMMITTED -> QuickEntryOneTapRecheckOutcome.Committed(updated)
            QuickEntryOneTapIntentState.FAILED_DEFINITE -> QuickEntryOneTapRecheckOutcome.FailedDefinite(updated)
            else -> QuickEntryOneTapRecheckOutcome.Unavailable(updated ?: intent)
        }
    }

    private fun updateStateGuarded(
        intent: QuickEntryOneTapIntent,
        expectedState: QuickEntryOneTapIntentState,
        state: QuickEntryOneTapIntentState,
        resultingTransactionId: TransactionId?,
    ): QuickEntryOneTapIntent? =
        try {
            templates.updateOneTapIntentStateGuarded(
                ledgerId = intent.ledgerId,
                expected = intent,
                expectedState = expectedState,
                state = state,
                resultingTransactionId = resultingTransactionId,
                updatedAt = clock.now(),
            )
        } catch (failure: Exception) {
            null
        }

    private fun loadPersisted(
        ledgerId: LedgerId,
        intentId: String,
    ): PersistedLookup =
        try {
            val found = templates.findOneTapIntent(ledgerId, intentId)
            if (found == null) PersistedLookup.Missing else PersistedLookup.Found(found)
        } catch (failure: Exception) {
            PersistedLookup.Unavailable
        }

    private fun sameFrozenIdentity(
        persisted: QuickEntryOneTapIntent,
        supplied: QuickEntryOneTapIntent,
    ): Boolean =
        persisted.ledgerId == supplied.ledgerId &&
            persisted.intentId == supplied.intentId &&
            persisted.templateId == supplied.templateId &&
            persisted.requestId == supplied.requestId &&
            persisted.entryKind == supplied.entryKind &&
            persisted.accountId == supplied.accountId &&
            persisted.categoryId == supplied.categoryId &&
            persisted.amountMinor == supplied.amountMinor &&
            persisted.currencyCode == supplied.currencyCode &&
            persisted.note == supplied.note &&
            persisted.occurredAt == supplied.occurredAt &&
            persisted.createdAt == supplied.createdAt

    private fun checkReceipt(
        intent: QuickEntryOneTapIntent,
        currency: CurrencyUnit,
    ): ReceiptCheck =
        when (intent.entryKind) {
            QuickEntryKind.EXPENSE ->
                when (val resolution = resolveExpense.resolve(intent.ledgerId, intent.requestId, expenseSnapshot(intent, currency))) {
                    is ManualExpenseCommitResolution.MatchingReceipt ->
                        ReceiptCheck.Committed(resolution.receipt.transactionId)
                    ManualExpenseCommitResolution.SnapshotConflict -> ReceiptCheck.SnapshotConflict
                    ManualExpenseCommitResolution.Absent -> ReceiptCheck.Absent
                    ManualExpenseCommitResolution.Unavailable -> ReceiptCheck.Unavailable
                }
            QuickEntryKind.INCOME ->
                when (val resolution = resolveIncome.resolve(intent.ledgerId, intent.requestId, incomeSnapshot(intent, currency))) {
                    is ManualIncomeCommitResolution.MatchingReceipt ->
                        ReceiptCheck.Committed(resolution.receipt.transactionId)
                    ManualIncomeCommitResolution.SnapshotConflict -> ReceiptCheck.SnapshotConflict
                    ManualIncomeCommitResolution.Absent -> ReceiptCheck.Absent
                    ManualIncomeCommitResolution.Unavailable -> ReceiptCheck.Unavailable
                }
            else -> ReceiptCheck.Unavailable
        }

    private fun probeReceipt(intent: QuickEntryOneTapIntent): ReceiptCheck =
        try {
            when (val lookup = templates.findOneTapIntentReceiptLookup(intent.ledgerId, intent.requestId, intent.entryKind)) {
                is QuickEntryOneTapReceiptLookup.Matching -> ReceiptCheck.Committed(lookup.transactionId)
                QuickEntryOneTapReceiptLookup.Conflict -> ReceiptCheck.SnapshotConflict
                QuickEntryOneTapReceiptLookup.Absent -> ReceiptCheck.Absent
            }
        } catch (failure: Exception) {
            ReceiptCheck.Unavailable
        }

    private fun oneTapTemplateRevocationIssues(
        ledgerId: LedgerId,
        template: QuickEntryTemplate?,
    ): List<QuickEntryTemplateIssue> {
        if (template == null || template.ledgerId != ledgerId) {
            return listOf(QuickEntryTemplateIssue.TEMPLATE_NOT_FOUND)
        }
        val issues = ArrayList<QuickEntryTemplateIssue>()
        if (!template.enabled) issues += QuickEntryTemplateIssue.TEMPLATE_DISABLED
        if (template.executionMode != QuickEntryExecutionMode.ONE_TAP) {
            issues += QuickEntryTemplateIssue.ONE_TAP_KIND_UNSUPPORTED
        }
        if (!template.oneTapAuthorized) issues += QuickEntryTemplateIssue.ONE_TAP_NOT_AUTHORIZED
        return issues
    }

    private fun draftFor(intent: QuickEntryOneTapIntent): QuickEntryTemplateDraft =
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
