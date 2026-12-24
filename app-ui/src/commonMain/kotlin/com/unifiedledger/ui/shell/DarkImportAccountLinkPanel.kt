package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.theme.DarkLedgerTheme

internal fun darkUnlinkedDefaultSelectedLabel(
    selectedAccountId: AccountId?,
    accounts: List<DarkImportAccountOption>,
): String? {
    val mapped =
        selectedAccountId?.let { id ->
            accounts.firstOrNull { it.accountId == id && it.kind == AccountKind.ASSET && it.active }
        }
    return mapped?.let { "已选默认：${it.label}" }
}

internal fun darkMatchingExistingAccount(
    accounts: List<DarkImportAccountOption>,
    rawName: String,
): DarkImportAccountOption? {
    val name = rawName.trim()
    if (name.isEmpty()) return null
    return accounts.firstOrNull { it.label.trim().equals(name, ignoreCase = true) }
}

internal fun darkExistingAccountLinkActionText(label: String): String = "直接关联已有账户「$label」"

internal fun darkUnlinkedFooterHint(
    unlinkedRowCount: Int,
    selectedDefaultAccountLabel: String?,
): String? {
    if (unlinkedRowCount <= 0) return null
    val label = selectedDefaultAccountLabel?.trim()?.takeIf { it.isNotEmpty() }
    return if (label != null) {
        "另有 $unlinkedRowCount 笔未标明支付方式，将默认记入「$label」"
    } else {
        "另有 $unlinkedRowCount 笔未标明支付方式，将在下一步选择账户"
    }
}

internal fun darkUnlinkedFooterHintFor(
    unlinkedRowCount: Int,
    selectedDefaultAccountId: AccountId?,
    accounts: List<DarkImportAccountOption>,
): String? {
    val selectedDefaultLabel =
        selectedDefaultAccountId?.let { selectedId ->
            accounts.firstOrNull { it.accountId == selectedId && it.kind == AccountKind.ASSET && it.active }?.label
        }
    return darkUnlinkedFooterHint(unlinkedRowCount, selectedDefaultLabel)
}

@Composable
internal fun DarkImportAccountLinkPanel(
    controller: DarkMineController,
    onBack: () -> Unit,
    onSelectAccount: (String, AccountId) -> Unit,
    onCreateAndLink: (String, String, AccountKind) -> Unit,
    onRetry: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    onSelectUnlinkedDefaultAccount: (AccountId) -> Unit = {},
    onCreateUnlinkedAccount: (String, AccountKind) -> Unit = { _, _ -> },
    onClearCreateError: (DarkInlineCreateErrorTarget) -> Unit = controller::clearInlineCreateError,
) {
    val colors = DarkLedgerTheme.colors
    Column(modifier = modifier.fillMaxSize().background(colors.bg).imePadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DarkBackButton(onClick = onBack)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "关联账户",
                    color = colors.ink,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "把账单里的支付方式对应到你的账户",
                    color = colors.muted,
                    fontSize = 12.sp,
                )
            }
        }
        if (controller.accountLinksLoading) {
            DarkMineNotice(text = "正在读取支付方式…", modifier = Modifier.padding(horizontal = 16.dp))
        }
        controller.accountLinksError?.let { error ->
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DarkMineNotice(text = error, error = true)
                DarkSecondaryButton(text = "重试", enabled = true, onClick = onRetry)
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(controller.accountLinks, key = { it.accountLinkKey }) { link ->
                DarkAccountLinkCard(
                    link = link,
                    selectedAccountId = controller.accountLinkSelectedId(link.accountLinkKey),
                    accounts = controller.accountLinkAccounts.filter { it.active },
                    busy = link.accountLinkKey in controller.linkBusyKeys,
                    createSuccessVersion = controller.linkCreateSuccessVersions[link.accountLinkKey] ?: 0,
                    createErrorMessage =
                        controller.inlineCreateErrorFor(DarkInlineCreateErrorTarget.AccountLink(link.accountLinkKey)),
                    onSelectAccount = onSelectAccount,
                    onCreateAndLink = onCreateAndLink,
                    onClearCreateError = {
                        onClearCreateError(DarkInlineCreateErrorTarget.AccountLink(link.accountLinkKey))
                    },
                )
            }
            if (controller.unlinkedRowCount > 0) {
                item(key = "unlinked-default-account") {
                    DarkUnlinkedDefaultAccountCard(
                        rowCount = controller.unlinkedRowCount,
                        accounts = controller.accountLinkAccounts.filter { it.kind == AccountKind.ASSET && it.active },
                        selectedAccountId = controller.unlinkedDefaultAccountId,
                        busy = controller.unlinkedAccountCreateBusy,
                        createSuccessVersion = controller.unlinkedCreateSuccessVersion,
                        createErrorMessage =
                            controller.inlineCreateErrorFor(DarkInlineCreateErrorTarget.UnlinkedDefault),
                        onSelectAccount = onSelectUnlinkedDefaultAccount,
                        onCreateAccount = onCreateUnlinkedAccount,
                        onClearCreateError = { onClearCreateError(DarkInlineCreateErrorTarget.UnlinkedDefault) },
                    )
                }
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            controller.footerLinkMessage?.let { message ->
                DarkMineNotice(text = message, error = true)
            }
            val unmapped = controller.unmappedCount
            val unlinkedHint = controller.unlinkedFooterHint
            when {
                unmapped > 0 ->
                    Text(
                        text = "还有 $unmapped 个支付方式未关联账户",
                        color = colors.signal,
                        fontSize = 12.sp,
                    )
                unlinkedHint != null ->
                    Text(
                        text = unlinkedHint,
                        color = colors.muted,
                        fontSize = 12.sp,
                    )
            }
            DarkPrimaryButton(
                text = "下一步",
                enabled = unmapped == 0 && !controller.accountLinksLoading && !controller.accountLinksBusy,
                onClick = onNext,
            )
        }
    }
}

@Composable
private fun DarkAccountLinkCard(
    link: DarkImportAccountLink,
    createErrorMessage: String?,
    onClearCreateError: () -> Unit,
    createSuccessVersion: Int,
    selectedAccountId: AccountId?,
    accounts: List<DarkImportAccountOption>,
    busy: Boolean,
    onSelectAccount: (String, AccountId) -> Unit,
    onCreateAndLink: (String, String, AccountKind) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    var creating by rememberSaveable(link.accountLinkKey) { mutableStateOf(false) }
    var createName by rememberSaveable(link.accountLinkKey) {
        val suggested =
            when {
                link.accountLinkKey.trim() == "零钱" -> "微信零钱"
                link.label != "账单账户" -> link.label
                else -> ""
            }
        mutableStateOf(suggested)
    }
    var createKind by rememberSaveable(link.accountLinkKey) { mutableStateOf(AccountKind.ASSET) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    fun dismissCreateForm() {
        creating = false
        createName = ""
        focusManager.clearFocus()
        keyboardController?.hide()
    }
    var lastHandledSuccessVersion by remember(link.accountLinkKey) { mutableStateOf(createSuccessVersion) }
    LaunchedEffect(createSuccessVersion) {
        if (createSuccessVersion > lastHandledSuccessVersion) {
            lastHandledSuccessVersion = createSuccessVersion
            dismissCreateForm()
        }
    }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val mapped = accounts.firstOrNull { it.accountId == selectedAccountId }
        val effectiveStatus =
            if (mapped != null) DarkImportAccountLinkStatus.LINKED else link.status
        val badgeColor =
            when (effectiveStatus) {
                DarkImportAccountLinkStatus.LINKED -> colors.green
                DarkImportAccountLinkStatus.INACTIVE -> colors.amber
                DarkImportAccountLinkStatus.MISSING -> colors.signal
            }
        val badgeText =
            when (effectiveStatus) {
                DarkImportAccountLinkStatus.LINKED -> "已关联"
                DarkImportAccountLinkStatus.INACTIVE -> "关联账户已停用"
                DarkImportAccountLinkStatus.MISSING -> "未关联"
            }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = link.label,
                    color = colors.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${link.rowCount} 笔",
                    color = colors.muted,
                    fontSize = 11.sp,
                )
            }
            DarkBadge(text = badgeText, color = badgeColor)
        }
        if (mapped != null) {
            Text(
                text = "已关联：${mapped.label}",
                color = colors.ink2,
                fontSize = 12.sp,
            )
        }
        Text(
            text = "选择已有账户",
            color = colors.muted,
            fontSize = 11.sp,
        )
        if (accounts.isEmpty()) {
            Text(
                text = "还没有可用账户，可以在下面新建一个",
                color = colors.muted,
                fontSize = 12.sp,
            )
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                accounts.forEach { account ->
                    DarkChip(
                        text = account.label,
                        selected = account.accountId == selectedAccountId,
                        enabled = !busy,
                        onClick = { onSelectAccount(link.accountLinkKey, account.accountId) },
                    )
                }
            }
        }
        Text(
            text = if (creating) "收起新建表单" else "＋新建账户并记住",
            color = colors.accentText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !busy, role = Role.Button) {
                        if (creating) onClearCreateError()
                        creating = !creating
                    }.padding(vertical = 4.dp),
        )
        if (creating) {
            val existingNameMatch = darkMatchingExistingAccount(accounts, createName)
            if (existingNameMatch != null) {
                Text(
                    text = darkExistingAccountLinkActionText(existingNameMatch.label),
                    color = colors.accentText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.accentSoft)
                            .clickable(enabled = !busy, role = Role.Button) {
                                if (!busy) {
                                    onClearCreateError()
                                    onSelectAccount(link.accountLinkKey, existingNameMatch.accountId)
                                    dismissCreateForm()
                                }
                            }.padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }
            DarkInlineAccountCreateForm(
                name = createName,
                kind = createKind,
                busy = busy,
                submitText = "创建并记住",
                errorMessage = createErrorMessage,
                onChangeName = {
                    createName = it
                    onClearCreateError()
                },
                onSelectKind = {
                    createKind = it
                    onClearCreateError()
                },
                onSubmit = {
                    if (createName.isNotBlank()) {
                        onCreateAndLink(link.accountLinkKey, createName, createKind)
                    }
                },
            )
        }
    }
}

@Composable
private fun DarkUnlinkedDefaultAccountCard(
    rowCount: Int,
    createErrorMessage: String?,
    onClearCreateError: () -> Unit,
    createSuccessVersion: Int,
    accounts: List<DarkImportAccountOption>,
    selectedAccountId: AccountId?,
    busy: Boolean,
    onSelectAccount: (AccountId) -> Unit,
    onCreateAccount: (String, AccountKind) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    var creating by rememberSaveable { mutableStateOf(false) }
    var createName by rememberSaveable { mutableStateOf("") }
    var createKind by rememberSaveable { mutableStateOf(AccountKind.ASSET) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var lastHandledSuccessVersion by remember { mutableStateOf(createSuccessVersion) }
    LaunchedEffect(createSuccessVersion) {
        if (createSuccessVersion > lastHandledSuccessVersion) {
            lastHandledSuccessVersion = createSuccessVersion
            creating = false
            createName = ""
            focusManager.clearFocus()
            keyboardController?.hide()
        }
    }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "未标明支付方式（$rowCount 笔）默认账户",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text =
                listOfNotNull(
                    "这些记录没有标出支付方式，会默认记到下面这个资产账户，也可以换一个。",
                    darkUnlinkedDefaultSelectedLabel(selectedAccountId, accounts),
                ).joinToString("\n"),
            color = colors.muted,
            fontSize = 12.sp,
        )
        if (accounts.isEmpty()) {
            Text(
                text = "还没有可用的资产账户，请先关联或新建一个资产账户。",
                color = colors.signal,
                fontSize = 12.sp,
            )
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                accounts.forEach { account ->
                    DarkChip(
                        text = account.label,
                        selected = account.accountId == selectedAccountId,
                        enabled = !busy,
                        onClick = { onSelectAccount(account.accountId) },
                    )
                }
            }
        }
        Text(
            text = if (creating) "收起新建表单" else "＋新建账户",
            color = colors.accentText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !busy, role = Role.Button) {
                        if (creating) onClearCreateError()
                        creating = !creating
                    }.padding(vertical = 4.dp),
        )
        if (creating) {
            DarkInlineAccountCreateForm(
                name = createName,
                kind = createKind,
                busy = busy,
                submitText = "创建账户",
                errorMessage = createErrorMessage,
                onChangeName = {
                    createName = it
                    onClearCreateError()
                },
                onSelectKind = {
                    createKind = it
                    onClearCreateError()
                },
                onSubmit = {
                    if (createName.isNotBlank()) {
                        onCreateAccount(createName, createKind)
                    }
                },
            )
        }
    }
}

@Composable
private fun DarkInlineAccountCreateForm(
    name: String,
    kind: AccountKind,
    busy: Boolean,
    submitText: String,
    errorMessage: String? = null,
    onChangeName: (String) -> Unit,
    onSelectKind: (AccountKind) -> Unit,
    onSubmit: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
        errorMessage?.takeIf { it.isNotBlank() }?.let { message ->
            Text(
                text = message,
                color = colors.signal,
                fontSize = 12.sp,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DarkChip(
                text = "资产",
                selected = kind == AccountKind.ASSET,
                enabled = !busy,
                onClick = { onSelectKind(AccountKind.ASSET) },
            )
            DarkChip(
                text = "负债",
                selected = kind == AccountKind.LIABILITY,
                enabled = !busy,
                onClick = { onSelectKind(AccountKind.LIABILITY) },
            )
        }
        DarkPrimaryButton(
            text = if (busy) "正在创建…" else submitText,
            enabled = !busy && name.isNotBlank(),
            onClick = onSubmit,
        )
    }
}
