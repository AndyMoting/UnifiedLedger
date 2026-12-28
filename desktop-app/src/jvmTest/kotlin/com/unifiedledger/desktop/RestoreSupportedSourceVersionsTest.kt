package com.unifiedledger.desktop

import com.unifiedledger.data.currentSupportedSchemaVersion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * D-372 batch 7 (v42): the restore whitelist must admit the immediately preceding schema version.
 *
 * `RestorePreflight` stamps `needsMigration = sourceVersion != currentVersion` and then types-rejects
 * any migrating source outside [RESTORE_SUPPORTED_SOURCE_VERSIONS], so raising the schema without
 * extending this explicit set silently strands every backup taken one release earlier -- the v41
 * decision-draft batch left v40 out, and a v40 backup was typed-rejected until the set was extended.
 * The set stays an EXPLICIT, hand-maintained list (the 06.C spec section 6.3 ruling; D-185 is the
 * precedent for extending it on every bump), never derived from the schema. This test pins the two
 * properties that keep it honest across a bump: the immediately preceding version is listed, and
 * nothing listed is at or beyond the current version -- the current version needs no migration and
 * passes through without consulting the set.
 */
class RestoreSupportedSourceVersionsTest {
    @Test
    fun theWhitelistAdmitsTheImmediatelyPrecedingVersionAndNothingNewer() {
        val current = currentSupportedSchemaVersion()

        assertTrue(
            RESTORE_SUPPORTED_SOURCE_VERSIONS.contains(current - 1),
            "the immediately preceding version must stay restorable through its own migration edge",
        )
        assertTrue(
            RESTORE_SUPPORTED_SOURCE_VERSIONS.all { it < current },
            "every whitelisted version precedes the current one; the current version passes without the set",
        )
        assertEquals(48L, current, "the current schema version must be v48 after the 47.sqm edge")
        // The concrete admission this batch owes: 47 is the version the v48 edge migrates.
        assertTrue(47L in RESTORE_SUPPORTED_SOURCE_VERSIONS, "the v47 backup the v48 edge migrates stays admitted")
        assertTrue(46L in RESTORE_SUPPORTED_SOURCE_VERSIONS, "the v46 backup the v47 edge migrates stays admitted")
        assertTrue(45L in RESTORE_SUPPORTED_SOURCE_VERSIONS, "the v45 backup the v46 edge migrates stays admitted")
        assertTrue(44L in RESTORE_SUPPORTED_SOURCE_VERSIONS, "the v44 backup the v45 edge migrates stays admitted")
        assertTrue(43L in RESTORE_SUPPORTED_SOURCE_VERSIONS, "the v43 backup the v44 edge migrates stays admitted")
        assertTrue(42L in RESTORE_SUPPORTED_SOURCE_VERSIONS, "the v42 backup the v43 edge migrates stays admitted")
        assertTrue(41L in RESTORE_SUPPORTED_SOURCE_VERSIONS, "the v41 backup the v42 edge migrates stays admitted")
    }
}
