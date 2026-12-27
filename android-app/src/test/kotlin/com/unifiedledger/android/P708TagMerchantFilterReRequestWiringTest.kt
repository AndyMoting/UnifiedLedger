package com.unifiedledger.android

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * SOURCE-LEVEL PIN for the catalog-command -> month-view refresh seam (D-238 vector A07, spec
 * section 5.5 row 1), retargeted on the DarkLedgerShell. This is NOT behavioural evidence: it
 * proves the wiring exists and has the expected shape, on the real `ui/shell/` files that
 * implement it now that the legacy host composition is retired:
 *
 * - the dark shell gateways report a catalog-command write success only under the
 *   `Accepted || NoChange` gate (`LedgerLeaseDarkTagMerchantGateway.runCatalogCommand`);
 * - the tag/merchant catalog tab triggers the host catalog-changed callback only under the
 *   `Accepted` gate (`DarkTagMerchantCatalogTab`);
 * - the Mine host turns that catalog-changed callback into a ledger data-version bump
 *   (`DarkShellMineHost.onCatalogChanged = { incrementDataVersion() }`), and the shell's
 *   `incrementDataVersion` is what the ledger month surface keys its refresh on.
 *
 * P8-02 i2a retired the loaded-filter re-request this file also pinned: the tag/merchant filter
 * surface moved into the search result face, so `FILTER_RE_REQUEST_CALL` and the assertion that a
 * rename re-requests the loaded filter page went with it. The class name is kept so the historical
 * decision record that names this path still resolves.
 *
 * The comparisons are line-based on purpose: the file is read, newline-normalised, split into
 * lines, and each line is `trim()`ed before an exact whole-line comparison, so the verdict is
 * identical on the CRLF working tree and on the LF blob.
 */
class P708TagMerchantFilterReRequestWiringTest {
    @Test
    fun theMonthViewRefreshLivesInsideTheSameRefreshFunctionBody() {
        val lines = trimmedLines(MINE_HOST)
        val definition = lines.indexOfFirst { it == REFRESH_FUNCTION_DEFINITION }
        assertTrue(
            definition >= 0,
            "the catalog-changed data-version refresh function must still be declared in the Mine host",
        )
        val body = functionBodySpan(lines, definition)
        assertTrue(
            body.any { it == DATA_VERSION_INCREMENT_CALL },
            "the data-version bump must live inside the same refresh function body that the catalog-changed callback invokes",
        )
        assertTrue(
            lines.contains(CATALOG_CHANGED_WIRING),
            "the Mine host must wire the catalog-changed callback to the data-version refresh",
        )
        val shellLines = trimmedLines(SHELL)
        assertTrue(
            shellLines.contains(DATA_VERSION_INCREMENT_DEFINITION),
            "the shell must own the data version the ledger month surface keys its refresh on",
        )
    }

    @Test
    fun theRefreshFunctionIsInvokedFromExactlyTheTwoCatalogCommandLandings() {
        val lines = trimmedLines(TAG_MERCHANT_GATEWAY)
        val definition = lines.indexOfFirst { it == CATALOG_COMMAND_DEFINITION }
        assertTrue(
            definition >= 0,
            "the catalog-command gateway function must still be declared in the shell tag/merchant gateway",
        )
        val body = functionBodySpan(lines, definition)
        assertEquals(
            1,
            body.count { it == WRITE_SUCCESS_CALL },
            "the catalog-command write success must be reported once, from the determinate-success gate",
        )
        val callIndex = (definition until lines.size).first { lines[it] == WRITE_SUCCESS_CALL }
        assertTrue(
            callIndex >= GATE_SEQUENCE.size,
            "the write-success call must have the Accepted || NoChange gate directly above it",
        )
        assertEquals(
            GATE_SEQUENCE,
            lines.subList(callIndex - GATE_SEQUENCE.size, callIndex),
            "the write-success notification must sit directly inside the Accepted || NoChange gate",
        )
    }

    @Test
    fun everyRefreshCallSitsInsideTheAcceptedOrNoChangeGate() {
        val lines = trimmedLines(TAG_MERCHANT_CATALOG_TAB)
        val callSites = lines.withIndex().filter { (_, line) -> line.contains(CATALOG_CHANGED_CALL) }
        assertTrue(
            callSites.isNotEmpty(),
            "there must be at least one catalog-changed call to check",
        )
        for ((index, _) in callSites) {
            val gateWindow = lines.subList(maxOf(0, index - GATE_LOOKBACK_LINES), index + 1)
            assertTrue(
                gateWindow.any { it.contains(ACCEPTED_GATE) },
                "each catalog-tab catalog-changed call must sit inside the Accepted gate",
            )
        }
    }

    /**
     * Reads a repository-relative production file and returns its lines with `trim()` applied,
     * after normalising both CRLF and lone CR to LF so the comparison is checkout-independent.
     */
    private fun trimmedLines(relative: String): List<String> =
        repositoryFile(relative)
            .toFile()
            .readText()
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .split("\n")
            .map { it.trim() }

    /**
     * Returns the lines of the function body declared at [definitionIndex], closed by brace
     * balance (`{` adds one, `}` removes one) from the declaration's opening brace onward. A
     * never-balancing body is a hard error rather than a silently truncated span.
     */
    private fun functionBodySpan(
        lines: List<String>,
        definitionIndex: Int,
    ): List<String> {
        var start = definitionIndex
        while (start < lines.size && '{' !in lines[start]) start++
        if (start >= lines.size) error("the function declaration's opening brace was not found")
        var depth = 0
        var index = start
        while (index < lines.size) {
            val line = lines[index]
            depth += line.count { it == '{' } - line.count { it == '}' }
            index++
            if (depth == 0) return lines.subList(definitionIndex, index)
        }
        error("the refresh function body's braces never balance")
    }

    /**
     * Resolves a path relative to the repository root by walking up from the test working directory
     * to the settings file (the `AndroidRestoreWiringTest` precedent).
     */
    private fun repositoryFile(relative: String): Path {
        var candidate = Path.of(System.getProperty("user.dir"))
        repeat(8) {
            if (Files.isRegularFile(candidate.resolve("settings.gradle.kts"))) return candidate.resolve(relative)
            candidate = candidate.parent ?: error("repository root not found")
        }
        error("repository root not found")
    }

    private companion object {
        private const val MINE_HOST = "app-ui/src/commonMain/kotlin/com/unifiedledger/ui/shell/DarkShellMineHost.kt"

        private const val SHELL = "app-ui/src/commonMain/kotlin/com/unifiedledger/ui/shell/DarkLedgerShell.kt"

        private const val TAG_MERCHANT_GATEWAY =
            "app-ui/src/commonMain/kotlin/com/unifiedledger/ui/shell/LedgerLeaseDarkTagMerchantGateway.kt"

        private const val TAG_MERCHANT_CATALOG_TAB =
            "app-ui/src/commonMain/kotlin/com/unifiedledger/ui/shell/DarkTagMerchantCatalogTab.kt"

        private const val REFRESH_FUNCTION_DEFINITION = "fun incrementDataVersion() {"

        private const val DATA_VERSION_INCREMENT_CALL = "latestIncrementDataVersion.value()"

        private const val CATALOG_CHANGED_WIRING = "onCatalogChanged = { incrementDataVersion() },"

        private const val DATA_VERSION_INCREMENT_DEFINITION = "val incrementDataVersion: () -> Unit = { dataVersion += 1 }"

        private const val CATALOG_COMMAND_DEFINITION = "private suspend fun runCatalogCommand("

        private const val WRITE_SUCCESS_CALL = "onWriteSuccess()"

        private const val CATALOG_CHANGED_CALL = "onCatalogChanged()"

        private const val ACCEPTED_GATE = "DarkTagMerchantCommandOutcome.Accepted"

        private const val GATE_LOOKBACK_LINES = 3

        private val GATE_SEQUENCE =
            listOf(
                "if (",
                "result is DarkTagMerchantCommandOutcome.Accepted ||",
                "result is DarkTagMerchantCommandOutcome.NoChange",
                ") {",
            )
    }
}
