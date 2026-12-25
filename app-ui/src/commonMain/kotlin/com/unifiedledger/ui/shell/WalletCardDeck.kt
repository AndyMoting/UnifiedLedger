package com.unifiedledger.ui.shell

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.AppearancePreferences
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.theme.DarkLedgerTheme

/** One deck entry: the asset-tab account plus its ledger kind for card-face auto-matching. */
internal data class WalletCardAccount(
    val account: DarkAssetAccountItem,
    val kind: AccountKind,
)

private const val MAX_VISIBLE_CARDS: Int = 5
private val CARD_HEIGHT = 172.dp
private val CARD_PEEK = 22.dp
private val CARD_SHAPE = RoundedCornerShape(20.dp)

/**
 * Apple Wallet-style depth-stacked card deck for the Assets tab.
 *
 * Up to five cards peek out below the active card; tapping a peeking card springs it to the front
 * and tapping the front card opens that account's flow. The front card carries a `自定义卡面`
 * action that opens a lightweight picker persisted through [AppearancePreferences].
 */
@Composable
internal fun WalletCardDeck(
    accounts: List<WalletCardAccount>,
    onOpenAccountFlow: (AccountId) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (accounts.isEmpty()) return
    val colors = DarkLedgerTheme.colors
    val preferences = LocalAppearancePreferences.current
    val masked = LocalAmountMask.current
    var activeAccountId by remember { mutableStateOf<AccountId?>(null) }
    var customizeTarget by remember { mutableStateOf<WalletCardAccount?>(null) }
    val activeAccount = accounts.firstOrNull { it.account.accountId == activeAccountId } ?: accounts.first()
    val activeId = activeAccount.account.accountId
    val ordered =
        listOf(activeAccount) + accounts.filter { it.account.accountId != activeId }
    val visible = ordered.take(MAX_VISIBLE_CARDS)
    val deckHeight = CARD_HEIGHT + CARD_PEEK * (visible.size - 1).toFloat()

    fun activate(item: WalletCardAccount) {
        activeAccountId = item.account.accountId
    }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = "卡片堆叠，共 ${accounts.size} 个账户，当前 ${activeAccount.account.name}"
                },
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(deckHeight),
        ) {
            visible.forEachIndexed { position, item ->
                key(item.account.accountId) {
                    WalletDeckCard(
                        item = item,
                        position = position,
                        active = position == 0,
                        masked = masked,
                        storedEncoded = preferences.accountCardFace(item.account.accountId.value),
                        onTap = {
                            if (position == 0) {
                                onOpenAccountFlow(item.account.accountId)
                            } else {
                                activate(item)
                            }
                        },
                        onCustomize = { customizeTarget = item },
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            accounts.forEach { item ->
                val selected = item.account.accountId == activeId
                val dotSize by
                    animateDpAsState(
                        targetValue = if (selected) 8.dp else 6.dp,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                        label = "wallet-dot-size",
                    )
                Box(
                    modifier =
                        Modifier
                            .padding(horizontal = 3.dp)
                            .size(dotSize)
                            .clip(CircleShape)
                            .background(if (selected) colors.accent else colors.line2)
                            .clickable(role = Role.Button, onClickLabel = "切换到 ${item.account.name}") { activate(item) }
                            .semantics { contentDescription = if (selected) "当前 ${item.account.name}" else item.account.name },
                )
            }
        }
        customizeTarget?.let { target ->
            AccountCardFaceDialog(
                target = target,
                preferences = preferences,
                onDismiss = { customizeTarget = null },
            )
        }
    }
}

@Composable
private fun WalletDeckCard(
    item: WalletCardAccount,
    position: Int,
    active: Boolean,
    masked: Boolean,
    storedEncoded: String?,
    onTap: () -> Unit,
    onCustomize: () -> Unit,
) {
    val face = resolveAccountCardFace(item.account.name, item.kind, storedEncoded)
    val ink = chooseCardInk(face.primaryArgb)
    val offset by
        animateDpAsState(
            targetValue = CARD_PEEK * position.toFloat(),
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "wallet-card-offset",
        )
    val scale by
        animateFloatAsState(
            targetValue = 1f - position * 0.035f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "wallet-card-scale",
        )
    val elevation by
        animateDpAsState(
            targetValue = (MAX_VISIBLE_CARDS - position).coerceAtLeast(1) * 3.dp,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "wallet-card-elevation",
        )
    val balanceDescription = if (masked) "金额已隐藏" else item.account.balanceText
    val description =
        buildString {
            append(item.account.name)
            append("，")
            append(item.account.kindLabel)
            append("，余额 ")
            append(balanceDescription)
            if (active) append("，点按查看流水") else append("，点按切换到最前")
        }
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(CARD_HEIGHT)
                .offset(y = offset)
                .zIndex((MAX_VISIBLE_CARDS - position).toFloat())
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    shadowElevation = elevation.toPx()
                    shape = CARD_SHAPE
                    clip = true
                }
                .clip(CARD_SHAPE)
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(face.primaryArgb), Color(face.secondaryArgb)),
                    ),
                )
                .clickable(
                    role = Role.Button,
                    onClickLabel = if (active) "查看账户流水" else "切换到最前",
                    onClick = onTap,
                )
                .semantics { contentDescription = description },
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawAccountCardTexture(face.texture, ink)
        }
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.account.displayName,
                        color = ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.account.kindLabel,
                        color = ink.copy(alpha = 0.78f),
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
                if (active) {
                    Text(
                        text = "自定义卡面",
                        color = ink.copy(alpha = 0.92f),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        modifier =
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(ink.copy(alpha = 0.16f))
                                .clickable(role = Role.Button, onClickLabel = "自定义卡面", onClick = onCustomize)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            QuietAmountText(
                minorUnits = item.account.minorUnits,
                precision = item.account.currency.precision,
                currencyCode = item.account.currency.code,
                masked = masked,
                integerFontSize = 28.sp,
                decimalFontSize = 19.sp,
                color = ink,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (active) "点按查看账户流水" else "点按切换到最前",
                color = ink.copy(alpha = 0.72f),
                fontSize = 11.sp,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun AccountCardFaceDialog(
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
