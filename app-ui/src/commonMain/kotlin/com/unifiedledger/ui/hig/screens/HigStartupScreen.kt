package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import com.unifiedledger.ui.P503StartupState
import com.unifiedledger.ui.components.hig.HigBanner
import com.unifiedledger.ui.components.hig.HigBannerKind
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigGroupedList
import com.unifiedledger.ui.components.hig.HigLoading
import com.unifiedledger.ui.components.hig.HigLoadingStyle
import com.unifiedledger.ui.components.hig.HigRow
import com.unifiedledger.ui.restoreRecoveryAdoptVisible
import com.unifiedledger.ui.restoreRecoveryCandidateLines
import com.unifiedledger.ui.restoreRecoveryDiscardVisible
import com.unifiedledger.ui.theme.LocalUiTokens

// S4-2 (D-S4-2-1/D-S4-2-2; spec §10.7): the HIG face of the startup surface. D-S4-2-4 pins every
// sentence: the four state sentences, 重试/退出 and the two pointer-recovery keys are the P8 body's
// exact strings (see the constants below), so the device readiness contract and every wait-for-text
// traversal keep matching. Only the container and the loading shape change: the §9.19 ring replaces
// the M3 spinner (an infinite ring IS the §9.19 进行中 form; the skeleton is the first-paint placeholder
// for content, and this face has no content list to skeletonize), the error/recovery sentences take
// the §9.21 error banner, and the keys take §9.13.
//
// The recovery candidates keep the P8 body's one-per-line list, now as §9.6 rows in one grouped card.

/** The P8 body's 启动中 sentence, verbatim (announced POLITE in both families). */
internal const val HIG_STARTUP_STARTING: String = "正在打开本地账本…"

/** D-S4-2-4: the ready sentence, verbatim — the device-ready contract's visible text. */
internal const val HIG_STARTUP_READY: String = "本地账本已就绪"

/** The P8 body's single startup-failure sentence, verbatim. */
internal const val HIG_STARTUP_ERROR: String = "无法打开本地账本（本地数据库不可用）"

/** The P8 body's pointerless-generations sentence, verbatim. */
internal const val HIG_STARTUP_POINTER_MISSING: String = "无法打开本地账本：缺少活动代指针，但磁盘上存在候选代目录。"

/** The P8 body's retry key, verbatim. */
internal const val HIG_STARTUP_RETRY: String = "重试"

/** The P8 body's exit key, verbatim. */
internal const val HIG_STARTUP_EXIT: String = "退出"

/** The P8 body's adopt key, verbatim. */
internal const val HIG_STARTUP_ADOPT: String = "采纳通过验证的代目录"

/** The P8 body's discard key, verbatim. */
internal const val HIG_STARTUP_DISCARD: String = "废弃无法验证的代目录并重跑旧库升级"

/**
 * The one visible sentence of a startup state (total over the sealed state: the ready state has its
 * own sentence, the three wait states their frozen ones). The HIG face paints exactly this projection
 * in all four branches — loading label, ready line and both fail-closed banners — so the assertion on
 * it covers what the screen renders (r1 N-3).
 */
internal fun higStartupMessage(state: P503StartupState): String =
    when (state) {
        P503StartupState.Starting -> HIG_STARTUP_STARTING
        P503StartupState.Ready -> HIG_STARTUP_READY
        P503StartupState.StartupError -> HIG_STARTUP_ERROR
        is P503StartupState.PointerRecovery -> HIG_STARTUP_POINTER_MISSING
    }

/**
 * The announcement urgency each state keeps from the P8 body: POLITE while starting, ASSERTIVE on
 * both fail-closed faces, and no live region on the ready line. Pure.
 */
internal fun higStartupLiveRegion(state: P503StartupState): LiveRegionMode? =
    when (state) {
        P503StartupState.Starting -> LiveRegionMode.Polite
        P503StartupState.Ready -> null
        P503StartupState.StartupError -> LiveRegionMode.Assertive
        is P503StartupState.PointerRecovery -> LiveRegionMode.Assertive
    }

/**
 * D-S4-2-1: the HIG face of the startup surface, entered from the host's per-screen guard. The three
 * wait states are all reachable and unchanged: 正在打开… (loading), 无法打开本地账本 (failure), and
 * 重试 (retry). The pointerless-recovery branch renders the same two user-confirmed keys the P8 body
 * decides through [restoreRecoveryAdoptVisible]/[restoreRecoveryDiscardVisible].
 */
@Composable
internal fun HigStartupScreen(
    state: P503StartupState,
    onRetry: () -> Unit,
    onExit: () -> Unit,
    onAdoptPointer: (() -> Unit)? = null,
    onDiscardAndReUpgrade: (() -> Unit)? = null,
) {
    val tokens = LocalUiTokens.current
    Column(
        modifier = Modifier.fillMaxSize().background(tokens.grouped).padding(tokens.spacing.s16),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when (state) {
            P503StartupState.Starting ->
                HigLoading(
                    style = HigLoadingStyle.Circle,
                    label = higStartupMessage(state),
                    // The projection returns null for Ready (nothing to announce); the loading label is
                    // the polite form it would inherit anyway.
                    labelLiveRegion = higStartupLiveRegion(state) ?: LiveRegionMode.Polite,
                )
            P503StartupState.Ready ->
                Text(higStartupMessage(state), style = tokens.type.headline, color = tokens.label)
            P503StartupState.StartupError -> {
                HigBanner(kind = HigBannerKind.Error, text = higStartupMessage(state))
                Spacer(Modifier.height(tokens.spacing.s16))
                HigButton(
                    text = HIG_STARTUP_RETRY,
                    onClick = onRetry,
                    variant = HigButtonVariant.Filled,
                    size = HigButtonSize.Large,
                )
                Spacer(Modifier.height(tokens.spacing.s8))
                HigButton(
                    text = HIG_STARTUP_EXIT,
                    onClick = onExit,
                    variant = HigButtonVariant.Plain,
                    size = HigButtonSize.Large,
                )
            }
            is P503StartupState.PointerRecovery -> {
                HigBanner(kind = HigBannerKind.Error, text = higStartupMessage(state))
                Spacer(Modifier.height(tokens.spacing.s8))
                val candidateLines = restoreRecoveryCandidateLines(state.state)
                if (candidateLines.isNotEmpty()) {
                    // r1 P2-1: `flush` — the page already carries the §9.6 inset (see the file header).
                    HigGroupedList(flush = true) {
                        candidateLines.forEachIndexed { index, line ->
                            HigRow(title = line, showDivider = index < candidateLines.lastIndex)
                        }
                    }
                }
                Spacer(Modifier.height(tokens.spacing.s16))
                if (restoreRecoveryAdoptVisible(state.state)) {
                    HigButton(
                        text = HIG_STARTUP_ADOPT,
                        onClick = { onAdoptPointer?.invoke() },
                        variant = HigButtonVariant.Filled,
                        size = HigButtonSize.Large,
                        enabled = onAdoptPointer != null,
                    )
                    Spacer(Modifier.height(tokens.spacing.s8))
                }
                if (restoreRecoveryDiscardVisible(state.state)) {
                    // D-S4-2-3: discarding a generation directory is the destructive choice of this
                    // face, so it takes the §9.13 destructive variant instead of the main one.
                    HigButton(
                        text = HIG_STARTUP_DISCARD,
                        onClick = { onDiscardAndReUpgrade?.invoke() },
                        variant = HigButtonVariant.Destructive,
                        size = HigButtonSize.Large,
                        enabled = onDiscardAndReUpgrade != null,
                    )
                    Spacer(Modifier.height(tokens.spacing.s8))
                }
                HigButton(
                    text = HIG_STARTUP_RETRY,
                    onClick = onRetry,
                    variant = HigButtonVariant.Gray,
                    size = HigButtonSize.Large,
                )
                Spacer(Modifier.height(tokens.spacing.s8))
                HigButton(
                    text = HIG_STARTUP_EXIT,
                    onClick = onExit,
                    variant = HigButtonVariant.Plain,
                    size = HigButtonSize.Large,
                )
            }
        }
    }
}
