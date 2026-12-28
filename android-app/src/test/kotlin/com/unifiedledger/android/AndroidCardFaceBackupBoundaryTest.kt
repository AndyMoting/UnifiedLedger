package com.unifiedledger.android

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Android card-face images and recrop sources must stay out of Android backup/transfer. */
class AndroidCardFaceBackupBoundaryTest {
    private fun repositoryFile(path: String): Path {
        var dir: Path? = Path.of("").toAbsolutePath()
        while (dir != null) {
            val candidate = dir.resolve(path)
            if (Files.exists(candidate)) return candidate
            dir = dir.parent
        }
        error("repository file not found: $path")
    }

    @Test
    fun cardFaceStoreRootUsesNoBackupFilesDirForFacesAndRecropSources() {
        val source = repositoryFile("android-app/src/main/kotlin/com/unifiedledger/android/AndroidCardFaceImageStore.kt")
        val text = Files.readString(source)
        assertTrue(
            text.contains("File(appContext.noBackupFilesDir, \"card_faces\")"),
            "card face assets and staged sources must live under noBackupFilesDir",
        )
        assertFalse(
            text.contains("appContext.filesDir"),
            "no card face or recrop source may live under backup-eligible filesDir",
        )
        assertTrue(text.contains("private val sourceDir = File(rootDir, \"source\")"))
        assertTrue(text.contains("\$assetId.src"), "uncropped recrop sources live under sourceDir")
    }

    @Test
    fun cardFaceStoreCleansTemporaryStagingAndTracksCropMetadata() {
        val source = repositoryFile("android-app/src/main/kotlin/com/unifiedledger/android/AndroidCardFaceImageStore.kt")
        val text = Files.readString(source)
        assertTrue(text.contains("cleanupStaleStagingFiles()"), "store init must clean leftover .tmp staging files")
        assertTrue(text.contains("runOwnedImport"), "cancelled imports must clean their staged files")
        assertTrue(text.contains("NonCancellable"), "cancellation cleanup must run under NonCancellable")
        assertTrue(text.contains("override suspend fun verifyCandidate"), "cutover must full-decode the candidate on IO")
        assertTrue(text.contains("override fun cropMetadata"), "normalized crop metadata must persist with the asset")
    }
}
