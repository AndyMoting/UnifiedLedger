package com.unifiedledger.data

import com.unifiedledger.application.ActivityKindCount
import com.unifiedledger.application.ConfirmationId
import com.unifiedledger.application.ConfirmedExpenseReceipt
import com.unifiedledger.application.ConfirmedIncomeReceipt
import com.unifiedledger.application.ConfirmedLendingReceipt
import com.unifiedledger.application.ConfirmedTransferReceipt
import com.unifiedledger.application.CurrentVersionRow
import com.unifiedledger.application.ImportCreationConfirmationRow
import com.unifiedledger.application.LedgerCurrentStateReadPort
import com.unifiedledger.application.LedgerCurrentStateReadPort.AccountBalanceSum
import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.ManualCreationChain
import com.unifiedledger.application.ManualCreationReceiptRow
import com.unifiedledger.application.ManualExpenseCommitRecord
import com.unifiedledger.application.ManualExpenseRequestSnapshot
import com.unifiedledger.application.ManualIncomeCommitRecord
import com.unifiedledger.application.ManualIncomeRequestSnapshot
import com.unifiedledger.application.ManualLendingCommitRecord
import com.unifiedledger.application.ManualTransferCommitRecord
import com.unifiedledger.application.ManualTransferRequestSnapshot
import com.unifiedledger.application.P806AccountRequest
import com.unifiedledger.application.P806AccountSnapshot
import com.unifiedledger.application.P806AccountStatsRequest
import com.unifiedledger.application.P806AccountStatsSnapshot
import com.unifiedledger.application.P806CalendarRequest
import com.unifiedledger.application.P806CalendarSnapshot
import com.unifiedledger.application.P806CashflowForecastRequest
import com.unifiedledger.application.P806CashflowForecastSnapshot
import com.unifiedledger.application.P806DrilldownRequest
import com.unifiedledger.application.P806DrilldownSnapshot
import com.unifiedledger.application.P806ReportRequest
import com.unifiedledger.application.P806ReportSnapshot
import com.unifiedledger.application.P806SnapshotResult
import com.unifiedledger.application.RefundRestoreEvidenceResult
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.TransactionCorrectionCommitRecord
import com.unifiedledger.application.TransactionCorrectionReceipt
import com.unifiedledger.application.TransactionCorrectionRequestSnapshot
import com.unifiedledger.application.TransactionReconciliationLegRow
import com.unifiedledger.application.TransactionVoidCommitRecord
import com.unifiedledger.application.TransactionVoidReceipt
import com.unifiedledger.application.TransactionVoidRequestSnapshot
import com.unifiedledger.application.VoidedTransactionRow
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.PostingSetId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionTimes
import com.unifiedledger.domain.TransactionVersion
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.domain.VoidReason
import com.unifiedledger.domain.VoidReasonCode
import com.unifiedledger.domain.decodeAnnotationMerchantId
import com.unifiedledger.domain.decodeAnnotationTagIds
import kotlin.time.Instant

/**
 * P5-03 read adapter (P5-03 implementation spec section 5).
 *
 * Implements [LedgerCurrentStateReadPort] against the single [LedgerDatabase]. Every query
 * is ledger-filtered and current-version-only; rows carry ledger-signed minor units with no
 * display-sign flip. Exceptions propagate to the use-case boundary, which maps them to
 * `Unavailable`; a database failure is never mapped to a domain `Rejected`.
 */
class SqlDelightLedgerCurrentStateReadAdapter(
    private val database: LedgerDatabase,
) : LedgerCurrentStateReadPort {
    /**
     * P8-06 batch a (D-343): the four composite snapshots delegate to one internal helper so the
     * constructor stays `LedgerDatabase`-only and each surface keeps its single read transaction.
     */
    private val p806Reader: SqlDelightP806SnapshotReader = SqlDelightP806SnapshotReader(database)

    private val effectiveRefunds: SqlDelightEffectiveRefunds = SqlDelightEffectiveRefunds(database)

    /** D-372 batch 5: the same evidence loader the refund restore commit port runs. */
    private val refundRestoreEvidence: SqlDelightRefundRestoreEvidence = SqlDelightRefundRestoreEvidence(database)

    override fun readReportSnapshot(request: P806ReportRequest): P806SnapshotResult<P806ReportSnapshot> = p806Reader.report(request)

    override fun readCalendarSnapshot(request: P806CalendarRequest): P806SnapshotResult<P806CalendarSnapshot> = p806Reader.calendar(request)

    override fun readDrilldownSnapshot(request: P806DrilldownRequest): P806SnapshotResult<P806DrilldownSnapshot> = p806Reader.drilldown(request)

    override fun readAccountPostingsSnapshot(request: P806AccountRequest): P806SnapshotResult<P806AccountSnapshot> = p806Reader.account(request)

    override fun readAccountStatsSnapshot(request: P806AccountStatsRequest): P806SnapshotResult<P806AccountStatsSnapshot> = p806Reader.accountStats(request)

    override fun readCashflowForecastSnapshot(request: P806CashflowForecastRequest): P806SnapshotResult<P806CashflowForecastSnapshot> = p806Reader.cashflowForecast(request)

    override fun loadCurrentRows(ledgerId: LedgerId): List<CurrentVersionRow> =
        database.ledgerQueries
            .currentVersionRowsForLedger(ledgerId.value)
            .executeAsList()
            .map { row ->
                RawCurrentRow(
                    transactionId = row.transaction_id,
                    currentVersionId = row.current_version_id,
                    kind = row.kind,
                    occurredAt = row.occurred_at,
                    postingId = row.posting_id,
                    postingIndex = row.posting_index,
                    accountId = row.account_id,
                    amountMinor = row.amount_minor,
                    currencyCode = row.currency_code,
                    currencyPrecision = row.currency_precision,
                )
            }.toCurrentVersionRows()

    /**
     * DEF-B (D-268): the bounded fallback page for a not-loaded monthly cycle — newest by
     * CREATION order (UUIDv7 transaction id), LIMIT bound in SQL so the read never materialises
     * the ledger. The Analysis tab reads the SQL aggregates instead (D-268 R-268-2).
     */
    override fun loadRecentCurrentRows(
        ledgerId: LedgerId,
        limit: Int,
    ): List<CurrentVersionRow> =
        database.ledgerQueries
            .recentCurrentVersionRowsForLedger(ledger_id = ledgerId.value, limit = limit.toLong())
            .executeAsList()
            .map { row ->
                RawCurrentRow(
                    transactionId = row.transaction_id,
                    currentVersionId = row.current_version_id,
                    kind = row.kind,
                    occurredAt = row.occurred_at,
                    postingId = row.posting_id,
                    postingIndex = row.posting_index,
                    accountId = row.account_id,
                    amountMinor = row.amount_minor,
                    currencyCode = row.currency_code,
                    currencyPrecision = row.currency_precision,
                )
            }.toCurrentVersionRows()

    /** DEF-B (D-268): the exact "共 N 笔" total, projected as one SQL count. */
    override fun effectiveTransactionCount(ledgerId: LedgerId): Int =
        database.ledgerQueries
            .effectiveTransactionCount(ledger_id = ledgerId.value)
            .executeAsOne()
            .toInt()

    /** DEF-B (D-268): exact per-kind counts for the Analysis tab, one GROUP BY in SQL. */
    override fun loadActivityKindCounts(ledgerId: LedgerId): List<ActivityKindCount> =
        database.ledgerQueries
            .activityKindCounts(ledger_id = ledgerId.value)
            .executeAsList()
            .map { row -> ActivityKindCount(TransactionKind.valueOf(row.kind), row.total.toInt()) }
            .sortedBy { it.kind.name }

    /**
     * DEF-B (D-268): one keyset page of the HOME flow list. The fail-loud projection probe runs
     * first (a NULL `statistics_at_epoch_nanos` row can never satisfy the page predicate and would
     * otherwise vanish silently); the page then reads `page_size + 1` transactions so it can
     * report whether another page exists without a second query.
     */
    override fun loadLedgerFlowPage(
        ledgerId: LedgerId,
        after: LedgerCurrentStateReadPort.LedgerFlowCursor?,
        pageSize: Int,
    ): LedgerCurrentStateReadPort.LedgerFlowPage {
        require(pageSize > 0) { "page size must be positive" }
        val missingProjection =
            database.ledgerQueries.statisticsAtProjectionMissingForLedger(ledgerId.value).executeAsOne()
        check(missingProjection == 0L) {
            "statisticsAtProjectionMissing: $missingProjection transaction_version row(s) without the numeric projection"
        }
        val raw =
            database.ledgerQueries
                .ledgerFlowPage(
                    ledger_id = ledgerId.value,
                    cursor_nanos = after?.statisticsAtEpochNanos,
                    cursor_transaction_id = after?.transactionId ?: "",
                    page_size = pageSize.toLong() + 1L,
                ).executeAsList()
        val grouped = raw.groupBy { it.transaction_id }
        val pageGroups = grouped.entries.take(pageSize)
        val nextCursor =
            if (grouped.size > pageSize) {
                pageGroups.lastOrNull()?.value?.lastOrNull()?.let { row ->
                    LedgerCurrentStateReadPort.LedgerFlowCursor(
                        checkNotNull(row.statistics_at_epoch_nanos) { "page row without the numeric projection" },
                        row.transaction_id,
                    )
                }
            } else {
                null
            }
        val rows =
            pageGroups
                .flatMap { it.value }
                .map { row ->
                    RawEntryRow(
                        transactionId = row.transaction_id,
                        currentVersionId = row.current_version_id,
                        kind = row.kind,
                        occurredAt = row.occurred_at,
                        statisticsAt = row.statistics_at,
                        note = row.note,
                        postingId = row.posting_id,
                        postingIndex = row.posting_index,
                        accountId = row.account_id,
                        amountMinor = row.amount_minor,
                        currencyCode = row.currency_code,
                        currencyPrecision = row.currency_precision,
                    )
                }.toEntryRows()
        return LedgerCurrentStateReadPort.LedgerFlowPage(rows, nextCursor)
    }

    /** B1: the monthly-window keyset page, same fail-loud projection probe and cursor rule. */
    override fun loadLedgerFlowPageInWindow(
        ledgerId: LedgerId,
        after: LedgerCurrentStateReadPort.LedgerFlowCursor?,
        pageSize: Int,
        startEpochNanosInclusive: Long,
        endExclusiveEpochNanos: Long,
    ): LedgerCurrentStateReadPort.LedgerFlowPage {
        require(pageSize > 0) { "page size must be positive" }
        val missingProjection =
            database.ledgerQueries.statisticsAtProjectionMissingForLedger(ledgerId.value).executeAsOne()
        check(missingProjection == 0L) {
            "statisticsAtProjectionMissing: $missingProjection transaction_version row(s) without the numeric projection"
        }
        val raw =
            database.ledgerQueries
                .ledgerFlowPageInWindow(
                    ledger_id = ledgerId.value,
                    start_epoch_nanos = startEpochNanosInclusive,
                    end_exclusive_epoch_nanos = endExclusiveEpochNanos,
                    cursor_nanos = after?.statisticsAtEpochNanos,
                    cursor_transaction_id = after?.transactionId ?: "",
                    page_size = pageSize.toLong() + 1L,
                ).executeAsList()
        val grouped = raw.groupBy { it.transaction_id }
        val pageGroups = grouped.entries.take(pageSize)
        val nextCursor =
            if (grouped.size > pageSize) {
                pageGroups.lastOrNull()?.value?.lastOrNull()?.let { row ->
                    LedgerCurrentStateReadPort.LedgerFlowCursor(
                        checkNotNull(row.statistics_at_epoch_nanos) { "page row without the numeric projection" },
                        row.transaction_id,
                    )
                }
            } else {
                null
            }
        val rows =
            pageGroups
                .flatMap { it.value }
                .map { row ->
                    RawEntryRow(
                        transactionId = row.transaction_id,
                        currentVersionId = row.current_version_id,
                        kind = row.kind,
                        occurredAt = row.occurred_at,
                        statisticsAt = row.statistics_at,
                        note = row.note,
                        postingId = row.posting_id,
                        postingIndex = row.posting_index,
                        accountId = row.account_id,
                        amountMinor = row.amount_minor,
                        currencyCode = row.currency_code,
                        currencyPrecision = row.currency_precision,
                    )
                }.toEntryRows()
        return LedgerCurrentStateReadPort.LedgerFlowPage(rows, nextCursor)
    }

    /** B1: the exact monthly-window transaction count. */
    override fun effectiveTransactionCountInWindow(
        ledgerId: LedgerId,
        startEpochNanosInclusive: Long,
        endExclusiveEpochNanos: Long,
    ): Int =
        database.ledgerQueries
            .effectiveTransactionCountInWindow(
                ledger_id = ledgerId.value,
                start_epoch_nanos = startEpochNanosInclusive,
                end_exclusive_epoch_nanos = endExclusiveEpochNanos,
            ).executeAsOne()
            .toInt()

    /**
     * B10-T16 (B10-16-02): one bounded year-window read of effective, current-version numeric
     * statistics instants. Same fail-loud projection probe and effective/current-version
     * predicate as [loadLedgerFlowPageInWindow]; the SQL range rides
     * transaction_version_statistics_at_range_idx. Callers bucket the instants by application
     * Asia/Shanghai day windows — the raw statistics_at text is never inspected here.
     */
    override fun loadEffectiveStatisticsNanosInWindow(
        ledgerId: LedgerId,
        startEpochNanosInclusive: Long,
        endExclusiveEpochNanos: Long,
    ): List<Long> {
        val missingProjection =
            database.ledgerQueries.statisticsAtProjectionMissingForLedger(ledgerId.value).executeAsOne()
        check(missingProjection == 0L) {
            "statisticsAtProjectionMissing: $missingProjection transaction_version row(s) without the numeric projection"
        }
        return database.ledgerQueries
            .effectiveStatisticsNanosInWindow(
                ledger_id = ledgerId.value,
                start_epoch_nanos = startEpochNanosInclusive,
                end_exclusive_epoch_nanos = endExclusiveEpochNanos,
            ).executeAsList()
            .map { row ->
                checkNotNull(row.statistics_at_epoch_nanos) {
                    "year-presence row without the numeric projection"
                }
            }
    }

    override fun findManualExpenseByRequest(
        ledgerId: LedgerId,
        requestId: RequestId,
    ): ManualExpenseCommitRecord? {
        val row =
            database.ledgerQueries
                .manualExpenseCommitByRequest(ledgerId.value, requestId.value)
                .executeAsOneOrNull()
                ?: return null
        return row.toRecord(ledgerId)
    }

    override fun findManualExpenseByReceipt(
        ledgerId: LedgerId,
        receipt: ConfirmedExpenseReceipt,
    ): ManualExpenseCommitRecord? {
        val row =
            database.ledgerQueries
                .manualExpenseCommitByReceipt(
                    ledger_id = ledgerId.value,
                    confirmation_id = receipt.confirmationId.value,
                    transaction_id = receipt.transactionId.value,
                ).executeAsOneOrNull()
                ?: return null
        return row.toRecord(ledgerId)
    }

    override fun findManualIncomeByRequest(
        ledgerId: LedgerId,
        requestId: RequestId,
    ): ManualIncomeCommitRecord? {
        val row =
            database.ledgerQueries
                .manualIncomeCommitByRequest(ledgerId.value, requestId.value)
                .executeAsOneOrNull()
                ?: return null
        return row.toRecord(ledgerId)
    }

    override fun findManualIncomeByReceipt(
        ledgerId: LedgerId,
        receipt: ConfirmedIncomeReceipt,
    ): ManualIncomeCommitRecord? {
        val row =
            database.ledgerQueries
                .manualIncomeCommitByReceipt(
                    ledger_id = ledgerId.value,
                    confirmation_id = receipt.confirmationId.value,
                    transaction_id = receipt.transactionId.value,
                ).executeAsOneOrNull()
                ?: return null
        return row.toRecord(ledgerId)
    }

    override fun findManualTransferByRequest(
        ledgerId: LedgerId,
        requestId: RequestId,
    ): ManualTransferCommitRecord? {
        val row =
            database.ledgerQueries
                .manualTransferCommitByRequest(ledgerId.value, requestId.value)
                .executeAsOneOrNull()
                ?: return null
        return row.toRecord(ledgerId)
    }

    override fun findManualTransferByReceipt(
        ledgerId: LedgerId,
        receipt: ConfirmedTransferReceipt,
    ): ManualTransferCommitRecord? {
        val row =
            database.ledgerQueries
                .manualTransferCommitByReceipt(
                    ledger_id = ledgerId.value,
                    confirmation_id = receipt.confirmationId.value,
                    transaction_id = receipt.transactionId.value,
                ).executeAsOneOrNull()
                ?: return null
        return row.toRecord(ledgerId)
    }

    override fun findManualLendingByRequest(
        ledgerId: LedgerId,
        requestId: RequestId,
    ): ManualLendingCommitRecord? {
        val row =
            database.ledgerQueries
                .manualLendingCommitByRequest(ledgerId.value, requestId.value)
                .executeAsOneOrNull()
                ?: return null
        return row.toRecord(ledgerId)
    }

    override fun findManualLendingByReceipt(
        ledgerId: LedgerId,
        receipt: ConfirmedLendingReceipt,
    ): ManualLendingCommitRecord? {
        val row =
            database.ledgerQueries
                .manualLendingCommitByReceipt(
                    ledger_id = ledgerId.value,
                    confirmation_id = receipt.confirmationId.value,
                    transaction_id = receipt.transactionId.value,
                ).executeAsOneOrNull()
                ?: return null
        return row.toRecord(ledgerId)
    }

    /**
     * P7-03.A (D-145): ledger-view entry rows (spec sections 4.1/5, Appendix A). Same
     * ledger-scoped current-version-only join shape as [loadCurrentRows], with the
     * effective kind via the query's `COALESCE(canonical_kind, kind)`, both persisted
     * times and the current version note. Read-only; exceptions propagate to the use-case
     * boundary which maps them to `Unavailable`.
     */
    override fun loadLedgerEntryRows(ledgerId: LedgerId): List<LedgerEntryRow> {
        val rows = database.ledgerQueries.ledgerEntryRowsForLedger(ledgerId.value).executeAsList()
        return rows
            .groupBy { it.transaction_id }
            .map { (_, groupedRows) ->
                val first = groupedRows.first()
                LedgerEntryRow(
                    transactionId = TransactionId(first.transaction_id),
                    currentVersionId = TransactionVersionId(first.current_version_id),
                    kind = TransactionKind.valueOf(first.kind),
                    occurredAt = Instant.parse(first.occurred_at),
                    statisticsAt = Instant.parse(first.statistics_at),
                    note = first.note,
                    postings =
                        groupedRows
                            .sortedBy { it.posting_index }
                            .map { row ->
                                Posting(
                                    id = PostingId(row.posting_id),
                                    accountId = AccountId(row.account_id),
                                    amount =
                                        Money.ofMinor(
                                            row.amount_minor,
                                            CurrencyUnit(row.currency_code, row.currency_precision.toInt()),
                                        ),
                                )
                            },
                )
            }
    }

    /**
     * DEF-A (D-266): the bounded month/window entry read. Same projection as
     * [loadLedgerEntryRows], restricted by the numeric statistics range so a monthly projection
     * never materialises the whole ledger (range rides the statistics-at range index).
     */
    override fun loadLedgerEntryRowsInWindow(
        ledgerId: LedgerId,
        startEpochNanosInclusive: Long,
        endEpochNanosExclusive: Long,
    ): List<LedgerEntryRow> =
        database.ledgerQueries
            .ledgerEntryRowsInWindow(
                ledgerId.value,
                startEpochNanosInclusive,
                endEpochNanosExclusive,
                Instant.fromEpochMilliseconds(startEpochNanosInclusive / 1_000_000L).toString(),
                Instant.fromEpochMilliseconds(endEpochNanosExclusive / 1_000_000L).toString(),
            ).executeAsList()
            .map { row ->
                RawEntryRow(
                    transactionId = row.transaction_id,
                    currentVersionId = row.current_version_id,
                    kind = row.kind,
                    occurredAt = row.occurred_at,
                    statisticsAt = row.statistics_at,
                    note = row.note,
                    postingId = row.posting_id,
                    postingIndex = row.posting_index,
                    accountId = row.account_id,
                    amountMinor = row.amount_minor,
                    currencyCode = row.currency_code,
                    currencyPrecision = row.currency_precision,
                )
            }.toEntryRows()

    /** DEF-A: one transaction's entry row by key (the detail surface). */
    override fun loadLedgerEntryRow(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): LedgerEntryRow? =
        database.ledgerQueries
            .ledgerEntryRowByTransaction(ledgerId.value, transactionId.value)
            .executeAsList()
            .map { row ->
                RawEntryRow(
                    transactionId = row.transaction_id,
                    currentVersionId = row.current_version_id,
                    kind = row.kind,
                    occurredAt = row.occurred_at,
                    statisticsAt = row.statistics_at,
                    note = row.note,
                    postingId = row.posting_id,
                    postingIndex = row.posting_index,
                    accountId = row.account_id,
                    amountMinor = row.amount_minor,
                    currencyCode = row.currency_code,
                    currencyPrecision = row.currency_precision,
                )
            }.toEntryRows()
            .firstOrNull()

    /** DEF-A: the earliest effective statistics instant, projected as one number. */
    override fun earliestEffectiveStatisticsAt(ledgerId: LedgerId): Instant? =
        database.ledgerQueries
            .earliestEffectiveStatisticsAtNanos(ledgerId.value)
            .executeAsOneOrNull()
            ?.let { row ->
                // Rows written since v32 carry the numeric projection; a pre-v32 fixture row
                // contributes through its exact-format text projection instead (second
                // precision, UTC `Z`), so neither can silently leave the SelectMonth domain.
                val byNanos = row.earliest_nanos?.let { Instant.fromEpochMilliseconds(it / 1_000_000L) }
                val byText = row.earliest_text?.let { Instant.parse(it) }
                when {
                    byNanos == null -> byText
                    byText == null -> byNanos
                    byNanos <= byText -> byNanos
                    else -> byText
                }
            }

    /**
     * DEF-A/DEF-C (D-267): the ledger's activity currency axis as one DISTINCT projection. The
     * monthly projection renders every requested month, including months whose own window carries
     * no row, so the axis cannot come from [loadLedgerEntryRowsInWindow] and must not materialise
     * an entry row either.
     */
    override fun loadLedgerActivityCurrencies(ledgerId: LedgerId): List<CurrencyUnit> =
        database.ledgerQueries
            .ledgerActivityCurrencies(ledgerId.value)
            .executeAsList()
            .map { row -> CurrencyUnit(row.currency_code, row.currency_precision.toInt()) }

    /** DEF-A: per-account balance sums in exact integer minor units, aggregated in SQL. */
    override fun accountBalanceSums(ledgerId: LedgerId): List<AccountBalanceSum> =
        database.ledgerQueries
            .currentAccountBalanceSums(ledgerId.value)
            .executeAsList()
            .map { row ->
                AccountBalanceSum(
                    accountId = AccountId(row.account_id),
                    currency = CurrencyUnit(row.currency_code, row.currency_precision.toInt()),
                    ledgerSignedMinorUnits = row.total_minor ?: 0L,
                )
            }

    /** Row shape shared by the bounded and keyed entry reads (identical projections). */
    private data class RawEntryRow(
        val transactionId: String,
        val currentVersionId: String,
        val kind: String,
        val occurredAt: String,
        val statisticsAt: String,
        val note: String?,
        val postingId: String,
        val postingIndex: Long,
        val accountId: String,
        val amountMinor: Long,
        val currencyCode: String,
        val currencyPrecision: Long,
    )

    /** Groups posting rows into one [LedgerEntryRow] per transaction, posting order preserved. */
    private fun List<RawEntryRow>.toEntryRows(): List<LedgerEntryRow> =
        groupBy { it.transactionId }
            .map { (_, groupedRows) ->
                val first = groupedRows.first()
                LedgerEntryRow(
                    transactionId = TransactionId(first.transactionId),
                    currentVersionId = TransactionVersionId(first.currentVersionId),
                    kind = TransactionKind.valueOf(first.kind),
                    occurredAt = Instant.parse(first.occurredAt),
                    statisticsAt = Instant.parse(first.statisticsAt),
                    note = first.note,
                    postings =
                        groupedRows
                            .sortedBy { it.postingIndex }
                            .map { row ->
                                Posting(
                                    id = PostingId(row.postingId),
                                    accountId = AccountId(row.accountId),
                                    amount =
                                        Money.ofMinor(
                                            row.amountMinor,
                                            CurrencyUnit(row.currencyCode, row.currencyPrecision.toInt()),
                                        ),
                                )
                            },
                )
            }

    /** Row shape shared by the unbounded and bounded current-version reads. */
    private data class RawCurrentRow(
        val transactionId: String,
        val currentVersionId: String,
        val kind: String,
        val occurredAt: String,
        val postingId: String,
        val postingIndex: Long,
        val accountId: String,
        val amountMinor: Long,
        val currencyCode: String,
        val currencyPrecision: Long,
    )

    /** Groups posting rows into one [CurrentVersionRow] per transaction, posting order preserved. */
    private fun List<RawCurrentRow>.toCurrentVersionRows(): List<CurrentVersionRow> =
        groupBy { it.transactionId }
            .map { (_, groupedRows) ->
                val first = groupedRows.first()
                CurrentVersionRow(
                    transactionId = TransactionId(first.transactionId),
                    currentVersionId = TransactionVersionId(first.currentVersionId),
                    kind = TransactionKind.valueOf(first.kind),
                    occurredAt = Instant.parse(first.occurredAt),
                    postings =
                        groupedRows
                            .sortedBy { it.postingIndex }
                            .map { row ->
                                Posting(
                                    id = PostingId(row.postingId),
                                    accountId = AccountId(row.accountId),
                                    amount =
                                        Money.ofMinor(
                                            row.amountMinor,
                                            CurrencyUnit(row.currencyCode, row.currencyPrecision.toInt()),
                                        ),
                                )
                            },
                )
            }

    /** P7-03.A: reverse creation lineage into `import_confirmation` (`operation_class='creation'`). */
    override fun findImportCreationConfirmation(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): ImportCreationConfirmationRow? =
        database.ledgerQueries
            .importCreationConfirmationByTransaction(ledgerId.value, transactionId.value)
            .executeAsOneOrNull()
            ?.let { row ->
                ImportCreationConfirmationRow(
                    confirmationId = row.confirmation_id,
                    requestId = row.request_id,
                    candidateId = row.candidate_id,
                    transactionId = TransactionId(row.transaction_id),
                    operationClass = row.operation_class,
                    confirmedAt = row.confirmed_at,
                )
            }

    /** P7-03.A: reverse creation lineage into the manual four-chain receipt tables. */
    override fun findManualCreationReceipt(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): ManualCreationReceiptRow? =
        database.ledgerQueries
            .manualCreationReceiptByTransaction(
                ledger_id = ledgerId.value,
                transaction_id = transactionId.value,
            ).executeAsOneOrNull()
            ?.let { row ->
                ManualCreationReceiptRow(
                    chain =
                        when (row.chain) {
                            "expense" -> ManualCreationChain.EXPENSE
                            "income" -> ManualCreationChain.INCOME
                            "transfer" -> ManualCreationChain.TRANSFER
                            "lending" -> ManualCreationChain.LENDING
                            else -> return null
                        },
                    confirmationId = row.confirmation_id,
                )
            }

    /**
     * P7-03.A: read-only reconciliation leg projection for one transaction (R-Q07-4,
     * spec section 3.2.1). Rows follow the `selectP408ReconciliationReport` line semantics
     * narrowed to the transaction; a posting with several active evidence links yields
     * several rows, which are folded into one projection row per posting. Existing rows
     * are only read — no reconciliation, evidence, or rg03 row is ever written here.
     *
     * P8-01a (spec section 2.1; D-308 item 9): the account's `owned_by_user`, `real_account` and
     * `kind` columns ride the same read as a LEFT join, so an account without a catalog row maps
     * to three `null`s and the composite mark stays false — never a dropped leg.
     */
    override fun loadTransactionReconciliationLegs(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): List<TransactionReconciliationLegRow> {
        val rows = database.ledgerQueries.transactionReconciliationLegs(ledgerId.value, transactionId.value).executeAsList()
        return rows
            .groupBy { it.posting_id }
            .map { (_, groupedRows) ->
                val first = groupedRows.first()
                TransactionReconciliationLegRow(
                    postingId = PostingId(first.posting_id),
                    postingIndex = first.posting_index.toInt(),
                    accountId = AccountId(first.account_id),
                    amountMinor = first.amount_minor,
                    currency = CurrencyUnit(first.currency_code, first.currency_precision.toInt()),
                    statusStorageValue = first.status,
                    hasReconciliationRow = first.reconciliation_id != null,
                    hasActiveEvidenceLink = groupedRows.any { it.active_link_id != null },
                    rg03ReconciliationEligible = first.reconciliation_eligible?.let { it != 0L },
                    accountOwnedByUser = first.owned_by_user?.let { it != 0L },
                    accountRealAccount = first.real_account?.let { it != 0L },
                    accountKind = first.account_kind?.let { AccountKind.valueOf(it) },
                )
            }.sortedBy { it.postingIndex }
    }

    /**
     * P8-00 b3 (V-6): one transaction's full version chain (every `transaction_version` row of
     * the key, ascending version_number order) as the domain rows the read-only history block
     * projects. Read-only; exceptions propagate to the use-case boundary, which maps them to
     * `Unavailable`. The caller applies the effective predicate first, so this projection never
     * guesses whether a transaction is visible.
     */
    override fun loadTransactionVersions(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): List<TransactionVersion> =
        database.ledgerQueries
            .transactionVersionsByTransaction(ledgerId.value, transactionId.value)
            .executeAsList()
            .map { row ->
                TransactionVersion(
                    id = TransactionVersionId(row.version_id),
                    transactionId = TransactionId(row.transaction_id),
                    versionNumber = row.version_number.toInt(),
                    postingSetId = PostingSetId(row.posting_set_id),
                    times =
                        TransactionTimes(
                            occurredAt = Instant.parse(row.occurred_at),
                            statisticsAt = Instant.parse(row.statistics_at),
                            effectiveAt = Instant.parse(row.effective_at),
                        ),
                    note = row.note,
                )
            }

    /**
     * P7-05.C (D-156, DP-1): the voided complement of [loadLedgerEntryRows]. Same table group,
     * same predicate view, same row shape plus the void metadata; the query's
     * `(void time DESC, transaction_id ASC)` order is preserved by `groupBy`, which keeps the
     * first-encounter order, so the recycle bin's display order has one definition (the SQL).
     */
    override fun loadVoidedTransactionRows(ledgerId: LedgerId): List<VoidedTransactionRow> {
        val rows = database.ledgerQueries.voidedTransactionRowsForLedger(ledgerId.value).executeAsList()
        return rows
            .groupBy { it.transaction_id }
            .map { (_, groupedRows) ->
                val first = groupedRows.first()
                VoidedTransactionRow(
                    transactionId = TransactionId(first.transaction_id),
                    currentVersionId = TransactionVersionId(first.current_version_id),
                    kind = TransactionKind.valueOf(first.kind),
                    occurredAt = Instant.parse(first.occurred_at),
                    statisticsAt = Instant.parse(first.statistics_at),
                    note = first.note,
                    postings =
                        groupedRows
                            .sortedBy { it.posting_index }
                            .map { row ->
                                Posting(
                                    id = PostingId(row.posting_id),
                                    accountId = AccountId(row.account_id),
                                    amount =
                                        Money.ofMinor(
                                            row.amount_minor,
                                            CurrencyUnit(row.currency_code, row.currency_precision.toInt()),
                                        ),
                                )
                            },
                    voidFactKind =
                        TransactionVoidFactKind.fromStorage(first.void_fact_kind)
                            ?: TransactionVoidFactKind.VOID,
                    voidReason =
                        VoidReason(
                            code =
                                VoidReasonCode.fromStorage(first.void_reason_code)
                                    ?: VoidReasonCode.OTHER,
                            note = first.void_reason_note,
                        ),
                    voidedAt = Instant.parse(first.void_created_at),
                )
            }
    }

    /**
     * P7-05.C (D-156, DP-13) / P8-03 (D-312) / D-372 batch 3: read-only effective-refund-linkage
     * probe of the *product* path. It delegates to the single shared relation read covering the
     * manual refund relationship, the legacy credit confirmation, the C1 route confirmation and the
     * D-372 route replacement, filtered by the single effective-predicate view. Any evidence anomaly
     * — malformed link or a failed relation read — answers `true` (fail closed): a detail surface
     * must never claim "no linked refund" when the relation cannot be proven. The rgXX_ refund silo
     * is not read.
     */
    override fun hasEffectiveRefundLink(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): Boolean =
        when (val links = effectiveRefunds.linkedRefunds(ledgerId, transactionId)) {
            is EffectiveRefundLinksResult.Links -> links.links.isNotEmpty()
            is EffectiveRefundLinksResult.Rejected -> true
        }

    /**
     * D-372 batch 5: the reverse refund relation read behind a `REFUND_RECEIPT` restore. It
     * delegates to the single loader the commit port also runs, so the recycle bin's
     * `restoreRejectionCode` and the commit's rejection can never disagree. The loader answers a
     * typed rejection (never a permissive default) when the relation is unprovable; an anomaly of the
     * read itself propagates as the loader's typed rejection.
     */
    override fun loadRefundRestoreEvidence(
        ledgerId: LedgerId,
        refundTransactionId: TransactionId,
    ): RefundRestoreEvidenceResult = refundRestoreEvidence.load(ledgerId, refundTransactionId)

    /**
     * D-372 batch 4: the detail page's edit-entry eligibility. It answers through the SAME
     * admission helper the correction commit port runs, so the UI never restates provider fields;
     * a database failure propagates and [com.unifiedledger.application.QueryTransactionDetail]
     * maps it to its typed `Unavailable` result.
     */
    override fun isImportFieldCorrectionEligible(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): Boolean = importCorrectionAdmission(database, ledgerId.value, transactionId.value) is ImportCorrectionAdmission.Eligible

    /** P7-05.B: persisted correction request/receipt pair for the unknown-commit resolver. */
    override fun findTransactionCorrectionByRequest(
        ledgerId: LedgerId,
        requestId: RequestId,
    ): TransactionCorrectionCommitRecord? =
        database.ledgerQueries
            .transactionCorrectionCommitByRequest(ledgerId.value, requestId.value) {
                transactionId,
                expectedCurrentVersionId,
                note,
                statisticsAt,
                amountMinor,
                currencyCode,
                currencyPrecision,
                categoryId,
                fundingAccountId,
                destinationAccountId,
                feeMinor,
                confirmationId,
                versionId,
                ->
                TransactionCorrectionCommitRecord(
                    ledgerId = ledgerId,
                    requestId = requestId,
                    snapshot =
                        TransactionCorrectionRequestSnapshot(
                            ledgerId = ledgerId,
                            transactionId = TransactionId(transactionId),
                            expectedCurrentVersionId = TransactionVersionId(expectedCurrentVersionId),
                            note = note,
                            statisticsAt = Instant.parse(statisticsAt),
                            amount = Money.ofMinor(amountMinor, CurrencyUnit(currencyCode, currencyPrecision.toInt())),
                            // A transfer row storing NULL here is a legal state, not an invariant
                            // breach: `Ledger.sq`'s `transaction_correction_request.category_id` is
                            // nullable and fee == 0 stores no category. An ordinary row's non-null
                            // category is still enforced inside the commit transaction by kind.
                            categoryId = categoryId?.let(::CategoryId),
                            fundingAccountId = AccountId(fundingAccountId),
                            destinationAccountId = destinationAccountId,
                            feeMinor = feeMinor,
                        ),
                    receipt =
                        TransactionCorrectionReceipt(
                            confirmationId = ConfirmationId(confirmationId),
                            transactionId = TransactionId(transactionId),
                            versionId = TransactionVersionId(versionId),
                            expectedCurrentVersionId = TransactionVersionId(expectedCurrentVersionId),
                        ),
                )
            }.executeAsOneOrNull()

    /** P7-05.C: persisted void/restore request/receipt pair for the unknown-commit resolver. */
    override fun findTransactionVoidByRequest(
        ledgerId: LedgerId,
        requestId: RequestId,
    ): TransactionVoidCommitRecord? {
        val row =
            database.ledgerQueries
                .transactionVoidCommitByRequest(ledgerId.value, requestId.value) {
                    transactionId,
                    factKind,
                    reasonCode,
                    reasonNote,
                    confirmationId,
                    factId,
                    ->
                    StoredVoidCommit(transactionId, factKind, reasonCode, reasonNote, confirmationId, factId)
                }.executeAsOneOrNull()
                ?: return null
        val kind = TransactionVoidFactKind.fromStorage(row.factKind) ?: return null
        return TransactionVoidCommitRecord(
            ledgerId = ledgerId,
            requestId = requestId,
            snapshot =
                TransactionVoidRequestSnapshot(
                    ledgerId = ledgerId,
                    transactionId = TransactionId(row.transactionId),
                    factKind = kind,
                    reason =
                        VoidReason(
                            code = VoidReasonCode.fromStorage(row.reasonCode) ?: VoidReasonCode.OTHER,
                            note = row.reasonNote,
                        ),
                ),
            receipt =
                TransactionVoidReceipt(
                    confirmationId = ConfirmationId(row.confirmationId),
                    transactionId = TransactionId(row.transactionId),
                    factId = row.factId,
                    factKind = kind,
                ),
        )
    }
}

private class StoredVoidCommit(
    val transactionId: String,
    val factKind: String,
    val reasonCode: String,
    val reasonNote: String?,
    val confirmationId: String,
    val factId: String,
)

private fun com.unifiedledger.data.db.ManualExpenseCommitByRequest.toRecord(ledgerId: LedgerId): ManualExpenseCommitRecord =
    ManualExpenseCommitRecord(
        ledgerId = ledgerId,
        requestId = RequestId(request_id),
        snapshot =
            ManualExpenseRequestSnapshot(
                ledgerId = ledgerId,
                amount = Money.ofMinor(amount_minor, CurrencyUnit(currency_code, currency_precision.toInt())),
                categoryId = CategoryId(category_id),
                paymentAccountId = AccountId(payment_account_id),
                occurredAt = Instant.parse(occurred_at),
                note = note,
                tagIds = decodeAnnotationTagIds(annotation_tag_ids).toSet(),
                merchantId = decodeAnnotationMerchantId(annotation_merchant_id),
                originalAmountInfo = decodeStoredOriginalAmountCanonical(original_amount_canonical),
            ),
        receipt =
            ConfirmedExpenseReceipt(
                confirmationId = ConfirmationId(confirmation_id),
                transactionId = TransactionId(transaction_id),
            ),
        currentVersionId = TransactionVersionId(current_version_id),
    )

private fun com.unifiedledger.data.db.ManualExpenseCommitByReceipt.toRecord(ledgerId: LedgerId): ManualExpenseCommitRecord =
    ManualExpenseCommitRecord(
        ledgerId = ledgerId,
        requestId = RequestId(request_id),
        snapshot =
            ManualExpenseRequestSnapshot(
                ledgerId = ledgerId,
                amount = Money.ofMinor(amount_minor, CurrencyUnit(currency_code, currency_precision.toInt())),
                categoryId = CategoryId(category_id),
                paymentAccountId = AccountId(payment_account_id),
                occurredAt = Instant.parse(occurred_at),
                note = note,
                tagIds = decodeAnnotationTagIds(annotation_tag_ids).toSet(),
                merchantId = decodeAnnotationMerchantId(annotation_merchant_id),
                originalAmountInfo = decodeStoredOriginalAmountCanonical(original_amount_canonical),
            ),
        receipt =
            ConfirmedExpenseReceipt(
                confirmationId = ConfirmationId(confirmation_id),
                transactionId = TransactionId(transaction_id),
            ),
        currentVersionId = TransactionVersionId(current_version_id),
    )

private fun com.unifiedledger.data.db.ManualIncomeCommitByRequest.toRecord(ledgerId: LedgerId): ManualIncomeCommitRecord =
    ManualIncomeCommitRecord(
        ledgerId = ledgerId,
        requestId = RequestId(request_id),
        snapshot =
            ManualIncomeRequestSnapshot(
                ledgerId = ledgerId,
                amount = Money.ofMinor(amount_minor, CurrencyUnit(currency_code, currency_precision.toInt())),
                categoryId = CategoryId(category_id),
                receivingAccountId = AccountId(receiving_account_id),
                occurredAt = Instant.parse(occurred_at),
                note = note,
                tagIds = decodeAnnotationTagIds(annotation_tag_ids).toSet(),
                merchantId = decodeAnnotationMerchantId(annotation_merchant_id),
                originalAmountInfo = decodeStoredOriginalAmountCanonical(original_amount_canonical),
            ),
        receipt =
            ConfirmedIncomeReceipt(
                confirmationId = ConfirmationId(confirmation_id),
                transactionId = TransactionId(transaction_id),
            ),
        currentVersionId = TransactionVersionId(current_version_id),
    )

private fun com.unifiedledger.data.db.ManualIncomeCommitByReceipt.toRecord(ledgerId: LedgerId): ManualIncomeCommitRecord =
    ManualIncomeCommitRecord(
        ledgerId = ledgerId,
        requestId = RequestId(request_id),
        snapshot =
            ManualIncomeRequestSnapshot(
                ledgerId = ledgerId,
                amount = Money.ofMinor(amount_minor, CurrencyUnit(currency_code, currency_precision.toInt())),
                categoryId = CategoryId(category_id),
                receivingAccountId = AccountId(receiving_account_id),
                occurredAt = Instant.parse(occurred_at),
                note = note,
                tagIds = decodeAnnotationTagIds(annotation_tag_ids).toSet(),
                merchantId = decodeAnnotationMerchantId(annotation_merchant_id),
                originalAmountInfo = decodeStoredOriginalAmountCanonical(original_amount_canonical),
            ),
        receipt =
            ConfirmedIncomeReceipt(
                confirmationId = ConfirmationId(confirmation_id),
                transactionId = TransactionId(transaction_id),
            ),
        currentVersionId = TransactionVersionId(current_version_id),
    )

private fun com.unifiedledger.data.db.ManualTransferCommitByRequest.toRecord(ledgerId: LedgerId): ManualTransferCommitRecord =
    ManualTransferCommitRecord(
        ledgerId = ledgerId,
        requestId = RequestId(request_id),
        snapshot =
            ManualTransferRequestSnapshot(
                ledgerId = ledgerId,
                sourceAccountId = AccountId(source_account_id),
                destinationAccountId = AccountId(destination_account_id),
                destinationCredit = Money.ofMinor(destination_credit_minor, CurrencyUnit(currency_code, currency_precision.toInt())),
                fee = Money.ofMinor(fee_minor, CurrencyUnit(currency_code, currency_precision.toInt())),
                feeCategoryId = fee_category_id?.let(::CategoryId),
                occurredAt = Instant.parse(occurred_at),
                note = note,
                tagIds = decodeAnnotationTagIds(annotation_tag_ids).toSet(),
                merchantId = decodeAnnotationMerchantId(annotation_merchant_id),
                originalAmountInfo = decodeStoredOriginalAmountCanonical(original_amount_canonical),
            ),
        receipt = ConfirmedTransferReceipt(ConfirmationId(confirmation_id), TransactionId(transaction_id)),
        currentVersionId = TransactionVersionId(current_version_id),
    )

private fun com.unifiedledger.data.db.ManualTransferCommitByReceipt.toRecord(ledgerId: LedgerId): ManualTransferCommitRecord =
    ManualTransferCommitRecord(
        ledgerId = ledgerId,
        requestId = RequestId(request_id),
        snapshot =
            ManualTransferRequestSnapshot(
                ledgerId = ledgerId,
                sourceAccountId = AccountId(source_account_id),
                destinationAccountId = AccountId(destination_account_id),
                destinationCredit = Money.ofMinor(destination_credit_minor, CurrencyUnit(currency_code, currency_precision.toInt())),
                fee = Money.ofMinor(fee_minor, CurrencyUnit(currency_code, currency_precision.toInt())),
                feeCategoryId = fee_category_id?.let(::CategoryId),
                occurredAt = Instant.parse(occurred_at),
                note = note,
                tagIds = decodeAnnotationTagIds(annotation_tag_ids).toSet(),
                merchantId = decodeAnnotationMerchantId(annotation_merchant_id),
                originalAmountInfo = decodeStoredOriginalAmountCanonical(original_amount_canonical),
            ),
        receipt = ConfirmedTransferReceipt(ConfirmationId(confirmation_id), TransactionId(transaction_id)),
        currentVersionId = TransactionVersionId(current_version_id),
    )
