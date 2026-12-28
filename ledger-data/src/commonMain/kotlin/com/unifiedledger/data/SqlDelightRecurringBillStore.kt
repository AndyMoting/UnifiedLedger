package com.unifiedledger.data

import com.unifiedledger.application.RECURRING_BILL_SETTLED_IMPORT_REVIEW_PREFIX
import com.unifiedledger.application.RecurringBillAutoPostAttemptRecord
import com.unifiedledger.application.RecurringBillAutoPostAttemptState
import com.unifiedledger.application.RecurringBillAutoPostGuard
import com.unifiedledger.application.RecurringBillAutoPostReadiness
import com.unifiedledger.application.RecurringBillClaimConflictReason
import com.unifiedledger.application.RecurringBillDraftRecord
import com.unifiedledger.application.RecurringBillDraftState
import com.unifiedledger.application.RecurringBillEvidenceKind
import com.unifiedledger.application.RecurringBillMatchCandidateRecord
import com.unifiedledger.application.RecurringBillMatchCandidateState
import com.unifiedledger.application.RecurringBillOccurrenceClaimOutcome
import com.unifiedledger.application.RecurringBillOccurrenceClaimRecord
import com.unifiedledger.application.RecurringBillOccurrenceClaimState
import com.unifiedledger.application.RecurringBillOccurrenceClaimantKind
import com.unifiedledger.application.RecurringBillOccurrenceLinkRecord
import com.unifiedledger.application.RecurringBillOccurrenceLinkSource
import com.unifiedledger.application.RecurringBillOccurrenceLinkState
import com.unifiedledger.application.RecurringBillOccurrenceRecord
import com.unifiedledger.application.RecurringBillPersistencePort
import com.unifiedledger.application.RecurringBillPlanRecord
import com.unifiedledger.application.RecurringBillPlanRevisionRecord
import com.unifiedledger.application.RecurringBillReminderRecord
import com.unifiedledger.application.RecurringBillTransactionPosting
import com.unifiedledger.application.isSettledImportReview
import com.unifiedledger.application.recurringBillDateFromIso
import com.unifiedledger.data.db.LedgerDatabase
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.Money
import com.unifiedledger.domain.RecurringBillAmountKind
import com.unifiedledger.domain.RecurringBillCadence
import com.unifiedledger.domain.RecurringBillDate
import com.unifiedledger.domain.RecurringBillHandlingMode
import com.unifiedledger.domain.RecurringBillOccurrenceKey
import com.unifiedledger.domain.RecurringBillOccurrenceStage
import com.unifiedledger.domain.RecurringBillPlanId
import com.unifiedledger.domain.TransactionId
import kotlin.time.Instant

private data class RecurringBillPlanRow(
    val ledgerId: String,
    val planId: String,
    val name: String,
    val currentRevision: Long,
    val createdAt: String,
    val updatedAt: String,
)

class SqlDelightRecurringBillStore(
    private val database: LedgerDatabase,
) : RecurringBillPersistencePort {
    override fun <T> transaction(block: () -> T): T = database.transactionWithResult { block() }

    override fun loadPlan(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
    ): RecurringBillPlanRecord? {
        val row =
            database.ledgerQueries
                .selectRecurringBillPlanRow(ledger_id = ledgerId.value, plan_id = planId.value) {
                    ledger_id,
                    plan_id,
                    name,
                    current_revision,
                    created_at,
                    updated_at,
                    ->
                    RecurringBillPlanRow(
                        ledgerId = ledger_id,
                        planId = plan_id,
                        name = name,
                        currentRevision = current_revision,
                        createdAt = created_at,
                        updatedAt = updated_at,
                    )
                }.executeAsOneOrNull() ?: return null
        return planRecordFromRow(row)
    }

    override fun loadPlans(ledgerId: LedgerId): List<RecurringBillPlanRecord> {
        val rows =
            database.ledgerQueries
                .selectRecurringBillPlans(ledger_id = ledgerId.value) {
                    ledger_id,
                    plan_id,
                    name,
                    current_revision,
                    created_at,
                    updated_at,
                    ->
                    RecurringBillPlanRow(
                        ledgerId = ledger_id,
                        planId = plan_id,
                        name = name,
                        currentRevision = current_revision,
                        createdAt = created_at,
                        updatedAt = updated_at,
                    )
                }.executeAsList()
        return rows.mapNotNull(::planRecordFromRow)
    }

    private fun planRecordFromRow(row: RecurringBillPlanRow): RecurringBillPlanRecord? {
        val ledgerId = LedgerId(row.ledgerId)
        val planId = RecurringBillPlanId(row.planId)
        val revision = loadPlanRevision(ledgerId, planId, row.currentRevision.toInt()) ?: return null
        return RecurringBillPlanRecord(
            ledgerId = ledgerId,
            planId = planId,
            name = row.name,
            currentRevision = row.currentRevision.toInt(),
            current = revision,
            createdAt = Instant.parse(row.createdAt),
            updatedAt = Instant.parse(row.updatedAt),
        )
    }

    override fun insertPlan(plan: RecurringBillPlanRecord) {
        database.ledgerQueries.insertRecurringBillPlan(
            ledger_id = plan.ledgerId.value,
            plan_id = plan.planId.value,
            name = plan.name,
            current_revision = plan.currentRevision.toLong(),
            created_at = plan.createdAt.toString(),
            updated_at = plan.updatedAt.toString(),
        )
    }

    override fun insertPlanRevision(revision: RecurringBillPlanRevisionRecord) {
        database.ledgerQueries.insertRecurringBillPlanRevision(
            ledger_id = revision.ledgerId.value,
            plan_id = revision.planId.value,
            revision = revision.revision.toLong(),
            cadence = revision.cadence.name,
            anchor_date = revision.anchorDate.toIsoString(),
            amount_kind = revision.amountKind.name,
            fixed_amount_minor = revision.fixedAmount?.minorUnits,
            currency_code = revision.currency.code,
            currency_precision = revision.currency.precision.toLong(),
            handling_mode = revision.handlingMode.name,
            auto_post_authorized = if (revision.autoPostAuthorized) 1L else 0L,
            paused = if (revision.paused) 1L else 0L,
            effective_from = revision.effectiveFrom.toIsoString(),
            effective_until = revision.effectiveUntil?.toIsoString(),
            payment_account_id = revision.paymentAccountId.value,
            category_id = revision.categoryId.value,
            note = revision.note,
            created_at = revision.createdAt.toString(),
        )
    }

    override fun updatePlanHeader(plan: RecurringBillPlanRecord) {
        database.ledgerQueries.updateRecurringBillPlan(
            name = plan.name,
            current_revision = plan.currentRevision.toLong(),
            updated_at = plan.updatedAt.toString(),
            ledger_id = plan.ledgerId.value,
            plan_id = plan.planId.value,
        )
    }

    override fun loadPlanRevision(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        revision: Int,
    ): RecurringBillPlanRevisionRecord? =
        database.ledgerQueries
            .selectRecurringBillPlanRevision(
                ledger_id = ledgerId.value,
                plan_id = planId.value,
                revision = revision.toLong(),
            ) {
                ledger_id,
                plan_id,
                revision,
                cadence,
                anchor_date,
                amount_kind,
                fixed_amount_minor,
                currency_code,
                currency_precision,
                handling_mode,
                auto_post_authorized,
                paused,
                effective_from,
                effective_until,
                payment_account_id,
                category_id,
                note,
                created_at,
                ->
                val currency = CurrencyUnit(currency_code, currency_precision.toInt())
                RecurringBillPlanRevisionRecord(
                    ledgerId = LedgerId(ledger_id),
                    planId = RecurringBillPlanId(plan_id),
                    revision = revision.toInt(),
                    cadence = RecurringBillCadence.valueOf(cadence),
                    anchorDate = recurringBillDateFromIso(anchor_date),
                    amountKind = RecurringBillAmountKind.valueOf(amount_kind),
                    fixedAmount = fixed_amount_minor?.let { Money.ofMinor(it, currency) },
                    currency = currency,
                    handlingMode = RecurringBillHandlingMode.valueOf(handling_mode),
                    autoPostAuthorized = auto_post_authorized == 1L,
                    paused = paused == 1L,
                    effectiveFrom = recurringBillDateFromIso(effective_from),
                    effectiveUntil = effective_until?.let(::recurringBillDateFromIso),
                    paymentAccountId = AccountId(payment_account_id),
                    categoryId = CategoryId(category_id),
                    note = note,
                    createdAt = Instant.parse(created_at),
                )
            }.executeAsOneOrNull()

    override fun loadOccurrence(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillOccurrenceRecord? = loadOccurrenceByKeyValue(ledgerId, planId, occurrenceKey.value)

    override fun loadOccurrenceByKeyValue(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKeyValue: String,
    ): RecurringBillOccurrenceRecord? =
        database.ledgerQueries
            .selectRecurringBillOccurrence(
                ledger_id = ledgerId.value,
                plan_id = planId.value,
                occurrence_key = occurrenceKeyValue,
                settled_review_prefix = RECURRING_BILL_SETTLED_IMPORT_REVIEW_PREFIX,
            ) { ledger_id, plan_id, occurrence_key, scheduled_date, plan_revision, stage, auto_post_eligible, is_overdue_no_backfill, created_at, updated_at, pinned_cadence, protection_flag ->
                MappedOccurrence(
                    occurrenceRecord(
                        ledger_id,
                        plan_id,
                        occurrence_key,
                        scheduled_date,
                        plan_revision,
                        stage,
                        auto_post_eligible,
                        is_overdue_no_backfill,
                        created_at,
                        updated_at,
                        pinned_cadence,
                        protection_flag,
                    ),
                )
            }.executeAsOneOrNull()
            ?.record

    override fun loadOccurrences(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
    ): List<RecurringBillOccurrenceRecord> =
        database.ledgerQueries
            .selectRecurringBillOccurrencesForPlan(
                ledger_id = ledgerId.value,
                plan_id = planId.value,
                settled_review_prefix = RECURRING_BILL_SETTLED_IMPORT_REVIEW_PREFIX,
            ) { ledger_id, plan_id, occurrence_key, scheduled_date, plan_revision, stage, auto_post_eligible, is_overdue_no_backfill, created_at, updated_at, pinned_cadence, protection_flag ->
                MappedOccurrence(
                    occurrenceRecord(
                        ledger_id,
                        plan_id,
                        occurrence_key,
                        scheduled_date,
                        plan_revision,
                        stage,
                        auto_post_eligible,
                        is_overdue_no_backfill,
                        created_at,
                        updated_at,
                        pinned_cadence,
                        protection_flag,
                    ),
                )
            }.executeAsList()
            .mapNotNull { it.record }

    override fun loadOccurrencesForLedger(ledgerId: LedgerId): List<RecurringBillOccurrenceRecord> =
        database.ledgerQueries
            .selectRecurringBillOccurrencesForLedger(
                ledger_id = ledgerId.value,
                settled_review_prefix = RECURRING_BILL_SETTLED_IMPORT_REVIEW_PREFIX,
            ) {
                ledger_id,
                plan_id,
                occurrence_key,
                scheduled_date,
                plan_revision,
                stage,
                auto_post_eligible,
                is_overdue_no_backfill,
                created_at,
                updated_at,
                pinned_cadence,
                protection_flag,
                ->
                MappedOccurrence(
                    occurrenceRecord(
                        ledger_id,
                        plan_id,
                        occurrence_key,
                        scheduled_date,
                        plan_revision,
                        stage,
                        auto_post_eligible,
                        is_overdue_no_backfill,
                        created_at,
                        updated_at,
                        pinned_cadence,
                        protection_flag,
                    ),
                )
            }.executeAsList()
            .mapNotNull { it.record }

    private data class MappedOccurrence(
        val record: RecurringBillOccurrenceRecord?,
    )

    /**
     * Maps a persisted occurrence row. The key is always the PERSISTED key text parsed by
     * RecurringBillOccurrenceKey.parse, never rebuilt from scheduled_date. A malformed key or a
     * key whose ledger/plan disagree with the row fails closed (returns null -> not actionable).
     * pinnedCadence comes from the pinned plan revision row joined in SQL; protection_flag is
     * computed in SQL from claims, ACTIVE links, attempts, OPEN drafts and PENDING/ACCEPTED
     * match candidates.
     */
    private fun occurrenceRecord(
        ledger_id: String,
        plan_id: String,
        occurrenceKey: String,
        scheduledDate: String,
        planRevision: Long,
        stage: String,
        autoPostEligible: Long,
        isOverdueNoBackfill: Long,
        createdAt: String,
        updatedAt: String,
        pinnedCadence: String?,
        protectionFlag: Long,
    ): RecurringBillOccurrenceRecord? {
        val key = RecurringBillOccurrenceKey.parse(occurrenceKey) ?: return null
        if (key.ledgerId.value != ledger_id || key.planId.value != plan_id) return null
        val ledgerId = LedgerId(ledger_id)
        val planId = RecurringBillPlanId(plan_id)
        val date =
            try {
                recurringBillDateFromIso(scheduledDate)
            } catch (_: IllegalArgumentException) {
                return null
            }
        return RecurringBillOccurrenceRecord(
            ledgerId = ledgerId,
            planId = planId,
            key = key,
            scheduledDate = date,
            planRevision = planRevision.toInt(),
            stage = RecurringBillOccurrenceStage.valueOf(stage),
            autoPostEligible = autoPostEligible == 1L,
            isOverdueNoBackfill = isOverdueNoBackfill == 1L,
            createdAt = Instant.parse(createdAt),
            updatedAt = Instant.parse(updatedAt),
            pinnedCadence = pinnedCadence?.let { RecurringBillCadence.valueOf(it) },
            isProtected = protectionFlag == 1L,
        )
    }

    internal fun loadImportMatchPlans(ledgerId: LedgerId): List<com.unifiedledger.application.RecurringBillImportMatchPlan> =
        database.ledgerQueries
            .selectRecurringBillImportMatchPlans(ledger_id = ledgerId.value) {
                ledger_id,
                plan_id,
                current_revision,
                cadence,
                anchor_date,
                amount_kind,
                fixed_amount_minor,
                currency_code,
                currency_precision,
                handling_mode,
                auto_post_authorized,
                paused,
                effective_from,
                effective_until,
                payment_account_id,
                category_id,
                category_kind,
                ->
                val currency = CurrencyUnit(currency_code, currency_precision.toInt())
                com.unifiedledger.application.RecurringBillImportMatchPlan(
                    ledgerId = LedgerId(ledger_id),
                    planId = RecurringBillPlanId(plan_id),
                    currentRevision = current_revision.toInt(),
                    cadence = RecurringBillCadence.valueOf(cadence),
                    anchorDate = recurringBillDateFromIso(anchor_date),
                    amountKind = RecurringBillAmountKind.valueOf(amount_kind),
                    fixedAmountMinor = fixed_amount_minor,
                    currency = currency,
                    handlingMode = RecurringBillHandlingMode.valueOf(handling_mode),
                    autoPostAuthorized = auto_post_authorized == 1L,
                    paused = paused == 1L,
                    effectiveFrom = recurringBillDateFromIso(effective_from),
                    effectiveUntil = effective_until?.let(::recurringBillDateFromIso),
                    paymentAccountId = AccountId(payment_account_id),
                    categoryKind = category_kind?.let { CategoryKind.valueOf(it) },
                )
            }.executeAsList()

    override fun insertOccurrence(occurrence: RecurringBillOccurrenceRecord) {
        val superseded =
            database.ledgerQueries
                .selectRecurringBillOccurrenceSuperseded(
                    ledger_id = occurrence.ledgerId.value,
                    plan_id = occurrence.planId.value,
                    occurrence_key = occurrence.key.value,
                ).executeAsOne() != 0L
        if (superseded) {
            // F02 reactivation: the same logical period came back after an effective-range or
            // cadence round-trip. Reuse the persisted superseded row in place (same key and
            // created_at; every history reference stays valid) instead of inserting a duplicate key.
            database.ledgerQueries.deleteRecurringBillOccurrenceSupersession(
                ledger_id = occurrence.ledgerId.value,
                plan_id = occurrence.planId.value,
                occurrence_key = occurrence.key.value,
            )
            database.ledgerQueries.restoreRecurringBillOccurrence(
                scheduled_date = occurrence.scheduledDate.toIsoString(),
                plan_revision = occurrence.planRevision.toLong(),
                stage = occurrence.stage.name,
                auto_post_eligible = if (occurrence.autoPostEligible) 1L else 0L,
                is_overdue_no_backfill = if (occurrence.isOverdueNoBackfill) 1L else 0L,
                updated_at = occurrence.updatedAt.toString(),
                ledger_id = occurrence.ledgerId.value,
                plan_id = occurrence.planId.value,
                occurrence_key = occurrence.key.value,
            )
            check(database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() == 1L) {
                "Recurring bill superseded occurrence missing during reactivation"
            }
            return
        }
        database.ledgerQueries.insertRecurringBillOccurrence(
            ledger_id = occurrence.ledgerId.value,
            plan_id = occurrence.planId.value,
            occurrence_key = occurrence.key.value,
            scheduled_date = occurrence.scheduledDate.toIsoString(),
            plan_revision = occurrence.planRevision.toLong(),
            stage = occurrence.stage.name,
            auto_post_eligible = if (occurrence.autoPostEligible) 1L else 0L,
            is_overdue_no_backfill = if (occurrence.isOverdueNoBackfill) 1L else 0L,
            created_at = occurrence.createdAt.toString(),
            updated_at = occurrence.updatedAt.toString(),
        )
    }

    override fun updateOccurrenceStage(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        stage: RecurringBillOccurrenceStage,
        autoPostEligible: Boolean,
        isOverdueNoBackfill: Boolean,
        updatedAt: Instant,
    ): Boolean {
        database.ledgerQueries.updateRecurringBillOccurrenceStage(
            stage = stage.name,
            auto_post_eligible = if (autoPostEligible) 1L else 0L,
            is_overdue_no_backfill = if (isOverdueNoBackfill) 1L else 0L,
            updated_at = updatedAt.toString(),
            ledger_id = ledgerId.value,
            plan_id = planId.value,
            occurrence_key = occurrenceKey.value,
        )
        return database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() == 1L
    }

    override fun updateOccurrenceSchedule(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        scheduledDate: RecurringBillDate,
        stage: RecurringBillOccurrenceStage,
        autoPostEligible: Boolean,
        isOverdueNoBackfill: Boolean,
        updatedAt: Instant,
    ): Boolean {
        database.ledgerQueries.updateRecurringBillOccurrenceSchedule(
            scheduled_date = scheduledDate.toIsoString(),
            stage = stage.name,
            auto_post_eligible = if (autoPostEligible) 1L else 0L,
            is_overdue_no_backfill = if (isOverdueNoBackfill) 1L else 0L,
            updated_at = updatedAt.toString(),
            ledger_id = ledgerId.value,
            plan_id = planId.value,
            occurrence_key = occurrenceKey.value,
        )
        return database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() == 1L
    }

    override fun insertOccurrenceSupersession(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        supersededAt: Instant,
    ): Boolean {
        database.ledgerQueries.insertRecurringBillOccurrenceSupersession(
            ledger_id = ledgerId.value,
            plan_id = planId.value,
            occurrence_key = occurrenceKey.value,
            superseded_at = supersededAt.toString(),
        )
        return database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() == 1L
    }

    override fun isOccurrenceSuperseded(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): Boolean =
        database.ledgerQueries
            .selectRecurringBillOccurrenceSuperseded(
                ledger_id = ledgerId.value,
                plan_id = planId.value,
                occurrence_key = occurrenceKey.value,
            ).executeAsOne() != 0L

    override fun loadClaim(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillOccurrenceClaimRecord? =
        database.ledgerQueries
            .selectRecurringBillOccurrenceClaim(
                ledger_id = ledgerId.value,
                plan_id = planId.value,
                occurrence_key = occurrenceKey.value,
            ) { ledger_id, plan_id, occurrence_key, claim_id, claimant_kind, request_id, claim_state, resulting_transaction_id, claimed_at, updated_at ->
                claimRecord(
                    ledger_id,
                    plan_id,
                    occurrence_key,
                    claim_id,
                    claimant_kind,
                    request_id,
                    claim_state,
                    resulting_transaction_id,
                    claimed_at,
                    updated_at,
                )
            }.executeAsOneOrNull()

    override fun loadClaimById(
        ledgerId: LedgerId,
        claimId: String,
    ): RecurringBillOccurrenceClaimRecord? =
        database.ledgerQueries
            .selectRecurringBillOccurrenceClaimById(
                ledger_id = ledgerId.value,
                claim_id = claimId,
            ) { ledger_id, plan_id, occurrence_key, claim_id, claimant_kind, request_id, claim_state, resulting_transaction_id, claimed_at, updated_at ->
                claimRecord(
                    ledger_id,
                    plan_id,
                    occurrence_key,
                    claim_id,
                    claimant_kind,
                    request_id,
                    claim_state,
                    resulting_transaction_id,
                    claimed_at,
                    updated_at,
                )
            }.executeAsOneOrNull()

    private fun claimRecord(
        ledger_id: String,
        plan_id: String,
        occurrenceKey: String,
        claimId: String,
        claimantKind: String,
        requestId: String,
        claimState: String,
        resultingTransactionId: String?,
        claimedAt: String,
        updatedAt: String,
    ): RecurringBillOccurrenceClaimRecord =
        RecurringBillOccurrenceClaimRecord(
            ledgerId = LedgerId(ledger_id),
            planId = RecurringBillPlanId(plan_id),
            occurrenceKey = occurrenceKey,
            claimId = claimId,
            claimantKind = RecurringBillOccurrenceClaimantKind.valueOf(claimantKind),
            requestId = requestId,
            state = RecurringBillOccurrenceClaimState.valueOf(claimState),
            resultingTransactionId = resultingTransactionId?.let(::TransactionId),
            claimedAt = Instant.parse(claimedAt),
            updatedAt = Instant.parse(updatedAt),
        )

    private fun loadClaimByRequest(
        ledgerId: LedgerId,
        claimantKind: RecurringBillOccurrenceClaimantKind,
        requestId: String,
    ): RecurringBillOccurrenceClaimRecord? =
        database.ledgerQueries
            .selectRecurringBillOccurrenceClaimByRequest(
                ledger_id = ledgerId.value,
                claimant_kind = claimantKind.name,
                request_id = requestId,
            ) { ledger_id, plan_id, occurrence_key, claim_id, claimant_kind, request_id, claim_state, resulting_transaction_id, claimed_at, updated_at ->
                claimRecord(
                    ledger_id,
                    plan_id,
                    occurrence_key,
                    claim_id,
                    claimant_kind,
                    request_id,
                    claim_state,
                    resulting_transaction_id,
                    claimed_at,
                    updated_at,
                )
            }.executeAsOneOrNull()

    override fun claimRecurringBillOccurrence(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        claimantKind: RecurringBillOccurrenceClaimantKind,
        requestId: String,
        claimId: String,
        claimedAt: Instant,
        autoPostGuard: RecurringBillAutoPostGuard?,
    ): RecurringBillOccurrenceClaimOutcome =
        claimRecurringBillOccurrenceAt(
            ledgerId = ledgerId,
            planId = planId,
            occurrenceKey = occurrenceKey,
            claimantKind = claimantKind,
            requestId = requestId,
            claimId = claimId,
            claimedAt = claimedAt.toString(),
            autoPostGuard = autoPostGuard,
        )

    internal fun claimRecurringBillOccurrenceAt(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        claimantKind: RecurringBillOccurrenceClaimantKind,
        requestId: String,
        claimId: String,
        claimedAt: String,
        autoPostGuard: RecurringBillAutoPostGuard?,
    ): RecurringBillOccurrenceClaimOutcome {
        if (occurrenceKey.ledgerId != ledgerId || occurrenceKey.planId != planId) {
            return RecurringBillOccurrenceClaimOutcome.Conflict(
                reason = RecurringBillClaimConflictReason.NOT_ELIGIBLE,
                existing = null,
            )
        }
        val occurrence =
            loadOccurrenceByKeyValue(ledgerId, planId, occurrenceKey.value)
                ?: return RecurringBillOccurrenceClaimOutcome.OccurrenceNotFound
        val existingClaim = loadClaim(ledgerId, planId, occurrenceKey)
        if (loadActiveLinkForOccurrence(ledgerId, planId, occurrenceKey) != null) {
            return RecurringBillOccurrenceClaimOutcome.Conflict(
                RecurringBillClaimConflictReason.ALREADY_LINKED,
                existingClaim,
            )
        }
        if (existingClaim != null) {
            return RecurringBillOccurrenceClaimOutcome.Conflict(
                RecurringBillClaimConflictReason.ALREADY_CLAIMED,
                existingClaim,
            )
        }
        if (occurrence.stage == RecurringBillOccurrenceStage.LINKED_CONFIRMED ||
            occurrence.stage == RecurringBillOccurrenceStage.SKIPPED ||
            occurrence.stage == RecurringBillOccurrenceStage.UNKNOWN_COMMIT_FROZEN
        ) {
            return RecurringBillOccurrenceClaimOutcome.Conflict(
                RecurringBillClaimConflictReason.NOT_ELIGIBLE,
                null,
            )
        }
        val requestClaim = loadClaimByRequest(ledgerId, claimantKind, requestId)
        if (requestClaim != null) {
            return RecurringBillOccurrenceClaimOutcome.Conflict(
                RecurringBillClaimConflictReason.REQUEST_CONFLICT,
                requestClaim,
            )
        }
        if (autoPostGuard != null) {
            val guardReason = autoPostGuardFailure(ledgerId, planId, occurrenceKey, occurrence, autoPostGuard)
            if (guardReason != null) {
                return RecurringBillOccurrenceClaimOutcome.Conflict(guardReason, existingClaim)
            }
        }
        database.ledgerQueries.claimRecurringBillOccurrence(
            ledger_id = ledgerId.value,
            plan_id = planId.value,
            occurrence_key = occurrenceKey.value,
            claim_id = claimId,
            claimant_kind = claimantKind.name,
            request_id = requestId,
            claimed_at = claimedAt,
        )
        if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) {
            return RecurringBillOccurrenceClaimOutcome.Conflict(
                RecurringBillClaimConflictReason.ALREADY_CLAIMED,
                loadClaim(ledgerId, planId, occurrenceKey),
            )
        }
        return RecurringBillOccurrenceClaimOutcome.Claimed(claimId)
    }

    private fun autoPostGuardFailure(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        occurrence: RecurringBillOccurrenceRecord,
        guard: RecurringBillAutoPostGuard,
    ): RecurringBillClaimConflictReason? {
        if (occurrence.stage != RecurringBillOccurrenceStage.DUE_REMINDER ||
            !occurrence.autoPostEligible ||
            occurrence.isOverdueNoBackfill ||
            occurrence.scheduledDate != guard.today
        ) {
            return RecurringBillClaimConflictReason.NOT_ELIGIBLE
        }
        val plan = loadPlan(ledgerId, planId) ?: return RecurringBillClaimConflictReason.NOT_ELIGIBLE
        val revision = plan.current
        val fixed = revision.fixedAmount
        if (plan.currentRevision != guard.expectedPlanRevision ||
            revision.revision != guard.expectedPlanRevision ||
            revision.handlingMode != RecurringBillHandlingMode.AUTO_POST_AUTHORIZED ||
            !revision.autoPostAuthorized ||
            revision.paused ||
            revision.amountKind != RecurringBillAmountKind.FIXED ||
            fixed == null ||
            fixed.minorUnits != guard.expectedAmountMinor ||
            revision.currency.code != guard.expectedCurrencyCode ||
            revision.currency.precision != guard.expectedCurrencyPrecision ||
            revision.categoryId != guard.expectedCategoryId ||
            revision.paymentAccountId != guard.expectedPaymentAccountId
        ) {
            return RecurringBillClaimConflictReason.NOT_ELIGIBLE
        }
        if (loadClaim(ledgerId, planId, occurrenceKey) != null) {
            return RecurringBillClaimConflictReason.ALREADY_CLAIMED
        }
        if (loadActiveLinkForOccurrence(ledgerId, planId, occurrenceKey) != null) {
            return RecurringBillClaimConflictReason.ALREADY_LINKED
        }
        val pendingMatchCandidates =
            database.ledgerQueries
                .countRecurringBillPendingMatchCandidatesForPlan(
                    ledger_id = ledgerId.value,
                    plan_id = planId.value,
                    settled_review_prefix = RECURRING_BILL_SETTLED_IMPORT_REVIEW_PREFIX,
                ).executeAsOne()
        if (pendingMatchCandidates != 0L) {
            return RecurringBillClaimConflictReason.NOT_ELIGIBLE
        }
        return null
    }

    override fun settleRecurringBillOccurrenceClaim(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        claimId: String,
        transactionId: TransactionId,
        linkId: String,
        linkSource: RecurringBillOccurrenceLinkSource,
        matchCandidateId: String?,
        settledAt: Instant,
    ): Boolean =
        settleRecurringBillOccurrenceClaimAt(
            ledgerId = ledgerId,
            planId = planId,
            occurrenceKey = occurrenceKey,
            claimId = claimId,
            transactionId = transactionId,
            linkId = linkId,
            linkSource = linkSource,
            matchCandidateId = matchCandidateId,
            settledAt = settledAt.toString(),
        )

    internal fun settleRecurringBillOccurrenceClaimAt(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        claimId: String,
        transactionId: TransactionId,
        linkId: String,
        linkSource: RecurringBillOccurrenceLinkSource,
        matchCandidateId: String?,
        settledAt: String,
    ): Boolean {
        database.ledgerQueries.settleRecurringBillOccurrenceClaim(
            transaction_id = transactionId.value,
            updated_at = settledAt,
            ledger_id = ledgerId.value,
            claim_id = claimId,
        )
        if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) return false
        database.ledgerQueries.linkRecurringBillOccurrenceStage(
            updated_at = settledAt,
            ledger_id = ledgerId.value,
            plan_id = planId.value,
            occurrence_key = occurrenceKey.value,
        )
        if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) return false
        database.ledgerQueries.insertRecurringBillOccurrenceLink(
            ledger_id = ledgerId.value,
            link_id = linkId,
            plan_id = planId.value,
            occurrence_key = occurrenceKey.value,
            transaction_id = transactionId.value,
            link_source = linkSource.name,
            match_candidate_id = matchCandidateId,
            linked_at = settledAt,
        )
        if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) return false
        if (matchCandidateId != null) {
            database.ledgerQueries.updateRecurringBillMatchCandidateTransaction(
                transaction_id = transactionId.value,
                ledger_id = ledgerId.value,
                candidate_id = matchCandidateId,
            )
            if (database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() != 1L) return false
        }
        return true
    }

    override fun deleteRecurringBillOccurrenceClaim(
        ledgerId: LedgerId,
        claimId: String,
    ): Boolean {
        database.ledgerQueries.deleteRecurringBillOccurrenceClaim(
            ledger_id = ledgerId.value,
            claim_id = claimId,
        )
        return database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() == 1L
    }

    override fun loadActiveLinkForOccurrence(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillOccurrenceLinkRecord? =
        database.ledgerQueries
            .selectRecurringBillOccurrenceActiveLink(
                ledger_id = ledgerId.value,
                plan_id = planId.value,
                occurrence_key = occurrenceKey.value,
            ) { ledger_id, link_id, plan_id, occurrence_key, transaction_id, link_state, link_source, match_candidate_id, linked_at, revoked_at ->
                linkRecord(
                    ledger_id,
                    link_id,
                    plan_id,
                    occurrence_key,
                    transaction_id,
                    link_state,
                    link_source,
                    match_candidate_id,
                    linked_at,
                    revoked_at,
                )
            }.executeAsOneOrNull()

    override fun loadActiveLinkForTransaction(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): RecurringBillOccurrenceLinkRecord? =
        database.ledgerQueries
            .selectRecurringBillTransactionActiveLink(
                ledger_id = ledgerId.value,
                transaction_id = transactionId.value,
            ) { ledger_id, link_id, plan_id, occurrence_key, transaction_id, link_state, link_source, match_candidate_id, linked_at, revoked_at ->
                linkRecord(
                    ledger_id,
                    link_id,
                    plan_id,
                    occurrence_key,
                    transaction_id,
                    link_state,
                    link_source,
                    match_candidate_id,
                    linked_at,
                    revoked_at,
                )
            }.executeAsOneOrNull()

    override fun loadLinksForOccurrence(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): List<RecurringBillOccurrenceLinkRecord> =
        database.ledgerQueries
            .selectRecurringBillOccurrenceLinks(
                ledger_id = ledgerId.value,
                plan_id = planId.value,
                occurrence_key = occurrenceKey.value,
            ) { ledger_id, link_id, plan_id, occurrence_key, transaction_id, link_state, link_source, match_candidate_id, linked_at, revoked_at ->
                linkRecord(
                    ledger_id,
                    link_id,
                    plan_id,
                    occurrence_key,
                    transaction_id,
                    link_state,
                    link_source,
                    match_candidate_id,
                    linked_at,
                    revoked_at,
                )
            }.executeAsList()

    override fun loadLink(
        ledgerId: LedgerId,
        linkId: String,
    ): RecurringBillOccurrenceLinkRecord? =
        database.ledgerQueries
            .selectRecurringBillLink(ledger_id = ledgerId.value, link_id = linkId) {
                ledger_id,
                link_id,
                plan_id,
                occurrence_key,
                transaction_id,
                link_state,
                link_source,
                match_candidate_id,
                linked_at,
                revoked_at,
                ->
                linkRecord(
                    ledger_id,
                    link_id,
                    plan_id,
                    occurrence_key,
                    transaction_id,
                    link_state,
                    link_source,
                    match_candidate_id,
                    linked_at,
                    revoked_at,
                )
            }.executeAsOneOrNull()

    private fun linkRecord(
        ledger_id: String,
        linkId: String,
        plan_id: String,
        occurrenceKey: String,
        transaction_id: String,
        linkState: String,
        linkSource: String,
        matchCandidateId: String?,
        linkedAt: String,
        revokedAt: String?,
    ): RecurringBillOccurrenceLinkRecord =
        RecurringBillOccurrenceLinkRecord(
            ledgerId = LedgerId(ledger_id),
            linkId = linkId,
            planId = RecurringBillPlanId(plan_id),
            occurrenceKey = occurrenceKey,
            transactionId = TransactionId(transaction_id),
            state = RecurringBillOccurrenceLinkState.valueOf(linkState),
            source = RecurringBillOccurrenceLinkSource.valueOf(linkSource),
            matchCandidateId = matchCandidateId,
            linkedAt = Instant.parse(linkedAt),
            revokedAt = revokedAt?.let(Instant::parse),
        )

    override fun revokeLink(
        ledgerId: LedgerId,
        linkId: String,
        revokedAt: Instant,
    ): Boolean {
        database.ledgerQueries.revokeRecurringBillLink(
            revoked_at = revokedAt.toString(),
            ledger_id = ledgerId.value,
            link_id = linkId,
        )
        return database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() == 1L
    }

    override fun loadMatchCandidate(
        ledgerId: LedgerId,
        candidateId: String,
    ): RecurringBillMatchCandidateRecord? =
        database.ledgerQueries
            .selectRecurringBillMatchCandidate(ledger_id = ledgerId.value, candidate_id = candidateId) {
                ledger_id,
                candidate_id,
                plan_id,
                occurrence_key,
                transaction_id,
                import_candidate_id,
                evidence_kind,
                state,
                evidence_ref,
                created_at,
                decided_at,
                ->
                candidateRecord(
                    ledger_id,
                    candidate_id,
                    plan_id,
                    occurrence_key,
                    transaction_id,
                    import_candidate_id,
                    evidence_kind,
                    state,
                    evidence_ref,
                    created_at,
                    decided_at,
                )
            }.executeAsOneOrNull()

    override fun loadMatchCandidatesForOccurrence(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): List<RecurringBillMatchCandidateRecord> =
        database.ledgerQueries
            .selectRecurringBillMatchCandidatesForOccurrence(
                ledger_id = ledgerId.value,
                plan_id = planId.value,
                occurrence_key = occurrenceKey.value,
            ) {
                ledger_id,
                candidate_id,
                plan_id,
                occurrence_key,
                transaction_id,
                import_candidate_id,
                evidence_kind,
                state,
                evidence_ref,
                created_at,
                decided_at,
                ->
                candidateRecord(
                    ledger_id,
                    candidate_id,
                    plan_id,
                    occurrence_key,
                    transaction_id,
                    import_candidate_id,
                    evidence_kind,
                    state,
                    evidence_ref,
                    created_at,
                    decided_at,
                )
            }.executeAsList()
            .filter { candidate -> !candidate.isSettledImportReview || settledReviewIsCurrent(candidate) }

    /**
     * A settled import review belongs to the currently linked transaction version and an
     * unresolved source. Actual reconciliation resolves the source without pretending to
     * accept a recurring occurrence claim. If reconciliation is revoked, review can reappear.
     */
    private fun settledReviewIsCurrent(candidate: RecurringBillMatchCandidateRecord): Boolean {
        val importCandidateId = candidate.importCandidateId ?: return false
        val source =
            database.ledgerQueries.selectImportCandidateCurrentStatus(candidate.ledgerId.value, importCandidateId).executeAsOneOrNull()
                ?: return false
        if (source.status != "pending_confirmation" && source.status != "incomplete") return false
        if (database.ledgerQueries.hasConfirmedDuplicateForSource(candidate.ledgerId.value, source.source_id).executeAsOne()) {
            return false
        }
        val evidenceId =
            database.ledgerQueries.selectImportEvidenceForSource(candidate.ledgerId.value, source.source_id).executeAsOneOrNull()
                ?: return false
        if (database.ledgerQueries
                .selectP408ActiveLinksForEvidence(candidate.ledgerId.value, evidenceId)
                .executeAsList()
                .isNotEmpty()
        ) {
            return false
        }
        val key = RecurringBillOccurrenceKey.parse(candidate.occurrenceKey) ?: return false
        val link = loadActiveLinkForOccurrence(candidate.ledgerId, candidate.planId, key) ?: return false
        if (link.transactionId != candidate.transactionId || !isTransactionEffective(candidate.ledgerId, link.transactionId)) return false
        val version =
            database.ledgerQueries.selectCurrentVersionIdForTransaction(candidate.ledgerId.value, link.transactionId.value).executeAsOneOrNull()
                ?: return false
        val token = candidate.evidenceRef ?: return false
        if (!token.endsWith(settledImportReviewSuffix(link.linkId, link.transactionId.value, version))) return false
        val route =
            database.ledgerQueries.selectImportLatestRouteRevision(candidate.ledgerId.value, importCandidateId).executeAsOneOrNull()
        val routeKind = route?.route_kind ?: SETTLED_IMPORT_LEGACY_ROUTE
        if (route != null) {
            if (routeKind != "ordinary_expense" && routeKind != "ordinary_income") return false
            val funding = route.funding_account_id ?: return false
            if (!token.endsWith(settledImportReviewSuffix(routeKind, funding, link.linkId, link.transactionId.value, version))) {
                return false
            }
        } else {
            // An appended route is the confirm authority. The pre-route draft is advisory
            // and may legitimately still contain an older account after a route revision.
            val draft =
                database.ledgerQueries.selectImportDecisionDraft(candidate.ledgerId.value, importCandidateId).executeAsOneOrNull()
            if (draft != null) {
                if (draft.decision_shape != "ordinary_flow") return false
                val funding = draft.funding_account_id ?: return false
                if (!token.endsWith(settledImportReviewSuffix(routeKind, funding, link.linkId, link.transactionId.value, version))) {
                    return false
                }
            }
        }
        return true
    }

    override fun loadAcceptedMatchCandidateForImport(
        ledgerId: LedgerId,
        importCandidateId: String,
    ): RecurringBillMatchCandidateRecord? =
        database.ledgerQueries
            .selectRecurringBillAcceptedMatchCandidateForImport(
                ledger_id = ledgerId.value,
                import_candidate_id = importCandidateId,
            ) {
                ledger_id,
                candidate_id,
                plan_id,
                occurrence_key,
                transaction_id,
                import_candidate_id,
                evidence_kind,
                state,
                evidence_ref,
                created_at,
                decided_at,
                ->
                candidateRecord(
                    ledger_id,
                    candidate_id,
                    plan_id,
                    occurrence_key,
                    transaction_id,
                    import_candidate_id,
                    evidence_kind,
                    state,
                    evidence_ref,
                    created_at,
                    decided_at,
                )
            }.executeAsOneOrNull()

    private fun candidateRecord(
        ledger_id: String,
        candidateId: String,
        plan_id: String,
        occurrenceKey: String,
        transactionId: String?,
        importCandidateId: String?,
        evidenceKind: String,
        state: String,
        evidenceRef: String?,
        createdAt: String,
        decidedAt: String?,
    ): RecurringBillMatchCandidateRecord =
        RecurringBillMatchCandidateRecord(
            ledgerId = LedgerId(ledger_id),
            candidateId = candidateId,
            planId = RecurringBillPlanId(plan_id),
            occurrenceKey = occurrenceKey,
            transactionId = transactionId?.let(::TransactionId),
            importCandidateId = importCandidateId,
            evidenceKind = RecurringBillEvidenceKind.valueOf(evidenceKind),
            state = RecurringBillMatchCandidateState.valueOf(state),
            evidenceRef = evidenceRef,
            createdAt = Instant.parse(createdAt),
            decidedAt = decidedAt?.let(Instant::parse),
        )

    override fun insertMatchCandidate(candidate: RecurringBillMatchCandidateRecord) {
        database.ledgerQueries.insertRecurringBillMatchCandidate(
            ledger_id = candidate.ledgerId.value,
            candidate_id = candidate.candidateId,
            plan_id = candidate.planId.value,
            occurrence_key = candidate.occurrenceKey,
            transaction_id = candidate.transactionId?.value,
            import_candidate_id = candidate.importCandidateId,
            evidence_kind = candidate.evidenceKind.name,
            state = candidate.state.name,
            evidence_ref = candidate.evidenceRef,
            created_at = candidate.createdAt.toString(),
            decided_at = candidate.decidedAt?.toString(),
        )
    }

    override fun updateMatchCandidateState(
        ledgerId: LedgerId,
        candidateId: String,
        state: RecurringBillMatchCandidateState,
        decidedAt: Instant,
        transactionId: TransactionId?,
    ): Boolean {
        database.ledgerQueries.updateRecurringBillMatchCandidateState(
            state = state.name,
            decided_at = decidedAt.toString(),
            transaction_id = transactionId?.value,
            ledger_id = ledgerId.value,
            candidate_id = candidateId,
        )
        return database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() == 1L
    }

    override fun rejectPendingMatchCandidates(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        decidedAt: Instant,
    ): Boolean {
        database.ledgerQueries.rejectRecurringBillMatchCandidatesForOccurrence(
            decided_at = decidedAt.toString(),
            ledger_id = ledgerId.value,
            plan_id = planId.value,
            occurrence_key = occurrenceKey.value,
            settled_review_prefix = RECURRING_BILL_SETTLED_IMPORT_REVIEW_PREFIX,
        )
        return database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() >= 1L
    }

    override fun releaseRecurringBillMatchCandidates(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        transactionId: TransactionId,
        matchCandidateId: String?,
        decidedAt: Instant,
    ): Boolean {
        var changed = 0L
        if (matchCandidateId != null) {
            database.ledgerQueries.staleRecurringBillMatchCandidate(
                decided_at = decidedAt.toString(),
                ledger_id = ledgerId.value,
                candidate_id = matchCandidateId,
            )
            changed += database.ledgerQueries.lastStatementChangedRowCount().executeAsOne()
        }
        database.ledgerQueries.staleRecurringBillAcceptedMatchCandidatesForOccurrenceTransaction(
            decided_at = decidedAt.toString(),
            ledger_id = ledgerId.value,
            plan_id = planId.value,
            occurrence_key = occurrenceKey.value,
            transaction_id = transactionId.value,
        )
        changed += database.ledgerQueries.lastStatementChangedRowCount().executeAsOne()
        return changed > 0L
    }

    override fun staleRecurringBillMatchCandidatesForTransaction(
        ledgerId: LedgerId,
        transactionId: TransactionId,
        decidedAt: Instant,
    ): Boolean {
        database.ledgerQueries.staleRecurringBillMatchCandidatesForTransaction(
            decided_at = decidedAt.toString(),
            ledger_id = ledgerId.value,
            transaction_id = transactionId.value,
        )
        return database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() > 0L
    }

    override fun updateMatchCandidateTransaction(
        ledgerId: LedgerId,
        candidateId: String,
        transactionId: TransactionId,
    ): Boolean {
        database.ledgerQueries.updateRecurringBillMatchCandidateTransaction(
            transaction_id = transactionId.value,
            ledger_id = ledgerId.value,
            candidate_id = candidateId,
        )
        return database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() == 1L
    }

    override fun loadOpenDraft(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillDraftRecord? =
        database.ledgerQueries
            .selectRecurringBillOpenDraftForOccurrence(
                ledger_id = ledgerId.value,
                plan_id = planId.value,
                occurrence_key = occurrenceKey.value,
            ) { ledger_id, draft_id, plan_id, occurrence_key, request_id, amount_minor, currency_code, currency_precision, category_id, payment_account_id, occurred_at, note, draft_state, created_at, updated_at ->
                draftRecord(
                    ledger_id,
                    draft_id,
                    plan_id,
                    occurrence_key,
                    request_id,
                    amount_minor,
                    currency_code,
                    currency_precision,
                    category_id,
                    payment_account_id,
                    occurred_at,
                    note,
                    draft_state,
                    created_at,
                    updated_at,
                )
            }.executeAsOneOrNull()

    private fun draftRecord(
        ledger_id: String,
        draftId: String,
        plan_id: String,
        occurrenceKey: String,
        requestId: String,
        amountMinor: Long?,
        currencyCode: String,
        currencyPrecision: Long,
        categoryId: String,
        paymentAccountId: String,
        occurredAt: String,
        note: String,
        draftState: String,
        createdAt: String,
        updatedAt: String,
    ): RecurringBillDraftRecord =
        RecurringBillDraftRecord(
            ledgerId = LedgerId(ledger_id),
            draftId = draftId,
            planId = RecurringBillPlanId(plan_id),
            occurrenceKey = occurrenceKey,
            requestId = requestId,
            amountMinor = amountMinor,
            currency = CurrencyUnit(currencyCode, currencyPrecision.toInt()),
            categoryId = CategoryId(categoryId),
            paymentAccountId = AccountId(paymentAccountId),
            occurredAt = Instant.parse(occurredAt),
            note = note,
            state = RecurringBillDraftState.valueOf(draftState),
            createdAt = Instant.parse(createdAt),
            updatedAt = Instant.parse(updatedAt),
        )

    override fun insertDraft(draft: RecurringBillDraftRecord) {
        database.ledgerQueries.insertRecurringBillDraft(
            ledger_id = draft.ledgerId.value,
            draft_id = draft.draftId,
            plan_id = draft.planId.value,
            occurrence_key = draft.occurrenceKey,
            request_id = draft.requestId,
            amount_minor = draft.amountMinor,
            currency_code = draft.currency.code,
            currency_precision = draft.currency.precision.toLong(),
            category_id = draft.categoryId.value,
            payment_account_id = draft.paymentAccountId.value,
            occurred_at = draft.occurredAt.toString(),
            note = draft.note,
            draft_state = draft.state.name,
            created_at = draft.createdAt.toString(),
            updated_at = draft.updatedAt.toString(),
        )
    }

    override fun updateDraftState(
        ledgerId: LedgerId,
        draftId: String,
        state: RecurringBillDraftState,
        updatedAt: Instant,
    ): Boolean {
        database.ledgerQueries.updateRecurringBillDraftState(
            draft_state = state.name,
            updated_at = updatedAt.toString(),
            ledger_id = ledgerId.value,
            draft_id = draftId,
        )
        return database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() == 1L
    }

    override fun loadReminders(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): List<RecurringBillReminderRecord> =
        database.ledgerQueries
            .selectRecurringBillRemindersForOccurrence(
                ledger_id = ledgerId.value,
                plan_id = planId.value,
                occurrence_key = occurrenceKey.value,
            ) { ledger_id, reminder_id, plan_id, occurrence_key, reminded_at, acknowledged_at, created_at ->
                RecurringBillReminderRecord(
                    ledgerId = LedgerId(ledger_id),
                    reminderId = reminder_id,
                    planId = RecurringBillPlanId(plan_id),
                    occurrenceKey = occurrence_key,
                    remindedAt = Instant.parse(reminded_at),
                    acknowledgedAt = acknowledged_at?.let(Instant::parse),
                    createdAt = Instant.parse(created_at),
                )
            }.executeAsList()

    override fun insertReminder(reminder: RecurringBillReminderRecord) {
        database.ledgerQueries.insertRecurringBillReminder(
            ledger_id = reminder.ledgerId.value,
            reminder_id = reminder.reminderId,
            plan_id = reminder.planId.value,
            occurrence_key = reminder.occurrenceKey,
            reminded_at = reminder.remindedAt.toString(),
            acknowledged_at = reminder.acknowledgedAt?.toString(),
            created_at = reminder.createdAt.toString(),
        )
    }

    override fun loadAutoPostAttempt(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): RecurringBillAutoPostAttemptRecord? =
        database.ledgerQueries
            .selectRecurringBillAutoPostAttemptByOccurrence(
                ledger_id = ledgerId.value,
                plan_id = planId.value,
                occurrence_key = occurrenceKey.value,
            ) { ledger_id, attempt_id, plan_id, occurrence_key, request_id, plan_revision, state, transaction_id, created_at, updated_at ->
                attemptRecord(
                    ledger_id,
                    attempt_id,
                    plan_id,
                    occurrence_key,
                    request_id,
                    plan_revision,
                    state,
                    transaction_id,
                    created_at,
                    updated_at,
                )
            }.executeAsOneOrNull()

    private fun attemptRecord(
        ledger_id: String,
        attemptId: String,
        plan_id: String,
        occurrenceKey: String,
        requestId: String,
        planRevision: Long,
        state: String,
        transactionId: String?,
        createdAt: String,
        updatedAt: String,
    ): RecurringBillAutoPostAttemptRecord =
        RecurringBillAutoPostAttemptRecord(
            ledgerId = LedgerId(ledger_id),
            attemptId = attemptId,
            planId = RecurringBillPlanId(plan_id),
            occurrenceKey = occurrenceKey,
            requestId = requestId,
            planRevision = planRevision.toInt(),
            state = RecurringBillAutoPostAttemptState.valueOf(state),
            transactionId = transactionId?.let(::TransactionId),
            createdAt = Instant.parse(createdAt),
            updatedAt = Instant.parse(updatedAt),
        )

    override fun insertAutoPostAttempt(attempt: RecurringBillAutoPostAttemptRecord): Boolean {
        database.ledgerQueries.insertRecurringBillAutoPostAttempt(
            ledger_id = attempt.ledgerId.value,
            attempt_id = attempt.attemptId,
            plan_id = attempt.planId.value,
            occurrence_key = attempt.occurrenceKey,
            request_id = attempt.requestId,
            plan_revision = attempt.planRevision.toLong(),
            state = attempt.state.name,
            transaction_id = attempt.transactionId?.value,
            created_at = attempt.createdAt.toString(),
            updated_at = attempt.updatedAt.toString(),
        )
        return database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() == 1L
    }

    override fun updateAutoPostAttempt(
        ledgerId: LedgerId,
        attemptId: String,
        state: RecurringBillAutoPostAttemptState,
        transactionId: TransactionId?,
        updatedAt: Instant,
    ): Boolean {
        database.ledgerQueries.updateRecurringBillAutoPostAttempt(
            state = state.name,
            transaction_id = transactionId?.value,
            updated_at = updatedAt.toString(),
            ledger_id = ledgerId.value,
            attempt_id = attemptId,
        )
        return database.ledgerQueries.lastStatementChangedRowCount().executeAsOne() == 1L
    }

    override fun loadAutoPostReadiness(
        ledgerId: LedgerId,
        planId: RecurringBillPlanId,
    ): RecurringBillAutoPostReadiness {
        val plan = loadPlan(ledgerId, planId)
        val revision = plan?.current
        val fixedAmount = revision?.fixedAmount
        val fixedReady =
            revision != null &&
                revision.amountKind == RecurringBillAmountKind.FIXED &&
                fixedAmount != null &&
                fixedAmount.minorUnits > 0L
        val unresolvedClaims =
            database.ledgerQueries
                .countRecurringBillUnresolvedClaimsForPlan(
                    ledger_id = ledgerId.value,
                    plan_id = planId.value,
                ).executeAsOne()
        val pendingCandidates =
            database.ledgerQueries
                .countRecurringBillPendingMatchCandidatesForPlan(
                    ledger_id = ledgerId.value,
                    plan_id = planId.value,
                    settled_review_prefix = RECURRING_BILL_SETTLED_IMPORT_REVIEW_PREFIX,
                ).executeAsOne()
        return RecurringBillAutoPostReadiness(
            fixedAmountReady = fixedReady,
            crossEntryDedupeReady = unresolvedClaims == 0L,
            manualConflictReviewReady = pendingCandidates == 0L,
        )
    }

    override fun loadEffectiveTransactionPostings(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): List<RecurringBillTransactionPosting> =
        database.ledgerQueries
            .currentVersionPostingsForTransaction(ledgerId.value, transactionId.value) {
                _,
                _,
                account_id,
                amount_minor,
                currency_code,
                currency_precision,
                ->
                RecurringBillTransactionPosting(
                    accountId = account_id,
                    amountMinor = amount_minor,
                    currencyCode = currency_code,
                    currencyPrecision = currency_precision.toInt(),
                )
            }.executeAsList()

    override fun isTransactionEffective(
        ledgerId: LedgerId,
        transactionId: TransactionId,
    ): Boolean =
        database.ledgerQueries
            .transactionEffectiveState(ledgerId.value, transactionId.value)
            .executeAsOneOrNull() == 1L
}
