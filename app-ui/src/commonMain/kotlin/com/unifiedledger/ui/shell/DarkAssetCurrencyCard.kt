package com.unifiedledger.ui.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.theme.DarkLedgerTheme

/**
 * Net-worth hero block: compact `净资产` label with an inline privacy-eye toggle, the large
 * tabular net amount, one concise summary line and the exact composition bar. In privacy mode the
 * bar collapses to one uniform neutral track so no asset/liability ratio leaks.
 */
@Composable
internal fun DarkAssetCurrencyCard(
    block: DarkAssetCurrencyBlock,
    accountCount: Int? = null,
    ledgerId: String = "",
    ledgerGenerationKey: Int = 0,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(DarkLedgerTheme.style.cardCornerRadius)
    val masked = LocalAmountMask.current
    val assetDisplay = if (masked) maskAmountText(block.assetText) else block.assetText
    val liabilityDisplay = if (masked) maskAmountText(block.liabilityText) else block.liabilityText
    val assetPermille = darkAssetPermille(block.assetMinorUnits, block.liabilityMinorUnits)
    val summary =
        buildString {
            if (accountCount != null) {
                append(accountCount)
                append(" 个账户 · ")
            }
            append("总资产 ")
            append(assetDisplay)
            append(" · 总负债 ")
            append(liabilityDisplay)
        }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "净资产 · ${block.currency.code}",
                color = colors.muted,
                fontSize = 12.sp,
            )
            PrivacyMaskToggleButton(modifier = Modifier.size(26.dp))
        }
        QuietAmountText(
            minorUnits = block.netMinorUnits,
            precision = block.currency.precision,
            currencyCode = block.currency.code,
            masked = masked,
            animate = true,
            ledgerId = ledgerId,
            objectKey = "asset-net",
            ledgerGenerationKey = ledgerGenerationKey,
            integerFontSize = 32.sp,
            decimalFontSize = 22.sp,
            color = if (block.netMinorUnits < 0L) colors.red else colors.ink,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = summary,
            color = colors.ink2,
            fontSize = 12.sp,
        )
        DarkAssetCompositionBar(masked = masked, assetPermille = assetPermille)
    }
}

/**
 * Exact asset/liability composition bar. In privacy mode it collapses to one uniform neutral
 * track, so no asset/liability ratio can be inferred while amounts are masked.
 */
@Composable
private fun DarkAssetCompositionBar(
    masked: Boolean,
    assetPermille: Int,
) {
    val colors = DarkLedgerTheme.colors
    Canvas(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(6.dp),
    ) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        if (masked) {
            drawRoundRect(color = colors.line2, cornerRadius = radius)
            return@Canvas
        }
        drawRoundRect(color = colors.line, cornerRadius = radius)
        val assetWidth = size.width * (assetPermille.toFloat() / 1000f)
        val liabilityWidth = size.width - assetWidth
        if (assetWidth > 0f) {
            drawRoundRect(
                color = colors.teal,
                size = Size(assetWidth, size.height),
                cornerRadius = radius,
            )
        }
        if (liabilityWidth > 0f) {
            drawRoundRect(
                color = colors.rose,
                topLeft = Offset(assetWidth, 0f),
                size = Size(liabilityWidth, size.height),
                cornerRadius = radius,
            )
        }
    }
}

/**
 * Exact integer permille of assets within `asset + liability`, computed in `Long` only with
 * overflow-safe rescaling for astronomically large balances. Used solely for bar geometry.
 */
internal fun darkAssetPermille(
    assetMinorUnits: Long,
    liabilityMinorUnits: Long,
): Int {
    var asset = assetMinorUnits.coerceAtLeast(0L)
    var liability = liabilityMinorUnits.coerceAtLeast(0L)
    if (asset == 0L && liability == 0L) return 0
    // Rescale until the sum and the x1000 product both stay inside Long arithmetic.
    val rescaleLimit = Long.MAX_VALUE / 2000L
    while (asset > rescaleLimit || liability > rescaleLimit) {
        asset /= 2L
        liability /= 2L
    }
    val total = asset + liability
    if (total <= 0L) return 0
    val clamped = asset.coerceAtMost(total)
    return ((clamped * 1000L) / total).toInt().coerceIn(0, 1000)
}
