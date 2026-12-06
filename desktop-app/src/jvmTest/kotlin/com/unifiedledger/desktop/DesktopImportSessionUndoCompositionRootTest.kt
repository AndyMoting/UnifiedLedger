package com.unifiedledger.desktop

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.unifiedledger.application.ImportSessionUndoPreviewResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * D-372 batch 5 seamless-undo composition-root wiring (seam C1): the desktop root exposes the
 * complete whole-batch undo surface — the same-lease READ-ONLY preview use case, the claim-first
 * commit use case and the independent single-request UUIDv7 mint. This is a wiring smoke test;
 * behavior lives in the undo store and host suites.
 *
 * Two properties are load-bearing here and are pinned rather than trusted:
 * - the preview is really bound to this graph's database: a session that was never intaken answers
 *   the typed `SessionNotFound` shape instead of throwing;
 * - the request id is a fresh UUIDv7 per explicit authorization, distinct across two calls.
 */
class DesktopImportSessionUndoCompositionRootTest {
    private val uuidV7 = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-7[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")

    @Test
    fun facadeExposesTheCompleteWholeBatchUndoSurface() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            val facade = buildLedgerGraph(driver, createSchema = true).facade
            assertTrue(
                facade.importSessionUndoPreview != null,
                "the read-only preview use case must be wired",
            )
            assertTrue(
                facade.importSessionUndoCommit != null,
                "the claim-first commit use case must be wired",
            )
            assertTrue(
                facade.importSessionUndoRequestIdSource != null,
                "the independent single-request UUIDv7 mint must be wired",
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
                graph.facade.importSessionUndoPreview!!.execute(
                    graph.ledgerId,
                    "session-never-intaken",
                )
            val notFound = assertIs<ImportSessionUndoPreviewResult.SessionNotFound>(preview)
            assertEquals(graph.ledgerId, notFound.ledgerId)
            assertEquals("session-never-intaken", notFound.inputRef)
        } finally {
            driver.close()
        }
    }

    @Test
    fun eachAuthorizationMintsAFreshUuidV7RequestId() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        try {
            val facade = buildLedgerGraph(driver, createSchema = true).facade
            val first = facade.importSessionUndoRequestIdSource!!()
            val second = facade.importSessionUndoRequestIdSource!!()
            assertTrue(uuidV7.matches(first), "the undo request id must be a canonical UUIDv7: $first")
            assertTrue(uuidV7.matches(second), "the undo request id must be a canonical UUIDv7: $second")
            assertNotEquals(first, second, "each explicit authorization mints a fresh request id")
        } finally {
            driver.close()
        }
    }
}
