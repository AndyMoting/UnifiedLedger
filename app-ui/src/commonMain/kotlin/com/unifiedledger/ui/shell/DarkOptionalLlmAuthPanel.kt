package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.BUDGET_APPROACHING_LIMIT_BASIS_POINTS
import com.unifiedledger.application.CancellableRequestHandle
import com.unifiedledger.application.LlmConsentState
import com.unifiedledger.application.LlmContextPreview
import com.unifiedledger.application.LlmContextSnapshot
import com.unifiedledger.application.LlmGatewayFailure
import com.unifiedledger.application.LlmGatewayOutcome
import com.unifiedledger.application.LlmLocalMetrics
import com.unifiedledger.application.LlmSendResult
import com.unifiedledger.application.LlmSuggestionGateway
import com.unifiedledger.application.LlmSuggestionOutcome
import com.unifiedledger.application.LocalSuggestion
import com.unifiedledger.application.LocalSuggestionSnapshot
import com.unifiedledger.application.OPTIONAL_LLM_LIVE_NETWORK_ENABLED
import com.unifiedledger.application.OPTIONAL_LLM_STATUS_BANNER
import com.unifiedledger.application.OptionalLlmSuggestionSession
import com.unifiedledger.application.VerifiedLocalSnapshot
import com.unifiedledger.ui.LocalAmountMask
import com.unifiedledger.ui.theme.DarkLedgerTheme

/**
 * B16 (T18): local-only placeholder for the disabled optional LLM path. It contains zero network
 * code and never creates a live client; it only marks the gateway as live-network-requiring so
 * [OptionalLlmSuggestionSession] rejects a send with the typed `LIVE_NETWORK_DISABLED` fallback
 * while [OPTIONAL_LLM_LIVE_NETWORK_ENABLED] stays false.
 */
internal object DisabledLiveNetworkOptionalLlmGateway : LlmSuggestionGateway {
    override val usesLiveNetwork: Boolean = true

    override fun submit(
        context: LlmContextSnapshot,
        onComplete: (LlmGatewayOutcome) -> Unit,
    ): CancellableRequestHandle {
        onComplete(LlmGatewayOutcome.Failure(LlmGatewayFailure.DISABLED))
        return CancellableRequestHandle.NO_OP
    }
}

/** Builds only allowlisted aggregate metrics; sensitive collections stay empty by construction. */
internal fun darkOptionalLlmLocalMetrics(
    snapshot: LocalSuggestionSnapshot,
    suggestions: List<LocalSuggestion>,
): LlmLocalMetrics {
    val budget = snapshot.budgets.firstOrNull { it.categoryId == null } ?: snapshot.budgets.firstOrNull()
    val limit = budget?.limitMinorUnits
    val net = budget?.netExpenseMinorUnits
    val overspent = if (limit != null && net != null && net > limit) net - limit else null
    val remaining = if (limit != null && net != null && limit >= 0L && net >= 0L && net <= limit) limit - net else null
    return LlmLocalMetrics(
        periodKey = snapshot.scope.periodKey,
        currencyCode = snapshot.scope.currencyCode,
        ledgerId = null,
        budgetLimitMinorUnits = limit,
        netExpenseMinorUnits = net,
        budgetRemainingMinorUnits = remaining,
        budgetOverspentMinorUnits = overspent,
        approachingThresholdBasisPoints = BUDGET_APPROACHING_LIMIT_BASIS_POINTS,
        localRuleIds = suggestions.map { suggestion -> suggestion.ruleId.name }.distinct().sorted(),
    )
}

internal fun darkOptionalLlmPreviewDisplayText(
    preview: LlmContextPreview,
    masked: Boolean,
): String {
    if (!masked) return preview.humanReadable
    return buildString {
        appendLine("将发送到可选智能服务的字段（仅以下白名单字段，金额已隐藏）：")
        for (item in preview.fields) {
            appendLine("- ${item.field.wireKey}: ••••")
        }
        append("默认排除的数据类别：")
        append(preview.excludedDataCategories.joinToString("、"))
        appendLine("。")
        append("实时网络开关：")
        append(if (preview.liveNetworkEnabled) "已启用" else "关闭（仅本地离线规则）")
        append("；发送前需要每次显式确认。")
    }
}

/** Clean spoken description for the preview; masked output contains no digits or mask bullets. */
internal fun darkOptionalLlmPreviewAccessibilityText(
    preview: LlmContextPreview,
    masked: Boolean,
): String {
    if (!masked) return preview.humanReadable
    val networkLabel = if (preview.liveNetworkEnabled) "已启用" else "关闭（仅本地离线规则）"
    return "可选智能增强预览：仅包含白名单字段，金额已隐藏；实时网络开关$networkLabel，发送前需要每次显式确认。"
}

/**
 * Pure state holder over [OptionalLlmSuggestionSession]. It never constructs a live network
 * client: the default gateway only advertises the disabled live path. Revoking clears both the
 * session state and the panel's last displayed outcome.
 */
internal class DarkOptionalLlmAuthPanelController(
    localTruth: VerifiedLocalSnapshot,
    private val localMetrics: LlmLocalMetrics,
    gateway: LlmSuggestionGateway = DisabledLiveNetworkOptionalLlmGateway,
) {
    private val session = OptionalLlmSuggestionSession(gateway, localTruth)

    var revision: Int by mutableStateOf(0)
        private set

    var visibleOutcome: LlmSuggestionOutcome? by mutableStateOf(null)
        private set

    val banner: String get() = OPTIONAL_LLM_STATUS_BANNER

    val liveNetworkEnabled: Boolean get() = OPTIONAL_LLM_LIVE_NETWORK_ENABLED

    val consentState: LlmConsentState
        get() = revision.let { session.consentState }

    val currentPreview: LlmContextPreview?
        get() = revision.let { session.currentPreview }

    val humanReadablePreview: String?
        get() = currentPreview?.humanReadable

    val visibleOutcomeCode: String?
        get() =
            when (val outcome = visibleOutcome) {
                is LlmSuggestionOutcome.LocalFallback -> outcome.reason.code
                is LlmSuggestionOutcome.Validated -> null
                null -> null
            }

    val visibleOutcomeText: String?
        get() =
            when (val outcome = visibleOutcome) {
                is LlmSuggestionOutcome.LocalFallback ->
                    "已回退到本地离线规则（${outcome.reason.code}）。"
                is LlmSuggestionOutcome.Validated -> "已获得可选智能建议，请以本地核对为准。"
                null -> null
            }

    fun requestPreview(): LlmContextPreview? {
        val preview = session.requestPreview(localMetrics)
        if (preview != null) visibleOutcome = null
        revision += 1
        return preview
    }

    fun declinePreview(): Boolean {
        val declined = session.declinePreview()
        if (declined) visibleOutcome = null
        revision += 1
        return declined
    }

    fun authorizeOnce(): Boolean {
        val authorized = session.authorizeOnce()
        revision += 1
        return authorized
    }

    fun sendOnce(): LlmSuggestionOutcome? {
        val result = session.sendOnce { outcome -> visibleOutcome = outcome }
        revision += 1
        return when (result) {
            is LlmSendResult.Completed -> {
                visibleOutcome = result.outcome
                result.outcome
            }
            is LlmSendResult.Pending -> null
        }
    }

    fun revoke() {
        session.revoke()
        visibleOutcome = null
        revision += 1
    }
}

@Composable
internal fun DarkOptionalLlmAuthPanel(
    localTruth: VerifiedLocalSnapshot?,
    localMetrics: LlmLocalMetrics?,
    masked: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = DarkLedgerTheme.colors
    val effectiveMasked = masked || LocalAmountMask.current
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = OPTIONAL_LLM_STATUS_BANNER,
            color = colors.ink2,
            fontSize = 12.sp,
        )
        if (localTruth == null || localMetrics == null) {
            Text(
                text = "暂无可预览的本地聚合指标。",
                color = colors.muted,
                fontSize = 12.sp,
            )
        } else {
            val controller =
                remember(localTruth, localMetrics) {
                    DarkOptionalLlmAuthPanelController(localTruth, localMetrics)
                }
            val consent = controller.consentState
            val preview = controller.currentPreview
            val outcomeText = controller.visibleOutcomeText
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuietSurfaceButton(
                    text = "预览将发送的字段",
                    onClick = { controller.requestPreview() },
                    enabled = consent != LlmConsentState.AUTHORIZED_ONCE,
                    modifier = Modifier.weight(1f),
                )
                QuietSurfaceButton(
                    text = "撤回授权",
                    onClick = { controller.revoke() },
                    modifier = Modifier.weight(1f),
                )
            }
            if (preview != null) {
                Text(
                    text = "可选智能增强预览（仅显示白名单字段）",
                    color = colors.ink2,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = darkOptionalLlmPreviewDisplayText(preview, effectiveMasked),
                    color = colors.muted,
                    fontSize = 12.sp,
                    modifier =
                        Modifier.semantics {
                            contentDescription = darkOptionalLlmPreviewAccessibilityText(preview, effectiveMasked)
                        },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QuietSurfaceButton(
                        text = "拒绝",
                        onClick = { controller.declinePreview() },
                        modifier = Modifier.weight(1f),
                    )
                    QuietSurfaceButton(
                        text = "仅本次授权",
                        onClick = { controller.authorizeOnce() },
                        enabled = consent == LlmConsentState.PREVIEW_PENDING,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (consent == LlmConsentState.AUTHORIZED_ONCE) {
                QuietSurfaceButton(
                    text = "发送一次",
                    onClick = { controller.sendOnce() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (outcomeText != null) {
                Text(
                    text = outcomeText,
                    color = colors.ink2,
                    fontSize = 12.sp,
                )
            }
        }
    }
}
