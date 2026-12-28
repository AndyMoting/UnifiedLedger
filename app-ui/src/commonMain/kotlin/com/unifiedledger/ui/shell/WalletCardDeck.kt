package com.unifiedledger.ui.shell

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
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
import com.unifiedledger.ui.rememberPlatformSoundFeedback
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
private const val CARD_HOVER_SCALE: Float = 1.035f
private const val CARD_HOVER_LIFT_DP: Float = 6f
private const val CARD_HEADER_HOVER_SCALE: Float = 1.02f
private const val CARD_HEADER_HOVER_LIFT_DP: Float = 4f
private const val WALLET_AMOUNT_BASE_FONT_SIZE_SP: Float = 28f
private const val WALLET_AMOUNT_MIN_FONT_SIZE_SP: Float = 8f
private const val WALLET_INLINE_MIN_FONT_SIZE_SP: Float = 15f
private const val WALLET_AMOUNT_DECIMAL_SCALE: Float = 0.68f

private data class WalletDeckPointerKey(
    val ledgerId: String,
    val ledgerGenerationKey: Int,
    val activeAccountId: AccountId,
)

/**
 * Live deck-space geometry of the rendered peel handle. Pointer-down arbitration maps the handle's
 * current layout coordinates into the deck's coordinate space (including graphicsLayer translation,
 * scale and hover lift) and returns no reserved region while the handle is not rendered.
 */
private class WalletDeckHandleArbitration {
    var deckCoordinates: LayoutCoordinates? = null
    var handleCoordinates: LayoutCoordinates? = null

    fun reservedRegions(): List<WalletDeckReservedRegion> {
        val deck = deckCoordinates ?: return emptyList()
        val handle = handleCoordinates ?: return emptyList()
        if (!deck.isAttached || !handle.isAttached) return emptyList()
        val width = handle.size.width.toFloat()
        val height = handle.size.height.toFloat()
        if (width <= 0f || height <= 0f) return emptyList()
        val topLeft = runCatching { deck.localPositionOf(handle, Offset.Zero) }.getOrNull() ?: return emptyList()
        val bottomRight = runCatching { deck.localPositionOf(handle, Offset(width, height)) }.getOrNull() ?: return emptyList()
        val left = minOf(topLeft.x, bottomRight.x)
        val top = minOf(topLeft.y, bottomRight.y)
        val right = maxOf(topLeft.x, bottomRight.x)
        val bottom = maxOf(topLeft.y, bottomRight.y)
        if (!left.isFinite() || !top.isFinite() || !right.isFinite() || !bottom.isFinite()) return emptyList()
        if (right <= left || bottom <= top) return emptyList()
        return listOf(
            WalletDeckReservedRegion(
                owner = WALLET_DECK_PEEL_FILM_HANDLE_OWNER,
                left = left,
                top = top,
                right = right,
                bottom = bottom,
            ),
        )
    }
}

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
    peel: CardPeelController,
    modifier: Modifier = Modifier,
    availableHeightDp: Int? = null,
    ledgerId: String = "",
    ledgerGenerationKey: Int = 0,
) {
    if (accounts.isEmpty()) return
    val preferences = LocalAppearancePreferences.current
    val masked = LocalAmountMask.current
    val policy = LocalFeedbackPolicy.current
    val reducedMotion = policy.reducedMotionActive
    val density = LocalDensity.current
    val hapticFeedback = LocalHapticFeedback.current
    val playSound = rememberPlatformSoundFeedback()
    peel.travelPx = with(density) { CARD_PEEL_TRAVEL_DISTANCE_DP.dp.toPx() }
    peel.touchSlopPx = with(density) { WALLET_DECK_GESTURE_TOUCH_SLOP.dp.toPx() }
    val handleArbitration = remember { WalletDeckHandleArbitration() }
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
    val deckPointerKey =
        WalletDeckPointerKey(
            ledgerId = ledgerId,
            ledgerGenerationKey = ledgerGenerationKey,
            activeAccountId = mainId,
        )
    val cycleIds = layout.cycleAccountIds
    val customizeTarget = accounts.firstOrNull { it.account.accountId == customizeTargetId }
    val tiltProvider = LocalCardTiltProvider.current
    val imageStore = LocalAccountCardImageStore.current
    val sensorTilt = remember { mutableStateOf(CardTilt.Neutral) }
    val tiltSampler = remember(tiltProvider) { CardTiltSampler(tiltProvider) { next -> sensorTilt.value = next } }
    val hostModality = LocalCardTiltModality.current
    val modality =
        hostModality.or(
            CardTiltModality(
                customizationOpen = customizeTarget != null,
                allAccountsOpen = showAllAccounts,
            ),
        )
    var primaryCardVisible by remember { mutableStateOf(false) }
    val foreground = tiltProvider.foreground
    DisposableEffect(tiltProvider) {
        tiltSampler.attach()
        onDispose { tiltSampler.close() }
    }
    DisposableEffect(tiltSampler, primaryCardVisible, modality.anyOpen, reducedMotion, foreground) {
        tiltSampler.updateConditions(
            cardTiltConditions(
                visible = primaryCardVisible,
                modality = modality,
                foreground = foreground,
                reducedMotion = reducedMotion,
            ),
        )
        onDispose {}
    }
    DisposableEffect(peel) {
        onDispose { peel.abort() }
    }
    val focusRequester = remember { FocusRequester() }
    val feedbackGate = remember(policy, deckPointerKey) { WalletDeckSelectionFeedback(policy) }
    var gestureState by remember(deckPointerKey) { mutableStateOf(WalletDeckGestureState()) }
    val dragMotion = remember(deckPointerKey) { WalletDeckDragMotion() }
    var deckWidthPx by remember { mutableFloatStateOf(0f) }
    val rotateBase = remember(deckPointerKey) { mutableFloatStateOf(0f) }
    val rotateOrigin = remember(deckPointerKey) { mutableFloatStateOf(0f) }
    val gestureContext =
        walletDeckGestureContext(
            layout = layout,
            activeAccountId = mainId,
            pxPerDp = density.density,
            deckWidth = deckWidthPx.takeIf { it > 0f } ?: Float.POSITIVE_INFINITY,
            reservedRegions = emptyList(),
        )
    val emitConfirmation: () -> Boolean = {
        feedbackGate.confirm(
            onHaptic = { hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress) },
            onSound = playSound,
        )
    }
    val confirmSelection: (AccountId, WalletDeckGestureSource) -> Unit = { accountId, _ ->
        feedbackGate.beginGesture()
        emitConfirmation()
        feedbackGate.endGesture()
        onSelectAccount(accountId)
    }
    val onGestureEvent: (WalletDeckGestureEvent, WalletDeckGestureContext) -> WalletDeckGestureTransition =
        { event, context ->
            val effectiveContext =
                if (event is WalletDeckGestureEvent.PointerDown) {
                    // Arbitrate against the rendered handle bounds, never a static rectangle or an
                    // absent handle region.
                    context.copy(reservedRegions = handleArbitration.reservedRegions())
                } else {
                    context
                }
            val previous = gestureState
            val transition = walletDeckGestureReduce(previous, event, effectiveContext)
            gestureState = transition.state
            when (event) {
                is WalletDeckGestureEvent.PointerDown -> {
                    if (transition.ownsPointer) {
                        feedbackGate.beginGesture()
                    } else if (previous.isActive) {
                        feedbackGate.cancelGesture()
                    }
                }
                is WalletDeckGestureEvent.PointerMove -> {
                    when {
                        transition.state.mode == WalletDeckGestureMode.ROTATE -> {
                            if (!dragMotion.isDragging) {
                                rotateBase.floatValue = dragMotion.beginDrag()
                                rotateOrigin.floatValue = transition.state.offsetX
                            }
                            dragMotion.dragTo(
                                rotateBase.floatValue + (transition.state.offsetX - rotateOrigin.floatValue),
                            )
                        }
                        previous.isActive && transition.state.mode == WalletDeckGestureMode.IDLE -> {
                            if (dragMotion.isDragging || dragMotion.isAnimating) {
                                dragMotion.release(target = 0f, reducedMotion = reducedMotion)
                            }
                            feedbackGate.cancelGesture()
                        }
                    }
                }
                is WalletDeckGestureEvent.PointerUp -> {
                    if (previous.mode == WalletDeckGestureMode.ROTATE) {
                        dragMotion.release(target = 0f, reducedMotion = reducedMotion)
                    }
                }
                is WalletDeckGestureEvent.PointerCancel,
                is WalletDeckGestureEvent.SecondPointerDown,
                -> {
                    if (dragMotion.isDragging || dragMotion.isAnimating) {
                        dragMotion.release(target = 0f, reducedMotion = reducedMotion)
                    }
                    feedbackGate.cancelGesture()
                }
                is WalletDeckGestureEvent.LongPress -> {
                    if (transition.state.mode == WalletDeckGestureMode.IDLE) {
                        feedbackGate.cancelGesture()
                    }
                }
            }
            transition.effects.forEach { effect ->
                when (effect) {
                    is WalletDeckGestureEffect.ConfirmSelection -> {
                        emitConfirmation()
                        onSelectAccount(effect.accountId)
                    }
                    WalletDeckGestureEffect.RequestExpandAll -> {
                        showAllAccounts = true
                        feedbackGate.cancelGesture()
                    }
                }
            }
            if (event is WalletDeckGestureEvent.PointerUp) feedbackGate.endGesture()
            transition
        }
    LaunchedEffect(dragMotion, dragMotion.isAnimating) {
        if (!dragMotion.isAnimating) return@LaunchedEffect
        var lastNanos = 0L
        while (dragMotion.isAnimating) {
            withFrameNanos { now ->
                if (lastNanos != 0L) {
                    dragMotion.advance((now - lastNanos) / 1_000_000_000.0)
                }
                lastNanos = now
            }
        }
    }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) {
                        val direction =
                            when (event.key) {
                                Key.DirectionLeft -> WalletDeckCycleDirection.PREVIOUS
                                Key.DirectionRight -> WalletDeckCycleDirection.NEXT
                                else -> null
                            }
                        if (direction == null) {
                            false
                        } else {
                            walletDeckKeyboardSelection(cycleIds, mainId, direction)?.let { target ->
                                confirmSelection(target, WalletDeckGestureSource.KEYBOARD)
                            }
                            true
                        }
                    } else {
                        false
                    }
                }.semantics {
                    contentDescription =
                        "卡片堆叠，共 ${accounts.size} 个账户，当前 ${main.account.name}，显示 ${layout.visibleCards.size} 张"
                    customActions =
                        listOf(
                            CustomAccessibilityAction("上一张卡") {
                                walletDeckAccessibilitySelection(
                                    cycleIds,
                                    mainId,
                                    WalletDeckCycleDirection.PREVIOUS,
                                )?.let { target ->
                                    confirmSelection(target, WalletDeckGestureSource.ACCESSIBILITY)
                                }
                                true
                            },
                            CustomAccessibilityAction("下一张卡") {
                                walletDeckAccessibilitySelection(
                                    cycleIds,
                                    mainId,
                                    WalletDeckCycleDirection.NEXT,
                                )?.let { target ->
                                    confirmSelection(target, WalletDeckGestureSource.ACCESSIBILITY)
                                }
                                true
                            },
                            CustomAccessibilityAction("展开全部账户") {
                                showAllAccounts = true
                                true
                            },
                        )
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
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .onSizeChanged { deckWidthPx = it.width.toFloat() }
                    .onGloballyPositioned { handleArbitration.deckCoordinates = it }
                    .then(
                        rememberWalletDeckGestureModifier(
                            context = gestureContext,
                            resetKey = deckPointerKey,
                            onGestureEvent = onGestureEvent,
                        ),
                    ),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .graphicsLayer { translationX = dragMotion.offset },
            ) {
                WalletDeckMainCard(
                    item = main,
                    masked = masked,
                    peel = peel,
                    ledgerId = ledgerId,
                    ledgerGenerationKey = ledgerGenerationKey,
                    scopedStoredEncoded = if (ledgerId.isNotBlank()) preferences.accountCardFace(ledgerId, mainId.value) else null,
                    legacyStoredEncoded = preferences.accountCardFace(mainId.value),
                    headersExpanded = headersExpanded,
                    pressedByGesture =
                        gestureState.mode == WalletDeckGestureMode.PRESS && gestureState.startAccountId == mainId,
                    hovered = gestureState.hoverAccountId == mainId,
                    sensorTilt = { sensorTilt.value },
                    imageStore = imageStore,
                    onHandleCoordinatesChanged = { coordinates -> handleArbitration.handleCoordinates = coordinates },
                    onVisibilityChanged = { visible -> primaryCardVisible = visible },
                    onToggleHeaders = { headersExpanded = !headersExpanded },
                    onOpenFlow = { onOpenAccountFlow(mainId) },
                    onCustomize = { customizeTargetId = mainId },
                )
                layout.headers.forEach { slot ->
                    key(slot.item.account.accountId) {
                        WalletDeckInactiveHeader(
                            item = slot.item,
                            scopedStoredEncoded =
                                if (ledgerId.isNotBlank()) {
                                    preferences.accountCardFace(ledgerId, slot.item.account.accountId.value)
                                } else {
                                    null
                                },
                            legacyStoredEncoded = preferences.accountCardFace(slot.item.account.accountId.value),
                            imageStore = imageStore,
                            pressedByGesture =
                                gestureState.mode == WalletDeckGestureMode.PRESS &&
                                    gestureState.startAccountId == slot.item.account.accountId,
                            hovered = gestureState.hoverAccountId == slot.item.account.accountId,
                            onSelect = { accountId -> confirmSelection(accountId, WalletDeckGestureSource.TAP) },
                        )
                    }
                }
            }
        }
        if (showAllAccounts) {
            WalletDeckAllAccountsDialog(
                layout = layout,
                onSelect = { accountId ->
                    confirmSelection(accountId, WalletDeckGestureSource.TAP)
                    showAllAccounts = false
                },
                onDismiss = { showAllAccounts = false },
            )
        }
        customizeTarget?.let { target ->
            AccountCardFaceDialog(
                target = target,
                preferences = preferences,
                ledgerId = ledgerId,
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
    peel: CardPeelController,
    ledgerId: String,
    ledgerGenerationKey: Int,
    scopedStoredEncoded: String?,
    legacyStoredEncoded: String?,
    headersExpanded: Boolean,
    pressedByGesture: Boolean,
    hovered: Boolean,
    sensorTilt: () -> CardTilt,
    imageStore: AccountCardImageStore,
    onHandleCoordinatesChanged: (LayoutCoordinates?) -> Unit = {},
    onVisibilityChanged: (Boolean) -> Unit = {},
    onToggleHeaders: () -> Unit,
    onOpenFlow: () -> Unit,
    onCustomize: () -> Unit,
) {
    val windowInfo = LocalWindowInfo.current
    val face =
        resolveAccountCardFaceForScope(
            accountName = item.account.name,
            accountKind = item.kind,
            scopedEncoded = scopedStoredEncoded,
            legacyEncoded = legacyStoredEncoded,
        ).face
    val image = rememberCardFaceImage(face, imageStore)
    val imageActive = image != null && face.imageAssetId != null
    val cardCornerRadius = DarkLedgerTheme.style.cardCornerRadius
    val cardShape = RoundedCornerShape(cardCornerRadius)
    val ink = cardFaceInk(face, imageActive)
    val badgeInk = chooseCardBadgeInk(face)
    val badgeGlyph = accountCardBadgeGlyph(face, item.account.name)
    val typeLabel = walletCardTypeLabel(item)
    val peelView = cardPeelPresentation(peel.state, globalMasked = masked)
    val bodyTarget = walletDeckMainBodyTarget(item, privacyHidden = peelView.amountsHidden)
    val activeHeaderTarget = walletDeckActiveHeaderTarget(item, headersExpanded)
    val customizeTarget = walletDeckCustomizeTarget(item)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = LocalFeedbackPolicy.current.reducedMotionActive
    val pointerTilt = remember { mutableStateOf(CardTilt.Neutral) }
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
    val hoverAnimationSpec: AnimationSpec<Float> =
        if (reducedMotion) {
            snap()
        } else {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
        }
    val effectivePressed = pressed || pressedByGesture
    val elevation =
        animateDpAsState(
            targetValue =
                if (effectivePressed) {
                    2.dp
                } else if (hovered) {
                    16.dp
                } else {
                    10.dp
                },
            animationSpec = elevationAnimationSpec,
            label = "wallet-card-elevation",
        )
    val pressScale =
        animateFloatAsState(
            targetValue = if (effectivePressed) CARD_PRESS_SCALE else 1f,
            animationSpec = pressAnimationSpec,
            label = "wallet-card-press-scale",
        )
    val hoverLift =
        animateFloatAsState(
            targetValue = if (hovered) 1f else 0f,
            animationSpec = hoverAnimationSpec,
            label = "wallet-card-hover-lift",
        )
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(CARD_HEIGHT)
                .onGloballyPositioned { coordinates ->
                    val viewport = windowInfo.containerSize
                    onVisibilityChanged(
                        cardBoundsVisibleInViewport(
                            bounds = coordinates.boundsInWindow(),
                            viewportWidthPx = viewport.width,
                            viewportHeightPx = viewport.height,
                        ),
                    )
                }.graphicsLayer {
                    val lift = hoverLift.value
                    val scale = pressScale.value * (1f + (CARD_HOVER_SCALE - 1f) * lift)
                    shadowElevation = elevation.value.toPx()
                    shape = cardShape
                    clip = true
                    scaleX = scale
                    scaleY = scale
                    translationY = -CARD_HOVER_LIFT_DP.dp.toPx() * lift
                }.clip(cardShape)
                .cardFacePointerTilt(enabled = !reducedMotion) { next -> pointerTilt.value = next }
                .background(Color(face.primaryArgb)),
    ) {
        AccountCardBackdrop(
            face = face,
            image = image,
            tilt = { effectiveCardTilt(sensorTilt(), pointerTilt.value, reducedMotion) },
            modifier = Modifier.matchParentSize(),
            cornerRadius = cardCornerRadius,
        )
        ActiveCardContent(
            item = item,
            typeLabel = typeLabel,
            ink = ink,
            badgeInk = badgeInk,
            badgeGlyph = badgeGlyph,
            peelView = peelView,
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
            persistenceMessage = peel.persistenceMessage,
            onRetryPersistence = { peel.retryPersistence() },
        )
        if (!peelView.globallyMasked) {
            if (peelView.showFilm) {
                CardPeelFilmLayer(view = peelView, modifier = Modifier.matchParentSize())
            }
            CardPeelHandle(
                controller = peel,
                view = peelView,
                modifier = Modifier.align(Alignment.BottomEnd),
                onCoordinatesChanged = onHandleCoordinatesChanged,
            )
        }
    }
}

@Composable
private fun WalletDeckInactiveHeader(
    item: WalletCardAccount,
    scopedStoredEncoded: String?,
    legacyStoredEncoded: String?,
    imageStore: AccountCardImageStore,
    pressedByGesture: Boolean,
    hovered: Boolean,
    onSelect: (AccountId) -> Unit,
) {
    val face =
        resolveAccountCardFaceForScope(
            accountName = item.account.name,
            accountKind = item.kind,
            scopedEncoded = scopedStoredEncoded,
            legacyEncoded = legacyStoredEncoded,
        ).face
    val image = rememberCardFaceImage(face, imageStore)
    val imageActive = image != null && face.imageAssetId != null
    val cardCornerRadius = DarkLedgerTheme.style.cardCornerRadius
    val cardShape = RoundedCornerShape(cardCornerRadius)
    val ink = cardFaceInk(face, imageActive)
    val badgeInk = chooseCardBadgeInk(face)
    val badgeGlyph = accountCardBadgeGlyph(face, item.account.name)
    val typeLabel = walletCardTypeLabel(item)
    val target = walletDeckHeaderTarget(item)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val reducedMotion = LocalFeedbackPolicy.current.reducedMotionActive
    val animationSpec: AnimationSpec<Float> =
        if (reducedMotion) {
            snap()
        } else {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
        }
    val pressScale =
        animateFloatAsState(
            targetValue = if (pressed || pressedByGesture) CARD_PRESS_SCALE else 1f,
            animationSpec = animationSpec,
            label = "wallet-header-press-scale",
        )
    val hoverLift =
        animateFloatAsState(
            targetValue = if (hovered) 1f else 0f,
            animationSpec = animationSpec,
            label = "wallet-header-hover-lift",
        )
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(CARD_HEADER_PEEK)
                .graphicsLayer {
                    val lift = hoverLift.value
                    val scale = pressScale.value * (1f + (CARD_HEADER_HOVER_SCALE - 1f) * lift)
                    scaleX = scale
                    scaleY = scale
                    translationY = -CARD_HEADER_HOVER_LIFT_DP.dp.toPx() * lift
                    shadowElevation = CARD_HEADER_HOVER_LIFT_DP.dp.toPx() * lift
                    shape = cardShape
                    clip = true
                }.clip(cardShape)
                .background(Color(face.primaryArgb))
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClickLabel = "切换到最前",
                    onClick = { onSelect(item.account.accountId) },
                ).semantics { contentDescription = target.contentDescription },
    ) {
        AccountCardBackdrop(
            face = face,
            image = image,
            tilt = { CardTilt.Neutral },
            modifier = Modifier.matchParentSize(),
            cornerRadius = cardCornerRadius,
        )
        CardHeaderStrip(
            item = item,
            typeLabel = typeLabel,
            ink = ink,
            badgeInk = badgeInk,
            badgeGlyph = badgeGlyph,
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
    badgeGlyph: String,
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
            monogram = badgeGlyph,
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
    badgeGlyph: String,
    peelView: CardPeelPresentation,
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
    persistenceMessage: String?,
    onRetryPersistence: () -> Unit,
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
                    monogram = badgeGlyph,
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
        if (persistenceMessage != null) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = persistenceMessage,
                    color = ink,
                    fontSize = 10.sp,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = CARD_PEEL_PERSIST_RETRY_LABEL,
                    color = ink,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    modifier =
                        Modifier
                            .clip(RoundedCornerShape(DarkLedgerTheme.style.controlCornerRadius))
                            .background(if (ink == Color.White) Color.Black.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.4f))
                            .clickable(
                                role = Role.Button,
                                onClickLabel = CARD_PEEL_PERSIST_RETRY_LABEL,
                                onClick = onRetryPersistence,
                            ).semantics { contentDescription = CARD_PEEL_PERSIST_RETRY_LABEL }
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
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
                    .then(if (peelView.globallyMasked) Modifier else Modifier.peelRevealClip(peelView.edgeFraction))
                    .padding(bottom = 14.dp),
            verticalArrangement = Arrangement.Bottom,
        ) {
            WalletBalanceRow(
                item = item,
                ink = ink,
                peelView = peelView,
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
    peelView: CardPeelPresentation,
    ledgerId: String,
    ledgerGenerationKey: Int,
) {
    // Mask first: masked or fully covered balances never format or measure the real amount.
    val previewText =
        if (!peelView.showsBalanceText) {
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
    // The peel handle owns the card's bottom-right corner: keep the balance row clear of that
    // column so the reveal action and amount are never hidden under the handle.
    BoxWithConstraints(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(end = WALLET_DECK_PEEL_FILM_HANDLE_DP.dp),
    ) {
        val spacing = 8.dp
        val inlineAvailable = (maxWidth - actionWidth - spacing).coerceAtLeast(0.dp)
        val inlineFontSize = walletFittedFontSize(baseAmountWidth, inlineAvailable)
        if (inlineAvailable > 0.dp && inlineFontSize >= WALLET_INLINE_MIN_FONT_SIZE_SP) {
            Row(verticalAlignment = Alignment.Bottom) {
                Column(modifier = Modifier.weight(1f)) {
                    WalletBalanceLabel(ink = ink, maskedNotice = peelView.maskedNotice)
                    WalletAmount(
                        item = item,
                        ink = ink,
                        peelView = peelView,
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
                WalletBalanceLabel(ink = ink, maskedNotice = peelView.maskedNotice)
                WalletAmount(
                    item = item,
                    ink = ink,
                    peelView = peelView,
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
private fun WalletBalanceLabel(
    ink: Color,
    maskedNotice: String? = null,
) {
    Text(
        text = maskedNotice ?: "余额",
        color = ink,
        fontSize = 12.sp,
        maxLines = 1,
    )
}

@Composable
private fun WalletAmount(
    item: WalletCardAccount,
    ink: Color,
    peelView: CardPeelPresentation,
    ledgerId: String,
    ledgerGenerationKey: Int,
    fontSizeSp: Float,
) {
    val concealed = !peelView.showsBalanceText
    val amountModifier = Modifier.clearAndSetSemantics {}
    QuietAmountText(
        minorUnits = item.account.minorUnits,
        modifier = amountModifier,
        precision = item.account.currency.precision,
        currencyCode = item.account.currency.code,
        masked = concealed,
        animate = !peelView.globallyMasked,
        ledgerId = ledgerId,
        objectKey = item.account.accountId.value,
        ledgerGenerationKey = ledgerGenerationKey,
        integerFontSize = fontSizeSp.sp,
        decimalFontSize = (fontSizeSp * WALLET_AMOUNT_DECIMAL_SCALE).sp,
        color = ink,
        fontWeight = FontWeight.SemiBold,
    )
}

/** Clips a balance surface to the revealed region right of [edgeFraction] without touching layout. */
private fun Modifier.peelRevealClip(edgeFraction: Float): Modifier =
    drawWithContent {
        val fraction = edgeFraction.coerceIn(0f, 1f)
        val left = size.width * fraction
        when {
            left <= 0f -> drawContent()
            left >= size.width -> Unit
            else ->
                clipRect(left = left, top = 0f, right = size.width, bottom = size.height) {
                    this@drawWithContent.drawContent()
                }
        }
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

/**
 * Protective scrim for the gradient-aware ink of [face]. Both endpoints and the midpoint are
 * checked after the worst-case highlight (texture, material and sheen) so the chosen ink keeps
 * WCAG AA contrast across the whole gradient. White ink gets a dark scrim; deep ink gets a light
 * scrim only when a dark endpoint would otherwise drop below AA.
 */
internal fun walletCardScrim(face: AccountCardFace): Color {
    val ink = cardFaceInk(face, hasVisibleImage = false)
    val highlightAlpha = maxOf(SCRIM_HIGHLIGHT_ALPHA_TEXTURED, maxCardSurfaceHighlightAlpha(face.material))
    val litSamples =
        cardFaceGradientSamples(face.primaryArgb, face.secondaryArgb).map { sample ->
            highlightedCardArgb(sample, highlightAlpha)
        }
    val inkArgb = if (ink == Color.White) WHITE_ARGB else DEEP_INK_ARGB
    val scrimOverlayArgb = if (ink == Color.White) 0xFF000000L else WHITE_ARGB
    for (step in 0..20) {
        val alpha = step * 0.05f
        val protectedAll =
            litSamples.all { lit ->
                cardFaceContrastRatio(
                    inkArgb,
                    blendCardArgb(lit, scrimOverlayArgb, alpha),
                ) >= CARD_TEXT_MIN_CONTRAST
            }
        if (protectedAll) {
            if (step == 0) return Color.Transparent
            return Color(scrimOverlayArgb).copy(alpha = alpha)
        }
    }
    return Color(scrimOverlayArgb)
}
