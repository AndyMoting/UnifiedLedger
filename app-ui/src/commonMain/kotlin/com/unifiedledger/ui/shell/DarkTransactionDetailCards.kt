package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkDetailAmountCard(detail: DarkTransactionDetailData) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "类型 · ${detail.kindLabel}",
            color = colors.muted,
            fontSize = 12.sp,
        )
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
                    text = leg.amountText,
                    color = if (leg.amount.minorUnits < 0L) colors.red else colors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
internal fun DarkDetailInfoCard(detail: DarkTransactionDetailData) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        DarkDetailInfoRow(label = "发生时间", value = detail.occurredAtText)
        DarkDetailInfoRow(label = "统计时间", value = detail.statisticsAtText)
        DarkDetailInfoRow(label = "来源", value = detail.creationEntryLabel)
        DarkDetailInfoRow(label = "备注", value = detail.note?.takeIf { it.isNotBlank() } ?: "无备注")
    }
}

@Composable
internal fun DarkDetailAnnotationCard(
    annotation: DarkTransactionAnnotation,
    catalog: DarkTagMerchantCatalog?,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    val tagNames = annotation.tagIds.map { darkSearchTagName(catalog, it) }.sorted()
    val merchantName = annotation.merchantId?.let { darkSearchMerchantName(catalog, it) }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "标签与商家",
            color = colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        DarkDetailInfoRow(
            label = "标签",
            value = if (tagNames.isEmpty()) "无标签" else tagNames.joinToString("、"),
        )
        DarkDetailInfoRow(
            label = "商家",
            value = merchantName ?: "未关联商家",
        )
    }
}

@Composable
internal fun DarkDetailActionsSection(
    refundVisible: Boolean,
    annotationVisible: Boolean,
    routeReplacementVisible: Boolean,
    enabled: Boolean,
    onStartRefund: () -> Unit,
    onEditAnnotations: () -> Unit,
    onOpenRouteReplacement: () -> Unit,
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
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "快捷操作",
            color = colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        if (refundVisible) {
            DarkDetailActionButton(
                text = "记录退款",
                enabled = enabled,
                primary = true,
                onClick = onStartRefund,
            )
        }
        if (annotationVisible) {
            DarkDetailActionButton(
                text = "编辑标签/商家",
                enabled = enabled,
                primary = false,
                onClick = onEditAnnotations,
            )
        }
        if (routeReplacementVisible) {
            DarkDetailActionButton(
                text = "修改入账方式",
                enabled = enabled,
                primary = false,
                onClick = onOpenRouteReplacement,
            )
        }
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
