package com.unifiedledger.ui.shell

import com.unifiedledger.domain.AccountId
import com.unifiedledger.ui.P503LedgerFacade
import kotlinx.coroutines.CancellationException

internal fun darkImportMixedTargetPrecisionForIds(
    facade: P503LedgerFacade,
    assetAccountId: AccountId?,
    creditLiabilityAccountId: AccountId?,
): Int? {
    val assetId = assetAccountId ?: return null
    val snapshot =
        try {
            facade.catalogSnapshot()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        }
    val snapshotAccounts = snapshot?.manageableAccounts.orEmpty()
    val snapshotAsset = snapshotAccounts.firstOrNull { it.accountId == assetId }
    val snapshotPrecision = snapshotAsset?.currency?.precision?.takeIf { it in 0..18 }
    if (snapshotPrecision != null) {
        if (creditLiabilityAccountId != null) {
            val credit = snapshotAccounts.firstOrNull { it.accountId == creditLiabilityAccountId }
            if (credit != null) {
                val creditPrecision = credit.currency.precision.takeIf { it in 0..18 } ?: return null
                if (creditPrecision != snapshotPrecision) return null
            }
        }
        return snapshotPrecision
    }
    val catalog =
        try {
            facade.currentAuthoritativeCatalog()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            null
        } ?: return null
    val asset =
        catalog.accounts.firstOrNull { it.id == assetId && it.ledgerId == facade.ledgerId }
            ?: return null
    val precision = asset.currency.precision.takeIf { it in 0..18 } ?: return null
    if (creditLiabilityAccountId != null) {
        val credit =
            catalog.accounts.firstOrNull {
                it.id == creditLiabilityAccountId && it.ledgerId == facade.ledgerId
            }
        val creditPrecision = credit?.currency?.precision
        if (creditPrecision != null && creditPrecision != precision) return null
    }
    return precision
}
