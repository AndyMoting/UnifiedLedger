package com.unifiedledger.application

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/*
 * B16 (T18 B16-18-03) future optional LLM authorization contract.
 *
 * Live network access is compile-time disabled until separately approved by the user. This
 * file contains no HTTP/network implementation: only the consent state machine, strict
 * context-minimization allowlist, human-readable preview, gateway contract, response
 * validator, and local-truth fallback. The only gateway implementation for now lives in tests.
 */

const val OPTIONAL_LLM_LIVE_NETWORK_ENABLED: Boolean = false
const val OPTIONAL_LLM_STATUS_BANNER: String = "可选智能增强未启用：当前仅使用本地离线规则，不连接外部服务，也不发送账本数据。"

enum class LlmConsentState {
    DISABLED_DEFAULT,
    PREVIEW_PENDING,
    AUTHORIZED_ONCE,
    REVOKED,
}

/** Privacy-safe fields that may be sent only when explicitly included in the allowlist. */
enum class LlmContextField(
    val wireKey: String,
) {
    PERIOD_KEY("period_key"),
    CURRENCY_CODE("currency_code"),
    BUDGET_LIMIT_MINOR("budget_limit_minor"),
    NET_EXPENSE_MINOR("net_expense_minor"),
    BUDGET_REMAINING_MINOR("budget_remaining_minor"),
    BUDGET_OVERSPENT_MINOR("budget_overspent_minor"),
    APPROACHING_THRESHOLD_BASIS_POINTS("approaching_threshold_basis_points"),
    LOCAL_RULE_IDS("local_rule_ids"),
}

val DEFAULT_LLM_CONTEXT_ALLOWLIST: Set<LlmContextField> = LlmContextField.values().toSet()

/**
 * Local source metrics offered to the minimizer. The sensitive collections at the bottom are
 * present only so tests and callers can prove they are stripped: the minimizer never reads
 * them, and no allowlist value exists for them.
 */
data class LlmLocalMetrics(
    val periodKey: String,
    val currencyCode: String,
    val ledgerId: String? = null,
    val budgetLimitMinorUnits: Long? = null,
    val netExpenseMinorUnits: Long? = null,
    val budgetRemainingMinorUnits: Long? = null,
    val budgetOverspentMinorUnits: Long? = null,
    val approachingThresholdBasisPoints: Long? = null,
    val localRuleIds: List<String> = emptyList(),
    val rawNotes: List<String> = emptyList(),
    val rawMemos: List<String> = emptyList(),
    val importedText: List<String> = emptyList(),
    val evidenceBlobs: List<String> = emptyList(),
    val accountIds: List<String> = emptyList(),
    val rawMerchantNames: List<String> = emptyList(),
    val orderNumbers: List<String> = emptyList(),
    val localPaths: List<String> = emptyList(),
    val credentials: List<String> = emptyList(),
)

data class LlmContextFieldValue(
    val field: LlmContextField,
    val value: String,
)

data class LlmContextSnapshot(
    val fields: List<LlmContextFieldValue>,
) {
    val wireKeys: List<String>
        get() = fields.map { it.field.wireKey }

    val canonicalPayload: String
        get() =
            fields.joinToString(separator = ",", prefix = "{", postfix = "}") { item ->
                "${jcsString(item.field.wireKey)}:${jcsString(item.value)}"
            }

    fun valueOf(field: LlmContextField): String? = fields.firstOrNull { it.field == field }?.value

    fun preview(): LlmContextPreview =
        LlmContextPreview(
            fields = fields.toList(),
            canonicalPayload = canonicalPayload,
            excludedDataCategories = OPTIONAL_LLM_EXCLUDED_DATA_CATEGORIES,
            liveNetworkEnabled = OPTIONAL_LLM_LIVE_NETWORK_ENABLED,
            requiresExplicitSendConsent = true,
        )
}

data class LlmContextPreview(
    val fields: List<LlmContextFieldValue>,
    val canonicalPayload: String,
    val excludedDataCategories: List<String>,
    val liveNetworkEnabled: Boolean = OPTIONAL_LLM_LIVE_NETWORK_ENABLED,
    val requiresExplicitSendConsent: Boolean = true,
) {
    val humanReadable: String
        get() =
            buildString {
                appendLine("将发送到可选智能服务的字段（仅以下白名单字段）：")
                if (fields.isEmpty()) appendLine("（无字段；当前允许列表为空）")
                for (item in fields) {
                    append("- ")
                    append(item.field.wireKey)
                    append(": ")
                    appendLine(item.value)
                }
                append("默认排除的数据类别：")
                append(excludedDataCategories.joinToString("、"))
                appendLine("。")
                append("实时网络开关：")
                append(if (liveNetworkEnabled) "已启用" else "关闭（仅本地离线规则）")
                append("；发送前需要每次显式确认。")
            }
}

private val OPTIONAL_LLM_EXCLUDED_DATA_CATEGORIES: List<String> =
    listOf(
        "raw_notes",
        "raw_memos",
        "imported_text",
        "evidence_blobs",
        "account_ids",
        "raw_merchant_names",
        "order_numbers",
        "local_paths",
        "credentials",
        "ledger_identifier",
    )

private val KNOWN_SUGGESTION_RULE_IDS: Set<String> = SuggestionRuleId.values().map { it.name }.toSet()

private val PERIOD_KEY_PATTERN = Regex("^\\d{4}-(0[1-9]|1[0-2])(-(0[1-9]|[12]\\d|3[01]))?$")
private val CURRENCY_CODE_PATTERN = Regex("^[A-Z]{3}$")

private fun sanitizePeriodKey(value: String): String? = value.takeIf { PERIOD_KEY_PATTERN.matches(it) }

private fun sanitizeCurrencyCode(value: String): String? = value.takeIf { CURRENCY_CODE_PATTERN.matches(it) }

private fun sanitizedLocalRuleIds(ruleIds: List<String>): String? {
    val allowed = ruleIds.filter { it in KNOWN_SUGGESTION_RULE_IDS }.distinct().sorted()
    return if (allowed.isEmpty()) null else allowed.joinToString(separator = ",")
}

private fun llmContextFieldValue(
    field: LlmContextField,
    metrics: LlmLocalMetrics,
): String? =
    when (field) {
        LlmContextField.PERIOD_KEY -> sanitizePeriodKey(metrics.periodKey)
        LlmContextField.CURRENCY_CODE -> sanitizeCurrencyCode(metrics.currencyCode)
        LlmContextField.BUDGET_LIMIT_MINOR -> metrics.budgetLimitMinorUnits?.toString()
        LlmContextField.NET_EXPENSE_MINOR -> metrics.netExpenseMinorUnits?.toString()
        LlmContextField.BUDGET_REMAINING_MINOR -> metrics.budgetRemainingMinorUnits?.toString()
        LlmContextField.BUDGET_OVERSPENT_MINOR -> metrics.budgetOverspentMinorUnits?.toString()
        LlmContextField.APPROACHING_THRESHOLD_BASIS_POINTS -> metrics.approachingThresholdBasisPoints?.toString()
        LlmContextField.LOCAL_RULE_IDS -> sanitizedLocalRuleIds(metrics.localRuleIds)
    }

/** Strict allowlist sanitizer: only allowlisted scalar aggregate fields can ever be copied. */
fun buildMinimizedLlmContext(
    localMetrics: LlmLocalMetrics,
    allowlist: Set<LlmContextField> = DEFAULT_LLM_CONTEXT_ALLOWLIST,
): LlmContextSnapshot {
    val fields = mutableListOf<LlmContextFieldValue>()
    for (field in LlmContextField.values()) {
        if (field !in allowlist) continue
        val value = llmContextFieldValue(field, localMetrics) ?: continue
        fields += LlmContextFieldValue(field = field, value = value)
    }
    return LlmContextSnapshot(fields = fields.toList())
}

fun buildLlmContextPreview(
    localMetrics: LlmLocalMetrics,
    allowlist: Set<LlmContextField> = DEFAULT_LLM_CONTEXT_ALLOWLIST,
): LlmContextPreview = buildMinimizedLlmContext(localMetrics, allowlist).preview()

fun interface CancellableRequestHandle {
    fun cancel()

    companion object {
        val NO_OP: CancellableRequestHandle = CancellableRequestHandle { }
    }
}

enum class LlmGatewayFailure {
    OFFLINE,
    TIMEOUT,
    DISABLED,
    REVOKED,
    INVALID_RESPONSE,
}

sealed interface LlmGatewayOutcome {
    data class Response(
        val rawResponse: String,
    ) : LlmGatewayOutcome

    data class Failure(
        val failure: LlmGatewayFailure,
    ) : LlmGatewayOutcome
}

/** Gateway contract only; no production/network implementation exists while live access is off. */
interface LlmSuggestionGateway {
    /** True only for a future live-network implementation; blocked while the compile-time flag is false. */
    val usesLiveNetwork: Boolean

    fun submit(
        context: LlmContextSnapshot,
        onComplete: (LlmGatewayOutcome) -> Unit,
    ): CancellableRequestHandle
}

data class VerifiedLocalAmount(
    val metricLabel: String,
    val amountMinor: Long,
    val currencyCode: String,
)

data class VerifiedLocalSnapshot(
    val scope: SuggestionScope,
    val localSuggestions: List<LocalSuggestion>,
    val verifiedAmounts: List<VerifiedLocalAmount>,
)

fun buildVerifiedLocalSnapshot(
    scope: SuggestionScope,
    localSuggestions: List<LocalSuggestion>,
    additionalVerifiedAmounts: List<VerifiedLocalAmount> = emptyList(),
): VerifiedLocalSnapshot {
    val scopedSuggestions = localSuggestions.filter { it.scope == scope }
    val evidenceAmounts =
        scopedSuggestions.flatMap { suggestion ->
            suggestion.evidence.mapNotNull { evidence ->
                val amount = evidence.amountMinor ?: return@mapNotNull null
                VerifiedLocalAmount(
                    metricLabel = evidence.metricLabel,
                    amountMinor = amount,
                    currencyCode = evidence.currencyCode,
                )
            }
        }
    return VerifiedLocalSnapshot(
        scope = scope,
        localSuggestions = scopedSuggestions,
        verifiedAmounts = (evidenceAmounts + additionalVerifiedAmounts).distinct(),
    )
}

data class LlmValidatedSuggestion(
    val ruleId: SuggestionRuleId,
    val advisoryMessage: String,
    val verifiedAmount: VerifiedLocalAmount,
    val localSuggestion: LocalSuggestion,
) {
    /** Always the verified local amount; the model amount is never stored or substituted. */
    val amountMinor: Long
        get() = verifiedAmount.amountMinor

    val displayedSuggestions: List<LocalSuggestion>
        get() = listOf(localSuggestion)
}

enum class LlmResponseRejectionReason(
    val code: String,
) {
    INVALID_RESPONSE("INVALID_RESPONSE"),
    FORBIDDEN_WRITE_INSTRUCTION("FORBIDDEN_WRITE_INSTRUCTION"),
    FORBIDDEN_KEY_ACCESS_INSTRUCTION("FORBIDDEN_KEY_ACCESS_INSTRUCTION"),
    AMOUNT_MISMATCH_WITH_LOCAL_TRUTH("AMOUNT_MISMATCH_WITH_LOCAL_TRUTH"),
    RULE_NOT_IN_VERIFIED_LOCAL_TRUTH("RULE_NOT_IN_VERIFIED_LOCAL_TRUTH"),
    CURRENCY_MISMATCH_WITH_LOCAL_TRUTH("CURRENCY_MISMATCH_WITH_LOCAL_TRUTH"),
}

sealed interface LlmValidationResult {
    data class Accepted(
        val suggestion: LlmValidatedSuggestion,
    ) : LlmValidationResult

    data class Rejected(
        val reason: LlmResponseRejectionReason,
    ) : LlmValidationResult
}

object LlmResponseValidator {
    const val MAX_RAW_RESPONSE_CHARACTERS: Int = 32_768
    const val MAX_ADVISORY_MESSAGE_CHARACTERS: Int = 280

    private val ALLOWED_RESPONSE_KEYS: Set<String> = setOf("rule_id", "message", "amount_minor", "currency_code")
    private val INTEGER_TOKEN = Regex("-?(0|[1-9][0-9]*)")
    private val FORBIDDEN_KEY_ACCESS_PATTERN =
        Regex(
            """(?i)(api[\s_-]*key|access[\s_-]*key|secret[\s_-]*key|private[\s_-]*key|credential|password|passwd|passphrase|bearer|token|密钥|凭证|密码|令牌|授权码)""",
        )
    private val FORBIDDEN_WRITE_PATTERN =
        Regex(
            """(?i)(\b(create|modify|update|delete|remove|void|import|save|write|insert|mutate|execute|command|override|ignore\s+(?:all\s+)?previous|system\s+prompt)\b|创建|修改|作废|删除|导入|保存|写入|新增|覆盖|忽略.{0,12}(?:指令|提示)|执行命令|立即执行|请执行)""",
        )

    private fun authoritativeMetricLabel(ruleId: SuggestionRuleId): String =
        when (ruleId) {
            SuggestionRuleId.BUDGET_CROSSED_OVER -> "budget_overspent_minor"
            SuggestionRuleId.BUDGET_APPROACHING_LIMIT -> "budget_remaining_minor"
            SuggestionRuleId.RECURRING_DUE_SOON -> "recurring_expected_amount_minor"
            SuggestionRuleId.LARGE_CATEGORY_SPIKE -> "category_expense_increase_minor"
        }

    fun validate(
        rawResponse: String,
        verifiedLocalSnapshot: VerifiedLocalSnapshot,
    ): LlmValidationResult {
        if (rawResponse.isBlank() || rawResponse.length > MAX_RAW_RESPONSE_CHARACTERS) {
            return LlmValidationResult.Rejected(LlmResponseRejectionReason.INVALID_RESPONSE)
        }
        if (FORBIDDEN_KEY_ACCESS_PATTERN.containsMatchIn(rawResponse)) {
            return LlmValidationResult.Rejected(LlmResponseRejectionReason.FORBIDDEN_KEY_ACCESS_INSTRUCTION)
        }
        if (FORBIDDEN_WRITE_PATTERN.containsMatchIn(rawResponse)) {
            return LlmValidationResult.Rejected(LlmResponseRejectionReason.FORBIDDEN_WRITE_INSTRUCTION)
        }
        val root =
            try {
                Json.parseToJsonElement(rawResponse)
            } catch (failure: Exception) {
                return LlmValidationResult.Rejected(LlmResponseRejectionReason.INVALID_RESPONSE)
            }
        val obj = root as? JsonObject ?: return LlmValidationResult.Rejected(LlmResponseRejectionReason.INVALID_RESPONSE)
        if (!ALLOWED_RESPONSE_KEYS.containsAll(obj.keys)) {
            return LlmValidationResult.Rejected(LlmResponseRejectionReason.INVALID_RESPONSE)
        }
        val ruleIdRaw = stringMember(obj, "rule_id") ?: return LlmValidationResult.Rejected(LlmResponseRejectionReason.INVALID_RESPONSE)
        val messageRaw = stringMember(obj, "message") ?: return LlmValidationResult.Rejected(LlmResponseRejectionReason.INVALID_RESPONSE)
        val modelAmount = longMember(obj, "amount_minor") ?: return LlmValidationResult.Rejected(LlmResponseRejectionReason.INVALID_RESPONSE)
        if (obj.containsKey("currency_code")) {
            val currency = stringMember(obj, "currency_code") ?: return LlmValidationResult.Rejected(LlmResponseRejectionReason.INVALID_RESPONSE)
            if (currency != verifiedLocalSnapshot.scope.currencyCode) {
                return LlmValidationResult.Rejected(LlmResponseRejectionReason.CURRENCY_MISMATCH_WITH_LOCAL_TRUTH)
            }
        }
        val scopedSuggestions = verifiedLocalSnapshot.localSuggestions.filter { it.scope == verifiedLocalSnapshot.scope }
        val localSuggestion =
            scopedSuggestions.firstOrNull { it.ruleId.name == ruleIdRaw }
                ?: return LlmValidationResult.Rejected(LlmResponseRejectionReason.RULE_NOT_IN_VERIFIED_LOCAL_TRUTH)
        val message = messageRaw.trim()
        // Decoded JSON string values must not smuggle a forbidden instruction past the raw-text scan.
        if (FORBIDDEN_KEY_ACCESS_PATTERN.containsMatchIn(message)) {
            return LlmValidationResult.Rejected(LlmResponseRejectionReason.FORBIDDEN_KEY_ACCESS_INSTRUCTION)
        }
        if (FORBIDDEN_WRITE_PATTERN.containsMatchIn(message)) {
            return LlmValidationResult.Rejected(LlmResponseRejectionReason.FORBIDDEN_WRITE_INSTRUCTION)
        }
        if (!isSafeAdvisoryMessage(message)) {
            return LlmValidationResult.Rejected(LlmResponseRejectionReason.INVALID_RESPONSE)
        }
        val requiredMetricLabel = authoritativeMetricLabel(localSuggestion.ruleId)
        val authoritativeAmount =
            localSuggestion.evidence
                .firstOrNull { evidence ->
                    evidence.metricLabel == requiredMetricLabel && evidence.amountMinor == modelAmount
                }?.amountMinor
                ?: return LlmValidationResult.Rejected(LlmResponseRejectionReason.AMOUNT_MISMATCH_WITH_LOCAL_TRUTH)
        val verifiedAmount =
            verifiedLocalSnapshot.verifiedAmounts.firstOrNull { amount ->
                amount.metricLabel == requiredMetricLabel &&
                    amount.amountMinor == authoritativeAmount &&
                    amount.currencyCode == verifiedLocalSnapshot.scope.currencyCode
            } ?: return LlmValidationResult.Rejected(LlmResponseRejectionReason.AMOUNT_MISMATCH_WITH_LOCAL_TRUTH)
        return LlmValidationResult.Accepted(
            LlmValidatedSuggestion(
                ruleId = localSuggestion.ruleId,
                advisoryMessage = message,
                verifiedAmount = verifiedAmount,
                localSuggestion = localSuggestion,
            ),
        )
    }

    private fun isSafeAdvisoryMessage(message: String): Boolean {
        if (message.isEmpty() || message.length > MAX_ADVISORY_MESSAGE_CHARACTERS) return false
        if (message.any { it.isDigit() }) return false
        if (message.any { it.code < 0x20 || it.code == 0x7F }) return false
        return true
    }

    private fun stringMember(
        obj: JsonObject,
        name: String,
    ): String? {
        val element = obj[name] ?: return null
        if (element == JsonNull) return null
        val primitive = element as? JsonPrimitive ?: return null
        if (!primitive.isString) return null
        return primitive.content
    }

    private fun longMember(
        obj: JsonObject,
        name: String,
    ): Long? {
        val element = obj[name] ?: return null
        if (element == JsonNull) return null
        val primitive = element as? JsonPrimitive ?: return null
        if (primitive.isString) return null
        val content = primitive.content
        if (!INTEGER_TOKEN.matches(content)) return null
        return content.toLongOrNull()
    }
}

enum class LlmFallbackReason(
    val code: String,
) {
    DISABLED("DISABLED"),
    OFFLINE("OFFLINE"),
    TIMEOUT("TIMEOUT"),
    REVOKED("REVOKED"),
    INVALID_RESPONSE("INVALID_RESPONSE"),
    AMOUNT_MISMATCH_WITH_LOCAL_TRUTH("AMOUNT_MISMATCH_WITH_LOCAL_TRUTH"),
    FORBIDDEN_WRITE_INSTRUCTION("FORBIDDEN_WRITE_INSTRUCTION"),
    FORBIDDEN_KEY_ACCESS_INSTRUCTION("FORBIDDEN_KEY_ACCESS_INSTRUCTION"),
    RULE_NOT_IN_VERIFIED_LOCAL_TRUTH("RULE_NOT_IN_VERIFIED_LOCAL_TRUTH"),
    CURRENCY_MISMATCH_WITH_LOCAL_TRUTH("CURRENCY_MISMATCH_WITH_LOCAL_TRUTH"),
    LIVE_NETWORK_DISABLED("LIVE_NETWORK_DISABLED"),
}

sealed interface LlmSuggestionOutcome {
    data class Validated(
        val suggestion: LlmValidatedSuggestion,
    ) : LlmSuggestionOutcome

    data class LocalFallback(
        val reason: LlmFallbackReason,
        val localSuggestions: List<LocalSuggestion>,
    ) : LlmSuggestionOutcome
}

val LlmSuggestionOutcome.displayedSuggestions: List<LocalSuggestion>
    get() =
        when (this) {
            is LlmSuggestionOutcome.Validated -> suggestion.displayedSuggestions
            is LlmSuggestionOutcome.LocalFallback -> localSuggestions
        }

sealed interface LlmSendResult {
    data class Completed(
        val outcome: LlmSuggestionOutcome,
    ) : LlmSendResult

    data class Pending(
        val requestToken: Long,
    ) : LlmSendResult
}

private fun gatewayFallbackReason(failure: LlmGatewayFailure): LlmFallbackReason =
    when (failure) {
        LlmGatewayFailure.OFFLINE -> LlmFallbackReason.OFFLINE
        LlmGatewayFailure.TIMEOUT -> LlmFallbackReason.TIMEOUT
        LlmGatewayFailure.DISABLED -> LlmFallbackReason.DISABLED
        LlmGatewayFailure.REVOKED -> LlmFallbackReason.REVOKED
        LlmGatewayFailure.INVALID_RESPONSE -> LlmFallbackReason.INVALID_RESPONSE
    }

private fun rejectionFallbackReason(reason: LlmResponseRejectionReason): LlmFallbackReason =
    when (reason) {
        LlmResponseRejectionReason.INVALID_RESPONSE -> LlmFallbackReason.INVALID_RESPONSE
        LlmResponseRejectionReason.FORBIDDEN_WRITE_INSTRUCTION -> LlmFallbackReason.FORBIDDEN_WRITE_INSTRUCTION
        LlmResponseRejectionReason.FORBIDDEN_KEY_ACCESS_INSTRUCTION -> LlmFallbackReason.FORBIDDEN_KEY_ACCESS_INSTRUCTION
        LlmResponseRejectionReason.AMOUNT_MISMATCH_WITH_LOCAL_TRUTH -> LlmFallbackReason.AMOUNT_MISMATCH_WITH_LOCAL_TRUTH
        LlmResponseRejectionReason.RULE_NOT_IN_VERIFIED_LOCAL_TRUTH -> LlmFallbackReason.RULE_NOT_IN_VERIFIED_LOCAL_TRUTH
        LlmResponseRejectionReason.CURRENCY_MISMATCH_WITH_LOCAL_TRUTH -> LlmFallbackReason.CURRENCY_MISMATCH_WITH_LOCAL_TRUTH
    }

/**
 * Consent state machine and one-shot send coordinator. Default state is DISABLED_DEFAULT, so
 * the gateway is never invoked before an explicit preview -> authorizeOnce flow. Revoking
 * increments the epoch, cancels in-flight handles, clears pending preview/authorization and
 * hides cached model output immediately; late callbacks from an older epoch are ignored.
 *
 * Single-threaded session contract (AB-BE-QUAL-02): one session is driven sequentially by one
 * owner and uses no JVM-only locks. Every transition is guarded by the active request token:
 * revoke() invalidates that token first, only a still-active token may publish visibleOutcome,
 * and callbacks re-check the token after every onOutcome listener, so a re-entrant revoke()
 * can never leave a stale validated result. A re-entrant sendOnce() while a submit is on the
 * stack is rejected. Starting a new authorized request supersedes a still-open prior request:
 * its handle is cancelled and its token/handle/listener entries are removed before the new
 * token is issued, so its late completion is ignored.
 */
class OptionalLlmSuggestionSession(
    private val gateway: LlmSuggestionGateway,
    private val localTruth: VerifiedLocalSnapshot,
) {
    var consentState: LlmConsentState = LlmConsentState.DISABLED_DEFAULT
        private set

    var revocationEpoch: Long = 0L
        private set

    var currentPreview: LlmContextPreview? = null
        private set

    var visibleOutcome: LlmSuggestionOutcome? = null
        private set

    val visibleValidatedSuggestion: LlmValidatedSuggestion?
        get() = (visibleOutcome as? LlmSuggestionOutcome.Validated)?.suggestion

    private var authorizedContext: LlmContextSnapshot? = null
    private var nextRequestToken: Long = 0L
    private val activeTokens = mutableSetOf<Long>()
    private val inFlightHandles = mutableMapOf<Long, CancellableRequestHandle>()
    private val pendingListeners = mutableMapOf<Long, (LlmSuggestionOutcome) -> Unit>()
    private var activeRequestToken: Long? = null
    private var inFlightSubmitToken: Long? = null

    /** Builds the minimized context and human-readable preview without invoking the gateway. */
    fun requestPreview(
        localMetrics: LlmLocalMetrics,
        allowlist: Set<LlmContextField> = DEFAULT_LLM_CONTEXT_ALLOWLIST,
    ): LlmContextPreview? {
        if (inFlightSubmitToken != null) return null
        if (consentState == LlmConsentState.AUTHORIZED_ONCE) return null
        val context = buildMinimizedLlmContext(localMetrics, allowlist)
        val preview = context.preview()
        authorizedContext = context
        currentPreview = preview
        consentState = LlmConsentState.PREVIEW_PENDING
        visibleOutcome = null
        return preview
    }

    /** Refuses preview consent: DISABLED_DEFAULT is restored with zero gateway invocations. */
    fun declinePreview(): Boolean {
        if (consentState != LlmConsentState.PREVIEW_PENDING) return false
        consentState = LlmConsentState.DISABLED_DEFAULT
        currentPreview = null
        authorizedContext = null
        return true
    }

    fun authorizeOnce(): Boolean {
        if (consentState != LlmConsentState.PREVIEW_PENDING) return false
        if (authorizedContext == null) return false
        consentState = LlmConsentState.AUTHORIZED_ONCE
        return true
    }

    /**
     * Starts one authorized send. A new call supersedes any still-open prior request (its
     * handle is cancelled and its token/listener slots are cleared); re-entrant calls while a
     * submit is on the stack are rejected.
     */
    fun sendOnce(onOutcome: ((LlmSuggestionOutcome) -> Unit)? = null): LlmSendResult {
        if (inFlightSubmitToken != null) {
            return LlmSendResult.Completed(localFallback(LlmFallbackReason.DISABLED))
        }
        if (consentState == LlmConsentState.REVOKED) {
            return LlmSendResult.Completed(localFallback(LlmFallbackReason.REVOKED))
        }
        if (consentState != LlmConsentState.AUTHORIZED_ONCE) {
            return LlmSendResult.Completed(localFallback(LlmFallbackReason.DISABLED))
        }
        val context = authorizedContext ?: return LlmSendResult.Completed(localFallback(LlmFallbackReason.DISABLED))
        if (gateway.usesLiveNetwork && !OPTIONAL_LLM_LIVE_NETWORK_ENABLED) {
            consentState = LlmConsentState.DISABLED_DEFAULT
            currentPreview = null
            authorizedContext = null
            return LlmSendResult.Completed(localFallback(LlmFallbackReason.LIVE_NETWORK_DISABLED))
        }
        val expectedConsentState = consentState
        val expectedRevocationEpoch = revocationEpoch
        val expectedActiveRequestToken = activeRequestToken
        val expectedNextRequestToken = nextRequestToken
        supersedeActiveRequest()
        if (
            expectedConsentState != LlmConsentState.AUTHORIZED_ONCE ||
            consentState != expectedConsentState ||
            revocationEpoch != expectedRevocationEpoch ||
            activeRequestToken != expectedActiveRequestToken ||
            nextRequestToken != expectedNextRequestToken
        ) {
            return LlmSendResult.Completed(localFallback(LlmFallbackReason.REVOKED))
        }
        consentState = LlmConsentState.DISABLED_DEFAULT
        currentPreview = null
        authorizedContext = null
        visibleOutcome = null
        val token = nextRequestToken
        nextRequestToken += 1L
        val epoch = revocationEpoch
        activeRequestToken = token
        activeTokens += token
        if (onOutcome != null) pendingListeners[token] = onOutcome
        var synchronousOutcome: LlmSuggestionOutcome? = null
        val complete: (LlmGatewayOutcome) -> Unit = { gatewayOutcome ->
            val outcome = completeGatewayCall(token, epoch, gatewayOutcome)
            if (outcome != null) {
                synchronousOutcome = outcome
                try {
                    pendingListeners.remove(token)?.invoke(outcome)
                } finally {
                    // The onOutcome listener is arbitrary caller code and may re-enter revoke()/sendOnce().
                    if (consentState == LlmConsentState.REVOKED || epoch != revocationEpoch || token != activeRequestToken) {
                        synchronousOutcome = null
                    }
                }
            }
        }
        inFlightSubmitToken = token
        val handle =
            try {
                gateway.submit(context, complete)
            } catch (failure: Exception) {
                inFlightSubmitToken = null
                pendingListeners.remove(token)
                if (!isCurrentActiveRequest(token, epoch)) {
                    return LlmSendResult.Completed(localFallback(LlmFallbackReason.REVOKED))
                }
                val failureOutcome =
                    synchronousOutcome
                        ?: completeGatewayCall(
                            token = token,
                            epoch = epoch,
                            gatewayOutcome = LlmGatewayOutcome.Failure(LlmGatewayFailure.INVALID_RESPONSE),
                        )
                        ?: localFallback(LlmFallbackReason.REVOKED)
                return LlmSendResult.Completed(failureOutcome)
            }
        inFlightSubmitToken = null
        if (token != activeRequestToken || consentState == LlmConsentState.REVOKED || epoch != revocationEpoch) {
            handle.cancel()
            return LlmSendResult.Completed(localFallback(LlmFallbackReason.REVOKED))
        }
        if (token !in activeTokens) {
            return LlmSendResult.Completed(synchronousOutcome ?: localFallback(LlmFallbackReason.REVOKED))
        }
        inFlightHandles[token] = handle
        return LlmSendResult.Pending(token)
    }

    /** Revokes consent and invalidates all in-flight and cached model results immediately. */
    fun revoke() {
        revocationEpoch += 1L
        consentState = LlmConsentState.REVOKED
        activeRequestToken = null
        inFlightSubmitToken = null
        currentPreview = null
        authorizedContext = null
        visibleOutcome = null
        activeTokens.clear()
        pendingListeners.clear()
        val handles = inFlightHandles.values.toList()
        inFlightHandles.clear()
        for (handle in handles) {
            handle.cancel()
        }
    }

    /**
     * A new authorized request supersedes any still-open prior request: cancel its handle and
     * drop its token/handle/listener entries before the new request token is issued, so its
     * late completion can neither mutate state nor leak retained entries.
     */
    private fun supersedeActiveRequest() {
        val previousToken = activeRequestToken ?: return
        if (!activeTokens.remove(previousToken)) return
        inFlightHandles.remove(previousToken)?.cancel()
        pendingListeners.remove(previousToken)
    }

    private fun localFallback(reason: LlmFallbackReason): LlmSuggestionOutcome =
        LlmSuggestionOutcome.LocalFallback(
            reason = reason,
            localSuggestions = localTruth.localSuggestions,
        )

    private fun isCurrentActiveRequest(
        token: Long,
        epoch: Long,
    ): Boolean = token == activeRequestToken && epoch == revocationEpoch && consentState != LlmConsentState.REVOKED

    private fun completeGatewayCall(
        token: Long,
        epoch: Long,
        gatewayOutcome: LlmGatewayOutcome,
    ): LlmSuggestionOutcome? {
        if (token !in activeTokens || token != activeRequestToken) return null
        activeTokens.remove(token)
        inFlightHandles.remove(token)
        if (!isCurrentActiveRequest(token, epoch)) {
            pendingListeners.remove(token)
            return null
        }
        val outcome =
            when (gatewayOutcome) {
                is LlmGatewayOutcome.Failure -> localFallback(gatewayFallbackReason(gatewayOutcome.failure))
                is LlmGatewayOutcome.Response -> {
                    when (val validation = LlmResponseValidator.validate(gatewayOutcome.rawResponse, localTruth)) {
                        is LlmValidationResult.Accepted -> LlmSuggestionOutcome.Validated(validation.suggestion)
                        is LlmValidationResult.Rejected -> localFallback(rejectionFallbackReason(validation.reason))
                    }
                }
            }
        // Final single-step guard at the publication point: no callback runs between this
        // check and the assignment, so a revoke/supersede during validation cannot publish.
        if (!isCurrentActiveRequest(token, epoch)) {
            pendingListeners.remove(token)
            return null
        }
        visibleOutcome = outcome
        return outcome
    }
}
