package com.unifiedledger.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.LedgerClock
import com.unifiedledger.application.MonthlyBuckets
import com.unifiedledger.application.SearchCondition
import com.unifiedledger.application.SearchTimeWindow
import com.unifiedledger.application.TagMerchantFilterCursor
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.P8_SEARCH_CUSTOM_END_LABEL
import com.unifiedledger.ui.P8_SEARCH_CUSTOM_INVALID_TEXT
import com.unifiedledger.ui.P8_SEARCH_CUSTOM_START_LABEL
import com.unifiedledger.ui.P8_SEARCH_EDIT_FILTERS_LABEL
import com.unifiedledger.ui.P8_SEARCH_EMPTY_TEXT
import com.unifiedledger.ui.P8_SEARCH_KEYWORD_LABEL
import com.unifiedledger.ui.P8_SEARCH_LOADING_TEXT
import com.unifiedledger.ui.P8_SEARCH_SUBMIT_LABEL
import com.unifiedledger.ui.P8_SEARCH_TITLE
import com.unifiedledger.ui.P8_SEARCH_WINDOW_HEADER
import com.unifiedledger.ui.SearchWindowChoice
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.searchWindowLabel
import com.unifiedledger.ui.searchWindowOf
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiChipGroup
import ui.feice.mochi.basic.MochiEmptyState
import ui.feice.mochi.basic.MochiSurface
import ui.feice.mochi.basic.MochiTextField
import kotlin.time.Clock

private const val DARK_SEARCH_SUBMIT_DESCRIPTION = "提交搜索"
private const val DARK_SEARCH_LOAD_MORE_LABEL = "加载更多"
private val DARK_SEARCH_TOP_BAR_HEIGHT = 52.dp

internal class DarkSearchController(
    private val gateway: DarkLedgerReadGateway?,
) {
    var submitted by mutableStateOf(false)
        private set
    var submittedSummary by mutableStateOf("")
        private set
    var submittedCondition by mutableStateOf<SearchCondition?>(null)
        private set
    var requestToken by mutableStateOf(0)
        private set
    var loading by mutableStateOf(false)
        private set
    var loadingMore by mutableStateOf(false)
        private set
    var results by mutableStateOf<List<DarkSearchResultItem>>(emptyList())
        private set
    var totalCount by mutableStateOf(0L)
        private set
    var nextCursor by mutableStateOf<TagMerchantFilterCursor?>(null)
        private set
    var failure by mutableStateOf<String?>(null)
        private set
    var loadMoreFailure by mutableStateOf<String?>(null)
        private set

    fun submit(
        condition: SearchCondition,
        summary: String,
        scope: CoroutineScope,
    ): Boolean {
        if (loading) return false
        startSearch(condition, summary, scope)
        return true
    }

    /**
     * Re-runs the last submitted query with its retained condition (never drops the filters).
     * Supersedes any in-flight request via the request token so an invalidation is never dropped.
     */
    fun refresh(scope: CoroutineScope): Boolean {
        val condition = submittedCondition ?: return false
        val summary = submittedSummary
        startSearch(condition, summary, scope)
        return true
    }

    private fun startSearch(
        condition: SearchCondition,
        summary: String,
        scope: CoroutineScope,
    ) {
        val token = requestToken + 1
        requestToken = token
        submittedCondition = condition
        submittedSummary = summary
        submitted = true
        loading = true
        loadingMore = false
        failure = null
        loadMoreFailure = null
        results = emptyList()
        totalCount = 0L
        nextCursor = null
        scope.launch {
            try {
                val result = runSearch(condition, cursor = null)
                if (requestToken != token) return@launch
                applySearchResult(
                    result = result,
                    onLoaded = { data ->
                        results = data.items
                        totalCount = data.totalCount
                        nextCursor = data.nextCursor
                    },
                    onUnavailable = { message -> failure = message },
                )
            } finally {
                if (requestToken == token) loading = false
            }
        }
    }

    fun loadMore(scope: CoroutineScope): Boolean {
        val condition = submittedCondition ?: return false
        val cursor = nextCursor ?: return false
        if (loading || loadingMore) return false
        val token = requestToken
        loadingMore = true
        loadMoreFailure = null
        scope.launch {
            try {
                val result = runSearch(condition, cursor)
                if (requestToken != token) return@launch
                applySearchResult(
                    result = result,
                    onLoaded = { data ->
                        val merged = (results + data.items).distinctBy { it.transactionId }
                        results = merged
                        totalCount = data.totalCount
                        nextCursor = data.nextCursor
                    },
                    onUnavailable = { message -> loadMoreFailure = message },
                )
            } finally {
                if (requestToken == token) loadingMore = false
            }
        }
        return true
    }

    private suspend fun runSearch(
        condition: SearchCondition,
        cursor: TagMerchantFilterCursor?,
    ): DarkSearchPageResult =
        try {
            gateway?.searchTransactions(condition, cursor)
                ?: DarkSearchPageResult.Unavailable(DARK_SEARCH_UNWIRED_MESSAGE)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (exception: Exception) {
            DarkSearchPageResult.Unavailable(DARK_SEARCH_UNAVAILABLE_MESSAGE)
        }
}

@Composable
internal fun DarkSearchSheet(
    gateway: DarkLedgerReadGateway?,
    onClose: () -> Unit,
    onOpenTransaction: (TransactionId) -> Unit,
    modifier: Modifier = Modifier,
    reloadKey: Int = 0,
    tagMerchantGateway: DarkTagMerchantGateway? = null,
) {
    val colors = DarkLedgerTheme.colors
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val controller = remember(gateway) { DarkSearchController(gateway) }
    val tagFilterAvailable = tagMerchantGateway?.filterAvailable == true
    val defaultMonth = remember { MonthlyBuckets.currentMonth(LedgerClock { Clock.System.now() }) }
    val tagController = remember(tagMerchantGateway) { DarkTagMerchantSearchController(tagMerchantGateway, defaultMonth) }
    var keyword by remember { mutableStateOf("") }
    var windowChoice by remember { mutableStateOf(SearchWindowChoice.LAST_NINETY_DAYS) }
    var customStartText by remember { mutableStateOf("") }
    var customEndText by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf(true) }
    var tagFiltersExpanded by remember { mutableStateOf(false) }
    var tagMode by remember { mutableStateOf(false) }
    val facetCache = remember { DarkSearchFacetCache() }
    var facetCounts by remember { mutableStateOf<Map<String, Long?>>(emptyMap()) }
    var combinedTotalCount by remember { mutableStateOf<Long?>(null) }

    val draftCondition =
        darkCombinedSearchCondition(
            keyword = keyword,
            windowChoice = windowChoice,
            customStartText = customStartText,
            customEndText = customEndText,
            tagIds = tagController.selectedTagIds,
            merchantId = tagController.selectedMerchantId,
        )
    val customWindowInvalid =
        windowChoice == SearchWindowChoice.CUSTOM &&
            searchWindowOf(windowChoice, customStartText, customEndText) == null &&
            (customStartText.isNotBlank() || customEndText.isNotBlank())
    val tagSubmitActive = tagFilterAvailable && tagController.filterActive
    val submitEnabled = !controller.loading && !tagController.loading && draftCondition != null

    fun submit() {
        val condition = draftCondition ?: return
        val summary =
            darkCombinedSearchSummary(
                condition = condition,
                catalog = tagController.catalog,
            )
        if (tagSubmitActive) {
            if (tagController.submit(scope, condition)) {
                tagMode = true
                editing = false
            }
            return
        }
        tagMode = false
        if (controller.submit(condition, summary, scope)) editing = false
    }

    LaunchedEffect(tagController.selectedMerchantId, tagController.month, reloadKey, tagFilterAvailable) {
        if (tagFilterAvailable && tagController.selectedMerchantId != null) {
            tagController.loadAccumulation(scope)
        }
    }

    LaunchedEffect(reloadKey, tagMerchantGateway, tagFilterAvailable) {
        if (controller.submitted) controller.refresh(scope)
        if (tagFilterAvailable) {
            tagController.loadCatalog(scope)
            if (tagController.submitted) tagController.refresh(scope)
        }
    }

    LaunchedEffect(editing, controller.submitted, tagController.submitted) {
        listState.scrollToItem(0)
    }

    val facetKey =
        darkSearchFacetKey(
            ledgerId = gateway?.ledgerId?.value,
            dataVersion = reloadKey.toLong(),
            keyword = keyword,
            tagIds = tagController.selectedTagIds,
            merchantId = tagController.selectedMerchantId,
            catalogVersion = tagController.catalog?.catalogItemVersion,
            customStartText = customStartText,
            customEndText = customEndText,
        )
    LaunchedEffect(facetKey, gateway, editing) {
        val generation = facetCache.activate(facetKey)
        facetCounts = facetCache.snapshot()
        if (!editing || gateway == null) return@LaunchedEffect
        delay(DARK_SEARCH_FACET_DEBOUNCE_MILLIS)
        val baseCondition =
            darkCombinedSearchCondition(
                keyword = keyword,
                windowChoice = SearchWindowChoice.LAST_NINETY_DAYS,
                customStartText = "",
                customEndText = "",
                tagIds = tagController.selectedTagIds,
                merchantId = tagController.selectedMerchantId,
            ) ?: return@LaunchedEffect
        val targets = ArrayList<DarkSearchFacetTarget>(SearchWindowChoice.entries.size)
        targets +=
            DarkSearchFacetTarget(
                key = darkSearchFacetKeyForWindow(SearchWindowChoice.CURRENT_MONTH),
                window = SearchTimeWindow.CurrentMonth,
            )
        targets +=
            DarkSearchFacetTarget(
                key = darkSearchFacetKeyForWindow(SearchWindowChoice.LAST_NINETY_DAYS),
                window = SearchTimeWindow.LastNinetyDays,
            )
        searchWindowOf(SearchWindowChoice.CUSTOM, customStartText, customEndText)?.let { customWindow ->
            targets +=
                DarkSearchFacetTarget(
                    key = darkSearchFacetKeyForWindow(SearchWindowChoice.CUSTOM),
                    window = customWindow,
                )
        }
        val loaded = darkLoadSearchFacetCounts(gateway, baseCondition, targets)
        if (facetCache.publish(generation, facetKey, loaded)) {
            facetCounts = facetCache.snapshot()
        }
    }

    LaunchedEffect(tagMode, tagController.submittedSearchCondition, tagController.loading, tagController.submitted) {
        val condition = tagController.submittedSearchCondition
        if (!tagMode || condition == null || tagController.loading) {
            combinedTotalCount = null
            return@LaunchedEffect
        }
        combinedTotalCount = darkLoadCombinedSearchTotalCount(tagMerchantGateway, condition)
    }

    val statusBarTop = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
    val topBarInset = statusBarTop + DARK_SEARCH_TOP_BAR_HEIGHT
    QuietGlassSheetScaffold(
        modifier = modifier,
        topBar = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars),
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(DARK_SEARCH_TOP_BAR_HEIGHT)
                            .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DarkBackButton(onClick = onClose)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = P8_SEARCH_TITLE,
                        style = DarkLedgerTheme.textStyles.titleLarge.copy(color = colors.ink),
                    )
                }
            }
        },
        body = {
            LazyColumn(
                state = listState,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .quietScrollEdge(
                            enabled = true,
                            top = topBarInset,
                            alpha = {
                                quietScrollEdgeAlpha(
                                    firstVisibleItemIndex = listState.firstVisibleItemIndex,
                                    firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
                                )
                            },
                        ),
                contentPadding =
                    PaddingValues(start = 16.dp, end = 16.dp, top = topBarInset + 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (editing) {
                    item(key = "search-keyword") {
                        DarkSearchField(
                            label = P8_SEARCH_KEYWORD_LABEL,
                            value = keyword,
                            onValueChange = { keyword = it },
                        )
                    }
                    item(key = "search-window") {
                        DarkSearchWindowPicker(
                            selected = windowChoice,
                            counts = facetCounts,
                            onSelect = { windowChoice = it },
                        )
                    }
                    if (windowChoice == SearchWindowChoice.CUSTOM) {
                        item(key = "search-custom-start") {
                            DarkSearchField(
                                label = P8_SEARCH_CUSTOM_START_LABEL,
                                value = customStartText,
                                onValueChange = { customStartText = it },
                            )
                        }
                        item(key = "search-custom-end") {
                            DarkSearchField(
                                label = P8_SEARCH_CUSTOM_END_LABEL,
                                value = customEndText,
                                onValueChange = { customEndText = it },
                            )
                        }
                        if (customWindowInvalid) {
                            item(key = "search-custom-invalid") {
                                Text(
                                    text = P8_SEARCH_CUSTOM_INVALID_TEXT,
                                    color = colors.signalText,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                    if (tagFilterAvailable) {
                        item(key = "search-tag-merchant") {
                            DarkSearchTagMerchantFilterSection(
                                controller = tagController,
                                scope = scope,
                                expanded = tagFiltersExpanded,
                                onToggleExpanded = { tagFiltersExpanded = !tagFiltersExpanded },
                            )
                        }
                    }
                    item(key = "search-submit") {
                        DarkPrimaryButton(
                            text = P8_SEARCH_SUBMIT_LABEL,
                            enabled = submitEnabled,
                            onClick = { submit() },
                            modifier = Modifier.semantics { contentDescription = DARK_SEARCH_SUBMIT_DESCRIPTION },
                        )
                    }
                } else {
                    item(key = "search-summary") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val activeBusy = if (tagMode) tagController.loading else controller.loading
                            Text(
                                text = if (tagMode) tagController.submittedSummary else controller.submittedSummary,
                                color = colors.ink2,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = P8_SEARCH_EDIT_FILTERS_LABEL,
                                color = colors.accentText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier =
                                    Modifier
                                        .clip(RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius))
                                        .clickable(enabled = !activeBusy, role = Role.Button) { editing = true }
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                    if (tagMode) {
                        darkSearchTagMerchantResults(
                            controller = tagController,
                            scope = scope,
                            onOpenTransaction = onOpenTransaction,
                            totalCount = combinedTotalCount,
                        )
                    } else if (controller.loading) {
                        item(key = "search-loading") {
                            Text(
                                text = P8_SEARCH_LOADING_TEXT,
                                color = colors.muted,
                                fontSize = 13.sp,
                            )
                        }
                    } else {
                        val errorText = controller.failure
                        if (errorText != null) {
                            item(key = "search-failure") {
                                DarkSearchFailureCard(message = errorText)
                            }
                        } else if (controller.submitted) {
                            item(key = "search-results-header") {
                                Text(
                                    text = "搜索结果 · 共 ${controller.totalCount} 笔",
                                    color = colors.ink,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            if (controller.results.isEmpty()) {
                                item(key = "search-empty") {
                                    MochiEmptyState(
                                        title = "暂无搜索结果",
                                        modifier = Modifier.fillMaxWidth(),
                                        message = P8_SEARCH_EMPTY_TEXT,
                                    )
                                }
                            }
                            items(controller.results, key = { it.transactionId.value }) { item ->
                                DarkSearchResultRow(
                                    item = item,
                                    onClick = { onOpenTransaction(item.transactionId) },
                                )
                            }
                            controller.loadMoreFailure?.let { message ->
                                item(key = "search-load-more-error") {
                                    Text(
                                        text = message,
                                        color = colors.signalText,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                            if (controller.nextCursor != null) {
                                item(key = "search-load-more") {
                                    DarkSecondaryButton(
                                        text = if (controller.loadingMore) "正在加载更多…" else DARK_SEARCH_LOAD_MORE_LABEL,
                                        enabled = !controller.loadingMore,
                                        onClick = { controller.loadMore(scope) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
    )
}

private fun applySearchResult(
    result: DarkSearchPageResult,
    onLoaded: (DarkSearchPageData) -> Unit,
    onUnavailable: (String) -> Unit,
) {
    when (result) {
        is DarkSearchPageResult.Loaded -> onLoaded(result.data)
        is DarkSearchPageResult.Unavailable -> onUnavailable(result.message)
    }
}

@Composable
internal fun DarkSearchFailureCard(message: String) {
    val colors = DarkLedgerTheme.colors
    QuietTonalCard(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surface,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(
            text = message,
            color = colors.signalText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkSearchWindowPicker(
    selected: SearchWindowChoice,
    counts: Map<String, Long?>,
    onSelect: (SearchWindowChoice) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = P8_SEARCH_WINDOW_HEADER,
            color = colors.muted,
            fontSize = 12.sp,
        )
        MochiChipGroup(
            modifier = Modifier.fillMaxWidth(),
            wrap = true,
        ) {
            SearchWindowChoice.entries.forEach { choice ->
                val label =
                    darkSearchFacetChipLabel(
                        baseLabel = searchWindowLabel(choice),
                        count = counts[darkSearchFacetKeyForWindow(choice)],
                    )
                MochiChip(
                    label = label,
                    selected = selected == choice,
                    onClick = { onSelect(choice) },
                )
            }
        }
    }
}

@Composable
private fun DarkSearchField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            color = colors.muted,
            fontSize = 12.sp,
        )
        MochiTextField(
            value = value,
            onValueChange = onValueChange,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = label },
            placeholder = label,
            singleLine = true,
            clearButton = true,
            leading = {
                Icon(
                    imageVector = DarkShellIcons.Search,
                    contentDescription = null,
                    tint = colors.muted,
                    modifier = Modifier.size(18.dp),
                )
            },
        )
    }
}

internal fun darkSearchResultAmountLineText(
    line: DarkLedgerAmountLine,
    masked: Boolean = false,
): String {
    val amountText = if (masked) maskAmountText(line.text) else line.text
    return "${line.accountName} $amountText"
}

@Composable
internal fun DarkSearchResultRow(
    item: DarkSearchResultItem,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val amountMasked = LocalAppearancePreferences.current.amountMasked()
    MochiSurface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(DarkLedgerTheme.style.cardCornerRadius),
        color = colors.surface,
        contentColor = colors.ink,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = item.headerText,
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val badgeLine = darkSearchBadgeLine(item)
            if (badgeLine != null) {
                Text(
                    text = badgeLine,
                    color = colors.muted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (item.amountLines.isEmpty()) {
                item.amountAbsenceText?.let { absence ->
                    Text(
                        text = absence,
                        color = colors.faint,
                        fontSize = 12.sp,
                    )
                }
            } else {
                item.amountLines.forEach { line ->
                    Text(
                        text = darkSearchResultAmountLineText(line, amountMasked),
                        color = if (line.minorUnits < 0L) colors.red else colors.ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}

private fun darkSearchBadgeLine(item: DarkSearchResultItem): String? {
    val parts = ArrayList<String>()
    parts.addAll(item.categoryBadges)
    item.remainingBadgesText?.let(parts::add)
    if (item.hasUnclassified) parts.add("未分类")
    return if (parts.isEmpty()) null else parts.joinToString(" ")
}
