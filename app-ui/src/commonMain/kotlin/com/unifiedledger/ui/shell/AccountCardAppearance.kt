package com.unifiedledger.ui.shell

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unifiedledger.domain.AccountKind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Wave 3 Lane 3A: the visual surface of a payment/asset card in the Wallet deck.
 *
 * Everything in this file is presentation-only colour math: amounts stay in exact `Long` minor
 * units everywhere else. The trickle of `Float`/`Double` below is limited to visual RGB, alpha
 * and backdrop geometry — never to a money value.
 */
enum class AccountCardTexture {
    NONE,
    LINES,
    DOTS,
    RINGS,
    WAVES,
    GRID,
    RAYS,
}

/**
 * One resolved card face: two opaque ARGB tones, a procedural texture and the preset that seeded
 * it (or `null` for the automatic by-kind fallback). [isCreditDarkened] records that the credit
 * darkening pass was applied so a round-trip through [encodeAccountCardFace] is lossless.
 */
data class AccountCardFace(
    val primaryArgb: Long,
    val secondaryArgb: Long,
    val texture: AccountCardTexture,
    val presetId: String? = null,
    val isCreditDarkened: Boolean = false,
)

/** One built-in Chinese bank / payment preset, matched against the account name by keyword. */
data class AccountCardPreset(
    val id: String,
    val displayName: String,
    val keywords: List<String>,
    val primaryArgb: Long,
    val secondaryArgb: Long,
    val defaultTexture: AccountCardTexture,
)

/** Fraction of brightness removed from credit / liability card faces (~26%). */
const val CREDIT_DARKEN_FRACTION: Float = 0.26f

private const val ENCODING_VERSION: String = "v1"
private const val ENCODING_SEPARATOR: String = "|"
private const val ENCODING_NULL_PRESET: String = "-"
private const val DEEP_INK_ARGB: Long = 0xFF101828L
private const val WHITE_ARGB: Long = 0xFFFFFFFFL

private val CREDIT_KEYWORDS: List<String> = listOf("信用卡", "花呗", "白条")
private val INVESTMENT_KEYWORDS: List<String> = listOf("投资", "基金", "股票", "证券", "理财")

/** The 17 built-in Chinese bank and payment presets, in display order. */
val ACCOUNT_CARD_PRESETS: List<AccountCardPreset> =
    listOf(
        AccountCardPreset("cmb", "招商银行", listOf("招商银行", "招行", "CMB"), 0xFFC8161DL, 0xFF8E0E14L, AccountCardTexture.RINGS),
        AccountCardPreset("icbc", "工商银行", listOf("工商银行", "工行", "ICBC"), 0xFFC61D23L, 0xFF8F1318L, AccountCardTexture.LINES),
        AccountCardPreset("ccb", "建设银行", listOf("建设银行", "建行", "CCB"), 0xFF003B8FL, 0xFF00255CL, AccountCardTexture.GRID),
        AccountCardPreset("abc", "农业银行", listOf("农业银行", "农行", "ABC"), 0xFF007A53L, 0xFF005238L, AccountCardTexture.WAVES),
        AccountCardPreset("boc", "中国银行", listOf("中国银行", "中行", "BOC"), 0xFFA81B2CL, 0xFF74111EL, AccountCardTexture.RAYS),
        AccountCardPreset("bocom", "交通银行", listOf("交通银行", "交行", "BOCOM"), 0xFF1C3F8CL, 0xFF112A63L, AccountCardTexture.LINES),
        AccountCardPreset("psbc", "邮储银行", listOf("邮储银行", "邮政", "PSBC"), 0xFF007B4AL, 0xFF005332L, AccountCardTexture.DOTS),
        AccountCardPreset("cmbc", "民生银行", listOf("民生银行", "民生", "CMBC"), 0xFF136F8AL, 0xFF0C4B60L, AccountCardTexture.WAVES),
        AccountCardPreset("citic", "中信银行", listOf("中信银行", "中信", "CITIC"), 0xFFB81B22L, 0xFF801217L, AccountCardTexture.DOTS),
        AccountCardPreset("spdb", "浦发银行", listOf("浦发银行", "浦发", "SPDB"), 0xFF173E88L, 0xFF0F2A60L, AccountCardTexture.GRID),
        AccountCardPreset("cib", "兴业银行", listOf("兴业银行", "兴业", "CIB"), 0xFF0A5BA8L, 0xFF063E75L, AccountCardTexture.RAYS),
        AccountCardPreset("pab", "平安银行", listOf("平安银行", "平安", "PAB"), 0xFFEA5504L, 0xFFA83A00L, AccountCardTexture.LINES),
        AccountCardPreset("ceb", "光大银行", listOf("光大银行", "光大", "CEB"), 0xFF6B2D8BL, 0xFF491C5FL, AccountCardTexture.DOTS),
        AccountCardPreset("hxb", "华夏银行", listOf("华夏银行", "华夏", "HXB"), 0xFFC9282DL, 0xFF8C1A1FL, AccountCardTexture.GRID),
        AccountCardPreset("cgb", "广发银行", listOf("广发银行", "广发", "CGB"), 0xFFC4161CL, 0xFF870F14L, AccountCardTexture.LINES),
        AccountCardPreset("wechat", "微信支付", listOf("微信支付", "微信", "零钱"), 0xFF07C160L, 0xFF058A44L, AccountCardTexture.WAVES),
        AccountCardPreset("alipay", "支付宝", listOf("支付宝", "余额宝", "花呗"), 0xFF1677FFL, 0xFF0E54B8L, AccountCardTexture.RINGS),
    )

/** Human-readable texture label used by the card-face customisation sheet. */
fun accountCardTextureLabel(texture: AccountCardTexture): String =
    when (texture) {
        AccountCardTexture.NONE -> "无纹理"
        AccountCardTexture.LINES -> "斜线"
        AccountCardTexture.DOTS -> "圆点"
        AccountCardTexture.RINGS -> "同心圆"
        AccountCardTexture.WAVES -> "波浪"
        AccountCardTexture.GRID -> "网格"
        AccountCardTexture.RAYS -> "射线"
    }

/** True when the account is a credit/liability surface that receives the 26% darkening pass. */
fun isCreditAccount(
    accountName: String,
    accountKind: AccountKind,
): Boolean =
    accountKind == AccountKind.LIABILITY ||
        CREDIT_KEYWORDS.any { keyword -> accountName.contains(keyword, ignoreCase = true) }

/** Pure visual RGB darkening (alpha preserved). Used only for card surfaces, never for money. */
fun darkenArgb(
    argb: Long,
    fraction: Float,
): Long {
    val factor = 1f - fraction.coerceIn(0f, 1f)
    val alpha = (argb ushr 24) and 0xFFL
    val red = (((argb ushr 16) and 0xFFL) * factor).toLong().coerceIn(0L, 255L)
    val green = (((argb ushr 8) and 0xFFL) * factor).toLong().coerceIn(0L, 255L)
    val blue = ((argb and 0xFFL) * factor).toLong().coerceIn(0L, 255L)
    return (alpha shl 24) or (red shl 16) or (green shl 8) or blue
}

/** WCAG relative luminance of an opaque ARGB colour. Visual only. */
fun relativeLuminance(argb: Long): Double {
    fun channel(shift: Int): Double {
        val srgb = ((argb ushr shift) and 0xFFL) / 255.0
        return if (srgb <= 0.03928) srgb / 12.92 else ((srgb + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
}

/**
 * Luminance threshold below which a card face counts as a rich, saturated brand surface.
 * All 17 bank/payment presets sit well below it (the brightest is WeChat green at ~0.39), while
 * genuinely pale/pastel custom faces sit above it.
 */
internal const val WHITE_INK_LUMINANCE_THRESHOLD: Double = 0.56

/**
 * Automatic high-contrast ink for a card surface, white-preferred for rich saturated brand colours.
 *
 * A pure WCAG contrast-ratio maximiser flips to black ink above luminance ~0.199, which puts dark
 * text on Alipay blue (`#1677FF`, L=0.206) and WeChat green (`#07C160`, L=0.390). Those cards are
 * designed to carry pure white ink, so every face darker than [WHITE_INK_LUMINANCE_THRESHOLD]
 * renders white; only genuinely pale/pastel faces get the deep ink `#101828`.
 */
fun chooseCardInk(primaryArgb: Long): Color =
    if (relativeLuminance(primaryArgb) < WHITE_INK_LUMINANCE_THRESHOLD) {
        Color(WHITE_ARGB)
    } else {
        Color(DEEP_INK_ARGB)
    }

/**
 * Ink for the circular white brand badge on top of a card face: a deepened version of the card's
 * own hue on saturated faces, or the deep ink itself on pale faces where darkening stays light.
 */
fun chooseCardBadgeInk(face: AccountCardFace): Color =
    if (relativeLuminance(face.primaryArgb) >= WHITE_INK_LUMINANCE_THRESHOLD) {
        Color(DEEP_INK_ARGB)
    } else {
        Color(darkenArgb(face.primaryArgb, 0.30f))
    }

/**
 * Single-character brand monogram for the circular badge: the first character of the matched
 * preset's display name, or of the account name itself when no preset matched.
 */
fun accountCardMonogram(accountName: String): String {
    val preset = matchAccountCardPreset(accountName)
    val source = (preset?.displayName ?: accountName).trim()
    if (source.isEmpty()) return "账"
    val first = source.first()
    return if (first in 'a'..'z') first.uppercaseChar().toString() else first.toString()
}

/** Resolves the card face for one account, preferring an explicit stored face over auto-match. */
fun resolveAccountCardFace(
    accountName: String,
    accountKind: AccountKind = AccountKind.ASSET,
    storedEncoded: String? = null,
): AccountCardFace {
    storedEncoded?.let { raw -> decodeAccountCardFace(raw) }?.let { stored -> return stored }
    val credit = isCreditAccount(accountName, accountKind)
    val preset = matchAccountCardPreset(accountName)
    if (preset != null) {
        return faceFromPreset(preset, texture = preset.defaultTexture, credit = credit)
    }
    return fallbackFace(accountName, accountKind, credit, texture = null)
}

/**
 * Matches the preset whose keyword is the longest hit in the account name, so a more specific
 * code (`BOCOM`, `CMBC`) wins over a shorter prefix (`BOC`, `CMB`). Ties keep display order.
 */
private fun matchAccountCardPreset(accountName: String): AccountCardPreset? {
    var bestPreset: AccountCardPreset? = null
    var bestLength = 0
    for (preset in ACCOUNT_CARD_PRESETS) {
        for (keyword in preset.keywords) {
            if (keyword.length > bestLength && accountName.contains(keyword, ignoreCase = true)) {
                bestPreset = preset
                bestLength = keyword.length
            }
        }
    }
    return bestPreset
}

/** Builds a face from one preset id, applying the credit darkening pass when appropriate. */
fun accountCardFaceFromPreset(
    presetId: String,
    accountName: String,
    accountKind: AccountKind,
    texture: AccountCardTexture? = null,
): AccountCardFace? {
    val preset = ACCOUNT_CARD_PRESETS.firstOrNull { it.id == presetId } ?: return null
    val credit = isCreditAccount(accountName, accountKind)
    return faceFromPreset(preset, texture = texture ?: preset.defaultTexture, credit = credit)
}

/** Replaces only the texture of an existing face, preserving colour, preset and credit flag. */
fun accountCardFaceWithTexture(
    face: AccountCardFace,
    texture: AccountCardTexture,
): AccountCardFace = face.copy(texture = texture)

private fun faceFromPreset(
    preset: AccountCardPreset,
    texture: AccountCardTexture,
    credit: Boolean,
): AccountCardFace =
    AccountCardFace(
        primaryArgb =
            if (credit) darkenArgb(preset.primaryArgb, CREDIT_DARKEN_FRACTION) else preset.primaryArgb,
        secondaryArgb =
            if (credit) darkenArgb(preset.secondaryArgb, CREDIT_DARKEN_FRACTION) else preset.secondaryArgb,
        texture = texture,
        presetId = preset.id,
        isCreditDarkened = credit,
    )

private fun fallbackFace(
    accountName: String,
    accountKind: AccountKind,
    credit: Boolean,
    texture: AccountCardTexture?,
): AccountCardFace {
    val investment = INVESTMENT_KEYWORDS.any { keyword -> accountName.contains(keyword, ignoreCase = true) }
    val base =
        when {
            investment -> Triple(0xFF8A6A1FL, 0xFF5F4814L, AccountCardTexture.RAYS)
            accountKind == AccountKind.LIABILITY -> Triple(0xFF4F5A70L, 0xFF333C4EL, AccountCardTexture.LINES)
            accountKind == AccountKind.ASSET -> Triple(0xFF2E6F63L, 0xFF1D4A42L, AccountCardTexture.WAVES)
            else -> Triple(0xFF445A86L, 0xFF2C3C5CL, AccountCardTexture.GRID)
        }
    val resolvedTexture = texture ?: base.third
    return AccountCardFace(
        primaryArgb = if (credit) darkenArgb(base.first, CREDIT_DARKEN_FRACTION) else base.first,
        secondaryArgb = if (credit) darkenArgb(base.second, CREDIT_DARKEN_FRACTION) else base.second,
        texture = resolvedTexture,
        presetId = null,
        isCreditDarkened = credit,
    )
}

/** Lossless, versioned encoding of a card face for the (no-SQLite-change) preferences port. */
fun encodeAccountCardFace(face: AccountCardFace): String =
    listOf(
        ENCODING_VERSION,
        formatArgbHex(face.primaryArgb),
        formatArgbHex(face.secondaryArgb),
        face.texture.name,
        face.presetId ?: ENCODING_NULL_PRESET,
        if (face.isCreditDarkened) "1" else "0",
    ).joinToString(ENCODING_SEPARATOR)

/** Fail-closed decoder: any unknown, truncated or corrupt string returns `null`. */
fun decodeAccountCardFace(raw: String?): AccountCardFace? {
    if (raw.isNullOrEmpty()) return null
    val parts = raw.split(ENCODING_SEPARATOR)
    if (parts.size != 6) return null
    if (parts[0] != ENCODING_VERSION) return null
    val primary = parseArgbHex(parts[1]) ?: return null
    val secondary = parseArgbHex(parts[2]) ?: return null
    val texture = AccountCardTexture.entries.firstOrNull { it.name == parts[3] } ?: return null
    val presetPart = parts[4]
    val presetId =
        if (presetPart == ENCODING_NULL_PRESET) {
            null
        } else {
            if (ACCOUNT_CARD_PRESETS.none { it.id == presetPart }) return null
            presetPart
        }
    val credit =
        when (parts[5]) {
            "0" -> false
            "1" -> true
            else -> return null
        }
    return AccountCardFace(
        primaryArgb = primary,
        secondaryArgb = secondary,
        texture = texture,
        presetId = presetId,
        isCreditDarkened = credit,
    )
}

private fun formatArgbHex(argb: Long): String = (argb and 0xFFFFFFFFL).toString(16).padStart(8, '0')

private fun parseArgbHex(token: String): Long? {
    if (token.length != 8) return null
    if (!token.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
    val value = token.toLongOrNull(16) ?: return null
    val alpha = (value ushr 24) and 0xFFL
    if (alpha == 0L) return null
    return value
}

/** Upper bounds for the metallic sheen bands so bright highlights never wash out card ink. */
internal const val METALLIC_SHEEN_MAX_WHITE_ALPHA: Float = 0.18f
internal const val METALLIC_SHEEN_MAX_BLACK_ALPHA: Float = 0.08f

/** Sheen band tilt, measured from vertical, matching the steep wallet card light angle. */
internal const val SHEEN_ANGLE_FROM_VERTICAL_DEGREES: Double = 18.0
internal const val SHEEN_BROAD_PEAK_WHITE_ALPHA: Float = 0.16f
internal const val SHEEN_SHADOW_PEAK_BLACK_ALPHA: Float = 0.065f
internal const val SHEEN_SPECULAR_PEAK_WHITE_ALPHA: Float = 0.08f

/** Rim highlight alpha curve: bright top centre, softer corners, faint upper sides, clear lower half. */
internal const val RIM_TOP_CENTER_ALPHA: Float = 0.38f
internal const val RIM_TOP_CORNER_ALPHA: Float = 0.22f
internal const val RIM_UPPER_SIDE_ALPHA: Float = 0.10f
internal const val RIM_LOWER_ALPHA: Float = 0f
internal const val RIM_STROKE_WIDTH_PX: Float = 1f
internal val RIM_DEFAULT_CORNER_RADIUS = 22.dp

private const val RIM_CORNER_END_FRACTION: Float = 0.12f
private const val RIM_UPPER_SIDE_END_FRACTION: Float = 0.28f

/**
 * Pure alpha profile of the inner rim highlight as a function of vertical position on the card
 * (`0f` = top edge, `1f` = bottom edge). Decays monotonically to transparent in the lower half.
 */
internal fun rimHighlightAlphaAt(verticalFraction: Float): Float {
    val t = verticalFraction.coerceIn(0f, 1f)
    return when {
        t <= RIM_CORNER_END_FRACTION ->
            lerpAlpha(RIM_TOP_CENTER_ALPHA, RIM_TOP_CORNER_ALPHA, t / RIM_CORNER_END_FRACTION)
        t <= RIM_UPPER_SIDE_END_FRACTION ->
            lerpAlpha(
                RIM_TOP_CORNER_ALPHA,
                RIM_UPPER_SIDE_ALPHA,
                (t - RIM_CORNER_END_FRACTION) / (RIM_UPPER_SIDE_END_FRACTION - RIM_CORNER_END_FRACTION),
            )
        t <= 0.5f ->
            lerpAlpha(
                RIM_UPPER_SIDE_ALPHA,
                RIM_LOWER_ALPHA,
                (t - RIM_UPPER_SIDE_END_FRACTION) / (0.5f - RIM_UPPER_SIDE_END_FRACTION),
            )
        else -> RIM_LOWER_ALPHA
    }
}

private fun lerpAlpha(
    start: Float,
    end: Float,
    fraction: Float,
): Float = start + (end - start) * fraction.coerceIn(0f, 1f)

/**
 * Multi-band metallic card chrome: saturated primary→secondary gradient, broad diagonal sheen,
 * adjacent dark metallic shadow band and a narrow crisp specular highlight. Visual-only drawing.
 */
internal fun DrawScope.drawAccountCardBase(face: AccountCardFace) {
    drawRect(
        brush =
            Brush.linearGradient(
                colors = listOf(Color(face.primaryArgb), Color(face.secondaryArgb)),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            ),
    )
    val angle = SHEEN_ANGLE_FROM_VERTICAL_DEGREES * PI / 180.0
    val dirX = -sin(angle).toFloat()
    val dirY = cos(angle).toFloat()
    val perpX = -dirY
    val perpY = dirX
    val width = size.width
    drawSheenBand(
        color = Color.White,
        peakAlpha = SHEEN_BROAD_PEAK_WHITE_ALPHA,
        centerPerp = width * 0.10f,
        halfWidth = width * 0.28f,
        dirX = dirX,
        dirY = dirY,
        perpX = perpX,
        perpY = perpY,
    )
    drawSheenBand(
        color = Color.Black,
        peakAlpha = SHEEN_SHADOW_PEAK_BLACK_ALPHA,
        centerPerp = -width * 0.24f,
        halfWidth = width * 0.16f,
        dirX = dirX,
        dirY = dirY,
        perpX = perpX,
        perpY = perpY,
    )
    drawSheenBand(
        color = Color.White,
        peakAlpha = SHEEN_SPECULAR_PEAK_WHITE_ALPHA,
        centerPerp = width * 0.40f,
        halfWidth = width * 0.045f,
        dirX = dirX,
        dirY = dirY,
        perpX = perpX,
        perpY = perpY,
    )
}

private fun DrawScope.drawSheenBand(
    color: Color,
    peakAlpha: Float,
    centerPerp: Float,
    halfWidth: Float,
    dirX: Float,
    dirY: Float,
    perpX: Float,
    perpY: Float,
) {
    val centerX = size.width * 0.5f
    val centerY = size.height * 0.5f
    val span = (size.width + size.height) * 0.9f

    fun point(
        perp: Float,
        along: Float,
    ): Offset =
        Offset(
            centerX + perpX * perp + dirX * along,
            centerY + perpY * perp + dirY * along,
        )
    val outerPerp = centerPerp - halfWidth
    val innerPerp = centerPerp + halfWidth
    val p0 = point(outerPerp, -span)
    val p1 = point(outerPerp, span)
    val p2 = point(innerPerp, span)
    val p3 = point(innerPerp, -span)
    val band =
        Path().apply {
            moveTo(p0.x, p0.y)
            lineTo(p1.x, p1.y)
            lineTo(p2.x, p2.y)
            lineTo(p3.x, p3.y)
            close()
        }
    drawPath(
        path = band,
        brush =
            Brush.linearGradient(
                colors =
                    listOf(
                        Color.Transparent,
                        color.copy(alpha = peakAlpha),
                        Color.Transparent,
                    ),
                start = point(outerPerp, 0f),
                end = point(innerPerp, 0f),
            ),
    )
}

/**
 * True rounded-corner inner rim stroke: a crisp one-pixel highlight that hugs the top edge, curves
 * down both top corners and fades seamlessly to transparent on the lower half of the card.
 */
internal fun DrawScope.drawAccountCardRimHighlight(cornerRadius: Dp = RIM_DEFAULT_CORNER_RADIUS) {
    val stroke = RIM_STROKE_WIDTH_PX
    val inset = stroke * 0.5f
    val width = size.width
    val height = size.height
    val radius = cornerRadius.toPx().coerceAtMost(height * 0.5f).coerceAtMost(width * 0.5f)
    if (width <= inset * 2f || height <= inset * 2f) return
    val left = inset
    val top = inset
    val right = width - inset
    val cornerEndAlpha = rimHighlightAlphaAt(RIM_CORNER_END_FRACTION)
    val topEdgeStart = left + radius
    val topEdgeEnd = right - radius
    if (topEdgeEnd > topEdgeStart) {
        drawLine(
            brush =
                Brush.horizontalGradient(
                    colors =
                        listOf(
                            Color.White.copy(alpha = RIM_TOP_CORNER_ALPHA),
                            Color.White.copy(alpha = RIM_TOP_CENTER_ALPHA),
                            Color.White.copy(alpha = RIM_TOP_CORNER_ALPHA),
                        ),
                    startX = topEdgeStart,
                    endX = topEdgeEnd,
                ),
            start = Offset(topEdgeStart, top),
            end = Offset(topEdgeEnd, top),
            strokeWidth = stroke,
        )
    }
    val cornerStroke = Stroke(width = stroke)
    drawArc(
        color = Color.White.copy(alpha = cornerEndAlpha),
        startAngle = -90f,
        sweepAngle = 90f,
        useCenter = false,
        topLeft = Offset(right - radius * 2f, top),
        size = Size(radius * 2f, radius * 2f),
        style = cornerStroke,
    )
    drawArc(
        color = Color.White.copy(alpha = cornerEndAlpha),
        startAngle = 180f,
        sweepAngle = 90f,
        useCenter = false,
        topLeft = Offset(left, top),
        size = Size(radius * 2f, radius * 2f),
        style = cornerStroke,
    )
    val sideTop = top + radius
    val sideBottom = height - inset
    if (sideBottom > sideTop) {
        val sideSpan = sideBottom - sideTop
        val upperStop = ((height * RIM_UPPER_SIDE_END_FRACTION - sideTop) / sideSpan).coerceIn(0f, 1f)
        val fadeStop = ((height * 0.5f - sideTop) / sideSpan).coerceIn(0f, 1f)
        val sideBrush =
            Brush.verticalGradient(
                colorStops =
                    arrayOf(
                        0f to Color.White.copy(alpha = cornerEndAlpha),
                        upperStop to Color.White.copy(alpha = RIM_UPPER_SIDE_ALPHA),
                        fadeStop to Color.White.copy(alpha = RIM_LOWER_ALPHA),
                        1f to Color.White.copy(alpha = RIM_LOWER_ALPHA),
                    ),
                startY = sideTop,
                endY = sideBottom,
            )
        drawLine(
            brush = sideBrush,
            start = Offset(right, sideTop),
            end = Offset(right, sideBottom),
            strokeWidth = stroke,
        )
        drawLine(
            brush = sideBrush,
            start = Offset(left, sideTop),
            end = Offset(left, sideBottom),
            strokeWidth = stroke,
        )
    }
}

/** Low-alpha procedural textures drawn over the card gradient. */
internal fun DrawScope.drawAccountCardTexture(
    texture: AccountCardTexture,
    ink: Color,
) {
    val lineColor = ink.copy(alpha = 0.10f)
    when (texture) {
        AccountCardTexture.NONE -> Unit
        AccountCardTexture.LINES -> {
            val step = 22.dp.toPx()
            val stroke = 1.5.dp.toPx()
            var x = -size.height
            while (x < size.width) {
                drawLine(lineColor, Offset(x, size.height), Offset(x + size.height, 0f), stroke)
                x += step
            }
        }
        AccountCardTexture.DOTS -> {
            val step = 20.dp.toPx()
            val radius = 1.6.dp.toPx()
            var y = step / 2f
            while (y < size.height) {
                var x = step / 2f
                while (x < size.width) {
                    drawCircle(lineColor, radius, Offset(x, y))
                    x += step
                }
                y += step
            }
        }
        AccountCardTexture.RINGS -> {
            val center = Offset(size.width * 0.88f, size.height * 0.16f)
            val step = 18.dp.toPx()
            val stroke = Stroke(width = 1.3.dp.toPx())
            var radius = step
            while (radius < size.width) {
                drawCircle(lineColor, radius, center, style = stroke)
                radius += step
            }
        }
        AccountCardTexture.WAVES -> {
            val stroke = Stroke(width = 1.4.dp.toPx())
            val step = size.height / 5f
            var index = 0
            while (index < 5) {
                drawArc(
                    color = lineColor,
                    startAngle = 200f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(-size.width * 0.15f, index * step - step * 0.5f),
                    size = Size(size.width * 1.3f, step * 1.6f),
                    style = stroke,
                )
                index++
            }
        }
        AccountCardTexture.GRID -> {
            val step = 24.dp.toPx()
            val stroke = 1.dp.toPx()
            var x = step
            while (x < size.width) {
                drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), stroke)
                x += step
            }
            var y = step
            while (y < size.height) {
                drawLine(lineColor, Offset(0f, y), Offset(size.width, y), stroke)
                y += step
            }
        }
        AccountCardTexture.RAYS -> {
            val origin = Offset(size.width, 0f)
            val length = size.width * 2.4f
            val steps = 12
            val stroke = 1.2.dp.toPx()
            var index = 0
            while (index <= steps) {
                val angle = PI / 2.0 + (PI / 2.0) * (index.toDouble() / steps.toDouble())
                val end =
                    Offset(
                        origin.x + (cos(angle) * length).toFloat(),
                        origin.y + (sin(angle) * length).toFloat(),
                    )
                drawLine(lineColor, origin, end, stroke)
                index++
            }
        }
    }
}
