package com.unifiedledger.ui

import com.unifiedledger.application.CancellableRequestHandle
import com.unifiedledger.application.DEFAULT_LLM_CONTEXT_ALLOWLIST
import com.unifiedledger.application.LlmConsentState
import com.unifiedledger.application.LlmContextField
import com.unifiedledger.application.LlmContextSnapshot
import com.unifiedledger.application.LlmFallbackReason
import com.unifiedledger.application.LlmGatewayOutcome
import com.unifiedledger.application.LlmLocalMetrics
import com.unifiedledger.application.LlmSuggestionGateway
import com.unifiedledger.application.LlmSuggestionOutcome
import com.unifiedledger.application.LocalSuggestion
import com.unifiedledger.application.LocalSuggestionSnapshot
import com.unifiedledger.application.OPTIONAL_LLM_LIVE_NETWORK_ENABLED
import com.unifiedledger.application.OPTIONAL_LLM_STATUS_BANNER
import com.unifiedledger.application.SuggestionBudgetObservation
import com.unifiedledger.application.SuggestionDismissState
import com.unifiedledger.application.SuggestionScope
import com.unifiedledger.application.VerifiedLocalSnapshot
import com.unifiedledger.application.buildVerifiedLocalSnapshot
import com.unifiedledger.application.evaluateLocalSuggestions
import com.unifiedledger.domain.LedgerId
import com.unifiedledger.ui.shell.DarkOptionalLlmAuthPanelController
import com.unifiedledger.ui.shell.DisabledLiveNetworkOptionalLlmGateway
import com.unifiedledger.ui.shell.darkOptionalLlmLocalMetrics
import com.unifiedledger.ui.shell.darkOptionalLlmPreviewDisplayText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * B16 optional LLM authorization UI panel: always shows the status banner, previews only the
 * allowlisted aggregate context, owns no live network client, keeps the compile-time live flag
 * off, and surfaces the typed LIVE_NETWORK_DISABLED local fallback cleanly.
 */
class OptionalLlmAuthUiTest {
    private val scope = SuggestionScope(LedgerId("ledger-llm-ui"), "2026-03", "CNY")
    private val snapshot =
        LocalSuggestionSnapshot(
            scope = scope,
            budgets = listOf(SuggestionBudgetObservation(limitMinorUnits = 100_000L, netExpenseMinorUnits = 120_000L)),
        )

    private fun localSuggestions(): List<LocalSuggestion> = evaluateLocalSuggestions(snapshot, SuggestionDismissState(), masked = false, nowEpochMs = 1_000L).suggestions

    private fun localTruth(): VerifiedLocalSnapshot = buildVerifiedLocalSnapshot(scope, localSuggestions())

    private fun privateMetrics(): LlmLocalMetrics =
        LlmLocalMetrics(
            periodKey = "2026-03",
            currencyCode = "CNY",
            ledgerId = "ledger-secret-id",
            budgetLimitMinorUnits = 100_000L,
            netExpenseMinorUnits = 120_000L,
            budgetOverspentMinorUnits = 20_000L,
            approachingThresholdBasisPoints = 8_000L,
            localRuleIds = listOf("BUDGET_CROSSED_OVER", "NOT_A_REAL_RULE"),
            rawNotes = listOf("secret-note"),
            rawMemos = listOf("secret-memo"),
            importedText = listOf("secret-imported-text"),
            evidenceBlobs = listOf("secret-evidence-blob"),
            accountIds = listOf("acct-secret"),
            rawMerchantNames = listOf("secret-merchant"),
            orderNumbers = listOf("secret-order-number"),
            localPaths = listOf("local/secret/local-path"),
            credentials = listOf("secret-credential-token"),
        )

    @Test
    fun bannerIsAlwaysExposedAndLiveNetworkFlagStaysOff() {
        assertFalse(OPTIONAL_LLM_LIVE_NETWORK_ENABLED, "the compile-time live network flag stays off")
        assertTrue(DisabledLiveNetworkOptionalLlmGateway.usesLiveNetwork)
        assertTrue(OPTIONAL_LLM_STATUS_BANNER.isNotBlank())
        val controller = DarkOptionalLlmAuthPanelController(localTruth(), privateMetrics())
        assertEquals(OPTIONAL_LLM_STATUS_BANNER, controller.banner)
        assertFalse(controller.liveNetworkEnabled)
        assertEquals(LlmConsentState.DISABLED_DEFAULT, controller.consentState)
        assertNull(controller.currentPreview)
        assertNull(controller.visibleOutcome)
    }

    @Test
    fun previewShowsOnlyAllowlistedFieldsAndNeverTheSensitiveInputs() {
        val controller = DarkOptionalLlmAuthPanelController(localTruth(), privateMetrics())
        val preview = assertNotNull(controller.requestPreview())
        assertEquals(LlmConsentState.PREVIEW_PENDING, controller.consentState)
        assertEquals(preview, controller.currentPreview)
        assertEquals(preview.humanReadable, controller.humanReadablePreview)
        assertEquals(preview.humanReadable, darkOptionalLlmPreviewDisplayText(preview, masked = false))
        assertEquals(
            setOf(
                LlmContextField.PERIOD_KEY,
                LlmContextField.CURRENCY_CODE,
                LlmContextField.BUDGET_LIMIT_MINOR,
                LlmContextField.NET_EXPENSE_MINOR,
                LlmContextField.BUDGET_OVERSPENT_MINOR,
                LlmContextField.APPROACHING_THRESHOLD_BASIS_POINTS,
                LlmContextField.LOCAL_RULE_IDS,
            ),
            preview.fields.map { it.field }.toSet(),
        )
        assertTrue(preview.fields.all { it.field in DEFAULT_LLM_CONTEXT_ALLOWLIST })
        assertEquals(
            mapOf(
                LlmContextField.PERIOD_KEY to "2026-03",
                LlmContextField.CURRENCY_CODE to "CNY",
                LlmContextField.BUDGET_LIMIT_MINOR to "100000",
                LlmContextField.NET_EXPENSE_MINOR to "120000",
                LlmContextField.BUDGET_OVERSPENT_MINOR to "20000",
                LlmContextField.APPROACHING_THRESHOLD_BASIS_POINTS to "8000",
                LlmContextField.LOCAL_RULE_IDS to "BUDGET_CROSSED_OVER",
            ),
            preview.fields.associate { it.field to it.value },
        )
        val humanReadable = preview.humanReadable
        listOf("period_key", "2026-03", "currency_code", "budget_limit_minor", "100000", "BUDGET_CROSSED_OVER")
            .forEach { token -> assertTrue(humanReadable.contains(token), token) }
        listOf(
            "secret-note",
            "secret-memo",
            "secret-imported-text",
            "secret-evidence-blob",
            "acct-secret",
            "secret-merchant",
            "secret-order-number",
            "local/secret/local-path",
            "secret-credential-token",
            "ledger-secret-id",
        ).forEach { secret ->
            assertFalse(humanReadable.contains(secret), "preview leaked $secret")
            assertFalse(preview.canonicalPayload.contains(secret), "payload leaked $secret")
        }
        assertFalse(preview.canonicalPayload.contains("ledger_id"))
        assertFalse(preview.canonicalPayload.contains("raw_notes"))
        assertFalse(preview.canonicalPayload.contains("NOT_A_REAL_RULE"))
        assertTrue(preview.fields.none { it.field == LlmContextField.BUDGET_REMAINING_MINOR })
        assertTrue(preview.liveNetworkEnabled.not())
    }

    @Test
    fun maskedPreviewTextHidesEveryAmountAndPeriodDigit() {
        val controller = DarkOptionalLlmAuthPanelController(localTruth(), privateMetrics())
        val preview = assertNotNull(controller.requestPreview())
        val maskedText = darkOptionalLlmPreviewDisplayText(preview, masked = true)
        assertTrue(maskedText.isNotBlank())
        assertFalse(Regex("\\d").containsMatchIn(maskedText), maskedText)
        listOf("100000", "120000", "20000", "8000", "2026-03", "secret-note", "ledger-secret-id")
            .forEach { token -> assertFalse(maskedText.contains(token), token) }
        assertTrue(maskedText.contains("period_key"))
        assertTrue(maskedText.contains("raw_notes"))
    }

    @Test
    fun declineAuthorizeSendFallbackAndRevokeDriveOnlyTheSessionStateMachine() {
        val truth = localTruth()
        val controller = DarkOptionalLlmAuthPanelController(truth, privateMetrics())
        assertNotNull(controller.requestPreview())
        assertTrue(controller.declinePreview())
        assertEquals(LlmConsentState.DISABLED_DEFAULT, controller.consentState)
        assertNull(controller.currentPreview)
        assertNull(controller.humanReadablePreview)
        assertNull(controller.visibleOutcome)
        assertFalse(controller.declinePreview())

        assertNotNull(controller.requestPreview())
        assertTrue(controller.authorizeOnce())
        assertEquals(LlmConsentState.AUTHORIZED_ONCE, controller.consentState)
        assertFalse(controller.authorizeOnce(), "authorization is one-shot")
        val outcome = assertNotNull(controller.sendOnce())
        val fallback = assertIs<LlmSuggestionOutcome.LocalFallback>(outcome)
        assertEquals(LlmFallbackReason.LIVE_NETWORK_DISABLED, fallback.reason)
        assertEquals(truth.localSuggestions, fallback.localSuggestions)
        assertEquals(outcome, controller.visibleOutcome)
        assertEquals("LIVE_NETWORK_DISABLED", controller.visibleOutcomeCode)
        assertNotNull(controller.visibleOutcomeText)
        assertTrue(controller.visibleOutcomeText.orEmpty().contains("LIVE_NETWORK_DISABLED"))
        assertEquals(LlmConsentState.DISABLED_DEFAULT, controller.consentState)
        assertNull(controller.currentPreview)
        assertNull(controller.humanReadablePreview)

        controller.revoke()
        assertEquals(LlmConsentState.REVOKED, controller.consentState)
        assertNull(controller.visibleOutcome)
        assertNull(controller.visibleOutcomeCode)
        assertNull(controller.visibleOutcomeText)
        assertNull(controller.currentPreview)
    }

    @Test
    fun liveNetworkGatewayIsNeverInvokedWhenTheFlagIsOff() {
        val gateway = RecordingLiveGateway()
        val controller = DarkOptionalLlmAuthPanelController(localTruth(), privateMetrics(), gateway = gateway)
        assertNotNull(controller.requestPreview())
        assertTrue(controller.authorizeOnce())
        val fallback = assertIs<LlmSuggestionOutcome.LocalFallback>(assertNotNull(controller.sendOnce()))
        assertEquals(LlmFallbackReason.LIVE_NETWORK_DISABLED, fallback.reason)
        assertEquals(0, gateway.submitCalls, "live network is never invoked while the flag is off")
        assertEquals(0, gateway.cancelledHandles)
        assertEquals(fallback, controller.visibleOutcome)
    }

    @Test
    fun localMetricsHelperIsAllowlistedAggregateOnly() {
        val suggestions = localSuggestions()
        val metrics = darkOptionalLlmLocalMetrics(snapshot, suggestions)
        assertEquals("2026-03", metrics.periodKey)
        assertEquals("CNY", metrics.currencyCode)
        assertNull(metrics.ledgerId)
        assertEquals(100_000L, metrics.budgetLimitMinorUnits)
        assertEquals(120_000L, metrics.netExpenseMinorUnits)
        assertEquals(20_000L, metrics.budgetOverspentMinorUnits)
        assertNull(metrics.budgetRemainingMinorUnits)
        assertEquals(8_000L, metrics.approachingThresholdBasisPoints)
        assertEquals(listOf("BUDGET_CROSSED_OVER"), metrics.localRuleIds)
        assertTrue(metrics.rawNotes.isEmpty())
        assertTrue(metrics.rawMemos.isEmpty())
        assertTrue(metrics.importedText.isEmpty())
        assertTrue(metrics.evidenceBlobs.isEmpty())
        assertTrue(metrics.accountIds.isEmpty())
        assertTrue(metrics.rawMerchantNames.isEmpty())
        assertTrue(metrics.orderNumbers.isEmpty())
        assertTrue(metrics.localPaths.isEmpty())
        assertTrue(metrics.credentials.isEmpty())
    }

    private class RecordingLiveGateway : LlmSuggestionGateway {
        override val usesLiveNetwork: Boolean = true
        var submitCalls: Int = 0
        var cancelledHandles: Int = 0

        override fun submit(
            context: LlmContextSnapshot,
            onComplete: (LlmGatewayOutcome) -> Unit,
        ): CancellableRequestHandle {
            submitCalls += 1
            return CancellableRequestHandle { cancelledHandles += 1 }
        }
    }
}
