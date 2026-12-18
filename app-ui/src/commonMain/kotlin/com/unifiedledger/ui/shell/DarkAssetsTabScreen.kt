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
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun DarkAssetsTabScreen(
    readGateway: DarkLedgerReadGateway?,
    dataVersion: Int,
    modifier: Modifier = Modifier,
    onDataChanged: () -> Unit = {},
    onSelectAccount: (DarkAssetAccountItem) -> Unit = {},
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
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line, shape)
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
