package com.unifiedledger.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.MonthlyCategoryCurrencyTotal
import com.unifiedledger.application.MonthlyCategoryTotal
import com.unifiedledger.application.MonthlyTrend
import com.unifiedledger.application.P408ReconciliationStatus
import com.unifiedledger.application.PresentationTimeRole
import com.unifiedledger.application.TransactionDetail
import com.unifiedledger.application.TransactionDetailResult
import com.unifiedledger.application.presentationWallClockText
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.hig.screens.HigTransactionDetailScreen
import com.unifiedledger.ui.theme.LocalUiDesignFamily
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.UiDesignFamily
import kotlinx.datetime.YearMonth

// P7-03.C/D shared ledger-view presentations (D-145; spec sections 4.2/6.4). All amounts go
// through [formatMinorUnits] with signs preserved (R-Q07-3: refunds and negative values are
// never masked with absolute values); TalkBack reads the exact rendered values and currencies,
// never imprecise percentages. The graphics are proportion aids only — the exact value tables
// always accompany them, and zero/net-negative categories never draw a pie sector (R-Q07-3,
// spec 6.4). The month card three values are 普通收入/净支出/结余 (结余 is never an account
// balance or a cash flow, plan :110). Empty months/ledgers render explicit copy (该月无交易),
// distinct from read failures which are typed surfaces (R-Q06-4); a month whose payload was not
// loaded says so explicitly instead of reading as empty (F2). Special kinds are disclosed as a
// single count line (R-5) and ordinary postings without a category mapping are shown as the
// explicit 无分类 row (P703SPEC-09/F10). Every load-bearing decision here is a pure function in
// P503LedgerViewPresentation.kt so it is covered by the app-ui JVM tests (F6).

/** Fixed slice palette for the small proportion pies; indices cycle, colors carry no meaning. */
private val P703_PIE_COLORS =
    listOf(
        Color(0xFF1976D2),
        Color(0xFF388E3C),
        Color(0xFFF57C00),
        Color(0xFF7B1FA2),
        Color(0xFF00897B),
        Color(0xFFC2185B),
        Color(0xFF5D4037),
        Color(0xFF455A64),
    )

/**
 * The unified month card (spec 4.2.1): per-currency 普通收入 / 净支出 / 结余 plus the month's
 * transaction count (all effective kinds). The headline copy is the pure
 * [monthRegionHeadline] decision: 该月无交易 for an empty month/ledger, 暂无月度数据 before the
 * first payload, and an explicit 月度数据未加载——请重新选择月份 for the post-retry absence —
 * never zeros, and never a failure disguised as empty (R-Q06-4; F2). When [reloadRequired] the
 * card also offers the re-select action ([onReloadMonth]) that dispatches SelectMonth (trigger
 * (b), which always re-requests); without such an action the copy degrades instead of instructing
 * an impossible one (G4).
 */
@Composable
internal fun P503MonthCard(
    activity: MonthlyActivity?,
    reloadRequired: Boolean = false,
    onReloadMonth: (() -> Unit)? = null,
) {
    Text("月度小结", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
    val state = monthlyRegionState(activity, reloadRequired)
    Text(
        monthRegionHeadline(
            state = state,
            monthLabel = activity?.month?.toString().orEmpty(),
            transactionCount = activity?.currencies?.firstOrNull()?.transactionCount ?: 0,
            reloadPossible = onReloadMonth != null,
        ),
        style = MaterialTheme.typography.bodyMedium,
    )
    if (state == MonthlyRegionState.LOADED) {
        activity?.currencies?.forEach { row ->
            Text(
                monthCardCurrencyLineText(row),
                style = MaterialTheme.typography.bodyMedium,
                // C04 (spec 6.4): the three exact values with sign and currency code stay
                // reachable as one explicit TalkBack label.
                modifier = Modifier.semantics { contentDescription = monthCardCurrencyLineText(row) },
            )
        }
    }
    if (state == MonthlyRegionState.NOT_LOADED && onReloadMonth != null) {
        TextButton(onClick = onReloadMonth) {
            Text("重新加载该月")
        }
    }
}

/**
 * The month selector over the frozen SelectMonth domain (P703SPEC-10): 上一月/下一月 steps
 * inside `[first transaction statistics month, 本月]`. The buttons disable at the domain
 * edges and stay disabled entirely when nothing is selectable (empty ledger, residual
 * boundary (b)). [selectedMonth] `null` = 本月. The edges are the pure [monthStepEdges] decision,
 * shared with the trend arrows (G3).
 */
@Composable
internal fun P503MonthSelector(
    selectedMonth: YearMonth?,
    resolvedCurrentMonth: YearMonth?,
    selectableMonths: List<YearMonth>,
    onSelectMonth: (YearMonth) -> Unit,
) {
    val edges = monthStepEdges(selectedMonth, resolvedCurrentMonth, selectableMonths)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            "月份：${selectedMonth ?: resolvedCurrentMonth ?: "本月"}",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        TextButton(enabled = edges.previous != null, onClick = { edges.previous?.let(onSelectMonth) }) {
            Text("上一月")
        }
        TextButton(enabled = edges.next != null, onClick = { edges.next?.let(onSelectMonth) }) {
            Text("下一月")
        }
    }
}

/**
 * One category section (支出分类/收入分类) with the level-1 drilldown into level-2 children
 * (R-Q07-2, current names including deactivated categories) and the always-present exact value
 * table. Positive and refund parts stay separated with signs preserved (R-Q07-3). The chart /
 * exact-table pairing is the pure [categoryChartPresentation] decision: zero and net-negative
 * categories never draw a sector while their exact values stay in the table (C04). [uncategorized]
 * is the explicit 无分类 row of ordinary postings whose account carries no category mapping
 * (P703SPEC-09/F10): it is disclosed, never invented as a category and never mixed into the
 * ordinary rows' totals, so Σ分类 reconciles with the month card.
 *
 * G1: when the monthly cycle has not been loaded for the current overview ([reloadRequired]) the
 * region renders the explicit not-loaded line instead of vanishing, which would read as "this
 * month has no categories".
 */
@Composable
internal fun P503CategoryRegion(
    title: String,
    categories: List<MonthlyCategoryTotal>,
    withPie: Boolean,
    uncategorized: List<MonthlyCategoryCurrencyTotal> = emptyList(),
    reloadRequired: Boolean = false,
) {
    val notLoadedText = categoryRegionPlaceholderText(reloadRequired)
    if (notLoadedText != null) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(notLoadedText, style = MaterialTheme.typography.bodySmall)
        return
    }
    if (categories.isEmpty() && uncategorized.isEmpty()) return
    Text(title, style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
    val presentation = categoryChartPresentation(withPie, categories)
    if (presentation.rendersChart) {
        P503CategoryPies(presentation.sectors)
    }
    var expandedIds by remember(categories) { mutableStateOf(emptySet<CategoryId>()) }
    categories.forEach { level1 ->
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable(onClickLabel = "展开或收起${level1.categoryName}") {
                            expandedIds = if (level1.categoryId in expandedIds) expandedIds - level1.categoryId else expandedIds + level1.categoryId
                        }
                        // C04 (spec 6.4): the interactive level-1 row announces its exact totals
                        // (signs and currency codes preserved) alongside the click label.
                        .semantics { contentDescription = categoryRowContentDescription(level1.categoryName, level1.totals) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (level1.categoryId in expandedIds) "▾" else "▸", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.width(4.dp))
                Text(level1.categoryName, style = MaterialTheme.typography.bodyMedium)
            }
            Text(
                categoryTotalsText(level1.totals),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 20.dp),
            )
            if (level1.categoryId in expandedIds) {
                level1.children.forEach { child ->
                    Column(
                        modifier =
                            Modifier
                                .padding(start = 20.dp)
                                // C04: one announced node per drilldown row carrying the exact
                                // child totals with sign and currency code.
                                .semantics(mergeDescendants = true) {
                                    contentDescription = categoryRowContentDescription(child.categoryName, child.totals)
                                },
                    ) {
                        Text(child.categoryName, style = MaterialTheme.typography.bodySmall)
                        Text(
                            categoryTotalsText(child.totals),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                    }
                }
            }
        }
    }
    if (uncategorized.isNotEmpty()) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
                    // C04: the explicit 无分类 row is announced as one node with its exact values.
                    .semantics(mergeDescendants = true) {
                        contentDescription = categoryRowContentDescription("无分类（账户未映射分类）", uncategorized)
                    },
        ) {
            Text("无分类（账户未映射分类）", style = MaterialTheme.typography.bodyMedium)
            Text(
                categoryTotalsText(uncategorized),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 20.dp),
            )
        }
    }
}

/**
 * Small per-currency proportion pies over the expense categories (R-Q07-3, spec 6.4): a
 * category draws a sector only when its signed net contribution is positive — zero and
 * net-negative categories never draw a misleading sector (the pure [categoryChartSectors]
 * decision). Currencies are never mixed (D-120); the exact table above always accompanies the
 * graphic.
 */
@Composable
private fun P503CategoryPies(sectors: Map<CurrencyUnit, List<CategoryChartSector>>) {
    sectors.forEach { (currency, currencySectors) ->
        val sum = currencySectors.sumOf { it.netMinorUnits }
        Text(
            "${currency.code} 构成比例（仅正向净额分类）",
            style = MaterialTheme.typography.bodySmall,
        )
        Canvas(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    // C04 (spec 6.4): TalkBack reads the exact per-sector values with currency
                    // codes — never precisionless percentages; the graphic stays a proportion aid.
                    .semantics { contentDescription = categoryChartContentDescription(currency, currencySectors) },
        ) {
            var startAngle = -90f
            currencySectors.forEachIndexed { index, sector ->
                val sweep = 360f * sector.netMinorUnits / sum
                drawArc(
                    color = P703_PIE_COLORS[index % P703_PIE_COLORS.size],
                    startAngle = startAngle,
                    sweepAngle = sweep,
                    useCenter = true,
                )
                startAngle += sweep
            }
        }
    }
}

/**
 * D-369 B (spec section 7.1): the expense categories as a HORIZONTAL ranking. One row per
 * category: current name, exact amount with its currency code, the fixed one-decimal share, and a
 * proportional bar. The arithmetic is A's [androidCategoryShareSections] (rational, no
 * floating point in any amount), so a single category is exactly `100.0%` on one row and a
 * refused chart never becomes a zero-height bar: it renders the reason, while the exact table
 * below ([P503CategoryRegion] without the pie) keeps every category and its exact amount.
 *
 * The bar's width is the only derived floating-point value here, and it is a display ratio of two
 * integers — never an amount. The exact category table and the level-1 → level-2 drilldown stay
 * reachable below the ranking ([P503CategoryRegion] without the pie).
 */
@Composable
internal fun P503CategoryShareRanking(
    title: String,
    categories: List<MonthlyCategoryTotal>,
    uncategorized: List<MonthlyCategoryCurrencyTotal> = emptyList(),
    reloadRequired: Boolean = false,
) {
    val notLoadedText = categoryRegionPlaceholderText(reloadRequired)
    if (notLoadedText != null) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(notLoadedText, style = MaterialTheme.typography.bodySmall)
        return
    }
    if (categories.isEmpty() && uncategorized.isEmpty()) return
    val palette = LocalUiTokens.current
    val sections = remember(categories) { androidCategoryShareSections(categories) }
    Text(title, style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
    sections.forEach { section ->
        if (section.rendersBars) {
            section.chartRows.forEach { row ->
                val rowText = categoryShareRowText(row, section.currency)
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            // C04: the whole row announces the same string it displays.
                            .semantics(mergeDescendants = true) { contentDescription = rowText },
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            row.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            formatMinorUnits(row.amountMinorUnits, section.currency.precision) + " " + section.currency.code,
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                        Text(
                            row.percentText(),
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.onSurface,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .background(palette.divider, RoundedCornerShape(3.dp)),
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    // Display ratio of two exact integers (tenths of a percent over 1000).
                                    .fillMaxWidth(row.tenthsOfPercent.coerceIn(0L, 1_000L) / 1_000f)
                                    .height(6.dp)
                                    .background(palette.accent, RoundedCornerShape(3.dp)),
                        )
                    }
                }
            }
        } else {
            // No chart: only the explicit reason. The exact table below already carries every
            // category and amount, so repeating those rows here would state the same values twice.
            section.failure?.let { reason ->
                Text(categoryShareNoChartText(reason), style = MaterialTheme.typography.bodySmall, color = palette.onSurfaceVariant)
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    P503CategoryRegion(
        title = "分类明细",
        categories = categories,
        withPie = false,
        uncategorized = uncategorized,
        reloadRequired = reloadRequired,
    )
}

/**
 * The twelve-month trend table (R-Q07-1): one exact line per month, old to new, with explicit
 * zero values for empty months and 该月无交易 for a ledger without any activity currency.
 * [interactionsEnabled] is `false` only on the retained read-failure surface, where
 * AnalysisMonthShift is absorbed (F1). The arrows additionally follow the shared
 * [monthStepEdges] domain decision (G3), so they are disabled exactly where a shift would be
 * absorbed — including before the first payload and on a single-month ledger — and never present
 * a dead affordance. G1: when the monthly cycle has not been loaded for the current overview
 * ([reloadRequired]) the previous cycle's table is replaced by the explicit not-loaded copy
 * instead of being presented as current (R-Q06-4) — the retained read-failure surface keeps the
 * last good table behind its banner and therefore passes `false`.
 */
@Composable
internal fun P503MonthlyTrendRegion(
    trend: MonthlyTrend?,
    onAnalysisMonthShift: (Int) -> Unit,
    interactionsEnabled: Boolean = true,
    reloadRequired: Boolean = false,
    selectedMonth: YearMonth? = null,
    resolvedCurrentMonth: YearMonth? = null,
    selectableMonths: List<YearMonth> = emptyList(),
) {
    val edges = monthStepEdges(selectedMonth, resolvedCurrentMonth, selectableMonths)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("近 12 个月趋势", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        TextButton(enabled = interactionsEnabled && edges.previous != null, onClick = { onAnalysisMonthShift(-1) }) { Text("前移一月") }
        TextButton(enabled = interactionsEnabled && edges.next != null, onClick = { onAnalysisMonthShift(1) }) { Text("后移一月") }
    }
    Spacer(Modifier.height(4.dp))
    val state = trendRegionState(trend, reloadRequired)
    val placeholder = trendRegionPlaceholderText(state)
    if (placeholder != null) {
        Text(placeholder, style = MaterialTheme.typography.bodyMedium)
        return
    }
    trend?.months?.forEach { month ->
        Text(
            trendMonthLineText(month),
            style = MaterialTheme.typography.bodySmall,
            // C04: the trend row's exact values (or the explicit 该月无交易 copy) stay reachable
            // as one TalkBack label per month, in the frozen old-to-new order.
            modifier = Modifier.semantics { contentDescription = trendMonthLineText(month) },
        )
    }
}

/**
 * P7-03.C read-only transaction detail (spec sections 4.2.2/6.1), P8-00 b3 (V-6) re-rendered to
 * the canvas-04 structure as the P8 token card layout (the b2 [P503AssetSummaryRegion] pattern):
 * the direction pill row (旗帜行), the amount headline + 「币种 · 发生 …」 sub-line, the 账目信息
 * card (both times, note, the exact legs and the read-only reconciliation projection with the
 * frozen rollup), the 来源 read-only card (creation entry semantics unchanged) and the
 * collapsed-by-default version history block (件 1's data). The canvas is the visual REFERENCE,
 * not a pixel contract; the deviations are registered in the batch registration draft.
 *
 * P7-05.B/C (D-156; spec section 3.5): the page keeps 编辑 and 作废 entries, rendered ONLY for a
 * supported, effective transaction ([detailCorrectionAffordancesVisible]). P7-08 08.B-2 keeps the
 * 标签与商家 entry, 08.D keeps the annotation history block, and the four typed failure renders
 * and the C04 TalkBack per-leg labels are preserved verbatim — a pure presentation re-render with
 * ZERO affordance removed and zero behavior change.
 *
 * The version-history collapse is LOCAL UI STATE (default collapsed): it never enters the
 * reducer and is never persisted. The block itself is read-only with ZERO action entries (the
 * D-223 tombstone audit-block precedent).
 */
@Composable
internal fun P503TransactionDetailScreen(
    detail: TransactionDetailResult,
    onClose: (() -> Unit)?,
    onEditTransaction: ((TransactionDetail) -> Unit)? = null,
    onVoidTransaction: ((TransactionDetail) -> Unit)? = null,
    // P7-08 08.B-2 (spec section 4.4): the tag/merchant annotation-edit entry. Null renders no
    // button (the file's "no dead affordance" pattern) — the host supplies it only when the command,
    // its id source and its pre-commit read are all wired.
    onEditAnnotation: ((TransactionDetail) -> Unit)? = null,
    // P7-08 08.D (spec section 3.5): the read-only annotation history (every immutable revision
    // with its own association/request/version), read under the same lease as the detail payload.
    // `null` renders no block (unwired or unreadable); an empty list renders the honest
    // "never annotated" line. The block is display-only — ZERO action entries ride it (the D-223
    // tombstone audit-block precedent: 只读、零操作入口). [tagNameOf] resolves a stable tag id to
    // its current display name (spec section 2.2: rename keeps the id and shows the current name);
    // null falls back to the raw id, never a fabricated name.
    annotationHistory: List<com.unifiedledger.application.TransactionAnnotationHistoryEntry>? = null,
    tagNameOf: ((String) -> String)? = null,
    // P8-00 b3 (V-6): the read-only financial version history (件 1's typed result), read under
    // the same lease as the detail. `null` renders no block (unwired port / unavailable read —
    // never a fabricated chain); a Success carries the full chain; the typed failures render
    // their honest lines. Display-only, zero action entries.
    versionHistory: com.unifiedledger.application.TransactionVersionHistoryResult? = null,
    // D-372 batch 4 (recovery §14-15): the route-replacement entry. Null renders NO button (the
    // file's "no dead affordance" pattern): the host supplies it only when the HOME-only edit gate
    // ([detailSubSurfaceEntriesVisible]'s `edit`), the five composition-wiring probes AND an
    // available read-only preview all pass. [routeReplacementEntryLabel] is the shape's frozen
    // display label (改为转账 / 关联退款) resolved from the preview's offer.
    onReplaceRoute: ((TransactionDetail) -> Unit)? = null,
    routeReplacementEntryLabel: String? = null,
    // D-S3-2-5 / r1 P2-7: the HIG detail's inline back label. The HIG branch reads it; the P8 body never
    // does (its own header says 交易详情 with a 返回 button), so the default keeps every P8 call site
    // byte-identical.
    backLabel: String = higShellBackLabel(P503Tab.HOME),
) {
    // D-S3-2-1 (spec §3.2): the design family dispatches INSIDE the screen and the P8 body below stays the
    // untouched original (the `P503TabShell` guard's shape). The HIG branch renders §10.3 from the SAME
    // projections, taking only the two correction entries §10.3 names plus the two data blocks §10's
    // preamble keeps (资金腿对账 / 标签与商家历史); the body's palette, text and affordances are
    // byte-identical.
    if (LocalUiDesignFamily.current == UiDesignFamily.HIG) {
        HigTransactionDetailScreen(
            detail = detail,
            onClose = onClose,
            onEditTransaction = onEditTransaction,
            onVoidTransaction = onVoidTransaction,
            versionHistory = versionHistory,
            annotationHistory = annotationHistory,
            tagNameOf = tagNameOf,
            backLabel = backLabel,
        )
        return
    }
    val palette = LocalUiTokens.current
    // D-369 C: the profile selection point of the secondary surfaces. LEGACY (Desktop's composition
    // root never names a profile) keeps every line of this page byte-identical; ANDROID switches the
    // business language and moves the internal identifiers into the collapsed 技术信息 area.
    val presentationProfile = LocalUiPresentationProfile.current
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("交易详情", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (onClose != null) {
                OutlinedButton(onClick = onClose) { Text("返回") }
            }
        }
        Spacer(Modifier.height(8.dp))
        when (detail) {
            is TransactionDetailResult.Success -> {
                val data = detail.detail
                // 旗帜行 (canvas 04): the direction/status pill. The kind is the transaction's
                // effective business kind — one honest pill, no fabricated direction split.
                Text(
                    cBusinessKindText(data.kind, presentationProfile),
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.onSurfaceVariant,
                )
                // 金额副行 (canvas 04): the amount headline when the posting shape carries one
                // unambiguous signed amount (a single-leg posting, or two legs that net to one
                // value — expense/income), else no headline (a transfer's two legs are shown
                // below; no fabricated net is ever displayed). The 「币种 · 发生 …」 sub-line
                // always renders (R-Q06-1's 统计时间 keeps its own 账目信息 row).
                transactionDetailHeadlineAmount(data)?.let { headline ->
                    Text(
                        headline,
                        style = MaterialTheme.typography.headlineMedium,
                        color = if (headline.startsWith("-")) palette.expense else palette.income,
                    )
                }
                Text(
                    transactionDetailHeadlineSubLine(data, presentationProfile),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onSurfaceVariant,
                )
                // The P7-05 correction/void entries. The detail read path only returns effective
                // transactions (spec section 3.6 #3), so `isEffective = true` is the read
                // invariant echoed here; the support matrix — kind AND the payload's authoritative
                // creation lineage — and the host callbacks gate the rest. Batch 4 (D-372): an
                // import-created row carries its single edit-eligibility fact from the data
                // layer, so the EDIT half opens only for a qualified lineage while the VOID half
                // stays manual-only.
                val affordances =
                    detailCorrectionAffordancesVisible(
                        kind = data.kind,
                        creationEntry = data.creationEntry,
                        isEffective = true,
                        hasCorrectionOrigin = onEditTransaction != null,
                        hasVoidTarget = onVoidTransaction != null,
                        importFieldCorrectionEligible = data.importFieldCorrectionEligible,
                    )
                if (affordances.any) {
                    Spacer(Modifier.height(8.dp))
                    Row {
                        if (affordances.edit) {
                            OutlinedButton(onClick = { onEditTransaction?.invoke(data) }) { Text("编辑") }
                        }
                        if (affordances.edit && affordances.void) {
                            Spacer(Modifier.width(8.dp))
                        }
                        if (affordances.void) {
                            OutlinedButton(onClick = { onVoidTransaction?.invoke(data) }) { Text("作废") }
                        }
                    }
                }
                // P7-08 08.B-2 (spec section 4.4): the tag/merchant association entry. Independent
                // of the correction/void support matrix — any effective transaction may be
                // annotated (the read path already guarantees effectiveness), so this renders on
                // its own condition rather than inside the correction affordance gate.
                if (onEditAnnotation != null) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { onEditAnnotation.invoke(data) }) { Text("标签与商家") }
                }
                // D-372 batch 4: the route-replacement entry. Its own row (independent of the
                // correction support matrix), rendered only when the host resolved the whole gate.
                if (onReplaceRoute != null) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { onReplaceRoute.invoke(data) }) {
                        Text(routeReplacementEntryLabel ?: "路线替换")
                    }
                }
                Spacer(Modifier.height(10.dp))
                // P7-08 08.D (spec section 3.5; plan :280 历史金融版本与注释历史分开显示): the
                // read-only annotation history block. One line per revision — 何时 (the stored audit
                // instant), 所见版本, 谁请求 (the stored annotation request id; the aggregate records
                // no actor field and none is invented), and that revision's tags/merchant. Never an
                // entry on the financial-version timeline and never an edit affordance.
                // D-369 C: LEGACY keeps this list of facts verbatim. On ANDROID the user line keeps
                // the revision, the Shanghai audit clock and the tags/merchant, while the seen-version
                // id, the request id and the ORIGINAL stored `createdAt` text fold into 技术信息 — the
                // stored facts are moved out of the normal rows, never truncated or deleted.
                if (annotationHistory != null) {
                    Text("标签与商家历史", style = MaterialTheme.typography.titleMedium)
                    if (annotationHistory.isEmpty()) {
                        Text("该交易没有注释历史。", style = MaterialTheme.typography.bodySmall)
                    } else {
                        annotationHistory.forEach { entry ->
                            Text(
                                if (presentationProfile == UiPresentationProfile.LEGACY) {
                                    transactionAnnotationHistoryLine(entry, tagNameOf)
                                } else {
                                    cTransactionAnnotationUserLine(entry, tagNameOf, presentationProfile)
                                },
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (presentationProfile == UiPresentationProfile.ANDROID) {
                            // D-369 C: the revision's seen-version id and request id leave the normal
                            // line and stay readable behind the one expandable 技术信息 control.
                            TechnicalInfoSection(
                                rows =
                                    annotationHistory.flatMap { entry ->
                                        cTransactionAnnotationTechnicalRows(entry).map { row ->
                                            TechnicalInfoRow("修订 ${entry.annotationRevision} · ${row.label}", row.value)
                                        }
                                    },
                                toggleKey = annotationHistory.map { it.annotationRevision },
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                // 账目信息卡 (canvas 04): the card body carries both persisted times (R-Q06-1),
                // the note and 类型， then the exact legs (分类 per posting — the absent-mapping
                // 无分类 disclosure of P703SPEC-09 stays in the TalkBack label) and the read-only
                // reconciliation projection with the frozen rollup (R-Q07-4; ineligible legs show
                // 无对账资格). C04's per-leg TalkBack labels are preserved verbatim.
                Surface(
                    color = palette.card,
                    shape = RoundedCornerShape(palette.cardRadius),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text("账目信息", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        if (presentationProfile == UiPresentationProfile.LEGACY) {
                            Text("发生时间：${presentationWallClockText(data.occurredAt)}", style = MaterialTheme.typography.bodyMedium)
                            Text("统计时间：${presentationWallClockText(data.statisticsAt)}", style = MaterialTheme.typography.bodyMedium)
                            Text("备注：${data.note ?: "无"}", style = MaterialTheme.typography.bodyMedium)
                            Text("类型：${data.kind}", style = MaterialTheme.typography.bodyMedium)
                        } else {
                            // D-369 C: the user-facing rows first — the Shanghai wall clock, the note and
                            // the Chinese business type. The identifiers move to 技术信息 below.
                            cTransactionDetailUserLines(data, presentationProfile).forEach { line ->
                                Text(line, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("金额明细", style = MaterialTheme.typography.titleMedium)
                        data.legs.forEach { leg ->
                            Text(
                                transactionDetailLegContentDescription(leg),
                                style = MaterialTheme.typography.bodySmall,
                                // C04: the leg's exact signed amount, currency and category stay reachable
                                // as one explicit TalkBack label.
                                modifier = Modifier.semantics { contentDescription = transactionDetailLegContentDescription(leg) },
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("资金腿对账", style = MaterialTheme.typography.titleMedium)
                        data.reconciliation.legs.forEach { leg ->
                            val statusText =
                                if (leg.eligible) {
                                    leg.status?.label ?: P408ReconciliationStatus.PENDING.label
                                } else {
                                    "—（无对账资格）"
                                }
                            Text(
                                "${leg.leg.accountName}：$statusText",
                                style = MaterialTheme.typography.bodySmall,
                                // C04: the reconciliation row announces the leg's exact amount with its
                                // currency code alongside the status (the visible line carries the name
                                // and status only).
                                modifier = Modifier.semantics { contentDescription = reconciliationLegContentDescription(leg) },
                            )
                        }
                        Text(
                            "对账汇总：${data.reconciliation.rollup?.label ?: "无对账资格"}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (presentationProfile == UiPresentationProfile.ANDROID) {
                            Spacer(Modifier.height(4.dp))
                            TechnicalInfoSection(
                                rows = cTransactionDetailTechnicalRows(data),
                                toggleKey = data.transactionId,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                // 来源卡 (canvas 04): the read-only creation-entry declaration. 既有语义不变 —
                // the same 导入创建/手工创建/来源未标注 labels, never guessed (R-9).
                Surface(
                    color = palette.card,
                    shape = RoundedCornerShape(palette.cardRadius),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text("来源", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text("创建入口：${data.creationEntry.label}", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "来源事实只读",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.disabledFaint,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                // 版本历史折叠块 (canvas 04, 件 1's data): collapsed by default, LOCAL UI STATE
                // only (never the reducer, never persisted). Read-only, zero action entries (the
                // D-223 precedent); `null` renders no block, typed failures render their honest
                // lines. The displayed count is the chain's own length — the exact number of read
                // versions, never an estimate.
                if (versionHistory != null) {
                    var versionHistoryExpanded by remember(data.transactionId) { mutableStateOf(false) }
                    Surface(
                        color = palette.card,
                        shape = RoundedCornerShape(palette.cardRadius),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable(onClickLabel = if (versionHistoryExpanded) "收起版本历史" else "展开版本历史") {
                                            versionHistoryExpanded = !versionHistoryExpanded
                                        }.padding(horizontal = 16.dp, vertical = 14.dp),
                            ) {
                                Text("版本历史（只读）", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                if (versionHistory is com.unifiedledger.application.TransactionVersionHistoryResult.Success) {
                                    Text(
                                        "${versionHistory.history.versions.size} 个版本",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = palette.onSurfaceVariant,
                                    )
                                }
                                Text(if (versionHistoryExpanded) "▾" else "▸", style = MaterialTheme.typography.bodyMedium)
                            }
                            when (versionHistory) {
                                is com.unifiedledger.application.TransactionVersionHistoryResult.Success -> {
                                    if (versionHistoryExpanded) {
                                        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
                                            versionHistory.history.versions.forEach { version ->
                                                Text(
                                                    if (presentationProfile == UiPresentationProfile.LEGACY) {
                                                        transactionVersionHistoryLine(version, versionHistory.history.currentVersionId)
                                                    } else {
                                                        cTransactionVersionUserLine(version, versionHistory.history.currentVersionId, presentationProfile)
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                )
                                            }
                                            if (presentationProfile == UiPresentationProfile.ANDROID) {
                                                // D-369 C: each version's internal id (and its posting-set id)
                                                // stays complete, collapsed behind the same 技术信息 control.
                                                TechnicalInfoSection(
                                                    rows =
                                                        versionHistory.history.versions.flatMap { version ->
                                                            cTransactionVersionTechnicalRows(version).map { row ->
                                                                TechnicalInfoRow("版本 ${version.versionNumber} · ${row.label}", row.value)
                                                            }
                                                        },
                                                    toggleKey = versionHistory.history.currentVersionId,
                                                )
                                            }
                                        }
                                    }
                                }
                                com.unifiedledger.application.TransactionVersionHistoryResult.NotFound ->
                                    Text(
                                        transactionVersionHistoryFailureText(com.unifiedledger.application.TransactionVersionHistoryResult.NotFound),
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                                    )
                                com.unifiedledger.application.TransactionVersionHistoryResult.InvalidState ->
                                    Text(
                                        transactionVersionHistoryFailureText(com.unifiedledger.application.TransactionVersionHistoryResult.InvalidState),
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                                    )
                                com.unifiedledger.application.TransactionVersionHistoryResult.Unavailable ->
                                    Text(
                                        transactionVersionHistoryFailureText(com.unifiedledger.application.TransactionVersionHistoryResult.Unavailable),
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                                    )
                            }
                        }
                    }
                }
            }
            TransactionDetailResult.NotFound ->
                Text(transactionDetailFailureText(TransactionDetailResult.NotFound), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
            TransactionDetailResult.InvalidState ->
                Text(transactionDetailFailureText(TransactionDetailResult.InvalidState), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
            TransactionDetailResult.Unavailable ->
                Text(transactionDetailFailureText(TransactionDetailResult.Unavailable), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(8.dp))
        HorizontalDivider()
    }
}

/**
 * P8-00 b3 (V-6): the amount headline of the canvas-04 金额副行, or `null` when the posting shape
 * carries no single unambiguous signed amount (a transfer's two legs are exact per leg below; no
 * fabricated net is ever displayed). One posting → its exact ledger-signed amount. Two exact
 * negations (the expense/income shape) → the shared magnitude signed by the KIND (canvas 04's
 * 「支出 -32.00」: EXPENSE renders negative, INCOME positive; the direction lives in the kind pill
 * and the exact legs below, so no information is hidden). Any other shape → no headline. Long
 * minor units through [formatMinorUnits], never floating point. (登记取舍 §4.3.)
 */
internal fun transactionDetailHeadlineAmount(data: TransactionDetail): String? {
    val legs = data.legs
    return when {
        legs.size == 1 -> formatMinorUnits(legs[0].amount.minorUnits, legs[0].amount.currency.precision) + " " + legs[0].amount.currency.code
        legs.size == 2 &&
            legs[0].amount.currency == legs[1].amount.currency &&
            legs[0].amount.minorUnits == -legs[1].amount.minorUnits &&
            legs[0].amount.minorUnits != 0L ->
            when (data.kind) {
                com.unifiedledger.domain.TransactionKind.EXPENSE ->
                    "-" + formatMinorUnits(kotlin.math.abs(legs[0].amount.minorUnits), legs[0].amount.currency.precision) + " " + legs[0].amount.currency.code
                com.unifiedledger.domain.TransactionKind.INCOME ->
                    formatMinorUnits(kotlin.math.abs(legs[0].amount.minorUnits), legs[0].amount.currency.precision) + " " + legs[0].amount.currency.code
                else -> null
            }
        else -> null
    }
}

/**
 * P8-00 b3 (V-6): the canvas-04 「币种 · 发生 …」 sub-line. The currency of the headline amount
 * when one exists (else the first leg's currency — an honest projection of the payload, never a
 * guess across currencies), plus the persisted occurred time (R-Q06-1).
 */
internal fun transactionDetailHeadlineSubLine(
    data: TransactionDetail,
    profile: UiPresentationProfile = UiPresentationProfile.LEGACY,
): String {
    val currency =
        transactionDetailHeadlineAmount(data)
            ?.let { headline ->
                data.legs
                    .firstOrNull { leg -> headline.endsWith(leg.amount.currency.code) }
                    ?.amount
                    ?.currency
            }
            ?: data.legs
                .firstOrNull()
                ?.amount
                ?.currency
    val currencyPrefix = currency?.let { code -> "${code.code} · " } ?: ""
    return currencyPrefix + "发生 " + cBusinessTimeText(data.occurredAt, PresentationTimeRole.OCCURRED, profile)
}

/**
 * P8-00 b3 (V-6): one read-only version-history line — version number, both persisted times
 * (R-Q06-1 semantics: the version row's own occurred/statistics pair), the note (可空 → 「无」)
 * and the current-version marker. Zero actions ride the line.
 */
internal fun transactionVersionHistoryLine(
    version: com.unifiedledger.domain.TransactionVersion,
    currentVersionId: com.unifiedledger.domain.TransactionVersionId,
): String {
    val marker = if (version.id == currentVersionId) "（当前版本）" else ""
    val note = version.note ?: "无"
    return "版本 ${version.versionNumber}$marker · 发生 ${presentationWallClockText(version.times.occurredAt)} · " +
        "统计 ${presentationWallClockText(version.times.statisticsAt)} · 备注：$note"
}

/**
 * P7-08 08.D (spec section 3.5): one read-only annotation-history line. The revision number, the
 * financial version the operation SAW (honest semantics — never "this snapshot existed at every
 * financial version"), the stored request id (the only requester identity recorded), the stored
 * audit instant verbatim, and the revision's tags (current display names via [tagNameOf], raw
 * stable ids when no resolver is wired) and merchant.
 */
internal fun transactionAnnotationHistoryLine(
    entry: com.unifiedledger.application.TransactionAnnotationHistoryEntry,
    tagNameOf: ((String) -> String)?,
): String {
    val tags =
        if (entry.tagIds.isEmpty()) {
            "无"
        } else {
            entry.tagIds.joinToString("、") { tag -> tagNameOf?.invoke(tag.value) ?: tag.value }
        }
    val merchant = entry.merchantId?.value ?: "无"
    return "修订 ${entry.annotationRevision}（${entry.createdAt}）· 所见版本 ${entry.observedTransactionVersionId.value} · 请求 ${entry.requestId} · 标签：$tags · 商家：$merchant"
}

/**
 * D-369 C: the one expandable 技术信息 control of the secondary surfaces. Collapsed by default; the
 * toggle carries a readable 展开/收起 label, the visible rows are the exact stored values and the
 * TalkBack sentence comes from the SAME [TechnicalInfoDisclosure], so the announced content matches
 * what is on screen in both states. Nothing here deletes an identifier, request id or diagnostic
 * code — collapsing only moves it out of the normal user rows.
 *
 * The toggle node merges its descendants and carries that one description, and the expanded body is
 * stripped of its own semantics, so TalkBack announces each value exactly once (C-SPEC-08) while the
 * visible text still reads the full original values. The toggle row keeps at least a 48 dp touch
 * height; long values are never truncated to fit it.
 */
@Composable
internal fun TechnicalInfoSection(
    rows: List<TechnicalInfoRow>,
    toggleKey: Any,
) {
    var expanded by remember(toggleKey) { mutableStateOf(false) }
    val disclosure = cTechnicalInfoDisclosure(rows, expanded)
    Column(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(onClickLabel = disclosure.toggleLabel) { expanded = !expanded }
                    .semantics(mergeDescendants = true) { contentDescription = disclosure.spokenText() }
                    .padding(vertical = 4.dp),
        ) {
            Text(disclosure.header, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Text(if (expanded) "▾" else "▸", style = MaterialTheme.typography.bodySmall)
        }
        if (expanded) {
            Text(
                disclosure.visibleText(),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}
