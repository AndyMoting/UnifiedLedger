package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CoroutineScope

@Composable
internal fun DarkAssetSectionHeader(text: String) {
    Text(
        text = text,
        color = DarkLedgerTheme.colors.muted,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier.padding(top = 6.dp),
    )
}

internal fun darkOpenAssetAccountFlow(
    account: DarkAssetAccountItem,
    onSelectAccount: (DarkAssetAccountItem) -> Unit,
) {
    onSelectAccount(account)
}

@Composable
internal fun DarkAssetAccountRow(
    account: DarkAssetAccountItem,
    onClick: () -> Unit = {},
    manageController: DarkAssetAccountManageController? = null,
    scope: CoroutineScope? = null,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(DarkLedgerTheme.style.cardCornerRadius)
    val controller = manageController
    val coroutineScope = scope
    val balanceDisplay = if (LocalAmountMask.current) maskAmountText(account.balanceText) else account.balanceText
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "查看账户流水",
                        onClick = onClick,
                    ).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = account.displayName,
                    color = if (account.active) colors.ink else colors.muted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = account.kindLabel,
                    color = colors.faint,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = balanceDisplay,
                color = if (account.minorUnits < 0L) colors.red else colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = ">",
                color = colors.faint,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        if (controller != null && coroutineScope != null && controller.available) {
            val expanded = controller.expandedAccountId == account.accountId
            val busy = controller.busyAccountId == account.accountId
            val pendingToggle = controller.pendingToggleAccount?.accountId == account.accountId
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(colors.line))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = if (account.active) "当前在用" else "已停用",
                    color = if (account.active) colors.muted else colors.faint,
                    fontSize = 11.sp,
                    modifier = Modifier.weight(1f),
                )
                DarkAssetManageAction(
                    text = if (expanded) "收起管理" else "管理账户",
                    enabled = !controller.isBusy,
                    onClick = { controller.toggleExpand(account) },
                )
            }
            if (expanded) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DarkAssetRenameField(
                        value = controller.renameText,
                        enabled = !busy,
                        onValueChange = controller::updateRenameText,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            DarkSecondaryButton(
                                text = "取消",
                                enabled = !busy,
                                onClick = {
                                    controller.cancelToggleActive()
                                    controller.toggleExpand(account)
                                },
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            DarkPrimaryButton(
                                text = if (busy) "正在保存…" else "保存名称",
                                enabled = !busy && controller.renameText.isNotBlank(),
                                onClick = { controller.submitRename(coroutineScope, account) },
                            )
                        }
                    }
                    if (pendingToggle) {
                        Text(
                            text =
                                if (account.active) {
                                    "确认停用「${account.name}」？停用后记账时将不再出现在可选账户中。"
                                } else {
                                    "确认重新启用「${account.name}」？"
                                },
                            color = colors.ink2,
                            fontSize = 12.sp,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                DarkSecondaryButton(
                                    text = "暂不处理",
                                    enabled = !busy,
                                    onClick = controller::cancelToggleActive,
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                DarkAssetManageAction(
                                    text =
                                        if (busy) {
                                            "正在处理…"
                                        } else if (account.active) {
                                            "确认停用"
                                        } else {
                                            "确认启用"
                                        },
                                    enabled = !busy,
                                    destructive = account.active,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = { controller.confirmToggleActive(coroutineScope) },
                                )
                            }
                        }
                    } else {
                        DarkAssetManageAction(
                            text =
                                if (busy) {
                                    "正在处理…"
                                } else if (account.active) {
                                    "停用账户"
                                } else {
                                    "启用账户"
                                },
                            enabled = !busy,
                            destructive = account.active,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { controller.requestToggleActive(account) },
                        )
                    }
                    if (controller.feedbackAccountId == account.accountId) {
                        controller.feedbackMessage?.let { message ->
                            Text(
                                text = message,
                                color = if (controller.feedbackIsError) colors.signalText else colors.ink2,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DarkAssetRenameField(
    value: String,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clip(shape)
                .background(colors.surface2)
                .border(1.dp, if (enabled) colors.line2 else colors.line, shape)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                text = "账户名称",
                color = colors.faint,
                fontSize = 14.sp,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            textStyle = TextStyle(color = if (enabled) colors.ink else colors.muted, fontSize = 14.sp),
            cursorBrush = SolidColor(colors.accent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
