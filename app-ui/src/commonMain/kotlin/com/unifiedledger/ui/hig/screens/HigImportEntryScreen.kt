package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportDuplicateCandidateId
import com.unifiedledger.application.ImportFormatAvailability
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportPlatformKind
import com.unifiedledger.application.ImportReviewRow
import com.unifiedledger.ui.IMPORT_USED_FOR_RECONCILIATION_TEXT
import com.unifiedledger.ui.ImportCandidateClass
import com.unifiedledger.ui.ImportComparisonExpansion
import com.unifiedledger.ui.ImportGroupKeepImportState
import com.unifiedledger.ui.ImportReviewDividerSlot
import com.unifiedledger.ui.ImportReviewRenderItem
import com.unifiedledger.ui.ImportReviewView
import com.unifiedledger.ui.ImportSessionManagementPanel
import com.unifiedledger.ui.ImportSessionManagementWiring
import com.unifiedledger.ui.ImportSessionScopeBanner
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalUiPresentationProfile
import com.unifiedledger.ui.RECONCILIATION_EVIDENCE_ENTRY_TITLE
import com.unifiedledger.ui.TechnicalInfoRow
import com.unifiedledger.ui.UiPresentationProfile
import com.unifiedledger.ui.cTechnicalInfoDisclosure
import com.unifiedledger.ui.classifyImportCandidate
import com.unifiedledger.ui.components.hig.HigBanner
import com.unifiedledger.ui.components.hig.HigBannerKind
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigEmptyState
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.groupCardCollapseRowsDescription
import com.unifiedledger.ui.groupCardCollapseRowsText
import com.unifiedledger.ui.groupCardViewAllRowsDescription
import com.unifiedledger.ui.groupCardViewAllRowsText
import com.unifiedledger.ui.groupDispositionCardFooterCloseText
import com.unifiedledger.ui.groupDispositionCardFooterConfirmText
import com.unifiedledger.ui.groupDispositionCardFooterInFlightDescription
import com.unifiedledger.ui.groupDispositionCardHeaderDisclosure
import com.unifiedledger.ui.groupDispositionCardHeaderSessionText
import com.unifiedledger.ui.groupDispositionCardHeaderTitle
import com.unifiedledger.ui.groupDispositionComparisonBatchToggleDescription
import com.unifiedledger.ui.groupDispositionComparisonBatchToggleText
import com.unifiedledger.ui.groupDispositionItemCandidateText
import com.unifiedledger.ui.groupDispositionItemComparisonText
import com.unifiedledger.ui.groupDispositionItemComparisonToggleDescription
import com.unifiedledger.ui.groupDispositionItemComparisonToggleText
import com.unifiedledger.ui.groupDispositionItemOutcomeTechnicalRows
import com.unifiedledger.ui.groupDispositionItemOutcomeText
import com.unifiedledger.ui.groupDispositionItemTechnicalRows
import com.unifiedledger.ui.groupKeepImportContentDescription
import com.unifiedledger.ui.importCandidateAmountText
import com.unifiedledger.ui.importCandidateClassLabel
import com.unifiedledger.ui.importCandidateMetaText
import com.unifiedledger.ui.importGroupKeepImportActionText
import com.unifiedledger.ui.importGroupKeepImportBlockText
import com.unifiedledger.ui.importGroupKeepImportRunText
import com.unifiedledger.ui.importGroupKeepImportState
import com.unifiedledger.ui.importIncompleteSourceFactsExplanation
import com.unifiedledger.ui.importReviewNoticeText
import com.unifiedledger.ui.importReviewRenderItems
import com.unifiedledger.ui.importSessionReviewMarkerText
import com.unifiedledger.ui.initialGroupCardRowsExpanded
import com.unifiedledger.ui.initialGroupComparisonExpansion
import com.unifiedledger.ui.selectable
import com.unifiedledger.ui.theme.LocalUiTokens

/** §10.7: the page's own heading, verbatim from the P8 body's title row (D-S4-4-3: 文案不新造). */
internal const val HIG_IMPORT_TITLE: String = "导入"

/** The P8 title row's one action word (D-S4-4-3 keeps the sentence). */
internal const val HIG_IMPORT_REFRESH: String = "刷新清单"

/** The P8 body's section headers and rows, each verbatim from its own branch. */
internal const val HIG_IMPORT_SECTION_FORMATS: String = "选择账单文件"
internal const val HIG_IMPORT_FORMAT_UNAVAILABLE: String = "待设备运行验证，暂不可用"
internal const val HIG_IMPORT_PICK_FILE: String = "选择文件"
internal const val HIG_IMPORT_TEMPLATE_TITLE: String = "获取导入模板"
internal const val HIG_IMPORT_TEMPLATE_BODY: String = "生成自填导入模板（.xlsx）并保存"
internal const val HIG_IMPORT_TEMPLATE_SAVE: String = "保存"
internal const val HIG_IMPORT_SECTION_INTAKE: String = "最近导入"
internal const val HIG_IMPORT_SECTION_PENDING: String = "待确认草稿"
internal const val HIG_IMPORT_EMPTY_UNLOADED: String = "导入清单尚未加载。"
internal const val HIG_IMPORT_EMPTY_NONE: String = "暂无导入候选。"
internal const val HIG_IMPORT_LOAD_MORE: String = "加载更多"
internal const val HIG_IMPORT_LOAD_MORE_DESCRIPTION: String = "加载更多导入候选"
internal const val HIG_IMPORT_GROUP_DISPOSITION: String = "整组标记为重复"
internal const val HIG_IMPORT_GROUP_ENUMERATING: String = "正在整理重复组……"
internal const val HIG_IMPORT_BATCH_ENTRY_DESCRIPTION: String = "进入批量确认"
internal const val HIG_IMPORT_BATCH_RESULT: String = "批量结果"
internal const val HIG_IMPORT_UNKNOWN_DESCRIPTION: String = "核对未知项"
internal const val HIG_IMPORT_CANDIDATE_VIEW_LABEL: String = "查看候选详情"
internal const val HIG_IMPORT_SELECT_DESCRIPTION: String = "勾选候选"
internal const val HIG_IMPORT_SESSION_ENTRY: String = "导入会话管理"

/**
 * The P8 group header's own counted sentence (`"${importCandidateClassLabel(...)}（${rowCount}）"`),
 * kept as a projection so the count is never re-worded by the skin.
 */
internal fun higImportGroupHeaderText(
    classToken: ImportCandidateClass,
    rowCount: Int,
): String = "${importCandidateClassLabel(classToken)}（$rowCount）"

/** The P8 batch-confirm entry's counted sentence (`"进入批量确认（${selectionCount} 项）"`). */
internal fun higImportBatchConfirmEntryText(selectionCount: Int): String = "进入批量确认（$selectionCount 项）"

/** The P8 Unknown-item entry's own sentence (`"核对候选 ${candidateId.value}"`). */
internal fun higImportUnknownCheckText(candidateId: String): String = "核对候选 $candidateId"

/**
 * The one empty-state sentence of the overview's two frozen empty projections, or null for every other
 * render item. Pure, so G7's 空态 vector reads the exact sentence the face paints.
 */
internal fun higImportEmptyStateTitle(item: ImportReviewRenderItem): String? =
    when (item) {
        ImportReviewRenderItem.UnloadedEmptyState -> HIG_IMPORT_EMPTY_UNLOADED
        ImportReviewRenderItem.NoCandidatesEmptyState -> HIG_IMPORT_EMPTY_NONE
        else -> null
    }

/**
 * D-S4-4-1 (spec §10.7): the HIG face of the import entry, entered from the host's per-screen guard.
 *
 * The page chrome replaces only the P8 body's title row (the large title plus the SAME 刷新清单
 * action); everything below is the SAME flattened render model the P8 body reads
 * ([importReviewRenderItems]) rendered through the §9.6/§9.13 material — the notice as a §9.21 error
 * banner, the section headers as `footnote label2` bands, the format/template rows and the candidate
 * rows as `grouped2` solid cards, and every affordance as a §9.13 key.
 *
 * The list stays a LazyColumn over the SAME item model at the SAME granularity: the P8 body's
 * FOUND-P704-D01-01 memory fix (10,000-candidate intake cap) is behaviour, so the HIG face keeps the
 * lazy window instead of composing an eager grouped card. Each candidate is therefore its own
 * `grouped2` row card; the separator rule applies where rows share a card on the scrolling faces.
 *
 * Strings, counts, grouping order, events, disabled conditions and the keep-import two-value
 * semantics are all passed through untouched (D-S4-4-2/D-S4-4-5); the only added display layer is
 * the amount mask on the candidate amount line (D-S4-4-6). Zero glass mount is added (D-S4-4-4).
 *
 * Device contract (device shard 1): every P8 label：value line stays ONE observable Text. The
 * format entries and the template row keep the P8 row rhythm (6dp vertical inside the solid card)
 * so the recently-imported summary line, which the P8 body placed inside the first viewport, stays
 * inside the first viewport here too (the harness reads only isVisibleToUser nodes and never
 * scrolls for that await). The section bands use the tight 8/4 padding for the same reason.
 */
@Composable
internal fun HigImportEntryScreen(
    view: ImportReviewView?,
    platform: ImportPlatformKind?,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onStartFilePick: (ImportFormatId) -> Unit,
    onRequestTemplateDownload: (() -> Unit)? = null,
    onSelectCandidate: (ImportCandidateId) -> Unit,
    onToggleSelection: (ImportCandidateId) -> Unit,
    onGroupDisposition: () -> Unit,
    onGroupConfirm: () -> Unit,
    onGroupClose: () -> Unit,
    onRequestBatchConfirm: () -> Unit,
    onCheckUnknownItem: (ImportCandidateId) -> Unit,
    onUseForReconciliation: ((String) -> Unit)? = null,
    sessions: ImportSessionManagementWiring? = null,
    onGroupKeepImport: (() -> Unit)? = null,
) {
    val tokens = LocalUiTokens.current
    val masked = LocalAmountMask.current
    val profile = LocalUiPresentationProfile.current
    // The P8 body's own presentation-local disclosure state, re-created here with the SAME factories
    // (initialGroupComparisonExpansion / initialGroupCardRowsExpanded): no reducer event, no view
    // field, and the same reset key (the open card's inputRef).
    val openGroupInputRef = view?.groupDisposition?.inputRef
    var comparisonExpansion by remember(openGroupInputRef) { mutableStateOf(initialGroupComparisonExpansion()) }
    var groupCardRowsExpanded by remember(openGroupInputRef) { mutableStateOf(initialGroupCardRowsExpanded()) }
    val templateDownloadWired = onRequestTemplateDownload != null
    val groupDuplicateCandidateIds =
        view
            ?.groupDisposition
            ?.items
            ?.map { it.item.duplicateCandidateId }
            .orEmpty()
    val groupKeepImport = importGroupKeepImportState(view)
    Column(modifier = Modifier.fillMaxSize().background(tokens.grouped)) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8),
        ) {
            // D-372 batch 5: the session-management entry rides the SAME list as one leading item
            // (the P8 body's own placement). The panel and the filtered-list banner are the host's
            // guarded composables, so both design families share one implementation.
            if (sessions != null) {
                item(key = "hig-import-session-management-entry", contentType = "importSessionManagement") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val management = view?.sessionManagement
                        if (management == null) {
                            HigButton(
                                text = HIG_IMPORT_SESSION_ENTRY,
                                onClick = sessions.open,
                                variant = HigButtonVariant.Plain,
                                size = HigButtonSize.Medium,
                            )
                        } else {
                            ImportSessionManagementPanel(management, sessions)
                        }
                        view?.openSessionInputRef?.let { openScope ->
                            ImportSessionScopeBanner(openScope, sessions.returnToAll)
                        }
                    }
                }
            }
            // D-S4-4-1/r1 P1-3: the P8 body's FIRST review render item (`TitleBar`, stableKey
            // "title-bar") stays a LIST item at the SAME position the P8 render model gives it
            // (directly after the session-management entry) and scrolls away with the list. The
            // in-repo device harness uses 「刷新清单」 as its visible-only-at-the-top anchor
            // (seekBackToTop), so pinning the row outside the LazyColumn would turn every
            // back-to-top into a no-op.
            item(key = "hig-import-title", contentType = "titleBar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HigLargeTitle(title = HIG_IMPORT_TITLE, modifier = Modifier.weight(1f))
                    HigButton(
                        text = HIG_IMPORT_REFRESH,
                        onClick = onRefresh,
                        variant = HigButtonVariant.Plain,
                        size = HigButtonSize.Medium,
                    )
                }
            }
            // The title row is rendered by the list item above, so its render item is consumed here.
            // Every other item keeps its model order, key and contentType untouched.
            val bodyItems =
                importReviewRenderItems(
                    view,
                    platform,
                    templateDownloadWired,
                    groupCardRowsExpanded = groupCardRowsExpanded,
                ).filterNot { it is ImportReviewRenderItem.TitleBar }
            items(
                items = bodyItems,
                key = { it.stableKey },
                contentType = { it.contentType },
            ) { item ->
                HigImportOverviewItem(
                    item = item,
                    masked = masked,
                    profile = profile,
                    groupDuplicateCandidateIds = groupDuplicateCandidateIds,
                    comparisonExpansion = comparisonExpansion,
                    onToggleItemComparison = { duplicateCandidateId ->
                        comparisonExpansion = comparisonExpansion.toggle(duplicateCandidateId)
                    },
                    onToggleAllComparisons = { comparisonExpansion = comparisonExpansion.batchToggle(groupDuplicateCandidateIds) },
                    onExpandGroupCardRows = { groupCardRowsExpanded = true },
                    onCollapseGroupCardRows = { groupCardRowsExpanded = false },
                    onLoadMore = onLoadMore,
                    onStartFilePick = onStartFilePick,
                    onRequestTemplateDownload = onRequestTemplateDownload,
                    onSelectCandidate = onSelectCandidate,
                    onToggleSelection = onToggleSelection,
                    onGroupDisposition = onGroupDisposition,
                    onGroupConfirm = onGroupConfirm,
                    onGroupClose = onGroupClose,
                    onRequestBatchConfirm = onRequestBatchConfirm,
                    onCheckUnknownItem = onCheckUnknownItem,
                    onUseForReconciliation = onUseForReconciliation,
                    onGroupKeepImport = onGroupKeepImport,
                    groupKeepImport = groupKeepImport,
                )
            }
        }
    }
}

/**
 * One HIG skin of one flattened [ImportReviewRenderItem]. Every branch reads the SAME copy function
 * and the SAME callback the P8 body's branch reads (D-S4-4-2/D-S4-4-3); only the material changes.
 */
@Composable
private fun HigImportOverviewItem(
    item: ImportReviewRenderItem,
    masked: Boolean,
    profile: UiPresentationProfile,
    groupDuplicateCandidateIds: List<ImportDuplicateCandidateId>,
    comparisonExpansion: ImportComparisonExpansion,
    onToggleItemComparison: (ImportDuplicateCandidateId) -> Unit,
    onToggleAllComparisons: () -> Unit,
    onExpandGroupCardRows: () -> Unit,
    onCollapseGroupCardRows: () -> Unit,
    onLoadMore: () -> Unit,
    onStartFilePick: (ImportFormatId) -> Unit,
    onRequestTemplateDownload: (() -> Unit)? = null,
    onSelectCandidate: (ImportCandidateId) -> Unit,
    onToggleSelection: (ImportCandidateId) -> Unit,
    onGroupDisposition: () -> Unit,
    onGroupConfirm: () -> Unit,
    onGroupClose: () -> Unit,
    onRequestBatchConfirm: () -> Unit,
    onCheckUnknownItem: (ImportCandidateId) -> Unit,
    onUseForReconciliation: ((String) -> Unit)? = null,
    onGroupKeepImport: (() -> Unit)? = null,
    groupKeepImport: ImportGroupKeepImportState? = null,
) {
    val tokens = LocalUiTokens.current
    when (item) {
        // Consumed by the page chrome (the large title plus 刷新清单).
        ImportReviewRenderItem.TitleBar -> Unit
        is ImportReviewRenderItem.NoticeBanner ->
            Column(modifier = Modifier.fillMaxWidth()) {
                HigBanner(kind = HigBannerKind.Error, text = importReviewNoticeText(item.notice))
                Spacer(Modifier.height(tokens.spacing.s8))
            }
        is ImportReviewRenderItem.SectionDivider ->
            when (item.slot) {
                ImportReviewDividerSlot.FORMATS -> {
                    HorizontalDivider(thickness = 1.dp, color = tokens.separator)
                    Spacer(Modifier.height(tokens.spacing.s8))
                }
                ImportReviewDividerSlot.PENDING,
                ImportReviewDividerSlot.BATCH_RESULT,
                -> {
                    Spacer(Modifier.height(tokens.spacing.s8))
                    HorizontalDivider(thickness = 1.dp, color = tokens.separator)
                    Spacer(Modifier.height(tokens.spacing.s8))
                }
            }
        ImportReviewRenderItem.FormatSectionHeader -> HigImportSectionHeader(HIG_IMPORT_SECTION_FORMATS)
        is ImportReviewRenderItem.FormatEntry ->
            HigImportCard {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s4),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.entry.descriptor.displayName, style = tokens.type.body, color = tokens.label)
                        if (item.entry.availability != ImportFormatAvailability.AVAILABLE) {
                            // R-Q08-3: the honest pending-device sentence keeps its own ink.
                            Text(HIG_IMPORT_FORMAT_UNAVAILABLE, style = tokens.type.footnote, color = tokens.negativeInk)
                        }
                    }
                    HigButton(
                        text = HIG_IMPORT_PICK_FILE,
                        onClick = { onStartFilePick(item.entry.descriptor.identifier) },
                        variant = HigButtonVariant.Tinted,
                        size = HigButtonSize.Small,
                    )
                }
            }
        ImportReviewRenderItem.TemplateDownloadEntry ->
            HigImportCard {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s4),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(HIG_IMPORT_TEMPLATE_TITLE, style = tokens.type.body, color = tokens.label)
                        Text(HIG_IMPORT_TEMPLATE_BODY, style = tokens.type.footnote, color = tokens.label2)
                    }
                    if (onRequestTemplateDownload != null) {
                        HigButton(
                            text = HIG_IMPORT_TEMPLATE_SAVE,
                            onClick = onRequestTemplateDownload,
                            variant = HigButtonVariant.Tinted,
                            size = HigButtonSize.Small,
                        )
                    }
                }
            }
        ImportReviewRenderItem.IntakeSessionHeader -> HigImportSectionHeader(HIG_IMPORT_SECTION_INTAKE)
        is ImportReviewRenderItem.IntakeSessionLine ->
            Text(item.line, style = tokens.type.footnote, color = tokens.label)
        is ImportReviewRenderItem.IntakeRecordLine ->
            Text(item.line, style = tokens.type.footnote, color = tokens.label2)
        ImportReviewRenderItem.PendingSectionHeader -> HigImportSectionHeader(HIG_IMPORT_SECTION_PENDING)
        ImportReviewRenderItem.UnloadedEmptyState -> HigEmptyState(title = HIG_IMPORT_EMPTY_UNLOADED, body = "")
        ImportReviewRenderItem.NoCandidatesEmptyState -> HigEmptyState(title = HIG_IMPORT_EMPTY_NONE, body = "")
        is ImportReviewRenderItem.GroupHeader -> HigImportSectionHeader(higImportGroupHeaderText(item.classToken, item.rowCount))
        is ImportReviewRenderItem.CandidateItem ->
            HigImportCandidateRow(
                row = item.row,
                selected = item.selected,
                masked = masked,
                profile = profile,
                onToggleSelection = onToggleSelection,
                onSelectCandidate = onSelectCandidate,
                onUseForReconciliation = onUseForReconciliation,
            )
        ImportReviewRenderItem.LoadMore -> {
            Spacer(Modifier.height(tokens.spacing.s8))
            HigButton(
                text = HIG_IMPORT_LOAD_MORE,
                onClick = onLoadMore,
                variant = HigButtonVariant.Tinted,
                size = HigButtonSize.Medium,
                modifier = Modifier.semantics { contentDescription = HIG_IMPORT_LOAD_MORE_DESCRIPTION },
            )
        }
        ImportReviewRenderItem.GroupDispositionButton -> {
            Spacer(Modifier.height(tokens.spacing.s8))
            HigButton(
                text = HIG_IMPORT_GROUP_DISPOSITION,
                onClick = onGroupDisposition,
                variant = HigButtonVariant.Tinted,
                size = HigButtonSize.Medium,
                modifier = Modifier.semantics { contentDescription = HIG_IMPORT_GROUP_DISPOSITION },
            )
        }
        ImportReviewRenderItem.GroupEnumerationInProgress ->
            Text(HIG_IMPORT_GROUP_ENUMERATING, style = tokens.type.footnote, color = tokens.label2)
        is ImportReviewRenderItem.GroupDispositionCardHeader ->
            HigImportCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s12),
                ) {
                    Text(groupDispositionCardHeaderTitle(), style = tokens.type.headline, color = tokens.label)
                    Text(groupDispositionCardHeaderDisclosure(item.itemCount), style = tokens.type.footnote, color = tokens.label2)
                    Text(groupDispositionCardHeaderSessionText(item.inputRef), style = tokens.type.footnote, color = tokens.label2)
                    // A-VIS (J1, R1; D-330 Q3): the same card-level density reduction, the same copy
                    // and the same description projection the P8 body computes.
                    val collapsedAll = comparisonExpansion.allCollapsed(groupDuplicateCandidateIds)
                    HigButton(
                        text = groupDispositionComparisonBatchToggleText(collapsedAll),
                        onClick = onToggleAllComparisons,
                        variant = HigButtonVariant.Plain,
                        size = HigButtonSize.Medium,
                        modifier =
                            Modifier.semantics {
                                contentDescription =
                                    groupDispositionComparisonBatchToggleDescription(
                                        collapsedAll = collapsedAll,
                                        itemCount = item.itemCount,
                                    )
                            },
                    )
                }
            }
        is ImportReviewRenderItem.GroupCardViewAllRows -> {
            Spacer(Modifier.height(tokens.spacing.s4))
            HigButton(
                text = groupCardViewAllRowsText(item.beyondCount),
                onClick = onExpandGroupCardRows,
                variant = HigButtonVariant.Plain,
                size = HigButtonSize.Medium,
                modifier = Modifier.semantics { contentDescription = groupCardViewAllRowsDescription(item.totalCount) },
            )
        }
        ImportReviewRenderItem.GroupCardCollapseRows -> {
            Spacer(Modifier.height(tokens.spacing.s4))
            HigButton(
                text = groupCardCollapseRowsText(),
                onClick = onCollapseGroupCardRows,
                variant = HigButtonVariant.Plain,
                size = HigButtonSize.Medium,
                modifier = Modifier.semantics { contentDescription = groupCardCollapseRowsDescription() },
            )
        }
        is ImportReviewRenderItem.GroupDispositionItem ->
            HigImportCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s12),
                ) {
                    // A-VIS (J3): candidate identity and the 待处置/已标记/失败 outcome are
                    // unconditional; only the comparison payload discloses.
                    val expanded = comparisonExpansion.isExpanded(item.state.item.duplicateCandidateId)
                    Text(groupDispositionItemCandidateText(item.state, profile), style = tokens.type.footnote, color = tokens.label)
                    Text(groupDispositionItemComparisonText(item.state, expanded), style = tokens.type.footnote, color = tokens.label2)
                    HigButton(
                        text = groupDispositionItemComparisonToggleText(expanded),
                        onClick = { onToggleItemComparison(item.state.item.duplicateCandidateId) },
                        variant = HigButtonVariant.Plain,
                        size = HigButtonSize.Medium,
                        modifier =
                            Modifier.semantics {
                                contentDescription =
                                    groupDispositionItemComparisonToggleDescription(
                                        expanded = expanded,
                                        candidateId = item.state.item.candidateId,
                                        itemOrdinal = item.state.ordinal,
                                        groupOrdinal = item.state.ordinal,
                                        profile = profile,
                                    )
                            },
                    )
                    Text(groupDispositionItemOutcomeText(item.state, profile), style = tokens.type.footnote, color = tokens.label2)
                    if (profile == UiPresentationProfile.ANDROID) {
                        // D-369 C: the identifiers and the raw outcome stay complete behind the
                        // shared disclosure (the §9.21 control) instead of the normal rows. r1 P2-1:
                        // the announcement is the P8 body's OWN [cTechnicalInfoDisclosure] sentence
                        // (header + 共 N 项 + 展开/收起), not a title-only stand-in.
                        HigImportTechnicalInfo(
                            rows = groupDispositionItemTechnicalRows(item.state) + groupDispositionItemOutcomeTechnicalRows(item.state),
                            toggleKey = item.state.item.duplicateCandidateId,
                        )
                    }
                }
            }
        is ImportReviewRenderItem.GroupDispositionCardFooter ->
            HigImportCard {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s12),
                ) {
                    // D-332: while the enumeration round is landing pages the confirm key is rendered
                    // disabled (the visible form of the same refusal gate), the in-flight hint travels
                    // in the description only and the frozen copy never changes.
                    val inFlight = item.enumerationInProgress
                    val inFlightModifier =
                        if (inFlight) {
                            Modifier.semantics { contentDescription = groupDispositionCardFooterInFlightDescription() }
                        } else {
                            Modifier
                        }
                    Row(horizontalArrangement = Arrangement.spacedBy(tokens.spacing.s8)) {
                        HigButton(
                            text = groupDispositionCardFooterConfirmText(),
                            onClick = onGroupConfirm,
                            variant = HigButtonVariant.Filled,
                            size = HigButtonSize.Medium,
                            enabled = !inFlight,
                            modifier = inFlightModifier,
                        )
                        if (onGroupKeepImport != null && groupKeepImport != null) {
                            HigButton(
                                text = importGroupKeepImportActionText(groupKeepImport),
                                onClick = onGroupKeepImport,
                                variant = HigButtonVariant.Tinted,
                                size = HigButtonSize.Medium,
                                enabled = groupKeepImport.enabled,
                                modifier = Modifier.semantics { contentDescription = groupKeepImportContentDescription(groupKeepImport) },
                            )
                        }
                        HigButton(
                            text = groupDispositionCardFooterCloseText(),
                            onClick = onGroupClose,
                            variant = HigButtonVariant.Gray,
                            size = HigButtonSize.Medium,
                        )
                    }
                    groupKeepImport?.let { state ->
                        state.block?.let { block ->
                            Text(importGroupKeepImportBlockText(block), style = tokens.type.footnote, color = tokens.negativeInk)
                        }
                        state.run?.let { run ->
                            Text(importGroupKeepImportRunText(run), style = tokens.type.footnote, color = tokens.label2)
                        }
                    }
                }
            }
        is ImportReviewRenderItem.BatchConfirmButton -> {
            Spacer(Modifier.height(tokens.spacing.s8))
            HigButton(
                text = higImportBatchConfirmEntryText(item.selectionCount),
                onClick = onRequestBatchConfirm,
                variant = HigButtonVariant.Filled,
                size = HigButtonSize.Large,
                modifier = Modifier.semantics { contentDescription = HIG_IMPORT_BATCH_ENTRY_DESCRIPTION },
            )
        }
        ImportReviewRenderItem.BatchResultHeader -> HigImportSectionHeader(HIG_IMPORT_BATCH_RESULT)
        is ImportReviewRenderItem.BatchResultLine ->
            Text(item.line, style = tokens.type.footnote, color = tokens.label2)
        is ImportReviewRenderItem.UnknownCheckItem ->
            HigButton(
                text = higImportUnknownCheckText(item.candidateId.value),
                onClick = { onCheckUnknownItem(item.candidateId) },
                variant = HigButtonVariant.Tinted,
                size = HigButtonSize.Medium,
                modifier = Modifier.semantics { contentDescription = HIG_IMPORT_UNKNOWN_DESCRIPTION },
            )
    }
}

/**
 * One candidate row: the P8 body's exact structure (an optional selection box, then the amount, the
 * metadata, the marker, the incomplete-source explanation and the reconciliation marker/entry) inside
 * the §9.6 solid row card. The whole row opens the candidate; the selection box stays its own target,
 * so both P8 gestures survive with their own announced labels.
 */
@Composable
private fun HigImportCandidateRow(
    row: ImportReviewRow,
    selected: Boolean,
    masked: Boolean,
    profile: UiPresentationProfile,
    onToggleSelection: (ImportCandidateId) -> Unit,
    onSelectCandidate: (ImportCandidateId) -> Unit,
    onUseForReconciliation: ((String) -> Unit)? = null,
) {
    val tokens = LocalUiTokens.current
    val rowClass = classifyImportCandidate(row)
    Column(modifier = Modifier.fillMaxWidth()) {
        HigImportCard(
            modifier =
                Modifier.clickable(onClickLabel = HIG_IMPORT_CANDIDATE_VIEW_LABEL) {
                    onSelectCandidate(row.candidateId)
                },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s12),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // A routed repair row classifies through the decision matrix, so the same gate also
                // renders its box (and lets the seeded default be unchecked).
                if (rowClass.selectable) {
                    Checkbox(
                        checked = selected,
                        onCheckedChange = { onToggleSelection(row.candidateId) },
                        modifier = Modifier.semantics { contentDescription = HIG_IMPORT_SELECT_DESCRIPTION },
                    )
                } else {
                    Spacer(Modifier.width(tokens.spacing.s48))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(higMaskedAmount(importCandidateAmountText(row), masked), style = tokens.type.body, color = tokens.label)
                    Text(importCandidateMetaText(row, profile), style = tokens.type.footnote, color = tokens.label2)
                    importSessionReviewMarkerText(row.sessionReviewMarker)?.let { markerText ->
                        Text(markerText, style = tokens.type.footnote, color = tokens.label2)
                    }
                    if (rowClass == ImportCandidateClass.INCOMPLETE_SOURCE_FACTS) {
                        // R-Q10-3: 说明缺什么来源事实，不以通用错误掩盖；无编辑入口。
                        Text(
                            importIncompleteSourceFactsExplanation(row),
                            style = tokens.type.footnote,
                            color = tokens.negativeInk,
                        )
                    }
                    // P8-01a i3a: the derived marker and the evidence-focused reconciliation entry are
                    // mutually exclusive by construction; both keep their P8 labels and callbacks.
                    if (row.usedForReconciliation) {
                        Text(
                            text = IMPORT_USED_FOR_RECONCILIATION_TEXT,
                            style = tokens.type.footnote,
                            color = tokens.tintInk,
                            modifier = Modifier.semantics { contentDescription = IMPORT_USED_FOR_RECONCILIATION_TEXT },
                        )
                    } else {
                        val evidenceId = row.evidenceId
                        val useForReconciliation = onUseForReconciliation
                        if (useForReconciliation != null && evidenceId != null) {
                            HigButton(
                                text = RECONCILIATION_EVIDENCE_ENTRY_TITLE,
                                onClick = { useForReconciliation(evidenceId) },
                                variant = HigButtonVariant.Plain,
                                size = HigButtonSize.Small,
                                modifier = Modifier.semantics { contentDescription = RECONCILIATION_EVIDENCE_ENTRY_TITLE },
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(tokens.spacing.s8))
    }
}

/** The §9.6 grouped-list container of the overview's solid rows (`grouped2`, radius 12). */
@Composable
private fun HigImportCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = LocalUiTokens.current
    val shape = RoundedCornerShape(tokens.radii.listCard)
    Column(
        modifier = modifier.fillMaxWidth().clip(shape).background(tokens.grouped2),
        content = content,
    )
}

/** One section header band of the page: the P8 body's own words in the `footnote label2` role. */
@Composable
internal fun HigImportSectionHeader(text: String) {
    val tokens = LocalUiTokens.current
    Text(
        text = text,
        style = tokens.type.footnote,
        color = tokens.label2,
        modifier = Modifier.fillMaxWidth().padding(top = tokens.spacing.s8, bottom = tokens.spacing.s4),
    )
}

/**
 * r1 P2-1: the technical-information disclosure whose announcement is the P8 body's OWN sentence.
 *
 * The P8 body renders `TechnicalInfoSection` over `cTechnicalInfoDisclosure`: the header is the
 * 「技术信息」 line, the control's label is 展开技术信息/收起技术信息 and the merged announcement is the
 * disclosure's own sentence (the 共 N 项 count plus the expand/collapse wording). The §9.21 visual
 * shell is reused here (48dp header, label3 chevron), but the semantics stay that projection, so
 * TalkBack hears the P8 sentence instead of a title-only stand-in; the expanded body is ONE Text with
 * the projection's own `label：value` lines (device shard 1: P8 exposes that single observable node,
 * so the face must not split it into per-row nodes) and is stripped of its own semantics exactly as
 * the P8 body does.
 */
@Composable
private fun HigImportTechnicalInfo(
    rows: List<TechnicalInfoRow>,
    toggleKey: Any,
) {
    val tokens = LocalUiTokens.current
    var expanded by remember(toggleKey) { mutableStateOf(false) }
    val disclosure = cTechnicalInfoDisclosure(rows, expanded)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClickLabel = disclosure.toggleLabel) { expanded = !expanded }
                    .semantics(mergeDescendants = true) { contentDescription = disclosure.spokenText() }
                    .padding(vertical = tokens.spacing.s4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(disclosure.header, style = tokens.type.body, color = tokens.label, modifier = Modifier.weight(1f))
            Text(if (expanded) "▾" else "▸", style = tokens.type.footnote, color = tokens.label3)
        }
        if (expanded) {
            // Device/text contract (device shard 1): the P8 body expands the technical area as ONE
            // Text (label：value joined by newlines), so the observable node is that single string.
            // Per-row kv nodes would split it.
            Text(
                text = disclosure.visibleText(),
                style = tokens.type.footnote,
                color = tokens.label2,
                modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
            )
        }
    }
}
