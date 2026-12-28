package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.theme.DarkLedgerTheme
import com.unifiedledger.ui.theme.tabularNumbers
import ui.feice.mochi.basic.MochiHorizontalDivider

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
internal fun DarkDetailAmountCard(
    detail: DarkTransactionDetailData,
    amountEditable: Boolean = false,
    categoryEditable: Boolean = false,
    amountEditing: Boolean = false,
    amountDraft: String = "",
    amountSaveEnabled: Boolean = false,
    amountBusy: Boolean = false,
    onAmountDraftChange: (String) -> Unit = {},
    onEditAmount: () -> Unit = {},
    onSaveAmount: () -> Unit = {},
    onCancelAmount: () -> Unit = {},
    onEditCategory: () -> Unit = {},
) {
    val colors = DarkLedgerTheme.colors
    val textStyles = DarkLedgerTheme.textStyles
    val masked = LocalAmountMask.current || LocalAppearancePreferences.current.amountMasked()
    val single = detail.legs.singleOrNull()
    val cardShape = RoundedCornerShape(DarkLedgerTheme.style.cardCornerRadius)
    val cardModifier =
        if (single != null && amountEditable && !amountEditing) {
            Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .clickable(role = Role.Button, onClickLabel = "修改金额", onClick = onEditAmount)
        } else {
            Modifier.fillMaxWidth()
        }
    QuietTonalCard(
        modifier = cardModifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        if (single != null) {
            if (amountEditing) {
                DarkDetailInlineAmountEditor(
                    draft = amountDraft,
                    masked = masked,
                    busy = amountBusy,
                    saveEnabled = amountSaveEnabled,
                    onDraftChange = onAmountDraftChange,
                    onSave = onSaveAmount,
                    onCancel = onCancelAmount,
                )
            } else {
                Text(
                    text = darkDetailSignedAmount(single, masked),
                    color = darkDetailAmountColor(single.amount.minorUnits),
                    style = textStyles.displaySmall.tabularNumbers(),
                )
            }
            if (categoryEditable && !amountEditing) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius))
                            .clickable(role = Role.Button, onClickLabel = "修改分类", onClick = onEditCategory)
                            .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${single.accountName} · ${single.categoryText}",
                        color = colors.ink2,
                        style = textStyles.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = DarkShellIcons.ChevronRight,
                        contentDescription = "修改分类",
                        tint = colors.faint,
                        modifier = Modifier.size(16.dp),
                    )
                }
            } else {
                Text(
                    text = "${single.accountName} · ${single.categoryText}",
                    color = colors.ink2,
                    style = textStyles.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = detail.kindLabel,
                    color = colors.muted,
                    style = textStyles.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                if (amountEditable && !amountEditing) {
                    DarkDetailInlineAffordance(label = "点按修改金额")
                }
            }
        } else {
            detail.legs.forEach { leg ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = darkDetailSignedAmount(leg, masked),
                        color = darkDetailAmountColor(leg.amount.minorUnits),
                        style = textStyles.titleMedium.tabularNumbers(),
                    )
                    Text(
                        text = "${leg.accountName} · ${leg.categoryText}",
                        color = colors.ink2,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = detail.kindLabel,
                color = colors.muted,
                style = textStyles.bodySmall,
            )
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
internal fun DarkDetailInfoCard(
    detail: DarkTransactionDetailData,
    noteEditable: Boolean = false,
    noteEditing: Boolean = false,
    noteDraft: String = "",
    noteSaveEnabled: Boolean = false,
    noteBusy: Boolean = false,
    onNoteDraftChange: (String) -> Unit = {},
    onEditNote: () -> Unit = {},
    onSaveNote: () -> Unit = {},
    onCancelNote: () -> Unit = {},
) {
    val colors = DarkLedgerTheme.colors
    val noteValue = detail.note?.takeIf { it.isNotBlank() } ?: "无备注"
    QuietTonalCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        DarkDetailInfoRow(
            label = "统计时间",
            value = detail.statisticsAtText.ifBlank { DARK_DETAIL_TIME_MISSING_TEXT },
        )
        DarkDetailInfoRow(
            label = "资金发生时间",
            value = detail.occurredAtText.ifBlank { DARK_DETAIL_TIME_MISSING_TEXT },
        )
        DarkDetailInfoRow(label = "来源", value = detail.creationEntryLabel)
        when {
            noteEditing -> {
                Text(
                    text = "备注",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
                DarkDetailInlineNoteEditor(
                    draft = noteDraft,
                    busy = noteBusy,
                    saveEnabled = noteSaveEnabled,
                    onDraftChange = onNoteDraftChange,
                    onSave = onSaveNote,
                    onCancel = onCancelNote,
                )
            }
            noteEditable -> {
                DarkDetailEditableNoteRow(
                    value = noteValue,
                    onClick = onEditNote,
                )
            }
            else -> {
                DarkDetailInfoRow(label = "备注", value = noteValue)
            }
        }
    }
}

@Composable
private fun DarkDetailEditableNoteRow(
    value: String,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius))
                .clickable(role = Role.Button, onClickLabel = "修改备注", onClick = onClick)
                .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "备注",
            color = colors.muted,
            fontSize = 12.sp,
            modifier = Modifier.width(64.dp),
        )
        Text(
            text = value,
            color = colors.ink,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        DarkDetailInlineAffordance(label = "点按修改")
    }
}

@Composable
internal fun DarkDetailAnnotationCard(
    annotation: DarkTransactionAnnotation,
    catalog: DarkTagMerchantCatalog?,
    editable: Boolean,
    onEditTags: () -> Unit,
    onEditMerchant: () -> Unit,
    onEditAnnotations: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val tagNames = annotation.tagIds.map { darkSearchTagName(catalog, it) }.sorted()
    val merchantName = annotation.merchantId?.let { darkSearchMerchantName(catalog, it) }
    QuietTonalCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = "标签与商家",
            color = colors.ink,
            style = DarkLedgerTheme.textStyles.titleSmall,
        )
        DarkDetailAnnotationRow(
            label = "标签",
            pills = tagNames,
            text = tagNames.joinToString("、"),
            emptyText = "无标签",
            editable = editable,
            onClick = onEditTags,
        )
        MochiHorizontalDivider(color = colors.line)
        DarkDetailAnnotationRow(
            label = "商家",
            pills = emptyList(),
            text = merchantName.orEmpty(),
            emptyText = "未关联商家",
            editable = editable,
            onClick = onEditMerchant,
        )
        MochiHorizontalDivider(color = colors.line)
        DarkDetailAnnotationRow(
            label = "原币附注",
            pills = emptyList(),
            text = if (annotation.originalAmountInfo != null) "已填写" else "",
            emptyText = "未填写",
            editable = editable,
            onClick = onEditAnnotations,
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
                .clip(RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius))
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
    val shape = RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius)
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
    QuietTonalCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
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
            MochiHorizontalDivider(color = colors.line)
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
                .clip(RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius))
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
