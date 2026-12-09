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
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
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
 */
@Composable
internal fun P503UnknownCommitScreen(
    state: P503AppState.UnknownCommit,
    onRetryCheck: () -> Unit,
    // P8-03 i2b (D-312; spec section 2.6): the refund type's own frozen sentence, appended by
    // the host. Null keeps every other type's exact pre-P8-03 copy.
    typeNotice: String? = null,
) {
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
 * D-S3-7 says 「再记一笔」 is the existing `onSaveAndRecordAgain` path and 「完成」 the existing
 * completion path. Today neither is reachable FROM this state — `Created`/`NoChange` are field-less
 * transient objects, the reducer ABSORBS `SaveAndRecordAgain` on them, and no `Back` leg exists — so
 * this face renders exactly the keys the host can actually honour: none in this batch, and both as soon
 * as the host carries a retained intent and a completion leg. That gap is registered as an open issue
 * rather than papered over with a dead button (the no-dead-affordance convention).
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

/** The HIG face of the single-submission lock: the same sentence, in the token layer's roles. */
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
        CircularProgressIndicator()
        Spacer(Modifier.height(16.dp))
        Text(
            "正在提交…",
            style = tokens.type.body,
            color = tokens.label2,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}
