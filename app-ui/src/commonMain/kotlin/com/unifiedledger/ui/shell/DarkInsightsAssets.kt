package com.unifiedledger.ui.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.presentationWallClockText
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.theme.DARK_LEDGER_TABULAR_NUM_FEATURE
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlin.time.Instant

internal const val DARK_INSIGHTS_ASSETS_UNAVAILABLE_MESSAGE = "当前暂不支持读取资产余额"
internal const val DARK_INSIGHTS_ASSETS_FAILED_MESSAGE = "资产余额读取失败，请稍后再试"
internal const val DARK_INSIGHTS_ASSETS_LOADING_MESSAGE = "正在读取当前资产余额…"
internal const val DARK_INSIGHTS_ASSETS_EMPTY_MESSAGE = "暂无资产账户余额"
internal const val DARK_INSIGHTS_ASSETS_MASKED_TEXT = "金额与比例已隐藏"
internal const val DARK_INSIGHTS_ASSETS_MASKED_DESCRIPTION = "当前资产余额已隐藏"

/**
 * Current per-currency asset balances as read by the Assets page, together with the instant the
 * snapshot was read. This carries no historical series: the first Assets-theme version shows only
 * the current balance and never fabricates a past trajectory.
 */
data class DarkInsightsAssetsData(
    val currencyBlocks: List<DarkAssetCurrencyBlock>,
    val snapshotAt: Instant,
) {
    val isEmpty: Boolean get() = currencyBlocks.isEmpty()
}

sealed interface DarkInsightsAssetsResult {
    data class Ready(
        val data: DarkInsightsAssetsData,
    ) : DarkInsightsAssetsResult

    data class Failed(
        val message: String,
    ) : DarkInsightsAssetsResult

    data object Unavailable : DarkInsightsAssetsResult
}

/** Snapshot time rendered as the frozen Asia/Shanghai wall clock, never a bare UTC instant. */
internal fun darkInsightsAssetSnapshotLabel(snapshotAt: Instant): String = "快照时间：${presentationWallClockText(snapshotAt)}"

/**
 * Pure presentation snapshot for one currency's current asset balance. The headline amount is
 * always the exact per-currency asset total (`assetMinorUnits`), never the report surplus/balance
 * and never the net amount substituted for the account balance. Masking hides amounts, detail
 * amounts, composition ratio and accessibility amounts before drawing.
 */
internal data class DarkInsightsAssetBlockView(
    val currencyCode: String,
    val headlineLabel: String,
    val assetAmountText: String,
    val detailText: String,
    val compositionPermille: Int,
    val hasComposition: Boolean,
    val accessibilityText: String,
)

internal fun darkInsightsAssetBlockView(
    block: DarkAssetCurrencyBlock,
    snapshotAt: Instant,
    masked: Boolean,
): DarkInsightsAssetBlockView {
    val snapshotLabel = darkInsightsAssetSnapshotLabel(snapshotAt)
    val accessibilityText =
        if (masked) {
            "${block.currency.code} $DARK_INSIGHTS_ASSETS_MASKED_DESCRIPTION，$snapshotLabel"
        } else {
            "${block.currency.code} 当前资产余额 ${block.assetText}，总负债 ${block.liabilityText}，" +
                "净资产 ${block.netText}，$snapshotLabel"
        }
    return DarkInsightsAssetBlockView(
        currencyCode = block.currency.code,
        headlineLabel = "当前资产余额",
        assetAmountText = darkDisplayAmount(block.assetText, masked),
        detailText =
            if (masked) {
                DARK_INSIGHTS_ASSETS_MASKED_TEXT
            } else {
                "总负债 ${block.liabilityText} · 净资产 ${block.netText}"
            },
        compositionPermille = if (masked) 0 else darkAssetPermille(block.assetMinorUnits, block.liabilityMinorUnits),
        hasComposition = block.assetMinorUnits > 0L || block.liabilityMinorUnits > 0L,
        accessibilityText = accessibilityText,
    )
}

@Composable
internal fun DarkInsightsAssetsSection(
    assetsResult: DarkInsightsAssetsResult?,
    onRetry: () -> Unit,
) {
    when (assetsResult) {
        is DarkInsightsAssetsResult.Ready -> DarkInsightsAssetsCard(data = assetsResult.data)
        is DarkInsightsAssetsResult.Failed ->
            DarkInsightsFailedCard(
                message = assetsResult.message,
                onRetry = onRetry,
            )
        DarkInsightsAssetsResult.Unavailable ->
            DarkInsightsMessageCard(text = DARK_INSIGHTS_ASSETS_UNAVAILABLE_MESSAGE)
        null -> DarkInsightsMessageCard(text = DARK_INSIGHTS_ASSETS_LOADING_MESSAGE)
    }
}

@Composable
private fun DarkInsightsAssetsCard(data: DarkInsightsAssetsData) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    DarkInsightsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "当前资产余额",
                color = colors.muted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = darkInsightsAssetSnapshotLabel(data.snapshotAt),
                color = colors.faint,
                fontSize = 11.sp,
            )
        }
        if (data.isEmpty) {
            Text(
                text = if (masked) DARK_INSIGHTS_ASSETS_MASKED_TEXT else DARK_INSIGHTS_ASSETS_EMPTY_MESSAGE,
                color = colors.ink2,
                fontSize = 13.sp,
            )
        } else {
            data.currencyBlocks.forEach { block ->
                val view = darkInsightsAssetBlockView(block, data.snapshotAt, masked)
                DarkInsightsAssetBlock(view = view, masked = masked)
            }
        }
    }
}

@Composable
private fun DarkInsightsAssetBlock(
    view: DarkInsightsAssetBlockView,
    masked: Boolean,
) {
    val colors = DarkLedgerTheme.colors
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .semantics { contentDescription = view.accessibilityText },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "${view.headlineLabel} · ${view.currencyCode}",
            color = colors.muted,
            fontSize = 12.sp,
        )
        Text(
            text = view.assetAmountText,
            style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
            color = colors.ink,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = view.detailText,
            style = TextStyle(fontFeatureSettings = DARK_LEDGER_TABULAR_NUM_FEATURE),
            color = colors.ink2,
            fontSize = 12.sp,
        )
        DarkInsightsAssetCompositionBar(
            masked = masked,
            assetPermille = view.compositionPermille,
            hasComposition = view.hasComposition,
        )
    }
}

/** Exact integer composition bar; masked mode collapses to one uniform track with no fill. */
@Composable
private fun DarkInsightsAssetCompositionBar(
    masked: Boolean,
    assetPermille: Int,
    hasComposition: Boolean,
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
        if (!hasComposition) return@Canvas
        val clampedPermille = assetPermille.coerceIn(0, 1000)
        val assetWidth = size.width * (clampedPermille.toFloat() / 1000f)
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
