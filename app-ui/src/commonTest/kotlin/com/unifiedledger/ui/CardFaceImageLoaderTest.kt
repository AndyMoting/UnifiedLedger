package com.unifiedledger.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import com.unifiedledger.ui.shell.AccountCardFace
import com.unifiedledger.ui.shell.AccountCardImageStore
import com.unifiedledger.ui.shell.AccountCardTexture
import com.unifiedledger.ui.shell.CardFaceDecodedImage
import com.unifiedledger.ui.shell.CardFaceImageCrop
import com.unifiedledger.ui.shell.CardFaceImageImportResult
import com.unifiedledger.ui.shell.CardFaceImageLoader
import com.unifiedledger.ui.shell.cardFaceImageForAsset
import com.unifiedledger.ui.shell.cardFaceImageForFace
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

private class FakeImageBitmap(
    override val width: Int,
    override val height: Int,
) : ImageBitmap {
    override val colorSpace: ColorSpace = ColorSpaces.Srgb
    override val hasAlpha: Boolean = false
    override val config: ImageBitmapConfig = ImageBitmapConfig.Argb8888

    override fun readPixels(
        buffer: IntArray,
        startX: Int,
        startY: Int,
        width: Int,
        height: Int,
        bufferOffset: Int,
        stride: Int,
    ) = Unit

    override fun prepareToDraw() = Unit
}

private class CountingImageStore : AccountCardImageStore {
    override val available: Boolean = true
    var isReadableCalls: Int = 0
        private set
    var loadImageCalls: Int = 0
        private set
    var gate: CompletableDeferred<Unit>? = null
    var loadStarted: CompletableDeferred<Unit>? = null
    var decode: () -> ImageBitmap = { FakeImageBitmap(2, 2) }
    var onLoad: (suspend (call: Int) -> ImageBitmap)? = null

    override suspend fun pickAndImport(crop: CardFaceImageCrop): CardFaceImageImportResult = CardFaceImageImportResult.Unavailable

    override suspend fun recrop(
        assetId: String,
        crop: CardFaceImageCrop,
    ): CardFaceImageImportResult = CardFaceImageImportResult.Unavailable

    override fun isReadable(assetId: String): Boolean {
        isReadableCalls += 1
        return true
    }

    override suspend fun loadImage(assetId: String): ImageBitmap? {
        loadImageCalls += 1
        val call = loadImageCalls
        loadStarted?.complete(Unit)
        val handler = onLoad
        if (handler != null) return handler(call)
        gate?.await()
        return decode()
    }
}

/** Image loader vectors: one cached async decode per (store, assetId), no sync reads, no stale pairing. */
class CardFaceImageLoaderTest {
    @Test
    fun loaderPerformsOneAsyncDecodePerKeyAndNeverCallsSyncReadable() =
        runBlocking {
            val loader = CardFaceImageLoader()
            val store = CountingImageStore()
            val firstBitmap = FakeImageBitmap(4, 4)
            store.decode = { firstBitmap }
            val id = "cf_0123456789abcdef"
            repeat(10) {
                assertSame(firstBitmap, loader.load(store, id))
            }
            assertEquals(1, store.loadImageCalls, "repeated loads must reuse the cached decode")
            assertEquals(0, store.isReadableCalls, "loader must never call synchronous isReadable")

            val gate = CompletableDeferred<Unit>()
            val secondBitmap = FakeImageBitmap(5, 5)
            store.gate = gate
            store.decode = { secondBitmap }
            val secondId = "cf_fedcba9876543210"
            val requests = (1..8).map { async(Dispatchers.Default) { loader.load(store, secondId) } }
            while (store.loadImageCalls < 2) yield()
            gate.complete(Unit)
            val results = requests.awaitAll()
            assertTrue(results.all { bitmap -> bitmap === secondBitmap })
            assertEquals(2, store.loadImageCalls, "concurrent loads share one in-flight decode")
            assertEquals(0, store.isReadableCalls)

            store.decode = { firstBitmap }
            loader.invalidate(store, id)
            assertSame(firstBitmap, loader.load(store, id))
            assertEquals(3, store.loadImageCalls)
            assertEquals(0, store.isReadableCalls)
        }

    @Test
    fun delayedSecondDecodeNeverShowsPreviousAccountsBitmapBehindNewCard() =
        runBlocking {
            val loader = CardFaceImageLoader()
            val storeA = CountingImageStore()
            val storeB = CountingImageStore()
            val bitmapA = FakeImageBitmap(2, 2)
            val bitmapB = FakeImageBitmap(3, 3)
            storeA.decode = { bitmapA }
            val gateB = CompletableDeferred<Unit>()
            storeB.gate = gateB
            storeB.decode = { bitmapB }
            val accountA = AccountCardFace(0xFFC8161DL, 0xFF8E0E14L, AccountCardTexture.RINGS, imageAssetId = "cf_account_a_photo")
            val accountB = AccountCardFace(0xFF003B8FL, 0xFF00255CL, AccountCardTexture.RINGS, imageAssetId = "cf_account_b_photo")
            val decodedA = loader.load(storeA, accountA.imageAssetId!!)
            assertSame(bitmapA, decodedA)
            val staleDecoded = CardFaceDecodedImage(accountA.imageAssetId!!, decodedA!!)
            // Key changed to B: A's paired bitmap must never be accepted for B.
            assertNull(cardFaceImageForFace(accountB, staleDecoded))
            assertNull(cardFaceImageForAsset(accountB.imageAssetId, staleDecoded))
            val pending = async(Dispatchers.Default) { loader.load(storeB, accountB.imageAssetId!!) }
            while (storeB.loadImageCalls == 0) yield()
            assertFalse(pending.isCompleted)
            // While B's uncached decode is still pending, the card shows no photo rather than A's.
            assertNull(cardFaceImageForFace(accountB, null))
            assertNull(cardFaceImageForFace(accountB, staleDecoded))
            gateB.complete(Unit)
            val decodedB = pending.await()
            assertSame(bitmapB, decodedB)
            assertSame(bitmapB, cardFaceImageForFace(accountB, CardFaceDecodedImage(accountB.imageAssetId!!, decodedB!!)))
            assertNull(cardFaceImageForFace(accountA, CardFaceDecodedImage(accountB.imageAssetId!!, decodedB)))
            assertEquals(0, storeA.isReadableCalls + storeB.isReadableCalls)
        }

    @Test
    fun boundedLruCacheEvictsLeastRecentlyUsedEntryWhenCapacityIsExceeded() =
        runBlocking {
            val loader = CardFaceImageLoader(maxEntries = 2)
            val store = CountingImageStore()
            val bitmaps = (1..4).map { FakeImageBitmap(it, it) }
            var nextBitmap = 0
            store.decode = { bitmaps[nextBitmap++] }
            val firstId = "cf_lru_asset_0001"
            val secondId = "cf_lru_asset_0002"
            val thirdId = "cf_lru_asset_0003"

            assertSame(bitmaps[0], loader.load(store, firstId))
            assertSame(bitmaps[1], loader.load(store, secondId))
            assertEquals(2, store.loadImageCalls)
            // Touch the first entry so the second becomes the least recently used one.
            assertSame(bitmaps[0], loader.load(store, firstId))
            assertEquals(2, store.loadImageCalls)
            // Adding a third key exceeds capacity and must evict the second entry.
            assertSame(bitmaps[2], loader.load(store, thirdId))
            assertEquals(3, store.loadImageCalls)
            assertSame(bitmaps[0], loader.load(store, firstId))
            assertSame(bitmaps[2], loader.load(store, thirdId))
            assertEquals(3, store.loadImageCalls, "recently used keys must remain cached")
            // Reloading the evicted key must decode again instead of observing unbounded growth.
            assertSame(bitmaps[3], loader.load(store, secondId))
            assertEquals(4, store.loadImageCalls, "the least recently used key must have been evicted")
            assertEquals(0, store.isReadableCalls)
        }

    @Test
    fun invalidatedInFlightDecodeDoesNotRepopulateCache() =
        runBlocking {
            val loader = CardFaceImageLoader()
            val store = CountingImageStore()
            val staleBitmap = FakeImageBitmap(6, 6)
            val freshBitmap = FakeImageBitmap(7, 7)
            val gate = CompletableDeferred<Unit>()
            val started = CompletableDeferred<Unit>()
            store.gate = gate
            store.loadStarted = started
            store.decode = { staleBitmap }
            val assetId = "cf_invalidated_in_flight_01"
            val inFlight = async(Dispatchers.Default) { loader.load(store, assetId) }
            withTimeout(5_000) { started.await() }
            loader.invalidate(store, assetId)
            gate.complete(Unit)
            assertSame(staleBitmap, withTimeout(5_000) { inFlight.await() })
            store.gate = null
            store.loadStarted = null
            store.decode = { freshBitmap }
            assertSame(freshBitmap, loader.load(store, assetId))
            assertEquals(2, store.loadImageCalls, "invalidated in-flight decode must not repopulate the cache")
        }

    @Test
    fun requestAfterInvalidateStartsFreshDecodeWhileStaleDecodeIsStillSuspended() =
        runBlocking {
            val loader = CardFaceImageLoader()
            val store = CountingImageStore()
            val staleBitmap = FakeImageBitmap(8, 8)
            val freshBitmap = FakeImageBitmap(9, 9)
            val staleGate = CompletableDeferred<Unit>()
            val staleStarted = CompletableDeferred<Unit>()
            store.onLoad = { call ->
                when (call) {
                    1 -> {
                        staleStarted.complete(Unit)
                        staleGate.await()
                        staleBitmap
                    }
                    else -> freshBitmap
                }
            }
            val assetId = "cf_post_invalidate_fresh_01"
            val staleRequest = async(Dispatchers.Default) { loader.load(store, assetId) }
            withTimeout(5_000) { staleStarted.await() }
            loader.invalidate(store, assetId)
            assertSame(
                freshBitmap,
                withTimeout(5_000) { loader.load(store, assetId) },
                "post-invalidate request must start a fresh decode",
            )
            assertEquals(2, store.loadImageCalls, "post-invalidate request must not join the stale decode")
            staleGate.complete(Unit)
            assertSame(staleBitmap, withTimeout(5_000) { staleRequest.await() })
            assertSame(freshBitmap, loader.load(store, assetId), "stale decode completion must not drop the fresh cache entry")
            assertEquals(2, store.loadImageCalls)
        }
}
