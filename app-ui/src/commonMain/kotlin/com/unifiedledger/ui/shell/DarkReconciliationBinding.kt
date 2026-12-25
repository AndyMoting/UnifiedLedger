package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.unifiedledger.application.P801ReconciliationCandidateEvidence
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.RECONCILIATION_BIND_IRREVERSIBLE_WARNING
import com.unifiedledger.ui.reconciliationFailureText
import com.unifiedledger.ui.reconciliationNoBindableEvidenceText
import com.unifiedledger.ui.theme.DarkLedgerTheme

private const val DARK_RECONCILIATION_BIND_SECTION_TITLE = "绑定导入证据"
private const val DARK_RECONCILIATION_BIND_ACTION_LABEL = "绑定到该账户"

@Composable
internal fun DarkReconciliationBindCard(
    controller: DarkReconciliationController,
    onBind: () -> Unit,
) {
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
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = DARK_RECONCILIATION_BIND_SECTION_TITLE,
            color = colors.muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = RECONCILIATION_BIND_IRREVERSIBLE_WARNING,
            color = colors.signal,
            fontSize = 12.sp,
        )
        val bindableError = controller.bindableError
        if (bindableError != null) {
            Text(
                text = bindableError,
                color = colors.signal,
                fontSize = 13.sp,
            )
            return@Column
        }
        if (controller.bindableEvidence.isEmpty()) {
            Text(
                text = if (controller.detailLoading) "正在读取待绑定证据…" else reconciliationNoBindableEvidenceText(),
                color = colors.muted,
                fontSize = 13.sp,
            )
            return@Column
        }
        controller.bindableEvidence.forEach { evidence ->
            DarkReconciliationBindEvidenceRow(controller = controller, evidence = evidence)
        }
        DarkReconciliationActionButton(
            text = if (controller.binding) "正在绑定…" else DARK_RECONCILIATION_BIND_ACTION_LABEL,
            onClick = onBind,
            enabled = controller.bindEnabled,
        )
    }
}

@Composable
private fun DarkReconciliationBindEvidenceRow(
    controller: DarkReconciliationController,
    evidence: P801ReconciliationCandidateEvidence,
) {
    val colors = DarkLedgerTheme.colors
    val amountMasked = LocalAppearancePreferences.current.amountMasked()
    val isSelected = controller.selectedBindEvidenceId == evidence.evidenceId
    val rowShape = RoundedCornerShape(10.dp)
    val visibleText =
        darkReconciliationEvidenceDisplayText(evidence, amountMasked) +
            (evidence.projection?.rejectionCode?.let { code -> " · " + reconciliationFailureText(code) } ?: "")
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(rowShape)
                .background(if (isSelected) colors.accentSoft else colors.surface2)
                .border(1.dp, if (isSelected) colors.accent else colors.line, rowShape)
                .semantics { selected = isSelected }
                .clickable(
                    enabled = !controller.selectionLocked,
                    role = Role.Button,
                ) { controller.selectBindEvidence(evidence.evidenceId) }
                .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(
            text = visibleText,
            color = colors.ink,
            fontSize = 12.sp,
        )
    }
}
