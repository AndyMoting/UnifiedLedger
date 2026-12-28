package com.unifiedledger.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.unifiedledger.domain.AccountKind
import com.unifiedledger.ui.shell.ACCOUNT_CARD_PRESETS
import com.unifiedledger.ui.shell.AccountCardFace
import com.unifiedledger.ui.shell.AccountCardTexture
import com.unifiedledger.ui.shell.CARD_FACE_GRADIENT_SWATCHES
import com.unifiedledger.ui.shell.CARD_IMAGE_SCRIM_ALPHA
import com.unifiedledger.ui.shell.CardMaterialCacheKey
import com.unifiedledger.ui.shell.CardMaterialKind
import com.unifiedledger.ui.shell.CardMaterialPlanCache
import com.unifiedledger.ui.shell.CardTilt
import com.unifiedledger.ui.shell.MAX_SPECULAR_ROTATION_DEGREES
import com.unifiedledger.ui.shell.METALLIC_SHEEN_MAX_BLACK_ALPHA
import com.unifiedledger.ui.shell.METALLIC_SHEEN_MAX_WHITE_ALPHA
import com.unifiedledger.ui.shell.MaterialSpec
import com.unifiedledger.ui.shell.RIM_LOWER_ALPHA
import com.unifiedledger.ui.shell.RIM_STROKE_WIDTH_PX
import com.unifiedledger.ui.shell.SCRIM_HIGHLIGHT_ALPHA_PLAIN
import com.unifiedledger.ui.shell.SCRIM_HIGHLIGHT_ALPHA_TEXTURED
import com.unifiedledger.ui.shell.SHEEN_ANGLE_FROM_VERTICAL_DEGREES
import com.unifiedledger.ui.shell.SHEEN_BROAD_PEAK_WHITE_ALPHA
import com.unifiedledger.ui.shell.SHEEN_SHADOW_PEAK_BLACK_ALPHA
import com.unifiedledger.ui.shell.SHEEN_SPECULAR_PEAK_WHITE_ALPHA
import com.unifiedledger.ui.shell.accountCardFaceFromPreset
import com.unifiedledger.ui.shell.buildCardMaterialPlan
import com.unifiedledger.ui.shell.cardFaceGradientSamples
import com.unifiedledger.ui.shell.cardFaceInk
import com.unifiedledger.ui.shell.cardMaterialLabel
import com.unifiedledger.ui.shell.cardSpecularHighlightParams
import com.unifiedledger.ui.shell.cardSpecularShift
import com.unifiedledger.ui.shell.cardTiltFromPointer
import com.unifiedledger.ui.shell.cardTiltFromRotationMatrix
import com.unifiedledger.ui.shell.cardTiltFromUpVector
import com.unifiedledger.ui.shell.chooseCardInk
import com.unifiedledger.ui.shell.chooseCardInkForGradient
import com.unifiedledger.ui.shell.effectiveCardTilt
import com.unifiedledger.ui.shell.maxCardSurfaceHighlightAlpha
import com.unifiedledger.ui.shell.remapTiltForDisplay
import com.unifiedledger.ui.shell.rimHighlightAlphaAt
import com.unifiedledger.ui.shell.walletCardScrim
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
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

    @Test
    fun fourMaterialsAreLabelledAndHighlightAlphaIsMonotonicAndBounded() {
        assertEquals(listOf("金属", "拉丝", "磨砂", "镭射"), CardMaterialKind.entries.map(::cardMaterialLabel))
        for (kind in CardMaterialKind.entries) {
            val zero = maxCardSurfaceHighlightAlpha(kind, 0)
            val half = maxCardSurfaceHighlightAlpha(kind, 50)
            val maximum = maxCardSurfaceHighlightAlpha(kind, 100)
            assertTrue(zero <= half && half <= maximum, "$kind highlight bound must grow")
            assertTrue(maximum <= SCRIM_HIGHLIGHT_ALPHA_PLAIN + 0.0001f, "$kind must stay under plain scrim bound")
            assertTrue(maximum <= SCRIM_HIGHLIGHT_ALPHA_TEXTURED + 0.0001f)
            assertEquals(maximum, maxCardSurfaceHighlightAlpha(MaterialSpec(kind, 45, 150, 0xFFFFFFFFL)))
            assertTrue(maxCardSurfaceHighlightAlpha(MaterialSpec(kind, 45, -10, 0xFFFFFFFFL)) >= 0f)
        }
        val normalized = MaterialSpec(CardMaterialKind.HOLO, angleDegrees = -90, intensityPercent = 250, tintArgb = 0x80123456L).normalized()
        assertEquals(270, normalized.angleDegrees)
        assertEquals(100, normalized.intensityPercent)
        assertEquals(0xFF123456L, normalized.tintArgb)
    }

    @Test
    fun allFourMaterialsAtMaximumIntensityKeepContrastOnLightAndDarkFaces() {
        val lightFace = AccountCardFace(0xFFF4F1EAL, 0xFFE4E0D6L, AccountCardTexture.NONE)
        val darkFace = AccountCardFace(0xFF101320L, 0xFF0B0D16L, AccountCardTexture.LINES)
        val tints = listOf(0xFFFFFFFFL, 0xFFDCCBFFL, 0xFFFFCFE0L, 0xFFCFF7E4L)
        for (kind in CardMaterialKind.entries) {
            for (tint in tints) {
                val spec = MaterialSpec(kind, angleDegrees = 315, intensityPercent = 100, tintArgb = tint)
                val highlightAlpha = maxCardSurfaceHighlightAlpha(spec)
                val lightInk = chooseCardInk(lightFace.primaryArgb)
                assertTrue(lightInk != Color.White)
                assertEquals(Color.Transparent, walletCardScrim(lightFace))
                for (endpoint in listOf(lightFace.primaryArgb, lightFace.secondaryArgb)) {
                    val lit = Color.White.copy(alpha = highlightAlpha).compositeOver(Color(endpoint))
                    assertTrue(contrastRatio(lightInk, lit) >= 4.5, "light face $kind tint=$tint")
                }
                val darkInk = chooseCardInk(darkFace.primaryArgb)
                assertEquals(Color.White, darkInk)
                val shade = walletCardScrim(darkFace)
                for (endpoint in listOf(darkFace.primaryArgb, darkFace.secondaryArgb)) {
                    val lit = Color.White.copy(alpha = highlightAlpha).compositeOver(Color(endpoint))
                    assertTrue(contrastRatio(darkInk, shade.compositeOver(lit)) >= 4.5, "dark face $kind tint=$tint")
                }
            }
        }
    }

    @Test
    fun allSelectableGradientPairsMeetContrastAcrossBothEndpointsAndMidpoint() {
        val tints = listOf(0xFFFFFFFFL, 0xFFDCCBFFL, 0xFFFFCFE0L)
        var mixedPairs = 0
        for (primary in CARD_FACE_GRADIENT_SWATCHES) {
            for (secondary in CARD_FACE_GRADIENT_SWATCHES) {
                val primaryLight = relativeLuminance(Color(primary.argb)) >= 0.56
                val secondaryLight = relativeLuminance(Color(secondary.argb)) >= 0.56
                val mixed = !primaryLight || !secondaryLight
                if (mixed && (primaryLight || secondaryLight)) {
                    mixedPairs += 1
                }
                val expectedInk =
                    chooseCardInkForGradient(primary.argb, secondary.argb)
                assertEquals(
                    if (mixed) Color.White else Color(0xFF101828L),
                    expectedInk,
                    "${primary.label}/${secondary.label}",
                )
                for (kind in CardMaterialKind.entries) {
                    val face =
                        AccountCardFace(
                            primaryArgb = primary.argb,
                            secondaryArgb = secondary.argb,
                            texture = if (kind == CardMaterialKind.MATTE) AccountCardTexture.NONE else AccountCardTexture.LINES,
                            material = MaterialSpec(kind, angleDegrees = 315, intensityPercent = 100, tintArgb = tints[kind.ordinal % tints.size]),
                        )
                    val ink = cardFaceInk(face, hasVisibleImage = false)
                    val shade = walletCardScrim(face)
                    val highlightAlpha = maxOf(SCRIM_HIGHLIGHT_ALPHA_TEXTURED, maxCardSurfaceHighlightAlpha(face.material))
                    val highlight = Color.White.copy(alpha = highlightAlpha)
                    for (sample in cardFaceGradientSamples(face.primaryArgb, face.secondaryArgb)) {
                        val background = shade.compositeOver(highlight.compositeOver(Color(sample)))
                        assertTrue(
                            contrastRatio(ink, background) >= 4.5,
                            "${primary.label}/${secondary.label} $kind sample=${sample.toString(16)} ink=$ink shade=$shade",
                        )
                    }
                    if (mixed) {
                        assertNotEquals(Color.Transparent, shade, "mixed gradient ${primary.label}/${secondary.label} needs a protective scrim")
                    }
                }
            }
        }
        assertTrue(mixedPairs > 0, "the swatch palette must include mixed light/dark pairs")
    }

    @Test
    fun verticalTiltChangesRenderedHighlightParametersOnEveryMaterial() {
        for (kind in CardMaterialKind.entries) {
            for (angle in listOf(0, 18, 45, 90, 135, 180, 225, 270, 315)) {
                val spec = MaterialSpec(kind, angleDegrees = angle, intensityPercent = 100, tintArgb = 0xFFDDE8FFL)
                val up = assertNotNull(cardSpecularHighlightParams(spec, CardTilt.of(0.4f, 0.6f)), "$kind/$angle up")
                val down = assertNotNull(cardSpecularHighlightParams(spec, CardTilt.of(0.4f, -0.6f)), "$kind/$angle down")
                val neutral = assertNotNull(cardSpecularHighlightParams(spec, CardTilt.Neutral), "$kind/$angle neutral")
                assertNotEquals(up, down, "$kind/$angle must respond to opposite vertical tilt")
                assertNotEquals(neutral, up, "$kind/$angle must respond to tilt")
                assertNotEquals(neutral, down, "$kind/$angle must respond to tilt")
                if (kind == CardMaterialKind.MATTE) {
                    assertNotEquals(up.radialCenterYFraction, down.radialCenterYFraction, "$kind/$angle radial y")
                } else {
                    assertNotEquals(up.centerPerpFraction, down.centerPerpFraction, "$kind/$angle band normal")
                    assertNotEquals(up.angleDegrees, down.angleDegrees, "$kind/$angle band angle")
                }
            }
        }
        assertNull(cardSpecularHighlightParams(MaterialSpec(CardMaterialKind.METALLIC, intensityPercent = 0), CardTilt.of(1f, 1f)))
    }

    @Test
    fun privateImageScrimKeepsWhiteInkReadableAgainstWorstCasePhoto() {
        assertTrue(CARD_IMAGE_SCRIM_ALPHA >= 0.55f)
        val background = Color.Black.copy(alpha = CARD_IMAGE_SCRIM_ALPHA).compositeOver(Color.White)
        assertTrue(contrastRatio(Color.White, background) >= 4.5)
        val lightFace = AccountCardFace(0xFFF4F1EAL, 0xFFE4E0D6L, AccountCardTexture.NONE)
        assertEquals(Color.White, cardFaceInk(lightFace, hasVisibleImage = true))
        assertTrue(cardFaceInk(lightFace, hasVisibleImage = false) != Color.White)
    }

    @Test
    fun tiltInputsAreBoundedAndDisplayRotationNeverReversesTheHighlight() {
        assertEquals(CardTilt(1f, -1f), CardTilt.of(9f, -9f))
        assertEquals(CardTilt.Neutral, CardTilt.of(Float.NaN, Float.POSITIVE_INFINITY))
        assertEquals(0f, cardTiltFromPointer(Offset(50f, 25f), 100f, 50f).x)
        assertEquals(0f, cardTiltFromPointer(Offset(50f, 25f), 100f, 50f).y)
        val edge = cardTiltFromPointer(Offset(200f, 100f), 100f, 50f)
        assertEquals(1f, edge.x)
        assertEquals(1f, edge.y)
        val outside = cardTiltFromPointer(Offset(-50f, -50f), 100f, 50f)
        assertEquals(-1f, outside.x)
        assertEquals(-1f, outside.y)
        assertEquals(CardTilt.Neutral, cardTiltFromPointer(Offset(1f, 1f), 0f, 0f))
        val extremeUpVectors =
            listOf(
                cardTiltFromUpVector(1000f, 0f, 0f),
                cardTiltFromUpVector(-1000f, -1000f, 0f),
                cardTiltFromUpVector(0f, 0f, 0f),
                cardTiltFromUpVector(Float.NaN, 1f, 1f),
            )
        for (tilt in extremeUpVectors) {
            assertTrue(tilt.x in -1f..1f && tilt.y in -1f..1f)
        }
        assertEquals(CardTilt.Neutral, cardTiltFromRotationMatrix(floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)))
        val rawDeviceVectors =
            listOf(
                CardTilt.of(0.6f, 0f),
                CardTilt.of(0f, 0.6f),
                CardTilt.of(-0.6f, 0f),
                CardTilt.of(0f, -0.6f),
            )
        for (quarterTurns in 0..3) {
            val mapped = remapTiltForDisplay(rawDeviceVectors[quarterTurns], quarterTurns)
            assertEquals(0.6f, mapped.x, "quarterTurns=$quarterTurns")
            assertEquals(0f, mapped.y, "quarterTurns=$quarterTurns")
            assertTrue(mapped.x in -1f..1f && mapped.y in -1f..1f)
        }
        assertTrue(remapTiltForDisplay(CardTilt.of(5f, -5f), 1).x in -1f..1f)
    }

    @Test
    fun reducedMotionForcesStaticTiltWhilePointerPreviewStaysBounded() {
        val sensor = CardTilt.of(0.7f, -0.4f)
        val pointer = CardTilt.of(-0.5f, 0.2f)
        assertEquals(pointer, effectiveCardTilt(sensor, pointer, reducedMotion = false))
        assertEquals(sensor, effectiveCardTilt(sensor, CardTilt.Neutral, reducedMotion = false))
        assertEquals(CardTilt.Neutral, effectiveCardTilt(sensor, pointer, reducedMotion = true))
        val clamped = effectiveCardTilt(CardTilt.of(5f, -5f), CardTilt.Neutral, reducedMotion = false)
        assertEquals(1f, clamped.x)
        assertEquals(-1f, clamped.y)
    }

    @Test
    fun specularShiftAndMaterialCacheAreBoundedAndKeyedBySizeAndSpec() {
        for (tilt in listOf(CardTilt.Neutral, CardTilt.of(50f, -50f), CardTilt.of(-1f, 1f), CardTilt.of(Float.NaN, 0f))) {
            val shift = cardSpecularShift(tilt)
            assertTrue(shift.centerXFraction in 0.25f..0.75f)
            assertTrue(shift.centerYFraction in 0.25f..0.75f)
            assertTrue(shift.rotationDeltaDegrees in -MAX_SPECULAR_ROTATION_DEGREES..MAX_SPECULAR_ROTATION_DEGREES)
        }
        val cache = CardMaterialPlanCache(maxEntries = 2)
        val key0 = CardMaterialCacheKey(960, 540, MaterialSpec(CardMaterialKind.METALLIC), 0xFFC8161DL, 0xFF8E0E14L)
        val key1 = key0.copy(material = MaterialSpec(CardMaterialKind.BRUSHED))
        val key2 = key0.copy(material = MaterialSpec(CardMaterialKind.HOLO))
        val matteKey = key0.copy(material = MaterialSpec(CardMaterialKind.MATTE))
        val first = cache.getOrBuild(key0) { buildCardMaterialPlan(key0) }
        val second = cache.getOrBuild(key0) { buildCardMaterialPlan(key0) }
        assertTrue(first === second)
        assertEquals(1, cache.hits)
        assertEquals(1, cache.misses)
        cache.getOrBuild(key1) { buildCardMaterialPlan(key1) }
        cache.getOrBuild(key2) { buildCardMaterialPlan(key2) }
        assertEquals(3, cache.misses)
        cache.getOrBuild(key0) { buildCardMaterialPlan(key0) }
        assertEquals(4, cache.misses)
        assertTrue(buildCardMaterialPlan(key0).bands.isNotEmpty())
        assertTrue(buildCardMaterialPlan(key1).strokes.isNotEmpty())
        assertTrue(buildCardMaterialPlan(matteKey).dots.isNotEmpty())
        val holo = buildCardMaterialPlan(key2)
        assertTrue(holo.bands.isNotEmpty() && holo.dots.isNotEmpty())
        val resizedKey = key0.copy(widthPx = 480, heightPx = 270)
        val resized = cache.getOrBuild(resizedKey) { buildCardMaterialPlan(resizedKey) }
        assertTrue(resized.bands.isNotEmpty())
        assertEquals(5, cache.misses)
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
