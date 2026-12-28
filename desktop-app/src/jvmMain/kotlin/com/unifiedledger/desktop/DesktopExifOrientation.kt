package com.unifiedledger.desktop

import com.unifiedledger.ui.shell.ExifTransform
import java.awt.geom.AffineTransform
import java.awt.image.BufferedImage

/** Reads the EXIF orientation (1..8) from a JPEG byte array; malformed input returns 1. */
internal fun readJpegExifOrientation(bytes: ByteArray): Int {
    if (bytes.size < 4) return 1
    if ((bytes[0].toInt() and 0xFF) != 0xFF || (bytes[1].toInt() and 0xFF) != 0xD8) return 1
    var index = 2
    while (index + 4 <= bytes.size) {
        if ((bytes[index].toInt() and 0xFF) != 0xFF) break
        var markerIndex = index + 1
        while (markerIndex < bytes.size && (bytes[markerIndex].toInt() and 0xFF) == 0xFF) {
            markerIndex += 1
        }
        if (markerIndex >= bytes.size) break
        val marker = bytes[markerIndex].toInt() and 0xFF
        if (marker == 0xD9 || marker == 0xDA) break
        if (marker == 0x01 || marker in 0xD0..0xD7) {
            index = markerIndex + 1
            continue
        }
        if (markerIndex + 2 >= bytes.size) break
        val segmentLength = ((bytes[markerIndex + 1].toInt() and 0xFF) shl 8) or (bytes[markerIndex + 2].toInt() and 0xFF)
        if (segmentLength < 2) break
        val payloadStart = markerIndex + 3
        val segmentEnd = markerIndex + 1 + segmentLength
        if (segmentEnd > bytes.size) break
        if (marker == 0xE1 && segmentEnd - payloadStart >= 14) {
            val exifPrefix = byteArrayOf('E'.code.toByte(), 'x'.code.toByte(), 'i'.code.toByte(), 'f'.code.toByte(), 0, 0)
            var matches = true
            for (i in exifPrefix.indices) {
                if (bytes[payloadStart + i] != exifPrefix[i]) {
                    matches = false
                    break
                }
            }
            if (matches) {
                val orientation = parseTiffOrientation(bytes, payloadStart + 6, segmentEnd)
                if (orientation in 1..8) return orientation
            }
        }
        index = segmentEnd
    }
    return 1
}

private fun parseTiffOrientation(
    bytes: ByteArray,
    tiffStart: Int,
    end: Int,
): Int {
    if (tiffStart + 8 > end) return 1
    val little =
        (bytes[tiffStart].toInt() and 0xFF) == 0x49 && (bytes[tiffStart + 1].toInt() and 0xFF) == 0x49
    val big =
        (bytes[tiffStart].toInt() and 0xFF) == 0x4D && (bytes[tiffStart + 1].toInt() and 0xFF) == 0x4D
    if (!little && !big) return 1

    fun u16(offset: Int): Int {
        val first = bytes[offset].toInt() and 0xFF
        val second = bytes[offset + 1].toInt() and 0xFF
        return if (little) first or (second shl 8) else (first shl 8) or second
    }

    fun u32(offset: Int): Long {
        val b0 = (bytes[offset].toInt() and 0xFF).toLong()
        val b1 = (bytes[offset + 1].toInt() and 0xFF).toLong()
        val b2 = (bytes[offset + 2].toInt() and 0xFF).toLong()
        val b3 = (bytes[offset + 3].toInt() and 0xFF).toLong()
        return if (little) {
            b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
        } else {
            (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
        }
    }

    if (u16(tiffStart + 2) != 42) return 1
    val ifdOffset = u32(tiffStart + 4)
    if (ifdOffset < 0L || ifdOffset > (end - tiffStart).toLong()) return 1
    val ifdStart = tiffStart + ifdOffset.toInt()
    if (ifdStart + 2 > end) return 1
    val entryCount = u16(ifdStart)
    var position = ifdStart + 2
    var index = 0
    while (index < entryCount && position + 12 <= end) {
        val tag = u16(position)
        val type = u16(position + 2)
        val count = u32(position + 4)
        if (tag == 0x0112 && type == 3 && count == 1L) {
            val value = u16(position + 8)
            return if (value in 1..8) value else 1
        }
        position += 12
        index += 1
    }
    return 1
}

/** Applies rotate-clockwise then horizontal-mirror normalisation into a fresh upright image. */
internal fun applyExifTransform(
    source: BufferedImage,
    transform: ExifTransform,
): BufferedImage {
    val rotation = ((transform.rotationDegreesClockwise % 360) + 360) % 360
    val swaps = rotation == 90 || rotation == 270
    val destWidth = if (swaps) source.height else source.width
    val destHeight = if (swaps) source.width else source.height
    if (rotation == 0 && !transform.mirrorHorizontal) return source
    val rotate = AffineTransform()
    when (rotation) {
        90 -> {
            rotate.translate(source.height.toDouble(), 0.0)
            rotate.rotate(Math.PI / 2.0)
        }
        180 -> {
            rotate.translate(source.width.toDouble(), source.height.toDouble())
            rotate.rotate(Math.PI)
        }
        270 -> {
            rotate.translate(0.0, source.width.toDouble())
            rotate.rotate(-Math.PI / 2.0)
        }
        else -> Unit
    }
    val finalTransform =
        if (transform.mirrorHorizontal) {
            val mirror = AffineTransform()
            mirror.translate(destWidth.toDouble(), 0.0)
            mirror.scale(-1.0, 1.0)
            mirror.concatenate(rotate)
            mirror
        } else {
            rotate
        }
    val dest = BufferedImage(destWidth, destHeight, BufferedImage.TYPE_INT_ARGB)
    val graphics = dest.createGraphics()
    try {
        graphics.drawImage(source, finalTransform, null)
    } finally {
        graphics.dispose()
    }
    return dest
}
