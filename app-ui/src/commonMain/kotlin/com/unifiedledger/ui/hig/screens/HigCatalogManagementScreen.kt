package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.AccountCurrencyBalance
import com.unifiedledger.application.CategoryTreeView
import com.unifiedledger.application.EntryPinTarget
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.application.TagMerchantAuthority
import com.unifiedledger.domain.CatalogItem
import com.unifiedledger.domain.CategoryKind
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.ListScrollPosition
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalUiPresentationProfile
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.P503Tab
import com.unifiedledger.ui.P503UiEvent
import com.unifiedledger.ui.accountKindText
import com.unifiedledger.ui.accountsCatalogManagementRouteActive
import com.unifiedledger.ui.catalogLedgerIdentityContentDescription
import com.unifiedledger.ui.catalogLedgerIdentityText
import com.unifiedledger.ui.catalogManagementScreenTitle
import com.unifiedledger.ui.components.hig.HIG_ACTION_MENU_TRIGGER
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.components.hig.higTopBarBackText
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.higShellBackLabel
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_CARD_RADIUS
import com.unifiedledger.ui.miuix.MIUIX_SECTION_INSET
import com.unifiedledger.ui.tagMerchantAuditItems
import com.unifiedledger.ui.tagMerchantLiveItems
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.More
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
internal const val HIG_CATALOG_EMPTY_EXPENSE_CATEGORIES: String = "还没有支出分类。"
internal const val HIG_CATALOG_EMPTY_INCOME_CATEGORIES: String = "还没有收入分类。"
internal const val HIG_CATALOG_EMPTY_ITEMS: String = "还没有任何条目。"

/** D-375 第 13 条：加载文案只陈述状态，不写操作说明（与账户页的「正在读取目录…」同句）. */
internal const val HIG_CATALOG_LOADING_TEXT: String = "正在读取目录…"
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

/** The 返回 row's own inset (the page's outer margin) and the row-title inset inside a card. */
private val HIG_CATALOG_ROW_INSET = 16.dp

/** The expanded action menu's indent: it sits under the row's title, not under its edge. */
private val HIG_CATALOG_MENU_INSET = 32.dp

/** The 44dp minimum touch height of the page's text buttons (the repo's lower-bound convention). */
private val HIG_CATALOG_TEXT_BUTTON_MIN_TOUCH = 44.dp

/** The row-end ⋯ glyph size: 20 — the row's own icon, between the 18 menu glyph and the 24 toolbar one. */
private val HIG_CATALOG_MORE_ICON = 20.dp

/** The row-end button's minimum box: 44 square, so the trigger clears the smallest touch target. */
private val HIG_CATALOG_MORE_TOUCH = 44.dp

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

/**
 * The 返回 row's label: `‹ 账户`, i.e. the accounts tab's §10.1 title under the same `‹ ` prefix every
 * pushed HIG page uses ([higTopBarBackText] over [higShellBackLabel]). Pure, so the two words are
 * asserted without a composition, and no second phrasing of 「返回」 is introduced.
 */
internal fun higCatalogManagementBackText(): String = higTopBarBackText(higShellBackLabel(P503Tab.ACCOUNTS))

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
 * actions carried by the row's own ⋯ menu instead of a row of text keys.
 *
 * Every action is an EXISTING [P503UiEvent] with its existing arguments (D-S4-3-6: 只承载既有动作，不新增),
 * including the disabled-item actions the P8 body already kept, the C-8 整组启用 shape and the
 * tombstoned read-only audit block (no action at all). No form is re-implemented: the existing
 * `CatalogDialogHost` is mounted by the host next to this face, so every dialog keeps its exact fields,
 * gates and `onSubmit` path.
 *
 * 2026-12-11 界面修订（D-375 第 3、6、13 条）：this page now wears the batch-1 family — no toolbar, the
 * large title in the content, one group header + one card per section, the 刷新目录 and 返回 keys as the
 * page's own text rows, and the row actions behind a ⋯ trigger. 未实现功能的占位入口整行不显示
 * (D-375 第 13 条), so the read-only ledger line keeps the ledger ID and drops the 切换账本 placeholder
 * and its 「（多账本未启用）」 suffix the P8 body still paints.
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
    val title = catalogManagementScreenTitle(profile, managementRouteActive)
    // 作为全屏推入页渲染（壳层 chrome 隐藏）：自己处理状态栏/导航栏留白，只保留一条固定顶栏
    // （返回 + 标题 + 刷新），正文在顶栏与导航栏之间滚动并由视口自然裁切。
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                .navigationBarsPadding(),
    ) {
        // 顶栏：铺页面底色、独立不透明，位于状态栏下方。
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(MiuixTheme.colorScheme.surface)
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .height(56.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_SECTION_INSET),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // The route's own 返回 (the system Back closes the same route in the reducer).
                HigCatalogTextButton(
                    text = higCatalogManagementBackText(),
                    onClick = { onEvent(P503UiEvent.CloseCatalogManagement) },
                )
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.body1,
                    color = MiuixTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                HigCatalogTextButton(text = HIG_CATALOG_REFRESH, onClick = onRefresh)
            }
        }
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clipToBounds()
                    .verticalScroll(scrollState),
        ) {
            HigCatalogLedgerIdentity(ledgerId = state.state.ledgerId)
            state.catalogNotice?.let { notice ->
                HigCatalogNotice(message = notice.message, error = notice.error) {
                    onEvent(P503UiEvent.DismissCatalogNotice)
                }
            }
            if (snapshot == null) {
                HigCatalogStateLine(text = HIG_CATALOG_LOADING_TEXT)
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
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * The read-only active-ledger disclosure: the same 账本： line as the home tab, with no trigger beside it.
 * D-375 第 13 条 removed the honest-but-placeholder 切换账本 entry and its 「（多账本未启用）」 suffix —
 * an unimplemented feature keeps no row at all, and the P8 body (which this batch does not touch) is the
 * only face that still paints them.
 */
@Composable
private fun HigCatalogLedgerIdentity(ledgerId: LedgerId) {
    Text(
        text = catalogLedgerIdentityText(ledgerId),
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = MIUIX_SECTION_INSET)
                .semantics { contentDescription = catalogLedgerIdentityContentDescription(ledgerId) },
    )
}

/**
 * The catalog notice in the family's shape: one card, the message in `body2`, the existing 知道了 key as a
 * text button on the card's third line. 错误用 `error`，正常用 `onSurfaceContainerVariant`；the sentence is
 * the state the host reported and never an instruction (D-375 第 13 条).
 */
@Composable
private fun HigCatalogNotice(
    message: String,
    error: Boolean,
    onDismiss: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET, vertical = 4.dp),
        cornerRadius = MIUIX_CARD_RADIUS,
        insideMargin = PaddingValues(0.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = HIG_CATALOG_ROW_INSET, vertical = 12.dp)) {
            Text(
                text = message,
                style = MiuixTheme.textStyles.body2,
                color = if (error) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceContainerVariant,
                modifier = Modifier.semantics { contentDescription = message },
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                HigCatalogTextButton(text = HIG_CATALOG_DISMISS, onClick = onDismiss)
            }
        }
    }
}

/** A state sentence (loading / empty) under a section header: `body2`, the summary ink, no button. */
@Composable
private fun HigCatalogStateLine(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_SECTION_INSET, vertical = 4.dp),
    )
}

/**
 * The page's one text-button shape: a borderless `body2` label in `primary`, 44 high so it is a real
 * touch target. It replaces both `HigButton` (the old pill) and the M3 text button on this page, and it is
 * the only affordance the header rows and the notice carry.
 */
@Composable
private fun HigCatalogTextButton(
    text: String,
    onClick: () -> Unit,
) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.primary,
        modifier =
            Modifier
                .heightIn(min = HIG_CATALOG_TEXT_BUTTON_MIN_TOUCH)
                .clickable(onClickLabel = text, role = Role.Button, onClick = onClick)
                .padding(end = 4.dp),
    )
}

/**
 * One section's group header: the title outside the card (小字灰色), the section's create key on the right
 * as the same borderless `primary` text button. The header carries no card fill — the card comes below it
 * ([HigCatalogCard]), exactly like the accounts page's groups.
 */
@Composable
private fun HigCatalogSectionHeader(
    title: String,
    createLabel: String? = null,
    onCreate: (() -> Unit)? = null,
    emptyText: String? = null,
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = MIUIX_SECTION_INSET, end = MIUIX_SECTION_INSET, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.weight(1f),
            )
            if (createLabel != null && onCreate != null) {
                HigCatalogTextButton(text = createLabel, onClick = onCreate)
            }
        }
        if (emptyText != null) {
            HigCatalogStateLine(text = emptyText)
        }
    }
}

/** The section's one card: radius 16, 12 side inset, no inner margin (each row brings its own 16). */
@Composable
private fun HigCatalogCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
        cornerRadius = MIUIX_CARD_RADIUS,
        insideMargin = PaddingValues(0.dp),
        content = content,
    )
}

/** The 0.5 divider between two rows of one card. */
@Composable
private fun HigCatalogDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = HIG_CATALOG_ROW_INSET),
        thickness = 0.5.dp,
        color = MiuixTheme.colorScheme.dividerLine,
    )
}

/**
 * One card row with its actions behind the ⋯ trigger: the row itself is not clickable (`onClick = null`),
 * the trigger toggles the action lines that expand under the row inside the same card. Every action line
 * dispatches the SAME event the P8 body's text key dispatched and closes the menu again.
 */
@Composable
private fun HigCatalogMenuRow(
    title: String,
    summary: String?,
    actions: List<HigCatalogAction>,
    onAction: (HigCatalogAction) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        BasicComponent(
            title = title,
            summary = summary,
            titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
            summaryColor = BasicComponentDefaults.summaryColor(color = MiuixTheme.colorScheme.onSurfaceVariantSummary),
            onClick = null,
            endActions = {
                HigCatalogMoreButton(
                    expanded = expanded,
                    onToggle = { expanded = !expanded },
                )
            },
        )
        if (expanded) {
            actions.forEachIndexed { index, action ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = HIG_CATALOG_MENU_INSET),
                        thickness = 0.5.dp,
                        color = MiuixTheme.colorScheme.dividerLine,
                    )
                }
                HigCatalogMenuLine(
                    action = action,
                    onClick = {
                        expanded = false
                        onAction(action)
                    },
                )
            }
        }
    }
}

/**
 * The row-end trigger: an icon-only button (the family's ⋯ glyph, `contentDescription` = 更多操作) whose
 * open state is painted by switching the glyph to `primary`. It replaces the old full-width text trigger;
 * the actions it opens are the ones the previous row menu carried.
 */
@Composable
private fun HigCatalogMoreButton(
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    IconButton(
        onClick = onToggle,
        minWidth = HIG_CATALOG_MORE_TOUCH,
        minHeight = HIG_CATALOG_MORE_TOUCH,
    ) {
        Icon(
            imageVector = MiuixIcons.More,
            contentDescription = HIG_ACTION_MENU_TRIGGER,
            tint = if (expanded) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantActions,
            modifier = Modifier.size(HIG_CATALOG_MORE_ICON),
        )
    }
}

/**
 * One action line of an expanded row menu: the P8 word on the `body1` role, indented under the row's title,
 * `error` for the destructive action of the group and `onBackground` for the rest.
 */
@Composable
private fun HigCatalogMenuLine(
    action: HigCatalogAction,
    onClick: () -> Unit,
) {
    BasicComponent(
        onClick = onClick,
        onClickLabel = action.label,
        insideMargin = PaddingValues(start = HIG_CATALOG_MENU_INSET, end = HIG_CATALOG_ROW_INSET, top = 4.dp, bottom = 4.dp),
    ) {
        Text(
            text = action.label,
            style = MiuixTheme.textStyles.body1,
            color = if (action.kind == HigCatalogActionKind.DELETE) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onBackground,
        )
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
    HigCatalogSectionHeader(
        title = HIG_CATALOG_ACCOUNTS_SECTION,
        createLabel = HIG_CATALOG_CREATE_ACCOUNT,
        onCreate = { onEvent(P503UiEvent.OpenAccountCreateDialog()) },
        emptyText = if (accounts.isEmpty()) HIG_CATALOG_EMPTY_ACCOUNTS else null,
    )
    if (accounts.isEmpty()) return
    HigCatalogCard {
        accounts.forEachIndexed { index, account ->
            if (index > 0) HigCatalogDivider()
            val lines = higCatalogAccountLines(account, balancesById[account.accountId], masked)
            val pinned = EntryPinTarget.AccountTarget(ledgerId, account.accountId) in pinnedTargets
            HigCatalogMenuRow(
                title = lines.title,
                summary = lines.value,
                actions = higCatalogAccountActions(account.active, pinned),
                onAction = { action -> higCatalogAccountEvent(action, account, pinned, ledgerId, onEvent) },
            )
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
    HigCatalogSectionHeader(
        title = title,
        createLabel = HIG_CATALOG_CREATE_GROUP,
        onCreate = { onEvent(P503UiEvent.OpenCategoryGroupDialog(kind)) },
        emptyText = if (groups.isEmpty()) higCatalogEmptyCategoriesText(kind) else null,
    )
    if (groups.isEmpty()) return
    // One flat row list per section: a level-1 group row followed by its level-2 children (D-024: the
    // children are disambiguated by their "一级 / 二级" path), so the card can insert its dividers by index.
    val rows =
        buildList {
            groups.forEach { group ->
                val pinned = EntryPinTarget.CategoryTarget(ledgerId, group.categoryId) in pinnedTargets
                add(
                    HigCatalogRow(
                        title = group.name + if (group.active) "" else HIG_CATALOG_DISABLED_SUFFIX,
                        actions = higCatalogGroupActions(group.active, pinned),
                        onAction = { action -> higCatalogGroupEvent(action, group, pinned, ledgerId, onEvent) },
                    ),
                )
                childrenByParent[group.categoryId].orEmpty().forEach { child ->
                    val childPinned = EntryPinTarget.CategoryTarget(ledgerId, child.categoryId) in pinnedTargets
                    add(
                        HigCatalogRow(
                            title = "${group.name} / ${child.name}" + if (child.active) "" else HIG_CATALOG_DISABLED_SUFFIX,
                            actions = higCatalogLeafActions(child.active, childPinned),
                            onAction = { action -> higCatalogLeafEvent(action, child, childPinned, ledgerId, onEvent) },
                        ),
                    )
                }
            }
        }
    HigCatalogCard {
        rows.forEachIndexed { index, row ->
            if (index > 0) HigCatalogDivider()
            HigCatalogMenuRow(
                title = row.title,
                summary = null,
                actions = row.actions,
                onAction = row.onAction,
            )
        }
    }
}

/** The concise empty-group line of one category kind under a loaded catalog. */
internal fun higCatalogEmptyCategoriesText(kind: CategoryKind): String =
    when (kind) {
        CategoryKind.EXPENSE -> HIG_CATALOG_EMPTY_EXPENSE_CATEGORIES
        CategoryKind.INCOME -> HIG_CATALOG_EMPTY_INCOME_CATEGORIES
    }

/** One card row of a section: its visible title and the action menu the row's ⋯ trigger expands. */
private data class HigCatalogRow(
    val title: String,
    val actions: List<HigCatalogAction>,
    val onAction: (HigCatalogAction) -> Unit,
)

/** The tag/merchant sections: the live items' actions plus the read-only tombstone audit block. */
@Composable
private fun HigCatalogTagMerchantSections(
    authority: TagMerchantAuthority?,
    onEvent: (P503UiEvent) -> Unit,
) {
    if (authority == null) {
        // r1 P2-2: the P8 body paints the 「标签与商家」 card title BEFORE its not-yet-loaded sentence, so an
        // unlanded authority still says which section is missing instead of dropping the section name.
        HigCatalogSectionHeader(title = HIG_CATALOG_TAG_MERCHANT_SECTION)
        HigCatalogStateLine(text = HIG_CATALOG_TAG_MERCHANT_LOADING_TEXT)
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
    val live = tagMerchantLiveItems(items)
    val tombstoned = tagMerchantAuditItems(items)
    HigCatalogSectionHeader(
        title = title,
        createLabel = createLabel,
        onCreate = onCreate,
        emptyText = if (live.isEmpty() && tombstoned.isEmpty()) HIG_CATALOG_EMPTY_ITEMS else null,
    )
    if (live.isNotEmpty()) {
        HigCatalogCard {
            live.forEachIndexed { index, item ->
                if (index > 0) HigCatalogDivider()
                HigCatalogMenuRow(
                    title = higCatalogItemTitle(item.name, item.active),
                    summary = null,
                    actions = higCatalogItemActions(item.active),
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
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = MIUIX_SECTION_INSET, end = MIUIX_SECTION_INSET, top = 12.dp, bottom = 6.dp),
        )
        // The read-only tombstone audit block (open item 11): visible for audit, never actionable —
        // no rename/disable/delete affordance exists on these rows, not even a ⋯ trigger.
        HigCatalogCard {
            tombstoned.forEachIndexed { index, item ->
                if (index > 0) HigCatalogDivider()
                BasicComponent(
                    title = item.name + "（已删除）",
                    titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                    onClick = null,
                    enabled = false,
                )
            }
        }
    }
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
