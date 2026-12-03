package com.unifiedledger.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * D-372 batch 4: the route-replacement formal id source mints exactly one version id, one
 * posting-set id and exactly two posting ids per call — four RFC 9562 UUIDv7 values, never the
 * import-confirm family's six-id shape and never a request id.
 */
class UuidV7ImportRouteReplacementIdSourceTest {
    // Duplicates the file-private uuidV7 regex and generator(seed) of the correction id source
    // test: both are private to that file, so reuse would require widening its visibility.
    private val uuidV7 = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")

    private fun generator(seed: Int): UuidV7Generator {
        var counter = seed
        return UuidV7Generator(
            randomBytes = { count -> ByteArray(count) { index -> (counter++).toByte() } },
            timestampMillis = { 1_700_000_000_000L },
        )
    }

    @Test
    fun nextMintsOneVersionOnePostingSetAndExactlyTwoPostings() {
        val ids = UuidV7ImportRouteReplacementIdSource(generator(1)).next()
        assertEquals(2, ids.postingIds.size, "the replacement posting set has exactly two legs")
        val all =
            listOf(
                ids.versionId.value,
                ids.postingSetId.value,
            ) + ids.postingIds.map { it.value }
        assertEquals(4, all.size)
        assertEquals(4, all.toSet().size, "all four formal ids are distinct: $all")
        all.forEach { assertTrue(uuidV7.matches(it), "not a uuidv7: $it") }
    }

    @Test
    fun oneCallConsumesExactlyFourUuidV7Mints() {
        var mints = 0
        var counter = 7
        val source =
            UuidV7ImportRouteReplacementIdSource(
                UuidV7Generator(
                    randomBytes = { count ->
                        mints++
                        ByteArray(count) { index -> (counter++).toByte() }
                    },
                    timestampMillis = { 1_700_000_000_000L },
                ),
            )
        source.next()
        assertEquals(4, mints, "one allocation mints version + posting set + two postings only")
    }

    @Test
    fun consecutiveCallsMintFreshIds() {
        val source = UuidV7ImportRouteReplacementIdSource(generator(11))
        val first = source.next()
        val second = source.next()
        assertNotEquals(first.versionId, second.versionId)
        assertNotEquals(first.postingSetId, second.postingSetId)
        assertNotEquals(first.postingIds, second.postingIds)
    }
}
