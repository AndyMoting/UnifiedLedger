package com.unifiedledger.desktop

import com.unifiedledger.ui.shell.CardFaceImageCrop
import com.unifiedledger.ui.shell.CardFaceImageCropAnchor
import com.unifiedledger.ui.shell.CardFaceImageImportResult
import com.unifiedledger.ui.shell.CardFaceImageLimits
import com.unifiedledger.ui.shell.CardFaceImageRejectReason
import com.unifiedledger.ui.shell.exifTransformForOrientation
import com.unifiedledger.ui.shell.isValidCardFaceAssetId
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Desktop card-face image pipeline: bounded decode, EXIF, crop/recrop, storage, chooser states. */
class DesktopCardFaceImageStoreTest {
    private fun withTempDir(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("unifiedledger-cardface-test").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun pngBytes(
        width: Int,
        height: Int,
        top: Color = Color(220, 30, 30),
        bottom: Color = Color(20, 40, 220),
    ): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val graphics = image.createGraphics()
        graphics.color = top
        graphics.fillRect(0, 0, width, height / 2)
        graphics.color = bottom
        graphics.fillRect(0, height / 2, width, height - height / 2)
        graphics.dispose()
        val output = ByteArrayOutputStream()
        ImageIO.write(image, "png", output)
        return output.toByteArray()
    }

    private fun jpegWithExifOrientation(
        orientation: Int,
        bigEndian: Boolean,
    ): ByteArray {
        val tiff = ByteArrayOutputStream()

        fun u16(value: Int) {
            if (bigEndian) {
                tiff.write((value ushr 8) and 0xFF)
                tiff.write(value and 0xFF)
            } else {
                tiff.write(value and 0xFF)
                tiff.write((value ushr 8) and 0xFF)
            }
        }

        fun u32(value: Int) {
            if (bigEndian) {
                tiff.write((value ushr 24) and 0xFF)
                tiff.write((value ushr 16) and 0xFF)
                tiff.write((value ushr 8) and 0xFF)
                tiff.write(value and 0xFF)
            } else {
                tiff.write(value and 0xFF)
                tiff.write((value ushr 8) and 0xFF)
                tiff.write((value ushr 16) and 0xFF)
                tiff.write((value ushr 24) and 0xFF)
            }
        }
        if (bigEndian) {
            tiff.write(0x4D)
            tiff.write(0x4D)
        } else {
            tiff.write(0x49)
            tiff.write(0x49)
        }
        u16(42)
        u32(8)
        u16(1)
        u16(0x0112)
        u16(3)
        u32(1)
        if (bigEndian) {
            u16(orientation)
            u16(0)
        } else {
            u16(orientation)
            u16(0)
        }
        u32(0)
        val tiffBytes = tiff.toByteArray()
        val payload = ByteArray(6 + tiffBytes.size)
        payload[0] = 'E'.code.toByte()
        payload[1] = 'x'.code.toByte()
        payload[2] = 'i'.code.toByte()
        payload[3] = 'f'.code.toByte()
        payload[4] = 0
        payload[5] = 0
        tiffBytes.copyInto(payload, destinationOffset = 6)
        val segmentLength = 2 + payload.size
        val jpeg = ByteArrayOutputStream()
        jpeg.write(0xFF)
        jpeg.write(0xD8)
        jpeg.write(0xFF)
        jpeg.write(0xE1)
        jpeg.write((segmentLength ushr 8) and 0xFF)
        jpeg.write(segmentLength and 0xFF)
        jpeg.write(payload)
        jpeg.write(0xFF)
        jpeg.write(0xD9)
        return jpeg.toByteArray()
    }

    private fun centerRgb(file: File): Int {
        val image = ImageIO.read(file)
        return image.getRGB(image.width / 2, image.height / 2)
    }

    /** Small JPEG header advertising [width]x[height] via SOF0; decoding tables are omitted. */
    private fun jpegWithSofDimensions(
        width: Int,
        height: Int,
    ): ByteArray {
        val jpeg = ByteArrayOutputStream()

        fun writeSegment(
            marker: Int,
            payload: ByteArray,
        ) {
            jpeg.write(0xFF)
            jpeg.write(marker)
            val length = payload.size + 2
            jpeg.write((length ushr 8) and 0xFF)
            jpeg.write(length and 0xFF)
            jpeg.write(payload)
        }
        jpeg.write(0xFF)
        jpeg.write(0xD8)
        val sof = ByteArrayOutputStream()
        sof.write(8)
        sof.write((height ushr 8) and 0xFF)
        sof.write(height and 0xFF)
        sof.write((width ushr 8) and 0xFF)
        sof.write(width and 0xFF)
        sof.write(3)
        for (component in 1..3) {
            sof.write(component)
            sof.write(0x11)
            sof.write(0)
        }
        writeSegment(0xC0, sof.toByteArray())
        writeSegment(0xDA, byteArrayOf(3, 1, 0, 2, 0x11, 3, 0x11, 0, 0x3F, 0))
        jpeg.write(byteArrayOf(0x12, 0x34, 0xFF.toByte(), 0x00, 0x56))
        jpeg.write(0xFF)
        jpeg.write(0xD9)
        return jpeg.toByteArray()
    }

    @Test
    fun importWritesBoundedOutputAndStagedSourceAndSupportsRecropAndDelete() =
        withTempDir { root ->
            val store = DesktopCardFaceImageStore(rootDir = root, headless = false)
            assertTrue(store.available)
            val bytes = pngBytes(2000, 1200)
            val imported = runBlocking { store.importBytes(bytes, CardFaceImageCrop(CardFaceImageCropAnchor.TOP)) }
            val result = imported as? CardFaceImageImportResult.Imported
            assertNotNull(result)
            assertEquals(CardFaceImageLimits.OUTPUT_WIDTH_PX, result.widthPx)
            assertEquals(CardFaceImageLimits.OUTPUT_HEIGHT_PX, result.heightPx)
            assertTrue(result.byteCount > 0 && result.byteCount <= CardFaceImageLimits.MAX_OUTPUT_BYTES)
            assertTrue(isValidCardFaceAssetId(result.assetId))
            val output = File(root, result.assetId + ".img")
            val source = File(File(root, "source"), result.assetId + ".src")
            assertTrue(output.isFile)
            assertTrue(source.isFile)
            assertTrue(output.length() <= CardFaceImageLimits.MAX_OUTPUT_BYTES.toLong())
            assertTrue(source.length() <= CardFaceImageLimits.SOURCE_STAGING_MAX_BYTES.toLong())
            val staged = ImageIO.read(source)
            assertTrue(maxOf(staged.width, staged.height) <= CardFaceImageLimits.SOURCE_STAGING_MAX_DIMENSION_PX)
            val topRgb = centerRgb(output)
            assertTrue(Color(topRgb).red > Color(topRgb).blue)
            assertTrue(store.isReadable(result.assetId))
            assertNull(store.cachedImage(result.assetId))
            val loaded = runBlocking { store.loadImage(result.assetId) }
            assertNotNull(loaded)
            assertEquals(CardFaceImageLimits.OUTPUT_WIDTH_PX, loaded.width)
            assertEquals(CardFaceImageLimits.OUTPUT_HEIGHT_PX, loaded.height)
            assertNotNull(store.cachedImage(result.assetId))
            assertEquals(loaded, store.cachedImage(result.assetId))

            val recropped =
                runBlocking {
                    store.recrop(
                        result.assetId,
                        CardFaceImageCrop(CardFaceImageCropAnchor.BOTTOM, zoomPercent = 100),
                    )
                }
            val bottom = recropped as? CardFaceImageImportResult.Imported
            assertNotNull(bottom)
            assertNotEquals(result.assetId, bottom.assetId)
            assertTrue(store.isReadable(result.assetId))
            assertTrue(store.isReadable(bottom.assetId))
            val bottomRgb = centerRgb(File(root, bottom.assetId + ".img"))
            assertTrue(Color(bottomRgb).blue > Color(bottomRgb).red)
            assertEquals(CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNREADABLE), runBlocking { store.recrop("../bad", CardFaceImageCrop()) })
            assertEquals(CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNREADABLE), runBlocking { store.recrop("cf_missing_asset_01", CardFaceImageCrop()) })

            store.delete(result.assetId)
            assertFalse(output.exists())
            assertFalse(source.exists())
            assertFalse(store.isReadable(result.assetId))
            assertNull(store.cachedImage(result.assetId))
            assertNull(runBlocking { store.loadImage(result.assetId) })
            assertTrue(store.isReadable(bottom.assetId))
            store.delete("../bad")
            store.delete(bottom.assetId)
            assertFalse(store.isReadable(bottom.assetId))
            assertNull(runBlocking { store.loadImage("cf_missing_asset_01") })
            assertNull(store.cachedImage("../bad"))
        }

    @Test
    fun rejectsEmptyOversizedBytesInvalidFormatAndOversizedDimensions() =
        withTempDir { root ->
            val store = DesktopCardFaceImageStore(rootDir = root, headless = false)
            assertEquals(
                CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNREADABLE),
                runBlocking { store.importBytes(ByteArray(0)) },
            )
            assertEquals(
                CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.TOO_LARGE),
                runBlocking { store.importBytes(ByteArray(CardFaceImageLimits.MAX_SOURCE_BYTES + 1)) },
            )
            assertEquals(
                CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNSUPPORTED_FORMAT),
                runBlocking { store.importBytes("definitely not an image".encodeToByteArray()) },
            )
            val oversized = pngBytes(8193, 1)
            assertEquals(
                CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.TOO_LARGE),
                runBlocking { store.importBytes(oversized) },
            )
            val truncated = pngBytes(100, 100).let { it.copyOf(it.size / 2) }
            val truncatedResult = runBlocking { store.importBytes(truncated) }
            assertTrue(truncatedResult is CardFaceImageImportResult.Rejected)
            assertTrue(root.listFiles()?.isEmpty() ?: true)
            assertFalse(store.isReadable("cf_1234567890123456"))
            store.delete("cf_1234567890123456")
        }

    @Test
    fun jpegExifOrientationParserReadsBothByteOrdersAndFailsClosed() {
        for (orientation in 1..8) {
            assertEquals(orientation, readJpegExifOrientation(jpegWithExifOrientation(orientation, bigEndian = false)))
            assertEquals(orientation, readJpegExifOrientation(jpegWithExifOrientation(orientation, bigEndian = true)))
        }
        val valid = jpegWithExifOrientation(6, bigEndian = false)
        assertEquals(1, readJpegExifOrientation(ByteArray(0)))
        assertEquals(1, readJpegExifOrientation(byteArrayOf(1, 2, 3, 4)))
        assertEquals(1, readJpegExifOrientation(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())))
        assertEquals(1, readJpegExifOrientation(valid.copyOf(20)))
        val badOrder = valid.copyOf()
        badOrder[12] = 'X'.code.toByte()
        badOrder[13] = 'X'.code.toByte()
        assertEquals(1, readJpegExifOrientation(badOrder))
        val badMagic = valid.copyOf()
        badMagic[14] = 0
        badMagic[15] = 0
        assertEquals(1, readJpegExifOrientation(badMagic))
        val badIfdOffset = valid.copyOf()
        badIfdOffset[17] = 0x7F
        assertEquals(1, readJpegExifOrientation(badIfdOffset))
        val zeroOrientation = jpegWithExifOrientation(0, bigEndian = false)
        assertEquals(1, readJpegExifOrientation(zeroOrientation))
        val hugeOrientation = jpegWithExifOrientation(9, bigEndian = false)
        assertEquals(1, readJpegExifOrientation(hugeOrientation))
        assertEquals(1, readJpegExifOrientation(pngBytes(16, 16, Color.RED, Color.BLUE)))
    }

    @Test
    fun applyExifTransformRotatesAndMirrorsPixelsWithoutMutatingSource() {
        val source = BufferedImage(3, 2, BufferedImage.TYPE_INT_RGB)
        source.setRGB(0, 0, Color.RED.rgb)
        source.setRGB(1, 0, Color.GREEN.rgb)
        source.setRGB(2, 0, Color.BLUE.rgb)
        source.setRGB(0, 1, Color.CYAN.rgb)
        source.setRGB(1, 1, Color.MAGENTA.rgb)
        source.setRGB(2, 1, Color.YELLOW.rgb)

        val identity = applyExifTransform(source, exifTransformForOrientation(1))
        assertTrue(identity === source)
        assertEquals(Color.RED.rgb, source.getRGB(0, 0))

        val rotate90 = applyExifTransform(source, exifTransformForOrientation(6))
        assertEquals(2, rotate90.width)
        assertEquals(3, rotate90.height)
        assertEquals(Color.RED.rgb, rotate90.getRGB(1, 0))
        assertEquals(Color.CYAN.rgb, rotate90.getRGB(0, 0))
        assertEquals(Color.YELLOW.rgb, rotate90.getRGB(0, 2))
        assertEquals(Color.BLUE.rgb, rotate90.getRGB(1, 2))

        val rotate180 = applyExifTransform(source, exifTransformForOrientation(3))
        assertEquals(3, rotate180.width)
        assertEquals(2, rotate180.height)
        assertEquals(Color.RED.rgb, rotate180.getRGB(2, 1))
        assertEquals(Color.YELLOW.rgb, rotate180.getRGB(0, 0))

        val rotate270 = applyExifTransform(source, exifTransformForOrientation(8))
        assertEquals(2, rotate270.width)
        assertEquals(3, rotate270.height)
        assertEquals(Color.RED.rgb, rotate270.getRGB(0, 2))
        assertEquals(Color.YELLOW.rgb, rotate270.getRGB(1, 0))

        val mirror = applyExifTransform(source, exifTransformForOrientation(2))
        assertEquals(3, mirror.width)
        assertEquals(2, mirror.height)
        assertEquals(Color.RED.rgb, mirror.getRGB(2, 0))
        assertEquals(Color.BLUE.rgb, mirror.getRGB(0, 0))
        assertEquals(Color.RED.rgb, source.getRGB(0, 0))

        val rotate90Mirror = applyExifTransform(source, exifTransformForOrientation(5))
        assertEquals(2, rotate90Mirror.width)
        assertEquals(3, rotate90Mirror.height)
        assertEquals(Color.RED.rgb, rotate90Mirror.getRGB(0, 0))
        assertEquals(Color.CYAN.rgb, rotate90Mirror.getRGB(1, 0))
        assertEquals(Color.BLUE.rgb, rotate90Mirror.getRGB(0, 2))
    }

    @Test
    fun cropMetadataPersistsWithAssetRecropAndDelete() =
        withTempDir { root ->
            val store = DesktopCardFaceImageStore(rootDir = root, headless = false)
            val crop = CardFaceImageCrop(CardFaceImageCropAnchor.BOTTOM, zoomPercent = 200)
            val imported = runBlocking { store.importBytes(pngBytes(1000, 600), crop) } as CardFaceImageImportResult.Imported
            assertEquals(CardFaceImageCrop(CardFaceImageCropAnchor.BOTTOM, 200), store.cropMetadata(imported.assetId))
            assertTrue(runBlocking { store.verifyCandidate(imported.assetId) })
            val recrop = CardFaceImageCrop(CardFaceImageCropAnchor.TOP, zoomPercent = 150)
            val recropped = runBlocking { store.recrop(imported.assetId, recrop) } as CardFaceImageImportResult.Imported
            assertEquals(CardFaceImageCrop(CardFaceImageCropAnchor.TOP, 150), store.cropMetadata(recropped.assetId))
            assertEquals(CardFaceImageCrop(CardFaceImageCropAnchor.BOTTOM, 200), store.cropMetadata(imported.assetId))
            assertNull(store.cropMetadata("cf_missing_asset_01"))
            assertNull(store.cropMetadata("../escape"))
            store.delete(imported.assetId)
            assertNull(store.cropMetadata(imported.assetId))
            assertFalse(File(root, imported.assetId + ".crop").exists())
            assertEquals(recrop, store.cropMetadata(recropped.assetId))
        }

    @Test
    fun truncatedJpegWithValidDimensionHeaderFailsFullDecodeAndCutoverVerification() =
        withTempDir { root ->
            val store = DesktopCardFaceImageStore(rootDir = root, headless = false)
            val imported = runBlocking { store.importBytes(pngBytes(960, 540)) } as CardFaceImageImportResult.Imported
            assertTrue(runBlocking { store.verifyCandidate(imported.assetId) })
            val output = File(root, imported.assetId + ".img")
            val full = output.readBytes()
            assertTrue(full.size > 200)
            val truncated = full.copyOf(full.size - 64)
            output.writeBytes(truncated)
            assertTrue(store.isReadable(imported.assetId), "header bounds still look valid for the corrupt asset")
            assertFalse(runBlocking { store.verifyCandidate(imported.assetId) }, "full decode must reject the truncated JPEG")
            assertNull(runBlocking { store.loadImage(imported.assetId) })
        }

    @Test
    fun deleteDuringDecodePreventsLateDecodeFromRepopulatingPlatformCache() =
        withTempDir { root ->
            val decodeStarted = CountDownLatch(1)
            val continueDecode = CountDownLatch(1)
            val store =
                DesktopCardFaceImageStore(
                    rootDir = root,
                    headless = false,
                    beforeDecode = {
                        decodeStarted.countDown()
                        check(continueDecode.await(5, TimeUnit.SECONDS)) { "decode gate timed out" }
                    },
                )
            val imported = runBlocking { store.importBytes(pngBytes(960, 540)) } as CardFaceImageImportResult.Imported
            val assetId = imported.assetId
            runBlocking {
                val pendingLoad = async(Dispatchers.IO) { store.loadImage(assetId) }
                assertTrue(decodeStarted.await(5, TimeUnit.SECONDS), "loadImage must reach the decode gate")
                store.delete(assetId)
                continueDecode.countDown()
                assertNotNull(withTimeout(5_000) { pendingLoad.await() })
                assertNull(store.cachedImage(assetId), "late decode must not repopulate the cache after delete")
            }
        }

    @Test
    fun hugeSofDimensionsAreRejectedBeforeDecodeAllocatesOutputBitmap() =
        withTempDir { root ->
            val store = DesktopCardFaceImageStore(rootDir = root, headless = false)
            val assetId = "cf_huge_dimension_01"
            val bytes = jpegWithSofDimensions(30_000, 30_000)
            assertTrue(bytes.size < 128, "tiny compressed header must still be rejected")
            File(root, "$assetId.img").writeBytes(bytes)
            assertFalse(store.isReadable(assetId))
            assertFalse(runBlocking { store.verifyCandidate(assetId) }, "dimension gate must reject before reader.read(0)")
            assertNull(runBlocking { store.loadImage(assetId) })
            assertNull(store.cachedImage(assetId))
        }

    @Test
    fun cancellationImmediatelyAfterFileWriteReclaimsStagedFilesAndInitCleansTmp() =
        withTempDir { root ->
            runBlocking {
                var hookInvoked = false
                lateinit var job: Job
                val store =
                    DesktopCardFaceImageStore(
                        rootDir = root,
                        headless = false,
                        afterAssetWrite = {
                            hookInvoked = true
                            job.cancel()
                        },
                    )
                val outcome = AtomicReference<Result<CardFaceImageImportResult>?>(null)
                job =
                    launch(Dispatchers.Default, start = CoroutineStart.LAZY) {
                        outcome.set(runCatching { store.importBytes(pngBytes(960, 540), CardFaceImageCrop()) })
                    }
                job.start()
                job.join()
                assertTrue(hookInvoked, "the write hook must run after the asset files were written")
                assertTrue(job.isCancelled)
                val leaked =
                    root
                        .walkTopDown()
                        .filter { it.isFile }
                        .map { it.name }
                        .toList()
                assertTrue(leaked.isEmpty(), "cancelled import leaked staged files: $leaked")
            }
            val sourceDir = File(root, "source").apply { mkdirs() }
            val staleFiles =
                listOf(
                    File(root, "cf_stale_staging.img.tmp"),
                    File(root, "cf_stale_staging.crop.tmp"),
                    File(sourceDir, "cf_stale_staging.src.tmp"),
                )
            staleFiles.forEach { file -> file.writeText("stale") }
            DesktopCardFaceImageStore(rootDir = root, headless = false)
            for (stale in staleFiles) {
                assertFalse(stale.exists(), "startup must clean leftover staging file ${stale.name}")
            }
        }

    @Test
    fun headlessStoreIsUnavailableAndNeverLaunchesPicker() =
        withTempDir { root ->
            val store = DesktopCardFaceImageStore(rootDir = root, headless = true)
            assertFalse(store.available)
            assertEquals(CardFaceImageImportResult.Unavailable, runBlocking { store.pickAndImport(CardFaceImageCrop()) })
            assertFalse(store.isReadable("cf_1234567890123456"))
        }

    @Test
    fun injectedChooserHandlesCancelValidMissingAndEmptyFiles() =
        withTempDir { root ->
            val picked = File(root.parentFile, root.name + "-picker")
            try {
                picked.mkdirs()
                val png = File(picked, "card.png")
                png.writeBytes(pngBytes(640, 360))
                val empty = File(picked, "empty.png")
                empty.writeBytes(ByteArray(0))
                val cancelStore = DesktopCardFaceImageStore(rootDir = root, headless = false, fileChooser = { null })
                assertEquals(CardFaceImageImportResult.Cancelled, runBlocking { cancelStore.pickAndImport(CardFaceImageCrop()) })
                val missingStore =
                    DesktopCardFaceImageStore(
                        rootDir = root,
                        headless = false,
                        fileChooser = { File(picked, "missing.png") },
                    )
                assertEquals(
                    CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNREADABLE),
                    runBlocking { missingStore.pickAndImport(CardFaceImageCrop()) },
                )
                val emptyStore =
                    DesktopCardFaceImageStore(rootDir = root, headless = false, fileChooser = { empty })
                assertEquals(
                    CardFaceImageImportResult.Rejected(CardFaceImageRejectReason.UNREADABLE),
                    runBlocking { emptyStore.pickAndImport(CardFaceImageCrop()) },
                )
                val okStore = DesktopCardFaceImageStore(rootDir = root, headless = false, fileChooser = { png })
                val imported = runBlocking { okStore.pickAndImport(CardFaceImageCrop(CardFaceImageCropAnchor.CENTER, 150)) }
                assertTrue(imported is CardFaceImageImportResult.Imported)
                assertTrue(okStore.isReadable(imported.assetId))
                assertTrue(File(root, imported.assetId + ".img").isFile)
                assertTrue(File(File(root, "source"), imported.assetId + ".src").isFile)
            } finally {
                picked.deleteRecursively()
            }
        }
}
