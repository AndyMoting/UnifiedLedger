package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.LedgerEntryRow
import com.unifiedledger.application.TagMerchantTagMatchMode
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CatalogItem
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.FlowFooterState
import com.unifiedledger.ui.ListScrollPosition
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalUiPresentationProfile
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.P8_SEARCH_COLLAPSE_FILTERS_LABEL
import com.unifiedledger.ui.P8_SEARCH_CUSTOM_END_LABEL
import com.unifiedledger.ui.P8_SEARCH_CUSTOM_INVALID_TEXT
import com.unifiedledger.ui.P8_SEARCH_CUSTOM_START_LABEL
import com.unifiedledger.ui.P8_SEARCH_EDIT_FILTERS_LABEL
import com.unifiedledger.ui.P8_SEARCH_EMPTY_TEXT
import com.unifiedledger.ui.P8_SEARCH_GUIDE_TEXT
import com.unifiedledger.ui.P8_SEARCH_KEYWORD_LABEL
import com.unifiedledger.ui.P8_SEARCH_LOADING_TEXT
import com.unifiedledger.ui.P8_SEARCH_MERCHANTS_LOADING_TEXT
import com.unifiedledger.ui.P8_SEARCH_MERCHANT_HEADER
import com.unifiedledger.ui.P8_SEARCH_NO_MERCHANT_LABEL
import com.unifiedledger.ui.P8_SEARCH_RESULTS_HEADER
import com.unifiedledger.ui.P8_SEARCH_SUBMIT_LABEL
import com.unifiedledger.ui.P8_SEARCH_TAGS_EMPTY_TEXT
import com.unifiedledger.ui.P8_SEARCH_TAGS_LOADING_TEXT
import com.unifiedledger.ui.P8_SEARCH_TAG_HEADER
import com.unifiedledger.ui.P8_SEARCH_TITLE
import com.unifiedledger.ui.P8_SEARCH_WINDOW_HEADER
import com.unifiedledger.ui.SearchFace
import com.unifiedledger.ui.SearchWindowChoice
import com.unifiedledger.ui.UiPresentationProfile
import com.unifiedledger.ui.flowRowContentDescriptionFor
import com.unifiedledger.ui.flowRowHeaderText
import com.unifiedledger.ui.flowRowPostingLineText
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_SECTION_INSET
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixGroupHeader
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.miuix.MiuixSheetHeader
import com.unifiedledger.ui.p8GroupByDay
import com.unifiedledger.ui.searchFace
import com.unifiedledger.ui.searchFailureText
import com.unifiedledger.ui.searchFilterSummary
import com.unifiedledger.ui.searchFooterState
import com.unifiedledger.ui.searchSubmitEnabled
import com.unifiedledger.ui.searchTagMatchLabel
import com.unifiedledger.ui.searchWindowLabel
import com.unifiedledger.ui.searchWindowOf
import kotlinx.datetime.LocalDate
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.RadioButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** The day-collapse words of the P8 `P8DayGroupHeader` / the HIG home list, verbatim. */
private const val HIG_SEARCH_DAY_COLLAPSE_LABEL = "折叠当天的流水"
private const val HIG_SEARCH_DAY_EXPAND_LABEL = "展开当天的流水"

/** The P8 body's semantic name of the submit key (its visible text repeats the page title). */
private const val HIG_SEARCH_SUBMIT_DESCRIPTION = "提交搜索"

/**
 * The §10.7 HIG face of the search result surface.
 *
 * P1-10 布局重构：筛选区与结果区彻底分开。
 * - 未提交（或点了「修改筛选」）时只显示可滚动的筛选表单，底部主操作栏里的「搜索」按钮常驻可点；
 * - 已提交（`readIssued`，含加载中 / 有结果 / 无结果 / 读取失败）时筛选自动折叠为一行摘要 +
 *   「修改筛选」按钮，结果区占据剩余高度独立滚动、从顶部直接进入可视区；草稿条件只折叠不丢弃。
 *
 * D-375 批 2 步骤 3：这一面是 Sheet 内容，标题与「关闭」并成一行（[MiuixSheetHeader]）；
 * 条件区与结果区一律「组头 + 卡片 + 行」。底部常驻操作栏用 [imePadding] 抬起，避免键盘遮挡。
 *
 * Every load-bearing decision is the P8 surface's own pure one — [searchFace], [searchSubmitEnabled],
 * [searchWindowOf], [searchWindowLabel], [searchTagMatchLabel], [searchFailureText],
 * [searchFooterState], [searchFilterSummary] — and every event is the host's existing callback.
 *
 * The result list keeps the P8 body's hoisted [LazyListState] (the sampled position and the one-shot
 * restore address the same object, 返回保滚动位) and the manual page footer of D-S4-3-4.
 */
@Composable
internal fun HigSearchScreen(
    state: P503AppState.Search,
    accountNames: Map<AccountId, String>,
    tagOptions: List<CatalogItem>?,
    merchantOptions: List<CatalogItem>?,
    onKeywordChange: (String) -> Unit,
    onSelectWindow: (SearchWindowChoice) -> Unit,
    onUpdateCustomStart: (String) -> Unit,
    onUpdateCustomEnd: (String) -> Unit,
    onToggleTag: (TagId) -> Unit,
    onSetTagMatch: (TagMerchantTagMatchMode) -> Unit,
    onSelectMerchant: (MerchantId?) -> Unit,
    onSubmit: () -> Unit,
    onLoadMore: () -> Unit,
    onRetryLoadMore: () -> Unit,
    onClose: () -> Unit,
    onSelectTransaction: ((TransactionId) -> Unit)? = null,
    registerListState: ((LazyListState) -> Unit)? = null,
    restoreScrollTo: ListScrollPosition? = null,
    onScrollRestored: () -> Unit = {},
) {
    val masked = LocalAmountMask.current
    val profile = LocalUiPresentationProfile.current
    val listState = rememberLazyListState()
    LaunchedEffect(registerListState) { registerListState?.invoke(listState) }
    LaunchedEffect(restoreScrollTo) {
        val pendingRestore = restoreScrollTo
        if (pendingRestore != null) {
            runCatching {
                listState.scrollToItem(pendingRestore.firstVisibleItemIndex, pendingRestore.firstVisibleItemScrollOffset)
            }
            onScrollRestored()
        }
    }
    val groups = remember(state.entries) { p8GroupByDay(state.entries) }
    val collapsedDays = remember { mutableStateMapOf<LocalDate, Boolean>() }
    val window = searchWindowOf(state.window, state.customStartText, state.customEndText)
    val windowChoices = SearchWindowChoice.entries
    // 折叠只影响展示，草稿条件原样留在 state 里；重新提交时自动折回摘要。
    var editingFilters by remember { mutableStateOf(false) }
    val collapsed = state.readIssued && !editingFilters
    val summary = searchFilterSummary(state, tagOptions, merchantOptions)
    val submitEnabled = searchSubmitEnabled(state)
    val submitAndCollapse = {
        editingFilters = false
        onSubmit()
    }
    Column(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surfaceContainer).imePadding()) {
        MiuixSheetHeader(title = P8_SEARCH_TITLE, onClose = onClose)
        if (collapsed) {
            // ---- 已提交：折叠为一行摘要 + 修改筛选，结果区独立滚动 ----
            HigSearchSummaryBar(
                summary = summary,
                onEdit = { editingFilters = true },
            )
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 24.dp),
            ) {
                // ---- typed failure banner (kept ABOVE the rows: a failed more-page keeps them, V-7) ----
                state.pageFailure?.let { failure ->
                    item(key = "search-failure") {
                        val message = searchFailureText(failure)
                        HigSearchNote(
                            text = message,
                            error = true,
                            modifier =
                                Modifier.semantics {
                                    contentDescription = message
                                    liveRegion = LiveRegionMode.Polite
                                },
                        )
                    }
                }
                when (searchFace(state)) {
                    SearchFace.GUIDE -> item(key = "guide") { HigSearchNote(P8_SEARCH_GUIDE_TEXT) }
                    SearchFace.LOADING -> item(key = "loading") { HigSearchNote(P8_SEARCH_LOADING_TEXT) }
                    SearchFace.UNAVAILABLE ->
                        item(key = "unavailable") {
                            // The typed copy already renders in the banner above; this face owns the retry.
                            Button(
                                onClick = onRetryLoadMore,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 8.dp),
                            ) {
                                Text(text = HIG_FLOW_RETRY, style = MiuixTheme.textStyles.button)
                            }
                        }
                    SearchFace.EMPTY ->
                        item(key = "empty") {
                            // A successful read with zero rows — the only face that may claim an empty result.
                            HigSearchNote(P8_SEARCH_EMPTY_TEXT)
                        }
                    SearchFace.LIST -> {
                        item(key = "results-header") {
                            MiuixGroupHeader("$P8_SEARCH_RESULTS_HEADER · 共 ${state.totalCount} 笔")
                        }
                        groups.forEach { group ->
                            item(key = "day-${group.date}") {
                                val expanded = collapsedDays[group.date] != true
                                Row(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable(
                                                onClickLabel =
                                                    if (expanded) {
                                                        HIG_SEARCH_DAY_COLLAPSE_LABEL
                                                    } else {
                                                        HIG_SEARCH_DAY_EXPAND_LABEL
                                                    },
                                            ) {
                                                collapsedDays[group.date] = collapsedDays[group.date] != true
                                            }.padding(
                                                start = MIUIX_SECTION_INSET,
                                                end = MIUIX_SECTION_INSET,
                                                top = 12.dp,
                                                bottom = 6.dp,
                                            ),
                                ) {
                                    Text(
                                        text = higFlowDayHeaderText(expanded, group.date, group.count),
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                            if (collapsedDays[group.date] != true) {
                                item(key = "day-card-${group.date}") {
                                    MiuixCardGroup {
                                        group.rows.forEachIndexed { index, row ->
                                            if (index > 0) MiuixRowDivider()
                                            HigSearchResultRow(
                                                row = row,
                                                accountNames = accountNames,
                                                masked = masked,
                                                profile = profile,
                                                onSelectTransaction = onSelectTransaction,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        item(key = "search-footer") {
                            HigSearchFooter(
                                state = state,
                                onLoadMore = onLoadMore,
                                onRetryLoadMore = onRetryLoadMore,
                            )
                        }
                    }
                }
            }
        } else {
            // ---- 未提交 / 修改筛选：筛选表单独立滚动，不把结果区挤下去 ----
            Column(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = 16.dp),
            ) {
                if (state.readIssued) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = summary,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Button(onClick = { editingFilters = false }) {
                            Text(text = P8_SEARCH_COLLAPSE_FILTERS_LABEL, style = MiuixTheme.textStyles.button)
                        }
                    }
                }
                // ---- condition: keyword (the draft event is unchanged) ----
                TextField(
                    value = state.keywordDraft,
                    onValueChange = onKeywordChange,
                    label = P8_SEARCH_KEYWORD_LABEL,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = MIUIX_CARD_INSET, vertical = 6.dp),
                )
                // ---- condition: the mandatory time window (three choices, radio rows) ----
                MiuixGroupHeader(P8_SEARCH_WINDOW_HEADER)
                MiuixCardGroup {
                    windowChoices.forEachIndexed { index, choice ->
                        if (index > 0) MiuixRowDivider()
                        BasicComponent(
                            title = searchWindowLabel(choice),
                            titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                            onClick = { onSelectWindow(choice) },
                            endActions = {
                                RadioButton(selected = state.window == choice, onClick = null)
                            },
                        )
                    }
                }
                if (state.window == SearchWindowChoice.CUSTOM) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET)) {
                        TextField(
                            value = state.customStartText,
                            onValueChange = onUpdateCustomStart,
                            label = P8_SEARCH_CUSTOM_START_LABEL,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        )
                        TextField(
                            value = state.customEndText,
                            onValueChange = onUpdateCustomEnd,
                            label = P8_SEARCH_CUSTOM_END_LABEL,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        )
                        // An unresolvable range disables submit instead of producing a typed window failure;
                        // the warning waits until at least one custom field is non-blank (no pre-typing alarm).
                        if (window == null && (state.customStartText.isNotBlank() || state.customEndText.isNotBlank())) {
                            Text(
                                text = P8_SEARCH_CUSTOM_INVALID_TEXT,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.error,
                                modifier = Modifier.padding(vertical = 4.dp),
                            )
                        }
                    }
                }
                // ---- condition: tags (multi-select; disabled included, tombstoned excluded) ----
                MiuixGroupHeader(P8_SEARCH_TAG_HEADER)
                if (tagOptions.isNullOrEmpty()) {
                    HigSearchNote(
                        text = if (tagOptions == null) P8_SEARCH_TAGS_LOADING_TEXT else P8_SEARCH_TAGS_EMPTY_TEXT,
                    )
                }
                MiuixCardGroup {
                    var rows = 0
                    tagOptions.orEmpty().forEach { tag ->
                        if (rows > 0) MiuixRowDivider()
                        rows++
                        val id = TagId(tag.id)
                        BasicComponent(
                            title = tag.name + if (tag.active) "" else "（已停用）",
                            titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                            onClick = { onToggleTag(id) },
                            endActions = {
                                Checkbox(state = ToggleableState(id in state.tagIds), onClick = null)
                            },
                        )
                    }
                    // The OR/AND row is the same two choices of the P8 body, in the tag card.
                    TagMerchantTagMatchMode.entries.forEach { mode ->
                        if (rows > 0) MiuixRowDivider()
                        rows++
                        BasicComponent(
                            title = searchTagMatchLabel(mode),
                            titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                            enabled = state.tagIds.isNotEmpty(),
                            onClick = { onSetTagMatch(mode) },
                            endActions = {
                                RadioButton(selected = state.tagMatch == mode, onClick = null)
                            },
                        )
                    }
                }
                // ---- condition: merchant (optional, single select) ----
                MiuixGroupHeader(P8_SEARCH_MERCHANT_HEADER)
                if (merchantOptions == null) {
                    HigSearchNote(P8_SEARCH_MERCHANTS_LOADING_TEXT)
                } else {
                    MiuixCardGroup {
                        BasicComponent(
                            title = P8_SEARCH_NO_MERCHANT_LABEL,
                            titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                            onClick = { onSelectMerchant(null) },
                            endActions = {
                                RadioButton(selected = state.merchantId == null, onClick = null)
                            },
                        )
                        merchantOptions.forEach { merchant ->
                            MiuixRowDivider()
                            val id = MerchantId(merchant.id)
                            BasicComponent(
                                title = merchant.name + if (merchant.active) "" else "（已停用）",
                                titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                                onClick = { onSelectMerchant(id) },
                                endActions = {
                                    RadioButton(selected = state.merchantId == id, onClick = null)
                                },
                            )
                        }
                    }
                }
                // 未提交前保持清晰引导态，不提前显示空结果。
                if (!state.readIssued) {
                    HigSearchNote(P8_SEARCH_GUIDE_TEXT)
                }
            }
        }
        // ---- 底部常驻主操作栏：随时可达，键盘弹出时随 [imePadding] 抬起 ----
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(MiuixTheme.colorScheme.surface)
                    .padding(horizontal = MIUIX_CARD_INSET, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 关键词可空 (D7-6): an empty keyword degrades to the window + tag/merchant filter. The
            // key keeps the P8 body's own semantic name, because its visible text repeats the title.
            Button(
                onClick = submitAndCollapse,
                enabled = submitEnabled,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = HIG_SEARCH_SUBMIT_DESCRIPTION },
            ) {
                Text(text = P8_SEARCH_SUBMIT_LABEL, style = MiuixTheme.textStyles.button)
            }
        }
    }
}

/** 已提交筛选的一行摘要 +「修改筛选」入口。 */
@Composable
private fun HigSearchSummaryBar(
    summary: String,
    onEdit: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(MiuixTheme.colorScheme.surfaceContainer)
                .padding(horizontal = MIUIX_SECTION_INSET, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = summary,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
        )
        Button(onClick = onEdit) {
            Text(text = P8_SEARCH_EDIT_FILTERS_LABEL, style = MiuixTheme.textStyles.button)
        }
    }
}

/**
 * One result row: the SAME header and posting sentences the P8 `LedgerEntryFlowRow` renders (the amount
 * run masked through [higFlowRowMaskingAmountText], D-S4-3-5) inside the §9.6/miuix row material. The row
 * is clickable exactly when the host wired the detail entry, so an unwired graph never paints a dead row.
 */
@Composable
private fun HigSearchResultRow(
    row: LedgerEntryRow,
    accountNames: Map<AccountId, String>,
    masked: Boolean,
    profile: UiPresentationProfile,
    onSelectTransaction: ((TransactionId) -> Unit)?,
) {
    val maskingAmountText = higFlowRowMaskingAmountText(::formatMinorUnits, masked)
    val accountNameOf = { accountId: AccountId -> accountNames[accountId] ?: accountId.value }
    val amountLines =
        row.postings.map { posting ->
            flowRowPostingLineText(
                accountNameOf(posting.accountId),
                posting.amount.minorUnits,
                posting.amount.currency.precision,
                posting.amount.currency.code,
                maskingAmountText,
            )
        }
    val description = flowRowContentDescriptionFor(profile, row, accountNames, maskingAmountText)
    val open = onSelectTransaction
    // 自定义内容变体：标题与每条分录各占一行（P8 行原样），金额跑过掩码；整行仍是一个可点击的
    // BasicComponent 行，点它打开详情的行为不变。
    BasicComponent(
        enabled = open != null,
        onClick = open?.let { select -> { select(row.transactionId) } },
        onClickLabel = HIG_FLOW_VIEW_DETAIL,
        modifier = Modifier.semantics { contentDescription = description },
    ) {
        Text(
            text = flowRowHeaderText(profile, row),
            style = MiuixTheme.textStyles.headline1,
            color = MiuixTheme.colorScheme.onBackground,
        )
        amountLines.forEach { line ->
            Text(
                text = line,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

/** The manual page footer of D-S4-3-4: one button per fetching/retry state, the state word otherwise. */
@Composable
private fun HigSearchFooter(
    state: P503AppState.Search,
    onLoadMore: () -> Unit,
    onRetryLoadMore: () -> Unit,
) {
    when (searchFooterState(state)) {
        FlowFooterState.LOADING ->
            HigSearchNote(text = HIG_FLOW_LOADING_MORE, modifier = Modifier.fillMaxWidth(), centered = true)
        FlowFooterState.RETRY ->
            Button(
                onClick = onRetryLoadMore,
                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 8.dp),
            ) {
                Text(text = HIG_FLOW_RETRY, style = MiuixTheme.textStyles.button)
            }
        FlowFooterState.FETCH_MORE ->
            Button(
                onClick = onLoadMore,
                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 8.dp),
            ) {
                Text(text = HIG_FLOW_LOAD_MORE, style = MiuixTheme.textStyles.button)
            }
        FlowFooterState.END ->
            HigSearchNote(text = HIG_FLOW_END, modifier = Modifier.fillMaxWidth(), centered = true)
    }
}

/** One state or guide sentence in the body type: no action word, the buttons carry the entry. */
@Composable
private fun HigSearchNote(
    text: String,
    modifier: Modifier = Modifier,
    error: Boolean = false,
    centered: Boolean = false,
) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = if (error) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
        modifier =
            modifier.padding(
                horizontal = MIUIX_SECTION_INSET,
                vertical = 8.dp,
            ),
    )
}
