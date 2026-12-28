package com.unifiedledger.ui.shell

import com.unifiedledger.application.CounterpartyCommandResult
import com.unifiedledger.application.ManualLendingCommitResolution
import com.unifiedledger.application.ManualLendingRequestSnapshot
import com.unifiedledger.application.ManualRefundCandidatesResult
import com.unifiedledger.application.ManualRefundReceiptCommitResolution
import com.unifiedledger.application.QuickEntryOneTapOutcome
import com.unifiedledger.application.QuickEntryOneTapRecheckOutcome
import com.unifiedledger.application.QuickEntryTemplateDraft
import com.unifiedledger.application.QuickEntryTemplateSaveResult
import com.unifiedledger.application.RequestId
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import com.unifiedledger.ui.P503LedgerFacade
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile

class LedgerLeaseDarkEntryGateway(
    private val leaseScope: LedgerLeaseScope,
    private val onWriteSuccess: () -> Unit,
) : DarkEntryGateway {
    private data class CachedEntryOptions(
        val generation: Int,
        val ledgerId: LedgerId?,
        val options: DarkEntryOptions,
    )

    @Volatile
    private var cachedOptions: CachedEntryOptions? = null

    override val refundEntryAvailable: Boolean
        get() =
            leaseScope.probe { facade ->
                facade.readManualRefundCandidates != null &&
                    facade.submitEntry?.hasRefundDelegate == true &&
                    facade.resolveManualRefundCommitStatus != null
            } == true

    override val currentLedgerId: LedgerId?
        get() = runCatching { leaseScope.ledgerId }.getOrNull()

    override fun peekCachedOptions(): DarkEntryOptions? {
        val cached = cachedOptions ?: return null
        if (!leaseScope.isCurrentGeneration(cached.generation)) {
            cachedOptions = null
            return null
        }
        val currentId = currentLedgerId
        if (currentId != null && cached.ledgerId != currentId) {
            cachedOptions = null
            return null
        }
        return cached.options
    }

    override suspend fun prewarmOptions() {
        try {
            loadOptions()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Prewarm is best-effort; foreground open falls back to normal loadOptions().
        }
    }

    override fun invalidateOptionsCache() {
        cachedOptions = null
    }

    override suspend fun loadOptions(): DarkEntryOptionsResult {
        val outcome =
            try {
                withContext(Dispatchers.IO) {
                    leaseScope.leasedCurrentGraphSuspend { facade, generation ->
                        if (!leaseScope.isCurrentGeneration(generation)) {
                            DarkEntryOptionsResult.Unavailable(NOT_READY_MESSAGE)
                        } else {
                            readOptions(leaseScope, facade, generation)
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return DarkEntryOptionsResult.Unavailable("暂时读不到账户和分类，请稍后再试")
            }
        return when (outcome) {
            is LeaseOutcome.Completed ->
                if (leaseScope.isCurrentGeneration(outcome.generation)) {
                    val value = outcome.value
                    if (value is DarkEntryOptionsResult.Loaded) {
                        cachedOptions = CachedEntryOptions(outcome.generation, value.options.ledgerId, value.options)
                    }
                    value
                } else {
                    cachedOptions = null
                    DarkEntryOptionsResult.Unavailable(NOT_READY_MESSAGE)
                }
            LeaseOutcome.NotReady -> DarkEntryOptionsResult.Unavailable(NOT_READY_MESSAGE)
        }
    }

    override suspend fun submit(request: DarkEntrySubmitRequest): DarkEntrySubmitResult {
        if (request is DarkEntrySubmitRequest.Transfer && request.sourceAccountId == request.destinationAccountId) {
            return DarkEntrySubmitResult.Rejected("转出和转入账户不能是同一个")
        }
        if (request is DarkEntrySubmitRequest.Refund ||
            request is DarkEntrySubmitRequest.Lend ||
            request is DarkEntrySubmitRequest.Collect
        ) {
            return when (val prepared = prepareSubmission(request)) {
                is DarkEntryPrepareOutcome.Prepared ->
                    executePreparedSubmission(prepared.submission, DarkEntryDispatchTracker())
                is DarkEntryPrepareOutcome.Rejected -> DarkEntrySubmitResult.Rejected(prepared.message)
                DarkEntryPrepareOutcome.Fallback -> DarkEntrySubmitResult.Rejected(NOT_READY_MESSAGE)
            }
        }
        val result = submitPlain(request)
        if (result == DarkEntrySubmitResult.Success) {
            invalidateOptionsCache()
            onWriteSuccess()
        }
        return result
    }

    override suspend fun prepareSubmission(request: DarkEntrySubmitRequest): DarkEntryPrepareOutcome {
        if (request !is DarkEntrySubmitRequest.Refund &&
            request !is DarkEntrySubmitRequest.Lend &&
            request !is DarkEntrySubmitRequest.Collect
        ) {
            return DarkEntryPrepareOutcome.Fallback
        }
        val outcome =
            try {
                withContext(Dispatchers.IO) {
                    leaseScope.leasedCurrentGraph { facade, generation ->
                        if (!leaseScope.isCurrentGeneration(generation)) {
                            DarkEntryPrepareOutcome.Rejected(NOT_READY_MESSAGE)
                        } else {
                            prepareInLease(facade, generation, request)
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return DarkEntryPrepareOutcome.Rejected("这笔账没有保存成功，请稍后再试")
            }
        return when (outcome) {
            is LeaseOutcome.Completed ->
                if (leaseScope.isCurrentGeneration(outcome.generation)) {
                    outcome.value
                } else {
                    DarkEntryPrepareOutcome.Rejected(NOT_READY_MESSAGE)
                }
            LeaseOutcome.NotReady -> DarkEntryPrepareOutcome.Rejected(NOT_READY_MESSAGE)
        }
    }

    override suspend fun executePreparedSubmission(
        prepared: DarkEntryPreparedSubmission,
        tracker: DarkEntryDispatchTracker,
    ): DarkEntrySubmitResult {
        val write =
            prepared.write
                ?: return DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
        tracker.markWaitingForLease()
        val outcome =
            try {
                withContext(Dispatchers.IO) {
                    leaseScope.leasedCurrentGraph { facade, generation ->
                        val sameGraph =
                            leaseScope.isCurrentGeneration(generation) &&
                                (prepared.generation == null || prepared.generation == generation) &&
                                facade.ledgerId == prepared.ledgerId
                        if (!sameGraph) {
                            LeasePreparedOutcome.StaleBeforeDispatch
                        } else {
                            tracker.markValidated()
                            LeasePreparedOutcome.Completed(
                                generation = generation,
                                result = executePreparedWrite(facade, prepared, write, tracker),
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return if (tracker.dispatched) {
                    DarkEntrySubmitResult.UnknownCommit(UNKNOWN_COMMIT_MESSAGE, prepared.frozen)
                } else {
                    DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
                }
            }
        val landed =
            when (outcome) {
                is LeaseOutcome.Completed -> outcome.value
                LeaseOutcome.NotReady -> LeasePreparedOutcome.StaleBeforeDispatch
            }
        return when (landed) {
            LeasePreparedOutcome.StaleBeforeDispatch ->
                if (tracker.dispatched) {
                    DarkEntrySubmitResult.UnknownCommit(UNKNOWN_COMMIT_MESSAGE, prepared.frozen)
                } else {
                    DarkEntrySubmitResult.Rejected(NOT_READY_MESSAGE)
                }
            is LeasePreparedOutcome.Completed -> {
                if (!leaseScope.isCurrentGeneration(landed.generation)) {
                    if (tracker.dispatched) {
                        DarkEntrySubmitResult.UnknownCommit(UNKNOWN_COMMIT_MESSAGE, prepared.frozen)
                    } else {
                        DarkEntrySubmitResult.Rejected(NOT_READY_MESSAGE)
                    }
                } else {
                    if (landed.result == DarkEntrySubmitResult.Success) {
                        invalidateOptionsCache()
                        onWriteSuccess()
                    }
                    landed.result
                }
            }
        }
    }

    override suspend fun loadRefundCandidates(
        pageSize: Int,
        pageOffset: Int,
    ): ManualRefundCandidatesResult {
        if (pageSize <= 0 || pageOffset < 0) return ManualRefundCandidatesResult.Unavailable
        return leasedRead(
            notReady = { ManualRefundCandidatesResult.Unavailable },
            failed = { ManualRefundCandidatesResult.Unavailable },
        ) { facade, _ ->
            val port =
                facade.readManualRefundCandidates
                    ?: return@leasedRead ManualRefundCandidatesResult.Unavailable
            port.readPage(facade.ledgerId, pageSize, pageOffset)
        }
    }

    override suspend fun recheckRefund(
        requestId: RequestId,
        attemptedFingerprint: String,
    ): DarkEntryRecheckResult {
        val result =
            leasedRead(
                notReady = { DarkEntryRecheckResult.Unavailable },
                failed = { DarkEntryRecheckResult.Unavailable },
            ) { facade, _ ->
                val resolver =
                    facade.resolveManualRefundCommitStatus
                        ?: return@leasedRead DarkEntryRecheckResult.Unavailable
                when (resolver.resolve(facade.ledgerId, requestId, attemptedFingerprint)) {
                    is ManualRefundReceiptCommitResolution.MatchingReceipt ->
                        DarkEntryRecheckResult.Confirmed
                    ManualRefundReceiptCommitResolution.SnapshotConflict ->
                        DarkEntryRecheckResult.SnapshotConflict
                    ManualRefundReceiptCommitResolution.Absent -> DarkEntryRecheckResult.Absent
                    ManualRefundReceiptCommitResolution.Unavailable ->
                        DarkEntryRecheckResult.Unavailable
                }
            }
        if (result == DarkEntryRecheckResult.Confirmed) onWriteSuccess()
        return result
    }

    override suspend fun recheckLending(
        requestId: RequestId,
        snapshot: ManualLendingRequestSnapshot,
    ): DarkEntryRecheckResult {
        val result =
            leasedRead(
                notReady = { DarkEntryRecheckResult.Unavailable },
                failed = { DarkEntryRecheckResult.Unavailable },
            ) { facade, _ ->
                val resolver =
                    facade.resolveLendingCommitStatus
                        ?: return@leasedRead DarkEntryRecheckResult.Unavailable
                when (resolver.resolve(facade.ledgerId, requestId, snapshot)) {
                    is ManualLendingCommitResolution.MatchingReceipt ->
                        DarkEntryRecheckResult.Confirmed
                    ManualLendingCommitResolution.SnapshotConflict ->
                        DarkEntryRecheckResult.SnapshotConflict
                    ManualLendingCommitResolution.Absent -> DarkEntryRecheckResult.Absent
                    ManualLendingCommitResolution.Unavailable -> DarkEntryRecheckResult.Unavailable
                }
            }
        if (result == DarkEntryRecheckResult.Confirmed) onWriteSuccess()
        return result
    }

    override suspend fun createCounterparty(name: String): DarkCounterpartyCreateResult {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return DarkCounterpartyCreateResult.Failed("名称不能为空")
        val result =
            leasedRead(
                notReady = { DarkCounterpartyCreateResult.Failed(NOT_READY_MESSAGE) },
                failed = { DarkCounterpartyCreateResult.Failed("新建往来对象失败，请稍后再试") },
            ) { facade, _ ->
                val commands =
                    facade.counterpartyCommands
                        ?: return@leasedRead DarkCounterpartyCreateResult.Failed("当前暂不支持新建往来对象")
                when (val commandResult = commands.create.execute(facade.ledgerId, trimmed)) {
                    is CounterpartyCommandResult.Created ->
                        DarkCounterpartyCreateResult.Created(
                            commandResult.counterparty.id,
                            commandResult.counterparty.name,
                        )
                    is CounterpartyCommandResult.NoChange ->
                        DarkCounterpartyCreateResult.Created(
                            commandResult.counterparty.id,
                            commandResult.counterparty.name,
                        )
                    is CounterpartyCommandResult.Rejected ->
                        DarkCounterpartyCreateResult.Failed(domainViolationMessage(commandResult.violation))
                    is CounterpartyCommandResult.Renamed,
                    is CounterpartyCommandResult.ActiveChanged,
                    -> DarkCounterpartyCreateResult.Failed("新建往来对象失败，请稍后再试")
                }
            }
        if (result is DarkCounterpartyCreateResult.Created) {
            invalidateOptionsCache()
            onWriteSuccess()
        }
        return result
    }

    /**
     * Acquire-first operation lease on [Dispatchers.IO] with cancellation propagation and a
     * generation re-check on the caller side before the result is allowed to land.
     */
    override val quickEntryTemplatesAvailable: Boolean
        get() =
            leaseScope.probe { facade ->
                facade.quickEntryTemplates != null
            } == true

    override suspend fun loadQuickEntryTemplates(): DarkQuickEntryTemplatesResult =
        leasedRead(
            notReady = { DarkQuickEntryTemplatesResult.Unavailable(NOT_READY_MESSAGE) },
            failed = { DarkQuickEntryTemplatesResult.Unavailable("暂时读不到模板，请稍后再试") },
        ) { facade, _ ->
            val port =
                facade.quickEntryTemplates
                    ?: return@leasedRead DarkQuickEntryTemplatesResult.Unavailable("当前暂不支持模板记账")
            DarkQuickEntryTemplatesResult.Loaded(port.listTemplates(facade.ledgerId))
        }

    override suspend fun saveQuickEntryTemplate(
        draft: QuickEntryTemplateDraft,
        templateId: String?,
        expectedRevision: Long?,
    ): DarkQuickEntryTemplateSaveOutcome {
        val outcome =
            leasedRead(
                notReady = { DarkQuickEntryTemplateSaveOutcome.Unavailable(NOT_READY_MESSAGE) },
                failed = { DarkQuickEntryTemplateSaveOutcome.Unavailable("模板保存失败，请稍后再试") },
            ) { facade, _ ->
                val port =
                    facade.quickEntryTemplates
                        ?: return@leasedRead DarkQuickEntryTemplateSaveOutcome.Unavailable("当前暂不支持模板记账")
                val now = facade.ledgerClock.now()
                val result =
                    if (templateId == null) {
                        val id =
                            facade.quickEntryTemplateIdSource?.invoke()
                                ?: return@leasedRead DarkQuickEntryTemplateSaveOutcome.Unavailable("当前暂不支持模板记账")
                        port.createTemplate(facade.ledgerId, draft, id, now)
                    } else {
                        val revision =
                            expectedRevision
                                ?: return@leasedRead DarkQuickEntryTemplateSaveOutcome.Rejected("模板版本缺失，请刷新后重试")
                        port.updateTemplate(facade.ledgerId, templateId, draft, revision, now)
                    }
                when (result) {
                    is QuickEntryTemplateSaveResult.Saved -> DarkQuickEntryTemplateSaveOutcome.Saved(result.template)
                    is QuickEntryTemplateSaveResult.Rejected ->
                        DarkQuickEntryTemplateSaveOutcome.Rejected(darkQuickEntryTemplateIssuesMessage(result.issues))
                    QuickEntryTemplateSaveResult.NotFound ->
                        DarkQuickEntryTemplateSaveOutcome.Rejected("模板不存在，请刷新后重试")
                    QuickEntryTemplateSaveResult.RevisionConflict ->
                        DarkQuickEntryTemplateSaveOutcome.Rejected("模板已更新，请刷新后重试")
                }
            }
        if (outcome is DarkQuickEntryTemplateSaveOutcome.Saved) {
            invalidateOptionsCache()
            onWriteSuccess()
        }
        return outcome
    }

    override suspend fun deleteQuickEntryTemplate(templateId: String): DarkQuickEntryTemplateMutationOutcome {
        val outcome =
            leasedRead(
                notReady = { DarkQuickEntryTemplateMutationOutcome.Unavailable(NOT_READY_MESSAGE) },
                failed = { DarkQuickEntryTemplateMutationOutcome.Unavailable("模板删除失败，请稍后再试") },
            ) { facade, _ ->
                val port =
                    facade.quickEntryTemplates
                        ?: return@leasedRead DarkQuickEntryTemplateMutationOutcome.Unavailable("当前暂不支持模板记账")
                if (port.deleteTemplate(facade.ledgerId, templateId)) {
                    DarkQuickEntryTemplateMutationOutcome.Done
                } else {
                    DarkQuickEntryTemplateMutationOutcome.Rejected("模板不存在，请刷新后重试")
                }
            }
        if (outcome == DarkQuickEntryTemplateMutationOutcome.Done) {
            invalidateOptionsCache()
            onWriteSuccess()
        }
        return outcome
    }

    override suspend fun loadUnresolvedQuickEntryOneTapIntents(): DarkQuickEntryOneTapIntentsResult =
        leasedRead(
            notReady = { DarkQuickEntryOneTapIntentsResult.Unavailable(NOT_READY_MESSAGE) },
            failed = { DarkQuickEntryOneTapIntentsResult.Unavailable("暂时读不到待核查记录，请稍后再试") },
        ) { facade, _ ->
            val port =
                facade.quickEntryTemplates
                    ?: return@leasedRead DarkQuickEntryOneTapIntentsResult.Unavailable("当前暂不支持模板记账")
            DarkQuickEntryOneTapIntentsResult.Loaded(port.listUnresolvedOneTapIntents(facade.ledgerId))
        }

    override suspend fun executeQuickEntryOneTap(
        templateId: String,
        expectedTemplateRevision: Long,
    ): DarkQuickEntryOneTapOutcome {
        val outcome =
            leasedRead(
                notReady = { DarkQuickEntryOneTapOutcome.Unavailable(NOT_READY_MESSAGE) },
                failed = { DarkQuickEntryOneTapOutcome.Unavailable("一键记账未完成，请稍后再试") },
            ) { facade, _ ->
                val port =
                    facade.quickEntryTemplates
                        ?: return@leasedRead DarkQuickEntryOneTapOutcome.Unavailable("当前暂不支持模板记账")
                val coordinator =
                    facade.quickEntryOneTap
                        ?: return@leasedRead DarkQuickEntryOneTapOutcome.Unavailable("当前暂不支持一键记账")
                val template =
                    port.findTemplate(facade.ledgerId, templateId)
                        ?: return@leasedRead DarkQuickEntryOneTapOutcome.Rejected("模板不存在，请刷新后重试")
                val catalog = facade.currentAuthoritativeCatalog()
                darkOneTapOutcome(
                    outcome = coordinator.execute(facade.ledgerId, template, catalog, expectedTemplateRevision),
                    templateId = templateId,
                )
            }
        if (outcome is DarkQuickEntryOneTapOutcome.Committed) {
            invalidateOptionsCache()
            onWriteSuccess()
        }
        return outcome
    }

    override suspend fun recheckQuickEntryOneTapIntent(intentId: String): DarkQuickEntryOneTapRecheckOutcome {
        val outcome =
            leasedRead(
                notReady = { DarkQuickEntryOneTapRecheckOutcome.NotSupported },
                failed = { DarkQuickEntryOneTapRecheckOutcome.NotSupported },
            ) { facade, _ ->
                val port =
                    facade.quickEntryTemplates
                        ?: return@leasedRead DarkQuickEntryOneTapRecheckOutcome.NotSupported
                val coordinator =
                    facade.quickEntryOneTap
                        ?: return@leasedRead DarkQuickEntryOneTapRecheckOutcome.NotSupported
                val intent =
                    port.findOneTapIntent(facade.ledgerId, intentId)
                        ?: return@leasedRead DarkQuickEntryOneTapRecheckOutcome.Missing
                val catalog = facade.currentAuthoritativeCatalog()
                darkOneTapRecheckOutcome(coordinator.recheck(facade.ledgerId, intent, catalog))
            }
        if (outcome is DarkQuickEntryOneTapRecheckOutcome.Committed) {
            invalidateOptionsCache()
            onWriteSuccess()
        }
        return outcome
    }

    override suspend fun recoverPendingQuickEntryOneTapIntent(intentId: String): DarkQuickEntryOneTapOutcome {
        val outcome =
            leasedRead(
                notReady = { DarkQuickEntryOneTapOutcome.Unavailable(NOT_READY_MESSAGE) },
                failed = { DarkQuickEntryOneTapOutcome.Unavailable("一键记账未完成，请稍后再试") },
            ) { facade, _ ->
                val port =
                    facade.quickEntryTemplates
                        ?: return@leasedRead DarkQuickEntryOneTapOutcome.Unavailable("当前暂不支持模板记账")
                val coordinator =
                    facade.quickEntryOneTap
                        ?: return@leasedRead DarkQuickEntryOneTapOutcome.Unavailable("当前暂不支持一键记账")
                val intent =
                    port.findOneTapIntent(facade.ledgerId, intentId)
                        ?: return@leasedRead DarkQuickEntryOneTapOutcome.Rejected("这条一键记账记录已不存在")
                val catalog = facade.currentAuthoritativeCatalog()
                darkOneTapOutcome(
                    outcome = coordinator.recoverPending(facade.ledgerId, intent, catalog),
                    templateId = intent.templateId,
                )
            }
        if (outcome is DarkQuickEntryOneTapOutcome.Committed) {
            invalidateOptionsCache()
            onWriteSuccess()
        }
        return outcome
    }

    override suspend fun reconfirmQuickEntryOneTapIntent(intentId: String): DarkQuickEntryOneTapOutcome {
        val outcome =
            leasedRead(
                notReady = { DarkQuickEntryOneTapOutcome.Unavailable(NOT_READY_MESSAGE) },
                failed = { DarkQuickEntryOneTapOutcome.Unavailable("一键记账未完成，请稍后再试") },
            ) { facade, _ ->
                val port =
                    facade.quickEntryTemplates
                        ?: return@leasedRead DarkQuickEntryOneTapOutcome.Unavailable("当前暂不支持模板记账")
                val coordinator =
                    facade.quickEntryOneTap
                        ?: return@leasedRead DarkQuickEntryOneTapOutcome.Unavailable("当前暂不支持一键记账")
                val intent =
                    port.findOneTapIntent(facade.ledgerId, intentId)
                        ?: return@leasedRead DarkQuickEntryOneTapOutcome.Rejected("这条一键记账记录已不存在")
                val catalog = facade.currentAuthoritativeCatalog()
                darkOneTapOutcome(
                    outcome = coordinator.reconfirmIntent(facade.ledgerId, intent, catalog),
                    templateId = intent.templateId,
                )
            }
        if (outcome is DarkQuickEntryOneTapOutcome.Committed) {
            invalidateOptionsCache()
            onWriteSuccess()
        }
        return outcome
    }

    override suspend fun abandonQuickEntryOneTapIntent(intentId: String): DarkQuickEntryOneTapOutcome {
        val outcome =
            leasedRead(
                notReady = { DarkQuickEntryOneTapOutcome.Unavailable(NOT_READY_MESSAGE) },
                failed = { DarkQuickEntryOneTapOutcome.Unavailable("一键记账未完成，请稍后再试") },
            ) { facade, _ ->
                val port =
                    facade.quickEntryTemplates
                        ?: return@leasedRead DarkQuickEntryOneTapOutcome.Unavailable("当前暂不支持模板记账")
                val coordinator =
                    facade.quickEntryOneTap
                        ?: return@leasedRead DarkQuickEntryOneTapOutcome.Unavailable("当前暂不支持一键记账")
                val intent =
                    port.findOneTapIntent(facade.ledgerId, intentId)
                        ?: return@leasedRead DarkQuickEntryOneTapOutcome.Rejected("这条一键记账记录已不存在")
                darkOneTapOutcome(
                    outcome = coordinator.abandonIntent(facade.ledgerId, intent),
                    templateId = intent.templateId,
                )
            }
        if (outcome is DarkQuickEntryOneTapOutcome.Committed) {
            invalidateOptionsCache()
            onWriteSuccess()
        }
        return outcome
    }

    private fun darkOneTapOutcome(
        outcome: QuickEntryOneTapOutcome,
        templateId: String,
    ): DarkQuickEntryOneTapOutcome =
        when (outcome) {
            is QuickEntryOneTapOutcome.Committed ->
                DarkQuickEntryOneTapOutcome.Committed(templateId, outcome.intent.resultingTransactionId)
            is QuickEntryOneTapOutcome.UnknownCommit ->
                DarkQuickEntryOneTapOutcome.UnknownCommit(
                    outcome.intent,
                    "结果未确认，请点击「核查结果」或「处理待核查」",
                )
            is QuickEntryOneTapOutcome.BlockedByUnresolvedIntent ->
                DarkQuickEntryOneTapOutcome.BlockedByUnresolvedIntent(
                    outcome.intent,
                    "这笔一键记账待核查，请先点击「核查结果」",
                )
            is QuickEntryOneTapOutcome.NeedsEdit ->
                DarkQuickEntryOneTapOutcome.NeedsEdit(
                    templateId,
                    darkQuickEntryTemplateIssuesMessage(outcome.issues),
                )
            is QuickEntryOneTapOutcome.Rejected ->
                DarkQuickEntryOneTapOutcome.Rejected(domainViolationMessage(outcome.violation))
            is QuickEntryOneTapOutcome.FailedDefinite ->
                DarkQuickEntryOneTapOutcome.FailedDefinite(
                    outcome.intent,
                    "这次一键记账没有成功，请重新保存模板后再试",
                )
            is QuickEntryOneTapOutcome.Failed -> DarkQuickEntryOneTapOutcome.Unavailable(outcome.message)
            is QuickEntryOneTapOutcome.NeedsReconfirmation ->
                DarkQuickEntryOneTapOutcome.NeedsReconfirmation(
                    outcome.intent,
                    "模板已停用、删除或撤销一键授权，系统不会自动补写，请确认按原请求重试或放弃",
                )
            is QuickEntryOneTapOutcome.IdentityConflict ->
                DarkQuickEntryOneTapOutcome.IdentityConflict(
                    outcome.intent,
                    "记录标识不一致，请刷新后重试",
                )
            is QuickEntryOneTapOutcome.Abandoned ->
                DarkQuickEntryOneTapOutcome.Abandoned(
                    outcome.intent,
                    "已放弃待核查记录，模板已解除阻塞",
                )
        }

    private fun darkOneTapRecheckOutcome(
        checked: QuickEntryOneTapRecheckOutcome,
    ): DarkQuickEntryOneTapRecheckOutcome =
        when (checked) {
            is QuickEntryOneTapRecheckOutcome.Committed ->
                DarkQuickEntryOneTapRecheckOutcome.Committed(checked.intent)
            is QuickEntryOneTapRecheckOutcome.Unresolved ->
                DarkQuickEntryOneTapRecheckOutcome.StillUnresolved(
                    checked.intent,
                    "暂未查到结果，请稍后再核查，系统不会自动重试",
                )
            is QuickEntryOneTapRecheckOutcome.FailedDefinite ->
                DarkQuickEntryOneTapRecheckOutcome.FailedDefinite(
                    checked.intent,
                    "这次一键记账没有成功，请重新保存模板后再试",
                )
            is QuickEntryOneTapRecheckOutcome.SnapshotConflict ->
                DarkQuickEntryOneTapRecheckOutcome.Conflict(
                    checked.intent,
                    "记录与冻结内容不一致，请核对账户明细",
                )
            is QuickEntryOneTapRecheckOutcome.Unavailable ->
                DarkQuickEntryOneTapRecheckOutcome.Unavailable(
                    checked.intent,
                    "暂时无法核查，请稍后再试",
                )
            is QuickEntryOneTapRecheckOutcome.IdentityConflict ->
                DarkQuickEntryOneTapRecheckOutcome.IdentityConflict(
                    checked.intent,
                    "记录标识不一致，请刷新后重试",
                )
        }

    private suspend fun <T> leasedRead(
        notReady: () -> T,
        failed: () -> T,
        block: (P503LedgerFacade, Int) -> T,
    ): T {
        val outcome =
            try {
                withContext(Dispatchers.IO) {
                    leaseScope.leasedCurrentGraph { facade, generation ->
                        if (!leaseScope.isCurrentGeneration(generation)) notReady() else block(facade, generation)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return failed()
            }
        return when (outcome) {
            is LeaseOutcome.Completed ->
                if (leaseScope.isCurrentGeneration(outcome.generation)) outcome.value else notReady()
            LeaseOutcome.NotReady -> notReady()
        }
    }

    private suspend fun submitPlain(request: DarkEntrySubmitRequest): DarkEntrySubmitResult {
        val outcome =
            try {
                withContext(Dispatchers.IO) {
                    leaseScope.leasedCurrentGraph { facade, generation ->
                        if (!leaseScope.isCurrentGeneration(generation)) {
                            DarkEntrySubmitResult.Rejected(NOT_READY_MESSAGE)
                        } else {
                            submitInLease(facade, request)
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                return DarkEntrySubmitResult.Rejected("这笔账没有保存成功，请稍后再试")
            }
        return when (outcome) {
            is LeaseOutcome.Completed ->
                if (leaseScope.isCurrentGeneration(outcome.generation)) {
                    outcome.value
                } else {
                    DarkEntrySubmitResult.Rejected(NOT_READY_MESSAGE)
                }
            LeaseOutcome.NotReady -> DarkEntrySubmitResult.Rejected(NOT_READY_MESSAGE)
        }
    }
}

private sealed interface LeasePreparedOutcome {
    data object StaleBeforeDispatch : LeasePreparedOutcome

    data class Completed(
        val generation: Int,
        val result: DarkEntrySubmitResult,
    ) : LeasePreparedOutcome
}
