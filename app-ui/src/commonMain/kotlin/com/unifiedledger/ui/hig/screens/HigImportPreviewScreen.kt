package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.ExpenseCategoryOption
import com.unifiedledger.application.ImportAccountLinkSummary
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.application.IncomeCategoryOption
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.ImportCandidateClass
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.ImportReviewView
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalUiPresentationProfile
import com.unifiedledger.ui.UiPresentationProfile
import com.unifiedledger.ui.classifyImportCandidate
import com.unifiedledger.ui.components.hig.HigAccountPicker
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.components.hig.HigPickerOption
import com.unifiedledger.ui.components.hig.HigPickerSpec
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.importBatchCanPreAppendSelect
import com.unifiedledger.ui.importCandidateAmountText
import com.unifiedledger.ui.importDecisionCategoryOptions
import com.unifiedledger.ui.importOccurredAtText
import com.unifiedledger.ui.importReviewNoticeText
import com.unifiedledger.ui.importReviewRowFlagBadges
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_DRAWER_BUTTON_TOP_INSET
import com.unifiedledger.ui.miuix.MIUIX_SHELL_BOTTOM_INSET
import com.unifiedledger.ui.miuix.MiuixBackLink
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixNoticeLine
import com.unifiedledger.ui.miuix.MiuixNoticeTone
import com.unifiedledger.ui.miuix.MiuixPageLine
import com.unifiedledger.ui.miuix.MiuixPrimaryButton
import com.unifiedledger.ui.miuix.MiuixTextKey
import com.unifiedledger.ui.selectable
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** D-376 batch 3B: step 2's page words. */
internal const val HIG_IMPORT_PREVIEW_BACK: String = "返回"
internal const val HIG_IMPORT_PREVIEW_LOAD_MORE: String = "加载更多明细"
internal const val HIG_IMPORT_PREVIEW_LOADING: String = "正在读取明细……"
internal const val HIG_IMPORT_PREVIEW_RETRY: String = "重试"
internal const val HIG_IMPORT_PREVIEW_EMPTY: String = "还没有可导入的明细。"
internal const val HIG_IMPORT_PREVIEW_SELECT_ALL: String = "全选"

/** Review: the per-row selection checkbox's accessibility description. */
internal const val HIG_IMPORT_PREVIEW_SELECT_ROW: String = "选择这笔明细"
internal const val HIG_IMPORT_PREVIEW_CANCEL: String = "取消"
internal const val HIG_IMPORT_PREVIEW_PICK_CATEGORY: String = "选择分类"
internal const val HIG_IMPORT_PREVIEW_CATEGORY_PREFIX: String = "分类："
internal const val HIG_IMPORT_PREVIEW_NO_READABLE: String = "未提供对方信息"
internal const val HIG_IMPORT_PREVIEW_NO_ACCOUNT: String = "未关联账户"
internal const val HIG_IMPORT_PREVIEW_CATALOG_LOADING: String = "分类目录正在加载……"
internal const val HIG_IMPORT_PREVIEW_CATALOG_EMPTY: String = "暂无可用分类"
internal const val HIG_IMPORT_PREVIEW_PICK_ACCOUNT: String = "选择账户"
internal const val HIG_IMPORT_PREVIEW_FILTER_ALL: String = "全部"
internal const val HIG_IMPORT_PREVIEW_FILTER_NOT_IMPORTED: String = "未入账"
internal const val HIG_IMPORT_PREVIEW_FILTER_UNLINKED: String = "未关联账户"
internal const val HIG_IMPORT_PREVIEW_BATCH_ASSIGN_PREFIX: String = "为 "
internal const val HIG_IMPORT_PREVIEW_BATCH_ASSIGN_SUFFIX: String = " 笔未关联记录统一指定账户"

/** A1: the three lightweight in-memory preview filters (never changes paging or the read contract). */
internal enum class HigImportPreviewFilter {
    ALL,
    NOT_IMPORTED,
    UNLINKED,
}

internal fun higImportPreviewFilterLabel(filter: HigImportPreviewFilter): String =
    when (filter) {
        HigImportPreviewFilter.ALL -> HIG_IMPORT_PREVIEW_FILTER_ALL
        HigImportPreviewFilter.NOT_IMPORTED -> HIG_IMPORT_PREVIEW_FILTER_NOT_IMPORTED
        HigImportPreviewFilter.UNLINKED -> HIG_IMPORT_PREVIEW_FILTER_UNLINKED
    }

internal fun higImportPreviewBatchAssignText(count: Int): String = "$HIG_IMPORT_PREVIEW_BATCH_ASSIGN_PREFIX$count$HIG_IMPORT_PREVIEW_BATCH_ASSIGN_SUFFIX"

/** The three compact counts of the summary strip. */
internal data class HigImportPreviewCounts(
    val importable: Int,
    val refund: Int,
    val suspectedDuplicate: Int,
    val unlinkedAccounts: Int = 0,
)

/** 「可导入（N 笔未关联账户） / 退款 / 疑似重复」 of the loaded window. */
internal fun higImportPreviewCounts(
    rows: List<ImportReviewRow>,
    unlinkedAccounts: Int = 0,
): HigImportPreviewCounts =
    HigImportPreviewCounts(
        importable = rows.count { row -> classifyImportCandidate(row).selectable || importBatchCanPreAppendSelect(row) },
        refund = rows.count { row -> "退款" in importReviewRowFlagBadges(row) },
        suspectedDuplicate = rows.count { row -> classifyImportCandidate(row) == ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW },
        unlinkedAccounts = unlinkedAccounts,
    )

/** The summary strip's one sentence. */
internal fun higImportPreviewSummaryText(counts: HigImportPreviewCounts): String {
    val importable =
        if (counts.unlinkedAccounts > 0) {
            "${counts.importable}（${counts.unlinkedAccounts} 笔未关联账户）"
        } else {
            counts.importable.toString()
        }
    return "可导入 $importable · 退款 ${counts.refund} · 疑似重复 ${counts.suspectedDuplicate}"
}

/** The header's exact loaded count. */
internal fun higImportPreviewTitle(loaded: Int): String = "共 $loaded 笔明细"

/** The header's exact selected count. */
internal fun higImportPreviewSelectionText(selected: Int): String = "已选 $selected 笔"

/** A3: while more pages exist, the subtitle states the loaded/total progress beside the selection. */
internal fun higImportPreviewLoadedSelectionText(
    loaded: Int,
    total: Int,
    selected: Int,
): String = "已加载 $loaded / $total 笔 · 已选 $selected 笔"

/** A1: the row ids whose account column currently reads 未关联账户. */
internal fun higImportPreviewUnlinkedRowIds(
    rows: List<ImportReviewRow>,
    links: List<ImportAccountLinkSummary>,
    drafts: Map<ImportCandidateId, ImportDecisionDraft>,
    catalogAccounts: List<ManageableAccountView>,
): Set<ImportCandidateId> =
    rows
        .filter { row ->
            higImportPreviewAccountName(row, drafts[row.candidateId], links, catalogAccounts) == HIG_IMPORT_PREVIEW_NO_ACCOUNT
        }.map { row -> row.candidateId }
        .toSet()

/** A1: the in-memory filter over the already-loaded rows only. */
internal fun higImportPreviewFilterRows(
    rows: List<ImportReviewRow>,
    filter: HigImportPreviewFilter,
    unlinkedIds: Set<ImportCandidateId>,
): List<ImportReviewRow> =
    when (filter) {
        HigImportPreviewFilter.ALL -> rows
        HigImportPreviewFilter.NOT_IMPORTED -> rows.filter { row -> row.candidateStatus == "pending_confirmation" || row.candidateStatus == "incomplete" }
        HigImportPreviewFilter.UNLINKED -> rows.filter { row -> row.candidateId in unlinkedIds }
    }

/** The bottom action's counted label. */
internal fun higImportPreviewImportLabel(selected: Int): String = "导入 $selected 笔"

/**
 * The compact badges of one preview row: the readable source markers (红包 / 退款 / route flags) plus
 * the duplicate and resolution states. Neutral/primary tone only — a resolved row is never red.
 */
internal fun higImportPreviewBadges(row: ImportReviewRow): List<String> =
    buildList {
        addAll(importReviewRowFlagBadges(row))
        if (classifyImportCandidate(row) == ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW) {
            add("疑似重复")
        }
        when (row.candidateStatus) {
            "confirmed" -> add("已确认")
            "rejected" -> add("已拒绝")
        }
    }.distinct()

/** The human-readable row title: the source's item/counterparty texts, else one honest fallback. */
internal fun higImportPreviewReadableText(row: ImportReviewRow): String {
    val fields = row.readableFields
    val texts =
        listOfNotNull(fields?.itemText, fields?.counterpartyText)
            .map { text -> text.trim() }
            .filter { text -> text.isNotEmpty() && text != "/" }
            .distinct()
    return if (texts.isEmpty()) HIG_IMPORT_PREVIEW_NO_READABLE else texts.joinToString(" · ")
}

/** The selected category's label, or null when the row has no category choice yet. */
internal fun higImportPreviewCategoryLabel(
    row: ImportReviewRow,
    draft: ImportDecisionDraft?,
    incomeCategories: List<IncomeCategoryOption>,
    expenseCategories: List<ExpenseCategoryOption>,
): String? {
    val categoryId = draft?.categoryId ?: row.route?.categoryId?.let(::CategoryId) ?: return null
    return importDecisionCategoryOptions(row.candidateKind, row.directionToken, incomeCategories, expenseCategories)
        .firstOrNull { option -> option.categoryId == categoryId }
        ?.label
}

/**
 * The mapped local account name of one row: the Step 1 source-key mapping first, then the draft's
 * own account leg (the self-entry path carries names in its draft rather than an account key).
 */
internal fun higImportPreviewAccountName(
    row: ImportReviewRow,
    draft: ImportDecisionDraft?,
    links: List<ImportAccountLinkSummary>,
    catalogAccounts: List<ManageableAccountView>,
): String {
    val key = row.readableFields?.accountLinkKey
    val mappedId =
        key?.let { sourceKey -> links.firstOrNull { link -> link.accountLinkKey == sourceKey }?.mappedAccountId }
            ?: draft?.fundingAccountId
            ?: draft?.fromAccountId
            ?: draft?.toAccountId
            ?: draft?.assetAccountId
            ?: draft?.creditLiabilityAccountId
            ?: return HIG_IMPORT_PREVIEW_NO_ACCOUNT
    return catalogAccounts.firstOrNull { account -> account.accountId == mappedId && account.active }?.name ?: HIG_IMPORT_PREVIEW_NO_ACCOUNT
}

/**
 * D-376 batch 3B: step 2 — the session's loaded candidates as clean consumer rows: a selection box,
 * an inline category chip, the readable source description with its time and compact badges, and the
 * exact amount with its mapped local account. The row itself opens the candidate detail for deep
 * edits. Paging is incremental and stays safe for the 10,000-row intake cap: the list is lazy and
 * the footer asks for the next page instead of composing the whole session.
 *
 * No UUID or technical rule code is painted on this canvas; those live in the candidate detail's
 * collapsible 技术详情 block.
 */
@Composable
internal fun HigImportPreviewScreen(
    view: ImportReviewView?,
    links: List<ImportAccountLinkSummary>,
    catalogAccounts: List<ManageableAccountView>,
    incomeCategories: List<IncomeCategoryOption>,
    expenseCategories: List<ExpenseCategoryOption>,
    catalogLoading: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onSelectCandidate: (ImportCandidateId) -> Unit,
    onToggleSelection: (ImportCandidateId) -> Unit,
    onUpdateCategory: (ImportCandidateId, CategoryId) -> Unit,
    onUpdateFundingAccount: (ImportCandidateId, AccountId) -> Unit = { _, _ -> },
    onAssignFundingAccount: (Set<ImportCandidateId>, AccountId) -> Unit = { _, _ -> },
    onSelectAll: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onRequestBatchConfirm: () -> Unit,
) {
    val masked = LocalAmountMask.current
    val profile = LocalUiPresentationProfile.current
    val rows = view?.rows.orEmpty()
    val selectedIds = view?.selectedCandidateIds.orEmpty()
    val eligibleRows = rows.filter { row -> classifyImportCandidate(row).selectable || importBatchCanPreAppendSelect(row) }
    val allSelected = eligibleRows.isNotEmpty() && eligibleRows.all { row -> row.candidateId in selectedIds }
    val unlinkedIds =
        remember(rows, links, view?.decisionDrafts, catalogAccounts) {
            higImportPreviewUnlinkedRowIds(rows, links, view?.decisionDrafts.orEmpty(), catalogAccounts)
        }
    val counts = remember(rows, unlinkedIds) { higImportPreviewCounts(rows, unlinkedAccounts = unlinkedIds.size) }
    var pickingCategoryFor by remember { mutableStateOf<ImportReviewRow?>(null) }
    var pickingAccountFor by remember { mutableStateOf<ImportReviewRow?>(null) }
    var assigningUnlinked by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf(HigImportPreviewFilter.ALL) }
    val visibleRows = remember(rows, filter, unlinkedIds) { higImportPreviewFilterRows(rows, filter, unlinkedIds) }
    val totalCount = view?.totalCount
    val showProgress = totalCount != null && totalCount > rows.size
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                .padding(top = MIUIX_DRAWER_BUTTON_TOP_INSET, bottom = MIUIX_SHELL_BOTTOM_INSET),
    ) {
        Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
            MiuixBackLink(label = HIG_IMPORT_PREVIEW_BACK, onClick = onBack)
            HigLargeTitle(
                title = higImportPreviewTitle(totalCount ?: rows.size),
                subtitle =
                    if (showProgress && totalCount != null) {
                        higImportPreviewLoadedSelectionText(rows.size, totalCount, selectedIds.size)
                    } else {
                        higImportPreviewSelectionText(selectedIds.size)
                    },
            )
            Text(
                text = higImportPreviewSummaryText(counts),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 4.dp),
            )
            if (unlinkedIds.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
                    horizontalArrangement = Arrangement.Start,
                ) {
                    MiuixTextKey(
                        text = higImportPreviewBatchAssignText(unlinkedIds.size),
                        onClick = {
                            pickingAccountFor = null
                            assigningUnlinked = true
                        },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HigImportPreviewFilter.entries.forEach { option ->
                    val selected = option == filter
                    Text(
                        text = higImportPreviewFilterLabel(option),
                        style = MiuixTheme.textStyles.body2,
                        color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) MiuixTheme.colorScheme.surfaceContainer else MiuixTheme.colorScheme.surface,
                                ).clickable { filter = option }
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        maxLines = 1,
                    )
                }
            }
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 8.dp),
            ) {
                when {
                    view == null -> {
                        item(key = "preview-loading") {
                            MiuixPageLine(text = HIG_IMPORT_PREVIEW_LOADING)
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
                                horizontalArrangement = Arrangement.Start,
                            ) {
                                MiuixTextKey(text = HIG_IMPORT_PREVIEW_RETRY, onClick = onRefresh)
                            }
                        }
                    }
                    rows.isEmpty() -> {
                        item(key = "preview-empty") {
                            val notice = view?.notice
                            if (notice != null) {
                                // Review B1: a failed read that landed zero rows is NEVER the
                                // genuine empty state — show the typed notice and a retry.
                                MiuixNoticeLine(text = importReviewNoticeText(notice), tone = MiuixNoticeTone.Error)
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
                                    horizontalArrangement = Arrangement.Start,
                                ) {
                                    MiuixTextKey(text = HIG_IMPORT_PREVIEW_RETRY, onClick = onRefresh)
                                }
                            } else {
                                MiuixPageLine(text = HIG_IMPORT_PREVIEW_EMPTY)
                            }
                        }
                    }
                    else -> {
                        view?.notice?.let { notice ->
                            item(key = "preview-notice") {
                                MiuixNoticeLine(text = importReviewNoticeText(notice), tone = MiuixNoticeTone.Error)
                            }
                        }
                        items(items = visibleRows, key = { row -> row.candidateId.value }) { row ->
                            HigImportPreviewRow(
                                row = row,
                                selected = row.candidateId in selectedIds,
                                masked = masked,
                                profile = profile,
                                accountName =
                                    higImportPreviewAccountName(
                                        row = row,
                                        draft = view.decisionDrafts[row.candidateId],
                                        links = links,
                                        catalogAccounts = catalogAccounts,
                                    ),
                                categoryLabel =
                                    higImportPreviewCategoryLabel(
                                        row = row,
                                        draft = view.decisionDrafts[row.candidateId],
                                        incomeCategories = incomeCategories,
                                        expenseCategories = expenseCategories,
                                    ),
                                onToggleSelection = onToggleSelection,
                                onSelectCandidate = onSelectCandidate,
                                onPickCategory = { pickingCategoryFor = row },
                                onPickAccount = {
                                    assigningUnlinked = false
                                    pickingAccountFor = row
                                },
                            )
                        }
                        if (view.nextAfterCandidateId != null) {
                            item(key = "preview-load-more") {
                                // Near-bottom trigger: the footer enters composition only as the list
                                // approaches its end, so a 10,000-row session walks one page at a time.
                                LaunchedEffect(rows.size, view.nextAfterCandidateId) { onLoadMore() }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    MiuixTextKey(text = HIG_IMPORT_PREVIEW_LOAD_MORE, onClick = onLoadMore)
                                }
                            }
                        }
                    }
                }
            }
        }
        Column(modifier = Modifier.fillMaxWidth().background(MiuixTheme.colorScheme.surface)) {
            HorizontalDivider(
                modifier = Modifier.fillMaxWidth(),
                thickness = 0.5.dp,
                color = MiuixTheme.colorScheme.dividerLine,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f).clickable { onSelectAll(!allSelected) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        state = ToggleableState(allSelected),
                        onClick = { onSelectAll(!allSelected) },
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = HIG_IMPORT_PREVIEW_SELECT_ALL,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                MiuixTextKey(text = HIG_IMPORT_PREVIEW_CANCEL, onClick = onCancel)
                Spacer(Modifier.width(4.dp))
                MiuixPrimaryButton(
                    text = higImportPreviewImportLabel(selectedIds.size),
                    onClick = onRequestBatchConfirm,
                    enabled = selectedIds.isNotEmpty(),
                )
            }
        }
    }
    val picking = pickingCategoryFor
    if (picking != null) {
        val options =
            importDecisionCategoryOptions(
                picking.candidateKind,
                picking.directionToken,
                incomeCategories,
                expenseCategories,
            )
        HigAccountPicker(
            spec =
                HigPickerSpec(
                    title = HIG_IMPORT_PREVIEW_PICK_CATEGORY,
                    options = options.map { option -> HigPickerOption(id = option.categoryId.value, label = option.label) },
                    selectedId =
                        (view?.decisionDrafts?.get(picking.candidateId)?.categoryId ?: picking.route?.categoryId?.let(::CategoryId))
                            ?.value,
                    onSelect = { categoryId ->
                        pickingCategoryFor = null
                        onUpdateCategory(picking.candidateId, CategoryId(categoryId))
                    },
                    notice =
                        if (options.isEmpty()) {
                            if (catalogLoading) {
                                HIG_IMPORT_PREVIEW_CATALOG_LOADING
                            } else {
                                HIG_IMPORT_PREVIEW_CATALOG_EMPTY
                            }
                        } else {
                            null
                        },
                ),
            onDismiss = { pickingCategoryFor = null },
        )
    }
    val pickingAccount = pickingAccountFor
    if (pickingAccount != null || assigningUnlinked) {
        val accountOptions =
            catalogAccounts
                .filter { account -> account.active && (account.kind == AccountKind.ASSET || account.kind == AccountKind.LIABILITY) }
                .map { account ->
                    HigPickerOption(
                        id = account.accountId.value,
                        label = account.name,
                    )
                }
        val selectedId =
            pickingAccount?.let { row ->
                higImportPreviewAccountName(row, view?.decisionDrafts?.get(row.candidateId), links, catalogAccounts)
                    .takeIf { it != HIG_IMPORT_PREVIEW_NO_ACCOUNT }
                    ?.let { name -> catalogAccounts.firstOrNull { it.name == name && it.active }?.accountId?.value }
            }
        HigAccountPicker(
            spec =
                HigPickerSpec(
                    title = HIG_IMPORT_PREVIEW_PICK_ACCOUNT,
                    options = accountOptions,
                    selectedId = selectedId,
                    onSelect = { accountId ->
                        val chosenRow = pickingAccountFor
                        val assignAllUnlinked = assigningUnlinked
                        pickingAccountFor = null
                        assigningUnlinked = false
                        if (assignAllUnlinked) {
                            onAssignFundingAccount(unlinkedIds, AccountId(accountId))
                        } else if (chosenRow != null) {
                            onUpdateFundingAccount(chosenRow.candidateId, AccountId(accountId))
                        }
                    },
                    notice =
                        if (accountOptions.isEmpty()) {
                            if (catalogLoading) HIG_IMPORT_PREVIEW_CATALOG_LOADING else HIG_IMPORT_ACCOUNT_LINK_NO_LOCAL_ACCOUNTS
                        } else {
                            null
                        },
                ),
            onDismiss = {
                pickingAccountFor = null
                assigningUnlinked = false
            },
        )
    }
}

/** One preview row: selection box, category chip, readable facts and badges, exact amount + account. */
@Composable
private fun HigImportPreviewRow(
    row: ImportReviewRow,
    selected: Boolean,
    masked: Boolean,
    profile: UiPresentationProfile,
    accountName: String,
    categoryLabel: String?,
    onToggleSelection: (ImportCandidateId) -> Unit,
    onSelectCandidate: (ImportCandidateId) -> Unit,
    onPickCategory: () -> Unit,
    onPickAccount: () -> Unit,
) {
    val selectable = classifyImportCandidate(row).selectable || importBatchCanPreAppendSelect(row)
    val badges = remember(row) { higImportPreviewBadges(row) }
    MiuixCardGroup(modifier = Modifier.padding(bottom = HIG_IMPORT_CARD_GAP)) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = { onSelectCandidate(row.candidateId) })
                    .padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectable) {
                Checkbox(
                    state = ToggleableState(selected),
                    onClick = { onToggleSelection(row.candidateId) },
                    modifier = Modifier.semantics { contentDescription = HIG_IMPORT_PREVIEW_SELECT_ROW },
                )
            } else {
                Spacer(Modifier.width(HIG_IMPORT_SELECT_SLOT))
            }
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MiuixTheme.colorScheme.surfaceContainer)
                            .clickable(onClick = onPickCategory)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text =
                            categoryLabel?.let { label -> HIG_IMPORT_PREVIEW_CATEGORY_PREFIX + label }
                                ?: HIG_IMPORT_PREVIEW_PICK_CATEGORY,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = higImportPreviewReadableText(row),
                    style = MiuixTheme.textStyles.body1,
                    color = MiuixTheme.colorScheme.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                row.occurredAt?.let { occurredAt ->
                    Text(
                        text = importOccurredAtText(occurredAt, profile),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (badges.isNotEmpty()) {
                    Text(
                        text = badges.joinToString(" · "),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Column(
                modifier = Modifier.widthIn(min = 72.dp, max = 148.dp),
                horizontalAlignment = Alignment.End,
            ) {
                Text(
                    text = higMaskedAmount(importCandidateAmountText(row), masked),
                    style = MiuixTheme.textStyles.body1,
                    color = MiuixTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MiuixTheme.colorScheme.surfaceContainer)
                            .clickable(onClick = onPickAccount)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = accountName,
                        style = MiuixTheme.textStyles.body2,
                        color = if (accountName == HIG_IMPORT_PREVIEW_NO_ACCOUNT) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
