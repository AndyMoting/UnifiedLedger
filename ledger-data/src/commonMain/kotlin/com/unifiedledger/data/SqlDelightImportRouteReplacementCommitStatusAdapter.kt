package com.unifiedledger.data

import app.cash.sqldelight.db.SqlDriver
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRouteReplacementCommitBinding
import com.unifiedledger.application.ImportRouteReplacementCommitStatusReadPort
import com.unifiedledger.application.OccupiedImportCommand
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.LedgerId

/**
 * D-372 batch 4: the READ-ONLY adapter behind
 * [com.unifiedledger.application.ResolveImportRouteReplacementCommitStatus].
 *
 * Both lookups share one read-only transaction. The shared command key determines occupancy.
 * For a route replacement, the binding joins supply the frozen item and historical receipt.
 * An occupied key without a complete binding reaches the resolver as a conflict. Read failures
 * propagate so the resolver can report `Unavailable`.
 *
 * Construction mirrors the other stores: the driver-free constructor serves a composition root
 * whose platform already configured the [LedgerDatabase] connection (Android); the
 * `(database, driver)` constructor configures the JVM/test connection (Desktop).
 */
class SqlDelightImportRouteReplacementCommitStatusAdapter(
    private val database: LedgerDatabase,
    driver: SqlDriver? = null,
) : ImportRouteReplacementCommitStatusReadPort {
    init {
        if (driver != null) configureSqliteConnection(driver)
    }

    override fun find(
        ledgerId: LedgerId,
        requestId: ImportRequestId,
    ): OccupiedImportCommand? =
        database.transactionWithResult {
            val kind =
                database.importRouteReplacementQueries
                    .selectImportCommandKind(ledgerId.value, requestId.value)
                    .executeAsOneOrNull() ?: return@transactionWithResult null
            OccupiedImportCommand(if (kind == "route_replace") findBinding(ledgerId, requestId) else null)
        }

    private fun findBinding(
        ledgerId: LedgerId,
        requestId: ImportRequestId,
    ): ImportRouteReplacementCommitBinding? =
        database.importRouteReplacementQueries
            .selectRouteReplacementBinding(ledgerId.value, requestId.value)
            .executeAsOneOrNull()
            ?.let { row ->
                ImportRouteReplacementCommitBinding(
                    commandKind = row.command_kind,
                    scopeId = row.scope_id,
                    requestFingerprint = row.request_fingerprint,
                    candidateId = row.candidate_id,
                    transactionId = row.transaction_id,
                    createdTransactionId = row.created_transaction_id,
                    expectedRouteSequence = row.expected_route_sequence.narrowToInt(),
                    expectedContentHash = row.expected_content_hash,
                    expectedCurrentVersionId = row.expected_current_version_id,
                    resultKind = row.result_kind,
                    routeSequence = row.route_sequence.narrowToInt(),
                    routeKind = row.route_kind,
                    routeCategoryId = row.route_category_id,
                    routeFundingAccountId = row.route_funding_account_id,
                    routeFromAccountId = row.route_from_account_id,
                    routeToAccountId = row.route_to_account_id,
                    routeOriginalTransactionId = row.route_original_transaction_id,
                    replacementVersionId = row.replacement_version_id,
                )
            }
}

/**
 * Narrows a stored INTEGER to [Int] WITHOUT truncating: a value outside the range answers `null`
 * (and the equivalence rule then rejects the binding) instead of silently wrapping into a plausible
 * route sequence.
 */
private fun Long?.narrowToInt(): Int? = this?.takeIf { it >= Int.MIN_VALUE.toLong() && it <= Int.MAX_VALUE.toLong() }?.toInt()
