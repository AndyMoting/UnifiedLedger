package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.ui.importReviewRowSelectedByDefault
import kotlinx.coroutines.CancellationException

/** Format/intake preview loading for [DarkMineController]. */
internal class DarkMinePreviewLoader(
    private val state: DarkMineCoordinatorState,
) {
    suspend fun load() {
        with(state) {
            loadFormats()
            loadPending()
        }
    }

    suspend fun loadFormats() {
        with(state) {
            val currentGateway = gateway
            formats =
                if (currentGateway == null) {
                    emptyList()
                } else {
                    try {
                        currentGateway.availableFormats()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        emptyList()
                    }
                }
            formatsLoaded = true
            val selected = selectedFormatId
            if (selected == null || formats.none { it.formatId == selected && it.available }) {
                selectedFormatId = formats.firstOrNull { it.available }?.formatId
            }
        }
    }

    fun selectFormat(formatId: ImportFormatId) {
        with(state) {
            if (formats.any { it.formatId == formatId && it.available }) {
                selectedFormatId = formatId
            }
        }
    }

    suspend fun enterPreview() {
        with(state) {
            restoration.invalidateRestore()
            enterPreviewInternal(keepLoading = false, restoreToken = null, loadRefundOptions = true)
        }
    }

    suspend fun enterPreviewInternal(
        keepLoading: Boolean,
        restoreToken: Long?,
        loadRefundOptions: Boolean,
    ): Boolean {
        return with(state) {
            val ref = activeSessionInputRef ?: return@with false
            val format = activeSessionFormatId ?: return@with false
            step = DarkMineStep.PREVIEW
            previewLoading = true
            pendingError = null
            previewNotice = null
            val currentGateway = gateway
            val result =
                if (currentGateway == null) {
                    DarkImportPreviewResult.Unavailable("当前版本暂不支持导入账单")
                } else {
                    try {
                        currentGateway.loadPreviewSession(ref, format, unlinkedDefaultAccountId)
                    } catch (cancelled: CancellationException) {
                        if (restoreToken == null || restoreToken == restoreGeneration) previewLoading = false
                        throw cancelled
                    } catch (failure: Exception) {
                        DarkImportPreviewResult.Unavailable(DARK_IMPORT_READ_FAILED_MESSAGE)
                    }
                }
            if (restoreToken != null && restoreToken != restoreGeneration) return@with false
            if (!keepLoading) previewLoading = false
            when (result) {
                is DarkImportPreviewResult.Loaded -> {
                    val session = result.session
                    pendingSessionInputRef = ref
                    pendingItems = session.items
                    accounts = session.accounts
                    expenseCategories = session.expenseCategories
                    incomeCategories = session.incomeCategories
                    nextAfterCandidateId = session.nextAfterCandidateId
                    fallbackCategoryIds = session.fallbackCategoryIds
                    pendingError = null
                    val defaults =
                        session.items.associate { item ->
                            val base = item.defaultDecision
                            val prefill = intakeSelfEntryPrefills[item.candidateId]
                            item.candidateId to
                                if (prefill == null) {
                                    base
                                } else {
                                    base.copy(
                                        categoryId = prefill.categoryId ?: base.categoryId,
                                        fundingAccountId = prefill.fundingAccountId ?: base.fundingAccountId,
                                        fromAccountId = prefill.fromAccountId ?: base.fromAccountId,
                                        toAccountId = prefill.toAccountId ?: base.toAccountId,
                                    )
                                }
                        }
                    val existingDrafts = drafts
                    val mergedDrafts = LinkedHashMap(existingDrafts)
                    for ((candidateId, defaultDecision) in defaults) {
                        val item = session.items.firstOrNull { it.candidateId == candidateId }
                        val existing = existingDrafts[candidateId]
                        val legPrecision =
                            item?.let { decisionEditor.targetLegPrecisionFor(it.row, existing ?: defaultDecision, session.accounts) }
                                ?: DARK_IMPORT_DEFAULT_AMOUNT_PRECISION
                        mergedDrafts[candidateId] =
                            decisionEditor.mergePreviewDraft(
                                defaultDecision = defaultDecision,
                                existing = existing,
                                editedSlots = userEditedAccountSlots[candidateId].orEmpty(),
                                editedCategory = candidateId in userEditedCategoryCandidateIds,
                                editedOriginalTransaction = candidateId in userEditedOriginalTransactionCandidateIds,
                                editedAssetLeg = candidateId in userEditedAssetLegCandidateIds,
                                editedCreditLeg = candidateId in userEditedCreditLegCandidateIds,
                                legPrecision = legPrecision,
                            )
                    }
                    drafts = mergedDrafts
                    selectedCandidateIds =
                        session.items
                            .filter { item ->
                                if (!previewPolicy.previewItemSelectableUnderStaticFilters(item)) {
                                    return@filter false
                                }
                                val localOverride = previewSelectionOverrides[item.candidateId]
                                val sessionOverride = item.row.sessionSelectedOverride
                                when {
                                    localOverride != null -> localOverride
                                    sessionOverride == false -> false
                                    sessionOverride == true -> true
                                    else -> {
                                        val selectedByDefault =
                                            importReviewRowSelectedByDefault(item.row, onlyExpenseAndIncome = filterOnlyExpenseAndIncome)
                                        val repairSelected =
                                            item.needsRoutePreAppend && darkPendingCandidateReady(item, item.defaultDecision, session.accounts)
                                        selectedByDefault || repairSelected
                                    }
                                }
                            }.map { it.candidateId }
                            .toSet()
                    itemMessages = emptyMap()
                    if (loadRefundOptions) refundOptions.loadRefundOriginalOptionsIfNeeded()
                    true
                }
                is DarkImportPreviewResult.Unavailable -> {
                    pendingError = result.message
                    false
                }
            }
        }
    }
}
