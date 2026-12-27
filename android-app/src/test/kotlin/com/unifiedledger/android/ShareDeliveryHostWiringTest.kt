package com.unifiedledger.android

import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * P7-09 09.A delivery order (spec section 2.2; ACC-D-SHARE-01). The Activity is the host the
 * process-scoped channel asks about, so its lifecycle must report resumed/paused; without that the
 * channel keeps delivering to a previous instance whose composition is still subscribed, and an
 * accepted share renders nowhere. The pair needs a real Activity to execute, so it is pinned
 * structurally on the source (the `AppShortcutsTest` / `AndroidRestoreWiringTest` precedent).
 */
class ShareDeliveryHostWiringTest {
    @Test
    fun theActivityReportsItsResumedStateToTheProcessScopedChannel() {
        val activity =
            repositoryFile("android-app/src/main/kotlin/com/unifiedledger/android/MainActivity.kt")
                .toFile()
                .readText()
        assertTrue(activity.contains("override fun onResume()"), "the host must report a resume")
        assertTrue(
            activity.contains("ledgerProcessHolderFor(this)?.externalNavigationChannel?.onHostResumed(this)"),
            "onResume must activate this instance on the process-scoped channel",
        )
        assertTrue(activity.contains("override fun onPause()"), "the host must report a pause")
        assertTrue(
            activity.contains("ledgerProcessHolderFor(this)?.externalNavigationChannel?.onHostPaused(this)"),
            "onPause must deactivate this instance so a paused host can never take a request",
        )
    }

    @Test
    fun theCompositionRootBindsTheActivityAsTheInboundHostToken() {
        // P709SD-05: without this line the channel can never match a resumed token, every delivery
        // parks, and the whole suite would stay green — so pin the wiring itself.
        val root =
            repositoryFile("android-app/src/main/kotlin/com/unifiedledger/android/MainActivity.kt")
                .toFile()
                .readLines()
                .map { it.trim() }
                .filterNot { it.startsWith("//") }
        assertTrue(
            root.any { it == "inboundHostToken = this@MainActivity," },
            "the Android root must bind the Activity as the inbound host token",
        )
    }

    @Test
    fun theCompositionBindsAndUnbindsTheSameHostToken() {
        // P709SD2-06: the actual bind point is the dark shell's external-navigation effects, one
        // level below MainActivity. Passing a null token there would park every delivery silently
        // while the rest of the suite stayed green.
        val composition =
            repositoryFile("app-ui/src/commonMain/kotlin/com/unifiedledger/ui/shell/DarkShellExternalNavigationEffects.kt")
                .toFile()
                .readLines()
                .map { it.trim() }
                .filterNot { it.startsWith("//") || it.startsWith("*") || it.startsWith("/*") }
        assertTrue(
            composition.any { it.startsWith("externalNavigationChannel?.subscribe(inboundHostToken) { request ->") },
            "the dark shell must bind the inbound host token it was given",
        )
        // ACC-D-SHARE-02: disposing the composition unbinds BOTH the request and the refusal binding,
        // so this pins the two statements rather than the old one-liner.
        assertTrue(
            composition.any { it == "externalNavigationChannel?.subscribe(inboundHostToken, null)" },
            "disposing the composition must unbind the request binding of that same token",
        )
        assertTrue(
            composition.any { it == "externalNavigationChannel?.subscribeShareRejections(inboundHostToken, null)" },
            "disposing the composition must unbind the refusal binding too (otherwise a dead host keeps it)",
        )
    }

    @Test
    fun theCompositionRendersARefusalAsASiblingOfEverySurface() {
        // ACC-D-SHARE-02: a refusal has no pending slot to land in, and the shell Busy field exists
        // only on slot surfaces. Rendering it in a sibling overlay of the surface content is what
        // makes it visible on the read-only detail / recycle bin / failure pages too, so pin both
        // the binding and the render seam's position in the dark shell.
        val effects =
            repositoryFile("app-ui/src/commonMain/kotlin/com/unifiedledger/ui/shell/DarkShellExternalNavigationEffects.kt")
                .toFile()
                .readText()
        assertTrue(
            effects.contains("externalNavigationChannel?.subscribeShareRejections(inboundHostToken) { reason ->"),
            "the dark shell must bind the refusal channel to the same host token",
        )
        assertTrue(
            effects.contains("latestShareRejectionChange.value(reason)"),
            "the refusal must land the host-level notice",
        )
        val banners =
            repositoryFile("app-ui/src/commonMain/kotlin/com/unifiedledger/ui/shell/DarkShellBanners.kt")
                .toFile()
                .readText()
        assertTrue(
            banners.contains("shareRejection?.let { reason ->"),
            "the notice must be rendered (a stored-but-never-shown value is the silent drop again)",
        )
        assertTrue(
            banners.contains("DarkShareRejectionBanner("),
            "the rendered notice must be the shared share-rejection banner",
        )
        val content =
            repositoryFile("app-ui/src/commonMain/kotlin/com/unifiedledger/ui/shell/DarkShellMainContent.kt")
                .toFile()
                .readText()
        assertTrue(
            content.contains("shareRejection = shareRejection,"),
            "the shell must hand the stored refusal to the banner overlay",
        )
        val swipeHost =
            repositoryFile("app-ui/src/commonMain/kotlin/com/unifiedledger/ui/shell/DarkShellSwipeVoidHost.kt")
                .toFile()
                .readText()
        assertTrue(
            swipeHost.contains("DarkLedgerShellBanners(") && swipeHost.contains("shareRejection = shareRejection,"),
            "the banner host must forward the stored refusal to DarkLedgerShellBanners",
        )
        val branchAt = content.indexOf("if (showMine) {")
        assertTrue(branchAt >= 0, "the shell must keep the mine/other surface if/else branch")
        val elseAt = content.indexOf("} else {", branchAt)
        assertTrue(elseAt > branchAt, "the shell must keep the mine/other surface if/else branch")
        val elseOpen = content.indexOf('{', elseAt)
        val elseClose = matchingBrace(content, elseOpen)
        assertTrue(elseClose > elseOpen, "the else branch must be a balanced block")
        val mineSurfaceAt = content.indexOf("DarkShellMineScreenHost(", branchAt)
        assertTrue(
            mineSurfaceAt in (branchAt + 1) until elseAt,
            "the mine surface must sit inside the if branch",
        )
        val contentAt = content.indexOf("DarkLedgerShellMainContent(", elseOpen)
        assertTrue(
            contentAt in (elseOpen + 1) until elseClose,
            "the non-mine surface must sit inside the else branch",
        )
        val bannersAt = content.indexOf("DarkShellSwipeBannersHost(")
        assertTrue(bannersAt >= 0, "the banner overlay host must exist")
        assertTrue(
            bannersAt > elseClose,
            "the banner overlay must be composed after the entire if/else block, outside both surface branches",
        )
    }

    @Test
    fun theRefusalBranchRunsInsideTheNullRequestBranch() {
        // ACC-D-SHARE-02: a check that only greps for the notify call would still pass if the call had
        // drifted BELOW the branch's `return` (dead code). So bound the region at the branch's own
        // `return` and require both the probe and the notify inside it. This proves SOURCE ORDER inside
        // the null branch, not reachability: a probe+notify pair moved together into a nested branch
        // would still pass.
        val activity =
            repositoryFile("android-app/src/main/kotlin/com/unifiedledger/android/MainActivity.kt")
                .toFile()
                .readText()
        val branchStart = activity.indexOf("if (request == null) {")
        assertTrue(branchStart >= 0, "the null branch must exist")
        // Bound at the branch's OWN `return` (a statement at this indentation), not at the accepted
        // path further down: a notify moved BELOW that return is dead code and must fail here.
        val branchReturn = activity.indexOf("            return", branchStart)
        assertTrue(branchReturn > branchStart, "the null branch must end with an indented return")
        val probeAt = activity.indexOf("rejectionFor(snapshot)?.let { rejection ->", branchStart)
        val notifyAt = activity.indexOf("notifyShareRejection(rejection.toShareRejectionReason())", branchStart)
        assertTrue(probeAt in (branchStart + 1) until branchReturn, "the refusal probe must run before the branch returns")
        assertTrue(notifyAt in (branchStart + 1) until branchReturn, "the refusal must notify before the branch returns")
    }

    @Test
    fun theActivitySurfacesARefusedShareInsteadOfReturningSilently() {
        // ACC-D-SHARE-02: the refusal branch must actually report; a bare `return` here is the silent
        // drop, and no other assertion would notice it (the whole suite stays green without this).
        val activity =
            repositoryFile("android-app/src/main/kotlin/com/unifiedledger/android/MainActivity.kt")
                .toFile()
                .readText()
        assertTrue(
            activity.contains("rejectionFor(snapshot)?.let { rejection ->"),
            "the Activity must ask the intake for the typed refusal it just declined to deliver",
        )
        assertTrue(
            activity.contains("notifyShareRejection(rejection.toShareRejectionReason())"),
            "the refusal must reach the process-scoped channel, which shows it on the resumed host",
        )
        assertTrue(
            activity.contains("entry.inboundRejected kind="),
            "the refusal must be traceable in the startup trace",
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

    private fun matchingBrace(
        source: String,
        openAt: Int,
    ): Int {
        assertTrue(openAt in source.indices && source[openAt] == '{', "expected an opening brace")
        var depth = 0
        var index = openAt
        while (index < source.length) {
            when (source[index]) {
                '{' -> depth += 1
                '}' -> {
                    depth -= 1
                    if (depth == 0) return index
                }
                '"' -> {
                    index += 1
                    while (index < source.length && source[index] != '"') {
                        if (source[index] == '\\') index += 1
                        index += 1
                    }
                }
                '\'' -> {
                    index += 1
                    while (index < source.length && source[index] != '\'') {
                        if (source[index] == '\\') index += 1
                        index += 1
                    }
                }
                '/' -> {
                    when (source.getOrNull(index + 1)) {
                        '/' -> {
                            val newline = source.indexOf('\n', index + 2)
                            index = if (newline < 0) source.length else newline
                        }
                        '*' -> {
                            val end = source.indexOf("*/", index + 2)
                            index = if (end < 0) source.length else end + 1
                        }
                    }
                }
            }
            index += 1
        }
        return -1
    }
}
