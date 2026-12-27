package com.unifiedledger.ui.shell

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.LocalFeedbackPolicy
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTheme
import com.unifiedledger.ui.theme.readableInk

/** One deck entry: the asset-tab account plus its ledger kind for card-face auto-matching. */
internal data class WalletCardAccount(
    val account: DarkAssetAccountItem,
    val kind: AccountKind,
)

private val CARD_HEIGHT = WALLET_DECK_MAIN_CARD_HEIGHT_DP.dp
private val CARD_HEADER_PEEK = WALLET_DECK_HEADER_PEEK_DP.dp
private val BADGE_SIZE = 34.dp
private const val CARD_PRESS_SCALE: Float = 0.985f
private const val WALLET_AMOUNT_BASE_FONT_SIZE_SP: Float = 28f
private const val WALLET_AMOUNT_MIN_FONT_SIZE_SP: Float = 8f
private const val WALLET_INLINE_MIN_FONT_SIZE_SP: Float = 15f
private const val WALLET_AMOUNT_DECIMAL_SCALE: Float = 0.68f

/** Combined highlight strength the scrim must defend against, including the metallic sheen bands. */
internal const val SCRIM_HIGHLIGHT_ALPHA_PLAIN: Float = 0.24f
internal const val SCRIM_HIGHLIGHT_ALPHA_TEXTURED: Float = 0.40f

/** Source-order wallet accounts: asset accounts first, then liability accounts. */
internal fun darkWalletCardAccounts(data: DarkAssetsData): List<WalletCardAccount> =
    data.assetAccounts.map { WalletCardAccount(it, AccountKind.ASSET) } +
        data.liabilityAccounts.map { WalletCardAccount(it, AccountKind.LIABILITY) }

/**
 * Top-down wallet card stack for the Assets tab.
 *
 * The active card sits at the top with its full 178dp body and is fully derived from the hoisted
 * [activeAccountId]; this composable keeps no shadow copy of the selection. Below it, up to six
 * other accounts expose their fully visible 64dp header strips, capped from the measured deck
 * height. The display order is derived from the source accounts by pure functions and never
 * mutates the real account order. Every hit target is distinct: the active header toggles the
 * inactive header stack, an exposed header selects its stable account id, the main card body opens
 * its account flow, the customization action only opens the card-face editor, and 展开全部 opens
 * the full accessible account list the overflow accounts remain reachable through.
 */
@Composable
internal fun WalletCardDeck(
    accounts: List<WalletCardAccount>,
    activeAccountId: AccountId?,
    onSelectAccount: (AccountId) -> Unit,
    onOpenAccountFlow: (AccountId) -> Unit,
    modifier: Modifier = Modifier,
    availableHeightDp: Int? = null,
    ledgerId: String = "",
    ledgerGenerationKey: Int = 0,
) {
    if (accounts.isEmpty()) return
    val preferences = LocalAppearancePreferences.current
    val masked = LocalAmountMask.current
    var customizeTargetId by remember { mutableStateOf<AccountId?>(null) }
    var showAllAccounts by remember { mutableStateOf(false) }
    var headersExpanded by rememberSaveable { mutableStateOf(true) }
    val layout =
        walletDeckLayout(
            accounts = accounts,
            activeAccountId = activeAccountId,
            maxVisibleCards = walletDeckVisibleCardCap(availableHeightDp, accountCount = accounts.size),
            headersExpanded = headersExpanded,
            availableHeightDp = availableHeightDp,
        )
    val main = layout.main ?: return
    val mainId = main.account.accountId
    val customizeTarget = accounts.firstOrNull { it.account.accountId == customizeTargetId }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription =
                        "卡片堆叠，共 ${accounts.size} 个账户，当前 ${main.account.name}，显示 ${layout.visibleCards.size} 张"
                },
    ) {
        layout.expandAllTarget?.let { target ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WalletDeckExpandAllButton(target = target, onClick = { showAllAccounts = true })
            }
        }
        WalletDeckMainCard(
            item = main,
            masked = masked,
            ledgerId = ledgerId,
            ledgerGenerationKey = ledgerGenerationKey,
            storedEncoded = preferences.accountCardFace(mainId.value),
            headersExpanded = headersExpanded,
            onToggleHeaders = { headersExpanded = !headersExpanded },
            onOpenFlow = { onOpenAccountFlow(mainId) },
            onCustomize = { customizeTargetId = mainId },
        )
        layout.headers.forEach { slot ->
            key(slot.item.account.accountId) {
                WalletDeckInactiveHeader(
                    item = slot.item,
                    storedEncoded = preferences.accountCardFace(slot.item.account.accountId.value),
                    onSelect = onSelectAccount,
                )
            }
        }
        if (showAllAccounts) {
            WalletDeckAllAccountsDialog(
                layout = layout,
                onSelect = { accountId ->
                    onSelectAccount(accountId)
                    showAllAccounts = false
                },
                onDismiss = { showAllAccounts = false },
            )
        }
        customizeTarget?.let { target ->
            AccountCardFaceDialog(
                target = target,
                preferences = preferences,
                onDismiss = { customizeTargetId = null },
            )
        }
    }
}

@Composable
private fun WalletDeckExpandAllButton(
    target: WalletDeckHitTarget,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius)
    Box(
        modifier =
            Modifier
                .heightIn(min = 44.dp)
                .clip(shape)
                .clickable(role = Role.Button, onClickLabel = "展开全部账户", onClick = onClick)
                .semantics { contentDescription = target.contentDescription }
                .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "展开全部",
            color = colors.accentText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

/** Concise wallet type label shown on every card header (`储蓄卡`/`信用卡`/`钱包`/`资产`/`负债`). */
internal fun walletCardTypeLabel(item: WalletCardAccount): String {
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
private fun WalletDeckMainCard(
    item: WalletCardAccount,
    masked: Boolean,
    ledgerId: String,
    ledgerGenerationKey: Int,
    storedEncoded: String?,
    headersExpanded: Boolean,
    onToggleHeaders: () -> Unit,
    onOpenFlow: () -> Unit,
    onCustomize: () -> Unit,
) {
    val face = resolveAccountCardFace(item.account.name, item.kind, storedEncoded)
    val scrim = remember(face) { walletCardScrim(face) }
    val cardCornerRadius = DarkLedgerTheme.style.cardCornerRadius
    val cardShape = RoundedCornerShape(cardCornerRadius)
    val ink = chooseCardInk(face.primaryArgb)
    val badgeInk = chooseCardBadgeInk(face)
    val typeLabel = walletCardTypeLabel(item)
    val bodyTarget = walletDeckMainBodyTarget(item, masked)
    val activeHeaderTarget = walletDeckActiveHeaderTarget(item, headersExpanded)
    val customizeTarget = walletDeckCustomizeTarget(item)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = LocalFeedbackPolicy.current.reducedMotionActive
    val elevationAnimationSpec: AnimationSpec<Dp> =
        if (reducedMotion) {
            snap()
        } else {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
        }
    val pressAnimationSpec: AnimationSpec<Float> =
        if (reducedMotion) {
            snap()
        } else {
            spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
        }
    val elevation by
        animateDpAsState(
            targetValue = if (pressed) 2.dp else 10.dp,
            animationSpec = elevationAnimationSpec,
            label = "wallet-card-elevation",
        )
    val pressScale by
        animateFloatAsState(
            targetValue = if (pressed) CARD_PRESS_SCALE else 1f,
            animationSpec = pressAnimationSpec,
            label = "wallet-card-press-scale",
        )
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(CARD_HEIGHT)
                .graphicsLayer {
                    shadowElevation = elevation.toPx()
                    shape = cardShape
                    clip = true
                    scaleX = pressScale
                    scaleY = pressScale
                }.clip(cardShape)
                .background(Color(face.primaryArgb)),
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawAccountCardBase(face)
            drawAccountCardTexture(face.texture, ink)
            drawRect(scrim)
            drawAccountCardRimHighlight(cornerRadius = cardCornerRadius)
        }
        ActiveCardContent(
            item = item,
            typeLabel = typeLabel,
            ink = ink,
            badgeInk = badgeInk,
            masked = masked,
            ledgerId = ledgerId,
            ledgerGenerationKey = ledgerGenerationKey,
            bodyTarget = bodyTarget,
            activeHeaderTarget = activeHeaderTarget,
            customizeTarget = customizeTarget,
            headersExpanded = headersExpanded,
            onOpenFlow = onOpenFlow,
            onToggleHeaders = onToggleHeaders,
            interactionSource = interactionSource,
            onCustomize = onCustomize,
        )
    }
}

@Composable
private fun WalletDeckInactiveHeader(
    item: WalletCardAccount,
    storedEncoded: String?,
    onSelect: (AccountId) -> Unit,
) {
    val face = resolveAccountCardFace(item.account.name, item.kind, storedEncoded)
    val scrim = remember(face) { walletCardScrim(face) }
    val cardCornerRadius = DarkLedgerTheme.style.cardCornerRadius
    val cardShape = RoundedCornerShape(cardCornerRadius)
    val ink = chooseCardInk(face.primaryArgb)
    val badgeInk = chooseCardBadgeInk(face)
    val typeLabel = walletCardTypeLabel(item)
    val target = walletDeckHeaderTarget(item)
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(CARD_HEADER_PEEK)
                .clip(cardShape)
                .background(Color(face.primaryArgb))
                .clickable(
                    role = Role.Button,
                    onClickLabel = "切换到最前",
                    onClick = { onSelect(item.account.accountId) },
                ).semantics { contentDescription = target.contentDescription },
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawAccountCardBase(face)
            drawAccountCardTexture(face.texture, ink)
            drawRect(scrim)
            drawAccountCardRimHighlight(cornerRadius = cardCornerRadius)
        }
        CardHeaderStrip(
            item = item,
            typeLabel = typeLabel,
            ink = ink,
            badgeInk = badgeInk,
        )
    }
}

@Composable
private fun WalletDeckAllAccountsDialog(
    layout: WalletDeckLayout,
    onSelect: (AccountId) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(DarkLedgerTheme.style.cardCornerRadius)
    val activeId = layout.main?.account?.accountId
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(colors.surface)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "全部账户",
                color = colors.ink,
                style = DarkLedgerTheme.textStyles.titleMedium,
            )
            Text(
                text = "共 ${layout.allAccounts.size} 个账户，点按切换到主卡",
                color = colors.muted,
                fontSize = 12.sp,
            )
            layout.allAccounts.forEach { item ->
                key(item.account.accountId) {
                    val active = item.account.accountId == activeId
                    val target = walletDeckAllAccountRowTarget(item, active)
                    val rowShape = RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius)
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clip(rowShape)
                                .background(if (active) colors.surface3 else colors.surface2)
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = if (active) "保留当前主卡" else "切换到最前",
                                    onClick = { onSelect(item.account.accountId) },
                                ).semantics { contentDescription = target.contentDescription }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.account.displayName,
                                color = colors.ink,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = walletCardTypeLabel(item),
                                color = colors.muted,
                                fontSize = 11.sp,
                                maxLines = 1,
                            )
                        }
                        if (active) {
                            Text(
                                text = "当前主卡",
                                color = colors.accentText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                Text(
                    text = "完成",
                    color = colors.accentText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius))
                            .clickable(role = Role.Button, onClick = onDismiss)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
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
    ledgerId: String,
    ledgerGenerationKey: Int,
    bodyTarget: WalletDeckHitTarget,
    activeHeaderTarget: WalletDeckHitTarget,
    customizeTarget: WalletDeckHitTarget,
    headersExpanded: Boolean,
    onOpenFlow: () -> Unit,
    onToggleHeaders: () -> Unit,
    interactionSource: MutableInteractionSource,
    onCustomize: () -> Unit,
) {
    val activeHeaderActionLabel = if (headersExpanded) "收起其他账户卡头" else "展开其他账户卡头"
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
            Row(
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(
                            role = Role.Button,
                            onClickLabel = activeHeaderActionLabel,
                            onClick = onToggleHeaders,
                        ).semantics { contentDescription = activeHeaderTarget.contentDescription },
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
                        .semantics { contentDescription = customizeTarget.contentDescription }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = LocalIndication.current,
                        role = Role.Button,
                        onClickLabel = "查看账户流水",
                        onClick = onOpenFlow,
                    ).semantics { contentDescription = bodyTarget.contentDescription }
                    .padding(bottom = 14.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            WalletBalanceRow(
                item = item,
                ink = ink,
                masked = masked,
                ledgerId = ledgerId,
                ledgerGenerationKey = ledgerGenerationKey,
            )
        }
    }
}

@Composable
private fun WalletBalanceRow(
    item: WalletCardAccount,
    ink: Color,
    masked: Boolean,
    ledgerId: String,
    ledgerGenerationKey: Int,
) {
    val previewText =
        if (masked) {
            QUIET_AMOUNT_MASK_PLACEHOLDER
        } else {
            splitQuietAmount(
                minorUnits = item.account.minorUnits,
                precision = item.account.currency.precision,
                currencyCode = item.account.currency.code,
            ).let { parts -> parts.sign + parts.symbol + parts.integerPart + parts.decimalPart }
        }
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val probeStyle =
        remember(density) {
            TextStyle(
                fontSize = WALLET_AMOUNT_BASE_FONT_SIZE_SP.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE,
            )
        }
    val actionStyle =
        remember(density) {
            TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    val actionWidth =
        remember(textMeasurer, density, actionStyle) {
            (textMeasurer.measure(AnnotatedString("查看流水 >"), style = actionStyle).size.width / density.density).dp
        }
    val baseAmountWidth =
        remember(previewText, textMeasurer, density, probeStyle) {
            (textMeasurer.measure(AnnotatedString(previewText), style = probeStyle).size.width / density.density).dp
        }
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val spacing = 8.dp
        val inlineAvailable = (maxWidth - actionWidth - spacing).coerceAtLeast(0.dp)
        val inlineFontSize = walletFittedFontSize(baseAmountWidth, inlineAvailable)
        if (inlineAvailable > 0.dp && inlineFontSize >= WALLET_INLINE_MIN_FONT_SIZE_SP) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(modifier = Modifier.weight(1f)) {
                    WalletBalanceLabel(ink = ink)
                    WalletAmount(
                        item = item,
                        ink = ink,
                        masked = masked,
                        ledgerId = ledgerId,
                        ledgerGenerationKey = ledgerGenerationKey,
                        fontSizeSp = inlineFontSize,
                    )
                }
                Text(
                    text = "查看流水 >",
                    color = ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.padding(bottom = 4.dp, start = spacing),
                )
            }
        } else {
            val stackedFontSize = walletFittedFontSize(baseAmountWidth, maxWidth)
            Column(modifier = Modifier.fillMaxWidth()) {
                WalletBalanceLabel(ink = ink)
                WalletAmount(
                    item = item,
                    ink = ink,
                    masked = masked,
                    ledgerId = ledgerId,
                    ledgerGenerationKey = ledgerGenerationKey,
                    fontSizeSp = stackedFontSize,
                )
                Text(
                    text = "查看流水 >",
                    color = ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.align(Alignment.End).padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun WalletBalanceLabel(ink: Color) {
    Text(
        text = "余额",
        color = ink,
        fontSize = 12.sp,
        maxLines = 1,
    )
}

@Composable
private fun WalletAmount(
    item: WalletCardAccount,
    ink: Color,
    masked: Boolean,
    ledgerId: String,
    ledgerGenerationKey: Int,
    fontSizeSp: Float,
) {
    QuietAmountText(
        minorUnits = item.account.minorUnits,
        precision = item.account.currency.precision,
        currencyCode = item.account.currency.code,
        masked = masked,
        animate = true,
        ledgerId = ledgerId,
        objectKey = item.account.accountId.value,
        ledgerGenerationKey = ledgerGenerationKey,
        integerFontSize = fontSizeSp.sp,
        decimalFontSize = (fontSizeSp * WALLET_AMOUNT_DECIMAL_SCALE).sp,
        color = ink,
        fontWeight = FontWeight.SemiBold,
    )
}

private fun walletFittedFontSize(
    baseWidth: Dp,
    availableWidth: Dp,
): Float {
    if (availableWidth <= 0.dp || baseWidth <= 0.dp) return WALLET_AMOUNT_MIN_FONT_SIZE_SP
    if (baseWidth <= availableWidth) return WALLET_AMOUNT_BASE_FONT_SIZE_SP
    return (WALLET_AMOUNT_BASE_FONT_SIZE_SP * (availableWidth.value / baseWidth.value))
        .coerceAtLeast(WALLET_AMOUNT_MIN_FONT_SIZE_SP)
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
