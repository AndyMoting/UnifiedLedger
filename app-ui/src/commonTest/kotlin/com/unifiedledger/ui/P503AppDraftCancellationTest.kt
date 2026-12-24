package com.unifiedledger.ui

import com.unifiedledger.domain.AccountId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class P503AppDraftCancellationTest {
    @Test
    fun cancellationDuringPrecisionLookupPropagatesInsteadOfBeingSwallowed(): Unit =
        runBlocking {
            val facade =
                minimalP503LedgerFacade(
                    catalogSnapshot = { throw CancellationException("cancelled during precision lookup") },
                )
            assertFailsWith<CancellationException> {
                runImportDraftLeaseSafely {
                    importDraftMixedPrecisionFromFacade(facade, AccountId("asset-payment"), null)
                }
            }
            // A non-cancellation failure still maps to the safe null outcome.
            assertNull(
                runImportDraftLeaseSafely<Int> {
                    throw IllegalStateException("ordinary failure")
                },
            )
        }
}
