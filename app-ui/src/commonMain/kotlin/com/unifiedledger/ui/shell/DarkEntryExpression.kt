package com.unifiedledger.ui.shell

import com.unifiedledger.application.EntryExpressionCode
import com.unifiedledger.application.EntryExpressionEvaluator
import com.unifiedledger.domain.CurrencyUnit

enum class DarkEntryKind(
    val label: String,
) {
    EXPENSE("支出"),
    INCOME("收入"),
    TRANSFER("转账"),
    REFUND("退款"),
    LEND("借出"),
    COLLECT("收回"),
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
