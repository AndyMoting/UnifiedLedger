package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTheme

/** Signed display text of one detail leg: `+` for income, `-` for expense, masked when requested. */
internal fun darkDetailSignedAmount(
    leg: DarkDetailLeg,
    masked: Boolean,
): String {
    val raw = leg.amountText
    val signed = if (leg.amount.minorUnits > 0L) "+$raw" else raw
    return darkDisplayAmount(signed, masked)
}

@Composable
internal fun DarkDetailAmountCard(detail: DarkTransactionDetailData) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current || LocalAppearancePreferences.current.amountMasked()
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = detail.kindLabel,
            color = colors.muted,
            fontSize = 12.sp,
        )
        val single = detail.legs.singleOrNull()
        if (single != null) {
            Text(
                text = darkDetailSignedAmount(single, masked),
                color = darkDetailAmountColor(single.amount.minorUnits),
                fontSize = 28.sp,
                fontWeight = FontWeight.SemiBold,
                style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
            )
            Text(
                text = "${single.accountName} · ${single.categoryText}",
                color = colors.ink2,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            detail.legs.forEach { leg ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = leg.accountName,
                            color = colors.ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = leg.categoryText,
                            color = colors.muted,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = darkDetailSignedAmount(leg, masked),
                        color = darkDetailAmountColor(leg.amount.minorUnits),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
                    )
                }
            }
        }
    }
}

@Composable
private fun darkDetailAmountColor(minorUnits: Long): androidx.compose.ui.graphics.Color {
    val colors = DarkLedgerTheme.colors
    return when {
        minorUnits < 0L -> colors.red
        minorUnits > 0L -> colors.green
        else -> colors.ink
    }
}

@Composable
internal fun DarkDetailInfoCard(detail: DarkTransactionDetailData) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(20.dp)
    val sameTime = detail.occurredAtText == detail.statisticsAtText
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DarkDetailInfoRow(
            label = if (sameTime) "时间" else "发生时间",
            value = detail.occurredAtText,
        )
        if (!sameTime) {
            DarkDetailInfoRow(label = "统计时间", value = detail.statisticsAtText)
        }
        DarkDetailInfoRow(label = "来源", value = detail.creationEntryLabel)
        DarkDetailInfoRow(label = "备注", value = detail.note?.takeIf { it.isNotBlank() } ?: "无备注")
    }
}

@Composable
internal fun DarkDetailAnnotationCard(
    annotation: DarkTransactionAnnotation,
    catalog: DarkTagMerchantCatalog?,
    editable: Boolean,
    onEditTags: () -> Unit,
    onEditMerchant: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(20.dp)
    val tagNames = annotation.tagIds.map { darkSearchTagName(catalog, it) }.sorted()
    val merchantName = annotation.merchantId?.let { darkSearchMerchantName(catalog, it) }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "标签与商家",
            color = colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        DarkDetailAnnotationRow(
            label = "标签",
            pills = tagNames,
            text = tagNames.joinToString("、"),
            emptyText = "无标签",
            editable = editable,
            onClick = onEditTags,
        )
        DarkDetailAnnotationRow(
            label = "商家",
            pills = emptyList(),
            text = merchantName.orEmpty(),
            emptyText = "未关联商家",
            editable = editable,
            onClick = onEditMerchant,
        )
    }
}

@Composable
private fun DarkDetailAnnotationRow(
    label: String,
    pills: List<String>,
    text: String,
    emptyText: String,
    editable: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val empty = pills.isEmpty() && text.isBlank()
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = editable, role = Role.Button, onClick = onClick)
                .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = colors.muted,
            fontSize = 12.sp,
            modifier = Modifier.width(48.dp),
        )
        if (pills.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                pills.forEach { pill -> DarkDetailTagPill(pill) }
            }
        } else {
            Text(
                text = if (empty) emptyText else text,
                color = if (empty) colors.muted else colors.ink,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        if (editable) {
            Text(
                text = "点按编辑",
                color = colors.faint,
                fontSize = 11.sp,
            )
            Spacer(Modifier.width(2.dp))
            Icon(
                imageVector = DarkShellIcons.ChevronRight,
                contentDescription = "编辑$label",
                tint = colors.faint,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun DarkDetailTagPill(text: String) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Text(
        text = text,
        color = colors.accentText,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier =
            Modifier
                .clip(shape)
                .background(colors.accentSoft)
                .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

/** Collapsible low-frequency section at the bottom of the detail sheet. */
@Composable
internal fun DarkDetailMoreSection(
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "更多记录与更正",
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = if (expanded) "收起" else "展开",
                color = colors.muted,
                fontSize = 12.sp,
            )
            Spacer(Modifier.width(2.dp))
            Icon(
                imageVector = if (expanded) DarkShellIcons.ChevronDown else DarkShellIcons.ChevronRight,
                contentDescription = null,
                tint = colors.muted,
                modifier = Modifier.size(16.dp),
            )
        }
        if (expanded) {
            content()
        }
    }
}

@Composable
internal fun DarkDetailRouteReplacementRow(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "修改入账方式",
            color = if (enabled) colors.ink else colors.muted,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = DarkShellIcons.ChevronRight,
            contentDescription = null,
            tint = if (enabled) colors.muted else colors.faint,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
internal fun DarkDetailInfoRow(
    label: String,
    value: String,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            color = colors.muted,
            fontSize = 12.sp,
            modifier = Modifier.width(64.dp),
        )
        Text(
            text = value,
            color = colors.ink,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f),
        )
    }
}
