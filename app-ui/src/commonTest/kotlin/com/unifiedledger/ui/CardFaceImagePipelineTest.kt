package com.unifiedledger.ui

import com.unifiedledger.ui.shell.CardFaceImageCrop
import com.unifiedledger.ui.shell.CardFaceImageCropAnchor
import com.unifiedledger.ui.shell.CardFaceImageLimits
import com.unifiedledger.ui.shell.CardFaceImageRejectReason
import com.unifiedledger.ui.shell.accountCardFaceFromPreset
import com.unifiedledger.ui.shell.accountCardFaceWithTexture
import com.unifiedledger.ui.shell.cardFaceCropRect
import com.unifiedledger.ui.shell.cardFaceImageCoverRect
import com.unifiedledger.ui.shell.downsampleCardFaceSourceSize
import com.unifiedledger.ui.shell.exifTransformForOrientation
import com.unifiedledger.ui.shell.isValidCardFaceAssetId
import com.unifiedledger.ui.shell.validateCardFaceSourceByteCount
import com.unifiedledger.ui.shell.validateCardFaceSourceDimensions
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Pure image-pipeline rules shared by Android and Desktop card-face image stores. */
class CardFaceImagePipelineTest {
    @Test
    fun sourceByteAndDimensionBoundsRejectOversizedInputsBeforeDecode() {
        assertEquals(CardFaceImageRejectReason.UNREADABLE, validateCardFaceSourceByteCount(0))
        assertEquals(CardFaceImageRejectReason.UNREADABLE, validateCardFaceSourceByteCount(-1))
        assertNull(validateCardFaceSourceByteCount(1))
        assertNull(validateCardFaceSourceByteCount(CardFaceImageLimits.MAX_SOURCE_BYTES))
        assertEquals(
            CardFaceImageRejectReason.TOO_LARGE,
            validateCardFaceSourceByteCount(CardFaceImageLimits.MAX_SOURCE_BYTES + 1),
        )
        assertEquals(CardFaceImageRejectReason.UNSUPPORTED_FORMAT, validateCardFaceSourceDimensions(0, 100))
        assertEquals(CardFaceImageRejectReason.UNSUPPORTED_FORMAT, validateCardFaceSourceDimensions(100, -1))
        assertNull(validateCardFaceSourceDimensions(4000, 3000))
        assertNull(validateCardFaceSourceDimensions(CardFaceImageLimits.MAX_SOURCE_DIMENSION_PX, 100))
        assertEquals(
            CardFaceImageRejectReason.TOO_LARGE,
            validateCardFaceSourceDimensions(CardFaceImageLimits.MAX_SOURCE_DIMENSION_PX + 1, 100),
        )
        assertEquals(CardFaceImageRejectReason.TOO_LARGE, validateCardFaceSourceDimensions(6000, 5000))
        assertEquals(2048, downsampleCardFaceSourceSize(4000, 3000).widthPx)
        assertEquals(1536, downsampleCardFaceSourceSize(4000, 3000).heightPx)
        assertEquals(1536, downsampleCardFaceSourceSize(3000, 4000).widthPx)
        assertEquals(2048, downsampleCardFaceSourceSize(3000, 4000).heightPx)
        assertEquals(1000, downsampleCardFaceSourceSize(1000, 800).widthPx)
        assertEquals(800, downsampleCardFaceSourceSize(1000, 800).heightPx)
    }

    @Test
    fun cropRectRespectsAspectAnchorZoomAndSourceBounds() {
        assertNull(cardFaceCropRect(0, 100, CardFaceImageCrop()))
        assertNull(cardFaceCropRect(100, 0, CardFaceImageCrop()))
        val centered = assertNotNull(cardFaceCropRect(4000, 2000, CardFaceImageCrop()))
        assertTrue(centered.left >= 0 && centered.top >= 0)
        assertTrue(centered.left + centered.width <= 4000)
        assertTrue(centered.top + centered.height <= 2000)
        assertTrue(abs(centered.width * 9 - centered.height * 16) <= 16)
        assertEquals(3555, centered.width)
        assertEquals(1999, centered.height)
        assertEquals(222, centered.left)
        val top = assertNotNull(cardFaceCropRect(4000, 2000, CardFaceImageCrop(CardFaceImageCropAnchor.TOP)))
        assertEquals(0, top.top)
        val bottom = assertNotNull(cardFaceCropRect(4000, 2000, CardFaceImageCrop(CardFaceImageCropAnchor.BOTTOM)))
        assertEquals(2000 - bottom.height, bottom.top)
        val left = assertNotNull(cardFaceCropRect(4000, 2000, CardFaceImageCrop(CardFaceImageCropAnchor.LEFT)))
        assertEquals(0, left.left)
        val right = assertNotNull(cardFaceCropRect(4000, 2000, CardFaceImageCrop(CardFaceImageCropAnchor.RIGHT)))
        assertEquals(4000 - right.width, right.left)
        val zoomed = assertNotNull(cardFaceCropRect(4000, 2000, CardFaceImageCrop(zoomPercent = 200)))
        assertTrue(zoomed.width < centered.width && zoomed.height < centered.height)
        assertTrue(zoomed.left >= 0 && zoomed.top >= 0)
        assertTrue(zoomed.left + zoomed.width <= 4000 && zoomed.top + zoomed.height <= 2000)
        val clampedLow = CardFaceImageCrop(zoomPercent = 10).normalized()
        assertEquals(CardFaceImageLimits.MIN_ZOOM_PERCENT, clampedLow.zoomPercent)
        val clampedHigh = CardFaceImageCrop(zoomPercent = 999).normalized()
        assertEquals(CardFaceImageLimits.MAX_ZOOM_PERCENT, clampedHigh.zoomPercent)
        val tall = assertNotNull(cardFaceCropRect(1200, 3000, CardFaceImageCrop()))
        assertEquals(1200, tall.width)
        assertTrue(tall.height in 674..675)
        assertTrue(tall.top > 0)
        assertTrue(abs(tall.width * 9 - tall.height * 16) <= 16)
        val tiny = assertNotNull(cardFaceCropRect(16, 16, CardFaceImageCrop()))
        assertTrue(tiny.width >= 1 && tiny.height >= 1)
        assertTrue(tiny.left + tiny.width <= 16 && tiny.top + tiny.height <= 16)
    }

    @Test
    fun exifOrientationNormalisesRotationAndMirroring() {
        assertEquals(0, exifTransformForOrientation(1).rotationDegreesClockwise)
        assertFalse(exifTransformForOrientation(1).mirrorHorizontal)
        assertFalse(exifTransformForOrientation(1).swapsDimensions)
        assertTrue(exifTransformForOrientation(2).mirrorHorizontal)
        assertEquals(180, exifTransformForOrientation(3).rotationDegreesClockwise)
        assertTrue(exifTransformForOrientation(4).mirrorHorizontal)
        assertEquals(90, exifTransformForOrientation(5).rotationDegreesClockwise)
        assertTrue(exifTransformForOrientation(5).mirrorHorizontal)
        assertEquals(90, exifTransformForOrientation(6).rotationDegreesClockwise)
        assertFalse(exifTransformForOrientation(6).mirrorHorizontal)
        assertEquals(270, exifTransformForOrientation(7).rotationDegreesClockwise)
        assertTrue(exifTransformForOrientation(7).mirrorHorizontal)
        assertEquals(270, exifTransformForOrientation(8).rotationDegreesClockwise)
        assertFalse(exifTransformForOrientation(8).mirrorHorizontal)
        for (orientation in 5..8) {
            assertTrue(exifTransformForOrientation(orientation).swapsDimensions)
        }
        for (orientation in listOf(0, -1, 9, 99)) {
            val identity = exifTransformForOrientation(orientation)
            assertEquals(0, identity.rotationDegreesClockwise)
            assertFalse(identity.mirrorHorizontal)
        }
        assertEquals(540, CardFaceImageLimits.OUTPUT_HEIGHT_PX)
        assertEquals(960, CardFaceImageLimits.OUTPUT_WIDTH_PX)
        assertTrue(CardFaceImageLimits.MAX_OUTPUT_BYTES < CardFaceImageLimits.MAX_SOURCE_BYTES)
    }

    @Test
    fun assetTokensNeverAcceptPathsUrisOrPayloads() {
        assertTrue(isValidCardFaceAssetId("cf_0123456789abcdef01234567"))
        assertTrue(isValidCardFaceAssetId("asset_AZ09-az"))
        assertFalse(isValidCardFaceAssetId(null))
        assertFalse(isValidCardFaceAssetId("cf_123"))
        assertFalse(isValidCardFaceAssetId("cf_1234567890.."))
        assertFalse(isValidCardFaceAssetId("../card.png"))
        assertFalse(isValidCardFaceAssetId("content://media/external/images/1"))
        assertFalse(isValidCardFaceAssetId("file:///card.png"))
        assertFalse(isValidCardFaceAssetId("card face 01"))
        assertFalse(isValidCardFaceAssetId("cf_" + "a".repeat(62)))
        assertFalse(isValidCardFaceAssetId("cf_1234567890/../x"))
    }

    @Test
    fun coverRectFillsCardWithoutEscapingImageBounds() {
        assertNull(cardFaceImageCoverRect(0, 100, 100, 100))
        assertNull(cardFaceImageCoverRect(100, 100, 0, 100))
        val exact = assertNotNull(cardFaceImageCoverRect(960, 540, 960, 540))
        assertEquals(0, exact.left)
        assertEquals(0, exact.top)
        assertEquals(960, exact.width)
        assertEquals(540, exact.height)
        val wide = assertNotNull(cardFaceImageCoverRect(1000, 500, 960, 540))
        assertEquals(500, wide.height)
        assertTrue(wide.width in 888..889)
        assertTrue(wide.left >= 0 && wide.left + wide.width <= 1000)
        val tall = assertNotNull(cardFaceImageCoverRect(500, 1000, 960, 540))
        assertEquals(500, tall.width)
        assertTrue(tall.height in 281..282)
        assertTrue(tall.top >= 0 && tall.top + tall.height <= 1000)
    }

    @Test
    fun presetHelpersStillComposeWithNewFaceFields() {
        val face = assertNotNull(accountCardFaceFromPreset("cmb", "招商银行", com.unifiedledger.domain.AccountKind.ASSET))
        val changed = accountCardFaceWithTexture(face, com.unifiedledger.ui.shell.AccountCardTexture.DOTS)
        assertEquals(com.unifiedledger.ui.shell.AccountCardTexture.DOTS, changed.texture)
        assertEquals(face.primaryArgb, changed.primaryArgb)
        assertEquals(face.icon, changed.icon)
    }
}
