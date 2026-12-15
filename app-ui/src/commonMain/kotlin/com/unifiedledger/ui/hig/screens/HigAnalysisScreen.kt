package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.BudgetMonthResult
import com.unifiedledger.application.BudgetMonthViewResult
import com.unifiedledger.application.LedgerCurrentState
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.MonthlyCategoryCurrencyTotal
import com.unifiedledger.application.MonthlyTrend
import com.unifiedledger.application.SummarizeLedgerActivity
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.AndroidCategoryShareSection
import com.unifiedledger.ui.BUDGET_UNCONFIGURED_SHORT_TEXT
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.androidCategoryShareSections
import com.unifiedledger.ui.budgetIsUnconfigured
import com.unifiedledger.ui.budgetObservationRowText
import com.unifiedledger.ui.budgetRegionHeadline
import com.unifiedledger.ui.budgetScopeLabel
import com.unifiedledger.ui.categoryRegionPlaceholderText
import com.unifiedledger.ui.categoryShareNoChartText
import com.unifiedledger.ui.categoryTotalsText
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.components.hig.HigPeriodSwitch
import com.unifiedledger.ui.components.hig.HigProgressBar
import com.unifiedledger.ui.components.hig.HigShareBars
import com.unifiedledger.ui.components.hig.HigSummaryCard
import com.unifiedledger.ui.components.hig.HigTrendBars
import com.unifiedledger.ui.components.hig.higBudgetProgress
import com.unifiedledger.ui.components.hig.higBudgetProgressLineText
import com.unifiedledger.ui.components.hig.higMaskedAmount
import com.unifiedledger.ui.components.hig.higShareBarRows
import com.unifiedledger.ui.components.hig.higSummaryPresentation
import com.unifiedledger.ui.components.hig.higTrendAxisTicks
import com.unifiedledger.ui.components.hig.higTrendBarSeries
import com.unifiedledger.ui.components.hig.higTrendHasMovement
import com.unifiedledger.ui.components.hig.higTrendMagnitude
import com.unifiedledger.ui.components.hig.summaryValueStyle
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.ledgerDisplayName
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixGroupHeader
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.monthStepEdges
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.trendRegionPlaceholderText
import com.unifiedledger.ui.trendRegionState
import kotlinx.datetime.YearMonth
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** §10.5 item 2: the page's large title (the toolbar title is the same frozen tab word, §9.2). */
internal const val HIG_ANALYSIS_TITLE: String = "分析"

/** §10.5 item 5: the share card's heading, verbatim from the spec. */
internal const val HIG_ANALYSIS_SHARE_TITLE: String = "分类占比 · 支出"

/** §10.5 item 5's exact detail block: the existing P8 category-table title (`分类明细`). */
internal const val HIG_ANALYSIS_DETAIL_LABEL: String = "分类明细"

/** The existing explicit uncategorized row label (`P503CategoryRegion`, P703SPEC-09). */
internal const val HIG_ANALYSIS_UNCATEGORIZED_LABEL: String = "无分类（账户未映射分类）"

/** §10.5 item 6: the trend card's heading, verbatim from the spec. */
internal const val HIG_ANALYSIS_TREND_TITLE: String = "月度净支出"

/** §10.5 item 8: the group heading, verbatim from the spec. */
internal const val HIG_ANALYSIS_MORE_HEADER: String = "更多分析"

/** §10.5 item 8's four entry rows, each the EXISTING word of the surface it opens. */
internal const val HIG_ANALYSIS_REPORT_ROW_TITLE: String = "本期全部明细"
internal const val HIG_ANALYSIS_CALENDAR_ROW_TITLE: String = "收支日历"
internal const val HIG_ANALYSIS_BUDGET_CONFIG_ROW_TITLE: String = "预算配置"

/** §10.5 item 8's first entry row and §12.3's page word: 「商家」. */
internal const val HIG_ANALYSIS_MERCHANT_ROW_TITLE: String = "商家"

/** §10.5 item 7: the budget card's heading word; the period is no longer repeated in the title. */
internal const val HIG_ANALYSIS_BUDGET_LABEL: String = "预算"

/** §10.5 item 2's subtitle fallback when neither month cursor resolves (the P8 home's own word). */
internal const val HIG_ANALYSIS_DEFAULT_PERIOD: String = "本月"

/** The existing empty-ledger line of the analysis page (`P503AnalysisScreen`), verbatim. */
internal const val HIG_ANALYSIS_EMPTY_TEXT: String = "账本为空，还没有任何交易。"

/** §10.5 item 7's heading: 「预算」 (the selected month is already shown by the period switch above). */
internal fun higAnalysisBudgetTitle(): String = HIG_ANALYSIS_BUDGET_LABEL

/**
 * The §10.5 item 8 entry rows, each present only when the host wired its EXISTING route (no dead row):
 * 「商家」 (S4-5b: the merchant-accumulation page), 本期全部明细 (the period report drilldown), 收支日历
 * and 预算配置. The field order is NOT the row order: §10.5 item 8 lists the rows 商家、报表下钻、日历、
 * 预算配置, and the body paints them in that order.
 */
internal data class HigAnalysisMoreEntries(
    val reportDrilldown: Boolean,
    val calendar: Boolean,
    val budgetConfig: Boolean,
    val merchant: Boolean,
) {
    val any: Boolean get() = reportDrilldown || calendar || budgetConfig || merchant
}

/** Builds the entry availability from the host's wired callbacks; pure, so the gate is testable. */
internal fun higAnalysisMoreEntries(
    onOpenReportDrilldown: (() -> Unit)?,
    onOpenCalendar: (() -> Unit)?,
    onOpenBudgetConfig: (() -> Unit)?,
    onOpenMerchantAccumulation: (() -> Unit)? = null,
): HigAnalysisMoreEntries =
    HigAnalysisMoreEntries(
        reportDrilldown = onOpenReportDrilldown != null,
        calendar = onOpenCalendar != null,
        budgetConfig = onOpenBudgetConfig != null,
        merchant = onOpenMerchantAccumulation != null,
    )

/** The group exists only when at least one of its rows exists — never an empty 更多分析 header. */
internal fun higAnalysisShowsMoreAnalysis(entries: HigAnalysisMoreEntries): Boolean = entries.any

/**
 * The existing trend line of one month with its amounts masked ONE BY ONE (D-S3-3-7). The frozen
 * `trendMonthLineText` formats its amounts internally, so masking its whole output would also mask the
 * month number; this restates the SAME words and formats the same fields through `formatMinorUnits`,
 * then masks only the numeric amounts. With `masked = false` the result is byte-identical to
 * `trendMonthLineText(month)` (asserted in commonTest).
 */
internal fun higTrendMonthLineText(
    month: MonthlyActivity,
    masked: Boolean,
): String {
    val values =
        if (month.currencies.isEmpty()) {
            HIG_TREND_MONTH_EMPTY_TEXT
        } else {
            month.currencies.joinToString("；") { row ->
                "${row.currency.code} $HIG_TREND_ORDINARY_INCOME_LABEL " +
                    higMaskedAmount(formatMinorUnits(row.ordinaryIncomeMinorUnits, row.currency.precision), masked) +
                    "，$HIG_TREND_NET_EXPENSE_ROW_LABEL " +
                    higMaskedAmount(formatMinorUnits(row.netExpenseMinorUnits, row.currency.precision), masked) +
                    "，$HIG_TREND_BALANCE_LABEL " +
                    higMaskedAmount(formatMinorUnits(row.balanceMinorUnits, row.currency.precision), masked)
            }
        }
    return "${month.month}：$values"
}

/** The frozen words of `trendMonthLineText` (no new product copy; only where the mask is applied differs). */
internal const val HIG_TREND_MONTH_EMPTY_TEXT: String = "该月无交易"
internal const val HIG_TREND_ORDINARY_INCOME_LABEL: String = "普通收入"
internal const val HIG_TREND_NET_EXPENSE_ROW_LABEL: String = "净支出"
internal const val HIG_TREND_BALANCE_LABEL: String = "结余"

/** B2: one currency's exact masked texts inside a fallback month row. */
internal data class HigTrendCurrencyBlock(
    val currencyCode: String,
    val netExpenseText: String,
    val ordinaryIncomeText: String,
    val balanceText: String,
)

/** B2: the structured fallback row of one month (left month label + per-currency blocks). */
internal data class HigTrendMonthFallbackRow(
    val monthLabel: String,
    val blocks: List<HigTrendCurrencyBlock>,
    val emptyText: String? = null,
)

/** B2: projects one month into the structured fallback layout, currency by currency (never merged). */
internal fun higTrendMonthFallbackRow(
    month: MonthlyActivity,
    masked: Boolean,
): HigTrendMonthFallbackRow =
    if (month.currencies.isEmpty()) {
        HigTrendMonthFallbackRow(
            monthLabel = month.month.toString(),
            blocks = emptyList(),
            emptyText = HIG_TREND_MONTH_EMPTY_TEXT,
        )
    } else {
        HigTrendMonthFallbackRow(
            monthLabel = month.month.toString(),
            blocks =
                month.currencies.map { row ->
                    HigTrendCurrencyBlock(
                        currencyCode = row.currency.code,
                        netExpenseText =
                            higMaskedAmount(formatMinorUnits(row.netExpenseMinorUnits, row.currency.precision), masked),
                        ordinaryIncomeText =
                            higMaskedAmount(formatMinorUnits(row.ordinaryIncomeMinorUnits, row.currency.precision), masked),
                        balanceText =
                            higMaskedAmount(formatMinorUnits(row.balanceMinorUnits, row.currency.precision), masked),
                    )
                },
        )
    }

/** B2: one indivisible metric unit — label + non-breaking space + amount. */
internal fun higTrendMetricUnitText(
    label: String,
    amountText: String,
): String = "$label $amountText"

/** One row of the share card's exact detail: the category name and its masked exact amount. */
internal data class HigAnalysisDetailRow(
    val name: String,
    val amountText: String,
)

/**
 * The share card's exact detail (the P8 「分类明细」 table, r1 P2-3): EVERY category of every currency
 * section — zero and net-negative ones included — with its exact signed amount. The projection is the
 * existing `exactRows` (`androidCategoryShareSections`), so no 口径 is re-derived; only the amount is
 * masked at this one render point.
 */
internal fun higAnalysisShareDetailRows(
    sections: List<AndroidCategoryShareSection>,
    masked: Boolean,
): List<HigAnalysisDetailRow> =
    sections.flatMap { section ->
        section.exactRows.map { row ->
            HigAnalysisDetailRow(
                name = row.name,
                amountText =
                    higMaskedAmount(
                        formatMinorUnits(row.amountMinorUnits, section.currency.precision) + " " + section.currency.code,
                        masked,
                    ),
            )
        }
    }

/** The explicit 无分类 totals line with its amounts masked, or `null` when the month has none. */
internal fun higAnalysisUncategorizedText(
    totals: List<MonthlyCategoryCurrencyTotal>,
    masked: Boolean,
): String? = if (totals.isEmpty()) null else higMaskedAmount(categoryTotalsText(totals), masked)

/**
 * The TOTAL observation's own line (`P503BudgetPresentation.budgetObservationRowText`'s words) with its
 * amounts masked ONE BY ONE (r2 P1-1). The frozen line formats 「已用 / 剩余 / 超支」 internally, so
 * masking its whole output is not the same operation; this restates the SAME words and masks only the
 * three numeric runs. With `masked = false` the result is byte-identical to the frozen line (asserted in
 * commonTest).
 *
 * A no-limit (configured-but-closed) budget has no amount at all, so the frozen sentence is returned
 * verbatim — there is nothing to mask in it.
 */
internal fun higBudgetTotalRowText(
    observation: BudgetMonthResult.Success,
    masked: Boolean,
): String {
    val budget = observation.budgetMonth
    val limit = budget.limitMinorUnits ?: return budgetObservationRowText(observation, { null })
    val precision = budget.currency.precision
    val label = budgetScopeLabel(budget.scope, { null })
    val used = higMaskedAmount(formatMinorUnits(budget.netExpenseMinorUnits, precision), masked)
    val remaining =
        budget.remainingMinorUnits
            ?.let { value -> higMaskedAmount(formatMinorUnits(value, precision), masked) }
            .orEmpty()
    val overspent = budget.overspentMinorUnits ?: 0L
    val base = "$label：已用 $used，剩余 $remaining"
    return if (overspent > 0L) {
        "$base，超支 ${higMaskedAmount(formatMinorUnits(overspent, precision), masked)}"
    } else {
        base
    }
}

/**
 * The budget card's state line, used exactly when [higBudgetProgress] yields no progress face.
 *
 * Reachable states, each mapped to the existing copy: a configured-but-CLOSED total (`limit == null`,
 * no amount), a MONITORED total whose percentage the fail-closed rules refuse — a zero limit
 * (`limit <= 0`) and a refund month (`used < 0`) both land here WITH amounts, so this line masks them
 * (r2 P1-1) — and the unconfigured / not-loaded / inconsistent / unavailable sentences. No state is
 * invented and no amount escapes the mask.
 */
internal fun higAnalysisBudgetStateText(
    view: BudgetMonthViewResult?,
    masked: Boolean,
): String {
    val total = (view as? BudgetMonthViewResult.Success)?.view?.total
    if (total != null) return higBudgetTotalRowText(total, masked)
    return if (budgetIsUnconfigured(view)) BUDGET_UNCONFIGURED_SHORT_TEXT else budgetRegionHeadline(view)
}

/**
 * The §10.5 analysis tab: the large title 「分析」 with 「{账本} · {期间}」, the period switch, the
 * summary card, the 「分类占比 · 支出」 card (bars + the exact detail + 无分类), the 「月度净支出」 card and
 * the 「更多分析」 entry rows.
 *
 * Data comes from the SAME projections the P8 page reads — `monthlyActivity` for the summary, the share
 * rows and the exact detail; `trend` for the bars or the frozen text lines; `budgetView` for the budget
 * card. r1 P1-3: the HIG page no longer composes the P8 budget region, the P8 trend region or the P8
 * report slot — those read no mask switch and would print plaintext amounts beside the masked cards.
 * Their affordances survive as the 更多分析 rows, each wired to the SAME existing host route the P8
 * surfaces use (report drilldown / calendar / budget config); the report BODY itself is not inlined.
 *
 * Fail-closed everywhere (D-S3-3-5): a not-loaded month states the existing not-loaded copy, a refused
 * chart states its reason instead of a zero bar, the trend paints bars only on the ledger's configured
 * currency, and the budget card exists only when the host wired the budget surface. The scroll state is
 * the host's (`scrollState`), so the report drilldown keeps the page position.
 */
@Composable
internal fun HigAnalysisScreen(
    state: LedgerCurrentState,
    summarizeActivity: SummarizeLedgerActivity,
    showMonthlyRegion: Boolean = false,
    selectedMonth: YearMonth? = null,
    resolvedCurrentMonth: YearMonth? = null,
    selectableMonths: List<YearMonth> = emptyList(),
    monthlyActivity: MonthlyActivity? = null,
    monthlyReloadRequired: Boolean = false,
    trend: MonthlyTrend? = null,
    onSelectMonth: (YearMonth) -> Unit = {},
    onAnalysisMonthShift: (Int) -> Unit = {},
    interactionsEnabled: Boolean = true,
    /**
     * Read ONLY as the wiring fact: `null` means this graph wired no budget surface, so the HIG page
     * paints no budget card at all (the P8 rule, no dead region). Its CONTENT is deliberately not
     * composed (r1 P1-3): `P503BudgetRegion` reads no mask switch and would print plaintext amounts
     * beside the masked cards; the card and the 预算配置 row carry the surface's affordances instead.
     */
    budgetRegion: (@Composable () -> Unit)? = null,
    budgetView: BudgetMonthViewResult? = null,
    targetCurrency: CurrencyUnit? = null,
    onOpenReportDrilldown: (() -> Unit)? = null,
    onOpenCalendar: (() -> Unit)? = null,
    onOpenBudgetConfig: (() -> Unit)? = null,
    /**
     * S4-5b (spec §10.5 item 8/§12.3): the 更多分析 「商家」 row opens the merchant-accumulation page.
     * `null` renders no row (an unwired graph, or a period no row could open), so the page never offers
     * a dead entry.
     */
    onOpenMerchantAccumulation: (() -> Unit)? = null,
    scrollState: ScrollState,
) {
    val tokens = LocalUiTokens.current
    val masked = LocalAmountMask.current
    // DEF-B (D-268): the empty-ledger fact is the same aggregate the P8 page reads, never the bounded page.
    val summary = remember(state, summarizeActivity) { summarizeActivity.summarizeAggregate(state) }
    val periodLabel = (selectedMonth ?: resolvedCurrentMonth)?.toString() ?: HIG_ANALYSIS_DEFAULT_PERIOD
    val edges = monthStepEdges(selectedMonth, resolvedCurrentMonth, selectableMonths)
    val moreEntries = higAnalysisMoreEntries(onOpenReportDrilldown, onOpenCalendar, onOpenBudgetConfig, onOpenMerchantAccumulation)
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(scrollState),
    ) {
        HigLargeTitle(title = HIG_ANALYSIS_TITLE, subtitle = ledgerDisplayName(state.ledgerId))
        if (summary.totalTransactionCount == 0) {
            Text(
                text = HIG_ANALYSIS_EMPTY_TEXT,
                style = tokens.type.headline,
                color = tokens.label,
                modifier = Modifier.fillMaxWidth().padding(tokens.spacing.s16),
            )
        }
        if (!showMonthlyRegion) return@Column
        HigPeriodSwitch(
            label = periodLabel,
            onPrevious = edges.previous?.let { month -> { onSelectMonth(month) } }?.takeIf { interactionsEnabled },
            onNext = edges.next?.let { month -> { onSelectMonth(month) } }?.takeIf { interactionsEnabled },
            // The calendar entry is no longer needed on the switch: its own 更多分析 row (below) is the
            // one calendar affordance of the page, so the switch renders no second control.
            onOpenCalendar = null,
        )
        HigSummaryCard(
            presentation =
                higSummaryPresentation(
                    activity = monthlyActivity,
                    reloadRequired = monthlyReloadRequired,
                    reloadPossible = (selectedMonth ?: resolvedCurrentMonth) != null,
                ),
            onReloadMonth =
                if (monthlyReloadRequired) {
                    (selectedMonth ?: resolvedCurrentMonth)?.let { month -> { onSelectMonth(month) } }
                } else {
                    null
                },
        )
        HigAnalysisShareCard(
            activity = monthlyActivity,
            reloadRequired = monthlyReloadRequired,
            masked = masked,
        )
        HigAnalysisTrendCard(
            trend = trend,
            reloadRequired = monthlyReloadRequired,
            targetCurrency = targetCurrency,
            masked = masked,
            highlightMonth = selectedMonth ?: resolvedCurrentMonth,
        )
        if (budgetRegion != null) {
            // r1 P1-3/P2-4: the P8 budget region is NOT composed here (it reads no mask switch), so the
            // card is the budget surface of this page: the TOTAL progress face, or the existing state
            // sentence when no monitored total exists. The 预算配置 row below keeps the route.
            HigAnalysisCard(title = higAnalysisBudgetTitle()) {
                val progress = higBudgetProgress(budgetView, masked)
                if (progress != null) {
                    Text(
                        text = higBudgetProgressLineText(progress.usedText, progress.limitText),
                        style = tokens.type.footnote,
                        color = tokens.label2,
                    )
                    Spacer(Modifier.height(tokens.spacing.s8))
                    HigProgressBar(fraction = progress.fraction)
                    Spacer(Modifier.height(tokens.spacing.s4))
                    Text(
                        text = progress.percentText,
                        style = summaryValueStyle(tokens.type.subhead),
                        color = tokens.label,
                    )
                } else {
                    Text(
                        text = higAnalysisBudgetStateText(budgetView, masked),
                        style = tokens.type.footnote,
                        color = tokens.label2,
                    )
                }
            }
        }
        if (higAnalysisShowsMoreAnalysis(moreEntries)) {
            // 2026-12-12 外观迁移（D-375）：更多分析从旧族的分组列表换成新族的「组头 + 卡片 + 行」，
            // 行的顺序、文案与「只有接了线的入口才显示」的门都不变，行尾仍是导航雪佛龙。
            Column(Modifier.fillMaxWidth()) {
                MiuixGroupHeader(HIG_ANALYSIS_MORE_HEADER)
                val entryRows =
                    listOfNotNull(
                        onOpenMerchantAccumulation?.let { open -> HIG_ANALYSIS_MERCHANT_ROW_TITLE to open },
                        onOpenReportDrilldown?.let { open -> HIG_ANALYSIS_REPORT_ROW_TITLE to open },
                        onOpenCalendar?.let { open -> HIG_ANALYSIS_CALENDAR_ROW_TITLE to open },
                        onOpenBudgetConfig?.let { open -> HIG_ANALYSIS_BUDGET_CONFIG_ROW_TITLE to open },
                    )
                MiuixCardGroup {
                    entryRows.forEachIndexed { index, (title, open) ->
                        if (index > 0) MiuixRowDivider()
                        BasicComponent(
                            title = title,
                            titleColor = BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.onBackground),
                            onClick = open,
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
        }
        Spacer(Modifier.height(tokens.spacing.s24))
    }
}

/**
 * §10.5 item 5's card: the per-currency share bars, their explicit refusal reasons, the exact
 * 「分类明细」 rows (r1 P2-3: every category, zero and negative included) and the explicit 无分类 line.
 */
@Composable
private fun HigAnalysisShareCard(
    activity: MonthlyActivity?,
    reloadRequired: Boolean,
    masked: Boolean,
) {
    val tokens = LocalUiTokens.current
    val placeholder = categoryRegionPlaceholderText(reloadRequired)
    if (placeholder != null) {
        HigAnalysisCard(title = HIG_ANALYSIS_SHARE_TITLE) {
            Text(text = placeholder, style = tokens.type.footnote, color = tokens.label2)
        }
        return
    }
    val sections = remember(activity) { androidCategoryShareSections(activity?.expenseCategories.orEmpty()) }
    val uncategorized = activity?.uncategorizedExpenseTotals.orEmpty()
    if (sections.isEmpty() && uncategorized.isEmpty()) return
    val detailRows = higAnalysisShareDetailRows(sections, masked)
    val uncategorizedText = higAnalysisUncategorizedText(uncategorized, masked)
    HigAnalysisCard(title = HIG_ANALYSIS_SHARE_TITLE) {
        sections.forEach { section ->
            if (section.rendersBars) {
                HigShareBars(rows = higShareBarRows(section.currency, section.chartRows, masked))
            } else {
                section.failure?.let { reason ->
                    Text(text = categoryShareNoChartText(reason), style = tokens.type.footnote, color = tokens.label2)
                }
            }
        }
        if (detailRows.isNotEmpty()) {
            Spacer(Modifier.height(tokens.spacing.s12))
            Text(text = HIG_ANALYSIS_DETAIL_LABEL, style = tokens.type.footnote, color = tokens.label2)
            detailRows.forEach { row ->
                HigAnalysisDetailLine(name = row.name, amountText = row.amountText)
            }
        }
        if (uncategorizedText != null) {
            Spacer(Modifier.height(tokens.spacing.s8))
            Text(text = HIG_ANALYSIS_UNCATEGORIZED_LABEL, style = tokens.type.footnote, color = tokens.label2)
            Text(text = uncategorizedText, style = tokens.type.footnote, color = tokens.label2)
        }
    }
}

/** One exact-detail line: the name on the left and the masked amount on the right (one merged node). */
@Composable
private fun HigAnalysisDetailLine(
    name: String,
    amountText: String,
) {
    val tokens = LocalUiTokens.current
    Column(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { contentDescription = "$name，$amountText" },
    ) {
        Text(
            text = name,
            style = tokens.type.footnote,
            color = tokens.label,
        )
        Text(
            text = amountText,
            style = tokens.type.footnote,
            color = tokens.label2,
        )
    }
}

/**
 * §10.5 item 6's card: the bars on the ledger's configured currency when the whole window carries it,
 * otherwise the frozen per-month TEXT totals (never side-by-side currencies: D-120 / D-S3-3-5).
 */
@Composable
private fun HigAnalysisTrendCard(
    trend: MonthlyTrend?,
    reloadRequired: Boolean,
    targetCurrency: CurrencyUnit?,
    masked: Boolean,
    highlightMonth: kotlinx.datetime.YearMonth? = null,
) {
    val tokens = LocalUiTokens.current
    val placeholder = trendRegionPlaceholderText(trendRegionState(trend, reloadRequired))
    if (placeholder != null) {
        HigAnalysisCard(title = HIG_ANALYSIS_TREND_TITLE) {
            Text(text = placeholder, style = tokens.type.footnote, color = tokens.label2)
        }
        return
    }
    // An all-zero / empty window (empty ledger) keeps the page's concise empty state: no card and no
    // twelve "该月无交易" rows. The multi-currency text fallback stays for real non-empty data only.
    if (!higTrendHasMovement(trend)) return
    val bars =
        remember(trend, targetCurrency, masked, highlightMonth) {
            higTrendBarSeries(trend, targetCurrency, masked, highlightMonth)
        }
    val axisTicks =
        remember(bars, targetCurrency, masked) {
            val currency = targetCurrency
            if (currency == null || bars.isEmpty()) {
                emptyList()
            } else {
                higTrendAxisTicks(
                    peakMinorUnits = bars.maxOf { bar -> higTrendMagnitude(bar.minorUnits) },
                    precision = currency.precision,
                    masked = masked,
                )
            }
        }
    HigAnalysisCard(title = HIG_ANALYSIS_TREND_TITLE) {
        if (bars.isNotEmpty()) {
            HigTrendBars(bars = bars, axisTicks = axisTicks)
        } else {
            trend?.months?.forEach { month ->
                HigTrendMonthFallbackLine(month = month, masked = masked)
            }
        }
    }
}

/** B2: the compact two-line fallback row for one month (no orphan amount wrap on narrow screens). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun HigTrendMonthFallbackLine(
    month: MonthlyActivity,
    masked: Boolean,
) {
    val tokens = LocalUiTokens.current
    val row = remember(month, masked) { higTrendMonthFallbackRow(month, masked) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = tokens.spacing.s4),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = row.monthLabel,
            style = tokens.type.footnote,
            color = tokens.label2,
            modifier = Modifier.width(64.dp),
            maxLines = 1,
        )
        Column(modifier = Modifier.weight(1f)) {
            val emptyText = row.emptyText
            if (emptyText != null) {
                Text(
                    text = emptyText,
                    style = tokens.type.footnote,
                    color = tokens.label2,
                    maxLines = 1,
                    softWrap = false,
                )
            } else {
                row.blocks.forEachIndexed { index, block ->
                    if (index > 0) Spacer(Modifier.height(tokens.spacing.s4))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${block.currencyCode} $HIG_TREND_NET_EXPENSE_ROW_LABEL",
                            style = tokens.type.footnote,
                            color = tokens.label2,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Spacer(Modifier.width(tokens.spacing.s4))
                        Text(
                            text = block.netExpenseText,
                            style = summaryValueStyle(tokens.type.footnote),
                            color = tokens.label,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(tokens.spacing.s12),
                    ) {
                        Text(
                            text = higTrendMetricUnitText(HIG_TREND_ORDINARY_INCOME_LABEL, block.ordinaryIncomeText),
                            style = tokens.type.footnote,
                            color = tokens.label2,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Text(
                            text = higTrendMetricUnitText(HIG_TREND_BALANCE_LABEL, block.balanceText),
                            style = tokens.type.footnote,
                            color = tokens.label2,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/** §6.3 卡片: a `grouped2` block, radius 16, `8 16 0` outer margin and 16 padding, with its heading. */
@Composable
private fun HigAnalysisCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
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
            Text(text = title, style = tokens.type.title3, color = tokens.label)
            Spacer(Modifier.height(tokens.spacing.s12))
            content()
        }
    }
}
