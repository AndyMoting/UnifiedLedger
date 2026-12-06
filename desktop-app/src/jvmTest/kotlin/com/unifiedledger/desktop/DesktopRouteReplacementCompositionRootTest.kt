package com.unifiedledger.desktop

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.application.ImportRequestId
import com.unifiedledger.application.ImportRequestIdentity
import com.unifiedledger.application.ImportRouteReplacementCommitResolution
import com.unifiedledger.application.ImportRouteReplacementPreviewResult
import com.unifiedledger.application.ImportRouteReplacementRequest
import com.unifiedledger.application.ImportRouteReplacementTarget
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.TransactionId
import com.unifiedledger.domain.TransactionVersionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * D-372 batch 4 composition-root wiring: the desktop root exposes the complete route-replacement
 * surface — the task-4 READ-ONLY preview port, the claim-first `route_replace` commit use case, its
 * one-allocation formal id mint, the independent single-request UUIDv7 mint and the standalone
 * read-only lost-commit resolver. This is a wiring smoke test; behavior lives in the owners' own
 * suites.
 *
 * Three properties are load-bearing here and are pinned rather than trusted:
 * - the request id and the formal version/posting ids come from two INDEPENDENT UUIDv7 mints
 *   (one request string, exactly four formal ids: version + posting set + two postings);
 * - the preview port is really bound to this graph's database: a transaction with no import
 *   creation lineage answers the typed `NotOffered` shape instead of throwing;
 * - the standalone resolver is bound to the same database: an unoccupied command key
 *   answers the typed `Absent` shape without invoking any write port.
 */
class DesktopRouteReplacementCompositionRootTest {
    private val uuidV7 = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")

    @Test
    fun facadeExposesTheCompleteRouteReplacementSurface() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            val facade = buildLedgerGraph(driver, createSchema = true).facade
            assertTrue(facade.importRouteReplacementPreview != null, "the read-only preview port must be wired")
            assertTrue(facade.replaceImportRoute != null, "the claim-first commit use case must be wired")
            assertTrue(facade.importRouteReplacementIdSource != null, "the four-id formal mint must be wired")
            assertTrue(
                facade.importRouteReplacementRequestIdSource != null,
                "the independent single-request UUIDv7 mint must be wired",
            )
            assertTrue(
                facade.resolveRouteReplacementCommitStatus != null,
                "the standalone read-only lost-commit resolver must be wired",
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun requestAndFormalIdsComeFromIndependentUuidV7Mints() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            val facade = buildLedgerGraph(driver, createSchema = true).facade
            val requestId = facade.importRouteReplacementRequestIdSource!!()
            assertTrue(uuidV7.matches(requestId), "the request id must be a canonical UUIDv7: $requestId")
            val ids = facade.importRouteReplacementIdSource!!.next()
            assertEquals(2, ids.postingIds.size, "the replacement posting set has exactly two legs")
            val formalIds =
                listOf(
                    ids.versionId.value,
                    ids.postingSetId.value,
                ) + ids.postingIds.map { it.value }
            assertEquals(4, formalIds.size)
            assertEquals(4, formalIds.toSet().size, "the four formal ids are distinct: $formalIds")
            formalIds.forEach { assertTrue(uuidV7.matches(it), "not a uuidv7: $it") }
            assertTrue(requestId !in formalIds, "the request id is never a formal id")
            assertNotEquals(
                requestId,
                facade.importRouteReplacementRequestIdSource!!(),
                "each explicit confirmation mints a fresh request id",
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun resolverReadsThisGraphsDatabaseAndAnswersAbsentForAMissingRequest() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            val graph = buildLedgerGraph(driver, createSchema = true)
            val requestId = ImportRequestId("request-never-committed")
            val request =
                ImportRouteReplacementRequest(
                    identity = ImportRequestIdentity(graph.ledgerId, requestId),
                    candidateId = ImportCandidateId("candidate-never-committed"),
                    expectedContentHash = "content-hash-never-committed",
                    expectedLatestRouteSequence = 0,
                    expectedCurrentVersionId = TransactionVersionId("version-never-committed"),
                    target =
                        ImportRouteReplacementTarget.CompleteOwnTransfer(
                            fromAccountId = graph.paymentAccountId,
                            toAccountId = AccountId("account-never-committed"),
                        ),
                    createdAt = graph.ledgerClock.now().toString(),
                )
            val resolution =
                graph.facade.resolveRouteReplacementCommitStatus!!
                    .resolve(request)
            assertTrue(
                resolution is ImportRouteReplacementCommitResolution.Absent,
                "an unoccupied command key must answer Absent, was $resolution",
            )
        } finally {
            driver.close()
        }
    }

    @Test
    fun previewPortReadsThisGraphsDatabase() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            val graph = buildLedgerGraph(driver, createSchema = true)
            val preview =
                graph.facade.importRouteReplacementPreview!!.preview(
                    graph.ledgerId,
                    TransactionId("transaction-not-import-created"),
                )
            assertTrue(
                preview is ImportRouteReplacementPreviewResult.NotOffered,
                "a transaction with no import creation lineage must be NotOffered, was $preview",
            )
        } finally {
            driver.close()
        }
    }
}
