package com.unifiedledger.ui.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.AppearancePreferences
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.theme.DarkLedgerTheme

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
 * Opened by the Assets header `+` button ([expanded]); the preview re-renders the resolved card
 * face (gradient, diagonal sheen, rim highlight and circular brand badge) as the user types the
 * account name and switches account type. Existing callbacks stay unchanged.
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
    var currencyCode by remember { mutableStateOf(CREATE_CURRENCIES.first().code) }
    val selectedCurrency = CREATE_CURRENCIES.firstOrNull { it.code == currencyCode } ?: CREATE_CURRENCIES.first()
    val previewName = name.ifBlank { "账户名称" }
    val previewFace = resolveAccountCardFace(name.ifBlank { "新账户" }, kind)
    val previewInk = chooseCardInk(previewFace.primaryArgb)
    val previewBadgeInk = chooseCardBadgeInk(previewFace)
    val previewKindLabel = if (kind == AccountKind.LIABILITY) "负债" else "资产"
    val masked = LocalAmountMask.current
    Dialog(onDismissRequest = { if (!creating) onToggle() }) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.surface)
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
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier =
                        Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(colors.surface2)
                            .clickable(enabled = !creating, role = Role.Button, onClickLabel = "关闭", onClick = onToggle),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = DarkShellIcons.Close,
                        contentDescription = "关闭",
                        tint = colors.ink2,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            LiveCardPreview(
                face = previewFace,
                ink = previewInk,
                badgeInk = previewBadgeInk,
                name = previewName,
                monogram = accountCardMonogram(name.ifBlank { "新账户" }),
                kindLabel = previewKindLabel,
                currency = selectedCurrency,
                masked = masked,
            )
            BasicTextField(
                value = name,
                onValueChange = onChangeName,
                singleLine = true,
                textStyle = TextStyle(color = colors.ink, fontSize = 15.sp),
                cursorBrush = SolidColor(colors.accent),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surface2)
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                decorationBox = { inner ->
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (name.isEmpty()) {
                            Text(
                                text = "名称，比如「招商银行」「微信零钱」",
                                color = colors.faint,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        inner()
                    }
                },
            )
            Text(
                text = "账户类型",
                color = colors.muted,
                fontSize = 12.sp,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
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
            Text(
                text = "货币",
                color = colors.muted,
                fontSize = 12.sp,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CREATE_CURRENCIES.forEach { option ->
                    DarkChip(
                        text = option.label,
                        selected = option.code == currencyCode,
                        onClick = { currencyCode = option.code },
                    )
                }
            }
            Text(
                text = "新建账户默认使用账本本位币，货币选择仅用于卡面预览。",
                color = colors.faint,
                fontSize = 11.sp,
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

@Composable
private fun LiveCardPreview(
    face: AccountCardFace,
    ink: Color,
    badgeInk: Color,
    name: String,
    monogram: String,
    kindLabel: String,
    currency: CreateCurrencyOption,
    masked: Boolean,
) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(shape)
                .background(Color(face.primaryArgb)),
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawAccountCardBase(face)
            drawAccountCardTexture(face.texture, ink)
            drawAccountCardRimHighlight()
        }
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AccountCardBadge(
                    monogram = monogram,
                    ink = badgeInk,
                    size = 32.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = name,
                        color = ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = kindLabel,
                        color = ink.copy(alpha = 0.78f),
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = "余额",
                color = ink.copy(alpha = 0.74f),
                fontSize = 11.sp,
            )
            QuietAmountText(
                minorUnits = 0L,
                precision = currency.precision,
                currencyCode = currency.code,
                masked = masked,
                integerFontSize = 24.sp,
                decimalFontSize = 16.sp,
                color = ink,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** Card-face customisation sheet: preset swatches, texture chips and auto-match reset. */
@Composable
internal fun AccountCardFaceDialog(
    target: WalletCardAccount,
    preferences: AppearancePreferences,
    onDismiss: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val accountId = target.account.accountId.value
    val stored = preferences.accountCardFace(accountId)
    val current = resolveAccountCardFace(target.account.name, target.kind, stored)
    val shape = RoundedCornerShape(20.dp)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(colors.surface)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "自定义卡面",
                color = colors.ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = target.account.name,
                color = colors.muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "卡片颜色",
                color = colors.ink2,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ACCOUNT_CARD_PRESETS.forEach { preset ->
                    val selected = current.presetId == preset.id
                    val swatch =
                        accountCardFaceFromPreset(preset.id, target.account.name, target.kind)?.primaryArgb
                            ?: preset.primaryArgb
                    Box(
                        modifier =
                            Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(swatch))
                                .border(
                                    width = 2.dp,
                                    color = if (selected) colors.accent else Color.Transparent,
                                    shape = CircleShape,
                                )
                                .clickable(role = Role.Button, onClickLabel = preset.displayName) {
                                    val face =
                                        accountCardFaceFromPreset(
                                            presetId = preset.id,
                                            accountName = target.account.name,
                                            accountKind = target.kind,
                                            texture = current.texture,
                                        ) ?: return@clickable
                                    preferences.setAccountCardFace(accountId, encodeAccountCardFace(face))
                                }
                                .semantics { contentDescription = preset.displayName },
                    )
                }
            }
            Text(
                text = "纹理",
                color = colors.ink2,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AccountCardTexture.entries.forEach { texture ->
                    DarkChip(
                        text = accountCardTextureLabel(texture),
                        selected = current.texture == texture,
                        onClick = {
                            preferences.setAccountCardFace(
                                accountId,
                                encodeAccountCardFace(accountCardFaceWithTexture(current, texture)),
                            )
                        },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    DarkSecondaryButton(
                        text = "恢复自动匹配",
                        enabled = stored != null,
                        onClick = { preferences.setAccountCardFace(accountId, null) },
                    )
                }
                Box(modifier = Modifier.weight(1f)) {
                    DarkPrimaryButton(
                        text = "完成",
                        enabled = true,
                        onClick = onDismiss,
                    )
                }
            }
        }
    }
}
