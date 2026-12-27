package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.BUDGET_CONFIGURED_CURRENCY
import com.unifiedledger.application.BudgetFailureCode
import com.unifiedledger.application.budgetScopeKey
import com.unifiedledger.domain.BudgetScope
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.parseExactDecimal
import com.unifiedledger.ui.BudgetLimitDraft
import com.unifiedledger.ui.formatMinorUnits
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.YearMonth

/**
 * Exact decimal-to-minor-units parsing for budget limit entry. The same grammar family as the
 * manual-entry parser but STRICT about scale: a negative value, an internal whitespace, a leading
 * zero or fraction digits beyond the currency precision are all invalid (never rounded, never
 * binary floating point). Short fractions are right-padded exactly; overflow is invalid.
 */
internal fun darkBudgetLimitDraft(
    text: String,
    currency: CurrencyUnit,
): BudgetLimitDraft {
    val precision = currency.precision
    if (precision !in 0..18) return BudgetLimitDraft.Invalid
    val trimmed = text.trim { character -> character.isBudgetAsciiWhitespace() }
    if (trimmed.isEmpty()) return BudgetLimitDraft.Invalid
    if (trimmed.any { character -> character.isBudgetAsciiWhitespace() }) return BudgetLimitDraft.Invalid
    if (trimmed.startsWith("-") || trimmed.startsWith("+")) return BudgetLimitDraft.Invalid
    val pattern =
        if (precision == 0) {
            Regex("^(0|[1-9][0-9]*)$")
        } else {
            Regex("^(0|[1-9][0-9]*)(\\.[0-9]{1,$precision})?$")
        }
    if (!pattern.matches(trimmed)) return BudgetLimitDraft.Invalid
    val scaled =
        if (precision == 0) {
            trimmed
        } else {
            val dot = trimmed.indexOf('.')
            if (dot < 0) {
                trimmed + "." + "0".repeat(precision)
            } else {
                trimmed.substring(0, dot + 1) + trimmed.substring(dot + 1).padEnd(precision, '0')
            }
        }
    val minorUnits = parseExactDecimal(scaled, precision) ?: return BudgetLimitDraft.Invalid
    if (minorUnits < 0L) return BudgetLimitDraft.Invalid
    return BudgetLimitDraft.Valid(minorUnits)
}

private fun Char.isBudgetAsciiWhitespace(): Boolean = this == ' ' || this == '\t' || this == '\r' || this == '\n'

internal class DarkBudgetController(
    private val gateway: DarkInsightsGateway?,
    val month: YearMonth,
    private val target: BudgetEditTarget? = null,
    private val unknownFreezeHolder: DarkBudgetUnknownFreezeHolder? = null,
    private val onSubmittingChanged: ((Boolean) -> Unit)? = null,
    private val onBudgetChanged: () -> Unit = {},
) {
    var loading by mutableStateOf(false)
        private set

    var state by mutableStateOf<DarkBudgetEditorState?>(null)
        private set

    var loadError by mutableStateOf<String?>(null)
        private set

    var submitting by mutableStateOf(false)
        private set

    var notice by mutableStateOf<String?>(null)
        private set

    var noticeIsError by mutableStateOf(false)
        private set

    var editing by mutableStateOf<DarkBudgetEditorEntry?>(null)
        private set

    var limitText by mutableStateOf("")
        private set

    var editorError by mutableStateOf<String?>(null)
        private set

    var frozenScopes by mutableStateOf<Set<String>>(emptySet())
        private set

    private sealed interface PendingReadback {
        data object Accepted : PendingReadback

        data class Conflict(
            val failureCode: BudgetFailureCode,
        ) : PendingReadback

        data class Unknown(
            val message: String,
        ) : PendingReadback
    }

    private val freezeLedgerId = target?.ledgerId
    private val freezeRecoveryGeneration = target?.recoveryGeneration
    private val freezeMonth = target?.month ?: month
    private var localFrozenScopes: Set<String> = emptySet()
    private var pendingReadback: PendingReadback? = null
    private var loadRequestId = 0L

    init {
        syncFrozenScopes()
    }

    val editingFrozen: Boolean
        get() = editing?.let { entry -> budgetScopeKey(entry.scope) in frozenScopes } == true

    val available: Boolean
        get() = gateway?.budgetAvailable == true

    val currency: CurrencyUnit
        get() = state?.currency ?: BUDGET_CONFIGURED_CURRENCY

    val limitDraft: BudgetLimitDraft
        get() = darkBudgetLimitDraft(limitText, currency)

    val saveEnabled: Boolean
        get() =
            !submitting &&
                !loading &&
                available &&
                state != null &&
                loadError == null &&
                editing != null &&
                !editingFrozen &&
                limitDraft is BudgetLimitDraft.Valid

    val closeEnabled: Boolean
        get() =
            !submitting &&
                !loading &&
                available &&
                state != null &&
                loadError == null &&
                editing?.isMonitored == true &&
                !editingFrozen

    private fun updateSubmitting(value: Boolean) {
        if (submitting == value) return
        submitting = value
        onSubmittingChanged?.invoke(value)
    }

    fun canEdit(entry: DarkBudgetEditorEntry): Boolean = !(entry.revision == 0L && entry.scope is BudgetScope.Category && !entry.categoryActive)

    fun openEditor(
        entry: DarkBudgetEditorEntry,
        masked: Boolean = false,
    ): Boolean {
        if (submitting || loading || !available) return false
        if (!canEdit(entry)) {
            notice = DARK_BUDGET_INACTIVE_CATEGORY_MESSAGE
            noticeIsError = true
            return false
        }
        editing = entry
        limitText =
            if (masked) {
                // Privacy mode never prefills the hidden clear amount into the editable draft.
                ""
            } else {
                entry.limitMinorUnits?.let { limit -> formatMinorUnits(limit, currency.precision) }.orEmpty()
            }
        editorError = null
        notice = null
        noticeIsError = false
        return true
    }

    fun openScope(
        scope: BudgetScope,
        masked: Boolean = false,
    ): Boolean {
        val entry = state?.entryFor(scope) ?: return false
        return openEditor(entry, masked)
    }

    fun openAddCategory(
        choice: DarkBudgetCategoryChoice,
        masked: Boolean = false,
    ): Boolean {
        if (choice.expectedRevision != 0L) return false
        val allowed =
            state?.addableCategories?.any { candidate -> candidate.categoryId == choice.categoryId } != false
        if (!allowed) {
            notice = DARK_BUDGET_INACTIVE_CATEGORY_MESSAGE
            noticeIsError = true
            return false
        }
        val entry =
            DarkBudgetEditorEntry(
                scope = choice.scope,
                categoryId = choice.categoryId,
                label = choice.name,
                categoryActive = true,
                state = DarkBudgetConfigState.Unconfigured,
                revision = 0L,
                netExpenseMinorUnits = null,
            )
        return openEditor(entry, masked)
    }

    fun openAddCategory(
        categoryId: CategoryId,
        masked: Boolean = false,
    ): Boolean {
        val choice = state?.addableCategories?.firstOrNull { choice -> choice.categoryId == categoryId } ?: return false
        return openAddCategory(choice, masked)
    }

    fun updateLimitText(text: String) {
        if (submitting || loading) return
        limitText = text
        editorError = null
    }

    /** Discards a hidden prefilled draft when privacy masking turns on while an editor is open. */
    fun clearMaskedDraft() {
        if (editing != null && !submitting && !loading) {
            limitText = ""
            editorError = null
        }
    }

    fun cancelEditor() {
        if (submitting) return
        editing = null
        limitText = ""
        editorError = null
    }

    fun clearNotice() {
        notice = null
        noticeIsError = false
    }

    suspend fun load() {
        val requestId = ++loadRequestId
        loading = true
        loadError = null
        // Never expose the previous (possibly stale) configuration while an authoritative reload
        // is in flight: an Accepted write's readback can invalidate every old revision.
        state = null
        val active = gateway
        if (active == null || !active.budgetAvailable) {
            if (requestId == loadRequestId) {
                loading = false
                state = null
                loadError = DARK_BUDGET_EDITOR_UNAVAILABLE_MESSAGE
                failedPendingReadback()
            }
            return
        }
        val envelopeResult =
            try {
                if (target != null) {
                    active.loadBudgetEditorStateForLanding(target)
                } else {
                    active.loadBudgetEditorStateForLanding(month)
                }
            } catch (cancelled: CancellationException) {
                if (requestId == loadRequestId) loading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkInsightsReadEnvelope(
                    generation = null,
                    value = DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_EDITOR_READ_FAILED_MESSAGE),
                )
            }
        if (requestId != loadRequestId) return
        loading = false
        val result =
            if (active.isCurrentGeneration(envelopeResult.generation)) {
                envelopeResult.value
            } else {
                DarkBudgetEditorStateResult.Unavailable(DARK_BUDGET_GENERATION_CHANGED_MESSAGE)
            }
        when (result) {
            is DarkBudgetEditorStateResult.Loaded -> {
                state = result.state
                loadError = null
                editing?.let { current ->
                    state?.entryFor(current.scope)?.let { refreshed -> editing = refreshed }
                }
                completePendingReadbackAfterSuccess()
            }
            is DarkBudgetEditorStateResult.Unavailable -> {
                state = null
                loadError = result.message
                failedPendingReadback()
            }
        }
    }

    suspend fun saveLimit(): DarkBudgetWriteResult? {
        val entry = editing ?: return null
        if (submitting || loading || !available) return null
        if (state == null || loadError != null) return null
        if (budgetScopeKey(entry.scope) in frozenScopes) {
            editorError = DARK_BUDGET_SUBMISSION_FROZEN_MESSAGE
            return null
        }
        if (!canEdit(entry)) {
            editorError = DARK_BUDGET_INACTIVE_CATEGORY_MESSAGE
            return null
        }
        val draft = darkBudgetLimitDraft(limitText, currency)
        if (draft !is BudgetLimitDraft.Valid) {
            editorError = DARK_BUDGET_LIMIT_INVALID_MESSAGE
            return null
        }
        val active = gateway ?: return null
        updateSubmitting(true)
        editorError = null
        notice = null
        noticeIsError = false
        try {
            val result =
                try {
                    active.setBudgetLimitWithDispatch(
                        target = writeTarget(),
                        scope = entry.scope,
                        limitMinorUnits = draft.minorUnits,
                        expectedRevision = entry.revision,
                        onDispatchUncertain = {
                            freezeScope(entry.scope)
                            notice = DARK_BUDGET_WRITE_UNKNOWN_MESSAGE
                            noticeIsError = true
                        },
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkBudgetWriteResult.Unavailable(DARK_BUDGET_WRITE_UNKNOWN_MESSAGE)
                }
            handleWriteResult(result)
            return result
        } finally {
            updateSubmitting(false)
        }
    }

    suspend fun closeBudget(): DarkBudgetWriteResult? {
        val entry = editing ?: return null
        if (submitting || loading || !available) return null
        if (state == null || loadError != null) return null
        if (budgetScopeKey(entry.scope) in frozenScopes) {
            editorError = DARK_BUDGET_SUBMISSION_FROZEN_MESSAGE
            return null
        }
        if (!canEdit(entry)) {
            editorError = DARK_BUDGET_INACTIVE_CATEGORY_MESSAGE
            return null
        }
        if (entry.revision <= 0L || !entry.isMonitored) {
            editorError = DARK_BUDGET_CLOSE_UNAVAILABLE_MESSAGE
            return null
        }
        val active = gateway ?: return null
        updateSubmitting(true)
        editorError = null
        notice = null
        noticeIsError = false
        try {
            val result =
                try {
                    active.closeBudgetWithDispatch(
                        target = writeTarget(),
                        scope = entry.scope,
                        expectedRevision = entry.revision,
                        onDispatchUncertain = {
                            freezeScope(entry.scope)
                            notice = DARK_BUDGET_WRITE_UNKNOWN_MESSAGE
                            noticeIsError = true
                        },
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkBudgetWriteResult.Unavailable(DARK_BUDGET_WRITE_UNKNOWN_MESSAGE)
                }
            handleWriteResult(result)
            return result
        } finally {
            updateSubmitting(false)
        }
    }

    private suspend fun handleWriteResult(result: DarkBudgetWriteResult) {
        notice =
            if (result is DarkBudgetWriteResult.Conflict) {
                DARK_BUDGET_CONFLICT_REFRESHING_MESSAGE
            } else {
                darkBudgetWriteNoticeText(result)
            }
        noticeIsError = result !is DarkBudgetWriteResult.Accepted && result !is DarkBudgetWriteResult.NoChange
        when (result) {
            is DarkBudgetWriteResult.Accepted,
            is DarkBudgetWriteResult.NoChange,
            -> {
                editing = null
                limitText = ""
                editorError = null
                onBudgetChanged()
                pendingReadback = PendingReadback.Accepted
                load()
                if (loadError != null) {
                    notice = DARK_BUDGET_SAVED_READBACK_FAILED_MESSAGE
                    noticeIsError = true
                }
            }
            is DarkBudgetWriteResult.Conflict -> {
                // CAS pointer moved: reload the authoritative revision and rebase any open editor.
                pendingReadback = PendingReadback.Conflict(result.failureCode)
                load()
                if (loadError != null) {
                    notice = DARK_BUDGET_CONFLICT_READBACK_FAILED_MESSAGE
                    noticeIsError = true
                }
            }
            is DarkBudgetWriteResult.Unknown -> {
                // The write may or may not have landed: freeze this scope's submit action and
                // re-read the authoritative config/revision. A matching current value does NOT
                // prove this request wrote it, so the notice never claims success.
                editing?.let { entry -> freezeScope(entry.scope) }
                // The write may actually have committed: refresh the shared Ledger/Insights read
                // surfaces without ever claiming the uncertain request succeeded.
                onBudgetChanged()
                pendingReadback = PendingReadback.Unknown(result.message)
                load()
                if (loadError != null) {
                    notice = DARK_BUDGET_UNKNOWN_READBACK_FAILED_MESSAGE
                    noticeIsError = true
                }
            }
            is DarkBudgetWriteResult.Rejected,
            is DarkBudgetWriteResult.Unavailable,
            -> Unit
        }
    }

    private fun writeTarget(): BudgetEditTarget =
        target
            ?: BudgetEditTarget(
                source = BudgetEditSource.Insights,
                month = month,
                ledgerId = null,
                recoveryGeneration = null,
                openSequence = 0L,
            )

    private fun syncFrozenScopes() {
        val holder = unknownFreezeHolder
        frozenScopes =
            if (holder != null) {
                holder.frozenScopes(freezeLedgerId, freezeRecoveryGeneration, freezeMonth)
            } else {
                localFrozenScopes
            }
    }

    private fun freezeScope(scope: BudgetScope) {
        val key = budgetScopeKey(scope)
        localFrozenScopes = localFrozenScopes + key
        unknownFreezeHolder?.freeze(freezeLedgerId, freezeRecoveryGeneration, freezeMonth, scope)
        syncFrozenScopes()
    }

    private fun completePendingReadbackAfterSuccess() {
        val pending = pendingReadback
        if (pending == null) {
            if (notice == DARK_BUDGET_SAVED_READBACK_FAILED_MESSAGE ||
                notice == DARK_BUDGET_CONFLICT_READBACK_FAILED_MESSAGE ||
                notice == DARK_BUDGET_UNKNOWN_READBACK_FAILED_MESSAGE
            ) {
                clearNotice()
            }
            return
        }
        when (pending) {
            PendingReadback.Accepted -> {
                if (notice == DARK_BUDGET_SAVED_READBACK_FAILED_MESSAGE) clearNotice()
            }
            is PendingReadback.Conflict -> {
                notice = darkBudgetFailureMessage(pending.failureCode)
                noticeIsError = true
            }
            is PendingReadback.Unknown -> {
                notice = pending.message
                noticeIsError = true
            }
        }
        pendingReadback = null
    }

    private fun failedPendingReadback() {
        when (pendingReadback) {
            null -> Unit
            PendingReadback.Accepted -> {
                notice = DARK_BUDGET_SAVED_READBACK_FAILED_MESSAGE
                noticeIsError = true
            }
            is PendingReadback.Conflict -> {
                notice = DARK_BUDGET_CONFLICT_READBACK_FAILED_MESSAGE
                noticeIsError = true
            }
            is PendingReadback.Unknown -> {
                notice = DARK_BUDGET_UNKNOWN_READBACK_FAILED_MESSAGE
                noticeIsError = true
            }
        }
    }
}
