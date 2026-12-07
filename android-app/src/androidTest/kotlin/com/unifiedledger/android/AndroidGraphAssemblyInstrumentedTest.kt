package com.unifiedledger.android

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.unifiedledger.data.createAndroidLedgerDatabase
import com.unifiedledger.ui.ImportFilePickResultChannel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/**
 * Executable evidence for the Android composition root: this test calls the REAL
 * [buildLedgerGraph] (the same function the production startup open calls) over a real
 * [createAndroidLedgerDatabase] handle, instead of pinning the assembler's source text like the
 * host unit tests do.
 *
 * What it proves end to end:
 * - the graph assembles over the production platform handle (a throw mid-assembly fails here, not
 *   at first user action);
 * - the catalog bootstrap inside [buildLedgerGraph] really wrote the seed rows into THIS handle's
 *   database (the count reads the same connection the graph received);
 * - the facade, the catalog session and the wired use-case surfaces are present and usable;
 * - the graph's `close` releases the handle, and the temporary database is deleted afterwards so
 *   no device residue is left.
 *
 * No Activity is involved: the import pick port is the real production class with inert closures
 * (it never launches SAF and never delivers an Activity Result), and the result channel is a plain
 * app-ui value type, so this runs under plain instrumentation with the app's application context.
 * All names, ids and counts are synthetic.
 */
@RunWith(AndroidJUnit4::class)
class AndroidGraphAssemblyInstrumentedTest {
    private val context: Context = ApplicationProvider.getApplicationContext<Context>()
    private val databaseName = "graph-assembly-${UUID.randomUUID()}.db"

    @After
    fun deleteTheTemporaryDatabase() {
        // Safety net for a failure before the test body's own `finally` (an interrupted run must
        // not leave the per-run database behind on the device).
        context.deleteDatabase(databaseName)
    }

    @Test
    fun theRealCompositionRootAssemblesAUsableGraphOverThePlatformHandle() {
        // A leftover file from an interrupted earlier run must never leak rows into this fixture.
        context.deleteDatabase(databaseName)
        val handle = createAndroidLedgerDatabase(context, databaseName)
        var graph: CloseableLedgerGraph? = null
        try {
            // THE production assembler, with snapshot/share/template left at their null defaults
            // exactly as a test graph build omits those surfaces.
            graph = buildLedgerGraph(handle, minimalImportPickPort(), ImportFilePickResultChannel())
            val built = requireNotNull(graph) { "the real buildLedgerGraph must return a graph" }

            // The facade is assembled over the fixed product ledger identity and carries the
            // catalog the assembler bootstrapped into this handle.
            assertEquals(PRODUCT_LEDGER_ID, built.facade.ledgerId.value)
            assertTrue(
                "the facade must carry the bootstrapped catalog",
                built.facade.catalog.accounts
                    .isNotEmpty(),
            )
            // The facade is READABLE, not merely non-null: this executes its snapshot query over
            // the same store the assembler bootstrapped into the handle.
            requireNotNull(built.facade.catalogSnapshot()) { "the facade catalog snapshot must be readable" }

            // The catalog bootstrap ran against the handle the graph received: both the raw count
            // and the version row read back from the graph's own database, not from a fixture.
            val catalogAccounts =
                handle.database.ledgerQueries
                    .countCatalogAccounts(PRODUCT_LEDGER_ID)
                    .executeAsOne()
            assertTrue(
                "the catalog bootstrap must persist managed accounts, found $catalogAccounts",
                catalogAccounts > 0L,
            )
            assertEquals(
                1L,
                handle.database.ledgerQueries
                    .countCatalogVersions(PRODUCT_LEDGER_ID)
                    .executeAsOne(),
            )

            // The catalog session and the wired use-case surfaces are real members of the graph.
            val session = requireNotNull(built.catalogSession) { "the catalog session must be assembled" }
            assertEquals(PRODUCT_LEDGER_ID, session.ledgerId.value)
            assertTrue(
                "the catalog session must expose the bootstrapped catalog",
                session.authority.catalog.accounts
                    .isNotEmpty(),
            )
            assertNotNull("the catalog command surface must be wired", built.catalogCommands)
            assertNotNull("the reconciliation read face must be wired", built.accountReconciliationRead)
            assertNotNull("the search-page use case must be wired", built.querySearchPage)
            assertNotNull("the batch undo preview must be wired", built.facade.importSessionUndoPreview)
            assertNotNull("the batch undo commit must be wired", built.facade.importSessionUndoCommit)

            // `close` is handle::close; a throw here fails the test. The second close proves the
            // handle stays closable after the graph released it (driver close is idempotent).
            built.close()
            handle.close()
        } finally {
            runCatching { graph?.close() }
            runCatching { handle.close() }
            val removed = context.deleteDatabase(databaseName)
            // Only assert cleanup when the graph actually assembled; on an earlier failure the
            // original exception must surface unmasked.
            if (graph != null) {
                assertTrue("the temporary graph database must be removed", removed)
            }
        }
    }

    /**
     * The production pick port over inert closures: it can never launch the SAF picker nor deliver
     * an Activity Result, which is exactly the "no Activity" seam this assembly test needs. The
     * graph wires it into the facade as `importFilePickPort`.
     */
    private fun minimalImportPickPort(): AndroidImportFilePickPort<Uri> =
        AndroidImportFilePickPort<Uri>(
            launchOpenDocument = { },
            resolveMetadata = { PickedSafFileMetadata("graph-assembly.csv", null) },
            openInputStream = { null },
            onResult = { },
        )
}
