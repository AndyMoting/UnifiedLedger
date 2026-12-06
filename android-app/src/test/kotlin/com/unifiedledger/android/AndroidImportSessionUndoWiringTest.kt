package com.unifiedledger.android

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * D-372 batch 5 seamless-undo composition-root wiring (seam C1) on the Android root.
 *
 * SOURCE-LEVEL PIN, not behavioural evidence: the graph is a private function of `App.kt`, so a
 * plain JVM test cannot construct it (the `P708TagMerchantFilterReRequestWiringTest` /
 * `ShareDeliveryHostWiringTest` precedent). What is pinned is the shape the host's undo gate reads:
 * the whole-batch undo store is built over the handle's connection with the batch-3 refund
 * dependency adapter, the preview and commit use cases plus the two independent id mints exist, and
 * the facade receives all three undo entries — without which `LedgerSurfaces.importSessionUndo`
 * stays false and the entry is hidden.
 *
 * Runtime behaviour (preview port reading this graph's database, request-id freshness) is pinned
 * by `DesktopImportSessionUndoCompositionRootTest`, which can build the desktop graph; the Android
 * graph shares the same construction.
 */
class AndroidImportSessionUndoWiringTest {
    @Test
    fun theAndroidRootWiresTheWholeBatchUndoSurface() {
        val source =
            repositoryFile("android-app/src/main/kotlin/com/unifiedledger/android/App.kt")
                .toFile()
                .readText()
        val lines = source.replace("\r\n", "\n").split("\n").map { it.trim() }

        assertTrue(
            lines.any {
                it == "importSessionUndoPreview = previewImportSessionUndo,"
            },
            "the facade preview entry must be wired",
        )
        assertTrue(
            lines.any {
                it == "importSessionUndoCommit = executeImportSessionUndo,"
            },
            "the facade commit entry must be wired",
        )
        assertTrue(
            lines.any {
                it == "importSessionUndoRequestIdSource = { importSessionUndoRequestIdGenerator.next() },"
            },
            "the facade request-id entry must be wired",
        )
        assertTrue(
            source.contains("sessionUndoRefundDependencyReader(SqlDelightEffectiveRefunds(database))"),
            "the undo store must take the batch-3 refund relation through the adapter",
        )
        assertTrue(
            source.contains("PreviewImportSessionUndo(importSessionUndoStore)"),
            "the preview use case must wrap the store",
        )
        assertTrue(
            source.contains("ExecuteImportSessionUndo(importSessionUndoStore, importSessionUndoIdSource)"),
            "the commit use case must wrap the store and the void-id mint",
        )
        assertTrue(
            source.contains("ImportSessionUndoIdSource { count ->"),
            "the per-member void ids must come from the root's own UUIDv7 mint",
        )
        assertTrue(
            source.contains("UuidV7Generator(::secureRandomBytes)"),
            "the id mints must be UUIDv7 generators",
        )
    }

    private fun repositoryFile(relative: String): Path {
        var candidate = Path.of(System.getProperty("user.dir"))
        repeat(8) {
            if (Files.isRegularFile(candidate.resolve("settings.gradle.kts"))) return candidate.resolve(relative)
            candidate = candidate.parent ?: error("repository root not found")
        }
        error("repository root not found")
    }
}
