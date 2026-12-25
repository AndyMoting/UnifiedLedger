package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import com.unifiedledger.application.ImportFormatId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkImportCard(
    onLaunchTemplateDownload: () -> Unit = {},
    controller: DarkMineController,
    onLaunchPick: (ImportFormatId) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(20.dp)
    var rejectedExpanded by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "账单导入",
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "选择账单格式后挑选文件；导入后先进入待确认，不会自动入账。",
            color = colors.muted,
            fontSize = 12.sp,
        )
        if (controller.formats.isEmpty()) {
            Text(
                text = darkImportFormatsEmptyHint(controller.formatsLoaded),
                color = colors.muted,
                fontSize = 12.sp,
            )
        } else {
            DarkFormatChipRow(
                formats = controller.formats,
                selectedFormatId = controller.selectedFormatId,
                onSelect = controller::selectFormat,
            )
        }
        val selected = controller.selectedFormatId
        DarkPrimaryButton(
            text = if (controller.importing) "正在读取账单…" else "选择账单文件导入",
            enabled = !controller.importing && selected != null,
            onClick = { selected?.let(onLaunchPick) },
        )
        if (controller.importing) {
            DarkImportProgressCard(
                progress = controller.importProgress ?: DarkImportProgress(DarkImportParseStage.READING_FILE),
            )
        }
        if (controller.templateDownloadAvailable) {
            DarkSecondaryButton(
                text = if (controller.templateDownloadRunning) "正在准备导入模板…" else "获取导入模板",
                enabled = !controller.importing && !controller.templateDownloadRunning,
                onClick = onLaunchTemplateDownload,
            )
        }
        controller.templateDownloadMessage?.let { message ->
            Text(
                text = message,
                color = if (controller.templateDownloadIsError) colors.signal else colors.ink2,
                fontSize = 12.sp,
            )
        }
        controller.importMessage?.let { message ->
            Text(
                text = message,
                color = colors.signal,
                fontSize = 12.sp,
            )
        }
        controller.intakeSummaryLines.forEach { line ->
            Text(
                text = line,
                color = colors.ink2,
                fontSize = 12.sp,
            )
        }
        if (controller.intakeRejectedLines.isNotEmpty()) {
            DarkImportRejectedDisclosure(
                lines = controller.intakeRejectedLines,
                rejectedCount = controller.intakeRejectedCount,
                expanded = rejectedExpanded,
                onToggle = { rejectedExpanded = !rejectedExpanded },
            )
        }
    }
}

@Composable
internal fun DarkUnknownRecoveryCard(
    controller: DarkMineController,
    onRecheckAllUnknown: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(20.dp)
    val unknownCount =
        if (controller.batchUnknownItem != null) {
            1
        } else {
            (controller.unknownRequests.keys + controller.unknownRouteRequests.keys).toSet().size
        }
    val busy = controller.recheckingUnknown || controller.recheckBusyIds.isNotEmpty()
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.signal, shape)
                .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "有 $unknownCount 笔提交结果未确认，请先核对状态后再继续操作。",
            color = colors.signal,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        DarkPrimaryButton(
            text = if (busy) "核对中…" else "核对状态",
            enabled = !busy,
            onClick = onRecheckAllUnknown,
        )
    }
}

/** Inline `name + kind` create form shared by the account-link card and the unlinked-default card. */
@Composable
internal fun DarkInlineAccountCreateForm(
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

/**
 * One-line collapsed card shared by the linked-channel rows and the unlinked-default row: channel
 * name + count on the left, green `→ 账户` pill and a subtle `更换` hint on the right. Tapping the
 * row expands the account chips.
 */
@Composable
internal fun DarkLinkedAccountCompactRow(
    title: String,
    accountLabel: String,
    onClick: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = colors.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        DarkBadge(text = "→ $accountLabel", color = colors.green)
        Spacer(Modifier.width(8.dp))
        Text(
            text = "更换",
            color = colors.accentText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
internal fun DarkUnlinkedDefaultAccountCard(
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
    val selected = accounts.firstOrNull { it.accountId == selectedAccountId }
    // Default-collapsed single row once a default account is chosen; expanded while unlinked.
    var expanded by remember(selected == null) { mutableStateOf(selected == null) }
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
    if (selected != null && !expanded) {
        DarkLinkedAccountCompactRow(
            title = "未标明支付方式 · $rowCount 笔",
            accountLabel = selected.label,
            onClick = { expanded = true },
        )
        return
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
        Row(
            modifier =
                if (selected != null) {
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = !busy, role = Role.Button) { expanded = !expanded }
                } else {
                    Modifier.fillMaxWidth()
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "未标明支付方式（$rowCount 笔）默认账户",
                color = colors.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (selected != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "收起",
                    color = colors.accentText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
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
                        onClick = {
                            onSelectAccount(account.accountId)
                            expanded = false
                        },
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
