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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.hig.screens.MiuixDetailValueRow
import com.unifiedledger.ui.miuix.MIUIX_CARD_INSET
import com.unifiedledger.ui.miuix.MIUIX_SECTION_INSET
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixNoticeLine
import com.unifiedledger.ui.miuix.MiuixNoticeTone
import com.unifiedledger.ui.miuix.MiuixPrimaryButton
import com.unifiedledger.ui.miuix.MiuixTextKey
import com.unifiedledger.ui.theme.LocalUiDesignFamily
import com.unifiedledger.ui.theme.UiDesignFamily
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
 * G6's two-key projection: 「再记一笔」 first (primary) when the host can start a new draft from the
 * retained intent, then 「完成」when the host has a completion path. A key whose callback the host did
 * not wire is ABSENT rather than dead, so the face can never show a button that does nothing.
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
 * D-375: the result face paints exactly one primary key whatever the host wired — the one the
 * projection flags, and when it flags none (a host with only the 完成 leg) the list's first key. The
 * projection above keeps its P8 two-key shape; only the renderer's choice of the filled button is
 * derived here, so 「完成」 is never left as a plain text key on a page with no primary action.
 * `-1` for an empty list (no key at all, nothing painted).
 */
internal fun higResultPrimaryIndex(actions: List<HigResultAction>): Int {
    if (actions.isEmpty()) return -1
    val flagged = actions.indexOfFirst { action -> action.primary }
    return if (flagged >= 0) flagged else 0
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
 * the HIG branch renders the same three sentences as one centered line (D-375: a result is a sentence
 * plus keys, no card), with the two §12.1 keys the host supplies ([onRecordAgain], [onDone]) and no key
 * at all when it supplies neither.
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
 * the HIG branch paints the same three sentences as one centered line each — the recorded outcome in
 * the error tone with its re-check key, the in-flight sentence as a plain status line — and the
 * optional refund type notice as one label/value row.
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
    // D-S3-2: same family guard as the result face; the HIG branch is the same sentence in the
    // component-library family's styles, and the P8 body below keeps its exact type slots and progress
    // indicator.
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

/** 居中一面的四周留白、句子与动作之间、动作列的行间。 */
private val HIG_RESULT_PAGE_PADDING = 24.dp
private val HIG_RESULT_MESSAGE_GAP = 24.dp
private val HIG_RESULT_ACTION_GAP = 10.dp

/**
 * The HIG face of the three determinate results (G6; spec §12.1) on the component-library family
 * (D-375): the same sentence as the P8 body, centered and announced ASSERTIVE, with the two §12.1 keys
 * the host supplies below it. A result is one sentence plus keys, so the face carries no card and no
 * panel chrome.
 *
 * D-S4-1-3 wires both: the host hands 「再记一笔」 the retained intent (the event carries it to the
 * reducer, which starts the same type/account draft and replaces this face) and 「完成」 the completion
 * leg (the existing authoritative refresh, whose landing returns to the overview). The face still paints
 * only the keys the host actually wired ([higResultActions]), so an unwired host shows no dead button,
 * and exactly one of them is the filled primary key ([higResultPrimaryIndex]).
 */
@Composable
private fun HigResultFace(
    state: P503AppState,
    onRecordAgain: (() -> Unit)?,
    onDone: (() -> Unit)?,
) {
    val message = higResultMessage(state) ?: return
    val actions = higResultActions(recordAgainAvailable = onRecordAgain != null, doneAvailable = onDone != null)
    val primaryIndex = higResultPrimaryIndex(actions)
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                // 这一面替换整个外壳，自己必须铺底，否则上一页会透出来。
                .background(MiuixTheme.colorScheme.surface)
                .padding(vertical = HIG_RESULT_PAGE_PADDING),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            style = MiuixTheme.textStyles.title3,
            color = MiuixTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .padding(horizontal = MIUIX_SECTION_INSET)
                    .semantics { liveRegion = LiveRegionMode.Assertive },
        )
        if (actions.isNotEmpty()) {
            Spacer(Modifier.height(HIG_RESULT_MESSAGE_GAP))
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = MIUIX_CARD_INSET),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(HIG_RESULT_ACTION_GAP),
            ) {
                actions.forEachIndexed { index, action ->
                    val onClick: () -> Unit = { if (action.primary) onRecordAgain?.invoke() else onDone?.invoke() }
                    if (index == primaryIndex) {
                        MiuixPrimaryButton(
                            text = action.label,
                            onClick = onClick,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        MiuixTextKey(
                            text = action.label,
                            onClick = onClick,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

/**
 * The HIG face of the single-submission lock (G5; spec §9.19) on the component-library family: the same
 * 「正在提交…」 sentence as the P8 body, centered and announced POLITE. The old ring is not drawn here —
 * the sentence is the state, and the family has no separate spinner shape.
 */
@Composable
private fun HigSubmittingFace() {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                .padding(vertical = HIG_RESULT_PAGE_PADDING),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = HIG_SUBMITTING_TEXT,
            style = MiuixTheme.textStyles.title3,
            color = MiuixTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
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
 * The HIG face of an unknown commit (G5; spec §9.21) on the component-library family (D-375): the same
 * sentences as the P8 body — the in-flight sentence as a centered ASSERTIVE status line, the recorded
 * outcome as the error-toned notice line with the re-check key below it — plus the optional refund type
 * notice as one label/value row whose label is the EXISTING type label ([entryTypeLabel], no new product
 * copy). A tap while the check is still in flight is impossible: that state renders no key at all, so
 * the face never carries a dead affordance.
 */
@Composable
private fun HigUnknownCommitFace(
    state: P503AppState.UnknownCommit,
    onRetryCheck: () -> Unit,
    typeNotice: String?,
) {
    val resolved = higUnknownCommitMessage(state.lastCheckOutcome)
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                .padding(vertical = HIG_RESULT_PAGE_PADDING),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when (state.lastCheckOutcome) {
            // r1 N-7: the P8 body announces this sentence through an ASSERTIVE live region; the HIG
            // face keeps the same urgency instead of inheriting a polite default.
            UnknownCommitCheckOutcome.NONE ->
                Text(
                    text = resolved,
                    style = MiuixTheme.textStyles.title3,
                    color = MiuixTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .padding(horizontal = MIUIX_SECTION_INSET)
                            .semantics { liveRegion = LiveRegionMode.Assertive },
                )
            UnknownCommitCheckOutcome.ABSENT,
            UnknownCommitCheckOutcome.UNAVAILABLE,
            -> {
                // 已落定的结果是一条错误语气的说明行：文案仍只是状态，重试入口是它下面的主键。
                MiuixNoticeLine(text = resolved, tone = MiuixNoticeTone.Error)
                val typeLabel = state.draft?.entryType?.let(::entryTypeLabel)
                if (typeNotice != null && typeLabel != null) {
                    MiuixCardGroup {
                        MiuixDetailValueRow(label = typeLabel, value = typeNotice)
                    }
                }
                Spacer(Modifier.height(HIG_RESULT_MESSAGE_GAP))
                MiuixPrimaryButton(
                    text = HIG_UNKNOWN_COMMIT_RETRY,
                    onClick = onRetryCheck,
                    modifier = Modifier.padding(horizontal = MIUIX_CARD_INSET),
                )
            }
        }
    }
}
