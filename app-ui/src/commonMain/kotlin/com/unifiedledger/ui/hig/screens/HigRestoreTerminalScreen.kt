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
import com.unifiedledger.ui.P503AppState
import com.unifiedledger.ui.components.hig.HigBanner
import com.unifiedledger.ui.components.hig.HigBannerKind
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.restoreRecoveryText
import com.unifiedledger.ui.theme.LocalUiTokens

// S4-2 (D-S4-2-1/D-S4-2-2; spec §10.7): the HIG face of the session-terminal face after a rollback
// that also failed. The copy is the SAME [restoreRecoveryText] sentence the P8 body paints, and the
// face stays exactly as business-free: the runtime behind it is Closed or StartupError, so there is
// no key here except the platform exit (the P8 body's 退出 text button).

/** The P8 body's only key on this face, verbatim. */
internal const val HIG_RESTORE_TERMINAL_EXIT: String = "退出"

/**
 * D-S4-2-1: the HIG face of the fail-closed session terminal, entered from the host's per-screen
 * guard. §9.21's error banner is [com.unifiedledger.ui.components.hig.HigBannerAnnouncement.Alert]
 * (assertive), which is the urgency the P8 body states on the same sentence.
 */
@Composable
internal fun HigRestoreTerminalScreen(
    state: P503AppState.RestoreSessionTerminal,
    onExit: () -> Unit,
) {
    val tokens = LocalUiTokens.current
    Column(
        modifier = Modifier.fillMaxSize().background(tokens.grouped).padding(tokens.spacing.s16),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        HigBanner(kind = HigBannerKind.Error, text = restoreRecoveryText(state.cause))
        Spacer(Modifier.height(tokens.spacing.s16))
        HigButton(
            text = HIG_RESTORE_TERMINAL_EXIT,
            onClick = onExit,
            variant = HigButtonVariant.Plain,
            size = HigButtonSize.Large,
        )
    }
}
