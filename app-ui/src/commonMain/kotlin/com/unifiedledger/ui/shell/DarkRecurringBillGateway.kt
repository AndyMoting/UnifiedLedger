package com.unifiedledger.ui.shell

import com.unifiedledger.application.RecurringBillAutoPostReadiness
import com.unifiedledger.application.RecurringBillOccurrenceView
import com.unifiedledger.application.RecurringBillPlanInput
import com.unifiedledger.application.RecurringBillPlanRecord
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.RecurringBillDate
import com.unifiedledger.domain.RecurringBillOccurrenceKey
import com.unifiedledger.domain.RecurringBillPlanId
import com.unifiedledger.domain.TransactionId

data class DarkRecurringBillPlanView(
    val plan: RecurringBillPlanRecord,
    val readiness: RecurringBillAutoPostReadiness,
)

data class DarkRecurringBillLoadedData(
    val ledgerId: LedgerId,
    val today: RecurringBillDate,
    val plans: List<DarkRecurringBillPlanView>,
    val occurrences: List<RecurringBillOccurrenceView>,
)

sealed interface DarkRecurringBillOverviewResult {
    data class Loaded(
        val data: DarkRecurringBillLoadedData,
    ) : DarkRecurringBillOverviewResult

    data class Unavailable(
        val message: String,
    ) : DarkRecurringBillOverviewResult
}

sealed interface DarkRecurringBillCommandOutcome {
    data class Applied(
        val message: String,
    ) : DarkRecurringBillCommandOutcome

    data class Rejected(
        val message: String,
    ) : DarkRecurringBillCommandOutcome

    data class Unavailable(
        val message: String,
    ) : DarkRecurringBillCommandOutcome
}

interface DarkRecurringBillGateway {
    val available: Boolean

    val defaultCurrency: CurrencyUnit?

    suspend fun loadOverview(): DarkRecurringBillOverviewResult

    suspend fun savePlan(
        input: RecurringBillPlanInput,
        expectedRevision: Int?,
    ): DarkRecurringBillCommandOutcome

    suspend fun setAutoPostAuthorization(
        planId: RecurringBillPlanId,
        expectedRevision: Int,
        authorized: Boolean,
    ): DarkRecurringBillCommandOutcome

    suspend fun refreshOccurrences(): DarkRecurringBillCommandOutcome

    suspend fun linkOccurrence(
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        transactionId: TransactionId,
        candidateId: String?,
    ): DarkRecurringBillCommandOutcome

    suspend fun unlinkOccurrence(linkId: String): DarkRecurringBillCommandOutcome

    suspend fun createDraft(
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): DarkRecurringBillCommandOutcome

    suspend fun skipOccurrence(
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): DarkRecurringBillCommandOutcome

    suspend fun acceptMatchCandidate(candidateId: String): DarkRecurringBillCommandOutcome

    suspend fun rejectMatchCandidate(candidateId: String): DarkRecurringBillCommandOutcome

    suspend fun rejectMatchCandidates(
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): DarkRecurringBillCommandOutcome

    suspend fun executeAutoPost(
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): DarkRecurringBillCommandOutcome

    suspend fun recheckAutoPost(
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): DarkRecurringBillCommandOutcome
}
