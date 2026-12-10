package com.unifiedledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.components.hig.HigBanner
import com.unifiedledger.ui.components.hig.HigBannerKind
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigKvRow
import com.unifiedledger.ui.components.hig.HigLoading
import com.unifiedledger.ui.components.hig.HigLoadingStyle
import com.unifiedledger.ui.theme.LocalUiDesignFamily
import com.unifiedledger.ui.theme.LocalUiTokens
import com.unifiedledger.ui.theme.UiDesignFamily

/** §12.1's primary result key, verbatim. */
internal const val HIG_RESULT_RECORD_AGAIN: String = "再记一笔"

/** §12.1/§10.4's secondary result key, verbatim. */
internal const val HIG_RESULT_DONE: String = "完成"

/**
 * One key of the HIG result face (G6; spec §12.1): its frozen label and whether it is the page's primary
 * action ([primary] paints it as the large filled button; the other key is plain). Pure, so the two-key
 * projection is asserted without a composition.
 */
internal data class HigResultAction(
    val label: String,
    val primary: Boolean,
)

/**
 * G6's two-key projection: 「再记一笔」 first (filled) when the host can start a new draft from the
 * retained intent, then 「完成」(plain) when the host has a completion path. A key whose callback the
 * host did not wire is ABSENT rather than dead, so the face can never show a button that does nothing.
 */
internal fun higResultActions(
    recordAgainAvailable: Boolean,
    doneAvailable: Boolean,
): List<HigResultAction> =
    buildList {
        if (recordAgainAvailable) add(HigResultAction(label = HIG_RESULT_RECORD_AGAIN, primary = true))
        if (doneAvailable) add(HigResultAction(label = HIG_RESULT_DONE, primary = false))
    }

/**
 * The result face's message, verbatim from the P8 presentation body (D-S3-1: 不改既有文案); `null` for
 * every state that is not one of the three determinate results.
 */
internal fun higResultMessage(state: P503AppState): String? =
    when (state) {
        P503AppState.Created -> "支出已创建"
        P503AppState.NoChange -> "支出无变化（已存在相同记录）"
        P503AppState.Recovered -> "支出已恢复"
        else -> null
    }

/**
 * Result presentation (spec sections 7.1/7.3.6). Created/NoChange/Recovered are transient
 * banners followed by an authoritative refresh. UnknownCommit has its own presentation
 * ([P503UnknownCommitScreen], P5-04.3): no automatic retry, no requestId replacement.
 *
 * D-S3-2 (spec §3.2): the family dispatches inside the screen. The P8 body below is byte-identical;
 * the HIG branch renders the same three sentences in the token layer's type roles, with the two §12.1
 * keys the host supplies ([onRecordAgain], [onDone]) and no key at all when it supplies neither.
 * D-S4-1-3 wires both keys: the host passes the retained intent constructor and the completion leg.
 */
@Composable
fun P503ResultScreen(
    state: P503AppState,
    onRecordAgain: (() -> Unit)? = null,
    onDone: (() -> Unit)? = null,
) {
    if (LocalUiDesignFamily.current == UiDesignFamily.HIG) {
        HigResultFace(state = state, onRecordAgain = onRecordAgain, onDone = onDone)
        return
    }
    val message =
        when (state) {
            P503AppState.Created -> "支出已创建"
            P503AppState.NoChange -> "支出无变化（已存在相同记录）"
            P503AppState.Recovered -> "支出已恢复"
            else -> return
        }
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            message,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
        )
    }
}

/**
 * Unknown-commit presentation (P5-04.3): a resolving banner while the entry check is in
 * flight (NONE), and an actionable stay screen once the outcome is recorded. The text never
 * claims success or failure: absence cannot prove rollback (D-119).
 *
 * D-S4-1-5 (G5): the family dispatches inside the screen as well. The P8 body below is unchanged;
 * the HIG branch paints the same three sentences with [HigLoading], [HigBanner] and [HigKvRow].
 */
@Composable
internal fun P503UnknownCommitScreen(
    state: P503AppState.UnknownCommit,
    onRetryCheck: () -> Unit,
    // P8-03 i2b (D-312; spec section 2.6): the refund type's own frozen sentence, appended by
    // the host. Null keeps every other type's exact pre-P8-03 copy.
    typeNotice: String? = null,
) {
    if (LocalUiDesignFamily.current == UiDesignFamily.HIG) {
        HigUnknownCommitFace(state = state, onRetryCheck = onRetryCheck, typeNotice = typeNotice)
        return
    }
    when (state.lastCheckOutcome) {
        UnknownCommitCheckOutcome.NONE -> {
            Column(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text(
                    "提交结果未知，正在核对中…",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
                )
            }
        }
        UnknownCommitCheckOutcome.ABSENT ->
            P503UnknownCommitStayScreen(
                message = "提交结果未知：账本中未找到该提交的入库记录。",
                onRetryCheck = onRetryCheck,
                typeNotice = typeNotice,
            )
        UnknownCommitCheckOutcome.UNAVAILABLE ->
            P503UnknownCommitStayScreen(
                message = "提交结果未知：核对暂不可用（本地数据库读取失败）。",
                onRetryCheck = onRetryCheck,
                typeNotice = typeNotice,
            )
    }
}

@Composable
private fun P503UnknownCommitStayScreen(
    message: String,
    onRetryCheck: () -> Unit,
    typeNotice: String? = null,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            message,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
        )
        if (typeNotice != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                typeNotice,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
        Spacer(Modifier.height(16.dp))
        // No manual minimumInteractiveComponentSize(): it duplicates material3's built-in
        // 48dp touch-target enforcement and creates a dead-zone hit layer (D-127).
        Button(onClick = onRetryCheck) {
            Text("重新核对")
        }
    }
}

@Composable
internal fun P503SubmittingScreen() {
    // D-S3-2: same family guard as the result face; the HIG branch is the same sentence in the token
    // layer's roles, and the P8 body below keeps its exact type slots and progress indicator.
    if (LocalUiDesignFamily.current == UiDesignFamily.HIG) {
        HigSubmittingFace()
        return
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(16.dp))
        Text(
            "正在提交…",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/**
 * The HIG face of the three determinate results (G6; spec §12.1): the same sentence as the P8 body in
 * the token layer's `title2` role and `label` ink, with the two §12.1 keys the host supplies.
 *
 * D-S4-1-3 wires both: the host hands 「再记一笔」 the retained intent (the event carries it to the
 * reducer, which starts the same type/account draft and replaces this face) and 「完成」 the completion
 * leg (the existing authoritative refresh, whose landing returns to the overview). The face still paints
 * only the keys the host actually wired ([higResultActions]), so an unwired host shows no dead button.
 */
@Composable
private fun HigResultFace(
    state: P503AppState,
    onRecordAgain: (() -> Unit)?,
    onDone: (() -> Unit)?,
) {
    val message = higResultMessage(state) ?: return
    val tokens = LocalUiTokens.current
    val actions = higResultActions(recordAgainAvailable = onRecordAgain != null, doneAvailable = onDone != null)
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(tokens.grouped)
                .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            style = tokens.type.title2,
            color = tokens.label,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
        )
        if (actions.isNotEmpty()) {
            Spacer(Modifier.height(24.dp))
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                actions.forEach { action ->
                    HigButton(
                        text = action.label,
                        onClick = { if (action.primary) onRecordAgain?.invoke() else onDone?.invoke() },
                        variant = if (action.primary) HigButtonVariant.Filled else HigButtonVariant.Plain,
                        size = HigButtonSize.Large,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/**
 * The HIG face of the single-submission lock (G5; spec §9.19): the same 「正在提交…」 sentence as the
 * P8 body beside the §9.19 ring, both in the token layer's roles.
 */
@Composable
private fun HigSubmittingFace() {
    val tokens = LocalUiTokens.current
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(tokens.grouped)
                .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        HigLoading(style = HigLoadingStyle.Circle, label = HIG_SUBMITTING_TEXT)
    }
}

/** The single-submission sentence, verbatim from the P8 body above (D-S4-1-2: 不改既有文案). */
internal const val HIG_SUBMITTING_TEXT: String = "正在提交…"

/** The unknown-commit re-check key, verbatim from the P8 body above. */
internal const val HIG_UNKNOWN_COMMIT_RETRY: String = "重新核对"

/** The §9.19/§9.21 in-flight sentence of the unknown-commit check, verbatim from the P8 body. */
internal const val HIG_UNKNOWN_COMMIT_RESOLVING: String = "提交结果未知，正在核对中…"

/**
 * The HIG copy of the unknown-commit outcome, verbatim from the P8 body's two stay screens
 * (D-S4-1-2). Every outcome has its own sentence, so the projection is total. Pure, so the "same
 * sentence in both families" rule is asserted without a composition.
 */
internal fun higUnknownCommitMessage(outcome: UnknownCommitCheckOutcome): String =
    when (outcome) {
        UnknownCommitCheckOutcome.NONE -> HIG_UNKNOWN_COMMIT_RESOLVING
        UnknownCommitCheckOutcome.ABSENT -> "提交结果未知：账本中未找到该提交的入库记录。"
        UnknownCommitCheckOutcome.UNAVAILABLE -> "提交结果未知：核对暂不可用（本地数据库读取失败）。"
    }

/**
 * The HIG face of an unknown commit (G5; spec §9.21): the same sentences as the P8 body, painted as
 * an error [HigBanner] with the §9.21 role, the optional refund type notice as a [HigKvRow] whose
 * label is the EXISTING type label ([entryTypeLabel], no new product copy) and the re-check key as a
 * medium [HigButton]. A tap while the check is still in flight is impossible: that state renders
 * [HigLoading] and no key at all, so the face never carries a dead affordance.
 */
@Composable
private fun HigUnknownCommitFace(
    state: P503AppState.UnknownCommit,
    onRetryCheck: () -> Unit,
    typeNotice: String?,
) {
    val tokens = LocalUiTokens.current
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(tokens.grouped)
                .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val resolved = higUnknownCommitMessage(state.lastCheckOutcome)
        when (state.lastCheckOutcome) {
            // r1 N-7: the P8 body announces this sentence through an ASSERTIVE live region; the HIG
            // face keeps the same urgency instead of inheriting the loading family's polite default.
            UnknownCommitCheckOutcome.NONE ->
                HigLoading(
                    style = HigLoadingStyle.Circle,
                    label = resolved,
                    labelLiveRegion = LiveRegionMode.Assertive,
                )
            UnknownCommitCheckOutcome.ABSENT,
            UnknownCommitCheckOutcome.UNAVAILABLE,
            -> {
                HigBanner(kind = HigBannerKind.Error, text = resolved)
                val typeLabel = state.draft?.entryType?.let(::entryTypeLabel)
                if (typeNotice != null && typeLabel != null) {
                    Spacer(Modifier.height(tokens.spacing.s8))
                    HigKvRow(label = typeLabel, value = typeNotice)
                }
                Spacer(Modifier.height(tokens.spacing.s16))
                HigButton(
                    text = HIG_UNKNOWN_COMMIT_RETRY,
                    onClick = onRetryCheck,
                    variant = HigButtonVariant.Tinted,
                    size = HigButtonSize.Medium,
                )
            }
        }
    }
}
