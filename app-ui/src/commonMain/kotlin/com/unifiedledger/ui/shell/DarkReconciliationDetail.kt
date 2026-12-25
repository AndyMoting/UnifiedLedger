package com.unifiedledger.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.P801AccountReconciliationQueueRow
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkReconciliationDetailTopBar(onBack: () -> Unit) {
    val colors = DarkLedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DarkBackButton(onClick = onBack)
        Spacer(Modifier.width(12.dp))
        Text(
            text = "核对详情",
            color = colors.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
internal fun DarkReconciliationDetailBody(
    controller: DarkReconciliationController,
    leg: P801AccountReconciliationQueueRow,
    onBind: () -> Unit,
    onConfirm: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val amountMasked = LocalAppearancePreferences.current.amountMasked()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "rec-detail-leg") {
            Text(
                text = darkReconciliationQueueRowDisplayText(leg, amountMasked),
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        controller.detailNotice?.let { notice ->
            item(key = "rec-detail-notice") {
                DarkReconciliationNotice(text = notice, isError = controller.detailNoticeIsError)
            }
        }
        if (controller.detailLoading) {
            item(key = "rec-detail-loading") {
                DarkReconciliationMessage("正在读取核对详情…")
            }
        }
        item(key = "rec-audit") {
            DarkReconciliationAuditCard(controller = controller)
        }
        item(key = "rec-candidates") {
            DarkReconciliationProposalsCard(
                controller = controller,
                onConfirm = onConfirm,
            )
        }
        item(key = "rec-bind") {
            DarkReconciliationBindCard(
                controller = controller,
                onBind = onBind,
            )
        }
    }
}
