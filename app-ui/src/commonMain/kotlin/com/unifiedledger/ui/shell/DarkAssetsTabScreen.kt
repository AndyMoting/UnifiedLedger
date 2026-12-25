package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class DarkAssetAccountManageController(
    private val gateway: DarkCatalogGateway?,
    private val onCatalogChanged: () -> Unit = {},
) {
    val available: Boolean
        get() = gateway?.available == true

    var expandedAccountId by mutableStateOf<AccountId?>(null)
        private set

    var renameText by mutableStateOf("")
        private set

    var pendingToggleAccount by mutableStateOf<DarkAssetAccountItem?>(null)
        private set

    var busyAccountId by mutableStateOf<AccountId?>(null)
        private set

    val isBusy: Boolean
        get() = busyAccountId != null

    var feedbackAccountId by mutableStateOf<AccountId?>(null)
        private set

    var feedbackMessage by mutableStateOf<String?>(null)
        private set

    var feedbackIsError by mutableStateOf(false)
        private set

    fun toggleExpand(account: DarkAssetAccountItem) {
        if (!available || isBusy) return
        if (expandedAccountId == account.accountId) {
            expandedAccountId = null
            pendingToggleAccount = null
        } else {
            expandedAccountId = account.accountId
            renameText = account.name
            pendingToggleAccount = null
            if (feedbackAccountId != account.accountId) {
                feedbackMessage = null
                feedbackIsError = false
            }
        }
    }

    fun updateRenameText(text: String) {
        if (isBusy) return
        renameText = text
    }

    fun requestToggleActive(account: DarkAssetAccountItem) {
        if (!available || isBusy) return
        pendingToggleAccount = account
        feedbackAccountId = account.accountId
        feedbackMessage = null
        feedbackIsError = false
    }

    fun cancelToggleActive() {
        if (isBusy) return
        pendingToggleAccount = null
    }

    fun submitRename(
        scope: CoroutineScope,
        account: DarkAssetAccountItem,
    ): Job? {
        val active = gateway ?: return null
        if (!active.available || isBusy) return null
        val trimmed = renameText.trim()
        if (trimmed.isEmpty()) {
            feedbackAccountId = account.accountId
            feedbackMessage = "名称不能为空"
            feedbackIsError = true
            return null
        }
        busyAccountId = account.accountId
        feedbackAccountId = account.accountId
        feedbackMessage = null
        feedbackIsError = false
        return scope.launch {
            val result =
                try {
                    active.renameAccount(account.accountId, trimmed)
                } catch (cancelled: CancellationException) {
                    busyAccountId = null
                    throw cancelled
                } catch (failure: Exception) {
                    DarkCatalogCommandResult.Failed(DARK_CATALOG_COMMAND_FAILED_MESSAGE)
                }
            busyAccountId = null
            when (result) {
                is DarkCatalogCommandResult.Succeeded -> {
                    feedbackMessage = "已重命名账户"
                    feedbackIsError = false
                    pendingToggleAccount = null
                    onCatalogChanged()
                }
                is DarkCatalogCommandResult.Failed -> {
                    feedbackMessage = result.message
                    feedbackIsError = true
                }
            }
        }
    }

    fun confirmToggleActive(scope: CoroutineScope): Job? {
        val active = gateway ?: return null
        val target = pendingToggleAccount ?: return null
        if (!active.available || isBusy) return null
        val nextActive = !target.active
        busyAccountId = target.accountId
        feedbackAccountId = target.accountId
        feedbackMessage = null
        feedbackIsError = false
        return scope.launch {
            val result =
                try {
                    active.setAccountActive(target.accountId, nextActive)
                } catch (cancelled: CancellationException) {
                    busyAccountId = null
                    throw cancelled
                } catch (failure: Exception) {
                    DarkCatalogCommandResult.Failed(DARK_CATALOG_COMMAND_FAILED_MESSAGE)
                }
            busyAccountId = null
            when (result) {
                is DarkCatalogCommandResult.Succeeded -> {
                    pendingToggleAccount = null
                    feedbackMessage = if (nextActive) "账户已启用" else "账户已停用"
                    feedbackIsError = false
                    onCatalogChanged()
                }
                is DarkCatalogCommandResult.Failed -> {
                    feedbackMessage = result.message
                    feedbackIsError = true
                }
            }
        }
    }
}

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
) {
    val colors = DarkLedgerTheme.colors
    var assets by remember { mutableStateOf<DarkAssetsData?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadNonce by remember { mutableStateOf(0) }
    var createExpanded by remember { mutableStateOf(false) }
    var createName by remember { mutableStateOf("") }
    var createKind by remember { mutableStateOf(AccountKind.ASSET) }
    var creating by remember { mutableStateOf(false) }
    var createMessage by remember { mutableStateOf<String?>(null) }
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
                        createExpanded = false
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
                .background(colors.bg),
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
                        createExpanded = !createExpanded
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
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 52.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "asset-create") {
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
        if (lendingAvailable && onOpenLendingPositions != null) {
            item(key = "asset-lending") {
                DarkLendingEntryCard(onClick = onOpenLendingPositions)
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
        items(
            items = data.currencyBlocks,
            key = { block -> "${block.currency.code}-${block.currency.precision}" },
        ) { block ->
            DarkAssetCurrencyCard(block = block)
        }
        if (data.assetAccounts.isNotEmpty()) {
            item(key = "asset-section") {
                DarkAssetSectionHeader(text = data.assetSectionTitle)
            }
            items(data.assetAccounts, key = { it.accountId.value }) { account ->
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
            items(data.liabilityAccounts, key = { it.accountId.value }) { account ->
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

@Composable
private fun DarkAssetCreateCard(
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

@Composable
private fun DarkLendingEntryCard(onClick: () -> Unit) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .clickable(role = Role.Button, onClickLabel = DARK_LENDING_POSITIONS_TITLE, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = DARK_LENDING_POSITIONS_TITLE,
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = "查看往来对象余额、借出与收回记录",
                color = colors.muted,
                fontSize = 12.sp,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = ">",
            color = colors.faint,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkAssetCurrencyCard(block: DarkAssetCurrencyBlock) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "净资产 · ${block.currency.code}",
            color = colors.muted,
            fontSize = 12.sp,
        )
        Text(
            text = block.netText,
            color = if (block.netMinorUnits < 0L) colors.red else colors.ink,
            fontSize = 26.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                text = "总资产 ${block.assetText}",
                color = colors.ink2,
                fontSize = 12.sp,
            )
            Text(
                text = "总负债 ${block.liabilityText}",
                color = colors.ink2,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun DarkAssetSectionHeader(text: String) {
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
private fun DarkAssetAccountRow(
    account: DarkAssetAccountItem,
    onClick: () -> Unit = {},
    manageController: DarkAssetAccountManageController? = null,
    scope: CoroutineScope? = null,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    val controller = manageController
    val coroutineScope = scope
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line, shape),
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
                text = account.balanceText,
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
                                color = if (controller.feedbackIsError) colors.signal else colors.ink2,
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

@Composable
private fun DarkAssetManageAction(
    text: String,
    enabled: Boolean,
    destructive: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(10.dp)
    val bgColor =
        when {
            !enabled -> colors.surface3
            destructive -> colors.signalSoft
            else -> colors.surface2
        }
    val borderColor =
        when {
            !enabled -> colors.line
            destructive -> colors.signal
            else -> colors.line2
        }
    val textColor =
        when {
            !enabled -> colors.muted
            destructive -> colors.signal
            else -> colors.accentText
        }
    Box(
        modifier =
            modifier
                .heightIn(min = 44.dp)
                .clip(shape)
                .background(bgColor)
                .border(1.dp, borderColor, shape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun DarkAssetsMessage(text: String) {
    val colors = DarkLedgerTheme.colors
    Box(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = colors.muted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun DarkAssetsErrorState(
    message: String,
    onRetry: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            color = colors.ink2,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        val shape = RoundedCornerShape(14.dp)
        Box(
            modifier =
                Modifier
                    .clip(shape)
                    .background(colors.surface2)
                    .border(1.dp, colors.line2, shape)
                    .clickable(role = Role.Button, onClick = onRetry)
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "重试",
                color = colors.accentText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}
