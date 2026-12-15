package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.AccountCurrencyBalance
import com.unifiedledger.application.ManageableAccountView
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.ListScrollPosition
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.P503UiEvent
import com.unifiedledger.ui.accountBalanceText
import com.unifiedledger.ui.accountKindText
import com.unifiedledger.ui.assetAccountGroups
import com.unifiedledger.ui.assetNetWorthBlocks
import com.unifiedledger.ui.catalogLoadFailureMessage
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.components.hig.summaryValueStyle
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.ledgerDisplayName
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_CARD_RADIUS
import com.unifiedledger.ui.miuix.MIUIX_SECTION_INSET
import com.unifiedledger.ui.miuix.MiuixNoticeLine
import com.unifiedledger.ui.miuix.MiuixNoticeTone
import com.unifiedledger.ui.miuix.MiuixTextKey
import com.unifiedledger.ui.theme.LocalUiTokens
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** §10.2 item 2: the page's large title. The toolbar title is the same frozen tab word (§9.2). */
internal const val HIG_ACCOUNTS_TITLE: String = "账户"

/** §10.2 items 4–7's group headers. 资产/负债/管理 are the §10.2 words; 借贷 is the §10.2 组头. */
internal const val HIG_ACCOUNTS_ASSETS_HEADER: String = "资产"
internal const val HIG_ACCOUNTS_LIABILITIES_HEADER: String = "负债"
internal const val HIG_ACCOUNTS_LENDING_HEADER: String = "借贷"
internal const val HIG_ACCOUNTS_MANAGEMENT_HEADER: String = "管理"

/**
 * §10.2 item 6: the placeholder rows of the 借贷 group. The lending-position page and a product source
 * for 借入 both belong to a later batch (§12.2 / plan appendix B), so the rows state the existing
 * honest dashes and stay inert — exactly the P8 card pair's 总借入/总借出 placeholders, never a
 * fabricated zero.
 *
 * S4-5a (spec §12.2): the 借贷头寸 row is now the page's entry — enabled only when the host passed an
 * open callback (an unwired graph keeps this inert placeholder, so no dead affordance appears), while
 * the 借入 side keeps its existing dash because no product source exists.
 */
internal const val HIG_ACCOUNTS_LENDING_POSITION_TITLE: String = "借贷头寸"
internal const val HIG_ACCOUNTS_LENDING_POSITION_SUBTITLE: String = "借出 — · 借入 —"

/** §10.2 item 6's disabled placeholder row of the (unimplemented) 借贷账户, §17 item 4's 暂未开放. */
internal const val HIG_ACCOUNTS_LENDING_ACCOUNT_TITLE: String = "借贷账户"
internal const val HIG_ACCOUNTS_LENDING_ACCOUNT_SUBTITLE: String = "暂未开放"

/** §10.2 item 7: the management row and its existing P8 subtitle (the catalog entry's own copy). */
internal const val HIG_ACCOUNTS_MANAGEMENT_TITLE: String = "账户与分类管理"
internal const val HIG_ACCOUNTS_MANAGEMENT_SUBTITLE: String = "新增、改名、停用、置顶、分类、标签与商家"

/** The existing empty/loading voice of the accounts surface (`P503CatalogManagementScreen`), verbatim. */
internal const val HIG_ACCOUNTS_EMPTY_TEXT: String = "还没有可管理的账户。"
internal const val HIG_ACCOUNTS_EMPTY_ASSETS_TEXT: String = "还没有资产账户。"
internal const val HIG_ACCOUNTS_EMPTY_LIABILITIES_TEXT: String = "还没有负债账户。"
internal const val HIG_ACCOUNTS_LOADING_TEXT: String = "正在读取目录…"
internal const val HIG_ACCOUNTS_RETRY_TEXT: String = "重试"

/** §9.9's 1dp separator inside the summary card (the §9.9 card's own hairline). */
private val HIG_ACCOUNTS_DIVIDER = 1.dp

/** §10.2 item 3's three summary words; 净资产 is the existing P8 net-worth label. */
internal const val HIG_ACCOUNTS_NET_WORTH_LABEL: String = "净资产"

/** The action a row resolves to; `NONE` is the inert placeholder shape (§9.6). */
internal enum class HigAccountsRowAction {
    OPEN_ACCOUNT_FLOW,
    OPEN_MANAGEMENT,

    /** S4-5a (spec §12.2): the 借贷 group's 借贷头寸 row opens the read-only lending-positions page. */
    OPEN_LENDING_POSITIONS,
    NONE,
}

/** §10.2's four groups IN ORDER (G1: 资产 → 负债 → 借贷 → 管理). */
internal enum class HigAccountsGroup {
    ASSETS,
    LIABILITIES,
    LENDING,
    MANAGEMENT,
}

/** One group: its header text, the optional group total (§10.2 items 4/5 only) and its rows. */
internal data class HigAccountsGroupView(
    val group: HigAccountsGroup,
    val header: String,
    val totalText: String?,
    val rows: List<HigAccountsRow>,
)

/** One row of one group: what it paints plus the ACTION the screen resolves (never a lambda). */
internal data class HigAccountsRow(
    val title: String,
    val subtitle: String?,
    val value: String?,
    val enabled: Boolean,
    val action: HigAccountsRowAction,
    val accountId: AccountId? = null,
)

/** One per-currency summary block of §10.2 item 3 (负债 already carries its negative sign). */
internal data class HigAccountsSummaryBlock(
    val currencyCode: String,
    val netWorthText: String,
    val assetText: String,
    val liabilityText: String,
)

/**
 * The whole §10.2 projection: the summary blocks, the four groups in order and the two empty states.
 * Pure over the SAME inputs the P8 region reads (`manageableAccounts` × `balances`), so the two design
 * families cannot disagree about an account or an amount (D-S3-3-2: no new 口径).
 */
internal data class HigAccountsPresentation(
    val summaryBlocks: List<HigAccountsSummaryBlock>,
    val groups: List<HigAccountsGroupView>,
    val showsLoading: Boolean,
    val showsEmptyAccounts: Boolean,
)

/**
 * The display negation of one group/summary amount. `Long.MIN_VALUE` cannot be negated exactly in a
 * `Long` (its magnitude is one past `Long.MAX_VALUE`), so that one end degrades to `Long.MAX_VALUE`:
 * the value stays NEGATIVE in sign and is off by one minor unit, which is a display-only approximation
 * (amounts are never written back) and is pinned by test. Every reachable amount negates exactly.
 */
internal fun higNegatedMinorUnits(
    minorUnits: Long,
): Long = if (minorUnits == Long.MIN_VALUE) Long.MAX_VALUE else -minorUnits

/** The unified amount-first text of the account rows and net-worth lines (`formatMinorUnits`). */
internal fun higAccountsAmountText(
    currency: CurrencyUnit,
    minorUnits: Long,
): String = "${formatMinorUnits(minorUnits, currency.precision)} ${currency.code}"

/**
 * One group total string: one entry per currency, never a merged single number (D-120). The amounts go
 * through [higMaskedAmount] HERE, at the one place they become text (r1 P1-2), so a masked ledger never
 * shows a plaintext group total beside its already-masked summary card and rows.
 */
internal fun higAccountsGroupTotalText(
    entries: List<Pair<CurrencyUnit, Long>>,
    masked: Boolean,
): String? =
    if (entries.isEmpty()) {
        null
    } else {
        entries.joinToString(" · ") { (currency, minorUnits) ->
            higMaskedAmount(higAccountsAmountText(currency, minorUnits), masked)
        }
    }

/**
 * The §10.2 projection.
 *
 * The summary blocks and the account rows come from the region's own pure folds
 * ([assetNetWorthBlocks] / [assetAccountGroups]), i.e. the balance row's currency else the account's
 * declared one and its display amount else 0 — the P8 口径, untouched. The one deliberate display
 * change is the task book's: 负债 shows with its negative sign (`higNegatedMinorUnits`), because the
 * §10.2 summary states 资产/负债 as the two signed halves of 净资产. Amounts are masked HERE, at the
 * one place they become text, so the visible string and the TalkBack sentence are the same value
 * (D-S3-3-7); the data, the exports and the projections keep the exact minor units.
 *
 * `accounts` empty is NOT the same as "no catalog": [showsLoading] is the caller's `snapshot == null`
 * fact, while an empty account list states the existing 还没有可管理的账户 line under a loaded catalog.
 *
 * [lendingPositionsWired] is the S4-5a entry's availability: the host resolves it by the presence of its
 * open callback, so a composition without that route keeps the §10.2 placeholder row inert instead of
 * painting a dead key.
 */
internal fun higAccountsPresentation(
    accounts: List<ManageableAccountView>,
    balances: List<AccountCurrencyBalance>,
    masked: Boolean,
    snapshotLoaded: Boolean,
    lendingPositionsWired: Boolean = false,
): HigAccountsPresentation {
    if (!snapshotLoaded) {
        return HigAccountsPresentation(
            summaryBlocks = emptyList(),
            groups = higAccountsGroups(),
            showsLoading = true,
            showsEmptyAccounts = false,
        )
    }
    val balancesByAccountId = balances.associateBy { balance -> balance.accountId }
    val blocks = assetNetWorthBlocks(accounts, balances)
    val groups = assetAccountGroups(accounts, balancesByAccountId)
    val assetRows =
        groups.assetRows.map { row ->
            HigAccountsRow(
                title = row.account.name + if (row.account.active) "" else " 已停用",
                subtitle = accountKindText(row.account.kind),
                value = higMaskedAmount(accountBalanceText(row.minorUnits, row.currency), masked),
                enabled = true,
                action = HigAccountsRowAction.OPEN_ACCOUNT_FLOW,
                accountId = row.account.accountId,
            )
        }
    val liabilityRows =
        groups.liabilityRows.map { row ->
            HigAccountsRow(
                title = row.account.name + if (row.account.active) "" else " 已停用",
                subtitle = accountKindText(row.account.kind),
                value = higMaskedAmount(accountBalanceText(row.minorUnits, row.currency), masked),
                enabled = true,
                action = HigAccountsRowAction.OPEN_ACCOUNT_FLOW,
                accountId = row.account.accountId,
            )
        }
    val summaryBlocks =
        blocks.map { block ->
            HigAccountsSummaryBlock(
                currencyCode = block.currency.code,
                netWorthText = higMaskedAmount(higAccountsAmountText(block.currency, block.netMinor), masked),
                assetText = higMaskedAmount(higAccountsAmountText(block.currency, block.assetMinor), masked),
                liabilityText =
                    higMaskedAmount(
                        higAccountsAmountText(block.currency, higNegatedMinorUnits(block.liabilityMinor)),
                        masked,
                    ),
            )
        }
    return HigAccountsPresentation(
        summaryBlocks = summaryBlocks,
        groups =
            higAccountsGroups(
                assetRows = assetRows,
                liabilityRows = liabilityRows,
                assetTotals = blocks.map { block -> block.currency to block.assetMinor },
                // r1 P2-1: the group header total follows the ROW口径 (the account row's signed display
                // amount, positive for a liability here), so a group never states −40.00 above a +40.00
                // row. Only the §10.2 summary card negates the liability total (task book D-S3-3-2).
                liabilityTotals = blocks.map { block -> block.currency to block.liabilityMinor },
                masked = masked,
                lendingPositionsWired = lendingPositionsWired,
            ),
        showsLoading = false,
        showsEmptyAccounts = accounts.isEmpty(),
    )
}

/**
 * The four groups of §10.2, always in this order and always all four (G1). 资产/负债 carry their group
 * total (per currency, never merged); 借贷 deliberately has none (§10.2 item 6) and 管理 is a single
 * navigation row. The 借贷头寸 row is the S4-5a entry and exists only while [lendingPositionsWired]
 * holds — otherwise it stays the inert placeholder §10.2 shipped, never a dead destination; the
 * 借贷账户 row is inert in both cases (§17 item 4's 暂未开放).
 */
internal fun higAccountsGroups(
    assetRows: List<HigAccountsRow> = emptyList(),
    liabilityRows: List<HigAccountsRow> = emptyList(),
    assetTotals: List<Pair<CurrencyUnit, Long>> = emptyList(),
    liabilityTotals: List<Pair<CurrencyUnit, Long>> = emptyList(),
    masked: Boolean = false,
    lendingPositionsWired: Boolean = false,
): List<HigAccountsGroupView> {
    val groups =
        listOf(
            HigAccountsGroupView(
                group = HigAccountsGroup.ASSETS,
                header = higAccountsGroupHeader(HIG_ACCOUNTS_ASSETS_HEADER, assetRows.size),
                totalText = higAccountsGroupTotalText(assetTotals, masked),
                rows = assetRows,
            ),
            HigAccountsGroupView(
                group = HigAccountsGroup.LIABILITIES,
                header = higAccountsGroupHeader(HIG_ACCOUNTS_LIABILITIES_HEADER, liabilityRows.size),
                totalText = higAccountsGroupTotalText(liabilityTotals, masked),
                rows = liabilityRows,
            ),
            HigAccountsGroupView(
                group = HigAccountsGroup.LENDING,
                header = HIG_ACCOUNTS_LENDING_HEADER,
                totalText = null,
                rows =
                    listOf(
                        HigAccountsRow(
                            title = HIG_ACCOUNTS_LENDING_POSITION_TITLE,
                            subtitle = HIG_ACCOUNTS_LENDING_POSITION_SUBTITLE,
                            value = null,
                            enabled = lendingPositionsWired,
                            action =
                                if (lendingPositionsWired) {
                                    HigAccountsRowAction.OPEN_LENDING_POSITIONS
                                } else {
                                    HigAccountsRowAction.NONE
                                },
                        ),
                    ),
            ),
            HigAccountsGroupView(
                group = HigAccountsGroup.MANAGEMENT,
                header = HIG_ACCOUNTS_MANAGEMENT_HEADER,
                totalText = null,
                rows =
                    listOf(
                        HigAccountsRow(
                            title = HIG_ACCOUNTS_MANAGEMENT_TITLE,
                            subtitle = HIG_ACCOUNTS_MANAGEMENT_SUBTITLE,
                            value = null,
                            enabled = true,
                            action = HigAccountsRowAction.OPEN_MANAGEMENT,
                        ),
                    ),
            ),
        )
    return groups
}

/** The group header of a counted group: the existing P8 「{组} · N 个账户」 form (no new copy). */
internal fun higAccountsGroupHeader(
    title: String,
    count: Int,
): String = "$title · $count 个账户"

/** The concise empty-group line under a loaded catalog (assets / liabilities only). */
internal fun higAccountsEmptyGroupText(group: HigAccountsGroup): String? =
    when (group) {
        HigAccountsGroup.ASSETS -> HIG_ACCOUNTS_EMPTY_ASSETS_TEXT
        HigAccountsGroup.LIABILITIES -> HIG_ACCOUNTS_EMPTY_LIABILITIES_TEXT
        HigAccountsGroup.LENDING,
        HigAccountsGroup.MANAGEMENT,
        -> null
    }

/**
 * The §10.2 accounts tab: the large title 「账户」 over the active ledger's display name
 * (`ledgerDisplayName`), the signed net-worth summary card, then the four groups
 * (资产 / 负债 / 借贷 / 管理).
 *
 * Data is the SAME snapshot × balances the P8 region reads; the only interactions are the existing ones
 * — an account row opens the account flow through the host's wired callback (an unwired host keeps the
 * read-only row, the P8 b2 shape), the management row dispatches `OpenCatalogManagement`, and the
 * toolbar ＋ (the shell's, D-S3-3-3) dispatches `OpenAccountCreateDialog`. S4-5a adds ONE route: the
 * 借贷 group's 借贷头寸 row calls [onOpenLendingPositions], and a null callback keeps it inert. The
 * screen itself owns no event and no write.
 *
 * The scroll state is hoisted HERE exactly like the P8 surface's: the host registers it (the sampler
 * source) and a returning account flow consumes its one-shot restore (返回保滚动位).
 */
@Composable
internal fun HigAccountsScreen(
    state: P503AppState.OverviewEmpty,
    onEvent: (P503UiEvent) -> Unit,
    modifier: Modifier = Modifier,
    onRefresh: () -> Unit = {},
    /** The diagnosed first-load failure (`notReady` / `snapshotNull` / ...); null while loading. */
    catalogLoadError: String? = null,
    onOpenAccountFlow: ((AccountId) -> Unit)? = null,
    onOpenLendingPositions: (() -> Unit)? = null,
    registerListScroll: ((ScrollState) -> Unit)? = null,
    sampleListScroll: (() -> ListScrollPosition?)? = null,
    restoreScrollTo: ListScrollPosition? = null,
    onScrollRestored: () -> Unit = {},
) {
    val tokens = LocalUiTokens.current
    val masked = LocalAmountMask.current
    val listScrollState = rememberScrollState()
    LaunchedEffect(registerListScroll) { registerListScroll?.invoke(listScrollState) }
    val pendingRestore = restoreScrollTo
    LaunchedEffect(pendingRestore) {
        if (pendingRestore != null) {
            runCatching { listScrollState.scrollTo(pendingRestore.firstVisibleItemScrollOffset) }
            onScrollRestored()
        }
    }
    val snapshot = state.catalogSnapshot
    val lendingPositionsWired = onOpenLendingPositions != null
    val presentation =
        remember(snapshot, state.state.balances, masked, lendingPositionsWired) {
            higAccountsPresentation(
                accounts = snapshot?.manageableAccounts.orEmpty(),
                balances = state.state.balances,
                masked = masked,
                snapshotLoaded = snapshot != null,
                lendingPositionsWired = lendingPositionsWired,
            )
        }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(listScrollState),
    ) {
        HigLargeTitle(title = HIG_ACCOUNTS_TITLE, subtitle = ledgerDisplayName(state.state.ledgerId))
        state.catalogNotice?.let { notice ->
            HigCatalogNotice(message = notice.message, error = notice.error) {
                onEvent(P503UiEvent.DismissCatalogNotice)
            }
        }
        if (presentation.showsLoading) {
            if (catalogLoadError != null) {
                // A failed first load is not an endless "正在读取": state the diagnosed reason and
                // offer the retry the empty loading line could never give.
                Text(
                    text = catalogLoadFailureMessage(catalogLoadError),
                    style = tokens.type.footnote,
                    color = tokens.negativeInk,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16),
                    horizontalArrangement = Arrangement.Start,
                ) {
                    MiuixTextKey(text = HIG_ACCOUNTS_RETRY_TEXT, onClick = onRefresh)
                }
            } else {
                Text(
                    text = HIG_ACCOUNTS_LOADING_TEXT,
                    style = tokens.type.footnote,
                    color = tokens.label2,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8),
                )
            }
            return@Column
        }
        if (presentation.summaryBlocks.isNotEmpty()) {
            HigAccountsSummaryCard(blocks = presentation.summaryBlocks)
        }
        if (presentation.showsEmptyAccounts) {
            Text(
                text = HIG_ACCOUNTS_EMPTY_TEXT,
                style = tokens.type.footnote,
                color = tokens.label2,
                modifier = Modifier.fillMaxWidth().padding(horizontal = tokens.spacing.s16, vertical = tokens.spacing.s8),
            )
        }
        presentation.groups.forEach { group ->
            HigAccountsGroupSection(
                group = group,
                onEvent = onEvent,
                onOpenAccountFlow = onOpenAccountFlow,
                onOpenLendingPositions = onOpenLendingPositions,
                sampleListScroll = sampleListScroll,
            )
        }
        Spacer(Modifier.height(tokens.spacing.s24))
    }
}

/**
 * 一个分组：组头在卡片外上方（小字灰色，与卡片间距 12），下面是 Miuix 卡片包住的行。
 * 空分组只画组头——没有账户的类型仍然说明出来，而不是整组消失；借贷 / 管理两组始终带行。
 */
@Composable
private fun HigAccountsGroupSection(
    group: HigAccountsGroupView,
    onEvent: (P503UiEvent) -> Unit,
    onOpenAccountFlow: ((AccountId) -> Unit)?,
    onOpenLendingPositions: (() -> Unit)?,
    sampleListScroll: (() -> ListScrollPosition?)?,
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
                text = group.header,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.weight(1f),
            )
            group.totalText?.let { total ->
                Text(
                    text = total,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
            }
        }
        if (group.rows.isEmpty()) {
            higAccountsEmptyGroupText(group.group)?.let { emptyText ->
                Text(
                    text = emptyText,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(start = MIUIX_SECTION_INSET, end = MIUIX_SECTION_INSET, top = 4.dp, bottom = 12.dp),
                )
            }
            return@Column
        }
        Card(
            modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
            cornerRadius = MIUIX_CARD_RADIUS,
            insideMargin = PaddingValues(0.dp),
        ) {
            group.rows.forEachIndexed { index, row ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 16.dp),
                        thickness = 0.5.dp,
                        color = MiuixTheme.colorScheme.dividerLine,
                    )
                }
                val click =
                    higAccountsRowClick(
                        row = row,
                        onOpenManagement = { onEvent(P503UiEvent.OpenCatalogManagement) },
                        onOpenAccountFlow = onOpenAccountFlow,
                        onOpenLendingPositions = onOpenLendingPositions,
                        sampleListScroll = sampleListScroll,
                    )
                BasicComponent(
                    title = row.title,
                    summary = row.subtitle,
                    titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                    summaryColor = BasicComponentDefaults.summaryColor(color = MiuixTheme.colorScheme.onSurfaceVariantSummary),
                    enabled = row.enabled && click != null,
                    onClick = click,
                    endActions =
                        row.value?.let { value ->
                            {
                                Text(
                                    text = value,
                                    style = MiuixTheme.textStyles.headline1,
                                    color = MiuixTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                )
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = MiuixIcons.ChevronForward,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        },
                )
            }
        }
    }
}

/**
 * Resolves one row's action into a click. The mapping is the §10.2 one: an inert row (the 借贷账户
 * placeholder, or an unwired 借贷头寸 row) and an unwired account-flow host both yield `null` — no dead
 * affordance, and the P8 b2 read-only row shape when the graph did not wire the flow — while the
 * management row always dispatches the existing `OpenCatalogManagement` event and the S4-5a
 * 借贷头寸 row calls the host's open callback (no scroll sampling: the page carries no list slot).
 */
internal fun higAccountsRowClick(
    row: HigAccountsRow,
    onOpenManagement: () -> Unit,
    onOpenAccountFlow: ((AccountId) -> Unit)?,
    sampleListScroll: (() -> ListScrollPosition?)?,
    onOpenLendingPositions: (() -> Unit)? = null,
): (() -> Unit)? {
    if (!row.enabled) return null
    if (row.action == HigAccountsRowAction.OPEN_MANAGEMENT) return onOpenManagement
    if (row.action == HigAccountsRowAction.OPEN_LENDING_POSITIONS) return onOpenLendingPositions
    val accountId = row.accountId ?: return null
    val open = onOpenAccountFlow ?: return null
    if (row.action != HigAccountsRowAction.OPEN_ACCOUNT_FLOW) return null
    return {
        sampleListScroll?.invoke()
        open(accountId)
    }
}

/**
 * The §10.2 item 3 summary card: the §9.9 block (radius 16, `8 16 0` margin, 16 padding, `grouped2`)
 * with the net-worth hero over the two signed columns 资产 / 负债. Multiple currencies stack as blocks —
 * never one combined figure (D-120).
 *
 * Each block is one merged semantics node whose sentence is built from the SAME three masked strings the
 * block paints (D-S3-3-7: masking reaches the announced text through the same door).
 */
@Composable
private fun HigAccountsSummaryCard(blocks: List<HigAccountsSummaryBlock>) {
    val tokens = LocalUiTokens.current
    Surface(
        color = tokens.grouped2,
        shape = RoundedCornerShape(tokens.radii.groupedCard),
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = tokens.spacing.s16, end = tokens.spacing.s16, top = tokens.spacing.s8),
    ) {
        Column(Modifier.fillMaxWidth().padding(tokens.spacing.s16)) {
            blocks.forEachIndexed { index, block ->
                if (index > 0) {
                    Spacer(Modifier.height(tokens.spacing.s20))
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {
                            contentDescription =
                                listOf(
                                    HIG_ACCOUNTS_NET_WORTH_LABEL,
                                    block.netWorthText,
                                    HIG_ACCOUNTS_ASSETS_HEADER,
                                    block.assetText,
                                    HIG_ACCOUNTS_LIABILITIES_HEADER,
                                    block.liabilityText,
                                ).joinToString("，")
                        },
                ) {
                    Text(text = HIG_ACCOUNTS_NET_WORTH_LABEL, style = tokens.type.caption1, color = tokens.label2)
                    Text(
                        text = block.netWorthText,
                        style = higAccountsHeroValueStyle(tokens.type.title2),
                        color = tokens.label,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(tokens.spacing.s12))
                    HorizontalDivider(thickness = HIG_ACCOUNTS_DIVIDER, color = tokens.separator)
                    Spacer(Modifier.height(tokens.spacing.s12))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(tokens.spacing.s12),
                    ) {
                        HigAccountsSummaryColumn(
                            label = HIG_ACCOUNTS_ASSETS_HEADER,
                            value = block.assetText,
                            modifier = Modifier.weight(1f),
                        )
                        HigAccountsSummaryColumn(
                            label = HIG_ACCOUNTS_LIABILITIES_HEADER,
                            value = block.liabilityText,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/** One §9.9 column: the `caption1 label2` label over the 15/20/600 tabular value. */
@Composable
private fun HigAccountsSummaryColumn(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUiTokens.current
    Column(modifier, horizontalAlignment = Alignment.Start) {
        Text(text = label, style = tokens.type.caption1, color = tokens.label2)
        Text(text = value, style = higAccountsColumnValueStyle(tokens.type.subhead), color = tokens.label, maxLines = 1)
    }
}

/** §9.9 hero value: the `title2` role with tabular figures (§5 金额/数值角色加 `tnum`). */
internal fun higAccountsHeroValueStyle(base: TextStyle): TextStyle = base.copy(fontFeatureSettings = HIG_TABULAR_FIGURES)

/** §9.9 column value: 15/20/600 tabular, the same role the month card's columns use. */
internal fun higAccountsColumnValueStyle(base: TextStyle): TextStyle = summaryValueStyle(base)

/** The §5 `tnum` feature tag of the amount roles (one literal, read by both value styles above). */
private const val HIG_TABULAR_FIGURES = "tnum"

/**
 * 2026-12-12 外观迁移（D-375）：目录提示不再画 §9.21 的横幅皮（不再取本地令牌调色、不再用旧族灰键），
 * 换成组件库的一句提示行（错误 error 色 + alert、普通结果摘要色 + status）与一枚文字键。文案仍是既有
 * 的 [HIG_NOTICE_DISMISS_TEXT]，出现条件仍是「有提示才显示」。
 */
@Composable
private fun HigCatalogNotice(
    message: String,
    error: Boolean,
    onDismiss: () -> Unit,
) {
    MiuixNoticeLine(
        text = message,
        tone = if (error) MiuixNoticeTone.Error else MiuixNoticeTone.Info,
    )
    // A plain clickable text instead of a TextButton: the button's own horizontal content padding
    // pushed the word visibly right of the notice line's 28dp edge. The explicit min width/height
    // keep the minimum 44dp touch target.
    Text(
        text = HIG_NOTICE_DISMISS_TEXT,
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.primary,
        modifier =
            Modifier
                .padding(horizontal = MIUIX_SECTION_INSET)
                .widthIn(min = 44.dp)
                .heightIn(min = 44.dp)
                .clickable(onClick = onDismiss)
                .padding(vertical = 10.dp),
    )
}

/** The existing dismissal word of the catalog notice (`P503CatalogManagementScreen`'s 知道了 button). */
internal const val HIG_NOTICE_DISMISS_TEXT: String = "知道了"
