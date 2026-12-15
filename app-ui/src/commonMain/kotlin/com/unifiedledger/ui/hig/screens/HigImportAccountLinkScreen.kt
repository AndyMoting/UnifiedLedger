package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.ImportAccountLinkSummary
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.CatalogDialog
import com.unifiedledger.ui.CatalogDialogHost
import com.unifiedledger.ui.CatalogNotice
import com.unifiedledger.ui.P503UiEvent
import com.unifiedledger.ui.catalogLoadFailureMessage
import com.unifiedledger.ui.components.hig.HigAccountPicker
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.components.hig.HigPickerAction
import com.unifiedledger.ui.components.hig.HigPickerOption
import com.unifiedledger.ui.components.hig.HigPickerSpec
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_DRAWER_BUTTON_TOP_INSET
import com.unifiedledger.ui.miuix.MIUIX_SHELL_BOTTOM_INSET
import com.unifiedledger.ui.miuix.MiuixBackLink
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixGroupHeader
import com.unifiedledger.ui.miuix.MiuixNoticeLine
import com.unifiedledger.ui.miuix.MiuixNoticeTone
import com.unifiedledger.ui.miuix.MiuixPageLine
import com.unifiedledger.ui.miuix.MiuixPrimaryButton
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.miuix.MiuixTextKey
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** D-376 batch 3B: step 1's page words. */
internal const val HIG_IMPORT_ACCOUNT_LINK_TITLE: String = "关联账户"
internal const val HIG_IMPORT_ACCOUNT_LINK_SUBTITLE: String = "为账单里的每个账户选择本机账户"
internal const val HIG_IMPORT_ACCOUNT_LINK_SOURCE_HEADER: String = "账单中的账户"
internal const val HIG_IMPORT_ACCOUNT_LINK_LOCAL_HEADER: String = "本机账户"
internal const val HIG_IMPORT_ACCOUNT_LINK_UNMAPPED: String = "首次导入需关联账户"
internal const val HIG_IMPORT_ACCOUNT_LINK_CREATE: String = "＋ 新建账户"
internal const val HIG_IMPORT_ACCOUNT_LINK_LOADING: String = "正在识别账户……"
internal const val HIG_IMPORT_ACCOUNT_LINK_EMPTY: String = "这份账单没有需要关联的账户。"

/** Review B1: a FAILED account-link read is not the genuine empty state. */
internal const val HIG_IMPORT_ACCOUNT_LINK_LOAD_FAILED: String = "账户识别失败，请重试。"

/** Review M2: no local account can be picked here — point at the create action instead. */
internal const val HIG_IMPORT_ACCOUNT_LINK_NO_LOCAL_ACCOUNTS: String = "本机还没有可选账户，请点右上角「＋ 新建账户」。"
internal const val HIG_IMPORT_ACCOUNT_LINK_CATALOG_LOADING: String = "正在读取账户目录…"
internal const val HIG_IMPORT_ACCOUNT_LINK_RETRY: String = "重试"
internal const val HIG_IMPORT_ACCOUNT_LINK_REQUIRED: String = "请先为每个账户选择对应的本机账户"
internal const val HIG_IMPORT_ACCOUNT_LINK_NEXT: String = "下一步"
internal const val HIG_IMPORT_ACCOUNT_LINK_BACK: String = "返回"
internal const val HIG_IMPORT_ACCOUNT_LINK_UNLINKED_HEADER: String = "未标明支付方式的记录"
internal const val HIG_IMPORT_ACCOUNT_LINK_UNLINKED_DEFAULT: String = "未指定（可稍后指定）"

internal fun higAccountLinkUnlinkedHeader(count: Int): String = "$HIG_IMPORT_ACCOUNT_LINK_UNLINKED_HEADER（$count 笔）"

/** The humanized name of one source account key (the bank formats share the `statement` key). */
internal fun higAccountLinkKeyLabel(accountLinkKey: String): String =
    when (accountLinkKey.trim()) {
        "" -> "未命名账户"
        "statement" -> "账单账户"
        else -> accountLinkKey
    }

/** The counted bottom line: 「共识别到 N 个账户」 plus the unmapped count when any remain. */
internal fun higAccountLinkCountText(
    total: Int,
    unmapped: Int,
): String = if (unmapped > 0) "共识别到 $total 个账户 · $unmapped 个未关联" else "共识别到 $total 个账户"

/**
 * D-376 batch 3B: step 1 — map every distinct source account key to a local account. Each row is a
 * two-column mapping card; tapping it opens the shared single-choice account picker, whose header
 * action opens the SAME catalog CreateAccount form the accounts page uses. An accepted create is
 * persisted and mapped back by the host (Stage 3A), so the row updates in place.
 *
 * The 下一步 tap refuses while any key is unmapped and shows one clear inline notice; a loading or
 * empty read exposes its own retry instead of a dead next step.
 */
@Composable
internal fun HigImportAccountLinkScreen(
    links: List<ImportAccountLinkSummary>,
    loading: Boolean,
    /** Review B1: non-null when the account-link read FAILED (distinct from an empty session). */
    loadErrorText: String? = null,
    /** Review B1: the overview's typed notice, rendered above the mapping cards. */
    noticeText: String? = null,
    catalogAccounts: List<ManageableAccountView>,
    catalogDialog: CatalogDialog,
    /** Review M1: the last catalog outcome, so a rejected CreateAccount is visible here. */
    catalogNotice: CatalogNotice? = null,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onLink: (accountLinkKey: String, accountId: AccountId) -> Unit,
    onPrepareAccountCreate: (accountLinkKey: String) -> Unit,
    onProceed: () -> Unit,
    onCatalogEvent: (P503UiEvent) -> Unit,
    onCatalogSubmit: (CatalogDialog) -> Unit,
    /** The catalog snapshot is still loading (distinct from the account-link read's [loading]). */
    catalogLoading: Boolean = false,
    /** The diagnosed catalog-load failure (`notReady` / `snapshotNull` / ...); null = none. */
    catalogLoadError: String? = null,
    /** Retry the catalog load from the picker (null keeps the picker's retry absent). */
    onRetryCatalogLoad: (() -> Unit)? = null,
    /** A1: session rows with no payment-method key that still need a funding account. */
    unlinkedRowCount: Int = 0,
    /** A1: choose one account for every unlinked session row (session drafts only). */
    onApplyUnlinkedFundingAccount: (AccountId) -> Unit = {},
) {
    var pickingKey by remember { mutableStateOf<String?>(null) }
    var pickingUnlinked by remember { mutableStateOf(false) }
    var showUnmappedNotice by remember { mutableStateOf(false) }
    val accountsById = catalogAccounts.associateBy { it.accountId }
    val activeChoices =
        catalogAccounts
            .filter { account -> account.active && (account.kind == AccountKind.ASSET || account.kind == AccountKind.LIABILITY) }
            .map { account ->
                HigPickerOption(
                    id = account.accountId.value,
                    label = account.name + " · " + higAccountKindLabel(account.kind),
                )
            }
    val unmappedCount = links.count { link -> link.mappedAccountId == null || accountsById[link.mappedAccountId]?.active != true }

    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                .padding(top = MIUIX_DRAWER_BUTTON_TOP_INSET, bottom = MIUIX_SHELL_BOTTOM_INSET)
                .clipToBounds(),
    ) {
        Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
            MiuixBackLink(label = HIG_IMPORT_ACCOUNT_LINK_BACK, onClick = onBack)
            HigLargeTitle(title = HIG_IMPORT_ACCOUNT_LINK_TITLE, subtitle = HIG_IMPORT_ACCOUNT_LINK_SUBTITLE)
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding =
                    androidx.compose.foundation.layout
                        .PaddingValues(bottom = 8.dp),
            ) {
                // Review B1/M1: the typed overview notice and the last catalog outcome (a
                // rejected CreateAccount closes the form, so its reason must stay visible here).
                item(key = "account-link-notice") {
                    Column(Modifier.fillMaxWidth()) {
                        noticeText?.let { text ->
                            MiuixNoticeLine(text = text, tone = MiuixNoticeTone.Error)
                        }
                        catalogNotice?.let { notice ->
                            MiuixNoticeLine(
                                text = notice.message,
                                tone = if (notice.error) MiuixNoticeTone.Error else MiuixNoticeTone.Info,
                            )
                        }
                    }
                }
                if (loading && links.isEmpty() && unlinkedRowCount == 0) {
                    item(key = "account-link-loading") {
                        MiuixPageLine(text = HIG_IMPORT_ACCOUNT_LINK_LOADING)
                    }
                }
                if (links.isEmpty() && !loading && unlinkedRowCount == 0) {
                    item(key = "account-link-empty") {
                        Column(Modifier.fillMaxWidth()) {
                            if (loadErrorText != null) {
                                // Review B1: a failed read is never presented as the genuine empty state.
                                MiuixNoticeLine(text = loadErrorText, tone = MiuixNoticeTone.Error)
                            } else {
                                MiuixPageLine(text = HIG_IMPORT_ACCOUNT_LINK_EMPTY)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
                                horizontalArrangement = Arrangement.Start,
                            ) {
                                MiuixTextKey(text = HIG_IMPORT_ACCOUNT_LINK_RETRY, onClick = onRetry)
                            }
                        }
                    }
                }
                if (links.isNotEmpty()) {
                    item(key = "account-link-source-header") {
                        MiuixGroupHeader(HIG_IMPORT_ACCOUNT_LINK_SOURCE_HEADER)
                    }
                    item(key = "account-link-source-card") {
                        MiuixCardGroup {
                            links.forEachIndexed { index, link ->
                                if (index > 0) MiuixRowDivider()
                                HigImportAccountLinkRow(
                                    link = link,
                                    mappedName = link.mappedAccountId?.let { id -> accountsById[id]?.takeIf { it.active }?.name },
                                    onClick = {
                                        pickingUnlinked = false
                                        pickingKey = link.accountLinkKey
                                    },
                                )
                            }
                        }
                    }
                }
                if (unlinkedRowCount > 0) {
                    item(key = "account-link-unlinked-header") {
                        MiuixGroupHeader(higAccountLinkUnlinkedHeader(unlinkedRowCount))
                    }
                    item(key = "account-link-unlinked-card") {
                        MiuixCardGroup {
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            pickingKey = null
                                            pickingUnlinked = true
                                        }.padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "$unlinkedRowCount 笔",
                                        style = MiuixTheme.textStyles.body1,
                                        color = MiuixTheme.colorScheme.onBackground,
                                    )
                                    Text(
                                        text = HIG_IMPORT_ACCOUNT_LINK_UNLINKED_DEFAULT,
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                Text(
                                    text = "→",
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                )
                                Text(
                                    text = HIG_IMPORT_ACCOUNT_LINK_UNMAPPED,
                                    style = MiuixTheme.textStyles.body1,
                                    color = MiuixTheme.colorScheme.primary,
                                    textAlign = TextAlign.End,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
        Column(modifier = Modifier.fillMaxWidth().background(MiuixTheme.colorScheme.surface)) {
            if (showUnmappedNotice && unmappedCount > 0) {
                MiuixNoticeLine(text = HIG_IMPORT_ACCOUNT_LINK_REQUIRED, tone = MiuixNoticeTone.Error)
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = higAccountLinkCountText(total = links.size, unmapped = unmappedCount),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                MiuixPrimaryButton(
                    text = HIG_IMPORT_ACCOUNT_LINK_NEXT,
                    onClick = {
                        if (unmappedCount > 0) {
                            showUnmappedNotice = true
                        } else {
                            showUnmappedNotice = false
                            onProceed()
                        }
                    },
                    enabled = !loading,
                )
            }
        }
    }
    val picking = pickingKey
    if (picking != null || pickingUnlinked) {
        HigAccountPicker(
            spec =
                HigPickerSpec(
                    title = HIG_IMPORT_ACCOUNT_LINK_LOCAL_HEADER,
                    options = activeChoices,
                    selectedId = links.firstOrNull { link -> link.accountLinkKey == picking }?.mappedAccountId?.value,
                    onSelect = { accountId ->
                        val chosenKey = pickingKey
                        val forUnlinked = pickingUnlinked
                        pickingKey = null
                        pickingUnlinked = false
                        if (forUnlinked) {
                            onApplyUnlinkedFundingAccount(AccountId(accountId))
                        } else if (chosenKey != null) {
                            onLink(chosenKey, AccountId(accountId))
                        }
                    },
                    notice =
                        when {
                            // A diagnosed load failure is neither the genuine empty state nor a
                            // silent loading window: show the reason (and retry below).
                            catalogLoadError != null && activeChoices.isEmpty() -> catalogLoadFailureMessage(catalogLoadError)
                            activeChoices.isEmpty() && catalogLoading -> HIG_IMPORT_ACCOUNT_LINK_CATALOG_LOADING
                            activeChoices.isEmpty() -> HIG_IMPORT_ACCOUNT_LINK_NO_LOCAL_ACCOUNTS
                            else -> null
                        },
                    retry =
                        if (catalogLoadError != null) {
                            onRetryCatalogLoad?.let { retry ->
                                HigPickerAction(label = HIG_IMPORT_ACCOUNT_LINK_RETRY, onClick = retry)
                            }
                        } else {
                            null
                        },
                    headerAction =
                        HigPickerAction(
                            label = HIG_IMPORT_ACCOUNT_LINK_CREATE,
                            onClick = {
                                val chosenKey = pickingKey
                                pickingKey = null
                                pickingUnlinked = false
                                if (chosenKey != null) onPrepareAccountCreate(chosenKey)
                            },
                        ),
                ),
            onDismiss = {
                pickingKey = null
                pickingUnlinked = false
            },
        )
    }
    if (catalogDialog != CatalogDialog.None) {
        CatalogDialogHost(
            dialog = catalogDialog,
            onEvent = onCatalogEvent,
            onSubmit = onCatalogSubmit,
            useMiuixStyle = true,
        )
    }
}

/** One two-column mapping card: the source key and its row count on the left, the local target right. */
@Composable
private fun HigImportAccountLinkRow(
    link: ImportAccountLinkSummary,
    mappedName: String?,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = HIG_IMPORT_ROW_HORIZONTAL, vertical = HIG_IMPORT_ROW_VERTICAL),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = higAccountLinkKeyLabel(link.accountLinkKey),
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${link.rowCount} 笔",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Text(
            text = "→",
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(horizontal = 10.dp),
        )
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text(
                text = mappedName ?: HIG_IMPORT_ACCOUNT_LINK_UNMAPPED,
                style = MiuixTheme.textStyles.body1,
                color = if (mappedName != null) MiuixTheme.colorScheme.onBackground else MiuixTheme.colorScheme.primary,
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The picker's per-row kind word (asset / liability). */
private fun higAccountKindLabel(kind: AccountKind): String =
    when (kind) {
        AccountKind.ASSET -> "资产"
        AccountKind.LIABILITY -> "负债"
        else -> kind.name
    }
