package com.unifiedledger.data

import app.cash.sqldelight.db.SqlDriver
import com.unifiedledger.application.AnnotationFailureCode
import com.unifiedledger.application.AnnotationReceiptOutcome
import com.unifiedledger.application.TransactionAnnotationAuthority
import com.unifiedledger.application.TransactionAnnotationCommitPort
import com.unifiedledger.application.TransactionAnnotationHistoryEntry
import com.unifiedledger.application.TransactionAnnotationReader
import com.unifiedledger.application.TransactionAnnotationReceipt
import com.unifiedledger.application.TransactionAnnotationRequest
import com.unifiedledger.application.TransactionAnnotationResult
import com.unifiedledger.application.TransactionAnnotationSnapshot
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.CatalogItem
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.NO_ANNOTATION_REVISION
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.domain.OriginalAmountResult
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionAnnotation
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.domain.validateOriginalAmountInfo

/**
 * P7-08 08.A (D-187; spec sections 3.1/3.2) transaction annotation store.
 *
 * Claim-first atomic annotation boundary: the `(ledgerId, requestId)` claim, the new immutable
 * annotation revision, its tag association rows, the insert-or-advance of the current pointer and
 * the receipt are written in ONE transaction. An equivalent snapshot replay returns the original
 * receipt with zero writes; a same-id different-snapshot request returns `RequestIdentityConflict`;
 * a stale `expectedAnnotationRevision` (sentinel 0 == no current annotation) returns
 * `AnnotationRevisionConflict`; a stale `expectedCurrentVersionId` returns
 * `AnnotationCurrentVersionConflict`; a voided transaction is `Rejected` by the conservative gate.
 * Every typed failure throws out of the transaction, so the claim is rolled back too and the
 * identity stays retryable.
 *
 * Spec section 8 open item 4 ruling (claim-table annotation encoding): the 08.B extension of the
 * existing `manual_*_request` tables uses encoding (a) — dedicated NULLABLE columns — and its
 * replay matcher is a STRUCTURED per-column comparison whose missing-field default is the frozen
 * "no annotation" (empty tag set / null merchant). This 08.A owner is a brand-new table with no
 * legacy rows, so its canonical `request_snapshot` (a deterministic, sorted, JCS-escaped encoding
 * of exactly transactionId + tag set + merchantId) is provably identical to a structured
 * per-column comparison; the same snapshot excluded the CAS fields so a stale retry of the SAME
 * intent replays the original receipt.
 */
class SqlDelightTransactionAnnotationStore private constructor(
    private val database: LedgerDatabase,
) : TransactionAnnotationCommitPort,
    TransactionAnnotationReader {
    constructor(database: LedgerDatabase, driver: SqlDriver) : this(database) {
        configureSqliteConnection(driver)
    }

    private val catalogReader: SqlDelightTagMerchantCatalogStore =
        SqlDelightTagMerchantCatalogStore.forPlatformConfiguredDatabase(database)

    /**
     * P7-08 08.B-2 (spec section 4.4): the pre-commit projection the edit entry needs. Reads the
     * current annotation pointer (absent ⇒ the sentinel [NO_ANNOTATION_REVISION]), that revision's
     * tag rows and merchant, and the transaction's current financial version — the same values
     * [commitOnce]'s CAS compares against, read here without a claim so the form can show the
     * current selection. Returns `null` when the current version cannot be resolved (an unknown
     * transaction, or a ledger this database does not hold), which the entry treats as "not
     * editable" rather than fabricating CAS tokens.
     */
    override fun load(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): TransactionAnnotationSnapshot? {
        val ledger = ledgerId.value
        val transaction = transactionId.value
        val currentVersionId =
            database.ledgerQueries
                .selectCurrentVersionIdForTransaction(ledger, transaction)
                .executeAsOneOrNull()
                ?: return null
        val pointer =
            database.ledgerQueries
                .selectTransactionAnnotationCurrentRevision(ledger, transaction)
                .executeAsOneOrNull()
        val revision = pointer ?: NO_ANNOTATION_REVISION
        val currentRevisionRow =
            if (pointer == null) {
                null
            } else {
                database.ledgerQueries
                    .selectTransactionAnnotationRevision(ledger, transaction, revision) { _, observedVersion, merchant, _, _ ->
                        AnnotationRevisionLookup(observedVersion, merchant.orEmpty())
                    }.executeAsOneOrNull()
            }
        val tags =
            if (pointer == null) {
                emptyList()
            } else {
                database.ledgerQueries
                    .selectTransactionAnnotationCurrentTagIds(ledger, transaction)
                    .executeAsList()
            }
        // The generated mapper is `<T : Any>`, so the nullable merchant column cannot be returned
        // directly; box it as an empty string in the revision lookup and unbox it here.
        val merchantId = currentRevisionRow?.merchant?.takeIf { it.isNotEmpty() }
        val originalAmountInfo =
            if (currentRevisionRow == null || currentRevisionRow.observedTransactionVersionId != currentVersionId) {
                // The original-amount annotation is bound to the immutable transaction version the
                // revision observed. A financial correction creates a new current version without
                // touching the surviving annotation revision, so that older revision's original
                // amount must never surface as the corrected version's current original amount;
                // it remains readable only through the immutable revision history.
                null
            } else {
                database.ledgerQueries
                    .selectTransactionAnnotationOriginalAmount(ledger, transaction, revision) {
                        originalAmountMinor,
                        originalCurrencyCode,
                        originalCurrencyPrecision,
                        settlementMinor,
                        settlementCurrencyCode,
                        settlementCurrencyPrecision,
                        channel,
                        rateNumerator,
                        rateDenominator,
                        rateDirection,
                        sourceName,
                        note,
                        referenceId,
                        ->
                        OriginalAmountLookup(
                            originalAmountInfoFromColumns(
                                originalAmountMinor = originalAmountMinor,
                                originalCurrencyCode = originalCurrencyCode,
                                originalCurrencyPrecision = originalCurrencyPrecision,
                                settlementMinor = settlementMinor,
                                settlementCurrencyCode = settlementCurrencyCode,
                                settlementCurrencyPrecision = settlementCurrencyPrecision,
                                channel = channel,
                                rateNumerator = rateNumerator,
                                rateDenominator = rateDenominator,
                                rateDirection = rateDirection,
                                sourceName = sourceName,
                                note = note,
                                referenceId = referenceId,
                            ),
                        )
                    }.executeAsOneOrNull()
                    ?.info
            }
        return TransactionAnnotationSnapshot(
            ledgerId = ledgerId,
            transactionId = transactionId,
            currentAnnotationRevision = revision,
            currentVersionId = TransactionVersionId(currentVersionId),
            tagIds = tags.map(::TagId),
            merchantId = merchantId?.let(::MerchantId),
            originalAmountInfo = originalAmountInfo,
        )
    }

    /**
     * P7-08 08.D (spec section 3.5): the transaction's WHOLE read-only annotation history — every
     * immutable revision with its association, request id and audit instant, ordered by revision.
     * Two additive named queries (the revisions, then one batched tag read — never a per-revision
     * lookup loop). An empty list is an honest "never annotated"; a SQL failure propagates so the
     * caller can map it to "no history block" instead of a fabricated empty one.
     */
    override fun loadHistory(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): List<TransactionAnnotationHistoryEntry> {
        val ledger = ledgerId.value
        val transaction = transactionId.value
        val tagsByRevision =
            database.ledgerQueries
                .transactionAnnotationHistoryTagsForTransaction(ledger, transaction) { revision, tagId -> revision to tagId }
                .executeAsList()
                .groupBy({ it.first }, { it.second })
        val originalAmountByRevision =
            database.ledgerQueries
                .transactionAnnotationOriginalAmountHistoryForTransaction(ledger, transaction) {
                    revision,
                    originalAmountMinor,
                    originalCurrencyCode,
                    originalCurrencyPrecision,
                    settlementMinor,
                    settlementCurrencyCode,
                    settlementCurrencyPrecision,
                    channel,
                    rateNumerator,
                    rateDenominator,
                    rateDirection,
                    sourceName,
                    note,
                    referenceId,
                    ->
                    revision to
                        originalAmountInfoFromColumns(
                            originalAmountMinor = originalAmountMinor,
                            originalCurrencyCode = originalCurrencyCode,
                            originalCurrencyPrecision = originalCurrencyPrecision,
                            settlementMinor = settlementMinor,
                            settlementCurrencyCode = settlementCurrencyCode,
                            settlementCurrencyPrecision = settlementCurrencyPrecision,
                            channel = channel,
                            rateNumerator = rateNumerator,
                            rateDenominator = rateDenominator,
                            rateDirection = rateDirection,
                            sourceName = sourceName,
                            note = note,
                            referenceId = referenceId,
                        )
                }.executeAsList()
                .mapNotNull { (revision, info) -> if (info != null) revision to info else null }
                .toMap()
        return database.ledgerQueries
            .transactionAnnotationHistoryForTransaction(ledger, transaction) { revision, observedVersion, merchant, requestId, createdAt ->
                TransactionAnnotationHistoryEntry(
                    annotationRevision = revision,
                    observedTransactionVersionId = TransactionVersionId(observedVersion),
                    tagIds = (tagsByRevision[revision] ?: emptyList()).map(::TagId),
                    merchantId = merchant?.let(::MerchantId),
                    requestId = requestId,
                    createdAt = createdAt,
                    originalAmountInfo = originalAmountByRevision[revision],
                )
            }.executeAsList()
    }

    override fun commitOnce(
        request: TransactionAnnotationRequest,
        apply: (TransactionAnnotationAuthority) -> DomainResult<TransactionAnnotation>,
    ): TransactionAnnotationResult {
        val ledger = request.ledgerId.value
        val transactionId = request.transactionId.value
        val originalAmountInfo = request.originalAmountInfo
        if (originalAmountInfo != null && validateOriginalAmountInfo(originalAmountInfo) is OriginalAmountResult.Failure) {
            return TransactionAnnotationResult.Rejected(AnnotationFailureCode.ANNOTATION_ORIGINAL_AMOUNT_INVALID)
        }
        return try {
            database.transactionWithResult {
                database.ledgerQueries.claimTransactionAnnotationCommandRequest(
                    ledger_id = ledger,
                    request_id = request.requestId.value,
                    transaction_id = transactionId,
                    request_snapshot = request.requestSnapshot,
                    input_fingerprint = request.inputFingerprint,
                    expected_annotation_revision = request.expectedAnnotationRevision,
                    expected_current_version_id = request.expectedCurrentVersionId.value,
                    outcome = "ACCEPTED",
                )
                if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) {
                    return@transactionWithResult resolveExisting(request)
                }

                val currentVersionId =
                    database.ledgerQueries
                        .selectCurrentVersionIdForTransaction(ledger, transactionId)
                        .executeAsOneOrNull()
                        ?: abortAnnotation(AnnotationFailureCode.ANNOTATION_CONSTRAINT_VIOLATION)
                val effective =
                    database.ledgerQueries
                        .transactionEffectiveState(ledger, transactionId)
                        .executeAsOneOrNull()
                        ?: abortAnnotation(AnnotationFailureCode.ANNOTATION_CONSTRAINT_VIOLATION)
                val pointer =
                    database.ledgerQueries
                        .selectTransactionAnnotationCurrentRevision(ledger, transactionId)
                        .executeAsOneOrNull()

                if (currentVersionId != request.expectedCurrentVersionId.value) {
                    abortAnnotation(AnnotationFailureCode.ANNOTATION_CURRENT_VERSION_CONFLICT, conflict = true)
                }
                val currentRevision = pointer ?: NO_ANNOTATION_REVISION
                if (currentRevision != request.expectedAnnotationRevision) {
                    abortAnnotation(AnnotationFailureCode.ANNOTATION_REVISION_CONFLICT, conflict = true)
                }
                if (effective != 1L) {
                    abortAnnotation(AnnotationFailureCode.ANNOTATION_VOIDED_TRANSACTION)
                }

                val (tags, merchants) = loadCatalog(request.ledgerId)
                val authority =
                    TransactionAnnotationAuthority(
                        ledgerId = request.ledgerId,
                        transactionId = request.transactionId,
                        currentAnnotationRevision = currentRevision,
                        currentVersionId = TransactionVersionId(currentVersionId),
                        effective = true,
                        tags = tags,
                        merchants = merchants,
                    )
                val annotation =
                    when (val result = apply(authority)) {
                        is DomainResult.Failure -> abortAnnotation(AnnotationFailureCode.of(result.violation))
                        is DomainResult.Success -> result.value
                    }

                val newRevision = currentRevision + 1L
                database.ledgerQueries.insertTransactionAnnotationRevision(
                    ledger_id = ledger,
                    transaction_id = transactionId,
                    annotation_revision = newRevision,
                    observed_transaction_version_id = currentVersionId,
                    merchant_id = annotation.merchantId?.value,
                    request_id = request.requestId.value,
                    created_at = request.createdAt.toString(),
                )
                originalAmountInfo?.let { info ->
                    database.insertTransactionAnnotationOriginalAmountRow(ledger, transactionId, newRevision, info)
                }
                annotation.tagIds.forEach { tagId ->
                    database.ledgerQueries.insertTransactionAnnotationTag(ledger, transactionId, newRevision, tagId.value)
                }
                if (pointer == null) {
                    database.ledgerQueries.insertTransactionAnnotationCurrent(ledger, transactionId, newRevision)
                } else {
                    database.ledgerQueries.advanceTransactionAnnotationCurrent(newRevision, ledger, transactionId, currentRevision)
                    // CAS on the current-pointer row must have matched exactly one row; a zero-row
                    // advance would commit a half-written aggregate with an ACCEPTED receipt
                    // (mirrors SqlDelightConfirmedTransactionNoteUpdateCommitPort.kt:64).
                    check(database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() == 1L)
                }

                database.ledgerQueries.updateTransactionAnnotationCommandRequestOutcome(
                    outcome = "ACCEPTED",
                    result_annotation_revision = newRevision,
                    ledger_id = ledger,
                    request_id = request.requestId.value,
                )
                val receipt =
                    TransactionAnnotationReceipt(
                        requestId = request.requestId,
                        outcome = AnnotationReceiptOutcome.ACCEPTED,
                        transactionId = request.transactionId,
                        newAnnotationRevision = newRevision,
                    )
                database.ledgerQueries.insertTransactionAnnotationCommandReceipt(
                    ledger_id = ledger,
                    request_id = receipt.requestId.value,
                    outcome = "ACCEPTED",
                    transaction_id = receipt.transactionId.value,
                    new_annotation_revision = receipt.newAnnotationRevision,
                )
                TransactionAnnotationResult.Accepted(receipt)
            }
        } catch (rejected: AnnotationTypedRollback) {
            rejected.result
        } catch (failure: Exception) {
            // Trigger/unique/FK fallback: the whole command transaction already rolled back, so the
            // identity stays retryable and no terminal row was written.
            TransactionAnnotationResult.Rejected(AnnotationFailureCode.ANNOTATION_CONSTRAINT_VIOLATION)
        }
    }

    private fun resolveExisting(request: TransactionAnnotationRequest): TransactionAnnotationResult {
        val ledger = request.ledgerId.value
        val requestId = request.requestId.value
        val stored =
            database.ledgerQueries
                .selectTransactionAnnotationCommandRequest(ledger, requestId) { transactionId, snapshot, _, _, _, _, _ ->
                    StoredAnnotationRequest(transactionId, snapshot)
                }.executeAsOneOrNull() ?: abortAnnotation(AnnotationFailureCode.ANNOTATION_CONSTRAINT_VIOLATION)
        if (!stored.matches(request)) {
            return TransactionAnnotationResult.Conflict(AnnotationFailureCode.REQUEST_IDENTITY_CONFLICT)
        }
        val receipt =
            database.ledgerQueries
                .selectTransactionAnnotationCommandReceipt(ledger, requestId) { outcome, transactionId, newRevision ->
                    TransactionAnnotationReceipt(
                        requestId = request.requestId,
                        outcome = if (outcome == "ACCEPTED") AnnotationReceiptOutcome.ACCEPTED else AnnotationReceiptOutcome.NO_CHANGE,
                        transactionId = TransactionId(transactionId),
                        newAnnotationRevision = newRevision,
                    )
                }.executeAsOneOrNull() ?: abortAnnotation(AnnotationFailureCode.ANNOTATION_CONSTRAINT_VIOLATION)
        return TransactionAnnotationResult.NoChange(receipt)
    }

    private fun loadCatalog(ledgerId: LedgerId): Pair<List<CatalogItem>, List<CatalogItem>> {
        val authority = catalogReader.load(ledgerId) ?: return emptyList<CatalogItem>() to emptyList()
        return authority.tags to authority.merchants
    }

    companion object {
        /**
         * Android/foreign-key-configured handle variant (mirrors the other product stores): the
         * platform driver already configured foreign keys and its busy timeout.
         */
        internal fun forPlatformConfiguredDatabase(
            database: LedgerDatabase,
        ): SqlDelightTransactionAnnotationStore = SqlDelightTransactionAnnotationStore(database)
    }
}

/**
 * The persisted annotation-request projection used for the structured replay match. The canonical
 * snapshot deterministically encodes exactly these fields, so an equal snapshot plus equal
 * transaction id is the same equivalence as the per-column comparison the 08.B owner must use.
 */
private data class StoredAnnotationRequest(
    val transactionId: String,
    val requestSnapshot: String,
) {
    fun matches(request: TransactionAnnotationRequest): Boolean = transactionId == request.transactionId.value && requestSnapshot == request.requestSnapshot
}

private data class OriginalAmountLookup(
    val info: OriginalAmountInfo?,
)

private data class AnnotationRevisionLookup(
    val observedTransactionVersionId: String,
    val merchant: String,
)

private class AnnotationTypedRollback(
    val result: TransactionAnnotationResult,
) : RuntimeException()

private fun abortAnnotation(
    code: AnnotationFailureCode,
    conflict: Boolean = false,
): Nothing =
    throw AnnotationTypedRollback(
        if (conflict) {
            TransactionAnnotationResult.Conflict(code)
        } else {
            TransactionAnnotationResult.Rejected(code)
        },
    )
