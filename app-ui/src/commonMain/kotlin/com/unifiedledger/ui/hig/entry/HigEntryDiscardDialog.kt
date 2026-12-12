package com.unifiedledger.ui.hig.entry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** D-375 第 11 条: 离开一笔填了东西的草稿前先问一句，按钮说接下来做什么而不是说不要什么。 */
internal const val HIG_ENTRY_DISCARD_TITLE: String = "放弃这笔记录？"
internal const val HIG_ENTRY_DISCARD_BODY: String = "已填写的内容不会保存。"
internal const val HIG_ENTRY_DISCARD_CONFIRM: String = "放弃"
internal const val HIG_ENTRY_DISCARD_KEEP: String = "继续编辑"

/**
 * The discard confirmation the HIG editor shows on 取消 and on system back while the draft carries
 * content. It is the only dialog the entry flow owns on top of the sheet, so it stays a plain modal
 * card: title, one line of state, and the two exits.
 */
@Composable
internal fun HigEntryDiscardDialog(
    onDiscard: () -> Unit,
    onKeep: () -> Unit,
) {
    Dialog(onDismissRequest = onKeep) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            insideMargin = PaddingValues(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Text(
                text = HIG_ENTRY_DISCARD_TITLE,
                style = MiuixTheme.textStyles.title4,
                color = MiuixTheme.colorScheme.onSurfaceContainer,
            )
            Text(
                text = HIG_ENTRY_DISCARD_BODY,
                modifier = Modifier.padding(top = 6.dp),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceContainerVariant,
            )
            Row(
                modifier = Modifier.padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = onKeep,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(HIG_ENTRY_DISCARD_KEEP)
                }
                Button(
                    onClick = onDiscard,
                    modifier = Modifier.weight(1f),
                    colors =
                        ButtonDefaults.buttonColors(
                            color = MiuixTheme.colorScheme.primary,
                            contentColor = MiuixTheme.colorScheme.onPrimary,
                        ),
                ) {
                    Text(HIG_ENTRY_DISCARD_CONFIRM)
                }
            }
        }
    }
}
