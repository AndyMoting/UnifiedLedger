package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.MonthlyActivity
import com.unifiedledger.application.PresentationSummaryLabel
import com.unifiedledger.application.presentationAmountText
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.MonthlyRegionState
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.miuix.MiuixTextKey
import com.unifiedledger.ui.monthRegionHeadline
import com.unifiedledger.ui.monthlyRegionState
import com.unifiedledger.ui.theme.LocalUiTokens

/** §9.9 汇总卡：外边距 `8 16 0`、padding 16、圆角 16. The card owns its own page edge (r1 P2-2). */
private val HIG_SUMMARY_TOP_MARGIN = 8.dp
private val HIG_SUMMARY_SIDE_MARGIN = 16.dp
private val HIG_SUMMARY_PADDING = 16.dp
private val HIG_SUMMARY_RADIUS = 16.dp

/** §9.9 hero 与双列之间的 12dp 间距、双列 gap 12. */
private val HIG_SUMMARY_GAP = 12.dp

/**
 * §5 表外的「汇总卡数值 15/20/600」：`subhead` 的 15/20 加 600 字重与等宽数字.
 *
 * `private val`, not `const val`: [FontWeight] is not a compile-time-constant type, so a `const val` here
 * is a compile error (`TYPE_CANT_BE_USED_FOR_CONST_VAL`). The sibling string below stays `const`.
 */
private val HIG_SUMMARY_VALUE_WEIGHT = FontWeight.SemiBold
private const val HIG_SUMMARY_TABULAR_FIGURES = "tnum"

/** The absence glyph of a month whose amounts may not be stated (§9.9 「—」, the frozen P8 dash). */
internal const val HIG_SUMMARY_ABSENCE_TEXT: String = "—"

/** The existing reload affordance word (`P8SummaryCard` 的「重新加载该月」). */
internal const val HIG_SUMMARY_RELOAD_TEXT: String = "重新加载该月"

/** The concise empty-month summary line (no repeated year-month). */
internal const val HIG_SUMMARY_EMPTY_MONTH_TEXT: String = "这个月还没有交易"

/**
 * One currency's three §9.9 values, already formatted by the display contract. [currencyCode] is kept
 * so a caller can tell which currency a block belongs to; the three texts each carry the code too
 * (`-12.34 CNY`), because D-120 forbids combining currencies and a bare number would.
 */
internal data class HigSummaryRow(
    val currencyCode: String,
    val balanceText: String,
    val netExpenseText: String,
    val ordinaryIncomeText: String,
)

/**
 * The home summary card's whole projection: the per-currency rows, the frozen month-region copy when
 * no amount may be stated, and whether the reload affordance exists.
 *
 * It reads the SAME `MonthlyActivity.currencies[]` fields the P8 card folds
 * (`balanceMinorUnits` / `netExpenseMinorUnits` / `ordinaryIncomeMinorUnits`), so the two design
 * families cannot disagree about the month. A month that is not `LOADED` yields NO rows — a dash and
 * the region's own copy instead of a zero the ledger never stated (R-Q06-4).
 */
internal data class HigSummaryPresentation(
    val rows: List<HigSummaryRow>,
    val placeholder: String?,
    val showsReload: Boolean,
    /** True for a loaded month that simply has no transactions yet (empty-month copy, no month repeat). */
    val showsEmptyMonth: Boolean = false,
)

/** Builds the card's projection; pure, so the summary rows are asserted without a composition. */
internal fun higSummaryPresentation(
    activity: MonthlyActivity?,
    reloadRequired: Boolean,
    reloadPossible: Boolean = true,
): HigSummaryPresentation {
    val region = monthlyRegionState(activity, reloadRequired)
    val rows =
        if (region == MonthlyRegionState.LOADED) {
            activity?.currencies.orEmpty().map { row ->
                HigSummaryRow(
                    currencyCode = row.currency.code,
                    balanceText = presentationAmountText(row.balanceMinorUnits, row.currency),
                    netExpenseText = presentationAmountText(row.netExpenseMinorUnits, row.currency),
                    ordinaryIncomeText = presentationAmountText(row.ordinaryIncomeMinorUnits, row.currency),
                )
            }
        } else {
            emptyList()
        }
    return HigSummaryPresentation(
        rows = rows,
        placeholder =
            if (rows.isEmpty()) {
                monthRegionHeadline(
                    state = region,
                    monthLabel = activity?.month?.toString().orEmpty(),
                    transactionCount = activity?.currencies?.firstOrNull()?.transactionCount ?: 0,
                    reloadPossible = reloadPossible,
                )
            } else {
                null
            },
        showsReload = reloadRequired && reloadPossible,
        showsEmptyMonth = region == MonthlyRegionState.EMPTY_MONTH,
    )
}

/**
 * D-S3-2-7's one render-site helper: an already-formatted amount goes through [maskAmountText] only
 * while [masked] holds. Every HIG screen calls it at the point where the text is BOTH painted and put
 * into a `contentDescription`, so the visible string and the announced string are the same value and
 * masking can never reach a draft, an export or a projection.
 */
internal fun higMaskedAmount(
    text: String,
    masked: Boolean,
): String = if (masked) maskAmountText(text) else text

/**
 * The §9.9 home summary card: one `grouped2` block of radius 16 with 16 padding.
 *
 * `internal`, like [HigSummaryPresentation] itself: the projection is an in-module presentation type, so a
 * public composable taking it would expose an internal type (`EXPOSED_PARAMETER_TYPE`). The only caller is
 * the home screen in the same module.
 *
 * Per currency it paints the hero (「结余」 label in `caption1 label2` over the `title2` tabular value),
 * a 1dp separator and the two equal columns 「净支出（含退款）」/「普通收入」 (each label
 * `caption1 label2`, value 15/20/600 tabular). The three labels are the frozen summary vocabulary
 * ([PresentationSummaryLabel]), so the card and the TalkBack sentence use the words the display
 * contract already froze. Multiple currencies become stacked blocks (D-120: never one combined number),
 * and when [HigSummaryPresentation.rows] is empty the hero states the dash plus the frozen month-region
 * copy — never an invented zero. The three-point pager of the P8 card is deliberately absent
 * (§10.1 item 4).
 */
@Composable
internal fun HigSummaryCard(
    presentation: HigSummaryPresentation,
    modifier: Modifier = Modifier,
    onReloadMonth: (() -> Unit)? = null,
) {
    val tokens = LocalUiTokens.current
    val masked = LocalAmountMask.current
    Surface(
        color = tokens.grouped2,
        shape = RoundedCornerShape(HIG_SUMMARY_RADIUS),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = HIG_SUMMARY_SIDE_MARGIN, end = HIG_SUMMARY_SIDE_MARGIN, top = HIG_SUMMARY_TOP_MARGIN),
    ) {
        Column(Modifier.fillMaxWidth().padding(HIG_SUMMARY_PADDING)) {
            if (presentation.rows.isEmpty()) {
                SummaryHero(
                    label = PresentationSummaryLabel.BALANCE.text,
                    value = HIG_SUMMARY_ABSENCE_TEXT,
                )
                presentation.placeholder?.let { placeholder ->
                    Spacer(Modifier.height(tokens.spacing.s12))
                    HorizontalDivider(thickness = 1.dp, color = tokens.separator)
                    Spacer(Modifier.height(tokens.spacing.s12))
                    Text(
                        text = if (presentation.showsEmptyMonth) HIG_SUMMARY_EMPTY_MONTH_TEXT else placeholder,
                        style = tokens.type.footnote,
                        color = tokens.label2,
                    )
                }
            } else {
                presentation.rows.forEachIndexed { index, row ->
                    if (index > 0) {
                        Spacer(Modifier.height(tokens.spacing.s20))
                    }
                    SummaryHero(
                        label = PresentationSummaryLabel.BALANCE.text,
                        value = higMaskedAmount(row.balanceText, masked),
                    )
                    Spacer(Modifier.height(HIG_SUMMARY_GAP))
                    HorizontalDivider(thickness = 1.dp, color = tokens.separator)
                    Spacer(Modifier.height(HIG_SUMMARY_GAP))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(HIG_SUMMARY_GAP),
                    ) {
                        SummaryColumn(
                            label = PresentationSummaryLabel.NET_EXPENSE.text,
                            value = higMaskedAmount(row.netExpenseText, masked),
                            valueStyle = summaryValueStyle(tokens.type.subhead),
                            modifier = Modifier.weight(1f),
                        )
                        SummaryColumn(
                            label = PresentationSummaryLabel.ORDINARY_INCOME.text,
                            value = higMaskedAmount(row.ordinaryIncomeText, masked),
                            valueStyle = summaryValueStyle(tokens.type.subhead),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            if (presentation.showsReload && onReloadMonth != null) {
                // 2026-12-12 外观迁移（D-375）：次要动作换成组件库文字键（无底色、主色字），文案与出现
                // 条件（需要重新加载该月且宿主接了月份游标）不变。
                Spacer(Modifier.height(tokens.spacing.s8))
                MiuixTextKey(
                    text = HIG_SUMMARY_RELOAD_TEXT,
                    onClick = onReloadMonth,
                )
            }
        }
    }
}

/** §9.9 hero: the `caption1` label over the `title2` tabular value. */
@Composable
private fun SummaryHero(
    label: String,
    value: String,
) {
    val tokens = LocalUiTokens.current
    Column(Modifier.fillMaxWidth()) {
        Text(text = label, style = tokens.type.caption1, color = tokens.label2)
        Text(text = value, style = tokens.type.title2, color = tokens.label, maxLines = 1)
    }
}

/** §9.9 双列的一列：`caption1` 标签 + 15/20/600 等宽数值。 */
@Composable
private fun SummaryColumn(
    label: String,
    value: String,
    valueStyle: TextStyle,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUiTokens.current
    Column(modifier) {
        Text(text = label, style = tokens.type.caption1, color = tokens.label2)
        Text(text = value, style = valueStyle, color = tokens.label, maxLines = 1)
    }
}

/** §5 表外的「汇总卡数值 15/20/600」：等宽数字 + 600 字重叠在给定的角色上. */
internal fun summaryValueStyle(base: TextStyle): TextStyle = base.copy(fontWeight = HIG_SUMMARY_VALUE_WEIGHT, fontFeatureSettings = HIG_SUMMARY_TABULAR_FIGURES)
