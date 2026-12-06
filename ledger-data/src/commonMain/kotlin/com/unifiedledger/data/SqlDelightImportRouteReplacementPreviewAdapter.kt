package com.unifiedledger.data

import app.cash.sqldelight.db.SqlDriver
import com.unifiedledger.application.IMPORT_ROUTE_NOT_AUTHORIZED_CANDIDATE_KINDS
import com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_FALLBACK_SOURCE_ROUTE_KIND
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportRouteReplacementPreview
import com.unifiedledger.application.ImportRouteReplacementPreviewDirection
import com.unifiedledger.application.ImportRouteReplacementPreviewFailure
import com.unifiedledger.application.ImportRouteReplacementPreviewLeg
import com.unifiedledger.application.ImportRouteReplacementPreviewLegRole
import com.unifiedledger.application.ImportRouteReplacementPreviewOffer
import com.unifiedledger.application.ImportRouteReplacementPreviewReadPort
import com.unifiedledger.application.ImportRouteReplacementPreviewReason
import com.unifiedledger.application.ImportRouteReplacementPreviewResult
import com.unifiedledger.application.importD372SessionFormatAllowed
import com.unifiedledger.application.normalizeImportSourceMinorForCapacity
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.data.db.SelectCatalogAccount
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import kotlin.coroutines.cancellation.CancellationException

/**
 * D-372 batch 4: the READ-ONLY preview adapter behind the transaction detail (zero DDL, zero
 * writes, zero id allocation).
 *
 * ONE `transactionWithResult(noEnclosing = true)` snapshot answers the whole preview, so the
 * lineage, the current version, the content hash, the route sequences and the current catalog rows
 * can never be mixed across commits. The read deliberately reuses the commit gate's own named
 * queries instead of restating them:
 * - [LedgerDatabase.ledgerQueries.importCreationConfirmationByTransaction] resolves the
 *   transaction -> candidate creation lineage (the reverse lineage the detail's
 *   `findImportCreationConfirmation` already uses);
 * - `selectRouteReplacementTarget` (ImportRouteReplacement.sq) supplies the candidate/source
 *   lineage, the confirmation-authorized route sequence and the current-version binding that the
 *   writer's claim transaction reads;
 * - `selectRouteReplacementSessionFormat` (ImportRouteReplacement.sq) proves the trusted provider
 *   format through the source's OWN `(input_ref, record_ordinal, source_id)` triple joined to an
 *   `intake_disposition='intaken'` item of the same session — never a bare header, another
 *   session's replay or a same-`source_id` item at another ordinal. This is the exact same query
 *   and predicate set the commit gate uses (no `session_origin` restriction is added here);
 * - `selectImportLatestRouteRevision`, `selectImportCandidateCurrentStatus`,
 *   `selectImportCandidatePaymentProfile`, `selectCatalogVersion` and `selectCatalogAccount` are
 *   the writer's existing point reads; the current version's legs come from the preview-only
 *   `previewCurrentVersionPostingsForTransaction` (the shared unbounded query is left untouched
 *   for the correction/void/credit readers, whose full leg set is load-bearing);
 * - the ONE effective-refund relation read ([SqlDelightEffectiveRefunds], backed by the single
 *   `selectEffectiveRefundLinks` query in Ledger.sq) answers the transfer's refund-dependency
 *   guard. It is read point-scoped to THIS transaction as the original and BOUNDED to one row
 *   (`hasEffectiveRefundLink`, the same query definition with `LIMIT 1`), so a preview never scans
 *   the ledger-wide relation, never materializes the link fanout, and a well-formed OR malformed
 *   row both answer "dependency present". A read failure stays a typed rejection, never "absent".
 *   This adapter never defines a second refund relation.
 *
 * The ambiguous-lineage and leg-shape fanouts are SQL-bounded: the transaction-keyed creation
 * confirmation read returns at most LIMIT 2 rows (one valid confirmation, two = ambiguous lineage)
 * and the preview posting read at most LIMIT 3 (the product's maximum leg count). The
 * refund-dependency existence read is bounded to LIMIT 1 row (presence is the whole question).
 *
 * Snapshot: the whole preview runs inside its OWN `transactionWithResult(noEnclosing = true)` read
 * snapshot. The host calls it inside the same operation lease it already holds for the detail, and
 * the preview does not reuse, extend or depend on any enclosing SQL transaction the host might
 * open; it is a self-contained read.
 *
 * Eligibility is fail-closed: the caller's catalog is not a parameter, a missing catalog fails as
 * [ImportRouteReplacementPreviewFailure.CATALOG_UNAVAILABLE] (never an empty catalog), a failed
 * refund-relation read fails as
 * [ImportRouteReplacementPreviewFailure.REFUND_RELATION_UNAVAILABLE] (never "no refunds"; the branch
 * is the relation reader's own typed rejection, and this regression class does not seed a broken
 * relation view, so it carries no dedicated failure vector), and an ambiguous creation lineage
 * fails as [ImportRouteReplacementPreviewFailure.CREATION_LINEAGE_UNREADABLE]. Only the approved
 * shapes are offered: ordinary income/expense -> complete own transfer, and refund-fallback ->
 * linked refund.
 *
 * The read NEVER throws for an ordinary read failure: an unexpected database read raises
 * [ImportRouteReplacementPreviewFailure.LEDGER_READ_UNAVAILABLE] instead, so the host can join this
 * call into the transaction detail's existing lease without a preview failure taking the whole
 * detail down. Cancellation is the one exception and is rethrown untouched, so the host's own
 * cancellation semantics keep working.
 *
 * Construction mirrors the other stores: the driver-free constructor serves a composition root
 * whose platform already configured the [LedgerDatabase] connection; the `(database, driver)`
 * constructor configures the JVM/test connection.
 */
class SqlDelightImportRouteReplacementPreviewAdapter private constructor(
    private val database: LedgerDatabase,
    private val effectiveRefunds: SqlDelightEffectiveRefunds,
) : ImportRouteReplacementPreviewReadPort {
    constructor(database: LedgerDatabase) : this(database, SqlDelightEffectiveRefunds(database))

    constructor(database: LedgerDatabase, driver: SqlDriver) : this(database) {
        configureSqliteConnection(driver)
    }

    override fun preview(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): ImportRouteReplacementPreviewResult =
        try {
            database.transactionWithResult(noEnclosing = true) {
                evaluate(ledgerId, transactionId)
            }
        } catch (failure: CancellationException) {
            // The host may run this inside its own leased read; cancellation must keep
            // propagating instead of being reported as a preview failure.
            throw failure
        } catch (failure: Exception) {
            notProven(ImportRouteReplacementPreviewFailure.LEDGER_READ_UNAVAILABLE)
        }

    private fun evaluate(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): ImportRouteReplacementPreviewResult {
        val ledger = ledgerId.value
        val transaction = transactionId.value
        // The entry is transaction-detail scoped: resolve its ONE import creation confirmation.
        // Zero rows = not import-created; more than one = ambiguous lineage, which must never be
        // resolved by picking a row.
        val confirmations =
            database.ledgerQueries
                .importCreationConfirmationByTransaction(ledger, transaction)
                .executeAsList()
        if (confirmations.isEmpty()) return notOffered(ImportRouteReplacementPreviewReason.NOT_IMPORT_CREATED)
        if (confirmations.size != 1) return notProven(ImportRouteReplacementPreviewFailure.CREATION_LINEAGE_UNREADABLE)
        val candidateId = confirmations.single().candidate_id

        // The SAME lineage/current-version snapshot the writer re-reads inside its claim.
        val target =
            database.importRouteReplacementQueries
                .selectRouteReplacementTarget(ledger, candidateId)
                .executeAsOneOrNull()
                ?: return notProven(ImportRouteReplacementPreviewFailure.CURRENT_STATE_UNREADABLE)
        if (target.transaction_id != transaction) {
            return notProven(ImportRouteReplacementPreviewFailure.CURRENT_STATE_UNREADABLE)
        }
        // The commit loads the current catalog and refuses a ledger without one; the preview must
        // never substitute an empty/caller catalog, so a missing version row is a typed failure.
        if (database.ledgerQueries.selectCatalogVersion(ledger).executeAsOneOrNull() == null) {
            return notProven(ImportRouteReplacementPreviewFailure.CATALOG_UNAVAILABLE)
        }

        val status =
            database.ledgerQueries
                .selectImportCandidateCurrentStatus(ledger, candidateId)
                .executeAsOneOrNull()
                ?: return notProven(ImportRouteReplacementPreviewFailure.CANDIDATE_STATUS_UNREADABLE)
        if (status.status != CONFIRMED_STATUS) return notOffered(ImportRouteReplacementPreviewReason.CANDIDATE_NOT_CONFIRMED)
        // Specialised funding shapes (credit / repayment / mixed) are outside the approved
        // loose-routing scope; the payment profile marks the shapes whose kind/route are not
        // same-sourced. Both are refused by the writer too.
        if (target.candidate_kind in IMPORT_ROUTE_NOT_AUTHORIZED_CANDIDATE_KINDS) {
            return notOffered(ImportRouteReplacementPreviewReason.SPECIALISED_FUNDING_SHAPE)
        }
        if (database.ledgerQueries.selectImportCandidatePaymentProfile(ledger, candidateId).executeAsOneOrNull() != null) {
            return notOffered(ImportRouteReplacementPreviewReason.PAYMENT_PROFILE_NOT_ROUTABLE)
        }

        // Server-side provider scope, byte-for-byte the commit gate's query: the source's OWN
        // triple must own one intaken item in its own session, and that session's format must be
        // one of the approved D-372 formats. No session_origin predicate is added (the commit gate
        // checks none either).
        val format =
            database.importRouteReplacementQueries
                .selectRouteReplacementSessionFormat(
                    ledger_id = ledger,
                    input_ref = target.input_ref,
                    record_ordinal = target.record_ordinal,
                    source_id = target.source_id,
                ).executeAsOneOrNull()
        if (format == null) return notOffered(ImportRouteReplacementPreviewReason.SESSION_FORMAT_UNVERIFIED)
        if (!importD372SessionFormatAllowed(format)) {
            return notOffered(ImportRouteReplacementPreviewReason.SESSION_FORMAT_NOT_ALLOWED)
        }

        if (target.is_effective != 1L) return notOffered(ImportRouteReplacementPreviewReason.TRANSACTION_NOT_EFFECTIVE)

        val latest =
            database.ledgerQueries
                .selectImportLatestRouteRevision(ledger, candidateId)
                .executeAsOneOrNull()
        val latestSequence = latest?.sequence?.toInt() ?: 0
        val authorizedSequence = target.authorized_route_sequence?.toInt() ?: 0
        // The fact a replacement may rely on is the creating confirmation's OWN authorized
        // revision, never a later unconfirmed revision that happens to be the latest row.
        if (latestSequence != authorizedSequence) {
            return notOffered(ImportRouteReplacementPreviewReason.LATEST_ROUTE_NOT_CONFIRMED)
        }

        val postings =
            database.ledgerQueries
                .previewCurrentVersionPostingsForTransaction(ledger, transaction)
                .executeAsList()
        if (postings.size != 2) return notOffered(ImportRouteReplacementPreviewReason.CURRENT_LEG_COUNT)
        // Classification reads the PERSISTED catalog per leg; the caller never supplies a catalog.
        val legs =
            postings.map { row ->
                PreviewLegRow(
                    postingId = row.posting_id,
                    accountId = row.account_id,
                    amountMinor = row.amount_minor,
                    currencyCode = row.currency_code,
                    currencyPrecision = row.currency_precision,
                    catalogAccount =
                        database.ledgerQueries
                            .selectCatalogAccount(ledger, row.account_id)
                            .executeAsOneOrNull(),
                )
            }
        val assetLegs = legs.filter { isOwnedRealAsset(it) }
        if (assetLegs.size != 1) return notOffered(ImportRouteReplacementPreviewReason.OWN_REAL_ASSET_LEG_COUNT)
        val assetLeg = assetLegs.single()
        val counterpartLeg = legs.first { it.postingId != assetLeg.postingId }
        val assetCatalog =
            assetLeg.catalogAccount
                ?: return notOffered(ImportRouteReplacementPreviewReason.OWN_REAL_ASSET_LEG_COUNT)
        if (assetCatalog.active != 1L) {
            return notOffered(ImportRouteReplacementPreviewReason.OWN_REAL_ASSET_LEG_INACTIVE)
        }
        if (assetCatalog.currency_code != assetLeg.currencyCode ||
            assetCatalog.currency_precision != assetLeg.currencyPrecision
        ) {
            return notOffered(ImportRouteReplacementPreviewReason.OWN_REAL_ASSET_LEG_CURRENCY)
        }
        val assetCurrency =
            currencyOrNull(assetLeg.currencyCode, assetLeg.currencyPrecision)
                ?: return notProven(ImportRouteReplacementPreviewFailure.CURRENCY_INVALID)
        if (currencyOrNull(counterpartLeg.currencyCode, counterpartLeg.currencyPrecision) == null) {
            return notProven(ImportRouteReplacementPreviewFailure.CURRENCY_INVALID)
        }
        // The ordinary balanced two-leg shape the writer requires before it plans a replacement.
        if (assetLeg.currencyCode != counterpartLeg.currencyCode ||
            assetLeg.currencyPrecision != counterpartLeg.currencyPrecision ||
            assetLeg.amountMinor == 0L ||
            assetLeg.amountMinor == Long.MIN_VALUE ||
            counterpartLeg.amountMinor != -assetLeg.amountMinor
        ) {
            return notOffered(ImportRouteReplacementPreviewReason.CURRENT_LEGS_NOT_ORDINARY)
        }

        val direction =
            when (target.direction_token) {
                "in" -> ImportRouteReplacementPreviewDirection.IN
                "out" -> ImportRouteReplacementPreviewDirection.OUT
                else -> return notOffered(ImportRouteReplacementPreviewReason.DIRECTION_NOT_MAPPED)
            }
        val sourceRouteKind = latest?.route_kind
        val effectiveKind = target.canonical_kind ?: target.legacy_kind
        val offer =
            when (sourceRouteKind) {
                // No route (the creation's ordinary kind) or a one-way ordinary route: the only
                // legal target is the complete own transfer, whose fixed side is the existing leg.
                null,
                ImportRouteKind.ORDINARY_EXPENSE.storageValue,
                ImportRouteKind.ORDINARY_INCOME.storageValue,
                -> {
                    val directionAllowed =
                        when (sourceRouteKind) {
                            null -> true
                            ImportRouteKind.ORDINARY_EXPENSE.storageValue ->
                                direction == ImportRouteReplacementPreviewDirection.OUT
                            else -> direction == ImportRouteReplacementPreviewDirection.IN
                        }
                    if (!directionAllowed) return notOffered(ImportRouteReplacementPreviewReason.SOURCE_ROUTE_KIND)
                    if (effectiveKind != EXPENSE_KIND && effectiveKind != INCOME_KIND) {
                        return notOffered(ImportRouteReplacementPreviewReason.SOURCE_TRANSACTION_KIND)
                    }
                    // The direction-matched leg must keep its economic side: money leaving keeps
                    // the observed account as FROM, money arriving keeps it as TO.
                    val signMatches =
                        if (direction == ImportRouteReplacementPreviewDirection.OUT) {
                            assetLeg.amountMinor < 0L
                        } else {
                            assetLeg.amountMinor > 0L
                        }
                    if (!signMatches) return notOffered(ImportRouteReplacementPreviewReason.DIRECTION_LEG_MISMATCH)
                    // A transaction that already backs an effective refund can never become a
                    // transfer. The SAME ONE relation query answers through its bounded existence
                    // probe (LIMIT 1): a well-formed or malformed link is Present, a read failure
                    // is Rejected and never "no dependency".
                    when (effectiveRefunds.hasEffectiveRefundLink(ledgerId, transactionId)) {
                        EffectiveRefundPresenceResult.Present ->
                            return notOffered(ImportRouteReplacementPreviewReason.REFUND_DEPENDENCY)
                        EffectiveRefundPresenceResult.Absent -> Unit
                        is EffectiveRefundPresenceResult.Rejected ->
                            return notProven(ImportRouteReplacementPreviewFailure.REFUND_RELATION_UNAVAILABLE)
                    }
                    ImportRouteReplacementPreviewOffer.CompleteOwnTransfer(
                        fixedFromAccountId =
                            if (direction == ImportRouteReplacementPreviewDirection.OUT) {
                                AccountId(assetLeg.accountId)
                            } else {
                                null
                            },
                        fixedToAccountId =
                            if (direction == ImportRouteReplacementPreviewDirection.IN) {
                                AccountId(assetLeg.accountId)
                            } else {
                                null
                            },
                    )
                }

                // The only source a linked refund may start from: an explicit refund-fallback
                // income. Everything else (already-replaced refunds, transfers) is refused.
                IMPORT_ROUTE_REPLACEMENT_FALLBACK_SOURCE_ROUTE_KIND -> {
                    if (effectiveKind != INCOME_KIND) {
                        return notOffered(ImportRouteReplacementPreviewReason.SOURCE_TRANSACTION_KIND)
                    }
                    if (direction != ImportRouteReplacementPreviewDirection.IN) {
                        return notOffered(ImportRouteReplacementPreviewReason.REFUND_INCOME_LEG)
                    }
                    if (assetLeg.amountMinor <= 0L) {
                        return notOffered(ImportRouteReplacementPreviewReason.REFUND_INCOME_LEG)
                    }
                    // The immutable source amount is the amount the linked refund must carry, and
                    // the current arrival leg must still hold it; the same exact-scale helper the
                    // commit uses normalizes the stored source precision.
                    val sourceAmount =
                        target.amount_minor
                            ?: return notOffered(ImportRouteReplacementPreviewReason.SOURCE_AMOUNT_UNPROVABLE)
                    val sourcePrecision =
                        target.currency_precision
                            ?: return notOffered(ImportRouteReplacementPreviewReason.SOURCE_AMOUNT_UNPROVABLE)
                    if (sourcePrecision !in 0L..MAX_CURRENCY_PRECISION) {
                        // A malformed stored precision is an unprovable CURRENCY, not a proven
                        // amount mismatch: keep it in the typed InvalidRead taxonomy.
                        return notProven(ImportRouteReplacementPreviewFailure.CURRENCY_INVALID)
                    }
                    // The source currency CODE must equal the actual arrival leg's code: fine
                    // scales and equal minor units are not proof of the same money. The commit
                    // gate applies the identical rule before it accepts the replacement.
                    val sourceCurrencyCode =
                        target.currency_code
                            ?: return notProven(ImportRouteReplacementPreviewFailure.CURRENCY_INVALID)
                    if (sourceCurrencyCode != assetCurrency.code) {
                        return notOffered(ImportRouteReplacementPreviewReason.SOURCE_AMOUNT_UNPROVABLE)
                    }
                    val normalized =
                        normalizeImportSourceMinorForCapacity(
                            amountMinor = sourceAmount,
                            sourcePrecision = sourcePrecision.toInt(),
                            targetCurrency = assetCurrency,
                        ) ?: return notOffered(ImportRouteReplacementPreviewReason.SOURCE_AMOUNT_UNPROVABLE)
                    if (normalized != assetLeg.amountMinor) {
                        return notOffered(ImportRouteReplacementPreviewReason.SOURCE_AMOUNT_UNPROVABLE)
                    }
                    ImportRouteReplacementPreviewOffer.LinkedRefund(
                        destinationAccountId = AccountId(assetLeg.accountId),
                    )
                }

                else -> return notOffered(ImportRouteReplacementPreviewReason.SOURCE_ROUTE_KIND)
            }

        return ImportRouteReplacementPreviewResult.Available(
            ImportRouteReplacementPreview(
                candidateId = ImportCandidateId(candidateId),
                transactionId = transactionId,
                candidateKind = target.candidate_kind,
                providerFormat = format,
                sourceId = target.source_id,
                sourceRouteKind = sourceRouteKind,
                currentVersionId = TransactionVersionId(target.current_version_id),
                expectedContentHash = target.content_hash,
                authorizedRouteSequence = authorizedSequence,
                latestRouteSequence = latestSequence,
                direction = direction,
                legs =
                    legs.map { leg ->
                        ImportRouteReplacementPreviewLeg(
                            accountId = AccountId(leg.accountId),
                            amountMinor = leg.amountMinor,
                            currencyCode = leg.currencyCode,
                            currencyPrecision = leg.currencyPrecision.toInt(),
                            role =
                                if (leg.postingId == assetLeg.postingId) {
                                    ImportRouteReplacementPreviewLegRole.OWNED_REAL_ASSET
                                } else {
                                    ImportRouteReplacementPreviewLegRole.COUNTERPART
                                },
                        )
                    },
                offer = offer,
            ),
        )
    }

    /** The writer's `isOwnedRealAsset` predicate: ASSET, owned, real (activity is checked apart). */
    private fun isOwnedRealAsset(leg: PreviewLegRow): Boolean {
        val account = leg.catalogAccount ?: return false
        return account.kind == ASSET_KIND &&
            account.owned_by_user == 1L &&
            account.real_account == 1L
    }

    /** The stored currency, or null when the stored code/precision is not a valid unit. */
    private fun currencyOrNull(
        code: String,
        precision: Long,
    ): CurrencyUnit? {
        if (precision !in 0L..MAX_CURRENCY_PRECISION) return null
        return try {
            CurrencyUnit(code, precision.toInt())
        } catch (failure: IllegalArgumentException) {
            null
        }
    }

    private fun notOffered(reason: ImportRouteReplacementPreviewReason): ImportRouteReplacementPreviewResult = ImportRouteReplacementPreviewResult.NotOffered(reason)

    private fun notProven(reason: ImportRouteReplacementPreviewFailure): ImportRouteReplacementPreviewResult = ImportRouteReplacementPreviewResult.InvalidRead(reason)

    /** One current-version posting plus the persisted catalog row of its account. */
    private data class PreviewLegRow(
        val postingId: String,
        val accountId: String,
        val amountMinor: Long,
        val currencyCode: String,
        val currencyPrecision: Long,
        val catalogAccount: SelectCatalogAccount?,
    )

    private companion object {
        const val CONFIRMED_STATUS = "confirmed"
        const val EXPENSE_KIND = "EXPENSE"
        const val INCOME_KIND = "INCOME"
        const val ASSET_KIND = "ASSET"
        // `MAX_CURRENCY_PRECISION` is the shared top-level constant in the write store file, so
        // preview and commit cannot drift on the accepted currency scale.
    }
}
