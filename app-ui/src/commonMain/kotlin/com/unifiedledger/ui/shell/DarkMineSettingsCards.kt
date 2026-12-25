package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkReadableExportEntryCard(
    available: Boolean,
    onOpen: () -> Unit,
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
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "数据导出",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "把账目导出成表格文件，用于浏览与对账；导出不会改动账本。",
            color = colors.muted,
            fontSize = 12.sp,
        )
        DarkSecondaryButton(
            text = "导出账目",
            enabled = available,
            onClick = onOpen,
        )
    }
}

@Composable
internal fun DarkImportSessionEntryCard(
    onOpen: () -> Unit,
    enabled: Boolean = true,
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
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "导入批次与撤销",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "查看历史导入批次及整批撤销校验；撤销以追加作废记录完成，不删除原始记录。",
            color = colors.muted,
            fontSize = 12.sp,
        )
        DarkSecondaryButton(
            text = "查看导入批次",
            enabled = enabled,
            onClick = onOpen,
        )
    }
}

@Composable
internal fun DarkTagMerchantEntryCard(
    onOpen: () -> Unit,
    enabled: Boolean = true,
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
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "标签、商家与往来对象",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "管理标签、商家目录与借贷往来对象；停用或删除后仍保留历史记录。",
            color = colors.muted,
            fontSize = 12.sp,
        )
        DarkSecondaryButton(
            text = "管理标签与往来对象",
            enabled = enabled,
            onClick = onOpen,
        )
    }
}

@Composable
internal fun DarkCatalogBootstrapCard(
    controller: DarkMineController,
    onBootstrap: () -> Unit,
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
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "常用分类与账户",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "一键补齐日常记账常用的分类和账户，已存在的不会重复添加。",
            color = colors.muted,
            fontSize = 12.sp,
        )
        DarkSecondaryButton(
            text = if (controller.catalogBootstrapBusy) "正在补齐…" else "补齐常用分类与账户",
            enabled = !controller.catalogBootstrapBusy,
            onClick = onBootstrap,
        )
        controller.catalogBootstrapMessage?.let { message ->
            Text(
                text = message,
                color = colors.ink2,
                fontSize = 12.sp,
            )
        }
    }
}
