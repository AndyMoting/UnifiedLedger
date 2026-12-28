package com.unifiedledger.ui.shell

import com.unifiedledger.application.SearchCondition
import com.unifiedledger.application.TagMerchantFilterCondition
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.application.TagMerchantFilterFailureCode
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.domain.CounterpartyId
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.OriginalAmountInfo
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import com.unifiedledger.ui.LeaseOutcome
import com.unifiedledger.ui.LedgerLeaseScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.YearMonth

class LedgerLeaseDarkTagMerchantGateway(
    private val leaseScope: LedgerLeaseScope,
    private val onWriteSuccess: () -> Unit,
) : DarkTagMerchantGateway {
    override val catalogAvailable: Boolean
        get() =
            leaseScope.probe { facade ->
                facade.tagMerchantCatalogReader != null && facade.executeTagMerchantCommand != null
            } == true

    override val annotationAvailable: Boolean
        get() =
            leaseScope.probe { facade ->
                facade.transactionAnnotationReader != null && facade.updateTransactionAnnotation != null
            } == true

    override val counterpartyAvailable: Boolean
        get() = leaseScope.probe { facade -> facade.counterpartyCommands != null } == true

    override val filterAvailable: Boolean
        get() = leaseScope.probe { facade -> facade.queryTagMerchantFilterPage != null } == true

    override suspend fun loadCatalog(): DarkTagMerchantCatalogResult =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedCurrentGraphRead { facade, generation ->
                            if (!leaseScope.isCurrentGeneration(generation)) {
                                DarkTagMerchantCatalogResult.Unavailable(NOT_READY_MESSAGE)
                            } else {
                                loadCatalogInLease(facade)
                            }
                        }
                ) {
                    is LeaseOutcome.Completed ->
                        if (leaseScope.isCurrentGeneration(outcome.generation)) {
                            outcome.value
                        } else {
                            DarkTagMerchantCatalogResult.Unavailable(DARK_TAG_MERCHANT_GENERATION_CHANGED_MESSAGE)
                        }
                    LeaseOutcome.NotReady -> DarkTagMerchantCatalogResult.Unavailable(NOT_READY_MESSAGE)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkTagMerchantCatalogResult.Unavailable(DARK_TAG_MERCHANT_CATALOG_UNAVAILABLE_MESSAGE)
            }
        }

    override suspend fun createCatalogItem(
        kind: CatalogItemKind,
        name: String,
    ): DarkTagMerchantCommandOutcome =
        runCatalogCommand { facade ->
            createCatalogItemInLease(facade, kind, name)
        }

    override suspend fun renameCatalogItem(
        id: String,
        name: String,
        expectedRevision: Long,
        kind: CatalogItemKind?,
    ): DarkTagMerchantCommandOutcome =
        runCatalogCommand { facade ->
            renameCatalogItemInLease(facade, id, name, expectedRevision, kind)
        }

    override suspend fun setCatalogItemActive(
        id: String,
        active: Boolean,
        expectedRevision: Long,
        kind: CatalogItemKind?,
    ): DarkTagMerchantCommandOutcome =
        runCatalogCommand { facade ->
            setCatalogItemActiveInLease(facade, id, active, expectedRevision, kind)
        }

    override suspend fun deleteCatalogItem(
        id: String,
        expectedRevision: Long,
        kind: CatalogItemKind?,
    ): DarkTagMerchantCommandOutcome =
        runCatalogCommand { facade ->
            deleteCatalogItemInLease(facade, id, expectedRevision, kind)
        }

    override suspend fun createCounterparty(name: String): DarkCounterpartyCommandOutcome =
        runCounterpartyCommand { facade ->
            createCounterpartyInLease(facade, name)
        }

    override suspend fun renameCounterparty(
        id: CounterpartyId,
        name: String,
    ): DarkCounterpartyCommandOutcome =
        runCounterpartyCommand { facade ->
            renameCounterpartyInLease(facade, id, name)
        }

    override suspend fun setCounterpartyActive(
        id: CounterpartyId,
        active: Boolean,
    ): DarkCounterpartyCommandOutcome =
        runCounterpartyCommand { facade ->
            setCounterpartyActiveInLease(facade, id, active)
        }

    override suspend fun loadTransactionAnnotation(transactionId: TransactionId): DarkTransactionAnnotationResult =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedCurrentGraphRead { facade, generation ->
                            if (!leaseScope.isCurrentGeneration(generation)) {
                                DarkTransactionAnnotationResult.Unavailable(NOT_READY_MESSAGE)
                            } else {
                                loadTransactionAnnotationInLease(facade, transactionId)
                            }
                        }
                ) {
                    is LeaseOutcome.Completed ->
                        if (leaseScope.isCurrentGeneration(outcome.generation)) {
                            outcome.value
                        } else {
                            DarkTransactionAnnotationResult.Unavailable(DARK_TAG_MERCHANT_GENERATION_CHANGED_MESSAGE)
                        }
                    LeaseOutcome.NotReady -> DarkTransactionAnnotationResult.Unavailable(NOT_READY_MESSAGE)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkTransactionAnnotationResult.Unavailable("读取标签与商家失败，请稍后再试")
            }
        }

    override suspend fun updateTransactionAnnotation(
        transactionId: TransactionId,
        tagIds: Set<TagId>,
        merchantId: MerchantId?,
        expectedAnnotationRevision: Long,
        expectedCurrentVersionId: TransactionVersionId,
        retainedTagIds: Set<TagId>,
        retainedMerchantId: MerchantId?,
        originalAmountInfo: OriginalAmountInfo?,
    ): DarkAnnotationUpdateOutcome {
        val result =
            try {
                withContext(Dispatchers.IO) {
                    when (
                        val outcome =
                            leaseScope.leasedCurrentGraphRead { facade, generation ->
                                if (!leaseScope.isCurrentGeneration(generation)) {
                                    DarkAnnotationUpdateOutcome.Unavailable(NOT_READY_MESSAGE)
                                } else {
                                    updateTransactionAnnotationInLease(
                                        facade = facade,
                                        transactionId = transactionId,
                                        tagIds = tagIds,
                                        merchantId = merchantId,
                                        expectedAnnotationRevision = expectedAnnotationRevision,
                                        expectedCurrentVersionId = expectedCurrentVersionId,
                                        retainedTagIds = retainedTagIds,
                                        retainedMerchantId = retainedMerchantId,
                                        originalAmountInfo = originalAmountInfo,
                                    )
                                }
                            }
                    ) {
                        is LeaseOutcome.Completed ->
                            if (leaseScope.isCurrentGeneration(outcome.generation)) {
                                outcome.value
                            } else {
                                DarkAnnotationUpdateOutcome.Unavailable(DARK_TAG_MERCHANT_GENERATION_CHANGED_MESSAGE)
                            }
                        LeaseOutcome.NotReady -> DarkAnnotationUpdateOutcome.Unavailable(NOT_READY_MESSAGE)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkAnnotationUpdateOutcome.Unavailable("保存标签与商家失败，请稍后再试")
            }
        if (result is DarkAnnotationUpdateOutcome.Accepted || result is DarkAnnotationUpdateOutcome.NoChange) {
            onWriteSuccess()
        }
        return result
    }

    override suspend fun filterByTagMerchant(
        condition: TagMerchantFilterCondition,
        pageSize: Int,
        cursor: TagMerchantFilterCursor?,
    ): DarkTagMerchantFilterResult =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedCurrentGraphRead { facade, generation ->
                            if (!leaseScope.isCurrentGeneration(generation)) {
                                DarkTagMerchantFilterResult.Failed(
                                    TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                                    darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                                )
                            } else {
                                filterByTagMerchantInLease(facade, condition, pageSize, cursor)
                            }
                        }
                ) {
                    is LeaseOutcome.Completed ->
                        if (leaseScope.isCurrentGeneration(outcome.generation)) {
                            outcome.value
                        } else {
                            DarkTagMerchantFilterResult.Failed(
                                TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                                DARK_TAG_MERCHANT_GENERATION_CHANGED_MESSAGE,
                            )
                        }
                    LeaseOutcome.NotReady ->
                        DarkTagMerchantFilterResult.Failed(
                            TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                            darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                        )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkTagMerchantFilterResult.Failed(
                    TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                    darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                )
            }
        }

    override suspend fun filterBySearchCondition(
        condition: SearchCondition,
        pageSize: Int,
        cursor: TagMerchantFilterCursor?,
    ): DarkTagMerchantFilterResult =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedCurrentGraphRead { facade, generation ->
                            if (!leaseScope.isCurrentGeneration(generation)) {
                                DarkTagMerchantFilterResult.Failed(
                                    TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                                    darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                                )
                            } else {
                                filterBySearchConditionInLease(leaseScope, facade, condition, pageSize, cursor)
                            }
                        }
                ) {
                    is LeaseOutcome.Completed ->
                        if (leaseScope.isCurrentGeneration(outcome.generation)) {
                            outcome.value
                        } else {
                            DarkTagMerchantFilterResult.Failed(
                                TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                                DARK_TAG_MERCHANT_GENERATION_CHANGED_MESSAGE,
                            )
                        }
                    LeaseOutcome.NotReady ->
                        DarkTagMerchantFilterResult.Failed(
                            TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                            darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                        )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkTagMerchantFilterResult.Failed(
                    TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                    darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                )
            }
        }

    override suspend fun loadMerchantMonthlyAccumulation(
        merchantId: MerchantId,
        month: YearMonth,
    ): DarkMerchantMonthlyAccumulationResult =
        withContext(Dispatchers.IO) {
            try {
                when (
                    val outcome =
                        leaseScope.leasedCurrentGraphRead { facade, generation ->
                            if (!leaseScope.isCurrentGeneration(generation)) {
                                DarkMerchantMonthlyAccumulationResult.Failed(
                                    TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                                    darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                                )
                            } else {
                                loadMerchantMonthlyAccumulationInLease(facade, merchantId, month)
                            }
                        }
                ) {
                    is LeaseOutcome.Completed ->
                        if (leaseScope.isCurrentGeneration(outcome.generation)) {
                            outcome.value
                        } else {
                            DarkMerchantMonthlyAccumulationResult.Failed(
                                TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                                DARK_TAG_MERCHANT_GENERATION_CHANGED_MESSAGE,
                            )
                        }
                    LeaseOutcome.NotReady ->
                        DarkMerchantMonthlyAccumulationResult.Failed(
                            TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                            darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                        )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkMerchantMonthlyAccumulationResult.Failed(
                    TagMerchantFilterFailureCode.FILTER_UNAVAILABLE,
                    darkTagMerchantFilterFailureMessage(TagMerchantFilterFailureCode.FILTER_UNAVAILABLE),
                )
            }
        }

    private suspend fun runCatalogCommand(
        block: (com.unifiedledger.ui.P503LedgerFacade) -> DarkTagMerchantCommandOutcome,
    ): DarkTagMerchantCommandOutcome {
        val result =
            try {
                withContext(Dispatchers.IO) {
                    when (
                        val outcome =
                            leaseScope.leasedCurrentGraphRead { facade, generation ->
                                if (!leaseScope.isCurrentGeneration(generation)) {
                                    DarkTagMerchantCommandOutcome.Unavailable(NOT_READY_MESSAGE)
                                } else {
                                    block(facade)
                                }
                            }
                    ) {
                        is LeaseOutcome.Completed ->
                            if (leaseScope.isCurrentGeneration(outcome.generation)) {
                                outcome.value
                            } else {
                                DarkTagMerchantCommandOutcome.Unavailable(DARK_TAG_MERCHANT_GENERATION_CHANGED_MESSAGE)
                            }
                        LeaseOutcome.NotReady -> DarkTagMerchantCommandOutcome.Unavailable(NOT_READY_MESSAGE)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkTagMerchantCommandOutcome.Unavailable("操作未生效，请稍后再试")
            }
        if (
            result is DarkTagMerchantCommandOutcome.Accepted ||
            result is DarkTagMerchantCommandOutcome.NoChange
        ) {
            onWriteSuccess()
        }
        return result
    }

    private suspend fun runCounterpartyCommand(
        block: (com.unifiedledger.ui.P503LedgerFacade) -> DarkCounterpartyCommandOutcome,
    ): DarkCounterpartyCommandOutcome {
        val result =
            try {
                withContext(Dispatchers.IO) {
                    when (
                        val outcome =
                            leaseScope.leasedCurrentGraphRead { facade, generation ->
                                if (!leaseScope.isCurrentGeneration(generation)) {
                                    DarkCounterpartyCommandOutcome.Unavailable(NOT_READY_MESSAGE)
                                } else {
                                    block(facade)
                                }
                            }
                    ) {
                        is LeaseOutcome.Completed ->
                            if (leaseScope.isCurrentGeneration(outcome.generation)) {
                                outcome.value
                            } else {
                                DarkCounterpartyCommandOutcome.Unavailable(DARK_TAG_MERCHANT_GENERATION_CHANGED_MESSAGE)
                            }
                        LeaseOutcome.NotReady -> DarkCounterpartyCommandOutcome.Unavailable(NOT_READY_MESSAGE)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkCounterpartyCommandOutcome.Unavailable("操作未生效，请稍后再试")
            }
        if (result is DarkCounterpartyCommandOutcome.Accepted) onWriteSuccess()
        return result
    }
}
