package com.unifiedledger.ui.shell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkAssociationSection(
    options: DarkEntryOptions,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    selectedTagIds: Set<String>,
    onToggleTag: (String) -> Unit,
    selectedMerchantId: String?,
    onSelectMerchant: (String?) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    if (options.activeTags.isEmpty() && options.activeMerchants.isEmpty()) return
    val summary =
        buildList {
            if (selectedTagIds.isNotEmpty()) add("标签 ${selectedTagIds.size}")
            if (selectedMerchantId != null) add("商家 1")
        }.joinToString(" / ").ifEmpty { "未选" }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onToggleExpanded)
                    .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "标签 / 商家（选填）",
                color = colors.ink2,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = summary,
                    color = colors.muted,
                    fontSize = 12.sp,
                )
                Icon(
                    imageVector = if (expanded) DarkShellIcons.ChevronDown else DarkShellIcons.ChevronRight,
                    contentDescription = null,
                    tint = colors.muted,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        if (expanded) {
            if (options.activeTags.isNotEmpty()) {
                Text(text = "标签（可多选）", color = colors.faint, fontSize = 11.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(options.activeTags, key = { it.tagId.value }) { tag ->
                        DarkEntryChip(
                            text = tag.label,
                            selected = tag.tagId.value in selectedTagIds,
                            onClick = { onToggleTag(tag.tagId.value) },
                        )
                    }
                }
            }
            if (options.activeMerchants.isNotEmpty()) {
                Text(text = "商家（单选）", color = colors.faint, fontSize = 11.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item(key = "no-merchant") {
                        DarkEntryChip(
                            text = "不关联",
                            selected = selectedMerchantId == null,
                            onClick = { onSelectMerchant(null) },
                        )
                    }
                    items(options.activeMerchants, key = { it.merchantId.value }) { merchant ->
                        DarkEntryChip(
                            text = merchant.label,
                            selected = merchant.merchantId.value == selectedMerchantId,
                            onClick = {
                                onSelectMerchant(
                                    if (merchant.merchantId.value == selectedMerchantId) null else merchant.merchantId.value,
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}
