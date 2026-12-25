package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.ConfirmedManualExpenseResult
import com.unifiedledger.application.ConfirmedManualIncomeResult
import com.unifiedledger.application.ConfirmedManualLendingResult
import com.unifiedledger.application.ConfirmedManualTransferResult
import com.unifiedledger.application.CounterpartyCommandResult
import com.unifiedledger.application.EntryExpressionCode
import com.unifiedledger.application.EntryExpressionEvaluator
import com.unifiedledger.application.ExplicitManualSave
import com.unifiedledger.application.ManualCollectSaveInput
import com.unifiedledger.application.ManualCollectSaveResult
import com.unifiedledger.application.ManualCollectSubmissionResult
import com.unifiedledger.application.ManualEntrySaveInput
import com.unifiedledger.application.ManualEntrySubmissionResult
import com.unifiedledger.application.ManualExpenseSaveInput
import com.unifiedledger.application.ManualExpenseSaveResult
import com.unifiedledger.application.ManualExpenseSubmissionResult
import com.unifiedledger.application.ManualIncomeSaveInput
import com.unifiedledger.application.ManualIncomeSaveResult
import com.unifiedledger.application.ManualIncomeSubmissionResult
import com.unifiedledger.application.ManualLendSaveInput
import com.unifiedledger.application.ManualLendSaveResult
import com.unifiedledger.application.ManualLendSubmissionResult
import com.unifiedledger.application.ManualLendingBehavior
import com.unifiedledger.application.ManualLendingCommitResolution
import com.unifiedledger.application.ManualLendingRequestSnapshot
import com.unifiedledger.application.ManualRefundCandidatesResult
import com.unifiedledger.application.ManualRefundReceiptCommitResolution
import com.unifiedledger.application.ManualRefundReceiptRequest
import com.unifiedledger.application.ManualRefundReceiptSubmissionResult
import com.unifiedledger.application.ManualTransferSaveInput
import com.unifiedledger.application.ManualTransferSaveResult
import com.unifiedledger.application.ManualTransferSubmissionResult
import com.unifiedledger.application.PaymentAccountOption
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.manualRefundRequestFingerprint
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CatalogViolation
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainViolation
import com.unifiedledger.domain.EntryFoundationViolation
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.ManualLendingViolation
import com.unifiedledger.domain.ManualTransferViolation
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.OrdinaryExpenseViolation
import com.unifiedledger.domain.OrdinaryIncomeViolation
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import com.unifiedledger.ui.occurredAtLocalDateText
import com.unifiedledger.ui.refundRejectionText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlin.time.Instant
import com.unifiedledger.domain.CounterpartyId as DomainCounterpartyId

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

data class DarkEntryAccountOption(
    val accountId: AccountId,
    val label: String,
)

data class DarkEntryCategoryOption(
    val categoryId: CategoryId,
    val label: String,
)

data class DarkEntryCounterpartyOption(
    val counterpartyId: DomainCounterpartyId,
    val label: String,
)

data class DarkEntryTagOption(
    val tagId: TagId,
    val label: String,
)

data class DarkEntryMerchantOption(
    val merchantId: MerchantId,
    val label: String,
)

data class DarkEntryOptions(
    val currency: CurrencyUnit,
    val accounts: List<DarkEntryAccountOption>,
    val expenseCategories: List<DarkEntryCategoryOption>,
    val incomeCategories: List<DarkEntryCategoryOption>,
    val todayText: String,
    val ledgerId: LedgerId? = null,
    val lendingAccounts: List<DarkEntryAccountOption> = emptyList(),
    val interestCategories: List<DarkEntryCategoryOption> = emptyList(),
    val counterparties: List<DarkEntryCounterpartyOption> = emptyList(),
    val activeTags: List<DarkEntryTagOption> = emptyList(),
    val activeMerchants: List<DarkEntryMerchantOption> = emptyList(),
    val refundAvailable: Boolean = false,
    val lendingAvailable: Boolean = false,
)

sealed interface DarkEntrySubmitRequest {
    val note: String

    val tagIds: Set<TagId> get() = emptySet()

    val merchantId: MerchantId? get() = null

    data class Expense(
        val amount: Money,
        val categoryId: CategoryId,
        val paymentAccountId: AccountId,
        override val note: String,
        override val tagIds: Set<TagId> = emptySet(),
        override val merchantId: MerchantId? = null,
    ) : DarkEntrySubmitRequest

    data class Income(
        val amount: Money,
        val categoryId: CategoryId,
        val receivingAccountId: AccountId,
        override val note: String,
        override val tagIds: Set<TagId> = emptySet(),
        override val merchantId: MerchantId? = null,
    ) : DarkEntrySubmitRequest

    data class Transfer(
        val amount: Money,
        val sourceAccountId: AccountId,
        val destinationAccountId: AccountId,
        override val note: String,
    ) : DarkEntrySubmitRequest

    data class Refund(
        val originalTransactionId: TransactionId,
        val amount: Money,
        val destinationAccountId: AccountId,
        val arrivedAt: Instant? = null,
    ) : DarkEntrySubmitRequest {
        override val note: String get() = ""
    }

    data class Lend(
        val counterpartyId: DomainCounterpartyId,
        val fundingAccountId: AccountId,
        val amount: Money,
        override val note: String,
        override val tagIds: Set<TagId> = emptySet(),
        override val merchantId: MerchantId? = null,
        val occurredAt: Instant? = null,
    ) : DarkEntrySubmitRequest

    data class Collect(
        val counterpartyId: DomainCounterpartyId,
        val destinationAccountId: AccountId,
        val principal: Money,
        val interest: Money,
        val interestCategoryId: CategoryId?,
        override val note: String,
        override val tagIds: Set<TagId> = emptySet(),
        override val merchantId: MerchantId? = null,
        val occurredAt: Instant? = null,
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
        val frozen: DarkEntryFrozenUnknown? = null,
    ) : DarkEntrySubmitResult
}

/**
 * The exact request identity frozen on an UnknownCommit. The controller never mints a new request
 * id while this is non-null and never retries automatically; only an explicit user re-check that
 * confirms the landing clears it. Dismissal, reset and ledger reload never release it.
 */
sealed interface DarkEntryFrozenUnknown {
    val requestId: RequestId

    data class Refund(
        override val requestId: RequestId,
        val attemptedFingerprint: String,
    ) : DarkEntryFrozenUnknown

    data class Lending(
        override val requestId: RequestId,
        val snapshot: ManualLendingRequestSnapshot,
    ) : DarkEntryFrozenUnknown
}

/**
 * Lifecycle-stable snapshot of an unresolved UnknownCommit. It is persisted through
 * `rememberSaveable` (custom Saver) and an optional ledger-scoped external store so an Activity
 * recreation or a re-opened sheet rehydrates the frozen request identity together with the draft.
 * While a snapshot is present the controller never clears the frozen state and never mints a fresh
 * request id until an explicit manual re-check confirms the landing.
 */
sealed interface DarkEntryFrozenSnapshot {
    val ledgerId: String?
    val requestId: String

    data class Refund(
        override val ledgerId: String?,
        override val requestId: String,
        val attemptedFingerprint: String,
    ) : DarkEntryFrozenSnapshot

    data class Lending(
        override val ledgerId: String?,
        override val requestId: String,
        val snapshot: ManualLendingRequestSnapshot,
    ) : DarkEntryFrozenSnapshot

    fun toFrozenUnknown(): DarkEntryFrozenUnknown? =
        when (this) {
            is Refund -> {
                if (requestId.isEmpty()) {
                    null
                } else {
                    DarkEntryFrozenUnknown.Refund(RequestId(requestId), attemptedFingerprint)
                }
            }
            is Lending -> {
                if (requestId.isEmpty()) {
                    null
                } else {
                    DarkEntryFrozenUnknown.Lending(RequestId(requestId), snapshot)
                }
            }
        }

    fun encode(): String =
        when (this) {
            is Refund ->
                listOf(
                    "R1",
                    encodeNullableField(ledgerId),
                    encodeField(requestId),
                    encodeField(attemptedFingerprint),
                ).joinToString(SNAPSHOT_FIELD_SEPARATOR)
            is Lending ->
                listOf(
                    "L1",
                    encodeNullableField(ledgerId),
                    encodeField(requestId),
                    encodeField(snapshot.ledgerId.value),
                    encodeField(snapshot.behavior.name),
                    encodeField(snapshot.counterpartyId.value),
                    encodeField(snapshot.principalAccountId.value),
                    encodeField(encodeSnapshotMoney(snapshot.amount)),
                    encodeField(encodeSnapshotMoney(snapshot.interest)),
                    encodeField(encodeSnapshotMoney(snapshot.fee)),
                    encodeSnapshotNullableMoney(snapshot.totalReceived),
                    encodeNullableField(snapshot.interestCategoryId?.value),
                    encodeField(snapshot.occurredAt.toString()),
                    encodeField(snapshot.note),
                    encodeField(
                        snapshot.tagIds
                            .map { it.value }
                            .distinct()
                            .sorted()
                            .joinToString(SNAPSHOT_LIST_SEPARATOR),
                    ),
                    encodeNullableField(snapshot.merchantId?.value),
                ).joinToString(SNAPSHOT_FIELD_SEPARATOR)
        }

    companion object {
        fun decodeOrNull(encoded: String): DarkEntryFrozenSnapshot? {
            if (encoded.isEmpty()) return null
            val parts = encoded.split(SNAPSHOT_FIELD_SEPARATOR)
            return when (parts.firstOrNull()) {
                "R1" -> {
                    if (parts.size != 4) return null
                    val ledger = decodeNullableField(parts[1]) ?: return null
                    val requestId = decodeField(parts[2]) ?: return null
                    val fingerprint = decodeField(parts[3]) ?: return null
                    if (requestId.isEmpty()) return null
                    Refund(ledgerId = ledger.value, requestId = requestId, attemptedFingerprint = fingerprint)
                }
                "L1" -> {
                    if (parts.size != 16) return null
                    val ledger = decodeNullableField(parts[1]) ?: return null
                    val requestId = decodeField(parts[2]) ?: return null
                    if (requestId.isEmpty()) return null
                    val snapshotLedgerId = decodeField(parts[3]) ?: return null
                    val behaviorText = decodeField(parts[4]) ?: return null
                    val behavior =
                        runCatching { ManualLendingBehavior.valueOf(behaviorText) }.getOrNull()
                            ?: return null
                    val counterpartyId = decodeField(parts[5]) ?: return null
                    val principalAccountId = decodeField(parts[6]) ?: return null
                    val amount = decodeSnapshotMoney(parts[7]) ?: return null
                    val interest = decodeSnapshotMoney(parts[8]) ?: return null
                    val fee = decodeSnapshotMoney(parts[9]) ?: return null
                    val totalReceived =
                        when {
                            parts[10] == SNAPSHOT_NULL_MARKER -> null
                            parts[10].startsWith(SNAPSHOT_PRESENT_PREFIX) ->
                                decodeSnapshotMoney(parts[10].substring(1)) ?: return null
                            else -> return null
                        }
                    val interestCategory = decodeNullableField(parts[11]) ?: return null
                    val occurredAtText = decodeField(parts[12]) ?: return null
                    val occurredAt = runCatching { Instant.parse(occurredAtText) }.getOrNull() ?: return null
                    val note = decodeField(parts[13]) ?: return null
                    val tagsRaw = decodeField(parts[14]) ?: return null
                    val tagIds =
                        if (tagsRaw.isEmpty()) {
                            emptySet<TagId>()
                        } else {
                            tagsRaw
                                .split(SNAPSHOT_LIST_SEPARATOR)
                                .filter { it.isNotEmpty() }
                                .map(::TagId)
                                .toSet()
                        }
                    val merchantId = decodeNullableField(parts[15]) ?: return null
                    Lending(
                        ledgerId = ledger.value,
                        requestId = requestId,
                        snapshot =
                            ManualLendingRequestSnapshot(
                                ledgerId = LedgerId(snapshotLedgerId),
                                behavior = behavior,
                                counterpartyId = DomainCounterpartyId(counterpartyId),
                                principalAccountId = AccountId(principalAccountId),
                                amount = amount,
                                interest = interest,
                                fee = fee,
                                totalReceived = totalReceived,
                                interestCategoryId = interestCategory.value?.let(::CategoryId),
                                occurredAt = occurredAt,
                                note = note,
                                tagIds = tagIds,
                                merchantId = merchantId.value?.let(::MerchantId),
                            ),
                    )
                }
                else -> null
            }
        }
    }
}

internal const val SNAPSHOT_FIELD_SEPARATOR = "|"
internal const val SNAPSHOT_LIST_SEPARATOR = "\u001F"
private const val SNAPSHOT_NULL_MARKER = "0"
private const val SNAPSHOT_PRESENT_PREFIX = "1"
private const val HEX_DIGITS = "0123456789ABCDEF"

private fun encodeField(value: String): String =
    buildString {
        for (byte in value.encodeToByteArray()) {
            val code = byte.toInt() and 0xFF
            val ch = code.toChar()
            val safe =
                ch in 'A'..'Z' ||
                    ch in 'a'..'z' ||
                    ch in '0'..'9' ||
                    ch == '-' ||
                    ch == '_' ||
                    ch == '.' ||
                    ch == ':'
            if (safe) {
                append(ch)
            } else {
                append('%')
                append(HEX_DIGITS[code ushr 4])
                append(HEX_DIGITS[code and 0x0F])
            }
        }
    }

private fun decodeField(text: String): String? {
    val bytes = ArrayList<Byte>()
    var index = 0
    while (index < text.length) {
        val ch = text[index]
        if (ch == '%') {
            if (index + 2 >= text.length) return null
            val high = hexValue(text[index + 1])
            val low = hexValue(text[index + 2])
            if (high < 0 || low < 0) return null
            bytes.add(((high shl 4) or low).toByte())
            index += 3
        } else {
            if (ch.code > 0x7F) return null
            bytes.add(ch.code.toByte())
            index += 1
        }
    }
    return runCatching {
        val result = ByteArray(bytes.size)
        for (index in bytes.indices) result[index] = bytes[index]
        result.decodeToString()
    }.getOrNull()
}

private fun hexValue(ch: Char): Int =
    when (ch) {
        in '0'..'9' -> ch - '0'
        in 'A'..'F' -> ch - 'A' + 10
        in 'a'..'f' -> ch - 'a' + 10
        else -> -1
    }

private fun encodeNullableField(value: String?): String = if (value == null) SNAPSHOT_NULL_MARKER else SNAPSHOT_PRESENT_PREFIX + encodeField(value)

private sealed interface DecodedNullableField {
    val value: String?

    data object Null : DecodedNullableField {
        override val value: String? = null
    }

    data class Present(
        override val value: String,
    ) : DecodedNullableField
}

/** Returns `null` only for malformed input; an encoded null is [DecodedNullableField.Null]. */
private fun decodeNullableField(text: String): DecodedNullableField? =
    when {
        text == SNAPSHOT_NULL_MARKER -> DecodedNullableField.Null
        text.startsWith(SNAPSHOT_PRESENT_PREFIX) ->
            decodeField(text.substring(1))?.let(DecodedNullableField::Present)
        else -> null
    }

private fun encodeSnapshotMoney(money: Money): String = "${money.minorUnits}:${money.currency.code}:${money.currency.precision}"

private fun encodeSnapshotNullableMoney(money: Money?): String =
    if (money == null) {
        SNAPSHOT_NULL_MARKER
    } else {
        SNAPSHOT_PRESENT_PREFIX + encodeField(encodeSnapshotMoney(money))
    }

private fun decodeSnapshotMoney(encoded: String): Money? {
    val raw = decodeField(encoded) ?: return null
    val parts = raw.split(':')
    if (parts.size != 3) return null
    val minorUnits = parts[0].toLongOrNull() ?: return null
    val precision = parts[2].toIntOrNull() ?: return null
    val currency = runCatching { CurrencyUnit(parts[1], precision) }.getOrNull() ?: return null
    return Money.ofMinor(minorUnits, currency)
}

internal fun DarkEntryFrozenUnknown.toSnapshot(ledgerId: LedgerId? = null): DarkEntryFrozenSnapshot =
    when (this) {
        is DarkEntryFrozenUnknown.Refund ->
            DarkEntryFrozenSnapshot.Refund(
                ledgerId = ledgerId?.value,
                requestId = requestId.value,
                attemptedFingerprint = attemptedFingerprint,
            )
        is DarkEntryFrozenUnknown.Lending ->
            DarkEntryFrozenSnapshot.Lending(
                ledgerId = (ledgerId ?: snapshot.ledgerId).value,
                requestId = requestId.value,
                snapshot = snapshot,
            )
    }

/** Optional ledger-scoped external store for the frozen UnknownCommit snapshot. */
interface DarkEntryFrozenSnapshotStore {
    fun read(ledgerId: LedgerId?): DarkEntryFrozenSnapshot?

    fun write(
        ledgerId: LedgerId?,
        snapshot: DarkEntryFrozenSnapshot?,
    )
}

/** Process-local store Wave 2 can hoist into the shell until a durable implementation is wired. */
class InMemoryDarkEntryFrozenSnapshotStore : DarkEntryFrozenSnapshotStore {
    private val byLedger = mutableMapOf<String?, DarkEntryFrozenSnapshot>()

    override fun read(ledgerId: LedgerId?): DarkEntryFrozenSnapshot? = byLedger[ledgerId?.value]

    override fun write(
        ledgerId: LedgerId?,
        snapshot: DarkEntryFrozenSnapshot?,
    ) {
        if (snapshot == null) {
            byLedger.remove(ledgerId?.value)
        } else {
            byLedger[ledgerId?.value] = snapshot
        }
    }
}

/** Result of one explicit manual unknown-commit re-check. */
sealed interface DarkEntryRecheckResult {
    data object Confirmed : DarkEntryRecheckResult

    data object SnapshotConflict : DarkEntryRecheckResult

    data object Absent : DarkEntryRecheckResult

    data object Unavailable : DarkEntryRecheckResult

    data class Failed(
        val message: String,
    ) : DarkEntryRecheckResult
}

sealed interface DarkEntryRecheckOutcome {
    data object Idle : DarkEntryRecheckOutcome

    data object Busy : DarkEntryRecheckOutcome

    data object Confirmed : DarkEntryRecheckOutcome

    data object SnapshotConflict : DarkEntryRecheckOutcome

    data object Absent : DarkEntryRecheckOutcome

    data object Unavailable : DarkEntryRecheckOutcome

    data class Failed(
        val message: String,
    ) : DarkEntryRecheckOutcome
}

sealed interface DarkCounterpartyCreateResult {
    data class Created(
        val counterpartyId: DomainCounterpartyId,
        val name: String,
    ) : DarkCounterpartyCreateResult

    data class Failed(
        val message: String,
    ) : DarkCounterpartyCreateResult
}

/** Platform-independent quick-entry write seam consumed by [DarkQuickEntrySheet]. */
interface DarkEntryGateway {
    /** True when the manual refund-receipt entry is fully wired (read + submit + recovery). */
    val refundEntryAvailable: Boolean
        get() = false

    suspend fun loadOptions(): DarkEntryOptionsResult

    suspend fun submit(request: DarkEntrySubmitRequest): DarkEntrySubmitResult

    suspend fun loadRefundCandidates(
        pageSize: Int = 20,
        pageOffset: Int = 0,
    ): ManualRefundCandidatesResult = ManualRefundCandidatesResult.Unavailable

    suspend fun recheckRefund(
        requestId: RequestId,
        attemptedFingerprint: String,
    ): DarkEntryRecheckResult = DarkEntryRecheckResult.Unavailable

    suspend fun recheckLending(
        requestId: RequestId,
        snapshot: ManualLendingRequestSnapshot,
    ): DarkEntryRecheckResult = DarkEntryRecheckResult.Unavailable

    suspend fun createCounterparty(name: String): DarkCounterpartyCreateResult = DarkCounterpartyCreateResult.Failed("当前暂不支持新建往来对象")
}

internal const val UNKNOWN_COMMIT_MESSAGE = "提交结果未确认，请到账本里核对这笔记录，不要重复提交"

internal const val NOT_READY_MESSAGE = "账本还没准备好，请稍后再试"

internal const val DARK_RECHECK_CONFIRMED_MESSAGE = "已核对：记录已确认"

internal const val DARK_RECHECK_CONFLICT_MESSAGE = "请求记录与提交内容不一致，请到账本核对"

internal const val DARK_RECHECK_ABSENT_MESSAGE = "尚未查到提交记录，请稍后再核对或到账本确认"

internal const val DARK_RECHECK_UNAVAILABLE_MESSAGE = "暂时无法核对状态，请稍后再试"

class LedgerLeaseDarkEntryGateway(
    private val leaseScope: LedgerLeaseScope,
    private val onWriteSuccess: () -> Unit,
) : DarkEntryGateway {
    override val refundEntryAvailable: Boolean
        get() =
            leaseScope.probe { facade ->
                facade.readManualRefundCandidates != null &&
                    facade.submitEntry?.hasRefundDelegate == true &&
                    facade.resolveManualRefundCommitStatus != null
            } == true

    override suspend fun loadOptions(): DarkEntryOptionsResult =
        withContext(Dispatchers.IO) {
            try {
                when (val outcome = leaseScope.leased { facade, generation -> readOptions(facade, generation) }) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> DarkEntryOptionsResult.Unavailable(NOT_READY_MESSAGE)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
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
                    when (
                        val outcome =
                            leaseScope.leased { facade, generation ->
                                if (!leaseScope.isCurrentGeneration(generation)) {
                                    DarkEntrySubmitResult.Rejected(NOT_READY_MESSAGE)
                                } else {
                                    submitInLease(facade, request)
                                }
                            }
                    ) {
                        is LeaseOutcome.Completed -> outcome.value
                        LeaseOutcome.NotReady -> DarkEntrySubmitResult.Rejected(NOT_READY_MESSAGE)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
            }
        if (result == DarkEntrySubmitResult.Success) onWriteSuccess()
        return result
    }

    override suspend fun loadRefundCandidates(
        pageSize: Int,
        pageOffset: Int,
    ): ManualRefundCandidatesResult {
        if (pageSize <= 0 || pageOffset < 0) return ManualRefundCandidatesResult.Unavailable
        return try {
            withContext(Dispatchers.IO) {
                when (
                    val outcome =
                        leaseScope.leased { facade, generation ->
                            if (!leaseScope.isCurrentGeneration(generation)) {
                                ManualRefundCandidatesResult.Unavailable
                            } else {
                                val port =
                                    facade.readManualRefundCandidates
                                        ?: return@leased ManualRefundCandidatesResult.Unavailable
                                port.readPage(facade.ledgerId, pageSize, pageOffset)
                            }
                        }
                ) {
                    is LeaseOutcome.Completed -> outcome.value
                    LeaseOutcome.NotReady -> ManualRefundCandidatesResult.Unavailable
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            ManualRefundCandidatesResult.Unavailable
        }
    }

    override suspend fun recheckRefund(
        requestId: RequestId,
        attemptedFingerprint: String,
    ): DarkEntryRecheckResult {
        val result =
            try {
                withContext(Dispatchers.IO) {
                    when (
                        val outcome =
                            leaseScope.leased { facade, generation ->
                                if (!leaseScope.isCurrentGeneration(generation)) {
                                    DarkEntryRecheckResult.Unavailable
                                } else {
                                    val resolver =
                                        facade.resolveManualRefundCommitStatus
                                            ?: return@leased DarkEntryRecheckResult.Unavailable
                                    when (resolver.resolve(facade.ledgerId, requestId, attemptedFingerprint)) {
                                        is ManualRefundReceiptCommitResolution.MatchingReceipt ->
                                            DarkEntryRecheckResult.Confirmed
                                        ManualRefundReceiptCommitResolution.SnapshotConflict ->
                                            DarkEntryRecheckResult.SnapshotConflict
                                        ManualRefundReceiptCommitResolution.Absent -> DarkEntryRecheckResult.Absent
                                        ManualRefundReceiptCommitResolution.Unavailable ->
                                            DarkEntryRecheckResult.Unavailable
                                    }
                                }
                            }
                    ) {
                        is LeaseOutcome.Completed -> outcome.value
                        LeaseOutcome.NotReady -> DarkEntryRecheckResult.Unavailable
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkEntryRecheckResult.Unavailable
            }
        if (result == DarkEntryRecheckResult.Confirmed) onWriteSuccess()
        return result
    }

    override suspend fun recheckLending(
        requestId: RequestId,
        snapshot: ManualLendingRequestSnapshot,
    ): DarkEntryRecheckResult {
        val result =
            try {
                withContext(Dispatchers.IO) {
                    when (
                        val outcome =
                            leaseScope.leased { facade, generation ->
                                if (!leaseScope.isCurrentGeneration(generation)) {
                                    DarkEntryRecheckResult.Unavailable
                                } else {
                                    val resolver =
                                        facade.resolveLendingCommitStatus
                                            ?: return@leased DarkEntryRecheckResult.Unavailable
                                    when (resolver.resolve(facade.ledgerId, requestId, snapshot)) {
                                        is ManualLendingCommitResolution.MatchingReceipt ->
                                            DarkEntryRecheckResult.Confirmed
                                        ManualLendingCommitResolution.SnapshotConflict ->
                                            DarkEntryRecheckResult.SnapshotConflict
                                        ManualLendingCommitResolution.Absent -> DarkEntryRecheckResult.Absent
                                        ManualLendingCommitResolution.Unavailable -> DarkEntryRecheckResult.Unavailable
                                    }
                                }
                            }
                    ) {
                        is LeaseOutcome.Completed -> outcome.value
                        LeaseOutcome.NotReady -> DarkEntryRecheckResult.Unavailable
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkEntryRecheckResult.Unavailable
            }
        if (result == DarkEntryRecheckResult.Confirmed) onWriteSuccess()
        return result
    }

    override suspend fun createCounterparty(name: String): DarkCounterpartyCreateResult {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return DarkCounterpartyCreateResult.Failed("名称不能为空")
        val result =
            try {
                withContext(Dispatchers.IO) {
                    when (
                        val outcome =
                            leaseScope.leased { facade, generation ->
                                if (!leaseScope.isCurrentGeneration(generation)) {
                                    DarkCounterpartyCreateResult.Failed(NOT_READY_MESSAGE)
                                } else {
                                    val commands =
                                        facade.counterpartyCommands
                                            ?: return@leased DarkCounterpartyCreateResult.Failed("当前暂不支持新建往来对象")
                                    when (val commandResult = commands.create.execute(facade.ledgerId, trimmed)) {
                                        is CounterpartyCommandResult.Created ->
                                            DarkCounterpartyCreateResult.Created(
                                                commandResult.counterparty.id,
                                                commandResult.counterparty.name,
                                            )
                                        is CounterpartyCommandResult.NoChange ->
                                            DarkCounterpartyCreateResult.Created(
                                                commandResult.counterparty.id,
                                                commandResult.counterparty.name,
                                            )
                                        is CounterpartyCommandResult.Rejected ->
                                            DarkCounterpartyCreateResult.Failed(domainViolationMessage(commandResult.violation))
                                        is CounterpartyCommandResult.Renamed,
                                        is CounterpartyCommandResult.ActiveChanged,
                                        -> DarkCounterpartyCreateResult.Failed("新建往来对象失败，请稍后再试")
                                    }
                                }
                            }
                    ) {
                        is LeaseOutcome.Completed -> outcome.value
                        LeaseOutcome.NotReady -> DarkCounterpartyCreateResult.Failed(NOT_READY_MESSAGE)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkCounterpartyCreateResult.Failed("新建往来对象失败，请稍后再试")
            }
        if (result is DarkCounterpartyCreateResult.Created) onWriteSuccess()
        return result
    }

    private fun readOptions(
        facade: P503LedgerFacade,
        generation: Int,
    ): DarkEntryOptionsResult {
        if (!leaseScope.isCurrentGeneration(generation)) return DarkEntryOptionsResult.Unavailable(NOT_READY_MESSAGE)
        val expenseOptions = facade.optionsProvider.queryOptions()
        val incomeOptions = facade.incomeOptionsProvider.queryOptions()
        val transferOptions = facade.transferOptionsProvider.queryOptions()
        val lendingOptions = facade.lendingOptionsProvider.queryOptions()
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
        lendingOptions.ownedAssetAccounts.forEach(::addAccount)

        val lendingAccounts =
            lendingOptions.ownedAssetAccounts
                .distinctBy { it.accountId }
                .map { DarkEntryAccountOption(it.accountId, it.label) }
        val interestCategories =
            lendingOptions.interestCategories.map { DarkEntryCategoryOption(it.categoryId, it.label) }
        val counterparties =
            lendingOptions.counterparties
                .filter { it.active }
                .map { DarkEntryCounterpartyOption(it.counterpartyId, it.name) }
        val selectionOptions = facade.tagMerchantSelectionOptions()
        val activeTags =
            selectionOptions?.tags.orEmpty().map { DarkEntryTagOption(TagId(it.id), it.name) }
        val activeMerchants =
            selectionOptions?.merchants.orEmpty().map { DarkEntryMerchantOption(MerchantId(it.id), it.name) }
        val refundAvailable =
            facade.readManualRefundCandidates != null &&
                facade.submitEntry?.hasRefundDelegate == true &&
                facade.resolveManualRefundCommitStatus != null
        val lendingAvailable =
            facade.submitEntry != null &&
                facade.lendingRequestIdSource != null &&
                facade.resolveLendingCommitStatus != null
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
                ledgerId = facade.ledgerId,
                lendingAccounts = lendingAccounts,
                interestCategories = interestCategories,
                counterparties = counterparties,
                activeTags = activeTags,
                activeMerchants = activeMerchants,
                refundAvailable = refundAvailable,
                lendingAvailable = lendingAvailable,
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
                        tagIds = request.tagIds,
                        merchantId = request.merchantId,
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
                        tagIds = request.tagIds,
                        merchantId = request.merchantId,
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
            is DarkEntrySubmitRequest.Refund -> {
                if (!submit.hasRefundDelegate) {
                    return DarkEntrySubmitResult.Rejected("当前暂不支持退款到账，请稍后再试")
                }
                val requestId = facade.requestIdSource.next()
                val refundRequest =
                    ManualRefundReceiptRequest(
                        ledgerId = facade.ledgerId,
                        requestId = requestId,
                        originalTransactionId = request.originalTransactionId,
                        amount = request.amount,
                        destinationAccountId = request.destinationAccountId,
                        arrivedAt = request.arrivedAt ?: now,
                        confirmedAt = now,
                    )
                val fingerprint = manualRefundRequestFingerprint(refundRequest)
                mapRefundResult(
                    submit.submit(ManualEntrySaveInput.RefundReceipt(refundRequest)),
                    requestId = requestId,
                    attemptedFingerprint = fingerprint,
                )
            }
            is DarkEntrySubmitRequest.Lend -> {
                val requestIdSource =
                    facade.lendingRequestIdSource
                        ?: return DarkEntrySubmitResult.Rejected("当前暂不支持借贷记账，请稍后再试")
                val requestId = requestIdSource.next()
                val occurredAt = request.occurredAt ?: now
                val input =
                    ManualLendSaveInput(
                        ledgerId = facade.ledgerId,
                        requestId = requestId,
                        counterpartyId = request.counterpartyId,
                        fundingAccountId = request.fundingAccountId,
                        amount = request.amount,
                        occurredAt = occurredAt,
                        note = request.note,
                        createdAt = now,
                        tagIds = request.tagIds,
                        merchantId = request.merchantId,
                        confirmation = ExplicitManualSave,
                    )
                val zero = Money.ofMinor(0L, request.amount.currency)
                val snapshot =
                    ManualLendingRequestSnapshot(
                        ledgerId = facade.ledgerId,
                        behavior = ManualLendingBehavior.LEND,
                        counterpartyId = request.counterpartyId,
                        principalAccountId = request.fundingAccountId,
                        amount = request.amount,
                        interest = zero,
                        fee = zero,
                        totalReceived = null,
                        interestCategoryId = null,
                        occurredAt = occurredAt,
                        note = request.note,
                        tagIds = request.tagIds,
                        merchantId = request.merchantId,
                    )
                mapLendingResult(
                    result = submit.submit(ManualEntrySaveInput.Lend(input)),
                    frozen = DarkEntryFrozenUnknown.Lending(requestId, snapshot),
                )
            }
            is DarkEntrySubmitRequest.Collect -> {
                val requestIdSource =
                    facade.lendingRequestIdSource
                        ?: return DarkEntrySubmitResult.Rejected("当前暂不支持借贷记账，请稍后再试")
                val interestCategoryId =
                    request.interestCategoryId
                        ?: return DarkEntrySubmitResult.Rejected("请选择利息分类")
                val totalMinor =
                    checkedAddMinor(request.principal.minorUnits, request.interest.minorUnits)
                        ?: return DarkEntrySubmitResult.Rejected("金额太大了")
                val totalReceived = Money.ofMinor(totalMinor, request.principal.currency)
                val requestId = requestIdSource.next()
                val occurredAt = request.occurredAt ?: now
                val input =
                    ManualCollectSaveInput(
                        ledgerId = facade.ledgerId,
                        requestId = requestId,
                        counterpartyId = request.counterpartyId,
                        destinationAccountId = request.destinationAccountId,
                        totalReceived = totalReceived,
                        principal = request.principal,
                        interest = request.interest,
                        interestCategoryId = interestCategoryId,
                        occurredAt = occurredAt,
                        note = request.note,
                        createdAt = now,
                        tagIds = request.tagIds,
                        merchantId = request.merchantId,
                        confirmation = ExplicitManualSave,
                    )
                val snapshot =
                    ManualLendingRequestSnapshot(
                        ledgerId = facade.ledgerId,
                        behavior = ManualLendingBehavior.COLLECT,
                        counterpartyId = request.counterpartyId,
                        principalAccountId = request.destinationAccountId,
                        amount = request.principal,
                        interest = request.interest,
                        fee = Money.ofMinor(0L, request.principal.currency),
                        totalReceived = totalReceived,
                        interestCategoryId = interestCategoryId,
                        occurredAt = occurredAt,
                        note = request.note,
                        tagIds = request.tagIds,
                        merchantId = request.merchantId,
                    )
                mapLendingResult(
                    result = submit.submit(ManualEntrySaveInput.Collect(input)),
                    frozen = DarkEntryFrozenUnknown.Lending(requestId, snapshot),
                )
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

    private fun mapRefundResult(
        result: ManualEntrySubmissionResult,
        requestId: RequestId,
        attemptedFingerprint: String,
    ): DarkEntrySubmitResult {
        val refund =
            (result as? ManualEntrySubmissionResult.RefundReceipt)?.result
                ?: return DarkEntrySubmitResult.Rejected("退款提交未成功，请稍后重试")
        return when (refund) {
            is ManualRefundReceiptSubmissionResult.Created,
            is ManualRefundReceiptSubmissionResult.Replayed,
            is ManualRefundReceiptSubmissionResult.Recovered,
            -> DarkEntrySubmitResult.Success
            is ManualRefundReceiptSubmissionResult.Rejected ->
                DarkEntrySubmitResult.Rejected(refundRejectionText(refund.code))
            ManualRefundReceiptSubmissionResult.InfrastructureFailure ->
                DarkEntrySubmitResult.Rejected("退款保存失败，请稍后重试")
            ManualRefundReceiptSubmissionResult.UnknownCommit ->
                DarkEntrySubmitResult.UnknownCommit(
                    UNKNOWN_COMMIT_MESSAGE,
                    DarkEntryFrozenUnknown.Refund(requestId, attemptedFingerprint),
                )
        }
    }

    private fun mapLendingResult(
        result: ManualEntrySubmissionResult,
        frozen: DarkEntryFrozenUnknown,
    ): DarkEntrySubmitResult =
        when (result) {
            is ManualEntrySubmissionResult.Lend ->
                when (val lend = result.result) {
                    is ManualLendSubmissionResult.Application ->
                        when (val save = lend.result) {
                            is ManualLendSaveResult.InvalidInput ->
                                DarkEntrySubmitResult.Rejected("请先把往来对象、账户和金额填好")
                            is ManualLendSaveResult.Executed ->
                                mapConfirmedLending(save.result)
                        }
                    is ManualLendSubmissionResult.Recovered -> DarkEntrySubmitResult.Success
                    ManualLendSubmissionResult.InfrastructureFailure ->
                        DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
                    ManualLendSubmissionResult.UnknownCommit ->
                        DarkEntrySubmitResult.UnknownCommit(UNKNOWN_COMMIT_MESSAGE, frozen)
                }
            is ManualEntrySubmissionResult.Collect ->
                when (val collect = result.result) {
                    is ManualCollectSubmissionResult.Application ->
                        when (val save = collect.result) {
                            is ManualCollectSaveResult.InvalidInput ->
                                DarkEntrySubmitResult.Rejected("请先把往来对象、账户、本金和利息分类填好")
                            is ManualCollectSaveResult.Executed ->
                                mapConfirmedLending(save.result)
                        }
                    is ManualCollectSubmissionResult.Recovered -> DarkEntrySubmitResult.Success
                    ManualCollectSubmissionResult.InfrastructureFailure ->
                        DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
                    ManualCollectSubmissionResult.UnknownCommit ->
                        DarkEntrySubmitResult.UnknownCommit(UNKNOWN_COMMIT_MESSAGE, frozen)
                }
            else -> DarkEntrySubmitResult.Rejected("这里只能记支出、收入、借出或收回")
        }

    private fun mapConfirmedLending(result: ConfirmedManualLendingResult): DarkEntrySubmitResult =
        when (result) {
            is ConfirmedManualLendingResult.Created,
            is ConfirmedManualLendingResult.NoChange,
            -> DarkEntrySubmitResult.Success
            is ConfirmedManualLendingResult.RequestIdentityConflict ->
                DarkEntrySubmitResult.Rejected("这笔账之前已经提交过，请到账本里确认")
            is ConfirmedManualLendingResult.Rejected ->
                DarkEntrySubmitResult.Rejected(domainViolationMessage(result.violation))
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
}

private fun checkedAddMinor(
    left: Long,
    right: Long,
): Long? {
    if (right > 0 && left > Long.MAX_VALUE - right) return null
    if (right < 0 && left < Long.MIN_VALUE - right) return null
    return left + right
}

internal fun domainViolationMessage(violation: DomainViolation): String =
    when (violation) {
        OrdinaryExpenseViolation.AmountMustBePositive,
        OrdinaryIncomeViolation.AmountMustBePositive,
        ManualTransferViolation.TransferAmountMustBePositive,
        ManualLendingViolation.LendingAmountMustBePositive,
        -> "金额要大于 0"
        EntryFoundationViolation.NoteTooLong -> "备注太长了"
        ManualTransferViolation.TransferSameAccount -> "转出和转入账户不能是同一个"
        ManualTransferViolation.TransferFeeMustNotBeNegative -> "手续费不能是负数"
        ManualLendingViolation.LendingCounterpartyNotFound -> "请选择有效的往来对象"
        ManualLendingViolation.LendingAccountNotEligible -> "请选择本人名下的资产账户"
        ManualLendingViolation.LendingPrincipalExceedsBalance -> "收回本金超过未收回余额"
        ManualLendingViolation.LendingInterestCategoryRequired -> "请选择利息分类"
        ManualLendingViolation.LendingTotalMustBePositive -> "收回总额要大于 0"
        ManualLendingViolation.LendingBackdatedNotAllowed -> "记录时间不能早于当前"
        ManualLendingViolation.LendingComponentsMismatch -> "本金与利息对不上，请检查"
        ManualLendingViolation.LendingFeeMustBeZero -> "借贷手续费必须为 0"
        ManualLendingViolation.LendingBehaviorNotSupported -> "当前暂不支持该借贷操作"
        CatalogViolation.CatalogNameEmpty -> "名称不能为空"
        CatalogViolation.CatalogNameTooLong -> "名称过长（最多 64 个字符）"
        CatalogViolation.CatalogNameInvalid -> "名称包含不可用字符"
        CatalogViolation.CatalogNameConflict -> "名称已存在，请换一个"
        else -> "这笔账没有保存成功，请检查填写内容"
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
    val prefillOriginalTransactionId: TransactionId? = null,
    val prefillCounterpartyId: DomainCounterpartyId? = null,
    initialFrozenSnapshot: DarkEntryFrozenSnapshot? = null,
    private val frozenSnapshotStore: DarkEntryFrozenSnapshotStore? = null,
    private val onFrozenSnapshotChanged: (DarkEntryFrozenSnapshot?) -> Unit = {},
) {
    var options by mutableStateOf<DarkEntryOptions?>(null)
        private set
    var loading by mutableStateOf(false)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var submitting by mutableStateOf(false)
        private set
    var rechecking by mutableStateOf(false)
        private set
    var unknownCommitMessage by mutableStateOf<String?>(null)
        private set
    var frozenUnknown by mutableStateOf<DarkEntryFrozenUnknown?>(null)
        private set
    var recheckMessage by mutableStateOf<String?>(null)
        private set

    private val submitMutex = Mutex()
    private val recheckMutex = Mutex()
    private var frozenLedgerId: LedgerId? = null

    init {
        restoreFrozenSnapshot(initialFrozenSnapshot)
    }

    val isSubmitting: Boolean
        get() = submitting

    /** True whenever an unresolved submission must block dismissal and reset. */
    val hasUnknownCommit: Boolean
        get() = frozenUnknown != null || unknownCommitMessage != null

    /** Unified dismissal predicate for toolbar close, cancel and reset affordances. */
    val canDismiss: Boolean
        get() = !submitting && !hasUnknownCommit

    val frozenSnapshot: DarkEntryFrozenSnapshot?
        get() = frozenUnknown?.toSnapshot(frozenLedgerId)

    /**
     * Rehydrates a filtered frozen snapshot without minting any request id. Idempotent: an existing
     * frozen identity is never overwritten by a late restore.
     */
    fun restoreFrozenSnapshot(snapshot: DarkEntryFrozenSnapshot?) {
        val frozen = snapshot?.toFrozenUnknown() ?: return
        if (frozenUnknown != null) return
        frozenUnknown = frozen
        frozenLedgerId = snapshot.ledgerId?.let(::LedgerId)
        unknownCommitMessage = UNKNOWN_COMMIT_MESSAGE
        recheckMessage = null
    }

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
            is DarkEntryOptionsResult.Loaded -> {
                options = result.options
                if (frozenUnknown == null) {
                    frozenSnapshotStore?.read(result.options.ledgerId)?.let(::restoreFrozenSnapshot)
                }
            }
            is DarkEntryOptionsResult.Unavailable -> loadError = result.message
        }
        return result
    }

    /** Reloads the current account/category options after the catalog changed elsewhere. */
    suspend fun reload(): DarkEntryOptionsResult = load()

    /**
     * Clears every controller state for an explicit ledger switch or a fresh sheet. An unresolved
     * UnknownCommit keeps the controller locked: frozen identity is never dropped by reset.
     */
    fun reset() {
        if (!canDismiss || rechecking) return
        options = null
        loading = false
        loadError = null
        clearFrozenState()
    }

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

    /** Preview alias for the optional COLLECT interest input; blank reads as a real 0.00. */
    fun previewInterest(draft: DarkExpressionDraft): DarkEntryAmountPreview {
        val currentOptions =
            options
                ?: return DarkEntryAmountPreview.Invalid(NOT_READY_MESSAGE)
        if (draft.expression.isBlank()) {
            return DarkEntryAmountPreview.Valid(Money.ofMinor(0L, currentOptions.currency))
        }
        return preview(draft)
    }

    suspend fun submit(
        kind: DarkEntryKind,
        draft: DarkExpressionDraft,
        categoryId: CategoryId?,
        accountId: AccountId?,
        destinationAccountId: AccountId? = null,
        note: String = "",
        originalTransactionId: TransactionId? = null,
        arrivedAt: Instant? = null,
        counterpartyId: DomainCounterpartyId? = null,
        interestDraft: DarkExpressionDraft = DarkExpressionDraft(),
        interestCategoryId: CategoryId? = null,
        tagIds: Set<TagId> = emptySet(),
        merchantId: MerchantId? = null,
        refundRemainingMinorUnits: Long? = null,
    ): DarkEntrySubmitOutcome {
        if (!submitMutex.tryLock()) return DarkEntrySubmitOutcome.Busy
        try {
            unknownCommitMessage?.let { return DarkEntrySubmitOutcome.UnknownCommit(it) }
            if (rechecking) return DarkEntrySubmitOutcome.Busy
            val currentOptions = options ?: return DarkEntrySubmitOutcome.Rejected(NOT_READY_MESSAGE)
            if (kind == DarkEntryKind.REFUND && !currentOptions.refundAvailable) {
                return DarkEntrySubmitOutcome.Rejected("当前暂不支持退款到账，请稍后再试")
            }
            if ((kind == DarkEntryKind.LEND || kind == DarkEntryKind.COLLECT) && !currentOptions.lendingAvailable) {
                return DarkEntrySubmitOutcome.Rejected("当前暂不支持借贷记账，请稍后再试")
            }
            val money =
                when (val previewResult = preview(draft)) {
                    DarkEntryAmountPreview.Empty -> return DarkEntrySubmitOutcome.Rejected("请先输入金额")
                    is DarkEntryAmountPreview.Invalid -> return DarkEntrySubmitOutcome.Rejected(previewResult.message)
                    is DarkEntryAmountPreview.Valid -> previewResult.money
                }
            if (money.minorUnits <= 0L) return DarkEntrySubmitOutcome.Rejected("金额要大于 0")
            val request =
                when (kind) {
                    DarkEntryKind.EXPENSE -> {
                        if (categoryId == null || accountId == null) {
                            return DarkEntrySubmitOutcome.Rejected("请选择分类和账户")
                        }
                        DarkEntrySubmitRequest.Expense(money, categoryId, accountId, note, tagIds, merchantId)
                    }
                    DarkEntryKind.INCOME -> {
                        if (categoryId == null || accountId == null) {
                            return DarkEntrySubmitOutcome.Rejected("请选择分类和账户")
                        }
                        DarkEntrySubmitRequest.Income(money, categoryId, accountId, note, tagIds, merchantId)
                    }
                    DarkEntryKind.TRANSFER -> {
                        if (accountId == null || destinationAccountId == null) {
                            return DarkEntrySubmitOutcome.Rejected("请选择转出和转入账户")
                        }
                        if (accountId == destinationAccountId) {
                            return DarkEntrySubmitOutcome.Rejected("转出和转入账户不能是同一个")
                        }
                        DarkEntrySubmitRequest.Transfer(money, accountId, destinationAccountId, note)
                    }
                    DarkEntryKind.REFUND -> {
                        val original =
                            originalTransactionId ?: prefillOriginalTransactionId
                                ?: return DarkEntrySubmitOutcome.Rejected("请选择要退款的支出")
                        val destination =
                            destinationAccountId ?: accountId
                                ?: return DarkEntrySubmitOutcome.Rejected("请选择到账账户")
                        if (!isSelectableAccount(currentOptions, destination)) {
                            return DarkEntrySubmitOutcome.Rejected("请选择本人名下的有效到账账户")
                        }
                        if (refundRemainingMinorUnits != null) {
                            if (refundRemainingMinorUnits <= 0L) {
                                return DarkEntrySubmitOutcome.Rejected("原交易已无可退金额")
                            }
                            if (money.minorUnits > refundRemainingMinorUnits) {
                                return DarkEntrySubmitOutcome.Rejected("退款金额超过剩余可退金额")
                            }
                        }
                        DarkEntrySubmitRequest.Refund(original, money, destination, arrivedAt)
                    }
                    DarkEntryKind.LEND -> {
                        val counterparty =
                            counterpartyId ?: prefillCounterpartyId
                                ?: return DarkEntrySubmitOutcome.Rejected("请选择往来对象")
                        val funding =
                            accountId
                                ?: return DarkEntrySubmitOutcome.Rejected("请选择借出账户")
                        if (!isSelectableAccount(currentOptions, funding)) {
                            return DarkEntrySubmitOutcome.Rejected("请选择本人名下的资产账户")
                        }
                        DarkEntrySubmitRequest.Lend(
                            counterpartyId = counterparty,
                            fundingAccountId = funding,
                            amount = money,
                            note = note,
                            tagIds = tagIds,
                            merchantId = merchantId,
                            occurredAt = arrivedAt,
                        )
                    }
                    DarkEntryKind.COLLECT -> {
                        val counterparty =
                            counterpartyId ?: prefillCounterpartyId
                                ?: return DarkEntrySubmitOutcome.Rejected("请选择往来对象")
                        val destination =
                            destinationAccountId ?: accountId
                                ?: return DarkEntrySubmitOutcome.Rejected("请选择收回账户")
                        if (!isSelectableAccount(currentOptions, destination)) {
                            return DarkEntrySubmitOutcome.Rejected("请选择本人名下的资产账户")
                        }
                        val interest =
                            when (val parsedInterest = parseInterest(currentOptions, interestDraft)) {
                                is InterestParse.Invalid -> return DarkEntrySubmitOutcome.Rejected(parsedInterest.message)
                                is InterestParse.Valid -> parsedInterest.money
                            }
                        if (interest.minorUnits < 0L) return DarkEntrySubmitOutcome.Rejected("利息不能是负数")
                        val selectedInterestCategory =
                            interestCategoryId ?: return DarkEntrySubmitOutcome.Rejected("请选择利息分类")
                        if (
                            currentOptions.interestCategories.isNotEmpty() &&
                            currentOptions.interestCategories.none { it.categoryId == selectedInterestCategory }
                        ) {
                            return DarkEntrySubmitOutcome.Rejected("请选择有效的利息分类")
                        }
                        if (checkedAddMinor(money.minorUnits, interest.minorUnits) == null) {
                            return DarkEntrySubmitOutcome.Rejected("金额太大了")
                        }
                        DarkEntrySubmitRequest.Collect(
                            counterpartyId = counterparty,
                            destinationAccountId = destination,
                            principal = money,
                            interest = interest,
                            interestCategoryId = selectedInterestCategory,
                            note = note,
                            tagIds = tagIds,
                            merchantId = merchantId,
                            occurredAt = arrivedAt,
                        )
                    }
                }
            submitting = true
            val result =
                try {
                    gateway.submit(request)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
                } finally {
                    submitting = false
                }
            return when (result) {
                DarkEntrySubmitResult.Success -> DarkEntrySubmitOutcome.Success
                is DarkEntrySubmitResult.Rejected -> DarkEntrySubmitOutcome.Rejected(result.message)
                is DarkEntrySubmitResult.UnknownCommit -> {
                    result.frozen?.let { frozen ->
                        recordFrozen(frozen = frozen, ledgerId = currentOptions.ledgerId)
                    }
                    unknownCommitMessage = result.message
                    DarkEntrySubmitOutcome.UnknownCommit(result.message)
                }
            }
        } finally {
            submitMutex.unlock()
        }
    }

    /**
     * Explicit manual re-check of a frozen UnknownCommit. Never mints a request id and never
     * retries the write; only a confirmed receipt clears the frozen state.
     */
    suspend fun recheckUnknown(): DarkEntryRecheckOutcome {
        if (!recheckMutex.tryLock()) return DarkEntryRecheckOutcome.Busy
        try {
            if (submitting) return DarkEntryRecheckOutcome.Busy
            val frozen = frozenUnknown ?: return DarkEntryRecheckOutcome.Idle
            rechecking = true
            recheckMessage = null
            val result =
                try {
                    when (frozen) {
                        is DarkEntryFrozenUnknown.Refund ->
                            gateway.recheckRefund(frozen.requestId, frozen.attemptedFingerprint)
                        is DarkEntryFrozenUnknown.Lending ->
                            gateway.recheckLending(frozen.requestId, frozen.snapshot)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    DarkEntryRecheckResult.Unavailable
                } finally {
                    rechecking = false
                }
            return when (result) {
                DarkEntryRecheckResult.Confirmed -> {
                    clearFrozenState()
                    recheckMessage = DARK_RECHECK_CONFIRMED_MESSAGE
                    DarkEntryRecheckOutcome.Confirmed
                }
                DarkEntryRecheckResult.SnapshotConflict -> {
                    recheckMessage = DARK_RECHECK_CONFLICT_MESSAGE
                    DarkEntryRecheckOutcome.SnapshotConflict
                }
                DarkEntryRecheckResult.Absent -> {
                    recheckMessage = DARK_RECHECK_ABSENT_MESSAGE
                    DarkEntryRecheckOutcome.Absent
                }
                DarkEntryRecheckResult.Unavailable -> {
                    recheckMessage = DARK_RECHECK_UNAVAILABLE_MESSAGE
                    DarkEntryRecheckOutcome.Unavailable
                }
                is DarkEntryRecheckResult.Failed -> {
                    recheckMessage = result.message
                    DarkEntryRecheckOutcome.Failed(result.message)
                }
            }
        } finally {
            recheckMutex.unlock()
        }
    }

    /**
     * Banner dismissal. Only a non-frozen UnknownCommit notice may be acknowledged here; a frozen
     * refund/lending identity is NEVER cleared by dismissal and can only be released by a manual
     * re-check that confirms the landing.
     */
    fun dismissUnknownCommit() {
        if (frozenUnknown != null) return
        if (submitting || rechecking) return
        clearFrozenState()
    }

    suspend fun loadRefundCandidates(
        pageSize: Int = 20,
        pageOffset: Int = 0,
    ): ManualRefundCandidatesResult =
        try {
            gateway.loadRefundCandidates(pageSize, pageOffset)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            ManualRefundCandidatesResult.Unavailable
        }

    suspend fun createCounterparty(name: String): DarkCounterpartyCreateResult =
        try {
            gateway.createCounterparty(name)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            DarkCounterpartyCreateResult.Failed("新建往来对象失败，请稍后再试")
        }

    private fun recordFrozen(
        frozen: DarkEntryFrozenUnknown,
        ledgerId: LedgerId?,
    ) {
        val effectiveLedger =
            ledgerId
                ?: when (frozen) {
                    is DarkEntryFrozenUnknown.Refund -> frozenLedgerId
                    is DarkEntryFrozenUnknown.Lending -> frozen.snapshot.ledgerId
                }
        frozenUnknown = frozen
        frozenLedgerId = effectiveLedger
        val snapshot = frozen.toSnapshot(effectiveLedger)
        onFrozenSnapshotChanged(snapshot)
        frozenSnapshotStore?.write(effectiveLedger, snapshot)
    }

    private fun clearFrozenState() {
        val ledgerId = frozenLedgerId
        val hadFrozen = frozenUnknown != null
        frozenUnknown = null
        unknownCommitMessage = null
        recheckMessage = null
        frozenLedgerId = null
        if (hadFrozen) {
            onFrozenSnapshotChanged(null)
            frozenSnapshotStore?.write(ledgerId, null)
        }
    }

    private fun isSelectableAccount(
        currentOptions: DarkEntryOptions,
        accountId: AccountId,
    ): Boolean {
        val pool = (currentOptions.accounts + currentOptions.lendingAccounts).distinctBy { it.accountId }
        return pool.isEmpty() || pool.any { it.accountId == accountId }
    }

    private sealed interface InterestParse {
        data class Valid(
            val money: Money,
        ) : InterestParse

        data class Invalid(
            val message: String,
        ) : InterestParse
    }

    private fun parseInterest(
        currentOptions: DarkEntryOptions,
        draft: DarkExpressionDraft,
    ): InterestParse {
        if (draft.expression.isBlank()) {
            return InterestParse.Valid(Money.ofMinor(0L, currentOptions.currency))
        }
        return when (val result = draft.evaluate(currentOptions.currency, evaluator)) {
            is EntryExpressionEvaluator.Result.Valid ->
                if (result.minorUnits < 0L) {
                    InterestParse.Invalid("利息不能是负数")
                } else {
                    InterestParse.Valid(Money.ofMinor(result.minorUnits, currentOptions.currency))
                }
            is EntryExpressionEvaluator.Result.Invalid ->
                InterestParse.Invalid(darkExpressionErrorMessage(result.code))
        }
    }
}
