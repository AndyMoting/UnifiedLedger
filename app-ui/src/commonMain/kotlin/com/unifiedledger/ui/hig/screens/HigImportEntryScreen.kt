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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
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
import com.unifiedledger.ui.importBatchCanPreAppendSelect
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
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_PAGE_TOP_INSET
import com.unifiedledger.ui.miuix.MIUIX_SHELL_BOTTOM_INSET
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixGroupHeader
import com.unifiedledger.ui.selectable
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** §10.7: the page's own heading, verbatim from the P8 body's title row (D-S4-4-3: 文案不新造). */
internal const val HIG_IMPORT_TITLE: String = "导入"

/** The P8 title row's one action word (D-S4-4-3 keeps the sentence). */
internal const val HIG_IMPORT_REFRESH: String = "刷新清单"

/** 这一族推入页的返回词：沿用旧页头那个「返回」键，只换成内容里的一行「‹ 返回」。 */
internal const val HIG_IMPORT_PAGE_BACK: String = "返回"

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

/** 卡片之间的 8dp 间隔：连续两张卡片不贴边。 */
internal val HIG_IMPORT_CARD_GAP = 8.dp

/** 卡片内一行的内边距（与账户页、分类管理页同一处行节奏）。 */
internal val HIG_IMPORT_ROW_HORIZONTAL = 16.dp
internal val HIG_IMPORT_ROW_VERTICAL = 12.dp

/** 卡片里单独一句说明的上下内边距：比整行更紧，读作卡片里的附注。 */
internal val HIG_IMPORT_NOTE_VERTICAL = 10.dp

/** 不成卡片的整句文字：左缩进对齐卡片里的文字（卡片外 12 + 行内 16）。 */
internal val HIG_IMPORT_STANDALONE_INSET = 28.dp

/** 行首勾选位的宽度：没有勾选框的行留出同宽，标题列才对得齐。 */
internal val HIG_IMPORT_SELECT_SLOT = 36.dp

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
 * 组件库的主按钮：整页或整张卡片上唯一的推进动作（开始导入、选文件、整组确认、批量确认、授权入账…）。
 * 底色与文字色由 `buttonColorsPrimary()` 给出，禁用态也由组件库自己画，所以这里不取任何本地颜色。
 */
@Composable
internal fun HigImportPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = ButtonDefaults.buttonColorsPrimary(),
    ) {
        Text(text = text)
    }
}

/**
 * 文字键：没有底色也没有边框的一行字，用来放次要动作（返回、收起、加载更多、重读、展开/收起）与危险
 * 动作（丢弃、撤销整批，用 error 色）。它与 `MiuixBackLink` 是同一种读法，排在一起不会和主按钮抢分量。
 */
@Composable
internal fun HigImportTextKey(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
) {
    TextButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors =
            ButtonDefaults.textButtonColors(
                color = Color.Transparent,
                textColor = if (danger) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.primary,
            ),
    )
}

/** 卡片里的一句说明（没有点击行为时用它）：`body2` + 摘要色，左右 16。 */
@Composable
internal fun HigImportCardNote(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = color,
        modifier = modifier.fillMaxWidth().padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_NOTE_VERTICAL),
    )
}

/** 页面上不成卡片的一整句（提示、失败、空态）：左缩进与卡片文字对齐，不抢卡片的分组。 */
@Composable
internal fun HigImportStandaloneLine(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = color,
        modifier = modifier.fillMaxWidth().padding(horizontal = HIG_IMPORT_STANDALONE_INSET, vertical = 4.dp),
    )
}

/** 一张分组卡片：圆角 16，行自己带左右 16；卡片之间留 8dp，连续两张不贴边。 */
@Composable
internal fun HigImportCardBlock(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    MiuixCardGroup(modifier = modifier.padding(bottom = HIG_IMPORT_CARD_GAP), content = content)
}

/**
 * D-S4-4-1 (spec §10.7): the HIG face of the import entry, entered from the host's per-screen guard.
 *
 * 2026-12-12 外观迁移（D-375）：页面改成组件库的版式——大标题 + 组头 + 卡片 + 行，取色与字号一律
 * `MiuixTheme`；顶栏不再有（导入面本来就由抽屉进入，没有返回目标），所以顶部只留一档页面留白。
 *
 * The page reads the SAME flattened render model as the P8 body ([importReviewRenderItems]); the notice
 * is a plain error sentence, the section headers are group headers outside the cards, the format /
 * template rows and the candidate rows live in cards, and every affordance is a library button
 * ([HigImportPrimaryButton]) or a text key ([HigImportTextKey]).
 *
 * The list stays a LazyColumn over the SAME item model at the SAME granularity: the P8 body's
 * FOUND-P704-D01-01 memory fix (10,000-candidate intake cap) is behaviour, so the HIG face keeps the
 * lazy window instead of composing an eager grouped card. Each candidate is therefore its own card.
 *
 * Strings, counts, grouping order, events, disabled conditions and the keep-import two-value
 * semantics are all passed through untouched (D-S4-4-2/D-S4-4-5); the only added display layer is
 * the amount mask on the candidate amount line (D-S4-4-6). Zero glass mount is added (D-S4-4-4).
 *
 * Device contract (device shard 1): every P8 label：value line stays ONE observable Text, and the
 * 刷新清单 key stays a LIST item so the in-repo harness's back-to-top anchor (it looks for that key at
 * the top) keeps working.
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
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                // 导入面铺在 tab 内容区里，自己铺底，否则下一页会透出来。
                .background(MiuixTheme.colorScheme.surface)
                .padding(top = MIUIX_PAGE_TOP_INSET, bottom = MIUIX_SHELL_BOTTOM_INSET),
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 8.dp),
        ) {
            // D-372 batch 5: the session-management entry rides the SAME list as one leading item
            // (the P8 body's own placement). The panel and the filtered-list banner are the host's
            // guarded composables, so both design families share one implementation.
            if (sessions != null) {
                item(key = "hig-import-session-management-entry", contentType = "importSessionManagement") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val management = view?.sessionManagement
                        if (management == null) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                HigImportTextKey(text = HIG_IMPORT_SESSION_ENTRY, onClick = sessions.open)
                            }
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
                    modifier = Modifier.fillMaxWidth().padding(end = MIUIX_CARD_INSET),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HigLargeTitle(title = HIG_IMPORT_TITLE, modifier = Modifier.weight(1f))
                    HigImportTextKey(text = HIG_IMPORT_REFRESH, onClick = onRefresh)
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
 * One skin of one flattened [ImportReviewRenderItem]. Every branch reads the SAME copy function and
 * the SAME callback the P8 body's branch reads (D-S4-4-2/D-S4-4-3); only the material changes.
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
    when (item) {
        // Consumed by the page chrome (the large title plus 刷新清单).
        ImportReviewRenderItem.TitleBar -> Unit
        is ImportReviewRenderItem.NoticeBanner ->
            HigImportStandaloneLine(
                text = importReviewNoticeText(item.notice),
                color = MiuixTheme.colorScheme.error,
            )
        // 新族的分段靠组头与卡片之间的留白，不再画一条整宽分隔线。
        is ImportReviewRenderItem.SectionDivider -> Unit
        ImportReviewRenderItem.FormatSectionHeader -> MiuixGroupHeader(HIG_IMPORT_SECTION_FORMATS)
        is ImportReviewRenderItem.FormatEntry ->
            // P8 body 的行节奏（上下 4dp、动作 32dp 高）在这里保住设备契约：一次选择之后，
            // 「最近导入」的记录行仍落在首个可视区里（设备用例只读可见节点、不会为它滚动）。
            MiuixCardGroup {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.entry.descriptor.displayName,
                            style = MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.onBackground,
                        )
                        if (item.entry.availability != ImportFormatAvailability.AVAILABLE) {
                            // R-Q08-3: the honest pending-device sentence keeps its own ink.
                            Text(
                                text = HIG_IMPORT_FORMAT_UNAVAILABLE,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.error,
                            )
                        }
                    }
                    HigImportPrimaryButton(
                        text = HIG_IMPORT_PICK_FILE,
                        onClick = { onStartFilePick(item.entry.descriptor.identifier) },
                        modifier = Modifier.height(32.dp),
                    )
                }
            }
        ImportReviewRenderItem.TemplateDownloadEntry ->
            MiuixCardGroup {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = HIG_IMPORT_TEMPLATE_TITLE,
                            style = MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = HIG_IMPORT_TEMPLATE_BODY,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    if (onRequestTemplateDownload != null) {
                        HigImportPrimaryButton(
                            text = HIG_IMPORT_TEMPLATE_SAVE,
                            onClick = onRequestTemplateDownload,
                            modifier = Modifier.height(32.dp),
                        )
                    }
                }
            }
        ImportReviewRenderItem.IntakeSessionHeader -> MiuixGroupHeader(HIG_IMPORT_SECTION_INTAKE)
        is ImportReviewRenderItem.IntakeSessionLine ->
            HigImportStandaloneLine(text = item.line, color = MiuixTheme.colorScheme.onBackground)
        is ImportReviewRenderItem.IntakeRecordLine -> HigImportStandaloneLine(text = item.line)
        ImportReviewRenderItem.PendingSectionHeader -> MiuixGroupHeader(HIG_IMPORT_SECTION_PENDING)
        ImportReviewRenderItem.UnloadedEmptyState -> HigImportStandaloneLine(text = HIG_IMPORT_EMPTY_UNLOADED)
        ImportReviewRenderItem.NoCandidatesEmptyState -> HigImportStandaloneLine(text = HIG_IMPORT_EMPTY_NONE)
        is ImportReviewRenderItem.GroupHeader ->
            MiuixGroupHeader(higImportGroupHeaderText(item.classToken, item.rowCount))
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
        ImportReviewRenderItem.LoadMore ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                HigImportTextKey(
                    text = HIG_IMPORT_LOAD_MORE,
                    onClick = onLoadMore,
                    modifier = Modifier.semantics { contentDescription = HIG_IMPORT_LOAD_MORE_DESCRIPTION },
                )
            }
        ImportReviewRenderItem.GroupDispositionButton ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                HigImportTextKey(
                    text = HIG_IMPORT_GROUP_DISPOSITION,
                    onClick = onGroupDisposition,
                    modifier = Modifier.semantics { contentDescription = HIG_IMPORT_GROUP_DISPOSITION },
                )
            }
        ImportReviewRenderItem.GroupEnumerationInProgress -> HigImportStandaloneLine(text = HIG_IMPORT_GROUP_ENUMERATING)
        is ImportReviewRenderItem.GroupDispositionCardHeader ->
            HigImportCardBlock {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
                ) {
                    Text(groupDispositionCardHeaderTitle(), style = MiuixTheme.textStyles.title3, color = MiuixTheme.colorScheme.onBackground)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        groupDispositionCardHeaderDisclosure(item.itemCount),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Text(
                        groupDispositionCardHeaderSessionText(item.inputRef),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    // A-VIS (J1, R1; D-330 Q3): the same card-level density reduction, the same copy
                    // and the same description projection the P8 body computes.
                    val collapsedAll = comparisonExpansion.allCollapsed(groupDuplicateCandidateIds)
                    HigImportTextKey(
                        text = groupDispositionComparisonBatchToggleText(collapsedAll),
                        onClick = onToggleAllComparisons,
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
        is ImportReviewRenderItem.GroupCardViewAllRows ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                HigImportTextKey(
                    text = groupCardViewAllRowsText(item.beyondCount),
                    onClick = onExpandGroupCardRows,
                    modifier = Modifier.semantics { contentDescription = groupCardViewAllRowsDescription(item.totalCount) },
                )
            }
        ImportReviewRenderItem.GroupCardCollapseRows ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                HigImportTextKey(
                    text = groupCardCollapseRowsText(),
                    onClick = onCollapseGroupCardRows,
                    modifier = Modifier.semantics { contentDescription = groupCardCollapseRowsDescription() },
                )
            }
        is ImportReviewRenderItem.GroupDispositionItem ->
            HigImportCardBlock {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
                ) {
                    // A-VIS (J3): candidate identity and the 待处置/已标记/失败 outcome are
                    // unconditional; only the comparison payload discloses.
                    val expanded = comparisonExpansion.isExpanded(item.state.item.duplicateCandidateId)
                    Text(
                        groupDispositionItemCandidateText(item.state, profile),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onBackground,
                    )
                    Text(
                        groupDispositionItemComparisonText(item.state, expanded),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    HigImportTextKey(
                        text = groupDispositionItemComparisonToggleText(expanded),
                        onClick = { onToggleItemComparison(item.state.item.duplicateCandidateId) },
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
                    Text(
                        groupDispositionItemOutcomeText(item.state, profile),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    if (profile == UiPresentationProfile.ANDROID) {
                        // D-369 C: the identifiers and the raw outcome stay complete behind the
                        // shared disclosure instead of the normal rows. r1 P2-1: the announcement is
                        // the P8 body's OWN [cTechnicalInfoDisclosure] sentence (header + 共 N 项 +
                        // 展开/收起), not a title-only stand-in.
                        HigImportTechnicalInfo(
                            rows = groupDispositionItemTechnicalRows(item.state) + groupDispositionItemOutcomeTechnicalRows(item.state),
                            toggleKey = item.state.item.duplicateCandidateId,
                        )
                    }
                }
            }
        is ImportReviewRenderItem.GroupDispositionCardFooter ->
            HigImportCardBlock {
                Column(modifier = Modifier.fillMaxWidth()) {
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
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
                        horizontalArrangement = Arrangement.spacedBy(HIG_IMPORT_CARD_GAP),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HigImportPrimaryButton(
                            text = groupDispositionCardFooterConfirmText(),
                            onClick = onGroupConfirm,
                            enabled = !inFlight,
                            modifier = inFlightModifier,
                        )
                        if (onGroupKeepImport != null && groupKeepImport != null) {
                            HigImportTextKey(
                                text = importGroupKeepImportActionText(groupKeepImport),
                                onClick = onGroupKeepImport,
                                enabled = groupKeepImport.enabled,
                                modifier = Modifier.semantics { contentDescription = groupKeepImportContentDescription(groupKeepImport) },
                            )
                        }
                        HigImportTextKey(
                            text = groupDispositionCardFooterCloseText(),
                            onClick = onGroupClose,
                        )
                    }
                    groupKeepImport?.let { state ->
                        state.block?.let { block ->
                            HigImportCardNote(text = importGroupKeepImportBlockText(block), color = MiuixTheme.colorScheme.error)
                        }
                        state.run?.let { run ->
                            HigImportCardNote(text = importGroupKeepImportRunText(run))
                        }
                    }
                }
            }
        is ImportReviewRenderItem.BatchConfirmButton ->
            HigImportPrimaryButton(
                text = higImportBatchConfirmEntryText(item.selectionCount),
                onClick = onRequestBatchConfirm,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = MIUIX_CARD_INSET, vertical = 4.dp)
                        .semantics { contentDescription = HIG_IMPORT_BATCH_ENTRY_DESCRIPTION },
            )
        ImportReviewRenderItem.BatchResultHeader -> MiuixGroupHeader(HIG_IMPORT_BATCH_RESULT)
        is ImportReviewRenderItem.BatchResultLine -> HigImportStandaloneLine(text = item.line)
        is ImportReviewRenderItem.UnknownCheckItem ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                HigImportTextKey(
                    text = higImportUnknownCheckText(item.candidateId.value),
                    onClick = { onCheckUnknownItem(item.candidateId) },
                    modifier = Modifier.semantics { contentDescription = HIG_IMPORT_UNKNOWN_DESCRIPTION },
                )
            }
    }
}

/**
 * One candidate row: the P8 body's exact structure (an optional selection box, then the amount, the
 * metadata, the marker, the incomplete-source explanation and the reconciliation marker/entry) inside
 * one card row. The whole row opens the candidate; the selection box stays its own target, so both P8
 * gestures survive with their own announced labels.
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
    val rowClass = classifyImportCandidate(row)
    HigImportCardBlock {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(
                        onClickLabel = HIG_IMPORT_CANDIDATE_VIEW_LABEL,
                        onClick = { onSelectCandidate(row.candidateId) },
                    ).padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // A routed repair row classifies through the decision matrix, so the same gate also
            // renders its box (and lets the seeded default be unchecked). B-1: a route
            // pre-appendable row is explicitly selectable too.
            if (rowClass.selectable || importBatchCanPreAppendSelect(row)) {
                Checkbox(
                    state = ToggleableState(selected),
                    onClick = { onToggleSelection(row.candidateId) },
                    modifier = Modifier.semantics { contentDescription = HIG_IMPORT_SELECT_DESCRIPTION },
                )
                Spacer(Modifier.width(12.dp))
            } else {
                Spacer(Modifier.width(HIG_IMPORT_SELECT_SLOT))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = higMaskedAmount(importCandidateAmountText(row), masked),
                    style = MiuixTheme.textStyles.body1,
                    color = MiuixTheme.colorScheme.onBackground,
                )
                Text(
                    text = importCandidateMetaText(row, profile),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                importSessionReviewMarkerText(row.sessionReviewMarker)?.let { markerText ->
                    Text(
                        text = markerText,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (rowClass == ImportCandidateClass.INCOMPLETE_SOURCE_FACTS) {
                    // R-Q10-3: 说明缺什么来源事实，不以通用错误掩盖；无编辑入口。
                    Text(
                        text = importIncompleteSourceFactsExplanation(row),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.error,
                    )
                }
                // P8-01a i3a: the derived marker and the evidence-focused reconciliation entry are
                // mutually exclusive by construction; both keep their P8 labels and callbacks.
                if (row.usedForReconciliation) {
                    Text(
                        text = IMPORT_USED_FOR_RECONCILIATION_TEXT,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.semantics { contentDescription = IMPORT_USED_FOR_RECONCILIATION_TEXT },
                    )
                } else {
                    val evidenceId = row.evidenceId
                    val useForReconciliation = onUseForReconciliation
                    if (useForReconciliation != null && evidenceId != null) {
                        HigImportTextKey(
                            text = RECONCILIATION_EVIDENCE_ENTRY_TITLE,
                            onClick = { useForReconciliation(evidenceId) },
                            modifier = Modifier.semantics { contentDescription = RECONCILIATION_EVIDENCE_ENTRY_TITLE },
                        )
                    }
                }
            }
        }
    }
}

/**
 * r1 P2-1: the technical-information disclosure whose announcement is the P8 body's OWN sentence.
 *
 * The P8 body renders `TechnicalInfoSection` over `cTechnicalInfoDisclosure`: the header is the
 * 「技术信息」 line, the control's label is 展开技术信息/收起技术信息 and the merged announcement is the
 * disclosure's own sentence (the 共 N 项 count plus the expand/collapse wording). The collapsed row
 * keeps that projection as its semantics, so TalkBack hears the P8 sentence instead of a title-only
 * stand-in; the expanded body is ONE Text with the projection's own `label：value` lines (device shard
 * 1: P8 exposes that single observable node, so the face must not split it into per-row nodes) and is
 * stripped of its own semantics exactly as the P8 body does.
 */
@Composable
private fun HigImportTechnicalInfo(
    rows: List<TechnicalInfoRow>,
    toggleKey: Any,
) {
    if (rows.isEmpty()) return
    var expanded by remember(toggleKey) { mutableStateOf(false) }
    val disclosure = cTechnicalInfoDisclosure(rows, expanded)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    // D-369 C: the shared disclosure keeps its 48dp minimum touch height.
                    .heightIn(min = 48.dp)
                    .clickable(onClickLabel = disclosure.toggleLabel) { expanded = !expanded }
                    .semantics(mergeDescendants = true) { contentDescription = disclosure.spokenText() }
                    .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = disclosure.header,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (expanded) "▾" else "▸",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        if (expanded) {
            // Device/text contract (device shard 1): the P8 body expands the technical area as ONE
            // Text (label：value joined by newlines), so the observable node is that single string.
            // Per-row kv nodes would split it.
            Text(
                text = disclosure.visibleText(),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.fillMaxWidth().clearAndSetSemantics {},
            )
        }
    }
}
