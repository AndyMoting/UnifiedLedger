package com.unifiedledger.ui.shell

import com.unifiedledger.domain.AccountId

internal fun DarkImportConfirmDecision.accountIdFor(slot: DarkImportAccountSlot): AccountId? =
    when (slot) {
        DarkImportAccountSlot.FUNDING -> fundingAccountId
        DarkImportAccountSlot.CREDIT -> creditLiabilityAccountId
        DarkImportAccountSlot.FROM -> fromAccountId
        DarkImportAccountSlot.TO -> toAccountId
        DarkImportAccountSlot.ASSET -> assetAccountId
    }

internal fun DarkImportConfirmDecision.withAccountSlot(
    slot: DarkImportAccountSlot,
    accountId: AccountId,
): DarkImportConfirmDecision =
    when (slot) {
        DarkImportAccountSlot.FUNDING -> copy(fundingAccountId = accountId)
        DarkImportAccountSlot.CREDIT -> copy(creditLiabilityAccountId = accountId)
        DarkImportAccountSlot.FROM -> copy(fromAccountId = accountId)
        DarkImportAccountSlot.TO -> copy(toAccountId = accountId)
        DarkImportAccountSlot.ASSET -> copy(assetAccountId = accountId)
    }
