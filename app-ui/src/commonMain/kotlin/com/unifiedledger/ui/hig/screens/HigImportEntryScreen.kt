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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.ImportFormatAvailability
import com.unifiedledger.application.ImportFormatCapabilities
import com.unifiedledger.application.ImportFormatDescriptor
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.application.ImportPlatformKind
import com.unifiedledger.ui.ImportCandidateClass
import com.unifiedledger.ui.ImportReviewRenderItem
import com.unifiedledger.ui.ImportReviewView
import com.unifiedledger.ui.ImportSessionManagementWiring
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.importCandidateClassLabel
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_DRAWER_BUTTON_TOP_INSET
import com.unifiedledger.ui.miuix.MIUIX_SHELL_BOTTOM_INSET
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixGroupHeader
import com.unifiedledger.ui.miuix.MiuixNoticeLine
import com.unifiedledger.ui.miuix.MiuixNoticeTone
import com.unifiedledger.ui.miuix.MiuixPageLine
import com.unifiedledger.ui.miuix.MiuixPrimaryButton
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.miuix.MiuixTextKey
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** §10.7: the page's own heading (the drawer entry's word). */
internal const val HIG_IMPORT_TITLE: String = "导入"

/** The P8 title row's one action word (kept for existing callers). */
internal const val HIG_IMPORT_REFRESH: String = "刷新清单"

/** 这一族推入页的返回词。 */
internal const val HIG_IMPORT_PAGE_BACK: String = "返回"

/** The P8 body's section headers and rows, kept for the surviving copy assertions. */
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

/** D-376 batch 3B: the step-0 page's own words. */
internal const val HIG_IMPORT_ENTRY_TITLE: String = "导入账单"
internal const val HIG_IMPORT_ONLY_EXPENSE_INCOME: String = "只导入支出和收入类型"
internal const val HIG_IMPORT_IMPORTED_BILLS: String = "已导入的账单"
internal const val HIG_IMPORT_IMPORTED_BILLS_PENDING_HINT: String = "有未入账明细，展开可继续补入"
internal const val HIG_IMPORT_IMPORTED_BILLS_LOADING: String = "正在读取已导入的账单……"
internal const val HIG_IMPORT_IMPORTED_BILLS_UNWIRED: String = "当前版本不支持查看已导入的账单。"
internal const val HIG_IMPORT_CONTINUE_LAST: String = "继续上次导入"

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
 * D-376 batch 3B: one of the five bill channels. The descriptor carries the frozen format identity
 * and availability; the action label and the one-line export tip are the step-0 consumer copy.
 */
internal data class HigImportChannel(
    val descriptor: ImportFormatDescriptor,
    val actionLabel: String,
    val tip: String,
)

/** The five channels in the frozen matrix order (微信 / 支付宝 / 招商 / 建设 / 自填). */
internal val HIG_IMPORT_CHANNELS: List<HigImportChannel> =
    listOf(
        HigImportChannel(
            descriptor = ImportFormatCapabilities.WECHAT_XLSX,
            actionLabel = "导入微信账单",
            tip = "微信 → 我 → 服务 → 钱包 → 账单 → 常见问题 → 下载账单",
        ),
        HigImportChannel(
            descriptor = ImportFormatCapabilities.ALIPAY_CSV,
            actionLabel = "导入支付宝账单",
            tip = "支付宝 → 我的 → 账单 → 右上角 … → 开具交易流水证明",
        ),
        HigImportChannel(
            descriptor = ImportFormatCapabilities.CMB_CSV,
            actionLabel = "导入招商银行账单",
            tip = "招商银行 App → 我的 → 全部 → 打印交易流水",
        ),
        HigImportChannel(
            descriptor = ImportFormatCapabilities.CCB_XLS,
            actionLabel = "导入建设银行账单",
            tip = "建设银行 App → 我的 → 更多 → 交易明细 → 导出",
        ),
        HigImportChannel(
            descriptor = ImportFormatCapabilities.SELF_ENTRY_XLSX,
            actionLabel = "导入自填模板",
            tip = "下载模板，按列填写后从这里导入",
        ),
    )

/** Whether the platform can read one channel; a null platform (an unwired probe) keeps it enabled. */
internal fun higImportChannelAvailable(
    descriptor: ImportFormatDescriptor,
    platform: ImportPlatformKind?,
): Boolean =
    platform == null ||
        descriptor.availabilityOn(platform) == ImportFormatAvailability.AVAILABLE

/** The selected channel's full-width action label. */
internal fun higImportChannelActionLabel(formatId: ImportFormatId): String = HIG_IMPORT_CHANNELS.firstOrNull { channel -> channel.descriptor.identifier == formatId }?.actionLabel ?: "导入账单"

/** The selected channel's one-line export tip. */
internal fun higImportChannelTip(formatId: ImportFormatId): String = HIG_IMPORT_CHANNELS.firstOrNull { channel -> channel.descriptor.identifier == formatId }?.tip.orEmpty()

/** A1: 渠道指引在窄屏上的自然换行展示（不改冻结原文，只插入可控换行，避免单字折行）。 */
internal fun higImportChannelTipDisplay(tip: String): String =
    tip
        .replace(" → 服务 → 钱包", " → 服务\n钱包")
        .replace(" → 常见问题 → 下载账单", " → 常见问题\n下载账单")
        .replace(" → 右上角 … → 开具交易流水证明", " → 右上角 …\n开具交易流水证明")

/**
 * The P8 group header's own counted sentence, kept as a projection so the count is never re-worded.
 */
internal fun higImportGroupHeaderText(
    classToken: ImportCandidateClass,
    rowCount: Int,
): String = "${importCandidateClassLabel(classToken)}（$rowCount）"

/** The P8 batch-confirm entry's counted sentence. */
internal fun higImportBatchConfirmEntryText(selectionCount: Int): String = "进入批量确认（$selectionCount 项）"

/** The P8 Unknown-item entry's own sentence. */
internal fun higImportUnknownCheckText(candidateId: String): String = "核对候选 $candidateId"

/**
 * The one empty-state sentence of the overview's two frozen empty projections, or null for every
 * other render item (kept for the surviving G7 assertions).
 */
internal fun higImportEmptyStateTitle(item: ImportReviewRenderItem): String? =
    when (item) {
        ImportReviewRenderItem.UnloadedEmptyState -> HIG_IMPORT_EMPTY_UNLOADED
        ImportReviewRenderItem.NoCandidatesEmptyState -> HIG_IMPORT_EMPTY_NONE
        else -> null
    }

/**
 * 组件库的主按钮：整页或整张卡片上唯一的推进动作。底色与文字色由 `buttonColorsPrimary()` 给出，
 * 禁用态也由组件库自己画，所以这里不取任何本地颜色。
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
 * 文字键：没有底色也没有边框的一行字，用来放次要动作与危险动作（危险动作用 error 色）。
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
 * D-376 batch 3B: step 0 of the HIG import — five single-select bill channels, the
 * 「只导入支出和收入类型」 toggle, one full-width primary action following the chosen channel, and
 * the collapsible 「已导入的账单」 panel. The old technical log wall is gone from this canvas; the
 * session panels keep their whole-batch undo/delete behind the disclosure.
 *
 * The channel radio selection is presentation-local (it changes no state and starts no read). The
 * toggle reads and writes the reducer flag through the host callback, and the primary action starts
 * the platform file pick for exactly the selected channel.
 */
@Composable
internal fun HigImportEntryScreen(
    view: ImportReviewView?,
    platform: ImportPlatformKind?,
    importOnlyExpenseAndIncome: Boolean,
    /** Review B1: the overview's typed notice, rendered above the channels. */
    noticeText: String? = null,
    sessions: ImportSessionManagementWiring?,
    sessionsExpanded: Boolean,
    onSessionsExpandedChange: (Boolean) -> Unit,
    onSetImportOnlyExpenseAndIncome: (Boolean) -> Unit,
    onStartFilePick: (ImportFormatId) -> Unit,
    onRequestTemplateDownload: (() -> Unit)? = null,
    onOpenSessionInPreview: () -> Unit,
    /** Review B2: 继续上次导入 re-establishes the last intake's session scope first. */
    onContinueLastImport: () -> Unit = onOpenSessionInPreview,
) {
    var selectedFormat by remember { mutableStateOf(ImportFormatCapabilities.WECHAT_XLSX.identifier.value) }
    val selectedChannel =
        HIG_IMPORT_CHANNELS.firstOrNull { channel -> channel.descriptor.identifier.value == selectedFormat }
            ?: HIG_IMPORT_CHANNELS.first()
    val selectedAvailable = higImportChannelAvailable(selectedChannel.descriptor, platform)
    // The panel read starts on the FIRST expansion, and again after a 收起 clears the management
    // payload. Closing the panel collapses the local disclosure too, so the effect cannot loop.
    LaunchedEffect(sessionsExpanded, view?.sessionManagement != null) {
        if (sessionsExpanded && sessions != null && view?.sessionManagement == null) {
            sessions.open()
        }
    }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                .padding(top = MIUIX_DRAWER_BUTTON_TOP_INSET, bottom = MIUIX_SHELL_BOTTOM_INSET),
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 8.dp),
        ) {
            item(key = "import-entry-title") {
                HigLargeTitle(title = HIG_IMPORT_ENTRY_TITLE)
            }
            // Review B1: a failed intake/read notice is prominent on the entry step too.
            noticeText?.let { text ->
                item(key = "import-entry-notice") {
                    MiuixNoticeLine(text = text, tone = MiuixNoticeTone.Error)
                }
            }
            item(key = "import-channel-header") {
                MiuixGroupHeader(HIG_IMPORT_SECTION_FORMATS)
            }
            item(key = "import-channels") {
                MiuixCardGroup(modifier = Modifier.selectableGroup().padding(bottom = 12.dp)) {
                    HIG_IMPORT_CHANNELS.forEachIndexed { index, channel ->
                        if (index > 0) MiuixRowDivider()
                        HigImportChannelRow(
                            channel = channel,
                            selected = channel.descriptor.identifier == selectedChannel.descriptor.identifier,
                            available = higImportChannelAvailable(channel.descriptor, platform),
                            onSelect = { selectedFormat = channel.descriptor.identifier.value },
                        )
                    }
                }
            }
            item(key = "import-channel-tip") {
                // The selected row already paints the export tip and the unavailable notice, so
                // this item keeps only the template entry (both duplicate lines were removed).
                if (selectedChannel.descriptor.identifier == ImportFormatCapabilities.SELF_ENTRY_XLSX.identifier && onRequestTemplateDownload != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
                        horizontalArrangement = Arrangement.Start,
                    ) {
                        MiuixTextKey(text = HIG_IMPORT_TEMPLATE_TITLE, onClick = onRequestTemplateDownload)
                    }
                }
                // The selected channel row already renders HIG_IMPORT_FORMAT_UNAVAILABLE when the
                // platform cannot read it, so this item keeps only the template entry.
            }
            item(key = "import-only-expense-income") {
                MiuixCardGroup(modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable { onSetImportOnlyExpenseAndIncome(!importOnlyExpenseAndIncome) }
                                .padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = HIG_IMPORT_ONLY_EXPENSE_INCOME,
                            style = MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.onBackground,
                            modifier = Modifier.weight(1f),
                        )
                        Checkbox(
                            state = ToggleableState(importOnlyExpenseAndIncome),
                            onClick = { onSetImportOnlyExpenseAndIncome(!importOnlyExpenseAndIncome) },
                        )
                    }
                }
            }
            item(key = "import-entry-action") {
                MiuixPrimaryButton(
                    text = selectedChannel.actionLabel,
                    onClick = { onStartFilePick(selectedChannel.descriptor.identifier) },
                    enabled = selectedAvailable,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 12.dp),
                )
            }
            item(key = "import-imported-bills") {
                HigImportImportedBillsPanel(
                    view = view,
                    sessions = sessions,
                    expanded = sessionsExpanded,
                    onExpandedChange = onSessionsExpandedChange,
                    onOpenSessionInPreview = onOpenSessionInPreview,
                    onContinueLastImport = onContinueLastImport,
                )
            }
        }
    }
}

/** One channel row: a radio card with the channel name and, only when selected, its export tip. */
@Composable
private fun HigImportChannelRow(
    channel: HigImportChannel,
    selected: Boolean,
    available: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onSelect)
                .padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = channel.descriptor.displayName,
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.onBackground,
            )
            if (selected) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = higImportChannelTipDisplay(channel.tip),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                if (!available) {
                    Text(
                        text = HIG_IMPORT_FORMAT_UNAVAILABLE,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.error,
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        RadioButton(selected = selected, onClick = null)
    }
}

/** A1: whether the collapsed imported-bills panel should show the continue hint. */
internal fun higImportedBillsHasPendingHint(view: ImportReviewView?): Boolean =
    view?.rows?.any { row -> row.candidateStatus == "pending_confirmation" || row.candidateStatus == "incomplete" } == true ||
        view?.sessionManagement?.sessions?.any { session -> session.recordedItemCount > 0 } == true

/**
 * The collapsed-by-default 「已导入的账单」 disclosure. Expanding it opens the shared session
 * management panel (the same whole-batch undo/delete surface the P8 path renders); its 收起 button
 * collapses this disclosure too, so the panel's own close cannot leave a permanent loading line.
 */
@Composable
private fun HigImportImportedBillsPanel(
    view: ImportReviewView?,
    sessions: ImportSessionManagementWiring?,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onOpenSessionInPreview: () -> Unit,
    onContinueLastImport: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
        val toggleLabel = if (expanded) "收起" else "展开"
        BasicComponent(
            title = HIG_IMPORT_IMPORTED_BILLS,
            titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
            onClick = { onExpandedChange(!expanded) },
            modifier =
                Modifier
                    .padding(horizontal = MIUIX_CARD_INSET)
                    .semantics { contentDescription = "$HIG_IMPORT_IMPORTED_BILLS，$toggleLabel" },
            endActions = {
                Text(
                    text = toggleLabel,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.primary,
                    maxLines = 1,
                )
            },
        )
        if (!expanded) {
            if (higImportedBillsHasPendingHint(view)) {
                Text(
                    text = HIG_IMPORT_IMPORTED_BILLS_PENDING_HINT,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
                )
            }
            return@Column
        }
        // A clean way back into the last intake even when the session list is unwired or empty:
        // the rows of the just-finished intake are already loaded, so one tap re-enters PREVIEW.
        if (view?.lastIntakeSession != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
                horizontalArrangement = Arrangement.Start,
            ) {
                MiuixTextKey(
                    text = HIG_IMPORT_CONTINUE_LAST,
                    onClick = onContinueLastImport,
                    modifier = Modifier.semantics { contentDescription = HIG_IMPORT_CONTINUE_LAST },
                )
            }
        }
        val management = view?.sessionManagement
        if (sessions == null) {
            MiuixPageLine(text = HIG_IMPORT_IMPORTED_BILLS_UNWIRED)
            return@Column
        }
        if (management == null) {
            MiuixPageLine(text = HIG_IMPORT_IMPORTED_BILLS_LOADING)
        } else {
            val panelWiring =
                ImportSessionManagementWiring(
                    open = sessions.open,
                    close = {
                        sessions.close()
                        onExpandedChange(false)
                    },
                    refresh = sessions.refresh,
                    loadMore = sessions.loadMore,
                    openSession = { inputRef ->
                        sessions.openSession(inputRef)
                        onOpenSessionInPreview()
                    },
                    returnToAll = sessions.returnToAll,
                    retryDetail = sessions.retryDetail,
                    undo = sessions.undo,
                )
            HigImportSessionPanel(management, panelWiring)
        }
        view?.openSessionInputRef?.let { inputRef ->
            HigImportSessionScopeBanner(inputRef = inputRef, onReturnToAll = sessions.returnToAll)
        }
    }
}
