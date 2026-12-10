package com.unifiedledger.ui.components.hig

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.unifiedledger.application.CategoryShareRow
import com.unifiedledger.domain.CurrencyUnit
import com.unifiedledger.ui.formatMinorUnits
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.UiTokens
import com.unifiedledger.ui.theme.categorySlot

/** §6.3 占比条 高 8、圆角 4；§9.22 每行名前的 8dp 圆点. */
private val HIG_SHARE_BAR_HEIGHT = 8.dp
private val HIG_SHARE_BAR_RADIUS = 4.dp
private val HIG_SHARE_DOT = 8.dp

/**
 * One §9.22 proportion row, already formatted: the category name, its fixed one-decimal share, the
 * exact amount with its currency code, the bar length as a DISPLAY ratio and the §4.3 palette slot
 * index of the category. The row carries no amount of its own — [amountText] comes from the existing
 * `formatMinorUnits` projection through [higCategoryShareAmountText], and the only derived value is
 * [fraction], a ratio of two integers (the `P503CategoryShareRanking` precedent).
 */
internal data class HigShareBarRow(
    val name: String,
    val percentText: String,
    val amountText: String,
    val fraction: Float,
    val slotIndex: Int,
)

/** 千分位整数占比 → 条长比例（显示比例，不是金额；与 P8 排行同一换算：`tenths/1000`）. */
internal fun higShareFraction(tenthsOfPercent: Long): Float = tenthsOfPercent.coerceIn(0L, 1_000L) / 1_000f

/** 一行占比的金额文本：既有 `formatMinorUnits` + 币种代码（与 P8 排行的右侧金额同口径）. */
internal fun higCategoryShareAmountText(
    row: CategoryShareRow,
    currency: CurrencyUnit,
): String = formatMinorUnits(row.amountMinorUnits, currency.precision) + " " + currency.code

/**
 * The share rows of one currency section. Amounts are masked AT THE RENDER POINT through
 * [higMaskedAmount], so the visible string and the announced one are the same value (D-S3-3-7); the
 * percentages carry no amount and stay unmasked. [CategoryShareRow.tenthsOfPercent] is the existing
 * half-up projection — nothing here recomputes a share.
 */
internal fun higShareBarRows(
    currency: CurrencyUnit,
    rows: List<CategoryShareRow>,
    masked: Boolean,
): List<HigShareBarRow> =
    rows.map { row ->
        HigShareBarRow(
            name = row.name,
            percentText = row.percentText(),
            amountText = higMaskedAmount(higCategoryShareAmountText(row, currency), masked),
            fraction = higShareFraction(row.tenthsOfPercent),
            slotIndex = categorySlot(row.categoryId.value),
        )
    }

/** §13 朗读: one sentence naming exactly what the row paints (名称，金额，占比). */
internal fun higShareBarDescription(row: HigShareBarRow): String = listOf(row.name, row.amountText, row.percentText).joinToString("，")

/** The §4.3 slot colour of one row; an empty slot table degrades to `tint` instead of inventing one. */
internal fun higShareSlotColor(
    tokens: UiTokens,
    slotIndex: Int,
): Color {
    val slots = tokens.categorySlots
    if (slots.isEmpty()) return tokens.tint
    return slots[slotIndex.coerceIn(0, slots.lastIndex)]
}

/**
 * §9.22's proportion rows: name (`subhead`) with the 8dp palette dot, the fixed one-decimal share on
 * the right (`15/20/600`, tabular), the exact amount under it (`footnote label2`) and the 8dp / radius
 * 4 bar in the `fill3` track. Every colour, size and gap comes from [LocalUiTokens]; the bar's length
 * is [HigShareBarRow.fraction] and nothing in the screen computes a geometry value (D-S3-3-6).
 *
 * Each row is one merged semantics node whose sentence is [higShareBarDescription], so masking can
 * never reach only one of the two channels.
 */
@Composable
internal fun HigShareBars(
    rows: List<HigShareBarRow>,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUiTokens.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(tokens.spacing.s12)) {
        rows.forEach { row ->
            val slot = higShareSlotColor(tokens, row.slotIndex)
            Column(
                Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) { contentDescription = higShareBarDescription(row) },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(HIG_SHARE_DOT).clip(CircleShape).background(slot))
                    Spacer(Modifier.size(tokens.spacing.s8))
                    Text(
                        text = row.name,
                        style = tokens.type.subhead,
                        color = tokens.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = row.percentText,
                        style = summaryValueStyle(tokens.type.subhead),
                        color = tokens.label,
                        maxLines = 1,
                    )
                }
                Text(
                    text = row.amountText,
                    style = tokens.type.footnote,
                    color = tokens.label2,
                    maxLines = 1,
                )
                Spacer(Modifier.height(tokens.spacing.s4))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(HIG_SHARE_BAR_HEIGHT)
                        .clip(RoundedCornerShape(HIG_SHARE_BAR_RADIUS))
                        .background(tokens.fill3),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(row.fraction)
                            .fillMaxHeight()
                            .background(slot),
                    )
                }
            }
        }
    }
}
