package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.LocalFeedbackPolicy
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.rememberPlatformSoundFeedback
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListRow

private val ASSET_LIST_TOP_PADDING = 16.dp
private val ASSET_LIST_SPACING = 12.dp

/** The single authoritative header title for the Assets tab (large header and compact chrome). */
internal const val QUIET_ASSETS_HEADER_TITLE: String = "钱包"

private fun assetCurrencyBlockKey(block: DarkAssetCurrencyBlock): String = "${block.currency.code}-${block.currency.precision}"

@Composable
fun DarkAssetsTabScreen(
    readGateway: DarkLedgerReadGateway?,
    dataVersion: Int,
    modifier: Modifier = Modifier,
    onDataChanged: () -> Unit = {},
    onSelectAccount: (DarkAssetAccountItem) -> Unit = {},
    onOpenTransaction: (TransactionId) -> Unit = {},
    ledgerId: String = "",
    ledgerGenerationKey: Int = 0,
    catalogGateway: DarkCatalogGateway? = null,
    onCatalogChanged: () -> Unit = {},
    lendingAvailable: Boolean = false,
    onOpenLendingPositions: (() -> Unit)? = null,
    createExpandedOverride: Boolean? = null,
    onCreateExpandedOverrideChange: ((Boolean) -> Unit)? = null,
    onCreateAvailableChange: ((Boolean) -> Unit)? = null,
    onHeaderStateChange: ((title: String, progress: Float) -> Unit)? = null,
) {
    val colors = DarkLedgerTheme.colors
    val preset = LocalUiStylePreset.current
    val ledgerScope =
        WalletDeckScope(
            ledgerId = readGateway?.ledgerId,
            recoveryGeneration = ledgerGenerationKey,
        )
    val effectiveLedgerId = ledgerId.ifBlank { ledgerScope.ledgerId?.value.orEmpty() }
    var loadedSnapshot by remember { mutableStateOf<DarkAssetsSnapshot?>(null) }
    var deckState by
        rememberSaveable(
            ledgerScope.ledgerId?.value,
            ledgerScope.recoveryGeneration,
            stateSaver = walletDeckStateSaver(ledgerScope),
        ) {
            mutableStateOf(WalletDeckState(scope = ledgerScope))
        }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableStateOf(0) }
    var localCreateExpanded by remember { mutableStateOf(false) }
    val createExpanded = createExpandedOverride ?: localCreateExpanded
    val setCreateExpanded: (Boolean) -> Unit = { next ->
        if (onCreateExpandedOverrideChange != null) {
            onCreateExpandedOverrideChange(next)
        } else {
            localCreateExpanded = next
        }
    }
    var createName by remember { mutableStateOf("") }
    var createKind by remember { mutableStateOf(AccountKind.ASSET) }
    var creating by remember { mutableStateOf(false) }
    var createMessage by remember { mutableStateOf<String?>(null) }
    val currentSnapshot = loadedSnapshot?.takeIf { darkAssetsSnapshotIsCurrent(it, ledgerScope, dataVersion) }
    val canCreate = loadError == null && currentSnapshot != null
    LaunchedEffect(loadError, currentSnapshot, onHeaderStateChange) {
        if (onHeaderStateChange != null && (loadError != null || currentSnapshot == null)) {
            onHeaderStateChange(QUIET_ASSETS_HEADER_TITLE, 0f)
        }
    }
    val latestOnCreateAvailableChange = rememberUpdatedState(onCreateAvailableChange)
    val latestSetCreateExpanded = rememberUpdatedState(setCreateExpanded)
    LaunchedEffect(canCreate) {
        latestOnCreateAvailableChange.value?.invoke(canCreate)
    }
    LaunchedEffect(canCreate, createExpanded) {
        if (!canCreate && createExpanded) {
            latestSetCreateExpanded.value(false)
        }
    }
    LaunchedEffect(createExpanded) {
        if (createExpanded) {
            createMessage = null
        }
    }
    val scope = rememberCoroutineScope()
    val walletAccounts = currentSnapshot?.let { darkWalletCardAccounts(it.data) }.orEmpty()
    val reconciledDeckState =
        walletDeckReconcileAssetsSnapshot(
            state = deckState,
            scope = ledgerScope,
            dataVersion = dataVersion,
            snapshot = loadedSnapshot,
        )
    LaunchedEffect(reconciledDeckState) {
        val latest =
            walletDeckReconcileAssetsSnapshot(
                state = deckState,
                scope = ledgerScope,
                dataVersion = dataVersion,
                snapshot = loadedSnapshot,
            )
        if (latest != deckState) deckState = latest
    }
    val activeAccountId = reconciledDeckState.activeAccountId
    val activeWalletAccount = walletAccounts.firstOrNull { it.account.accountId == activeAccountId }
    val amountMasked = LocalAmountMask.current
    val appearancePreferences = LocalAppearancePreferences.current
    val feedbackPolicy = LocalFeedbackPolicy.current
    val hapticFeedback = LocalHapticFeedback.current
    val playSound = rememberPlatformSoundFeedback()
    val peel =
        remember(appearancePreferences, effectiveLedgerId, activeAccountId, ledgerGenerationKey) {
            CardPeelController(
                preferences = appearancePreferences,
                ledgerId = effectiveLedgerId,
                accountId = activeAccountId,
                globalMasked = amountMasked,
                reducedMotion = feedbackPolicy.reducedMotionActive,
                feedbackPolicy = feedbackPolicy,
                onHaptic = { hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress) },
                onSound = playSound,
            )
        }
    peel.updateEnvironment(
        globalMasked = amountMasked,
        reducedMotion = feedbackPolicy.reducedMotionActive,
    )
    peel.updateFeedback(
        policy = feedbackPolicy,
        onHaptic = { hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress) },
        onSound = playSound,
    )
    CardPeelHostLifecycle(peel)
    LaunchedEffect(peel, amountMasked, feedbackPolicy.reducedMotionActive) {
        peel.refreshEnvironment()
    }
    CardPeelSettlingDriver(peel)
    val recentController = remember(readGateway) { DarkAssetRecentActivityController(readGateway) }
    LaunchedEffect(readGateway, ledgerScope, activeAccountId, dataVersion, currentSnapshot) {
        val accountId = activeAccountId ?: return@LaunchedEffect
        if (activeWalletAccount == null) return@LaunchedEffect
        recentController.load(
            ledgerId = ledgerScope.ledgerId,
            accountId = accountId,
            recoveryGeneration = ledgerScope.recoveryGeneration,
            dataVersion = dataVersion,
        )
    }
    val recentState =
        darkRecentActivityVisibleState(
            state = recentController.state,
            key = recentController.key,
            ledgerId = ledgerScope.ledgerId,
            accountId = activeAccountId,
            recoveryGeneration = ledgerScope.recoveryGeneration,
            dataVersion = dataVersion,
        )
    val retryRecent: () -> Unit = {
        val accountId = activeAccountId
        if (accountId != null) {
            scope.launch {
                recentController.load(
                    ledgerId = ledgerScope.ledgerId,
                    accountId = accountId,
                    recoveryGeneration = ledgerScope.recoveryGeneration,
                    dataVersion = dataVersion,
                )
            }
        }
    }
    val latestOnCatalogChanged = rememberUpdatedState(onCatalogChanged)
    val manageController =
        remember(catalogGateway) {
            DarkAssetAccountManageController(
                gateway = catalogGateway,
                onCatalogChanged = {
                    latestOnCatalogChanged.value()
                    reloadNonce += 1
                },
            )
        }

    LaunchedEffect(readGateway, ledgerScope, dataVersion, reloadNonce, ledgerGenerationKey) {
        val active = readGateway
        if (active == null) {
            loadedSnapshot = null
            loadError = DARK_LEDGER_NOT_READY_MESSAGE
            return@LaunchedEffect
        }
        loadError = null
        val requestedDataVersion = dataVersion
        val result =
            try {
                active.loadAssets()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkAssetsResult.Unavailable(DARK_ASSETS_READ_FAILED_MESSAGE)
            }
        when (result) {
            is DarkAssetsResult.Loaded -> {
                loadedSnapshot =
                    DarkAssetsSnapshot(
                        scope = ledgerScope,
                        dataVersion = requestedDataVersion,
                        data = result.data,
                    )
            }
            is DarkAssetsResult.Unavailable -> {
                loadError = result.message
            }
        }
    }

    val submitCreate: () -> Unit = {
        val active = readGateway
        if (active == null) {
            createMessage = DARK_LEDGER_NOT_READY_MESSAGE
        } else if (!creating) {
            creating = true
            createMessage = null
            scope.launch {
                val result =
                    try {
                        active.createAccount(createKind, createName)
                    } catch (cancelled: CancellationException) {
                        creating = false
                        throw cancelled
                    } catch (failure: Exception) {
                        DarkCreateAccountResult.Failed("新建账户失败，请稍后再试")
                    }
                creating = false
                when (result) {
                    is DarkCreateAccountResult.Created -> {
                        createName = ""
                        setCreateExpanded(false)
                        createMessage = "已新建账户：${result.label}"
                        onDataChanged()
                        reloadNonce += 1
                    }
                    is DarkCreateAccountResult.Failed -> createMessage = result.message
                }
            }
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .then(
                    if (!isIosLiquidGlassEnabled(preset)) {
                        Modifier.background(colors.bg)
                    } else {
                        Modifier
                    },
                ),
    ) {
        when {
            loadError != null -> {
                DarkAssetsErrorState(
                    message = loadError.orEmpty(),
                    onRetry = { reloadNonce += 1 },
                )
            }
            currentSnapshot != null -> {
                DarkAssetsLoaded(
                    data = currentSnapshot.data,
                    ledgerId = effectiveLedgerId,
                    ledgerGenerationKey = ledgerGenerationKey,
                    createExpanded = createExpanded,
                    createName = createName,
                    createKind = createKind,
                    creating = creating,
                    createMessage = createMessage,
                    onToggleCreate = {
                        setCreateExpanded(!createExpanded)
                        createMessage = null
                    },
                    onChangeName = { createName = it },
                    onSelectKind = { createKind = it },
                    onSubmitCreate = submitCreate,
                    onSelectAccount = onSelectAccount,
                    activeAccountId = activeAccountId,
                    recentState = recentState,
                    peel = peel,
                    onSelectDeckAccount = { accountId ->
                        deckState = walletDeckSelectAccount(reconciledDeckState, accountId)
                    },
                    onRetryRecent = retryRecent,
                    onOpenTransaction = onOpenTransaction,
                    manageController = manageController,
                    scope = scope,
                    lendingAvailable = lendingAvailable,
                    onOpenLendingPositions = onOpenLendingPositions,
                    onHeaderStateChange = onHeaderStateChange,
                )
            }
            else -> DarkAssetsMessage(text = "正在读取资产…")
        }
    }
}

@Composable
private fun DarkAssetsLoaded(
    data: DarkAssetsData,
    ledgerId: String = "",
    ledgerGenerationKey: Int = 0,
    createExpanded: Boolean,
    createName: String,
    createKind: AccountKind,
    creating: Boolean,
    createMessage: String?,
    onToggleCreate: () -> Unit,
    onChangeName: (String) -> Unit,
    onSelectKind: (AccountKind) -> Unit,
    onSubmitCreate: () -> Unit,
    onSelectAccount: (DarkAssetAccountItem) -> Unit = {},
    activeAccountId: AccountId? = null,
    recentState: RecentActivityState = RecentActivityState.Loading,
    peel: CardPeelController,
    onSelectDeckAccount: (AccountId) -> Unit = {},
    onRetryRecent: () -> Unit = {},
    onOpenTransaction: (TransactionId) -> Unit = {},
    manageController: DarkAssetAccountManageController? = null,
    scope: CoroutineScope? = null,
    lendingAvailable: Boolean = false,
    onOpenLendingPositions: (() -> Unit)? = null,
    onHeaderStateChange: ((title: String, progress: Float) -> Unit)? = null,
) {
    val colors = DarkLedgerTheme.colors
    val hostTiltModality = LocalCardTiltModality.current
    val peelPresentation = cardPeelPresentation(peel.state, globalMasked = LocalAmountMask.current)
    val walletAccounts = darkWalletCardAccounts(data)
    val activeWalletAccount = walletAccounts.firstOrNull { it.account.accountId == activeAccountId }
    var showAccountManager by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val collapseProgress =
        remember(listState) {
            derivedStateOf {
                quietHeaderCollapseProgress(
                    listState.firstVisibleItemIndex,
                    listState.firstVisibleItemScrollOffset,
                )
            }
        }
    LaunchedEffect(listState, onHeaderStateChange) {
        val report = onHeaderStateChange ?: return@LaunchedEffect
        report(QUIET_ASSETS_HEADER_TITLE, collapseProgress.value)
        snapshotFlow { collapseProgress.value }.collect { progress ->
            report(QUIET_ASSETS_HEADER_TITLE, progress)
        }
    }
    val density = LocalDensity.current
    val dockClearance = LocalDockClearance.current
    var headerHeightPx by remember { mutableStateOf(0) }
    var createMessageHeightPx by remember { mutableStateOf(0) }
    val currencyCardHeightsPx = remember { mutableStateMapOf<String, Int>() }
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val viewportHeightPx =
            if (maxHeight.value.isFinite()) {
                with(density) { maxHeight.roundToPx() }
            } else {
                null
            }
        val showCreateMessage = !createExpanded && createMessage != null
        val aboveDeckItemCount = 1 + (if (showCreateMessage) 1 else 0) + data.currencyBlocks.size
        val aboveDeckMeasured =
            headerHeightPx > 0 &&
                (!showCreateMessage || createMessageHeightPx > 0) &&
                data.currencyBlocks.all { (currencyCardHeightsPx[assetCurrencyBlockKey(it)] ?: 0) > 0 }
        val availableDeckHeightDp: Int? =
            when {
                viewportHeightPx == null -> null
                !aboveDeckMeasured -> 0
                else -> {
                    val aboveDeckHeightPx =
                        headerHeightPx +
                            (if (showCreateMessage) createMessageHeightPx else 0) +
                            data.currencyBlocks.sumOf { currencyCardHeightsPx[assetCurrencyBlockKey(it)] ?: 0 }
                    val usedHeightPx =
                        with(density) {
                            ASSET_LIST_TOP_PADDING.roundToPx() +
                                aboveDeckHeightPx +
                                ASSET_LIST_SPACING.roundToPx() * aboveDeckItemCount +
                                dockClearance.roundToPx()
                        }
                    val remainingHeightPx = (viewportHeightPx - usedHeightPx).coerceAtLeast(0)
                    with(density) { remainingHeightPx.toDp().value.toInt() }
                }
            }
        LazyColumn(
            modifier =
                Modifier
                    .fillMaxSize()
                    .quietScrollEdge(
                        enabled = true,
                        alpha = { collapseProgress.value },
                    ),
            state = listState,
            contentPadding =
                PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = ASSET_LIST_TOP_PADDING,
                    bottom = dockClearance,
                ),
            verticalArrangement = Arrangement.spacedBy(ASSET_LIST_SPACING),
        ) {
            item(key = "wallet-header") {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .onSizeChanged { headerHeightPx = it.height },
                ) {
                    WalletHeader(progress = { collapseProgress.value })
                }
            }
            if (!createExpanded && createMessage != null) {
                item(key = "create-message") {
                    Text(
                        text = createMessage,
                        color = colors.ink2,
                        fontSize = 12.sp,
                        modifier =
                            Modifier
                                .onSizeChanged { createMessageHeightPx = it.height }
                                .padding(horizontal = 4.dp),
                    )
                }
            }
            itemsIndexed(
                items = data.currencyBlocks,
                key = { _, block -> assetCurrencyBlockKey(block) },
            ) { index, block ->
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .onSizeChanged { size ->
                                currencyCardHeightsPx[assetCurrencyBlockKey(block)] = size.height
                            },
                ) {
                    DarkAssetCurrencyCard(
                        block = block,
                        accountCount = if (index == 0) walletAccounts.size else null,
                        ledgerId = ledgerId,
                        ledgerGenerationKey = ledgerGenerationKey,
                    )
                }
            }
            if (walletAccounts.isNotEmpty()) {
                item(key = "wallet-deck") {
                    val deckTiltModality =
                        hostTiltModality.copy(
                            createAccountOpen = hostTiltModality.createAccountOpen || createExpanded,
                            accountManagerOpen = hostTiltModality.accountManagerOpen || showAccountManager,
                        )
                    CompositionLocalProvider(LocalCardTiltModality provides deckTiltModality) {
                        WalletCardDeck(
                            accounts = walletAccounts,
                            activeAccountId = activeAccountId,
                            onSelectAccount = onSelectDeckAccount,
                            ledgerId = ledgerId,
                            ledgerGenerationKey = ledgerGenerationKey,
                            onOpenAccountFlow = { accountId ->
                                val target = walletAccounts.firstOrNull { it.account.accountId == accountId }?.account
                                if (target != null) darkOpenAssetAccountFlow(target, onSelectAccount)
                            },
                            availableHeightDp = availableDeckHeightDp,
                            peel = peel,
                        )
                    }
                }
            }
            if (activeWalletAccount != null) {
                item(key = "asset-recent-${activeWalletAccount.account.accountId.value}") {
                    DarkAssetRecentActivitySection(
                        account = activeWalletAccount.account,
                        state = recentState,
                        onOpenTransaction = onOpenTransaction,
                        onRetry = onRetryRecent,
                        onViewAll = { darkOpenAssetAccountFlow(activeWalletAccount.account, onSelectAccount) },
                        privacyHidden = peelPresentation.masksRecentActivity,
                    )
                }
            }
            if (walletAccounts.isEmpty()) {
                item(key = "asset-empty") {
                    DarkAssetEmptyCreateEntry(onClick = onToggleCreate)
                }
            }
            if (walletAccounts.isNotEmpty() && lendingAvailable && onOpenLendingPositions != null) {
                item(key = "asset-lending") {
                    DarkLendingEntryCard(onClick = onOpenLendingPositions)
                }
            }
            if (walletAccounts.isNotEmpty()) {
                item(key = "account-manager-toggle") {
                    AccountManagerToggle(
                        expanded = showAccountManager,
                        accountCount = walletAccounts.size,
                        onClick = { showAccountManager = !showAccountManager },
                    )
                }
                if (showAccountManager) {
                    if (data.assetAccounts.isNotEmpty()) {
                        item(key = "asset-section") {
                            DarkAssetSectionHeader(text = data.assetSectionTitle)
                        }
                        items(data.assetAccounts, key = { "manage-a-${it.accountId.value}" }) { account ->
                            DarkAssetAccountRow(
                                account = account,
                                onClick = { darkOpenAssetAccountFlow(account, onSelectAccount) },
                                manageController = manageController,
                                scope = scope,
                            )
                        }
                    }
                    if (data.liabilityAccounts.isNotEmpty()) {
                        item(key = "liability-section") {
                            DarkAssetSectionHeader(text = data.liabilitySectionTitle)
                        }
                        items(data.liabilityAccounts, key = { "manage-l-${it.accountId.value}" }) { account ->
                            DarkAssetAccountRow(
                                account = account,
                                onClick = { darkOpenAssetAccountFlow(account, onSelectAccount) },
                                manageController = manageController,
                                scope = scope,
                            )
                        }
                    }
                }
            }
        }
        DarkAssetCreateCard(
            expanded = createExpanded,
            name = createName,
            kind = createKind,
            creating = creating,
            message = createMessage,
            onToggle = onToggleCreate,
            onChangeName = onChangeName,
            onSelectKind = onSelectKind,
            onSubmit = onSubmitCreate,
        )
    }
}

@Composable
private fun DarkAssetEmptyCreateEntry(onClick: () -> Unit) {
    val colors = DarkLedgerTheme.colors
    MochiListCard(modifier = Modifier.fillMaxWidth()) {
        MochiListRow(
            title = "新建账户",
            subtitle = "还没有账户，点这里创建第一个",
            leading = {
                Icon(
                    imageVector = DarkShellIcons.Add,
                    contentDescription = null,
                    tint = colors.muted,
                    modifier = Modifier.size(20.dp),
                )
            },
            chevron = true,
            onClick = onClick,
        )
    }
}

/** Wallet header: the single large title, clear of both the avatar and the shell `+` orb. */
@Composable
private fun WalletHeader(progress: () -> Float) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 38.dp)
                .padding(
                    start = QUIET_HEADER_TITLE_SIDE_PADDING,
                    end = QUIET_HEADER_TITLE_SIDE_PADDING,
                ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        QuietCollapsingHeaderTitle(
            text = QUIET_ASSETS_HEADER_TITLE,
            progress = progress,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Collapsible archive of every account with rename/enable/disable management actions. */
@Composable
private fun AccountManagerToggle(
    expanded: Boolean,
    accountCount: Int,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    MochiListCard(modifier = Modifier.fillMaxWidth()) {
        MochiListRow(
            title = "全部账户管理",
            subtitle = "$accountCount 个账户 · 重命名、停用或启用",
            leading = {
                Icon(
                    imageVector = DarkShellIcons.Sliders,
                    contentDescription = null,
                    tint = colors.muted,
                    modifier = Modifier.size(20.dp),
                )
            },
            trailing = {
                Icon(
                    imageVector = if (expanded) DarkShellIcons.ChevronDown else DarkShellIcons.ChevronRight,
                    contentDescription = null,
                    tint = colors.faint,
                    modifier = Modifier.size(18.dp),
                )
            },
            chevron = false,
            onClick = onClick,
        )
    }
}
