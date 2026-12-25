package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.P801ReconciledLegAudit
import com.unifiedledger.ui.RECONCILIATION_AUDIT_HEADER
import com.unifiedledger.ui.reconciliationAuditDecisionLines
import com.unifiedledger.ui.reconciliationAuditEmptyHistoryText
import com.unifiedledger.ui.reconciliationAuditHeadlineText
import com.unifiedledger.ui.reconciliationAuditLinkHistoryText
import com.unifiedledger.ui.reconciliationAuditNoLinkText
import com.unifiedledger.ui.reconciliationAuditSourceText
import com.unifiedledger.ui.reconciliationAuditStatusHistoryText
import com.unifiedledger.ui.theme.DarkLedgerTheme

@Composable
internal fun DarkReconciliationAuditCard(controller: DarkReconciliationController) {
    val colors = DarkLedgerTheme.colors
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.line2, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = RECONCILIATION_AUDIT_HEADER,
            color = colors.muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        val audit = controller.audit
        val auditError = controller.auditError
        if (auditError != null) {
            Text(
                text = auditError,
                color = if (controller.auditNotFound) colors.muted else colors.signal,
                fontSize = 13.sp,
            )
        } else if (audit == null) {
            Text(
                text = if (controller.detailLoading) "正在读取对账记录…" else "—",
                color = colors.muted,
                fontSize = 13.sp,
            )
        } else {
            DarkReconciliationAuditLines(audit = audit)
        }
    }
}

@Composable
private fun DarkReconciliationAuditLines(audit: P801ReconciledLegAudit) {
    val colors = DarkLedgerTheme.colors
    Text(
        text = reconciliationAuditHeadlineText(audit, DARK_RECONCILIATION_PROFILE),
        color = colors.ink,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
    )
    if (audit.evidence.isEmpty()) {
        Text(
            text = reconciliationAuditNoLinkText(),
            color = colors.ink2,
            fontSize = 12.sp,
        )
    } else {
        audit.evidence.forEach { link ->
            Text(
                text = reconciliationAuditSourceText(link),
                color = colors.ink2,
                fontSize = 12.sp,
            )
            reconciliationAuditDecisionLines(link, DARK_RECONCILIATION_PROFILE).forEach { line ->
                Text(
                    text = line,
                    color = colors.ink2,
                    fontSize = 12.sp,
                )
            }
            if (link.history.isEmpty()) {
                Text(
                    text = "—（尚无关联记录）",
                    color = colors.muted,
                    fontSize = 11.sp,
                )
            } else {
                link.history.forEach { entry ->
                    Text(
                        text = reconciliationAuditLinkHistoryText(entry, DARK_RECONCILIATION_PROFILE),
                        color = colors.muted,
                        fontSize = 11.sp,
                    )
                }
            }
        }
    }
    val reconciliation = audit.reconciliation
    if (reconciliation == null) {
        Text(
            text = "—（尚无对账记录）",
            color = colors.muted,
            fontSize = 11.sp,
        )
    } else if (reconciliation.history.isEmpty()) {
        Text(
            text = reconciliationAuditEmptyHistoryText(),
            color = colors.muted,
            fontSize = 11.sp,
        )
    } else {
        reconciliation.history.forEach { entry ->
            Text(
                text = reconciliationAuditStatusHistoryText(entry, DARK_RECONCILIATION_PROFILE),
                color = colors.muted,
                fontSize = 11.sp,
            )
        }
    }
}
