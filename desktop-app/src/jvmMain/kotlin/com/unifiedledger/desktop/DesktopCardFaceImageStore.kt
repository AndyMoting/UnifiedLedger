package com.unifiedledger.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.unifiedledger.ui.shell.AccountCardImageStore
import com.unifiedledger.ui.shell.CardFaceImageCrop
import com.unifiedledger.ui.shell.CardFaceImageCropAnchor
import com.unifiedledger.ui.shell.CardFaceImageImportResult
import com.unifiedledger.ui.shell.CardFaceImageLimits
import com.unifiedledger.ui.shell.CardFaceImageRejectReason
import com.unifiedledger.ui.shell.CardFaceImageSize
import com.unifiedledger.ui.shell.cardFaceCropRect
import com.unifiedledger.ui.shell.downsampleCardFaceSourceSize
import com.unifiedledger.ui.shell.exifTransformForOrientation
import com.unifiedledger.ui.shell.isValidCardFaceAssetId
import com.unifiedledger.ui.shell.isValidCardFaceImageCrop
import com.unifiedledger.ui.shell.validateCardFaceSourceByteCount
import com.unifiedledger.ui.shell.validateCardFaceSourceDimensions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.awt.Color
import java.awt.Graphics2D
import java.awt.GraphicsEnvironment
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicReference
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.filechooser.FileNameExtensionFilter

private fun defaultCardFaceImageRoot(): File = File(File(System.getProperty("user.home") ?: ".", ".unifiedledger"), "card_faces")

/**
 * Desktop app-private card-face image pipeline (AWT/Swing chooser + bounded ImageIO decode, EXIF
 * normalisation, crop, downscale and JPEG encode into the app-private directory). Headless runs keep
 * the port unavailable and the editor falls back to presets/gradients without failing.
 */
internal class DesktopCardFaceImageStore(
    private val rootDir: File = defaultCardFaceImageRoot(),
    private val headless: Boolean = GraphicsEnvironment.isHeadless(),
    private val fileChooser: (() -> File?)? = null,
    private val afterAssetWrite: (() -> Unit)? = null,
    private val beforeDecode: (() -> Unit)? = null,
) : AccountCardImageStore {
    private val sourceDir = File(rootDir, "source")
    private val random = SecureRandom()
    private val cacheLock = Any()
    private var cacheGeneration: Long = 0L
    private val imageCache =
        object : LinkedHashMap<String, ImageBitmap>(4, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean = size > 4
        }

    init {
        cleanupStaleStagingFiles()
    }

    override val available: Boolean get() = !headless

    override suspend fun pickAndImport(crop: CardFaceImageCrop): CardFaceImageImportResult {
        if (headless) return CardFaceImageImportResult.Unavailable
        val normalizedCrop = crop.normalized()
        val selected = withContext(Dispatchers.IO) { chooseFile() } ?: return CardFaceImageImportResult.Cancelled
        if (!selected.isFile) return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNREADABLE)
        val length = selected.length()
        if (length <= 0L) return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNREADABLE)
        if (length > CardFaceImageLimits.MAX_SOURCE_BYTES.toLong()) {
            return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.TOO_LARGE)
        }
        val bytes =
            withContext(Dispatchers.IO) { runCatching { selected.readBytes() }.getOrNull() }
                ?: return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNREADABLE)
        return runOwnedImport { onAssetCreated -> importBytesBlocking(bytes, normalizedCrop, onAssetCreated) }
    }

    internal suspend fun importBytes(
        bytes: ByteArray,
        crop: CardFaceImageCrop = CardFaceImageCrop(),
    ): CardFaceImageImportResult = runOwnedImport { onAssetCreated -> importBytesBlocking(bytes, crop, onAssetCreated) }

    /**
     * Keeps ownership of the staged `.img`/`.src`/`.crop` files until this call actually hands an
     * Imported result back to its caller. A cancelled or failed call reclaims its orphaned asset
     * under NonCancellable so a private photograph never leaks as an unreferenced file.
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

    private fun chooseFile(): File? {
        val injected = fileChooser
        if (injected != null) return runCatching { injected() }.getOrNull()
        var selected: File? = null
        val action =
            Runnable {
                val dialog = JFileChooser()
                dialog.dialogTitle = "选择卡面图片"
                dialog.fileSelectionMode = JFileChooser.FILES_ONLY
                dialog.fileFilter = FileNameExtensionFilter("图片", "jpg", "jpeg", "png", "bmp", "gif", "webp")
                if (dialog.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                    selected = dialog.selectedFile
                }
            }
        try {
            if (SwingUtilities.isEventDispatchThread()) action.run() else SwingUtilities.invokeAndWait(action)
        } catch (failure: Exception) {
            return null
        }
        return selected
    }

    private fun importBytesBlocking(
        bytes: ByteArray,
        crop: CardFaceImageCrop,
        onAssetCreated: (String) -> Unit,
    ): CardFaceImageImportResult {
        validateCardFaceSourceByteCount(bytes.size)?.let { reason ->
            return CardFaceImageImportResult.Rejected(reason)
        }
        val bounds = inspectImageBounds(bytes) ?: return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNSUPPORTED_FORMAT)
        validateCardFaceSourceDimensions(bounds.widthPx, bounds.heightPx)?.let { reason ->
            return CardFaceImageImportResult.Rejected(reason)
        }
        val upright = decodeBoundedUpright(bytes, bounds, applyExif = true) ?: return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNSUPPORTED_FORMAT)
        val staged =
            scaleToMaxDimension(upright, CardFaceImageLimits.SOURCE_STAGING_MAX_DIMENSION_PX)
        val sourceBytes =
            encodeBoundedJpeg(staged, CardFaceImageLimits.SOURCE_STAGING_MAX_BYTES, 0.82f)
                ?: return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.SAVE_FAILED)
        return saveCroppedAsset(upright, crop, sourceBytes, onAssetCreated)
    }

    override suspend fun recrop(
        assetId: String,
        crop: CardFaceImageCrop,
    ): CardFaceImageImportResult {
        if (!isValidCardFaceAssetId(assetId)) return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNREADABLE)
        return runOwnedImport { onAssetCreated ->
            val source = sourceFile(assetId)
            if (!source.isFile || source.length() <= 0L || source.length() > CardFaceImageLimits.SOURCE_STAGING_MAX_BYTES) {
                return@runOwnedImport CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNREADABLE)
            }
            val bytes = runCatching { source.readBytes() }.getOrNull() ?: return@runOwnedImport CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNREADABLE)
            validateCardFaceSourceByteCount(bytes.size)?.let { reason ->
                return@runOwnedImport CardFaceImageImportResult.Rejected(reason)
            }
            val bounds = inspectImageBounds(bytes) ?: return@runOwnedImport CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNSUPPORTED_FORMAT)
            validateCardFaceSourceDimensions(bounds.widthPx, bounds.heightPx)?.let { reason ->
                return@runOwnedImport CardFaceImageImportResult.Rejected(reason)
            }
            val upright = decodeBoundedUpright(bytes, bounds, applyExif = false) ?: return@runOwnedImport CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNSUPPORTED_FORMAT)
            saveCroppedAsset(upright, crop, bytes, onAssetCreated)
        }
    }

    private fun saveCroppedAsset(
        upright: BufferedImage,
        crop: CardFaceImageCrop,
        sourceBytes: ByteArray,
        onAssetCreated: (String) -> Unit,
    ): CardFaceImageImportResult {
        val normalizedCrop = crop.normalized()
        val rect = cardFaceCropRect(upright.width, upright.height, normalizedCrop) ?: return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNSUPPORTED_FORMAT)
        val cropped = upright.getSubimage(rect.left, rect.top, rect.width, rect.height)
        val output = renderRgb(cropped, CardFaceImageLimits.OUTPUT_WIDTH_PX, CardFaceImageLimits.OUTPUT_HEIGHT_PX)
        val outputBytes = encodeBoundedJpeg(output, CardFaceImageLimits.MAX_OUTPUT_BYTES, 0.86f) ?: return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.SAVE_FAILED)
        val assetId = newAssetId()
        if (!writeAsset(assetId, outputBytes, sourceBytes, normalizedCrop)) {
            return CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.SAVE_FAILED)
        }
        onAssetCreated(assetId)
        afterAssetWrite?.invoke()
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

    private fun inspectImageBounds(bytes: ByteArray): CardFaceImageSize? {
        val stream = ImageIO.createImageInputStream(ByteArrayInputStream(bytes)) ?: return null
        val readers = ImageIO.getImageReaders(stream)
        if (!readers.hasNext()) {
            runCatching { stream.close() }
            return null
        }
        val reader = readers.next()
        return try {
            reader.input = stream
            val width = reader.getWidth(0)
            val height = reader.getHeight(0)
            if (width <= 0 || height <= 0) null else CardFaceImageSize(width, height)
        } catch (failure: Exception) {
            null
        } finally {
            runCatching { reader.dispose() }
            runCatching { stream.close() }
        }
    }

    private fun decodeBoundedUpright(
        bytes: ByteArray,
        bounds: CardFaceImageSize,
        applyExif: Boolean,
    ): BufferedImage? {
        val stream = ImageIO.createImageInputStream(ByteArrayInputStream(bytes)) ?: return null
        val readers = ImageIO.getImageReaders(stream)
        if (!readers.hasNext()) {
            runCatching { stream.close() }
            return null
        }
        val reader = readers.next()
        val decoded =
            try {
                reader.input = stream
                val target = downsampleCardFaceSourceSize(bounds.widthPx, bounds.heightPx)
                val maxSide = maxOf(bounds.widthPx, bounds.heightPx)
                val targetMax = maxOf(target.widthPx, target.heightPx).coerceAtLeast(1)
                val sample = maxOf(1, (maxSide + targetMax - 1) / targetMax)
                val param = reader.defaultReadParam
                if (sample > 1) param.setSourceSubsampling(sample, sample, 0, 0)
                reader.read(0, param)
            } catch (failure: Exception) {
                null
            } finally {
                runCatching { reader.dispose() }
                runCatching { stream.close() }
            }
        if (decoded == null) return null
        if (!applyExif) return decoded
        val orientation = readJpegExifOrientation(bytes)
        return applyExifTransform(decoded, exifTransformForOrientation(orientation))
    }

    private fun scaleToMaxDimension(
        source: BufferedImage,
        maxDimension: Int,
    ): BufferedImage {
        val maxSide = maxOf(source.width, source.height)
        if (maxSide <= maxDimension) return renderRgb(source, source.width, source.height)
        val ratio = maxDimension.toDouble() / maxSide.toDouble()
        val width = (source.width * ratio).toInt().coerceAtLeast(1)
        val height = (source.height * ratio).toInt().coerceAtLeast(1)
        return renderRgb(source, width, height)
    }

    private fun renderRgb(
        source: BufferedImage,
        width: Int,
        height: Int,
    ): BufferedImage {
        val dest = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val graphics: Graphics2D = dest.createGraphics()
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            graphics.color = Color(250, 249, 245)
            graphics.fillRect(0, 0, width, height)
            graphics.drawImage(source, 0, 0, width, height, null)
        } finally {
            graphics.dispose()
        }
        return dest
    }

    private fun encodeBoundedJpeg(
        image: BufferedImage,
        maxBytes: Int,
        startQuality: Float,
    ): ByteArray? {
        val rgb = if (image.type == BufferedImage.TYPE_INT_RGB) image else renderRgb(image, image.width, image.height)
        for (quality in floatArrayOf(startQuality, 0.76f, 0.64f, 0.52f)) {
            val bytes = encodeJpeg(rgb, quality) ?: continue
            if (bytes.isNotEmpty() && bytes.size <= maxBytes) return bytes
        }
        return null
    }

    private fun encodeJpeg(
        image: BufferedImage,
        quality: Float,
    ): ByteArray? {
        val writers = ImageIO.getImageWritersByFormatName("jpeg")
        if (!writers.hasNext()) return null
        val writer = writers.next()
        val output = ByteArrayOutputStream()
        try {
            val imageOutput = ImageIO.createImageOutputStream(output) ?: return null
            try {
                writer.output = imageOutput
                val param = writer.defaultWriteParam
                if (param.canWriteCompressed()) {
                    param.compressionMode = ImageWriteParam.MODE_EXPLICIT
                    param.compressionQuality = quality
                }
                writer.write(null, IIOImage(image, null, null), param)
            } finally {
                runCatching { imageOutput.close() }
            }
            return output.toByteArray()
        } catch (failure: Exception) {
            return null
        } finally {
            runCatching { writer.dispose() }
        }
    }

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

    private fun outputFile(assetId: String): File = File(rootDir, "$assetId.img")

    private fun sourceFile(assetId: String): File = File(sourceDir, "$assetId.src")

    private fun cropFile(assetId: String): File = File(rootDir, "$assetId.crop")

    private fun cleanupStaleStagingFiles() {
        for (directory in listOf(rootDir, sourceDir)) {
            runCatching {
                val files = directory.listFiles() ?: return@runCatching
                files
                    .filter { file -> file.isFile && file.name.endsWith(".tmp") }
                    .forEach { file -> runCatching { Files.deleteIfExists(file.toPath()) } }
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
            Files.createDirectories(rootDir.toPath())
            Files.createDirectories(sourceDir.toPath())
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
            runCatching { Files.deleteIfExists(file.toPath()) }
            runCatching { Files.deleteIfExists(File(file.parentFile, file.name + ".tmp").toPath()) }
        }
    }

    private fun writeAtomically(
        target: File,
        bytes: ByteArray,
    ): Boolean {
        val temp = File(target.parentFile, target.name + ".tmp")
        return try {
            Files.write(temp.toPath(), bytes)
            try {
                Files.move(
                    temp.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (unsupported: AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            target.isFile && target.length() == bytes.size.toLong()
        } catch (failure: Exception) {
            false
        } finally {
            runCatching { Files.deleteIfExists(temp.toPath()) }
        }
    }

    override fun isReadable(assetId: String): Boolean {
        if (!isValidCardFaceAssetId(assetId)) return false
        val file = outputFile(assetId)
        if (!file.isFile) return false
        val length = file.length()
        if (length <= 0L || length > CardFaceImageLimits.MAX_OUTPUT_BYTES.toLong()) return false
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return false
        if (bytes.size > CardFaceImageLimits.MAX_OUTPUT_BYTES) return false
        val bounds = inspectImageBounds(bytes) ?: return false
        return bounds.widthPx > 0 &&
            bounds.heightPx > 0 &&
            bounds.widthPx <= CardFaceImageLimits.OUTPUT_WIDTH_PX &&
            bounds.heightPx <= CardFaceImageLimits.OUTPUT_HEIGHT_PX
    }

    override suspend fun verifyCandidate(assetId: String): Boolean {
        if (!isValidCardFaceAssetId(assetId)) return false
        return withContext(Dispatchers.IO) { verifyCandidateBlocking(assetId) }
    }

    private fun verifyCandidateBlocking(assetId: String): Boolean {
        val file = outputFile(assetId)
        if (!file.isFile) return false
        val length = file.length()
        if (length <= 0L || length > CardFaceImageLimits.MAX_OUTPUT_BYTES.toLong()) return false
        val bytes = runCatching { file.readBytes() }.getOrNull() ?: return false
        if (bytes.size > CardFaceImageLimits.MAX_OUTPUT_BYTES) return false
        return decodeCardFaceOutput(bytes) != null
    }

    /**
     * Bounded, uncached full decode. A valid header alone is rejected: the decoded pixels must
     * complete without decoder warnings and match the non-zero expected output dimensions. The
     * header dimensions are checked before `reader.read(0)` so a small compressed file claiming
     * huge dimensions cannot force a large bitmap allocation.
     */
    private fun decodeCardFaceOutput(bytes: ByteArray): BufferedImage? {
        if (bytes.isEmpty() || bytes.size > CardFaceImageLimits.MAX_OUTPUT_BYTES) return null
        val stream = runCatching { ImageIO.createImageInputStream(ByteArrayInputStream(bytes)) }.getOrNull() ?: return null
        val readers = runCatching { ImageIO.getImageReaders(stream) }.getOrNull()
        if (readers == null || !readers.hasNext()) {
            runCatching { stream.close() }
            return null
        }
        val reader = readers.next()
        val warnings = mutableListOf<String>()
        return try {
            reader.input = stream
            reader.addIIOReadWarningListener { _, warning -> warnings += warning }
            val width = reader.getWidth(0)
            val height = reader.getHeight(0)
            if (width != CardFaceImageLimits.OUTPUT_WIDTH_PX || height != CardFaceImageLimits.OUTPUT_HEIGHT_PX) {
                null
            } else {
                val image = reader.read(0)
                if (warnings.isNotEmpty()) {
                    null
                } else if (
                    image != null &&
                    image.width == CardFaceImageLimits.OUTPUT_WIDTH_PX &&
                    image.height == CardFaceImageLimits.OUTPUT_HEIGHT_PX
                ) {
                    image
                } else {
                    null
                }
            }
        } catch (failure: Exception) {
            null
        } finally {
            runCatching { reader.removeAllIIOReadWarningListeners() }
            runCatching { reader.dispose() }
            runCatching { stream.close() }
        }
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
            if (length <= 0L || length > CardFaceImageLimits.MAX_OUTPUT_BYTES.toLong()) return@withContext null
            val bytes = runCatching { file.readBytes() }.getOrNull() ?: return@withContext null
            if (bytes.size > CardFaceImageLimits.MAX_OUTPUT_BYTES) return@withContext null
            beforeDecode?.invoke()
            val image = decodeCardFaceOutput(bytes) ?: return@withContext null
            val bitmap = runCatching { image.toComposeImageBitmap() }.getOrNull() ?: return@withContext null
            synchronized(cacheLock) {
                if (cacheGeneration == generation && file.isFile) imageCache[assetId] = bitmap
            }
            bitmap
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
