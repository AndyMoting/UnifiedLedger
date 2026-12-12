package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.unifiedledger.domain.CatalogItem
import com.unifiedledger.domain.CatalogItemKind
import com.unifiedledger.domain.MerchantId
import com.unifiedledger.domain.TagId
import com.unifiedledger.ui.ListScrollPosition
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.P503UiEvent
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_SECTION_INSET
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixCardNote
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.miuix.MiuixSheetHeader
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * §10.1 item 6 / §12.4: the browse page's two titles. They are the SAME two product words the HOME's
 * keys carry, so the page a key opens is named by that key and no third literal exists for either.
 */
internal const val HIG_BROWSE_TAGS_TITLE: String = "标签"
internal const val HIG_BROWSE_MERCHANTS_TITLE: String = "商家"

/**
 * D-S4-5c-4: the two empty sentences. They state the ledger's own fact (this catalog namespace is
 * empty) and are never the failure face (fail-closed: a failed or unwired read states its own cause).
 */
internal const val HIG_BROWSE_TAGS_EMPTY_TEXT: String = "还没有标签。"
internal const val HIG_BROWSE_MERCHANTS_EMPTY_TEXT: String = "还没有商家。"

/** §12.4: a tag entry is shown as `#名称`; the prefix is the one marker that tells the two lists apart. */
internal const val HIG_BROWSE_TAG_PREFIX: String = "#"

/**
 * One browse entry: the stable catalog id the selection events carry plus the already-composed label
 * (a tag as `#名称`, a merchant as its plain name).
 */
internal data class HigBrowseEntry(
    val id: String,
    val label: String,
)

/** The page's title, word for word the key that opened it. */
internal fun higBrowseTitle(kind: CatalogItemKind): String =
    when (kind) {
        CatalogItemKind.TAG -> HIG_BROWSE_TAGS_TITLE
        CatalogItemKind.MERCHANT -> HIG_BROWSE_MERCHANTS_TITLE
    }

/**
 * D-S4-5c-4: the empty sentence of the page's OWN namespace. The kind is fixed at open, so the two
 * sentences can never stand in for one another.
 */
internal fun higBrowseEmptyText(kind: CatalogItemKind): String =
    when (kind) {
        CatalogItemKind.TAG -> HIG_BROWSE_TAGS_EMPTY_TEXT
        CatalogItemKind.MERCHANT -> HIG_BROWSE_MERCHANTS_EMPTY_TEXT
    }

/** The loading sentence, mirroring the frozen read-only pages' 「正在读取…」 shape (S4-5a/5b). */
internal fun higBrowseLoadingText(kind: CatalogItemKind): String = "正在读取${higBrowseTitle(kind)}…"

/**
 * The retryable failure sentence. D-375 第 13 条：只陈述状态，重试入口由「重试」按钮承担，文案不再
 * 重复「可点击重试」。
 */
internal fun higBrowseFailedText(kind: CatalogItemKind): String = "${higBrowseTitle(kind)}读取失败。"

/** The unwired sentence: this graph bound no tag/merchant catalog read (its own face, never 空). */
internal fun higBrowseUnwiredText(kind: CatalogItemKind): String = "${higBrowseTitle(kind)}不可用（本版本未接线）。"

/**
 * §12.4's one entry label: a tag reads `#名称`, a merchant reads its own name (D-S4-5c-5: the name is
 * also the whole announcement, because the page carries no amount and no second fact).
 */
internal fun higBrowseEntryLabel(
    kind: CatalogItemKind,
    name: String,
): String =
    when (kind) {
        CatalogItemKind.TAG -> "$HIG_BROWSE_TAG_PREFIX$name"
        CatalogItemKind.MERCHANT -> name
    }

/**
 * The page's option projection: the accepted list in the facade's own order (the authority order is
 * never re-sorted by the UI), each item as its label. An absent payload projects to nothing, which the
 * face decision below never renders as READY.
 */
internal fun higBrowseEntries(
    kind: CatalogItemKind,
    options: List<CatalogItem>?,
): List<HigBrowseEntry> =
    options.orEmpty().map { item ->
        HigBrowseEntry(
            id = item.id,
            label = higBrowseEntryLabel(kind, item.name),
        )
    }

/**
 * The page's one face decision (the `higLendingPositionsFace` shape). A successful read is [READY]
 * even when its list is empty (a genuine 「还没有标签/商家」 fact); no read yet and an in-flight read both
 * state [LOADING]; a failed read is [FAILED] and an unwired graph is [UNWIRED] — neither ever degrades
 * into [READY] with an empty list.
 */
internal enum class HigBrowseFace {
    UNWIRED,
    LOADING,
    FAILED,
    READY,
}

internal fun higBrowseFace(state: P503AppState.Browse): HigBrowseFace =
    when {
        state.unwired -> HigBrowseFace.UNWIRED
        state.failure -> HigBrowseFace.FAILED
        state.loaded != null -> HigBrowseFace.READY
        else -> HigBrowseFace.LOADING
    }

/**
 * G2's back-channel truth of the page: the system back gesture and the inline 关闭 both return the
 * carried overview, and the page holds NO submitting marker at any time (its only in-flight work is an
 * absorbable read, never a commit), so the channel is enabled in EVERY face. The host's private
 * `isBackEnabled` branch reads this one projection, so the rule is pinned by a test instead of living
 * only inside a `when` commonTest cannot call.
 */
internal fun higBrowseBackEnabled(): Boolean = true

/**
 * D-S4-5c-2: the event sequence one entry tap runs — 「点一项回搜索并筛选」 through the EXISTING search
 * events only (no new search event, no `Search` field added).
 *
 * The leading [P503UiEvent.Back] is the browse page's OWN close semantics and it is REQUIRED: the search
 * family's central guard absorbs `OpenSearch` in every state but the overview
 * (`searchEventAbsorbed`), so from a pushed page the open can only be dispatched after the page has
 * closed back to the exact preserved overview. Verified by the reducer itself:
 * `OpenBrowse` → these events → `SubmitSearch` ends in a `Search` whose condition carries the tapped
 * tag/merchant (see `HigBrowseTest`). The tapped branch is the frozen one: a tag toggles ON (the freshly
 * opened search starts with no tag, so the toggle always selects), a merchant is set (idempotent).
 *
 * The terminal `SubmitSearch` is deliberately NOT in the list: the host's existing `submitSearch()`
 * dispatches it AND starts the first page read, so a second copy here would read twice.
 *
 * [originScroll] rides the existing `OpenSearch` slot exactly as the HOME capsule's open does.
 */
internal fun higBrowseSelectionEvents(
    kind: CatalogItemKind,
    itemId: String,
    originScroll: ListScrollPosition?,
): List<P503UiEvent> =
    listOf(
        P503UiEvent.Back,
        P503UiEvent.OpenSearch(originScroll),
        when (kind) {
            CatalogItemKind.TAG -> P503UiEvent.ToggleSearchTag(TagId(itemId))
            CatalogItemKind.MERCHANT -> P503UiEvent.SelectSearchMerchant(MerchantId(itemId))
        },
    )

/**
 * G3: one §10.1 item 6 key is offered only when the host wired its destination AND the surface is
 * interactive — the retained read-failure face renders neither key, and an unwired composition renders
 * no dead key (the no-dead-affordance convention the search capsule already follows).
 */
internal fun higBrowseKeyVisible(
    onOpen: (() -> Unit)?,
    interactionsEnabled: Boolean,
): Boolean = onOpen != null && interactionsEnabled

/**
 * G3: the two keys are ONE row decision — the row exists while EITHER key can open its page, so a graph
 * that wired one namespace still offers that one key instead of dropping both.
 */
internal fun higBrowseKeysVisible(
    onOpenTags: (() -> Unit)?,
    onOpenMerchants: (() -> Unit)?,
    interactionsEnabled: Boolean,
): Boolean = higBrowseKeyVisible(onOpenTags, interactionsEnabled) || higBrowseKeyVisible(onOpenMerchants, interactionsEnabled)

/**
 * §10.1 item 6 / §12.4's browse page inside the sheet: the 关闭 title row, the entries of the catalog
 * namespace the page was opened for, and the empty / failed / unwired faces. Zero writes and zero new
 * reads: the host took the ONE selection-options read at the entry (D-S4-5c-1) and the retry is the
 * explicit failure key.
 *
 * D-375 批 2 步骤 3：外观改成「组头 + 卡片 + 行」，行用组件库 [BasicComponent]，原来的
 * `HigGroupedList` / `HigRow` / `HigButton` 与 `LocalUiTokens` 取色在本页清零。
 *
 * A tap does NOT filter here: it runs [higBrowseSelectionEvents] through the host (D-S4-5c-2), which
 * closes this page and drives the existing search surface, so the page itself holds no second state.
 */
@Composable
internal fun HigBrowseScreen(
    state: P503AppState.Browse,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val entries = remember(state.kind, state.loaded) { higBrowseEntries(state.kind, state.loaded) }
    Column(modifier = modifier.fillMaxSize().background(MiuixTheme.colorScheme.surfaceContainer)) {
        MiuixSheetHeader(title = higBrowseTitle(state.kind), onClose = onClose)
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
        ) {
            when (higBrowseFace(state)) {
                HigBrowseFace.UNWIRED -> HigBrowseStatus(higBrowseUnwiredText(state.kind))
                HigBrowseFace.LOADING -> HigBrowseStatus(higBrowseLoadingText(state.kind))
                HigBrowseFace.FAILED -> {
                    HigBrowseStatus(higBrowseFailedText(state.kind), error = true)
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onRetry,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
                    ) {
                        Text(text = HIG_FLOW_RETRY, style = MiuixTheme.textStyles.button)
                    }
                }
                HigBrowseFace.READY -> HigBrowseReadyBody(entries, higBrowseEmptyText(state.kind), onSelect)
            }
        }
    }
}

/**
 * The READY body: the §9.22-shaped card note (a read that really found no item of this namespace) or the
 * card of entries. One row per item — its label is the whole row, so the visible text and the
 * announcement are the same string (§13 朗读, D-S4-5c-5), and the row's 52dp minimum is the §9.6 hit area.
 */
@Composable
private fun HigBrowseReadyBody(
    entries: List<HigBrowseEntry>,
    emptyText: String,
    onSelect: (String) -> Unit,
) {
    if (entries.isEmpty()) {
        MiuixCardGroup { MiuixCardNote(emptyText) }
        return
    }
    MiuixCardGroup {
        entries.forEachIndexed { index, entry ->
            if (index > 0) MiuixRowDivider()
            BasicComponent(
                title = entry.label,
                titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                onClick = { onSelect(entry.id) },
                endActions = {
                    Icon(
                        imageVector = MiuixIcons.ChevronForward,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                        modifier = Modifier.size(16.dp),
                    )
                },
            )
        }
    }
}

/** One state sentence of the page's own face; the failure one takes the theme's error ink. */
@Composable
private fun HigBrowseStatus(
    text: String,
    error: Boolean = false,
) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = if (error) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_SECTION_INSET, vertical = 8.dp),
    )
}
