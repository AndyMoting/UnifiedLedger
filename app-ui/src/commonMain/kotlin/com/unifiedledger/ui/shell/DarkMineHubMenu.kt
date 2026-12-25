package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.theme.DarkLedgerTheme

/** Local sub-pages hosted by the Mine hub; controller steps keep their own navigation. */
internal enum class DarkMineHubPage(
    val title: String,
) {
    HUB("我的"),
    IMPORT("账单导入"),
    DATA("数据导出与备份恢复"),
    APPEARANCE("外观与主题"),
    ;

    companion object {
        fun fromKey(key: String?): DarkMineHubPage = entries.firstOrNull { it.name == key } ?: HUB
    }
}

@Composable
internal fun DarkMineHubTopBar(
    title: String,
    onBack: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkBackButton(onClick = onBack)
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            color = colors.ink,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun DarkMineHubScreen(
    controller: DarkMineController,
    sessionManagementAvailable: Boolean,
    tagMerchantManagementAvailable: Boolean,
    onOpenImport: () -> Unit,
    onOpenBatches: () -> Unit,
    onOpenData: () -> Unit,
    onOpenTagMerchant: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenRecycleBin: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val preferences = LocalAppearancePreferences.current
    val pendingCount = controller.pendingItems.size
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        DarkMineHubGroup(title = "数据与账单") {
            DarkMineHubRow(
                icon = DarkMineHubIcons.Import,
                title = "账单导入",
                subtitle = "微信 / 支付宝 / 银行账单",
                badge = if (pendingCount > 0) "待确认 $pendingCount 笔" else null,
                onClick = onOpenImport,
            )
            DarkMineHubDivider()
            DarkMineHubRow(
                icon = DarkMineHubIcons.Batches,
                title = "导入批次与撤销",
                subtitle = "查看历史导入批次及撤销校验",
                enabled = sessionManagementAvailable && controller.importSessionEntryEnabled,
                onClick = onOpenBatches,
            )
            DarkMineHubDivider()
            DarkMineHubRow(
                icon = DarkMineHubIcons.Data,
                title = "数据导出与备份恢复",
                subtitle = "导出对账表格、备份或恢复账本",
                onClick = onOpenData,
            )
        }
        DarkMineHubGroup(title = "整理") {
            DarkMineHubRow(
                icon = DarkMineHubIcons.Tag,
                title = "标签与商家",
                subtitle =
                    if (tagMerchantManagementAvailable) {
                        "管理常用标签与商户映射"
                    } else {
                        "管理常用标签与商户映射（暂未开放）"
                    },
                enabled = tagMerchantManagementAvailable && controller.tagMerchantEntryEnabled,
                onClick = onOpenTagMerchant,
            )
            DarkMineHubDivider()
            DarkMineHubRow(
                icon = DarkMineHubIcons.Trash,
                title = "回收站",
                subtitle =
                    if (onOpenRecycleBin != null) {
                        "查看已作废记录并恢复"
                    } else {
                        "查看已作废记录并恢复（暂未开放）"
                    },
                enabled = onOpenRecycleBin != null,
                onClick = { onOpenRecycleBin?.invoke() },
            )
        }
        DarkMineHubGroup(title = "外观与偏好") {
            DarkMineHubRow(
                icon = DarkMineHubIcons.Palette,
                title = "外观与主题",
                subtitle = "${darkAppearanceLabel(preferences.appearance())} · ${darkStylePresetLabel(preferences.stylePreset())}",
                onClick = onOpenAppearance,
            )
            DarkMineHubDivider()
            DarkMineHubToggleRow(
                icon = if (preferences.amountMasked()) DarkMineHubIcons.EyeOff else DarkMineHubIcons.Eye,
                title = "金额隐私遮罩",
                subtitle = "隐藏所有金额数字，仅保留符号与币种",
                checked = preferences.amountMasked(),
                onCheckedChange = { preferences.setAmountMasked(it) },
            )
        }
    }
}

@Composable
private fun DarkMineHubGroup(
    title: String,
    content: @Composable () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            color = colors.muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(start = 4.dp),
        )
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(QUIET_CARD_RADIUS))
                    .background(colors.surface)
                    .padding(vertical = 4.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun DarkMineHubRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    badge: String? = null,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) colors.ink2 else colors.faint,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    color = if (enabled) colors.ink else colors.muted,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (badge != null) {
                    Spacer(Modifier.width(8.dp))
                    DarkMinePendingBadge(text = badge)
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = if (enabled) colors.muted else colors.faint,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = DarkShellIcons.ChevronRight,
            contentDescription = null,
            tint = if (enabled) colors.muted else colors.faint,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun DarkMineHubToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.ink2,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = colors.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                color = colors.muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        QuietSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun DarkMinePendingBadge(text: String) {
    val colors = DarkLedgerTheme.colors
    Text(
        text = text,
        color = colors.accentText,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        modifier =
            Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(colors.accentSoft)
                .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

@Composable
private fun DarkMineHubDivider() {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = 46.dp, end = 14.dp)
                .height(1.dp)
                .background(DarkLedgerTheme.colors.line),
    )
}

private object DarkMineHubIcons {
    val Import: ImageVector by lazy {
        hubVectorIcon("DarkMineHub.Import", "M12 4v10M8 10.5 12 14.5 16 10.5M5 19.5h14")
    }

    val Batches: ImageVector by lazy {
        hubVectorIcon(
            "DarkMineHub.Batches",
            "M12 4.5 4.5 8.5 12 12.5 19.5 8.5 12 4.5ZM4.5 12.5 12 16.5 19.5 12.5M4.5 16.5 12 20.5 19.5 16.5",
        )
    }

    val Data: ImageVector by lazy {
        hubVectorIcon(
            "DarkMineHub.Data",
            "M5 4.5h14a1.5 1.5 0 0 1 1.5 1.5v12a1.5 1.5 0 0 1-1.5 1.5H5A1.5 1.5 0 0 1 3.5 18V6A1.5 1.5 0 0 1 5 4.5ZM3.5 9.5h17M3.5 14.5h17M9.5 9.5v10",
        )
    }

    val Tag: ImageVector by lazy {
        hubVectorIcon(
            "DarkMineHub.Tag",
            "M4.5 5.5a1 1 0 0 1 1-1H11l8.5 8.5a1 1 0 0 1 0 1.4l-5.1 5.1a1 1 0 0 1-1.4 0L4.5 11V5.5ZM8 8.5h.01",
        )
    }

    val Trash: ImageVector by lazy {
        hubVectorIcon(
            "DarkMineHub.Trash",
            "M5 7h14M9.5 7V5.2a1 1 0 0 1 1-1h3a1 1 0 0 1 1 1V7M6.5 7l.8 11.2a1 1 0 0 0 1 .8h7.4a1 1 0 0 0 1-.8L17.5 7M10 10.5v5M14 10.5v5",
        )
    }

    val Palette: ImageVector by lazy {
        hubVectorIcon(
            "DarkMineHub.Palette",
            "M12 3.5a8.5 8.5 0 1 0 0 17c1.2 0 1.7-.8 1.4-1.8-.3-1 .4-1.9 1.4-1.9h1.7a3.5 3.5 0 0 0 3.5-3.5c0-5.5-4-9.8-8-9.8ZM8 11h.01M10.5 7.5h.01M14.5 8h.01M17.5 11h.01",
        )
    }

    val Eye: ImageVector by lazy {
        hubVectorIcon(
            "DarkMineHub.Eye",
            "M2.5 12s3.5-6.5 9.5-6.5 9.5 6.5 9.5 6.5-3.5 6.5-9.5 6.5S2.5 12 2.5 12Z " +
                "M12 14.75a2.75 2.75 0 1 0 0-5.5 2.75 2.75 0 0 0 0 5.5Z",
        )
    }

    val EyeOff: ImageVector by lazy {
        hubVectorIcon(
            "DarkMineHub.EyeOff",
            "M3 3l18 18 " +
                "M10.6 5.1A10.8 10.8 0 0 1 12 5c6 0 9.5 7 9.5 7a17 17 0 0 1-3.1 4.2 " +
                "M6.4 6.6C3.9 8.4 2.5 12 2.5 12s3.5 7 9.5 7c1.6 0 3-.4 4.2-1 " +
                "M9.9 9.9a3 3 0 0 0 4.2 4.2",
        )
    }
}

private fun hubVectorIcon(
    name: String,
    pathData: String,
): ImageVector =
    ImageVector
        .Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            addPath(
                pathData = addPathNodes(pathData),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
