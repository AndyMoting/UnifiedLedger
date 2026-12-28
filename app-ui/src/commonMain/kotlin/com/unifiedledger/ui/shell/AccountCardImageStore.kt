package com.unifiedledger.ui.shell

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap

/** Hard bounds for the app-private card face photo pipeline. */
object CardFaceImageLimits {
    const val MAX_SOURCE_BYTES: Int = 8 * 1024 * 1024
    const val MAX_SOURCE_DIMENSION_PX: Int = 8192
    const val MAX_SOURCE_PIXELS: Long = 24_000_000L
    const val MAX_DECODE_DIMENSION_PX: Int = 2048
    const val OUTPUT_WIDTH_PX: Int = 960
    const val OUTPUT_HEIGHT_PX: Int = 540
    const val MAX_OUTPUT_BYTES: Int = 1_500_000
    const val MIN_ASSET_TOKEN_LENGTH: Int = 6
    const val MAX_ASSET_TOKEN_LENGTH: Int = 64
    const val CROP_ASPECT_WIDTH: Int = 16
    const val CROP_ASPECT_HEIGHT: Int = 9
    const val MIN_ZOOM_PERCENT: Int = 100
    const val MAX_ZOOM_PERCENT: Int = 300
    const val SOURCE_STAGING_MAX_DIMENSION_PX: Int = 1600
    const val SOURCE_STAGING_MAX_BYTES: Int = 3_000_000
    const val IMAGE_DISPLAY_SCRIM_ALPHA: Float = 0.60f
}

/** Where the cropped card photo is anchored inside the chosen source image. */
enum class CardFaceImageCropAnchor(
    val label: String,
) {
    CENTER("居中"),
    TOP("偏上"),
    BOTTOM("偏下"),
    LEFT("偏左"),
    RIGHT("偏右"),
}

/** User crop choice. Zoom is an integer percentage so the encoded/draft value stays deterministic. */
data class CardFaceImageCrop(
    val anchor: CardFaceImageCropAnchor = CardFaceImageCropAnchor.CENTER,
    val zoomPercent: Int = CardFaceImageLimits.MIN_ZOOM_PERCENT,
) {
    fun normalized(): CardFaceImageCrop = copy(zoomPercent = zoomPercent.coerceIn(CardFaceImageLimits.MIN_ZOOM_PERCENT, CardFaceImageLimits.MAX_ZOOM_PERCENT))
}

data class CardFaceImageSize(
    val widthPx: Int,
    val heightPx: Int,
)

data class CardFaceCropRect(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

/** EXIF orientation normalisation: rotate clockwise first, then mirror horizontally. */
data class ExifTransform(
    val rotationDegreesClockwise: Int,
    val mirrorHorizontal: Boolean,
) {
    val swapsDimensions: Boolean get() = rotationDegreesClockwise == 90 || rotationDegreesClockwise == 270
}

fun isValidCardFaceImageCrop(crop: CardFaceImageCrop): Boolean = crop.zoomPercent in CardFaceImageLimits.MIN_ZOOM_PERCENT..CardFaceImageLimits.MAX_ZOOM_PERCENT

/** Validates the source byte count before any decode attempt. */
fun validateCardFaceSourceByteCount(byteCount: Int): CardFaceImageRejectReason? =
    when {
        byteCount <= 0 -> CardFaceImageRejectReason.UNREADABLE
        byteCount > CardFaceImageLimits.MAX_SOURCE_BYTES -> CardFaceImageRejectReason.TOO_LARGE
        else -> null
    }

/** Validates source pixel dimensions before decoding to avoid decompression bombs. */
fun validateCardFaceSourceDimensions(
    widthPx: Int,
    heightPx: Int,
): CardFaceImageRejectReason? {
    if (widthPx <= 0 || heightPx <= 0) return CardFaceImageRejectReason.UNSUPPORTED_FORMAT
    if (widthPx > CardFaceImageLimits.MAX_SOURCE_DIMENSION_PX ||
        heightPx > CardFaceImageLimits.MAX_SOURCE_DIMENSION_PX
    ) {
        return CardFaceImageRejectReason.TOO_LARGE
    }
    if (widthPx.toLong() * heightPx.toLong() > CardFaceImageLimits.MAX_SOURCE_PIXELS) {
        return CardFaceImageRejectReason.TOO_LARGE
    }
    return null
}

/** Bounded downscale dimensions that preserve the source aspect ratio. */
fun downsampleCardFaceSourceSize(
    widthPx: Int,
    heightPx: Int,
    maxDimensionPx: Int = CardFaceImageLimits.MAX_DECODE_DIMENSION_PX,
): CardFaceImageSize {
    if (widthPx <= 0 || heightPx <= 0) return CardFaceImageSize(1, 1)
    val maxSide = maxOf(widthPx, heightPx)
    val targetMax = maxDimensionPx.coerceAtLeast(1)
    if (maxSide <= targetMax) return CardFaceImageSize(widthPx, heightPx)
    val shortSide = minOf(widthPx, heightPx)
    val scaledShort = maxOf(1, (shortSide.toLong() * targetMax / maxSide).toInt())
    return if (widthPx >= heightPx) {
        CardFaceImageSize(targetMax, scaledShort)
    } else {
        CardFaceImageSize(scaledShort, targetMax)
    }
}

/** Maps all eight EXIF orientation values to a bounded transform; unknown values stay identity. */
fun exifTransformForOrientation(orientation: Int): ExifTransform =
    when (orientation) {
        2 -> ExifTransform(0, true)
        3 -> ExifTransform(180, false)
        4 -> ExifTransform(180, true)
        5 -> ExifTransform(90, true)
        6 -> ExifTransform(90, false)
        7 -> ExifTransform(270, true)
        8 -> ExifTransform(270, false)
        else -> ExifTransform(0, false)
    }

/**
 * Centre/anchor crop to the card aspect ratio with zoom applied, clamped strictly inside the
 * source rectangle. Returns null for non-positive source dimensions.
 */
fun cardFaceCropRect(
    sourceWidth: Int,
    sourceHeight: Int,
    crop: CardFaceImageCrop = CardFaceImageCrop(),
    aspectWidth: Int = CardFaceImageLimits.CROP_ASPECT_WIDTH,
    aspectHeight: Int = CardFaceImageLimits.CROP_ASPECT_HEIGHT,
): CardFaceCropRect? {
    if (sourceWidth <= 0 || sourceHeight <= 0) return null
    val aw = aspectWidth.coerceAtLeast(1)
    val ah = aspectHeight.coerceAtLeast(1)
    val baseWidth: Int
    val baseHeight: Int
    if (sourceWidth.toLong() * ah >= sourceHeight.toLong() * aw) {
        baseHeight = sourceHeight
        baseWidth = maxOf(1, (sourceHeight.toLong() * aw / ah).toInt()).coerceAtMost(sourceWidth)
    } else {
        baseWidth = sourceWidth
        baseHeight = maxOf(1, (sourceWidth.toLong() * ah / aw).toInt()).coerceAtMost(sourceHeight)
    }
    val zoom = crop.normalized().zoomPercent
    var cropWidth = maxOf(1, (baseWidth.toLong() * 100L / zoom).toInt()).coerceAtMost(sourceWidth)
    var cropHeight = maxOf(1, (cropWidth.toLong() * ah / aw).toInt()).coerceAtMost(sourceHeight)
    if (cropHeight >= sourceHeight) {
        cropHeight = sourceHeight
        cropWidth = maxOf(1, (cropHeight.toLong() * aw / ah).toInt()).coerceAtMost(sourceWidth)
    }
    cropWidth = cropWidth.coerceAtMost(sourceWidth)
    cropHeight = cropHeight.coerceAtMost(sourceHeight)
    val left =
        when (crop.anchor) {
            CardFaceImageCropAnchor.LEFT -> 0
            CardFaceImageCropAnchor.RIGHT -> sourceWidth - cropWidth
            CardFaceImageCropAnchor.CENTER,
            CardFaceImageCropAnchor.TOP,
            CardFaceImageCropAnchor.BOTTOM,
            -> (sourceWidth - cropWidth) / 2
        }.coerceIn(0, sourceWidth - cropWidth)
    val top =
        when (crop.anchor) {
            CardFaceImageCropAnchor.TOP -> 0
            CardFaceImageCropAnchor.BOTTOM -> sourceHeight - cropHeight
            CardFaceImageCropAnchor.CENTER,
            CardFaceImageCropAnchor.LEFT,
            CardFaceImageCropAnchor.RIGHT,
            -> (sourceHeight - cropHeight) / 2
        }.coerceIn(0, sourceHeight - cropHeight)
    return CardFaceCropRect(left = left, top = top, width = cropWidth, height = cropHeight)
}

enum class CardFaceImageRejectReason(
    val message: String,
) {
    UNREADABLE("无法读取这张图片"),
    TOO_LARGE("图片过大，请换一张更小的图片"),
    UNSUPPORTED_FORMAT("不支持这种图片格式"),
    SAVE_FAILED("无法保存图片，请重试"),
    UNAVAILABLE("当前环境暂不支持选择图片"),
}

sealed interface CardFaceImageImportResult {
    data class Imported(
        val assetId: String,
        val widthPx: Int,
        val heightPx: Int,
        val byteCount: Int,
    ) : CardFaceImageImportResult

    data object Cancelled : CardFaceImageImportResult

    data class Rejected(
        val reason: CardFaceImageRejectReason,
    ) : CardFaceImageImportResult

    data object Unavailable : CardFaceImageImportResult
}

/**
 * Platform port for picking a photo, enforcing bounds + EXIF normalisation + cropping, and storing
 * only app-private opaque assets. Implementations never expose filesystem paths or raw bytes to the
 * preference layer.
 */
interface AccountCardImageStore {
    val available: Boolean

    suspend fun pickAndImport(crop: CardFaceImageCrop = CardFaceImageCrop()): CardFaceImageImportResult

    /** Re-crops an already imported source (the private staging copy) into a new private asset. */
    suspend fun recrop(
        assetId: String,
        crop: CardFaceImageCrop,
    ): CardFaceImageImportResult = CardFaceImageImportResult.Unavailable

    /**
     * Cheap readability / bounds / header check. Inspection only: never call from composition or
     * the UI thread while rendering; [verifyCandidate] and [loadImage] own the async image path.
     */
    fun isReadable(assetId: String): Boolean

    /**
     * Bounded, uncached full decode of a persisted candidate asset on an I/O dispatcher. Returns
     * true only when decoding succeeds and the decoded dimensions match the non-zero output
     * dimensions; a valid header alone is not enough for a preference cutover.
     */
    suspend fun verifyCandidate(assetId: String): Boolean = isReadable(assetId)

    suspend fun loadImage(assetId: String): ImageBitmap?

    /** Normalized crop metadata persisted alongside the private asset, when available. */
    fun cropMetadata(assetId: String): CardFaceImageCrop? = null

    /** Last decoded bitmap if still cached; lets Compose avoid flashing the fallback on recomposition. */
    fun cachedImage(assetId: String): ImageBitmap? = null

    /** Reclaims an app-private asset (called only after a new face commit succeeded). */
    fun delete(assetId: String) {}
}

/** Headless / un-wired fallback: picking is unavailable and stored images resolve to presets. */
object UnavailableAccountCardImageStore : AccountCardImageStore {
    override val available: Boolean = false

    override suspend fun pickAndImport(crop: CardFaceImageCrop): CardFaceImageImportResult = CardFaceImageImportResult.Unavailable

    override suspend fun recrop(
        assetId: String,
        crop: CardFaceImageCrop,
    ): CardFaceImageImportResult = CardFaceImageImportResult.Unavailable

    override fun isReadable(assetId: String): Boolean = false

    override suspend fun verifyCandidate(assetId: String): Boolean = false

    override suspend fun loadImage(assetId: String): ImageBitmap? = null
}

val LocalAccountCardImageStore = staticCompositionLocalOf<AccountCardImageStore> { UnavailableAccountCardImageStore }
