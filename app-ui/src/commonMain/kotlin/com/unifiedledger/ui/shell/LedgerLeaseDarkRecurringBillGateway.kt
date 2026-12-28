package com.unifiedledger.ui.shell

import com.unifiedledger.application.LinkRecurringBillOccurrenceRequest
import com.unifiedledger.application.RecurringBillAutoPostResult
import com.unifiedledger.application.RecurringBillFailure
import com.unifiedledger.application.RecurringBillOperationResult
import com.unifiedledger.application.RecurringBillOperations
import com.unifiedledger.application.RecurringBillPlanInput
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.domain.RecurringBillOccurrenceKey
import com.unifiedledger.domain.RecurringBillPlanId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class LedgerLeaseDarkRecurringBillGateway(
    private val leaseScope: LedgerLeaseScope,
    private val onWriteSuccess: () -> Unit,
) : DarkRecurringBillGateway {
    override val available: Boolean
        get() = leaseScope.probe { facade -> facade.recurringBills != null } == true

    override val defaultCurrency: CurrencyUnit?
        get() = leaseScope.probe { facade -> facade.currency }

    override suspend fun loadOverview(): DarkRecurringBillOverviewResult =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedCurrentGraphRead { facade, generation ->
                            if (!leaseScope.isCurrentGeneration(generation)) {
                                DarkRecurringBillOverviewResult.Unavailable(NOT_READY_MESSAGE)
                            } else {
                                loadOverviewInLease(facade)
                            }
                        }
                ) {
                    is LeaseOutcome.Completed ->
                        if (leaseScope.isCurrentGeneration(outcome.generation)) {
                            outcome.value
                        } else {
                            DarkRecurringBillOverviewResult.Unavailable(GENERATION_CHANGED_MESSAGE)
                        }
                    LeaseOutcome.NotReady -> DarkRecurringBillOverviewResult.Unavailable(NOT_READY_MESSAGE)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                DarkRecurringBillOverviewResult.Unavailable(LOAD_UNAVAILABLE_MESSAGE)
            }
        }

    private fun loadOverviewInLease(facade: com.unifiedledger.ui.P503LedgerFacade): DarkRecurringBillOverviewResult {
        val operations = facade.recurringBills ?: return DarkRecurringBillOverviewResult.Unavailable(NOT_READY_MESSAGE)
        val overview = operations.overview(facade.ledgerId)
        val plans =
            overview.plans.map { plan ->
                DarkRecurringBillPlanView(
                    plan = plan,
                    readiness = operations.store.loadAutoPostReadiness(facade.ledgerId, plan.planId),
                )
            }
        return DarkRecurringBillOverviewResult.Loaded(
            DarkRecurringBillLoadedData(
                ledgerId = facade.ledgerId,
                today = operations.today(),
                plans = plans,
                occurrences = overview.occurrences,
            ),
        )
    }

    override suspend fun savePlan(
        input: RecurringBillPlanInput,
        expectedRevision: Int?,
    ): DarkRecurringBillCommandOutcome =
        runWrite(SAVE_UNAVAILABLE_MESSAGE) { operations, ledgerId ->
            val request = input.copy(ledgerId = ledgerId)
            val result =
                if (expectedRevision == null) {
                    operations.createPlan(request)
                } else {
                    operations.updatePlan(request, expectedRevision)
                }
            when (result) {
                is RecurringBillOperationResult.Rejected ->
                    DarkRecurringBillCommandOutcome.Rejected(darkRecurringBillFailureMessage(result.failure))
                is RecurringBillOperationResult.Success -> {
                    // F02: reconcile the plan's occurrences inside the same write lease right after
                    // the plan save, so an anchor edit (e.g. 15 -> 20) reschedules/supersedes the old
                    // occurrence immediately instead of leaving a stale actionable row until the
                    // user separately refreshes.
                    val refreshed =
                        try {
                            val today = operations.today()
                            val (windowStart, windowEnd) = darkRecurringBillWindow(today)
                            operations.refreshOccurrences(
                                ledgerId = ledgerId,
                                planId = result.value.planId,
                                windowStart = windowStart,
                                windowEnd = windowEnd,
                                today = today,
                            )
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            null
                        }
                    when (refreshed) {
                        is RecurringBillOperationResult.Success ->
                            DarkRecurringBillCommandOutcome.Applied("计划已保存")
                        is RecurringBillOperationResult.Rejected ->
                            DarkRecurringBillCommandOutcome.Rejected(
                                SAVE_REFRESH_REQUIRED_MESSAGE + "（" + darkRecurringBillFailureMessage(refreshed.failure) + "）",
                            )
                        null -> DarkRecurringBillCommandOutcome.Rejected(SAVE_REFRESH_REQUIRED_MESSAGE)
                    }
                }
            }
        }

    override suspend fun setAutoPostAuthorization(
        planId: RecurringBillPlanId,
        expectedRevision: Int,
        authorized: Boolean,
    ): DarkRecurringBillCommandOutcome =
        runWrite(SAVE_UNAVAILABLE_MESSAGE) { operations, ledgerId ->
            operations
                .setAutoPostAuthorization(ledgerId, planId, expectedRevision, authorized)
                .toCommandOutcome(if (authorized) "已开启自动记账授权" else "已关闭自动记账授权")
        }

    override suspend fun refreshOccurrences(): DarkRecurringBillCommandOutcome =
        runWrite(REFRESH_UNAVAILABLE_MESSAGE) { operations, ledgerId ->
            val overview = operations.overview(ledgerId)
            val today = operations.today()
            val (windowStart, windowEnd) = darkRecurringBillWindow(today)
            var failure: RecurringBillFailure? = null
            for (plan in overview.plans) {
                val result =
                    operations.refreshOccurrences(
                        ledgerId = ledgerId,
                        planId = plan.planId,
                        windowStart = windowStart,
                        windowEnd = windowEnd,
                        today = today,
                    )
                if (result is RecurringBillOperationResult.Rejected && failure == null) {
                    failure = result.failure
                }
            }
            val rejected = failure
            if (rejected != null) {
                DarkRecurringBillCommandOutcome.Rejected(darkRecurringBillFailureMessage(rejected))
            } else {
                DarkRecurringBillCommandOutcome.Applied("已刷新周期账单")
            }
        }

    override suspend fun linkOccurrence(
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
        transactionId: TransactionId,
        candidateId: String?,
    ): DarkRecurringBillCommandOutcome =
        runWrite(LINK_UNAVAILABLE_MESSAGE) { operations, ledgerId ->
            operations
                .linkOccurrence(
                    LinkRecurringBillOccurrenceRequest(
                        ledgerId = ledgerId,
                        planId = planId,
                        occurrenceKey = occurrenceKey,
                        transactionId = transactionId,
                        matchCandidateId = candidateId,
                    ),
                ).toCommandOutcome("已关联这一笔")
        }

    override suspend fun unlinkOccurrence(linkId: String): DarkRecurringBillCommandOutcome =
        runWrite(LINK_UNAVAILABLE_MESSAGE) { operations, ledgerId ->
            operations.unlinkOccurrence(ledgerId, linkId).toCommandOutcome("已取消关联")
        }

    override suspend fun createDraft(
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): DarkRecurringBillCommandOutcome =
        runWrite(DRAFT_UNAVAILABLE_MESSAGE) { operations, ledgerId ->
            operations
                .createDraft(
                    ledgerId = ledgerId,
                    planId = planId,
                    occurrenceKey = occurrenceKey,
                    draftId = "recurring-bill-draft:v1:" + occurrenceKey.value,
                ).toCommandOutcome("草稿已生成")
        }

    override suspend fun skipOccurrence(
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): DarkRecurringBillCommandOutcome =
        runWrite(SKIP_UNAVAILABLE_MESSAGE) { operations, ledgerId ->
            operations.skipOccurrence(ledgerId, planId, occurrenceKey).toCommandOutcome("已跳过本期")
        }

    override suspend fun acceptMatchCandidate(candidateId: String): DarkRecurringBillCommandOutcome =
        runWrite(REVIEW_UNAVAILABLE_MESSAGE) { operations, ledgerId ->
            operations.acceptMatchCandidate(ledgerId, candidateId).toCommandOutcome("候选已确认")
        }

    override suspend fun rejectMatchCandidate(candidateId: String): DarkRecurringBillCommandOutcome =
        runWrite(REVIEW_UNAVAILABLE_MESSAGE) { operations, ledgerId ->
            operations.rejectMatchCandidate(ledgerId, candidateId).toCommandOutcome("已标记都不是")
        }

    override suspend fun rejectMatchCandidates(
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): DarkRecurringBillCommandOutcome =
        runWrite(REVIEW_UNAVAILABLE_MESSAGE) { operations, ledgerId ->
            operations
                .rejectMatchCandidatesForOccurrence(ledgerId, planId, occurrenceKey)
                .toCommandOutcome("已标记都不是")
        }

    override suspend fun executeAutoPost(
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): DarkRecurringBillCommandOutcome =
        runWrite(AUTO_POST_UNAVAILABLE_MESSAGE) { operations, ledgerId ->
            operations.executeAutoPost(ledgerId, planId, occurrenceKey).toCommandOutcome()
        }

    override suspend fun recheckAutoPost(
        planId: RecurringBillPlanId,
        occurrenceKey: RecurringBillOccurrenceKey,
    ): DarkRecurringBillCommandOutcome =
        runWrite(AUTO_POST_UNAVAILABLE_MESSAGE) { operations, ledgerId ->
            operations.recheckAutoPost(ledgerId, planId, occurrenceKey).toCommandOutcome()
        }

    private suspend fun runWrite(
        unavailableMessage: String,
        action: (RecurringBillOperations, LedgerId) -> DarkRecurringBillCommandOutcome,
    ): DarkRecurringBillCommandOutcome {
        val outcome =
            withContext(Dispatchers.IO) {
                try {
                    when (
                        val leased =
                            leaseScope.leasedCurrentGraph { facade, generation ->
                                if (!leaseScope.isCurrentGeneration(generation)) {
                                    DarkRecurringBillCommandOutcome.Unavailable(NOT_READY_MESSAGE)
                                } else {
                                    val operations =
                                        facade.recurringBills
                                            ?: return@leasedCurrentGraph DarkRecurringBillCommandOutcome.Unavailable(
                                                NOT_READY_MESSAGE,
                                            )
                                    action(operations, facade.ledgerId)
                                }
                            }
                    ) {
                        is LeaseOutcome.Completed ->
                            if (leaseScope.isCurrentGeneration(leased.generation)) {
                                leased.value
                            } else {
                                DarkRecurringBillCommandOutcome.Unavailable(GENERATION_CHANGED_MESSAGE)
                            }
                        LeaseOutcome.NotReady -> DarkRecurringBillCommandOutcome.Unavailable(NOT_READY_MESSAGE)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    DarkRecurringBillCommandOutcome.Unavailable(unavailableMessage)
                }
            }
        if (outcome is DarkRecurringBillCommandOutcome.Applied) onWriteSuccess()
        return outcome
    }

    private fun <T> RecurringBillOperationResult<T>.toCommandOutcome(successMessage: String): DarkRecurringBillCommandOutcome =
        when (this) {
            is RecurringBillOperationResult.Success -> DarkRecurringBillCommandOutcome.Applied(successMessage)
            is RecurringBillOperationResult.Rejected ->
                DarkRecurringBillCommandOutcome.Rejected(darkRecurringBillFailureMessage(failure))
        }

    private fun RecurringBillAutoPostResult.toCommandOutcome(): DarkRecurringBillCommandOutcome =
        when (this) {
            is RecurringBillAutoPostResult.Committed ->
                DarkRecurringBillCommandOutcome.Applied(if (recovered) "已核对到入账记录" else "自动记账已入账")
            is RecurringBillAutoPostResult.FrozenUnknownCommit ->
                DarkRecurringBillCommandOutcome.Rejected("入账状态未知，已冻结本期并停止自动重试；请核对原请求")
            is RecurringBillAutoPostResult.ClaimConflict ->
                DarkRecurringBillCommandOutcome.Rejected("本期已被其他记录占用，未重复入账")
            is RecurringBillAutoPostResult.Rejected ->
                DarkRecurringBillCommandOutcome.Rejected(darkRecurringBillFailureMessage(failure))
        }

    private companion object {
        const val NOT_READY_MESSAGE = "账本尚未就绪，请稍后再试"
        const val GENERATION_CHANGED_MESSAGE = "账本已切换，请刷新后再试"
        const val LOAD_UNAVAILABLE_MESSAGE = "读取周期账单失败，请稍后再试"
        const val SAVE_UNAVAILABLE_MESSAGE = "保存周期计划失败，请稍后再试"
        const val SAVE_REFRESH_REQUIRED_MESSAGE = "计划已保存，但周期实例刷新未完成，请稍后点击刷新周期账单重试"
        const val REFRESH_UNAVAILABLE_MESSAGE = "刷新周期账单失败，请稍后再试"
        const val LINK_UNAVAILABLE_MESSAGE = "关联周期账单失败，请稍后再试"
        const val DRAFT_UNAVAILABLE_MESSAGE = "生成草稿失败，请稍后再试"
        const val SKIP_UNAVAILABLE_MESSAGE = "跳过本期失败，请稍后再试"
        const val REVIEW_UNAVAILABLE_MESSAGE = "处理候选匹配失败，请稍后再试"
        const val AUTO_POST_UNAVAILABLE_MESSAGE = "自动记账失败，请稍后再试"
    }
}
