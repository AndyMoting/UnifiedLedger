package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.ui.CatalogNotice
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkCategoryTopBar(
    canLeave: Boolean,
    canCreate: Boolean,
    showRefresh: Boolean,
    refreshEnabled: Boolean,
    onBack: () -> Unit,
    onCreateGroup: () -> Unit,
    onRefresh: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "‹ 返回",
            color = if (canLeave) colors.accentText else colors.faint,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = canLeave, role = Role.Button, onClick = onBack)
                    .padding(horizontal = 8.dp, vertical = 12.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "分类管理",
            color = colors.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        if (showRefresh) {
            Text(
                text = "刷新",
                color = if (refreshEnabled) colors.accentText else colors.faint,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier =
                    Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = refreshEnabled, role = Role.Button, onClick = onRefresh)
                        .padding(horizontal = 8.dp, vertical = 12.dp),
            )
        }
        if (canCreate) {
            Text(
                text = "＋新建分组",
                color = colors.accentText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier =
                    Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onCreateGroup)
                        .padding(horizontal = 8.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
internal fun DarkCategoryKindTabs(
    selectedKind: CategoryKind,
    enabled: Boolean,
    onSelect: (CategoryKind) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DarkCategoryTabChip(
            text = "支出分类",
            selected = selectedKind == CategoryKind.EXPENSE,
            enabled = enabled,
            onClick = { onSelect(CategoryKind.EXPENSE) },
            modifier = Modifier.weight(1f),
        )
        DarkCategoryTabChip(
            text = "收入分类",
            selected = selectedKind == CategoryKind.INCOME,
            enabled = enabled,
            onClick = { onSelect(CategoryKind.INCOME) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun DarkCategoryTabChip(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier =
            modifier
                .heightIn(min = 44.dp)
                .clip(shape)
                .background(if (selected) colors.accentSoft else colors.surface)
                .border(1.dp, if (selected) colors.accent else colors.line2, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (selected) colors.accentText else colors.ink2,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
internal fun DarkCategoryNoticeBanner(
    notice: CatalogNotice,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (notice.error) colors.signalSoft else colors.surface2)
                .border(1.dp, if (notice.error) colors.signal else colors.line2, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .semantics {
                    liveRegion = LiveRegionMode.Assertive
                    contentDescription = notice.message
                },
    ) {
        Text(
            text = notice.message,
            color = if (notice.error) colors.signal else colors.ink2,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
