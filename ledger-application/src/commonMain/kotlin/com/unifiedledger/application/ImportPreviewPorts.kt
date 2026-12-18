package com.unifiedledger.application

import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.LedgerId

/*
 * D-376 batch 2: the application-layer seams of the import preview.
 *
 * These ports are pure application shapes over the existing import owners. They exist so the host
 * can gather a whole session's account keys, mappings, merchant memories and saved drafts in ONE
 * bounded read each (never N+1 over thousands of rows), and so the pure preview projection in
 * app-ui can be fed by fakes in tests. Nothing here authorizes a confirmation, writes a source
 * fact or changes the content fingerprint.
 */

/** One distinct account-link key of a session with its row count and any stored mapping target. */
data class ImportAccountLinkSummary(
    val accountLinkKey: String,
    val rowCount: Long,
    val mappedAccountId: AccountId? = null,
)

/**
 * The four standard fallback targets of one preview. A null id means the caller did not request
 * (or could not create) that fallback; it is never an empty string or a guessed category.
 */
data class ImportFallbackCategories(
    val otherExpenseCategoryId: CategoryId? = null,
    val otherIncomeCategoryId: CategoryId? = null,
    val wechatRedPacketExpenseCategoryId: CategoryId? = null,
    val wechatRedPacketIncomeCategoryId: CategoryId? = null,
    val transferFeeExpenseCategoryId: CategoryId? = null,
) {
    /** The ordinary fallback for [kind]. */
    fun other(kind: CategoryKind): CategoryId? =
        when (kind) {
            CategoryKind.EXPENSE -> otherExpenseCategoryId
            CategoryKind.INCOME -> otherIncomeCategoryId
        }

    /** The red-packet fallback for [kind]. */
    fun redPacket(kind: CategoryKind): CategoryId? =
        when (kind) {
            CategoryKind.EXPENSE -> wechatRedPacketExpenseCategoryId
            CategoryKind.INCOME -> wechatRedPacketIncomeCategoryId
        }
}

/**
 * Normalizes the display-only readable fields into the provider-neutral merchant memory key.
 *
 * The counterparty text is preferred; a blank value or the parser's placeholder `"/"` falls back
 * to the item text. The result is trimmed, has every run of whitespace collapsed to one space and
 * is lowercased with the Kotlin stdlib (no JVM `Locale`). A blank/`"/"` value yields null, which
 * means "no memory key" rather than a synthetic one.
 */
fun normalizeImportMerchantKey(readableFields: ImportReadableFields?): String? {
    if (readableFields == null) return null
    val raw =
        normalizeImportMerchantText(readableFields.counterpartyText)
            ?: normalizeImportMerchantText(readableFields.itemText)
            ?: return null
    val builder = StringBuilder(raw.length)
    var pendingSpace = false
    for (character in raw.trim()) {
        if (character.isWhitespace()) {
            if (builder.isNotEmpty()) pendingSpace = true
        } else {
            if (pendingSpace) {
                builder.append(' ')
                pendingSpace = false
            }
            builder.append(character)
        }
    }
    val collapsed = builder.toString()
    if (collapsed.isEmpty() || collapsed == "/") return null
    return collapsed.lowercase()
}

private fun normalizeImportMerchantText(value: String?): String? {
    val trimmed = value?.trim().orEmpty()
    if (trimmed.isEmpty() || trimmed == "/") return null
    return trimmed
}

/**
 * The bounded read seam of the session account-link mapping.
 *
 * [loadSessionAccountLinks] reads the whole session in ONE statement: the distinct non-blank
 * `account_link_key`s, their row counts and the current `(ledger, format)` mapping target.
 * [loadAccountMappings] reads every stored `account_link_key -> account_id` of one format in one
 * statement, so the caller never probes per row.
 */
interface ImportAccountLinkReadPort {
    fun loadSessionAccountLinks(
        ledgerId: LedgerId,
        inputRef: String,
    ): List<ImportAccountLinkSummary>

    fun loadAccountMappings(
        ledgerId: LedgerId,
        formatId: String,
    ): Map<String, AccountId>

    /**
     * A1: the session's pending-confirmation rows with `account_link_key IS NULL` and no funding
     * account chosen yet. Defaults keep pre-batch fakes source-compatible; the SQL adapter counts.
     */
    fun countUnlinkedSessionPaymentCandidates(
        ledgerId: LedgerId,
        inputRef: String,
    ): Int = 0

    /** A1: the candidate ids behind [countUnlinkedSessionPaymentCandidates], for session drafts. */
    fun loadUnlinkedSessionPaymentCandidateIds(
        ledgerId: LedgerId,
        inputRef: String,
    ): List<String> = emptyList()
}

/** The batch write seam of the format-scoped account-link mapping. */
interface ImportAccountLinkWritePort {
    /**
     * Upserts [mappings] for `(ledger, format)` as ONE transaction. An empty map is a safe no-op;
     * an update-then-insert per key never changes a key the caller did not pass.
     */
    fun saveAccountMappings(
        ledgerId: LedgerId,
        formatId: String,
        mappings: Map<String, AccountId>,
        updatedAt: String,
    )
}

/** The format-scoped merchant/category memory seam. */
interface ImportMerchantMemoryPort {
    fun loadMerchantCategories(
        ledgerId: LedgerId,
        formatId: String,
    ): Map<String, CategoryId>

    /** Upserts [mappings] for `(ledger, format)` as ONE transaction; an empty map is a no-op. */
    fun saveMerchantCategories(
        ledgerId: LedgerId,
        formatId: String,
        mappings: Map<String, CategoryId>,
        updatedAt: String,
    )
}

/**
 * The bounded prefill read seam: the whole session's saved decision drafts and the ledger's whole
 * `import_mapping` surface, each through ONE statement.
 */
interface ImportSessionPrefillReadPort {
    fun loadSessionDecisionDrafts(
        ledgerId: LedgerId,
        inputRef: String,
    ): Map<ImportCandidateId, ImportDecisionDraftInput>

    fun loadAllImportMappings(ledgerId: LedgerId): List<ImportMappingRecord>
}

/**
 * D-376 batch 3A: the bounded read behind the HIG completion's 「查看已导入月份」 entry.
 *
 * Returns the `YYYY-MM` bucket (Asia/Shanghai, [MonthlyBuckets.bucketKey] / `budgetMonthKey`) of
 * the LATEST EFFECTIVE transaction CREATED BY AN IMPORT, or null when this ledger has no imported
 * transaction at all. "Latest" is the comparable `statistics_at_epoch_nanos` projection (text
 * tie-break), and manual, voided and superseded-version rows never qualify: the read joins
 * `import_confirmation` and `transaction_effective_state`. One statement, no per-row probe.
 */
interface ImportLatestMonthReadPort {
    fun latestImportedStatisticsMonth(ledgerId: LedgerId): String?
}

/**
 * Lazily finds or creates one standard fallback category. Implementations must read before they
 * write: a fallback that already exists (even after a concurrent writer created it) is reused
 * with zero writes, and only the requested fallbacks are ever created.
 */
interface ImportFallbackCategoryPort {
    fun ensureFallbackCategory(
        ledgerId: LedgerId,
        kind: CategoryKind,
        name: String,
    ): CategoryId?

    fun ensureStandardFallbacks(
        ledgerId: LedgerId,
        needExpenseOther: Boolean = true,
        needIncomeOther: Boolean = true,
        needRedPacketExpense: Boolean = false,
        needRedPacketIncome: Boolean = false,
    ): ImportFallbackCategories
}
