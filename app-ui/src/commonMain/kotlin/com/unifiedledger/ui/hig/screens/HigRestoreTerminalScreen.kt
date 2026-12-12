package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.miuix.MiuixNoticeLine
import com.unifiedledger.ui.miuix.MiuixNoticeTone
import com.unifiedledger.ui.miuix.MiuixTextKey
import com.unifiedledger.ui.restoreRecoveryText
import top.yukonga.miuix.kmp.theme.MiuixTheme

// S4-2 (D-S4-2-1/D-S4-2-2; spec §10.7): the session-terminal face after a rollback that also failed.
// The copy is the SAME [restoreRecoveryText] sentence the P8 body paints, and the face stays exactly as
// business-free: the runtime behind it is Closed or StartupError, so there is no key here except the
// platform exit (the P8 body's 退出 text button).
//
// 2026-12-12 外观迁移（D-375）：整页只剩一句话和一个键，所以没有页头也没有卡片——错误句用 error 色
// 并以 alert 播报，「退出」是文字键。文案与「只有一个出口」的事实一个字都没动。

/** The P8 body's only key on this face, verbatim. */
internal const val HIG_RESTORE_TERMINAL_EXIT: String = "退出"

/** 整页留白：句子与键在中间，四周留一档，不贴边。 */
private val HIG_RESTORE_TERMINAL_PAGE_PADDING = 24.dp

/** 句子与键之间的 16dp。 */
private val HIG_RESTORE_TERMINAL_GAP = 16.dp

/**
 * D-S4-2-1: the fail-closed session terminal, entered from the host's per-screen guard. The error line
 * keeps the ASSERTIVE announcement the P8 body states on the same sentence.
 */
@Composable
internal fun HigRestoreTerminalScreen(
    state: P503AppState.RestoreSessionTerminal,
    onExit: () -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .background(MiuixTheme.colorScheme.surface)
                .padding(vertical = HIG_RESTORE_TERMINAL_PAGE_PADDING),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        MiuixNoticeLine(text = restoreRecoveryText(state.cause), tone = MiuixNoticeTone.Error)
        Spacer(Modifier.height(HIG_RESTORE_TERMINAL_GAP))
        MiuixTextKey(text = HIG_RESTORE_TERMINAL_EXIT, onClick = onExit)
    }
}
