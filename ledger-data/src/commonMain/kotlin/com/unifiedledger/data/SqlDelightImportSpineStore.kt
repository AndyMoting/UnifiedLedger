package com.unifiedledger.data

import app.cash.sqldelight.db.SqlDriver
import com.unifiedledger.application.IMPORT_FUNDING_RULE_WECHAT_SETTLED_MISSING_LEG_ORDINARY
import com.unifiedledger.application.IMPORT_REFUND_INCOME_FUNDING_RULES
import com.unifiedledger.application.IMPORT_REFUND_SETTLED_STATUS_TOKEN
import com.unifiedledger.application.IMPORT_ROUTE_NOT_AUTHORIZED_CANDIDATE_KINDS
import com.unifiedledger.application.ImportCandidateCommitPort
import com.unifiedledger.application.ImportCandidateDecision
import com.unifiedledger.application.ImportCandidateDecisionResult
import com.unifiedledger.application.ImportCandidateDecisionSnapshot
import com.unifiedledger.application.ImportCandidateFormalizationInput
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportCommitIds
import com.unifiedledger.application.ImportCompleteness
import com.unifiedledger.application.ImportConfirmDecisionFields
import com.unifiedledger.application.ImportConfirmationId
import com.unifiedledger.application.ImportContentFingerprint
import com.unifiedledger.application.ImportDuplicateReviewCommitPort
import com.unifiedledger.application.ImportDuplicateReviewReceipt
import com.unifiedledger.application.ImportDuplicateReviewRequest
import com.unifiedledger.application.ImportDuplicateReviewResult
import com.unifiedledger.application.ImportDuplicateStatus
import com.unifiedledger.application.ImportEvidenceId
import com.unifiedledger.application.ImportFormalCommit
import com.unifiedledger.application.ImportIntakeCommitPort
import com.unifiedledger.application.ImportIntakeIds
import com.unifiedledger.application.ImportIntakeResult
import com.unifiedledger.application.ImportIntakeSnapshot
import com.unifiedledger.application.ImportReadableFields
import com.unifiedledger.application.ImportReceipt
import com.unifiedledger.application.ImportRecordKind
import com.unifiedledger.application.ImportRefundRouting
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportResolvedSourceFacts
import com.unifiedledger.application.ImportReturnedId
import com.unifiedledger.application.ImportReturnedIdKind
import com.unifiedledger.application.ImportRouteDecisionShape
import com.unifiedledger.application.ImportRouteKind
import com.unifiedledger.application.ImportSourceId
import com.unifiedledger.application.ImportStatusHistoryId
import com.unifiedledger.application.RecurringBillEvidenceKind
import com.unifiedledger.application.RecurringBillImportMatchOccurrence
import com.unifiedledger.application.RecurringBillMatchCandidateRecord
import com.unifiedledger.application.RecurringBillMatchCandidateState
import com.unifiedledger.application.RecurringBillOccurrenceClaimOutcome
import com.unifiedledger.application.RecurringBillOccurrenceClaimRef
import com.unifiedledger.application.RecurringBillOccurrenceLinkSource
import com.unifiedledger.application.SPINE_NO_CHANGE_REASON_CODE
import com.unifiedledger.application.SpineDiagnostics
import com.unifiedledger.application.buildImportDisplayNote
import com.unifiedledger.application.importRefundRouteGateViolated
import com.unifiedledger.application.importRouteDecisionShape
import com.unifiedledger.application.importRouteDirectionMismatch
import com.unifiedledger.application.importRouteFactsValid
import com.unifiedledger.application.importRouteFundingNotAuthorized
import com.unifiedledger.application.importRouteSettlementProven
import com.unifiedledger.application.matchRecurringBillImport
import com.unifiedledger.application.recurringBillAcceptedImportCandidateIsTrusted
import com.unifiedledger.application.recurringBillImportClaimId
import com.unifiedledger.application.recurringBillImportMatchFacts
import com.unifiedledger.application.recurringBillLinkId
import com.unifiedledger.application.validateImportFormalBindingAgainstCatalog
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.DomainResult
import com.unifiedledger.domain.FormalTransaction
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.RecurringBillOccurrenceKey
import com.unifiedledger.domain.TransactionId
import kotlin.time.Instant

internal enum class ImportSpineFailurePoint {
    INTAKE_AFTER_CANDIDATE,
    CONFIRM_AFTER_PROJECTION_MATERIALIZE,
    CONFIRM_AFTER_PERSIST_FORMAL,
    CONFIRM_AFTER_MIXED_ASSET_LEG,
    CONFIRM_AFTER_MIXED_CREDIT_LEG,
    CONFIRM_AFTER_MIXED_GROUP,
    CONFIRM_AFTER_FORMAL,
    CONFIRM_AFTER_DECISION_SNAPSHOT,
    CONFIRM_AFTER_STATUS_HISTORY,
    CONFIRM_AFTER_CONFIRMATION,
    CONFIRM_AFTER_RECEIPT,
    CONFIRM_AFTER_RECURRING_BILL_CLAIM,
    CONFIRM_AFTER_RECURRING_BILL_SETTLE,
    REVIEW_AFTER_SNAPSHOT,
}

internal fun interface ImportSpineFailureInjector {
    fun failAt(point: ImportSpineFailurePoint)
}

private val NO_IMPORT_SPINE_FAILURE = ImportSpineFailureInjector { }

/**
 * D-372 batch 3: the candidate projection of one intake row. A newly parsed, already-settled
 * WeChat missing-leg transfer under the fixed rule becomes `ordinary_flow`, so the record no
 * longer needs the repair route. Every other row keeps the frozen record-kind mapping; the
 * SOURCE record kind and the exact-duplicate tuple are untouched.
 */
private fun candidateKindFor(snapshot: ImportIntakeSnapshot): String =
    if (snapshot.recordKind == ImportRecordKind.TRANSFER_FLOW_SOURCE_MISSING_LEG &&
        snapshot.completeness == ImportCompleteness.VALID_COMPLETE &&
        snapshot.facts.fundingState == com.unifiedledger.application.ImportFundingState.SETTLED &&
        snapshot.facts.statusToken == "settled" &&
        (snapshot.facts.directionToken == "in" || snapshot.facts.directionToken == "out") &&
        snapshot.facts.fundingRuleId == IMPORT_FUNDING_RULE_WECHAT_SETTLED_MISSING_LEG_ORDINARY
    ) {
        "ordinary_flow"
    } else {
        when (snapshot.recordKind) {
            ImportRecordKind.ORDINARY_FLOW_SOURCE -> "ordinary_flow"
            ImportRecordKind.TRANSFER_FLOW_SOURCE -> "transfer_flow"
            ImportRecordKind.TRANSFER_FLOW_SOURCE_MISSING_LEG -> "transfer_flow_missing_leg"
            ImportRecordKind.CREDIT_EXPENSE_SOURCE -> "credit_expense"
            ImportRecordKind.CREDIT_REPAYMENT_SOURCE -> "credit_repayment"
            ImportRecordKind.MIXED_PAYMENT_SOURCE -> "mixed_payment"
        }
    }

/**
 * D-372 batch 3: the exact-tuple duplicate family. A VALID_COMPLETE+SETTLED row keeps the frozen
 * predicate; a parser-proven generic refund income is VALID_INCOMPLETE by design but carries
 * complete source facts, so it joins the family only through the fixed refund funding rules (and
 * its refund-settled token). Legacy, bank and every other incomplete row stay excluded. Both the
 * demand count and the stored duplicate rows call this one predicate.
 */
private fun isExactDuplicateFamily(snapshot: ImportIntakeSnapshot): Boolean =
    (
        snapshot.completeness == ImportCompleteness.VALID_COMPLETE &&
            snapshot.facts.fundingState == com.unifiedledger.application.ImportFundingState.SETTLED
    ) ||
        (
            snapshot.completeness == ImportCompleteness.VALID_INCOMPLETE &&
                snapshot.facts.fundingState == com.unifiedledger.application.ImportFundingState.SETTLED &&
                snapshot.facts.statusToken == IMPORT_REFUND_SETTLED_STATUS_TOKEN &&
                snapshot.facts.fundingRuleId in IMPORT_REFUND_INCOME_FUNDING_RULES
        )

/**
 * P4-02 shared import spine persistence (spec section 8).
 *
 * - commitIntake: claim-first; same-request replay resolves against the request-bound
 *   source row (hash + facts double equivalence); raw identity idempotency rolls the
 *   whole transaction back (claim included) and writes nothing; non-equivalent same
 *   identity is a hard SPINE_IDENTITY_COLLISION rejection with zero writes.
 * - commitOnce / commitRejectOnce: claim-first; same-request replay resolves against
 *   the persisted decision snapshot (expected content hash compared first, then the
 *   frozen field list); rejections and losing paths roll back the claim and leave zero
 *   residue; only the winning first request invokes the application callback and the
 *   ID sources.
 */
class SqlDelightImportSpineStore private constructor(
    private val database: LedgerDatabase,
    private val failure: ImportSpineFailureInjector,
    private val fingerprint: ImportContentFingerprint,
    // D-372 batch 3 C1: the ONE effective-refund implementation. No injected port and no second
    // capacity result type: credit and linked-refund confirmations consume this same read, so the
    // four-source effective-refund total can never disagree between callers.
    private val effectiveRefunds: SqlDelightEffectiveRefunds = SqlDelightEffectiveRefunds(database),
) : ImportIntakeCommitPort,
    ImportCandidateCommitPort,
    ImportDuplicateReviewCommitPort {
    constructor(database: LedgerDatabase, driver: SqlDriver) :
        this(database, NO_IMPORT_SPINE_FAILURE, ImportContentFingerprint()) {
        configureSqliteConnection(driver)
    }

    // D-372 batch 3 C1: the one refund-relation business preview, shared with the route append
    // gate so the two writers can never disagree on Linked/Unlinked/Blocked.
    private val refundRouting = SqlDelightImportRefundRouting(database, effectiveRefunds)
    private val ordinaryAdmission = SqlDelightImportOrdinaryAdmission(database)

    /**
     * Six-kind success-path projection materialization owner (D-112 UQ-3): every
     * confirmed candidate's evidence gains its READY authority inside the same
     * commitOnce transaction as the formal postings (spec V-7); any non-READY
     * outcome aborts the whole confirmation with zero writes.
     */
    private val evidenceProjections = SqlDelightEvidenceProjectionStore.createShared(database)

    internal constructor(
        database: LedgerDatabase,
        driver: SqlDriver,
        failure: ImportSpineFailureInjector,
    ) : this(database, failure, ImportContentFingerprint()) {
        configureSqliteConnection(driver)
    }

    companion object {
        /**
         * Platform-configured factory (the `forPlatformConfiguredDatabase` precedent of the
         * four manual commit ports): for a database whose connection the platform already
         * configured — the Android `ForeignKeysCallback` path, which intentionally sets no
         * JDBC busy timeout — this factory skips the JDBC-only `configureSqliteConnection`
         * PRAGMA setup and only constructs the store. Internal like its precedents: the
         * platform data-assembly handle (ledger-data androidMain) calls it; app composition
         * roots never see the driver (P7-04.A/B wiring, D-146).
         */
        internal fun forPlatformConfiguredDatabase(
            database: LedgerDatabase,
        ): SqlDelightImportSpineStore = SqlDelightImportSpineStore(database, NO_IMPORT_SPINE_FAILURE, ImportContentFingerprint())
    }

    override fun commitIntake(
        identity: ImportRequestIdentity,
        snapshot: ImportIntakeSnapshot,
        allocateIds: (requiredDuplicateIds: Int) -> ImportIntakeIds,
    ): ImportIntakeResult {
        require(identity.ledgerId == snapshot.identity.ledgerId) {
            "Request identity and snapshot must belong to the same ledger"
        }
        // Computed exactly once at intake from the inbound facts (spec section 6).
        val digest = fingerprint.digest(snapshot.recordKind, snapshot.facts, snapshot.paymentProfile)
        return try {
            rollbackTypedRejection {
                database.transactionWithResult {
                    database.ledgerQueries.claimImportRequest(identity.ledgerId.value, identity.requestId.value, "intake")
                    if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) {
                        return@transactionWithResult resolveIntake(identity, snapshot, digest)
                    }
                    val existing =
                        database.ledgerQueries
                            .selectImportSourceByIdentity(
                                snapshot.identity.ledgerId.value,
                                snapshot.inputRef,
                                snapshot.recordOrdinal.toLong(),
                            ).executeAsOneOrNull()
                    if (existing != null) {
                        if (intakeEquivalent(existing.toStoredFacts(), snapshot, digest)) {
                            // Zero writes: the whole transaction (claim included) rolls back.
                            abortImportSpine(intakeIdentityNoChange(snapshot, existing.source_id))
                        }
                        abortImportSpine(
                            ImportIntakeResult.Rejected(
                                SpineDiagnostics.identityCollision(
                                    snapshot.inputRef,
                                    snapshot.recordOrdinal,
                                ),
                            ),
                        )
                    }
                    // P7-04.B (R-Q09-2, D-146): the duplicate-id demand is the winning claim
                    // transaction's own fact. Every typed early rejection (replay, identity
                    // collision, mixed null-confirmation-time gate on the confirm path) has
                    // already returned above, so this is the first and only allocation call.
                    // VALID_COMPLETE + SETTLED counts the existing sources the same predicate
                    // as selectDuplicateMatches matches (duplicateMatchCountForIntake has no
                    // source_id self-exclusion parameter: it runs before the new row exists);
                    // D-372 adds the parser-proven generic refund family (VALID_INCOMPLETE but
                    // complete facts under its fixed rule); NO_FUNDS always writes exactly one
                    // group; every other branch writes none.
                    val requiredDuplicateIds =
                        if (isExactDuplicateFamily(snapshot)) {
                            database.ledgerQueries
                                .duplicateMatchCountForIntake(
                                    snapshot.identity.ledgerId.value,
                                    snapshot.recordKind.storageValue,
                                    snapshot.recordKind.contractVersion.toLong(),
                                    snapshot.facts.amountMinor,
                                    snapshot.facts.currencyCode,
                                    snapshot.facts.currencyPrecision.toLong(),
                                    snapshot.facts.occurredAt,
                                    snapshot.facts.directionToken,
                                    snapshot.facts.statusToken,
                                    if (snapshot.facts.statusToken == null) 1L else 0L,
                                ).executeAsOne()
                                .toInt()
                        } else if (snapshot.facts.fundingState == com.unifiedledger.application.ImportFundingState.NO_FUNDS) {
                            1
                        } else {
                            0
                        }
                    val ids = allocateIds(requiredDuplicateIds)
                    database.ledgerQueries.insertImportSourceRecord(
                        ledger_id = snapshot.identity.ledgerId.value,
                        source_id = ids.sourceId.value,
                        owner_request_id = identity.requestId.value,
                        input_ref = snapshot.inputRef,
                        record_ordinal = snapshot.recordOrdinal.toLong(),
                        record_kind = snapshot.recordKind.storageValue,
                        content_hash = digest,
                        contract_version = snapshot.recordKind.contractVersion.toLong(),
                        completeness = snapshot.completeness.name.lowercase(),
                        amount_minor = snapshot.facts.amountMinor,
                        currency_code = snapshot.facts.currencyCode,
                        currency_precision = snapshot.facts.currencyPrecision.toLong(),
                        occurred_at = snapshot.facts.occurredAt,
                        direction_token = snapshot.facts.directionToken,
                        status_token = snapshot.facts.statusToken,
                        funding_state = snapshot.facts.fundingState.name,
                        funding_rule_id = snapshot.facts.fundingRuleId,
                        funding_rule_version = snapshot.facts.fundingRuleVersion.toLong(),
                        candidate_generated_at = snapshot.candidateGeneratedAt,
                        // D-376 batch 1: display-only readable texts. They are written beside the
                        // source facts but never into them, so the content hash and dedup are
                        // unchanged; a null carrier writes five NULLs (the legacy shape).
                        counterparty_text = snapshot.readableFields?.counterpartyText,
                        item_text = snapshot.readableFields?.itemText,
                        payment_method_text = snapshot.readableFields?.paymentMethodText,
                        remark_text = snapshot.readableFields?.remarkText,
                        account_link_key = snapshot.readableFields?.accountLinkKey,
                    )
                    database.ledgerQueries.insertImportEvidence(
                        ledger_id = snapshot.identity.ledgerId.value,
                        evidence_id = ids.evidenceId.value,
                        source_id = ids.sourceId.value,
                        evidence_kind = "source_observation",
                        observed_at = snapshot.facts.occurredAt,
                    )
                    database.ledgerQueries.insertImportCandidate(
                        ledger_id = snapshot.identity.ledgerId.value,
                        candidate_id = ids.candidateId.value,
                        source_id = ids.sourceId.value,
                        candidate_kind = candidateKindFor(snapshot),
                        confidence = confidenceFor(snapshot.completeness),
                        // P8-04 D-18: a self-entry candidate rides the request's rule override
                        // (the distinct `self_entry_v1` string); every frozen format keeps the
                        // record kind's storage value. `rule_version` stays 1 (Ledger.sq CHECK).
                        rule = snapshot.candidateRuleOverride ?: snapshot.recordKind.storageValue,
                        rule_version = 1L,
                    )
                    // P4-06 slice 1 (D-107 section 5): a v3 row writes its payment profile in
                    // the same transaction as source/evidence/candidate ("exactly one profile
                    // row per v3 candidate" is owned by this write path + the oracle).
                    val paymentProfile = snapshot.paymentProfile
                    if (paymentProfile != null) {
                        database.ledgerQueries.insertImportCandidatePaymentProfile(
                            ledger_id = snapshot.identity.ledgerId.value,
                            candidate_id = ids.candidateId.value,
                            variant = paymentProfile.variant.storageValue,
                            asset_leg_kind_token = paymentProfile.assetLegKindToken,
                            credit_leg_kind_token = paymentProfile.creditLegKindToken,
                        )
                    }
                    database.ledgerQueries.insertImportCandidateRequirement(
                        ledger_id = snapshot.identity.ledgerId.value,
                        candidate_id = ids.candidateId.value,
                        requirement_index = 0L,
                        requirement = "formal_transaction_creation",
                    )
                    // D-372 batch 3: the same exact-tuple family as the demand count above (see
                    // isExactDuplicateFamily) — the fixed refund rule joins it while staying
                    // VALID_INCOMPLETE, so a re-imported refund row gets its DEFERRED duplicate.
                    if (isExactDuplicateFamily(snapshot)) {
                        val existing =
                            database.ledgerQueries
                                .selectDuplicateMatches(
                                    snapshot.identity.ledgerId.value,
                                    ids.sourceId.value,
                                    snapshot.recordKind.storageValue,
                                    snapshot.recordKind.contractVersion.toLong(),
                                    snapshot.facts.amountMinor,
                                    snapshot.facts.currencyCode,
                                    snapshot.facts.currencyPrecision.toLong(),
                                    snapshot.facts.occurredAt,
                                    snapshot.facts.directionToken,
                                    snapshot.facts.statusToken,
                                    if (snapshot.facts.statusToken == null) 1L else 0L,
                                ).executeAsList()
                        if (ids.duplicateIds.size != existing.size) {
                            abortImportSpine(ImportIntakeResult.Rejected(SpineDiagnostics.referenceIntegrityViolation(ids.candidateId)))
                        }
                        existing.zip(ids.duplicateIds).forEach { (existingSourceId, duplicateIds) ->
                            val projection = com.unifiedledger.application.ImportDuplicateComparisonSnapshot(ids.sourceId, ImportSourceId(existingSourceId), snapshot.recordKind, snapshot.recordKind.contractVersion, snapshot.facts.amountMinor, snapshot.facts.currencyCode, snapshot.facts.currencyPrecision, snapshot.facts.occurredAt, snapshot.facts.directionToken, snapshot.facts.statusToken)
                            val tupleSnapshot =
                                com.unifiedledger.application
                                    .ImportDuplicateComparisonFingerprint()
                                    .canonicalJson(projection)
                            val comparison = "{\"possible_existing_source_id\":\"$existingSourceId\",\"subject_source_id\":\"${ids.sourceId.value}\",\"tuple\":$tupleSnapshot}"
                            val fingerprint =
                                com.unifiedledger.application
                                    .ImportDuplicateComparisonFingerprint()
                                    .digest(projection)
                            database.ledgerQueries.insertDuplicateCandidate(snapshot.identity.ledgerId.value, duplicateIds.candidateId.value, ids.sourceId.value, existingSourceId, "EXACT_BUSINESS_TUPLE", fingerprint, comparison, "source_declared + mechanical_decode + p407_exact_business_tuple_v1", snapshot.candidateGeneratedAt, identity.requestId.value)
                            database.ledgerQueries.insertDuplicateStatus(snapshot.identity.ledgerId.value, duplicateIds.candidateId.value, duplicateIds.statusHistoryId.value, identity.requestId.value)
                        }
                    } else if (snapshot.facts.fundingState == com.unifiedledger.application.ImportFundingState.NO_FUNDS) {
                        if (ids.duplicateIds.size != 1) abortImportSpine(ImportIntakeResult.Rejected(SpineDiagnostics.referenceIntegrityViolation(ids.candidateId)))
                        val duplicateIds = ids.duplicateIds.single()
                        // Same privacy-safe frozen projection as exact-tuple candidates, with a
                        // NULL possible-existing target (D-105 sections 3/4); the fingerprint
                        // stays the deterministic no-funds token keyed by the subject source.
                        val noFundsProjection = com.unifiedledger.application.ImportDuplicateComparisonSnapshot(ids.sourceId, null, snapshot.recordKind, snapshot.recordKind.contractVersion, snapshot.facts.amountMinor, snapshot.facts.currencyCode, snapshot.facts.currencyPrecision, snapshot.facts.occurredAt, snapshot.facts.directionToken, snapshot.facts.statusToken)
                        val noFundsTuple =
                            com.unifiedledger.application
                                .ImportDuplicateComparisonFingerprint()
                                .canonicalJson(noFundsProjection)
                        val noFundsSnapshot = "{\"possible_existing_source_id\":null,\"subject_source_id\":\"${ids.sourceId.value}\",\"tuple\":$noFundsTuple}"
                        database.ledgerQueries.insertDuplicateCandidate(snapshot.identity.ledgerId.value, duplicateIds.candidateId.value, ids.sourceId.value, null, "CLOSED_OR_FAILED_NO_FUNDS", "sha256:no-funds-${ids.sourceId.value}", noFundsSnapshot, "source_declared + mechanical_decode", snapshot.candidateGeneratedAt, identity.requestId.value)
                        database.ledgerQueries.insertDuplicateStatus(snapshot.identity.ledgerId.value, duplicateIds.candidateId.value, duplicateIds.statusHistoryId.value, identity.requestId.value)
                    } else if (ids.duplicateIds.isNotEmpty()) {
                        abortImportSpine(ImportIntakeResult.Rejected(SpineDiagnostics.referenceIntegrityViolation(ids.candidateId)))
                    }
                    val status =
                        if (snapshot.completeness == ImportCompleteness.VALID_COMPLETE &&
                            snapshot.facts.fundingState == com.unifiedledger.application.ImportFundingState.SETTLED
                        ) {
                            "pending_confirmation"
                        } else {
                            "incomplete"
                        }
                    database.ledgerQueries.insertImportStatusHistory(
                        ledger_id = snapshot.identity.ledgerId.value,
                        candidate_id = ids.candidateId.value,
                        sequence = 1L,
                        status_id = ids.statusHistoryId.value,
                        status = status,
                        request_id = identity.requestId.value,
                        operation_class = "creation",
                    )
                    failure.failAt(ImportSpineFailurePoint.INTAKE_AFTER_CANDIDATE)
                    database.ledgerQueries.insertImportReceipt(
                        ledger_id = snapshot.identity.ledgerId.value,
                        request_id = identity.requestId.value,
                        outcome = "accepted",
                        source_id = ids.sourceId.value,
                        evidence_id = ids.evidenceId.value,
                        candidate_id = ids.candidateId.value,
                        confirmation_id = null,
                        transaction_id = null,
                    )
                    ImportIntakeResult.Accepted(
                        receipt =
                            ImportReceipt(
                                requestId = identity.requestId,
                                sourceId = ids.sourceId,
                                evidenceId = ids.evidenceId,
                                candidateId = ids.candidateId,
                                confirmationId = null,
                                transactionId = null,
                            ),
                        returnedIds =
                            listOf(
                                ImportReturnedId(ImportReturnedIdKind.SOURCE, ids.sourceId.value),
                                ImportReturnedId(ImportReturnedIdKind.EVIDENCE, ids.evidenceId.value),
                                ImportReturnedId(ImportReturnedIdKind.CANDIDATE, ids.candidateId.value),
                            ),
                    )
                }
            }
        } catch (unexpected: Exception) {
            // Defensive UNIQUE(ledger_id, input_ref, record_ordinal) race handling: the
            // transaction already rolled back, so any pre-existing source row belongs to
            // a committed winner; re-read and re-judge (spec section 8 intake order).
            if (!isImportIdentityUniqueConstraint(unexpected)) throw unexpected
            val existing =
                database.ledgerQueries
                    .selectImportSourceByIdentity(
                        snapshot.identity.ledgerId.value,
                        snapshot.inputRef,
                        snapshot.recordOrdinal.toLong(),
                    ).executeAsOneOrNull() ?: throw unexpected
            if (intakeEquivalent(existing.toStoredFacts(), snapshot, digest)) {
                intakeIdentityNoChange(snapshot, existing.source_id)
            } else {
                ImportIntakeResult.Rejected(
                    SpineDiagnostics.identityCollision(snapshot.inputRef, snapshot.recordOrdinal),
                )
            }
        }
    }

    private fun isImportIdentityUniqueConstraint(failure: Throwable): Boolean {
        var current: Throwable? = failure
        while (current != null) {
            val message = current.message.orEmpty().lowercase()
            if (
                message.contains("unique constraint failed: import_source_record") &&
                message.contains("input_ref") &&
                message.contains("record_ordinal")
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }

    override fun commitReviewOnce(request: ImportDuplicateReviewRequest): ImportDuplicateReviewResult {
        require(
            request.identity.ledgerId.value
                .isNotEmpty(),
        )
        val fingerprint =
            com.unifiedledger.application
                .ImportDuplicateReviewFingerprint()
                .digest(request)
        return rollbackTypedRejection {
            database.transactionWithResult {
                database.ledgerQueries.claimDuplicateReviewRequest(request.identity.ledgerId.value, request.identity.requestId.value, fingerprint)
                if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) {
                    val prior = database.ledgerQueries.selectDuplicateReviewRequest(request.identity.ledgerId.value, request.identity.requestId.value).executeAsOneOrNull()
                    if (prior?.input_fingerprint != fingerprint) return@transactionWithResult ImportDuplicateReviewResult.Rejected(SpineDiagnostics.requestIdentityConflict(request.identity.requestId))
                    val receipt =
                        database.ledgerQueries.selectDuplicateReviewReceipt(request.identity.ledgerId.value, request.identity.requestId.value).executeAsOneOrNull()
                            ?: return@transactionWithResult ImportDuplicateReviewResult.Rejected(SpineDiagnostics.requestIdentityConflict(request.identity.requestId))
                    return@transactionWithResult ImportDuplicateReviewResult.NoChange(ImportDuplicateReviewReceipt(ImportRequestId(receipt.request_id), com.unifiedledger.application.ImportDuplicateCandidateId(receipt.candidate_id), com.unifiedledger.application.ImportDuplicateReviewId(receipt.review_id), ImportStatusHistoryId(receipt.history_id), ImportDuplicateStatus.valueOf(receipt.outcome)), SPINE_NO_CHANGE_REASON_CODE)
                }
                val candidate =
                    database.ledgerQueries.selectDuplicateCandidate(request.identity.ledgerId.value, request.candidateId.value).executeAsOneOrNull()
                        ?: abortImportSpine(ImportDuplicateReviewResult.Rejected(SpineDiagnostics.candidateNotFound(ImportCandidateId(request.candidateId.value))))
                if (candidate.comparison_fingerprint != request.expectedComparisonFingerprint) abortImportSpine(ImportDuplicateReviewResult.Rejected(SpineDiagnostics.staleFingerprint(ImportCandidateId(request.candidateId.value))))
                // D-105 section 3: CONFIRMED_DUPLICATE requires the rule constraint the
                // candidate carries (a directed possible-existing target). A NULL-target
                // CLOSED_OR_FAILED_NO_FUNDS candidate has none, so that decision is a typed
                // rejection with zero writes (the claim rolls back and stays retryable).
                if (candidate.kind == "CLOSED_OR_FAILED_NO_FUNDS" && request.decision == ImportDuplicateStatus.CONFIRMED_DUPLICATE) {
                    abortImportSpine(ImportDuplicateReviewResult.Rejected(SpineDiagnostics.decisionKindMismatch(ImportCandidateId(request.candidateId.value))))
                }
                val current = database.ledgerQueries.selectDuplicateCurrentStatus(request.identity.ledgerId.value, request.candidateId.value).executeAsOneOrNull()
                if (current != "DEFERRED" || request.decision == ImportDuplicateStatus.DEFERRED) abortImportSpine(ImportDuplicateReviewResult.Rejected(SpineDiagnostics.candidateNotPending(ImportCandidateId(request.candidateId.value))))
                database.ledgerQueries.insertDuplicateReviewSnapshot(request.identity.ledgerId.value, request.identity.requestId.value, request.candidateId.value, request.expectedComparisonFingerprint, request.decision.name, request.reasonToken, request.reviewedAt, request.reviewerReference, request.generatedAt, request.reviewId.value)
                // Failure-injection seam for the review path (same pattern as intake): any
                // throw here rolls back the claim, snapshot, history and receipt together.
                failure.failAt(ImportSpineFailurePoint.REVIEW_AFTER_SNAPSHOT)
                val seq = database.ledgerQueries.selectDuplicateLatestSequence(request.identity.ledgerId.value, request.candidateId.value).executeAsOne() + 1
                database.ledgerQueries.updateDuplicateReviewRequest(request.identity.ledgerId.value, request.identity.requestId.value)
                database.ledgerQueries.insertDuplicateReviewStatus(request.identity.ledgerId.value, request.candidateId.value, seq, request.historyId.value, request.decision.name, request.identity.requestId.value)
                database.ledgerQueries.insertDuplicateReviewReceipt(request.identity.ledgerId.value, request.identity.requestId.value, request.candidateId.value, request.reviewId.value, request.historyId.value, request.decision.name)
                ImportDuplicateReviewResult.Accepted(ImportDuplicateReviewReceipt(request.identity.requestId, request.candidateId, request.reviewId, request.historyId, request.decision))
            }
        }
    }

    override fun commitOnce(
        identity: ImportRequestIdentity,
        snapshot: ImportCandidateDecisionSnapshot,
        allocateIds: () -> ImportCommitIds,
        catalog: com.unifiedledger.domain.LedgerCatalog,
        createFormalTransaction: (input: ImportCandidateFormalizationInput, ids: ImportCommitIds) -> DomainResult<ImportFormalCommit>,
    ): ImportCandidateDecisionResult =
        try {
            commitClaimedImport(identity, snapshot, allocateIds, catalog, createFormalTransaction)
        } catch (_: SettledRecurringBillImportReviewRequired) {
            // The append-only confirm request was rolled back. A separate short transaction
            // revalidates source/route and persists only review hints, not a formal receipt or claim.
            persistSettledImportReviews(identity, snapshot, catalog)
        }

    private fun commitClaimedImport(
        identity: ImportRequestIdentity,
        snapshot: ImportCandidateDecisionSnapshot,
        allocateIds: () -> ImportCommitIds,
        catalog: com.unifiedledger.domain.LedgerCatalog,
        createFormalTransaction: (input: ImportCandidateFormalizationInput, ids: ImportCommitIds) -> DomainResult<ImportFormalCommit>,
    ): ImportCandidateDecisionResult =
        rollbackTypedRejection {
            database.transactionWithResult {
                database.ledgerQueries.claimImportRequest(identity.ledgerId.value, identity.requestId.value, "confirm_candidate")
                if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) {
                    return@transactionWithResult resolveConfirm(identity, snapshot)
                }
                val routeContext = validateImportConfirmRoute(identity, snapshot, catalog)
                val prepared =
                    validateImportConfirmFactsAndBuildInput(
                        identity = identity,
                        snapshot = snapshot,
                        catalog = catalog,
                        routeContext = routeContext,
                    )
                // B14 F01: recurring candidates/claims are decided from the same resolved
                // facts and stored trusted rows inside this confirm transaction, before the
                // injected claim failure point and before any formal ID allocation/factory
                // callback. Any later failure rolls these rows back with the receipt.
                val recurring = prepareImportRecurringBillLink(identity, snapshot, prepared, catalog)
                failure.failAt(ImportSpineFailurePoint.CONFIRM_AFTER_RECURRING_BILL_CLAIM)
                completeImportConfirm(
                    identity = identity,
                    snapshot = snapshot,
                    prepared = prepared,
                    recurring = recurring,
                    allocateIds = allocateIds,
                    catalog = catalog,
                    createFormalTransaction = createFormalTransaction,
                )
            }
        }

    private fun persistSettledImportReviews(
        identity: ImportRequestIdentity,
        snapshot: ImportCandidateDecisionSnapshot,
        catalog: com.unifiedledger.domain.LedgerCatalog,
    ): ImportCandidateDecisionResult =
        rollbackTypedRejection {
            database.transactionWithResult {
                val route = validateImportConfirmRoute(identity, snapshot, catalog)
                val prepared = validateImportConfirmFactsAndBuildInput(identity, snapshot, catalog, route)
                val facts = recurringImportFacts(identity, snapshot, prepared)
                if (facts != null) {
                    val store = SqlDelightRecurringBillStore(database)
                    val reviews =
                        settledRecurringBillImportReviews(
                            database,
                            store,
                            facts,
                            catalog,
                            snapshot.explicitConfirmedAt ?: prepared.resolved.occurredAt,
                        )
                    for (review in reviews) {
                        val prior = store.loadMatchCandidate(identity.ledgerId, review.candidateId)
                        if (prior == null) {
                            store.insertMatchCandidate(review)
                        } else if (prior.state == RecurringBillMatchCandidateState.STALE) {
                            check(
                                store.updateMatchCandidateState(
                                    ledgerId = identity.ledgerId,
                                    candidateId = review.candidateId,
                                    state = RecurringBillMatchCandidateState.PENDING,
                                    decidedAt = review.createdAt,
                                    transactionId = review.transactionId,
                                ),
                            ) { "Settled import review disappeared during recheck" }
                        }
                    }
                }
                ImportCandidateDecisionResult.Rejected(SpineDiagnostics.recurringBillSettledImportReviewRequired(snapshot.candidateId))
            }
        }

    private fun recurringImportFacts(
        identity: ImportRequestIdentity,
        snapshot: ImportCandidateDecisionSnapshot,
        prepared: PreparedImportConfirm,
    ) = recurringBillImportMatchFacts(
        ledgerId = identity.ledgerId,
        importSourceId = prepared.sourceId,
        importCandidateId = snapshot.candidateId.value,
        resolved = prepared.resolved,
        decisionFields = prepared.decisionFields,
        routeKind = prepared.routeKind,
        candidateKind = prepared.candidateKind,
    )

    private fun prepareImportRecurringBillLink(
        identity: ImportRequestIdentity,
        snapshot: ImportCandidateDecisionSnapshot,
        prepared: PreparedImportConfirm,
        catalog: com.unifiedledger.domain.LedgerCatalog,
    ): ImportRecurringPreparation {
        val facts = recurringImportFacts(identity, snapshot, prepared) ?: return ImportRecurringPreparation.None
        val recurringBillStore = SqlDelightRecurringBillStore(database)
        val settledReviews =
            settledRecurringBillImportReviews(
                database,
                recurringBillStore,
                facts,
                catalog,
                snapshot.explicitConfirmedAt ?: prepared.resolved.occurredAt,
            )
        if (settledReviews.isNotEmpty()) throw SettledRecurringBillImportReviewRequired()
        val plans = recurringBillStore.loadImportMatchPlans(identity.ledgerId)
        val occurrences =
            recurringBillStore.loadOccurrencesForLedger(identity.ledgerId).map { occurrence ->
                RecurringBillImportMatchOccurrence(
                    ledgerId = occurrence.ledgerId,
                    planId = occurrence.planId,
                    occurrenceKey = occurrence.key.value,
                    scheduledDate = occurrence.scheduledDate,
                    stage = occurrence.stage,
                    pinnedCadence = occurrence.pinnedCadence,
                )
            }
        val accepted =
            recurringBillStore.loadAcceptedMatchCandidateForImport(identity.ledgerId, snapshot.candidateId.value)
        if (accepted != null) {
            // A pre-accepted candidate is untrusted until recomputed against stored plan,
            // occurrence, resolved facts and canonical evidence token. Any disagreement is a
            // typed conflict and must leave zero candidate/claim/formal residue.
            val occurrence =
                recurringBillStore.loadOccurrenceByKeyValue(accepted.ledgerId, accepted.planId, accepted.occurrenceKey)
            val matchOccurrence =
                occurrence?.let { record ->
                    RecurringBillImportMatchOccurrence(
                        ledgerId = record.ledgerId,
                        planId = record.planId,
                        occurrenceKey = record.key.value,
                        scheduledDate = record.scheduledDate,
                        stage = record.stage,
                        pinnedCadence = record.pinnedCadence,
                    )
                }
            if (occurrence == null ||
                matchOccurrence == null ||
                !recurringBillAcceptedImportCandidateIsTrusted(accepted, facts, plans, matchOccurrence, occurrences)
            ) {
                abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.recurringBillClaimConflict(snapshot.candidateId),
                    ),
                )
            }
            val claimId = recurringBillImportClaimId(identity.requestId)
            val claimedAt = snapshot.explicitConfirmedAt ?: occurrence.createdAt.toString()
            val outcome =
                recurringBillStore.claimRecurringBillOccurrenceAt(
                    ledgerId = identity.ledgerId,
                    planId = accepted.planId,
                    occurrenceKey = occurrence.key,
                    claimantKind = com.unifiedledger.application.RecurringBillOccurrenceClaimantKind.IMPORT,
                    requestId = identity.requestId.value,
                    claimId = claimId,
                    claimedAt = claimedAt,
                    autoPostGuard = null,
                )
            if (outcome !is RecurringBillOccurrenceClaimOutcome.Claimed) {
                abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.recurringBillClaimConflict(snapshot.candidateId),
                    ),
                )
            }
            return ImportRecurringPreparation.Prepared(
                claim =
                    PendingImportRecurringClaim(
                        claimRef =
                            RecurringBillOccurrenceClaimRef(
                                planId = accepted.planId,
                                occurrenceKey = occurrence.key,
                                claimantKind = com.unifiedledger.application.RecurringBillOccurrenceClaimantKind.IMPORT,
                                claimId = claimId,
                                matchCandidateId = accepted.candidateId,
                            ),
                        settledAt = claimedAt,
                    ),
            )
        }
        val decision = matchRecurringBillImport(facts, plans, occurrences)
        val uniqueStrong = decision.uniqueStrongMatch
        if (uniqueStrong != null) {
            val occurrence =
                occurrences.firstOrNull { occurrence ->
                    occurrence.ledgerId == identity.ledgerId &&
                        occurrence.planId == uniqueStrong.planId &&
                        occurrence.occurrenceKey == uniqueStrong.occurrenceKey
                } ?: abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.recurringBillClaimConflict(snapshot.candidateId),
                    ),
                )
            val occurrenceKey =
                RecurringBillOccurrenceKey.parse(uniqueStrong.occurrenceKey)
                    ?: abortImportSpine(
                        ImportCandidateDecisionResult.Rejected(
                            SpineDiagnostics.recurringBillClaimConflict(snapshot.candidateId),
                        ),
                    )
            val existingAccepted =
                recurringBillStore
                    .loadMatchCandidatesForOccurrence(identity.ledgerId, uniqueStrong.planId, occurrenceKey)
                    .any { candidate -> candidate.state == RecurringBillMatchCandidateState.ACCEPTED }
            if (existingAccepted) {
                abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.recurringBillClaimConflict(snapshot.candidateId),
                    ),
                )
            }
            val confirmedAt = snapshot.explicitConfirmedAt ?: prepared.resolved.occurredAt
            recurringBillStore.insertMatchCandidate(
                RecurringBillMatchCandidateRecord(
                    ledgerId = identity.ledgerId,
                    candidateId = uniqueStrong.candidateId,
                    planId = uniqueStrong.planId,
                    occurrenceKey = occurrence.occurrenceKey,
                    transactionId = null,
                    importCandidateId = snapshot.candidateId.value,
                    evidenceKind = RecurringBillEvidenceKind.DATE_AMOUNT,
                    state = RecurringBillMatchCandidateState.ACCEPTED,
                    evidenceRef = uniqueStrong.evidenceRef,
                    createdAt = Instant.parse(confirmedAt),
                    decidedAt = Instant.parse(confirmedAt),
                ),
            )
            val claimId = recurringBillImportClaimId(identity.requestId)
            val outcome =
                recurringBillStore.claimRecurringBillOccurrenceAt(
                    ledgerId = identity.ledgerId,
                    planId = uniqueStrong.planId,
                    occurrenceKey = occurrenceKey,
                    claimantKind = com.unifiedledger.application.RecurringBillOccurrenceClaimantKind.IMPORT,
                    requestId = identity.requestId.value,
                    claimId = claimId,
                    claimedAt = confirmedAt,
                    autoPostGuard = null,
                )
            if (outcome !is RecurringBillOccurrenceClaimOutcome.Claimed) {
                abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.recurringBillClaimConflict(snapshot.candidateId),
                    ),
                )
            }
            return ImportRecurringPreparation.Prepared(
                claim =
                    PendingImportRecurringClaim(
                        claimRef =
                            RecurringBillOccurrenceClaimRef(
                                planId = uniqueStrong.planId,
                                occurrenceKey = occurrenceKey,
                                claimantKind = com.unifiedledger.application.RecurringBillOccurrenceClaimantKind.IMPORT,
                                claimId = claimId,
                                matchCandidateId = uniqueStrong.candidateId,
                            ),
                        settledAt = confirmedAt,
                    ),
            )
        }
        val pendingMatches = decision.pendingReviewMatches
        if (pendingMatches.isEmpty()) return ImportRecurringPreparation.None
        val confirmedAt = snapshot.explicitConfirmedAt ?: prepared.resolved.occurredAt
        val pendingCandidateIds = mutableListOf<String>()
        for (match in pendingMatches) {
            recurringBillStore.insertMatchCandidate(
                RecurringBillMatchCandidateRecord(
                    ledgerId = identity.ledgerId,
                    candidateId = match.candidateId,
                    planId = match.planId,
                    occurrenceKey = match.occurrenceKey,
                    transactionId = null,
                    importCandidateId = snapshot.candidateId.value,
                    evidenceKind = match.evidenceKind,
                    state = RecurringBillMatchCandidateState.PENDING,
                    evidenceRef = match.evidenceRef,
                    createdAt = Instant.parse(confirmedAt),
                    decidedAt = null,
                ),
            )
            pendingCandidateIds += match.candidateId
        }
        return ImportRecurringPreparation.Prepared(pendingMatchCandidateIds = pendingCandidateIds)
    }

    private fun validateImportConfirmRoute(
        identity: ImportRequestIdentity,
        snapshot: ImportCandidateDecisionSnapshot,
        catalog: com.unifiedledger.domain.LedgerCatalog,
    ): ImportConfirmRouteContext {
        if (snapshot.decision != ImportCandidateDecision.CONFIRM || snapshot.confirmDecisionFields == null) {
            abortImportSpine(
                ImportCandidateDecisionResult.Rejected(
                    SpineDiagnostics.referenceIntegrityViolation(snapshot.candidateId),
                ),
            )
        }
        val state =
            database.ledgerQueries
                .selectImportCandidateCurrentStatus(
                    identity.ledgerId.value,
                    snapshot.candidateId.value,
                ).executeAsOneOrNull()
                ?: abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.candidateNotFound(snapshot.candidateId),
                    ),
                )
        // D-372: a stored route revision is the authoritative decision for this candidate,
        // including the legacy `incomplete` state it repairs. Without a route the frozen
        // gates below stay exactly as they were.
        val route =
            database.ledgerQueries
                .selectImportLatestRouteRevision(
                    identity.ledgerId.value,
                    snapshot.candidateId.value,
                ).executeAsOneOrNull()
        when (state.status) {
            "incomplete" ->
                if (route == null) {
                    abortImportSpine(
                        ImportCandidateDecisionResult.Rejected(
                            SpineDiagnostics.candidateIncomplete(snapshot.candidateId),
                        ),
                    )
                }
            "pending_confirmation" -> Unit
            else ->
                abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.candidateNotPending(snapshot.candidateId),
                    ),
                )
        }
        // The caller authorized one specific revision; a newer stored route means it
        // authorized a decision that is no longer current. A route the caller did not name
        // is equally unverifiable, so a null sequence with a route present fails closed
        // instead of skipping the check. The comparison is symmetric: an absent route means
        // the only correct sequence is 0, the legacy single-route shape both the snapshot
        // and the replay equivalence already read a null as, so a caller that names a
        // non-zero sequence without a route cannot be accepted and then conflict against
        // the 0 that was stored.
        val requestedSequence = snapshot.routeSequence ?: 0
        if (requestedSequence != (route?.sequence?.toInt() ?: 0)) {
            abortImportSpine(
                ImportCandidateDecisionResult.Rejected(
                    SpineDiagnostics.routeSequenceStale(snapshot.candidateId),
                ),
            )
        }
        // Kind gate: check candidate_kind against decision fields
        val candidateKind = state.candidate_kind
        val decisionFields = snapshot.confirmDecisionFields!!
        // With a route the candidate kind no longer decides the shape: the route does, and
        // the request must carry exactly that shape.
        if (route != null) {
            val routeKind = ImportRouteKind.fromStorage(route.route_kind)
            val shape =
                routeKind?.let {
                    importRouteDecisionShape(
                        it,
                        route.category_id,
                        route.funding_account_id,
                        route.from_account_id,
                        route.to_account_id,
                        route.original_transaction_id,
                    )
                } ?: abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.routeNotAuthorized(snapshot.candidateId),
                    ),
                )
            val matchesRoute =
                when (shape) {
                    is ImportRouteDecisionShape.Ordinary ->
                        decisionFields is ImportConfirmDecisionFields.OrdinaryFlow &&
                            decisionFields.categoryId.value == shape.categoryId.value &&
                            decisionFields.fundingAccountId.value == shape.fundingAccountId.value
                    is ImportRouteDecisionShape.Transfer ->
                        decisionFields is ImportConfirmDecisionFields.TransferFlow &&
                            decisionFields.fromAccountId.value == shape.fromAccountId.value &&
                            decisionFields.toAccountId.value == shape.toAccountId.value
                    // D-372 batch 3 C1: the caller carries the destination account; the
                    // inherited category is verified against the derived original later.
                    is ImportRouteDecisionShape.Refund ->
                        decisionFields is ImportConfirmDecisionFields.OrdinaryFlow &&
                            decisionFields.fundingAccountId.value == shape.destinationAccountId.value
                }
            if (!matchesRoute) {
                abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.decisionKindMismatch(snapshot.candidateId),
                    ),
                )
            }
        }
        // P4-06 slice 1 (D-107 section 3.3): the credit kinds gate on candidate kind
        // + profile variant. The slice-1 mixed_payment structural defense is lifted
        // by D-108 and replaced by the positive gate in the kind when below.
        if (route == null && candidateKind == "credit_expense") {
            val profile =
                database.ledgerQueries
                    .selectImportCandidatePaymentProfile(
                        identity.ledgerId.value,
                        snapshot.candidateId.value,
                    ).executeAsOneOrNull()
            val fieldsMatch =
                when (profile?.variant) {
                    "credit_expense_direct" -> decisionFields is ImportConfirmDecisionFields.CreditExpenseFlow
                    "credit_expense_refund" -> decisionFields is ImportConfirmDecisionFields.CreditExpenseRefundFlow
                    else -> false
                }
            if (!fieldsMatch) {
                abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.decisionKindMismatch(snapshot.candidateId),
                    ),
                )
            }
        }
        when {
            route == null && candidateKind == "transfer_flow_missing_leg" ->
                abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.transferNotConfirmable(snapshot.candidateId),
                    ),
                )
            route == null && candidateKind == "ordinary_flow" && decisionFields !is ImportConfirmDecisionFields.OrdinaryFlow ->
                abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.decisionKindMismatch(snapshot.candidateId),
                    ),
                )
            route == null && candidateKind == "transfer_flow" && decisionFields !is ImportConfirmDecisionFields.TransferFlow ->
                abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.decisionKindMismatch(snapshot.candidateId),
                    ),
                )
            route == null && candidateKind == "credit_repayment" && decisionFields !is ImportConfirmDecisionFields.CreditRepaymentFlow ->
                abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.decisionKindMismatch(snapshot.candidateId),
                    ),
                )
            route == null && candidateKind == "mixed_payment" && decisionFields !is ImportConfirmDecisionFields.MixedPaymentFlow ->
                abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.decisionKindMismatch(snapshot.candidateId),
                    ),
                )
        }
        val source =
            database.ledgerQueries
                .selectImportSourceForCandidate(
                    identity.ledgerId.value,
                    snapshot.candidateId.value,
                ).executeAsOneOrNull()
                ?: abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.referenceIntegrityViolation(snapshot.candidateId),
                    ),
                )
        // D-372 batch 2c: the credit and mixed funding shapes (and a no-funds source) are not
        // expressible by a route, so no stored revision may authorize them — including a
        // seeded revision that never passed the append gate. Refused before any id is
        // allocated, so the attempt has zero formal effect and zero formal IDs.
        if (route != null &&
            (
                candidateKind in IMPORT_ROUTE_NOT_AUTHORIZED_CANDIDATE_KINDS ||
                    importRouteFundingNotAuthorized(source.funding_state)
            )
        ) {
            abortImportSpine(
                ImportCandidateDecisionResult.Rejected(
                    SpineDiagnostics.routeNotAuthorized(snapshot.candidateId),
                ),
            )
        }
        if (snapshot.expectedContentHash != source.content_hash) {
            abortImportSpine(
                ImportCandidateDecisionResult.Rejected(
                    SpineDiagnostics.staleFingerprint(snapshot.candidateId),
                ),
            )
        }
        // D-372 batch 3 bidirectional refund gate, repeated on the confirm path (a seeded
        // revision never passed the append gate). Only a parser-proven generic refund
        // income source may use a refund route, and only via its own fixed funding-rule
        // provenance; the credit-refund variant and a legacy raw `refund_settled` row are
        // never unlocked by the token alone.
        if (importRefundRouteGateViolated(
                route?.route_kind?.let { ImportRouteKind.fromStorage(it) },
                candidateKind,
                source.status_token,
                source.funding_rule_id,
            )
        ) {
            abortImportSpine(
                ImportCandidateDecisionResult.Rejected(
                    SpineDiagnostics.routeNotAuthorized(snapshot.candidateId),
                ),
            )
        }
        // D-372 item 2: the ledger effect follows the row's actual direction. The store's
        // append gate already refuses a contradicting kind, but a route row can also be
        // seeded without passing through it, so the confirm gate repeats the comparison;
        // a kind that asserts nothing (a transfer) and the null token are handled by the
        // predicate itself.
        if (importRouteDirectionMismatch(route?.route_kind?.let { ImportRouteKind.fromStorage(it) }, source.direction_token)) {
            abortImportSpine(
                ImportCandidateDecisionResult.Rejected(
                    SpineDiagnostics.routeDirectionMismatch(snapshot.candidateId),
                ),
            )
        }
        // P4-07 is a narrow formalization gate: only the subject source's latest
        // CONFIRMED_DUPLICATE review blocks confirmation. No formal IDs or factory
        // callback may be consumed on this path.
        if (database.ledgerQueries
                .hasConfirmedDuplicateForSource(
                    identity.ledgerId.value,
                    source.source_id,
                ).executeAsOne()
        ) {
            abortImportSpine(
                ImportCandidateDecisionResult.Rejected(
                    SpineDiagnostics.duplicateNotConfirmable(snapshot.candidateId),
                ),
            )
        }
        val evidenceForProjection =
            database.ledgerQueries
                .selectImportEvidenceForSource(
                    identity.ledgerId.value,
                    source.source_id,
                ).executeAsOneOrNull()
        if (evidenceForProjection == null) {
            abortImportSpine(
                ImportCandidateDecisionResult.Rejected(
                    SpineDiagnostics.referenceIntegrityViolation(snapshot.candidateId),
                ),
            )
        }
        val projectionEvidenceId = evidenceForProjection
        // P8-01a spec section 2.7 double-booking guard (D-308 item 4): an evidence already
        // used to reconcile an existing posting must never also create a formal transaction,
        // so the confirmation is refused in the same precondition chain as the duplicate
        // gate — before any id is allocated, before the factory runs, and before any
        // candidate status row is appended. The claim rolls back with it.
        if (database.ledgerQueries
                .selectP408ActiveLinksForEvidence(
                    identity.ledgerId.value,
                    projectionEvidenceId,
                ).executeAsList()
                .isNotEmpty()
        ) {
            abortImportSpine(
                ImportCandidateDecisionResult.Rejected(
                    SpineDiagnostics.evidenceAlreadyReconciled(snapshot.candidateId),
                ),
            )
        }
        // P4-06 slice 2 (D-108 section 4.2): leg amounts are decision data; a null
        // leg is insufficient decision data (not a candidate state) — reject with
        // zero writes, the claim rolls back and stays retryable.
        val mixedFields = decisionFields as? ImportConfirmDecisionFields.MixedPaymentFlow
        if (mixedFields != null &&
            (mixedFields.assetLegMinor == null || mixedFields.creditLegMinor == null)
        ) {
            abortImportSpine(
                ImportCandidateDecisionResult.Rejected(
                    SpineDiagnostics.candidateIncomplete(snapshot.candidateId),
                ),
            )
        }
        // A mixed group has a required provenance timestamp. Reject incomplete
        // decision data before allocating IDs or invoking the formal factory; the
        // claim therefore rolls back and the candidate remains retryable.
        val mixedConfirmedAt =
            if (mixedFields != null) {
                snapshot.explicitConfirmedAt ?: abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.candidateIncomplete(snapshot.candidateId),
                    ),
                )
            } else {
                null
            }
        // The schema permits `valid_incomplete` sources with NULL facts; a route can then
        // make such a candidate confirmable without the facts a formal transaction needs.
        // That is insufficient decision data, not a reference fault, so it rejects typed
        // before any id is allocated and outside the factory try/catch. The claim rolls
        // back and the request id stays reusable.
        val amountMinor = source.amount_minor
        val currencyCode = source.currency_code
        val currencyPrecision = source.currency_precision
        val occurredAt = source.occurred_at
        val directionToken = source.direction_token
        if (amountMinor == null ||
            currencyCode == null ||
            currencyPrecision == null ||
            occurredAt == null ||
            directionToken == null
        ) {
            abortImportSpine(
                ImportCandidateDecisionResult.Rejected(
                    SpineDiagnostics.candidateIncomplete(snapshot.candidateId),
                ),
            )
        }
        // D-372 batch 2c: a routed confirmation reuses the append gate's fact rules on
        // the RAW Long precision (a direct INSERT with 4294967298 would otherwise truncate
        // to 2), positive amount, valid currency/time and actual in/out direction. Kept
        // AFTER the legacy missing-facts diagnostic so a NULL-fact seed keeps
        // SPINE_CANDIDATE_INCOMPLETE, and before any ID is allocated.
        if (route != null &&
            !importRouteFactsValid(
                amountMinor = source.amount_minor,
                currencyCode = source.currency_code,
                currencyPrecision = source.currency_precision,
                occurredAt = source.occurred_at,
                directionToken = source.direction_token,
            )
        ) {
            abortImportSpine(
                ImportCandidateDecisionResult.Rejected(
                    SpineDiagnostics.routeShapeInvalid(snapshot.candidateId),
                ),
            )
        }
        // D-372 batch 3: a routed confirmation needs settlement evidence. A generic
        // refund source proves it through its refund route; every other row through a
        // positive provider status token. Kept AFTER the legacy missing-facts diagnostic
        // so a hand-seeded route on a NULL-fact source keeps its existing
        // SPINE_CANDIDATE_INCOMPLETE answer.
        if (route != null &&
            !importRouteSettlementProven(
                route.route_kind?.let { ImportRouteKind.fromStorage(it) },
                candidateKind,
                source.status_token,
                source.funding_rule_id,
            )
        ) {
            abortImportSpine(
                ImportCandidateDecisionResult.Rejected(
                    SpineDiagnostics.routeNotAuthorized(snapshot.candidateId),
                ),
            )
        }
        // D-372 batch 3 C1: BOTH refund routes are re-validated at confirmation through
        // the SAME transaction-bound business preview the append gate used. A linked route
        // must still be Linked on the same original/category (the capacity total, the
        // original's shape and the exact precision are re-derived here); a fallback route
        // must still be Unlinked — if a unique relation appeared or the relation read
        // failed after the append, the fallback is refused instead of formalizing an
        // unproven income. Everything runs before any ID allocation, so a rejection has
        // zero formal effect and the claim rolls back.
        val routeKind = route?.route_kind?.let { ImportRouteKind.fromStorage(it) }
        var authorizedOriginal: com.unifiedledger.domain.TransactionId? = null
        if (routeKind == ImportRouteKind.REFUND_RECEIPT || routeKind == ImportRouteKind.REFUND_FALLBACK_INCOME) {
            val preview = refundRouting.readForCandidate(identity.ledgerId, snapshot.candidateId)
            when (routeKind) {
                ImportRouteKind.REFUND_RECEIPT -> {
                    val linked = preview as? ImportRefundRouting.Linked
                    val ordinaryFields = decisionFields as? ImportConfirmDecisionFields.OrdinaryFlow
                    if (linked == null ||
                        route?.original_transaction_id != linked.originalTransactionId ||
                        ordinaryFields == null ||
                        ordinaryFields.categoryId.value != linked.categoryId
                    ) {
                        abortImportSpine(
                            ImportCandidateDecisionResult.Rejected(
                                SpineDiagnostics.routeNotAuthorized(snapshot.candidateId),
                            ),
                        )
                    }
                    val destination = ordinaryFields.fundingAccountId
                    val expectedCurrency =
                        refundRouting.linkedRefundDestinationCurrency(identity.ledgerId, linked.originalTransactionId, destination.value)
                    val refundAccount = catalog.accounts.firstOrNull { it.ledgerId == identity.ledgerId && it.id == destination }
                    if (expectedCurrency == null || refundAccount == null || refundAccount.currency != expectedCurrency || !refundAccount.active) {
                        abortImportSpine(ImportCandidateDecisionResult.Rejected(SpineDiagnostics.routeNotAuthorized(snapshot.candidateId)))
                    }
                    authorizedOriginal = TransactionId(linked.originalTransactionId)
                }
                ImportRouteKind.REFUND_FALLBACK_INCOME ->
                    if (preview !is ImportRefundRouting.Unlinked) {
                        abortImportSpine(
                            ImportCandidateDecisionResult.Rejected(
                                SpineDiagnostics.routeNotAuthorized(snapshot.candidateId),
                            ),
                        )
                    }
                else -> Unit
            }
        }
        return ImportConfirmRouteContext(
            hasRoute = route != null,
            routeSequence = route?.sequence ?: 0L,
            routeKind = routeKind,
            candidateKind = candidateKind,
            decisionFields = decisionFields,
            sourceId = source.source_id,
            sourceContentHash = source.content_hash,
            sourceStatusToken = source.status_token,
            sourceFundingState = source.funding_state,
            sourceFundingRuleId = source.funding_rule_id,
            sourceAmountMinor = source.amount_minor,
            sourceCurrencyCode = source.currency_code,
            sourceCurrencyPrecision = source.currency_precision,
            sourceOccurredAt = source.occurred_at,
            sourceDirectionToken = source.direction_token,
            sourceCounterpartyText = source.counterparty_text,
            sourceItemText = source.item_text,
            sourceRemarkText = source.remark_text,
            mixedFields = mixedFields,
            mixedConfirmedAt = mixedConfirmedAt,
            projectionEvidenceId = projectionEvidenceId,
            authorizedOriginal = authorizedOriginal,
        )
    }

    private fun validateImportConfirmFactsAndBuildInput(
        identity: ImportRequestIdentity,
        snapshot: ImportCandidateDecisionSnapshot,
        catalog: com.unifiedledger.domain.LedgerCatalog,
        routeContext: ImportConfirmRouteContext,
    ): PreparedImportConfirm {
        val amountMinor =
            routeContext.sourceAmountMinor
                ?: abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.candidateIncomplete(snapshot.candidateId),
                    ),
                )
        val currencyCode =
            routeContext.sourceCurrencyCode
                ?: abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.candidateIncomplete(snapshot.candidateId),
                    ),
                )
        val currencyPrecision =
            routeContext.sourceCurrencyPrecision
                ?: abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.candidateIncomplete(snapshot.candidateId),
                    ),
                )
        val occurredAt =
            routeContext.sourceOccurredAt
                ?: abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.candidateIncomplete(snapshot.candidateId),
                    ),
                )
        val directionToken =
            routeContext.sourceDirectionToken
                ?: abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.candidateIncomplete(snapshot.candidateId),
                    ),
                )
        // D-143 / D-372: ordinary import rows (routed or not) and the explicit refund
        // fallback may only use a currently active, owned, real ASSET. This runs after the
        // existing evidence/fact/route/refund diagnostics and before any formal ID or
        // factory callback; the shared decision reads the persisted catalog inside this
        // claim transaction (the injected snapshot is never proof). The admission for an
        // explicit route uses the route error; the no-route ordinary row uses the catalog
        // reference-integrity error.
        val ordinaryAccount = (routeContext.decisionFields as? ImportConfirmDecisionFields.OrdinaryFlow)?.fundingAccountId
        val admissionApplies =
            if (routeContext.routeKind == null) {
                routeContext.candidateKind == "ordinary_flow"
            } else {
                routeContext.routeKind == ImportRouteKind.ORDINARY_EXPENSE ||
                    routeContext.routeKind == ImportRouteKind.ORDINARY_INCOME ||
                    routeContext.routeKind == ImportRouteKind.REFUND_FALLBACK_INCOME
            }
        if (admissionApplies) {
            if (ordinaryAccount == null ||
                ordinaryAdmission.decide(
                    identity.ledgerId,
                    snapshot.candidateId,
                    routeContext.sourceId,
                    routeContext.candidateKind,
                    routeContext.sourceStatusToken,
                    ordinaryAccount.value,
                    fallback = routeContext.routeKind == ImportRouteKind.REFUND_FALLBACK_INCOME,
                ) == SqlDelightImportOrdinaryAdmission.Decision.REJECTED
            ) {
                abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        if (routeContext.routeKind == null) {
                            SpineDiagnostics.referenceIntegrityViolation(snapshot.candidateId)
                        } else {
                            SpineDiagnostics.routeNotAuthorized(snapshot.candidateId)
                        },
                    ),
                )
            }
        }
        // D-372 batch 3 C1: the legacy credit-refund confirmation consumes the SAME
        // effective total as the linked route. The original must be effective and carry
        // exactly one positive expense-account leg on its current version; that leg's
        // amount/currency/precision are the structural cap, and the source amount is
        // normalized exactly to that precision (an exact scale difference is
        // representable). Every failure is typed and leaves zero formal effect.
        val creditRefundFields = routeContext.decisionFields as? ImportConfirmDecisionFields.CreditExpenseRefundFlow
        if (!routeContext.hasRoute && creditRefundFields != null) {
            val originalTransactionId = creditRefundFields.originalTransactionId.value
            val effective =
                database.ledgerQueries
                    .transactionEffectiveState(identity.ledgerId.value, originalTransactionId)
                    .executeAsOneOrNull()
            if (effective != 1L) {
                abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.domainValidationFailed(snapshot.candidateId),
                    ),
                )
            }
            val originalPostings =
                database.ledgerQueries
                    .currentVersionPostingsForTransaction(identity.ledgerId.value, originalTransactionId)
                    .executeAsList()
            val expenseLegs =
                originalPostings.filter { posting ->
                    val amount = posting.amount_minor
                    amount != null &&
                        amount > 0L &&
                        catalog.accounts.any { account ->
                            account.ledgerId == identity.ledgerId &&
                                account.id.value == posting.account_id &&
                                account.kind == com.unifiedledger.domain.AccountKind.EXPENSE
                        }
                }
            val expenseLeg =
                expenseLegs.singleOrNull()
                    ?: abortImportSpine(
                        ImportCandidateDecisionResult.Rejected(
                            SpineDiagnostics.domainValidationFailed(snapshot.candidateId),
                        ),
                    )
            val capCurrency =
                expenseLeg.currency_code
                    ?: abortImportSpine(
                        ImportCandidateDecisionResult.Rejected(
                            SpineDiagnostics.domainValidationFailed(snapshot.candidateId),
                        ),
                    )
            val capPrecision =
                expenseLeg.currency_precision
                    ?: abortImportSpine(
                        ImportCandidateDecisionResult.Rejected(
                            SpineDiagnostics.domainValidationFailed(snapshot.candidateId),
                        ),
                    )
            val capMinor =
                expenseLeg.amount_minor
                    ?: abortImportSpine(
                        ImportCandidateDecisionResult.Rejected(
                            SpineDiagnostics.domainValidationFailed(snapshot.candidateId),
                        ),
                    )
            if (capCurrency != currencyCode || capPrecision !in 0L..18L || currencyPrecision !in 0L..18L) {
                abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.domainValidationFailed(snapshot.candidateId),
                    ),
                )
            }
            val capUnit =
                try {
                    com.unifiedledger.domain.CurrencyUnit(capCurrency, capPrecision.toInt())
                } catch (_: IllegalArgumentException) {
                    abortImportSpine(
                        ImportCandidateDecisionResult.Rejected(
                            SpineDiagnostics.domainValidationFailed(snapshot.candidateId),
                        ),
                    )
                }
            val normalized =
                com.unifiedledger.application.normalizeImportSourceMinorForCapacity(
                    amountMinor,
                    currencyPrecision.toInt(),
                    capUnit,
                ) ?: abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.domainValidationFailed(snapshot.candidateId),
                    ),
                )
            val available =
                when (
                    val capacity =
                        effectiveRefunds.remainingCapacity(
                            identity.ledgerId,
                            com.unifiedledger.domain.TransactionId(originalTransactionId),
                            Money.ofMinor(capMinor, capUnit),
                        )
                ) {
                    is EffectiveRefundCapacityResult.Available -> capacity.remaining.minorUnits
                    is EffectiveRefundCapacityResult.Exceeded ->
                        abortImportSpine(
                            ImportCandidateDecisionResult.Rejected(
                                SpineDiagnostics.domainValidationFailed(snapshot.candidateId),
                            ),
                        )
                    is EffectiveRefundCapacityResult.Rejected ->
                        abortImportSpine(
                            ImportCandidateDecisionResult.Rejected(
                                SpineDiagnostics.domainValidationFailed(snapshot.candidateId),
                            ),
                        )
                }
            if (normalized <= 0L || normalized > available) {
                abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.domainValidationFailed(snapshot.candidateId),
                    ),
                )
            }
        }
        val resolved =
            ImportResolvedSourceFacts(
                amountMinor = amountMinor,
                currencyCode = currencyCode,
                currencyPrecision = currencyPrecision.toInt(),
                occurredAt = occurredAt,
                directionToken = directionToken,
                statusToken = routeContext.sourceStatusToken,
            )
        val input =
            ImportCandidateFormalizationInput(
                ledgerId = identity.ledgerId,
                resolved = resolved,
                decisionFields = routeContext.decisionFields,
                authorizedOriginalTransactionId = routeContext.authorizedOriginal,
                displayNote =
                    snapshot.displayNote ?: buildImportDisplayNote(
                        ImportReadableFields(
                            counterpartyText = routeContext.sourceCounterpartyText,
                            itemText = routeContext.sourceItemText,
                            remarkText = routeContext.sourceRemarkText,
                        ),
                    ),
            )
        return PreparedImportConfirm(
            resolved = resolved,
            input = input,
            mixedFields = routeContext.mixedFields,
            mixedConfirmedAt = routeContext.mixedConfirmedAt,
            projectionEvidenceId = routeContext.projectionEvidenceId,
            hasRoute = routeContext.hasRoute,
            routeSequence = routeContext.routeSequence,
            decisionFields = routeContext.decisionFields,
            sourceId = routeContext.sourceId,
            routeKind = routeContext.routeKind,
            candidateKind = routeContext.candidateKind,
        )
    }

    private fun completeImportConfirm(
        identity: ImportRequestIdentity,
        snapshot: ImportCandidateDecisionSnapshot,
        prepared: PreparedImportConfirm,
        recurring: ImportRecurringPreparation,
        allocateIds: () -> ImportCommitIds,
        catalog: com.unifiedledger.domain.LedgerCatalog,
        createFormalTransaction: (input: ImportCandidateFormalizationInput, ids: ImportCommitIds) -> DomainResult<ImportFormalCommit>,
    ): ImportCandidateDecisionResult {
        val allocatedIds = allocateIds()
        // Shape gate (spec 4.2 / T-54; D-108 section 4.2): allocated posting IDs
        // must match the kind's frozen count (3 for mixed_payment, 2 otherwise);
        // otherwise reject before the factory runs at all (factory zero-call).
        // A route decides the shape, and both confirmable route shapes are two-posting
        // shapes (ordinary expense/income and account transfer); a count that disagrees
        // means the caller's ID source does not match the shape the route authorized, so
        // the rejection names that shape mismatch rather than a reference fault.
        val expectedPostingCount = if (prepared.mixedFields != null) 3 else 2
        if (allocatedIds.formalIds.postingIds.size != expectedPostingCount) {
            abortImportSpine(
                ImportCandidateDecisionResult.Rejected(
                    if (prepared.hasRoute) {
                        SpineDiagnostics.decisionKindMismatch(snapshot.candidateId)
                    } else {
                        SpineDiagnostics.referenceIntegrityViolation(snapshot.candidateId)
                    },
                ),
            )
        }
        val formalization =
            try {
                createFormalTransaction(prepared.input, allocatedIds)
            } catch (_: RuntimeException) {
                abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.domainValidationFailed(snapshot.candidateId),
                    ),
                )
            }
        val created =
            when (val result = formalization) {
                is DomainResult.Success -> result.value
                is DomainResult.Failure ->
                    abortImportSpine(
                        ImportCandidateDecisionResult.Rejected(
                            SpineDiagnostics.domainValidationFailed(snapshot.candidateId),
                        ),
                    )
            }
        when (val validation = validateImportFormalBindingAgainstCatalog(prepared.input, allocatedIds, created, catalog)) {
            is DomainResult.Success -> Unit
            // Binding failure reuses SPINE_REFERENCE_INTEGRITY_VIOLATION (spec 4.2):
            // the returned graph is not bound to the same immutable input/allocated IDs.
            is DomainResult.Failure ->
                abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.referenceIntegrityViolation(snapshot.candidateId),
                    ),
                )
        }
        materializeEvidenceProjectionWithinConfirm(
            identity = identity,
            evidenceId = prepared.projectionEvidenceId,
            resolved = prepared.resolved,
            decisionFields = prepared.decisionFields,
            postings = created.transaction.currentPostings(),
            candidateId = snapshot.candidateId,
            materializedAt = snapshot.explicitConfirmedAt ?: prepared.resolved.occurredAt,
        )
        failure.failAt(ImportSpineFailurePoint.CONFIRM_AFTER_PROJECTION_MATERIALIZE)
        persistFormal(created.transaction)
        failure.failAt(ImportSpineFailurePoint.CONFIRM_AFTER_PERSIST_FORMAL)
        // P4-06 slice 2 (D-108 section 4.3): legs first, then the head row — the
        // head INSERT fires the completeness trigger; group_id derives from the
        // transaction id (no new id source, no Clock, no randomness).
        if (prepared.mixedFields != null) {
            // The source row remains raw, but the formal expense posting is already
            // expressed in the target account precision. Persist that normalized
            // total alongside legs, which are frozen as target minor units by D-108.
            val normalizedTotalMinor =
                created.transaction.postingSets
                    .singleOrNull()
                    ?.postings
                    ?.firstOrNull()
                    ?.amount
                    ?.minorUnits
                    ?: abortImportSpine(
                        ImportCandidateDecisionResult.Rejected(
                            SpineDiagnostics.referenceIntegrityViolation(snapshot.candidateId),
                        ),
                    )
            val groupId = "group-" + created.transaction.transaction.id.value
            database.ledgerQueries.insertMixedPaymentGroupLeg(
                ledger_id = identity.ledgerId.value,
                group_id = groupId,
                leg_index = 1L,
                leg_class = "asset",
                account_id = prepared.mixedFields.assetAccountId.value,
                amount_minor = prepared.mixedFields.assetLegMinor!!,
            )
            failure.failAt(ImportSpineFailurePoint.CONFIRM_AFTER_MIXED_ASSET_LEG)
            database.ledgerQueries.insertMixedPaymentGroupLeg(
                ledger_id = identity.ledgerId.value,
                group_id = groupId,
                leg_index = 2L,
                leg_class = "liability",
                account_id = prepared.mixedFields.creditLiabilityAccountId.value,
                amount_minor = prepared.mixedFields.creditLegMinor!!,
            )
            failure.failAt(ImportSpineFailurePoint.CONFIRM_AFTER_MIXED_CREDIT_LEG)
            database.ledgerQueries.insertMixedPaymentGroup(
                ledger_id = identity.ledgerId.value,
                group_id = groupId,
                candidate_id = snapshot.candidateId.value,
                transaction_id = created.transaction.transaction.id.value,
                request_id = identity.requestId.value,
                total_minor = normalizedTotalMinor,
                generated_at =
                    prepared.mixedConfirmedAt ?: abortImportSpine(
                        ImportCandidateDecisionResult.Rejected(
                            SpineDiagnostics.candidateIncomplete(snapshot.candidateId),
                        ),
                    ),
            )
            failure.failAt(ImportSpineFailurePoint.CONFIRM_AFTER_MIXED_GROUP)
        }
        failure.failAt(ImportSpineFailurePoint.CONFIRM_AFTER_FORMAL)
        val categoryId: String? =
            when (prepared.decisionFields) {
                is ImportConfirmDecisionFields.OrdinaryFlow -> prepared.decisionFields.categoryId.value
                is ImportConfirmDecisionFields.CreditExpenseFlow -> prepared.decisionFields.categoryId.value
                is ImportConfirmDecisionFields.CreditExpenseRefundFlow -> prepared.decisionFields.categoryId.value
                is ImportConfirmDecisionFields.MixedPaymentFlow -> prepared.decisionFields.categoryId.value
                else -> null
            }
        val fundingAccountId: String? = (prepared.decisionFields as? ImportConfirmDecisionFields.OrdinaryFlow)?.fundingAccountId?.value
        val fromAccountId: String? = (prepared.decisionFields as? ImportConfirmDecisionFields.TransferFlow)?.fromAccountId?.value
        val toAccountId: String? = (prepared.decisionFields as? ImportConfirmDecisionFields.TransferFlow)?.toAccountId?.value
        // P4-06 slice 1 (D-107 section 3.3): the three credit decision shapes.
        // The credit-liability account is shared by all three; the refund variant
        // additionally snapshots the original transaction id (FK-enforced).
        // P4-06 slice 2 (D-108 section 4.3): the mixed shape joins both whens and
        // snapshots its two leg amounts (non-null: the leg gate ran first).
        val creditLiabilityAccountId: String? =
            when (prepared.decisionFields) {
                is ImportConfirmDecisionFields.CreditExpenseFlow -> prepared.decisionFields.creditLiabilityAccountId.value
                is ImportConfirmDecisionFields.CreditExpenseRefundFlow -> prepared.decisionFields.creditLiabilityAccountId.value
                is ImportConfirmDecisionFields.CreditRepaymentFlow -> prepared.decisionFields.creditLiabilityAccountId.value
                is ImportConfirmDecisionFields.MixedPaymentFlow -> prepared.decisionFields.creditLiabilityAccountId.value
                else -> null
            }
        val creditAssetAccountId: String? =
            (prepared.decisionFields as? ImportConfirmDecisionFields.CreditRepaymentFlow)?.assetAccountId?.value
                ?: (prepared.decisionFields as? ImportConfirmDecisionFields.MixedPaymentFlow)?.assetAccountId?.value
        val originalTransactionId: String? =
            (prepared.decisionFields as? ImportConfirmDecisionFields.CreditExpenseRefundFlow)?.originalTransactionId?.value
        val assetLegMinor: Long? = (prepared.decisionFields as? ImportConfirmDecisionFields.MixedPaymentFlow)?.assetLegMinor
        val creditLegMinor: Long? = (prepared.decisionFields as? ImportConfirmDecisionFields.MixedPaymentFlow)?.creditLegMinor
        database.ledgerQueries.insertImportDecisionSnapshot(
            ledger_id = identity.ledgerId.value,
            request_id = identity.requestId.value,
            decision = "confirm",
            candidate_id = snapshot.candidateId.value,
            expected_content_hash = snapshot.expectedContentHash,
            category_id = categoryId,
            funding_account_id = fundingAccountId,
            from_account_id = fromAccountId,
            to_account_id = toAccountId,
            credit_liability_account_id = creditLiabilityAccountId,
            asset_account_id = creditAssetAccountId,
            original_transaction_id = originalTransactionId,
            asset_leg_minor = assetLegMinor,
            credit_leg_minor = creditLegMinor,
            explicit_confirmed_at = snapshot.explicitConfirmedAt,
            // D-372: the authorizing revision, so a replay can tell which route decision
            // this confirmation came from. 0 keeps the legacy single-route shape, which is
            // exactly the no-route path (and a confirmation is only reachable with a route
            // for the legacy `incomplete` state).
            route_sequence = prepared.routeSequence,
        )
        failure.failAt(ImportSpineFailurePoint.CONFIRM_AFTER_DECISION_SNAPSHOT)
        val sequence =
            database.ledgerQueries
                .selectImportCandidateLatestSequence(
                    identity.ledgerId.value,
                    snapshot.candidateId.value,
                ).executeAsOne() + 1L
        database.ledgerQueries.insertImportStatusHistory(
            ledger_id = identity.ledgerId.value,
            candidate_id = snapshot.candidateId.value,
            sequence = sequence,
            status_id = created.statusHistoryId.value,
            status = "confirmed",
            request_id = identity.requestId.value,
            operation_class = "creation",
        )
        failure.failAt(ImportSpineFailurePoint.CONFIRM_AFTER_STATUS_HISTORY)
        database.ledgerQueries.insertImportConfirmation(
            ledger_id = identity.ledgerId.value,
            confirmation_id = created.confirmationId.value,
            request_id = identity.requestId.value,
            candidate_id = snapshot.candidateId.value,
            status_id = created.statusHistoryId.value,
            transaction_id = created.transaction.transaction.id.value,
            operation_class = "creation",
            confirmed_at = snapshot.explicitConfirmedAt,
        )
        failure.failAt(ImportSpineFailurePoint.CONFIRM_AFTER_CONFIRMATION)
        val pendingRecurringClaim = (recurring as? ImportRecurringPreparation.Prepared)?.claim
        val pendingRecurringCandidateIds =
            (recurring as? ImportRecurringPreparation.Prepared)?.pendingMatchCandidateIds ?: emptyList()
        if (pendingRecurringCandidateIds.isNotEmpty()) {
            val recurringBillStore = SqlDelightRecurringBillStore(database)
            for (candidateId in pendingRecurringCandidateIds) {
                check(
                    recurringBillStore.updateMatchCandidateTransaction(
                        identity.ledgerId,
                        candidateId,
                        created.transaction.transaction.id,
                    ),
                ) { "Recurring bill pending match candidate missing during import confirm" }
            }
        }
        database.ledgerQueries.insertImportReceipt(
            ledger_id = identity.ledgerId.value,
            request_id = identity.requestId.value,
            outcome = "accepted",
            source_id = null,
            evidence_id = null,
            candidate_id = snapshot.candidateId.value,
            confirmation_id = created.confirmationId.value,
            transaction_id = created.transaction.transaction.id.value,
        )
        failure.failAt(ImportSpineFailurePoint.CONFIRM_AFTER_RECEIPT)
        if (pendingRecurringClaim != null) {
            val recurringBillStore = SqlDelightRecurringBillStore(database)
            val claimRef = pendingRecurringClaim.claimRef
            check(
                recurringBillStore.settleRecurringBillOccurrenceClaimAt(
                    ledgerId = claimRef.occurrenceKey.ledgerId,
                    planId = claimRef.planId,
                    occurrenceKey = claimRef.occurrenceKey,
                    claimId = claimRef.claimId,
                    transactionId = created.transaction.transaction.id,
                    linkId = recurringBillLinkId(claimRef.claimId),
                    linkSource = RecurringBillOccurrenceLinkSource.IMPORT_CONFIRM,
                    matchCandidateId = claimRef.matchCandidateId,
                    settledAt = pendingRecurringClaim.settledAt,
                ),
            ) { "Recurring bill occurrence settle failed after a successful import claim" }
            // A settled unique-strong match rejects any other PENDING candidates for the
            // same occurrence; only the accepted link candidate keeps its transaction binding.
            recurringBillStore.rejectPendingMatchCandidates(
                ledgerId = claimRef.occurrenceKey.ledgerId,
                planId = claimRef.planId,
                occurrenceKey = claimRef.occurrenceKey,
                decidedAt = Instant.parse(pendingRecurringClaim.settledAt),
            )
            failure.failAt(ImportSpineFailurePoint.CONFIRM_AFTER_RECURRING_BILL_SETTLE)
        }
        return ImportCandidateDecisionResult.Accepted(
            receipt =
                ImportReceipt(
                    requestId = identity.requestId,
                    sourceId = null,
                    evidenceId = null,
                    candidateId = snapshot.candidateId,
                    confirmationId = created.confirmationId,
                    transactionId = created.transaction.transaction.id,
                ),
            returnedIds =
                listOf(
                    ImportReturnedId(ImportReturnedIdKind.CONFIRMATION, created.confirmationId.value),
                    ImportReturnedId(ImportReturnedIdKind.TRANSACTION, created.transaction.transaction.id.value),
                ),
        )
    }

    private data class PendingImportRecurringClaim(
        val claimRef: RecurringBillOccurrenceClaimRef,
        val settledAt: String,
    )

    private sealed interface ImportRecurringPreparation {
        data object None : ImportRecurringPreparation

        data class Prepared(
            val claim: PendingImportRecurringClaim? = null,
            val pendingMatchCandidateIds: List<String> = emptyList(),
        ) : ImportRecurringPreparation
    }

    private data class ImportConfirmRouteContext(
        val hasRoute: Boolean,
        val routeSequence: Long,
        val routeKind: ImportRouteKind?,
        val candidateKind: String,
        val decisionFields: ImportConfirmDecisionFields,
        val sourceId: String,
        val sourceContentHash: String,
        val sourceStatusToken: String?,
        val sourceFundingState: String,
        val sourceFundingRuleId: String,
        val sourceAmountMinor: Long?,
        val sourceCurrencyCode: String?,
        val sourceCurrencyPrecision: Long?,
        val sourceOccurredAt: String?,
        val sourceDirectionToken: String?,
        val sourceCounterpartyText: String?,
        val sourceItemText: String?,
        val sourceRemarkText: String?,
        val mixedFields: ImportConfirmDecisionFields.MixedPaymentFlow?,
        val mixedConfirmedAt: String?,
        val projectionEvidenceId: String,
        val authorizedOriginal: TransactionId?,
    )

    private data class PreparedImportConfirm(
        val resolved: ImportResolvedSourceFacts,
        val input: ImportCandidateFormalizationInput,
        val mixedFields: ImportConfirmDecisionFields.MixedPaymentFlow?,
        val mixedConfirmedAt: String?,
        val projectionEvidenceId: String,
        val hasRoute: Boolean,
        val routeSequence: Long,
        val decisionFields: ImportConfirmDecisionFields,
        val sourceId: String,
        val routeKind: ImportRouteKind?,
        val candidateKind: String,
    )

    override fun commitRejectOnce(
        identity: ImportRequestIdentity,
        snapshot: ImportCandidateDecisionSnapshot,
        allocateStatusId: () -> ImportStatusHistoryId,
    ): ImportCandidateDecisionResult {
        return rollbackTypedRejection {
            database.transactionWithResult {
                database.ledgerQueries.claimImportRequest(identity.ledgerId.value, identity.requestId.value, "reject_candidate")
                if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) {
                    return@transactionWithResult resolveReject(identity, snapshot)
                }
                if (snapshot.decision != ImportCandidateDecision.REJECT || snapshot.confirmDecisionFields != null) {
                    abortImportSpine(
                        ImportCandidateDecisionResult.Rejected(
                            SpineDiagnostics.referenceIntegrityViolation(snapshot.candidateId),
                        ),
                    )
                }
                val state =
                    database.ledgerQueries
                        .selectImportCandidateCurrentStatus(
                            identity.ledgerId.value,
                            snapshot.candidateId.value,
                        ).executeAsOneOrNull()
                        ?: abortImportSpine(
                            ImportCandidateDecisionResult.Rejected(
                                SpineDiagnostics.candidateNotFound(snapshot.candidateId),
                            ),
                        )
                if (state.status != "pending_confirmation") {
                    abortImportSpine(
                        ImportCandidateDecisionResult.Rejected(
                            SpineDiagnostics.candidateNotPending(snapshot.candidateId),
                        ),
                    )
                }
                val source =
                    database.ledgerQueries
                        .selectImportSourceForCandidate(
                            identity.ledgerId.value,
                            snapshot.candidateId.value,
                        ).executeAsOneOrNull()
                        ?: abortImportSpine(
                            ImportCandidateDecisionResult.Rejected(
                                SpineDiagnostics.referenceIntegrityViolation(snapshot.candidateId),
                            ),
                        )
                if (snapshot.expectedContentHash != source.content_hash) {
                    abortImportSpine(
                        ImportCandidateDecisionResult.Rejected(
                            SpineDiagnostics.staleFingerprint(snapshot.candidateId),
                        ),
                    )
                }
                database.ledgerQueries
                    .selectImportEvidenceForSource(
                        identity.ledgerId.value,
                        source.source_id,
                    ).executeAsOneOrNull()
                    ?: abortImportSpine(
                        ImportCandidateDecisionResult.Rejected(
                            SpineDiagnostics.referenceIntegrityViolation(snapshot.candidateId),
                        ),
                    )
                val statusId = allocateStatusId()
                database.ledgerQueries.insertImportDecisionSnapshot(
                    ledger_id = identity.ledgerId.value,
                    request_id = identity.requestId.value,
                    decision = "reject",
                    candidate_id = snapshot.candidateId.value,
                    expected_content_hash = snapshot.expectedContentHash,
                    category_id = null,
                    funding_account_id = null,
                    from_account_id = null,
                    to_account_id = null,
                    credit_liability_account_id = null,
                    asset_account_id = null,
                    original_transaction_id = null,
                    asset_leg_minor = null,
                    credit_leg_minor = null,
                    explicit_confirmed_at = null,
                    // A rejection is never authorized by a route, so it carries the legacy
                    // single-route marker.
                    route_sequence = 0L,
                )
                val sequence =
                    database.ledgerQueries
                        .selectImportCandidateLatestSequence(
                            identity.ledgerId.value,
                            snapshot.candidateId.value,
                        ).executeAsOne() + 1L
                database.ledgerQueries.insertImportStatusHistory(
                    ledger_id = identity.ledgerId.value,
                    candidate_id = snapshot.candidateId.value,
                    sequence = sequence,
                    status_id = statusId.value,
                    status = "rejected",
                    request_id = identity.requestId.value,
                    operation_class = "status_transition",
                )
                database.ledgerQueries.insertImportReceipt(
                    ledger_id = identity.ledgerId.value,
                    request_id = identity.requestId.value,
                    outcome = "accepted",
                    source_id = null,
                    evidence_id = null,
                    candidate_id = snapshot.candidateId.value,
                    confirmation_id = null,
                    transaction_id = null,
                )
                ImportCandidateDecisionResult.Accepted(
                    receipt =
                        ImportReceipt(
                            requestId = identity.requestId,
                            sourceId = null,
                            evidenceId = null,
                            candidateId = snapshot.candidateId,
                            confirmationId = null,
                            transactionId = null,
                        ),
                    returnedIds =
                        listOf(
                            ImportReturnedId(ImportReturnedIdKind.CANDIDATE, snapshot.candidateId.value),
                        ),
                )
            }
        }
    }

    /**
     * Six-kind deterministic target selection (D-112 UQ-3; D-111 account sources):
     * ordinary -> funding account, transfer -> direction-matched leg, credit
     * expense/refund/repayment -> credit liability account, mixed -> asset leg
     * account. Currency code/precision authority is read off the confirmed
     * posting on the selected account, which the validated factory has already
     * expressed in the target CurrencyUnit. Runs inside the caller's commitOnce
     * transaction (spec V-7); any non-READY outcome maps onto the existing
     * SPINE_DOMAIN_VALIDATION_FAILED family with zero writes and a retryable
     * candidate (D-111 section 7).
     */
    private fun materializeEvidenceProjectionWithinConfirm(
        identity: ImportRequestIdentity,
        evidenceId: String,
        resolved: ImportResolvedSourceFacts,
        decisionFields: com.unifiedledger.application.ImportConfirmDecisionFields,
        postings: List<com.unifiedledger.domain.Posting>,
        candidateId: com.unifiedledger.application.ImportCandidateId,
        materializedAt: String,
    ) {
        val decisionAccountId =
            when (decisionFields) {
                is com.unifiedledger.application.ImportConfirmDecisionFields.OrdinaryFlow ->
                    decisionFields.fundingAccountId
                is com.unifiedledger.application.ImportConfirmDecisionFields.TransferFlow ->
                    if (resolved.directionToken == "out") decisionFields.fromAccountId else decisionFields.toAccountId
                is com.unifiedledger.application.ImportConfirmDecisionFields.CreditExpenseFlow ->
                    decisionFields.creditLiabilityAccountId
                is com.unifiedledger.application.ImportConfirmDecisionFields.CreditExpenseRefundFlow ->
                    decisionFields.creditLiabilityAccountId
                is com.unifiedledger.application.ImportConfirmDecisionFields.CreditRepaymentFlow ->
                    decisionFields.creditLiabilityAccountId
                is com.unifiedledger.application.ImportConfirmDecisionFields.MixedPaymentFlow ->
                    decisionFields.assetAccountId
            }
        val targetPosting =
            postings.firstOrNull { it.accountId == decisionAccountId }
                ?: abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.referenceIntegrityViolation(candidateId),
                    ),
                )
        val request =
            com.unifiedledger.application.P408MaterializationRequest(
                ledgerId = identity.ledgerId.value,
                requestId = identity.requestId.value + "/p408-projection",
                evidenceId = evidenceId,
                targetAccountId = decisionAccountId.value,
                targetCurrencyCode = targetPosting.amount.currency.code,
                targetCurrencyPrecision = targetPosting.amount.currency.precision,
                materializedAt = materializedAt,
            )
        when (val outcome = evidenceProjections.ensureReadyWithinTransaction(request)) {
            is SqlDelightEvidenceProjectionStore.EnsureReadyResult.Ready -> Unit
            is SqlDelightEvidenceProjectionStore.EnsureReadyResult.NotReady ->
                abortImportSpine(
                    ImportCandidateDecisionResult.Rejected(
                        SpineDiagnostics.domainValidationFailed(candidateId),
                    ),
                )
        }
    }

    private fun resolveIntake(
        identity: ImportRequestIdentity,
        snapshot: ImportIntakeSnapshot,
        digest: String,
    ): ImportIntakeResult {
        val stored =
            database.ledgerQueries
                .selectImportSourceByOwnerRequest(
                    identity.ledgerId.value,
                    identity.requestId.value,
                ).executeAsOneOrNull()
                ?: return ImportIntakeResult.Rejected(SpineDiagnostics.requestIdentityConflict(identity.requestId))
        if (!intakeEquivalent(stored.toStoredFacts(), snapshot, digest)) {
            return ImportIntakeResult.Rejected(SpineDiagnostics.requestIdentityConflict(identity.requestId))
        }
        val receipt =
            readReceipt(identity.ledgerId.value, identity.requestId.value)
                ?: return ImportIntakeResult.Rejected(SpineDiagnostics.requestIdentityConflict(identity.requestId))
        return ImportIntakeResult.NoChange(
            returnedIds = intakeReturnedIds(identity.ledgerId.value, stored.source_id),
            receipt = receipt,
            reasonCode = SPINE_NO_CHANGE_REASON_CODE,
        )
    }

    private fun resolveConfirm(
        identity: ImportRequestIdentity,
        snapshot: ImportCandidateDecisionSnapshot,
    ): ImportCandidateDecisionResult {
        val stored =
            database.ledgerQueries
                .selectImportDecisionSnapshotByRequest(
                    identity.ledgerId.value,
                    identity.requestId.value,
                ).executeAsOneOrNull()
                ?: return ImportCandidateDecisionResult.Rejected(SpineDiagnostics.requestIdentityConflict(identity.requestId))
        val source =
            database.ledgerQueries
                .selectImportSourceForCandidate(
                    identity.ledgerId.value,
                    stored.candidate_id,
                ).executeAsOneOrNull()
                ?: return ImportCandidateDecisionResult.Rejected(SpineDiagnostics.requestIdentityConflict(identity.requestId))
        // Hash check first, then the frozen field list (spec section 8).
        if (snapshot.expectedContentHash != source.content_hash) {
            return ImportCandidateDecisionResult.Rejected(SpineDiagnostics.staleFingerprint(snapshot.candidateId))
        }
        val equivalent =
            stored.decision == "confirm" &&
                stored.candidate_id == snapshot.candidateId.value &&
                stored.category_id == categoryDecisionValue(snapshot.confirmDecisionFields) &&
                stored.funding_account_id == (snapshot.confirmDecisionFields as? ImportConfirmDecisionFields.OrdinaryFlow)?.fundingAccountId?.value &&
                stored.from_account_id == (snapshot.confirmDecisionFields as? ImportConfirmDecisionFields.TransferFlow)?.fromAccountId?.value &&
                stored.to_account_id == (snapshot.confirmDecisionFields as? ImportConfirmDecisionFields.TransferFlow)?.toAccountId?.value &&
                stored.credit_liability_account_id == creditLiabilityDecisionValue(snapshot.confirmDecisionFields) &&
                stored.asset_account_id == (
                    (snapshot.confirmDecisionFields as? ImportConfirmDecisionFields.CreditRepaymentFlow)?.assetAccountId?.value
                        ?: (snapshot.confirmDecisionFields as? ImportConfirmDecisionFields.MixedPaymentFlow)?.assetAccountId?.value
                ) &&
                stored.original_transaction_id == (snapshot.confirmDecisionFields as? ImportConfirmDecisionFields.CreditExpenseRefundFlow)?.originalTransactionId?.value &&
                stored.asset_leg_minor == (snapshot.confirmDecisionFields as? ImportConfirmDecisionFields.MixedPaymentFlow)?.assetLegMinor &&
                stored.credit_leg_minor == (snapshot.confirmDecisionFields as? ImportConfirmDecisionFields.MixedPaymentFlow)?.creditLegMinor &&
                stored.explicit_confirmed_at == snapshot.explicitConfirmedAt &&
                // D-372: the stored revision is part of the frozen equivalence list, so a replay
                // authorized against a different route revision is a conflict, not a replay.
                stored.route_sequence == (snapshot.routeSequence?.toLong() ?: 0L)
        if (!equivalent) {
            return ImportCandidateDecisionResult.Rejected(SpineDiagnostics.requestIdentityConflict(identity.requestId))
        }
        val receipt =
            readReceipt(identity.ledgerId.value, identity.requestId.value)
                ?: return ImportCandidateDecisionResult.Rejected(SpineDiagnostics.requestIdentityConflict(identity.requestId))
        return ImportCandidateDecisionResult.NoChange(receipt, SPINE_NO_CHANGE_REASON_CODE)
    }

    private fun resolveReject(
        identity: ImportRequestIdentity,
        snapshot: ImportCandidateDecisionSnapshot,
    ): ImportCandidateDecisionResult {
        val stored =
            database.ledgerQueries
                .selectImportDecisionSnapshotByRequest(
                    identity.ledgerId.value,
                    identity.requestId.value,
                ).executeAsOneOrNull()
                ?: return ImportCandidateDecisionResult.Rejected(SpineDiagnostics.requestIdentityConflict(identity.requestId))
        val source =
            database.ledgerQueries
                .selectImportSourceForCandidate(
                    identity.ledgerId.value,
                    stored.candidate_id,
                ).executeAsOneOrNull()
                ?: return ImportCandidateDecisionResult.Rejected(SpineDiagnostics.requestIdentityConflict(identity.requestId))
        if (snapshot.expectedContentHash != source.content_hash) {
            return ImportCandidateDecisionResult.Rejected(SpineDiagnostics.staleFingerprint(snapshot.candidateId))
        }
        val equivalent =
            stored.decision == "reject" &&
                stored.candidate_id == snapshot.candidateId.value &&
                stored.category_id == null &&
                stored.funding_account_id == null &&
                stored.from_account_id == null &&
                stored.to_account_id == null &&
                stored.credit_liability_account_id == null &&
                stored.asset_account_id == null &&
                stored.original_transaction_id == null &&
                stored.asset_leg_minor == null &&
                stored.credit_leg_minor == null &&
                stored.explicit_confirmed_at == null
        if (!equivalent) {
            return ImportCandidateDecisionResult.Rejected(SpineDiagnostics.requestIdentityConflict(identity.requestId))
        }
        val receipt =
            readReceipt(identity.ledgerId.value, identity.requestId.value)
                ?: return ImportCandidateDecisionResult.Rejected(SpineDiagnostics.requestIdentityConflict(identity.requestId))
        return ImportCandidateDecisionResult.NoChange(receipt, SPINE_NO_CHANGE_REASON_CODE)
    }

    private fun readReceipt(
        ledgerId: String,
        requestId: String,
    ): ImportReceipt? =
        database.ledgerQueries.selectImportReceiptByRequest(ledgerId, requestId).executeAsOneOrNull()?.let { row ->
            ImportReceipt(
                requestId = ImportRequestId(row.request_id),
                sourceId = row.source_id?.let(::ImportSourceId),
                evidenceId = row.evidence_id?.let(::ImportEvidenceId),
                candidateId = ImportCandidateId(row.candidate_id),
                confirmationId = row.confirmation_id?.let(::ImportConfirmationId),
                transactionId = row.transaction_id?.let(::TransactionId),
            )
        }

    private fun intakeReturnedIds(
        ledgerId: String,
        sourceId: String,
    ): List<ImportReturnedId> {
        val evidence = database.ledgerQueries.selectImportEvidenceForSource(ledgerId, sourceId).executeAsOne()
        val candidate = database.ledgerQueries.selectImportCandidateBySource(ledgerId, sourceId).executeAsOne()
        return listOf(
            ImportReturnedId(ImportReturnedIdKind.SOURCE, sourceId),
            ImportReturnedId(ImportReturnedIdKind.EVIDENCE, evidence),
            ImportReturnedId(ImportReturnedIdKind.CANDIDATE, candidate),
        )
    }

    private fun intakeIdentityNoChange(
        snapshot: ImportIntakeSnapshot,
        sourceId: String,
    ): ImportIntakeResult =
        ImportIntakeResult.NoChange(
            returnedIds = intakeReturnedIds(snapshot.identity.ledgerId.value, sourceId),
            receipt = null,
            reasonCode = SPINE_NO_CHANGE_REASON_CODE,
        )

    private data class StoredSourceFacts(
        val sourceId: String,
        val recordKind: String,
        val contentHash: String,
        val completeness: String,
        val amountMinor: Long?,
        val currencyCode: String?,
        val currencyPrecision: Long?,
        val occurredAt: String?,
        val directionToken: String?,
        val statusToken: String?,
        val fundingState: String,
        val fundingRuleId: String,
        val fundingRuleVersion: Long,
        val candidateGeneratedAt: String,
        // P4-06 slice 1: profile columns (LEFT JOIN; all null for v1/v2 rows).
        val profileVariant: String?,
        val profileAssetLegKindToken: String?,
        val profileCreditLegKindToken: String?,
    )

    private fun com.unifiedledger.data.db.SelectImportSourceByIdentity.toStoredFacts(): StoredSourceFacts =
        StoredSourceFacts(
            sourceId = source_id,
            recordKind = record_kind,
            contentHash = content_hash,
            completeness = completeness,
            amountMinor = amount_minor,
            currencyCode = currency_code,
            currencyPrecision = currency_precision,
            occurredAt = occurred_at,
            directionToken = direction_token,
            statusToken = status_token,
            fundingState = funding_state,
            fundingRuleId = funding_rule_id,
            fundingRuleVersion = funding_rule_version,
            candidateGeneratedAt = candidate_generated_at,
            profileVariant = variant,
            profileAssetLegKindToken = asset_leg_kind_token,
            profileCreditLegKindToken = credit_leg_kind_token,
        )

    private fun com.unifiedledger.data.db.SelectImportSourceByOwnerRequest.toStoredFacts(): StoredSourceFacts =
        StoredSourceFacts(
            sourceId = source_id,
            recordKind = record_kind,
            contentHash = content_hash,
            completeness = completeness,
            amountMinor = amount_minor,
            currencyCode = currency_code,
            currencyPrecision = currency_precision,
            occurredAt = occurred_at,
            directionToken = direction_token,
            statusToken = status_token,
            fundingState = funding_state,
            fundingRuleId = funding_rule_id,
            fundingRuleVersion = funding_rule_version,
            candidateGeneratedAt = candidate_generated_at,
            profileVariant = variant,
            profileAssetLegKindToken = asset_leg_kind_token,
            profileCreditLegKindToken = credit_leg_kind_token,
        )

    // Source-fact equivalence for replay (D-105 section 5 + D-107 section 5):
    // candidate_generated_at is an audit fact, not a source fact, so it never
    // participates; funding facts are source facts and do. The P4-06 payment profile's
    // three fields join the frozen comparison list: a replay with a changed profile is
    // a hard identity collision. A replay carrying a different audit timestamp stays a
    // zero-write NoChange; a changed funding fact is a hard identity collision.
    private fun intakeEquivalent(
        stored: StoredSourceFacts,
        snapshot: ImportIntakeSnapshot,
        digest: String,
    ): Boolean =
        stored.contentHash == digest &&
            stored.recordKind == snapshot.recordKind.storageValue &&
            stored.completeness == snapshot.completeness.name.lowercase() &&
            stored.amountMinor == snapshot.facts.amountMinor &&
            stored.currencyCode == snapshot.facts.currencyCode &&
            stored.currencyPrecision == snapshot.facts.currencyPrecision.toLong() &&
            stored.occurredAt == snapshot.facts.occurredAt &&
            stored.directionToken == snapshot.facts.directionToken &&
            stored.statusToken == snapshot.facts.statusToken &&
            stored.fundingState == snapshot.facts.fundingState.name &&
            stored.fundingRuleId == snapshot.facts.fundingRuleId &&
            stored.fundingRuleVersion == snapshot.facts.fundingRuleVersion.toLong() &&
            stored.profileVariant == snapshot.paymentProfile?.variant?.storageValue &&
            stored.profileAssetLegKindToken == snapshot.paymentProfile?.assetLegKindToken &&
            stored.profileCreditLegKindToken == snapshot.paymentProfile?.creditLegKindToken

    private fun creditLiabilityDecisionValue(fields: ImportConfirmDecisionFields?): String? =
        when (fields) {
            is ImportConfirmDecisionFields.CreditExpenseFlow -> fields.creditLiabilityAccountId.value
            is ImportConfirmDecisionFields.CreditExpenseRefundFlow -> fields.creditLiabilityAccountId.value
            is ImportConfirmDecisionFields.CreditRepaymentFlow -> fields.creditLiabilityAccountId.value
            is ImportConfirmDecisionFields.MixedPaymentFlow -> fields.creditLiabilityAccountId.value
            else -> null
        }

    private fun categoryDecisionValue(fields: ImportConfirmDecisionFields?): String? =
        when (fields) {
            is ImportConfirmDecisionFields.OrdinaryFlow -> fields.categoryId.value
            is ImportConfirmDecisionFields.CreditExpenseFlow -> fields.categoryId.value
            is ImportConfirmDecisionFields.CreditExpenseRefundFlow -> fields.categoryId.value
            is ImportConfirmDecisionFields.MixedPaymentFlow -> fields.categoryId.value
            else -> null
        }

    private fun confidenceFor(completeness: ImportCompleteness): String =
        when (completeness) {
            ImportCompleteness.VALID_COMPLETE -> "1.00"
            ImportCompleteness.VALID_INCOMPLETE -> "0.50"
        }

    private fun persistFormal(value: FormalTransaction) {
        value.postingSets.forEach { database.ledgerQueries.insertPostingSet(it.id.value, value.transaction.ledgerId.value) }
        database.ledgerQueries.insertTransaction(value.transaction.id.value, value.transaction.ledgerId.value, value.transaction.kind.name)
        value.versions.forEach {
            database.ledgerQueries.insertTransactionVersion(
                it.id.value,
                it.transactionId.value,
                value.transaction.ledgerId.value,
                it.versionNumber.toLong(),
                it.postingSetId.value,
                it.times.occurredAt.toString(),
                it.times.statisticsAt.toString(),
                it.times.effectiveAt.toString(),
                it.note,
            )
        }
        database.ledgerQueries.insertTransactionCurrentVersion(value.transaction.id.value, value.transaction.ledgerId.value, value.transaction.currentVersionId.value)
        value.postingSets.forEach { set ->
            set.postings.forEachIndexed { index, posting ->
                database.ledgerQueries.insertPosting(
                    posting.id.value,
                    set.id.value,
                    value.transaction.ledgerId.value,
                    index.toLong(),
                    posting.accountId.value,
                    posting.amount.minorUnits,
                    posting.amount.currency.code,
                    posting.amount.currency.precision
                        .toLong(),
                )
            }
        }
    }
}

private class SettledRecurringBillImportReviewRequired : RuntimeException()

private class ImportSpineTypedRollback(
    val result: Any,
) : RuntimeException()

private fun abortImportSpine(result: Any): Nothing = throw ImportSpineTypedRollback(result)

private inline fun <T> rollbackTypedRejection(block: () -> T): T =
    try {
        block()
    } catch (failure: ImportSpineTypedRollback) {
        @Suppress("UNCHECKED_CAST")
        failure.result as T
    }
