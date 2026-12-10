package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.AccountCurrencyBalance
import com.unifiedledger.application.CategoryTreeView
import com.unifiedledger.application.EntryPinTarget
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.application.TagMerchantAuthority
import com.unifiedledger.domain.CatalogItem
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.CATALOG_SWITCH_LEDGER_BUTTON_TEXT
import com.unifiedledger.ui.CATALOG_SWITCH_LEDGER_CONTENT_DESCRIPTION
import com.unifiedledger.ui.CATALOG_SWITCH_LEDGER_ENABLED
import com.unifiedledger.ui.CATALOG_SWITCH_LEDGER_HONEST_SUFFIX_TEXT
import com.unifiedledger.ui.ListScrollPosition
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalUiPresentationProfile
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.P503UiEvent
import com.unifiedledger.ui.accountKindText
import com.unifiedledger.ui.accountsCatalogManagementRouteActive
import com.unifiedledger.ui.catalogLedgerIdentityContentDescription
import com.unifiedledger.ui.catalogLedgerIdentityText
import com.unifiedledger.ui.catalogManagementScreenTitle
import com.unifiedledger.ui.components.hig.HigActionMenu
import com.unifiedledger.ui.components.hig.HigActionMenuItem
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigGroupedList
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.components.hig.HigRow
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.tagMerchantAuditItems
import com.unifiedledger.ui.tagMerchantLiveItems
import com.unifiedledger.ui.theme.LocalUiTokens

/** The P8 body's own section titles, the create keys and the empty sentences, verbatim. */
internal const val HIG_CATALOG_ACCOUNTS_SECTION: String = "账户"
internal const val HIG_CATALOG_EXPENSE_SECTION: String = "支出分类"
internal const val HIG_CATALOG_INCOME_SECTION: String = "收入分类"
internal const val HIG_CATALOG_TAGS_SECTION: String = "标签"
internal const val HIG_CATALOG_MERCHANTS_SECTION: String = "商家"
internal const val HIG_CATALOG_CREATE_ACCOUNT: String = "新增账户"
internal const val HIG_CATALOG_CREATE_GROUP: String = "新建一级分类"
internal const val HIG_CATALOG_CREATE_TAG: String = "新建标签"
internal const val HIG_CATALOG_CREATE_MERCHANT: String = "新建商家"
internal const val HIG_CATALOG_EMPTY_ACCOUNTS: String = "还没有可管理的账户。"
internal const val HIG_CATALOG_EMPTY_ITEMS: String = "还没有任何条目。"
internal const val HIG_CATALOG_LOADING_TEXT: String = "正在读取目录，请点击“刷新目录”。"
internal const val HIG_CATALOG_TAG_MERCHANT_LOADING_TEXT: String = "标签与商家目录载入中…"
internal const val HIG_CATALOG_AUDIT_BLOCK_TITLE: String = "已删除（审计记录，不可恢复）"
internal const val HIG_CATALOG_REFRESH: String = "刷新目录"
internal const val HIG_CATALOG_DISMISS: String = "知道了"

/** The frozen 「已停用」 suffix every management row states (the P8 body's own word). */
internal const val HIG_CATALOG_DISABLED_SUFFIX: String = " 已停用"

/** The tag/merchant card's own P8 title, painted above the sections AND above the not-yet-loaded sentence. */
internal const val HIG_CATALOG_TAG_MERCHANT_SECTION: String = "标签与商家"

/** The P8 body's own row-action words (moved into the row menu, never renamed). */
internal const val HIG_CATALOG_ACTION_RENAME: String = "改名"
internal const val HIG_CATALOG_ACTION_APPEND_CHILD: String = "追加二级"
internal const val HIG_CATALOG_ACTION_DISABLE: String = "停用"
internal const val HIG_CATALOG_ACTION_ENABLE: String = "启用"
internal const val HIG_CATALOG_ACTION_ENABLE_GROUP: String = "整组启用"
internal const val HIG_CATALOG_ACTION_DELETE: String = "删除"
internal const val HIG_CATALOG_ACTION_PIN: String = "置顶"
internal const val HIG_CATALOG_ACTION_UNPIN: String = "取消置顶"

/** The one kind of row action a management menu can offer; the label alone never decides the event. */
internal enum class HigCatalogActionKind {
    RENAME,
    APPEND_CHILD,
    TOGGLE_ACTIVE,
    ENABLE_GROUP,
    DELETE,
    TOGGLE_PIN,
}

/** One offered row action: the kind the row resolves to an existing event, plus its P8 word. */
internal data class HigCatalogAction(
    val kind: HigCatalogActionKind,
    val label: String,
)

private fun rename(): HigCatalogAction = HigCatalogAction(HigCatalogActionKind.RENAME, HIG_CATALOG_ACTION_RENAME)

private fun appendChild(): HigCatalogAction = HigCatalogAction(HigCatalogActionKind.APPEND_CHILD, HIG_CATALOG_ACTION_APPEND_CHILD)

private fun delete(): HigCatalogAction = HigCatalogAction(HigCatalogActionKind.DELETE, HIG_CATALOG_ACTION_DELETE)

private fun toggleActive(
    active: Boolean,
    enableLabel: String = HIG_CATALOG_ACTION_ENABLE,
): HigCatalogAction =
    HigCatalogAction(
        HigCatalogActionKind.TOGGLE_ACTIVE,
        if (active) HIG_CATALOG_ACTION_DISABLE else enableLabel,
    )

private fun togglePin(pinned: Boolean): HigCatalogAction =
    HigCatalogAction(
        HigCatalogActionKind.TOGGLE_PIN,
        if (pinned) HIG_CATALOG_ACTION_UNPIN else HIG_CATALOG_ACTION_PIN,
    )

/**
 * The actions one account row offers: 改名 always, 停用/启用 by its state and 置顶/取消置顶 by the pin
 * preference — the SAME three the P8 body painted as text keys, in the same order. Pure, so the row's
 * action availability is asserted without a composition (G8 「动作可用性投影」).
 */
internal fun higCatalogAccountActions(
    active: Boolean,
    pinned: Boolean,
): List<HigCatalogAction> = listOf(rename(), toggleActive(active), togglePin(pinned))

/**
 * The actions one level-1 category row offers: 追加二级 / 改名 / 停用|整组启用 / 删除 / 置顶. A disabled
 * group offers 整组启用 (the existing `EnableCategoryGroup`, which reactivates the group AND its
 * children) instead of a plain single-row 启用 — exactly the P8 body's own C-8 decision.
 */
internal fun higCatalogGroupActions(
    active: Boolean,
    pinned: Boolean,
): List<HigCatalogAction> =
    listOf(
        appendChild(),
        rename(),
        if (active) {
            toggleActive(active = true)
        } else {
            HigCatalogAction(HigCatalogActionKind.ENABLE_GROUP, HIG_CATALOG_ACTION_ENABLE_GROUP)
        },
        delete(),
        togglePin(pinned),
    )

/** The actions one level-2 category row offers: 改名 / 停用|启用 / 删除 / 置顶. */
internal fun higCatalogLeafActions(
    active: Boolean,
    pinned: Boolean,
): List<HigCatalogAction> = listOf(rename(), toggleActive(active), delete(), togglePin(pinned))

/** The actions one tag/merchant row offers: 改名 / 停用|启用 / 删除 (a tombstoned item offers none). */
internal fun higCatalogItemActions(active: Boolean): List<HigCatalogAction> = listOf(rename(), toggleActive(active), delete())

/**
 * The visible title of one tag/merchant row: the P8 body's `item.name` plus its own 「 已停用」 suffix
 * (r1 P2-1 — the parenthesised 「（已停用）」 belongs to the SEARCH surface, not to this management face).
 * Pure, so the verbatim suffix is asserted without a composition.
 */
internal fun higCatalogItemTitle(
    name: String,
    active: Boolean,
): String = name + if (active) "" else HIG_CATALOG_DISABLED_SUFFIX

/** The visible title of one account row and the exact (masked) balance beside it. */
internal data class HigCatalogAccountLines(
    val title: String,
    val value: String,
)

/**
 * One account row's two strings. The title is the P8 body's `名称（类型）` over its 已停用 suffix; the
 * value is the P8 body's code-first exact amount through [higMaskedAmount] (D-S4-3-5) — the projection
 * never re-derives the amount, so the two design families cannot disagree about a balance.
 */
internal fun higCatalogAccountLines(
    account: ManageableAccountView,
    balance: AccountCurrencyBalance?,
    masked: Boolean,
): HigCatalogAccountLines {
    val currency = balance?.currency ?: account.currency
    val amount = balance?.displayMinorUnits ?: 0L
    return HigCatalogAccountLines(
        title = "${account.name}（${accountKindText(account.kind)}）" + if (account.active) "" else HIG_CATALOG_DISABLED_SUFFIX,
        value = higMaskedAmount("${currency.code} ${formatMinorUnits(amount, currency.precision)}", masked),
    )
}

/**
 * The §10.7 HIG face of the 账户与分类管理 route: the three sections the P8 body renders (账户 /
 * 支出与收入分类 / 标签与商家) over the SAME snapshot × balances × authority, with each row's existing
 * actions carried by the §9.21 row menu ([HigActionMenu]) instead of a row of text keys.
 *
 * Every action is an EXISTING [P503UiEvent] with its existing arguments (D-S4-3-6: 只承载既有动作，不新增),
 * including the disabled-item actions the P8 body already kept, the C-8 整组启用 shape and the
 * tombstoned read-only audit block (no action at all). No form is re-implemented: the existing
 * `CatalogDialogHost` is mounted by the host next to this face, so every dialog keeps its exact fields,
 * gates and `onSubmit` path.
 *
 * The one display change is the task book's: the account balance passes [higMaskedAmount] (D-S4-3-5).
 * The scroll state is hoisted like the P8 body's, so the returning account flow restores the same row.
 */
@Composable
internal fun HigCatalogManagementScreen(
    state: P503AppState.OverviewEmpty,
    onEvent: (P503UiEvent) -> Unit,
    onRefresh: () -> Unit = {},
    tagMerchantAuthority: TagMerchantAuthority? = null,
    registerListScroll: ((ScrollState) -> Unit)? = null,
    restoreScrollTo: ListScrollPosition? = null,
    onScrollRestored: () -> Unit = {},
) {
    val tokens = LocalUiTokens.current
    val masked = LocalAmountMask.current
    val profile = LocalUiPresentationProfile.current
    val managementRouteActive = accountsCatalogManagementRouteActive(profile, state.catalogManagementSurface)
    val scrollState = rememberScrollState()
    LaunchedEffect(registerListScroll) { registerListScroll?.invoke(scrollState) }
    LaunchedEffect(restoreScrollTo) {
        val pendingRestore = restoreScrollTo
        if (pendingRestore != null) {
            runCatching { scrollState.scrollTo(pendingRestore.firstVisibleItemScrollOffset) }
            onScrollRestored()
        }
    }
    val snapshot = state.catalogSnapshot
    Column(modifier = Modifier.fillMaxSize().background(tokens.grouped)) {
        Row(modifier = Modifier.fillMaxWidth().padding(end = tokens.spacing.s16), verticalAlignment = Alignment.CenterVertically) {
            HigLargeTitle(
                title = catalogManagementScreenTitle(profile, managementRouteActive),
                modifier = Modifier.weight(1f),
            )
            if (managementRouteActive) {
                // The route's own 返回 (the system Back closes the same route in the reducer).
                HigButton(
                    text = HIG_SMALL_PAGE_BACK,
                    onClick = { onEvent(P503UiEvent.CloseCatalogManagement) },
                    variant = HigButtonVariant.Plain,
                    size = HigButtonSize.Medium,
                )
            }
            HigButton(
                text = HIG_CATALOG_REFRESH,
                onClick = onRefresh,
                variant = HigButtonVariant.Plain,
                size = HigButtonSize.Medium,
            )
        }
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(bottom = tokens.spacing.s24),
        ) {
            HigCatalogLedgerIdentity(ledgerId = state.state.ledgerId)
            state.catalogNotice?.let { notice ->
                HigCatalogNotice(message = notice.message, error = notice.error) {
                    onEvent(P503UiEvent.DismissCatalogNotice)
                }
            }
            if (snapshot == null) {
                Text(
                    text = HIG_CATALOG_LOADING_TEXT,
                    style = tokens.type.footnote,
                    color = tokens.label2,
                    modifier = Modifier.padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8),
                )
                return@Column
            }
            HigCatalogAccountSection(
                accounts = snapshot.manageableAccounts,
                balances = state.state.balances,
                pinnedTargets = state.pinnedTargets,
                ledgerId = state.state.ledgerId,
                masked = masked,
                onEvent = onEvent,
            )
            HigCatalogCategoriesSection(
                categories = snapshot.categories,
                kind = CategoryKind.EXPENSE,
                title = HIG_CATALOG_EXPENSE_SECTION,
                pinnedTargets = state.pinnedTargets,
                ledgerId = state.state.ledgerId,
                onEvent = onEvent,
            )
            HigCatalogCategoriesSection(
                categories = snapshot.categories,
                kind = CategoryKind.INCOME,
                title = HIG_CATALOG_INCOME_SECTION,
                pinnedTargets = state.pinnedTargets,
                ledgerId = state.state.ledgerId,
                onEvent = onEvent,
            )
            HigCatalogTagMerchantSections(authority = tagMerchantAuthority, onEvent = onEvent)
        }
    }
}

/** The read-only active-ledger disclosure, its honest disabled switch key and the frozen suffix. */
@Composable
private fun HigCatalogLedgerIdentity(ledgerId: LedgerId) {
    val tokens = LocalUiTokens.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = catalogLedgerIdentityText(ledgerId),
            style = tokens.type.footnote,
            color = tokens.label2,
            modifier =
                Modifier.weight(1f).semantics {
                    contentDescription = catalogLedgerIdentityContentDescription(ledgerId)
                },
        )
        HigButton(
            text = CATALOG_SWITCH_LEDGER_BUTTON_TEXT,
            onClick = {},
            variant = HigButtonVariant.Gray,
            size = HigButtonSize.Small,
            enabled = CATALOG_SWITCH_LEDGER_ENABLED,
            modifier = Modifier.semantics { contentDescription = CATALOG_SWITCH_LEDGER_CONTENT_DESCRIPTION },
        )
        Text(text = CATALOG_SWITCH_LEDGER_HONEST_SUFFIX_TEXT, style = tokens.type.footnote, color = tokens.label2)
    }
}

/** §9.21's notice shape for the catalog notice: the message plus the existing 知道了 dismissal. */
@Composable
private fun HigCatalogNotice(
    message: String,
    error: Boolean,
    onDismiss: () -> Unit,
) {
    val tokens = LocalUiTokens.current
    Column(Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8)) {
        Text(
            text = message,
            style = tokens.type.footnote,
            color = if (error) tokens.negativeInk else tokens.tintInk,
            modifier = Modifier.semantics { contentDescription = message },
        )
        Spacer(Modifier.height(tokens.spacing.s8))
        HigButton(
            text = HIG_CATALOG_DISMISS,
            onClick = onDismiss,
            variant = HigButtonVariant.Gray,
            size = HigButtonSize.Small,
        )
    }
}

/** One section: its title, its existing create key and its grouped rows. */
@Composable
private fun HigCatalogSection(
    title: String,
    createLabel: String,
    onCreate: () -> Unit,
    emptyText: String?,
    content: @Composable () -> Unit,
) {
    val tokens = LocalUiTokens.current
    Column(Modifier.fillMaxWidth().padding(top = tokens.spacing.s16)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = title, style = tokens.type.headline, color = tokens.label, modifier = Modifier.weight(1f))
            HigButton(
                text = createLabel,
                onClick = onCreate,
                variant = HigButtonVariant.Tinted,
                size = HigButtonSize.Medium,
                modifier = Modifier.semantics { contentDescription = createLabel },
            )
        }
        if (emptyText != null) {
            Text(
                text = emptyText,
                style = tokens.type.footnote,
                color = tokens.label2,
                modifier = Modifier.padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8),
            )
        }
        content()
    }
}

/** The 账户 section: every manageable account with its exact balance and its three existing actions. */
@Composable
private fun HigCatalogAccountSection(
    accounts: List<ManageableAccountView>,
    balances: List<AccountCurrencyBalance>,
    pinnedTargets: Set<EntryPinTarget>,
    ledgerId: LedgerId,
    masked: Boolean,
    onEvent: (P503UiEvent) -> Unit,
) {
    val balancesById = balances.associateBy { balance -> balance.accountId }
    HigCatalogSection(
        title = HIG_CATALOG_ACCOUNTS_SECTION,
        createLabel = HIG_CATALOG_CREATE_ACCOUNT,
        onCreate = { onEvent(P503UiEvent.OpenAccountCreateDialog()) },
        emptyText = if (accounts.isEmpty()) HIG_CATALOG_EMPTY_ACCOUNTS else null,
    ) {
        if (accounts.isEmpty()) return@HigCatalogSection
        val tokens = LocalUiTokens.current
        HigGroupedList(flush = true) {
            accounts.forEachIndexed { index, account ->
                val lines = higCatalogAccountLines(account, balancesById[account.accountId], masked)
                val pinned = EntryPinTarget.AccountTarget(ledgerId, account.accountId) in pinnedTargets
                HigRow(
                    title = lines.title,
                    value = lines.value,
                    showDivider = false,
                )
                HigCatalogRowActions(
                    actions = higCatalogAccountActions(account.active, pinned),
                    title = lines.title,
                    onAction = { action -> higCatalogAccountEvent(action, account, pinned, ledgerId, onEvent) },
                )
                if (index < accounts.lastIndex) {
                    HorizontalDivider(thickness = 1.dp, color = tokens.separator, modifier = Modifier.padding(start = tokens.spacing.s16))
                }
            }
        }
    }
}

/** The category sections: one per kind, with the level-1 groups and their level-2 children. */
@Composable
private fun HigCatalogCategoriesSection(
    categories: List<CategoryTreeView>,
    kind: CategoryKind,
    title: String,
    pinnedTargets: Set<EntryPinTarget>,
    ledgerId: LedgerId,
    onEvent: (P503UiEvent) -> Unit,
) {
    val groups = categories.filter { category -> category.kind == kind && category.parentId == null }
    val childrenByParent =
        categories
            .filter { category -> category.kind == kind && category.parentId != null }
            .groupBy { category -> checkNotNull(category.parentId) }
    HigCatalogSection(
        title = title,
        createLabel = HIG_CATALOG_CREATE_GROUP,
        onCreate = { onEvent(P503UiEvent.OpenCategoryGroupDialog(kind)) },
        emptyText = null,
    ) {
        if (groups.isEmpty()) return@HigCatalogSection
        HigGroupedList(flush = true) {
            groups.forEach { group ->
                val pinned = EntryPinTarget.CategoryTarget(ledgerId, group.categoryId) in pinnedTargets
                HigRow(
                    title = group.name + if (group.active) "" else HIG_CATALOG_DISABLED_SUFFIX,
                    showDivider = false,
                )
                HigCatalogRowActions(
                    actions = higCatalogGroupActions(group.active, pinned),
                    title = group.name,
                    onAction = { action -> higCatalogGroupEvent(action, group, pinned, ledgerId, onEvent) },
                )
                childrenByParent[group.categoryId].orEmpty().forEach { child ->
                    val childPinned = EntryPinTarget.CategoryTarget(ledgerId, child.categoryId) in pinnedTargets
                    // D-024: level-2 names are disambiguated by their "一级 / 二级" path.
                    HigRow(
                        title = "${group.name} / ${child.name}" + if (child.active) "" else HIG_CATALOG_DISABLED_SUFFIX,
                        showDivider = false,
                    )
                    HigCatalogRowActions(
                        actions = higCatalogLeafActions(child.active, childPinned),
                        title = child.name,
                        onAction = { action -> higCatalogLeafEvent(action, child, childPinned, ledgerId, onEvent) },
                    )
                }
            }
        }
    }
}

/** The tag/merchant sections: the live items' actions plus the read-only tombstone audit block. */
@Composable
private fun HigCatalogTagMerchantSections(
    authority: TagMerchantAuthority?,
    onEvent: (P503UiEvent) -> Unit,
) {
    if (authority == null) {
        val tokens = LocalUiTokens.current
        // r1 P2-2: the P8 body paints the 「标签与商家」 card title BEFORE its not-yet-loaded sentence, so an
        // unlanded authority still says which section is missing instead of dropping the section name.
        Column(Modifier.fillMaxWidth().padding(top = tokens.spacing.s16)) {
            Text(
                text = HIG_CATALOG_TAG_MERCHANT_SECTION,
                style = tokens.type.headline,
                color = tokens.label,
                modifier = Modifier.padding(horizontal = tokens.spacing.s16),
            )
            Text(
                text = HIG_CATALOG_TAG_MERCHANT_LOADING_TEXT,
                style = tokens.type.footnote,
                color = tokens.label2,
                modifier = Modifier.padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8),
            )
        }
        return
    }
    HigCatalogItemsSection(
        title = HIG_CATALOG_TAGS_SECTION,
        createLabel = HIG_CATALOG_CREATE_TAG,
        items = authority.tags,
        onCreate = { onEvent(P503UiEvent.OpenTagCreateDialog) },
        onRename = { item -> onEvent(P503UiEvent.OpenTagRenameDialog(item.id, item.name)) },
        onToggleActive = { item -> onEvent(P503UiEvent.ManageTagActive(item.id, active = !item.active)) },
        onDelete = { item -> onEvent(P503UiEvent.OpenTagDeleteDialog(item.id, item.name)) },
    )
    HigCatalogItemsSection(
        title = HIG_CATALOG_MERCHANTS_SECTION,
        createLabel = HIG_CATALOG_CREATE_MERCHANT,
        items = authority.merchants,
        onCreate = { onEvent(P503UiEvent.OpenMerchantCreateDialog) },
        onRename = { item -> onEvent(P503UiEvent.OpenMerchantRenameDialog(item.id, item.name)) },
        onToggleActive = { item -> onEvent(P503UiEvent.ManageMerchantActive(item.id, active = !item.active)) },
        onDelete = { item -> onEvent(P503UiEvent.OpenMerchantDeleteDialog(item.id, item.name)) },
    )
}

/** One tag/merchant section: its live items' existing actions and the tombstoned audit block. */
@Composable
private fun HigCatalogItemsSection(
    title: String,
    createLabel: String,
    items: List<CatalogItem>,
    onCreate: () -> Unit,
    onRename: (CatalogItem) -> Unit,
    onToggleActive: (CatalogItem) -> Unit,
    onDelete: (CatalogItem) -> Unit,
) {
    val tokens = LocalUiTokens.current
    val live = tagMerchantLiveItems(items)
    val tombstoned = tagMerchantAuditItems(items)
    HigCatalogSection(
        title = title,
        createLabel = createLabel,
        onCreate = onCreate,
        emptyText = if (live.isEmpty() && tombstoned.isEmpty()) HIG_CATALOG_EMPTY_ITEMS else null,
    ) {
        if (live.isNotEmpty()) {
            HigGroupedList(flush = true) {
                live.forEach { item ->
                    HigRow(
                        title = higCatalogItemTitle(item.name, item.active),
                        showDivider = false,
                    )
                    HigCatalogRowActions(
                        actions = higCatalogItemActions(item.active),
                        title = item.name,
                        onAction = { action ->
                            when (action.kind) {
                                HigCatalogActionKind.RENAME -> onRename(item)
                                HigCatalogActionKind.TOGGLE_ACTIVE -> onToggleActive(item)
                                HigCatalogActionKind.DELETE -> onDelete(item)
                                else -> Unit
                            }
                        },
                    )
                }
            }
        }
        if (tombstoned.isNotEmpty()) {
            Text(
                text = HIG_CATALOG_AUDIT_BLOCK_TITLE,
                style = tokens.type.footnote,
                color = tokens.label2,
                modifier = Modifier.padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s4),
            )
            // The read-only tombstone audit block (open item 11): visible for audit, never actionable —
            // no rename/disable/delete affordance exists on these rows, not even a menu.
            HigGroupedList(flush = true) {
                tombstoned.forEachIndexed { index, item ->
                    HigRow(
                        title = item.name + "（已删除）",
                        showDivider = index < tombstoned.lastIndex,
                    )
                }
            }
        }
    }
}

/** The row's §9.21 menu, built from a pure action projection; an empty list paints no trigger. */
@Composable
private fun HigCatalogRowActions(
    actions: List<HigCatalogAction>,
    title: String,
    onAction: (HigCatalogAction) -> Unit,
) {
    val tokens = LocalUiTokens.current
    HigActionMenu(
        items =
            actions.map { action ->
                HigActionMenuItem(
                    label = action.label,
                    onClick = { onAction(action) },
                    destructive = action.kind == HigCatalogActionKind.DELETE,
                )
            },
        title = title,
        modifier = Modifier.padding(horizontal = tokens.spacing.s16),
    )
}

/** Resolves one account-row action to its EXISTING event and its existing arguments. */
private fun higCatalogAccountEvent(
    action: HigCatalogAction,
    account: ManageableAccountView,
    pinned: Boolean,
    ledgerId: LedgerId,
    onEvent: (P503UiEvent) -> Unit,
) {
    when (action.kind) {
        HigCatalogActionKind.RENAME -> onEvent(P503UiEvent.OpenAccountRenameDialog(account.accountId, account.name))
        HigCatalogActionKind.TOGGLE_ACTIVE -> onEvent(P503UiEvent.ManageAccountActive(account.accountId, active = !account.active))
        HigCatalogActionKind.TOGGLE_PIN ->
            onEvent(
                P503UiEvent.TogglePin(
                    EntryPinTarget.AccountTarget(ledgerId, account.accountId),
                    pinned = !pinned,
                ),
            )
        else -> Unit
    }
}

/** Resolves one level-1 category action to its EXISTING event (C-8's 整组启用 included). */
private fun higCatalogGroupEvent(
    action: HigCatalogAction,
    group: CategoryTreeView,
    pinned: Boolean,
    ledgerId: LedgerId,
    onEvent: (P503UiEvent) -> Unit,
) {
    when (action.kind) {
        HigCatalogActionKind.APPEND_CHILD -> onEvent(P503UiEvent.OpenCategoryAppendChildDialog(group.categoryId))
        HigCatalogActionKind.RENAME -> onEvent(P503UiEvent.OpenCategoryRenameDialog(group.categoryId, group.name))
        HigCatalogActionKind.TOGGLE_ACTIVE -> onEvent(P503UiEvent.ManageCategoryActive(group.categoryId, active = false))
        HigCatalogActionKind.ENABLE_GROUP -> onEvent(P503UiEvent.EnableCategoryGroup(group.categoryId))
        HigCatalogActionKind.DELETE -> onEvent(P503UiEvent.OpenCategoryDeleteDialog(group.categoryId))
        HigCatalogActionKind.TOGGLE_PIN ->
            onEvent(
                P503UiEvent.TogglePin(
                    EntryPinTarget.CategoryTarget(ledgerId, group.categoryId),
                    pinned = !pinned,
                ),
            )
    }
}

/** Resolves one level-2 category action to its EXISTING event. */
private fun higCatalogLeafEvent(
    action: HigCatalogAction,
    child: CategoryTreeView,
    pinned: Boolean,
    ledgerId: LedgerId,
    onEvent: (P503UiEvent) -> Unit,
) {
    when (action.kind) {
        HigCatalogActionKind.RENAME -> onEvent(P503UiEvent.OpenCategoryRenameDialog(child.categoryId, child.name))
        HigCatalogActionKind.TOGGLE_ACTIVE -> onEvent(P503UiEvent.ManageCategoryActive(child.categoryId, active = !child.active))
        HigCatalogActionKind.DELETE -> onEvent(P503UiEvent.OpenCategoryDeleteDialog(child.categoryId))
        HigCatalogActionKind.TOGGLE_PIN ->
            onEvent(
                P503UiEvent.TogglePin(
                    EntryPinTarget.CategoryTarget(ledgerId, child.categoryId),
                    pinned = !pinned,
                ),
            )
        else -> Unit
    }
}
