package com.unifiedledger.ui.shell

import com.unifiedledger.domain.AccountId

/** Semantic tone of one compact preview-row pill chip. */
internal enum class DarkPreviewChipTone {
    NEUTRAL,
    ACCENT,
    WARNING,
    ALERT,
}

/** One concise pill chip rendered on the right of a preview row's second line. */
internal data class DarkPreviewChip(
    val text: String,
    val tone: DarkPreviewChipTone,
)

/** Hard cap on preview-row pills so a row never turns into a wall of metadata tags. */
internal const val MAX_DARK_PREVIEW_CHIPS: Int = 2

private val DARK_PREVIEW_SUBTITLE_NOISE =
    setOf(
        "未选",
        "未选分类",
        "未选账户",
        "未选转出",
        "未选转入",
        "未选资金账户",
        "未选信用账户",
        "未选资产账户",
        "方向未知",
        "-",
        "—",
        "/",
        "null",
    )

/**
 * Normalizes one raw subtitle fragment for de-noised display: trims, collapses internal whitespace,
 * drops blank values and placeholder noise that repeats on every row (`未选分类`, `方向未知`, ...).
 */
internal fun normalizeDarkPreviewSubtitlePart(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    val collapsed = trimmed.replace(Regex("\\s+"), " ")
    if (collapsed.isEmpty() || collapsed in DARK_PREVIEW_SUBTITLE_NOISE) return null
    return collapsed
}

/**
 * Builds the compact second-line subtitle of one preview candidate row from the resolved category,
 * account/channel and date-time fragments. Duplicate segments collapse and placeholder noise is
 * omitted while the date, account and resolved category survive verbatim. Pure, so row de-noising
 * is asserted without Compose.
 */
internal fun formatDarkImportPreviewSubtitle(
    timeText: String,
    accountText: String? = null,
    categoryText: String? = null,
    channelText: String? = null,
): String {
    val parts =
        listOf(categoryText, accountText, channelText, timeText)
            .mapNotNull(::normalizeDarkPreviewSubtitlePart)
            .distinct()
    return parts.joinToString(" · ")
}

/** The resolved category label of a candidate (null when not required or still unresolved). */
internal fun darkPreviewResolvedCategoryLabel(
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
    expenseCategories: List<DarkImportCategoryOption>,
    incomeCategories: List<DarkImportCategoryOption>,
): String? {
    if (!item.needsCategory) return null
    val pool = if (item.usesIncomeCategory) incomeCategories else expenseCategories
    val categoryId = decision.categoryId ?: return null
    return pool.firstOrNull { it.categoryId == categoryId }?.label
}

/** The compact account summary: `A → B` for transfers, otherwise the resolved slot labels. */
internal fun darkPreviewAccountSummary(
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
    accounts: List<DarkImportAccountOption>,
): String? {
    fun accountLabel(accountId: AccountId?): String? =
        accountId?.let { id -> accounts.firstOrNull { it.accountId == id }?.label }

    val showsTransferLegs =
        DarkImportAccountSlot.FROM in item.accountSlots || DarkImportAccountSlot.TO in item.accountSlots
    if (showsTransferLegs) {
        val fromLabel = accountLabel(decision.fromAccountId)
        val toLabel = accountLabel(decision.toAccountId)
        return when {
            fromLabel != null && toLabel != null -> "$fromLabel → $toLabel"
            else -> fromLabel ?: toLabel
        }
    }
    if (item.accountSlots.isEmpty()) return null
    val labels =
        item.accountSlots.mapNotNull { slot ->
            accountLabel(decision.accountIdFor(slot))
        }
    return labels.takeIf { it.isNotEmpty() }?.joinToString(" / ")
}

/** The payment channel / method captured from the source row, when present. */
internal fun darkPreviewChannelLabel(item: DarkImportCandidateItem): String? =
    normalizeDarkPreviewSubtitlePart(item.row.readableFields?.paymentMethodText)

/** Builds the de-noised second-line subtitle for one preview candidate. */
internal fun formatDarkImportPreviewSubtitle(
    item: DarkImportCandidateItem,
    decision: DarkImportConfirmDecision,
    accounts: List<DarkImportAccountOption>,
    expenseCategories: List<DarkImportCategoryOption>,
    incomeCategories: List<DarkImportCategoryOption>,
): String =
    formatDarkImportPreviewSubtitle(
        timeText = item.timeText,
        accountText = darkPreviewAccountSummary(item, decision, accounts),
        categoryText = darkPreviewResolvedCategoryLabel(item, decision, expenseCategories, incomeCategories),
        channelText = darkPreviewChannelLabel(item),
    )

/**
 * Collects at most [MAX_DARK_PREVIEW_CHIPS] concise semantic pills for one preview row, ordered by
 * importance: duplicate/conflict tag, route pre-append hint, non-confirmable status, same-minute
 * transfer hint and missing-required-fields hint. Never repeats a label.
 */
internal fun darkPreviewSemanticChips(
    duplicateStatusLabel: String? = null,
    needsRoutePreAppend: Boolean = false,
    status: DarkImportCandidateStatus = DarkImportCandidateStatus.CONFIRMABLE,
    statusLabel: String = "",
    sameMinuteTransferHint: Boolean = false,
    ready: Boolean = true,
): List<DarkPreviewChip> {
    val chips = mutableListOf<DarkPreviewChip>()
    normalizeDarkPreviewSubtitlePart(duplicateStatusLabel)?.let { label ->
        chips += DarkPreviewChip(label, DarkPreviewChipTone.WARNING)
    }
    if (needsRoutePreAppend) {
        chips += DarkPreviewChip("默认入普通收支", DarkPreviewChipTone.ACCENT)
    }
    if (status != DarkImportCandidateStatus.CONFIRMABLE) {
        val label = normalizeDarkPreviewSubtitlePart(statusLabel) ?: "待核对"
        chips += DarkPreviewChip(label, DarkPreviewChipTone.ALERT)
    }
    if (sameMinuteTransferHint) {
        chips += DarkPreviewChip("同分钟同额", DarkPreviewChipTone.WARNING)
    }
    if (!ready) {
        chips += DarkPreviewChip("待补全", DarkPreviewChipTone.NEUTRAL)
    }
    return chips.distinctBy { it.text }.take(MAX_DARK_PREVIEW_CHIPS)
}
