package com.unifiedledger.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import com.unifiedledger.application.P408MatchCandidate
import com.unifiedledger.application.P408MatchDisposition
import com.unifiedledger.application.P801CandidateProposal
import com.unifiedledger.ui.LocalAppearancePreferences
import com.unifiedledger.ui.RECONCILIATION_CANDIDATES_HEADER
import com.unifiedledger.ui.reconciliationDispositionText
import com.unifiedledger.ui.reconciliationNoCandidateEvidenceText
import com.unifiedledger.ui.reconciliationUnresolvedCauseText
import com.unifiedledger.ui.theme.DarkLedgerTheme

private const val DARK_RECONCILIATION_CONFIRM_ACTION_LABEL = "确认核对"

@Composable
internal fun DarkReconciliationProposalsCard(
    controller: DarkReconciliationController,
    onConfirm: () -> Unit,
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
            text = RECONCILIATION_CANDIDATES_HEADER,
            color = colors.muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
        val proposalsError = controller.proposalsError
        if (proposalsError != null) {
            Text(
                text = proposalsError,
                color = colors.signal,
                fontSize = 13.sp,
            )
            return@Column
        }
        if (controller.proposals.isEmpty()) {
            Text(
                text = if (controller.detailLoading) "正在读取候选证据…" else reconciliationNoCandidateEvidenceText(),
                color = colors.muted,
                fontSize = 13.sp,
            )
            return@Column
        }
        controller.proposals.forEachIndexed { proposalIndex, proposal ->
            DarkReconciliationProposalBlock(
                controller = controller,
                proposalIndex = proposalIndex,
                proposal = proposal,
                onConfirm = onConfirm,
            )
        }
    }
}

@Composable
private fun DarkReconciliationProposalBlock(
    controller: DarkReconciliationController,
    proposalIndex: Int,
    proposal: P801CandidateProposal,
    onConfirm: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val amountMasked = LocalAppearancePreferences.current.amountMasked()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = darkReconciliationEvidenceDisplayText(proposal.evidence, amountMasked),
            color = colors.ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        val disposition = proposal.match.disposition
        val reason = proposal.match.reason
        Text(
            text = reconciliationDispositionText(disposition, reason),
            color = if (disposition == P408MatchDisposition.UNRESOLVED) colors.signal else colors.ink2,
            fontSize = 12.sp,
        )
        if (disposition == P408MatchDisposition.UNRESOLVED) {
            Text(
                text = reconciliationUnresolvedCauseText(reason),
                color = colors.muted,
                fontSize = 11.sp,
            )
        }
        proposal.match.candidates.forEachIndexed { candidateIndex, candidate ->
            val isSelected =
                controller.selectedProposalIndex == proposalIndex &&
                    controller.selectedCandidateIndex == candidateIndex
            val rowShape = RoundedCornerShape(10.dp)
            Column(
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
                        ) {
                            controller.selectCandidate(proposalIndex, candidateIndex)
                        }.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = darkReconciliationCandidateDisplayText(candidate, amountMasked),
                    color = colors.ink,
                    fontSize = 12.sp,
                )
            }
            if (isSelected) {
                DarkReconciliationConfirmBlock(
                    controller = controller,
                    proposal = proposal,
                    candidate = candidate,
                    onConfirm = onConfirm,
                )
            }
        }
    }
}

@Composable
private fun DarkReconciliationConfirmBlock(
    controller: DarkReconciliationController,
    proposal: P801CandidateProposal,
    candidate: P408MatchCandidate,
    onConfirm: () -> Unit,
) {
    val colors = DarkLedgerTheme.colors
    val amountMasked = LocalAppearancePreferences.current.amountMasked()
    val blockReason = controller.selectedConfirmBlockReason
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.bg)
                .border(1.dp, colors.line2, RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        darkReconciliationConfirmDisplayLines(proposal, candidate, amountMasked).forEach { line ->
            Text(
                text = line,
                color = colors.ink2,
                fontSize = 11.sp,
            )
        }
        if (blockReason != null) {
            Text(
                text = blockReason,
                color = colors.muted,
                fontSize = 11.sp,
            )
        }
        DarkReconciliationActionButton(
            text = if (controller.confirming) "正在核对…" else DARK_RECONCILIATION_CONFIRM_ACTION_LABEL,
            onClick = onConfirm,
            enabled = controller.confirmEnabled,
        )
    }
}
