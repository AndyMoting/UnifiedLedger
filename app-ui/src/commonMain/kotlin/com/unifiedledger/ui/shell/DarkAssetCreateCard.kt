package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkAssetCreateCard(
    expanded: Boolean,
    name: String,
    kind: AccountKind,
    creating: Boolean,
    message: String?,
    onToggle: () -> Unit,
    onChangeName: (String) -> Unit,
    onSelectKind: (AccountKind) -> Unit,
    onSubmit: () -> Unit,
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
        Text(
            text = if (expanded) "新建账户" else "＋新建账户",
            color = colors.accentText,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !creating, role = Role.Button, onClick = onToggle)
                    .padding(vertical = 4.dp),
        )
        if (expanded) {
            BasicTextField(
                value = name,
                onValueChange = onChangeName,
                singleLine = true,
                textStyle = TextStyle(color = colors.ink, fontSize = 14.sp),
                cursorBrush = SolidColor(colors.accent),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.surface2)
                        .border(1.dp, colors.line2, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                decorationBox = { inner ->
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (name.isEmpty()) {
                            Text(
                                text = "账户名称，例如：微信零钱",
                                color = colors.faint,
                                fontSize = 14.sp,
                            )
                        }
                        inner()
                    }
                },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DarkChip(
                    text = "资产",
                    selected = kind == AccountKind.ASSET,
                    onClick = { onSelectKind(AccountKind.ASSET) },
                )
                DarkChip(
                    text = "负债",
                    selected = kind == AccountKind.LIABILITY,
                    onClick = { onSelectKind(AccountKind.LIABILITY) },
                )
            }
            DarkPrimaryButton(
                text = if (creating) "正在创建…" else "创建账户",
                enabled = !creating && name.isNotBlank(),
                onClick = onSubmit,
            )
        }
        message?.let { text ->
            Text(
                text = text,
                color = colors.ink2,
                fontSize = 12.sp,
            )
        }
    }
}
