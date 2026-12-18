package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.ConfirmedManualExpenseResult
import com.unifiedledger.application.ConfirmedManualIncomeResult
import com.unifiedledger.application.ConfirmedManualTransferResult
import com.unifiedledger.application.EntryExpressionCode
import com.unifiedledger.application.EntryExpressionEvaluator
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ManualEntrySaveInput
import com.unifiedledger.application.ManualEntrySubmissionResult
import com.unifiedledger.application.ManualExpenseSaveInput
import com.unifiedledger.application.ManualExpenseSaveResult
import com.unifiedledger.application.ManualExpenseSubmissionResult
import com.unifiedledger.application.ManualIncomeSaveInput
import com.unifiedledger.application.ManualIncomeSaveResult
import com.unifiedledger.application.ManualIncomeSubmissionResult
import com.unifiedledger.application.ManualTransferSaveInput
import com.unifiedledger.application.ManualTransferSaveResult
import com.unifiedledger.application.ManualTransferSubmissionResult
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainViolation
import com.unifiedledger.domain.EntryFoundationViolation
import com.unifiedledger.domain.ManualTransferViolation
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.OrdinaryExpenseViolation
import com.unifiedledger.domain.OrdinaryIncomeViolation
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.occurredAtLocalDateText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

enum class DarkEntryKind(
    val label: String,
) {
    EXPENSE("支出"),
    INCOME("收入"),
    TRANSFER("转账"),
}

enum class DarkExpressionKey(
    val label: String,
    internal val symbol: Char? = null,
) {
    ZERO("0", '0'),
    ONE("1", '1'),
    TWO("2", '2'),
    THREE("3", '3'),
    FOUR("4", '4'),
    FIVE("5", '5'),
    SIX("6", '6'),
    SEVEN("7", '7'),
    EIGHT("8", '8'),
    NINE("9", '9'),
    DECIMAL(".", '.'),
    PLUS("+", '+'),
    MINUS("−", '-'),
    MULTIPLY("×", '×'),
    DIVIDE("÷", '÷'),
    DELETE("DEL"),
    CLEAR("清零"),
    ;

    val isDigit: Boolean get() = symbol?.let { it in '0'..'9' } == true

    val isOperator: Boolean
        get() = symbol == '+' || symbol == '-' || symbol == '×' || symbol == '÷'
}

/**
 * Pure expression-input state for the quick-entry calculator keypad. It only shapes the input
 * (no math here); every calculation and validation is delegated to [EntryExpressionEvaluator].
 */
data class DarkExpressionDraft(
    val expression: String = "",
) {
    val displayExpression: String get() = expression.replace('-', '−')

    fun press(key: DarkExpressionKey): DarkExpressionDraft =
        when {
            key.isDigit -> appendDigit(checkNotNull(key.symbol))
            key == DarkExpressionKey.DECIMAL -> appendDecimal()
            key.isOperator -> appendOperator(checkNotNull(key.symbol))
            key == DarkExpressionKey.DELETE -> deleteLast()
            key == DarkExpressionKey.CLEAR -> clear()
            else -> this
        }

    fun deleteLast(): DarkExpressionDraft = if (expression.isEmpty()) this else copy(expression = expression.dropLast(1))

    fun clear(): DarkExpressionDraft = EMPTY

    fun evaluate(
        currency: CurrencyUnit,
        evaluator: EntryExpressionEvaluator = EntryExpressionEvaluator(),
    ): EntryExpressionEvaluator.Result = evaluator.evaluate(expression, currency)

    private fun appendDigit(digit: Char): DarkExpressionDraft {
        val operand = currentOperand()
        val dotIndex = operand.indexOf('.')
        if (dotIndex >= 0 && operand.length - dotIndex - 1 >= MAX_FRACTION_DIGITS) return this
        if (operand == "0") {
            return copy(expression = expression.dropLast(1) + digit)
        }
        return copy(expression = expression + digit)
    }

    private fun appendDecimal(): DarkExpressionDraft {
        val operand = currentOperand()
        if (operand.contains('.')) return this
        return if (operand.isEmpty()) {
            copy(expression = expression + "0.")
        } else {
            copy(expression = expression + ".")
        }
    }

    private fun appendOperator(operator: Char): DarkExpressionDraft {
        if (expression.isEmpty()) return this
        val last = expression.last()
        if (last in OPERATORS) {
            return copy(expression = expression.dropLast(1) + operator)
        }
        if (last == '.') {
            val trimmed = expression.dropLast(1)
            if (trimmed.isEmpty()) return this
            return copy(expression = trimmed + operator)
        }
        return copy(expression = expression + operator)
    }

    private fun currentOperand(): String {
        val lastOperator = expression.indexOfLast { it in OPERATORS }
        return if (lastOperator < 0) expression else expression.substring(lastOperator + 1)
    }

    companion object {
        private const val MAX_FRACTION_DIGITS = 2
        private val OPERATORS = setOf('+', '-', '×', '÷')
        val EMPTY = DarkExpressionDraft()
    }
}

internal fun darkExpressionErrorMessage(code: EntryExpressionCode): String =
    when (code) {
        EntryExpressionCode.Invalid -> "算式还没写完，或者格式不对"
        EntryExpressionCode.DivideByZero -> "不能除以 0"
        EntryExpressionCode.Overflow -> "金额太大了"
        EntryExpressionCode.NonCurrencyPrecision -> "这个结果无法精确到分（例如 1÷3）"
        EntryExpressionCode.NegativeResult -> "结果不能是负数"
    }

data class DarkEntryAccountOption(
    val accountId: AccountId,
    val label: String,
)

data class DarkEntryCategoryOption(
    val categoryId: CategoryId,
    val label: String,
)

data class DarkEntryOptions(
    val currency: CurrencyUnit,
    val accounts: List<DarkEntryAccountOption>,
    val expenseCategories: List<DarkEntryCategoryOption>,
    val incomeCategories: List<DarkEntryCategoryOption>,
    val todayText: String,
)

sealed interface DarkEntrySubmitRequest {
    val note: String

    data class Expense(
        val amount: Money,
        val categoryId: CategoryId,
        val paymentAccountId: AccountId,
        override val note: String,
    ) : DarkEntrySubmitRequest

    data class Income(
        val amount: Money,
        val categoryId: CategoryId,
        val receivingAccountId: AccountId,
        override val note: String,
    ) : DarkEntrySubmitRequest

    data class Transfer(
        val amount: Money,
        val sourceAccountId: AccountId,
        val destinationAccountId: AccountId,
        override val note: String,
    ) : DarkEntrySubmitRequest
}

sealed interface DarkEntryOptionsResult {
    data class Loaded(
        val options: DarkEntryOptions,
    ) : DarkEntryOptionsResult

    data class Unavailable(
        val message: String,
    ) : DarkEntryOptionsResult
}

sealed interface DarkEntrySubmitResult {
    data object Success : DarkEntrySubmitResult

    data class Rejected(
        val message: String,
    ) : DarkEntrySubmitResult

    data class UnknownCommit(
        val message: String,
    ) : DarkEntrySubmitResult
}

/** Platform-independent quick-entry write seam consumed by [DarkQuickEntrySheet]. */
interface DarkEntryGateway {
    suspend fun loadOptions(): DarkEntryOptionsResult

    suspend fun submit(request: DarkEntrySubmitRequest): DarkEntrySubmitResult
}

internal const val UNKNOWN_COMMIT_MESSAGE = "提交结果未确认，请到账本里核对这笔记录，不要重复提交"

internal const val NOT_READY_MESSAGE = "账本还没准备好，请稍后再试"

class LedgerLeaseDarkEntryGateway(
    private val leaseScope: LedgerLeaseScope,
    private val onWriteSuccess: () -> Unit,
) : DarkEntryGateway {
    override suspend fun loadOptions(): DarkEntryOptionsResult =
        withContext(Dispatchers.IO) {
            try {
                when (val outcome = leaseScope.leased { facade, _ -> readOptions(facade) }) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> DarkEntryOptionsResult.Unavailable(NOT_READY_MESSAGE)
                }
            } catch (failure: Exception) {
                DarkEntryOptionsResult.Unavailable("暂时读不到账户和分类，请稍后再试")
            }
        }

    override suspend fun submit(request: DarkEntrySubmitRequest): DarkEntrySubmitResult {
        if (request is DarkEntrySubmitRequest.Transfer && request.sourceAccountId == request.destinationAccountId) {
            return DarkEntrySubmitResult.Rejected("转出和转入账户不能是同一个")
        }
        val result =
            try {
                withContext(Dispatchers.IO) {
                    when (val outcome = leaseScope.leased { facade, _ -> submitInLease(facade, request) }) {
                        is LeaseOutcome.Completed -> outcome.value
                        LeaseOutcome.NotReady -> DarkEntrySubmitResult.Rejected(NOT_READY_MESSAGE)
                    }
                }
            } catch (failure: Exception) {
                DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
            }
        if (result == DarkEntrySubmitResult.Success) onWriteSuccess()
        return result
    }

    private fun readOptions(facade: P503LedgerFacade): DarkEntryOptionsResult {
        val expenseOptions = facade.optionsProvider.queryOptions()
        val incomeOptions = facade.incomeOptionsProvider.queryOptions()
        val transferOptions = facade.transferOptionsProvider.queryOptions()
        val accounts = LinkedHashMap<AccountId, DarkEntryAccountOption>()

        fun addAccount(option: PaymentAccountOption) {
            if (option.accountId !in accounts) {
                accounts[option.accountId] =
                    DarkEntryAccountOption(accountId = option.accountId, label = option.label)
            }
        }
        expenseOptions.paymentAccounts.forEach(::addAccount)
        transferOptions.ownedAssetAccounts.forEach(::addAccount)
        incomeOptions.receivingAccounts.forEach(::addAccount)
        return DarkEntryOptionsResult.Loaded(
            DarkEntryOptions(
                currency = facade.currency,
                accounts = accounts.values.toList(),
                expenseCategories =
                    expenseOptions.expenseCategories.map { option ->
                        DarkEntryCategoryOption(option.categoryId, option.label)
                    },
                incomeCategories =
                    incomeOptions.incomeCategories.map { option ->
                        DarkEntryCategoryOption(option.categoryId, option.label)
                    },
                todayText = occurredAtLocalDateText(facade.ledgerClock.now()),
            ),
        )
    }

    private fun submitInLease(
        facade: P503LedgerFacade,
        request: DarkEntrySubmitRequest,
    ): DarkEntrySubmitResult {
        val submit =
            facade.submitEntry
                ?: return DarkEntrySubmitResult.Rejected("当前暂不支持记账，请稍后再试")
        val now = facade.ledgerClock.now()
        return when (request) {
            is DarkEntrySubmitRequest.Expense -> {
                val input =
                    ManualExpenseSaveInput(
                        ledgerId = facade.ledgerId,
                        requestId = facade.requestIdSource.next(),
                        amount = request.amount,
                        categoryId = request.categoryId,
                        paymentAccountId = request.paymentAccountId,
                        occurredAt = now,
                        note = request.note,
                        createdAt = now,
                        confirmation = ExplicitManualSave,
                    )
                mapEntryResult(submit.submit(ManualEntrySaveInput.Expense(input)))
            }
            is DarkEntrySubmitRequest.Income -> {
                val requestIdSource =
                    facade.incomeRequestIdSource
                        ?: return DarkEntrySubmitResult.Rejected("当前暂不支持记收入，请稍后再试")
                val input =
                    ManualIncomeSaveInput(
                        ledgerId = facade.ledgerId,
                        requestId = requestIdSource.next(),
                        amount = request.amount,
                        categoryId = request.categoryId,
                        receivingAccountId = request.receivingAccountId,
                        occurredAt = now,
                        note = request.note,
                        createdAt = now,
                        confirmation = ExplicitManualSave,
                    )
                mapEntryResult(submit.submit(ManualEntrySaveInput.Income(input)))
            }
            is DarkEntrySubmitRequest.Transfer -> {
                val requestIdSource =
                    facade.transferRequestIdSource
                        ?: return DarkEntrySubmitResult.Rejected("当前暂不支持转账，请稍后再试")
                val input =
                    ManualTransferSaveInput(
                        ledgerId = facade.ledgerId,
                        requestId = requestIdSource.next(),
                        sourceAccountId = request.sourceAccountId,
                        destinationAccountId = request.destinationAccountId,
                        destinationCredit = request.amount,
                        fee = null,
                        feeCategoryId = null,
                        occurredAt = now,
                        note = request.note,
                        createdAt = now,
                        confirmation = ExplicitManualSave,
                    )
                mapEntryResult(submit.submit(ManualEntrySaveInput.Transfer(input)))
            }
        }
    }

    private fun mapEntryResult(result: ManualEntrySubmissionResult): DarkEntrySubmitResult =
        when (result) {
            is ManualEntrySubmissionResult.Expense -> mapExpenseResult(result.result)
            is ManualEntrySubmissionResult.Income -> mapIncomeResult(result.result)
            is ManualEntrySubmissionResult.Transfer -> mapTransferResult(result.result)
            is ManualEntrySubmissionResult.Lend,
            is ManualEntrySubmissionResult.Collect,
            is ManualEntrySubmissionResult.RefundReceipt,
            -> DarkEntrySubmitResult.Rejected("这里只能记支出、收入或转账")
        }

    private fun mapExpenseResult(result: ManualExpenseSubmissionResult): DarkEntrySubmitResult =
        when (result) {
            is ManualExpenseSubmissionResult.Application ->
                when (val save = result.result) {
                    is ManualExpenseSaveResult.InvalidInput ->
                        DarkEntrySubmitResult.Rejected("请先把金额、分类和账户填好")
                    is ManualExpenseSaveResult.Executed -> mapConfirmedExpense(save.result)
                }
            is ManualExpenseSubmissionResult.Recovered -> DarkEntrySubmitResult.Success
            ManualExpenseSubmissionResult.InfrastructureFailure ->
                DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
            ManualExpenseSubmissionResult.UnknownCommit ->
                DarkEntrySubmitResult.UnknownCommit(UNKNOWN_COMMIT_MESSAGE)
        }

    private fun mapIncomeResult(result: ManualIncomeSubmissionResult): DarkEntrySubmitResult =
        when (result) {
            is ManualIncomeSubmissionResult.Application ->
                when (val save = result.result) {
                    is ManualIncomeSaveResult.InvalidInput ->
                        DarkEntrySubmitResult.Rejected("请先把金额、分类和账户填好")
                    is ManualIncomeSaveResult.Executed -> mapConfirmedIncome(save.result)
                }
            is ManualIncomeSubmissionResult.Recovered -> DarkEntrySubmitResult.Success
            ManualIncomeSubmissionResult.InfrastructureFailure ->
                DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
            ManualIncomeSubmissionResult.UnknownCommit ->
                DarkEntrySubmitResult.UnknownCommit(UNKNOWN_COMMIT_MESSAGE)
        }

    private fun mapTransferResult(result: ManualTransferSubmissionResult): DarkEntrySubmitResult =
        when (result) {
            is ManualTransferSubmissionResult.Application ->
                when (val save = result.result) {
                    is ManualTransferSaveResult.InvalidInput ->
                        DarkEntrySubmitResult.Rejected("请先把金额、转出账户和转入账户填好")
                    is ManualTransferSaveResult.Executed -> mapConfirmedTransfer(save.result)
                }
            is ManualTransferSubmissionResult.Recovered -> DarkEntrySubmitResult.Success
            ManualTransferSubmissionResult.InfrastructureFailure ->
                DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
            ManualTransferSubmissionResult.UnknownCommit ->
                DarkEntrySubmitResult.UnknownCommit(UNKNOWN_COMMIT_MESSAGE)
        }

    private fun mapConfirmedExpense(result: ConfirmedManualExpenseResult): DarkEntrySubmitResult =
        when (result) {
            is ConfirmedManualExpenseResult.Created,
            is ConfirmedManualExpenseResult.NoChange,
            -> DarkEntrySubmitResult.Success
            is ConfirmedManualExpenseResult.RequestIdentityConflict ->
                DarkEntrySubmitResult.Rejected("这笔账之前已经提交过，请到账本里确认")
            is ConfirmedManualExpenseResult.Rejected ->
                DarkEntrySubmitResult.Rejected(domainViolationMessage(result.violation))
        }

    private fun mapConfirmedIncome(result: ConfirmedManualIncomeResult): DarkEntrySubmitResult =
        when (result) {
            is ConfirmedManualIncomeResult.Created,
            is ConfirmedManualIncomeResult.NoChange,
            -> DarkEntrySubmitResult.Success
            is ConfirmedManualIncomeResult.RequestIdentityConflict ->
                DarkEntrySubmitResult.Rejected("这笔账之前已经提交过，请到账本里确认")
            is ConfirmedManualIncomeResult.Rejected ->
                DarkEntrySubmitResult.Rejected(domainViolationMessage(result.violation))
        }

    private fun mapConfirmedTransfer(result: ConfirmedManualTransferResult): DarkEntrySubmitResult =
        when (result) {
            is ConfirmedManualTransferResult.Created,
            is ConfirmedManualTransferResult.NoChange,
            -> DarkEntrySubmitResult.Success
            is ConfirmedManualTransferResult.RequestIdentityConflict ->
                DarkEntrySubmitResult.Rejected("这笔账之前已经提交过，请到账本里确认")
            is ConfirmedManualTransferResult.Rejected ->
                DarkEntrySubmitResult.Rejected(domainViolationMessage(result.violation))
        }

    private fun domainViolationMessage(violation: DomainViolation): String =
        when (violation) {
            OrdinaryExpenseViolation.AmountMustBePositive,
            OrdinaryIncomeViolation.AmountMustBePositive,
            ManualTransferViolation.TransferAmountMustBePositive,
            -> "金额要大于 0"
            EntryFoundationViolation.NoteTooLong -> "备注太长了"
            ManualTransferViolation.TransferSameAccount -> "转出和转入账户不能是同一个"
            ManualTransferViolation.TransferFeeMustNotBeNegative -> "手续费不能是负数"
            else -> "这笔账没有保存成功，请检查填写内容"
        }
}

sealed interface DarkEntryAmountPreview {
    data object Empty : DarkEntryAmountPreview

    data class Valid(
        val money: Money,
    ) : DarkEntryAmountPreview

    data class Invalid(
        val message: String,
    ) : DarkEntryAmountPreview
}

sealed interface DarkEntrySubmitOutcome {
    data object Success : DarkEntrySubmitOutcome

    data class Rejected(
        val message: String,
    ) : DarkEntrySubmitOutcome

    data class UnknownCommit(
        val message: String,
    ) : DarkEntrySubmitOutcome

    data object Busy : DarkEntrySubmitOutcome
}

class DarkEntryController(
    private val gateway: DarkEntryGateway,
    private val evaluator: EntryExpressionEvaluator = EntryExpressionEvaluator(),
) {
    var options by mutableStateOf<DarkEntryOptions?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var submitting by mutableStateOf(false)
        private set
    var unknownCommitMessage by mutableStateOf<String?>(null)
        private set

    private val submitMutex = Mutex()

    suspend fun load(): DarkEntryOptionsResult {
        loading = true
        loadError = null
        val result =
            try {
                gateway.loadOptions()
            } catch (cancelled: CancellationException) {
                loading = false
                throw cancelled
            } catch (failure: Exception) {
                DarkEntryOptionsResult.Unavailable("暂时读不到账户和分类，请稍后再试")
            }
        loading = false
        when (result) {
            is DarkEntryOptionsResult.Loaded -> options = result.options
            is DarkEntryOptionsResult.Unavailable -> loadError = result.message
        }
        return result
    }

    /** Reloads the current account/category options after the catalog changed elsewhere. */
    suspend fun reload(): DarkEntryOptionsResult = load()

    fun preview(draft: DarkExpressionDraft): DarkEntryAmountPreview {
        val currentOptions =
            options
                ?: return DarkEntryAmountPreview.Invalid(NOT_READY_MESSAGE)
        if (draft.expression.isBlank()) return DarkEntryAmountPreview.Empty
        return when (val result = draft.evaluate(currentOptions.currency, evaluator)) {
            is EntryExpressionEvaluator.Result.Valid ->
                DarkEntryAmountPreview.Valid(Money.ofMinor(result.minorUnits, currentOptions.currency))
            is EntryExpressionEvaluator.Result.Invalid ->
                DarkEntryAmountPreview.Invalid(darkExpressionErrorMessage(result.code))
        }
    }

    suspend fun submit(
        kind: DarkEntryKind,
        draft: DarkExpressionDraft,
        categoryId: CategoryId?,
        accountId: AccountId?,
        destinationAccountId: AccountId? = null,
        note: String = "",
    ): DarkEntrySubmitOutcome {
        if (!submitMutex.tryLock()) return DarkEntrySubmitOutcome.Busy
        try {
            unknownCommitMessage?.let { return DarkEntrySubmitOutcome.UnknownCommit(it) }
            if (options == null) return DarkEntrySubmitOutcome.Rejected(NOT_READY_MESSAGE)
            val money =
                when (val previewResult = preview(draft)) {
                    DarkEntryAmountPreview.Empty -> return DarkEntrySubmitOutcome.Rejected("请先输入金额")
                    is DarkEntryAmountPreview.Invalid -> return DarkEntrySubmitOutcome.Rejected(previewResult.message)
                    is DarkEntryAmountPreview.Valid -> previewResult.money
                }
            if (money.minorUnits <= 0L) return DarkEntrySubmitOutcome.Rejected("金额要大于 0")
            if (kind == DarkEntryKind.TRANSFER && accountId != null && accountId == destinationAccountId) {
                return DarkEntrySubmitOutcome.Rejected("转出和转入账户不能是同一个")
            }
            val request =
                buildRequest(kind, money, categoryId, accountId, destinationAccountId, note)
                    ?: return DarkEntrySubmitOutcome.Rejected(missingSelectionMessage(kind))
            submitting = true
            val result =
                try {
                    gateway.submit(request)
                } catch (failure: Exception) {
                    DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
                } finally {
                    submitting = false
                }
            return when (result) {
                DarkEntrySubmitResult.Success -> DarkEntrySubmitOutcome.Success
                is DarkEntrySubmitResult.Rejected -> DarkEntrySubmitOutcome.Rejected(result.message)
                is DarkEntrySubmitResult.UnknownCommit -> {
                    unknownCommitMessage = result.message
                    DarkEntrySubmitOutcome.UnknownCommit(result.message)
                }
            }
        } finally {
            submitMutex.unlock()
        }
    }

    private fun buildRequest(
        kind: DarkEntryKind,
        money: Money,
        categoryId: CategoryId?,
        accountId: AccountId?,
        destinationAccountId: AccountId?,
        note: String,
    ): DarkEntrySubmitRequest? =
        when (kind) {
            DarkEntryKind.EXPENSE ->
                if (categoryId != null && accountId != null) {
                    DarkEntrySubmitRequest.Expense(money, categoryId, accountId, note)
                } else {
                    null
                }
            DarkEntryKind.INCOME ->
                if (categoryId != null && accountId != null) {
                    DarkEntrySubmitRequest.Income(money, categoryId, accountId, note)
                } else {
                    null
                }
            DarkEntryKind.TRANSFER ->
                if (accountId != null && destinationAccountId != null && accountId != destinationAccountId) {
                    DarkEntrySubmitRequest.Transfer(money, accountId, destinationAccountId, note)
                } else {
                    null
                }
        }

    private fun missingSelectionMessage(kind: DarkEntryKind): String = if (kind == DarkEntryKind.TRANSFER) "请选择转出和转入账户" else "请选择分类和账户"
}
