package com.unifiedledger.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.unifiedledger.ui.shell.AccountCardImageStore
import com.unifiedledger.ui.shell.CardFaceImageCrop
import com.unifiedledger.ui.shell.CardFaceImageCropAnchor
import com.unifiedledger.ui.shell.CardFaceImageImportResult
import com.unifiedledger.ui.shell.CardFaceImageLimits
import com.unifiedledger.ui.shell.CardFaceImageRejectReason
import com.unifiedledger.ui.shell.ExifTransform
import com.unifiedledger.ui.shell.cardFaceCropRect
import com.unifiedledger.ui.shell.downsampleCardFaceSourceSize
import com.unifiedledger.ui.shell.exifTransformForOrientation
import com.unifiedledger.ui.shell.isValidCardFaceAssetId
import com.unifiedledger.ui.shell.isValidCardFaceImageCrop
import com.unifiedledger.ui.shell.validateCardFaceSourceByteCount
import com.unifiedledger.ui.shell.validateCardFaceSourceDimensions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicReference

/**
 * Android app-private card-face image pipeline.
 *
 * Picking goes through the ActivityResult photo picker registered by MainActivity; selected bytes are
 * bounded before decode, EXIF-normalised, cropped via the shared crop rules and written only under
 * `noBackupFilesDir/card_faces/` with an opaque asset id. `noBackupFilesDir` is excluded from
 * Android cloud backup and device-to-device transfer, so neither the cropped faces nor the
 * uncropped recrop sources can ever leak off the device. Preferences never see a Uri, path or raw
 * payload.
 */
internal class AndroidCardFaceImageStore(
    context: Context,
) : AccountCardImageStore {
    private val appContext = context.applicationContext
    private val rootDir = File(appContext.noBackupFilesDir, "card_faces")
    private val sourceDir = File(rootDir, "source")
    private val random = SecureRandom()

    init {
        cleanupStaleStagingFiles()
    }

    @Volatile
    private var launchPicker: (() -> Unit)? = null

    @Volatile
    private var pendingPick: CompletableDeferred<Uri?>? = null

    private val cacheLock = Any()
    private var cacheGeneration: Long = 0L
    private val imageCache =
        object : LinkedHashMap<String, ImageBitmap>(4, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean = size > 4
        }

    override val available: Boolean get() = launchPicker != null

    fun attachPickerLauncher(launch: () -> Unit) {
        launchPicker = launch
    }

    fun detachPickerLauncher() {
        launchPicker = null
        val pending = pendingPick
        pendingPick = null
        pending?.complete(null)
    }

    fun deliverPickerResult(uri: Uri?) {
        val pending = pendingPick
        pendingPick = null
        pending?.complete(uri)
    }

    override suspend fun pickAndImport(crop: CardFaceImageCrop): CardFaceImageImportResult {
        val launcher = launchPicker ?: return CardFaceImageImportResult.Unavailable
        val normalizedCrop = crop.normalized()
        val previous = pendingPick
        pendingPick = null
        previous?.complete(null)
        val deferred = CompletableDeferred<Uri?>()
        pendingPick = deferred
        val launched = runCatching { launcher() }.isSuccess
        if (!launched) {
            if (pendingPick === deferred) pendingPick = null
            return CardFaceImageImportResult.Unavailable
        }
        val uri = deferred.await() ?: return CardFaceImageImportResult.Cancelled
        return runOwnedImport { onAssetCreated -> importUri(uri, normalizedCrop, onAssetCreated) }
    }

    internal suspend fun importBytes(
        bytes: ByteArray,
        crop: CardFaceImageCrop = CardFaceImageCrop(),
    ): CardFaceImageImportResult = runOwnedImport { onAssetCreated -> importBytesBlocking(bytes, crop, onAssetCreated) }

    /**
     * Keeps ownership of staged `.img`/`.src`/`.crop` files until the Imported result is actually
     * handed back. Cancellation or failure after a write reclaims the orphan under NonCancellable.
     */
    private suspend fun runOwnedImport(
        block: (onAssetCreated: (String) -> Unit) -> CardFaceImageImportResult,
    ): CardFaceImageImportResult {
        val createdAssetId = AtomicReference<String?>(null)
        return try {
            val result =
                withContext(Dispatchers.IO) {
                    block { assetId -> createdAssetId.set(assetId) }
                }
            createdAssetId.set(null)
            result
        } catch (failure: Throwable) {
            val orphan = createdAssetId.get()
            if (orphan != null) {
                withContext(NonCancellable) { delete(orphan) }
            }
            throw failure
        }
    }

    private fun importUri(
        uri: Uri,
        crop: CardFaceImageCrop,
        onAssetCreated: (String) -> Unit,
    ): CardFaceImageImportResult {
        val bytes =
            runCatching {
                appContext.contentResolver.openInputStream(uri)?.use { stream ->
                    val buffer = ByteArrayOutputStream()
                    val chunk = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val read = stream.read(chunk)
                        if (read <= 0) break
                        total += read
                        if (total > CardFaceImageLimits.MAX_SOURCE_BYTES) {
                            return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.TOO_LARGE)
                        }
                        buffer.write(chunk, 0, read)
                    }
                    buffer.toByteArray()
                }
            }.getOrNull()
        if (bytes == null || bytes.isEmpty()) {
            return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNREADABLE)
        }
        return importBytesBlocking(bytes, crop, onAssetCreated)
    }

    private fun importBytesBlocking(
        bytes: ByteArray,
        crop: CardFaceImageCrop,
        onAssetCreated: (String) -> Unit,
    ): CardFaceImageImportResult {
        validateCardFaceSourceByteCount(bytes.size)?.let { reason ->
            return CardFaceImageImportResult.Rejected(reason)
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds) }
        validateCardFaceSourceDimensions(bounds.outWidth, bounds.outHeight)?.let { reason ->
            return CardFaceImageImportResult.Rejected(reason)
        }
        val orientation =
            runCatching {
                ExifInterface(ByteArrayInputStream(bytes))
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val transform = exifTransformForOrientation(orientation)
        val decoded = decodeBounded(bytes, bounds.outWidth, bounds.outHeight) ?: return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNSUPPORTED_FORMAT)
        val upright = applyExifTransform(decoded, transform)
        val stagedSource = scaledSourceBytes(upright) ?: return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.SAVE_FAILED)
        val result = saveCroppedAsset(upright, crop, stagedSource, onAssetCreated)
        if (upright !== decoded) upright.recycle()
        decoded.recycle()
        return result
    }

    override suspend fun recrop(
        assetId: String,
        crop: CardFaceImageCrop,
    ): CardFaceImageImportResult {
        if (!isValidCardFaceAssetId(assetId)) return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNREADABLE)
        return runOwnedImport { onAssetCreated ->
            val sourceFile = sourceFile(assetId)
            if (!sourceFile.isFile || sourceFile.length() <= 0L || sourceFile.length() > CardFaceImageLimits.SOURCE_STAGING_MAX_BYTES) {
                return@runOwnedImport CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNREADABLE)
            }
            val bytes = runCatching { sourceFile.readBytes() }.getOrNull() ?: return@runOwnedImport CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNREADABLE)
            validateCardFaceSourceByteCount(bytes.size)?.let { reason -> return@runOwnedImport CardFaceImageImportResult.Rejected(reason) }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds) }
            validateCardFaceSourceDimensions(bounds.outWidth, bounds.outHeight)?.let { reason ->
                return@runOwnedImport CardFaceImageImportResult.Rejected(reason)
            }
            val decoded = decodeBounded(bytes, bounds.outWidth, bounds.outHeight) ?: return@runOwnedImport CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNSUPPORTED_FORMAT)
            val result = saveCroppedAsset(decoded, crop, bytes, onAssetCreated)
            decoded.recycle()
            result
        }
    }

    private fun saveCroppedAsset(
        upright: Bitmap,
        crop: CardFaceImageCrop,
        sourceBytes: ByteArray,
        onAssetCreated: (String) -> Unit,
    ): CardFaceImageImportResult {
        val normalizedCrop = crop.normalized()
        val cropRect = cardFaceCropRect(upright.width, upright.height, normalizedCrop) ?: return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNSUPPORTED_FORMAT)
        val cropped = Bitmap.createBitmap(upright, cropRect.left, cropRect.top, cropRect.width, cropRect.height)
        val output = Bitmap.createScaledBitmap(cropped, CardFaceImageLimits.OUTPUT_WIDTH_PX, CardFaceImageLimits.OUTPUT_HEIGHT_PX, true)
        val outputBytes = encodeBoundedJpeg(output, CardFaceImageLimits.MAX_OUTPUT_BYTES, 86)
        if (cropped !== upright) cropped.recycle()
        if (output !== cropped) output.recycle()
        if (outputBytes == null) return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.SAVE_FAILED)
        val assetId = newAssetId()
        if (!writeAsset(assetId, outputBytes, sourceBytes, normalizedCrop)) return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.SAVE_FAILED)
        onAssetCreated(assetId)
        if (!isReadable(assetId)) {
            delete(assetId)
            return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.SAVE_FAILED)
        }
        return CardFaceImageImportResult.Imported(
            assetId = assetId,
            widthPx = CardFaceImageLimits.OUTPUT_WIDTH_PX,
            heightPx = CardFaceImageLimits.OUTPUT_HEIGHT_PX,
            byteCount = outputBytes.size,
        )
    }

    private fun decodeBounded(
        bytes: ByteArray,
        sourceWidth: Int,
        sourceHeight: Int,
    ): Bitmap? {
        val target = downsampleCardFaceSourceSize(sourceWidth, sourceHeight)
        val maxTarget = maxOf(target.widthPx, target.heightPx).coerceAtLeast(1)
        val maxSide = maxOf(sourceWidth, sourceHeight).coerceAtLeast(1)
        var sample = 1
        while (maxSide / sample > maxTarget) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) }.getOrNull()
    }

    private fun applyExifTransform(
        source: Bitmap,
        transform: ExifTransform,
    ): Bitmap {
        if (transform.rotationDegreesClockwise == 0 && !transform.mirrorHorizontal) return source
        val matrix = Matrix()
        if (transform.rotationDegreesClockwise != 0) {
            matrix.postRotate(transform.rotationDegreesClockwise.toFloat())
        }
        if (transform.mirrorHorizontal) {
            matrix.postScale(-1f, 1f)
        }
        return runCatching { Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true) }.getOrDefault(source)
    }

    private fun scaledSourceBytes(upright: Bitmap): ByteArray? {
        val maxSide = maxOf(upright.width, upright.height)
        val scaled =
            if (maxSide <= CardFaceImageLimits.SOURCE_STAGING_MAX_DIMENSION_PX) {
                upright
            } else {
                val ratio = CardFaceImageLimits.SOURCE_STAGING_MAX_DIMENSION_PX.toDouble() / maxSide.toDouble()
                val width = (upright.width * ratio).toInt().coerceAtLeast(1)
                val height = (upright.height * ratio).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(upright, width, height, true)
            }
        val bytes = encodeBoundedJpeg(scaled, CardFaceImageLimits.SOURCE_STAGING_MAX_BYTES, 82)
        if (scaled !== upright) scaled.recycle()
        return bytes
    }

    private fun encodeBoundedJpeg(
        bitmap: Bitmap,
        maxBytes: Int,
        startQuality: Int,
    ): ByteArray? {
        for (quality in intArrayOf(startQuality, 76, 64, 52)) {
            val out = ByteArrayOutputStream()
            val compressed = runCatching { bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out) }.getOrDefault(false)
            if (!compressed) continue
            val bytes = out.toByteArray()
            if (bytes.isNotEmpty() && bytes.size <= maxBytes) return bytes
        }
        return null
    }

    private fun cropFile(assetId: String): File = File(rootDir, "$assetId.crop")

    private fun cleanupStaleStagingFiles() {
        for (directory in listOf(rootDir, sourceDir)) {
            runCatching {
                val files = directory.listFiles() ?: return@runCatching
                files
                    .filter { file -> file.isFile && file.name.endsWith(".tmp") }
                    .forEach { file -> runCatching { file.delete() } }
            }
        }
    }

    private fun writeAsset(
        assetId: String,
        outputBytes: ByteArray,
        sourceBytes: ByteArray,
        crop: CardFaceImageCrop,
    ): Boolean {
        val cropBytes = "${crop.anchor.name}|${crop.zoomPercent}".toByteArray(Charsets.UTF_8)
        return try {
            if (!rootDir.isDirectory && !rootDir.mkdirs()) return false
            if (!sourceDir.isDirectory && !sourceDir.mkdirs()) return false
            if (!writeAtomically(outputFile(assetId), outputBytes)) {
                cleanupAssetFiles(assetId)
                return false
            }
            if (!writeAtomically(sourceFile(assetId), sourceBytes) || !writeAtomically(cropFile(assetId), cropBytes)) {
                cleanupAssetFiles(assetId)
                return false
            }
            true
        } catch (failure: Exception) {
            cleanupAssetFiles(assetId)
            false
        }
    }

    private fun cleanupAssetFiles(assetId: String) {
        for (file in listOf(outputFile(assetId), sourceFile(assetId), cropFile(assetId))) {
            runCatching { file.delete() }
            runCatching { File(file.parentFile, file.name + ".tmp").delete() }
        }
    }

    private fun writeAtomically(
        target: File,
        bytes: ByteArray,
    ): Boolean {
        val temp = File(target.parentFile, target.name + ".tmp")
        return try {
            temp.writeBytes(bytes)
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) {
                return false
            }
            target.isFile && target.length() == bytes.size.toLong()
        } catch (failure: Exception) {
            false
        } finally {
            runCatching { if (temp.exists()) temp.delete() }
        }
    }

    private fun outputFile(assetId: String): File = File(rootDir, "$assetId.img")

    private fun sourceFile(assetId: String): File = File(sourceDir, "$assetId.src")

    private fun newAssetId(): String {
        val bytes = ByteArray(12)
        random.nextBytes(bytes)
        val hex = "0123456789abcdef"
        val builder = StringBuilder("cf_")
        for (byte in bytes) {
            val value = byte.toInt() and 0xFF
            builder.append(hex[value ushr 4]).append(hex[value and 0x0F])
        }
        return builder.toString()
    }

    override fun isReadable(assetId: String): Boolean {
        if (!isValidCardFaceAssetId(assetId)) return false
        val file = outputFile(assetId)
        if (!file.isFile) return false
        val length = file.length()
        if (length <= 0L || length > CardFaceImageLimits.MAX_OUTPUT_BYTES.toLong()) return false
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return false
        if (bytes.size > CardFaceImageLimits.MAX_OUTPUT_BYTES) return false
        return isValidCompleteCardFaceOutput(bytes)
    }

    override suspend fun verifyCandidate(assetId: String): Boolean {
        if (!isValidCardFaceAssetId(assetId)) return false
        return withContext(Dispatchers.IO) { verifyCandidateBlocking(assetId) }
    }

    private fun verifyCandidateBlocking(assetId: String): Boolean {
        val file = outputFile(assetId)
        if (!file.isFile) return false
        val length = file.length()
        if (length <= 0L || length > CardFaceImageLimits.MAX_OUTPUT_BYTES) return false
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return false
        if (bytes.size > CardFaceImageLimits.MAX_OUTPUT_BYTES) return false
        val bitmap = decodeCandidateBitmap(bytes) ?: return false
        bitmap.recycle()
        return true
    }

    /**
     * Bounded, uncached FULL decode; header bounds alone never qualify a candidate asset. The JPEG
     * stream must be structurally complete and carry the exact output dimensions before any pixel
     * decode, then the API 28+ ImageDecoder path rejects partial images instead of completing them.
     */
    private fun decodeCandidateBitmap(bytes: ByteArray): Bitmap? {
        if (bytes.isEmpty() || bytes.size > CardFaceImageLimits.MAX_OUTPUT_BYTES) return null
        val metadata = parseCompleteCardFaceJpeg(bytes) ?: return null
        if (metadata.widthPx != CardFaceImageLimits.OUTPUT_WIDTH_PX || metadata.heightPx != CardFaceImageLimits.OUTPUT_HEIGHT_PX) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds) }
        if (bounds.outWidth != CardFaceImageLimits.OUTPUT_WIDTH_PX || bounds.outHeight != CardFaceImageLimits.OUTPUT_HEIGHT_PX) return null
        val bitmap =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                decodeCompleteOutputWithImageDecoder(bytes)
            } else {
                runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
            }
        if (bitmap == null) return null
        val valid = bitmap.width == CardFaceImageLimits.OUTPUT_WIDTH_PX && bitmap.height == CardFaceImageLimits.OUTPUT_HEIGHT_PX
        if (!valid) {
            bitmap.recycle()
            return null
        }
        return bitmap
    }

    /** API 28+ strict decode: header dimensions are re-checked and any partial image throws. */
    private fun decodeCompleteOutputWithImageDecoder(bytes: ByteArray): Bitmap? {
        val decoded =
            runCatching {
                val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    if (info.size.width != CardFaceImageLimits.OUTPUT_WIDTH_PX || info.size.height != CardFaceImageLimits.OUTPUT_HEIGHT_PX) {
                        throw IllegalStateException("Unexpected card face output dimensions")
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    decoder.setOnPartialImageListener { false }
                }
            }.getOrNull() ?: return null
        val valid = decoded.width == CardFaceImageLimits.OUTPUT_WIDTH_PX && decoded.height == CardFaceImageLimits.OUTPUT_HEIGHT_PX
        if (!valid) {
            decoded.recycle()
            return null
        }
        return decoded
    }

    override fun cropMetadata(assetId: String): CardFaceImageCrop? {
        if (!isValidCardFaceAssetId(assetId)) return null
        val file = cropFile(assetId)
        if (!file.isFile || file.length() <= 0L || file.length() > 64L) return null
        val parts = runCatching { file.readText().trim().split('|') }.getOrNull() ?: return null
        if (parts.size != 2) return null
        val anchor = CardFaceImageCropAnchor.entries.firstOrNull { it.name == parts[0] } ?: return null
        val zoom = parts[1].toIntOrNull() ?: return null
        val crop = CardFaceImageCrop(anchor = anchor, zoomPercent = zoom)
        return if (isValidCardFaceImageCrop(crop)) crop.normalized() else null
    }

    override suspend fun loadImage(assetId: String): ImageBitmap? {
        if (!isValidCardFaceAssetId(assetId)) return null
        cachedImage(assetId)?.let { cached -> return cached }
        return withContext(Dispatchers.IO) {
            val (cached, generation) =
                synchronized(cacheLock) {
                    imageCache[assetId] to cacheGeneration
                }
            if (cached != null) return@withContext cached
            val file = outputFile(assetId)
            if (!file.isFile) return@withContext null
            val length = file.length()
            if (length <= 0L || length > CardFaceImageLimits.MAX_OUTPUT_BYTES) return@withContext null
            val bytes = runCatching { file.readBytes() }.getOrNull() ?: return@withContext null
            if (bytes.size > CardFaceImageLimits.MAX_OUTPUT_BYTES) return@withContext null
            val bitmap = decodeCandidateBitmap(bytes) ?: return@withContext null
            val image = bitmap.asImageBitmap()
            synchronized(cacheLock) {
                if (cacheGeneration == generation && file.isFile) imageCache[assetId] = image
            }
            image
        }
    }

    override fun cachedImage(assetId: String): ImageBitmap? = synchronized(cacheLock) { imageCache[assetId] }

    override fun delete(assetId: String) {
        if (!isValidCardFaceAssetId(assetId)) return
        cleanupAssetFiles(assetId)
        synchronized(cacheLock) {
            cacheGeneration += 1L
            imageCache.remove(assetId)
        }
    }
}
