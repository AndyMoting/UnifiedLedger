package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun DarkCandidateActions(
    item: DarkImportCandidateItem,
    confirmBusy: Boolean,
    ignoreBusy: Boolean,
    recheckBusy: Boolean,
    hasUnknown: Boolean,
    onConfirm: () -> Unit,
    onRecheck: () -> Unit,
    onIgnore: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hasUnknown) {
            DarkPrimaryButton(
                text = if (recheckBusy) "核对中…" else "核对状态",
                enabled = !recheckBusy,
                onClick = onRecheck,
                modifier = Modifier.weight(1f),
            )
        } else if (item.canConfirm) {
            DarkPrimaryButton(
                text = if (confirmBusy) "入账中…" else "确认入账",
                enabled = !confirmBusy,
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
            )
            DarkSecondaryButton(
                text = if (ignoreBusy) "忽略中…" else "忽略",
                enabled = !ignoreBusy && !confirmBusy,
                onClick = onIgnore,
                modifier = Modifier.weight(1f),
            )
        } else {
            DarkSecondaryButton(
                text = if (ignoreBusy) "忽略中…" else "忽略",
                enabled = !ignoreBusy,
                onClick = onIgnore,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
