package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus

@Composable
internal fun DarkSearchTagMerchantFilterSection(
    controller: DarkTagMerchantSearchController,
    scope: CoroutineScope,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onToggleExpanded),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text =
                    if (controller.filterActive) {
                        "$DARK_SEARCH_TAG_MERCHANT_SECTION_TITLE（已选）"
                    } else {
                        DARK_SEARCH_TAG_MERCHANT_SECTION_TITLE
                    },
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (expanded) "收起" else "展开",
                color = colors.accentText,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        if (!expanded) return@Column
        val catalog = controller.catalog
        when {
            controller.catalogLoading && catalog == null -> {
                Text(text = "正在读取标签与商家目录…", color = colors.muted, fontSize = 12.sp)
            }
            controller.catalogError != null && catalog == null -> {
                Text(text = controller.catalogError.orEmpty(), color = colors.signal, fontSize = 12.sp)
                DarkSecondaryButton(
                    text = "重试",
                    enabled = !controller.catalogLoading,
                    onClick = { controller.loadCatalog(scope) },
                )
            }
            catalog == null -> {
                Text(text = "当前没有可筛选的标签或商家。", color = colors.muted, fontSize = 12.sp)
            }
            else -> {
                Text(text = "标签（可多选）", color = colors.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                val tags = darkSearchCatalogTags(catalog)
                if (tags.isEmpty()) {
                    Text(text = "当前没有可筛选的标签。", color = colors.muted, fontSize = 12.sp)
                } else {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        tags.forEach { item ->
                            val id = TagId(item.id)
                            DarkChip(
                                text = if (item.active) item.name else "${item.name}（已停用）",
                                selected = id in controller.selectedTagIds,
                                onClick = { controller.toggleTag(id) },
                            )
                        }
                    }
                }
                Text(text = "商家（选填）", color = colors.ink2, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                val merchants = darkSearchCatalogMerchants(catalog)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DarkChip(
                        text = "不关联商家",
                        selected = controller.selectedMerchantId == null,
                        onClick = { controller.selectMerchant(null) },
                    )
                    merchants.forEach { item ->
                        val id = MerchantId(item.id)
                        DarkChip(
                            text = if (item.active) item.name else "${item.name}（已停用）",
                            selected = controller.selectedMerchantId == id,
                            onClick = { controller.selectMerchant(id) },
                        )
                    }
                }
                if (controller.selectedMerchantId != null) {
                    DarkSearchMonthSwitcher(controller = controller)
                    DarkMerchantMonthlyAccumulationCard(controller = controller)
                }
            }
        }
    }
}

@Composable
private fun DarkSearchMonthSwitcher(controller: DarkTagMerchantSearchController) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "统计月份",
            color = colors.muted,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = DARK_SEARCH_MERCHANT_MONTH_SHIFT_PREVIOUS,
            color = colors.accentText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = {
                        controller.selectMonth(controller.month.plus(-1, DateTimeUnit.MONTH))
                    })
                    .padding(horizontal = 8.dp, vertical = 4.dp),
        )
        Text(
            text = darkSearchMonthLabel(controller.month),
            color = colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = DARK_SEARCH_MERCHANT_MONTH_SHIFT_NEXT,
            color = colors.accentText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = {
                        controller.selectMonth(controller.month.plus(1, DateTimeUnit.MONTH))
                    })
                    .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
internal fun DarkMerchantMonthlyAccumulationCard(controller: DarkTagMerchantSearchController) {
    val colors = DarkLedgerTheme.colors
    val amountMasked = LocalAppearancePreferences.current.amountMasked()
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "$DARK_SEARCH_MERCHANT_MONTH_TITLE · ${darkSearchMonthLabel(controller.month)}",
            color = colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        val failure = controller.accumulationFailure
        val loaded = controller.accumulation
        when {
            failure != null -> {
                Text(text = failure, color = colors.signal, fontSize = 12.sp)
            }
            controller.accumulationLoading && loaded == null -> {
                Text(text = DARK_SEARCH_MERCHANT_MONTH_LOADING_TEXT, color = colors.muted, fontSize = 12.sp)
            }
            loaded == null -> {
                Text(text = DARK_SEARCH_MERCHANT_MONTH_LOADING_TEXT, color = colors.muted, fontSize = 12.sp)
            }
            else -> {
                val lines = darkSearchMerchantAccumulationAmountLines(loaded, masked = amountMasked)
                if (lines.isEmpty()) {
                    Text(text = DARK_SEARCH_MERCHANT_MONTH_EMPTY_TEXT, color = colors.muted, fontSize = 12.sp)
                } else {
                    lines.forEach { line ->
                        Text(text = line, color = colors.ink, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                    Text(
                        text = "共 ${loaded.transactionCount} 笔交易",
                        color = colors.muted,
                        fontSize = 11.sp,
                    )
                }
                Text(
                    text = darkSearchMerchantAccumulationDisclosure(loaded),
                    color = colors.muted,
                    fontSize = 11.sp,
                )
            }
        }
    }
}

@Composable
internal fun DarkTagGroupTotalsCard(controller: DarkTagMerchantSearchController) {
    val colors = DarkLedgerTheme.colors
    if (controller.selectedTagIds.isEmpty()) return
    val amountMasked = LocalAppearancePreferences.current.amountMasked()
    val displays = darkSearchTagGroupTotalDisplays(controller.tagGroupTotals, controller.catalog, masked = amountMasked)
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "标签分组统计（普通支出）",
            color = colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        if (displays.isEmpty()) {
            Text(text = "暂无分组统计。", color = colors.muted, fontSize = 12.sp)
        } else {
            displays.forEach { display ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = display.tagName,
                        color = colors.ink2,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f),
                    )
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        display.amountLines.forEach { line ->
                            Text(text = line, color = colors.ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
        Text(
            text = DARK_SEARCH_TAG_GROUP_NON_ADDITIVE_DISCLOSURE,
            color = colors.muted,
            fontSize = 11.sp,
        )
    }
}

internal fun LazyListScope.darkSearchTagMerchantResults(
    controller: DarkTagMerchantSearchController,
    scope: CoroutineScope,
    onOpenTransaction: (TransactionId) -> Unit,
    totalCount: Long? = null,
) {
    if (controller.loading) {
        item(key = "tag-search-loading") {
            val colors = DarkLedgerTheme.colors
            Text(text = DARK_SEARCH_TAG_MERCHANT_LOADING_TEXT, color = colors.muted, fontSize = 13.sp)
        }
        return
    }
    val errorText = controller.failure
    if (errorText != null) {
        item(key = "tag-search-failure") {
            DarkSearchFailureCard(message = errorText)
        }
        return
    }
    if (!controller.submitted) return
    item(key = "tag-search-header") {
        val colors = DarkLedgerTheme.colors
        val headerText =
            if (totalCount != null) {
                "筛选结果 · 共 $totalCount 笔"
            } else {
                "筛选结果 · 已加载 ${controller.entries.size} 笔"
            }
        Text(
            text = headerText,
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
    if (controller.selectedMerchantId != null) {
        item(key = "tag-search-merchant-accumulation") {
            DarkMerchantMonthlyAccumulationCard(controller = controller)
        }
    }
    if (controller.selectedTagIds.isNotEmpty()) {
        item(key = "tag-search-group-totals") {
            DarkTagGroupTotalsCard(controller = controller)
        }
    }
    if (controller.entries.isEmpty()) {
        item(key = "tag-search-empty") {
            val colors = DarkLedgerTheme.colors
            Text(text = DARK_SEARCH_TAG_MERCHANT_EMPTY_TEXT, color = colors.muted, fontSize = 13.sp)
        }
    }
    items(controller.entries, key = { it.row.transactionId.value }) { entry ->
        DarkSearchResultRow(
            item =
                requireNotNull(entry.searchItem) {
                    "标签/商家搜索结果缺少金额投影数据"
                },
            onClick = { onOpenTransaction(entry.row.transactionId) },
        )
    }
    controller.loadMoreFailure?.let { message ->
        item(key = "tag-search-load-more-error") {
            val colors = DarkLedgerTheme.colors
            Text(text = message, color = colors.signal, fontSize = 12.sp)
        }
    }
    if (controller.nextCursor != null) {
        item(key = "tag-search-load-more") {
            DarkSecondaryButton(
                text = if (controller.loadingMore) "正在加载更多…" else DARK_SEARCH_TAG_MERCHANT_LOAD_MORE_TEXT,
                enabled = !controller.loadingMore,
                onClick = { controller.loadMore(scope) },
            )
        }
    }
}
