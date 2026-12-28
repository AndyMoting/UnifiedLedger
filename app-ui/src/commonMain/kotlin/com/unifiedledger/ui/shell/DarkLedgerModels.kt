package com.unifiedledger.ui.shell

import com.unifiedledger.application.AccountCurrencyBalance
import com.unifiedledger.application.BudgetMonthView
import com.unifiedledger.application.CatalogSnapshotView
import com.unifiedledger.application.HomeAmountProjection
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.P806AccountCursor
import com.unifiedledger.application.P806AccountPostingRow
import com.unifiedledger.application.PresentationValue
import com.unifiedledger.application.RecycleBinResult
import com.unifiedledger.application.RecycleBinRow
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionCorrectionRequestSnapshot
import com.unifiedledger.application.TransactionDetail
import com.unifiedledger.application.TransactionVersionHistory
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.application.presentationAmountText
import com.unifiedledger.application.presentationValueText
import com.unifiedledger.application.presentationWallClockText
import com.unifiedledger.application.projectHomeRow
import com.unifiedledger.application.transactionKindBusinessName
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.domain.OriginalAmountSummary
import com.unifiedledger.domain.P705FailureCode
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.TransactionEditOrigin
import com.unifiedledger.ui.accountKindText
import com.unifiedledger.ui.occurredAtLocalDateText
import com.unifiedledger.ui.p705FailureCodeLabel
import com.unifiedledger.ui.p8GroupByDay
import com.unifiedledger.ui.p8ReportingDay
import com.unifiedledger.ui.recycleBinFailureText
import com.unifiedledger.ui.recycleBinRestoreAdmissible
import com.unifiedledger.ui.recycleBinRowText
import com.unifiedledger.ui.theme.LedgerAmountKind
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.time.Instant

// Round 3 dark-shell presentation models (pure UI data, no IO). Every amount stays in exact
// minor units with its own CurrencyUnit; currencies are never summed or converted together.
// Void reasons and notes are carried for display only and are never logged (V-21).

internal const val DARK_LEDGER_READ_FAILED_MESSAGE = "账本暂时读取不到，请稍后再试"
internal const val DARK_LEDGER_NOT_READY_MESSAGE = "账本还没准备好，请稍后再试"
internal const val DARK_LEDGER_GENERATION_CHANGED_MESSAGE = "账本数据已更新，请重试"
internal const val DARK_LEDGER_UNWIRED_MESSAGE = "当前暂不支持读取账本明细"
internal const val DARK_DETAIL_NOT_FOUND_MESSAGE = "这笔记录不存在或已作废"
internal const val DARK_DETAIL_INVALID_MESSAGE = "交易数据不一致，暂时无法查看"
internal const val DARK_DETAIL_READ_FAILED_MESSAGE = "暂时读不到交易详情，请稍后再试"
internal const val DARK_DETAIL_UNWIRED_MESSAGE = "当前暂不支持查看交易详情"
internal const val DARK_ASSETS_READ_FAILED_MESSAGE = "暂时读不到资产，请稍后再试"
internal const val DARK_ASSETS_UNAVAILABLE_MESSAGE = "资产数据暂时不可用，请稍后再试"
internal const val DARK_ASSETS_INVALID_MESSAGE = "资产数据不一致，暂时无法展示"
internal const val DARK_ASSETS_UNWIRED_MESSAGE = "当前暂不支持读取资产"
internal const val DARK_VOID_UNSUPPORTED_MESSAGE = "当前暂不支持作废操作"
internal const val DARK_RESTORE_UNSUPPORTED_MESSAGE = "当前暂不支持恢复操作"
internal const val DARK_ACCOUNT_FLOW_UNWIRED_MESSAGE = "当前暂不支持查看账户流水"
internal const val DARK_ACCOUNT_FLOW_READ_FAILED_MESSAGE = "暂时读不到账户流水，请稍后再试"
internal const val DARK_ACCOUNT_FLOW_EMPTY_MESSAGE = "该账户暂无流水记录"
internal const val DARK_ACCOUNT_STATS_UNWIRED_MESSAGE = "当前暂不支持查看账户统计"
internal const val DARK_ACCOUNT_STATS_READ_FAILED_MESSAGE = "暂时读不到账户统计，请稍后再试"
internal const val DARK_RECYCLE_BIN_UNWIRED_MESSAGE = "当前暂不支持读取回收站"
internal const val DARK_VOID_IDENTITY_CONFLICT_MESSAGE = "这条记录刚才有变动，刷新一下再试"
internal const val DARK_VOID_UNKNOWN_COMMIT_MESSAGE = "提交结果未确认，请点「核对结果」确认，不要重复提交"
internal const val DARK_VOID_RECHECK_ABSENT_MESSAGE = "未找到该次提交记录，可再次核对"
internal const val DARK_VOID_RECHECK_UNAVAILABLE_MESSAGE = "暂时无法核对，请稍后重试"
internal const val DARK_EDIT_UNSUPPORTED_MESSAGE = "当前暂不支持更正记录"
internal const val DARK_EDIT_STALE_VERSION_MESSAGE = "该记录已被更新，请刷新详情后重试"
internal const val DARK_EDIT_UNKNOWN_COMMIT_MESSAGE = "提交结果未确认，请点「核对结果」确认，不要重复提交"
internal const val DARK_EDIT_RECHECK_SNAPSHOT_MISSING_MESSAGE = "缺少核对信息，请刷新详情或重启应用后确认是否已更正"
internal const val DARK_RESTORE_SNAPSHOT_UNAVAILABLE_MESSAGE = "暂时无法准备恢复核对信息，本次未提交，请稍后重试"
internal const val DARK_RESTORE_RECHECK_SNAPSHOT_MISSING_MESSAGE = "缺少核对信息，请刷新回收站或重启应用后确认是否已恢复"

internal fun darkVoidRejectionMessage(code: P705FailureCode): String = "无法作废：${p705FailureCodeLabel(code)}"

internal fun darkCorrectionRejectionMessage(code: P705FailureCode): String = "无法更正：${p705FailureCodeLabel(code)}"

internal fun darkRestoreRejectionMessage(code: P705FailureCode): String = "无法恢复：${p705FailureCodeLabel(code)}"

// ---------------------------------------------------------------- monthly ledger models

data class DarkMonthlyCurrencySummary(
    val currency: CurrencyUnit,
    val ordinaryIncomeMinorUnits: Long,
    val netExpenseMinorUnits: Long,
    val balanceMinorUnits: Long,
    val transactionCount: Int,
) {
    val incomeText: String get() = presentationAmountText(ordinaryIncomeMinorUnits, currency)
    val expenseText: String get() = presentationAmountText(netExpenseMinorUnits, currency)
    val balanceText: String get() = presentationAmountText(balanceMinorUnits, currency)
}

data class DarkBudgetProgress(
    val currency: CurrencyUnit,
    val netExpenseMinorUnits: Long,
    val limitMinorUnits: Long,
    val remainingMinorUnits: Long?,
    val overspentMinorUnits: Long?,
) {
    val isOverspent: Boolean get() = (overspentMinorUnits ?: 0L) > 0L
    val usedText: String get() = presentationAmountText(netExpenseMinorUnits, currency)
    val limitText: String get() = presentationAmountText(limitMinorUnits, currency)
    val remainingText: String? get() = remainingMinorUnits?.let { presentationAmountText(it, currency) }
    val overspentText: String? get() = overspentMinorUnits?.takeIf { it > 0L }?.let { presentationAmountText(it, currency) }
}

/** Neutral copy shown instead of an over-budget or remaining status while amounts are masked. */
internal const val DARK_BUDGET_MASKED_STATUS_TEXT: String = "预算状态已隐藏"

internal fun darkLedgerBudgetStatusText(
    budget: DarkBudgetProgress,
    masked: Boolean,
): String? =
    if (masked) {
        DARK_BUDGET_MASKED_STATUS_TEXT
    } else {
        budget.overspentText?.let { overspent -> "已超支 $overspent" }
            ?: budget.remainingText?.let { remaining -> "剩余 $remaining" }
    }

/**
 * Typed budget read state shared by the Ledger month summary and the Insights budget card.
 * Loading and read failure stay distinct from an honestly unconfigured ("unset") total budget,
 * so a failed read can never be rendered as "设置本月预算".
 */
sealed interface DarkBudgetReadState {
    data object Loading : DarkBudgetReadState

    data object Unset : DarkBudgetReadState

    data class Ready(
        val progress: DarkBudgetProgress,
    ) : DarkBudgetReadState

    data class Failed(
        val reason: String,
    ) : DarkBudgetReadState
}

data class DarkLedgerAmountLine(
    val accountName: String,
    val minorUnits: Long,
    val currency: CurrencyUnit,
    /** Semantic amount role when known; null keeps the legacy posting-sign fallback. */
    val amountKind: LedgerAmountKind? = null,
    /** Typed ordinary-contribution identity; null for funding movement lines. */
    val contributionKind: DarkCalendarContributionKind? = null,
) {
    val text: String get() = presentationAmountText(minorUnits, currency)
}

data class DarkLedgerEntryItem(
    val transactionId: TransactionId,
    val statisticsAt: Instant,
    val occurredAt: Instant,
    val title: String,
    val kindLabel: String,
    val categoryBadges: List<String>,
    val remainingBadgesText: String?,
    val hasUnclassified: Boolean,
    val amountLines: List<DarkLedgerAmountLine>,
    val amountAbsenceText: String?,
    val statisticsText: String,
    val occurredText: String,
    /** Business kind used for the semantic row amount colour; null keeps the legacy sign fallback. */
    val kind: TransactionKind? = null,
    /** Ordinary statistical contributions (EXPENSE/INCOME legs), projected independently per currency. */
    val contributionLines: List<DarkLedgerAmountLine> = emptyList(),
    /** Explicit projection failure for ordinary contributions; null when a ready projection applies. */
    val contributionAbsenceText: String? = null,
) {
    val statisticsDate: LocalDate get() = p8ReportingDay(statisticsAt)
}

data class DarkLedgerDayGroup(
    val date: LocalDate,
    val items: List<DarkLedgerEntryItem>,
) {
    val count: Int get() = items.size
    val label: String get() = "${date.monthNumber}月${date.dayOfMonth}日"
}

/** One reporting day's whole-day ordinary snapshot (all axis currencies), used by day headers. */
data class DarkLedgerDaySummary(
    val date: LocalDate,
    val currencies: List<DarkMonthlyCurrencySummary>,
    val transactionCount: Int,
) {
    val label: String get() = "${date.monthNumber}月${date.dayOfMonth}日"
}

data class DarkLedgerMonthData(
    val month: YearMonth,
    val currentMonth: YearMonth,
    val selectableMonths: List<YearMonth>,
    val summaries: List<DarkMonthlyCurrencySummary>,
    val budgetProgress: DarkBudgetReadState,
    val dayGroups: List<DarkLedgerDayGroup>,
    val total: Int,
    val nextCursor: LedgerCurrentStateReadPort.LedgerFlowCursor?,
    val latestActivityMonth: YearMonth? = null,
    /** Sparse whole-day ordinary snapshot of the loaded month, ascending by date. */
    val daySummaries: List<DarkLedgerDaySummary> = emptyList(),
    /** True when [daySummaries] came from the authoritative monthly fold (absent date = zero rows). */
    val daySummariesKnown: Boolean = false,
    /** Current local date in Asia/Shanghai resolved from the ledger clock at load time. */
    val today: LocalDate = currentMonth.firstDay,
) {
    val items: List<DarkLedgerEntryItem> get() = dayGroups.flatMap { it.items }
    val isEmptyMonth: Boolean get() = total <= 0
    val budgetRead: DarkBudgetReadState get() = budgetProgress
}

sealed interface DarkLedgerMonthResult {
    data class Loaded(
        val data: DarkLedgerMonthData,
        val generation: Int? = null,
    ) : DarkLedgerMonthResult

    data class Unavailable(
        val message: String,
    ) : DarkLedgerMonthResult
}

/**
 * Landing disposition for one ledger month read: a superseded request is discarded without
 * touching the newer request's state, a rejected generation on the latest request becomes a
 * retryable error instead of leaving loading stuck forever, and only a current landing applies.
 */
internal sealed interface DarkLedgerMonthLandingOutcome {
    data object Land : DarkLedgerMonthLandingOutcome

    data object Superseded : DarkLedgerMonthLandingOutcome

    data class Retryable(
        val message: String,
    ) : DarkLedgerMonthLandingOutcome
}

internal fun darkLedgerMonthLandingOutcome(
    requestSequence: Long,
    currentSequence: Long,
    resultGeneration: Int?,
    isCurrentGeneration: (Int?) -> Boolean,
): DarkLedgerMonthLandingOutcome =
    when {
        requestSequence != currentSequence -> DarkLedgerMonthLandingOutcome.Superseded
        resultGeneration != null && !isCurrentGeneration(resultGeneration) ->
            DarkLedgerMonthLandingOutcome.Retryable(DARK_LEDGER_GENERATION_CHANGED_MESSAGE)
        else -> DarkLedgerMonthLandingOutcome.Land
    }

/** Landing rule for a month read: both the request sequence and captured lease generation must
 * still be current; a late previous-month or superseded-generation response is discarded. */
internal fun darkLedgerMonthLandingIsCurrent(
    requestSequence: Long,
    currentSequence: Long,
    resultGeneration: Int?,
    isCurrentGeneration: (Int?) -> Boolean,
): Boolean =
    darkLedgerMonthLandingOutcome(
        requestSequence = requestSequence,
        currentSequence = currentSequence,
        resultGeneration = resultGeneration,
        isCurrentGeneration = isCurrentGeneration,
    ) == DarkLedgerMonthLandingOutcome.Land

sealed interface DarkLedgerPageResult {
    data class Loaded(
        val items: List<DarkLedgerEntryItem>,
        val nextCursor: LedgerCurrentStateReadPort.LedgerFlowCursor?,
    ) : DarkLedgerPageResult

    data class Unavailable(
        val message: String,
    ) : DarkLedgerPageResult
}

// ---------------------------------------------------------------- transaction detail models

data class DarkDetailLeg(
    val accountName: String,
    val categoryName: String?,
    val amount: Money,
) {
    val amountText: String get() = presentationAmountText(amount.minorUnits, amount.currency)
    val categoryText: String get() = categoryName ?: "未分类"
}

data class DarkTransactionDetailData(
    val transactionId: TransactionId,
    val kind: TransactionKind,
    val kindLabel: String,
    val legs: List<DarkDetailLeg>,
    val occurredAtText: String,
    val statisticsAtText: String,
    val creationEntryLabel: String,
    val note: String?,
    val canVoid: Boolean,
    val currentVersionId: TransactionVersionId? = null,
    val canEdit: Boolean = false,
    val editOrigin: TransactionEditOrigin? = null,
    val editCategoryOptions: List<Pair<CategoryId, String>> = emptyList(),
    val editAccountOptions: List<Pair<AccountId, String>> = emptyList(),
    val versionHistory: List<DarkVersionHistoryItem> = emptyList(),
    val versionHistoryError: String? = null,
    val originalAmountInfo: OriginalAmountInfo? = null,
    val originalAmountSummary: OriginalAmountSummary? = null,
    val originalAmountHistory: List<DarkOriginalAmountHistoryItem> = emptyList(),
    val originalAmountHistoryError: String? = null,
    val isVoided: Boolean = false,
    /** Raw persisted times for the statistics month projection; text fields stay display-only. */
    val occurredAt: Instant? = null,
    val statisticsAt: Instant? = null,
)

/** One read-only financial version row of the detail's `版本历史` block. */
data class DarkVersionHistoryItem(
    val versionNumber: Int,
    val isCurrent: Boolean,
    val occurredAtText: String,
    val statisticsAtText: String,
    val noteText: String?,
)

/** One immutable annotation revision carrying original-currency metadata (B13). */
data class DarkOriginalAmountHistoryItem(
    val annotationRevision: Long,
    val isCurrent: Boolean,
    val observedTransactionVersionId: TransactionVersionId,
    val requestId: String,
    val createdAt: String,
    val originalAmountInfo: OriginalAmountInfo? = null,
)

sealed interface DarkTransactionDetailResult {
    data class Loaded(
        val data: DarkTransactionDetailData,
    ) : DarkTransactionDetailResult

    data class Unavailable(
        val message: String,
    ) : DarkTransactionDetailResult
}

sealed interface DarkVoidResult {
    data object Created : DarkVoidResult

    data class Rejected(
        val message: String,
    ) : DarkVoidResult

    data class UnknownCommit(
        val message: String,
        val requestId: RequestId,
        val snapshot: TransactionVoidRequestSnapshot,
    ) : DarkVoidResult
}

/** Result family of the dark-shell transaction correction; stale stays distinct from rejected. */
sealed interface DarkCorrectionResult {
    data object Created : DarkCorrectionResult

    data class StaleCurrentVersion(
        val message: String,
    ) : DarkCorrectionResult

    data class Rejected(
        val message: String,
    ) : DarkCorrectionResult

    data class UnknownCommit(
        val message: String,
        val requestId: RequestId,
        val snapshot: TransactionCorrectionRequestSnapshot,
    ) : DarkCorrectionResult
}

// ---------------------------------------------------------------- recycle-bin models

/** One display-ready recycle-bin row; amounts stay in exact minor units and reasons are display-only. */
data class DarkRecycleBinItem(
    val transactionId: TransactionId,
    val title: String,
    val kindLabel: String,
    val amountText: String,
    val reasonText: String,
    val voidedAtText: String,
    val dependenciesText: String,
    val restoreAdmissible: Boolean,
    val restoreStatusText: String,
)

sealed interface DarkRecycleBinResult {
    data class Loaded(
        val items: List<DarkRecycleBinItem>,
    ) : DarkRecycleBinResult

    data class Unavailable(
        val message: String,
    ) : DarkRecycleBinResult
}

// ---------------------------------------------------------------- asset models

data class DarkAssetCurrencyBlock(
    val currency: CurrencyUnit,
    val assetMinorUnits: Long,
    val liabilityMinorUnits: Long,
    val netMinorUnits: Long,
) {
    val assetText: String get() = presentationAmountText(assetMinorUnits, currency)
    val liabilityText: String get() = presentationAmountText(liabilityMinorUnits, currency)
    val netText: String get() = presentationAmountText(netMinorUnits, currency)
}

data class DarkAssetAccountItem(
    val accountId: AccountId,
    val name: String,
    val kindLabel: String,
    val active: Boolean,
    val currency: CurrencyUnit,
    val minorUnits: Long,
    val kind: AccountKind = AccountKind.ASSET,
) {
    val displayName: String get() = if (active) name else "$name（已停用）"
    val balanceText: String get() = presentationAmountText(minorUnits, currency)
}

data class DarkAssetsData(
    val currencyBlocks: List<DarkAssetCurrencyBlock>,
    val assetAccounts: List<DarkAssetAccountItem>,
    val liabilityAccounts: List<DarkAssetAccountItem>,
) {
    val isEmpty: Boolean get() = currencyBlocks.isEmpty() && assetAccounts.isEmpty() && liabilityAccounts.isEmpty()
    val assetSectionTitle: String get() = "资产 · ${assetAccounts.size} 个账户"
    val liabilitySectionTitle: String get() = "负债 · ${liabilityAccounts.size} 个账户"
}

sealed interface DarkAssetsResult {
    data class Loaded(
        val data: DarkAssetsData,
    ) : DarkAssetsResult

    data class Unavailable(
        val message: String,
    ) : DarkAssetsResult
}

// ---------------------------------------------------------------- account flow models

data class DarkAccountPostingItem(
    val postingId: PostingId,
    val transactionId: TransactionId,
    val occurredAt: Instant,
    val dateText: String,
    val title: String,
    val kindLabel: String,
    val minorUnits: Long,
    val currency: CurrencyUnit,
) {
    val amountText: String get() = presentationAmountText(minorUnits, currency)
}

data class DarkAccountFlowPageData(
    val items: List<DarkAccountPostingItem>,
    val totalCount: Int,
    val nextCursor: P806AccountCursor?,
)

sealed interface DarkAccountFlowResult {
    data class Loaded(
        val data: DarkAccountFlowPageData,
    ) : DarkAccountFlowResult

    data class Unavailable(
        val message: String,
    ) : DarkAccountFlowResult
}

/** One bounded whole-history account aggregate in exact signed minor units. */
data class DarkAccountStatsItem(
    val currency: CurrencyUnit,
    val inflowMinorUnits: Long,
    val outflowMinorUnits: Long,
    val netMinorUnits: Long,
    val postingCount: Int,
)

data class DarkAccountStatsData(
    val accountId: AccountId,
    val items: List<DarkAccountStatsItem> = emptyList(),
)

sealed interface DarkAccountStatsResult {
    data class Loaded(
        val data: DarkAccountStatsData,
    ) : DarkAccountStatsResult

    data class Unavailable(
        val message: String,
    ) : DarkAccountStatsResult
}

// ---------------------------------------------------------------- pure projections

internal fun darkLedgerEntryItem(
    row: LedgerEntryRow,
    snapshot: CatalogSnapshotView?,
    catalog: LedgerCatalog?,
): DarkLedgerEntryItem {
    val projection = projectHomeRow(row, snapshot, catalog)
    val amounts = projection.amounts
    return DarkLedgerEntryItem(
        transactionId = row.transactionId,
        statisticsAt = row.statisticsAt,
        occurredAt = row.occurredAt,
        title = projection.title,
        kindLabel = transactionKindBusinessName(row.kind),
        categoryBadges = projection.categoryBadges.map { "#${it.displayName}" },
        remainingBadgesText = if (projection.remainingCategoryCount > 0) "其余 ${projection.remainingCategoryCount} 个" else null,
        hasUnclassified = projection.hasUnclassified,
        amountLines =
            (amounts as? HomeAmountProjection.Lines)?.lines.orEmpty().map { line ->
                DarkLedgerAmountLine(
                    accountName = line.accountName,
                    minorUnits = line.amount.minorUnits,
                    currency = line.amount.currency,
                    amountKind = darkLedgerAmountKindForTransaction(row.kind),
                )
            },
        amountAbsenceText =
            when (amounts) {
                HomeAmountProjection.NotLoaded -> presentationValueText(PresentationValue.NotLoaded)
                HomeAmountProjection.Failed -> presentationValueText(PresentationValue.Failed)
                is HomeAmountProjection.Lines -> null
            },
        statisticsText = projection.times.statistics.text(),
        occurredText = projection.times.occurred.text(),
        kind = row.kind,
    )
}

/** One ordinary statistical contribution line of a row, measured per currency. */
internal sealed interface DarkCalendarContributionProjection {
    data class Ready(
        val lines: List<DarkCalendarContributionLine>,
    ) : DarkCalendarContributionProjection

    data object NotLoaded : DarkCalendarContributionProjection

    data object Failed : DarkCalendarContributionProjection

    data object Overflow : DarkCalendarContributionProjection
}

enum class DarkCalendarContributionKind(
    val label: String,
) {
    NET_EXPENSE("净支出"),
    ORDINARY_INCOME("普通收入"),
}

internal fun darkLedgerAmountKindForTransaction(kind: TransactionKind?): LedgerAmountKind? =
    when (kind) {
        TransactionKind.ACCOUNT_TRANSFER -> LedgerAmountKind.Transfer
        TransactionKind.INCOME -> LedgerAmountKind.Income
        TransactionKind.EXPENSE -> LedgerAmountKind.Expense
        else -> null
    }

internal fun DarkCalendarContributionKind.ledgerAmountKind(): LedgerAmountKind =
    when (this) {
        DarkCalendarContributionKind.NET_EXPENSE -> LedgerAmountKind.Expense
        DarkCalendarContributionKind.ORDINARY_INCOME -> LedgerAmountKind.Income
    }

internal data class DarkCalendarContributionLine(
    val kind: DarkCalendarContributionKind,
    val minorUnits: Long,
    val currency: CurrencyUnit,
)

/**
 * Projects one row's ordinary statistical contribution (EXPENSE account legs with ledger sign,
 * INCOME account legs negated) separately from the home row's funding movements. Every addition
 * and sign inversion is checked integer arithmetic per currency; an overflow is explicit.
 */
internal fun darkCalendarOrdinaryContributions(
    row: LedgerEntryRow,
    catalog: LedgerCatalog?,
): DarkCalendarContributionProjection {
    val accounts = catalog?.accounts?.associateBy { account -> account.id } ?: return DarkCalendarContributionProjection.NotLoaded
    val netExpense = LinkedHashMap<CurrencyUnit, Long>()
    val ordinaryIncome = LinkedHashMap<CurrencyUnit, Long>()
    for (posting in row.postings) {
        val account = accounts[posting.accountId] ?: return DarkCalendarContributionProjection.Failed
        val currency = posting.amount.currency
        when (account.kind) {
            AccountKind.EXPENSE -> {
                val next =
                    darkCheckedAdd(netExpense[currency] ?: 0L, posting.amount.minorUnits)
                        ?: return DarkCalendarContributionProjection.Overflow
                netExpense[currency] = next
            }
            AccountKind.INCOME -> {
                val incomePart =
                    darkCheckedSubtract(0L, posting.amount.minorUnits)
                        ?: return DarkCalendarContributionProjection.Overflow
                val next =
                    darkCheckedAdd(ordinaryIncome[currency] ?: 0L, incomePart)
                        ?: return DarkCalendarContributionProjection.Overflow
                ordinaryIncome[currency] = next
            }
            AccountKind.ASSET,
            AccountKind.LIABILITY,
            AccountKind.EQUITY,
            -> Unit
        }
    }
    val currencies =
        (netExpense.keys + ordinaryIncome.keys)
            .distinct()
            .sortedWith(compareBy({ it.code }, { it.precision }))
    val lines = ArrayList<DarkCalendarContributionLine>()
    for (currency in currencies) {
        (netExpense[currency] ?: 0L).takeIf { it != 0L }?.let { amount ->
            lines += DarkCalendarContributionLine(DarkCalendarContributionKind.NET_EXPENSE, amount, currency)
        }
        (ordinaryIncome[currency] ?: 0L).takeIf { it != 0L }?.let { amount ->
            lines += DarkCalendarContributionLine(DarkCalendarContributionKind.ORDINARY_INCOME, amount, currency)
        }
    }
    return DarkCalendarContributionProjection.Ready(lines)
}

/** Calendar day-drilldown row: funding movements stay secondary, contributions are primary. */
internal fun darkCalendarEntryItem(
    row: LedgerEntryRow,
    snapshot: CatalogSnapshotView?,
    catalog: LedgerCatalog?,
): DarkLedgerEntryItem {
    val base = darkLedgerEntryItem(row, snapshot, catalog)
    return when (val contributions = darkCalendarOrdinaryContributions(row, catalog)) {
        is DarkCalendarContributionProjection.Ready ->
            base.copy(
                contributionLines =
                    contributions.lines.map { line ->
                        DarkLedgerAmountLine(
                            accountName = line.kind.label,
                            minorUnits = line.minorUnits,
                            currency = line.currency,
                            amountKind = line.kind.ledgerAmountKind(),
                            contributionKind = line.kind,
                        )
                    },
                contributionAbsenceText = null,
            )
        DarkCalendarContributionProjection.NotLoaded ->
            base.copy(contributionAbsenceText = presentationValueText(PresentationValue.NotLoaded))
        DarkCalendarContributionProjection.Failed ->
            base.copy(contributionAbsenceText = presentationValueText(PresentationValue.Failed))
        DarkCalendarContributionProjection.Overflow ->
            base.copy(contributionAbsenceText = CALENDAR_CONTRIBUTION_OVERFLOW_TEXT)
    }
}

/** Groups already display-ordered rows by reporting day, preserving row order. */
internal fun darkLedgerDayGroups(
    orderedRows: List<LedgerEntryRow>,
    snapshot: CatalogSnapshotView?,
    catalog: LedgerCatalog?,
): List<DarkLedgerDayGroup> =
    p8GroupByDay(orderedRows).map { group ->
        DarkLedgerDayGroup(
            date = group.date,
            items = group.rows.map { row -> darkLedgerEntryItem(row, snapshot, catalog) },
        )
    }

/** Re-applies the frozen flow-list display order after merging newly loaded pages. */
internal fun darkSortEntryItemsForDisplay(items: List<DarkLedgerEntryItem>): List<DarkLedgerEntryItem> =
    items.sortedWith(
        compareByDescending<DarkLedgerEntryItem> { it.statisticsAt }
            .thenByDescending { it.occurredAt }
            .thenBy { it.transactionId.value },
    )

internal fun darkGroupEntryItemsByDay(items: List<DarkLedgerEntryItem>): List<DarkLedgerDayGroup> {
    if (items.isEmpty()) return emptyList()
    val buckets = LinkedHashMap<LocalDate, MutableList<DarkLedgerEntryItem>>()
    for (item in items) {
        buckets.getOrPut(item.statisticsDate) { ArrayList() }.add(item)
    }
    return buckets.map { (date, dayItems) -> DarkLedgerDayGroup(date = date, items = dayItems) }
}

internal fun darkMonthlySummaries(activity: MonthlyActivity): List<DarkMonthlyCurrencySummary> =
    activity.currencies.map { row ->
        DarkMonthlyCurrencySummary(
            currency = row.currency,
            ordinaryIncomeMinorUnits = row.ordinaryIncomeMinorUnits,
            netExpenseMinorUnits = row.netExpenseMinorUnits,
            balanceMinorUnits = row.balanceMinorUnits,
            transactionCount = row.transactionCount,
        )
    }

internal fun darkLedgerDaySummaries(activity: MonthlyActivity): List<DarkLedgerDaySummary> =
    activity.days
        .sortedBy { it.date }
        .map { day ->
            DarkLedgerDaySummary(
                date = day.date,
                currencies =
                    day.currencies.map { row ->
                        DarkMonthlyCurrencySummary(
                            currency = row.currency,
                            ordinaryIncomeMinorUnits = row.ordinaryIncomeMinorUnits,
                            netExpenseMinorUnits = row.netExpenseMinorUnits,
                            balanceMinorUnits = row.balanceMinorUnits,
                            transactionCount = row.transactionCount,
                        )
                    },
                transactionCount = day.transactionCount,
            )
        }

/**
 * Maps one landed month view to the typed budget read state. A missing total observation or a
 * total whose limit is missing (closed / not yet set, even when the configuration row and its
 * revision still exist) is [DarkBudgetReadState.Unset]; category budgets remain untouched in the
 * view. A monitored zero limit is a valid [DarkBudgetReadState.Ready] budget, never unset.
 */
internal fun darkBudgetReadFrom(view: BudgetMonthView): DarkBudgetReadState {
    val total = view.total?.budgetMonth ?: return DarkBudgetReadState.Unset
    val limit = total.limitMinorUnits ?: return DarkBudgetReadState.Unset
    return DarkBudgetReadState.Ready(
        DarkBudgetProgress(
            currency = total.currency,
            netExpenseMinorUnits = total.netExpenseMinorUnits,
            limitMinorUnits = limit,
            remainingMinorUnits = total.remainingMinorUnits,
            overspentMinorUnits = total.overspentMinorUnits,
        ),
    )
}

internal fun darkBudgetProgressFrom(view: BudgetMonthView): DarkBudgetProgress? = (darkBudgetReadFrom(view) as? DarkBudgetReadState.Ready)?.progress

internal fun darkTransactionDetailData(
    detail: TransactionDetail,
    canVoid: Boolean,
    canEdit: Boolean = false,
    editOrigin: TransactionEditOrigin? = null,
    editCategoryOptions: List<Pair<CategoryId, String>> = emptyList(),
    editAccountOptions: List<Pair<AccountId, String>> = emptyList(),
    versionHistory: List<DarkVersionHistoryItem> = emptyList(),
    versionHistoryError: String? = null,
    originalAmountInfo: OriginalAmountInfo? = null,
    originalAmountSummary: OriginalAmountSummary? = null,
    originalAmountHistory: List<DarkOriginalAmountHistoryItem> = emptyList(),
    originalAmountHistoryError: String? = null,
): DarkTransactionDetailData =
    DarkTransactionDetailData(
        transactionId = detail.transactionId,
        kind = detail.kind,
        kindLabel = transactionKindBusinessName(detail.kind),
        legs =
            detail.legs.map { leg ->
                DarkDetailLeg(
                    accountName = leg.accountName,
                    categoryName = leg.categoryName,
                    amount = leg.amount,
                )
            },
        occurredAtText = presentationWallClockText(detail.occurredAt),
        statisticsAtText = presentationWallClockText(detail.statisticsAt),
        creationEntryLabel = detail.creationEntry.label,
        note = detail.note,
        canVoid = canVoid,
        isVoided = false,
        currentVersionId = detail.currentVersionId,
        canEdit = canEdit,
        editOrigin = editOrigin,
        editCategoryOptions = editCategoryOptions,
        editAccountOptions = editAccountOptions,
        versionHistory = versionHistory,
        versionHistoryError = versionHistoryError,
        originalAmountInfo = originalAmountInfo,
        originalAmountSummary = originalAmountSummary,
        originalAmountHistory = originalAmountHistory,
        originalAmountHistoryError = originalAmountHistoryError,
        occurredAt = detail.occurredAt,
        statisticsAt = detail.statisticsAt,
    )

internal fun darkVersionHistoryItems(history: TransactionVersionHistory): List<DarkVersionHistoryItem> =
    history.versions.map { version ->
        DarkVersionHistoryItem(
            versionNumber = version.versionNumber,
            isCurrent = version.id == history.currentVersionId,
            occurredAtText = presentationWallClockText(version.times.occurredAt),
            statisticsAtText = presentationWallClockText(version.times.statisticsAt),
            noteText = version.note,
        )
    }

internal fun darkRecycleBinItem(row: RecycleBinRow): DarkRecycleBinItem {
    val text = recycleBinRowText(row)
    val amountPosting = row.voided.postings.firstOrNull { it.amount.minorUnits > 0L } ?: row.voided.postings.firstOrNull()
    return DarkRecycleBinItem(
        transactionId = row.voided.transactionId,
        title = text.title,
        kindLabel = transactionKindBusinessName(row.voided.kind),
        amountText = amountPosting?.let { presentationAmountText(it.amount.minorUnits, it.amount.currency) }.orEmpty(),
        reasonText = text.reason,
        voidedAtText = text.voidTime,
        dependenciesText = text.dependencies,
        restoreAdmissible = recycleBinRestoreAdmissible(row),
        restoreStatusText = text.restoreStatus,
    )
}

internal fun darkRecycleBinResultFrom(result: RecycleBinResult): DarkRecycleBinResult =
    when (result) {
        is RecycleBinResult.Success -> DarkRecycleBinResult.Loaded(result.rows.map(::darkRecycleBinItem))
        RecycleBinResult.InvalidState,
        RecycleBinResult.Unavailable,
        -> DarkRecycleBinResult.Unavailable(recycleBinFailureText(result) ?: DARK_RECYCLE_BIN_UNWIRED_MESSAGE)
    }

/** A row offers restore only when the catalog check admits it and the restore surface is wired. */
internal fun darkRecycleBinRestoreAllowed(
    item: DarkRecycleBinItem,
    restoreAvailable: Boolean,
): Boolean = item.restoreAdmissible && restoreAvailable

internal fun darkAccountPostingItem(row: P806AccountPostingRow): DarkAccountPostingItem =
    DarkAccountPostingItem(
        postingId = row.postingId,
        transactionId = row.transactionId,
        occurredAt = row.occurredAt,
        dateText = occurredAtLocalDateText(row.occurredAt),
        title =
            row.note?.trim()?.takeIf { it.isNotEmpty() }
                ?: row.categoryName?.trim()?.takeIf { it.isNotEmpty() }
                ?: transactionKindBusinessName(row.kind),
        kindLabel = transactionKindBusinessName(row.kind),
        minorUnits = row.amount.minorUnits,
        currency = row.amount.currency,
    )

internal fun darkAssetsDataFrom(
    snapshot: CatalogSnapshotView,
    state: LedgerCurrentState,
): DarkAssetsData? {
    val balancesByAccountId = state.balances.associateBy { it.accountId }
    val blocks = darkAssetCurrencyBlocks(snapshot.manageableAccounts, state.balances) ?: return null
    val assetAccounts =
        snapshot.manageableAccounts
            .filter { it.kind == AccountKind.ASSET }
            .map { account -> darkAssetAccountItem(account, balancesByAccountId) }
    val liabilityAccounts =
        snapshot.manageableAccounts
            .filter { it.kind == AccountKind.LIABILITY }
            .map { account -> darkAssetAccountItem(account, balancesByAccountId) }
    return DarkAssetsData(
        currencyBlocks = blocks,
        assetAccounts = assetAccounts,
        liabilityAccounts = liabilityAccounts,
    )
}

private fun darkAssetCurrencyBlocks(
    accounts: List<ManageableAccountView>,
    balances: List<AccountCurrencyBalance>,
): List<DarkAssetCurrencyBlock>? {
    val kindByAccountId = accounts.associate { it.accountId to it.kind }
    val assetSums = LinkedHashMap<CurrencyUnit, Long>()
    val liabilitySums = LinkedHashMap<CurrencyUnit, Long>()
    val currencies = LinkedHashSet<CurrencyUnit>()
    for (balance in balances) {
        val kind = kindByAccountId[balance.accountId] ?: continue
        when (kind) {
            AccountKind.ASSET -> {
                val next = darkCheckedAdd(assetSums[balance.currency] ?: 0L, balance.displayMinorUnits) ?: return null
                assetSums[balance.currency] = next
                currencies.add(balance.currency)
            }
            AccountKind.LIABILITY -> {
                val next = darkCheckedAdd(liabilitySums[balance.currency] ?: 0L, balance.displayMinorUnits) ?: return null
                liabilitySums[balance.currency] = next
                currencies.add(balance.currency)
            }
            AccountKind.EQUITY,
            AccountKind.INCOME,
            AccountKind.EXPENSE,
            -> Unit
        }
    }
    return currencies.map { currency ->
        val asset = assetSums[currency] ?: 0L
        val liability = liabilitySums[currency] ?: 0L
        val net = darkCheckedSubtract(asset, liability) ?: return null
        DarkAssetCurrencyBlock(
            currency = currency,
            assetMinorUnits = asset,
            liabilityMinorUnits = liability,
            netMinorUnits = net,
        )
    }
}

private fun darkAssetAccountItem(
    account: ManageableAccountView,
    balancesByAccountId: Map<AccountId, AccountCurrencyBalance>,
): DarkAssetAccountItem {
    val balance = balancesByAccountId[account.accountId]
    return DarkAssetAccountItem(
        accountId = account.accountId,
        name = account.name,
        kindLabel = accountKindText(account.kind),
        active = account.active,
        currency = balance?.currency ?: account.currency,
        minorUnits = balance?.displayMinorUnits ?: 0L,
        kind = account.kind,
    )
}

internal fun darkCheckedAdd(
    left: Long,
    right: Long,
): Long? {
    if (right > 0L && left > Long.MAX_VALUE - right) return null
    if (right < 0L && left < Long.MIN_VALUE - right) return null
    return left + right
}

internal fun darkCheckedSubtract(
    left: Long,
    right: Long,
): Long? {
    if (right < 0L && left > Long.MAX_VALUE + right) return null
    if (right > 0L && left < Long.MIN_VALUE + right) return null
    return left - right
}
