package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.LocalUiStylePreset
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListRow

@Composable
fun DarkAssetsTabScreen(
    readGateway: DarkLedgerReadGateway?,
    dataVersion: Int,
    modifier: Modifier = Modifier,
    onDataChanged: () -> Unit = {},
    onSelectAccount: (DarkAssetAccountItem) -> Unit = {},
    catalogGateway: DarkCatalogGateway? = null,
    onCatalogChanged: () -> Unit = {},
    lendingAvailable: Boolean = false,
    onOpenLendingPositions: (() -> Unit)? = null,
    createExpandedOverride: Boolean? = null,
    onCreateExpandedOverrideChange: ((Boolean) -> Unit)? = null,
    onCreateAvailableChange: ((Boolean) -> Unit)? = null,
) {
    val colors = DarkLedgerTheme.colors
    val preset = LocalUiStylePreset.current
    var assets by remember { mutableStateOf<DarkAssetsData?>(null) }
    var loading by remember { mutableStateOf(true) }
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
    val canCreate = loadError == null && assets != null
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

    LaunchedEffect(readGateway, dataVersion, reloadNonce) {
        val active = readGateway
        if (active == null) {
            loading = false
            assets = null
            loadError = DARK_LEDGER_NOT_READY_MESSAGE
            return@LaunchedEffect
        }
        loading = true
        loadError = null
        val result =
            try {
                active.loadAssets()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                DarkAssetsResult.Unavailable(DARK_ASSETS_READ_FAILED_MESSAGE)
            }
        loading = false
        when (result) {
            is DarkAssetsResult.Loaded -> {
                assets = result.data
            }
            is DarkAssetsResult.Unavailable -> {
                assets = null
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
            loading && assets == null -> DarkAssetsMessage(text = "正在读取资产…")
            loadError != null -> {
                DarkAssetsErrorState(
                    message = loadError.orEmpty(),
                    onRetry = { reloadNonce += 1 },
                )
            }
            assets == null -> {
                DarkAssetsErrorState(
                    message = DARK_ASSETS_READ_FAILED_MESSAGE,
                    onRetry = { reloadNonce += 1 },
                )
            }
            else -> {
                DarkAssetsLoaded(
                    data = assets ?: DarkAssetsData(emptyList(), emptyList(), emptyList()),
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
                    manageController = manageController,
                    scope = scope,
                    lendingAvailable = lendingAvailable,
                    onOpenLendingPositions = onOpenLendingPositions,
                )
            }
        }
    }
}

@Composable
private fun DarkAssetsLoaded(
    data: DarkAssetsData,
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
    manageController: DarkAssetAccountManageController? = null,
    scope: CoroutineScope? = null,
    lendingAvailable: Boolean = false,
    onOpenLendingPositions: (() -> Unit)? = null,
) {
    val colors = DarkLedgerTheme.colors
    val walletAccounts =
        data.assetAccounts.map { WalletCardAccount(it, AccountKind.ASSET) } +
            data.liabilityAccounts.map { WalletCardAccount(it, AccountKind.LIABILITY) }
    var showAccountManager by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier =
                Modifier
                    .fillMaxSize()
                    .quietScrollEdge(
                        enabled = true,
                        top = QuietGlassDefaults.scrollEdgeTop,
                        alpha = {
                            quietScrollEdgeAlpha(
                                listState.firstVisibleItemIndex,
                                listState.firstVisibleItemScrollOffset,
                            )
                        },
                    ),
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = LocalDockClearance.current),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "wallet-header") {
                WalletHeader()
            }
            if (!createExpanded && createMessage != null) {
                item(key = "create-message") {
                    Text(
                        text = createMessage,
                        color = colors.ink2,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }
            itemsIndexed(
                items = data.currencyBlocks,
                key = { _, block -> "${block.currency.code}-${block.currency.precision}" },
            ) { index, block ->
                DarkAssetCurrencyCard(
                    block = block,
                    accountCount = if (index == 0) walletAccounts.size else null,
                )
            }
            if (walletAccounts.isNotEmpty()) {
                item(key = "wallet-deck") {
                    WalletCardDeck(
                        accounts = walletAccounts,
                        onOpenAccountFlow = { accountId ->
                            val target =
                                data.assetAccounts.firstOrNull { it.accountId == accountId }
                                    ?: data.liabilityAccounts.firstOrNull { it.accountId == accountId }
                            if (target != null) darkOpenAssetAccountFlow(target, onSelectAccount)
                        },
                    )
                }
            }
            if (data.isEmpty) {
                item(key = "asset-empty") {
                    Text(
                        text = "还没有可管理的资产或负债账户，先新建一个吧。",
                        color = colors.muted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    )
                }
            }
            if (lendingAvailable && onOpenLendingPositions != null) {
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

/** Wallet header: bold title aligned beside the shell settings orb and clear of the shell `+` orb. */
@Composable
private fun WalletHeader() {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 38.dp)
                .padding(start = 48.dp, end = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "钱包",
            color = colors.ink,
            style = DarkLedgerTheme.textStyles.headlineMedium,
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
