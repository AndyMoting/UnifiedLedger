package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.UiStylePreset
import com.unifiedledger.ui.theme.DarkLedgerTheme
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiChipGroup
import ui.feice.mochi.basic.MochiIconButton
import ui.feice.mochi.basic.MochiSurface
import ui.feice.mochi.basic.MochiTextField

private data class CreateCurrencyOption(
    val code: String,
    val label: String,
    val precision: Int,
)

private val CREATE_CURRENCIES: List<CreateCurrencyOption> =
    listOf(
        CreateCurrencyOption("CNY", "¥ 人民币", 2),
        CreateCurrencyOption("USD", "$ 美元", 2),
        CreateCurrencyOption("EUR", "€ 欧元", 2),
        CreateCurrencyOption("HKD", "HK$ 港币", 2),
        CreateCurrencyOption("GBP", "£ 英镑", 2),
        CreateCurrencyOption("JPY", "¥ 日元", 0),
    )

/**
 * Cungen-style Add Account sheet with a live card preview.
 *
 * Opened by the Assets header `+` button ([expanded]); the preview re-renders the shared resolved
 * card face (gradient, texture, material, specular, rim highlight and circular brand badge) as the
 * user types the account name and switches account type. Existing callbacks stay unchanged.
 */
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
    if (!expanded) return
    val colors = DarkLedgerTheme.colors
    val nothing = LocalUiStylePreset.current == UiStylePreset.NOTHING
    var currencyCode by remember { mutableStateOf(CREATE_CURRENCIES.first().code) }
    val selectedCurrency = CREATE_CURRENCIES.firstOrNull { it.code == currencyCode } ?: CREATE_CURRENCIES.first()
    val previewName = name.ifBlank { "账户名称" }
    val previewFace = resolveAccountCardFace(name.ifBlank { "新账户" }, kind)
    val previewKindLabel = if (kind == AccountKind.LIABILITY) "负债" else "资产"
    val masked = LocalAmountMask.current
    Dialog(onDismissRequest = { if (!creating) onToggle() }) {
        MochiSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(DarkLedgerTheme.style.cardCornerRadius),
            color = colors.surface,
            contentColor = colors.ink,
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "新建账户",
                        color = colors.ink,
                        style = DarkLedgerTheme.textStyles.titleLarge,
                        modifier = Modifier.weight(1f),
                    )
                    MochiIconButton(
                        onClick = onToggle,
                        enabled = !creating,
                        style = if (nothing) MochiButtonStyle.Outlined else MochiButtonStyle.Tonal,
                        size = 32.dp,
                        cornerRadius = DarkLedgerTheme.style.controlCornerRadius,
                    ) {
                        Icon(
                            imageVector = DarkShellIcons.Close,
                            contentDescription = "关闭",
                            tint = colors.ink2,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                AccountCardLivePreview(
                    face = previewFace,
                    name = previewName,
                    kindLabel = previewKindLabel,
                    minorUnits = 0L,
                    currencyPrecision = selectedCurrency.precision,
                    currencyCode = selectedCurrency.code,
                    masked = masked,
                    objectKey = "create-account-preview",
                )
                MochiTextField(
                    value = name,
                    onValueChange = onChangeName,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = "名称，比如「招商银行」「微信零钱」",
                    singleLine = true,
                    clearButton = true,
                )
                Text(
                    text = "账户类型",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
                MochiChipGroup(wrap = true) {
                    MochiChip(
                        label = "资产",
                        selected = kind == AccountKind.ASSET,
                        onClick = { onSelectKind(AccountKind.ASSET) },
                    )
                    MochiChip(
                        label = "负债",
                        selected = kind == AccountKind.LIABILITY,
                        onClick = { onSelectKind(AccountKind.LIABILITY) },
                    )
                }
                Text(
                    text = "预览货币",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
                MochiChipGroup(wrap = true) {
                    CREATE_CURRENCIES.forEach { option ->
                        MochiChip(
                            label = option.label,
                            selected = option.code == currencyCode,
                            onClick = { currencyCode = option.code },
                        )
                    }
                }
                Text(
                    text = "新建账户默认使用账本本位币，货币选择仅用于卡面预览。",
                    color = colors.faint,
                    style = DarkLedgerTheme.textStyles.bodySmall,
                )
                message?.let { text ->
                    Text(
                        text = text,
                        color = colors.ink2,
                        fontSize = 12.sp,
                    )
                }
                DarkPrimaryButton(
                    text = if (creating) "正在创建…" else "创建账户",
                    enabled = !creating && name.isNotBlank(),
                    onClick = onSubmit,
                )
            }
        }
    }
}
