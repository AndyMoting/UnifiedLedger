package com.unifiedledger.ui.shell

import com.unifiedledger.application.QuickEntryExecutionMode
import com.unifiedledger.application.QuickEntryKind
import com.unifiedledger.application.QuickEntryOneTapIntent
import com.unifiedledger.application.QuickEntryOneTapIntentState
import com.unifiedledger.application.QuickEntryTemplate
import com.unifiedledger.application.QuickEntryTemplateDraft
import com.unifiedledger.application.QuickEntryTemplateIssue
import com.unifiedledger.application.validateEntryNote
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.maskAmountText

sealed interface DarkQuickEntryTemplatesResult {
    data class Loaded(
        val templates: List<QuickEntryTemplate>,
    ) : DarkQuickEntryTemplatesResult

    data class Unavailable(
        val message: String,
    ) : DarkQuickEntryTemplatesResult
}

sealed interface DarkQuickEntryTemplateSaveOutcome {
    data class Saved(
        val template: QuickEntryTemplate,
    ) : DarkQuickEntryTemplateSaveOutcome

    data class Rejected(
        val message: String,
    ) : DarkQuickEntryTemplateSaveOutcome

    data class Unavailable(
        val message: String,
    ) : DarkQuickEntryTemplateSaveOutcome
}

sealed interface DarkQuickEntryTemplateMutationOutcome {
    data object Done : DarkQuickEntryTemplateMutationOutcome

    data class Rejected(
        val message: String,
    ) : DarkQuickEntryTemplateMutationOutcome

    data class Unavailable(
        val message: String,
    ) : DarkQuickEntryTemplateMutationOutcome
}

sealed interface DarkQuickEntryOneTapIntentsResult {
    data class Loaded(
        val intents: List<QuickEntryOneTapIntent>,
    ) : DarkQuickEntryOneTapIntentsResult

    data class Unavailable(
        val message: String,
    ) : DarkQuickEntryOneTapIntentsResult
}

sealed interface DarkQuickEntryOneTapOutcome {
    data class Committed(
        val templateId: String,
        val transactionId: TransactionId?,
    ) : DarkQuickEntryOneTapOutcome

    data class NeedsEdit(
        val templateId: String,
        val reason: String,
    ) : DarkQuickEntryOneTapOutcome

    data class BlockedByUnresolvedIntent(
        val intent: QuickEntryOneTapIntent,
        val message: String,
    ) : DarkQuickEntryOneTapOutcome

    data class UnknownCommit(
        val intent: QuickEntryOneTapIntent,
        val message: String,
    ) : DarkQuickEntryOneTapOutcome

    data class Rejected(
        val message: String,
    ) : DarkQuickEntryOneTapOutcome

    data class FailedDefinite(
        val intent: QuickEntryOneTapIntent,
        val message: String,
    ) : DarkQuickEntryOneTapOutcome

    data class NeedsReconfirmation(
        val intent: QuickEntryOneTapIntent,
        val message: String,
    ) : DarkQuickEntryOneTapOutcome

    data class IdentityConflict(
        val intent: QuickEntryOneTapIntent,
        val message: String,
    ) : DarkQuickEntryOneTapOutcome

    data class Abandoned(
        val intent: QuickEntryOneTapIntent,
        val message: String,
    ) : DarkQuickEntryOneTapOutcome

    data class Unavailable(
        val message: String,
    ) : DarkQuickEntryOneTapOutcome

    data object Busy : DarkQuickEntryOneTapOutcome
}

sealed interface DarkQuickEntryOneTapRecheckOutcome {
    data class Committed(
        val intent: QuickEntryOneTapIntent,
    ) : DarkQuickEntryOneTapRecheckOutcome

    data class StillUnresolved(
        val intent: QuickEntryOneTapIntent,
        val message: String,
    ) : DarkQuickEntryOneTapRecheckOutcome

    data class Conflict(
        val intent: QuickEntryOneTapIntent,
        val message: String,
    ) : DarkQuickEntryOneTapRecheckOutcome

    data class Unavailable(
        val intent: QuickEntryOneTapIntent,
        val message: String,
    ) : DarkQuickEntryOneTapRecheckOutcome

    data class FailedDefinite(
        val intent: QuickEntryOneTapIntent,
        val message: String,
    ) : DarkQuickEntryOneTapRecheckOutcome

    data class IdentityConflict(
        val intent: QuickEntryOneTapIntent,
        val message: String,
    ) : DarkQuickEntryOneTapRecheckOutcome

    data object Busy : DarkQuickEntryOneTapRecheckOutcome

    data object Missing : DarkQuickEntryOneTapRecheckOutcome

    data object NotSupported : DarkQuickEntryOneTapRecheckOutcome
}

/** One prefill carried into the quick-entry sheet; a template tap only fills form state. */
data class DarkQuickEntryPrefill(
    val kind: DarkEntryKind = DarkEntryKind.EXPENSE,
    val sourceAccountId: AccountId? = null,
    val destinationAccountId: AccountId? = null,
    val categoryId: CategoryId? = null,
    val amountMinor: Long? = null,
    val currencyCode: String? = null,
    val note: String? = null,
    val notice: String? = null,
)

/**
 * Deterministic composition key for a quick-entry prefill. It never calls hashCode() (an enum's
 * generated hashCode is identity-based and changes after process recreation): every field is
 * length-prefixed below so equal prefills always produce the same stable string.
 */
internal fun darkQuickEntryPrefillStableKey(prefill: DarkQuickEntryPrefill?): String {
    if (prefill == null) return "null"
    val values =
        listOf(
            prefill.kind.name,
            prefill.sourceAccountId?.value,
            prefill.destinationAccountId?.value,
            prefill.categoryId?.value,
            prefill.amountMinor?.toString(),
            prefill.currencyCode,
            prefill.note,
            prefill.notice,
        )
    return buildString {
        append("v1")
        values.forEach { value ->
            append('|')
            if (value == null) append("-1:") else append(value.length).append(':').append(value)
        }
    }
}

internal const val DARK_QUICK_ENTRY_RECOVERY_ACTION_LABEL = "按原请求补写"
internal const val DARK_QUICK_ENTRY_RECOVERY_ACTION_ACCESSIBILITY = "按原请求补写（会写入一笔账）"
internal const val DARK_QUICK_ENTRY_UNKNOWN_RECOVERY_ACTION_LABEL = "处理待核查"
internal const val DARK_QUICK_ENTRY_UNKNOWN_RECOVERY_ACTION_ACCESSIBILITY = "处理待核查记录（可重试或放弃）"
internal const val DARK_QUICK_ENTRY_RECONFIRM_ACTION_LABEL = "按原请求重试"
internal const val DARK_QUICK_ENTRY_DRAFT_ACTION_LABEL = "转为草稿"
internal const val DARK_QUICK_ENTRY_ABANDON_ACTION_LABEL = "放弃并解除阻塞"

internal data class DarkQuickEntryRecoveryPrompt(
    val intent: QuickEntryOneTapIntent,
    val message: String? = null,
    val issues: List<QuickEntryTemplateIssue> = emptyList(),
)

internal data class DarkQuickEntryPrefillResolution(
    val kind: DarkEntryKind,
    val sourceAccountId: String?,
    val destinationAccountId: String?,
    val categoryId: String?,
    val amountText: String,
    val note: String,
    val issues: List<QuickEntryTemplateIssue>,
    val notice: String?,
)

/** Fields the template prefill named but the current options could not resolve. */
internal fun darkQuickEntryPrefillBlockers(
    prefill: DarkQuickEntryPrefill?,
    resolution: DarkQuickEntryPrefillResolution?,
): DarkQuickEntryPrefillBlockers =
    if (prefill == null || resolution == null) {
        DarkQuickEntryPrefillBlockers()
    } else {
        DarkQuickEntryPrefillBlockers(
            sourceAccountBlocked = prefill.sourceAccountId != null && resolution.sourceAccountId == null,
            destinationAccountBlocked = prefill.destinationAccountId != null && resolution.destinationAccountId == null,
            categoryBlocked = prefill.categoryId != null && resolution.categoryId == null,
        )
    }

internal fun darkQuickEntryKindOf(kind: QuickEntryKind): DarkEntryKind =
    when (kind) {
        QuickEntryKind.EXPENSE -> DarkEntryKind.EXPENSE
        QuickEntryKind.INCOME -> DarkEntryKind.INCOME
        QuickEntryKind.TRANSFER -> DarkEntryKind.TRANSFER
        QuickEntryKind.REFUND -> DarkEntryKind.REFUND
        QuickEntryKind.LEND -> DarkEntryKind.LEND
        QuickEntryKind.COLLECT -> DarkEntryKind.COLLECT
    }

internal fun quickEntryKindOf(kind: DarkEntryKind): QuickEntryKind =
    when (kind) {
        DarkEntryKind.EXPENSE -> QuickEntryKind.EXPENSE
        DarkEntryKind.INCOME -> QuickEntryKind.INCOME
        DarkEntryKind.TRANSFER -> QuickEntryKind.TRANSFER
        DarkEntryKind.REFUND -> QuickEntryKind.REFUND
        DarkEntryKind.LEND -> QuickEntryKind.LEND
        DarkEntryKind.COLLECT -> QuickEntryKind.COLLECT
    }

internal fun darkQuickEntryTemplateIssuesMessage(issues: List<QuickEntryTemplateIssue>): String =
    issues.distinct().joinToString("；") { issue ->
        when (issue) {
            QuickEntryTemplateIssue.NAME_REQUIRED -> "请填写模板名称"
            QuickEntryTemplateIssue.KIND_UNAVAILABLE -> "模板类型当前不可用，已切换为支出"
            QuickEntryTemplateIssue.CATALOG_UNAVAILABLE -> "账户与分类暂不可用，请稍后再试"
            QuickEntryTemplateIssue.ACCOUNT_REQUIRED -> "模板缺少账户，请选择账户"
            QuickEntryTemplateIssue.ACCOUNT_UNAVAILABLE -> "模板中的账户已不可用，请重新选择"
            QuickEntryTemplateIssue.TO_ACCOUNT_REQUIRED -> "模板缺少转入账户，请选择转入账户"
            QuickEntryTemplateIssue.TO_ACCOUNT_UNAVAILABLE -> "模板中的转入账户已不可用，请重新选择"
            QuickEntryTemplateIssue.CATEGORY_REQUIRED -> "模板缺少分类，请选择分类"
            QuickEntryTemplateIssue.CATEGORY_UNAVAILABLE -> "模板中的分类已不可用，请重新选择"
            QuickEntryTemplateIssue.CATEGORY_KIND_MISMATCH -> "模板分类与收支类型不匹配，请重新选择"
            QuickEntryTemplateIssue.CATEGORY_NOT_LEAF -> "模板分类不可直接记账，请重新选择"
            QuickEntryTemplateIssue.AMOUNT_REQUIRED -> "模板缺少金额，请补全金额"
            QuickEntryTemplateIssue.AMOUNT_INVALID -> "模板金额无效，请重新输入"
            QuickEntryTemplateIssue.CURRENCY_REQUIRED -> "模板缺少币种，金额未预填"
            QuickEntryTemplateIssue.ACCOUNT_CURRENCY_MISMATCH -> "模板币种与账户币种不一致，金额未预填"
            QuickEntryTemplateIssue.ONE_TAP_NOT_AUTHORIZED -> "未开启一键记账授权"
            QuickEntryTemplateIssue.ONE_TAP_KIND_UNSUPPORTED -> "仅普通支出或收入可一键记账"
            QuickEntryTemplateIssue.TEMPLATE_DISABLED -> "模板已停用，请先启用"
            QuickEntryTemplateIssue.TEMPLATE_NOT_FOUND -> "模板已不存在，请刷新后重试"
            QuickEntryTemplateIssue.TEMPLATE_CHANGED -> "模板已更新，请重新选择"
            QuickEntryTemplateIssue.NOTE_TOO_LONG -> "模板备注超过 200 字，请缩短"
        }
    }

internal fun darkQuickEntryTemplateOneTapToggleHint(blockers: List<QuickEntryTemplateIssue>): String? {
    if (blockers.isEmpty()) return null
    return "仅完整的普通支出或收入模板可开启一键记账（${darkQuickEntryTemplateIssuesMessage(blockers)}）"
}

internal fun darkQuickEntryOneTapFormBlockers(
    kind: DarkEntryKind,
    options: DarkEntryOptions,
    sourceAccountId: String?,
    categoryId: String?,
    amountMinor: Long?,
    currencyCode: String?,
): List<QuickEntryTemplateIssue> {
    val issues = LinkedHashSet<QuickEntryTemplateIssue>()
    if (kind != DarkEntryKind.EXPENSE && kind != DarkEntryKind.INCOME) {
        issues += QuickEntryTemplateIssue.ONE_TAP_KIND_UNSUPPORTED
    }
    val accounts = darkQuickEntryAccounts(options, kind)
    when {
        sourceAccountId == null -> issues += QuickEntryTemplateIssue.ACCOUNT_REQUIRED
        accounts.none { it.accountId.value == sourceAccountId } -> issues += QuickEntryTemplateIssue.ACCOUNT_UNAVAILABLE
    }
    if (kind == DarkEntryKind.EXPENSE || kind == DarkEntryKind.INCOME) {
        val categories = darkQuickEntryActiveCategories(options, kind)
        when {
            categoryId == null -> issues += QuickEntryTemplateIssue.CATEGORY_REQUIRED
            categories.none { it.categoryId.value == categoryId } -> issues += QuickEntryTemplateIssue.CATEGORY_UNAVAILABLE
        }
    }
    when {
        amountMinor == null -> issues += QuickEntryTemplateIssue.AMOUNT_REQUIRED
        amountMinor <= 0L -> issues += QuickEntryTemplateIssue.AMOUNT_INVALID
    }
    when {
        currencyCode.isNullOrBlank() -> issues += QuickEntryTemplateIssue.CURRENCY_REQUIRED
        currencyCode != options.currency.code -> issues += QuickEntryTemplateIssue.ACCOUNT_CURRENCY_MISMATCH
    }
    return issues.toList()
}

internal fun darkQuickEntryTemplateDraftFromForm(
    name: String,
    kind: DarkEntryKind,
    sourceAccountId: String?,
    destinationAccountId: String?,
    categoryId: String?,
    amountMinor: Long?,
    currencyCode: String?,
    note: String,
    oneTap: Boolean,
): QuickEntryTemplateDraft =
    QuickEntryTemplateDraft(
        name = name,
        entryKind = quickEntryKindOf(kind),
        accountId = sourceAccountId?.let(::AccountId),
        toAccountId = if (kind == DarkEntryKind.TRANSFER) destinationAccountId?.let(::AccountId) else null,
        categoryId = if (kind == DarkEntryKind.EXPENSE || kind == DarkEntryKind.INCOME) categoryId?.let(::CategoryId) else null,
        amountMinor = amountMinor,
        currencyCode = currencyCode,
        note = note.trim().ifEmpty { null },
        executionMode = if (oneTap) QuickEntryExecutionMode.ONE_TAP else QuickEntryExecutionMode.PREFILL,
        oneTapAuthorized = oneTap,
        enabled = true,
        sortOrder = 0L,
    )

internal fun darkQuickEntryPrefillFromTemplate(template: QuickEntryTemplate): DarkQuickEntryPrefill =
    DarkQuickEntryPrefill(
        kind = darkQuickEntryKindOf(template.entryKind),
        sourceAccountId = template.accountId,
        destinationAccountId = if (template.entryKind == QuickEntryKind.TRANSFER) template.toAccountId else null,
        categoryId =
            if (template.entryKind == QuickEntryKind.EXPENSE || template.entryKind == QuickEntryKind.INCOME) {
                template.categoryId
            } else {
                null
            },
        amountMinor = template.amountMinor,
        currencyCode = template.currencyCode,
        note = template.note,
    )

internal fun darkQuickEntryPrefillFromIntent(intent: QuickEntryOneTapIntent): DarkQuickEntryPrefill =
    DarkQuickEntryPrefill(
        kind = darkQuickEntryKindOf(intent.entryKind),
        sourceAccountId = intent.accountId,
        destinationAccountId = null,
        categoryId = intent.categoryId,
        amountMinor = intent.amountMinor,
        currencyCode = intent.currencyCode,
        note = intent.note,
    )

internal fun darkResolveQuickEntryPrefill(
    prefill: DarkQuickEntryPrefill,
    options: DarkEntryOptions,
): DarkQuickEntryPrefillResolution {
    val issues = LinkedHashSet<QuickEntryTemplateIssue>()
    if (validateEntryNote(prefill.note.orEmpty()) != null) issues += QuickEntryTemplateIssue.NOTE_TOO_LONG
    val available = darkQuickEntryAvailableKinds(options)
    var kind = prefill.kind
    if (kind !in available) {
        kind = available.first()
        issues += QuickEntryTemplateIssue.KIND_UNAVAILABLE
    }
    val accounts = darkQuickEntryAccounts(options, kind)
    val sourceAccountId =
        prefill.sourceAccountId?.let { wanted ->
            val match = accounts.firstOrNull { it.accountId == wanted }
            if (match == null) {
                issues += QuickEntryTemplateIssue.ACCOUNT_UNAVAILABLE
                null
            } else {
                match.accountId.value
            }
        }
    val destinationAccountId =
        if (kind == DarkEntryKind.TRANSFER && prefill.destinationAccountId != null) {
            val match = accounts.firstOrNull { it.accountId == prefill.destinationAccountId }
            when {
                match == null -> {
                    issues += QuickEntryTemplateIssue.TO_ACCOUNT_UNAVAILABLE
                    null
                }
                sourceAccountId != null && match.accountId.value == sourceAccountId -> {
                    issues += QuickEntryTemplateIssue.TO_ACCOUNT_UNAVAILABLE
                    null
                }
                else -> match.accountId.value
            }
        } else {
            null
        }
    val categoryId =
        if ((kind == DarkEntryKind.EXPENSE || kind == DarkEntryKind.INCOME) && prefill.categoryId != null) {
            val categories = darkQuickEntryActiveCategories(options, kind)
            val match = categories.firstOrNull { it.categoryId == prefill.categoryId }
            if (match == null) {
                issues += QuickEntryTemplateIssue.CATEGORY_UNAVAILABLE
                null
            } else {
                match.categoryId.value
            }
        } else {
            null
        }
    val currencyMatches = prefill.currencyCode == null || prefill.currencyCode == options.currency.code
    if (!currencyMatches) issues += QuickEntryTemplateIssue.ACCOUNT_CURRENCY_MISMATCH
    val amountMinor = prefill.amountMinor
    if (amountMinor != null) {
        if (prefill.currencyCode == null) issues += QuickEntryTemplateIssue.CURRENCY_REQUIRED
        if (amountMinor <= 0L) issues += QuickEntryTemplateIssue.AMOUNT_INVALID
    }
    val amountText =
        if (amountMinor != null && amountMinor > 0L && prefill.currencyCode != null && currencyMatches) {
            formatMinorUnits(amountMinor, options.currency.precision)
        } else {
            ""
        }
    val issueMessages = darkQuickEntryTemplateIssuesMessage(issues.toList())
    val notice =
        listOfNotNull(prefill.notice?.takeIf { it.isNotBlank() }, issueMessages.takeIf { it.isNotBlank() })
            .distinct()
            .joinToString("；")
            .takeIf { it.isNotEmpty() }
    return DarkQuickEntryPrefillResolution(
        kind = kind,
        sourceAccountId = sourceAccountId,
        destinationAccountId = destinationAccountId,
        categoryId = categoryId,
        amountText = amountText,
        note = prefill.note.orEmpty(),
        issues = issues.toList(),
        notice = notice,
    )
}

internal fun darkQuickEntryTemplateModeBadge(template: QuickEntryTemplate): String = if (template.executionMode == QuickEntryExecutionMode.ONE_TAP) "一键记账" else "预填"

internal fun darkQuickEntryTemplateAccountLabel(
    template: QuickEntryTemplate,
    options: DarkEntryOptions,
): String {
    val kind = darkQuickEntryKindOf(template.entryKind)
    val accounts = darkQuickEntryAccounts(options, kind)

    fun labelOf(id: AccountId?): String? = id?.let { wanted -> accounts.firstOrNull { it.accountId == wanted }?.label }
    val source = labelOf(template.accountId)
    if (kind == DarkEntryKind.TRANSFER) {
        val destination = labelOf(template.toAccountId)
        if (template.accountId == null && template.toAccountId == null) return "未指定账户"
        if (source == null) return "账户不可用"
        if (template.toAccountId != null && destination == null) return "$source → 转入账户不可用"
        return if (destination != null) "$source → $destination" else source
    }
    return when {
        template.accountId == null -> "未指定账户"
        source == null -> "账户不可用"
        else -> source
    }
}

internal fun darkQuickEntryTemplateAmountText(
    template: QuickEntryTemplate,
    options: DarkEntryOptions,
    masked: Boolean,
): String {
    val amountMinor = template.amountMinor ?: return ""
    if (amountMinor <= 0L) return ""
    val precision = if (template.currencyCode == null || template.currencyCode == options.currency.code) options.currency.precision else 2
    val currencyCode = template.currencyCode ?: options.currency.code
    val raw = "${formatMinorUnits(amountMinor, precision)} $currencyCode"
    return if (masked) maskAmountText(raw) else raw
}

internal fun darkQuickEntryTemplateSemanticLabel(
    template: QuickEntryTemplate,
    options: DarkEntryOptions,
    masked: Boolean,
): String {
    val parts =
        buildList {
            add(template.name)
            add(darkQuickEntryTemplateModeBadge(template))
            add(darkQuickEntryTemplateAccountLabel(template, options))
            val amount = darkQuickEntryTemplateAmountText(template, options, masked)
            if (amount.isNotEmpty()) add(amount)
            if (!template.enabled) add("已停用")
        }
    return parts.joinToString("，")
}

internal fun darkQuickEntryUnresolvedIntentAmountText(
    intent: QuickEntryOneTapIntent,
    options: DarkEntryOptions,
    masked: Boolean,
): String {
    val precision = if (intent.currencyCode == options.currency.code) options.currency.precision else 2
    val raw = "${formatMinorUnits(intent.amountMinor, precision)} ${intent.currencyCode}"
    return darkDisplayAmount(raw, masked)
}

internal fun darkQuickEntryRecoverySummary(
    intent: QuickEntryOneTapIntent,
    templateName: String?,
    options: DarkEntryOptions,
    masked: Boolean,
): String {
    val kind = darkQuickEntryKindOf(intent.entryKind).label
    val name = templateName ?: "已删除的模板"
    val amount = darkQuickEntryUnresolvedIntentAmountText(intent, options, masked)
    return "$kind · $name · $amount"
}

internal fun darkQuickEntryRecoveryGuidance(
    intent: QuickEntryOneTapIntent,
    issues: List<QuickEntryTemplateIssue> = emptyList(),
): String {
    if (issues.isNotEmpty()) {
        val reason = darkQuickEntryTemplateIssuesMessage(issues)
        return "模板已停用、删除或撤销一键授权（$reason），系统不会自动补写。可按原请求重试，或转为草稿/放弃这笔记录。"
    }
    return if (intent.state == QuickEntryOneTapIntentState.PENDING_DISPATCH) {
        "这笔一键记账尚未完成，系统不会自动补写。可按原请求重试，或转为草稿/放弃这笔记录。"
    } else {
        "上次一键记账结果未确认，系统不会自动重试。可按原请求重试，或转为草稿/放弃这笔记录。"
    }
}

internal fun darkQuickEntryUnresolvedIntentSemanticLabel(
    intent: QuickEntryOneTapIntent,
    templateName: String?,
    options: DarkEntryOptions,
    masked: Boolean,
): String {
    val amount = darkQuickEntryUnresolvedIntentAmountText(intent, options, masked)
    val name = templateName ?: "已删除的模板"
    val recovery =
        when (intent.state) {
            QuickEntryOneTapIntentState.PENDING_DISPATCH ->
                "，可$DARK_QUICK_ENTRY_RECOVERY_ACTION_LABEL（会写入一笔账）"
            QuickEntryOneTapIntentState.UNKNOWN_COMMIT ->
                "，可$DARK_QUICK_ENTRY_UNKNOWN_RECOVERY_ACTION_LABEL（重试或放弃）"
            else -> ""
        }
    return "待核查一键记账，$name，$amount$recovery"
}
