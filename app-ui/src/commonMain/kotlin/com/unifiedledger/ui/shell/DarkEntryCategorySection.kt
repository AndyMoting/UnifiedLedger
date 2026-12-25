package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

internal fun activeCategories(
    options: DarkEntryOptions,
    kind: DarkEntryKind,
): List<DarkEntryCategoryOption> = darkQuickEntryActiveCategories(options, kind)

internal fun darkQuickEntryActiveCategories(
    options: DarkEntryOptions,
    kind: DarkEntryKind,
): List<DarkEntryCategoryOption> =
    when (kind) {
        DarkEntryKind.EXPENSE -> options.expenseCategories
        DarkEntryKind.INCOME -> options.incomeCategories
        DarkEntryKind.TRANSFER,
        DarkEntryKind.REFUND,
        DarkEntryKind.LEND,
        DarkEntryKind.COLLECT,
        -> emptyList()
    }

@Composable
internal fun DarkEntrySegmented(
    selected: DarkEntryKind,
    kinds: List<DarkEntryKind>,
    onSelect: (DarkEntryKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        kinds.forEach { entry ->
            val isSelected = entry == selected
            val itemShape = RoundedCornerShape(10.dp)
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(itemShape)
                        .background(if (isSelected) colors.accentSoft else Color.Transparent)
                        .clickable(role = Role.Tab, onClick = { onSelect(entry) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = entry.label,
                    color = if (isSelected) colors.accentText else colors.muted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
internal fun DarkCategoryGrid(
    categories: List<DarkEntryCategoryOption>,
    selectedId: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    if (categories.isEmpty()) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text(
                text = "还没有可用的分类",
                color = colors.muted,
                fontSize = 13.sp,
            )
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(categories.size, key = { index -> categories[index].categoryId.value }) { index ->
            val category = categories[index]
            val isSelected = category.categoryId.value == selectedId
            val shape = RoundedCornerShape(14.dp)
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .clip(shape)
                        .background(if (isSelected) colors.accentSoft else colors.surface2)
                        .border(1.dp, if (isSelected) colors.accent else colors.line2, shape)
                        .clickable(role = Role.Button, onClick = { onSelect(category.categoryId.value) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = category.label,
                    color = if (isSelected) colors.accentText else colors.ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}
