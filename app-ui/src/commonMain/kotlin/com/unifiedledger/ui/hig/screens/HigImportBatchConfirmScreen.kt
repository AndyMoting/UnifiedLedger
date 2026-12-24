package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.ExpenseCategoryOption
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.IncomeCategoryOption
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.application.ParseManualExpenseAmount
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.CatalogDialog
import com.unifiedledger.ui.CatalogDialogHost
import com.unifiedledger.ui.CatalogNotice
import com.unifiedledger.ui.ImportAccountSlot
import com.unifiedledger.ui.ImportBatchConfirmEntryStatus
import com.unifiedledger.ui.ImportBatchConfirmItem
import com.unifiedledger.ui.ImportBatchItemOutcome
import com.unifiedledger.ui.ImportBatchSubmittingItem
import com.unifiedledger.ui.ImportMissingField
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.P503UiEvent
import com.unifiedledger.ui.accountIdForSlot
import com.unifiedledger.ui.accountSlot
import com.unifiedledger.ui.bulkPickLabel
import com.unifiedledger.ui.catalogLoadFailureMessage
import com.unifiedledger.ui.components.hig.HigAccountPicker
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.components.hig.HigPickerAction
import com.unifiedledger.ui.components.hig.HigPickerOption
import com.unifiedledger.ui.components.hig.HigPickerSpec
import com.unifiedledger.ui.importBatchConfirmCompactLine
import com.unifiedledger.ui.importBatchConfirmEntryStatus
import com.unifiedledger.ui.importBatchConfirmGroups
import com.unifiedledger.ui.importBatchConfirmItemTitle
import com.unifiedledger.ui.importBatchConfirmItems
import com.unifiedledger.ui.importBatchConfirmMissingCategoryTargets
import com.unifiedledger.ui.importBatchConfirmMissingSlotIds
import com.unifiedledger.ui.importBatchConfirmSkipActionText
import com.unifiedledger.ui.importBatchConfirmSkipNoteText
import com.unifiedledger.ui.importBatchConfirmSummaryText
import com.unifiedledger.ui.importBatchExcludeItemText
import com.unifiedledger.ui.importBatchExitAvailable
import com.unifiedledger.ui.importBatchExitBannerText
import com.unifiedledger.ui.importBatchItemProgressText
import com.unifiedledger.ui.importBatchProgressSummary
import com.unifiedledger.ui.importBatchProgressText
import com.unifiedledger.ui.importBatchResumeActionText
import com.unifiedledger.ui.importBatchSubmittingAttentionItems
import com.unifiedledger.ui.importBatchSubmittingConfirmedItems
import com.unifiedledger.ui.importBatchSubmittingCurrentItem
import com.unifiedledger.ui.importBatchSubmittingPendingItems
import com.unifiedledger.ui.importCandidateAmountText
import com.unifiedledger.ui.importCandidateReadableTitle
import com.unifiedledger.ui.importDecisionCategoryOptions
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_PAGE_TOP_INSET
import com.unifiedledger.ui.miuix.MiuixBackLink
import com.unifiedledger.ui.miuix.MiuixNoticeLine
import com.unifiedledger.ui.miuix.MiuixNoticeTone
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.pickActionLabel
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The two batch faces' own sentences, each verbatim from its P8 body branch. */
internal const val HIG_IMPORT_BATCH_TITLE: String = "批量确认"
internal const val HIG_IMPORT_BATCH_SEMANTICS: String =
    "会逐条入账；能入账的先生效，缺信息的会留在清单里。"
internal const val HIG_IMPORT_BATCH_EMPTY: String = "尚未勾选任何候选。"
internal const val HIG_IMPORT_BATCH_AUTHORIZE_DESCRIPTION: String = "授权逐项入账"
internal const val HIG_IMPORT_SUBMITTING_TITLE: String = "逐项入账中"
internal const val HIG_IMPORT_SUBMITTING_NOTE: String = "每项独立成功或失败；某项结果未知时暂停后续各项，请核对后再继续或放弃。"
internal const val HIG_IMPORT_SUBMITTING_ORDINAL_PREFIX: String = "第 "
internal const val HIG_IMPORT_SUBMITTING_ORDINAL_SUFFIX: String = " 条明细"
internal const val HIG_IMPORT_SUBMITTING_CHECK: String = "核对该项"
internal const val HIG_IMPORT_SUBMITTING_CHECK_DESCRIPTION: String = "核对未知项"
internal const val HIG_IMPORT_SUBMITTING_ABANDON: String = "放弃本次批量"
internal const val HIG_IMPORT_SUBMITTING_ABANDON_DESCRIPTION: String = "放弃本次批量"
internal const val HIG_IMPORT_BATCH_SKIP_ALL: String = "跳过全部不可入账项"
internal const val HIG_IMPORT_BATCH_SKIP_ALL_DESCRIPTION: String = "跳过全部不可入账项"
internal const val HIG_IMPORT_BATCH_ASSIGN_ALL_FUNDING: String = "为全部缺账户项统一指定账户"
internal const val HIG_IMPORT_BATCH_PICK_ACCOUNT: String = "选择账户"
internal const val HIG_IMPORT_BATCH_PICK_CATEGORY: String = "选择分类"
internal const val HIG_IMPORT_BATCH_OPEN_CANDIDATE: String = "去候选补全"
internal const val HIG_IMPORT_BATCH_CREATE_ACCOUNT: String = "＋ 新建账户"
internal const val HIG_IMPORT_BATCH_READY_GROUP: String = "可直接入账"
internal const val HIG_IMPORT_BATCH_PROBLEM_GROUP: String = "待补 / 将跳过"
internal const val HIG_IMPORT_BATCH_EXPAND: String = "展开"
internal const val HIG_IMPORT_BATCH_COLLAPSE: String = "收起"
internal const val HIG_IMPORT_BATCH_PENDING_GROUP: String = "等待入账"

/** The P8 authorization key's copy (`"确认入账（N 项）"`): only actually-ready items count. */
internal fun higImportBatchAuthorizeText(itemCount: Int): String = "确认入账（$itemCount 项）"

/** The authorization key's gate: enabled only while at least one item is actually ready. */
internal fun higImportBatchAuthorizeEnabled(readyCount: Int): Boolean = readyCount > 0

/**
 * One confirm-page item's title under the display mask (D-S4-4-6): the P8 projection is the
 * authority and only the amount SEGMENT it embeds passes the mask, so the candidate id keeps its own
 * digits. Pure, so the row copy is asserted without a composition.
 */
internal fun higImportBatchConfirmTitle(
    entry: ImportBatchConfirmItem,
    masked: Boolean,
): String {
    val row = entry.row ?: return importBatchConfirmItemTitle(entry)
    return higMaskAmountSegment(importBatchConfirmItemTitle(entry), importCandidateAmountText(row), masked)
}

/**
 * D-S4-4-1 (spec §10.7): the HIG face of the batch confirmation page, entered from the host's
 * per-screen guard.
 *
 * 2026-12-12 外观迁移（D-375）：推入页改成内容里的「‹ 返回」+ 大标题，正文是卡片 + 行，主动作
 * （确认入账）是组件库按钮，排除某一项是文字键。列表按可入账/不可入账分组，可入账项默认折叠，
 * 主按钮固定在底部；按钮只统计真正可入账的条目。
 */
@Composable
internal fun HigImportBatchConfirmScreen(
    state: P503AppState.ImportBatchConfirm,
    parseAmount: ParseManualExpenseAmount,
    defaultCurrency: CurrencyUnit,
    onAuthorize: () -> Unit,
    onExcludeItem: (ImportCandidateId) -> Unit,
    onExcludeNonReadyItems: (Set<ImportCandidateId>) -> Unit,
    onCancel: () -> Unit,
    catalogAccounts: List<ManageableAccountView> = emptyList(),
    incomeCategories: List<IncomeCategoryOption> = emptyList(),
    expenseCategories: List<ExpenseCategoryOption> = emptyList(),
    catalogLoading: Boolean = false,
    onUpdateFundingAccount: (ImportCandidateId, AccountId) -> Unit = { _, _ -> },
    onAssignFundingAccount: (Set<ImportCandidateId>, AccountId) -> Unit = { _, _ -> },
    onUpdateCategory: (ImportCandidateId, CategoryId) -> Unit = { _, _ -> },
    onUpdateAccount: (ImportCandidateId, ImportAccountSlot, AccountId) -> Unit = { candidateId, slot, accountId ->
        if (slot == ImportAccountSlot.Funding) onUpdateFundingAccount(candidateId, accountId)
    },
    onAssignAccount: (Set<ImportCandidateId>, ImportAccountSlot, AccountId) -> Unit = { candidateIds, slot, accountId ->
        if (slot == ImportAccountSlot.Funding) onAssignFundingAccount(candidateIds, accountId)
    },
    onBulkUpdateCategory: (Set<ImportCandidateId>, CategoryId) -> Unit = { candidateIds, categoryId ->
        candidateIds.forEach { candidateId -> onUpdateCategory(candidateId, categoryId) }
    },
    onOpenCandidate: (ImportCandidateId) -> Unit = {},
    onPrepareAccountCreate: (ImportAccountSlot, Set<ImportCandidateId>) -> Unit = { _, _ -> },
    catalogDialog: CatalogDialog = CatalogDialog.None,
    catalogNotice: CatalogNotice? = null,
    catalogLoadError: String? = null,
    onRetryCatalogLoad: (() -> Unit)? = null,
    onCatalogEvent: (P503UiEvent) -> Unit = {},
    onCatalogSubmit: (CatalogDialog) -> Unit = {},
) {
    val masked = LocalAmountMask.current
    val entries = importBatchConfirmItems(state.overview.importReview, catalogAccounts)
    val groups = importBatchConfirmGroups(entries, parseAmount, defaultCurrency, catalogAccounts)
    val missingSlotIds =
        remember(groups, parseAmount, defaultCurrency) {
            ImportAccountSlot.entries
                .associateWith { slot -> importBatchConfirmMissingSlotIds(groups, slot, parseAmount, defaultCurrency) }
                .filterValues { it.isNotEmpty() }
        }
    val missingCategoryTargets =
        remember(groups, parseAmount, defaultCurrency) {
            importBatchConfirmMissingCategoryTargets(groups, parseAmount, defaultCurrency)
        }
    var readyExpanded by remember { mutableStateOf(false) }
    var pickingAccountTarget by remember { mutableStateOf<BatchAccountPickTarget?>(null) }
    var pickingCategoryFor by remember { mutableStateOf<ImportBatchConfirmItem?>(null) }
    var pickingBulkCategory by remember { mutableStateOf<BatchBulkCategoryTarget?>(null) }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                .padding(top = MIUIX_PAGE_TOP_INSET)
                .navigationBarsPadding(),
    ) {
        MiuixBackLink(label = HIG_IMPORT_PAGE_BACK, onClick = onCancel)
        HigLargeTitle(title = HIG_IMPORT_BATCH_TITLE)
        HigImportStandaloneLine(text = HIG_IMPORT_BATCH_SEMANTICS, color = MiuixTheme.colorScheme.onBackground)
        catalogNotice?.let { notice ->
            MiuixNoticeLine(
                text = notice.message,
                tone = if (notice.error) MiuixNoticeTone.Error else MiuixNoticeTone.Info,
            )
        }
        if (entries.isEmpty()) {
            Text(
                text = HIG_IMPORT_BATCH_EMPTY,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 8.dp),
            )
        } else {
            Text(
                text = importBatchConfirmSummaryText(groups),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 4.dp),
            )
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                if (groups.nonReady.isNotEmpty()) {
                    item(key = "problem-header") {
                        HigBatchGroupHeader(
                            title = "$HIG_IMPORT_BATCH_PROBLEM_GROUP（${groups.nonReady.size} 项）",
                            expanded = true,
                            onToggle = null,
                        )
                    }
                    val skipActionText = importBatchConfirmSkipActionText(groups)
                    if (skipActionText != null) {
                        item(key = "skip-non-ready") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
                                horizontalArrangement = Arrangement.Start,
                            ) {
                                HigImportTextKey(
                                    text = skipActionText,
                                    onClick = { onExcludeNonReadyItems(groups.nonReady.map { it.candidateId }.toSet()) },
                                    modifier = Modifier.semantics { contentDescription = skipActionText },
                                )
                            }
                        }
                    }
                    if (missingSlotIds.isNotEmpty() || missingCategoryTargets.expense.isNotEmpty() || missingCategoryTargets.income.isNotEmpty()) {
                        item(key = "bulk-actions") {
                            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET)) {
                                missingSlotIds.toList().sortedBy { it.first.ordinal }.forEach { (slot, ids) ->
                                    if (ids.isNotEmpty()) {
                                        HigImportTextKey(
                                            text = slot.bulkPickLabel(ids.size),
                                            onClick = {
                                                pickingAccountTarget =
                                                    BatchAccountPickTarget(slot = slot, entry = null, candidateIds = ids)
                                            },
                                        )
                                    }
                                }
                                if (missingCategoryTargets.expense.isNotEmpty()) {
                                    HigImportTextKey(
                                        text = "为 ${missingCategoryTargets.expense.size} 笔支出统一选择分类",
                                        onClick = {
                                            pickingBulkCategory =
                                                BatchBulkCategoryTarget(income = false, candidateIds = missingCategoryTargets.expense)
                                        },
                                    )
                                }
                                if (missingCategoryTargets.income.isNotEmpty()) {
                                    HigImportTextKey(
                                        text = "为 ${missingCategoryTargets.income.size} 笔收入统一选择分类",
                                        onClick = {
                                            pickingBulkCategory =
                                                BatchBulkCategoryTarget(income = true, candidateIds = missingCategoryTargets.income)
                                        },
                                    )
                                }
                            }
                        }
                    }
                    itemsIndexed(
                        items = groups.nonReady,
                        key = { _, entry -> "problem-${entry.candidateId.value}" },
                    ) { index, entry ->
                        val status = importBatchConfirmEntryStatus(entry, parseAmount, defaultCurrency)
                        val missingFields = (status as? ImportBatchConfirmEntryStatus.NeedsDecision)?.missingFields.orEmpty()
                        val actions =
                            buildList {
                                missingFields.mapNotNull { it.accountSlot() }.forEach { slot ->
                                    add(
                                        HigBatchRowAction(slot.pickActionLabel()) {
                                            pickingAccountTarget =
                                                BatchAccountPickTarget(slot = slot, entry = entry, candidateIds = setOf(entry.candidateId))
                                        },
                                    )
                                }
                                if (ImportMissingField.Category in missingFields) {
                                    add(HigBatchRowAction(HIG_IMPORT_BATCH_PICK_CATEGORY) { pickingCategoryFor = entry })
                                }
                                if (
                                    ImportMissingField.OriginalTransaction in missingFields ||
                                    ImportMissingField.LegAmounts in missingFields ||
                                    ImportMissingField.ConfirmedAt in missingFields
                                ) {
                                    add(HigBatchRowAction(HIG_IMPORT_BATCH_OPEN_CANDIDATE) { onOpenCandidate(entry.candidateId) })
                                }
                            }
                        HigBatchItemRow(
                            entry = entry,
                            title = higImportBatchConfirmTitle(entry, masked),
                            detail = importBatchConfirmCompactLine(entry, parseAmount, defaultCurrency),
                            onExcludeItem = onExcludeItem,
                            showDivider = index < groups.nonReady.lastIndex,
                            extraActions = actions,
                        )
                    }
                }
                if (groups.ready.isNotEmpty()) {
                    item(key = "ready-header") {
                        HigBatchGroupHeader(
                            title = "$HIG_IMPORT_BATCH_READY_GROUP（${groups.ready.size} 项）",
                            expanded = readyExpanded,
                            onToggle = { readyExpanded = !readyExpanded },
                        )
                    }
                    if (readyExpanded) {
                        itemsIndexed(
                            items = groups.ready,
                            key = { _, entry -> "ready-${entry.candidateId.value}" },
                        ) { index, entry ->
                            HigBatchItemRow(
                                entry = entry,
                                title = higImportBatchConfirmTitle(entry, masked),
                                detail = importBatchConfirmCompactLine(entry, parseAmount, defaultCurrency),
                                onExcludeItem = onExcludeItem,
                                showDivider = index < groups.ready.lastIndex,
                            )
                        }
                    }
                }
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().background(MiuixTheme.colorScheme.surface),
        ) {
            MiuixRowDivider()
            val skipNote = importBatchConfirmSkipNoteText(groups)
            if (skipNote.isNotEmpty()) {
                HigImportStandaloneLine(text = skipNote, color = MiuixTheme.colorScheme.error)
            }
            HigImportPrimaryButton(
                text = higImportBatchAuthorizeText(groups.ready.size),
                onClick = onAuthorize,
                enabled = higImportBatchAuthorizeEnabled(groups.ready.size),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = MIUIX_CARD_INSET, vertical = 8.dp)
                        .semantics { contentDescription = HIG_IMPORT_BATCH_AUTHORIZE_DESCRIPTION },
            )
        }
    }
    val pickingAccount = pickingAccountTarget
    if (pickingAccount != null) {
        val slot = pickingAccount.slot
        val activeChoices =
            catalogAccounts
                .filter { account -> account.active && account.kind == slot.accountKind }
                .map { account -> HigPickerOption(id = account.accountId.value, label = account.name) }
        HigAccountPicker(
            spec =
                HigPickerSpec(
                    title = slot.pickActionLabel(),
                    options = activeChoices,
                    selectedId =
                        pickingAccount.entry
                            ?.draft
                            ?.accountIdForSlot(slot)
                            ?.value,
                    onSelect = { accountId ->
                        val target = pickingAccountTarget
                        pickingAccountTarget = null
                        if (target != null) {
                            val chosen = AccountId(accountId)
                            if (target.entry != null) {
                                onUpdateAccount(target.entry.candidateId, target.slot, chosen)
                            } else {
                                onAssignAccount(target.candidateIds, target.slot, chosen)
                            }
                        }
                    },
                    notice =
                        when {
                            catalogLoadError != null && activeChoices.isEmpty() -> catalogLoadFailureMessage(catalogLoadError)
                            activeChoices.isEmpty() && catalogLoading -> HIG_IMPORT_ACCOUNT_LINK_CATALOG_LOADING
                            activeChoices.isEmpty() -> HIG_IMPORT_ACCOUNT_LINK_NO_LOCAL_ACCOUNTS
                            else -> null
                        },
                    retry =
                        if (catalogLoadError != null) {
                            onRetryCatalogLoad?.let { retry -> HigPickerAction(label = HIG_IMPORT_ACCOUNT_LINK_RETRY, onClick = retry) }
                        } else {
                            null
                        },
                    headerAction =
                        HigPickerAction(
                            label = HIG_IMPORT_BATCH_CREATE_ACCOUNT,
                            onClick = {
                                val target = pickingAccountTarget
                                pickingAccountTarget = null
                                if (target != null) onPrepareAccountCreate(target.slot, target.candidateIds)
                            },
                        ),
                ),
            onDismiss = { pickingAccountTarget = null },
        )
    }
    val pickingCategory = pickingCategoryFor
    if (pickingCategory != null) {
        val row = pickingCategory.row
        val options =
            row
                ?.let { candidate ->
                    importDecisionCategoryOptions(candidate.candidateKind, candidate.directionToken, incomeCategories, expenseCategories)
                }.orEmpty()
        HigAccountPicker(
            spec =
                HigPickerSpec(
                    title = HIG_IMPORT_BATCH_PICK_CATEGORY,
                    options = options.map { option -> HigPickerOption(id = option.categoryId.value, label = option.label) },
                    selectedId =
                        (pickingCategory.draft.categoryId ?: row?.route?.categoryId?.let(::CategoryId))?.value,
                    onSelect = { categoryId ->
                        val candidateId = pickingCategoryFor?.candidateId
                        pickingCategoryFor = null
                        if (candidateId != null) onUpdateCategory(candidateId, CategoryId(categoryId))
                    },
                    notice =
                        if (options.isEmpty()) {
                            if (catalogLoading) HIG_IMPORT_PREVIEW_CATALOG_LOADING else HIG_IMPORT_PREVIEW_CATALOG_EMPTY
                        } else {
                            null
                        },
                ),
            onDismiss = { pickingCategoryFor = null },
        )
    }
    val bulkCategory = pickingBulkCategory
    if (bulkCategory != null) {
        val options =
            importDecisionCategoryOptions(
                "ordinary_flow",
                if (bulkCategory.income) "in" else "out",
                incomeCategories,
                expenseCategories,
            )
        HigAccountPicker(
            spec =
                HigPickerSpec(
                    title = HIG_IMPORT_BATCH_PICK_CATEGORY,
                    options = options.map { option -> HigPickerOption(id = option.categoryId.value, label = option.label) },
                    selectedId = null,
                    onSelect = { categoryId ->
                        val target = pickingBulkCategory
                        pickingBulkCategory = null
                        if (target != null && target.candidateIds.isNotEmpty()) {
                            onBulkUpdateCategory(target.candidateIds, CategoryId(categoryId))
                        }
                    },
                    notice =
                        if (options.isEmpty()) {
                            if (catalogLoading) HIG_IMPORT_PREVIEW_CATALOG_LOADING else HIG_IMPORT_PREVIEW_CATALOG_EMPTY
                        } else {
                            null
                        },
                ),
            onDismiss = { pickingBulkCategory = null },
        )
    }
    if (catalogDialog != CatalogDialog.None) {
        CatalogDialogHost(
            dialog = catalogDialog,
            onEvent = onCatalogEvent,
            onSubmit = onCatalogSubmit,
            useMiuixStyle = true,
        )
    }
}

private data class BatchAccountPickTarget(
    val slot: ImportAccountSlot,
    val entry: ImportBatchConfirmItem?,
    val candidateIds: Set<ImportCandidateId>,
)

private data class BatchBulkCategoryTarget(
    val income: Boolean,
    val candidateIds: Set<ImportCandidateId>,
)

private data class HigBatchRowAction(
    val label: String,
    val onClick: () -> Unit,
)

@Composable
private fun HigBatchGroupHeader(
    title: String,
    expanded: Boolean,
    onToggle: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.body1,
            color = MiuixTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        if (onToggle != null) {
            HigImportTextKey(
                text = if (expanded) HIG_IMPORT_BATCH_COLLAPSE else HIG_IMPORT_BATCH_EXPAND,
                onClick = onToggle,
                modifier =
                    Modifier.semantics {
                        contentDescription = if (expanded) "收起$HIG_IMPORT_BATCH_READY_GROUP" else "展开$HIG_IMPORT_BATCH_READY_GROUP"
                    },
            )
        }
    }
}

/**
 * One authorization-page row: the P8 body's title and decision summary, plus the per-item exclusion
 * key that exists only while the page is open and only for an item that still has a row. The row
 * lives inside the page's one card (r1 P2-3), so consecutive rows are separated by the divider
 * hairline rather than by their own card.
 */
@Composable
private fun HigBatchItemRow(
    entry: ImportBatchConfirmItem,
    title: String,
    detail: String,
    onExcludeItem: (ImportCandidateId) -> Unit,
    showDivider: Boolean,
    extraActions: List<HigBatchRowAction> = emptyList(),
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
        ) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.onBackground,
            )
            Text(
                text = detail,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            // D-372 / PRODUCT_REQUIREMENTS L103: every presented item stays individually visible and
            // can be excluded BEFORE authorization; an authorized (in-flight) batch has no such action.
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (entry.row != null) {
                    HigImportTextKey(
                        text = importBatchExcludeItemText(),
                        onClick = { onExcludeItem(entry.candidateId) },
                        modifier = Modifier.semantics { contentDescription = importBatchExcludeItemText() },
                    )
                }
                extraActions.forEach { action ->
                    HigImportTextKey(
                        text = action.label,
                        onClick = action.onClick,
                        modifier = Modifier.semantics { contentDescription = action.label },
                    )
                }
            }
        }
        if (showDivider) MiuixRowDivider()
    }
}

/**
 * D-S4-4-1 (spec §10.7): the HIG face of the per-item dispatch page, entered from the host's
 * per-screen guard.
 *
 * The page has no back key while the run is live (the P8 body has none either): the two explicit
 * exits below stay the only ways out, and 放弃本次批量 is the danger action, so it is the last line and
 * the only error-coloured one. 顶部进度头固定；当前项、需核对/未入账单列默认展开，已入账与其余待派发
 * 折叠，避免几十项平铺。
 */
@Composable
internal fun HigImportBatchSubmittingScreen(
    state: P503AppState.ImportBatchSubmitting,
    onResume: () -> Unit,
    onAbandon: () -> Unit,
    onCheckUnknownItem: (ImportCandidateId) -> Unit,
) {
    val masked = LocalAmountMask.current
    val summary = importBatchProgressSummary(state)
    val current = importBatchSubmittingCurrentItem(state)
    val pending = importBatchSubmittingPendingItems(state)
    val remainingPending = if (current == null) pending else pending.filterNot { it.item.candidateId == current.item.candidateId }
    val attention = importBatchSubmittingAttentionItems(state)
    val confirmed = importBatchSubmittingConfirmedItems(state)
    val rowsById =
        state.overview.importReview
            ?.rows
            .orEmpty()
            .associateBy { it.candidateId }
    var pendingExpanded by remember { mutableStateOf(false) }
    var confirmedExpanded by remember { mutableStateOf(false) }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                .padding(top = MIUIX_PAGE_TOP_INSET),
    ) {
        HigLargeTitle(title = HIG_IMPORT_SUBMITTING_TITLE)
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 4.dp)) {
            Text(
                text = importBatchProgressText(summary),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.height(4.dp))
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .background(MiuixTheme.colorScheme.surfaceContainer),
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth(summary.fraction.coerceIn(0f, 1f))
                            .height(6.dp)
                            .background(MiuixTheme.colorScheme.primary),
                )
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 8.dp),
        ) {
            item(key = "note") { HigImportStandaloneLine(text = HIG_IMPORT_SUBMITTING_NOTE) }
            if (current != null) {
                item(key = "current-header") {
                    HigBatchGroupHeader(title = "正在入账", expanded = true, onToggle = null)
                }
                item(key = "current-${current.item.candidateId.value}") {
                    val ordinal = state.items.indexOfFirst { it.item.candidateId == current.item.candidateId } + 1
                    HigImportCardBlock {
                        HigImportSubmittingItemRow(
                            itemState = current,
                            ordinal = ordinal,
                            rowsById = rowsById,
                            masked = masked,
                            onCheckUnknownItem = onCheckUnknownItem,
                            showDivider = false,
                        )
                    }
                }
            }
            if (attention.isNotEmpty()) {
                item(key = "attention-header") {
                    HigBatchGroupHeader(title = "需核对 / 未入账（${attention.size} 项）", expanded = true, onToggle = null)
                }
                itemsIndexed(
                    items = attention,
                    key = { _, itemState -> "attention-${itemState.item.candidateId.value}" },
                ) { index, itemState ->
                    val ordinal = state.items.indexOfFirst { it.item.candidateId == itemState.item.candidateId } + 1
                    HigImportSubmittingItemRow(
                        itemState = itemState,
                        ordinal = ordinal,
                        rowsById = rowsById,
                        masked = masked,
                        onCheckUnknownItem = onCheckUnknownItem,
                        showDivider = index < attention.lastIndex,
                    )
                }
            }
            if (remainingPending.isNotEmpty()) {
                item(key = "pending-header") {
                    HigBatchGroupHeader(
                        title = "$HIG_IMPORT_BATCH_PENDING_GROUP（${remainingPending.size} 项）",
                        expanded = pendingExpanded,
                        onToggle = { pendingExpanded = !pendingExpanded },
                    )
                }
                if (pendingExpanded) {
                    itemsIndexed(
                        items = remainingPending,
                        key = { _, itemState -> "pending-${itemState.item.candidateId.value}" },
                    ) { index, itemState ->
                        val ordinal = state.items.indexOfFirst { it.item.candidateId == itemState.item.candidateId } + 1
                        HigImportSubmittingItemRow(
                            itemState = itemState,
                            ordinal = ordinal,
                            rowsById = rowsById,
                            masked = masked,
                            onCheckUnknownItem = onCheckUnknownItem,
                            showDivider = index < remainingPending.lastIndex,
                        )
                    }
                }
            }
            if (confirmed.isNotEmpty()) {
                item(key = "confirmed-header") {
                    HigBatchGroupHeader(
                        title = "已入账（${confirmed.size} 项）",
                        expanded = confirmedExpanded,
                        onToggle = { confirmedExpanded = !confirmedExpanded },
                    )
                }
                if (confirmedExpanded) {
                    itemsIndexed(
                        items = confirmed,
                        key = { _, itemState -> "confirmed-${itemState.item.candidateId.value}" },
                    ) { index, itemState ->
                        val ordinal = state.items.indexOfFirst { it.item.candidateId == itemState.item.candidateId } + 1
                        HigImportSubmittingItemRow(
                            itemState = itemState,
                            ordinal = ordinal,
                            rowsById = rowsById,
                            masked = masked,
                            onCheckUnknownItem = onCheckUnknownItem,
                            showDivider = index < confirmed.lastIndex,
                        )
                    }
                }
            }
            if (importBatchExitAvailable(state)) {
                item(key = "exits") {
                    Column(modifier = Modifier.padding(bottom = 12.dp)) {
                        HigImportStandaloneLine(
                            text = importBatchExitBannerText(state),
                            color = MiuixTheme.colorScheme.error,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(HIG_IMPORT_CARD_GAP),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            HigImportPrimaryButton(
                                text = importBatchResumeActionText(state),
                                onClick = onResume,
                                modifier = Modifier.semantics { contentDescription = importBatchResumeActionText(state) },
                            )
                            HigImportTextKey(
                                text = HIG_IMPORT_SUBMITTING_ABANDON,
                                onClick = onAbandon,
                                danger = true,
                                modifier = Modifier.semantics { contentDescription = HIG_IMPORT_SUBMITTING_ABANDON_DESCRIPTION },
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}

/** One dispatch-page row: readable title/amount first, then the progress sentence. */
@Composable
private fun HigImportSubmittingItemRow(
    itemState: ImportBatchSubmittingItem,
    ordinal: Int,
    rowsById: Map<ImportCandidateId, com.unifiedledger.application.ImportReviewRow>,
    masked: Boolean,
    onCheckUnknownItem: (ImportCandidateId) -> Unit,
    showDivider: Boolean,
) {
    val row = rowsById[itemState.item.candidateId]
    val title =
        if (row == null) {
            HIG_IMPORT_SUBMITTING_ORDINAL_PREFIX + ordinal + HIG_IMPORT_SUBMITTING_ORDINAL_SUFFIX
        } else {
            higMaskAmountSegment(importCandidateReadableTitle(row), importCandidateAmountText(row), masked)
        }
    Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
        ) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.onBackground,
            )
            Text(
                text = importBatchItemProgressText(itemState),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            if (itemState.outcome is ImportBatchItemOutcome.Unknown) {
                HigImportTextKey(
                    text = HIG_IMPORT_SUBMITTING_CHECK,
                    onClick = { onCheckUnknownItem(itemState.item.candidateId) },
                    modifier = Modifier.semantics { contentDescription = HIG_IMPORT_SUBMITTING_CHECK_DESCRIPTION },
                )
            }
        }
        if (showDivider) MiuixRowDivider()
    }
}
