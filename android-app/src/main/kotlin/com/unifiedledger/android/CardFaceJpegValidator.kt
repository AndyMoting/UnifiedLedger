package com.unifiedledger.android

import com.unifiedledger.ui.shell.CardFaceImageLimits

/** Dimensions parsed from the first SOF segment of a structurally complete JPEG stream. */
internal data class CardFaceJpegMetadata(
    val widthPx: Int,
    val heightPx: Int,
)

/**
 * Strict structural validation for card-face JPEG outputs. Rejects streams that lack SOI/SOS/EOI,
 * truncate any marker segment or entropy-coded scan, or carry bytes after EOI. This closes the
 * BitmapFactory `kIncompleteInput` gap where a truncated JPEG still decodes to full-size pixels.
 * Returns frame dimensions only for a complete stream; null means reject.
 */
internal fun parseCompleteCardFaceJpeg(bytes: ByteArray): CardFaceJpegMetadata? {
    if (bytes.size < 4) return null
    if (byteAt(bytes, 0) != 0xFF || byteAt(bytes, 1) != 0xD8) return null
    var pos = 2
    var metadata: CardFaceJpegMetadata? = null
    var sawScan = false
    while (pos < bytes.size) {
        if (byteAt(bytes, pos) != 0xFF) return null
        while (pos < bytes.size && byteAt(bytes, pos) == 0xFF) pos++
        if (pos >= bytes.size) return null
        val marker = byteAt(bytes, pos)
        pos++
        when {
            marker == 0x00 || marker == 0xD8 -> return null
            marker == 0xD9 -> return if (sawScan && metadata != null && pos == bytes.size) metadata else null
            marker == 0x01 || marker in 0xD0..0xD7 -> Unit
            else -> {
                if (pos + 2 > bytes.size) return null
                val length = (byteAt(bytes, pos) shl 8) or byteAt(bytes, pos + 1)
                if (length < 2 || pos + length > bytes.size) return null
                if (isStartOfFrameMarker(marker)) {
                    if (length < 8) return null
                    val height = (byteAt(bytes, pos + 3) shl 8) or byteAt(bytes, pos + 4)
                    val width = (byteAt(bytes, pos + 5) shl 8) or byteAt(bytes, pos + 6)
                    if (width <= 0 || height <= 0) return null
                    val parsed = CardFaceJpegMetadata(widthPx = width, heightPx = height)
                    if (metadata == null) {
                        metadata = parsed
                    } else if (metadata != parsed) {
                        return null
                    }
                    pos += length
                } else if (marker == 0xDA) {
                    if (metadata == null || length < 8) return null
                    sawScan = true
                    pos += length
                    pos = skipEntropyCodedData(bytes, pos) ?: return null
                } else {
                    pos += length
                }
            }
        }
    }
    return null
}

/** True only for a complete JPEG whose parsed SOF dimensions exactly match the bounded output. */
internal fun isValidCompleteCardFaceOutput(bytes: ByteArray): Boolean {
    val metadata = parseCompleteCardFaceJpeg(bytes) ?: return false
    return metadata.widthPx == CardFaceImageLimits.OUTPUT_WIDTH_PX &&
        metadata.heightPx == CardFaceImageLimits.OUTPUT_HEIGHT_PX
}

private fun byteAt(
    bytes: ByteArray,
    index: Int,
): Int = bytes[index].toInt() and 0xFF

private fun isStartOfFrameMarker(marker: Int): Boolean = marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC

/**
 * Skips entropy-coded scan bytes (including FF 00 stuffing and RSTn markers) and returns the index
 * of the FF prefix of the next non-stuffed marker, or null when the stream ends inside the scan.
 */
private fun skipEntropyCodedData(
    bytes: ByteArray,
    start: Int,
): Int? {
    var pos = start
    while (pos < bytes.size) {
        if (byteAt(bytes, pos) != 0xFF) {
            pos++
            continue
        }
        var markerPos = pos + 1
        while (markerPos < bytes.size && byteAt(bytes, markerPos) == 0xFF) markerPos++
        if (markerPos >= bytes.size) return null
        val code = byteAt(bytes, markerPos)
        if (code == 0x00 || code in 0xD0..0xD7) {
            pos = markerPos + 1
            continue
        }
        return markerPos - 1
    }
    return null
}
