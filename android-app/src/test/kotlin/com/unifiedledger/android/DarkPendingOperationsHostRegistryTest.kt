package com.unifiedledger.android

import com.unifiedledger.ui.shell.DarkPendingOperationsHost
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * B1-C / M5-B: the process-scoped pending-operations host registry must hand every Activity the
 * exact same [DarkPendingOperationsHost] for the same process ledger holder, keep distinct holders
 * isolated, and clear all pending surfaces on an explicit restore commit.
 */
class DarkPendingOperationsHostRegistryTest {
    @Test
    fun hostForReturnsTheSameHostAcrossActivitiesForOneProcessHolder() {
        val firstActivityHolder = Any()
        val first: DarkPendingOperationsHost = DarkPendingOperationsHostRegistry.hostFor(firstActivityHolder)
        val second: DarkPendingOperationsHost = DarkPendingOperationsHostRegistry.hostFor(firstActivityHolder)
        assertSame(first, second)

        val otherActivityHolder = Any()
        val other: DarkPendingOperationsHost = DarkPendingOperationsHostRegistry.hostFor(otherActivityHolder)
        assertNotSame(first, other)
        assertFalse(first.hasPendingOperations())
        assertFalse(other.hasPendingOperations())
    }

    @Test
    fun clearKeepsTheSharedHostReusableForLaterActivities() {
        val holder = Any()
        val host = DarkPendingOperationsHostRegistry.hostFor(holder)
        DarkPendingOperationsHostRegistry.clear(holder)
        assertFalse(host.hasPendingOperations())
        assertSame(host, DarkPendingOperationsHostRegistry.hostFor(holder))
    }

    @Test
    fun mainActivitySharesOneHostPerProcessHolderAndClearsItOnRestoreCommit() {
        val activity =
            repositoryFile("android-app/src/main/kotlin/com/unifiedledger/android/MainActivity.kt")
                .toFile()
                .readText()
        assertTrue(activity.contains("internal object DarkPendingOperationsHostRegistry"))
        assertTrue(activity.contains("holder?.let(DarkPendingOperationsHostRegistry::hostFor)"))
        assertTrue(activity.contains("pendingOperationsHost = pendingOperationsHost,"))
        assertTrue(activity.contains("DarkPendingOperationsHostRegistry.clear(it)"))
        assertTrue(activity.contains("hosts[owner]?.clear()"))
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
