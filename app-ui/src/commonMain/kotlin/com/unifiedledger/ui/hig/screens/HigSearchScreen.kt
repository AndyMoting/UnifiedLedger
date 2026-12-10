package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.unifiedledger.application.TagMerchantTagMatchMode
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CatalogItem
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.ListScrollPosition
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.P8_SEARCH_CUSTOM_END_LABEL
import com.unifiedledger.ui.P8_SEARCH_CUSTOM_INVALID_TEXT
import com.unifiedledger.ui.P8_SEARCH_CUSTOM_START_LABEL
import com.unifiedledger.ui.P8_SEARCH_DISABLED_CHIPS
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
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigCheckRow
import com.unifiedledger.ui.components.hig.HigDayHeader
import com.unifiedledger.ui.components.hig.HigEmptyState
import com.unifiedledger.ui.components.hig.HigFloatingField
import com.unifiedledger.ui.components.hig.HigGroupedList
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.components.hig.HigLoading
import com.unifiedledger.ui.components.hig.HigLoadingStyle
import com.unifiedledger.ui.components.hig.HigRow
import com.unifiedledger.ui.components.hig.HigSegmented
import com.unifiedledger.ui.p8GroupByDay
import com.unifiedledger.ui.searchFace
import com.unifiedledger.ui.searchFailureText
import com.unifiedledger.ui.searchFooterState
import com.unifiedledger.ui.searchSubmitEnabled
import com.unifiedledger.ui.searchTagMatchLabel
import com.unifiedledger.ui.searchWindowLabel
import com.unifiedledger.ui.searchWindowOf
import com.unifiedledger.ui.theme.LocalUiTokens
import kotlinx.datetime.LocalDate

/** The day-collapse words of the P8 `P8DayGroupHeader` / the HIG home list, verbatim. */
private const val HIG_SEARCH_DAY_COLLAPSE_LABEL = "折叠当天的流水"
private const val HIG_SEARCH_DAY_EXPAND_LABEL = "展开当天的流水"

/** The P8 body's semantic name of the submit key (its visible text repeats the page title). */
private const val HIG_SEARCH_SUBMIT_DESCRIPTION = "提交搜索"

/**
 * The §10.7 HIG face of the search result surface: the same condition area (keyword / mandatory time
 * window / tag multi-select with its OR-AND mode / optional merchant / the two permanently disabled
 * canvas dimensions) followed by the same result body.
 *
 * Every load-bearing decision is the P8 surface's own pure one — [searchFace], [searchSubmitEnabled],
 * [searchWindowOf], [searchWindowLabel], [searchTagMatchLabel], [searchFailureText],
 * [searchFooterState] — and every event is the host's existing callback (D-S4-3-2: 事件、校验、字符串
 * 一条不改). Only the containers and the row material change: §9.12 floating fields for the text
 * inputs, §9.16 segmented for the window, §9.6 rows for the two choice lists, §9.13 keys for the
 * submit/retry affordances and the shared HIG flow row for the results.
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
    val tokens = LocalUiTokens.current
    val masked = LocalAmountMask.current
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
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().background(tokens.grouped),
        contentPadding = PaddingValues(bottom = tokens.spacing.s24),
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(end = tokens.spacing.s16),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HigLargeTitle(title = P8_SEARCH_TITLE, modifier = Modifier.weight(1f))
                HigButton(
                    text = HIG_SMALL_PAGE_BACK,
                    onClick = onClose,
                    variant = HigButtonVariant.Plain,
                    size = HigButtonSize.Medium,
                )
            }
        }
        // ---- condition: keyword (the §9.12 floating field; the draft event is unchanged) ----
        item(key = "keyword") {
            Column(Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16)) {
                HigFloatingField(
                    label = P8_SEARCH_KEYWORD_LABEL,
                    text = state.keywordDraft,
                    onTextChange = onKeywordChange,
                    inSheet = false,
                )
            }
        }
        // ---- condition: the mandatory time window (the enum's declaration order IS the render order) ----
        item(key = "window") {
            Column(Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8)) {
                HigConditionHeader(P8_SEARCH_WINDOW_HEADER)
                HigSegmented(
                    items = windowChoices.map(::searchWindowLabel),
                    selectedIndex = windowChoices.indexOf(state.window),
                    onSelect = { index -> onSelectWindow(windowChoices[index]) },
                )
            }
        }
        if (state.window == SearchWindowChoice.CUSTOM) {
            item(key = "custom-window") {
                Column(Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8)) {
                    HigFloatingField(
                        label = P8_SEARCH_CUSTOM_START_LABEL,
                        text = state.customStartText,
                        onTextChange = onUpdateCustomStart,
                        inSheet = false,
                    )
                    Spacer(Modifier.height(tokens.spacing.s8))
                    HigFloatingField(
                        label = P8_SEARCH_CUSTOM_END_LABEL,
                        text = state.customEndText,
                        onTextChange = onUpdateCustomEnd,
                        inSheet = false,
                    )
                    // An unresolvable range disables submit instead of producing a typed window failure;
                    // the warning waits until at least one custom field is non-blank (no pre-typing alarm).
                    if (window == null && (state.customStartText.isNotBlank() || state.customEndText.isNotBlank())) {
                        Spacer(Modifier.height(tokens.spacing.s4))
                        Text(
                            text = P8_SEARCH_CUSTOM_INVALID_TEXT,
                            style = tokens.type.footnote,
                            color = tokens.negativeInk,
                        )
                    }
                }
            }
        }
        item(key = "submit") {
            Column(Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8)) {
                // 关键词可空 (D7-6): an empty keyword degrades to the window + tag/merchant filter. The
                // key keeps the P8 body's own semantic name, because its visible text repeats the title.
                HigButton(
                    text = P8_SEARCH_SUBMIT_LABEL,
                    onClick = onSubmit,
                    variant = HigButtonVariant.Filled,
                    size = HigButtonSize.Medium,
                    enabled = searchSubmitEnabled(state),
                    modifier = Modifier.semantics { contentDescription = HIG_SEARCH_SUBMIT_DESCRIPTION },
                )
            }
        }
        // ---- condition: tags (multi-select; disabled included, tombstoned excluded) ----
        item(key = "tags") {
            Column(Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8)) {
                HigConditionHeader(P8_SEARCH_TAG_HEADER)
                when {
                    tagOptions == null -> HigConditionHint(P8_SEARCH_TAGS_LOADING_TEXT)
                    tagOptions.isEmpty() -> HigConditionHint(P8_SEARCH_TAGS_EMPTY_TEXT)
                    else ->
                        HigGroupedList(flush = true) {
                            tagOptions.forEachIndexed { index, tag ->
                                val id = TagId(tag.id)
                                HigRow(
                                    title = tag.name + if (tag.active) "" else "（已停用）",
                                    checked = id in state.tagIds,
                                    selectionRole = Role.Checkbox,
                                    showDivider = index < tagOptions.lastIndex,
                                    onClick = { onToggleTag(id) },
                                )
                            }
                        }
                }
                Spacer(Modifier.height(tokens.spacing.s8))
                Column(Modifier.selectableGroup()) {
                    TagMerchantTagMatchMode.entries.forEach { mode ->
                        HigCheckRow(
                            text = searchTagMatchLabel(mode),
                            selected = state.tagMatch == mode,
                            enabled = state.tagIds.isNotEmpty(),
                            onSelect = { onSetTagMatch(mode) },
                        )
                    }
                }
            }
        }
        // ---- condition: merchant (optional, single select) ----
        item(key = "merchant") {
            Column(Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8)) {
                HigConditionHeader(P8_SEARCH_MERCHANT_HEADER)
                Column(Modifier.selectableGroup()) {
                    HigCheckRow(
                        text = P8_SEARCH_NO_MERCHANT_LABEL,
                        selected = state.merchantId == null,
                        onSelect = { onSelectMerchant(null) },
                    )
                    if (merchantOptions == null) {
                        HigConditionHint(P8_SEARCH_MERCHANTS_LOADING_TEXT)
                    } else {
                        merchantOptions.forEach { merchant ->
                            val id = MerchantId(merchant.id)
                            HigCheckRow(
                                text = merchant.name + if (merchant.active) "" else "（已停用）",
                                selected = state.merchantId == id,
                                onSelect = { onSelectMerchant(id) },
                            )
                        }
                    }
                }
            }
        }
        // ---- the two canvas dimensions this slice does not implement (V-12: visible, never active) ----
        item(key = "disabled-chips") {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8),
                horizontalArrangement = Arrangement.spacedBy(tokens.spacing.s8),
            ) {
                P8_SEARCH_DISABLED_CHIPS.forEach { label ->
                    HigButton(
                        text = label,
                        onClick = {},
                        variant = HigButtonVariant.Gray,
                        size = HigButtonSize.Medium,
                        enabled = false,
                    )
                }
            }
        }
        // ---- typed failure banner (kept ABOVE the rows: a failed more-page keeps them, V-7) ----
        state.pageFailure?.let { failure ->
            item(key = "search-failure") {
                val message = searchFailureText(failure)
                Text(
                    text = message,
                    style = tokens.type.footnote,
                    color = tokens.negativeInk,
                    modifier =
                        Modifier
                            .padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8)
                            .semantics {
                                contentDescription = message
                                liveRegion = LiveRegionMode.Polite
                            },
                )
            }
        }
        when (searchFace(state)) {
            SearchFace.GUIDE ->
                item(key = "guide") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8)) {
                        HigConditionHint(P8_SEARCH_GUIDE_TEXT)
                    }
                }
            SearchFace.LOADING ->
                item(key = "loading") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8)) {
                        HigLoading(style = HigLoadingStyle.Bars)
                        Spacer(Modifier.height(tokens.spacing.s8))
                        HigConditionHint(P8_SEARCH_LOADING_TEXT)
                    }
                }
            SearchFace.UNAVAILABLE ->
                item(key = "unavailable") {
                    Column(Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8)) {
                        // The typed copy already renders in the banner above; this face owns the retry.
                        HigButton(
                            text = HIG_FLOW_RETRY,
                            onClick = onRetryLoadMore,
                            variant = HigButtonVariant.Gray,
                            size = HigButtonSize.Medium,
                        )
                    }
                }
            SearchFace.EMPTY ->
                item(key = "empty") {
                    // A successful read with zero rows — the only face that may claim an empty result.
                    HigEmptyState(title = P8_SEARCH_EMPTY_TEXT, body = "")
                }
            SearchFace.LIST -> {
                item(key = "results-header") {
                    Text(
                        text = "$P8_SEARCH_RESULTS_HEADER · 共 ${state.totalCount} 笔",
                        style = tokens.type.headline,
                        color = tokens.label,
                        modifier = Modifier.padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8),
                    )
                }
                groups.forEach { group ->
                    item(key = "day-${group.date}") {
                        HigDayHeader(
                            leftText = higFlowDayHeaderText(collapsedDays[group.date] != true, group.date, group.count),
                            modifier = Modifier.padding(horizontal = tokens.spacing.s16),
                            toggleLabel = if (collapsedDays[group.date] != true) HIG_SEARCH_DAY_COLLAPSE_LABEL else HIG_SEARCH_DAY_EXPAND_LABEL,
                            onToggle = { collapsedDays[group.date] = collapsedDays[group.date] != true },
                        )
                    }
                    if (collapsedDays[group.date] != true) {
                        items(group.rows, key = { row -> row.transactionId.value }) { row ->
                            // D7-1: the SAME flow row, no merchant/tag badge projection. The click is
                            // wired exactly when the host wired the detail entry (no dead click).
                            HigFlowRow(
                                row = row,
                                accountNames = accountNames,
                                onSelectTransaction = { transactionId -> onSelectTransaction?.invoke(transactionId) },
                                interactionsEnabled = onSelectTransaction != null,
                                masked = masked,
                                modifier = Modifier.padding(horizontal = tokens.spacing.s16),
                            )
                            HorizontalDivider(color = tokens.separator, modifier = Modifier.padding(horizontal = tokens.spacing.s16))
                        }
                    }
                }
                item(key = "search-footer") {
                    HigManualFlowFooter(
                        state = searchFooterState(state),
                        onLoadMore = onLoadMore,
                        onRetryLoadMore = onRetryLoadMore,
                        modifier = Modifier.padding(horizontal = tokens.spacing.s16),
                    )
                }
            }
        }
    }
}

/** One §9.6 section head of the condition area: the P8 body's own title, never a new word. */
@Composable
private fun HigConditionHeader(text: String) {
    val tokens = LocalUiTokens.current
    Text(
        text = text,
        style = tokens.type.subhead,
        color = tokens.label,
        modifier = Modifier.padding(bottom = tokens.spacing.s8),
    )
}

/** One condition-area hint or guide sentence in the HIG body type. */
@Composable
private fun HigConditionHint(text: String) {
    val tokens = LocalUiTokens.current
    Text(text = text, style = tokens.type.footnote, color = tokens.label2)
}
