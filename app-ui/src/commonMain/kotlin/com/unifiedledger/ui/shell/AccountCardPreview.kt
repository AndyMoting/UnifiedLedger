package com.unifiedledger.ui.shell

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.ui.LocalFeedbackPolicy
import com.unifiedledger.ui.theme.DarkLedgerTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Decoded private bitmap paired with the asset token it was decoded from. */
internal data class CardFaceDecodedImage(
    val assetId: String,
    val image: ImageBitmap,
)

/** Rejects any decoded bitmap whose asset token does not match the face being rendered. */
internal fun cardFaceImageForAsset(
    faceAssetId: String?,
    decoded: CardFaceDecodedImage?,
): ImageBitmap? {
    if (faceAssetId == null || decoded == null) return null
    return if (decoded.assetId == faceAssetId) decoded.image else null
}

internal fun cardFaceImageForFace(
    face: AccountCardFace,
    decoded: CardFaceDecodedImage?,
): ImageBitmap? = cardFaceImageForAsset(face.imageAssetId, decoded)

/**
 * ONE cached async decode per (store, assetId): concurrent and repeated requests share a single
 * in-flight decode, and the store's decoded cache is consulted first. Decoded bitmaps live in a
 * synchronized bounded LRU so the process-wide cache cannot grow without limit. Never calls
 * synchronous isReadable() from composition.
 */
internal class CardFaceImageLoader(
    maxEntries: Int = 8,
) {
    private val lock = CardFaceImageCacheLock()
    private val capacity = maxEntries.coerceAtLeast(1)
    private val cache = LinkedHashMap<Pair<AccountCardImageStore, String>, ImageBitmap>()
    private val inFlight = mutableMapOf<Pair<AccountCardImageStore, String>, CompletableDeferred<ImageBitmap?>>()

    /** Bumped under [lock] by every invalidation so stale in-flight decodes never enter [cache]. */
    private var cacheGeneration: Long = 0L

    suspend fun load(
        store: AccountCardImageStore,
        assetId: String,
    ): ImageBitmap? {
        if (!isValidCardFaceAssetId(assetId)) return null
        val key = store to assetId
        // Capture the generation before consulting the store: a concurrent invalidation + deletion
        // between the lookup and the LRU insert must not let the stale bitmap be re-cached.
        val gen = lock.withLock { cacheGeneration }
        store.cachedImage(assetId)?.let { cached ->
            lock.withLock {
                if (cacheGeneration == gen) putCachedLocked(key, cached)
            }
            return cached
        }
        lock.withLock { getCachedLocked(key) }?.let { hit -> return hit }
        var owner = false
        var target: CompletableDeferred<ImageBitmap?>? = null
        var decodeGeneration = 0L
        lock.withLock {
            val cachedInsideLock = getCachedLocked(key)
            val existing = inFlight[key]
            if (cachedInsideLock != null) {
                target = CompletableDeferred<ImageBitmap?>().also { completed -> completed.complete(cachedInsideLock) }
            } else if (existing != null) {
                target = existing
            } else {
                val created = CompletableDeferred<ImageBitmap?>()
                inFlight[key] = created
                target = created
                owner = true
                decodeGeneration = cacheGeneration
            }
        }
        val waiting = target ?: return null
        if (!owner) return waiting.await()
        var result: ImageBitmap? = null
        try {
            result = store.loadImage(assetId)
            return result
        } finally {
            withContext(NonCancellable) {
                lock.withLock {
                    if (result != null && cacheGeneration == decodeGeneration) {
                        putCachedLocked(key, result)
                    }
                    if (inFlight[key] === waiting) {
                        inFlight.remove(key)
                    }
                }
                waiting.complete(result)
            }
        }
    }

    /** Drops the decoded bitmap for an asset that was deleted or replaced. */
    fun invalidate(
        store: AccountCardImageStore,
        assetId: String,
    ) {
        val key = store to assetId
        lock.withLock {
            cacheGeneration += 1L
            cache.remove(key)
            inFlight.remove(key)
        }
    }

    private fun getCachedLocked(key: Pair<AccountCardImageStore, String>): ImageBitmap? {
        val hit = cache.remove(key) ?: return null
        cache[key] = hit
        return hit
    }

    private fun putCachedLocked(
        key: Pair<AccountCardImageStore, String>,
        bitmap: ImageBitmap,
    ) {
        cache.remove(key)
        cache[key] = bitmap
        while (cache.size > capacity) {
            val eldest = cache.keys.firstOrNull() ?: break
            cache.remove(eldest)
        }
    }
}

internal val SharedCardFaceImageLoader = CardFaceImageLoader()

/** Loads the private asset once per (store, assetId); key changes clear the previous bitmap. */
@Composable
internal fun rememberCardFaceImage(
    face: AccountCardFace,
    store: AccountCardImageStore = LocalAccountCardImageStore.current,
): ImageBitmap? {
    val assetId = face.imageAssetId?.takeIf(::isValidCardFaceAssetId) ?: return null
    val decoded =
        remember(store, assetId) {
            mutableStateOf(
                store.cachedImage(assetId)?.let { cached -> CardFaceDecodedImage(assetId, cached) },
            )
        }
    LaunchedEffect(store, assetId) {
        val loaded = SharedCardFaceImageLoader.load(store, assetId)
        decoded.value = loaded?.let { bitmap -> CardFaceDecodedImage(assetId, bitmap) }
    }
    return cardFaceImageForFace(face, decoded.value)
}

/** Source crop for a cover-fitted card photo; null for non-positive dimensions. */
internal fun cardFaceImageCoverRect(
    imageWidth: Int,
    imageHeight: Int,
    cardWidth: Int,
    cardHeight: Int,
): CardFaceCropRect? {
    if (imageWidth <= 0 || imageHeight <= 0 || cardWidth <= 0 || cardHeight <= 0) return null
    val imageWide = imageWidth.toLong() * cardHeight >= imageHeight.toLong() * cardWidth
    return if (imageWide) {
        val srcWidth = maxOf(1, (imageHeight.toLong() * cardWidth / cardHeight).toInt()).coerceAtMost(imageWidth)
        CardFaceCropRect(
            left = (imageWidth - srcWidth) / 2,
            top = 0,
            width = srcWidth,
            height = imageHeight,
        )
    } else {
        val srcHeight = maxOf(1, (imageWidth.toLong() * cardHeight / cardWidth).toInt()).coerceAtMost(imageHeight)
        CardFaceCropRect(
            left = 0,
            top = (imageHeight - srcHeight) / 2,
            width = imageWidth,
            height = srcHeight,
        )
    }
}

private fun DrawScope.drawCardFaceImageCover(image: ImageBitmap) {
    val cardWidth = size.width.roundToInt().coerceAtLeast(1)
    val cardHeight = size.height.roundToInt().coerceAtLeast(1)
    val source = cardFaceImageCoverRect(image.width, image.height, cardWidth, cardHeight) ?: return
    drawImage(
        image = image,
        srcOffset = IntOffset(source.left, source.top),
        srcSize = IntSize(source.width, source.height),
        dstOffset = IntOffset.Zero,
        dstSize = IntSize(cardWidth, cardHeight),
        filterQuality = FilterQuality.Medium,
    )
}

/**
 * Shared card-face painter used by the wallet primary card, inactive headers, the create-account
 * preview and the editor preview. Every layer (gradient, pattern, photo, material textures, moving
 * specular, scrim and rim) is clipped strictly inside the rounded rectangle; caller content always
 * renders on top in a sibling composable.
 */
@Composable
internal fun AccountCardBackdrop(
    face: AccountCardFace,
    image: ImageBitmap?,
    tilt: () -> CardTilt,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = DarkLedgerTheme.style.cardCornerRadius,
    materialCache: CardMaterialPlanCache = SharedCardMaterialPlanCache,
) {
    val imageActive = image != null && face.imageAssetId != null
    val scrim =
        remember(face, imageActive) {
            if (imageActive) {
                Color.Black.copy(alpha = CARD_IMAGE_SCRIM_ALPHA)
            } else {
                walletCardScrim(face)
            }
        }
    Canvas(modifier = modifier) {
        val roundedPath = cardRoundedRectPath(size, cornerRadius.toPx())
        clipPath(roundedPath) {
            drawRect(
                brush =
                    Brush.linearGradient(
                        colors = listOf(Color(face.primaryArgb), Color(face.secondaryArgb)),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                    ),
            )
            drawAccountCardTexture(face.texture, chooseCardInk(face))
            if (image != null && imageActive) {
                drawCardFaceImageCover(image)
                drawRect(Color.Black.copy(alpha = CARD_IMAGE_SCRIM_ALPHA))
            }
            drawCardMaterialStatic(face, materialCache)
            drawCardSpecularHighlight(face, tilt().bounded())
            drawRect(scrim)
            drawAccountCardRimHighlight(cornerRadius = cornerRadius)
        }
    }
}

/** Shared live preview for account creation and the card-face editor (amount masking respected). */
@Composable
internal fun AccountCardLivePreview(
    face: AccountCardFace,
    name: String,
    kindLabel: String,
    minorUnits: Long,
    currencyPrecision: Int,
    currencyCode: String,
    masked: Boolean,
    modifier: Modifier = Modifier,
    objectKey: String = "card-face-preview",
    imageStore: AccountCardImageStore = LocalAccountCardImageStore.current,
    reducedMotion: Boolean = LocalFeedbackPolicy.current.reducedMotionActive,
    height: Dp = 150.dp,
) {
    val shape = RoundedCornerShape(DarkLedgerTheme.style.cardCornerRadius)
    val image = rememberCardFaceImage(face, imageStore)
    val imageActive = image != null && face.imageAssetId != null
    val ink = cardFaceInk(face, imageActive)
    val badgeInk = chooseCardBadgeInk(face)
    val glyph = accountCardBadgeGlyph(face, name)
    val pointerTilt = remember { mutableStateOf(CardTilt.Neutral) }
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(height)
                .clip(shape)
                .background(Color(face.primaryArgb))
                .cardFacePointerTilt(enabled = !reducedMotion) { next -> pointerTilt.value = next },
    ) {
        AccountCardBackdrop(
            face = face,
            image = image,
            tilt = { if (reducedMotion) CardTilt.Neutral else pointerTilt.value.bounded() },
            modifier = Modifier.matchParentSize(),
        )
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AccountCardBadge(
                    monogram = glyph,
                    ink = badgeInk,
                    size = 32.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = name,
                        color = ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = kindLabel,
                        color = ink,
                        style = DarkLedgerTheme.textStyles.bodySmall,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = "余额",
                color = ink,
                style = DarkLedgerTheme.textStyles.bodySmall,
            )
            QuietAmountText(
                minorUnits = minorUnits,
                precision = currencyPrecision,
                currencyCode = currencyCode,
                masked = masked,
                objectKey = objectKey,
                integerFontSize = 24.sp,
                decimalFontSize = 16.sp,
                color = ink,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
