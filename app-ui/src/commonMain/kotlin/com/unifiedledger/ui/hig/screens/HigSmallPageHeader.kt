package com.unifiedledger.ui.hig.screens

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.unifiedledger.ui.components.hig.HigButton
import com.unifiedledger.ui.components.hig.HigButtonSize
import com.unifiedledger.ui.components.hig.HigButtonVariant
import com.unifiedledger.ui.components.hig.HigLargeTitle
import com.unifiedledger.ui.theme.LocalUiTokens

/**
 * The one page header of the SEVEN SMALL SURFACES THAT STILL SPEAK THE OLD FAMILY: the §9.6 large title
 * on the left and the EXISTING 返回 word as a plain §9.13 key on the right, rendered only when the host
 * wired the exit (the no-dead-affordance convention) and gated exactly like the P8 body's
 * `OutlinedButton`.
 *
 * 2026-12-12 外观迁移（D-375）：备份 / 导出 / 恢复 / 回收站这一组已经改成新族的「‹ 返回」加大标题
 * （见 [com.unifiedledger.ui.miuix.MiuixBackLink]），这个页头留在尚未迁移的页面上继续用；两族并存
 * 期间它必须是完全不变的那一份，所以随本批从 `HigBackupExportScreen.kt` 原样搬到这里。
 *
 * A §9.1 top bar would have been the prettier chrome, but its back control has no disabled state and
 * four of these faces keep 返回 disabled while an operation is in flight (提交中不重入), so the
 * header keeps the P8 gate instead of dropping it for a skin (D-S4-2-2/D-S4-2-7).
 */
@Composable
internal fun HigSmallPageHeader(
    title: String,
    onBack: (() -> Unit)?,
    backEnabled: Boolean = true,
) {
    val tokens = LocalUiTokens.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(end = tokens.spacing.s16),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HigLargeTitle(title = title, modifier = Modifier.weight(1f))
        if (onBack != null) {
            HigButton(
                text = HIG_SMALL_PAGE_BACK,
                onClick = onBack,
                variant = HigButtonVariant.Plain,
                size = HigButtonSize.Medium,
                enabled = backEnabled,
            )
        }
    }
}
