package com.unifiedledger.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.unifiedledger.application.QuickEntryExecutionMode
import com.unifiedledger.application.QuickEntryOneTapIntent
import com.unifiedledger.application.QuickEntryOneTapIntentState
import com.unifiedledger.application.QuickEntryTemplate
import com.unifiedledger.application.QuickEntryTemplateDraft
import com.unifiedledger.application.toDraft
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class DarkQuickEntryTemplatesController(
    private val gateway: DarkEntryGateway?,
) {
    var templates by mutableStateOf<List<QuickEntryTemplate>>(emptyList())
        private set

    var unresolvedIntents by mutableStateOf<List<QuickEntryOneTapIntent>>(emptyList())
        private set

    var loading by mutableStateOf(false)
        private set

    var loadError by mutableStateOf<String?>(null)
        private set

    var feedbackMessage by mutableStateOf<String?>(null)
        private set

    var oneTapInFlightTemplateId by mutableStateOf<String?>(null)
        private set

    var recheckInFlightIntentId by mutableStateOf<String?>(null)
        private set

    private val oneTapMutex = Mutex()
    private val recheckMutex = Mutex()
    private val loadMutex = Mutex()

    val available: Boolean
        get() = gateway?.quickEntryTemplatesAvailable == true

    fun clear() {
        templates = emptyList()
        unresolvedIntents = emptyList()
        loading = false
        loadError = null
        feedbackMessage = null
    }

    fun setFeedback(message: String?) {
        feedbackMessage = message
    }

    suspend fun refresh() {
        val gw = gateway
        if (gw == null || !gw.quickEntryTemplatesAvailable) {
            clear()
            return
        }
        loadMutex.withLock {
            loading = templates.isEmpty()
            loadError = null
            try {
                when (val result = gw.loadQuickEntryTemplates()) {
                    is DarkQuickEntryTemplatesResult.Loaded -> templates = result.templates
                    is DarkQuickEntryTemplatesResult.Unavailable -> loadError = result.message
                }
                when (val intents = gw.loadUnresolvedQuickEntryOneTapIntents()) {
                    is DarkQuickEntryOneTapIntentsResult.Loaded -> unresolvedIntents = intents.intents
                    is DarkQuickEntryOneTapIntentsResult.Unavailable -> {
                        if (loadError == null) loadError = intents.message
                    }
                }
            } finally {
                loading = false
            }
        }
    }

    fun prefillFor(template: QuickEntryTemplate): DarkQuickEntryPrefill = darkQuickEntryPrefillFromTemplate(template)

    fun prefillForIntent(intent: QuickEntryOneTapIntent): DarkQuickEntryPrefill = darkQuickEntryPrefillFromIntent(intent)

    suspend fun executeOneTap(template: QuickEntryTemplate): DarkQuickEntryOneTapOutcome {
        val gw = gateway ?: return DarkQuickEntryOneTapOutcome.Unavailable("当前暂不支持一键记账")
        if (!gw.quickEntryTemplatesAvailable) {
            return DarkQuickEntryOneTapOutcome.Unavailable("当前暂不支持一键记账")
        }
        if (oneTapInFlightTemplateId != null || !oneTapMutex.tryLock()) {
            return DarkQuickEntryOneTapOutcome.Busy
        }
        try {
            val existing = unresolvedIntents.firstOrNull { it.templateId == template.templateId && it.isUnresolved }
            if (existing != null) {
                return DarkQuickEntryOneTapOutcome.BlockedByUnresolvedIntent(
                    existing,
                    "这笔一键记账待核查，请先点击「核查结果」",
                )
            }
            oneTapInFlightTemplateId = template.templateId
            val outcome = gw.executeQuickEntryOneTap(template.templateId, template.revision)
            when (outcome) {
                is DarkQuickEntryOneTapOutcome.Committed ->
                    unresolvedIntents = unresolvedIntents.filterNot { it.templateId == template.templateId }
                is DarkQuickEntryOneTapOutcome.UnknownCommit ->
                    unresolvedIntents = upsertUnresolved(outcome.intent)
                is DarkQuickEntryOneTapOutcome.BlockedByUnresolvedIntent ->
                    unresolvedIntents = upsertUnresolved(outcome.intent)
                is DarkQuickEntryOneTapOutcome.FailedDefinite ->
                    unresolvedIntents = unresolvedIntents.filterNot { it.templateId == template.templateId }
                is DarkQuickEntryOneTapOutcome.NeedsReconfirmation ->
                    unresolvedIntents = upsertUnresolved(outcome.intent)
                is DarkQuickEntryOneTapOutcome.Abandoned ->
                    unresolvedIntents = unresolvedIntents.filterNot { it.intentId == outcome.intent.intentId }
                else -> Unit
            }
            return outcome
        } finally {
            oneTapInFlightTemplateId = null
            oneTapMutex.unlock()
        }
    }

    suspend fun recheckIntent(intent: QuickEntryOneTapIntent): DarkQuickEntryOneTapRecheckOutcome {
        val gw = gateway ?: return DarkQuickEntryOneTapRecheckOutcome.NotSupported
        if (!gw.quickEntryTemplatesAvailable) return DarkQuickEntryOneTapRecheckOutcome.NotSupported
        if (recheckInFlightIntentId != null || !recheckMutex.tryLock()) {
            return DarkQuickEntryOneTapRecheckOutcome.Busy
        }
        try {
            recheckInFlightIntentId = intent.intentId
            val outcome = gw.recheckQuickEntryOneTapIntent(intent.intentId)
            when (outcome) {
                is DarkQuickEntryOneTapRecheckOutcome.Committed ->
                    unresolvedIntents = unresolvedIntents.filterNot { it.intentId == intent.intentId }
                is DarkQuickEntryOneTapRecheckOutcome.FailedDefinite ->
                    unresolvedIntents = unresolvedIntents.filterNot { it.intentId == intent.intentId }
                is DarkQuickEntryOneTapRecheckOutcome.StillUnresolved ->
                    unresolvedIntents = upsertUnresolved(outcome.intent)
                is DarkQuickEntryOneTapRecheckOutcome.Conflict ->
                    unresolvedIntents = upsertUnresolved(outcome.intent)
                is DarkQuickEntryOneTapRecheckOutcome.Unavailable ->
                    unresolvedIntents = upsertUnresolved(outcome.intent)
                is DarkQuickEntryOneTapRecheckOutcome.Missing ->
                    unresolvedIntents = unresolvedIntents.filterNot { it.intentId == intent.intentId }
                is DarkQuickEntryOneTapRecheckOutcome.IdentityConflict ->
                    applyIdentityConflict(outcome.intent, intent)
                else -> Unit
            }
            return outcome
        } finally {
            recheckInFlightIntentId = null
            recheckMutex.unlock()
        }
    }

    suspend fun recoverPendingIntent(intent: QuickEntryOneTapIntent): DarkQuickEntryOneTapOutcome =
        runRecoveryAction(intent) { gw, intentId ->
            gw.recoverPendingQuickEntryOneTapIntent(intentId)
        }

    suspend fun reconfirmIntent(intent: QuickEntryOneTapIntent): DarkQuickEntryOneTapOutcome =
        runRecoveryAction(intent) { gw, intentId ->
            gw.reconfirmQuickEntryOneTapIntent(intentId)
        }

    suspend fun abandonIntent(intent: QuickEntryOneTapIntent): DarkQuickEntryOneTapOutcome =
        runRecoveryAction(intent) { gw, intentId ->
            gw.abandonQuickEntryOneTapIntent(intentId)
        }

    private suspend fun runRecoveryAction(
        intent: QuickEntryOneTapIntent,
        invoke: suspend (DarkEntryGateway, String) -> DarkQuickEntryOneTapOutcome,
    ): DarkQuickEntryOneTapOutcome {
        val gw = gateway ?: return DarkQuickEntryOneTapOutcome.Unavailable("当前暂不支持一键记账")
        if (!gw.quickEntryTemplatesAvailable) {
            return DarkQuickEntryOneTapOutcome.Unavailable("当前暂不支持一键记账")
        }
        if (recheckInFlightIntentId != null || !recheckMutex.tryLock()) {
            return DarkQuickEntryOneTapOutcome.Busy
        }
        try {
            recheckInFlightIntentId = intent.intentId
            val outcome = invoke(gw, intent.intentId)
            applyRecoveryOutcome(intent, outcome)
            return outcome
        } finally {
            recheckInFlightIntentId = null
            recheckMutex.unlock()
        }
    }

    private fun applyRecoveryOutcome(
        intent: QuickEntryOneTapIntent,
        outcome: DarkQuickEntryOneTapOutcome,
    ) {
        when (outcome) {
            is DarkQuickEntryOneTapOutcome.Committed ->
                unresolvedIntents = unresolvedIntents.filterNot { it.intentId == intent.intentId }
            is DarkQuickEntryOneTapOutcome.UnknownCommit ->
                unresolvedIntents = upsertUnresolved(outcome.intent)
            is DarkQuickEntryOneTapOutcome.BlockedByUnresolvedIntent ->
                unresolvedIntents = upsertUnresolved(outcome.intent)
            is DarkQuickEntryOneTapOutcome.NeedsReconfirmation ->
                unresolvedIntents = upsertUnresolved(outcome.intent)
            is DarkQuickEntryOneTapOutcome.IdentityConflict ->
                applyIdentityConflict(outcome.intent, intent)
            is DarkQuickEntryOneTapOutcome.Rejected ->
                unresolvedIntents = unresolvedIntents.filterNot { it.intentId == intent.intentId }
            is DarkQuickEntryOneTapOutcome.FailedDefinite ->
                unresolvedIntents = unresolvedIntents.filterNot { it.intentId == intent.intentId }
            is DarkQuickEntryOneTapOutcome.Abandoned ->
                unresolvedIntents = unresolvedIntents.filterNot { it.intentId == outcome.intent.intentId }
            is DarkQuickEntryOneTapOutcome.NeedsEdit,
            is DarkQuickEntryOneTapOutcome.Unavailable,
            DarkQuickEntryOneTapOutcome.Busy,
            -> Unit
        }
    }

    suspend fun saveTemplate(
        draft: QuickEntryTemplateDraft,
        templateId: String? = null,
        expectedRevision: Long? = null,
    ): DarkQuickEntryTemplateSaveOutcome {
        val gw = gateway ?: return DarkQuickEntryTemplateSaveOutcome.Unavailable("当前暂不支持模板记账")
        if (!gw.quickEntryTemplatesAvailable) {
            return DarkQuickEntryTemplateSaveOutcome.Unavailable("当前暂不支持模板记账")
        }
        val outcome = gw.saveQuickEntryTemplate(draft, templateId, expectedRevision)
        if (outcome is DarkQuickEntryTemplateSaveOutcome.Saved) {
            templates = sortTemplates(templates.filterNot { it.templateId == outcome.template.templateId } + outcome.template)
        }
        return outcome
    }

    suspend fun deleteTemplate(templateId: String): DarkQuickEntryTemplateMutationOutcome {
        val gw = gateway ?: return DarkQuickEntryTemplateMutationOutcome.Unavailable("当前暂不支持模板记账")
        if (!gw.quickEntryTemplatesAvailable) {
            return DarkQuickEntryTemplateMutationOutcome.Unavailable("当前暂不支持模板记账")
        }
        val outcome = gw.deleteQuickEntryTemplate(templateId)
        if (outcome == DarkQuickEntryTemplateMutationOutcome.Done) {
            templates = templates.filterNot { it.templateId == templateId }
        }
        return outcome
    }

    suspend fun setTemplateEnabled(
        template: QuickEntryTemplate,
        enabled: Boolean,
    ): DarkQuickEntryTemplateSaveOutcome = saveTemplate(template.toDraft().copy(enabled = enabled), template.templateId, template.revision)

    suspend fun setOneTapAuthorized(
        template: QuickEntryTemplate,
        authorized: Boolean,
    ): DarkQuickEntryTemplateSaveOutcome {
        val draft =
            if (authorized) {
                template.toDraft().copy(
                    executionMode = QuickEntryExecutionMode.ONE_TAP,
                    oneTapAuthorized = true,
                )
            } else {
                template.toDraft().copy(
                    executionMode = QuickEntryExecutionMode.PREFILL,
                    oneTapAuthorized = false,
                )
            }
        return saveTemplate(draft, template.templateId, template.revision)
    }

    suspend fun updateTemplateDetails(
        template: QuickEntryTemplate,
        name: String,
        note: String,
    ): DarkQuickEntryTemplateSaveOutcome =
        saveTemplate(
            template.toDraft().copy(name = name, note = note.trim().ifEmpty { null }),
            template.templateId,
            template.revision,
        )

    private fun upsertUnresolved(intent: QuickEntryOneTapIntent): List<QuickEntryOneTapIntent> {
        val current = unresolvedIntents.filterNot { it.intentId == intent.intentId }
        val next =
            if (intent.state == QuickEntryOneTapIntentState.COMMITTED ||
                intent.state == QuickEntryOneTapIntentState.FAILED_DEFINITE
            ) {
                current
            } else {
                current + intent
            }
        return next.sortedWith(compareBy({ it.createdAt.toString() }, { it.intentId }))
    }

    private fun applyIdentityConflict(
        authoritative: QuickEntryOneTapIntent,
        requested: QuickEntryOneTapIntent,
    ) {
        if (!authoritative.isUnresolved) {
            unresolvedIntents = unresolvedIntents.filterNot { it.intentId == authoritative.intentId }
        } else if (authoritative.intentId == requested.intentId) {
            unresolvedIntents = upsertUnresolved(authoritative)
        }
    }

    private fun sortTemplates(list: List<QuickEntryTemplate>): List<QuickEntryTemplate> = list.sortedWith(compareBy({ it.sortOrder }, { it.templateId }))
}

internal data class DarkQuickEntryTemplateStripState(
    val controller: DarkQuickEntryTemplatesController,
    val options: DarkEntryOptions,
    val onOpenPrefill: (DarkQuickEntryPrefill) -> Unit,
    val onCommitted: () -> Unit,
    val actionScope: CoroutineScope,
)
