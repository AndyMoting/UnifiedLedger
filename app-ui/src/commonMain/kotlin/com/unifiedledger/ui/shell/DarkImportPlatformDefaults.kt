package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportFallbackCategories
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.classifyImportCandidate
import com.unifiedledger.ui.importBatchNeedsRoutePreAppend
import com.unifiedledger.ui.selectable

// ---- Round 4.6: wide-entry fallback helpers (pure, shared by Step 1, Step 2 and 待确认) ----

internal fun darkActiveAssetAccounts(accounts: List<DarkImportAccountOption>): List<DarkImportAccountOption> = accounts.filter { it.kind == AccountKind.ASSET && it.active }

/**
 * The safe platform default asset account: only `ASSET && active` accounts qualify. 微信 prefers
 * 微信零钱/微信, 支付宝 prefers 支付宝, then the first asset account already bound in this session,
 * then the first active asset account.
 */
internal fun darkPlatformDefaultAssetAccount(
    formatId: String?,
    accounts: List<DarkImportAccountOption>,
    sessionBoundAssetAccountIds: List<AccountId> = emptyList(),
): AccountId? {
    val activeAssets = darkActiveAssetAccounts(accounts)
    if (activeAssets.isEmpty()) return null
    val preferredNames =
        when {
            darkImportFormatIsWechat(formatId) -> listOf("微信零钱", "微信")
            darkImportFormatIsAlipay(formatId) -> listOf("支付宝")
            else -> emptyList()
        }
    preferredNames.forEach { name ->
        activeAssets.firstOrNull { it.label.contains(name) }?.let { return it.accountId }
    }
    sessionBoundAssetAccountIds.forEach { accountId ->
        activeAssets.firstOrNull { it.accountId == accountId }?.let { return it.accountId }
    }
    return activeAssets.first().accountId
}

private fun darkImportFormatToken(formatId: String?): String = formatId?.trim()?.lowercase().orEmpty()

internal fun darkImportFormatIsWechat(formatId: String?): Boolean = darkImportFormatToken(formatId).contains("wechat")

private fun darkImportFormatIsAlipay(formatId: String?): Boolean = darkImportFormatToken(formatId).contains("alipay")

private fun darkFallbackCategoryIdForDirection(
    directionToken: String?,
    fallbackCategories: ImportFallbackCategories,
    expenseCategories: List<DarkImportCategoryOption>,
    incomeCategories: List<DarkImportCategoryOption>,
): CategoryId? =
    when (directionToken) {
        "out" -> fallbackCategories.other(CategoryKind.EXPENSE) ?: expenseCategories.firstOrNull()?.categoryId
        "in" -> fallbackCategories.other(CategoryKind.INCOME) ?: incomeCategories.firstOrNull()?.categoryId
        else -> null
    }

/**
 * Step 2 / 待确认 wide-entry fill: for confirmable or route-preappend-able non-transfer rows that
 * still lack a funding account or category, seed the platform default active asset account and the
 * direction's fallback category (else the first active category). Transfer rows only get
 * direction-safe leg prefills from the platform's own accounts (WeChat balance / linked bank /
 * 零钱通, never the same account on both legs) and never a fallback category; the result is only a
 * default draft — the caller never marks these candidates as user-edited.
 */
internal fun darkApplyPlatformImportFallbacks(
    rows: List<ImportReviewRow>,
    drafts: Map<ImportCandidateId, ImportDecisionDraft>,
    accounts: List<DarkImportAccountOption>,
    expenseCategories: List<DarkImportCategoryOption>,
    incomeCategories: List<DarkImportCategoryOption>,
    fallbackCategories: ImportFallbackCategories,
    formatId: String?,
    savedDrafts: Map<ImportCandidateId, ImportDecisionDraft> = emptyMap(),
    sessionBoundAssetAccountIds: List<AccountId> = emptyList(),
    preferredFundingAccountId: AccountId? = null,
    accountMappings: Map<String, AccountId> = emptyMap(),
): Map<ImportCandidateId, ImportDecisionDraft> {
    val activeAssets = darkActiveAssetAccounts(accounts)
    val activeAssetIds = activeAssets.map { it.accountId }.toSet()
    val validPreferred = preferredFundingAccountId?.takeIf { it in activeAssetIds }
    val wechatBalanceId = darkActiveWechatBalanceAccountId(activeAssets)
    val feeExpenseCategoryId =
        fallbackCategories.transferFeeExpenseCategoryId
            ?: expenseCategories
                .firstOrNull { option ->
                    val label = option.label.trim()
                    label == "手续费" || label == "转账手续费"
                }?.categoryId
    val result = LinkedHashMap<ImportCandidateId, ImportDecisionDraft>()
    result.putAll(drafts)
    for (row in rows) {
        if (row.route != null) continue
        val selectable = runCatching { classifyImportCandidate(row).selectable }.getOrDefault(false)
        val needsPreAppend = runCatching { importBatchNeedsRoutePreAppend(row) }.getOrDefault(false)
        if (!selectable && !needsPreAppend) continue
        val effectiveFormat = row.sessionFormatId?.takeIf { it.isNotBlank() } ?: formatId
        val savedDraft = savedDrafts[row.candidateId]
        var draft = result[row.candidateId] ?: savedDraft ?: ImportDecisionDraft()
        if (row.candidateKind == "transfer_flow") {
            if (!darkImportFormatIsWechat(effectiveFormat)) continue
            val itemText =
                row.readableFields
                    ?.itemText
                    ?.trim()
                    .orEmpty()
            val paymentText =
                row.readableFields
                    ?.paymentMethodText
                    ?.trim()
                    .orEmpty()
            val linkKey =
                row.readableFields
                    ?.accountLinkKey
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() && it != "/" }
            if (itemText.contains("零钱通") || paymentText.contains("零钱通")) {
                val qianbaoAccountId =
                    accountMappings["零钱通"]?.takeIf { it in activeAssetIds }
                        ?: activeAssets.firstOrNull { it.label.trim() == "零钱通" }?.accountId
                val linkedAccountId = linkKey?.let { accountMappings[it] }?.takeIf { it in activeAssetIds }
                val (defaultFrom, defaultTo) =
                    when (row.directionToken) {
                        "out" -> linkedAccountId?.takeIf { it != qianbaoAccountId } to qianbaoAccountId
                        "in" -> qianbaoAccountId to linkedAccountId?.takeIf { it != qianbaoAccountId }
                        else -> continue
                    }
                val nextFrom = draft.fromAccountId ?: defaultFrom
                val nextTo = draft.toAccountId ?: defaultTo
                // Partial prefill is intentional: only the resolved 零钱通 account and an explicitly
                // linked leg are used. An unlinked row (e.g. a bank-funded 零钱通 transfer whose
                // payment method is "/") leaves its other leg null instead of guessing 微信零钱.
                if (
                    (nextFrom != null || nextTo != null) &&
                    (nextFrom == null || nextTo == null || nextFrom != nextTo)
                ) {
                    result[row.candidateId] = draft.copy(fromAccountId = nextFrom, toAccountId = nextTo)
                }
                continue
            }
            val balanceId = wechatBalanceId ?: continue
            val resolvedLinkKey = linkKey ?: continue
            val mappedBankId = accountMappings[resolvedLinkKey]?.takeIf { it in activeAssetIds } ?: continue
            if (mappedBankId == balanceId) continue
            val (defaultFrom, defaultTo) =
                when (row.directionToken) {
                    "out" -> balanceId to mappedBankId
                    "in" -> mappedBankId to balanceId
                    else -> continue
                }
            val nextFrom = draft.fromAccountId ?: defaultFrom
            val nextTo = draft.toAccountId ?: defaultTo
            if (nextFrom != nextTo) {
                result[row.candidateId] = draft.copy(fromAccountId = nextFrom, toAccountId = nextTo)
            }
            continue
        }
        val isTransferFeeExpense =
            row.candidateKind == "ordinary_flow" &&
                row.directionToken == "out" &&
                row.sessionReviewMarker?.contains("transfer-fee") == true
        if (isTransferFeeExpense && savedDraft?.fundingAccountId == null) {
            val feeFundingAccountId =
                accountMappings["零钱"]?.takeIf { it in activeAssetIds }
                    ?: wechatBalanceId?.takeIf { darkImportFormatIsWechat(effectiveFormat) }
            if (feeFundingAccountId != null && draft.fundingAccountId == null) {
                draft = draft.copy(fundingAccountId = feeFundingAccountId)
            }
        }
        if (draft.fundingAccountId == null) {
            val fundingAccountId =
                validPreferred
                    ?: darkWechatUnlinkedIncomeAccount(row, formatId, activeAssets)
                    ?: darkPlatformDefaultAssetAccount(
                        formatId = row.sessionFormatId?.takeIf { it.isNotBlank() } ?: formatId,
                        accounts = accounts,
                        sessionBoundAssetAccountIds = sessionBoundAssetAccountIds,
                    )
            if (fundingAccountId != null) draft = draft.copy(fundingAccountId = fundingAccountId)
        }
        if (isTransferFeeExpense && savedDraft?.categoryId == null && feeExpenseCategoryId != null) {
            if (draft.categoryId == null) {
                draft = draft.copy(categoryId = feeExpenseCategoryId)
            }
        }
        if (draft.categoryId == null) {
            val categoryId =
                darkFallbackCategoryIdForDirection(
                    directionToken = row.directionToken,
                    fallbackCategories = fallbackCategories,
                    expenseCategories = expenseCategories,
                    incomeCategories = incomeCategories,
                )
            if (categoryId != null) draft = draft.copy(categoryId = categoryId)
        }
        result[row.candidateId] = draft
    }
    return result
}

private fun darkActiveWechatBalanceAccountId(activeAssets: List<DarkImportAccountOption>): AccountId? =
    activeAssets.firstOrNull { it.label.trim() == "微信零钱" }?.accountId
        ?: activeAssets.firstOrNull { it.label.contains("微信零钱") }?.accountId
        ?: activeAssets.firstOrNull { it.label.trim() == "零钱" }?.accountId

private fun darkWechatUnlinkedIncomeAccount(
    row: ImportReviewRow,
    formatId: String?,
    activeAssets: List<DarkImportAccountOption>,
): AccountId? {
    if (row.directionToken != "in") return null
    val effectiveFormat = row.sessionFormatId?.takeIf { it.isNotBlank() } ?: formatId
    if (!darkImportFormatIsWechat(effectiveFormat)) return null
    val rawKey =
        row.readableFields
            ?.accountLinkKey
            ?.trim()
            .orEmpty()
    if (rawKey.isNotEmpty() && rawKey != "/") return null
    return activeAssets.firstOrNull { it.label.trim() == "微信零钱" }?.accountId
        ?: activeAssets.firstOrNull { it.label.contains("微信零钱") }?.accountId
}
