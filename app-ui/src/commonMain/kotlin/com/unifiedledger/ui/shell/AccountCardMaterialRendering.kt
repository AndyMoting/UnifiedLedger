package com.unifiedledger.ui.shell

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal const val CARD_IMAGE_SCRIM_ALPHA: Float = CardFaceImageLimits.IMAGE_DISPLAY_SCRIM_ALPHA
internal const val BRUSHED_STATIC_WASH_ALPHA: Float = 0.06f
internal const val BRUSHED_LINE_MAX_ALPHA: Float = 0.04f
internal const val BRUSHED_STATIC_BUDGET_ALPHA: Float = 0.10f
internal const val BRUSHED_MOVING_PEAK_ALPHA: Float = 0.10f
internal const val MATTE_STATIC_WASH_ALPHA: Float = 0.02f
internal const val MATTE_DOT_ALPHA: Float = 0.02f
internal const val MATTE_STATIC_BUDGET_ALPHA: Float = 0.04f
internal const val MATTE_MOVING_PEAK_ALPHA: Float = 0.06f
internal const val HOLO_STATIC_BUDGET_ALPHA: Float = 0.10f
internal const val HOLO_MOVING_PEAK_ALPHA: Float = 0.12f
internal const val MAX_SPECULAR_TILT_SHIFT: Float = 0.22f
internal const val MAX_SPECULAR_ROTATION_DEGREES: Float = 8f

/** Worst-case stacking alpha of two translucent highlight passes. */
internal fun stackedHighlightAlpha(
    first: Float,
    second: Float,
): Float {
    val a = first.coerceIn(0f, 1f)
    val b = second.coerceIn(0f, 1f)
    return 1f - (1f - a) * (1f - b)
}

/**
 * Upper bound of the combined static + moving highlight alpha a material can paint over the card
 * background at [intensityPercent]. All four kinds stay below [SCRIM_HIGHLIGHT_ALPHA_PLAIN], so the
 * existing contrast scrim and tests remain valid even at maximum intensity.
 */
internal fun maxCardSurfaceHighlightAlpha(
    kind: CardMaterialKind,
    intensityPercent: Int,
): Float {
    val intensity = intensityPercent.coerceIn(0, MaterialSpec.MAX_INTENSITY_PERCENT) / 100f
    return when (kind) {
        CardMaterialKind.METALLIC ->
            stackedHighlightAlpha(SHEEN_BROAD_PEAK_WHITE_ALPHA, SHEEN_SPECULAR_PEAK_WHITE_ALPHA * intensity)
        CardMaterialKind.BRUSHED ->
            stackedHighlightAlpha(BRUSHED_STATIC_BUDGET_ALPHA, BRUSHED_MOVING_PEAK_ALPHA * intensity)
        CardMaterialKind.MATTE ->
            stackedHighlightAlpha(MATTE_STATIC_BUDGET_ALPHA, MATTE_MOVING_PEAK_ALPHA * intensity)
        CardMaterialKind.HOLO ->
            stackedHighlightAlpha(HOLO_STATIC_BUDGET_ALPHA, HOLO_MOVING_PEAK_ALPHA * intensity)
    }
}

internal fun maxCardSurfaceHighlightAlpha(spec: MaterialSpec): Float = maxCardSurfaceHighlightAlpha(spec.kind, spec.intensityPercent)

/** Bounded specular shift for one tilt sample; fractions stay well inside the card. */
internal data class CardSpecularShift(
    val centerXFraction: Float,
    val centerYFraction: Float,
    val rotationDeltaDegrees: Float,
)

internal fun cardSpecularShift(tilt: CardTilt): CardSpecularShift {
    val bounded = tilt.bounded()
    return CardSpecularShift(
        centerXFraction = (0.5f + bounded.x * MAX_SPECULAR_TILT_SHIFT).coerceIn(0.25f, 0.75f),
        centerYFraction = (0.5f + bounded.y * MAX_SPECULAR_TILT_SHIFT).coerceIn(0.25f, 0.75f),
        rotationDeltaDegrees = (bounded.x * MAX_SPECULAR_ROTATION_DEGREES).coerceIn(-MAX_SPECULAR_ROTATION_DEGREES, MAX_SPECULAR_ROTATION_DEGREES),
    )
}

/** Rounded-rect path used by the backdrop clip; radius never exceeds half the short side. */
internal fun cardRoundedRectPath(
    size: Size,
    cornerRadiusPx: Float,
): Path {
    val radius = cornerRadiusPx.coerceAtLeast(0f).coerceAtMost(minOf(size.width, size.height) * 0.5f)
    return Path().apply {
        addRoundRect(
            RoundRect(
                rect =
                    androidx.compose.ui.geometry
                        .Rect(0f, 0f, size.width, size.height),
                cornerRadius = CornerRadius(radius, radius),
            ),
        )
    }
}

internal data class CardMaterialCacheKey(
    val widthPx: Int,
    val heightPx: Int,
    val material: MaterialSpec,
    val primaryArgb: Long,
    val secondaryArgb: Long,
)

internal data class CardMaterialBand(
    val points: List<Offset>,
    val gradientStart: Offset,
    val gradientEnd: Offset,
    val colorArgb: Long,
    val alpha: Float,
    val rainbowColors: List<Long> = emptyList(),
)

internal data class CardMaterialStroke(
    val start: Offset,
    val end: Offset,
    val widthPx: Float,
    val colorArgb: Long,
    val alpha: Float,
)

internal data class CardMaterialDot(
    val center: Offset,
    val radiusPx: Float,
    val colorArgb: Long,
    val alpha: Float,
)

internal data class CardMaterialPlan(
    val bands: List<CardMaterialBand>,
    val strokes: List<CardMaterialStroke>,
    val dots: List<CardMaterialDot>,
)

/** Small LRU cache keyed by card pixel size + full material/spec so tilt frames reuse geometry. */
internal class CardMaterialPlanCache(
    private val maxEntries: Int = 8,
) {
    private val entries = LinkedHashMap<CardMaterialCacheKey, CardMaterialPlan>()

    var hits: Int = 0
        private set

    var misses: Int = 0
        private set

    fun getOrBuild(
        key: CardMaterialCacheKey,
        build: () -> CardMaterialPlan,
    ): CardMaterialPlan {
        entries[key]?.let {
            hits += 1
            return it
        }
        misses += 1
        val created = build()
        entries[key] = created
        while (entries.size > maxEntries.coerceAtLeast(1)) {
            val oldestKey = entries.keys.firstOrNull() ?: break
            entries.remove(oldestKey)
        }
        return created
    }

    fun clear() {
        entries.clear()
        hits = 0
        misses = 0
    }
}

internal val SharedCardMaterialPlanCache = CardMaterialPlanCache(maxEntries = 12)

internal fun holoIridescentColors(tintArgb: Long): List<Long> =
    listOf(
        opaqueArgb(tintArgb),
        0xFF9CE8FFL,
        0xFFE4B5FFL,
        0xFFFFE29AL,
        0xFFB5FFD8L,
        0xFFFFC4D6L,
    )

internal fun buildCardMaterialPlan(key: CardMaterialCacheKey): CardMaterialPlan {
    val width = key.widthPx.toFloat().coerceAtLeast(1f)
    val height = key.heightPx.toFloat().coerceAtLeast(1f)
    val spec = key.material.normalized()
    val tint = opaqueArgb(spec.tintArgb)
    val angle = spec.angleDegrees * PI / 180.0
    val dirX = cos(angle).toFloat()
    val dirY = sin(angle).toFloat()
    val perpX = -dirY
    val perpY = dirX
    return when (spec.kind) {
        CardMaterialKind.METALLIC ->
            CardMaterialPlan(
                bands =
                    listOf(
                        staticBand(
                            width = width,
                            height = height,
                            dirX = dirX,
                            dirY = dirY,
                            perpX = perpX,
                            perpY = perpY,
                            centerPerp = width * 0.10f,
                            halfWidth = width * 0.28f,
                            colorArgb = tint,
                            alpha = SHEEN_BROAD_PEAK_WHITE_ALPHA,
                        ),
                        staticBand(
                            width = width,
                            height = height,
                            dirX = dirX,
                            dirY = dirY,
                            perpX = perpX,
                            perpY = perpY,
                            centerPerp = -width * 0.24f,
                            halfWidth = width * 0.16f,
                            colorArgb = 0xFF000000L,
                            alpha = SHEEN_SHADOW_PEAK_BLACK_ALPHA,
                        ),
                    ),
                strokes = emptyList(),
                dots = emptyList(),
            )
        CardMaterialKind.BRUSHED ->
            CardMaterialPlan(
                bands =
                    listOf(
                        staticBand(
                            width = width,
                            height = height,
                            dirX = dirX,
                            dirY = dirY,
                            perpX = perpX,
                            perpY = perpY,
                            centerPerp = -width * 0.06f,
                            halfWidth = width * 0.20f,
                            colorArgb = tint,
                            alpha = BRUSHED_STATIC_WASH_ALPHA,
                        ),
                    ),
                strokes = buildBrushedStrokes(width, height, dirX, dirY, perpX, perpY, tint),
                dots = emptyList(),
            )
        CardMaterialKind.MATTE ->
            CardMaterialPlan(
                bands =
                    listOf(
                        staticBand(
                            width = width,
                            height = height,
                            dirX = dirX,
                            dirY = dirY,
                            perpX = perpX,
                            perpY = perpY,
                            centerPerp = 0f,
                            halfWidth = width * 0.34f,
                            colorArgb = tint,
                            alpha = MATTE_STATIC_WASH_ALPHA,
                        ),
                    ),
                strokes = emptyList(),
                dots = buildMatteDots(width, height, tint),
            )
        CardMaterialKind.HOLO -> {
            val colors = holoIridescentColors(tint)
            CardMaterialPlan(
                bands =
                    colors.mapIndexed { index, color ->
                        val centerPerp = (-0.36f + index * 0.144f) * width
                        staticBand(
                            width = width,
                            height = height,
                            dirX = dirX,
                            dirY = dirY,
                            perpX = perpX,
                            perpY = perpY,
                            centerPerp = centerPerp,
                            halfWidth = width * 0.055f,
                            colorArgb = color,
                            alpha = HOLO_STATIC_BUDGET_ALPHA / colors.size.toFloat(),
                        )
                    },
                strokes = emptyList(),
                dots = buildHoloSparkles(width, height, tint),
            )
        }
    }
}

private fun buildBrushedStrokes(
    width: Float,
    height: Float,
    dirX: Float,
    dirY: Float,
    perpX: Float,
    perpY: Float,
    tintArgb: Long,
): List<CardMaterialStroke> {
    val diagonal = sqrt(width * width + height * height)
    val step = (minOf(width, height) / 54f).coerceAtLeast(2.2f)
    val centerX = width * 0.5f
    val centerY = height * 0.5f
    val strokes = mutableListOf<CardMaterialStroke>()
    var offset = -diagonal * 0.5f
    var index = 0
    while (offset <= diagonal * 0.5f) {
        val start =
            Offset(
                centerX + perpX * offset - dirX * diagonal,
                centerY + perpY * offset - dirY * diagonal,
            )
        val end =
            Offset(
                centerX + perpX * offset + dirX * diagonal,
                centerY + perpY * offset + dirY * diagonal,
            )
        val alpha = if (index % 2 == 0) BRUSHED_LINE_MAX_ALPHA else BRUSHED_LINE_MAX_ALPHA * 0.55f
        strokes += CardMaterialStroke(start = start, end = end, widthPx = 1f, colorArgb = tintArgb, alpha = alpha)
        offset += step
        index += 1
    }
    return strokes
}

private fun buildMatteDots(
    width: Float,
    height: Float,
    tintArgb: Long,
): List<CardMaterialDot> {
    val spacing = (minOf(width, height) / 22f).coerceAtLeast(8f)
    val dots = mutableListOf<CardMaterialDot>()
    var row = 0
    var y = spacing * 0.5f
    while (y < height) {
        var column = 0
        var x = if (row % 2 == 0) spacing * 0.5f else spacing
        while (x < width) {
            val jitterX = ((column * 37 + row * 17) % 7 - 3) * 0.18f
            val jitterY = ((column * 13 + row * 29) % 5 - 2) * 0.16f
            dots +=
                CardMaterialDot(
                    center = Offset(x + jitterX, y + jitterY),
                    radiusPx = 0.85f,
                    colorArgb = tintArgb,
                    alpha = MATTE_DOT_ALPHA,
                )
            x += spacing
            column += 1
        }
        y += spacing
        row += 1
    }
    return dots
}

private fun buildHoloSparkles(
    width: Float,
    height: Float,
    tintArgb: Long,
): List<CardMaterialDot> {
    val spacing = (minOf(width, height) / 16f).coerceAtLeast(10f)
    val dots = mutableListOf<CardMaterialDot>()
    var row = 0
    var y = spacing * 0.4f
    while (y < height) {
        var column = 0
        var x = if (row % 2 == 0) spacing * 0.4f else spacing * 0.9f
        while (x < width) {
            dots +=
                CardMaterialDot(
                    center = Offset(x, y),
                    radiusPx = 1.1f,
                    colorArgb = if ((row + column) % 3 == 0) tintArgb else 0xFFFFFFFFL,
                    alpha = 0.02f,
                )
            x += spacing
            column += 1
        }
        y += spacing
        row += 1
    }
    return dots
}

private fun staticBand(
    width: Float,
    height: Float,
    dirX: Float,
    dirY: Float,
    perpX: Float,
    perpY: Float,
    centerPerp: Float,
    halfWidth: Float,
    colorArgb: Long,
    alpha: Float,
): CardMaterialBand = bandGeometry(width, height, dirX, dirY, perpX, perpY, centerPerp, halfWidth, 0f, colorArgb, alpha)

private fun bandGeometry(
    width: Float,
    height: Float,
    dirX: Float,
    dirY: Float,
    perpX: Float,
    perpY: Float,
    centerPerp: Float,
    halfWidth: Float,
    alongShift: Float,
    colorArgb: Long,
    alpha: Float,
    rainbowColors: List<Long> = emptyList(),
): CardMaterialBand {
    val centerX = width * 0.5f + dirX * alongShift
    val centerY = height * 0.5f + dirY * alongShift
    val span = (width + height) * 0.95f

    fun at(
        perp: Float,
        along: Float,
    ): Offset =
        Offset(
            centerX + perpX * perp + dirX * along,
            centerY + perpY * perp + dirY * along,
        )
    val outer = centerPerp - halfWidth
    val inner = centerPerp + halfWidth
    return CardMaterialBand(
        points = listOf(at(outer, -span), at(outer, span), at(inner, span), at(inner, -span)),
        gradientStart = at(outer, 0f),
        gradientEnd = at(inner, 0f),
        colorArgb = colorArgb,
        alpha = alpha,
        rainbowColors = rainbowColors,
    )
}

/** Draws the cached static material layer (metallic bands, brushed lines, matte speckle, holo strips). */
internal fun DrawScope.drawCardMaterialStatic(
    face: AccountCardFace,
    cache: CardMaterialPlanCache = SharedCardMaterialPlanCache,
) {
    val widthPx = size.width.roundToInt().coerceAtLeast(1)
    val heightPx = size.height.roundToInt().coerceAtLeast(1)
    val spec = face.material.normalized()
    val key =
        CardMaterialCacheKey(
            widthPx = widthPx,
            heightPx = heightPx,
            material = spec,
            primaryArgb = face.primaryArgb,
            secondaryArgb = face.secondaryArgb,
        )
    val plan = cache.getOrBuild(key) { buildCardMaterialPlan(key) }
    plan.bands.forEach { band -> drawMaterialBand(band) }
    plan.strokes.forEach { stroke ->
        drawLine(
            color = Color(stroke.colorArgb).copy(alpha = stroke.alpha.coerceIn(0f, 1f)),
            start = stroke.start,
            end = stroke.end,
            strokeWidth = stroke.widthPx,
        )
    }
    plan.dots.forEach { dot ->
        drawCircle(
            color = Color(dot.colorArgb).copy(alpha = dot.alpha.coerceIn(0f, 1f)),
            radius = dot.radiusPx,
            center = dot.center,
        )
    }
}

private fun DrawScope.drawMaterialBand(band: CardMaterialBand) {
    val path =
        Path().apply {
            val first = band.points.firstOrNull() ?: return
            moveTo(first.x, first.y)
            for (index in 1 until band.points.size) {
                val point = band.points[index]
                lineTo(point.x, point.y)
            }
            close()
        }
    val brush =
        if (band.rainbowColors.isEmpty()) {
            Brush.linearGradient(
                colors =
                    listOf(
                        Color.Transparent,
                        Color(band.colorArgb).copy(alpha = band.alpha.coerceIn(0f, 1f)),
                        Color.Transparent,
                    ),
                start = band.gradientStart,
                end = band.gradientEnd,
            )
        } else {
            val stops = mutableListOf(0f to Color.Transparent)
            val count = band.rainbowColors.size
            band.rainbowColors.forEachIndexed { index, color ->
                val fraction = (index + 1f) / (count + 1f)
                stops += fraction to Color(color).copy(alpha = band.alpha.coerceIn(0f, 1f))
            }
            stops += 1f to Color.Transparent
            Brush.linearGradient(
                colorStops = stops.toTypedArray(),
                start = band.gradientStart,
                end = band.gradientEnd,
            )
        }
    drawPath(path = path, brush = brush)
}

/** Rendered highlight parameters shared by the renderer and unit tests. */
internal data class CardSpecularHighlightParams(
    val kind: CardMaterialKind,
    val angleDegrees: Float,
    val centerPerpFraction: Float,
    val halfWidthFraction: Float,
    val alongShiftFraction: Float,
    val radialCenterXFraction: Float,
    val radialCenterYFraction: Float,
    val radialRadiusFraction: Float,
    val alpha: Float,
)

private const val BAND_NORMAL_TILT_SHIFT: Float = 0.18f
private const val BAND_VERTICAL_TILT_SHIFT: Float = 0.08f
private const val BAND_ALONG_TILT_SHIFT: Float = 0.08f

/**
 * Projects the 2D tilt onto each band's gradient normal (plus a vertical bias and a tilt-driven
 * rotation) so both x and y move METALLIC, BRUSHED and HOLO highlights; MATTE keeps its radial
 * highlight centre driven by both axes.
 */
internal fun cardSpecularHighlightParams(
    material: MaterialSpec,
    tilt: CardTilt,
): CardSpecularHighlightParams? {
    val spec = material.normalized()
    val intensity = spec.intensity
    if (intensity <= 0f) return null
    val bounded = tilt.bounded()
    val shift = cardSpecularShift(bounded)
    val normalizedShiftX = (shift.centerXFraction - 0.5f) * 2f
    val baseAngleRadians = spec.angleDegrees * PI / 180.0
    val baseDirX = cos(baseAngleRadians).toFloat()
    val baseDirY = sin(baseAngleRadians).toFloat()
    val basePerpX = -baseDirY
    val basePerpY = baseDirX
    val normalProjection = (bounded.x * basePerpX + bounded.y * basePerpY).coerceIn(-1.5f, 1.5f)
    val alongProjection = (bounded.x * baseDirX + bounded.y * baseDirY).coerceIn(-1.5f, 1.5f)
    val rotationDegrees =
        ((bounded.x * 0.65f + bounded.y * 0.35f) * MAX_SPECULAR_ROTATION_DEGREES)
            .coerceIn(-MAX_SPECULAR_ROTATION_DEGREES, MAX_SPECULAR_ROTATION_DEGREES)
    val bandAngle = normalizeCardAngle((spec.angleDegrees.toFloat() + rotationDegrees).roundToInt()).toFloat()
    val alongShiftFraction = alongProjection * BAND_ALONG_TILT_SHIFT
    val verticalBias = bounded.y * BAND_VERTICAL_TILT_SHIFT
    val bandCenterFromTilt = normalProjection * BAND_NORMAL_TILT_SHIFT + verticalBias
    return when (spec.kind) {
        CardMaterialKind.METALLIC ->
            CardSpecularHighlightParams(
                kind = spec.kind,
                angleDegrees = bandAngle,
                centerPerpFraction = (0.18f + normalizedShiftX * 0.26f + bandCenterFromTilt).coerceIn(-0.45f, 0.75f),
                halfWidthFraction = 0.055f,
                alongShiftFraction = alongShiftFraction,
                radialCenterXFraction = shift.centerXFraction,
                radialCenterYFraction = shift.centerYFraction,
                radialRadiusFraction = 0.58f,
                alpha = SHEEN_SPECULAR_PEAK_WHITE_ALPHA * intensity,
            )
        CardMaterialKind.BRUSHED ->
            CardSpecularHighlightParams(
                kind = spec.kind,
                angleDegrees = bandAngle,
                centerPerpFraction = (normalizedShiftX * 0.30f + bandCenterFromTilt).coerceIn(-0.5f, 0.6f),
                halfWidthFraction = 0.15f,
                alongShiftFraction = alongShiftFraction * 0.6f,
                radialCenterXFraction = shift.centerXFraction,
                radialCenterYFraction = shift.centerYFraction,
                radialRadiusFraction = 0.58f,
                alpha = BRUSHED_MOVING_PEAK_ALPHA * intensity,
            )
        CardMaterialKind.MATTE ->
            CardSpecularHighlightParams(
                kind = spec.kind,
                angleDegrees = bandAngle,
                centerPerpFraction = 0f,
                halfWidthFraction = 0.58f,
                alongShiftFraction = 0f,
                radialCenterXFraction = shift.centerXFraction,
                radialCenterYFraction = shift.centerYFraction,
                radialRadiusFraction = 0.58f,
                alpha = MATTE_MOVING_PEAK_ALPHA * intensity,
            )
        CardMaterialKind.HOLO ->
            CardSpecularHighlightParams(
                kind = spec.kind,
                angleDegrees = bandAngle,
                centerPerpFraction = (normalizedShiftX * 0.22f + bandCenterFromTilt).coerceIn(-0.5f, 0.6f),
                halfWidthFraction = 0.24f,
                alongShiftFraction = alongShiftFraction,
                radialCenterXFraction = shift.centerXFraction,
                radialCenterYFraction = shift.centerYFraction,
                radialRadiusFraction = 0.58f,
                alpha = HOLO_MOVING_PEAK_ALPHA * intensity,
            )
    }
}

internal fun cardSpecularHighlightParams(
    face: AccountCardFace,
    tilt: CardTilt,
): CardSpecularHighlightParams? = cardSpecularHighlightParams(face.material, tilt)

/**
 * Draws the moving specular pass for [face]'s material using the shared bounded [tilt]. It must be
 * called inside the rounded-rect clip so highlights never leak past corners or image edges.
 */
internal fun DrawScope.drawCardSpecularHighlight(
    face: AccountCardFace,
    tilt: CardTilt,
) {
    val params = cardSpecularHighlightParams(face.material, tilt) ?: return
    val width = size.width.coerceAtLeast(1f)
    val height = size.height.coerceAtLeast(1f)
    val tint = face.material.normalized().tintArgb
    if (params.kind == CardMaterialKind.MATTE) {
        val center = Offset(width * params.radialCenterXFraction, height * params.radialCenterYFraction)
        drawRect(
            brush =
                Brush.radialGradient(
                    colors = listOf(Color(tint).copy(alpha = params.alpha.coerceIn(0f, 1f)), Color.Transparent),
                    center = center,
                    radius = maxOf(width, height) * params.radialRadiusFraction,
                ),
        )
        return
    }
    val angle = params.angleDegrees * PI / 180.0
    val dirX = cos(angle).toFloat()
    val dirY = sin(angle).toFloat()
    val band =
        bandGeometry(
            width = width,
            height = height,
            dirX = dirX,
            dirY = dirY,
            perpX = -dirY,
            perpY = dirX,
            centerPerp = width * params.centerPerpFraction,
            halfWidth = width * params.halfWidthFraction,
            alongShift = height * params.alongShiftFraction,
            colorArgb = tint,
            alpha = params.alpha.coerceIn(0f, 1f),
            rainbowColors = if (params.kind == CardMaterialKind.HOLO) holoIridescentColors(tint) else emptyList(),
        )
    drawMaterialBand(band)
}

/** Draws the clipped material layers for the shared backdrop (kept together for one clipPath). */
internal fun DrawScope.drawCardMaterialAndSpecular(
    face: AccountCardFace,
    tilt: CardTilt,
) {
    drawCardMaterialStatic(face)
    drawCardSpecularHighlight(face, tilt)
}

/** Clips [draw] to the card rounded rectangle; used by tests and the shared backdrop. */
internal inline fun DrawScope.clipToCardRoundRect(
    cornerRadiusPx: Float,
    draw: DrawScope.() -> Unit,
) {
    clipPath(cardRoundedRectPath(size, cornerRadiusPx)) { draw() }
}
