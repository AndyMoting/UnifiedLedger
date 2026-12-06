package com.unifiedledger.data

import app.cash.sqldelight.db.SqlDriver
import com.unifiedledger.application.ConfirmationId
import com.unifiedledger.application.CorrectTransactionVersionCommitPort
import com.unifiedledger.application.CorrectTransactionVersionResult
import com.unifiedledger.application.TransactionCorrectionPlan
import com.unifiedledger.application.TransactionCorrectionReceipt
import com.unifiedledger.application.TransactionCorrectionRequestIdentity
import com.unifiedledger.application.TransactionCorrectionRequestSnapshot
import com.unifiedledger.application.TransactionCorrectionTarget
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.P705FailureCode
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.PostingSet
import com.unifiedledger.domain.PostingSetId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.TransactionVoidFact
import com.unifiedledger.domain.TransactionVoidFactKind
import com.unifiedledger.domain.TransactionVoidState
import com.unifiedledger.domain.isP705CorrectionSupportedKind

/**
 * P7-05.B correction commit boundary (spec sections 3.2/4.3; D-156; DP-10 narrowed and the
 * D-113 invalidation composed by the transfer slice, D-228 J3 candidate (a)).
 *
 * Claim-first and request-idempotent: the request row is claimed before anything else, and a
 * lost claim is resolved by comparing the stored snapshot, so replay is decided before any CAS
 * evaluation. The new version is appended by `copyCurrentVersionWithNewPostingSet`, whose
 * join on `ledger_transaction_current_version` makes the CAS part of the statement itself:
 * zero changed rows is `StaleCurrentVersion` with nothing written (the stale exit throws a
 * private control signal so the whole transaction - claim and any invalidation writes - rolls
 * back, and a failed invalidation throws the same signal carrying its typed rejection, so a
 * rejection can never leave an earlier leg's invalidation in effect; the observable contract
 * stays the frozen zero-write family). `occurred_at` and `effective_at` are copied verbatim;
 * only `statistics_at` follows the request. Lending and import owners are never touched; the
 * reconciliation/evidence owners are touched exactly by the narrowed DP-10 composition below.
 *
 * DP-10 narrowed + batch-4 evidence inheritance (D-228 J3): a version switch no longer rejects
 * when own real legs carry reconciliation matches. `SqlDelightVersionCorrectionReconciliation`
 * compares the old and the planned own real legs on account, signed amount and the full currency
 * (code + precision), gated by the P801 kind-neutral current-effective real-leg query:
 *
 * - a changed/removed old leg with an active evidence link is invalidated through the internal
 *   D-113 entry (`POSTING_REPLACED`, `MISSING`, the posting's existing reconciliation id)
 *   *before* the version append - the old posting is still current there, which the P801 gate
 *   requires;
 * - an unchanged old leg in a rebuilt posting set is deferred and re-proved *after* the CAS as a
 *   `CHECKED` successor pointing at the new posting, with the projection re-expressed from the
 *   same evidence and the original source time/window proof unchanged;
 * - any link whose current record is ambiguous, whose ownership/identity does not match, or
 *   whose v2 authority is missing fails the whole correction closed - the request snapshot for
 *   a directly confirmed link, its own correction snapshot for a D-113 successor (the authority
 *   class the link already owns, never a fabricated confirmation snapshot).
 *   `CHECKED` is never silently downgraded to `MISSING` or replaced by a guess;
 * - a replaced old leg with only a `PENDING` placeholder row (or no reconciliation row at all)
 *   has no invalidation object and proceeds untouched; an empty affected set (note-only /
 *   statistics-only corrections) is never rejected (D-158 fourth residual, T-12);
 * - batch 4 (D-372) no longer refuses import-created transactions wholesale: the ONE creation
 *   confirmation must resolve through its candidate and source to an approved WeChat/Alipay
 *   intake session, and the immutable provenance must show an ordinary/own-asset shape (no v3
 *   payment profile, no credit/mixed candidate kind, no proprietary target leg, no liability leg
 *   in the current posting set). Everything else keeps `P705_CREATION_LINEAGE_NOT_SUPPORTED`
 *   (bank/legacy/credit/mixed shapes stay fail-closed), and an effective linked refund restricts
 *   the correction to a provably note/statistics-only change.
 *
 * `P705_MATCHED_FUNDING_LEG_CHANGED` stays in the frozen failure-code family but has no
 * trigger point left in this port. Both factories wire the D-113 store, so no construction
 * path leaves an invalidation without an owner: the driverless
 * `SqlDelightCorrectionStore.forPlatformConfiguredDatabase` factory shares the platform's
 * already-configured connection without re-issuing the JDBC `configureSqliteConnection`
 * PRAGMAs (the Android `executeForChangedRowCount` path rejects the row-returning
 * `busy_timeout` statement).
 */
class SqlDelightTransactionCorrectionCommitPort private constructor(
    private val database: LedgerDatabase,
    private val effectiveRefunds: SqlDelightEffectiveRefunds,
    private val versionReconciliation: SqlDelightVersionCorrectionReconciliation,
) : CorrectTransactionVersionCommitPort {
    constructor(database: LedgerDatabase, driver: SqlDriver) : this(
        database,
        SqlDelightEffectiveRefunds(database),
        SqlDelightVersionCorrectionReconciliation.create(database, SqlDelightCorrectionStore(database, driver)),
    ) {
        configureSqliteConnection(driver)
    }

    companion object {
        /**
         * Platform-configured factory (the `forPlatformConfiguredDatabase` precedent of the four
         * manual commit ports): for a database whose connection the platform already configured —
         * the Android `ForeignKeysCallback` path, which intentionally sets no JDBC busy timeout and
         * already enables foreign keys — this factory skips the JDBC-only
         * `configureSqliteConnection` PRAGMA setup and only constructs the port. Internal like its
         * precedents: the platform data-assembly handle (ledger-data androidMain) calls it; app
         * composition roots never see the driver (P7-05 slice 1b wiring, D-156/D-158).
         *
         * Precondition: the platform connection already enforces foreign keys and carries the
         * platform's own configuration. Skipping `configureSqliteConnection` also skips
         * `PRAGMA foreign_keys = ON`, so this factory must never be used on a connection where the
         * caller has not enabled FK enforcement (the Android driver's callback is the only such
         * path). A JDBC connection opened without it stays unconfigured and the database guards
         * intended to fail closed would be bypassed.
         *
         * The D-113 invalidation owner and the version-switch evidence-inheritance composition are
         * wired here through their own platform-configured factory, which reuses the same shared
         * connection without re-issuing the JDBC PRAGMAs, so the narrowed DP-10 composition
         * (D-228 J3) is live on the platform path.
         */
        internal fun forPlatformConfiguredDatabase(
            database: LedgerDatabase,
        ): SqlDelightTransactionCorrectionCommitPort =
            SqlDelightTransactionCorrectionCommitPort(
                database,
                SqlDelightEffectiveRefunds(database),
                SqlDelightVersionCorrectionReconciliation.create(
                    database,
                    SqlDelightCorrectionStore.forPlatformConfiguredDatabase(database),
                ),
            )
    }

    override fun commitOnce(
        identity: TransactionCorrectionRequestIdentity,
        requestSnapshot: TransactionCorrectionRequestSnapshot,
        plan: (TransactionCorrectionTarget) -> TransactionCorrectionPlan,
    ): CorrectTransactionVersionResult {
        require(identity.ledgerId == requestSnapshot.ledgerId) {
            "Request identity and snapshot must belong to the same ledger"
        }
        return try {
            database.transactionWithResult {
                database.ledgerQueries.claimTransactionCorrectionRequest(
                    ledger_id = identity.ledgerId.value,
                    request_id = identity.requestId.value,
                    transaction_id = requestSnapshot.transactionId.value,
                    expected_current_version_id = requestSnapshot.expectedCurrentVersionId.value,
                    note = requestSnapshot.note,
                    statistics_at = requestSnapshot.statisticsAt.toString(),
                    amount_minor = requestSnapshot.amount.minorUnits,
                    currency_code = requestSnapshot.amount.currency.code,
                    currency_precision =
                        requestSnapshot.amount.currency.precision
                            .toLong(),
                    category_id = requestSnapshot.categoryId?.value,
                    funding_account_id = requestSnapshot.fundingAccountId.value,
                    confirmation_marker = EXPLICIT_MANUAL_SAVE_MARKER,
                    destination_account_id = requestSnapshot.destinationAccountId,
                    fee_minor = requestSnapshot.feeMinor,
                )
                if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) {
                    return@transactionWithResult resolveExisting(identity, requestSnapshot)
                }

                val target =
                    database.ledgerQueries
                        .transactionCorrectionTarget(identity.ledgerId.value, requestSnapshot.transactionId.value)
                        .executeAsOneOrNull()
                if (target == null) {
                    return@transactionWithResult reject(identity, P705FailureCode.P705_TRANSACTION_NOT_FOUND)
                }
                val kind = TransactionKind.valueOf(target.kind)
                if (!isP705CorrectionSupportedKind(kind)) {
                    return@transactionWithResult reject(identity, P705FailureCode.P705_KIND_NOT_SUPPORTED)
                }
                // Transfer slice (spec section 8.3) write-time row-shape invariants, fail-closed
                // and enforced by kind inside this commit transaction: the request table has no
                // kind column, so no table-level CHECK can express them. A transfer row requires
                // a destination account, a non-negative fee and a category exactly when the fee
                // is positive; an ordinary row requires no destination, a zero fee and always a
                // category. The claim row is discarded with the typed rejection, so the identity
                // stays retryable and nothing else is written.
                requestRowShapeRejection(kind, requestSnapshot)?.let { shapeRejection ->
                    return@transactionWithResult reject(identity, shapeRejection)
                }
                // Batch 4 (D-372) import-created edit admission. The decision is the single
                // shared helper below, which the detail read port calls too, so the UI never
                // restates provider fields and the button and the commit can never disagree. An
                // import-created transaction is admitted only when its ONE creation confirmation
                // resolves to the approved WeChat/Alipay session format and the immutable
                // provenance shows an ordinary/own-asset shape; the helper's liability-leg probe
                // refuses the mixed/credit shapes that ride a supported EXPENSE kind, while the
                // kind matrix above already refuses CREDIT_REPAYMENT / REFUND_RECEIPT.
                when (val admission = importCorrectionAdmission(database, identity.ledgerId.value, requestSnapshot.transactionId.value)) {
                    is ImportCorrectionAdmission.Rejected ->
                        return@transactionWithResult reject(identity, admission.code)
                    ImportCorrectionAdmission.Eligible,
                    ImportCorrectionAdmission.NotImportCreated,
                    -> Unit
                }
                if (!voidState(requestSnapshot).isEffective) {
                    return@transactionWithResult reject(identity, P705FailureCode.P705_TRANSACTION_VOIDED)
                }

                val oldPostings = currentVersionPostings(requestSnapshot)
                val planned =
                    plan(
                        TransactionCorrectionTarget(
                            transactionId = requestSnapshot.transactionId,
                            kind = kind,
                            currentVersionId = TransactionVersionId(target.current_version_id),
                            postings = oldPostings,
                        ),
                    )
                when (planned) {
                    is TransactionCorrectionPlan.Rejected -> reject(identity, planned.code)
                    is TransactionCorrectionPlan.Commit -> {
                        // The ledger's zero-sum invariant is enforced at this write boundary, not
                        // only by the caller: the plan callback is a public port, so the postings
                        // it returns must form a real posting set (at least two legs, unique ids,
                        // per-currency zero sum) before any version row binds them. Validation
                        // runs before the CAS copy so a violation cannot leave a version row
                        // behind; the failure is an invariant backstop, reported through the same
                        // code as the other constraint backstops (spec section 4.2).
                        if (
                            PostingSet.create(
                                PostingSetId(planned.postingSetId.value),
                                planned.postings,
                            ) is DomainResult.Failure
                        ) {
                            return@transactionWithResult reject(identity, P705FailureCode.P705_CONSTRAINT_VIOLATION)
                        }
                        // Batch 4 (D-372) refund-inheritance guard: an original with an effective
                        // linked refund may only be corrected when the change is provably
                        // note/statistics-only - the leg multiset is unchanged (so amount,
                        // accounts and currency are exact) AND the requested category equals the
                        // category the transaction was created with (the refund inherited it, and
                        // its amount must stay within the original). The guard reads the ONE
                        // effective-refund relation, so a manual, credit-import, C1 route
                        // confirmation or batch-4 route replacement link all block alike; the
                        // capacity relaxation is a separate decision and not part of this slice.
                        effectiveRefundCorrectionRejection(
                            identity,
                            requestSnapshot,
                            planned.reuseCurrentPostingSet,
                        )?.let { return@transactionWithResult reject(identity, it) }
                        // DP-10 narrowed + D-113 composition (D-228 J3): changed/removed matched
                        // real legs are invalidated before the version append, unchanged matched
                        // legs are deferred to their CHECKED successor after the CAS - all inside
                        // this same transaction. Any failure rolls the whole transaction back
                        // (claim, invalidations and the version append), so a rejected correction
                        // can never leave a partially reconciled state behind.
                        val invalidationPass =
                            versionReconciliation.invalidateChangedLegs(
                                identity,
                                requestSnapshot,
                                oldPostings,
                                planned.postings,
                                planned.reuseCurrentPostingSet,
                            )
                        val pendingSuccessors =
                            when (invalidationPass) {
                                is SqlDelightVersionCorrectionReconciliation.InvalidationPass.Proceed ->
                                    invalidationPass.pendingSuccessors
                                is SqlDelightVersionCorrectionReconciliation.InvalidationPass.Rejected ->
                                    throw RollbackSignal(
                                        CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_CONSTRAINT_VIOLATION),
                                    )
                            }
                        // Frozen write form (spec section 3.2): a correction whose
                        // (accountId, amount, currency) leg set is unchanged keeps the current
                        // posting set, so posting identity — and with it the basis of "unchanged
                        // funding legs keep their reconciliation rows and evidence links" — is not
                        // rebound. Only a real leg change allocates the fresh set.
                        if (planned.reuseCurrentPostingSet) {
                            database.ledgerQueries.copyCurrentVersionReusingPostingSet(
                                version_id = planned.receipt.versionId.value,
                                statistics_at = requestSnapshot.statisticsAt.toString(),
                                note = requestSnapshot.note,
                                transaction_id = requestSnapshot.transactionId.value,
                                ledger_id = identity.ledgerId.value,
                                expected_current_version_id = requestSnapshot.expectedCurrentVersionId.value,
                            )
                        } else {
                            // CAS: the copy binds the expected current version in its join, so a
                            // concurrent winner makes it change zero rows. Nothing but the claim has
                            // been written at this point, so the stale path is a zero-write path.
                            database.ledgerQueries.copyCurrentVersionWithNewPostingSet(
                                version_id = planned.receipt.versionId.value,
                                new_posting_set_id = planned.postingSetId.value,
                                statistics_at = requestSnapshot.statisticsAt.toString(),
                                note = requestSnapshot.note,
                                transaction_id = requestSnapshot.transactionId.value,
                                ledger_id = identity.ledgerId.value,
                                expected_current_version_id = requestSnapshot.expectedCurrentVersionId.value,
                            )
                        }
                        if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) {
                            // The CAS lost. Throw (do not return) so the transaction rolls back the
                            // claim *and* any invalidation writes already applied above: a stale
                            // correction must leave no partial state (version not appended, match
                            // not invalidated). The caught signal below returns the frozen
                            // `StaleCurrentVersion`; the rolled-back claim is the same zero-write
                            // outcome the discarded-claim delete used to produce.
                            throw RollbackSignal(CorrectTransactionVersionResult.StaleCurrentVersion)
                        }
                        if (!planned.reuseCurrentPostingSet) {
                            database.ledgerQueries.insertPostingSet(
                                posting_set_id = planned.postingSetId.value,
                                ledger_id = identity.ledgerId.value,
                            )
                            planned.postings.forEachIndexed { index, posting ->
                                database.ledgerQueries.insertPosting(
                                    posting_id = posting.id.value,
                                    posting_set_id = planned.postingSetId.value,
                                    ledger_id = identity.ledgerId.value,
                                    posting_index = index.toLong(),
                                    account_id = posting.accountId.value,
                                    amount_minor = posting.amount.minorUnits,
                                    currency_code = posting.amount.currency.code,
                                    currency_precision =
                                        posting.amount.currency.precision
                                            .toLong(),
                                )
                            }
                        }
                        database.ledgerQueries.compareAndSetCurrentVersion(
                            planned.receipt.versionId.value,
                            requestSnapshot.transactionId.value,
                            identity.ledgerId.value,
                            requestSnapshot.expectedCurrentVersionId.value,
                        )
                        check(database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() == 1L) {
                            "Correction CAS must advance exactly one current-version row"
                        }
                        // Unchanged matched legs get their CHECKED successor after the CAS: the new
                        // posting is current now, so the P801 gate and the D-113 posting checks can
                        // resolve it. A failure rolls the entire correction back.
                        val successorFailure = versionReconciliation.inheritUnchangedLegs(pendingSuccessors)
                        if (successorFailure != null) {
                            throw RollbackSignal(
                                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_CONSTRAINT_VIOLATION),
                            )
                        }
                        database.ledgerQueries.insertTransactionCorrectionReceipt(
                            ledger_id = identity.ledgerId.value,
                            request_id = identity.requestId.value,
                            confirmation_id = planned.receipt.confirmationId.value,
                            transaction_id = planned.receipt.transactionId.value,
                            version_id = planned.receipt.versionId.value,
                            expected_current_version_id = planned.receipt.expectedCurrentVersionId.value,
                        )
                        CorrectTransactionVersionResult.Created(planned.receipt)
                    }
                }
            }
        } catch (signal: RollbackSignal) {
            // The transaction above rolled back in full (claim and any invalidation writes); both
            // signal origins - the stale CAS exit and a failed invalidation - are zero-write
            // outcomes: the identity stays retryable and the carried result is the frozen one.
            signal.result
        } catch (failure: Exception) {
            if (isSqliteConstraintFailure(failure)) {
                // The whole transaction already rolled back, so the identity stays retryable and
                // no partial version/posting/receipt row survived.
                CorrectTransactionVersionResult.Rejected(P705FailureCode.P705_CONSTRAINT_VIOLATION)
            } else {
                throw failure
            }
        }
    }

    /**
     * Batch 4 (D-372) refund-inheritance guard. `null` means the correction is admissible; a
     * code means an effective linked refund makes this change violate the refund's inherited
     * category or the original amount capacity.
     *
     * The ONE effective-refund relation read ([SqlDelightEffectiveRefunds]) answers whether an
     * effective linked refund exists — manual receipt, credit-import confirmation, C1 route
     * confirmation or batch-4 route replacement. A rejected relation read counts as "a dependency
     * exists" (fail closed), so an abnormal relation is never read as zero refunds. When a link
     * exists, only a provably note/statistics-only change is admitted: the leg multiset must be
     * unchanged (exact amount/account/currency, so capacity is preserved) and the requested
     * category must equal the stored CREATION category (the category the refund inherited). The
     * frozen failure-code family has no refund-correction token; the batch ruling reports this
     * through `P705_FIELD_NOT_SUPPORTED`, the same discipline the frozen field set uses for values
     * it has no dedicated token for.
     *
     * Relieving the capacity half is a separate decision outside this slice: here the shared read
     * replaces the pre-merge existence seam, so every effective link retains the conservative
     * note/statistics-only contract.
     */
    private fun effectiveRefundCorrectionRejection(
        identity: TransactionCorrectionRequestIdentity,
        snapshot: TransactionCorrectionRequestSnapshot,
        reuseCurrentPostingSet: Boolean,
    ): P705FailureCode? {
        val links =
            when (val linked = effectiveRefunds.linkedRefunds(identity.ledgerId, snapshot.transactionId)) {
                is EffectiveRefundLinksResult.Links -> linked.links
                is EffectiveRefundLinksResult.Rejected -> return P705FailureCode.P705_FIELD_NOT_SUPPORTED
            }
        if (links.isEmpty()) return null
        if (!reuseCurrentPostingSet) return P705FailureCode.P705_FIELD_NOT_SUPPORTED
        val creationCategories =
            database.versionCorrectionReconciliationQueries
                .transactionCreationCategory(identity.ledgerId.value, snapshot.transactionId.value)
                .executeAsList()
        if (creationCategories.size != 1) return P705FailureCode.P705_FIELD_NOT_SUPPORTED
        val creation = creationCategories.single()
        val creationCategoryId = if (creation.category_present == 1L) creation.category_id else null
        if (snapshot.categoryId?.value != creationCategoryId) {
            return P705FailureCode.P705_FIELD_NOT_SUPPORTED
        }
        return null
    }

    /**
     * The spec section 8.3 write-time row-shape invariants by kind (fail-closed): a transfer row
     * requires a non-null destination account, a non-negative fee and a category exactly when
     * the fee is positive; an ordinary row requires no destination account, a zero fee and
     * always a category. An inconsistent target state is reported through the frozen field code
     * (spec section 9's reuse ruling); `null` means the row shape matches its kind.
     */
    private fun requestRowShapeRejection(
        kind: TransactionKind,
        snapshot: TransactionCorrectionRequestSnapshot,
    ): P705FailureCode? =
        if (kind == TransactionKind.ACCOUNT_TRANSFER) {
            when {
                snapshot.destinationAccountId == null -> P705FailureCode.P705_FIELD_NOT_SUPPORTED
                snapshot.feeMinor < 0L -> P705FailureCode.P705_FIELD_NOT_SUPPORTED
                (snapshot.feeMinor > 0L) != (snapshot.categoryId != null) -> P705FailureCode.P705_FIELD_NOT_SUPPORTED
                else -> null
            }
        } else {
            when {
                snapshot.destinationAccountId != null -> P705FailureCode.P705_FIELD_NOT_SUPPORTED
                snapshot.feeMinor != 0L -> P705FailureCode.P705_FIELD_NOT_SUPPORTED
                snapshot.categoryId == null -> P705FailureCode.P705_FIELD_NOT_SUPPORTED
                else -> null
            }
        }

    /** The current version's postings, the "old" side of the frozen write-form field diff. */
    private fun currentVersionPostings(requestSnapshot: TransactionCorrectionRequestSnapshot): List<Posting> =
        database.ledgerQueries
            .currentVersionPostingsForTransaction(
                requestSnapshot.ledgerId.value,
                requestSnapshot.transactionId.value,
            ) { postingId, _, accountId, amountMinor, currencyCode, currencyPrecision ->
                Posting(
                    id = PostingId(postingId),
                    accountId = AccountId(accountId),
                    amount =
                        Money.ofMinor(
                            amountMinor,
                            CurrencyUnit(currencyCode, currencyPrecision.toInt()),
                        ),
                )
            }.executeAsList()

    private fun voidState(requestSnapshot: TransactionCorrectionRequestSnapshot): TransactionVoidState =
        TransactionVoidState.of(
            database.ledgerQueries
                .transactionVoidFactsForTransaction(
                    requestSnapshot.ledgerId.value,
                    requestSnapshot.transactionId.value,
                ) { sequence, factKind, _, _, _, _, _ ->
                    TransactionVoidFact(
                        sequence = sequence.toInt(),
                        factKind =
                            TransactionVoidFactKind.fromStorage(factKind)
                                ?: TransactionVoidFactKind.VOID,
                    )
                }.executeAsList(),
        )

    private fun reject(
        identity: TransactionCorrectionRequestIdentity,
        code: P705FailureCode,
    ): CorrectTransactionVersionResult {
        database.ledgerQueries.deleteTransactionCorrectionRequest(identity.ledgerId.value, identity.requestId.value)
        return CorrectTransactionVersionResult.Rejected(code)
    }

    private fun resolveExisting(
        identity: TransactionCorrectionRequestIdentity,
        snapshot: TransactionCorrectionRequestSnapshot,
    ): CorrectTransactionVersionResult {
        val existing =
            checkNotNull(
                database.ledgerQueries
                    .selectCommittedTransactionCorrectionRequest(identity.ledgerId.value, identity.requestId.value) {
                        transactionId,
                        expectedCurrentVersionId,
                        note,
                        statisticsAt,
                        amountMinor,
                        currencyCode,
                        currencyPrecision,
                        categoryId,
                        fundingAccountId,
                        confirmationMarker,
                        destinationAccountId,
                        feeMinor,
                        confirmationId,
                        versionId,
                        ->
                        StoredCorrection(
                            transactionId = transactionId,
                            expectedCurrentVersionId = expectedCurrentVersionId,
                            note = note,
                            statisticsAt = statisticsAt,
                            amountMinor = amountMinor,
                            currencyCode = currencyCode,
                            currencyPrecision = currencyPrecision,
                            // category_id is storage-nullable for transfer rows (a fee == 0
                            // transfer stores no category, spec section 8.3); the equivalent
                            // replay comparison below compares the column exactly as stored, so
                            // an ordinary row's non-null invariant is a property of the write
                            // boundary above, not of this read.
                            categoryId = categoryId,
                            fundingAccountId = fundingAccountId,
                            confirmationMarker = confirmationMarker,
                            destinationAccountId = destinationAccountId,
                            feeMinor = feeMinor,
                            confirmationId = confirmationId,
                            versionId = versionId,
                        )
                    }.executeAsOneOrNull(),
            ) { "Committed correction is missing its receipt" }
        return if (existing.matches(snapshot)) {
            CorrectTransactionVersionResult.NoChange(
                TransactionCorrectionReceipt(
                    confirmationId = ConfirmationId(existing.confirmationId),
                    transactionId = TransactionId(existing.transactionId),
                    versionId = TransactionVersionId(existing.versionId),
                    expectedCurrentVersionId = TransactionVersionId(existing.expectedCurrentVersionId),
                ),
            )
        } else {
            CorrectTransactionVersionResult.RequestIdentityConflict(identity)
        }
    }
}

private const val EXPLICIT_MANUAL_SAVE_MARKER = "explicit_manual_save"

/** The two approved consumer session formats admitted for field edits (D-372 batch 4). */
private val ADMITTED_IMPORT_EDIT_FORMATS: Set<String> = setOf("wechat-xlsx", "alipay-csv")

/** The import candidate kinds whose shapes have no field-correction form in batch 4. */
private val PROPRIETARY_IMPORT_CANDIDATE_KINDS: Set<String> =
    setOf("credit_expense", "credit_repayment", "mixed_payment")

/**
 * D-372 batch 4: the ONE import-creation edit admission. Both the correction commit port and the
 * detail read port ([com.unifiedledger.data.SqlDelightLedgerCurrentStateReadAdapter]) call this
 * function, so there is no second UI/data copy of the provider rules.
 *
 * [NotImportCreated] keeps the manual/unmarked path untouched (the caller's first-slice behaviour).
 * [Rejected] carries the frozen failure code the commit must return; the read side only asks
 * whether the result is [Eligible]. The decision is fail-closed on immutable creation facts:
 * exactly one creation confirmation; its candidate/source/session chain proving one of the two
 * approved consumer formats (a pre-session legacy row has no provider evidence and is refused —
 * a reconstructed legacy session carrying that format is the explicit evidence that admits an
 * older row); no payment profile; no credit/mixed candidate kind; no proprietary target leg on
 * the decision snapshot; and no LIABILITY leg in the current posting set.
 *
 * The refund-capacity half is not part of this read: it stays the commit port's conservative
 * existing-seam guard until the shared effective-refund read is unified at final merge (no
 * placeholder for that read is declared here).
 */
internal sealed interface ImportCorrectionAdmission {
    data object NotImportCreated : ImportCorrectionAdmission

    data object Eligible : ImportCorrectionAdmission

    data class Rejected(
        val code: P705FailureCode,
    ) : ImportCorrectionAdmission
}

internal fun importCorrectionAdmission(
    database: LedgerDatabase,
    ledgerId: String,
    transactionId: String,
): ImportCorrectionAdmission {
    // The creation-confirmation count is the authoritative "is this import-created" fact; the
    // admission read then proves the provider/shape. A count above one, or a confirmation whose
    // candidate/source join does not resolve, fails closed instead of silently admitting.
    val creationConfirmations =
        database.ledgerQueries
            .importCreationConfirmationCountForTransaction(ledgerId, transactionId)
            .executeAsOne()
    if (creationConfirmations > 0L) {
        val confirmations =
            database.versionCorrectionReconciliationQueries
                .importCreationEditAdmission(ledgerId, transactionId)
                .executeAsList()
        if (creationConfirmations != 1L || confirmations.size != 1) {
            return ImportCorrectionAdmission.Rejected(P705FailureCode.P705_CREATION_LINEAGE_NOT_SUPPORTED)
        }
        val confirmation = confirmations.single()
        val formatId = confirmation.session_format_id
        if (formatId == null || formatId !in ADMITTED_IMPORT_EDIT_FORMATS) {
            return ImportCorrectionAdmission.Rejected(P705FailureCode.P705_CREATION_LINEAGE_NOT_SUPPORTED)
        }
        if (confirmation.candidate_kind in PROPRIETARY_IMPORT_CANDIDATE_KINDS) {
            return ImportCorrectionAdmission.Rejected(P705FailureCode.P705_CREATION_LINEAGE_NOT_SUPPORTED)
        }
        if (confirmation.payment_profile_variant != null) {
            return ImportCorrectionAdmission.Rejected(P705FailureCode.P705_CREATION_LINEAGE_NOT_SUPPORTED)
        }
        if (confirmation.credit_liability_account_id != null ||
            confirmation.asset_account_id != null ||
            confirmation.asset_leg_minor != null ||
            confirmation.credit_leg_minor != null
        ) {
            return ImportCorrectionAdmission.Rejected(P705FailureCode.P705_CREATION_LINEAGE_NOT_SUPPORTED)
        }
    }
    // The data-level backstop applies to every transaction: a supported EXPENSE/INCOME leg set
    // carrying a LIABILITY account is a proprietary credit/mixed shape, never an ordinary asset
    // correction target.
    val liabilityLegs =
        database.versionCorrectionReconciliationQueries
            .transactionProprietaryLegCount(ledgerId, transactionId)
            .executeAsOne()
    if (liabilityLegs > 0L) {
        return ImportCorrectionAdmission.Rejected(P705FailureCode.P705_KIND_NOT_SUPPORTED)
    }
    return if (creationConfirmations > 0L) {
        ImportCorrectionAdmission.Eligible
    } else {
        ImportCorrectionAdmission.NotImportCreated
    }
}

/**
 * Control-flow signal of the zero-write exits: thrown where the transaction must roll back in
 * full - the stale CAS exit and a failed D-113 invalidation (all-or-nothing) - and caught above,
 * which returns the frozen result the signal carries. Never escapes the port.
 */
private class RollbackSignal(
    val result: CorrectTransactionVersionResult,
) : RuntimeException()

private data class StoredCorrection(
    val transactionId: String,
    val expectedCurrentVersionId: String,
    val note: String?,
    val statisticsAt: String,
    val amountMinor: Long,
    val currencyCode: String,
    val currencyPrecision: Long,
    val categoryId: String?,
    val fundingAccountId: String,
    val confirmationMarker: String,
    val destinationAccountId: String?,
    val feeMinor: Long,
    val confirmationId: String,
    val versionId: String,
) {
    fun matches(snapshot: TransactionCorrectionRequestSnapshot): Boolean =
        transactionId == snapshot.transactionId.value &&
            expectedCurrentVersionId == snapshot.expectedCurrentVersionId.value &&
            note == snapshot.note &&
            statisticsAt == snapshot.statisticsAt.toString() &&
            amountMinor == snapshot.amount.minorUnits &&
            currencyCode == snapshot.amount.currency.code &&
            currencyPrecision ==
            snapshot.amount.currency.precision
                .toLong() &&
            categoryId == snapshot.categoryId?.value &&
            fundingAccountId == snapshot.fundingAccountId.value &&
            destinationAccountId == snapshot.destinationAccountId &&
            feeMinor == snapshot.feeMinor &&
            confirmationMarker == EXPLICIT_MANUAL_SAVE_MARKER
}
