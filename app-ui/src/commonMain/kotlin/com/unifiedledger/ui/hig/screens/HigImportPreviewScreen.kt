package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import androidx.compose.ui.semantics.Role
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
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.ui.CatalogDialog
import com.unifiedledger.ui.CatalogDialogHost
import com.unifiedledger.ui.CatalogNotice
import com.unifiedledger.ui.ImportAccountSlot
import com.unifiedledger.ui.ImportCandidateClass
import com.unifiedledger.ui.ImportDecisionDraft
import com.unifiedledger.ui.ImportReviewView
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalUiPresentationProfile
import com.unifiedledger.ui.P503UiEvent
import com.unifiedledger.ui.UiPresentationProfile
import com.unifiedledger.ui.accountIdForSlot
import com.unifiedledger.ui.bulkPickLabel
import com.unifiedledger.ui.classifyImportCandidate
import com.unifiedledger.ui.components.hig.HigAccountPicker
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.components.hig.HigPickerAction
import com.unifiedledger.ui.components.hig.HigPickerOption
import com.unifiedledger.ui.components.hig.HigPickerSpec
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.importBatchCanPreAppendSelect
import com.unifiedledger.ui.importCandidateAccountSlots
import com.unifiedledger.ui.importCandidateAmountText
import com.unifiedledger.ui.importDecisionCategoryOptions
import com.unifiedledger.ui.importExpenseAndIncomeFilterIncludes
import com.unifiedledger.ui.importOccurredAtText
import com.unifiedledger.ui.importPreviewBulkTargets
import com.unifiedledger.ui.importReviewImportableRows
import com.unifiedledger.ui.importReviewNoticeText
import com.unifiedledger.ui.importReviewRowFlagBadges
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_PAGE_TOP_INSET
import com.unifiedledger.ui.miuix.MiuixBackLink
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixNoticeLine
import com.unifiedledger.ui.miuix.MiuixNoticeTone
import com.unifiedledger.ui.miuix.MiuixPageLine
import com.unifiedledger.ui.miuix.MiuixPrimaryButton
import com.unifiedledger.ui.miuix.MiuixTextKey
import com.unifiedledger.ui.pickActionLabel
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
internal const val HIG_IMPORT_PREVIEW_FILTER_LOADED_HINT: String = "仅筛选已加载记录"
internal const val HIG_IMPORT_PREVIEW_NON_IMPORTABLE_PREFIX: String = "另有 "
internal const val HIG_IMPORT_PREVIEW_NON_IMPORTABLE_SUFFIX: String = " 笔不可导入"
internal const val HIG_IMPORT_PREVIEW_EXPAND: String = "展开"
internal const val HIG_IMPORT_PREVIEW_COLLAPSE: String = "收起"
internal const val HIG_IMPORT_PREVIEW_CREATE_ACCOUNT: String = "＋ 新建账户"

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
): HigImportPreviewCounts {
    val importableRows = importReviewImportableRows(rows)
    return HigImportPreviewCounts(
        importable = importableRows.size,
        refund = rows.count { row -> "退款" in importReviewRowFlagBadges(row) },
        suspectedDuplicate = rows.count { row -> classifyImportCandidate(row) == ImportCandidateClass.SUSPECTED_DUPLICATE_PENDING_REVIEW },
        // 可导入行里缺任何所需账户的笔数；永远不超过可导入总数。
        unlinkedAccounts = unlinkedAccounts.coerceIn(0, importableRows.size),
    )
}

/** The summary strip's one sentence (无歧义：未关联账户只可能是可导入行的子集). */
internal fun higImportPreviewSummaryText(counts: HigImportPreviewCounts): String {
    val unlinked = counts.unlinkedAccounts.coerceIn(0, counts.importable)
    return if (unlinked > 0) {
        "可导入 ${counts.importable} 笔 · 其中 $unlinked 笔未关联账户"
    } else {
        "可导入 ${counts.importable} 笔"
    }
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

/** A1: the row ids whose account column currently reads 未关联账户 (only importable rows). */
internal fun higImportPreviewUnlinkedRowIds(
    rows: List<ImportReviewRow>,
    links: List<ImportAccountLinkSummary>,
    drafts: Map<ImportCandidateId, ImportDecisionDraft>,
    catalogAccounts: List<ManageableAccountView>,
): Set<ImportCandidateId> =
    importReviewImportableRows(rows)
        .filter { row -> higImportPreviewAccountDisplay(row, drafts[row.candidateId], links, catalogAccounts).missingSlots.isNotEmpty() }
        .map { row -> row.candidateId }
        .toSet()

/** A1: 当前筛选范围内的可导入行 / 已确认（已入账）行 / 真正不可导入行分区（不可导入行不占首屏主列表）。 */
internal data class HigImportPreviewSections(
    val importable: List<ImportReviewRow>,
    val confirmed: List<ImportReviewRow>,
    val nonImportable: List<ImportReviewRow>,
)

/** 已确认（已入账）的行：在「全部」下留在主列表展示，不归入不可导入折叠区，也不计入可导入/未关联账户。 */
internal fun importPreviewRowIsConfirmed(row: ImportReviewRow): Boolean = row.candidateStatus == "confirmed"

internal fun higImportPreviewSections(
    rows: List<ImportReviewRow>,
    filter: HigImportPreviewFilter,
    unlinkedIds: Set<ImportCandidateId>,
    onlyExpenseAndIncome: Boolean = false,
): HigImportPreviewSections {
    val filtered = higImportPreviewFilterRows(rows, filter, unlinkedIds)
    val scoped = if (onlyExpenseAndIncome) filtered.filter(::importExpenseAndIncomeFilterIncludes) else filtered
    val importablePredicate = { row: ImportReviewRow -> classifyImportCandidate(row).selectable || importBatchCanPreAppendSelect(row) }
    val importable = scoped.filter(importablePredicate)
    val confirmed = scoped.filter { row -> !importablePredicate(row) && importPreviewRowIsConfirmed(row) }
    val nonImportable = scoped.filter { row -> !importablePredicate(row) && !importPreviewRowIsConfirmed(row) }
    return HigImportPreviewSections(importable = importable, confirmed = confirmed, nonImportable = nonImportable)
}

/** 已达单次全量加载上限时 Step 2 的提示文案。 */
internal const val HIG_IMPORT_PREVIEW_CAP_REACHED: String = "已达单次全量加载上限 10,000 笔，可先导入当前已加载明细"

/**
 * Step 2 主按钮是否进入「加载并导入全部」模式：还有未加载页、当前没有因「已加载页存在可导入行却手动
 * 取消全选」而清空选择，且未达到单次全量加载上限。已达上限时放行当前已加载明细直接批量确认。
 */
internal fun higImportPreviewShouldLoadAll(
    nextAfterCandidateId: String?,
    selectedCount: Int,
    eligibleLoadedCount: Int,
    allLoadedSelected: Boolean,
    importAllRequested: Boolean,
    manualTouched: Boolean,
    importAllCapReached: Boolean,
): Boolean {
    if (importAllCapReached) return false
    if (nextAfterCandidateId == null) return false
    return allLoadedSelected ||
        (selectedCount == 0 && eligibleLoadedCount == 0) ||
        importAllRequested ||
        !manualTouched
}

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

/** The bottom action's counted label; when unloaded pages exist in 全选 mode names the load-all action. */
internal fun higImportPreviewImportLabel(
    selected: Int,
    nextAfterCandidateId: String? = null,
    totalCount: Int? = null,
    importAllInProgress: Boolean = false,
    loadedCount: Int = 0,
    allLoadedSelected: Boolean = false,
): String =
    when {
        importAllInProgress ->
            if (totalCount != null) "正在加载全部明细（$loadedCount / $totalCount）……" else "正在加载剩余明细……"
        nextAfterCandidateId != null && (allLoadedSelected || selected == 0) ->
            if (totalCount != null) "加载并导入全部 $totalCount 笔" else "加载并导入全部剩余明细"
        else -> "导入 $selected 笔"
    }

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
 * A1: the real account id for one row's slot — draft field first, then Step 1's source-key mapping
 * for the funding slot only (never name lookup).
 */
internal fun higImportPreviewAccountIdForSlot(
    row: ImportReviewRow,
    slot: ImportAccountSlot,
    draft: ImportDecisionDraft?,
    links: List<ImportAccountLinkSummary>,
): AccountId? {
    val fromDraft = draft?.accountIdForSlot(slot)
    if (fromDraft != null) return fromDraft
    if (slot == ImportAccountSlot.Funding) {
        val key = row.readableFields?.accountLinkKey
        return key?.let { sourceKey -> links.firstOrNull { link -> link.accountLinkKey == sourceKey }?.mappedAccountId }
    }
    return null
}

/** A1: one row's account capsule display across all its required slots. */
internal data class HigImportPreviewAccountDisplay(
    val text: String,
    val missingSlots: List<ImportAccountSlot>,
    val resolvedSlots: List<Pair<ImportAccountSlot, AccountId>>,
)

internal fun higImportPreviewAccountDisplay(
    row: ImportReviewRow,
    draft: ImportDecisionDraft?,
    links: List<ImportAccountLinkSummary>,
    catalogAccounts: List<ManageableAccountView>,
): HigImportPreviewAccountDisplay {
    val slots = importCandidateAccountSlots(row)
    if (slots.isEmpty()) {
        val legacyName = higImportPreviewAccountName(row, draft, links, catalogAccounts)
        return HigImportPreviewAccountDisplay(
            text = legacyName,
            missingSlots = emptyList(),
            resolvedSlots = emptyList(),
        )
    }
    val resolved =
        slots.mapNotNull { slot ->
            val id = higImportPreviewAccountIdForSlot(row, slot, draft, links)
            if (id != null && catalogAccounts.any { it.accountId == id && it.active }) slot to id else null
        }
    val resolvedById = resolved.toMap()
    val missingSlots = slots.filter { it !in resolvedById }
    val text =
        when {
            missingSlots.size > 1 -> "还缺 ${missingSlots.size} 个账户"
            missingSlots.size == 1 -> HIG_IMPORT_PREVIEW_NO_ACCOUNT
            else ->
                resolved
                    .mapNotNull { (_, id) -> catalogAccounts.firstOrNull { it.accountId == id && it.active }?.name }
                    .joinToString(" · ")
                    .ifEmpty { HIG_IMPORT_PREVIEW_NO_ACCOUNT }
        }
    return HigImportPreviewAccountDisplay(text = text, missingSlots = missingSlots, resolvedSlots = resolved)
}

/** A1: importable rows whose Funding slot is still missing (bulk funding action target only). */
internal fun higImportPreviewMissingSlotRowIds(
    rows: List<ImportReviewRow>,
    slot: ImportAccountSlot,
    links: List<ImportAccountLinkSummary>,
    drafts: Map<ImportCandidateId, ImportDecisionDraft>,
): Set<ImportCandidateId> =
    importReviewImportableRows(rows)
        .filter { row ->
            slot in importCandidateAccountSlots(row) &&
                higImportPreviewAccountIdForSlot(row, slot, drafts[row.candidateId], links) == null
        }.map { it.candidateId }
        .toSet()

/** A1: shorten long numeric/order tokens so a narrow title column never wraps one digit per line. */
internal fun higImportShortenLongToken(
    token: String,
    maxLength: Int = 14,
): String {
    val text = token.trim()
    if (text.length <= maxLength) return text
    val digits = text.count { it.isDigit() }
    return when {
        digits == text.length -> "尾号 ${text.takeLast(4)}"
        digits >= 10 -> "${text.take(4)}…${text.takeLast(4)}"
        else -> text
    }
}

/** A1: the readable row title with long order/number tokens shortened (merchant/item prefers first). */
internal fun higImportPreviewDisplayTitle(row: ImportReviewRow): String {
    val fields = row.readableFields
    val parts =
        listOfNotNull(fields?.itemText, fields?.counterpartyText)
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "/" }
            .distinct()
    if (parts.isEmpty()) return HIG_IMPORT_PREVIEW_NO_READABLE
    return parts
        .joinToString(" · ") { part ->
            part.split(" ").joinToString(" ") { token -> higImportShortenLongToken(token) }
        }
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
    onUpdateAccount: (ImportCandidateId, ImportAccountSlot, AccountId) -> Unit = { candidateId, slot, accountId ->
        if (slot == ImportAccountSlot.Funding) onUpdateFundingAccount(candidateId, accountId)
    },
    onAssignAccount: (Set<ImportCandidateId>, ImportAccountSlot, AccountId) -> Unit = { candidateIds, slot, accountId ->
        if (slot == ImportAccountSlot.Funding) onAssignFundingAccount(candidateIds, accountId)
    },
    onBulkUpdateCategory: (Set<ImportCandidateId>, CategoryId) -> Unit = { candidateIds, categoryId ->
        candidateIds.forEach { candidateId -> onUpdateCategory(candidateId, categoryId) }
    },
    onPrepareAccountCreate: (ImportAccountSlot, Set<ImportCandidateId>) -> Unit = { _, _ -> },
    onImportAll: () -> Unit = {},
    onlyExpenseAndIncome: Boolean = false,
    catalogDialog: CatalogDialog = CatalogDialog.None,
    catalogNotice: CatalogNotice? = null,
    onCatalogEvent: (P503UiEvent) -> Unit = {},
    onCatalogSubmit: (CatalogDialog) -> Unit = {},
    onSelectAll: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onRequestBatchConfirm: () -> Unit,
) {
    val masked = LocalAmountMask.current
    val profile = LocalUiPresentationProfile.current
    val rows = view?.rows.orEmpty()
    val drafts = view?.decisionDrafts.orEmpty()
    val selectedIds = view?.selectedCandidateIds.orEmpty()
    val eligibleLoaded = remember(rows, onlyExpenseAndIncome) { importReviewImportableRows(rows, onlyExpenseAndIncome) }
    val allSelected = eligibleLoaded.isNotEmpty() && eligibleLoaded.all { row -> row.candidateId in selectedIds }
    val unlinkedIds =
        remember(rows, links, view?.decisionDrafts, catalogAccounts) {
            higImportPreviewUnlinkedRowIds(rows, links, view?.decisionDrafts.orEmpty(), catalogAccounts)
        }
    var filter by remember { mutableStateOf(HigImportPreviewFilter.ALL) }
    val sections =
        remember(rows, filter, unlinkedIds, onlyExpenseAndIncome) {
            higImportPreviewSections(rows, filter, unlinkedIds, onlyExpenseAndIncome)
        }
    val importableInView = remember(sections) { sections.importable }
    val unlinkedInView = remember(importableInView, unlinkedIds) { importableInView.count { it.candidateId in unlinkedIds } }
    val counts = remember(importableInView, unlinkedInView) { higImportPreviewCounts(importableInView, unlinkedAccounts = unlinkedInView) }
    val bulkTargets =
        remember(rows, selectedIds, view?.decisionDrafts, links, catalogAccounts) {
            importPreviewBulkTargets(rows, selectedIds, drafts, links, catalogAccounts)
        }
    var pickingCategoryFor by remember { mutableStateOf<ImportReviewRow?>(null) }
    var pickingBulkCategoryIncome by remember { mutableStateOf<Boolean?>(null) }
    var pickingAccount by remember { mutableStateOf<HigPreviewAccountPick?>(null) }
    var nonImportableExpanded by remember { mutableStateOf(false) }
    val totalCount = view?.totalCount
    val showProgress = totalCount != null && totalCount > rows.size
    val nextCursor = view?.nextAfterCandidateId
    val allLoadedSelected = eligibleLoaded.isNotEmpty() && eligibleLoaded.all { row -> row.candidateId in selectedIds }
    val importAllInProgress = view?.importAllInProgress == true
    val manualTouched = view?.userTouchedCandidateIds?.isNotEmpty() == true
    val importAllCapReached = view?.importAllCapReached == true
    val loadAllMode =
        higImportPreviewShouldLoadAll(
            nextAfterCandidateId = nextCursor,
            selectedCount = selectedIds.size,
            eligibleLoadedCount = eligibleLoaded.size,
            allLoadedSelected = allLoadedSelected,
            importAllRequested = view?.importAllRequested == true,
            manualTouched = manualTouched,
            importAllCapReached = importAllCapReached,
        )
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                .padding(top = MIUIX_PAGE_TOP_INSET)
                .navigationBarsPadding(),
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
            catalogNotice?.let { notice ->
                MiuixNoticeLine(
                    text = notice.message,
                    tone = if (notice.error) MiuixNoticeTone.Error else MiuixNoticeTone.Info,
                )
            }
            if (importAllCapReached) {
                MiuixNoticeLine(
                    text = HIG_IMPORT_PREVIEW_CAP_REACHED,
                    tone = MiuixNoticeTone.Info,
                )
            }
            if (bulkTargets.accountSlots.isNotEmpty() || bulkTargets.expenseCategoryIds.isNotEmpty() || bulkTargets.incomeCategoryIds.isNotEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
                ) {
                    bulkTargets.accountSlots.toList().sortedBy { it.first.ordinal }.forEach { (slot, ids) ->
                        if (ids.isNotEmpty()) {
                            MiuixTextKey(
                                text = slot.bulkPickLabel(ids.size),
                                onClick = {
                                    pickingAccount = HigPreviewAccountPick(row = null, slot = slot, candidateIds = ids)
                                },
                            )
                        }
                    }
                    if (bulkTargets.expenseCategoryIds.isNotEmpty()) {
                        MiuixTextKey(
                            text = "为 ${bulkTargets.expenseCategoryIds.size} 笔支出统一选择分类",
                            onClick = { pickingBulkCategoryIncome = false },
                        )
                    }
                    if (bulkTargets.incomeCategoryIds.isNotEmpty()) {
                        MiuixTextKey(
                            text = "为 ${bulkTargets.incomeCategoryIds.size} 笔收入统一选择分类",
                            onClick = { pickingBulkCategoryIncome = true },
                        )
                    }
                }
            }
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = MIUIX_CARD_INSET, vertical = 2.dp)
                        .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HigImportPreviewFilter.entries.forEach { option ->
                    val selected = option == filter
                    val shape = RoundedCornerShape(12.dp)
                    Text(
                        text = higImportPreviewFilterLabel(option),
                        style = MiuixTheme.textStyles.body2,
                        color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier =
                            Modifier
                                .clip(shape)
                                .background(if (selected) MiuixTheme.colorScheme.surfaceContainer else MiuixTheme.colorScheme.surface)
                                .border(
                                    BorderStroke(1.dp, if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.dividerLine),
                                    shape,
                                ).selectable(selected = selected, role = Role.Tab, onClick = { filter = option })
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        maxLines = 1,
                    )
                }
            }
            if (view?.nextAfterCandidateId != null) {
                Text(
                    text = HIG_IMPORT_PREVIEW_FILTER_LOADED_HINT,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 2.dp),
                )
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
                        view.notice?.let { notice ->
                            item(key = "preview-notice") {
                                MiuixNoticeLine(text = importReviewNoticeText(notice), tone = MiuixNoticeTone.Error)
                            }
                        }
                        items(items = sections.importable, key = { row -> "importable-${row.candidateId.value}" }) { row ->
                            val display = higImportPreviewAccountDisplay(row, drafts[row.candidateId], links, catalogAccounts)
                            HigImportPreviewRow(
                                row = row,
                                selected = row.candidateId in selectedIds,
                                masked = masked,
                                profile = profile,
                                accountName = display.text,
                                categoryLabel =
                                    higImportPreviewCategoryLabel(
                                        row = row,
                                        draft = drafts[row.candidateId],
                                        incomeCategories = incomeCategories,
                                        expenseCategories = expenseCategories,
                                    ),
                                onToggleSelection = onToggleSelection,
                                onSelectCandidate = onSelectCandidate,
                                onPickCategory = { pickingCategoryFor = row },
                                onPickAccount = {
                                    val slots = importCandidateAccountSlots(row)
                                    val slot = display.missingSlots.firstOrNull() ?: slots.firstOrNull() ?: ImportAccountSlot.Funding
                                    pickingAccount = HigPreviewAccountPick(row = row, slot = slot, candidateIds = setOf(row.candidateId))
                                },
                            )
                        }
                        items(items = sections.confirmed, key = { row -> "confirmed-${row.candidateId.value}" }) { row ->
                            val display = higImportPreviewAccountDisplay(row, drafts[row.candidateId], links, catalogAccounts)
                            HigImportPreviewRow(
                                row = row,
                                selected = false,
                                masked = masked,
                                profile = profile,
                                accountName = display.text,
                                categoryLabel =
                                    higImportPreviewCategoryLabel(
                                        row = row,
                                        draft = drafts[row.candidateId],
                                        incomeCategories = incomeCategories,
                                        expenseCategories = expenseCategories,
                                    ),
                                onToggleSelection = {},
                                onSelectCandidate = onSelectCandidate,
                                onPickCategory = {},
                                onPickAccount = {},
                                interactive = false,
                            )
                        }
                        if (sections.nonImportable.isNotEmpty()) {
                            item(key = "preview-non-importable-header") {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "$HIG_IMPORT_PREVIEW_NON_IMPORTABLE_PREFIX${sections.nonImportable.size}$HIG_IMPORT_PREVIEW_NON_IMPORTABLE_SUFFIX",
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    MiuixTextKey(
                                        text = if (nonImportableExpanded) HIG_IMPORT_PREVIEW_COLLAPSE else HIG_IMPORT_PREVIEW_EXPAND,
                                        onClick = { nonImportableExpanded = !nonImportableExpanded },
                                    )
                                }
                            }
                            if (nonImportableExpanded) {
                                items(items = sections.nonImportable, key = { row -> "non-importable-${row.candidateId.value}" }) { row ->
                                    val display = higImportPreviewAccountDisplay(row, drafts[row.candidateId], links, catalogAccounts)
                                    HigImportPreviewRow(
                                        row = row,
                                        selected = false,
                                        masked = masked,
                                        profile = profile,
                                        accountName = display.text,
                                        categoryLabel =
                                            higImportPreviewCategoryLabel(
                                                row = row,
                                                draft = drafts[row.candidateId],
                                                incomeCategories = incomeCategories,
                                                expenseCategories = expenseCategories,
                                            ),
                                        onToggleSelection = {},
                                        onSelectCandidate = onSelectCandidate,
                                        onPickCategory = {},
                                        onPickAccount = {},
                                        interactive = false,
                                    )
                                }
                            }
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
        HigImportPreviewBottomBar(
            allSelected = allSelected,
            nextCursor = nextCursor,
            selectedCount = selectedIds.size,
            totalCount = totalCount,
            importAllInProgress = importAllInProgress,
            loadedCount = view?.importAllLoadedCount ?: 0,
            loadAllMode = loadAllMode,
            importAllCapReached = importAllCapReached,
            onSelectAll = onSelectAll,
            onCancel = onCancel,
            onImportAll = onImportAll,
            onRequestBatchConfirm = onRequestBatchConfirm,
        )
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
    val pickingBulkIncome = pickingBulkCategoryIncome
    if (pickingBulkIncome != null) {
        val options =
            importDecisionCategoryOptions(
                "ordinary_flow",
                if (pickingBulkIncome) "in" else "out",
                incomeCategories,
                expenseCategories,
            )
        HigAccountPicker(
            spec =
                HigPickerSpec(
                    title = HIG_IMPORT_PREVIEW_PICK_CATEGORY,
                    options = options.map { option -> HigPickerOption(id = option.categoryId.value, label = option.label) },
                    selectedId = null,
                    onSelect = { categoryId ->
                        val targetIds =
                            if (pickingBulkIncome) bulkTargets.incomeCategoryIds else bulkTargets.expenseCategoryIds
                        pickingBulkCategoryIncome = null
                        if (targetIds.isNotEmpty()) onBulkUpdateCategory(targetIds, CategoryId(categoryId))
                    },
                    notice =
                        if (options.isEmpty()) {
                            if (catalogLoading) HIG_IMPORT_PREVIEW_CATALOG_LOADING else HIG_IMPORT_PREVIEW_CATALOG_EMPTY
                        } else {
                            null
                        },
                ),
            onDismiss = { pickingBulkCategoryIncome = null },
        )
    }
    val activeAccountPick = pickingAccount
    if (activeAccountPick != null) {
        val slot = activeAccountPick.slot
        val accountOptions =
            catalogAccounts
                .filter { account -> account.active && account.kind == slot.accountKind }
                .map { account -> HigPickerOption(id = account.accountId.value, label = account.name) }
        val selectedId =
            activeAccountPick.row?.let { row ->
                higImportPreviewAccountIdForSlot(row, slot, drafts[row.candidateId], links)?.value
            }
        HigAccountPicker(
            spec =
                HigPickerSpec(
                    title = slot.pickActionLabel(),
                    options = accountOptions,
                    selectedId = selectedId,
                    onSelect = { accountId ->
                        val pick = pickingAccount
                        pickingAccount = null
                        if (pick != null) {
                            val chosen = AccountId(accountId)
                            if (pick.row != null) {
                                onUpdateAccount(pick.row.candidateId, pick.slot, chosen)
                            } else {
                                onAssignAccount(pick.candidateIds, pick.slot, chosen)
                            }
                        }
                    },
                    notice =
                        if (accountOptions.isEmpty()) {
                            if (catalogLoading) HIG_IMPORT_PREVIEW_CATALOG_LOADING else HIG_IMPORT_ACCOUNT_LINK_NO_LOCAL_ACCOUNTS
                        } else {
                            null
                        },
                    headerAction =
                        HigPickerAction(
                            label = HIG_IMPORT_PREVIEW_CREATE_ACCOUNT,
                            onClick = {
                                val pick = pickingAccount
                                pickingAccount = null
                                if (pick != null) onPrepareAccountCreate(pick.slot, pick.candidateIds)
                            },
                        ),
                ),
            onDismiss = { pickingAccount = null },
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

/** Step 2 底部操作区：全选、取消与主按钮（加载全部 / 批量确认）。 */
@Composable
private fun HigImportPreviewBottomBar(
    allSelected: Boolean,
    nextCursor: String?,
    selectedCount: Int,
    totalCount: Int?,
    importAllInProgress: Boolean,
    loadedCount: Int,
    loadAllMode: Boolean,
    importAllCapReached: Boolean,
    onSelectAll: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onImportAll: () -> Unit,
    onRequestBatchConfirm: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(MiuixTheme.colorScheme.surface)
                .padding(bottom = 12.dp),
    ) {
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
                    text = if (nextCursor != null) "全选已加载" else HIG_IMPORT_PREVIEW_SELECT_ALL,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            MiuixTextKey(text = HIG_IMPORT_PREVIEW_CANCEL, onClick = onCancel)
            Spacer(Modifier.width(4.dp))
            MiuixPrimaryButton(
                text =
                    higImportPreviewImportLabel(
                        selected = selectedCount,
                        nextAfterCandidateId = if (importAllCapReached) null else nextCursor,
                        totalCount = totalCount,
                        importAllInProgress = importAllInProgress,
                        loadedCount = loadedCount,
                        allLoadedSelected = loadAllMode,
                    ),
                onClick = {
                    if (loadAllMode && nextCursor != null) {
                        onImportAll()
                    } else {
                        onRequestBatchConfirm()
                    }
                },
                enabled = !importAllInProgress && (loadAllMode || selectedCount > 0),
            )
        }
    }
}

/** A1: one account-picker intent (single row or a slot batch). */
private data class HigPreviewAccountPick(
    val row: ImportReviewRow?,
    val slot: ImportAccountSlot,
    val candidateIds: Set<ImportCandidateId>,
)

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
    interactive: Boolean = true,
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
                            .clickable(enabled = interactive, onClick = onPickCategory)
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
                    text = higImportPreviewDisplayTitle(row),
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
                            .clickable(enabled = interactive, onClick = onPickAccount)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = accountName,
                        style = MiuixTheme.textStyles.body2,
                        color = if (accountName == HIG_IMPORT_PREVIEW_NO_ACCOUNT || accountName.startsWith("还缺")) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
