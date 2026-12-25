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
    LEFT_PAREN("("),
    RIGHT_PAREN(")"),
    DELETE("DEL"),
    CLEAR("清零"),
    ;

    val isDigit: Boolean get() = symbol?.let { it in '0'..'9' } == true

    val isOperator: Boolean
        get() = symbol == '+' || symbol == '-' || symbol == '×' || symbol == '÷'

    val isParen: Boolean
        get() = this == LEFT_PAREN || this == RIGHT_PAREN
}

/**
 * Pure expression-input state for the quick-entry calculator keypad. It only shapes the input
 * (no math here); every calculation and validation is delegated to [EntryExpressionEvaluator].
 */
data class DarkExpressionDraft(
    val expression: String = "",
) {
    val displayExpression: String get() = darkDisplayExpression(expression)

    fun press(key: DarkExpressionKey): DarkExpressionDraft =
        when {
            key.isDigit -> appendDigit(checkNotNull(key.symbol))
            key == DarkExpressionKey.DECIMAL -> appendDecimal()
            key.isOperator -> appendOperator(checkNotNull(key.symbol))
            key == DarkExpressionKey.LEFT_PAREN -> appendLeftParen()
            key == DarkExpressionKey.RIGHT_PAREN -> appendRightParen()
            key == DarkExpressionKey.DELETE -> deleteLast()
            key == DarkExpressionKey.CLEAR -> clear()
            else -> this
        }

    fun deleteLast(): DarkExpressionDraft = if (expression.isEmpty()) this else copy(expression = expression.dropLast(1))

    fun clear(): DarkExpressionDraft = EMPTY

    /** Applies a hardware-keyboard or pasted expression; `null` when its characters are invalid. */
    fun replaceFromInput(
        raw: String,
        maxLength: Int = DARK_MATH_INPUT_MAX_LENGTH,
    ): DarkExpressionDraft? = normalizeMathInput(raw, maxLength)?.let { DarkExpressionDraft(it) }

    fun evaluate(
        currency: CurrencyUnit,
        evaluator: EntryExpressionEvaluator = EntryExpressionEvaluator(),
    ): EntryExpressionEvaluator.Result = evaluator.evaluate(expression, currency)

    private fun appendDigit(digit: Char): DarkExpressionDraft {
        if (expression.endsWith(')')) return this
        val operand = currentOperand()
        val dotIndex = operand.indexOf('.')
        if (dotIndex >= 0 && operand.length - dotIndex - 1 >= MAX_FRACTION_DIGITS) return this
        if (operand == "0") {
            return copy(expression = expression.dropLast(1) + digit)
        }
        return copy(expression = expression + digit)
    }

    private fun appendDecimal(): DarkExpressionDraft {
        if (expression.endsWith(')')) return this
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
        if (last == '(') return this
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

    private fun appendLeftParen(): DarkExpressionDraft {
        if (expression.isEmpty()) return copy(expression = "(")
        val last = expression.last()
        if (last == '(' || last in OPERATORS) {
            if (openParenDepth() >= MAX_PAREN_DEPTH) return this
            return copy(expression = expression + "(")
        }
        return this
    }

    private fun appendRightParen(): DarkExpressionDraft {
        val last = expression.lastOrNull() ?: return this
        if (last != ')' && last !in '0'..'9') return this
        if (openParenDepth() <= 0) return this
        return copy(expression = expression + ")")
    }

    private fun openParenDepth(): Int = expression.count { it == '(' } - expression.count { it == ')' }

    private fun currentOperand(): String {
        val boundary = expression.indexOfLast { it in OPERAND_BOUNDARIES }
        return if (boundary < 0) expression else expression.substring(boundary + 1)
    }

    companion object {
        private const val MAX_FRACTION_DIGITS = 2
        private const val MAX_PAREN_DEPTH = 8
        private val OPERATORS = setOf('+', '-', '×', '÷')
        private val OPERAND_BOUNDARIES = OPERATORS + setOf('(', ')')
        val EMPTY = DarkExpressionDraft()
    }
}

/** Folds the ASCII expression operators into the display glyphs shown in the field. */
internal fun darkDisplayExpression(expression: String): String =
    expression
        .replace('-', '−')
        .replace('*', '×')
        .replace('/', '÷')

/**
 * True when [expression] is a well-formed prefix that only needs more input to become valid
 * (a trailing operator, a trailing decimal point, or an unclosed parenthesis). Such expressions
 * stay editable with a subtle pending state instead of reading as an error.
 */
internal fun darkExpressionIsIncomplete(expression: String): Boolean {
    if (expression.isEmpty()) return false
    var depth = 0
    for (character in expression) {
        when (character) {
            '(' -> depth++
            ')' -> {
                depth--
                if (depth < 0) return false
            }
        }
    }
    if (depth > 0) return true
    val last = expression.last()
    return last in setOf('+', '-', '×', '÷', '*', '/', '(', '.')
}

internal fun darkExpressionErrorMessage(code: EntryExpressionCode): String =
    when (code) {
        EntryExpressionCode.Invalid -> "算式还没写完，或者格式不对"
        EntryExpressionCode.DivideByZero -> "不能除以 0"
        EntryExpressionCode.Overflow -> "金额太大了"
        EntryExpressionCode.NonCurrencyPrecision -> "这个结果无法精确到分（例如 10÷3）"
        EntryExpressionCode.NegativeResult -> "结果不能是负数"
    }
