package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkAssetCurrencyCard(block: DarkAssetCurrencyBlock) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = "净资产 · ${block.currency.code}",
            color = colors.muted,
            fontSize = 12.sp,
        )
        Text(
            text = block.netText,
            color = if (block.netMinorUnits < 0L) colors.red else colors.ink,
            fontSize = 26.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                text = "总资产 ${block.assetText}",
                color = colors.ink2,
                fontSize = 12.sp,
            )
            Text(
                text = "总负债 ${block.liabilityText}",
                color = colors.ink2,
                fontSize = 12.sp,
            )
        }
    }
}
