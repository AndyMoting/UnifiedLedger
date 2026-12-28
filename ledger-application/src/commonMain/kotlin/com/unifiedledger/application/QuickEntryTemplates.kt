package com.unifiedledger.application

import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import kotlin.time.Instant

enum class QuickEntryKind {
    EXPENSE,
    INCOME,
    TRANSFER,
    REFUND,
    LEND,
    COLLECT,
}

enum class QuickEntryExecutionMode {
    PREFILL,
    ONE_TAP,
}

enum class QuickEntryTemplateIssue {
    NAME_REQUIRED,
    KIND_UNAVAILABLE,
    CATALOG_UNAVAILABLE,
    ACCOUNT_REQUIRED,
    ACCOUNT_UNAVAILABLE,
    TO_ACCOUNT_REQUIRED,
    TO_ACCOUNT_UNAVAILABLE,
    CATEGORY_REQUIRED,
    CATEGORY_UNAVAILABLE,
    CATEGORY_KIND_MISMATCH,
    CATEGORY_NOT_LEAF,
    AMOUNT_REQUIRED,
    AMOUNT_INVALID,
    CURRENCY_REQUIRED,
    ACCOUNT_CURRENCY_MISMATCH,
    ONE_TAP_NOT_AUTHORIZED,
    ONE_TAP_KIND_UNSUPPORTED,
    TEMPLATE_DISABLED,
    TEMPLATE_NOT_FOUND,
    TEMPLATE_CHANGED,
    NOTE_TOO_LONG,
}

data class QuickEntryTemplate(
    val ledgerId: LedgerId,
    val templateId: String,
    val name: String,
    val entryKind: QuickEntryKind,
    val accountId: AccountId?,
    val toAccountId: AccountId?,
    val categoryId: CategoryId?,
    val amountMinor: Long?,
    val currencyCode: String?,
    val note: String?,
    val executionMode: QuickEntryExecutionMode,
    val oneTapAuthorized: Boolean,
    val enabled: Boolean,
    val sortOrder: Long,
    val revision: Long,
    val createdAt: Instant,
    val updatedAt: Instant,
)

data class QuickEntryTemplateDraft(
    val name: String,
    val entryKind: QuickEntryKind,
    val accountId: AccountId? = null,
    val toAccountId: AccountId? = null,
    val categoryId: CategoryId? = null,
    val amountMinor: Long? = null,
    val currencyCode: String? = null,
    val note: String? = null,
    val executionMode: QuickEntryExecutionMode = QuickEntryExecutionMode.PREFILL,
    val oneTapAuthorized: Boolean = false,
    val enabled: Boolean = true,
    val sortOrder: Long = 0L,
)

fun QuickEntryTemplate.toDraft(): QuickEntryTemplateDraft =
    QuickEntryTemplateDraft(
        name = name,
        entryKind = entryKind,
        accountId = accountId,
        toAccountId = toAccountId,
        categoryId = categoryId,
        amountMinor = amountMinor,
        currencyCode = currencyCode,
        note = note,
        executionMode = executionMode,
        oneTapAuthorized = oneTapAuthorized,
        enabled = enabled,
        sortOrder = sortOrder,
    )

fun QuickEntryTemplateDraft.normalizedForStorage(): QuickEntryTemplateDraft =
    copy(
        name = name.trim(),
        note = note?.trim()?.takeIf { it.isNotEmpty() },
        currencyCode = currencyCode?.trim()?.takeIf { it.isNotEmpty() },
        oneTapAuthorized = executionMode == QuickEntryExecutionMode.ONE_TAP && oneTapAuthorized,
    )

sealed interface QuickEntryTemplateValidation {
    data object Valid : QuickEntryTemplateValidation

    data class Invalid(
        val issues: List<QuickEntryTemplateIssue>,
    ) : QuickEntryTemplateValidation
}

/**
 * Validates an update against the persisted template row. A purely restrictive change — disabling
 * a template or revoking its one-tap authorization — stays legal even when the referenced account
 * or category became inactive after the template was saved: the ordinary draft validation would
 * otherwise block the very transition that reduces exposure.
 */
fun validateQuickEntryTemplateUpdateDraft(
    ledgerId: LedgerId,
    existing: QuickEntryTemplate,
    draft: QuickEntryTemplateDraft,
    catalog: LedgerCatalog,
): QuickEntryTemplateValidation {
    val normalized = draft.normalizedForStorage()
    val reducesExposure =
        (existing.enabled && !normalized.enabled) ||
            (
                existing.executionMode == QuickEntryExecutionMode.ONE_TAP &&
                    (normalized.executionMode != QuickEntryExecutionMode.ONE_TAP || !normalized.oneTapAuthorized)
            )
    val expandsExposure =
        (!existing.enabled && normalized.enabled) ||
            (
                existing.executionMode != QuickEntryExecutionMode.ONE_TAP &&
                    normalized.executionMode == QuickEntryExecutionMode.ONE_TAP
            ) ||
            (!existing.oneTapAuthorized && normalized.oneTapAuthorized)
    val restrictive = reducesExposure && !expandsExposure
    // The relaxed path is only for a change that strictly reduces exposure. No enablement or
    // authorization flag may expand here, and every payload field must stay unchanged: any such
    // movement must still pass the full validation against the current catalog.
    val payloadUnchanged =
        normalized.name == existing.name &&
            normalized.entryKind == existing.entryKind &&
            normalized.accountId == existing.accountId &&
            normalized.toAccountId == existing.toAccountId &&
            normalized.categoryId == existing.categoryId &&
            normalized.amountMinor == existing.amountMinor &&
            normalized.currencyCode == existing.currencyCode &&
            normalized.note == existing.note &&
            normalized.sortOrder == existing.sortOrder
    if (!restrictive || !payloadUnchanged) return validateQuickEntryTemplateDraft(ledgerId, normalized, catalog)
    val issues = LinkedHashSet<QuickEntryTemplateIssue>()
    if (normalized.name.isEmpty()) issues += QuickEntryTemplateIssue.NAME_REQUIRED
    val amount = normalized.amountMinor
    if (amount != null && amount <= 0L) issues += QuickEntryTemplateIssue.AMOUNT_INVALID
    if (validateEntryNote(normalized.note.orEmpty()) != null) issues += QuickEntryTemplateIssue.NOTE_TOO_LONG
    // The persisted schema CHECK requires ONE_TAP to carry one-tap authorization. Clearing the
    // authorization is only a valid restrictive transition when the mode also leaves ONE_TAP.
    if (normalized.executionMode == QuickEntryExecutionMode.ONE_TAP && !normalized.oneTapAuthorized) {
        issues += QuickEntryTemplateIssue.ONE_TAP_NOT_AUTHORIZED
    }
    return if (issues.isEmpty()) {
        QuickEntryTemplateValidation.Valid
    } else {
        QuickEntryTemplateValidation.Invalid(issues.toList())
    }
}

fun validateQuickEntryTemplateDraft(
    ledgerId: LedgerId,
    draft: QuickEntryTemplateDraft,
    catalog: LedgerCatalog,
): QuickEntryTemplateValidation {
    val issues = LinkedHashSet<QuickEntryTemplateIssue>()
    val normalized = draft.normalizedForStorage()
    if (normalized.name.isEmpty()) issues += QuickEntryTemplateIssue.NAME_REQUIRED
    if (validateEntryNote(normalized.note.orEmpty()) != null) issues += QuickEntryTemplateIssue.NOTE_TOO_LONG
    collectPrefillIssues(ledgerId, normalized, catalog, issues)
    if (normalized.executionMode == QuickEntryExecutionMode.ONE_TAP) {
        issues += oneTapFieldIssues(ledgerId, normalized, catalog)
        if (!normalized.oneTapAuthorized) issues += QuickEntryTemplateIssue.ONE_TAP_NOT_AUTHORIZED
    }
    return if (issues.isEmpty()) {
        QuickEntryTemplateValidation.Valid
    } else {
        QuickEntryTemplateValidation.Invalid(issues.toList())
    }
}

fun quickEntryOneTapAdmissionIssues(
    ledgerId: LedgerId,
    draft: QuickEntryTemplateDraft,
    catalog: LedgerCatalog,
): List<QuickEntryTemplateIssue> {
    val normalized = draft.copy(executionMode = QuickEntryExecutionMode.ONE_TAP, oneTapAuthorized = true)
    val issues = LinkedHashSet<QuickEntryTemplateIssue>()
    if (normalized.name.trim().isEmpty()) issues += QuickEntryTemplateIssue.NAME_REQUIRED
    if (validateEntryNote(normalized.note.orEmpty()) != null) issues += QuickEntryTemplateIssue.NOTE_TOO_LONG
    issues += oneTapFieldIssues(ledgerId, normalized.normalizedForStorage(), catalog)
    return issues.toList()
}

fun quickEntryOneTapExecutionIssues(
    ledgerId: LedgerId,
    template: QuickEntryTemplate,
    catalog: LedgerCatalog,
): List<QuickEntryTemplateIssue> {
    val issues = LinkedHashSet<QuickEntryTemplateIssue>()
    if (validateEntryNote(template.note.orEmpty()) != null) issues += QuickEntryTemplateIssue.NOTE_TOO_LONG
    if (!template.enabled) issues += QuickEntryTemplateIssue.TEMPLATE_DISABLED
    if (template.executionMode != QuickEntryExecutionMode.ONE_TAP) {
        issues += QuickEntryTemplateIssue.ONE_TAP_KIND_UNSUPPORTED
        return issues.toList()
    }
    if (!template.oneTapAuthorized) issues += QuickEntryTemplateIssue.ONE_TAP_NOT_AUTHORIZED
    issues += oneTapFieldIssues(ledgerId, template.toDraft(), catalog)
    return issues.toList()
}

fun quickEntryOneTapExecutionIssues(
    ledgerId: LedgerId,
    template: QuickEntryTemplate,
    catalog: LedgerCatalog,
    enabled: Boolean,
): List<QuickEntryTemplateIssue> {
    val effective = if (template.enabled == enabled) template else template.copy(enabled = enabled)
    return quickEntryOneTapExecutionIssues(ledgerId, effective, catalog)
}

private fun collectPrefillIssues(
    ledgerId: LedgerId,
    draft: QuickEntryTemplateDraft,
    catalog: LedgerCatalog,
    issues: MutableSet<QuickEntryTemplateIssue>,
) {
    val amount = draft.amountMinor
    if (amount != null && amount <= 0L) issues += QuickEntryTemplateIssue.AMOUNT_INVALID
    val accountIssue = prefillAccountIssue(ledgerId, draft, catalog)
    if (accountIssue != null) issues += accountIssue
    val toAccountIssue = prefillToAccountIssue(ledgerId, draft, catalog)
    if (toAccountIssue != null) issues += toAccountIssue
    val categoryIssue = prefillCategoryIssue(ledgerId, draft, catalog)
    if (categoryIssue != null) issues += categoryIssue
    val currencyIssue = prefillCurrencyIssue(ledgerId, draft, catalog)
    if (currencyIssue != null) issues += currencyIssue
}

private fun prefillAccountIssue(
    ledgerId: LedgerId,
    draft: QuickEntryTemplateDraft,
    catalog: LedgerCatalog,
): QuickEntryTemplateIssue? {
    val accountId = draft.accountId ?: return null
    val account = activeLedgerAccount(ledgerId, accountId, catalog)
    return when {
        account == null -> QuickEntryTemplateIssue.ACCOUNT_UNAVAILABLE
        draft.entryKind == QuickEntryKind.EXPENSE && !isExpenseOptionAccount(draft, ledgerId, catalog) ->
            QuickEntryTemplateIssue.ACCOUNT_UNAVAILABLE
        draft.entryKind == QuickEntryKind.INCOME && !isIncomeOptionAccount(draft, ledgerId, catalog) ->
            QuickEntryTemplateIssue.ACCOUNT_UNAVAILABLE
        draft.entryKind in ORDINARY_KINDS && !isUsableAsset(account) -> QuickEntryTemplateIssue.ACCOUNT_UNAVAILABLE
        else -> null
    }
}

private fun prefillToAccountIssue(
    ledgerId: LedgerId,
    draft: QuickEntryTemplateDraft,
    catalog: LedgerCatalog,
): QuickEntryTemplateIssue? {
    if (draft.entryKind != QuickEntryKind.TRANSFER || draft.toAccountId == null) return null
    val account = activeLedgerAccount(ledgerId, draft.toAccountId, catalog)
    if (account == null || !isUsableAsset(account)) return QuickEntryTemplateIssue.TO_ACCOUNT_UNAVAILABLE
    return null
}

private fun prefillCategoryIssue(
    ledgerId: LedgerId,
    draft: QuickEntryTemplateDraft,
    catalog: LedgerCatalog,
): QuickEntryTemplateIssue? {
    val categoryId = draft.categoryId ?: return null
    if (draft.entryKind == QuickEntryKind.EXPENSE && !isExpenseOptionCategory(draft, ledgerId, catalog)) {
        return categoryNotOptionIssue(ledgerId, categoryId, CategoryKind.EXPENSE, catalog)
    }
    if (draft.entryKind == QuickEntryKind.INCOME && !isIncomeOptionCategory(draft, ledgerId, catalog)) {
        return categoryNotOptionIssue(ledgerId, categoryId, CategoryKind.INCOME, catalog)
    }
    val category =
        catalog.categories.firstOrNull { it.id == categoryId && it.ledgerId == ledgerId }
            ?: return QuickEntryTemplateIssue.CATEGORY_UNAVAILABLE
    if (!category.active) return QuickEntryTemplateIssue.CATEGORY_UNAVAILABLE
    val expectedKind = expectedCategoryKind(draft.entryKind) ?: return null
    if (category.kind != expectedKind) return QuickEntryTemplateIssue.CATEGORY_KIND_MISMATCH
    return null
}

private fun prefillCurrencyIssue(
    ledgerId: LedgerId,
    draft: QuickEntryTemplateDraft,
    catalog: LedgerCatalog,
): QuickEntryTemplateIssue? {
    val currencyCode = draft.currencyCode ?: return null
    val accountId = draft.accountId ?: return null
    val account = catalog.accounts.firstOrNull { it.id == accountId && it.ledgerId == ledgerId } ?: return null
    return if (account.currency.code != currencyCode) {
        QuickEntryTemplateIssue.ACCOUNT_CURRENCY_MISMATCH
    } else {
        null
    }
}

private fun oneTapFieldIssues(
    ledgerId: LedgerId,
    draft: QuickEntryTemplateDraft,
    catalog: LedgerCatalog,
): List<QuickEntryTemplateIssue> {
    val issues = LinkedHashSet<QuickEntryTemplateIssue>()
    if (draft.entryKind != QuickEntryKind.EXPENSE && draft.entryKind != QuickEntryKind.INCOME) {
        issues += QuickEntryTemplateIssue.ONE_TAP_KIND_UNSUPPORTED
        if (draft.accountId == null) issues += QuickEntryTemplateIssue.ACCOUNT_REQUIRED
        if (draft.categoryId == null) issues += QuickEntryTemplateIssue.CATEGORY_REQUIRED
        if (draft.amountMinor == null) issues += QuickEntryTemplateIssue.AMOUNT_REQUIRED
        if (draft.currencyCode == null) issues += QuickEntryTemplateIssue.CURRENCY_REQUIRED
        return issues.toList()
    }
    if (draft.accountId == null) issues += QuickEntryTemplateIssue.ACCOUNT_REQUIRED
    if (draft.categoryId == null) issues += QuickEntryTemplateIssue.CATEGORY_REQUIRED
    if (draft.amountMinor == null) issues += QuickEntryTemplateIssue.AMOUNT_REQUIRED
    if (draft.currencyCode == null) issues += QuickEntryTemplateIssue.CURRENCY_REQUIRED
    val amount = draft.amountMinor
    if (amount != null && amount <= 0L) issues += QuickEntryTemplateIssue.AMOUNT_INVALID
    val accountId = draft.accountId
    if (accountId != null) {
        val optionAccount = oneTapOptionAccount(ledgerId, draft, catalog, accountId)
        if (optionAccount == null) {
            issues += QuickEntryTemplateIssue.ACCOUNT_UNAVAILABLE
        } else {
            val currencyCode = draft.currencyCode
            if (currencyCode != null && optionAccount.currency.code != currencyCode) {
                issues += QuickEntryTemplateIssue.ACCOUNT_CURRENCY_MISMATCH
            }
        }
    }
    val categoryId = draft.categoryId
    if (categoryId != null) {
        val categoryIssue = oneTapCategoryIssue(ledgerId, draft, catalog, categoryId)
        if (categoryIssue != null) issues += categoryIssue
    }
    return issues.toList()
}

private fun oneTapOptionAccount(
    ledgerId: LedgerId,
    draft: QuickEntryTemplateDraft,
    catalog: LedgerCatalog,
    accountId: AccountId,
): PaymentAccountOption? =
    when (draft.entryKind) {
        QuickEntryKind.EXPENSE ->
            QueryManualExpenseOptions(ledgerId, catalog)
                .queryOptions()
                .paymentAccounts
                .firstOrNull { it.accountId == accountId }
        QuickEntryKind.INCOME ->
            QueryManualIncomeOptions(ledgerId, catalog)
                .queryOptions()
                .receivingAccounts
                .firstOrNull { it.accountId == accountId }
        else -> null
    }

private fun oneTapCategoryIssue(
    ledgerId: LedgerId,
    draft: QuickEntryTemplateDraft,
    catalog: LedgerCatalog,
    categoryId: CategoryId,
): QuickEntryTemplateIssue? =
    when (draft.entryKind) {
        QuickEntryKind.EXPENSE -> {
            val available =
                QueryManualExpenseOptions(ledgerId, catalog)
                    .queryOptions()
                    .expenseCategories
                    .any { it.categoryId == categoryId }
            if (available) null else categoryNotOptionIssue(ledgerId, categoryId, CategoryKind.EXPENSE, catalog)
        }
        QuickEntryKind.INCOME -> {
            val available =
                QueryManualIncomeOptions(ledgerId, catalog)
                    .queryOptions()
                    .incomeCategories
                    .any { it.categoryId == categoryId }
            if (available) null else categoryNotOptionIssue(ledgerId, categoryId, CategoryKind.INCOME, catalog)
        }
        else -> QuickEntryTemplateIssue.CATEGORY_UNAVAILABLE
    }

private fun categoryNotOptionIssue(
    ledgerId: LedgerId,
    categoryId: CategoryId,
    expectedKind: CategoryKind,
    catalog: LedgerCatalog,
): QuickEntryTemplateIssue {
    val category =
        catalog.categories.firstOrNull { it.id == categoryId && it.ledgerId == ledgerId }
            ?: return QuickEntryTemplateIssue.CATEGORY_UNAVAILABLE
    if (!category.active) return QuickEntryTemplateIssue.CATEGORY_UNAVAILABLE
    if (category.kind != expectedKind) return QuickEntryTemplateIssue.CATEGORY_KIND_MISMATCH
    return QuickEntryTemplateIssue.CATEGORY_UNAVAILABLE
}

private fun activeLedgerAccount(
    ledgerId: LedgerId,
    accountId: AccountId,
    catalog: LedgerCatalog,
): Account? =
    catalog.accounts.firstOrNull {
        it.id == accountId && it.ledgerId == ledgerId && it.active
    }

private fun isUsableAsset(account: Account): Boolean = account.kind == AccountKind.ASSET && account.ownedByUser && account.realAccount && account.active

private fun isExpenseOptionAccount(
    draft: QuickEntryTemplateDraft,
    ledgerId: LedgerId,
    catalog: LedgerCatalog,
): Boolean =
    QueryManualExpenseOptions(ledgerId, catalog)
        .queryOptions()
        .paymentAccounts
        .any { it.accountId == draft.accountId }

private fun isIncomeOptionAccount(
    draft: QuickEntryTemplateDraft,
    ledgerId: LedgerId,
    catalog: LedgerCatalog,
): Boolean =
    QueryManualIncomeOptions(ledgerId, catalog)
        .queryOptions()
        .receivingAccounts
        .any { it.accountId == draft.accountId }

private fun isExpenseOptionCategory(
    draft: QuickEntryTemplateDraft,
    ledgerId: LedgerId,
    catalog: LedgerCatalog,
): Boolean =
    QueryManualExpenseOptions(ledgerId, catalog)
        .queryOptions()
        .expenseCategories
        .any { it.categoryId == draft.categoryId }

private fun isIncomeOptionCategory(
    draft: QuickEntryTemplateDraft,
    ledgerId: LedgerId,
    catalog: LedgerCatalog,
): Boolean =
    QueryManualIncomeOptions(ledgerId, catalog)
        .queryOptions()
        .incomeCategories
        .any { it.categoryId == draft.categoryId }

private fun expectedCategoryKind(kind: QuickEntryKind): CategoryKind? =
    when (kind) {
        QuickEntryKind.EXPENSE -> CategoryKind.EXPENSE
        QuickEntryKind.INCOME -> CategoryKind.INCOME
        else -> null
    }

private val ORDINARY_KINDS = setOf(QuickEntryKind.EXPENSE, QuickEntryKind.INCOME)
