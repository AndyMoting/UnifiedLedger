package com.unifiedledger.android

import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Android card-face output validation: partial/truncated JPEGs never qualify as stored assets. */
class AndroidCardFaceImageStoreTest {
    private fun repositoryFile(path: String): Path {
        var dir: Path? = Path.of("").toAbsolutePath()
        while (dir != null) {
            val candidate = dir.resolve(path)
            if (Files.exists(candidate)) return candidate
            dir = dir.parent
        }
        error("repository file not found: $path")
    }

    /** Minimal JPEG: SOI, APP0, SOF0 carrying [width]x[height], one SOS scan and a clean EOI. */
    private fun jpegWithSofDimensions(
        width: Int,
        height: Int,
        entropyBytes: ByteArray = byteArrayOf(0x12, 0x34, 0x56),
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))
        writeSegment(out, 0xE0, byteArrayOf(0x4A, 0x46, 0x49, 0x46, 0x00, 0x01, 0x01, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00))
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
        writeSegment(out, 0xC0, sof.toByteArray())
        writeSegment(out, 0xDA, byteArrayOf(3, 1, 0, 2, 0x11, 3, 0x11, 0, 0x3F, 0))
        out.write(entropyBytes)
        out.write(byteArrayOf(0xFF.toByte(), 0xD9.toByte()))
        return out.toByteArray()
    }

    private fun writeSegment(
        out: ByteArrayOutputStream,
        marker: Int,
        payload: ByteArray,
    ) {
        out.write(0xFF)
        out.write(marker)
        val length = payload.size + 2
        out.write((length ushr 8) and 0xFF)
        out.write(length and 0xFF)
        out.write(payload)
    }

    @Test
    fun truncatedJpegWithValidSofDimensionsIsRejected() {
        val complete = jpegWithSofDimensions(960, 540)
        assertEquals(CardFaceJpegMetadata(widthPx = 960, heightPx = 540), parseCompleteCardFaceJpeg(complete))
        assertTrue(isValidCompleteCardFaceOutput(complete))

        // SOI (2) + APP0 (18) puts SOF0 at 20; its height/width words sit at 25..28 (0x021C x 0x03C0).
        val truncatedInScan = complete.copyOf(complete.size - 4)
        assertTrue(truncatedInScan.copyOfRange(25, 29).contentEquals(byteArrayOf(0x02, 0x1C, 0x03, 0xC0.toByte())))
        assertNull(parseCompleteCardFaceJpeg(truncatedInScan), "truncated JPEG retaining valid SOF dimensions must be rejected")
        assertFalse(isValidCompleteCardFaceOutput(truncatedInScan))

        // Dropping only the EOI leaves every SOF/SOS byte intact but is still an incomplete stream.
        val missingEoi = complete.copyOf(complete.size - 2)
        assertNull(parseCompleteCardFaceJpeg(missingEoi))
        assertFalse(isValidCompleteCardFaceOutput(missingEoi))
    }

    @Test
    fun malformedSegmentsTrailingBytesAndWrongDimensionsFailClosed() {
        val complete = jpegWithSofDimensions(960, 540)
        assertNull(parseCompleteCardFaceJpeg(ByteArray(0)))
        assertNull(parseCompleteCardFaceJpeg(byteArrayOf(0xFF.toByte(), 0xD8.toByte())))
        assertNull(parseCompleteCardFaceJpeg("not a jpeg".encodeToByteArray()))
        assertNull(parseCompleteCardFaceJpeg(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())))
        // Truncated inside the APP0 payload, SOF0 payload and SOS payload respectively.
        assertNull(parseCompleteCardFaceJpeg(complete.copyOf(10)))
        assertNull(parseCompleteCardFaceJpeg(complete.copyOf(30)))
        assertNull(parseCompleteCardFaceJpeg(complete.copyOf(50)))
        // Truncated exactly where the entropy-coded scan begins.
        assertNull(parseCompleteCardFaceJpeg(complete.copyOf(53)))
        val trailing = complete + byteArrayOf(0x00)
        assertNull(parseCompleteCardFaceJpeg(trailing), "bytes after EOI are not a clean ending")
        assertFalse(isValidCompleteCardFaceOutput(trailing))
        val wrongSize = jpegWithSofDimensions(640, 360)
        assertEquals(CardFaceJpegMetadata(widthPx = 640, heightPx = 360), parseCompleteCardFaceJpeg(wrongSize))
        assertFalse(isValidCompleteCardFaceOutput(wrongSize))
        // FF 00 stuffing and RSTn restart markers inside the scan are valid scan data, not markers.
        val stuffed = jpegWithSofDimensions(960, 540, byteArrayOf(0x12, 0xFF.toByte(), 0x00, 0x34, 0xFF.toByte(), 0xD0.toByte(), 0x56))
        assertNotNull(parseCompleteCardFaceJpeg(stuffed))
        assertTrue(isValidCompleteCardFaceOutput(stuffed))
    }

    @Test
    fun storeRequiresStrictJpegValidationAndRejectsPartialImageDecodes() {
        val source = Files.readString(repositoryFile("android-app/src/main/kotlin/com/unifiedledger/android/AndroidCardFaceImageStore.kt"))
        assertTrue(source.contains("isValidCompleteCardFaceOutput(bytes)"), "isReadable must validate complete JPEG structure")
        assertTrue(source.contains("val metadata = parseCompleteCardFaceJpeg(bytes) ?: return null"), "full decode must reject partial JPEG structure before decoding")
        assertTrue(source.contains("metadata.widthPx != CardFaceImageLimits.OUTPUT_WIDTH_PX"), "parsed SOF dimensions must match 960x540 before decode")
        assertTrue(source.contains("ImageDecoder.createSource(ByteBuffer.wrap(bytes))"), "API 28+ must decode via ImageDecoder")
        assertTrue(source.contains("decoder.setOnPartialImageListener { false }"), "partial images must throw instead of decoding")
        assertTrue(source.contains("info.size.width != CardFaceImageLimits.OUTPUT_WIDTH_PX"), "ImageDecoder header must enforce exact output dimensions")
    }
}
