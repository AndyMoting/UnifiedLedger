package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.BudgetMonthViewResult
import com.unifiedledger.application.presentationAmountText
import com.unifiedledger.ui.theme.LocalUiTokens

/** §6.3/§9.22 进度条：高 4、圆角 2. */
private val HIG_PROGRESS_HEIGHT = 4.dp
private val HIG_PROGRESS_RADIUS = 2.dp

/** §10.5 item 7's two frozen words of the budget line. */
internal const val HIG_BUDGET_USED_LABEL: String = "已用"
internal const val HIG_BUDGET_LIMIT_LABEL: String = "总额"

/**
 * The budget card's progress face: the used and total amounts (already formatted and masked), the
 * whole-percent text and the bar's DISPLAY ratio.
 *
 * `null` means "no progress face can be drawn", which is FOUR reachable states, and the card then states
 * the existing copy through `higAnalysisBudgetStateText` instead of painting a bar:
 *
 * 1. no landed TOTAL observation at all (not loaded / no configured scope / read failed), and
 * 2. a configured-but-CLOSED total (`limitMinorUnits == null`),
 * 3. a MONITORED total whose percentage the fail-closed rule refuses — a zero limit (`limit <= 0`) and
 * 4. a refund month (negative net expense, `used < 0`) — and an intermediate overflow.
 *
 * Cases 2–4 used to carry the claim that the "existing budget region keeps its own copy"; since r1 that
 * region is no longer composed on the HIG page (it reads no mask switch), so the state sentence is the
 * card's own fallback and it masks the amounts it prints (r2/v1).
 */
internal data class HigBudgetProgress(
    val usedText: String,
    val limitText: String,
    val percentText: String,
    val fraction: Float,
)

/** §10.5 item 7's 「已用 / 总额」 line over two already-masked amounts. */
internal fun higBudgetProgressLineText(
    usedText: String,
    limitText: String,
): String = "$HIG_BUDGET_USED_LABEL $usedText / $HIG_BUDGET_LIMIT_LABEL $limitText"

/**
 * `round(used * 100 / limit)` as a whole percent, half-up, without a floating-point step — the same
 * integer discipline as the frozen `fixedTenths` of the category shares (D-S3-3-5: 与分类占比同法).
 *
 * `null` is fail-closed: a negative use, a non-positive limit, or any intermediate overflow states no
 * percentage at all instead of a wrapped or approximate one. A use above the limit is legitimate
 * (超支) and yields a percentage above 100.
 */
internal fun higPercentHalfUp(
    usedMinorUnits: Long,
    limitMinorUnits: Long,
): Long? {
    if (usedMinorUnits < 0L || limitMinorUnits <= 0L) return null
    val quotient = usedMinorUnits / limitMinorUnits
    val remainder = usedMinorUnits % limitMinorUnits
    // The scaled remainder adds at most 100 to `quotient * 100`, so the quotient bound keeps two whole
    // percent units of headroom (r1 N-1): a value that close to the ceiling states no percentage.
    if (quotient > Long.MAX_VALUE / 100L - 2L) return null
    val half = limitMinorUnits / 2L
    if (remainder > (Long.MAX_VALUE - half) / 100L) return null
    val scaled = remainder * 100L + half
    return quotient * 100L + scaled / limitMinorUnits
}

/**
 * The bar's ratio: `used / limit` clamped to `0f..1f`. Only a display ratio of two exact integers
 * leaves this function — never an amount, and an overspent budget simply fills the bar.
 */
internal fun higProgressFraction(
    usedMinorUnits: Long,
    limitMinorUnits: Long,
): Float {
    if (limitMinorUnits <= 0L) return 0f
    if (usedMinorUnits <= 0L) return 0f
    if (usedMinorUnits >= limitMinorUnits) return 1f
    return (usedMinorUnits.toFloat() / limitMinorUnits.toFloat()).coerceIn(0f, 1f)
}

/**
 * The budget card's projection over the EXISTING read result: the TOTAL observation's configured
 * limit and its exact net expense (never a category scope, never a sum of scopes — spec §3.2's
 * independent observation). A not-loaded, failed, unconfigured or closed total yields `null`; the
 * amounts go through the frozen `presentationAmountText` and are masked at this one render point.
 */
internal fun higBudgetProgress(
    view: BudgetMonthViewResult?,
    masked: Boolean,
): HigBudgetProgress? {
    val total = (view as? BudgetMonthViewResult.Success)?.view?.total ?: return null
    val budget = total.budgetMonth
    val limit = budget.limitMinorUnits ?: return null
    val used = budget.netExpenseMinorUnits
    val percent = higPercentHalfUp(used, limit) ?: return null
    return HigBudgetProgress(
        usedText = higMaskedAmount(presentationAmountText(used, budget.currency), masked),
        limitText = higMaskedAmount(presentationAmountText(limit, budget.currency), masked),
        percentText = "$percent%",
        fraction = higProgressFraction(used, limit),
    )
}

/**
 * §9.22's progress bar: a 4-high, radius-2 `fill3` track with the `tint` fill at [fraction]. The
 * value is the caller's projection; the component decides no number.
 */
@Composable
internal fun HigProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUiTokens.current
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(HIG_PROGRESS_HEIGHT)
                .clip(RoundedCornerShape(HIG_PROGRESS_RADIUS))
                .background(tokens.fill3),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(tokens.tint),
        )
    }
}
