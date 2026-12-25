package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.maskAmountText
import com.unifiedledger.ui.theme.DarkLedgerTheme

/** Banner shown on every privacy placeholder card. */
const val DARK_PRIVACY_MODE_NOTICE: String = "隐私模式已开启"

/** Explains that both amounts and chart proportions are hidden while privacy mode is on. */
const val DARK_PRIVACY_CHART_HINT: String = "已隐藏金额与占比曲线，点击右上角眼睛可恢复显示"

/** Accessibility label for the privacy toggle when amounts are currently visible. */
const val DARK_PRIVACY_TOGGLE_HIDE_LABEL: String = "隐藏金额"

/** Accessibility label for the privacy toggle when amounts are currently masked. */
const val DARK_PRIVACY_TOGGLE_SHOW_LABEL: String = "显示金额"

/** Masks one already-formatted display amount when [masked] is true; never touches stored values. */
fun darkDisplayAmount(
    formatted: String,
    masked: Boolean,
): String = if (masked) maskAmountText(formatted) else formatted

/** Masks one already-formatted percentage while privacy mode is on. */
fun darkDisplayPercent(
    formatted: String,
    masked: Boolean,
): String = if (masked) "••%" else formatted

/** Chart geometry, donut slices and trend curves may only be drawn when amounts are visible. */
fun darkShouldRenderChartData(masked: Boolean): Boolean = !masked

/**
 * Crisp tonal-circle eye toggle shared by the Ledger and Insights headers. Reads the masking flag
 * from [LocalAmountMask] and writes the preference through [LocalAppearancePreferences] so every
 * masked surface recomposes from one snapshot.
 */
@Composable
fun PrivacyMaskToggleButton(modifier: Modifier = Modifier) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    val preferences = LocalAppearancePreferences.current
    val label = if (masked) DARK_PRIVACY_TOGGLE_SHOW_LABEL else DARK_PRIVACY_TOGGLE_HIDE_LABEL
    Box(
        modifier =
            modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (masked) colors.surface3 else colors.surface2)
                .clickable(
                    role = Role.Button,
                    onClickLabel = label,
                    onClick = { preferences.setAmountMasked(!masked) },
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (masked) DarkPrivacyIcons.EyeOff else DarkPrivacyIcons.Eye,
            contentDescription = label,
            tint = if (masked) colors.accentText else colors.ink2,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Compact inline eye icon shown beside the ledger hero label (18dp eye inside a 28dp hit target)
 * so privacy toggling lives inside the amount summary instead of floating over the header.
 */
@Composable
fun PrivacyEyeInlineIcon(modifier: Modifier = Modifier) {
    val colors = DarkLedgerTheme.colors
    val masked = LocalAmountMask.current
    val preferences = LocalAppearancePreferences.current
    val label = if (masked) DARK_PRIVACY_TOGGLE_SHOW_LABEL else DARK_PRIVACY_TOGGLE_HIDE_LABEL
    Box(
        modifier =
            modifier
                .size(28.dp)
                .clip(CircleShape)
                .clickable(
                    role = Role.Button,
                    onClickLabel = label,
                    onClick = { preferences.setAmountMasked(!masked) },
                ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = if (masked) DarkPrivacyIcons.EyeOff else DarkPrivacyIcons.Eye,
            contentDescription = label,
            tint = if (masked) colors.accentText else colors.muted,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * Borderless tonal stand-in for any chart while privacy mode is on. It renders only the section
 * title, an eye-off indicator and fixed copy, leaking no amounts, proportions or curve shapes.
 */
@Composable
fun DarkPrivacyChartPlaceholder(
    title: String,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface2)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            color = colors.ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = DarkPrivacyIcons.EyeOff,
                contentDescription = null,
                tint = colors.muted,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = DARK_PRIVACY_MODE_NOTICE,
                color = colors.ink2,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Text(
            text = DARK_PRIVACY_CHART_HINT,
            color = colors.muted,
            fontSize = 12.sp,
        )
    }
}

private object DarkPrivacyIcons {
    val Eye: ImageVector by lazy {
        privacyVectorIcon(
            name = "DarkPrivacy.Eye",
            pathData =
                "M2.5 12s3.5-6.5 9.5-6.5 9.5 6.5 9.5 6.5-3.5 6.5-9.5 6.5S2.5 12 2.5 12Z " +
                    "M12 14.75a2.75 2.75 0 1 0 0-5.5 2.75 2.75 0 0 0 0 5.5Z",
        )
    }

    val EyeOff: ImageVector by lazy {
        privacyVectorIcon(
            name = "DarkPrivacy.EyeOff",
            pathData =
                "M3 3l18 18 " +
                    "M10.6 5.1A10.8 10.8 0 0 1 12 5c6 0 9.5 7 9.5 7a17 17 0 0 1-3.1 4.2 " +
                    "M6.4 6.6C3.9 8.4 2.5 12 2.5 12s3.5 7 9.5 7c1.6 0 3-.4 4.2-1 " +
                    "M9.9 9.9a3 3 0 0 0 4.2 4.2",
        )
    }
}

private fun privacyVectorIcon(
    name: String,
    pathData: String,
): ImageVector =
    ImageVector
        .Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            addPath(
                pathData = addPathNodes(pathData),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }.build()
