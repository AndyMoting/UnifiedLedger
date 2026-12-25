package com.unifiedledger.ui.shell

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.theme.DarkLedgerTheme
import com.unifiedledger.ui.theme.readableInk

/** One deck entry: the asset-tab account plus its ledger kind for card-face auto-matching. */
internal data class WalletCardAccount(
    val account: DarkAssetAccountItem,
    val kind: AccountKind,
)

private const val MAX_VISIBLE_CARDS: Int = 7
private val CARD_HEIGHT = 178.dp
private val CARD_HEADER_PEEK = 64.dp
private val BADGE_SIZE = 34.dp
private const val CARD_PRESS_SCALE: Float = 0.985f

/** Combined highlight strength the scrim must defend against, including the metallic sheen bands. */
internal const val SCRIM_HIGHLIGHT_ALPHA_PLAIN: Float = 0.24f
internal const val SCRIM_HIGHLIGHT_ALPHA_TEXTURED: Float = 0.40f

/**
 * True top-down Apple Wallet / Cungen style card stack for the Assets tab.
 *
 * Every visible card exposes an unclipped [CARD_HEADER_PEEK]-tall top header strip (badge, account
 * name and concise type label) because cards stack from top to bottom with increasing `zIndex`:
 * each lower card cleanly overlaps the body of the card above it. The active card sits at the
 * bottom of the stack with its full height, showing the balance and a `自定义卡面` action. Tapping
 * a peeking header springs that card to the bottom/active position; tapping the active card opens
 * its account flow. The peeking headers themselves are the visual index, so no dot row is needed.
 */
@Composable
internal fun WalletCardDeck(
    accounts: List<WalletCardAccount>,
    onOpenAccountFlow: (AccountId) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (accounts.isEmpty()) return
    val preferences = LocalAppearancePreferences.current
    val masked = LocalAmountMask.current
    var activeAccountId by remember { mutableStateOf<AccountId?>(null) }
    var customizeTarget by remember { mutableStateOf<WalletCardAccount?>(null) }
    val activeAccount = accounts.firstOrNull { it.account.accountId == activeAccountId } ?: accounts.first()
    val activeId = activeAccount.account.accountId
    val ordered =
        accounts.filter { it.account.accountId != activeId } + activeAccount
    val visible = if (ordered.size > MAX_VISIBLE_CARDS) ordered.takeLast(MAX_VISIBLE_CARDS) else ordered
    val deckHeight = CARD_HEADER_PEEK * (visible.size - 1).toFloat() + CARD_HEIGHT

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
            visible.forEachIndexed { index, item ->
                key(item.account.accountId) {
                    val isActive = item.account.accountId == activeId
                    WalletDeckCard(
                        item = item,
                        stackIndex = index,
                        active = isActive,
                        masked = masked,
                        storedEncoded = preferences.accountCardFace(item.account.accountId.value),
                        onTap = {
                            if (isActive) {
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
        customizeTarget?.let { target ->
            AccountCardFaceDialog(
                target = target,
                preferences = preferences,
                onDismiss = { customizeTarget = null },
            )
        }
    }
}

/** Concise wallet type label shown on every card header (`储蓄卡`/`信用卡`/`钱包`/`资产`/`负债`). */
private fun walletCardTypeLabel(item: WalletCardAccount): String {
    val name = item.account.name
    return when {
        isCreditAccount(name, item.kind) -> "信用卡"
        item.kind == AccountKind.LIABILITY -> "负债"
        name.contains("微信") ||
            name.contains("支付宝") ||
            name.contains("零钱") ||
            name.contains("余额宝") ||
            name.contains("钱包") -> "钱包"
        name.contains("储蓄卡") || name.contains("借记卡") || name.contains("银行") -> "储蓄卡"
        else -> "资产"
    }
}

/** Crisp circular frosted-white brand badge carrying the account's monogram. */
@Composable
internal fun AccountCardBadge(
    monogram: String,
    ink: Color,
    modifier: Modifier = Modifier,
    size: Dp = BADGE_SIZE,
) {
    Box(
        modifier =
            modifier
                .size(size)
                .clip(CircleShape)
                .background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = monogram,
            color = remember(ink) { readableInk(ink, Color.Black, listOf(Color.White)) },
            fontSize = if (size >= 34.dp) 15.sp else 13.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

@Composable
private fun WalletDeckCard(
    item: WalletCardAccount,
    stackIndex: Int,
    active: Boolean,
    masked: Boolean,
    storedEncoded: String?,
    onTap: () -> Unit,
    onCustomize: () -> Unit,
) {
    val face = resolveAccountCardFace(item.account.name, item.kind, storedEncoded)
    val scrim = remember(face) { walletCardScrim(face) }
    val cardCornerRadius = DarkLedgerTheme.style.cardCornerRadius
    val cardShape = RoundedCornerShape(cardCornerRadius)
    val ink = chooseCardInk(face.primaryArgb)
    val badgeInk = chooseCardBadgeInk(face)
    val typeLabel = walletCardTypeLabel(item)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val offset by
        animateDpAsState(
            targetValue = CARD_HEADER_PEEK * stackIndex.toFloat(),
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "wallet-card-offset",
        )
    val elevation by
        animateDpAsState(
            targetValue = if (active) 10.dp else 2.dp,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "wallet-card-elevation",
        )
    val pressScale by
        animateFloatAsState(
            targetValue = if (pressed) CARD_PRESS_SCALE else 1f,
            animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
            label = "wallet-card-press-scale",
        )
    val balanceDescription = if (masked) "金额已隐藏" else item.account.balanceText
    val description =
        buildString {
            append(item.account.displayName)
            append("，")
            append(typeLabel)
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
                .zIndex(stackIndex.toFloat())
                .graphicsLayer {
                    shadowElevation = elevation.toPx()
                    shape = cardShape
                    clip = true
                    scaleX = pressScale
                    scaleY = pressScale
                }.clip(cardShape)
                .background(Color(face.primaryArgb))
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClickLabel = if (active) "查看账户流水" else "切换到最前",
                    onClick = onTap,
                ).semantics { contentDescription = description },
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawAccountCardBase(face)
            drawAccountCardTexture(face.texture, ink)
            drawRect(scrim)
            drawAccountCardRimHighlight(cornerRadius = cardCornerRadius)
        }
        if (active) {
            ActiveCardContent(
                item = item,
                typeLabel = typeLabel,
                ink = ink,
                badgeInk = badgeInk,
                masked = masked,
                onCustomize = onCustomize,
            )
        } else {
            CardHeaderStrip(
                item = item,
                typeLabel = typeLabel,
                ink = ink,
                badgeInk = badgeInk,
            )
        }
    }
}

@Composable
private fun CardHeaderStrip(
    item: WalletCardAccount,
    typeLabel: String,
    ink: Color,
    badgeInk: Color,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(CARD_HEADER_PEEK)
                .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccountCardBadge(
            monogram = accountCardMonogram(item.account.name),
            ink = badgeInk,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = item.account.displayName,
            color = ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = typeLabel,
            color = ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun ActiveCardContent(
    item: WalletCardAccount,
    typeLabel: String,
    ink: Color,
    badgeInk: Color,
    masked: Boolean,
    onCustomize: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(CARD_HEADER_PEEK),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccountCardBadge(
                monogram = accountCardMonogram(item.account.name),
                ink = badgeInk,
            )
            Spacer(Modifier.width(10.dp))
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
                    text = typeLabel,
                    color = ink,
                    fontSize = 11.sp,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "自定义卡面",
                color = ink,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                modifier =
                    Modifier
                        .clip(RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius))
                        .background(if (ink == Color.White) Color.Black.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.4f))
                        .clickable(role = Role.Button, onClickLabel = "自定义卡面", onClick = onCustomize)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(bottom = 14.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "余额",
                        color = ink,
                        fontSize = 12.sp,
                        maxLines = 1,
                    )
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
                }
                Text(
                    text = "查看流水 >",
                    color = ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 4.dp, start = 8.dp),
                )
            }
        }
    }
}

/** Protect white lettering over the gradient, including the sheen and crossing texture lines. */
internal fun walletCardScrim(face: AccountCardFace): Color {
    if (chooseCardInk(face.primaryArgb) != Color.White) return Color.Transparent
    val highlights =
        Color.White.copy(
            alpha =
                if (face.texture == AccountCardTexture.NONE) {
                    SCRIM_HIGHLIGHT_ALPHA_PLAIN
                } else {
                    SCRIM_HIGHLIGHT_ALPHA_TEXTURED
                },
        )
    val start = highlights.compositeOver(Color(face.primaryArgb))
    val end = highlights.compositeOver(Color(face.secondaryArgb))
    for (step in 0..12) {
        val shade = Color.Black.copy(alpha = step * 0.05f)
        if (shade.compositeOver(start).luminance() <= 0.18f && shade.compositeOver(end).luminance() <= 0.18f) {
            return shade
        }
    }
    return Color.Black
}
