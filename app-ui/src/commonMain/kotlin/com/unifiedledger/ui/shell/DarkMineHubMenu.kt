package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.theme.DarkLedgerTheme
import ui.feice.mochi.basic.MochiBadge
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.MochiListSection

internal val MINE_HUB_TOP_BAR_HEIGHT = 56.dp

/** Local sub-pages hosted by the Mine hub; controller steps keep their own navigation. */
internal enum class DarkMineHubPage(
    val title: String,
) {
    HUB("我的"),
    IMPORT("账单导入"),
    DATA("数据导出与备份恢复"),
    RECURRING_BILLS("周期账单"),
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
                .height(MINE_HUB_TOP_BAR_HEIGHT)
                .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkBackButton(onClick = onBack)
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            color = colors.ink,
            style = DarkLedgerTheme.textStyles.titleLarge,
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
    onOpenRecurringBills: () -> Unit = {},
    onOpenTagMerchant: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenRecycleBin: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val preferences = LocalAppearancePreferences.current
    val pendingCount = controller.pendingItems.size
    val masked = preferences.amountMasked()
    val scrollState = rememberScrollState()
    val statusBarTop = with(LocalDensity.current) { WindowInsets.statusBars.getTop(this).toDp() }
    val topInset = statusBarTop + MINE_HUB_TOP_BAR_HEIGHT
    val edgeAlpha = { (scrollState.value / QuietGlassDefaults.scrollEdgeRampPx).coerceIn(0f, 1f) }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .quietScrollEdge(enabled = true, top = topInset, alpha = edgeAlpha)
                .padding(horizontal = 16.dp)
                .padding(top = topInset + 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        MochiListSection(
            modifier = Modifier.fillMaxWidth(),
            header = "数据与账单",
        ) {
            MochiListRow(
                title = "账单导入",
                subtitle = "微信 / 支付宝 / 银行账单",
                leading = { HubIcon(DarkShellIcons.Download) },
                trailing = {
                    if (pendingCount > 0) {
                        MochiBadge(
                            text = "待确认 $pendingCount 笔",
                            color = DarkLedgerTheme.colors.accentSoft,
                            contentColor = DarkLedgerTheme.colors.accentText,
                        )
                    }
                },
                chevron = true,
                onClick = onOpenImport,
            )
            MochiListRow(
                title = "导入批次与撤销",
                subtitle = "查看历史导入批次及撤销校验",
                leading = { HubIcon(DarkShellIcons.Clock) },
                enabled = sessionManagementAvailable && controller.importSessionEntryEnabled,
                chevron = true,
                onClick = onOpenBatches,
            )
            MochiListRow(
                title = "数据导出与备份恢复",
                subtitle = "导出对账表格、备份或恢复账本",
                leading = { HubIcon(DarkShellIcons.Database) },
                chevron = true,
                onClick = onOpenData,
            )
            MochiListRow(
                title = "周期账单",
                subtitle = "固定账单提醒、草稿与授权自动记账",
                leading = { HubIcon(DarkShellIcons.Clock) },
                chevron = true,
                onClick = onOpenRecurringBills,
            )
        }
        MochiListSection(
            modifier = Modifier.fillMaxWidth(),
            header = "整理",
        ) {
            MochiListRow(
                title = "标签与商家",
                subtitle =
                    if (tagMerchantManagementAvailable) {
                        "管理常用标签与商户映射"
                    } else {
                        "管理常用标签与商户映射（暂未开放）"
                    },
                leading = { HubIcon(DarkShellIcons.Tag) },
                enabled = tagMerchantManagementAvailable && controller.tagMerchantEntryEnabled,
                chevron = true,
                onClick = onOpenTagMerchant,
            )
            MochiListRow(
                title = "回收站",
                subtitle =
                    if (onOpenRecycleBin != null) {
                        "查看已作废记录并恢复"
                    } else {
                        "查看已作废记录并恢复（暂未开放）"
                    },
                leading = { HubIcon(DarkShellIcons.Trash) },
                enabled = onOpenRecycleBin != null,
                chevron = true,
                onClick = { onOpenRecycleBin?.invoke() },
            )
        }
        MochiListSection(
            modifier = Modifier.fillMaxWidth(),
            header = "外观与偏好",
        ) {
            MochiListRow(
                title = "外观与主题",
                subtitle = "${darkAppearanceLabel(preferences.appearance())} · ${darkStylePresetLabel(preferences.stylePreset())}",
                leading = { HubIcon(DarkShellIcons.Palette) },
                chevron = true,
                onClick = onOpenAppearance,
            )
            MochiListRow(
                title = "金额隐私遮罩",
                subtitle = "隐藏所有金额数字，仅保留符号与币种",
                leading = { HubIcon(if (masked) DarkShellIcons.EyeOff else DarkShellIcons.Eye) },
                trailing = {
                    QuietSwitch(
                        checked = masked,
                        onCheckedChange = { preferences.setAmountMasked(it) },
                    )
                },
                chevron = false,
                onClick = { preferences.setAmountMasked(!masked) },
            )
        }
    }
}

@Composable
private fun HubIcon(icon: ImageVector) {
    val colors = DarkLedgerTheme.colors
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = colors.ink2,
        modifier = Modifier.size(20.dp),
    )
}
