package com.unifiedledger.ui.shell

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalFeedbackPolicy
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTheme

/** Subtle press scale for expandable category rows. */
private const val QUIET_CATEGORY_ROW_PRESS_SCALE = 0.94f

@Composable
internal fun DarkInsightsCategorySection(
    title: String,
    categories: List<DarkInsightsCategoryNode>,
    uncategorized: List<DarkInsightsCategoryAmount>,
) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    if (categories.isEmpty() && uncategorized.isEmpty()) return
    var expandedIds by remember(categories) { mutableStateOf(darkInsightsCategoryInitialExpansion()) }
    val scale = remember(categories, uncategorized) { darkInsightsSectionScale(categories, uncategorized) }
    val currencies = remember(categories, uncategorized) { darkInsightsSectionCurrencies(categories, uncategorized) }
    DarkInsightsCard {
        Text(
            text = title,
            color = colors.muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        if (!darkShouldRenderChartData(masked)) {
            DarkPrivacyChartPlaceholder(title = "分类占比")
        } else {
            currencies.forEach { currency ->
                val level0Slices = darkDonutLevel0Slices(categories, uncategorized, currency)
                if (level0Slices.isEmpty()) {
                    Text(
                        text = darkDonutFallbackText(currency),
                        color = colors.muted,
                        fontSize = 11.sp,
                    )
                } else {
                    DarkInsightsCategoryDonutBlock(
                        currency = currency,
                        categories = categories,
                        level0Slices = level0Slices,
                        masked = masked,
                        onParentFocused = { categoryId -> expandedIds = expandedIds + categoryId },
                    )
                }
            }
        }
        categories.forEach { levelOne ->
            val expanded = darkInsightsCategoryIsExpanded(expandedIds, levelOne.categoryId)
            DarkInsightsCategoryRow(
                node = levelOne,
                level = 1,
                expanded = expanded,
                scale = scale,
                onToggle = { expandedIds = darkInsightsCategoryToggled(expandedIds, levelOne.categoryId) },
            )
            darkInsightsCategoryVisibleChildren(levelOne, expanded).forEach { child ->
                DarkInsightsCategoryRow(
                    node = child,
                    level = 2,
                    expanded = false,
                    scale = scale,
                    onToggle = null,
                )
            }
        }
        if (uncategorized.isNotEmpty()) {
            DarkInsightsUncategorizedRow(
                totals = uncategorized,
                scale = scale,
            )
        }
    }
}

@Composable
private fun DarkInsightsCategoryDonutBlock(
    currency: CurrencyUnit,
    categories: List<DarkInsightsCategoryNode>,
    level0Slices: List<DarkDonutSlice>,
    masked: Boolean,
    onParentFocused: (CategoryId) -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    var drilledCategoryId by remember(level0Slices) { mutableStateOf<CategoryId?>(null) }
    var selectedSliceIndex by remember(level0Slices, drilledCategoryId) { mutableStateOf<Int?>(null) }
    val drilledParent = drilledCategoryId?.let { id -> categories.firstOrNull { node -> node.categoryId == id } }
    val level1Slices = drilledParent?.let { parent -> darkDonutLevel1Slices(parent, currency) }.orEmpty()
    val activeParent = if (drilledParent != null && level1Slices.isNotEmpty()) drilledParent else null
    val activeSlices = if (activeParent != null) level1Slices else level0Slices
    val centerTitle: String
    val centerHint: String
    if (activeParent != null) {
        centerTitle = activeParent.name
        centerHint = DARK_DONUT_RETURN_HINT
    } else {
        val total = darkDonutTotalMinorUnits(level0Slices)
        centerTitle =
            if (total != null) {
                darkDisplayAmount(darkInsightsAmountText(total, currency), masked)
            } else {
                "分类占比"
            }
        centerHint = currency.code
    }
    val centerClick: (() -> Unit)? =
        if (activeParent != null) {
            {
                drilledCategoryId = null
                selectedSliceIndex = null
            }
        } else {
            null
        }
    val sliceClick: (Int) -> Unit = { index ->
        val slice = activeSlices.getOrNull(index)
        if (slice != null) {
            selectedSliceIndex = index
            if (activeParent == null) {
                val node = slice.categoryId?.let { id -> categories.firstOrNull { item -> item.categoryId == id } }
                if (
                    node != null &&
                    node.children.isNotEmpty() &&
                    darkDonutLevel1Slices(node, currency).isNotEmpty()
                ) {
                    drilledCategoryId = node.categoryId
                    selectedSliceIndex = null
                    onParentFocused(node.categoryId)
                }
            }
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DarkInsightsDonutChart(
            slices = activeSlices,
            selectedSliceIndex = selectedSliceIndex,
            centerTitle = centerTitle,
            centerHint = centerHint,
            description = darkDonutAccessibilityText(activeSlices, currency, masked, activeParent?.name),
            onSliceClick = sliceClick,
            onCenterClick = centerClick,
        )
        if (activeParent != null) {
            val parentShare =
                level0Slices.firstOrNull { slice -> slice.categoryId == activeParent.categoryId }?.shareBasisPoints
            if (parentShare != null) {
                val percentText = darkDisplayPercent(darkDonutSharePercentText(parentShare), masked)
                Text(
                    text = "$percentText · ${currency.code}",
                    color = colors.muted,
                    fontSize = 10.sp,
                )
            }
        }
    }
}

@Composable
private fun DarkInsightsCategoryRow(
    node: DarkInsightsCategoryNode,
    level: Int,
    expanded: Boolean,
    scale: DarkInsightsSectionScale,
    onToggle: (() -> Unit)?,
) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    val reducedMotion = LocalFeedbackPolicy.current.reducedMotionActive
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by
        animateFloatAsState(
            targetValue = if (pressed) QUIET_CATEGORY_ROW_PRESS_SCALE else 1f,
            animationSpec =
                if (reducedMotion) {
                    snap()
                } else {
                    spring(dampingRatio = 0.82f, stiffness = 480f)
                },
            label = "dark-insights-category-press",
        )
    val baseModifier =
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val scale = if (onToggle != null) pressScale else 1f
                scaleX = scale
                scaleY = scale
            }.then(if (level == 1) Modifier.heightIn(min = 44.dp) else Modifier)
            .then(
                if (onToggle != null) {
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(
                            interactionSource = interactionSource,
                            indication = LocalIndication.current,
                            role = Role.Button,
                            onClickLabel = darkInsightsCategoryExpandActionLabel(node.name),
                            onClick = onToggle,
                        )
                } else {
                    Modifier
                },
            ).semantics {
                contentDescription =
                    darkDisplayAmount(darkInsightsCategoryAccessibilityText(node, level), masked)
            }.padding(start = if (level == 2) 16.dp else 0.dp, top = 6.dp, bottom = 6.dp)
    Column(
        modifier = baseModifier,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (level == 1) {
                Icon(
                    imageVector = if (expanded) DarkShellIcons.ChevronDown else DarkShellIcons.ChevronRight,
                    contentDescription = null,
                    tint = colors.muted,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = node.name,
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = if (level == 1) FontWeight.Medium else FontWeight.Normal,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = darkDisplayAmount(darkInsightsCategoryTotalsText(node.totals), masked),
                style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
                color = colors.ink2,
                fontSize = 12.sp,
                textAlign = TextAlign.End,
            )
        }
        if (!masked) {
            DarkInsightsCategoryBars(
                totals = node.totals,
                scale = scale,
            )
        }
    }
}

@Composable
private fun DarkInsightsUncategorizedRow(
    totals: List<DarkInsightsCategoryAmount>,
    scale: DarkInsightsSectionScale,
) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    val rowText = darkInsightsUncategorizedRowText(totals).orEmpty()
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics { contentDescription = darkDisplayAmount(rowText, masked) }
                .padding(top = 6.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = darkInsightsUncategorizedLabel(),
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = darkDisplayAmount(darkInsightsCategoryTotalsText(totals), masked),
                style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
                color = colors.ink2,
                fontSize = 12.sp,
                textAlign = TextAlign.End,
            )
        }
        if (!masked) {
            DarkInsightsCategoryBars(
                totals = totals,
                scale = scale,
            )
        }
    }
}

@Composable
private fun DarkInsightsCategoryBars(
    totals: List<DarkInsightsCategoryAmount>,
    scale: DarkInsightsSectionScale,
) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    if (totals.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        totals.forEach { total ->
            val weight = if (masked) 0.5f else scale.weightFor(total)
            val barColor =
                if (masked) {
                    colors.muted.copy(alpha = 0.55f)
                } else {
                    colors.accent.copy(alpha = darkInsightsAlphaTier(weight))
                }
            val trackColor = if (masked) colors.surface3 else colors.accent.copy(alpha = 0.14f)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = total.currency.code,
                    color = colors.faint,
                    fontSize = 10.sp,
                    modifier = Modifier.width(36.dp),
                )
                DarkInsightsRatioBar(
                    weight = weight,
                    color = barColor,
                    trackColor = trackColor,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
