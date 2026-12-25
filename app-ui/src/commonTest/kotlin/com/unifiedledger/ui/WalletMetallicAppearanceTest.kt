package com.unifiedledger.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.shell.ACCOUNT_CARD_PRESETS
import com.unifiedledger.ui.shell.AccountCardFace
import com.unifiedledger.ui.shell.AccountCardTexture
import com.unifiedledger.ui.shell.METALLIC_SHEEN_MAX_BLACK_ALPHA
import com.unifiedledger.ui.shell.METALLIC_SHEEN_MAX_WHITE_ALPHA
import com.unifiedledger.ui.shell.RIM_LOWER_ALPHA
import com.unifiedledger.ui.shell.RIM_STROKE_WIDTH_PX
import com.unifiedledger.ui.shell.SCRIM_HIGHLIGHT_ALPHA_PLAIN
import com.unifiedledger.ui.shell.SCRIM_HIGHLIGHT_ALPHA_TEXTURED
import com.unifiedledger.ui.shell.SHEEN_ANGLE_FROM_VERTICAL_DEGREES
import com.unifiedledger.ui.shell.SHEEN_BROAD_PEAK_WHITE_ALPHA
import com.unifiedledger.ui.shell.SHEEN_SHADOW_PEAK_BLACK_ALPHA
import com.unifiedledger.ui.shell.SHEEN_SPECULAR_PEAK_WHITE_ALPHA
import com.unifiedledger.ui.shell.accountCardFaceFromPreset
import com.unifiedledger.ui.shell.chooseCardInk
import com.unifiedledger.ui.shell.rimHighlightAlphaAt
import com.unifiedledger.ui.shell.walletCardScrim
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WalletMetallicAppearanceTest {
    @Test
    fun rimHighlightDecaysMonotonicallyToTransparentInLowerHalf() {
        assertEquals(0.38f, rimHighlightAlphaAt(0f))
        assertEquals(0f, rimHighlightAlphaAt(0.5f))
        assertEquals(0f, rimHighlightAlphaAt(0.75f))
        assertEquals(0f, rimHighlightAlphaAt(1f))
        assertEquals(rimHighlightAlphaAt(0f), rimHighlightAlphaAt(-0.5f))
        assertEquals(rimHighlightAlphaAt(1f), rimHighlightAlphaAt(2f))
        var previous = rimHighlightAlphaAt(0f)
        var step = 1
        while (step <= 20) {
            val alpha = rimHighlightAlphaAt(step / 20f)
            assertTrue(alpha <= previous, "rim alpha must not increase at step $step")
            assertTrue(alpha >= 0f, "rim alpha must stay non-negative")
            previous = alpha
            step++
        }
    }

    @Test
    fun rimHighlightCornersAreSofterThanTopCentreAndUpperSidesFade() {
        val top = rimHighlightAlphaAt(0f)
        val corner = rimHighlightAlphaAt(0.12f)
        val upperSide = rimHighlightAlphaAt(0.28f)
        assertTrue(corner < top, "top corners must be dimmer than the top centre")
        assertTrue(upperSide < corner, "upper sides must fade below the corners")
        assertTrue(upperSide > RIM_LOWER_ALPHA, "upper sides must remain faintly visible")
        assertEquals(RIM_LOWER_ALPHA, rimHighlightAlphaAt(0.5f))
        assertEquals(1f, RIM_STROKE_WIDTH_PX)
    }

    @Test
    fun metallicSheenBandsStayWithinBrightnessAndAngleBounds() {
        assertTrue(SHEEN_BROAD_PEAK_WHITE_ALPHA <= METALLIC_SHEEN_MAX_WHITE_ALPHA)
        assertTrue(SHEEN_SPECULAR_PEAK_WHITE_ALPHA <= METALLIC_SHEEN_MAX_WHITE_ALPHA)
        assertTrue(SHEEN_SHADOW_PEAK_BLACK_ALPHA <= METALLIC_SHEEN_MAX_BLACK_ALPHA)
        assertTrue(SHEEN_BROAD_PEAK_WHITE_ALPHA > 0f)
        assertTrue(SHEEN_SPECULAR_PEAK_WHITE_ALPHA > 0f)
        assertTrue(SHEEN_SHADOW_PEAK_BLACK_ALPHA > 0f)
        assertTrue(SHEEN_ANGLE_FROM_VERTICAL_DEGREES in 16.0..20.0)
        val stackedWhite = 1f - (1f - SHEEN_BROAD_PEAK_WHITE_ALPHA) * (1f - SHEEN_SPECULAR_PEAK_WHITE_ALPHA)
        assertTrue(stackedWhite <= SCRIM_HIGHLIGHT_ALPHA_PLAIN + 0.0001f)
        assertTrue(SCRIM_HIGHLIGHT_ALPHA_TEXTURED >= SCRIM_HIGHLIGHT_ALPHA_PLAIN)
    }

    @Test
    fun whiteInkStaysReadableOnEveryPresetUnderScrimAndSheen() {
        for (preset in ACCOUNT_CARD_PRESETS) {
            val face = requireNotNull(accountCardFaceFromPreset(preset.id, "", AccountKind.ASSET))
            val ink = chooseCardInk(face.primaryArgb)
            assertEquals(Color.White, ink, preset.id)
            val shade = walletCardScrim(face)
            val highlight =
                Color.White.copy(
                    alpha =
                        if (face.texture == AccountCardTexture.NONE) {
                            SCRIM_HIGHLIGHT_ALPHA_PLAIN
                        } else {
                            SCRIM_HIGHLIGHT_ALPHA_TEXTURED
                        },
                )
            for (endpoint in listOf(face.primaryArgb, face.secondaryArgb)) {
                val lit = highlight.compositeOver(Color(endpoint))
                val background = shade.compositeOver(lit)
                assertTrue(
                    contrastRatio(ink, background) >= 4.5,
                    "${preset.id} white ink contrast dropped below WCAG AA",
                )
            }
        }
    }

    @Test
    fun maskedStateSharesReadableWhiteInkBackgroundOnVividCards() {
        val preset = ACCOUNT_CARD_PRESETS.first { it.id == "wechat" }
        val face = requireNotNull(accountCardFaceFromPreset(preset.id, "", AccountKind.ASSET))
        val shade = walletCardScrim(face)
        val lit = Color.White.copy(alpha = SCRIM_HIGHLIGHT_ALPHA_PLAIN).compositeOver(Color(face.primaryArgb))
        val background = shade.compositeOver(lit)
        assertTrue(contrastRatio(Color.White, background) >= 4.5)
    }

    @Test
    fun brightCardKeepsDarkInkReadableWithoutScrim() {
        val face =
            AccountCardFace(
                primaryArgb = 0xFFF4F1EA,
                secondaryArgb = 0xFFE4E0D6,
                texture = AccountCardTexture.NONE,
            )
        val ink = chooseCardInk(face.primaryArgb)
        assertTrue(ink != Color.White)
        assertEquals(Color.Transparent, walletCardScrim(face))
        for (endpoint in listOf(face.primaryArgb, face.secondaryArgb)) {
            val lit = Color.White.copy(alpha = SCRIM_HIGHLIGHT_ALPHA_PLAIN).compositeOver(Color(endpoint))
            assertTrue(contrastRatio(ink, lit) >= 4.5, "dark ink must stay readable on bright card")
        }
    }

    @Test
    fun darkCardKeepsWhiteInkReadableAgainstSheenBands() {
        val face =
            AccountCardFace(
                primaryArgb = 0xFF101320,
                secondaryArgb = 0xFF0B0D16,
                texture = AccountCardTexture.LINES,
            )
        val ink = chooseCardInk(face.primaryArgb)
        assertEquals(Color.White, ink)
        val shade = walletCardScrim(face)
        val lit =
            Color.White.copy(alpha = SCRIM_HIGHLIGHT_ALPHA_TEXTURED).compositeOver(Color(face.primaryArgb))
        assertTrue(contrastRatio(ink, shade.compositeOver(lit)) >= 4.5)
    }

    private fun contrastRatio(
        foreground: Color,
        background: Color,
    ): Double {
        val first = relativeLuminance(foreground)
        val second = relativeLuminance(background)
        val lighter = maxOf(first, second)
        val darker = minOf(first, second)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        fun linearize(component: Float): Double {
            val value = component.toDouble()
            return if (value <= 0.03928) {
                value / 12.92
            } else {
                ((value + 0.055) / 1.055).pow(2.4)
            }
        }
        return 0.2126 * linearize(color.red) +
            0.7152 * linearize(color.green) +
            0.0722 * linearize(color.blue)
    }
}
