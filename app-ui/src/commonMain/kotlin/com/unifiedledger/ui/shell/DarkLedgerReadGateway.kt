package com.unifiedledger.ui.shell

import com.unifiedledger.application.ExplicitlyConfirmedTransactionCorrection
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.application.P806AccountCursor
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.SearchCondition
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TransactionCorrectionRequestSnapshot
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.ui.Generation
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.time.Instant

sealed interface DarkCreateAccountResult {
    data class Created(
        val accountId: com.unifiedledger.domain.AccountId,
        val label: String,
    ) : DarkCreateAccountResult

    data class Failed(
        val message: String,
    ) : DarkCreateAccountResult
}

/** Platform-independent dark ledger read/write seam consumed by the ledger, detail and assets tabs. */
interface DarkLedgerReadGateway {
    suspend fun loadLedgerMonth(month: YearMonth?): DarkLedgerMonthResult

    /**
     * B06-T08: current instant from the ledger clock. Legacy fakes default to null so the UI falls
     * back to the month snapshot's today; the lease gateway answers with the live ledger clock.
     */
    fun reportingNow(): Instant? = null

    /** B06-T08: live Asia/Shanghai reporting date resolved from the ledger clock. */
    fun currentReportingDate(): LocalDate? = reportingNow()?.let(MonthlyBuckets::localDate)

    /** The active lease generation at the moment a caller lands a read result (null when unknown). */
    val runtimeGeneration: Generation? get() = null

    /** Whether [generation] still belongs to the active graph; legacy fakes default to accepted. */
    fun isCurrentGeneration(generation: Generation?): Boolean = true

    suspend fun loadNextLedgerPage(
        month: YearMonth,
        cursor: LedgerCurrentStateReadPort.LedgerFlowCursor,
    ): DarkLedgerPageResult

    /**
     * B06-12-03: one bounded Asia/Shanghai natural-day page for a target date. Legacy fakes keep
     * compiling and fail closed (never an empty page) until they wire this read.
     */
    suspend fun loadLedgerDay(
        date: LocalDate,
        cursor: LedgerCurrentStateReadPort.LedgerFlowCursor? = null,
    ): DarkLedgerPageResult = DarkLedgerPageResult.Unavailable(DARK_LEDGER_READ_FAILED_MESSAGE)

    suspend fun loadTransactionDetail(transactionId: TransactionId): DarkTransactionDetailResult

    suspend fun voidTransaction(
        transactionId: TransactionId,
        reason: VoidReason,
        requestId: RequestId,
    ): DarkVoidResult

    /**
     * Re-checks a lost void commit against the retained [snapshot] and [requestId]. It never
     * re-submits and never mints a fresh request id.
     */
    suspend fun recheckVoid(
        requestId: RequestId,
        snapshot: TransactionVoidRequestSnapshot,
    ): DarkVoidResult

    suspend fun loadAssets(): DarkAssetsResult

    /** Reads one account's posting flow page; an unwired graph fails closed as unavailable. */
    suspend fun loadAccountFlow(
        accountId: AccountId,
        cursor: P806AccountCursor? = null,
    ): DarkAccountFlowResult = DarkAccountFlowResult.Unavailable(DARK_ACCOUNT_FLOW_UNWIRED_MESSAGE)

    /** Reads one bounded whole-history account aggregate, independent of any posting page. */
    suspend fun loadAccountStats(accountId: AccountId): DarkAccountStatsResult = DarkAccountStatsResult.Unavailable(DARK_ACCOUNT_STATS_UNWIRED_MESSAGE)

    /** Creates a manageable asset/liability account through the catalog command surface. */
    suspend fun createAccount(
        kind: AccountKind,
        name: String,
    ): DarkCreateAccountResult = DarkCreateAccountResult.Failed("当前版本暂不支持新建账户")

    /**
     * Runs the out-of-box catalog bootstrapper. `manual = false` is the first-mount auto path
     * (minimal catalog only, once per ledger per process); `manual = true` is the explicit
     * 「补齐常用分类与账户」 action that only adds what is still missing.
     */
    suspend fun bootstrapCatalog(manual: Boolean): DarkCatalogBootstrapResult = DarkCatalogBootstrapResult()

    /** Whether the bounded search read is wired on this graph. */
    val searchAvailable: Boolean get() = false

    /** Reads one bounded search page under the standard operation lease. */
    suspend fun searchTransactions(
        condition: SearchCondition,
        cursor: TagMerchantFilterCursor? = null,
    ): DarkSearchPageResult = DarkSearchPageResult.Unavailable(DARK_SEARCH_UNWIRED_MESSAGE)

    /**
     * Optional count-only helper for predicted facet counts. Implementations that cannot answer
     * count-only return `null` (the default), and callers fall back to the authoritative total
     * count of the bounded search read.
     */
    suspend fun countSearchMatches(condition: SearchCondition): Long? = null

    /** The active ledger's id when known, used to freeze request snapshots before a write call. */
    val ledgerId: LedgerId? get() = null

    /** Whether the recycle-bin read is wired on this graph. */
    val recycleBinAvailable: Boolean get() = false

    /** Whether the restore write is wired on this graph. */
    val restoreAvailable: Boolean get() = false

    /** Commits one explicitly confirmed correction; note-only edits reuse the current posting set. */
    suspend fun correctTransaction(
        request: ExplicitlyConfirmedTransactionCorrection,
    ): DarkCorrectionResult = DarkCorrectionResult.Rejected(DARK_EDIT_UNSUPPORTED_MESSAGE)

    /**
     * Re-checks a lost correction commit against the retained [snapshot] and [requestId]. It never
     * re-submits and never mints a fresh request id.
     */
    suspend fun recheckCorrection(
        requestId: RequestId,
        snapshot: TransactionCorrectionRequestSnapshot,
    ): DarkCorrectionResult = DarkCorrectionResult.UnknownCommit(DARK_VOID_RECHECK_UNAVAILABLE_MESSAGE, requestId, snapshot)

    /** Reads the voided transactions in the query's frozen order. */
    suspend fun loadRecycleBin(): DarkRecycleBinResult = DarkRecycleBinResult.Unavailable(DARK_RECYCLE_BIN_UNWIRED_MESSAGE)

    /** Restores one voided transaction through the shared append-only restore use case. */
    suspend fun restoreTransaction(
        transactionId: TransactionId,
        reason: VoidReason,
        requestId: RequestId,
    ): DarkVoidResult = DarkVoidResult.Rejected(DARK_RESTORE_UNSUPPORTED_MESSAGE)

    /**
     * Restores one voided transaction using the exact frozen `RESTORE` snapshot captured before
     * dispatch. Any indeterminate post-dispatch failure keeps that snapshot and request id.
     */
    suspend fun restoreTransaction(
        transactionId: TransactionId,
        reason: VoidReason,
        requestId: RequestId,
        preResolvedSnapshot: TransactionVoidRequestSnapshot?,
    ): DarkVoidResult = restoreTransaction(transactionId, reason, requestId)

    /** Pre-resolves the recheckable `RESTORE` snapshot before a restore call is sent. */
    fun requestRestoreSnapshot(
        transactionId: TransactionId,
        reason: VoidReason,
    ): TransactionVoidRequestSnapshot? = null
}
