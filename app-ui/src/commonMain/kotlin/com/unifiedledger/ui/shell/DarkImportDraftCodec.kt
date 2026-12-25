package com.unifiedledger.ui.shell

import com.unifiedledger.application.ImportCandidateId
import com.unifiedledger.domain.AccountId
import com.unifiedledger.domain.CategoryId
import com.unifiedledger.domain.TransactionId

internal fun darkEncodeDirtyDrafts(drafts: Map<ImportCandidateId, DarkDirtyDraftSnapshot>): String =
    if (drafts.isEmpty()) {
        ""
    } else {
        drafts.entries.joinToString("\n") { (candidateId, snapshot) ->
            val decision = snapshot.decision
            darkSaveEscape(candidateId.value) +
                "=" +
                darkJoinFields(
                    listOf(
                        snapshot.editVersion.toString(),
                        decision.categoryId?.value.orEmpty(),
                        decision.fundingAccountId?.value.orEmpty(),
                        decision.fromAccountId?.value.orEmpty(),
                        decision.toAccountId?.value.orEmpty(),
                        decision.creditLiabilityAccountId?.value.orEmpty(),
                        decision.assetAccountId?.value.orEmpty(),
                        decision.originalTransactionId?.value.orEmpty(),
                        decision.assetLegMinor?.toString().orEmpty(),
                        decision.creditLegMinor?.toString().orEmpty(),
                        decision.confirmedAtText,
                        decision.assetLegAmountText,
                        decision.creditLegAmountText,
                        if (snapshot.editedCategory) "1" else "0",
                        snapshot.editedSlots.joinToString(",") { it.name },
                        if (snapshot.editedRefund) "1" else "0",
                        if (snapshot.editedAssetLeg) "1" else "0",
                        if (snapshot.editedCreditLeg) "1" else "0",
                    ),
                )
        }
    }

internal fun darkDecodeDirtyDrafts(value: String): Map<ImportCandidateId, DarkDirtyDraftSnapshot> {
    if (value.isBlank()) return emptyMap()
    val result = LinkedHashMap<ImportCandidateId, DarkDirtyDraftSnapshot>()
    for (line in value.split('\n')) {
        if (line.isEmpty()) continue
        val separator = line.indexOf('=')
        if (separator <= 0) continue
        val candidateId = ImportCandidateId(darkSaveUnescape(line.substring(0, separator)))
        val fields = darkSplitFields(line.substring(separator + 1))
        if (fields.size < 13) continue
        val editVersion = fields[0].toLongOrNull() ?: continue
        val decision =
            DarkImportConfirmDecision(
                categoryId = fields[1].takeIf { it.isNotEmpty() }?.let(::CategoryId),
                fundingAccountId = fields[2].takeIf { it.isNotEmpty() }?.let(::AccountId),
                fromAccountId = fields[3].takeIf { it.isNotEmpty() }?.let(::AccountId),
                toAccountId = fields[4].takeIf { it.isNotEmpty() }?.let(::AccountId),
                creditLiabilityAccountId = fields[5].takeIf { it.isNotEmpty() }?.let(::AccountId),
                assetAccountId = fields[6].takeIf { it.isNotEmpty() }?.let(::AccountId),
                originalTransactionId = fields[7].takeIf { it.isNotEmpty() }?.let(::TransactionId),
                assetLegMinor = fields[8].toLongOrNull(),
                creditLegMinor = fields[9].toLongOrNull(),
                confirmedAtText = fields[10],
                assetLegAmountText = fields[11],
                creditLegAmountText = fields[12],
            )
        val editedSlots =
            fields
                .getOrNull(14)
                .orEmpty()
                .split(',')
                .mapNotNull { name -> DarkImportAccountSlot.entries.firstOrNull { it.name == name } }
                .toSet()
        result[candidateId] =
            DarkDirtyDraftSnapshot(
                decision = decision,
                editVersion = editVersion,
                editedCategory = fields.getOrNull(13) == "1",
                editedSlots = editedSlots,
                editedRefund = fields.getOrNull(15) == "1",
                editedAssetLeg = fields.getOrNull(16) == "1",
                editedCreditLeg = fields.getOrNull(17) == "1",
            )
    }
    return result
}
