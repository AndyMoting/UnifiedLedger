package com.unifiedledger.ui.shell

import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.maskAmountText

/**
 * Exact budget amount copy in the currency's display unit. CNY uses the product's "元" suffix;
 * other configured currencies fall back to their code. No binary floating point is involved.
 */
internal fun darkBudgetAmountText(
    minorUnits: Long,
    currency: CurrencyUnit,
): String {
    val unit = if (currency.code == "CNY") "元" else currency.code
    return "${formatMinorUnits(minorUnits, currency.precision)} $unit"
}

/**
 * Rounded integer percent using overflow-safe integer arithmetic. Returns `null` when the limit
 * is zero or negative (never divide by zero). Negative net expense yields 0%. Fractional
 * percentages round half up (explicit rounding, no floating point).
 */
internal fun darkBudgetPercentRounded(
    netExpenseMinorUnits: Long,
    limitMinorUnits: Long,
): Long? = darkBudgetExactPercentOrNull(netExpenseMinorUnits, limitMinorUnits)

private fun darkBudgetExactPercentOrNull(
    netExpenseMinorUnits: Long,
    limitMinorUnits: Long,
): Long? {
    if (limitMinorUnits <= 0L) return null
    if (netExpenseMinorUnits <= 0L) return 0L
    val whole = netExpenseMinorUnits / limitMinorUnits
    val remainder = netExpenseMinorUnits % limitMinorUnits
    var carry = 0L
    if (remainder > 0L) {
        val scaled = darkExactScaledFraction(remainder, 100L, limitMinorUnits)
        carry = scaled.whole
        // remainder < limit, so this comparison never overflows a Long.
        if (scaled.remainder >= limitMinorUnits - scaled.remainder) carry += 1L
    }
    if (whole > (Long.MAX_VALUE - carry) / 100L) return null
    return whole * 100L + carry
}

/** Bounded, explicit copy for percentages that cannot be represented as an exact Long. */
internal const val DARK_BUDGET_PERCENT_OVERFLOW_TEXT = ">9999%"

internal fun darkBudgetPercentText(
    netExpenseMinorUnits: Long,
    limitMinorUnits: Long,
): String? {
    if (limitMinorUnits <= 0L) return null
    if (netExpenseMinorUnits <= 0L) return "0%"
    val rounded = darkBudgetExactPercentOrNull(netExpenseMinorUnits, limitMinorUnits)
    return if (rounded != null) "$rounded%" else DARK_BUDGET_PERCENT_OVERFLOW_TEXT
}

/**
 * Presentation-only bar width in basis points (0..10_000), overflow-safe and division-free for
 * zero limits. A positive expense against a zero limit is full (over budget) without dividing;
 * non-positive net expense (refund) and non-positive limits with no expense clamp to empty.
 */
internal fun darkBudgetBarBasisPoints(
    netExpenseMinorUnits: Long,
    limitMinorUnits: Long,
): Int {
    if (netExpenseMinorUnits <= 0L) return 0
    if (limitMinorUnits <= 0L) return DARK_INSIGHTS_FULL_BASIS_POINTS
    if (netExpenseMinorUnits >= limitMinorUnits) return DARK_INSIGHTS_FULL_BASIS_POINTS
    val scaled = darkExactScaledFraction(netExpenseMinorUnits, DARK_INSIGHTS_FULL_BASIS_POINTS.toLong(), limitMinorUnits)
    return scaled.whole.toInt().coerceIn(0, DARK_INSIGHTS_FULL_BASIS_POINTS)
}

/** Neutral copy shown for every masked budget surface before any color/ratio is computed. */
internal const val DARK_BUDGET_MASKED_TITLE = "本月预算"
internal const val DARK_BUDGET_MASKED_VALUE = "金额与进度已隐藏"
internal const val DARK_BUDGET_MASKED_SEMANTICS = "预算设置，金额与进度已隐藏"
internal const val DARK_BUDGET_MASKED_EDITOR_HINT = "金额已隐藏，关闭金额隐藏后可编辑额度"
internal const val DARK_BUDGET_UNSET_LABEL = "设置本月预算"
internal const val DARK_BUDGET_RETRY_LABEL = "重试"
internal const val DARK_BUDGET_CATEGORY_MASKED_TEXT = "分类预算内容已隐藏"

/**
 * Presentation inputs for the budget sheet's category section. While [masked] is true no
 * configured entry, addable category, emptiness hint or add action is exposed, so category names
 * and count hints cannot leak through visible text or accessibility semantics.
 */
internal data class DarkBudgetCategorySectionView(
    val showSection: Boolean,
    val masked: Boolean,
    val entries: List<DarkBudgetEditorEntry>,
    val addableCategories: List<DarkBudgetCategoryChoice>,
    val showEmptyMessage: Boolean,
    val showAddAction: Boolean,
    val showNoAddableMessage: Boolean,
    val neutralText: String?,
)

internal fun darkBudgetCategorySectionView(
    state: DarkBudgetEditorState,
    showCategories: Boolean,
    masked: Boolean,
): DarkBudgetCategorySectionView {
    if (!showCategories) {
        return DarkBudgetCategorySectionView(
            showSection = false,
            masked = masked,
            entries = emptyList(),
            addableCategories = emptyList(),
            showEmptyMessage = false,
            showAddAction = false,
            showNoAddableMessage = false,
            neutralText = null,
        )
    }
    if (masked) {
        return DarkBudgetCategorySectionView(
            showSection = true,
            masked = true,
            entries = emptyList(),
            addableCategories = emptyList(),
            showEmptyMessage = false,
            showAddAction = false,
            showNoAddableMessage = false,
            neutralText = DARK_BUDGET_CATEGORY_MASKED_TEXT,
        )
    }
    return DarkBudgetCategorySectionView(
        showSection = true,
        masked = false,
        entries = state.categories,
        addableCategories = state.addableCategories,
        showEmptyMessage = state.categories.isEmpty(),
        showAddAction = state.addableCategories.isNotEmpty(),
        showNoAddableMessage = state.addableCategories.isEmpty(),
        neutralText = null,
    )
}

/**
 * Text handed to the budget limit field. While amounts are masked the field never receives the
 * clear draft value, regardless of focus state; callers also keep the field read-only until the
 * user explicitly unmasks, so focus/scrubber gestures cannot surface the hidden amount.
 */
internal fun darkBudgetEditorFieldText(
    limitText: String,
    amountMasked: Boolean,
    focused: Boolean,
): String = if (amountMasked) maskAmountText(limitText) else limitText

/**
 * Pure presentation snapshot for one configured budget. When [masked] is true every amount,
 * percentage, over-budget flag and bar width is replaced with neutral values BEFORE drawing, so
 * no text, threshold color, stripe or accessibility label can leak budget status.
 */
data class DarkBudgetLineView(
    val masked: Boolean,
    val usedLine: String?,
    val percentText: String?,
    val statusLine: String?,
    val barBasisPoints: Int,
    val overspent: Boolean,
)

internal fun darkBudgetLineView(
    progress: DarkBudgetProgress,
    masked: Boolean,
): DarkBudgetLineView {
    if (masked) {
        return DarkBudgetLineView(
            masked = true,
            usedLine = null,
            percentText = null,
            statusLine = null,
            barBasisPoints = 0,
            overspent = false,
        )
    }
    val percentText = darkBudgetPercentText(progress.netExpenseMinorUnits, progress.limitMinorUnits)
    val usedLine =
        if (progress.limitMinorUnits <= 0L && progress.netExpenseMinorUnits > 0L) {
            // B01-10-05: with a zero limit the over-budget copy is the only amount shown; "已用"
            // would duplicate the same fact and dilute the warning.
            null
        } else if (percentText != null) {
            "已用 ${darkBudgetAmountText(progress.netExpenseMinorUnits, progress.currency)} · $percentText"
        } else {
            "已用 ${darkBudgetAmountText(progress.netExpenseMinorUnits, progress.currency)}"
        }
    val overspent = progress.isOverspent
    val statusLine =
        if (overspent) {
            val over =
                progress.overspentMinorUnits
                    ?: darkCheckedSubtract(progress.netExpenseMinorUnits, progress.limitMinorUnits)
                    ?: 0L
            "超出 ${darkBudgetAmountText(over, progress.currency)}"
        } else {
            val remaining =
                progress.remainingMinorUnits
                    ?: darkCheckedSubtract(progress.limitMinorUnits, progress.netExpenseMinorUnits)
                    ?: 0L
            "剩余 ${darkBudgetAmountText(remaining, progress.currency)}"
        }
    return DarkBudgetLineView(
        masked = false,
        usedLine = usedLine,
        percentText = percentText,
        statusLine = statusLine,
        barBasisPoints = darkBudgetBarBasisPoints(progress.netExpenseMinorUnits, progress.limitMinorUnits),
        overspent = overspent,
    )
}

internal fun darkBudgetInsightsUsedLine(
    progress: DarkBudgetProgress,
    masked: Boolean,
): String {
    val view = darkBudgetLineView(progress, masked)
    return if (view.masked) DARK_BUDGET_MASKED_VALUE else view.usedLine.orEmpty()
}

internal fun darkBudgetInsightsStatusLine(
    progress: DarkBudgetProgress,
    masked: Boolean,
): String? {
    val view = darkBudgetLineView(progress, masked)
    return if (view.masked) null else view.statusLine
}
