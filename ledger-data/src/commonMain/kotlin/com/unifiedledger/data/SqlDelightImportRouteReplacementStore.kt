package com.unifiedledger.data

import app.cash.sqldelight.db.SqlDriver
import com.unifiedledger.application.CatalogAdmissionReader
import com.unifiedledger.application.CatalogAdmissionViolation
import com.unifiedledger.application.IMPORT_ROUTE_NOT_AUTHORIZED_CANDIDATE_KINDS
import com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_FALLBACK_SOURCE_ROUTE_KIND
import com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_NO_CHANGE_REASON_CODE
import com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_REFUND_ROUTE_KIND
import com.unifiedledger.application.IMPORT_ROUTE_REPLACEMENT_TRANSFER_ROUTE_KIND
import com.unifiedledger.application.ImportRouteReplacementCommitPort
import com.unifiedledger.application.ImportRouteReplacementIds
import com.unifiedledger.application.ImportRouteReplacementReceipt
import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ImportRouteReplacementResult
import com.unifiedledger.application.ImportRouteReplacementTarget
import com.unifiedledger.application.RequestId
import com.unifiedledger.application.RouteReplacementDiagnostics
import com.unifiedledger.application.SpineDiagnostics
import com.unifiedledger.application.TransactionCorrectionRequestIdentity
import com.unifiedledger.application.TransactionCorrectionRequestSnapshot
import com.unifiedledger.application.importD372SessionFormatAllowed
import com.unifiedledger.application.importRouteReplacementFingerprint
import com.unifiedledger.application.normalizeImportSourceMinorForCapacity
import com.unifiedledger.application.toDomainViolation
import com.unifiedledger.application.validateManualExpenseAdmission
import com.unifiedledger.application.validateManualTransferAdmission
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.Account
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CatalogAdmissionRejection
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerCatalog
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.OwnAssetPrincipalTransferCommand
import com.unifiedledger.domain.OwnAssetPrincipalTransferIds
import com.unifiedledger.domain.Posting
import com.unifiedledger.domain.PostingId
import com.unifiedledger.domain.RefundReceiptCommand
import com.unifiedledger.domain.RefundReceiptIds
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionKind
import com.unifiedledger.domain.TransactionTimes
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.createOwnAssetPrincipalTransfer
import com.unifiedledger.domain.createRefundReceipt
import kotlin.time.Instant

/**
 * D-372 batch 4: the largest exact currency scale the domain accepts — `CurrencyUnit` enforces
 * `precision in 0..18`. Stored source/leg precisions are `Long` columns, so every narrowing to
 * `Int` must range-check against this bound first; a malformed Long (negative or beyond Int) fails
 * closed instead of wrapping through `toInt()`. Shared by the write store and the read-only preview
 * adapter so both gates accept and refuse exactly the same currency shapes.
 */
internal const val MAX_CURRENCY_PRECISION: Long = 18L

/**
 * D-372 batch 4: the atomic one-way route replacement (`route_replace`) writer.
 *
 * One transaction performs, in this order: claim the request identity (`import_request`, the same
 * `confirm_candidate` operation class the route owner uses) and the `import_command_request` row;
 * re-read the complete target snapshot (import-created lineage, ledger-scoped session format,
 * source hash, the confirmation's OWN authorized route, the expected current version, the
 * direction-matched real asset leg, the chosen original's current refundability/capacity and the
 * refund dependency of the transaction being changed); allocate ids; run the shared D-113 pre-CAS
 * invalidation; append exactly one version and one posting set with a statement-level version CAS
 * that COPIES occurred_at/effective_at/statistics_at/note from the observed current version (so a
 * replacement cannot authorize a field edit); advance the current-version pointer; update the
 * `kind` / `canonical_kind` pair through the insertTransaction mapping; append one route revision
 * for THIS request; run the shared D-113 CHECKED successor inheritance; then write the command
 * item, accepted item result and receipt. Every rejection throws a typed rollback, so the claim,
 * the invalidation writes and everything after it disappear together and the request id stays
 * reusable.
 *
 * Provider scope is server-enforced: the ledger-scoped `import_session` row that actually intook
 * the source must carry one of [com.unifiedledger.application.IMPORT_D372_SESSION_FORMATS]
 * (`wechat-xlsx` / `alipay-csv`). A pre-session/unverified source and a CMB/CCB session are both
 * refused with a typed diagnostic before any id is allocated, so the UI cannot widen the scope.
 *
 * Replay compares the complete stored snapshot (command kind/scope/fingerprint, the frozen item,
 * the appended revision, the creating confirmation and the appended version) and returns the first
 * version and route. A changed request under the same id is a typed identity conflict. Allocating
 * fresh ids for a request that already landed is therefore not a retry mechanism: the frozen
 * snapshot no longer matches, or the observed route/current version is stale, and the attempt
 * writes nothing.
 *
 * The batch-3 capacity owner [SqlDelightEffectiveRefunds] and the public exact-scale helper
 * `normalizeImportSourceMinorForCapacity` are referenced, not copied, so the effective-refund
 * relation keeps its single definition. The `route_replacement` contribution this owner writes
 * lives in the ONE `selectEffectiveRefundLinks` (Ledger.sq); this writer never reads a second
 * relation definition, and a transaction already backing a route-replacement refund is refused as
 * a transfer through that same read.
 *
 * Catalog admission (D-143 V-2) is fail-closed and in-transaction: the caller supplies NO catalog
 * snapshot, so this writer reads [CatalogAdmissionReader.loadCurrent] inside the claim transaction
 * and validates the transfer endpoints / the refund destination + inherited leaf category against
 * that same fresh catalog the domain factories compile against. A missing catalog, or any
 * inactive/missing/wrong-kind/non-owned/non-real/not-leaf reference, is a typed rejection before
 * any formal id is allocated, and every write above it (claim, command request) rolls back.
 */
class SqlDelightImportRouteReplacementStore private constructor(
    private val database: LedgerDatabase,
    private val effectiveRefunds: SqlDelightEffectiveRefunds,
    private val versionReconciliation: SqlDelightVersionCorrectionReconciliation,
    private val catalogAdmission: CatalogAdmissionReader,
) : ImportRouteReplacementCommitPort {
    constructor(database: LedgerDatabase, driver: SqlDriver) : this(
        database,
        SqlDelightEffectiveRefunds(database),
        SqlDelightVersionCorrectionReconciliation.create(database, SqlDelightCorrectionStore(database, driver)),
        SqlDelightCatalogStore(database, driver),
    ) {
        configureSqliteConnection(driver)
    }

    override fun commitOnce(
        request: ImportRouteReplacementRequest,
        allocateIds: () -> ImportRouteReplacementIds,
    ): ImportRouteReplacementResult =
        try {
            database.transactionWithResult {
                val ledgerId = request.identity.ledgerId.value
                database.ledgerQueries.claimImportRequest(ledgerId, request.identity.requestId.value, "confirm_candidate")
                if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) {
                    return@transactionWithResult resolveReplay(request)
                }
                // The import_request row is the FK parent of the route revision; the command row is
                // claimed immediately after it so both request-identity owners agree before any
                // stored fact is read.
                database.importRouteReplacementQueries.insertRouteReplacementCommandRequest(
                    ledger_id = ledgerId,
                    request_id = request.identity.requestId.value,
                    scope_id = request.candidateId.value,
                    request_fingerprint = importRouteReplacementFingerprint(request),
                    created_at = request.createdAt,
                )
                if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) {
                    abortRouteReplacement(
                        ImportRouteReplacementResult.Rejected(
                            RouteReplacementDiagnostics.constraintViolation(request.candidateId),
                        ),
                    )
                }
                commitClaimed(request, allocateIds)
            }
        } catch (failure: RouteReplacementTypedRollback) {
            failure.result
        } catch (failure: Exception) {
            if (isSqliteConstraintFailure(failure)) {
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.constraintViolation(request.candidateId),
                )
            } else {
                throw failure
            }
        }

    private fun commitClaimed(
        request: ImportRouteReplacementRequest,
        allocateIds: () -> ImportRouteReplacementIds,
    ): ImportRouteReplacementResult {
        val ledgerId = request.identity.ledgerId.value
        val ledger = request.identity.ledgerId
        val candidateId = request.candidateId
        // V-2: the ONE fresh catalog this command validates and builds against. Read inside the
        // claim transaction, before any id allocation; a ledger without a loadable catalog is a
        // typed rejection (never a zero-value fallback and never the caller's snapshot).
        val catalog =
            catalogAdmission.loadCurrent(ledger)
                ?: abortRouteReplacement(
                    ImportRouteReplacementResult.Rejected(
                        RouteReplacementDiagnostics.targetInvalid(candidateId),
                        CatalogAdmissionRejection.CatalogUnavailable.toString(),
                    ),
                )
        val target =
            database.importRouteReplacementQueries
                .selectRouteReplacementTarget(ledgerId, candidateId.value)
                .executeAsOneOrNull()
                ?: abortRouteReplacement(
                    ImportRouteReplacementResult.Rejected(
                        RouteReplacementDiagnostics.notAuthorized(candidateId),
                        "IMPORT_CREATION_LINEAGE_MISSING",
                    ),
                )
        // Reverse creation lineage (D-372 batch 4, extension of D-143 V-2): the candidate-joined
        // target proves ONE confirmation for THIS candidate, but nothing yet proves the transaction
        // has exactly one CREATION confirmation. The transaction-keyed read is SQL-bounded to two
        // rows, so a second confirmation naming the same transaction (another candidate confirmed
        // into the same transaction) is a typed rejection, never resolved by picking a row. Zero
        // rows is equally impossible-but-refused: the target join already required one.
        val creationLineage =
            database.ledgerQueries
                .importCreationConfirmationByTransaction(ledgerId, target.transaction_id)
                .executeAsList()
        if (creationLineage.size != 1 || creationLineage.single().candidate_id != candidateId.value) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.notAuthorized(candidateId),
                    if (creationLineage.size != 1) {
                        "CREATION_LINEAGE_AMBIGUOUS"
                    } else {
                        "CREATION_CANDIDATE_MISMATCH"
                    },
                ),
            )
        }
        val status =
            database.ledgerQueries
                .selectImportCandidateCurrentStatus(ledgerId, candidateId.value)
                .executeAsOneOrNull()
                ?: abortRouteReplacement(
                    ImportRouteReplacementResult.Rejected(SpineDiagnostics.candidateNotFound(candidateId)),
                )
        if (status.status != "confirmed") {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.notAuthorized(candidateId),
                    "CANDIDATE_NOT_CONFIRMED",
                ),
            )
        }
        if (target.candidate_kind in IMPORT_ROUTE_NOT_AUTHORIZED_CANDIDATE_KINDS) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.notAuthorized(candidateId),
                    "SPECIALISED_FUNDING_SHAPE",
                ),
            )
        }
        if (database.ledgerQueries.selectImportCandidatePaymentProfile(ledgerId, candidateId.value).executeAsOneOrNull() != null) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.notAuthorized(candidateId),
                    "PAYMENT_PROFILE_NOT_ROUTABLE",
                ),
            )
        }
        // Server-side provider scope: the ledger-scoped session that actually intook this source
        // must prove a trusted D-372 format. The proof is the source's OWN triple (input_ref +
        // record_ordinal + source_id) matched to one intaken item of that session, so neither a
        // bare header nor another session's replay of the same source_id can stand in for it.
        // CMB/CCB sessions and pre-session sources are refused here, so hiding the UI entry is not
        // what keeps banks untouched.
        val sessionFormat =
            database.importRouteReplacementQueries
                .selectRouteReplacementSessionFormat(
                    ledger_id = ledgerId,
                    input_ref = target.input_ref,
                    record_ordinal = target.record_ordinal,
                    source_id = target.source_id,
                ).executeAsOneOrNull()
        if (!importD372SessionFormatAllowed(sessionFormat)) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.notAuthorized(candidateId),
                    if (sessionFormat == null) "SESSION_FORMAT_UNVERIFIED" else "SESSION_FORMAT_NOT_ALLOWED",
                ),
            )
        }
        if (target.content_hash != request.expectedContentHash) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(SpineDiagnostics.staleFingerprint(candidateId)),
            )
        }
        if (target.is_effective != 1L) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.notAuthorized(candidateId),
                    "TRANSACTION_NOT_EFFECTIVE",
                ),
            )
        }
        if (target.current_version_id != request.expectedCurrentVersionId.value) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.currentVersionStale(candidateId),
                ),
            )
        }
        val currentKind = target.canonical_kind ?: target.legacy_kind
        val latest = database.ledgerQueries.selectImportLatestRouteRevision(ledgerId, candidateId.value).executeAsOneOrNull()
        val latestSequence = latest?.sequence?.toInt() ?: 0
        // The fact a replacement may rely on is the confirmation's OWN authorized revision, never
        // a later unconfirmed revision that happens to be the latest row.
        val authorizedSequence = target.authorized_route_sequence?.toInt() ?: 0
        if (latestSequence != authorizedSequence) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.notAuthorized(candidateId),
                    "LATEST_ROUTE_NOT_CONFIRMED",
                ),
            )
        }
        if (latestSequence != request.expectedLatestRouteSequence) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.routeStale(candidateId),
                ),
            )
        }
        val postings = currentVersionPostings(ledgerId, target.transaction_id, candidateId)
        if (postings.size != 2) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.notAuthorized(candidateId),
                    "CURRENT_LEG_COUNT",
                ),
            )
        }
        val assetLegs = postings.filter { isOwnedRealAsset(ledger, it.accountId, catalog) }
        val assetLeg =
            assetLegs.singleOrNull()
                ?: abortRouteReplacement(
                    ImportRouteReplacementResult.Rejected(
                        RouteReplacementDiagnostics.notAuthorized(candidateId),
                        "OWN_REAL_ASSET_LEG_COUNT",
                    ),
                )
        val otherLeg = postings.first { it.id != assetLeg.id }
        if (assetLeg.amount.currency != otherLeg.amount.currency ||
            assetLeg.amount.minorUnits == 0L ||
            assetLeg.amount.minorUnits == Long.MIN_VALUE ||
            otherLeg.amount.minorUnits != -assetLeg.amount.minorUnits
        ) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.notAuthorized(candidateId),
                    "CURRENT_LEGS_NOT_ORDINARY",
                ),
            )
        }
        val direction = target.direction_token
        val directionToken =
            when (direction) {
                "in" -> "in"
                "out" -> "out"
                else ->
                    abortRouteReplacement(
                        ImportRouteReplacementResult.Rejected(
                            RouteReplacementDiagnostics.notAuthorized(candidateId),
                            "DIRECTION_NOT_MAPPED",
                        ),
                    )
            }
        val sourceRouteKind = latest?.route_kind
        val sourceRouteAllowed =
            when (request.target) {
                is ImportRouteReplacementTarget.CompleteOwnTransfer ->
                    when (sourceRouteKind) {
                        null -> true
                        "ordinary_expense" -> directionToken == "out"
                        "ordinary_income" -> directionToken == "in"
                        else -> false
                    }
                is ImportRouteReplacementTarget.LinkedRefund ->
                    sourceRouteKind == IMPORT_ROUTE_REPLACEMENT_FALLBACK_SOURCE_ROUTE_KIND
            }
        if (!sourceRouteAllowed) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.notAuthorized(candidateId),
                    "SOURCE_ROUTE_KIND",
                ),
            )
        }
        when (request.target) {
            is ImportRouteReplacementTarget.CompleteOwnTransfer ->
                if (currentKind != "EXPENSE" && currentKind != "INCOME") {
                    abortRouteReplacement(
                        ImportRouteReplacementResult.Rejected(
                            RouteReplacementDiagnostics.notAuthorized(candidateId),
                            "SOURCE_TRANSACTION_KIND",
                        ),
                    )
                }
            is ImportRouteReplacementTarget.LinkedRefund ->
                if (currentKind != "INCOME") {
                    abortRouteReplacement(
                        ImportRouteReplacementResult.Rejected(
                            RouteReplacementDiagnostics.notAuthorized(candidateId),
                            "SOURCE_TRANSACTION_KIND",
                        ),
                    )
                }
        }
        val planned: PlannedReplacement =
            when (val replacementTarget = request.target) {
                is ImportRouteReplacementTarget.CompleteOwnTransfer ->
                    planTransfer(
                        request = request,
                        target = target,
                        direction = directionToken,
                        assetLeg = assetLeg,
                        catalog = catalog,
                    )
                is ImportRouteReplacementTarget.LinkedRefund ->
                    planLinkedRefund(
                        request = request,
                        target = target,
                        direction = directionToken,
                        assetLeg = assetLeg,
                        catalog = catalog,
                        originalTransactionId = replacementTarget.originalTransactionId,
                        destinationAccountId = replacementTarget.destinationAccountId,
                    )
            }
        val ids = allocateIds()
        if (ids.postingIds.size != 2) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.constraintViolation(candidateId),
                    "POSTING_ID_COUNT",
                ),
            )
        }
        val times =
            try {
                TransactionTimes.collapsed(Instant.parse(target.version_occurred_at))
            } catch (_: IllegalArgumentException) {
                abortRouteReplacement(
                    ImportRouteReplacementResult.Rejected(SpineDiagnostics.routeShapeInvalid(candidateId), "OCCURRED_AT"),
                )
            }
        val postingSet =
            when (planned) {
                is PlannedReplacement.Transfer -> {
                    val created =
                        createOwnAssetPrincipalTransfer(
                            catalog,
                            OwnAssetPrincipalTransferCommand(
                                ledgerId = ledger,
                                sourceAccountId = planned.fromAccountId,
                                destinationAccountId = planned.toAccountId,
                                amount = planned.amount,
                                times = times,
                            ),
                            OwnAssetPrincipalTransferIds(
                                transactionId = TransactionId(target.transaction_id),
                                versionId = ids.versionId,
                                postingSetId = ids.postingSetId,
                                sourcePostingId = ids.postingIds[0],
                                destinationPostingId = ids.postingIds[1],
                            ),
                        )
                    when (created) {
                        is DomainResult.Success ->
                            created.value.formalTransaction.postingSets
                                .single()
                        is DomainResult.Failure ->
                            abortRouteReplacement(
                                ImportRouteReplacementResult.Rejected(
                                    RouteReplacementDiagnostics.targetInvalid(candidateId),
                                    created.violation.toString(),
                                ),
                            )
                    }
                }
                is PlannedReplacement.LinkedRefund -> {
                    val created =
                        createRefundReceipt(
                            catalog,
                            RefundReceiptCommand(
                                ledgerId = ledger,
                                originalTransactionId = planned.originalTransactionId,
                                amount = planned.amount,
                                categoryId = planned.inheritedCategoryId,
                                destinationAccountId = planned.destinationAccountId,
                                times = times,
                            ),
                            RefundReceiptIds(
                                transactionId = TransactionId(target.transaction_id),
                                versionId = ids.versionId,
                                postingSetId = ids.postingSetId,
                                destinationPostingId = ids.postingIds[0],
                                expensePostingId = ids.postingIds[1],
                            ),
                        )
                    when (created) {
                        is DomainResult.Success ->
                            created.value.formalTransaction.postingSets
                                .single()
                        is DomainResult.Failure ->
                            abortRouteReplacement(
                                ImportRouteReplacementResult.Rejected(
                                    RouteReplacementDiagnostics.targetInvalid(candidateId),
                                    created.violation.toString(),
                                ),
                            )
                    }
                }
            }
        // The authoritative statistics time is the ONE already stored on the observed current
        // version; the request carries no time to authorize (plan line 138). The D-113 successor
        // timestamp follows the same value instead of an invented "now".
        val statisticsInstant =
            try {
                Instant.parse(target.version_statistics_at)
            } catch (_: IllegalArgumentException) {
                abortRouteReplacement(
                    ImportRouteReplacementResult.Rejected(
                        RouteReplacementDiagnostics.shapeInvalid(candidateId),
                        "STATISTICS_AT",
                    ),
                )
            }
        // Shared D-113 pre-CAS pass: a changed/removed matched real leg is invalidated while the old
        // posting is still current; unchanged matched legs are deferred to their CHECKED successor
        // after the CAS. The correction snapshot only supplies the transaction/statistics identity,
        // the amount and the target shape; the composition reads the rest from the stored legs.
        val invalidationPass =
            versionReconciliation.invalidateChangedLegs(
                TransactionCorrectionRequestIdentity(
                    ledgerId = ledger,
                    requestId = RequestId(request.identity.requestId.value),
                ),
                TransactionCorrectionRequestSnapshot(
                    ledgerId = ledger,
                    transactionId = TransactionId(target.transaction_id),
                    expectedCurrentVersionId = TransactionVersionId(target.current_version_id),
                    note = target.version_note,
                    statisticsAt = statisticsInstant,
                    amount = planned.amount,
                    categoryId = planned.inheritedCategoryId,
                    fundingAccountId = planned.fundingAccountId,
                    destinationAccountId = planned.destinationAccountId?.value,
                    feeMinor = 0L,
                ),
                postings,
                postingSet.postings,
                reuseCurrentPostingSet = false,
            )
        val pendingSuccessors =
            when (invalidationPass) {
                is SqlDelightVersionCorrectionReconciliation.InvalidationPass.Proceed ->
                    invalidationPass.pendingSuccessors
                is SqlDelightVersionCorrectionReconciliation.InvalidationPass.Rejected ->
                    abortRouteReplacement(
                        ImportRouteReplacementResult.Rejected(
                            RouteReplacementDiagnostics.reconciliationRejected(candidateId),
                            invalidationPass.code,
                        ),
                    )
            }
        database.importRouteReplacementQueries.copyRouteReplacementVersionWithNewPostingSet(
            version_id = ids.versionId.value,
            new_posting_set_id = ids.postingSetId.value,
            transaction_id = target.transaction_id,
            ledger_id = ledgerId,
            expected_current_version_id = request.expectedCurrentVersionId.value,
        )
        if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) {
            // The statement-level CAS lost: throw so every write above (claim, command row and any
            // invalidation) rolls back. Never return here.
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.currentVersionStale(candidateId),
                ),
            )
        }
        database.ledgerQueries.insertPostingSet(ids.postingSetId.value, ledgerId)
        postingSet.postings.forEachIndexed { index, posting ->
            database.ledgerQueries.insertPosting(
                posting_id = posting.id.value,
                posting_set_id = ids.postingSetId.value,
                ledger_id = ledgerId,
                posting_index = index.toLong(),
                account_id = posting.accountId.value,
                amount_minor = posting.amount.minorUnits,
                currency_code = posting.amount.currency.code,
                currency_precision =
                    posting.amount.currency.precision
                        .toLong(),
            )
        }
        database.ledgerQueries.compareAndSetCurrentVersion(
            ids.versionId.value,
            target.transaction_id,
            ledgerId,
            request.expectedCurrentVersionId.value,
        )
        check(database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() == 1L) {
            "Route replacement CAS must advance exactly one current-version row"
        }
        val replacementKind = planned.replacementCanonicalKind
        database.importRouteReplacementQueries.updateRouteReplacementTransactionKindPair(
            canonical_kind = replacementKind,
            transaction_id = target.transaction_id,
            ledger_id = ledgerId,
            expected_current_kind = currentKind,
        )
        if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.constraintViolation(candidateId),
                    "KIND_PAIR_CAS",
                ),
            )
        }
        val routeSequence = request.expectedLatestRouteSequence + 1
        val previousSequence = if (request.expectedLatestRouteSequence == 0) null else request.expectedLatestRouteSequence.toLong()
        database.importRouteReplacementQueries.insertRouteReplacementRouteRevision(
            ledger_id = ledgerId,
            candidate_id = candidateId.value,
            sequence = routeSequence.toLong(),
            request_id = request.identity.requestId.value,
            previous_sequence = previousSequence,
            route_kind = planned.routeKindStorage,
            expected_content_hash = request.expectedContentHash,
            funding_account_id = planned.routeFundingAccountId?.value,
            from_account_id = planned.routeFromAccountId?.value,
            to_account_id = planned.routeToAccountId?.value,
            original_transaction_id = planned.routeOriginalTransactionId?.value,
            created_at = request.createdAt,
        )
        // Post-CAS pass: every unchanged matched leg gets its CHECKED successor pointing at the new
        // posting. A failure rolls the entire command back.
        val successorFailure = versionReconciliation.inheritUnchangedLegs(pendingSuccessors)
        if (successorFailure != null) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.reconciliationRejected(candidateId),
                    (successorFailure as? com.unifiedledger.application.P408ReconciliationResult.Rejected)?.code,
                ),
            )
        }
        database.importRouteReplacementQueries.insertRouteReplacementCommandItem(
            ledger_id = ledgerId,
            request_id = request.identity.requestId.value,
            member_request_id = target.confirmation_request_id,
            candidate_id = candidateId.value,
            transaction_id = target.transaction_id,
            expected_route_sequence = request.expectedLatestRouteSequence.toLong(),
            expected_content_hash = request.expectedContentHash,
            expected_current_version_id = request.expectedCurrentVersionId.value,
        )
        database.importRouteReplacementQueries.insertRouteReplacementCommandItemResult(
            ledger_id = ledgerId,
            request_id = request.identity.requestId.value,
            result_kind = "accepted",
            diagnostic_code = null,
            member_receipt_request_id = target.confirmation_request_id,
            transaction_id = target.transaction_id,
        )
        database.importRouteReplacementQueries.insertRouteReplacementCommandReceipt(
            ledger_id = ledgerId,
            request_id = request.identity.requestId.value,
            created_at = request.createdAt,
        )
        return ImportRouteReplacementResult.Replaced(
            ImportRouteReplacementReceipt(
                requestId = request.identity.requestId,
                candidateId = candidateId,
                transactionId = TransactionId(target.transaction_id),
                versionId = ids.versionId,
                routeSequence = routeSequence,
                routeKindStorage = planned.routeKindStorage,
            ),
        )
    }

    private fun planTransfer(
        request: ImportRouteReplacementRequest,
        target: com.unifiedledger.data.db.SelectRouteReplacementTarget,
        direction: String,
        assetLeg: Posting,
        catalog: LedgerCatalog,
    ): PlannedReplacement {
        val candidateId = request.candidateId
        val replacement = request.target as ImportRouteReplacementTarget.CompleteOwnTransfer
        // Raw catalog lookups: the admissibility decision belongs to the shared V-2 validator
        // below, so its typed tokens (not a second private predicate) are what the caller sees.
        val from =
            catalogAccount(catalog, request.identity.ledgerId, replacement.fromAccountId)
                ?: abortRouteReplacement(
                    ImportRouteReplacementResult.Rejected(
                        RouteReplacementDiagnostics.targetInvalid(candidateId),
                        CatalogAdmissionRejection.PaymentAccountNotFound.toString(),
                    ),
                )
        val to =
            catalogAccount(catalog, request.identity.ledgerId, replacement.toAccountId)
                ?: abortRouteReplacement(
                    ImportRouteReplacementResult.Rejected(
                        RouteReplacementDiagnostics.targetInvalid(candidateId),
                        CatalogAdmissionRejection.PaymentAccountNotFound.toString(),
                    ),
                )
        if (from.id == to.id) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.targetInvalid(candidateId),
                    "DISTINCT_ACCOUNTS",
                ),
            )
        }
        // D-143 V-2: both transfer endpoints are revalidated against the fresh catalog this
        // transaction just read (existence, active, same ledger, ASSET, owned, real), with a
        // zero-fee shape so no fee category is involved. The same catalog builds the posting set.
        admitTransferEndpoints(
            catalog = catalog,
            ledgerId = request.identity.ledgerId,
            from = from,
            to = to,
            feeCurrency = assetLeg.amount.currency,
            candidateId = candidateId,
        )
        val magnitude = legMagnitude(assetLeg)
        if (magnitude == null) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.notAuthorized(candidateId),
                    "LEG_AMOUNT",
                ),
            )
        }
        // The direction-matched leg the transaction already owns must stay the same economic leg:
        // money leaving the observed account keeps it as the FROM leg, money arriving keeps it as
        // the TO leg. This is what lets the D-113 pass treat it as an unchanged matched leg.
        if (direction == "out") {
            if (assetLeg.amount.minorUnits >= 0L || from.id != assetLeg.accountId) {
                abortRouteReplacement(
                    ImportRouteReplacementResult.Rejected(
                        RouteReplacementDiagnostics.targetInvalid(candidateId),
                        "DIRECTION_LEG_MISMATCH",
                    ),
                )
            }
        } else {
            if (assetLeg.amount.minorUnits <= 0L || to.id != assetLeg.accountId) {
                abortRouteReplacement(
                    ImportRouteReplacementResult.Rejected(
                        RouteReplacementDiagnostics.targetInvalid(candidateId),
                        "DIRECTION_LEG_MISMATCH",
                    ),
                )
            }
        }
        if (from.currency != assetLeg.amount.currency || to.currency != assetLeg.amount.currency) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.targetInvalid(candidateId),
                    "TRANSFER_CURRENCY",
                ),
            )
        }
        // A transaction that already backs an effective refund — manual, credit-import, C1 route
        // confirmation or a previous batch-4 route replacement — can never be converted into a
        // transfer: the refund relation would lose the expense it depends on. The write gate keeps
        // the FULL relation validation so a malformed link is diagnosable (not just "present"); the
        // bounded single-row existence probe is a preview-side optimization only.
        when (val links = effectiveRefunds.linkedRefunds(request.identity.ledgerId, TransactionId(target.transaction_id))) {
            is EffectiveRefundLinksResult.Links ->
                if (links.links.isNotEmpty()) {
                    abortRouteReplacement(
                        ImportRouteReplacementResult.Rejected(
                            RouteReplacementDiagnostics.notAuthorized(candidateId),
                            "REFUND_DEPENDENCY",
                        ),
                    )
                }
            is EffectiveRefundLinksResult.Rejected ->
                abortRouteReplacement(
                    ImportRouteReplacementResult.Rejected(
                        RouteReplacementDiagnostics.notAuthorized(candidateId),
                        "REFUND_DEPENDENCY_${links.code.name}",
                    ),
                )
        }
        return PlannedReplacement.Transfer(
            fromAccountId = from.id,
            toAccountId = to.id,
            amount = Money.ofMinor(magnitude, assetLeg.amount.currency),
            inheritedCategoryId = null,
            fundingAccountId = from.id,
            destinationAccountId = null,
            routeFundingAccountId = null,
            routeFromAccountId = from.id,
            routeToAccountId = to.id,
            routeOriginalTransactionId = null,
            routeKindStorage = IMPORT_ROUTE_REPLACEMENT_TRANSFER_ROUTE_KIND,
            replacementCanonicalKind = TransactionKind.ACCOUNT_TRANSFER.name,
        )
    }

    private fun planLinkedRefund(
        request: ImportRouteReplacementRequest,
        target: com.unifiedledger.data.db.SelectRouteReplacementTarget,
        direction: String,
        assetLeg: Posting,
        catalog: LedgerCatalog,
        originalTransactionId: TransactionId,
        destinationAccountId: AccountId,
    ): PlannedReplacement {
        val candidateId = request.candidateId
        if (direction != "in" || assetLeg.amount.minorUnits <= 0L) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.notAuthorized(candidateId),
                    "REFUND_INCOME_LEG",
                ),
            )
        }
        // The arrival leg keeps its balance effect: the user-authorized destination must be the
        // income's own current real asset leg, never a different account.
        if (destinationAccountId != assetLeg.accountId) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.targetInvalid(candidateId),
                    "DESTINATION_LEG_MISMATCH",
                ),
            )
        }
        if (originalTransactionId.value == target.transaction_id) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.targetInvalid(candidateId),
                    "ORIGINAL_IS_SELF",
                ),
            )
        }
        val original =
            database.ledgerQueries
                .selectManualRefundableOriginal(request.identity.ledgerId.value, originalTransactionId.value)
                .executeAsOneOrNull()
                ?: abortRouteReplacement(
                    ImportRouteReplacementResult.Rejected(
                        RouteReplacementDiagnostics.originalInvalid(candidateId),
                        "ORIGINAL_NOT_REFUNDABLE",
                    ),
                )
        val capMinor = original.amount_minor
        val capCurrency = original.currency_code
        val capPrecision = original.currency_precision
        val capCategory = original.category_id
        if (capMinor == null || capMinor <= 0L || capCurrency == null || capPrecision == null || capCategory == null) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.originalInvalid(candidateId),
                    "ORIGINAL_SHAPE",
                ),
            )
        }
        val currency = assetLeg.amount.currency
        // Long-vs-Long equality: never narrow the stored precision to compare it.
        if (capCurrency != currency.code || capPrecision != currency.precision.toLong()) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.originalInvalid(candidateId),
                    "ORIGINAL_CURRENCY_PRECISION",
                ),
            )
        }
        val sourceAmount = target.amount_minor
        val sourceCurrency = target.currency_code
        val sourcePrecision = target.currency_precision
        if (sourceAmount == null || sourceCurrency == null || sourcePrecision == null) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.notAuthorized(candidateId),
                    "SOURCE_AMOUNT",
                ),
            )
        }
        // The stored source precision is a Long, while every exact-scale helper takes an Int. Range
        // it BEFORE narrowing: a negative or out-of-Int-range Long must be a typed rejection, never
        // a wrapped `toInt()` that happens to look like a valid scale.
        if (sourcePrecision !in 0L..MAX_CURRENCY_PRECISION) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.targetInvalid(candidateId),
                    "SOURCE_PRECISION_OUT_OF_RANGE",
                ),
            )
        }
        // The source currency CODE must be the actual arrival leg's currency code. Matching numeric
        // minor units and precision alone are not proof of the same money: two ISO currencies can
        // share a scale, and relinking under another code would silently change the refund's
        // currency. The preview applies the same code+precision rule.
        if (sourceCurrency != currency.code) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.targetInvalid(candidateId),
                    "SOURCE_CURRENCY_NOT_EXACT",
                ),
            )
        }
        val normalizedSource =
            normalizeImportSourceMinorForCapacity(sourceAmount, sourcePrecision.toInt(), currency)
                ?: abortRouteReplacement(
                    ImportRouteReplacementResult.Rejected(
                        RouteReplacementDiagnostics.targetInvalid(candidateId),
                        "SOURCE_PRECISION_NOT_EXACT",
                    ),
                )
        // The immutable source amount is the amount the linked refund must carry; the current
        // arrival leg already holds it, so a mismatch means the transaction was changed into a
        // different amount and this command must not relink it silently.
        if (normalizedSource != assetLeg.amount.minorUnits) {
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(
                    RouteReplacementDiagnostics.targetInvalid(candidateId),
                    "SOURCE_AMOUNT_DRIFT",
                ),
            )
        }
        when (
            val capacity =
                effectiveRefunds.remainingCapacity(
                    request.identity.ledgerId,
                    originalTransactionId,
                    Money.ofMinor(capMinor, currency),
                )
        ) {
            is EffectiveRefundCapacityResult.Available ->
                if (assetLeg.amount.minorUnits > capacity.remaining.minorUnits) {
                    abortRouteReplacement(
                        ImportRouteReplacementResult.Rejected(
                            RouteReplacementDiagnostics.capacityExceeded(candidateId),
                        ),
                    )
                }
            is EffectiveRefundCapacityResult.Exceeded ->
                abortRouteReplacement(
                    ImportRouteReplacementResult.Rejected(
                        RouteReplacementDiagnostics.capacityExceeded(candidateId),
                    ),
                )
            is EffectiveRefundCapacityResult.Rejected ->
                abortRouteReplacement(
                    ImportRouteReplacementResult.Rejected(
                        RouteReplacementDiagnostics.originalInvalid(candidateId),
                        "CAPACITY_${capacity.code.name}",
                    ),
                )
        }
        val inheritedCategoryId = CategoryId(capCategory)
        // D-143 V-2: the refund's arrival account AND the inherited original expense's exact leaf
        // category are revalidated against the fresh catalog inside this transaction. The category
        // is never supplied by the caller and never read from the route revision (it stores none):
        // it is the original's current leaf, and it must still be an active same-ledger EXPENSE
        // leaf whose posting account is a hidden same-ledger EXPENSE account.
        val admission =
            validateManualExpenseAdmission(
                catalog = catalog,
                ledgerId = request.identity.ledgerId,
                paymentAccountId = destinationAccountId,
                categoryId = inheritedCategoryId,
            )
        if (admission != null) {
            // Account-shaped violations invalidate the chosen target; category-shaped ones
            // invalidate the inherited original, which is where the category comes from.
            val diagnostic =
                when (admission) {
                    CatalogAdmissionViolation.PaymentAccountNotFound,
                    CatalogAdmissionViolation.PaymentAccountInactive,
                    CatalogAdmissionViolation.PaymentAccountNotManageableFinancial,
                    CatalogAdmissionViolation.PaymentAccountWrongKind,
                    ->
                        RouteReplacementDiagnostics.targetInvalid(candidateId)
                    CatalogAdmissionViolation.CategoryNotFound,
                    CatalogAdmissionViolation.CategoryInactive,
                    CatalogAdmissionViolation.CategoryNotLeaf,
                    CatalogAdmissionViolation.CategoryKindMismatch,
                    ->
                        RouteReplacementDiagnostics.originalInvalid(candidateId)
                }
            abortRouteReplacement(
                ImportRouteReplacementResult.Rejected(diagnostic, admission.toDomainViolation().toString()),
            )
        }
        return PlannedReplacement.LinkedRefund(
            originalTransactionId = originalTransactionId,
            destinationAccountId = destinationAccountId,
            amount = Money.ofMinor(assetLeg.amount.minorUnits, currency),
            inheritedCategoryId = inheritedCategoryId,
            fundingAccountId = destinationAccountId,
            routeFundingAccountId = destinationAccountId,
            routeOriginalTransactionId = originalTransactionId,
            routeKindStorage = IMPORT_ROUTE_REPLACEMENT_REFUND_ROUTE_KIND,
            replacementCanonicalKind = TransactionKind.REFUND_RECEIPT.name,
        )
    }

    private fun resolveReplay(request: ImportRouteReplacementRequest): ImportRouteReplacementResult {
        val binding =
            database.importRouteReplacementQueries
                .selectRouteReplacementBinding(request.identity.ledgerId.value, request.identity.requestId.value)
                .executeAsOneOrNull()
                ?: return ImportRouteReplacementResult.Rejected(
                    SpineDiagnostics.requestIdentityConflict(request.identity.requestId),
                )
        val expectedSequence = request.expectedLatestRouteSequence
        // Bind the stored snapshot into stable locals: the generated row may type these nullable
        // columns as nullable, and a replay must answer the typed conflict instead of guessing.
        val storedExpectedSequence = binding.expected_route_sequence?.toInt()
        val storedRouteSequence = binding.route_sequence?.toInt()
        if (storedExpectedSequence == null || storedRouteSequence == null) {
            return ImportRouteReplacementResult.Rejected(
                SpineDiagnostics.requestIdentityConflict(request.identity.requestId),
            )
        }
        val targetMatches =
            when (val target = request.target) {
                is ImportRouteReplacementTarget.CompleteOwnTransfer ->
                    binding.route_funding_account_id == null &&
                        binding.route_from_account_id == target.fromAccountId.value &&
                        binding.route_to_account_id == target.toAccountId.value &&
                        binding.route_original_transaction_id == null
                is ImportRouteReplacementTarget.LinkedRefund ->
                    binding.route_funding_account_id == target.destinationAccountId.value &&
                        binding.route_from_account_id == null &&
                        binding.route_to_account_id == null &&
                        binding.route_original_transaction_id == target.originalTransactionId.value
            }
        val equivalent =
            binding.command_kind == "route_replace" &&
                binding.scope_id == request.candidateId.value &&
                binding.request_fingerprint == importRouteReplacementFingerprint(request) &&
                binding.candidate_id == request.candidateId.value &&
                binding.created_transaction_id == binding.transaction_id &&
                storedExpectedSequence == expectedSequence &&
                binding.expected_content_hash == request.expectedContentHash &&
                binding.expected_current_version_id == request.expectedCurrentVersionId.value &&
                binding.result_kind == "accepted" &&
                storedRouteSequence == expectedSequence + 1 &&
                binding.route_kind == request.target.routeKindStorage &&
                binding.route_category_id == null &&
                targetMatches
        if (!equivalent) {
            return ImportRouteReplacementResult.Rejected(
                SpineDiagnostics.requestIdentityConflict(request.identity.requestId),
            )
        }
        return ImportRouteReplacementResult.NoChange(
            ImportRouteReplacementReceipt(
                requestId = request.identity.requestId,
                candidateId = request.candidateId,
                transactionId = TransactionId(binding.transaction_id),
                versionId = TransactionVersionId(binding.replacement_version_id),
                routeSequence = storedRouteSequence,
                routeKindStorage = binding.route_kind,
            ),
            IMPORT_ROUTE_REPLACEMENT_NO_CHANGE_REASON_CODE,
        )
    }

    private fun currentVersionPostings(
        ledgerId: String,
        transactionId: String,
        candidateId: com.unifiedledger.application.ImportCandidateId,
    ): List<Posting> =
        database.ledgerQueries
            .currentVersionPostingsForTransaction(ledgerId, transactionId) { postingId, _, accountId, amountMinor, currencyCode, currencyPrecision ->
                // The stored precision is a Long. Range it before narrowing: a wrapped `toInt()`
                // would fabricate a valid-looking currency (e.g. 2^32+2 -> 2) and let the transfer
                // compare/commit against the wrong scale.
                if (currencyPrecision !in 0L..MAX_CURRENCY_PRECISION) {
                    abortRouteReplacement(
                        ImportRouteReplacementResult.Rejected(
                            RouteReplacementDiagnostics.targetInvalid(candidateId),
                            "CURRENT_POSTING_PRECISION",
                        ),
                    )
                }
                Posting(
                    id = PostingId(postingId),
                    accountId = AccountId(accountId),
                    amount = Money.ofMinor(amountMinor, com.unifiedledger.domain.CurrencyUnit(currencyCode, currencyPrecision.toInt())),
                )
            }.executeAsList()

    /**
     * Public ledger/id lookup over the catalog's public snapshot. `LedgerCatalog.account(id)` and
     * `.category(id)` are `internal` to ledger-domain and cannot be called from this module, so the
     * data layer reads the public `accounts`/`categories` lists under the ledger + id predicate; no
     * new domain surface is introduced.
     */
    private fun isOwnedRealAsset(
        ledgerId: com.unifiedledger.domain.LedgerId,
        accountId: AccountId,
        catalog: LedgerCatalog,
    ): Boolean = account(catalog, ledgerId, accountId) != null

    private fun account(
        catalog: LedgerCatalog,
        ledgerId: com.unifiedledger.domain.LedgerId,
        accountId: AccountId,
    ): Account? {
        val account =
            catalog.accounts.firstOrNull { it.id == accountId && it.ledgerId == ledgerId }
                ?: return null
        if (account.kind != AccountKind.ASSET || !account.ownedByUser || !account.realAccount) {
            return null
        }
        return account
    }

    /** Any same-ledger catalog account, unfiltered: V-2 admission owns the admissibility tokens. */
    private fun catalogAccount(
        catalog: LedgerCatalog,
        ledgerId: LedgerId,
        accountId: AccountId,
    ): Account? = catalog.accounts.firstOrNull { it.id == accountId && it.ledgerId == ledgerId }

    /**
     * D-143 V-2 transfer admission against the fresh catalog: both endpoints must exist, be active,
     * same-ledger, ASSET, owned and real. A zero fee is passed because a route replacement carries
     * no fee field; `null` is the only legal fee-category shape at zero fee.
     */
    private fun admitTransferEndpoints(
        catalog: LedgerCatalog,
        ledgerId: LedgerId,
        from: Account,
        to: Account,
        feeCurrency: com.unifiedledger.domain.CurrencyUnit,
        candidateId: com.unifiedledger.application.ImportCandidateId,
    ) {
        val violation =
            validateManualTransferAdmission(
                catalog = catalog,
                ledgerId = ledgerId,
                sourceAccountId = from.id,
                destinationAccountId = to.id,
                fee = Money.ofMinor(0L, feeCurrency),
                feeCategoryId = null,
            ) ?: return
        abortRouteReplacement(
            ImportRouteReplacementResult.Rejected(
                RouteReplacementDiagnostics.targetInvalid(candidateId),
                violation.toString(),
            ),
        )
    }

    private fun legMagnitude(leg: Posting): Long? {
        val minor = leg.amount.minorUnits
        if (minor == Long.MIN_VALUE || minor == 0L) return null
        return if (minor < 0L) -minor else minor
    }

    /** The pre-graph plan; it carries the shape the caller selected plus the shape facts. */
    private sealed interface PlannedReplacement {
        val amount: Money
        val inheritedCategoryId: CategoryId?
        val fundingAccountId: AccountId
        val destinationAccountId: AccountId?
        val routeFundingAccountId: AccountId?
        val routeFromAccountId: AccountId?
        val routeToAccountId: AccountId?
        val routeOriginalTransactionId: TransactionId?
        val routeKindStorage: String
        val replacementCanonicalKind: String

        data class Transfer(
            val fromAccountId: AccountId,
            val toAccountId: AccountId,
            override val amount: Money,
            override val inheritedCategoryId: CategoryId?,
            override val fundingAccountId: AccountId,
            override val destinationAccountId: AccountId?,
            override val routeFundingAccountId: AccountId?,
            override val routeFromAccountId: AccountId?,
            override val routeToAccountId: AccountId?,
            override val routeOriginalTransactionId: TransactionId?,
            override val routeKindStorage: String,
            override val replacementCanonicalKind: String,
        ) : PlannedReplacement

        data class LinkedRefund(
            val originalTransactionId: TransactionId,
            override val destinationAccountId: AccountId,
            override val amount: Money,
            override val inheritedCategoryId: CategoryId,
            override val fundingAccountId: AccountId,
            override val routeFundingAccountId: AccountId?,
            override val routeOriginalTransactionId: TransactionId?,
            override val routeKindStorage: String,
            override val replacementCanonicalKind: String,
        ) : PlannedReplacement {
            override val routeFromAccountId: AccountId? get() = null
            override val routeToAccountId: AccountId? get() = null
        }
    }

    companion object {
        /** Android platform-configured path: the connection already enforces foreign keys. */
        internal fun forPlatformConfiguredDatabase(database: LedgerDatabase): SqlDelightImportRouteReplacementStore =
            SqlDelightImportRouteReplacementStore(
                database,
                SqlDelightEffectiveRefunds(database),
                SqlDelightVersionCorrectionReconciliation.create(
                    database,
                    SqlDelightCorrectionStore.forPlatformConfiguredDatabase(database),
                ),
                SqlDelightCatalogStore.forPlatformConfiguredDatabase(database),
            )
    }
}

private class RouteReplacementTypedRollback(
    val result: ImportRouteReplacementResult,
) : RuntimeException()

private fun abortRouteReplacement(result: ImportRouteReplacementResult): Nothing = throw RouteReplacementTypedRollback(result)
