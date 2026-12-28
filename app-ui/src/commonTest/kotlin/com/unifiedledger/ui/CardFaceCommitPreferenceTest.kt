package com.unifiedledger.ui

import kotlin.test.Test
import kotlin.test.assertEquals

/** Tri-state card-face commit helper: authoritative read-back and verified rollback. */
class CardFaceCommitPreferenceTest {
    @Test
    fun commitHelperReturnsConfirmedSuccessRolledBackAndUncertain() {
        var stored: String? = "old"
        val read = { stored }
        val success =
            commitCardFacePreference(
                encoded = "new",
                readStored = read,
                writeStored = { next ->
                    stored = next
                    true
                },
            )
        assertEquals(CardFaceCommitOutcome.ConfirmedSuccess, success)
        assertEquals("new", stored)

        // Write reports success but authoritative storage still holds the old value -> rollback.
        stored = "old"
        val claimedUnwritten =
            commitCardFacePreference(
                encoded = "new",
                readStored = read,
                writeStored = { _ -> true },
            )
        assertEquals(CardFaceCommitOutcome.ConfirmedRolledBack, claimedUnwritten)
        assertEquals("old", stored)

        // Write lands a torn value and the rollback write fails -> Uncertain.
        stored = "old"
        val uncertain =
            commitCardFacePreference(
                encoded = "new",
                readStored = read,
                writeStored = { next ->
                    if (next == "new") {
                        stored = "torn"
                        true
                    } else {
                        error("rollback failed")
                    }
                },
            )
        assertEquals(CardFaceCommitOutcome.Uncertain, uncertain)
        assertEquals("torn", stored)

        // Rollback that cannot be verified against storage is also Uncertain.
        stored = "old"
        val unverifiableRollback =
            commitCardFacePreference(
                encoded = "new",
                readStored = read,
                writeStored = { next ->
                    if (next == "new") {
                        stored = "torn"
                        true
                    } else {
                        stored = "torn"
                        true
                    }
                },
            )
        assertEquals(CardFaceCommitOutcome.Uncertain, unverifiableRollback)
        assertEquals(
            CardFaceCommitOutcome.Uncertain,
            commitCardFacePreference(
                encoded = "new",
                readStored = { error("unreadable") },
                writeStored = { true },
            ),
        )
    }
}
