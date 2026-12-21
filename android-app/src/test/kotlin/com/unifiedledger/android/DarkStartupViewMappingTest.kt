package com.unifiedledger.android

import com.unifiedledger.ui.P503StartupState
import com.unifiedledger.ui.PointerMissingRecoveryState
import com.unifiedledger.ui.PointerRecoveryCandidate
import com.unifiedledger.ui.PointerRecoveryCandidateVerdict
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DarkStartupViewMappingTest {
    @Test
    fun startingAndReadyMapToLoadingOrShell() {
        assertEquals(DarkStartupView.Loading, darkStartupViewFor(P503StartupState.Starting, ledgerReady = false))
        assertEquals(DarkStartupView.Shell, darkStartupViewFor(P503StartupState.Ready, ledgerReady = true))
        assertEquals(DarkStartupView.Loading, darkStartupViewFor(P503StartupState.Ready, ledgerReady = false))
    }

    @Test
    fun startupErrorAndMissingControllerRenderReadableErrorState() {
        val error = assertIs<DarkStartupView.StartupError>(darkStartupViewFor(P503StartupState.StartupError, ledgerReady = false))
        assertTrue(error.title.contains("无法打开"))
        assertTrue(error.message.isNotBlank())
        assertTrue(error.showRetry)
        val missingController = assertIs<DarkStartupView.StartupError>(darkStartupViewFor(null, ledgerReady = false))
        assertTrue(missingController.title.contains("无法打开"))
        assertTrue(missingController.message.isNotBlank())
        assertFalse(missingController.showRetry)
    }

    @Test
    fun pointerRecoveryMapsReasonCandidatesAndRecoveryActions() {
        val adoptableState =
            PointerMissingRecoveryState(
                candidates =
                    listOf(
                        PointerRecoveryCandidate(generation = 2, verdict = PointerRecoveryCandidateVerdict.Adoptable),
                        PointerRecoveryCandidate(generation = 4, verdict = PointerRecoveryCandidateVerdict.WrongVersion),
                        PointerRecoveryCandidate(generation = 5, verdict = PointerRecoveryCandidateVerdict.Unusable),
                    ),
                adoptableGeneration = 2,
                legacyUpgradeAvailable = true,
            )
        val view =
            assertIs<DarkStartupView.PointerRecovery>(
                darkStartupViewFor(P503StartupState.PointerRecovery(adoptableState), ledgerReady = false),
            )
        assertTrue(view.message.contains("候选代目录"))
        assertTrue(view.message.contains("采纳已验证目录"))
        assertTrue(view.message.contains("废弃并重新升级"))
        assertEquals(
            listOf(
                "代目录 gen-2：可采纳",
                "代目录 gen-4：版本过旧（不可采纳，可废弃后重跑旧库升级）",
                "代目录 gen-5：无法验证",
            ),
            view.candidateLines,
        )
        assertTrue(view.showAdopt)
        assertFalse(view.showDiscard)
    }

    @Test
    fun pointerRecoveryOffersDiscardOnlyWithoutAdoptableCandidateAndWithLegacyAvailable() {
        val discardable =
            PointerMissingRecoveryState(
                candidates = listOf(PointerRecoveryCandidate(generation = 3, verdict = PointerRecoveryCandidateVerdict.Unusable)),
                adoptableGeneration = null,
                legacyUpgradeAvailable = true,
            )
        val discardView =
            assertIs<DarkStartupView.PointerRecovery>(
                darkStartupViewFor(P503StartupState.PointerRecovery(discardable), ledgerReady = false),
            )
        assertFalse(discardView.showAdopt)
        assertTrue(discardView.showDiscard)

        val noLegacy =
            PointerMissingRecoveryState(
                candidates = emptyList(),
                adoptableGeneration = null,
                legacyUpgradeAvailable = false,
            )
        val noLegacyView =
            assertIs<DarkStartupView.PointerRecovery>(
                darkStartupViewFor(P503StartupState.PointerRecovery(noLegacy), ledgerReady = false),
            )
        assertFalse(noLegacyView.showAdopt)
        assertFalse(noLegacyView.showDiscard)
        assertTrue(noLegacyView.candidateLines.isEmpty())
    }
}
