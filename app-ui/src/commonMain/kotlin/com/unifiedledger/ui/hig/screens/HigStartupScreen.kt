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
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.P503StartupState
import com.unifiedledger.ui.miuix.MIUIX_SECTION_INSET
import com.unifiedledger.ui.miuix.MiuixCardGroup
import com.unifiedledger.ui.miuix.MiuixNoticeLine
import com.unifiedledger.ui.miuix.MiuixNoticeTone
import com.unifiedledger.ui.miuix.MiuixPrimaryButton
import com.unifiedledger.ui.miuix.MiuixRowDivider
import com.unifiedledger.ui.miuix.MiuixTextKey
import com.unifiedledger.ui.restoreRecoveryAdoptVisible
import com.unifiedledger.ui.restoreRecoveryCandidateLines
import com.unifiedledger.ui.restoreRecoveryDiscardVisible
import top.yukonga.miuix.kmp.theme.MiuixTheme

// S4-2 (D-S4-2-1/D-S4-2-2; spec §10.7): the HIG face of the startup surface. D-S4-2-4 pins every
// sentence: the four state sentences, 重试/退出 and the two pointer-recovery keys are the P8 body's
// exact strings (see the constants below), so the device readiness contract and every wait-for-text
// traversal keep matching.
//
// 2026-12-12 外观迁移（D-375）：这一面不再画玻璃、不画启动页顶栏，也不再有环形与横幅——整页是居中的
// 一张状态面：打开中与已就绪各是一句居中的状态行（播报语气照 P8 不变），两种失败态是 error 色的说明
// 行加它下面的键。加载与失败文案只陈述状态，不写操作说明（第 13 条），重试入口由「重试」键承担。
//
// The recovery candidates keep the P8 body's one-per-line list, now as rows in one card, and the
// destructive 废弃 key sits last in the action column (D-375's danger ordering); every key keeps the
// P8 body's own enable gate.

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

/** 居中一面的四周留白：句子不贴边，键不贴底。 */
private val HIG_STARTUP_PAGE_PADDING = 24.dp

/** 说明行与它下面的卡片/键之间的一档呼吸。 */
private val HIG_STARTUP_BLOCK_GAP = 16.dp

/** 键与键之间的 8dp。 */
private val HIG_STARTUP_KEY_GAP = 8.dp

/**
 * The one visible sentence of a startup state (total over the sealed state: the ready state has its
 * own sentence, the three wait states their frozen ones). The HIG face paints exactly this projection
 * in all four branches — the loading line, the ready line and both fail-closed lines — so the
 * assertion on it covers what the screen renders (r1 N-3).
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
 * wait states are all reachable and unchanged: 正在打开… (its one status line), 无法打开本地账本 (the
 * error line plus its 重试 key) and 重试 (retry). The pointerless-recovery branch renders the same two
 * user-confirmed keys the P8 body decides through [restoreRecoveryAdoptVisible] /
 * [restoreRecoveryDiscardVisible].
 */
@Composable
internal fun HigStartupScreen(
    state: P503StartupState,
    onRetry: () -> Unit,
    onExit: () -> Unit,
    onAdoptPointer: (() -> Unit)? = null,
    onDiscardAndReUpgrade: (() -> Unit)? = null,
) {
    // 打开中与已就绪各是一句居中状态行；语气仍取自这一条纯投影（已就绪没有播报）。
    val region = higStartupLiveRegion(state)
    val announcement: Modifier = if (region == null) Modifier else Modifier.semantics { liveRegion = region }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                // 启动面替换整个外壳，自己必须铺底，否则宿主窗口的底色会透出来。
                .background(MiuixTheme.colorScheme.surface)
                .padding(vertical = HIG_STARTUP_PAGE_PADDING),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when (state) {
            P503StartupState.Starting,
            P503StartupState.Ready,
            ->
                Text(
                    text = higStartupMessage(state),
                    style = MiuixTheme.textStyles.title3,
                    color = MiuixTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = MIUIX_SECTION_INSET).then(announcement),
                )
            P503StartupState.StartupError -> {
                MiuixNoticeLine(text = higStartupMessage(state), tone = MiuixNoticeTone.Error)
                Spacer(Modifier.height(HIG_STARTUP_BLOCK_GAP))
                MiuixPrimaryButton(text = HIG_STARTUP_RETRY, onClick = onRetry)
                Spacer(Modifier.height(HIG_STARTUP_KEY_GAP))
                MiuixTextKey(text = HIG_STARTUP_EXIT, onClick = onExit)
            }
            is P503StartupState.PointerRecovery -> {
                MiuixNoticeLine(text = higStartupMessage(state), tone = MiuixNoticeTone.Error)
                Spacer(Modifier.height(HIG_STARTUP_KEY_GAP))
                val candidateLines = restoreRecoveryCandidateLines(state.state)
                if (candidateLines.isNotEmpty()) {
                    MiuixCardGroup {
                        candidateLines.forEachIndexed { index, line ->
                            if (index > 0) MiuixRowDivider()
                            MiuixCardText(text = line, color = MiuixTheme.colorScheme.onBackground)
                        }
                    }
                }
                Spacer(Modifier.height(HIG_STARTUP_BLOCK_GAP))
                if (restoreRecoveryAdoptVisible(state.state)) {
                    MiuixPrimaryButton(
                        text = HIG_STARTUP_ADOPT,
                        onClick = { onAdoptPointer?.invoke() },
                        enabled = onAdoptPointer != null,
                    )
                    Spacer(Modifier.height(HIG_STARTUP_KEY_GAP))
                }
                MiuixTextKey(text = HIG_STARTUP_RETRY, onClick = onRetry)
                Spacer(Modifier.height(HIG_STARTUP_KEY_GAP))
                MiuixTextKey(text = HIG_STARTUP_EXIT, onClick = onExit)
                if (restoreRecoveryDiscardVisible(state.state)) {
                    // D-S4-2-3 / D-375：丢弃代目录是这一面唯一的危险动作，用 error 色文字并排在最后一行。
                    Spacer(Modifier.height(HIG_STARTUP_KEY_GAP))
                    MiuixTextKey(
                        text = HIG_STARTUP_DISCARD,
                        onClick = { onDiscardAndReUpgrade?.invoke() },
                        enabled = onDiscardAndReUpgrade != null,
                        danger = true,
                    )
                }
            }
        }
    }
}
